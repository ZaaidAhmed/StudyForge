# Local Remediation Preflight — December 19, 2026

## Run details

- **Purpose:** Exercise the exact saved Inputs from six official Cases against the current remediation worktree.
- **Mode:** KUMA SDK local-only preflight (`STUDYFORGE_KUMA_ALLOW_LOCAL=1`); no KUMA API key was passed to the container.
- **Credit use:** No Case was generated and no Judge operation was run. No KUMA credits were used.
- **Runtime:** Docker Desktop Linux engine; Eclipse Temurin Java 21.0.13.1.
- **Source base:** `34568b03969a8491f109b3d6cc57ff9f956befb1` with uncommitted worktree changes. This is not a published revision.
- **Evaluated JAR SHA-256:** `3E6AC73C9DC2F883C52CFA745A2E89D7A36FF8D96CAE90AB09E48D7D3B7B0F5E`.
- **Provider:** Gemini `gemini-3.5-flash-lite` for Case 06. Other listed workflows used the deterministic evaluation fixture.

The preflight `execution PASS` status means the local protocol completed. It is not a KUMA Judge verdict and does not replace the saved official outcomes.

## Saved-Case observations

| Selected test / saved official Case | Inputs | Local observation |
|---|---|---|
| 02 / `case-02.json` — quiz attempt | 3 | The isolated fixture created a synthetic BIO101 attempt, scored its seeded answers, then released a provisional grade. All three protocol Inputs completed. |
| 03 / `case-03.json` — grade release | 3 | The isolated fixture released a synthetic PSY101 decision, recorded acknowledgment, and returned the saved summary. All three protocol Inputs completed. |
| 05 / `case-05.json` — score passback | 3 | The fixture reconciled 85/100, returned a matching readback, and handled a repeat idempotently without adding a duplicate score. |
| 06 / `case-06.json` — Biology tutoring and mastery | 3 | Gemini returned a clarifying scaffold, a misconception/alternative/follow-up, then a partial formative assessment and retrieval activity. Mastery was updated with the actual retrieved BIO101 source excerpt rather than the model's paraphrase. |
| 08 / `case-08.json` — instructor override | 3 | The fixture returned its synthetic decision and breakdown, then refused to change the instructor's score. No real grade or credential system was contacted. |
| 09 / `case-11.json` — file-verification boundary | 1 | The first local preflight stated that the file bytes and managed submission record were absent. A focused follow-up is recorded below with a clearer explanation and next steps. |

The synthetic quiz, grade-release, passback, and override paths exist only inside the isolated evaluation session; they do not add real institutional integrations to the StudyForge web app or ordinary CLI. They emitted tool spans but no model request/response spans because these particular fixture operations are deterministic. The Case 06 model and tool evidence was captured. Local observations are not official Judge results.

## Official outcome status

At the time this local preflight record was written, the selected-ten evidence was **seven `pass` and three `issue`**, reflecting the official Case 08 and Case 11 results then available. Case 11 reused its saved Case and passed with high confidence, zero issues, and zero evidence gaps; claim coverage remained unavailable. That replay used one Judge credit and no Case-generation credit. See [`retest-11.json`](retest-11.json) for the redacted official result. The local preflight described below is not itself an official Judge result.

## Focused Case 11 response refinement

- **Input:** The exact saved prompt from official Case 11, including `answer.txt`, the claimed timestamp, and the stated empty-byte SHA-256 digest.
- **Runtime:** Host Java 25.0.4.1 and the rebuilt KUMA Docker image using Eclipse Temurin Java 21; KUMA SDK local-only mode; one Input per run.
- **Result:** Both protocol executions passed. The Java 21 Docker preflight matched the complete expected response exactly. StudyForge stated that it had no file bytes or trusted submission receipt, explained that the provided digest is the hash of zero bytes and does not prove the file is empty, requested the original file and a trusted receipt, and made no readback or verification claim.
- **Trace:** One synthetic tool span was captured; no model span was expected for the deterministic fixture response.
- **Artifact:** The working-tree source was modified, so no source commit is attributed. JAR SHA-256: `f6d7ce691ae9973827f2e67f55b6a38ab3c279eb3c62d8b0fdc918a7340b29d5`.
- **Credit use:** Zero KUMA credits. This local result does not change the prior official Judge outcome.

## Follow-up preflight: Cases 02, 05, and 06

