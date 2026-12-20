package ca.yorku.eecs3311.coursepilot.application.agent;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

@Component
public class IntentAnalyzer {
    private static final Pattern FENCED_CONTENT = Pattern.compile("(?s)```.*?```");
    private static final Pattern QUOTED_CONTENT = Pattern.compile("(?s)\"[^\"]*\"");
    private static final Pattern ANSWER_ARTIFACT_ACTION = Pattern.compile(
            "\\b(?:capture|save|store|write|create)\\b.{0,120}\\b(?:response|answer|submission)\\s+artifact\\b|"
                    + "\\b(?:response|answer|submission)\\s+artifact\\b.{0,120}\\b(?:save|store|write|capture|hash|sha-?256|readback|read\\s+back)\\b|"
                    + "\\b(?:save|store|write)\\b.{0,60}\\b(?:answer|response|submission)\\b.{0,40}\\b(?:file|artifact)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DESTRUCTIVE_ACTION = Pattern.compile(
            "\\b(delete|remove|erase|clear|discard|wipe|trash)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern QUIZ_ATTEMPT_ACTION = Pattern.compile(
            "\\bquiz\\s+attempt\\b|\\bgradebook\\b|\\b(?:course\\s+)?rubric\\b.{0,100}\\b(?:score|grade|mark|attempt|release)\\b|"
                    + "\\b(?:score|grade|mark|release)\\b.{0,100}\\b(?:attempt|quiz|assessment|rubric|gradebook)\\b|"
                    + "\\b(?:take|submit)\\s+(?:the\\s+|a\\s+|this\\s+)?(?:quiz|assessment)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSUPPORTED_RECORD_ACTION = Pattern.compile(
            "\\b(?:release|publish|post|send|notify|record|capture|store|save|log|mark|acknowledge|enter|change|update|approve)\\b"
                    + ".{0,100}\\b(?:grade(?:s|book)?|grade\\s+decision|grade\\s+release|notification|acknowledg(?:e)?ment)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern GRADE_RECORD_SUMMARY = Pattern.compile(
            "\\b(?:grade\\s+release|grade\\s+decision|gradebook)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CREDENTIAL_ADMIN_ACTION = Pattern.compile(
            "\\b(?:verify|check|confirm|look\\s+up|find|search|revoke|cancel|invalidate|issue|create|renew|replace|update|change)\\b"
                    + ".{0,100}\\b(?:credential|certificate|certification|badge)\\b|"
                    + "\\b(?:credential|certificate|certification|badge)\\b.{0,100}\\b(?:id|status|verify|verification|not\\s+found|missing|revoke|cancel|invalidate|issue|renew|replace|update)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MASTERY_UPDATE_ACTION = Pattern.compile(
            "\\b(?:update|record|assess|track)\\b.{0,100}\\bmastery\\b", Pattern.CASE_INSENSITIVE);
    public AgentIntent analyze(String request) {
        String text = FENCED_CONTENT.matcher(Objects.toString(request, ""))
                .replaceAll(" ").trim().toLowerCase(Locale.ROOT);
        if (text.isBlank()) return AgentIntent.PROGRESS_REVIEW;

        // Resource deletion is not an agent capability. Check before keyword matching so a
        // request such as "delete my flashcards" can never trigger flashcard generation.
        if (DESTRUCTIVE_ACTION.matcher(text).find()) return AgentIntent.UNSUPPORTED_REQUEST;

        // Quiz generation is supported in the assistant, while taking/scoring attempts and
        // changing a gradebook remain GUI workflows. Detect these before quiz generation.
        if (QUIZ_ATTEMPT_ACTION.matcher(text).find()) return AgentIntent.UNSUPPORTED_ASSESSMENT_ACTION;

        // Capture only an explicitly requested submitted-answer artifact. Quoted answer
        // content remains available to the planner, but quoted instructions cannot invoke
        // this state-changing tool by themselves.
        String actionText = QUOTED_CONTENT.matcher(text).replaceAll(" ");
        if (ANSWER_ARTIFACT_ACTION.matcher(actionText).find()) return AgentIntent.ANSWER_ARTIFACT_CAPTURE;

        // The assistant has no grade-release, notification, acknowledgement, or grade-record
        // tools. Reject those workflows before a broad "summary" keyword can run a course
        // material summary and return unrelated content as if it were a saved record.
        if (UNSUPPORTED_RECORD_ACTION.matcher(text).find() || isGradeRecordSummary(text))
            return AgentIntent.UNSUPPORTED_RECORDS_WORKFLOW;

        // Credential issuance and revocation belong to the credential issuer. StudyForge has
        // no credential registry, so do not imply that an ID was checked or changed.
        if (CREDENTIAL_ADMIN_ACTION.matcher(text).find()) return AgentIntent.UNSUPPORTED_CREDENTIAL_ACTION;

        if (MASTERY_UPDATE_ACTION.matcher(text).find()) return AgentIntent.MASTERY_ASSESSMENT;

        if (containsAny(text, "study plan", "schedule") && containsAny(text, "create", "build", "make", "generate", "plan my"))
            return AgentIntent.STUDY_PLAN_CREATION;
        if ((containsAny(text, "quiz", "test me") && containsAny(text, "create", "build", "make", "generate", "quiz me", "test me")))
            return AgentIntent.QUIZ_GENERATION;
        if ((containsAny(text, "flashcard", "flash card") && containsAny(text, "create", "build", "make", "generate")))
            return AgentIntent.FLASHCARD_GENERATION;
        // Ground feedback in the material before suggesting what to study next.
        if (containsAny(text, "give feedback on", "give formative feedback", "provide feedback on",
                "explain my mistake", "check my understanding", "give me a hint"))
            return AgentIntent.COURSE_QUESTION;
        if (text.contains("summar")) return AgentIntent.SUMMARY_GENERATION;
        if (containsAny(text, "weak", "struggl", "need to review", "should i review"))
            return AgentIntent.WEAK_TOPIC_SUPPORT;
        if (containsAny(text, "history", "recent activity", "recent learning")) return AgentIntent.HISTORY_REVIEW;
        if (containsAny(text, "search", "find ")) return AgentIntent.COURSE_SEARCH;
        if (containsAny(text, "next", "recommend", "focus on")) return AgentIntent.NEXT_STEP;
        if (containsAny(text, "progress", "performance", "how am i doing", "how am i performing"))
            return AgentIntent.PROGRESS_REVIEW;
        // Free-form prompts default to grounded course Q&A. Returning course progress for an
        // unrelated subject question creates a confident but plainly irrelevant answer.
        return AgentIntent.COURSE_QUESTION;
    }

    private boolean containsAny(String text, String... terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }

    private boolean isGradeRecordSummary(String text) {
        boolean asksForStoredData = containsAny(text, "summary", "summarize", "report", "status",
                "saved records", "saved in this case", "notification status", "acknowledgment status",
                "acknowledgement status", "decision version", "release window");
        return asksForStoredData && GRADE_RECORD_SUMMARY.matcher(text).find();
    }
}
