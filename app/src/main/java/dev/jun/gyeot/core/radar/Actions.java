package dev.jun.gyeot.core.radar;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Corporate actions in the kept daily bars (Meta Radar §7). Nasdaq and Yahoo both give split-adjusted prices (not dividend-
 * adjusted): after a split they rescale the whole history, but the app keeps what it read before and used to add only the new
 * days, so a 10-for-1 split looked like a −90% day. Each fetch now asks again for the last OVERLAP_DAYS it already has and
 * compares: a ratio that every old day shares is the provider's rescale (a split, a reverse split, or another adjustment), and
 * the kept bars are rescaled by it (prices × factor, volume ÷ factor; the bars as they were go to a backup file and the factor
 * to actions.json, so nothing is lost). A split-sized one-day jump the provider has not rescaled yet is "split_suspected": the
 * radar computes as if it were a split (so it is never a signal) and says so, until the provider rescales (then a split) or
 * SETTLE_DAYS trading days pass without one (then "real_move", a real jump, counted again). A ticker that leaves the market is
 * followed by its SEC CIK to the ticker that carries it now. Plain Java (tools/MetaRadarRegression).
 */
public final class Actions {
    private Actions() {}

    /** Calendar days asked again on each fetch (about a week of sessions). */
    public static final int OVERLAP_DAYS = 10;
    /** Two reads of a day are the same within 0.5% (or a cent of rounding on a cheap stock). */
    static final double SAME = 0.005;
    /** The old days' ratios agree with each other within 1%. */
    static final double AGREE = 0.01;
    /** A ratio within 2% of n or 1/n is a split of n. */
    static final double SNAP = 0.02;
    static final int[] SPLITS = {2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 25, 30, 40, 50, 100};
    /** Sessions after a suspected split without the provider rescaling: it was a real move. */
    public static final int SETTLE_DAYS = 5;
    /** Sessions a symbol is gone (no bars, not listed, no ticker at SEC) before its memberships end. */
    public static final int GONE_DAYS = 5;
    public static final int KEEP = 400;

    public static final Map<String, String> KINDS = Map.of("split", "주식 분할", "reverse_split", "주식 병합 (역분할)",
            "adjustment", "가격 조정", "conflict", "겹친 날 값이 바뀜", "split_suspected", "분할 추정", "ticker_change", "티커 변경",
            "delisted", "상장 폐지·인수 추정");

