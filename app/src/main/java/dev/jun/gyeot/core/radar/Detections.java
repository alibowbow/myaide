package dev.jun.gyeot.core.radar;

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
 * When a signal was first seen (지시서 §16). A provisional (session) run's events were shown and could alert, but nothing of
 * them was kept: the close then either had the same event or not, and when it had, no one knew it had been seen at 10:45.
 * Now every event is written the first time it is seen, with the time, how far into the session, its score and the prices of
 * the stocks it is about; later reads of the same session update it (seen again, no longer seen); the close's run settles
 * it: confirmed (the close has the same event), invalidated (it does not, and why in the close's numbers) or unresolved (no
 * close run that day). A confirmed one also says how the stocks moved from the first sighting to the close, against SPY.
 * Events first seen at the close are kept too (seen at the close, nothing to settle). Plain Java.
 */
public final class Detections {
    private Detections() {}

    /** Rows kept (newest), and days. */
    static final int KEEP = 800;
    static final long KEEP_MS = 180L * 86_400_000L;

    public static final class Detection {
        public String key = "", kind = "", theme = "", title = "", status = "", why = "";
        public int day;
        public boolean intraday;
        public long firstAt, lastAt, goneAt, resolvedAt;
        public double firstScore = Double.NaN, peakScore = Double.NaN, closeScore = Double.NaN, firstShare = Double.NaN, moveAfter = Double.NaN;
        public int seen;
        public final Map<String, Double> prices = new LinkedHashMap<>();
        public double spy = Double.NaN;

        public JSONObject toJson() {
            JSONObject px = new JSONObject();
            for (Map.Entry<String, Double> e : prices.entrySet()) Bars.put(px, e.getKey(), Bars.num(e.getValue()));
            return ThemeMath.Jsonish.obj("key", key, "kind", kind, "theme", theme, "title", title, "day", day, "intraday", intraday,
                    "first_at", firstAt, "last_at", lastAt, "gone_at", goneAt, "resolved_at", resolvedAt, "first_score", Bars.num(firstScore),
                    "peak_score", Bars.num(peakScore), "close_score", Bars.num(closeScore), "first_share", Bars.num(firstShare), "seen", seen,
                    "status", status, "why", why, "prices", px, "spy", Bars.num(spy), "move_after", Bars.num(moveAfter));
        }
        public static Detection fromJson(JSONObject o) {
            Detection d = new Detection();
            d.key = o.optString("key"); d.kind = o.optString("kind"); d.theme = o.optString("theme"); d.title = o.optString("title");
            d.day = o.optInt("day"); d.intraday = o.optBoolean("intraday"); d.firstAt = o.optLong("first_at"); d.lastAt = o.optLong("last_at");
            d.goneAt = o.optLong("gone_at"); d.resolvedAt = o.optLong("resolved_at"); d.firstScore = o.optDouble("first_score", Double.NaN);
            d.peakScore = o.optDouble("peak_score", Double.NaN); d.closeScore = o.optDouble("close_score", Double.NaN);
            d.firstShare = o.optDouble("first_share", Double.NaN); d.seen = o.optInt("seen"); d.status = o.optString("status");
            d.why = o.optString("why"); d.spy = o.optDouble("spy", Double.NaN); d.moveAfter = o.optDouble("move_after", Double.NaN);
            JSONObject px = o.optJSONObject("prices");
            if (px != null) for (String k : Bars.keys(px)) { double v = px.optDouble(k, Double.NaN); if (Bars.good(v)) d.prices.put(k, v); }
            return d;
        }
    }

