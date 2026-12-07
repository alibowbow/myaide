package dev.jun.gyeot;

import dev.jun.gyeot.core.GroqLimits;
import dev.jun.gyeot.core.VoiceControl;
import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 음성조작 모드's rules for its model: core/VoiceControl.rules with this mode's tools written from the phone tools 퍼레 already has
 * (BuddyTools' declarations, the very acts BuddyActs runs), one line each: "- open_app(app*: 앱 이름 …): 휴대폰에 깔린 앱을 연다".
 * Plain Java: tools/voice_control_eval.py sends the same text.
 */
final class VoiceControlPrompt {
    private VoiceControlPrompt() {}
    private static volatile String rules;

    /**
     * The rules, made once: the tools in short lines (toolLines(true)). Every utterance sends them, and Groq's free minute (8,000
     * tokens on GPT OSS) held barely one: the full lines were 4,029 of the rules' 5,515 characters, and a second command within
     * the minute was refused on the phone (준: "반응속도가 느리고").
     */
    static String rules() {
        String r = rules;
        if (r == null) rules = r = fitted();
        return r;
    }
    /**
     * The rules' tokens at most (GroqLimits.tokens, as the minute is counted): with an utterance (about 100) and the answer
     * (600) two commands still fit Groq's free minute of 8,000. 0.4.782's four 자기제어 tools went over it twice (4,185, then
     * 4,041 a request): now a new tool shortens the lines' values, then their descriptions, instead of breaking the minute.
     */
    static final int RULES_MOST = 3_200;
    /** The short lines at SAID and VALUE, made shorter two characters at a time (values first) until the rules fit RULES_MOST. */
    static String fitted() {
        int said = SAID, value = VALUE;
        String r = VoiceControl.rules(toolLines(true, said, value));
        while (GroqLimits.tokens(r) > RULES_MOST && (value > 10 || said > 26)) {
            if (value > 10) value -= 2; else said -= 2;
            r = VoiceControl.rules(toolLines(true, said, value));
        }
        return r;
    }
    /** The rules with the tools' full lines, as before (for the checks' comparison). */
    static String fullRules() { return VoiceControl.rules(toolLines(false)); }
    static String toolLines() { return toolLines(false); }
    /** A tool's description this long at most in the short lines, a value's this long (choices are always all there). */
    static final int SAID = 42, VALUE = 18;
    /**
     * This mode's tools (VoiceControl.TOOLS) as lines, in BuddyTools' order; short: each description to its first sentence
     * (SAID at most) and each value's to VALUE, the choices whole.
     */
    static String toolLines(boolean shortLines) { return toolLines(shortLines, SAID, VALUE); }
    static String toolLines(boolean shortLines, int said, int value) {
        StringBuilder out = new StringBuilder();
        JSONArray all = BuddyTools.TOOLS;
        for (int i = 0; i < all.length(); i++) {
            JSONObject f = all.optJSONObject(i).optJSONObject("function");
            String name = f.optString("name");
            if (!VoiceControl.TOOLS.contains(name)) continue;
            JSONObject params = f.optJSONObject("parameters"), props = params == null ? null : params.optJSONObject("properties");
            JSONArray required = params == null ? null : params.optJSONArray("required");
            StringBuilder args = new StringBuilder();
            if (props != null) for (Iterator<String> keys = props.keys(); keys.hasNext();) {
                String key = keys.next(); JSONObject p = props.optJSONObject(key);
                boolean need = false; for (int j = 0; required != null && j < required.length(); j++) if (key.equals(required.optString(j))) need = true;
                if (args.length() > 0) args.append("; ");
                args.append(key).append(need ? "*" : "").append(": ");
                JSONArray choices = p.optJSONArray("enum");
                if (choices != null && choices.length() <= 24) {
                    StringBuilder c = new StringBuilder(); for (int j = 0; j < choices.length(); j++) { if (j > 0) c.append('|'); c.append(choices.optString(j)); }
                    args.append(c).append(' ');
                } else if (!"string".equals(p.optString("type"))) args.append(p.optString("type")).append(' ');
                args.append(shortLines ? shorten(p.optString("description"), value) : p.optString("description"));
            }
            out.append("- ").append(name).append('(').append(args).append("): ").append(shortLines ? shorten(f.optString("description"), said) : f.optString("description")).append('\n');
        }
        return out.append("(* 표시는 꼭 넣는 값)").toString();
    }
    /** The first sentence of a description, at most most characters (cut at a word, "…" when cut). */
    static String shorten(String text, int most) {
        String t = text == null ? "" : text.strip();
        int end = t.indexOf(". "); if (end > 0) t = t.substring(0, end + 1);
        if (t.length() <= most) return t;
        String cut = t.substring(0, most); int space = cut.lastIndexOf(' ');
        return (space > most / 2 ? cut.substring(0, space) : cut).strip() + "…";
    }
}
