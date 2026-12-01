package dev.jun.gyeot;

import android.app.AlertDialog;
import android.app.Dialog;
import android.view.View;
import android.widget.Button;
import java.io.File;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import static dev.jun.gyeot.MyTubeListTests.*;
import static dev.jun.gyeot.PopupMenuTests.FOLD;
import static dev.jun.gyeot.PopupMenuTests.PHONE;
import static org.junit.Assert.*;

/**
 * 퍼레의 기억 (화면 꾸미기) while the screen's pictures load, as on a phone with a slow network (검토: "퍼레 기억 지우기 / 기억 모두
 * 지우기 waits behind network work, reports success first, and is dropped on leaving the screen"). The pieces' catalogue and
 * their 20 pictures hold the screen's three work threads; the memory sheet, a memory's 지우기 and 기억 모두 지우기 went through
 * the same threads, so the sheet did not open, 지우기 changed nothing, 모두 지웠어요 was said before anything was deleted, and
 * leaving the screen meanwhile (work.shutdownNow) dropped it: 퍼레 kept what the user was told was gone. 기억 모두 지우기 also
 * deleted everything without asking. The pictures are decor_memory_*.png in build/ui-verification.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DecorMemoryTests {
    /** The collection's list kept on the phone, 20 pieces each with a picture from the creator's site (each a request held). */
    static void catalogue() throws Exception {
        StringBuilder cases = new StringBuilder();
        for (int i = 1; i <= 20; i++) {
            String n = String.format("%03d", i);
            if (i > 1) cases.append(',');
            cases.append("{\"id\":\"html-").append(n).append("\",\"number\":\"").append(n).append("\",\"category\":\"art\",\"title\":\"작품 ").append(n)
                .append("\",\"summary\":\"움직이는 그림\",\"demo\":\"https://").append(dev.jun.gyeot.core.HtmlShowcase.HOST).append("/demo/").append(n)
                .append(".html\",\"media\":{\"poster\":\"https://").append(dev.jun.gyeot.core.HtmlShowcase.HOST).append("/posters/").append(n).append(".jpg\"}}");
        }
        File kept = new File(new File(RuntimeEnvironment.getApplication().getFilesDir(), "decor"), "opus.js"); kept.getParentFile().mkdirs();
        java.nio.file.Files.writeString(kept.toPath(), "window.OPUS_HTML_ATLAS = {\"categories\":[{\"id\":\"art\",\"name\":\"애니메이션·아트\"}],\"cases\":[" + cases + "]};");
    }
    /** Three memories, one of them private. */
    static GyeotApp memories() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication(); BuddyTalk.forgetAll(app);
        BuddyTalk.rememberStrong(app, "fact", "사용자는 고양이를 좋아한대요", false); Thread.sleep(3);
        BuddyTalk.rememberStrong(app, "promise", "퍼레가 내일 아침 날씨를 알려 주기로 했어요", false); Thread.sleep(3);
        BuddyTalk.rememberStrong(app, "fact", "사용자는 요즘 이직 고민이 많대요", true);
        assertEquals(3, BuddyTalk.memories(app).size());
        return app;
    }
    static Dialog memorySheet() {
        Dialog d = latest(); assertTrue("the memory sheet, not " + d.getClass().getName(), d instanceof Ui.Sheet);
        assertEquals("퍼레의 기억", ((Ui.Sheet) d).heading.getText().toString());
        return d;
    }

    private void forgettingWhileThePicturesLoad(String name) throws Exception {
        GyeotApp app = memories(); catalogue();
        try (MyTubeListDeleteTests.SlowNetwork net = new MyTubeListDeleteTests.SlowNetwork()) {
            ActivityController<DecorActivity> c = Robolectric.buildActivity(DecorActivity.class).setup(); settle();
            DecorActivity a = c.get(); View decor = a.getWindow().getDecorView();
            assertTrue("the pieces' pictures are loading (the network holds them)", until(() -> net.held.get() >= 3));
            // The sheet at once (no fingerprint on a phone with no screen lock).
            tapText(decor, "퍼레의 기억");
            Dialog sheet = memorySheet(); PopupMenuTests.shot(a, sheet, name);
            assertNotNull("its memories", text(decorOf(sheet), "사용자는 고양이를 좋아한대요"));
            // One memory's 지우기: gone at once, the sheet again without it.
            View row = text(decorOf(sheet), "사용자는 고양이를 좋아한대요"); while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p;
            Button forget = (Button) PopupMenuTests.find(row, v -> v instanceof Button b && "지우기".contentEquals(b.getText()));
            assertNotNull("지우기 on the memory's row", forget); tap(forget);
            assertEquals("gone at once, while the pictures still load", 2, BuddyTalk.memories(app).size());
            assertTrue(BuddyTalk.memories(app).stream().noneMatch(m -> m.text().contains("고양이")));
            Dialog again = memorySheet(); assertNotSame(sheet, again);
            assertNull("not on the sheet", text(decorOf(again), "사용자는 고양이를 좋아한대요"));
            // 기억 모두 지우기: asked once, with what goes.
            tapText(decorOf(again), "기억 모두 지우기");
            Dialog d = latest(); assertTrue("asked once (Ui.dialog), not " + d.getClass().getName(), d instanceof AlertDialog);
            AlertDialog ask = (AlertDialog) d; PopupMenuTests.asThePhoneMeasures(a, ask); PopupMenuTests.shot(a, ask, name + "_ask");
            assertNotNull(text(decorOf(ask), "퍼레의 기억 2개를 모두 지울까요?"));
            assertEquals("나만 아는 기억(🔒)도 함께 지워지고, 퍼레가 처음부터 다시 기억해요.", ((android.widget.TextView) ask.findViewById(android.R.id.message)).getText().toString());
            assertEquals(2, BuddyTalk.memories(app).size());
            Button yes = ask.getButton(AlertDialog.BUTTON_POSITIVE); assertEquals("모두 지우기", yes.getText().toString());
            assertTrue("모두 지우기 on the card", yes.isShown() && yes.getWidth() > 0 && yes.getRight() <= ask.getWindow().getDecorView().getWidth());
            // Answered, and the screen left at once (back): deleted all the same, and said only once it is.
            yes.performClick(); ShadowLooper.idleMainLooper();
            c.pause().stop().destroy();
            assertTrue("deleted though the screen closed", until(() -> BuddyTalk.memories(app).isEmpty()));
            assertTrue("said once done", until(() -> "퍼레의 기억을 모두 지웠어요".equals(ShadowToast.getTextOfLatestToast())));
        }
    }
    @Test @Config(qualifiers = PHONE) public void forgettingWhileThePicturesLoadOnAPhone() throws Exception { forgettingWhileThePicturesLoad("decor_memory_phone"); }
    @Test @Config(qualifiers = FOLD) public void forgettingWhileThePicturesLoadOnAFold() throws Exception { forgettingWhileThePicturesLoad("decor_memory_fold"); }

    /**
     * Opened from 퍼레's care card (the sheet asked for before the pictures were): a memory's 지우기 answered while the pictures
     * load, the screen left at once: deleted all the same. 취소 on 기억 모두 지우기 keeps everything.
     */
    @Test @Config(qualifiers = PHONE) public void aForgetIsDoneThoughTheScreenClosesRightAfterOnAPhone() throws Exception {
        GyeotApp app = memories(); catalogue();
        try (MyTubeListDeleteTests.SlowNetwork net = new MyTubeListDeleteTests.SlowNetwork()) {
            ActivityController<DecorActivity> c = Robolectric.buildActivity(DecorActivity.class, new android.content.Intent(app, DecorActivity.class).putExtra(DecorActivity.MEMORY, true)).setup(); settle();
            DecorActivity a = c.get();
            Dialog sheet = memorySheet();
            assertTrue("the pieces' pictures are loading", until(() -> net.held.get() >= 3));
            tapText(decorOf(sheet), "기억 모두 지우기");
            AlertDialog ask = (AlertDialog) latest();
            ask.getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); settle();
            assertEquals("취소: all kept", 3, BuddyTalk.memories(app).size());
            // The sheet again (from the row), a memory's 지우기, and the screen left at once.
            tapText(a.getWindow().getDecorView(), "퍼레의 기억");
            Dialog again = memorySheet();
            View row = text(decorOf(again), "퍼레가 내일 아침 날씨를 알려 주기로 했어요"); while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p;
            Button forget = (Button) PopupMenuTests.find(row, v -> v instanceof Button b && "지우기".contentEquals(b.getText()));
            assertTrue(forget.performClick()); ShadowLooper.idleMainLooper();
            c.pause().stop().destroy();
            assertTrue("deleted though the screen closed", until(() -> BuddyTalk.memories(app).size() == 2));
            List<String> left = new java.util.ArrayList<>(); for (var m : BuddyTalk.memories(app)) left.add(m.text());
            assertFalse(left.toString(), left.contains("퍼레가 내일 아침 날씨를 알려 주기로 했어요"));
        }
    }
}
