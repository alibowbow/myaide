package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Eight separate theme scores, never one number: Emerging, Momentum, Catalyst, Breadth, Sustainability, Crowding, Risk,
 * Confidence. Each is 0..100 from named components; a component whose data is missing is left out and the score says how
 * much of it stood on data (coverage). Under half: no number at all ("자료 부족"), never a confident guess. The weights are a
 * versioned hypothesis (Weights.DEFAULT, "w1"): the backtest lab can compare others, and only the user changes the active
 * set (recorded in the audit log). Plain Java (tools/MetaRadarRegression).
 */
public final class Scores {
    private Scores() {}

    public static final List<String> NAMES = List.of("emerging", "momentum", "catalyst", "breadth", "sustainability", "crowding", "risk", "confidence");
    public static final List<String> LABELS = List.of("발화 가능성", "모멘텀", "촉매", "확산", "지속성", "과열·쏠림", "위험", "신뢰도");
    /** What each score measures, in the screen's words (its 점수 설명), in NAMES' order. */
    public static final List<String> HELP = List.of(
            "테마가 막 불붙을 가능성 (기본 비중): 상대강도 가속·거래대금 이상·새 촉매 각 20%, 종목 확산 15%, 관심도·돌파 각 10%, 덜 과열 5% · 단계 '발화'와는 달라서 이 점수가 높아도 가격이 따라와야 발화가 돼요",
            "SPY보다 얼마나 강하게 올랐나: 20일 초과수익 35%, 60일 초과수익 25%, 50일선 위 종목 20%, 10일 상대강도 변화 20%",
            "재료의 무게: 정책·기술·계약·실적 소식이 출처로 확인될수록, 새것일수록, 확정 단계(법률·예산·조달·계약)일수록 높아요",
            "몇 종목이 같이 오르나: 20일·5일에 SPY를 이긴 종목 비율, 50일선 위, 신고가, 함께 움직이는 종목 · 한 종목만 오르면 낮춰요",
            "오래갈 힘: 확정 촉매 비율, 독립 출처 수, 확산이 20일 동안 이어졌는지, 대형주 합류, 120일 추세",
            "너무 빨리 몰렸나: 5일 급등 30%, 거래량 폭증 25%, 20일선과 벌어짐 25%, 20일 급등 20% (관심도를 알면 10만큼 더해 나눠요) · 높을수록 늦게 들어가는 위험",
            "종목 쪽 위험: 거래대금 적음·$1 미만·단기 과열·큰 변동성(70%)과 공시로 본 희석 위험(30%, 공시를 읽은 종목만) · 높을수록 나빠요",
            "이 판단을 얼마나 믿을 수 있나: 시세 있는 종목 비율, 테마 관계 확인, 촉매 확인, 자료의 신선도, 다른 점수의 데이터 비율");
    /** Below this share of its components on data, a score is not given. */
    public static final double MIN_COVERAGE = 0.5;

