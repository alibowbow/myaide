package dev.jun.gyeot.core;

import java.util.List;
import java.util.Set;

public final class SecurityRegression {
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        var shared = "트레이딩뷰 할인 https://promo.example/discount";
        var caution = SecurityLink.inspect(SecurityLink.first(shared), shared);
        check(caution.official().equals("tradingview.com") && !caution.block(), "shared brand mismatch");
        check(SecurityLink.inspect("https://tradingview.com.deal.example","").block(), "brand boundary");
        check(SecurityLink.inspect("https://upbit.com@offer.example","").block(), "userinfo");
        check(!SecurityLink.inspect("https://kr.tradingview.com/","").block(), "official subdomain");
        check(SecurityLink.inspect("https://kr.tradingview.com/","").official().equals("tradingview.com"), "official origin");
        check(SecurityLink.inspect("https://upbit.com","TradingView").official().equals("upbit.com"), "origin beats title");
        check(SecurityLink.inspect("https://example.org/app.APK?code=x","").reason().contains("설치 파일"), "APK extension");
        check(SecurityLink.inspect("http://example.net/","").reason().contains("암호화"), "HTTP");
        check(SecurityLink.first("a https://example.net/b). c").equals("https://example.net/b"), "shared punctuation");
        check(SecurityLink.inspect("https://예시.한국/","").host().startsWith("xn--"), "international domain");
        check(!SecurityLink.inspect(null,"").block(), "empty Gecko target");
        var store = new PhoneRisk.App("org.example","앱",false,"com.android.vending",true,false,false,true,Set.of(),false);
        var unknown = new PhoneRisk.App("org.unknown","출처 미확인",false,"",false,false,false,false,Set.of(),false);
        var findings = PhoneRisk.apps(List.of(store,unknown),false);
        check(findings.stream().anyMatch(f->f.level()==PhoneRisk.Level.CAUTION && f.action().equals("app:org.example")), "store app notification access");
        check(findings.stream().noneMatch(f->f.level()==PhoneRisk.Level.DANGER), "unknown installer is not evidence of malware");
        var ordinary = new PhoneRisk.App("org.ordinary","앱",false,"com.android.vending",true,false,false,false,Set.of(),false);
        var external = new PhoneRisk.App("org.external","앱",false,"com.example.installer",true,true,false,false,Set.of(),false);
        check(PhoneRisk.assess(ordinary).level()==PhoneRisk.Level.OK, "known source without observed signals");
        check(PhoneRisk.assess(unknown).level()==PhoneRisk.Level.INFO, "unknown source stays explicit");
        check(PhoneRisk.assess(store).level()==PhoneRisk.Level.CAUTION && PhoneRisk.assess(store).detail().contains("알림"), "explain sensitive power");
        check(PhoneRisk.assess(external).level()==PhoneRisk.Level.DANGER, "external installation with enabled accessibility");
        var device = new PhoneRisk.Device(true,"",0,false,false,false,-1,"");
        check(PhoneRisk.device(device).stream().anyMatch(f->f.level()==PhoneRisk.Level.INFO && f.action().contains("DEVELOPMENT_SETTINGS")), "ADB unavailable");
        bankingApps();
        links();
        koreanDomains();
        sharedLinks();
        System.out.println("Phone security regression checks passed");
    }

    private static void sharedLinks() {
        String x = "https://x.com/example/status/123/video/1";
        var found = SharedWebLinks.from("링크 · " + x + "\n" + x + "\nhttps://example.org/?one=2&two=3");
        check(found.size() == 2, "duplicate shared links are one choice");
        check(found.get(0).canOpen() && found.get(0).url().equals(x) && found.get(0).host().equals("x.com"), "exact X URL including the video path");
        check(found.get(1).url().equals("https://example.org/?one=2&two=3"), "query remains intact");
        check(SharedWebLinks.from("다른 앱으로 열기").isEmpty(), "plain chat is not a link");
        check(SharedWebLinks.from("file:///tmp/a").isEmpty(), "non-web scheme stays nonlaunchable");
        check(SharedWebLinks.from("https://upbit.com@offer.example").stream().noneMatch(SharedWebLinks.Link::canOpen), "misleading authority not launchable");
        check(SharedWebLinks.from("https://example.org/app.apk").stream().noneMatch(SharedWebLinks.Link::canOpen), "installer downloads not launchable");
        check(!SharedWebLinks.from("https://t.co/abc").get(0).warning().isEmpty(), "short-link caution is visible");
        check(SharedWebLinks.from("HTTPS://example.org/path.").get(0).url().equals("https://example.org/path"), "scheme and pasted punctuation normalized");
    }

    /**
     * The Korean services a smishing text pretends to be (휴대폰 보안 · 문자 사기 경고): their own domains are official, a look-alike
     * is blocked, a short link or a number address is opened but named. Nothing is looked up on the network. A real site that only
     * shares letters with a brand (kbs.co.kr, a tistory blog about Naver) is never blocked: the AI browser and 퍼레's open_url use
     * the same verdict.
     */
    private static void koreanDomains() {
        for (String official : new String[]{"https://m.naver.com/", "https://nid.naver.com/login", "https://www.kbstar.com/", "https://www.coupang.com/vp/products/1",
                "https://toss.im/x", "https://www.gov.kr/", "https://www.police.go.kr/", "https://www.epost.go.kr/", "https://www.hometax.go.kr/", "https://www.cjlogistics.com/ko/tool/parcel/tracking",
                "https://www.shinhancard.com/", "https://www.samsungcard.com/", "https://www.tworld.co.kr/", "https://www.lguplus.com/", "https://www.kt.com/", "https://www.daum.net/",
                "https://news.kakao.com/", "https://www.kakaobank.com/", "https://www.wooribank.com/", "https://www.hanabank.com/", "https://banking.nonghyup.com/", "https://www.ibk.co.kr/",
                "https://www.fss.or.kr/", "https://www.nhis.or.kr/", "https://www.samsung.com/sec/", "https://youtu.be/abc", "https://photos.app.goo.gl/x"}) {
            var r = SecurityLink.inspect(official, "");
            check(r.verdict() == SecurityLink.Verdict.OFFICIAL, "official: " + official + " → " + r.verdict() + " " + r.reason());
        }
        check(SecurityLink.inspect("https://www.police.go.kr/", "").official().equals("police.go.kr"), "a government site opens as itself, not go.kr");
        for (String fake : new String[]{"https://naver.com.login-secure.xyz/", "https://nid.naver.com.check.top/", "https://kbstar-security.com/", "https://nid-naver.com/",
                "https://coupang-cs.shop/", "https://police-go-kr.com/fine", "https://www.police.go.kr.check.top/", "https://nav3r.com/", "https://epost-kr.top/q",
                "https://kakao-pay.site/", "https://secure-shinhancard.com/", "https://cjlogistics-kr.com/", "https://www.k4kaobank.com/", "https://xn--kkao-53d.com/", "https://www.xn--nver-53d.com/"}) {
            var r = SecurityLink.inspect(fake, "");
            check(r.block(), "look-alike blocked: " + fake + " → " + r.verdict() + " " + r.reason());
            check(!SecurityLink.openRefusal(fake).isEmpty(), "퍼레 does not open a look-alike: " + fake);
        }
        var named = SecurityLink.inspect("https://naverpay-event.click/", "");
        check(named.verdict() == SecurityLink.Verdict.REVIEW && named.reason().contains("네이버"), "a brand name in another domain is named, not blocked: " + named.reason());
        for (String shortLink : new String[]{"https://bit.ly/3abc", "https://han.gl/abc12", "https://me2.do/xYz", "https://naver.me/abc", "https://kko.to/a1"}) {
            var r = SecurityLink.inspect(shortLink, "");
            check(r.verdict() == SecurityLink.Verdict.REVIEW && r.reason().contains("단축"), "short link named: " + shortLink + " → " + r.reason());
            check(SecurityLink.openRefusal(shortLink).isEmpty(), "a short link still opens: " + shortLink);
        }
        var ip = SecurityLink.inspect("http://123.45.67.8/bugo", "");
        check(ip.verdict() == SecurityLink.Verdict.REVIEW && ip.reason().contains("IP"), "a number address is named: " + ip.reason());
        for (String real : new String[]{"https://www.kbs.co.kr/", "https://naver-blog-tips.tistory.com/1", "https://kakao.github.io/", "https://zoom.us/j/1", "https://saver.co.kr/",
                "https://www.never.com/", "https://www.tossup.com/", "https://www.hanjinbooks.com/", "https://www.kt.co.jp/"}) {
            check(!SecurityLink.inspect(real, "").block(), "a real site is not blocked: " + real + " → " + SecurityLink.inspect(real, "").reason());
            check(SecurityLink.openRefusal(real).isEmpty(), "퍼레 opens a real site: " + real);
        }
        // Real sites the look-alike rules must not refuse (검토: a Google Maps link from Australia was refused as phishing): a brand's own
        // name under another country's ending, the brand's own hyphenated domains, a project named after a platform. Opened, at most named.
        for (String real : new String[]{"https://www.google.com.au/maps/place/x", "https://www.google.com.br/", "https://www.google.com.tw/search?q=x", "https://www.samsung.com.cn/",
                "https://www.google.de/", "https://www.google.co.jp/", "https://www.google.com.mx/", "https://www.google-analytics.com/", "https://www.youtube-nocookie.com/embed/x",
                "https://android-x86.org/", "https://www.samsung.co.uk/", "https://naver-cafe-tips.com/"}) {
            var r = SecurityLink.inspect(real, "");
            check(!r.block(), "a real site is not blocked: " + real + " → " + r.reason());
            check(SecurityLink.openRefusal(real).isEmpty(), "퍼레 and the AI browser open a real site: " + real + " → " + SecurityLink.openRefusal(real));
        }
        check(SecurityLink.inspect("https://www.google-analytics.com/", "").verdict() == SecurityLink.Verdict.OFFICIAL, "Google's own hyphenated domain is official");
        // … while the same shapes with a phishing word or a cheap ending stay blocked.
        for (String fake : new String[]{"https://www.google.com.au.verify-login.com/", "https://samsung-account.com/", "https://google-login.site/", "https://kbstar-event.com/",
                "https://naver.com.kr/"}) {
            var r = SecurityLink.inspect(fake, "");
            check(r.block(), "still blocked: " + fake + " → " + r.verdict() + " " + r.reason());
        }
        check(SecurityLink.inspect("https://event.example/", "신한카드 결제 취소 https://event.example/").verdict() == SecurityLink.Verdict.REVIEW, "a card company named in the words, another domain in the link");
        check(SecurityLink.inspect("https://youtu.be/abc", "카카오톡으로 공유 https://youtu.be/abc").verdict() == SecurityLink.Verdict.OFFICIAL, "sharing from KakaoTalk is not a Kakao claim");
        check(SecurityLink.inspect("https://www.example.org/", "카카오톡으로 공유 https://www.example.org/").verdict() == SecurityLink.Verdict.UNKNOWN, "a portal named in a share is not a claim");
        // Addresses written without https:// (most smishing texts): found, the Korean around them left out; numbers and file names are not addresses.
        check(SecurityLink.links("고객님 주소 확인 바랍니다 han.gl/abc12바랍니다").equals(java.util.List.of("https://han.gl/abc12")), "a bare short link: " + SecurityLink.links("고객님 주소 확인 바랍니다 han.gl/abc12바랍니다"));
        check(SecurityLink.links("확인: www.epost-kr.top/q?n=1 에서").equals(java.util.List.of("https://www.epost-kr.top/q?n=1")), "a bare www address");
        check(SecurityLink.links("네이버 naver.com에서 봐").equals(java.util.List.of("https://naver.com")), "a bare domain before Korean");
        check(SecurityLink.links("a https://example.net/b). c").equals(java.util.List.of("https://example.net/b")), "a full address once");
        for (String none : new String[]{"오늘 3.5km 걸었어", "가격 1,000.00원", "report.pdf 보냈어", "엄마 나 폰 고장", "v2.1.3 업데이트", "11.30. 14:02 승인"})
            check(SecurityLink.links(none).isEmpty(), "no address in: " + none + " → " + SecurityLink.links(none));
    }

    /**
     * Banking, card, securities, pay and crypto apps by their own packages and names (AutomationGate.bankingApp), never a word
     * inside one: "securit" hit Samsung's security apps, "kyobo" 교보문고, "토스" 토스트, "키움" child-care apps, "카드$" flash-card
     * and photo-card apps, any package with "pay" in it a payroll or a paywall reader.
     */
    private static void bankingApps() {
        for (String app : new String[]{"com.kbstar.kbbank", "com.kbstar.liivbank", "viva.republica.toss", "com.kakaobank.channel", "com.shinhan.sbanking", "com.wooribank.smart.npib",
                "nh.smart.banking", "com.ibk.neobanking", "com.kbankwith.smartbank", "com.dunamu.exchange.upbit", "com.btckorea.bithumb", "com.kiwoom.heromts", "com.miraeasset.trade",
                "com.samsungpop.android.mpop", "com.kakaopay.app", "com.naverfin.payapp", "com.shcard.smartpay", "com.hyundaicard.appcard", "kr.co.samsungcard.mpocket",
                "com.samsung.android.spay", "com.google.android.apps.walletnfcrel", "com.paypal.android.p2pmobile", "com.binance.dev", "com.coinbase.android",
                "KB국민은행", "국민은행 앱", "KB스타뱅킹", "토스", "토스뱅크", "카카오뱅크", "케이뱅크", "신한 SOL뱅크", "우리WON뱅킹", "하나원큐", "NH스마트뱅킹", "i-ONE Bank", "MG더뱅킹",
                "SBI저축은행", "키움증권", "영웅문S#", "한국투자증권", "하나증권", "업비트", "빗썸", "카카오페이", "네이버페이", "삼성 월렛", "Samsung Wallet", "Google Wallet", "페이북",
                "신한카드", "현대카드", "PayPal", "Coinbase"})
            check(AutomationGate.bankingApp(app), "a money app: " + app);
        for (String app : new String[]{"com.samsung.android.securitylogagent", "com.samsung.knox.securefolder", "com.sec.android.app.securitysettings", "kr.co.kyobobook.mobile",
                "com.example.flashcard", "kr.example.photocard", "com.example.repaymentcalc", "com.example.paywallreader", "com.example.replay", "com.kakao.talk",
                "교보문고", "토스트", "토스트 굽기", "아이키움", "키움센터", "포토카드", "플래시카드", "Anki 플래시카드", "보안 폴더", "Secure Folder", "삼성 보안", "은행나무 도감", "카카오톡",
                "쿠팡", "배민"})
            check(!AutomationGate.bankingApp(app), "no money app: " + app);
    }

    /** 퍼레's open_url and a page's: http opens like https (the AI browser opens both); a look-alike or an installer link does not. */
    private static void links() {
        check(SecurityLink.openRefusal("http://example.net/notice").isEmpty(), "an http page opens");
        check(SecurityLink.openRefusal("https://www.naver.com/").isEmpty(), "an https page opens");
        check(SecurityLink.openRefusal("https://upbit.com.offer.example/").contains("사칭"), "a look-alike is refused, saying so");
        check(SecurityLink.openRefusal("https://upbit.com@offer.example/").contains("사칭"), "a hidden destination is refused");
        check(SecurityLink.openRefusal("https://example.org/app.apk").contains("설치 파일"), "an installer link is refused");
    }
}
