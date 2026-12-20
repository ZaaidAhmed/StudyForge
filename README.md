# StudyForge AI

StudyForge is a course-scoped study workspace for importing materials, asking grounded questions, generating practice content, tracking learning activity, and planning study sessions. The web application uses Spring MVC and Thymeleaf; the CLI uses Picocli. Both share the same services and local H2 database.

## Contents

- [Quick evaluation guide](#quick-evaluation-guide)
- [Start here](#start-here)
- [Run the web application](#run-the-web-application)
- [Run the CLI](#run-the-cli)
- [F01-F15 feature and CLI guide](#f01-f15-feature-and-cli-guide)
- [Choose a local or hosted AI provider](#choose-a-local-or-hosted-ai-provider)
- [Project map](#project-map)
- [Design and demonstration documentation](#design-and-demonstration-documentation)
- [Configuration and data](#configuration-and-data)
- [Stage 3 KUMA evaluation](#stage-3-kuma-evaluation)
- [Limitations](#limitations)

## Quick evaluation guide

For a fast review of the submitted project:

1. Read the [Stage 2 report with video-derived CLI evidence](Stage2-report.pdf) for feature mapping, architecture, design changes, and verification results.
2. Use the [F01-F15 demonstration index](docs/stage2/demo-index.md) to open the feature videos. The index identifies GUI-only workflows and CLI coverage.
3. To run StudyForge locally, follow [Run the web application](#run-the-web-application). The course workspace opens at [http://localhost:8080](http://localhost:8080).
4. To inspect the command-line workflows, follow [Run the CLI](#run-the-cli), then use the [F01-F15 command guide](#f01-f15-feature-and-cli-guide).
5. For Stage 3 testing, read the [Stage 3 report](docs/stage3/stage3-report.pdf), the [ten KUMA Case analyses](docs/stage3/kuma-case-analyses.md), and the [deterministic test matrix](docs/stage3/deterministic-test-matrix.md).

The [105-page PDF report](Stage2-report.pdf) is the complete Stage 2 report. Its appendix includes frames from the linked feature videos, supplemental frames from the newly supplied CLI recordings, and two clearly labeled direct CLI captures for F07 flashcard listing and review. The report ends with a three-page CLI evidence index (PDF pages 21-23, before the CLI screenshots) describing all 82 CLI evidence pages and giving both PDF and CLI appendix page numbers. No editable Markdown report source is retained in the repository.

## Start here

### Clone the repository

```powershell
git clone https://github.com/ZaaidAhmed/StudyForge.git
Set-Location StudyForge
```

```bash
git clone https://github.com/ZaaidAhmed/StudyForge.git
cd StudyForge
```

### Requirements

- A Java 21 JDK (not only a JRE).
- Git.
- Network access on the first wrapper run so it can download the pinned Maven distribution and project dependencies.

You do not need to install Maven: the repository includes the Maven Wrapper. No Node.js, Docker, or external database server is needed to run StudyForge. Node.js is only needed for the optional browser demo recorder in `scripts/`. An AI provider is optional for starting the app; AI-backed actions need a reachable Ollama instance or configured Gemini credentials.

### Windows PowerShell

Run these commands from the cloned repository root. Check that Java 21 is active, then build and test:

```powershell
java -version
.\mvnw.cmd clean test
.\mvnw.cmd package
```

If `java -version` does not show version 21, install a Java 21 JDK and set `JAVA_HOME` to its installation directory. For example, replace the placeholder below with your actual JDK path:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
```

### macOS or Linux

```bash
java -version
./mvnw clean test
./mvnw package
```

The wrapper pins Maven 3.9.16 and downloads it on first use. If your checkout does not preserve the Unix executable bit, run `chmod +x mvnw` once. Contributors with Maven installed may use `mvn clean test` and `mvn package` instead. Packaging creates `target/studyforge-ai-0.1.0-SNAPSHOT.jar`.

## Run the web application

From the repository root:

```text
.\mvnw.cmd spring-boot:run
```

On macOS/Linux, use `./mvnw spring-boot:run`.

Open [http://localhost:8080](http://localhost:8080), choose a course, and use its materials and study tools. Stop the server with `Ctrl+C`.

To run the packaged JAR instead:

```text
java -jar target/studyforge-ai-0.1.0-SNAPSHOT.jar
```

The web app listens on port 8080 by default. You can open the home page without setting up AI; AI-powered actions show provider errors or unavailable status until a provider is reachable.

## Run the CLI

Build the JAR first with `.\mvnw.cmd package` on PowerShell or `./mvnw package` on macOS/Linux. Run CLI commands from the repository root so the CLI uses the same `.env`, H2 database, and uploaded files as the web app.

### Windows PowerShell launcher

Define this function once in the current PowerShell window:

```powershell
function sf {
    & java '-Dspring.main.web-application-type=none' '-Dspring.profiles.active=cli' `
        -jar '.\target\studyforge-ai-0.1.0-SNAPSHOT.jar' @args
}
```

### macOS/Linux launcher

Define this function once in the current terminal:

```bash
sf() {
  java -Dspring.main.web-application-type=none \
    -Dspring.profiles.active=cli \
    -jar target/studyforge-ai-0.1.0-SNAPSHOT.jar "$@"
}
```

Check the available commands and options:

```text
sf --help
sf course --help
sf material --help
sf study-plan create --help
```

### First course and sample material

This optional walkthrough creates a course and imports the included, non-sensitive sample notes. Choose a different course code if `SFDEMO01` already exists in your local database.

PowerShell:

```powershell
sf course create --code SFDEMO01 --name "StudyForge Demo Course"
sf course list
sf material add --course SFDEMO01 --file .\scripts\demo-fixtures\quick-reference.txt
sf material list --course SFDEMO01
```

The import command prints the new material ID and chunk count. Copy that ID from the output or `material list`; use it for commands that require `--document`. The sample workflow uses deterministic import and listing and does not require an AI provider. To run the same commands on macOS/Linux, use the `sf` Bash function above and the path `scripts/demo-fixtures/quick-reference.txt`.

For example, after noting the document ID, try a grounded question when a provider is configured:

```text
sf ask --course SFDEMO01 --question "What is the main idea in this material?"
```

Start by checking your course code and the material IDs in that course:

```text
sf course list
sf course show --course EECS3221
sf material list --course EECS3221
```

Use a document ID returned by `material list` for commands that take `--document`. Replace the sample course code and IDs below with values from your own course.

## F01-F15 feature and CLI guide

These are the CLI commands implemented by the application. F09 and F10 are GUI-only workflows; F15 uses environment configuration because the CLI has no provider-switch subcommand.

| Feature | CLI commands | Notes |
|---|---|---|
| F01 - Course management | `sf course list`; `sf course create --code EECS3311 --name "Software Design"`; `sf course show --course EECS3311` | Create, list, and show courses. |
| F02 - Material import and processing | `sf material add --course EECS3221 --file .\notes.md`; `sf material list --course EECS3221`; `sf material show --course EECS3221 --id 8` | Add accepts PDF, TXT, and Markdown files. Use the ID shown by `material list`. |
| F03 - Material search | `sf material search --course EECS3221 --query "CPU scheduling" --limit 5` | `--limit` is optional; the default is 5 and the maximum is 20. |
| F04 - Grounded course Q&A | `sf ask --course EECS3221 --question "What is a thread?"` | Answers from the selected course's available material. |
| F05 - Document and topic summaries | `sf summary document --course EECS3221 --document 8`; `sf summary topic --course EECS3221 --topic "CPU scheduling"` | Document IDs come from `material list`. |
| F06 - Concept extraction | `sf concepts extract --course EECS3221 --document 8` | Extracts concepts from one ready document. |
| F07 - Flashcards | `sf flashcards generate --course EECS3221 --document 8 --count 10`; `sf flashcards list --course EECS3221`; `sf flashcards review --course EECS3221 --card 1 --rating GOOD` | Ratings: `INCORRECT`, `HARD`, `GOOD`, or `EASY`. |
| F08 - Quiz generation | `sf quiz generate --course EECS3221 --document 8 --count 10`; `sf quiz list --course EECS3221` | CLI generates and lists quizzes. Quiz-taking is F09. |
| F09 - Quiz taking and grading | No CLI command | Take and submit quizzes in the web application. |
| F10 - Wrong-answer explanation | No CLI command | Request an explanation from an incorrect answer in the web quiz results. |
| F11 - Progress and weak topics | `sf progress --course EECS3221` | Reports the course progress summary and topic results. |
| F12 - Study plans | `sf study-plan create --course EECS3221 --start 2026-11-05 --target 2026-11-19 --minutes 120 --strategy BALANCED`; `sf study-plan list --course EECS3221` | Strategies: `BALANCED`, `WEAK_TOPIC_FOCUSED`, or `EXAM_CRAM` (shown as Exam focused in the UI). |
| F13 - Recommendations and agent assistance | `sf recommend --course EECS3221`; `sf agent --course EECS3221 --request "Help me study what I am weakest at"` | The agent is limited to supported course-study actions. |
| F14 - Learning history and bounded memory | `sf history --course EECS3221` | Shows course-scoped learning activity. |
| F15 - Local/cloud AI provider selection | Set provider environment variables, then run `sf ai status` | There is no `ai switch` CLI command. See [provider setup](#choose-a-local-or-hosted-ai-provider). |

The same CLI commands work in PowerShell and Bash after defining the shell-specific `sf` function above. In PowerShell, quote file paths containing spaces, for example `--file '.\class notes.pdf'`.

### Run the agent directly from the terminal

The packaged application can run a one-shot agent request directly from command-line arguments, without defining the `sf` helper. Build the JAR first, then provide the required `--course` and `--request` options. The course must already exist in the local database, and AI-backed requests require a configured, reachable provider.

PowerShell:

```powershell
java '-Dspring.main.web-application-type=none' '-Dspring.profiles.active=cli' `
    -jar '.\target\studyforge-ai-0.1.0-SNAPSHOT.jar' `
    agent --course EECS3221 --request "Help me study what I am weakest at."
```

macOS/Linux:

```bash
java -Dspring.main.web-application-type=none \
  -Dspring.profiles.active=cli \
  -jar target/studyforge-ai-0.1.0-SNAPSHOT.jar \
  agent --course EECS3221 --request "Help me study what I am weakest at."
```

The agent accepts a course code and a request as CLI options; it does not currently read task files or standard input. Its supported actions include a bounded answer-artifact capture: when explicitly requested with a quoted answer, the assistant writes a generated JSON artifact under the selected course's managed `data/answer-artifacts/` directory, records the UTC timestamp and SHA-256, and verifies the saved content by reading that artifact back. It does not accept a destination path or read, overwrite, or delete arbitrary files. See `sf agent --help` for the supported options.

## Choose a local or hosted AI provider

AI features require a reachable configured provider. Deterministic course, material, and progress features remain available without AI. The AI status command reports which provider and model the CLI process is using:

```text
sf ai status
```

### Local Ollama

Install and start Ollama separately, then download one of the supported models if it is not already installed:

```text
ollama list
ollama pull qwen3:4b
```

PowerShell configuration for the current terminal:

```powershell
$env:COURSEPILOT_AI_PROVIDER = 'ollama'
$env:COURSEPILOT_AI_MODEL = 'qwen3:4b'
$env:COURSEPILOT_AI_BASE_URL = 'http://localhost:11434'
sf ai status
```

macOS/Linux configuration for the current terminal:

```bash
export COURSEPILOT_AI_PROVIDER=ollama
export COURSEPILOT_AI_MODEL=qwen3:4b
export COURSEPILOT_AI_BASE_URL=http://localhost:11434
sf ai status
```

The other supported Ollama model is `qwen-claude-14b:latest`.

### Hosted Gemini

Set the key in your shell environment; do not commit it or put a real key in a shared file.

PowerShell:

```powershell
$env:COURSEPILOT_AI_PROVIDER = 'gemini'
$env:COURSEPILOT_AI_MODEL = 'gemini-3.5-flash-lite'
$env:COURSEPILOT_AI_BASE_URL = 'https://generativelanguage.googleapis.com'
$env:GEMINI_API_KEY = '<your-gemini-api-key>'
sf ai status
```

macOS/Linux:

```bash
export COURSEPILOT_AI_PROVIDER=gemini
export COURSEPILOT_AI_MODEL=gemini-3.5-flash-lite
export COURSEPILOT_AI_BASE_URL=https://generativelanguage.googleapis.com
export GEMINI_API_KEY='<your-gemini-api-key>'
sf ai status
```

Other supported Gemini models are `gemini-3.8-flash` and `gemini-2.5-flash`. Shell environment variables apply to processes launched from that terminal. For a persistent local setting, copy `.env.example` to `.env`, set the provider/model and any required key there, then restart the application. The local `.env` file is ignored by Git.

## Project map

```text
StudyForge/
|-- .github/workflows/          # CI verification
|-- .mvn/wrapper/               # Maven Wrapper configuration
|-- docs/
|   |-- architecture-diagram.md # Current implementation architecture
|   |-- reference/              # Assignment and proposal references
|   |-- stage1/                 # Original feature specifications and UML
|   `-- stage2/                 # Report evidence, demos, and updated UML
|       |-- uml/
|       |-- demo-index.md
|       `-- ...                 # Report and supporting evidence
|-- scripts/
|   |-- demo-fixtures/          # Sample material for CLI/demo workflows
|   `-- ...                     # Verification and demo-recording scripts
|-- kuma/course-demo/           # KUMA runner and StudyForge evaluation profile
|-- src/
|   |-- main/java/ca/yorku/eecs3311/coursepilot/
|   |   |-- application/        # Use cases, shared services, and DTOs
|   |   |-- cli/                # Picocli commands
|   |   |-- domain/             # Learning entities and domain rules
|   |   |-- evaluation/         # KUMA JSON-lines session and telemetry
|   |   |-- infrastructure/     # Persistence, document processing, AI adapters
|   |   `-- web/                # Spring MVC controllers and view models
|   |-- main/resources/
|   |   |-- static/             # CSS and JavaScript
|   |   `-- templates/          # Thymeleaf views
|   `-- test/                   # Unit, service, MVC tests, and fixtures
|-- .env.example                # Safe local configuration template
|-- .gitignore
|-- mvnw                        # Unix Maven Wrapper launcher
|-- mvnw.cmd                    # Windows Maven Wrapper launcher
|-- pom.xml
|-- README.md
`-- Stage2-report.pdf           # Complete Stage 2 report with CLI evidence
```

The tree shows the published project structure. Runtime data, personal configuration, build output, and local tooling are created or kept locally and are not part of the repository.

## Design and demonstration documentation

- [Stage 1 feature specifications](docs/stage1/02-feature-specifications.md)
- [Stage 1 architecture](docs/stage1/07-architecture.md)
- [Current implementation architecture diagram](docs/architecture-diagram.md)
- [Stage 2 implementation report with video-derived CLI evidence (PDF)](Stage2-report.pdf)
- [F01-F15 demo index](docs/stage2/demo-index.md)
- [Weekly commit summary](docs/stage2/weekly-commit-summary.md)
- [AI collaboration and usage record](docs/stage2/ai-collaboration-log.md)
- [Local demo recorder instructions](scripts/README.md)
- [Stage 3 KUMA evaluation setup](kuma/course-demo/README.md)
- [Stage 3 report (PDF)](docs/stage3/stage3-report.pdf)
- [Stage 3 report source (Markdown)](docs/stage3/stage3-report.md)
- [Stage 3 official KUMA Case analyses](docs/stage3/kuma-case-analyses.md)
- [Stage 3 behavioral test catalog](docs/stage3/behavioral-test-catalog.md)
- [Stage 1-3 requirements crosswalk](docs/stage3/requirements-crosswalk.md)
- [Redacted KUMA evidence summaries](docs/stage3/evidence/README.md)

## Configuration and data

- AI configuration is optional for starting the web app or using deterministic features. AI generation, summaries, and grounded answers require a reachable provider.
- `.env.example` documents local Ollama defaults and a commented Gemini example. For local settings, copy it with `Copy-Item .env.example .env` in PowerShell or `cp .env.example .env` on macOS/Linux, then edit `.env`. Never commit API keys.
- Shell/process environment variables take precedence over `.env`; `.env` is loaded from the current working directory (run the app from the repository root).
- H2 data is stored under `./data/coursepilot`; uploaded documents are stored under `./data/uploads`.
- The local database and uploaded files are created on first use and persist across restarts. They are local runtime data and are not tracked by Git.
- PDF, TXT, and Markdown uploads are supported, with a 10 MB upload limit. Scanned/image-only PDFs are not OCR processed.

## Stage 3 KUMA evaluation

The packaged application provides a dedicated `--eval-session` mode that calls the real course-scoped StudyForge agent using KUMA's JSON-lines protocol. The [Stage 3 evaluation guide](kuma/course-demo/README.md) covers the isolated synthetic course, Java 21 Docker image, provider setup, local preflight, and official-run procedure. Completed results and known limitations are documented in the [Stage 3 report](docs/stage3/stage3-report.pdf).

The same entry point can be run locally from a JSON-lines file or standard input. It creates a fresh synthetic `KUMA3311` course and accepts one JSON object per line. For a local demonstration without a KUMA telemetry endpoint, explicitly enable the untraced local mode; it reports `telemetry_export_ok: false` and must not be used for official KUMA evaluation:

```powershell
$env:COURSEPILOT_EVAL_ALLOW_NO_TELEMETRY = 'true'
Get-Content .\kuma\course-demo\examples\sample-input.jsonl |
  & java -jar .\target\studyforge-ai-0.1.0-SNAPSHOT.jar --eval-session
Remove-Item Env:COURSEPILOT_EVAL_ALLOW_NO_TELEMETRY
```

On macOS/Linux, run `COURSEPILOT_EVAL_ALLOW_NO_TELEMETRY=true java -jar target/studyforge-ai-0.1.0-SNAPSHOT.jar --eval-session < kuma/course-demo/examples/sample-input.jsonl`. Configure a reachable Ollama or Gemini provider before asking an AI-backed question. The dedicated `agent --course ... --request ...` command remains a separate one-request CLI workflow.

Official KUMA runs require a course-issued key, available KUMA credits, and a reachable model provider. The current project profile selects Strategy Group `CAND-016`, version `1`; confirm it against the live catalog before a future run. Local preflight is not an official KUMA result. The historical evaluation contains ten distinct report-ready Cases, each with three Inputs: one Judge pass and nine Judge issues. Preserve those records unchanged. The current target set retains the existing pass and calls for nine new course-scoped Cases based on the EECS3221 Operating Systems and EECS3311 Software Design slide excerpts; those targets are pending official generation and judging. See the [KUMA evaluation guide](kuma/course-demo/README.md) for the approval and Case-review gates. The original local artifacts do not contain per-run source/JAR fingerprints; new evaluation records include them when the source commit is supplied.

### Common startup issues

- **Java version error:** Confirm `java -version` reports Java 21 and that `JAVA_HOME` points to the JDK 21 directory.
- **Wrapper cannot download Maven:** Check network access to Maven Central, then rerun `mvnw`/`mvnw.cmd`.
- **Port 8080 is busy:** Stop the other service using the port or configure a different Spring Boot port for this run.
- **AI action cannot run:** Check `sf ai status`; start Ollama and pull the selected model, or configure Gemini and its API key. The application itself can still start without AI availability.
- **Material import fails:** Use a supported PDF, TXT, or Markdown file under 10 MB and check that the path exists from the repository root.

## Limitations

- OCR for image-only/scanned PDFs is not implemented.
- Material retrieval is deterministic lexical search; there are no embeddings or vector database.
- AI output quality depends on the configured provider/model. Grounding and source validation reduce, but cannot eliminate, model errors.
- F09 quiz taking/grading and F10 wrong-answer explanations are GUI workflows; the CLI does not expose those operations.
