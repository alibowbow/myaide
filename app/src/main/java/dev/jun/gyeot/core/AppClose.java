package dev.jun.gyeot.core;

import java.util.Locale;

/**
 * Closing an app (close_app: 퍼레, 음성조작; 준: "유튜브랑 유튜브뮤직을 구분 못하고", "유튜브가 파업창으로 띄워져있는걸 인식못해
 * 종료도 못시켜"): before, close_app paused whatever played first (YouTube Music for "유튜브 꺼 줘") and pressed home, which leaves
 * a picture-in-picture window where it is. Now the app named is told apart (YouTube Music is not YouTube: its own words first),
 * only its own sound is paused (no key to another app), its picture-in-picture window is closed, and home is pressed only when
 * it is the app in front. No name: a picture-in-picture window on screen is what is closed; else what plays, and home, as before.
 */
public final class AppClose {
    private AppClose() {}

    /**
     * What is done. pause: "" the session playing (Android's pick), a package (that app's own session only, nothing to another),
     * null nothing. pip: its picture-in-picture window closed. home: the home screen after.
     */
    public record Plan(String pause, boolean pip, boolean home) {}
    /**
     * What the screen shows (폰 조작's reading): the app in front ("" unknown), a picture-in-picture window's app and title (null
     * none; "" an app it does not tell), and whether the screen can be read at all.
     */
    public record Screen(String front, String pipPkg, String pipTitle, boolean sees) {
        public static final Screen UNSEEN = new Screen("", null, null, false);
        public boolean pipShown() { return pipPkg != null || pipTitle != null; }
    }

    /**
     * The plan for a close: named the name said ("" none), pkg its app's package ("" not known), label its app's label (for a window
     * that tells only its title).
     */
    public static Plan plan(String named, String pkg, String label, Screen s) {
        if (s == null) s = Screen.UNSEEN;
        String n = named == null ? "" : named.strip();
        boolean any = n.isEmpty() || meansPip(n);
        if (any) return s.pipShown() ? new Plan(nz(s.pipPkg()), true, false) : front(s);
        if (pkg == null || pkg.isEmpty()) return front(s);
        if (s.pipShown() && isIt(s.pipPkg(), s.pipTitle(), pkg, label)) return new Plan(pkg, true, false);
        if (!s.sees()) return new Plan(pkg, false, true);
        return new Plan(pkg, false, pkg.equals(s.front()));
    }
    /**
     * No app named (or none known by the name): the app in front, its own sound only, and the home screen; with the screen unread,
     * no sound at all (2026-12-08 18:35 "다시 닫아줘." after TradingView was opened: the session playing, 유튜브 뮤직 on the LP
     * page, was paused; 준: "트레이딩뷰 열었다가 닫아줘 했는데 음악까지 꺼버림").
     */
    private static Plan front(Screen s) {
        String f = s.sees() ? nz(s.front()) : "";
        return new Plan(f.isEmpty() ? null : f, false, true);
    }
    /** Whether a picture-in-picture window (its package, else its title) is this app's. pkg "": any window. */
    public static boolean isIt(String pipPkg, String pipTitle, String pkg, String label) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pipPkg != null && !pipPkg.isEmpty()) return pipPkg.equals(pkg);
        String t = key(pipTitle), l = key(label);
        return !t.isEmpty() && !l.isEmpty() && (t.equals(l) || t.startsWith(l));
    }
    /** A name that means the small floating window itself ("팝업 꺼 줘", "작은 창 닫아 줘", "PIP 꺼"), not an app. */
    public static boolean meansPip(String named) {
        String k = key(named);
        return k.matches("(?:영상|동영상|유튜브)?(?:팝업|팝업창|파업창|작은창|작은화면|미니창|미니플레이어|플로팅창|플로팅|떠있는창|화면속화면|pip|pip창)(?:창|화면)?");
    }

    /**
     * The package of a player by the name said, with its own words first (core/NowPlaying.PLAYERS: 유튜브뮤직 before 유튜브), the
     * whole name only (a word inside a longer name is no player: "유튜브 스튜디오"); "" for none (the launcher's apps then).
     */
    public static String player(String named) {
        String k = key(named).replaceAll("(?:앱|어플)$", "");
        if (k.isEmpty()) return "";
        for (String[] p : NowPlaying.PLAYERS) for (int i = 1; i < p.length; i++) if (k.equals(p[i])) return p[0];
        return "";
    }

    /** A button of the phone's picture-in-picture menu that closes it, by its words (its text or what it tells TalkBack). */
    public static boolean closeLabel(String words) {
        String k = key(words);
        return k.matches("(?:pip)?(?:닫기|창닫기|close|closepip|dismiss|dismisspip|종료|화면속화면닫기|pip닫기)");
    }
    /**
     * Where a picture-in-picture window is dragged to be closed: from its middle to the phone's close target at the bottom middle
     * of the screen (Android shows an ✕ there while it is dragged; about 100 dp above the bottom). {fromX, fromY, toX, toY}.
     */
    public static float[] dismissDrag(int left, int top, int right, int bottom, int width, int height) {
        return new float[]{(left + right) / 2f, (top + bottom) / 2f, width / 2f, height * 0.88f};
    }

    /**
     * What 퍼레 says after a close (Korean, as 퍼레 talks), "" when the brain's own "끌게!" says it. paused: its sound was told to
     * pause, false it was not playing, null it could not be seen (no notification access: never "소리도 안 나고 있어").
     */
    public static String said(Plan p, String name, String pipWhy, Boolean paused) {
        String app = name == null || name.isBlank() || meansPip(name) ? "" : name.strip();
        boolean stopped = Boolean.TRUE.equals(paused);
        if (p.pip()) {
            if (pipWhy == null || pipWhy.isEmpty()) return (app.isEmpty() ? "작은 창" : app + " 작은 창") + " 닫았어.";
            return (app.isEmpty() ? "작은 창" : app + " 작은 창") + "을 못 닫았어" + (stopped ? ", 소리는 멈췄어" : "") + ". 창을 아래 ✕로 끌어 내리면 닫혀.";
        }
        if (p.pause() != null && !p.pause().isEmpty() && !p.home()) {
            if (app.isEmpty()) return "";
            if (paused == null) return app + " 소리는 못 멈췄어. 알림 접근을 켜 주면 그 앱 소리만 멈출 수 있어.";
            return stopped ? app + " 소리 멈췄어. 화면에는 안 떠 있어." : app + eun(app) + " 화면에 없고 소리도 안 나고 있어.";
        }
        return "";
    }
    /** 은 or 는 after a word (its last Hangul syllable; a Latin or other end reads 는). */
    static String eun(String word) {
        String w = word == null ? "" : word.strip();
        char c = w.isEmpty() ? 'a' : w.charAt(w.length() - 1);
        return c >= 0xAC00 && c <= 0xD7A3 && (c - 0xAC00) % 28 != 0 ? "은" : "는";
    }

    private static String nz(String s) { return s == null ? "" : s; }
    static String key(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·]", ""); }
}
