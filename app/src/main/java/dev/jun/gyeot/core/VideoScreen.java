package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The video in front made to fill the screen, or brought back (2026-12-03 18:06 기록: 준's "유튜브 화면 전체 크기로 해 줘" and
 * "…키워 줘" were held in landscape twice, "가로로 고정했어요", on an unfolded Fold already in landscape: there was no such act at
 * all, so Gemini 디시전 took the nearest, rotate_landscape, at 83% and 89%). PhoneService reads the app in front and presses its
 * own full-screen button (YouTube: "전체 화면" · "전체 화면 종료", in English "Enter/Exit full screen"); when the player hides its
 * controls, one tap on the picture away from its middle (where play · pause is) shows them first. Plain rules here, for the
 * checks off the phone (tools/VoiceControlRegression).
 */
public final class VideoScreen {
    private VideoScreen() {}

    private static final Pattern FULL = Pattern.compile("전체화면|전체크기|fullscreen|풀스크린|최대화면");
    private static final Pattern LEAVE = Pattern.compile("종료|나가|해제|끄기|닫기|축소|exit|leave|close|off");
    private static String flat(CharSequence said) { return said == null ? "" : said.toString().toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·…]+", ""); }

    /** A button that puts the video in full screen ("전체 화면", "전체화면 보기", "Enter full screen", "Full screen"). */
    public static boolean enters(CharSequence said) {
        String t = flat(said);
        return !t.isEmpty() && t.length() <= 24 && FULL.matcher(t).find() && !LEAVE.matcher(t).find();
    }
    /** A button that leaves full screen ("전체 화면 종료", "전체화면 나가기", "Exit full screen"). */
    public static boolean leaves(CharSequence said) {
        String t = flat(said);
        return !t.isEmpty() && t.length() <= 24 && FULL.matcher(t).find() && LEAVE.matcher(t).find();
    }

    private static final Pattern PLAYER_ID = Pattern.compile("(?:^|[:/_])(?:watch_?player|player_?view|player_?fragment|player_?container|player|video_?view|video_?surface|video_?player|exo_?content_?frame|surface_?view|texture_?view)(?:$|_)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAYER_CLASS = Pattern.compile("(?:SurfaceView|TextureView|VideoView|PlayerView)$");
    /** Whether a view, by its id or its class, is a video player's picture. */
    public static boolean player(String viewId, CharSequence className) {
        String id = viewId == null ? "" : viewId.replaceFirst("^.*:id/", "");
        return !id.isEmpty() && PLAYER_ID.matcher(id).find() || className != null && PLAYER_CLASS.matcher(className).find();
    }
    /** Whether the player's picture fills the screen (it is in full screen): nearly all its width and most of its height. */
    public static boolean fills(int left, int top, int right, int bottom, int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0) return false;
        return right - left >= screenWidth * 0.92f && bottom - top >= screenHeight * 0.85f;
    }
    /**
     * Where to tap the picture so its controls show: a quarter in from the left and a third down, away from play · pause in its
     * middle and from the seek bar and the buttons along its bottom. {x, y}.
     */
    public static float[] showSpot(int left, int top, int right, int bottom) {
        return new float[]{left + (right - left) * 0.25f, top + (bottom - top) * 0.32f};
    }
    /** The bubble's words for how it went: entered or left, already so, or why not. */
    public static String line(boolean on, String outcome) {
        return switch (outcome == null ? "" : outcome) {
            case "" -> on ? "영상을 전체 화면으로 했어요" : "전체 화면에서 나왔어요";
            case ALREADY -> on ? "이미 전체 화면이에요" : "지금 전체 화면이 아니에요";
            default -> outcome;
        };
    }
    /** The outcome of a press when the video already was as asked. */
    public static final String ALREADY = "already";
    /** What videoFullScreen says when the screen in front shows no video at all (BuddyActs then looks for a small window). */
    public static final String NO_VIDEO = "앞 화면에서 영상을 못 찾았어요";
    /**
     * Whether full screen was asked of the navigation ("내비 전체 화면으로", "네비 크게", "길안내 화면 전체로", "지도 전체 화면"): its
     * app, not a video (2026-12-11 13:14: from the home screen it looked for a video and found none).
     */
    public static boolean meansNavigation(String heard) {
        return heard != null && java.util.regex.Pattern.compile("내비|네비|길\\s*안내|내비게이션|네비게이션|지도|맵|티맵|카카오\\s*내비").matcher(heard).find();
    }
}
