package dev.jun.gyeot.core;

import static dev.jun.gyeot.core.Jsons.*;

import org.json.JSONObject;

import java.util.*;

/**
 * Persist the entire journal atomically after discovery and each completed trial. One row per
 * endpoint.
 */
public final class DecisionEvaluationQueue {
    public static final int DATASET = 1;
    private final JSONObject rows;

    public DecisionEvaluationQueue(String saved) throws Exception {
        rows = new JSONObject(saved);
    }

    private DecisionEvaluationQueue() {
        rows = obj();
    }

    public static DecisionEvaluationQueue empty() {
        return new DecisionEvaluationQueue();
    }

    public String snapshot() {
        return rows.toString();
    }

    public void discover(String key, String revision) {
        JSONObject row = rows.optJSONObject(key);
        if (row == null
                || !revision.equals(row.optString("revision"))
                || row.optInt("dataset") != DATASET)
            put(
                    rows,
                    key,
                    obj(
                            "revision",
                            revision,
                            "dataset",
                            DATASET,
                            "stage",
                            "queued",
                            "cursor",
                            0,
                            "samples",
                            obj()));
    }

    public void retain(Set<String> available) {
        java.util.List<String> retired = new java.util.ArrayList<>();
        for (var it = rows.keys(); it.hasNext(); ) {
            String key = it.next();
            if (!available.contains(key)) retired.add(key);
        }
        for (String key : retired) rows.remove(key);
    }

    public JSONObject row(String key) {
        return rows.optJSONObject(key);
    }

    public void sample(
            String key, String task, boolean correct, double confidence, long ms, long now) {
        JSONObject row = row(key),
                samples = row.optJSONObject("samples"),
                stats = samples.optJSONObject(task);
        if (stats == null) {
            stats = obj();
            put(samples, task, stats);
        }
        add(stats, "total", 1);
        add(stats, "right", correct ? 1 : 0);
        add(stats, "ms", ms);
        if (Double.isFinite(confidence) && confidence >= 0 && confidence <= 1) {
            int bin = Math.min(4, (int) (confidence * 5));
            add(stats, "n" + bin, 1);
            add(stats, "r" + bin, correct ? 1 : 0);
        }
        put(row, "at", now);
    }

    private static void add(JSONObject o, String k, long by) {
        put(o, k, o.optLong(k) + by);
    }

    public void advance(String key, int cursor, String stage) {
        JSONObject r = row(key);
        put(r, "cursor", cursor);
        put(r, "stage", stage);
    }

    public int pending() {
        int n = 0;
        for (var it = rows.keys(); it.hasNext(); )
            if (!"complete".equals(row(it.next()).optString("stage"))) n++;
        return n;
    }
}
