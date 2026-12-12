package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.jun.gyeot.core.InterpreterConfig;
import dev.jun.gyeot.core.OpenAiVoice;
import dev.jun.gyeot.core.RealtimeVoice;
import dev.jun.gyeot.core.VoiceControl;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import org.json.JSONObject;
import org.junit.After;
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
 * OpenAI's voice models on the API key, each in its own place (core/OpenAiVoice; 준: "이런걸 해당기능에서 선택할 수는 없어?",
 * "Api"): GPT 음성's 연결 (구독 | OpenAI API 키) and 실시간 모델 (2.1 | mini) on 목소리와 대화, where the key takes GPT-Live and its
 * newest voices away (they open on the Codex sign-in only) and the socket names the chosen model; 통역 엔진 there too, and GPT
 * Realtime Translate as TranslationSession's two directions (a fake socket: each direction's session, 24 kHz audio up, translated
 * speech and words back, a refusal before it is ready); 음성조작's GPT Transcribe (a fake OpenAI: one multipart request per
 * utterance with Korean and the hints as keywords, busy said and asked again, a refused key moves to the next recognizer); and
 * the OpenAI API page's list of them. Phone and unfolded Fold; pictures in build/ui-verification/openai_voice_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class OpenAiVoiceTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static long now = 7_000_000;
    private final OpenAiVoices.Net realNet = OpenAiVoices.net;
    private final GroqWork.Net realGroq = GroqWork.net;
    private final GptTranslate.Opener realOpener = GptTranslate.opener;
    private final java.util.function.Function<AppStore, String> realKeys = GptTranslate.keys;

    @After public void restore() {
        OpenAiVoices.net = realNet; GroqWork.net = realGroq; GptTranslate.opener = realOpener; GptTranslate.keys = realKeys;
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENAI_API).remove(SecretStore.CODEX_IMAGES).commit();
        store().settings.edit().remove(VoiceControlService.STT).remove(AppStore.GPT_VOICE_LINK).remove(AppStore.GPT_REALTIME_MODEL)
            .remove(AppStore.INTERPRETER_ENGINE).remove(AppStore.ASSISTANT_ENGINE).commit();
    }
    private static AppStore store() { return ((GyeotApp) RuntimeEnvironment.getApplication()).store(); }
    /** Robolectric has no AndroidKeyStore: a sealed placeholder, as the other screen tests keep their keys. */
    private static void apiKeyed() { RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit(); }
    private static void codex() { RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.CODEX_IMAGES, "iv:sealed").commit(); }

    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private static View text(View root, String start) { return find(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(start)); }
    private static void settle(Activity a) {
        View d = a.getWindow().getDecorView(); var m = d.getResources().getDisplayMetrics();
        for (int i = 0; i < 3; i++) {
            d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight()); idle();
        }
    }
    private static void shot(View decor, String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(Math.max(1, decor.getWidth()), Math.max(1, decor.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(Ui.BG); decor.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification")); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private static Activity shown;
    private static View page(String id) {
        Activity a = Robolectric.buildActivity(MainActivity.class, new Intent().putExtra(MainActivity.SETTINGS_PAGE, id)).setup().get();
        settle(a); shown = a; return a.getWindow().getDecorView();
    }
    private static void showRow(View decor, View row) { row.getParent().requestChildFocus(row, row); idle(); }

    private void pages(String suffix) throws Exception {
        AppStore store = store();
        // GPT 음성 on the Codex sign-in, as before: the newest voices, no key rows of the API.
        codex();
        store.settings.edit().putString(AppStore.ASSISTANT_ENGINE, RealtimeVoice.Kind.GPT.name()).commit();
        View decor = page("voice");
        // One 음성 모델 row (VoiceModelMenu) says the model and how it is paid for; the link and the realtime model are picked in it.
        assertNotNull("음성 모델 row", text(decor, "음성 모델"));
        // The default GPT voice (한울) is one of GPT-Live's: on the sign-in that is what speaks.
        assertNotNull("GPT-Live with the default voice on the sign-in", text(decor, "GPT-Live · 최신 목소리 · 구독"));
        assertNull("no separate 연결 row", text(decor, "GPT 음성 연결"));
        assertNull("no separate 실시간 모델 row", text(decor, "GPT 실시간 모델"));
        // 통역 · 받아쓰기 is a page of its own (준: "통역과 받아쓰기 등은 따로").
        assertNull("no 통역 엔진 on 음성 대화 · 조작", text(decor, "통역 엔진"));
        View interpret = page("interpret");
        assertNotNull("통역 엔진 row", text(interpret, "통역 엔진"));
        assertNotNull("Gemini by default", text(interpret, "Gemini 4 Live Translate · 기본"));
        assertTrue("GPT-Live opens on the sign-in", store.gptLiveOpens());

        // 준 picks the API key and mini: the socket names mini, GPT-Live does not open, the newest voices are not offered.
        apiKeyed();
        store.settings.edit().putString(AppStore.GPT_VOICE_LINK, OpenAiVoice.LINK_API).putString(AppStore.GPT_REALTIME_MODEL, OpenAiVoice.REALTIME_MINI)
            .putString(AppStore.INTERPRETER_ENGINE, OpenAiVoice.ENGINE_GPT).commit();
        assertEquals("wss://api.openai.com/v1/realtime?model=gpt-realtime-2.1-mini", store.realtimeUrl(RealtimeVoice.Kind.GPT));
        assertEquals("Grok keeps its own", RealtimeVoice.Kind.GROK.url(), store.realtimeUrl(RealtimeVoice.Kind.GROK));
        assertEquals(OpenAiVoice.REALTIME_MINI, store.realtimeModel(RealtimeVoice.Kind.GPT));
        assertFalse("no GPT-Live on the key", store.gptLiveOpens());
        assertFalse("the assistant's GPT-Live not wanted on the key", GptLiveSession.wanted(store));
        assertTrue("usable on the API key", VoiceCredentials.usable(store, RealtimeVoice.Kind.GPT));
        assertEquals("GPT 음성 · Realtime 2.1 mini", AppStore.modelLabel(OpenAiVoice.REALTIME_MINI));
        decor = page("voice");
        assertNotNull("the key shown", text(decor, "OpenAI API 키로 연결해요"));
        assertNotNull("mini on the key shown", text(decor, "GPT Realtime 2.1 mini · 유료 API 키"));
        assertNull("the voice's own key row is the sign-in's, not the key's", text(decor, "OpenAI API 키 (선택)"));
        assertNull("no ‘최신’ voice on the key", find(decor, x -> x instanceof TextView t && x.isShown() && t.getText().toString().contains("· 최신")));
        View link = text(decor, "음성 모델"); showRow(decor, link); settle(shown);
        shot(decor, "openai_voice_gpt" + suffix);
        assertNotNull("the engine's footer names the key and the model", text(decor, "GPT 음성을 OpenAI API 키로 GPT Realtime 2.1 mini로 대화해요"));
        decor = page("interpret");
        assertNotNull("GPT 통역 shown", text(decor, "GPT Realtime Translate · OpenAI API 키"));
        assertNotNull("what GPT 통역 does not do, said", text(decor, "GPT 통역은 13개 언어로 옮겨요"));
        View engine = text(decor, "GPT 통역은 13개 언어로 옮겨요"); showRow(decor, engine); settle(shown);
        shot(decor, "openai_voice_interpreter" + suffix);

        // No key with the key picked: not usable, and it says so (never the sign-in instead).
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().remove(SecretStore.OPENAI_API).commit();
        assertFalse("no key, no GPT voice (the sign-in is not taken instead)", VoiceCredentials.usable(store, RealtimeVoice.Kind.GPT));
        assertNull(VoiceCredentials.get(store, RealtimeVoice.Kind.GPT, null));
        assertTrue(VoiceCredentials.assistantMissing(store, RealtimeVoice.Kind.GPT).contains("OpenAI API에서 키를 넣거나"));
        apiKeyed();

        // 음성조작: GPT Transcribe among Gemini's backups (first), as it is said, its key row under it.
        store.settings.edit().putString(VoiceControlService.STT_FIRST, VoiceControl.STT_GPT).commit();
        decor = page("control");
        View chosen = text(decor, "GPT Live Transcribe · OpenAI API 키"); assertNotNull("GPT the first backup, by its realtime model's name", chosen);
        View key = find(decor, x -> x instanceof TextView t && x.isShown() && t.getText().toString().equals("OpenAI API 키")); assertNotNull("its key row", key);
        assertNotNull("what it is told", text(decor, "앞 화면 앱·차트 봉·자주 가는 곳을 힌트로"));
        showRow(decor, key); settle(shown);
        shot(decor, "openai_voice_control" + suffix);

        // The OpenAI API page lists them, each opening its own place.
        decor = page(MainActivity.OPENAI_API_PAGE);
        for (String row : new String[]{"GPT 실시간 음성", "GPT 통역", "GPT Transcribe 받아쓰기"}) assertNotNull(row, text(decor, row));
        View uses = text(decor, "GPT 통역"); showRow(decor, uses); settle(shown);
        shot(decor, "openai_voice_api_page" + suffix);
    }
    @Test public void pagesOnAPhone() throws Exception { pages(""); }
    @Config(qualifiers = PopupMenuTests.FOLD)
    @Test public void pagesOnAnUnfoldedFold() throws Exception { pages("_fold"); }

    // ── 통역 on GPT Realtime Translate ────────────────────────────────────────────

    static final class FakeWire implements GptTranslate.Wire {
        final String url, key; final GptTranslate.Events events;
        final List<String> sent = Collections.synchronizedList(new ArrayList<>());
        volatile boolean closed;
        FakeWire(String url, String key, GptTranslate.Events events) { this.url = url; this.key = key; this.events = events; }
        @Override public boolean send(String text) { if (closed) return false; sent.add(text); return true; }
        @Override public void close() { closed = true; events.closed(1000, ""); }
        JSONObject last(String type) throws Exception {
            synchronized (sent) { for (int i = sent.size() - 1; i >= 0; i--) { JSONObject o = new JSONObject(sent.get(i)); if (type.equals(o.optString("type"))) return o; } }
            return null;
        }
    }
    private static byte[] tone(int amplitude, int samples) {
        byte[] out = new byte[samples * 2];
        for (int i = 0; i < samples; i++) { int v = (int) (amplitude * Math.sin(i * 2 * Math.PI * 220 / 16000.0)); out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8); }
        return out;
    }
    private static String delta(String type, byte[] pcm) throws Exception { return new JSONObject().put("type", type).put("delta", Base64.getEncoder().encodeToString(pcm)).toString(); }

    @Test public void gptInterpretsBothWays() throws Exception {
        AppStore store = store();
        List<FakeWire> wires = Collections.synchronizedList(new ArrayList<>());
        GptTranslate.keys = s -> "sk-test";
        GptTranslate.opener = (url, key, events) -> { FakeWire w = new FakeWire(url, key, events); wires.add(w); return w; };
        InterpreterConfig pair = new InterpreterConfig("ko", "en", InterpreterConfig.AUTO);
        List<String> said = Collections.synchronizedList(new ArrayList<>());
        boolean[] ready = {false};
        TranslationSession session = new TranslationSession(pair, new TranslationSession.Listener() {
            @Override public void ready() { ready[0] = true; }
            @Override public void input(String language, String text, boolean interim) { said.add("in:" + language + ":" + text + ":" + interim); }
            @Override public void output(String target, String text) { said.add("out:" + target + ":" + text); }
            @Override public void audio(String target, byte[] pcm) { said.add("audio:" + target + ":" + pcm.length); }
            @Override public void failed(String reason, boolean retryable) { said.add("failed:" + reason + ":" + retryable); }
        }, GptTranslate.factory(store, pair));
        session.connect();
        for (int i = 0; i < 200 && wires.size() < 2; i++) Thread.sleep(10);
        assertEquals("one socket per listener's language", 2, wires.size());
        for (FakeWire w : wires) { assertEquals(OpenAiVoice.TRANSLATE_URL, w.url); assertEquals("the key", "sk-test", w.key); w.events.opened(); }
        JSONObject[] updates = new JSONObject[2];
        for (int i = 0; i < 2; i++) updates[i] = wires.get(i).last("session.update");
        java.util.Map<String, JSONObject> byLanguage = new java.util.HashMap<>();
        for (JSONObject u : updates) byLanguage.put(u.getJSONObject("session").getJSONObject("audio").getJSONObject("output").getString("language"), u);
        assertEquals("English for the English listener and Korean for the Korean one", java.util.Set.of("en", "ko"), byLanguage.keySet());
        assertTrue("the first direction (to English) writes the speaker's words", byLanguage.get("en").getJSONObject("session").getJSONObject("audio").getJSONObject("input").has("transcription"));
        assertFalse("the other does not", byLanguage.get("ko").getJSONObject("session").getJSONObject("audio").getJSONObject("input").has("transcription"));
        assertFalse("not ready before the sessions are", ready[0]);
        for (FakeWire w : wires) w.events.message("{\"type\":\"session.updated\",\"session\":{}}");
        assertTrue("ready once both are", ready[0]);

        // 100 ms of the microphone (16 kHz) goes up to each as 100 ms of 24 kHz.
        session.audio(tone(6000, 1600));
        for (FakeWire w : wires) {
            JSONObject append = w.last("session.input_audio_buffer.append");
            assertNotNull("appended", append);
            int bytes = Base64.getDecoder().decode(append.getString("audio")).length;
            assertTrue("24 kHz: " + bytes, Math.abs(bytes - 4800) <= 4);
        }
        FakeWire en = wires.stream().filter(w -> { try { return w.last("session.update").toString().contains("\"en\""); } catch (Exception e) { return false; } }).findFirst().orElseThrow();
        FakeWire ko = wires.get(wires.get(0) == en ? 1 : 0);
        en.events.message(delta("session.output_audio.delta", tone(8000, 4800)));
        en.events.message("{\"type\":\"session.output_transcript.delta\",\"delta\":\"Hello\"}");
        en.events.message("{\"type\":\"session.input_transcript.delta\",\"delta\":\"안녕하세요\"}");
        ko.events.message("{\"type\":\"session.input_transcript.delta\",\"delta\":\"(the same words again)\"}");
        assertTrue("its speech played for the English listener: " + said, said.contains("audio:en:9600"));
        assertTrue("its words: " + said, said.contains("out:en:Hello"));
        assertTrue("the speaker's words, kept piece by piece: " + said, said.contains("in::안녕하세요:false"));
        assertFalse("the speaker's words once (the first direction's): " + said, said.stream().anyMatch(x -> x.contains("the same words again")));
        session.close();
        for (FakeWire w : wires) { assertTrue("closed", w.closed); assertNotNull("told to close", w.last("session.close")); }

        // A refusal before it is ready ends the start (not to be tried again as it is: the call then goes to Gemini).
        wires.clear(); said.clear();
        TranslationSession refused = new TranslationSession(pair, new TranslationSession.Listener() {
            @Override public void failed(String reason, boolean retryable) { said.add("failed:" + reason + ":" + retryable); }
        }, GptTranslate.factory(store, pair));
        refused.connect();
        for (int i = 0; i < 200 && wires.size() < 2; i++) Thread.sleep(10);
        wires.get(0).events.opened();
        wires.get(0).events.message("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"model_not_found\",\"message\":\"The model gpt-realtime-translate does not exist or you do not have access to it.\"}}");
        assertEquals("one failure: " + said, 1, said.size());
        assertTrue("OpenAI's words, not to be retried: " + said, said.get(0).startsWith("failed:GPT 통역: The model gpt-realtime-translate does not exist") && said.get(0).endsWith(":false"));
        refused.close();

        // No key: said, nothing opened.
        wires.clear(); said.clear();
        GptTranslate.keys = s -> "";
        TranslationSession keyless = new TranslationSession(pair, new TranslationSession.Listener() {
            @Override public void failed(String reason, boolean retryable) { said.add("failed:" + reason + ":" + retryable); }
        }, GptTranslate.factory(store, pair));
        keyless.connect();
        for (int i = 0; i < 200 && said.isEmpty(); i++) Thread.sleep(10);
        assertTrue("no key said: " + said, !said.isEmpty() && said.get(0).contains("OpenAI API 키가 없어요"));
        assertTrue("no socket", wires.isEmpty());
        keyless.close();
    }

    // ── 음성조작's GPT Transcribe ───────────────────────────────────────────────

    private static byte[] frame(int amplitude, int seed) {
        byte[] out = new byte[3200];
        for (int i = 0; i < 1600; i++) { int v = (int) (amplitude * Math.sin((seed * 1600 + i) * 2 * Math.PI * 220 / 16000.0)); out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8); }
        return out;
    }
    private static void say(VoiceControlTests.FakeEar e, int voiceFrames) {
        for (int i = 0; i < 6; i++) { e.sink.audio(frame(40, i)); now += 100; }
        for (int i = 0; i < voiceFrames; i++) { e.sink.audio(frame(9000, i)); now += 100; }
        for (int i = 0; i < 12; i++) { e.sink.audio(frame(40, i)); now += 100; }
        idle();
    }
    private static boolean waitFor(AppStore store, String words) throws InterruptedException {
        for (int i = 0; i < 400; i++) { if (store.phoneLogText().contains(words)) return true; Thread.sleep(10); idle(); }
        return false;
    }
    record Sent(String url, String body) {}

    @Test public void theModeHearsByGptTranscribe() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        apiKeyed();
        store.settings.edit().putString(VoiceControlService.STT, VoiceControl.STT_GPT).commit();
        // GPT Transcribe per utterance (the way it hears when its stream cannot be used; LiveTranscribeTests has the stream).
        StreamEar.enabled = false;
        List<Sent> sent = Collections.synchronizedList(new ArrayList<>());
        List<OpenAiVoices.Reply> replies = Collections.synchronizedList(new ArrayList<>(List.of(
            new OpenAiVoices.Reply(200, "{\"text\":\"다음 곡\",\"languages\":[{\"code\":\"ko\"}]}"),
            new OpenAiVoices.Reply(429, "{\"error\":{\"message\":\"Rate limit reached for gpt-transcribe\",\"type\":\"requests\",\"code\":\"rate_limit_exceeded\"}}"),
            new OpenAiVoices.Reply(200, "{\"text\":\"[음악]\",\"languages\":[]}"),
            new OpenAiVoices.Reply(401, "{\"error\":{\"message\":\"Incorrect API key provided\",\"type\":\"invalid_request_error\",\"code\":\"invalid_api_key\"}}"))));
        OpenAiVoices.net = (url, key, headers, body, timeoutMs, cancel) -> {
            sent.add(new Sent(url, new String(body, StandardCharsets.UTF_8)));
            assertTrue("multipart with its boundary: " + headers, headers.getOrDefault("Content-Type", "").startsWith("multipart/form-data; boundary="));
            assertFalse("the key never in the headers handed over (read on the way out)", headers.containsKey("Authorization"));
            return replies.remove(0);
        };
        List<String> groq = Collections.synchronizedList(new ArrayList<>());
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { groq.add(url); return new GroqWork.Reply(200, java.util.Map.of(),
            url.contains("transcriptions") ? new JSONObject().put("text", "소리 줄여").toString()
                : "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}"); };
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { VoiceControlTests.FakeEar e = new VoiceControlTests.FakeEar(source); ears.add(e); return e; };
        VoiceControlVoice.maker = null;
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        try {
            assertTrue("the start line names it: " + store.phoneLogText(), store.phoneLogText().contains("받아쓰기 GPT"));
            assertEquals("one microphone", 1, ears.size());
            VoiceControlTests.FakeEar e = ears.get(0);
            say(e, 15);
            assertTrue("GPT Transcribe's words heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡"));
            assertEquals("one request for one utterance", 1, sent.size());
            Sent first = sent.get(0);
            assertEquals(OpenAiVoice.TRANSCRIBE_URL, first.url());
            assertTrue("gpt-transcribe asked: " + first.body().substring(0, 200), first.body().contains("name=\"model\"\r\n\r\ngpt-transcribe"));
            assertTrue("Korean as languages[]", first.body().contains("name=\"languages[]\"\r\n\r\nko"));
            assertFalse("never language beside languages", first.body().contains("name=\"language\"\r\n"));
            assertTrue("the utterance as a WAV", first.body().contains("filename=\"voice.wav\"") && first.body().contains("RIFF"));
            assertTrue("no Groq request for the words or the act (다음 곡 is the fast path): " + groq, groq.isEmpty());

            say(e, 15);
            assertTrue("busy said: " + store.phoneLogText(), waitFor(store, "OpenAI가 지금 바빠요 (HTTP 429)"));
            say(e, 15);
            for (int i = 0; i < 300 && sent.size() < 3; i++) { Thread.sleep(10); idle(); }
            assertEquals("asked again after busy", 3, sent.size());
            Thread.sleep(50); idle();
            assertFalse("a bracketed sound alone is nothing said", store.phoneLogText().contains("음성조작 들림 · [음악]"));

            say(e, 15);
            assertTrue("the refusal and the next recognizer said: " + store.phoneLogText(), waitFor(store, "OpenAI가 이 API 키를 받지 않아요 · 설정 → AI 연결 → OpenAI API에서 키를 확인해 주세요 · Whisper로 들어요"));
            assertEquals(4, sent.size());
            for (int i = 0; i < 100 && ears.size() < 2; i++) { Thread.sleep(10); idle(); }
            VoiceControlTests.FakeEar next = ears.get(ears.size() - 1);
            say(next, 15);
            assertTrue("Whisper heard the next one: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 소리 줄여"));
            assertEquals("GPT Transcribe not asked again this run", 4, sent.size());
        } finally { service.onDestroy(); StreamEar.enabled = true; }
    }
}
