package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A theme's life stage as a state machine: 미발견 → 잠복 → 초기 수급 이상 → 발화 → 확산 → 시장 주도 → 과열 → 분배 의심 → 쇠퇴 →
 * 휴면 → 재활성화, not only in order (a strong event can take 잠복 straight to 발화; a dormant theme can come back). Every
 * evaluation names the target state and why (with the numbers); a move needs the target to hold for `CONFIRM` evaluations
 * in a row and the current state to have lasted `MIN_DWELL` trading days (hysteresis, so a theme does not flicker), unless
 * the move is a strong jump. Distribution is only ever "suspected" from prices and volumes (marked estimated). Plain Java
 * (tools/MetaRadarRegression).
 */
public final class Lifecycle {
    private Lifecycle() {}

    public enum State {
        UNDISCOVERED("미발견"), LATENT("잠복"), EARLY_FLOW("초기 수급 이상"), IGNITION("발화"), SPREAD("확산"), LEADING("시장 주도"),
        OVERHEATED("과열"), DISTRIBUTION("분배 의심"), DECLINE("쇠퇴"), DORMANT("휴면"), REACTIVATED("재활성화");
        public final String label;
        State(String label) { this.label = label; }
        public static State of(String name) {
            try { return valueOf(name); } catch (Exception e) { return UNDISCOVERED; }
        }
    }

    /**
     * What each state means, when the radar puts a theme in it (evaluate's rules in plain words, the same numbers) and where it
     * usually goes next. The screen's 단계 설명 shows them (준: "발화 확산 과열 등 이런 단계를 설명해주는 란이 없어").
     */
    public record Guide(String meaning, String when, String then) {}
    public static final Map<State, Guide> GUIDE = guide();
    /** How a theme moves between states at all (said under the states). */
    public static final String GUIDE_NOTE = "단계는 마감 시세로 하루 한 번 보고, 같은 쪽을 두 번 연달아 가리키고 지금 단계에 2거래일은 있어야 바뀌어요 (5일 +15%·거래대금 3배 같은 급등은 바로) · "
            + "장중 잠정 계산으로는 바뀌지 않아요 · '추정'은 자료 일부가 빠진 판단 · '발화 점수'는 단계와 다른 점수예요 (막 불붙을 가능성 0~100)";
    private static Map<State, Guide> guide() {
        Map<State, Guide> g = new java.util.EnumMap<>(State.class);
        g.put(State.UNDISCOVERED, new Guide("레이더가 아직 아무 신호도 보지 못한 테마", "처음 감시를 시작했거나 자료가 모자랄 때의 출발점",
                "재료가 생기면 잠복 · 돈이 먼저 들어오면 초기 수급 이상"));
        g.put(State.LATENT, new Guide("재료(정책·기술·계약)는 생겼는데 돈은 아직 안 들어온 상태", "촉매 점수 40 이상 · 거래대금·가격 변화 없음 (미발견·휴면에서만)",
                "거래가 붙으면 초기 수급 이상 · 10거래일 지나 촉매가 20 아래로 식으면 휴면"));
        g.put(State.EARLY_FLOW, new Guide("가격보다 돈이 먼저 움직이는 단계 · 거래대금은 늘었는데 가격은 아직 그대로",
                "거래대금이 평소의 1.3배 이상이거나 거래량이 2배 넘는 종목 2개 이상 · 5일 SPY 대비 −3%~+5% (떨어지며 거래가 많은 건 매도라서 빼요)",
                "가격이 따라오면 발화 · 10거래일 지나도 이어지지 않으면 휴면"));
        g.put(State.IGNITION, new Guide("돈과 가격이 함께 움직이기 시작한 단계",
                "5일 SPY 대비 +5% 이상 · 거래대금 1.5배 이상 · 상대강도가 빨라짐 · 5일에 SPY보다 3% 넘게 오른 종목 2개 이상 (+15%·3배 급등이면 바로)",
                "더 많은 종목으로 번지면 확산 · 이어지지 않으면 휴면이나 쇠퇴"));
        g.put(State.SPREAD, new Guide("테마 안의 여러 종목으로 오름세가 번진 단계",
                "확산 점수 50 이상 · 모멘텀 55 이상 · 5일에 SPY보다 3% 넘게 오른 종목 3개 이상",
                "시장 돈이 몰리면 시장 주도 · 너무 뜨거워지면 과열"));
        g.put(State.LEADING, new Guide("시장 전체의 돈이 몰리는 대표 테마",
                "모멘텀 70 이상 · 확산 60 이상 · 테마 거래대금이 모든 테마 중 상위 20%",
                "쏠림이 심해지면 과열 · 힘이 빠지면 쇠퇴"));
        g.put(State.OVERHEATED, new Guide("너무 빨리, 너무 많이 올라 쏠림이 심한 단계 · 늦게 들어가면 위험",
                "과열·쏠림 점수 75 이상 · 모멘텀 60 이상",
                "거래는 많은데 가격이 멈추면 분배 의심 · 식으면 쇠퇴"));
        g.put(State.DISTRIBUTION, new Guide("오른 뒤 거래는 많은데 가격이 멈추고 오르는 종목이 줄어드는 단계 · 먼저 산 쪽이 파는 것일 수 있어요 (가격·거래량으로 본 추정)",
                "확산·주도·과열 뒤 · 거래대금 1.3배 이상 · 5일 초과수익이 마이너스이거나 상대강도가 느려짐 · 5일 확산이 열흘 전보다 15%p 넘게 줄어듦",
                "대개 쇠퇴"));
        g.put(State.DECLINE, new Guide("오름세가 끝나고 힘이 빠진 단계",
                "오른 뒤(발화·확산·주도·과열·분배 의심·재활성화) · 모멘텀 35 아래 · 20일 SPY 대비 마이너스 · 50일선 위 종목 35% 아래",
                "20거래일 넘게 조용하면 휴면 · 새 촉매나 돈이 오면 재활성화"));
        g.put(State.DORMANT, new Guide("거래도 관심도 줄어 쉬는 단계",
                "쇠퇴 20거래일 넘게 · 거래대금 평소의 0.8배 아래 · 촉매 20 아래 (초기 수급·발화·재활성화가 10거래일 지나도 이어지지 않거나, 잠복의 촉매가 식어도 여기로)",
                "재료가 생기면 잠복 (강하면 재활성화) · 돈과 가격이 함께 오면 재활성화"));
        g.put(State.REACTIVATED, new Guide("쉬던 테마에 다시 불이 붙은 단계",
                "쇠퇴·휴면이던 테마에 촉매 점수 60 이상, 또는 거래대금이 늘며 5일 SPY 대비 +2% 이상",
                "이어지면 확산 · 아니면 다시 휴면"));
        return g;
    }

