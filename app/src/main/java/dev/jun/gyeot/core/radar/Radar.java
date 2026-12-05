package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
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
 * One radar run over the theme book: each theme's snapshot, eight scores, lifecycle step, leader and laggard roles and
 * rotation trails, then what changed (events) and the forecasts those changes write into the journal. Deterministic: the
 * same bars, catalysts and tracks give the same run. AI never changes a number here; it only adds catalysts and members
 * (with sources) that the next run reads. Plain Java (tools/MetaRadarRegression).
 */
public final class Radar {
    private Radar() {}

    public static final class Input {
        public ThemeBook book;
        public Map<String, Bars> bars = new HashMap<>();
        public Map<String, Double> caps = new HashMap<>();
        public List<Catalysts.Catalyst> catalysts = new ArrayList<>();
        public Map<String, Lifecycle.Track> tracks = new HashMap<>();
        public JSONObject lastScores = new JSONObject();
        public Map<String, Double> memberRisk = new HashMap<>();
        public Map<String, Double> attention = new HashMap<>();
        public Set<String> researched = new LinkedHashSet<>();
        public List<Feeds.Listing> market = new ArrayList<>();
        public Map<String, Double> avgVolume = new HashMap<>();
        public int asOf;
        public long now;
        public Scores.Weights weights = Scores.DEFAULT;
        /** True when today's bar is a delayed intraday reading, not a closed session (shown as 잠정). */
        public boolean provisional;
        /** A provisional run of the closed session from its last quotes (its daily bars not in yet: Closing), not of a session. */
        public boolean closing;
        /** How much of a day's volume the market list holds: 1 for a closed session's, the share traded by now for a session read. */
        public double share = 1;
        /** The whole market's closed sessions as the app collected them (Panel), for early discovery; empty when none yet. */
        public Panel panel = Panel.empty();
        /** New narratives from the news (narratives.json "found", News.Found.toJson): each a "narrative" event for the discovery look. */
        public List<JSONObject> narratives = new ArrayList<>();
    }

    public static final class ThemeView {
        public ThemeBook.Theme theme;
        public ThemeMath.Snapshot snap;
        public Map<String, Scores.Score> scores = new LinkedHashMap<>();
        public Map<String, Double> deltas = new LinkedHashMap<>();
        public Lifecycle.Verdict verdict;
        public Lifecycle.Track track;
        public JSONObject change;
        public Map<String, List<String>> roles = new LinkedHashMap<>();
        public Map<String, List<Rotation.Point>> rotation = new LinkedHashMap<>();
        public Catalysts.Stats catalysts;
        /** The days before this one: emerging score and price leader per day (state.json). */
        JSONObject days = new JSONObject();
        public int dataAge;
        public double dollarRank = Double.NaN;
        public String leader = "", confirmedLeader = "";

        public double score(String name) {
            Scores.Score s = scores.get(name);
            return s == null || !s.given() ? Double.NaN : s.value();
        }
    }

    public static final class Run {
        public int asOf;
        public long now;
        public boolean provisional;
        /** provisional from the closed session's last quotes (Closing): the close known, its daily bars not in yet. */
        public boolean closing;
        public final List<ThemeView> themes = new ArrayList<>();
        public final List<Events.Event> events = new ArrayList<>();
        public final List<Discovery.Mover> movers = new ArrayList<>();
        public final List<Discovery.Cluster> clusters = new ArrayList<>();
        /** Early discovery over the whole market's panel (Early): stocks before their move, and the ones moving together. */
        public Early.Result early = Early.none("");
        /** The news narratives the run saw (Input.narratives), for the AI's brief. */
        public List<JSONObject> narratives = new ArrayList<>();
        public ThemeView view(String id) {
            for (ThemeView v : themes) if (v.theme.id.equals(id)) return v;
            return null;
        }
    }

