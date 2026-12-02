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
 * <p>A turn that ended stays the voice's to act on until the voice's own turn ends, not only until the next turn starts:
 * in the car the microphone is open between the user's words and the answer, and a song's next line often began before the
 * voice acted, so the line took the request's place (handedOff, answered). The words the voice acts on are the earlier turn
 * then, unless its request reads as the newer one. An answer takes in at most one turn, and never one that began while the
 * voice was already answering in that same turn (a line sung over the answer), unless the user spoke over it (interrupted).
 *
 * <p>What the voice says for the app (a hand-off's result, the app's own words: appSpeaks) answers no words of the user,
 * so words heard meanwhile stay unanswered. After the hands passed words over as background sound (passed), the voice's
 * answer to that is not played (hushed) until that answer ends, a new hand-off or the app's own words; not at the end of
 * the user's next turn alone, since over a song that is the next line of lyrics, often before the voice answered. Words
 * said to the assistant (its name first, a command to the music, a correction) end it, and so does a turn of the voice
 * that begins after a whole new turn of the user's: the voice, told to stay silent, may never answer the pass, and its next
 * answer of its own was lost. Main thread (GptLiveSession), except hushed(), which any thread may read. Pure Java.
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
        Told with(String ignored) { return ignored == null ? this : new Told(commit, interim, ignored, shown, held); }
    }
    /** The words a hand-off takes (final, or still coming: interim), and whether they answer the voice's last question. */
    public record Taken(String words, boolean interim, boolean afterQuestion) {}

    private enum Act { NONE, OPEN, HELD }
    private final StringBuilder partial = new StringBuilder(), answer = new StringBuilder();
    /** The ended turn's words while the voice has not acted on them. */
    private String said;
    /** The turn before it, ended and not acted on, kept until the voice acts or its own turn ends; with its own flags. */
    private String pending;
    private boolean pendingOver, pendingAfterQuestion;
    /** No turn of the user's is open (the last one ended, or none came yet): the next words start one. */
    private boolean ended = true;
    private Act act = Act.NONE;
    /** The hand-off just taken was the current turn's (not the one before it): only then do its further words go to it. */
    private boolean tookCurrent = true;
    /** The voice's last answer asked something; this turn of the user's answers it. */
    private boolean asked, afterQuestion;
    /** The current turn (overVoice) or the ended one (saidOver) began while the voice was answering: not that answer's words. */
    private boolean overVoice, saidOver;
    /** The voice's turn now took words in: one turn per answer. */
    private boolean taken;
    /** The voice is saying what the app gave it; it said something since its last turn ended. */
    private boolean appTurn, speaking;
    /** The app's words came while the voice was in the middle of a turn: they are said in the next one. */
    private boolean appThrough;
    private volatile boolean hush;
    /** The pass came while the voice was in the middle of a turn: the end of that turn does not end the hush. */
    private boolean hushThrough;
    /** Since the pass: a turn of the user's began (hushUser), and ended (hushHeard). */
    private boolean hushUser, hushHeard;
    /** The assistant's name as the user set it ("" for 들퍼레), for words said to it. */
    private String name = "";

    /** The assistant's name as the user set it: words that start with it end a hush. */
    public LiveHeard called(String name) { this.name = name == null ? "" : name; return this; }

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
        if (hush) {
            // The voice's answer to the pass never came, or does not matter now: what it says next answers these words.
            if (VoiceAddress.addressed(words, name)) { hush = false; hushThrough = false; appTurn = false; }
            else if (hushUser) hushHeard = true;
        }
        return switch (act) {
            case OPEN -> new Told(words, false, ignored, null, null);
            case HELD -> new Told(null, false, ignored, null, words);
            case NONE -> { said = words; saidOver = overVoice; yield new Told(null, false, ignored, words, null); }
        };
    }
    /**
     * Words after an ended turn start a new one: the ended turn's words wait as the one before (pending), and the turn
     * before that, which the voice did not act on, was let pass.
     */
    private String begin() {
        if (!ended) return null;
        ended = false;
        String ignored = pending;
        pending = said; pendingOver = saidOver; pendingAfterQuestion = afterQuestion; said = null; saidOver = false;
        act = Act.NONE; afterQuestion = asked; asked = false;
        overVoice = speaking;
        if (hush) hushUser = true;
        partial.setLength(0);
        return ignored;
    }

    /** The voice handed the user's turn off: its words, taken now (they go in with the hand-off). */
    public Taken handedOff() { return handedOff(""); }
    /**
     * The voice handed the user's turn off with this request: the ended turn's words, else the turn before the one still
     * coming (a line of a song began before the voice acted) unless the request reads as the one coming, else the words so far.
     */
    public Taken handedOff(String request) {
        String words = ""; boolean interim = false, after = afterQuestion;
        tookCurrent = true;
        String so = partial.toString().strip();
        if (said != null) { words = said; said = null; }
        else if (pending != null && (ended || so.isEmpty() || !closer(request, so, pending))) {
            words = pending; pending = null; after = pendingAfterQuestion; tookCurrent = false;
        }
        else if (!ended && !so.isEmpty()) { words = so; interim = true; }
        if (tookCurrent) act = Act.OPEN;
        hush = false; hushThrough = false;
        return new Taken(words, interim, after);
    }
    /** The hand-off just taken is checked first: the rest of its turn's words go to it (Told.held), not in. */
    public void hold() { if (tookCurrent) act = Act.HELD; }
    /** Whether the request reads as newer (the words still coming) more than as older (the ended turn before them). */
    private static boolean closer(String request, String newer, String older) {
        String r = VoiceTurns.bare(request);
        if (r.isEmpty()) return false;
        return overlap(r, VoiceTurns.bare(newer)) > overlap(r, VoiceTurns.bare(older));
    }
    /** How many two-letter pieces of a are in b. */
    private static int overlap(String a, String b) {
        int n = 0;
        for (int i = 0; i + 2 <= a.length(); i++) if (b.contains(a.substring(i, i + 2))) n++;
        return n;
    }

    /** The voice says something (a piece of its answer): an answer to the user's words not handed off, unless it speaks for the app. */
    public Told answered(String text) {
        boolean starts = !speaking;
        speaking = true;
        if (starts) {
            taken = false;
            // A turn of the voice after a whole new turn of the user's since the pass is an answer to those words.
            if (hush && hushHeard && !hushThrough) { hush = false; appTurn = false; }
        }
        if (hush) return Told.NOTHING;
        if (text != null) answer.append(text);
        if (appTurn || taken) return Told.NOTHING;
        if (said != null && !saidOver) { String words = said; said = null; act = Act.OPEN; taken = true; return new Told(words, false, null, null, null); }
        if (pending != null && !pendingOver) { String words = pending; pending = null; taken = true; return new Told(words, false, null, null, null); }
        if (!ended && act == Act.NONE && partial.length() > 0 && !overVoice) { act = Act.OPEN; taken = true; return new Told(partial.toString().strip(), true, null, null, null); }
        return Told.NOTHING;
    }
    /** What the voice says next is the app's (a hand-off's result, the app's own words), not an answer to the user. */
    public void appSpeaks() { appTurn = true; appThrough = speaking; hush = false; hushThrough = false; }
    /** The hands passed words over as background sound: the voice's answer to that is not played. */
    public void passed() { appTurn = true; appThrough = speaking; hush = true; hushThrough = speaking; hushUser = false; hushHeard = false; }
    /** The voice's answer is not to be played now. Any thread. */
    public boolean hushed() { return hush; }
    /** The user spoke over the voice's answer: its next words answer theirs, whenever their turn began. */
    public void interrupted() { overVoice = false; saidOver = false; pendingOver = false; taken = false; }

    /**
     * The voice's turn ended, with its words when it gives them (an answer that came only here answers the user's words as
     * answered() does). Whether it asked something counts for the user's next turn. The turn before the user's last one,
     * if the voice did not act on it, was let pass.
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
        answer.setLength(0); speaking = false; taken = false;
        // The turn before the user's last, there before this turn of the voice began: let pass. One said over it stays for
        // the voice's next turn, which may answer it (a barge-in), as do words said over this one.
        String ignored = pendingOver ? null : pending;
        if (ignored != null) pending = null;
        overVoice = false; saidOver = false; pendingOver = false;
        if (appThrough) appThrough = false; else appTurn = false;
        return out.with(ignored);
    }
    private static boolean asks(String text) { return VoiceAddress.asks(text); }
}
