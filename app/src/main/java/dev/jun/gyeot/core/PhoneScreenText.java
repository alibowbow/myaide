package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * What a model is shown of a phone screen reading (PhoneService elements): one short line per element instead of a JSON
 * object, and an older screen as one line of its app and first labels. Only the copy sent to a model changes: the local
 * reading, its element ids and snapshot, and every guard that reads them keep the full structure.
 *
 * A line reads "e3 button @540,212 click | 검색 | desc: 뒤로 | hint: 검색어 | field: search": id, role, the centre in physical
 * pixels, the bounds too for a scrollable element (a swipe needs its extent), flags, then its words. Words are collapsed to
 * one line, so screen text can never start a line of its own.
 */
public final class PhoneScreenText {
    private PhoneScreenText() {}
    /** How a line reads; tool descriptions quote it. */
    public static final String LEGEND = "id role @center_x,center_y [left,top,right,bottom only for scrollable] flags | text | desc: … | hint: … | field: …";
    /** Labels and characters per label an older screen keeps in its one-line digest. */
    static final int DIGEST_LABELS = 8, DIGEST_LABEL_CHARS = 24;
    /** The screen fields an older screen no longer needs: its ids are stale and its picture is gone. */
    private static final String[] OLDER_DROPS = {"elements", "snapshot_id", "unlabeled_regions", "tree_quality", "visual", "screen", "truncated", "learned_tips"};

    /** One element as a line (see the class comment). */
    public static String line(JSONObject e) {
        if (e == null) return "";
        StringBuilder out = new StringBuilder(oneLine(e.optString("id")));
        String role = oneLine(e.optString("role"));
        out.append(' ').append(role.isEmpty() ? "view" : role);
        JSONArray b = e.optJSONArray("bounds");
        String flags = oneLine(e.optString("flags"));
        if (b != null && b.length() == 4) {
            int left = b.optInt(0), top = b.optInt(1), right = b.optInt(2), bottom = b.optInt(3);
            out.append(" @").append((left + right) / 2).append(',').append((top + bottom) / 2);
            if (Set.of(flags.split(",")).contains("scroll")) out.append(" [").append(left).append(',').append(top).append(',').append(right).append(',').append(bottom).append(']');
        }
        if (!flags.isEmpty()) out.append(' ').append(flags);
        String text = oneLine(e.optString("text"));
        if (!text.isEmpty()) out.append(" | ").append(text);
        part(out, "desc", e.optString("desc"));
        part(out, "hint", e.optString("hint"));
        part(out, "field", e.optString("field_kind"));
        return out.toString();
    }
    private static void part(StringBuilder out, String name, String value) {
        String words = oneLine(value);
        if (!words.isEmpty()) out.append(" | ").append(name).append(": ").append(words);
    }
    private static String oneLine(String value) { return value == null ? "" : value.replaceAll("\\s+", " ").strip(); }

