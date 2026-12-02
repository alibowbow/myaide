package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * The AI 브라우저's menu and what it opens (준: "Ai 브라우저 메뉴창이 어지럽게 나열되어 있어 체계적이지 않고 필요없는 메뉴도 있고
 * 거기서 뜨는 팝업메뉴는 쓸데없이 큼직하고 컴팩트하지도 않아"): rows of 42dp in 14.5sp, a card about 300dp wide dropping from its
 * button on a phone (not across the bottom), the page's actions as icons in one row. And the swipe back to 홈 hands over
 * with no transition of the phone's own (준: "슬라이드 전환할때 홈으로 바로 가지않고 다시 깜빡이는 효과가 들어가").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BrowserMenuTests {
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    /**
     * Opened as a new task (the home screen's left page, notifications, 퍼레), the browser is a task of its own, so what is
     * behind it is the home screen and the swipe back can make it see-through over 홈 (not over the app's main screen).
     */
    @Test public void theBrowserIsATaskOfItsOwn() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        android.content.pm.ActivityInfo info = a.getPackageManager().getActivityInfo(new android.content.ComponentName(a, BrowserActivity.class), 0);
        assertEquals("dev.jun.gyeot.browser", info.taskAffinity);
        // Opened from inside the app too it goes there, never on top of the main screen (준: "들퍼레앱 메인으로 못가는 오류": opened
        // from the menu it sat on the app's task, and the 들퍼레 icon brought it back instead of the main screen).
        assertEquals("one browser, in its own task", android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode);
        assertNotEquals("not the main screen's task", a.getPackageManager().getActivityInfo(new android.content.ComponentName(a, MainActivity.class), 0).taskAffinity, info.taskAffinity);
        // So the 들퍼레 icon does not bring that task forward as the app (준: "들퍼레앱이 메인으로 안가져", "왼쪽 ai브라우저 상태로 넘어가"),
        // nor 홈's; the app's own task does, with whatever is on top of it (the browser opened inside the app too).
        android.content.ComponentName browser = new android.content.ComponentName(a, BrowserActivity.class), home = new android.content.ComponentName(a, HomeActivity.class),
            main = new android.content.ComponentName(a, MainActivity.class), lab = new android.content.ComponentName(a, LabActivity.class);
        assertFalse("the left page's browser", LauncherActivity.theApp(a, browser, browser));
        assertFalse("홈", LauncherActivity.theApp(a, home, home));
        assertTrue(LauncherActivity.theApp(a, main, lab));
        assertTrue("the browser opened inside the app", LauncherActivity.theApp(a, main, browser));
    }

    /**
     * The 들퍼레 icon opens the app, never the AI 브라우저 again (준: "들퍼레 앱을 누르면 자꾸 브라우저 클로드가 켜져"): left last from
     * 홈's left page, the browser was reopened by the main screen's "screen left above it" on every tap of the icon.
     */
    @Test public void theIconDoesNotReopenTheBrowser() {
        org.robolectric.android.controller.ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idle();
        while (shadowOf(c.get()).getNextStartedActivity() != null) { /* what the start opened */ }
        AppNavigator.inFront("browser");
        c.newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(c.get(), MainActivity.class));
        shadowOf(Looper.getMainLooper()).idle();
        for (Intent next; (next = shadowOf(c.get()).getNextStartedActivity()) != null; )
            assertNotEquals("the icon reopened the browser", BrowserActivity.class.getName(), next.getComponent() == null ? "" : next.getComponent().getClassName());
        AppNavigator.inFront("");
    }

    /**
     * Who takes a browser task over when its AI reaches a limit (준: "저절로 넘겨받는 작업은 무료나 구독우선으로", "Nim Gpt grok
     * 안티그래비티": a task handed over had run on the Claude API key, about 15 dollars of Sonnet in a day): NIM, GPT, Grok,
     * Antigravity; never the Claude API key or Gemini, which decide only when the user chooses them.
     */
    @Test public void aTaskIsTakenOverByFreeAndSubscriptionAIsOnly() {
        assertArrayEquals(new String[]{"nim", "gpt", "grok", "antigravity"}, BrowserAgent.FALLBACK);
        assertFalse(java.util.Arrays.asList(BrowserAgent.FALLBACK).contains("claude"));
        assertFalse(java.util.Arrays.asList(BrowserAgent.FALLBACK).contains("gemini"));
    }

    @Test public void theSlideHandsOverWithoutThePhonesOwnTransition() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Intent seamless = BrowserActivity.homeIntent(a, true), plain = BrowserActivity.homeIntent(a, false);
        assertEquals(HomeActivity.class.getName(), seamless.getComponent().getClassName());
        assertEquals("홈", seamless.getStringExtra(HomeActivity.PAGE));
        assertTrue("after the slide: no transition of the phone's own", (seamless.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0);
        assertTrue((seamless.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertEquals("without the slide (the user's photo): the phone's own", 0, plain.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    /**
     * The phone plays its own going-home transition anyway (0.4.675's video: the wallpaper, then 홈 fading in): 홈's picture is
     * laid over every window meanwhile and lifted once 홈 is in front and that has run (a set wait: 홈's word that its entering
     * had finished came before the end in 0.4.678's video); never left up; nothing without a window over other apps.
     */
    @Test public void homesPictureCoversThePhonesTransition() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Bitmap picture = Bitmap.createBitmap(60, 120, Bitmap.Config.ARGB_8888);
        Rect at = new Rect(0, 0, 100, 200);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        assertFalse("no window over other apps: nothing", HomeCurtain.cover(a, picture, at));
        assertFalse(HomeCurtain.covering());
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        assertTrue(HomeCurtain.cover(a, picture, at));
        assertTrue(HomeCurtain.covering());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));
        assertTrue("still up while 홈 is not in front", HomeCurtain.covering());
        HomeCurtain.homeShown();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(HomeCurtain.AFTER_HOME_MS - 50));
        assertTrue("up while the phone's transition runs", HomeCurtain.covering());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertFalse("lifted after it", HomeCurtain.covering());
        // The phone's transition runs about 1.2 seconds after 홈 is in front (0.4.677's video): not lifted before it.
        assertTrue("the wait covers it", HomeCurtain.AFTER_HOME_MS >= 1400);
        // 홈 never says it is in front: lifted anyway.
        assertTrue(HomeCurtain.cover(a, picture, at));
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(HomeCurtain.MOST_MS + 400));
        assertFalse("never left over the screen", HomeCurtain.covering());
        assertFalse("no picture: nothing", HomeCurtain.cover(a, null, at));
        // 전환 애니메이션 배율 off (개발자 옵션): the phone plays no transition, so 홈 is not held still under a picture.
        android.provider.Settings.Global.putFloat(a.getContentResolver(), android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 0f);
        assertFalse("nothing to cover", HomeCurtain.cover(a, picture, at));
        assertFalse(HomeCurtain.covering());
        android.provider.Settings.Global.putFloat(a.getContentResolver(), android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
    }

    @Test @Config(qualifiers="w411dp-h891dp-xxhdpi") public void theMenuIsCompact() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Ui ui = new Ui(a); float d = a.getResources().getDisplayMetrics().density;
        Ui.Sheet sheet = ui.selectionSheet("google.com", null);
        LinearLayout quick = ui.row();
        for (int icon : new int[]{R.drawable.ic_nav_forward, R.drawable.ic_heart, R.drawable.ic_share, R.drawable.ic_copy, R.drawable.ic_refresh})
            quick.addView(ui.quietIcon(icon, "icon", () -> {}), new LinearLayout.LayoutParams(0, ui.dp(40), 1));
        sheet.body.addView(quick);
        LinearLayout group = ui.group();
        ui.addRow(group, ui.listRow(R.drawable.ic_pages, Ui.MUTED, "탭 3개", null, null, () -> {}), true);
        ui.addRow(group, ui.listRow(R.drawable.ic_lock, Ui.MUTED, "새 시크릿 탭", null, null, () -> {}), true);
        ui.addRow(group, ui.listRow(R.drawable.ic_browser, Ui.MUTED, "데스크톱 사이트", null, ui.toggle("", false, on -> {}), () -> {}), true);
        LinearLayout zoom = ui.row();
        for (String w : new String[]{"−", "100%", "+"}) { TextView b = ui.pill(w, 0, false, () -> {}); b.setMinHeight(ui.dp(30)); b.setMinimumHeight(ui.dp(30)); b.setHeight(ui.dp(30)); zoom.addView(b, new LinearLayout.LayoutParams(-2, ui.dp(30))); }
        ui.addRow(group, ui.listRow(R.drawable.ic_text, Ui.MUTED, "배율", null, zoom, null), true);
        sheet.body.addView(group);
        BrowserPopup.prepare(ui, sheet, false);
        View row = group.getChildAt(0);
        int width = ui.dp(296);
        sheet.panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ui.dp(800), View.MeasureSpec.AT_MOST));
        sheet.panel.layout(0, 0, sheet.panel.getMeasuredWidth(), sheet.panel.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        assertTrue("a row is 42dp, not 48 " + row.getHeight() / d, row.getHeight() <= Math.round(43 * d));
        TextView title = ((Ui.ListRow) row).parts.title();
        assertEquals("its words 14.5sp", 14.5f, title.getTextSize() / a.getResources().getDisplayMetrics().scaledDensity, .05f);
        assertTrue("the zoom row a row too (44dp) " + group.getChildAt(6).getHeight() / d, group.getChildAt(6).getHeight() <= Math.round(45 * d));
        // A single-line centered word is brought into view before its first drawing (onPreDraw, as on a phone's window).
        for (int i = 0; i < zoom.getChildCount(); i++) ((TextView) zoom.getChildAt(i)).onPreDraw();
        shot(sheet.panel, "browser_menu_compact");

        // On a phone it drops from its button (right edge under it), not across the bottom.
        Rect screen = new Rect(0, 0, ui.dp(411), ui.dp(860)), button = new Rect(ui.dp(365), ui.dp(60), ui.dp(411), ui.dp(106));
        Rect at = BrowserPopup.placement(screen, button, width, sheet.panel.getMeasuredHeight(), true, ui.dp(8));
        assertEquals("under the button", button.bottom + ui.dp(8), at.top);
        assertTrue("its right edge by the button's", Math.abs(at.right - (screen.right - ui.dp(8))) <= 1);
        assertEquals(width, at.width());
    }
}
