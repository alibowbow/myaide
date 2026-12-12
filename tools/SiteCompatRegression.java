package dev.jun.gyeot.core;

/** core/SiteCompat: which addresses load under the compatibility name, and which the AI leaves alone. */
public final class SiteCompatRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        for (String u : new String[] {"https://coupang.com", "https://www.coupang.com/", "https://m.coupang.com/nm/search?q=%EB%9D%BC%EB%A9%B4", "http://WWW.COUPANG.COM/vp/products/1", "https://login.coupang.com/login/login.pang"}) {
            check(SiteCompat.userAgent(u, false).equals(SiteCompat.CHROME_MOBILE), "Chrome on Android: " + u);
            check(SiteCompat.userAgent(u, true).equals(SiteCompat.CHROME_DESKTOP), "Chrome, desktop site: " + u);
            check(SiteCompat.humanOnly(u), "the AI leaves it to the user: " + u);
        }
        // Everything else sees the browser as it is: a name inside another host, a path, a query, another scheme.
        for (String u : new String[] {"https://www.google.com/search?q=coupang.com", "https://coupang.com.evil.example/", "https://notcoupang.com/", "https://example.com/coupang.com", "https://www.naver.com/", "https://coupangplay.com/", "about:blank", "", "intent://www.coupang.com/#Intent;end", "coupang.com"}) {
            check(SiteCompat.userAgent(u, false).isEmpty() && SiteCompat.userAgent(u, true).isEmpty(), "its own name: " + u);
            check(!SiteCompat.humanOnly(u), "the AI may work it: " + u);
        }
        check(SiteCompat.userAgent(null, false).isEmpty() && !SiteCompat.humanOnly(null), "null");
        check(SiteCompat.CHROME_MOBILE.contains("Mobile Safari") && !SiteCompat.CHROME_DESKTOP.contains("Mobile"), "mobile and desktop forms");
        check(SiteCompat.HUMAN_ONLY.contains("쿠팡") && SiteCompat.HUMAN_ONLY.contains("직접"), "the refusal says which site and what to do");
        System.out.println("SiteCompatRegression OK · " + checks + " checks");
    }
}
