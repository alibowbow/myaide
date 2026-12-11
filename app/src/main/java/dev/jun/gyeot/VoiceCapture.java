package dev.jun.gyeot;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.Utterance;
import dev.jun.gyeot.core.WakeWord;

/**
 * One thing said, from the microphone (16 kHz mono, the recognizer's source): read on its own thread and cut by Utterance;
 * what was said, silence or a failure comes once, on the main thread. stop() ends it without an answer. For 퍼레's voice talk
 * when it knows the user's voice (the words then go to Whisper, the voice to VoicePrint) and for enrolling that voice.
 */
final class VoiceCapture {
    interface Heard {
        void speech(short[] pcm);
        void silent();
        void failed(String why);
        /** Speech began (to show that it hears). */
        default void began() {}
        /**
         * The sound as it comes once speech began (the 0.4 s before it first), on the microphone's own thread: for an ear that
         * hears it as it is said (BuddyEar, Gemini Transcribe Live). The chunk is the caller's only for the call.
         */
        default void audio(short[] samples, int count) {}
        /** The words written so far as it is said ("" none), on the microphone's thread: a finished sentence ends it sooner (SpeechEnd). */
        default String soFar() { return ""; }
        /**
         * The voice stopped (Utterance.pause): the sound so far, for a check of whose voice begun before the end (BuddyVoice).
         * The end's voice is these same samples when no voice came after.
         */
        default void paused(short[] voice) {}
        /** What was said, with its voice for whose-voice (Utterance.voice: what paused() gave at the last stop). */
        default void speech(short[] pcm, short[] voice) { speech(pcm); }
    }
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stopped;
    /** The failure when Android gives the microphone to another app (a navigation app in front) and this one hears only silence. */
    static final String SILENCED = "silenced";

    /** Starts listening at once; waitMs of nothing said is silent. Needs the microphone permission. */
    static VoiceCapture start(long waitMs, Heard heard) {
        VoiceCapture c = new VoiceCapture();
        Thread t = new Thread(() -> c.run(waitMs, heard), "gyeot-voice-capture");
        t.setDaemon(true); t.start();
        return c;
    }
    void stop() { stopped = true; }

    private void run(long waitMs, Heard heard) {
        int buffer = Math.max(AudioRecord.getMinBufferSize(WakeWord.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), WakeWord.RATE);
        AudioRecord mic;
        try { mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, WakeWord.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buffer); }
        catch (SecurityException | IllegalArgumentException refused) { post(() -> heard.failed("마이크를 열지 못했어요")); return; }
        if (mic.getState() != AudioRecord.STATE_INITIALIZED) { mic.release(); post(() -> heard.failed("마이크를 열지 못했어요")); return; }
        Utterance u = new Utterance(waitMs);
        short[] chunk = new short[800]; boolean began = false; long silencedSince = 0, checkAt = 0; String soFar = "";
        // The last 0.4 s before speech began, for audio(): Utterance opens 30 ms into it and keeps the 0.3 s before.
        java.util.ArrayDeque<short[]> before = new java.util.ArrayDeque<>();
        try {
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { post(() -> heard.failed("마이크가 다른 곳에서 쓰이고 있어요")); return; }
            while (!stopped) {
                int n = mic.read(chunk, 0, chunk.length);
                if (n < 0) { post(() -> heard.failed("마이크 소리를 받지 못했어요")); return; }
                // Android silences a capture while another app has the microphone (준: "네이버지도 네비게이션 시작했을때 퍼레음성인식이 안돼"):
                // two seconds of that is said as it is, not waited out as silence.
                long t = android.os.SystemClock.uptimeMillis();
                if (t >= checkAt) {
                    checkAt = t + 500;
                    android.media.AudioRecordingConfiguration rc = mic.getActiveRecordingConfiguration();
                    boolean silenced = rc != null && rc.isClientSilenced();
                    if (!silenced) silencedSince = 0; else if (silencedSince == 0) silencedSince = t; else if (t - silencedSince > 2000) { post(() -> heard.failed(SILENCED)); return; }
                }
                Utterance.State s = u.add(chunk, n);
                if (s == Utterance.State.SPEAKING && !began) {
                    began = true; post(heard::began);
                    for (short[] b : before) heard.audio(b, b.length);
                    before.clear();
                }
                if (began) {
                    heard.audio(chunk, n);
                    String now = heard.soFar();
                    if (now != null && !now.equals(soFar)) { soFar = now; u.hint(dev.jun.gyeot.core.SpeechEnd.whole(now)); }
                }
                else { before.addLast(java.util.Arrays.copyOf(chunk, n)); while (before.size() > 8) before.removeFirst(); }
                if (s == Utterance.State.DONE) { short[] pcm = u.pcm(), voice = u.voice(); post(() -> heard.speech(pcm, voice)); return; }
                if (s == Utterance.State.SILENT) { post(heard::silent); return; }
                short[] paused = u.pause();
                if (paused != null) post(() -> heard.paused(paused));
            }
        } catch (RuntimeException failed) {
            post(() -> heard.failed("마이크 소리를 받지 못했어요"));
        } finally {
            try { mic.stop(); } catch (RuntimeException ignored) {}
            mic.release();
        }
    }
    private void post(Runnable r) { main.post(() -> { if (!stopped) r.run(); }); }
}