    public static Run run(Input in) {
        Run r = new Run();
        r.asOf = in.asOf; r.now = in.now; r.provisional = in.provisional; r.closing = in.provisional && in.closing;
        Bars spy = in.bars.get("SPY");
        ThemeMath.Bench bench = new ThemeMath.Bench(spy, in.bars.get("QQQ"), in.bars.get("IWM"));
        int spyAt = spy == null ? -1 : spy.lastAtOrBefore(in.asOf);
        int before10 = spyAt >= 10 ? spy.day[spyAt - 10] : Integer.MIN_VALUE;

        for (ThemeBook.Theme t : in.book.watched()) {
            ThemeView v = new ThemeView();
            v.theme = t;
            List<ThemeMath.Member> members = new ArrayList<>();
            for (ThemeBook.Membership m : t.active(in.now)) members.add(new ThemeMath.Member(m.symbol, m.relation, in.caps.getOrDefault(m.symbol, Double.NaN)));
            v.snap = ThemeMath.of(t.id, members, in.bars, bench, in.asOf);
            v.catalysts = Catalysts.stats(t.id, in.catalysts, endOfDay(in.asOf), true, in.researched.contains(t.id));
            v.dataAge = dataAge(members, in.bars, spy, spyAt);
            r.themes.add(v);
        }
        // the theme's rank in today's dollar volume among all themes (0..1, 1 = the most money): 시장 주도 needs the top
        List<ThemeView> ranked = new ArrayList<>();
        for (ThemeView v : r.themes) if (v.snap.has() && Bars.good(v.snap.dollarToday)) ranked.add(v);
        ranked.sort(Comparator.comparingDouble((ThemeView v) -> v.snap.dollarToday));
        if (ranked.size() >= MIN_RANKED) for (int i = 0; i < ranked.size(); i++) ranked.get(i).dollarRank = (double) i / (ranked.size() - 1);

        for (ThemeView v : r.themes) {
            ThemeBook.Theme t = v.theme;
            List<ThemeMath.Member> members = new ArrayList<>();
            List<Roles.Member> roleMembers = new ArrayList<>();
            Map<String, Double> risk = new HashMap<>();
            for (ThemeBook.Membership m : t.active(in.now)) {
                double cap = in.caps.getOrDefault(m.symbol, Double.NaN);
                members.add(new ThemeMath.Member(m.symbol, m.relation, cap));
                roleMembers.add(new Roles.Member(m.symbol, m.relation, m.verified, cap));
                if (in.memberRisk.containsKey(m.symbol)) risk.put(m.symbol, in.memberRisk.get(m.symbol));
            }
            Scores.Context ctx = new Scores.Context(v.catalysts, in.attention.getOrDefault(t.id, Double.NaN), t.verifiedShare(in.now), v.dataAge, risk,
                    Bars.good(v.snap.breadthOut20Avg) ? v.snap.breadthOut20Avg : v.snap.breadthOut20);
            v.scores = thin(Scores.of(v.snap, ctx, in.weights), v.snap);
            v.deltas = Scores.deltas(v.scores, in.lastScores.optJSONObject(t.id) == null ? null : in.lastScores.optJSONObject(t.id).optJSONObject("scores"));

            v.track = in.tracks.getOrDefault(t.id, new Lifecycle.Track());
            double breadth5Before = Double.NaN;
            if (before10 != Integer.MIN_VALUE && v.snap.has()) {
                ThemeMath.Snapshot old = ThemeMath.of(t.id, members, in.bars, bench, before10);
                breadth5Before = old.breadthOut5;
            }
            int inState = tradingDays(spy, v.track.since, in.asOf);
            boolean thin = v.snap.members > 0 && v.snap.fresh * 2 < v.snap.members;
            v.verdict = thin ? new Lifecycle.Verdict(v.track.state, false, List.of("구성 종목 시세 부족 (" + v.snap.fresh + "/" + v.snap.members + ") · 상태 유지"), false)
                    : Lifecycle.evaluate(v.track.state, new Lifecycle.Inputs(v.snap, v.scores, v.catalysts, v.dollarRank, breadth5Before, inState));
            v.change = Lifecycle.step(v.track, in.asOf, inState, v.verdict, evidence(t.id, in.catalysts, in.asOf));

            List<String> syms = new ArrayList<>();
            for (ThemeMath.Member m : members) syms.add(m.symbol());
            v.roles = Roles.of(v.snap, roleMembers, Roles.firstMoves(in.bars, syms, spy, in.asOf, 60));
            v.leader = Roles.leaderOf(v.roles);
            for (Rotation.Period p : Rotation.PERIODS) v.rotation.put(p.id(), Rotation.trail(v.snap.days, v.snap.ew, v.snap.spy, p, 12));
            events(r, v, in);
        }
        // the whole market's unusual movers outside the themes, and industries moving together (new-theme hints)
        if (!in.market.isEmpty()) {
            r.movers.addAll(Discovery.movers(in.market, in.avgVolume, in.book.symbols(in.now), in.share));
            r.clusters.addAll(Discovery.industries(in.market, r.movers));
            for (Discovery.Cluster c : r.clusters) {
                int fresh = 0;
                for (String s : c.symbols()) if (in.book.themesOf(s, in.now).isEmpty()) fresh++;
                if (fresh < 2) continue;
                r.events.add(new Events.Event("unthemed", c.key(), in.asOf, Math.min(100, 50 + c.strength() * 10), c.label() + " 동반 급등 (테마 밖 " + fresh + "종목)",
                        c.why(), "u_" + c.key() + "_" + in.asOf, false));
            }
        }
        // early signs over the whole market: closed sessions only (a session's numbers are not in the panel)
        r.early = early(in);
        r.narratives = in.narratives;
        if (!in.provisional) for (Early.Group g : r.early.groups()) {
            if (g.moved() || g.themed() * 2 >= g.symbols().size()) continue;
            r.events.add(new Events.Event("early", g.key(), in.asOf, Math.min(100, g.meanScore() + 5 * g.symbols().size()), g.label() + " (테마 밖 "
                    + (g.symbols().size() - g.themed()) + "종목, 가격 반영 전)", "잔차·거래대금 상관 " + Math.round(g.meanR() * 100) / 100.0 + " · " + g.days() + "거래일",
                    "e_" + g.key() + "_" + in.asOf, false));
        }
        // a narrative the news showed before any theme had it (not yet a candidate theme): the discovery and corporate roles look once
        for (JSONObject n : in.narratives) {
            if (!n.optString("registered").isEmpty() || n.optString("key").isEmpty()) continue;
            int docs = n.optInt("docs"), sites = n.optInt("sources");
            double score = Math.min(100, 30 + 6 * docs + 8 * sites) * Math.max(0.5, Math.min(1, n.optDouble("novelty", 0.6)));
            JSONArray tk = n.optJSONArray("tickers");
            r.events.add(new Events.Event("narrative", n.optString("key"), in.asOf, Math.round(score), "뉴스 서사: " + n.optString("name") + " (이야기 " + docs + "개 · 사이트 " + sites + "곳)",
                    "테마북 밖에서 묶인 이야기" + (tk != null && tk.length() > 0 ? " · 공시에서 말한 회사 " + tk.length() + "곳" : " · 관련 회사 아직 모름"), "nv_" + n.optString("key"), false));
        }
        r.themes.sort(order(in.weights));
        return r;
    }
    /**
     * The themes' order on every list the screen draws from it (개요, 히트맵 타일, 점수표의 같은 점수): the 발화 score as the
     * screen shows it (a whole number), then on a tie its parts by their weight (상대강도 가속·거래대금 이상·신규 촉매, 종목 확산,
     * 관심도·돌파, 비과열; a part with no data after any number), then the score's tenth, then the name. Ties kept the theme
     * book's order before, which looked random (준: "히트맵에서 발화가 동점일 경우 다른 가중치 높은 요소 점수에 따라 배열해야하는데
     * 무작위로 배열되는 경향이"). A theme with no 발화 score (자료 부족) comes after every scored one, ordered the same way.
     */
    public static Comparator<ThemeView> order(Scores.Weights w) {
        List<String> parts = weightiest(w);
        return (a, b) -> {
            double ea = a.score("emerging"), eb = b.score("emerging");
            boolean ga = Bars.good(ea), gb = Bars.good(eb);
            if (ga != gb) return ga ? -1 : 1;
            int c = ga ? Long.compare(shown(eb), shown(ea)) : 0;
            for (int i = 0; c == 0 && i < parts.size(); i++) c = Double.compare(part(b, parts.get(i)), part(a, parts.get(i)));
            if (c == 0 && ga) c = Double.compare(Math.round(eb * 10), Math.round(ea * 10));
            if (c == 0) c = a.theme.name.compareTo(b.theme.name);
            return c != 0 ? c : a.theme.id.compareTo(b.theme.id);
        };
    }
    /** The 발화 parts, the heaviest first; equal weights keep the order the weights list them in. */
    public static List<String> weightiest(Scores.Weights w) {
        List<String> parts = new ArrayList<>(w.emerging().keySet());
        parts.sort(Comparator.comparingDouble((String k) -> -w.emerging().get(k)));
        return parts;
    }
    /** A score as the screen shows it: rounded to a tenth for the page (row), then to a whole number (fix(v, 0)). */
    static long shown(double v) { return Math.round(Math.round(v * 10) / 10.0); }
    /** One 발화 part, 0..1, or −1 when it had no data. */
    static double part(ThemeView v, String key) {
        Scores.Score s = v.scores.get("emerging");
        Double p = s == null ? null : s.parts().get(key);
        return p == null || !Bars.good(p) ? -1 : p;
    }
    /** Early discovery for this input: the panel, SPY, which themes hold each stock, and the last week's catalysts naming it. */
    static Early.Result early(Input in) {
        if (in.panel == null || in.panel.size() == 0) return Early.run(in.panel, in.market, in.bars.get("SPY"), Map.of(), Map.of());
        Map<String, List<String>> themed = new HashMap<>();
        for (String s : in.book.symbols(in.now)) themed.put(s, in.book.themesOf(s, in.now));
        Map<String, Integer> mentions = new HashMap<>();
        for (Catalysts.Catalyst c : in.catalysts) {
            long when = c.when();
            if (when <= 0 || in.now - when > 7L * 86_400_000L || when > in.now) continue;
            for (String co : c.companies) { String sym = co.trim().toUpperCase(java.util.Locale.ROOT); if (!sym.isEmpty() && sym.length() <= 6) mentions.merge(sym, 1, Integer::sum); }
        }
        return Early.run(in.panel, in.market, in.bars.get("SPY"), themed, mentions);
    }

