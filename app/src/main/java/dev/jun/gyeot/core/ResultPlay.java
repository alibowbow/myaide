package dev.jun.gyeot.core;

import java.util.List;

/**
 * A music app's results page left on the screen by "X 틀어 줘" (준, 2026-12-03: "유튜브 뮤직 실행하고 한로로 입춘 틀어달라고 했는데
 * 재생버튼을 안 눌러"): YouTube Music took the play-from-search for a misheard "한노로 잊춘 노래" as a search, showed 입춘 as its top
 * result with its own 재생 button, and played nothing; "재생해 줘" then resumed the old song in the player bar. Which button on
 * that page the phone presses: one whose visible words (the node's text, not only its description) are wholly a play label,
 * the topmost, never in the player bar and tabs at the bottom (an icon there is described "재생" with no words). Plain Java
 * (tools/PlayMediaRegression).
 */
public final class ResultPlay {
    private ResultPlay() {}

    /** The words of a results page's play button: Korean and English (YouTube Music, Melon, …). */
    public static final List<String> LABELS = List.of("재생", "재생하기", "Play");
    /** Below this share of the window's height: the player bar and the tabs, never the result's button. */
    public static final double BOTTOM = 0.86;
    /** How long "재생해 줘" after a play that was not confirmed means that page's button: two minutes. */
    public static final long LEFT_MS = 120_000;

    /** One node seen: its visible words, its description, where its top is, and whether a click reaches it (itself or above). */
    public record Seen(String text, String description, int top, boolean reachable) {}

    /** The index of the button to press among the nodes seen in the player's window (height: the window's), -1 for none. */
    public static int pick(List<Seen> seen, int height) {
        int best = -1;
        for (int i = 0; i < seen.size(); i++) {
            Seen s = seen.get(i);
            if (s == null || !s.reachable() || PressLabels.whole(s.text(), LABELS) < 0) continue;
            if (height > 0 && s.top() > height * BOTTOM) continue;
            if (best < 0 || s.top() < seen.get(best).top()) best = i;
        }
        return best;
    }
    /**
     * Whether "재생" now means the page left by an unconfirmed play: one was left (at, its time; pkg, its player) within
     * LEFT_MS, and that player is the app in front.
     */
    public static boolean meansLeft(String leftPkg, long leftAt, String front, long now) {
        return leftPkg != null && !leftPkg.isEmpty() && leftPkg.equals(front) && now - leftAt >= 0 && now - leftAt <= LEFT_MS;
    }
}
