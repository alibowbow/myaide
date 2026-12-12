package dev.jun.gyeot.core;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Task names are extensible. The deadline is a duration for all attempts in this decision. */
public record DecisionTaskContext(
        String taskType,
        Set<String> requiredCapabilities,
        Set<String> requiredModalities,
        long contextLength,
        int candidateCount,
        String riskLevel,
        long deadlineMs,
        double costBudget,
        double minimumReliability,
        String privacyPolicy,
        String previousFailure,
        String userModelPreference,
        int images) {
    public DecisionTaskContext {
        requiredCapabilities = Set.copyOf(requiredCapabilities);
        requiredModalities = Set.copyOf(requiredModalities);
        if (taskType == null
                || taskType.isBlank()
                || contextLength < 0
                || images < 0
                || candidateCount < 0
                || deadlineMs <= 0
                || Double.isNaN(costBudget)
                || costBudget < 0
                || !Double.isFinite(minimumReliability)
                || minimumReliability < 0
                || minimumReliability > 1)
            throw new IllegalArgumentException("Invalid decision constraints");
    }

    public static DecisionTaskContext from(
            String type, JSONObject body, double budget, String preference) {
        int images = DecisionPicture.pictures(body).size();
        JSONObject questions = body.optJSONObject("questions");
        Set<String> capabilities = new HashSet<>();
        int choices = 0;
        if (questions != null)
            for (var it = questions.keys(); it.hasNext(); ) {
                JSONObject q = questions.optJSONObject(it.next());
                if (q == null) continue;
                capabilities.add(q.optString("type", "choice"));
                JSONObject options = q.optJSONObject("criteria");
                choices = Math.max(choices, options == null ? 0 : options.length());
            }
        String words = OpenAiDecisions.input(body.opt("input"));
        // UTF-8 bytes are a conservative text token allowance. Never count base64 as text tokens.
        long tokens =
                words.getBytes(StandardCharsets.UTF_8).length
                        + (questions == null
                                ? 0
                                : questions.toString().getBytes(StandardCharsets.UTF_8).length)
                        + 64L
                        + 4096L * images;
        // The deadline and the risk are the task kind's (DecisionTaskTypes): a spoken command waits less than a page to read.
        DecisionTaskTypes.Kind kind = DecisionTaskTypes.of(type);
        return new DecisionTaskContext(
                type,
                capabilities,
                images == 0 ? Set.of("text") : Set.of("text", "image"),
                tokens,
                choices,
                kind.risk(),
                kind.deadlineMs(),
                budget,
                0,
                "connected",
                "",
                preference,
                images);
    }

    /**
     * A decision of this type as it usually comes, for what the router would pick before a request exists (the Decision Center's
     * ranking, a menu's model): tokens and images measured on this phone when there are some, else the task kind's.
     */
    public static DecisionTaskContext typical(
            String type, long measuredTokens, int measuredImages, double budget, String preference) {
        DecisionTaskTypes.Kind kind = DecisionTaskTypes.of(type);
        long tokens = measuredTokens > 0 ? measuredTokens : kind.typicalTokens();
        int images = measuredTokens > 0 ? Math.max(0, measuredImages) : kind.typicalImages();
        return new DecisionTaskContext(
                type,
                Set.of("choice"),
                images == 0 ? Set.of("text") : Set.of("text", "image"),
                tokens + 4096L * images,
                2,
                kind.risk(),
                kind.deadlineMs(),
                budget,
                0,
                "connected",
                "",
                preference,
                images);
    }
}
