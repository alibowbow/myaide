package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Whether a switch a phone run is about to tap is on or off (폰월드 2라운드, 2026-12-04). A macro learned from "다크 모드 켜 줘"
 * tapped 다크 모드 again the next time and turned it off when it was on already, and a phone_batch's last step did the same on a
 * screen the model had not seen. Now a learned tap on a switch keeps the state it left the switch in (Macros.Target.state) and
 * a batch step may say the state it wants (state): a switch already there is left as it is. Pure Java.
 */
public final class SwitchState {
    private SwitchState() {}
    public static final String ON = "on", OFF = "off";

    /**
     * The state of the switch element id is or belongs to on reading: the element itself when it is a switch or check box,
     * else the one switch in its row (a settings row whose switch is its own element, right of the words); "" when none or
     * several are there.
     */
    public static String of(JSONObject reading, String id) {
        JSONArray all = reading == null || id == null ? null : reading.optJSONArray("elements");
        JSONObject self = null;
        for (int i = 0; all != null && i < all.length(); i++) { JSONObject e = all.optJSONObject(i); if (e != null && id.equals(e.optString("id"))) self = e; }
        if (self == null) return "";
        if (toggle(self)) return state(self);
        int[] row = box(self);
        if (row == null) return "";
        JSONObject found = null;
        for (int i = 0; i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            int[] b = e == null || e == self || !toggle(e) ? null : box(e);
            if (b == null) continue;
            int cy = (b[1] + b[3]) / 2;
            if (cy < row[1] || cy > row[3]) continue;
            if (found != null) return "";
            found = e;
        }
        return found == null ? "" : state(found);
    }
    /** The opposite state ("" stays ""): what a tap leaves a switch in. */
    public static String flipped(String state) { return ON.equals(state) ? OFF : OFF.equals(state) ? ON : ""; }
    /** A state as given ("on", "off", "켜기", true …), else "". */
    public static String given(Object value) {
        String v = value == null || value == JSONObject.NULL ? "" : String.valueOf(value).strip().toLowerCase(java.util.Locale.ROOT);
        return switch (v) {
            case "on", "true", "켜기", "켬", "켜짐", "enable", "enabled" -> ON;
            case "off", "false", "끄기", "끔", "꺼짐", "disable", "disabled" -> OFF;
            default -> "";
        };
    }
    private static boolean toggle(JSONObject e) { return "switch".equals(e.optString("role")) || "check".equals(e.optString("role")); }
    private static String state(JSONObject e) {
        for (String flag : e.optString("flags").split(",")) if (flag.strip().equals("checked")) return ON;
        return OFF;
    }
    private static int[] box(JSONObject e) {
        JSONArray b = e.optJSONArray("bounds");
        return b == null || b.length() != 4 ? null : new int[]{b.optInt(0), b.optInt(1), b.optInt(2), b.optInt(3)};
    }
}
