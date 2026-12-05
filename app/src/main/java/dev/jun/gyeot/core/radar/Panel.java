package dev.jun.gyeot.core.radar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The whole market's daily closes and volumes, built by the app itself (Meta Radar §1, §6): the closed-session screen of every
 * listed stock (one request, read anyway) is kept as one file a session (panel/<epoch day>.csv: symbol, close, volume, market
 * cap), so after a few weeks every stock has a series, not only the themes' members. A stock the app wants sooner is filled
 * from its own daily history a few at a time (Engine.backfill: no long first download, it resumes where it stopped). The
 * official daily bar replaces the screen's number when the app has one. Kept KEEP sessions. Plain text, not JSON: a session is
 * about 5,000 lines, read only by the early-discovery run (tools/MetaRadarRegression).
 */
public final class Panel {
    public static final int KEEP = 60;
    static final String DIR = "panel";

    /** Each symbol's closes and volumes on the panel's days (oldest first), NaN where it has none. */
    public final int[] days;
    public final Map<String, double[]> close = new HashMap<>(), volume = new HashMap<>();
    /** Each day's header: where it came from (screen, filled), its fingerprint, when it was read. */
    public final Map<Integer, Map<String, String>> heads = new HashMap<>();

    Panel(int[] days) { this.days = days; }
    public int size() { return days.length; }
    public static Panel empty() { return new Panel(new int[0]); }

    /** How many of the days a symbol has a close on. */
    public int count(String sym) {
        double[] c = close.get(sym);
        if (c == null) return 0;
        int n = 0;
        for (double x : c) if (Bars.good(x)) n++;
        return n;
    }

    // ---- one day's file ----

