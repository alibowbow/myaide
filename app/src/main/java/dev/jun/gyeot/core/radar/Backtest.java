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
 * result. 지시서 §15: a signal is read from a close, so it is filled at the next session's open (Journal.fromNextOpen), and
 * the theme on each day is the one the radar had then (Composition.then: each membership's window from the theme book, ended
 * ones included, a delisted member sold at its last close and a renamed one followed to its new ticker), not today's list.
 * The members a signal is measured on are the ones the day's snapshot had fresh bars for, as the live journal records them.
 * Plain Java (tools/MetaRadarRegression).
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
        /** Each recorded day's members (the snapshot's fresh ones), in step with days. */
        public final List<List<String>> held = new ArrayList<>();
        public int leakChecks, leaks, surges, truePositives, falsePositives, detected, negatives, emptyDays;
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
            Bars.put(o, "empty_days", emptyDays); Bars.put(o, "entry", Journal.NEXT_OPEN);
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

    /** One membership's time in the theme as the book has it (ms; 0 = open): when it was put in, when it ended. */
    public record Window(String symbol, String relation, long from, long until) {
        boolean holds(long t) { return (from == 0 || from <= t) && (until == 0 || t <= until); }
    }
    /**
     * Who is in the theme on a day. today(): one list for every day (today's members: survivorship, said so). then(): the
     * memberships whose window holds the day's end, so a stock the radar found last week is not in last year's theme, and one
     * that ended (delisted, renamed) is in the days before. A membership taken out as a mistake (excluded, refuted) has no
     * window: the correction applies to the past too, while the journal keeps what was decided then.
     */
    public static final class Composition {
        final List<Window> windows;
        final List<ThemeMath.Member> fixed;
        public final Journal.Links links;
        private Composition(List<Window> windows, List<ThemeMath.Member> fixed, Journal.Links links) { this.windows = windows; this.fixed = fixed; this.links = links; }
        public static Composition today(List<ThemeMath.Member> members) { return new Composition(List.of(), members, Journal.Links.NONE); }
        public static Composition then(List<Window> windows, Journal.Links links) { return new Composition(windows, null, links == null ? Journal.Links.NONE : links); }
        /** From the theme book: every membership not taken out as a mistake, with its window. */
        public static Composition of(ThemeBook.Theme t, Journal.Links links) {
            List<Window> w = new ArrayList<>();
            for (ThemeBook.Membership m : t.members) {
                if (m.excluded || m.verified.equals("refuted")) continue;
                // an AI finding's valid_until is a re-check date ahead, not an end: only a past one ended the membership
                w.add(new Window(m.symbol, m.relation, m.validFrom, m.validUntil));
            }
            return then(w, links);
        }
        public boolean pointInTime() { return fixed == null; }
        /** The members on a day (one row per symbol). */
        public List<ThemeMath.Member> on(int day) {
            if (fixed != null) return fixed;
            long t = (day + 1L) * 86_400_000L - 1;
            List<ThemeMath.Member> out = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Window w : windows) if (w.holds(t) && seen.add(w.symbol())) out.add(new ThemeMath.Member(w.symbol(), w.relation(), Double.NaN));
            return out;
        }
        /** Every symbol it may hold on some day (the bars a replay needs, with a renamed one's new ticker). */
        public List<String> symbols() {
            java.util.Set<String> out = new java.util.LinkedHashSet<>();
            if (fixed != null) for (ThemeMath.Member m : fixed) out.add(m.symbol());
            for (Window w : windows) { out.add(w.symbol()); String next = links.renamed().get(w.symbol()); if (next != null) out.add(next); }
            return new ArrayList<>(out);
        }
    }
    /** Trading days replayed before a period without being recorded. */
    static final int WARMUP = 40;

    /** The replay of one theme with one list for every day (today's members, noted as a bias); catalysts may be empty. */
    public static Result run(String theme, List<ThemeMath.Member> members, Map<String, Bars> bars, ThemeMath.Bench bench, List<Catalysts.Catalyst> catalysts,
                             Config cfg) {
        return run(theme, Composition.today(members), bars, bench, catalysts, cfg, false);
    }
    /** The replay with the members each day had (Composition.then). */
    public static Result run(String theme, Composition comp, Map<String, Bars> bars, ThemeMath.Bench bench, List<Catalysts.Catalyst> catalysts, Config cfg) {
        return run(theme, comp, bars, bench, catalysts, cfg, false);
    }
    /**
     * purge: the forward truth may not reach past the period's end (training blocks in a walk-forward, so a threshold is never
     * chosen with outcomes that fall in the block it is then tested on).
     */
    static Result run(String theme, Composition comp, Map<String, Bars> bars, ThemeMath.Bench bench, List<Catalysts.Catalyst> catalysts,
                      Config cfg, boolean purge) {
        Result r = new Result();
        Bars spy = bench.spy();
        int a = spy.lastAtOrBefore(cfg.from()), b = spy.lastAtOrBefore(cfg.to());
        if (a < 0) a = 0;
        if (b < a) return r;
        List<List<String>> held = r.held;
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
            List<ThemeMath.Member> members = comp.on(day);
            if (i >= a && members.isEmpty()) r.emptyDays++;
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
            // measured on the members the day's snapshot had fresh bars for (the live journal's members), bought at the next
            // session's open: the close the signal was read from has passed
            List<String> syms = new ArrayList<>(s.metrics.keySet());
            java.util.Collections.sort(syms);
            double fwd = i + cfg.horizon() <= end ? Journal.fromNextOpen(syms, bars, spy, i, i + cfg.horizon(), comp.links) : Double.NaN;
            double mfe = Double.NaN, mae = Double.NaN;
            for (int k = 1; k <= cfg.horizon() && i + k <= end; k++) {
                double x = Journal.fromNextOpen(syms, bars, spy, i, i + k, comp.links);
                if (!Bars.good(x)) continue;
                mfe = Bars.good(mfe) ? Math.max(mfe, x) : x; mae = Bars.good(mae) ? Math.min(mae, x) : x;
            }
            r.days.add(new Day(day, e, track.state.name(), sig, fwd, mfe, mae, false));
            held.add(syms);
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
                    "fwd", Bars.num(round(x.fwd())), "mfe", Bars.num(round(x.mfe())), "mae", Bars.num(round(x.mae())), "hit", judged || surgeSoon ? (Object) hit : null,
                    "members", new JSONArray(held.get(i)));
            if (i + 1 < d.size()) Bars.put(s, "entry_day", d.get(i + 1).day());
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
        if (comp.pointInTime()) {
            r.biases.add("구성 종목: 그날 레이더에 있던 것만 (시드는 처음부터 · 나중에 찾은 종목은 찾은 날부터 · 끝난 종목은 끝난 날까지, 상장 폐지는 마지막 종가로 팔고 티커 변경은 새 티커로 이어요) · 그날 일봉이 없는 종목은 빠져요");
            r.biases.add("잘못으로 빼거나 반박된 종목은 지난 날에서도 빼요 (그때 낸 판단은 저널에 그대로) · 시드 목록 자체는 지금 고른 것이라 생존 편향이 남아요");
            if (r.emptyDays > 0) r.biases.add("그때 레이더에 구성 종목이 없던 날 " + r.emptyDays + "거래일은 계산하지 않았어요");
        } else r.biases.add("생존 편향: 오늘의 구성 종목으로 과거를 재현 (그때 없던·사라진 종목 미반영)");
        r.biases.add("선택 편향: 테마 목록을 지금 정함 (이미 오른 테마가 목록에 들어 있을 수 있음)");
        r.biases.add("체결: 마감에서 읽은 신호는 다음 거래일 시가에 사서 " + cfg.horizon() + "거래일째 종가에 팔아요 (지난 종가로 사지 않음, SPY도 같은 시각) · 장중 신호는 장중 체결 자료가 없어 평가하지 않아요");
        r.biases.add("제한된 모델: 실제 운영의 관심도·구성 종목 검증 비율·종목 위험(공시 희석)·시세 지연이 백테스트에는 없어 점수는 남은 비중으로 계산해요");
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
        return walkForward(theme, Composition.today(members), bars, bench, catalysts, base, thresholds, folds);
    }
    public static JSONObject walkForward(String theme, Composition members, Map<String, Bars> bars, ThemeMath.Bench bench,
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
