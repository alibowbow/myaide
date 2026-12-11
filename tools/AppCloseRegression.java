package dev.jun.gyeot.core;

/**
 * 앱 끄기 (core/AppClose; 준: "유튜브랑 유튜브뮤직을 구분 못하고", "유튜브가 파업창으로 띄워져있는걸 인식못해 종료도 못시켜"):
 * the app named told apart (유튜브 뮤직 is not 유튜브), only its own sound paused, its picture-in-picture window closed where it
 * floats, home only when it is in front, and what 퍼레 says after. Run by tools/build.py.
 */
public final class AppCloseRegression {
    private static int checks;
    private static final String YT = "com.google.android.youtube", YTM = "com.google.android.apps.youtube.music", MAP = "com.nhn.android.nmap";

    public static void main(String[] args) {
        names();
        pips();
        plans();
        said();
        System.out.println("AppCloseRegression: " + checks + " checks passed");
    }

    private static void names() {
        // The player by its own words, YouTube Music before YouTube.
        is(AppClose.player("유튜브 뮤직"), YTM, "유튜브 뮤직");
        is(AppClose.player("유튜브뮤직 앱"), YTM, "유튜브뮤직 앱");
        is(AppClose.player("YouTube Music"), YTM, "YouTube Music");
        is(AppClose.player("유튜브 음악"), YTM, "유튜브 음악");
        is(AppClose.player("유튜브"), YT, "유튜브");
        is(AppClose.player("유튜브 앱"), YT, "유튜브 앱");
        is(AppClose.player("YouTube"), YT, "YouTube");
        is(AppClose.player("멜론"), "com.iloen.melon", "멜론");
        // A longer name with a player's word inside is no player (the launcher's app then).
        is(AppClose.player("유튜브 스튜디오"), "", "유튜브 스튜디오");
        is(AppClose.player("유튜브 키즈"), "", "유튜브 키즈");
        is(AppClose.player("네이버 지도"), "", "네이버 지도");
        is(AppClose.player(""), "", "빈 이름");
        is(AppClose.player(null), "", "null");
        // The floating window itself, not an app.
        for (String w : new String[]{"팝업", "팝업창", "파업창", "유튜브 팝업", "유튜브 팝업창", "작은 창", "작은 화면", "미니 플레이어", "PIP", "pip 창", "화면 속 화면", "떠 있는 창", "영상 팝업"})
            yes(AppClose.meansPip(w), "작은 창: " + w);
        for (String w : new String[]{"유튜브", "유튜브 뮤직", "팝콘", "작은 아씨들", "카카오톡", ""})
            no(AppClose.meansPip(w), "작은 창 아님: " + w);
        // The menu's close button by its words.
        for (String w : new String[]{"닫기", "PIP 닫기", "Close", "close PIP", "Dismiss", "창 닫기", "종료", "화면 속 화면 닫기"})
            yes(AppClose.closeLabel(w), "닫기 버튼: " + w);
        for (String w : new String[]{"설정", "전체 화면", "재생", "닫기 전에 저장", "Close friends", "", "다음"})
            no(AppClose.closeLabel(w), "닫기 버튼 아님: " + w);
    }

    private static void pips() {
        // A window that tells its package: only that package.
        yes(AppClose.isIt(YT, "", YT, "YouTube"), "유튜브 창은 유튜브");
        no(AppClose.isIt(YT, "", YTM, "YouTube Music"), "유튜브 창은 유튜브 뮤직이 아님");
        no(AppClose.isIt(YTM, "", YT, "YouTube"), "유튜브 뮤직 창은 유튜브가 아님");
        // A window that tells only its title: the app's label.
        yes(AppClose.isIt("", "YouTube", YT, "YouTube"), "제목 YouTube");
        yes(AppClose.isIt("", "YouTube - 입춘", YT, "YouTube"), "제목이 이름으로 시작");
        no(AppClose.isIt("", "YouTube Music", YT, "Netflix"), "다른 이름");
        no(AppClose.isIt("", "", YT, "YouTube"), "아무것도 안 알려 주는 창은 이 앱이 아님");
        // No app named: any window.
        yes(AppClose.isIt(YT, "", "", ""), "이름 없으면 아무 창");
        yes(AppClose.isIt("", "", null, ""), "null 이름");
        // The drag to the ✕ at the bottom middle.
        float[] d = AppClose.dismissDrag(700, 1500, 1000, 1700, 1080, 2400);
        is(d[0], 850f, "끌기 시작 x"); is(d[1], 1600f, "끌기 시작 y");
        is(d[2], 540f, "끌기 끝 x"); yes(d[3] > 2000 && d[3] < 2200, "끌기 끝 y는 아래 ✕ (" + d[3] + ")");
    }

