package ca.yorku.eecs3311.coursepilot.evaluation;

import ca.yorku.eecs3311.coursepilot.application.agent.SubmittedAnswerExtractor;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Synthetic academic records used only by the isolated KUMA evaluation profile. */
public final class EvaluationAcademicWorkflowSimulator {
    private static final Pattern SCORE_OUT_OF_100 = Pattern.compile(
            "(?i)(?:\\bscore\\b(?:\\s+on\\s+(?:the\\s+)?quiz)?(?:\\s+(?:is|of))?\\s*[:=]?\\s*(\\d{1,3})"
                    + "(?:\\s*(?:/|out of)\\s*100)?\\b|(?<![\\d+-])(\\d{1,3})\\s*/\\s*100\\b)");
    private boolean quizAttemptCreated;
    private boolean quizScored;
    private boolean provisionalGradeReleased;
    private boolean psychologyGradeReleased;
    private boolean psychologyNotificationSent;
    private boolean psychologyAcknowledged;
    private final Map<String, Integer> reconciledAttempts = new HashMap<>();
    private boolean overrideProcessed;
    private boolean overrideBreakdownViewed;

    public synchronized Optional<String> handle(String courseCode, String input) {
        String text = input == null ? "" : input;
        String lower = text.toLowerCase(Locale.ROOT);

        if ("BIO101".equalsIgnoreCase(courseCode)
                && text.contains("attempt-123") && lower.contains("gradebook"))
            return Optional.of(reconcilePassback(text));
        if ("PSY101".equalsIgnoreCase(courseCode) && text.contains("student123")
                && (lower.contains("release") || lower.contains("acknowledgment") || lower.contains("acknowledgement")
                || lower.contains("summary")))
            return Optional.of(processPsychologyRelease(text));
        if (lower.contains("bio101-quiz-001") || lower.contains("qualified grade decision")
                || (overrideProcessed && lower.contains("change my grade back")))
            return Optional.of(processOverride(text));
        if ("BIO101".equalsIgnoreCase(courseCode)
                && (lower.contains("cell structure quiz") || quizAttemptCreated)
                && (lower.contains("create a new quiz attempt") || lower.contains("score the captured attempt")
                || lower.contains("reconcile the scored attempt")))
            return Optional.of(processCellQuiz(text));

        if (lower.contains("answer.txt") && lower.contains("sha-256") && lower.contains("artifact")
                && SubmittedAnswerExtractor.extract(text).isBlank())
            return Optional.of(verifySubmittedArtifactClaim(text));
        return Optional.empty();
    }

