package dev.jun.gyeot;

import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.Macros;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class KakaoDeskToolsTests {
    private static final String PKG = KakaoDeskCore.PKG;

    private static Macros.Step tap(String app, String label) {
        var target = new Macros.Target("", label, "", "", "android.widget.TextView", "text", 0, null, null, false, null);
        return Macros.Step.of(Macros.TAP, app, target, 0);
    }

    private static Macros.Macro recorded(Macros.Step... steps) {
        return new Macros.Macro("kakao-test", "카톡 이동", List.of(steps), 1, 0, 0, "");
    }

    @Test public void manuallyChosenStepsSaveAndReplayEveryScrollInOrder() throws Exception {
        var app = org.robolectric.RuntimeEnvironment.getApplication();
        var steps = List.of(KakaoDeskTools.step("위로"), KakaoDeskTools.step("아래로"), KakaoDeskTools.step("뒤로"));
        KakaoDeskTools.save(app, "직접 만든 이동", steps);
        var made = MacroBook.named(app, "직접 만든 이동"); assertNotNull(made);
        assertEquals(steps, made.steps());
        java.util.ArrayList<String> actions = new java.util.ArrayList<>();
        dev.jun.gyeot.core.MacroPlay.Phone phone = new dev.jun.gyeot.core.MacroPlay.Phone() {
            public org.json.JSONObject read() throws Exception { return new org.json.JSONObject().put("ok", true).put("app", PKG); }
            public org.json.JSONObject act(org.json.JSONObject args, String goal) throws Exception {
                actions.add(args.getString("action")); return new org.json.JSONObject().put("ok", true);
            }
            public boolean locked() { return false; } public void check() {} public void sleep(long ms) {} public long now() { return 0; }
        };
        dev.jun.gyeot.core.MacroPlay.steps(made, phone, new dev.jun.gyeot.core.MacroPlay.Hooks(){}, true, "직접 만든 이동", new int[1], 0);
        assertEquals(List.of("scroll_up", "scroll_down", "back"), actions);
    }
    @Test public void stripsTheLeadOpenButNeverReplaysOtherApps() {
        var open = Macros.Step.open(PKG, "카카오톡", 0);
        var step = tap(PKG, "채팅");
        assertTrue(KakaoDeskTools.eligible(recorded(open, step)));
        assertEquals(List.of(step), KakaoDeskTools.controls(recorded(open, step)));
        assertFalse(KakaoDeskTools.eligible(recorded(open)));
        assertFalse(KakaoDeskTools.eligible(recorded(open, tap("com.android.chrome", "탭"))));
        assertFalse(KakaoDeskTools.eligible(recorded(step, open)));
    }

    @Test public void dismissesUnboundOrConsequentialControls() {
        assertFalse(KakaoDeskTools.eligible(recorded(tap(PKG, ""))));
        assertFalse(KakaoDeskTools.eligible(recorded(tap(PKG, "메시지 보내기"))));
        assertFalse(KakaoDeskTools.eligible(recorded(tap(PKG, "확인"))));
        assertFalse(KakaoDeskTools.eligible(recorded(Macros.Step.of(Macros.TYPE, PKG, null, 0))));
    }
}