    public static List<Detection> read(JSONObject file) {
        List<Detection> out = new ArrayList<>();
        JSONArray a = file == null ? null : file.optJSONArray("rows");
        if (a != null) for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(Detection.fromJson(o)); }
        return out;
    }
    public static JSONObject write(List<Detection> all, long now) {
        List<Detection> keep = new ArrayList<>();
        for (Detection d : all) if (now - Math.max(d.firstAt, d.resolvedAt) < KEEP_MS) keep.add(d);
        if (keep.size() > KEEP) keep = keep.subList(keep.size() - KEEP, keep.size());
        JSONArray rows = new JSONArray();
        for (Detection d : keep) rows.put(d.toJson());
        return ThemeMath.Jsonish.obj("rows", rows, "at", now);
    }

    /** The kinds a run tells (the daily and weekly market looks are not detections). */
    static boolean counts(Events.Event e) { return !e.kind().equals("daily") && !e.kind().equals("weekly"); }

    /**
     * One run seen: new events are written with this moment; seen ones updated; a session run marks the day's provisional ones it
     * no longer has; a closed session's run settles them. share: how far into the day's volume the session is (NaN at a close).
     */
    public static void observe(List<Detection> all, Radar.Input in, Radar.Run r, double share, long now) {
        Map<String, Detection> byKey = new HashMap<>();
        for (Detection d : all) byKey.put(d.key, d);
        Map<String, Events.Event> present = new LinkedHashMap<>();
        for (Events.Event e : r.events) if (counts(e)) present.put(e.key(), e);
        for (Events.Event e : present.values()) {
            Detection d = byKey.get(e.key());
            if (d == null) {
                d = new Detection();
                d.key = e.key(); d.kind = e.kind(); d.theme = e.theme(); d.title = e.title(); d.day = e.day();
                d.intraday = r.provisional; d.firstAt = now; d.firstScore = e.score(); d.peakScore = e.score();
                d.firstShare = r.provisional ? share : Double.NaN;
                d.status = r.provisional ? "provisional" : "closed";
                if (!r.provisional) { d.resolvedAt = now; d.closeScore = e.score(); }
                prices(d, in, r);
                all.add(d); byKey.put(d.key, d);
            } else if (d.status.equals("provisional") || d.status.equals("closed") && !r.provisional) {
                if (Bars.good(e.score())) d.peakScore = Bars.good(d.peakScore) ? Math.max(d.peakScore, e.score()) : e.score();
            }
            d.lastAt = now; d.seen++;
            if (r.provisional) d.goneAt = 0;
        }
        Set<String> here = new HashSet<>(present.keySet());
        for (Detection d : all) {
            if (!d.status.equals("provisional") || here.contains(d.key)) continue;
            if (r.provisional) { if (d.day == r.asOf && d.goneAt == 0) d.goneAt = now; continue; }
            if (d.day < r.asOf) { d.status = "unresolved"; d.resolvedAt = now; d.why = "그날 마감 계산을 못 해 확인하지 못했어요"; continue; }
            if (d.day == r.asOf) { d.status = "invalidated"; d.resolvedAt = now; d.why = why(d, r); moved(d, in, r); }
        }
        if (!r.provisional) for (Detection d : all) {
            if (!d.status.equals("provisional") || !here.contains(d.key) || d.day > r.asOf) continue;
            Events.Event e = present.get(d.key);
            d.status = "confirmed"; d.resolvedAt = now; d.closeScore = e.score(); d.why = "";
            moved(d, in, r);
        }
    }

    /** The prices the event is about, at the moment it was first seen: the theme's members, or the industry's movers. */
    static void prices(Detection d, Radar.Input in, Radar.Run r) {
        List<String> syms = new ArrayList<>();
        ThemeBook.Theme t = in.book == null ? null : in.book.theme(d.theme);
        if (t != null) for (ThemeBook.Membership m : t.active(in.now)) syms.add(m.symbol);
        else for (Discovery.Cluster c : r.clusters) if (c.key().equals(d.theme)) syms.addAll(c.symbols());
        Map<String, Double> market = new HashMap<>();
        for (Feeds.Listing l : in.market) if (Bars.good(l.last())) market.put(l.symbol(), l.last());
        for (String s : syms) {
            double p = last(in.bars.get(s), r.asOf);
            if (!Bars.good(p)) p = market.getOrDefault(s, Double.NaN);
            if (Bars.good(p) && p > 0) d.prices.put(s, p);
        }
        d.spy = last(in.bars.get("SPY"), r.asOf);
    }
    static double last(Bars b, int day) {
        if (b == null || b.size == 0) return Double.NaN;
        int i = b.indexOn(day);
        return i >= 0 ? b.close[i] : Double.NaN;
    }
    /** The stocks' mean move from the first sighting to this close, less SPY's (NaN when fewer than half have both prices). */
    static void moved(Detection d, Radar.Input in, Radar.Run r) {
        if (!d.intraday || d.prices.isEmpty()) return;
        double sum = 0; int n = 0;
        for (Map.Entry<String, Double> e : d.prices.entrySet()) {
            double c = last(in.bars.get(e.getKey()), r.asOf);
            if (Bars.good(c) && c > 0) { sum += c / e.getValue() - 1; n++; }
        }
        double spyNow = last(in.bars.get("SPY"), r.asOf);
        if (n * 2 < d.prices.size() || n == 0 || !Bars.good(spyNow) || !Bars.good(d.spy) || d.spy <= 0) return;
        d.moveAfter = Math.round((sum / n - (spyNow / d.spy - 1)) * 10000) / 10000.0;
    }

    /** Why the close no longer has it, in the close's own numbers. */
    static String why(Detection d, Radar.Run r) {
        Radar.ThemeView v = null;
        for (Radar.ThemeView x : r.themes) if (x.theme.id.equals(d.theme)) v = x;
        if (d.kind.equals("unthemed")) return "마감 기준으로는 그 업종의 동반 급등 조건을 넘지 못했어요";
        if (d.kind.equals("early")) return "마감 기준으로는 그 종목들의 동조화가 유의 기준을 넘지 못했어요";
        if (v == null) return "마감 계산에 그 테마가 없어요";
        double e = v.score("emerging");
        if (d.kind.equals("emerging")) return "마감 발화 점수 " + (Bars.good(e) ? Math.round(e) + (e < 60 ? " (60 아래)" : " (이어지는 조건 못 넘음)") : "없음 (자료 부족)");
        if (d.kind.equals("leader")) return "마감 기준 대장주는 " + (v.leader.isEmpty() ? "없음" : v.leader);
        Lifecycle.State to = Lifecycle.State.of(d.kind.toUpperCase(Locale.ROOT));
        if (v.change != null) return "마감 기준으로는 " + Lifecycle.State.of(v.change.optString("to")).label + "(으)로 바뀌었어요 (" + to.label + " 아님)";
        String reason = v.verdict == null || v.verdict.reasons().isEmpty() ? "" : " · " + v.verdict.reasons().get(0);
        return "마감 기준으로는 " + v.track.state.label + " 그대로" + reason;
    }

    /** What the screen shows: the newest first, with words for the status. */
    public static JSONArray view(List<Detection> all, String theme, long since, int max) {
        List<Detection> pick = new ArrayList<>();
        for (Detection d : all) if ((theme == null || d.theme.equals(theme)) && Math.max(d.firstAt, d.resolvedAt) >= since) pick.add(d);
        pick.sort((a, b) -> Long.compare(b.firstAt, a.firstAt));
        JSONArray out = new JSONArray();
        for (int i = 0; i < Math.min(max, pick.size()); i++) {
            Detection d = pick.get(i);
            JSONObject o = d.toJson();
            o.remove("prices");
            Bars.put(o, "status_label", LABELS.getOrDefault(d.status, d.status));
            Bars.put(o, "first_label", MarketClock.both(d.firstAt));
            Bars.put(o, "gone_label", d.goneAt > 0 ? MarketClock.both(d.goneAt) : null);
            Bars.put(o, "stocks", d.prices.size());
            out.put(o);
        }
        return out;
    }
    public static final String NOTE = "장중 지연 시세로 처음 본 신호를 그 시각과 함께 남기고, 그날 마감 계산이 같은 신호를 내면 '마감 확인', 내지 않으면 '마감 뒤 취소'(까닭은 마감 숫자로)예요. 감지 뒤 움직임은 처음 본 때 가격부터 마감까지 종목 평균에서 SPY를 뺀 값이고, 지연 시세라 실제로 그 가격에 살 수 있었다는 뜻은 아니에요.";
    public static final Map<String, String> LABELS = Map.of("provisional", "장중 잠정", "confirmed", "마감 확인", "invalidated", "마감 뒤 취소",
            "unresolved", "확인 못 함", "closed", "마감에 처음");
    /** Counts for a summary line: how many session sightings the closes confirmed, invalidated, could not check. */
    public static JSONObject tally(List<Detection> all, long since) {
        int c = 0, x = 0, u = 0, p = 0;
        for (Detection d : all) {
            if (!d.intraday || d.firstAt < since) continue;
            switch (d.status) { case "confirmed" -> c++; case "invalidated" -> x++; case "unresolved" -> u++; default -> p++; }
        }
        return ThemeMath.Jsonish.obj("confirmed", c, "invalidated", x, "unresolved", u, "pending", p);
    }
}
