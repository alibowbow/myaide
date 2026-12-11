package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Opening YouTube's comment section is a read (준, 2026-12-11: "폰조작에서 유튜브 댓글 열때 열까요?라고 물어보는거 없애줘"):
 * the 댓글 button under a video or beside a Short only shows the comments. Writing, replying, liking, pinning or deleting a
 * comment still waits for a yes as before. Only YouTube's own app and words that name YouTube; another app's 댓글 is as it was.
 * Plain Java (tools/VoiceControlRegression).
 */
public final class YouTubeComments {
    private YouTubeComments() {}
    /** YouTube's own app on this phone. */
    public static final Set<String> PACKAGES = Set.of("com.google.android.youtube");
    public static boolean youtubeApp(String app) { return app != null && PACKAGES.contains(app.strip().toLowerCase(Locale.ROOT)); }

    // A count as YouTube writes it: "1,234", "1.2천", "3만", "12K", with 개 or 건 after it.
    private static final String COUNT = "(?:[0-9][0-9.,]*\\s*(?:천|만|억|[kmb])?\\s*(?:개|건)?)";
    private static final Pattern COUNT_ONLY = Regex.unicode("(?i)^" + COUNT + "$");
    // The button that opens the section: "댓글", "댓글 1,234개", "댓글 1.2천개 보기", "Comments", "View 12 comments", "1.2K comments".
    private static final Pattern OPENER = Regex.unicode("(?i)^(?:댓글\\s*(?:" + COUNT + ")?\\s*(?:(?:모두|전체|더)\\s*)?(?:보기|열기)?"
        + "|(?:(?:view|show|see|open)\\s+(?:all\\s+)?)?(?:" + COUNT + "\\s*)?comments?(?:\\s*" + COUNT + ")?)[\\s.]*$");

    /** Whether this text is the comment section's own button, or a bare count beside it. */
    public static boolean openerText(String text) {
        String t = text == null ? "" : text.strip();
        return !t.isEmpty() && OPENER.matcher(t).matches();
    }
    /**
     * Whether a label (its texts joined by " · ") is the button that opens the comment section: its first text says so and
     * the rest are only counts. "댓글 추가…" (the box to write one), "댓글 등록" and "답글" are not.
     */
    public static boolean openerLabel(String label) {
        String l = label == null ? "" : label.strip();
        if (l.isEmpty() || l.length() > 60) return false;
        String[] parts = l.split("\\s*[·•]\\s*");
        if (!openerText(parts[0])) return false;
        for (int i = 1; i < parts.length; i++) if (!parts[i].isBlank() && !COUNT_ONLY.matcher(parts[i].strip()).matches() && !openerText(parts[i])) return false;
        return true;
    }

    // Words that name YouTube.
    private static final Pattern YOUTUBE = Regex.unicode("(?i)유튜브|유튭|유투브|쇼츠|youtube|shorts|" + Pattern.quote("com.google.android.youtube"));
    // Writing, answering or changing a comment: these still wait for a yes.
    private static final Pattern WRITES = Regex.unicode("(?i)답글|답장|달아|달기|달자|달고|달아서|남겨|남기|써\\s*(?:줘|주|서|라|봐)|쓰기|쓰자|쓰고|작성|등록|올려|올리|고정|삭제|지워|지우|신고|좋아요|싫어요|하트|구독|"
        + "\\b(?:write|post|reply|add|pin|delete|report|like)\\b");
    // "댓글 열어 줘", "댓글창 좀 보여 줘", "댓글 읽어 줘", "댓글 눌러 줘", "comments 열어": the section opened or read.
    private static final Pattern OPENS = Regex.unicode("(?i)(?:댓글|코멘트|comments?)(?:창|란|들|\\s*섹션)?\\s*(?:을|를|도|좀|만|부터)?\\s*(?:좀\\s*)?"
        + "(?:열|펼|보|봐|읽|띄|눌|켜|확인|show|open|read|see)");

    /** Whether a text writes, answers or changes a comment ("답글", "좋아요", "댓글 달기"). */
    public static boolean writes(String text) { return text != null && WRITES.matcher(text).find(); }
    /**
     * Whether these words (a phone job's request, its app and the words heard) ask only to open or read YouTube's comments:
     * they name YouTube, they open or read 댓글, and they write, answer or change none.
     */
    public static boolean opensOnly(String words) {
        String w = words == null ? "" : words;
        return YOUTUBE.matcher(w).find() && OPENS.matcher(w).find() && !WRITES.matcher(w).find();
    }
    /** The words with YouTube's comment-opening taken out (so the 댓글 in them reaches no one); anything else is left. */
    public static String withoutOpening(String words) {
        String w = words == null ? "" : words;
        return opensOnly(w) ? w.replaceAll("(?i)댓글|코멘트|comments?", " ") : w;
    }
}
