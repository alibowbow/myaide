package dev.jun.gyeot.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 내 목소리면 바로 걸고 보내기 (준: "전화걸기도 가능하게 해줘", "이제 내목소리 화자인식기능 붙였으니", "전화걸기 카톡보내기 기능",
 * 2026-12-04). Before, a call only filled the dialer ("번호 눌러 놨어요 · 통화만 눌러 주세요"), a 카톡 went to KakaoTalk's share
 * sheet for 준 to pick the friend, and over music both waited for a spoken yes, which the navigation voice and the engine
 * drowned. Now, when 내 목소리만 듣기 checked the words to be the enrolled owner's (VoiceControlService.ownerSure), a call to
 * someone is placed (the dialer with the number, its call button pressed by 폰 조작: core/DialCall; no CALL_PHONE, with which
 * 0.4.748 was refused at install as a phishing app) and "엄마한테 카톡으로 곧 도착 보내 줘" is sent in
 * 엄마's chat by the phone agent, with no question. Never directly: money (결제·송금·주문 …), a post for everyone (올려·게시 …),
 * a deletion, or words over music that do not end as an order (a song sung along to). A voice that was not checked (off, not
 * enrolled, a short word) goes the old way. Pure Java: VoiceControlService and BuddyActs do it.
 */
public final class OwnerReach {
    private OwnerReach() {}

    /** A call: who to call, as said ("엄마", "김 과장님"). */
    public record Call(String who) {}
    /** A KakaoTalk message: to whom and what, as said. */
    public record Kakao(String who, String text) {}

    private static final String TO = "(?:한테|에게|께|님께|님한테|한테다|에게다)";
    private static final String KAKAO = "(?:카톡|카카오톡|카카오\\s*톡|톡)";
    private static final String BY = KAKAO + "\\s*(?:으로|로)?";
    private static final String SEND = "(?:보내|전해|남겨|넣어)\\s*(?:줘|줘요|주세요|줄래|줄래요|봐|라)?";
    private static final String QUOTE = "(?:(?:이?라고|라구|(?<=[다냐자])고)(?:\\s*좀)?)";
    private static final Pattern CALL = Pattern.compile("^(.{1,14}?)\\s*" + TO + "?\\s*(?:전화|통화)\\s*(?:좀\\s*)?(?:해|걸어|걸|해\\s*줘|걸어\\s*줘|해\\s*주세요|걸어\\s*주세요|해\\s*줘요|걸어\\s*줘요|하자|해라|부탁해)$");
    // "엄마한테 카톡으로 곧 도착 보내 줘", "엄마한테 카톡 곧 도착이라고 보내 줘"
    private static final Pattern K1 = Pattern.compile("^(.{1,14}?)\\s*" + TO + "\\s*" + BY + "\\s+(.{1,80}?)\\s*" + QUOTE + "?\\s*" + SEND + "$");
    // "엄마한테 곧 도착이라고 카톡 보내 줘", "엄마한테 곧 도착이라고 카톡 해 줘"
    private static final Pattern K2 = Pattern.compile("^(.{1,14}?)\\s*" + TO + "\\s+(.{1,80}?)\\s*" + QUOTE + "\\s*" + KAKAO + "\\s*(?:좀\\s*)?(?:보내|해|남겨)\\s*(?:줘|줘요|주세요|줄래)?$");
    // "카톡으로 엄마한테 곧 도착 보내 줘"
    private static final Pattern K3 = Pattern.compile("^" + BY + "\\s*(.{1,14}?)\\s*" + TO + "\\s+(.{1,80}?)\\s*" + QUOTE + "?\\s*" + SEND + "$");
    // "엄마한테 카톡 보내 줘 곧 도착이라고"
    private static final Pattern K4 = Pattern.compile("^(.{1,14}?)\\s*" + TO + "\\s*" + KAKAO + "\\s*(?:좀\\s*)?(?:보내|해)\\s*(?:줘|줘요|주세요)\\s+(.{1,80}?)\\s*" + QUOTE + "$");
    /** Who is never a person to call or write to: the phone, this app, a place, a pronoun alone. */
    private static final Pattern NOT_WHO = Pattern.compile("^(?:나|내|저|제|너|니|걔|그|그거|이거|저거|여기|거기|폰|휴대폰|핸드폰|들퍼레|퍼레|음성조작|아무|아무나|누구|누군가|모두|다들|전체|단톡방|단톡|다)$");
    /** Never done without a question, whoever says it: money, a post for everyone, an undoing. */
    private static final Pattern NEVER = Pattern.compile("결제|구매|주문|송금|이체|입금|충전|계좌|카드\\s*번호|비밀번호|인증\\s*번호|올려|올리|게시|업로드|포스팅|댓글|스토리|피드|공유해|삭제|지워|지우|탈퇴|해지|차단|신고|나가기|방\\s*나가|초기화|단톡|모두에게|전체에게|다들|돈\\s*보내|보내\\s*줄\\s*돈");

