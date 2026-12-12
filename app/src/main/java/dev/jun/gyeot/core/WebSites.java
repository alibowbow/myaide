package dev.jun.gyeot.core;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A website said by its name, opened as the site itself (2026-12-06 11:27 기록: "특이점이 온다 갤러리 들어가 줘" opened a web
 * search ("웹에서 찾았어요"), "접속해 줘" was ignored, "크롬에서 …" opened only Chrome, and "… 접속만 하지 말고 엔터 쳐서 들어가죠"
 * became a phone job 준 stopped). A name this knows is its address; any other is DuckDuckGo's first result for the name
 * ("\" before a query: its I'm Feeling Ducky, which goes straight to that page), with Korean results first. The browser
 * said with it ("크롬에서", "삼성 인터넷으로") opens it; else the phone's own.
 */
public final class WebSites {
    private WebSites() {}

    /** Sites by the names said for them (spaces and marks aside, lower case). */
    private static final Map<String, String> KNOWN = new LinkedHashMap<>();
    private static void known(String url, String... names) { for (String n : names) KNOWN.put(key(n), url); }
    static {
        known("https://gall.dcinside.com/mgallery/board/lists/?id=thesingularity", "특이점이 온다 갤러리", "특이점이 온다", "특이점 갤러리", "특갤", "특이점이 온다 마이너 갤러리");
        known("https://www.dcinside.com", "디시", "디시인사이드", "dc인사이드", "dcinside", "디씨", "디씨인사이드");
        known("https://bbs.ruliweb.com", "루리웹");
        known("https://www.fmkorea.com", "에펨코리아", "펨코", "fm코리아", "에프엠코리아");
        known("https://www.clien.net", "클리앙");
        known("https://theqoo.net", "더쿠");
        known("https://www.ppomppu.co.kr", "뽐뿌");
        known("https://www.bobaedream.co.kr", "보배드림", "보배");
        known("https://www.inven.co.kr", "인벤");
        known("https://pann.nate.com", "네이트판", "네이트 판");
        known("https://www.todayhumor.co.kr", "오늘의유머", "오유");
        known("https://mlbpark.donga.com", "엠팍", "엠엘비파크", "mlb파크");
        known("https://arca.live", "아카라이브", "아카 라이브");
        known("https://www.82cook.com", "82쿡", "팔이쿡");
        known("https://www.naver.com", "네이버");
        known("https://www.daum.net", "다음");
        known("https://www.google.com", "구글");
        known("https://m.youtube.com", "유튜브");
        known("https://namu.wiki", "나무위키");
        known("https://ko.wikipedia.org", "위키백과", "위키피디아");
        known("https://www.aitimes.com", "ai타임스", "에이아이타임스", "ai 타임즈", "에이아이 타임즈", "인공지능신문");
        known("https://www.coupang.com", "쿠팡");
        known("https://www.tradingview.com", "트레이딩뷰", "tradingview", "트뷰");
        known("https://x.com", "트위터", "엑스");
        known("https://github.com", "깃허브", "깃헙", "github");
    }
    static String key(String name) { return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·]+", ""); }

    /**
     * The address for a site's name: a known one (as said, or a long name misheard by a sound or two: "드립잼이 온다 갤러리" for
     * 특이점이 온다 갤러리, AppNames.far within 0.3, names of six letters or more only), else the first result for it (ducky).
     */
    public static String url(String name) {
        String known = known(name);
        return known.isEmpty() ? ducky(name) : known;
    }
    public static String exact(String name) { return KNOWN.getOrDefault(key(name), ""); }
    /** The known address for a name, "" when none. */
    public static String known(String name) {
        String k = key(name);
        if (k.isEmpty()) return "";
        String exact = KNOWN.get(k);
        if (exact != null) return exact;
        if (k.length() < 6) return "";
        String best = ""; double closest = 1;
        for (Map.Entry<String, String> e : KNOWN.entrySet()) {
            if (e.getKey().length() < 6) continue;
            double far = AppNames.far(k, e.getKey());
            if (far < closest) { closest = far; best = e.getValue(); }
        }
        return closest <= 0.3 ? best : "";
    }
    /** DuckDuckGo's first result for the name ("\" before it), Korean results first. */
    public static String ducky(String name) {
        String q = URLEncoder.encode("\\" + (name == null ? "" : name.strip()), StandardCharsets.UTF_8);
        return "https://duckduckgo.com/?q=" + q + "&kl=kr-kr";
    }
    /** Whether the address is the first-result search (not the site's own address). */
    public static boolean searched(String url) { return url != null && url.startsWith("https://duckduckgo.com/?q="); }

    /** A browser said by its name ("크롬", "삼성 인터넷", "웨일" …): its package; "" when the words name none. */
    public static String browser(String said) {
        String k = key(said);
        if (k.isEmpty()) return "";
        if (k.matches("(?:구글)?크롬|chrome")) return "com.android.chrome";
        if (k.matches("(?:삼성)?인터넷|삼성브라우저|samsunginternet")) return "com.sec.android.app.sbrowser";
        if (k.matches("(?:네이버)?웨일|whale")) return "com.naver.whale";
        if (k.matches("파이어폭스|firefox")) return "org.mozilla.firefox";
        if (k.matches("(?:마이크로소프트)?엣지|edge")) return "com.microsoft.emmx";
        if (k.matches("오페라|opera")) return "com.opera.browser";
        return "";
    }
    /** The said browser's name as shown ("Chrome", "삼성 인터넷"), "" for none. */
    public static String browserName(String pkg) {
        return switch (pkg == null ? "" : pkg) {
            case "com.android.chrome" -> "Chrome";
            case "com.sec.android.app.sbrowser" -> "삼성 인터넷";
            case "com.naver.whale" -> "웨일";
            case "org.mozilla.firefox" -> "Firefox";
            case "com.microsoft.emmx" -> "Edge";
            case "com.opera.browser" -> "Opera";
            default -> "";
        };
    }
}