    /**
     * When fewer than half of a theme's members have today's bars (a feed failed, listings missing), its scores are not
     * given ("자료 부족"): one or two stocks would speak for the whole theme. Confidence stays, and says why.
     */
    static Map<String, Scores.Score> thin(Map<String, Scores.Score> scores, ThemeMath.Snapshot s) {
        if (s.members == 0 || s.fresh * 2 >= s.members) return scores;
        double share = (double) s.fresh / s.members;
        Map<String, Scores.Score> out = new LinkedHashMap<>();
        for (Map.Entry<String, Scores.Score> e : scores.entrySet()) {
            Scores.Score x = e.getValue();
            out.put(e.getKey(), e.getKey().equals("confidence") ? x : new Scores.Score(x.name(), null, Math.min(x.coverage(), share), x.parts()));
        }
        return out;
    }

    /** 시장 주도 compares a theme's money with the other themes': with fewer than this many themes priced, there is no rank. */
    static final int MIN_RANKED = 10;

    static long endOfDay(int day) { return (day + 1L) * 86_400_000L + 5 * 3_600_000L; }

    /** Trading days (SPY's calendar) after `from` up to `to`; 0 when unknown. */
    static int tradingDays(Bars spy, int from, int to) {
        if (spy == null || from == Integer.MIN_VALUE) return 0;
        int a = spy.lastAtOrBefore(from), b = spy.lastAtOrBefore(to);
        return a < 0 || b < 0 ? 0 : Math.max(0, b - a);
    }
    /** Trading days since the freshest member bar (0 = today's bar is in). */
    static int dataAge(List<ThemeMath.Member> members, Map<String, Bars> bars, Bars spy, int spyAt) {
        if (spy == null || spyAt < 0) return 99;
        int newest = Integer.MIN_VALUE;
        for (ThemeMath.Member m : members) {
            Bars b = bars.get(m.symbol());
            if (b == null || b.size == 0) continue;
            int i = b.lastAtOrBefore(spy.day[spyAt]);
            if (i >= 0) newest = Math.max(newest, b.day[i]);
        }
        if (newest == Integer.MIN_VALUE) return 99;
        int i = spy.lastAtOrBefore(newest);
        return i < 0 ? 99 : spyAt - i;
    }
    static List<String> evidence(String theme, List<Catalysts.Catalyst> all, int asOf) {
        List<String> ids = new ArrayList<>();
        long cut = endOfDay(asOf);
        for (Catalysts.Catalyst c : all) if (c.themes.contains(theme) && c.when() <= cut && cut - c.when() < 30L * 86_400_000L) ids.add(c.id);
        return ids.size() > 8 ? ids.subList(ids.size() - 8, ids.size()) : ids;
    }

