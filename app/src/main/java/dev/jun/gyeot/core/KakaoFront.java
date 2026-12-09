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
 * floating pop-up). Of the windows that are left, the focused one decides, else the top one; two apps side by side still go by
 * focus, as before. Pure Java.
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
        /** No application window at all, or only ones that pass: ask the active window instead. */
        NONE
    }
    /** The answer, with the window that decided it (its package, "" when unread) and the first that passed above KakaoTalk. */
    public record Verdict(Front front, String pkg, Win over) {}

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
        Win top = null, focused = null, over = null;
        boolean anyApp = false;
        for (Win w : windows) {
            if (!w.app()) continue;
            anyApp = true;
            if (passes(w, screen)) { if (top == null && over == null) over = w; continue; }
            if (top == null) top = w;
            if (w.focused() && focused == null) focused = w;
        }
        Win decides = focused != null ? focused : top;
        if (decides == null) return new Verdict(anyApp ? Front.UNSURE : Front.NONE, "", over);
        String pkg = decides.pkg() == null ? "" : decides.pkg();
        if (pkg.isEmpty()) return new Verdict(Front.UNSURE, "", over);
        return new Verdict(KakaoDeskCore.PKG.equals(pkg) ? Front.KAKAO : Front.OTHER, pkg, over);
    }

    /** A package as the desk's own log may name it: the phone's and Google's by name, any other app only as "다른 앱". */
    public static String named(String pkg) {
        if (pkg == null || pkg.isBlank()) return "모르는 창";
        return pkg.matches("(?:android|com\\.android\\..+|com\\.samsung\\..+|com\\.sec\\..+|com\\.google\\.android\\..+|" + Pattern.quote(KakaoDeskCore.PKG) + ")")
            ? pkg : "다른 앱";
    }
}
