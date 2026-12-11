package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.jun.gyeot.core.SettingsIndex;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * Finding what is hidden (준: "메타레이더 어디갔어", "메뉴가 숨겨져있어서 찾을수가 없다", "내목소리 인식하는 모델 어디갔어",
 * "그걸 찾을 수가 없네 설정할수가 없다"): 음성조작's 내 목소리만 듣기 sat at the foot of 설정 → 음성조작 모드 and 설정 검색 did not know
 * it; 메타 레이더 was only the last icon in the home's shortcut row, under App Library. Now the search finds the voice by its
 * names and a tap opens its page scrolled to it, and the ☰ menu has 메타 레이더.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsFindTests {
    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static List<String> shownTexts(View root) {
        List<String> out = new ArrayList<>();
        find(root, x -> { if (x instanceof TextView t && x.isShown()) out.add(t.getText().toString()); return false; });
        return out;
    }
    private static TextView text(View root, String exact) { return (TextView) find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().equals(exact)); }
    private static View clickable(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; return v; }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "settings-find"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private static List<String> titles(String query) { return SettingsIndex.find(query).stream().map(r -> r.entry().title()).toList(); }

    @Test public void theSearchKnowsTheOwnersVoice() {
        for (String q : new String[] {"내 목소리", "내목소리"})
            assertTrue(q + ": " + titles(q), titles(q).contains("내 목소리만 듣기") && titles(q).contains("내 목소리 등록"));
        assertEquals("목소리 등록", "내 목소리 등록", titles("목소리 등록").get(0));
        // '목소리' alone lists the voice's rows and 음성 대화 · 조작 (목소리와 대화 and 음성조작 모드 in one page now).
        assertTrue(titles("목소리").toString(), titles("목소리").contains("음성 대화 · 조작") && titles("목소리").contains("내 목소리만 듣기"));
        // Other words for it, and the old pages' names: the page.
        for (String q : new String[] {"화자", "목소리 인식", "옆 사람", "목소리와 대화", "음성조작 모드", "디시전"}) assertTrue(q + ": " + titles(q), titles(q).contains("음성 대화 · 조작"));
        // 통역 · 받아쓰기 apart (준: "통역과 받아쓰기 등은 따로").
        assertEquals("통역 · 받아쓰기", titles("통역").get(0));
        // 디시전: the page that holds every decision model first (2026-12-08), 폰 조작 디시전 still found.
        assertEquals("디시전", titles("디시전").get(0));
        assertTrue(titles("디시전").toString(), titles("디시전").contains("폰 조작 디시전"));
        // 퍼레's own 내 목소리 is outside 설정: a guide says where.
        SettingsIndex.Result buddy = SettingsIndex.find("내 목소리").stream().filter(r -> r.entry().kind() == SettingsIndex.Kind.GUIDE).findFirst().orElse(null);
        assertNotNull("퍼레's voice: " + titles("내 목소리"), buddy);
        assertTrue(buddy.subtitle(), buddy.subtitle().contains("화면 꾸미기") && buddy.subtitle().contains("내 목소리"));
        // Every setting's page exists.
        java.util.Set<String> pages = org.robolectric.util.ReflectionHelpers.getStaticField(MainActivity.class, "SETTINGS_PAGES");
        for (SettingsIndex.Entry e : SettingsIndex.ENTRIES) if (e.kind() != SettingsIndex.Kind.GUIDE) assertTrue(e.page(), pages.contains(e.page()));
    }

    @Test @Config(qualifiers = "w411dp-h891dp") public void aTapOpensItsPageAtItOnThePhone() throws Exception { opens("phone"); }
    @Test @Config(qualifiers = "w841dp-h701dp") public void aTapOpensItsPageAtItOnTheFold() throws Exception { opens("fold"); }
    private void opens(String size) throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2)).setup().get();
        settle(a);
        View root = a.getWindow().getDecorView();
        EditText search = (EditText) find(root, x -> x instanceof EditText e && e.isShown() && String.valueOf(e.getTag()).startsWith("search:설정 검색"));
        assertNotNull("설정 검색: " + shownTexts(root), search);
        search.setText("내 목소리"); settle(a);
        TextView result = text(root, "내 목소리만 듣기");
        assertNotNull("found: " + shownTexts(root), result);
        assertNotNull("its enrolling too", text(root, "내 목소리 등록"));
        shot(root, size + "_search");
        assertTrue(clickable(result).performClick()); settle(a);
        root = a.getWindow().getDecorView();
        assertTrue("음성조작 모드 opened: " + shownTexts(root), shownTexts(root).contains("할 일 고르는 AI"));
        ScrollView scroll = (ScrollView) find(root, x -> x instanceof ScrollView s && s.isShown() && find(s, y -> y instanceof TextView t && "할 일 고르는 AI".equals(t.getText().toString())) != null);
        // The section's header is on screen, near the top: no scrolling to find it.
        TextView header = (TextView) find(root, x -> x instanceof TextView t && x.isShown() && "내 목소리만 듣기".equals(t.getText().toString()) && !x.isClickable() && !(x.getParent() instanceof View p && p.isClickable()));
        assertNotNull("the section: " + shownTexts(root), header);
        Rect seen = new Rect(); boolean visible = header.getGlobalVisibleRect(seen);
        int[] at = new int[2]; header.getLocationOnScreen(at); int[] box = new int[2]; scroll.getLocationOnScreen(box);
        float dp = root.getResources().getDisplayMetrics().density;
        assertTrue("on screen (" + size + "): y " + at[1] + " in " + box[1] + "+" + scroll.getHeight() + " · scrolled " + scroll.getScrollY(), visible && at[1] >= box[1] && at[1] + header.getHeight() <= box[1] + scroll.getHeight());
        assertTrue("near the top: " + (at[1] - box[1]) / dp + "dp", at[1] - box[1] <= 80 * dp || scroll.getScrollY() == scroll.getChildAt(0).getHeight() - scroll.getHeight());
        shot(root, size + "_owner_voice");
    }

    @Test @Config(qualifiers = "w411dp-h891dp") public void theMenuOpensTheRadar() {
        assertTrue(List.of(MainNavigation.LABELS).contains("메타 레이더"));
        assertEquals(MainNavigation.IDS.length, MainNavigation.LABELS.length);
        assertEquals(MainNavigation.IDS.length, MainNavigation.ICONS.length);
        int i = List.of(MainNavigation.IDS).indexOf("radar");
        assertEquals("메타 레이더", MainNavigation.LABELS[i]);
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "chat")).setup().get();
        MainNavigation.open(a, "radar");
        Intent next = shadowOf(a).getNextStartedActivity();
        assertNotNull("started", next);
        assertEquals(MetaRadarActivity.class.getName(), next.getComponent().getClassName());
    }
}
