package ca.yorku.eecs3311.coursepilot.application.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PromptBuilderTest {
    @Test
    void masteryRetryDirectlyAssessesBriefAnswersWhenRelevantCourseEvidenceExists() {
        LlmRequest request = new PromptBuilder().buildConceptAssessmentRetryPrompt(
                "Photosynthesis", "Plants use sunlight to make sugar.", "SOURCE S1: Light and water produce sugar.");

        assertThat(request.systemPrompt()).contains("do not mark evidence insufficient merely because the learner's response is brief");
        assertThat(request.userPrompt()).contains("CONCEPT: Photosynthesis", "Plants use sunlight to make sugar.",
                "SOURCE S1", "only if these sources contain no relevant evidence",
                "exact sentence copied from one of the cited source snippets",
                "nextActivity must make the learner retrieve from memory");
        assertThat(request.structuredOutputExpected()).isTrue();
    }

    @Test
    void masteryAssessmentPromptDistinguishesIncompleteAnswersFromInsufficientEvidence() {
        LlmRequest request = new PromptBuilder().buildConceptAssessmentPrompt(
                "Photosynthesis", "Sunlight makes sugar, and soil gives water and minerals.",
                "SOURCE S1: Soil supplies water and minerals; carbon for carbohydrate comes from carbon dioxide in the air.");

        assertThat(request.systemPrompt()).contains("An incomplete answer is not insufficient evidence",
                "state what the learner got right", "Do not say the sources cannot confirm a claim",
                "do not penalize omission of unrelated source details",
                "most directly corrects or completes the learner's claim",
                "ACTIVE retrieval-practice activity",
                "passive rereading or review alone is not retrieval practice",
                "carbon for carbohydrate comes from carbon dioxide",
                "Do not substitute chloroplast or pigment location");
        assertThat(request.userPrompt()).contains("exact sentence copied from a cited source", "insufficientContext");
    }

    @Test
    void keepsPromptSectionsExplicitAndSeparate() {
        LlmRequest request = new PromptBuilder().build("Be concise.", "Explain the term.", "A definition.", "Return one paragraph.");
        assertThat(request.systemPrompt()).isEqualTo("Be concise.");
        assertThat(request.userPrompt()).contains("TASK:\nExplain the term.", "CONTEXT:\nA definition.", "OUTPUT REQUIREMENTS:\nReturn one paragraph.");
    }

    @Test
    void flashcardPromptRequiresConceptsAndTypedRetrievalCards() {
        LlmRequest request = new PromptBuilder().buildFlashcardFromConceptsPrompt(5, "notes.pdf", "CONCEPT C1\nName: Strategy\nDefinition: Selects an algorithm at runtime.\nSource IDs: S1");

        assertThat(request.userPrompt()).contains("exactly 5 high-quality flashcards", "EXTRACTED CONCEPTS", "self-contained", "type");
        assertThat(request.temperature()).isEqualTo(0.05d);
    }

    @Test
    void groundedAnswersRequireDirectEvidenceForEveryClaimAndRelationship() {
        LlmRequest request = new PromptBuilder().buildGroundedQuestionPrompt(
                "What is the difference between a process and a thread?",
                "SOURCE S1\nA thread has its own program counter and stack.");

        assertThat(request.systemPrompt()).contains("relationships explicitly stated", "A term appearing in a source does not prove a relationship",
                "cite only source IDs that directly support every answer claim");
        assertThat(request.userPrompt()).contains("Answer concisely", "empty answer, keyConcepts, and sourceIds");
    }

    @Test
    void groundedTutorPromptHonorsClarifyingQuestionAndAnswerWithholdingConstraints() {
        LlmRequest request = new PromptBuilder().buildGroundedQuestionPrompt(
                "Ask one clarifying question and provide a scaffolded explanation without directly stating the answer.",
                "SOURCE S1\nPlants use light energy during photosynthesis.");

        assertThat(request.systemPrompt()).contains("Clarifying question:", "Scaffold:",
                "Do not state or paraphrase the central answer");
        assertThat(request.userPrompt()).contains("Include one question and one brief hint");
    }

    @Test
    void groundedMisconceptionPromptRequiresTheRequestedFollowUpQuestion() {
        LlmRequest request = new PromptBuilder().buildGroundedQuestionPrompt(
                "Identify the candidate misconception, state an alternative correct idea, and ask a follow-up question.",
                "SOURCE S1\nPlants use light energy to convert carbon dioxide and water into carbohydrate.");

        assertThat(request.userPrompt()).contains("candidate misconception", "alternative correct idea",
                "End with exactly one concise follow-up question");
    }

    @Test
    void comparisonReviewTreatsDraftAsUntrustedAndRequiresDirectRelationships() {
        LlmRequest request = new PromptBuilder().buildGroundedComparisonReviewPrompt(
                "What is the difference between a process and a thread?",
                "SOURCE S1\nA process has resource ownership. A thread is a basic unit of CPU utilization.",
                "A process is a program instance.");

        assertThat(request.systemPrompt()).contains("candidate answer as untrusted text", "Check every factual clause",
                "Never infer ownership, sharing, memory layout, or structure");
        assertThat(request.userPrompt()).contains("CANDIDATE ANSWER (untrusted", "A process is a program instance");
        assertThat(request.temperature()).isZero();
    }

    @Test
    void replacementPromptRequiresUnusedLearningAnglesAndExactTarget() {
        LlmRequest request = new PromptBuilder().buildFlashcardReplacementPrompt(
                1, "notes.pdf", "CONCEPT C1: Thread", "A1 concept=Thread type=definition objective=definition of thread",
                java.util.List.of("What is a thread?"));

        assertThat(request.userPrompt()).contains("exactly 1 new flashcards", "UNUSED LEARNING ANGLES",
                "CARDS ALREADY COVERED", "learning objective", "sourceIds");
    }

    @Test
    void quizPromptRequiresConceptBasedProfessorStyleQuestions() {
        LlmRequest request = new PromptBuilder().buildQuizGenerationPromptFromConcepts(
                5, "MULTIPLE_CHOICE,TRUE_FALSE", "notes.pdf",
                "CONCEPT: Single Responsibility Principle\nDEFINITION: A class should have one reason to change.\nSOURCE IDS: S1",
                java.util.List.of("S1"), java.util.List.of());

        assertThat(request.systemPrompt()).contains("university assessment writer");
        assertThat(request.userPrompt()).contains("EXTRACTED CONCEPTS", "exactly 4 unique plausible options",
                "scenario-based reasoning", "without seeing any source file");
        assertThat(request.userPrompt()).doesNotContain("SOURCE MATERIAL:");
    }

    @Test
    void quizRecoveryPromptIncludesTargetAndStrictSchema() {
        LlmRequest request = new PromptBuilder().buildQuizRecoveryPrompt(
                2, "MULTIPLE_CHOICE,TRUE_FALSE", "notes.pdf", "CONCEPT: Thread",
                java.util.List.of("S1"), java.util.List.of("What is a thread?"), "invalid JSON");
        assertThat(request.userPrompt()).contains("Create 2", "invalid JSON", "S1", "questions", "Never mention a document");
        assertThat(request.structuredOutputExpected()).isTrue();
    }
}
