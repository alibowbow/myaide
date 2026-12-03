package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The forecast journal: every signal the radar raised (a theme igniting, a candidate found, an alert) is written down when
 * it is raised, with what was known then (state, scores, members, the probability as it was stated), and scored later from
 * the bars only: the theme's equal-weight excess over SPY after 1, 3, 5, 10, 20 and 60 trading days, the best and worst
 * points within 20 days, and hit or miss. Nothing is deleted or rewritten: a failed signal stays a failure, and outcomes
 * are filled in once. Plain Java (tools/MetaRadarRegression).
 */
public final class Journal {
    private Journal() {}

    public static final int[] HORIZONS = {1, 3, 5, 10, 20, 60};
    /** A forecast is judged after 20 trading days (the stated horizon): a hit when the theme went the way it said against SPY. */
    public static final int JUDGED_AT = 20;

    public static final class Forecast {
        public String id = "", theme = "", kind = "", state = "", scenario = "", by = "";
        public int day;
        public long createdAt;
        public double probability = Double.NaN;
        public boolean calibrated;
        public JSONObject scores = new JSONObject();
        public final List<String> members = new ArrayList<>();
        public JSONObject outcome = new JSONObject();

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "id", id); Bars.put(o, "theme", theme); Bars.put(o, "kind", kind); Bars.put(o, "state", state); Bars.put(o, "scenario", scenario);
            Bars.put(o, "by", by); Bars.put(o, "day", day); Bars.put(o, "created_at", createdAt); Bars.put(o, "probability", Bars.num(probability));
            Bars.put(o, "calibrated", calibrated); Bars.put(o, "scores", scores); Bars.put(o, "members", new JSONArray(members)); Bars.put(o, "outcome", outcome);
            return o;
        }
        public static Forecast fromJson(JSONObject o) {
            Forecast f = new Forecast();
            f.id = o.optString("id"); f.theme = o.optString("theme"); f.kind = o.optString("kind"); f.state = o.optString("state");
            f.scenario = o.optString("scenario"); f.by = o.optString("by"); f.day = o.optInt("day"); f.createdAt = o.optLong("created_at");
            f.probability = o.isNull("probability") ? Double.NaN : o.optDouble("probability", Double.NaN); f.calibrated = o.optBoolean("calibrated");
            f.scores = o.optJSONObject("scores") == null ? new JSONObject() : o.optJSONObject("scores");
            Catalysts.strings(o.optJSONArray("members"), f.members);
            f.outcome = o.optJSONObject("outcome") == null ? new JSONObject() : o.optJSONObject("outcome");
            return f;
        }
        public boolean judged() { return outcome.has("hit"); }
    }

    /** Warnings (overheated, distribution, decline) are right when the theme then lags SPY; the rest when it beats SPY. */
    public static final java.util.Set<String> BEARISH = java.util.Set.of("overheated", "distribution", "decline");
    public static boolean bearish(String kind) { return BEARISH.contains(kind); }

    /** One forecast per theme, kind and day (the same signal raised twice in a day is one forecast). */
    public static String idFor(String theme, String kind, int day) { return "f_" + theme + "_" + kind + "_" + day; }

    /**
     * Fills in what can be known now: each horizon whose day has come, once, and the verdict at JUDGED_AT. Members' bars and
     * SPY's; the theme is the equal-weight average of the members it had then. Returns true when something new was filled.
     */
    public static boolean score(Forecast f, Map<String, Bars> bars, Bars spy, double costBps) {
        boolean changed = against(f, costBps);
        if (spy == null) return changed;
        int start = spy.indexOn(f.day);
        if (start < 0) start = spy.lastAtOrBefore(f.day);
        if (start < 0) return changed;
        // The round trip's cost always counts against the signal: a buy idea earns the excess less the cost, a warning (acting on it
        // means selling or staying out) is right only when the theme lags by more than the cost. Before, the cost was taken off a
        // warning's excess too, so a theme that beat SPY by 0.2% counted as the warning's hit.
        double cost = (bearish(f.kind) ? 1 : -1) * costBps / 10_000.0;
        for (int h : HORIZONS) {
            String key = "ex" + h;
            if (f.outcome.has(key) || start + h >= spy.size) continue;
            double ex = themeExcess(f.members, bars, spy, start, start + h);
            if (!Bars.good(ex)) continue;
            Bars.put(f.outcome, key, Math.round((ex + cost) * 10_000) / 10_000.0);
            if (!f.outcome.has(COST_SIDE)) Bars.put(f.outcome, COST_SIDE, "against");
            changed = true;
        }
        if (!f.outcome.has("mfe") && start + JUDGED_AT < spy.size) {
            double best = -Double.MAX_VALUE, worst = Double.MAX_VALUE;
            for (int k = 1; k <= JUDGED_AT; k++) {
                double ex = themeExcess(f.members, bars, spy, start, start + k);
                if (!Bars.good(ex)) continue;
                best = Math.max(best, ex); worst = Math.min(worst, ex);
            }
            if (best > -Double.MAX_VALUE) { Bars.put(f.outcome, "mfe", Math.round(best * 10_000) / 10_000.0); Bars.put(f.outcome, "mae", Math.round(worst * 10_000) / 10_000.0); changed = true; }
        }
        if (!f.judged() && f.outcome.has("ex" + JUDGED_AT)) {
            double ex = f.outcome.optDouble("ex" + JUDGED_AT);
            Bars.put(f.outcome, "hit", bearish(f.kind) ? ex < 0 : ex > 0);
            changed = true;
        }
        return changed;
    }
    /** Marks an outcome whose cost was put against the signal (warnings scored before that mark had it the wrong way). */
    static final String COST_SIDE = "cost_side";
    /**
     * A warning scored before the cost was put against it: its excesses had the cost taken off (twice the cost too low), so they
     * are put right once and its hit judged again. A buy idea's were already right. Returns true when it changed something.
     */
    static boolean against(Forecast f, double costBps) {
        if (f.outcome.has(COST_SIDE) || !bearish(f.kind)) return false;
        boolean any = false;
        for (int h : HORIZONS) {
            String key = "ex" + h;
            if (!f.outcome.has(key) || f.outcome.isNull(key)) continue;
            Bars.put(f.outcome, key, Math.round((f.outcome.optDouble(key) + 2 * costBps / 10_000.0) * 10_000) / 10_000.0);
            any = true;
        }
        if (!any) return false;
        Bars.put(f.outcome, COST_SIDE, "against");
        if (f.outcome.has("hit") && f.outcome.has("ex" + JUDGED_AT)) Bars.put(f.outcome, "hit", f.outcome.optDouble("ex" + JUDGED_AT) < 0);
        return true;
    }
    /** The members' equal-weight return from day index a to b of SPY's calendar, less SPY's. NaN if no member has both days. */
    public static double themeExcess(List<String> members, Map<String, Bars> bars, Bars spy, int a, int b) {
        if (a < 0 || b >= spy.size) return Double.NaN;
        double sum = 0; int n = 0;
        for (String s : members) {
            Bars x = bars.get(s);
            if (x == null) continue;
            int i = x.indexOn(spy.day[a]), j = x.indexOn(spy.day[b]);
            if (i < 0 || j < 0 || !(x.close[i] > 0)) continue;
            sum += x.close[j] / x.close[i] - 1; n++;
        }
        if (n == 0) return Double.NaN;
        return sum / n - (spy.close[b] / spy.close[a] - 1);
    }

    /** Hit rates and average excess of judged forecasts, grouped by a key (theme, kind or "by"). */
    public static JSONObject summary(List<Forecast> all, String groupBy) {
        JSONObject out = new JSONObject();
        java.util.Map<String, double[]> g = new java.util.LinkedHashMap<>();
        for (Forecast f : all) {
            if (!f.judged()) continue;
            String k = switch (groupBy) { case "theme" -> f.theme; case "kind" -> f.kind; default -> f.by.isEmpty() ? "엔진" : f.by; };
            double[] a = g.computeIfAbsent(k, x -> new double[3]);
            a[0]++; if (f.outcome.optBoolean("hit")) a[1]++; a[2] += f.outcome.optDouble("ex" + JUDGED_AT, 0);
        }
        for (java.util.Map.Entry<String, double[]> e : g.entrySet()) {
            double[] a = e.getValue();
            Bars.put(out, e.getKey(), ThemeMath.Jsonish.obj("n", (int) a[0], "hit_rate", Math.round(a[1] / a[0] * 1000) / 1000.0, "avg_ex20", Math.round(a[2] / a[0] * 10_000) / 10_000.0));
        }
        return out;
    }
}
