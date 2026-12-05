package dev.jun.gyeot.core.radar;

import java.util.Arrays;
import org.json.JSONObject;

/**
 * The deterministic numbers for one security as of one day: returns, excess over SPY/QQQ/IWM, beta-removed residual,
 * relative strength and its acceleration, dollar volume and its anomalies, OBV, VWAP, moving averages, breakouts and risk
 * flags. No model reads or writes these: they are computed from the bars only, and a number that needs more history than
 * there is stays NaN (shown as "—", never filled). Only bars on or before the day are read, so a backtest that asks
 * "as of" a past day cannot see the future. Plain Java (tools/MetaRadarRegression).
 */
public final class Quant {
    private Quant() {}

    public static final int[] HORIZONS = {1, 3, 5, 10, 20, 60, 120, 252};
    /** Below this average daily dollar volume a stock is "thin": its moves say little about a theme. */
    public static final double THIN_DOLLARS = 1_000_000;

    /** One security's metrics on one day. NaN: not enough data. */
    public static final class Metrics {
        public String symbol = "";
        public int day = Integer.MIN_VALUE, bars;
        public double close = Double.NaN;
        public final double[] ret = new double[HORIZONS.length];
        public double exSpy1 = Double.NaN, exSpy5 = Double.NaN, exSpy20 = Double.NaN, exSpy60 = Double.NaN, exQqq20 = Double.NaN, exIwm20 = Double.NaN;
        public double beta60 = Double.NaN, resid20 = Double.NaN;
        public double rsChange10 = Double.NaN, rsAccel = Double.NaN;
        public double dollarVolume = Double.NaN, avgDollar20 = Double.NaN, relVolume = Double.NaN, dollarZ = Double.NaN, dollarChange = Double.NaN;
        public double turnoverOfCap = Double.NaN, obvSlope20 = Double.NaN, vwap20Gap = Double.NaN;
        public double sma20 = Double.NaN, sma50 = Double.NaN, sma200 = Double.NaN, atr14Pct = Double.NaN, high252 = Double.NaN;
        public boolean aligned, newHigh252, newHigh60, boxBreakout, squeeze, downtrendBreak, gapHeld, volumeTurn;
        public boolean overextended, thin, penny;
        { Arrays.fill(ret, Double.NaN); }

