package dev.jun.gyeot.core;

import java.util.Locale;

/**
 * 음성조작 모드, one utterance at a time (준: "반응속도가 느리고", "듣고 있는지 생각 중인지 조작 준비중인지 등등 알 수가 없어"): the stage
 * the bubble shows (an icon and a word or two, never the words heard: lyrics and radio would scroll by the handle), the times of
 * one utterance for the phone log (speech began, the gate closed at the end of it, the words came, the AI was asked and
 * answered, the act was done), and when the words of an utterance are taken as whole. Plain Java (tools/VoiceControlRegression).
 */
public final class VoiceSteps {
    private VoiceSteps() {}

    /** What the mode is doing now. */
    public enum Stage { LISTENING, HEARING, TRANSCRIBING, THINKING, DOING, RESULT, BLOCKED }
    /** The bubble's word for a stage ("" for the result, which is its own line). who: the AI's short name while it thinks. */
    public static String word(Stage stage, String who) {
        return switch (stage) {
            case LISTENING -> "듣는 중";
            case HEARING -> "듣는 중";
            case TRANSCRIBING -> "받아쓰는 중";
            case THINKING -> "생각 중";
            case DOING -> "하는 중";
            case BLOCKED -> "마이크 막힘";
            default -> "";
        };
    }

    // ── when an utterance's words are whole ───────────────────────────────────────────

    /**
     * Silence after the last voiced frame that ends an utterance (before: 900 ms). 700 ms split a sentence said with a breath in
     * it ("네이버 지도 열고 … 집으로 안내해 줘") into two commands; 800 keeps most of the speed.
     */
    public static final int HANG_MS = 800;
    /**
     * The silence that ends an utterance whose words so far are already one whole fast command (Gemini 4 Neon's review: "다음 곡",
     * "소리 줄여", "홈 화면 가 줘" waited the whole HANG_MS like a sentence with a breath in it). Words with anything more, or
     * none yet, wait HANG_MS as before.
     */
    public static final int QUICK_MS = 300;
    /**
     * Whether the open utterance ends now (quietMs since its last voiced frame): its final words (done) with one of the ways
     * the words still coming read (heard: the latest interim, all interims) are exactly one fast command (VoiceFast.match, the
     * same list the phone does with no AI). The utterance is then decided as any other: this only ends it sooner.
     */
    public static boolean quickEnd(int quietMs, String done, String... heard) {
        if (quietMs < QUICK_MS || quietMs >= HANG_MS) return false;
        String before = done == null ? "" : done.strip();
        if (heard == null || heard.length == 0) return !before.isEmpty() && VoiceFast.match(before) != null;
        for (String h : heard) {
            String all = (before + " " + (h == null ? "" : h.strip())).strip();
            if (!all.isEmpty() && VoiceFast.match(all) != null) return true;
        }
        return false;
    }
    /** After the gate closed, the words that came are taken as whole this long after the last of them (before: 700 ms). */
    public static final int DRAIN_MS = 250;
    /** After the gate closed with no words yet, the longest wait for them (before: 900 ms, then 700 ms after each late one). */
    public static final int WORDS_WAIT_MS = 1_500;
    /**
     * How long after the gate closed, or after the latest words, the utterance is taken as whole. turnDone: Gemini said the
     * turn is complete (no more words of it are coming): at once. words: some came already.
     */
    public static long flushAfter(boolean turnDone, boolean words) {
        if (turnDone) return 0;
        return words ? DRAIN_MS : WORDS_WAIT_MS;
    }
    /**
     * As the gate closes: wait for Gemini's turn complete (or a word after the close, then DRAIN_MS), at most WORDS_WAIT_MS,
     * whatever words came while it was open. Those may be only the first part of a sentence with a breath in it (Gemini
     * finalises a part on its own pause while the gate stays open): the rest comes after the close, and flushing DRAIN_MS after
     * the close decided the first part alone ("네이버 지도 열고" opened the app, then "집으로 안내해 줘" came on its own).
     */
    public static long atClose() { return WORDS_WAIT_MS; }

    // ── the times of one utterance ────────────────────────────────────────────────────

    /** Moments of one utterance on one clock (ms; -1 not reached), and how it was decided ("빠른 길", the AI's name, "디시전"). */
    public static final class Timing {
        public long speech = -1, closed = -1, words = -1, asked = -1, answered = -1, done = -1;
        public String how = "";
        public String decisionId = "";
        public boolean typed;
        public long screenSession = -1;
        public Timing() {}
        public Timing(long speech) { this.speech = speech; }
        /** From the end of speech (the gate closed) to the act done: what 준 waits after the last word. */
        public long afterSpeech() { return closed < 0 || done < 0 ? -1 : done - closed; }
        public long transcribe() { return closed < 0 || words < 0 ? -1 : words - closed; }
        public long model() { return asked < 0 || answered < 0 ? -1 : answered - asked; }
        public long act() { long from = answered >= 0 ? answered : words; return from < 0 || done < 0 ? -1 : done - from; }
        /** One short phone log line: "⏱ 말 1.4초 · 글 0.32초 · 생각 0.61초(Qwen3 32B) · 함 0.05초 · 말끝→끝 0.98초". */
        public String line() {
            StringBuilder b = new StringBuilder("⏱");
            if (typed) b.append(" 글 입력");
            if (speech >= 0 && closed >= 0) b.append(" 말 ").append(seconds(closed - speech));
            if (!typed && transcribe() >= 0) b.append(" · 글 ").append(seconds(transcribe()));
            if (model() >= 0) b.append(" · 생각 ").append(seconds(model()));
            if (!how.isEmpty()) b.append(model() >= 0 ? "(" + how + ")" : " · " + how);
            if (act() >= 0) b.append(" · 함 ").append(seconds(act()));
            if (afterSpeech() >= 0) b.append(typed ? " · 전송→끝 " : " · 말끝→끝 ").append(seconds(afterSpeech()));
            return b.toString();
        }
    }
    static String seconds(long ms) { return String.format(Locale.ROOT, "%.2f초", ms / 1000.0); }
}
