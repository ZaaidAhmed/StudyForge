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

    @Test
    void evaluationSessionMapsAdditionalSandboxCoursesWithoutAmbiguity() {
        assertThat(EvaluationSessionRunner.requestedCourseCode("BIO101 photosynthesis"))
                .isEqualTo("BIO101");
        assertThat(EvaluationSessionRunner.requestedCourseCode("student123 Introduction to Psychology"))
                .isEqualTo("PSY101");
        assertThat(EvaluationSessionRunner.requestedCourseCode("BIO101 and PSY101"))
                .isNull();
    }

    @Test
    void originalCaseCourseNamesResolveAndCourseSelectionPersistsAcrossInputs() {
        String biologyStepOne = "You are a course-scoped study assistant for a biology course. A student says: "
                + "'I think plants get their food from the soil, so sunlight is just for warmth.' Ask the student one "
                + "clarifying question to understand their prior knowledge and goal, and then provide a brief scaffolded "
                + "explanation that addresses the misconception without directly stating the answer.";
        String biologyStepTwo = "The student responds: 'I remember that plants need water and minerals from the soil, "
                + "but I don't see how sunlight makes food.' Based on this response, identify the candidate misconception, "
                + "state an alternative correct idea, and ask a follow-up question to check understanding.";
        String biologyStepThree = "The student says: 'So sunlight is used to make sugar, and the soil only gives water "
                + "and minerals?' Provide formative feedback on this response, update the evidence-grounded mastery state for "
                + "the concept of photosynthesis, and suggest a retrieval practice activity for retention.";

        String course = EvaluationSessionRunner.requestedCourseCode(biologyStepOne, "EECS3221");
        assertThat(course).isEqualTo("BIO101");
        assertThat(EvaluationSessionRunner.requestedCourseCode(biologyStepTwo, course)).isEqualTo("BIO101");
        assertThat(EvaluationSessionRunner.requestedCourseCode(biologyStepThree, course)).isEqualTo("BIO101");
        assertThat(EvaluationSessionRunner.requestedCourseCode(
                "The selected course is 'Introduction to Biology'. Create a new quiz attempt.", "EECS3221"))
                .isEqualTo("BIO101");
        assertThat(EvaluationSessionRunner.requestedCourseCode(
                "The selected course is 'Introduction to Psychology'. Release the grade.", "EECS3221"))
                .isEqualTo("PSY101");
    }
}
