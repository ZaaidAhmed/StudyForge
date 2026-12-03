# Stage 1-3 Submission Requirements Crosswalk

This crosswalk links the overall project instructions and Stage 3 assignment to repository evidence. "Verified" means an execution or artifact was checked; it does not guarantee a grade or claim that external access was independently confirmed.

| Requirement | Evidence in this repository | Status / qualification |
|---|---|---|
| Stage 1 project scope, features, use cases, UML, design decisions, and feature traceability | [`docs/stage1/`](../stage1/), [`Stage2-report.pdf`](../../Stage2-report.pdf) | Retained design baseline; Stage 2 report records implementation mapping and changes. |
| Stage 2 source, build/run instructions, AI tools/models, representative collaboration, and design changes | Source tree, [`README.md`](../../README.md), [`docs/stage2/ai-collaboration-log.md`](../stage2/ai-collaboration-log.md), [`Stage2-report.pdf`](../../Stage2-report.pdf) | Present. Stage 2 records remain linked; this report does not replace them. |
| Stage 3 local setup, evaluated Java agent, commit, build/configuration/run commands | [`README.md`](../../README.md), [`kuma/course-demo/README.md`](../../kuma/course-demo/README.md), Section 1 of [`stage3-report.md`](stage3-report.md) | Current source commit and JAR fingerprint are recorded for the final build. Original KUMA runs lack per-run source/JAR fingerprints; disclosed in report. |
| Codex mandatory collaboration: repository review, integration, local build/run, human review | Section 2 of [`stage3-report.md`](stage3-report.md) | Representative prompts, Codex contribution, my review, and outcomes are recorded; no credentials included. |
| Deterministic unit/integration tests: normal, boundaries, invalid input, failures, component interactions | [`deterministic-test-matrix.md`](deterministic-test-matrix.md), source test tree | 232 Java tests and 18 KUMA-runner Python tests recorded for the final worktree. |
| Behavioral requirements with expected/prohibited behavior | [`kuma/course-demo/requirement.md`](../../kuma/course-demo/requirement.md), [`behavioral-test-catalog.md`](behavioral-test-catalog.md) | Eight BRs and sixteen complementary behavioral cases are mapped. |
| Ten distinct official KUMA Cases; actual inputs, difficulty, Strategy Group/version, saved results | [`kuma-case-analyses.md`](kuma-case-analyses.md), [`evidence/`](evidence/) | Ten distinct report-ready official Runs, three Inputs each; two difficulty values were absent from local records. |
| Individual comparison of expected vs actual, Judge findings, own judgment, evidence gaps | [`kuma-case-analyses.md`](kuma-case-analyses.md) and per-Case JSON summaries | One Judge pass, nine issues; all high confidence; zero listed Judge evidence gaps, but Judge claim coverage was unavailable. |
| Analyze important failures and improve/retest | Cases 02-05 and 08 in [`kuma-case-analyses.md`](kuma-case-analyses.md); tests in `src/test/`; retest evidence in [`retest-08.json`](evidence/retest-08.json) | Code fixes and local regressions are recorded. One official post-fix Judge replay was completed; remaining KUMA credits were exhausted. |
| Full project final submission: source, automated tests, Stage 1/2 records, Stage 3 report, setup and accessible demos | Repository root, Stage 1/2 docs, [`Stage2-report.pdf`](../../Stage2-report.pdf), Stage 2 video index, [`stage3-report.pdf`](stage3-report.pdf) | Present in the submission repository. Instructor/TA access depends on course-account permissions and remains externally controlled. |

## Evidence boundaries

- The official raw Case, Judge, and trace files remain in ignored `kuma/course-demo/results/`; the published evidence summaries are redacted. The local KUMA key, provider keys, account metadata, and raw telemetry are excluded.
- The ten official Cases were generated against an Operating Systems fixture, but many requested other subjects or institution/credential systems. My analyses separate scope mismatch from actual agent defects.
- The original official artifacts do not record the exact Git commit or JAR SHA-256 for each execution. The updated runner records both for future runs; prior source attribution cannot be reconstructed reliably.
- Instructor/TA access to the GitHub repository is an external account setting and is not asserted as verified here.