    /** Every element as a line, in screen order. */
    public static String lines(JSONArray elements) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; elements != null && i < elements.length(); i++) {
            String line = line(elements.optJSONObject(i));
            if (line.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    /** How many elements a reading has, in either form (an array, or the lines of compact()). */
    public static int count(JSONObject screen) {
        if (screen == null) return 0;
        JSONArray elements = screen.optJSONArray("elements");
        if (elements != null) return elements.length();
        String lines = screen.optString("elements");
        return lines.isBlank() ? 0 : lines.split("\n").length;
    }

    /** The screens a tool result carries: a reading itself, and the reading after an action. */
    private static List<JSONObject> screens(JSONObject result) {
        List<JSONObject> out = new ArrayList<>();
        if (result == null) return out;
        if (result.optJSONArray("elements") != null) out.add(result);
        JSONObject after = result.optJSONObject("screen_after");
        if (after != null && after.optJSONArray("elements") != null) out.add(after);
        return out;
    }
    public static boolean hasScreen(JSONObject result) { return !screens(result).isEmpty(); }
    /** The quality assessment as its level alone ("adequate", "partial" …); the counts behind it are local diagnostics. */
    private static void shortQuality(JSONObject screen) {
        JSONObject quality = screen.optJSONObject("tree_quality");
        if (quality != null) put(screen, "tree_quality", quality.optString("level"));
    }

    /** A copy whose screens carry their elements as lines (one string) and tree_quality as its level, for a JSON-only channel. */
    public static JSONObject compact(JSONObject result) {
        if (result == null) return null;
        JSONObject out = copy(result);
        for (JSONObject screen : screens(out)) {
            shortQuality(screen);
            put(screen, "elements", lines(screen.optJSONArray("elements")));
        }
        return out;
    }

    /**
     * A tool result as text for a channel that takes any text (a Responses function output, a message): the result as JSON
     * without its element arrays, then each screen's lines under a header, so the lines need no JSON escaping.
     */
    public static String text(JSONObject result) {
        if (result == null) return "";
        JSONObject out = copy(result);
        StringBuilder blocks = new StringBuilder();
        for (JSONObject screen : screens(out)) {
            shortQuality(screen);
            JSONArray elements = screen.optJSONArray("elements");
            screen.remove("elements");
            blocks.append("\n\n").append(screen == out ? "elements" : "screen_after elements").append(" (").append(elements.length())
                .append(", one per line: ").append(LEGEND).append("):\n").append(lines(elements));
        }
        return out + blocks.toString();
    }

    /**
     * A copy for a screen older than the ones the model compares: no stale element or snapshot ids and no picture, just an
     * older_screen line naming its app and first labels. What the action did (action_effect) and its status stay.
     */
    public static JSONObject older(JSONObject result) {
        if (result == null) return null;
        JSONObject out = copy(result);
        for (JSONObject screen : screens(out)) {
            String digest = digest(screen);
            for (String field : OLDER_DROPS) screen.remove(field);
            put(screen, "older_screen", digest);
        }
        return out;
    }

    /** One line for an older screen: its app and its first distinct labels, each clipped. */
    public static String digest(JSONObject screen) {
        if (screen == null) return "";
        String app = oneLine(screen.optString("app_label", screen.optString("app")));
        Set<String> labels = new LinkedHashSet<>();
        JSONArray elements = screen.optJSONArray("elements");
        for (int i = 0; elements != null && i < elements.length() && labels.size() < DIGEST_LABELS; i++) {
            JSONObject e = elements.optJSONObject(i);
            if (e == null) continue;
            String label = oneLine(e.optString("text"));
            if (label.isEmpty()) label = oneLine(e.optString("desc"));
            if (label.isEmpty() || label.equals("[비밀번호]")) continue;
            labels.add(clip(label));
        }
        return "[earlier screen: " + (app.isEmpty() ? "?" : app) + (labels.isEmpty() ? "" : " · " + String.join(" | ", labels)) + "]";
    }
    private static String clip(String label) {
        if (label.length() <= DIGEST_LABEL_CHARS) return label;
        int end = DIGEST_LABEL_CHARS;
        if (Character.isHighSurrogate(label.charAt(end - 1))) end--;
        return label.substring(0, end) + "…";
    }

    /**
     * The positions in a phone run's input that carry a screen (an initial observation, a phone_screen result, an action's
     * screen_after), oldest first. parsed holds each such item's screen-bearing value (the observation's screen, the parsed
     * tool output).
     */
    public static List<Integer> screenItems(JSONArray input, java.util.Map<Integer, JSONObject> parsed) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; input != null && i < input.length(); i++) {
            JSONObject item = input.optJSONObject(i);
            if (item == null) continue;
            JSONObject value = PhoneAgent.OBSERVATION.equals(item.optString("type")) ? item.optJSONObject("screen") : PhoneVisualEvidence.parseOutput(item);
            if (value != null && hasScreen(value)) { out.add(i); if (parsed != null) parsed.put(i, value); }
        }
        return out;
    }
    /** How many of the newest screens a model sees in full; older ones become digests. Two, so it can compare before and after. */
    public static final int FULL_SCREENS = 2;
    /**
     * How many older screens stay in full besides those, when the request speaks of what is on them (재귀개선 6라운드: a value
     * read on one screen and used several screens later, in another app or the same one, was lost to the digest's first eight
     * labels: the address 엄마 sent passed on to 가족방, the cart's price written into a note).
     */
    public static final int KEPT_SCREENS = 2;
    /**
     * The input positions whose screens a model sees in full: the newest FULL_SCREENS of them, and the newest KEPT_SCREENS older
     * ones whose words hold a word of the request (the same page read again counts once).
     */
    public static Set<Integer> fullScreens(JSONArray input) {
        java.util.Map<Integer, JSONObject> parsed = new java.util.HashMap<>();
        List<Integer> all = screenItems(input, parsed);
        Set<Integer> out = new java.util.HashSet<>(all.subList(Math.max(0, all.size() - FULL_SCREENS), all.size()));
        Set<String> words = requestWords(input);
        if (words.isEmpty()) return out;
        Set<String> pages = new java.util.HashSet<>();
        for (int k = all.size() - FULL_SCREENS - 1, kept = 0; k >= 0 && kept < KEPT_SCREENS; k--) {
            int i = all.get(k);
            List<JSONObject> shown = screens(parsed.get(i));
            JSONObject screen = shown.isEmpty() ? null : shown.get(shown.size() - 1);
            String said = screenWords(screen);
            if (said.isEmpty() || !pages.add(screen.optString("app") + "|" + digest(screen))) continue;
            for (String w : words) if (said.contains(w)) { out.add(i); kept++; break; }
        }
        return out;
    }
    /** Particles and endings a request's word carries ("가격을", "가족방에"), and words every request has. */
    private static final java.util.regex.Pattern PARTICLE = java.util.regex.Pattern.compile("(으로|에서|한테|에게|까지|부터|이랑|하고|처럼|보다|은|는|이|가|을|를|에|의|로|도|만|과|와)$");
    private static final Set<String> COMMON = Set.of("해줘", "해 줘", "줘", "주세요", "지금", "그거", "이거", "저거", "좀", "다시", "같이", "보내", "열어", "켜", "꺼", "적어", "틀어", "찾아", "해서", "하고");
    /** The words of the user's request (the run's first user message): two letters or more, particles off, lower case. */
    static Set<String> requestWords(JSONArray input) {
        String request = "";
        for (int i = 0; input != null && i < input.length(); i++) {
            JSONObject item = input.optJSONObject(i);
            if (item != null && "user".equals(item.optString("role")) && item.opt("content") instanceof String said) { request = said; break; }
        }
        Set<String> out = new LinkedHashSet<>();
        for (String raw : request.split("[\\s,.!?·'\"‘’“”()\\[\\]]+")) {
            String w = raw.strip();
            for (int n = 0; n < 2 && w.length() > 2; n++) { String less = PARTICLE.matcher(w).replaceFirst(""); if (less.equals(w)) break; w = less; }
            if (w.length() >= 2 && !COMMON.contains(w) && !w.endsWith("줘")) out.add(w.toLowerCase(java.util.Locale.ROOT));
        }
        return out;
    }
    /** A screen's words (text, description, hint of its elements) in one lower-case line. */
    private static String screenWords(JSONObject screen) {
        JSONArray elements = screen == null ? null : screen.optJSONArray("elements");
        StringBuilder out = new StringBuilder();
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject e = elements.optJSONObject(i);
            if (e == null) continue;
            for (String f : new String[]{"text", "desc", "hint"}) { String v = e.optString(f); if (!v.isEmpty() && !"[비밀번호]".equals(v)) out.append(v).append('\n'); }
        }
        return out.toString().toLowerCase(java.util.Locale.ROOT);
    }
}
