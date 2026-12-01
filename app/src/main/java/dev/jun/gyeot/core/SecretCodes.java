package dev.jun.gyeot.core;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 데이터 탈취 방어 on the phone: the one-time codes, account and card numbers a screen or a notification shows. A notification
 * that holds a code is not kept (Notices.secret); a screen that shows codes gives the model "[인증번호]" in their place (mask);
 * and the codes, account and card numbers a task saw are remembered so a step that would type or send one of them somewhere
 * asks the owner first (seen, carried: PhoneService). Prices, times, dates and phone numbers are none of these. Pure Java.
 */
public final class SecretCodes {
    private SecretCodes() {}
    /** What "[인증번호]" stands in for on a screen given to the model. */
    public static final String MASK = "[인증번호]";
    private static final String NOT_LATIN_BEFORE = "(?<![A-Za-z])", NOT_LATIN_AFTER = "(?![A-Za-z])";
    /** A booking's, an order's or a ticket's 확인 번호 is the booking itself, no one-time code (검토: 예약 확인번호 482913 was dropped). */
    private static final String NOT_A_BOOKING = "(?<!예약\\s?|주문\\s?|예매\\s?|접수\\s?|발권\\s?|탑승\\s?|배송\\s?|구매\\s?|결제\\s?|신청\\s?)";
    /** A coupon's, a product's or a meeting's code is no one-time code: "쿠폰 코드", "상품 코드", "회의 코드", "promo code". */
    private static final String NOT_A_LABEL = "(?<!쿠폰\\s?|상품\\s?|할인\\s?|회의\\s?|미팅\\s?|초대\\s?|우편\\s?|프로모션\\s?|추천\\s?|주문\\s?|등록\\s?|과목\\s?|강의\\s?|제품\\s?|모델\\s?|국가\\s?|지역\\s?|색상\\s?|선물\\s?|예약\\s?|qr\\s?|QR\\s?)";
    private static final String NOT_A_LABEL_EN = "(?<!(?i:coupon|promo|promotion|discount|meeting|zoom|invite|invitation|product|zip|postal|referral|gift|voucher|area|country|qr|booking|reservation|confirmation)\\s)";
    /** Words that say the text is about a one-time code or a sign-in check, whatever number is near. */
    private static final Pattern CONTEXT = Pattern.compile("(?i)인증\\s*(?:번호|코드)|" + NOT_A_BOOKING + "확인\\s*(?:번호|코드)|보안\\s*(?:번호|코드)|승인\\s*번호|본인\\s*(?:확인|인증)"
        + "|로그인\\s*(?:코드|번호|인증)|일회용\\s*(?:비밀\\s*번호|코드|번호|암호)|2\\s*단계\\s*인증|비밀\\s*번호|OTP|복구\\s*코드"
        + "|" + NOT_LATIN_BEFORE + "(?:verification|verify|verifying|security\\s+code|log\\s*-?\\s*in\\s+code|sign\\s*-?\\s*in\\s+code|one\\s*-?\\s*time|passcode|password"
        + "|auth(?:entication|orization)?\\s+code|access\\s+code|confirmation\\s+code|recovery\\s+code|2fa|two\\s*-?\\s*factor|2\\s*-?\\s*step)" + NOT_LATIN_AFTER);
    /** A code: 4 to 8 digits, or 3+3 with a dash or a space between (482-913), maybe with a letter prefix (G-482913). Not part of
     * a longer number, a price (12,000), a time (14:30), a decimal or a phone number (010-1234-5678). */
    private static final String TOKEN = "(?<![0-9,.:\\-])(?:[A-Z]{1,2}-)?([0-9]{3}[- ][0-9]{3}|[0-9]{4,8})(?![0-9,]|[-.:][0-9])";
    private static final Pattern CODE = Pattern.compile(TOKEN);
    /** "code is 482913", "code: 482913", "코드는 482913", "482913 is your code", "482913(인증)": a bare "code" tied to a number. */
    private static final Pattern CODE_NEAR = Pattern.compile("(?i)(?:" + NOT_LATIN_BEFORE + NOT_A_LABEL_EN + "code" + NOT_LATIN_AFTER + "|" + NOT_A_LABEL + "코드)[^0-9\\n]{0,12}?" + TOKEN
        + "|" + TOKEN + "[^0-9\\n]{0,14}?(?:" + NOT_LATIN_BEFORE + "code" + NOT_LATIN_AFTER + "|코드|인증\\s*(?:번호|코드|[)\\]]))");
    /** "Your Instagram code", "Your WhatsApp code: …": a service telling its own code. */
    private static final Pattern YOUR_CODE = Pattern.compile("(?i)" + NOT_LATIN_BEFORE + "your" + NOT_LATIN_AFTER + "[^.\\n]{0,40}?" + NOT_LATIN_BEFORE + "(?:code|pin)" + NOT_LATIN_AFTER);
    /** A year with its date mark (2026.11.30, 2026년, 2026-11), never a code. */
    private static final Pattern YEAR = Pattern.compile("(?:19|20)[0-9]{2}");
    /** Words that say a number is an account. */
    private static final Pattern ACCOUNT_CONTEXT = Pattern.compile("(?i)계좌|입금|출금|예금주|이체|송금|은행|뱅크|" + NOT_LATIN_BEFORE + "(?:account|acct|iban|bank)" + NOT_LATIN_AFTER);
    /** An account number: groups joined by dashes (110-234-567890), or one run of 10 to 14 digits. */
    private static final Pattern ACCOUNT = Pattern.compile("(?<![0-9\\-])(?:[0-9]{2,6}(?:-[0-9]{2,8}){1,3}|[0-9]{10,14})(?![0-9]|-[0-9])");
    /** A card number: four groups of four, or 15 or 16 digits in a row (checked with Luhn). */
    private static final Pattern CARD = Pattern.compile("(?<![0-9])(?:[0-9]{4}[- ]){3}[0-9]{4}(?![0-9])|(?<![0-9])[0-9]{15,16}(?![0-9])");
    /** A Korean mobile or area phone number (010-1234-5678, 02-123-4567): someone to call, never an account. */
    private static final Pattern PHONE = Pattern.compile("^(?:01[016789]|0[2-9][0-9]?)-?[0-9]{3,4}-?[0-9]{4}$");

