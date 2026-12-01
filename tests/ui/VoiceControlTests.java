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
            assertTrue("compact: " + ht / d + "dp tall for " + state[0], ht <= Math.round(54 * d));
            assertTrue("not a wide card: " + w / d + "dp for " + state[0], w <= Math.round(340 * d));
            TextView line = b.line();
            if (state[0].equals("hearing")) assertTrue("hearing shows only the dot, never the words heard", line.getVisibility() != View.VISIBLE || line.getText().length() == 0);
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
        assertTrue("hearing after it: the dot only", b.line().getVisibility() != View.VISIBLE || b.line().getText().length() == 0);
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
}
