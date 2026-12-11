package dev.jun.gyeot.core;

import java.util.Locale;
import org.json.JSONObject;

/**
 * OpenRouter (openrouter.ai) API key, read as OpenRouter's documented "Get current API key" answer gives it (준: "설정에 오픈라우터
 * api키 입력할 수 있게 추가해줘"): GET https://openrouter.ai/api/v1/key with the key as Bearer answers {"data": {label, limit,
 * limit_remaining, limit_reset, usage, is_free_tier, free_model_daily_requests?}}. limit and limit_remaining are null for a key with
 * no spending cap; usage is the key's credits used, all time, in US dollars. Every field is read as optional: what OpenRouter
 * leaves out is not said. Pure, so tools/OpenRouterRegression reads it without Android.
 */
public final class OpenRouterKey {
    private OpenRouterKey() {}

    /** The key's own answer: where it was checked and its information. */
    public static final String KEY_URL = "https://openrouter.ai/api/v1/key";
    /** Where 준 makes a key, and sees the account's credits and use. */
    public static final String KEYS = "https://openrouter.ai/settings/keys", CREDITS = "https://openrouter.ai/settings/credits";

    /** OpenRouter's keys are "sk-or-v1-" and 64 hex digits; any "sk-or-" key with no spaces is taken and OpenRouter decides. */
    public static boolean keyShape(String key) {
        if (key == null) return false;
        String k = key.strip();
        return k.startsWith("sk-or-") && k.length() >= 20 && k.length() <= 300 && k.chars().noneMatch(Character::isWhitespace);
    }
    /** The key as the page shows it: its start and last four. */
    public static String masked(String key) {
        String k = key == null ? "" : key.strip();
        if (k.length() < 12) return k.isEmpty() ? "" : "sk-or-…";
        return (k.startsWith("sk-or-v1-") ? "sk-or-v1-" : "sk-or-") + "…" + k.substring(k.length() - 4);
    }

    /** What OpenRouter said of the key; NaN for a number it did not give, -1 for a count it did not give. */
    public record Info(String label, double usage, double limit, double remaining, String reset, boolean freeTier,
                       long freeUsed, long freeLimit, long freeRemaining, boolean management, String expires) {
        public boolean capped() { return !Double.isNaN(limit); }
        public boolean freeCounted() { return freeLimit >= 0; }
    }

    /** Reads OpenRouter's answer, the "data" object or the object itself; null when it is not one. */
    public static Info read(JSONObject answer) {
        if (answer == null) return null;
        JSONObject d = answer.optJSONObject("data");
        if (d == null) d = answer;
        if (!d.has("usage") && !d.has("limit") && !d.has("label") && !d.has("is_free_tier")) return null;
        long used = -1, cap = -1, left = -1;
        JSONObject free = d.optJSONObject("free_model_daily_requests");
        if (free != null) {
            used = count(free, "used"); cap = count(free, "limit"); left = count(free, "remaining");
            if (left < 0 && cap >= 0 && used >= 0) left = Math.max(0, cap - used);
        }
        double limit = number(d, "limit"), remaining = number(d, "limit_remaining");
        if (Double.isNaN(remaining) && !Double.isNaN(limit) && !Double.isNaN(number(d, "usage"))) remaining = Math.max(0, limit - number(d, "usage"));
        // is_management_key (is_provisioning_key, its old name): a key for managing the account, which OpenRouter does not take on its
        // model endpoints ("Management keys cannot be used to make API calls to OpenRouter's completion endpoints"), the 디시전 one too.
        boolean management = d.optBoolean("is_management_key", false) || d.optBoolean("is_provisioning_key", false);
        return new Info(d.optString("label", "").strip(), number(d, "usage"), limit, remaining, d.isNull("limit_reset") ? "" : d.optString("limit_reset", "").strip(),
            d.optBoolean("is_free_tier", false), used, cap, left, management, d.isNull("expires_at") ? "" : d.optString("expires_at", "").strip());
    }