    private static void plans() {
        AppClose.Screen ytPip = new AppClose.Screen("com.sec.android.app.launcher", YT, "YouTube", true);
        AppClose.Screen ytmFront = new AppClose.Screen(YTM, null, null, true);
        AppClose.Screen ytmFrontYtPip = new AppClose.Screen(YTM, YT, "YouTube", true);
        AppClose.Screen mapFront = new AppClose.Screen(MAP, null, null, true);

        // 준's case: 유튜브 in a small window over the home screen, "유튜브 꺼 줘" → its window closed, its sound only, no home.
        plan(AppClose.plan("유튜브", YT, "YouTube", ytPip), YT, true, false, "유튜브 작은 창");
        // "유튜브 뮤직 꺼 줘" while 유튜브 floats and 유튜브 뮤직 is in front: 유튜브 뮤직's sound, home, the window stays.
        plan(AppClose.plan("유튜브 뮤직", YTM, "YouTube Music", ytmFrontYtPip), YTM, false, true, "유튜브 뮤직 앞, 유튜브 작은 창");
        // "유튜브 꺼 줘" while 유튜브 뮤직 is in front (and 유튜브 nowhere): only 유튜브's sound, no home (유튜브 뮤직 stays).
        plan(AppClose.plan("유튜브", YT, "YouTube", ytmFront), YT, false, false, "유튜브 뮤직 앞에서 유튜브 끄기");
        // "유튜브 꺼 줘" with 유튜브 in front: its sound and home.
        plan(AppClose.plan("유튜브", YT, "YouTube", new AppClose.Screen(YT, null, null, true)), YT, false, true, "유튜브 앞");
        // A small window that tells only its title.
        plan(AppClose.plan("유튜브", YT, "YouTube", new AppClose.Screen(MAP, "", "YouTube", true)), YT, true, false, "제목만 알려 주는 작은 창");
        // Another app's small window does not stop 네이버 지도's close: its sound, home.
        plan(AppClose.plan("네이버 지도", MAP, "네이버 지도", new AppClose.Screen(MAP, YT, "YouTube", true)), MAP, false, true, "지도 끄기, 유튜브 작은 창은 그대로");
        // No name, or "팝업 꺼 줘": the window on screen, whoever's it is.
        plan(AppClose.plan("", "", "", ytPip), YT, true, false, "이름 없이, 작은 창 있음");
        plan(AppClose.plan("팝업", "", "", ytPip), YT, true, false, "팝업 꺼 줘");
        plan(AppClose.plan("유튜브 팝업창", "", "", ytPip), YT, true, false, "유튜브 팝업창 꺼 줘");
        plan(AppClose.plan("파업창", "", "", new AppClose.Screen(MAP, "", "", true)), "", true, false, "아무것도 안 알려 주는 작은 창");
        // No name and no window: as before (what plays, home).
        // No app named and no small window: the app in front and its own sound only, never another's (2026-12-08 "다시 닫아줘."
        // after TradingView paused 유튜브 뮤직 playing behind it).
        plan(AppClose.plan("", "", "", mapFront), MAP, false, true, "이름 없음, 작은 창 없음: 앞의 앱");
        plan(AppClose.plan("팝업", "", "", mapFront), MAP, false, true, "팝업 꺼 줘, 작은 창 없음");
        plan(AppClose.plan("", "", "", AppClose.Screen.UNSEEN), null, false, true, "이름 없음, 화면을 못 읽음: 소리는 그대로");
        // An app not found: as before.
        plan(AppClose.plan("없는 앱", "", "", mapFront), MAP, false, true, "모르는 앱: 앞의 앱");
        // The screen unread (폰 조작 off): its sound, home (as before, but never another app's sound).
        plan(AppClose.plan("유튜브", YT, "YouTube", AppClose.Screen.UNSEEN), YT, false, true, "화면을 못 읽음");
        plan(AppClose.plan("유튜브", YT, "YouTube", null), YT, false, true, "화면 null");
    }

