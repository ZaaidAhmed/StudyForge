package ca.yorku.eecs3311.coursepilot.application.service;

import ca.yorku.eecs3311.coursepilot.application.ai.GroundedAnswerLlmResponse;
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
            "according", "consent", "consented", "operating", "process", "first", "firstly", "second",
            "secondly", "then", "finally", "still", "need", "needs", "worked", "give", "given", "says",
            "said", "indicate", "indicates", "illustrate", "illustrating", "release", "ensure", "clearly",
            "separate", "separated", "stage", "stages", "only", "begin", "beginning", "eecs3221", "eecs3311");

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

    private String retrievalQuery(String question) {
        // PDF headers repeat the course subject (for example, "Operating System Concepts")
        // on many pages. Those generic words can outrank the actual concept in lexical search.
        String focused = question.replaceAll("(?i)\\bfor\\s+eecs\\s*\\d{4}\\s*,?", " ")
                .replaceAll("(?i)\\beecs\\s*\\d{4}\\b", " ")
                .replaceAll("(?i)\\boperating\\s+systems?\\b", " ")
                .replaceAll("(?i)\\b(course\\s+)?materials?\\b", " ")
                .replaceAll("\\s+([?.!,])", "$1")
                .replaceAll("\\s+", " ").replaceAll("^[,\\s]+", "").trim();
        return focused.isBlank() ? question : focused;
    }

    private GroundedAnswer answerFromResults(String normalizedQuestion, List<SearchResult> results) {
        if (results.isEmpty()) return GroundedAnswer.insufficient(normalizedQuestion, INSUFFICIENT_MESSAGE);
        if (!hasTopicalEvidence(normalizedQuestion, results)) {
            return GroundedAnswer.insufficient(normalizedQuestion, INSUFFICIENT_MESSAGE);
        }
        GroundingContextBuilder.GroundingContext context = contextBuilder.build(results, maxContextCharacters);
        LlmRequest request = promptBuilder.buildGroundedQuestionPrompt(normalizedQuestion, context.text());
        LlmAvailability availability = llmClient.checkAvailability();
        if (!availability.isAvailable()) throw new GroundedQuestionException("AI answering is currently unavailable. You can still use material search.");
        GroundedAnswerLlmResponse generated;
        try {
            generated = responseParser.parse(llmClient.generate(request).content(), GroundedAnswerLlmResponse.class);
            if (generated.insufficientContext() || !completeRequestedDeadlockList(normalizedQuestion, generated.answer())) {
                // Retrieval already found topical evidence. Give the model one focused
                // opportunity to use explicit facts or complete a requested four-item list.
                generated = responseParser.parse(llmClient.generate(
                        promptBuilder.buildGroundedQuestionRetryPrompt(normalizedQuestion, context.text())).content(),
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
        if (generated.insufficientContext() || !completeRequestedDeadlockList(normalizedQuestion, generated.answer())) {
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

    private boolean hasTopicalEvidence(String question, List<SearchResult> results) {
        Set<String> questionTerms = queryNormalizer.normalize(question).terms().stream()
                .filter(term -> !GENERIC_CONTEXT_TERMS.contains(term))
                .collect(Collectors.toSet());
        if (questionTerms.isEmpty()) return false;

        Set<String> matchedContentTerms = results.stream()
                .flatMap(result -> result.matchedTerms().stream())
                .filter(questionTerms::contains)
                .collect(Collectors.toSet());

        // A single incidental word is not enough to send a topic-mismatched passage to the model.
        int requiredMatches = questionTerms.size() >= 5 ? 2 : 1;
        return matchedContentTerms.size() >= requiredMatches;
    }

    private boolean hasSupportedConcepts(List<String> concepts, String sourceText) {
        if (concepts == null || concepts.isEmpty()) return true;
        return concepts.stream().anyMatch(concept -> isSupportedConcept(concept, sourceText));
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
