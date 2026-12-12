package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Each member's role in its theme. The market leader (price, dollar volume, first to move) and the company with the core
 * technology are different questions and are answered separately: price roles come from the bars, the technology role only
 * from a membership whose relation is direct or core supplier and is sourced (a seed from the app's own list is not
 * enough). A laggard is not "the one that rose least": it is a member with a real business link (direct / core supplier /
 * supply chain) whose relative move trails the theme's median while the theme moves. Plain Java (tools/MetaRadarRegression).
 */
public final class Roles {
    private Roles() {}

    public static final Map<String, String> LABELS = labels();
    static Map<String, String> labels() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("first_mover", "최초 발화"); m.put("price_leader", "가격 주도"); m.put("dollar_leader", "거래대금 주도");
        m.put("core_tech", "기술·사업 핵심"); m.put("institutional", "기관 중심 대형주"); m.put("high_beta", "고탄력 중소형주");
        m.put("late_spreader", "후발 확산"); m.put("neglected", "연관성 대비 소외"); m.put("speculative", "투기적 관련주");
        return m;
    }

    public record Member(String symbol, String relation, String verified, double marketCap) {}

    /**
     * Roles for the members with metrics. firstMoveDay: per symbol, the first day in the recent run it beat SPY by 5% over 5
     * days (from History.firstMove), absent if never.
     */
    public static Map<String, List<String>> of(ThemeMath.Snapshot s, List<Member> members, Map<String, Integer> firstMoveDay) {
        Map<String, List<String>> roles = new LinkedHashMap<>();
        for (Member m : members) roles.put(m.symbol(), new ArrayList<>());
        String priceLeader = "", dollarLeader = "", first = "";
        double best20 = -Double.MAX_VALUE, bestDollar = -1; int firstDay = Integer.MAX_VALUE;
        for (Member m : members) {
            Quant.Metrics q = s.metrics.get(m.symbol());
            if (q == null) continue;
            if (Bars.good(q.exSpy20) && q.exSpy20 > best20) { best20 = q.exSpy20; priceLeader = m.symbol(); }
            if (Bars.good(q.avgDollar20) && Bars.good(q.dollarVolume) && q.dollarVolume > bestDollar) { bestDollar = q.dollarVolume; dollarLeader = m.symbol(); }
            Integer d = firstMoveDay == null ? null : firstMoveDay.get(m.symbol());
            if (d != null && d < firstDay) { firstDay = d; first = m.symbol(); }
        }
        if (!first.isEmpty()) roles.get(first).add("first_mover");
        if (!priceLeader.isEmpty() && best20 > 0) roles.get(priceLeader).add("price_leader");
        if (!dollarLeader.isEmpty()) roles.get(dollarLeader).add("dollar_leader");
        boolean themeMoving = Bars.good(s.move5()) && s.move5() > 0.02 || Bars.good(s.move20()) && s.move20() > 0.05;
        for (Member m : members) {
            List<String> r = roles.get(m.symbol());
            boolean linked = m.relation().equals("direct") || m.relation().equals("core_supplier") || m.relation().equals("supply_chain");
            boolean sourced = m.verified().equals("ai_sourced") || m.verified().equals("official");
            if ((m.relation().equals("direct") || m.relation().equals("core_supplier")) && sourced) r.add("core_tech");
            if (m.relation().equals("speculative") || m.relation().equals("unverified")) r.add("speculative");
            Quant.Metrics q = s.metrics.get(m.symbol());
            if (q == null) continue;
            if (Bars.good(m.marketCap()) && m.marketCap() >= 10e9 && !q.thin) r.add("institutional");
            if (Bars.good(m.marketCap()) && m.marketCap() < 2e9 && Bars.good(q.atr14Pct) && q.atr14Pct >= 0.05) r.add("high_beta");
            Integer d = firstMoveDay == null ? null : firstMoveDay.get(m.symbol());
            if (d != null && !m.symbol().equals(first) && d > firstDay && Bars.good(q.exSpy5) && q.exSpy5 > 0) r.add("late_spreader");
            if (themeMoving && linked && Bars.good(q.exSpy20) && Bars.good(s.medianEx20) && q.exSpy20 < s.medianEx20 - 0.05 && !q.thin) r.add("neglected");
        }
        return roles;
    }

    /**
     * Per symbol, the first day within the last `lookback` trading days on which its 5-day excess over SPY reached 5%
     * (a run's first mover). Only bars on or before asOf.
     */
    public static Map<String, Integer> firstMoves(Map<String, Bars> bars, List<String> symbols, Bars spy, int asOf, int lookback) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (spy == null) return out;
        int last = spy.lastAtOrBefore(asOf);
        if (last < 0) return out;
        for (String sym : symbols) {
            Bars b = bars.get(sym);
            if (b == null) continue;
            double[] spyC = Quant.aligned(b, spy);
            int t = b.lastAtOrBefore(asOf);
            for (int i = Math.max(5, t - lookback); i <= t; i++) {
                double e = Quant.excess(b.close, spyC, i, 5);
                if (Bars.good(e) && e >= 0.05) { out.put(sym, b.day[i]); break; }
            }
        }
        return out;
    }
    /** The price leader changed since the last stored roles (theme leadership handed over). */
    public static String leaderOf(Map<String, List<String>> roles) {
        for (Map.Entry<String, List<String>> e : roles.entrySet()) if (e.getValue().contains("price_leader")) return e.getKey();
        return "";
    }
    public static JSONObject json(Map<String, List<String>> roles) {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, List<String>> e : roles.entrySet()) Bars.put(o, e.getKey(), new JSONArray(e.getValue()));
        return o;
    }
}
