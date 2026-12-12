package dev.jun.gyeot.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Published decision-model results that OpenRouter's list does not carry (assets/decision-bench/external.tsv): an index name,
 * the model as published, its OpenRouter id, the score. Read by OpenRouter id, and for a direct adapter (Gemini · GPT · Liquid
 * 디시전) by the id DecisionRegistry.directOf ties it to. An outside prior only, like OpenRouter's own Artificial Analysis
 * indices (DecisionTaskTypes.external says which index speaks for which task).
 *
 * 준 (2026-12-09, "브라우저 벤치 있는데", with AIMultiple's browser success on 50 tasks: Drex Max 86 … GPT-6 Luna Decisions 44):
 * the model first on the general index is not first on every task.
 */
public final class ExternalBench {
    private final Map<String, Map<String, Double>> byId;

    private ExternalBench(Map<String, Map<String, Double>> byId) {
        this.byId = byId;
    }

    public static ExternalBench none() {
        return new ExternalBench(Map.of());
    }

    /** The table: tab-separated rows (index, model as published, OpenRouter id, score, tasks); "#" lines and odd rows skipped. */
    public static ExternalBench read(String tsv) {
        Map<String, Map<String, Double>> out = new HashMap<>();
        for (String line : (tsv == null ? "" : tsv).split("\n")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] r = line.split("\t", -1);
            if (r.length < 4) continue;
            String index = r[0].strip(), id = r[2].strip();
            double score;
            try {
                score = Double.parseDouble(r[3].strip());
            } catch (NumberFormatException notANumber) {
                continue;
            }
            if (index.isEmpty() || id.isEmpty() || !Double.isFinite(score) || score < 0 || score > 100) continue;
            out.computeIfAbsent(id, k -> new TreeMap<>()).put(index, score);
            String direct = DecisionRegistry.directOf(id);
            if (!direct.isEmpty()) out.computeIfAbsent(direct, k -> new TreeMap<>()).put(index, score);
        }
        Map<String, Map<String, Double>> fixed = new HashMap<>();
        out.forEach((k, v) -> fixed.put(k, Collections.unmodifiableMap(v)));
        return new ExternalBench(Collections.unmodifiableMap(fixed));
    }

    /** The published indices of a model: by its OpenRouter id, or a direct adapter's provider (gemini · gpt · liquid). */
    public Map<String, Double> of(String key) {
        return key == null ? Map.of() : byId.getOrDefault(key, Map.of());
    }
}
