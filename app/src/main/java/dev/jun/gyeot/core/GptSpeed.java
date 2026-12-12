package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Explicit API processing speed, independent of model and reasoning effort. */
public final class GptSpeed {
    private GptSpeed() {}
    // Official Fast pricing/guide verified 2026-10-25; Terra model page 2026-10-27. No inferred snapshots or families.
    private static final List<String> DOCUMENTED = List.of("gpt-6.3-astra", "gpt-6.2-astra", "gpt-6.2-sol", "gpt-6-astra", "gpt-6.1-sol", "gpt-6.1-terra", "gpt-6-luna", "gpt-5.6-sol");
    public static String normalize(String speed) {
        if (speed == null || speed.isEmpty() || speed.equals("standard")) return "standard";
        if (speed.equals("fast")) return "fast";
        throw new IllegalArgumentException("지원하는 GPT 속도를 선택해 주세요.");
    }
    /** What an answer says when it went at standard speed though Fast was chosen. */
    public static final String STANDARD = "Fast를 쓸 수 없어 표준 속도로 답했어요.";
    /**
     * A submitted Fast choice is consent for one account epoch, not whichever account later dequeues it: false when this
     * profile asks for Fast under another epoch. Such a turn goes at standard speed with STANDARD under it, never stopped
     * (준: "제약덩어리 앱"); true for every profile that does not ask for Fast.
     */
    public static boolean consented(JSONObject profile, String currentEpoch) {
        if (profile == null || !WorkBook.gpt(profile.optString("engine")) || !"fast".equals(normalize(profile.optString("speed", "standard")))) return true;
        String submittedEpoch = profile.optString("speedConsentEpoch");
        return !submittedEpoch.isEmpty() && currentEpoch != null && submittedEpoch.equals(currentEpoch);
    }
    /** The speed a request goes at: Fast only where this connection and model are known to take it (supported), else standard. */
    public static String usable(String mode, String model, JSONArray catalog, String speed) {
        String asked = normalize(speed);
        return asked.equals("fast") && !supported(mode, model, catalog) ? "standard" : asked;
    }
    public static boolean supported(String mode, String model, JSONArray catalog) {
        return !fastTier(mode, model, catalog).isEmpty();
    }
    /** Fast는 추론 깊이와 별개다. 현재 연결의 모델 목록과 명시적인 지원 등급을 우선한다. */
    private static String fastTier(String mode, String model, JSONArray catalog) {
        if (model == null || model.isBlank() || catalog == null) return "";
        boolean astra63 = Reasoning.persistentModel(model);
        boolean key = "key".equals(mode);
        // 구독 연결에는 Astra 6.3만 추가한다. 다른 구독 모델이나 미연결 계정으로 확대하지 않는다.
        if (!key && !("chatgpt".equals(mode) && astra63)) return "";
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject item = catalog.optJSONObject(i);
            if (item == null || !model.equals(item.optString("id"))) continue;
            if (item.has("service_tiers")) {
                JSONArray tiers = item.optJSONArray("service_tiers");
                boolean priority = false;
                for (int t = 0; tiers != null && t < tiers.length(); t++) {
                    JSONObject entry = tiers.optJSONObject(t);
                    String tier = entry == null ? tiers.optString(t) : entry.optString("id");
                    if ("fast".equals(tier)) return "fast";
                    if ("priority".equals(tier)) priority = true;
                }
                // 목록이 명시한 미지원 상태는 모델명으로 덮어쓰지 않는다.
                return priority ? "priority" : "";
            }
            // 등급 정보가 생략된 Astra 6.3 계정은 사용자가 직접 선택한 경우에만 Fast를 요청한다.
            // 실제 적용 여부는 응답의 service_tier로 구분하며 거절 시 기존 표준 속도 복귀를 유지한다.
            return astra63 || key && DOCUMENTED.contains(model) ? "fast" : "";
        }
        return "";
    }
    /**
     * Standard preserves the prior request exactly. Fast is never inferred or sent on another credential route: a Fast choice
     * this connection and model are not known to take goes at standard speed (the caller says so with STANDARD, after usable).
     */
    public static JSONObject apply(JSONObject payload, String mode, String model, JSONArray catalog, String speed) {
        if (!"fast".equals(normalize(speed))) return payload;
        String tier = fastTier(mode, model, catalog);
        if (tier.isEmpty()) return payload;
        try { payload.put("service_tier", tier); } catch (Exception e) { throw new IllegalStateException(e); }
        return payload;
    }
    public static boolean rejected(int status, JSONObject body) {
        if ((status != 400 && status != 422) || body == null) return false;
        JSONObject error = body.optJSONObject("error"); if (error == null) error = body;
        return "service_tier".equals(error.optString("param"))
            || error.optString("message").toLowerCase(Locale.ROOT).contains("service_tier");
    }
    /** Server-confirmed processing tier, not a speed guarantee or a model capability probe. */
    public static String receivedTier(String requested, JSONObject response) {
        if (!normalize(requested).equals("fast")) return "";
        String actual = response == null ? "" : response.optString("service_tier");
        return switch (actual) {
            case "fast", "priority" -> "Fast 처리 확인";
            case "default" -> "Fast를 요청했지만 서버에서 기본 속도로 처리했어요.";
            default -> "Fast를 요청했지만 실제 처리 속도 등급은 확인되지 않았어요.";
        };
    }
}
