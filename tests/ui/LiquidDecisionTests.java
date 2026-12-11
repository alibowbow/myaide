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
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.LiquidDecisions;
import dev.jun.gyeot.core.WorkBook;
import java.io.File;
import java.io.FileOutputStream;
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
 * Liquid 디시전 (준: "Liquid ai의 디시전 모델 d1.3-ultra를 추가해줘 / 설정에서 Api도 추가할 수 있게 해줘") and the judges gathered
 * (준: "음성조작 버블에서 디시전 모델 바꿀때 불편해 / 디시전끼리 모아줘"). 설정 → AI 연결 → Liquid AI: without a key, 넣기 and a sheet;
 * a key Liquid refuses (a fake check, never Liquid) is not kept; with a key, 키 바꾸기 · 연결 해제 and what the key does. 음성조작's
 * model menu: one 디시전 card with Gemini 디시전 · GPT 디시전 · Liquid 디시전; Liquid without its key says 키 필요 and changes nothing;
 * with it, picked, it is the mode's judge (the line says so) while the mode's AI stays for the unsure words; a model picked in
 * the menu ends it. 폰 조작 디시전 lists it too. Phone and an unfolded Fold.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class LiquidDecisionTests {
    private final java.util.function.Function<String, Boolean> realChecker = LiquidAccount.checker;
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @After public void restore() {
        LiquidAccount.checker = realChecker;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.LIQUID).remove(SecretStore.OPENAI).commit();
        store().settings.edit().remove(VoiceControlService.JUDGE).remove(DecisionChoice.KEY).commit();
        store().liquid.notice = "";
    }
    private static void keyed() { RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.LIQUID, "iv:sealed").commit(); }
    /** The mode's AI: ChatGPT on the subscription (a sealed placeholder and its description, as Robolectric has no AndroidKeyStore). */
    private static void subscribed() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI, "iv:sealed").commit();
        ReflectionHelpers.setField(store().openai, "described", new JSONObject().put("mode", "chatgpt").put("plan", true).put("label", "jun@example"));
        store().settings.edit().putString("openaiModels", new JSONArray()
                .put(new JSONObject().put("id", "gpt-6.1-sol").put("name", "GPT-6.1-Sol"))
                .put(new JSONObject().put("id", "gpt-6.1-terra").put("name", "GPT-6.1-Terra")).toString())
            .putString("openaiModel", "gpt-6.1-sol").putLong("openaiModelsAt", System.currentTimeMillis()).putString("openaiModelsEpoch", "initial").commit();
    }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static View starts(View root, String start) { return PopupMenuTests.find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static View has(View root, String part) { return PopupMenuTests.find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().contains(part)); }
    private static void click(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; assertTrue(v.performClick()); idle(); }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private static void tall(Activity a, String name) throws Exception {
        // The page's own scroll (on a Fold the rail of screens scrolls too): the widest one.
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
    private static View laidOut(PopupWindow window) {
        View card = window.getContentView();
        card.measure(View.MeasureSpec.makeMeasureSpec(window.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        return card;
    }
    private static MainActivity page(String name) {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, name)).setup().get();
        settle(a); return a;
    }
    private static boolean waitFor(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 300 && !done.getAsBoolean(); i++) { Thread.sleep(10); idle(); }
        return done.getAsBoolean();
    }

    private void settings(String suffix) throws Exception {
        // 설정's first page: Liquid AI among 연결.
        MainActivity home = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2).putExtra(MainActivity.SETTINGS_PAGE, "")).setup().get();
        settle(home);
        assertNotNull("a Liquid AI row on 설정", PopupMenuTests.text(home.getWindow().getDecorView(), "Liquid AI"));
        // Without a key.
        MainActivity a = page("liquid");
        View decor = a.getWindow().getDecorView();
        assertNotNull("not connected", starts(decor, "연결 안 됨"));
        assertNotNull("what it does", has(decor, "d1.3-ultra"));
        assertNotNull("the decision rows", PopupMenuTests.text(decor, "음성조작 모드에서 고르기"));
        assertNotNull(PopupMenuTests.text(decor, "폰 조작 디시전에서 고르기"));
        View put = PopupMenuTests.text(decor, "API 키 넣기");
        assertNotNull(put);
        tall(a, "liquid_empty" + suffix);
        // A key Liquid refuses is not kept (a fake check, never Liquid).
        int[] asked = {0};
        LiquidAccount.checker = k -> { asked[0]++; return Boolean.FALSE; };
        click(put);
        Dialog sheet = ShadowDialog.getLatestDialog(); assertNotNull("the key sheet", sheet); assertTrue(sheet.isShowing());
        View s = sheetView(sheet);
        shot(s, "liquid_key_sheet" + suffix);
        EditText field = (EditText) PopupMenuTests.find(s, v -> v instanceof EditText);
        field.setText("liquid_refused_000000000000");
        click(PopupMenuTests.text(s, "저장"));
        assertTrue("asked once", waitFor(() -> asked[0] == 1 && !store().liquid.busy));
        assertFalse("not kept", store().liquid.connected());
        assertTrue("said why · " + store().liquid.notice, store().liquid.notice.contains("받지 않았어요"));
        // Not a key at all: not even asked.
        store().liquid.save("short");
        assertEquals("nothing asked for what is no key", 1, asked[0]);
        assertTrue(store().liquid.notice.contains("형식"));

        // With a key: its model and last four, 키 바꾸기, 연결 해제.
        keyed();
        a = page("liquid"); decor = a.getWindow().getDecorView();
        assertNotNull("connected", starts(decor, "연결됨"));
        assertNotNull(PopupMenuTests.text(decor, "키 바꾸기"));
        assertNotNull(PopupMenuTests.text(decor, "연결 해제"));
        tall(a, "liquid_keyed" + suffix);
        assertTrue("the 설정 row says connected", store().liquid.state().startsWith("연결됨"));
    }
    @Test public void theSettingsPageOnAPhone() throws Exception { settings(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theSettingsPageOnAnUnfoldedFold() throws Exception { settings("_fold"); }

    private void judges(String suffix) throws Exception {
        subscribed();
        AppStore store = store();
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.CHATGPT); scope.model(WorkBook.CHATGPT, "gpt-6.1-sol");
        VoiceControlService.aiAuto(store, false);
        // The menu's first page is the judges (준: "음성조작은 디시전을 메인으로 하고 디시전은 다른 모델이랑 같이 두지마"): no Liquid
        // key, 키 필요 beside it; picked, nothing changes.
        MainActivity a = page("control");
        View line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        PopupWindow menu = BrowserModelTests.latest();
        View card = laidOut(menu);
        View liquid = PopupMenuTests.text(card, "Liquid 디시전");
        assertNotNull("Liquid 디시전 on the first page", liquid);
        assertNotNull("Gemini 디시전 there too", PopupMenuTests.text(card, "Gemini 디시전"));
        assertNotNull("GPT 디시전 there too", PopupMenuTests.text(card, "GPT 디시전"));
        assertNotNull("디시전 쓰지 않기", PopupMenuTests.text(card, "디시전 쓰지 않기"));
        assertNotNull("no key: 키 필요", PopupMenuTests.find(card, v -> "Liquid 디시전, 키 필요".equals(String.valueOf(v.getContentDescription()))));
        assertNull("no model of an AI on the judges' page", PopupMenuTests.text(card, "GPT-6.1-Terra"));
        click(liquid);
        assertFalse("no key: not the judge", VoiceControlService.liquidJudging(store));
        assertEquals("the mode's AI as it was", WorkBook.CHATGPT, ScopedModels.voiceControl(store).engine());
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        if (menu.isShowing()) menu.dismiss();
        idle();

        // With the key: picked, it judges; the line says so; the mode's AI stays (it takes the unsure words).
        keyed();
        a = page("control");
        line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        menu = BrowserModelTests.latest(); card = laidOut(menu);
        shot(card, "liquid_judges" + suffix);
        click(PopupMenuTests.text(card, "Liquid 디시전"));
        assertTrue("Liquid 디시전 judges", VoiceControlService.liquidJudging(store));
        assertEquals("the mode's AI kept", WorkBook.CHATGPT, ScopedModels.voiceControl(store).engine());
        if (menu.isShowing()) menu.dismiss(); idle();
        a = page("control");
        line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        assertTrue("the line names it · " + ((TextView) PopupMenuTests.find(line, v -> v instanceof TextView)).getText(), has(line, "Liquid 디시전") != null || String.valueOf(line.getContentDescription()).contains("Liquid 디시전"));
        click(line);
        menu = BrowserModelTests.latest(); card = laidOut(menu);
        assertNotNull("the judge in use is checked", PopupMenuTests.find(card, v -> "Liquid 디시전, 선택됨".equals(String.valueOf(v.getContentDescription()))));
        View aiRow = PopupMenuTests.text(card, "확신 없을 때 AI");
        assertNotNull("one row for the AI the judge hands its unsure words to", aiRow);
        shot(card, "liquid_menu" + suffix);
        // The AI's page: its models; a model picked is the AI, and the judge stays.
        click(aiRow);
        card = laidOut(menu);
        assertNotNull("‹ back to the judges", PopupMenuTests.find(card, v -> "뒤로, 확신 없을 때 AI".equals(String.valueOf(v.getContentDescription()))));
        shot(card, "liquid_ai_page" + suffix);
        click(PopupMenuTests.text(card, "GPT-6.1-Terra"));
        assertTrue("a model picked: Liquid 디시전 still judges", VoiceControlService.liquidJudging(store));
        assertEquals("gpt-6.1-terra", ScopedModels.voiceControl(store).model(WorkBook.CHATGPT));
        assertFalse("the AI chosen, not 자동", VoiceControlService.aiAuto(store));
    }
    @Test public void theJudgesOnAPhone() throws Exception { judges(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theJudgesOnAnUnfoldedFold() throws Exception { judges("_fold"); }

    /** 폰 조작 디시전 lists Liquid 디시전; picked with its key it is what the phone steps use; never AUTO's. */
    @Test public void phoneDecisionListsLiquid() throws Exception {
        AppStore store = store();
        MainActivity a = page("voice");
        View row = PopupMenuTests.text(a.getWindow().getDecorView(), "폰 조작 디시전");
        assertNotNull(row);
        assertFalse("AUTO never Liquid", Decisions.resolveQuiet(store).liquid());
        keyed();
        Decisions.choose(store, DecisionChoice.LIQUID);
        assertTrue("picked with its key", Decisions.resolveQuiet(store).liquid());
        assertEquals(LiquidDecisions.LABEL, Decisions.name(Decisions.resolveQuiet(store)));
    }
}
