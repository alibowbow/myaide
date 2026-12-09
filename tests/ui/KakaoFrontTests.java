package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.PowerManager;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.List;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityWindowInfo;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 준: "톡버튼이 안 사라지게 해줘", "캡쳐하려고 하면 사라지고 우측 갤럭시폴드 패널당기면 사라지고". Android lists a screenshot's toolbar and
 * the Edge panel as application windows, and the desk took the focused one for the app in front: its handle went while
 * KakaoTalk was still the screen. Now those pass (KakaoFront); another app in front still takes it away. KakaoTalk on its half
 * of a split screen keeps it whichever half has the focus (준의 녹화, "톡이 사라져 자꾸").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class KakaoFrontTests {
    private final Supplier<String> front = PhoneService.fronts;
    @After public void back() { PhoneService.fronts = front; }

    private static AccessibilityWindowInfo window(AccessibilityNodeInfo root, boolean focused, Rect bounds) {
        var w = AccessibilityWindowInfo.obtain();
        ShadowAccessibilityWindowInfo s = Shadow.extract(w);
        s.setType(AccessibilityWindowInfo.TYPE_APPLICATION); s.setRoot(root); s.setFocused(focused); s.setActive(focused); s.setBoundsInScreen(bounds);
        return w;
    }
    /** One of the phone's own windows (the Edge panel, the status bar, the notification shade): TYPE_SYSTEM. */
    private static AccessibilityWindowInfo system(String pkg, boolean focused, Rect bounds) {
        var w = window(app(pkg), focused, bounds);
        ((ShadowAccessibilityWindowInfo) Shadow.extract(w)).setType(AccessibilityWindowInfo.TYPE_SYSTEM);
        return w;
    }
    private static AccessibilityNodeInfo app(String pkg) {
        var n = AccessibilityNodeInfo.obtain(); n.setPackageName(pkg); n.setBoundsInScreen(new Rect(0, 0, 800, 1000)); return n;
    }
    private static AccessibilityWindowInfo kakao() { return kakao(new Rect(0, 0, 800, 1000)); }
    private static AccessibilityWindowInfo kakao(Rect bounds) {
        var root = KakaoPhotoTests.room(); ReflectionHelpers.setField(root, "mWindowId", 7);
        return window(root, false, bounds);
    }

    @Test public void theHandleStaysUnderAScreenshotOrTheEdgePanel() {
        PhoneService service = Robolectric.buildService(PhoneService.class).create().get();
        shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean old = store.settings.getBoolean(KakaoDesk.KEY, false);
        KakaoDesk desk = new KakaoDesk(service, store);
        KakaoDeskLog log = new KakaoDeskLog(service);
        PhoneService.fronts = () -> "com.samsung.android.app.smartcapture";
        try {
            log.clear();
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).commit();
            shadowOf(service).setWindows(List.of(kakao()));
            desk.refresh();
            View chip = ReflectionHelpers.getField(desk, "handle");
            assertNotNull("KakaoTalk in front: the handle", chip);

            // A screenshot: Samsung's toolbar comes up focused at the bottom, its capture layer over the whole screen.
            shadowOf(service).setWindows(List.of(window(app("com.samsung.android.app.smartcapture"), true, new Rect(0, 0, 800, 1000)),
                window(app("com.samsung.android.app.smartcapture"), false, new Rect(0, 900, 800, 1000)), kakao()));
            desk.refresh();
            assertSame("the handle stays through a screenshot", chip, ReflectionHelpers.getField(desk, "handle"));

            // The desk open, and the Edge panel pulled from the right (its touch catcher focused over the screen).
            chip.performClick();
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(panel);
            shadowOf(service).setWindows(List.of(window(app("com.samsung.android.app.cocktailbarservice"), true, new Rect(0, 0, 800, 1000)),
                window(app("com.samsung.android.app.cocktailbarservice"), false, new Rect(620, 200, 800, 800)), kakao()));
            desk.refresh();
            assertSame("the desk stays open under the Edge panel", panel, ReflectionHelpers.getField(desk, "panel"));
            // A video floating in picture-in-picture, focused.
            var pip = window(app("com.google.android.youtube"), true, new Rect(0, 0, 800, 600));
            ((ShadowAccessibilityWindowInfo) Shadow.extract(pip)).setPictureInPicture(true);
            shadowOf(service).setWindows(List.of(pip, kakao()));
            desk.refresh();
            assertSame("and over a picture-in-picture video", panel, ReflectionHelpers.getField(desk, "panel"));
            // Mid-change, a window whose app cannot be read: what is shown stays.
            shadowOf(service).setWindows(List.of(window(null, true, new Rect(0, 0, 800, 1000)), kakao()));
            desk.refresh();
            assertSame(panel, ReflectionHelpers.getField(desk, "panel"));

            // Another app in front: the desk goes, as before.
            shadowOf(service).setWindows(List.of(window(app("com.example.memo"), true, new Rect(0, 0, 800, 1000)), kakao()));
            desk.refresh();
            assertNull("another app takes it away", ReflectionHelpers.getField(desk, "panel"));
            assertNull(ReflectionHelpers.getField(desk, "handle"));
            // And with nothing shown, an unread window does not bring it back; KakaoTalk in front again does.
            shadowOf(service).setWindows(List.of(window(null, true, new Rect(0, 0, 800, 1000)), kakao()));
            desk.refresh();
            assertNull(ReflectionHelpers.getField(desk, "handle"));
            shadowOf(service).setWindows(List.of(kakao()));
            desk.refresh();
            assertNotNull(ReflectionHelpers.getField(desk, "handle"));
            shadowOf(service).setWindows(List.of(window(app("com.samsung.android.app.smartcapture"), true, new Rect(0, 900, 800, 1000)), kakao()));
            desk.refresh();

            // The log says what came over it, once each, and names no other app.
            String lines = log.lines();
            assertTrue(lines, lines.contains("톡 작업대 · 다른 창이 떠도 그대로 · 앞 창 com.samsung.android.app.smartcapture"));
            assertTrue(lines, lines.contains("톡 작업대 · 다른 창이 떠도 그대로 · 앞 창 com.samsung.android.app.cocktailbarservice"));
            assertTrue(lines, lines.contains("톡 작업대 · 다른 창이 떠도 그대로 · 앞 창 화면 속 화면"));
            assertTrue(lines, lines.contains("톡 작업대 · 카톡이 앞이 아니라 숨김 · 앞 창 다른 앱"));
            assertFalse(lines, lines.contains("com.example.memo"));
            assertEquals(lines, 1, lines.split("앞 창 com.samsung.android.app.smartcapture", -1).length - 1);
            assertFalse(lines, lines.contains(KakaoDeskCore.PKG));
        } finally {
            desk.close(); store.settings.edit().putBoolean(KakaoDesk.KEY, old).commit();
        }
    }

    /**
     * 준의 녹화 (2026-12-09 10:55): KakaoTalk full screen, the Edge panel pulled twice, and the handle went 0.2 s after the panel
     * opened, back 0.4 s after it closed. A window of the phone's own that takes every touch leaves no window under it in the
     * accessibility list: only the phone's windows were listed, and the active one (the panel) was taken for the app in front.
     * Now KakaoTalk, in front just before, stays beneath it; another app in front before does not bring the handle over it.
     */
    @Test public void theHandleStaysWhileThePhonesOwnWindowCoversKakaoTalk() {
        PhoneService service = Robolectric.buildService(PhoneService.class).create().get();
        shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean old = store.settings.getBoolean(KakaoDesk.KEY, false);
        KakaoDesk desk = new KakaoDesk(service, store);
        KakaoDeskLog log = new KakaoDeskLog(service);
        String[] active = {"com.samsung.android.app.cocktailbarservice"};
        PhoneService.fronts = () -> active[0];
        Rect screen = new Rect(0, 0, 800, 1000), bar = new Rect(0, 0, 800, 40);
        var statusBar = system("com.android.systemui", false, bar);
        var edgePanel = system("com.samsung.android.app.cocktailbarservice", true, new Rect(560, 60, 800, 900));
        try {
            log.clear();
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).commit();
            // Covered before anything was seen: nothing to keep, no handle over the panel.
            shadowOf(service).setWindows(List.of(edgePanel, statusBar));
            desk.refresh();
            assertNull("the panel over an unknown app: no handle", ReflectionHelpers.getField(desk, "handle"));

            shadowOf(service).setWindows(List.of(statusBar, kakao()));
            desk.refresh();
            View chip = ReflectionHelpers.getField(desk, "handle");
            assertNotNull("KakaoTalk full screen: the handle", chip);
            // The Edge panel pulled: only the phone's windows are listed, the panel active.
            shadowOf(service).setWindows(List.of(edgePanel, statusBar));
            desk.refresh();
            assertSame("the handle stays under the Edge panel", chip, ReflectionHelpers.getField(desk, "handle"));
            // The panel closed: KakaoTalk listed again, the same handle.
            shadowOf(service).setWindows(List.of(statusBar, kakao()));
            desk.refresh();
            assertSame(chip, ReflectionHelpers.getField(desk, "handle"));
            // The desk open, then the notification shade pulled down over everything.
            chip.performClick();
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(panel);
            active[0] = "com.android.systemui";
            shadowOf(service).setWindows(List.of(system("com.android.systemui", true, screen)));
            desk.refresh();
            assertSame("the desk stays under the notification shade", panel, ReflectionHelpers.getField(desk, "panel"));
            // A fold or a theme changes while it covers (the desk is taken down and set up again): it comes back.
            desk.configurationChanged();
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));
            assertNotNull("set up again under the cover", ReflectionHelpers.getField(desk, "handle"));

            // Another app in front takes it away, and the panel pulled over that app does not bring it back.
            active[0] = "com.example.memo";
            shadowOf(service).setWindows(List.of(statusBar, window(app("com.example.memo"), true, screen), kakao()));
            desk.refresh();
            assertNull("another app takes it away", ReflectionHelpers.getField(desk, "handle"));
            active[0] = "com.samsung.android.app.cocktailbarservice";
            shadowOf(service).setWindows(List.of(edgePanel, statusBar));
            desk.refresh();
            assertNull("the panel over another app: no handle", ReflectionHelpers.getField(desk, "handle"));
            // KakaoTalk in front again: the handle.
            shadowOf(service).setWindows(List.of(statusBar, kakao()));
            desk.refresh();
            assertNotNull(ReflectionHelpers.getField(desk, "handle"));

            // The log says which of the phone's windows covered it, once each.
            String lines = log.lines();
            assertTrue(lines, lines.contains("톡 작업대 · 다른 창이 떠도 그대로 · 휴대폰 창이 덮음 · com.samsung.android.app.cocktailbarservice"));
            assertTrue(lines, lines.contains("톡 작업대 · 다른 창이 떠도 그대로 · 휴대폰 창이 덮음 · com.android.systemui"));
            assertEquals(lines, 1, lines.split("휴대폰 창이 덮음 · com.samsung.android.app.cocktailbarservice", -1).length - 1);
            assertFalse(lines, lines.contains("com.example.memo"));
        } finally {
            desk.close(); store.settings.edit().putBoolean(KakaoDesk.KEY, old).commit();
        }
    }

    /**
     * 준의 녹화 (2026-12-09 10:21, "톡이 사라져 자꾸"): the fold split in two, KakaoTalk on the left half and an exchange's app on
     * the right. The handle went whenever the right half or the Edge panel pulled over it had the focus, and came back when
     * KakaoTalk had it again. KakaoTalk on its half keeps it, and the desk reads KakaoTalk, not the half that is active.
     */
    @Test public void theHandleStaysOnKakaoTalksHalfOfASplitScreen() {
        PhoneService service = Robolectric.buildService(PhoneService.class).create().get();
        shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean old = store.settings.getBoolean(KakaoDesk.KEY, false);
        KakaoDesk desk = new KakaoDesk(service, store);
        KakaoDeskLog log = new KakaoDeskLog(service);
        PhoneService.fronts = () -> "com.binance.dev";
        Rect left = new Rect(0, 0, 396, 1000), right = new Rect(404, 0, 800, 1000);
        try {
            log.clear();
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).commit();
            shadowOf(service).setWindows(List.of(kakao(left), window(app("com.binance.dev"), false, right)));
            desk.refresh();
            View chip = ReflectionHelpers.getField(desk, "handle");
            assertNotNull("KakaoTalk on the left half, focused: the handle", chip);

            // The right half touched: it is focused and active, and listed on top.
            shadowOf(service).setWindows(List.of(window(app("com.binance.dev"), true, right), kakao(left)));
            desk.refresh();
            assertSame("the handle stays while the other half has the focus", chip, ReflectionHelpers.getField(desk, "handle"));
            var read = KakaoChatScreen.root(service);
            assertNotNull(read);
            assertEquals("the desk reads KakaoTalk, not the active half", KakaoDeskCore.PKG, String.valueOf(read.getPackageName()));

            // The Edge panel pulled over the split screen, focused; then the status bar pulled down.
            shadowOf(service).setWindows(List.of(window(app("com.samsung.android.app.cocktailbarservice"), true, new Rect(0, 0, 800, 1000)),
                window(app("com.samsung.android.app.cocktailbarservice"), false, new Rect(620, 200, 800, 800)),
                window(app("com.binance.dev"), false, right), kakao(left)));
            desk.refresh();
            assertSame("and under the Edge panel", chip, ReflectionHelpers.getField(desk, "handle"));
            shadowOf(service).setWindows(List.of(window(app("com.android.systemui"), true, new Rect(0, 0, 800, 60)),
                window(app("com.binance.dev"), false, right), kakao(left)));
            desk.refresh();
            assertSame("and under the status bar", chip, ReflectionHelpers.getField(desk, "handle"));

            // The desk opened while the other half is active stays open.
            chip.performClick();
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(panel);
            shadowOf(service).setWindows(List.of(window(app("com.binance.dev"), true, right), kakao(left)));
            desk.refresh();
            assertSame(panel, ReflectionHelpers.getField(desk, "panel"));

            // The exchange's app over the whole screen: KakaoTalk is not on it any more.
            shadowOf(service).setWindows(List.of(window(app("com.binance.dev"), true, new Rect(0, 0, 800, 1000))));
            desk.refresh();
            assertNull("another app over the whole screen takes it away", ReflectionHelpers.getField(desk, "panel"));
            assertNull(ReflectionHelpers.getField(desk, "handle"));

            String lines = log.lines();
            assertTrue(lines, lines.contains("톡 작업대 · 다른 창이 떠도 그대로 · 나란히 둔 앱에 초점 · 다른 앱"));
            assertTrue(lines, lines.contains("톡 작업대 · 카톡이 앞이 아니라 숨김 · 앞 창 다른 앱"));
            assertEquals(lines, 1, lines.split("나란히 둔 앱에 초점", -1).length - 1);
            assertFalse(lines, lines.contains("com.binance.dev"));
            assertFalse(lines, lines.contains(KakaoDeskCore.PKG));
        } finally {
            desk.close(); store.settings.edit().putBoolean(KakaoDesk.KEY, old).commit();
        }
    }
}
