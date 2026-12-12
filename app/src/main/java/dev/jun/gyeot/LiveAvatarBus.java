package dev.jun.gyeot;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the agent is doing, for the Live2D-style avatar (준, 2026-12-11: "2d라이브 에이전트 아바타", "두뇌나 음성은 기존 음성조작에
 * 구축해 놓은 것을 가져 오면돼"): 음성조작 (VoiceControlService) tells its stages (listening, hearing, thinking, doing …), the line
 * it answers with, and when its voice (Gemini Live, the phone's voice, a saved clip) starts and stops a line; the main chat's
 * reading aloud (Speech) tells its own. The avatar's stage and the header face listen here and move: the mouth with the words,
 * the face with the state. Calls come from any thread; listeners hear them on the main thread. With nobody listening nothing
 * is posted (the voice mode's tests run without a looper).
 */
final class LiveAvatarBus {
    private LiveAvatarBus() {}
    interface Listener {
        /** One of LiveMotion.STATES. */
        default void state(String state) {}
        /** A line starts sounding now; ms: how long it takes when known (0: not known). */
        default void speaking(String words, long ms) {}
        /** The voice stopped. */
        default void quiet() {}
        /** The agent's answer line (shown, maybe not said). blocked: it says why it cannot hear. */
        default void line(String line, boolean blocked) {}
    }
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Handler main;
    /** The avatar's stage is open in front and wants 음성조작's answers said aloud (LiveAvatarActivity, its 답을 소리로 switch). */
    static volatile boolean answersAloud;
    /** The state last told, for a listener that comes later. */
    static volatile String lastState = "idle";

    static void listen(Listener l) { if (l != null) LISTENERS.addIfAbsent(l); }
    static void unlisten(Listener l) { LISTENERS.remove(l); }
    static boolean heard() { return !LISTENERS.isEmpty(); }

    private static void post(Runnable r) {
        if (LISTENERS.isEmpty()) return;
        Handler h = main;
        if (h == null) { try { h = main = new Handler(Looper.getMainLooper()); } catch (RuntimeException noLooper) { return; } }
        if (Looper.myLooper() == h.getLooper()) r.run(); else h.post(r);
    }

    /** 음성조작's stage by its VoiceSteps.Stage name. */
    static void voiceStage(String stage) {
        String s = switch (stage == null ? "" : stage) {
            case "LISTENING" -> "listening";
            case "HEARING" -> "hearing";
            case "TRANSCRIBING", "THINKING" -> "thinking";
            case "DOING" -> "working";
            case "BLOCKED" -> "sad";
            default -> "idle";
        };
        state(s);
    }
    static void state(String s) { lastState = s; post(() -> { for (Listener l : LISTENERS) l.state(s); }); }
    static void speaking(String words, long ms) { if (words == null || words.isBlank()) return; post(() -> { for (Listener l : LISTENERS) l.speaking(words, ms); }); }
    static void quiet() { post(() -> { for (Listener l : LISTENERS) l.quiet(); }); }
    static void line(String line, boolean blocked) { if (line == null || line.isBlank()) return; post(() -> { for (Listener l : LISTENERS) l.line(line, blocked); }); }
}