    static final Set<String> RISK = Set.of("OVERHEATED", "DISTRIBUTION", "DECLINE");

    static void events(Run r, ThemeView v, Input in) {
        String id = v.theme.id, name = v.theme.name;
        double emerging = v.score("emerging");
        if (v.change != null) {
            String to = v.change.optString("to");
            Lifecycle.State st = Lifecycle.State.of(to);
            boolean risk = RISK.contains(to);
            double score = st == Lifecycle.State.OVERHEATED ? v.score("crowding") : risk ? v.score("risk") : emerging;
            String why = String.join(" · ", v.verdict.reasons());
            r.events.add(new Events.Event(to.toLowerCase(java.util.Locale.ROOT), id, in.asOf, score, name + " → " + st.label + (v.verdict.estimated() ? " (추정)" : ""),
                    why, "s_" + id + "_" + to + "_" + in.asOf, risk));
        }
        JSONObject before = in.lastScores.optJSONObject(id);
        v.days = days(before, in.asOf);
        // the day before (not an earlier run of the same day): its emerging score and price leader
        int yesterday = Integer.MIN_VALUE;
        for (String k : Bars.keys(v.days)) { int d = Integer.parseInt(k); if (d < in.asOf && d > yesterday) yesterday = d; }
        JSONObject y = yesterday == Integer.MIN_VALUE ? null : v.days.optJSONObject(String.valueOf(yesterday));
        double prev = y == null ? Double.NaN : y.optDouble("e", Double.NaN);
        // 발화 가능성: told once per streak, when it holds (60+ two days running) or leaps to 75+ in a day
        boolean held = Bars.good(prev) && prev >= 60;
        boolean leap = Bars.good(emerging) && emerging >= 75 && (!Bars.good(prev) || emerging - prev >= 20);
        if (Bars.good(emerging) && emerging >= 60 && (held || leap)) {
            int streak = in.asOf;
            for (int d = yesterday; d != Integer.MIN_VALUE; ) {
                JSONObject x = v.days.optJSONObject(String.valueOf(d));
                if (x == null || !(x.optDouble("e", Double.NaN) >= 60)) break;
                streak = d;
                int next = Integer.MIN_VALUE;
                for (String k : Bars.keys(v.days)) { int dd = Integer.parseInt(k); if (dd < d && dd > next) next = dd; }
                d = next;
            }
            r.events.add(new Events.Event("emerging", id, in.asOf, emerging, name + " 발화 가능성 " + Math.round(emerging) + (Bars.good(prev) ? " (전일 " + Math.round(prev) + ")" : ""),
                    top(v.scores.get("emerging")), "e_" + id + "_" + streak, false));
        }
        // 대장주 교체: the new price leader must lead two days in a row before it replaces the one told before
        String told = before == null ? "" : before.optString("leader");
        v.confirmedLeader = told;
        if (!v.leader.isEmpty() && y != null && v.leader.equals(y.optString("l")) && !v.leader.equals(told)) {
            v.confirmedLeader = v.leader;
            if (!told.isEmpty() && Bars.good(emerging) && emerging >= 50)
                r.events.add(new Events.Event("leader", id, in.asOf, emerging, name + " 대장주 교체 " + told + " → " + v.leader, "20일 초과수익 1위가 이틀째",
                        "l_" + id + "_" + v.leader + "_" + in.asOf, false));
        }
    }
    /** The last few days' emerging score and leader per theme (an earlier run of the same day is replaced by this one). */
    static JSONObject days(JSONObject before, int asOf) {
        JSONObject out = new JSONObject();
        JSONObject d = before == null ? null : before.optJSONObject("days");
        if (d == null) return out;
        List<Integer> keys = new ArrayList<>();
        for (String k : Bars.keys(d)) try { int x = Integer.parseInt(k); if (x < asOf) keys.add(x); } catch (NumberFormatException ignored) { }
        keys.sort(Comparator.reverseOrder());
        for (int i = 0; i < Math.min(KEEP_DAYS, keys.size()); i++) Bars.put(out, String.valueOf(keys.get(i)), d.optJSONObject(String.valueOf(keys.get(i))));
        return out;
    }
    static final int KEEP_DAYS = 10;
    /** The two parts that weigh most in a score, in words. */
    static String top(Scores.Score s) {
        if (s == null) return "";
        List<Map.Entry<String, Double>> parts = new ArrayList<>();
        for (Map.Entry<String, Double> e : s.parts().entrySet()) if (e.getValue() != null && Bars.good(e.getValue())) parts.add(e);
        parts.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(2, parts.size()); i++) {
            int k = Scores.EMERGING_PARTS.indexOf(parts.get(i).getKey());
            out.add((k >= 0 ? Scores.EMERGING_LABELS.get(k) : parts.get(i).getKey()) + " " + Math.round(parts.get(i).getValue() * 100));
        }
        return String.join(" · ", out);
    }

    /** New journal entries for this run's signals (one per theme, kind and day; members as they were). */
    public static List<Journal.Forecast> forecasts(Run r) {
        List<Journal.Forecast> out = new ArrayList<>();
        for (Events.Event e : r.events) {
            if (e.theme().startsWith("ind:")) continue;
            if (!Set.of("emerging", "early_flow", "ignition", "spread", "leading", "reactivated", "overheated", "distribution", "decline").contains(e.kind())) continue;
            ThemeView v = r.view(e.theme());
            if (v == null) continue;
            Journal.Forecast f = new Journal.Forecast();
            // one forecast per told signal (an emerging streak is one, however many days it lasts)
            f.id = "f_" + e.key(); f.theme = e.theme(); f.kind = e.kind(); f.state = v.track.state.name();
            f.scenario = Journal.bearish(e.kind()) ? "20거래일 동안 SPY보다 약할 것" : "20거래일 동안 SPY보다 강할 것";
            f.by = "엔진"; f.day = r.asOf; f.createdAt = r.now; f.horizon = Journal.JUDGED_AT; f.invalidation = Journal.invalidation(e.kind());
            f.scores = Scores.json(v.scores);
            for (ThemeMath.Member m : membersOf(v)) f.members.add(m.symbol());
            out.add(f);
        }
        return out;
    }
    static List<ThemeMath.Member> membersOf(ThemeView v) {
        List<ThemeMath.Member> out = new ArrayList<>();
        for (String s : v.snap.metrics.keySet()) out.add(new ThemeMath.Member(s, "", Double.NaN));
        out.sort(Comparator.comparing(ThemeMath.Member::symbol));
        return out;
    }

    // ---- what the screen reads ----

    /** The run as the overview, heatmap, rotation map and scanner read it (no series). */
    public static JSONObject overview(Run r) {
        JSONObject o = new JSONObject();
        Bars.put(o, "as_of", r.asOf); Bars.put(o, "now", r.now); Bars.put(o, "provisional", r.provisional); Bars.put(o, "closing", r.closing);
        JSONArray themes = new JSONArray();
        for (ThemeView v : r.themes) themes.put(row(v));
        Bars.put(o, "themes", themes);
        JSONArray ev = new JSONArray();
        for (Events.Event e : r.events) ev.put(e.toJson());
        Bars.put(o, "events", ev);
        JSONArray mv = new JSONArray();
        for (Discovery.Mover m : r.movers) mv.put(ThemeMath.Jsonish.obj("symbol", m.symbol(), "name", m.name(), "industry", m.industry(), "chg", Bars.num(m.changePct()),
                "dollars", Bars.num(m.dollars()), "rel_vol", Bars.num(m.relVolume()), "cap", Bars.num(m.marketCap()), "themed", m.themed()));
        Bars.put(o, "movers", mv);
        JSONArray cl = new JSONArray();
        for (Discovery.Cluster c : r.clusters) cl.put(c.toJson());
        Bars.put(o, "clusters", cl);
        Bars.put(o, "early", r.early.toJson(40));
        Bars.put(o, "score_labels", Scores.labels());
        Bars.put(o, "rotation_note", Rotation.NOTE);
        return o;
    }
    static JSONObject row(ThemeView v) {
        JSONObject o = new JSONObject();
        ThemeMath.Snapshot s = v.snap;
        Bars.put(o, "id", v.theme.id); Bars.put(o, "name", v.theme.name); Bars.put(o, "group", v.theme.group); Bars.put(o, "status", v.theme.status);
        Bars.put(o, "origin", v.theme.origin); Bars.put(o, "etf", v.theme.etf);
        Bars.put(o, "state", v.track.state.name()); Bars.put(o, "state_label", v.track.state.label); Bars.put(o, "since", v.track.since);
        Bars.put(o, "leaning", v.track.leaning == null ? null : v.track.leaning.label);
        Bars.put(o, "estimated", v.verdict != null && v.verdict.estimated());
        JSONObject sc = new JSONObject();
        for (Map.Entry<String, Scores.Score> e : v.scores.entrySet()) {
            Scores.Score x = e.getValue();
            Bars.put(sc, e.getKey(), ThemeMath.Jsonish.obj("v", x.value() == null ? null : Math.round(x.value() * 10) / 10.0, "cov", Math.round(x.coverage() * 100) / 100.0,
                    "d", v.deltas.get(e.getKey()) == null ? null : Math.round(v.deltas.get(e.getKey()) * 10) / 10.0));
        }
        Bars.put(o, "scores", sc);
        Bars.put(o, "members", s.members); Bars.put(o, "fresh", s.fresh); Bars.put(o, "data_age", v.dataAge);
        Bars.put(o, "r1", Bars.num(s.ewRet1)); Bars.put(o, "r5", Bars.num(s.ewRet5)); Bars.put(o, "r20", Bars.num(s.ewRet20)); Bars.put(o, "r60", Bars.num(s.ewRet60));
        Bars.put(o, "x1", Bars.num(s.exSpy1)); Bars.put(o, "x5", Bars.num(s.exSpy5)); Bars.put(o, "x20", Bars.num(s.exSpy20)); Bars.put(o, "x60", Bars.num(s.exSpy60));
        Bars.put(o, "rs_accel", Bars.num(s.rsAccel)); Bars.put(o, "breadth20", Bars.num(s.breadthOut20)); Bars.put(o, "breadth5", Bars.num(s.breadthOut5));
        Bars.put(o, "dollar_ratio", Bars.num(s.dollarRatio)); Bars.put(o, "dollar_z", Bars.num(s.dollarZ)); Bars.put(o, "dollar_today", Bars.num(s.dollarToday));
        Bars.put(o, "single", s.singleStock); Bars.put(o, "top", s.topContributor); Bars.put(o, "top_share", Bars.num(s.topShare));
        Bars.put(o, "leader", v.leader);
        JSONObject rot = new JSONObject();
        for (Map.Entry<String, List<Rotation.Point>> e : v.rotation.entrySet()) {
            List<Rotation.Point> t = e.getValue();
            if (t.isEmpty()) continue;
            Rotation.Point p = t.get(t.size() - 1);
            Bars.put(rot, e.getKey(), ThemeMath.Jsonish.obj("x", Math.round(p.ratio() * 100) / 100.0, "y", Math.round(p.momentum() * 100) / 100.0, "q", p.quadrant(),
                    "trail", Rotation.json(t.size() > 6 ? t.subList(t.size() - 6, t.size()) : t)));
        }
        Bars.put(o, "rot", rot);
        Bars.put(o, "cat_n", v.catalysts.count()); Bars.put(o, "cat_verified", v.catalysts.verified()); Bars.put(o, "cat_hard", v.catalysts.hard());
        Bars.put(o, "cat_latest", v.catalysts.latest());
        return o;
    }

    /** One theme in full for its detail page: series, scores with parts, members with their numbers and roles, trails, catalysts. */
    public static JSONObject detail(Run r, String id, List<Catalysts.Catalyst> catalysts, List<Journal.Forecast> forecasts, long now) {
        ThemeView v = r.view(id);
        if (v == null) return new JSONObject();
        JSONObject o = row(v);
        Bars.put(o, "snapshot", v.snap.toJson(true));
        Bars.put(o, "score_detail", Scores.json(v.scores));
        JSONObject missing = new JSONObject();
        for (Map.Entry<String, Scores.Score> e : v.scores.entrySet()) Bars.put(missing, e.getKey(), new JSONArray(Scores.missing(e.getValue())));
        Bars.put(o, "missing", missing);
        Bars.put(o, "reasons", new JSONArray(v.verdict == null ? List.of() : v.verdict.reasons()));
        Bars.put(o, "track", v.track.toJson());
        Bars.put(o, "roles", Roles.json(v.roles));
        JSONArray ms = new JSONArray();
        for (ThemeBook.Membership m : v.theme.members) {
            JSONObject x = m.toJson();
            Quant.Metrics q = v.snap.metrics.get(m.symbol);
            if (q != null) Bars.put(x, "metrics", q.toJson());
            Bars.put(x, "active", m.activeAt(now));
            Bars.put(x, "weight", v.snap.weights.containsKey(m.symbol) ? Math.round(v.snap.weights.get(m.symbol) * 1000) / 1000.0 : null);
            ms.put(x);
        }
        Bars.put(o, "member_list", ms);
        JSONObject rot = new JSONObject();
        for (Map.Entry<String, List<Rotation.Point>> e : v.rotation.entrySet()) Bars.put(rot, e.getKey(), Rotation.json(e.getValue()));
        Bars.put(o, "rotation", rot);
        JSONArray cs = new JSONArray();
        List<Catalysts.Catalyst> mine = new ArrayList<>();
        for (Catalysts.Catalyst c : catalysts) if (c.themes.contains(id)) mine.add(c);
        mine.sort(Comparator.comparingLong((Catalysts.Catalyst c) -> -c.when()));
        for (Catalysts.Catalyst c : mine) {
            JSONObject x = c.toJson();
            Bars.put(x, "verified_label", Sources.LABELS.getOrDefault(c.verified, c.verified));
            Bars.put(x, "stage_label", Catalysts.stageLabel(c.stage));
            Bars.put(x, "when", c.when());
            cs.put(x);
        }
        Bars.put(o, "catalyst_list", cs);
        JSONArray fs = new JSONArray();
        for (Journal.Forecast f : forecasts) if (f.theme.equals(id)) fs.put(f.toJson());
        Bars.put(o, "forecast_list", fs);
        Bars.put(o, "keywords", new JSONArray(v.theme.keywords)); Bars.put(o, "note", v.theme.note); Bars.put(o, "version", v.theme.version);
        return o;
    }

    /** What to keep for the next run: each theme's scores, the told leader, and the last days' emerging score and leader. */
    public static JSONObject keep(Run r) {
        JSONObject o = new JSONObject();
        for (ThemeView v : r.themes) {
            JSONObject days = Engine.copy(v.days);
            Bars.put(days, String.valueOf(r.asOf), ThemeMath.Jsonish.obj("e", Bars.num(v.score("emerging")), "l", v.leader));
            Bars.put(o, v.theme.id, ThemeMath.Jsonish.obj("day", r.asOf, "scores", Scores.json(v.scores), "leader", v.confirmedLeader, "days", days));
        }
        return o;
    }
    public static JSONObject tracks(Run r, Map<String, Lifecycle.Track> before) {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Lifecycle.Track> e : before.entrySet()) Bars.put(o, e.getKey(), e.getValue().toJson());
        for (ThemeView v : r.themes) Bars.put(o, v.theme.id, v.track.toJson());
        return o;
    }
}
