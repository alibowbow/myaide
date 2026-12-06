package dev.jun.gyeot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.jun.gyeot.core.AskVoice;
import dev.jun.gyeot.core.GeminiProtocol;
import java.util.ArrayDeque;
import java.util.function.LongConsumer;

/**
 * 음성조작's lines that must be heard (a question waiting for 응, a hand-over's 알아볼게요 and its briefing, why something could
 * not be done) said in Gemini 4 Live's voice, that line only, and the mode listens again at once (준: "음성조작 모드에서 꼭 음성으로
 * 말해야되는 경우엔 gemini4 live로 자동전환 돼서 그 말만 하고 다시 조작 모드로 가게해줘", "음성 합성기는 별로라": they were the phone's
 * own text-to-speech). The mode is not left: its microphone stays on and is hushed while the line sounds (the service's
 * hushUntil), as for the phone's voice. A reading connection (BoardVoice.LiveVoice, narrator mode: no tools, no microphone,
 * 4 Live's fast mode) with the ANNOUNCER instructions, in Sulafat (the saved questions' voice), played as navigation guidance
 * (the music ducks). Lines wait their turn; a question cuts what is being said. When Live cannot say a line (no Gemini key,
 * the key or model refused, no sound in FIRST_SOUND_MS), the phone's voice says it (fellBack) and the reason is in the phone
 * log; a refusal that would come again rests Live for a while. The connection is let go after IDLE_MS of quiet.
 * Main thread only.
 */
final class VoiceControlVoice {
    /** What the service hears of a line, on the main thread. */
    interface Listener {
        /** Its sound began: the microphone is hushed until ended. */
        void started(String words, boolean brief);
        /** It was heard to its end. */
        void ended(String words);
        /** Live could not say it: the phone's voice says it now (question: at once, cutting anything). */
        void fellBack(String words, boolean brief, boolean question, String why);
    }
    /** Makes the Live reader; null: Live is not used (tests leave the phone's voice). */
    interface Maker { Speech.Voice make(Context context, AppStore store); }
    static final String MODEL = GeminiProtocol.LIVE_4, VOICE = AskVoice.VOICE;
    /** How the voice is named in the bubble and the log. */
    static final String NAME = "Gemini 4 Live";
    static volatile Maker maker = (context, store) -> new BoardVoice.LiveVoice(BoardVoice.LiveVoice.geminiLines(store, GeminiProtocol.ANNOUNCER), () -> {
        Speaker speaker = Speaker.guidance(context);
        return new BoardVoice.LiveVoice.Out() {
            @Override public boolean play(byte[] pcm, LongConsumer started) { return speaker.play(pcm, started); }
            @Override public void finish(Runnable after) { speaker.finish(after); }
            @Override public void flush() { speaker.flush(); }
            @Override public void close() { speaker.close(); }
        };
    }, MODEL, VOICE);
    /** No sound this long after a line was asked for: the phone's voice says it (a question waits CONFIRM_MS for its yes). */
    static final long FIRST_SOUND_MS = 6_000;
    /** The connection is closed after this long with nothing to say. */
    static final long IDLE_MS = 90_000;
    /** After a refusal that would come again (the key, the model, the day's quota): the phone's voice this long. */
    static final long REST_MS = 10 * 60_000;

    private record Line(String words, boolean brief, boolean question) {}
    private final Context context; private final AppStore store; private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Line> queue = new ArrayDeque<>();
    private Speech.Voice voice; private Line saying; private boolean sounding; private int turn; private long restUntil;

    VoiceControlVoice(Context context, AppStore store, Listener listener) { this.context = context.getApplicationContext(); this.store = store; this.listener = listener; }

