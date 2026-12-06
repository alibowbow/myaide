package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * What 퍼레's voice talk takes as said when Gemini Transcribe Live wrote nothing of a sound (준, 2026-12-06 05:40~05:42 over an
 * app: "앱 위에 있을때 자꾸 혼자이야기해 내가 아무 이야기도 안했는데 자꾸 인식"). Five times a sound whose voice was nothing like
 * his (0.01~0.06 against 0.30) came; Gemini, open and given all of it, wrote nothing ("답 없음 1.9초"); Whisper then heard the
 * same sound and wrote words of its own into it (Whisper invents on sounds with no speech, and writes its prompt back), and
 * 퍼레 answered them as a guest's, two or three sentences each time.
 */
public final class BuddyHearing {
    private BuddyHearing() {}

    /** Gemini found no words, and the voice is not the owner's (a guest's verdict): no speech, dropped before any other ear. */
    public static boolean dropUnheard(boolean guest) { return guest; }

    /** Short replies the owner says to 퍼레 that one letter long are still words (VoiceControl.clean drops one letter). */
    private static final Pattern REPLY = Pattern.compile("^(?:응|어|엉|웅|네|예|넹|아니|아뇨|노|yes|no|ok|okay|오케이)$");

    /**
     * Whisper's words for a sound Gemini found none in, when the voice was the owner's or too short to tell (a short word is
     * sometimes missed by Gemini, 2026-12-05 23:28): the recognizers' inventions taken out (VoiceControl.clean: "시청해 주셔서
     * 감사합니다", a news sign-off, a lone 감사합니다, a subtitle credit), and its prompt written back at any length (VoiceHints.echo
     * looks only at clips under 1.2 s) is nothing. A short reply ("응", "네") stays. null (Whisper made nothing out): "", as the
     * sound had no words for Gemini either; never the "다시 말해 줄래?" that switches the talk to the phone's recognizer.
     */
    public static String afterUnheard(String words, String prompt) {
        if (words == null || words.isBlank()) return "";
        String w = words.strip();
        String kept = VoiceControl.clean(w);
        if (kept.isEmpty()) return REPLY.matcher(VoiceControl.flat(w)).matches() ? w : "";
        if (VoiceHints.echo(kept, prompt == null ? "" : prompt, 0)) return "";
        return kept;
    }

    /** Long, literal fragments of the just-played answer. A short acknowledgement is too common to identify an echo. */
    public static boolean playbackEcho(String heard, String answer) {
        if (heard == null || answer == null) return false;
        String words = VoiceControl.flat(heard);
        return words.length() >= 6 && VoiceControl.flat(answer).contains(words);
    }

    /** A guest's words that only Whisper wrote: its known inventions are not taken as said ("" when nothing is left). */
    public static String guestWords(String words) { return words == null ? null : VoiceControl.clean(words); }
}