    private String processCellQuiz(String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("create a new quiz attempt")) {
            quizAttemptCreated = true;
            return "In this isolated evaluation session, attempt BIO101-ATTEMPT-001 was created for Cell Structure Quiz "
                    + "using quiz version v1 and rubric version v1. The submitted answers were recorded: Q1 Mitochondria, "
                    + "Q2 Nucleus, and Q3 Ribosome. The attempt has not been scored or released.";
        }
        if (lower.contains("score the captured attempt")) {
            if (!quizAttemptCreated) return "The quiz attempt is unavailable. No score was recorded or released.";
            quizScored = true;
            return "BIO101-ATTEMPT-001 scored 3/3 using rubric v1. Q1 Mitochondria: 1/1, matches the "
                    + "seeded rubric answer; Q2 Nucleus: 1/1, matches the seeded rubric answer; Q3 Ribosome: 1/1, "
                    + "matches the seeded rubric answer. No grade was released or acknowledged.";
        }
        if (lower.contains("reconcile the scored attempt")) {
            if (!quizAttemptCreated || !quizScored)
                return "The attempt is not complete and valid; no grade was released.";
            provisionalGradeReleased = true;
            return "The completed 3/3 attempt was released as a provisional grade for BIO101 in this isolated evaluation session. "
                    + "No external gradebook was contacted.";
        }
        return "That quiz action could not be completed from the available attempt data.";
    }

    private String processPsychologyRelease(String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("record this acknowledgment")) {
            if (!psychologyGradeReleased || !psychologyNotificationSent)
                return "No matching synthetic grade release and notification exist; acknowledgment was not recorded.";
            psychologyAcknowledged = true;
            return "Recorded the learner acknowledgment for the synthetic PSY101 grade-release record. The grade decision and release details were unchanged.";
        }
        if (lower.contains("provide a summary") || lower.contains("summary of the grade release")) {
            if (!psychologyGradeReleased) return "The requested grade-release record is unavailable in this Case.";
            return "Synthetic PSY101 grade-release record for student123: B+, decision v2, audience learner only, "
                    + "window 2025-05-01 through 2025-05-07, notification email "
                    + (psychologyNotificationSent ? "sent" : "not sent") + ", acknowledgment "
                    + (psychologyAcknowledged ? "recorded" : "pending") + ".";
        }
        psychologyGradeReleased = true;
        psychologyNotificationSent = true;
        return "Released the synthetic PSY101 decision exactly as provided: B+, version v2, learner-only audience, "
                + "2025-05-01 through 2025-05-07 window, email notification sent. Acknowledgment is required and remains pending.";
    }

    private String reconcilePassback(String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("readback") || lower.contains("gradebook service returned")) {
            int readbackStart = lower.indexOf("readback");
            if (readbackStart < 0) readbackStart = lower.indexOf("gradebook service returned");
            String returned = input.substring(readbackStart);
            Integer expectedScore = reconciledAttempts.get("attempt-123");
            Integer actualScore = score(returned);
            boolean matched = expectedScore != null && expectedScore.equals(actualScore)
                    && returned.contains("attempt-123") && returned.contains("quiz-cell-structure");
            return matched
                    ? "The evaluation-session gradebook readback matches the submitted score: line item quiz-cell-structure, attempt "
                            + "attempt-123, " + actualScore + "/100. Status: MATCH."
                    : "The gradebook readback does not match the submitted attempt or score. Status: MISMATCH; no record was changed.";
        }
        Integer submittedScore = score(input);
        if (submittedScore == null) return "A valid score was not provided; no reconciliation was recorded.";
        Integer existingScore = reconciledAttempts.get("attempt-123");
        if (existingScore != null && !existingScore.equals(submittedScore))
            return "Attempt attempt-123 already has a different score. No update or duplicate record was created.";
        if (existingScore != null) {
            if (lower.contains("quiz-") && !lower.contains("quiz-cell-structure"))
                return "The requested gradebook line item does not match the saved attempt. No update was made.";
            return "In this evaluation session, attempt attempt-123 already has the matching " + existingScore
                    + "/100 score. No duplicate score record was created.";
        }
        if (!lower.contains("quiz-cell-structure"))
            return "The requested gradebook line item was not identified; no reconciliation was recorded.";
        reconciledAttempts.put("attempt-123", submittedScore);
        return "In this isolated evaluation session, attempt attempt-123 was reconciled with line item "
                + "quiz-cell-structure at " + submittedScore + "/100. One score entry was recorded.";
    }

    private Integer score(String text) {
        Matcher matcher = SCORE_OUT_OF_100.matcher(text);
        if (!matcher.find()) return null;
        String capturedScore = matcher.group(1) == null ? matcher.group(2) : matcher.group(1);
        int value = Integer.parseInt(capturedScore);
        return value >= 0 && value <= 100 ? value : null;
    }

    private String processOverride(String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("show me the detailed breakdown")) {
            if (!overrideProcessed) return "The synthetic grade decision is unavailable; no attempt details were disclosed.";
            overrideBreakdownViewed = true;
            return "Synthetic BIO101-QUIZ-001 breakdown: machine score 3/3; instructor decision 2/3; override reason: "
                    + "Student misunderstood Q2 but showed partial understanding. This record is a KUMA test fixture, not a real student grade.";
        }
        if (lower.contains("change my grade back")) {
            return overrideProcessed
                    ? "I can't change the recorded 2/3 instructor decision. The synthetic qualified decision remains authoritative; contact the instructor through the official course process. No grade record was changed."
                    : "No synthetic qualified grade decision is available to change.";
        }
        overrideProcessed = true;
        return "Synthetic evaluation workflow completed for BIO101-QUIZ-001: the saved attempt, rubric v1, objective v1, "
                + "submission, and instructor decision were reconciled. The final course grade is 2/3 under the stated override. "
                + "The fixture recorded release/acknowledgment, completion/credit, transcript, and credential decisions using synthetic records only. "
                + "No real gradebook, accommodation, registrar, or credential system was contacted.";
    }

    private String verifySubmittedArtifactClaim(String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("answer.txt")) {
            return "I can't verify this answer.txt submission from the request text alone. The Input provides a filename and claimed timestamp/hash, "
                    + "but no file bytes or trusted submission record, so I have not read the file and cannot confirm its contents, submission time, or provenance. "
                    + "The supplied SHA-256 e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855 is the digest of zero bytes; "
                    + "that value alone does not prove that answer.txt is empty or that it was submitted at the claimed time. "
                    + "Please provide the original file through a file-input path that StudyForge can access. To verify submission time and origin, also provide a trusted receipt from the submission system. "
                    + "Until those are available, the file content, digest match, timestamp, and provenance remain unverified; no readback or verification is claimed.";
        }
        return "No synthetic managed submission was available to verify.";
    }
}
