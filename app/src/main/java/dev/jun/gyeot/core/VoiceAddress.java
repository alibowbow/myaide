package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * Whether words were said to the voice assistant (준이 차에서: 유튜브 노래와 네이버 지도 길안내를 켠 채 오른쪽 바의 음성 비서를
 * 쓰다가, 노래 가사가 "맡긴 일"이 되어 12초, 16초짜리 엉뚱한 대답을 들었다). With media playing, words that nothing marks as said to
 * the assistant go to GPT-Live's hands to be checked (Lane.CHECK) with what plays, and the hands either do them as usual or
 * pass them over with MARK. The app itself never drops a turn: there are only two lanes, and a real command said over the
 * music (다음 곡, 한로로 입춘 틀어줘) still runs in one turn of the hands, as before. Words count as said to the assistant
 * when its name leads them (misheard names put back), when they are said to the music itself (다음 곡, 소리 좀 줄여 줘), when
 * they correct what it did (아니, 잠깐, 취소), or when they answer the question it just asked. Pure Java.
 */
public final class VoiceAddress {
    private VoiceAddress() {}

    /** ACT: handed on as it was said. CHECK: the hands judge first whether it was said to them. */
    public enum Lane { ACT, CHECK }
    /** What sounds around the user now: whether a song or a video plays, and in which app ("" when unknown). */
    public record Scene(boolean media, String app) {
        public Scene { app = app == null ? "" : app.strip(); }
        public static final Scene QUIET = new Scene(false, "");
    }

    /**
     * The lane for a hand-off: heard is what the microphone's words were, request what the voice made of them (it may drop
     * the name). afterQuestion: the voice's last answer asked something, and this is the user's next turn. name: the
     * assistant's name as the user set it ("" for 들퍼레).
     */
    public static Lane lane(String heard, String request, Scene scene, boolean afterQuestion, String name) {
        if (scene == null || !scene.media() || afterQuestion) return Lane.ACT;
        return addressed(heard, name) || addressed(request, name) ? Lane.ACT : Lane.CHECK;
    }
    /** Words said to the assistant whatever plays: its name first, a short thing said to the music, or a correction. */
    static boolean addressed(String words, String name) {
        if (words == null || words.isBlank()) return false;
        if (VoiceHints.musicGate(BuddyMind.nameHeard(words), true) != null || VoiceTurns.corrects(words)) return true;
        String own = Brand.assistant(name);
        return !own.contains("퍼레") && VoiceTurns.bare(words).startsWith(VoiceTurns.bare(own));
    }

    /** What the hands get: the request as before, or, to be checked, with what plays and the words as they were heard. */
    public static String handOff(String heard, String request, Lane lane, Scene scene, boolean strict) {
        String asked = request == null || request.isBlank() ? (heard == null ? "" : heard.strip()) : request.strip();
        if (lane != Lane.CHECK) return "[맡긴 일] " + asked;
        String app = scene == null || scene.app().isEmpty() ? "" : scene.app() + "에서 ";
        String said = heard == null ? "" : heard.strip();
        return "[맡긴 일 · " + app + "노래나 영상 소리가 나는 중" + (strict ? " · 방금 사용자가 노래 소리를 지시로 받았다고 했어요" : "") + "] " + asked
            + (said.isEmpty() || said.equals(asked) ? "" : "\n(들린 말: " + said + ")");
    }

    /** What the hands answer for words that were not said to them, and nothing else. */
    public static final String MARK = "[주변 소리]";
    /** Whether the hands passed the words over (their answer is MARK). */
    public static boolean passedOver(String answer) { return answer != null && answer.strip().startsWith(MARK); }
    /** What the voice is told of words passed over, so it says nothing about them. */
    public static final String PASSED = MARK + " This was background sound (a song, a video, the radio or someone else), not the user, and nothing was done. "
        + "Do not say anything about it; stay silent and keep listening.";
    /** The status line after a pass: how to get through when it was the user after all. */
    public static String passedStatus(String name) {
        String own = Brand.assistant(name);
        String call = own.contains("퍼레") ? "퍼레야" : Brand.josa(own, "아", "야");
        return "노래 소리로 들려서 넘겼어요 · 저한테 하신 말이면 ‘" + call + "’ 하고 다시 말해 주세요";
    }

    /** The user saying the assistant answered the music or someone else (무슨 소리야 지금 노래 나오고 있는 건데). */
    private static final Pattern COMPLAINT = Pattern.compile("(?:노래|음악|영상|라디오|유튜브|방송|가사|내비|네비|길\\s*안내)\\S*\\s*(?:지금\\s*)?(?:나오|나와|나온|흘러|틀어\\s*놨|틀어\\s*놓)"
        + "|(?:노래|음악|영상|라디오|가사|방송)(?:였어|였잖아|잖아|이었어|인데|라고|소리였)"
        + "|(?:나|너)한테\\s*한\\s*(?:말|거)\\s*아니|(?:너|널)\\s*부른\\s*(?:거|게)\\s*아니|무슨\\s*소리야|누구한테\\s*(?:말|대답)");
    public static boolean complaint(String said) { return said != null && !VoiceTurns.media(said) && COMPLAINT.matcher(said).find(); }

    /** Whether an answer ends by asking the user something: the user's next turn answers it. */
    private static final Pattern ASKS = Pattern.compile("(?:[?？]|까요|할까|볼까|나요|래요|을래|습니까)[\\s.!~…\"”’)]*$");
    public static boolean asks(String answer) { return answer != null && ASKS.matcher(answer.strip()).find(); }

    /** For the assistant on every voice and for GPT-Live's hands: sound around the user is not the user. Constant text. */
    public static final String RULE = " Music, a video, the radio, the navigation voice or other people are often heard around the user, most of all in a car."
        + " Only words the user says to you are requests: song lyrics, a video's or a host's voice, navigation prompts, or a fragment that does not follow from this conversation are not,"
        + " so do not answer, hand off or act on them; stay silent. If you cannot tell whether words were meant for you, ask in a few words (저한테 하신 말씀이에요?) instead of acting or giving a long answer."
        + " A note that begins with [지금 재생 tells you what is playing. If the user says you answered the music or someone else, say sorry in one short sentence and go quiet.";
    /**
     * For GPT-Live's hands: how to judge what is handed to them, a hand-off to be checked above all. Words plainly not said
     * to them get MARK rather than silence, which the voice would report as "(끝났어요)".
     */
    public static final String HANDS_RULE = " Words handed to you may be a song, a broadcast, the navigation voice or someone else rather than the user, most of all when the message "
        + "begins with [맡긴 일 · … 소리가 나는 중] (a song or a video was playing near the user). Judge each against the conversation so far. If it does not read as something "
        + "the user asks of you (lyrics, a broadcast, words unrelated to this conversation), call no function and reply exactly " + MARK + " and nothing else. If it could be for you "
        + "but you cannot tell, reply only with a short question (저한테 하신 말씀이에요?). If it is a request, even a short one without your name, or the user repeats something you passed over, "
        + "do it as usual and answer briefly.";
}
