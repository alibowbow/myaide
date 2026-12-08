package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure phone-job completion and dispatch checks for BuddyHands: verifies that a send/reply request actually executed a send
 * step before accepting a done report, distinguishes user questions (WAITING) from failures (FAILED), detects compose/reply
 * requests that empty-text Decision cannot carry out, and skips redundant open_app when the requested app is already in front.
 */
public final class PhoneSendGuard {
    private PhoneSendGuard() {}

    private static final Pattern COMPOSE_ASK = Regex.unicode(
        "(?i)(?:답장|답변|댓글|답글|메시지|카톡|문자|메일|이메일)\\s*(?:을|를|은|는|도|만|좀)?\\s*(?:써|쓰|작성|입력|적어|남겨|달아)|작성\\s*(?:해|하)");
    private static final String[] NON_SEND_WORDS = {
        "미디어", "media", "attach", "첨부", "sticker", "스티커", "emoticon", "이모티콘",
        "voice", "음성", "photo", "사진", "file", "파일", "gift", "선물", "keyboard", "키보드"};
    private static final String[] FAILED_WORDS = {
        "못했", "못 했", "못 찾", "못찾", "안 돼", "안돼", "안 되", "할 수 없", "수 없어", "실패", "어려워", "확인하지 못"};
    private static final String[] ASK_WORDS = {
        "?", "？", "까요", "할까", "드릴까", "주세요", "주시겠", "알려 주", "원하세요", "괜찮으세요", "맞나요", "필요해요", "필요합니다", "직접 해"};

    /** Whether the app already in front matches the requested app (exact package or exact/aliased label, never a partial match like YouTube vs YouTube Music). */
    public static boolean alreadyFront(String frontPkg, String frontLabel, String requestedApp) {
        if (frontPkg == null || frontPkg.isBlank() || requestedApp == null || requestedApp.isBlank()) return false;
        String want = requestedApp.strip();
        if (frontPkg.equals(want)) return true;
        if (frontLabel == null || frontLabel.isBlank()) return false;
        if (PhoneTools.appMatch(frontLabel, want) == 2) return true;
        String compact = want.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·]+", "");
        return "트레이딩뷰".equals(compact) && PhoneTools.appMatch(frontLabel, "tradingview") == 2;
    }

    /** Whether a phone job needs to compose or type text that Decision (given empty text) cannot produce. */
    public static boolean needsWriter(String goal, String app) {
        if (goal == null || goal.isBlank() || AutomationGate.pureRead(goal)) return false;
        return AutomationGate.requestsSend(goal, app) || COMPOSE_ASK.matcher(goal).find();
    }

    /** Whether a succeeded phone_action actually sent a message or reply (send, non-search press_enter, or tapping a send control). */
    public static boolean sendsAction(JSONObject args, JSONObject screenBefore, JSONObject result) {
        if (args == null || result == null || !result.optBoolean("ok")) return false;
        String action = args.optString("action");
        if ("send".equals(action)) return true;
        JSONObject target = elementOf(screenBefore, args.optString("element"));
        if ("press_enter".equals(action)) {
            if ("press_enter".equals(result.optString("as")) && "tap".equals(result.optString("action"))) return false;
            if (target == null) target = focusedEditOf(screenBefore);
            String kind = target == null ? "" : target.optString("field_kind");
            return !"search".equals(kind);
        }
        if ("tap".equals(action)) {
            String text = target == null ? "" : target.optString("text");
            String desc = target == null ? "" : target.optString("desc");
            String vid = target == null ? "" : target.optString("vid");
            String named = args.optString("target");
            if (PhoneSend.sends(text, desc, vid) || PhoneSend.sends(named, "", "")) return true;
            String role = target == null ? "" : target.optString("role");
            if ("item".equals(role) || "text".equals(role)) return false;
            String combined = (text + " " + desc + " " + named).strip();
            if (combined.isEmpty() || combined.length() > 12) return false;
            String lower = combined.toLowerCase(Locale.ROOT);
            for (String no : NON_SEND_WORDS) if (lower.contains(no)) return false;
            return AutomationGate.kind(combined) == AutomationGate.Kind.SEND;
        }
        return false;
    }

    /** Whether a no-success report is asking or waiting on the user (WAITING) rather than reporting a failure (FAILED). */
    public static boolean asksUser(String said) {
        if (!PhoneTools.claimsNoSuccess(said)) return false;
        String text = said.strip();
        for (String failed : FAILED_WORDS) if (text.contains(failed)) return false;
        String tail = text.substring(Math.max(0, text.length() - 80));
        for (String ask : ASK_WORDS) if (tail.contains(ask)) return true;
        return false;
    }

    /** Verifies a phone job's final answer against what actually ran on the phone. */
    public static void verifyCompletion(String goal, String answer, JSONObject observed, int actions,
            boolean needsSend, boolean sent, boolean typed, int refused, String lastRefusal, String lastError)
            throws PhoneAgent.CompletionPending {
        if (answer == null || answer.isBlank())
            throw new PhoneAgent.CompletionPending("폰 작업 결과를 받지 못해 화면을 다시 확인해요. 수행한 동작은 반복하지 않아요.");
        boolean noSuccess = PhoneTools.claimsNoSuccess(answer);
        if (needsSend && !noSuccess && !sent) {
            throw new PhoneAgent.CompletionPending(typed
                ? "답장을 입력했지만 아직 보내지 않았어요. 보내기(send)를 실행하거나 화면을 확인해 주세요."
                : "메시지나 답장을 아직 보내지 않았어요. 답장을 입력하고 보내기(send)를 실행하거나, 보낼 수 없으면 이유를 알려 주세요.");
        }
        if (actions == 0) {
            if (refused > 0) throw new IllegalStateException(PhoneTools.notDone(lastRefusal, lastError));
            return;
        }
        AutomationGate.phoneCompletion(goal, answer, observed, actions);
    }

    private static JSONObject elementOf(JSONObject screen, String id) {
        if (screen == null || id == null || id.isBlank()) return null;
        JSONArray elements = screen.optJSONArray("elements");
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject e = elements.optJSONObject(i);
            if (e != null && id.equals(e.optString("id"))) return e;
        }
        return null;
    }

    private static JSONObject focusedEditOf(JSONObject screen) {
        if (screen == null) return null;
        JSONArray elements = screen.optJSONArray("elements");
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject e = elements.optJSONObject(i);
            if (e == null) continue;
            String flags = "," + e.optString("flags") + ",";
            if (flags.contains(",edit,") && flags.contains(",focused,")) return e;
        }
        return null;
    }
}
