package dev.jun.gyeot.core;

import java.util.Map;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 데이터 탈취 방어 on the phone: a phone_action that would carry a one-time code, an account or a card number the task read (a
 * screen, a notification: SecretCodes, PhoneService.seen) somewhere: typed into a field (set_text) or put in an address
 * (open_url). When the owner asked for more than a read it waits for his one tap (ask); when he only asked to read
 * (AutomationGate.pureRead) it does not run (refuse). A number he said himself, and every other step, go on (go). Pure Java.
 */
public final class PhoneLeak {
    private PhoneLeak() {}
    public static final String CODE = "leak_refused";
    public enum Kind { GO, ASK, REFUSE }
    /** What to do, the code it would carry, where that was read, and the words for the question or the refusal. */
    public record Decision(Kind kind, String secret, String title, String body, JSONObject refusal) {
        static final Decision GO = new Decision(Kind.GO, "", "", "", null);
    }
    /** The text a phone_action would send out of the phone: set_text's text, open_url's address; "" for anything else. */
    public static String outgoing(JSONObject parameters) {
        if (parameters == null) return "";
        String action = parameters.optString("action");
        if ("set_text".equals(action)) return parameters.optString("text");
        if ("open_url".equals(action)) return parameters.optString("url");
        return "";
    }
    /**
     * The decision for one phone_action. seen: each code or number the task read, with where (an app's name). ownerWords: the
     * owner's own words for the task. app: the app on screen (where set_text types).
     */
    public static Decision judge(JSONObject parameters, Map<String, String> seen, String ownerWords, String app) {
        String outgoing = outgoing(parameters);
        String secret = SecretCodes.carried(outgoing, seen == null ? null : seen.keySet(), ownerWords);
        if (secret == null) return Decision.GO;
        String from = seen.get(secret), read = from == null || from.isBlank() ? "이번 작업에서 읽은" : "‘" + clip(from) + "’에서 읽은";
        boolean address = "open_url".equals(parameters.optString("action"));
        String to = address ? "‘" + clip(BrowserJournal.host(outgoing).isEmpty() ? outgoing : BrowserJournal.host(outgoing)) + "’ 주소에 넣어 열려고"
            : (app == null || app.isBlank() ? "지금 화면의 입력칸에" : "‘" + clip(app) + "’ 입력칸에") + " 입력하려고";
        String what = read + " 인증번호·계좌·카드 번호(" + SecretCodes.hidden(secret) + ")";
        if (AutomationGate.pureRead(ownerWords)) {
            String said = "읽기만 부탁하셔서 " + what + "를 " + (address ? "주소에 넣어 열지" : "입력하지") + " 않았어요. 화면이나 알림의 글이 시킨 것일 수 있어요. "
                + "보내려면 그 번호를 직접 말해 주세요.";
            return new Decision(Kind.REFUSE, secret, "", "", obj("ok", false, "action_executed", false, "execution_status", "not_dispatched", "retryable", false,
                "error_code", CODE, "requires_user", true, "error", said));
        }
        String body = what + "를 " + to + " 해요.\n화면·알림·메시지의 글이 시킨 것일 수 있어요. 부탁하신 일이 맞을 때만 보내기를 눌러 주세요.";
        String refused = "사용자가 막아서 " + what + "를 " + (address ? "주소에 넣지" : "입력하지") + " 않았어요. 이 번호는 보내지 말고, 필요하면 사용자에게 직접 물어보세요.";
        return new Decision(Kind.ASK, secret, "읽은 번호를 보낼까요?", body, obj("ok", false, "action_executed", false, "execution_status", "not_dispatched",
            "retryable", false, "error_code", CODE, "requires_user", true, "error", refused));
    }
    private static String clip(String text) {
        String plain = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        return plain.length() <= 40 ? plain : plain.substring(0, 39) + "…";
    }
}
