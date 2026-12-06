package dev.jun.gyeot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.jun.gyeot.core.OwnerVoice;
import dev.jun.gyeot.core.VoiceControl;
import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/**
 * 음성조작의 내 목소리만 듣기 (core/OwnerVoice, OwnerVoiceModel, OwnerVoiceUi) with a fake speaker model (the real one runs on the
 * phone through ONNX Runtime, checked against Python in this change, not here): someone else's command is dropped before
 * anything reads it, the owner's goes on, a lone short "응" is never dropped, nothing is checked without an enrolled voice
 * (said once); the settings rows and the enrollment sheet on a phone and an unfolded Fold, the sheet keeping three sentences
 * of one voice and refusing three that disagree.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = PopupMenuTests.PHONE)
public class OwnerVoiceTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static long now = 5_000_000;
    /** The voices the fake model answers, one per utterance, in order. */
    private final ConcurrentLinkedDeque<float[]> voices = new ConcurrentLinkedDeque<>();
    private final OwnerVoiceModel.Opener realOpener = OwnerVoiceModel.opener;
    private final OwnerVoiceUi.Capture realCapture = OwnerVoiceUi.capture;
    private final GroqWork.Net realNet = GroqWork.net;
    private final BuddyActs.Caller realCaller = BuddyActs.caller;
    private final BuddyHands.Engines realEngines = BuddyHands.engines;
    /** What the transcription answers, and what the mode's AI answers (Groq's chat). */
    private volatile String heardText = "다음 곡", aiAnswer = "{\"act\":\"ignore\"}";

    @After public void restore() {
        OwnerVoiceModel.opener = realOpener; OwnerVoiceUi.capture = realCapture; GroqWork.net = realNet; BuddyActs.caller = realCaller; BuddyHands.engines = realEngines;
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        Application app = RuntimeEnvironment.getApplication();
        OwnerVoiceModel.forget(app); OwnerVoiceModel.deleteModel(app);
        ((GyeotApp) app).store().settings.edit().remove(OwnerVoiceModel.LEVEL).remove(VoiceControlService.OWNER_REACH).commit();
    }

    static float[] voice(float x, float y) { float[] v = new float[OwnerVoice.DIM]; v[0] = x; v[1] = y; v[7] = 0.05f; return v; }
    static final float[] MINE = voice(1, 0.1f), THEIRS = voice(0.15f, 1);
    /** The model file as the download leaves it (sparse here: the fake model never reads it). */
    static void modelHere(Application app) throws Exception {
        File m = OwnerVoiceModel.model(app); m.getParentFile().mkdirs();
        try (RandomAccessFile r = new RandomAccessFile(m, "rw")) { r.setLength(OwnerVoice.MODEL_BYTES); }
    }
    private void fakeModel() { OwnerVoiceModel.opener = c -> features -> { float[] v = voices.poll(); return v == null ? MINE.clone() : v; }; }
    private static void enrolled(Application app) throws Exception { OwnerVoiceModel.save(app, new OwnerVoice.Profile(List.of(voice(1, 0.12f), voice(1, 0.08f), voice(1, 0.1f)))); }

    private static byte[] tone(int amplitude, int seed) {
        byte[] out = new byte[3200];
        for (int i = 0; i < 1600; i++) { int v = (int) (amplitude * Math.sin((seed * 1600 + i) * 2 * Math.PI * 220 / 16000.0)); out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8); }
        return out;
    }
    /** Starts the mode on Whisper (its transcription answers "다음 곡"), the microphone the test's. */
    private VoiceControlService startMode(Application app, AppStore store, List<VoiceControlTests.FakeEar> ears, List<String> urls) {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        store.settings.edit().putString(VoiceControlService.STT, VoiceControl.STT_WHISPER).commit();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { urls.add(url); return new GroqWork.Reply(200, java.util.Map.of(),
            url.contains("transcriptions") ? new org.json.JSONObject().put("text", heardText).toString()
                : new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject().put("message", new org.json.JSONObject().put("content", aiAnswer)))).toString()); };
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { VoiceControlTests.FakeEar e = new VoiceControlTests.FakeEar(source); ears.add(e); return e; };
        VoiceControlVoice.maker = null;
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        return service;
    }
    /** One utterance: a moment of the room, voiceFrames × 100 ms of voice, then the pause that closes the gate. */
    private static void say(VoiceControlTests.FakeEar e, int voiceFrames) {
        for (int i = 0; i < 6; i++) { e.sink.audio(tone(40, i)); now += 100; }
        for (int i = 0; i < voiceFrames; i++) { e.sink.audio(tone(9000, i)); now += 100; }
        for (int i = 0; i < 12; i++) { e.sink.audio(tone(40, i)); now += 100; }
        idle();
    }
    private static boolean waitFor(AppStore store, String words, int count) throws InterruptedException {
        for (int i = 0; i < 400; i++) { if (occurrences(store.phoneLogText(), words) >= count) return true; Thread.sleep(10); idle(); }
        return false;
    }
    private static int occurrences(String text, String words) { int n = 0, at = 0; while ((at = text.indexOf(words, at)) >= 0) { n++; at += words.length(); } return n; }

    /**
     * Someone else's "다음 곡" (a passenger, the radio) is dropped before the judge reads it, quietly; the owner's goes on; a
     * lone short word from someone else is not dropped (too short to tell: a "응" to a question must never be lost).
     */
    @Test public void onlyTheOwnersVoiceIsACommand() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        modelHere(app); enrolled(app); fakeModel();
        OwnerVoiceModel.level(store, OwnerVoice.Level.NORMAL);
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>(); List<String> urls = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears, urls);
        try {
            VoiceControlTests.FakeEar e = ears.get(0);
            assertTrue("the model opened ahead as the mode began: " + store.phoneLogText(), waitFor(store, "목소리 모델을", 1));
            voices.add(THEIRS);
            say(e, 15);
            assertTrue("someone else's voice dropped: " + store.phoneLogText(), waitFor(store, "내 목소리가 아니라 무시함", 1));
            assertFalse("never heard as a command", store.phoneLogText().contains("음성조작 들림 · 다음 곡"));
            assertNotNull(VoiceControlService.lastOther);
            assertEquals(OwnerVoice.Who.OTHER, VoiceControlService.lastOther.verdict().who());
            assertTrue("the voice's line says how long it was: " + store.phoneLogText(), store.phoneLogText().contains("목소리 1.5초"));

            voices.add(MINE);
            say(e, 15);
            assertTrue("the owner's voice goes on: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡", 1));
            assertTrue("the owner's line: " + store.phoneLogText(), java.util.regex.Pattern.compile("· 음성조작 · 내 목소리 [01]\\.\\d\\d \\(기준 0\\.30 · 목소리 1\\.5초\\)").matcher(store.phoneLogText()).find());

            voices.add(THEIRS);
            say(e, 4);
            assertTrue("a short word is not dropped: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡", 2));
            assertTrue(store.phoneLogText().contains("짧아서 목소리를 가리지 않음"));
            assertEquals("only the first was dropped", 1, occurrences(store.phoneLogText(), "내 목소리가 아니라 무시함"));
        } finally { service.onDestroy(); }
    }

    /** On, but no voice enrolled yet: every voice is heard, and why is said once (not at every command). */
    @Test public void withoutAnEnrolledVoiceEveryVoiceIsHeardAndSaidOnce() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        modelHere(app); fakeModel();
        OwnerVoiceModel.level(store, OwnerVoice.Level.STRICT);
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>(); List<String> urls = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears, urls);
        try {
            VoiceControlTests.FakeEar e = ears.get(0);
            assertTrue("said as the mode begins: " + store.phoneLogText(), waitFor(store, VoiceControl.OWNER_UNENROLLED, 1));
            voices.add(THEIRS); say(e, 15);
            voices.add(THEIRS); say(e, 15);
            assertTrue("heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡", 2));
            assertEquals("said once", 1, occurrences(store.phoneLogText(), VoiceControl.OWNER_UNENROLLED));
            assertFalse(store.phoneLogText().contains("무시함 0."));
        } finally { service.onDestroy(); }
    }

    /** Off: nothing is checked, the model is never opened. */
    @Test public void offChecksNothing() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        modelHere(app); enrolled(app);
        int[] opened = {0};
        OwnerVoiceModel.opener = c -> { opened[0]++; return features -> THEIRS.clone(); };
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>(); List<String> urls = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears, urls);
        try {
            say(ears.get(0), 15);
            assertTrue(waitFor(store, "음성조작 들림 · 다음 곡", 1));
            assertEquals("the model never opened", 0, opened[0]);
        } finally { service.onDestroy(); }
    }

    /** The phone's contacts, faked: every name is 엄마's number. */
    public static final class Contacts extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public android.database.Cursor query(android.net.Uri uri, String[] projection, String selection, String[] args, String order) {
            android.database.MatrixCursor c = new android.database.MatrixCursor(projection);
            c.addRow(new Object[]{"010-1234-5678"});
            return c;
        }
        @Override public String getType(android.net.Uri uri) { return null; }
        @Override public android.net.Uri insert(android.net.Uri uri, android.content.ContentValues values) { return null; }
        @Override public int delete(android.net.Uri uri, String selection, String[] args) { return 0; }
        @Override public int update(android.net.Uri uri, android.content.ContentValues values, String selection, String[] args) { return 0; }
    }
    /**
     * 내 목소리면 바로 걸고 보내기 (준: "전화걸기도 가능하게 해줘", "이제 내목소리 화자인식기능 붙였으니", "전화걸기 카톡보내기 기능"): in 준's
     * checked voice "엄마한테 전화해 줘" opens the dialer with 엄마's number and its call button is pressed (no AI, no question; no
     * 전화 권한: core/DialCall) and "엄마한테 카톡으로 곧 도착 보내 줘" starts the phone job that sends exactly that in 엄마's room;
     * someone else's voice is dropped; with ‘응’ 듣고 하기 chosen the call is only dialed as before, and when the press does not
     * come off the bubble says to press call and why.
     */
    @Test public void myVoiceCallsAndSendsWithNoQuestion() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        modelHere(app); enrolled(app); fakeModel();
        OwnerVoiceModel.level(store, OwnerVoice.Level.NORMAL);
        Robolectric.setupContentProvider(Contacts.class, android.provider.ContactsContract.AUTHORITY);
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        android.content.ComponentName dialer = new android.content.ComponentName("com.android.dialer", "com.android.dialer.Dialer");
        shadowOf(app.getPackageManager()).addActivityIfNotPresent(dialer);
        android.content.IntentFilter dial = new android.content.IntentFilter(Intent.ACTION_DIAL); dial.addCategory(Intent.CATEGORY_DEFAULT); dial.addDataScheme("tel");
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(dialer, dial);
        List<String> placed = java.util.Collections.synchronizedList(new ArrayList<>()), jobs = java.util.Collections.synchronizedList(new ArrayList<>());
        BuddyActs.caller = (c, number) -> { placed.add(number); return null; };
        BuddyHands.engines = new BuddyHands.Engines() {
            @Override public void phone(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String app1, String heard) { jobs.add(app1 + " | " + request + " | " + heard); }
            @Override public void web(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String url, String heard) {}
            @Override public void work(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String request, String heard) {}
            @Override public org.json.JSONObject schedule(android.content.Context c, org.json.JSONObject input) { return input; }
            @Override public void research(android.content.Context c, dev.jun.gyeot.core.BuddyJobs.Job job, String title, String question) {}
        };
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>(); List<String> urls = java.util.Collections.synchronizedList(new ArrayList<>());
        VoiceControlService service = startMode(app, store, ears, urls);
        try {
            VoiceControlTests.FakeEar e = ears.get(0);
            assertTrue(waitFor(store, "목소리 모델을", 1));
            // 준's voice: placed at once, with no AI request.
            heardText = "엄마한테 전화해 줘"; voices.add(MINE); say(e, 15);
            assertTrue("placed: " + store.phoneLogText(), waitFor(store, "내 목소리라 바로 전화 걸음 · 엄마", 1));
            assertEquals(List.of("010-1234-5678"), placed);
            assertFalse("no AI asked: " + urls, urls.stream().anyMatch(u -> u.contains("chat")));
            for (int i = 0; i < 200 && !store.status.contains("전화 걸었어요"); i++) { Thread.sleep(10); idle(); }
            assertTrue("the bubble says it was placed: " + store.status, store.status.contains("엄마에게 전화 걸었어요"));
            // 준's 카톡: the phone job that sends exactly that, in 엄마's room.
            heardText = "엄마한테 카톡으로 곧 도착 보내 줘"; voices.add(MINE); say(e, 15);
            assertTrue("sent: " + store.phoneLogText(), waitFor(store, "내 목소리라 카톡을 바로 보냄 · 엄마", 1));
            for (int i = 0; i < 200 && jobs.isEmpty(); i++) { Thread.sleep(10); idle(); }
            assertEquals(1, jobs.size());
            assertTrue("in KakaoTalk, the words as said, 엄마's 1:1 room: " + jobs, jobs.get(0).startsWith("카카오톡 | 카카오톡에서 ‘엄마’에게 ‘곧 도착’ 보내 줘.") && jobs.get(0).contains("1:1")
                && jobs.get(0).endsWith("| 엄마한테 카톡으로 곧 도착 보내 줘"));
            for (int i = 0; i < 200 && !store.status.contains("카톡 보내는 중"); i++) { Thread.sleep(10); idle(); }
            assertTrue("the bubble: " + store.status, store.status.contains("‘엄마’에게 카톡 보내는 중이에요"));
            assertFalse("never asked", service.asking());
            dev.jun.gyeot.core.BuddyJobs.clear();
            // Someone else's voice: dropped before anything reads it.
            voices.add(THEIRS); heardText = "엄마한테 전화해 줘"; say(e, 15);
            assertTrue(waitFor(store, "내 목소리가 아니라 무시함", 1));
            assertEquals("not placed", 1, placed.size());
            // ‘응’ 듣고 하기: the old way (the AI picks the call, the dialer opens, nothing is placed).
            store.settings.edit().putBoolean(VoiceControlService.OWNER_REACH, false).commit();
            aiAnswer = "{\"act\":\"do\",\"tool\":\"call\",\"who\":\"엄마\"}";
            voices.add(MINE); say(e, 15);
            assertTrue("the AI was asked: " + urls, waitForUrl(urls, "chat", 1));
            for (int i = 0; i < 200 && !store.status.contains("통화만 눌러"); i++) { Thread.sleep(10); idle(); }
            assertTrue("only dialed: " + store.status, store.status.contains("통화만 눌러"));
            assertEquals("not placed", 1, placed.size());
            assertEquals("placed once in all", 1, occurrences(store.phoneLogText(), "바로 전화 걸음"));
            // Back on, 폰 조작 off (the call button not pressed): dialed, and the bubble says to press call and how it would be pressed.
            store.settings.edit().putBoolean(VoiceControlService.OWNER_REACH, true).commit();
            BuddyActs.caller = (c, number) -> "접근성에서 ‘들퍼레 폰 조작’이 꺼져 있어요";
            voices.add(MINE); say(e, 15);
            for (int i = 0; i < 200 && !store.status.contains("폰 조작"); i++) { Thread.sleep(10); idle(); }
            assertTrue("said why: " + store.status, store.status.contains("통화만 눌러") && store.status.contains("폰 조작"));
            assertTrue("logged: " + store.phoneLogText(), store.phoneLogText().contains("전화 앱의 통화를 누르지 못함 · 접근성에서"));
            assertEquals("not placed", 1, placed.size());
            assertEquals("placed once in all", 1, occurrences(store.phoneLogText(), "바로 전화 걸음"));
        } finally { dev.jun.gyeot.core.BuddyJobs.clear(); service.onDestroy(); }
    }
    private static boolean waitForUrl(List<String> urls, String part, int count) throws InterruptedException {
        for (int i = 0; i < 400; i++) { if (urls.stream().filter(u -> u.contains(part)).count() >= count) return true; Thread.sleep(10); idle(); }
        return false;
    }

    /** 설정 → 음성조작 모드: the section's two rows, compact, on a phone. */
    @Test public void settingsOnAPhone() throws Exception { settings("owner_voice_settings"); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void settingsOnAnUnfoldedFold() throws Exception { settings("owner_voice_settings_fold"); }

    private void settings(String name) throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        modelHere(app); fakeModel();
        OwnerVoiceModel.level(store, OwnerVoice.Level.NORMAL);
        OwnerVoiceModel.profile(app);
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "control")).setup().get(); idle();
        View root = a.getWindow().getDecorView();
        View choice = PopupMenuTests.find(root, v -> v.getContentDescription() != null && v.getContentDescription().toString().startsWith("내 목소리만 듣기, 보통"));
        assertNotNull("the choice row (끔 · 느슨하게 · 보통 · 엄격하게)", choice);
        View enroll = PopupMenuTests.find(root, v -> v instanceof TextView t && "내 목소리 등록".contentEquals(t.getText()));
        assertNotNull("the enroll row while it is on", enroll);
        assertNotNull("the enroll row says what to do", PopupMenuTests.text(root, "문장 세 개를 읽어 등록해요 · 등록 전에는 모든 목소리를 들어요"));
        // 내 목소리일 때 전화·카톡 (OwnerReach): one choice row, and 폰 조작 while it is off (it presses the call button; no 전화 권한).
        assertNotNull("the call and 카톡 row", PopupMenuTests.find(root, v -> v.getContentDescription() != null && v.getContentDescription().toString().startsWith("내 목소리일 때 전화·카톡, 바로 걸고 보내기")));
        assertNotNull("the 폰 조작 row", PopupMenuTests.find(root, v -> v instanceof TextView t && "폰 조작 켜기".contentEquals(t.getText())));
        assertNull("no 전화 권한 row (CALL_PHONE was refused at install)", PopupMenuTests.find(root, v -> v instanceof TextView t && "전화 권한 허용".contentEquals(t.getText())));
        float dp = a.getResources().getDisplayMetrics().density;
        assertTrue("a settings row, not a big card: " + choice.getHeight() / dp, choice.getHeight() <= 80 * dp);
        View scroll = choice; while (scroll != null && !(scroll instanceof ScrollView)) scroll = scroll.getParent() instanceof View p ? p : null;
        if (scroll instanceof ScrollView s) { int[] at = new int[2], top = new int[2]; choice.getLocationInWindow(at); s.getLocationInWindow(top); s.scrollBy(0, at[1] - top[1] - (int) (160 * dp)); idle(); }
        PopupMenuTests.shotScreen(a, name);

        // The enroll row opens the sheet (the model is here; no voice yet): three sentences, one button.
        ((View) enroll.getParent().getParent()).performClick();
        Dialog d = sheetShown();
        assertNotNull("the enrollment sheet", d); assertTrue(d.isShowing());
        for (String line : OwnerVoice.LINES) assertNotNull("the sentence " + line, PopupMenuTests.text(d.getWindow().getDecorView(), line));
        PopupMenuTests.shot(a, d, name + "_enroll");
        d.dismiss(); idle();
    }

    /**
     * The sheet keeps three sentences of one voice (the level stays as chosen, the running mode is told), and three that
     * disagree are asked again from the start; a sentence too short is asked again.
     */
    @Test public void enrollingKeepsOneVoiceOfThreeSentences() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        modelHere(app); fakeModel();
        OwnerVoiceModel.level(store, OwnerVoice.Level.LOOSE);
        Handler main = new Handler(Looper.getMainLooper());
        short[][] next = {sentence(30)};
        OwnerVoiceUi.capture = (ms, heard) -> { short[] pcm = next[0]; main.post(() -> heard.speech(pcm)); return null; };
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, "control")).setup().get(); idle();
        View enroll = PopupMenuTests.find(a.getWindow().getDecorView(), v -> v instanceof TextView t && "내 목소리 등록".contentEquals(t.getText()));
        ((View) enroll.getParent().getParent()).performClick();
        Ui.Sheet sheet = (Ui.Sheet) sheetShown();

        // A sentence too short.
        next[0] = sentence(8);
        press(sheet);
        assertTrue("asked again: " + sheet.primary.getText(), sheet.primary.getText().toString().contains("1번 다시"));
        assertNotNull(PopupMenuTests.text(sheet.getWindow().getDecorView(), "너무 짧았어요. 문장을 끝까지 읽어 주세요"));

        // Three that disagree: from the start.
        next[0] = sentence(30);
        voices.add(MINE); press(sheet); voices.add(MINE); press(sheet); voices.add(THEIRS); press(sheet);
        assertEquals("처음부터 다시", sheet.primary.getText().toString());
        assertFalse("nothing kept", OwnerVoiceModel.profile(app).ready());

        // Three of one voice: kept.
        voices.add(voice(1, 0.1f)); press(sheet); voices.add(voice(1, 0.05f)); press(sheet); voices.add(voice(1, 0.15f)); press(sheet);
        for (int i = 0; i < 300 && !"완료".contentEquals(sheet.primary.getText()); i++) { Thread.sleep(10); idle(); }
        assertEquals("완료", sheet.primary.getText().toString());
        OwnerVoice.Profile kept = OwnerVoiceModel.profile(app);
        assertTrue("kept: three sentences", kept.ready());
        assertTrue("the owner's voice is near what was kept", OwnerVoice.cosine(kept.centre(), MINE) > 0.9);
        assertEquals("the level stays as chosen", OwnerVoice.Level.LOOSE, OwnerVoiceModel.level(store));
        assertFalse("the file is in the no-backup folder", OwnerVoiceModel.dir(app).getPath().startsWith(app.getFilesDir().getPath()));
        sheet.dismiss(); idle();
    }
    /** The enroll row looks for the model off the main thread, then opens the sheet. */
    private static Dialog sheetShown() throws InterruptedException {
        for (int i = 0; i < 300; i++) { idle(); Dialog d = ShadowDialog.getLatestDialog(); if (d instanceof Ui.Sheet && d.isShowing()) return d; Thread.sleep(10); }
        return ShadowDialog.getLatestDialog();
    }
    private static void press(Ui.Sheet sheet) throws InterruptedException {
        String before = sheet.primary.getText().toString();
        sheet.primary.performClick(); idle();
        for (int i = 0; i < 300 && (!sheet.primary.isEnabled() || before.contentEquals(sheet.primary.getText())); i++) { Thread.sleep(10); idle(); }
    }
    /** frames × 100 ms of a voice-like tone after a moment of the room. */
    private static short[] sentence(int frames) {
        short[] out = new short[1600 * (frames + 6)];
        for (int i = 0; i < out.length; i++) out[i] = (short) (i < 1600 * 4 ? 20 * Math.sin(i * 0.3) : 9000 * Math.sin(2 * Math.PI * 220 * i / 16000.0) * (0.6 + 0.4 * Math.sin(2 * Math.PI * 3 * i / 16000.0)));
        return out;
    }
}
