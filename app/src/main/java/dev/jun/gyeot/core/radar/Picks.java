package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 추천 종목 (준: "테마분석기반으로 추천종목도 보여줘 순위매겨서", 2026-12-03): the watched themes' stocks ranked by one rule over
 * what the radar already measured, on 100 points:
 *   테마 40 — the theme's 발화 score, weighed by where it is in its life (early flow and ignition full, leading less, overheated,
 *             distribution and decline little);
 *   연결 20 — how the stock is tied to the theme (direct, core supplier … speculative) and whether that tie is sourced;
 *   수급 40 — the stock's own flow: 20- and 5-day excess over SPY, relative volume, trend (20/50-day lines), a breakout, shrunk
 *             when numbers are missing;
 *   가감     — its role in the theme (first mover, price or money leader, core technology, late spreader, neglected), other strong
 *             themes it is in, and what argues against it now (overextended, thin trading, filings' dilution risk, wild swings).
 * A stock in several themes counts once, under the theme that scores it highest; penny stocks and a theme's substitutes are left
 * out. Each pick says why, what is against it, how sure the data lets it be, and its parts. Not a forecast and not advice: the rule
 * is fixed by hand (the backtest does not tune it), and nothing is bought or sold. Plain Java (tools/MetaRadarRegression).
 */
public final class Picks {
    private Picks() {}

    public static final String METHOD = "테마 40 (발화 점수 × 생애 단계) + 연결 20 (관계 × 출처 확인) + 수급 40 (SPY 대비 20일·5일, 상대 거래량, 추세, 돌파) ± 역할·여러 테마·위험 · 손으로 정한 규칙이고 백테스트로 맞추지 않았어요 · 투자 권유가 아니에요";
    public static final int TOP = 30;

    /** How much of the theme's 발화 counts at each stage of its life: early is what the radar is for, late is a risk. */
    static final Map<String, Double> STAGE = Map.ofEntries(Map.entry("EARLY_FLOW", 1.0), Map.entry("IGNITION", 1.0), Map.entry("SPREAD", 0.95),
            Map.entry("REACTIVATED", 0.9), Map.entry("LEADING", 0.8), Map.entry("LATENT", 0.6), Map.entry("UNDISCOVERED", 0.55),
            Map.entry("OVERHEATED", 0.45), Map.entry("DORMANT", 0.3), Map.entry("DISTRIBUTION", 0.25), Map.entry("DECLINE", 0.15));
    static final Map<String, Double> TIE = Map.of("direct", 1.0, "core_supplier", 0.95, "supply_chain", 0.8, "customer", 0.6, "indirect", 0.5,
            "competitor", 0.35, "speculative", 0.25, "unverified", 0.3);
    static final Map<String, Double> SOURCED = Map.of("official", 1.0, "ai_sourced", 0.95, "seed", 0.75);
    static final Map<String, Double> ROLE = Map.of("price_leader", 5.0, "first_mover", 4.0, "dollar_leader", 3.0, "core_tech", 3.0,
            "late_spreader", 2.0, "neglected", 2.0, "institutional", 1.0, "speculative", -5.0);
    static final List<String> LEADS = List.of("price_leader", "first_mover", "dollar_leader", "institutional"), CATCHUP = List.of("late_spreader", "neglected");
    static final List<String> LATE = List.of("OVERHEATED", "DISTRIBUTION", "DECLINE");

    public static final class Pick {
        public String symbol = "", theme = "", themeName = "", group = "", state = "", stateLabel = "", relation = "", verified = "", confidence = "보통";
        public double score, themePart, tiePart, flowPart, adjust, emerging = Double.NaN, coverage;
        public boolean estimated, candidate;
        public Quant.Metrics q;
        public double cap = Double.NaN;
        public final List<String> roles = new ArrayList<>(), why = new ArrayList<>(), risks = new ArrayList<>();
        /** The other themes it is in: id → name. */
        public final Map<String, String> also = new LinkedHashMap<>();
        /** leader, catchup or "" (the page's 주도 · 후발 filter). */
        public String kind() {
            for (String r : roles) if (LEADS.contains(r)) return "leader";
            for (String r : roles) if (CATCHUP.contains(r)) return "catchup";
            return "";
        }
        public JSONObject toJson(String name) {
            JSONObject o = new JSONObject();
            Bars.put(o, "symbol", symbol); Bars.put(o, "name", name == null ? "" : name); Bars.put(o, "score", r1(score));
            Bars.put(o, "parts", ThemeMath.Jsonish.obj("theme", r1(themePart), "tie", r1(tiePart), "flow", r1(flowPart), "adjust", r1(adjust)));
            Bars.put(o, "theme", theme); Bars.put(o, "theme_name", themeName); Bars.put(o, "group", group); Bars.put(o, "candidate", candidate);
            Bars.put(o, "state", state); Bars.put(o, "state_label", stateLabel); Bars.put(o, "estimated", estimated); Bars.put(o, "emerging", Bars.num(r1(emerging)));
            Bars.put(o, "relation", relation); Bars.put(o, "relation_label", ThemeBook.relationLabel(relation));
            Bars.put(o, "verified", verified); Bars.put(o, "verified_label", ThemeBook.VERIFIED_LABELS.getOrDefault(verified, verified));
            Bars.put(o, "roles", new JSONArray(roles)); Bars.put(o, "kind", kind());
            Bars.put(o, "why", new JSONArray(why)); Bars.put(o, "risks", new JSONArray(risks));
            JSONArray a = new JSONArray();
            for (Map.Entry<String, String> e : also.entrySet()) a.put(ThemeMath.Jsonish.obj("id", e.getKey(), "name", e.getValue()));
            Bars.put(o, "also", a);
            Bars.put(o, "confidence", confidence); Bars.put(o, "coverage", Math.round(coverage * 100) / 100.0);
            if (q != null) {
                Bars.put(o, "close", Bars.num(q.close)); Bars.put(o, "ex5", Bars.num(q.exSpy5)); Bars.put(o, "ex20", Bars.num(q.exSpy20));
                Bars.put(o, "rel_vol", Bars.num(q.relVolume)); Bars.put(o, "dollar", Bars.num(q.dollarVolume));
            }
            Bars.put(o, "cap", Bars.num(cap));
            return o;
        }
    }

    /** What went into a ranking: the picks, best first, and what could not be ranked. */
    public record Ranking(List<Pick> picks, int considered, int noQuote, int penny, int thinThemes) {}

    /**
     * The ranking for a run. memberRisk: filings' risk per symbol (0..1, risk.json), caps: market caps where known. now picks the
     * memberships in force.
     */
    public static Ranking rank(Radar.Run r, Map<String, Double> memberRisk, Map<String, Double> caps, long now) {
        return rank(r, memberRisk, caps, now, TOP);
    }
    /** The same, keeping up to `limit` picks (환승 분석 reads every ranked stock: A and B may sit below the 30 shown). */
    public static Ranking rank(Radar.Run r, Map<String, Double> memberRisk, Map<String, Double> caps, long now, int limit) {
        Map<String, Pick> best = new HashMap<>();
        Map<String, List<Pick>> every = new HashMap<>();
        int noQuote = 0, penny = 0, thinThemes = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Radar.ThemeView v : r.themes) {
            double emerging = v.score("emerging");
            if (!Bars.good(emerging)) { thinThemes++; continue; }
            String state = v.track == null ? "UNDISCOVERED" : v.track.state.name();
            boolean candidate = "candidate".equals(v.theme.status);
            double stage = STAGE.getOrDefault(state, 0.5) * (candidate ? 0.85 : 1);
            double crowding = v.score("crowding");
            for (ThemeBook.Membership m : v.theme.active(now)) {
                if ("substitute".equals(m.relation)) continue;
                seen.add(m.symbol);
                Quant.Metrics q = v.snap.metrics.get(m.symbol);
                if (q == null) { noQuote++; continue; }
                if (q.penny) { penny++; continue; }
                Pick p = new Pick();
                p.symbol = m.symbol; p.theme = v.theme.id; p.themeName = v.theme.name; p.group = v.theme.group; p.candidate = candidate;
                p.state = state; p.stateLabel = v.track == null ? "" : v.track.state.label; p.estimated = v.verdict != null && v.verdict.estimated();
                p.emerging = emerging; p.relation = m.relation; p.verified = m.verified; p.q = q;
                p.cap = caps == null ? Double.NaN : caps.getOrDefault(m.symbol, Double.NaN);
                List<String> roles = v.roles.get(m.symbol);
                if (roles != null) p.roles.addAll(roles);

                p.themePart = 40 * Math.max(0, Math.min(100, emerging)) / 100 * stage;
                p.tiePart = 20 * TIE.getOrDefault(m.relation, 0.3) * SOURCED.getOrDefault(m.verified, 0.75);
                flow(p, q);
                adjust(p, q, memberRisk == null ? Double.NaN : memberRisk.getOrDefault(m.symbol, Double.NaN), state, crowding);
                p.score = clamp(p.themePart + p.tiePart + p.flowPart + p.adjust, 0, 100);
                every.computeIfAbsent(m.symbol, k -> new ArrayList<>()).add(p);
                Pick was = best.get(m.symbol);
                if (was == null || p.score > was.score) best.put(m.symbol, p);
            }
        }
        List<Pick> out = new ArrayList<>();
        for (Pick p : best.values()) {
            // Other themes it is in: named, and strong ones (발화 60 or more) count a little.
            int strong = 0;
            for (Pick o : every.get(p.symbol)) {
                if (o == p) continue;
                p.also.put(o.theme, o.themeName);
                if (Bars.good(o.emerging) && o.emerging >= 60 && !LATE.contains(o.state)) strong++;
            }
            if (strong > 0) { double plus = Math.min(4, 2.0 * strong); p.adjust += plus; p.score = clamp(p.score + plus, 0, 100); }
            reasons(p, strong);
            p.confidence = confidence(p, r.provisional);
            out.add(p);
        }
        out.sort(Comparator.comparingDouble((Pick p) -> -p.score).thenComparingDouble(p -> Bars.good(p.q.exSpy20) ? -p.q.exSpy20 : 1).thenComparing(p -> p.symbol));
        return new Ranking(out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out, seen.size(), noQuote, penny, thinThemes);
    }

    /** 수급 40: each part 0..1 where its number is known, averaged over what is known and shrunk by what is missing. */
    static void flow(Pick p, Quant.Metrics q) {
        double sum = 0, known = 0;
        double[][] parts = {
            {0.35, Bars.good(q.exSpy20) ? clamp((q.exSpy20 + 0.05) / 0.35, 0, 1) : Double.NaN},
            {0.25, Bars.good(q.exSpy5) ? clamp((q.exSpy5 + 0.02) / 0.14, 0, 1) : Double.NaN},
            {0.20, Bars.good(q.relVolume) ? clamp((q.relVolume - 0.8) / 1.7, 0, 1) : Double.NaN},
            {0.10, Bars.good(q.close) && Bars.good(q.sma20) && Bars.good(q.sma50)
                    ? (q.close > q.sma20 ? 0.4 : 0) + (q.close > q.sma50 ? 0.3 : 0) + (q.sma20 > q.sma50 ? 0.3 : 0) : Double.NaN},
            {0.10, q.bars >= 60 ? (q.breakout() ? 1 : 0) : Double.NaN},
        };
        for (double[] part : parts) if (Bars.good(part[1])) { sum += part[0] * part[1]; known += part[0]; }
        p.coverage = known;
        p.flowPart = known <= 0 ? 0 : 40 * (sum / known) * (0.6 + 0.4 * known);
    }

    /** Roles and what argues against the stock now, each said in its risks. */
    static void adjust(Pick p, Quant.Metrics q, double filingRisk, String state, double crowding) {
        double a = 0;
        for (String r : p.roles) a += ROLE.getOrDefault(r, 0.0);
        if (q.overextended) { a -= 10; p.risks.add("단기 과열 (20일선과 크게 벌어짐)"); }
        if (q.thin) { a -= 12; p.risks.add("거래대금 적음"); }
        if (Bars.good(filingRisk) && filingRisk >= 0.2) { a -= 15 * Math.min(1, filingRisk); p.risks.add("공시 위험 (희석·증자 등) " + Math.round(filingRisk * 100) + "%"); }
        if (Bars.good(q.atr14Pct) && q.atr14Pct >= 0.08) { a -= 3; p.risks.add("변동성 큼 (하루 ±" + Math.round(q.atr14Pct * 100) + "%)"); }
        if (Bars.good(q.close) && Bars.good(q.sma50) && q.close < q.sma50) p.risks.add("50일선 아래");
        if (LATE.contains(state)) p.risks.add("테마가 " + p.stateLabel + " 국면");
        else if (Bars.good(crowding) && crowding >= 70) p.risks.add("테마 과열 점수 " + Math.round(crowding));
        if (p.roles.contains("speculative") || "speculative".equals(p.relation) || "unverified".equals(p.relation)) p.risks.add("테마 연관 미확인");
        if (p.estimated) p.risks.add("테마 상태는 추정");
        p.adjust = a;
    }

    static void reasons(Pick p, int strongElsewhere) {
        p.why.add("‘" + p.themeName + "’ 발화 " + Math.round(p.emerging) + (p.stateLabel.isEmpty() ? "" : " · " + p.stateLabel));
        // Its two weightiest roles (the rest are in its detail's roles).
        List<String> ranked = new ArrayList<>();
        for (String r : p.roles) if (ROLE.getOrDefault(r, 0.0) > 0) ranked.add(r);
        ranked.sort(Comparator.comparingDouble((String r) -> -ROLE.getOrDefault(r, 0.0)));
        List<String> roles = new ArrayList<>();
        for (String r : ranked.subList(0, Math.min(2, ranked.size()))) roles.add(Roles.LABELS.getOrDefault(r, r));
        if (!roles.isEmpty()) p.why.add(String.join(" · ", roles));
        Quant.Metrics q = p.q;
        if (Bars.good(q.exSpy20) && q.exSpy20 >= 0.03) p.why.add("20일 SPY 대비 " + pct(q.exSpy20));
        else if (Bars.good(q.exSpy5) && q.exSpy5 >= 0.02) p.why.add("5일 SPY 대비 " + pct(q.exSpy5));
        if (Bars.good(q.relVolume) && q.relVolume >= 1.5) p.why.add("거래량 평소의 " + Math.round(q.relVolume * 10) / 10.0 + "배");
        if (q.bars >= 60 && q.breakout()) p.why.add(q.newHigh252 ? "52주 신고가" : q.newHigh60 ? "60일 신고가" : q.boxBreakout ? "박스권 돌파" : q.downtrendBreak ? "하락 추세선 돌파" : "갭 유지");
        if ("direct".equals(p.relation) || "core_supplier".equals(p.relation))
            p.why.add(ThemeBook.relationLabel(p.relation) + ("official".equals(p.verified) ? " · 공식 자료 확인" : "ai_sourced".equals(p.verified) ? " · 출처 있음" : ""));
        if (strongElsewhere > 0) p.why.add("다른 강한 테마 " + strongElsewhere + "곳에도 속함");
    }

    /** 높음: its numbers mostly there, its tie sourced, the theme's state not estimated, a closed day. 낮음: little of that. */
    static String confidence(Pick p, boolean provisional) {
        boolean sourced = "official".equals(p.verified) || "ai_sourced".equals(p.verified);
        boolean loose = "speculative".equals(p.relation) || "unverified".equals(p.relation);
        if (p.coverage < 0.5 || p.q.thin || p.estimated || !sourced && loose) return "낮음";
        if (p.coverage >= 0.8 && sourced && !provisional && !p.candidate) return "높음";
        return "보통";
    }

    static String pct(double x) { return (x >= 0 ? "+" : "") + Math.round(x * 1000) / 10.0 + "%"; }
    static double r1(double x) { return Bars.good(x) ? Math.round(x * 10) / 10.0 : x; }
    static double clamp(double x, double lo, double hi) { return Math.max(lo, Math.min(hi, x)); }
}
