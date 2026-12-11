package dev.jun.gyeot;

import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.GeminiProtocol;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 음성 대화 · 조작 as one (준, 2026-12-07: "음성대화에서 바로바로 설정가능한것 음성모델, 그 음성의 목소리, 디시전 모델 / 홈화면의
 * 대화 버블에서 이런게 설정 가능해야돼 / 내가 음성지시를 내려도 모댈 변경을 해줘야하고"): the small voice button's menu has
 * '모델 · 목소리 · 디시전', which opens one small card at the button (TalkQuickActivity): 음성 모델 ›, 생각 깊이 ›, 목소리 ›, 폰 조작
 * 디시전 ›, each its own small card; a live talk catches up once when the card closes (APPLY). Words said in the talk change the
 * same settings before the voice answers (AssistantService.talkChange). Pictures in build/ui-verification/talk_quick_*.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TalkVoiceTests {
    private final Application app = RuntimeEnvironment.getApplication();
    private final AppStore store = ((GyeotApp) app).store();
    private FloatingButton button;

    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    @After public void clean() {
        if (button != null) button.close();
        store.voiceActive = false;
        store.settings.edit().remove("voice").remove("liveModel").remove("liveThinkingLevel").remove(AppStore.ASSISTANT_ENGINE).remove(DecisionChoice.KEY).commit();
    }
    private static View clickable(View v) { while (v != null && !v.isClickable()) v = v.getParent() instanceof View p ? p : null; return v; }
    private static void tap(Dialog d, String words) {
        View t = PopupMenuTests.text(d.getWindow().getDecorView(), words);
        assertNotNull("‘" + words + "’ in the card", t);
        assertTrue(clickable(t).performClick()); idle();
    }
    private static View starting(Dialog d, String start) {
        return PopupMenuTests.find(d.getWindow().getDecorView(), v -> v instanceof TextView t && v.isShown() && t.getText().toString().startsWith(start));
    }

    @Config(qualifiers = PopupMenuTests.PHONE)
    @Test public void theBubblesMenuChangesTheTalkOnAPhone() throws Exception { menu(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theBubblesMenuChangesTheTalkOnAnUnfoldedFold() throws Exception { menu("_fold"); }

    private void menu(String suffix) throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        store.settings.edit().putString("voice", "Aoede").putString("liveModel", GeminiProtocol.LIVE_4).commit();
        // A talk on: the menu's changes reach it when the card closes.
        store.voiceActive = true; store.voiceMode = GeminiProtocol.ASSISTANT; store.appliedSettings = store.sessionSettings();
        button = new FloatingButton(app, store.settings, () -> {}, () -> {}, null, null);
        button.show(); idle();
        assertTrue(button.orb().performClick()); idle();
        LinearLayout pills = button.menu();
        View pill = PopupMenuTests.text(pills, "모델 · 목소리 · 디시전");
        assertNotNull("the bubble's menu has it", pill);
        assertNull("its old 목소리 설정 pill is this one now", PopupMenuTests.text(pills, "목소리 설정"));
        while (shadowOf(app).getNextStartedActivity() != null) {}
        assertTrue(pill.performClick()); idle();
        Intent started = shadowOf(app).getNextStartedActivity();
        assertNotNull("it opens the card", started);
        assertEquals(TalkQuickActivity.class.getName(), started.getComponent().getClassName());
        int[] at = started.getIntArrayExtra(TalkQuickActivity.AT);
        assertTrue("at the orb", at != null && at.length == 4 && at[2] > 0);
        button.close(); button = null;

        ActivityController<TalkQuickActivity> c = Robolectric.buildActivity(TalkQuickActivity.class, started).setup(); idle();
        Dialog card = ShadowDialog.getLatestDialog();
        assertTrue("a menu card", card instanceof Ui.Sheet && card.isShowing());
        for (String row : new String[]{"음성 모델", "생각 깊이", "목소리", "폰 조작 디시전", "설정 열기"}) assertNotNull(row, PopupMenuTests.text(card.getWindow().getDecorView(), row));
        float dp = app.getResources().getDisplayMetrics().density;
        View panel = ((Ui.Sheet) card).panel;
        assertTrue("a small card, not a sheet: " + panel.getWidth() / dp, panel.getWidth() <= 360 * dp);
        PopupMenuTests.shot(c.get(), card, "talk_quick" + suffix);

        // 목소리 › Kore.
        tap(card, "목소리");
        Dialog voices = ShadowDialog.getLatestDialog();
        assertNotSame("its own card", card, voices);
        PopupMenuTests.shot(c.get(), voices, "talk_quick_voices" + suffix);
        tap(voices, "Kore · 단단한 여성");
        assertEquals("Kore", store.voice());
        assertNotNull("the row shows it", PopupMenuTests.text(card.getWindow().getDecorView(), "Kore"));
        // 폰 조작 디시전 › 끔.
        tap(card, "폰 조작 디시전");
        Dialog decisions = ShadowDialog.getLatestDialog();
        View off = starting(decisions, "끔");
        assertNotNull("끔 offered", off);
        assertTrue(clickable(off).performClick()); idle();
        assertEquals(DecisionChoice.OFF, Decisions.chosen(store));
        // 생각 깊이 › 높음.
        tap(card, "생각 깊이");
        tap(ShadowDialog.getLatestDialog(), "높음");
        assertEquals("HIGH", store.liveThinkingLevel());
        assertFalse("nothing reconnected yet", shadowOf(app).getNextStartedService() != null && AssistantService.APPLY.equals(shadowOf(app).peekNextStartedService().getAction()));
        // Closed: the talk catches up once.
        while (shadowOf(app).getNextStartedService() != null) {}
        card.cancel(); idle();
        Intent apply = shadowOf(app).getNextStartedService();
        assertNotNull("the talk catches up", apply);
        assertEquals(AssistantService.APPLY, apply.getAction());
        assertTrue(c.get().isFinishing());
    }

    /** A model with no sign-in is not chosen (the talk is not cut for a voice that cannot open); it says why. */
    @Test public void aVoiceThatCannotOpenIsNotChosen() {
        store.settings.edit().putString("liveModel", GeminiProtocol.LIVE_4).commit();
        dev.jun.gyeot.core.SpokenModels.Offer grok = null;
        for (dev.jun.gyeot.core.SpokenModels.Offer o : TalkChoices.models(store)) if (TalkChoices.GROK_OFFER.equals(o.id())) grok = o;
        assertNotNull(grok);
        String why = TalkChoices.pickModel(store, grok, "");
        assertFalse("not chosen without a sign-in: " + why, why.isEmpty());
        assertNull("still Gemini Live", store.assistantRealtime());
    }

    /**
     * Said in the talk: 목소리·음성 모델·생각 깊이·폰 조작 디시전 change before the voice answers; words about something else do not.
     * The phone log says what changed.
     */
    @Test public void wordsSaidInTheTalkChangeIt() {
        AssistantService service = Robolectric.buildService(AssistantService.class).create().get();
        store.settings.edit().putString("voice", "Aoede").putString("liveModel", GeminiProtocol.LIVE_4).commit();
        java.util.function.Function<String, Boolean> say = words -> ReflectionHelpers.callInstanceMethod(service, "talkChange", ReflectionHelpers.ClassParameter.from(String.class, words));
        assertTrue(say.apply("목소리 Kore로 바꿔 줘"));
        assertEquals("Kore", store.voice());
        assertTrue(say.apply("남자 목소리로 바꿔 줘"));
        assertTrue("a man's voice: " + store.voice(), java.util.List.of("Puck", "Charon", "Fenrir", "Orus", "Enceladus", "Iapetus", "Umbriel", "Algieba", "Algenib", "Rasalgethi", "Alnilam", "Schedar", "Achird", "Zubenelgenubi", "Sadachbia", "Sadaltager").contains(store.voice()));
        assertTrue(say.apply("생각 깊이 낮게 해 줘"));
        assertEquals("LOW", store.liveThinkingLevel());
        assertTrue(say.apply("제미나이 3.8 라이브로 바꿔 줘"));
        assertEquals(GeminiProtocol.LIVE, store.liveModel());
        assertTrue(say.apply("디시전 꺼 줘"));
        assertEquals(DecisionChoice.OFF, Decisions.chosen(store));
        assertTrue(say.apply("GPT 디시전으로 바꿔 줘"));
        assertEquals(DecisionChoice.GPT, Decisions.chosen(store));
        // GPT 음성 with no sign-in: said, not changed.
        assertTrue(say.apply("GPT 음성으로 바꿔 줘"));
        assertNull("not changed without a sign-in", store.assistantRealtime());
        for (String other : new String[]{"유튜브 뮤직 켜 줘", "목소리 좋다", "디시전이 뭐야?", "다크 모드로 바꿔 줘"}) assertFalse(other, say.apply(other));
        String log = store.phoneLogText();
        assertTrue("the log says what changed: " + log, log.contains("말로 바꿈 · Kore 목소리로 바꿀게요") && log.contains("말로 바꿈 · 폰 조작 디시전을 껐어요") && log.contains("말로 바꾸기 못 함"));
        service.onDestroy();
    }
}
