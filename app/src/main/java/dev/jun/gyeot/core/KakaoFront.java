package dev.jun.gyeot.core;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Whether KakaoTalk is in front, for the 톡 작업대's handle (준: "톡버튼이 안 사라지게 해줘", "캡쳐하려고 하면 사라지고 우측 갤럭시폴드
 * 패널당기면 사라지고"). The desk hid whenever the focused application window, or the top one, was not KakaoTalk's, and Android
 * lists a screenshot's toolbar, the Edge panel and an app's floating bubble as application windows (TYPE_APPLICATION_OVERLAY and
 * the like): pulling the panel or taking a screenshot made one of them "the app in front" while KakaoTalk was still the screen.
 *
 * Here those windows pass: the phone's own overlays (the Edge panel, the screenshot and screen-write tools, the S Pen's menu, the
 * status bar's), a picture-in-picture window, and any window smaller than {@link #SMALL} of the screen (a bubble, a toolbar, a
 * floating pop-up). KakaoTalk is in front while one of its windows is on the screen: not hidden under another app's windows above
 * it for more than two thirds of it (준의 녹화 2026-12-09 10:21, "톡이 사라져 자꾸": KakaoTalk on the left half of the fold beside an
 * exchange's app, and the handle went whenever the focus went to the other half or to the panel pulled over it; two apps side by
 * side went by focus). With no KakaoTalk window showing, the focused window decides, else the top one.
 *
 * The phone's own window that takes every touch (the Edge panel open over KakaoTalk full screen, the notification shade, a system
 * dialog) hides every window under it from the list: Android lists none beneath a window that is not touchable through (its
 * accessibility window list skips the rest of the screen under a modal window). 준의 녹화 2026-12-09 10:55: KakaoTalk full screen,
 * the panel pulled twice, the handle gone 0.2 s after it opened and back 0.4 s after it closed, as the list held only the
 * phone's windows and the active one (the panel) was asked. Then the screen is {@link Front#COVERED}: what was in front is
 * beneath it. Pure Java.
 */
public final class KakaoFront {
    private KakaoFront() {}
    /** A window smaller than this share of the screen is floating over the app beneath it. */
    public static final double SMALL = 0.35;
    /** The phone's own overlays that come over an app without being one (by package). */
    static final Pattern OVERLAY = Pattern.compile("(?i)^com\\.android\\.systemui$|cocktailbar|edgelighting|aircommand|smartcapture|screenwrite"
        + "|smartselect|screenshot|screenrecord|screencapture|^com\\.samsung\\.android\\.app\\.(?:taskedge|appsedge|sidebar|panel)");

    /** A window as the accessibility service lists it, top first: an application window or not, its app, focus and place. */
    public record Win(boolean app, String pkg, boolean focused, boolean pip, int left, int top, int right, int bottom) {
        long area() { return (long) Math.max(0, right - left) * Math.max(0, bottom - top); }
    }
    public enum Front {
        /** KakaoTalk is the app in front (maybe under the phone's overlays or a small window). */
        KAKAO,
        /** Another app is. */
        OTHER,
        /** An application window decides but its app could not be read (its root gone mid-change). */
        UNSURE,
        /** Only ones that pass, and no window of the phone's own either: ask the active window instead. */
        NONE,
        /**
         * No application window listed, only the phone's own (not application) windows: one of them takes every touch and
         * the app beneath, unlisted, is the one that was in front before it came.
         */
        COVERED
    }
    /**
     * The answer, with the window that decided it (its package, "" when unread), the first that passed above KakaoTalk, and the
     * other app's window beside KakaoTalk that held the focus (split screen) when KakaoTalk stayed.
     */
    public record Verdict(Front front, String pkg, Win over, Win beside) {
        public Verdict(Front front, String pkg, Win over) { this(front, pkg, over, null); }
    }
    /** At most this share of a window may be under other apps' windows above it for it still to be on the screen. */
    static final double HIDDEN = 2.0 / 3;

