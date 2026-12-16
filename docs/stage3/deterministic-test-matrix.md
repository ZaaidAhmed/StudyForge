# Deterministic verification matrix

## Recorded run

- Verification date: December 15, 2026 (America/Toronto)
- Runtime: Eclipse Temurin OpenJDK 25.0.4.1; Maven compiles with `--release 21`.
- Command: `./mvnw clean package` (`.\mvnw.cmd clean package` on Windows PowerShell)
- Result: **246 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**; executable Spring Boot JAR created.
- KUMA runner unit command: `python -m unittest -v test_evaluate.py` from `kuma/course-demo`
- Result: **18 tests passed**.

The clean package was rerun after commit `e1683f978553590a66308d5c4414c1b52137e249`; the GitHub Actions Java 21 verification for that published revision also passed (run [49708513685](https://github.com/ZaaidAhmed/StudyForge/actions/runs/49708513685)). New tests cover evidence-bounded retries for grounded Q&A, completeness of the four deadlock conditions, retrieval that excludes course-code metadata, flashcard concept-extraction recovery without retrying timeouts, persisted quiz duplicate rejection, and user-visible duplicate counts. The agent still ignores instructions inside fenced quoted content when classifying the user's requested action. KUMA replay records preserve original Case difficulty and identify the source Run. These deterministic results do not convert local preflight scenarios into official KUMA Case or Judge outcomes. The build reports existing deprecation and Mockito agent warnings; they did not fail the build. No line-coverage percentage is claimed because this verification run did not generate a coverage report.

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
- A local Gemini preflight exercised the current packaged CLI and telemetry path on December 15; it is not an official KUMA Case or Judge result. The KUMA account had zero available credits, so the repaired targets could not be replayed through the official Judge.
- KUMA's official Cases and Judge reports are recorded separately in the Stage 3 report. KUMA issue or evidence-gap findings are retained even when local tests pass.
- Browser screenshots and manual layout checks are evidence of the captured screen only; they do not replace service or controller tests.
