package dev.jun.gyeot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import android.webkit.WebView;
import android.widget.PopupWindow;
import dev.jun.gyeot.core.WorkBook;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * 퍼레 두뇌 set where it is used (준: "두뇌를 설정가능하게 해줘", 2026-12-05): 퍼레와 대화's chip and 화면 꾸미기's row open the
 * app's one model menu (ModelPopover) at the chip, not a sheet: the AI's models, 생각 깊이, 다른 AI, then 퍼레's own 빠른 두뇌 and
 * 실패하면 (its backup: Grok 4.7 by default, none, or any connected AI, which is then what answers when 퍼레's AI cannot); never
 * Antigravity, as 퍼레's AI or its backup ("안티그래비티 없애고 내가 선택한 모델로 바로 적용", 2026-12-06).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BuddyBrainMenuTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); }
    private static View card(PopupWindow menu) { View card = menu.getContentView(); BrowserModelTests.lay(card, menu.getWidth()); return card; }
    static java.util.function.Consumer<String[]> gate(HomeActivity home) throws Exception {
        idle();
        WebView web = PopupMenuTests.find(home.getWindow().getDecorView(), v -> v instanceof WebView) instanceof WebView w ? w : null;
        assertNotNull("the home page", web);
        Object gate = shadowOf(web).getJavascriptInterface("Gyeot");
        Field secret = HomeActivity.class.getDeclaredField("secret"); secret.setAccessible(true);
        String token = (String) secret.get(home);
        Method call = gate.getClass().getDeclaredMethod("call", String.class, String.class, String.class); call.setAccessible(true);
        return a -> { try { call.invoke(gate, token, a[0], a[1]); idle(); } catch (Exception e) { throw new AssertionError(e); } };
    }

    @Test public void theBrainAndItsBackupAreChosenInTheModelMenu() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        // Antigravity connected too: never offered for 퍼레 (준, 2026-12-06: "안티그래비티 없애고 내가 선택한 모델로 바로 적용").
        AppStore store = BrowserModelTests.antigravity();
        BuddyEarTests.connectGpt(store);
        store.settings.edit().putString("openaiModels", new JSONArray().put(new JSONObject().put("id", "gpt-6.1-sol").put("name", "GPT-6.1-Sol"))
            .put(new JSONObject().put("id", "gpt-6.1-terra").put("name", "GPT-6.1-Terra")).toString()).commit();
        ScopedModels.main(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "low");
        ReflectionHelpers.setField(store.grok, "accountId", "acct");
        BrowserModelTests.groq(store);
        assertEquals(BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        String mainGroq = ScopedModels.main(store).model(WorkBook.GROQ);
        assertFalse("the main chat has a Groq model", mainGroq.isBlank());
        float dp = app.getResources().getDisplayMetrics().density;

        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        try {
            HomeActivity home = shown.get();
            java.util.function.Consumer<String[]> tap = gate(home);
            // 퍼레와 대화's chip at (200, 600) on the page, 140 × 28 CSS px: the one model menu at it.
            tap.accept(new String[]{"brain", "[200,600,140,28]"});
            idle();
            PopupWindow menu = BrowserModelTests.latest();
            assertNotNull("the model menu", menu); assertTrue(menu.isShowing());
            assertNotNull("its anchor", home.brainAnchor);
            int[] at = new int[2]; home.brainAnchor.getLocationInWindow(at);
            assertTrue("at the chip " + at[0] + "," + at[1], Math.abs(at[0] - Math.round(200 * dp)) <= 2 && Math.abs(home.brainAnchor.getWidth() - Math.round(140 * dp)) <= 1);
            assertTrue("a small card, not a sheet " + menu.getWidth() / dp, menu.getWidth() <= Math.round(265 * dp));
            View c = card(menu);
            for (String row : new String[]{"GPT-6.1-Sol", "다른 AI", "모델 설정", "빠른 두뇌", "실패하면"}) assertNotNull(row, BrowserModelTests.row(c, row));
            BrowserModelTests.shot(c, "buddy_brain_popover");
            // 다른 AI: every connected AI but Antigravity.
            assertTrue(BrowserModelTests.row(c, "다른 AI").performClick()); idle();
            View others = card(BrowserModelTests.latest());
            assertNotNull("Grok offered", BrowserModelTests.row(others, "Grok"));
            assertNull("no Antigravity", BrowserModelTests.row(others, "Antigravity"));

            // 실패하면: Grok 4.7 by default, then none, then each connected AI with the main chat's model.
            List<ScopedModels.Answer> ways = BuddyTalk.answerers(store);
            assertEquals(2, ways.size()); assertEquals(WorkBook.GROK, ways.get(1).engine());
            assertTrue(BrowserModelTests.row(c, "실패하면").performClick()); idle();
            PopupWindow side = BrowserModelTests.latest();
            assertTrue("a side card", side != menu && side.isShowing());
            View s = card(side);
            for (String row : new String[]{"Grok 4.7 (기본)", "넘기지 않음", "Groq"}) assertNotNull(row, BrowserModelTests.row(s, row));
            assertNull("no Antigravity as the backup", BrowserModelTests.row(s, "Antigravity"));
            BrowserModelTests.shot(s, "buddy_brain_backup");
            assertTrue(BrowserModelTests.row(s, "Groq").performClick()); idle();
            assertFalse("a pick closes it", menu.isShowing());
            assertNull("the anchor goes with the menu", home.brainAnchor.getParent());
            assertEquals(WorkBook.GROQ, BuddyTalk.backup(store));
            ways = BuddyTalk.answerers(store);
            assertEquals(2, ways.size());
            assertEquals("the backup chosen", WorkBook.GROQ, ways.get(1).engine()); assertEquals(mainGroq, ways.get(1).model());
            assertTrue(BuddyTalk.backupLabel(store), BuddyTalk.backupLabel(store).startsWith("Groq · "));
            assertTrue("in the brain's line: " + BrainPicker.label(home), BrainPicker.label(home).contains("안 되면 Groq GPT"));

            // 넘기지 않음: 퍼레's own AI alone.
            tap.accept(new String[]{"brain", "[200,600,140,28]"}); idle();
            menu = BrowserModelTests.latest();
            assertTrue(BrowserModelTests.row(card(menu), "실패하면").performClick()); idle();
            assertTrue(BrowserModelTests.row(card(BrowserModelTests.latest()), "넘기지 않음").performClick()); idle();
            assertEquals(1, BuddyTalk.answerers(store).size());

            // 빠른 두뇌: GPT OSS (Groq; 준: "Qwen말고 groq gpt oss모델쓰자"), then a model picked makes 퍼레 think with it again.
            tap.accept(new String[]{"brain", "[200,600,140,28]"}); idle();
            menu = BrowserModelTests.latest();
            assertTrue(BrowserModelTests.row(card(menu), "빠른 두뇌").performClick()); idle();
            assertTrue(BrowserModelTests.row(card(BrowserModelTests.latest()), "GPT OSS · Groq").performClick()); idle();
            assertEquals(BuddyTalk.QWEN, BuddyTalk.brain(app));
            tap.accept(new String[]{"brain", "[200,600,140,28]"}); idle();
            menu = BrowserModelTests.latest(); c = card(menu);
            assertNotNull("빠른 두뇌 says GPT OSS is in use", BrowserModelTests.row(c, "빠른 두뇌"));
            assertTrue(BrowserModelTests.row(c, "GPT-6.1-Terra").performClick()); idle();
            assertEquals("a model picked: 퍼레 thinks with it", BuddyTalk.CUSTOM, BuddyTalk.brain(app));
            assertTrue(store.settings.getBoolean(BuddyTalk.PICKED, false));
            assertEquals("gpt-6.1-terra", ScopedModels.buddy(store).model(WorkBook.CHATGPT));
            assertEquals("the main chat's choice untouched", "gpt-6.1-sol", ScopedModels.main(store).model(WorkBook.CHATGPT));

            // 받아쓰기 (준: "Gpt transcribe도 있고 일레븐도 있는데"): the ears of the voice talk in a side card; Whisper picked.
            tap.accept(new String[]{"brain", "[200,600,140,28]"}); idle();
            menu = BrowserModelTests.latest();
            assertTrue(BrowserModelTests.row(card(menu), "받아쓰기").performClick()); idle();
            View ears = card(BrowserModelTests.latest());
            for (String row : new String[]{"Gemini Transcribe Live 1", "Groq Whisper Large v3", "ElevenLabs Scribe v3", "GPT Transcribe", "휴대폰 인식기"}) assertNotNull(row, BrowserModelTests.row(ears, row));
            BrowserModelTests.shot(ears, "buddy_brain_ear");
            assertTrue(BrowserModelTests.row(ears, "Groq Whisper Large v3").performClick()); idle();
            assertFalse("a pick closes it", menu.isShowing());
            assertEquals(dev.jun.gyeot.core.VoiceControl.STT_WHISPER, BuddyTalk.ear(store));
            assertEquals("Groq Whisper Large v3", BuddyTalk.earLabel(app, store));
        } finally { shown.pause().stop().destroy(); BuddyTalk.backup(store, ""); BuddyTalk.ear(store, dev.jun.gyeot.core.VoiceControl.STT_GEMINI); }

        // 화면 꾸미기's 퍼레 두뇌 row: the same menu at the row.
        DecorActivity decor = Robolectric.buildActivity(DecorActivity.class).setup().get(); idle();
        View row = PopupMenuTests.find(decor.getWindow().getDecorView(), v -> v.isClickable() && v.getContentDescription() != null && v.getContentDescription().toString().startsWith("퍼레 두뇌"));
        assertNotNull("퍼레 두뇌 row", row);
        PopupWindow before = BrowserModelTests.latest();
        assertTrue(row.performClick()); idle();
        PopupWindow menu = BrowserModelTests.latest();
        assertTrue("the model menu, not a sheet", menu != before && menu.isShowing());
        assertNotNull(BrowserModelTests.row(card(menu), "실패하면"));
    }
}
