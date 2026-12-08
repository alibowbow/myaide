package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.DecisionModels;
import dev.jun.gyeot.core.DecisionPicture;
import dev.jun.gyeot.core.DecisionRegistry;
import dev.jun.gyeot.core.DecisionStats;
import dev.jun.gyeot.core.OpenRouterCatalog;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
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
 * 설정 → 음성 대화 · 조작 → 디시전 and OpenRouter's model list (준, 2026-12-08: Decision Intelligence Layer, OpenRouter 통합 및 AI
 * 모델 자동 갱신). A fake OpenRouter answers the models API with the six decision models of OpenRouter's own docs (tools/fixtures/
 * openrouter) and a chat model; openrouter.ai is never reached. The list is read (the three reads), kept, and kept as it was when
 * a read fails; the job is set every 6 hours while the key is there and gone when 끔; the page shows the direct judges with the
 * OpenRouter models, filters, OpenRouter 디시전's pick, this phone's own counts and last calls, and a model's menu pins it and
 * makes it 음성조작's judge; a decision to OpenRouter carries the screen as an image_url part (none to a model that reads no
 * images) and is counted. Phone and an unfolded Fold.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class DecisionCenterTests {
    private final java.util.function.BiFunction<String, String, OpenRouterModels.Read> realReader = OpenRouterModels.reader;
    private final java.util.function.BiFunction<String, JSONObject, OpenRouterModels.Read> realPoster = OpenRouterModels.poster;
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private final List<String> read = new ArrayList<>(), keysSent = new ArrayList<>();
    private boolean down;

    @Before public void fake() throws Exception {
        JSONObject decisions = new JSONObject(fixture());
        JSONObject chat = new JSONObject("{\"id\":\"meta/llama-5\",\"name\":\"Meta: Llama 5\",\"created\":1795000000,\"context_length\":131072,"
            + "\"architecture\":{\"input_modalities\":[\"text\"],\"output_modalities\":[\"text\"]},\"pricing\":{\"prompt\":\"0\",\"completion\":\"0\"},\"endpoints\":[\"/api/v1/chat/completions\"]}");
        JSONArray all = new JSONArray(); all.put(chat);
        for (int i = 0; i < decisions.getJSONArray("data").length(); i++) all.put(decisions.getJSONArray("data").get(i));
        JSONObject unavailable = new JSONObject().put("error", new JSONObject().put("message", "Service Unavailable"));
        JSONObject none = new JSONObject().put("data", new JSONArray()).put("total_count", 0);
        JSONObject every = new JSONObject().put("data", all).put("total_count", all.length());
        OpenRouterModels.reader = (url, key) -> {
            read.add(url);
            if (key != null && !key.isEmpty()) keysSent.add(url);
            if (down) return new OpenRouterModels.Read(503, unavailable);
            if (url.contains("endpoints=/api/alpha/decisions")) return new OpenRouterModels.Read(200, decisions);
            if (url.contains("endpoints=")) return new OpenRouterModels.Read(200, none);
            return new OpenRouterModels.Read(200, every);
        };
    }
    /** OpenRouter's docs sample (the tests run in app/, the build in the repository). */
    static String fixture() throws Exception {
        Path p = Path.of("../tools/fixtures/openrouter/models_decisions_image.json");
        if (!Files.exists(p)) p = Path.of("tools/fixtures/openrouter/models_decisions_image.json");
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
    }
    /** A sync a page started on its own thread (net) has ended: a test's syncNow is never turned away by the one before. */
    private static void settled() throws Exception {
        store().openrouterModels.drained();
        for (int i = 0; i < 500 && store().openrouterModels.syncing(); i++) Thread.sleep(10);
    }
    @After public void restore() throws Exception {
        settled();
        OpenRouterModels.reader = realReader; OpenRouterModels.poster = realPoster;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENROUTER).commit();
        store().settings.edit().remove(VoiceControlService.JUDGE).remove(DecisionChoice.KEY).remove(OpenRouterModels.MODE).remove(OpenRouterModels.MODEL).remove(OpenRouterModels.SYNC_HOURS).commit();
        store().openrouterModels.kept = OpenRouterCatalog.Kept.none();
        DecisionPicture.forget();
    }
    /**
     * The key in. The app's start thread (GyeotApp's "media-index": OpenRouterModels.started syncs at once when a key is there and
     * the list is old) is waited for first: it ran late under a loaded build machine, saw this key and synced beside the test's own
     * syncNow, which then said no (one sync at a time).
     */
    private static void keyed() {
        for (Thread t : Thread.getAllStackTraces().keySet()) if ("media-index".equals(t.getName())) { try { t.join(30_000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENROUTER, "iv:sealed").commit();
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
        List<View> scrolls = new ArrayList<>();
        PopupMenuTests.find(a.getWindow().getDecorView(), v -> { if (v instanceof android.widget.ScrollView && v.isShown()) scrolls.add(v); return false; });
        View scroll = scrolls.stream().max(java.util.Comparator.comparingInt(View::getWidth)).orElse(null);
        shot(scroll == null ? a.getWindow().getDecorView() : ((android.view.ViewGroup) scroll).getChildAt(0), name);
    }
    private static MainActivity page(String name) {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, name)).setup().get();
        settle(a); return a;
    }

    private void center(String suffix) throws Exception {
        AppStore store = store();
        // Without an OpenRouter key: the three direct judges, 키 넣기, no calls yet.
        MainActivity a = page(DecisionCenterUi.PAGE);
        View decor = a.getWindow().getDecorView();
        assertNotNull("음성조작's judge row", starts(decor, "음성조작"));
        assertNotNull("폰 조작's row", starts(decor, "폰 조작 · 퍼레 반응"));
        assertNotNull("OpenRouter's key first", starts(decor, "OpenRouter 키 넣기"));
        assertNotNull("the direct three", starts(decor, "모델 3개"));
        assertNotNull(starts(decor, "Gemini 디시전")); assertNotNull(starts(decor, "Liquid 디시전"));
        tall(a, "decisions_empty" + suffix);

        // The key and OpenRouter's list (the three reads).
        keyed();
        assertTrue("a good sync", store.openrouterModels.syncNow("시험"));
        assertTrue("every model, the decision models and the extraction models read · " + read, read.stream().anyMatch(u -> u.contains("output_modalities=all&limit=1000"))
            && read.stream().anyMatch(u -> u.contains("endpoints=/api/alpha/decisions")) && read.stream().anyMatch(u -> u.contains("endpoints=/api/alpha/extractions")));
        assertTrue("the public list is read without the key (OpenRouter: decisions only) · " + keysSent, keysSent.isEmpty());
        assertEquals("seven models kept", 7, store.openrouterModels.kept.models().size());
        assertEquals("six of them decision models", 6, store.openrouterModels.kept.decisions().size());
        assertTrue("kept on the phone", new File(RuntimeEnvironment.getApplication().getFilesDir(), "openrouter/catalog.json").exists());
        // This phone's own calls (as DecisionLog counts them): the last ones and the counts.
        for (int i = 0; i < 3; i++) store.decisionLog.record(new DecisionStats.Call(System.currentTimeMillis() - 1000 + i, DecisionStats.VOICE_CONTROL, DecisionChoice.OPENROUTER,
            "microsoft/microsoft-decision-1.1", "microsoft/microsoft-decision-1.1-20261117", "Microsoft", 700 + i * 100, true, "", 0.91, true, 0.00005));
        store.decisionLog.flush();
        a = page(DecisionCenterUi.PAGE); decor = a.getWindow().getDecorView();
        assertNotNull("how it picks", starts(decor, "고르는 방식 · 자동"));
        assertEquals("자동 picks Microsoft-Decision-1.1 (outside index 67.8 and the cheaper of its band)", "microsoft/microsoft-decision-1.1", store.openrouterModels.pick().id());
        assertNotNull("the pick said", has(decor, "Microsoft-Decision-1.1 · 외부 지수 67.8"));
        assertNotNull("every decision model in one list (three direct, Gemini's twin on its row, five more)", starts(decor, "모델 8개"));
        assertNull("Gemini 디시전 is direct only (its OpenRouter twin is not used)", has(decor, "OpenRouter도"));
        assertNotNull("an OpenRouter-only model", starts(decor, "Bison 1"));
        assertNotNull("this phone's own counts on its row", has(decor, "이 폰 3번 · 답 100%"));
        assertNotNull("the last calls", has(decor, "음성조작 · OpenRouter · Microsoft-Decision-1.1"));
        assertNotNull("the cost said", has(decor, "모델이 알려 준 비용"));
        assertNull("no chat model among decision models", starts(decor, "Llama 5"));
        tall(a, "decisions_keyed" + suffix);
        // The filter: 무료 has none (every one has a price).
        click(PopupMenuTests.text(decor, "무료"));
        a = page(DecisionCenterUi.PAGE); decor = a.getWindow().getDecorView();
        assertNotNull(starts(decor, "이 보기에 맞는 모델이 없어요"));
        click(PopupMenuTests.text(decor, "전체"));

        // A model's menu: pinned as OpenRouter 디시전's, then 음성조작's judge.
        a = page(DecisionCenterUi.PAGE); decor = a.getWindow().getDecorView();
        click(starts(decor, "HeyGen Decision"));
        Dialog menu = ShadowDialog.getLatestDialog(); assertTrue("the model's menu", menu.isShowing()); View card = menu.getWindow().getDecorView();
        shot(card, "decisions_model_menu" + suffix);
        assertNotNull("test it (a paid model: its price said)", has(card, "테스트 · 화면 10개 · $0.07 / 100만 입력"));
        click(PopupMenuTests.text(card, "음성조작에 OpenRouter 디시전"));
        assertEquals(DecisionRegistry.PINNED, store.openrouterModels.mode());
        assertEquals("heygen/heygen-decision-1", store.openrouterModels.pinned());
        assertEquals("음성조작 judges with it", DecisionChoice.OPENROUTER, VoiceControlService.judging(store));
        if (menu.isShowing()) menu.dismiss(); idle();
        a = page(DecisionCenterUi.PAGE); decor = a.getWindow().getDecorView();
        assertNotNull("the row says so", has(decor, "OpenRouter 디시전 · HeyGen Decision"));
        // 폰 조작's menu lists OpenRouter 디시전.
        click(starts(decor, "폰 조작 · 퍼레 반응"));
        menu = ShadowDialog.getLatestDialog(); card = menu.getWindow().getDecorView();
        View or = starts(card, "OpenRouter 디시전");
        assertNotNull(or);
        click(or);
        assertTrue("폰 조작 on OpenRouter 디시전", Decisions.resolveQuiet(store).openrouter());
        if (menu.isShowing()) menu.dismiss(); idle();

        // OpenRouter's page: the list's section, and every model to browse.
        a = page("openrouter"); decor = a.getWindow().getDecorView();
        assertNotNull(starts(decor, "지금 새로 받기"));
        assertNotNull("counted · " , has(decor, "7개 · 디시전 6 · 무료 1"));
        assertNotNull(starts(decor, "자동 업데이트"));
        assertNotNull(starts(decor, "새 무료 디시전 모델 자동 평가"));
        assertNotNull(has(decor, "대화 1 · 디시전 6"));
        tall(a, "openrouter_models" + suffix);
        click(starts(decor, "모든 모델 보기"));
        Dialog sheet = ShadowDialog.getLatestDialog(); assertTrue(sheet.isShowing());
        View s = sheet.getWindow().getDecorView();
        assertNotNull("the chat model too", starts(s, "Llama 5"));
        EditText search = (EditText) PopupMenuTests.find(s, v -> v instanceof EditText);
        search.setText("micro"); idle();
        assertNotNull(starts(s, "Microsoft-Decision-1.1"));
        assertNull("only what matches", starts(s, "Llama 5"));
        sheet.dismiss(); idle();
    }
    @Test public void thePageOnAPhone() throws Exception { center(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void thePageOnAnUnfoldedFold() throws Exception { center("_fold"); }

    /** A chat model of a company ("Mistral: Mistral Chat 3"), free every fifth. */
    private static JSONObject chatModel(String maker, String label, int i) throws Exception {
        return new JSONObject().put("id", maker + "/chat-" + i).put("name", label + ": " + label + " Chat " + i).put("created", 1790000000L + i).put("context_length", 32768)
            .put("architecture", new JSONObject().put("input_modalities", new JSONArray().put("text")).put("output_modalities", new JSONArray().put("text")))
            .put("pricing", new JSONObject().put("prompt", i % 5 == 0 ? "0" : "0.000001").put("completion", i % 5 == 0 ? "0" : "0.000002"))
            .put("endpoints", new JSONArray().put("/api/v1/chat/completions"));
    }
    /** Every text shown under root, in the order it is laid out (a card's header before its rows, card after card). */
    private static List<String> shownTexts(View root) { List<String> out = new ArrayList<>(); for (TextView t : PopupMenuTests.texts(root)) out.add(t.getText().toString()); return out; }

    /**
     * 모든 모델 보기 (준, 2026-12-09: "모두보기를 일렬로 나열하지 말고 체계적으로 볼 수 있게 정리"): the models in one card per company,
     * the companies with the most first; with more than 60 the cards start closed and a header opens its own; the kind switch
     * (디시전) shows only decision models with every card open; a search narrows and opens; Gemini Decision 1 (a direct twin)
     * says it is used directly; a model OpenRouter no longer lists sits in the last card, 제공 종료, closed.
     */
    private void grouped(String suffix) throws Exception {
        AppStore store = store();
        JSONObject decisions = new JSONObject(fixture());
        JSONArray first = new JSONArray();
        for (int i = 0; i < 30; i++) first.put(chatModel("mistralai", "Mistral", i));
        for (int i = 0; i < 25; i++) first.put(chatModel("qwen", "Qwen", i));
        for (int i = 0; i < 12; i++) first.put(chatModel("meta-llama", "Meta", i));
        for (int i = 0; i < decisions.getJSONArray("data").length(); i++) first.put(decisions.getJSONArray("data").get(i));
        JSONArray second = new JSONArray(first.toString());
        first.put(new JSONObject(chatModel("oldco", "OldCo", 1).toString()));
        JSONObject none = new JSONObject().put("data", new JSONArray()).put("total_count", 0);
        boolean[] later = {false};
        OpenRouterModels.reader = (url, key) -> {
            try {
                if (url.contains("endpoints=/api/alpha/decisions")) return new OpenRouterModels.Read(200, decisions);
                if (url.contains("endpoints=")) return new OpenRouterModels.Read(200, none);
                JSONArray all = later[0] ? second : first;
                return new OpenRouterModels.Read(200, new JSONObject().put("data", all).put("total_count", all.length()));
            } catch (Exception e) { throw new RuntimeException(e); }
        };
        keyed();
        assertTrue(store.openrouterModels.syncNow("시험"));
        later[0] = true;
        assertTrue(store.openrouterModels.syncNow("시험 2"));
        assertTrue("OldCo's model kept as no longer listed", store.openrouterModels.kept.models().stream().anyMatch(m -> m.id().equals("oldco/chat-1") && m.gone()));

        MainActivity a = page("openrouter");
        click(starts(a.getWindow().getDecorView(), "모든 모델 보기"));
        Dialog sheet = ShadowDialog.getLatestDialog(); assertTrue(sheet.isShowing());
        View s = sheet.getWindow().getDecorView();
        // 전체: 73 models, 8 companies (+ the no longer listed one): closed cards, the most models first, 제공 종료 last.
        assertNotNull("the count · " + shownTexts(s), PopupMenuTests.text(s, "73개 · 회사 8곳"));
        assertNotNull("the kind at the end of its line", PopupMenuTests.text(s, "디시전"));
        assertNotNull("the 보기 row", starts(s, "보기 · 모두 · 새로운 순"));
        List<String> texts = shownTexts(s);
        int mistral = texts.indexOf("Mistral"), qwen = texts.indexOf("Qwen"), meta = texts.indexOf("Meta"), baseten = texts.indexOf("Baseten"), gone = texts.indexOf("제공 종료 · 목록에서 빠진 모델");
        assertTrue("company cards, most models first, 제공 종료 last · " + texts, mistral >= 0 && mistral < qwen && qwen < meta && meta < baseten && baseten < gone);
        assertNotNull("a card's header counts · " + texts, PopupMenuTests.text(s, "30개 · 무료 6"));
        assertNull("closed at first: no model rows", starts(s, "Mistral Chat"));
        assertNull("제공 종료 closed", starts(s, "OldCo Chat"));
        sheetShots(sheet, "openrouter_models_grouped_closed" + suffix);
        View header = PopupMenuTests.text(s, "Mistral");
        while (!header.isClickable() && header.getParent() instanceof View p) header = p;
        assertEquals("said by a screen reader", "Mistral, 30개, 접힘", String.valueOf(header.getContentDescription()));
        click(header);
        assertNotNull("opened: its rows", starts(s, "Mistral Chat 29"));
        assertNull("the others stay closed", starts(s, "Qwen Chat"));
        header = PopupMenuTests.text(s, "Mistral"); while (!header.isClickable() && header.getParent() instanceof View p) header = p;
        assertEquals("Mistral, 30개, 펼침", String.valueOf(header.getContentDescription()));
        assertNotNull("a row says what it is, its company left out", has(s, "대화 · $1.00 / 100만 입력"));
        click(PopupMenuTests.text(s, "제공 종료 · 목록에서 빠진 모델"));
        assertNotNull("제공 종료 opened", starts(s, "OldCo Chat 1"));
        assertNotNull(has(s, "OldCo · 대화"));
        sheetShots(sheet, "openrouter_models_grouped" + suffix);

        // 디시전: the six decision models in their companies' cards, all open; Gemini Decision 1 is used directly.
        click(PopupMenuTests.text(s, "디시전"));
        assertNotNull(PopupMenuTests.text(s, "6개 · 회사 5곳"));
        assertNotNull("open at once", starts(s, "Bison 1"));
        assertNotNull(starts(s, "Microsoft-Decision-1.1"));
        assertNull("no chat model", starts(s, "Mistral Chat"));
        assertNull(PopupMenuTests.text(s, "Mistral"));
        assertNotNull("the direct twin said · " + shownTexts(s), has(s, "직접 연결로 써요"));
        sheetShots(sheet, "openrouter_models_grouped_decisions" + suffix);

        // A search narrows and opens what it finds.
        click(PopupMenuTests.text(s, "전체"));
        EditText search = (EditText) PopupMenuTests.find(s, v -> v instanceof EditText);
        search.setText("qwen"); idle();
        assertNotNull(PopupMenuTests.text(s, "25개 · 회사 1곳"));
        assertNotNull("found and open", starts(s, "Qwen Chat 24"));
        assertNull(PopupMenuTests.text(s, "Mistral"));
        // A filter: 무료 in the 보기 card.
        search.setText(""); idle();
        click(starts(s, "보기 · 모두"));
        android.widget.PopupWindow card = BrowserModelTests.latest();
        View menu = card != null ? card.getContentView() : ShadowDialog.getLatestDialog().getWindow().getDecorView();
        click(PopupMenuTests.text(menu, "무료"));
        assertNotNull("free only · " + shownTexts(s), PopupMenuTests.text(s, "14개 · 회사 3곳"));
        assertNotNull(starts(s, "보기 · 무료 · 새로운 순"));
        sheet.dismiss(); idle();
    }
    /** The sheet laid out as a phone shows it (the screen's width less its gutters, 580dp at most; 86% high). */
    private static void settle(Dialog d) {
        View v = d.getWindow().getDecorView(); var m = v.getResources().getDisplayMetrics();
        int width = Math.min(m.widthPixels - Math.round(24 * m.density), Math.round(580 * m.density));
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Math.round(m.heightPixels * .86f), View.MeasureSpec.AT_MOST));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
    }
    /** The sheet as it opens, and all of what scrolls in it. */
    private static void sheetShots(Dialog d, String name) throws Exception {
        settle(d);
        View s = d.getWindow().getDecorView();
        shot(s, name);
        List<View> scrolls = new ArrayList<>();
        PopupMenuTests.find(s, v -> { if (v instanceof android.widget.ScrollView && v.isShown()) scrolls.add(v); return false; });
        if (scrolls.isEmpty()) return;
        View inner = ((android.view.ViewGroup) scrolls.get(0)).getChildAt(0);
        inner.measure(View.MeasureSpec.makeMeasureSpec(scrolls.get(0).getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        inner.layout(0, 0, inner.getMeasuredWidth(), inner.getMeasuredHeight());
        shot(inner, name + "_all");
    }
    @Test public void allModelsAreGroupedOnAPhone() throws Exception { grouped(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void allModelsAreGroupedOnAnUnfoldedFold() throws Exception { grouped("_fold"); }

    private static View laidOut(android.widget.PopupWindow window) {
        View card = window.getContentView();
        card.measure(View.MeasureSpec.makeMeasureSpec(window.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        return card;
    }
    private static View said(View root, String description) { return PopupMenuTests.find(root, v -> description.equals(String.valueOf(v.getContentDescription()))); }
    private static android.widget.PopupWindow openControlMenu() {
        MainActivity a = page("control");
        View line = PopupMenuTests.find(a.getWindow().getDecorView(), v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        assertNotNull("음성조작's model line", line);
        click(line);
        return BrowserModelTests.latest();
    }
    /**
     * 음성조작's menu picks OpenRouter's models one by one (준: "음성조작에 open라우터 모델이 선택이 안돼", "기존에 우리가 쓰는 지피티
     * 제미나이 리퀴드는 그걸 쓰고 나머지는 오픈라우터꺼 쓰기"): the OpenRouter row opens a side card of every decision model but
     * the app's own three (Gemini Decision 1 goes direct), and no chat model; one picked judges, by its name on the line.
     */
    private void voiceControl(String suffix) throws Exception {
        AppStore store = store();
        settled();
        // No key: the row says 키 필요.
        android.widget.PopupWindow menu = openControlMenu();
        View card = laidOut(menu);
        assertNotNull("OpenRouter on the judges' page, 키 필요", said(card, "OpenRouter, 키 필요"));
        assertNotNull("the direct three", PopupMenuTests.text(card, "Gemini 디시전"));
        menu.dismiss(); idle();
        // The key, no list yet: it is fetched as the menu opens and the card says so.
        keyed();
        menu = openControlMenu(); card = laidOut(menu);
        View row = said(card, "OpenRouter, 목록 받는 중");
        assertNotNull("no list yet: 목록 받는 중", row);
        click(row);
        View side = laidOut(BrowserModelTests.latest());
        assertNotNull("the side card says it", has(side, "목록을 받는 중이에요"));
        menu.dismiss(); idle(); settled();
        assertFalse("the list was fetched · " + read, store.openrouterModels.kept.models().isEmpty());
        // The list: every OpenRouter decision model but Gemini's own, the best known first; no chat model.
        menu = openControlMenu(); card = laidOut(menu);
        row = said(card, "OpenRouter, 5개");
        assertNotNull("five OpenRouter models (Gemini Decision 1 goes direct)", row);
        click(row);
        android.widget.PopupWindow sideWindow = BrowserModelTests.latest();
        side = laidOut(sideWindow);
        shot(side, "voice_control_openrouter" + suffix);
        assertNotNull("앱이 고름 with what it picks", said(side, "앱이 고름 · 자동, Microsoft-Decision-1.1"));
        assertNotNull(said(side, "Microsoft-Decision-1.1, $0.042/M · 그림"));
        assertNotNull(said(side, "Bison 1, $0.10/M · 그림"));
        assertNull("Gemini Decision 1 is Gemini 디시전's, never OpenRouter's", has(side, "Gemini Decision 1"));
        assertNull("no chat model", has(side, "Llama 5"));
        click(said(side, "Bison 1, $0.10/M · 그림"));
        assertEquals("OpenRouter 디시전 judges", DecisionModels.OPENROUTER, VoiceControlService.judging(store));
        assertEquals("Bison 1 pinned", "baseten/bison-1", store.openrouterModels.pinned());
        assertEquals(DecisionRegistry.PINNED, store.openrouterModels.mode());
        assertEquals("named by its model", "Bison 1", VoiceControlService.judgeName(store, VoiceControlService.judgeNow(store)));
        assertTrue("the settings line names it · " + VoiceControlUi.summary(store), VoiceControlUi.summary(store).startsWith("Bison 1"));
        if (menu.isShowing()) menu.dismiss(); idle();
        // Opened again: the row says it, and the model in use is checked.
        menu = openControlMenu(); card = laidOut(menu);
        row = said(card, "OpenRouter, 사용 중 · Bison 1");
        assertNotNull("사용 중 · Bison 1", row);
        click(row);
        side = laidOut(BrowserModelTests.latest());
        assertNotNull("checked", said(side, "Bison 1, $0.10/M · 그림, 선택됨"));
        // 앱이 고름 again: the mode's pick, still OpenRouter 디시전.
        click(said(side, "앱이 고름 · 자동, Microsoft-Decision-1.1"));
        assertEquals(DecisionRegistry.AUTO, store.openrouterModels.mode());
        assertEquals("Microsoft-Decision-1.1", VoiceControlService.judgeName(store, VoiceControlService.judgeNow(store)));
        if (menu.isShowing()) menu.dismiss(); idle();
        // Gemini Decision 1 pinned by an older menu is not used through OpenRouter.
        store.openrouterModels.choose(DecisionRegistry.PINNED, "google/gemini-decision-1");
        assertTrue("a pinned twin: none", store.openrouterModels.pick().none());
        assertEquals(DecisionRegistry.DIRECT_ONLY, store.openrouterModels.pick().why());
    }
    @Test public void voiceControlPicksOpenRouterModelsOnAPhone() throws Exception { voiceControl(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void voiceControlPicksOpenRouterModelsOnAnUnfoldedFold() throws Exception { voiceControl("_fold"); }

    /** A failed read keeps the last good list (with why); the job comes every 6 hours with the key, goes with 끔 or without it. */
    @Test public void theListIsKeptAndSynced() throws Exception {
        AppStore store = store(); android.content.Context c = RuntimeEnvironment.getApplication();
        settled();
        keyed();
        boolean first = store.openrouterModels.syncNow("시험");
        assertTrue("a good sync · syncing " + store.openrouterModels.syncing() + " · " + store.openrouterModels.kept.error() + " · read " + read, first);
        long good = store.openrouterModels.kept.syncedAt();
        down = true;
        assertFalse("a failed read", store.openrouterModels.syncNow("시험"));
        assertEquals("the last good list kept", 7, store.openrouterModels.kept.models().size());
        assertEquals("its time kept", good, store.openrouterModels.kept.syncedAt());
        assertTrue("why kept · " + store.openrouterModels.kept.error(), store.openrouterModels.kept.error().contains("503"));
        assertTrue("said in the line", DecisionCenterUi.syncLine(store.openrouterModels).contains("지난 목록 그대로"));
        // Read back after the process: the same list.
        OpenRouterModels again = new OpenRouterModels(store, c.getFilesDir(), () -> {});
        java.lang.reflect.Method read = OpenRouterModels.class.getDeclaredMethod("read"); read.setAccessible(true); read.invoke(again);
        assertEquals(7, again.kept.models().size());
        // The job.
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        store.openrouterModels.schedule(c);
        JobInfo job = jobs.getPendingJob(OpenRouterModels.JOB);
        assertNotNull("set with the key", job);
        assertTrue(job.isPeriodic());
        assertEquals(6 * 3_600_000L, job.getIntervalMillis());
        store.openrouterModels.hours(c, 24);
        assertEquals(24 * 3_600_000L, jobs.getPendingJob(OpenRouterModels.JOB).getIntervalMillis());
        store.openrouterModels.hours(c, 0);
        assertNull("끔: no job", jobs.getPendingJob(OpenRouterModels.JOB));
        store.openrouterModels.hours(c, 6);
        assertNotNull(jobs.getPendingJob(OpenRouterModels.JOB));
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENROUTER).commit();
        store.openrouterModels.schedule(c);
        assertNull("no key: no job", jobs.getPendingJob(OpenRouterModels.JOB));
    }

    /** A decision to OpenRouter: the screen as an image_url part in state (never "images"), none to a model that reads no images; counted. */
    @Test public void aDecisionCarriesThePictureAndIsCounted() throws Exception {
        AppStore store = store();
        keyed();
        assertTrue(store.openrouterModels.syncNow("시험"));
        List<JSONObject> sent = new ArrayList<>();
        int[] status = {200};
        JSONObject tooLarge = new JSONObject().put("error", new JSONObject().put("message", "Image too large"));
        String answered = new JSONObject().put("model", "baseten/bison-1-20261120").put("answers", new JSONObject()
            .put("next", new JSONObject().put("type", "choice").put("choice", "done").put("confidence", 0.8))).put("usage", new JSONObject().put("input_tokens", 900).put("output_tokens", 0).put("cost", 0.00009)).toString();
        OpenRouterModels.poster = (key, request) -> {
            sent.add(request);
            if (status[0] != 200) { int st = status[0]; status[0] = 200; return new OpenRouterModels.Read(st, tooLarge); }
            try { return new OpenRouterModels.Read(200, new JSONObject(answered)); } catch (Exception e) { throw new IllegalStateException(e); }
        };
        JSONObject body = DecisionPicture.with(dev.jun.gyeot.core.DecisionPhone.request("설정 열기", "", List.of(), new JSONObject().put("ok", true).put("app", "설정").put("snapshot_id", "s").put("elements", new JSONArray()),
            java.util.Map.of("done", "Done")), "QUJDRA==");
        dev.jun.gyeot.core.DecisionPhone.Client client = DecisionLog.watched(store, DecisionStats.PHONE, DecisionChoice.OPENROUTER, "baseten/bison-1", store.openrouterModels.client("sk-or-v1-test", "baseten/bison-1"));
        JSONObject answer = client.decide(body);
        assertEquals("done", answer.getJSONObject("answers").getJSONObject("next").optString("choice"));
        JSONObject request = sent.get(0);
        assertEquals("baseten/bison-1", request.optString("model"));
        JSONArray state = request.getJSONArray("state");
        assertEquals("image_url", state.getJSONObject(1).optString("type"));
        assertTrue(state.getJSONObject(1).getJSONObject("image_url").optString("url").startsWith("data:image/jpeg;base64,"));
        assertFalse(request.has("images"));
        store.decisionLog.flush();
        DecisionStats.Call c = store.decisionLog.calls().get(store.decisionLog.calls().size() - 1);
        assertTrue(c.ok() && c.picture());
        assertEquals("baseten/bison-1-20261120", c.served());
        assertEquals(0.00009, c.cost(), 1e-12);
        // A 413 with the picture: asked again at once without it (that model only).
        status[0] = 413; sent.clear();
        client.decide(body);
        assertEquals("asked twice", 2, sent.size());
        assertTrue("first with the picture", sent.get(0).opt("state") instanceof JSONArray);
        assertTrue("then without", sent.get(1).opt("state") instanceof String);
        // A model that reads no images is sent none.
        OpenRouterCatalog.Model textOnly = OpenRouterCatalog.model(new JSONObject("{\"id\":\"inception/mercury-decide\",\"name\":\"Inception: Mercury Decide\",\"architecture\":{\"input_modalities\":[\"text\"],\"output_modalities\":[\"decisions\"]},\"pricing\":{\"prompt\":\"0.0000001\",\"completion\":\"0\"}}"));
        List<OpenRouterCatalog.Model> more = new ArrayList<>(store.openrouterModels.kept.models()); more.add(textOnly);
        store.openrouterModels.kept = OpenRouterCatalog.synced(store.openrouterModels.kept, more, System.currentTimeMillis());
        sent.clear();
        store.openrouterModels.client("sk-or-v1-test", "inception/mercury-decide").decide(body);
        assertTrue("text only: no image part", sent.get(0).opt("state") instanceof String);
    }
}
