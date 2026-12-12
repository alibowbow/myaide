package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A theme's numbers as of a day, from its members' bars: an equal-weight index and a liquidity-weighted one (square root of
 * the 20-day dollar volume, no member above 25%), their returns and excess over SPY, relative strength and its
 * acceleration, breadth (how many members move, outperform, break out, trade loud), the theme's dollar volume against its
 * own past, and whether one stock is carrying the whole theme (then the median, not the mean, is what the scores read).
 * The calendar is SPY's trading days; nothing after the day is read. Plain Java (tools/MetaRadarRegression).
 */
public final class ThemeMath {
    private ThemeMath() {}

    /** How many trading days of index history a snapshot keeps (charts, rotation, lifecycle). */
    public static final int WINDOW = 260;
    /** A member whose last bar is more than this many trading days old does not count as moving with the theme. */
    public static final int STALE_DAYS = 5;
    /** The most one member may weigh in the liquidity-weighted index. */
    public static final double CAP = 0.25;

    public record Member(String symbol, String relation, double marketCap) {}
    public record Bench(Bars spy, Bars qqq, Bars iwm) {}

    public static final class Snapshot {
        public String theme = "";
        public int day = Integer.MIN_VALUE, members, fresh;
        public int[] days = new int[0];
        public double[] ew = new double[0], lw = new double[0], spy = new double[0];
        public double ewRet1 = Double.NaN, ewRet5 = Double.NaN, ewRet20 = Double.NaN, ewRet60 = Double.NaN, lwRet5 = Double.NaN, lwRet20 = Double.NaN;
        public double medianRet5 = Double.NaN, medianRet20 = Double.NaN, medianEx5 = Double.NaN, medianEx20 = Double.NaN;
        public double exSpy1 = Double.NaN, exSpy5 = Double.NaN, exSpy20 = Double.NaN, exSpy60 = Double.NaN, exSpy120 = Double.NaN;
        public double rsChange10 = Double.NaN, rsAccel = Double.NaN;
        /** The share of members ahead of SPY over 20 days, averaged over the last 20 days (지속성's breadth_persistence). */
        public double breadthOut20Avg = Double.NaN;
        public double breadthUp1 = Double.NaN, breadthOut5 = Double.NaN, breadthOut20 = Double.NaN, breadthNewHigh = Double.NaN,
                breadthAbove50 = Double.NaN, breadthLoud = Double.NaN, breakoutShare = Double.NaN, coMove = Double.NaN;
        public double dollarToday = Double.NaN, dollarRatio = Double.NaN, dollarZ = Double.NaN, medianRelVol = Double.NaN, medianSma20Gap = Double.NaN;
        public String topContributor = "";
        public double topShare = Double.NaN;
        public boolean singleStock, largeCapJoins;
        public final Map<String, Quant.Metrics> metrics = new HashMap<>();
        public final Map<String, Double> weights = new HashMap<>();

        public boolean has() { return fresh > 0 && days.length > 0; }
        /** The theme's 5-day move as the scores read it: the median when one stock carries it. */
        public double move5() { return singleStock ? medianEx5 : exSpy5; }
        public double move20() { return singleStock ? medianEx20 : exSpy20; }

