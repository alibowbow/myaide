package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The forecast journal: every signal the radar raised (a theme igniting, a candidate found, an alert) is written down when
 * it is raised, with what was known then (state, scores, members, the probability as it was stated), and scored later from
 * the bars only: the theme's equal-weight excess over SPY after 1, 3, 5, 10, 20 and 60 trading days, the best and worst
 * points within 20 days, and hit or miss. Nothing is deleted or rewritten: a failed signal stays a failure, and outcomes
 * are filled in once. A signal is read from a close (or after it), and that close has passed: the holding starts at the
 * next session's open (지시서 §15). Forecasts scored before that rule keep the close they were scored from, marked, so one
 * forecast has one basis. Plain Java (tools/MetaRadarRegression).
 */
public final class Journal {
    private Journal() {}

    public static final int[] HORIZONS = {1, 3, 5, 10, 20, 60};
    /** A forecast is judged after 20 trading days (the stated horizon): a hit when the theme went the way it said against SPY. */
    public static final int JUDGED_AT = 20;
    /** outcome.entry: where the holding started. */
    public static final String ENTRY = "entry", NEXT_OPEN = "next_open", SIGNAL_CLOSE = "signal_close";
    /** A forecast is invalidated when the theme went this far the wrong way against SPY within JUDGED_AT days (outcome.invalidated). */
    public static final double INVALID_AT = 0.10;
    /** What the engine's own signals say, by whom, over what, and what would make them wrong (지시서 §17). */
    public static String invalidation(String kind) {
        return bearish(kind) ? "20거래일 안에 SPY보다 " + Math.round(INVALID_AT * 100) + "% 넘게 앞서면 무효"
                : "20거래일 안에 SPY보다 " + Math.round(INVALID_AT * 100) + "% 넘게 뒤지면 무효";
    }

    /**
     * What becomes of a security after its own bars end: a ticker change's new symbol (the same company: its bars go on), or a
     * delisting (the last close is what a holder got). Without one, a member whose bars stop is left out, as before.
     */
    public record Links(Map<String, String> renamed, Set<String> delisted) {
        public static final Links NONE = new Links(Map.of(), Set.of());
        public static Links of(List<Actions.Action> actions) {
            Map<String, String> renamed = new HashMap<>();
            Set<String> delisted = new HashSet<>();
            for (Actions.Action a : actions) {
                if (a.kind().equals("ticker_change") && !a.other().isEmpty()) renamed.put(a.symbol(), a.other());
                else if (a.kind().equals("delisted")) delisted.add(a.symbol());
            }
            return new Links(renamed, delisted);
        }
    }

