package ca.yorku.eecs3311.coursepilot.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class EvaluationSessionProtocol {
    private EvaluationSessionProtocol() { }

    public static Request parse(String line, ObjectMapper mapper) {
        try {
            JsonNode root = mapper.readTree(line);
            if (root == null || !root.isObject()) throw new IllegalArgumentException("Each evaluation input must be a JSON object.");
            JsonNode id = root.get("id");
            JsonNode input = root.get("input");
            JsonNode otlp = root.get("otlp");
            if (id == null || id.isNull() || !id.isValueNode()) throw new IllegalArgumentException("Evaluation input is missing a scalar id.");
            if (input == null || !input.isTextual() || input.asText().isBlank()) throw new IllegalArgumentException("Evaluation input is missing nonempty text.");
            if (otlp == null || !otlp.isObject()) throw new IllegalArgumentException("Evaluation input is missing OTLP settings.");
            return new Request(id.deepCopy(), input.asText(), otlp.deepCopy());
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Evaluation input is not valid JSON.", ex);
        }
    }

    public static String response(Request request, String output, boolean telemetryExported, ObjectMapper mapper) {
        ObjectNode response = mapper.createObjectNode();
        response.set("id", request.id());
        response.put("output", output);
        response.put("telemetry_export_ok", telemetryExported);
        try { return mapper.writeValueAsString(response); }
        catch (Exception ex) { throw new IllegalStateException("Could not encode the evaluation response.", ex); }
    }

    public record Request(JsonNode id, String input, JsonNode otlp) { }
}
