package dev.jun.gyeot;

import android.content.Context;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.Blackboard;
import org.json.JSONObject;

/**
 * 상황판's one copy on the phone (core/Blackboard), kept in 퍼레's preferences: written by what happens (a thing 퍼레 did for
 * the user, an app opened from the home screen, the user's words, 퍼레's own words, its needs from the home screen's life) and
 * read by the brains (퍼레와 대화, the voice talk) and the home screen. Small and quick (preferences stay in memory); never
 * the user's secrets: only what 퍼레 said or did and the first words of what the user said.
 */
final class BuddyBlackboard {
    private BuddyBlackboard() {}
    private static final String PREFS = "buddyBoard", KEY = "board";

    private static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    private static synchronized Blackboard read(Context c) { return Blackboard.read(prefs(c).getString(KEY, "")); }
    private static synchronized void change(Context c, java.util.function.Consumer<Blackboard> how) {
        Blackboard b = read(c); how.accept(b); prefs(c).edit().putString(KEY, b.save()).apply();
    }

    /**
     * A thing done, in a few words for 상황판, and what "그거" points to after it ({"", ""} for what tells nothing: a coin, a
     * die, the clock; nothing of a memory 퍼레 was asked to keep, which has its own place).
     */
    static String[] describe(JSONObject act) {
        if (act == null) return new String[]{"", ""};
        String tool = act.optString("tool"), target = "";
        for (String k : new String[]{"query", "destination", "request", "question", "who", "what", "setting", "panel", "name", "app"}) { String v = act.optString(k).strip(); if (!v.isEmpty()) { target = v; break; } }
        String what = switch (tool) {
            case "coin", "dice", "pick", "calculator", "world_time", "count_days", "stopwatch", "remember", "forget", "call_me", "quiet", "more", "nothing", "" -> "";
            case "alarm" -> "알람 " + act.optInt("hour") + ":" + String.format(java.util.Locale.ROOT, "%02d", act.optInt("minute")) + " 맞춤";
            case "timer" -> "타이머 " + length(act.optInt("seconds")) + " 시작";
            case "open_app" -> "앱 열어 줌: " + target;
            case "close_app" -> "앱 꺼 줌" + (target.isEmpty() ? "" : ": " + target);
            case "navigate" -> "길안내: " + target;
            case "map_search" -> "지도에서 찾음: " + target;
            case "play" -> "틀어 줌: " + target;
            case "media" -> "음악 " + act.optString("command");
            case "phone_setting" -> "빠른 설정: " + target + (act.has("on") ? (act.optBoolean("on") ? " 켬" : " 끔") : " 바꿈");
            case "search" -> "검색: " + target;
            case "message", "share", "email", "call" -> "보낼 준비: " + target;
            case "calendar_add" -> "일정 넣음: " + act.optString("title", target);
            default -> BuddyTools.say(act).replaceAll("[!~.]+$", "");
        };
        return new String[]{what == null ? "" : what.strip(), target};
    }
    /** A timer's length as said: 90 → "1분 30초", 45 → "45초", 300 → "5분". */
    static String length(int seconds) {
        int s = Math.max(0, seconds);
        return s < 60 ? s + "초" : (s / 60) + "분" + (s % 60 == 0 ? "" : " " + (s % 60) + "초");
    }
    /** A thing 퍼레 did for the user ("알람 7:00 맞춤"): what happened, and what "그거" points to now. */
    static void did(Context c, String what, String target) {
        long now = System.currentTimeMillis();
        try { change(c, b -> { b.event(what, "act", 2, now); if (target != null && !target.isBlank()) b.refers(target, now); }); } catch (RuntimeException ignored) {}
    }
    /** An app opened from the home screen. */
    static void opened(Context c, String app) {
        long now = System.currentTimeMillis();
        try { change(c, b -> { b.event("앱 열기: " + app, "app", 1, now); b.refers(app, now); }); } catch (RuntimeException ignored) {}
    }
    /** Something that happened to the phone or the user that 퍼레 noticed (a delivery, a notice), weight 1–3. */
    static void noticed(Context c, String what, int weight) {
        long now = System.currentTimeMillis();
        try { change(c, b -> b.event(what, "notice", weight, now)); } catch (RuntimeException ignored) {}
    }
    /** The user's words to 퍼레 (the talk's topic; 퍼레's open question answered). */
    static void heard(Context c, String words) {
        long now = System.currentTimeMillis();
        try { change(c, b -> b.heard(words, now)); } catch (RuntimeException ignored) {}
    }
    /** 퍼레's words (a question waits for its answer). */
    static void said(Context c, String line) {
        long now = System.currentTimeMillis();
        try { change(c, b -> b.said(line, now)); } catch (RuntimeException ignored) {}
    }
    /** 퍼레's needs and mood, from the home screen's life (board.js). */
    static void buddy(Context c, JSONObject needs, String mood) {
        long now = System.currentTimeMillis();
        try { change(c, b -> b.buddy(needs, mood, now)); } catch (RuntimeException ignored) {}
    }
    /**
     * What 퍼레 looks like on the home screen now (board.js boardLooks: {wear: [page keys], toys: [kinds], play: kind}), kept with
     * their names for the brains (core/Blackboard.looks).
     */
    static void looks(Context c, JSONObject o) {
        if (o == null) return;
        java.util.List<String> wear = new java.util.ArrayList<>(), names = new java.util.ArrayList<>(), toys = new java.util.ArrayList<>();
        org.json.JSONArray w = o.optJSONArray("wear"), t = o.optJSONArray("toys");
        for (int i = 0; w != null && i < w.length() && i < 12; i++) {
            String key = w.optString(i); String name = nameOf(BuddyBoard.CLOTHES, key);
            if (name.isEmpty() || wear.contains(key)) continue;
            wear.add(key); names.add(name);
        }
        for (int i = 0; t != null && i < t.length() && i < 12; i++) { String name = nameOf(BuddyBoard.TOYS, t.optString(i)); if (!name.isEmpty() && !toys.contains(name)) toys.add(name); }
        String play = nameOf(BuddyBoard.PLAYS, o.optString("play"));
        long now = System.currentTimeMillis();
        try { change(c, b -> b.looks(wear, names, toys, play, now)); } catch (RuntimeException ignored) {}
    }
    /** A page key's first name in one of BuddyBoard's word lists ("witch" → "마녀 모자"), "" for none (or a key of no name). */
    static String nameOf(java.util.Map<String, String> words, String key) {
        if (key == null || key.isBlank() || "away".equals(key) || "any".equals(key)) return "";
        for (java.util.Map.Entry<String, String> e : words.entrySet()) if (key.equals(e.getValue())) return e.getKey();
        return "";
    }
    /** What 퍼레 looks like now, as fact for the brains ("" when the home screen has not said lately). */
    static String looksLine(Context c) { try { return read(c).looksLine(System.currentTimeMillis()); } catch (RuntimeException e) { return ""; } }
    /** The keys of what 퍼레 wears now; null when not known. */
    static java.util.List<String> worn(Context c) { try { return read(c).worn(System.currentTimeMillis()); } catch (RuntimeException e) { return null; } }
    /** For the brains ("" when nothing matters now). */
    static String words(Context c) { try { return read(c).words(System.currentTimeMillis()); } catch (RuntimeException e) { return ""; } }
    /** For the home screen: the board, and what the user's memories say about them as tags (never their words). */
    static JSONObject forBoard(Context c) {
        JSONObject out;
        try { out = read(c).forBoard(System.currentTimeMillis()); } catch (RuntimeException e) { out = new JSONObject(); }
        try {
            java.util.List<String> texts = new java.util.ArrayList<>();
            for (dev.jun.gyeot.core.BuddyMemory.Entry e : BuddyTalk.memories(c)) if (!e.secret()) texts.add(e.text());
            dev.jun.gyeot.core.Jsons.put(out, "you", new org.json.JSONArray(Blackboard.you(texts)));
        } catch (RuntimeException ignored) {}
        return out;
    }
}
