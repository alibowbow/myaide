package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Where a theme stands against SPY on two axes, inspired by Relative Rotation Graphs but not the JdK RS-Ratio formula
 * (which is not public): x = how far the theme's relative strength line sits above its own average (z-scored), y = how
 * fast that is changing (z-scored). Four quadrants: Leading (x>100, y>100), Weakening (x>100, y<100), Lagging, Improving.
 * Each period has its own lookback and step, and a trail of the last points shows the path. Screens label it
 * "RRG에서 착안한 지표". Plain Java (tools/MetaRadarRegression).
 */
public final class Rotation {
    private Rotation() {}

    public static final String NOTE = "RRG에서 착안한 지표 · 표준 JdK RRG 공식 아님";

    /** A period: its name, the lookback the RS line is compared over, and the step between trail points (trading days). */
    public record Period(String id, String label, int lookback, int step) {}
    // One daily period: '장중' was the same lookback and step as '1일' (the provisional run's today is already in the daily bars).
    public static final List<Period> PERIODS = List.of(
            new Period("1d", "1일", 10, 1),
            new Period("5d", "5일", 20, 5),
            new Period("20d", "20일", 50, 10),
            new Period("60d", "60일", 100, 20));
    public static Period period(String id) {
        String want = "intraday".equals(id) ? "1d" : id;
        for (Period p : PERIODS) if (p.id().equals(want)) return p;
        for (Period p : PERIODS) if (p.id().equals("20d")) return p;
        return PERIODS.get(0);
    }

    public record Point(int day, double ratio, double momentum) {
        public String quadrant() {
            if (!Bars.good(ratio) || !Bars.good(momentum)) return "";
            if (ratio >= 100) return momentum >= 100 ? "Leading" : "Weakening";
            return momentum >= 100 ? "Improving" : "Lagging";
        }
    }

    /** The trail (oldest first, up to `points`) of a series against its benchmark on the same days; empty when too short. */
    public static List<Point> trail(int[] days, double[] series, double[] bench, Period p, int points) {
        List<Point> out = new ArrayList<>();
        if (days == null || series == null || bench == null) return out;
        int n = Math.min(days.length, Math.min(series.length, bench.length));
        int need = p.lookback() * 2 + p.step();
        if (n < need) return out;
        double[] rs = new double[n];
        for (int i = 0; i < n; i++) rs[i] = Bars.good(series[i]) && Bars.good(bench[i]) && bench[i] > 0 ? series[i] / bench[i] : Double.NaN;
        // RS normalized to its moving average, then z-scored over the lookback: the ratio axis.
        double[] norm = new double[n], ratio = new double[n], mom = new double[n];
        java.util.Arrays.fill(norm, Double.NaN); java.util.Arrays.fill(ratio, Double.NaN); java.util.Arrays.fill(mom, Double.NaN);
        for (int i = p.lookback() - 1; i < n; i++) {
            double avg = Quant.sma(rs, i, p.lookback());
            if (Bars.good(avg) && avg > 0 && Bars.good(rs[i])) norm[i] = 100 * rs[i] / avg;
        }
        for (int i = 0; i < n; i++) ratio[i] = 100 + z(norm, i, p.lookback());
        // The ratio's change over a step, once (it was rebuilt as a whole array for every day), then z-scored over the lookback.
        double[] roc = new double[n];
        java.util.Arrays.fill(roc, Double.NaN);
        for (int k = p.step(); k < n; k++) if (Bars.good(ratio[k]) && Bars.good(ratio[k - p.step()])) roc[k] = ratio[k] - ratio[k - p.step()];
        for (int i = p.step(); i < n; i++) mom[i] = 100 + z(roc, i, p.lookback());
        for (int k = points - 1; k >= 0; k--) {
            int i = n - 1 - k * p.step();
            if (i < 0) continue;
            if (Bars.good(ratio[i]) && Bars.good(mom[i])) out.add(new Point(days[i], ratio[i], mom[i]));
        }
        return out;
    }

    /** Today's value as a z-score against the window ending today (0 when the window is flat or too thin). */
    static double z(double[] xs, int i, int window) {
        if (i - window + 1 < 0 || !Bars.good(xs[i])) return Double.NaN;
        double sum = 0; int cnt = 0;
        for (int k = i - window + 1; k <= i; k++) if (Bars.good(xs[k])) { sum += xs[k]; cnt++; }
        if (cnt < Math.max(3, window / 2)) return Double.NaN;
        double mean = sum / cnt, var = 0;
        for (int k = i - window + 1; k <= i; k++) if (Bars.good(xs[k])) var += (xs[k] - mean) * (xs[k] - mean);
        double sd = Math.sqrt(var / Math.max(1, cnt - 1));
        return sd > 1e-9 ? (xs[i] - mean) / sd : 0;
    }

    public static JSONArray json(List<Point> trail) {
        JSONArray a = new JSONArray();
        for (Point p : trail) {
            JSONObject o = new JSONObject();
            Bars.put(o, "day", p.day()); Bars.put(o, "x", Math.round(p.ratio() * 100) / 100.0); Bars.put(o, "y", Math.round(p.momentum() * 100) / 100.0);
            Bars.put(o, "q", p.quadrant());
            a.put(o);
        }
        return a;
    }
}
