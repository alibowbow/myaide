package dev.jun.gyeot;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.VoiceSteps;
import org.json.JSONObject;

/**
 * 퍼레's ear on Gemini Transcribe Live 1 (준: "트랜스크라이브라이브랑 타입캐스트 조합가자", 2026-12-05): what 퍼레 hears
 * goes to Gemini as it is said (the microphone's chunks from the moment speech began, VoiceCapture.Heard.audio), so the words
 * are mostly there when the user stops; 퍼레 still speaks with Typecast. One connection a talk, opened at the first voice and
 * kept (its server-side activity detection ends each utterance; audioStreamEnd pauses the stream between them). The words are
 * taken as whole when Gemini says the turn is complete, DRAIN_MS after a word that came after the end, or WORDS_WAIT_MS after
 * the end with the words so far (as 음성조작's GeminiHearing). Anything else (no connection, refused, no words in time) is a
 * failure the caller hears with Whisper from the same sound; a refusal that will come again (the key, the quota) is lasting.
 * begin, audio, end and cancel from any thread; the answer on the main thread.
 */
final class BuddyEar {
    interface Words {
        void words(String text);
        /** lasting: it will fail again (the key or its quota refused, the tries ran out): Whisper from now on. */
        void failed(String why, boolean lasting);
        /**
         * Gemini was open, had the whole sound and wrote nothing: most likely no speech in it at all (an app's sound, a room's
         * noise), though a short word is sometimes missed. The caller decides by whose voice it was (BuddyVoice: not the
         * owner's is dropped, as Whisper writes words of its own into such a sound).
         */
        default void unheard(String why) { failed(why, false); }
    }
    /** One Live connection (tests put their own). */
    interface Link { void connect(); boolean send(JSONObject message); void close(); }
    interface Opener { Link open(String key, boolean withoutLanguage, GeminiSession.Listener listener); }
    static volatile Opener opener = (key, plain, listener) -> {
        GeminiProtocol.Options options = new GeminiProtocol.Options();
        if (plain) options.speechLanguage = "";
        GeminiSession live = new GeminiSession(key, GeminiProtocol.DICTATION, options, listener);
        return new Link() {
            public void connect() { live.connect(); }
            public boolean send(JSONObject m) { return live.send(m); }
            public void close() { live.close(); }
        };
    };
    /** After the end, the longest wait for a connection that is still opening (a short "응" said before it opened). */
    static final long OPEN_WAIT_MS = 4_000;
    /** The sound held while the connection opens: 30 s at most (a long sentence over a slow network). */
    private static final int HELD_BYTES = 16000 * 2 * 30;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.function.Supplier<String> key;
    private final java.util.concurrent.Executor io;
    private Link link;
    private int connection;
    private boolean ready, opening, withoutLanguage, closed, down, sent;
    private final java.io.ByteArrayOutputStream held = new java.io.ByteArrayOutputStream();
    private final StringBuilder words = new StringBuilder();
    /** The utterance that ended, waiting for its words (null: none). */
    private Words waiting;
    private long endedAt;
    private final Runnable flush = this::flush, giveUp = this::giveUp;
    /** Why it is down for this talk ("" not down). */
    private String downWhy = "";
    /** The phone log's line for a move to 3.5 Transcribe Live not yet logged ("" none). */
    private String moved = "";
    /**
     * Transcribe Live 1's interim hypothesis of the part being said now (interimInputTranscription; "" none): Live 1 writes a
     * part as it is said only as interims and sends its final words when the turn ends (audioStreamEnd, Hybrid VAD), where
     * 3.5 sent final pieces while it was said (준, 2026-12-11: "제미나이 트랜스크라이브 라이브1으로 바꿨는데 왜 딜레이가 심하지?":
     * the ear dropped every interim, so nothing was "written so far", every utterance waited its whole 0.8 s of quiet, Whisper
     * was asked beside it every turn, and the words waited for the final). interimSeen: this utterance had interims, so its
     * finals come per turn and one after the end is the whole of it. late: the words of an utterance taken before Gemini's final
     * for it came (its interim, or Whisper's words); that final, when it comes within LATE_MS, even after the next utterance
     * began, is dropped, not written into the next one.
     */
    private String interim = "";
    private boolean interimSeen;
    private String late = "";
    private long lateUntil;
    /** The next utterance began since the words were taken: an interim now is its (Live 1 writes interims before finals). */
    private boolean lateBegun;
    /** How long after an utterance was taken without Gemini's final words that final is still told apart from the next ones. */
    static final long LATE_MS = 4_000;
    /** How the last words given were taken: from Gemini's final words (false) or its interim because the final was late (true). */
    private boolean tookInterim;

