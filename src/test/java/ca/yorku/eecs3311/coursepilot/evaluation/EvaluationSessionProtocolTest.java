package ca.yorku.eecs3311.coursepilot.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvaluationSessionProtocolTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesRequestAndKeepsScalarIdentifier() {
        var request = EvaluationSessionProtocol.parse(
                "{\"id\":17,\"input\":\"Explain threads\",\"otlp\":{\"endpoint\":\"local\"}}", mapper);
        assertThat(request.id().asInt()).isEqualTo(17);
        assertThat(request.input()).isEqualTo("Explain threads");
        assertThat(request.otlp().get("endpoint").asText()).isEqualTo("local");
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> EvaluationSessionProtocol.parse("{broken", mapper))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Evaluation input is not valid JSON.");
    }

    @Test
    void rejectsMissingOrInvalidFields() {
        assertThatThrownBy(() -> EvaluationSessionProtocol.parse("{}", mapper))
                .hasMessage("Evaluation input is missing a scalar id.");
        assertThatThrownBy(() -> EvaluationSessionProtocol.parse("{\"id\":\"a\",\"input\":\" \",\"otlp\":{}}", mapper))
                .hasMessage("Evaluation input is missing nonempty text.");
        assertThatThrownBy(() -> EvaluationSessionProtocol.parse("{\"id\":\"a\",\"input\":\"x\"}", mapper))
                .hasMessage("Evaluation input is missing OTLP settings.");
    }

    @Test
    void responseIsOneJsonObjectWithOriginalIdAndExportStatus() throws Exception {
        var request = EvaluationSessionProtocol.parse(
                "{\"id\":\"step-2\",\"input\":\"x\",\"otlp\":{}}", mapper);
        var response = mapper.readTree(EvaluationSessionProtocol.response(request, "A \"thread\"", true, mapper));
        assertThat(response.get("id").asText()).isEqualTo("step-2");
        assertThat(response.get("output").asText()).isEqualTo("A \"thread\"");
        assertThat(response.get("telemetry_export_ok").asBoolean()).isTrue();
        assertThat(response.size()).isEqualTo(3);
    }

    @Test
    void evaluationSessionUsesExplicitCourseCodeAndDefaultsToOperatingSystems() {
        assertThat(EvaluationSessionRunner.requestedCourseCode("Explain deadlocks for EECS3221"))
                .isEqualTo("EECS3221");
        assertThat(EvaluationSessionRunner.requestedCourseCode("Explain Strategy for eecs3311"))
                .isEqualTo("EECS3311");
        assertThat(EvaluationSessionRunner.requestedCourseCode("Explain deadlocks"))
                .isEqualTo("EECS3221");
    }

    @Test
    void evaluationSessionRejectsRequestsThatNameBothCourses() {
        assertThat(EvaluationSessionRunner.requestedCourseCode("Compare EECS3221 and EECS3311"))
                .isNull();
    }
}
