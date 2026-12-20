package ca.yorku.eecs3311.coursepilot.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationTelemetryTest {
    @Test
    void exportsEndedEvaluationSpanToCurrentInputEndpoint() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        receiver.createContext("/v1/traces", exchange -> {
            exchange.getRequestBody().readAllBytes();
            requests.incrementAndGet();
            exchange.getResponseHeaders().add("Content-Type", "application/x-protobuf");
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        receiver.start();
        try {
            String endpoint = "http://127.0.0.1:" + receiver.getAddress().getPort() + "/v1/traces";
            var settings = new ObjectMapper().readTree("{\"OTEL_EXPORTER_OTLP_TRACES_ENDPOINT\":\"" + endpoint
                    + "\",\"OTEL_EXPORTER_OTLP_TRACES_PROTOCOL\":\"http/protobuf\","
                    + "\"OTEL_EXPORTER_OTLP_TRACES_HEADERS\":\"Authorization=Bearer test-token\"}");
            try (EvaluationTelemetry telemetry = EvaluationTelemetry.open(settings, "ollama", "fixture", false)) {
                Span span = telemetry.startAgent();
                try (Scope ignored = telemetry.activate(); Scope active = span.makeCurrent()) {
                    var tool = EvaluationTelemetry.startTool("GET_PROGRESS", Map.of("courseId", 7));
                    EvaluationTelemetry.finishTool(tool, "Not started", true);
                }
                telemetry.finishAgent(span, null);
                assertThat(telemetry.flushSucceeded()).isTrue();
            }
            assertThat(requests.get()).isGreaterThan(0);
        } finally {
            receiver.stop(0);
        }
    }

    @Test
    void localUntracedModeIsExplicitAndDoesNotClaimTelemetryExport() throws Exception {
        var emptySettings = new ObjectMapper().createObjectNode();
        try (EvaluationTelemetry telemetry = EvaluationTelemetry.open(
                emptySettings, "ollama", "fixture", true);
             Scope ignored = telemetry.activate()) {
            Span span = telemetry.startAgent();
            telemetry.finishAgent(span, null);
            assertThat(telemetry.flushSucceeded()).isFalse();
        }
    }

}
