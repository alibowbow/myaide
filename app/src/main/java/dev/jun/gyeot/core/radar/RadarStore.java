package dev.jun.gyeot.core.radar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The radar's own files, one folder: JSON documents written whole and atomically (a temporary file moved into place, so a
 * crash leaves the old one), and JSONL logs appended one row at a time with a key so the same row is never written twice.
 * A file read once is kept in memory while its size and modification time stay the same. Nothing here is deleted by the
 * radar: failed forecasts, refuted catalysts and old transitions stay (the logs only grow; documents keep their history
 * inside). Plain Java (tools/MetaRadarRegression).
 *
 * Tables (spec §21): securities.json, bars/&lt;SYM&gt;.json, market.json (the last screener), themes.json (themes, members,
 * edges, each theme's version), state.json (lifecycle tracks and last scores), metrics.jsonl (theme_metrics per day),
 * transitions.jsonl, catalysts.jsonl, sources.jsonl (source_documents), narratives.json, rotation.json, agent_runs.jsonl,
 * findings.jsonl, forecasts.json, backtests.jsonl, model_perf.json, feeds.json (data_source_status), alerts.jsonl,
 * audit.jsonl, settings.json.
 */
public final class RadarStore {
    private final Path dir;
    private final Map<String, Cached> cache = new HashMap<>();
    private final Map<String, Set<String>> keys = new HashMap<>();

    private record Cached(long size, long modified, Object value) {}

    public RadarStore(Path dir) {
        this.dir = dir;
    }
    public Path dir() { return dir; }

    // ---- documents ----

    /** A document as saved (a shared object, the same for every caller: read it, or copy it before changing it, as Engine.copy). */
    public synchronized JSONObject read(String name) {
        Path p = dir.resolve(name);
        Object hit = cached(name, p);
        if (hit instanceof JSONObject o) return o;
        try {
            if (!Files.isRegularFile(p)) return new JSONObject();
            JSONObject o = new JSONObject(Files.readString(p, StandardCharsets.UTF_8));
            remember(name, p, o);
            return o;
        } catch (Exception e) {
            return new JSONObject();
        }
    }
    public synchronized void write(String name, JSONObject o) throws IOException {
        Path p = dir.resolve(name);
        atomic(p, o.toString());
        remember(name, p, o);
    }
    /** Removes a document (an old 환승 analysis past the kept number). */
    public synchronized void delete(String name) throws IOException {
        cache.remove(name);
        Files.deleteIfExists(dir.resolve(name));
    }

    // ---- logs ----

    /** All rows of a log (oldest first). */
    public synchronized List<JSONObject> lines(String name) {
        Path p = dir.resolve(name);
        Object hit = cached(name, p);
        if (hit instanceof List<?> l) {
            @SuppressWarnings("unchecked") List<JSONObject> rows = (List<JSONObject>) l;
            return new ArrayList<>(rows);
        }
        List<JSONObject> rows = new ArrayList<>();
        try {
            if (Files.isRegularFile(p)) {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    try { rows.add(new JSONObject(line)); } catch (Exception ignored) { /* a torn last line after a crash */ }
                }
            }
        } catch (IOException ignored) { }
        remember(name, p, rows);
        return new ArrayList<>(rows);
    }
    /** Appends a row unless a row with the same key value is already there. Returns whether it was written. */
    public synchronized boolean append(String name, JSONObject row, String keyField) throws IOException {
        String key = keyField == null ? "" : row.optString(keyField);
        Set<String> seen = keys.get(name);
        if (seen == null) {
            seen = new HashSet<>();
            if (keyField != null) for (JSONObject r : lines(name)) seen.add(r.optString(keyField));
            keys.put(name, seen);
        }
        if (!key.isEmpty() && seen.contains(key)) return false;
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, row + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (!key.isEmpty()) seen.add(key);
        cache.remove(name);
        return true;
    }
    public synchronized boolean has(String name, String keyField, String key) {
        if (!keys.containsKey(name)) {
            Set<String> seen = new HashSet<>();
            for (JSONObject r : lines(name)) seen.add(r.optString(keyField));
            keys.put(name, seen);
        }
        return keys.get(name).contains(key);
    }

    // ---- typed tables ----

    public Bars bars(String symbol) {
        JSONObject o = read("bars/" + safe(symbol) + ".json");
        return o.length() == 0 ? Bars.empty(symbol) : Bars.fromJson(o);
    }
    public void putBars(Bars b) throws IOException { write("bars/" + safe(b.symbol) + ".json", b.toJson()); }
    public static String safe(String symbol) { return symbol.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9.\\-]", "_").replace("..", "_"); }

    /** The theme book; the seeds the first time, and seeds added in a later version are added once (never re-added after removal). */
    public ThemeBook themes(long now) {
        JSONObject o = read("themes.json");
        if (o.length() == 0) return ThemeBook.seeds(now);
        ThemeBook b = ThemeBook.fromJson(o);
        b.addMissingSeeds(now);
        return b;
    }
    public void putThemes(ThemeBook b) throws IOException { write("themes.json", b.toJson()); }
    /**
     * Held while the theme book is read, changed and written back (the screen's 감시·보관·추가, an AI look's findings, a refresh
     * writing it the first time): each runs on its own thread, and two of them interleaved lost one's change.
     */
    public final Object themesLock = new Object();

    public Map<String, Lifecycle.Track> tracks() {
        Map<String, Lifecycle.Track> out = new LinkedHashMap<>();
        JSONObject t = read("state.json").optJSONObject("tracks");
        if (t != null) for (String k : Bars.keys(t)) out.put(k, Lifecycle.Track.fromJson(t.optJSONObject(k)));
        return out;
    }
    public JSONObject lastScores() {
        JSONObject s = read("state.json").optJSONObject("scores");
        return s == null ? new JSONObject() : s;
    }

    private long catalystsSize = -1, catalystsModified;
    private List<Catalysts.Catalyst> canonical = List.of();
    /**
     * The catalysts as events (Catalysts.canonical: the newest row of each id, reports of one event merged), kept while the file
     * stays the same. Shared objects: read them, or copy() before changing one.
     */
    public synchronized List<Catalysts.Catalyst> catalysts() {
        Path p = dir.resolve("catalysts.jsonl");
        long size = -2, modified = 0;
        try { if (Files.isRegularFile(p)) { size = Files.size(p); modified = Files.getLastModifiedTime(p).toMillis(); } } catch (IOException ignored) { }
        if (size == catalystsSize && modified == catalystsModified) return new ArrayList<>(canonical);
        List<Catalysts.Catalyst> rows = new ArrayList<>();
        for (JSONObject o : lines("catalysts.jsonl")) rows.add(Catalysts.Catalyst.fromJson(o));
        canonical = Catalysts.canonical(rows);
        catalystsSize = size; catalystsModified = modified;
        return new ArrayList<>(canonical);
    }
    /**
     * Writes a catalyst's newest form as a row (the log keeps every earlier one; the newest row of an id wins). A row the same as
     * one already written is not written again. Returns whether it was written.
     */
    public synchronized boolean putCatalyst(Catalysts.Catalyst c) throws IOException {
        JSONObject row = c.toJson();
        Bars.put(row, "rev", c.id + "#" + Integer.toHexString(row.toString().hashCode()));
        boolean wrote = append("catalysts.jsonl", row, "rev");
        if (wrote) catalystsSize = -1;
        return wrote;
    }
    /** Where a new report went: a new event (fresh), or merged into the event it repeats (that event's id). */
    public record Placed(String id, boolean fresh) {}
    /** A new report: merged into the event it repeats (one more mention, its addresses and models added), else a new event. */
    public synchronized Placed addCatalyst(Catalysts.Catalyst c) throws IOException {
        for (Catalysts.Catalyst x : catalysts()) {
            if (!Catalysts.same(x, c)) continue;
            Catalysts.Catalyst m = x.copy();
            Catalysts.merge(m, c);
            putCatalyst(m);
            return new Placed(m.id, false);
        }
        putCatalyst(c);
        return new Placed(c.id, true);
    }

    public List<Journal.Forecast> forecasts() {
        List<Journal.Forecast> out = new ArrayList<>();
        JSONArray a = read("forecasts.json").optJSONArray("forecasts");
        if (a != null) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(Journal.Forecast.fromJson(a.optJSONObject(i)));
        return out;
    }
    public void putForecasts(List<Journal.Forecast> all) throws IOException {
        JSONArray a = new JSONArray();
        for (Journal.Forecast f : all) a.put(f.toJson());
        JSONObject doc = new JSONObject(); Bars.put(doc, "forecasts", a);
        write("forecasts.json", doc);
    }

    /** Where each feed stands: ok or not, when, how delayed, and the last error (no keys or tokens are ever in it). */
    public void feed(String name, boolean ok, long at, String delay, String error) throws IOException {
        JSONObject all = Engine.copy(read("feeds.json"));
        JSONObject prev = all.optJSONObject(name);
        JSONObject f = new JSONObject();
        Bars.put(f, "ok", ok); Bars.put(f, "at", at); Bars.put(f, "delay", delay == null ? "" : delay);
        Bars.put(f, "error", error == null ? "" : error.length() > 200 ? error.substring(0, 200) : error);
        Bars.put(f, "last_ok", ok ? at : prev == null ? 0 : prev.optLong("last_ok"));
        Bars.put(f, "failures", ok ? 0 : (prev == null ? 0 : prev.optInt("failures")) + 1);
        Bars.put(all, name, f);
        write("feeds.json", all);
    }

    public void audit(String what, JSONObject detail, long now) throws IOException {
        JSONObject row = new JSONObject();
        Bars.put(row, "at", now); Bars.put(row, "what", what); Bars.put(row, "detail", detail == null ? new JSONObject() : detail);
        append("audit.jsonl", row, null);
    }

    public JSONObject settings() { return read("settings.json"); }
    public void putSettings(JSONObject s) throws IOException { write("settings.json", s); }

    // ---- files ----

    private Object cached(String name, Path p) {
        Cached c = cache.get(name);
        if (c == null) return null;
        try {
            if (!Files.isRegularFile(p)) return null;
            if (Files.size(p) == c.size() && Files.getLastModifiedTime(p).toMillis() == c.modified()) return c.value();
        } catch (IOException ignored) { }
        return null;
    }
    private void remember(String name, Path p, Object value) {
        try {
            if (Files.isRegularFile(p)) cache.put(name, new Cached(Files.size(p), Files.getLastModifiedTime(p).toMillis(), value));
        } catch (IOException ignored) { }
    }
    static void atomic(Path p, String text) throws IOException {
        Files.createDirectories(p.getParent());
        Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
