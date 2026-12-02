package dev.jun.gyeot;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import dev.jun.gyeot.core.WorkBook;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * The AI 브라우저 chooses its model as every chat does (준: "Ai브라우저에 안티그래비티 모델 선택이 안돼 그리고 모델 선택 ui가 너무
 * 불편해 다른 대화창이랑 똑같이 수정"): the model line under its composer (ModelLine), and on a tap the one model menu
 * (ModelPopover) with every connection's models, Antigravity's among them, a pick kept in the browser's own choice
 * (ScopedModels.browser) and used by the browser agent. Before, the line opened a sheet of the browser's own (BrowserModelUi)
 * whose AIs were Live, GPT, Claude, Gemini, Grok and NIM, and BrowserModels.save refused any other ("브라우저 모델을 선택해 주세요").
 * Pictures: browser_composer_*.png, browser_model_menu_*.png, browser_model_settings_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BrowserModelTests {
    static final String FOLD = PopupMenuTests.FOLD, PHONE = PopupMenuTests.PHONE;

    static View find(View v, java.util.function.Predicate<View> p) { return PopupMenuTests.find(v, p); }
    /** A clickable row whose spoken name starts with words. */
    static View row(View root, String words) {
        return find(root, v -> v.isClickable() && v.getContentDescription() != null && v.getContentDescription().toString().startsWith(words));
    }
    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    static void lay(View card, int width) {
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
    }
    static PopupWindow latest() { return shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow(); }

    /** Antigravity installed and signed in, with agy's list (Gemini 4 Neon at two levels, Claude, GPT). */
    static AppStore antigravity() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication(); AppStore store = app.store();
        File rootfs = new File(app.getFilesDir(), "linux/rootfs"); new File(rootfs, "root/antigravity/.local/bin").mkdirs();
        new File(rootfs, ".gyeot-ready").createNewFile(); new File(rootfs, "root/antigravity/.local/bin/agy").createNewFile();
        JSONArray agy = new JSONArray();
        for (String[] m : new String[][]{{"gemini-4-neon-high", "Gemini 4 Neon (High)"}, {"gemini-4-neon-low", "Gemini 4 Neon (Low)"},
                {"claude-opus-5-5", "Claude Opus 5.5"}, {"gpt-oss-120b", "GPT-OSS 120B"}})
            agy.put(new JSONObject().put("id", m[0]).put("name", m[1]));
        store.settings.edit().putBoolean("agySignedIn", true).putString("agyModels", agy.toString()).putLong("agyModelsAt", System.currentTimeMillis()).commit();
        assertTrue("agy connected in the fixture", store.antigravity.connected());
        return store;
    }
    /** Groq with a key (its secret's presence is what connects it) and its listed models. */
    static void groq(AppStore store) {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.GROQ, "iv:sealed").commit();
        store.settings.edit().putString("groqModels", new JSONArray().put("openai/gpt-oss-120b").put("llama-3.3-70b-versatile").toString()).commit();
        assertTrue(store.ready(WorkBook.GROQ));
    }

    /**
     * The browser's AI pane as BrowserActivity lays it (BrowserComposer): on a phone across the bottom, on a Fold a 340dp
     * column at the right; the model line right under the field, at its end, 36dp, the model bold and its level quiet.
     */
    private BrowserComposer pane(Activity a, Ui ui, AppStore store, boolean wide, LinearLayout[] holder) {
        BrowserComposer composer = new BrowserComposer(a, ui, store, wide, 8000, () -> {}, () -> {}, () -> {});
        LinearLayout root = wide ? ui.row() : ui.column(); root.setBackground(ui.canvas());
        View page = new View(a); page.setBackgroundColor(0xffe9e4dc);
        LinearLayout pane = ui.column(); pane.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(8));
        android.graphics.drawable.GradientDrawable surface = ui.shape(Ui.CARD, wide ? 0 : 20); surface.setStroke(ui.dp(1), Ui.FILL); pane.setBackground(surface);
        TextView said = ui.text("주문 내역 페이지에서 지난달 결제 합계를 찾아 줘", 15, 450, Ui.TEXT); said.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12));
        pane.addView(said); pane.addView(new View(a), new LinearLayout.LayoutParams(-1, 0, 1));
        composer.addTo(pane);
        if (wide) { root.addView(page, new LinearLayout.LayoutParams(0, -1, 1)); root.addView(pane, new LinearLayout.LayoutParams(ui.dp(340), -1)); }
        else { root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1)); root.addView(pane, new LinearLayout.LayoutParams(-1, ui.dp(260))); }
        a.setContentView(root); idle();
        holder[0] = pane;
        return composer;
    }
    private void composerAndMenu(String size, boolean wide) throws Exception {
        AppStore store = antigravity();
        new BrowserModels(store).scope().chooseEngine(WorkBook.ANTIGRAVITY);
        Activity a = Robolectric.buildActivity(Activity.class).setup().get(); Ui ui = new Ui(a); float dp = a.getResources().getDisplayMetrics().density;
        LinearLayout[] pane = {null};
        BrowserComposer composer = pane(a, ui, store, wide, pane);
        View decor = a.getWindow().getDecorView(); idle();
        // The line right under the field, the one ModelLine, at the row's end: the model bold, its level quiet, ⌄.
        int at = pane[0].indexOfChild(composer.box);
        assertSame("right under the field", composer.modelRow, pane[0].getChildAt(at + 1));
        assertEquals(ModelLine.TAG, composer.modelLine.getTag());
        assertEquals("Gemini 4 Neon  높음", composer.modelLine.getText().toString());
        assertTrue("its model bold", ((android.text.Spanned) composer.modelLine.getText()).getSpans(0, 3, android.text.style.StyleSpan.class).length > 0);
        assertTrue("36dp, not a bar " + composer.modelLine.getHeight() / dp, composer.modelLine.getHeight() <= Math.round(37 * dp));
        int end = composer.modelRow.getWidth() - composer.modelRow.getPaddingRight();
        assertTrue("at the row's end", Math.abs(composer.modelLine.getRight() - end) <= Math.round(2 * dp));
        assertTrue("not across the row", composer.modelLine.getWidth() < composer.modelRow.getWidth() * 0.8);
        shot(decor, "browser_composer_" + size);

        // A tap: the one model menu (ModelPopover), Antigravity's models all there, what the browser cannot do with it said.
        String mainChat = ScopedModels.main(store).engine();
        assertTrue(composer.modelLine.performClick()); idle();
        PopupWindow menu = latest(); assertNotNull("the model menu", menu); assertTrue(menu.isShowing());
        View card = menu.getContentView(); lay(card, menu.getWidth());
        for (String model : new String[]{"Gemini 4 Neon", "Claude Opus 5.5", "GPT-OSS 120B"}) assertNotNull("Antigravity's " + model, row(card, model));
        assertNotNull("says it works from the page's words", PopupMenuTests.text(card, BrowserModels.WORDS_ONLY));
        assertNotNull("생각 깊이", row(card, "생각 깊이"));
        assertNotNull("다른 AI", row(card, "다른 AI"));
        assertNotNull("모델 설정", row(card, "모델 설정"));
        assertTrue("a small card, not a sheet " + menu.getWidth() / dp, menu.getWidth() <= Math.round(265 * dp));
        shot(card, "browser_model_menu_" + size);

        // One tap chooses: kept in the browser's own choice, read by the browser (BrowserEngine.brain), shown on the line.
        assertTrue(row(card, "Claude Opus 5.5").performClick()); idle();
        assertFalse("a pick closes it", menu.isShowing());
        assertEquals("antigravity", BrowserModels.brain(store));
        assertEquals("claude-opus-5-5", new BrowserModels(store).model("antigravity"));
        assertTrue(composer.modelLine.getText().toString(), composer.modelLine.getText().toString().startsWith("Claude Opus 5.5"));
        assertEquals("the main chat's choice untouched", mainChat, ScopedModels.main(store).engine());

        // 모델 설정 drops from the line as the browser's small cards do: every model of the AI, the two Gemini switches, the connections.
        assertTrue(composer.modelLine.performClick()); idle();
        assertTrue(row(latest().getContentView(), "모델 설정").performClick()); idle();
        android.app.Dialog settings = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue("모델 설정 is the app's small card (Ui.Menu)", settings instanceof Ui.Sheet); assertTrue(settings.isShowing());
        View body = settings.getWindow().getDecorView();
        assertNotNull(PopupMenuTests.text(body, "Claude Opus 5.5"));
        for (String title : new String[]{"Gemini 디시전 (실험)", "유튜브 대본은 Gemini에서"}) assertNotNull(title, PopupMenuTests.text(body, title));
        oneLineRows(body, WorkBook.author(WorkBook.ANTIGRAVITY));
        assertNotNull(PopupMenuTests.text(body, "AI 연결 설정"));
        assertNull("no apply button: a pick is kept", PopupMenuTests.text(body, "브라우저에 적용"));
        PopupMenuTests.shot(a, settings, "browser_model_settings_" + size);
        PopupMenuTests.compactAt(a, settings, composer.modelLine, "Gemini 4 Neon", "Claude Opus 5.5", "AI 연결 설정");
    }
    /**
     * Every line of 모델 설정 is one line, as a menu's rows are (cut with … when long), its title and the words under each
     * switch alike: on the 411dp phone "자막을 못 읽은 영상만 gemini.google.com에" left "에" alone on a third line. The note
     * on what the browser cannot do with the AI (its first line, the AI's name first) may take two.
     */
    static void oneLineRows(View body, String noteStarts) {
        for (TextView t : PopupMenuTests.texts(body)) {
            String words = t.getText().toString();
            if (words.startsWith(noteStarts)) { assertTrue("the note in two lines at most: " + words, t.getLineCount() <= 2); continue; }
            assertEquals("one line: " + words, 1, t.getLineCount());
        }
    }
    @Test @Config(qualifiers = PHONE) public void onAPhoneTheModelIsChosenAsInEveryChat() throws Exception { composerAndMenu("phone", false); }
    @Test @Config(qualifiers = FOLD) public void onAFoldTheModelIsChosenAsInEveryChat() throws Exception { composerAndMenu("fold", true); }

    /**
     * From another AI (Groq, which reads words only too): 다른 AI lists Antigravity as connected, a tap goes on to its models in the
     * same menu, and a model and level chosen there are what the browser agent asks agy for (its variant's slug).
     */
    @Test @Config(qualifiers = PHONE) public void antigravityIsChosenFromAnotherAIAndUsed() throws Exception {
        AppStore store = antigravity(); groq(store);
        new BrowserModels(store).scope().chooseEngine(WorkBook.GROQ);
        Activity a = Robolectric.buildActivity(Activity.class).setup().get(); Ui ui = new Ui(a);
        LinearLayout[] pane = {null};
        BrowserComposer composer = pane(a, ui, store, false, pane);
        assertEquals("groq", BrowserModels.brain(store));
        assertTrue(composer.modelLine.performClick()); idle();
        PopupWindow menu = latest(); View card = menu.getContentView(); lay(card, menu.getWidth());
        assertTrue("Groq's own limit said", PopupMenuTests.find(card, v -> v instanceof TextView t && t.getText().toString().startsWith(BrowserModels.WORDS_ONLY)) != null);
        assertTrue(row(card, "다른 AI").performClick()); idle();
        PopupWindow side = latest(); assertNotSame(menu, side);
        View others = side.getContentView(); lay(others, side.getWidth());
        View agy = row(others, "Antigravity");
        assertNotNull("Antigravity among the AIs", agy);
        assertFalse("connected, not 연결 필요: " + agy.getContentDescription(), agy.getContentDescription().toString().contains("연결 필요"));
        shot(others, "browser_model_menu_other_ai");
        assertTrue(agy.performClick()); idle();
        assertEquals("antigravity", BrowserModels.brain(store));
        assertTrue("the menu goes on to its models", menu.isShowing());
        lay(card, menu.getWidth());
        assertTrue(row(card, "Gemini 4 Neon").performClick()); idle();
        // Its levels (agy's variants) beside it: 낮음.
        assertTrue(composer.modelLine.performClick()); idle();
        PopupWindow again = latest(); View second = again.getContentView(); lay(second, again.getWidth());
        assertTrue(row(second, "생각 깊이").performClick()); idle();
        View levels = latest().getContentView(); lay(levels, again.getWidth());
        View low = row(levels, "생각 깊이 낮음"); assertNotNull("agy's Low", low);
        assertTrue(low.performClick()); idle();
        BrowserModels models = new BrowserModels(store);
        String model = models.model("antigravity"), effort = models.effort("antigravity", model);
        assertEquals("gemini-4-neon-high", model); assertEquals("low", effort);
        assertArrayEquals("agy is asked for the Low variant", new String[]{"gemini-4-neon-low", ""}, BrowserAgent.antigravity(store, model, effort));
        assertEquals("Gemini 4 Neon  낮음", composer.modelLine.getText().toString());
    }

    /**
     * Groq decides a step on a long page: its free minute (8,000 tokens on GPT OSS, the planner's instructions about 3,600) is
     * smaller than a step with the last three pages, and the step was refused unsent ("이 페이지와 작업 기록 … Groq 무료 한도 …보다
     * 커요"), so Groq alone ended every task at step 1. Now the step is made to fit (core/BrowserFit) and goes on to be sent (here
     * it stops at the fixture's sealed key, before any network); a minute already spent is waited out when no other AI may take
     * the step, and 모델 설정 says what Groq does here.
     */
    @Test @Config(qualifiers = PHONE) public void groqDecidesAStepOnALongPage() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store(); groq(store);
        String model = "openai/gpt-oss-120b";
        StringBuilder words = new StringBuilder(); while (words.length() < 12000) words.append("오늘의 주요 뉴스 제목과 요약이 이어지는 문단입니다. ");
        JSONArray history = new JSONArray();
        for (int page = 0; page < 3; page++) {
            JSONArray elements = new JSONArray();
            for (int i = 0; i < 150; i++) elements.put(new JSONObject().put("ref", page + ":" + i).put("tag", "a").put("label", "기사 " + i).put("disabled", false).put("href", "https://news.naver.com/article/" + i));
            history.put(new JSONObject().put("action", new JSONObject().put("action", "read")).put("observation", new JSONObject().put("ok", true).put("text", words.substring(0, 12000)).put("elements", elements)));
        }
        String step = new JSONObject().put("user_request", "오늘 경제 뉴스 세 개 요약해 줘").put("browser_history", history).toString();
        Exception thrown = null;
        try { store.groqModels.askStep(model, "low", dev.jun.gyeot.core.BrowserTools.plannerInstructions(), step, null); }
        catch (Exception e) { thrown = e; }
        assertNotNull("the fixture's key is sealed: it stops before the network", thrown);
        assertFalse("not refused unsent as too big for the minute: " + thrown, thrown instanceof dev.jun.gyeot.core.ModelLimit);
        boolean sending = false;
        for (Throwable t = thrown; t != null && !sending; t = t.getCause())
            for (StackTraceElement at : t.getStackTrace()) if (at.getClassName().endsWith(".GroqWork") && at.getMethodName().equals("key")) { sending = true; break; }
        assertTrue("it went on to be sent (Groq's key read for the request): " + thrown, sending);
        // The minute spent by that step: with no other AI, the next step waits for it (a minute at most), said on the status line.
        GeminiQuotas.used(model, 7000);
        long wait = BrowserAgent.minuteWait("groq", model, new dev.jun.gyeot.core.ModelLimit(429, "Groq 사용 한도(분당 토큰)에 걸렸어요.", dev.jun.gyeot.core.Limits.NONE));
        assertTrue("waits for Groq's minute: " + wait, wait > 0 && wait <= 60_000);
        assertEquals("a step too big for any minute is not waited for", -1, BrowserAgent.minuteWait("groq", model, new dev.jun.gyeot.core.ModelLimit(429, GroqModels.TOO_BIG + ": …", dev.jun.gyeot.core.Limits.NONE)));
        assertEquals("other AIs' limits are handed on as before", -1, BrowserAgent.minuteWait("gpt", "gpt-5.5", new dev.jun.gyeot.core.ModelLimit(429)));

        // 모델 설정 on Groq: its models, what it does here in at most two lines, every row one line.
        new BrowserModels(store).scope().chooseEngine(WorkBook.GROQ);
        Activity a = Robolectric.buildActivity(Activity.class).setup().get(); Ui ui = new Ui(a);
        LinearLayout[] pane = {null};
        BrowserComposer composer = pane(a, ui, store, false, pane);
        android.app.Dialog settings = composer.settings(); idle();
        View body = settings.getWindow().getDecorView();
        assertNotNull("says Groq takes about a step a minute", PopupMenuTests.find(body, v -> v instanceof TextView t && t.getText().toString().contains(BrowserModels.MINUTE)));
        oneLineRows(body, WorkBook.author(WorkBook.GROQ));
        PopupMenuTests.shot(a, settings, "browser_model_settings_groq");
    }

    /**
     * Antigravity gets a browser step on its input, never on its command line: the step went to agy as -p "$(cat file)", one
     * argument, and Linux refuses one over 128 KiB ("Argument list too long"), which a long page with the last pages passed
     * from the second step on. tools/build.py (command_violations) finds any such command line.
     */
    @Test public void aBrowserStepGoesToAgyOnItsInput() throws Exception {
        StringBuilder page = new StringBuilder(); while (page.length() < 300_000) page.append("오늘의 주요 뉴스 \"제목\"\n");
        String command = AgyRunner.command("gemini-4-neon-low", "", "");
        assertFalse(command, command.contains("오늘의") || command.contains("$(cat") || command.contains(" -p "));
        assertTrue("well under one argument's 128 KiB: " + command.length(), command.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 1024);
        assertTrue(command.contains("--model gemini-4-neon-low") && command.contains("--input-format stream-json"));
        String line = AgyRunner.message(page.toString());
        assertTrue("one line on agy's input", line.endsWith("\n") && line.indexOf('\n') == line.length() - 1);
        assertEquals("the step whole", page.toString(), new JSONObject(line).getJSONObject("message").getString("content"));
    }

    /** Every connection the app has is an AI of the browser, in its menu, in 퍼레대화's browser_ai and in the agent's brains. */
    @Test public void everyConnectionIsABrowserAI() throws Exception {
        AppStore store = antigravity(); groq(store);
        for (String engine : dev.jun.gyeot.core.TeamPlan.ENGINES) {
            String brain = BrowserModels.brainOf(engine);
            assertTrue(engine, BrowserModels.BRAINS.contains(brain));
            assertTrue(engine + " in browser_ai", java.util.Arrays.asList(MainBrowsing.AIS).contains(brain));
            assertEquals(engine, BrowserModels.engine(brain));
        }
        BrowserModels models = new BrowserModels(store);
        models.choose("antigravity", "claude-opus-5-5", "");
        assertEquals("antigravity", BrowserModels.brain(store)); assertEquals("claude-opus-5-5", models.model("antigravity"));
        models.choose("groq", "llama-3.3-70b-versatile", "");
        assertEquals("groq", BrowserModels.brain(store)); assertEquals("llama-3.3-70b-versatile", models.model("groq"));
        assertEquals("the agent's model kept per AI", "claude-opus-5-5", models.model("antigravity"));
        // What it cannot do here is said: Antigravity and Groq take no picture; the others say nothing.
        assertEquals(BrowserModels.WORDS_ONLY, BrowserModels.note(WorkBook.ANTIGRAVITY));
        assertTrue(BrowserModels.note(WorkBook.GROQ).startsWith(BrowserModels.WORDS_ONLY));
        for (String sees : new String[]{WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.GROK, WorkBook.NIM}) assertEquals(sees, "", BrowserModels.note(sees));
    }

    /** The browser's choice from before carries over once: its AI, models and levels, and Live as one of Gemini's models. */
    @Test public void theEarlierChoiceIsKept() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        store.settings.edit().putString("browserBrain", "claude").putString("browserModel.claude", "claude-opus-5-5")
            .putString("browserReasoning", "{\"claude:claude-opus-5-5\":\"low\"}").commit();
        BrowserModels models = new BrowserModels(store);
        assertEquals("claude", BrowserModels.brain(store));
        assertEquals("claude-opus-5-5", models.model("claude"));
        assertEquals("low", models.scope().snapshot().optJSONObject("efforts").optString("claude:claude-opus-5-5"));
    }
    @Test public void liveIsOneOfGeminisModels() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        store.settings.edit().putString("browserBrain", "none").commit();
        assertEquals("Live, as before", BrowserModels.LIVE, BrowserModels.brain(store));
        BrowserModels models = new BrowserModels(store);
        String live = models.model(BrowserModels.LIVE);
        assertTrue(live, BrowserModels.live(live));
        assertTrue("among Gemini's models in the menu", models.models(WorkBook.GEMINI).toString().contains(live));
        models.scope().model(WorkBook.GEMINI, "gemini-3.8-flash");
        assertEquals("a Gemini model that is not Live: Gemini decides", "gemini", BrowserModels.brain(store));
    }

    /** A task whose AI could not take its look's picture says so once in its answer (the planner may leave it out). */
    @Test public void aWordsOnlyAnswerSaysSoOnce() {
        String said = dev.jun.gyeot.core.BrowserLook.wordsOnly("RSI는 55예요.", "Antigravity");
        assertTrue(said, said.startsWith("RSI는 55예요.") && said.contains("Antigravity" + dev.jun.gyeot.core.BrowserLook.WORDS_ONLY_SAID));
        assertEquals("once", said, dev.jun.gyeot.core.BrowserLook.wordsOnly(said, "Antigravity"));
        String honest = "차트의 캔들 모양은 보지 못했어요. 수치만 읽었어요.";
        assertEquals("already said", honest, dev.jun.gyeot.core.BrowserLook.wordsOnly(honest, "Antigravity"));
    }
}
