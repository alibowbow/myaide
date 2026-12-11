package dev.jun.gyeot.core;

/**
 * What to do with a decision's answer, from what this phone has measured of the model that gave it (준, 2026-12-09: "DecisionPhone
 * .CONFIDENT = 0.55라는 공통 임계값에 전적으로 의존하지 않는다", "동일한 80% 확률이 모델마다 동일한 정확도를 의미한다고 가정하지
 * 않는다"). The model's own share is read through its calibration for this task (ModelIntelligenceProfile.Calibration: never
 * raised, lowered where its labelled trials and verified real outcomes were right less often than it claimed), then:
 *
 * EXECUTE: sure enough for the task's risk. OTHER_MODEL: the model claimed enough but its record says the claim is not worth it
 * here, and another eligible route is left. REOBSERVE: a screen step not sure enough, close to it, not yet looked at again: read
 * the screen once more and ask again. ASK_USER: a high-risk decision not sure enough (never done on the model's word). LLM: the
 * rest (the caller hands the step to its language model, as before).
 *
 * Whether an action may be done at all (paying, sending, deleting) is never decided here: AutomationGate and each caller's own
 * confirmations enforce that, whatever a model's confidence. Plain Java.
 */
public final class DecisionPolicy {
    private DecisionPolicy() {}

    public enum Next { EXECUTE, REOBSERVE, OTHER_MODEL, LLM, ASK_USER }

    /**
     * A request's mark that its screen was read again for this step (DecisionPhone.Model sets it after a REOBSERVE): the router
     * takes it off before any model sees the request.
     */
    public static final String REOBSERVED = "_reobserved";
    /** A routine decision acts at DecisionPhone.CONFIDENT as before; a high-risk one needs this. */
    public static final double HIGH_RISK = 0.8;
    /** A screen step this far under its threshold is looked at again once before it is handed on. */
    public static final double REOBSERVE_BAND = 0.2;

    public record Verdict(Next next, double calibrated, double threshold, String why) {
        public String key() { return next.name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static double threshold(String risk) {
        return DecisionTaskTypes.HIGH.equals(risk) ? HIGH_RISK : DecisionPhone.CONFIDENT;
    }

    /**
     * reported: the model's own share (NaN: it gave none). calibration: this model's for this task, or null (nothing measured:
     * its word stands). moreRoutes: another eligible route is left in this decision. screen: the task reads a screen that may
     * still be changing. reobserved: the screen was read again for this step already.
     */
    public static Verdict next(
            double reported,
            ModelIntelligenceProfile.Calibration calibration,
            String risk,
            boolean moreRoutes,
            boolean screen,
            boolean reobserved) {
        double t = threshold(risk);
        if (!Double.isFinite(reported)) return new Verdict(Next.EXECUTE, reported, t, "확신도 없음 · 호출한 쪽 규칙대로");
        double c = calibration == null ? reported : calibration.apply(reported);
        if (c >= t) return new Verdict(Next.EXECUTE, c, t, calibration == null ? "확신 충분" : "보정 후에도 충분");
        boolean high = DecisionTaskTypes.HIGH.equals(risk);
        if (reported >= t) {
            // The model claimed enough; its own record for this task says that claim is right less often.
            if (moreRoutes) return new Verdict(Next.OTHER_MODEL, c, t, "이 모델의 실측 정확도로 보정하니 부족 · 다른 모델로");
            if (screen && !reobserved && !high) return new Verdict(Next.REOBSERVE, c, t, "보정하니 부족 · 화면을 다시 보고 한 번 더");
            return new Verdict(high ? Next.ASK_USER : Next.LLM, c, t, high ? "보정하니 부족 · 사용자 확인" : "보정하니 부족 · 기존 AI로");
        }
        if (screen && !reobserved && !high && reported >= t - REOBSERVE_BAND)
            return new Verdict(Next.REOBSERVE, c, t, "확신 조금 부족 · 화면을 다시 보고 한 번 더");
        return new Verdict(high ? Next.ASK_USER : Next.LLM, c, t, high ? "확신 부족 · 사용자 확인" : "확신 부족 · 기존 AI로");
    }
}
