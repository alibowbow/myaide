package dev.jun.gyeot;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.MyTubeBook;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static dev.jun.gyeot.PopupMenuTests.FOLD;
import static dev.jun.gyeot.PopupMenuTests.PHONE;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 마이튜브's 저장 목록, as 준 uses them (준: "마이튜브 저장목록 편집이 안돼", "새로운 저장목록 만들고 싶은데"): ＋ 새 목록 at the end of
 * the 저장 row (named in one line, shown at once, empty), a list's menu from its chip held and from 목록 편집 (이름 바꾸기,
 * 영상·채널 정리, 라이브만 보기, 앞으로 · 뒤로, 목록 지우기 asked once), inside a list a video reordered, moved to another list or a
 * new one, or taken out, and the list chosen when saving a video or a channel. On the old code the 목록 편집 sheet kept a new
 * name only from its own 저장 button, its 앞으로 left the 저장 row as it was, its 목록 지우기 asked nothing, no list could be
 * made by hand, and a chip held did nothing. Each on a phone and an unfolded Fold; the pictures are mytube_list_*.png in
 * build/ui-verification.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MyTubeListTests {
    static View find(View v, java.util.function.Predicate<View> p) { return PopupMenuTests.find(v, p); }
    static View text(View root, String words) { return PopupMenuTests.text(root, words); }
    static Button chip(View root, String words) { return (Button) find(root, v -> v instanceof Button b && v.isShown() && words.contentEquals(b.getText())); }
    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    /** The screen's work runs on its own threads: their answers are posted back, so the main looper is run until they are in. */
    static void settle() { for (int i = 0; i < 30; i++) { idle(); try { Thread.sleep(15); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } } idle(); }
    static void tap(View v) { View t = v; while (!t.isClickable() && t.getParent() instanceof View p) t = p; assertTrue("tapped: " + v, t.performClick()); settle(); }
    static void tapText(View root, String words) { View v = text(root, words); assertNotNull(words, v); tap(v); }
    static Dialog latest() { Dialog d = ShadowDialog.getLatestDialog(); assertNotNull("a window opened", d); assertTrue("showing", d.isShowing()); return d; }
    static View decorOf(Dialog d) { return d.getWindow().getDecorView(); }

    static MyTubeBook book() { return MyTubeClient.book(RuntimeEnvironment.getApplication()); }
    record Shelf(MyTube.Feed kept, MyTube.Feed gym, MyTube.Feed cook) {}
    /** 준's 마이튜브: two 추천 feeds between and around three 저장 목록s, 운동 holding two videos and a channel, 운동 on screen. */
    static Shelf shelf() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication(); MyTubeBook book = book();
        book.save(new MyTube.Feed("", "AI 뉴스", MyTube.Kind.NEWS, "AI 소식", "", 3));
        MyTube.Feed kept = book.makeList("저장", false);
        book.save(new MyTube.Feed("", "내 음악", MyTube.Kind.MUSIC, "노래", "", 0));
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true);
        book.keep(gym.id(), new MyTube.Video("bbbbbbbbbbb", "런지 기초 자세", "핏채널", "", "8:00", "", "직접 저장"));
        book.keep(gym.id(), new MyTube.Video("aaaaaaaaaaa", "하루 10분 스쿼트", "핏채널", "", "10:00", "", "직접 저장"));
        book.addSource(gym.id(), new MyTube.Channel("", "핏채널", "/@fit", "@fit", "", ""));
        book.keep(cook.id(), new MyTube.Video("ccccccccccc", "김치찌개 끓이는 법", "집밥", "", "12:00", "", "직접 저장"));
        app.store().settings.edit().putString("mytubeFeed", gym.id()).commit();
        return new Shelf(kept, gym, cook);
    }
    static MyTubeActivity open() { MyTubeActivity a = Robolectric.buildActivity(MyTubeActivity.class).setup().get(); settle(); return a; }
    /** The 저장 row's words, after its label: the lists, ＋ 새 목록, 요약한 영상. */
    static List<String> savedRow(MyTubeActivity a) {
        View label = find(a.getWindow().getDecorView(), v -> v instanceof TextView t && !(v instanceof Button) && "저장".contentEquals(t.getText()) && v.getParent() instanceof ViewGroup g && g.indexOfChild(v) == 0);
        assertNotNull("the 저장 row", label);
        List<String> out = new ArrayList<>(); ViewGroup row = (ViewGroup) label.getParent();
        for (int i = 1; i < row.getChildCount(); i++) if (row.getChildAt(i) instanceof TextView t && row.getChildAt(i).isShown()) out.add(t.getText().toString());
        return out;
    }
    static List<String> names(List<MyTube.Feed> feeds) { List<String> out = new ArrayList<>(); for (MyTube.Feed f : feeds) out.add(f.name()); return out; }
    static List<String> titles(List<MyTube.Video> videos) { List<String> out = new ArrayList<>(); for (MyTube.Video v : videos) out.add(v.title()); return out; }
    static void shotScreen(MyTubeActivity a, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); root.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    /** A question in one line (Ui.dialog): 320dp as the phone measures it, its field, its two buttons. */
    static EditText nameQuestion(MyTubeActivity a, Dialog d, String shot) throws Exception {
        assertTrue("a question (Ui.dialog), not " + d.getClass().getName(), d instanceof AlertDialog);
        PopupMenuTests.asThePhoneMeasures(a, d);
        float dp = a.getResources().getDisplayMetrics().density;
        assertTrue("the window 360dp at most, not " + d.getWindow().getDecorView().getWidth() / dp, d.getWindow().getDecorView().getWidth() <= Math.round(360 * dp));
        EditText field = (EditText) find(decorOf(d), v -> v instanceof EditText); assertNotNull("one line for the name", field);
        assertEquals("one line", 1, field.getMaxLines());
        PopupMenuTests.shot(a, d, shot);
        return field;
    }
    static void answer(Dialog d, String words) { EditText field = (EditText) find(decorOf(d), v -> v instanceof EditText); field.setText(words); ((AlertDialog) d).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle(); }

    // ── ＋ 새 목록 ──────────────────────────────────────────────────────────
    private void makingAList(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        float dp = a.getResources().getDisplayMetrics().density;
        assertEquals("the lists, then ＋ 새 목록 at their end", List.of("저장", "운동", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
        Button make = chip(decor, "＋ 새 목록"); assertNotNull(make);
        assertTrue("a small chip (36dp), not a 48dp bar: " + make.getHeight() / dp, make.getHeight() <= 40 * dp);
        assertTrue("as wide as its words: " + make.getWidth() / dp, make.getWidth() <= 130 * dp);
        shotScreen(a, name + "_row");
        tap(make);
        Dialog d = latest(); nameQuestion(a, d, name + "_question");
        // Nothing named: the question stays and says so; nothing is made.
        ((AlertDialog) d).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
        assertTrue("stays open for a name", d.isShowing());
        assertNotNull("says why", ((EditText) find(decorOf(d), v -> v instanceof EditText)).getError());
        assertEquals(3, book().lists().size());
        answer(d, "  홈트 루틴 ");
        assertFalse("closed once named", d.isShowing());
        assertEquals("in the 저장 row at once, at the end of the lists", List.of("저장", "운동", "요리", "홈트 루틴", "＋ 새 목록", "요약한 영상"), savedRow(a));
        MyTube.Feed made = book().list("홈트 루틴"); assertNotNull("kept", made);
        assertTrue("준's list", book().mine(made.id()));
        assertTrue("empty", book().pinned(made.id()).isEmpty() && book().sources(made.id()).isEmpty());
        assertNotNull("on screen", text(decor, "홈트 루틴 · 저장 목록"));
        assertNotNull("saying how to fill it", text(decor, "비어 있어요 · 영상의 ‘저장’을 길게 누르면 이 목록을 골라 넣어요"));
        Button shown = chip(decor, "홈트 루틴"); assertTrue("its chip chosen", shown.isSelected());
        shotScreen(a, name + "_made");
        // The same name again: the list there, not a second one.
        tap(chip(decor, "＋ 새 목록")); answer(latest(), "홈트루틴");
        assertEquals(4, book().lists().size());
        // Ready for a channel at once (채널 저장 picks it).
        MyTube.Channel channel = new MyTube.Channel("", "홈트채널", "/@hometr", "@hometr", "", "");
        shown = chip(decor, "홈트 루틴"); // the row was drawn again
        a.saveChannel(channel, shown); settle();
        Dialog channelMenu = latest(); PopupMenuTests.shot(a, channelMenu, name + "_channel");
        PopupMenuTests.compactAt(a, channelMenu, shown, "저장", "운동", "요리", "홈트 루틴", "새 목록…");
        tapText(decorOf(channelMenu), "홈트 루틴");
        assertEquals("the channel in the new list", 1, book().sources(made.id()).size());
        assertEquals("and only there", 1, book().sources(shelf.gym().id()).size());
    }
    @Test @Config(qualifiers = PHONE) public void makingAListOnAPhone() throws Exception { makingAList("mytube_list_new_phone"); }
    @Test @Config(qualifiers = FOLD) public void makingAListOnAFold() throws Exception { makingAList("mytube_list_new_fold"); }

    // ── a list's menu: 이름 바꾸기, 앞으로 · 뒤로, 라이브만 보기, 목록 지우기 ─────────────────────────
    static final String[] MIDDLE_ROWS = {"이름 바꾸기", "영상·채널 정리", "라이브만 보기 켜기 · 지금 꺼짐", "앞으로 옮기기", "뒤로 옮기기", "목록 지우기"};
    private void editingAList(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        // Held, the chip opens the list's menu at it.
        Button gym = chip(decor, "운동"); assertTrue("held, it opens its menu", gym.isLongClickable());
        assertTrue(gym.performLongClick()); settle();
        Dialog menu = latest(); PopupMenuTests.shot(a, menu, name + "_menu");
        PopupMenuTests.compactAt(a, menu, gym, MIDDLE_ROWS);
        // 이름 바꾸기: kept as it is named, whatever closes the question after; all it holds stays.
        tapText(decorOf(menu), "이름 바꾸기");
        assertFalse("the menu closed first", menu.isShowing());
        Dialog question = latest(); EditText field = nameQuestion(a, question, name + "_rename");
        assertEquals("its name to change", "운동", field.getText().toString());
        answer(question, "헬스");
        assertEquals("renamed", "헬스", book().feed(shelf.gym().id()).name());
        assertEquals("in its place in the row", List.of("저장", "헬스", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
        assertNotNull("on screen by its new name", text(decor, "헬스 · 저장 목록"));
        assertEquals("its videos kept", List.of("하루 10분 스쿼트", "런지 기초 자세"), titles(book().pinned(shelf.gym().id())));
        assertEquals("its channel kept", 1, book().sources(shelf.gym().id()).size());
        // 앞으로 옮기기 moves it in the 저장 row (it swapped with 내 음악 before, and the row stayed 저장 · 운동 · 요리).
        Button renamed = chip(decor, "헬스"); assertTrue(renamed.performLongClick()); settle();
        tapText(decorOf(latest()), "앞으로 옮기기");
        assertEquals("one place earlier", List.of("헬스", "저장", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
        assertNotNull("the 추천 row as it was", chip(decor, "AI 뉴스"));
        // First now: no 앞으로; 뒤로 moves it back.
        assertTrue(chip(decor, "헬스").performLongClick()); settle();
        Dialog first = latest(); assertNull("no 앞으로 for the first", text(decorOf(first), "앞으로 옮기기"));
        tapText(decorOf(first), "뒤로 옮기기");
        assertEquals("one place later", List.of("저장", "헬스", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
        // The same menu from 목록 편집, at that button: 라이브만 보기 on, at once.
        Button edit = chip(decor, "목록 편집"); assertNotNull("목록 편집 for a list on screen", edit);
        tap(edit);
        Dialog fromEdit = latest(); PopupMenuTests.shot(a, fromEdit, name + "_from_edit");
        PopupMenuTests.compactAt(a, fromEdit, edit, MIDDLE_ROWS);
        tapText(decorOf(fromEdit), "라이브만 보기 켜기 · 지금 꺼짐");
        assertTrue("라이브만 보기 on", book().liveWatch(shelf.gym().id()));
        assertNotNull("● before its name", chip(decor, "● 헬스"));
        assertTrue(chip(decor, "● 헬스").performLongClick()); settle();
        assertNotNull("and off from the same menu", text(decorOf(latest()), "라이브만 보기 끄기 · 지금 켜짐"));
        latest().dismiss(); settle();
        shotScreen(a, name + "_after");
    }
    @Test @Config(qualifiers = PHONE) public void editingAListOnAPhone() throws Exception { editingAList("mytube_list_edit_phone"); }
    @Test @Config(qualifiers = FOLD) public void editingAListOnAFold() throws Exception { editingAList("mytube_list_edit_fold"); }

    private void deletingAList(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        assertTrue(chip(decor, "운동").performLongClick()); settle();
        tapText(decorOf(latest()), "목록 지우기");
        Dialog ask = latest(); assertTrue("asked once (Ui.dialog)", ask instanceof AlertDialog);
        PopupMenuTests.asThePhoneMeasures(a, ask); PopupMenuTests.shot(a, ask, name);
        assertNotNull("what goes with it", text(decorOf(ask), "저장한 영상 2개와 채널 1개도 함께 지워져요. 유튜브의 영상은 그대로예요."));
        ((AlertDialog) ask).getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); settle();
        assertNotNull("취소: kept", book().feed(shelf.gym().id()));
        assertTrue(chip(decor, "운동").performLongClick()); settle();
        tapText(decorOf(latest()), "목록 지우기");
        ((AlertDialog) latest()).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
        assertNull("지우기: gone", book().feed(shelf.gym().id()));
        assertEquals("gone from the row", List.of("저장", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
        assertEquals("the other lists as they were", List.of("김치찌개 끓이는 법"), titles(book().pinned(shelf.cook().id())));
    }
    @Test @Config(qualifiers = PHONE) public void deletingAListOnAPhone() throws Exception { deletingAList("mytube_list_delete_phone"); }
    @Test @Config(qualifiers = FOLD) public void deletingAListOnAFold() throws Exception { deletingAList("mytube_list_delete_fold"); }

    // ── inside a list: reorder, move to another list or a new one, take out ───────────────────
    private Dialog videosCard(MyTubeActivity a, Button chip, String shot) throws Exception {
        assertTrue(chip.performLongClick()); settle();
        tapText(decorOf(latest()), "영상·채널 정리");
        Dialog card = latest(); assertTrue("a card (Ui.Sheet at the chip)", card instanceof Ui.Sheet);
        if (shot != null) PopupMenuTests.shot(a, card, shot);
        PopupMenuTests.compactAt(a, card, chip);
        return card;
    }
    private void movingAVideo(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        float dp = a.getResources().getDisplayMetrics().density;
        Dialog card = videosCard(a, chip(decor, "운동"), name + "_card");
        View cardView = decorOf(card);
        assertNotNull(text(cardView, "저장한 영상 2개"));
        // ↑ on the second: it goes first, in the card and on the screen.
        View up = PopupMenuTests.described(cardView, "‘런지 기초 자세’ 위로"); assertNotNull("↑", up);
        assertTrue("a small icon, not a bar: " + up.getHeight() / dp, up.getHeight() <= 36 * dp);
        View firstUp = PopupMenuTests.described(cardView, "‘하루 10분 스쿼트’ 위로"); assertFalse("the first has no ↑", firstUp.isEnabled());
        tap(up);
        assertEquals("reordered", List.of("런지 기초 자세", "하루 10분 스쿼트"), titles(book().pinned(shelf.gym().id())));
        assertEquals("shown in that order", List.of("런지 기초 자세", "하루 10분 스쿼트"), titles(book().videos(shelf.gym().id())));
        assertFalse("the card redrawn: 런지 is first", PopupMenuTests.described(decorOf(card), "‘런지 기초 자세’ 위로").isEnabled());
        // The screen drew its chips again (the chip it opened from is a new one in the same place): the card stays at the chip,
        // about 300dp wide, instead of jumping to the bottom of the screen 360dp wide (검토).
        PopupMenuTests.compactAt(a, card, chip(decor, "운동"));
        PopupMenuTests.shotAll(a, name + "_card_after", card);
        // ⋯ → 다른 목록으로 옮기기 → 요리.
        View more = PopupMenuTests.described(decorOf(card), "‘하루 10분 스쿼트’ · 맨 위로, 다른 목록으로 옮기기, 빼기"); assertNotNull("⋯", more);
        tap(more);
        Dialog menu = latest(); assertNotSame(card, menu); PopupMenuTests.shot(a, menu, name + "_video_menu");
        PopupMenuTests.compactAt(a, menu, more, "맨 위로", "다른 목록으로 옮기기", "이 목록에서 빼기");
        tapText(decorOf(menu), "다른 목록으로 옮기기");
        Dialog lists = latest(); PopupMenuTests.shot(a, lists, name + "_move");
        PopupMenuTests.compactAt(a, lists, more, "저장", "요리", "새 목록…");
        assertNull("not its own list", text(decorOf(lists), "운동"));
        tapText(decorOf(lists), "요리");
        assertEquals("gone from 운동", List.of("런지 기초 자세"), titles(book().pinned(shelf.gym().id())));
        assertEquals("at the top of 요리", List.of("하루 10분 스쿼트", "김치찌개 끓이는 법"), titles(book().pinned(shelf.cook().id())));
        assertTrue("the card still open, redrawn", card.isShowing());
        assertNotNull(text(decorOf(card), "저장한 영상 1개"));
        PopupMenuTests.compactAt(a, card, chip(decor, "운동"));
        // To a new list, named then and there.
        tap(PopupMenuTests.described(decorOf(card), "‘런지 기초 자세’ · 맨 위로, 다른 목록으로 옮기기, 빼기"));
        tapText(decorOf(latest()), "다른 목록으로 옮기기");
        tapText(decorOf(latest()), "새 목록…");
        Dialog question = latest(); nameQuestion(a, question, name + "_move_new");
        answer(question, "하체");
        MyTube.Feed made = book().list("하체"); assertNotNull("made", made);
        assertEquals("moved into it", List.of("런지 기초 자세"), titles(book().pinned(made.id())));
        assertTrue("운동 now empty", book().pinned(shelf.gym().id()).isEmpty());
        assertEquals("in the 저장 row", List.of("저장", "운동", "요리", "하체", "＋ 새 목록", "요약한 영상"), savedRow(a));
        shotScreen(a, name + "_after");
    }
    @Test @Config(qualifiers = PHONE) public void movingAVideoOnAPhone() throws Exception { movingAVideo("mytube_list_move_phone"); }
    @Test @Config(qualifiers = FOLD) public void movingAVideoOnAFold() throws Exception { movingAVideo("mytube_list_move_fold"); }

    private void removingAVideo(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        Dialog card = videosCard(a, chip(decor, "운동"), null);
        tap(PopupMenuTests.described(decorOf(card), "‘런지 기초 자세’ · 맨 위로, 다른 목록으로 옮기기, 빼기"));
        Dialog menu = latest(); PopupMenuTests.shot(a, menu, name);
        tapText(decorOf(menu), "이 목록에서 빼기");
        assertEquals("taken out, no question asked", List.of("하루 10분 스쿼트"), titles(book().pinned(shelf.gym().id())));
        assertEquals("and off the screen's list", List.of("하루 10분 스쿼트"), titles(book().videos(shelf.gym().id())));
        assertNull("not on the screen", text(decor, "런지 기초 자세"));
        assertNotNull("the card redrawn", text(decorOf(card), "저장한 영상 1개"));
        // A channel taken off, one added by its address.
        tap(find(decorOf(card), v -> v instanceof Button b && v.isShown() && "핏채널 이 목록에서 빼기".equals(String.valueOf(b.getContentDescription()))));
        assertTrue("channel off", book().sources(shelf.gym().id()).isEmpty());
        EditText address = (EditText) find(decorOf(card), v -> v instanceof EditText e && e.isShown()); address.setText("@newfit");
        tap(chip(decorOf(card), "추가"));
        assertEquals("channel added", "/@newfit", book().sources(shelf.gym().id()).get(0).path());
    }
    @Test @Config(qualifiers = PHONE) public void removingAVideoOnAPhone() throws Exception { removingAVideo("mytube_list_remove_phone"); }
    @Test @Config(qualifiers = FOLD) public void removingAVideoOnAFold() throws Exception { removingAVideo("mytube_list_remove_fold"); }

    // ── 저장: the list chosen ───────────────────────────────────────────────────
    private void choosingTheListOnSave(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        View save = find(decor, v -> v instanceof Button b && "저장 · 맞는 목록에 넣기 · 길게 누르면 목록 고르기".equals(String.valueOf(b.getContentDescription())));
        assertNotNull("the player's 저장", save); assertTrue("held, 준 picks the list", save.isLongClickable());
        MyTube.Video video = new MyTube.Video("ddddddddddd", "플랭크 3분 챌린지", "핏채널", "", "3:00", "", "");
        Button anchor = chip(decor, "목록 편집");
        a.saveMenu(anchor, video); settle();
        Dialog menu = latest(); PopupMenuTests.shot(a, menu, name);
        PopupMenuTests.compactAt(a, menu, anchor, "저장", "운동", "요리", "새 목록…");
        assertEquals("asks where", "어느 목록에 저장할까요?", ((Ui.Sheet) menu).heading.getText().toString());
        tapText(decorOf(menu), "운동");
        assertEquals("saved at the top of 운동", "플랭크 3분 챌린지", book().pinned(shelf.gym().id()).get(0).title());
        // The player's 저장 says where it went, and a tap there changes the list (as it shows while this video plays).
        java.lang.reflect.Method paint = MyTubeActivity.class.getDeclaredMethod("paintSave", MyTube.Video.class); paint.setAccessible(true);
        paint.invoke(a, video);
        Button saved = (Button) save;
        assertEquals("the saved word", "저장됨 · 운동", saved.getText().toString());
        assertEquals("저장됨 · ‘운동’ 목록 · 눌러서 목록 바꾸기", String.valueOf(saved.getContentDescription()));
        assertTrue("liked there", book().liked(shelf.gym().id(), "ddddddddddd"));
        assertEquals("on the screen's list", "플랭크 3분 챌린지", book().videos(shelf.gym().id()).get(0).title());
        // Saved: 목록 바꾸기, ✓ where it is; another list moves it.
        a.saveMenu(anchor, video); settle();
        Dialog change = latest(); PopupMenuTests.shot(a, change, name + "_change");
        assertEquals("목록 바꾸기", ((Ui.Sheet) change).heading.getText().toString());
        View in = text(decorOf(change), "운동"); while (!(in instanceof Ui.ListRow) && in.getParent() instanceof View p) in = p;
        assertTrue("✓ where it is", in.isSelected());
        tapText(decorOf(change), "요리");
        assertEquals("moved to 요리", "플랭크 3분 챌린지", book().pinned(shelf.cook().id()).get(0).title());
        assertTrue("out of 운동", book().pinned(shelf.gym().id()).stream().noneMatch(v -> v.id().equals("ddddddddddd")));
        // Into a new list from the same menu.
        a.saveMenu(anchor, video); settle();
        tapText(decorOf(latest()), "새 목록…");
        answer(latest(), "코어");
        MyTube.Feed core = book().list("코어"); assertNotNull(core);
        assertEquals("in 코어", List.of("플랭크 3분 챌린지"), titles(book().pinned(core.id())));
        assertTrue("out of 요리", book().pinned(shelf.cook().id()).stream().noneMatch(v -> v.id().equals("ddddddddddd")));
        assertTrue("코어 is 준's", book().mine(core.id()));
    }
    @Test @Config(qualifiers = PHONE) public void choosingTheListOnSaveOnAPhone() throws Exception { choosingTheListOnSave("mytube_list_save_phone"); }
    @Test @Config(qualifiers = FOLD) public void choosingTheListOnSaveOnAFold() throws Exception { choosingTheListOnSave("mytube_list_save_fold"); }

    /**
     * A 라이브만 보기 list shows only its channels' broadcasts on air, so a video saved or moved there is kept but not shown on it:
     * the menus mark such a list and the toast says where the video is (검토: "says 저장했어요 but the video is hidden").
     */
    @Test @Config(qualifiers = PHONE) public void savingIntoALiveOnlyListSaysWhereItShows() throws Exception {
        Shelf shelf = shelf(); MyTube.Feed live = book().makeList("코인 라이브", true); book().liveWatch(live.id(), true);
        MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        MyTube.Video video = new MyTube.Video("ddddddddddd", "비트코인 정리", "코인채널", "", "9:00", "", "");
        Button anchor = chip(decor, "목록 편집");
        a.saveMenu(anchor, video); settle();
        Dialog menu = latest(); PopupMenuTests.shot(a, menu, "mytube_list_live_save_phone");
        assertNotNull("the 라이브만 보기 list marked", text(decorOf(menu), "코인 라이브 · 라이브만"));
        assertNotNull("the others by name", text(decorOf(menu), "운동"));
        tapText(decorOf(menu), "코인 라이브 · 라이브만");
        assertEquals("kept there", List.of("비트코인 정리"), titles(book().pinned(live.id())));
        assertEquals("‘코인 라이브’ 목록에 저장했어요 · 라이브만 보기 목록이라 ‘영상·채널 정리’에서 보여요", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        // Moved there from another list's card: the same.
        Dialog card = videosCard(a, chip(decor, "운동"), null);
        tap(PopupMenuTests.described(decorOf(card), "‘하루 10분 스쿼트’ · 맨 위로, 다른 목록으로 옮기기, 빼기"));
        tapText(decorOf(latest()), "다른 목록으로 옮기기");
        Dialog lists = latest(); PopupMenuTests.shot(a, lists, "mytube_list_live_move_phone");
        assertNotNull("marked here too", text(decorOf(lists), "코인 라이브 · 라이브만"));
        tapText(decorOf(lists), "코인 라이브 · 라이브만");
        assertEquals("moved there", "하루 10분 스쿼트", book().pinned(live.id()).get(0).title());
        assertEquals("‘코인 라이브’(으)로 옮겼어요 · 라이브만 보기 목록이라 ‘영상·채널 정리’에서 보여요", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        assertTrue("out of 운동", book().pinned(shelf.gym().id()).stream().noneMatch(v -> v.title().equals("하루 10분 스쿼트")));
    }

    /**
     * Lists made or renamed with the old 마이튜브 carry no mark of whose they are (the old screen could not tell 준's names from the
     * AI's): they count as his from the first opening on, so the AI asks before renaming one; 저장, the app's own, stays the AI's
     * to rename, and a list the AI names later stays its own (검토: "Lists 준 named before this update are not marked mine").
     */
    @Test @Config(qualifiers = PHONE) public void listsFromBeforeAreJuns() throws Exception {
        MyTubeBook book = book();
        MyTube.Feed kept = book.makeList("저장", false);
        MyTube.Feed coin = book.save(MyTube.savedList("코인 라이브")); book.liveWatch(coin.id(), true); // made with the old channel 저장 sheet
        MyTubeActivity a = open();
        String[] told = {null};
        a.act(new JSONObject().put("do", "feed_edit").put("feed", "코인 라이브").put("name", "코인"), s -> told[0] = s); settle();
        assertNull("not renamed at once: " + told[0], told[0]);
        assertEquals("코인 라이브", book.feed(coin.id()).name());
        Dialog ask = latest(); assertTrue("asked (Ui.dialog)", ask instanceof AlertDialog);
        ((AlertDialog) ask).getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); settle();
        assertEquals("‘코인 라이브’ 목록 이름은 그대로 뒀어요", told[0]);
        assertEquals("‘저장’ 목록 이름을 ‘나중에 볼 영상’(으)로 바꿨어요", act(a, new JSONObject().put("do", "feed_edit").put("feed", "저장").put("name", "나중에 볼 영상")));
        // Once: a list the AI names after that is not his, also when 마이튜브 opens again.
        MyTube.Feed named = book.makeList("AI가 지은 목록", false);
        a.finish(); settle();
        open();
        assertFalse("a list the AI named later is not 준's", book.mine(named.id()));
        assertTrue("코인 라이브 is", book.mine(coin.id()));
        assertFalse("저장 is the app's", book.mine(kept.id()));
    }

    /**
     * A list keeps every video saved into it (it dropped the oldest past 200 without a word, and a 21st channel took the first
     * one's place), and draws a page of them at a time, the rest with "N개 더 보기" (보이는 만큼만 그린다).
     */
    @Test @Config(qualifiers = PHONE) public void aLongListKeepsAllAndDrawsAPage() throws Exception {
        Shelf shelf = shelf(); MyTubeBook book = book();
        for (int i = 1; i <= 203; i++) book.keep(shelf.cook().id(), new MyTube.Video(String.format("v%010d", i), "요리 " + i, "집밥", "", "5:00", "", "직접 저장"));
        for (int i = 1; i <= 22; i++) book.addSource(shelf.cook().id(), new MyTube.Channel("", "채널 " + i, "/@cook" + i, "@cook" + i, "", ""));
        MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        tap(chip(decor, "요리"));
        assertNotNull("the newest drawn", text(decor, "요리 203"));
        assertNotNull("a page of 40", text(decor, "요리 164"));
        assertNull("not all 204 at once", text(decor, "요리 163"));
        Button more = chip(decor, "164개 더 보기"); assertNotNull("the rest on request", more);
        tap(more);
        assertNotNull("the next page", text(decor, "요리 124"));
        assertNull(text(decor, "요리 123"));
        Button rest = chip(decor, "124개 더 보기"); assertNotNull(rest);
        View scroller = rest; while (!(scroller instanceof android.widget.ScrollView) && scroller.getParent() instanceof View p) scroller = p;
        int[] at = new int[2], top = new int[2]; rest.getLocationInWindow(at); scroller.getLocationInWindow(top);
        scroller.scrollBy(0, at[1] - top[1] - scroller.getHeight() / 2); idle();
        shotScreen(a, "mytube_list_long_phone");
        assertEquals("every video kept", 204, book.pinned(shelf.cook().id()).size());
        assertEquals("the first saved still there", "김치찌개 끓이는 법", book.pinned(shelf.cook().id()).get(203).title());
        assertEquals("every channel kept", 22, book.sources(shelf.cook().id()).size());
        assertEquals("the first channel still there", "/@cook1", book.sources(shelf.cook().id()).get(0).path());
    }

    /**
     * 라이브만 보기 turned off while the check it started is still running: the list shows its saved videos once that check ends,
     * not the broadcasts that check found (검토: the off came while refreshing, so it was dropped, and the finished check wrote its
     * broadcasts with a fresh time). YouTube is a stand-in here that holds the channel's page until it is let go.
     */
    @Test @Config(qualifiers = PHONE) public void liveOffDuringItsCheckShowsTheSavedVideos() throws Exception {
        Shelf shelf = shelf();
        try (HeldYouTube youtube = new HeldYouTube()) {
            MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
            youtube.hold = true;
            assertTrue(chip(decor, "운동").performLongClick()); settle();
            tapText(decorOf(latest()), "라이브만 보기 켜기 · 지금 꺼짐");
            assertTrue("the check reached YouTube", until(() -> youtube.held.get() > 0));
            assertTrue(chip(decor, "● 운동").performLongClick()); settle();
            tapText(decorOf(latest()), "라이브만 보기 끄기 · 지금 켜짐");
            assertFalse("off", book().liveWatch(shelf.gym().id()));
            youtube.letGo();
            assertTrue("the checks ended", until(() -> !checking(a)));
            settle();
            assertEquals("its saved videos shown", List.of("하루 10분 스쿼트", "런지 기초 자세"), titles(book().videos(shelf.gym().id())));
            assertNotNull("on the screen", text(decor, "하루 10분 스쿼트"));
            assertNull(text(decor, "비어 있어요 · 영상의 ‘저장’을 길게 누르면 이 목록을 골라 넣어요"));
        }
    }
    /** Runs the main looper until it holds (or 10 seconds go by). */
    static boolean until(java.util.function.BooleanSupplier done) {
        for (int i = 0; i < 400; i++) { idle(); if (done.getAsBoolean()) return true; try { Thread.sleep(25); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; } }
        return done.getAsBoolean();
    }
    @SuppressWarnings("unchecked")
    static boolean checking(MyTubeActivity a) {
        try { java.lang.reflect.Field jobs = MyTubeActivity.class.getDeclaredField("feedJobs"); jobs.setAccessible(true); return !((java.util.Map<String, ?>) jobs.get(a)).isEmpty(); }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    /**
     * A stand-in for the network while a test runs: every request goes through a proxy here. www.youtube.com's pages are held
     * while hold is on, until letGo, then refused (502) like everything else, which is refused at once (thumbnails …).
     */
    static final class HeldYouTube implements AutoCloseable {
        final java.net.ServerSocket server = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        final java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger held = new java.util.concurrent.atomic.AtomicInteger();
        final java.net.ProxySelector before = java.net.ProxySelector.getDefault();
        volatile boolean hold;
        HeldYouTube() throws Exception {
            // A host remembered as unknown by an earlier test would skip the proxy (DirectHttps).
            java.lang.reflect.Field direct = dev.jun.gyeot.core.DirectHttps.class.getDeclaredField("DIRECT"); direct.setAccessible(true);
            ((java.util.Set<?>) direct.get(null)).clear();
            Thread accept = new Thread(() -> {
                while (!server.isClosed()) {
                    try { java.net.Socket s = server.accept(); Thread t = new Thread(() -> serve(s)); t.setDaemon(true); t.start(); }
                    catch (java.io.IOException closed) { return; }
                }
            }, "held-youtube"); accept.setDaemon(true); accept.start();
            java.net.Proxy proxy = new java.net.Proxy(java.net.Proxy.Type.HTTP, new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), server.getLocalPort()));
            java.net.ProxySelector.setDefault(new java.net.ProxySelector() {
                @Override public List<java.net.Proxy> select(java.net.URI uri) { return List.of(proxy); }
                @Override public void connectFailed(java.net.URI uri, java.net.SocketAddress at, java.io.IOException e) {}
            });
        }
        private void serve(java.net.Socket s) {
            try (s) {
                java.io.InputStream in = s.getInputStream(); StringBuilder head = new StringBuilder(); int c;
                while ((c = in.read()) >= 0) { head.append((char) c); if (head.toString().endsWith("\r\n\r\n")) break; }
                if (hold && head.toString().startsWith("CONNECT www.youtube.com")) { held.incrementAndGet(); go.await(20, java.util.concurrent.TimeUnit.SECONDS); }
                s.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                s.getOutputStream().flush();
            } catch (Exception ignored) {}
        }
        void letGo() { go.countDown(); }
        @Override public void close() throws Exception { go.countDown(); java.net.ProxySelector.setDefault(before); server.close(); }
    }

    // ── 마이튜브 AI ─────────────────────────────────────────────────────────────
    static String act(MyTubeActivity a, JSONObject action) { String[] said = {null}; a.act(action, s -> said[0] = s); settle(); return said[0]; }
    @Test @Config(qualifiers = PHONE) public void theAiMakesAListAndLeavesJunsListsAlone() throws Exception {
        Shelf shelf = shelf(); MyTubeActivity a = open(); View decor = a.getWindow().getDecorView();
        String said = act(a, new JSONObject().put("do", "list_create").put("name", "스트레칭"));
        assertTrue(said, said.startsWith("‘스트레칭’ 목록을 만들었어요"));
        MyTube.Feed made = book().list("스트레칭"); assertNotNull(made); assertTrue("asked for by 준: his", book().mine(made.id()));
        assertNotNull("shown", text(decor, "스트레칭 · 저장 목록"));
        assertEquals("‘스트레칭’ 목록은 이미 있어요", act(a, new JSONObject().put("do", "list_create").put("name", "스트레칭")));
        assertEquals("a 저장 목록 asked as a feed is a list", "‘스트레칭’ 목록은 이미 있어요", act(a, new JSONObject().put("do", "feed_create").put("name", "스트레칭").put("kind", "SAVED")));
        // Nothing gathered into a list: what it holds is not the AI's to rewrite.
        assertEquals("저장 목록 ‘운동’에는 직접 저장한 영상만 담겨요 · 바꿀 수 있는 건 이름이에요", act(a, new JSONObject().put("do", "feed_edit").put("feed", "운동").put("about", "스쿼트 빼 줘")));
        // A near name never lands on 준's list.
        assertEquals("‘운동 영상’ 피드를 찾지 못했어요", act(a, new JSONObject().put("do", "feed_edit").put("feed", "운동 영상").put("name", "헬스")));
        // His list renamed only once he says so.
        String[] told = {null};
        a.act(new JSONObject().put("do", "feed_edit").put("feed", "운동").put("name", "헬스"), s -> told[0] = s); settle();
        Dialog ask = latest(); assertTrue(ask instanceof AlertDialog); PopupMenuTests.asThePhoneMeasures(a, ask); PopupMenuTests.shot(a, ask, "mytube_list_ai_rename_phone");
        ((AlertDialog) ask).getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); settle();
        assertEquals("‘운동’ 목록 이름은 그대로 뒀어요", told[0]);
        assertEquals("운동", book().feed(shelf.gym().id()).name());
        // Deleting is always asked.
        a.act(new JSONObject().put("do", "feed_delete").put("feed", "요리"), s -> told[0] = s); settle();
        Dialog del = latest(); assertTrue(del instanceof AlertDialog);
        ((AlertDialog) del).getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); settle();
        assertEquals("‘요리’ 목록은 그대로 뒀어요", told[0]);
        assertNotNull(book().feed(shelf.cook().id()));
        // A list the AI named while saving it renames at once.
        String renamed = act(a, new JSONObject().put("do", "feed_edit").put("feed", "저장").put("name", "나중에 볼 영상"));
        assertEquals("‘저장’ 목록 이름을 ‘나중에 볼 영상’(으)로 바꿨어요", renamed);
        assertTrue(MyTube.ACTIONS.contains("list_create"));
    }
}
