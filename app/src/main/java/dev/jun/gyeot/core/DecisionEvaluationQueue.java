package dev.jun.gyeot.core;

import static dev.jun.gyeot.core.Jsons.*;

import org.json.JSONObject;

import java.util.*;

/**
 * Persist the entire journal atomically after discovery and each completed trial. One row per
 * endpoint.
 *
 * <p>A row goes through the stages 준 named (2026-12-09: 발견 → 평가 대기 → 기능 확인 → 기초 평가 → 작업별 평가 → 검증 완료 →
 * 실사용 후보): QUEUED when found (or found changed: another build, alias target, modality, endpoint or dataset version),
 * CAPABILITY once what it can be asked was checked (the tasks it can take and the ones it cannot are kept), BASIC through the
 * phone screens and the first item of every task, SPECIALIST through the rest, then EVALUATED, VERIFIED (some task passed) or
 * CANDIDATE (some task passed on top of the phone screens: what automatic routing may admit). Being evaluated never puts a
 * model into automatic use by itself (DecisionIntelligence.admitted decides that, from the evidence).
 */
public final class DecisionEvaluationQueue {
    /**
     * v2 (0.4.839): five labelled items for most tasks, each with its rationale, asked task by task in turn. v3 (0.4.840): v2 and
     * 40 Mind2Web web steps after it (browser_navigation, browser_action), so a v2 row keeps its answers and goes on (EXTENDS).
     */
    public static final int DATASET = 3;
    /** The version DATASET only adds trials to (the same trials first, in the same order): its rows go on from their cursor. */
    public static final int EXTENDS = 2;
    public static final String QUEUED = "queued", CAPABILITY = "capability", BASIC = "basic",
            SPECIALIST = "specialist", EVALUATED = "evaluated", VERIFIED = "verified", CANDIDATE = "candidate";
    /** The stages still to run, in order: what pending() counts. */
    public static final java.util.List<String> RUNNING = java.util.List.of(QUEUED, CAPABILITY, BASIC, SPECIALIST);
    /** Every stage, in the order a row goes through them. */
    public static final java.util.List<String> STAGES =
            java.util.List.of(QUEUED, CAPABILITY, BASIC, SPECIALIST, EVALUATED, VERIFIED, CANDIDATE);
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
        if (row != null && revision.equals(row.optString("revision")) && row.optInt("dataset") == EXTENDS) {
            // The new trials come after the ones it answered: a finished row goes back to 작업별 평가 for them.
            put(row, "dataset", DATASET);
            if (!RUNNING.contains(row.optString("stage"))) put(row, "stage", SPECIALIST);
            return;
        }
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
                            QUEUED,
                            "cursor",
                            0,
                            "samples",
                            obj()));
    }

    /** What the endpoint can be asked (its modalities and context against each task's trials): kept, and the row moves on. */
    public void capability(String key, java.util.Collection<String> supported, java.util.Collection<String> unsupported) {
        JSONObject row = row(key);
        if (row == null) return;
        put(row, "supported", new org.json.JSONArray(new java.util.TreeSet<>(supported)));
        put(row, "unsupported", new org.json.JSONArray(new java.util.TreeSet<>(unsupported)));
        if (QUEUED.equals(row.optString("stage"))) put(row, "stage", CAPABILITY);
    }

    public boolean checked(String key) {
        JSONObject row = row(key);
        return row != null && row.has("supported");
    }

    /** Whether a task was found to be one this endpoint cannot be asked (an image task for a text model …). */
    public boolean unsupported(String key, String task) {
        JSONObject row = row(key);
        org.json.JSONArray no = row == null ? null : row.optJSONArray("unsupported");
        for (int i = 0; no != null && i < no.length(); i++) if (task.equals(no.optString(i))) return true;
        return false;
    }

    /** The tasks whose labelled items it passed: three or more asked, four in five right. */
    public java.util.Set<String> verifiedTasks(String key) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        JSONObject row = row(key), samples = row == null ? null : row.optJSONObject("samples");
        if (samples == null) return out;
        for (var it = samples.keys(); it.hasNext(); ) {
            String task = it.next();
            JSONObject v = samples.optJSONObject(task);
            int total = v.optInt("total"), right = v.optInt("right");
            if (total >= 3 && right >= Math.ceil(.8 * total)) out.add(task);
        }
        return out;
    }

    /** Where a finished row ends: CANDIDATE (the phone screens 7 in 10 and another task passed), VERIFIED, or EVALUATED. */
    public String finalStage(String key) {
        JSONObject row = row(key), samples = row == null ? null : row.optJSONObject("samples");
        JSONObject screens = samples == null ? null : samples.optJSONObject("phone_ui_action");
        java.util.Set<String> passed = verifiedTasks(key);
        boolean base = screens != null && screens.optInt("total") >= 10 && screens.optInt("right") >= 7;
        java.util.Set<String> others = new java.util.TreeSet<>(passed);
        others.remove("phone_ui_action");
        if (base && !others.isEmpty()) return CANDIDATE;
        return passed.isEmpty() ? EVALUATED : VERIFIED;
    }

    /** How many rows are at each stage (every stage named, in order). */
    public java.util.Map<String, Integer> stages() {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (String stage : STAGES) out.put(stage, 0);
        for (var it = rows.keys(); it.hasNext(); ) {
            String stage = row(it.next()).optString("stage");
            if ("complete".equals(stage)) stage = EVALUATED;
            out.merge(stage, 1, Integer::sum);
        }
        return out;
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
            if (RUNNING.contains(row(it.next()).optString("stage"))) n++;
        return n;
    }
}
