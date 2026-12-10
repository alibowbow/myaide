package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.PopupWindow;
import android.widget.TextView;
import dev.jun.gyeot.core.ApiMap;
import dev.jun.gyeot.core.OpenAiVoice;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.WorkBook;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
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
 * 설정 → AI 활용 → API 맵 (준, 2026-12-10: "현재 이 앱에서 api들이 다 어떻게 설정되고 쓰이고 있는지를 한 눈에 볼 수 있고 수정할 수
 * 있는 api맵"): on a phone and an unfolded Fold with Antigravity and Groq connected and 통역 set to GPT with no OpenAI API key.
 * By API: every connection with how it is connected and where it is used, 연결 필요 on OpenAI API (통역 waits on it); by use:
 * the same in the other direction; a tap changes the choice right there (판서 AI's model in the app's model menu, 음성조작
 * 받아쓰기 in a small menu) and the page shows the change; an API's menu opens its connection's page. No key is shown.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class ApiMapTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static void click(View v) { while (!v.isClickable() && v.getParent() instanceof View p) v = p; assertTrue(v.performClick()); idle(); }
    private static View laidOut(PopupWindow window) {
        View card = window.getContentView();
        card.measure(View.MeasureSpec.makeMeasureSpec(window.getWidth() > 0 ? window.getWidth() : 900, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        return card;
    }
    /** The small menu (Ui.Menu, a dialog) last shown, laid out at the screen's width. */
    private static View menu() {
        android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull("the menu", d); assertTrue(d.isShowing());
        View v = d.getWindow().getDecorView(); var m = v.getResources().getDisplayMetrics();
        v.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.AT_MOST));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight()); idle();
        return v;
    }
    private static void shot(View v, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); v.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private static void tall(Activity a, String name) throws Exception {
        android.widget.ScrollView scroll = ReflectionHelpers.getField(a, "scroll");
        shot(scroll.getChildAt(0), name);
    }
    /** Every shown text on a view, for the assertions' messages. */
    private static List<String> texts(View root) {
        List<String> out = new ArrayList<>();
        PopupMenuTests.find(root, v -> { if (v instanceof TextView t && v.isShown()) out.add(t.getText().toString()); return false; });
        return out;
    }
    private static TextView starting(View root, String start) {
        return (TextView) PopupMenuTests.find(root, v -> v instanceof TextView t && v.isShown() && t.getText().toString().startsWith(start));
    }
    /** The line under a row's title: the row's other texts, joined. */
    private static String rowLine(View root, String title) {
        View t = PopupMenuTests.text(root, title);
        assertNotNull(title + " in " + texts(root), t);
        View row = t; while (!row.isClickable() && row.getParent() instanceof View p) row = p;
        StringBuilder out = new StringBuilder();
        for (String s : texts(row)) if (!s.equals(title)) out.append(s).append(" | ");
        return out.toString();
    }
    private static MainActivity page() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2).putExtra(MainActivity.SETTINGS_PAGE, ApiMapUi.PAGE)).setup().get();
        settle(a); return a;
    }

    private void map(String suffix) throws Exception {
        ReflectionHelpers.setStaticField(ApiMapUi.class, "view", 0);
        ReflectionHelpers.setStaticField(ApiMapUi.class, "offOpen", false);
        AppStore store = BrowserModelTests.antigravity();
        BrowserModelTests.groq(store);
        store.settings.edit().putString(AppStore.INTERPRETER_ENGINE, OpenAiVoice.ENGINE_GPT).remove(VoiceControlService.STT).remove(VoiceControlService.STT_FIRST).remove("boardModels").commit();
        // A Gemini key (its being there is all the page reads): 음성조작 hears with Gemini, the rest its backups.
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.GEMINI_WORK, "iv:sealed").commit();
        ScopedModels.main(store).chooseEngine(WorkBook.ANTIGRAVITY);
        MainActivity a = page();
        View root = a.getWindow().getDecorView();
        assertEquals("API 맵", ReflectionHelpers.callStaticMethod(MainActivity.class, "pageTitle", ReflectionHelpers.ClassParameter.from(String.class, ApiMapUi.PAGE)));
        // The counts with their dots, with the switcher at the line's end.
        TextView summary = starting(root, "● 연결 ");
        assertNotNull("the summary in " + texts(root), summary);
        assertTrue(summary.getText().toString(), summary.getText().toString().contains("● 연결 필요 "));
        assertNotNull(PopupMenuTests.text(root, "API별")); assertNotNull(PopupMenuTests.text(root, "기능별"));
        // By API, by where each stands (준: "APi맵이 가독성이 많이 떨어져"): used, waited on, unused, the rest folded, public data.
        for (ApiMap.State st : new ApiMap.State[]{ApiMap.State.USED, ApiMap.State.WAITING, ApiMap.State.OFF, ApiMap.State.OPEN}) assertNotNull(st.title + " in " + texts(root), starting(root, st.title + " · "));
        String agy = rowLine(root, "Antigravity (Gemini)");
        assertTrue(agy, agy.contains("구독 로그인"));
        String groq = rowLine(root, "Groq");
        assertTrue(groq, groq.contains("잡일"));
        String openai = rowLine(root, "OpenAI API");
        assertTrue("통역 waits on OpenAI API: " + openai, openai.contains("연결 필요") && openai.contains("통역 모델"));
        // What nothing uses and is not connected is one row until opened.
        assertNull("folded", PopupMenuTests.text(root, "ChatGPT"));
        TextView folded = starting(root, "연결 안 된 API ");
        assertNotNull(texts(root).toString(), folded);
        String off = rowLine(root, folded.getText().toString());
        assertTrue(off, off.contains("ChatGPT") && off.contains("Claude"));
        // Rows are short: no line under a name runs past two lines on the phone or the fold.
        PopupMenuTests.find(root, v -> { if (v instanceof TextView t && v.isShown() && t.getLayout() != null && t.getText().toString().contains(" · ") && !t.getText().toString().startsWith("●")) assertTrue("short: " + t.getText(), t.getLineCount() <= 2); return false; });
        // No key on the page (the fixture's Groq secret is "iv:sealed").
        for (String s : texts(root)) assertFalse(s, s.contains("iv:sealed") || s.contains("sealed"));
        tall(a, "api_map_api" + suffix);
        click(folded); settle(a); root = a.getWindow().getDecorView();
        String chatgpt = rowLine(root, "ChatGPT");
        assertFalse("ChatGPT is not waited on: " + chatgpt, chatgpt.contains("연결 필요"));
        tall(a, "api_map_api_open" + suffix);

        // An API's small menu: its places, then its connection's page.
        click(PopupMenuTests.text(root, "Groq"));
        View card = menu();
        assertNotNull("쓰는 곳 in " + texts(card), PopupMenuTests.text(card, "쓰는 곳"));
        assertNotNull(texts(card).toString(), starting(card, "잡일"));
        shot(card, "api_map_api_menu" + suffix);
        click(PopupMenuTests.text(card, "연결 설정 열기"));
        settle(a);
        assertEquals("the Groq page", "groq", ReflectionHelpers.getField(a, "settingsPage"));
        a.finish();

        // By use.
        a = page(); root = a.getWindow().getDecorView();
        click(PopupMenuTests.text(root, "기능별")); settle(a); root = a.getWindow().getDecorView();
        for (String area : new String[]{ApiMap.TALK, ApiMap.SPEECH, ApiMap.EARS, ApiMap.DECIDE, ApiMap.BACKGROUND}) assertNotNull(area + " in " + texts(root), PopupMenuTests.text(root, area));
        String interp = rowLine(root, "통역 모델");
        assertTrue(interp, interp.contains("GPT Realtime Translate") && interp.contains("연결 필요"));
        String ears = rowLine(root, "음성조작 받아쓰기");
        // Gemini is the one, the rest its backups (준: "기본을 제미나이로 하고 나머지는 백업요원으로 하자").
        assertTrue(ears, ears.contains("Gemini Transcribe Live 1") && ears.contains("백업 Scribe → GPT → Whisper → 휴대폰"));
        String board = rowLine(root, "판서 AI");
        assertTrue("판서 AI not chosen yet answers with the main chat's AI: " + board, board.contains("메인 대화 따라감") && board.startsWith("● "));
        assertNull("the page made no choice by reading", store.settings.getString("boardModels", null));
        tall(a, "api_map_use" + suffix);

        // The backups in a small menu: Gemini checked as 기본, each backup said as it hears; one tapped goes first.
        click(PopupMenuTests.text(root, "음성조작 받아쓰기"));
        card = menu();
        assertNotNull(texts(card).toString(), starting(card, "Gemini Transcribe Live 1 · 기본"));
        assertNotNull("the backups under their name", PopupMenuTests.text(card, "백업 · 안 되면 위에서부터"));
        TextView whisper = starting(card, "3 · Groq Whisper Large v3 · 말 끝나고");
        assertNotNull(texts(card).toString(), whisper);
        assertTrue(whisper.getText().toString(), whisper.getText().toString().contains("말 끝나고") && whisper.getText().toString().contains("무료"));
        // Each by its realtime model's exact name (준: "각각의 정확한 모델명을 입력해야지 제미니처럼").
        assertNotNull(texts(card).toString(), starting(card, "1 · ElevenLabs Scribe v3 Live · "));
        assertNotNull(texts(card).toString(), starting(card, "2 · GPT Live Transcribe · "));
        shot(card, "api_map_ears_menu" + suffix);
        click(whisper);
        assertEquals(VoiceControl.STT_WHISPER, store.settings.getString(VoiceControlService.STT_FIRST, ""));
        assertNull("Gemini stays the one", store.settings.getString(VoiceControlService.STT, null));
        settle(a); root = a.getWindow().getDecorView();
        ears = rowLine(root, "음성조작 받아쓰기");
        assertTrue("the page shows the change: " + ears, ears.contains("백업 Whisper → Scribe → GPT → 휴대폰"));
        assertTrue("the view stays 기능별", PopupMenuTests.text(root, "판서 AI") != null);

        // 판서 AI's model in the app's one model menu.
        click(PopupMenuTests.text(root, "판서 AI"));
        PopupWindow menu = BrowserModelTests.latest();
        assertTrue(menu.isShowing());
        card = laidOut(menu);
        String opus = new TeamRoster(store, ScopedModels.board(store)).label(WorkBook.ANTIGRAVITY, "claude-opus-5-5");
        View pick = PopupMenuTests.text(card, opus);
        assertNotNull(opus + " in " + texts(card), pick);
        shot(card, "api_map_model_menu" + suffix);
        click(pick);
        ScopedModels chosen = ScopedModels.peek(store, "boardModels");
        assertEquals(WorkBook.ANTIGRAVITY, chosen.engine());
        assertEquals("claude-opus-5-5", chosen.model(WorkBook.ANTIGRAVITY));
        if (menu.isShowing()) menu.dismiss();
        settle(a); root = a.getWindow().getDecorView();
        board = rowLine(root, "판서 AI");
        assertTrue("the page shows 판서 AI's model: " + board, board.contains(opus) && !board.contains("메인 대화 따라감"));
        a.finish();
    }
    @Test public void theMapOnAPhone() throws Exception { map(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theMapOnAnUnfoldedFold() throws Exception { map("_fold"); }

    /** The settings home reaches it under AI 활용; the search finds it by its other names. */
    @Test public void theHomeAndTheSearchReachIt() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainNavigation.TARGET, "settings").putExtra("tab", 2).putExtra(MainActivity.SETTINGS_PAGE, "")).setup().get();
        settle(a);
        View row = PopupMenuTests.text(a.getWindow().getDecorView(), "API 맵");
        assertNotNull(texts(a.getWindow().getDecorView()).toString(), row);
        click(row); settle(a);
        assertEquals(ApiMapUi.PAGE, ReflectionHelpers.getField(a, "settingsPage"));
        boolean found = false;
        for (dev.jun.gyeot.core.SettingsIndex.Result r : dev.jun.gyeot.core.SettingsIndex.find("api 지도")) if (ApiMapUi.PAGE.equals(r.entry().page())) found = true;
        assertTrue("설정 검색 'api 지도'", found);
    }
}
