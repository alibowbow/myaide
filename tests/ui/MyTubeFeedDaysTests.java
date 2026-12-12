package dev.jun.gyeot;

import android.app.Dialog;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.MyTube;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static dev.jun.gyeot.MyTubeListTests.*;
import static dev.jun.gyeot.PopupMenuTests.FOLD;
import static dev.jun.gyeot.PopupMenuTests.PHONE;
import static org.junit.Assert.*;

/**
 * 마이튜브 ＋ 피드 → 기간 (준: "피드 추가하려는데 기간설정이 안 돼"). A new feed starts as 영상 추천, and its sheet showed 기간 only
 * for 최신 소식, so there was no 기간 at all; a feed kept its days only as 최신 소식. Now 영상 추천 and 음악 have 기간 (제한
 * 없음 unless chosen: 1일 · 3일 · 7일 · 30일 · 1년), 최신 소식 always one, 라이브 방송 none. The 기간 row inside the sheet opens
 * the app's menu card at the row on the screen (as the phone places the sheet, at the bottom: PopupMenuTests.asThePhonePlaces);
 * 7일 picked and saved is kept, searched with (YouTube's this-week filter) and shown when the feed is edited. The pictures are
 * mytube_feed_days_*.png in build/ui-verification.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MyTubeFeedDaysTests {
    /** The 기간 row of the sheet shown now (the one for the kind chosen), or null when the kind has none. */
    static View periodRow(Dialog sheet) {
        View label = find(decorOf(sheet), v -> v instanceof TextView t && !(v instanceof Button) && v.isShown() && "기간".contentEquals(t.getText()));
        if (label == null) return null;
        View row = label; while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p;
        return row;
    }
    static String value(View row) { return ((Ui.ListRow) row).parts.subtitle().getText().toString(); }
    /** 종류 changed to kind (its card at the row: a pick closes it). */
    static void kind(Dialog sheet, MyTube.Kind kind) {
        View label = find(decorOf(sheet), v -> v instanceof TextView t && !(v instanceof Button) && v.isShown() && "종류".contentEquals(t.getText()));
        assertNotNull("종류", label); tap(label);
        Dialog card = latest(); assertNotSame(sheet, card);
        tapText(decorOf(card), kind.label);
        assertFalse("the card closed", card.isShowing());
    }

    private void periodOnANewFeed(String name) throws Exception {
        ActivityController<MyTubeActivity> c = Robolectric.buildActivity(MyTubeActivity.class).setup(); settle();
        MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
        float dp = a.getResources().getDisplayMetrics().density;
        tap(chip(decor, "＋ 피드"));
        Dialog sheet = latest(); assertTrue("the feed's sheet", sheet instanceof Ui.Sheet);
        PopupMenuTests.asThePhonePlaces(a, sheet);
        // 영상 추천 (a new feed's kind): 기간 there, any time unless chosen.
        View row = periodRow(sheet); assertNotNull("기간 on a new 영상 추천 feed", row);
        assertEquals("제한 없음", value(row));
        assertTrue("a list row, not a big card: " + row.getHeight() / dp, row.getHeight() <= 72 * dp);
        tap(row);
        Dialog card = latest(); assertNotSame("the periods' card", sheet, card);
        PopupMenuTests.shotAll(a, name + "_menu", sheet, card);
        // At its row on the screen as the phone shows the sheet (at the bottom), each period on one line.
        PopupMenuTests.compactAt(a, card, row, "제한 없음", "1일", "3일", "7일", "30일", "1년");
        tapText(decorOf(card), "7일");
        assertFalse("the card closed on a pick", card.isShowing());
        assertEquals("7일", value(row));
        // 라이브 방송 has none; 음악 the same choice; 최신 소식 its own (3일 unless chosen); back to 영상 추천, 7일 still.
        kind(sheet, MyTube.Kind.LIVE); assertNull("no 기간 for 라이브 방송", periodRow(sheet));
        kind(sheet, MyTube.Kind.MUSIC); assertEquals("음악 keeps a period too", "7일", value(periodRow(sheet)));
        kind(sheet, MyTube.Kind.NEWS); assertEquals("최신 소식 always has one", "3일", value(periodRow(sheet)));
        kind(sheet, MyTube.Kind.VIDEOS); assertEquals("7일", value(periodRow(sheet)));
        PopupMenuTests.shotAll(a, name, sheet);
        EditText title = (EditText) find(decorOf(sheet), v -> v instanceof EditText e && e.getHint() != null && e.getHint().toString().startsWith("이름"));
        EditText want = (EditText) find(decorOf(sheet), v -> v instanceof EditText e && e.getHint() != null && e.getHint().toString().startsWith("원하는 것"));
        title.setText("AI 에이전트 시연"); want.setText("AI 에이전트를 실제로 써 보는 시연 영상");
        assertTrue(((Ui.Sheet) sheet).primary.performClick()); settle();
        assertFalse("saved and closed", sheet.isShowing());
        MyTube.Feed saved = book().feeds().stream().filter(f -> f.name().equals("AI 에이전트 시연")).findFirst().orElse(null);
        assertNotNull("kept", saved);
        assertEquals(MyTube.Kind.VIDEOS, saved.kind());
        assertEquals("7일 kept", 7, saved.days());
        assertEquals(7, saved.window());
        assertTrue("searched for this week's uploads: " + MyTube.searchUrl("AI 에이전트 시연", saved), MyTube.searchUrl("AI 에이전트 시연", saved).endsWith("&sp=EgQIAxAB"));
        assertEquals("trimmed to 7일 before the AI chooses", List.of("n"),
            MyTube.inPeriod(saved, List.of(new MyTube.Video("n", "새 시연", "채널", "2일 전", "5:00", "", ""), new MyTube.Video("o", "옛 시연", "채널", "3주 전", "5:00", "", ""))).stream().map(MyTube.Video::id).toList());
        assertNotNull("shown with the feed", text(decor, "AI 에이전트 시연 · 영상 추천 (최근 7일)"));
        // Edited: 7일 shown.
        tap(chip(decor, "피드 편집"));
        Dialog edit = latest(); assertNotSame(sheet, edit);
        assertEquals("7일 shown when editing", "7일", value(periodRow(edit)));
        edit.dismiss();
        c.pause().stop().destroy();
    }
    @Test @Config(qualifiers = PHONE) public void periodOnANewFeedOnAPhone() throws Exception { periodOnANewFeed("mytube_feed_days_phone"); }
    @Test @Config(qualifiers = FOLD) public void periodOnANewFeedOnAFold() throws Exception { periodOnANewFeed("mytube_feed_days_fold"); }
}
