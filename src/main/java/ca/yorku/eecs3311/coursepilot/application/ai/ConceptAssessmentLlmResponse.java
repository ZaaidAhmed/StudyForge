package ca.yorku.eecs3311.coursepilot.application.ai;

import java.util.List;

public record ConceptAssessmentLlmResponse(String assessment, String feedback, String nextActivity,
                                           String evidenceSummary, List<String> sourceIds,
                                           boolean insufficientContext) {
    public ConceptAssessmentLlmResponse {
        assessment = assessment == null ? "" : assessment.trim();
        feedback = feedback == null ? "" : feedback.trim();
        nextActivity = nextActivity == null ? "" : nextActivity.trim();
        evidenceSummary = evidenceSummary == null ? "" : evidenceSummary.trim();
        sourceIds = List.copyOf(sourceIds == null ? List.of() : sourceIds);
    }
}
