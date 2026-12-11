package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Early discovery (Meta Radar §1): signs that money is starting to come into stocks before their prices have moved much,
 * searched over the whole market's panel (Panel: every listed stock's closed sessions, built by the app), not only the themes.
 * Every move is measured against the stock's own usual volatility and against the market (residual returns: the day's return
 * less beta × SPY's), so a 4% day of a stock that moves 1% a day counts more than a 10% day of one that moves 10%. The signals:
 * dollar volume rising before the price (accumulation), residual drift of a few of its own sigmas, relative strength
 * accelerating (5 days against 20), a quiet stretch (volatility contracted) then volume, a stock long in decline turning, volume
 * against price (heavy trade, flat price), turnover (dollars traded against market cap) high for the whole market, and new
 * mentions in the catalysts. Stocks that already ran (20 days: residual of four sigmas or +60%; 5 days: six sigmas or +40%) are
 * not early: said so.
 * Then stocks whose residual returns and volume move together are grouped (co-movement across industries is what a new theme
 * looks like before it has a name): a pair counts when its correlation passes the 1% significance bound for the days it has,
 * so chance pairs among hundreds of stocks rarely make a group; a stock in a group that has not run yet gets IN_GROUP points. The weights are set by hand, not fitted, and not backtested
 * (METHOD says so on the screen). Plain Java (tools/MetaRadarRegression).
 */
public final class Early {
    private Early() {}

    /** Sessions a stock needs in the panel before it is measured (its own volatility needs that many). */
    public static final int MIN_DAYS = 12;
    /** The recent stretch measured against the base before it. */
    static final int RECENT = 5, BASE = 20, LONG = 40;
    public static final double MIN_PRICE = 1, MIN_DOLLARS = 1e6, CANDIDATE = 35;
    /** Already reflected in the price (not early): these many sigmas or this return over 20 or 5 sessions. */
    public static final double MOVED_Z20 = 4, MOVED_R20 = 0.6, MOVED_Z5 = 6, MOVED_R5 = 0.4;
    static final int POOL = 200, MAX_GROUP = 12;

    public static final String METHOD = "시장 전체 패널(앱이 매일 모은 마감 목록 + 일부 종목의 지난 일봉) · 종목마다 자기 변동성과 시장(SPY) 대비 잔차로 잼 · "
            + "가중치는 손으로 정한 규칙 (백테스트로 맞추지 않음) · 동조화 묶음은 상관이 표본 크기의 1% 유의 기준을 넘는 쌍만";