    /** key: read where the connection opens (io, never the main thread). */
    BuddyEar(java.util.function.Supplier<String> key, java.util.concurrent.Executor io) { this.key = key; this.io = io; }
    /** Told once a refusal for good comes with no utterance waiting (Whisper, asked beside it, took the words first): said in the log. */
    volatile java.util.function.Consumer<String> refused;

    /** Whether it can be used at all now (not refused for this talk). */
    synchronized boolean usable() { return !closed && !down; }
    synchronized String downWhy() { return downWhy; }
    /** The move to 3.5 Transcribe Live since the last call, once ("" none). */
    synchronized String takeMoved() { String m = moved; moved = ""; return m; }

    /** Speech began: a new utterance (what came of the last one is dropped), the connection opened when there is none. */
    synchronized void begin() {
        if (closed || down) return;
        words.setLength(0); waiting = null; sent = false; held.reset();
        interim = ""; interimSeen = false; lateBegun = true;
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
        if (link == null && !opening) connect();
    }
    /**
     * The words written so far of the utterance still being said, its final pieces and the interim of the part being said now
     * ("" none, or once it ended): VoiceCapture ends a finished sentence sooner on it (SpeechEnd), BuddyVoice asks Whisper
     * beside Gemini only when it is empty.
     */
    synchronized String soFar() { return waiting == null && !closed ? joined() : ""; }
    /** The final words with the interim of the part not final yet. */
    private String joined() {
        String w = words.toString().strip(), i = interim.strip();
        return i.isEmpty() ? w : w.isEmpty() ? i : w + " " + i;
    }
    /** Whether the last words given were Gemini's interim because its final words were late (the phone log says so). */
    synchronized boolean tookInterim() { return tookInterim; }
    /** A chunk of the utterance (16 kHz mono). */
    synchronized void audio(short[] samples, int count) {
        if (closed || down || waiting != null || count <= 0) return;
        byte[] b = bytes(samples, count);
        if (ready && link != null) { if (link.send(GeminiProtocol.audio(b))) sent = true; }
        else if (held.size() + b.length <= HELD_BYTES) held.write(b, 0, b.length);
    }
    /** The whole of something said at once (over 퍼레's own voice): begin, its sound, end. */
    void whole(short[] pcm, Words answer) {
        begin();
        for (int i = 0; i < pcm.length; i += 1600) audio(java.util.Arrays.copyOfRange(pcm, i, Math.min(pcm.length, i + 1600)), Math.min(1600, pcm.length - i));
        end(answer);
    }
    /** The utterance ended: its words to answer, once. */
    synchronized void end(Words answer) {
        if (closed) return;
        if (down) { Words a = answer; String why = downWhy; main.post(() -> a.failed(why, true)); return; }
        waiting = answer; endedAt = SystemClock.uptimeMillis();
        if (ready && link != null) link.send(GeminiProtocol.audioStreamEnd());
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
        if (ready) main.postDelayed(flush, interim.isBlank() ? firstWait(words.toString()) : finalWait(joined()));
        main.postDelayed(giveUp, ready ? VoiceSteps.atClose() + 1_500 : OPEN_WAIT_MS);
    }
    /**
     * After the end with a part written only as an interim (Transcribe Live 1), how long its final words are waited for before
     * the interim is taken: they come when Gemini ends the turn on the audioStreamEnd sent at the end, mostly at once. A
     * finished sentence waits less than a part.
     */
    static long finalWait(String soFar) { return dev.jun.gyeot.core.SpeechEnd.whole(soFar) ? FINAL_WHOLE_MS : FINAL_PART_MS; }
    static final long FINAL_WHOLE_MS = 500, FINAL_PART_MS = 900;
    /** After the end, the final words of an utterance that had interims are its whole: taken this soon (a burst of finals). */
    static final long FINAL_BURST_MS = 60;
    /**
     * How long after the end the words written so far are taken as whole when nothing more comes (준's phone log, 2026-12-06
     * 04:24–04:37: "글자로 1.5초" nearly every turn: the words were all there as the user stopped, and the ear still waited the
     * whole WORDS_WAIT_MS for a turn complete Gemini never sent). A finished sentence (SpeechEnd.whole: "…줘.", "…야?") waits
     * only for a late word (DRAIN_MS); a part ("…열고", "그리고") a while for the rest (PART_MS, after the utterance's own
     * 0.8 s of quiet); none yet as before. Each late word still waits DRAIN_MS more (said).
     */
    static long firstWait(String words) {
        String w = words == null ? "" : words.strip();
        if (w.isEmpty()) return VoiceSteps.atClose();
        return dev.jun.gyeot.core.SpeechEnd.whole(w) ? VoiceSteps.DRAIN_MS : PART_MS;
    }
    /** After the end, the wait for the rest of words that stop mid-sentence (firstWait). */
    static final long PART_MS = 700;
    /** The utterance came to nothing (a cough, then quiet): no answer. */
    synchronized void cancel() {
        if (closed) return;
        waiting = null; words.setLength(0); held.reset(); interim = "";
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
        if (ready && link != null) link.send(GeminiProtocol.audioStreamEnd());
    }
    /**
     * The utterance's words came another way (Whisper, asked beside it: taken): its answer is not waited for any more, its sound
     * still held for a connection that is opening is not sent (it would be written into the next utterance's words), and
     * Gemini's final words for it, when they come late, are not the next utterance's.
     */
    synchronized void leave(String taken) {
        if (closed) return;
        lateFor(taken);
        waiting = null; words.setLength(0); held.reset(); interim = "";
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
    }
    void close() {
        Link l;
        synchronized (this) { closed = true; waiting = null; l = link; link = null; ready = false; held.reset(); }
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
        if (l != null) try { l.close(); } catch (RuntimeException ignored) {}
    }

