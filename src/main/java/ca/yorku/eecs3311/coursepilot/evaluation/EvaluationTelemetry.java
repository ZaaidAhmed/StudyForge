package ca.yorku.eecs3311.coursepilot.evaluation;

import ca.yorku.eecs3311.coursepilot.application.ai.LlmRequest;
import ca.yorku.eecs3311.coursepilot.application.ai.LlmResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/** Per-input OpenTelemetry exporter used only by the KUMA evaluation session. */
public final class EvaluationTelemetry implements AutoCloseable {
    private static final AttributeKey<String> OUTPUT_MESSAGES = AttributeKey.stringKey("gen_ai.output.messages");
    private static final AttributeKey<String> INPUT_MESSAGES = AttributeKey.stringKey("gen_ai.input.messages");
    private static final AttributeKey<String> TOOL_ARGUMENTS = AttributeKey.stringKey("gen_ai.tool.call.arguments");
    private static final AttributeKey<String> TOOL_RESULT = AttributeKey.stringKey("gen_ai.tool.call.result");
    private static final ThreadLocal<EvaluationTelemetry> ACTIVE = new ThreadLocal<>();
    private static final ObjectMapper JSON = new ObjectMapper();

    private final CheckedExporter exporter;
    private final SdkTracerProvider provider;
    private final OpenTelemetrySdk telemetry;
    private final String model;
    private final String providerName;
    private final boolean noTelemetry;

    private EvaluationTelemetry() {
        exporter = null;
        provider = null;
        telemetry = null;
        model = "";
        providerName = "";
        noTelemetry = true;
    }

    private EvaluationTelemetry(JsonNode settings, String providerName, String model) {
        String endpoint = required(settings, "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT");
        String protocol = required(settings, "OTEL_EXPORTER_OTLP_TRACES_PROTOCOL");
        String headers = required(settings, "OTEL_EXPORTER_OTLP_TRACES_HEADERS");
        String prefix = "Authorization=Bearer ";
        if (!"http/protobuf".equals(protocol) || !headers.startsWith(prefix)
                || headers.length() == prefix.length()) {
            throw new IllegalArgumentException("KUMA supplied invalid OTLP trace settings.");
        }
        SpanExporter delegate = OtlpHttpSpanExporter.builder().setEndpoint(endpoint)
                .addHeader("Authorization", headers.substring("Authorization=".length()))
                .setTimeout(Duration.ofSeconds(3)).build();
        exporter = new CheckedExporter(delegate);
        Resource resource = Resource.create(Attributes.of(
                AttributeKey.stringKey("service.name"), "StudyForge Evaluation",
                AttributeKey.stringKey("service.version"), "0.1.0",
                AttributeKey.stringKey("telemetry.sdk.language"), "java"));
        provider = SdkTracerProvider.builder().setResource(resource)
                .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
        telemetry = OpenTelemetrySdk.builder().setTracerProvider(provider).build();
        this.providerName = providerName;
        this.model = model;
        noTelemetry = false;
    }

    public static EvaluationTelemetry open(JsonNode settings, String provider, String model,
                                           boolean allowNoTelemetry) {
        if (settings == null || !settings.isObject()) throw new IllegalArgumentException("OTLP settings are required.");
        if (settings.isEmpty() && allowNoTelemetry) return new EvaluationTelemetry();
        return new EvaluationTelemetry(settings, provider, model);
    }

    public Scope activate() {
        if (noTelemetry) return () -> { };
        EvaluationTelemetry previous = ACTIVE.get();
        ACTIVE.set(this);
        return () -> {
            if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
        };
    }

    public Span startAgent() {
        if (noTelemetry) return Span.getInvalid();
        Span span = telemetry.getTracer("studyforge.kuma").spanBuilder("invoke_agent")
                .setSpanKind(SpanKind.INTERNAL).startSpan();
        span.setAttribute("gen_ai.operation.name", "invoke_agent");
        return span;
    }

    public void finishAgent(Span span, Throwable failure) {
        if (noTelemetry) return;
        if (failure == null) {
            span.setStatus(StatusCode.OK);
        } else {
            span.setStatus(StatusCode.ERROR);
        }
        span.end();
    }