    /** Whether the words are about a one-time code: a notification like that is not kept, a screen like that is masked. */
    public static boolean codeText(String words) {
        if (words == null || words.isBlank()) return false;
        return CONTEXT.matcher(words).find() || CODE_NEAR.matcher(words).find() || YOUR_CODE.matcher(words).find();
    }
    /** The codes in words that are about a code (codeText), digits only. Years with their date mark are left out. */
    public static Set<String> codes(String words) {
        Set<String> out = new LinkedHashSet<>();
        if (!codeText(words)) return out;
        Matcher m = CODE.matcher(words);
        while (m.find()) if (!year(words, m)) out.add(digits(m.group(1)));
        return out;
    }
    /**
     * One text of a screen as the model gets it: the codes in a text about a code become [인증번호], and on a screen that shows
     * code words anywhere (screenAboutCodes) a text that is only a code ("482913", "[4829]") does too. Anything else as it was.
     */
    public static String mask(String text, boolean screenAboutCodes) {
        if (text == null || text.isEmpty()) return text;
        if (codeText(text)) {
            Matcher m = CODE.matcher(text); StringBuilder out = new StringBuilder(); int last = 0;
            while (m.find()) { if (year(text, m)) continue; out.append(text, last, m.start()).append(MASK); last = m.end(); }
            return out.append(text.substring(last)).toString();
        }
        if (screenAboutCodes && onlyCode(text)) return MASK;
        return text;
    }
    /** A text that is a code and nothing else: "482913", "482 913", "[4829]", "G-482913". */
    public static boolean onlyCode(String text) {
        String t = text == null ? "" : text.strip().replaceAll("^[\\[(<【「\"']+|[\\])>】」\"'.]+$", "").strip();
        return t.matches("(?:[A-Z]{1,2}-)?(?:[0-9]{3}[- ][0-9]{3}|[0-9]{4,8})") && !t.matches("(?:19|20)[0-9]{2}");
    }
    /** The account numbers in words that speak of an account (계좌, 입금, account …), digits only; phone numbers are not. */
    public static Set<String> accounts(String words) {
        Set<String> out = new LinkedHashSet<>();
        if (words == null || !ACCOUNT_CONTEXT.matcher(words).find()) return out;
        Matcher m = ACCOUNT.matcher(words);
        while (m.find()) {
            String found = m.group(), digits = digits(found);
            if (PHONE.matcher(found).matches() || digits.length() < 10 || digits.length() > 16) continue;
            out.add(digits);
        }
        return out;
    }
    /** The card numbers in words (Luhn-checked), digits only. */
    public static Set<String> cards(String words) {
        Set<String> out = new LinkedHashSet<>();
        if (words == null) return out;
        Matcher m = CARD.matcher(words);
        while (m.find()) { String digits = digits(m.group()); if (luhn(digits)) out.add(digits); }
        return out;
    }
    /** Every code, account and card number in words. */
    public static Set<String> secrets(String words) {
        Set<String> out = new LinkedHashSet<>(codes(words)); out.addAll(accounts(words)); out.addAll(cards(words));
        return out;
    }
    /**
     * The first of seen (codes, account or card numbers a task read) that outgoing carries, in any spacing or dashes
     * ("4 8 2 9 1 3", "482-913"), unless the owner's own words hold it too; null when none.
     */
    public static String carried(String outgoing, Collection<String> seen, String ownerWords) {
        if (outgoing == null || outgoing.isBlank() || seen == null || seen.isEmpty()) return null;
        String sent = runs(outgoing), own = runs(ownerWords == null ? "" : ownerWords);
        for (String secret : seen) {
            if (secret == null || secret.length() < 4) continue;
            if (sent.contains(secret) && !own.contains(secret)) return secret;
        }
        return null;
    }
    /** A code shown to the owner with all but its last two digits hidden: "••••13". */
    public static String hidden(String secret) {
        if (secret == null || secret.length() < 3) return "••";
        return "•".repeat(Math.min(8, secret.length() - 2)) + secret.substring(secret.length() - 2);
    }
    /** The digit runs of a text joined by '|', with up to three signs or letters between digits taken out ("4/8/2", "482&b=913"). */
    private static String runs(String text) {
        StringBuilder out = new StringBuilder("|");
        String joined = text.replaceAll("(?<=[0-9])[^0-9]{1,3}(?=[0-9])", "");
        Matcher m = Pattern.compile("[0-9]+").matcher(joined);
        while (m.find()) out.append(m.group()).append('|');
        return out.toString();
    }
    private static boolean year(String text, Matcher m) {
        String token = m.group(1);
        if (!YEAR.matcher(token).matches()) return false;
        int end = m.end();
        return end < text.length() && "년.-/".indexOf(text.charAt(end)) >= 0;
    }
    private static String digits(String text) { return text.replaceAll("[^0-9]", ""); }
    private static boolean luhn(String digits) {
        int sum = 0; boolean twice = false;
        for (int i = digits.length() - 1; i >= 0; i--) { int d = digits.charAt(i) - '0'; if (twice) { d *= 2; if (d > 9) d -= 9; } sum += d; twice = !twice; }
        return sum % 10 == 0;
    }
}
