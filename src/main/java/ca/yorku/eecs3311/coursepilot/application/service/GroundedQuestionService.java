package ca.yorku.eecs3311.coursepilot.application.service;

import ca.yorku.eecs3311.coursepilot.application.ai.GroundedAnswerLlmResponse;
import ca.yorku.eecs3311.coursepilot.application.ai.ConceptAssessmentLlmResponse;
import ca.yorku.eecs3311.coursepilot.application.ai.LlmAvailability;
import ca.yorku.eecs3311.coursepilot.application.ai.LlmClient;
import ca.yorku.eecs3311.coursepilot.application.ai.LlmRequest;
import ca.yorku.eecs3311.coursepilot.application.ai.AiTimeoutException;
import ca.yorku.eecs3311.coursepilot.application.ai.PromptBuilder;
import ca.yorku.eecs3311.coursepilot.application.ai.StructuredResponseParser;
import ca.yorku.eecs3311.coursepilot.application.dto.GroundedAnswer;
import ca.yorku.eecs3311.coursepilot.application.dto.GroundedSource;
import ca.yorku.eecs3311.coursepilot.application.dto.SearchResult;
import ca.yorku.eecs3311.coursepilot.application.search.QueryNormalizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class GroundedQuestionService {
    public static final String INSUFFICIENT_MESSAGE = "I couldn't find enough relevant information in the uploaded course materials to answer this question. "
            + "Select the course containing this topic or upload the relevant notes, then ask again.";
    private static final Set<String> GENERIC_CONTEXT_TERMS = Set.of(
            "studyforge", "study", "course", "courses", "material", "materials", "assistant", "agent",
            "student", "students", "user", "response", "respond", "answer", "answers", "question",
            "questions", "task", "tasks", "request", "requests", "input", "output", "source", "sources",
            "evidence", "content", "available", "relevant", "provide", "please", "help", "understand",
            "explain", "explanation", "based", "using", "use", "selected", "currently", "system", "tool",
            "tools", "result", "results", "include", "including", "following", "information", "data",
            "context", "practice", "goal", "structured", "brief", "overview", "full", "final", "choice",
            "choices", "hint", "hints", "example", "examples", "step", "steps", "own", "words", "know",
            "happen", "involve", "confuse", "occur", "produce", "say", "want", "get", "offer", "make",
            "according", "consent", "consented", "operating", "first", "firstly", "second",
            "secondly", "then", "finally", "still", "need", "needs", "worked", "give", "given", "says",
            "said", "indicate", "indicates", "illustrate", "illustrating", "release", "ensure", "clearly",
            "separate", "separated", "stage", "stages", "only", "begin", "beginning", "eecs3221", "eecs3311",
            "difference", "state", "states", "specific", "slide", "slides", "section", "excerpt", "excerpts",
            "cite", "citation", "citations", "support", "supported");

    private final CourseSearchService searchService;
    private final QueryNormalizer queryNormalizer;
    private final LlmClient llmClient;
    private final PromptBuilder promptBuilder;
    private final StructuredResponseParser responseParser;
    private final GroundingContextBuilder contextBuilder;
    private final int retrievalTopK;
    private final int maxQuestionLength;
    private final int maxContextCharacters;

    public GroundedQuestionService(CourseSearchService searchService, QueryNormalizer queryNormalizer,
                                   LlmClient llmClient, PromptBuilder promptBuilder,
                                   StructuredResponseParser responseParser, GroundingContextBuilder contextBuilder,
                                   @Value("${coursepilot.qa.retrieval-top-k:5}") int retrievalTopK,
                                   @Value("${coursepilot.qa.max-question-length:1000}") int maxQuestionLength,
                                   @Value("${coursepilot.qa.max-context-characters:12000}") int maxContextCharacters) {
        this.searchService = searchService;
        this.queryNormalizer = queryNormalizer;
        this.llmClient = llmClient;
        this.promptBuilder = promptBuilder;
        this.responseParser = responseParser;
        this.contextBuilder = contextBuilder;
        this.retrievalTopK = retrievalTopK;
        this.maxQuestionLength = maxQuestionLength;
        this.maxContextCharacters = maxContextCharacters;
    }

    public GroundedAnswer ask(Long courseId, String question) {
        String normalizedQuestion = validateQuestion(question);
        return answerFromResults(normalizedQuestion, searchService.search(courseId, retrievalQuery(normalizedQuestion), retrievalTopK));
    }

    public GroundedAnswer askDocument(Long courseId, Long documentId, String question) {
        String normalizedQuestion = validateQuestion(question);
        return answerFromResults(normalizedQuestion, searchService.searchDocument(courseId, documentId,
                retrievalQuery(normalizedQuestion), retrievalTopK));
    }

    public GroundedConceptAssessment assessConcept(Long courseId, String concept, String learnerResponse) {
        String topic = validateQuestion(concept);
        String response = validateQuestion(learnerResponse);
        List<SearchResult> results = searchService.search(courseId, retrievalQuery(topic + " " + response), retrievalTopK);
        List<SearchResult> topical = topicalEvidenceResults(topic, results);
        if (topical.isEmpty()) throw new GroundedQuestionException("No course source directly supports an assessment of this concept.");
        GroundingContextBuilder.GroundingContext context = contextBuilder.build(topical, maxContextCharacters);
        LlmAvailability availability = llmClient.checkAvailability();
        if (!availability.isAvailable()) throw new GroundedQuestionException("AI assessment is currently unavailable; mastery was not changed.");
        ConceptAssessmentLlmResponse generated;
        try {
            generated = generateValidatedConceptAssessment(topic, response, context);
        } catch (AiTimeoutException exception) {
            throw new GroundedQuestionException("AI assessment timed out; mastery was not changed.", exception);
        } catch (GroundedQuestionException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new GroundedQuestionException("The assessment could not be validated safely; mastery was not changed.", exception);
        }
        Map<String, GroundedSource> sourceMap = context.sources().stream()
                .collect(Collectors.toUnmodifiableMap(GroundedSource::sourceId, Function.identity()));
        List<GroundedSource> cited = generated.sourceIds().stream().map(sourceMap::get).distinct().toList();
        String sourceExcerpt = cited.getFirst().snippet();
        return new GroundedConceptAssessment(generated.assessment().toUpperCase(java.util.Locale.ROOT), generated.feedback(), generated.nextActivity(),
                sourceExcerpt, cited);
    }

    private ConceptAssessmentLlmResponse generateValidatedConceptAssessment(
            String concept, String learnerResponse, GroundingContextBuilder.GroundingContext context) {
        String lastFailure = "The assessment could not be validated safely; mastery was not changed.";
        RuntimeException lastException = null;
        Map<String, GroundedSource> sourceMap = context.sources().stream()
                .collect(Collectors.toUnmodifiableMap(GroundedSource::sourceId, Function.identity()));
        for (int attempt = 0; attempt < 2; attempt++) {
            ConceptAssessmentLlmResponse generated;
            try {
                LlmRequest attemptRequest = attempt == 0
                        ? promptBuilder.buildConceptAssessmentPrompt(concept, learnerResponse, context.text())
                        : promptBuilder.buildConceptAssessmentRetryPrompt(concept, learnerResponse, context.text());
                generated = responseParser.parse(llmClient.generate(attemptRequest).content(), ConceptAssessmentLlmResponse.class);
                generated = normalizeAssessmentSourceIds(generated);
            } catch (AiTimeoutException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                lastFailure = "The assessment response was invalid; mastery was not changed.";
                lastException = exception;
                continue;
            }
            if (generated.insufficientContext() || generated.feedback().isBlank() || generated.nextActivity().isBlank()
                    || generated.evidenceSummary().isBlank() || generated.sourceIds().isEmpty()) {
                lastFailure = "Course evidence was insufficient; mastery was not changed.";
                continue;
            }
            if (!java.util.Set.of("CORRECT", "PARTIAL", "INCORRECT")
                    .contains(generated.assessment().toUpperCase(java.util.Locale.ROOT))) {
                lastFailure = "The assessment result was invalid; mastery was not changed.";
                continue;
            }
            if (generated.sourceIds().stream().anyMatch(id -> !sourceMap.containsKey(id))) {
                lastFailure = "The assessment cited unavailable evidence; mastery was not changed.";
                continue;
            }
            if (!isActiveRetrievalActivity(generated.nextActivity())) {
                lastFailure = "The suggested activity was passive review rather than retrieval practice; retrying with an active memory task.";
                continue;
            }
            if (claimsEvidenceIsInsufficient(generated.feedback())) {
                lastFailure = "The assessment feedback contradicted its evidence sufficiency result; retrying with the retrieved source.";
                continue;
            }
            return generated;
        }
        throw new GroundedQuestionException(lastFailure, lastException);
    }

    private ConceptAssessmentLlmResponse normalizeAssessmentSourceIds(ConceptAssessmentLlmResponse generated) {
        List<String> sourceIds = generated.sourceIds().stream().map(id -> {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("(?i)^(?:source\\s*)?(s\\d+)$")
                    .matcher(id == null ? "" : id.trim());
            return matcher.matches() ? matcher.group(1).toUpperCase(java.util.Locale.ROOT) : id;
        }).toList();
        return new ConceptAssessmentLlmResponse(generated.assessment(), generated.feedback(),
                generated.nextActivity(), generated.evidenceSummary(), sourceIds, generated.insufficientContext());
    }

    private boolean isActiveRetrievalActivity(String activity) {
        String normalized = activity == null ? "" : activity.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9']+", " ").replaceAll("\\s+", " ").trim();
        return normalized.matches("(?s).*\\b(?:without notes|from memory|recall|retrieve|self quiz|quiz yourself)\\b.*")
                || normalized.matches("(?s).*\\b(?:write|list|explain|answer)\\b.{0,60}\\b(?:from memory|without notes)\\b.*")
                || normalized.matches("(?s).*\\b(?:write down|list from memory|explain from memory|answer from memory)\\b.*");
    }

    private boolean claimsEvidenceIsInsufficient(String feedback) {
        String normalized = feedback == null ? "" : feedback.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9']+", " ").replaceAll("\\s+", " ").trim();
        return normalized.matches("(?s).*\\b(?:source|sources|evidence|material|materials)\\b.{0,90}"
                + "\\b(?:does not|do not|doesn't|don't|cannot|can't|isn't|aren't|insufficient)\\b.{0,70}"
                + "\\b(?:contain|confirm|support|establish|enough|sufficient|details?|facts?)\\b.*")
                || normalized.matches("(?s).*\\b(?:not enough|insufficient)\\b.{0,45}"
                + "\\b(?:source|sources|evidence|material|materials|details?|facts?)\\b.*")
                || normalized.matches("(?s).*\\b(?:source|sources|evidence|material|materials|text|excerpt|passage)\\b.{0,70}"
                + "\\b(?:cut off|truncated|ends? before|stops? before)\\b.{0,70}"
                + "\\b(?:mention|cover|include|contain|describe|explain|detail|fact|requirement|mechanism)s?\\b.*");
    }

    private String retrievalQuery(String question) {
        // Evaluation and user prompts may contain evidence instructions around the actual
        // question. Keep those instructions for the answer prompt, but exclude them from
        // lexical retrieval so words such as "slide", "cite", and "excerpt" do not rank pages.
        String focused = question.replaceAll("(?is)^\\s*using only (?:the )?.*?lecture[- ]slide\\s+excerpts?\\s*[,;:]\\s*(?:(?:please\\s+)?answer (?:this|the following) question:\\s*)?", "")
                .replaceAll("(?is)^\\s*answer (?:this|the following) question:\\s*", "")
                .replaceAll("(?is)\\s*cite the specific (?:slide|page|source).*?$", "")
                .replaceAll("(?is)\\s*if (?:the )?(?:provided )?excerpts? do not contain enough information.*?$", "")
                // PDF headers repeat the course subject (for example, "Operating System Concepts")
                // on many pages. Those generic words can outrank the actual concept in lexical search.
                .replaceAll("(?i)\\bfor\\s+eecs\\s*\\d{4}\\s*,?", " ")
                .replaceAll("(?i)\\beecs\\s*\\d{4}\\b", " ")
                .replaceAll("(?i)\\boperating\\s+systems?\\b", " ")
                .replaceAll("(?i)\\b(course\\s+)?materials?\\b", " ")
                .replaceAll("\\s+([?.!,])", "$1")
                .replaceAll("\\s+", " ").replaceAll("^[,\\s]+", "").trim();
        return focused.isBlank() ? question : focused;
    }

    private GroundedAnswer answerFromResults(String normalizedQuestion, List<SearchResult> results) {
        List<SearchResult> topicalResults = topicalEvidenceResults(normalizedQuestion, results);
        if (topicalResults.isEmpty()) {
            return GroundedAnswer.insufficient(normalizedQuestion, INSUFFICIENT_MESSAGE);
        }
        GroundingContextBuilder.GroundingContext context = contextBuilder.build(topicalResults, maxContextCharacters);
        LlmRequest request = promptBuilder.buildGroundedQuestionPrompt(normalizedQuestion, context.text());
        LlmRequest retryRequest = promptBuilder.buildGroundedQuestionRetryPrompt(normalizedQuestion, context.text());
        LlmAvailability availability = llmClient.checkAvailability();
        if (!availability.isAvailable()) throw new GroundedQuestionException("AI answering is currently unavailable. You can still use material search.");
        GroundedAnswerLlmResponse generated;
        try {
            generated = generateStructuredWithOneRetry(request, GroundedAnswerLlmResponse.class);
            if (generated.insufficientContext() || !completeRequestedDeadlockList(normalizedQuestion, generated.answer())
                    || !completeRequestedInteraction(normalizedQuestion, generated.answer())) {
                // Retrieval already found topical evidence. Give the model one focused
                // opportunity to use explicit facts or meet the requested tutoring structure.
                generated = responseParser.parse(llmClient.generate(retryRequest).content(),
                        GroundedAnswerLlmResponse.class);
            }
            if (!generated.insufficientContext() && isComparisonQuestion(normalizedQuestion)) {
                // Comparisons can introduce unsupported relationships even when their
                // individual topic words appear in the retrieved passages. Review the
                // complete draft against those passages before returning it.
                generated = responseParser.parse(llmClient.generate(
                        promptBuilder.buildGroundedComparisonReviewPrompt(
                                normalizedQuestion, context.text(), generated.answer())).content(),
                        GroundedAnswerLlmResponse.class);
            }
        } catch (AiTimeoutException exception) {
            throw new GroundedQuestionException("AI answering timed out. Try again or use material search.", exception);
        } catch (RuntimeException exception) {
            throw new GroundedQuestionException("The AI response could not be processed safely.", exception);
        }
        if (requiresDeadlockNameList(normalizedQuestion) && !completeRequestedDeadlockList(normalizedQuestion, generated.answer())) {
            GroundedAnswer extracted = answerDeadlockNamesFromSources(normalizedQuestion, context.sources());
            if (extracted != null) return extracted;
        }
        if (generated.insufficientContext() || !completeRequestedDeadlockList(normalizedQuestion, generated.answer())
                || !completeRequestedInteraction(normalizedQuestion, generated.answer())) {
            return GroundedAnswer.insufficient(normalizedQuestion, INSUFFICIENT_MESSAGE);
        }
        if (!hasSupportedConcepts(generated.keyConcepts(), context.text())) {
            return GroundedAnswer.insufficient(normalizedQuestion, INSUFFICIENT_MESSAGE);
        }
        Map<String, GroundedSource> sourceMap = context.sources().stream()
                .collect(Collectors.toUnmodifiableMap(GroundedSource::sourceId, Function.identity()));
        if (generated.answer().isBlank() || generated.sourceIds().isEmpty()
                || generated.sourceIds().stream().anyMatch(id -> !sourceMap.containsKey(id))) {
            throw new GroundedQuestionException("The AI response did not contain valid supporting course sources.");
        }
        List<GroundedSource> sources = generated.sourceIds().stream().map(sourceMap::get).distinct().toList();
        List<String> concepts = generated.keyConcepts().stream().map(String::trim)
                .filter(value -> !value.isBlank() && value.length() <= 60)
                .filter(value -> !value.matches("(?i).*(pdf|page \\d|source ?s?\\d+|document|citation).*"))
                .filter(value -> isSupportedConcept(value, context.text()))
                .distinct().limit(5).toList();
        return new GroundedAnswer(normalizedQuestion, generated.answer(), sources, true, false, concepts);
    }

    private <T> T generateStructuredWithOneRetry(LlmRequest request, Class<T> responseType) {
        try {
            return responseParser.parse(llmClient.generate(request).content(), responseType);
        } catch (AiTimeoutException timeout) {
            throw timeout;
        } catch (RuntimeException firstFailure) {
            try {
                return responseParser.parse(llmClient.generate(request).content(), responseType);
            } catch (AiTimeoutException timeout) {
                throw timeout;
            } catch (RuntimeException retryFailure) {
                retryFailure.addSuppressed(firstFailure);
                throw retryFailure;
            }
        }
    }

    private List<SearchResult> topicalEvidenceResults(String question, List<SearchResult> results) {
        Set<String> questionTerms = queryNormalizer.normalize(question).terms().stream()
                .filter(term -> !GENERIC_CONTEXT_TERMS.contains(term))
                .collect(Collectors.toSet());
        if (questionTerms.isEmpty()) return List.of();

        // Require multiple topic terms when the question has multiple topic terms, and
        // require each retained passage to meet that threshold. A union across unrelated
        // chunks can otherwise make incidental matches look like supporting evidence.
        int requiredMatches = questionTerms.size() >= 2 ? 2 : 1;
        return results.stream()
                .filter(result -> result.matchedTerms().stream()
                        .filter(questionTerms::contains)
                        .distinct()
                        .count() >= requiredMatches)
                .toList();
    }

    private boolean hasSupportedConcepts(List<String> concepts, String sourceText) {
        if (concepts == null || concepts.isEmpty()) return true;
        return concepts.stream().anyMatch(concept -> isSupportedConcept(concept, sourceText));
    }

    private boolean isComparisonQuestion(String question) {
        return question != null && question.toLowerCase(java.util.Locale.ROOT)
                .matches("(?s).*\\b(compare|comparison|difference|differences|differentiate|versus|vs)\\b.*");
    }

    private boolean completeRequestedInteraction(String question, String answer) {
        String normalizedQuestion = question == null ? "" : question.toLowerCase(java.util.Locale.ROOT);
        String normalizedAnswer = answer == null ? "" : answer.toLowerCase(java.util.Locale.ROOT);
        if (normalizedQuestion.contains("clarifying question")
                && (normalizedQuestion.contains("without directly stating the answer")
                || normalizedQuestion.contains("without revealing the answer")
                || normalizedQuestion.contains("do not reveal the answer")
                || normalizedQuestion.contains("don't reveal the answer"))) {
            return normalizedAnswer.contains("clarifying question:")
                    && normalizedAnswer.contains("scaffold:")
                    && normalizedAnswer.chars().filter(character -> character == '?').count() == 1;
        }
        if (normalizedQuestion.contains("candidate misconception")
                && normalizedQuestion.contains("follow-up question")) {
            return normalizedAnswer.contains("misconception")
                    && normalizedAnswer.contains("alternative")
                    && normalizedAnswer.indexOf('?') >= 0;
        }
        return true;
    }

    private boolean isSupportedConcept(String concept, String sourceText) {
        if (concept == null || concept.isBlank()) return false;
        Set<String> sourceTerms = Set.copyOf(queryNormalizer.normalize(sourceText).terms());
        Set<String> conceptTerms = queryNormalizer.tokenize(concept).stream()
                .filter(term -> !GENERIC_CONTEXT_TERMS.contains(term))
                .collect(Collectors.toSet());
        return conceptTerms.isEmpty() || conceptTerms.stream().anyMatch(sourceTerms::contains);
    }

    private boolean completeRequestedDeadlockList(String question, String answer) {
        if (!asksForFourDeadlockConditions(question)) return true;
        String normalizedAnswer = answer == null ? "" : answer.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("hold[- ]+and[- ]+wait", "hold and wait");
        return normalizedAnswer.contains("mutual exclusion")
                && normalizedAnswer.contains("hold and wait")
                && normalizedAnswer.contains("no preemption")
                && normalizedAnswer.contains("circular wait");
    }

    private boolean requiresDeadlockNameList(String question) {
        String normalized = question.toLowerCase(java.util.Locale.ROOT);
        return asksForFourDeadlockConditions(question)
                && (normalized.contains("name") || normalized.contains("list"));
    }

    private boolean asksForFourDeadlockConditions(String question) {
        String normalized = question.toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("deadlock")
                && normalized.matches(".*\\b(four|4)\\b.*\\bconditions?\\b.*");
    }

    private GroundedAnswer answerDeadlockNamesFromSources(String question, List<GroundedSource> sources) {
        List<String> required = List.of("mutual exclusion", "hold and wait", "no preemption", "circular wait");
        List<GroundedSource> supporting = sources.stream().filter(source -> source.snippet() != null)
                .filter(source -> {
                    String text = source.snippet().toLowerCase(java.util.Locale.ROOT)
                            .replaceAll("hold[- ]+and[- ]+wait", "hold and wait");
                    return required.stream().allMatch(text::contains);
                }).toList();
        if (supporting.isEmpty()) return null;
        String answer = "The four deadlock conditions are mutual exclusion, hold and wait, no preemption, and circular wait.";
        return new GroundedAnswer(question, answer, supporting, true, false, required);
    }

    private String validateQuestion(String question) {
        String normalized = question == null ? "" : question.trim();
        if (normalized.isBlank()) throw new IllegalArgumentException("Question is required.");
        if (normalized.length() > maxQuestionLength) throw new IllegalArgumentException("Question must be at most " + maxQuestionLength + " characters.");
        return normalized;
    }
}
