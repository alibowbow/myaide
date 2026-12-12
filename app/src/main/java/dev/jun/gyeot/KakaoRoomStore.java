package dev.jun.gyeot;

import android.content.Context;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.KakaoAgentCore.SnapMode;
import dev.jun.gyeot.core.KakaoAgentCore.Tone;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Local-only per-room tone profiles, saved insight cards (non-volatile vault),
 * and overlay layout preferences for the upgraded KakaoTalk Agent.
 */
final class KakaoRoomStore {
    private static final String PREFS = "kakao_agent_v2";
    private static final String KEY_TONES = "room_tones";
    private static final String KEY_INSIGHTS = "room_insights";
    private static final String KEY_DOCK_RIGHT = "dock_right";
    private static final String KEY_SNAP = "snap_mode";
    private static final int MAX_INSIGHTS = 24;

    private KakaoRoomStore() {}

    record Insight(String room, String title, String summary, String draft, long at) {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String normalizeRoom(String room) {
        return room == null ? "" : KakaoDeskCore.clean(room, 64);
    }

    static Tone tone(Context context, String room) {
        String key = normalizeRoom(room);
        if (key.isEmpty()) return Tone.AUTO;
        try {
            JSONObject map = new JSONObject(prefs(context).getString(KEY_TONES, "{}"));
            return Tone.fromKey(map.optString(key, ""));
        } catch (Exception ignored) {
            return Tone.AUTO;
        }
    }

    static synchronized void setTone(Context context, String room, Tone tone) {
        String key = normalizeRoom(room);
        if (key.isEmpty()) return;
        try {
            SharedPreferences p = prefs(context);
            JSONObject map = new JSONObject(p.getString(KEY_TONES, "{}"));
            if (tone == null || tone == Tone.AUTO) map.remove(key);
            else map.put(key, tone.name());
            p.edit().putString(KEY_TONES, map.toString()).apply();
        } catch (Exception ignored) { /* keep existing preferences */ }
    }

    static boolean dockRight(Context context) {
        return prefs(context).getBoolean(KEY_DOCK_RIGHT, true);
    }

    static void setDockRight(Context context, boolean right) {
        prefs(context).edit().putBoolean(KEY_DOCK_RIGHT, right).apply();
    }

    static SnapMode snapMode(Context context) {
        return SnapMode.fromKey(prefs(context).getString(KEY_SNAP, SnapMode.FOCUS.name()));
    }

    static void setSnapMode(Context context, SnapMode mode) {
        prefs(context).edit().putString(KEY_SNAP, (mode == null ? SnapMode.FOCUS : mode).name()).apply();
    }

    static synchronized void saveInsight(Context context, String room, String title, String summary, String draft) {
        String cleanSummary = summary == null ? "" : summary.strip();
        String cleanDraft = draft == null ? "" : draft.strip();
        if (cleanSummary.isEmpty() && cleanDraft.isEmpty()) return;
        String safeRoom = normalizeRoom(room);
        String safeTitle = title == null || title.isBlank() ? "대화 정리" : KakaoDeskCore.clean(title, 48);
        List<Insight> existing = allInsights(context);
        List<Insight> next = new ArrayList<>();
        next.add(new Insight(safeRoom, safeTitle, clip(cleanSummary, 1600), clip(cleanDraft, 1200), System.currentTimeMillis()));
        for (Insight item : existing) {
            if (next.size() >= MAX_INSIGHTS) break;
            if (item.room().equals(safeRoom) && item.summary().equals(clip(cleanSummary, 1600))
                    && item.draft().equals(clip(cleanDraft, 1200))) continue;
            next.add(item);
        }
        writeInsights(context, next);
    }

    static List<Insight> insights(Context context, String room) {
        String key = normalizeRoom(room);
        List<Insight> all = allInsights(context);
        if (key.isEmpty()) return all;
        List<Insight> same = new ArrayList<>();
        List<Insight> others = new ArrayList<>();
        for (Insight item : all) {
            if (key.equals(item.room())) same.add(item);
            else others.add(item);
        }
        same.addAll(others);
        return List.copyOf(same);
    }

    static synchronized void clearInsights(Context context) {
        prefs(context).edit().remove(KEY_INSIGHTS).apply();
    }

    private static List<Insight> allInsights(Context context) {
        List<Insight> out = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_INSIGHTS, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) continue;
                out.add(new Insight(
                        o.optString("room", ""),
                        o.optString("title", "대화 정리"),
                        o.optString("summary", ""),
                        o.optString("draft", ""),
                        o.optLong("at", 0L)));
            }
        } catch (Exception ignored) { /* corrupt store resets safely */ }
        return out;
    }

    private static void writeInsights(Context context, List<Insight> items) {
        try {
            JSONArray array = new JSONArray();
            for (Insight item : items) {
                JSONObject o = new JSONObject();
                o.put("room", item.room());
                o.put("title", item.title());
                o.put("summary", item.summary());
                o.put("draft", item.draft());
                o.put("at", item.at());
                array.put(o);
            }
            prefs(context).edit().putString(KEY_INSIGHTS, array.toString()).apply();
        } catch (Exception ignored) { /* skip */ }
    }

    private static String clip(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
