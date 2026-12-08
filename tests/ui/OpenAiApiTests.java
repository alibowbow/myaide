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
 * OpenAI API as its own AI, apart from the ChatGPT sign-in (준: "구독으로 쓰는것과 api로 쓰는건 구분해줘", "제미나이 api와
 * 안티그래비티 구분하듯이", "구독에 없는 모델 위주로 gpt api모델 구성하자", "제대로 활용할 수 있게 디자인해줘"). 설정 → OpenAI API:
 * without a key, 넣기; the sheet refuses what is no key, and a key OpenAI refuses (a fake check, never OpenAI) is not kept and
 * the sign-in is as it was; with a key, its last four, the models the plan lacks first with their price, the plan's behind one
 * row, a dated snapshot folded, a tap makes the default, GPT 디시전 and OpenAI's billing. 설정 → ChatGPT has no key of its own
 * now, one row to OpenAI API. 음성조작's model menu lists GPT 디시전 first under OpenAI API with a key, none without; a 0.4.770
 * choice of it under ChatGPT moves there once. Pictures in build/ui-verification/openai_api_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class OpenAiApiTests {
    private final java.util.function.Function<String, Boolean> realChecker = GptDecisions.checker;
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @After public void restore() {
        GptDecisions.checker = realChecker;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENAI).remove(SecretStore.OPENAI_API).commit();
        store().settings.edit().remove("openaiApiShown").remove("openaiApiModels").remove("openaiApiModel").remove("openaiApiModelsAt").remove("openaiApiModelsEpoch").commit();
        ReflectionHelpers.setField(store().openai, "described", null);
        ReflectionHelpers.setField(store().openaiApi, "described", null);
        store().openaiApi.notice = "";
        // The page's own state lives as long as the app: one test's must not open the next one's.
        ReflectionHelpers.setStaticField(OpenAiApiUi.class, "sharedOpen", false);
        ReflectionHelpers.setStaticField(OpenAiApiUi.class, "spendSeen", "");
    }
    /** Signed in with the ChatGPT subscription (Robolectric has no AndroidKeyStore: a sealed placeholder and its description). */
    private static void subscribed() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI, "iv:sealed").commit();
        ReflectionHelpers.setField(store().openai, "described", new JSONObject().put("mode", "chatgpt").put("plan", true).put("label", "jun@example"));
        store().settings.edit().putString("openaiModels", new JSONArray()
                .put(new JSONObject().put("id", "gpt-6.1-sol").put("name", "GPT-6.1-Sol"))
                .put(new JSONObject().put("id", "gpt-6.1-terra").put("name", "GPT-6.1-Terra")).toString())
            .putString("openaiModel", "gpt-6.1-sol").putLong("openaiModelsAt", System.currentTimeMillis()).putString("openaiModelsEpoch", "initial").commit();
    }
    /** OpenAI API with a key and its list as /v1/models gives it: ids only, a dated snapshot beside its plain name. */
    private static void keyed() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        ReflectionHelpers.setField(store().openaiApi, "described", new JSONObject().put("mode", "key").put("label", "API 키 sk-…wxyz"));
        JSONArray list = new JSONArray();
        for (String id : new String[]{"gpt-6-luna", "gpt-6.1-sol-pro", "gpt-6.1-sol", "gpt-6.1-sol-2026-09-15", "gpt-6.1-terra"}) list.put(new JSONObject().put("id", id));
        store().settings.edit().putString("openaiApiShown", "sk-…wxyz").putString("openaiApiModels", list.toString()).putString("openaiApiModel", "gpt-6.1-sol-pro")
            .putLong("openaiApiModelsAt", System.currentTimeMillis()).putString("openaiApiModelsEpoch", "initial").commit();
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
    /** The page as one tall picture, so every section shows. */
    private static void tall(Activity a, String name) throws Exception {
        View scroll = PopupMenuTests.find(a.getWindow().getDecorView(), v -> v instanceof android.widget.ScrollView && v.isShown());
        View page = scroll == null ? a.getWindow().getDecorView() : ((android.view.ViewGroup) scroll).getChildAt(0);
        shot(page, name);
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
    private static void top(View a, View b, String what) {
        int[] p = new int[2], q = new int[2]; a.getLocationInWindow(p); b.getLocationInWindow(q);
        assertTrue(what, p[1] < q[1]);
    }

    private void apiPage(String suffix) throws Exception {
        subscribed();
        // Without a key: its own page, one button to put one in.
        MainActivity a = page(MainActivity.OPENAI_API_PAGE);
        View decor = a.getWindow().getDecorView();
        assertNotNull("the page's title", PopupMenuTests.text(decor, "OpenAI API"));
        assertNotNull("not connected", starts(decor, "연결 안 됨"));
        assertNotNull("apart from the subscription", has(decor, "ChatGPT 구독과 따로"));
        View put = PopupMenuTests.text(decor, "API 키 넣기");
        assertNotNull(put);
        tall(a, "openai_api_empty" + suffix);

        // Not a key: refused in the sheet, nothing asked of OpenAI.
        int[] asked = {0};
        GptDecisions.checker = k -> { asked[0]++; return Boolean.FALSE; };
        click(put);
        Dialog sheet = ShadowDialog.getLatestDialog(); assertNotNull("the key sheet", sheet); assertTrue(sheet.isShowing());
        View s = sheetView(sheet);
        assertNotNull(PopupMenuTests.text(s, "OpenAI API 키"));
        assertNotNull(starts(s, "ChatGPT 구독과 따로"));
        shot(s, "openai_api_key_sheet" + suffix);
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
        for (int i = 0; i < 200 && store().openaiApi.keyBusy; i++) { Thread.sleep(10); idle(); }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)); settle(a);
        assertEquals("asked once", 1, asked[0]);
        assertFalse("not kept", store().secrets.has(SecretStore.OPENAI_API));
        assertNotNull("said · " + store().openaiApi.notice, starts(a.getWindow().getDecorView(), "OpenAI가 이 키를 받지 않았어요"));
        assertEquals("the sign-in untouched", "chatgpt", store().openai.describe().optString("mode"));
        assertEquals("iv:sealed", RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).getString(SecretStore.OPENAI, ""));

        // With a key: the models the plan lacks first, priced; the plan's behind a row; the snapshot folded.
        keyed(); store().openaiApi.notice = "";
        a = page(MainActivity.OPENAI_API_PAGE); decor = a.getWindow().getDecorView();
        assertNotNull("connected", starts(decor, "연결됨"));
        assertNotNull("its last four", has(decor, "sk-…wxyz"));
        View luna = PopupMenuTests.text(decor, "GPT-6 Luna"), pro = PopupMenuTests.text(decor, "GPT-6.1 Sol Pro");
        assertNotNull("an API-only model, named from its id", luna); assertNotNull(pro);
        assertNotNull("priced · per million tokens", starts(decor, "100만 토큰 $"));
        assertNull("the plan's are folded", PopupMenuTests.text(decor, "GPT-6.1 Sol"));
        assertNull("no dated snapshot", has(decor, "2026-09-15"));
        View shared = PopupMenuTests.text(decor, "구독에도 있는 모델 2개");
        assertNotNull("one row for the plan's two", shared);
        top(pro, shared, "the API's own above the plan's");
        assertNotNull("the order said", has(decor, "ChatGPT 구독에 없는 모델 2개가 먼저예요"));
        assertNotNull("GPT 디시전 is the key's", PopupMenuTests.text(decor, OpenAiDecisions.LABEL));
        assertNotNull("code execution the plan refuses", PopupMenuTests.text(decor, "작업창 코드 실행"));
        assertNotNull("never by itself", starts(decor, "저절로 쓰지 않아요"));
        assertNotNull("OpenAI's billing", PopupMenuTests.text(decor, "OpenAI 결제·크레딧"));
        assertNotNull("a limit", PopupMenuTests.text(decor, "사용 한도 정하기"));
        for (int i = 0; i < 200 && has(a.getWindow().getDecorView(), "세는 중") != null; i++) { Thread.sleep(10); idle(); }
        assertNotNull("the last 30 days, read off the main thread", starts(a.getWindow().getDecorView(), "최근 30일"));
        tall(a, "openai_api_page" + suffix);

        // The plan's open in place, each said to be in the plan too.
        click(shared); settle(a); decor = a.getWindow().getDecorView();
        assertNotNull(PopupMenuTests.text(decor, "GPT-6.1 Sol"));
        assertNotNull(PopupMenuTests.text(decor, "GPT-6.1 Terra"));
        assertNotNull("said: the plan has it", has(decor, "구독에도 있어요"));
        tall(a, "openai_api_shared" + suffix);

        // A tap makes a model the default; the subscription's choice is not touched.
        click(PopupMenuTests.text(decor, "GPT-6 Luna"));
        assertEquals("gpt-6-luna", store().openaiApi.model());
        assertEquals("gpt-6.1-sol", store().openai.model());
    }
    @Test public void theApiPageOnAPhone() throws Exception { apiPage(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theApiPageOnAnUnfoldedFold() throws Exception { apiPage("_fold"); }

    /** 설정 → ChatGPT: the subscription only; no key rows of its own, one row to OpenAI API, and the home lists both. */
    @Test public void theChatgptPageIsTheSubscriptionOnly() throws Exception {
        subscribed();
        MainActivity a = page("chatgpt"); View decor = a.getWindow().getDecorView();
        assertNotNull(starts(decor, "구독 로그인"));
        assertNull("no key of its own", PopupMenuTests.text(decor, "OpenAI API 키"));
        assertNull("no switching to a key", PopupMenuTests.text(decor, "API 키로 바꾸기"));
        View row = PopupMenuTests.text(decor, "OpenAI API");
        assertNotNull("one row to the API's page", row);
        tall(a, "openai_api_chatgpt_page");
        click(row); settle(a);
        assertNotNull("the API's page opened", PopupMenuTests.text(a.getWindow().getDecorView(), "API 키 넣기"));

        keyed();
        a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2)).setup().get();
        settle(a); decor = a.getWindow().getDecorView();
        View chatgpt = PopupMenuTests.text(decor, "ChatGPT"), api = PopupMenuTests.text(decor, "OpenAI API");
        assertNotNull(chatgpt); assertNotNull("its own row under AI 연결", api);
        top(chatgpt, api, "right under ChatGPT");
        assertNotNull(has(decor, "sk-…wxyz · 따로 과금"));
    }

    /**
     * 음성조작's model menu: the judges together in one 디시전 card at the head of its rows (준: "음성조작 버블에서 디시전 모델
     * 바꿀때 불편해 / 디시전끼리 모아줘", "제미나이 디시전 지피티 디시전"), not in their AIs' lists. Without the OpenAI API key GPT
     * 디시전 says 키 필요 and picking it changes nothing; with it, picked from the card, it is the mode's.
     */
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
        View noneCard = laidOut(none);
        assertNull("not among ChatGPT's models", PopupMenuTests.text(noneCard, "GPT 디시전"));
        View judges = PopupMenuTests.text(noneCard, "디시전");
        assertNotNull("the 디시전 row", judges);
        assertNotNull("no key for any judge yet", PopupMenuTests.text(noneCard, "키 필요"));
        click(row(judges));
        View noKeyCard = laidOut(BrowserModelTests.latest());
        View noKey = PopupMenuTests.text(noKeyCard, "GPT 디시전");
        assertNotNull("GPT 디시전 is there, saying what it needs", noKey);
        click(row(noKey));
        assertEquals("picking it without its key changes nothing", "gpt-6.1-sol", ScopedModels.voiceControl(store).model(WorkBook.CHATGPT));
        assertEquals(WorkBook.CHATGPT, ScopedModels.voiceControl(store).engine());
        for (PopupWindow w : new PopupWindow[]{BrowserModelTests.latest(), none}) if (w.isShowing()) w.dismiss();
        idle();

        keyed();
        assertTrue(GptDecisions.usable(store));
        // OpenAI API chosen: its list is the card's, with no judge in it; the judges are in 디시전.
        scope.chooseEngine(WorkBook.OPENAI); scope.model(WorkBook.OPENAI, "gpt-6-luna");
        List<SpokenModels.Offer> offers = VoiceControlService.offers(store, scope);
        assertTrue("offered by voice too, as OpenAI API's", offers.stream().anyMatch(o -> WorkBook.OPENAI.equals(o.engine()) && OpenAiDecisions.MODEL_ID.equals(o.id()) && "GPT 디시전".equals(o.label())));
        assertTrue("never ChatGPT's", offers.stream().noneMatch(o -> WorkBook.CHATGPT.equals(o.engine()) && OpenAiDecisions.MODEL_ID.equals(o.id())));
        a = page("control");
        line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        PopupWindow menu = BrowserModelTests.latest();
        assertTrue(menu.isShowing());
        View card = laidOut(menu);
        assertNull("not among OpenAI API's models", PopupMenuTests.text(card, "GPT 디시전"));
        View luna = PopupMenuTests.text(card, "GPT-6 Luna");
        assertNotNull("the API's models listed", luna);
        judges = PopupMenuTests.text(card, "디시전");
        assertNotNull(judges);
        View depth = PopupMenuTests.text(card, "다른 AI");
        top(judges, depth, "디시전 heads the menu's rows");
        assertNotNull("a price beside an API model", PopupMenuTests.find(card, v -> v instanceof TextView t && t.getText().toString().startsWith("$")));
        shot(card, "openai_api_voice_menu" + suffix);
        click(row(judges));
        PopupWindow side = BrowserModelTests.latest();
        View sideCard = laidOut(side);
        View gemini = PopupMenuTests.text(sideCard, "Gemini 디시전"), gpt = PopupMenuTests.text(sideCard, "GPT 디시전");
        assertNotNull("Gemini 디시전 in the same card", gemini);
        assertNotNull("GPT 디시전 in the same card", gpt);
        top(gemini, gpt, "Gemini 디시전, then GPT 디시전");
        shot(sideCard, "openai_api_voice_judges" + suffix);
        click(row(gpt));
        ScopedModels now = ScopedModels.voiceControl(store);
        assertEquals("OpenAI API now", WorkBook.OPENAI, now.engine());
        assertEquals("the mode's choice now", OpenAiDecisions.MODEL_ID, now.model(WorkBook.OPENAI));
        assertEquals("its name on the line", "GPT 디시전", new TeamRoster(store).label(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID));
        assertTrue("no thinking level", new TeamRoster(store).profile(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID).efforts.isEmpty());
        if (side.isShowing()) side.dismiss();
        if (menu.isShowing()) menu.dismiss();
        idle();
        // Opened again: the row says the judge in use, checked in its card.
        click(PopupMenuTests.find(page("control").getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown()));
        View again = laidOut(BrowserModelTests.latest());
        assertNotNull("the row names the judge in use", PopupMenuTests.find(again, v -> v.isSelected() == false && "디시전, GPT 디시전".equals(String.valueOf(v.getContentDescription()))));
    }
    private View laidOut(PopupWindow window) {
        View card = window.getContentView();
        card.measure(View.MeasureSpec.makeMeasureSpec(window.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        return card;
    }
    /** The pressable row a text is in. */
    private static View row(View text) {
        View v = text;
        while (v != null && !v.hasOnClickListeners()) v = v.getParent() instanceof View p ? p : null;
        return v == null ? text : v;
    }
    @Test public void theVoiceMenuOnAPhone() throws Exception { menu(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theVoiceMenuOnAnUnfoldedFold() throws Exception { menu("_fold"); }

    /** 0.4.770 kept GPT 디시전 under ChatGPT: moved to OpenAI API once, the mode's AI with it; a later ChatGPT choice stays. */
    @Test public void aChoiceOfGptDecisionUnderChatgptMovesOnce() throws Exception {
        AppStore store = store();
        store.settings.edit().remove("voiceControlGptDecisionMoved")
            .putString("voiceControlModels", new JSONObject().put("engine", WorkBook.CHATGPT).put("models", new JSONObject().put(WorkBook.CHATGPT, OpenAiDecisions.MODEL_ID)).toString()).commit();
        ScopedModels moved = ScopedModels.voiceControl(store);
        assertEquals(WorkBook.OPENAI, moved.engine());
        assertEquals(OpenAiDecisions.MODEL_ID, moved.model(WorkBook.OPENAI));
        moved.chooseEngine(WorkBook.CHATGPT); moved.model(WorkBook.CHATGPT, "gpt-6.1-sol");
        assertEquals("once: a ChatGPT choice later is left", WorkBook.CHATGPT, ScopedModels.voiceControl(store).engine());
    }
}
