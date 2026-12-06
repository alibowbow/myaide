package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.PopupWindow;
import android.widget.TextView;
import dev.jun.gyeot.core.OpenAiDecisions;
import dev.jun.gyeot.core.SpokenModels;
import dev.jun.gyeot.core.WorkBook;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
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
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * OpenAI API 키 beside the ChatGPT sign-in and GPT 디시전 (준: "Gpt api키 등록도 할 수 있게 해줘", "디시전 모델 선택에 gemini에 openai
 * 것도 추가해줘"): 설정 → ChatGPT, signed in with the subscription, has its own 'OpenAI API 키' row (the sign-in stays); its
 * sheet refuses what is no key, and a key OpenAI refuses (a fake check here, never OpenAI) is not kept; a saved key shows its
 * last four and a small menu (키 바꾸기 · 지우기). With a key, 음성조작's model menu lists GPT 디시전 first in ChatGPT's list and
 * the spoken offers have it; without one, neither. Pictures in build/ui-verification/gpt_decision_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class GptDecisionTests {
    private final java.util.function.Function<String, Boolean> realChecker = GptDecisions.checker;
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @After public void restore() {
        GptDecisions.checker = realChecker;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENAI).remove(SecretStore.OPENAI_API).commit();
        store().settings.edit().remove("openaiApiShown").commit();
        ReflectionHelpers.setField(store().openai, "described", null);
        store().openai.sideNotice = "";
    }
    /** Signed in with the ChatGPT subscription (Robolectric has no AndroidKeyStore: a sealed placeholder and its description). */
    private static void subscribed() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI, "iv:sealed").commit();
        ReflectionHelpers.setField(store().openai, "described", new JSONObject().put("mode", "chatgpt").put("plan", true).put("label", "jun@example"));
        store().settings.edit().putString("openaiModels", new JSONArray().put(new JSONObject().put("id", "gpt-6.1-sol").put("name", "GPT-6.1-Sol")).toString())
            .putString("openaiModel", "gpt-6.1-sol").putLong("openaiModelsAt", System.currentTimeMillis()).putString("openaiModelsEpoch", "initial").commit();
    }
    private static void sideKeyed() {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        store().settings.edit().putString("openaiApiShown", "sk-…wxyz").commit();
    }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static View starts(View root, String start) { return PopupMenuTests.find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static void click(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; assertTrue(v.performClick()); idle(); }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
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
    private static void scrollTo(Activity a, View row) {
        row.getParent().requestChildFocus(row, row);
        float dp = row.getResources().getDisplayMetrics().density;
        row.requestRectangleOnScreen(new android.graphics.Rect(0, -Math.round(60 * dp), row.getWidth(), row.getHeight() + Math.round(140 * dp)), true);
        settle(a);
    }

    private void keyRow(String suffix) throws Exception {
        subscribed();
        MainActivity a = page("chatgpt");
        View decor = a.getWindow().getDecorView();
        assertNotNull("signed in with the subscription", starts(decor, "구독 로그인"));
        View row = PopupMenuTests.text(decor, "OpenAI API 키");
        assertNotNull("its own row beside the sign-in", row);
        assertNotNull("what it is for", starts(decor, "넣으면 음성조작에서 GPT 디시전을 고를 수 있어요"));
        assertNotNull("said: the sign-in stays", starts(decor, "구독 로그인은 그대로예요"));
        scrollTo(a, row);
        shot(decor, "gpt_decision_key_row" + suffix);

        // Not a key: refused in the sheet, nothing asked of OpenAI.
        int[] asked = {0};
        GptDecisions.checker = k -> { asked[0]++; return Boolean.FALSE; };
        click(row);
        Dialog sheet = ShadowDialog.getLatestDialog(); assertNotNull("the key sheet", sheet); assertTrue(sheet.isShowing());
        View s = sheetView(sheet);
        assertNotNull(PopupMenuTests.text(s, "OpenAI API 키"));
        assertNotNull("the sign-in stays, said in the sheet", starts(s, "이 기기에 암호화해 보관해요 · 구독은 그대로"));
        shot(s, "gpt_decision_key_sheet" + suffix);
        EditText field = (EditText) PopupMenuTests.find(s, v -> v instanceof EditText);
        field.setText("abc");
        click(PopupMenuTests.text(s, "저장"));
        assertNotNull("said in the field", field.getError());
        assertTrue("still open", sheet.isShowing());
        assertEquals("nothing asked", 0, asked[0]);

        // A key OpenAI refuses: asked once, not kept, said on the page; the subscription is as it was.
        field.setText("sk-proj-" + "a".repeat(30));
        click(PopupMenuTests.text(s, "저장"));
        assertFalse("closed", sheet.isShowing());
        for (int i = 0; i < 200 && store().openai.sideBusy; i++) { Thread.sleep(10); idle(); }
        // The page redraws on the store's change, 100 ms after it.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)); settle(a);
        assertEquals("asked once", 1, asked[0]);
        assertFalse("not kept", store().secrets.has(SecretStore.OPENAI_API));
        assertNotNull("said · " + store().openai.sideNotice, starts(a.getWindow().getDecorView(), "OpenAI가 이 키를 받지 않았어요"));
        assertEquals("the sign-in untouched", "chatgpt", store().openai.describe().optString("mode"));
        assertEquals("iv:sealed", RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).getString(SecretStore.OPENAI, ""));

        // A saved key: its last four, and a small menu.
        sideKeyed(); store().openai.sideNotice = "";
        a = page("chatgpt"); decor = a.getWindow().getDecorView();
        View saved = starts(decor, "sk-…wxyz · GPT 디시전에 써요");
        assertNotNull("the key's last four", saved);
        scrollTo(a, saved);
        shot(decor, "gpt_decision_key_saved" + suffix);
        click(saved);
        Dialog menu = ShadowDialog.getLatestDialog();
        assertNotNull("a small menu (Ui.Menu)", menu); assertTrue(menu.isShowing());
        View card = sheetView(menu);
        assertNotNull(PopupMenuTests.text(card, "키 바꾸기"));
        assertNotNull(PopupMenuTests.text(card, "지우기"));
    }
    @Test public void theKeyRowOnAPhone() throws Exception { keyRow(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theKeyRowOnAnUnfoldedFold() throws Exception { keyRow("_fold"); }

    /** 설정 → ChatGPT connected with a key itself: no second key row, and the line says GPT 디시전 uses that key. */
    @Test public void aKeyConnectionNeedsNoSecondKey() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI, "iv:sealed").commit();
        ReflectionHelpers.setField(store().openai, "described", new JSONObject().put("mode", "key").put("label", "API 키 sk-…0000"));
        MainActivity a = page("chatgpt"); View decor = a.getWindow().getDecorView();
        assertNull("no side row", PopupMenuTests.text(decor, "OpenAI API 키"));
        assertNotNull(starts(decor, "음성조작 모델에서 GPT 디시전을 고르면 이 API 키로 판단해요"));
        assertTrue("GPT 디시전 can be picked", GptDecisions.usable(store()));
    }

    /** 음성조작's model menu: GPT 디시전 first in ChatGPT's list with a key; picked, it is the mode's; none without a key. */
    private void menu(String suffix) throws Exception {
        subscribed();
        AppStore store = store();
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.CHATGPT); scope.model(WorkBook.CHATGPT, "gpt-6.1-sol");
        assertFalse("no key, no GPT 디시전", GptDecisions.usable(store));
        assertTrue("no key: not offered by voice", VoiceControlService.offers(store, scope).stream().noneMatch(o -> OpenAiDecisions.MODEL_ID.equals(o.id())));
        MainActivity a = page("control");
        View line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        PopupWindow none = BrowserModelTests.latest();
        assertNull("not listed without a key", PopupMenuTests.text(none.getContentView(), "GPT 디시전"));
        none.dismiss(); idle();

        sideKeyed();
        assertTrue(GptDecisions.usable(store));
        List<SpokenModels.Offer> offers = VoiceControlService.offers(store, scope);
        assertTrue("offered by voice too", offers.stream().anyMatch(o -> WorkBook.CHATGPT.equals(o.engine()) && OpenAiDecisions.MODEL_ID.equals(o.id()) && "GPT 디시전".equals(o.label())));
        a = page("control");
        line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        PopupWindow menu = BrowserModelTests.latest();
        assertTrue(menu.isShowing());
        View card = menu.getContentView();
        card.measure(View.MeasureSpec.makeMeasureSpec(menu.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        View gpt = PopupMenuTests.text(card, "GPT 디시전");
        assertNotNull("listed in ChatGPT's list", gpt);
        View sol = PopupMenuTests.text(card, "GPT-6.1-Sol");
        int[] g = new int[2], o = new int[2]; gpt.getLocationInWindow(g); sol.getLocationInWindow(o);
        assertTrue("first, above the chat models", g[1] < o[1]);
        shot(card, "gpt_decision_menu" + suffix);
        click(gpt);
        assertEquals("the mode's choice now", OpenAiDecisions.MODEL_ID, ScopedModels.voiceControl(store).model(WorkBook.CHATGPT));
        assertEquals("its name on the line", "GPT 디시전", new TeamRoster(store).label(WorkBook.CHATGPT, OpenAiDecisions.MODEL_ID));
        assertTrue("no thinking level", new TeamRoster(store).profile(WorkBook.CHATGPT, OpenAiDecisions.MODEL_ID).efforts.isEmpty());
    }
    @Test public void theVoiceMenuOnAPhone() throws Exception { menu(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theVoiceMenuOnAnUnfoldedFold() throws Exception { menu("_fold"); }
}
