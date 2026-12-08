package dev.jun.gyeot.core;

import org.json.JSONObject;

/**
 * OpenRouter's key (core/OpenRouterKey, 준: "설정에 오픈라우터 api키 입력할 수 있게 추가해줘"): which pasted keys are asked at all,
 * how a key is shown, OpenRouter's "current key" answer read with every field optional (a capped key, an unlimited one, a free-tier
 * one, the free models' daily count), the dollars and lines the page and the settings home say, and which answers mean the key is
 * wrong (not kept) as against not asked (kept, read again later). The answers' shape is OpenRouter's documented GET /api/v1/key
 * (this cloud cannot reach openrouter.ai: not checked against a live answer).
 */
public final class OpenRouterRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static void same(Object want, Object got, String what) { check(java.util.Objects.equals(want, got), what + ": want ‘" + want + "’ got ‘" + got + "’"); }

    public static void main(String[] args) throws Exception {
        String real = "sk-or-v1-" + "0123456789abcdef".repeat(4);
        // Which pasted keys are asked.
        check(OpenRouterKey.keyShape(real), "a real-looking key");
        check(OpenRouterKey.keyShape("  " + real + "\n"), "spaces around are fine");
        check(!OpenRouterKey.keyShape("sk-proj-" + "a".repeat(40)), "an OpenAI key is not OpenRouter's");
        check(!OpenRouterKey.keyShape("sk-or-short"), "too short");
        check(!OpenRouterKey.keyShape("sk-or-v1-abc def0123456789"), "a space inside");
        check(!OpenRouterKey.keyShape(""), "nothing");
        check(!OpenRouterKey.keyShape(null), "null");
        // How it is shown: never the whole key.
        same("sk-or-v1-…cdef", OpenRouterKey.masked(real), "masked");
        check(!OpenRouterKey.masked(real).contains("0123456789"), "the middle never shown");
        same("", OpenRouterKey.masked(""), "no key");

        // A key with a monthly cap and the free models counted.
        JSONObject capped = new JSONObject("{\"data\":{\"label\":\"sk-or-v1-012...def\",\"limit\":10,\"limit_remaining\":8.766,\"limit_reset\":\"monthly\",\"usage\":1.234,"
            + "\"is_free_tier\":false,\"free_model_daily_requests\":{\"used\":12,\"limit\":1000,\"remaining\":988},\"rate_limit\":{\"requests\":-1,\"interval\":\"10s\"}}}");
        OpenRouterKey.Info c = OpenRouterKey.read(capped);
        check(c != null && c.capped() && c.freeCounted(), "read: capped, counted");
        same("쓴 금액 $1.23 · 한도 $10.00 · 남은 $8.77 · 매월 다시 채워져요", OpenRouterKey.spendLine(c), "spend line, capped");
        same("무료 모델 오늘 12 / 1000번 · 남은 988번 · 오전 9시(UTC 자정)에 다시", OpenRouterKey.freeLine(c), "free line");
        same("남은 $8.77", OpenRouterKey.shortState(c), "home state: what is left of the cap");

        // No cap (limit null), free tier, no daily count given.
        JSONObject open = new JSONObject("{\"data\":{\"label\":\"phone\",\"limit\":null,\"limit_remaining\":null,\"limit_reset\":null,\"usage\":0,\"is_free_tier\":true}}");
        OpenRouterKey.Info o = OpenRouterKey.read(open);
        check(o != null && !o.capped() && !o.freeCounted(), "read: unlimited");
        same("phone", o.label(), "label");
        same("", o.reset(), "a null reset is no reset");
        same("쓴 금액 $0.00 · 키 한도 없음", OpenRouterKey.spendLine(o), "spend line, no cap");
        same("크레딧을 넣은 적 없는 계정 · 무료 모델(:free) 위주", OpenRouterKey.freeLine(o), "free tier, not counted");
        same("쓴 금액 $0.00", OpenRouterKey.shortState(o), "home state: used");

        // A paid key with no cap and no free count: no free line.
        OpenRouterKey.Info paid = OpenRouterKey.read(new JSONObject("{\"data\":{\"usage\":42.5,\"limit\":null,\"is_free_tier\":false}}"));
        same("", OpenRouterKey.freeLine(paid), "nothing said of free models");
        same("쓴 금액 $42.50 · 키 한도 없음", OpenRouterKey.spendLine(paid), "a paid key");
        // A cap without limit_remaining: worked out, never below zero.
        OpenRouterKey.Info over = OpenRouterKey.read(new JSONObject("{\"data\":{\"usage\":12,\"limit\":10}}"));
        same(0.0, over.remaining(), "used past the cap: 0 left");
        same("쓴 금액 $12.00 · 한도 $10.00 · 남은 $0.00", OpenRouterKey.spendLine(over), "over the cap");
        // Numbers given as strings, a count with only used and limit.
        OpenRouterKey.Info strings = OpenRouterKey.read(new JSONObject("{\"data\":{\"usage\":\"0.5\",\"limit\":\"5\",\"limit_remaining\":\"4.5\",\"free_model_daily_requests\":{\"used\":3,\"limit\":50}}}"));
        same("쓴 금액 $0.50 · 한도 $5.00 · 남은 $4.50", OpenRouterKey.spendLine(strings), "numbers as text");
        same(47L, strings.freeRemaining(), "free left worked out");
        same("남은 $4.50", OpenRouterKey.shortState(strings), "the cap comes first on the home");
        // A count but no cap: the home says the free requests left.
        OpenRouterKey.Info freeOnly = OpenRouterKey.read(new JSONObject("{\"data\":{\"is_free_tier\":true,\"free_model_daily_requests\":{\"used\":50,\"limit\":50,\"remaining\":0}}}"));
        same("무료 모델 남은 0번", OpenRouterKey.shortState(freeOnly), "free requests left");
        // The data object itself, without "data".
        check(OpenRouterKey.read(new JSONObject("{\"usage\":1}")) != null, "the object itself");
        // Not a key's answer.
        check(OpenRouterKey.read(new JSONObject("{\"error\":{\"message\":\"No auth credentials found\",\"code\":401}}")) == null, "an error is no info");
        check(OpenRouterKey.read(null) == null, "nothing");
        same("", OpenRouterKey.spendLine(null), "no info, no line");
        same("", OpenRouterKey.shortState(null), "no info, no state");

        // The page's rows: a short title and its note.
        same("쓴 금액 $1.23 · 남은 $8.77", OpenRouterKey.spendTitle(c), "money title, capped");
        same("한도 $10.00 · 매월 다시 채워져요", OpenRouterKey.spendNote(c), "money note, capped");
        same("무료 모델 오늘 12 / 1000번", OpenRouterKey.freeTitle(c), "free title");
        same("남은 988번 · 오전 9시(UTC 자정)에 다시", OpenRouterKey.freeNote(c), "free note");
        same("쓴 금액 $0.00", OpenRouterKey.spendTitle(o), "money title, no cap");
        same("키 한도 없음", OpenRouterKey.spendNote(o), "money note, no cap");
        same("크레딧을 넣은 적 없는 계정", OpenRouterKey.freeTitle(o), "free tier title");
        same("무료 모델(:free) 위주", OpenRouterKey.freeNote(o), "free tier note");
        same("", OpenRouterKey.freeTitle(paid), "a paid key has no free row");
        same("한도 $10.00", OpenRouterKey.spendNote(over), "no reset said");
        same("", OpenRouterKey.spendTitle(null), "no info, no title");
        for (OpenRouterKey.Info i : new OpenRouterKey.Info[]{c, o, paid, over, strings, freeOnly})
            check(OpenRouterKey.spendTitle(i).length() <= 24 && OpenRouterKey.freeTitle(i).length() <= 24, "titles stay one line: " + OpenRouterKey.spendTitle(i) + " | " + OpenRouterKey.freeTitle(i));
        // Dollars.
        same("$0.00", OpenRouterKey.dollars(0), "zero");
        same("$0.01", OpenRouterKey.dollars(0.01), "a cent");
        same("$0.0031", OpenRouterKey.dollars(0.00314), "a small use keeps two figures");
        same("$0.000012", OpenRouterKey.dollars(0.0000123), "no scientific notation");
        same("$1234.50", OpenRouterKey.dollars(1234.5), "large");
        same("", OpenRouterKey.dollars(Double.NaN), "none");
        // Resets said in Korean, an unknown one left out.
        same("쓴 금액 $1.00 · 한도 $2.00 · 남은 $1.00 · 매일 다시 채워져요", OpenRouterKey.spendLine(OpenRouterKey.read(new JSONObject("{\"data\":{\"usage\":1,\"limit\":2,\"limit_remaining\":1,\"limit_reset\":\"daily\"}}"))), "daily");
        same("쓴 금액 $1.00 · 한도 $2.00 · 남은 $1.00", OpenRouterKey.spendLine(OpenRouterKey.read(new JSONObject("{\"data\":{\"usage\":1,\"limit\":2,\"limit_remaining\":1,\"limit_reset\":\"fortnightly\"}}"))), "unknown reset");

        // Which answers mean the key is wrong.
        check(OpenRouterKey.refused(401) && OpenRouterKey.refused(403), "401 and 403 refuse the key");
        for (int s : new int[]{0, 200, 402, 408, 429, 500, 502, 503}) check(!OpenRouterKey.refused(s), s + " does not refuse the key");
        same("OpenRouter가 이 키를 모른대요 · 키를 다시 확인해 주세요 · No auth credentials found",
            OpenRouterKey.refusal(401, new JSONObject("{\"error\":{\"message\":\"No auth credentials found\",\"code\":401}}")), "401 with OpenRouter's words");
        same("OpenRouter에 닿지 못했어요 · 인터넷을 확인해 주세요", OpenRouterKey.refusal(0, null), "not reached");
        same("OpenRouter가 지금 바쁘대요 · 잠시 뒤에 다시 읽어요", OpenRouterKey.refusal(429, new JSONObject()), "busy");
        same("OpenRouter 서버 오류 (HTTP 503)", OpenRouterKey.refusal(503, null), "server");
        check(OpenRouterKey.refusal(400, new JSONObject().put("message", "x".repeat(300))).length() < 170, "a long message is cut");
        check(OpenRouterKey.KEY_URL.equals("https://openrouter.ai/api/v1/key"), "the documented address");

        System.out.println("OpenRouterRegression: " + checks + " checks passed");
    }
}