    /** One stock's measures (NaN where the panel has too few days for it). */
    public record Stock(String symbol, String name, String industry, int days, double last, double dollars, double cap, double beta,
                        double sigma, double z1, double z5, double z20, double dvRatio, double dv1Ratio, double accel, double contraction,
                        boolean neglected, double turnoverPct, int mentions, double r5, double r20, double score, String stage, List<String> why,
                        List<String> themes) {
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "symbol", symbol); Bars.put(o, "name", name); Bars.put(o, "industry", industry); Bars.put(o, "days", days);
            Bars.put(o, "last", r(last, 4)); Bars.put(o, "dollars", r(dollars, 0)); Bars.put(o, "cap", r(cap, 0)); Bars.put(o, "beta", r(beta, 2));
            Bars.put(o, "sigma", r(sigma, 4)); Bars.put(o, "z1", r(z1, 2)); Bars.put(o, "z5", r(z5, 2)); Bars.put(o, "z20", r(z20, 2));
            Bars.put(o, "dv_ratio", r(dvRatio, 2)); Bars.put(o, "dv1_ratio", r(dv1Ratio, 2)); Bars.put(o, "accel", r(accel, 2));
            Bars.put(o, "contraction", r(contraction, 2)); Bars.put(o, "neglected", neglected); Bars.put(o, "turnover_pct", r(turnoverPct, 2));
            Bars.put(o, "mentions", mentions); Bars.put(o, "r5", r(r5, 4)); Bars.put(o, "r20", r(r20, 4)); Bars.put(o, "score", r(score, 1)); Bars.put(o, "stage", stage);
            Bars.put(o, "stage_label", STAGES.getOrDefault(stage, stage)); Bars.put(o, "why", new JSONArray(why)); Bars.put(o, "themes", new JSONArray(themes));
            return o;
        }
    }
    public static final Map<String, String> STAGES = Map.of("early", "초기 신호", "watch", "관찰", "moved", "이미 많이 오름", "none", "");

    /** Stocks moving together: their residual returns and volumes correlated beyond chance. */
    public record Group(String key, List<String> symbols, List<String> industries, int days, double rCrit, double meanR, double meanScore,
                        double r10, double dvRatio, int themed, String mainTheme, boolean crossIndustry, boolean moved, String label) {
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "key", key); Bars.put(o, "symbols", new JSONArray(symbols)); Bars.put(o, "industries", new JSONArray(industries));
            Bars.put(o, "days", days); Bars.put(o, "r_crit", r(rCrit, 2)); Bars.put(o, "mean_r", r(meanR, 2)); Bars.put(o, "mean_score", r(meanScore, 1));
            Bars.put(o, "r10", r(r10, 4)); Bars.put(o, "dv_ratio", r(dvRatio, 2)); Bars.put(o, "themed", themed); Bars.put(o, "main_theme", mainTheme);
            Bars.put(o, "cross_industry", crossIndustry); Bars.put(o, "moved", moved); Bars.put(o, "label", label);
            return o;
        }
    }

    public record Result(int panelDays, int lastDay, int universe, int measured, int tooShort, List<Stock> stocks, List<Group> groups, String note) {
        public List<Stock> candidates() {
            List<Stock> out = new ArrayList<>();
            for (Stock s : stocks) if (s.stage.equals("early")) out.add(s);
            return out;
        }
        public Stock stock(String sym) {
            for (Stock s : stocks) if (s.symbol.equals(sym)) return s;
            return null;
        }
        public JSONObject toJson(int max) {
            JSONObject o = new JSONObject();
            Bars.put(o, "panel_days", panelDays); Bars.put(o, "universe", universe);
            if (lastDay > 0) Bars.put(o, "last_day", java.time.LocalDate.ofEpochDay(lastDay).toString()); Bars.put(o, "measured", measured); Bars.put(o, "too_short", tooShort);
            JSONArray c = new JSONArray(), m = new JSONArray(), g = new JSONArray();
            for (Stock s : stocks) {
                if (s.stage.equals("early") && c.length() < max) c.put(s.toJson());
                else if (s.stage.equals("moved") && m.length() < 12) m.put(s.toJson());
            }
            for (Group x : groups) g.put(x.toJson());
            Bars.put(o, "candidates", c); Bars.put(o, "moved", m); Bars.put(o, "groups", g);
            Bars.put(o, "note", note); Bars.put(o, "method", METHOD);
            return o;
        }
    }
    public static Result none(String why) { return new Result(0, 0, 0, 0, 0, List.of(), List.of(), why); }

    /**
     * The panel measured. market: the last screen (names, industries, caps); spy: SPY's daily bars; themed: symbol → watched
     * themes; mentions: symbol → how many catalysts of the last week name it.
     */
    public static Result run(Panel p, List<Feeds.Listing> market, Bars spy, Map<String, List<String>> themed, Map<String, Integer> mentions) {
        if (p == null || p.size() < MIN_DAYS) return none("시장 전체 패널이 " + (p == null ? 0 : p.size()) + "거래일뿐이에요 · " + MIN_DAYS
                + "거래일이 모이면 계산해요 (마감마다 하루씩 쌓이고, 눈에 띄는 종목은 지난 일봉을 먼저 채워요)");
        int n = p.size();
        double[] m = new double[n];
        for (int i = 0; i < n; i++) m[i] = Double.NaN;
        if (spy != null) for (int i = 1; i < n; i++) {
            int a = spy.indexOn(p.days[i]), b = spy.indexOn(p.days[i - 1]);
            if (a >= 0 && b >= 0) m[i] = spy.close[a] / spy.close[b] - 1;
        }
        Map<String, Feeds.Listing> info = new HashMap<>();
        for (Feeds.Listing l : market) info.put(l.symbol(), l);
        Set<String> skip = Set.of("SPY", "QQQ", "IWM");
        List<Stock> out = new ArrayList<>();
        Map<String, double[]> resid = new HashMap<>(), lv = new HashMap<>();
        int universe = 0, tooShort = 0;
        // turnover: dollars traded today against market cap, as a percentile of the market
        List<Double> turns = new ArrayList<>();
        Map<String, Double> turn = new HashMap<>();
        for (Map.Entry<String, double[]> e : p.close.entrySet()) {
            double[] c = e.getValue(), v = p.volume.get(e.getKey());
            Feeds.Listing l = info.get(e.getKey());
            if (!Bars.good(c[n - 1]) || v == null || !Bars.good(v[n - 1]) || l == null || !Bars.good(l.marketCap()) || l.marketCap() <= 0) continue;
            double t = c[n - 1] * v[n - 1] / l.marketCap();
            turn.put(e.getKey(), t); turns.add(t);
        }
        Collections.sort(turns);
        for (Map.Entry<String, double[]> e : p.close.entrySet()) {
            String sym = e.getKey();
            if (skip.contains(sym)) continue;
            double[] c = e.getValue(), v = p.volume.get(sym);
            Feeds.Listing l = info.get(sym);
            // listed in the last screen (stocks only: a theme's ETF or a ticker gone is not a stock to find), traded that day
            if (l == null || !Bars.good(c[n - 1]) || c[n - 1] < MIN_PRICE || v == null || !Bars.good(v[n - 1]) || c[n - 1] * v[n - 1] < MIN_DOLLARS) continue;
            universe++;
            int days = p.count(sym);
            if (days < MIN_DAYS) { tooShort++; continue; }
            // returns between consecutive panel days the stock has; residual against SPY with its own beta
            double[] r = new double[n], e2 = new double[n], lvol = new double[n];
            for (int i = 0; i < n; i++) { r[i] = Double.NaN; e2[i] = Double.NaN; lvol[i] = Double.NaN; }
            for (int i = 1; i < n; i++) if (Bars.good(c[i]) && Bars.good(c[i - 1]) && c[i - 1] > 0) r[i] = c[i] / c[i - 1] - 1;
            double beta = beta(r, m, Math.max(1, n - LONG));
            for (int i = 1; i < n; i++) if (Bars.good(r[i])) e2[i] = r[i] - (Bars.good(m[i]) ? beta * m[i] : 0);
            int recentFrom = n - RECENT;
            double sigma = sd(e2, Math.max(1, recentFrom - LONG), recentFrom);
            if (!Bars.good(sigma) || sigma <= 0) { tooShort++; continue; }
            sigma = Math.max(sigma, 0.004);
            double z1 = Bars.good(e2[n - 1]) ? e2[n - 1] / sigma : Double.NaN;
            double s5 = sum(e2, recentFrom, n), s10 = sum(e2, n - 10, n), s20 = sum(e2, n - BASE, n);
            double z5 = s5 / (sigma * Math.sqrt(RECENT));
            double z20 = count(e2, n - BASE, n) >= 15 ? s20 / (sigma * Math.sqrt(BASE)) : Double.NaN;
            // dollar volume: the last five sessions against the median of the twenty before
            List<Double> base = new ArrayList<>();
            for (int i = Math.max(0, recentFrom - BASE); i < recentFrom; i++) if (Bars.good(c[i]) && Bars.good(v[i])) base.add(c[i] * v[i]);
            double dvBase = base.size() >= 5 ? median(base) : Double.NaN;
            double dv5 = 0; int k5 = 0;
            for (int i = recentFrom; i < n; i++) if (Bars.good(c[i]) && Bars.good(v[i])) { dv5 += c[i] * v[i]; k5++; }
            double dvRatio = Bars.good(dvBase) && dvBase > 0 && k5 > 0 ? dv5 / k5 / dvBase : Double.NaN;
            double dv1Ratio = Bars.good(dvBase) && dvBase > 0 ? c[n - 1] * v[n - 1] / dvBase : Double.NaN;
            for (int i = 0; i < n; i++) if (Bars.good(c[i]) && Bars.good(v[i]) && Bars.good(dvBase) && dvBase > 0 && v[i] > 0) lvol[i] = Math.log(c[i] * v[i] / dvBase);
            // relative strength accelerating: the last 5 days' residual pace against the 20 days', in sigmas a day
            double accel = Bars.good(s20) && count(e2, n - BASE, n) >= 15 ? (s5 / RECENT - s20 / BASE) / sigma : Double.NaN;
            // a quiet stretch: the residual volatility of the 15 sessions before the recent five against the 20 before those
            double quiet = sd(e2, Math.max(1, recentFrom - 15), recentFrom), older = sd(e2, Math.max(1, recentFrom - 35), recentFrom - 15);
            double contraction = Bars.good(quiet) && Bars.good(older) && older > 0 && count(e2, Math.max(1, recentFrom - 35), recentFrom - 15) >= 10 ? quiet / older : Double.NaN;
            // long in decline: five sessions ago at least 30% under the window's high before it
            double hi = Double.NaN;
            for (int i = 0; i < recentFrom; i++) if (Bars.good(c[i])) hi = Bars.good(hi) ? Math.max(hi, c[i]) : c[i];
            double then = c[Math.max(0, recentFrom - 1)];
            boolean neglected = Bars.good(hi) && Bars.good(then) && then <= 0.7 * hi && days >= 30;
            double r20 = Double.NaN, r5 = Double.NaN;
            int from20 = n - 1 - BASE, from5 = n - 1 - RECENT;
            if (from20 >= 0 && Bars.good(c[from20]) && c[from20] > 0) r20 = c[n - 1] / c[from20] - 1;
            if (from5 >= 0 && Bars.good(c[from5]) && c[from5] > 0) r5 = c[n - 1] / c[from5] - 1;
            Double t = turn.get(sym);
            double tp = t == null || turns.isEmpty() ? Double.NaN : rank(turns, t);
            int mention = mentions == null ? 0 : mentions.getOrDefault(sym, 0);

            List<String> why = new ArrayList<>();
            double score = 0;
            if (Bars.good(dvRatio) && dvRatio > 1) {
                score += Math.min(25, 12 * Math.log(dvRatio));
                if (dvRatio >= 1.5) why.add("거래대금 " + r(dvRatio, 1) + "배 (최근 5일 · 그 전 20일 중앙값 대비)");
            }
            if (Bars.good(z5) && z5 >= 0.8) {
                score += z5 > 3.5 ? 10 : 15 * Math.min(z5, 3) / 3;
                why.add("시장 대비 5일 잔차 " + r(z5, 1) + "σ (평소 하루 " + r(sigma * 100, 1) + "% 움직이는 종목)");
            }
            if (Bars.good(accel) && accel > 0.15) { score += Math.min(15, 7.5 * accel); why.add("상대강도 가속 (최근 5일 속도가 20일 평균의 " + r(accel, 1) + "σ/일 위)"); }
            if (Bars.good(contraction) && contraction < 0.75 && Bars.good(dvRatio) && dvRatio >= 1.5) {
                score += 10; why.add("변동성 수축 (" + Math.round(contraction * 100) + "%) 뒤 거래대금 증가");
            }
            if (neglected && Bars.good(z5) && z5 >= 1) { score += 10; why.add("고점 대비 30% 넘게 빠진 뒤 반등 (패널 기간 안)"); }
            if (Bars.good(dvRatio) && dvRatio >= 1.8 && Bars.good(z5) && Math.abs(z5) < 1) { score += 10; why.add("거래대금은 늘었는데 가격은 아직 평소 범위 (먼저 사는 쪽?)"); }
            if (Bars.good(tp) && tp >= 0.9 && Bars.good(dvRatio) && dvRatio >= 1.5) { score += 5; why.add("시가총액 대비 거래대금 시장 상위 " + Math.max(1, Math.round((1 - tp) * 100)) + "%"); }
            if (mention > 0) { score += Math.min(10, 5 * mention); why.add("최근 1주 촉매 " + mention + "건에 이름이 나옴"); }
            String stage;
            // already reflected: twenty days of four sigmas or +60%, or five days of six sigmas or +40%
            boolean ran20 = (Bars.good(z20) && z20 >= MOVED_Z20) || (Bars.good(r20) && r20 >= MOVED_R20);
            boolean ran5 = (Bars.good(z5) && z5 >= MOVED_Z5) || (Bars.good(r5) && r5 >= MOVED_R5);
            if (ran20 || ran5) {
                stage = "moved";
                why.add(0, "이미 많이 오름 (" + (ran20 ? "20일 " + (Bars.good(r20) ? Math.round(r20 * 100) + "%" : "?") + (Bars.good(z20) ? ", " + r(z20, 1) + "σ" : "")
                        : "5일 " + (Bars.good(r5) ? Math.round(r5 * 100) + "%" : "?") + (Bars.good(z5) ? ", " + r(z5, 1) + "σ" : "")) + ")");
                score = Math.max(0, score - 30);
            }
            else stage = score >= CANDIDATE ? "early" : score >= 20 ? "watch" : "none";
            score = Math.max(0, Math.min(100, score));
            out.add(new Stock(sym, l.name(), l.industry(), days, c[n - 1], c[n - 1] * v[n - 1], l.marketCap(),
                    beta, sigma, z1, z5, z20, dvRatio, dv1Ratio, accel, contraction, neglected, tp, mention, r5, r20, score, stage, why,
                    themed == null ? List.of() : themed.getOrDefault(sym, List.of())));
            resid.put(sym, e2); lv.put(sym, lvol);
        }
        out.sort(Comparator.comparingDouble((Stock s) -> -s.score).thenComparing(Stock::symbol));
        List<Group> groups = groups(out, resid, lv, n);
        out = withGroups(out, groups);
        String note = "패널 " + n + "거래일 · 계산한 종목 " + out.size() + "개" + (tooShort > 0 ? " · 기록이 " + MIN_DAYS + "거래일 안 되는 종목 " + tooShort + "개는 아직 안 셈" : "");
        return new Result(n, p.days[n - 1], universe, out.size(), tooShort, out, groups, note);
    }

    /**
     * Stocks moving together. The pool: the strongest POOL by score that rose (z5 > 0) on more trade (dvRatio > 1.2). A pair is
     * linked when the mean of its residual-return and volume correlations over the last BASE days both have passes the 1%
     * bound for that many days (Fisher z: tanh(2.58/√(n−3))) and its return correlation is positive. A group grows from the
     * strongest stock by adding the stock linked to the most of it (to at least 60% of the members), up to MAX_GROUP; three or
     * more make a group.
     */
    static List<Group> groups(List<Stock> stocks, Map<String, double[]> resid, Map<String, double[]> lv, int n) {
        List<Stock> pool = new ArrayList<>();
        for (Stock s : stocks) {
            if (pool.size() >= POOL) break;
            if (s.score < 20 || !Bars.good(s.z5) || s.z5 <= 0 || !Bars.good(s.dvRatio) || s.dvRatio < 1.2) continue;
            pool.add(s);
        }
        int k = pool.size(), from = Math.max(1, n - BASE);
        double[][] link = new double[k][k];
        int[][] both = new int[k][k];
        for (int i = 0; i < k; i++) for (int j = i + 1; j < k; j++) {
            double[] a = resid.get(pool.get(i).symbol), b = resid.get(pool.get(j).symbol);
            double[] la = lv.get(pool.get(i).symbol), lb = lv.get(pool.get(j).symbol);
            int[] cnt = new int[1];
            double cr = corr(a, b, from, n, cnt), cv = corr(la, lb, from, n, new int[1]);
            both[i][j] = both[j][i] = cnt[0];
            if (cnt[0] < 8 || !Bars.good(cr) || !Bars.good(cv)) continue;
            double crit = Math.tanh(2.58 / Math.sqrt(cnt[0] - 3));
            double sim = (cr + cv) / 2;
            if (cr > 0.2 && sim >= crit) link[i][j] = link[j][i] = sim;
        }
        boolean[] used = new boolean[k];
        List<Group> out = new ArrayList<>();
        for (int seed = 0; seed < k; seed++) {
            if (used[seed]) continue;
            List<Integer> g = new ArrayList<>(List.of(seed));
            while (g.size() < MAX_GROUP) {
                int best = -1; double bestSum = 0; int bestLinks = 0;
                for (int c = 0; c < k; c++) {
                    if (used[c] || g.contains(c)) continue;
                    int links = 0; double sum = 0;
                    for (int x : g) if (link[c][x] > 0) { links++; sum += link[c][x]; }
                    if (links == 0 || links < Math.ceil(0.6 * g.size())) continue;
                    if (links > bestLinks || links == bestLinks && sum > bestSum) { best = c; bestLinks = links; bestSum = sum; }
                }
                if (best < 0) break;
                g.add(best);
            }
            if (g.size() < 3) continue;
            for (int x : g) used[x] = true;
            List<String> syms = new ArrayList<>();
            Set<String> inds = new LinkedHashSet<>();
            Map<String, Integer> themeCount = new LinkedHashMap<>();
            double meanR = 0, meanScore = 0, r10 = 0, dv = 0; int pairs = 0, themed = 0, days = 0; boolean moved = false;
            int movedN = 0;
            for (int a = 0; a < g.size(); a++) {
                Stock s = pool.get(g.get(a));
                syms.add(s.symbol);
                if (!s.industry.isEmpty()) inds.add(s.industry);
                meanScore += s.score; dv += Bars.good(s.dvRatio) ? s.dvRatio : 1;
                if (!s.themes.isEmpty()) { themed++; for (String t : s.themes) themeCount.merge(t, 1, Integer::sum); }
                if (s.stage.equals("moved")) movedN++;
                double[] e = resid.get(s.symbol);
                r10 += sum(e, n - 10, n);
                for (int b = a + 1; b < g.size(); b++) { meanR += link[g.get(a)][g.get(b)]; pairs++; days = Math.max(days, both[g.get(a)][g.get(b)]); }
            }
            int size = g.size();
            String main = "";
            int top = 0;
            for (Map.Entry<String, Integer> e : themeCount.entrySet()) if (e.getValue() > top) { top = e.getValue(); main = e.getKey(); }
            moved = movedN * 2 > size;
            boolean cross = inds.size() >= 2 && maxShare(pool, g) <= 0.6;
            List<String> sorted = new ArrayList<>(syms);
            Collections.sort(sorted);
            String key = "early:" + String.join("+", sorted.subList(0, Math.min(3, sorted.size())));
            String label = "동조화 " + size + "종목" + (cross ? " · 업종 " + inds.size() + "곳에 걸침" : inds.isEmpty() ? "" : " · " + inds.iterator().next());
            out.add(new Group(key, syms, new ArrayList<>(inds), days, Math.tanh(2.58 / Math.sqrt(Math.max(4, days) - 3)), pairs == 0 ? Double.NaN : meanR / pairs,
                    meanScore / size, r10 / size, dv / size, themed, main, cross, moved, label));
        }
        out.sort(Comparator.comparingDouble((Group x) -> -(x.meanScore() * Math.log(x.symbols().size()))));
        return out;
    }
    /** Points for being in a group that has not run yet: moving with others beyond chance is the sign a new theme gives first. */
    public static final double IN_GROUP = 10;
    static List<Stock> withGroups(List<Stock> stocks, List<Group> groups) {
        Map<String, Group> of = new HashMap<>();
        for (Group g : groups) if (!g.moved()) for (String s : g.symbols()) of.putIfAbsent(s, g);
        if (of.isEmpty()) return stocks;
        List<Stock> out = new ArrayList<>(stocks.size());
        for (Stock s : stocks) {
            Group g = of.get(s.symbol);
            if (g == null || s.stage.equals("moved")) { out.add(s); continue; }
            List<String> why = new ArrayList<>(s.why);
            why.add("동조화 묶음에 듦 (" + g.symbols().size() + "종목" + (g.crossIndustry() ? " · 업종 " + g.industries().size() + "곳" : "") + ")");
            double score = Math.min(100, s.score + IN_GROUP);
            out.add(new Stock(s.symbol, s.name, s.industry, s.days, s.last, s.dollars, s.cap, s.beta, s.sigma, s.z1, s.z5, s.z20, s.dvRatio,
                    s.dv1Ratio, s.accel, s.contraction, s.neglected, s.turnoverPct, s.mentions, s.r5, s.r20, score,
                    score >= CANDIDATE ? "early" : score >= 20 ? "watch" : "none", why, s.themes));
        }
        out.sort(Comparator.comparingDouble((Stock s) -> -s.score).thenComparing(Stock::symbol));
        return out;
    }
    static double maxShare(List<Stock> pool, List<Integer> g) {
        Map<String, Integer> c = new HashMap<>();
        for (int x : g) { String ind = pool.get(x).industry; if (!ind.isEmpty()) c.merge(ind, 1, Integer::sum); }
        int top = 0;
        for (int v : c.values()) top = Math.max(top, v);
        return (double) top / g.size();
    }

    // ---- numbers ----

    static double beta(double[] r, double[] m, int from) {
        double sr = 0, sm = 0; int k = 0;
        for (int i = from; i < r.length; i++) if (Bars.good(r[i]) && Bars.good(m[i])) { sr += r[i]; sm += m[i]; k++; }
        if (k < 15) return 1;
        double mr = sr / k, mm = sm / k, cov = 0, var = 0;
        for (int i = from; i < r.length; i++) if (Bars.good(r[i]) && Bars.good(m[i])) { cov += (r[i] - mr) * (m[i] - mm); var += (m[i] - mm) * (m[i] - mm); }
        if (var <= 0) return 1;
        return Math.max(0, Math.min(3, cov / var));
    }
    static double sd(double[] x, int from, int to) {
        double s = 0, ss = 0; int k = 0;
        for (int i = Math.max(0, from); i < Math.min(x.length, to); i++) if (Bars.good(x[i])) { s += x[i]; ss += x[i] * x[i]; k++; }
        if (k < 5) return Double.NaN;
        double mean = s / k;
        return Math.sqrt(Math.max(0, (ss - k * mean * mean) / (k - 1)));
    }
    static double sum(double[] x, int from, int to) {
        double s = 0;
        for (int i = Math.max(0, from); i < Math.min(x.length, to); i++) if (Bars.good(x[i])) s += x[i];
        return s;
    }
    static int count(double[] x, int from, int to) {
        int k = 0;
        for (int i = Math.max(0, from); i < Math.min(x.length, to); i++) if (Bars.good(x[i])) k++;
        return k;
    }
    static double corr(double[] a, double[] b, int from, int to, int[] n) {
        if (a == null || b == null) return Double.NaN;
        double sa = 0, sb = 0; int k = 0;
        for (int i = from; i < to; i++) if (Bars.good(a[i]) && Bars.good(b[i])) { sa += a[i]; sb += b[i]; k++; }
        n[0] = k;
        if (k < 3) return Double.NaN;
        double ma = sa / k, mb = sb / k, cov = 0, va = 0, vb = 0;
        for (int i = from; i < to; i++) if (Bars.good(a[i]) && Bars.good(b[i])) { cov += (a[i] - ma) * (b[i] - mb); va += (a[i] - ma) * (a[i] - ma); vb += (b[i] - mb) * (b[i] - mb); }
        return va <= 0 || vb <= 0 ? Double.NaN : cov / Math.sqrt(va * vb);
    }
    static double median(List<Double> xs) {
        List<Double> s = new ArrayList<>(xs);
        Collections.sort(s);
        int k = s.size();
        return k == 0 ? Double.NaN : k % 2 == 1 ? s.get(k / 2) : (s.get(k / 2 - 1) + s.get(k / 2)) / 2;
    }
    /** The share of the sorted list at or under x. */
    static double rank(List<Double> sorted, double x) {
        int lo = 0, hi = sorted.size();
        while (lo < hi) { int mid = (lo + hi) >>> 1; if (sorted.get(mid) <= x) lo = mid + 1; else hi = mid; }
        return (double) lo / sorted.size();
    }
    static Object r(double x, int digits) {
        if (!Bars.good(x)) return JSONObject.NULL;
        double f = Math.pow(10, digits);
        return Math.round(x * f) / f;
    }
}
