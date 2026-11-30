package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 문자 사기 경고: whether a text or a messenger message that just came (its notification's sender and words) looks like smishing,
 * and why, decided on the phone from the words and the link alone (SecurityLink: no address is looked up or opened, nothing is
 * kept or sent). A warning needs a link that is not the service's own (or, for 가족 사칭, a broken phone with a request for an ID,
 * money or an app); a courier's real notice with its own domain, a friend's YouTube link or a plain message is never warned.
 */
public final class Smishing {
    private Smishing() {}
    /** NONE: nothing to say. CAUTION: 주의 (one sign). SUSPECT: 사기 의심. */
    public enum Level {
        NONE(""), CAUTION("사기 주의"), SUSPECT("사기 의심");
        public final String word;
        Level(String word) { this.word = word; }
    }
    /** kind: the lure (택배, 경조사, 공공기관, 카드 결제, 지원금, 계정 보안, 당첨, 가족 사칭) or "" when only the link is wrong. link: the one to check. */
    public record Result(Level level, String kind, List<String> reasons, String link) {
        public boolean warn() { return level != Level.NONE; }
        /** The reasons in one line, the first two. */
        public String why() { return String.join(" · ", reasons.subList(0, Math.min(2, reasons.size()))); }
    }
    static final Result NONE = new Result(Level.NONE, "", List.of(), "");

    private static final Pattern SMS_APP = Pattern.compile("(?i)messaging|\\bmms\\b|android\\.mms|^메시지$|^문자|messages$");
    /** The texting app (Samsung 메시지, Google 메시지): a message from anyone with the number. */
    public static boolean sms(String pkg, String label) { return SMS_APP.matcher(pkg == null ? "" : pkg).find() || SMS_APP.matcher(label == null ? "" : label.strip()).find(); }
    /** The apps whose messages are checked: texting and the messengers (카카오톡, 텔레그램, WhatsApp, LINE …). */
    public static boolean watched(String pkg, String label) { return sms(pkg, label) || NoticeActions.messenger(pkg, label); }

    private record Lure(String kind, Pattern words, String why) {}
    private static Pattern p(String regex) { return Pattern.compile(regex); }
    /** Matched on the words with the links, spaces and the fillers smishing puts between letters taken out (택 배, 과.태.료). */
    private static final List<Lure> LURES = List.of(
        // What a smishing text asks (the address is wrong, it came back, customs is unpaid), not what every delivery update says
        // (배송 중, 부재 시 보관, 배송지 변경은 …, 배송조회는 … 확인하세요, 통관 진행 중: 검토, each was '사기 의심').
        new Lure("택배", p("(?:택배|배송|운송장|송장|소포|우체국|등기|물품|화물|대한통운|한진|롯데택배|로젠).{0,24}(?:주소(?:지)?(?:불명|오류|불일치|수정|확인|재확인|정정)|도로명|반송|미배달|재배송)"
                + "|(?:주소|도로명).{0,8}(?:불명|오류|불일치|수정|변경요청)|미배달|관세.{0,4}(?:미납|납부|체납)|통관.{0,6}(?:미납|보류|오류|불일치)"),
            "택배 주소 확인을 핑계로 링크를 누르게 하는 문자 사기와 비슷해요"),
        new Lure("경조사", p("청첩장|모바일초대장|결혼식초대|웨딩초대|부고|부음|별세|소천|장례식|발인|돌잔치"),
            "청첩장·부고를 핑계로 링크를 누르게 하는 사기와 비슷해요"),
        new Lure("공공기관", p("과태료|범칙금|벌점|교통법규|신호위반|속도위반|주정차위반|검찰|지검|수사관|경찰청|경찰서|출석요구|사건번호|고소장|소환장|압류|체납|건강검진결과|건강보험공단|국민연금|쓰레기무단투기|민원신고"),
            "경찰·검찰·과태료 같은 공공기관을 사칭하는 문자와 비슷해요"),
        // "본인이 아니면 …" is the smishing ask; a store's "취소요청은 …", "고객센터" and 해외직구 are ordinary order texts.
        new Lure("카드 결제", p("(?:승인|결제|출금|이체|구매|주문).{0,30}(?:본인아님|본인이아닐|본인아닐|아닐경우|아닐시|아니면|이의제기|명의도용)|해외(?:승인|결제)"),
            "결제 승인을 핑계로 취소 링크를 누르게 하는 사기와 비슷해요"),
        new Lure("지원금", p("지원금|재난지원|민생회복|소상공인|정부지원|긴급생활|환급금|환급대상|근로장려금|자녀장려금|대출(?:승인|가능|한도|안내)|저금리|대환|무담보"),
            "지원금·대출을 미끼로 한 문자와 비슷해요"),
        new Lure("계정 보안", p("해외로그인|해외에서로그인|비정상(?:로그인|접속)|계정(?:정지|잠금|도용|보호|차단)|로그인(?:시도|차단)|본인인증|인증(?:필요|만료)|보안(?:업데이트|점검|강화|프로그램)|개인정보(?:유출|도용)|명의도용|비밀번호(?:변경|재설정|만료)|백신설치"),
            "계정 정지·해외 로그인을 핑계로 로그인 정보를 받아 가는 사기와 비슷해요"),
        new Lure("당첨", p("당첨|경품|무료쿠폰|상품권(?:지급|증정)|포인트(?:소멸|만료|지급)|이벤트참여|축하드립니다"),
            "당첨·경품을 미끼로 한 문자와 비슷해요"));
    /** 가족 사칭: a broken, lost or borrowed phone (or a relative's new number) … */
    private static final Pattern BROKEN = p("(?:폰|휴대폰|핸드폰|휴대전화|액정).{0,6}(?:고장|깨|망가|수리|분실|침수|잃어)|임시폰|임시번호|폰을잃어|지인폰|친구폰으로|폰이꺼져");
    private static final Pattern NEW_NUMBER = p("번호(?:바뀌|변경|바꿨)|새번호");
    private static final Pattern RELATIVE = p("엄마|아빠|어머니|아버지|어무니|딸|아들|이모|삼촌|고모|여보|자기야");
    /** … and what the fake relative asks for: an ID, money, a gift card, a card or a code, an app or remote control. */
    private static final Pattern ASK = p("신분증|주민등록|주민번호|계좌|송금|입금|이체|돈좀|돈을|상품권|기프트카드|구글기프트|카드(?:번호|사진|앞뒤)|비밀번호|비번|otp|인증번호|앱.{0,4}(?:설치|깔|다운)|원격");
    private static final String FAMILY = "가족·지인을 사칭해 개인정보나 돈, 앱 설치를 요구하는 사기와 비슷해요";
    private static final Pattern ABROAD = p("\\[(?:국외|국제)발신\\]");

