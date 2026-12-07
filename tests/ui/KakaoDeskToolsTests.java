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
