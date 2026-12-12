package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.OpenRouterKey;
import org.json.JSONObject;
import org.junit.After;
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
 * 설정 → AI 연결 → OpenRouter (준: "설정에 오픈라우터 api키 입력할 수 있게 추가해줘"): the row on 설정's first page; without a key,
 * 넣기 and its sheet; a key OpenRouter refuses (a fake answer, never OpenRouter) is not kept and the page says why; what is no key at
 * all is not even asked; with a key, the page reads OpenRouter's answer as it opens and shows the dollars used, the cap and what is
 * left, the free models' requests today, and the settings home says what is left; pressing the row reads it again; 연결 해제 asks
 * once. Phone and an unfolded Fold. Pictures in build/ui-verification/openrouter_*.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class OpenRouterTests {
    private final java.util.function.Function<String, OpenRouterAccount.Read> realReader = OpenRouterAccount.reader;
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @After public void restore() {
        OpenRouterAccount.reader = realReader;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENROUTER).commit();
        OpenRouterAccount o = store().openrouter; o.notice = ""; o.info = null; o.why = "";
    }
    /** Robolectric has no AndroidKeyStore: a sealed placeholder, as the other screen tests keep their keys. */
    private static void keyed() { RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENROUTER, "iv:sealed").commit(); }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight());
            // The store tells the screens 100ms after a change (AppStore.changed): the clock moved past it.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
        }
    }
    private static View starts(View root, String start) { return PopupMenuTests.find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static View has(View root, String part) { return PopupMenuTests.find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().contains(part)); }
    private static void click(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; assertTrue(v.performClick()); idle(); }
    private static void shot(View v, String name) throws Exception {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        java.io.File dir = new java.io.File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, name + ".png"))) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out); }
    }
    /** The page's own scroll (on a Fold the rail of screens scrolls too): the widest one, drawn whole. */
    private static void tall(Activity a, String name) throws Exception {
        java.util.List<View> scrolls = new java.util.ArrayList<>();
        PopupMenuTests.find(a.getWindow().getDecorView(), v -> { if (v instanceof android.widget.ScrollView && v.isShown()) scrolls.add(v); return false; });
        View scroll = scrolls.stream().max(java.util.Comparator.comparingInt(View::getWidth)).orElse(null);
        shot(scroll == null ? a.getWindow().getDecorView() : ((android.view.ViewGroup) scroll).getChildAt(0), name);
    }
    private static View sheetView(Dialog d) {
        View decor = d.getWindow().getDecorView(); var m = decor.getResources().getDisplayMetrics();
        int width = Math.min(m.widthPixels - Math.round(24 * m.density), Math.round(480 * m.density));
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Math.round(m.heightPixels * .86f), View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        return decor;
    }
    private static MainActivity page(String name) {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, name)).setup().get();
        settle(a); return a;
    }
    private static boolean waitFor(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 300 && !done.getAsBoolean(); i++) { Thread.sleep(10); idle(); }
        return done.getAsBoolean();
    }
    private static final String ANSWER = "{\"data\":{\"label\":\"sk-or-v1-012...def\",\"limit\":10,\"limit_remaining\":8.766,\"limit_reset\":\"monthly\",\"usage\":1.234,"
        + "\"is_free_tier\":false,\"free_model_daily_requests\":{\"used\":12,\"limit\":1000,\"remaining\":988}}}";

    private void settings(String suffix) throws Exception {
        // 설정's first page: OpenRouter among the connections.
        MainActivity home = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2).putExtra(MainActivity.SETTINGS_PAGE, "")).setup().get();
        settle(home);
        assertNotNull("an OpenRouter row on 설정", PopupMenuTests.text(home.getWindow().getDecorView(), "OpenRouter"));
        assertTrue(store().openrouter.state().startsWith("연결 안 됨"));

        // Without a key.
        int[] asked = {0};
        JSONObject refusedAnswer = new JSONObject("{\"error\":{\"message\":\"No auth credentials found\",\"code\":401}}");
        OpenRouterAccount.reader = k -> { asked[0]++; return new OpenRouterAccount.Read(401, refusedAnswer); };
        MainActivity a = page("openrouter");
        View decor = a.getWindow().getDecorView();
        assertEquals("OpenRouter", ((TextView) PopupMenuTests.find(decor, v -> v instanceof TextView t && "OpenRouter".equals(t.getText().toString()) && v.isShown())).getText().toString());
        assertNotNull("not connected", starts(decor, "연결 안 됨"));
        assertNotNull("it says OpenRouter is for decisions only (준: no credits spent on anything else)", has(decor, "OpenRouter는 디시전에만 써요"));
        assertNotNull("and that chat models are only listed", has(decor, "보기만 하고 부르지 않아요"));
        assertNotNull("where the key is sent", has(decor, "openrouter.ai에만"));
        View put = PopupMenuTests.text(decor, "API 키 넣기");
        assertNotNull(put);
        assertEquals("nothing asked with no key", 0, asked[0]);
        tall(a, "openrouter_empty" + suffix);

        // A key OpenRouter refuses is not kept, and the page says why.
        click(put);
        Dialog sheet = ShadowDialog.getLatestDialog(); assertNotNull("the key sheet", sheet); assertTrue(sheet.isShowing());
        View s = sheetView(sheet);
        shot(s, "openrouter_key_sheet" + suffix);
        EditText field = (EditText) PopupMenuTests.find(s, v -> v instanceof EditText);
        field.setText("sk-or-v1-" + "0".repeat(64));
        click(PopupMenuTests.text(s, "저장"));
        assertTrue("asked once", waitFor(() -> asked[0] == 1 && !store().openrouter.busy));
        assertFalse("not kept", store().openrouter.connected());
        assertTrue("said why · " + store().openrouter.notice, store().openrouter.notice.contains("모른대요") && store().openrouter.notice.contains("저장하지 않았어요"));
        settle(a);
        assertNotNull("the page shows it", has(a.getWindow().getDecorView(), "저장하지 않았어요"));
        // Not a key at all (an OpenAI key): not even asked.
        store().openrouter.save("sk-proj-" + "a".repeat(40));
        assertEquals("nothing asked for what is no OpenRouter key", 1, asked[0]);
        assertTrue(store().openrouter.notice.contains("sk-or-"));
        store().openrouter.notice = "";
        // A management key (OpenRouter's key answer knows it, its model endpoints and so the 디시전 refuse it): not kept, said so.
        int[] manage = {0};
        OpenRouterAccount.reader = k -> { manage[0]++; try { return new OpenRouterAccount.Read(200, new JSONObject("{\"data\":{\"label\":\"sk-or-v1-aaa...aaaa\",\"usage\":0,\"is_management_key\":true}}")); } catch (Exception e) { throw new RuntimeException(e); } };
        store().openrouter.save("sk-or-v1-" + "a".repeat(64));
        assertTrue("asked once", waitFor(() -> manage[0] == 1 && !store().openrouter.busy));
        assertFalse("a management key is not kept", store().openrouter.connected());
        assertTrue(store().openrouter.notice, store().openrouter.notice.contains("관리용(Management) 키") && store().openrouter.notice.contains("저장하지 않았어요"));
        store().openrouter.notice = "";

        // With a key: read as the page opens, what OpenRouter says of it shown.
        keyed();
        OpenRouterAccount.reader = k -> { asked[0]++; try { return new OpenRouterAccount.Read(200, new JSONObject(ANSWER)); } catch (Exception e) { throw new RuntimeException(e); } };
        a = page("openrouter");
        assertTrue("read as the page opened", waitFor(() -> asked[0] == 2 && !store().openrouter.reading && store().openrouter.info != null));
        settle(a); decor = a.getWindow().getDecorView();
        assertNotNull("connected", starts(decor, "연결됨"));
        assertNotNull("the dollars, cap and what is left · " + PopupMenuTests.text(decor, "키 바꾸기"), PopupMenuTests.text(decor, "쓴 금액 $1.23 · 남은 $8.77"));
        assertNotNull("the cap and its reset under it", PopupMenuTests.text(decor, "한도 $10.00 · 매월 다시 채워져요"));
        assertNotNull("the free models today", PopupMenuTests.text(decor, "무료 모델 오늘 12 / 1000번"));
        assertNotNull("what is left of them", PopupMenuTests.text(decor, "남은 988번 · 오전 9시(UTC 자정)에 다시"));
        assertNotNull(PopupMenuTests.text(decor, "키 바꾸기"));
        assertNotNull(PopupMenuTests.text(decor, "연결 해제"));
        assertNotNull("where to see the credits", has(decor, "크레딧·사용 기록 보기"));
        tall(a, "openrouter_keyed" + suffix);
        assertEquals("the 설정 row says what is left", "연결됨 · 남은 $8.77", store().openrouter.state());
        // Opened again within two minutes: not asked again.
        page("openrouter"); idle();
        assertEquals("read at most once in two minutes", 2, asked[0]);
        // Its row pressed: read again at once.
        a = page("openrouter");
        click(PopupMenuTests.text(a.getWindow().getDecorView(), "쓴 금액 $1.23 · 남은 $8.77"));
        assertTrue("read again when pressed", waitFor(() -> asked[0] == 3 && !store().openrouter.reading));
        // A read that fails keeps what was read and says why.
        OpenRouterAccount.reader = k -> { asked[0]++; return new OpenRouterAccount.Read(0, null); };
        store().openrouter.refresh(true);
        assertTrue(waitFor(() -> asked[0] == 4 && !store().openrouter.reading));
        assertTrue("why kept · " + store().openrouter.why, store().openrouter.why.contains("닿지 못했어요"));
        assertNotNull("what was read stays", store().openrouter.info);
        // Only the 디시전 refusing a key OpenRouter knows (준, 2026-12-09: "키 잘 작동하는데 왜 안된다그래?"): the page says which,
        // with the key's last four to find it on OpenRouter's keys page.
        OpenRouterAccount.reader = k -> { asked[0]++; try { return new OpenRouterAccount.Read(200, new JSONObject(ANSWER)); } catch (Exception e) { throw new RuntimeException(e); } };
        store().openrouter.decisionRefused("sk-or-v1-" + "0".repeat(60) + "1c96", "User not found.", null);
        assertTrue("the key's answer asked", waitFor(() -> !store().openrouter.checking));
        assertFalse(store().openrouter.rejected()); assertTrue(store().openrouter.decisionsDown());
        a = page("openrouter"); settle(a); decor = a.getWindow().getDecorView();
        assertNotNull("the title says the 디시전 refuses", starts(decor, "연결됨 · 디시전 거절 중"));
        assertNotNull("and that the key is known", has(decor, "키는 OpenRouter가 알아요"));
        assertNotNull("where to find the key", has(decor, "API Keys에서"));
        tall(a, "openrouter_decision_refused" + suffix);

        // 연결 해제 asks once, then the key is gone.
        a = page("openrouter");
        click(PopupMenuTests.text(a.getWindow().getDecorView(), "연결 해제"));
        Dialog ask = ShadowDialog.getLatestDialog(); assertTrue("asked once", ask != null && ask.isShowing());
        assertTrue(((android.app.AlertDialog) ask).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()); idle();
        assertFalse("the key is gone", store().openrouter.connected());
        assertNull("and what was read of it", store().openrouter.info);
        assertTrue(store().openrouter.state().startsWith("연결 안 됨"));
        assertTrue("found by its Korean name", dev.jun.gyeot.core.SettingsIndex.find("오픈라우터").stream().anyMatch(h -> "openrouter".equals(h.entry().page())));
        assertTrue(OpenRouterKey.keyShape("sk-or-v1-" + "0".repeat(64)));
    }
    @Test public void theSettingsPageOnAPhone() throws Exception { settings(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theSettingsPageOnAnUnfoldedFold() throws Exception { settings("_fold"); }
}
