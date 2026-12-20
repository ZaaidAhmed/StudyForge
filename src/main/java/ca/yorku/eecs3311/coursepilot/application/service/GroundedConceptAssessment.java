package ca.yorku.eecs3311.coursepilot.application.service;

import ca.yorku.eecs3311.coursepilot.application.dto.GroundedSource;

import java.util.List;

public record GroundedConceptAssessment(String assessment, String feedback, String nextActivity,
                                        String evidenceSummary, List<GroundedSource> sources) {
    public GroundedConceptAssessment { sources = List.copyOf(sources); }
}
