package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * What the decision judges did on this phone, call by call (준, 2026-12-08: "실제 사용 데이터를 기반으로 각 모델의 성능을 기록",
 * "가짜 벤치마크, 가짜 성공률, 임의의 비용 및 속도 … 구현하지 않는다"): every Decisions call the app makes — 음성조작's judge, the
 * phone steps (폰 조작 디시전: the voice talk, 퍼레, a macro), 퍼레 반응 — is one line: when, where, which judge and model, the
 * model that served it (OpenRouter names its exact build), how long it took, whether an answer came, the answer's highest
 * confidence, whether a picture went, and what it cost when the judge said so (OpenRouter's usage.cost). Nothing in the line is
 * made up: a number not known is left out. The counts — calls, answered share, median and 95th-percentile time, confident share,
 * cost — come only from these lines, and a model is said to have slipped only on its own last calls. Plain Java
 * (tools/OpenRouterDecisionsRegression).
 */
public final class DecisionStats {
    private DecisionStats() {}
    /** Lines kept on the phone (the oldest go first). */
    public static final int KEPT = 2000;
    /** A model's last calls looked at for slipping, and how many of them failing is a slip. */
    public static final int RECENT = 10, SLIPPED = 5;
    /** Where a call came from. */
    public static final String VOICE_CONTROL = "음성조작", PHONE = "폰 조작", BUDDY = "퍼레", TALK = "음성 대화", MACRO = "매크로", BENCH = "디시전 테스트";

    /** One call. confidence and cost NaN when not known; served "" when the judge did not say. */
    public record Call(long at, String where, String judge, String model, String served, String provider, long ms, boolean ok,
                       String error, double confidence, boolean picture, double cost) {}

    public static JSONObject json(Call c) {
        JSONObject o = obj("at", c.at(), "where", c.where(), "judge", c.judge(), "model", c.model(), "ms", c.ms(), "ok", c.ok());
        if (!c.served().isEmpty()) put(o, "served", c.served());
        if (!c.provider().isEmpty()) put(o, "provider", c.provider());
        if (!c.error().isEmpty()) put(o, "error", c.error());
        if (!Double.isNaN(c.confidence())) put(o, "confidence", c.confidence());
        if (c.picture()) put(o, "picture", true);
        if (!Double.isNaN(c.cost())) put(o, "cost", c.cost());
        return o;
    }
    public static Call call(JSONObject o) {
        if (o == null || o.optString("judge").isEmpty()) return null;
        return new Call(o.optLong("at"), o.optString("where"), o.optString("judge"), o.optString("model"), o.optString("served"), o.optString("provider"),
            o.optLong("ms"), o.optBoolean("ok"), o.optString("error"), o.has("confidence") ? o.optDouble("confidence", Double.NaN) : Double.NaN,
            o.optBoolean("picture"), o.has("cost") ? o.optDouble("cost", Double.NaN) : Double.NaN);
    }
    /** The lines of a kept log (one JSON object a line; a broken line is skipped). */
    public static List<Call> read(String text) {
        List<Call> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\n")) {
            if (line.isBlank()) continue;
            try { Call c = call(new JSONObject(line)); if (c != null) out.add(c); } catch (Exception broken) { /* skipped */ }
        }
        return out;
    }

    /** The highest confidence among an answer's answers (Gemini's shape), NaN when none. */
    public static double confidence(JSONObject answer) {
        JSONObject answers = answer == null ? null : answer.optJSONObject("answers");
        double best = Double.NaN;
        if (answers != null) for (java.util.Iterator<String> it = answers.keys(); it.hasNext(); ) {
            JSONObject a = answers.optJSONObject(it.next());
            if (a == null || !a.has("confidence")) continue;
            double c = a.optDouble("confidence", Double.NaN);
            if (!Double.isNaN(c) && (Double.isNaN(best) || c > best)) best = c;
        }
        return best;
    }
    /** The next question's confidence when there is one (the move), else the highest. */
    public static double moveConfidence(JSONObject answer) {
        JSONObject answers = answer == null ? null : answer.optJSONObject("answers");
        JSONObject next = answers == null ? null : answers.optJSONObject("next");
        return next != null && next.has("confidence") ? next.optDouble("confidence", Double.NaN) : confidence(answer);
    }

    /** One judge-and-model's counts. p50, p95 in ms (-1 none answered); cost the sum of the costs said (NaN none said). */
    public record Stat(String judge, String model, int calls, int answered, long p50, long p95, int confident, double cost, int costed,
                       long lastAt, String lastError, boolean slipped) {
        public double answeredShare() { return calls == 0 ? Double.NaN : answered / (double) calls; }
        public double confidentShare() { return answered == 0 ? Double.NaN : confident / (double) answered; }
    }
    /** The key a call is counted under: the judge and the model asked for. */
    public static String key(String judge, String model) { return judge + "|" + (model == null ? "" : model); }

    /** Counts by judge and model, most used first. Only calls at or after since count. */
    public static List<Stat> stats(List<Call> calls, long since) {
        Map<String, List<Call>> by = new LinkedHashMap<>();
        for (Call c : calls) if (c.at() >= since && !BENCH.equals(c.where())) by.computeIfAbsent(key(c.judge(), c.model()), k -> new ArrayList<>()).add(c);
        List<Stat> out = new ArrayList<>();
        for (List<Call> list : by.values()) out.add(stat(list));
        out.sort((a, b) -> b.calls() != a.calls() ? Integer.compare(b.calls(), a.calls()) : Long.compare(b.lastAt(), a.lastAt()));
        return out;
    }
    /** One judge-and-model's counts from its calls (in the order made). */
    public static Stat stat(List<Call> list) {
        List<Long> times = new ArrayList<>();
        int answered = 0, confident = 0, costed = 0; double cost = 0; long last = 0; String error = "";
        for (Call c : list) {
            if (c.ok()) { answered++; times.add(c.ms()); if (!Double.isNaN(c.confidence()) && c.confidence() >= DecisionPhone.CONFIDENT) confident++; }
            else if (c.at() >= last) error = c.error();
            if (!Double.isNaN(c.cost())) { cost += c.cost(); costed++; }
            if (c.at() >= last) { last = c.at(); if (c.ok()) error = ""; }
        }
        Collections.sort(times);
        Call first = list.get(0);
        return new Stat(first.judge(), first.model(), list.size(), answered, percentile(times, 50), percentile(times, 95), confident,
            costed == 0 ? Double.NaN : cost, costed, last, error, slipped(list));
    }
    /** The p-th percentile (nearest rank) of sorted times, -1 when none. */
    public static long percentile(List<Long> sorted, int p) {
        if (sorted.isEmpty()) return -1;
        int rank = (int) Math.ceil(p / 100.0 * sorted.size());
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
    }
    /** A model slipped: SLIPPED or more of its last RECENT calls got no answer. */
    public static boolean slipped(List<Call> list) {
        int failed = 0, seen = 0;
        for (int i = list.size() - 1; i >= 0 && seen < RECENT; i--, seen++) if (!list.get(i).ok()) failed++;
        return failed >= SLIPPED;
    }
    /** The counts of one judge and model, or null when it was never used. */
    public static Stat of(List<Stat> stats, String judge, String model) {
        for (Stat s : stats) if (s.judge().equals(judge) && s.model().equals(model)) return s;
        return null;
    }
    /** Cost said for calls since, by where they came from (US dollars; only what the judges said). */
    public static Map<String, Double> costByWhere(List<Call> calls, long since) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Call c : calls) if (c.at() >= since && !Double.isNaN(c.cost())) out.merge(c.where(), c.cost(), Double::sum);
        return out;
    }

    /** "12번 · 답 92% · 0.8초(느릴 때 1.9초)" for a row; "" when never used. */
    public static String line(Stat s) {
        if (s == null || s.calls() == 0) return "";
        StringBuilder b = new StringBuilder().append(s.calls()).append("번 · 답 ").append(Math.round(s.answeredShare() * 100)).append('%');
        if (s.p50() >= 0) b.append(" · ").append(seconds(s.p50())).append(s.calls() >= 5 && s.p95() > s.p50() ? "(느릴 때 " + seconds(s.p95()) + ")" : "");
        if (!Double.isNaN(s.cost())) b.append(" · ").append(OpenRouterCatalog.dollars(s.cost()));
        if (s.slipped()) b.append(" · 최근 실패 많음");
        return b.toString();
    }
    public static String seconds(long ms) { return ms < 1000 ? ms + "ms" : String.format(Locale.US, "%.1f초", ms / 1000.0); }
}
