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
import dev.jun.gyeot.core.DecisionModels;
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
        View shared = PopupMenuTests.text(decor, "ChatGPT 구독에 있는 모델 2개");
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
        assertNotNull("said: the plan has it, free there", has(decor, "ChatGPT 구독으로 쓰면 무료"));
        assertNull("no 구독에도", has(decor, "구독에도"));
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
     * 음성조작's model menu: the judges are its first page, apart from any AI's models (준: "음성조작은 디시전을 메인으로 하고 디시전은
     * 다른 모델이랑 같이 두지마"; before, "디시전끼리 모아줘"). Without the OpenAI API key GPT 디시전 says 키 필요 and picking it
     * changes nothing; with it, picked there, it judges and the mode's AI stays. The AI is one row, its own page: OpenAI API's
     * models grouped (GPT, 전문 모델, o 시리즈 …), priced, never "구독에도" or "요금 모름".
     */
    private void menu(String suffix) throws Exception {
        subscribed();
        AppStore store = store();
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.CHATGPT); scope.model(WorkBook.CHATGPT, "gpt-6.1-sol");
        VoiceControlService.aiAuto(store, false);
        assertFalse("no key, no GPT 디시전", GptDecisions.usable(store));
        assertTrue("no key: not offered by voice", VoiceControlService.offers(store, scope).stream().noneMatch(o -> OpenAiDecisions.MODEL_ID.equals(o.id())));
        MainActivity a = page("control");
        View line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        PopupWindow none = BrowserModelTests.latest();
        View noneCard = laidOut(none);
        View noKey = PopupMenuTests.text(noneCard, "GPT 디시전");
        assertNotNull("GPT 디시전 on the judges' page, saying what it needs", noKey);
        assertNotNull("키 필요", PopupMenuTests.find(noneCard, v -> "GPT 디시전, 키 필요".equals(String.valueOf(v.getContentDescription()))));
        assertNull("no AI's models on the judges' page", VoiceControlTests.besideTheAiRow(noneCard, v -> v instanceof TextView t && v.isShown() && "GPT-6.1-Sol".contentEquals(t.getText())));
        assertNotNull("the AI's row names its model", PopupMenuTests.text(noneCard, "GPT-6.1-Sol"));
        click(row(noKey));
        assertEquals("picking it without its key changes nothing", DecisionModels.NONE, VoiceControlService.judging(store));
        assertEquals("gpt-6.1-sol", ScopedModels.voiceControl(store).model(WorkBook.CHATGPT));
        assertEquals(WorkBook.CHATGPT, ScopedModels.voiceControl(store).engine());
        for (Dialog d : org.robolectric.shadows.ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        if (none.isShowing()) none.dismiss();
        idle();

        keyed();
        assertTrue(GptDecisions.usable(store));
        // OpenAI API chosen as the AI: its page lists its models grouped, priced, with no judge among them.
        scope.chooseEngine(WorkBook.OPENAI); scope.model(WorkBook.OPENAI, "gpt-6-luna");
        List<SpokenModels.Offer> offers = VoiceControlService.offers(store, scope);
        assertTrue("offered by voice, as OpenAI API's", offers.stream().anyMatch(o -> WorkBook.OPENAI.equals(o.engine()) && OpenAiDecisions.MODEL_ID.equals(o.id()) && "GPT 디시전".equals(o.label())));
        assertTrue("never ChatGPT's", offers.stream().noneMatch(o -> WorkBook.CHATGPT.equals(o.engine()) && OpenAiDecisions.MODEL_ID.equals(o.id())));
        a = page("control");
        line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        click(line);
        PopupWindow menu = BrowserModelTests.latest();
        assertTrue(menu.isShowing());
        View card = laidOut(menu);
        View gemini = PopupMenuTests.text(card, "Gemini 디시전"), gpt = PopupMenuTests.text(card, "GPT 디시전");
        assertNotNull(gemini); assertNotNull(gpt);
        top(gemini, gpt, "Gemini 디시전, then GPT 디시전");
        View aiRow = PopupMenuTests.text(card, "판단하는 AI");
        assertNotNull("no judge yet: the AI judges, one row", aiRow);
        top(gpt, aiRow, "the judges first");
        shot(card, "openai_api_voice_judges" + suffix);
        click(row(aiRow));
        card = laidOut(menu);
        assertNull("no judge among OpenAI API's models", PopupMenuTests.text(card, "GPT 디시전"));
        assertNotNull("the API's models listed", PopupMenuTests.text(card, "GPT-6 Luna"));
        assertNotNull("grouped", PopupMenuTests.text(card, "GPT"));
        assertNull("no 구독에도", has(card, "구독에도"));
        assertNull("no 요금 모름", has(card, "요금 모름"));
        assertNotNull("a price beside an API model", PopupMenuTests.find(card, v -> v instanceof TextView t && t.getText().toString().startsWith("$")));
        assertNotNull("‹ back", PopupMenuTests.find(card, v -> "뒤로, 판단하는 AI".equals(String.valueOf(v.getContentDescription()))));
        shot(card, "openai_api_voice_menu" + suffix);
        click(PopupMenuTests.find(card, v -> "뒤로, 판단하는 AI".equals(String.valueOf(v.getContentDescription()))));
        card = laidOut(menu);
        click(row(PopupMenuTests.text(card, "GPT 디시전")));
        assertEquals("GPT 디시전 judges", dev.jun.gyeot.core.DecisionChoice.GPT, VoiceControlService.judging(store));
        ScopedModels now = ScopedModels.voiceControl(store);
        assertEquals("the AI stays OpenAI API's model", "gpt-6-luna", now.model(WorkBook.OPENAI));
        if (menu.isShowing()) menu.dismiss();
        idle();
        // Opened again: the judge in use checked; the AI's row is now the one for unsure words.
        click(PopupMenuTests.find(page("control").getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown()));
        View again = laidOut(BrowserModelTests.latest());
        assertNotNull("checked", PopupMenuTests.find(again, v -> "GPT 디시전, 선택됨".equals(String.valueOf(v.getContentDescription()))));
        assertNotNull(PopupMenuTests.text(again, "확신 없을 때 AI"));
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
        // Moved to OpenAI API, then (0.4.798) out of the AI's models into the judge's own place: GPT 디시전 judges, the AI is 자동.
        assertEquals(dev.jun.gyeot.core.DecisionChoice.GPT, VoiceControlService.judgeChosen(store));
        assertTrue(VoiceControlService.aiAuto(store));
        assertNotEquals("no judge among the AI's models", OpenAiDecisions.MODEL_ID, moved.model(WorkBook.OPENAI));
        assertNotEquals(OpenAiDecisions.MODEL_ID, moved.model(WorkBook.CHATGPT));
        moved.chooseEngine(WorkBook.CHATGPT); moved.model(WorkBook.CHATGPT, "gpt-6.1-sol");
        assertEquals("once: a ChatGPT choice later is left", WorkBook.CHATGPT, ScopedModels.voiceControl(store).engine());
    }

    /** Transient OpenAI 5xx responses during phone control retry up to twice before failing, never retrying 4xx. */
    @Test public void phoneModelRetriesTransientServerErrors() throws Exception {
        subscribed();
        OpenAiAccount account = store().openai;
        account.phoneSocketUnavailable(account.phoneFormatGeneration());
        account.rememberPhonePlans("gpt-6.1-sol", account.phoneFormatGeneration());
        OpenAiClient.PhoneHttp realHttp = OpenAiClient.phoneHttp;
        java.util.function.Function<OpenAiAccount, String> realBearer = OpenAiClient.phoneBearer;
        long realRetryMs = OpenAiClient.phoneRetryMs;
        try {
            OpenAiClient.phoneBearer = a -> "test-token";
            OpenAiClient.phoneRetryMs = 0;
            java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
            List<String> notices = new java.util.ArrayList<>();
            String sse = "event: response.completed\n"
                + "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"resp_ok\",\"output\":[{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"output_text\",\"text\":\"{\\\"tool\\\":\\\"phone_screen\\\",\\\"args\\\":{},\\\"message\\\":\\\"\\\"}\"}]}]}}\n\n";
            OpenAiClient.phoneHttp = (method, url, headers, body, timeoutMs, cancel) -> {
                int n = calls.incrementAndGet();
                if (n <= 2) return new OpenAiAccount.Http.Exchange(n == 1 ? 500 : 503,
                    new java.io.ByteArrayInputStream("{\"error\":{\"message\":\"server blip\"}}".getBytes(java.nio.charset.StandardCharsets.UTF_8)), () -> {});
                return new OpenAiAccount.Http.Exchange(200,
                    new java.io.ByteArrayInputStream(sse.getBytes(java.nio.charset.StandardCharsets.UTF_8)), () -> {});
            };
            JSONArray input = new JSONArray().put(new JSONObject().put("role", "user").put("content", "트레이딩뷰에서 이더리움 차트 띄워줘"));
            try (dev.jun.gyeot.core.PhoneAgent.Model model = OpenAiClient.phoneModel(account, "gpt-6.1-sol", "2026-12-09 11:39", "", () -> {}, new java.util.concurrent.atomic.AtomicReference<>(), () -> {}, false, notices::add)) {
                dev.jun.gyeot.core.PhoneAgent.Reply reply = model.respond(input);
                assertEquals("phone_screen", reply.output.getJSONObject(0).getString("name"));
            }
            assertEquals("retried twice and succeeded on third", 3, calls.get());
            assertTrue("notices recorded retries · " + notices, notices.stream().anyMatch(s -> s.contains("서버 일시 오류(500)")));
            assertTrue("notices recorded second retry · " + notices, notices.stream().anyMatch(s -> s.contains("서버 일시 오류(503)")));

            // 400 is never retried.
            calls.set(0);
            OpenAiClient.phoneHttp = (method, url, headers, body, timeoutMs, cancel) -> {
                calls.incrementAndGet();
                return new OpenAiAccount.Http.Exchange(400,
                    new java.io.ByteArrayInputStream("{\"error\":{\"message\":\"bad request\"}}".getBytes(java.nio.charset.StandardCharsets.UTF_8)), () -> {});
            };
            try (dev.jun.gyeot.core.PhoneAgent.Model model = OpenAiClient.phoneModel(account, "gpt-6.1-sol", "2026-12-09 11:39", "", () -> {}, new java.util.concurrent.atomic.AtomicReference<>(), () -> {}, false, s -> {})) {
                assertThrows(dev.jun.gyeot.core.ProviderError.class, () -> model.respond(input));
            }
            assertEquals("400 not retried", 1, calls.get());
        } finally {
            OpenAiClient.phoneHttp = realHttp;
            OpenAiClient.phoneBearer = realBearer;
            OpenAiClient.phoneRetryMs = realRetryMs;
        }
    }
}
