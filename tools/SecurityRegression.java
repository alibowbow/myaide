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
        System.out.println("Phone security regression checks passed");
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