    private void connect() {
        int mine = ++connection; ready = false; opening = true; boolean plain = withoutLanguage;
        GeminiSession.Listener listener = new GeminiSession.Listener() {
            @Override public void ready() { linkReady(mine); }
            @Override public void transcript(String text, boolean interim) { said(mine, text, interim); }
            @Override public void utteranceComplete() { complete(mine); }
            @Override public void goAway() { dropped(mine, null, true); }
            @Override public void failed(String reason, boolean retryable) { dropped(mine, reason, retryable); }
        };
        try {
            io.execute(() -> {
                String k; try { k = key.get(); } catch (RuntimeException unreadable) { k = ""; }
                if (k == null || k.isBlank()) { dropped(mine, "Gemini 키가 없어요", false); return; }
                Link l;
                try { l = opener.open(k, plain, listener); } catch (RuntimeException failed) { dropped(mine, String.valueOf(failed.getMessage()), true); return; }
                synchronized (BuddyEar.this) { if (closed || mine != connection) { l.close(); return; } link = l; }
                l.connect();
            });
        } catch (java.util.concurrent.RejectedExecutionException stopped) { closed = true; opening = false; }
    }
    private synchronized void linkReady(int mine) {
        if (closed || mine != connection || link == null) return;
        ready = true; opening = false;
        if (held.size() > 0) { byte[] b = held.toByteArray(); held.reset(); for (int i = 0; i < b.length; i += 3200) if (link.send(GeminiProtocol.audio(java.util.Arrays.copyOfRange(b, i, Math.min(b.length, i + 3200))))) sent = true; }
        if (waiting != null) {
            // Ended before it opened: all of it went just now; the words follow.
            link.send(GeminiProtocol.audioStreamEnd());
            main.removeCallbacks(flush); main.removeCallbacks(giveUp);
            main.postDelayed(flush, VoiceSteps.atClose()); main.postDelayed(giveUp, VoiceSteps.atClose() + 1_500);
        }
    }
    private synchronized void said(int mine, String text, boolean partial) {
        if (closed || mine != connection || text == null || text.isBlank()) return;
        String clean = GeminiProtocol.cleanCaption(text);
        if (clean.isBlank()) return;
        // Words late for an utterance already taken from its interim (or from Whisper's): not the next one's.
        if (!late.isEmpty()) {
            if (SystemClock.uptimeMillis() > lateUntil) late = "";
            else if (partial && lateBegun) late = ""; // the new utterance's own words begin: the same said again is said
            else if (alike(clean, late)) { if (!partial) late = ""; return; }
        }
        if (partial) {
            // The latest hypothesis of the part being said (Live 1 rewrites it as it goes): kept, never appended.
            interim = clean.strip(); interimSeen = true;
            return;
        }
        interim = "";
        if (words.length() > 0) words.append(' ');
        words.append(clean.strip());
        // After the end: Live 1's final words come when the turn ends, all of the part at once; 3.5's last pieces may trail.
        if (waiting != null) { main.removeCallbacks(flush); main.postDelayed(flush, interimSeen ? FINAL_BURST_MS : VoiceSteps.flushAfter(false, true)); }
    }
    /**
     * Gemini says the turn is complete: whole now, once the utterance ended (a turn complete on a pause in the middle of a
     * sentence, before the end, is not). With no words at all, Gemini heard nothing in it: quiet.
     */
    private synchronized void complete(int mine) {
        if (closed || mine != connection || waiting == null || !sent) return;
        Words w = waiting; String text = take();
        waiting = null;
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
        main.post(() -> w.words(text));
    }
    /**
     * The utterance's words, taken (with the lock): the final ones, with the interim of a part whose final has not come (marked
     * as such, and what comes late for it dropped).
     */
    private String take() {
        String text = joined();
        tookInterim = !interim.isBlank();
        if (tookInterim) lateFor(interim);
        words.setLength(0); interim = "";
        return text;
    }
    /** Gemini's final words for this utterance are still to come: when they do (alike), they are its, not the next one's. */
    private void lateFor(String taken) {
        late = taken == null ? "" : taken.strip();
        lateUntil = SystemClock.uptimeMillis() + LATE_MS; lateBegun = false;
    }
    /**
     * Whether a transcript is the late final of words already taken: the same letters (no spaces, marks or case), or one holds
     * the other, or most of their letter pairs are shared (a final mends a word of its interim).
     */
    static boolean alike(String a, String b) {
        String x = letters(a), y = letters(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y) || x.contains(y) && y.length() >= 2 || y.contains(x) && x.length() >= 2) return true;
        if (x.length() < 2 || y.length() < 2) return false;
        java.util.List<String> pairs = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < y.length(); i++) pairs.add(y.substring(i, i + 2));
        int same = 0;
        for (int i = 0; i + 1 < x.length(); i++) if (pairs.remove(x.substring(i, i + 2))) same++;
        return 2.0 * same / (x.length() - 1 + y.length() - 1) >= 0.6;
    }
    private static String letters(String s) {
        return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
    /**
     * After the end with no words at all, how much longer Gemini is waited for before Whisper hears the same sound (2026-12-05
     * 23:28: "Gemini 받아쓰기 못 함 (답 없음 3.0초)" on short words, then Whisper: three seconds lost a turn).
     */
    static final long NO_WORDS_MS = 400;
    /** The words so far taken as whole (a while after the end, or after the last late word); none yet: giveUp decides, soon. */
    private void flush() {
        Words w; String text;
        synchronized (this) {
            if (closed || waiting == null) return;
            if (words.length() == 0 && interim.isBlank()) { main.removeCallbacks(giveUp); main.postDelayed(giveUp, NO_WORDS_MS); return; }
            w = waiting; waiting = null; text = take();
            main.removeCallbacks(giveUp);
        }
        w.words(text);
    }
    private void giveUp() {
        Words w; String text;
        synchronized (this) {
            if (closed || waiting == null) return;
            w = waiting; waiting = null; text = take();
            main.removeCallbacks(flush);
        }
        if (!text.isEmpty()) w.words(text);
        else if (heardAll()) w.unheard("답 없음 " + (SystemClock.uptimeMillis() - endedAt) / 100 / 10.0 + "초");
        else w.failed(readyNow() ? "답 없음 " + (SystemClock.uptimeMillis() - endedAt) / 100 / 10.0 + "초" : "연결 " + OPEN_WAIT_MS / 1000 + "초 넘게 안 됨", false);
    }
    private synchronized boolean readyNow() { return ready; }
    /** Open, and the sound went to Gemini: what it wrote of it (nothing) is its answer, not a connection's failure. */
    private synchronized boolean heardAll() { return ready && sent; }
    /** The connection ended: the next voice opens another, unless it was refused for good (said to the waiting utterance). */
    private void dropped(int mine, String reason, boolean retryable) {
        Words w = null; String why = reason == null ? "" : GeminiProtocol.explain(reason); boolean lasting = false;
        synchronized (this) {
            if (mine != connection) return;
            Link l = link; link = null; boolean wasReady = ready; ready = false; opening = false;
            if (l != null) try { l.close(); } catch (RuntimeException ignored) {}
            if (closed) return;
            if (reason != null && !wasReady && GeminiProtocol.transcribeRefused(reason)) {
                moved = GeminiProtocol.transcribeMoved(reason); connect(); return; // 3.5 Transcribe Live; the held sound stays
            }
            if (reason != null && !wasReady && !withoutLanguage && GeminiProtocol.languageRefused(reason)) {
                withoutLanguage = true; connect(); return; // the held sound stays for the next connection
            }
            if (reason != null && !retryable) { down = true; downWhy = why.isBlank() ? "Gemini가 거절함" : why; lasting = true; }
            held.reset();
            if (waiting != null && !joined().isBlank()) {
                // Dropped after the end with words already written (the interim of a part whose final never came): taken.
                Words a = waiting; waiting = null; String text = take();
                main.removeCallbacks(flush); main.removeCallbacks(giveUp);
                main.post(() -> a.words(text));
                return;
            }
            if (waiting != null) { w = waiting; waiting = null; words.setLength(0); interim = ""; }
        }
        main.removeCallbacks(flush); main.removeCallbacks(giveUp);
        if (w != null) { Words a = w; String m = why.isBlank() ? "연결 끊김" : why; boolean l2 = lasting; main.post(() -> a.failed(m, l2)); }
        else if (lasting && refused != null) { java.util.function.Consumer<String> r = refused; String m = downWhy; main.post(() -> r.accept(m)); }
    }
    private static byte[] bytes(short[] s, int n) {
        byte[] b = new byte[n * 2];
        for (int i = 0; i < n; i++) { b[2 * i] = (byte) s[i]; b[2 * i + 1] = (byte) (s[i] >> 8); }
        return b;
    }
}
