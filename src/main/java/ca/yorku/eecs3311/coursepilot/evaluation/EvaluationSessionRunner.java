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
import java.util.UUID;

/** Starts one isolated StudyForge application and serves one KUMA Case over JSON lines. */
public final class EvaluationSessionRunner {
    private static final String FIXTURE = "Operating systems provide mechanisms for concurrent execution. A thread has its own thread identifier, program counter, register set, and stack, while threads in one process share code, data, and operating-system resources. Data parallelism divides data among cores that apply the same operation; task parallelism assigns different tasks to different cores. Amdahl's Law estimates the speedup limit imposed by the serial fraction of a workload. CPU scheduling selects a ready process or thread for execution. Round-robin scheduling assigns each ready process a time quantum, while priority scheduling selects according to priority and may require aging to prevent starvation. A deadlock can arise when mutual exclusion, hold and wait, no preemption, and circular wait occur together. StudyForge uses course materials to ground answers and restricts agent actions to its validated course-study tools.";

    private EvaluationSessionRunner() { }

    public static void run() throws Exception {
        Path storage = null;
        try {
            storage = Files.createTempDirectory("studyforge-kuma-");
            String courseCode = System.getenv().getOrDefault("COURSEPILOT_EVAL_COURSE_CODE", "KUMA3311");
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
                var course = facade.createCourse(new CreateCourseRequest(courseCode,
                        "StudyForge Evaluation Course", "Synthetic course material for isolated KUMA evaluation.", null));
                var imported = facade.importMaterial(course.id(), "studyforge-evaluation-material.txt",
                        "text/plain", FIXTURE.getBytes(StandardCharsets.UTF_8));
                if (!"READY".equalsIgnoreCase(imported.document().processingStatus())) {
                    throw new IllegalStateException("The synthetic evaluation material did not become ready.");
                }
                serve(context.getBean(ObjectMapper.class), context.getBean(AiProperties.class), facade, course.id());
            }
        } finally {
            if (storage != null) deleteTree(storage);
        }
    }

    private static void serve(ObjectMapper mapper, AiProperties ai, StudyAgentFacade facade, Long courseId) throws Exception {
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
                        answer = facade.agentAssist(courseId, request.input());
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
