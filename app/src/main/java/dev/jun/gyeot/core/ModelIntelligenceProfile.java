package dev.jun.gyeot.core;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** One canonical model and its transports. Missing measurements, policy and prices stay unknown. */
public record ModelIntelligenceProfile(
        String modelId,
        String canonicalId,
        String actualVersion,
        List<Endpoint> providers,
        Set<String> supportedModalities,
        Set<String> supportedDecisionTypes,
        long contextLength,
        Map<String, Measure> taskSpecificScores,
        Map<String, Long> taskSpecificLatency,
        Map<String, Double> taskSpecificReliability,
        Map<String, Calibration> calibrationMetrics,
        Map<String, Double> pricing,
        long freeQuota,
        String dataPolicy,
        Set<String> evidenceSources,
        long measuredAt,
        double externalIndex,
        Map<String, Double> externalIndices) {
    /**
     * The published index that speaks for a task (DecisionTaskTypes.external: the most specific one listed for this model,
     * else the general decision index), or "" when none is. Kept apart from what this phone measured.
     */
    public String externalFor(String taskType) {
        for (String index : DecisionTaskTypes.external(taskType)) {
            Double v = externalIndices.get(index);
            if (v != null && Double.isFinite(v)) return index;
        }
        return "";
    }

    public record Endpoint(
            String provider,
            String id,
            String revision,
            Set<String> modalities,
            Set<String> types,
            long context,
            Map<String, Double> prices,
            boolean free,
            long quota,
            double balance,
            String dataPolicy,
            long retryAt) {
        public String key() {
            return provider + "/" + id;
        }

        public double estimate(DecisionTaskContext task) {
            if (free) return 0;
            if (prices.isEmpty()
                    || prices.values().stream().anyMatch(v -> !Double.isFinite(v) || v < 0))
                return Double.NaN;
            Set<String> known =
                    Set.of(
                            "prompt",
                            "completion",
                            "image",
                            "request",
                            "overrides",
                            "input_cache_read",
                            "input_cache_write");
            if (prices.entrySet().stream()
                    .anyMatch(entry -> entry.getValue() > 0 && !known.contains(entry.getKey())))
                return Double.NaN;
            double tier =
                    Math.max(
                            prices.getOrDefault("overrides", 0d),
                            Math.max(
                                    prices.getOrDefault("input_cache_read", 0d),
                                    prices.getOrDefault("input_cache_write", 0d)));
            return Math.max(tier, prices.getOrDefault("prompt", 0d)) * task.contextLength()
                    + prices.getOrDefault("request", 0d)
                    + prices.getOrDefault("image", 0d) * task.images()
                    + Math.max(tier, prices.getOrDefault("completion", 0d))
                            * (64L + task.candidateCount());
        }
    }

    /**
     * Only a labelled trial or independently verified real outcome contributes to the denominator.
     */
    public record Measure(
            int correct, int total, int realCorrect, int realTotal, int taskWins, int taskTotal) {
        public Measure(int correct, int total, int realCorrect, int realTotal) {
            this(correct, total, realCorrect, realTotal, 0, 0);
        }

        /**
         * Labelled trials and verified decisions count whole; a whole task that ended (goal achieved or not) counts half for
         * each model that decided in it: it says the run went well, not that every step of it was right.
         */
        public double score() {
            return (correct + realCorrect + .5 * taskWins + 1d)
                    / (total + realTotal + .5 * taskTotal + 2d);
        }

        public boolean verified() {
            return total >= 3 && correct >= Math.ceil(.8 * total);
        }
    }

    public record Calibration(int[] correct, int[] totals) {
        public double apply(double reported) {
            if (!Double.isFinite(reported) || reported <= 0) return 0;
            int bin = Math.min(totals.length - 1, (int) (Math.min(1, reported) * totals.length));
            // Keep existing safety floors. Sparse evidence cannot increase a model's confidence.
            return totals[bin] < 3
                    ? reported
                    : Math.min(reported, (correct[bin] + 1d) / (totals[bin] + 2d));
        }
    }
}
