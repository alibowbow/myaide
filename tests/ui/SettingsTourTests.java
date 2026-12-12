package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.jun.gyeot.core.SettingsIndex;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 설정's whole map (준: "설정메뉴들 정리 좀 해줘 / 흩어진 메뉴 / 중복되는 메뉴 통합", "Ui ux 전수조사"): every page is opened and
 * drawn whole, on the phone and the opened fold, and its sections and everything a finger can press are written down
 * (build/ui-verification/settings-tour/outline_*.txt). The rules the tidy-up keeps, on a freshly installed app (rows that
 * need a connection are not there to be read):
 * the home's rows are the pages' own names, each once, in sections of two or more, and each opens the page of its name;
 * every page is reached from the home or from its parent, and a page that moved into another still opens by its old id, at
 * its section; a row is on one settings page only (a connection's generic rows and links to a page aside); what 설정's
 * search knows is really on the page it opens, under the section it names; a setting kept on another screen is listed on
 * 화면별 설정 and opens that screen or its sheet, from the list and from the search.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsTourTests {
    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private static File dir() { File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "settings-tour"); dir.mkdirs(); return dir; }
    /** The page as it scrolls, whole: what is under the fold too. */
    private static void shot(Activity a, String name) throws Exception {
        ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        View page = scroll.getChildAt(0);
        int w = Math.max(1, page.getWidth()), h = Math.max(1, Math.min(page.getHeight(), 14000));
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); page.draw(c);
        try (FileOutputStream out = new FileOutputStream(new File(dir(), name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        b.recycle();
    }
    private static String firstText(View v) {
        View t = find(v, x -> x instanceof TextView tv && x.getVisibility() == View.VISIBLE && !tv.getText().toString().isBlank());
        return t == null ? "" : ((TextView) t).getText().toString().strip();
    }
    /** One thing on a page: a section's header, or something a finger can press (its first words). */
    record Item(boolean header, String words) {}
    private static void walk(View v, List<Item> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView t && t.isAccessibilityHeading()) { out.add(new Item(true, t.getText().toString().strip())); return; }
        if (v.isClickable() && !(v instanceof EditText)) {
            String words = firstText(v);
            if (!words.isEmpty()) out.add(new Item(false, words));
            // A chip inside a row (실행, 지우기) is its own press.
            if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) inside(g.getChildAt(i), words, out);
            return;
        }
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), out);
    }
    private static void inside(View v, String rowWords, List<Item> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v.isClickable() && !(v instanceof EditText)) { String words = firstText(v); if (!words.isEmpty() && !words.equals(rowWords)) out.add(new Item(false, rowWords + " ▸ " + words)); }
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) inside(g.getChildAt(i), rowWords, out);
    }
    private static List<Item> items(Activity a) {
        ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        List<Item> out = new ArrayList<>(); walk(scroll.getChildAt(0), out); return out;
    }
    private static MainActivity open(String page) {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2).putExtra(MainActivity.SETTINGS_PAGE, page)).setup().get();
        settle(a); return a;
    }
    private static String title(MainActivity a) { TextView t = ReflectionHelpers.getField(a, "titleView"); return t.getText().toString(); }
    private static String shown(MainActivity a) { return ReflectionHelpers.getField(a, "settingsPage"); }
    private static Set<String> pages() { return new java.util.TreeSet<>(ReflectionHelpers.<Set<String>>getStaticField(MainActivity.class, "SETTINGS_PAGES")); }

    /** Every page drawn whole and written down, at this size. */
    private void tour(String size) throws Exception {
        StringBuilder outline = new StringBuilder(), lint = new StringBuilder();
        for (String page : pages()) {
            MainActivity a = open(page);
            String name = page.isEmpty() ? "home" : page;
            shot(a, size + "_" + name);
            outline.append("== ").append(name).append(" · ").append(title(a)).append(shown(a).equals(page) ? "" : "  (→ " + shown(a) + ")").append('\n');
            for (Item item : items(a)) outline.append(item.header() ? "[" + item.words() + "]" : "  - " + item.words().replace('\n', ' ')).append('\n');
            outline.append('\n');
            // What a look at the page would catch: text that ends in …, and things to press smaller than 32dp.
            float d = a.getResources().getDisplayMetrics().density; ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
            find(scroll, x -> {
                if (!x.isShown()) return false;
                if (x instanceof TextView t && !(x instanceof EditText) && t.getLayout() != null)
                    for (int line = 0; line < t.getLayout().getLineCount(); line++) if (t.getLayout().getEllipsisCount(line) > 0) { lint.append(name).append("\tcut\t").append(t.getText().toString().replace('\n', ' ')).append('\n'); break; }
                if (x.isClickable() && !(x instanceof EditText) && x.getWidth() > 0 && (x.getWidth() < 32 * d || x.getHeight() < 32 * d))
                    lint.append(name).append("\tsmall ").append(Math.round(x.getWidth() / d)).append('×').append(Math.round(x.getHeight() / d)).append("dp\t").append(firstText(x).isEmpty() ? String.valueOf(x.getContentDescription()) : firstText(x)).append('\n');
                return false;
            });
            a.finish();
        }
        Files.write(new File(dir(), "outline_" + size + ".txt").toPath(), outline.toString().getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir(), "lint_" + size + ".txt").toPath(), lint.toString().getBytes(StandardCharsets.UTF_8));
        // On a fresh install no settings page cuts what it says, and nothing to press is under 32dp (seven lines ended in … on the phone).
        assertEquals("cut off or too small to press (" + size + ")", "", lint.toString());
    }
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") public void everyPageIsDrawnOnThePhone() throws Exception { tour("phone"); }
    @Test @Config(qualifiers = "w841dp-h701dp-xhdpi") public void everyPageIsDrawnOnTheFold() throws Exception { tour("fold"); }

    // ── the rules ────────────────────────────────────────────────────────────────

    private static String pageTitle(String id) { return ReflectionHelpers.callStaticMethod(MainActivity.class, "pageTitle", ReflectionHelpers.ClassParameter.from(String.class, id)); }
    /** A page that is its own (not an old id that opens another page). */
    private static boolean own(String id) { return !id.isEmpty() && MainActivity.movedTo(id) == null; }
    /** The sections of a page in order, each with what can be pressed under it ("" before the first header). */
    private static Map<String, List<String>> sections(List<Item> items) {
        Map<String, List<String>> out = new LinkedHashMap<>(); String at = ""; out.put(at, new ArrayList<>());
        for (Item item : items) { if (item.header()) { at = item.words(); out.putIfAbsent(at, new ArrayList<>()); } else out.get(at).add(item.words()); }
        return out;
    }
    /** The home's sections (the title and 확인이 필요해요 aside): section → the rows' names. */
    private static Map<String, List<String>> home() {
        MainActivity a = open("");
        Map<String, List<String>> all = sections(items(a)); a.finish();
        all.remove(""); all.remove("설정"); all.remove("확인이 필요해요");
        return all;
    }
    /** The shown text that says exactly this (not the search box, which says what was typed into it). */
    private static TextView text(View root, String exact) { return (TextView) find(root, x -> x instanceof TextView t && !(x instanceof EditText) && x.isShown() && t.getText().toString().equals(exact)); }
    private static View clickable(View v) { while (v != null && !v.isClickable()) v = v.getParent() instanceof View p ? p : null; return v; }
    private static List<String> texts(View root) {
        List<String> out = new ArrayList<>();
        find(root, x -> { if (x instanceof TextView t && x.getVisibility() == View.VISIBLE) out.add(t.getText().toString()); return false; });
        return out;
    }
    /** A view is inside what the page's scroller shows now. */
    private static boolean onScreen(MainActivity a, View v) {
        ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        int[] at = new int[2], box = new int[2]; v.getLocationOnScreen(at); scroll.getLocationOnScreen(box);
        return at[1] >= box[1] && at[1] + v.getHeight() <= box[1] + scroll.getHeight();
    }
    private static TextView header(MainActivity a, String name) {
        ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        return (TextView) find(scroll, x -> x instanceof TextView t && x.isShown() && t.isAccessibilityHeading() && t.getText().toString().strip().equals(name));
    }

    /**
     * The home: every row is a page's own name, once; every page that is not a sub-page is there; no section of one row; a
     * tap opens the page of that name. The same rows on the phone (one column) and the opened fold (two).
     */
    private void homeRows(String size) throws Exception {
        Map<String, String> byTitle = new LinkedHashMap<>();
        for (String id : pages()) if (own(id)) assertNull("two pages are named " + pageTitle(id), byTitle.put(pageTitle(id), id));
        Map<String, List<String>> sections = home();
        assertFalse("the home has sections", sections.isEmpty());
        Set<String> listed = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> section : sections.entrySet()) {
            assertTrue("a section of one row is no section: " + section, section.getValue().size() >= 2);
            for (String row : section.getValue()) {
                String id = byTitle.get(row);
                assertNotNull("the home's row ‘" + row + "’ is a page's own name (" + size + "): " + byTitle.keySet(), id);
                assertEquals("‘" + row + "’ is a page of the home, not a sub-page", "", MainActivity.settingsParent(id));
                assertTrue("‘" + row + "’ is listed once", listed.add(id));
            }
        }
        for (String id : byTitle.values()) if (MainActivity.settingsParent(id).isEmpty()) assertTrue(pageTitle(id) + " (" + id + ") is on the home", listed.contains(id));
        // A tap on a row opens the page of its name.
        for (String id : listed) {
            MainActivity a = open("");
            TextView row = text(a.getWindow().getDecorView(), pageTitle(id));
            assertNotNull(pageTitle(id), row);
            assertTrue(clickable(row).performClick()); settle(a);
            assertEquals("‘" + pageTitle(id) + "’ opens its page", id, shown(a));
            assertEquals(pageTitle(id), title(a));
            a.finish();
        }
        // What a fresh home says is whole: 한마디 루틴 and 화면별 설정 ended in ….
        MainActivity whole = open("");
        find(ReflectionHelpers.<ScrollView>getField(whole, "scroll"), x -> {
            if (x instanceof TextView t && !(x instanceof EditText) && x.isShown() && t.getLayout() != null)
                for (int line = 0; line < t.getLayout().getLineCount(); line++) assertEquals("cut off on the home (" + size + "): " + t.getText(), 0, t.getLayout().getEllipsisCount(line));
            return false;
        });
        whole.finish();
        // It does not grow: on a fresh phone (the two 확인이 필요해요 rows included) it was 2.99 screens and is 2.90 now, a row
        // shorter and no more (eleven of its rows are the AI connections, each with its state: Liquid AI's key, 2026-12-08, is
        // the one row added since, 2.98; OpenRouter's key, 준's ask the same day, the next, 3.06: each connection keeps its own row
        // with its state, and nothing else may grow it); the fold's two columns fit 2.2. 디시전 (2026-12-10, 준: "디시전화면이란건
        // 숨겨놨는지 못 찾겠어": it was a page inside 음성 대화 · 조작) is the one row added to AI 활용 since: 3.14 and 2.27. API 맵
        // (2026-12-10, 준: "api들이 다 어떻게 설정되고 쓰이고 있는지를 한 눈에 볼 수 있고 수정할 수 있는 api맵") the next: 3.22 and 2.37.
        // 들퍼레 자판 (2026-12-11, 준: "내 휴대폰에서 쓰는 자판은 오타가 너무 많이 나") is the one row added to 휴대폰 since: one row more.
        MainActivity a = open(""); ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        float screens = scroll.getChildAt(0).getHeight() / (float) scroll.getHeight();
        assertTrue("the home is " + screens + " screens tall (" + size + ")", screens <= (size.equals("fold") ? 2.46f : 3.31f));
        a.finish();
    }
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") public void theHomeListsEveryPageOnceOnThePhone() throws Exception { homeRows("phone"); }
    @Test @Config(qualifiers = "w841dp-h701dp-xhdpi") public void theHomeListsEveryPageOnceOnTheFold() throws Exception { homeRows("fold"); }

    /**
     * Every page opens under its own name with a way back to where it belongs; a sub-page has its row on its parent; a page
     * that moved into another (화면 보기 → 폰 조작, 다른 앱 쓰는 동안 → 바로 부르기) still opens by its old id, at its section.
     */
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") public void everyPageIsReachedAndOldIdsStillOpen() {
        for (String id : pages()) {
            if (id.isEmpty()) continue;
            MainActivity a = open(id);
            String[] moved = MainActivity.movedTo(id);
            if (moved != null) {
                assertEquals("the old id ‘" + id + "’ opens the page it moved into", moved[0], shown(a));
                assertEquals(pageTitle(moved[0]), title(a));
                TextView section = header(a, moved[1]);
                assertNotNull("its section ‘" + moved[1] + "’ is on " + moved[0] + ": " + texts(a.getWindow().getDecorView()), section);
                assertTrue("…and on screen: the page opened scrolled to it", onScreen(a, section));
                a.finish(); continue;
            }
            assertEquals(id, shown(a)); assertEquals(pageTitle(id), title(a));
            String parent = MainActivity.settingsParent(id);
            List<Item> its = items(a); String back = "";
            for (Item item : its) if (!item.header()) { back = item.words(); break; }
            assertEquals("back from " + id, parent.isEmpty() ? "설정" : pageTitle(parent), back);
            a.finish();
            if (parent.isEmpty()) continue;
            assertTrue("the parent of " + id + " is a page", own(parent));
            MainActivity p = open(parent); boolean row = false;
            for (Item item : items(p)) if (!item.header() && item.words().startsWith(pageTitle(id))) row = true;
            assertTrue("‘" + pageTitle(id) + "’ has its row on " + pageTitle(parent), row);
            p.finish();
        }
    }

    /** A connection's own rows, the same words on every connection's page. */
    private static final Set<String> ON_EVERY_CONNECTION = Set.of("API 키 넣기", "자세히", "Google로 연결");
    /**
     * A row is on one settings page only (준: "중복되는 메뉴 통합"): the three memory backup rows were on 기억 and on 백업 · 복원,
     * 최근 폰 조작 기록 on 폰 조작 and on 정보. A row named after a page is a link to it, not a second copy.
     */
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") public void aRowIsOnOnePageOnly() {
        Map<String, Set<String>> where = new TreeMap<>(); Set<String> titles = new LinkedHashSet<>();
        for (String id : pages()) {
            if (!own(id)) continue;
            titles.add(pageTitle(id));
            // API 맵 shows every place's choice and changes it where it is made (ApiMapUi): a map of the other pages, not a copy.
            if (ApiMapUi.PAGE.equals(id)) continue;
            MainActivity a = open(id); boolean back = true;
            for (Item item : items(a)) {
                if (item.header()) continue;
                if (back) { back = false; continue; }
                if (item.words().contains(" ▸ ")) continue;
                where.computeIfAbsent(item.words(), k -> new java.util.TreeSet<>()).add(id);
            }
            a.finish();
        }
        List<String> twice = new ArrayList<>();
        for (Map.Entry<String, Set<String>> row : where.entrySet())
            if (row.getValue().size() > 1 && !ON_EVERY_CONNECTION.contains(row.getKey()) && !titles.contains(row.getKey())) twice.add("‘" + row.getKey() + "’ on " + row.getValue());
        assertTrue("on more than one settings page: " + twice, twice.isEmpty());
    }

    /**
     * Index entries whose row needs more than a fresh install to be on its page (a connection, a permission, another switch):
     * read as they are. An entry listed here that is on the fresh page after all fails, so the list does not go stale.
     */
    private static final Set<String> NEEDS_MORE = Set.of(
        "voice/내 목소리 등록", "voice/내 목소리일 때 전화·카톡",                        // 내 목소리만 듣기 on, a voice model
        "github/기본 저장소", "github/저장소 바꾸기 허용", "drive/Drive 파일 수정·정리 허용",  // connected
        "chatgpt/생각 깊이",                                                          // signed in
        "openaiApi/GPT 디시전", "openaiApi/OpenAI 결제·크레딧",                         // a key
        "key/작업창·메인 대화에 쓰기", "key/모델별 한도 보기",                            // a key
        "backup/지금 백업하기", "backup/백업 가져오기",                                  // Drive connected
        "decisions/고르는 방식", "openrouter/자동 업데이트", "openrouter/새 무료 디시전 모델 자동 평가"); // an OpenRouter key
    /**
     * What 설정's search knows is there: a page entry carries the page's own name and the home's section (or its parent's);
     * a setting's name is a row of its page and its path ends in a section of that page (where a tap scrolls to); a guide's
     * place is one openOutside opens. The index had 전화 권한 허용 (no such row), 작업창·메인 대화용 키 (not the row's name) and no
     * entry for Groq, Antigravity, 타입캐스트 or Gmail.
     */
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") public void theSearchKnowsWhatIsThere() {
        Map<String, List<String>> home = home(); Map<String, String> sectionOf = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> section : home.entrySet()) for (String row : section.getValue()) sectionOf.put(row, section.getKey());
        Set<String> all = pages(); List<String> wrong = new ArrayList<>(); Set<String> indexed = new LinkedHashSet<>();
        Map<String, List<Item>> read = new LinkedHashMap<>(); Map<String, List<String>> words = new LinkedHashMap<>();
        for (SettingsIndex.Entry e : SettingsIndex.ENTRIES) {
            String name = e.kind() + " " + e.page() + "/" + e.title();
            if (e.kind() == SettingsIndex.Kind.GUIDE) {
                if (!SettingsIndex.SCREENS.equals(e.page())) wrong.add(name + ": a guide's page is 화면별 설정");
                if (!MainActivity.OUTSIDE.contains(e.open())) wrong.add(name + ": opens ‘" + e.open() + "’, which openOutside does not know");
                continue;
            }
            if (!all.contains(e.page()) || !own(e.page())) { wrong.add(name + ": no such page"); continue; }
            String title = pageTitle(e.page()), parent = MainActivity.settingsParent(e.page());
            if (e.kind() == SettingsIndex.Kind.PAGE) {
                indexed.add(e.page());
                if (!title.equals(e.title())) wrong.add(name + ": the page is named ‘" + title + "’");
                String path = parent.isEmpty() ? sectionOf.get(title) : sectionOf.get(pageTitle(parent)) + " › " + pageTitle(parent);
                if (!String.valueOf(path).equals(e.path())) wrong.add(name + ": it is under ‘" + path + "’, the index says ‘" + e.path() + "’");
                continue;
            }
            List<String> path = List.of(e.path().split(" › "));
            if (!path.contains(title)) wrong.add(name + ": its path ‘" + e.path() + "’ does not name its page ‘" + title + "’");
            if (!read.containsKey(e.page())) { MainActivity a = open(e.page()); read.put(e.page(), items(a)); words.put(e.page(), texts(a.getWindow().getDecorView())); a.finish(); }
            boolean there = false;
            for (String shown : words.get(e.page())) if (shown.strip().startsWith(e.title())) there = true;
            String last = path.get(path.size() - 1); boolean section = last.equals(title);
            // The section a tap scrolls to: the header that holds the path's last name (MainActivity.jumpTo looks for it so).
            for (Item item : read.get(e.page())) if (item.header() && item.words().contains(last)) section = true;
            boolean later = NEEDS_MORE.contains(e.page() + "/" + e.title());
            if (later && there) wrong.add(name + ": on the fresh page after all, take it off NEEDS_MORE");
            if (!later && !there) wrong.add(name + ": no row of that name on ‘" + title + "’");
            if (!later && !section) wrong.add(name + ": no section ‘" + last + "’ on ‘" + title + "’");
        }
        for (String id : all) if (own(id) && !indexed.contains(id)) wrong.add("PAGE " + id + " (" + pageTitle(id) + ") is not in the search");
        assertTrue(String.join("\n", wrong), wrong.isEmpty());
        // The old pages' words still find where they went.
        assertEquals("바로 부르기", SettingsIndex.find("작은 음성 버튼").get(0).entry().path().split(" › ")[0]);
        assertEquals("phone", SettingsIndex.find("화면 보기").get(0).entry().page());
        assertEquals("backup", SettingsIndex.find("기억 내보내기").get(0).entry().page());
        assertEquals("the old name still finds it", "chatgpt", SettingsIndex.find("추론 레벨").get(0).entry().page());
    }

    private static Intent started(Activity a) { Intent last = null, next; while ((next = shadowOf(a).getNextStartedActivity()) != null) last = next; return last; }
    private static String component(Intent i) { return i == null || i.getComponent() == null ? "" : i.getComponent().getClassName(); }
    /**
     * A setting kept on another screen opens that screen, or its sheet (MainActivity.openOutside): from 화면별 설정's rows and
     * from the search, where a guide only said where the thing was and a tap did nothing.
     */
    private void outside(String size) throws Exception {
        Map<String, Class<?>> screen = Map.of("decor", DecorActivity.class, "browser", BrowserActivity.class, "mytube", MyTubeActivity.class, "radar", MetaRadarActivity.class,
            "security", PhoneSecurityActivity.class, "navigation", NavigationActivity.class, "notices", NoticeActivity.class);
        for (String where : MainActivity.OUTSIDE) {
            MainActivity a = open(SettingsIndex.SCREENS); started(a);
            android.app.Dialog before = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            a.openOutside(where); settle(a);
            if (screen.containsKey(where)) assertEquals(where, screen.get(where).getName(), component(started(a)));
            else if (where.equals("chat")) assertTrue("메인 대화", ReflectionHelpers.<Boolean>getField(a, "showingMainChat"));
            else if (where.equals("work") || where.equals("schedules")) assertEquals("작업창 (" + where + ")", 3, (int) ReflectionHelpers.<Integer>getField(a, "tab"));
            if (List.of("schedules", "record", "recording", "keep").contains(where)) {
                android.app.Dialog sheet = org.robolectric.shadows.ShadowDialog.getLatestDialog();
                assertTrue("a sheet opens for " + where, sheet != null && sheet != before && sheet.isShowing());
                sheet.dismiss();
            }
            a.finish();
        }
        // The page: one compact list, nothing cut off, every row a place openOutside knows.
        MainActivity a = open(SettingsIndex.SCREENS);
        assertEquals("화면별 설정", title(a));
        Map<String, List<String>> sections = sections(items(a));
        List<String> rows = new ArrayList<>(); for (Map.Entry<String, List<String>> s : sections.entrySet()) if (!s.getKey().isEmpty() && !s.getKey().equals("화면별 설정")) rows.addAll(s.getValue());
        assertEquals(List.of("화면 꾸미기", "메인 대화 설정", "화면 녹화", "녹음 요약 모델", "기록 자동 정리", "예약 작업 · 조건 알림", "AI 브라우저", "마이튜브", "메타 레이더", "휴대폰 보안", "내비게이션", "알림 비서"), rows);
        for (Map.Entry<String, List<String>> s : sections.entrySet())
            if (!s.getKey().isEmpty() && !s.getKey().equals("화면별 설정")) assertTrue("a section of one row is no section: " + s, s.getValue().size() >= 2);
        float d = a.getResources().getDisplayMetrics().density; ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        find(scroll, x -> {
            // A list row (68dp; 89.5dp where its second line wraps once), not a tall card; and what it says is whole.
            if (x instanceof ViewGroup && x.isClickable() && x.isShown()) assertTrue("a row of " + x.getHeight() / d + "dp", x.getHeight() <= 92 * d);
            if (x instanceof TextView t && x.isShown() && t.getLayout() != null)
                for (int line = 0; line < t.getLayout().getLineCount(); line++) assertEquals("cut off (" + size + "): " + t.getText(), 0, t.getLayout().getEllipsisCount(line));
            return false;
        });
        shot(a, size + "_screens_rule");
        TextView decor = text(a.getWindow().getDecorView(), "화면 꾸미기");
        started(a); assertTrue(clickable(decor).performClick()); settle(a);
        assertEquals("the row opens 화면 꾸미기", DecorActivity.class.getName(), component(started(a)));
        a.finish();
        // The search: a guide's row opens its place.
        MainActivity home = open("");
        EditText search = (EditText) find(home.getWindow().getDecorView(), x -> x instanceof EditText e && e.isShown() && String.valueOf(e.getTag()).startsWith("search:설정 검색"));
        assertNotNull("설정 검색", search);
        search.setText("퍼레 두뇌"); settle(home);
        TextView found = text(home.getWindow().getDecorView(), "퍼레 두뇌");
        assertNotNull("found: " + texts(home.getWindow().getDecorView()), found);
        started(home); assertTrue(clickable(found).performClick()); settle(home);
        assertEquals("the found guide opens 화면 꾸미기", DecorActivity.class.getName(), component(started(home)));
        // …and a setting that moved opens its new page at its section.
        search.setText("화면 보기"); settle(home);
        TextView look = text(home.getWindow().getDecorView(), "화면 보기 허용");
        assertNotNull("found: " + texts(home.getWindow().getDecorView()), look);
        assertTrue(clickable(look).performClick()); settle(home);
        assertEquals("phone", shown(home));
        TextView section = header(home, "화면 보기");
        assertNotNull(section); assertTrue("scrolled to 화면 보기", onScreen(home, section));
        home.finish();
    }
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") public void aSettingOnAnotherScreenOpensThereOnThePhone() throws Exception { outside("phone"); }
    @Test @Config(qualifiers = "w841dp-h701dp-xhdpi") public void aSettingOnAnotherScreenOpensThereOnTheFold() throws Exception { outside("fold"); }
}
