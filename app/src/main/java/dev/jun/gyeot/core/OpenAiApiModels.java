package dev.jun.gyeot.core;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * OpenAI API's model list as the pickers show it (준: "구독에 없는 모델 위주로 gpt api모델 구성하자"): the models the API key's own
 * list (/v1/models, OpenAiProtocol.models) has that the ChatGPT sign-in's list does not come first, in the API list's order;
 * those the plan has too come after, each marked "inPlan" (the same model is free on the plan, so the menu says so instead of
 * leaving it out: the API key runs it with what the plan refuses, code in 작업창's sandbox). A dated snapshot
 * ("gpt-6.1-sol-2026-09-15") is left out when its plain name is there too, so the list is one row per model. With no plan
 * list (ChatGPT not signed in, or not read yet) nothing is "inPlan". Plain Java (tools/OpenAiApiRegression).
 */
public final class OpenAiApiModels {
    private OpenAiApiModels() {}
    private static final Pattern DATED = Pattern.compile("^(.+)-(\\d{4}-\\d{2}-\\d{2}|\\d{4})$");

    /** The API list ordered and marked as above; entries are copies, the lists given are not changed. */
    public static JSONArray ordered(JSONArray api, JSONArray plan) {
        Set<String> ids = new HashSet<>(), inPlan = new HashSet<>();
        for (int i = 0; api != null && i < api.length(); i++) { JSONObject m = api.optJSONObject(i); if (m != null) ids.add(m.optString("id")); }
        for (int i = 0; plan != null && i < plan.length(); i++) { JSONObject m = plan.optJSONObject(i); if (m != null && !m.optString("id").isBlank()) inPlan.add(base(m.optString("id"))); }
        JSONArray only = new JSONArray(), shared = new JSONArray();
        for (int i = 0; api != null && i < api.length(); i++) {
            JSONObject m = api.optJSONObject(i); if (m == null) continue;
            String id = m.optString("id"); if (id.isBlank()) continue;
            java.util.regex.Matcher dated = DATED.matcher(id);
            if (dated.matches() && ids.contains(dated.group(1))) continue;
            JSONObject copy = copy(m);
            if (inPlan.contains(base(id))) { put(copy, "inPlan", true); shared.put(copy); }
            else { copy.remove("inPlan"); only.put(copy); }
        }
        for (int i = 0; i < shared.length(); i++) only.put(shared.opt(i));
        return only;
    }
    /**
     * The groups a menu shows OpenAI API's models under, in this order (준: "분류가 너무 이상해": the menu listed the API-only
     * Healthcare models and o3 first, then every model the plan has too, each marked "구독에도"): the GPT models, the ones made
     * for one kind of work, the o models, anything else.
     */
    public static final java.util.List<String> GROUPS = java.util.List.of("GPT", "전문 모델", "o 시리즈", "그 밖");
    private static final Pattern SPECIAL = Pattern.compile("(?:^|-)(healthcare|medical|codex|search|research|computer|chat|image|audio|realtime|transcribe|tts|embedding|moderation)(?:-|$)");
    /** The group of a model's id: "gpt-6.2-sol" GPT, "gpt-6.2-sol-healthcare" 전문 모델, "o3" o 시리즈, "chatgpt-4o-latest" 그 밖. */
    public static String group(String id) {
        String lower = base(id);
        if (lower.matches("o\\d.*")) return GROUPS.get(2);
        if (lower.startsWith("gpt-") && lower.length() > 4 && Character.isDigit(lower.charAt(4))) return SPECIAL.matcher(lower.substring(4)).find() ? GROUPS.get(1) : GROUPS.get(0);
        return GROUPS.get(3);
    }
    /** The version a model's id names (gpt-6.2-sol 6.2, o4-mini 4), 0 with none. */
    static double version(String id) {
        java.util.regex.Matcher m = Pattern.compile("^(?:gpt-|o)(\\d+(?:\\.\\d+)?)").matcher(base(id));
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }
    /** A list in GROUPS' order, the newest version first within a group, else in the order given; entries are not copied. */
    public static JSONArray grouped(JSONArray list) {
        java.util.List<JSONObject> all = new java.util.ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) { JSONObject m = list.optJSONObject(i); if (m != null) all.add(m); }
        java.util.List<JSONObject> sorted = new java.util.ArrayList<>(all);
        sorted.sort(java.util.Comparator.<JSONObject>comparingInt(m -> GROUPS.indexOf(group(m.optString("id"))))
            .thenComparing(m -> -version(m.optString("id"))).thenComparingInt(all::indexOf));
        JSONArray out = new JSONArray();
        for (JSONObject m : sorted) out.put(m);
        return out;
    }
    /** How many of an ordered list the plan does not have. */
    public static int apiOnly(JSONArray ordered) {
        int n = 0;
        for (int i = 0; ordered != null && i < ordered.length(); i++) { JSONObject m = ordered.optJSONObject(i); if (m != null && !m.optBoolean("inPlan")) n++; }
        return n;
    }
    /** Whether that model of an ordered list is one the plan has too. */
    public static boolean inPlan(JSONArray ordered, String id) {
        for (int i = 0; ordered != null && i < ordered.length(); i++) { JSONObject m = ordered.optJSONObject(i); if (m != null && m.optString("id").equals(id)) return m.optBoolean("inPlan"); }
        return false;
    }
    /** A model id without its date, lower case: the plan's slug and the API's snapshot of one model are one. */
    static String base(String id) {
        String lower = id == null ? "" : id.strip().toLowerCase(Locale.ROOT);
        java.util.regex.Matcher dated = DATED.matcher(lower);
        return dated.matches() ? dated.group(1) : lower;
    }
    /**
     * A readable name for an API model id the list gives no name for: "gpt-6-luna" → "GPT-6 Luna", "gpt-6.1-sol-pro" →
     * "GPT-6.1 Sol Pro", "gpt-6.1-codex-mini" → "GPT-6.1 Codex Mini"; an id of another shape (o4-mini) as it is.
     */
    public static String name(String id) {
        if (id == null || !id.startsWith("gpt-")) return id == null ? "" : id;
        String[] parts = id.substring(4).split("-");
        if (parts.length == 0 || parts[0].isEmpty() || !Character.isDigit(parts[0].charAt(0))) return id;
        StringBuilder b = new StringBuilder("GPT-").append(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i]; if (p.isEmpty()) continue;
            b.append(' ').append(p.matches("\\d.*") ? p : Character.toUpperCase(p.charAt(0)) + p.substring(1));
        }
        return b.toString();
    }
}
