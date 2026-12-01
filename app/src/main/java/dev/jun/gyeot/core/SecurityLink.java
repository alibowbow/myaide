package dev.jun.gyeot.core;

import java.net.IDN;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local URL checks. Never resolves or visits the destination. The official domains of the services a phishing link pretends to be
 * (exchanges, Korean portals, banks, card companies, carriers, couriers, the government's go.kr) are listed here, so a look-alike is
 * found without a network lookup. Only a sure look-alike is BLOCK (the AI browser and 퍼레's open_url refuse it); a brand name inside
 * another domain, a short link or a number address is REVIEW: named, still opened.
 */
public final class SecurityLink {
    private SecurityLink() {}
    public enum Verdict {
        INVALID("주소를 확인해 주세요"), BLOCK("오인 또는 사칭 의심"), REVIEW("열기 전 확인 필요"),
        OFFICIAL("공식 도메인 일치"), UNKNOWN("사칭 규칙 미일치");
        public final String title;
        Verdict(String title) { this.title=title; }
    }
    /**
     * kind: what decided it, for the smishing warning (core/Smishing): invalid, hidden (a user@ or %-encoded address), official,
     * lookalike, installer, short, ip, brand (a brand's name inside another domain), abroad (a brand's own name under another
     * country's ending: google.com.au), context (the words name a service the link is not), http, unknown.
     */
    public record Result(String host,String reason,String official,Verdict verdict,String kind) {
        public Result(String host,String reason,String official,Verdict verdict) { this(host,reason,official,verdict,verdict.name().toLowerCase(Locale.ROOT)); }
        public boolean block() { return verdict==Verdict.BLOCK; }
    }
    private static final Pattern URL = Pattern.compile("(?i)https?://[^\\s<>\"\\p{Cntrl}]+");

    /**
     * A service and its own domains. key: the word a look-alike borrows ("" for none: too short or too common to look for). strict:
     * any address with the key in it is a look-alike (the exchanges the app was first written for). names: how the service is
     * written in a message ("" when naming it is no claim, as "카카오톡으로 공유" is not). suffix: the domains are endings a whole
     * family of sites shares (go.kr), so the official site is the host's own name, not the ending.
     */
    private record Brand(String name, String key, boolean strict, String names, boolean suffix, List<String> domains) {
        Brand(String name, String key, boolean strict, String names, String... domains) { this(name, key, strict, names, false, List.of(domains)); }
    }
    private static final List<Brand> BRANDS = List.of(
        new Brand("TradingView", "tradingview", true, "트레이딩뷰|tradingview", "tradingview.com"),
        new Brand("업비트", "upbit", true, "업비트|upbit", "upbit.com"),
        new Brand("바이낸스", "binance", true, "바이낸스|binance", "binance.com"),
        new Brand("정부 기관", "", false, "정부24|국세청|홈택스|경찰청|검찰청|법원|행정안전부|국민신문고|우체국", true, List.of("go.kr", "gov.kr", "korea.kr")),
        new Brand("공공기관", "", false, "금융감독원|금감원|국민건강보험|건강보험공단|국민연금|한국인터넷진흥원", "fss.or.kr", "kisa.or.kr", "boho.or.kr", "nhis.or.kr", "nps.or.kr", "kftc.or.kr", "kofiu.go.kr"),
        new Brand("홈택스", "hometax", false, "", "hometax.go.kr"),
        new Brand("정부24", "gov24", false, "", "gov.kr"),
        new Brand("우체국", "epost", false, "", "epost.go.kr", "epostbank.go.kr", "koreapost.go.kr"),
        new Brand("네이버", "naver", false, "", "naver.com", "naver.net", "navercorp.com", "pstatic.net", "ncloud.com"),
        new Brand("카카오", "kakao", false, "", "kakao.com", "kakaocorp.com", "kakaobank.com", "kakaopay.com", "kakaomobility.com", "kakaogames.com", "kakaoenterprise.com",
            "kakaostyle.com", "kakaocdn.net", "daum.net", "daum.co.kr", "daumcdn.net"),
        new Brand("쿠팡", "coupang", false, "", "coupang.com", "coupang.net", "coupangeats.com", "coupangplay.com", "coupangcdn.com"),
        new Brand("토스", "toss", false, "", "toss.im", "tossbank.com", "tosspayments.com", "tossinvest.com", "tosssecurities.com"),
        new Brand("배달의민족", "baemin", false, "", "baemin.com", "woowahan.com"),
        new Brand("당근", "daangn", false, "", "daangn.com", "karrotmarket.com"),
        new Brand("삼성", "samsung", false, "", "samsung.com", "samsungsvc.co.kr", "samsungcard.com", "samsungfire.com", "samsunglife.com", "samsungpop.com", "samsungsds.com", "samsungdisplay.com"),
        new Brand("구글", "google", false, "", "google.com", "google.co.kr", "youtube.com", "youtu.be", "goo.gl", "gstatic.com", "googleusercontent.com", "android.com", "gmail.com",
            "google-analytics.com", "youtube-nocookie.com", "googleapis.com", "googlevideo.com", "ytimg.com", "ggpht.com", "googletagmanager.com", "googlesyndication.com",
            "googleadservices.com", "doubleclick.net", "withgoogle.com", "blogger.com", "blogspot.com"),
        new Brand("KB국민은행", "kbstar", false, "국민은행|kb\\s*국민|kb스타", "kbstar.com", "kbfg.com", "kbsec.com", "kbinsure.co.kr"),
        new Brand("KB국민카드", "kbcard", false, "국민카드|kb카드", "kbcard.com"),
        new Brand("신한", "shinhan", false, "신한", "shinhan.com", "shinhancard.com", "shinhansec.com", "shinhanlife.co.kr"),
        new Brand("우리은행", "wooribank", false, "우리은행", "wooribank.com", "woorifg.com"),
        new Brand("우리카드", "wooricard", false, "우리카드", "wooricard.com"),
        new Brand("하나은행", "hanabank", false, "하나은행", "hanabank.com", "hanafn.com", "kebhana.com"),
        new Brand("하나카드", "hanacard", false, "하나카드", "hanacard.co.kr"),
        new Brand("NH농협", "nonghyup", false, "농협", "nonghyup.com", "nhqv.com"),
        new Brand("IBK기업은행", "", false, "기업은행", "ibk.co.kr"),
        new Brand("케이뱅크", "kbanknow", false, "케이뱅크", "kbanknow.com"),
        new Brand("카카오뱅크", "kakaobank", false, "카카오뱅크", "kakaobank.com"),
        new Brand("토스뱅크", "tossbank", false, "토스뱅크", "tossbank.com"),
        new Brand("SC제일은행", "", false, "sc제일", "standardchartered.co.kr"),
        new Brand("새마을금고", "", false, "새마을금고", "kfcc.co.kr"),
        new Brand("신협", "", false, "신협", "cu.co.kr"),
        new Brand("수협", "", false, "수협", "suhyup-bank.com", "suhyup.co.kr"),
        new Brand("부산은행", "busanbank", false, "부산은행", "busanbank.co.kr"),
        new Brand("iM뱅크", "", false, "im뱅크|대구은행", "imbank.co.kr", "dgb.co.kr"),
        new Brand("씨티은행", "", false, "씨티은행", "citibank.co.kr"),
        new Brand("삼성카드", "samsungcard", false, "삼성카드", "samsungcard.com"),
        new Brand("현대카드", "hyundaicard", false, "현대카드", "hyundaicard.com"),
        new Brand("롯데카드", "lottecard", false, "롯데카드", "lottecard.co.kr"),
        new Brand("BC카드", "bccard", false, "bc카드|비씨카드", "bccard.com"),
        new Brand("SK텔레콤", "tworld", false, "sk텔레콤|skt|티월드", "sktelecom.com", "tworld.co.kr", "skt.com"),
        new Brand("KT", "", false, "", "kt.com"),
        new Brand("LG유플러스", "lguplus", false, "유플러스|lg u\\+", "lguplus.com", "uplus.co.kr"),
        new Brand("CJ대한통운", "cjlogistics", false, "cj\\s*대한통운|대한통운", "cjlogistics.com"),
        new Brand("한진택배", "hanjin", false, "한진택배", "hanjin.com", "hanjin.co.kr"),
        new Brand("롯데택배", "lotteglogis", false, "롯데택배|롯데글로벌", "lotteglogis.com"),
        new Brand("로젠택배", "ilogen", false, "로젠", "ilogen.com"),
        new Brand("경동택배", "kdexp", false, "경동택배", "kdexp.com"),
        new Brand("편의점택배", "", false, "", "cvsnet.co.kr", "cupost.co.kr"));
    /** Short links: anyone can make one point anywhere, so the official name of the shortener says nothing of where it goes. */
    private static final Set<String> SHORT = Set.of("bit.ly", "han.gl", "me2.do", "naver.me", "kko.to", "vo.la", "url.kr", "t.ly", "tinyurl.com", "is.gd", "v.gd",
        "buly.kr", "abit.ly", "c11.kr", "zrr.kr", "t2m.kr", "lrl.kr", "muz.so", "ouo.io", "cutt.ly", "rebrand.ly", "rb.gy", "shorturl.at", "s.id", "ow.ly", "buff.ly",
        "t.co", "tny.im", "gg.gg", "x.gd", "shrtco.de", "linktr.ee", "qrco.de", "short.gy", "tiny.cc", "hoy.kr", "di.do", "bitly.ws", "cutt.us", "gooo.kr");
    /** Two-label endings: the name a site registered is the label before them (kbstar.co.kr → kbstar, not co). */
    private static final Set<String> SECOND = Set.of("co.kr", "or.kr", "go.kr", "ne.kr", "re.kr", "pe.kr", "ac.kr", "ms.kr", "hs.kr", "es.kr", "sc.kr", "kg.kr", "mil.kr",
        "co.jp", "ne.jp", "or.jp", "com.cn", "net.cn", "org.cn", "co.uk", "org.uk", "com.au", "com.br", "com.tw", "com.hk", "com.sg", "co.in", "com.vn", "com.ph",
        "com.mx", "com.ar", "com.tr", "com.my", "com.sa", "com.eg", "com.pk", "com.ua", "com.pe", "com.co", "com.ng", "co.th", "co.id", "co.za", "co.nz", "co.il");
    /**
     * The words a phishing address adds to a service's name (kbstar-security, nid-naver, cjlogistics-kr, kakao-pay): with one of them,
     * or on a cheap ending (ODD), the name-plus-word is a sure look-alike (BLOCK). Without one (android-x86, naver-cafe-tips) it may be
     * any site about the service: named (REVIEW), still opened.
     */
    private static final Set<String> LURE = Set.of("login", "logon", "signin", "sign", "secure", "security", "safe", "safety", "verify", "verification", "auth", "cert",
        "account", "accounts", "id", "nid", "member", "members", "user", "my", "update", "event", "events", "gift", "giftcard", "reward", "rewards", "prize", "coupon",
        "point", "points", "refund", "help", "support", "service", "services", "center", "cs", "customer", "care", "kr", "korea", "official", "check", "confirm",
        "notice", "alert", "info", "mobile", "m", "app", "web", "online", "pay", "bank", "banking", "card", "wallet", "delivery", "post", "parcel", "track", "tracking",
        "fine", "tax", "gov", "now", "go", "open", "free");
    /** Endings cheap to register and common in phishing; a weak sign only, and only in a message (core/Smishing). */
    private static final Set<String> ODD = Set.of("xyz", "top", "icu", "click", "shop", "site", "online", "live", "vip", "cc", "cyou", "buzz", "sbs", "cfd", "bond",
        "monster", "rest", "lol", "quest", "mom", "work", "support", "help", "zip", "mov", "tk", "ml", "ga", "cf", "gq", "pw", "fun", "store", "space", "website", "club", "info", "su", "ru");
    /** The endings an address written without https:// may have; anything else after a dot (3.5km, report.pdf) is not an address. */
    private static final String TLDS = "com|net|org|kr|co\\.kr|or\\.kr|go\\.kr|ne\\.kr|re\\.kr|io|me|ly|gl|do|to|so|id|us|im|be|gy|at|de|jp|cn|uk|xyz|top|icu|click|shop|site|online|live|vip|cc|cyou|buzz|sbs|cfd|bond|monster|rest|lol|quest|mom|work|support|help|app|dev|link|info|biz|tk|ml|ga|cf|gq|pw|fun|store|space|website|club|ru|su|asia|xn--3e0b707e";
    /** Endings so short a word can end in one (ok.do, mr.so): an address with one of them is taken only with a path after it. */
    private static final Set<String> TERSE = Set.of("me", "ly", "gl", "do", "to", "so", "id", "us", "im", "be", "gy", "at", "de", "io", "cc", "ga", "cf", "ml", "tk", "gq", "pw", "su");
    private static final Pattern BARE = Pattern.compile("(?i)(?<![\\w@./:-])((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+(?:" + TLDS + "))(?![a-z0-9-])(/[!#-;=?-~&&[^<>\"]]*)?");

    public static String first(String input) {
        Matcher match = URL.matcher(input == null ? "" : input);
        return match.find() ? match.group().replaceAll("[)\\]}>.,]+$", "") : "";
    }
    /**
     * Every web address in a message, in order, at most five: those with https:// and those written without it ("han.gl/abc", "www.
     * epost-kr.top/q"), which get https:// in front. The Korean straight after one (han.gl/abc12바랍니다) is not part of it.
     */
    public static List<String> links(String text) {
        String s = text == null ? "" : text;
        List<String> out = new ArrayList<>();
        Matcher full = URL.matcher(s);
        StringBuilder rest = new StringBuilder(s);
        while (full.find() && out.size() < 5) {
            String url = trimAscii(full.group());
            if (!url.isEmpty()) out.add(url);
            for (int i = full.start(); i < full.end(); i++) rest.setCharAt(i, ' ');
        }
        Matcher bare = BARE.matcher(rest);
        while (bare.find() && out.size() < 5) {
            String host = bare.group(1), path = bare.group(2) == null ? "" : bare.group(2);
            String lower = host.toLowerCase(Locale.ROOT);
            if (path.isEmpty() && !lower.startsWith("www.") && TERSE.contains(lower.substring(lower.lastIndexOf('.') + 1))) continue;
            out.add(trimAscii("https://" + host + path));
        }
        return out;
    }
    /** An address cut where its ASCII ends (the message's Korean follows it without a space) and its closing punctuation dropped. */
    private static String trimAscii(String url) {
        int end = 0;
        while (end < url.length() && url.charAt(end) < 0x80) end++;
        return url.substring(0, end).replaceAll("[)\\]}>.,!'\"]+$", "");
    }

    /**
     * Why a web address is not opened on the user's behalf (퍼레's open_url, a page's tool), as the thing it is ("사칭이 의심되는
     * 주소(…)", "앱 설치 파일 링크"), or "" when it may be. Only the essential guards: a look-alike or hidden destination
     * (BLOCK) and an app installer. http is opened like https, as the AI browser opens it.
     */
    public static String openRefusal(String url) {
        Result r = inspect(url == null ? "" : url.strip(), "");
        if (r.verdict() == Verdict.INVALID) return "형식을 알 수 없는 주소";
        if (r.block()) return "사칭이 의심되는 주소(" + (r.host().isEmpty() ? "" : r.host() + ": ") + r.reason().replaceAll("[.。]$", "") + ")";
        try { if (PhoneRisk.installer(new URI(url.strip()).getPath())) return "앱 설치 파일 링크"; } catch (Exception unreadable) { return "형식을 알 수 없는 주소"; }
        return "";
    }
    public static Result inspect(String raw, String context) {
        try {
            URI uri = new URI(raw);
            boolean https = "https".equalsIgnoreCase(uri.getScheme());
            if ((!https && !"http".equalsIgnoreCase(uri.getScheme())) || uri.getRawAuthority() == null)
                return new Result("", "HTTP 또는 HTTPS 주소를 확인해 주세요.", "", Verdict.INVALID, "invalid");
            String authority = uri.getRawAuthority();
            if (authority.contains("@") || authority.contains("%"))
                return new Result(uri.getHost()==null?"":uri.getHost(), "실제 목적지를 오인할 수 있는 주소 표기예요.", "", Verdict.BLOCK, "hidden");
            String host = uri.getHost();
            if (host == null) {
                String ascii = IDN.toASCII(authority.replaceFirst(":[0-9]+$", ""), IDN.USE_STD3_ASCII_RULES);
                host = new URI("https://" + ascii).getHost();
            }
            if (host == null) throw new IllegalArgumentException();
            host = host.toLowerCase(Locale.ROOT).replaceFirst("\\.$", "");
            if (SHORT.contains(host.startsWith("www.") ? host.substring(4) : host))
                return new Result(host, "단축 주소예요. 누구나 만들 수 있어서 열기 전에는 최종 목적지를 알 수 없어요.", "", Verdict.REVIEW, "short");
            for (Brand brand : BRANDS) {
                String official = officialOf(brand, host);
                if (official.isEmpty()) continue;
                String reason = https ? (brand.strict() ? "" : brand.name() + " ") + "공식 도메인과 일치해요. 계정 정보나 결제 요청은 따로 확인하세요." : "암호화되지 않은 연결이에요.";
                return new Result(host, reason, official, https ? Verdict.OFFICIAL : Verdict.REVIEW, https ? "official" : "http");
            }
            for (Brand brand : BRANDS) {
                if (brand.strict() && host.contains(brand.key()))
                    return new Result(host, "금융 서비스 이름을 사용하지만 공식 도메인과 달라요.", brand.domains().get(0), Verdict.BLOCK, "lookalike");
            }
            Result abroad = abroad(host);
            if (abroad != null) return abroad;
            Result fake = lookalike(host);
            if (fake != null) return fake;
            if (PhoneRisk.installer(uri.getPath()))
                return new Result(host, "외부 앱 설치 파일 링크예요. 배포자와 서명을 확인하세요.", "", Verdict.REVIEW, "installer");
            if (ip(host))
                return new Result(host, "도메인 이름 없이 숫자(IP)로 된 주소예요. 정상 서비스는 이런 주소로 안내하지 않아요.", "", Verdict.REVIEW, "ip");
            for (Brand brand : BRANDS) {
                if (brand.strict() || brand.key().length() < 4) continue;
                String name = registered(host);
                boolean inside = brand.key().length() >= 5 ? host.contains(brand.key()) : name.startsWith(brand.key()) || List.of(host.split("[.-]")).contains(brand.key());
                if (inside)
                    return new Result(host, brand.name() + " 이름이 들어 있지만 " + brand.name() + " 공식 도메인이 아니에요(공식: " + brand.domains().get(0) + ").", brand.domains().get(0), Verdict.REVIEW, "brand");
            }
            String title = context == null ? "" : URL.matcher(context).replaceAll(" ").toLowerCase(Locale.ROOT);
            for (Brand brand : BRANDS) {
                if (brand.names().isEmpty() || !Pattern.compile(brand.names()).matcher(title).find()) continue;
                String why = brand.strict() ? "공유 문구의 금융 서비스와 도메인이 달라요. 공식 사이트에서 혜택을 확인하세요."
                    : "문구에 나온 " + brand.name() + "의 공식 도메인이 아니에요. 공식 사이트에서 직접 확인하세요.";
                return new Result(host, why, brand.suffix() ? "" : brand.domains().get(0), Verdict.REVIEW, "context");
            }
            return new Result(host, https ? "알려진 사칭 주소와 닮지 않았어요. 페이지 내용은 열어 봐야 알 수 있어요." : "암호화되지 않은 연결이에요.", "", https ? Verdict.UNKNOWN : Verdict.REVIEW, https ? "unknown" : "http");
        } catch (RuntimeException | java.net.URISyntaxException invalid) {
            return new Result("", "주소 형식을 확인할 수 없어요.", "", Verdict.INVALID, "invalid");
        }
    }
    /** The official site the host belongs to ("" when none): the brand's domain, or for go.kr the host's own name (police.go.kr). */
    private static String officialOf(Brand brand, String host) {
        for (String domain : brand.domains()) {
            if (!host.equals(domain) && !host.endsWith("." + domain)) continue;
            if (!brand.suffix()) return domain;
            String[] labels = host.split("\\.");
            int keep = domain.split("\\.").length + 1;
            return labels.length <= keep - 1 ? host : String.join(".", java.util.Arrays.copyOfRange(labels, Math.max(0, labels.length - keep), labels.length));
        }
        return "";
    }
    /**
     * A sure look-alike of a Korean service, or null: an official domain with more after it (naver.com.login.xyz, kbstar.com-secure),
     * go.kr written into a name (police-go-kr.com), the service's word as one part of the registered name (kbstar-security.com,
     * nid-naver.com), digits for its letters (nav3r.com) or foreign letters that look like Latin ones (kаkao with a Cyrillic а).
     */
    private static Result lookalike(String host) {
        String dotted = "." + host + ".";
        String name = registered(host);
        for (Brand brand : BRANDS) {
            if (brand.strict()) continue;
            for (String domain : brand.domains())
                if (Pattern.compile("[.\\-]" + Pattern.quote(domain) + "[.\\-]").matcher(dotted).find())
                    return fake(host, brand, brand.name() + " 공식 주소(" + domain + ") 뒤에 다른 주소를 붙인 가짜예요.");
        }
        List<String> parts = List.of(name.split("-"));
        boolean lure = oddEnding(host) || parts.stream().anyMatch(LURE::contains);
        for (int i = 0; i + 1 < parts.size(); i++)
            if ((parts.get(i).equals("go") || parts.get(i).equals("gov")) && parts.get(i + 1).equals("kr"))
                return fake(host, BRANDS.get(3), "정부 기관 주소(go.kr)를 흉내 낸 이름이에요.");
        String plain = homoglyphs(host);
        for (Brand brand : BRANDS) {
            if (brand.strict()) continue;
            if (!plain.equals(host)) for (String domain : brand.domains())
                if (plain.equals(domain) || plain.endsWith("." + domain)) return fake(host, brand, brand.name() + " 주소(" + domain + ")와 비슷해 보이는 다른 나라 글자로 만든 주소예요.");
            // An official site's own name with a word added (kakaopay-event, secure-shinhancard).
            if (parts.size() > 1 && !brand.suffix()) for (String domain : brand.domains()) {
                String own = registered(domain);
                if (own.length() < 5 || !parts.contains(own)) continue;
                String why = brand.name() + " 주소 이름(" + own + ")에 다른 말을 붙인 주소예요(공식: " + domain + ").";
                return lure ? fake(host, brand, why) : named(host, brand, why + " 그 서비스를 다루는 다른 사이트일 수 있어요.");
            }
            if (brand.key().length() < 4) continue;
            if (parts.size() > 1 && parts.contains(brand.key())) {
                String why = brand.name() + " 이름에 다른 말을 붙인 주소예요(" + brand.name() + " 공식: " + brand.domains().get(0) + ").";
                return lure ? fake(host, brand, why) : named(host, brand, why + " 그 서비스를 다루는 다른 사이트일 수 있어요.");
            }
            String digits = digitsToLetters(name);
            if (!name.contains(brand.key()) && (digits.equals(brand.key()) || digits.contains(brand.key()) && brand.key().length() >= 5))
                return fake(host, brand, brand.name() + " 이름의 글자를 숫자로 바꾼 주소예요.");
        }
        return null;
    }
    /**
     * A service's own name registered under another country's ending (google.com.au, samsung.com.cn, google.de): most often that
     * country's own site of the service, which this list does not hold. Named, not blocked; in a message it is no strong sign.
     */
    private static Result abroad(String host) {
        String name = registered(host);
        if (name.length() < 5) return null;
        for (Brand brand : BRANDS) {
            if (brand.strict() || brand.suffix()) continue;
            for (String domain : brand.domains()) {
                if (!registered(domain).equals(name)) continue;
                String ending = host.substring(host.lastIndexOf(name + ".") + name.length() + 1);
                // A Korean ending (kakaobank.kr) is not another country's site: it stays a brand name in another domain.
                if (!ending.matches("(?:[a-z]{2,3}\\.)?[a-z]{2}") || ending.endsWith("kr") || ending.equals(domain.substring(name.length() + 1))) continue;
                return new Result(host, brand.name() + " 이름의 다른 나라 주소예요(" + ending + "). 그 나라의 " + brand.name() + " 사이트일 수 있어요(공식: " + domain + ").",
                    domain, Verdict.REVIEW, "abroad");
            }
        }
        return null;
    }
    private static Result named(String host, Brand brand, String why) {
        return new Result(host, why, brand.suffix() ? "" : brand.domains().get(0), Verdict.REVIEW, "brand");
    }
    private static Result fake(String host, Brand brand, String why) {
        return new Result(host, why, brand.suffix() ? "" : brand.domains().get(0), Verdict.BLOCK, "lookalike");
    }
    /** The name a site registered: the label before its ending (kbstar-security in kbstar-security.co.kr). */
    static String registered(String host) {
        String[] labels = host.split("\\.");
        if (labels.length < 2) return host;
        String last2 = labels[labels.length - 2] + "." + labels[labels.length - 1];
        int at = SECOND.contains(last2) && labels.length >= 3 ? labels.length - 3 : labels.length - 2;
        return labels[at];
    }
    /** A host written with digits for letters (nav3r, k4kao), read as letters. */
    private static String digitsToLetters(String s) {
        return s.replace('0', 'o').replace('1', 'l').replace('3', 'e').replace('4', 'a').replace('5', 's').replace('7', 't').replace("rn", "m").replace("vv", "w");
    }
    /** A punycode host's letters, with the Cyrillic and Greek ones that look Latin made Latin ("" changes nothing). */
    private static String homoglyphs(String host) {
        if (!host.contains("xn--")) return host;
        String unicode;
        try { unicode = IDN.toUnicode(host); } catch (RuntimeException unreadable) { return host; }
        StringBuilder out = new StringBuilder();
        String from = "аеорсхуіјѕԁһкмтвοαυνιρκτ", to = "aeopcxyijsdhkmtboauvipkt";
        for (char c : unicode.toCharArray()) { int i = from.indexOf(c); out.append(i < 0 ? c : to.charAt(i)); }
        return out.toString();
    }
    static boolean ip(String host) {
        return host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || host.startsWith("[") || host.matches("[0-9a-f:]+:[0-9a-f:]*");
    }
    /** An ending cheap to register and common in phishing (xyz, top, click …). */
    public static boolean oddEnding(String host) {
        if (host == null || host.isEmpty()) return false;
        return ODD.contains(host.substring(host.lastIndexOf('.') + 1));
    }
}
