package dev.jun.gyeot;

import android.content.Intent;
import android.os.Looper;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 준: "들퍼레 앱 내부 메뉴 세부 기능에 대한 지시 거부": every screen of this app was refused to phone control ("들퍼레 화면은
 * 접근성으로 입력하지 않아요 … app_open_screen …", said aloud over 메타 레이더). Now it is pressed like any app, and only the
 * screens that are the owner's alone hold the guard while shown (SelfGuard): a question this app asks, a key's sheet, 휴대폰
 * 보안 and the 폰 조작 settings page.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class SelfGuardTests {
    // Tests before this one in the same run may leave a screen resumed or a question unanswered: start clean.
    @org.junit.Before public void clean() { SelfGuard.clearForTest(); }
    @After public void tearDown() { SelfGuard.clearForTest(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    /**
     * 2026-12-09 02:37: "보안 설정 점검해 줘" over 휴대폰 보안 went to a phone job, which this screen does not let press, and failed
     * aloud. Its pages open by name for 음성조작 and any agent (FrontAgent.places): no press, nothing changed, the guard held.
     */
    @Test public void securitysPagesOpenByNameWithNoPress() throws Exception {
        ActivityController<PhoneSecurityActivity> security = Robolectric.buildActivity(PhoneSecurityActivity.class).setup(); idle();
        assertEquals("휴대폰 보안 · 보안 설정 점검", FrontAgent.openPlace("보안 설정 점검해 줘.")); idle();
        android.view.View page = security.get().getWindow().getDecorView();
        assertNotNull("the page is open", BuddyGuideTests.withText(page, "보안 설정 점검"));
        assertTrue("the guard still holds", SelfGuard.held());
        assertEquals("휴대폰 보안 · 좀비폰 점검", FrontAgent.openPlace("좀비폰 점검 열어 줘")); idle();
        assertNotNull(BuddyGuideTests.withText(security.get().getWindow().getDecorView(), "좀비폰 점검"));
        assertEquals("a question is not", "", FrontAgent.openPlace("보안 점검이 뭐야?"));
        security.pause(); security.destroy();
    }

    @Test public void onlyTheOwnersScreensHoldTheGuard() throws Exception {
        assertFalse("nothing shown: this app is pressed like any app", SelfGuard.held());

        // 설정 → 폰 조작 holds it while it is in front; another settings page does not.
        ActivityController<MainActivity> main = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "phone")).setup(); idle();
        assertTrue("the 폰 조작 page", SelfGuard.held());
        main.pause(); idle();
        assertFalse("left: released", SelfGuard.held());
        main.destroy();
        ActivityController<MainActivity> other = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "persona")).setup(); idle();
        assertFalse("나에 대해: pressed like any page", SelfGuard.held());
        other.pause(); other.destroy();

        // 휴대폰 보안 while in front.
        ActivityController<PhoneSecurityActivity> security = Robolectric.buildActivity(PhoneSecurityActivity.class).setup(); idle();
        assertTrue("휴대폰 보안", SelfGuard.held());
        security.pause(); idle();
        assertFalse(SelfGuard.held());
        security.destroy();

        // A key's sheet while it is shown.
        ActivityController<MainActivity> host = Robolectric.buildActivity(MainActivity.class).setup(); idle();
        Ui.Sheet sheet = new Ui(host.get()).secretSheet("키", "", "키", 200, "저장", (s, f) -> {});
        sheet.show(); idle();
        assertTrue("a key's sheet", SelfGuard.held());
        sheet.dismiss(); idle();
        assertFalse("closed: released", SelfGuard.held());

        // A question this app asks (보내기/막기): its buttons are the guard itself.
        OwnerAsk.Question q = OwnerAsk.ask(RuntimeEnvironment.getApplication(), "보낼까요?", "본문", "보내기", "막기", MainActivity.class, yes -> {});
        idle();
        assertTrue("a question shown", OwnerAsk.asking() == SelfGuard.held());
        OwnerAsk.cancel(q); idle();
        assertFalse(SelfGuard.held());
        host.pause(); host.destroy();
        assertFalse(SelfGuard.REFUSAL.contains("app_"));
    }
}
