package dev.jun.gyeot.core;

/**
 * The user's turns as GPT-Live hears them, and when they become the app's input. GPT-Live writes down everything its
 * microphone takes in (a song, the navigation voice, a passenger) before it decides whether it was spoken to. The app used
 * to open a new input for every turn it wrote down: on the drive (준, 네이버 지도와 유튜브 노래를 켠 채) song lyrics heard during
 * a held phone report dropped that report unheard (the result of "한로로 입춘 틀어줘" among them), reset the phone job and its
 * never-send-twice guard, and kept 자동 종료 from ever coming. Now words become an input only once the voice acts on them: it
 * hands them off (handedOff) or answers them (answered). A turn it lets pass is told as ignored when the next one starts,
 * and was never an input. Words the voice acts on before they are final go in as they come, unless their hand-off is to be
 * checked first (hold): then the rest of them goes to that hand-off.
 *
 * <p>What the voice says for the app (a hand-off's result, the app's own words: appSpeaks) answers no words of the user,
 * so words heard meanwhile stay unanswered. After the hands passed words over as background sound (passed), the voice's
 * answer to that is not played (hushed) until that answer ends, a new hand-off or the app's own words; not until the user's
 * next turn ends, since over a song that is the next line of lyrics, often before the voice answered. Main thread
 * (GptLiveSession), except hushed(), which any thread may read. Pure Java.
 */
public final class LiveHeard {
    /**
     * What the app is told now, each null when there is nothing: words to take in as an input of theirs (interim while
     * they are still coming), a turn the voice let pass, the words to show while the voice has not acted on them, and the
     * rest of a turn whose hand-off is being checked.
     */
    public record Told(String commit, boolean interim, String ignored, String shown, String held) {
        static final Told NOTHING = new Told(null, false, null, null, null);
        static Told ignored(String ignored) { return ignored == null ? NOTHING : new Told(null, false, ignored, null, null); }
    }
    /** The words a hand-off takes (final, or still coming: interim), and whether they answer the voice's last question. */
    public record Taken(String words, boolean interim, boolean afterQuestion) {}

    private enum Act { NONE, OPEN, HELD }
    private final StringBuilder partial = new StringBuilder(), answer = new StringBuilder();
    /** The ended turn's words while the voice has not acted on them. */
    private String said;
    /** No turn of the user's is open (the last one ended, or none came yet): the next words start one. */
    private boolean ended = true;
    private Act act = Act.NONE;
    /** The voice's last answer asked something; this turn of the user's answers it. */
    private boolean asked, afterQuestion;
    /** The voice is saying what the app gave it; it said something since its last turn ended. */
    private boolean appTurn, speaking;
    /** The app's words came while the voice was in the middle of a turn: they are said in the next one. */
    private boolean appThrough;
    private volatile boolean hush;
    /** The pass came while the voice was in the middle of a turn: the end of that turn does not end the hush. */
    private boolean hushThrough;

    /** A piece of the user's words, as they come. */
    public Told partial(String delta) {
        String ignored = begin();
        if (delta != null) partial.append(delta);
        String so = partial.toString().strip();
        if (so.isEmpty()) return Told.ignored(ignored);
        return switch (act) {
            case OPEN -> new Told(so, true, ignored, null, null);
            case HELD -> Told.ignored(ignored);
            case NONE -> new Told(null, false, ignored, so, null);
        };
    }
    /** The user's turn ended with these words (blank: the pieces that came). */
    public Told said(String text) {
        String ignored = begin();
        String words = (text == null || text.isBlank() ? partial.toString() : text).strip();
        partial.setLength(0); ended = true;
        if (words.isEmpty()) return Told.ignored(ignored);
        return switch (act) {
            case OPEN -> new Told(words, false, ignored, null, null);
            case HELD -> new Told(null, false, ignored, null, words);
            case NONE -> { said = words; yield new Told(null, false, ignored, words, null); }
        };
    }
    /** Words after an ended turn start a new one: what the voice did not act on in the last one was let pass. */
    private String begin() {
        if (!ended) return null;
        ended = false;
        String ignored = said; said = null;
        act = Act.NONE; afterQuestion = asked; asked = false;
        partial.setLength(0);
        return ignored;
    }

    /** The voice handed the user's turn off: its words, taken now (they go in with the hand-off). */
    public Taken handedOff() {
        String words = ""; boolean interim = false;
        if (said != null) { words = said; said = null; }
        else if (!ended && partial.length() > 0) { words = partial.toString().strip(); interim = true; }
        act = Act.OPEN; hush = false; hushThrough = false;
        return new Taken(words, interim, afterQuestion);
    }
    /** The hand-off just taken is checked first: the rest of its turn's words go to it (Told.held), not in. */
    public void hold() { act = Act.HELD; }

    /** The voice says something (a piece of its answer): an answer to the user's words not handed off, unless it speaks for the app. */
    public Told answered(String text) {
        speaking = true;
        if (hush) return Told.NOTHING;
        if (text != null) answer.append(text);
        if (appTurn) return Told.NOTHING;
        if (said != null) { String words = said; said = null; act = Act.OPEN; return new Told(words, false, null, null, null); }
        if (!ended && act == Act.NONE && partial.length() > 0) { act = Act.OPEN; return new Told(partial.toString().strip(), true, null, null, null); }
        return Told.NOTHING;
    }
    /** What the voice says next is the app's (a hand-off's result, the app's own words), not an answer to the user. */
    public void appSpeaks() { appTurn = true; appThrough = speaking; hush = false; hushThrough = false; }
    /** The hands passed words over as background sound: the voice's answer to that is not played. */
    public void passed() { appTurn = true; appThrough = speaking; hush = true; hushThrough = speaking; }
    /** The voice's answer is not to be played now. Any thread. */
    public boolean hushed() { return hush; }

    /**
     * The voice's turn ended, with its words when it gives them (an answer that came only here answers the user's words as
     * answered() does). Whether it asked something counts for the user's next turn.
     */
    public Told done(String transcript) {
        Told out = Told.NOTHING;
        if (hush) {
            if (hushThrough) hushThrough = false; else hush = false;
            asked = false;
        } else {
            if (!speaking && transcript != null && !transcript.isBlank()) out = answered(transcript);
            asked = asks(answer.length() > 0 ? answer.toString() : transcript);
        }
        answer.setLength(0); speaking = false;
        if (appThrough) appThrough = false; else appTurn = false;
        return out;
    }
    private static boolean asks(String text) { return VoiceAddress.asks(text); }
}