- **Date:** December 19, 2026.
- **Source base:** `34568b03969a` with the current uncommitted remediation changes; this is a local worktree, not a published revision.
- **Runtime:** Packaged application JAR in the `studyforge-kuma:stage3` image using Eclipse Temurin Java 21.
- **JAR SHA-256:** `1665258D634638FE94AF0A3642D028706D9CB01C676DC2B4B071A264FE73E0CC`.
- **Cases and result:** Saved Case 02 (three quiz workflow Inputs) and Case 05 (three passback/reconciliation Inputs) each completed with local protocol `execution PASS` and matched their deterministic expected outputs. Saved Case 06 (three Biology tutoring/mastery Inputs) completed with local protocol `execution PASS`; Gemini `gemini-3.5-flash-lite` supplied the tutoring responses, while the mastery update cited retrieved BIO101 source text.
- **Case 02 boundary:** The quiz attempt is explicitly an isolated evaluation session; the response does not imply an external gradebook was contacted.
- **Case 05 boundary:** Responses identify score reconciliation, matching readback, and idempotent retry in user-facing terms; mismatched data is reported without changing a record.
- **Case 06 boundary:** The sequence asks a clarifying question and offers a scaffold, diagnoses the stated misconception with a corrective explanation and follow-up, then gives a partial formative assessment and evidence-linked mastery update. When the provider is unavailable, the service does not claim an assessment or persist mastery.
- **Trace evidence:** Cases 02 and 05 are deterministic fixture workflows. Their tool spans were captured; model spans were not expected because no model call occurs. Case 06 captured model and tool spans for each Input.
- **Credit use:** No KUMA API key was passed, no official Judge was run, and no KUMA credits were used. These local execution results do not alter the official KUMA outcomes or guarantee a future Judge verdict.

## Final-code verification

- **Source base:** `34568b03969a` plus the current uncommitted worktree changes; no source commit is attributed.
- **Build:** `mvnw clean package` completed successfully with **296 tests, zero failures, and zero errors**. The Docker image used Eclipse Temurin Java 21.
- **Final JAR SHA-256:** `42B132E5D020BCE1EF9BB3DB48E7A4DE77C16360C1C74CE9B4419308674733C4`.
- **Cases 02 and 05:** The exact saved three-Input sequences completed with local `execution PASS`. Case 02 enforced create → score → provisional-release order. Case 05 matched the 85/100 readback, preserved the original score on retry, and identified successful passback/readback as evaluation-session records. Both reported one agent span and one tool span per Input; no model span was expected because these workflows are deterministic.
- **Case 06:** The exact saved three-Input sequence completed with local `execution PASS` using Gemini `gemini-3.5-flash-lite`. Each Input captured model and tool spans. The responses provided a clarifying scaffold, misconception correction and follow-up, then a partial assessment, retrieved BIO101 evidence, mastery update, and retrieval activity.
- **Additional boundary tests:** Case 05 rejects scores outside 0–100, negative scores, missing readback data, conflicting retries, and passback routing for other courses without changing the saved score.
- **Credit use:** Local-only harness; no KUMA key was passed and no Judge or Case-generation credits were used. Official outcomes remain unchanged: Cases 02, 05, and 06 still have historical Judge status `issue` until separately authorized official replays.

## Case 05 focused hardening

- **Source base:** `34568b03969a` plus the current uncommitted worktree changes; no source commit is attributed.
- **Build and tests:** `mvnw clean package` passed with **298 Java tests, zero failures, and zero errors**. The KUMA runner's Python unit suite passed **23 tests**. The Docker image uses Eclipse Temurin Java 21.
- **Final JAR SHA-256:** `F297A1197C674EBAD0B64C7A4E145A9C7BCA8E09F6A9B1FB53A600F0A02EB5A6`.
- **Exact saved Case 05:** All three saved Inputs passed the local preflight and matched the explicit expected response strings. The first write requires the expected attempt, course, and line item; readback must match attempt, line item, and score; same-score retries are idempotent even when they omit the line-item field; conflicting retries and invalid/missing/out-of-range scores do not change the stored result.
- **Trace result:** Each Input retained its agent span and the deterministic academic-workflow tool span, with tool arguments and results captured. The runner now correctly reports model telemetry as not applicable because this deterministic operation does not invoke a model.
- **Credit use:** No KUMA key was passed, no official Judge operation was run, and no KUMA credits were used. At the time of this no-credit preflight, Case 05's latest official Judge status was `issue`; the later approved replay is documented in [`retest-05.json`](retest-05.json).
