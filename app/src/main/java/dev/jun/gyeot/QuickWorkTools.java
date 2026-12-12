package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.DeviceActions;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.QuickToggles;
import dev.jun.gyeot.core.ToolSchemas;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 빠른 설정 for the main chat's model (준: "휴대폰 다크모드로 바꾸는게 안돼"; 메인 대화 had no phone tool at all, so "다크 모드로
 * 바꿔 줘" there was answered with where the setting is): quick_setting switches it the way 퍼레 and the voice assistant do
 * (DeviceActionRunner.quick → QuickSwitch) and answers with what the phone shows afterwards. Offered only when the words ask
 * to switch one (QuickToggles.asks). The reply runs off the main thread, so the call waits for the checked result.
 */
final class QuickWorkTools extends WorkTools {
    private final Context context;
    QuickWorkTools(Context context) { this.context = context.getApplicationContext(); }

    @Override JSONArray declarations() {
        JSONArray ids = new JSONArray(); for (String id : QuickToggles.ids()) ids.put(id);
        return ToolSchemas.canonical(arr(obj("name", DeviceActions.QUICK,
            "description", "Switch one of the user's phone quick settings right away (dark mode, power saving 절전 모드, Wi-Fi, Bluetooth, airplane, do not disturb, auto rotate, location, blue light, hotspot, NFC, mobile data). Answer from its result's say; never tell the user to open settings for it.",
            "parameters", obj("type", "object", "required", arr("setting"), "properties", obj(
                "setting", obj("type", "string", "enum", ids),
                "on", obj("type", "boolean", "description", "true on, false off (라이트 모드 is dark off); leave out to switch it over"))))));
    }
    /** The main chat's instruction while it is offered (MainChatEngine). */
    static final String INSTRUCTIONS = " Exception: this conversation also offers quick_setting, which switches the phone's quick settings (다크 모드, 절전 모드 …) itself; when the user asks to switch one, call it at once and answer from its result (never from where the setting is).";

    @Override JSONObject run(String name, Object arguments) {
        try {
            if (!DeviceActions.QUICK.equals(name)) return GitHubFunctions.failure("허용하지 않은 도구예요.");
            JSONObject args = ToolSchemas.arguments(arguments);
            DeviceActions.Action action = DeviceActions.quick(args.optString("setting"), args.has("on") && !args.isNull("on") ? args.optBoolean("on") : null);
            return DeviceActionRunner.quick(context, action, false, "메인 대화 · ");
        } catch (IllegalArgumentException unknown) {
            return GitHubFunctions.failure(unknown.getMessage());
        } catch (Exception e) {
            return GitHubFunctions.failure(e.getMessage() == null ? "빠른 설정을 바꾸지 못했어요." : e.getMessage());
        }
    }
}
