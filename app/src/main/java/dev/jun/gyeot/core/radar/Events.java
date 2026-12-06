package dev.jun.gyeot.core.radar;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What changed in a run (events), which of them become alerts, and which earn an AI look. Alerts: a key per event so the same
 * thing is never told twice, a minimum score, a cooldown per theme and kind, an optional watchlist, and quiet hours in KST
 * (an urgent risk alert still goes). Research: only events earn AI calls (never a timer), each theme and role is looked at
 * once per cooldown, and the day's AI calls stay inside the budget the free and subscription quotas allow. Plain Java.
 */
public final class Events {
    private Events() {}

    public record Event(String kind, String theme, int day, double score, String title, String detail, String key, boolean risk) {
        public JSONObject toJson() {
            return ThemeMath.Jsonish.obj("kind", kind, "theme", theme, "day", day, "score", Bars.num(score), "title", title, "detail", detail,
                    "key", key, "risk", risk);
        }
        public static Event fromJson(JSONObject o) {
            return new Event(o.optString("kind"), o.optString("theme"), o.optInt("day"), o.optDouble("score", Double.NaN), o.optString("title"),
                    o.optString("detail"), o.optString("key"), o.optBoolean("risk"));
        }
    }

    /** Alert settings (user-set; these are the defaults). */
    public record Settings(double minScore, long cooldownMs, boolean watchOnly, Set<String> watch, int quietFrom, int quietTo, boolean enabled) {
        public static Settings standard() { return new Settings(60, 12 * 3_600_000L, false, Set.of(), 23, 7, true); }
        public static Settings of(JSONObject o) {
            Settings d = standard();
            if (o == null) return d;
            Set<String> w = new HashSet<>();
            JSONArray a = o.optJSONArray("watch");
            if (a != null) for (int i = 0; i < a.length(); i++) w.add(a.optString(i));
            return new Settings(o.optDouble("min_score", d.minScore()), (long) (o.optDouble("cooldown_hours", 12) * 3_600_000L),
                    o.optBoolean("watch_only", false), w, o.optInt("quiet_from", d.quietFrom()), o.optInt("quiet_to", d.quietTo()),
                    o.optBoolean("enabled", true));
        }
        public JSONObject toJson() {
            return ThemeMath.Jsonish.obj("min_score", minScore, "cooldown_hours", cooldownMs / 3_600_000.0, "watch_only", watchOnly,
                    "watch", new JSONArray(watch), "quiet_from", quietFrom, "quiet_to", quietTo, "enabled", enabled);
        }
    }

    /** The events that become alerts now, in order of score; `sent` are the alerts sent before (rows with key, kind, theme, at). */
    public static List<Event> alerts(List<Event> events, List<JSONObject> sent, Settings s, long now) {
        List<Event> out = new ArrayList<>();
        if (!s.enabled()) return out;
        Set<String> keys = new HashSet<>();
        Map<String, Long> last = new LinkedHashMap<>();
        for (JSONObject r : sent) {
            keys.add(r.optString("key"));
            String k = r.optString("theme") + "|" + r.optString("kind");
            last.merge(k, r.optLong("at"), Math::max);
        }
        boolean quiet = quiet(now, s.quietFrom(), s.quietTo());
        List<Event> sorted = new ArrayList<>(events);
        sorted.sort(Comparator.comparingDouble((Event e) -> Bars.good(e.score()) ? -e.score() : 0));
        for (Event e : sorted) {
            if (keys.contains(e.key())) continue;
            if (s.watchOnly() && !s.watch().contains(e.theme())) continue;
            if (!e.risk() && !(Bars.good(e.score()) && e.score() >= s.minScore())) continue;
            if (quiet && !e.risk()) continue;
            Long at = last.get(e.theme() + "|" + e.kind());
            if (at != null && now - at < s.cooldownMs()) continue;
            out.add(e);
            keys.add(e.key());
            last.put(e.theme() + "|" + e.kind(), now);
        }
        return out;
    }
    static boolean quiet(long now, int from, int to) {
        int h = Instant.ofEpochMilli(now).atZone(MarketClock.KST).getHour();
        if (from == to) return false;
        return from < to ? h >= from && h < to : h >= from || h < to;
    }

    // ---- research ----

    /** One AI look: a role, the themes, why, and a key that makes it once per cooldown. */
    public record Ask(String role, List<String> themes, String why, String key) {
        public JSONObject toJson() { return ThemeMath.Jsonish.obj("role", role, "themes", new JSONArray(themes), "why", why, "key", key); }
    }

    /** Which roles look at an event, in the order they matter. */
    static List<String> rolesFor(Event e) {
        return switch (e.kind()) {
            case "ignition", "early_flow", "emerging", "reactivated" -> List.of("corporate", "policy", "technology", "social", "redteam");
            case "spread", "leading" -> List.of("corporate", "social", "redteam");
            case "overheated", "distribution", "decline" -> List.of("redteam", "corporate");
            case "unthemed", "narrative", "early" -> List.of("discovery", "corporate");
            case "daily" -> List.of("macro", "strategist");
            case "weekly" -> List.of("discovery", "technology", "policy");
            default -> List.of("corporate");
        };
    }