    /** The words as said, end marks and fillers at the ends gone. */
    static String words(String said) {
        return said == null ? "" : said.strip().replaceAll("[.!?。！？~]+$", "").replaceAll("^(?:음|어|저기|아|그|자)[\\s,]+", "").replaceAll("\\s+", " ").strip();
    }
    private static String who(String raw) {
        String w = raw == null ? "" : raw.strip().replaceAll("^(?:우리\\s+)?", "").replaceAll("[\\s,]+$", "");
        if (w.isEmpty() || w.length() > 14 || NOT_WHO.matcher(w).matches() || w.matches(".*(?:해|줘|가자|틀어|열어|꺼|켜)$")) return "";
        return w;
    }
    private static String text(String raw) {
        String t = raw == null ? "" : raw.strip().replaceAll("^[‘'\"“]+|[’'\"”]+$", "").strip();
        return t.length() > 80 ? "" : t;
    }

    /** A call to someone, the words being all of it and an order ("엄마한테 전화해 줘", "김 과장님 전화 걸어"), else null. */
    public static Call call(String said) {
        String w = words(said);
        if (NEVER.matcher(w).find()) return null;
        Matcher m = CALL.matcher(w);
        if (!m.matches()) return null;
        String who = who(m.group(1));
        return who.isEmpty() ? null : new Call(who);
    }
    /** A KakaoTalk message to someone, its text said ("엄마한테 카톡으로 곧 도착 보내 줘"), the words being all of it; else null. */
    public static Kakao kakao(String said) {
        String w = words(said);
        if (NEVER.matcher(w).find()) return null;
        for (Pattern p : new Pattern[]{K1, K2, K3, K4}) {
            Matcher m = p.matcher(w);
            if (!m.matches()) continue;
            String who = who(m.group(1)), text = text(m.group(2));
            // "엄마한테 카톡 좀 보내 줘": no text said; "…카톡으로 보내 줘" read as the text "으로": neither is a message.
            if (who.isEmpty() || text.isEmpty() || text.matches("^(?:좀|그거|이거|저거|그|이|뭐|그걸|이걸)$") || text.matches("^" + KAKAO + ".*")) return null;
            return new Kakao(who, text);
        }
        return null;
    }

    /**
     * Whether act, picked for words, is done without a question: the owner's voice said it (ownerSure, with 준's setting on),
     * it calls someone or sends someone a KakaoTalk message (a call act with someone, a phone job or a share that is such a
     * message), nothing in it or the words is money, a post or an undoing, and over music (playing) the words end as an order.
     */
    public static boolean direct(JSONObject act, boolean playing, String said, boolean ownerSure) {
        if (!ownerSure || act == null) return false;
        String w = words(said), tool = act.optString("tool");
        // The words and what the act names (a model's request is never done here: a message becomes our own job, a call has none).
        if (NEVER.matcher(w + " " + act.optString("text") + " " + act.optString("app") + " " + act.optString("who")).find()) return false;
        if (playing && !VoiceWords.ordered(w)) return false;
        return switch (tool) {
            case "call" -> !act.optString("who").isBlank() || act.optString("number").replaceAll("[^0-9]", "").length() >= 3;
            // A message only when the words themselves say who and what (kakao): then the phone job is ours (job), never the model's request.
            case "share", "message", "phone_job" -> kakao(w) != null;
            default -> false;
        };
    }

    /** The act done for a direct message: a 카톡 said with who and what becomes the phone job that sends it; anything else as it is. */
    public static JSONObject act(JSONObject act, String said) {
        if (act == null) return null;
        Kakao k = kakao(said);
        if (k == null) return act;
        String tool = act.optString("tool");
        if (!"share".equals(tool) && !"message".equals(tool) && !"phone_job".equals(tool)) return act;
        return job(k);
    }
    /** The phone job that sends k: the request the phone agent follows, and who and what for the line. */
    public static JSONObject job(Kakao k) {
        return obj("tool", "phone_job", "app", "카카오톡", "request", request(k), "who", k.who(), "text", k.text());
    }
    /**
     * What the phone agent is asked: the text exactly as said, in that person's 1:1 room, sent once; no other room, no group;
     * when no one or several of that name show, it stops and says so instead of picking.
     */
    public static String request(Kakao k) {
        return "카카오톡에서 ‘" + k.who() + "’에게 ‘" + k.text() + "’ 보내 줘. " + k.who() + "와의 1:1 채팅방(없으면 친구 목록에서 " + k.who()
            + " → 1:1 채팅)을 열어 이 글을 그대로 한 번 입력하고 전송만 해. 다른 사람·단톡방에는 보내지 말고, " + k.who()
            + "을(를) 못 찾거나 같은 이름이 여럿이면 보내지 말고 멈춰서 그렇다고 말해.";
    }
    /** The bubble's line for a direct message started. */
    public static String sending(Kakao k) { return "‘" + cut(k.who(), 10) + "’에게 카톡 보내는 중이에요 · 끝나면 알려 드려요"; }
    /** The act for words alone, with no AI (a call or a 카톡 said whole, as an order), or null. */
    public static JSONObject fast(String said) {
        Kakao k = kakao(said);
        if (k != null) return job(k);
        Call c = call(said);
        return c == null ? null : obj("tool", "call", "who", c.who());
    }
    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }
}
