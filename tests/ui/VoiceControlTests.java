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
 * is one compact line beside the handle on a phone and an unfolded Fold, never over the handle and never taking a touch; its
 * settings page has the model line every chat has (ModelLine, opening ModelPopover on its own choice) and the speech-to-text as
 * one choice row. Screenshots in build/ui-verification.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VoiceControlTests {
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
        assertTrue("never takes a touch", (p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0);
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
        assertNotNull("the speech-to-text row", PopupMenuTests.find(root, v -> v.isShown() && v.getContentDescription() != null && v.getContentDescription().toString().startsWith("받아쓰기, Gemini 3.5 Transcribe Live")));
        PopupMenuTests.shotScreen(a, "voice_control_settings");
        line.performClick(); idle();
        PopupWindow menu = BrowserModelTests.latest();
        assertNotNull("the line opens ModelPopover", menu); assertTrue(menu.isShowing());
        assertNotNull("its models are the mode's AI's", PopupMenuTests.text(menu.getContentView(), "GPT OSS 120B") != null ? menu : PopupMenuTests.find(menu.getContentView(), v -> v instanceof TextView t && t.getText().toString().toLowerCase().contains("oss")));
        View card = menu.getContentView(); card.measure(View.MeasureSpec.makeMeasureSpec(menu.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(Math.max(1, card.getWidth()), Math.max(1, card.getHeight()), Bitmap.Config.ARGB_8888); new Canvas(b).drawColor(Color.TRANSPARENT); card.draw(new Canvas(b));
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, "voice_control_model_menu.png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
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
            assertTrue("never takes a touch", (p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0);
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
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        return service;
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
    private static void VoiceSteps_wait() throws Exception {
        for (int i = 0; i < 300 && VoiceControlService.lastTiming == null; i++) { Thread.sleep(10); idle(); }
        assertNotNull("the utterance ended", VoiceControlService.lastTiming);
        idle();
    }

    /**
     * The model is chosen from the mode's notification ('모델 바꾸기'), over any app (준: "바는 당기는 용도 외엔 사용x": a long press on
     * the thin edge handle failed dozens of times on the phone); the choice is used from the next utterance and the notification says it.
     */
    @Test public void theNotificationOpensTheModelMenu() {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        List<FakeEar> ears = new ArrayList<>();
        VoiceControlService service = startMode(app, store, ears);
        store.settings.edit().putString("groqModels", new org.json.JSONArray().put("openai/gpt-oss-120b").put("openai/gpt-oss-20b").toString()).commit();
        try {
            android.app.NotificationManager manager = app.getSystemService(android.app.NotificationManager.class);
            android.app.Notification shown = null;
            for (android.app.Notification n : shadowOf(manager).getAllNotifications()) if ("voiceControl".equals(n.getChannelId())) shown = n;
            assertNotNull(shown);
            android.app.Notification.Action pick = null;
            for (android.app.Notification.Action x : shown.actions) if ("모델 바꾸기".contentEquals(x.title)) pick = x;
            assertNotNull("the notification has 모델 바꾸기", pick);
            assertTrue("the notification names the model", notified(app).startsWith("모델 "));
            Intent opened = shadowOf(pick.actionIntent).getSavedIntent();
            assertEquals(VoiceControlModelActivity.class.getName(), opened.getComponent().getClassName());
            VoiceControlModelActivity a = Robolectric.buildActivity(VoiceControlModelActivity.class, opened).setup().get(); idle();
            assertNotNull("ModelPopover (the one model menu)", a.menu());
            PopupWindow menu = a.menu().window(); assertTrue(menu.isShowing());
            View card = menu.getContentView(); card.measure(View.MeasureSpec.makeMeasureSpec(menu.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
            Bitmap b = Bitmap.createBitmap(Math.max(1, card.getWidth()), Math.max(1, card.getHeight()), Bitmap.Config.ARGB_8888); card.draw(new Canvas(b));
            try (FileOutputStream o = new FileOutputStream(out("model_menu_from_notification.png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); } catch (Exception ignored) {}
            View twenty = PopupMenuTests.find(card, x -> x instanceof TextView tv && tv.getText().toString().equals("GPT OSS 20B") && x.isShown());
            assertNotNull("GPT OSS 20B listed", twenty);
            View row = twenty; while (row != null && !row.hasOnClickListeners()) row = (View) row.getParent();
            assertNotNull(row); row.performClick(); idle();
            assertEquals("used from the next utterance", "openai/gpt-oss-20b", ScopedModels.voiceControl(store).model(WorkBook.GROQ));
        } finally { service.onDestroy(); }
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
        double[] confidence = {0.92};
        try {
            assertTrue(store.ready(WorkBook.GEMINI));
            ScopedModels scope = ScopedModels.voiceControl(store); scope.chooseEngine(WorkBook.GEMINI); scope.model(WorkBook.GEMINI, dev.jun.gyeot.core.DecisionPhone.MODEL);
            VoiceControlService.decisionKey = s -> "test-key";
            VoiceControlService.decisions = (key, cancel) -> body -> { asked.add(body); return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", "navigate").put("confidence", confidence[0]))); };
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
            assertTrue("no LLM was asked", llm.isEmpty());
            assertEquals("디시전", VoiceControlService.lastTiming.how);
            assertTrue("생각 중 shown", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.THINKING));
            assertTrue("then it acted", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
            // Unsure: nothing is done.
            confidence[0] = 0.3; VoiceControlService.lastTiming = null; VoiceControlService.stages.clear();
            ReflectionHelpers.callInstanceMethod(service, "heard", ReflectionHelpers.ClassParameter.from(String.class, "강남역으로 안내해 줘"));
            VoiceSteps_wait();
            assertFalse("unsure: nothing done", VoiceControlService.stages.contains(dev.jun.gyeot.core.VoiceSteps.Stage.DOING));
        } finally {
            VoiceControlService.decisionKey = realKey; VoiceControlService.decisions = realClient; GroqWork.net = realNet; service.onDestroy();
            app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().remove("gemini").commit();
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
}
