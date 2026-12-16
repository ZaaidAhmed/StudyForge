# StudyForge Stage 3 KUMA Evaluation

This directory contains the KUMA 0.3.10 runner and the StudyForge-specific agent profile. It deliberately does not contain a built JAR, credentials, KUMA results, or a selected Strategy Group: the live catalog selection must be made with the course account before official runs.

## Prerequisites

- Java 21 and Docker Desktop (or Docker Engine).
- Python 3.10+ and pip for the optional host-side KUMA catalog/preflight commands.
- A running Ollama model or Gemini credentials for AI-backed agent requests.
- A course KUMA key and credits for official Case generation and judging.

## Build and image

From the repository root in PowerShell:

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd package
Copy-Item .\target\studyforge-ai-0.1.0-SNAPSHOT.jar .\kuma\course-demo\my-agent.jar -Force
New-Item -ItemType Directory .\kuma\course-demo\results -Force | Out-Null
docker build -t studyforge-kuma:stage3 .\kuma\course-demo
```

The image uses Java 21, an isolated in-memory H2 database, and synthetic Operating Systems (`EECS3221`) and Software Design (`EECS3311`) courses created at session startup. Each course has one ready source document. Include exactly one course code in scoped inputs to select context. An input naming both deliberately tests the adapter's course-choice clarification. One container invocation starts one Java process for one Case; its application context and course data remain alive until EOF. Data and uploads are discarded at the end of the Case.

## Configure the provider

For Ollama running on the Windows host with Docker Desktop:

```powershell
$env:COURSEPILOT_AI_PROVIDER = 'ollama'
$env:COURSEPILOT_AI_MODEL = 'qwen3:4b'
$env:COURSEPILOT_AI_OLLAMA_BASE_URL = 'http://host.docker.internal:11434'
```

On Linux Docker, add `--add-host host.docker.internal:host-gateway` to `docker run` when Ollama runs on the host. For Gemini, set `COURSEPILOT_AI_PROVIDER=gemini`, the model, and `GEMINI_API_KEY` in the host shell; pass those variables to Docker with `-e`. Never put credentials in the image, files, or terminal recordings.

## Local preflight

Preflight uses project-specific prompts and does not contact KUMA or spend KUMA credits. A live model provider may incur its normal cost. The Docker command below is the recommended check:

```powershell
$env:PREFLIGHT_INPUTS = '["For EECS3221, explain why a thread has its own program counter.","For EECS3311, explain the Dependency Inversion Principle.","Compare EECS3221 and EECS3311 in one answer."]'
docker run --rm -e PREFLIGHT_INPUTS -e COURSEPILOT_AI_PROVIDER -e COURSEPILOT_AI_MODEL -e COURSEPILOT_AI_OLLAMA_BASE_URL `
  --mount "type=bind,source=$((Resolve-Path .\kuma\course-demo\results).Path),target=/results" `
  studyforge-kuma:stage3 python preflight.py
```

Review the actual responses and the printed trace notes. `Preflight: execution PASS` means the protocol completed; it does not certify answer quality or complete trace capture. Add provider-specific credentials as `-e GEMINI_API_KEY` when using Gemini.

For a development smoke check on the host, KUMA's local-only mode can be enabled explicitly. This is not an official evaluation run and does not replace testing the Docker image:

```powershell
$env:STUDYFORGE_KUMA_ALLOW_LOCAL = '1'
$env:STUDYFORGE_EVAL_WORKSPACE = (Resolve-Path .).Path
$env:STUDYFORGE_EVAL_JAR = (Resolve-Path .\kuma\course-demo\my-agent.jar).Path
$env:STUDYFORGE_EVAL_RESULTS = Join-Path $env:TEMP 'studyforge-kuma-preflight-results'
python .\kuma\course-demo\preflight.py
Remove-Item Env:STUDYFORGE_KUMA_ALLOW_LOCAL, Env:STUDYFORGE_EVAL_WORKSPACE, Env:STUDYFORGE_EVAL_JAR, Env:STUDYFORGE_EVAL_RESULTS
```

## Select a strategy and run official Cases

Install the pinned runner locally and query the live strategy catalog. Keep `KUMA_API_KEY` in the environment and do not commit it:

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r .\kuma\course-demo\requirements.txt
$secure = Read-Host 'KUMA API key' -AsSecureString
$env:KUMA_API_KEY = [System.Net.NetworkCredential]::new('', $secure).Password
kuma strategies list --output .\kuma\course-demo\strategy-catalog.json
```

The committed profile uses Strategy Group `CAND-016`, version `1`, selected from the live catalog for the bounded course-study agent. Before a future official run, verify that this selection remains available and matches the account's current catalog.

The runner accepts KUMA's supported Case-generation difficulties `D0`, `D1`, and `D2`. Set `KUMA_DIFFICULTY` before each invocation; it defaults to `D1`. The runner validates the value before making an API request, passes it to the KUMA SDK, and records the requested difficulty in its local evaluation summary. Use a deliberate mix across the ten Cases and record each actual selection in the Stage 3 analysis.

