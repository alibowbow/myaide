package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import dev.jun.gyeot.core.PhoneNet;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Predicate;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static dev.jun.gyeot.core.Jsons.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 그물 (PhoneNets, core/PhoneNet) on the phone: what a phone action teaches is kept in the no-backup folder only and read
 * back by the next process; 설정 → 한마디 루틴 shows it as one compact row (앱·화면·길, read off the main thread), a tap opens a
 * small card per app with its ways, and 이 앱 잊기 / 모두 잊기 forget it. Phone and unfolded fold.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneNetScreenTests {
    private static final String SET = "com.android.settings";
    private static JSONObject el(String id, String role, String text, String flags, int l, int t, int r, int b) {
        JSONObject e = obj("id", id, "role", role, "bounds", arr(l, t, r, b));
        if (!text.isEmpty()) put(e, "text", text);
        if (!flags.isEmpty()) put(e, "flags", flags);
        return e;
    }
    private static JSONObject screen(String id, String app, String label, JSONObject... elements) {
        return obj("ok", true, "snapshot_id", id, "app", app, "app_label", label, "screen", arr(1080, 2400), "elements", arr((Object[]) elements));
    }
    private static final JSONObject HOME = screen("h", "launcher", "홈", el("e0", "button", "설정", "click", 0, 100, 200, 300));
    private static final JSONObject SETTINGS = screen("s1", SET, "설정",
        el("e0", "text", "설정", "", 40, 100, 400, 180),
        el("e1", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e2", "view", "", "click", 0, 600, 1080, 700),
        el("e3", "text", "디스플레이", "", 40, 610, 500, 660),
        el("e4", "view", "", "click", 0, 700, 1080, 800),
        el("e5", "text", "연결", "", 40, 710, 500, 760));
    private static final JSONObject DISPLAY = screen("s2", SET, "설정",
        el("e0", "text", "디스플레이", "", 40, 100, 400, 180),
        el("e1", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e2", "view", "", "click", 0, 600, 1080, 700),
        el("e3", "text", "다크 모드", "", 40, 610, 500, 660));

    /** What PhoneService hands over after each action: open 설정, a tap on 디스플레이's row (its words a child's), back. */
    private static void learnSettings(GyeotApp app) throws Exception {
        PhoneNets.learn(app, HOME, obj("action", "open_app", "app", "설정"), "", true, SETTINGS);
        PhoneNets.learn(app, SETTINGS, obj("action", "tap", "element", "e2"), PhoneNet.named(SETTINGS, "e2"), true, DISPLAY);
        PhoneNets.learn(app, DISPLAY, obj("action", "back"), "", true, SETTINGS);
        PhoneNets.flush(app);
    }

    @Test public void settingsSearchFindsIt() {
        assertTrue("설정 검색에 '그물'", dev.jun.gyeot.core.SettingsIndex.find("그물").stream().anyMatch(r -> r.entry().page().equals("routines") && r.entry().title().equals("그물")));
    }
    @Test public void whatThePhoneDidIsKeptOnThePhoneAndReadBack() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        learnSettings(app);
        File file = PhoneNets.file(app);
        assertTrue("kept in the no-backup folder", file.isFile() && file.getParentFile().equals(app.getNoBackupFilesDir()));
        String saved = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertTrue("its places and ways: " + saved, saved.contains("디스플레이") && saved.contains("\"how\":\"tap\""));
        assertFalse("no temporary file left", new File(file.getPath() + ".tmp").exists());
        // A new process reads it back.
        PhoneNets.started();
        PhoneNet again = PhoneNets.get(app);
        assertEquals(2, again.places());
        assertNotNull("the way to 다크 모드 from 설정", again.next(SETTINGS, "다크 모드"));
        assertTrue("and the note for the model", again.hint("다크 모드 켜 줘").contains("디스플레이"));
        // A broken file is a fresh map, said in the phone log.
        Files.write(file.toPath(), "{".getBytes(StandardCharsets.UTF_8));
        PhoneNets.started();
        assertEquals(0, PhoneNets.get(app).appCount());
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void theRowShowsWhatIsKnownAndForgetsAnApp() throws Exception { page("phone"); }
    @Test @Config(qualifiers = "w841dp-h701dp-xhdpi") public void onTheFoldTheCardStaysSmall() throws Exception { page("fold"); }

    private void page(String name) throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        learnSettings(app);
        PhoneNets.started();
        Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "routines")).setup().get();
        View decor = a.getWindow().getDecorView();
        View line = await(decor, "앱 1개 · 화면 2개 · 길 2개");
        assertNotNull("the row's line, read off the main thread", line);
        View row = clickable(line);
        float d = a.getResources().getDisplayMetrics().density;
        assertNotNull(text(decor, "그물"));
        assertTrue("a list row, not a card: " + row.getHeight() / d, row.getHeight() <= Math.round(72 * d));
        shot(decor, "phone_net_row_" + name);
        // A tap: one small card, a line per app.
        assertTrue(row.performClick());
        View menu = awaitDialog("설정 · 화면 2 · 길 2");
        assertNotNull("설정's line in the card", menu);
        View card = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull("모두 잊기 in the card", text(card, "모두 잊기"));
        shot(card, "phone_net_menu_" + name);
        assertTrue(clickable(text(card, "설정 · 화면 2 · 길 2")).performClick()); idle();
        View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView(); settle(sheet);
        assertNotNull("its ways, screen → press → screen", find(sheet, v -> v instanceof TextView t && t.getText().toString().contains("→ ‘디스플레이’ →")));
        Button forget = (Button) find(sheet, v -> v instanceof Button b && "이 앱 잊기".contentEquals(b.getText()));
        assertNotNull(forget);
        float dd = sheet.getResources().getDisplayMetrics().density;
        assertEquals("a small chip, not a full-width bar", Math.round(36 * dd), forget.getHeight());
        shot(sheet, "phone_net_app_" + name);
        assertTrue(forget.performClick());
        assertNotNull("forgotten: the row says so", await(decor, "폰 작업을 하면 다닌 길을 배워요"));
        assertEquals(0, PhoneNets.get(app).appCount());
        String saved = new String(Files.readAllBytes(PhoneNets.file(app).toPath()), StandardCharsets.UTF_8);
        assertFalse("and so does the file", saved.contains("디스플레이"));
    }

    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static View await(View root, String start) throws Exception {
        for (long until = System.currentTimeMillis() + 5_000; System.currentTimeMillis() < until; ) {
            idle(); settle(root);
            View v = text(root, start);
            if (v != null) return v;
            Thread.sleep(20);
        }
        return null;
    }
    private static View awaitDialog(String start) throws Exception {
        for (long until = System.currentTimeMillis() + 5_000; System.currentTimeMillis() < until; ) {
            idle();
            if (ShadowDialog.getLatestDialog() != null) {
                View d = ShadowDialog.getLatestDialog().getWindow().getDecorView(); settle(d);
                View v = text(d, start);
                if (v != null) return v;
            }
            Thread.sleep(20);
        }
        return null;
    }
    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static View text(View root, String start) { return find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static View clickable(View v) { View row = v; while (row != null && !row.isClickable() && row.getParent() instanceof View p) row = p; return row; }
    private static void settle(View d) {
        var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 2; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.AT_MOST));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static void shot(View view, String name) throws Exception {
        settle(view);
        Bitmap b = Bitmap.createBitmap(Math.max(1, view.getWidth()), Math.max(1, view.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); view.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "phone-net"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
}
