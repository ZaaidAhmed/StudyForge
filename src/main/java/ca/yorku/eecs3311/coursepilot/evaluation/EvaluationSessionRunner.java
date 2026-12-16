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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Starts one isolated StudyForge application and serves one KUMA Case over JSON lines. */
public final class EvaluationSessionRunner {
    private static final String OS_FIXTURE = """
            Operating Systems supports concurrent execution and resource management.

            THREAD-PRIVATE STATE: Each thread owns its own thread identifier (thread ID), program counter, register set, and stack. These four items are private to that thread.

            PROCESS-SHARED STATE: Threads in the same process share the process code section, data section, and operating-system resources.

            DATA AND TASK PARALLELISM: Data parallelism divides data among cores that apply the same operation. Task parallelism assigns different tasks to different cores. Amdahl's Law estimates the speedup limit imposed by the serial fraction of a workload.

            CPU SCHEDULING: CPU scheduling selects a ready process or thread for execution. Round-robin scheduling assigns each ready process a time quantum. Priority scheduling selects according to priority and may require aging to prevent starvation.

            DEADLOCK CONDITIONS: Deadlock requires all four conditions: mutual exclusion (a resource is non-shareable), hold and wait (a process holds one resource while requesting another), no preemption (resources are released voluntarily), and circular wait (processes wait in a cycle). Requiring a process to request all needed resources before execution eliminates hold and wait. Ordering resource acquisition can prevent circular wait.
            """;
    private static final String SOFTWARE_DESIGN_FIXTURE = """
            Software Design (EECS3311) covers object-oriented design principles and patterns.

            SOLID: The Single Responsibility Principle (SRP) says that a class should have one responsibility and one reason to change. The Open/Closed Principle (OCP) says software entities should be open to extension and closed to modification. The Dependency Inversion Principle (DIP) says high-level modules should depend on abstractions, not concrete implementations; abstractions should not depend on implementation details, and implementation details should depend on abstractions.

            STRATEGY PATTERN: Strategy defines a family of interchangeable algorithms, encapsulates each algorithm behind a common interface, and lets a context choose an algorithm without hard-coding its implementation.

            OBSERVER PATTERN: Observer defines a one-to-many dependency. When a subject changes state, it notifies its registered observers.

            These principles and patterns support maintainability, modularity, and lower coupling when responsibilities and interfaces are clear.
            """;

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
                    "--logging.level.ca.yorku.eecs3311.coursepilot=OFF",
                    "--spring.datasource.url=jdbc:h2:mem:" + databaseName + ";DB_CLOSE_DELAY=-1",
                    "--coursepilot.storage.upload-dir=" + storage.resolve("uploads").toAbsolutePath(),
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
                "Synthetic course fixture for Operating Systems", "operating-systems-evaluation.txt", OS_FIXTURE);
        createCourse(facade, courses, "EECS3311", "Software Design",
                "Synthetic course fixture for Software Design", "software-design-evaluation.txt", SOFTWARE_DESIGN_FIXTURE);
        return Map.copyOf(courses);
    }

    private static void createCourse(StudyAgentFacade facade, Map<String, Long> courses,
                                     String code, String name, String description,
                                     String filename, String material) {
        var course = facade.createCourse(new CreateCourseRequest(code, name, description, null));
        var imported = facade.importMaterial(course.id(), filename, "text/plain",
                material.getBytes(StandardCharsets.UTF_8));
        if (!"READY".equalsIgnoreCase(imported.document().processingStatus())) {
            throw new IllegalStateException("The synthetic " + name + " material did not become ready.");
        }
        courses.put(code, course.id());
    }

    static String requestedCourseCode(String input) {
        String normalized = input.toUpperCase(Locale.ROOT);
        boolean operatingSystems = normalized.matches("(?s).*\\bEECS3221\\b.*");
        boolean softwareDesign = normalized.matches("(?s).*\\bEECS3311\\b.*");
        if (operatingSystems && softwareDesign) return null;
        if (softwareDesign) return "EECS3311";
        return "EECS3221";
    }

    private static void serve(ObjectMapper mapper, AiProperties ai, StudyAgentFacade facade,
                              Map<String, Long> courses) throws Exception {
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintWriter output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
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
                        String courseCode = requestedCourseCode(request.input());
                        if (courseCode == null) {
                            answer = "Please choose one course for this request by including either EECS3221 or EECS3311, not both.";
                        } else {
                            answer = facade.agentAssist(courses.get(courseCode), request.input());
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
