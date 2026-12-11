package dev.jun.gyeot;

import android.content.Context;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.Reasoning;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Antigravity as one of the app's engines (WorkBook.ANTIGRAVITY), beside ChatGPT, Claude, Gemini, Grok and NIM: the
 * official agy CLI in the app's Linux (AntigravityCli), signed in with the user's Antigravity subscription. Its models are
 * agy's own list (agy models: Gemini, Claude and GPT models, the reasoning level in each name), shown as agy names them;
 * the one chosen goes with --model. Answers are text only: agy is asked once per turn, without the app's tools.
 */
final class AntigravityAccount {
    /** The model id that sends no --model: agy's own default. */
    static final String DEFAULT = "agy-default";
    private static final Pattern SAFE = Pattern.compile("[a-z0-9][a-z0-9._-]{1,120}");
    private final Context context; private final SharedPreferences settings; private final Runnable changed;
    AntigravityAccount(Context context, SharedPreferences settings, Runnable changed) { this.context = context; this.settings = settings; this.changed = changed; }
    Context context() { return context; }

    /** Installed and signed in at the last check (설정 → Antigravity · 상태 확인). */
    boolean connected() { return settings.getBoolean("agySignedIn", false) && AntigravityCli.installed(context); }
    /** agy's models as [{id, name}], the default first; the list read at the last check. */
    /**
     * agy's models as the other engines show theirs: one entry per model ({id, name}), its reasoning levels (agy lists them
     * as variants, "Gemini 4 Neon (High)") under 생각 깊이 instead of as models of their own. The id is the variant sent when
     * no level is chosen. "agy 기본 모델" only while agy has listed none.
     */
    JSONArray models() {
        JSONArray out = new JSONArray();
        for (Group g : groups()) out.put(item(g.base(), g.name()));
        if (out.length() == 0) out.put(item(DEFAULT, "agy 기본 모델"));
        return out;
    }
    /** One model of agy's list with its reasoning variants: level (lower case, as agy names it) → the slug agy takes. */
    record Group(String name, java.util.LinkedHashMap<String, String> levels, String plain) {
        /** The slug used for the model itself: its plain one, else the high variant, else the first. */
        String base() { return plain != null ? plain : levels.containsKey("high") ? levels.get("high") : levels.values().iterator().next(); }
        String defaultLevel() { return plain != null || levels.isEmpty() ? "" : levels.containsKey("high") ? "high" : levels.keySet().iterator().next(); }
    }
    private static final Pattern VARIANT = Pattern.compile("^(.*?)\\s*\\(\\s*(none|minimal|low|medium|high|xhigh|max|ultra)\\s*\\)\\s*$", Pattern.CASE_INSENSITIVE);
    /** Models agy still lists that are being retired, left out of every picker (준: "아르곤은 빼줘 곧 없어질 모델이라서"). */
    private static final Pattern RETIRED = Pattern.compile("(?i)\\bargon\\b");
    /** Gemini, Claude, GPT, then agy's own (Orchestrator …): the families together, each in agy's order. */
    private static int family(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        return n.startsWith("gemini") || n.startsWith("gemma") ? 0 : n.startsWith("claude") ? 1 : n.startsWith("gpt") || n.matches("^o\\d.*") ? 2 : 3;
    }
    List<Group> groups() {
        java.util.LinkedHashMap<String, Group> byName = new java.util.LinkedHashMap<>();
        try {
            JSONArray saved = new JSONArray(settings.getString("agyModels", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject o = saved.optJSONObject(i); if (o == null) continue;
                String id = o.optString("id"), name = o.optString("name", id); Matcher v = VARIANT.matcher(name);
                if (RETIRED.matcher(name).find() || RETIRED.matcher(id.replace('-', ' ')).find()) continue;
                String base = v.matches() ? v.group(1).strip() : name.strip(), level = v.matches() ? v.group(2).toLowerCase(java.util.Locale.ROOT) : null;
                Group g = byName.get(base);
                if (g == null) { g = new Group(base, new java.util.LinkedHashMap<>(), level == null ? id : null); byName.put(base, g); }
                else if (level == null && g.plain() == null) { g = new Group(base, g.levels(), id); byName.put(base, g); }
                if (level != null) g.levels().putIfAbsent(level, id);
            }
        } catch (Exception ignored) {}
        List<Group> out = new java.util.ArrayList<>(byName.values());
        out.sort(java.util.Comparator.comparingInt(g -> family(g.name())));
        return out;
    }
    /** The model groups' limits as last read (AntigravityCli.status), and when; none before the first read. */
    List<String> usage() {
        List<String> out = new java.util.ArrayList<>();
        try { JSONArray saved = new JSONArray(settings.getString("agyUsage", "[]")); for (int i = 0; i < saved.length(); i++) out.add(saved.optString(i)); } catch (Exception ignored) {}
        return out;
    }
    long usageAt() { return settings.getLong("agyUsageAt", 0); }
    /** The limits as bars (Claude·GPT 5시간, Gemini 주간 …) as last read; NONE before the first read or when agy showed none. */
    dev.jun.gyeot.core.Limits limits() {
        try { return dev.jun.gyeot.core.Limits.of(new JSONObject(settings.getString("agyLimits", "{}"))); } catch (Exception e) { return dev.jun.gyeot.core.Limits.NONE; }
    }
    /** The model a slug belongs to (a variant's slug finds its model too), or null. */
    Group group(String id) { for (Group g : groups()) if (id.equals(g.plain()) || g.levels().containsValue(id)) return g; return null; }
    String model() { String m = settings.getString("agyModel", ""); Group g = group(m); return g != null ? g.base() : models().optJSONObject(0).optString("id", DEFAULT); }
    void model(String id) { Group g = group(id); settings.edit().putString("agyModel", g == null ? DEFAULT : g.base()).apply(); changed.run(); }
    boolean listed(String id) { return DEFAULT.equals(id) || group(id) != null; }
    String label(String id) { Group g = group(id); return g != null ? g.name() : DEFAULT.equals(id) ? "agy 기본 모델" : id; }
    /** 생각 깊이 as the other engines offer it: the model's own variants (or, for a model without them, --effort's levels). */
    Reasoning.Profile profile(String model) {
        Group g = group(model == null ? "" : model);
        if (g != null && !g.levels().isEmpty()) return Reasoning.Profile.of(new java.util.ArrayList<>(g.levels().keySet()), g.defaultLevel());
        List<String> levels = new java.util.ArrayList<>();
        try { JSONArray saved = new JSONArray(settings.getString("agyEfforts", "[]")); for (int i = 0; i < saved.length(); i++) levels.add(saved.optString(i)); } catch (Exception ignored) {}
        return Reasoning.Profile.of(levels, "");
    }
    /** The slug agy is asked for: the model's variant for the chosen level (its default when none is chosen). */
    String slug(String model, String effort) {
        Group g = group(model == null ? "" : model); if (g == null) return model;
        if (g.levels().isEmpty()) return g.base();
        String level = profile(model).resolve(effort == null ? "" : effort);
        return g.levels().getOrDefault(level, g.base());
    }
    /** --effort: only for a model agy lists without variants (a variant's level is in its slug already). */
    String flag(String model, String effort) {
        Group g = group(model == null ? "" : model);
        if (g != null && !g.levels().isEmpty()) return "";
        return profile(model).normalize(effort == null ? "" : effort);
    }
    /** The level chosen in 설정 for agy's own default; a room's own choice (ScopedModels) goes first. */
    String effort(String model) { String e = settings.getString("agyEffort", ""); return profile(model).normalize(e); }
    private static final Pattern EFFORT_WORDS = Pattern.compile("\\b(none|minimal|low|medium|high|xhigh|max|ultra)\\b");
    private static JSONObject item(String id, String name) { try { return new JSONObject().put("id", id).put("name", name); } catch (Exception e) { return new JSONObject(); } }

    /**
     * Reads agy's state again: signed in or not (and the plan's limits, AntigravityCli.status), and its model list. Blocking:
     * a background thread. The settings page and the model pickers read what it keeps.
     */
    AntigravityCli.Status refresh() {
        AntigravityCli.Status st = AntigravityCli.status(context);
        SharedPreferences.Editor edit = settings.edit();
        // The model groups' limits, kept for 설정 → 사용량 · 남은 한도 (UsageUi), with when they were read.
        if (!st.usage().isEmpty() || !st.limits().empty()) {
            edit.putString("agyUsage", new JSONArray(st.usage()).toString()).putLong("agyUsageAt", System.currentTimeMillis());
            if (st.limits().empty()) edit.remove("agyLimits"); else edit.putString("agyLimits", st.limits().json().toString());
        }
        if (st.signedIn() != null) edit.putBoolean("agySignedIn", st.installed() && st.signedIn());
        if (st.installed() && Boolean.TRUE.equals(st.signedIn())) readModels(edit);
        if (st.installed()) {
            // --effort and the levels agy lists for it, as its help states them.
            try {
                LinuxRuntime.Result h = LinuxRuntime.run(context, AntigravityCli.BINARY + " --help 2>&1 </dev/null", 60_000, AntigravityCli.env());
                JSONArray levels = new JSONArray();
                for (String line : LinuxTerminal.plain(h.output()).split("\n")) {
                    if (!line.contains("--effort")) continue;
                    Matcher m = EFFORT_WORDS.matcher(line.substring(line.indexOf("--effort")));
                    java.util.Set<String> seen = new java.util.LinkedHashSet<>(); while (m.find()) seen.add(m.group(1));
                    for (String level : seen) levels.put(level);
                    break;
                }
                edit.putString("agyEfforts", levels.toString());
            } catch (Exception ignored) {}
        }
        edit.apply(); changed.run();
        return st;
    }

    /**
     * agy models into the list the pickers show (core/AgyModels: one slug a line as newer agy prints them, or a slug and its
     * name). A list not read keeps the one before, and why goes to agyModelsProblem for the settings page, never silently.
     */
    private void readModels(SharedPreferences.Editor edit) {
        try {
            LinuxRuntime.Result r = LinuxRuntime.run(context, AntigravityCli.BINARY + " models </dev/null", 90_000, AntigravityCli.env());
            java.util.LinkedHashMap<String, String> found = r.code() == 0 ? dev.jun.gyeot.core.AgyModels.parse(r.output()) : new java.util.LinkedHashMap<>();
            JSONArray list = new JSONArray();
            for (java.util.Map.Entry<String, String> m : found.entrySet()) if (SAFE.matcher(m.getKey()).matches() && !m.getKey().equals(DEFAULT)) list.put(item(m.getKey(), m.getValue()));
            if (list.length() > 0) edit.putString("agyModels", list.toString()).putLong("agyModelsAt", System.currentTimeMillis()).remove("agyModelsProblem");
            else { String seen = LinuxTerminal.plain(r.output()).strip(); edit.putString("agyModelsProblem", seen.isEmpty() ? "agy models가 아무것도 보여 주지 않았어요" : seen.length() > 240 ? seen.substring(0, 240) + "…" : seen).putLong("agyModelsAt", System.currentTimeMillis()); }
        } catch (Exception failed) { edit.putString("agyModelsProblem", failed.getMessage() == null ? "agy models를 실행하지 못했어요" : failed.getMessage()); }
    }
    /** Why the model list could not be read the last time ("" when it was). */
    String modelsProblem() { return settings.getString("agyModelsProblem", ""); }
    private static volatile boolean readingModels;
    /**
     * The model list again when older than 6 hours (the app came to the front): agy's models change (Opus 5.5, Gemini 4 …) and
     * the list was read only on the settings page before. Off the main thread; one at a time.
     */
    void refreshModelsIfDue() {
        if (readingModels || !connected() || System.currentTimeMillis() - settings.getLong("agyModelsAt", 0) < 6 * 60 * 60_000L) return;
        readingModels = true;
        new Thread(() -> {
            try { SharedPreferences.Editor edit = settings.edit(); readModels(edit); edit.apply(); changed.run(); }
            finally { readingModels = false; }
        }, "agy-models").start();
    }
    /** One answer from agy on the chosen model: the instructions and the input in one message, no tools. Blocking. */
    String ask(String model, String instructions, String input, AtomicReference<Runnable> cancel) throws Exception { return ask(model, "", instructions, input, cancel); }
    /** As above at a depth chosen where it is asked (a screen's own choice, ScopedModels), else the one in 설정. */
    String ask(String model, String effort, String instructions, String input, AtomicReference<Runnable> cancel) throws Exception {
        String prompt = (instructions == null || instructions.isBlank() ? "" : instructions.strip() + "\n\n") + (input == null ? "" : input.strip());
        String depth = effort == null || effort.isBlank() ? effort(model) : effort;
        return AgyRunner.run(context, slug(model, depth), flag(model, depth), "", prompt, null, null, null, null, cancel, 300_000).text();
    }
    /** The model of agy's list whose name is words ("Gemini 4 Hydrogen"), its slug; null when agy has not listed one by it. */
    String named(String words) {
        String want = words.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        for (Group g : groups()) if (g.name().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "").equals(want)) return g.base();
        return null;
    }

