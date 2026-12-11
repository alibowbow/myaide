package dev.jun.gyeot.core.radar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Finding themes the list does not have yet, from both ends at once. From the market: the whole market's last session
 * (every listed stock), looking for unusual movers on heavy volume, industries where several move together, and movers
 * that belong to no watched theme (their cause is then traced by research). From the narrative: catalysts and research
 * findings clustered by TF-IDF cosine similarity (a deterministic stand-in for embeddings, named as such), each cluster
 * measured for novelty against the themes' own words and for speed (the last 3 days against the 11 before). A cluster that
 * is new, fast and from more than one source becomes a candidate; research verifies it before it is promoted.
 * Plain Java (tools/MetaRadarRegression).
 */
public final class Discovery {
    private Discovery() {}

    public static final String METHOD = "TF-IDF 코사인 유사도 군집 (임베딩 대신 · 결정론적)";

    public record Mover(String symbol, String name, String industry, double changePct, double dollars, double relVolume, double marketCap, boolean themed) {}
    public record Cluster(String kind, String key, String label, List<String> symbols, double strength, String why) {
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "kind", kind); Bars.put(o, "key", key); Bars.put(o, "label", label); Bars.put(o, "symbols", new JSONArray(symbols));
            Bars.put(o, "strength", Math.round(strength * 100) / 100.0); Bars.put(o, "why", why);
            return o;
        }
    }

    /**
     * Unusual movers in the whole market's last session: up 8% or more, at least $5M traded, a price of $1 or more, and (when
     * the app has the stock's past volumes from its own snapshots) twice its average volume. avgVolume: symbol → average
     * daily shares over the snapshots before; may be empty in the first days.
     */
    public static List<Mover> movers(List<Feeds.Listing> market, Map<String, Double> avgVolume, Set<String> themed) {
        return movers(market, avgVolume, themed, 1);
    }
    /**
     * share: how much of a day the list's volumes hold (1 for a closed session). In a session the shares so far are set against
     * the average day's shares by now (average × share), not against a whole day: a session's mover was held to a whole day's
     * volume before and passed only late in the day.
     */
    public static List<Mover> movers(List<Feeds.Listing> market, Map<String, Double> avgVolume, Set<String> themed, double share) {
        double by = Bars.good(share) && share > 0 ? Math.min(1, share) : 1;
        List<Mover> out = new ArrayList<>();
        for (Feeds.Listing l : market) {
            if (!Bars.good(l.changePct()) || !Bars.good(l.last()) || l.volume() <= 0) continue;
            double dollars = l.last() * l.volume();
            if (l.changePct() < 0.08 || l.last() < 1 || dollars < 5e6) continue;
            Double avg = avgVolume == null ? null : avgVolume.get(l.symbol());
            double rel = avg != null && avg > 0 ? l.volume() / (avg * by) : Double.NaN;
            if (Bars.good(rel) && rel < 2) continue;
            out.add(new Mover(l.symbol(), l.name(), l.industry(), l.changePct(), dollars, rel, l.marketCap(), themed.contains(l.symbol())));
        }
        out.sort(Comparator.comparingDouble((Mover m) -> -m.dollars()));
        return out;
    }

    /** Industries where three or more stocks moved unusually and at least a quarter of the industry rose. */
    public static List<Cluster> industries(List<Feeds.Listing> market, List<Mover> movers) {
        Map<String, int[]> counts = new HashMap<>();
        for (Feeds.Listing l : market) {
            if (l.industry().isEmpty() || !Bars.good(l.changePct())) continue;
            int[] c = counts.computeIfAbsent(l.industry(), k -> new int[2]);
            c[0]++; if (l.changePct() > 0) c[1]++;
        }
        Map<String, List<Mover>> byIndustry = new LinkedHashMap<>();
        for (Mover m : movers) if (!m.industry().isEmpty()) byIndustry.computeIfAbsent(m.industry(), k -> new ArrayList<>()).add(m);
        List<Cluster> out = new ArrayList<>();
        for (Map.Entry<String, List<Mover>> e : byIndustry.entrySet()) {
            int[] c = counts.getOrDefault(e.getKey(), new int[]{0, 0});
            double upShare = c[0] > 0 ? (double) c[1] / c[0] : 0;
            if (e.getValue().size() < 3 || upShare < 0.25) continue;
            List<String> syms = new ArrayList<>();
            for (Mover m : e.getValue()) syms.add(m.symbol());
            out.add(new Cluster("industry", "ind:" + e.getKey(), e.getKey(), syms, e.getValue().size() * upShare,
                    "급등 " + e.getValue().size() + "종목 · 업종 상승 비율 " + Math.round(upShare * 100) + "%"));
        }
        out.sort(Comparator.comparingDouble((Cluster c) -> -c.strength()));
        return out;
    }

    /** Movers that no watched theme holds: their cause is unknown to the radar (reverse-tracing asks research why). */
    public static List<Mover> unthemed(List<Mover> movers) {
        List<Mover> out = new ArrayList<>();
        for (Mover m : movers) if (!m.themed()) out.add(m);
        return out;
    }

    // ---- the narrative side ----

    public record Doc(String id, String text, String source, long at) {}

    static final Set<String> STOP = Set.of("the", "and", "for", "with", "that", "this", "from", "will", "are", "was", "has", "have", "its", "into",
            "inc", "corp", "company", "companies", "stock", "stocks", "shares", "share", "market", "new", "said", "says", "announces", "announced",
            "report", "reports", "after", "over", "more", "than", "about", "their", "they", "which", "also", "could", "would", "year",
            "관련", "발표", "기업", "시장", "주가", "종목", "회사", "이번", "통해", "대한", "위한", "있는", "있다", "했다", "한다");

    public static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String[] words = text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}-]+");
        String prev = null;
        for (String w : words) {
            w = w.replaceAll("^-+|-+$", "");
            boolean hangul = !w.isEmpty() && Character.UnicodeScript.of(w.codePointAt(0)) == Character.UnicodeScript.HANGUL;
            if (w.isEmpty() || STOP.contains(w) || (!hangul && w.length() < 3) || (hangul && w.length() < 2) || w.chars().allMatch(Character::isDigit)) { prev = null; continue; }
            out.add(w);
            if (prev != null && !hangul) out.add(prev + " " + w);
            prev = hangul ? null : w;
        }
        return out;
    }
    static Map<String, Double> tf(List<String> toks) {
        Map<String, Double> m = new HashMap<>();
        for (String t : toks) m.merge(t, 1.0, Double::sum);
        return m;
    }
    static Map<String, Double> tfidf(Map<String, Double> tf, Map<String, Integer> df, int n) {
        Map<String, Double> v = new HashMap<>();
        double norm = 0;
        for (Map.Entry<String, Double> e : tf.entrySet()) {
            double idf = Math.log((1.0 + n) / (1.0 + df.getOrDefault(e.getKey(), 0))) + 1;
            double x = (1 + Math.log(e.getValue())) * idf;
            v.put(e.getKey(), x); norm += x * x;
        }
        norm = Math.sqrt(norm);
        if (norm > 0) for (Map.Entry<String, Double> e : v.entrySet()) e.setValue(e.getValue() / norm);
        return v;
    }
    public static double cosine(Map<String, Double> a, Map<String, Double> b) {
        if (a.size() > b.size()) { Map<String, Double> t = a; a = b; b = t; }
        double dot = 0;
        for (Map.Entry<String, Double> e : a.entrySet()) { Double y = b.get(e.getKey()); if (y != null) dot += e.getValue() * y; }
        return dot;
    }

    public record Narrative(List<String> docIds, List<String> terms, int docs, int sources, double velocity, double novelty, String nearestTheme,
                            double nearestSimilarity, boolean candidate) {
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "docs", docs); Bars.put(o, "doc_ids", new JSONArray(docIds)); Bars.put(o, "terms", new JSONArray(terms));
            Bars.put(o, "sources", sources); Bars.put(o, "velocity", Math.round(velocity * 100) / 100.0); Bars.put(o, "novelty", Math.round(novelty * 100) / 100.0);
            Bars.put(o, "nearest_theme", nearestTheme); Bars.put(o, "nearest_similarity", Math.round(nearestSimilarity * 100) / 100.0);
            Bars.put(o, "candidate", candidate); Bars.put(o, "method", METHOD);
            return o;
        }
    }

    /**
     * Clusters the documents (single pass: a document joins the most similar cluster centroid at or above `threshold`), then
     * measures each cluster against the themes (id → words). A cluster is a candidate when it has 3+ documents from 2+
     * sources, is new (novelty ≥ 0.6: little like any theme), and is speeding up (velocity ≥ 1).
     */
    public static List<Narrative> narratives(List<Doc> docs, Map<String, String> themeWords, long now, double threshold) {
        List<List<String>> toks = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();
        for (Doc d : docs) {
            List<String> t = tokens(d.text());
            toks.add(t);
            for (String w : new LinkedHashSet<>(t)) df.merge(w, 1, Integer::sum);
        }
        Map<String, Map<String, Double>> themeVecs = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : themeWords.entrySet()) {
            List<String> t = tokens(e.getValue());
            for (String w : new LinkedHashSet<>(t)) df.merge(w, 1, Integer::sum);
        }
        int n = docs.size() + themeWords.size();
        for (Map.Entry<String, String> e : themeWords.entrySet()) themeVecs.put(e.getKey(), tfidf(tf(tokens(e.getValue())), df, n));
        List<Map<String, Double>> vecs = new ArrayList<>();
        for (List<String> t : toks) vecs.add(tfidf(tf(t), df, n));
        List<List<Integer>> clusters = new ArrayList<>();
        List<Map<String, Double>> centroids = new ArrayList<>();
        for (int i = 0; i < vecs.size(); i++) {
            if (vecs.get(i).isEmpty()) continue;
            int best = -1; double bestSim = threshold;
            for (int c = 0; c < centroids.size(); c++) {
                double sim = cosine(vecs.get(i), centroids.get(c));
                if (sim >= bestSim) { bestSim = sim; best = c; }
            }
            if (best < 0) { clusters.add(new ArrayList<>(List.of(i))); centroids.add(new HashMap<>(vecs.get(i))); }
            else { clusters.get(best).add(i); centroids.set(best, centroid(clusters.get(best), vecs)); }
        }
        List<Narrative> out = new ArrayList<>();
        for (int c = 0; c < clusters.size(); c++) {
            List<Integer> members = clusters.get(c);
            Set<String> sources = new LinkedHashSet<>();
            List<String> ids = new ArrayList<>();
            int recent = 0, before = 0;
            for (int i : members) {
                Doc d = docs.get(i);
                ids.add(d.id()); sources.add(d.source());
                double age = (now - d.at()) / 86_400_000.0;
                if (age <= 3) recent++; else if (age <= 14) before++;
            }
            double velocity = before == 0 ? (recent > 0 ? recent : 0) : recent / (before * 3.0 / 11.0);
            String nearest = ""; double nearestSim = 0;
            for (Map.Entry<String, Map<String, Double>> e : themeVecs.entrySet()) {
                double sim = cosine(centroids.get(c), e.getValue());
                if (sim > nearestSim) { nearestSim = sim; nearest = e.getKey(); }
            }
            double novelty = 1 - nearestSim;
            List<String> terms = topTerms(centroids.get(c), 6);
            boolean candidate = members.size() >= 3 && sources.size() >= 2 && novelty >= 0.6 && velocity >= 1;
            out.add(new Narrative(ids, terms, members.size(), sources.size(), velocity, novelty, nearest, nearestSim, candidate));
        }
        out.sort(Comparator.comparingInt((Narrative x) -> -x.docs()));
        return out;
    }
    static Map<String, Double> centroid(List<Integer> members, List<Map<String, Double>> vecs) {
        Map<String, Double> c = new HashMap<>();
        for (int i : members) for (Map.Entry<String, Double> e : vecs.get(i).entrySet()) c.merge(e.getKey(), e.getValue(), Double::sum);
        double norm = 0;
        for (double v : c.values()) norm += v * v;
        norm = Math.sqrt(norm);
        if (norm > 0) for (Map.Entry<String, Double> e : c.entrySet()) e.setValue(e.getValue() / norm);
        return c;
    }
    static List<String> topTerms(Map<String, Double> v, int k) {
        List<Map.Entry<String, Double>> es = new ArrayList<>(v.entrySet());
        es.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : es) { if (out.size() >= k) break; out.add(e.getKey()); }
        return out;
    }
}
