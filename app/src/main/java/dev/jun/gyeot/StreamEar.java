package dev.jun.gyeot;

import dev.jun.gyeot.core.LiveTranscribe;
import dev.jun.gyeot.core.OpenAiVoice;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

/**
 * ElevenLabs Scribe Realtime or GPT Realtime Whisper heard as Gemini Transcribe Live 1 is (core/LiveTranscribe; 준: "저기
 * 선택메뉴들 모두 라이브로 바꿔줘"): the same surface as a Gemini dictation session (connect, send Gemini's realtimeInput,
 * close; the words to a GeminiSession.Listener), so 음성조작's hearing uses one way of streaming for the three. The audio is
 * the voice gate's (only voice is sent: silence is never billed); Gemini's audioStreamEnd is the end of an utterance (a
 * commit). The key is read off the main thread where the socket opens.
 *
 * <p>How it ends, for the hearing to decide: refused (the key, its credits: another recognizer hears), broken (the shape was
 * refused: the same recognizer per utterance), or for now (the next voice opens again). A socket idle for a while is closed
 * by the app (ElevenLabs closes one that hears nothing for 15 s) and said as Gemini's goAway: opened again at the next voice.
 */
final class StreamEar {
    private static final ScheduledExecutorService CLOCK = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "gyeot-stream-ear"); t.setDaemon(true); return t; });
    private static final long CONNECT_MS = 10_000, READY_MS = 3_000;

    /** What the socket does (tests put a fake one here). */
    interface Wire { boolean send(String text); void close(); }
    interface Events { void opened(); void message(String text); void closed(int code, String reason); void error(String message); }
    interface Opener { Wire open(String url, Map<String, String> headers, Events events); }
    static volatile Opener opener = StreamEar::socket;
    /** Off: Scribe and GPT Transcribe heard per utterance as before (the tests of that way). */
    static volatile boolean enabled = true;
    /** The idle close (ms) instead of each server's (tests: a short one); 0 the server's. */
    static volatile long idleMs = 0;

    private final LiveTranscribe.Kind kind;
    private final Supplier<String> key;
    private final Supplier<List<String>> hints;
    private final GeminiSession.Listener listener;
    private final OpenAiVoice.Upsampler up = new OpenAiVoice.Upsampler();
    private volatile Wire wire;
    volatile boolean ready, established;
    private volatile boolean stopped, over, refused, broken;
    private volatile String lastError = "", why = "";
    /** GPT: the session update's tier (core/LiveTranscribe.gptSession), the open item's words so far, items committed and not yet written. */
    private int tier;
    private final StringBuilder piece = new StringBuilder();
    private int pending;
    private boolean sentSinceCommit, sessionSent;
    private volatile long lastActivity;
    private ScheduledFuture<?> idle;

    StreamEar(LiveTranscribe.Kind kind, Supplier<String> key, Supplier<List<String>> hints, GeminiSession.Listener listener) {
        this.kind = kind; this.key = key; this.hints = hints; this.listener = listener;
    }

    /** The key, its credits or terms were refused: it will not work again this run. */
    boolean refused() { return refused; }
    /** The request's shape was refused: this recognizer is heard per utterance instead (this run). */
    boolean broken() { return broken; }
    /** The line for why it ended ("" none). */
    String why() { return why; }

    void connect() {
        CLOCK.schedule(() -> { if (!ready && !stopped && !over) fail(LiveTranscribe.name(kind) + " 연결 시간이 초과됐어요", true); }, CONNECT_MS, TimeUnit.MILLISECONDS);
        Thread open = new Thread(() -> {
            if (stopped) return;
            String k = key.get();
            if (k == null || k.isBlank()) { refused = true; fail(kind == LiveTranscribe.Kind.SCRIBE ? "ElevenLabs 키가 없어요" : "OpenAI API 키가 없어요", false); return; }
            Map<String, String> headers = kind == LiveTranscribe.Kind.SCRIBE ? Map.of("xi-api-key", k) : Map.of("Authorization", "Bearer " + k);
            String url = kind == LiveTranscribe.Kind.SCRIBE ? LiveTranscribe.SCRIBE_URL : LiveTranscribe.GPT_URL;
            Wire w = opener.open(url, headers, new Events() {
                @Override public void opened() { onOpen(); }
                @Override public void message(String text) { onMessage(text); }
                @Override public void closed(int code, String reason) { onClose(code, reason); }
                @Override public void error(String message) { lastError = message == null ? "" : message; }
            });
            wire = w;
            if (stopped) w.close();
        }, "gyeot-stream-ear-open");
        open.setDaemon(true); open.start();
    }
    private void onOpen() {
        if (stopped) return;
        touch();
        listener.opened();
        // A server that takes the session without saying so still hears (GPT: the session update goes when it says created,
        // or after a moment without that).
        CLOCK.schedule(() -> { if (kind == LiveTranscribe.Kind.GPT) sendSession(); }, 1_200, TimeUnit.MILLISECONDS);
        CLOCK.schedule(this::becomeReady, READY_MS, TimeUnit.MILLISECONDS);
    }
    private synchronized void sendSession() {
        if (stopped || over || sessionSent) return;
        sessionSent = true;
        Wire w = wire;
        if (w != null) w.send(LiveTranscribe.gptSession(tier, hints.get()).toString());
    }
    private void becomeReady() {
        synchronized (this) { if (ready || stopped || over) return; ready = true; established = true; }
        listener.ready();
    }
    private void onMessage(String text) {
        if (stopped || over) return;
        touch();
        LiveTranscribe.Event e = LiveTranscribe.read(kind, text);
        switch (e.said()) {
            case CREATED -> sendSession();
            case READY -> becomeReady();
            case PARTIAL -> { if (!e.text().isEmpty()) listener.transcript(e.text(), true); }
            case PIECE -> {
                String so;
                synchronized (this) { piece.append(e.text()); so = LiveTranscribe.words(piece.toString()); }
                if (!so.isEmpty()) listener.transcript(so, true);
            }
            case COMMITTED -> { synchronized (this) { pending++; } }
            case FINAL -> {
                boolean whole;
                synchronized (this) { piece.setLength(0); pending = Math.max(0, pending - 1); whole = kind == LiveTranscribe.Kind.SCRIBE || pending == 0; }
                if (!e.text().isEmpty()) listener.transcript(e.text(), false);
                if (whole) listener.utteranceComplete();
            }
            case REFUSED -> { refused = true; fail(LiveTranscribe.refusedLine(kind, e.code(), e.text()), false); }
            case SHAPE -> {
                // GPT before it hears: the session update again, plainer (core/LiveTranscribe.SESSION_TIERS).
                if (kind == LiveTranscribe.Kind.GPT && !ready) {
                    boolean again;
                    synchronized (this) { again = tier + 1 < LiveTranscribe.SESSION_TIERS; if (again) { tier++; sessionSent = false; } }
                    if (again) { sendSession(); return; }
                }
                broken = true; fail(LiveTranscribe.name(kind) + "의 요청 모양을 서버가 받지 않았어요" + (e.text().isEmpty() ? "" : " (" + cut(e.text()) + ")"), false);
            }
            case BUSY -> lastError = e.text().isEmpty() ? e.code() : e.text();
            case EXPIRED -> { over = true; close(); listener.goAway(); }
            default -> {}
        }
    }
    private void onClose(int code, String reason) {
        if (stopped || over) return;
        String w = (reason == null || reason.isBlank() ? lastError : reason).strip();
        if (!established) {
            int status = dev.jun.gyeot.core.RealtimeVoice.refused(w);
            LiveTranscribe.Said s = status > 0 ? LiveTranscribe.refusedOpen(status) : LiveTranscribe.Said.BUSY;
            if (s == LiveTranscribe.Said.REFUSED) { refused = true; fail(LiveTranscribe.refusedLine(kind, status == 402 ? "quota_exceeded" : "", "HTTP " + status), false); return; }
            if (s == LiveTranscribe.Said.SHAPE) { broken = true; fail(LiveTranscribe.name(kind) + " · 이 키로 열 수 없어요 (HTTP " + status + ")", false); return; }
            fail(LiveTranscribe.name(kind) + " 연결이 끊겼어요 (" + code + (w.isEmpty() ? "" : ": " + cut(w)) + ")", true);
            return;
        }
        // Open before: the server ended it (idle, its time, the network). An error said just before is the reason.
        over = true;
        if (!lastError.isBlank()) listener.failed(LiveTranscribe.name(kind) + " 연결이 끊겼어요 · " + cut(lastError), true);
        else listener.goAway();
    }
    private void fail(String reason, boolean retryable) {
        synchronized (this) { if (stopped || over) return; over = true; }
        why = reason;
        Wire w = wire; if (w != null) w.close();
        listener.failed(reason, retryable);
    }

    /** Gemini's realtimeInput: audio appended, audioStreamEnd a commit (only after audio since the last one). */
    boolean send(JSONObject message) {
        Wire w = wire;
        if (stopped || over || w == null || !ready) return false;
        JSONObject input = message.optJSONObject("realtimeInput");
        if (input == null) return true;
        touch();
        if (input.optBoolean("audioStreamEnd")) {
            synchronized (this) { if (!sentSinceCommit) return true; sentSinceCommit = false; }
            return w.send((kind == LiveTranscribe.Kind.SCRIBE ? LiveTranscribe.scribeCommit() : LiveTranscribe.gptCommit()).toString());
        }
        JSONObject audio = input.optJSONObject("audio");
        if (audio == null) return true;
        byte[] pcm;
        try { pcm = Base64.getDecoder().decode(audio.optString("data")); } catch (IllegalArgumentException bad) { return true; }
        if (pcm.length == 0) return true;
        String out;
        if (kind == LiveTranscribe.Kind.SCRIBE) out = LiveTranscribe.scribeChunk(pcm).toString();
        else {
            byte[] up24;
            synchronized (up) { up24 = up.push(pcm); }
            if (up24.length == 0) return true;
            out = LiveTranscribe.gptAppend(up24).toString();
        }
        synchronized (this) { sentSinceCommit = true; }
        return w.send(out);
    }
    /** Anything sent or heard: the idle close waits again (ElevenLabs closes a socket that heard nothing for 15 s). */
    private synchronized void touch() {
        lastActivity = System.currentTimeMillis();
        if (idle != null) idle.cancel(false);
        long ms = idleMs > 0 ? idleMs : kind == LiveTranscribe.Kind.SCRIBE ? LiveTranscribe.SCRIBE_IDLE_MS - 3_000 : LiveTranscribe.GPT_IDLE_MS;
        idle = CLOCK.schedule(this::idleClose, ms, TimeUnit.MILLISECONDS);
    }
    private void idleClose() {
        synchronized (this) { if (stopped || over || !established || pending > 0) return; over = true; }
        Wire w = wire; if (w != null) w.close();
        listener.goAway();
    }
    void close() {
        if (stopped) return;
        stopped = true;
        synchronized (this) { if (idle != null) idle.cancel(false); }
        Wire w = wire; if (w != null) w.close();
    }
    private static String cut(String s) { String t = s == null ? "" : s.strip(); return t.length() > 80 ? t.substring(0, 80) + "…" : t; }

    /** The real socket: the key in the header the server wants. */
    private static Wire socket(String url, Map<String, String> headers, Events events) {
        WebSocketClient client = new WebSocketClient(URI.create(url), new Draft_6455(), headers, (int) CONNECT_MS) {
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
