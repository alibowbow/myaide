package dev.jun.gyeot;

import android.content.Context;
import android.os.PowerManager;
import android.view.View;
import android.view.WindowManager;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.List;
import java.util.function.Supplier;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KakaoDeskTests {
    private static boolean hasDescription(View v, String label) {
        if (label.equals(v.getContentDescription())) return true;
        if (v instanceof android.view.ViewGroup group) for (int i = 0; i < group.getChildCount(); i++)
            if (hasDescription(group.getChildAt(i), label)) return true;
        return false;
    }

    @Test public void panelIsOptInAndOnlyOverKakaoTalk() {
        var controller = Robolectric.buildService(PhoneService.class).create();
        PhoneService service = controller.get();
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean old = store.settings.getBoolean(KakaoDesk.KEY, false);
        Supplier<String> front = PhoneService.fronts;
        KakaoDesk desk = new KakaoDesk(service, store);
        try {
            shadowOf(service).setWindows(List.of());
            shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
            PhoneService.fronts = () -> KakaoDeskCore.PKG;
            store.settings.edit().putBoolean(KakaoDesk.KEY, false).commit();
            desk.refresh();
            assertNull(ReflectionHelpers.getField(desk, "handle"));
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).commit();
            desk.refresh();
            View chip = ReflectionHelpers.getField(desk, "handle");
            assertNotNull("KakaoTalk gets a side handle", chip);
            assertTrue(chip.performClick());
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(panel);
            for (String label : List.of("대화 분석", "외부로 열기", "폰유즈", "매크로"))
                assertTrue("quick menu entry: " + label, hasDescription(panel, label));
            WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) panel.getLayoutParams();
            assertNotEquals("outside touches still reach KakaoTalk", 0, attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            assertNotEquals("notification previews aren't included in screen sharing", 0, attrs.flags & WindowManager.LayoutParams.FLAG_SECURE);
            PhoneService.fronts = () -> "com.example.other";
            desk.refresh();
            assertNull("the panel closes outside Kakao", ReflectionHelpers.getField(desk, "panel"));
            assertNull(ReflectionHelpers.getField(desk, "handle"));
        } finally {
            desk.close(); PhoneService.fronts = front;
            store.settings.edit().putBoolean(KakaoDesk.KEY, old).commit();
            controller.destroy();
        }
    }
}
