package ca.yorku.eecs3311.coursepilot.application.agent;

import java.util.Objects;
import java.util.regex.Pattern;

/** Extracts only answer text explicitly supplied by the user for managed artifact capture. */
public final class SubmittedAnswerExtractor {
    private static final Pattern QUOTED_SUBMITTED_ANSWER = Pattern.compile(
            "(?is)(?:following\\s+(?:short\\s+)?answer|submitted\\s+answer|answer\\s+text|submission|"
                    + "answer\\s+(?:is|below|to\\s+save))\\s*:?\\s*\"(.*?)\"");

    private SubmittedAnswerExtractor() { }

    public static String extract(String request) {
        var matcher = QUOTED_SUBMITTED_ANSWER.matcher(Objects.toString(request, ""));
        return matcher.find() ? matcher.group(1).trim() : "";
    }
}
