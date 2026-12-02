package dev.jun.gyeot;

import android.accessibilityservice.AccessibilityService;
import android.app.Application;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Looper;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.DeviceActions;
import dev.jun.gyeot.core.QuickToggles;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 빠른 설정 다크 모드 (준: "휴대폰 다크모드로 바꾸는게 안돼"), over accessibility trees made like One UI's quick panel: the label
 * under a clickable tile with no words of its own, the state words first, the tile on the panel's second page behind the
 * panel's own scroll view, only the compact row after the first pull, the phone already dark, a tap that did not take, and
 * no tile at all (디스플레이 settings' 라이트 | 다크 instead). The phone's light or dark is a fake that a tap on the tile flips.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
public class QuickToggleTests {
    private static final String UI = "com.android.systemui", SETTINGS = "com.android.settings";
    private static final QuickToggles.Toggle DARK = QuickToggles.of("dark");
    private PhoneService phone;
    /** The phone's own light (false) or dark (true). */
    private final AtomicBoolean dark = new AtomicBoolean(false);

    @Before public void start() throws Exception {
        phone = Robolectric.buildService(PhoneService.class).create().get();
        set("instance", phone);
        QuickSwitch.truth = (c, t) -> "dark".equals(t.id()) ? dark.get() : null;
    }
    @After public void end() throws Exception {
        set("instance", null); QuickSwitch.truth = QuickSwitch::phoneTruth;
        // One run at a time (QuickSwitch.running): a test that failed half way leaves none behind for the next.
        Field running = QuickSwitch.class.getDeclaredField("running"); running.setAccessible(true); running.set(null, null);
        Field waiting = QuickSwitch.class.getDeclaredField("waiting"); waiting.setAccessible(true); ((java.util.Collection<?>) waiting.get(null)).clear();
    }
    private static void set(String name, Object value) throws Exception { Field f = PhoneService.class.getDeclaredField(name); f.setAccessible(true); f.set(null, value); }

    // ── trees ──
    private static AccessibilityNodeInfo node(String pkg, String cls, String text, String desc, Rect box, boolean clickable, boolean visible) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        n.setPackageName(pkg); n.setClassName(cls); n.setBoundsInScreen(box); n.setVisibleToUser(visible); n.setEnabled(true); n.setClickable(clickable);
        if (text != null) n.setText(text);
        if (desc != null) n.setContentDescription(desc);
        return n;
    }
    private static AccessibilityNodeInfo with(AccessibilityNodeInfo parent, AccessibilityNodeInfo... kids) {
        for (AccessibilityNodeInfo k : kids) ((ShadowAccessibilityNodeInfo) shadowOf(parent)).addChild(k);
        return parent;
    }
    private static Rect cell(int page, int i) { int x = page * 1080 + 40 + (i % 4) * 250, y = 560 + (i / 4) * 260; return new Rect(x, y, x + 230, y + 240); }
    /** A One UI tile: a clickable box with no words, its icon, its label and (when given) its state below. */
    private static AccessibilityNodeInfo tile(int page, int i, String label, String state, boolean visible) {
        Rect at = cell(page, i);
        AccessibilityNodeInfo box = node(UI, "android.widget.LinearLayout", null, null, at, true, visible);
        AccessibilityNodeInfo icon = node(UI, "android.widget.ImageView", null, null, new Rect(at.left + 60, at.top + 20, at.left + 170, at.top + 130), false, visible);
        AccessibilityNodeInfo name = node(UI, "android.widget.TextView", label, null, new Rect(at.left, at.top + 140, at.right, at.top + 190), false, visible);
        if (state == null) return with(box, icon, name);
        return with(box, icon, name, node(UI, "android.widget.TextView", state, null, new Rect(at.left, at.top + 190, at.right, at.bottom), false, visible));
    }
    /** A stock tile: clickable, its words in its description. */
    private static AccessibilityNodeInfo described(int page, int i, String desc, boolean visible) {
        return node(UI, "android.widget.Switch", null, desc, cell(page, i), true, visible);
    }
    private static AccessibilityNodeInfo panel(AccessibilityNodeInfo... parts) {
        AccessibilityNodeInfo root = node(UI, "android.widget.FrameLayout", null, null, new Rect(0, 0, 1080, 2340), false, true);
        AccessibilityNodeInfo scroll = node(UI, "android.widget.ScrollView", null, null, new Rect(0, 0, 1080, 2340), false, true);
        scroll.setScrollable(true);
        AccessibilityNodeInfo clock = node(UI, "android.widget.TextView", "12:30", null, new Rect(40, 60, 300, 140), false, true);
        AccessibilityNodeInfo row = with(node(UI, "android.widget.LinearLayout", null, null, new Rect(0, 200, 1080, 480), false, true),
            described(0, 0, "Wi-Fi, 켜짐", true), described(0, 1, "블루투스, 꺼짐", true));
        row.getChild(0).setBoundsInScreen(new Rect(40, 220, 270, 460)); row.getChild(1).setBoundsInScreen(new Rect(290, 220, 520, 460));
        with(scroll, clock, row);
        for (AccessibilityNodeInfo p : parts) with(scroll, p);
        return with(root, scroll);
    }
    private static AccessibilityNodeInfo page(int index, boolean visible, AccessibilityNodeInfo... tiles) {
        return with(node(UI, "android.view.ViewGroup", null, null, new Rect(index * 1080, 540, index * 1080 + 1080, 1400), false, visible), tiles);
    }
    private static AccessibilityNodeInfo pager(AccessibilityNodeInfo... pages) {
        AccessibilityNodeInfo pager = node(UI, "androidx.viewpager.widget.ViewPager", null, null, new Rect(0, 540, 1080, 1400), false, true);
        pager.setScrollable(true);
        return with(pager, pages);
    }
    private void show(AccessibilityNodeInfo root) { shadowOf(phone).setRootInActiveWindow(root); }
    /** A tap on this node flips the phone's light or dark. */
    private void flips(AccessibilityNodeInfo n) {
        ((ShadowAccessibilityNodeInfo) shadowOf(n)).setOnPerformActionListener((action, args) -> { if (action == AccessibilityNodeInfo.ACTION_CLICK) dark.set(!dark.get()); return true; });
    }
    private static boolean clicked(AccessibilityNodeInfo n) { return ((ShadowAccessibilityNodeInfo) shadowOf(n)).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK); }
    private long pulls() { return shadowOf(phone).getGlobalActionsPerformed().stream().filter(a -> a == AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS).count(); }

    /** The switch asked for, run on the main looper (each step lets when change the screen); what it answered. */
    private QuickToggles.Done toggle(Boolean on, Runnable when) {
        AtomicReference<QuickToggles.Done> got = new AtomicReference<>();
        PhoneService.quickToggle(DARK, on, got::set);
        for (int i = 0; i < 400 && got.get() == null; i++) { if (when != null) when.run(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); }
        assertNotNull("it answered", got.get());
        return got.get();
    }

    /** One UI's tile: a clickable box with no words, the label a child TextView. The box is what is tapped. */
    @Test public void theLabelUnderAClickableTileWithNoWordsIsTapped() {
        AccessibilityNodeInfo darkTile = tile(0, 2, "다크 모드", null, true);
        flips(darkTile);
        show(panel(page(0, true, tile(0, 0, "소리", null, true), tile(0, 1, "자동 회전", null, true), darkTile)));
        QuickToggles.Done done = toggle(true, null);
        assertTrue("the box was tapped", clicked(darkTile));
        assertTrue("the phone is dark", dark.get());
        assertTrue("checked and said done: " + done, done.ok() && Boolean.TRUE.equals(done.state()) && "panel".equals(done.route()));
        assertTrue("the panel was put away", shadowOf(phone).getGlobalActionsPerformed().contains(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE));
    }
    /** The words in the order TalkBack reads them, the state first ("꺼짐, 다크 모드"), still name the tile. */
    @Test public void stateWordsFirstStillNameTheTile() {
        AccessibilityNodeInfo darkTile = described(0, 2, "꺼짐, 다크 모드", true);
        flips(darkTile);
        show(panel(page(0, true, described(0, 0, "소리, 켜짐", true), described(0, 1, "자동 회전, 꺼짐", true), darkTile)));
        QuickToggles.Done done = toggle(true, null);
        assertTrue("tapped: " + done, clicked(darkTile) && dark.get() && done.ok());
    }
    /**
     * The tile on the second page of tiles, behind the panel's own scroll view (the first scrollable on the way down): the
     * pager that holds the tiles is the one turned, and the tile tapped once it shows.
     */
    @Test public void theTileOnTheSecondPageIsReached() {
        AccessibilityNodeInfo darkTile = described(1, 0, "다크 모드", false);
        flips(darkTile);
        AccessibilityNodeInfo first = page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), described(0, 2, "손전등", true), described(0, 3, "비행기 탑승 모드", true));
        AccessibilityNodeInfo second = page(1, false, darkTile, described(1, 1, "절전 모드", false));
        AccessibilityNodeInfo tiles = pager(first, second);
        ((ShadowAccessibilityNodeInfo) shadowOf(tiles)).setOnPerformActionListener((action, args) -> {
            if (action != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return false;
            for (AccessibilityNodeInfo p : new AccessibilityNodeInfo[]{first, second}) {
                boolean now = p == second; p.setVisibleToUser(now);
                for (int i = 0; i < p.getChildCount(); i++) { AccessibilityNodeInfo t = p.getChild(i); t.setVisibleToUser(now); Rect r = new Rect(); t.getBoundsInScreen(r); r.offset(-1080, 0); t.setBoundsInScreen(r); }
            }
            return true;
        });
        show(panel(tiles));
        QuickToggles.Done done = toggle(true, null);
        assertTrue("the pager of tiles was turned", ((ShadowAccessibilityNodeInfo) shadowOf(tiles)).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD));
        assertTrue("the tile on page 2 was tapped: " + done, clicked(darkTile) && dark.get() && done.ok());
    }
    /** The first pull shows only the compact row: the panel is pulled open fully, then the tile is found. */
    @Test public void theCompactRowIsExpandedToTheFullPanel() {
        AccessibilityNodeInfo compact = with(node(UI, "android.widget.FrameLayout", null, null, new Rect(0, 0, 1080, 700), false, true),
            described(0, 0, "Wi-Fi, 켜짐", true), described(0, 1, "블루투스", true), described(0, 2, "소리", true), described(0, 3, "자동 회전", true));
        AccessibilityNodeInfo darkTile = described(0, 4, "다크 모드", true);
        flips(darkTile);
        AccessibilityNodeInfo full = panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), described(0, 2, "손전등", true), darkTile));
        show(compact);
        boolean[] opened = {false};
        QuickToggles.Done done = toggle(true, () -> {
            if (!opened[0] && (pulls() >= 2 || !shadowOf(phone).getGesturesDispatched().isEmpty())) { opened[0] = true; show(full); }
        });
        assertTrue("pulled again to open it fully", opened[0]);
        assertTrue("then tapped: " + done, clicked(darkTile) && dark.get() && done.ok());
    }
    /** "다크 모드 켜 줘" on a phone that is already dark: nothing is tapped (a tile without a state would have turned it off). */
    @Test public void anAlreadyDarkPhoneIsNotTurnedLight() {
        dark.set(true);
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        flips(darkTile);
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        QuickToggles.Done done = toggle(true, null);
        assertFalse("not tapped", clicked(darkTile));
        assertTrue("still dark", dark.get());
        assertTrue("said it already was: " + done, done.ok() && "already".equals(done.route()));
    }
    /**
     * A tap that did not take (the phone stayed light) is not called done: it goes on to 디스플레이 settings, and when that
     * screen does not come up either, says what blocked it with the way forward.
     */
    @Test public void aTapThatDidNotTakeIsNotCalledDone() {
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        QuickToggles.Done done = toggle(true, null);
        assertTrue("tapped", clicked(darkTile));
        assertFalse("not called done: " + done, done.ok());
        assertFalse("still light", dark.get());
        assertEquals("the way forward is the display settings", "display", done.fix());
        assertFalse("with why", done.why().isBlank());
    }
    /**
     * A tap that did not take, and the panel gone when it is looked at again (swiped away, or closed by another run): the
     * "finger" tap never goes to where the tile was, into the app now in front (the review: it could press a button there).
     */
    @Test public void noSecondTapWhereTheTileWasOnceThePanelIsGone() {
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        AccessibilityNodeInfo chat = with(node("com.kakao.talk", "android.widget.FrameLayout", null, null, new Rect(0, 0, 1080, 2340), false, true),
            node("com.kakao.talk", "android.widget.Button", "보내기", null, cell(0, 2), true, true));
        ((ShadowAccessibilityNodeInfo) shadowOf(darkTile)).setOnPerformActionListener((action, args) -> { if (action == AccessibilityNodeInfo.ACTION_CLICK) show(chat); return true; });
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        QuickToggles.Done done = toggle(true, null);
        assertTrue("tapped", clicked(darkTile));
        assertTrue("no tap where the tile was: " + shadowOf(phone).getGesturesDispatched().size(), shadowOf(phone).getGesturesDispatched().isEmpty());
        assertFalse("not called done: " + done, done.ok());
    }
    /**
     * The tap brought up a window over the panel (a confirmation): the tile is still there under it, but nothing more is
     * tapped (it would land on the window or its scrim), and what came up is said.
     */
    @Test public void noSecondTapOverAWindowThatCameUp() {
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        AccessibilityNodeInfo again = panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), described(0, 2, "다크 모드", true)),
            with(node(UI, "android.widget.FrameLayout", null, null, new Rect(60, 400, 1020, 1300), false, true),
                node(UI, "android.widget.TextView", "다크 모드를 켤까요?", null, new Rect(100, 450, 980, 520), false, true),
                node(UI, "android.widget.Button", "취소", null, new Rect(100, 600, 500, 700), true, true), node(UI, "android.widget.Button", "켜기", null, new Rect(560, 600, 980, 700), true, true)));
        ((ShadowAccessibilityNodeInfo) shadowOf(darkTile)).setOnPerformActionListener((action, args) -> { if (action == AccessibilityNodeInfo.ACTION_CLICK) show(again); return true; });
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        QuickToggles.Done done = toggle(true, null);
        assertTrue("no tap over the window: " + shadowOf(phone).getGesturesDispatched().size(), shadowOf(phone).getGesturesDispatched().isEmpty());
        assertFalse("not called done: " + done, done.ok());
        assertTrue("says what came up: " + done.why(), done.why().contains("다크 모드를 켤까요?"));
    }
    /** Two asks at once (the voice's call and its repeat, or 퍼레 and the voice): the tile is tapped once, both hear it done. */
    @Test public void twoAsksAtOnceTapTheTileOnce() {
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        flips(darkTile);
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        AtomicReference<QuickToggles.Done> first = new AtomicReference<>(), second = new AtomicReference<>();
        PhoneService.quickToggle(DARK, true, first::set);
        PhoneService.quickToggle(DARK, true, second::set);
        for (int i = 0; i < 400 && (first.get() == null || second.get() == null); i++) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        long taps = ((ShadowAccessibilityNodeInfo) shadowOf(darkTile)).getPerformedActions().stream().filter(a -> a == AccessibilityNodeInfo.ACTION_CLICK).count();
        assertEquals("tapped once (twice turned it light again)", 1, taps);
        assertTrue("dark", dark.get());
        assertTrue("both done: " + first.get() + " / " + second.get(), first.get() != null && first.get().ok() && second.get() != null && second.get().ok());
    }
    /** On, then off at once: the second runs after the first, on what the phone is then (not "already light" while it turns dark). */
    @Test public void aDifferentAskWaitsItsTurn() {
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        flips(darkTile);
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        AtomicReference<QuickToggles.Done> on = new AtomicReference<>(), off = new AtomicReference<>();
        PhoneService.quickToggle(DARK, true, on::set);
        PhoneService.quickToggle(DARK, false, off::set);
        for (int i = 0; i < 400 && (on.get() == null || off.get() == null); i++) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        assertTrue("dark first: " + on.get(), on.get() != null && on.get().ok() && Boolean.TRUE.equals(on.get().state()));
        assertTrue("then light: " + off.get(), off.get() != null && off.get().ok() && Boolean.FALSE.equals(off.get().state()) && "panel".equals(off.get().route()));
        assertFalse("light at the end", dark.get());
    }
    /** The phone turned dark after the switch began (another path, the user): looked at again right before the tap, nothing tapped. */
    @Test public void thePhoneIsLookedAtAgainRightBeforeTheTap() {
        AccessibilityNodeInfo darkTile = described(0, 2, "다크 모드", true);
        flips(darkTile);
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), darkTile)));
        QuickToggles.Done done = toggle(true, () -> dark.set(true));
        assertFalse("not tapped (it would have turned light)", clicked(darkTile));
        assertTrue("still dark", dark.get());
        assertTrue("already so: " + done, done.ok() && "already".equals(done.route()));
    }
    /** No tile anywhere in the panel: 디스플레이 settings opened, 다크 picked there (Samsung's 라이트 | 다크), and back again. */
    @Test public void withNoTileTheDisplaySettingsChoiceIsPicked() {
        show(panel(page(0, true, described(0, 0, "소리", true), described(0, 1, "자동 회전", true), described(0, 2, "손전등", true))));
        AccessibilityNodeInfo light = with(node(SETTINGS, "android.widget.LinearLayout", null, null, new Rect(60, 300, 500, 900), true, true),
            node(SETTINGS, "android.widget.TextView", "라이트", null, new Rect(60, 800, 500, 860), false, true));
        AccessibilityNodeInfo darkChoice = with(node(SETTINGS, "android.widget.LinearLayout", null, null, new Rect(580, 300, 1020, 900), true, true),
            node(SETTINGS, "android.widget.TextView", "다크", null, new Rect(580, 800, 1020, 860), false, true));
        AccessibilityNodeInfo more = with(node(SETTINGS, "android.widget.LinearLayout", null, null, new Rect(0, 940, 1080, 1100), true, true),
            node(SETTINGS, "android.widget.TextView", "다크 모드 설정", null, new Rect(60, 960, 1000, 1040), false, true));
        flips(darkChoice);
        AccessibilityNodeInfo settings = with(node(SETTINGS, "android.widget.FrameLayout", null, null, new Rect(0, 0, 1080, 2340), false, true),
            with(node(SETTINGS, "androidx.recyclerview.widget.RecyclerView", null, null, new Rect(0, 200, 1080, 2340), false, true), light, darkChoice, more));
        Application app = RuntimeEnvironment.getApplication();
        Intent[] opened = {null};
        QuickToggles.Done done = toggle(true, () -> {
            if (opened[0] == null) { Intent i = shadowOf(app).getNextStartedActivity(); if (i != null && Settings.ACTION_DISPLAY_SETTINGS.equals(i.getAction())) { opened[0] = i; show(settings); } }
        });
        assertNotNull("디스플레이 settings opened", opened[0]);
        assertTrue("다크 picked: " + done, clicked(darkChoice) && dark.get());
        assertFalse("not 라이트, not 다크 모드 설정", clicked(light) || clicked(more));
        assertTrue("said where: " + done, done.ok() && "settings".equals(done.route()));
        assertTrue("and back to where the user was", shadowOf(phone).getGlobalActionsPerformed().contains(AccessibilityService.GLOBAL_ACTION_BACK));
    }
    /**
     * The voice assistant's quick_setting answer is the checked result, not "켤게요" before anything was tried: with no tile
     * and no 다크 in the settings, it says it did not and why (off the main thread, as the brains call it).
     */
    @Test public void theRunnerAnswersWithTheCheckedResult() throws Exception {
        show(panel(page(0, true, described(0, 0, "소리", true))));
        AtomicReference<JSONObject> got = new AtomicReference<>();
        Thread asking = new Thread(() -> got.set(DeviceActionRunner.run(RuntimeEnvironment.getApplication(), DeviceActions.quick("dark", true), false)));
        asking.start();
        // The asking thread posts to the main looper in real time: the test's clock moves on only while it waits.
        for (int i = 0; i < 3000 && asking.isAlive(); i++) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(2); }
        asking.join(2000);
        assertNotNull("answered", got.get());
        assertFalse("not done: " + got.get(), got.get().optBoolean("ok"));
        assertTrue("says what blocked it: " + got.get(), got.get().optString("say").contains("다크 모드") && got.get().optString("say").contains("디스플레이"));
        assertFalse("never 켤게요", got.get().optString("say").contains("켤게요"));
    }
    /**
     * 메인 대화 had no phone tool, so "다크 모드로 바꿔 줘" there was answered with where the setting is: now quick_setting is
     * offered when the words ask to switch one, and answers with what the phone shows (here already dark: nothing tapped).
     */
    @Test public void theMainChatSwitchesItToo() throws Exception {
        assertTrue(dev.jun.gyeot.core.QuickToggles.asks("휴대폰 다크모드로 바꿔 줘"));
        QuickWorkTools tools = new QuickWorkTools(RuntimeEnvironment.getApplication());
        assertTrue("offered as quick_setting", tools.supports(DeviceActions.QUICK));
        dark.set(true);
        AccessibilityNodeInfo darkTile = described(0, 0, "다크 모드", true);
        show(panel(page(0, true, darkTile)));
        AtomicReference<JSONObject> got = new AtomicReference<>();
        JSONObject args = new JSONObject().put("setting", "dark").put("on", true);
        Thread asking = new Thread(() -> got.set(tools.run(DeviceActions.QUICK, args)));
        asking.start();
        for (int i = 0; i < 3000 && asking.isAlive(); i++) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(2); }
        asking.join(2000);
        assertNotNull("answered", got.get());
        assertTrue("already so: " + got.get(), got.get().optBoolean("ok") && "already".equals(got.get().optString("outcome")));
        assertEquals("이미 다크 모드예요.", got.get().optString("say"));
        assertFalse("not tapped", clicked(darkTile));
    }
}