    /** A management key: kept from the 디시전, said so where the key is put and on its page. */
    public static final String MANAGEMENT = "관리용(Management) 키예요 · 디시전 같은 모델 호출에는 못 써요 · OpenRouter의 API Keys에서 만든 일반 키를 넣어 주세요";

    /**
     * What a 디시전's 401 meant, read with the key's own answer (GET /api/v1/key, no charge) asked right after it (2026-12-09: "User
     * not found." on every utterance while 준 said "키 잘 작동하는데"): OpenRouter does not know the key either (KEY_UNKNOWN: the
     * key was deleted, disabled or pasted wrong), it knows it as a management key (MANAGEMENT: its page reads, models refuse it), it
     * knows it as a key for models (KEY_FINE: only the 디시전 refused it, so the key is not called wrong), or it could not be asked.
     */
    public enum After401 { KEY_UNKNOWN, MANAGEMENT, KEY_FINE, UNCHECKED }
    public static After401 after401(int keyStatus, Info info) {
        if (refused(keyStatus)) return After401.KEY_UNKNOWN;
        if (keyStatus == 200 && info != null) return info.management() ? After401.MANAGEMENT : After401.KEY_FINE;
        return After401.UNCHECKED;
    }
    /** The phone log's line for it: what OpenRouter said of the key and which key the app holds (its start and last four). */
    public static String after401Line(After401 v, String masked, Info info, String said) {
        String key = masked == null || masked.isBlank() ? "" : " · 앱의 키 " + masked;
        String named = info == null || info.label().isBlank() ? "" : " (OpenRouter의 이름 " + info.label() + ")";
        String d = said == null || said.isBlank() ? "" : " · 디시전이 받은 말: " + said;
        return switch (v) {
            case KEY_UNKNOWN -> "OpenRouter 디시전 401 뒤 키 확인 · 키 확인도 거절됐어요: OpenRouter가 이 키를 몰라요(지웠거나 꺼졌거나 잘못 붙여 넣은 키)" + key + d;
            case MANAGEMENT -> "OpenRouter 디시전 401 뒤 키 확인 · " + MANAGEMENT + key + named;
            case KEY_FINE -> "OpenRouter 디시전 401 뒤 키 확인 · 키는 OpenRouter가 알아요 · 디시전만 이 키를 거절했어요" + key + named + d;
            case UNCHECKED -> "OpenRouter 디시전 401 뒤 키 확인 · OpenRouter에 묻지 못했어요" + key + d;
        };
    }
    private static double number(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return Double.NaN;
        Object v = o.opt(key);
        if (v instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(String.valueOf(v).strip()); } catch (NumberFormatException notANumber) { return Double.NaN; }
    }
    private static long count(JSONObject o, String key) {
        double v = number(o, key);
        return Double.isNaN(v) || v < 0 ? -1 : Math.round(v);
    }

    /** "$0.42", "$12.30", "$0.0031" (a small use keeps two figures). */
    public static String dollars(double v) {
        if (Double.isNaN(v)) return "";
        double a = Math.abs(v);
        String s = a == 0 || a >= 0.01 ? String.format(Locale.US, "%.2f", a) : new java.math.BigDecimal(a).round(new java.math.MathContext(2)).stripTrailingZeros().toPlainString();
        return (v < 0 ? "-$" : "$") + s;
    }
    private static String resetName(String reset) {
        return switch (reset.toLowerCase(Locale.ROOT)) {
            case "daily" -> "매일"; case "weekly" -> "매주"; case "monthly" -> "매월";
            default -> "";
        };
    }

