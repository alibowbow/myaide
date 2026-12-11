package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * Whether the words heard so far end a sentence (준, 2026-12-06: "내가 말하자 말자 대답하는"): 퍼레's voice talk waits 0.8 s of
 * quiet before it answers, a breath in the middle of a sentence included; once the words written so far (Gemini Transcribe
 * Live, as they are said) end like a finished sentence ("…어때?", "…해 줘", "응"), 0.3 s is enough (Utterance.hint). A word
 * that goes on ("그리고", "엄마한테", "…했는데") or a filler ("음", "어") is not an end; what is not sure keeps the 0.8 s. Pure Java.
 */
public final class SpeechEnd {
    private SpeechEnd() {}

    /** Words that are never the end of what is said: a filler, or a word that leads into more. */
    private static final Pattern FILLER = Pattern.compile("음+|어+|아+|그+|저+|에+|으+|흠+|좀|막|이제|또|그냥|그리고|그래서|근데|그런데|그러니까|그럼|혹시|만약|일단|아니면|있잖아|저기");
    /** Endings that lead into more: a joining ending or a particle ("먹고", "했는데", "하면", "엄마한테", "집으로"). */
    private static final Pattern GOES_ON = Pattern.compile("(?:고|는데|은데|던데|면서|면|며|지만|거나|든지|니까|해서|어서|아서|라서|려고|도록|한테|에게|께|에서|으로|로|을|를|이랑|랑|하고|와|과|의|에|은|는|이|가|도|만)$");
    /** Endings of a finished sentence (a statement, a question, an ask) or a whole short answer. */
    private static final Pattern ENDS = Pattern.compile("(?:요|다|까|야|어|아|워|라|해|돼|줘|죠|네|게|냐|군|걸|봐|래요|할래|갈래|볼래|줄래|놀래|가자|하자|놀자|보자|먹자|자자|응|웅|엉|그래|좋아|싫어|맞아|아니|됐어|그만)$");

    /** Whether the words so far end what is said. */
    public static boolean whole(String words) {
        if (words == null) return false;
        String w = words.strip();
        if (w.isEmpty() || w.matches("(?s).*[,，…]\\s*$") || w.endsWith("..")) return false;
        String bare = w.replaceAll("[\\s.!?？！。~]+$", "");
        if (bare.isEmpty()) return false;
        String[] tokens = bare.split("\\s+");
        String last = tokens[tokens.length - 1];
        if (FILLER.matcher(last).matches()) return false;
        // Gemini writes the mark of a finished sentence itself.
        if (w.matches("(?s).*[?？!！.。]\\s*$")) return true;
        if (GOES_ON.matcher(last).find() && !last.equals("그만")) return false;
        return ENDS.matcher(last).find();
    }
}
