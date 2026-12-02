package dev.jun.gyeot.core;

import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/** Revalidate the actual action target just before dispatch, not unrelated screen text. */
public final class PhoneDispatchGuard {
    private PhoneDispatchGuard() {}
    public static boolean independent(String action) {
        return Set.of("open_app", "open_url", "home", "recents", "notifications", "wait").contains(action);
    }
    /** As below, for a step the gate judged consequential and with no live view to compare. */
    public static JSONObject rebind(JSONObject args, JSONObject before, JSONObject after,
            boolean sameWindow, boolean unchanged) {
        return rebind(args, before, after, sameWindow, unchanged, null, true);
    }
    /**
     * The step bound to the screen as it is now, read again just before it is dispatched. sameNode is the key in after of
     * the very view the step was judged on (PhoneService compares the live nodes), or null; ScreenMatch.resolve finds the
     * element by it first. mutation: the gate judged the step consequential (a send, a submit, a named button). Only then is
     * a changed input refused: a submit must not submit a field changed since it was judged, while a routine tap (a search
     * suggestion, a tab) is not refused because the search box completed a word meanwhile.
     */
    public static JSONObject rebind(JSONObject args, JSONObject before, JSONObject after,
            boolean sameWindow, boolean unchanged, String sameNode, boolean mutation) {
        JSONObject bound = copy(args);
        String action = args.optString("action"), id = args.optString("element");
        if (independent(action)) return bound;
        if (!sameWindow || before == null || after == null)
            throw new IllegalStateException("조작할 앱이나 창이 바뀌었어요. 현재 화면을 다시 확인해 주세요.");
        if (mutation && Set.of("tap", "long_press", "press_enter", "send").contains(action) && inputsChanged(before, after))
            throw new IllegalStateException("입력 내용이나 입력칸이 바뀌었어요. 제출 전에 현재 화면을 다시 확인해 주세요.");
        if (!id.isEmpty() && (PhoneTools.TARGETED.contains(action) || "press_enter".equals(action))) {
            JSONArray previous = before.optJSONArray("elements"), current = after.optJSONArray("elements");
            // Exact unchanged observations also support unlabeled accessibility controls.
            boolean identical = previous != null && current != null && previous.toString().equals(current.toString());
            ScreenMatch.Rebind found = identical ? null : ScreenMatch.resolve(before, id, after, sameNode);
            // A mutation goes only to the very view or the strict match: a control known by its view id alone is not enough to send.
            if (found != null && mutation && "similar".equals(found.how())) found = null;
            String next = identical ? id : found == null ? null : found.to();
            JSONObject target = next == null ? null : ScreenMatch.element(current, next);
            if (target == null || target.optString("flags").contains("password") || target.optString("flags").contains("disabled"))
                throw new IllegalStateException("판단한 대상과 현재 요소가 달라요. 화면을 다시 읽어 주세요.");
            put(bound, "element", next); put(bound, "snapshot_id", after.optString("snapshot_id"));
        } else if (!"back".equals(action) && !unchanged) {
            // Coordinates, implicit focused inputs and Send have no independently bound element.
            throw new IllegalStateException("좌표 또는 입력 대상이 바뀌었어요. 현재 화면을 다시 읽어 주세요.");
        }
        return bound;
    }
    /** Whether an input's text, place or kind differs between two readings (a submit must not submit a changed field). */
    public static boolean inputsChanged(JSONObject before, JSONObject after) {
        return !editableState(before == null ? null : before.optJSONArray("elements")).equals(editableState(after == null ? null : after.optJSONArray("elements")));
    }
    /** Local-only comparison: a stable submit button must not submit a field changed since it was read. */
    private static String editableState(JSONArray elements) {
        JSONArray state = arr();
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject item = elements.optJSONObject(i);
            if (item == null || !("input".equals(item.optString("role")) || item.optString("flags").contains("edit"))) continue;
            state.put(obj("role", item.optString("role"), "desc", item.optString("desc"), "text", item.optString("text"),
                "bounds", item.optJSONArray("bounds"), "password", item.optString("flags").contains("password")));
        }
        return state.toString();
    }
}