    public static final class Forecast {
        public String id = "", theme = "", kind = "", state = "", scenario = "", by = "", invalidation = "";
        /** Trading days the forecast is judged over (JUDGED_AT for the engine's signals). */
        public int day, horizon = JUDGED_AT;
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
            Bars.put(o, "horizon", horizon); Bars.put(o, "invalidation", invalidation);
            Bars.put(o, "calibrated", calibrated); Bars.put(o, "scores", scores); Bars.put(o, "members", new JSONArray(members)); Bars.put(o, "outcome", outcome);
            return o;
        }
        public static Forecast fromJson(JSONObject o) {
            Forecast f = new Forecast();
            f.id = o.optString("id"); f.theme = o.optString("theme"); f.kind = o.optString("kind"); f.state = o.optString("state");
            f.scenario = o.optString("scenario"); f.by = o.optString("by"); f.day = o.optInt("day"); f.createdAt = o.optLong("created_at");
            f.horizon = o.optInt("horizon", JUDGED_AT); f.invalidation = o.optString("invalidation", "");
            if (f.invalidation.isEmpty() && f.by.equals("엔진")) f.invalidation = invalidation(f.kind);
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
    public static boolean score(Forecast f, Map<String, Bars> bars, Bars spy, double costBps) { return score(f, bars, spy, costBps, Links.NONE); }
    public static boolean score(Forecast f, Map<String, Bars> bars, Bars spy, double costBps, Links links) {
        boolean changed = against(f, costBps);
        String entry = f.outcome.optString(ENTRY, "");
        if (entry.isEmpty()) {
            boolean scored = false;
            for (int h : HORIZONS) if (f.outcome.has("ex" + h)) scored = true;
            entry = scored ? SIGNAL_CLOSE : NEXT_OPEN;
            Bars.put(f.outcome, ENTRY, entry);
            changed = true;
        }
        boolean next = entry.equals(NEXT_OPEN);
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
            double ex = next ? fromNextOpen(f.members, bars, spy, start, start + h, links) : themeExcess(f.members, bars, spy, start, start + h);
            if (!Bars.good(ex)) continue;
            Bars.put(f.outcome, key, Math.round((ex + cost) * 10_000) / 10_000.0);
            if (!f.outcome.has(COST_SIDE)) Bars.put(f.outcome, COST_SIDE, "against");
            changed = true;
        }
        if (!f.outcome.has("mfe") && start + JUDGED_AT < spy.size) {
            double best = -Double.MAX_VALUE, worst = Double.MAX_VALUE;
            for (int k = 1; k <= JUDGED_AT; k++) {
                double ex = next ? fromNextOpen(f.members, bars, spy, start, start + k, links) : themeExcess(f.members, bars, spy, start, start + k);
                if (!Bars.good(ex)) continue;
                best = Math.max(best, ex); worst = Math.min(worst, ex);
            }
            if (best > -Double.MAX_VALUE) {
                Bars.put(f.outcome, "mfe", Math.round(best * 10_000) / 10_000.0); Bars.put(f.outcome, "mae", Math.round(worst * 10_000) / 10_000.0);
                Bars.put(f.outcome, "invalidated", bearish(f.kind) ? best >= INVALID_AT : worst <= -INVALID_AT);
                changed = true;
            }
        }
        if (f.outcome.has("mfe") && !f.outcome.has("invalidated")) {
            Bars.put(f.outcome, "invalidated", bearish(f.kind) ? f.outcome.optDouble("mfe") >= INVALID_AT : f.outcome.optDouble("mae") <= -INVALID_AT);
            changed = true;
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

    /**
     * The members' equal-weight return bought at the open of the session after `signal` (index on SPY's calendar) and sold at the
     * close of `exit`, less SPY's on the same terms. A signal read from a close cannot be filled at that close: it has passed.
     * A member that did not trade that next session is not bought; one with no open recorded is bought at that session's close
     * (later still, never the passed close). One whose bars end before `exit` is sold where Links says (its new ticker, or its
     * last close when delisted), else left out. NaN when no member could be bought and sold.
     */
    public static double fromNextOpen(List<String> members, Map<String, Bars> bars, Bars spy, int signal, int exit, Links links) {
        int in = signal + 1;
        if (signal < 0 || in > exit || exit >= spy.size) return Double.NaN;
        double spyIn = spy.open[in] > 0 ? spy.open[in] : spy.close[in];
        if (!(spyIn > 0)) return Double.NaN;
        int dayIn = spy.day[in], dayOut = spy.day[exit];
        double sum = 0; int n = 0;
        for (String s : members) {
            Bars x = bars.get(s);
            if (x == null) continue;
            int i = x.indexOn(dayIn);
            if (i < 0) continue;
            double buy = x.open[i] > 0 ? x.open[i] : x.close[i];
            double sell = exitPrice(s, x, dayOut, bars, links == null ? Links.NONE : links);
            if (!(buy > 0) || !Bars.good(sell)) continue;
            sum += sell / buy - 1; n++;
        }
        if (n == 0) return Double.NaN;
        return sum / n - (spy.close[exit] / spyIn - 1);
    }
    static double exitPrice(String s, Bars x, int day, Map<String, Bars> bars, Links links) {
        int j = x.indexOn(day);
        if (j >= 0) return x.close[j];
        if (x.size == 0 || x.day[x.size - 1] >= day) return Double.NaN;  // a missing day inside the series: not an end
        String next = links.renamed().get(s);
        if (next != null) {
            Bars y = bars.get(next);
            int k = y == null ? -1 : y.indexOn(day);
            return k >= 0 ? y.close[k] : Double.NaN;
        }
        return links.delisted().contains(s) ? x.close[x.size - 1] : Double.NaN;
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