    /** Whether lines go to Live now: a reader, a Gemini key, 질문 목소리 not the phone's, and no refusal a moment ago. */
    boolean usable() {
        return maker != null && store.secrets.hasKey() && !AskClips.PHONE.equals(store.settings.getString(AskClips.CHOICE, AskClips.SULAFAT))
            && SystemClock.uptimeMillis() >= restUntil;
    }
    /** Says a line in Live's voice; false when Live is not used (the caller says it as before). question: at once, cutting anything said. */
    boolean say(String words, boolean brief, boolean question) {
        if (words == null || words.isBlank() || !usable()) return false;
        if (question) { cut(); queue.clear(); }
        queue.add(new Line(words.strip(), brief, question));
        main.removeCallbacks(idle);
        if (saying == null) next();
        return true;
    }
    /** A line is coming (a hand-over's briefing): the connection opens now, so it does not wait for that. */
    void warm() {
        if (!usable() || !open()) return;
        if (voice instanceof BoardVoice.Ahead ahead) ahead.warm();
        if (saying == null && queue.isEmpty()) { main.removeCallbacks(idle); main.postDelayed(idle, IDLE_MS); }
    }
    /** Whether a line is being said or waits. */
    boolean busy() { return saying != null || !queue.isEmpty(); }
    /** Silence now: what is being said and what waits are let go (그만, a new command, the mode's end). */
    void stop() {
        queue.clear(); cut();
        main.removeCallbacks(idle); main.postDelayed(idle, IDLE_MS);
    }
    void close() {
        queue.clear(); cut(); main.removeCallbacks(idle);
        Speech.Voice v = voice; voice = null;
        if (v != null) try { v.close(); } catch (RuntimeException ignored) { /* closed */ }
    }

    private void cut() {
        turn++; saying = null; sounding = false; main.removeCallbacks(slow);
        if (voice != null) try { voice.stop(); } catch (RuntimeException ignored) { /* nothing playing */ }
    }
    private boolean open() {
        if (voice != null) return true;
        Maker m = maker;
        try { voice = m == null ? null : m.make(context, store); } catch (RuntimeException failed) { voice = null; }
        return voice != null;
    }
    private void next() {
        Line line = queue.poll();
        if (line == null) { main.postDelayed(idle, IDLE_MS); return; }
        int mine = ++turn; saying = line; sounding = false;
        if (!open()) { fail(mine, "Live 음성을 열지 못했어요"); return; }
        main.removeCallbacks(slow); main.postDelayed(slow, FIRST_SOUND_MS);
        try {
            voice.say(line.words, problem -> main.post(() -> finished(mine, problem)), at -> main.post(() -> {
                if (mine != turn || sounding || saying == null) return;
                sounding = true; main.removeCallbacks(slow);
                store.phoneLog("  · 음성조작 · " + (saying.question ? "질문을" : saying.brief ? "브리핑을" : "답을") + " 소리로 (" + NAME + " · " + VOICE + ") · " + dev.jun.gyeot.core.VoiceBrief.shown(saying.words));
                listener.started(saying.words, saying.brief);
            }));
        } catch (RuntimeException failed) { fail(mine, dev.jun.gyeot.core.Jsons.message(failed, "Live 음성이 시작되지 않았어요")); }
    }
    private final Runnable slow = () -> { if (saying != null && !sounding) fail(turn, (FIRST_SOUND_MS / 1000) + "초 안에 소리가 나오지 않았어요"); };
    private void finished(int mine, String problem) {
        if (mine != turn || saying == null) return;
        main.removeCallbacks(slow);
        if (problem != null) { fail(mine, problem.isBlank() ? "Live 음성이 끊겼어요" : problem); return; }
        Line line = saying; saying = null; sounding = false;
        listener.ended(line.words);
        next();
    }
    /** Live could not say the line: the phone's voice says it; a refusal that would come again sends the waiting lines there too. */
    private void fail(int mine, String why) {
        if (mine != turn) return;
        Line line = saying; boolean heard = sounding;
        cut();
        boolean again = GeminiProtocol.permanentError(why) || !store.secrets.hasKey();
        if (again) restUntil = SystemClock.uptimeMillis() + REST_MS;
        String reason = why == null ? "" : why.strip();
        if (reason.length() > 120) reason = reason.substring(0, 120) + "…";
        store.phoneLog("  · 음성조작 · " + NAME + "로 말하지 못해 휴대폰 음성으로 · " + reason + (again ? " · " + (REST_MS / 60_000) + "분 동안 휴대폰 음성" : ""));
        // Part of it was heard already: saying it again from the start would repeat words; it ends there.
        if (line != null && !heard) listener.fellBack(line.words, line.brief, line.question, reason);
        else if (line != null) listener.ended(line.words);
        if (again) { Line l; while ((l = queue.poll()) != null) listener.fellBack(l.words, l.brief, l.question, reason); return; }
        next();
    }
    private final Runnable idle = () -> {
        if (saying != null || !queue.isEmpty()) return;
        Speech.Voice v = voice; voice = null;
        if (v != null) try { v.close(); } catch (RuntimeException ignored) { /* closed */ }
    };
}
