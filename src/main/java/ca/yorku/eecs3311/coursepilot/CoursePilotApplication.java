package ca.yorku.eecs3311.coursepilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CoursePilotApplication {

    public static void main(String[] args) {
        if (args.length == 1 && "--eval-session".equals(args[0])) {
            try {
                ca.yorku.eecs3311.coursepilot.evaluation.EvaluationSessionRunner.run();
            } catch (Exception exception) {
                System.err.println("StudyForge evaluation session failed (" + exception.getClass().getSimpleName() + ").");
                System.exit(1);
            }
            return;
        }
        SpringApplication.run(CoursePilotApplication.class, args);
    }
}