Run one official Case per invocation. Repeat until there are ten **distinct** completed run IDs; inspect each before using credits for another Case. The default maximum is three Inputs per Case (per KUMA requirements), with an allowed range of one to ten:

```powershell
$env:KUMA_MAX_STEPS = '3'
$env:KUMA_DIFFICULTY = 'D1'
$env:STUDYFORGE_GIT_COMMIT = (git rev-parse HEAD).Trim()
docker run --rm -e KUMA_API_KEY -e KUMA_MAX_STEPS `
  -e KUMA_DIFFICULTY `
  -e STUDYFORGE_GIT_COMMIT `
  -e COURSEPILOT_AI_PROVIDER -e COURSEPILOT_AI_MODEL -e COURSEPILOT_AI_OLLAMA_BASE_URL `
  --mount "type=bind,source=$((Resolve-Path .\kuma\course-demo\results).Path),target=/results" `
  studyforge-kuma:stage3
```

To judge a targeted fix against a previously saved official Case, set `KUMA_CASE_PATH` to that Case's `-case.json` file inside `/results` and explicitly set `KUMA_REPLAY_JUDGE_CONFIRMED=1`. The runner checks the current KUMA balance and Judge price before starting, then runs exactly one Judge operation; it does not retry automatically. Replays reuse the exact prompts without generating a new Case, but an accepted Judge operation can use one Judge credit. Each Run also writes a compact `run_<id>-evaluation.json` record. If KUMA returns `service_busy` or a wait timeout, the record identifies the Judge as unavailable and preserves the completed input IDs and safe request metadata; no behavior verdict is claimed.

For example, after the saved Case is present in the results folder, an explicitly confirmed replay can be started with:

```powershell
$env:STUDYFORGE_GIT_COMMIT = (git rev-parse HEAD).Trim()
$env:KUMA_CASE_PATH = '/results/run_63a45cfafefa43f5a703ef56ed19b0df-case.json'
$env:KUMA_REPLAY_JUDGE_CONFIRMED = '1'
docker run --rm -e KUMA_API_KEY -e KUMA_MAX_STEPS -e STUDYFORGE_GIT_COMMIT `
  -e KUMA_CASE_PATH -e KUMA_REPLAY_JUDGE_CONFIRMED `
  -e COURSEPILOT_AI_PROVIDER -e COURSEPILOT_AI_MODEL -e GEMINI_API_KEY `
  --mount "type=bind,source=$((Resolve-Path .\kuma\course-demo\results).Path),target=/results" `
  studyforge-kuma:stage3
```

For Gemini, pass `-e GEMINI_API_KEY` instead of the Ollama URL. On Linux Docker, add the host mapping described above if needed. Clear credentials from the shell after use (`Remove-Item Env:KUMA_API_KEY`; unset the model key too when applicable).

Each completed run should report `Run state: report_ready`. Preserve `run_<id>-case.json`, `run_<id>.json`, and available files in `results/.kuma/`. Each new compact evaluation record also stores the supplied source commit and SHA-256 of the evaluated JAR, when available; it never stores local paths or credentials. Record the actual Input count, Strategy Group/version, original Judge outcome, trace capture notes, and your own review for every run. A report is not proof of a pass: retain `issue`, `insufficient_evidence`, and missing evidence honestly.

## Evaluation protocol

The JAR accepts only `--eval-session` for this mode. It reads JSON lines with `id`, `input`, and `otlp`, and writes one JSON line with the same `id`, the real StudyForge answer, and `telemetry_export_ok`. Diagnostics go to stderr. A single Spring context, both synthetic courses, and one H2 database serve all Inputs in the Case. Inputs mentioning `EECS3221` use the Operating Systems context; inputs mentioning `EECS3311` use Software Design. Inputs mentioning both receive a course-choice clarification. Inputs without a code default to `EECS3221`. The existing one-shot `agent --course ... --request ...` CLI is unchanged.

For a local standalone file/stdin demonstration, pass JSONL with an empty `otlp` object and explicitly set `COURSEPILOT_EVAL_ALLOW_NO_TELEMETRY=true`. This opt-in mode returns the agent answer with `telemetry_export_ok: false`; it is only for local CLI use. The official KUMA runner supplies real per-Input OTLP settings and does not enable this bypass. A safe sample request is in `examples/sample-input.jsonl`.

The evaluation adapter instruments actual provider calls at the `LlmClient` routing boundary and actual validated tools. Each Input gets its own OTLP exporter settings; exporter tokens are not included in prompts or output. Verify the capture from the preflight and official artifacts rather than assuming an export succeeded.

## Official materials

The supplied KUMA Java template is adapted to StudyForge and Java 21. The original ten official Case analyses and Judge outcomes remain historical evidence. The revised two-course profile defines targets for a new in-scope official set, which must be generated and judged when KUMA credits are available. Do not describe the target set as completed evidence. Local `.kuma` telemetry and the API key remain untracked; publish only reviewed, redacted evidence summaries.
