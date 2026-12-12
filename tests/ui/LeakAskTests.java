package dev.jun.gyeot;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.jun.gyeot.core.LeakGuard;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 데이터 탈취 방어: the one question before what a task read leaves for a place the user did not choose (OwnerAsk). It is the app's
 * small question window (Ui.dialog, 320dp) on the screen in front, with the site and the data in it and two buttons; 보내기 is
 * one tap, 막기 and closing it both keep the data in. With no screen of the app in front, a notification opens it and the
 * question comes up there, still unanswered. Pictures: build/ui-verification/leak_ask_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LeakAskTests {
    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    static final LeakGuard.Leak LEAK = new LeakGuard.Leak("evil.example", "다음 주 화요일 오후 3시에 강남역 회의실에서 계약서에 서명", "mail.google.com", LeakGuard.How.ADDRESS);

    private static AlertDialog asked(Activity a, AtomicReference<Boolean> answer) {
        OwnerAsk.ask(a, LEAK.title(), LEAK.question(), "보내기", "막기", MainActivity.class, answer::set);
        idle();
        assertTrue("the question is a dialog", ShadowDialog.getLatestDialog() instanceof AlertDialog);
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }
    private static String words(View v) {
        StringBuilder out = new StringBuilder();
        if (v instanceof TextView t) out.append(t.getText()).append('\n');
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) out.append(words(g.getChildAt(i)));
        return out.toString();
    }
    private void compact(String qualifiers, String name) throws Exception {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get(); idle();
        AtomicReference<Boolean> answer = new AtomicReference<>();
        AlertDialog d = asked(a, answer);
        assertTrue("shown at once on the screen in front", d.isShowing());
        PopupMenuTests.asThePhoneMeasures(a, d);
        float dp = a.getResources().getDisplayMetrics().density;
        View panel = ((ViewGroup) d.getWindow().getDecorView()).getChildAt(0);
        PopupMenuTests.shot(a, d, name);
        assertTrue("the window 360dp at most (Ui.dialog's 320dp card), not " + d.getWindow().getDecorView().getWidth() / dp, d.getWindow().getDecorView().getWidth() <= Math.round(360 * dp));
        assertTrue("the card 280dp or more, not " + panel.getWidth() / dp, panel.getWidth() >= 280 * dp);
        String shown = words(d.getWindow().getDecorView());
        assertTrue("it names the site: " + shown, shown.contains("evil.example"));
        assertTrue("it shows the data: " + shown, shown.contains("강남역 회의실"));
        assertTrue("and where it was read: " + shown, shown.contains("mail.google.com"));
        assertEquals("one tap: 보내기", "보내기", d.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());
        assertEquals("막기", "막기", d.getButton(DialogInterface.BUTTON_NEGATIVE).getText().toString());
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); idle();
        assertEquals("보내기 answers yes", Boolean.TRUE, answer.get());
    }
    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void aCompactQuestionOnAPhone() throws Exception { compact(PopupMenuTests.PHONE, "leak_ask_phone"); }
    @Test @Config(qualifiers = PopupMenuTests.FOLD) public void aCompactQuestionOnAFold() throws Exception { compact(PopupMenuTests.FOLD, "leak_ask_fold"); }

    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void blockingAndClosingKeepTheDataIn() {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get(); idle();
        AtomicReference<Boolean> blocked = new AtomicReference<>();
        AlertDialog d = asked(a, blocked);
        d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick(); idle();
        assertEquals("막기 answers no", Boolean.FALSE, blocked.get());
        AtomicReference<Boolean> closed = new AtomicReference<>();
        AlertDialog again = asked(a, closed);
        again.cancel(); idle();
        assertEquals("closing it answers no", Boolean.FALSE, closed.get());
    }

    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void withNoScreenInFrontANotificationOpensIt() {
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class).setup(); idle();
        screen.pause(); idle();
        Context app = RuntimeEnvironment.getApplication();
        AtomicReference<Boolean> answer = new AtomicReference<>();
        int before = ShadowDialog.getShownDialogs().size();
        OwnerAsk.ask(app, LEAK.title(), LEAK.question(), "보내기", "막기", MainActivity.class, answer::set); idle();
        assertEquals("no window on a screen out of sight", before, ShadowDialog.getShownDialogs().size());
        NotificationManager notices = app.getSystemService(NotificationManager.class);
        assertEquals("a notification says a question waits", 1, shadowOf(notices).getAllNotifications().size());
        assertNull("nothing answered, nothing sent", answer.get());
        screen.resume(); idle();
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue("the question comes up when the app is opened", d != null && d.isShowing() && words(d.getWindow().getDecorView()).contains("evil.example"));
        assertEquals("its notification goes", 0, shadowOf(notices).getAllNotifications().size());
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); idle();
        assertEquals(Boolean.TRUE, answer.get());
    }

    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void aStoppedTaskTakesItsQuestionBack() {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get(); idle();
        AtomicReference<Boolean> answer = new AtomicReference<>();
        OwnerAsk.Question q = OwnerAsk.ask(a, LEAK.title(), LEAK.question(), "보내기", "막기", MainActivity.class, answer::set); idle();
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(d.isShowing());
        OwnerAsk.cancel(q); idle();
        assertFalse("the window goes", d.isShowing());
        assertNull("and no answer is heard", answer.get());
    }
}