    /**
     * The AI looks this run earns: events by score, roles per event, each (role, theme) once per cooldown (`done` are earlier
     * runs with role, themes, at), and no more than `budget` in total (what the day's free and subscription quotas leave).
     */
    public static List<Ask> research(List<Event> events, List<JSONObject> done, long now, long cooldownMs, int budget) {
        List<Ask> out = new ArrayList<>();
        if (budget <= 0) return out;
        // When each (role, theme) may be asked again: a look that answered (the radar's or the user's) waits out the cooldown; a
        // failed one (a timeout, a full quota) only RETRY_MS, unless it failed MAX_FAILS times today (then not again today). A
        // failure kept it waiting the whole cooldown before.
        Map<String, Long> last = new LinkedHashMap<>();
        Map<String, Integer> failsToday = new LinkedHashMap<>();
        LocalDate today = Instant.ofEpochMilli(now).atZone(MarketClock.KST).toLocalDate();
        for (JSONObject r : done) {
            JSONArray th = r.optJSONArray("themes");
            if (th == null) continue;
            boolean failed = r.has("ok") && !r.optBoolean("ok");
            long at = r.optLong("at");
            for (int i = 0; i < th.length(); i++) {
                String k = r.optString("role") + "|" + th.optString(i);
                if (failed && Instant.ofEpochMilli(at).atZone(MarketClock.KST).toLocalDate().equals(today)) failsToday.merge(k, 1, Integer::sum);
                last.merge(k, failed ? at - Math.max(0, cooldownMs - Math.min(cooldownMs, RETRY_MS)) : at, Math::max);
            }
        }
        for (Map.Entry<String, Integer> e : failsToday.entrySet()) if (e.getValue() >= MAX_FAILS) last.merge(e.getKey(), now, Math::max);
        List<Event> sorted = new ArrayList<>(events);
        sorted.sort(Comparator.comparingDouble((Event e) -> e.risk() ? -1000 : Bars.good(e.score()) ? -e.score() : 0));
        for (Event e : sorted) {
            for (String role : rolesFor(e)) {
                if (out.size() >= budget) return out;
                String k = role + "|" + e.theme();
                Long at = last.get(k);
                if (at != null && now - at < cooldownMs) continue;
                last.put(k, now);
                out.add(new Ask(role, List.of(e.theme()), e.detail() == null || e.detail().isBlank() ? e.title() : e.title() + " — " + e.detail(), "a_" + role + "_" + e.theme() + "_" + (now / Math.max(1, cooldownMs))));
            }
        }
        return out;
    }

    /** A failed look at a (role, theme) is tried again after this long, not after the whole cooldown. */
    public static final long RETRY_MS = 2 * 3_600_000L;
    /** After this many failures of one (role, theme) in a day (KST) it is not tried again that day. */
    public static final int MAX_FAILS = 3;
    /** A look the user asked for (a theme's 'AI 조사'): its key starts so, and it is outside the day's budget. */
    public static final String USER_KEY = "u_";
    public static boolean asked(JSONObject run) { return run.optString("key").startsWith(USER_KEY); }

    /**
     * The day's AI budget: what is left of the calls allowed per day after the radar's own made today (KST). The looks the user
     * asked for are outside it (they counted before, so a few taps took the day's automatic looks); a failed call still counts,
     * since it may have used the quota (an answer in the wrong form did).
     */
    public static int budgetLeft(int perDay, List<JSONObject> done, long now) {
        return Math.max(0, perDay - today(done, now, false));
    }
    /** Rows of a log made today (KST): the radar's own (user false) or the ones the user asked for (user true). */
    static int today(List<JSONObject> rows, long now, boolean user) {
        LocalDate today = Instant.ofEpochMilli(now).atZone(MarketClock.KST).toLocalDate();
        int n = 0;
        for (JSONObject r : rows) {
            boolean mine = r.has("user") ? r.optBoolean("user") : asked(r);
            if (mine == user && Instant.ofEpochMilli(r.optLong("at")).atZone(MarketClock.KST).toLocalDate().equals(today)) n++;
        }
        return n;
    }
    /**
     * The model calls left today (agent_calls.jsonl): one look may call up to three models when one fails or answers out of form,
     * so the looks per day (budgetLeft) say how many questions, and this how many requests the quotas actually took.
     */
    public static int callsLeft(int perDay, List<JSONObject> calls, long now) { return Math.max(0, perDay - today(calls, now, false)); }
    /** The looks the user may still ask for today (테마 상세의 'AI 조사', 환승 분석): their own count, apart from the radar's. */
    public static int userLeft(int perDay, List<JSONObject> runs, long now) { return Math.max(0, perDay - today(runs, now, true)); }
    /** Defaults: looks the radar starts a day, model calls it may make for them, looks the user may ask for. */
    public static final int LOOKS_PER_DAY = 16, CALLS_PER_DAY = 40, USER_PER_DAY = 12;
}