        public JSONObject toJson(boolean withSeries) {
            JSONObject o = new JSONObject();
            Bars.put(o, "theme", theme); Bars.put(o, "day", day); Bars.put(o, "members", members); Bars.put(o, "fresh", fresh);
            Bars.put(o, "ew_ret1", Bars.num(ewRet1)); Bars.put(o, "ew_ret5", Bars.num(ewRet5)); Bars.put(o, "ew_ret20", Bars.num(ewRet20));
            Bars.put(o, "ew_ret60", Bars.num(ewRet60)); Bars.put(o, "lw_ret5", Bars.num(lwRet5)); Bars.put(o, "lw_ret20", Bars.num(lwRet20));
            Bars.put(o, "median_ret5", Bars.num(medianRet5)); Bars.put(o, "median_ret20", Bars.num(medianRet20));
            Bars.put(o, "ex_spy1", Bars.num(exSpy1)); Bars.put(o, "ex_spy5", Bars.num(exSpy5)); Bars.put(o, "ex_spy20", Bars.num(exSpy20));
            Bars.put(o, "ex_spy60", Bars.num(exSpy60)); Bars.put(o, "ex_spy120", Bars.num(exSpy120));
            Bars.put(o, "rs_chg10", Bars.num(rsChange10)); Bars.put(o, "rs_accel", Bars.num(rsAccel));
            Bars.put(o, "breadth_up1", Bars.num(breadthUp1)); Bars.put(o, "breadth_out5", Bars.num(breadthOut5)); Bars.put(o, "breadth_out20", Bars.num(breadthOut20));
            Bars.put(o, "breadth_new_high", Bars.num(breadthNewHigh)); Bars.put(o, "breadth_above50", Bars.num(breadthAbove50));
            Bars.put(o, "breadth_loud", Bars.num(breadthLoud)); Bars.put(o, "breakout_share", Bars.num(breakoutShare)); Bars.put(o, "co_move", Bars.num(coMove));
            Bars.put(o, "dollar_today", Bars.num(dollarToday)); Bars.put(o, "dollar_ratio", Bars.num(dollarRatio)); Bars.put(o, "dollar_z", Bars.num(dollarZ));
            Bars.put(o, "median_rel_vol", Bars.num(medianRelVol)); Bars.put(o, "median_sma20_gap", Bars.num(medianSma20Gap));
            Bars.put(o, "top_contributor", topContributor); Bars.put(o, "top_share", Bars.num(topShare));
            Bars.put(o, "single_stock", singleStock); Bars.put(o, "large_cap_joins", largeCapJoins);
            if (withSeries) {
                JSONArray d = new JSONArray(), e = new JSONArray(), l = new JSONArray(), s = new JSONArray();
                // A theme whose members have no bars yet (a new candidate) has the calendar but no theme series: empty there, not a crash.
                for (int i = 0; i < days.length; i++) {
                    d.put(days[i]); e.put(Bars.num(i < ew.length ? ew[i] : Double.NaN)); l.put(Bars.num(i < lw.length ? lw[i] : Double.NaN));
                    s.put(Bars.num(i < spy.length ? spy[i] : Double.NaN));
                }
                Bars.put(o, "series", Jsonish.obj("d", d, "ew", e, "lw", l, "spy", s));
            }
            return o;
        }
    }