    /** The money row's title: what was used and, with a cap, what is left of it. */
    public static String spendTitle(Info i) {
        if (i == null || Double.isNaN(i.usage()) && !i.capped()) return "";
        String used = Double.isNaN(i.usage()) ? "" : "쓴 금액 " + dollars(i.usage());
        String left = i.capped() && !Double.isNaN(i.remaining()) ? "남은 " + dollars(i.remaining()) : "";
        return used.isEmpty() ? left : left.isEmpty() ? used : used + " · " + left;
    }
    /** Under it: the cap and when it is filled again, or that the key has none. */
    public static String spendNote(Info i) {
        if (i == null) return "";
        if (!i.capped()) return Double.isNaN(i.usage()) ? "" : "키 한도 없음";
        String again = resetName(i.reset());
        return "한도 " + dollars(i.limit()) + (again.isEmpty() ? "" : " · " + again + " 다시 채워져요");
    }
    /** The free models' row: today's count, or that the account never bought credits. */
    public static String freeTitle(Info i) {
        if (i == null) return "";
        if (i.freeCounted()) return "무료 모델 오늘 " + Math.max(0, i.freeUsed()) + " / " + i.freeLimit() + "번";
        return i.freeTier() ? "크레딧을 넣은 적 없는 계정" : "";
    }
    public static String freeNote(Info i) {
        if (i == null) return "";
        if (i.freeCounted()) return (i.freeRemaining() >= 0 ? "남은 " + i.freeRemaining() + "번 · " : "") + "오전 9시(UTC 자정)에 다시";
        return i.freeTier() ? "무료 모델(:free) 위주" : "";
    }
    /** The money line: what was used and the cap, if the key has one. */
    public static String spendLine(Info i) {
        if (i == null) return "";
        StringBuilder s = new StringBuilder();
        if (!Double.isNaN(i.usage())) s.append("쓴 금액 ").append(dollars(i.usage()));
        if (i.capped()) {
            if (s.length() > 0) s.append(" · ");
            s.append("한도 ").append(dollars(i.limit()));
            if (!Double.isNaN(i.remaining())) s.append(" · 남은 ").append(dollars(i.remaining()));
            String again = resetName(i.reset());
            if (!again.isEmpty()) s.append(" · ").append(again).append(" 다시 채워져요");
        } else if (s.length() > 0) s.append(" · 키 한도 없음");
        return s.toString();
    }
    /** The free models' line (":free" models), only with what OpenRouter counted. */
    public static String freeLine(Info i) {
        if (i == null) return "";
        if (i.freeCounted()) {
            String s = "무료 모델 오늘 " + Math.max(0, i.freeUsed()) + " / " + i.freeLimit() + "번";
            if (i.freeRemaining() >= 0) s += " · 남은 " + i.freeRemaining() + "번";
            return s + " · 오전 9시(UTC 자정)에 다시";
        }
        return i.freeTier() ? "크레딧을 넣은 적 없는 계정 · 무료 모델(:free) 위주" : "";
    }
    /** The settings home's short state. */
    public static String shortState(Info i) {
        if (i == null) return "";
        if (i.capped() && !Double.isNaN(i.remaining())) return "남은 " + dollars(i.remaining());
        if (i.freeCounted() && i.freeRemaining() >= 0) return "무료 모델 남은 " + i.freeRemaining() + "번";
        if (!Double.isNaN(i.usage())) return "쓴 금액 " + dollars(i.usage());
        return "";
    }

    /** What a refusal means, said briefly. 0: not reached. */
    public static String refusal(int status, JSONObject answer) {
        String said = "";
        if (answer != null) {
            JSONObject e = answer.optJSONObject("error");
            said = e != null ? e.optString("message", "") : answer.optString("message", "");
            if (said.length() > 120) said = said.substring(0, 120) + "…";
        }
        String why = switch (status) {
            case 0 -> "OpenRouter에 닿지 못했어요 · 인터넷을 확인해 주세요";
            case 401 -> "OpenRouter가 이 키를 모른대요 · 키를 다시 확인해 주세요";
            case 403 -> "OpenRouter가 이 키를 막았어요";
            case 429 -> "OpenRouter가 지금 바쁘대요 · 잠시 뒤에 다시 읽어요";
            default -> status >= 500 ? "OpenRouter 서버 오류 (HTTP " + status + ")" : "OpenRouter 오류 (HTTP " + status + ")";
        };
        return said.isBlank() ? why : why + " · " + said;
    }
    /** Whether a check says the key itself is wrong (not kept), as against not asked or busy (kept, checked again later). */
    public static boolean refused(int status) { return status == 401 || status == 403; }
}
