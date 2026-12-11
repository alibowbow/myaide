package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import dev.jun.gyeot.core.WorkBook;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 설정 → ChatGPT (준: "지피티 연결확인을 할 수가 없어 지피티인데 클로드 연결확인이 떠"): the page had no 연결 확인, and the line at its
 * top was the status line every page shares, still holding Claude's "Claude 연결 성공 ✓ · Claude Opus 5.5 · …". Now ChatGPT has
 * its own 연결 확인 (one short request with its chosen model), and each check's line shows under that connection's 연결 관리 only.
 * The request is a fake here (MainActivity.askGpt): never the network.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ConnectionCheckTests {
    @After public void tearDown() {
        MainActivity.askGpt = null; MainActivity.askClaude = null;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENAI).commit();
    }

    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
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
    private static TextView starts(View root, String start) { return (TextView) find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static View clickable(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; return v; }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private static void until(Activity a, java.util.function.BooleanSupplier done, String what) throws Exception {
        for (int i = 0; i < 300 && !done.getAsBoolean(); i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); settle(a); }
        assertTrue(what, done.getAsBoolean());
    }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "connection-check"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    /** ChatGPT signed in with the subscription (an API key is OpenAI API's now, its own AI), GPT-6.1-Sol chosen. */
    private static void connectGpt() throws Exception {
        // Robolectric has no AndroidKeyStore: a sealed placeholder (as the other screen tests), and the account's description as
        // reading it would give (describe() keeps it; the check's request is the fake, so nothing decrypts).
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI, "iv:sealed").commit();
        ReflectionHelpers.setField(store().openai, "described", new JSONObject().put("mode", "chatgpt").put("plan", true).put("label", "jun@example"));
        store().settings.edit().putString("openaiModels", new JSONArray().put(new JSONObject().put("id", "gpt-6.1-sol").put("name", "GPT-6.1-Sol")).toString())
            .putString("openaiModel", "gpt-6.1-sol").putLong("openaiModelsAt", System.currentTimeMillis()).putString("openaiModelsEpoch", "initial").commit();  // fresh: no catalog request
    }

    @Test @Config(qualifiers="w411dp-h891dp") public void chatgptChecksItselfOnThePhone() throws Exception { checks("phone"); }
    @Test @Config(qualifiers="w841dp-h701dp") public void chatgptChecksItselfOnTheFold() throws Exception { checks("fold"); }
    private void checks(String size) throws Exception {
        connectGpt();
        List<String> asked = new ArrayList<>();
        MainActivity.askGpt = (model, effort) -> { asked.add(model); return "안녕하세요, 연결 잘 되고 있어요!"; };
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "chatgpt")).setup().get();
        settle(a);
        // Claude's check from before (as on 준's phone): its line belongs to Claude's page, never ChatGPT's or the shared status line.
        ReflectionHelpers.callInstanceMethod(a, "check", ReflectionHelpers.ClassParameter.from(String.class, WorkBook.CLAUDE),
            ReflectionHelpers.ClassParameter.from(String.class, "Claude 연결 성공 ✓ · Claude Opus 5.5 · 안녕하세요"), ReflectionHelpers.ClassParameter.from(boolean.class, true));
        settle(a);
        View root = a.getWindow().getDecorView();
        assertTrue("no Claude line on ChatGPT's page: " + shownTexts(root), shownTexts(root).stream().noneMatch(t -> t.contains("Claude 연결")));
        TextView row = text(root, "연결 확인");
        assertNotNull("ChatGPT has its own 연결 확인: " + shownTexts(root), row);
        assertTrue(clickable(row).performClick());
        until(a, () -> starts(a.getWindow().getDecorView(), "ChatGPT 연결 성공 ✓") != null, "its result on its page: " + shownTexts(a.getWindow().getDecorView()));
        assertEquals("one short request with the chosen model", List.of("gpt-6.1-sol"), asked);
        TextView line = starts(a.getWindow().getDecorView(), "ChatGPT 연결 성공 ✓");
        assertEquals("ChatGPT 연결 성공 ✓ · GPT-6.1-Sol · 안녕하세요, 연결 잘 되고 있어요!", line.getText().toString());
        assertFalse("not the shared status line", store().status.contains("연결 성공"));
        // Placed right under 연결 관리, above 연결 해제, inside the screen's width.
        float dp = root.getResources().getDisplayMetrics().density;
        assertTrue("fits the page", line.getWidth() <= root.getWidth() && line.getHeight() < 80 * dp);
        line.requestRectangleOnScreen(new android.graphics.Rect(0, -line.getTop() / 3, line.getWidth(), line.getHeight() + Math.round(160 * dp)), true); settle(a);
        shot(a.getWindow().getDecorView(), "chatgpt_" + size);

        // A failure says why, in the error color, on the same line.
        MainActivity.askGpt = (model, effort) -> { throw new IllegalStateException("ChatGPT 플랜 사용 권한이 없어요. 설정에서 다시 로그인해 허용해 주세요."); };
        assertTrue(clickable(text(a.getWindow().getDecorView(), "연결 확인")).performClick());
        until(a, () -> starts(a.getWindow().getDecorView(), "ChatGPT 플랜 사용 권한이 없어요") != null, "the failure on its page");
        assertNull("the old success is gone", starts(a.getWindow().getDecorView(), "ChatGPT 연결 성공 ✓"));
    }

    @Test public void theLineSaysWhichConnectionAndModel() {
        assertEquals("ChatGPT 연결 성공 ✓ · GPT-6.1-Sol · 안녕", MainActivity.checkedSays("ChatGPT", "GPT-6.1-Sol", " 안녕\n"));
        assertEquals("Claude 연결 성공 ✓ · Claude Opus 5.5", MainActivity.checkedSays("Claude", "Claude Opus 5.5", ""));
        String longAnswer = "가".repeat(200);
        assertTrue("a long answer is cut", MainActivity.checkedSays("ChatGPT", "m", longAnswer).endsWith("…"));
    }
}
