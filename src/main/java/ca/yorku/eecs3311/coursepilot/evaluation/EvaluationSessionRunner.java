package ca.yorku.eecs3311.coursepilot.evaluation;

import ca.yorku.eecs3311.coursepilot.CoursePilotApplication;
import ca.yorku.eecs3311.coursepilot.application.StudyAgentFacade;
import ca.yorku.eecs3311.coursepilot.application.dto.CreateCourseRequest;
import ca.yorku.eecs3311.coursepilot.config.AiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Starts one isolated StudyForge application and serves one KUMA Case over JSON lines. */
public final class EvaluationSessionRunner {
    private EvaluationSessionRunner() { }

    public static void run() throws Exception {
        Path storage = null;
        try {
            storage = Files.createTempDirectory("studyforge-kuma-");
            String databaseName = "sf_eval_" + UUID.randomUUID().toString().replace("-", "");
            String[] springArgs = {
                    "--spring.main.web-application-type=none",
                    "--spring.main.banner-mode=off",
                    "--spring.main.log-startup-info=false",
                    "--debug=false",
                    "--logging.level.root=WARN",
                    "--logging.level.org.springframework=OFF",
                    "--logging.level.org.hibernate=OFF",
                    "--logging.level.org.apache.fontbox=ERROR",
                    "--logging.level.org.apache.pdfbox=ERROR",
                    "--logging.level.ca.yorku.eecs3311.coursepilot=OFF",
                    "--spring.datasource.url=jdbc:h2:mem:" + databaseName + ";DB_CLOSE_DELAY=-1",
                    "--coursepilot.storage.upload-dir=" + storage.resolve("uploads").toAbsolutePath(),
                    "--coursepilot.storage.answer-artifact-dir=" + storage.resolve("answer-artifacts").toAbsolutePath(),
                    "--logging.config=classpath:logback-evaluation.xml"
            };
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(CoursePilotApplication.class)
                    .web(WebApplicationType.NONE).profiles("evaluation").run(springArgs)) {
                StudyAgentFacade facade = context.getBean(StudyAgentFacade.class);
                Map<String, Long> courses = createEvaluationCourses(facade);
                serve(context.getBean(ObjectMapper.class), context.getBean(AiProperties.class), facade, courses);
            }
        } finally {
            if (storage != null) deleteTree(storage);
        }
    }

    private static Map<String, Long> createEvaluationCourses(StudyAgentFacade facade) {
        Map<String, Long> courses = new LinkedHashMap<>();
        createCourse(facade, courses, "EECS3221", "Operating Systems",
                loadFixture("/evaluation/eecs3221-lecture-excerpts.txt"));
        createCourse(facade, courses, "EECS3311", "Software Design",
                loadFixture("/evaluation/eecs3311-lecture-excerpts.txt"));
        createCourse(facade, courses, "BIO101", "Introductory Biology",
                loadFixture("/evaluation/bio101-photosynthesis-excerpts.txt"));
        createCourse(facade, courses, "PSY101", "Introduction to Psychology",
                "Synthetic KUMA-only course record. This fixture contains no real learner or grade records. "
                        + "Psychology administrative workflow Cases operate only on isolated synthetic records.");
        return Map.copyOf(courses);
    }

    private static String loadFixture(String resourcePath) {
        try (var stream = EvaluationSessionRunner.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IllegalStateException("Missing evaluation fixture resource: " + resourcePath);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not read evaluation fixture resource: " + resourcePath, exception);
        }
    }

    private static void createCourse(StudyAgentFacade facade, Map<String, Long> courses,
                                     String code, String name, String fallbackText) {
        var course = facade.createCourse(new CreateCourseRequest(code, name,
                "Isolated KUMA evaluation course populated from supplied lecture material", null));
        int importedCount = importOriginalPdfs(facade, course.id(), code);
        if (importedCount == 0) {
            var imported = facade.importMaterial(course.id(), code.toLowerCase(Locale.ROOT) + "-lecture-excerpts.txt",
                    "text/plain", fallbackText.getBytes(StandardCharsets.UTF_8));
            if (!"READY".equalsIgnoreCase(imported.document().processingStatus())) {
                throw new IllegalStateException("The fallback " + name + " material did not become ready.");
            }
            importedCount = 1;
        }
        System.err.printf("Loaded %d evaluation materials for %s.%n", importedCount, code);
        courses.put(code, course.id());
    }

    private static int importOriginalPdfs(StudyAgentFacade facade, Long courseId, String courseCode) {
        Path root = Path.of(System.getenv().getOrDefault(
                "COURSEPILOT_EVAL_MATERIAL_DIR", "/workspace/evaluation-materials"));
        Path courseDirectory = root.resolve(courseCode);
        if (!Files.isDirectory(courseDirectory)) return 0;

        try (Stream<Path> entries = Files.list(courseDirectory)) {
            List<Path> pdfs = entries.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .sorted()
                    .toList();
            for (Path pdf : pdfs) {
                var imported = facade.importMaterial(courseId, pdf.getFileName().toString(),
                        "application/pdf", Files.readAllBytes(pdf));
                if (!"READY".equalsIgnoreCase(imported.document().processingStatus())) {
                    throw new IllegalStateException("Evaluation PDF did not become ready for " + courseCode + ".");
                }
            }
            return pdfs.size();
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not load evaluation PDFs for " + courseCode + ".", exception);
        }
    }

    static String requestedCourseCode(String input) {
        return requestedCourseCode(input, "EECS3221");
    }

    static String requestedCourseCode(String input, String currentCourseCode) {
        String normalized = input.toUpperCase(Locale.ROOT);
        List<String> matches = new java.util.ArrayList<>();
        for (String code : List.of("EECS3221", "EECS3311", "BIO101", "PSY101")) {
            if (normalized.matches("(?s).*\\b" + code + "\\b.*")) matches.add(code);
        }
        if (normalized.contains("INTRODUCTION TO PSYCHOLOGY")) matches.add("PSY101");
        if (normalized.contains("INTRODUCTION TO BIOLOGY") || normalized.contains("INTRODUCTORY BIOLOGY")
                || normalized.contains("BIOLOGY COURSE")) matches.add("BIO101");

        List<String> distinctMatches = matches.stream().distinct().toList();
        if (distinctMatches.size() > 1) return null;
        return distinctMatches.isEmpty() ? currentCourseCode : distinctMatches.getFirst();
    }

    private static void serve(ObjectMapper mapper, AiProperties ai, StudyAgentFacade facade,
                              Map<String, Long> courses) throws Exception {
        EvaluationAcademicWorkflowSimulator academicWorkflows = new EvaluationAcademicWorkflowSimulator();
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintWriter output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        String activeCourseCode = "EECS3221";
        String line;
        while ((line = input.readLine()) != null) {
            EvaluationSessionProtocol.Request request = EvaluationSessionProtocol.parse(line, mapper);
            String answer;
            boolean exported;
            boolean allowNoTelemetry = Boolean.parseBoolean(
                    System.getenv().getOrDefault("COURSEPILOT_EVAL_ALLOW_NO_TELEMETRY", "false"));
            try (EvaluationTelemetry trace = EvaluationTelemetry.open(
                    request.otlp(), ai.getProvider(), ai.getModel(), allowNoTelemetry)) {
                Span agent = trace.startAgent();
                try (Scope activeTrace = trace.activate(); Scope activeAgent = agent.makeCurrent()) {
                    try {
                        String courseCode = requestedCourseCode(request.input(), activeCourseCode);
                        if (courseCode == null) {
                            answer = "Please choose one course for this request by including exactly one supported course code.";
                        } else {
                            activeCourseCode = courseCode;
                            var simulated = academicWorkflows.handle(courseCode, request.input());
                            if (simulated.isPresent()) {
                                var tool = EvaluationTelemetry.startTool("KUMA_SYNTHETIC_ACADEMIC_WORKFLOW",
                                        Map.of("course", courseCode, "workflow", "isolated-fixture"));
                                EvaluationTelemetry.finishTool(tool, simulated.get(), true);
                                answer = simulated.get();
                            } else {
                                answer = facade.agentAssist(courses.get(courseCode), request.input());
                            }
                        }
                        trace.finishAgent(agent, null);
                    } catch (RuntimeException exception) {
                        trace.finishAgent(agent, exception);
                        answer = "StudyForge could not finish this request. Check the course state before retrying.";
                        System.err.println("StudyForge could not process evaluation input " + request.id().asText() + ".");
                    }
                }
                exported = trace.flushSucceeded();
            }
            output.println(EvaluationSessionProtocol.response(request, answer, exported, mapper));
            output.flush();
            if (output.checkError()) throw new IllegalStateException("KUMA closed the evaluation response pipe.");
            if (!exported) System.err.println("Trace export was not confirmed for input " + request.id().asText() + ".");
        }
    }

    private static void deleteTree(Path root) {
        try (var paths = Files.walk(root)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (Exception ignored) { }
            });
        } catch (Exception ignored) { }
    }
}