    // ── a room's own agy conversation (--conversation), so a turn sends only what is new ──
    /**
     * setup: a digest of what the room's tools told agy when this conversation started (WorkTools.setup: the GitHub repository
     * and permission), "" for one kept before it was recorded; a conversation is continued only on the same (resumes).
     */
    record Session(String id, int sent, String first, String model, String setup) {
        Session(String id, int sent, String first, String model) { this(id, sent, first, model, ""); }
    }
    /** The digest kept for a room's WorkTools.setup(): its text never leaves the phone and the repository's name is not kept twice. */
    static String setupDigest(String setup) {
        if (setup == null || setup.isEmpty()) return "-";
        try { byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(setup.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(); for (int i = 0; i < 8; i++) hex.append(String.format("%02x", d[i])); return hex.toString(); }
        catch (Exception e) { return Integer.toHexString(setup.hashCode()); }
    }
    /**
     * Whether a turn continues kept (only the messages since agy last answered) instead of starting a new conversation with
     * the whole room: the same first message, model and setup, and agy has not read past the room (an edited history).
     * A conversation kept before setup was recorded starts again once, as the room's repository may have changed under it.
     */
    static boolean resumes(Session kept, boolean fresh, String first, String model, String setup, int count) {
        return !fresh && kept != null && kept.first().equals(first) && !kept.id().isEmpty() && kept.model().equals(model)
            && kept.setup().equals(setupDigest(setup)) && kept.sent() > 0 && kept.sent() < count;
    }
    /** The conversation kept for key, or null. */
    Session session(String key) {
        try { JSONObject all = new JSONObject(settings.getString("agySessions", "{}")); JSONObject s = all.optJSONObject(key); if (s == null) return null;
            return new Session(s.optString("id"), s.optInt("sent"), s.optString("first"), s.optString("model"), s.optString("setup")); } catch (Exception e) { return null; }
    }
    synchronized void remember(String key, Session s) {
        try {
            JSONObject all = new JSONObject(settings.getString("agySessions", "{}"));
            if (s == null) all.remove(key); else all.put(key, new JSONObject().put("id", s.id()).put("sent", s.sent()).put("first", s.first()).put("model", s.model()).put("setup", s.setup()).put("at", System.currentTimeMillis()));
            // At most the 60 newest rooms are remembered.
            while (all.length() > 60) { String oldest = null; long at = Long.MAX_VALUE;
                for (java.util.Iterator<String> k = all.keys(); k.hasNext();) { String name = k.next(); long t = all.optJSONObject(name).optLong("at"); if (t < at) { at = t; oldest = name; } }
                all.remove(oldest); }
            settings.edit().putString("agySessions", all.toString()).apply();
        } catch (Exception ignored) {}
    }
}
