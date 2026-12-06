package dev.jun.gyeot;

import dev.jun.gyeot.core.InterpreterConfig;
import dev.jun.gyeot.core.OpenAiVoice;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

/**
 * 통역 on GPT Realtime Translate (core/OpenAiVoice; 준: "이런걸 해당기능에서 선택할 수는 없어?", "Api"): one direction of
 * TranslationSession, a WebSocket to OpenAI's translations endpoint with the listener's language, beside (in place of)
 * Gemini Live Translate's. The microphone's Gemini-shaped 16 kHz audio goes up as 24 kHz PCM16, silence too (the session is
 * continuous); the translated speech, its words and the speaker's words come back as Gemini's do, so TranslationSession plays
 * them in order the same way. The key is an OpenAI Platform key (OpenAiVoices.key), read off the main thread; it is used only
 * when 준 picked GPT for the interpreter.
 */
final class GptTranslate implements TranslationSession.Channel {
    private static final ScheduledExecutorService CLOCK = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "gyeot-gpt-translate"); t.setDaemon(true); return t; });
    private static final long CONNECT_MS = 15_000, READY_MS = 4_000;

    /** What the socket does (tests put a fake one here). */
    interface Wire { boolean send(String text); void close(); }
    interface Events { void opened(); void message(String text); void closed(int code, String reason); void error(String message); }
    interface Opener { Wire open(String url, String key, Events events); }
    static volatile Opener opener = GptTranslate::socket;
    /** Where the key comes from (tests: no AndroidKeyStore to open the saved one). */
    static volatile java.util.function.Function<AppStore, String> keys = OpenAiVoices::key;

    /** The factory TranslationSession takes: the first target's direction writes the speaker's words. */
    static TranslationSession.Factory factory(AppStore store, InterpreterConfig config) {
        String first = config.targets()[0];
        return (target, listener) -> new GptTranslate(store, target, target.equals(first), listener);
    }

    private final AppStore store;
    private final String target;
    private final boolean writeInput;
    private final GeminiSession.Listener listener;
    private final OpenAiVoice.Upsampler up = new OpenAiVoice.Upsampler();
    private volatile Wire wire;
    private volatile boolean ready, stopped, failed;
    private volatile String lastError = "";
    private Runnable afterClosed;

    GptTranslate(AppStore store, String target, boolean writeInput, GeminiSession.Listener listener) {
        this.store = store; this.target = target; this.writeInput = writeInput; this.listener = listener;
    }

    @Override public void connect() {
        CLOCK.schedule(() -> { if (!ready && !stopped) fail("GPT 통역 연결 시간이 초과됐어요. 네트워크를 확인해 주세요.", true); }, CONNECT_MS, TimeUnit.MILLISECONDS);
        Thread open = new Thread(() -> {
            if (stopped) return;
            String key = keys.apply(store);
            if (key.isBlank()) { fail("GPT 통역에 쓸 OpenAI API 키가 없어요. 설정 → AI 연결 → OpenAI API에서 넣어 주세요.", false); return; }
            Wire w = opener.open(OpenAiVoice.TRANSLATE_URL, key, new Events() {
                @Override public void opened() { onOpen(); }
                @Override public void message(String text) { onMessage(text); }
                @Override public void closed(int code, String reason) { onClose(code, reason); }
                @Override public void error(String message) { lastError = message == null ? "" : message; }
            });
            wire = w;
            if (stopped) w.close();
        }, "gyeot-gpt-translate-open");
        open.setDaemon(true); open.start();
    }
    private void onOpen() {
        Wire w = wire;
        if (stopped || w == null) return;
        listener.opened();
        if (!w.send(OpenAiVoice.translateSession(target, writeInput).toString())) { fail("GPT 통역 연결이 바로 끊겼어요.", true); return; }
        // A server that takes the session without saying so still translates.
        CLOCK.schedule(this::becomeReady, READY_MS, TimeUnit.MILLISECONDS);
    }
    private synchronized void becomeReady() {
        if (ready || stopped) return;
        ready = true; listener.ready();
    }
    private void onMessage(String text) {
        if (stopped) return;
        OpenAiVoice.Event e = OpenAiVoice.event(text);
        switch (e.kind()) {
            case READY -> { if ("session.updated".equals(e.text())) becomeReady(); }
            case AUDIO -> { if (e.audio() != null && e.audio().length > 0) listener.audio(e.audio()); }
            case OUTPUT_TEXT -> { if (!e.text().isEmpty()) listener.outputText(e.text()); }
            // The speaker's words come in pieces, each kept (not a draft of the whole), as Gemini's final transcription pieces.
            case INPUT_TEXT -> { if (!e.text().isEmpty()) listener.transcriptLanguage(e.text(), "", false); }
            case ERROR -> fail("GPT 통역: " + (e.text().isEmpty() ? "OpenAI가 오류를 알렸어요" : e.text()), ready);
            case CLOSED -> fail("GPT 통역 연결이 닫혔어요.", true);
            default -> {}
        }
    }
    private void onClose(int code, String reason) {
        Runnable done;
        synchronized (this) { done = afterClosed; afterClosed = null; }
        if (done != null) done.run();
        if (stopped) return;
        String why = (reason == null || reason.isBlank() ? lastError : reason).strip();
        int status = dev.jun.gyeot.core.RealtimeVoice.refused(why);
        if (status == 401 || status == 403) { fail("OpenAI가 이 API 키로 GPT 통역을 열지 않았어요 (HTTP " + status + "). 설정 → AI 연결 → OpenAI API의 키와 모델 권한을 확인해 주세요.", false); return; }
        if (status == 404) { fail("이 API 키로는 GPT Realtime Translate를 쓸 수 없어요 (HTTP 404).", false); return; }
        if (status == 429) { fail("OpenAI 한도나 크레딧 때문에 GPT 통역을 열지 못했어요 (HTTP 429).", false); return; }
        fail("GPT 통역 연결이 끊겼어요 (" + code + (why.isEmpty() ? "" : ": " + (why.length() > 120 ? why.substring(0, 120) + "…" : why)) + ")", ready);
    }
    private void fail(String reason, boolean retryable) {
        if (stopped || failed) return;
        failed = true;
        listener.failed(reason, retryable);
    }

    /** The interpreter's audio (Gemini's realtimeInput, 16 kHz) as 24 kHz appended; the end of a stream is no event here. */
    @Override public boolean send(JSONObject message) {
        Wire w = wire;
        if (stopped || w == null || !ready) return false;
        JSONObject input = message.optJSONObject("realtimeInput");
        if (input == null) return true;
        JSONObject audio = input.optJSONObject("audio");
        if (audio == null) return true;
        byte[] pcm;
        try { pcm = Base64.getDecoder().decode(audio.optString("data")); } catch (IllegalArgumentException bad) { return true; }
        byte[] up24;
        synchronized (up) { up24 = up.push(pcm); }
        return up24.length == 0 || w.send(OpenAiVoice.translateAudio(up24).toString());
    }
    @Override public void close() {
        if (stopped) return;
        stopped = true;
        Wire w = wire;
        if (w != null) { w.send(OpenAiVoice.translateClose().toString()); w.close(); }
        else { Runnable done; synchronized (this) { done = afterClosed; afterClosed = null; } if (done != null) done.run(); }
    }
    @Override public void afterClosed(Runnable done) {
        boolean now;
        synchronized (this) { now = stopped && wire == null; if (!now) afterClosed = done; }
        if (now) done.run();
    }

    /** The real socket: the key in the Authorization header, the URL with the model. */
    private static Wire socket(String url, String key, Events events) {
        WebSocketClient client = new WebSocketClient(URI.create(url), new Draft_6455(), Map.of("Authorization", "Bearer " + key), (int) CONNECT_MS) {
            @Override public void onOpen(ServerHandshake handshake) { events.opened(); }
            @Override public void onMessage(String text) { events.message(text); }
            @Override public void onMessage(ByteBuffer bytes) {}
            @Override public void onClose(int code, String reason, boolean remote) { events.closed(code, reason); }
            @Override public void onError(Exception error) { events.error(error == null ? "" : error.getMessage()); }
        };
        client.setConnectionLostTimeout(30); client.setTcpNoDelay(true);
        client.connect();
        return new Wire() {
            @Override public boolean send(String text) { try { client.send(text); return true; } catch (Exception lost) { return false; } }
            @Override public void close() { try { client.close(); } catch (Exception ignored) {} }
        };
    }
}