    static final class Day {
        final int day;
        final Map<String, String> head = new LinkedHashMap<>();
        final Map<String, double[]> rows = new LinkedHashMap<>();  // close, volume, cap
        Day(int day) { this.day = day; }
        String text() {
            StringBuilder b = new StringBuilder("#");
            boolean first = true;
            for (Map.Entry<String, String> e : head.entrySet()) {
                if (!first) b.append(';');
                b.append(e.getKey()).append('=').append(e.getValue().replace(';', ',').replace('\n', ' '));
                first = false;
            }
            b.append('\n');
            for (Map.Entry<String, double[]> e : rows.entrySet()) {
                double[] r = e.getValue();
                b.append(e.getKey()).append(',').append(num(r[0])).append(',').append(Bars.good(r[1]) ? Long.toString(Math.round(r[1])) : "")
                        .append(',').append(num(r[2])).append('\n');
            }
            return b.toString();
        }
        static Day parse(int day, String text) {
            Day d = new Day(day);
            for (String line : text.split("\n")) {
                if (line.isEmpty()) continue;
                if (line.charAt(0) == '#') {
                    for (String kv : line.substring(1).split(";")) {
                        int i = kv.indexOf('=');
                        if (i > 0) d.head.put(kv.substring(0, i), kv.substring(i + 1));
                    }
                    continue;
                }
                String[] p = line.split(",", -1);
                if (p.length < 2 || p[0].isEmpty()) continue;
                d.rows.put(p[0], new double[]{dbl(p[1]), p.length > 2 ? dbl(p[2]) : Double.NaN, p.length > 3 ? dbl(p[3]) : Double.NaN});
            }
            return d;
        }
    }
    static String num(double x) {
        if (!Bars.good(x)) return "";
        String s = String.format(Locale.ROOT, "%.6g", x);
        if (s.contains("e") || s.contains("E")) return Double.toString(x);
        if (s.contains(".")) { s = s.replaceAll("0+$", ""); if (s.endsWith(".")) s = s.substring(0, s.length() - 1); }
        return s;
    }
    static double dbl(String s) {
        if (s == null || s.isEmpty()) return Double.NaN;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }
    static Path file(Path dir, int day) { return dir.resolve(DIR).resolve(day + ".csv"); }
    static Day load(Path dir, int day) {
        Path p = file(dir, day);
        try { return Files.isRegularFile(p) ? Day.parse(day, Files.readString(p, StandardCharsets.UTF_8)) : null; }
        catch (IOException e) { return null; }
    }
    static void save(Path dir, Day d) throws IOException {
        Path p = file(dir, d.day);
        Files.createDirectories(p.getParent());
        Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
        Files.writeString(tmp, d.text(), StandardCharsets.UTF_8);
        Files.move(tmp, p, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }
    /** The days the panel has a file for, oldest first. */
    public static List<Integer> daysOn(Path dir) {
        List<Integer> out = new ArrayList<>();
        Path d = dir.resolve(DIR);
        if (!Files.isDirectory(d)) return out;
        try (Stream<Path> s = Files.list(d)) {
            s.forEach(p -> {
                String n = p.getFileName().toString();
                if (n.endsWith(".csv")) try { out.add(Integer.parseInt(n.substring(0, n.length() - 4))); } catch (NumberFormatException ignored) { }
            });
        } catch (IOException ignored) { }
        out.sort(null);
        return out;
    }

    /**
     * A closed session's screen as the panel's day. official: daily bars the app has for that day (their close and volume
     * replace the screen's). Not written when the screen is the same as the session before (Nasdaq not updated yet: the same
     * fingerprint) or the day was already written from a later read (a read after 20:00 ET wins over one at 16:30). Returns
     * whether it was written. Days past KEEP are deleted.
     */
    public static boolean writeDay(Path dir, int day, List<Feeds.Listing> market, Map<String, Bars> official, String phase, long now) throws IOException {
        if (market.isEmpty()) return false;
        String fp = fp(market);
        List<Integer> have = daysOn(dir);
        Day was = have.contains(day) ? load(dir, day) : null;
        if (was != null && "screen".equals(was.head.get("src")) && !"AFTER".equals(was.head.get("phase"))) return false;
        if (was != null && "screen".equals(was.head.get("src")) && "AFTER".equals(phase)) return false;
        for (int i = have.size() - 1; i >= 0; i--) {
            if (have.get(i) >= day) continue;
            Day prev = load(dir, have.get(i));
            if (prev != null && fp.equals(prev.head.get("fp"))) return false;
            break;
        }
        Day d = new Day(day);
        d.head.put("src", "screen"); d.head.put("fp", fp); d.head.put("phase", phase); d.head.put("at", Long.toString(now));
        for (Feeds.Listing l : market) {
            if (!Bars.good(l.last()) || l.last() <= 0) continue;
            d.rows.put(l.symbol(), new double[]{l.last(), l.volume() > 0 ? l.volume() : Double.NaN, l.marketCap()});
        }
        int official0 = 0;
        if (official != null) for (Bars b : official.values()) {
            int i = b.indexOn(day);
            if (i < 0 || !Bars.good(b.close[i])) continue;
            double[] r = d.rows.get(b.symbol);
            d.rows.put(b.symbol, new double[]{b.close[i], b.volume[i] > 0 ? b.volume[i] : Double.NaN, r == null ? Double.NaN : r[2]});
            official0++;
        }
        // Rows filled earlier from a stock's history stay when the screen lacks them.
        if (was != null) for (Map.Entry<String, double[]> e : was.rows.entrySet()) d.rows.putIfAbsent(e.getKey(), e.getValue());
        d.head.put("official", Integer.toString(official0));
        save(dir, d);
        trim(dir);
        return true;
    }
    static String fp(List<Feeds.Listing> market) {
        Intraday.Fingerprint f = Intraday.fingerprint(market);
        return f.volume() + ":" + f.n() + ":" + f.top();
    }
    static void trim(Path dir) throws IOException {
        List<Integer> have = daysOn(dir);
        for (int i = 0; i < have.size() - KEEP; i++) Files.deleteIfExists(file(dir, have.get(i)));
    }

    /**
     * Stocks' own daily histories into the panel's days (the backfill): a value the day already has from a screen stays; days
     * the panel has no file for are made (marked "filled") when they are within the last KEEP sessions before `upTo`. Each day
     * is written once for all the histories. Returns how many values were added.
     */
    public static int fill(Path dir, Collection<Bars> histories, int upTo) throws IOException {
        if (histories.isEmpty()) return 0;
        TreeMap<Integer, Day> days = new TreeMap<>();
        List<Integer> have = daysOn(dir);
        // The sessions that count: the last KEEP trading days up to upTo.
        List<Integer> window = new ArrayList<>();
        java.time.LocalDate d = java.time.LocalDate.ofEpochDay(upTo);
        if (!MarketClock.tradingDay(d)) d = MarketClock.previousTradingDay(d);
        while (window.size() < KEEP) { window.add(0, (int) d.toEpochDay()); d = MarketClock.previousTradingDay(d); }
        int first = window.get(0), added = 0;
        for (Bars b : histories) for (int i = 0; i < b.size; i++) {
            int day = b.day[i];
            if (day < first || day > upTo || !Bars.good(b.close[i])) continue;
            Day x = days.get(day);
            if (x == null) {
                x = have.contains(day) ? load(dir, day) : null;
                if (x == null) { x = new Day(day); x.head.put("src", "filled"); }
                days.put(day, x);
            }
            if (x.rows.containsKey(b.symbol)) continue;
            x.rows.put(b.symbol, new double[]{b.close[i], b.volume[i] > 0 ? b.volume[i] : Double.NaN, Double.NaN});
            added++;
        }
        for (Day x : days.values()) save(dir, x);
        trim(dir);
        return added;
    }

    /**
     * The panel's last `max` days up to `upTo` (a filled day counts like a screened one). The last panel read is kept: while its
     * files' sizes and times are the same (every session run between two closes) it is not read again. Callers do not change it.
     */
    public static Panel read(Path dir, int upTo, int max) {
        List<Integer> have = daysOn(dir);
        List<Integer> use = new ArrayList<>();
        for (int x : have) if (x <= upTo) use.add(x);
        if (use.size() > max) use = use.subList(use.size() - max, use.size());
        StringBuilder sig = new StringBuilder(dir.toAbsolutePath().toString());
        for (int x : use) {
            Path f = file(dir, x);
            try { sig.append('|').append(x).append(':').append(Files.size(f)).append(':').append(Files.getLastModifiedTime(f).toMillis()); }
            catch (IOException e) { sig.append('|').append(x).append(":?"); }
        }
        String key = sig.toString();
        synchronized (Panel.class) { if (key.equals(lastKey) && last != null) return last; }
        Panel p = load(dir, use);
        synchronized (Panel.class) { lastKey = key; last = p; }
        return p;
    }
    private static String lastKey;
    private static Panel last;
    static Panel load(Path dir, List<Integer> use) {
        int[] days = use.stream().mapToInt(Integer::intValue).toArray();
        Panel p = new Panel(days);
        for (int i = 0; i < days.length; i++) {
            Day d = load(dir, days[i]);
            if (d == null) continue;
            p.heads.put(days[i], d.head);
            for (Map.Entry<String, double[]> e : d.rows.entrySet()) {
                double[] c = p.close.computeIfAbsent(e.getKey(), k -> nan(days.length)), v = p.volume.computeIfAbsent(e.getKey(), k -> nan(days.length));
                c[i] = e.getValue()[0]; v[i] = e.getValue()[1];
            }
        }
        return p;
    }
    static double[] nan(int n) { double[] a = new double[n]; Arrays.fill(a, Double.NaN); return a; }

    /** A panel from bars already in memory (tests and the sample). */
    public static Panel of(Collection<Bars> bars, int upTo, int max) {
        TreeMap<Integer, Boolean> all = new TreeMap<>();
        for (Bars b : bars) for (int i = 0; i < b.size; i++) if (b.day[i] <= upTo) all.put(b.day[i], true);
        List<Integer> use = new ArrayList<>(all.keySet());
        if (use.size() > max) use = use.subList(use.size() - max, use.size());
        int[] days = use.stream().mapToInt(Integer::intValue).toArray();
        Panel p = new Panel(days);
        Map<Integer, Integer> at = new HashMap<>();
        for (int i = 0; i < days.length; i++) at.put(days[i], i);
        for (Bars b : bars) {
            double[] c = nan(days.length), v = nan(days.length);
            for (int i = 0; i < b.size; i++) { Integer k = at.get(b.day[i]); if (k != null) { c[k] = b.close[i]; v[k] = b.volume[i] > 0 ? b.volume[i] : Double.NaN; } }
            p.close.put(b.symbol, c); p.volume.put(b.symbol, v);
        }
        return p;
    }
}
