package dev.jun.gyeot;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.PopupWindow;
import android.widget.TextView;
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
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 음성조작 모드 (준: "우측바로 실행", "기본을 음성조작 모드로 하고", "답은 간결하게 말풍선만으로만", "음성조작 모드 모델 설정 가능하게"):
 * the edge handle's pull starts 음성조작 모드 (VoiceControlService), not the voice AI, and a pull while it runs ends it; its bubble
 * is one compact line beside the handle on a phone and an unfolded Fold, keeping the edge handle and the rest of the screen free; its
 * settings page has the model line every chat has (ModelLine, opening ModelPopover on its own choice) and the speech-to-text as
 * one choice row. Screenshots in build/ui-verification. The drive of 2026-12-02 (준: "폰유즈가 쓰레기 같아. 제대로 되는게 없어"): the
 * phone log's own lines with fake microphones, a fake Decisions client and a fake AI (never Gemini), and the model button of its
 * own (pictures in build/vc-phone).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VoiceControlTests {
    /**
     * The tests below hear what the mode says as on a drive (VoiceControlService.mustHear): off a drive a failure and a question
     * stay in the bubble, silent (준: "음성조작 모드에서 음성으로 답하는게 너무 잦아"), as aLineIsSaidAloudOnlyOnADrive checks.
     */
    @org.junit.Before public void heardAsOnADrive() { VoiceControlService.mustHear = s -> true; }
    @org.junit.After public void heardAsItIs() { VoiceControlService.mustHear = VoiceControlService.MUST_HEAR; }

    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static void send(View v, int action, float x, float y, long at) {
        MotionEvent e = MotionEvent.obtain(0, at, action, x, y, 0); v.dispatchTouchEvent(e); e.recycle(); idle();
    }
    private static Intent quickVoice(Application app) {
        Intent next, found = null;
        while ((next = shadowOf(app).getNextStartedActivity()) != null) if (next.getComponent() != null && next.getComponent().getClassName().equals(QuickVoiceActivity.class.getName())) found = next;
        return found;
    }
    private static List<Intent> services(Application app) {
        List<Intent> all = new ArrayList<>(); Intent next;
        while ((next = shadowOf(app).getNextStartedService()) != null) all.add(next);
        return all;
    }
    private static boolean started(List<Intent> services, Class<?> service, String action) {
        for (Intent i : services) if (i.getComponent() != null && i.getComponent().getClassName().equals(service.getName()) && (action == null || action.equals(i.getAction()))) return true;
        return false;
    }
    /** QuickVoiceActivity as the edge handle starts it (Android records the app itself as its caller). */
    private static void run(Application app, Intent intent) {
        ActivityController<QuickVoiceActivity> own = Robolectric.buildActivity(QuickVoiceActivity.class, intent);
        ReflectionHelpers.setField(own.get(), "mReferrer", app.getPackageName());
        own.create(); idle();
    }

    @Test public void edgePullStartsVoiceControlNotTheVoiceAi() {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).apply();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        EdgeButton edge = new EdgeButton(phone, store); edge.refresh(); idle();
        View v = edge.handle(); float d = app.getResources().getDisplayMetrics().density, x = 600, y = 900; long t = SystemClock.uptimeMillis();
        quickVoice(app); services(app);
        send(v, MotionEvent.ACTION_DOWN, x, y, t);
        send(v, MotionEvent.ACTION_MOVE, x - 40 * d, y, t + 20);
        send(v, MotionEvent.ACTION_MOVE, x - (EdgeButton.PULL + 4) * d, y, t + 40);
        send(v, MotionEvent.ACTION_UP, x - (EdgeButton.PULL + 4) * d, y, t + 60);
        Intent pulled = quickVoice(app);
        assertNotNull("a pull calls", pulled);
        assertEquals("a pull asks for 음성조작 모드", QuickVoiceActivity.CONTROL, pulled.getStringExtra(QuickVoiceActivity.MODE));
        run(app, pulled);
        List<Intent> s = services(app);
        assertTrue("음성조작 모드 starts: " + s, started(s, VoiceControlService.class, VoiceControlService.START));
        assertFalse("not the realtime voice AI: " + s, started(s, AssistantService.class, null));

        // Pulled again while it runs: it ends.
        store.voiceControlActive = true;
        run(app, new Intent(app, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.CONTROL));
        s = services(app);
        assertTrue("a pull while it runs ends it: " + s, started(s, VoiceControlService.class, VoiceControlService.STOP));
        assertFalse("and does not start it again", started(s, VoiceControlService.class, VoiceControlService.START));
        // Said in voice conversation ("음성조작 모드로 바꿔"): it starts even while the voice AI is on, which ends first.
        store.voiceControlActive = false; store.voiceActive = true;
        run(app, new Intent(app, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.CONTROL).putExtra(QuickVoiceActivity.SWITCH, true));
        s = services(app);
        assertTrue("voice conversation ends: " + s, started(s, AssistantService.class, AssistantService.END_LIVE));
        assertTrue("음성조작 모드 starts", started(s, VoiceControlService.class, VoiceControlService.START));
        store.voiceActive = false;
        // The handle stays while 음성조작 모드 runs (a pull ends it), unlike during voice conversation.
        store.voiceControlActive = true; edge.refresh(); idle();
        assertTrue("the handle stays while 음성조작 모드 runs", v.isAttachedToWindow());
        store.voiceControlActive = false;
        assertEquals(VoiceControl.Edge.START_CONTROL, VoiceControl.edge(false, false));
        edge.close();
    }

    /** The bubble beside the handle: one line, compact, the handle uncovered, no touches taken. */
    private File bubble(String name) throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).apply();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        EdgeButton edge = new EdgeButton(phone, store); edge.refresh(); idle();
        int[] spot = edge.spot();
        float d = app.getResources().getDisplayMetrics().density;
        int screenW = app.getResources().getDisplayMetrics().widthPixels, screenH = app.getResources().getDisplayMetrics().heightPixels;
        VoiceControlBubble b = new VoiceControlBubble(phone, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        b.beside(spot[0] == 1, spot[1], spot[2], spot[3]);
        assertTrue("shown as the accessibility service's overlay", b.show());
        WindowManager.LayoutParams p = b.params();
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, p.type);
        assertEquals("the pill accepts taps", 0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        assertTrue("touches outside stay with the app", (p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0);
        assertTrue("never takes focus", (p.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);

        Bitmap shot = Bitmap.createBitmap(screenW, Math.min(screenH, spot[1] + spot[3] + Math.round(520 * d)), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(shot); c.drawColor(0xffe9e6df);
        int top = Math.max(0, spot[1] - Math.round(140 * d));
        Rect handle = new Rect(screenW - spot[2], spot[1], screenW, spot[1] + spot[3]);
        View h = edge.handle(); h.measure(View.MeasureSpec.makeMeasureSpec(spot[2], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(spot[3], View.MeasureSpec.EXACTLY)); h.layout(0, 0, spot[2], spot[3]);
        // The real lines the mode says, the longest ones included: none is cut off (two lines at most).
        String[][] states = {{"", ""}, {"hearing", ""}, {"유튜브 뮤직 열었어요", "Qwen3 32B"}, {"GPT-5.5 · 높음으로 바꿨어요", ""},
            {"엄마에게 전화 걸까요? ‘응’ 하면 할게요", "Qwen3 32B"},
            {dev.jun.gyeot.core.SpokenModels.match("제미나이로 바꿔", MODELS, null).say(), ""},
            {dev.jun.gyeot.core.SpokenModels.match("GPT 7로 바꿔", MODELS, null).say(), ""},
            {VoiceControl.NO_AI, ""}, {VoiceControl.WHISPER_DOWN, ""}, {VoiceControl.MIC_BUSY, ""},
            {VoiceControl.liveDown("Quota exceeded for this key", VoiceControl.STT_WHISPER), ""},
            {VoiceControl.confirmQuestion(VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"카카오톡\",\"request\":\"엄마한테 오늘 저녁 늦는다고 보내 줘\"}").act()), "Qwen3 32B"},
            {"카카오내비 열었는데 화면에 안 떴어요 · 접근성을 확인해 주세요", "GPT OSS 120B"}};
        int row = 0;
        for (String[] state : states) {
            if (state[0].isEmpty()) b.rest(); else if (state[0].equals("hearing")) { b.rest(); b.hearing(); } else b.say(state[0], state[1]);
            View pill = b.view();
            pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); pill.layout(0, 0, pill.getMeasuredWidth(), pill.getMeasuredHeight());
            int w = pill.getMeasuredWidth(), ht = pill.getMeasuredHeight();
            assertTrue("compact: " + ht / d + "dp tall for " + state[0], ht <= Math.round(72 * d));
            assertTrue("not a wide card: " + w / d + "dp for " + state[0], w <= Math.round(540 * d));
            TextView line = b.line();
            if (state[0].equals("hearing") || state[0].isEmpty()) assertEquals("hearing shows its stage, never the words heard", "듣는 중", line.getText().toString());
            else if (!state[0].isEmpty()) {
                android.text.Layout layout = line.getLayout();
                assertNotNull(layout);
                assertTrue("two lines at most: " + state[0], layout.getLineCount() <= 2);
                assertEquals("nothing cut off: " + state[0], 0, layout.getEllipsisCount(layout.getLineCount() - 1));
            }
            // Where Android puts it: from the right edge by x, at y.
            Rect at = new Rect(screenW - p.x - w, p.y, screenW - p.x, p.y + ht);
            assertEquals("against the right edge, as the handle", Gravity.END, p.gravity & Gravity.END);
            assertFalse("never over the handle: " + at + " vs " + handle, Rect.intersects(at, handle));
            assertTrue("beside the handle, at its height: " + at + " vs " + handle, at.centerY() >= handle.top && at.centerY() <= handle.bottom);
            assertTrue("on the screen", at.left >= 0);
            // The drawing: each state on its own band, the handle at its place on the right.
            int bandTop = row * Math.round(80 * d) + Math.round(16 * d); row++;
            c.save(); c.translate(handle.left, bandTop); h.draw(c); c.restore();
            c.save(); c.translate(at.left, bandTop + (at.top - handle.top)); pill.draw(c); c.restore();
        }
        // An answer stays its time whatever is heard meanwhile (a sung phrase must not wipe the "응" question).
        b.say("엄마에게 전화 걸까요? ‘응’ 하면 할게요", "", 12_000);
        b.hearing(); b.rest(); idle();
        assertEquals("the question stays while sound comes", "엄마에게 전화 걸까요? ‘응’ 하면 할게요", b.line().getText().toString());
        assertEquals(View.VISIBLE, b.line().getVisibility());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(VoiceControlBubble.SHOWN_MS + 500));
        assertEquals("still there before its time is up (a question waits 12 s)", View.VISIBLE, b.line().getVisibility());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(12_000));
        assertFalse("then back to the dot", b.answering());
        b.hearing();
        assertEquals("hearing after it: 듣는 중 only", "듣는 중", b.line().getText().toString());
        b.close(); edge.close();
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        File out = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(out)) { Bitmap.createBitmap(shot, 0, 0, screenW, Math.min(shot.getHeight(), row * Math.round(80 * d) + Math.round(40 * d))).compress(Bitmap.CompressFormat.PNG, 100, o); }
        return out;
    }
    /** The mode's model menu turned to its AI's page (the row under the judges), laid out. */
    /**
     * A view on the judges' page that matches, outside the AI's one row (whose value names the AI's model: "자동 · GPT OSS
     * 120B", "GPT-6.1-Sol"), or null: an AI's model never stands among the judges.
     */
    static View besideTheAiRow(View card, java.util.function.Predicate<View> p) {
        View ai = PopupMenuTests.find(card, v -> v instanceof TextView t && ("판단하는 AI".contentEquals(t.getText()) || "확신 없을 때 AI".contentEquals(t.getText())));
        View row = ai; while (row != null && !row.hasOnClickListeners()) row = row.getParent() instanceof View parent ? parent : null;
        final View aiRow = row;
        return PopupMenuTests.find(card, v -> {
            if (!p.test(v)) return false;
            for (View up = v; up != null; up = up.getParent() instanceof View parent ? parent : null) if (up == aiRow) return false;
            return true;
        });
    }
    static View aiPage(PopupWindow menu) {
        View card = menu.getContentView();
        View ai = PopupMenuTests.find(card, v -> v instanceof TextView t && ("판단하는 AI".contentEquals(t.getText()) || "확신 없을 때 AI".contentEquals(t.getText())));
        assertNotNull("the AI's row under the judges", ai);
        View row = ai; while (row != null && !row.hasOnClickListeners()) row = (View) row.getParent();
        assertNotNull(row); row.performClick(); idle();
        card = menu.getContentView();
        card.measure(View.MeasureSpec.makeMeasureSpec(menu.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        return card;
    }
    /** The models the connections offer (as tools/VoiceControlRegression), for the real lines of a model said by voice. */
    static final List<dev.jun.gyeot.core.SpokenModels.Offer> MODELS = List.of(
        new dev.jun.gyeot.core.SpokenModels.Offer(WorkBook.CHATGPT, "m01", "GPT-5.5", List.of()), new dev.jun.gyeot.core.SpokenModels.Offer(WorkBook.CHATGPT, "m02", "GPT-5.5 mini", List.of()),
        new dev.jun.gyeot.core.SpokenModels.Offer(WorkBook.CHATGPT, "m03", "GPT-5.4", List.of()), new dev.jun.gyeot.core.SpokenModels.Offer(WorkBook.GEMINI, "m07", "Gemini 3 Flash", List.of()),
        new dev.jun.gyeot.core.SpokenModels.Offer(WorkBook.GEMINI, "m08", "Gemini 3 Pro", List.of()), new dev.jun.gyeot.core.SpokenModels.Offer(WorkBook.GEMINI, "m09", "Gemini 3 Flash Lite", List.of()));

    @Test public void bubbleOnAPhone() throws Exception { assertTrue(bubble("voice_control_bubble_phone.png").isFile()); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void bubbleOnAnUnfoldedFold() throws Exception { assertTrue(bubble("voice_control_bubble_fold.png").isFile()); }

    /** 설정 → 음성조작 모드: the model line every chat has, opening the one model menu on this mode's own choice; the STT row. */
    @Test public void settingsHaveTheModelLineAndTheSpeechChoice() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        BrowserModelTests.groq(store);
        assertEquals("the default AI is the free one connected (never a paid key by itself)", WorkBook.GROQ, ScopedModels.voiceControl(store).engine());
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "control")).setup().get(); idle();
        View root = a.getWindow().getDecorView();
        View line = PopupMenuTests.find(root, v -> ModelLine.TAG.equals(v.getTag()) && v.isShown());
        assertNotNull("the model line (ModelLine)", line);
        assertTrue("it names the model: " + ((TextView) line).getText(), ((TextView) line).getText().length() > 0);
        assertTrue("one line", ((TextView) line).getMaxLines() == 1 || ((TextView) line).getLineCount() <= 1);
        // 받아쓰기: Gemini, the rest its backups (준: "기본을 제미나이로 하고 나머지는 백업요원으로 하자"); the row picks the first backup.
        assertNotNull("the backups row", PopupMenuTests.find(root, v -> v.isShown() && v.getContentDescription() != null && v.getContentDescription().toString().startsWith("받아쓰기 백업, ElevenLabs Scribe v3 Live · 내 키")));
        assertNotNull("Gemini the one that hears", PopupMenuTests.find(root, v -> v instanceof TextView t && v.isShown()
            && (t.getText().toString().equals("Gemini Transcribe Live 1 · 실시간") || t.getText().toString().equals("Gemini 키가 없어 백업이 들어요"))));
        assertNull("no key asked for by default", PopupMenuTests.find(root, v -> v instanceof TextView t && v.isShown() && t.getText().toString().equals("ElevenLabs 키 넣기")));
        PopupMenuTests.shotScreen(a, "voice_control_settings");
        line.performClick(); idle();
        PopupWindow menu = BrowserModelTests.latest();
        assertNotNull("the line opens ModelPopover", menu); assertTrue(menu.isShowing());
        // The judges first (준: "음성조작은 디시전을 메인으로 하고 디시전은 다른 모델이랑 같이 두지마"), the AI one row under them.
        assertNotNull("the judges' page first", PopupMenuTests.text(menu.getContentView(), "Gemini 디시전"));
        assertNull("no AI's model among the judges", besideTheAiRow(menu.getContentView(), v -> v instanceof TextView t && t.getText().toString().toLowerCase().contains("oss") && v.isShown()));
        View card = aiPage(menu);
        assertNotNull("its models are the mode's AI's", PopupMenuTests.find(card, v -> v instanceof TextView t && t.getText().toString().toLowerCase().contains("oss")));
        Bitmap b = Bitmap.createBitmap(Math.max(1, card.getWidth()), Math.max(1, card.getHeight()), Bitmap.Config.ARGB_8888); new Canvas(b).drawColor(Color.TRANSPARENT); card.draw(new Canvas(b));
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, "voice_control_model_menu.png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    /**
     * 준: "음성조작시 자동 ai모델은 Groq보다 Nim을 쓰는게 나을듯 그록은 분당 제한이 빠듯해서", "디시전이 기본 nim이 사고": made with a
     * Gemini key, the mode's own AI is Gemini 디시전 (its unsure words go to NVIDIA first); the old default, Groq, moves to it once;
     * Groq picked again after that stays.
     */
    @Test public void decisionIsTheDefaultAndTheOldGroqMovesOnce() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        BrowserModelTests.groq(store);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        try {
            store.settings.edit().remove("voiceControlModels").remove("voiceControlMovedFromGroq").commit();
            ScopedModels made = ScopedModels.voiceControl(store);
            assertEquals("made with a Gemini key: Gemini 디시전 judges", dev.jun.gyeot.core.DecisionChoice.GEMINI, VoiceControlService.judgeChosen(store));
            assertTrue("its AI 자동 (the free order)", VoiceControlService.aiAuto(store));
            assertNotEquals("the judge is no model of the AI", dev.jun.gyeot.core.DecisionPhone.MODEL, made.model(made.engine()));
            store.settings.edit().putString("voiceControlModels", new org.json.JSONObject().put("engine", WorkBook.GROQ).toString()).remove("voiceControlMovedFromGroq").remove(VoiceControlService.JUDGE).commit();
            ScopedModels moved = ScopedModels.voiceControl(store);
            assertEquals("the old default Groq moved once: Gemini 디시전 judges", dev.jun.gyeot.core.DecisionChoice.GEMINI, VoiceControlService.judgeChosen(store));
            assertNotEquals(dev.jun.gyeot.core.DecisionPhone.MODEL, moved.model(moved.engine()));
            moved.chooseEngine(WorkBook.GROQ);
            assertEquals("Groq picked after that stays", WorkBook.GROQ, ScopedModels.voiceControl(store).engine());
        } finally {
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
            store.settings.edit().remove("voiceControlModels").remove("voiceControlMovedFromGroq").remove(VoiceControlService.JUDGE).remove(VoiceControlService.AI_AUTO).commit();
        }
    }

    /** The tile, the taskbar, the wake word and the assist gesture start voice conversation: 음성조작 모드 ends first. */
    @Test public void voiceFromAnyEntryEndsVoiceControl() {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        // A Gemini key is there (SecretStore.has reads only that one is kept; the value is never read here).
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        assertTrue("voice is usable in this test", VoiceCredentials.assistantUsable(store));
        store.voiceControlActive = true; store.voiceActive = false;
        services(app);
        run(app, new Intent(app, QuickVoiceActivity.class));
        List<Intent> s = services(app);
        assertTrue("voice conversation starts: " + s, started(s, AssistantService.class, AssistantService.LIVE));
        assertTrue("음성조작 모드 ends, so the two never act on the same words: " + s, started(s, VoiceControlService.class, VoiceControlService.STOP));
        // An explicit switch can arrive twice when the audio transcript and a queued entry overlap.
        store.voiceControlActive = false; store.voiceActive = true;
        run(app, new Intent(app, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.VOICE).putExtra(QuickVoiceActivity.SWITCH, true));
        assertTrue("a repeated switch leaves the conversation running", services(app).isEmpty());
        store.voiceActive = false; store.voiceControlActive = true;
        run(app, new Intent(app, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.CONTROL).putExtra(QuickVoiceActivity.SWITCH, true));
        assertTrue("a repeated switch leaves the control mic running", services(app).isEmpty());
        store.voiceControlActive = false;
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
    }

    /** On the lock screen (no bubble) an answer, the "응" question too, is in the mode's notification. */
    @Test public void answersWithoutTheBubbleGoToTheNotification() {
        Application app = RuntimeEnvironment.getApplication();
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class).create().get();
        service.show("엄마에게 전화 걸까요? ‘응’ 하면 할게요", "", 12_000); idle();
        android.app.NotificationManager manager = app.getSystemService(android.app.NotificationManager.class);
        android.app.Notification shown = null;
        for (android.app.Notification n : shadowOf(manager).getAllNotifications()) if ("voiceControl".equals(n.getChannelId())) shown = n;
        assertNotNull("the mode's notification", shown);
        assertEquals("it says the question", "엄마에게 전화 걸까요? ‘응’ 하면 할게요", String.valueOf(shown.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)));
    }

    // ── 2026-12-02 (준: "반응속도가 느리고", "음성조작 버튼에 모델변경 할 수 있는 ui가 없어", "듣고 있는지 생각 중인지 조작 준비중인지 등등
    //    알 수가 없어", "말풍선 크기가 작아", "다른 앱 위에 있을때 인식이 안되는것 같아", "Groq gpt oss 20b 한도가 안 나와") ─────────────

    private static File out(String name) { File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "vc-fast"); dir.mkdirs(); return new File(dir, name); }
    /** Each stage drawn beside the handle; the bubble bigger than before (13sp in 240dp → 15.5sp up to 300dp, more on a wide screen). */
    private void stages(String suffix) throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).apply();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        EdgeButton edge = new EdgeButton(phone, store); edge.refresh(); idle();
        int[] spot = edge.spot(); float d = app.getResources().getDisplayMetrics().density;
        int screenW = app.getResources().getDisplayMetrics().widthPixels;
        VoiceControlBubble b = new VoiceControlBubble(phone, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        b.beside(true, spot[1], spot[2], spot[3]); assertTrue(b.show());
        assertTrue("the line is bigger than before (13sp)", b.line().getTextSize() / app.getResources().getDisplayMetrics().scaledDensity >= 15f);
        assertTrue("the model's name bigger than before (10sp)", b.model().getTextSize() / app.getResources().getDisplayMetrics().scaledDensity >= 12f);
        b.say("카카오톡에서 ‘엄마한테 오늘 저녁 늦는다고 보내 줘’ 할까요? ‘응’ 하면 할게요", "");
        assertTrue("wider than before (240dp): " + b.line().getMaxWidth() / d, b.line().getMaxWidth() >= Math.round(299 * d));
        View h = edge.handle(); h.measure(View.MeasureSpec.makeMeasureSpec(spot[2], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(spot[3], View.MeasureSpec.EXACTLY)); h.layout(0, 0, spot[2], spot[3]);
        Object[][] shots = {{"listening", dev.jun.gyeot.core.VoiceSteps.Stage.LISTENING, "", "듣는 중"}, {"hearing", dev.jun.gyeot.core.VoiceSteps.Stage.HEARING, "", "듣는 중"},
            {"transcribing", dev.jun.gyeot.core.VoiceSteps.Stage.TRANSCRIBING, "", "받아쓰는 중"}, {"thinking", dev.jun.gyeot.core.VoiceSteps.Stage.THINKING, "GPT OSS 20B", "생각 중"},
            {"doing", dev.jun.gyeot.core.VoiceSteps.Stage.DOING, "", "하는 중"}, {"result", null, "GPT OSS 20B", "카카오톡 열었어요"},
            {"blocked", null, "", dev.jun.gyeot.core.MicShare.line(true)}};
        for (Object[] shot : shots) {
            if (shot[1] == null && shot[0].equals("result")) b.say((String) shot[3], (String) shot[2]);
            else if (shot[1] == null) b.say((String) shot[3], "", VoiceControlBubble.SHOWN_MS, true);
            else { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(VoiceControlBubble.SHOWN_MS * 4)); b.rest(); b.level(-24); b.stage((dev.jun.gyeot.core.VoiceSteps.Stage) shot[1], (String) shot[2]); }
            View pill = b.view(); pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); pill.layout(0, 0, pill.getMeasuredWidth(), pill.getMeasuredHeight());
            assertEquals("its word: " + shot[0], shot[3], b.line().getText().toString());
            if ("thinking".equals(shot[0])) { assertEquals("the AI's short name while it thinks", "GPT OSS 20B", b.model().getText().toString()); assertEquals(View.VISIBLE, b.model().getVisibility()); }
            assertTrue("still compact: " + pill.getMeasuredHeight() / d, pill.getMeasuredHeight() <= Math.round(72 * d));
            WindowManager.LayoutParams p = b.params();
            Rect at = new Rect(screenW - p.x - pill.getMeasuredWidth(), p.y, screenW - p.x, p.y + pill.getMeasuredHeight());
            assertFalse("never over the handle", Rect.intersects(at, new Rect(screenW - spot[2], spot[1], screenW, spot[1] + spot[3])));
            assertEquals("the pill accepts taps", 0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            assertTrue("touches outside stay with the app", (p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0);
            int padding = Math.round(16 * d), width = Math.min(screenW, pill.getMeasuredWidth() + spot[2] + Math.round(4 * d) + padding * 2);
            Bitmap shotBmp = Bitmap.createBitmap(width, Math.max(spot[3], pill.getMeasuredHeight()) + padding * 2, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(shotBmp); c.drawColor(0xffe9e6df);
            c.save(); c.translate(width - padding - spot[2], padding); h.draw(c); c.restore();
            c.save(); c.translate(width - padding - spot[2] - Math.round(4 * d) - pill.getMeasuredWidth(), padding + (spot[3] - pill.getMeasuredHeight()) / 2f); pill.draw(c); c.restore();
            try (FileOutputStream o = new FileOutputStream(out(shot[0] + suffix + ".png"))) { shotBmp.compress(Bitmap.CompressFormat.PNG, 100, o); }
        }
        b.close(); edge.close();
    }
    @Test public void stagesOnAPhone() throws Exception { stages(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void stagesOnAnUnfoldedFold() throws Exception { stages("_fold"); }

    /** A fake microphone: the frames the test feeds go to the mode; whether Android silenced it is the test's to say. */
    static final class FakeEar implements VoiceControlService.Ear {
        final int source; Microphone.Sink sink; volatile boolean silenced, closed;
        FakeEar(int source) { this.source = source; }
        @Override public void start(Microphone.Sink sink) { this.sink = sink; }
        @Override public boolean silenced() { return silenced; }
        @Override public void close() { closed = true; }
    }
    private static long now = 1_000_000;
    private static VoiceControlService startMode(Application app, AppStore store, List<FakeEar> ears) {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        store.settings.edit().putString(VoiceControlService.STT, VoiceControl.STT_WHISPER).commit();
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { FakeEar e = new FakeEar(source); ears.add(e); return e; };
        // The phone's voice here (a test that hears Gemini 4 Live puts its own reader after this).
        VoiceControlVoice.maker = null;
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        return service;
    }
    private static VoiceCommandDialog openEditor(VoiceControlService service) {
        assertTrue(service.bubble().view().performClick());
        idle();
        VoiceCommandDialog editor = (VoiceCommandDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(editor.isShowing());
        return editor;
    }

    @Test public void bubbleTypesAWholeCommandIntoTheSharedJudgeAndExecutor() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        AppStore store = ((GyeotApp) app).store();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        VoiceControlService service = startMode(app, store, new ArrayList<>());
        var key = VoiceControlService.decisionKey;
        var client = VoiceControlService.decisions;
        var briefs = VoiceControlService.briefs;
        var engines = BuddyHands.engines;
        var plays = VoiceControlService.plays;
        try {
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
            ScopedModels scope = ScopedModels.voiceControl(store);
            scope.chooseEngine(WorkBook.GEMINI);
            scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            List<org.json.JSONObject> requests = new ArrayList<>();
            List<String> received = new ArrayList<>();
            String[] choice = {"ask_ai"};
            VoiceControlService.decisions = (token, stop) -> body -> {
                requests.add(body);
                return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next",
                    new org.json.JSONObject().put("choice", choice[0]).put("confidence", .98)));
            };
            VoiceControlService.briefs = new VoiceControlService.Briefs() {
                @Override public long ask(AppStore s, String text, String note, MainChatEngine.Listener listener) {
                    received.add(text); return 73;
                }
                @Override public org.json.JSONObject reply(AppStore s, long id) { return null; }
            };
            VoiceControlService.plays = c -> true;
            ReflectionHelpers.setField(service, "hushUntil", Long.MAX_VALUE);
            ReflectionHelpers.setField(service, "ownerSure", true);
            VoiceCommandDialog editor = openEditor(service);
            assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, editor.getWindow().getAttributes().type);
            View root = editor.getWindow().getDecorView();
            android.widget.EditText field = (android.widget.EditText) PopupMenuTests.find(root, v -> v instanceof android.widget.EditText);
            View go = PopupMenuTests.find(root, v -> "명령 실행".contentEquals(String.valueOf(v.getContentDescription())));
            assertNotNull(field); assertNotNull(go);
            assertFalse(go.isEnabled());
            assertEquals(5, field.getMaxLines());
            assertTrue(field.hasFocus());
            String words = "다음 자료를 분석해 줘.\n" + "문단  안의 공백도 유지. ".repeat(800) + "\n끝에 이 조건도 반영해.";
            field.setText(words);
            assertEquals(words, field.getText().toString());
            assertTrue(go.performClick()); go.performClick();
            idle(); drained(service);
            assertFalse(editor.isShowing());
            assertEquals("one judgment after the editor closes", 1, requests.size());
            org.json.JSONObject request = requests.get(0);
            assertTrue(request.getJSONArray("input").getJSONObject(0).getString("text").contains(words));
            assertFalse(request.getJSONObject("questions").has("heard"));
            assertEquals("the selected AI receives every line once", List.of(words), received);
            assertTrue(store.intelligence.recent().stream().anyMatch(trace -> "voice_intent".equals(trace.optString("taskType"))
                && "accepted".equals(trace.optString("actionExecutionResult")) && !trace.has("goalAchieved")));
            assertFalse((boolean) ReflectionHelpers.getField(service, "ownerSure"));
            assertTrue(store.phoneLogText().contains("음성조작 글 입력"));
            assertTrue(VoiceControlService.lastTiming.line().contains("전송→끝"));
            var phonePlan = dev.jun.gyeot.core.DecisionPhone.request(words, "", List.of(), new org.json.JSONObject(), java.util.Map.of());
            assertTrue(phonePlan.getJSONArray("input").getJSONObject(0).getString("text").contains(words));

            String goal = "트레이딩뷰를 열고 이더리움 차트를 찾아줘.\n그다음 일봉으로 바꿔줘.";
            choice[0] = "phone_job";
            BuddyJobsTests.Engines phoneJobs = new BuddyJobsTests.Engines();
            BuddyHands.engines = phoneJobs;
            VoiceCommandDialog next = openEditor(service);
            View form = next.getWindow().getDecorView();
            ((android.widget.EditText) PopupMenuTests.find(form, v -> v instanceof android.widget.EditText)).setText(goal);
            PopupMenuTests.find(form, v -> "명령 실행".equals(v.getContentDescription())).performClick();
            idle(); drained(service);
            assertEquals(List.of("phone|" + goal + "||" + goal), phoneJobs.calls);
            assertEquals(2, requests.size());
        } finally {
            BuddyHands.engines = engines; dev.jun.gyeot.core.BuddyJobs.clear();
            VoiceControlService.decisionKey = key; VoiceControlService.decisions = client;
            VoiceControlService.briefs = briefs; VoiceControlService.plays = plays;
            service.onDestroy(); phoneService(null);
        }
    }

    @Test public void keyboardCancelLockAndOversizeNeverDispatchAPartialCommand() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        AppStore store = ((GyeotApp) app).store();
        phoneService(Robolectric.buildService(PhoneService.class).create().get());
        VoiceControlService service = startMode(app, store, new ArrayList<>());
        try {
            VoiceCommandDialog editor = openEditor(service);
            View root = editor.getWindow().getDecorView();
            android.widget.EditText input = (android.widget.EditText) PopupMenuTests.find(root, v -> v instanceof android.widget.EditText);
            String tooLong = "가".repeat(dev.jun.gyeot.core.PhoneAgent.MAX_REQUEST + 1);
            input.setText(tooLong);
            PopupMenuTests.find(root, v -> "명령 실행".equals(v.getContentDescription())).performClick();
            assertTrue(editor.isShowing());
            assertEquals(tooLong, input.getText().toString()); assertNotNull(input.getError());
            editor.cancel(); idle();
            assertNull(editor.command());
            VoiceCommandDialog next = openEditor(service);
            lock(app, true); app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF)); idle();
            assertFalse(next.isShowing());
            assertFalse(service.bubble().shown());
            drained(service);
            assertFalse(store.phoneLogText().contains("음성조작 글 입력"));
        } finally {
            lock(app, false); service.onDestroy(); phoneService(null);
        }
    }

    private static String notified(Application app) {
        android.app.NotificationManager manager = app.getSystemService(android.app.NotificationManager.class);
        String text = "";
        for (android.app.Notification n : shadowOf(manager).getAllNotifications()) if ("voiceControl".equals(n.getChannelId())) text = String.valueOf(n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
        return text;
    }

    /**
     * Over another app (Naver Maps in front, 준's recording): Android gives the mode's capture zeros (isClientSilenced). Before, the
     * gate took them for a quiet room and nothing was ever said. Now the capture is started again (twice, the second with the
     * other source), then the bubble (here its notification: no overlay in the test) says why and what to do, and the sound back
     * is said too.
     */
    @Test public void silencedMicrophoneOverAnotherAppIsRetriedThenSaid() {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        try {
            assertEquals("one capture at the start", 1, ears.size());
            byte[] zeros = new byte[3200];
            for (int i = 0; i < 90; i++) { FakeEar e = ears.get(ears.size() - 1); e.silenced = true; if (e.sink != null) e.sink.audio(zeros); now += 100; idle(); }
            assertEquals("started again twice (the latest capture gets the sound)", 3, ears.size());
            assertTrue("the old captures released", ears.get(0).closed && ears.get(1).closed);
            assertNotEquals("the second try uses the other source", ears.get(1).source, ears.get(2).source);
            assertEquals(2, service.micRestarts());
            assertTrue("said why and what to do: " + store.status, store.status.contains("다른 앱이 마이크를 쓰는 중"));
            assertTrue("the bubble's stage says it is blocked", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.BLOCKED));
            // The other app stops recording: the sound comes back and that is said.
            FakeEar e = ears.get(ears.size() - 1); e.silenced = false;
            byte[] room = new byte[3200]; for (int i = 0; i < room.length; i += 2) room[i] = (byte) (i % 7);
            for (int i = 0; i < 6; i++) { e.sink.audio(room); now += 100; idle(); }
            assertEquals("다시 들려요", store.status);
        } finally { service.onDestroy(); }
    }

    /**
     * A clear short command needs no AI (core/VoiceFast); one that does goes to the mode's Groq model with a short answer and its
     * times are logged; Groq's x-ratelimit headers give that model's own limits on the usage page (GPT OSS 20B had none).
     */
    @Test public void fastPathTimingAndGroqLimitsPerModel() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        VoiceControlService service = startMode(app, store, ears);
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GROQ); scope.model(WorkBook.GROQ, "openai/gpt-oss-20b");
        scope.effort(WorkBook.GROQ, "openai/gpt-oss-20b", "low");
        // The key's identity (its value cannot be read here: no keystore in the test), as the phone works it out from the key.
        java.util.Map<String, String[]> identities = ReflectionHelpers.getField(store, "usageIdentities");
        identities.put(WorkBook.GROQ, new String[]{store.secrets.stamp(SecretStore.GROQ), "0123456789abcdef"});
        List<org.json.JSONObject> sent = new ArrayList<>();
        GroqWork.Net real = GroqWork.net;
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            sent.add(new org.json.JSONObject(new String(body, java.nio.charset.StandardCharsets.UTF_8)));
            return new GroqWork.Reply(200, java.util.Map.of("x-ratelimit-limit-requests", "1000", "x-ratelimit-remaining-requests", "998", "x-ratelimit-reset-requests", "2m52.8s",
                "x-ratelimit-limit-tokens", "8000", "x-ratelimit-remaining-tokens", "4600", "x-ratelimit-reset-tokens", "25.5s"),
                "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}],\"usage\":{\"prompt_tokens\":2900,\"completion_tokens\":40,\"total_tokens\":2940}}");
        };
        try {
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "다음 곡"));
            VoiceSteps_wait();
            assertEquals("다음 곡: the fast path, no AI request", "빠른 길", VoiceControlService.lastTiming.how);
            assertTrue("no request went", sent.isEmpty());
            assertTrue("하는 중 was shown: " + VoiceControlService.stages, VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));

            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "카톡 열어 줘"));
            VoiceSteps_wait();
            assertEquals("one request to the mode's model", 1, sent.size());
            assertEquals("openai/gpt-oss-20b", sent.get(0).optString("model"));
            assertEquals("a short answer asked for (thinking low)", VoiceControlService.BRIEF, sent.get(0).optInt("max_completion_tokens"));
            assertTrue("생각 중 was shown", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.THINKING));
            assertTrue("its times: " + VoiceControlService.lastTiming.line(), VoiceControlService.lastTiming.model() >= 0 && VoiceControlService.lastTiming.line().contains("생각"));
            // The model's own limits, as Groq said them, on the usage page's Groq card.
            String identity = store.usageIdentity(WorkBook.GROQ), route = dev.jun.gyeot.core.GroqLimits.route(store.usageRoute(WorkBook.GROQ), "openai/gpt-oss-20b");
            for (int i = 0; i < 100 && store.usage.limits(WorkBook.GROQ, route, identity).empty(); i++) { Thread.sleep(20); idle(); }
            assertFalse("GPT OSS 20B's limits kept", store.usage.limits(WorkBook.GROQ, route, identity).empty());
            UsageUi.Page page = UsageUi.load(store, System.currentTimeMillis(), java.time.ZoneId.of("Asia/Seoul"));
            String lines = "";
            for (UsageUi.Account a : page.accounts()) if (a.name().startsWith("Groq")) lines = String.join("\n", a.lines());
            assertTrue("a line for GPT OSS 20B: " + lines, lines.contains("GPT OSS 20B · 하루 요청 남은 99%") && lines.contains("분당 토큰 남은 57%"));
        } finally { GroqWork.net = real; service.onDestroy(); }
    }
    /**
     * Gemini 4 Neon's review (barge-in), as it held in the code: a phone job acting on the screen could not be stopped by voice
     * in this mode ("그만" ended the mode and the job went on). Now "그만" stops the job first with no AI request, the mode goes
     * on, and a second "그만" with nothing running ends the mode; words over a running job that are not a stop go on as before.
     */
    @Test public void aRunningPhoneJobStopsAtAWord() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>(); List<String> llm = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        GroqWork.Net real = GroqWork.net;
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
        dev.jun.gyeot.core.BuddyJobs.Job job = dev.jun.gyeot.core.BuddyJobs.start(dev.jun.gyeot.core.BuddyJobs.PHONE, "카카오톡", "엄마한테 사진 보내기", System.currentTimeMillis());
        boolean[] stopped = {false};
        dev.jun.gyeot.core.BuddyJobs.stopper(job, () -> { stopped[0] = true; dev.jun.gyeot.core.BuddyJobs.end(job, dev.jun.gyeot.core.BuddyJobs.State.STOPPED, "멈췄어요.", System.currentTimeMillis()); });
        try {
            VoiceControlService.lastTiming = null;
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "그만"));
            VoiceSteps_wait();
            assertTrue("the job's own stop ran", stopped[0]);
            assertFalse("the job ended", job.running());
            assertEquals("no AI request: the phone knows a stop", List.of(), llm);
            assertEquals("the fast path", "빠른 길", VoiceControlService.lastTiming.how);
            assertTrue("said: " + store.status, store.status.contains("하던 작업 멈췄어요"));
            assertSame("the mode goes on", service, VoiceControlService.current());
            assertTrue("in the phone log: " + store.phoneLogText(), store.phoneLogText().contains("하던 작업 멈춤 · 카카오톡"));
            // Nothing runs now: "그만" is the mode's word as always.
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "그만"));
            for (int i = 0; i < 300 && VoiceControlService.current() != null; i++) { Thread.sleep(10); idle(); }
            assertNull("the second 그만 ends the mode", VoiceControlService.current());
            assertFalse(store.voiceControlActive);
        } finally { GroqWork.net = real; if (job.running()) dev.jun.gyeot.core.BuddyJobs.end(job, dev.jun.gyeot.core.BuddyJobs.State.STOPPED, "", System.currentTimeMillis()); service.onDestroy(); }
    }
    /**
     * 준's screenshot (2026-12-04, Naver Maps in front, a song on): "네이버 지도에서 ‘길찾기 버튼 눌러줘’ 할까요? ‘응 해 줘’ 하면 할게요 ·
     * Nemotron Ultra" ("응 해줘 이거 왜 뜨는거야 쓸데없이?"): every phone job waited for a yes while music played. A job that sends,
     * posts, calls or deletes nothing, said as an order, is done at once now; a lyric's piece and a job that sends still ask.
     */
    @Test public void aPlainPhoneJobSaidAsAnOrderIsNotAskedOverMusic() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-20b").toString()).commit();
        VoiceControlService service = startMode(app, store, ears);
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GROQ); scope.model(WorkBook.GROQ, "openai/gpt-oss-20b");
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        GroqWork.Net real = GroqWork.net; String[] answer = {""};
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> new GroqWork.Reply(200, java.util.Map.of(),
            new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject().put("message", new org.json.JSONObject().put("content", answer[0])))).toString());
        try {
            VoiceControlService.plays = context -> true;
            answer[0] = "{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"네이버 지도\",\"request\":\"길찾기 버튼 눌러줘\"}";
            for (String w : new String[]{"길찾기 버튼 눌러줘", "네이버 지도에서 길찾기 눌러 줘"}) {
                VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, w));
                VoiceSteps_wait();
                assertFalse("not asked: " + w + " → " + store.status, service.asking() || store.status.contains("할까요"));
                assertTrue("done at once: " + w + " · " + VoiceControlService.stages, VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            }
            // A lyric's piece that does not end as an order, and a job that sends: asked as before.
            answer[0] = "{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"\",\"request\":\"문 열어 줘\"}";
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "문을 열어 줘 내 마음의 문을"));
            VoiceSteps_wait();
            assertTrue("a lyric's piece waits: " + store.status, service.asking() && store.status.contains("‘응 해 줘’"));
            assertFalse(VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "아니"));
            idle();
            answer[0] = "{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"카카오톡\",\"request\":\"엄마한테 늦는다고 보내 줘\"}";
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "카톡으로 엄마한테 늦는다고 보내 줘"));
            VoiceSteps_wait();
            assertTrue("a job that sends waits: " + store.status, service.asking() && store.status.contains("할까요"));
        } finally { GroqWork.net = real; VoiceControlService.plays = realPlays; service.onDestroy(); }
    }
    /**
     * 준: "음성조작에서 갑자기 음성대화로 넘어가지 않게해줘". A model's {"act":"switch"} on words that do not ask for voice
     * conversation (a radio host's line, a lyric, a question about it) keeps the mode; the words that ask for it still switch.
     */
    @Test public void aModelsSwitchOnOtherWordsKeepsTheMode() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-20b").toString()).commit();
        VoiceControlService service = startMode(app, store, ears);
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GROQ); scope.model(WorkBook.GROQ, "openai/gpt-oss-20b");
        GroqWork.Net real = GroqWork.net; List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { asked.add(url); return new GroqWork.Reply(200, java.util.Map.of(),
            new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject().put("message", new org.json.JSONObject().put("content", "{\"act\":\"switch\"}")))).toString()); };
        try {
            for (String w : new String[]{"오늘 밤 실시간 대화 함께해 주셔서 감사합니다 다음 사연 볼게요", "우리 둘만의 대화가 필요해", "음성대화 모드는 어떻게 켜?"}) {
                VoiceControlService.lastTiming = null; shadowOf(app).clearNextStartedActivities();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, w));
                VoiceSteps_wait();
                assertTrue("the mode goes on: " + w + " · " + store.phoneLogText(), ReflectionHelpers.<Boolean>getField(service, "running"));
                assertNull("no voice conversation started: " + w, shadowOf(app).getNextStartedActivity());
                assertFalse(store.status, store.status.contains("음성 대화로 바꿀게요"));
            }
            assertTrue("the model was asked, its switch let go: " + store.phoneLogText(), !asked.isEmpty() && store.phoneLogText().contains("음성 대화로 바꾸자고 했지만 그런 말이 아니라 그대로"));
            // Asked for in words: the switch, on the phone with no AI.
            int before = asked.size();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "음성 대화로 바꿔 줘"));
            for (int i = 0; i < 300 && ReflectionHelpers.<Boolean>getField(service, "running"); i++) { Thread.sleep(10); idle(); }
            assertFalse("asked for: the mode ends", ReflectionHelpers.<Boolean>getField(service, "running"));
            Intent next = shadowOf(app).getNextStartedActivity();
            assertNotNull("voice conversation starts", next);
            assertEquals(QuickVoiceActivity.VOICE, next.getStringExtra(QuickVoiceActivity.MODE));
            assertEquals("no AI for it", before, asked.size());
        } finally { GroqWork.net = real; service.onDestroy(); }
    }
    @Test public void ownersShortModeNameSwitchesDuringMusicAndGuidance() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        AppStore store = ((GyeotApp) app).store();
        var plays = VoiceControlService.plays;
        VoiceControlService service = startMode(app, store, new ArrayList<>());
        try {
            VoiceControlService.plays = c -> true;
            ReflectionHelpers.setField(service, "navSpeaking", true);
            var owner = new dev.jun.gyeot.core.OwnerVoice.Verdict(dev.jun.gyeot.core.OwnerVoice.Who.OWNER, 0.55, 1400, 0.30);
            var checked = java.util.concurrent.CompletableFuture.completedFuture(new VoiceControlService.VoiceCheck(owner, 1));
            shadowOf(app).clearNextStartedActivities();
            ReflectionHelpers.callInstanceMethod(service, "heard",
                ReflectionHelpers.ClassParameter.from(String.class, "잠시 후 우회전입니다. 음성 대화 모드."),
                ReflectionHelpers.ClassParameter.from(dev.jun.gyeot.core.VoiceSteps.Timing.class, null),
                ReflectionHelpers.ClassParameter.from(java.util.concurrent.Future.class, checked));
            drained(service);
            Intent intent = quickVoice(app);
            assertNotNull(store.phoneLogText(), intent);
            assertEquals(QuickVoiceActivity.VOICE, intent.getStringExtra(QuickVoiceActivity.MODE));
            assertTrue(intent.getBooleanExtra(QuickVoiceActivity.SWITCH, false));
            assertFalse(store.voiceControlActive);
        } finally { VoiceControlService.plays = plays; service.onDestroy(); }
    }

    private static void VoiceSteps_wait() throws Exception {
        for (int i = 0; i < 300 && VoiceControlService.lastTiming == null; i++) { Thread.sleep(10); idle(); }
        assertNotNull("the utterance ended", VoiceControlService.lastTiming);
        drained(VoiceControlService.current());
    }
    /**
     * The utterance is done with: the mode's line of work ran dry. The timing is set before what the words lead to (the
     * bubble's line, the hand-over, the phone job, the question), so a wait that ended at the timing lost the race on a slow
     * runner (CI, 0.4.754 and 0.4.755: four of these tests failed there and passed here). Waiting for the line of work while the
     * main looper turns (the decision may wait for it: FrontAgent.now) and then turning it a few more times closes it.
     */
    static void drained(VoiceControlService service) throws Exception {
        if (service == null) { idle(); return; }
        java.util.concurrent.ExecutorService work = ReflectionHelpers.getField(service, "work");
        java.util.concurrent.Future<?> done;
        try { done = work.submit(() -> {}); } catch (java.util.concurrent.RejectedExecutionException closed) { idle(); return; }
        for (int i = 0; i < 600 && !done.isDone(); i++) { Thread.sleep(5); idle(); }
        for (int i = 0; i < 3; i++) { Thread.sleep(5); idle(); }
    }

    /**
     * 준's screenshot: "✓ 홈 화면으로 갈까요? ‘응 해 줘’ 하면 할게요 · 디시전" over YouTube Music's queue ("이거 안 뜨게 해줘, 쓸데없는
     * 경우에 물어봐"). 디시전's go_home for words that are not an order: while a song plays, dropped with no question; with
     * nothing playing, words that name it ("홈 화면") are done at once; words that name nothing are dropped. Never asked.
     */
    /**
     * 2026-12-06 11:32~11:34 기록 (준: "응 해줘가 안 뜨게 해줘"): "유튜브 꺼져." over a video was 디시전's close_app with no app and
     * asked "지금 앱을 닫을까요? ‘응 해 줘’ 하면 할게요"; "백원자 채널 가죠." was ignored. Now the app said is closed with no question,
     * and a channel said is opened in YouTube with no AI.
     */
    @Test public void aCloseSaidIsNotAskedAndAChannelIsOpened() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        GroqWork.Net realNet = GroqWork.net; List<String> llm = new ArrayList<>(), decided = new ArrayList<>(), searched = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.function.Function<String, List<dev.jun.gyeot.core.MyTube.Channel>> realSearch = BuddyActs.channelSearch;
        BuddyActs.channelSearch = name -> { searched.add(name); return List.of(new dev.jun.gyeot.core.MyTube.Channel("UCabcdefghijklmnopqrstuv", "백원자", "/@baekwonja", "@baekwonja", "", "")); };
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            String[] choice = {"close_app"};
            VoiceControlService.decisions = (key, cancel) -> body -> { decided.add(choice[0]); return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice[0]).put("confidence", 0.87))); };
            VoiceControlService.plays = context -> true;
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "유튜브 꺼져."));
            VoiceSteps_wait();
            assertFalse("not asked · " + store.status, service.asking() || store.status.contains("닫을까요"));
            assertTrue("the app said is the one closed · " + store.phoneLogText(), store.phoneLogText().contains("‘유튜브’"));
            decided.clear(); store.status = "";
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "백원자 채널 가죠."));
            VoiceSteps_wait();
            assertTrue("a channel is the phone's, no 디시전", decided.isEmpty());
            for (int i = 0; i < 50 && !store.phoneLogText().contains("유튜브 채널 ‘백원자’"); i++) { Thread.sleep(20); org.robolectric.shadows.ShadowLooper.idleMainLooper(); }
            assertEquals("looked for in YouTube by the name said", List.of("백원자"), searched);
            assertTrue("opened · " + store.phoneLogText(), store.phoneLogText().contains("유튜브 채널 ‘백원자’ → ‘백원자’"));
            assertFalse("not asked", service.asking());
            assertTrue("no LLM was asked", llm.isEmpty());
            // A place not saved: a geocoder that hangs (the network; 15 s seen) does not hold the words: past 1.5 s the map's search.
            BuddyActs.geocoder = (context, text) -> { try { Thread.sleep(10_000); } catch (InterruptedException stopped) {} return List.of(); };
            VoiceControlService.plays = context -> false; choice[0] = "navigate";
            long at = System.currentTimeMillis();
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "안내 종료하고 부산 정관 소두방공원으로 안내해 줘."));
            VoiceSteps_wait();
            assertTrue("not held by the geocoder: " + (System.currentTimeMillis() - at) + " ms", System.currentTimeMillis() - at < 2_900);
            assertTrue("the place said, without the words before it · " + store.phoneLogText(), store.phoneLogText().contains("길안내 ‘부산 정관 소두방공원’"));
            assertTrue("and why the map's search", store.phoneLogText().contains("지도 위치가 1.5초 안에 안 옴"));
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; VoiceControlService.plays = realPlays; GroqWork.net = realNet;
            BuddyActs.channelSearch = realSearch; BuddyActs.geocoder = PlaceLocator::geocode; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }
    /**
     * 2026-12-09 09:19, Chrome in front, 폰 조작 off: "크롬 브라우저 새 탭 열어줘." found ‘새 탭’ (폰 조작 switched on for the find),
     * then "‘새 탭’ 못 눌렀어요 · 폰 조작이 중지되어 이전 요청을 취소했어요": the find's switch-off, posted when it was done, ran under
     * the press right after, which had seen 폰 조작 still on and held nothing. Now the find holds it through the press, and it goes
     * off after; 폰 조작 that 준 switched on stays on.
     */
    @Test public void aButtonFoundIsPressedWithPhoneControlHeldBetween() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        PhoneService.gate.stop();
        try {
            for (boolean onBefore : new boolean[]{false, true}) {
                android.view.accessibility.AccessibilityNodeInfo newTab = chromeNode("android.widget.ImageButton", null, "새 탭", new Rect(860, 90, 960, 190), true, false);
                android.view.accessibility.AccessibilityNodeInfo root = chromeNode("android.widget.FrameLayout", null, null, new Rect(0, 0, 1080, 2340), false, false);
                for (android.view.accessibility.AccessibilityNodeInfo kid : new android.view.accessibility.AccessibilityNodeInfo[]{
                        chromeNode("android.widget.EditText", "google.com", null, new Rect(40, 90, 840, 190), true, true), newTab,
                        chromeNode("android.widget.ImageButton", null, "옵션 더보기", new Rect(980, 90, 1060, 190), true, false),
                        chromeNode("android.view.View", "Google", null, new Rect(0, 400, 1080, 900), false, false)})
                    ((org.robolectric.shadows.ShadowAccessibilityNodeInfo) shadowOf(root)).addChild(kid);
                android.view.accessibility.AccessibilityNodeInfo.class.getMethod("setSealed", boolean.class).invoke(root, true);
                ((org.robolectric.shadows.ShadowAccessibilityService) shadowOf(phone)).setRootInActiveWindow(root);
                if (onBefore) { PhoneService.gate.arm(); idle(); }
                // The press waits for the screen after it (PhoneService's delayed reads): the main clock goes on as the phone's would.
                VoiceControlService.lastTiming = null;
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, onBefore ? "그럼 문화우저에서 세탭 열어줘." : "크롬 브라우저 새 탭 열어줘."));
                for (int i = 0; i < 200 && VoiceControlService.lastTiming == null; i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); }
                for (int i = 0; i < 10; i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); }
                String log = store.phoneLogText();
                assertTrue("‘새 탭’ was pressed (" + (onBefore ? "폰 조작 on" : "off") + ") · " + log,
                    ((org.robolectric.shadows.ShadowAccessibilityNodeInfo) shadowOf(newTab)).getPerformedActions().contains(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK));
                assertFalse("not cancelled under the press · " + log, log.contains("‘새 탭’ 못 눌렀어요") || store.status.contains("못 눌렀어요"));
                assertTrue("said as done: " + store.status, store.status.contains("‘새 탭’ 눌렀어요"));
                assertEquals("no press holds 폰 조작 now", 0, VoiceControlService.ONE_PRESS.holds());
                if (onBefore) assertTrue("준's own 폰 조작 stays on", PhoneService.gate.armed());
                else assertFalse("switched on for the press, off after it", PhoneService.gate.armed());
                PhoneService.gate.stop(); idle();
            }
        } finally { PhoneService.gate.stop(); service.onDestroy(); phoneService(null); }
    }
    @Test public void dictationCorrectionsRequireTheWholeChromeTabCommand() {
        assertTrue(dev.jun.gyeot.core.VoiceWords.chromeNewTab("그럼 문화우저에서 세탭 열어줘."));
        assertTrue(dev.jun.gyeot.core.VoiceWords.chromeNewTab("크롬에서 새 탭을 열어 주세요"));
        for (String words : List.of("그럼 열어줘.", "삼성 인터넷에서 새 탭 열어줘", "크롬에서 새 탭 열지 마", "크롬에서 세 개 탭을 열어줘", "세탭 가격 검색해 줘"))
            assertFalse(words,dev.jun.gyeot.core.VoiceWords.chromeNewTab(words));
    }
    private static android.view.accessibility.AccessibilityNodeInfo chromeNode(String cls, String text, String desc, Rect box, boolean clickable, boolean editable) {
        android.view.accessibility.AccessibilityNodeInfo n = android.view.accessibility.AccessibilityNodeInfo.obtain();
        n.setPackageName("com.android.chrome"); n.setClassName(cls); n.setBoundsInScreen(box); n.setVisibleToUser(true); n.setEnabled(true);
        n.setClickable(clickable); n.setEditable(editable);
        if (text != null) n.setText(text);
        if (desc != null) n.setContentDescription(desc);
        return n;
    }
    /**
     * 화면 캡처 by voice (준, 2026-12-10: "음성조작으로 화면 캡쳐 할 수 있게해줘"): "화면 캡처해 줘" over a song too is the phone's own
     * screenshot at once (no 디시전, no AI), pressed while the voice's bubble is veiled and shown again after, and said as saved
     * once the picture is in the Screenshots folder; without 폰 조작 it says how. "캡처해서 분석해 줘" is not a screenshot.
     */
    @Test public void aScreenshotIsTakenWithTheBubbleOutOfIt() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>(); List<String> keys = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears);
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        GroqWork.Net realNet = GroqWork.net; List<String> llm = java.util.Collections.synchronizedList(new ArrayList<>());
        java.io.File folder = new java.io.File(app.getCacheDir(), "Screenshots"); folder.mkdirs();
        boolean[] veiledAtPress = {false};
        PhoneService.keys = key -> {
            keys.add(key); veiledAtPress[0] = RecordControl.veiled();
            try { java.nio.file.Files.write(new java.io.File(folder, "Screenshot_20261210-120000_Chrome.jpg").toPath(), new byte[]{1, 2, 3}); } catch (java.io.IOException e) { throw new RuntimeException(e); }
            return true;
        };
        ScreenShot.folders = List.of(folder);
        try {
            VoiceControlService.plays = context -> true;
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "화면 캡처해 줘"));
            for (int i = 0; i < 400 && VoiceControlService.lastTiming == null; i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(40)); }
            assertNotNull("the utterance ended · " + store.phoneLogText(), VoiceControlService.lastTiming);
            drained(VoiceControlService.current());
            assertEquals("the phone's screenshot, once · " + store.phoneLogText(), List.of("screenshot"), keys);
            assertTrue("the bubble and the model button out of the picture", veiledAtPress[0]);
            assertTrue("no AI for it", llm.isEmpty());
            assertTrue("said as saved: " + store.status, store.status.contains("캡처") && store.status.contains("저장"));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("✓ 화면 캡처 · Screenshots/Screenshot_20261210-120000_Chrome.jpg"));
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(RecordControl.SHOT_HOLD_MS + 200));
            assertFalse("shown again after", RecordControl.veiled());
            // A capture to do something with is not a screenshot by itself.
            assertNull(dev.jun.gyeot.core.VoiceWords.key("캡처해서 분석해 줘"));
            // Without 폰 조작 it says how, and presses nothing.
            keys.clear(); PhoneService.keys = null;
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "스크린샷 찍어 줘"));
            for (int i = 0; i < 400 && VoiceControlService.lastTiming == null; i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(40)); }
            drained(VoiceControlService.current());
            assertTrue("says how: " + store.status, store.status.contains("폰 조작"));
            assertFalse(RecordControl.veiled());
        } finally {
            VoiceControlService.plays = realPlays; GroqWork.net = realNet; PhoneService.keys = null; ScreenShot.folders = null; service.onDestroy();
        }
    }
    @Test public void aKeyIsNeverAskedAbout() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>(); List<String> keys = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays; boolean[] music = {true};
        GroqWork.Net realNet = GroqWork.net; List<String> llm = new ArrayList<>(); String[] choice = {"go_home"};
        PhoneService.keys = key -> { keys.add(key); return true; };
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice[0]).put("confidence", 0.9)));
            VoiceControlService.plays = context -> music[0];
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            for (String w : new String[]{"홈 화면", "집에 가고 싶어", "그대 곁으로"}) {
                VoiceControlService.stages.clear();
                VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, w));
                VoiceSteps_wait();
                assertTrue("not pressed over the song: " + w, keys.isEmpty());
                assertFalse("not asked: " + w + " → " + store.status, service.asking() || store.status.contains("갈까요"));
                assertFalse("nothing done: " + w, VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            }
            // A quiet car: the name is 준's, done at once; words that name nothing are still dropped.
            music[0] = false;
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "집에 가고 싶어"));
            VoiceSteps_wait();
            assertTrue("no name, no order: dropped", keys.isEmpty());
            assertFalse(service.asking());
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "홈 화면"));
            VoiceSteps_wait();
            assertEquals("named in a quiet car: pressed, not asked · " + store.phoneLogText(), List.of("home"), keys);
            assertFalse(service.asking());
            // The direction the same way: "세로 화면" pressed nothing over a video before asking; now it turns in a quiet car.
            keys.clear(); choice[0] = "rotate_portrait"; music[0] = true;
            VoiceControlService.lastTiming = null; ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "세로 화면"));
            VoiceSteps_wait();
            assertFalse("a video's ‘세로 화면’: not asked", service.asking() || store.status.contains("돌릴까요"));
            assertTrue("no LLM was asked", llm.isEmpty());
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; VoiceControlService.plays = realPlays; GroqWork.net = realNet;
            PhoneService.keys = null; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /**
     * 맡기기 (준's drive, 2026-12-04 22:12: "트레이딩뷰의 실스크 차트 분석해 줘." was ignored twice and nothing was said; 준: "트레이딩뷰
     * mcp로 laes 데이터 받아서 분석하던지 Ai브라우저로 트뷰를 열어서 분석하던지 한 뒤 요약해서 브리핑 해줘야하는데"). 디시전's ask_ai
     * hands the words to the main chat (a fake one here) with the note for the ear; it is said at once that it was taken, the
     * answer is read aloud as a briefing with no Markdown, a bare "그만" stops it, a failure is said aloud, and a lyric's
     * question on music is not handed over. A fake Decisions client, a fake main chat, Robolectric's voice engine.
     */
    /**
     * 2026-12-05 12:43~12:45 폰 기록: "홈 홈으로 가 줘. 홈 화면" over YouTube Music was go_home 98% and dropped; TradingView in front,
     * "와치리스트 켜 줘, 트레이딩뷰에서" was ask_ai and handed to the main chat (four times, said four ways), and nothing on the screen
     * moved. Now the order with a name after it is done, an order on the screen in front is a phone job there, a question still
     * goes to the main chat, the same question again is not handed over twice, the home screen in front keeps the old way, and an
     * order naming an installed app is a phone job on it from the home screen too (준's screenshot of the main chat's answers).
     */
    @Test public void anOrderOnTheScreenIsAPhoneJobThere() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>(); List<String> keys = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        String tradingView = "com.tradingview.tradingviewapp", launcher = "com.sec.android.app.launcher";
        android.content.pm.PackageInfo info = new android.content.pm.PackageInfo(); info.packageName = tradingView; info.applicationInfo = new android.content.pm.ApplicationInfo();
        info.applicationInfo.packageName = tradingView; info.applicationInfo.nonLocalizedLabel = "TradingView";
        shadowOf(app.getPackageManager()).installPackage(info);
        android.content.ComponentName home = new android.content.ComponentName(launcher, launcher + ".Home");
        shadowOf(app.getPackageManager()).addActivityIfNotPresent(home);
        android.content.IntentFilter homeFilter = new android.content.IntentFilter(Intent.ACTION_MAIN); homeFilter.addCategory(Intent.CATEGORY_HOME); homeFilter.addCategory(Intent.CATEGORY_DEFAULT);
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(home, homeFilter);
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays; boolean[] music = {true};
        VoiceControlService.Briefs realBriefs = VoiceControlService.briefs; BuddyHands.Engines realEngines = BuddyHands.engines;
        GroqWork.Net realNet = GroqWork.net; List<String> llm = new ArrayList<>(); String[] choice = {"go_home"}; double[] sure = {0.98};
        String[] front = {tradingView};
        List<String> handed = java.util.Collections.synchronizedList(new ArrayList<>()), jobs = java.util.Collections.synchronizedList(new ArrayList<>());
        PhoneService.keys = key -> { keys.add(key); return true; };
        PhoneService.fronts = () -> front[0];
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = k -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice[0]).put("confidence", sure[0])));
            VoiceControlService.plays = context -> music[0];
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            VoiceControlService.briefs = new VoiceControlService.Briefs() {
                @Override public long ask(AppStore s, String words, String note, MainChatEngine.Listener listener) { handed.add(words); return 70 + handed.size(); }
                @Override public org.json.JSONObject reply(AppStore s, long id) { return null; }
            };
            BuddyHands.engines = new BuddyHands.Engines() {
                @Override public void phone(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String app1, String heard) { jobs.add(app1 + " | " + request); }
                @Override public void web(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String url, String heard) {}
                @Override public void work(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String heard) {}
                @Override public org.json.JSONObject schedule(android.content.Context c, org.json.JSONObject input) { return input; }
                @Override public void research(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String title, String question) {}
            };
            // The order, then a name heard after it, over YouTube Music: home pressed, not asked.
            hear(service, "홈 홈으로 가 줘. 홈 화면");
            assertEquals("pressed · " + store.phoneLogText(), List.of("home"), keys);
            assertFalse(service.asking());
            // A name alone over the song is still dropped.
            keys.clear(); hear(service, "홈 화면");
            assertTrue("a name alone over music: dropped", keys.isEmpty());
            // TradingView in front, quiet car: the order on its screen is a phone job there, not a hand-over.
            music[0] = false; choice[0] = "ask_ai"; sure[0] = 0.79;
            hear(service, "와치리스트 켜 줘, 트레이딩뷰에서.");
            for (int i = 0; i < 200 && jobs.isEmpty(); i++) { Thread.sleep(10); idle(); }
            assertEquals("a phone job on TradingView · " + store.phoneLogText(), List.of("TradingView | 와치리스트 켜 줘, 트레이딩뷰에서."), jobs);
            assertTrue("not handed to the main chat: " + handed, handed.isEmpty());
            // 0.4.798: a screen order goes there at once, before any judge or model (no 디시전 ask_ai to turn back).
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("화면 조작이라 AI 없이 폰 작업으로 · TradingView"));
            assertFalse("not asked", service.asking());
            dev.jun.gyeot.core.BuddyJobs.clear();
            // 2026-12-06 05:37 (준: "일봉으로 바꿔줘를 일본으로 바꿔줘;;;"): "일봉으로 바꿔줘" written "일본어로 바꿔줘." with
            // TradingView in front is the chart's daily candle, and the job is told it as the chart writes it.
            hear(service, "일본어로 바꿔줘.");
            for (int i = 0; i < 200 && jobs.size() < 2; i++) { Thread.sleep(10); idle(); }
            assertEquals("one more job · " + store.phoneLogText(), 2, jobs.size());
            assertTrue(jobs.get(1), jobs.get(1).startsWith("TradingView | 일봉으로 바꿔줘. · 차트의 봉(캔들) 간격을 1일(1D)로"));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("차트 앱(TradingView)이라 ‘일본어로 바꿔줘.’ → ‘일봉으로 바꿔줘.’로 읽음"));
            assertTrue("not handed to the main chat: " + handed, handed.isEmpty());
            jobs.remove(1); // the counts below are of the jobs before this one
            dev.jun.gyeot.core.BuddyJobs.clear();
            // A question still goes to the main chat, once; the same asked again while it is answered is not handed over twice.
            hear(service, "트레이딩뷰의 실스크 차트 분석해 줘.");
            assertEquals(List.of("트레이딩뷰의 실스크 차트 분석해 줘."), handed);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3)); idle();
            hear(service, "트레이딩뷰 실스크 차트 분석해 줘");
            assertEquals("not handed over twice · " + store.phoneLogText(), 1, handed.size());
            assertEquals(dev.jun.gyeot.core.VoiceBrief.ALREADY, store.status);
            // The home screen in front: an order still never goes to the main chat (준, 2026-12-06: "퍼레 대화창으로 넘어가는거
            // 없애줘"): a phone job, with no app named.
            front[0] = launcher;
            hear(service, "왓챠리스트 켜 줘.");
            for (int i = 0; i < 200 && jobs.size() < 2; i++) { Thread.sleep(10); idle(); }
            assertEquals("not handed over from the home screen · " + handed, 1, handed.size());
            assertEquals("a phone job · " + store.phoneLogText(), 2, jobs.size());
            assertTrue(jobs.get(1), jobs.get(1).endsWith("| 왓챠리스트 켜 줘."));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("명령이라 메인 대화 대신 폰 작업으로"));
            // 준's screenshot: from the home screen too, an order naming an installed app is a phone job on it (트레이딩뷰 →
            // TradingView by its alias), never the main chat opening the watchlist in its own browser tab.
            BuddyActs.installed = () -> List.of("TradingView", "네이버 지도", "YouTube Music");
            dev.jun.gyeot.core.BuddyJobs.clear();
            hear(service, "트레이딩뷰 와치리스트 열어 줘.");
            for (int i = 0; i < 200 && jobs.size() < 3; i++) { Thread.sleep(10); idle(); }
            assertEquals("a phone job on the app named · " + store.phoneLogText(), "TradingView | 트레이딩뷰 와치리스트 열어 줘.", jobs.get(jobs.size() - 1));
            assertEquals("not handed over · " + handed, 1, handed.size());
            dev.jun.gyeot.core.BuddyJobs.clear();
            hear(service, "트레이딩 뷰 와치 리스트 눌러 줘.");
            for (int i = 0; i < 200 && jobs.size() < 4; i++) { Thread.sleep(10); idle(); }
            assertEquals("said in two words · " + store.phoneLogText(), "TradingView | 트레이딩 뷰 와치 리스트 눌러 줘.", jobs.get(jobs.size() - 1));
            assertEquals("not handed over · " + handed, 1, handed.size());
            assertTrue("no LLM was asked", llm.isEmpty());
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; VoiceControlService.plays = realPlays; GroqWork.net = realNet;
            VoiceControlService.briefs = realBriefs; BuddyHands.engines = realEngines; PhoneService.keys = null; PhoneService.fronts = null; BuddyActs.installed = null;
            dev.jun.gyeot.core.BuddyJobs.clear(); service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /**
     * 2026-12-09 23:3x, 카톡 '응사마 오동혁' 방 (a friend's photo of a laptop listing, "이거 어때보여? 램 32기가 …"): the hand-over went
     * to the main chat with no picture, and its AI answered "응사마 오동혁 방의 질문과 이미지를 이 대화에서 볼 수 없어". Now the screen
     * goes along as a picture; asked to leave the answer, the main chat writes the message, it is asked about aloud, and a yes sends
     * it in the room open now (a phone job there); a screen the phone keeps (a bank app) is not taken and the AI is told why.
     */
    @Test public void aHandOverAboutTheScreenTakesItsPictureAndAsksBeforeSending() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        java.util.function.Supplier<PhoneService.Shot> realCamera = VoiceControlService.screenCamera;
        VoiceControlService.Briefs realBriefs = VoiceControlService.briefs; BuddyHands.Engines realEngines = BuddyHands.engines;
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        GroqWork.Net realNet = GroqWork.net; List<String> llm = new ArrayList<>();
        List<Object[]> handed = java.util.Collections.synchronizedList(new ArrayList<>());
        List<MainChatEngine.Listener> listeners = java.util.Collections.synchronizedList(new ArrayList<>());
        List<String> jobs = java.util.Collections.synchronizedList(new ArrayList<>());
        org.json.JSONObject[] reply = {null};
        android.graphics.Bitmap picture = android.graphics.Bitmap.createBitmap(40, 80, android.graphics.Bitmap.Config.ARGB_8888);
        java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream(); picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, jpeg);
        PhoneService.Shot[] shot = {new PhoneService.Shot(java.util.Base64.getEncoder().encodeToString(jpeg.toByteArray()), "com.kakao.talk", "")};
        int[] shots = {0};
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = k -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", "ask_ai").put("confidence", 0.9)));
            VoiceControlService.plays = context -> false;
            VoiceControlService.screenCamera = () -> { shots[0]++; return shot[0]; };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            VoiceControlService.briefs = new VoiceControlService.Briefs() {
                @Override public long ask(AppStore s, String words, String note, MainChatEngine.Listener listener) { return ask(s, words, null, note, listener); }
                @Override public long ask(AppStore s, String words, org.json.JSONArray files, String note, MainChatEngine.Listener listener) {
                    handed.add(new Object[]{words, files, note}); listeners.add(listener); return 90 + handed.size();
                }
                @Override public org.json.JSONObject reply(AppStore s, long id) { return reply[0]; }
            };
            BuddyHands.engines = new BuddyHands.Engines() {
                @Override public void phone(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String app1, String heard) { jobs.add(app1 + " | " + request + " | " + heard); }
                @Override public void web(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String url, String heard) {}
                @Override public void work(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String heard) {}
                @Override public org.json.JSONObject schedule(android.content.Context c, org.json.JSONObject input) { return input; }
                @Override public void research(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String title, String question) {}
            };
            hear(service, "오동혁 질문 분석해서 답변 남겨 줘");
            assertEquals("handed over once · " + store.phoneLogText(), 1, handed.size());
            assertEquals("the screen taken once", 1, shots[0]);
            assertEquals("the question is the words as heard", "오동혁 질문 분석해서 답변 남겨 줘", handed.get(0)[0]);
            org.json.JSONArray files = (org.json.JSONArray) handed.get(0)[1];
            assertNotNull("the screen goes along · " + store.phoneLogText(), files);
            assertEquals(1, files.length());
            org.json.JSONObject file = files.getJSONObject(0);
            assertEquals(WorkBook.IMAGE, file.optString("kind")); assertEquals("image/jpeg", file.optString("mime"));
            assertTrue("kept as the chat's own attachment", store.attachmentFile(file.optString("id")).isFile());
            assertEquals("the picture as it was taken", jpeg.size(), store.attachmentFile(file.optString("id")).length());
            String note = (String) handed.get(0)[2];
            assertTrue("the AI is told it is the screen: " + note, note.contains("picture of the phone's screen") && note.contains("do not say you cannot see"));
            assertTrue("and that its answer is the message to send: " + note, note.contains("message to send"));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("화면 사진을 붙여 맡김") && store.phoneLogText().contains("답장은 묻고 보냄"));
            assertTrue("no LLM was asked", llm.isEmpty());
            // The message comes: asked about, nothing sent yet.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3)); idle();
            reply[0] = new org.json.JSONObject().put("state", "done").put("text", "램 32기가에 1테라면 79만 원은 괜찮은 가격 같아. 배터리 상태만 확인해 봐!");
            Thread ender = new Thread(() -> listeners.get(0).ended()); ender.start(); ender.join();
            settle();
            assertTrue("asked before sending: " + store.status, store.status.contains("보낼까요?") && store.status.startsWith("‘램 32기가에"));
            assertTrue("waits for a yes", service.asking());
            assertTrue("nothing sent yet", jobs.isEmpty());
            say(service, "응 해 줘");
            settle();
            assertEquals("a yes sends it, in the room open now · " + store.phoneLogText(), 1, jobs.size());
            assertTrue(jobs.get(0), jobs.get(0).contains("지금 열린 방에서만") && jobs.get(0).contains("보낼 글: 램 32기가에 1테라면 79만 원은 괜찮은 가격 같아. 배터리 상태만 확인해 봐!"));
            // Asked only for an answer: no message to send, the briefing is said.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(8)); idle();
            hear(service, "이 노트북 어때 보여?");
            assertEquals(2, handed.size());
            assertNotNull("the screen again", handed.get(1)[1]);
            assertFalse("no message to send asked", ((String) handed.get(1)[2]).contains("message to send"));
            reply[0] = new org.json.JSONObject().put("state", "done").put("text", "16인치에 32기가면 2년 쓴 것치고 괜찮아요.");
            Thread second = new Thread(() -> listeners.get(1).ended()); second.start(); second.join();
            settle();
            assertFalse("not asked to send", service.asking());
            assertTrue("the briefing shown: " + store.status, store.status.startsWith("16인치에 32기가면"));
            // A screen the phone keeps (a bank app): no picture, and the AI says it could not see it and why.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(8)); idle();
            shot[0] = PhoneService.Shot.none("은행 앱이라 찍지 않아요");
            hear(service, "이 사진 분석해 줘");
            assertEquals(3, handed.size());
            assertNull("no picture", handed.get(2)[1]);
            assertTrue("told why: " + handed.get(2)[2], ((String) handed.get(2)[2]).contains("could not be attached") && ((String) handed.get(2)[2]).contains("은행 앱이라 찍지 않아요"));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("화면을 가리키는 말인데 사진을 못 붙임 · 은행 앱이라 찍지 않아요"));
            // Words that point at nothing on the screen take no picture.
            int before = shots[0];
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(8)); idle();
            hear(service, "엔비디아 주가 알아봐 줘");
            assertEquals(4, handed.size());
            assertEquals("no screen taken", before, shots[0]);
            assertNull(handed.get(3)[1]);
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; VoiceControlService.plays = realPlays; VoiceControlService.screenCamera = realCamera;
            VoiceControlService.briefs = realBriefs; BuddyHands.engines = realEngines; GroqWork.net = realNet; service.onDestroy();
            // The send's phone job never ends in a fake engine: it must not hold the next test's jobs in line.
            for (dev.jun.gyeot.core.BuddyJobs.Job j : dev.jun.gyeot.core.BuddyJobs.running()) dev.jun.gyeot.core.BuddyJobs.stop(j.id);
            dev.jun.gyeot.core.BuddyJobs.clear();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    @Test public void aRequestNoToolDoesIsHandedOverAndBriefedAloud() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays; boolean[] music = {false};
        VoiceControlService.Briefs realBriefs = VoiceControlService.briefs;
        GroqWork.Net realNet = GroqWork.net; List<String> llm = new ArrayList<>();
        List<String[]> handed = java.util.Collections.synchronizedList(new ArrayList<>());
        List<MainChatEngine.Listener> listeners = java.util.Collections.synchronizedList(new ArrayList<>());
        org.json.JSONObject[] reply = {null}; RuntimeException[] refuse = {null};
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = k -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", "ask_ai").put("confidence", 0.88)));
            VoiceControlService.plays = context -> music[0];
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            VoiceControlService.briefs = new VoiceControlService.Briefs() {
                @Override public long ask(AppStore s, String words, String note, MainChatEngine.Listener listener) {
                    if (refuse[0] != null) throw refuse[0];
                    handed.add(new String[]{words, note}); listeners.add(listener); return 41 + handed.size();
                }
                @Override public org.json.JSONObject reply(AppStore s, long id) { return reply[0]; }
            };
            hear(service, "트레이딩뷰의 실스크 차트 분석해 줘.");
            assertEquals("handed over once · " + store.phoneLogText(), 1, handed.size());
            assertEquals("the question is the words as heard", "트레이딩뷰의 실스크 차트 분석해 줘.", handed.get(0)[0]);
            assertTrue("the note for the ear: " + handed.get(0)[1], handed.get(0)[1].contains("SEALSQ") && handed.get(0)[1].contains("read aloud") && handed.get(0)[1].contains("TradingView"));
            assertTrue("no LLM was asked", llm.isEmpty());
            assertTrue("shown at once that it was taken: " + store.status, store.status.endsWith(dev.jun.gyeot.core.VoiceBrief.LATER));
            // 준: "너무 말이 많아", "필요없는 말을 자꾸 해서 귀가 아퍼": the taking is in the bubble only; the answer is what is said.
            android.speech.tts.TextToSpeech early = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertTrue("the taking not said aloud", early == null || shadowOf(early).getLastSpokenText() == null);
            assertFalse(store.phoneLogText(), store.phoneLogText().contains("답을 소리로"));
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5)); idle();
            // The answer comes (on the main chat's own thread): read aloud as a briefing, the whole stays in 메인 대화.
            reply[0] = new org.json.JSONObject().put("state", "done").put("text", "## 결론\n**SEALSQ(LAES)**는 20일선 위에서 **12%** 올랐어요. [TradingView](https://www.tradingview.com/symbols/NASDAQ-LAES/)\n\n- 거래량은 평소의 3배예요.\n- 저항은 5.2달러예요.");
            Thread ender = new Thread(() -> listeners.get(0).ended()); ender.start(); ender.join();
            settle();
            android.speech.tts.TextToSpeech voice = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertNotNull("the briefing is said aloud", voice);
            shadowOf(voice).getOnInitListener().onInit(android.speech.tts.TextToSpeech.SUCCESS); idle();
            String briefing = shadowOf(voice).getLastSpokenText();
            assertTrue("the briefing read aloud: " + briefing, briefing.contains("12%") && briefing.contains("5.2달러") && briefing.contains("SEALSQ"));
            assertFalse("no Markdown or link read: " + briefing, briefing.contains("#") || briefing.contains("**") || briefing.contains("http"));
            assertTrue("its start in the bubble: " + store.status, store.status.startsWith("결론") || store.status.contains("SEALSQ"));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("브리핑을 소리로"));
            assertFalse("nothing added after it: " + briefing, briefing.contains("메인 대화"));
            // While it is read, a bare 그만 stops it at once; the briefing's own words heard back do not.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1)); idle();
            shadowOf(voice).getUtteranceProgressListener().onStart("voice-control-brief-99"); idle();
            say(service, "거래량은 평소의 3배예요");
            assertTrue("its own voice: hushed", ReflectionHelpers.<Boolean>getField(service, "briefing"));
            say(service, "그만");
            assertFalse("그만 stops it", ReflectionHelpers.<Boolean>getField(service, "briefing"));
            assertTrue(store.status, store.status.startsWith("멈췄어요"));
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("브리핑 멈춤"));
            // The main chat cannot take it: why, aloud.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(2)); idle();
            refuse[0] = new IllegalStateException("메인 대화에서 사용할 AI를 먼저 연결해 주세요.");
            hear(service, "나스닥 뉴스 브리핑해 줘");
            settle();
            assertEquals("알아보지 못했어요 · 메인 대화에서 사용할 AI를 먼저 연결해 주세요.", store.status);
            assertEquals("said aloud too", "알아보지 못했어요. 메인 대화에서 사용할 AI를 먼저 연결해 주세요.", shadowOf(voice).getLastSpokenText());
            // Off a drive (no guidance, unlocked), the same failure stays in the bubble, silent (준: "음성조작 모드에서 음성으로
            // 답하는게 너무 잦아").
            VoiceControlService.mustHear = VoiceControlService.MUST_HEAR;
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(61)); idle();
            String spokenBefore = shadowOf(voice).getLastSpokenText(); int lines = store.phoneLogText().split("답을 소리로", -1).length;
            hear(service, "코스피 뉴스 브리핑해 줘");
            settle();
            assertTrue(store.status, store.status.startsWith("알아보지 못했어요"));
            assertEquals("not said aloud off a drive", spokenBefore, shadowOf(voice).getLastSpokenText());
            assertEquals("no line said · " + store.phoneLogText(), lines, store.phoneLogText().split("답을 소리로", -1).length);
            VoiceControlService.mustHear = s -> true;
            // A reply that failed: why, aloud.
            refuse[0] = null; org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(8)); idle();
            hear(service, "엔비디아 주가 알아봐 줘");
            assertEquals(2, handed.size());
            reply[0] = new org.json.JSONObject().put("state", "failed").put("text", "Groq 한도에 걸렸어요");
            Thread second = new Thread(() -> listeners.get(1).ended()); second.start(); second.join();
            settle();
            assertEquals("알아보지 못했어요 · Groq 한도에 걸렸어요", store.status);
            // On music, a lyric's question is not handed over (Decision may pick ask_ai for it): nothing is said.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(8)); idle();
            music[0] = true; String before = shadowOf(voice).getLastSpokenText();
            say(service, "말해 줘 너의 마음을");
            settle();
            assertEquals("a lyric on music is not handed over", 2, handed.size());
            assertEquals("and nothing is said", before, shadowOf(voice).getLastSpokenText());
            // Work named on music goes.
            hear(service, "비트코인 시세 알려 줘");
            assertEquals("work named goes on music", 3, handed.size());
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; VoiceControlService.plays = realPlays;
            VoiceControlService.briefs = realBriefs; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /**
     * 준 2026-12-05 저녁: "Ai브라우저 화면을 띄운상태인데 음성조작으로 브라우저 자유자재 조작이 안돼" ("현재 화면에 보이는 브라우저에서 탭을
     * 하나 새로 띄워 줘" went to the main chat: "지금 보이는 브라우저에 새 탭을 직접 띄울 수는 없어요"), "모든 기능이 에이전트가 사용하기
     * 쉽게 …", and "퍼레화면에 이게 안뜨게 해줘" ('아직 알아보는 중이에요 · 끝나면 말씀드릴게요' over the main chat). A fake screen in
     * front (FrontAgent.pretend) and a fake 디시전: the AI 브라우저's short orders are done there with no AI, the rest goes to its AI
     * (never the main chat), 멈춰 stops it, one it cannot take is said; with the main chat in front a hand-over lays no bubble over it.
     */
    @Test public void aScreenWithItsOwnAiInFrontTakesTheWords() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        VoiceControlService.Briefs realBriefs = VoiceControlService.briefs;
        GroqWork.Net realNet = GroqWork.net;
        List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>()), handed = java.util.Collections.synchronizedList(new ArrayList<>());
        List<String> taken = java.util.Collections.synchronizedList(new ArrayList<>()), quick = java.util.Collections.synchronizedList(new ArrayList<>());
        String[] choice = {"ask_ai"}; boolean[] busy = {false}, stopped = {false}, refuse = {false};
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = k -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> { asked.add(body.toString()); return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice[0]).put("confidence", 0.9))); };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { throw new IllegalStateException("no LLM here"); };
            VoiceControlService.briefs = new VoiceControlService.Briefs() {
                @Override public long ask(AppStore s, String words, String note, MainChatEngine.Listener listener) { handed.add(words); return 70 + handed.size(); }
                @Override public org.json.JSONObject reply(AppStore s, long id) { return null; }
            };
            FrontAgent.pretend = new FrontAgent.Entry(null, "AI 브라우저", null, false, true, words -> { if (refuse[0]) return false; taken.add(words); return true; },
                words -> { if (dev.jun.gyeot.core.BrowserSpoken.of(words) == null) return false; quick.add(words); return true; }, () -> busy[0], () -> stopped[0] = true);
            // The browser's own orders: at once, no AI.
            hear(service, "현재 화면에 보이는 브라우저에서 탭을 하나 새로 띄워 줘.");
            hear(service, "아래로 내려 줘");
            assertEquals("done by the browser itself · " + store.phoneLogText(), List.of("현재 화면에 보이는 브라우저에서 탭을 하나 새로 띄워 줘.", "아래로 내려 줘"), quick);
            assertTrue("no 디시전 asked for them", asked.isEmpty());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("AI 브라우저에서 바로 함"));
            // A site, a page's button, anything else: the browser's AI, on the tab shown, never the main chat.
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3)); idle();
            hear(service, "AI 타임스 사이트 들어가 줘");
            hear(service, "AI 브라우저에서 탭 하나 새로 띄우고 AI 타임스 사이트 들어가 줘.");
            choice[0] = "phone_job";
            hear(service, "로그인 버튼 눌러 줘");
            assertTrue("디시전 heard the browser in front: " + asked, !asked.isEmpty() && asked.get(asked.size() - 1).contains("screen in front (AI 브라우저)"));
            assertEquals("all three to the browser's AI · " + store.phoneLogText(), List.of("AI 타임스 사이트 들어가 줘", "AI 브라우저에서 탭 하나 새로 띄우고 AI 타임스 사이트 들어가 줘.", "로그인 버튼 눌러 줘"), taken);
            assertTrue("none to the main chat: " + handed, handed.isEmpty());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("앞 화면(AI 브라우저)의 AI에게 보냄"));
            // 멈춰 stops its AI while it works, with no AI asked.
            busy[0] = true; int before = asked.size();
            hear(service, "멈춰");
            assertTrue("its AI stopped", stopped[0]); assertEquals(before, asked.size());
            assertTrue(store.status, store.status.contains("멈췄어요"));
            // A screen that cannot take it: said, aloud as any failure.
            busy[0] = false; refuse[0] = true; choice[0] = "ask_ai";
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3)); idle();
            hear(service, "이 기사 요약해 줘");
            assertEquals("AI 브라우저에 보내지 못했어요 · 화면에서 직접 보내 주세요", store.status);
            // With the main chat in front the hand-over goes there as before, and its lines lie over nothing.
            FrontAgent.pretend = new FrontAgent.Entry(null, "메인 대화", null, true, false, words -> true, null, null, null);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3)); idle();
            String status = store.status;
            hear(service, "나스닥 뉴스 알려 줘");
            assertEquals("handed to the main chat", List.of("나스닥 뉴스 알려 줘"), handed);
            assertEquals("no bubble line over the main chat", status, store.status);
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("(메인 대화가 앞이라 말풍선 없이)"));
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(dev.jun.gyeot.core.VoiceBrief.STILL_MS + 1000)); settle();
            assertEquals("nor its '아직 알아보는 중'", status, store.status);
            // With nothing of the app in front, the hand-over's line shows as before.
            FrontAgent.pretend = null;
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3)); idle();
            hear(service, "비트코인 시세 알려 줘");
            assertTrue("shown with no screen of ours in front: " + store.status, store.status.endsWith(dev.jun.gyeot.core.VoiceBrief.LATER));
        } finally {
            FrontAgent.pretend = null;
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient;
            VoiceControlService.briefs = realBriefs; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /** Gemini 디시전 as the judge: one Decisions request over the phone's options (a fake client here, never Gemini), no LLM. */
    @Test public void decisionJudgesWithoutAnLlm() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        GroqWork.Net realNet = GroqWork.net;
        List<org.json.JSONObject> asked = new ArrayList<>(); List<String> llm = new ArrayList<>();
        double[] confidence = {0.92}, order = {0};
        java.util.function.Supplier<String> realCamera = dev.jun.gyeot.core.DecisionPicture.camera;
        try {
            assertTrue(store.ready(WorkBook.GEMINI));
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            // The screen in front as a picture (core/DecisionPicture): a fake camera's JPEG goes with the words.
            dev.jun.gyeot.core.DecisionPicture.camera = () -> "QUJD";
            VoiceControlService.decisions = (key, cancel) -> body -> {
                asked.add(body);
                org.json.JSONObject answers = new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", "navigate").put("confidence", confidence[0]));
                if (order[0] > 0) answers.put("heard", new org.json.JSONObject().put("choice", "order").put("confidence", order[0]));
                return new org.json.JSONObject().put("answers", answers);
            };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertEquals("one Decisions request", 1, asked.size());
            assertEquals(dev.jun.gyeot.core.DecisionPhone.MODEL, asked.get(0).optString("model"));
            org.json.JSONObject criteria = asked.get(0).getJSONObject("questions").getJSONObject("next").getJSONObject("criteria");
            assertTrue("ignore is a choice", criteria.has("ignore"));
            assertTrue("the place cut from the words", criteria.optString("navigate").contains("강남역"));
            assertFalse("nothing the words do not give", criteria.has("call") || criteria.has("message"));
            assertTrue("the heard question is asked too", asked.get(0).getJSONObject("questions").getJSONObject("heard").getJSONObject("criteria").has("order"));
            assertEquals("the picture went with the words", java.util.List.of("QUJD"), dev.jun.gyeot.core.DecisionPicture.pictures(asked.get(0)));
            assertTrue("the log says so · " + store.phoneLogText(), store.phoneLogText().contains("· 화면 그림"));
            assertTrue("no LLM was asked", llm.isEmpty());
            assertEquals("디시전", VoiceControlService.lastTiming.how);
            assertTrue("생각 중 shown", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.THINKING));
            assertTrue("then it acted", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            // Unsure: nothing is done.
            confidence[0] = 0.3; VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertFalse("unsure: nothing done", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            // 45% for the place, but heard says an order for sure: done (two choices may share what was said), no LLM.
            confidence[0] = 0.45; order[0] = 0.9; VoiceControlService.lastTiming = null; VoiceControlService.stages.clear(); llm.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertTrue("an order for sure takes 45%", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertTrue("no LLM for it", llm.isEmpty());
            assertTrue("the log names both · " + store.phoneLogText(), store.phoneLogText().contains("navigate 45% · 명령 90%"));
        } finally {
            dev.jun.gyeot.core.DecisionPicture.camera = realCamera;
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /**
     * GPT 디시전 (준: "디시전 모델 선택에 gemini에 openai 것도 추가해줘"): chosen in ChatGPT's list, the words go to one OpenAI Decisions
     * request (gpt-6-luna, the same options as choices of value and description; a fake client here that converts as GptDecisions
     * does, never OpenAI) and the answer is done with no LLM; Gemini's client is never asked. A refusal is unsure: the free AI
     * (Groq here) takes the words. The key deleted: the free AI judges and the log says where to put one.
     */
    @Test public void gptDecisionJudgesWithoutAnLlm() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        // GPT 디시전 is OpenAI API's (the API key's AI, apart from the ChatGPT sign-in).
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.gptDecisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.gptDecisions, realGemini = VoiceControlService.decisions;
        GroqWork.Net realNet = GroqWork.net;
        List<org.json.JSONObject> asked = new ArrayList<>(); List<String> llm = new ArrayList<>(), gemini = new ArrayList<>(), keys = new ArrayList<>();
        org.json.JSONObject[] answer = {null};
        try {
            assertTrue(store.ready(WorkBook.OPENAI));
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.OPENAI); scope.model(WorkBook.OPENAI, dev.jun.gyeot.core.OpenAiDecisions.MODEL_ID);
            VoiceControlService.gptDecisionKey = s -> "sk-test-0000000000000000";
            VoiceControlService.gptDecisions = (key, cancel) -> body -> {
                keys.add(key);
                org.json.JSONObject request = dev.jun.gyeot.core.OpenAiDecisions.request(body); asked.add(request);
                return dev.jun.gyeot.core.OpenAiDecisions.answers(answer[0], dev.jun.gyeot.core.OpenAiDecisions.questionNames(request));
            };
            VoiceControlService.decisions = (key, cancel) -> body -> { gemini.add(key); throw new IllegalStateException("not Gemini"); };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            answer[0] = new org.json.JSONObject().put("answers", new org.json.JSONArray().put(new org.json.JSONObject().put("name", "next").put("type", "choice").put("choice", "navigate").put("confidence", 0.92)))
                .put("usage", new org.json.JSONObject().put("input_tokens", 1200).put("output_tokens", 40));
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertEquals("one Decisions request, with the OpenAI key", List.of("sk-test-0000000000000000"), keys);
            org.json.JSONObject sent = asked.get(0);
            assertEquals("gpt-6-luna", sent.optString("model"));
            org.json.JSONObject q = sent.getJSONArray("questions").getJSONObject(0);
            assertEquals("next", q.optString("name")); assertEquals("choice", q.optString("type"));
            boolean place = false, ignore = false;
            for (int i = 0; i < q.getJSONArray("choices").length(); i++) {
                org.json.JSONObject c = q.getJSONArray("choices").getJSONObject(i);
                if ("ignore".equals(c.optString("value"))) ignore = true;
                if ("navigate".equals(c.optString("value")) && c.optString("description").contains("강남역")) place = true;
            }
            assertTrue("ignore is a choice", ignore); assertTrue("the place cut from the words", place);
            assertTrue("the words in the input", sent.optString("input").contains("강남역으로 안내해 줘"));
            assertTrue("no LLM was asked", llm.isEmpty()); assertTrue("never Gemini's", gemini.isEmpty());
            assertEquals("디시전", VoiceControlService.lastTiming.how);
            assertTrue("then it acted", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertTrue("the log names GPT 디시전 · " + store.phoneLogText(), store.phoneLogText().contains("음성조작 GPT 디시전 · navigate 92%"));
            // Paid on the key: counted in OpenAI API's spending, its input only (Decisions bills no output).
            // The ledger writes on its own thread, a moment later.
            boolean counted = false;
            for (int i = 0; i < 300 && !counted; i++) {
                for (dev.jun.gyeot.core.Prices.Tokens t : store.usage.tokens(0))
                    if (WorkBook.OPENAI.equals(t.company()) && dev.jun.gyeot.core.OpenAiDecisions.MODEL.equals(t.model()) && t.input() == 1200 && t.output() == 0) counted = true;
                if (!counted) Thread.sleep(10);
            }
            assertTrue("GPT 디시전's tokens counted · " + store.usage.tokens(0), counted);
            // A refusal is no choice: the free AI (Groq) takes the words, nothing done by 디시전 itself.
            answer[0] = new org.json.JSONObject().put("answers", new org.json.JSONArray().put(new org.json.JSONObject().put("name", "next").put("type", "refusal")));
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear(); llm.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertFalse("unsure: nothing done", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertFalse("the free AI took the words", llm.isEmpty());
            assertTrue(store.phoneLogText().contains("음성조작 GPT 디시전 확신 없음 →"));
            // The key deleted: the free AI judges (as the delete dialog says), and the log says where the key goes.
            VoiceControlService.gptDecisionKey = s -> ""; asked.clear(); llm.clear(); store.status = "";
            VoiceControlService.lastTiming = null;
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertTrue("where the key goes · " + store.phoneLogText(), store.phoneLogText().contains("OpenAI API 키가 없어서 GPT 디시전을 못 써요 · 설정 → OpenAI API에서 키를 넣어 주세요 · 무료 AI가 판단"));
            assertTrue("nothing sent to OpenAI", asked.isEmpty());
            assertFalse("the free AI judged", llm.isEmpty());
        } finally {
            VoiceControlService.gptDecisionKey = realKey; VoiceControlService.gptDecisions = realClient; VoiceControlService.decisions = realGemini; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove(SecretStore.OPENAI_API).commit();
        }
    }

    /**
     * Liquid 디시전 (준: "Liquid ai의 디시전 모델 d1.3-ultra를 추가해줘"): picked as the mode's judge (kept apart from the mode's AI),
     * the words go to Liquid's System One once (a fake client, never Liquid): d1.3-ultra, the moment as the state, the same choice
     * question; a sure answer is done with no LLM; an unsure one goes to the mode's free AI; the key gone, the mode's AI judges.
     */
    /** Waits for the key's own answer asked after a 디시전's 401. */
    private static void keyChecked(AppStore store) throws Exception {
        long until = System.currentTimeMillis() + 5000;
        while (store.openrouter.checking && System.currentTimeMillis() < until) { Thread.sleep(20); org.robolectric.shadows.ShadowLooper.idleMainLooper(); }
        assertFalse("the key check ended", store.openrouter.checking);
    }
    /** The OpenRouter page's read, now. */
    private static void refreshed(AppStore store) throws Exception {
        store.openrouter.refresh(true);
        long until = System.currentTimeMillis() + 5000;
        while (store.openrouter.reading && System.currentTimeMillis() < until) { Thread.sleep(20); org.robolectric.shadows.ShadowLooper.idleMainLooper(); }
    }
    /**
     * OpenRouter 디시전 (준, 2026-12-08: "OpenRouter API Key 하나만 등록하면 사용 가능한 모든 Decision Model을 연결"): picked as
     * 음성조작's judge with its key and OpenRouter's list (the six decision models of OpenRouter's own docs), the words go to the
     * model its mode picks (자동: Microsoft-Decision-1.1) as OpenRouter's request — state the words, the same questions, no Gemini
     * input, no top-level images — with no LLM; the answer read by the app's own reader acts; the call is counted (DecisionLog:
     * the model that served it, the cost OpenRouter said); a refusal leaves the words to the mode's free AI; 준's pinned model
     * is the one asked; without the key nothing goes to OpenRouter. A fake OpenRouter: openrouter.ai is never reached.
     */
    @Test public void openRouterDecisionJudgesWhenPicked() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.OPENROUTER, "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.openrouterDecisionKey;
        java.util.function.BiFunction<String, org.json.JSONObject, OpenRouterModels.Read> realPoster = OpenRouterModels.poster;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realGemini = VoiceControlService.decisions, realGpt = VoiceControlService.gptDecisions, realLiquid = VoiceControlService.liquidDecisions;
        GroqWork.Net realNet = GroqWork.net;
        dev.jun.gyeot.core.OpenRouterCatalog.Kept realList = store.openrouterModels.kept;
        List<org.json.JSONObject> asked = new ArrayList<>(); List<String> llm = new ArrayList<>(), others = new ArrayList<>(), keys = new ArrayList<>();
        int[] status = {200}; org.json.JSONObject[] answer = {null};
        try {
            org.json.JSONObject page = new org.json.JSONObject(DecisionCenterTests.fixture());
            store.openrouterModels.kept = dev.jun.gyeot.core.OpenRouterCatalog.synced(dev.jun.gyeot.core.OpenRouterCatalog.Kept.none(), dev.jun.gyeot.core.OpenRouterCatalog.page(page, "").models(), System.currentTimeMillis());
            store.openrouterModels.choose(dev.jun.gyeot.core.DecisionRegistry.AUTO, "");
            VoiceControlService.judge(store, dev.jun.gyeot.core.DecisionChoice.OPENROUTER);
            assertEquals("OpenRouter 디시전 judges", dev.jun.gyeot.core.DecisionChoice.OPENROUTER, VoiceControlService.judging(store));
            VoiceControlService.openrouterDecisionKey = s -> "sk-or-v1-test";
            // Only this test's words are its requests: another test's store may still be evaluating in its own background thread
            // through the same static poster (seen once, 12 requests of it in one run of several classes).
            OpenRouterModels.poster = (key, request) -> {
                if (!request.toString().contains("강남역")) return new OpenRouterModels.Read(503, new org.json.JSONObject());
                keys.add(key); asked.add(request); return new OpenRouterModels.Read(status[0], answer[0]); };
            VoiceControlService.decisions = (key, cancel) -> body -> { others.add("gemini"); throw new IllegalStateException("not Gemini"); };
            VoiceControlService.gptDecisions = (key, cancel) -> body -> { others.add("gpt"); throw new IllegalStateException("not GPT"); };
            VoiceControlService.liquidDecisions = (key, cancel) -> body -> { others.add("liquid"); throw new IllegalStateException("not Liquid"); };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            answer[0] = new org.json.JSONObject().put("id", "gen-dec-1").put("model", "microsoft/microsoft-decision-1.1-20261117").put("provider", "Microsoft")
                .put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("type", "choice").put("choice", "navigate").put("probabilities", new org.json.JSONObject().put("navigate", 0.93).put("ignore", 0.07)))
                    .put("heard", new org.json.JSONObject().put("type", "choice").put("choice", "order").put("confidence", 0.96)))
                .put("usage", new org.json.JSONObject().put("input_tokens", 1400).put("output_tokens", 0).put("cost", 0.0000588));
            int counted = store.decisionLog.calls().size();
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertEquals("one OpenRouter request, with the OpenRouter key", List.of("sk-or-v1-test"), keys);
            org.json.JSONObject sent = asked.get(0);
            assertEquals("자동 picked Microsoft-Decision-1.1 (outside index 67.8, the cheaper)", "microsoft/microsoft-decision-1.1", sent.optString("model"));
            Object state = sent.opt("state");
            String text = state instanceof org.json.JSONArray a ? a.optString(0) : String.valueOf(state);
            assertTrue("the words in the state", text.contains("강남역으로 안내해 줘"));
            assertFalse("no Gemini input, no top-level images", sent.has("input") || sent.has("images"));
            org.json.JSONObject q = sent.getJSONObject("questions");
            assertTrue("both questions", q.has("next") && q.has("heard"));
            assertTrue("the place cut from the words", q.getJSONObject("next").getJSONObject("criteria").optString("navigate").contains("강남역"));
            assertTrue("no LLM was asked", llm.isEmpty()); assertTrue("no other judge", others.isEmpty());
            assertEquals("OpenRouter 디시전", VoiceControlService.lastTiming.how);
            assertTrue("then it acted", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertTrue("the log names the build that served it · " + store.phoneLogText(), store.phoneLogText().contains("음성조작 OpenRouter 디시전 (microsoft/microsoft-decision-1.1-20261117) · navigate 93%"));
            store.decisionLog.flush();
            List<dev.jun.gyeot.core.DecisionStats.Call> calls = store.decisionLog.calls();
            assertEquals("the call counted", counted + 1, calls.size());
            dev.jun.gyeot.core.DecisionStats.Call call = calls.get(calls.size() - 1);
            assertEquals(dev.jun.gyeot.core.DecisionStats.VOICE_CONTROL, call.where());
            assertEquals(dev.jun.gyeot.core.DecisionChoice.OPENROUTER, call.judge());
            assertEquals("microsoft/microsoft-decision-1.1", call.model());
            assertEquals("microsoft/microsoft-decision-1.1-20261117", call.served());
            assertEquals(0.0000588, call.cost(), 1e-12);
            assertTrue(call.ok());
            // OpenRouter refuses (no credits): the words go to the mode's free AI; the failure is counted with why.
            status[0] = 402; answer[0] = new org.json.JSONObject().put("error", new org.json.JSONObject().put("message", "Insufficient credits").put("code", 402));
            llm.clear(); VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertFalse("refused: the free AI took the words", llm.isEmpty());
            assertTrue("said why · " + store.phoneLogText(), store.phoneLogText().contains("OpenRouter 크레딧이 모자라요"));
            store.decisionLog.flush();
            dev.jun.gyeot.core.DecisionStats.Call failed = store.decisionLog.calls().get(store.decisionLog.calls().size() - 1);
            assertFalse(failed.ok()); assertTrue(failed.error().contains("402"));
            // 준's model pinned: that one is asked.
            status[0] = 200; answer[0] = new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("type", "choice").put("choice", "navigate").put("confidence", 0.9)));
            store.openrouterModels.choose(dev.jun.gyeot.core.DecisionRegistry.PINNED, "baseten/bison-1");
            asked.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertEquals("the pinned model asked", "baseten/bison-1", asked.get(0).optString("model"));
            // OpenRouter does not know the key (2026-12-09 02:33: "User not found." on every utterance, each waiting for it): asked
            // once; the key's own answer (free) is asked then, and refuses it too: not asked again with that key; the log, the bubble's
            // name and the menu row say so; a key OpenRouter knows again is asked.
            java.util.function.Function<String, OpenRouterAccount.Read> realReader = OpenRouterAccount.reader;
            List<String> keyReads = new ArrayList<>(); org.json.JSONObject[] keyAnswer = {null}; int[] keyStatus = {401};
            try {
                OpenRouterAccount.reader = k -> { keyReads.add(k); return new OpenRouterAccount.Read(keyStatus[0], keyAnswer[0]); };
                keyAnswer[0] = new org.json.JSONObject().put("error", new org.json.JSONObject().put("message", "User not found.").put("code", 401));
                status[0] = 401; answer[0] = new org.json.JSONObject().put("error", new org.json.JSONObject().put("message", "User not found.").put("code", 401));
                asked.clear(); llm.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
                VoiceSteps_wait(); keyChecked(store);
                assertEquals("asked once", 1, asked.size()); assertFalse("the free AI took the words", llm.isEmpty());
                assertEquals("the key's own answer asked once, with the same key", List.of("sk-or-v1-test"), keyReads);
                assertTrue("the key is known refused", store.openrouter.rejected());
                assertTrue(store.openrouter.state(), store.openrouter.state().startsWith("키 거절됨"));
                assertTrue("the log says the key answer refused it too · " + store.phoneLogText(), store.phoneLogText().contains("키 확인도 거절됐어요"));
                asked.clear(); llm.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
                VoiceSteps_wait();
                assertTrue("not asked again with that key", asked.isEmpty()); assertFalse("the free AI judged", llm.isEmpty());
                assertTrue("said where the key goes · " + store.phoneLogText(), store.phoneLogText().contains("OpenRouter가 이 키를 모른대요") && store.phoneLogText().contains("키를 다시 넣어 주세요"));
                assertTrue("the bubble names it with the AI · " + VoiceControlService.lastTiming.how, store.phoneLogText().contains("OpenRouter 디시전을 못 써요"));
                // (A key saved again clears it too, after SecretStore keeps it: the Android key store is not here, so the read.)
                keyStatus[0] = 200; keyAnswer[0] = new org.json.JSONObject("{\"data\":{\"label\":\"sk-or-v1-abc...test\",\"usage\":0.1,\"is_management_key\":false}}");
                refreshed(store);
                assertFalse("a key OpenRouter knows again is not refused", store.openrouter.rejected());
                status[0] = 200; answer[0] = new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("type", "choice").put("choice", "navigate").put("confidence", 0.9)));
                asked.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
                VoiceSteps_wait();
                assertEquals("asked again once it is known", 1, asked.size());
                // A management key: its own answer reads (is_management_key), the 디시전 refuses it; said so, not "the key is unknown".
                keyAnswer[0] = new org.json.JSONObject("{\"data\":{\"label\":\"sk-or-v1-abc...test\",\"usage\":0,\"is_management_key\":true}}");
                status[0] = 401; answer[0] = new org.json.JSONObject().put("error", new org.json.JSONObject().put("message", "User not found.").put("code", 401));
                asked.clear(); keyReads.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
                VoiceSteps_wait(); keyChecked(store);
                assertEquals(1, keyReads.size());
                assertTrue("a management key is refused", store.openrouter.rejected());
                assertEquals("관리용 키 · 일반 API 키를 넣어 주세요", store.openrouter.state());
                assertTrue("the log says management · " + store.phoneLogText(), store.phoneLogText().contains("관리용(Management) 키예요"));
                refreshed(store);
                assertTrue("its page read keeps it refused", store.openrouter.rejected());
                // A key OpenRouter knows, only the 디시전 refusing it (준: "키 잘 작동하는데 왜 안된다그래?"): the key is not called
                // wrong; the 디시전 waits ten minutes and the log says so, with the key's last four.
                keyAnswer[0] = new org.json.JSONObject("{\"data\":{\"label\":\"sk-or-v1-abc...test\",\"usage\":0.1,\"is_management_key\":false}}");
                refreshed(store);
                assertFalse(store.openrouter.rejected());
                asked.clear(); keyReads.clear(); llm.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
                VoiceSteps_wait(); keyChecked(store);
                assertEquals(1, asked.size()); assertEquals(1, keyReads.size()); assertFalse("the free AI took the words", llm.isEmpty());
                assertFalse("a key OpenRouter knows is not called refused", store.openrouter.rejected());
                assertTrue("the 디시전 waits", store.openrouter.decisionsDown());
                assertEquals("연결됨 · 디시전이 이 키를 거절 중", store.openrouter.state());
                assertTrue("the log says the key is known · " + store.phoneLogText(), store.phoneLogText().contains("키는 OpenRouter가 알아요 · 디시전만 이 키를 거절했어요") && store.phoneLogText().contains("sk-or-v1-…test"));
                asked.clear(); llm.clear();
                ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
                VoiceSteps_wait();
                assertTrue("not asked again while it waits", asked.isEmpty()); assertFalse("the free AI judged", llm.isEmpty());
                assertTrue("the bubble says the 디시전 refuses for now · " + VoiceControlService.lastTiming.how, VoiceControlService.openRouterNote(store).contains("디시전 거절 중"));
            } finally { OpenRouterAccount.reader = realReader; }
            // The key gone: nothing goes to OpenRouter; the mode's own AI judges.
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove(SecretStore.OPENROUTER).commit();
            assertNotEquals(dev.jun.gyeot.core.DecisionChoice.OPENROUTER, VoiceControlService.judging(store));
            asked.clear(); keys.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertTrue("nothing sent to OpenRouter", keys.isEmpty());
        } finally {
            VoiceControlService.openrouterDecisionKey = realKey; OpenRouterModels.poster = realPoster; VoiceControlService.decisions = realGemini; VoiceControlService.gptDecisions = realGpt; VoiceControlService.liquidDecisions = realLiquid;
            GroqWork.net = realNet; store.openrouterModels.kept = realList; service.onDestroy();
            VoiceControlService.judge(store, "");
            store.openrouterModels.choose(dev.jun.gyeot.core.DecisionRegistry.AUTO, "");
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove(SecretStore.OPENROUTER).commit();
        }
    }

    @Test public void liquidDecisionJudgesWhenPicked() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.LIQUID, "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.liquidDecisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.liquidDecisions,
            realGemini = VoiceControlService.decisions, realGpt = VoiceControlService.gptDecisions;
        GroqWork.Net realNet = GroqWork.net;
        List<org.json.JSONObject> asked = new ArrayList<>(); List<String> llm = new ArrayList<>(), others = new ArrayList<>(), keys = new ArrayList<>();
        org.json.JSONObject[] answer = {null};
        try {
            String before = ScopedModels.voiceControl(store).engine();
            VoiceControlService.judge(store, dev.jun.gyeot.core.DecisionChoice.LIQUID);
            assertTrue(VoiceControlService.liquidJudging(store));
            VoiceControlService.liquidDecisionKey = s -> "liquid_test_000000000000";
            VoiceControlService.liquidDecisions = (key, cancel) -> body -> {
                keys.add(key);
                org.json.JSONObject request = dev.jun.gyeot.core.LiquidDecisions.request(body); asked.add(request);
                return dev.jun.gyeot.core.LiquidDecisions.answers(answer[0]);
            };
            VoiceControlService.decisions = (key, cancel) -> body -> { others.add("gemini"); throw new IllegalStateException("not Gemini"); };
            VoiceControlService.gptDecisions = (key, cancel) -> body -> { others.add("gpt"); throw new IllegalStateException("not GPT"); };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            answer[0] = new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("type", "choice").put("choice", "navigate").put("confidence", 0.94)
                .put("probabilities", new org.json.JSONObject().put("navigate", 0.94).put("ignore", 0.06))));
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertEquals("one Liquid request, with the Liquid key", List.of("liquid_test_000000000000"), keys);
            org.json.JSONObject sent = asked.get(0);
            assertEquals("d1.3-ultra", sent.optString("model"));
            assertTrue("the words in the state", sent.optString("state").contains("강남역으로 안내해 줘"));
            org.json.JSONObject q = sent.getJSONObject("questions").getJSONObject("next");
            assertEquals("choice", q.optString("type"));
            assertTrue("the place cut from the words", q.getJSONObject("criteria").optString("navigate").contains("강남역"));
            assertTrue("no LLM was asked", llm.isEmpty()); assertTrue("no other judge", others.isEmpty());
            assertEquals("Liquid 디시전", VoiceControlService.lastTiming.how);
            assertTrue("then it acted", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertTrue("the log names Liquid 디시전 · " + store.phoneLogText(), store.phoneLogText().contains("음성조작 Liquid 디시전 · navigate 94%"));
            assertEquals("the mode's AI kept for the unsure words", before, ScopedModels.voiceControl(store).engine());
            // Unsure: the free AI takes the words.
            answer[0] = new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", "navigate").put("confidence", 0.3)));
            VoiceControlService.lastTiming = null; VoiceControlService.stages.clear(); llm.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertFalse("unsure: nothing done", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertFalse("the free AI took the words", llm.isEmpty());
            assertTrue(store.phoneLogText().contains("음성조작 Liquid 디시전 확신 없음 →"));
            // The key gone: Liquid is not asked; the mode's own AI judges.
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove(SecretStore.LIQUID).commit();
            assertFalse(VoiceControlService.liquidJudging(store));
            asked.clear(); keys.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertTrue("nothing sent to Liquid", keys.isEmpty());
        } finally {
            VoiceControlService.liquidDecisionKey = realKey; VoiceControlService.liquidDecisions = realClient; VoiceControlService.decisions = realGemini; VoiceControlService.gptDecisions = realGpt; GroqWork.net = realNet; service.onDestroy();
            VoiceControlService.judge(store, "");
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove(SecretStore.LIQUID).commit();
        }
    }

    // ── review of f95e4ce ───────────────────────────────────────────────────────────

    /** 16 kHz mono 16-bit, 100 ms of a tone at this amplitude. */
    private static byte[] tone(int amplitude, int seed) {
        byte[] out = new byte[3200];
        for (int i = 0; i < 1600; i++) { int v = (int) (amplitude * Math.sin((seed * 1600 + i) * 2 * Math.PI * 220 / 16000.0)); out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8); }
        return out;
    }

    /**
     * Another app takes the microphone while 준 is speaking: the gate was open and never saw the quiet that closes it (f95e4ce
     * passed no silenced frame on), so the words so far sat there and merged with the next speech. Now the utterance ends there.
     */
    @Test public void silencedMidUtteranceStillEndsIt() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        List<String> urls = java.util.Collections.synchronizedList(new ArrayList<>());
        GroqWork.Net real = GroqWork.net;
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { urls.add(url); return new GroqWork.Reply(200, java.util.Map.of(),
            url.contains("transcriptions") ? "{\"text\":\"다음 곡\"}" : "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}"); };
        VoiceControlService service = startMode(app, store, ears);
        try {
            VoiceControlService.stages.clear();
            FakeEar e = ears.get(0);
            for (int i = 0; i < 10; i++) { e.sink.audio(tone(40, i)); now += 100; }
            for (int i = 0; i < 12; i++) { e.sink.audio(tone(9000, i)); now += 100; }
            idle();
            assertTrue("the voice was heard: " + VoiceControlService.stages, VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.HEARING));
            e.silenced = true;
            for (int i = 0; i < 3; i++) { e.sink.audio(new byte[3200]); now += 100; }
            for (int i = 0; i < 300 && urls.stream().noneMatch(u -> u.contains("transcriptions")); i++) { Thread.sleep(10); idle(); }
            assertTrue("the words so far went to Whisper: " + urls, urls.stream().anyMatch(u -> u.contains("transcriptions")));
        } finally { GroqWork.net = real; service.onDestroy(); }
    }

    /**
     * The microphone cannot be started again (another app holds it): f95e4ce said so once and stayed deaf until the mode was
     * toggled (no frames came to try again). Now it keeps 마이크 막힘, tries again later and says when it hears again.
     */
    @Test public void aMicrophoneThatCannotStartIsTriedAgain() {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        int[] refuse = {2};
        VoiceControlService.ears = source -> {
            if (refuse[0]-- > 0) return new VoiceControlService.Ear() {
                @Override public void start(Microphone.Sink sink) throws Exception { throw new IllegalStateException("busy"); }
                @Override public boolean silenced() { return true; }
                @Override public void close() {}
            };
            FakeEar e = new FakeEar(source); ears.add(e); return e;
        };
        try {
            FakeEar first = ears.get(0); first.silenced = true;
            for (int i = 0; i < 14 && service.capturing(); i++) { first.sink.audio(new byte[3200]); now += 100; idle(); }
            assertFalse("no capture could start", service.capturing());
            assertTrue("it says it cannot hear and keeps saying it", service.micBlocked());
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(dev.jun.gyeot.core.MicShare.RETRY_MS + 200));
            assertTrue("tried again on its own", service.capturing());
            FakeEar back = ears.get(ears.size() - 1);
            for (int i = 0; i < 4; i++) { back.sink.audio(tone(60, i)); now += 100; idle(); }
            assertFalse("it hears again", service.micBlocked());
            assertEquals("다시 들려요", store.status);
        } finally { service.onDestroy(); }
    }

    /** The bubble after an answer shows what goes on now (not 듣는 중 over a model still thinking), and 마이크 막힘 stays. */
    @Test public void bubbleKeepsWhatIsGoingOn() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        VoiceControlBubble b = new VoiceControlBubble(phone, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        b.beside(true, 600, 70, 210); assertTrue(b.show());
        b.say("다음 곡으로 넘겼어요", "");
        b.stage(dev.jun.gyeot.core.VoiceSteps.Stage.THINKING, "GPT OSS 20B");
        assertEquals("the answer stays its time", "다음 곡으로 넘겼어요", b.line().getText().toString());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(VoiceControlBubble.SHOWN_MS + 100));
        assertEquals("then what goes on now", "생각 중", b.line().getText().toString());
        assertEquals("GPT OSS 20B", b.model().getText().toString());
        b.rest(); assertEquals("듣는 중", b.line().getText().toString());
        // Another app holds the microphone: 마이크 막힘 after the line's time, until the sound is back.
        b.blocked(true);
        b.say(dev.jun.gyeot.core.MicShare.line(true), "", VoiceControlBubble.SHOWN_MS * 3, true);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(VoiceControlBubble.SHOWN_MS * 3 + 100));
        assertEquals("still says it cannot hear", "마이크 막힘", b.line().getText().toString());
        b.rest(); assertEquals("마이크 막힘", b.line().getText().toString());
        View pill = b.view(); pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); pill.layout(0, 0, pill.getMeasuredWidth(), pill.getMeasuredHeight());
        Bitmap shot = Bitmap.createBitmap(pill.getMeasuredWidth() + 32, pill.getMeasuredHeight() + 32, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(shot); c.drawColor(0xffe9e6df); c.translate(16, 16); pill.draw(c);
        try (FileOutputStream o = new FileOutputStream(out("mic_blocked_kept.png"))) { shot.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.blocked(false); assertEquals("듣는 중", b.line().getText().toString());
        b.close();
    }

    /** The edge handle only pulls (준: "바는 당기는 용도 외엔 사용x"): a long press, by finger or TalkBack, never opens the model menu. */
    @Test public void theHandleNeverOpensTheModelMenu() {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).commit();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        EdgeButton edge = new EdgeButton(phone, store); edge.refresh(); idle();
        store.voiceControlActive = true;
        try {
            View v = edge.handle(); Intent next;
            while ((next = shadowOf(app).getNextStartedActivity()) != null) {}
            long t = SystemClock.uptimeMillis();
            send(v, MotionEvent.ACTION_DOWN, 600, 900, t);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 50));
            send(v, MotionEvent.ACTION_UP, 600, 900, t + 900); idle();
            assertTrue(v.performLongClick()); idle();
            while ((next = shadowOf(app).getNextStartedActivity()) != null)
                assertNotEquals("no model menu from the handle", VoiceControlModelActivity.class.getName(), next.getComponent() == null ? "" : next.getComponent().getClassName());
            assertFalse("its description does not offer a model", String.valueOf(v.getContentDescription()).contains("모델"));
        } finally { store.voiceControlActive = false; edge.close(); }
    }

    /**
     * GPT OSS thinking high: the answer may take 3,000 tokens (a flat 600 was cut mid-thought, came back empty and the command
     * was lost); a cut answer is said as such.
     */
    @Test public void anAnswerCutWhileThinkingIsSaid() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        VoiceControlService service = startMode(app, store, ears);
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GROQ); scope.model(WorkBook.GROQ, "openai/gpt-oss-20b");
        scope.effort(WorkBook.GROQ, "openai/gpt-oss-20b", "high");
        List<org.json.JSONObject> sent = new ArrayList<>();
        GroqWork.Net real = GroqWork.net;
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            sent.add(new org.json.JSONObject(new String(body, java.nio.charset.StandardCharsets.UTF_8)));
            return new GroqWork.Reply(200, java.util.Map.of(), "{\"choices\":[{\"message\":{\"content\":\"\"},\"finish_reason\":\"length\"}]}");
        };
        try {
            VoiceControlService.lastTiming = null;
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "카톡 열어 줘"));
            VoiceSteps_wait();
            assertEquals(1, sent.size());
            assertEquals("room to think at high", 3_000, sent.get(0).optInt("max_completion_tokens"));
            assertTrue("said, not dropped: " + store.status, store.status.contains("판단이 잘렸어요"));
        } finally { GroqWork.net = real; service.onDestroy(); }
    }

    // ── 준's drive of 2026-12-02 on a Galaxy Z Fold (the phone's own log) ───────────────────────────────────

    private static final int RECOGNITION = android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, COMMUNICATION = android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION;
    private static void phoneService(Object value) throws Exception { java.lang.reflect.Field f = PhoneService.class.getDeclaredField("instance"); f.setAccessible(true); f.set(null, value); }
    private static File shot(String name) { File dir = new File(new File(System.getProperty("ui.output", "build/ui-verification")).getParentFile(), "vc-phone"); dir.mkdirs(); return new File(dir, name); }
    private static void hear(VoiceControlService service, String words) throws Exception {
        VoiceControlService.lastTiming = null;
        ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, words));
        for (int i = 0; i < 300 && VoiceControlService.lastTiming == null; i++) { Thread.sleep(10); idle(); }
        drained(service);
        for (int i = 0; i < 5; i++) { Thread.sleep(10); idle(); }
    }
    private static byte[] room() { byte[] room = new byte[3200]; for (int i = 0; i < room.length; i += 2) room[i] = (byte) (i % 7); return room; }

    /**
     * F1 (every start that day: "소리가 0만 옴 · 다른 앱 녹음 없음 · 통화 마이크 → 통화 마이크", then "→ 음성 인식 마이크", 2 to 5 s lost)
     * and F9 ("안드로이드가 소리를 막음 · 다른 앱 녹음 있음 · 통화 마이크 → 통화 마이크"): the mode opens VOICE_RECOGNITION first; a
     * source that gives plain zeros is left at the first restart and the one that hears is remembered; Android's own silencing
     * with 폰 조작 connected goes to VOICE_RECOGNITION once, and there no restart is tried again.
     */
    @Test public void theMicrophoneOpensTheSourceThatHears() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().remove(VoiceControlService.MIC).commit();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        try {
            assertEquals("the first capture is VOICE_RECOGNITION (it was VOICE_COMMUNICATION: zeros on 준's Fold)", RECOGNITION, ears.get(0).source);
            // A phone where this source gives plain zeros (no flag, nobody else recording): one restart, to the other source.
            byte[] zeros = new byte[3200];
            for (int i = 0; i < 24 && ears.size() == 1; i++) { ears.get(0).sink.audio(zeros); now += 100; idle(); }
            assertEquals("started again once", 2, ears.size());
            assertEquals("with the other source at once (not the same one again)", COMMUNICATION, ears.get(1).source);
            for (int i = 0; i < 4; i++) { ears.get(1).sink.audio(room()); now += 100; idle(); }
            assertEquals("the source that hears is remembered", COMMUNICATION, store.settings.getInt(VoiceControlService.MIC, -1));
            assertTrue("the first sound's time is in the phone log: " + store.phoneLogText(), store.phoneLogText().contains("첫 소리"));
            assertEquals("no more restarts", 1, service.micRestarts());
            assertFalse("nothing said of a blocked microphone", service.micBlocked());
        } finally { service.onDestroy(); }
        ears.clear();
        VoiceControlService again = startMode(app, store, ears);
        try { assertEquals("the next start opens it first: no restart at all", COMMUNICATION, ears.get(0).source); }
        finally { again.onDestroy(); }
        // 폰 조작 connected, Naver Map recording: Android silences the VOICE_COMMUNICATION capture (its flag); one restart, to
        // VOICE_RECOGNITION (the capture Android keeps for an accessibility service); silenced there too, no restart helps.
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone); ears.clear();
        VoiceControlService third = startMode(app, store, ears);
        try {
            assertEquals(COMMUNICATION, ears.get(0).source);
            byte[] zeros = new byte[3200];
            for (int i = 0; i < 16 && ears.size() == 1; i++) { ears.get(0).silenced = true; ears.get(0).sink.audio(zeros); now += 100; idle(); }
            assertEquals("to VOICE_RECOGNITION at the first restart", RECOGNITION, ears.get(1).source);
            for (int i = 0; i < 40; i++) { FakeEar e = ears.get(ears.size() - 1); e.silenced = true; e.sink.audio(zeros); now += 100; idle(); }
            assertEquals("no useless restart of the capture Android already keeps", 2, ears.size());
            assertTrue("said what is left to check: " + store.status, store.status.contains("마이크 접근"));
            assertEquals("Android's silencing is of the moment: not remembered", COMMUNICATION, store.settings.getInt(VoiceControlService.MIC, -1));
        } finally { third.onDestroy(); phoneService(null); store.settings.edit().remove(VoiceControlService.MIC).commit(); }
    }

    /**
     * F2, F4 to F8: the log's own utterances are done by the phone with no AI request: "룰리앱 들어가줘." opens 루리웹 (15 s of a
     * model, then "못 찾았어요"), "홈 화면 가줘." presses home (디시전: ignore 50%; "홈으로 가 줘." had started guidance to ‘홈’),
     * "집으로 가자." is directions home (nothing, three times), "경로 안내를 시작합니다. 내비게이션 종료해 줘." ends the guidance
     * (dropped whole), "종료해 줘." while guiding asks about the guidance and the mode stays (it ended the mode), "모델 변경 메뉴
     * 띄워줘." opens the model menu (14 s, nothing).
     */
    @Test public void theLogsCommandsNeedNoModel() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putString("savedPlaces", dev.jun.gyeot.core.SavedPlaces.save(List.of(new dev.jun.gyeot.core.SavedPlaces.Saved(List.of("집"), "창원칸타빌오션뷰", "", 35.1, 128.6)))).commit();
        List<FakeEar> ears = new ArrayList<>(); List<String> keys = new ArrayList<>(), ended = new ArrayList<>(), requests = new ArrayList<>();
        BuddyActs.installed = () -> List.of("루리웹", "Chrome", "카카오톡", "카카오맵", "네이버 지도", "YouTube");
        PhoneService.keys = key -> { keys.add(key); return true; };
        BuddyActs.navigationEnder = pkg -> { ended.add(pkg); return true; };
        GroqWork.Net real = GroqWork.net;
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { requests.add(url); throw new IllegalStateException("no AI in this test"); };
        java.lang.reflect.Field navigating = NoticeListener.class.getDeclaredField("NAVIGATING"); navigating.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.Map<String, dev.jun.gyeot.core.Driving.Notice> notices = (java.util.Map<String, dev.jun.gyeot.core.Driving.Notice>) navigating.get(null);
        VoiceControlService service = startMode(app, store, ears);
        try {
            hear(service, "룰리앱 들어가줘.");
            assertEquals("no AI: the phone itself", "빠른 길", VoiceControlService.lastTiming.how);
            assertTrue("it is 루리웹 that is opened (as far as this test's phone has it): " + store.status, store.status.contains("루리웹"));

            for (String w : new String[]{"홈 화면 가줘.", "홈으로 가 줘.", "휴대폰 홈 화면 가줘.", "내 폰 홈 화면 가줘."}) {
                keys.clear(); hear(service, w);
                assertEquals(w + " presses home", List.of("home"), keys);
                assertEquals("홈 화면으로 갔어요", store.status);
                assertEquals("빠른 길", VoiceControlService.lastTiming.how);
            }
            assertFalse("no guidance to ‘홈’ was started", store.phoneLogText().contains("길안내 ‘홈’"));
            hear(service, "내 폰 가로 모드로 바꿔 줘.");
            assertEquals("가로 모드: the phone itself", "빠른 길", VoiceControlService.lastTiming.how);

            hear(service, "집으로 가자.");
            assertEquals("빠른 길", VoiceControlService.lastTiming.how);
            assertTrue("directions to the saved place: " + store.phoneLogText(), store.phoneLogText().contains("길안내 ‘집’ → 자주 가는 곳 창원칸타빌오션뷰"));

            // Naver Map guides now.
            notices.put("nav", new dev.jun.gyeot.core.Driving.Notice("com.nhn.android.nmap", android.app.Notification.CATEGORY_NAVIGATION, true, true));
            Runnable told = NoticeListener.navigationChanged; if (told != null) told.run(); idle();
            hear(service, "경로 안내를 시작합니다. 내비게이션 종료해 줘.");
            assertNotNull("the command glued to the navigation's sentence is heard (it was dropped whole: no ⏱ line)", VoiceControlService.lastTiming);
            assertEquals("the guidance is ended", List.of("com.nhn.android.nmap"), ended);
            assertEquals("네이버 지도 길안내 껐어요.", store.status);

            ended.clear();
            hear(service, "종료해 줘.");
            assertTrue("the mode stays on (it ended here)", store.voiceControlActive);
            assertEquals("asked about the guidance", "길안내를 끌까요? ‘응’ 하면 할게요", store.status);
            assertTrue("nothing ended before the yes", ended.isEmpty());
            hear(service, "응");
            assertEquals("the yes ends the guidance", List.of("com.nhn.android.nmap"), ended);
            assertTrue(store.voiceControlActive);

            Intent next; while ((next = shadowOf(app).getNextStartedActivity()) != null) {}
            for (String w : new String[]{"음성 조작 모델 변경 메뉴 띄워줘.", "모델 변경 메뉴 띄워줘."}) {
                hear(service, w);
                Intent opened = null; while ((next = shadowOf(app).getNextStartedActivity()) != null) if (next.getComponent() != null && next.getComponent().getClassName().equals(VoiceControlModelActivity.class.getName())) opened = next;
                assertNotNull(w + " opens the model menu", opened);
                assertNotEquals("not read as the mode's own words", "지금 음성조작 모드예요", store.status);
            }
            assertTrue("not one AI request for any of these: " + requests, requests.isEmpty());

            // Nothing runs: a bare 종료 is the mode's, as before. "음성조작 종료" always is.
            notices.clear(); if (told != null) told.run(); idle();
            hear(service, "종료해 줘."); idle();
            assertFalse("with nothing running the mode ends", store.voiceControlActive);
        } finally {
            notices.clear(); GroqWork.net = real; BuddyActs.installed = null; PhoneService.keys = null; BuddyActs.navigationEnder = null;
            service.onDestroy(); store.settings.edit().remove("savedPlaces").commit();
        }
    }

    /**
     * 2026-12-05 18:45 (music on, 준's checked voice): guidance went to a misheard "진주보다 원래 테슬라 충전소"; then "충주보다 아울렛
     * 테슬라 충전소" was ignored (디시전 58%) and "진주 모다아울렛 슈퍼차저" took Nemotron Ultra 10 s. A place named alone within a
     * minute of the guidance this mode started is where to go instead, with no AI request; later, or a place with no name, or a
     * sentence, is the AI's as before.
     */
    @Test public void aPlaceNamedRightAfterGuidanceIsWhereToGoInstead() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        GroqWork.Net realNet = GroqWork.net;
        List<org.json.JSONObject> decisions = new ArrayList<>(); List<String> llm = new ArrayList<>();
        String[] choice = {"navigate"}; double[] confidence = {0.78};
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> {
                decisions.add(body);
                return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice[0]).put("confidence", confidence[0])));
            };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> { llm.add(url); throw new IllegalStateException("no LLM here"); };
            hear(service, "진주보다 원래 테슬라 충전소 안내해 줘.");
            assertEquals("the first is the 디시전's", 1, decisions.size());
            assertTrue("guidance to it: " + store.phoneLogText(), store.phoneLogText().contains("길안내 ‘진주보다 원래 테슬라 충전소’"));

            choice[0] = "ignore"; confidence[0] = 0.58; now += 10_000;
            hear(service, "충주보다 아울렛 테슬라 충전소");
            assertEquals("no 디시전 request for the correction", 1, decisions.size());
            assertEquals("빠른 길", VoiceControlService.lastTiming.how);
            assertTrue("guidance to the place said instead: " + store.phoneLogText(), store.phoneLogText().contains("길안내 ‘충주보다 아울렛 테슬라 충전소’"));
            assertTrue("and why, in the phone log", store.phoneLogText().contains("방금 시작한 길안내를 고쳐 말함 · ‘진주보다 원래 테슬라 충전소’ → ‘충주보다 아울렛 테슬라 충전소’"));

            now += 12_000;
            hear(service, "진주 모다아울렛 슈퍼차저");
            assertEquals("the second correction too, with no AI", 1, decisions.size());
            assertTrue(store.phoneLogText().contains("길안내 ‘진주 모다아울렛 슈퍼차저’"));
            assertTrue("no LLM", llm.isEmpty());

            // A place with no name of its own, or a sentence, is not a correction: the 디시전 judges it.
            now += 5_000;
            hear(service, "저기 주유소");
            assertEquals("‘저기 주유소’ goes to the 디시전", 2, decisions.size());
            hear(service, "저기 휴게소 있다");
            assertEquals("a sentence goes to the 디시전", 3, decisions.size());

            // More than a minute after the last guidance: the 디시전's again.
            now += 61_000;
            hear(service, "진주 모다아울렛 슈퍼차저");
            assertEquals("a minute on it is not taken as a correction", 4, decisions.size());
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /**
     * F5: Gemini 디시전 below its confidence (or not answering) is not silently nothing: the words go to the mode's free AI (Groq
     * here, a fake), through the same checks. A confident ignore asks no one. Fakes only: never Gemini.
     */
    @Test public void anUnsureDecisionGoesToTheFreeAi() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        java.util.function.Function<AppStore, String> realKey = VoiceControlService.decisionKey;
        java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, dev.jun.gyeot.core.DecisionPhone.Client> realClient = VoiceControlService.decisions;
        GroqWork.Net realNet = GroqWork.net;
        List<org.json.JSONObject> decisions = new ArrayList<>(), llm = new ArrayList<>();
        String[] choice = {"navigate"}; double[] confidence = {0.48}; boolean[] down = {false};
        try {
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> {
                decisions.add(body);
                if (down[0]) throw new java.io.IOException("timeout");
                return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice[0]).put("confidence", confidence[0])));
            };
            GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
                llm.add(new org.json.JSONObject(new String(body, java.nio.charset.StandardCharsets.UTF_8)));
                return new GroqWork.Reply(200, java.util.Map.of(), "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"do\\\",\\\"tool\\\":\\\"volume\\\",\\\"direction\\\":\\\"up\\\",\\\"say\\\":\\\"소리를 키웠어요\\\"}\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}");
            };
            VoiceControlService.stages.clear();
            hear(service, "강남역 쪽으로 좀 가 줄래");
            assertEquals("one Decisions request", 1, decisions.size());
            assertTrue("the choices now have the phone's keys", decisions.get(0).getJSONObject("questions").getJSONObject("next").getJSONObject("criteria").has("go_home"));
            assertEquals("unsure (48%): the free AI is asked, with the mode's rules", 1, llm.size());
            assertTrue("the same rules", llm.get(0).toString().contains("음성조작 모드"));
            assertTrue("named in its times: " + VoiceControlService.lastTiming.how, VoiceControlService.lastTiming.how.startsWith("디시전→"));
            assertTrue("and its act is done", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            assertTrue("the hand-off is in the phone log", store.phoneLogText().contains("디시전 확신 없음 →"));
            // A confident ignore is a judgment: no one else is asked.
            choice[0] = "ignore"; confidence[0] = 0.9; llm.clear(); VoiceControlService.stages.clear();
            hear(service, "사랑해 너를 너무 사랑해");
            assertTrue("noise judged noise costs no second request", llm.isEmpty());
            assertFalse(VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            // Decisions not answering: the words are not lost.
            down[0] = true; llm.clear();
            hear(service, "소리 좀 더 크게 해 줄래");
            assertEquals("Decisions failed: the free AI judges", 1, llm.size());
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
    }

    /** F3: a phone job's end is shown in the bubble, and one Decision stopped in is said as not done (aloud too), with where and why. */
    @Test public void aPhoneJobsEndIsSaid() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        try {
            dev.jun.gyeot.core.BuddyJobs.Job job = dev.jun.gyeot.core.BuddyJobs.start(dev.jun.gyeot.core.BuddyJobs.PHONE, "Chrome", "데스크탑 모드로 바꿔줘", System.currentTimeMillis());
            dev.jun.gyeot.core.DecisionPhone.HandBack back = new dev.jun.gyeot.core.DecisionPhone.HandBack(dev.jun.gyeot.core.DecisionPhone.HANDED_BACK + " 다음 동작을 확신하지 못했어요 · 가장 가까운 동작 ‘The goal is already achieved’ 49%.",
                "done", 0.49, new org.json.JSONObject().put("app_label", "Chrome"), List.of());
            dev.jun.gyeot.core.BuddyJobs.end(job, dev.jun.gyeot.core.BuddyJobs.State.FAILED, dev.jun.gyeot.core.DecisionPhone.plain(back), System.currentTimeMillis());
            idle();
            assertEquals("where it stopped and why, for a person", "Chrome에서 멈췄어요 · 다음에 누를 곳을 확신하지 못했어요(49%)", store.status);
            android.speech.tts.TextToSpeech voice = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertNotNull("what could not be done is said aloud", voice);
            shadowOf(voice).getOnInitListener().onInit(android.speech.tts.TextToSpeech.SUCCESS); idle();
            String stuck = shadowOf(voice).getLastSpokenText();
            assertTrue(stuck, stuck != null && stuck.contains("Chrome"));
            dev.jun.gyeot.core.BuddyJobs.Job done = dev.jun.gyeot.core.BuddyJobs.start(dev.jun.gyeot.core.BuddyJobs.PHONE, "배민", "장바구니 담아 줘", System.currentTimeMillis());
            dev.jun.gyeot.core.BuddyJobs.end(done, dev.jun.gyeot.core.BuddyJobs.State.DONE, "담았어요", System.currentTimeMillis());
            idle();
            assertTrue("a finished job is shown: " + store.status, store.status.contains("배민") && store.status.contains("끝났어요") && !store.status.contains("눌러"));
            // 2026-12-05 15:38 기록: "TradingView 일 끝났어! 눌러 봐요." was said aloud (준: "너무 말이 많아"): in the bubble only now.
            assertEquals("a finished job is not said aloud", stuck, shadowOf(voice).getLastSpokenText());
            dev.jun.gyeot.core.BuddyJobs.drop(job); dev.jun.gyeot.core.BuddyJobs.drop(done);
        } finally { service.onDestroy(); }
    }

    // ── review of the drive's fixes (ee26736): what the reviewers found ─────────────────────────────────────

    private static final String NMAP = "com.nhn.android.nmap";
    /** Naver Map guides (its ongoing navigation notice), or nothing does. */
    private static void guiding(boolean on) throws Exception {
        java.lang.reflect.Field navigating = NoticeListener.class.getDeclaredField("NAVIGATING"); navigating.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.Map<String, dev.jun.gyeot.core.Driving.Notice> notices = (java.util.Map<String, dev.jun.gyeot.core.Driving.Notice>) navigating.get(null);
        if (on) notices.put("nav", new dev.jun.gyeot.core.Driving.Notice(NMAP, android.app.Notification.CATEGORY_NAVIGATION, true, true)); else notices.clear();
        Runnable told = NoticeListener.navigationChanged; if (told != null) told.run(); idle();
    }
    /** An utterance that may come to nothing (no ⏱ line to wait for). */
    private static void say(VoiceControlService service, String words) throws Exception {
        VoiceControlService.lastTiming = null;
        ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, words));
        for (int i = 0; i < 40; i++) { Thread.sleep(10); idle(); }
    }
    private static void settle() throws Exception { for (int i = 0; i < 50; i++) { Thread.sleep(10); idle(); } }
    private static void lock(Application app, boolean on) { shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(on); }

    /**
     * A lone "응" · "네" · "예" answers a waiting question only in a quiet car (the fix that let 준's bare "응" through took any
     * one-letter yes, 어 · 엉 · 웅 too, whatever played: a song's "예~" or a recognizer's "네." in the 12 s sent the held act). And
     * a model's navigate_end for words that say nothing of what ("이제 끝내자" in a song during a drive) is asked, not done; on
     * music the question says the yes that is taken there (‘응 해 줘’). A fake AI and a fake guidance: never the network.
     */
    @Test public void aLoneYesAnswersOnlyInAQuietCar() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>(); List<String> ended = new ArrayList<>(), asked = new ArrayList<>(), keys = new ArrayList<>();
        BuddyActs.navigationEnder = pkg -> { ended.add(pkg); return true; };
        PhoneService.keys = key -> { keys.add(key); return true; };
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays; boolean[] music = {false};
        VoiceControlService.plays = context -> music[0];
        GroqWork.Net realNet = GroqWork.net; String[] answer = {"{\"act\":\"ignore\"}"};
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            asked.add(new String(body, java.nio.charset.StandardCharsets.UTF_8));
            return new GroqWork.Reply(200, java.util.Map.of(), new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject().put("message", new org.json.JSONObject().put("content", answer[0]))))
                .put("usage", new org.json.JSONObject().put("prompt_tokens", 10).put("completion_tokens", 5).put("total_tokens", 15)).toString());
        };
        VoiceControlService service = startMode(app, store, ears);
        try {
            guiding(true);
            // A quiet car, only the guidance runs: "종료해 줘." is asked about; "어" alone is no answer, "응" alone is.
            hear(service, "종료해 줘.");
            assertEquals("길안내를 끌까요? ‘응’ 하면 할게요", store.status);
            for (String w : new String[]{"어", "엉", "웅."}) { say(service, w); assertTrue("‘" + w + "’ alone is not a yes", ended.isEmpty()); assertTrue("the question still waits", service.asking()); }
            hear(service, "응");
            assertEquals("a lone 응 in a quiet car is the yes", List.of(NMAP), ended);

            // A song plays: its "이제 끝내자" goes to the model, which reads it as the end of the guidance. Asked, not done.
            ended.clear(); music[0] = true; answer[0] = "{\"act\":\"do\",\"tool\":\"navigate_end\",\"say\":\"길안내 끌게요\"}";
            hear(service, "이제 끝내자");
            assertEquals("the model was asked", 1, asked.size());
            assertTrue("the guidance is not ended on a lyric: " + store.status, ended.isEmpty());
            assertEquals("asked, with the yes that is taken on music", "길안내를 끌까요? ‘응 해 줘’ 하면 할게요", store.status);
            for (String w : new String[]{"예", "네.", "응", "어", "예~"}) { say(service, w); assertTrue("on music a lone ‘" + w + "’ is the song's or the recognizer's", ended.isEmpty()); assertTrue(service.asking()); }
            // The navigation voice was speaking: its sound is no yes either.
            music[0] = false; ReflectionHelpers.setField(service, "navSpeaking", true);
            say(service, "네"); assertTrue("not while the navigation voice speaks", ended.isEmpty());
            ReflectionHelpers.setField(service, "navSpeaking", false); music[0] = true;
            hear(service, "응 해 줘");
            assertEquals("the longer yes ends it", List.of(NMAP), ended);

            // The guidance named ("내비 좀 꺼 줄래" is the model's to read): done with no question.
            ended.clear();
            hear(service, "네이버 지도 길안내 좀 꺼 줄래");
            assertEquals("named: at once", List.of(NMAP), ended);

            // A radio's "홈으로!": the free model answered phone_key home (tools/voice_control_eval.py). While something plays a
            // name with no order in it is dropped quietly, never asked (준: "이거 안 뜨게 해줘, 쓸데없는 경우에 물어봐": "홈 화면으로
            // 갈까요?" over YouTube Music's queue); "홈 화면으로 좀 가 줄래" is an order and is done.
            answer[0] = "{\"act\":\"do\",\"tool\":\"phone_key\",\"key\":\"home\",\"say\":\"홈 화면으로 이동했어요\"}";
            hear(service, "홈으로!");
            assertTrue("home is not pressed on a name alone: " + store.status, keys.isEmpty());
            assertFalse("and not asked: " + store.status, service.asking() || store.status.contains("까요"));
            hear(service, "홈 화면으로 좀 가 줄래");
            assertEquals("an order is done", List.of("home"), keys);
        } finally {
            guiding(false); GroqWork.net = realNet; VoiceControlService.plays = realPlays; BuddyActs.navigationEnder = null; PhoneService.keys = null; service.onDestroy();
        }
    }

    /**
     * A question said aloud hushes the microphone only while its voice really plays (0.4.714 hushed from the asking, the phone's
     * voice engine not ready yet, and the "응" said at once was dropped: CI's aLoneYesAnswersOnlyInAQuietCar and
     * theLogsCommandsNeedNoModel). Its voice heard back after it ended, cut where the recognizer split it, is no command either,
     * and the question still waits for the yes. A fake voice engine (Robolectric's): nothing is played.
     */
    @Test public void theQuestionsOwnVoiceIsNoCommand() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>(); List<String> ended = new ArrayList<>();
        BuddyActs.navigationEnder = pkg -> { ended.add(pkg); return true; };
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        VoiceControlService.plays = context -> false;
        VoiceControlService service = startMode(app, store, ears);
        try {
            guiding(true);
            hear(service, "종료해 줘.");
            assertEquals("길안내를 끌까요? ‘응’ 하면 할게요", store.status);
            android.speech.tts.TextToSpeech voice = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertNotNull("the question is said aloud", voice);
            // Asked, the voice engine not ready yet: nothing is hushed (it may take seconds to start, or never).
            long hush = ReflectionHelpers.<Long>getField(service, "hushUntil");
            assertTrue("no hush before the voice plays", hush <= android.os.SystemClock.uptimeMillis());
            // Robolectric's engine "speaks" at once (onStart, then onDone on the main looper).
            shadowOf(voice).getOnInitListener().onInit(android.speech.tts.TextToSpeech.SUCCESS); idle();
            assertEquals("said as a sentence", "길안내를 끌까요? 응 하시면 할게요", shadowOf(voice).getLastSpokenText());
            // Playing (said again: the listener as a real engine calls it): what the microphone hears is the question.
            shadowOf(voice).getUtteranceProgressListener().onStart("voice-control-question"); idle();
            say(service, "응");
            assertTrue("heard while the question plays: no yes", ended.isEmpty());
            assertTrue("the question still waits", service.asking());
            shadowOf(voice).getUtteranceProgressListener().onDone("voice-control-question"); idle();
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600)); idle();
            // Its voice heard back a moment after it ended, split where the recognizer split it.
            say(service, "길안내를 끌까요 응 하시면 할 게");
            assertTrue("the question's own voice is no command", ended.isEmpty());
            assertTrue("and the question still waits", service.asking());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("질문 소리라 무시함"));
            hear(service, "응");
            assertEquals("the yes after it ends the guidance", List.of(NMAP), ended);
        } finally {
            guiding(false); VoiceControlService.plays = realPlays; BuddyActs.navigationEnder = null; service.onDestroy();
        }
    }

    /**
     * Nothing of the mode is drawn over the lock screen: the screen watch moved only the model button, and the bubble (an
     * accessibility overlay: 듣는 중 with its moving bars) stayed over the keyguard until some answer came. The model menu does
     * not open behind the keyguard (it would hold every later line back). Unlocked, the bubble is back with what goes on now.
     */
    @Test public void nothingOfTheModeOverTheLockScreen() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).commit();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        ActivityController<VoiceControlModelActivity> menu = null;
        try {
            settle();
            VoiceControlBubble bubble = service.bubble(); VoiceControlModelButton button = service.modelButton();
            assertNotNull(bubble); assertNotNull(button);
            assertTrue("the bubble and the button while the mode runs", bubble.shown() && button.shown());
            service.show("루리웹 열었어요", ""); idle();
            assertEquals("루리웹 열었어요", bubble.line().getText().toString());

            lock(app, true); app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF)); idle();
            assertFalse("the button leaves", button.shown());
            assertFalse("and the bubble (it stayed over the keyguard)", bubble.shown());
            app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle();
            assertFalse("still locked: still away", bubble.shown() || button.shown());

            Intent next; while ((next = shadowOf(app).getNextStartedActivity()) != null) {}
            hear(service, "모델 변경 메뉴 띄워줘.");
            while ((next = shadowOf(app).getNextStartedActivity()) != null)
                assertNotEquals("no model menu behind the keyguard", VoiceControlModelActivity.class.getName(), next.getComponent() == null ? "" : next.getComponent().getClassName());
            assertTrue("said where it can be seen: " + notified(app), notified(app).contains("잠금을 풀면"));
            assertFalse(bubble.shown());

            lock(app, false); app.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT)); idle();
            assertTrue("unlocked: both are back", bubble.shown() && button.shown());
            assertEquals("with what goes on now, not the line it left with", "듣는 중", bubble.line().getText().toString());

            // Locked with the model menu open: the menu closes (behind the keyguard it would hold every later line back).
            menu = Robolectric.buildActivity(VoiceControlModelActivity.class, new Intent(app, VoiceControlModelActivity.class).putExtra(VoiceControlModelActivity.AT, new int[]{600, 900, 200, 120})).setup(); idle();
            assertNotNull(VoiceControlModelActivity.open);
            lock(app, true); app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF)); idle();
            assertNull("the menu does not stay open behind the keyguard", VoiceControlModelActivity.open);
            assertTrue(menu.get().isFinishing());
            service.show("집으로 안내할게요", ""); idle();
            assertEquals("a line on the lock screen is in the notification", "집으로 안내할게요", notified(app));
        } finally { lock(app, false); service.onDestroy(); phoneService(null); if (menu != null) try { menu.destroy(); } catch (RuntimeException over) {} }
    }

    /**
     * While the model menu is open the bubble stays away from its card. A line said then goes to the mode's notification (it
     * was marked shown and was nowhere but the phone log), and a question that waits for a yes closes the menu and is asked in
     * the bubble (unseen, its 12 s ran and a "응" from anyone did the act). A menu opened over a waiting question drops it.
     */
    @Test public void whatIsSaidWhileTheModelMenuIsOpen() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).commit();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        List<FakeEar> ears = new ArrayList<>(); List<String> ended = new ArrayList<>();
        BuddyActs.navigationEnder = pkg -> { ended.add(pkg); return true; };
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        VoiceControlService.plays = context -> false;
        VoiceControlService service = startMode(app, store, ears);
        ActivityController<VoiceControlModelActivity> menu = null, again = null;
        try {
            settle();
            VoiceControlBubble bubble = service.bubble(); assertNotNull(bubble); assertTrue(bubble.shown());
            Intent open = new Intent(app, VoiceControlModelActivity.class).putExtra(VoiceControlModelActivity.AT, new int[]{600, 900, 200, 120});
            menu = Robolectric.buildActivity(VoiceControlModelActivity.class, open).setup(); idle();
            assertNotNull("the menu is open", VoiceControlModelActivity.open);
            assertFalse("the bubble stays away from the menu's card", bubble.shown());

            service.show("소리를 키웠어요", ""); idle();
            assertFalse(bubble.shown());
            assertEquals("the line is in the notification meanwhile", "소리를 키웠어요", notified(app));
            assertNotNull("an answer does not close the menu", VoiceControlModelActivity.open);

            guiding(true);
            hear(service, "종료해 줘.");
            assertTrue("a question closes the menu", menu.get().isFinishing());
            assertNull(VoiceControlModelActivity.open);
            assertTrue("and is asked in the bubble", bubble.shown());
            assertEquals("길안내를 끌까요? ‘응’ 하면 할게요", bubble.line().getText().toString());
            assertTrue(service.asking());

            // The menu opened over the waiting question (the button tapped): the question goes with the bubble, and so does its act.
            again = Robolectric.buildActivity(VoiceControlModelActivity.class, open).setup(); idle();
            assertFalse(bubble.shown());
            assertFalse("no act is held unseen", service.asking());
            say(service, "응");
            assertTrue("a yes to a question nobody sees does nothing", ended.isEmpty());
        } finally {
            guiding(false); VoiceControlService.plays = realPlays; BuddyActs.navigationEnder = null;
            service.onDestroy(); phoneService(null);
            for (ActivityController<VoiceControlModelActivity> a : java.util.Arrays.asList(menu, again)) if (a != null) try { a.destroy(); } catch (RuntimeException over) {}
        }
    }

    /**
     * 화면 녹화's veil: the model button is off the screen the moment the veil goes up (RecordControl.clearThen writes frames
     * about 120 ms later; the button followed only a later store.changed, so it was in a recording's first frames).
     */
    @Test public void theModelButtonLeavesAsARecordingsVeilGoesUp() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).commit();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        try {
            settle();
            VoiceControlModelButton button = service.modelButton(); assertNotNull(button); assertTrue(button.shown());
            RecordControl.clearThen(app, () -> {});
            assertTrue(RecordControl.veiled());
            assertFalse("gone at once, before any frame is written", button.shown());
            RecordControl.unveil();
            assertTrue("back when nothing is written", button.shown());
            service.onDestroy(); idle();
            RecordControl.clearThen(app, () -> {}); RecordControl.unveil();
            assertFalse("the ended mode follows no veil", button.shown());
        } finally { RecordControl.unveil(); try { service.onDestroy(); } catch (RuntimeException alreadyOver) {} phoneService(null); }
    }

    private static android.view.accessibility.AccessibilityNodeInfo node(String text, boolean clickable, int top) {
        android.view.accessibility.AccessibilityNodeInfo n = android.view.accessibility.AccessibilityNodeInfo.obtain();
        n.setPackageName(NMAP); n.setClassName("android.widget.TextView"); n.setBoundsInScreen(new Rect(80, top, 1000, top + 120)); n.setVisibleToUser(true); n.setEnabled(true); n.setClickable(clickable);
        if (text != null) n.setText(text);
        return n;
    }
    private static android.view.accessibility.AccessibilityNodeInfo with(android.view.accessibility.AccessibilityNodeInfo parent, android.view.accessibility.AccessibilityNodeInfo... kids) {
        for (android.view.accessibility.AccessibilityNodeInfo k : kids) ((org.robolectric.shadows.ShadowAccessibilityNodeInfo) shadowOf(parent)).addChild(k);
        return parent;
    }
    /**
     * The confirm after ‘안내종료’ ("안내를 종료할까요?" → 종료): on a map screen the start button's matcher (begins with a label,
     * or holds it; the lowest wins) took "예상 도착 21:40", "신월네거리", "네이버 예약" and "경로 확인" for 예 · 네 · 확인 and
     * pressed the lowest. For the confirm only a clickable node whose whole words are the answer, the first one.
     */
    @Test public void theConfirmAfterEndingGuidanceIsTheDialogsOwnButton() {
        java.util.function.Supplier<android.view.accessibility.AccessibilityNodeInfo> map = () -> with(node(null, false, 0),
            node("신월네거리", true, 300), node("경로 확인", true, 500),
            with(node(null, false, 900), node("안내를 종료할까요?", false, 900), node("취소", true, 1040), node("종료", true, 1040)),
            node("네이버 예약", true, 1700), node("예상 도착 21:40", true, 2000));
        PhoneService.StartButton old = PhoneService.startIn(map.get(), BuddyActs.NAV_END_YES, new ArrayList<>(), false);
        assertNotNull(old); assertEquals("(the start button's way pressed this)", "예상 도착 21:40", old.label());
        PhoneService.StartButton found = PhoneService.startIn(map.get(), BuddyActs.NAV_END_YES, new ArrayList<>(), true);
        assertNotNull("the dialog's own button is found", found);
        assertEquals("종료", found.label());
        assertEquals(1040, found.bounds().top);
        // No confirm on the screen: nothing on the map is pressed in its place (a bare, unclickable "예" is not a button).
        android.view.accessibility.AccessibilityNodeInfo plain = with(node(null, false, 0), node("신월네거리", true, 300), node("경로 확인", true, 500), node("예상 도착 21:40", true, 2000), node("네", false, 2200));
        assertNull("nothing else is taken for it", PhoneService.startIn(plain, BuddyActs.NAV_END_YES, new ArrayList<>(), true));
        assertEquals("the labels the pure checks use", List.of("종료", "확인", "예", "네", "안내종료", "종료하기"), BuddyActs.NAV_END_YES);
        // 안내시작 is still found by its beginning, counting down.
        android.view.accessibility.AccessibilityNodeInfo start = with(node(null, false, 0), node("모의 안내 시작", true, 300), node("안내시작 3", true, 2000));
        assertEquals("안내시작 3", PhoneService.startIn(start, PhoneService.NAVER_START, new ArrayList<>(), false).label());
    }

    /**
     * F4, the button (준: "버튼 만들어"; the handle is only pulled, no notification action): while the mode runs a small pill with
     * the model's name and ⌄ sits under the handle in the bubble's column: its own window, 44dp tall to the touch, never over
     * the handle (pulled out too) or the bubble (one line or two); a tap whose finger moves a little (the handle's long press
     * failed on exactly that) opens the one ModelPopover there; a choice is used from the next utterance and the pill's name
     * changes; it leaves on the lock screen, while a phone job runs, and with the mode. Pictures: build/vc-phone.
     */
    private void modelButton(String suffix) throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        EdgeButton edge = new EdgeButton(phone, store); edge.refresh(); idle();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        try {
            for (int i = 0; i < 50; i++) { Thread.sleep(10); idle(); }
            VoiceControlModelButton button = service.modelButton();
            assertNotNull("the mode has a model button of its own", button);
            assertTrue("shown while the mode runs", button.shown());
            float d = app.getResources().getDisplayMetrics().density;
            int screenW = app.getResources().getDisplayMetrics().widthPixels, screenH = app.getResources().getDisplayMetrics().heightPixels;
            int[] spot = {1, store.settings.getInt("edgeY", Math.round(screenH / 3f)), Math.round(28 * d), Math.round(EdgeButton.HEIGHT_DP * d)};
            WindowManager.LayoutParams p = button.params();
            assertEquals("the accessibility service's overlay, as the bubble", WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, p.type);
            assertEquals("the model button accepts its own touches", 0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            assertTrue("only on itself", (p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0 && (p.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);
            assertEquals("a 44dp touch target", Math.round(44 * d), p.height);
            assertTrue("a small pill, not a bar: " + p.width / d + "dp", p.width >= Math.round(64 * d) && p.width <= Math.round(170 * d));
            String model = button.name().getText().toString();
            assertFalse("the model's short name on it", model.isBlank() || model.equals("AI 고르기"));
            assertTrue(String.valueOf(button.view().getContentDescription()).contains("모델"));
            Rect at = button.onScreen(screenW), handle = new Rect(screenW - spot[2], spot[1], screenW, spot[1] + spot[3]);
            Rect pulled = new Rect(handle.left - Math.round(96 * d), handle.top, handle.right, handle.bottom);
            assertFalse("never on the handle: " + at + " vs " + handle, Rect.intersects(at, handle));
            assertFalse("nor where the handle stretches when pulled", Rect.intersects(at, pulled));
            assertTrue("right by the handle (under it, or above near the bottom)", at.top == handle.bottom + Math.round(2 * d) || at.bottom == handle.top - Math.round(2 * d));
            assertTrue("on the screen", at.left >= 0 && at.right <= screenW && at.top >= 0 && at.bottom <= screenH);

            // With a one-line and a two-line bubble: never under either, and it does not move.
            VoiceControlBubble bubble = new VoiceControlBubble(phone, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
            bubble.beside(true, spot[1], spot[2], spot[3]);
            View h = edge.handle(); h.measure(View.MeasureSpec.makeMeasureSpec(spot[2], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(spot[3], View.MeasureSpec.EXACTLY)); h.layout(0, 0, spot[2], spot[3]);
            View pillView = button.view(); pillView.measure(View.MeasureSpec.makeMeasureSpec(p.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(p.height, View.MeasureSpec.EXACTLY)); pillView.layout(0, 0, p.width, p.height);
            String[][] lines = {{"one_line", "루리웹 열었어요"}, {"two_lines", VoiceControl.confirmQuestion(new org.json.JSONObject().put("tool", "phone_job").put("app", "카카오톡").put("request", "엄마한테 오늘 저녁 늦는다고 보내 줘"), true)}};
            for (String[] line : lines) {
                bubble.say(line[1], "");
                View pill = bubble.view(); pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); pill.layout(0, 0, pill.getMeasuredWidth(), pill.getMeasuredHeight());
                if (line[0].equals("two_lines")) {
                    assertEquals("a two-line answer", 2, bubble.line().getLayout().getLineCount());
                    // The longest question (on music it asks for ‘응 해 줘’): whole, its yes not cut off.
                    assertTrue(line[1], line[1].endsWith("‘응 해 줘’ 하면 할게요"));
                    assertEquals("nothing cut off", 0, bubble.line().getLayout().getEllipsisCount(1));
                }
                WindowManager.LayoutParams bp = bubble.params();
                Rect said = new Rect(screenW - bp.x - pill.getMeasuredWidth(), bp.y, screenW - bp.x, bp.y + pill.getMeasuredHeight());
                assertFalse("never under the bubble (" + line[0] + "): " + at + " vs " + said, Rect.intersects(at, said));
                assertEquals("it stays where it is whatever the bubble says", at, button.onScreen(screenW));
                int pad = Math.round(16 * d), top = Math.min(said.top, Math.min(handle.top, at.top)) - pad, bottom = Math.max(said.bottom, Math.max(handle.bottom, at.bottom)) + pad, left = Math.max(0, Math.min(said.left, at.left) - pad);
                Bitmap picture = Bitmap.createBitmap(screenW - left, bottom - top, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(picture); c.drawColor(0xffe9e6df);
                c.save(); c.translate(handle.left - left, handle.top - top); h.draw(c); c.restore();
                c.save(); c.translate(said.left - left, said.top - top); pill.draw(c); c.restore();
                c.save(); c.translate(at.left - left, at.top - top); pillView.draw(c); c.restore();
                try (FileOutputStream o = new FileOutputStream(shot("model_button" + suffix + "_" + line[0] + ".png"))) { picture.compress(Bitmap.CompressFormat.PNG, 100, o); }
            }
            bubble.close();

            // A tap as a finger makes it: down, a few dp of movement, up (the handle's long press died on this).
            View v = button.view(); assertTrue(v.isAttachedToWindow() || v.getWidth() > 0);
            float cx = p.width / 2f, cy = p.height / 2f; long t = SystemClock.uptimeMillis();
            Intent next; while ((next = shadowOf(app).getNextStartedActivity()) != null) {}
            send(v, MotionEvent.ACTION_DOWN, cx, cy, t); send(v, MotionEvent.ACTION_MOVE, cx + 3 * d, cy + 2 * d, t + 30); send(v, MotionEvent.ACTION_MOVE, cx + 6 * d, cy - 3 * d, t + 60); send(v, MotionEvent.ACTION_UP, cx + 6 * d, cy - 3 * d, t + 90);
            Intent opened = null;
            while ((next = shadowOf(app).getNextStartedActivity()) != null) {
                String name = next.getComponent() == null ? "" : next.getComponent().getClassName();
                assertNotEquals("a tap on the button is never a pull", QuickVoiceActivity.class.getName(), name);
                if (name.equals(VoiceControlModelActivity.class.getName())) opened = next;
            }
            assertNotNull("the tap opens the model menu", opened);
            int[] where = opened.getIntArrayExtra(VoiceControlModelActivity.AT);
            assertArrayEquals("at the button", new int[]{at.left, at.top, at.width(), at.height()}, where);
            VoiceControlModelActivity a = Robolectric.buildActivity(VoiceControlModelActivity.class, opened).setup().get(); idle();
            assertNotNull("ModelPopover (the one model menu)", a.menu());
            PopupWindow menu = a.menu().window(); assertTrue(menu.isShowing());
            View card = menu.getContentView(); card.measure(View.MeasureSpec.makeMeasureSpec(menu.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
            int[] xy = a.menu().position(menu.getWidth(), menu.getHeight());
            Rect cardAt = new Rect(xy[0], xy[1], xy[0] + menu.getWidth(), xy[1] + menu.getHeight());
            assertFalse("the card is beside its button, never over it: " + cardAt + " vs " + at, Rect.intersects(cardAt, at));
            assertTrue("the card is on the screen", cardAt.top >= 0 && cardAt.bottom <= screenH && cardAt.left >= 0 && cardAt.right <= screenW);
            Bitmap b = Bitmap.createBitmap(Math.max(1, card.getWidth()), Math.max(1, card.getHeight()), Bitmap.Config.ARGB_8888); card.draw(new Canvas(b));
            try (FileOutputStream o = new FileOutputStream(shot("model_menu_from_button" + suffix + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            card = aiPage(menu);
            View twenty = PopupMenuTests.find(card, x -> x instanceof TextView tv && tv.getText().toString().equals("GPT OSS 20B") && x.isShown());
            assertNotNull("GPT OSS 20B listed", twenty);
            View row = twenty; while (row != null && !row.hasOnClickListeners()) row = (View) row.getParent();
            assertNotNull(row); row.performClick(); idle();
            assertEquals("used from the next utterance", "openai/gpt-oss-20b", ScopedModels.voiceControl(store).model(WorkBook.GROQ));
            assertTrue("the choice is told to the mode", started(services(app), VoiceControlService.class, VoiceControlService.MODEL));
            service.onStartCommand(new Intent(app, VoiceControlService.class).setAction(VoiceControlService.MODEL), 0, 2);
            for (int i = 0; i < 50 && !"GPT OSS 20B".contentEquals(button.name().getText()); i++) { Thread.sleep(10); idle(); }
            assertEquals("the button names the new model", "GPT OSS 20B", button.name().getText().toString());
            assertTrue("and the mode says so: " + store.status, store.status.contains("다음 말부터"));

            // A finger that leaves the button opens nothing.
            send(v, MotionEvent.ACTION_DOWN, cx, cy, t + 500); send(v, MotionEvent.ACTION_MOVE, cx - 120 * d, cy + 90 * d, t + 560); send(v, MotionEvent.ACTION_UP, cx - 120 * d, cy + 90 * d, t + 600);
            while ((next = shadowOf(app).getNextStartedActivity()) != null) assertNotEquals(VoiceControlModelActivity.class.getName(), next.getComponent() == null ? "" : next.getComponent().getClassName());

            // It leaves while a phone job taps the screen, and comes back; it goes with the mode.
            PhoneService.gate.arm(); store.changed(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));
            assertFalse("away while phone control runs", button.shown());
            PhoneService.gate.stop(); store.changed(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));
            assertTrue("back after it", button.shown());
            service.onDestroy(); idle();
            assertFalse("gone with the mode", button.shown());
        } finally { PhoneService.gate.stop(); try { service.onDestroy(); } catch (RuntimeException alreadyOver) {} edge.close(); phoneService(null); }
    }
    @Test public void aModelButtonOfItsOwnOnAPhone() throws Exception { modelButton("_phone"); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void aModelButtonOfItsOwnOnAnUnfoldedFold() throws Exception { modelButton("_fold"); }

    /**
     * The bubble goes where the handle goes (준, 2026-12-06 17:34 over the AI 브라우저's talk: "듣는 중 버튼이 안 움직여져"): 준 dragged
     * the handle up the edge three times; the model button followed each time and 듣는 중 stayed where the handle had been when
     * the mode began, over the text 준 was reading. Now both follow, while the handle is dragged and when it is let go, and a
     * bubble that is away (the model menu, the lock screen) comes back at the handle. Pictures: build/vc-phone/bubble_follows_*.
     */
    private void follows(String suffix) throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        store.settings.edit().putBoolean("edgeButton", true).putBoolean("edgeRight", true).commit();
        PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
        phoneService(phone);
        EdgeButton edge = new EdgeButton(phone, store); edge.refresh(); idle();
        // The service's own handle, as on the phone: PhoneService.edgeSpot reads where it is while it is dragged.
        ReflectionHelpers.setField(phone, "edge", edge);
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        try {
            for (int i = 0; i < 50; i++) { Thread.sleep(10); idle(); }
            VoiceControlBubble bubble = service.bubble(); VoiceControlModelButton button = service.modelButton();
            assertNotNull("the mode's bubble", bubble); assertNotNull("its model button", button);
            assertTrue("both shown", bubble.shown() && button.shown());
            float d = app.getResources().getDisplayMetrics().density;
            int screenW = app.getResources().getDisplayMetrics().widthPixels, screenH = app.getResources().getDisplayMetrics().heightPixels;
            View pill = bubble.view(), h = edge.handle();
            // Where each is on the screen now: the handle's strip, the bubble's pill, the button's window.
            java.util.function.Supplier<Rect[]> where = () -> {
                int[] at = edge.spot();
                pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
                WindowManager.LayoutParams bp = bubble.params();
                return new Rect[]{new Rect(screenW - at[2], at[1], screenW, at[1] + at[3]),
                    new Rect(screenW - bp.x - pill.getMeasuredWidth(), bp.y, screenW - bp.x, bp.y + pill.getMeasuredHeight()), button.onScreen(screenW)};
            };
            java.util.function.BiConsumer<String, Rect[]> together = (when, r) -> {
                assertEquals("the bubble's middle on the handle's (" + when + "): " + r[1] + " vs " + r[0], r[0].centerY(), r[1].centerY(), 1.5f);
                assertTrue("the button right by the handle (" + when + "): " + r[2] + " vs " + r[0], r[2].top == r[0].bottom + Math.round(2 * d) || r[2].bottom == r[0].top - Math.round(2 * d));
                assertFalse("the bubble never on the handle (" + when + ")", Rect.intersects(r[1], r[0]));
                assertFalse("nor on the button (" + when + "): " + r[1] + " vs " + r[2], Rect.intersects(r[1], r[2]));
                assertTrue("on the screen (" + when + ")", r[1].top >= 0 && r[1].bottom <= screenH && r[2].top >= 0 && r[2].bottom <= screenH);
            };
            Rect[] start = where.get();
            together.accept("as the mode begins", start);

            // Dragged up the edge, as in the recording: the finger moves the handle; the bubble and the button come along.
            long t = SystemClock.uptimeMillis(); float x = 12, y = 40;
            send(h, MotionEvent.ACTION_DOWN, x, y, t);
            send(h, MotionEvent.ACTION_MOVE, x, y - 90 * d, t + 30);
            Rect[] dragging = where.get();
            assertEquals("the handle goes with the finger", start[0].top - Math.round(90 * d), dragging[0].top, 2);
            together.accept("while it is dragged", dragging);
            assertNotEquals("the bubble left where the mode began", start[1].top, dragging[1].top);
            send(h, MotionEvent.ACTION_MOVE, x, y - 160 * d, t + 60);
            send(h, MotionEvent.ACTION_UP, x, y - 160 * d, t + 90);
            Rect[] up = where.get();
            assertEquals("let go 160dp higher", start[0].top - Math.round(160 * d), up[0].top, 2);
            assertEquals("where it was let go is kept", up[0].top, store.settings.getInt("edgeY", -1));
            together.accept("let go higher", up);
            assertTrue("both still shown", bubble.shown() && button.shown());

            // Down again, past where it began; whatever the bubble says (an answer, a two-line question) it is at the handle.
            send(h, MotionEvent.ACTION_DOWN, x, y, t + 400);
            send(h, MotionEvent.ACTION_MOVE, x, y + 280 * d, t + 430);
            bubble.say(VoiceControl.confirmQuestion(new org.json.JSONObject().put("tool", "phone_job").put("app", "카카오톡").put("request", "엄마한테 오늘 저녁 늦는다고 보내 줘"), true), "");
            send(h, MotionEvent.ACTION_MOVE, x, y + 300 * d, t + 460);
            send(h, MotionEvent.ACTION_UP, x, y + 300 * d, t + 490);
            Rect[] down = where.get();
            assertEquals("let go 300dp lower", up[0].top + Math.round(300 * d), down[0].top, 2);
            together.accept("let go lower, with a two-line question", down);
            bubble.rest();

            // Away (the model menu, the lock screen), it learns the handle's new place and comes back there.
            bubble.close(); assertFalse(bubble.shown());
            send(h, MotionEvent.ACTION_DOWN, x, y, t + 900);
            send(h, MotionEvent.ACTION_MOVE, x, y - 120 * d, t + 930);
            send(h, MotionEvent.ACTION_UP, x, y - 120 * d, t + 960);
            assertFalse("not shown by the move itself", bubble.shown());
            assertTrue(bubble.back());
            Rect[] back = where.get();
            assertEquals("the handle 120dp higher", down[0].top - Math.round(120 * d), back[0].top, 2);
            together.accept("back from being away", back);

            // The picture: the right side of the screen as the mode began, and after the first drag.
            h.measure(View.MeasureSpec.makeMeasureSpec(start[0].width(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(start[0].height(), View.MeasureSpec.EXACTLY)); h.layout(0, 0, start[0].width(), start[0].height());
            WindowManager.LayoutParams p = button.params(); View b = button.view();
            b.measure(View.MeasureSpec.makeMeasureSpec(p.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(p.height, View.MeasureSpec.EXACTLY)); b.layout(0, 0, p.width, p.height);
            pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); pill.layout(0, 0, pill.getMeasuredWidth(), pill.getMeasuredHeight());
            int col = Math.round(220 * d), top = Math.max(0, up[0].top - Math.round(40 * d)), bottom = Math.min(screenH, start[2].bottom + Math.round(40 * d));
            Bitmap picture = Bitmap.createBitmap(col * 2 + Math.round(12 * d), bottom - top, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(picture); c.drawColor(Color.WHITE);
            Rect[][] shown = {start, up};
            for (int i = 0; i < shown.length; i++) {
                int left = i * (col + Math.round(12 * d));
                android.graphics.Paint paper = new android.graphics.Paint(); paper.setColor(0xffe9e6df); c.drawRect(left, 0, left + col, bottom - top, paper);
                Rect[] r = shown[i]; View[] views = {h, pill, b};
                for (int k = 0; k < 3; k++) { c.save(); c.translate(left + col - (screenW - r[k].left), r[k].top - top); views[k].draw(c); c.restore(); }
            }
            try (FileOutputStream o = new FileOutputStream(shot("bubble_follows" + suffix + ".png"))) { picture.compress(Bitmap.CompressFormat.PNG, 100, o); }
        } finally { try { service.onDestroy(); } catch (RuntimeException alreadyOver) {} ReflectionHelpers.setField(phone, "edge", null); edge.close(); phoneService(null); }
    }
    @Test public void theBubbleFollowsTheHandleOnAPhone() throws Exception { follows("_phone"); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void theBubbleFollowsTheHandleOnAnUnfoldedFold() throws Exception { follows("_fold"); }

    // ── 되묻는 말의 Sulafat 녹음 (준: "디시전 되묻는 프리셋 음성은 Sulafat gemini-3.1-flash-tts-preview 이걸로 녹음해줘. 들퍼레 앱에서
    // 자동 저장되게") ─────────────────────────────────────────────────────────────────────────────────────────────────

    private static void until(java.util.function.BooleanSupplier done, String what) throws Exception {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) { Thread.sleep(10); idle(); }
        assertTrue(what, done.getAsBoolean());
    }
    private static GroqWork.Net groqSays(String[] answer) {
        return (url, type, body, timeoutMs, cancel) -> new GroqWork.Reply(200, java.util.Map.of(), new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject().put("message", new org.json.JSONObject().put("content", answer[0]))))
            .put("usage", new org.json.JSONObject().put("prompt_tokens", 10).put("completion_tokens", 5).put("total_tokens", 15)).toString());
    }
    private static AskClips.Made sulafat(String said) { return new AskClips.Made(200, "", new dev.jun.gyeot.core.GeminiSpeech.Audio(new byte[24000 * 2], 24000)); }

    /**
     * The mode's start records the fixed questions in Sulafat in the background, one request each, and keeps them as WAV files in
     * the app; a question whose clip is saved is played as the guidance voice (not the phone's voice), the microphone hushed while
     * it plays; a question with a name in it is said by the phone's voice the first time and recorded for the next time, when its
     * clip plays.
     */
    @Test public void questionsAreSaidInSulafatOnceSaved() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        AskClips.reset(); deleteAll(AskClips.dir(app));
        List<String> made = java.util.Collections.synchronizedList(new ArrayList<>()); List<String> keysUsed = java.util.Collections.synchronizedList(new ArrayList<>());
        AskClips.keys = () -> "test-gemini-key"; AskClips.online = c -> true; AskClips.spacing = 0;
        AskClips.fetch = (key, said) -> { keysUsed.add(key); made.add(said); return sulafat(said); };
        List<FakeEar> ears = new ArrayList<>(); List<String> ended = new ArrayList<>(), keys = new ArrayList<>();
        BuddyActs.navigationEnder = pkg -> { ended.add(pkg); return true; };
        PhoneService.keys = key -> { keys.add(key); return true; };
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        boolean[] music = {false};
        VoiceControlService.plays = context -> music[0];
        GroqWork.Net realNet = GroqWork.net; String[] answer = {"{\"act\":\"ignore\"}"};
        GroqWork.net = groqSays(answer);
        VoiceControlService service = startMode(app, store, ears);
        try {
            List<String> presets = dev.jun.gyeot.core.AskVoice.presets();
            until(() -> AskClips.count()[0] == presets.size(), "every preset saved: " + AskClips.count()[0] + "/" + presets.size());
            assertEquals("each preset recorded once, the likeliest first", presets, new ArrayList<>(made));
            assertTrue("with the user's Gemini key", keysUsed.stream().allMatch("test-gemini-key"::equals));
            File[] wavs = AskClips.dir(app).listFiles();
            assertEquals("kept in the app", presets.size(), wavs.length);
            for (File w : wavs) {
                byte[] head = new byte[12]; try (java.io.FileInputStream in = new java.io.FileInputStream(w)) { assertEquals(12, in.read(head)); }
                assertEquals("a WAV file", "RIFF", new String(head, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
            }
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("질문 음성 저장 (Sulafat) · 지금 앱을 닫을까요? 응 하시면 할게요"));

            // A question whose clip is saved: the clip plays as the guidance voice; the phone's voice says nothing.
            guiding(true);
            File clip = new File(AskClips.dir(app), dev.jun.gyeot.core.AskVoice.file("길안내를 끌까요? 응 하시면 할게요"));
            org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(org.robolectric.shadows.util.DataSource.toDataSource(clip.getPath()), new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2500, 0));
            hear(service, "종료해 줘.");
            assertEquals("길안내를 끌까요? ‘응’ 하면 할게요", store.status);
            idle();
            android.media.MediaPlayer player = service.clipPlayer();
            assertNotNull("its saved clip plays", player);
            assertEquals(org.robolectric.shadows.util.DataSource.toDataSource(clip.getPath()), shadowOf(player).getDataSource());
            assertEquals(org.robolectric.shadows.ShadowMediaPlayer.State.STARTED, shadowOf(player).getState());
            assertNull("not the phone's voice", org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("질문을 소리로 (Sulafat) · 길안내를 끌까요? 응 하시면 할게요"));
            long hush = ReflectionHelpers.<Long>getField(service, "hushUntil");
            assertTrue("hushed while it plays", hush > android.os.SystemClock.uptimeMillis() + 2000);
            say(service, "응");
            assertTrue("heard while the clip plays: no yes", ended.isEmpty());
            assertTrue(service.asking());
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(3000)); idle();
            assertNull("played to its end", service.clipPlayer());
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600)); idle();
            hear(service, "응");
            assertEquals("the yes after it ends the guidance", List.of(NMAP), ended);
            guiding(false);

            // A question with a name in it (a call while a song plays waits for its yes): the phone's voice this once, recorded
            // right after.
            made.clear(); music[0] = true;
            answer[0] = "{\"act\":\"do\",\"tool\":\"call\",\"who\":\"엄마\",\"say\":\"엄마에게 전화할게요\"}";
            hear(service, "엄마한테 전화 좀 해 줘");
            assertEquals("엄마에게 전화 걸까요? ‘응 해 줘’ 하면 할게요", store.status);
            android.speech.tts.TextToSpeech voice = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertNotNull("no clip yet: the phone's voice says it", voice);
            assertNull(service.clipPlayer());
            until(() -> made.contains("엄마에게 전화 걸까요? 응 해 줘 라고 하시면 할게요"), "recorded for the next time: " + made);
            File mom = new File(AskClips.dir(app), dev.jun.gyeot.core.AskVoice.file("엄마에게 전화 걸까요? 응 해 줘 라고 하시면 할게요"));
            until(mom::isFile, "saved");
            hear(service, "아니");
            assertFalse("answered no", service.asking());
            org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(org.robolectric.shadows.util.DataSource.toDataSource(mom.getPath()), new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(2000, 0));
            hear(service, "엄마한테 전화 좀 해 줘");
            idle();
            assertNotNull("asked again: its clip plays now", service.clipPlayer());
            assertEquals(org.robolectric.shadows.util.DataSource.toDataSource(mom.getPath()), shadowOf(service.clipPlayer()).getDataSource());
            assertEquals("made once", 1, made.stream().filter("엄마에게 전화 걸까요? 응 해 줘 라고 하시면 할게요"::equals).count());
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(3000)); idle();
            assertNull("played to its end", service.clipPlayer());
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600)); idle();
            hear(service, "아니");
            assertFalse("answered no", service.asking());

            // The same 기록 (01:37): "창을 최소화해 줘" was close_app 92%, asked "지금 앱을 닫을까요?", and would have stopped the song.
            // The home screen now, the song left playing, not asked.
            answer[0] = "{\"act\":\"do\",\"tool\":\"close_app\",\"say\":\"앱을 닫을게요\"}";
            hear(service, "창을 최소화해 줘.");
            assertEquals("the home screen: " + store.status, List.of("home"), keys);
            assertFalse("not asked", service.asking());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("창을 내리라는 말이라 앱을 닫지 않고 홈으로"));
        } finally {
            guiding(false); GroqWork.net = realNet; VoiceControlService.plays = realPlays; BuddyActs.navigationEnder = null; PhoneService.keys = null; service.onDestroy(); AskClips.reset();
        }
    }

    /** A Gemini 4 Live reader as the test's: what it was given, and its start and end told when the test says. */
    static final class FakeLive implements Speech.Voice {
        final List<String> said = new ArrayList<>(); java.util.function.Consumer<String> done; java.util.function.LongConsumer started; int stops, closes;
        @Override public void say(String text, java.util.function.Consumer<String> done) { say(text, done, null); }
        @Override public void say(String text, java.util.function.Consumer<String> done, java.util.function.LongConsumer started) { said.add(text); this.done = done; this.started = started; }
        @Override public void stop() { stops++; done = null; started = null; }
        @Override public void close() { closes++; }
        void starts() { started.accept(android.os.SystemClock.uptimeMillis()); idle(); }
        void ends() { java.util.function.Consumer<String> d = done; done = null; d.accept(null); idle(); }
    }

    /**
     * 준 (2026-12-05): "음성조작 모드에서 꼭 음성으로 말해야되는 경우엔 gemini4 live로 자동전환 돼서 그 말만 하고 다시 조작 모드로
     * 가게해줘", "음성 합성기는 별로라". A line that must be heard (a question with no saved clip, why something could not be done)
     * is said by Gemini 4 Live in Sulafat, that line only; the phone's voice says nothing; the microphone is hushed while it sounds
     * and hears the yes at its end, the mode never left. A line Live cannot say (no sound in 6 s) is said by the phone's voice.
     * The same day's log (13:48:49, "엄마한테 전화해 줘"): no 연락처 permission, the dialer opened empty and the only way was the
     * app's settings page; now a notification opens Android's own 연락처 dialog with one tap.
     */
    @Test public void aLineThatMustBeHeardIsSaidInGemini4Live() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        AskClips.reset(); deleteAll(AskClips.dir(app));
        List<String> made = java.util.Collections.synchronizedList(new ArrayList<>());
        AskClips.keys = () -> "test-gemini-key"; AskClips.online = c -> true; AskClips.spacing = 0;
        AskClips.fetch = (key, said) -> { made.add(said); return new AskClips.Made(429, "{\"error\":{\"message\":\"Quota exceeded for metric: generate_requests_per_model_per_day\"}}", null); };
        android.content.ComponentName dialer = new android.content.ComponentName("com.android.dialer", "com.android.dialer.Dialer");
        shadowOf(app.getPackageManager()).addActivityIfNotPresent(dialer);
        android.content.IntentFilter dial = new android.content.IntentFilter(Intent.ACTION_DIAL); dial.addCategory(Intent.CATEGORY_DEFAULT); dial.addDataScheme("tel");
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(dialer, dial);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays; boolean[] music = {true};
        VoiceControlService.plays = context -> music[0];
        GroqWork.Net realNet = GroqWork.net; String[] answer = {"{\"act\":\"do\",\"tool\":\"call\",\"who\":\"엄마\",\"say\":\"엄마에게 전화할게요\"}"};
        GroqWork.net = groqSays(answer);
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString("gemini", "iv:sealed").commit();
        FakeLive live = new FakeLive(); List<String> made2 = new ArrayList<>();
        VoiceControlVoice.maker = (c, s) -> { made2.add("live"); return live; };
        try {
            assertEquals("gemini-4-live", VoiceControlVoice.MODEL);
            assertEquals("Sulafat", VoiceControlVoice.VOICE);
            // A question with no saved clip, over a song: Gemini 4 Live says it; the phone's voice does not.
            hear(service, "엄마한테 전화 좀 해 줘");
            assertEquals("엄마에게 전화 걸까요? ‘응 해 줘’ 하면 할게요", store.status);
            idle();
            assertEquals("Live is given the question as it is said · " + store.phoneLogText(), List.of(dev.jun.gyeot.core.VoiceControl.spoken("엄마에게 전화 걸까요? ‘응 해 줘’ 하면 할게요")), live.said);
            assertNull("not the phone's voice", org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance());
            assertTrue("listening while Live connects", ReflectionHelpers.<Long>getField(service, "hushUntil") <= android.os.SystemClock.uptimeMillis() + 1000);
            live.starts();
            assertTrue("hushed while it sounds", ReflectionHelpers.<Long>getField(service, "hushUntil") > android.os.SystemClock.uptimeMillis() + 10_000);
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("질문을 소리로 (Gemini 4 Live · Sulafat) · 엄마에게 전화 걸까요?"));
            say(service, "응");
            assertTrue("heard while Live speaks: no yes", service.asking());
            live.ends();
            assertTrue("listening again at its end", ReflectionHelpers.<Long>getField(service, "hushUntil") <= android.os.SystemClock.uptimeMillis() + 400);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600)); idle();
            hear(service, "아니");
            assertFalse("answered: the mode goes on", service.asking());
            assertSame(service, VoiceControlService.current());

            // A quiet car: the call is dialed, but with no 연락처 permission no number is found. Why is said in Live's voice too, and
            // a notification opens Android's 연락처 dialog with one tap.
            music[0] = false;
            hear(service, "엄마한테 전화 좀 해 줘");
            idle();
            assertEquals("why it failed, in Live's voice · " + store.phoneLogText(), 2, live.said.size());
            assertTrue(live.said.get(1), live.said.get(1).contains("번호를 몰라서"));
            assertNull("still not the phone's voice", org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance());
            android.app.Notification allow = null;
            for (android.app.Notification n : shadowOf(app.getSystemService(android.app.NotificationManager.class)).getAllNotifications())
                if ("연락처 허용".contentEquals(n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE))) allow = n;
            assertNotNull("a one-tap 연락처 notification · " + store.phoneLogText(), allow);
            Intent opens = shadowOf(allow.contentIntent).getSavedIntent();
            assertEquals(TriggerActivity.class.getName(), opens.getComponent().getClassName());
            assertEquals("contacts", opens.getStringExtra(TriggerActivity.ALLOW));
            live.starts(); live.ends();
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600)); idle();

            // Live gives no sound in 6 s: the phone's voice says the question, and the reason is in the phone log.
            music[0] = true;
            hear(service, "엄마한테 전화 좀 해 줘");
            idle();
            assertEquals("asked again · " + store.status + " · " + store.phoneLogText(), 3, live.said.size());
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(VoiceControlVoice.FIRST_SOUND_MS + 100)); idle();
            assertNotNull("the phone's voice instead", org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("Gemini 4 Live로 말하지 못해 휴대폰 음성으로 · 6초 안에 소리가 나오지 않았어요"));
            assertTrue("one reader for the mode", made2.size() == 1);
        } finally {
            VoiceControlVoice.maker = null; GroqWork.net = realNet; VoiceControlService.plays = realPlays; service.onDestroy(); AskClips.reset();
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
        }
        idle();
        assertTrue("let go with the mode", live.closes >= 1);
    }

    /**
     * A refusal (the free key's day spent) stops the making at once, says why in the phone's log and leaves it for hours: no
     * request after it, the questions in the phone's voice meanwhile. With 질문 목소리 set to 휴대폰 음성 nothing is recorded or
     * played, even a clip already saved. Without a Gemini key nothing is asked for.
     */
    @Test public void aRefusalOrThePhonesVoiceRecordsNothing() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        AskClips.reset(); deleteAll(AskClips.dir(app));
        List<String> made = java.util.Collections.synchronizedList(new ArrayList<>());
        AskClips.keys = () -> "test-gemini-key"; AskClips.online = c -> true; AskClips.spacing = 0;
        AskClips.fetch = (key, said) -> { made.add(said); return new AskClips.Made(429, "{\"error\":{\"message\":\"Quota exceeded for metric: generate_requests_per_model_per_day\"}}", null); };
        List<FakeEar> ears = new ArrayList<>();
        java.util.function.Predicate<android.content.Context> realPlays = VoiceControlService.plays;
        VoiceControlService.plays = context -> false;
        BuddyActs.navigationEnder = pkg -> true;
        VoiceControlService service = startMode(app, store, ears);
        try {
            until(() -> store.phoneLogText().contains("질문 음성을 못 만들었어요 · Gemini 무료 한도에 걸림"), "said why: " + store.phoneLogText());
            settle();
            assertEquals("one request, then it stops", 1, made.size());
            long wait = store.settings.getLong(AskClips.WAIT, 0);
            assertTrue("left for hours", wait - System.currentTimeMillis() > 5L * 3600_000);
            guiding(true);
            hear(service, "종료해 줘.");
            assertNotNull("the phone's voice meanwhile", org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance());
            settle();
            assertEquals("and nothing asked of Gemini while it waits", 1, made.size());
            hear(service, "아니");
            guiding(false);
            service.onDestroy();

            // 휴대폰 음성: a clip saved before is not played, nothing is made.
            AskClips.reset(); made.clear();
            store.settings.edit().remove(AskClips.WAIT).putString(AskClips.CHOICE, AskClips.PHONE).commit();
            AskClips.keys = () -> "test-gemini-key"; AskClips.online = c -> true; AskClips.spacing = 0;
            AskClips.fetch = (key, said) -> { made.add(said); return sulafat(said); };
            File dir = AskClips.dir(app); dir.mkdirs();
            File old = new File(dir, dev.jun.gyeot.core.AskVoice.file("길안내를 끌까요? 응 하시면 할게요"));
            try (FileOutputStream o = new FileOutputStream(old)) { o.write(dev.jun.gyeot.core.GeminiSpeech.wav(new byte[4800], 24000)); }
            service = startMode(app, store, ears);
            settle();
            guiding(true);
            hear(service, "종료해 줘.");
            assertNull("휴대폰 음성: no clip", service.clipPlayer());
            settle();
            assertTrue("and nothing recorded: " + made, made.isEmpty());
            hear(service, "아니");
            guiding(false);
            service.onDestroy();

            // No Gemini key: nothing asked for.
            AskClips.reset(); made.clear();
            store.settings.edit().remove(AskClips.CHOICE).commit();
            AskClips.keys = () -> ""; AskClips.online = c -> true; AskClips.spacing = 0;
            AskClips.fetch = (key, said) -> { made.add(said); return sulafat(said); };
            service = startMode(app, store, ears);
            until(() -> store.phoneLogText().contains("Gemini 키가 없어 질문은 휴대폰 음성으로 해요"), "said once");
            assertTrue(made.isEmpty());
        } finally {
            guiding(false); VoiceControlService.plays = realPlays; BuddyActs.navigationEnder = null; service.onDestroy(); AskClips.reset();
        }
    }
    private static void deleteAll(File dir) { File[] files = dir.listFiles(); if (files != null) for (File f : files) f.delete(); }
}
