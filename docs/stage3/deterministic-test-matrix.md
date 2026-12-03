# Deterministic verification matrix

## Recorded run

- Verification date: December 3, 2026 (America/Toronto)
- Runtime: Temurin Java 21.0.12.1
- Command: `./mvnw clean test` (`.\mvnw.cmd clean test` on Windows PowerShell)
- Result: **232 tests, 0 failures, 0 errors, 0 skipped**
- Package command: `./mvnw package` (`.\mvnw.cmd package` on Windows PowerShell)
- Result: **BUILD SUCCESS**; executable Spring Boot JAR created.
- KUMA runner unit command: `python -m unittest -v test_evaluate.py` from `kuma/course-demo`
- Result: **18 tests passed**.

These results apply to the current local worktree, including the F09 safety fix, evaluation adapter, explicit refusals for unsupported grade and credential administration, and grounding regressions found during KUMA replay. Grounded answers now reject retrieval supported only by generic tutoring-instruction terms and reject generated key concepts that do not overlap the selected source text. The agent now ignores instructions inside fenced quoted content when classifying the user's requested action; a gradebook-reconciliation prompt containing a fenced deletion instruction is refused as gradebook work and does not invoke a deletion path. KUMA replay records preserve the original Case difficulty and identify the source Run. They must not be attributed to a published commit until the same revision is committed and checked in CI. The build reports existing deprecation and Mockito agent warnings; they did not fail the build. No line-coverage percentage is claimed because this verification run did not generate a coverage report.

## Coverage map

| Deterministic area | Test sources | Representative verification |
| --- | --- | --- |
| Course and material ownership | `CourseServiceTest`, `CourseMaterialServiceTest`, `CourseRepositoryTest` | Normalized course codes, duplicate and missing courses, course-scoped documents, duplicate files, deletion ownership, persistence lookup. |
| Retrieval and search | `CourseSearchServiceTest`, `LexicalRetrievalScorerTest` | Course/document isolation, irrelevant and empty searches, ranking and stable ordering, top-K and limit boundaries, punctuation/case/plural handling. |
| Grounded answers and summaries | `GroundedQuestionServiceTest`, `SummarizationServiceTest` | Retrieval-before-generation, source validation, insufficient evidence, untrusted material framing, multi-document scope, context limits, overlong topics, provider timeout/unavailability. |
| Concepts and document processing | `ConceptExtractionServiceTest`, `DocumentProcessingTest`, `FlashcardMaterialPreprocessorTest` | Deterministic chunking and overlap, supported file types, hidden/traversal-like names, Unicode and line endings, OCR/header cleanup, unreadable or empty material. |
| Flashcards | `FlashcardGenerationServiceTest`, `FlashcardReviewServiceTest` | Count bounds, invalid/processing sources, grounded persistence, malformed-generation recovery, ratings, unauthorized card/deck operations. |
| Quizzes and grading | `QuizGenerationServiceTest`, `QuizAttemptServiceTest`, `WrongAnswerExplanationServiceTest` | Objective grading, unanswered responses, legacy short-answer fallback, foreign question rejection, attempt ownership, correct quiz-generation bounds, stored-answer F10 ownership. |
| Progress, recommendations, history, and plans | `ProgressServiceTest`, `RecommendationServiceTest`, `LearningHistoryServiceTest`, `StudyPlanningStrategyTest`, `StudyPlanServiceTest` | Empty-state accuracy, separated quiz/topic metrics, course scoping, event ordering and retention, strategy budgets, invalid date/minute/strategy inputs. |
| Agent plan and tool safety | `AgentBehavioralTest`, `AgentPlanningTest`, `AgentToolManagerTest` | Course-scoped weak-topic workflow, bounded memory, unsupported delete and grade actions, allow-list enforcement, saved content ownership, safe failures, grounded answers. |
| Provider adapters and response parsing | `OllamaLlmAdapterTest`, `GeminiLlmAdapterTest`, `PromptBuilderTest`, `StructuredResponseParserTest` | Provider-specific request mapping, unavailable-provider behavior, missing-key handling, blocked/malformed responses, prompt separation and schema aliases. |
| Web flows and output safety | `AgentControllerTest`, `QuizControllerTest`, `HistoryControllerTest`, `StudyPlanControllerTest`, `AskControllerTest`, other `web/*Test`, `TemplateSafetyTest` | Follow-up and cancellation, saved quiz results, cross-course rejection, readable/escaped activity, inline recovery, accessibility and template escaping. |
| CLI and evaluation protocol | `CliCommandTreeTest`, `MaterialSearchCommandTest`, `EvaluationSessionProtocolTest`, `EvaluationTelemetryTest` | Help and CLI validation, course-scoped CLI search, JSONL parsing/response, real OTLP export, and explicitly untraced local mode. |

## KUMA runner unit coverage

`kuma/course-demo/test_evaluate.py` verifies explicit replay confirmation, path containment under `/results`, live Judge-credit checks, D0/D1/D2 validation and defaulting, status/error classification, compact outcome records that exclude response bodies and secret request metadata, faithful difficulty/provenance on saved-Case replays, and safe source-commit/JAR SHA-256 fingerprints.

## Verification boundaries

- Mocked provider tests validate deterministic adapter contracts; they do not guarantee a cloud or local model will produce the same wording on every call.
- A local Ollama preflight checks the current packaged CLI and telemetry path, but it is not an official KUMA Case or Judge result.
- KUMA's official Cases and Judge reports are recorded separately in the Stage 3 report. KUMA issue or evidence-gap findings are retained even when local tests pass.
- Browser screenshots and manual layout checks are evidence of the captured screen only; they do not replace service or controller tests.
