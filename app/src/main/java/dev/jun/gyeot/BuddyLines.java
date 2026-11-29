package dev.jun.gyeot;

import android.content.Context;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.LineFactory;
import org.json.JSONArray;

/**
 * 대사 공장's lines on the phone (core/LineFactory): made at most every two days by Groq's free day as spare work (SpareWork,
 * while the phone charges), those that keep 퍼레's rules kept ("pool|tags|text", the newest 300), and given to the home
 * screen (HtmlWallpaper's data, "madeLines": not "lines", which board.js' older paths say as finished words), where talk.js adds them to its pools after its own check (TALK.add).
 */
final class BuddyLines {
    private BuddyLines() {}
    private static final String PREFS = "buddyLines", KEY = "lines", AT = "madeAt";
    static final long EVERY = 2 * 86_400_000L;
    private static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    /** The lines kept, for the home screen. */
    static JSONArray lines(Context c) { try { return new JSONArray(prefs(c).getString(KEY, "[]")); } catch (Exception e) { return new JSONArray(); } }
    /** New lines, when two days have passed since the last: how many were kept (0 when none or not due). Blocking. */
    static int make(Context c, AppStore store) throws Exception {
        long now = System.currentTimeMillis();
        if (now - prefs(c).getLong(AT, 0) < EVERY) return 0;
        java.util.Set<String> have = have(c);
        String answer = Chores.spare(() -> Chores.run(store, LineFactory.PROMPT, LineFactory.input(new java.util.ArrayList<>(have), LineFactory.AT_ONCE), false, false));
        java.util.List<String> fresh = LineFactory.kept(answer, have);
        prefs(c).edit().putLong(AT, now).putString(KEY, LineFactory.merged(lines(c), fresh).toString()).apply();
        return fresh.size();
    }
    /** The texts 퍼레 already has: those made before, then its preset lines (talk.js, read as text, {t} lines too). */
    static java.util.Set<String> have(Context c) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        JSONArray made = lines(c);
        for (int i = made.length() - 1; i >= 0; i--) { String[] p = made.optString(i).split("\\|", 3); if (p.length == 3) out.add(p[2]); }
        try (java.io.InputStream in = c.getAssets().open("decor/talk.js")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"(?:[a-z0-9:,#-]+\\|)?([^\"|]{3,40})\"").matcher(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            while (m.find()) out.add(m.group(1).strip());
        } catch (Exception unreadable) { /* the made ones alone */ }
        return out;
    }
}
