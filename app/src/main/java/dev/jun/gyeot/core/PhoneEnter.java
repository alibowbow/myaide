package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What phone_action press_enter on an element means, decided before the step is judged, so the gate judges and the phone
 * runs the same step. On the drive the voice pressed Enter on a search result's words ("한로로 입춘"), was told only that it
 * was not a field, and lost a spoken round trip before it tapped the result. Now, in order:
 * - the element is a field: Enter there;
 * - a field sits inside it (a search bar's frame): Enter in that field;
 * - a field holds the input focus, or one was just typed into: Enter there;
 * - the element is a search or go key (검색, 찾기, 이동, search, go, 돋보기, or a view id with search in it): a tap on it;
 * - none of these: nothing runs, and the answer names the element and says where to go on.
 * Pure logic over PhoneService's enriched reading (elements with their view id vid).
 */
public final class PhoneEnter {
    private PhoneEnter() {}
    public enum Kind { FIELD, BUTTON, NONE }
    /** The step press_enter becomes: Enter in field id, a tap on button id, or nothing (why says what is on the screen). */
    public record Enter(Kind kind, String id, String why) {}
    /** Labels of a key that runs what was typed (the whole label, case and spaces aside). */
    private static final Set<String> KEYS = Set.of("검색", "검색하기", "찾기", "이동", "돋보기", "search", "go", "검색 버튼", "search button");

    /** focused and edited: the keys in screen of the field holding the input focus and of the field just typed into, or null. */
    public static Enter target(JSONObject screen, String element, String focused, String edited) {
        JSONArray all = screen == null ? null : screen.optJSONArray("elements");
        JSONObject wanted = ScreenMatch.element(all, element == null ? "" : element);
        if (wanted != null && field(wanted)) return new Enter(Kind.FIELD, element, "");
        if (wanted != null) {
            int[] box = Macros.ints(wanted.optJSONArray("bounds"), 4);
            for (int i = 0; all != null && i < all.length(); i++) {
                JSONObject e = all.optJSONObject(i);
                if (e == null || e == wanted || !field(e)) continue;
                int[] inner = Macros.ints(e.optJSONArray("bounds"), 4);
                if (inner[0] >= box[0] && inner[1] >= box[1] && inner[2] <= box[2] && inner[3] <= box[3] && inner[2] > inner[0]) return new Enter(Kind.FIELD, e.optString("id"), "");
            }
        }
        for (String key : new String[]{focused, edited}) {
            JSONObject e = key == null || key.isEmpty() ? null : ScreenMatch.element(all, key);
            if (e != null && field(e)) return new Enter(Kind.FIELD, key, "");
        }
        if (wanted != null && !wanted.optString("flags").contains("disabled") && key(wanted.optString("text"), wanted.optString("desc"), wanted.optString("vid")))
            return new Enter(Kind.BUTTON, element, "");
        if (wanted == null) return new Enter(Kind.NONE, "", "입력 중인 칸이 없어요. 검색이 이미 됐다면 screen_after의 결과를 tap 하고, 검색·보내기 버튼이 보이면 그 버튼을 tap 하세요.");
        String label = !wanted.optString("text").isBlank() ? wanted.optString("text") : wanted.optString("desc");
        return new Enter(Kind.NONE, "", "입력칸이 아니에요: " + element + (label.isBlank() ? "" : " ‘" + DecisionPhone.clip(label, 40) + "’") + "(" + noun(wanted.optString("role")) + "). "
            + "이 화면에 열린 입력칸도 없어요. 검색이 이미 됐다면 screen_after의 결과를 tap 하고, 아니면 검색칸을 tap 해서 연 뒤 다시 하세요.");
    }
    /** A field that takes typing (not a password: Enter never submits one). */
    static boolean field(JSONObject e) {
        String flags = e.optString("flags");
        return ("input".equals(e.optString("role")) || flags.contains("edit")) && !flags.contains("password") && !flags.contains("disabled");
    }
    /** Whether a control with this text, description and view id runs a search or goes to what was typed. */
    public static boolean key(String text, String description, String viewId) {
        String label = clean(text), said = clean(description), id = viewId == null ? "" : viewId.toLowerCase(Locale.ROOT);
        if (KEYS.contains(label) || KEYS.contains(said)) return true;
        String name = id.contains("/") ? id.substring(id.lastIndexOf('/') + 1) : id;
        // A search key's id (search_button, btn_search, search_go_btn), never a search box's or a result row's (search_edit_frame, search_result).
        return name.matches("(btn_?)?search(_?go)?(_?(button|btn|icon|key|submit))?|(btn_?)?go|search_?submit") && !name.equals("search");
    }
    private static String clean(String value) { return value == null ? "" : value.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "); }
    private static String noun(String role) {
        return switch (role == null ? "" : role) { case "button" -> "버튼"; case "item" -> "항목"; case "image" -> "그림"; case "list" -> "목록"; case "switch", "check" -> "스위치"; default -> "글자"; };
    }
}
