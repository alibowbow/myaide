package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Today in a session, kept apart from what is known (지시서 §5). The screener gives the shares traded so far (actual); the
 * radar's scores want a whole day's (projected = actual ÷ the share of a day that has usually traded by now). That share was
 * one fixed U-shaped guess; now the app measures its own from its session reads and the closed bars that come later (Profile,
 * from MIN_DAYS sessions on, said which), and for each stock what it had traded by the same point of the last sessions
 * (SameTime). Whether a read is fresh: the benchmarks' and the stocks' trade times, quotes that have not changed for SAME_MS
 * of a session, or trades older than the last fresh read's (an old cached answer). A stale read makes no provisional run.
 * Nothing here is real time: Nasdaq's quotes can be minutes late and the app has no real-time provider, so no 1–5 minute
 * mode. The screener is the last finished session all day (never a session read; screenDay says which session it is). Plain Java.
 */
public final class Intraday {
    private Intraday() {}

    /** Sessions measured before the app's own profile replaces the typical one; a stock's same-time volume needs SAME_DAYS. */
    public static final int MIN_DAYS = 5, SAME_DAYS = 3;
    /** Session reads kept per day file, and how many day files (trading days) are kept. */
    public static final int KEEP_DAYS = 21;
    /** Two samples further apart than this (of a session) do not interpolate a point between them (about 78 minutes). */
    static final double GAP = 0.2;
    /** A day is measured from at least this many stocks with both a session read and the day's bar. */
    static final int MIN_SYMBOLS = 5;
    /** A screener unchanged this long in a session, or a benchmark trade this old, is stale. */
    public static final long SAME_MS = 10 * 60_000L, STALE_MS = 30 * 60_000L;

    // ---- one day's session reads ----

    /** One day's reads: at which fraction of the session each was, and each stock's shares traded so far then (-1: none). */
    public static final class Day {
        public final int day;
        public final List<Double> x = new ArrayList<>();
        public final List<Long> at = new ArrayList<>();
        public final Map<String, List<Long>> v = new LinkedHashMap<>();
        public Day(int day) { this.day = day; }

        public void add(double fraction, long when, Map<String, Long> volumes) {
            int n = x.size();
            x.add(fraction); at.add(when);
            for (Map.Entry<String, Long> e : volumes.entrySet()) {
                List<Long> l = v.computeIfAbsent(e.getKey(), k -> new ArrayList<>());
                while (l.size() < n) l.add(-1L);
                l.add(e.getValue() == null || e.getValue() < 0 ? -1L : e.getValue());
            }
            for (List<Long> l : v.values()) while (l.size() < n + 1) l.add(-1L);
        }
        public JSONObject toJson() {
            JSONObject vols = new JSONObject();
            for (Map.Entry<String, List<Long>> e : v.entrySet()) Bars.put(vols, e.getKey(), new JSONArray(e.getValue()));
            List<Double> rounded = new ArrayList<>();
            for (double d : x) rounded.add(Math.round(d * 10000) / 10000.0);
            JSONArray xs = new JSONArray(rounded);
            return ThemeMath.Jsonish.obj("day", day, "x", xs, "at", new JSONArray(at), "v", vols);
        }
        public static Day fromJson(JSONObject o) {
            Day d = new Day(o.optInt("day"));
            JSONArray xs = o.optJSONArray("x"), ats = o.optJSONArray("at");
            if (xs == null) return d;
            for (int i = 0; i < xs.length(); i++) { d.x.add(xs.optDouble(i)); d.at.add(ats == null ? 0 : ats.optLong(i)); }
            JSONObject vols = o.optJSONObject("v");
            if (vols != null) for (String k : Bars.keys(vols)) {
                JSONArray a = vols.optJSONArray(k);
                if (a == null) continue;
                List<Long> l = new ArrayList<>();
                for (int i = 0; i < xs.length(); i++) l.add(i < a.length() ? a.optLong(i, -1) : -1L);
                d.v.put(k, l);
            }
            return d;
        }
    }