    private static void said() {
        AppClose.Plan pip = new AppClose.Plan(YT, true, false), sound = new AppClose.Plan(YT, false, false), home = new AppClose.Plan(YT, false, true);
        is(AppClose.said(pip, "유튜브", "", true), "유튜브 작은 창 닫았어.", "닫음");
        is(AppClose.said(pip, "", null, false), "작은 창 닫았어.", "이름 없이 닫음");
        is(AppClose.said(pip, "팝업", "", false), "작은 창 닫았어.", "팝업 닫음");
        is(AppClose.said(pip, "유튜브", "작은 창이 그대로예요", true), "유튜브 작은 창을 못 닫았어, 소리는 멈췄어. 창을 아래 ✕로 끌어 내리면 닫혀.", "못 닫음, 소리 멈춤");
        is(AppClose.said(pip, "유튜브", "접근성", false), "유튜브 작은 창을 못 닫았어. 창을 아래 ✕로 끌어 내리면 닫혀.", "못 닫음");
        is(AppClose.said(sound, "유튜브", null, true), "유튜브 소리 멈췄어. 화면에는 안 떠 있어.", "소리만 멈춤");
        is(AppClose.said(sound, "유튜브", null, false), "유튜브는 화면에 없고 소리도 안 나고 있어.", "아무것도 안 함 (는)");
        is(AppClose.said(sound, "유튜브 뮤직", null, false), "유튜브 뮤직은 화면에 없고 소리도 안 나고 있어.", "받침 있음 (은)");
        is(AppClose.said(sound, "Spotify", null, false), "Spotify는 화면에 없고 소리도 안 나고 있어.", "영문 (는)");
        is(AppClose.said(sound, "유튜브", null, null), "유튜브 소리는 못 멈췄어. 알림 접근을 켜 주면 그 앱 소리만 멈출 수 있어.", "알림 접근 없음: 안 난다고 하지 않음");
        is(AppClose.said(pip, "유튜브", "그대로", null), "유튜브 작은 창을 못 닫았어. 창을 아래 ✕로 끌어 내리면 닫혀.", "알림 접근 없음, 못 닫음");
        is(AppClose.said(pip, "유튜브", "", null), "유튜브 작은 창 닫았어.", "알림 접근 없음, 닫음");
        is(AppClose.said(home, "유튜브", null, true), "", "홈으로 갈 때는 두뇌의 말");
        is(AppClose.said(new AppClose.Plan("", false, true), "", null, false), "", "예전처럼");
        is(AppClose.eun("멜론"), "은", "멜론은"); is(AppClose.eun("유튜브"), "는", "유튜브는"); is(AppClose.eun(""), "는", "빈 말");
    }

    private static void plan(AppClose.Plan p, String pause, boolean pip, boolean home, String what) {
        is(p.pause(), pause, what + " · 소리"); is(p.pip(), pip, what + " · 작은 창"); is(p.home(), home, what + " · 홈");
    }
    private static void yes(boolean b, String what) { checks++; if (!b) throw new AssertionError(what); }
    private static void no(boolean b, String what) { yes(!b, what); }
    private static void is(Object got, Object want, String what) {
        checks++;
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(what + ": " + got + " ≠ " + want);
    }
}
