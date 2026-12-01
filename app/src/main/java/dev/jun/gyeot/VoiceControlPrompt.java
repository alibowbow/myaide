package dev.jun.gyeot;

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

    /** The rules, made once. */
    static String rules() {
        String r = rules;
        if (r == null) rules = r = VoiceControl.rules(toolLines());
        return r;
    }
    /** This mode's tools (VoiceControl.TOOLS) as lines, in BuddyTools' order. */
    static String toolLines() {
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
                args.append(p.optString("description"));
            }
            out.append("- ").append(name).append('(').append(args).append("): ").append(f.optString("description")).append('\n');
        }
        return out.append("(* 표시는 꼭 넣는 값)").toString();
    }
}