    /** The Emerging score's component weights: an initial hypothesis, versioned, to be checked by backtests. */
    public record Weights(String id, Map<String, Double> emerging) {
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "id", id); Bars.put(o, "emerging", new JSONObject(emerging));
            return o;
        }
        public static Weights fromJson(JSONObject o) {
            if (o == null) return DEFAULT;
            Map<String, Double> m = new LinkedHashMap<>();
            JSONObject e = o.optJSONObject("emerging");
            for (String k : DEFAULT.emerging().keySet()) m.put(k, e == null ? DEFAULT.emerging().get(k) : e.optDouble(k, DEFAULT.emerging().get(k)));
            return new Weights(o.optString("id", "custom"), m);
        }
    }
    public static final Weights DEFAULT = new Weights("w1", ordered(
            "rs_accel", 0.20, "dollar_anomaly", 0.20, "breadth", 0.15, "catalyst", 0.20, "attention", 0.10, "breakout", 0.10, "not_hot", 0.05));
    public static final List<String> EMERGING_PARTS = List.of("rs_accel", "dollar_anomaly", "breadth", "catalyst", "attention", "breakout", "not_hot");
    public static final List<String> EMERGING_LABELS = List.of("상대강도 가속", "거래대금 이상", "종목 확산", "신규 촉매", "관심도 증가", "기술적 돌파", "비과열");

    public record Score(String name, Double value, double coverage, Map<String, Double> parts) {
        public boolean given() { return value != null; }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "name", name); Bars.put(o, "value", value == null ? null : Math.round(value * 10) / 10.0);
            Bars.put(o, "coverage", Math.round(coverage * 100) / 100.0);
            JSONObject p = new JSONObject();
            for (Map.Entry<String, Double> e : parts.entrySet()) Bars.put(p, e.getKey(), e.getValue() == null ? null : Math.round(e.getValue() * 1000) / 1000.0);
            Bars.put(o, "parts", p);
            return o;
        }
    }

    /** What the scores read besides the theme's own numbers. attention: 0..1 rise in interest, NaN when not measured. */
    public record Context(Catalysts.Stats catalysts, double attention, double membershipVerified, double dataAge, Map<String, Double> memberRisk,
                          double breadthOut20Avg) {}

    public static Map<String, Score> of(ThemeMath.Snapshot s, Context c, Weights w) {
        Map<String, Score> out = new LinkedHashMap<>();
        Score crowding = crowding(s, c);
        out.put("emerging", emerging(s, c, w, crowding));
        out.put("momentum", momentum(s));
        out.put("catalyst", catalyst(c));
        out.put("breadth", breadth(s));
        out.put("sustainability", sustainability(s, c));
        out.put("crowding", crowding);
        out.put("risk", risk(s, c));
        out.put("confidence", confidence(s, c, out));
        return out;
    }

    // linear, clamped to 0..1; NaN stays NaN
    static double lin(double x, double lo, double hi) {
        if (!Bars.good(x)) return Double.NaN;
        return Math.max(0, Math.min(1, (x - lo) / (hi - lo)));
    }
    static Score blend(String name, Object... partsAndWeights) {
        Map<String, Double> parts = new LinkedHashMap<>();
        double sum = 0, weight = 0, total = 0;
        for (int i = 0; i < partsAndWeights.length; i += 3) {
            String key = (String) partsAndWeights[i];
            double v = (Double) partsAndWeights[i + 1], wt = (Double) partsAndWeights[i + 2];
            total += wt;
            if (Bars.good(v)) { parts.put(key, v); sum += v * wt; weight += wt; } else parts.put(key, null);
        }
        double coverage = total > 0 ? weight / total : 0;
        Double value = coverage >= MIN_COVERAGE && weight > 0 ? 100 * sum / weight : null;
        return new Score(name, value, coverage, parts);
    }

    static Score emerging(ThemeMath.Snapshot s, Context c, Weights w, Score crowding) {
        Map<String, Double> wt = w.emerging();
        double dollar = Double.NaN;
        if (Bars.good(s.dollarRatio) || Bars.good(s.dollarZ)) dollar = Math.max(nz(lin(s.dollarRatio, 1.0, 3.0)), nz(lin(s.dollarZ, 0, 3)));
        double spread = Bars.good(s.breadthOut5) ? 0.6 * lin(s.breadthOut5, 0.3, 0.8) + 0.4 * nz(lin(s.breadthLoud, 0.1, 0.5)) : Double.NaN;
        if (s.singleStock && Bars.good(spread)) spread *= 0.5;
        double catalyst = c.catalysts() != null && c.catalysts().any() ? c.catalysts().score() / 100 : Double.NaN;
        double notHot = crowding.given() ? 1 - crowding.value() / 100 : Double.NaN;
        // RS acceleration read from the median member when one stock carries the theme.
        double accel = s.rsAccel;
        if (s.singleStock) accel = Bars.good(s.medianEx5) ? s.medianEx5 / 5 : Double.NaN;
        return blend("emerging",
                "rs_accel", lin(accel, 0, 0.06), wt.get("rs_accel"),
                "dollar_anomaly", dollar, wt.get("dollar_anomaly"),
                "breadth", spread, wt.get("breadth"),
                "catalyst", catalyst, wt.get("catalyst"),
                "attention", c.attention(), wt.get("attention"),
                "breakout", lin(s.breakoutShare, 0, 0.5), wt.get("breakout"),
                "not_hot", notHot, wt.get("not_hot"));
    }
    static Score momentum(ThemeMath.Snapshot s) {
        return blend("momentum",
                "ex_spy20", lin(s.move20(), -0.05, 0.25), 0.35,
                "ex_spy60", lin(s.exSpy60, -0.10, 0.50), 0.25,
                "above_sma50", lin(s.breadthAbove50, 0.3, 0.9), 0.20,
                "rs_change10", lin(s.rsChange10, -0.05, 0.15), 0.20);
    }
    static Score catalyst(Context c) {
        double v = c.catalysts() != null && c.catalysts().any() ? c.catalysts().score() / 100 : Double.NaN;
        return blend("catalyst", "catalysts", v, 1.0);
    }
    static Score breadth(ThemeMath.Snapshot s) {
        Score b = blend("breadth",
                "out20", lin(s.breadthOut20, 0.2, 0.8), 0.30,
                "out5", lin(s.breadthOut5, 0.2, 0.8), 0.25,
                "above_sma50", lin(s.breadthAbove50, 0.2, 0.9), 0.20,
                "new_highs", lin(s.breadthNewHigh, 0, 0.4), 0.15,
                "co_move", lin(s.coMove, 0, 0.7), 0.10);
        if (s.singleStock && b.given()) return new Score(b.name(), b.value() * 0.6, b.coverage(), b.parts());
        return b;
    }
    static Score sustainability(ThemeMath.Snapshot s, Context c) {
        double hard = c.catalysts() != null && c.catalysts().count() > 0 ? lin(c.catalysts().hardShare(), 0, 0.6) : Double.NaN;
        double independent = c.catalysts() != null && c.catalysts().count() > 0 ? lin(c.catalysts().independent(), 1, 6) : Double.NaN;
        return blend("sustainability",
                "hard_catalysts", hard, 0.25,
                "independent_sources", independent, 0.10,
                "breadth_persistence", lin(c.breadthOut20Avg(), 0.2, 0.7), 0.25,
                "large_cap", s.fresh > 0 ? (s.largeCapJoins ? 1.0 : 0.0) : Double.NaN, 0.15,
                "trend_120", lin(s.exSpy120, -0.1, 0.6), 0.25);
    }
    static Score crowding(ThemeMath.Snapshot s, Context c) {
        return blend("crowding",
                "ret5_hot", lin(s.singleStock ? s.medianRet5 : s.ewRet5, 0.05, 0.40), 0.30,
                "rel_volume", lin(s.medianRelVol, 1.5, 5.0), 0.25,
                "above_sma20", lin(s.medianSma20Gap, 0.10, 0.60), 0.25,
                "ret20_hot", lin(s.singleStock ? s.medianRet20 : s.ewRet20, 0.20, 1.00), 0.20,
                "attention", c.attention(), 0.10);
    }
    /**
     * Risk: each fresh member's market risk (thin trading, sub-$1, overextended, wild ranges) and, where its SEC filings were read,
     * its dilution risk, weighted by the index weights. A member whose filings were not read is not counted as safe from dilution
     * (it was: the unread ones added 0); what was read shows in filings_read (the weighted share of members read) and in the
     * coverage. Its parts are named for what they are (the first was "members", shown as 종목 수).
     */
    static Score risk(ThemeMath.Snapshot s, Context c) {
        double sum = 0, wsum = 0, dil = 0, dilW = 0;
        for (Map.Entry<String, Quant.Metrics> e : s.metrics.entrySet()) {
            Quant.Metrics m = e.getValue();
            double market = (0.2 * (m.thin ? 1 : 0) + 0.15 * (m.penny ? 1 : 0) + 0.2 * (m.overextended ? 1 : 0) + 0.15 * nz(lin(m.atr14Pct, 0.04, 0.15))) / 0.7;
            double dilution = c.memberRisk() == null ? Double.NaN : c.memberRisk().getOrDefault(e.getKey(), Double.NaN);
            double w = s.weights.getOrDefault(e.getKey(), 0.0);
            if (w <= 0) w = 1.0 / Math.max(1, s.metrics.size());
            sum += market * w; wsum += w;
            if (Bars.good(dilution)) { dil += Math.max(0, Math.min(1, dilution)) * w; dilW += w; }
        }
        double market = wsum > 0 ? sum / wsum : Double.NaN, read = wsum > 0 ? dilW / wsum : 0;
        Score b = blend("risk", "market_risk", market, 0.7, "dilution", dilW > 0 ? dil / dilW : Double.NaN, 0.3);
        Map<String, Double> parts = new LinkedHashMap<>(b.parts());
        parts.put("filings_read", read);
        return new Score("risk", b.value(), Bars.good(market) ? 0.7 + 0.3 * read : 0, parts);
    }
    static Score confidence(ThemeMath.Snapshot s, Context c, Map<String, Score> others) {
        double data = s.members > 0 ? (double) s.fresh / s.members : 0;
        double fresh = Bars.good(c.dataAge()) ? 1 - lin(c.dataAge(), 1, 5) : Double.NaN; // trading days since the last bar
        double catalystsChecked = c.catalysts() != null && c.catalysts().count() > 0 ? c.catalysts().verifiedShare() : Double.NaN;
        double coverage = 0; int n = 0;
        for (Map.Entry<String, Score> e : others.entrySet()) if (!e.getKey().equals("confidence")) { coverage += e.getValue().coverage(); n++; }
        Score sc = blend("confidence",
                "members_with_data", data, 0.30,
                "membership_verified", c.membershipVerified(), 0.20,
                "catalysts_verified", catalystsChecked, 0.15,
                "data_fresh", fresh, 0.15,
                "scores_coverage", n > 0 ? coverage / n : Double.NaN, 0.20);
        // Confidence is always given: when little stands on data, that low number is the answer.
        double v = 0, wt = 0;
        double[] weights = {0.30, 0.20, 0.15, 0.15, 0.20};
        int i = 0;
        for (Double part : sc.parts().values()) { v += (part == null ? 0 : part) * weights[i]; wt += weights[i]; i++; }
        return new Score("confidence", 100 * v / wt, 1.0, sc.parts());
    }

    static double nz(double x) { return Bars.good(x) ? x : 0; }
    static Map<String, Double> ordered(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Double) kv[i + 1]);
        return m;
    }

    public static JSONObject json(Map<String, Score> scores) {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Score> e : scores.entrySet()) Bars.put(o, e.getKey(), e.getValue().toJson());
        return o;
    }
    /** The change of each given score against an earlier set (null where either side has none). */
    public static Map<String, Double> deltas(Map<String, Score> now, JSONObject before) {
        Map<String, Double> d = new LinkedHashMap<>();
        for (String k : NAMES) {
            Score s = now.get(k);
            JSONObject b = before == null ? null : before.optJSONObject(k);
            if (s == null || !s.given() || b == null || b.isNull("value")) { d.put(k, null); continue; }
            d.put(k, s.value() - b.optDouble("value"));
        }
        return d;
    }
    public static List<String> missing(Score s) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : s.parts().entrySet()) if (e.getValue() == null) out.add(e.getKey());
        return out;
    }
    public static JSONArray labels() {
        JSONArray a = new JSONArray();
        for (int i = 0; i < NAMES.size(); i++) a.put(ThemeMath.Jsonish.obj("id", NAMES.get(i), "label", LABELS.get(i), "help", HELP.get(i)));
        return a;
    }
}