    /**
     * The verdict on one message. pkg, label: the app it came in (only texting and messengers are read); title: the sender as the
     * notification shows it (not used for the verdict: a scammer names himself as he likes); text: the message.
     */
    public static Result check(String pkg, String label, String title, String text) {
        if (!watched(pkg, label) || text == null || text.isBlank()) return NONE;
        boolean bySms = sms(pkg, label);
        String flat = text.replaceAll("[\\u200B-\\u200D\\uFEFF]", "");
        List<String> links = SecurityLink.links(flat);
        String words = flat.replaceAll("(?i)https?://\\S+|\\S+\\.[a-z]{2,}/\\S*", " ");
        String squeezed = words.replaceAll("[\\s·.*_~\\-]+", "").toLowerCase(java.util.Locale.ROOT);
        // 가족 사칭: a broken or new phone and a request, link or not.
        if ((BROKEN.matcher(squeezed).find() || (NEW_NUMBER.matcher(squeezed).find() && RELATIVE.matcher(squeezed).find())) && ASK.matcher(squeezed).find()) {
            List<String> reasons = new ArrayList<>(List.of(FAMILY));
            String link = links.isEmpty() ? "" : links.get(0);
            if (!link.isEmpty()) reasons.add(linkWhy(SecurityLink.inspect(link, "")));
            reasons.removeIf(String::isEmpty);
            return new Result(Level.SUSPECT, "가족 사칭", reasons, link);
        }
        Lure lure = null;
        for (Lure l : LURES) if (l.words().matcher(squeezed).find()) { lure = l; break; }
        if (links.isEmpty()) return NONE;
        List<String> strong = new ArrayList<>(), weak = new ArrayList<>();
        String strongLink = "", otherLink = "";
        boolean unofficial = false;
        for (String link : links.subList(0, Math.min(3, links.size()))) {
            SecurityLink.Result r = SecurityLink.inspect(link, "");
            switch (r.kind()) {
                case "official" -> { continue; }
                case "hidden", "lookalike", "brand" -> { strong.add(r.reason()); if (strongLink.isEmpty()) strongLink = link; }
                case "installer" -> { strong.add("앱 설치 파일(APK) 링크예요. 문자로 받은 앱은 설치하지 마세요"); if (strongLink.isEmpty()) strongLink = link; }
                case "ip" -> { strong.add("도메인 없이 숫자(IP)로 된 주소예요"); if (strongLink.isEmpty()) strongLink = link; }
                case "short" -> weak.add("단축 주소라 실제 목적지가 가려져 있어요");
                case "http" -> weak.add("암호화되지 않은 주소예요");
                default -> { if (SecurityLink.oddEnding(r.host())) weak.add("흔치 않은 주소 끝(." + r.host().substring(r.host().lastIndexOf('.') + 1) + ")이에요"); }
            }
            unofficial = true;
            if (otherLink.isEmpty()) otherLink = link;
        }
        if (!unofficial) return NONE;
        String link = strongLink.isEmpty() ? otherLink : strongLink;
        List<String> reasons = new ArrayList<>();
        if (lure != null) reasons.add(lure.why());
        reasons.addAll(strong); reasons.addAll(weak);
        if (ABROAD.matcher(flat.replace(" ", "")).find()) reasons.add("해외에서 보낸 문자예요");
        String kind = lure == null ? "" : lure.kind();
        if (!strong.isEmpty()) return new Result(Level.SUSPECT, kind, reasons, link);
        if (lure == null) return NONE;
        if (!weak.isEmpty()) return new Result(Level.SUSPECT, kind, reasons, link);
        // A plain https link from a site it does not know: a text from a number is a warning; a messenger (a friend's invitation) only for the lures no friend sends.
        if (bySms) return new Result(kind.equals("경조사") || kind.equals("당첨") ? Level.CAUTION : Level.SUSPECT, kind, reasons, link);
        if (List.of("택배", "공공기관", "카드 결제", "계정 보안", "지원금").contains(kind)) return new Result(Level.CAUTION, kind, reasons, link);
        return NONE;
    }
    private static String linkWhy(SecurityLink.Result r) {
        return switch (r.kind()) {
            case "short" -> "단축 주소라 실제 목적지가 가려져 있어요";
            case "installer" -> "앱 설치 파일(APK) 링크예요";
            case "ip" -> "도메인 없이 숫자(IP)로 된 주소예요";
            case "hidden", "lookalike", "brand" -> r.reason();
            default -> "";
        };
    }
}
