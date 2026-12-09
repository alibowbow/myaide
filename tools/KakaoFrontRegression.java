package dev.jun.gyeot.core;

import java.util.List;

/**
 * Whether KakaoTalk is in front for the 톡 작업대's handle (준: "톡버튼이 안 사라지게 해줘", "캡쳐하려고 하면 사라지고 우측 갤럭시폴드
 * 패널당기면 사라지고"). Windows are listed top first, as the accessibility service gives them; a fold's inner screen 1812×2176.
 */
public final class KakaoFrontRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static final int W = 1812, H = 2176;
    private static final String KAKAO = KakaoDeskCore.PKG;

    private static KakaoFront.Win app(String pkg, boolean focused, int l, int t, int r, int b) { return new KakaoFront.Win(true, pkg, focused, false, l, t, r, b); }
    private static KakaoFront.Win full(String pkg, boolean focused) { return app(pkg, focused, 0, 0, W, H); }
    private static KakaoFront.Win system(String pkg, boolean focused, int l, int t, int r, int b) { return new KakaoFront.Win(false, pkg, focused, false, l, t, r, b); }
    private static KakaoFront.Front front(KakaoFront.Win... windows) { return KakaoFront.of(List.of(windows), W, H).front(); }

    public static void main(String[] args) {
        // KakaoTalk alone, focused or only on top.
        check(front(full(KAKAO, true)) == KakaoFront.Front.KAKAO, "kakao focused");
        check(front(full(KAKAO, false)) == KakaoFront.Front.KAKAO, "kakao on top");

        // A screenshot's toolbar (Samsung's smart capture) listed as an application window, focused, over KakaoTalk.
        check(front(app("com.samsung.android.app.smartcapture", true, 0, 1900, W, 2176), full(KAKAO, false)) == KakaoFront.Front.KAKAO, "toolbar");
        // Its full-screen animation layer too: the package passes whatever its size.
        check(front(full("com.samsung.android.app.smartcapture", true), full(KAKAO, false)) == KakaoFront.Front.KAKAO, "capture layer");
        // The Edge panel pulled from the right: a full-screen touch catcher and the panel itself, focused.
        check(front(full("com.samsung.android.app.cocktailbarservice", true), app("com.samsung.android.app.cocktailbarservice", false, 1400, 300, W, 1800),
            full(KAKAO, false)) == KakaoFront.Front.KAKAO, "edge panel");
        // The S Pen's menu and screen write, the status bar's and the edge lighting.
        for (String p : List.of("com.samsung.android.service.aircommand", "com.samsung.android.app.screenwrite", "com.android.systemui",
                "com.samsung.android.edgelightingeffectunit", "com.samsung.android.app.taskedge"))
            check(front(full(p, true), full(KAKAO, false)) == KakaoFront.Front.KAKAO, p);
        // Another app's floating bubble or a small pop-up, focused: KakaoTalk is still the screen.
        check(front(app("com.facebook.orca", true, 1600, 400, 1780, 580), full(KAKAO, false)) == KakaoFront.Front.KAKAO, "bubble");
        check(front(app("com.example.memo", true, 200, 300, 1000, 1200), full(KAKAO, false)) == KakaoFront.Front.KAKAO, "small pop-up");
        // A video in picture-in-picture, however large.
        check(front(new KakaoFront.Win(true, "com.google.android.youtube", true, true, 0, 0, W, 1200), full(KAKAO, false)) == KakaoFront.Front.KAKAO, "pip");
        // A taskbar strip of the launcher at the bottom of the fold: small.
        check(front(app("com.sec.android.app.launcher", false, 0, 2040, W, H), full(KAKAO, true)) == KakaoFront.Front.KAKAO, "taskbar");
        // The keyboard and other non-application windows never decide.
        check(front(system("com.samsung.android.honeyboard", true, 0, 1300, W, H), full(KAKAO, false)) == KakaoFront.Front.KAKAO, "keyboard");

        // Another app on the screen hides it, as before.
        check(front(full("com.android.chrome", true), full(KAKAO, false)) == KakaoFront.Front.OTHER, "chrome over");
        check(front(full("com.sec.android.app.launcher", true)) == KakaoFront.Front.OTHER, "home");
        // The capture's editor is a full app of the phone's own package, not an overlay name: it hides it.
        check(front(full("com.samsung.android.app.photoeditor", true), full(KAKAO, false)) == KakaoFront.Front.OTHER, "editor");
        // Side by side: focus decides.
        check(front(app(KAKAO, false, 0, 0, 900, H), app("com.android.chrome", true, 912, 0, W, H)) == KakaoFront.Front.OTHER, "split other");
        check(front(app(KAKAO, true, 0, 0, 900, H), app("com.android.chrome", false, 912, 0, W, H)) == KakaoFront.Front.KAKAO, "split kakao");
        // Focus on an overlay in split view: the top real window decides.
        check(front(full("com.samsung.android.app.cocktailbarservice", true), app("com.android.chrome", false, 912, 0, W, H), app(KAKAO, false, 0, 0, 900, H))
            == KakaoFront.Front.OTHER, "split overlay");
        // KakaoTalk's own pop-up view, small and focused, over another app: KakaoTalk.
        check(front(app(KAKAO, true, 200, 300, 1000, 1200), full("com.android.chrome", false)) == KakaoFront.Front.KAKAO, "kakao pop-up");

        // A window whose app could not be read decides nothing for sure.
        check(front(full("", true), full(KAKAO, false)) == KakaoFront.Front.UNSURE, "unread");
        check(front(full("com.samsung.android.app.smartcapture", true)) == KakaoFront.Front.UNSURE, "only an overlay");
        check(front(system("com.android.systemui", true, 0, 0, W, H)) == KakaoFront.Front.NONE, "no app window");
        check(front() == KakaoFront.Front.NONE, "nothing");
        // With no screen size known, the largest window stands for it.
        check(KakaoFront.of(List.of(app("com.facebook.orca", true, 1600, 400, 1780, 580), full(KAKAO, false)), 0, 0).front() == KakaoFront.Front.KAKAO, "no size");

        // The first window that passed above KakaoTalk is told, and which decided.
        var v = KakaoFront.of(List.of(app("com.samsung.android.app.smartcapture", true, 0, 1900, W, H), full(KAKAO, false)), W, H);
        check(v.over() != null && v.over().pkg().equals("com.samsung.android.app.smartcapture") && v.pkg().equals(KAKAO), "over");
        check(KakaoFront.of(List.of(full(KAKAO, true)), W, H).over() == null, "none over");

        // The log names the phone's own packages, never another app's.
        check(KakaoFront.named("com.samsung.android.app.smartcapture").equals("com.samsung.android.app.smartcapture"), "named samsung");
        check(KakaoFront.named("com.android.systemui").equals("com.android.systemui"), "named android");
        check(KakaoFront.named("com.facebook.orca").equals("다른 앱"), "named other");
        check(KakaoFront.named("").equals("모르는 창"), "named blank");
        System.out.println("KakaoFrontRegression: " + checks + " checks passed");
    }
}
