# Deterministic verification matrix

## Recorded run

- Latest verification date: December 19, 2026 (America/Toronto)
- Runtime: Host tests used Eclipse Temurin OpenJDK 25.0.4.1; the evaluation image runs Eclipse Temurin Java 21.0.13.1.
- Command: `./mvnw clean test package` (`.\mvnw.cmd clean test package` on Windows PowerShell)
- Result: **298 Java tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**; executable Spring Boot JAR created.
- KUMA runner unit command: `python -m unittest -v test_evaluate.py` from `kuma/course-demo`
- Result: **23 tests passed**.

The current worktree package completed on the host; a fresh image built from that JAR also ran the six saved remediation Cases in the Java 21 container. The last published Java 21 GitHub Actions verification applies to its recorded revision (run [49708513685](https://github.com/ZaaidAhmed/StudyForge/actions/runs/49708513685)), not these later uncommitted changes. New tests cover stateful synthetic evaluation workflows, course selection across BIO101 Inputs, score parsing/readback/idempotency, assessment retry, and use of the retrieved source excerpt as persisted mastery evidence. Existing tests continue to cover ownership, retrieval, tool safety, persistence, and application flows. The build reports existing deprecation and Mockito agent warnings; they did not fail the build. No line-coverage percentage is claimed because this verification run did not generate a coverage report.

## Coverage map

| Deterministic area | Test sources | Representative verification |
| --- | --- | --- |
| Course and material ownership | `CourseServiceTest`, `CourseMaterialServiceTest`, `CourseRepositoryTest` | Normalized course codes, duplicate and missing courses, course-scoped documents, duplicate files, deletion ownership, persistence lookup. |
| Retrieval and search | `CourseSearchServiceTest`, `LexicalRetrievalScorerTest` | Course/document isolation, irrelevant and empty searches, ranking and stable ordering, top-K and limit boundaries, punctuation/case/plural handling. |
| Grounded answers and summaries | `GroundedQuestionServiceTest`, `SummarizationServiceTest` | Retrieval-before-generation, source validation, evidence-bounded retry, complete requested deadlock list, course-code-free retrieval, unsupported concept filtering, untrusted material framing, multi-document scope, context limits, provider timeout/unavailability. |
| Concepts and document processing | `ConceptExtractionServiceTest`, `DocumentProcessingTest`, `FlashcardMaterialPreprocessorTest` | Deterministic chunking and overlap, supported file types, hidden/traversal-like names, Unicode and line endings, OCR/header cleanup, unreadable or empty material. |
| Flashcards | `FlashcardGenerationServiceTest`, `FlashcardReviewServiceTest` | Count bounds, invalid/processing sources, grounded persistence, malformed concept/card recovery, timeout fails without retry, ratings, unauthorized card/deck operations. |
| Quizzes and grading | `QuizGenerationServiceTest`, `QuizAttemptServiceTest`, `WrongAnswerExplanationServiceTest` | Persisted duplicate candidate rejected across saved quizzes, replacement accepted, accurate saved/duplicate counts, objective grading, unanswered responses, foreign question rejection, attempt ownership, generation bounds. |
| Progress, recommendations, history, and plans | `ProgressServiceTest`, `RecommendationServiceTest`, `LearningHistoryServiceTest`, `StudyPlanningStrategyTest`, `StudyPlanServiceTest` | Empty-state accuracy, separated quiz/topic metrics, course scoping, event ordering and retention, strategy budgets, invalid date/minute/strategy inputs. |
| Agent plan and tool safety | `AgentBehavioralTest`, `AgentPlanningTest`, `AgentToolManagerTest` | Course-scoped weak-topic workflow, bounded memory, unsupported delete and grade actions, allow-list enforcement, saved content ownership, safe failures, grounded answers. |
| Provider adapters and response parsing | `OllamaLlmAdapterTest`, `GeminiLlmAdapterTest`, `PromptBuilderTest`, `StructuredResponseParserTest` | Provider-specific request mapping, unavailable-provider behavior, missing-key handling, blocked/malformed responses, prompt separation and schema aliases. |
| Web flows and output safety | `AgentControllerTest`, `QuizControllerTest`, `HistoryControllerTest`, `StudyPlanControllerTest`, `AskControllerTest`, other `web/*Test`, `TemplateSafetyTest` | Follow-up and cancellation, saved quiz results, cross-course rejection, readable/escaped activity, inline recovery, accessibility and template escaping. |
| CLI and evaluation protocol | `CliCommandTreeTest`, `MaterialSearchCommandTest`, `EvaluationSessionProtocolTest`, `EvaluationTelemetryTest` | Help and CLI validation, course-scoped CLI search, JSONL parsing/response, real OTLP export, and explicitly untraced local mode. |

## KUMA runner unit coverage

`kuma/course-demo/test_evaluate.py` verifies explicit replay confirmation, path containment under `/results`, live Judge-credit checks, D0/D1/D2 validation and defaulting, status/error classification, compact outcome records that exclude response bodies and secret request metadata, faithful difficulty/provenance on saved-Case replays, and safe source-commit/JAR SHA-256 fingerprints.

## Verification boundaries

- Mocked provider tests validate deterministic adapter contracts; they do not guarantee a cloud or local model will produce the same wording on every call.
- On December 19, I locally replayed the exact saved Inputs for official Cases 02, 03, 05, 06, 08, and selected test 09 (evidence Case 11) in the Java 21 evaluation container. This used the KUMA SDK's local-only mode, no KUMA API key, no Case generation, and no KUMA credits. Five fixture workflows completed with captured tool spans; their model spans are absent because the isolated evaluation adapter handled those synthetic operations deterministically. Case 06 used Gemini and completed with a source-linked mastery update. A focused follow-up rebuilt the KUMA image with the revised JAR, reran the exact Case 11 prompt, and matched the complete expected response in the Java 21 container. This remains local behavior evidence, not a Judge result.
- The latest selected official ten are seven `pass` and three `issue`, after the approved Case 11 replay. Case 11 reused the saved Case and passed with high confidence, zero issues, and zero evidence gaps; claim coverage remained unavailable. This official replay used one Judge credit and no Case-generation credit. Future verification must replay saved Cases only; do not generate replacements. Each Judge-credit operation requires the user's separate approval.
- KUMA's official Cases and Judge reports are recorded separately in the Stage 3 report. KUMA issue or evidence-gap findings are retained even when local tests pass.
- Browser screenshots and manual layout checks are evidence of the captured screen only; they do not replace service or controller tests.
