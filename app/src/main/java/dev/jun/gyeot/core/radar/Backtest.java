package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Replays a theme day by day with only what was known each day, and scores the signals it would have raised. Each day the
 * snapshot is computed "as of" that day (no later bar is read; the check is counted), catalysts collected after the day are
 * left out (a model that already knows what happened explaining it is not a forecast), and the forward outcome (the
 * theme's equal-weight excess over SPY after 1–60 days, less costs) is read only to score. Reported: precision, recall,
 * false positive rate, lead time, expectancy, max drawdown, a calibration table with a Brier score, and a walk-forward run
 * that picks the threshold on earlier data and tests it on the next block. The biases it cannot remove are listed with the
 * result (members are today's list: survivorship; themes were chosen now: selection). Plain Java (tools/MetaRadarRegression).
 */
public final class Backtest {
    private Backtest() {}

    public record Config(int from, int to, double threshold, double surge, int horizon, double costBps, int cooldown, String signal,
                         boolean hindsightCatalysts, Scores.Weights weights) {
        /** The live alert's rule ("live"); "emerging" crosses the threshold on one day, "state" takes a lifecycle move up. */
        public static Config standard(int from, int to) { return new Config(from, to, 60, 0.15, 20, 30, 10, "live", false, Scores.DEFAULT); }
        public Config withThreshold(double t) { return new Config(from, to, t, surge, horizon, costBps, cooldown, signal, hindsightCatalysts, weights); }
        public JSONObject toJson() {
            return ThemeMath.Jsonish.obj("from", from, "to", to, "threshold", threshold, "surge", surge, "horizon", horizon, "cost_bps", costBps,
                    "cooldown", cooldown, "signal", signal, "hindsight_catalysts", hindsightCatalysts, "weights", weights.id());
        }
    }

    /** One replayed day: the as-of numbers the signal read, and the forward truth used only to score. */
    public record Day(int day, Double emerging, String state, boolean signal, double fwd, double mfe, double mae, boolean surgeStart) {}

    public static final class Result {
        public final List<Day> days = new ArrayList<>();
        public final List<JSONObject> signals = new ArrayList<>();
        public final List<String> biases = new ArrayList<>();
        public int leakChecks, leaks, surges, truePositives, falsePositives, detected, negatives;
        public double precision = Double.NaN, recall = Double.NaN, falsePositiveRate = Double.NaN, leadTime = Double.NaN, expectancy = Double.NaN,
                maxDrawdown = Double.NaN, brier = Double.NaN;
        public JSONArray calibration = new JSONArray();
        public JSONObject walkForward = new JSONObject();

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "signals", signals.size()); Bars.put(o, "surges", surges); Bars.put(o, "true_positives", truePositives);
            Bars.put(o, "false_positives", falsePositives); Bars.put(o, "precision", Bars.num(round(precision))); Bars.put(o, "recall", Bars.num(round(recall)));
            Bars.put(o, "false_positive_rate", Bars.num(round(falsePositiveRate))); Bars.put(o, "lead_time_days", Bars.num(round(leadTime)));
            Bars.put(o, "expectancy", Bars.num(round(expectancy))); Bars.put(o, "max_drawdown", Bars.num(round(maxDrawdown)));
            Bars.put(o, "brier", Bars.num(round(brier))); Bars.put(o, "calibration", calibration); Bars.put(o, "walk_forward", walkForward);
            Bars.put(o, "leak_checks", leakChecks); Bars.put(o, "leaks", leaks); Bars.put(o, "biases", new JSONArray(biases));
            JSONArray sig = new JSONArray();
            for (JSONObject s : signals) sig.put(s);
            Bars.put(o, "signal_list", sig);
            JSONArray d = new JSONArray();
            for (Day x : days) d.put(ThemeMath.Jsonish.obj("day", x.day(), "e", x.emerging() == null ? null : Math.round(x.emerging() * 10) / 10.0,
                    "s", x.state(), "sig", x.signal(), "fwd", Bars.num(round(x.fwd()))));
            Bars.put(o, "days", d);
            return o;
        }
    }
    static double round(double x) { return Bars.good(x) ? Math.round(x * 10_000) / 10_000.0 : x; }
    /** Trading days replayed before a period without being recorded. */
    static final int WARMUP = 40;

    /** The replay of one theme. members: the list used (today's, noted as a bias); catalysts may be empty. */
    public static Result run(String theme, List<ThemeMath.Member> members, Map<String, Bars> bars, ThemeMath.Bench bench, List<Catalysts.Catalyst> catalysts,
                             Config cfg) {
        return run(theme, members, bars, bench, catalysts, cfg, false);
    }
    /**
     * purge: the forward truth may not reach past the period's end (training blocks in a walk-forward, so a threshold is never
     * chosen with outcomes that fall in the block it is then tested on).
     */
    static Result run(String theme, List<ThemeMath.Member> members, Map<String, Bars> bars, ThemeMath.Bench bench, List<Catalysts.Catalyst> catalysts,
                      Config cfg, boolean purge) {
        Result r = new Result();
        Bars spy = bench.spy();
        int a = spy.lastAtOrBefore(cfg.from()), b = spy.lastAtOrBefore(cfg.to());
        if (a < 0) a = 0;
        if (b < a) return r;
        List<String> syms = new ArrayList<>();
        for (ThemeMath.Member m : members) syms.add(m.symbol());
        Lifecycle.Track track = new Lifecycle.Track();
        Double before = null;
        int lastSignal = Integer.MIN_VALUE / 2, dwell = 0;
        List<Double> breadthHistory = new ArrayList<>();
        List<Double> breadth5 = new ArrayList<>();
        boolean told = false;
        // A warm-up before the period: the lifecycle, the day before's score and the streak start where they would be, not empty
        // (the first days of a period, a walk-forward's test block above all, read a theme just discovered). Nothing is recorded.
        for (int i = Math.max(0, a - WARMUP); i <= b; i++) {
            int day = spy.day[i];
            ThemeMath.Snapshot s = ThemeMath.of(theme, members, bars, bench, day);
            r.leakChecks++;
            if (s.day > day) r.leaks++;
            for (Quant.Metrics m : s.metrics.values()) { r.leakChecks++; if (m.day > day) r.leaks++; }
            long asOfMs = (day + 1L) * 86_400_000L - 1;
            Catalysts.Stats cs = Catalysts.stats(theme, catalysts, asOfMs, cfg.hindsightCatalysts(), false);
            breadthHistory.add(s.breadthOut20);
            breadth5.add(s.breadthOut5);
            double avgOut20 = Bars.good(s.breadthOut20Avg) ? s.breadthOut20Avg : average(breadthHistory, 20);
            Scores.Context ctx = new Scores.Context(cs, Double.NaN, Double.NaN, 0, Map.of(), avgOut20);
            Map<String, Scores.Score> sc = Scores.of(s, ctx, cfg.weights());
            Double e = sc.get("emerging").value();
            double b5 = breadth5.size() > 10 ? breadth5.get(breadth5.size() - 11) : Double.NaN;
            Lifecycle.Verdict v = Lifecycle.evaluate(track.state, new Lifecycle.Inputs(s, sc, cs, Double.NaN, b5, dwell));
            JSONObject change = Lifecycle.step(track, day, dwell, v, List.of());
            dwell = change != null ? 0 : dwell + 1;
            boolean sig;
            double th = cfg.threshold();
            if (cfg.signal().equals("state")) {
                sig = change != null && !change.optBoolean("first") && List.of("EARLY_FLOW", "IGNITION", "REACTIVATED").contains(change.optString("to"));
            } else if (cfg.signal().equals("live")) {
                // The live 발화 alert's rule (Radar.events): the threshold two days running, or a leap to 15 above it by 20 in a day;
                // told once per streak. The backtest crossed the threshold on one day before, a different signal from the alert's.
                boolean on = e != null && e >= th && (before != null && before >= th || e >= th + 15 && (before == null || e - before >= 20));
                sig = on && !told;
                if (on) told = true;
                if (e == null || e < th) told = false;
            } else {
                sig = e != null && e >= th && (before == null || before < th);
            }
            if (i < a) { before = e; continue; }
            if (sig && i - lastSignal < cfg.cooldown()) sig = false;
            if (sig) lastSignal = i;
            before = e;
            int end = purge ? b : spy.size - 1;
            double fwd = i + cfg.horizon() <= end ? Journal.themeExcess(syms, bars, spy, i, i + cfg.horizon()) : Double.NaN;
            double mfe = Double.NaN, mae = Double.NaN;
            for (int k = 1; k <= cfg.horizon() && i + k <= end; k++) {
                double x = Journal.themeExcess(syms, bars, spy, i, i + k);
                if (!Bars.good(x)) continue;
                mfe = Bars.good(mfe) ? Math.max(mfe, x) : x; mae = Bars.good(mae) ? Math.min(mae, x) : x;
            }
            r.days.add(new Day(day, e, track.state.name(), sig, fwd, mfe, mae, false));
        }
        // Surge starts: the first day of a run whose forward excess reaches the surge level.
        List<Day> d = r.days;
        boolean[] surge = new boolean[d.size()], start = new boolean[d.size()];
        for (int i = 0; i < d.size(); i++) surge[i] = Bars.good(d.get(i).fwd()) && d.get(i).fwd() >= cfg.surge();
        for (int i = 0; i < d.size(); i++) start[i] = surge[i] && (i == 0 || !surge[i - 1]);
        for (int i = 0; i < d.size(); i++) if (start[i]) {
            Day x = d.get(i);
            d.set(i, new Day(x.day(), x.emerging(), x.state(), x.signal(), x.fwd(), x.mfe(), x.mae(), true));
        }
        int window = 10;
        double sumFwd = 0; int withFwd = 0; double equity = 1, peak = 1, maxDd = 0;
        for (int i = 0; i < d.size(); i++) {
            Day x = d.get(i);
            if (!x.signal()) continue;
            boolean surgeSoon = false;
            for (int k = i; k < Math.min(d.size(), i + window + 1); k++) if (start[k] || surge[k]) { surgeSoon = true; break; }
            boolean judged = Bars.good(x.fwd());
            boolean hit = surgeSoon || judged && x.fwd() >= cfg.surge();
            if (judged || surgeSoon) { if (hit) r.truePositives++; else r.falsePositives++; }
            if (judged) {
                double net = x.fwd() - cfg.costBps() / 10_000.0;
                sumFwd += net; withFwd++;
                equity *= 1 + net; peak = Math.max(peak, equity); maxDd = Math.max(maxDd, 1 - equity / peak);
            }
            JSONObject s = ThemeMath.Jsonish.obj("day", x.day(), "emerging", x.emerging() == null ? null : Math.round(x.emerging() * 10) / 10.0, "state", x.state(),
                    "fwd", Bars.num(round(x.fwd())), "mfe", Bars.num(round(x.mfe())), "mae", Bars.num(round(x.mae())), "hit", judged || surgeSoon ? (Object) hit : null);
            r.signals.add(s);
        }
        int negativesDays = 0, falseDays = 0;
        for (int i = 0; i < d.size(); i++) {
            boolean soon = false;
            for (int k = i; k < Math.min(d.size(), i + window + 1); k++) if (start[k]) { soon = true; break; }
            if (!soon && Bars.good(d.get(i).fwd())) { negativesDays++; if (d.get(i).signal()) falseDays++; }
        }
        r.negatives = negativesDays;
        double leadSum = 0; int leads = 0;
        for (int i = 0; i < d.size(); i++) if (start[i]) {
            r.surges++;
            for (int k = Math.max(0, i - window); k <= i; k++) if (d.get(k).signal()) { r.detected++; leadSum += i - k; leads++; break; }
        }
        int judgedSignals = r.truePositives + r.falsePositives;
        r.precision = judgedSignals > 0 ? (double) r.truePositives / judgedSignals : Double.NaN;
        r.recall = r.surges > 0 ? (double) r.detected / r.surges : Double.NaN;
        r.falsePositiveRate = negativesDays > 0 ? (double) falseDays / negativesDays : Double.NaN;
        r.leadTime = leads > 0 ? leadSum / leads : Double.NaN;
        r.expectancy = withFwd > 0 ? sumFwd / withFwd : Double.NaN;
        r.maxDrawdown = withFwd > 0 ? maxDd : Double.NaN;
        // Calibration: the Emerging score read as a probability that the theme beats SPY over the horizon.
        int[] n = new int[5], hit = new int[5];
        double brier = 0; int bn = 0;
        for (Day x : d) {
            if (x.emerging() == null || !Bars.good(x.fwd())) continue;
            int bin = Math.min(4, (int) (x.emerging() / 20));
            boolean up = x.fwd() > 0;
            n[bin]++; if (up) hit[bin]++;
            double p = x.emerging() / 100;
            brier += (p - (up ? 1 : 0)) * (p - (up ? 1 : 0)); bn++;
        }
        for (int i = 0; i < 5; i++)
            r.calibration.put(ThemeMath.Jsonish.obj("bin", (i * 20) + "–" + (i * 20 + 20), "n", n[i], "beat_spy", n[i] > 0 ? Math.round((double) hit[i] / n[i] * 1000) / 1000.0 : null));
        r.brier = bn > 0 ? brier / bn : Double.NaN;
        r.biases.add("생존 편향: 오늘의 구성 종목으로 과거를 재현 (그때 없던·사라진 종목 미반영)");
        r.biases.add("선택 편향: 테마 목록을 지금 정함 (이미 오른 테마가 목록에 들어 있을 수 있음)");
        if (!cfg.hindsightCatalysts()) r.biases.add("촉매: 그날까지 수집된 것만 (과거 촉매는 대부분 비어 있어 가격·거래량 위주의 재현)");
        else r.biases.add("주의: 나중에 수집한 과거 촉매를 포함 (사후 지식이 섞임)");
        r.biases.add("비용 " + (int) cfg.costBps() + "bp 반영 · 체결 가능성은 거래대금 $1M 미만 종목을 얇음으로만 표시");
        r.biases.add("한 테마만 재현해서 '시장 주도'(테마 거래대금 상위) 상태는 나오지 않아요 · 기간 앞 " + WARMUP + "거래일은 준비로만 돌려요");
        if (cfg.signal().equals("live")) r.biases.add("신호: 실제 알림과 같은 규칙 (" + Math.round(cfg.threshold()) + "점 이틀 또는 " + Math.round(cfg.threshold() + 15) + "점으로 하루 +20)");
        return r;
    }
    static double average(List<Double> xs, int last) {
        double sum = 0; int n = 0;
        for (int i = Math.max(0, xs.size() - last); i < xs.size(); i++) if (Bars.good(xs.get(i))) { sum += xs.get(i); n++; }
        return n > 0 ? sum / n : Double.NaN;
    }

    /**
     * Walk-forward: the period is cut in `folds` blocks; for each block after the first, the threshold with the best
     * expectancy on everything before it is chosen and then tested on the block. Only the test blocks' results are summed.
     * Thresholds are only reported, never applied by themselves.
     */
    public static JSONObject walkForward(String theme, List<ThemeMath.Member> members, Map<String, Bars> bars, ThemeMath.Bench bench,
                                         List<Catalysts.Catalyst> catalysts, Config base, double[] thresholds, int folds) {
        Bars spy = bench.spy();
        int a = Math.max(0, spy.lastAtOrBefore(base.from())), b = spy.lastAtOrBefore(base.to());
        JSONObject out = new JSONObject();
        if (b - a < folds * 20) { Bars.put(out, "note", "기간이 짧아 워크포워드를 하지 않음"); return out; }
        int len = (b - a + 1) / folds;
        JSONArray blocks = new JSONArray();
        double testSum = 0; int testN = 0, testHits = 0;
        for (int f = 1; f < folds; f++) {
            int trainTo = spy.day[a + f * len - 1], testFrom = spy.day[a + f * len], testTo = spy.day[Math.min(b, a + (f + 1) * len - 1)];
            double best = thresholds[0], bestExp = -Double.MAX_VALUE;
            for (double t : thresholds) {
                Result tr = run(theme, members, bars, bench, catalysts, new Config(base.from(), trainTo, t, base.surge(), base.horizon(), base.costBps(),
                        base.cooldown(), base.signal(), base.hindsightCatalysts(), base.weights()), true);
                double exp = Bars.good(tr.expectancy) ? tr.expectancy : -1;
                if (exp > bestExp) { bestExp = exp; best = t; }
            }
            Result te = run(theme, members, bars, bench, catalysts, new Config(testFrom, testTo, best, base.surge(), base.horizon(), base.costBps(),
                    base.cooldown(), base.signal(), base.hindsightCatalysts(), base.weights()));
            for (JSONObject s : te.signals) {
                if (s.isNull("fwd")) continue;
                testSum += s.optDouble("fwd") - base.costBps() / 10_000.0; testN++;
                if (s.optBoolean("hit")) testHits++;
            }
            blocks.put(ThemeMath.Jsonish.obj("train_to", trainTo, "test_from", testFrom, "test_to", testTo, "threshold", best,
                    "test_signals", te.signals.size(), "test_precision", Bars.num(round(te.precision)), "test_expectancy", Bars.num(round(te.expectancy))));
        }
        Bars.put(out, "blocks", blocks);
        Bars.put(out, "test_signals", testN);
        Bars.put(out, "test_expectancy", testN > 0 ? round(testSum / testN) : null);
        Bars.put(out, "test_hit_rate", testN > 0 ? round((double) testHits / testN) : null);
        Bars.put(out, "note", "임계값은 앞 구간에서 고르고 다음 구간에서만 평가 · 자동 적용 안 함");
        return out;
    }

    /** Summary per theme for many themes (the lab's comparison table). */
    public static Map<String, JSONObject> compare(Map<String, Result> results) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        for (Map.Entry<String, Result> e : results.entrySet()) {
            JSONObject j = e.getValue().toJson();
            j.remove("days"); j.remove("signal_list");
            out.put(e.getKey(), j);
        }
        return out;
    }
}
