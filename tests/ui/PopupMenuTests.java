package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;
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
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * The app's menus drop from the button that opened them as one small card (Ui.Menu on BrowserPopup: rows 42dp, about 300dp
 * wide), each item on one line, on a phone and on an unfolded Fold (준's screenshot: 작업창's ⋯ opened an AlertDialog about
 * 200 px wide in the middle of the Fold's 1856 px screen, far from the ⋯, every item over 2 to 4 lines: "오류나는 팝업메뉴",
 * "컴팩트하지 않은 팝업메뉴 및 버튼 여전히 존재"). The pictures the tests draw are in build/ui-verification (popup_*.png).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PopupMenuTests {
    /**
     * An unfolded Fold (1856 px wide) at a smaller screen zoom (843dp: 준's screenshot, the dialog_soft-w840dp margins of 240dp a
     * side) and at 420dpi (707dp), and a phone. Android measures a dialog window first at 580dp on a screen this large (320dp on a
     * phone), so the old margins left a card of 100dp (843dp) or 340dp (707dp).
     */
    static final String FOLD = "w843dp-h897dp-night-352dpi", FOLD_420 = "w707dp-h822dp-night-420dpi", PHONE = "w411dp-h891dp-xxhdpi";

    static View find(View v, java.util.function.Predicate<View> p) {
        if (p.test(v)) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View f = find(g.getChildAt(i), p); if (f != null) return f; }
        return null;
    }
    static View described(View root, String description) { return find(root, v -> v.isShown() && description.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())); }
    static View text(View root, String words) { return find(root, v -> v instanceof TextView t && v.isShown() && words.contentEquals(t.getText())); }
    static List<TextView> texts(View root) {
        List<TextView> out = new ArrayList<>();
        java.util.function.Consumer<View> walk = new java.util.function.Consumer<>() { public void accept(View v) {
            if (!v.isShown()) return;
            if (v instanceof TextView t && t.getText().length() > 0) out.add(t);
            if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) accept(g.getChildAt(i));
        } };
        walk.accept(root); return out;
    }
    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    /** An AlertDialog as the app builds one (Ui.dialog); on the code before it, Android's own builder. */
    static android.app.AlertDialog.Builder dialog(Activity a) {
        try { return (android.app.AlertDialog.Builder) Ui.class.getDeclaredMethod("dialog", android.content.Context.class).invoke(null, a); }
        catch (ReflectiveOperationException none) { return new android.app.AlertDialog.Builder(a); }
    }
    /** Where a dialog's window sits on the screen, as its own attributes place it (a centered dialog: the middle). */
    static Rect bounds(Activity a, Dialog d) {
        WindowManager.LayoutParams p = d.getWindow().getAttributes(); View decor = d.getWindow().getDecorView();
        View root = a.getWindow().getDecorView(); int w = decor.getWidth(), h = decor.getHeight();
        boolean left = (p.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.LEFT, top = (p.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP;
        int x = left ? p.x : (root.getWidth() - w) / 2 + p.x, y = top ? p.y : (p.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? root.getHeight() - h - p.y : (root.getHeight() - h) / 2 + p.y;
        return new Rect(x, y, x + w, y + h);
    }
    static Rect onScreen(View v) { int[] at = new int[2]; v.getLocationOnScreen(at); return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight()); }
    /** The screen with the dialog over it where its window is, as the phone shows it. */
    static File shot(Activity a, Dialog d, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); root.draw(c); c.drawColor(0x33000000);
        Rect at = bounds(a, d); c.save(); c.translate(at.left, at.top); d.getWindow().getDecorView().draw(c); c.restore();
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        File file = new File(dir, name + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        return file;
    }
    /** A compact menu at its anchor: a Ui.Sheet menu, about 300dp wide, right under (or over) the anchor at its right end, rows of 42dp, each line one line. */
    static void compactAt(Activity a, Dialog d, View anchor, String... rows) {
        float dp = a.getResources().getDisplayMetrics().density;
        assertTrue("a menu of the app (Ui.Menu), not " + d.getClass().getName(), d instanceof Ui.Sheet);
        Rect at = bounds(a, d), button = onScreen(anchor);
        assertTrue("about 300dp wide, not " + at.width() / dp, at.width() >= 280 * dp && at.width() <= 340 * dp);
        boolean under = at.top >= button.bottom && at.top - button.bottom <= 16 * dp, over = at.bottom <= button.top && button.top - at.bottom <= 16 * dp;
        assertTrue("at its button " + button + ", not " + at, under || over);
        // Its right end at the button's; a button too near the left for that has the card start where it starts (at the
        // window's edge it lay over the fold's rail, away from the chip pressed). Kept 8dp inside the screen.
        int screen = a.getWindow().getDecorView().getWidth(), gap = Math.round(8 * dp);
        int from = button.right - at.width() < gap ? button.left : button.right - at.width(), x = Math.max(gap, Math.min(from, screen - gap - at.width()));
        assertTrue("its right end at the button's, or its start at the button's start " + button + ", not " + at, Math.abs(at.left - x) <= 2 * dp + 1);
        View decor = d.getWindow().getDecorView();
        for (String row : rows) {
            TextView t = (TextView) text(decor, row); assertNotNull(row, t);
            assertEquals("one line: " + row, 1, t.getLineCount());
            View line = t; while (!(line instanceof Ui.ListRow) && line.getParent() instanceof View p) line = p;
            assertTrue("a row of 42dp: " + row + " " + line.getHeight() / dp, line.getHeight() <= Math.round(43 * dp));
        }
        Ui.Sheet sheet = (Ui.Sheet) d;
        assertEquals("the title on one line", 1, sheet.heading.getLineCount());
    }
    static String room(String title) throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication(); String[] id = {""};
        app.store().changeWorks(list -> { JSONObject t = dev.jun.gyeot.core.WorkBook.create(list, title, System.currentTimeMillis()); id[0] = t.optString("id"); return null; });
        return id[0];
    }
    static final String[] WORK_ROWS = {"이름 바꾸기", "맨 위에 고정", "AI로 다시 분류", "이 요청 예약하기", "기억 사용 끄기 · 지금 켜짐", "지우기"};

    private void workMenu(String name) throws Exception {
        String id = room("Myaide 홈 전환 끊김");
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra("tab", 3).putExtra("work", id)).setup().get(); idle();
        View more = described(a.getWindow().getDecorView(), "대화 메뉴"); assertNotNull("the bar's ⋯", more);
        assertTrue(more.performClick()); idle();
        Dialog d = ShadowDialog.getLatestDialog(); assertNotNull("the menu", d); assertTrue(d.isShowing());
        File picture = shot(a, d, name);
        compactAt(a, d, more, WORK_ROWS);
        assertNotNull("the room's title", text(d.getWindow().getDecorView(), "Myaide 홈 전환 끊김"));
        // 분류 바꾸기 opens its choices from the same ⋯.
        View file = text(d.getWindow().getDecorView(), "분류 바꾸기 · " + dev.jun.gyeot.core.Sessions.emoji("기타") + " 기타");
        assertNotNull("분류 바꾸기 with where it is filed", file);
        while (!file.isClickable() && file.getParent() instanceof View p) file = p;
        assertTrue(file.performClick()); idle();
        assertFalse("the menu closed first", d.isShowing());
        Dialog filing = ShadowDialog.getLatestDialog(); assertNotSame(d, filing);
        shot(a, filing, name + "_filing");
        compactAt(a, filing, more, "AI에게 맡기기");
        assertTrue(picture.length() > 0);
    }
    @Test @Config(qualifiers = FOLD) public void workMenuOnAFold() throws Exception { workMenu("popup_work_menu_fold"); }
    @Test @Config(qualifiers = PHONE) public void workMenuOnAPhone() throws Exception { workMenu("popup_work_menu_phone"); }

    /** Held in the list, a conversation's menu drops from its row (the right end), not the middle of the screen. */
    @Test @Config(qualifiers = FOLD) public void heldRowMenuOnAFold() throws Exception {
        room("Myaide 홈 전환 끊김");
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra("tab", 3)).setup().get(); idle();
        View name = text(a.getWindow().getDecorView(), "Myaide 홈 전환 끊김"); assertNotNull("the room in the list", name);
        View row = name; while (!row.isLongClickable() && row.getParent() instanceof View p) row = p;
        assertTrue(row.performLongClick()); idle();
        Dialog d = ShadowDialog.getLatestDialog(); shot(a, d, "popup_work_row_fold");
        compactAt(a, d, row, WORK_ROWS);
    }

    /**
     * What is still an AlertDialog (a question to confirm) is a card about 300dp wide on a Fold too: the window-width margins
     * (drawable-w600dp … dialog_soft, 120 to 480dp a side) made it 80dp wide on the phone, which measures a dialog at 320dp first.
     */
    @Test @Config(qualifiers = FOLD) public void aQuestionIsACardOnAFold() throws Exception {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get(); idle();
        android.app.AlertDialog d = dialog(a).setMessage("‘Myaide 홈 전환 끊김’ 대화를 지울까요? 받은 파일은 다운로드 폴더에, 그림은 갤러리에 그대로 남아요.")
            .setNegativeButton("취소", null).setPositiveButton("지우기", null).create();
        d.show(); idle(); asThePhoneMeasures(a, d);
        float dp = a.getResources().getDisplayMetrics().density;
        View panel = ((ViewGroup) d.getWindow().getDecorView()).getChildAt(0);
        shot(a, d, "popup_question_fold");
        assertTrue("the window 360dp at most, not " + d.getWindow().getDecorView().getWidth() / dp, d.getWindow().getDecorView().getWidth() <= Math.round(360 * dp));
        assertTrue("the card 280dp or more, not " + panel.getWidth() / dp, panel.getWidth() >= 280 * dp);
    }

    /**
     * How the phone lays out a dialog: Android measures a WRAP_CONTENT dialog window at config_prefDialogWidth (320dp) first
     * and keeps that when nothing reports it too small (ViewRootImpl.measureHierarchy). Robolectric lays it out across the
     * whole window instead, which hid the 80dp card of 준's screenshot.
     */
    static void asThePhoneMeasures(Activity a, Dialog d) {
        android.util.TypedValue v = new android.util.TypedValue();
        a.getResources().getValue(android.content.res.Resources.getSystem().getIdentifier("config_prefDialogWidth", "dimen", "android"), v, true);
        int base = (int) v.getDimension(a.getResources().getDisplayMetrics()), full = a.getWindow().getDecorView().getWidth(), high = a.getWindow().getDecorView().getHeight();
        View decor = d.getWindow().getDecorView(); int width = base, set = d.getWindow().getAttributes().width;
        if (set > 0) {
            // A window given its width is measured at that width (only WRAP_CONTENT gets the preferred-width try).
            decor.measure(View.MeasureSpec.makeMeasureSpec(set, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.AT_MOST));
            decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight()); return;
        }
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.AT_MOST));
        if ((decor.getMeasuredWidthAndState() & View.MEASURED_STATE_TOO_SMALL) != 0) {
            width = (base + full) / 2;
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.AT_MOST));
            if ((decor.getMeasuredWidthAndState() & View.MEASURED_STATE_TOO_SMALL) != 0)
                decor.measure(View.MeasureSpec.makeMeasureSpec(full, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.AT_MOST));
        }
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
    }
    /**
     * Whatever is still an AlertDialog list (none of the app's menus; a guard for the theme) stays readable on a Fold as the phone
     * measures it: the card 280dp or more and each item on one line. With dialog_soft's window-width margins (w840dp: 240dp a
     * side) the phone's 580dp window left a 100dp card, the items of 작업창's menu over 2 to 4 lines (준's screenshot).
     */
    private void alertDialogList(String name) throws Exception {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get(); idle();
        String[] items = {"이름 바꾸기", "분류 바꾸기 (지금 💻 코딩·개발)", "맨 위에 고정", "AI로 다시 분류", "이 요청 예약하기", "기억 사용 끄기 (지금 켜짐)", "지우기"};
        android.app.AlertDialog d = dialog(a).setTitle("Myaide 홈 전환 끊김").setItems(items, (x, w) -> {}).create();
        d.show(); idle(); asThePhoneMeasures(a, d);
        float dp = a.getResources().getDisplayMetrics().density;
        View panel = ((ViewGroup) d.getWindow().getDecorView()).getChildAt(0);
        shot(a, d, name);
        assertTrue("the card 280dp or more, not " + panel.getWidth() / dp, panel.getWidth() >= 280 * dp);
        assertTrue("the window 360dp at most, not " + d.getWindow().getDecorView().getWidth() / dp, d.getWindow().getDecorView().getWidth() <= Math.round(360 * dp));
        for (String item : items) { TextView t = (TextView) text(d.getWindow().getDecorView(), item); assertNotNull(item, t); assertEquals("one line: " + item, 1, t.getLineCount()); }
    }
    @Test @Config(qualifiers = FOLD) public void anAlertDialogListAsThePhoneShowsItOnAFold() throws Exception { alertDialogList("popup_alertdialog_fold"); }
    @Test @Config(qualifiers = FOLD_420) public void anAlertDialogListAsThePhoneShowsItOnAFoldAt420dpi() throws Exception { alertDialogList("popup_alertdialog_fold_420dpi"); }

    /** 갤러리: 전체 · 사진 · 동영상 a switcher at the end of the count's line (not a 48dp bar), a picture held opens its menu at it. */
    private void gallery(String name) throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication(); long now = System.currentTimeMillis();
        app.store().changeGallery(list -> {
            dev.jun.gyeot.core.Gallery.add(list, dev.jun.gyeot.core.Gallery.entry("pic1", "", "a.png", "봄 느낌 카페 포스터", "", "", "", "", now, 0, 512, 512, null, false));
            dev.jun.gyeot.core.Gallery.add(list, dev.jun.gyeot.core.Gallery.entry("pic2", "", "b.png", "바다 위 등대, 수채화", "", "", "", "", now - 1000, 0, 512, 512, null, false));
            return null; });
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra("tab", 4)).setup().get(); idle();
        float dp = a.getResources().getDisplayMetrics().density; View decor = a.getWindow().getDecorView();
        View all = text(decor, "전체"); assertNotNull("the media switcher", all);
        View track = (View) all.getParent();
        assertTrue("a 34dp switcher, not a 48dp bar: " + track.getHeight() / dp, track.getHeight() <= 42 * dp);
        assertSame("at the end of the count's line", text(decor, "사진 2 · 동영상 0").getParent(), track.getParent());
        View tile = described(decor, "이미지: 봄 느낌 카페 포스터"); assertNotNull("the picture", tile);
        assertTrue(tile.performLongClick()); idle();
        Dialog d = ShadowDialog.getLatestDialog(); shot(a, d, name);
        compactAt(a, d, tile, "즐겨찾기", "앨범에 넣기", "이어서 고치기 (ChatGPT)", "공유", "지우기");
    }
    @Test @Config(qualifiers = FOLD) public void galleryOnAFold() throws Exception { gallery("popup_gallery_fold"); }
    @Test @Config(qualifiers = PHONE) public void galleryOnAPhone() throws Exception { gallery("popup_gallery_phone"); }

    /** 내 휴대폰: the places as list rows (not 118dp tiles); the explorer's 위치 · 정렬 · 더보기 small chips, 더보기's menu at it. */
    private void phone(String name) throws Exception {
        Activity a = Robolectric.buildActivity(FileExplorerActivity.class).setup().get(); idle();
        float dp = a.getResources().getDisplayMetrics().density; View decor = a.getWindow().getDecorView();
        View files = text(decor, "파일 탐색기"); assertNotNull(files);
        View row = files; while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p;
        assertTrue("a list row, not a big tile", row instanceof Ui.ListRow);
        assertTrue("a list row (58dp, its two lines 68dp), not a 118dp tile: " + row.getHeight() / dp, row.getHeight() <= 72 * dp);
        shotScreen(a, name);
        assertTrue(row.performClick()); idle();
        View more = text(decor, "더보기"); assertNotNull("더보기", more);
        assertTrue("a small chip (36dp), not a 48dp button: " + more.getHeight() / dp, more.getHeight() <= 40 * dp);
        assertTrue("as wide as its word, not a third of the screen: " + more.getWidth() / dp, more.getWidth() <= 120 * dp);
        assertTrue(more.performClick()); idle();
        Dialog d = ShadowDialog.getLatestDialog(); shot(a, d, name + "_more");
        compactAt(a, d, more, "새로고침", "저장 위치 설정", "작업 기록");
    }
    @Test @Config(qualifiers = FOLD) public void phoneOnAFold() throws Exception { phone("popup_phone_fold"); }
    @Test @Config(qualifiers = PHONE) public void phoneOnAPhone() throws Exception { phone("popup_phone_phone"); }

    /** 메인 대화: its ⋯ and + open their menus at the buttons (Ui.popup), not as sheets across the bottom. */
    private void mainChat(String name) throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "chat")).setup().get(); idle();
        View decor = a.getWindow().getDecorView();
        View plus = described(decor, "작업과 도구"); assertNotNull("the composer's +", plus);
        assertTrue(plus.performClick()); idle();
        Dialog tools = ShadowDialog.getLatestDialog(); shot(a, tools, name + "_tools");
        compactAt(a, tools, plus);
        tools.dismiss(); idle();
        View more = described(decor, "대화 메뉴"); assertNotNull("the chat's ⋯", more);
        assertTrue(more.performClick()); idle();
        Dialog menu = ShadowDialog.getLatestDialog(); assertNotSame(tools, menu); shot(a, menu, name);
        compactAt(a, menu, more);
    }
    @Test @Config(qualifiers = FOLD) public void mainChatOnAFold() throws Exception { mainChat("popup_main_chat_fold"); }
    @Test @Config(qualifiers = PHONE) public void mainChatOnAPhone() throws Exception { mainChat("popup_main_chat_phone"); }

    /**
     * Where the phone puts a window: Robolectric puts every window at its x and y and ignores its gravity, so a sheet across the
     * bottom (Ui.Sheet) sits at the top of its screen. Placed where the phone shows it (bounds), the rows inside it are on the
     * screen where the phone has them (getLocationOnScreen).
     */
    static void asThePhonePlaces(Activity a, Dialog d) {
        Rect at = bounds(a, d); WindowManager.LayoutParams p = d.getWindow().getAttributes();
        p.gravity = Gravity.TOP | Gravity.LEFT; p.x = at.left; p.y = at.top; d.getWindow().setAttributes(p); idle();
        int[] on = new int[2]; d.getWindow().getDecorView().getLocationOnScreen(on);
        assertEquals("the sheet where the phone shows it", at.top, on[1]);
    }
    /** The screen with each dialog over it where its window is (a sheet, then the card opened from it). */
    static File shotAll(Activity a, String name, Dialog... dialogs) throws Exception {
        View root = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); root.draw(c);
        for (Dialog d : dialogs) { c.drawColor(0x33000000); Rect at = bounds(a, d); c.save(); c.translate(at.left, at.top); d.getWindow().getDecorView().draw(c); c.restore(); }
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        File file = new File(dir, name + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        return file;
    }

    /**
     * A choice row inside a sheet (음성 대화 → 목소리, a list with notes: ‘한울 · 한국어 · 최신’) opens its card at that row on the
     * screen. The row's place was read in the sheet's own window, which sits at the bottom of the screen, so the card came out
     * about 260dp above its row on a phone (검토: "choiceRow card opens far from its row when the row is inside a bottom sheet").
     * The list is taller than the room on either side of the row: the card takes the side with more room and its rows scroll.
     */
    private void voiceRow(String name) throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "chat")).setup().get(); idle();
        AppStore store = ((GyeotApp) a.getApplication()).store();
        store.settings.edit().putString("voiceChatKind", "GPT").apply();
        VoiceBar bar = new VoiceBar(a, store, new Ui(a), "chat", () -> VoiceTargets.chat(store));
        bar.settings(""); idle();
        Dialog settings = ShadowDialog.getLatestDialog(); assertNotNull("음성 대화 settings", settings);
        asThePhonePlaces(a, settings);
        View voice = text(settings.getWindow().getDecorView(), "목소리"); assertNotNull("the 목소리 row", voice);
        View row = voice; while (!(row instanceof Ui.ListRow) && row.getParent() instanceof View p) row = p;
        assertTrue(row.performClick()); idle();
        Dialog card = ShadowDialog.getLatestDialog(); assertNotSame("the voices' card", settings, card);
        File picture = shotAll(a, name, settings, card);
        assertNotNull("its voices", text(card.getWindow().getDecorView(), "한울"));
        compactAt(a, card, row);
        assertTrue(picture.length() > 0);
    }
    @Test @Config(qualifiers = PHONE) public void aChoiceInASheetOpensAtItsRowOnAPhone() throws Exception { voiceRow("popup_sheet_row_phone"); }
    @Test @Config(qualifiers = FOLD) public void aChoiceInASheetOpensAtItsRowOnAFold() throws Exception { voiceRow("popup_sheet_row_fold"); }

    /**
     * 메인 대화 ⋯ → 저장된 기억·제약: the card keeps the sheet's own action at its foot (보관·전송 안내 opens how talks and
     * memories are kept). Opened as a card, the whole foot was hidden with the unused 완료 button, and that action with it
     * (검토: "'보관·전송 안내' button vanishes from the 기억·제약 sheet").
     */
    private void memories(String name) throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "chat")).setup().get(); idle();
        View decor = a.getWindow().getDecorView();
        View more = described(decor, "대화 메뉴"); assertNotNull("the chat's ⋯", more);
        assertTrue(more.performClick()); idle();
        Dialog menu = ShadowDialog.getLatestDialog();
        View kept = text(menu.getWindow().getDecorView(), "저장된 기억·제약"); assertNotNull("저장된 기억·제약", kept);
        while (!kept.isClickable() && kept.getParent() instanceof View p) kept = p;
        assertTrue(kept.performClick()); idle();
        Dialog card = ShadowDialog.getLatestDialog(); assertNotSame("the 기억·제약 card", menu, card);
        File picture = shot(a, card, name);
        View privacy = text(card.getWindow().getDecorView(), "보관·전송 안내");
        assertNotNull("보관·전송 안내 at the card's foot", privacy);
        compactAt(a, card, more);
        Ui.Sheet sheet = (Ui.Sheet) card;
        assertEquals("no 완료 button: the foot holds the sheet's own action", View.GONE, sheet.primary.getVisibility());
        assertTrue(privacy.performClick()); idle();
        assertFalse("the card closed first", card.isShowing());
        Dialog about = ShadowDialog.getLatestDialog(); assertNotSame(card, about);
        assertNotNull("how talks and memories are kept", text(about.getWindow().getDecorView(), "한 대화, 이어지는 기억"));
        assertTrue(picture.length() > 0);
    }
    @Test @Config(qualifiers = PHONE) public void memoriesKeepTheirFootOnAPhone() throws Exception { memories("popup_memories_phone"); }
    @Test @Config(qualifiers = FOLD) public void memoriesKeepTheirFootOnAFold() throws Exception { memories("popup_memories_fold"); }

    /**
     * A card's x and y count from under the status bar (and beside the cutout and a navigation bar at the side), as Android lays
     * out a dialog inside its window's bounds less the bars it fits (fitInsetsTypes, systemBars by default). Placed at its
     * button's screen y as it was, the card came out a status bar lower than the button on the phone. Robolectric has no
     * status bar, so the rule is checked here: BrowserPopup.origin.
     */
    @Test public void aCardCountsFromUnderTheStatusBar() throws Exception {
        java.lang.reflect.Method origin;
        try { origin = BrowserPopup.class.getDeclaredMethod("origin", Rect.class, android.graphics.Insets.class, int.class, android.graphics.Insets.class, boolean.class); }
        catch (NoSuchMethodException none) { fail("the card is placed at screen coordinates as if a dialog counted from the top of the screen"); return; }
        origin.setAccessible(true);
        int all = android.view.WindowInsets.Side.all();
        // Portrait: the status bar (84 px) over a cutout (80 px) at the top.
        android.graphics.Point portrait = (android.graphics.Point) origin.invoke(null, new Rect(0, 0, 1080, 2400), android.graphics.Insets.of(0, 84, 0, 126), all, android.graphics.Insets.of(0, 80, 0, 0), false);
        assertEquals(new android.graphics.Point(0, 84), portrait);
        // Landscape: the cutout on the left, the navigation bar on the right.
        android.graphics.Point landscape = (android.graphics.Point) origin.invoke(null, new Rect(0, 0, 2400, 1080), android.graphics.Insets.of(0, 63, 126, 0), all, android.graphics.Insets.of(80, 0, 0, 0), false);
        assertEquals(new android.graphics.Point(80, 63), landscape);
        // The lower app of a split screen: its own bounds on the screen, no status bar over it.
        android.graphics.Point split = (android.graphics.Point) origin.invoke(null, new Rect(0, 1220, 1080, 2400), android.graphics.Insets.of(0, 0, 0, 126), all, android.graphics.Insets.NONE, false);
        assertEquals(new android.graphics.Point(0, 1220), split);
        // A window that fits no bars and may draw over the cutout counts from its bounds.
        android.graphics.Point none = (android.graphics.Point) origin.invoke(null, new Rect(0, 0, 1080, 2400), android.graphics.Insets.of(0, 84, 0, 126), 0, android.graphics.Insets.of(0, 80, 0, 0), true);
        assertEquals(new android.graphics.Point(0, 0), none);
    }

    static void shotScreen(Activity a, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); root.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
}
