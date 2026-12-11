package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * One security's daily bars, oldest first, keyed by the trading day (epoch day of the US Eastern date). Missing values stay
 * missing: a bar that is not there is not filled, and a price that a source did not give is NaN, never a guess (Meta Radar).
 * Where the bars came from travels with them (source, when collected, delayed or not), so every number shown can say it.
 * Plain Java (tools/MetaRadarRegression).
 */
public final class Bars {
    public record Bar(int day, double open, double high, double low, double close, long volume) {}

    public final String symbol;
    public final int[] day;
    public final double[] open, high, low, close;
    public final long[] volume;
    public final int size;
    /** Where these bars came from ("nasdaq", "yahoo"), when they were collected (ms), and whether the source is delayed. */
    public final String source;
    public final long collectedAt;
    public final boolean delayed;

    private Bars(String symbol, List<Bar> sorted, String source, long collectedAt, boolean delayed) {
        this.symbol = symbol; this.source = source == null ? "" : source; this.collectedAt = collectedAt; this.delayed = delayed;
        size = sorted.size();
        day = new int[size]; open = new double[size]; high = new double[size]; low = new double[size]; close = new double[size]; volume = new long[size];
        for (int i = 0; i < size; i++) {
            Bar b = sorted.get(i);
            day[i] = b.day(); open[i] = b.open(); high[i] = b.high(); low[i] = b.low(); close[i] = b.close(); volume[i] = b.volume();
        }
    }

    /** Bars from any order; a day given twice keeps the later one (a fresher read of the same day). Bars without a close are dropped. */
    public static Bars of(String symbol, Collection<Bar> bars, String source, long collectedAt, boolean delayed) {
        TreeMap<Integer, Bar> byDay = new TreeMap<>();
        for (Bar b : bars) if (b != null && good(b.close())) byDay.put(b.day(), b);
        return new Bars(symbol, new ArrayList<>(byDay.values()), source, collectedAt, delayed);
    }
    public static Bars empty(String symbol) { return new Bars(symbol, List.of(), "", 0, false); }

    public Bar bar(int i) { return new Bar(day[i], open[i], high[i], low[i], close[i], volume[i]); }
    public List<Bar> list() { List<Bar> out = new ArrayList<>(size); for (int i = 0; i < size; i++) out.add(bar(i)); return out; }
    public int lastDay() { return size == 0 ? Integer.MIN_VALUE : day[size - 1]; }

    /** The index of the bar on that day, -1 if none. */
    public int indexOn(int d) {
        int i = lastAtOrBefore(d);
        return i >= 0 && day[i] == d ? i : -1;
    }
    /** The index of the last bar on or before that day, -1 if none: what was known as of that day. */
    public int lastAtOrBefore(int d) {
        int lo = 0, hi = size - 1, found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (day[mid] <= d) { found = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return found;
    }
    /** These bars as they stood as of a day: nothing after it (backtests read only this, never the later bars). */
    public Bars asOf(int d) {
        int last = lastAtOrBefore(d);
        if (last == size - 1) return this;
        List<Bar> kept = new ArrayList<>();
        for (int i = 0; i <= last; i++) kept.add(bar(i));
        return new Bars(symbol, kept, source, collectedAt, delayed);
    }
    /** Older bars joined with newer ones: a day both have takes the newer read. */
    public Bars merge(Bars newer) {
        if (newer == null || newer.size == 0) return this;
        List<Bar> all = new ArrayList<>(list());
        all.addAll(newer.list());
        return of(symbol, all, newer.source, newer.collectedAt, newer.delayed);
    }
    /** Only the last n bars (storage keeps a bounded window per security; the history file keeps what is older). */
    public Bars last(int n) {
        if (size <= n) return this;
        List<Bar> kept = new ArrayList<>();
        for (int i = size - n; i < size; i++) kept.add(bar(i));
        return new Bars(symbol, kept, source, collectedAt, delayed);
    }

    public JSONObject toJson() {
        JSONArray d = new JSONArray(), o = new JSONArray(), h = new JSONArray(), l = new JSONArray(), c = new JSONArray(), v = new JSONArray();
        for (int i = 0; i < size; i++) {
            d.put(day[i]); o.put(num(open[i])); h.put(num(high[i])); l.put(num(low[i])); c.put(num(close[i])); v.put(volume[i]);
        }
        JSONObject out = new JSONObject();
        put(out, "symbol", symbol); put(out, "source", source); put(out, "collected_at", collectedAt); put(out, "is_delayed", delayed);
        put(out, "d", d); put(out, "o", o); put(out, "h", h); put(out, "l", l); put(out, "c", c); put(out, "v", v);
        return out;
    }
    public static Bars fromJson(JSONObject json) {
        if (json == null) return null;
        JSONArray d = json.optJSONArray("d"), o = json.optJSONArray("o"), h = json.optJSONArray("h"), l = json.optJSONArray("l"),
                c = json.optJSONArray("c"), v = json.optJSONArray("v");
        List<Bar> bars = new ArrayList<>();
        if (d != null && c != null) for (int i = 0; i < d.length(); i++)
            bars.add(new Bar(d.optInt(i), at(o, i), at(h, i), at(l, i), at(c, i), v == null ? 0 : v.optLong(i)));
        return of(json.optString("symbol"), bars, json.optString("source"), json.optLong("collected_at"), json.optBoolean("is_delayed"));
    }

    static boolean good(double x) { return !Double.isNaN(x) && !Double.isInfinite(x); }
    static Object num(double x) { return good(x) ? (Object) x : JSONObject.NULL; }
    private static double at(JSONArray a, int i) {
        if (a == null || i >= a.length() || a.isNull(i)) return Double.NaN;
        return a.optDouble(i, Double.NaN);
    }
    /**
     * Puts a value, a collection as a JSON array and a map as a JSON object: Android's org.json keeps a raw List as it is and
     * writes it out as one string ("[a, b]"), the desktop one converts it; both write it as an array this way.
     */
    static void put(JSONObject o, String k, Object v) {
        Object x = v instanceof java.util.Collection<?> c ? new JSONArray(c) : v instanceof java.util.Map<?, ?> m ? new JSONObject(m) : v;
        try { o.put(k, x == null ? JSONObject.NULL : x); } catch (org.json.JSONException e) { throw new IllegalArgumentException(e); }
    }
    /** A JSON object's names (Android's org.json has no keySet()). */
    static java.util.List<String> keys(JSONObject o) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (o == null) return out;
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) out.add(it.next());
        return out;
    }
}