    public static Snapshot of(String theme, List<Member> members, Map<String, Bars> bars, Bench bench, int asOf) {
        Snapshot s = new Snapshot();
        s.theme = theme; s.members = members.size();
        if (bench == null || bench.spy() == null) return s;
        Bars spyBars = bench.spy();
        int last = spyBars.lastAtOrBefore(asOf);
        if (last < 1) return s;
        int first = Math.max(0, last - WINDOW + 1), n = last - first + 1;
        s.day = spyBars.day[last];
        s.days = Arrays.copyOfRange(spyBars.day, first, last + 1);
        s.spy = Arrays.copyOfRange(spyBars.close, first, last + 1);
        // Each member's closes on the theme's calendar (NaN where it has no bar that day: no carrying forward).
        List<String> syms = new ArrayList<>();
        List<double[]> closes = new ArrayList<>();
        for (Member m : members) {
            Bars b = bars.get(m.symbol());
            if (b == null || b.size == 0) continue;
            Quant.Metrics qm = Quant.of(b, spyBars, bench.qqq(), bench.iwm(), asOf, m.marketCap());
            int lag = qm.day == Integer.MIN_VALUE ? Integer.MAX_VALUE : s.days.length - 1 - indexOf(s.days, qm.day);
            if (qm.day == Integer.MIN_VALUE || indexOf(s.days, qm.day) < 0 || lag > STALE_DAYS) continue;
            s.metrics.put(m.symbol(), qm);
            double[] c = new double[n];
            for (int i = 0; i < n; i++) { int j = b.indexOn(s.days[i]); c[i] = j >= 0 ? b.close[j] : Double.NaN; }
            syms.add(m.symbol()); closes.add(c);
        }
        s.fresh = syms.size();
        if (s.fresh == 0) return s;
        // Liquidity weights: sqrt of the 20-day average dollar volume, capped at 25% (a thin member counts little, a giant not all).
        double[] w = new double[syms.size()];
        for (int k = 0; k < w.length; k++) {
            double dv = s.metrics.get(syms.get(k)).avgDollar20;
            w[k] = Bars.good(dv) && dv > 0 ? Math.sqrt(dv) : 0;
        }
        w = capped(w, CAP);
        for (int k = 0; k < w.length; k++) s.weights.put(syms.get(k), w[k]);
        // Daily returns, chained into two indices from 100. A day no member traded keeps the index flat and is still a day.
        s.ew = new double[n]; s.lw = new double[n];
        s.ew[0] = 100; s.lw[0] = 100;
        for (int i = 1; i < n; i++) {
            double sum = 0, wsum = 0, wret = 0; int cnt = 0;
            for (int k = 0; k < closes.size(); k++) {
                double a = closes.get(k)[i - 1], b = closes.get(k)[i];
                if (!Bars.good(a) || !Bars.good(b) || a <= 0) continue;
                double r = b / a - 1;
                sum += r; cnt++;
                if (w[k] > 0) { wret += w[k] * r; wsum += w[k]; }
            }
            s.ew[i] = s.ew[i - 1] * (1 + (cnt > 0 ? sum / cnt : 0));
            s.lw[i] = s.lw[i - 1] * (1 + (wsum > 0 ? wret / wsum : 0));
        }
        int t = n - 1;
        s.ewRet1 = Quant.ret(s.ew, t, 1); s.ewRet5 = Quant.ret(s.ew, t, 5); s.ewRet20 = Quant.ret(s.ew, t, 20); s.ewRet60 = Quant.ret(s.ew, t, 60);
        s.lwRet5 = Quant.ret(s.lw, t, 5); s.lwRet20 = Quant.ret(s.lw, t, 20);
        s.exSpy1 = Quant.excess(s.ew, s.spy, t, 1); s.exSpy5 = Quant.excess(s.ew, s.spy, t, 5); s.exSpy20 = Quant.excess(s.ew, s.spy, t, 20);
        s.exSpy60 = Quant.excess(s.ew, s.spy, t, 60); s.exSpy120 = Quant.excess(s.ew, s.spy, t, 120);
        double rsNow = Quant.ratio(s.ew, s.spy, t), rs5 = Quant.ratio(s.ew, s.spy, t - 5), rs10 = Quant.ratio(s.ew, s.spy, t - 10);
        if (Bars.good(rsNow) && Bars.good(rs10)) s.rsChange10 = rsNow / rs10 - 1;
        if (Bars.good(rsNow) && Bars.good(rs5) && Bars.good(rs10)) s.rsAccel = (rsNow / rs5 - 1) - (rs5 / rs10 - 1);
        // Breadth and dollar volume over the fresh members.
        List<Double> r5 = new ArrayList<>(), r20 = new ArrayList<>(), ex5 = new ArrayList<>(), ex20 = new ArrayList<>(), relVols = new ArrayList<>(), gaps = new ArrayList<>();
        int up = 0, out5 = 0, out20 = 0, highs = 0, above = 0, loud = 0, breakouts = 0, withRet = 0, with5 = 0, with20 = 0, with50 = 0, withVol = 0;
        double dollar = 0, dollarAvg = 0;
        for (String sym : syms) {
            Quant.Metrics m = s.metrics.get(sym);
            if (Bars.good(m.ret(1))) { withRet++; if (m.ret(1) > 0) up++; }
            if (Bars.good(m.exSpy5)) { with5++; if (m.exSpy5 > 0) out5++; ex5.add(m.exSpy5); }
            if (Bars.good(m.exSpy20)) { with20++; if (m.exSpy20 > 0) out20++; ex20.add(m.exSpy20); }
            if (Bars.good(m.ret(5))) r5.add(m.ret(5));
            if (Bars.good(m.ret(20))) r20.add(m.ret(20));
            if (m.newHigh60 || m.newHigh252) highs++;
            if (Bars.good(m.sma50)) { with50++; if (m.close > m.sma50) above++; }
            if (Bars.good(m.relVolume)) { withVol++; relVols.add(m.relVolume); if (m.relVolume >= 1.5) loud++; }
            if (Bars.good(m.sma20) && m.sma20 > 0) gaps.add(m.close / m.sma20 - 1);
            if (recentBreakout(bars.get(sym), bench, asOf)) breakouts++;
            if (Bars.good(m.dollarVolume) && Bars.good(m.avgDollar20)) { dollar += m.dollarVolume; dollarAvg += m.avgDollar20; }
        }
        s.breadthUp1 = share(up, withRet); s.breadthOut5 = share(out5, with5); s.breadthOut20 = share(out20, with20);
        s.breadthOut20Avg = out20Avg(closes, s.spy, t);
        s.breadthNewHigh = share(highs, syms.size()); s.breadthAbove50 = share(above, with50); s.breadthLoud = share(loud, withVol);
        s.breakoutShare = share(breakouts, syms.size());
        s.medianRet5 = median(r5); s.medianRet20 = median(r20); s.medianEx5 = median(ex5); s.medianEx20 = median(ex20);
        s.medianRelVol = median(relVols); s.medianSma20Gap = median(gaps);
        if (dollarAvg > 0) { s.dollarToday = dollar; s.dollarRatio = dollar / dollarAvg; }
        s.dollarZ = themeDollarZ(syms, bars, s.days, 60);
        // Who carries the theme: each member's share of the positive 5-day moves.
        double positive = 0, top = 0;
        for (String sym : syms) {
            double r = s.metrics.get(sym).ret(5);
            if (Bars.good(r) && r > 0) { positive += r; if (r > top) { top = r; s.topContributor = sym; } }
        }
        if (positive > 0) s.topShare = top / positive;
        s.singleStock = syms.size() >= 3 && Bars.good(s.topShare) && s.topShare >= 0.6 && Bars.good(s.breadthOut5) && s.breadthOut5 < 0.4;
        // Followers moving with the leader: the share of the other members beating SPY by 2% or more over 5 days.
        int followers = 0, others = 0;
        for (String sym : syms) {
            if (sym.equals(s.topContributor)) continue;
            double e = s.metrics.get(sym).exSpy5;
            if (!Bars.good(e)) continue;
            others++;
            if (e > 0.02) followers++;
        }
        s.coMove = share(followers, others);
        for (Member m : members) {
            Quant.Metrics qm = s.metrics.get(m.symbol());
            if (qm != null && Bars.good(m.marketCap()) && m.marketCap() >= 10e9 && Bars.good(qm.exSpy20) && qm.exSpy20 > 0) s.largeCapJoins = true;
        }
        return s;
    }