    /** Whether a window comes over the app beneath it rather than being one. KakaoTalk's own never does (its pop-up view counts). */
    public static boolean passes(Win w, long screen) {
        String pkg = w.pkg() == null ? "" : w.pkg();
        if (KakaoDeskCore.PKG.equals(pkg)) return false;
        if (w.pip()) return true;
        if (!pkg.isEmpty() && OVERLAY.matcher(pkg).find()) return true;
        return screen > 0 && w.area() < screen * SMALL;
    }

    public static Verdict of(List<Win> windows, int screenWidth, int screenHeight) {
        long screen = (long) Math.max(0, screenWidth) * Math.max(0, screenHeight);
        if (screen <= 0) for (Win w : windows) if (w.app()) screen = Math.max(screen, w.area());
        Win top = null, focused = null, over = null, kakao = null, unread = null;
        boolean anyApp = false;
        List<Win> above = new java.util.ArrayList<>();
        for (Win w : windows) {
            if (!w.app()) continue;
            anyApp = true;
            if (passes(w, screen)) { if (top == null && over == null) over = w; continue; }
            if (top == null) top = w;
            if (w.focused() && focused == null) focused = w;
            String pkg = w.pkg() == null ? "" : w.pkg();
            boolean shows = showing(w, above);
            if (shows && kakao == null && KakaoDeskCore.PKG.equals(pkg)) kakao = w;
            if (shows && unread == null && pkg.isEmpty()) unread = w;
            if (!KakaoDeskCore.PKG.equals(pkg)) above.add(w);
        }
        if (kakao != null) {
            Win beside = focused != null && focused != kakao && !KakaoDeskCore.PKG.equals(focused.pkg()) ? focused : null;
            return new Verdict(Front.KAKAO, KakaoDeskCore.PKG, over, beside);
        }
        // A window on the screen whose app could not be read (its root gone mid-change) may be KakaoTalk's.
        if (unread != null) return new Verdict(Front.UNSURE, "", over);
        Win decides = focused != null ? focused : top;
        if (decides == null) {
            if (anyApp) return new Verdict(Front.UNSURE, "", over);
            // The phone's own windows only: the one with the focus (the panel, the shade) covers the screen, else the first.
            Win cover = null;
            for (Win w : windows) if (!w.app() && (cover == null || w.focused() && !cover.focused())) cover = w;
            return cover == null ? new Verdict(Front.NONE, "", null) : new Verdict(Front.COVERED, cover.pkg() == null ? "" : cover.pkg(), cover);
        }
        String pkg = decides.pkg() == null ? "" : decides.pkg();
        if (pkg.isEmpty()) return new Verdict(Front.UNSURE, "", over);
        return new Verdict(KakaoDeskCore.PKG.equals(pkg) ? Front.KAKAO : Front.OTHER, pkg, over);
    }

    /**
     * Whether a window is on the screen under the other apps' windows above it (a window whose bounds are unknown: when none is
     * above it). Overlapping windows above may be counted twice: that only makes it hidden sooner.
     */
    static boolean showing(Win w, List<Win> above) {
        long area = w.area();
        if (area <= 0) return above.isEmpty();
        long hidden = 0;
        for (Win a : above) {
            long x = (long) Math.max(0, Math.min(w.right(), a.right()) - Math.max(w.left(), a.left()));
            long y = (long) Math.max(0, Math.min(w.bottom(), a.bottom()) - Math.max(w.top(), a.top()));
            hidden += x * y;
        }
        return hidden <= area * HIDDEN;
    }

    /** A package as the desk's own log may name it: the phone's and Google's by name, any other app only as "다른 앱". */
    public static String named(String pkg) {
        if (pkg == null || pkg.isBlank()) return "모르는 창";
        return pkg.matches("(?:android|com\\.android\\..+|com\\.samsung\\..+|com\\.sec\\..+|com\\.google\\.android\\..+|" + Pattern.quote(KakaoDeskCore.PKG) + ")")
            ? pkg : "다른 앱";
    }
}
