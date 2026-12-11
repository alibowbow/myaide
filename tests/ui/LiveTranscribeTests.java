package dev.jun.gyeot;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import dev.jun.gyeot.core.LiveTranscribe;
import dev.jun.gyeot.core.OpenAiVoice;
import dev.jun.gyeot.core.VoiceControl;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 음성조작 받아쓰기 as it is said, Gemini the one and the rest its backups (준: "저기 선택메뉴들 모두 라이브로 바꿔줘", "기본을
 * 제미나이로 하고 나머지는 백업요원으로 하자"). With no Gemini key the first backup hears: ElevenLabs Scribe Realtime over a fake
 * socket (the URL, the key's header, chunks of voice only and one commit at the end of each utterance, the words heard; the
 * socket kept for the next one, closed when idle and opened again with the voice held meanwhile; ElevenLabs refusing the key:
 * the next backup), and GPT Live Transcribe (the session update and a plainer one when refused, 24 kHz appends, the commit,
 * deltas and the completed words; every session refused: that utterance and the rest per utterance). The newest models
 * first (준: "일레븐랩스는 Scribe v3 live자나", "Gpt모델도 라이브모델로 바꿨어?"), the one before when a key cannot open them:
 * Scribe v3 Live refused at the door or after it opened → Scribe v2 Realtime with the voice sent again; gpt-live-transcribe
 * refused as a model → gpt-realtime-whisper on the same socket, and from then on. No HTTP request for
 * the words while the stream hears.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class LiveTranscribeTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static long now = 9_000_000;
    private final StreamEar.Opener realOpener = StreamEar.opener;
    private final ElevenLabsAccount.Net realEleven = ElevenLabsAccount.net;
    private final OpenAiVoices.Net realOpenAi = OpenAiVoices.net;
    private final GroqWork.Net realGroq = GroqWork.net;

    @After public void restore() {
        StreamEar.opener = realOpener; StreamEar.idleMs = 0; StreamEar.enabled = true; StreamEar.scribeOld = false; StreamEar.gptOld = false;
        ElevenLabsAccount.net = realEleven; OpenAiVoices.net = realOpenAi; GroqWork.net = realGroq;
        VoiceControlService.streamKeys = (store, which) -> VoiceControl.STT_SCRIBE.equals(which) ? store.elevenlabs.key() : OpenAiVoices.key(store);
    }

    /** A fake socket: what the app sent, and the server's side to drive. */
    static final class Wire implements StreamEar.Wire {
        final String url; final Map<String, String> headers; final StreamEar.Events events;
        final List<String> sent = Collections.synchronizedList(new ArrayList<>());
        volatile boolean closed;
        Wire(String url, Map<String, String> headers, StreamEar.Events events) { this.url = url; this.headers = headers; this.events = events; }
        @Override public boolean send(String text) { if (closed) return false; sent.add(text); return true; }
        @Override public void close() { if (closed) return; closed = true; events.closed(1000, ""); }
        List<JSONObject> of(String field, String type) throws Exception {
            List<JSONObject> out = new ArrayList<>();
            synchronized (sent) { for (String s : sent) { JSONObject j = new JSONObject(s); if (type.equals(j.optString(field))) out.add(j); } }
            return out;
        }
    }
    private static List<Wire> fakeSockets() {
        List<Wire> wires = Collections.synchronizedList(new ArrayList<>());
        StreamEar.opener = (url, headers, events) -> { Wire w = new Wire(url, headers, events); wires.add(w); return w; };
        VoiceControlService.streamKeys = (store, which) -> "k-" + which;
        return wires;
    }
    private static byte[] tone(int amplitude, int seed) {
        byte[] out = new byte[3200];
        for (int i = 0; i < 1600; i++) { int v = (int) (amplitude * Math.sin((seed * 1600 + i) * 2 * Math.PI * 220 / 16000.0)); out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8); }
        return out;
    }
    private static void say(VoiceControlTests.FakeEar e, int voiceFrames) {
        for (int i = 0; i < 6; i++) { e.sink.audio(tone(40, i)); now += 100; }
        for (int i = 0; i < voiceFrames; i++) { e.sink.audio(tone(9000, i)); now += 100; }
        for (int i = 0; i < 12; i++) { e.sink.audio(tone(40, i)); now += 100; }
        idle();
    }
    private static boolean waitFor(AppStore store, String words) throws InterruptedException {
        for (int i = 0; i < 400; i++) { if (store.phoneLogText().contains(words)) return true; Thread.sleep(10); idle(); }
        return false;
    }
    private static <T> T await(java.util.function.Supplier<T> get) throws InterruptedException {
        for (int i = 0; i < 400; i++) { T t = get.get(); if (t != null) return t; Thread.sleep(10); idle(); }
        return null;
    }
    private static Wire wire(List<Wire> wires, int n) throws InterruptedException { return await(() -> wires.size() > n ? wires.get(n) : null); }
    private static VoiceControlService start(Application app, List<VoiceControlTests.FakeEar> ears) {
        VoiceControlService.clock = () -> now;
        VoiceControlService.ears = source -> { VoiceControlTests.FakeEar e = new VoiceControlTests.FakeEar(source); ears.add(e); return e; };
        VoiceControlVoice.maker = null;
        VoiceControlService service = Robolectric.buildService(VoiceControlService.class, new Intent(app, VoiceControlService.class).setAction(VoiceControlService.START)).create().startCommand(0, 1).get();
        idle();
        return service;
    }

    @Test public void scribeHearsAsItIsSaidWhenGeminiCannot() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.ELEVENLABS, "iv:sealed").commit();
        List<Wire> wires = fakeSockets();
        List<String> batch = Collections.synchronizedList(new ArrayList<>());
        ElevenLabsAccount.net = (method, url, key, headers, body, timeoutMs, cancel) -> { batch.add(url); return new ElevenLabsAccount.Reply(500, "{}"); };
        List<String> groq = Collections.synchronizedList(new ArrayList<>());
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { groq.add(url); return new GroqWork.Reply(200, Map.of(),
            url.contains("transcriptions") ? new JSONObject().put("text", "화면 밝게").toString() : "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}"); };
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService service = start(app, ears);
        try {
            assertTrue("no Gemini key: the first backup hears, named in the start line: " + store.phoneLogText(), store.phoneLogText().contains("받아쓰기 Scribe"));
            assertEquals("one microphone", 1, ears.size());
            VoiceControlTests.FakeEar e = ears.get(0);
            assertTrue("no socket before a voice (silence is never sent)", wires.isEmpty());

            // The first utterance: the socket opens at the voice, the voice held until ElevenLabs says the session started.
            say(e, 15);
            Wire w = wire(wires, 0); assertNotNull("a socket at the first voice", w);
            assertEquals(LiveTranscribe.SCRIBE_URL, w.url);
            assertEquals("the key in xi-api-key, never in the URL", "k-scribe", w.headers.get("xi-api-key"));
            w.events.opened();
            w.events.message("{\"message_type\":\"session_started\",\"session_id\":\"s1\",\"config\":{}}");
            await(() -> { try { return w.of("message_type", "input_audio_chunk").stream().anyMatch(j -> j.optBoolean("commit")) ? Boolean.TRUE : null; } catch (Exception x) { return null; } });
            List<JSONObject> chunks = w.of("message_type", "input_audio_chunk");
            JSONObject last = chunks.get(chunks.size() - 1);
            assertTrue("the end of the utterance is one commit, last: " + last, last.getBoolean("commit") && last.getString("audio_base_64").isEmpty());
            int voice = 0;
            for (JSONObject c : chunks.subList(0, chunks.size() - 1)) { assertFalse(c.getBoolean("commit")); assertEquals(16000, c.getInt("sample_rate")); voice += Base64.getDecoder().decode(c.getString("audio_base_64")).length; }
            assertTrue("the voice went (held while it opened), not the quiet before it: " + voice, voice >= 15 * 3200 && voice < 28 * 3200);
            assertEquals("one commit", 1, chunks.stream().filter(c -> c.optBoolean("commit")).count());
            w.events.message("{\"message_type\":\"partial_transcript\",\"text\":\"다음\"}");
            w.events.message("{\"message_type\":\"committed_transcript\",\"text\":\"다음 곡\"}");
            assertTrue("Scribe's words heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡"));
            assertTrue("no per-utterance request: " + batch, batch.isEmpty());

            // The next utterance on the same socket: sent as it is said, the commit at once.
            int before = w.sent.size();
            say(e, 15);
            assertTrue("sent as it was said", w.sent.size() > before + 10);
            assertTrue("committed at the end", new JSONObject(w.sent.get(w.sent.size() - 1)).getBoolean("commit"));
            w.events.message("{\"message_type\":\"committed_transcript\",\"text\":\"소리 줄여\"}");
            assertTrue(waitFor(store, "음성조작 들림 · 소리 줄여"));
            assertEquals("the socket kept for it", 1, wires.size());

            // Idle: the app closes it; the next voice opens another, held until it is ready.
            StreamEar.idleMs = 150;
            w.events.message("{\"message_type\":\"warning\",\"warning\":\"touch\"}");
            for (int i = 0; i < 100 && !w.closed; i++) { Thread.sleep(10); idle(); }
            assertTrue("closed when idle (ElevenLabs closes one that hears nothing for 15 s)", w.closed);
            StreamEar.idleMs = 0;
            say(e, 15);
            Wire w2 = wire(wires, 1); assertNotNull("opened again at the next voice", w2);
            w2.events.opened();
            w2.events.message("{\"message_type\":\"session_started\",\"session_id\":\"s2\",\"config\":{}}");
            await(() -> w2.sent.size() > 10 ? Boolean.TRUE : null);
            w2.events.message("{\"message_type\":\"committed_transcript\",\"text\":\"이전 곡\"}");
            assertTrue("the voice said while it opened heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 이전 곡"));

            // ElevenLabs refuses the key: the next backup (Whisper, free) hears from now, said once.
            w2.events.message("{\"message_type\":\"auth_error\",\"error\":\"Double check your API key\"}");
            assertTrue("the refusal and the next backup said: " + store.phoneLogText(), waitFor(store, "ElevenLabs가 이 키를 받지 않아요"));
            assertTrue(waitFor(store, "Whisper로 들어요"));
            for (int i = 0; i < 100 && ears.size() < 2; i++) { Thread.sleep(10); idle(); }
            say(ears.get(ears.size() - 1), 15);
            assertTrue("Whisper heard the next one: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 화면 밝게"));
            assertEquals("no socket again this run", 2, wires.size());
        } finally { service.onDestroy(); }
    }

    @Test public void gptHearsAsItIsSaidAndPerUtteranceWhenItsSessionIsRefused() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        store.settings.edit().putString(VoiceControlService.STT_FIRST, VoiceControl.STT_GPT).commit();
        List<Wire> wires = fakeSockets();
        List<String> batch = Collections.synchronizedList(new ArrayList<>());
        OpenAiVoices.net = (url, key, headers, body, timeoutMs, cancel) -> { batch.add(new String(body, StandardCharsets.UTF_8)); return new OpenAiVoices.Reply(200, "{\"text\":\"홈 화면 가 줘\"}"); };
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> new GroqWork.Reply(200, Map.of(), "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}");
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService service = start(app, ears);
        try {
            assertTrue("GPT put first among the backups: " + store.phoneLogText(), store.phoneLogText().contains("받아쓰기 GPT"));
            VoiceControlTests.FakeEar e = ears.get(0);
            say(e, 15);
            Wire w = wire(wires, 0); assertNotNull(w);
            assertEquals(LiveTranscribe.GPT_URL, w.url);
            assertEquals("Bearer k-gpt", w.headers.get("Authorization"));
            w.events.opened();
            w.events.message("{\"type\":\"session.created\",\"session\":{}}");
            JSONObject update = new JSONObject(await(() -> w.sent.isEmpty() ? null : w.sent.get(0)));
            assertEquals("session.update", update.getString("type"));
            JSONObject input = update.getJSONObject("session").getJSONObject("audio").getJSONObject("input");
            assertEquals("gpt-live-transcribe", input.getJSONObject("transcription").getString("model"));
            assertEquals("languages, plural, for this model", "[\"ko\"]", input.getJSONObject("transcription").getJSONArray("languages").toString());
            assertTrue("the app ends each utterance (turn_detection null)", input.has("turn_detection") && input.isNull("turn_detection"));
            // Refused once: a plainer session goes.
            w.events.message("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"unknown_parameter\",\"message\":\"Unknown parameter\",\"param\":\"session.audio.input.transcription.keywords\"}}");
            await(() -> w.sent.size() >= 2 ? Boolean.TRUE : null);
            JSONObject plainer = new JSONObject(w.sent.get(1));
            JSONObject plainerT = plainer.getJSONObject("session").getJSONObject("audio").getJSONObject("input").getJSONObject("transcription");
            assertFalse("tier 1: no keywords", plainerT.has("keywords"));
            assertEquals("still the live model", "gpt-live-transcribe", plainerT.getString("model"));
            w.events.message("{\"type\":\"session.updated\",\"session\":{}}");
            await(() -> { try { return w.of("type", "input_audio_buffer.commit").isEmpty() ? null : Boolean.TRUE; } catch (Exception x) { return null; } });
            int up = 0;
            for (JSONObject a : w.of("type", "input_audio_buffer.append")) up += Base64.getDecoder().decode(a.getString("audio")).length;
            assertTrue("the voice at 24 kHz (1.5 times the 16 kHz bytes): " + up, up >= 15 * 4800 - 4 && up < 28 * 4800);
            assertEquals("one commit", 1, w.of("type", "input_audio_buffer.commit").size());
            w.events.message("{\"type\":\"input_audio_buffer.committed\",\"item_id\":\"i1\"}");
            w.events.message("{\"type\":\"conversation.item.input_audio_transcription.delta\",\"item_id\":\"i1\",\"delta\":\"다음 \"}");
            w.events.message("{\"type\":\"conversation.item.input_audio_transcription.delta\",\"item_id\":\"i1\",\"delta\":\"곡\"}");
            w.events.message("{\"type\":\"conversation.item.input_audio_transcription.completed\",\"item_id\":\"i1\",\"transcript\":\"다음 곡\"}");
            assertTrue("GPT's words heard: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡"));
            assertTrue("no per-utterance request while it streams", batch.isEmpty());
            w.close();

            // A new socket whose every session is refused: that utterance per utterance, then per utterance from now.
            say(e, 15);
            Wire w2 = wire(wires, 1); assertNotNull(w2);
            w2.events.opened();
            w2.events.message("{\"type\":\"session.created\",\"session\":{}}");
            for (int tier = 0; tier < LiveTranscribe.SESSION_TIERS; tier++) {
                int n = tier + 1;
                await(() -> w2.sent.size() >= n ? Boolean.TRUE : null);
                w2.events.message("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"invalid_value\",\"message\":\"Invalid value\",\"param\":\"session.type\"}}");
            }
            assertTrue("said once: " + store.phoneLogText(), waitFor(store, "GPT Live Transcribe 연결이 안 돼 말이 끝난 뒤 보내요"));
            assertTrue("the utterance said meanwhile heard per utterance: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 홈 화면 가 줘"));
            assertEquals(1, batch.size());
            assertTrue("gpt-transcribe asked: " + batch.get(0).substring(0, 120), batch.get(0).contains("name=\"model\"\r\n\r\n" + OpenAiVoice.TRANSCRIBE_MODEL));
            for (int i = 0; i < 100 && ears.size() < 2; i++) { Thread.sleep(10); idle(); }
            say(ears.get(ears.size() - 1), 15);
            for (int i = 0; i < 300 && batch.size() < 2; i++) { Thread.sleep(10); idle(); }
            assertEquals("the next utterance per utterance too", 2, batch.size());
            assertEquals("no socket again this run", 2, wires.size());
        } finally { service.onDestroy(); }
    }

    /**
     * Scribe v3 Live first; a key that cannot open it (refused at the door: HTTP 400) is heard by Scribe v2 Realtime at once,
     * said once in the phone log, and from then on. Refused after it opened, before any words (invalid_request), the voice it
     * was sent goes again to v2 Realtime: no utterance lost to the switch.
     */
    @Test public void scribeV3LiveRefusedIsHeardByV2Realtime() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.ELEVENLABS, "iv:sealed").commit();
        List<Wire> wires = fakeSockets();
        List<String> batch = Collections.synchronizedList(new ArrayList<>());
        ElevenLabsAccount.net = (method, url, key, headers, body, timeoutMs, cancel) -> { batch.add(url); return new ElevenLabsAccount.Reply(500, "{}"); };
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> new GroqWork.Reply(200, Map.of(), "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}");
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService service = start(app, ears);
        try {
            VoiceControlTests.FakeEar e = ears.get(0);
            // Refused at the door: v2 Realtime opened at once, the voice held until it started.
            say(e, 15);
            Wire w0 = wire(wires, 0); assertNotNull(w0);
            assertTrue("v3 Live asked first: " + w0.url, w0.url.contains("model_id=scribe_v3_live"));
            w0.events.closed(1002, "Invalid status code received: 400 Status line: HTTP/1.1 400 Bad Request");
            Wire w1 = wire(wires, 1); assertNotNull("opened again at once", w1);
            assertEquals(LiveTranscribe.scribeUrl(true), w1.url);
            assertTrue("said once: " + store.phoneLogText(), waitFor(store, "이 키로 Scribe v3 Live를 열 수 없어 Scribe v2 Realtime으로 들어요 · HTTP 400"));
            w1.events.opened();
            w1.events.message("{\"message_type\":\"session_started\",\"session_id\":\"s1\",\"config\":{}}");
            await(() -> { try { return w1.of("message_type", "input_audio_chunk").stream().anyMatch(j -> j.optBoolean("commit")) ? Boolean.TRUE : null; } catch (Exception x) { return null; } });
            w1.events.message("{\"message_type\":\"committed_transcript\",\"text\":\"다음 곡\"}");
            assertTrue("v2 Realtime heard it: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡"));
            assertFalse("the dead socket was sent nothing", w0.sent.stream().anyMatch(s -> s.contains("input_audio_chunk")));

            // Closed when idle; v2 Realtime from then on.
            StreamEar.idleMs = 150;
            w1.events.message("{\"message_type\":\"warning\",\"warning\":\"touch\"}");
            for (int i = 0; i < 100 && !w1.closed; i++) { Thread.sleep(10); idle(); }
            StreamEar.idleMs = 0;
            say(e, 15);
            Wire w2 = wire(wires, 2); assertNotNull(w2);
            assertEquals("v2 Realtime from then on", LiveTranscribe.scribeUrl(true), w2.url);
            w2.events.opened(); w2.events.message("{\"message_type\":\"session_started\",\"session_id\":\"s2\",\"config\":{}}");
            await(() -> w2.sent.size() > 10 ? Boolean.TRUE : null);
            w2.events.message("{\"message_type\":\"committed_transcript\",\"text\":\"이전 곡\"}");
            assertTrue(waitFor(store, "음성조작 들림 · 이전 곡"));

            // A new run's v3 Live refused after it opened, before any words: what it was sent goes again to v2 Realtime.
            StreamEar.scribeOld = false;
            StreamEar.idleMs = 150;
            w2.events.message("{\"message_type\":\"warning\",\"warning\":\"touch\"}");
            for (int i = 0; i < 100 && !w2.closed; i++) { Thread.sleep(10); idle(); }
            StreamEar.idleMs = 0;
            say(e, 15);
            Wire w3 = wire(wires, 3); assertNotNull(w3);
            assertTrue(w3.url.contains("model_id=scribe_v3_live"));
            w3.events.opened(); w3.events.message("{\"message_type\":\"session_started\",\"session_id\":\"s3\",\"config\":{}}");
            await(() -> { try { return w3.of("message_type", "input_audio_chunk").stream().anyMatch(j -> j.optBoolean("commit")) ? Boolean.TRUE : null; } catch (Exception x) { return null; } });
            int sentToV3 = w3.of("message_type", "input_audio_chunk").size();
            w3.events.message("{\"message_type\":\"invalid_request\",\"error\":\"Model scribe_v3_live is not available\"}");
            Wire w4 = wire(wires, 4); assertNotNull("v2 Realtime opened at once", w4);
            assertEquals(LiveTranscribe.scribeUrl(true), w4.url);
            w4.events.opened();
            await(() -> w4.sent.size() >= sentToV3 ? Boolean.TRUE : null);
            assertEquals("the voice v3 Live never answered sent again, with its commit", sentToV3, w4.of("message_type", "input_audio_chunk").size());
            assertTrue(new JSONObject(w4.sent.get(w4.sent.size() - 1)).getBoolean("commit"));
            w4.events.message("{\"message_type\":\"session_started\",\"session_id\":\"s4\",\"config\":{}}");
            w4.events.message("{\"message_type\":\"committed_transcript\",\"text\":\"소리 줄여\"}");
            assertTrue("heard after the switch: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 소리 줄여"));
            assertTrue("no per-utterance request: " + batch, batch.isEmpty());
        } finally { service.onDestroy(); }
    }

    /**
     * GPT Live Transcribe first (gpt-live-transcribe, languages); refused as a model, gpt-realtime-whisper is asked on the
     * same socket at once (language, turn_detection null), said once, and the next socket starts with it.
     */
    @Test public void gptLiveTranscribeRefusedIsHeardByRealtimeWhisper() throws Exception {
        Application app = RuntimeEnvironment.getApplication(); AppStore store = ((GyeotApp) app).store();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        BrowserModelTests.groq(store);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        store.settings.edit().putString(VoiceControlService.STT_FIRST, VoiceControl.STT_GPT).commit();
        List<Wire> wires = fakeSockets();
        List<String> batch = Collections.synchronizedList(new ArrayList<>());
        OpenAiVoices.net = (url, key, headers, body, timeoutMs, cancel) -> { batch.add(url); return new OpenAiVoices.Reply(500, "{}"); };
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> new GroqWork.Reply(200, Map.of(), "{\"choices\":[{\"message\":{\"content\":\"{\\\"act\\\":\\\"ignore\\\"}\"}}]}");
        List<VoiceControlTests.FakeEar> ears = new ArrayList<>();
        VoiceControlService service = start(app, ears);
        try {
            VoiceControlTests.FakeEar e = ears.get(0);
            say(e, 15);
            Wire w = wire(wires, 0); assertNotNull(w);
            w.events.opened();
            w.events.message("{\"type\":\"session.created\",\"session\":{}}");
            JSONObject first = new JSONObject(await(() -> w.sent.isEmpty() ? null : w.sent.get(0)));
            assertEquals("gpt-live-transcribe", first.getJSONObject("session").getJSONObject("audio").getJSONObject("input").getJSONObject("transcription").getString("model"));
            w.events.message("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"model_not_found\",\"message\":\"The model gpt-live-transcribe does not exist or you do not have access to it.\"}}");
            await(() -> w.sent.size() >= 2 ? Boolean.TRUE : null);
            JSONObject input = new JSONObject(w.sent.get(1)).getJSONObject("session").getJSONObject("audio").getJSONObject("input");
            JSONObject t = input.getJSONObject("transcription");
            assertEquals("straight to Realtime Whisper", "gpt-realtime-whisper", t.getString("model"));
            assertEquals("ko", t.getString("language")); assertFalse(t.has("languages"));
            assertTrue("the app still ends each utterance", input.isNull("turn_detection"));
            assertTrue("said once: " + store.phoneLogText(), waitFor(store, "이 키로 GPT Live Transcribe를 열 수 없어 GPT Realtime Whisper로 들어요"));
            assertFalse("not taken for a refused key", store.phoneLogText().contains("OpenAI가 이 API 키를 받지 않아요"));
            w.events.message("{\"type\":\"session.updated\",\"session\":{}}");
            await(() -> { try { return w.of("type", "input_audio_buffer.commit").isEmpty() ? null : Boolean.TRUE; } catch (Exception x) { return null; } });
            w.events.message("{\"type\":\"input_audio_buffer.committed\",\"item_id\":\"i1\"}");
            w.events.message("{\"type\":\"conversation.item.input_audio_transcription.completed\",\"item_id\":\"i1\",\"transcript\":\"다음 곡\"}");
            assertTrue("Realtime Whisper heard it: " + store.phoneLogText(), waitFor(store, "음성조작 들림 · 다음 곡"));
            w.close();
            say(e, 15);
            Wire w2 = wire(wires, 1); assertNotNull(w2);
            w2.events.opened();
            w2.events.message("{\"type\":\"session.created\",\"session\":{}}");
            JSONObject again = new JSONObject(await(() -> w2.sent.isEmpty() ? null : w2.sent.get(0)));
            assertEquals("Realtime Whisper from then on", "gpt-realtime-whisper", again.getJSONObject("session").getJSONObject("audio").getJSONObject("input").getJSONObject("transcription").getString("model"));
            assertTrue("no per-utterance request: " + batch, batch.isEmpty());
        } finally { service.onDestroy(); }
    }
}
