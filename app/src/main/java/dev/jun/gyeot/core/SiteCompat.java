package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.Set;

/**
 * Sites that turn this browser away at the door for what it is (준: "우리 브라우저에서 왜 쿠팡 사용이 막히는거야?", "쿠팡은 다 막혀",
 * "시크릿도 막혀", "비로그인으로 쓸건데", "그냥 검색용이야"): Coupang's bot filter (Akamai: "요청하신 페이지의 사용권한이 없습니다",
 * Ref …) refused every page, a secret tab too, so it was not a cookie but the browser itself (a Firefox-family engine it does not
 * know). For 준's own browsing the tab says it is Chrome on Android on those hosts, as browsers do for sites that only know
 * Chrome (a compatibility user agent); every other site sees the browser as it is. The AI never works such a site
 * (humanOnly): Coupang's terms bar AI agents and bots without its written approval (from 2026-12-04), and an agent behind a
 * borrowed name would be the very thing they bar. Plain Java (tools/SiteCompatRegression).
 */
public final class SiteCompat {
    private SiteCompat() {}

    /** Chrome on Android as Chrome itself says it (the reduced form), and what it says with 데스크톱 사이트 on. */
    public static final String CHROME_MOBILE = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/155.0.0.0 Mobile Safari/537.36";
    public static final String CHROME_DESKTOP = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/155.0.0.0 Safari/537.36";
    /** Registrable domains that refuse this browser as it is. */
    private static final Set<String> CHROME_ONLY = Set.of("coupang.com");
    /** Why the AI does not work the site, said once in the user's words. */
    public static final String HUMAN_ONLY = "쿠팡은 승인받지 않은 AI 에이전트·봇의 접속을 약관으로 막아서 AI가 열거나 누르지 않아요. 쿠팡은 직접 봐 주세요. 다른 사이트의 일은 계속 맡길 수 있어요.";

    /** The user agent this address is loaded with ("" the browser's own). */
    public static String userAgent(String url, boolean desktop) {
        return listed(url) ? desktop ? CHROME_DESKTOP : CHROME_MOBILE : "";
    }
    /** A site the AI leaves to the user (it is reached under a compatibility name, and its terms bar agents). */
    public static boolean humanOnly(String url) { return listed(url); }

    private static boolean listed(String url) {
        String host = host(url);
        if (host.isEmpty()) return false;
        for (String site : CHROME_ONLY) if (host.equals(site) || host.endsWith("." + site)) return true;
        return false;
    }
    private static String host(String url) {
        if (url == null) return "";
        String u = url.strip();
        if (!u.regionMatches(true, 0, "http://", 0, 7) && !u.regionMatches(true, 0, "https://", 0, 8)) return "";
        try { String h = new java.net.URI(u).getHost(); return h == null ? "" : h.toLowerCase(Locale.ROOT); }
        catch (Exception invalid) { return ""; }
    }
}
