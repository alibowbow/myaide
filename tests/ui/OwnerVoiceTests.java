package dev.jun.gyeot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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

    @After public void restore() {
        OwnerVoiceModel.opener = realOpener; OwnerVoiceUi.capture = realCapture; GroqWork.net = realNet;
        Application app = RuntimeEnvironment.getApplication();
        OwnerVoiceModel.forget(app); OwnerVoiceModel.deleteModel(app);
        ((GyeotApp) app).store().settings.edit().remove(OwnerVoiceModel.LEVEL).commit();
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
            url.contains("transcriptions") ? "{\"text\":\"다음 곡\"}" : "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}"); };
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { VoiceControlTests.FakeEar e = new VoiceControlTests.FakeEar(source); ears.add(e); return e; };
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