    /**
     * One action. factor: what the bars before day are multiplied by to be on the basis of the bars from day on (volume divided).
     * status: applied (the kept bars were rescaled), pending (suspected, computed as if a split, kept bars untouched), confirmed
     * (a suspected split the provider rescaled), real_move (a suspected split that was not), noted (said only).
     */
    public record Action(String symbol, String kind, int day, double factor, String status, long at, String source, String note,
                         String other, long cik) {
        public String key() { return symbol + "|" + kind + "|" + day + "|" + other; }
        public Action with(String status, String note, long at) { return new Action(symbol, kind, day, factor, status, at, source, note, other, cik); }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "symbol", symbol); Bars.put(o, "kind", kind); Bars.put(o, "day", day == Integer.MIN_VALUE ? JSONObject.NULL : (Object) day);
            Bars.put(o, "date", day == Integer.MIN_VALUE ? JSONObject.NULL : LocalDate.ofEpochDay(day).toString());
            Bars.put(o, "factor", Bars.num(factor)); Bars.put(o, "status", status); Bars.put(o, "at", at); Bars.put(o, "source", source);
            Bars.put(o, "note", note); Bars.put(o, "other", other); Bars.put(o, "cik", cik);
            Bars.put(o, "label", label(this));
            return o;
        }
        public static Action fromJson(JSONObject o) {
            return new Action(o.optString("symbol"), o.optString("kind"), o.isNull("day") ? Integer.MIN_VALUE : o.optInt("day", Integer.MIN_VALUE),
                    o.optDouble("factor", Double.NaN), o.optString("status"), o.optLong("at"), o.optString("source"), o.optString("note"),
                    o.optString("other"), o.optLong("cik"));
        }
    }

    // ---- what the kept list holds ----

    public static List<Action> read(JSONObject file) {
        List<Action> out = new ArrayList<>();
        JSONArray a = file == null ? null : file.optJSONArray("list");
        if (a != null) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(Action.fromJson(a.optJSONObject(i)));
        return out;
    }
    /** The list with these actions in (one per key: a later one replaces the earlier), newest KEEP kept. */
    public static JSONObject write(List<Action> all, List<Action> add) {
        List<Action> list = new ArrayList<>(all);
        for (Action x : add) {
            boolean put = false;
            for (int i = 0; i < list.size(); i++) if (list.get(i).key().equals(x.key()) || pendingFor(list.get(i), x)) { list.set(i, x); put = true; break; }
            if (!put) list.add(x);
        }
        while (list.size() > KEEP) list.remove(0);
        JSONArray a = new JSONArray();
        for (Action x : list) a.put(x.toJson());
        JSONObject o = new JSONObject();
        Bars.put(o, "list", a);
        Bars.put(o, "note", NOTE);
        return o;
    }
    /** A suspected split that this action settles (the same symbol and day). */
    private static boolean pendingFor(Action old, Action x) {
        return old.kind.equals("split_suspected") && old.symbol.equals(x.symbol) && old.day == x.day
                && (x.kind.equals("split") || x.kind.equals("reverse_split") || x.kind.equals("split_suspected"));
    }
    public static List<Action> of(List<Action> all, String symbol) {
        List<Action> out = new ArrayList<>();
        for (Action x : all) if (x.symbol.equals(symbol) || x.other.equals(symbol)) out.add(x);
        return out;
    }
    public static List<Action> pending(List<Action> all, String symbol) {
        List<Action> out = new ArrayList<>();
        for (Action x : all) if (x.symbol.equals(symbol) && x.status.equals("pending")) out.add(x);
        return out;
    }

    public static final String NOTE = "가격은 Nasdaq·Yahoo가 주는 분할 반영 가격(배당 미반영)이에요. 분할이 생기면 받는 곳이 과거 값을 고치는데, "
            + "앱은 일봉을 받을 때마다 지난 며칠을 다시 받아 비교해서 저장한 값도 같은 기준으로 고쳐요(고치기 전 값은 따로 남김). "
            + "아직 고쳐지지 않은 분할 크기의 하루 움직임은 '분할 추정'으로 신호에서 빼요.";

    /** The one line the theme page shows under its members. */
    public static final String BASIS = "가격 기준: 분할 반영·배당 미반영 (Nasdaq·Yahoo) · 분할이 생기면 저장한 지난 값도 같은 기준으로 고쳐요";

    public static String label(Action a) {
        String date = a.day == Integer.MIN_VALUE ? "" : LocalDate.ofEpochDay(a.day).toString();
        switch (a.kind) {
            case "split": case "reverse_split": {
                String r = ratio(a.factor);
                return r + (a.kind.equals("split") ? " 분할" : " 병합") + " 반영 (" + date + "부터 · 그 전 값 ×" + num(a.factor) + ")"
                        + (a.status.equals("confirmed") ? " · 추정했던 분할이 확인됨" : "");
            }
            case "adjustment": return "가격 조정 반영 ×" + num(a.factor) + " (" + date + " 전 값 · 배당·특별 배당·정정 추정)";
            case "conflict": return "겹친 날 값이 달라 새로 받은 값으로 바꿈" + (a.note.isEmpty() ? "" : " (" + a.note + ")");
            case "split_suspected":
                if (a.status.equals("real_move")) return "분할 아님 · " + date + " 하루 " + pct(a.factor) + " 실제 움직임으로 다시 셈";
                return ratio(a.factor) + (a.factor < 1 ? " 분할" : " 병합") + " 추정 · " + date + " 하루 " + pct(a.factor)
                        + " · 받는 곳이 과거 값을 고치기 전이라 신호에서 빼요";
            case "ticker_change": return "티커 변경 " + a.symbol + " → " + a.other + (a.cik > 0 ? " (SEC CIK " + a.cik + ")" : "");
            case "delisted": return a.symbol + " 목록에서 사라짐 · SEC에도 티커 없음 (상장 폐지·인수 추정)";
            default: return KINDS.getOrDefault(a.kind, a.kind);
        }
    }
    /** "10:1" for a factor 0.1 (ten shares for one), "1:10" for 10. */
    static String ratio(double factor) {
        if (!Bars.good(factor) || factor <= 0) return "?";
        return factor < 1 ? Math.round(1 / factor) + ":1" : "1:" + Math.round(factor);
    }
    /** The day's move a suspected split stands for: a factor 0.1 is a −90% day (the new close is a tenth of the last). */
    static String pct(double factor) {
        double move = factor - 1;
        long p = Math.round(move * 100);
        return (p > 0 ? "+" : "") + p + "%";
    }
    static String num(double x) {
        if (!Bars.good(x)) return "?";
        String s = String.format(Locale.ROOT, "%.4f", x);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    // ---- the overlap of two reads ----

    /**
     * What a new read says about the days the kept bars already have. n: days compared. lastScaled: the last of them whose two
     * reads differ (MIN_VALUE when none does). factor: the ratio the differing days share (new ÷ kept), NaN when they do not
     * share one. scaledDays: how many differ. maxOff: the largest difference.
     */
    public record Overlap(int n, int lastScaled, double factor, int scaledDays, boolean consistent, double maxOff) {}

    public static Overlap overlap(Bars have, Bars got) {
        List<Integer> days = new ArrayList<>();
        List<Double> ratios = new ArrayList<>();
        List<Boolean> same = new ArrayList<>();
        double maxOff = 0;
        for (int i = 0; i < got.size; i++) {
            int j = have.indexOn(got.day[i]);
            if (j < 0) continue;
            double h = have.close[j], g = got.close[i];
            if (!Bars.good(h) || !Bars.good(g) || h <= 0 || g <= 0) continue;
            double r = g / h, tol = Math.max(SAME, 0.01 / Math.min(h, g));
            days.add(got.day[i]); ratios.add(r); same.add(Math.abs(r - 1) <= tol);
            maxOff = Math.max(maxOff, Math.abs(r - 1));
        }
        int n = days.size(), last = -1;
        for (int i = 0; i < n; i++) if (!same.get(i)) last = i;
        if (last < 0) return new Overlap(n, Integer.MIN_VALUE, 1, 0, true, maxOff);
        List<Double> scaled = new ArrayList<>();
        boolean consistent = true;
        for (int i = 0; i <= last; i++) { if (same.get(i)) consistent = false; scaled.add(ratios.get(i)); }
        double m = median(scaled);
        for (double r : scaled) if (Math.abs(r / m - 1) > AGREE) consistent = false;
        return new Overlap(n, days.get(last), consistent ? m : Double.NaN, scaled.size(), consistent, maxOff);
    }

    /** n for a ratio that is a split of n shares for one (r ≈ 1/n), -n for one share for n (r ≈ n), 0 otherwise. */
    public static int splitOf(double r) {
        if (!Bars.good(r) || r <= 0) return 0;
        for (int n : SPLITS) {
            if (Math.abs(r * n - 1) <= SNAP) return n;
            if (Math.abs(r / n - 1) <= SNAP) return -n;
        }
        return 0;
    }
    /**
     * The same for one day's move, which is a split and the day's own trading together: within 8% of a split of three or more
     * (a −67%…−99% or a ×3…×100 day is hardly ever a real move), within 3% for a 2-for-1 (a −50% day can be real: it is only
     * suspected, and the provider's rescale or its absence settles it).
     */
    public static int jumpOf(double r) {
        if (!Bars.good(r) || r <= 0) return 0;
        for (int n : SPLITS) {
            double tol = n >= 3 ? 0.08 : 0.03;
            if (Math.abs(r * n - 1) <= tol) return n;
            if (Math.abs(r / n - 1) <= tol) return -n;
        }
        return 0;
    }
    static double snapped(int split) { return split > 0 ? 1.0 / split : -split; }

    /**
     * The kept bars rescaled on the days up to `through`: prices × factor, volume ÷ factor (a 10-for-1 split gives ten times the
     * shares). Days after it stay.
     */
    public static Bars rescale(Bars b, int through, double factor) {
        if (b.size == 0 || !Bars.good(factor) || factor <= 0 || factor == 1) return b;
        List<Bars.Bar> out = new ArrayList<>(b.size);
        for (int i = 0; i < b.size; i++) {
            Bars.Bar x = b.bar(i);
            if (x.day() <= through) x = new Bars.Bar(x.day(), x.open() * factor, x.high() * factor, x.low() * factor, x.close() * factor,
                    Math.round(x.volume() / factor));
            out.add(x);
        }
        return Bars.of(b.symbol, out, b.source, b.collectedAt, b.delayed);
    }

    /**
     * The kept bars joined with a new read. before: the kept bars as they were when they were rescaled (for the backup), else null.
     * actions: what was found (rescales applied, a conflict said, a suspected split, a suspected split settled).
     */
    public record Joined(Bars bars, Bars before, List<Action> actions) {}

    public static Joined join(Bars have, Bars got, List<Action> known, long now) {
        List<Action> found = new ArrayList<>();
        if (got == null || got.size == 0) return new Joined(have, null, found);
        if (have.size == 0) return new Joined(got, null, found);
        String src = got.source;
        Overlap o = overlap(have, got);
        Bars kept = have, before = null;
        int firstNewAfter = Integer.MIN_VALUE;
        if (o.lastScaled != Integer.MIN_VALUE) {
            int split = o.consistent ? splitOf(o.factor) : 0;
            // A rescale needs the old days to agree: a split's ratio on any of them, another ratio on three or more (a single
            // changed day is a corrected print, not a new basis).
            boolean rescale = o.consistent && (split != 0 || o.scaledDays >= 3);
            if (rescale) {
                double factor = split != 0 ? snapped(split) : o.factor;
                before = have;
                kept = rescale(have, o.lastScaled, factor);
                firstNewAfter = o.lastScaled;
                int day = firstDayAfter(got, o.lastScaled);
                String kind = split > 0 ? "split" : split < 0 ? "reverse_split" : "adjustment";
                Action a = new Action(have.symbol, kind, day, factor, "applied", now, src,
                        "겹친 " + o.n + "일 중 " + o.scaledDays + "일이 같은 비율 ×" + num(o.factor), "", 0);
                // A split suspected on that day is the same split, now settled by the provider.
                for (Action p : pending(known, have.symbol))
                    if (p.kind.equals("split_suspected") && p.day == day) a = a.with("confirmed", a.note + " · 추정했던 분할", now);
                found.add(a);
            } else if (o.maxOff > SNAP) {
                found.add(new Action(have.symbol, "conflict", o.lastScaled, Double.NaN, "noted", now, src,
                        o.scaledDays + "일 · 가장 큰 차이 " + Math.round(o.maxOff * 100) + "%", "", 0));
            }
        }
        Bars merged = kept.merge(got);
        // Suspected splits waiting: settled as real moves once SETTLE_DAYS sessions came without the provider rescaling.
        for (Action p : pending(known, have.symbol)) {
            if (!p.kind.equals("split_suspected")) continue;
            boolean settled = false;
            for (Action a : found) if (a.day == p.day && !a.kind.equals("conflict")) settled = true;
            if (settled) continue;
            int after = 0;
            for (int i = 0; i < merged.size; i++) if (merged.day[i] >= p.day) after++;
            if (after > SETTLE_DAYS) found.add(p.with("real_move", "받는 곳이 " + SETTLE_DAYS + "거래일 동안 과거 값을 고치지 않음", now));
        }
        // A split-sized jump among the new days that no rescale explains.
        for (int i = 1; i < merged.size; i++) {
            int d = merged.day[i];
            if (d <= have.lastDay() || d <= firstNewAfter) continue;
            double r = merged.close[i] / merged.close[i - 1];
            int split = jumpOf(r);
            if (split == 0) continue;
            boolean seen = false;
            for (Action a : known) if (a.symbol.equals(have.symbol) && a.day == d) seen = true;
            for (Action a : found) if (a.day == d) seen = true;
            if (!seen) found.add(new Action(have.symbol, "split_suspected", d, snapped(split), "pending", now, src,
                    "하루 ×" + num(r) + " · 겹친 날은 그대로", "", 0));
        }
        return new Joined(merged, before, found);
    }
    private static int firstDayAfter(Bars b, int d) {
        for (int i = 0; i < b.size; i++) if (b.day[i] > d) return b.day[i];
        return d + 1;
    }

    /**
     * The bars as the radar computes them: each suspected split still waiting is applied in memory (the days before it on the
     * new basis), so the jump is not a move. The kept bars are not changed.
     */
    public static Bars adjusted(Bars b, List<Action> pending) {
        Bars out = b;
        for (Action p : pending) {
            if (!p.kind.equals("split_suspected") || !p.status.equals("pending")) continue;
            out = rescale(out, p.day - 1, p.factor);
        }
        return out;
    }

    // ---- tickers that leave the market ----

    /**
     * Symbols that are gone: no bars for the last closed session and not in the market's list. For each, the ticker its CIK
     * (known from an earlier read of SEC's list) carries now, when exactly one ticker the earlier list did not have (and the
     * market lists, when the list is known) carries it: a ticker change. A CIK with no ticker at all after GONE_DAYS sessions
     * gone: delisted or acquired. Anything else (no CIK known, the old ticker still at SEC, two new tickers) is left as it is.
     */
    public static List<Action> renames(Collection<String> gone, Map<String, Long> knownCik, Map<String, Long> nowCiks,
                                       Set<String> beforeTickers, Set<String> listed, Map<String, Integer> goneDays, long now, int today) {
        List<Action> out = new ArrayList<>();
        for (String sym : gone) {
            Long cik = knownCik.get(sym);
            if (cik == null || cik <= 0) continue;
            String dashed = sym.replace('.', '-');
            if (cik.equals(nowCiks.get(sym)) || cik.equals(nowCiks.get(dashed))) continue;
            List<String> carriers = new ArrayList<>();
            for (Map.Entry<String, Long> e : nowCiks.entrySet()) if (cik.equals(e.getValue())) carriers.add(e.getKey());
            Collections.sort(carriers);
            if (carriers.isEmpty()) {
                if (goneDays.getOrDefault(sym, 0) >= GONE_DAYS)
                    out.add(new Action(sym, "delisted", today, Double.NaN, "applied", now, "sec", goneDays.get(sym) + "거래일 동안 시세·목록에 없음", "", cik));
                continue;
            }
            List<String> fresh = new ArrayList<>();
            for (String c : carriers) {
                String dotted = c.replace('-', '.');
                if (beforeTickers.contains(c) || beforeTickers.contains(dotted)) continue;
                if (!listed.isEmpty() && !listed.contains(c) && !listed.contains(dotted)) continue;
                fresh.add(listed.contains(dotted) && !listed.contains(c) ? dotted : c);
            }
            if (fresh.size() != 1) continue;
            out.add(new Action(sym, "ticker_change", today, Double.NaN, "applied", now, "sec", "SEC 목록에서 같은 CIK의 새 티커", fresh.get(0), cik));
        }
        return out;
    }

    static double median(List<Double> xs) {
        List<Double> s = new ArrayList<>(xs);
        Collections.sort(s);
        int n = s.size();
        return n == 0 ? Double.NaN : n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }
}