        public double ret(int horizon) {
            for (int i = 0; i < HORIZONS.length; i++) if (HORIZONS[i] == horizon) return ret[i];
            return Double.NaN;
        }
        /** Any breakout of the day: a 60-day box or high, a new 52-week high, a downtrend line, or a held gap. */
        public boolean breakout() { return boxBreakout || newHigh60 || newHigh252 || downtrendBreak || gapHeld; }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "symbol", symbol); Bars.put(o, "day", day); Bars.put(o, "bars", bars); Bars.put(o, "close", Bars.num(close));
            for (int i = 0; i < HORIZONS.length; i++) Bars.put(o, "r" + HORIZONS[i], Bars.num(ret[i]));
            Bars.put(o, "ex_spy1", Bars.num(exSpy1)); Bars.put(o, "ex_spy5", Bars.num(exSpy5)); Bars.put(o, "ex_spy20", Bars.num(exSpy20));
            Bars.put(o, "ex_spy60", Bars.num(exSpy60)); Bars.put(o, "ex_qqq20", Bars.num(exQqq20)); Bars.put(o, "ex_iwm20", Bars.num(exIwm20));
            Bars.put(o, "beta60", Bars.num(beta60)); Bars.put(o, "resid20", Bars.num(resid20));
            Bars.put(o, "rs_chg10", Bars.num(rsChange10)); Bars.put(o, "rs_accel", Bars.num(rsAccel));
            Bars.put(o, "dollar", Bars.num(dollarVolume)); Bars.put(o, "avg_dollar20", Bars.num(avgDollar20)); Bars.put(o, "rel_vol", Bars.num(relVolume));
            Bars.put(o, "dollar_z", Bars.num(dollarZ)); Bars.put(o, "dollar_chg", Bars.num(dollarChange)); Bars.put(o, "turnover_cap", Bars.num(turnoverOfCap));
            Bars.put(o, "obv_slope20", Bars.num(obvSlope20)); Bars.put(o, "vwap20_gap", Bars.num(vwap20Gap));
            Bars.put(o, "sma20", Bars.num(sma20)); Bars.put(o, "sma50", Bars.num(sma50)); Bars.put(o, "sma200", Bars.num(sma200));
            Bars.put(o, "atr14_pct", Bars.num(atr14Pct)); Bars.put(o, "high252", Bars.num(high252));
            Bars.put(o, "aligned", aligned); Bars.put(o, "new_high252", newHigh252); Bars.put(o, "new_high60", newHigh60);
            Bars.put(o, "box_breakout", boxBreakout); Bars.put(o, "squeeze", squeeze); Bars.put(o, "downtrend_break", downtrendBreak);
            Bars.put(o, "gap_held", gapHeld); Bars.put(o, "volume_turn", volumeTurn);
            Bars.put(o, "overextended", overextended); Bars.put(o, "thin", thin); Bars.put(o, "penny", penny);
            return o;
        }
    }

    /**
     * The metrics as of a day (the security's last bar on or before it). Benchmarks may be null (their excess stays NaN).
     * marketCap: dollars, NaN when unknown.
     */
    public static Metrics of(Bars s, Bars spy, Bars qqq, Bars iwm, int asOfDay, double marketCap) {
        Metrics m = new Metrics();
        m.symbol = s.symbol;
        int t = s.lastAtOrBefore(asOfDay);
        if (t < 0) return m;
        m.day = s.day[t]; m.bars = t + 1; m.close = s.close[t];
        double[] c = s.close;
        for (int i = 0; i < HORIZONS.length; i++) m.ret[i] = ret(c, t, HORIZONS[i]);
        double[] spyC = aligned(s, spy), qqqC = aligned(s, qqq), iwmC = aligned(s, iwm);
        m.exSpy1 = excess(c, spyC, t, 1); m.exSpy5 = excess(c, spyC, t, 5); m.exSpy20 = excess(c, spyC, t, 20); m.exSpy60 = excess(c, spyC, t, 60);
        m.exQqq20 = excess(c, qqqC, t, 20); m.exIwm20 = excess(c, iwmC, t, 20);
        m.beta60 = beta(c, spyC, t, 60);
        if (Bars.good(m.beta60)) {
            double sr = ret(spyC, t, 20), r = ret(c, t, 20);
            if (Bars.good(sr) && Bars.good(r)) m.resid20 = r - m.beta60 * sr;
        }
        // Relative strength line: close / SPY close. Change over 10 days, and acceleration: the last 5 days' change less the 5 before.
        if (spyC != null) {
            double rsNow = ratio(c, spyC, t), rs5 = ratio(c, spyC, t - 5), rs10 = ratio(c, spyC, t - 10);
            if (Bars.good(rsNow) && Bars.good(rs10) && rs10 > 0) m.rsChange10 = rsNow / rs10 - 1;
            if (Bars.good(rsNow) && Bars.good(rs5) && Bars.good(rs10) && rs5 > 0 && rs10 > 0) m.rsAccel = (rsNow / rs5 - 1) - (rs5 / rs10 - 1);
        }
        // Dollar volume and its anomalies, against the 20 (and 60) days before today: today never averages itself in.
        m.dollarVolume = c[t] * s.volume[t];
        m.avgDollar20 = meanDollar(s, t - 20, t - 1);
        double avgVol20 = meanVolume(s, t - 20, t - 1);
        if (Bars.good(avgVol20) && avgVol20 > 0) m.relVolume = s.volume[t] / avgVol20;
        m.dollarZ = dollarZ(s, t, 60);
        double avg5 = meanDollar(s, t - 4, t), avgPrior20 = meanDollar(s, t - 24, t - 5);
        if (Bars.good(avg5) && Bars.good(avgPrior20) && avgPrior20 > 0) m.dollarChange = avg5 / avgPrior20 - 1;
        if (Bars.good(marketCap) && marketCap > 0 && Bars.good(m.dollarVolume)) m.turnoverOfCap = m.dollarVolume / marketCap;
        m.obvSlope20 = obvSlope(s, t, 20);
        double vwap = vwap(s, t, 20);
        if (Bars.good(vwap) && vwap > 0) m.vwap20Gap = c[t] / vwap - 1;
        m.sma20 = sma(c, t, 20); m.sma50 = sma(c, t, 50); m.sma200 = sma(c, t, 200);
        m.aligned = Bars.good(m.sma200) && c[t] > m.sma20 && m.sma20 > m.sma50 && m.sma50 > m.sma200;
        double atr14 = atr(s, t, 14), atr50 = atr(s, t, 50);
        if (Bars.good(atr14) && c[t] > 0) m.atr14Pct = atr14 / c[t];
        m.high252 = maxHigh(s, t - 252, t - 1);
        // A session still trading has no high yet (a provisional bar from a delayed quote): its last price is one it traded at.
        m.newHigh252 = t >= 252 && Bars.good(m.high252) && (Bars.good(s.high[t]) ? s.high[t] : c[t]) > m.high252;
        double high60 = maxClose(c, t - 60, t - 1);
        m.newHigh60 = t >= 60 && Bars.good(high60) && c[t] > high60;
        boolean loud = Bars.good(m.relVolume) && m.relVolume >= 1.5;
        m.boxBreakout = m.newHigh60 && loud && boxWidth(c, t - 60, t - 1) < 0.35;
        // Volatility contraction: the last 14 days' range is well under the 50-day range (a coil, before or as it breaks).
        m.squeeze = Bars.good(atr14) && Bars.good(atr50) && atr50 > 0 && atr14 / atr50 < 0.7;
        m.downtrendBreak = downtrendBreak(s, t, 120);
        m.gapHeld = t >= 1 && s.open[t] > s.high[t - 1] && c[t] > s.high[t - 1];
        m.volumeTurn = loud && t >= 20 && c[t] > m.sma20 && Bars.good(ret(c, t - 5, 15)) && ret(c, t - 5, 15) < 0;
        m.overextended = (Bars.good(m.sma20) && c[t] / m.sma20 - 1 > 0.5) || (Bars.good(m.ret[2]) && m.ret[2] > 0.6);
        m.thin = !Bars.good(m.avgDollar20) || m.avgDollar20 < THIN_DOLLARS;
        m.penny = c[t] < 1;
        return m;
    }

    /**
     * Whether bar t broke out (Metrics.breakout: a 60-day box or high, a 52-week high, a downtrend line, a held gap) from the bars
     * alone, without the rest of the metrics: ThemeMath.recentBreakout asks it for 5 days of every member, and the whole metrics
     * (benchmarks aligned, beta, OBV, VWAP, averages) five times over was most of a backtest's time. The same rules as of().
     */
    public static boolean breakoutAt(Bars s, int t) {
        if (t < 1 || t >= s.size) return false;
        double[] c = s.close;
        double high252 = maxHigh(s, t - 252, t - 1);
        if (t >= 252 && Bars.good(high252) && (Bars.good(s.high[t]) ? s.high[t] : c[t]) > high252) return true;
        double high60 = maxClose(c, t - 60, t - 1);
        boolean newHigh60 = t >= 60 && Bars.good(high60) && c[t] > high60;
        if (newHigh60) return true;
        if (downtrendBreak(s, t, 120)) return true;
        return s.open[t] > s.high[t - 1] && c[t] > s.high[t - 1];
    }

    // ---- series helpers (index t is "today"; nothing after t is read) ----

    public static double ret(double[] c, int t, int n) {
        if (c == null || t - n < 0 || t >= c.length) return Double.NaN;
        double a = c[t - n], b = c[t];
        return Bars.good(a) && Bars.good(b) && a > 0 ? b / a - 1 : Double.NaN;
    }
    static double excess(double[] c, double[] bench, int t, int n) {
        if (bench == null) return Double.NaN;
        double r = ret(c, t, n), b = ret(bench, t, n);
        return Bars.good(r) && Bars.good(b) ? r - b : Double.NaN;
    }
    static double ratio(double[] c, double[] bench, int t) {
        if (bench == null || t < 0 || t >= c.length) return Double.NaN;
        double a = c[t], b = bench[t];
        return Bars.good(a) && Bars.good(b) && b > 0 ? a / b : Double.NaN;
    }
    /** The benchmark's close on each of the security's days, NaN where the benchmark has no bar that day (no carrying forward). */
    public static double[] aligned(Bars s, Bars bench) {
        if (bench == null || bench.size == 0) return null;
        double[] out = new double[s.size];
        for (int i = 0; i < s.size; i++) {
            int j = bench.indexOn(s.day[i]);
            out[i] = j >= 0 ? bench.close[j] : Double.NaN;
        }
        return out;
    }
    public static double sma(double[] c, int t, int n) {
        if (t - n + 1 < 0) return Double.NaN;
        double sum = 0;
        for (int i = t - n + 1; i <= t; i++) { if (!Bars.good(c[i])) return Double.NaN; sum += c[i]; }
        return sum / n;
    }
    static double meanDollar(Bars s, int from, int to) {
        if (from < 0 || to < from) return Double.NaN;
        double sum = 0;
        for (int i = from; i <= to; i++) sum += s.close[i] * s.volume[i];
        return sum / (to - from + 1);
    }
    static double meanVolume(Bars s, int from, int to) {
        if (from < 0 || to < from) return Double.NaN;
        double sum = 0;
        for (int i = from; i <= to; i++) sum += s.volume[i];
        return sum / (to - from + 1);
    }
    /** Today's dollar volume as a z-score of log dollar volume over the n days before. */
    static double dollarZ(Bars s, int t, int n) {
        if (t - n < 0) n = t;
        if (n < 20) return Double.NaN;
        double[] logs = new double[n];
        for (int i = 0; i < n; i++) logs[i] = Math.log(Math.max(1, s.close[t - n + i] * s.volume[t - n + i]));
        double mean = Arrays.stream(logs).average().orElse(Double.NaN), sd = sd(logs, mean);
        if (!(sd > 1e-9)) return Double.NaN;
        return (Math.log(Math.max(1, s.close[t] * s.volume[t])) - mean) / sd;
    }
    static double sd(double[] xs, double mean) {
        double sum = 0;
        for (double x : xs) sum += (x - mean) * (x - mean);
        return xs.length < 2 ? Double.NaN : Math.sqrt(sum / (xs.length - 1));
    }
    static double beta(double[] c, double[] bench, int t, int n) {
        if (bench == null || t - n < 0) return Double.NaN;
        double[] x = new double[n], y = new double[n];
        for (int i = 0; i < n; i++) {
            int k = t - n + 1 + i;
            x[i] = ret(bench, k, 1); y[i] = ret(c, k, 1);
            if (!Bars.good(x[i]) || !Bars.good(y[i])) return Double.NaN;
        }
        double mx = Arrays.stream(x).average().orElse(0), my = Arrays.stream(y).average().orElse(0), cov = 0, var = 0;
        for (int i = 0; i < n; i++) { cov += (x[i] - mx) * (y[i] - my); var += (x[i] - mx) * (x[i] - mx); }
        return var > 1e-12 ? cov / var : Double.NaN;
    }
    /** On-balance volume's 20-day slope, as a share of the average daily volume (positive: volume is on up days). */
    static double obvSlope(Bars s, int t, int n) {
        if (t - n < 0) return Double.NaN;
        double obv = 0, avg = meanVolume(s, t - n + 1, t);
        for (int i = t - n + 1; i <= t; i++) {
            if (s.close[i] > s.close[i - 1]) obv += s.volume[i];
            else if (s.close[i] < s.close[i - 1]) obv -= s.volume[i];
        }
        return avg > 0 ? obv / (avg * n) : Double.NaN;
    }
    static double vwap(Bars s, int t, int n) {
        if (t - n + 1 < 0) return Double.NaN;
        double pv = 0, v = 0;
        for (int i = t - n + 1; i <= t; i++) {
            double typical = (s.high[i] + s.low[i] + s.close[i]) / 3;
            if (!Bars.good(typical)) typical = s.close[i];
            pv += typical * s.volume[i]; v += s.volume[i];
        }
        return v > 0 ? pv / v : Double.NaN;
    }
    static double atr(Bars s, int t, int n) {
        if (t - n < 0) return Double.NaN;
        double sum = 0;
        for (int i = t - n + 1; i <= t; i++) {
            double h = Bars.good(s.high[i]) ? s.high[i] : s.close[i], l = Bars.good(s.low[i]) ? s.low[i] : s.close[i], pc = s.close[i - 1];
            sum += Math.max(h - l, Math.max(Math.abs(h - pc), Math.abs(l - pc)));
        }
        return sum / n;
    }
    static double maxHigh(Bars s, int from, int to) {
        if (from < 0 || to < from) return Double.NaN;
        double max = Double.NaN;
        for (int i = from; i <= to; i++) {
            double h = Bars.good(s.high[i]) ? s.high[i] : s.close[i];
            if (!Bars.good(max) || h > max) max = h;
        }
        return max;
    }
    static double maxClose(double[] c, int from, int to) {
        if (from < 0 || to < from) return Double.NaN;
        double max = Double.NaN;
        for (int i = from; i <= to; i++) if (!Bars.good(max) || c[i] > max) max = c[i];
        return max;
    }
    /** How wide the closes ranged over the window, as (max-min)/min: a tight box breaks out cleaner than a wide one. */
    static double boxWidth(double[] c, int from, int to) {
        if (from < 0) return Double.NaN;
        double max = -Double.MAX_VALUE, min = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) { max = Math.max(max, c[i]); min = Math.min(min, c[i]); }
        return min > 0 ? (max - min) / min : Double.NaN;
    }
    /**
     * A long downtrend line broken: over the window before today, the line fitted (least squares) through the highs slopes down,
     * and today's close is above where that line stands today. An approximation of a hand-drawn trendline; the screen says so.
     */
    static boolean downtrendBreak(Bars s, int t, int n) {
        if (t - n < 0) return false;
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (int i = 0; i < n; i++) {
            int k = t - n + i;
            double y = Bars.good(s.high[k]) ? s.high[k] : s.close[k];
            sx += i; sy += y; sxx += (double) i * i; sxy += i * y;
        }
        double slope = (n * sxy - sx * sy) / (n * sxx - sx * sx), intercept = (sy - slope * sx) / n;
        if (!(slope < 0)) return false;
        double lineToday = intercept + slope * n;
        return s.close[t] > lineToday && s.close[t - 1] <= intercept + slope * (n - 1);
    }
}