    /**
     * A stock's shares traded by fraction x of that day: between the day's reads, with 0 at the open and the day's volume at
     * the close (when its bar is in, daily > 0). NaN when the reads around x are more than GAP apart or there is nothing after x.
     */
    public static double by(Day d, String sym, double x, long daily) {
        List<Long> vols = d.v.get(sym);
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{0, 0});
        if (vols != null) for (int i = 0; i < d.x.size(); i++) if (vols.get(i) >= 0) pts.add(new double[]{d.x.get(i), vols.get(i)});
        if (daily > 0) pts.add(new double[]{1, daily});
        return interp(pts, x);
    }
    static double interp(List<double[]> pts, double x) {
        pts.sort(Comparator.comparingDouble(p -> p[0]));
        double[] a = null, b = null;
        for (double[] p : pts) {
            if (p[0] <= x) a = p;
            if (p[0] >= x && b == null) b = p;
        }
        if (a == null || b == null || b[0] - a[0] > GAP) return Double.NaN;
        if (b[0] == a[0]) return a[1];
        return a[1] + (b[1] - a[1]) * (x - a[0]) / (b[0] - a[0]);
    }

    // ---- the app's own profile ----

    /**
     * A finished day's measured share at each of its reads: the shares traded by then over the day's volume, summed over the
     * stocks that have both (at least MIN_SYMBOLS). Each point is [x, share, stocks]. Empty when the day cannot be measured.
     */
    public static List<double[]> measure(Day d, Map<String, Long> daily) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < d.x.size(); i++) {
            double part = 0, whole = 0; int n = 0;
            for (Map.Entry<String, List<Long>> e : d.v.entrySet()) {
                long v = e.getValue().get(i);
                Long all = daily.get(e.getKey());
                if (v < 0 || all == null || all <= 0) continue;
                part += v; whole += all; n++;
            }
            if (n >= MIN_SYMBOLS && whole > 0) out.add(new double[]{d.x.get(i), Math.round(part / whole * 10000) / 10000.0, n});
        }
        return out;
    }

    /** The share of a day traded by now, and where it came from: the app's own sessions (measured, with how many) or the typical. */
    public record Share(double value, boolean measured, int days) {
        public String label() {
            return measured ? "앱이 지난 " + days + "거래일에 잰 장중 비율" : "보통 장중 비율 (추정" + (days > 0 ? " · 측정 " + days + "/" + MIN_DAYS + "일" : "") + ")";
        }
        public JSONObject toJson() { return ThemeMath.Jsonish.obj("value", Math.round(value * 1000) / 1000.0, "measured", measured, "days", days, "label", label()); }
    }
    /** The share at x: the median of the measured days around x (each from its reads, with 0 at the open and 1 at the close), else the typical. */
    public static Share share(double x, List<List<double[]>> days) {
        List<Double> vals = new ArrayList<>();
        for (List<double[]> d : days) {
            List<double[]> pts = new ArrayList<>();
            pts.add(new double[]{0, 0});
            for (double[] p : d) pts.add(new double[]{p[0], p[1]});
            pts.add(new double[]{1, 1});
            double s = interp(pts, x);
            if (Bars.good(s) && s > 0) vals.add(s);
        }
        if (vals.size() >= MIN_DAYS) return new Share(Math.max(0.02, Math.min(1.5, median(vals))), true, vals.size());
        return new Share(MarketClock.typicalShare(x), false, vals.size());
    }
    static double median(List<Double> xs) {
        List<Double> s = new ArrayList<>(xs);
        Collections.sort(s);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }
    /** The measured days kept in intraday.json ("measured": day → points), newest last. */
    public static List<List<double[]>> measured(JSONObject index) {
        List<List<double[]>> out = new ArrayList<>();
        JSONObject m = index == null ? null : index.optJSONObject("measured");
        if (m == null) return out;
        List<String> keys = new ArrayList<>(Bars.keys(m));
        keys.sort(Comparator.comparingInt(Integer::parseInt));
        for (String k : keys) {
            JSONArray a = m.optJSONArray(k);
            if (a == null) continue;
            List<double[]> d = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) { JSONArray p = a.optJSONArray(i); if (p != null) d.add(new double[]{p.optDouble(0), p.optDouble(1), p.optDouble(2)}); }
            if (!d.isEmpty()) out.add(d);
        }
        return out;
    }

    // ---- a stock against its own same time ----

    /** What a stock had usually traded by this point of the last sessions, and today's shares against it. */
    public record SameTime(double usual, double ratio, int days) {}
    public static SameTime sameTime(String sym, long actual, double x, List<Day> before, Bars bars) {
        List<Double> vals = new ArrayList<>();
        for (Day d : before) {
            long daily = 0;
            if (bars != null) { int i = bars.indexOn(d.day); if (i >= 0) daily = bars.volume[i]; }
            double v = by(d, sym, x, daily);
            if (Bars.good(v) && v > 0) vals.add(v);
        }
        if (vals.size() < SAME_DAYS) return new SameTime(Double.NaN, Double.NaN, vals.size());
        double usual = 0;
        for (double v : vals) usual += v;
        usual /= vals.size();
        return new SameTime(usual, actual >= 0 ? actual / usual : Double.NaN, vals.size());
    }

    /** One stock today: shares and dollars so far (actual) and for the whole day (projected), and against its own same time. */
    public static JSONObject stock(double last, long actual, Share share, SameTime same) {
        long projected = share.value() > 0 ? Math.round(actual / share.value()) : -1;
        return ThemeMath.Jsonish.obj("last", Bars.num(last), "actual_volume", actual, "projected_volume", projected,
                "actual_dollar", Bars.num(last * actual), "projected_dollar", Bars.num(projected > 0 ? last * projected : Double.NaN),
                "usual_by_now", same == null ? null : Bars.num(same.usual()), "rvol_same_time", same == null ? null : Bars.num(same.ratio()),
                "same_days", same == null ? 0 : same.days());
    }

    // ---- is this read fresh ----

    /** A screener read in short: its total shares, how many listings, and a hash of the 50 most traded (symbol, price, volume). */
    public record Fingerprint(long volume, int n, long top) {
        public JSONObject toJson() { return ThemeMath.Jsonish.obj("volume", volume, "n", n, "top", top); }
        public static Fingerprint of(JSONObject o) { return o == null || !o.has("top") ? null : new Fingerprint(o.optLong("volume"), o.optInt("n"), o.optLong("top")); }
    }
    public static Fingerprint fingerprint(List<Feeds.Listing> market) {
        long sum = 0; int n = 0;
        List<Feeds.Listing> traded = new ArrayList<>();
        for (Feeds.Listing l : market) if (l.volume() > 0) { sum += l.volume(); n++; traded.add(l); }
        traded.sort(Comparator.comparingLong((Feeds.Listing l) -> -l.volume()).thenComparing(Feeds.Listing::symbol));
        List<String> top = new ArrayList<>();
        for (int i = 0; i < Math.min(50, traded.size()); i++) {
            Feeds.Listing l = traded.get(i);
            top.add(l.symbol() + "|" + (Bars.good(l.last()) ? String.format(Locale.ROOT, "%.4f", l.last()) : "") + "|" + l.volume());
        }
        Collections.sort(top);
        long h = 1125899906842597L;
        for (String s : top) for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return new Fingerprint(sum, n, h);
    }

    /**
     * Whether a session read can be used, when the newest benchmark trade was, how late that was, and whether Nasdaq calls it real
     * time. stocksAt: the newest trade among the watched stocks' quotes (0: read from the screener, which gives no time), stocks:
     * how many of them traded today.
     */
    public record Fresh(long quoteAt, long receivedAt, long delayMs, boolean realTime, boolean stale, String why, long since, long stocksAt, int stocks) {
        public Fresh(long quoteAt, long receivedAt, long delayMs, boolean realTime, boolean stale, String why, long since) {
            this(quoteAt, receivedAt, delayMs, realTime, stale, why, since, 0, -1);
        }
        public JSONObject toJson() {
            JSONObject o = ThemeMath.Jsonish.obj("quote_at", quoteAt, "quote_label", quoteAt > 0 ? MarketClock.both(quoteAt) : "시각 모름", "received_at", receivedAt,
                    "received_label", MarketClock.both(receivedAt), "delay_seconds", delayMs >= 0 ? delayMs / 1000 : null, "real_time", realTime,
                    "stale", stale, "why", why);
            if (stocks >= 0) {
                Bars.put(o, "source", "Nasdaq 종목 시세 (종목마다 마지막 거래 시각 · 몇 분 늦을 수 있어요)");
                Bars.put(o, "stocks_at", stocksAt); Bars.put(o, "stocks_label", stocksAt > 0 ? MarketClock.both(stocksAt) : "시각 모름"); Bars.put(o, "stocks", stocks);
            } else Bars.put(o, "screener_time", "모름 (Nasdaq 목록은 시각을 주지 않아요 · 15분 넘게 늦을 수 있어요)");
            return o;
        }
    }
    /**
     * A session read checked: `before` is what live.json kept from the last read today (its fingerprint, since when it has not
     * changed, and the last fresh read's), `close` the fingerprint of the last closed-session screen, quotes the benchmarks'.
     */
    public static Fresh fresh(Fingerprint now, JSONObject before, Fingerprint close, List<Feeds.Quote> quotes, long nowMs, int today) {
        return fresh(now, before, close, quotes, null, nowMs, today);
    }
    /**
     * The same with the watched stocks' own quotes (`stocks`, every one Nasdaq answered for, traded today or not): each carries its
     * last trade's time, so a stuck or old answer shows in the times (none today, the newest STALE_MS old, older than the last fresh
     * read's) instead of in a screen's volumes; `now` is then the quotes' fingerprint and `close` is not asked.
     */
    public static Fresh fresh(Fingerprint now, JSONObject before, Fingerprint close, List<Feeds.Quote> quotes, List<Feeds.Quote> stocks, long nowMs, int today) {
        long quoteAt = Long.MAX_VALUE; boolean realTime = !quotes.isEmpty();
        String why = "";
        for (Feeds.Quote q : quotes) {
            realTime &= q.realTime();
            if (q.tradeTime() <= 0) continue;
            quoteAt = Math.min(quoteAt, q.tradeTime());
            if (MarketClock.etDay(q.tradeTime()).toEpochDay() != today) why = q.symbol() + " 시세가 오늘 거래가 아니에요 (" + MarketClock.both(q.tradeTime()) + ")";
        }
        if (quoteAt == Long.MAX_VALUE) quoteAt = 0;
        if (why.isEmpty() && quoteAt > 0 && nowMs - quoteAt > STALE_MS)
            why = "벤치마크 시세가 " + (nowMs - quoteAt) / 60_000 + "분 전 거래에서 멈춰 있어요";
        long stocksAt = 0; int traded = 0;
        if (stocks != null) {
            for (Feeds.Quote q : stocks) {
                if (q.tradeTime() <= 0) continue;
                stocksAt = Math.max(stocksAt, q.tradeTime());
                if (MarketClock.etDay(q.tradeTime()).toEpochDay() == today) traded++;
            }
            if (why.isEmpty() && !stocks.isEmpty() && traded == 0)
                why = "종목 시세가 오늘 거래가 아니에요" + (stocksAt > 0 ? " (가장 최근 거래 " + MarketClock.both(stocksAt) + ")" : "");
            if (why.isEmpty() && stocksAt > 0 && nowMs - stocksAt > STALE_MS)
                why = "종목 시세가 " + (nowMs - stocksAt) / 60_000 + "분 전 거래에서 멈춰 있어요";
        }
        long since = nowMs;
        boolean sameDay = before != null && before.optInt("day") == today;
        Fingerprint had = sameDay ? Fingerprint.of(before.optJSONObject("fp")) : null, good = sameDay ? Fingerprint.of(before.optJSONObject("fp_ok")) : null;
        if (had != null && now != null && had.top() == now.top() && had.volume() == now.volume()) {
            since = before.optLong("fp_since", before.optLong("at", nowMs));
            if (why.isEmpty() && nowMs - since >= SAME_MS)
                why = (stocks != null ? "종목 시세가 " : "종목 목록이 ") + MarketClock.both(since) + " 이후 그대로예요 (멈춘 캐시일 수 있어요)";
        }
        if (stocks != null) {
            // trades only move forward in a session: a newest trade older than the last fresh read's is an older answer
            long okAt = sameDay ? before.optLong("stocks_at_ok") : 0;
            if (why.isEmpty() && okAt > 0 && stocksAt > 0 && stocksAt < okAt - 60_000L) why = "종목 시세가 전보다 오래된 거래예요 (예전 답일 수 있어요)";
        } else {
            // shares traded so far only grow in a session: less than the last fresh read's is an older answer
            if (why.isEmpty() && good != null && now != null && now.volume() < good.volume() * 0.98) why = "종목 목록의 거래량 합이 전보다 줄었어요 (예전 답일 수 있어요)";
            if (why.isEmpty() && close != null && now != null && close.top() == now.top() && close.volume() == now.volume())
                why = "종목 목록이 지난 마감 그대로예요 (아직 오늘 시세가 아니에요)";
        }
        return new Fresh(quoteAt, nowMs, quoteAt > 0 ? Math.max(0, nowMs - quoteAt) : -1, realTime, !why.isEmpty(), why, since, stocksAt, stocks == null ? -1 : traded);
    }

    /**
     * Which session a screen of the whole market is: the closed session's, or still the one before (Nasdaq's screener is the last
     * finished session and is renewed some time after the close, so a read right after 16:00 ET can be the day before's). Its
     * shares are the daily history's to the hundred (12/3 NVDA: 265,504,114 against 265,504,100), so the stocks the app has bars
     * for vote: the session whose volume each matches within 0.5%. Returns that day, or -1 when nothing tells (no bars yet).
     */
    public static int screenDay(List<Feeds.Listing> market, Map<String, Bars> bars, int closedDay) {
        int on = 0, before = 0;
        for (Feeds.Listing l : market) {
            Bars b = bars.get(l.symbol());
            if (b == null || l.volume() <= 0) continue;
            int i = b.indexOn(closedDay);
            int j = i >= 0 ? i - 1 : b.size - 1;
            if (i >= 0 && near(l.volume(), b.volume[i])) { on++; continue; }
            if (j >= 0 && b.day[j] < closedDay && near(l.volume(), b.volume[j])) before++;
        }
        if (on == 0 && before == 0) return -1;
        if (on >= before) return closedDay;
        return (int) MarketClock.previousTradingDay(java.time.LocalDate.ofEpochDay(closedDay)).toEpochDay();
    }
    static boolean near(long a, long b) { return a > 0 && b > 0 && Math.abs(a - b) <= 0.005 * b; }

    /** The day files to keep (the newest KEEP_DAYS trading days with reads) and the ones to drop. */
    public static List<Integer> drop(List<Integer> days) {
        List<Integer> s = new ArrayList<>(days);
        Collections.sort(s);
        return s.size() <= KEEP_DAYS ? List.of() : new ArrayList<>(s.subList(0, s.size() - KEEP_DAYS));
    }
}