    /** Evaluations in a row a new state must win before the theme moves (daily evaluations). */
    public static final int CONFIRM = 2;
    /** Trading days a state lasts at least, unless a strong jump. */
    public static final int MIN_DWELL = 2;
    /** Trading days an early flow or ignition gets to carry on before it is called faded. */
    public static final int FADE_DAYS = 10;

    /** States that move the same way: a theme leaning up keeps its count when the target moves further up (발화 → 확산). */
    static int direction(State s) {
        return switch (s) {
            case EARLY_FLOW, IGNITION, SPREAD, LEADING, REACTIVATED -> 1;
            case OVERHEATED, DISTRIBUTION -> 2;
            case DECLINE, DORMANT -> -1;
            default -> 0;
        };
    }

    /** Where a theme is, since when, and the state it is leaning towards. */
    public static final class Track {
        public State state = State.UNDISCOVERED;
        public int since = Integer.MIN_VALUE, lastDay = Integer.MIN_VALUE, evaluations;
        public State leaning = null;
        public int leaningCount;
        public final List<JSONObject> transitions = new ArrayList<>();

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "state", state.name()); Bars.put(o, "since", since); Bars.put(o, "last_day", lastDay); Bars.put(o, "evaluations", evaluations);
            Bars.put(o, "leaning", leaning == null ? null : leaning.name()); Bars.put(o, "leaning_count", leaningCount);
            JSONArray t = new JSONArray();
            for (JSONObject x : transitions) t.put(x);
            Bars.put(o, "transitions", t);
            return o;
        }
        public static Track fromJson(JSONObject o) {
            Track t = new Track();
            if (o == null) return t;
            t.state = State.of(o.optString("state")); t.since = o.optInt("since", Integer.MIN_VALUE); t.lastDay = o.optInt("last_day", Integer.MIN_VALUE);
            t.evaluations = o.optInt("evaluations");
            t.leaning = o.isNull("leaning") || o.optString("leaning").isEmpty() ? null : State.of(o.optString("leaning"));
            t.leaningCount = o.optInt("leaning_count");
            JSONArray a = o.optJSONArray("transitions");
            if (a != null) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) t.transitions.add(a.optJSONObject(i));
            return t;
        }
    }

    /** What an evaluation found: the target, whether it is a strong jump, why, and whether it is only an estimate. */
    public record Verdict(State target, boolean jump, List<String> reasons, boolean estimated) {}

    /**
     * Inputs beyond the snapshot: the scores, the catalyst stats, the theme's rank in dollar volume among all themes (0..1,
     * 1 = most), and how its 5-day breadth compares with 10 days ago (breadthOut5 then, NaN if unknown).
     */
    public record Inputs(ThemeMath.Snapshot snap, Map<String, Scores.Score> scores, Catalysts.Stats catalysts, double dollarRank, double breadth5Before,
                         int daysInState) {}

    static double v(Map<String, Scores.Score> scores, String name) {
        Scores.Score s = scores.get(name);
        return s == null || !s.given() ? Double.NaN : s.value();
    }
    static String pct(double x) { return Bars.good(x) ? String.format(java.util.Locale.ROOT, "%+.1f%%", x * 100) : "—"; }
    static String num(double x) { return Bars.good(x) ? String.format(java.util.Locale.ROOT, "%.1f", x) : "—"; }
    /** Each member's volume multiple counts up to this much in the members' average. */
    static final double EW_CAP = 10;
    static String flowText(double ratio, double ewFlow) {
        return "거래대금 " + num(ratio) + "배 (종목 평균 " + num(ewFlow) + "배)";
    }
    static boolean ge(double x, double t) { return Bars.good(x) && x >= t; }
    static boolean lt(double x, double t) { return Bars.good(x) && x < t; }

    /** The state the numbers point to now, given where the theme is. */
    public static Verdict evaluate(State current, Inputs in) {
        ThemeMath.Snapshot s = in.snap();
        List<String> why = new ArrayList<>();
        if (s == null || !s.has()) {
            boolean latent = in.catalysts() != null && in.catalysts().score() >= 40
                    && (current == State.UNDISCOVERED || current == State.DORMANT || current == State.LATENT);
            if (latent) why.add("시세 자료 없음 · 촉매 점수 " + num(in.catalysts().score()));
            return new Verdict(latent ? State.LATENT : current, false, why, false);
        }
        double momentum = v(in.scores(), "momentum"), breadth = v(in.scores(), "breadth"), crowding = v(in.scores(), "crowding");
        double catalyst = in.catalysts() == null ? 0 : in.catalysts().score();
        double move5 = s.move5(), move20 = s.move20(), ratio = s.dollarRatio;
        int loudMembers = 0, coMovers = 0, rated = 0;
        double relSum = 0;
        for (Quant.Metrics m : s.metrics.values()) {
            if (ge(m.relVolume, 2.0)) loudMembers++;
            if (ge(m.exSpy5, 0.03)) coMovers++;
            if (Bars.good(m.relVolume)) { relSum += Math.min(EW_CAP, m.relVolume); rated++; }
        }
        // the members' average volume multiple (each capped): a small member's 20× day is not drowned by its large-cap peers' dollars
        double ewFlow = rated == 0 ? Double.NaN : relSum / rated;
        double flowRatio = Bars.good(ratio) && Bars.good(ewFlow) ? Math.max(ratio, ewFlow) : Bars.good(ratio) ? ratio : ewFlow;
        boolean wasUp = current.ordinal() >= State.SPREAD.ordinal() && current.ordinal() <= State.DISTRIBUTION.ordinal();
        boolean weakBefore = current == State.DECLINE || current == State.DORMANT;

        // Overheated: crowding very high while momentum is strong.
        if (ge(crowding, 75) && ge(momentum, 60)) {
            why.add("과열 점수 " + num(crowding) + " · 모멘텀 " + num(momentum) + " · 5일 " + pct(s.singleStock ? s.medianRet5 : s.ewRet5));
            return new Verdict(State.OVERHEATED, false, why, false);
        }
        // Distribution suspected: after a run, heavy dollar volume while price stalls and breadth narrows (estimated only).
        if ((wasUp || current == State.OVERHEATED) && ge(ratio, 1.3) && (lt(move5, 0) || lt(s.rsAccel, -0.02))
                && Bars.good(in.breadth5Before()) && Bars.good(s.breadthOut5) && in.breadth5Before() - s.breadthOut5 >= 0.15) {
            why.add("거래대금 " + num(ratio) + "배인데 5일 초과수익 " + pct(move5) + " · 확산 " + pct(in.breadth5Before()) + "→" + pct(s.breadthOut5));
            why.add("가격·거래량으로 본 추정 (매도 주체 확인 아님)");
            return new Verdict(State.DISTRIBUTION, false, why, true);
        }
        // Reactivation: a weak theme with a new catalyst or new flow.
        boolean flow = ge(ratio, 1.3) || loudMembers >= 2 || (ge(ewFlow, 2.0) && ge(s.medianRelVol, 1.1));
        if (weakBefore && (catalyst >= 60 || (flow && ge(move5, 0.02)))) {
            why.add(catalyst >= 60 ? "새 촉매 점수 " + num(catalyst) : flowText(ratio, ewFlow) + " · 5일 초과수익 " + pct(move5));
            return new Verdict(State.REACTIVATED, catalyst >= 60 && flow, why, false);
        }
        // Dormant: long decline, quiet volume, no recent catalyst.
        if (current == State.DECLINE && in.daysInState() >= 20 && lt(ratio, 0.8) && catalyst < 20) {
            why.add("쇠퇴 " + in.daysInState() + "거래일 · 거래대금 " + num(ratio) + "배 · 촉매 " + num(catalyst));
            return new Verdict(State.DORMANT, false, why, false);
        }
        // Decline: after a run, momentum and relative strength gone, few members above their 50-day average.
        if ((wasUp || current == State.REACTIVATED || current == State.IGNITION) && lt(momentum, 35) && lt(move20, 0) && lt(s.breadthAbove50, 0.35)) {
            why.add("모멘텀 " + num(momentum) + " · 20일 초과수익 " + pct(move20) + " · 50일선 위 " + pct(s.breadthAbove50));
            return new Verdict(State.DECLINE, false, why, false);
        }
        // Faded: an early flow, ignition or reactivation that did not carry on (no flow, behind SPY over 20 days) rests.
        boolean early = current == State.EARLY_FLOW || current == State.IGNITION || current == State.REACTIVATED;
        if (early && in.daysInState() >= FADE_DAYS && !flow && lt(move20, 0) && !ge(move5, 0.02)) {
            why.add(current.label + " 뒤 " + in.daysInState() + "거래일 · 수급 이상이 이어지지 않음 · 20일 초과수익 " + pct(move20) + " · 거래대금 " + num(ratio) + "배");
            return new Verdict(State.DORMANT, false, why, false);
        }
        boolean strongJump = ge(move5, 0.15) && ge(flowRatio, 3.0) && coMovers >= 2;
        // Leading: strong momentum and breadth, and among the themes with the most dollar volume.
        if (ge(momentum, 70) && ge(breadth, 60) && ge(in.dollarRank(), 0.8)) {
            why.add("모멘텀 " + num(momentum) + " · 확산 " + num(breadth) + " · 테마 거래대금 상위 " + Math.max(1, Math.round((1 - in.dollarRank()) * 100)) + "%");
            return new Verdict(State.LEADING, false, why, false);
        }
        // Spread: the move has reached most members.
        if (ge(breadth, 50) && ge(momentum, 55) && coMovers >= 3) {
            why.add("확산 " + num(breadth) + " · 모멘텀 " + num(momentum) + " · 5일 3%↑ 초과 종목 " + coMovers + "개");
            if (strongJump) why.add("급등: 5일 초과수익 " + pct(move5) + " · " + flowText(ratio, ewFlow));
            return new Verdict(State.SPREAD, strongJump && current.ordinal() < State.SPREAD.ordinal(), why, false);
        }
        // Ignition: price confirms the flow, relative strength accelerating, more than one member.
        boolean ignition = ge(move5, 0.05) && ge(flowRatio, 1.5) && (ge(s.rsAccel, 0.02) || s.singleStock && ge(s.medianEx5, 0.03)) && coMovers >= 2;
        if (ignition || strongJump) {
            why.add("5일 초과수익 " + pct(move5) + " · " + flowText(ratio, ewFlow) + " · 상대강도 가속 " + pct(s.rsAccel) + " · 동반 종목 " + coMovers + "개");
            if (s.singleStock) why.add("한 종목(" + s.topContributor + ") 쏠림: 중앙값으로 봄");
            return new Verdict(State.IGNITION, strongJump, why, false);
        }
        // Early flow: money before price (price flat, not falling: heavy volume into a falling price is selling, not early buying).
        if (flow && !ge(move5, 0.05) && ge(move5, -0.03)) {
            why.add(flowText(ratio, ewFlow) + " · 거래량 2배↑ 종목 " + loudMembers + "개 · 5일 초과수익 " + pct(move5) + " (가격은 아직)");
            return new Verdict(State.EARLY_FLOW, false, why, false);
        }
        // Latent: a real catalyst, no flow yet, for a theme not yet moving (미발견·휴면). A theme that is moving or past its run and
        // only resting does not go back to 잠복 because it has a catalyst: it stays as it is (below).
        if (catalyst >= 40 && (current == State.UNDISCOVERED || current == State.DORMANT || current == State.LATENT)) {
            why.add("촉매 점수 " + num(catalyst) + " · 수급 변화 없음");
            return new Verdict(State.LATENT, false, why, false);
        }
        // A catalyst that faded (old, refuted) without flow coming: 잠복 rests as 휴면 instead of staying 잠복 for good.
        if (current == State.LATENT && in.daysInState() >= FADE_DAYS && catalyst < 20) {
            why.add("잠복 " + in.daysInState() + "거래일 · 촉매 점수 " + num(catalyst) + "로 줄었고 수급 변화 없음");
            return new Verdict(State.DORMANT, false, why, false);
        }
        // Nothing new: the current state stands (an active theme does not fall back to 미발견 for a quiet day).
        why.add("새 신호 없음");
        return new Verdict(current, false, why, false);
    }

    /**
     * Applies one evaluation for a day to the track. Returns the transition record when the state changed (with from, to,
     * day, reasons, evidence ids, estimated), null otherwise. The same day evaluated twice only refreshes the leaning.
     */
    public static JSONObject step(Track t, int day, int tradingDaysInState, Verdict v, List<String> evidence) {
        boolean newDay = day != t.lastDay;
        if (newDay) t.evaluations++;
        t.lastDay = day;
        if (t.since == Integer.MIN_VALUE) t.since = day;
        if (v.target() == t.state) { t.leaning = null; t.leaningCount = 0; return null; }
        if (v.target() == t.leaning) { if (newDay) t.leaningCount++; }
        else if (t.leaning != null && direction(t.leaning) != 0 && direction(t.leaning) == direction(v.target())) { t.leaning = v.target(); if (newDay) t.leaningCount++; }
        else { t.leaning = v.target(); t.leaningCount = 1; }
        boolean confirmed = t.leaningCount >= CONFIRM && tradingDaysInState >= MIN_DWELL;
        boolean first = t.state == State.UNDISCOVERED && t.transitions.isEmpty() && t.leaningCount >= 1 && v.target() != State.UNDISCOVERED && t.evaluations <= 1;
        if (!(confirmed || v.jump() || first)) return null;
        JSONObject change = new JSONObject();
        Bars.put(change, "from", t.state.name()); Bars.put(change, "to", v.target().name()); Bars.put(change, "day", day);
        Bars.put(change, "reasons", new JSONArray(v.reasons())); Bars.put(change, "evidence", new JSONArray(evidence == null ? List.of() : evidence));
        Bars.put(change, "estimated", v.estimated()); Bars.put(change, "jump", v.jump()); Bars.put(change, "first", first);
        t.state = v.target(); t.since = day; t.leaning = null; t.leaningCount = 0;
        t.transitions.add(change);
        while (t.transitions.size() > 60) t.transitions.remove(0);
        return change;
    }
}
