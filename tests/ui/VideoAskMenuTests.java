package dev.jun.gyeot;

import android.app.Dialog;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.VideoChat;
import java.io.File;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 마이튜브 영상 대화의 + (VideoAskPanel.plus; 준, with a phone screenshot of one flat list of eight rows whose last ones were
 * under the input bar: "메뉴를 체계적이고 깔끔하고 컴팩트하게", "하단에 안 보이는 부분도 있어", "너무 메뉴가 질서가 없어", "다단으로
 * 뺄꺼는 빼서 메뉴를 정리"): the app's one menu card at the +, every row on the screen above the composer, on a phone and an
 * unfolded Fold; 그림 설정 opens a second card (다단) at its row with 장수, 비율, 분량 and 스타일, and 스타일 (준: "자꾸 이런
 * 알록달록한 스타일로만 그려줘") its own card whose pick is kept. On the old code the + opened a miniMenu (a PopupWindow, no
 * card), so this fails at the first menu. Pictures in build/ui-verification (videoask_*.png).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VideoAskMenuTests {
    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    static void settle() { for (int i = 0; i < 30; i++) { idle(); try { Thread.sleep(15); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } } idle(); }
    static final String[] WAYS = {"그래픽 레코딩", "인포그래픽", "4컷 만화", "직접 적어서 그리기", "HTML 페이지로 만들기"};

    /** 마이튜브 with the conversation about one video open (as 요약 opens it). */
    static MyTubeActivity asking() throws Exception {
        MyTubeActivity a = Robolectric.buildActivity(MyTubeActivity.class).setup().get(); settle();
        java.lang.reflect.Method summarize = MyTubeActivity.class.getDeclaredMethod("summarize", MyTube.Video.class); summarize.setAccessible(true);
        summarize.invoke(a, new MyTube.Video("dQw4w9WgXcQ", "AI 격차를 말하는 영상", "채널", "", "12:00", "", "")); settle();
        return a;
    }
    static View row(View text) { View row = text; while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p; return row; }
    static Dialog plus(MyTubeActivity a) {
        View plus = PopupMenuTests.described(a.getWindow().getDecorView(), "더하기 · 그림 그리기, HTML 페이지"); assertNotNull("the composer's +", plus);
        assertTrue(plus.performClick()); settle();
        Dialog menu = ShadowDialog.getLatestDialog();
        assertTrue("+ opens the app's menu card (Ui.Menu), not a miniMenu", menu instanceof Ui.Sheet && menu.isShowing());
        return menu;
    }

    private void menu(String name) throws Exception {
        MyTubeActivity a = asking();
        View plus = PopupMenuTests.described(a.getWindow().getDecorView(), "더하기 · 그림 그리기, HTML 페이지");
        Dialog menu = plus(a);
        PopupMenuTests.asThePhonePlaces(a, menu);
        String line = "그림 설정 · 1장 · 세로 · 노멀 · GPT 자유";
        String[] top = {WAYS[0], WAYS[1], WAYS[2], WAYS[3], WAYS[4], line};
        PopupMenuTests.compactAt(a, menu, plus, top);
        // Every row whole on the screen, over the composer (none under the input bar, none scrolled away), in this order.
        Rect button = PopupMenuTests.onScreen(plus), shown = new Rect(); a.getWindow().getDecorView().getWindowVisibleDisplayFrame(shown);
        View view = menu.getWindow().getDecorView(); Rect scroll = PopupMenuTests.onScreen(((Ui.Sheet) menu).scroll); int above = Integer.MIN_VALUE;
        for (String words : top) {
            Rect at = PopupMenuTests.onScreen(row(PopupMenuTests.text(view, words)));
            assertTrue(words + " above the + " + button + ": " + at, at.bottom <= button.top);
            assertTrue(words + " on the screen " + shown + ": " + at, at.top >= shown.top && at.bottom <= shown.bottom);
            assertTrue(words + " not scrolled away " + scroll + ": " + at, scroll.contains(at));
            assertTrue(words + " in order", at.top >= above); above = at.top;
        }
        assertNull("no 그림 장수 · 비율 · 분량 rows at the top any more", PopupMenuTests.text(view, "그림 장수 · 1장"));
        PopupMenuTests.shot(a, menu, name);

        // 그림 설정: a second card (다단) at its row, the first staying open under it.
        View settingsRow = row(PopupMenuTests.text(view, line));
        assertTrue(settingsRow.performClick()); settle();
        Dialog settings = ShadowDialog.getLatestDialog(); assertNotSame("a second card", menu, settings);
        assertTrue("the + menu stays open under it", menu.isShowing());
        PopupMenuTests.compactAt(a, settings, settingsRow, "장수", "비율", "분량", "스타일");
        View card = settings.getWindow().getDecorView();
        for (String value : new String[]{"1장", "세로 (2:3)", "노멀", "GPT 자유"}) assertNotNull("its value at its end: " + value, PopupMenuTests.text(card, value));
        PopupMenuTests.asThePhonePlaces(a, settings);
        PopupMenuTests.shotAll(a, name + "_settings", menu, settings);

        // 스타일: its own card at its row; the pick is kept, shown on its row and on 그림 설정.
        View styleRow = row(PopupMenuTests.text(card, "스타일"));
        assertTrue(styleRow.performClick()); settle();
        Dialog styles = ShadowDialog.getLatestDialog(); assertNotSame(settings, styles);
        String[] names = new String[VideoChat.STYLES.length]; for (int i = 0; i < names.length; i++) names[i] = VideoChat.STYLES[i][1];
        PopupMenuTests.compactAt(a, styles, styleRow, names);
        PopupMenuTests.shotAll(a, name + "_styles", menu, settings, styles);
        assertTrue(row(PopupMenuTests.text(styles.getWindow().getDecorView(), "모던 미니멀")).performClick()); settle();
        assertFalse("a pick closes its card", styles.isShowing());
        assertTrue("the settings stay", settings.isShowing() && menu.isShowing());
        AppStore store = ((GyeotApp) a.getApplication()).store();
        assertEquals("kept", "minimal", store.settings.getString("mytubeStyle", ""));
        assertNotNull("shown on its row", PopupMenuTests.text(card, "모던 미니멀"));
        assertNotNull("and on 그림 설정", PopupMenuTests.text(view, "그림 설정 · 1장 · 세로 · 노멀 · 모던 미니멀"));
        // 장수 too, in its own card.
        View countRow = row(PopupMenuTests.text(card, "장수"));
        assertTrue(countRow.performClick()); settle();
        Dialog counts = ShadowDialog.getLatestDialog(); PopupMenuTests.compactAt(a, counts, countRow, "1장", "2장", "3장", "4장");
        assertTrue(row(PopupMenuTests.text(counts.getWindow().getDecorView(), "2장")).performClick()); settle();
        assertEquals(2, store.settings.getInt("mytubePictures", 0));
        assertNotNull(PopupMenuTests.text(view, "그림 설정 · 2장 · 세로 · 노멀 · 모던 미니멀"));
        settings.dismiss(); menu.dismiss(); settle();

        // Opened again (or on another day): the choice is there.
        Dialog again = plus(a);
        assertNotNull("kept across menus", PopupMenuTests.text(again.getWindow().getDecorView(), "그림 설정 · 2장 · 세로 · 노멀 · 모던 미니멀"));
        again.dismiss();
    }
    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void plusMenuOnAPhone() throws Exception { menu("videoask_plus_phone"); }
    @Test @Config(qualifiers = PopupMenuTests.FOLD) public void plusMenuOnAFold() throws Exception { menu("videoask_plus_fold"); }
}