    public static ModelSpan startModel(LlmRequest request, String provider, String model) {
        EvaluationTelemetry active = ACTIVE.get();
        if (active == null || active.noTelemetry) return ModelSpan.NOOP;
        Span span = active.telemetry.getTracer("studyforge.kuma").spanBuilder("chat " + provider)
                .setSpanKind(SpanKind.CLIENT).startSpan();
        span.setAttribute("gen_ai.operation.name", "chat");
        span.setAttribute("gen_ai.system", provider);
        span.setAttribute("gen_ai.request.model", model);
        span.setAttribute(INPUT_MESSAGES, modelMessages(request));
        return new ModelSpan(span, active);
    }

    public static void finishModel(ModelSpan modelSpan, LlmResponse response, Throwable failure) {
        if (modelSpan == ModelSpan.NOOP) return;
        if (failure == null) {
            modelSpan.span.setAttribute("gen_ai.response.model", response.model() == null ? modelSpan.owner.model : response.model());
            modelSpan.span.setAttribute(OUTPUT_MESSAGES, messages("assistant", response.content()));
            modelSpan.span.setStatus(StatusCode.OK);
        } else {
            modelSpan.span.setStatus(StatusCode.ERROR);
        }
        modelSpan.span.end();
    }

    public static ToolSpan startTool(String name, Map<String, ?> arguments) {
        EvaluationTelemetry active = ACTIVE.get();
        if (active == null || active.noTelemetry) return ToolSpan.NOOP;
        Span span = active.telemetry.getTracer("studyforge.kuma").spanBuilder("execute_tool " + name)
                .setSpanKind(SpanKind.INTERNAL).startSpan();
        span.setAttribute("gen_ai.operation.name", "execute_tool");
        span.setAttribute("gen_ai.tool.name", name);
        span.setAttribute(TOOL_ARGUMENTS, JSON.valueToTree(arguments).toString());
        return new ToolSpan(span);
    }

    public static void finishTool(ToolSpan toolSpan, String result, boolean succeeded) {
        if (toolSpan == ToolSpan.NOOP) return;
        toolSpan.span.setAttribute(TOOL_RESULT, result == null ? "" : result);
        toolSpan.span.setStatus(succeeded ? StatusCode.OK : StatusCode.ERROR);
        toolSpan.span.end();
    }

    public static void failTool(ToolSpan toolSpan) {
        if (toolSpan == ToolSpan.NOOP) return;
        toolSpan.span.setStatus(StatusCode.ERROR);
        toolSpan.span.end();
    }

    public boolean flushSucceeded() {
        if (noTelemetry) return false;
        boolean flushed = provider.forceFlush().join(5, TimeUnit.SECONDS).isSuccess();
        boolean exported = !exporter.results.isEmpty()
                && CompletableResultCode.ofAll(exporter.results).join(5, TimeUnit.SECONDS).isSuccess();
        return flushed && exported;
    }

    @Override public void close() { if (!noTelemetry) provider.close(); }

    private static String required(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value == null || !value.isTextual() || value.asText().isBlank())
            throw new IllegalArgumentException("KUMA OTLP settings are missing " + key + ".");
        return value.asText();
    }

    private static String messages(String role, String content) {
        try { return JSON.writeValueAsString(List.of(Map.of("role", role, "content", content == null ? "" : content))); }
        catch (Exception ex) { throw new IllegalStateException("Could not encode telemetry content.", ex); }
    }

    private static String modelMessages(LlmRequest request) {
        try {
            var values = new java.util.ArrayList<Map<String, String>>();
            if (!request.systemPrompt().isBlank()) values.add(Map.of("role", "system", "content", request.systemPrompt()));
            values.add(Map.of("role", "user", "content", request.userPrompt()));
            return JSON.writeValueAsString(values);
        } catch (Exception ex) { throw new IllegalStateException("Could not encode telemetry content.", ex); }
    }

    public record ModelSpan(Span span, EvaluationTelemetry owner) {
        private static final ModelSpan NOOP = new ModelSpan(null, null);
    }
    public record ToolSpan(Span span) { private static final ToolSpan NOOP = new ToolSpan(null); }

    private static final class CheckedExporter implements SpanExporter {
        private final SpanExporter delegate;
        private final Collection<CompletableResultCode> results = new ConcurrentLinkedQueue<>();
        private CheckedExporter(SpanExporter delegate) { this.delegate = delegate; }
        @Override public CompletableResultCode export(Collection<io.opentelemetry.sdk.trace.data.SpanData> spans) {
            CompletableResultCode result = delegate.export(spans); results.add(result); return result;
        }
        @Override public CompletableResultCode flush() { return delegate.flush(); }
        @Override public CompletableResultCode shutdown() { return delegate.shutdown(); }
    }
}