    /**
     * The share of members ahead of SPY over 20 days on each of the last 20 days, averaged (the days with a member to count). The
     * live run passed today's share alone as this average; the backtest kept its own.
     */
    static double out20Avg(List<double[]> closes, double[] spy, int t) {
        double sum = 0; int days = 0;
        for (int i = Math.max(20, t - 19); i <= t; i++) {
            if (!(spy[i - 20] > 0) || !Bars.good(spy[i])) continue;
            double sr = spy[i] / spy[i - 20] - 1;
            int ahead = 0, with = 0;
            for (double[] c : closes) {
                if (!Bars.good(c[i]) || !Bars.good(c[i - 20]) || c[i - 20] <= 0) continue;
                with++;
                if (c[i] / c[i - 20] - 1 - sr > 0) ahead++;
            }
            if (with > 0) { sum += (double) ahead / with; days++; }
        }
        return days >= 10 ? sum / days : Double.NaN;
    }
    /** A breakout on any of the last five bars (a theme that broke out on Monday still counts on Friday). */
    static boolean recentBreakout(Bars b, Bench bench, int asOf) {
        if (b == null) return false;
        int t = b.lastAtOrBefore(asOf);
        for (int k = 0; k < 5 && t - k >= 0; k++) if (Quant.breakoutAt(b, t - k)) return true;
        return false;
    }

    /** The theme's summed dollar volume today as a z-score of its log over the n days before. */
    static double themeDollarZ(List<String> syms, Map<String, Bars> bars, int[] days, int n) {
        int t = days.length - 1;
        if (t < 20) return Double.NaN;
        int from = Math.max(0, t - n);
        double[] logs = new double[t - from];
        for (int i = from; i < t; i++) logs[i - from] = Math.log(Math.max(1, dollarOn(syms, bars, days[i])));
        double mean = Arrays.stream(logs).average().orElse(Double.NaN), sd = Quant.sd(logs, mean);
        if (!(sd > 1e-9)) return Double.NaN;
        return (Math.log(Math.max(1, dollarOn(syms, bars, days[t]))) - mean) / sd;
    }
    static double dollarOn(List<String> syms, Map<String, Bars> bars, int day) {
        double sum = 0;
        for (String sym : syms) {
            Bars b = bars.get(sym);
            int j = b == null ? -1 : b.indexOn(day);
            if (j >= 0) sum += b.close[j] * b.volume[j];
        }
        return sum;
    }

    /** Weights normalized to 1 with none above the cap (what a capped member gives up goes to the others, pro rata). */
    static double[] capped(double[] raw, double cap) {
        double[] w = raw.clone();
        double total = Arrays.stream(w).sum();
        if (total <= 0) { Arrays.fill(w, w.length == 0 ? 0 : 1.0 / w.length); return w; }
        for (int i = 0; i < w.length; i++) w[i] /= total;
        if (cap * w.length < 1) return w;
        for (int round = 0; round < w.length; round++) {
            double excess = 0, free = 0;
            for (double x : w) { if (x > cap) excess += x - cap; else free += x; }
            if (excess < 1e-12) break;
            for (int i = 0; i < w.length; i++) w[i] = w[i] > cap ? cap : w[i] + (free > 0 ? excess * w[i] / free : 0);
        }
        return w;
    }
    static int indexOf(int[] days, int d) {
        int i = Arrays.binarySearch(days, d);
        return i >= 0 ? i : -1;
    }
    static double share(int part, int whole) { return whole > 0 ? (double) part / whole : Double.NaN; }
    public static double median(List<Double> xs) {
        if (xs.isEmpty()) return Double.NaN;
        double[] a = xs.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        int m = a.length / 2;
        return a.length % 2 == 1 ? a[m] : (a[m - 1] + a[m]) / 2;
    }

    /** Small JSON builder without checked exceptions, for the radar's own objects. */
    static final class Jsonish {
        static JSONObject obj(Object... kv) {
            JSONObject o = new JSONObject();
            for (int i = 0; i < kv.length; i += 2) Bars.put(o, (String) kv[i], kv[i + 1]);
            return o;
        }
    }
}
