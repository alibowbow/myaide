package dev.jun.gyeot.core.radar;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Catalysts (news, policy, filings, research) as records with where they came from, and how much each one weighs for a
 * theme. Whether a catalyst is confirmed is decided from its sources' pages once they were retrieved and read (Sources.ladder),
 * never from a domain alone and never by asking models to vote: until then it is url_unchecked. A policy's stage matters: a
 * remark weighs less than a law, a law less than a budget, procurement, contract or revenue (expectation turning into spending),
 * and the stage a source's own sentence shows wins over the stage a model claimed (only ever down).
 *
 * One event is one catalyst (spec §4): the same news collected again, by another model, from another outlet or a re-quote, is
 * merged into the first one (canonical id, aliases, mentions) by address (normalized: no tracking parameters, no AMP), and by
 * title, theme or company and time. Its times stay apart: event_time (when it happened), published_at (when the source said
 * it), first_seen_at (when the radar first had it: what a backtest may know), collected_at (the latest time it came again) and
 * verified_at; an unknown date is null, never "now", and an undated catalyst weighs less. Plain Java (tools/MetaRadarRegression).
 */
public final class Catalysts {
    private Catalysts() {}

    /** Stages in order of how far an idea has become money. */
    public static final List<String> STAGES = List.of("remark", "research", "recommendation", "proposal", "bill", "tech_breakthrough",
            "product", "certification", "law", "budget", "procurement", "contract", "revenue", "other");
    public static final List<String> STAGE_LABELS = List.of("단순 발언", "연구 발표", "권고", "정책 제안", "법안 제출", "기술 돌파",
            "제품 발표", "인증", "법률 확정", "예산 승인", "실제 조달", "실제 계약", "실제 매출", "기타");
    static final double[] STAGE_WEIGHT = {0.2, 0.3, 0.4, 0.45, 0.5, 0.55, 0.55, 0.65, 0.8, 0.85, 0.9, 0.95, 1.0, 0.3};
    /** Stages that are obligations or money already moving: what keeps a theme alive past the headlines. */
    public static final Set<String> HARD = Set.of("certification", "law", "budget", "procurement", "contract", "revenue");

    public static String stageLabel(String stage) {
        int i = STAGES.indexOf(stage);
        return i < 0 ? "기타" : STAGE_LABELS.get(i);
    }
    public static double stageWeight(String stage) {
        int i = STAGES.indexOf(stage);
        return i < 0 ? 0.3 : STAGE_WEIGHT[i];
    }

    // ---- sources ----

    /** Hosts whose pages are the record itself: governments, regulators, the SEC, research archives, patent offices. */
    static final List<String> OFFICIAL = List.of(".gov", ".mil", "europa.eu", "nato.int", "gov.uk", "bund.de", "go.kr", "go.jp", "gc.ca", "gov.au",
            "arxiv.org", "patents.google.com", "nature.com", "science.org", "ieee.org", "acm.org", "iacr.org", "ietf.org");
    static final List<String> PRESS = List.of("businesswire.com", "globenewswire.com", "prnewswire.com", "accesswire.com", "newsfilecorp.com");
    static final List<String> SOCIAL = List.of("x.com", "twitter.com", "reddit.com", "stocktwits.com", "youtube.com", "youtu.be", "t.me",
            "facebook.com", "instagram.com", "tiktok.com", "threads.net", "discord.com");

    public static String host(String url) {
        try {
            URI u = new URI(url.trim());
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) return "";
            String h = u.getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        } catch (Exception e) { return ""; }
    }
    static boolean endsWithHost(String host, String suffix) {
        if (suffix.startsWith(".")) return host.endsWith(suffix);
        return host.equals(suffix) || host.endsWith("." + suffix);
    }
    /** official, filing, press_release, social, news, or "" for no usable URL. */
    public static String kind(String url) {
        String h = host(url);
        if (h.isEmpty()) return "";
        if (endsWithHost(h, "sec.gov")) return "filing";
        for (String s : OFFICIAL) if (endsWithHost(h, s)) return "official";
        for (String s : PRESS) if (endsWithHost(h, s)) return "press_release";
        for (String s : SOCIAL) if (endsWithHost(h, s)) return "social";
        return "news";
    }
    /** The registrable part of a host, roughly (two labels; three for a two-letter country code under co./com./go.). */
    static String site(String host) {
        String[] p = host.split("\\.");
        if (p.length <= 2) return host;
        boolean cc = p[p.length - 1].length() == 2 && List.of("co", "com", "go", "or", "ac", "gov").contains(p[p.length - 2]);
        int keep = cc ? 3 : 2;
        StringBuilder b = new StringBuilder();
        for (int i = p.length - keep; i < p.length; i++) { if (b.length() > 0) b.append('.'); b.append(p[i]); }
        return b.toString();
    }

    /**
     * What the addresses alone would say (kept for the theme candidates' second-AI rule, Agents.promote): an official or filing
     * address, or two different news sites; company_claim for only a release; rumor for only social posts. Not a verification
     * of any claim: a catalyst's status comes from Sources.ladder once its pages were read.
     */
    public static String verify(List<String> urls) {
        boolean official = false, press = false, social = false;
        Set<String> newsSites = new LinkedHashSet<>();
        for (String u : urls) {
            String k = kind(u);
            switch (k) {
                case "official", "filing" -> official = true;
                case "press_release" -> press = true;
                case "social" -> social = true;
                case "news" -> newsSites.add(site(host(u)));
                default -> { }
            }
        }
        if (official || newsSites.size() >= 2) return "verified";
        if (press) return "company_claim";
        if (!newsSites.isEmpty()) return "unverified";
        if (social) return "rumor";
        return "unverified";
    }
    public static boolean primary(List<String> urls) {
        for (String u : urls) { String k = kind(u); if (k.equals("official") || k.equals("filing") || k.equals("press_release")) return true; }
        return false;
    }
    /** How much a rung of the ladder weighs (Sources.LADDER); a status saved before the ladder reads as url_unchecked. */
    static double verifyWeight(String status) {
        return switch (status) {
            case "independently_confirmed" -> 1.0;
            case "claim_supported" -> 0.8;
            case "company_claim" -> 0.6;
            case "partially_supported" -> 0.5;
            case "source_retrieved" -> 0.35;
            case "url_unchecked" -> 0.3;
            case "conflicting" -> 0.25;
            case "rumor" -> 0.15;
            case "refuted" -> 0.0;
            default -> 0.3;
        };
    }
    /** The claim was found in a source that is not the company's own: what counts as 검증 (and a hard catalyst). */
    public static boolean confirmed(String status) { return status.equals("independently_confirmed") || status.equals("claim_supported"); }
    /** An undated catalyst (its source gave no date) weighs this much of a dated one: its age is a guess. */
    public static final double UNDATED = 0.6;
    /** Statuses saved before the ladder (from domains alone): read as not yet checked, so the pages are read again. */
    static String fromOld(String status) {
        return switch (status) {
            case "verified", "unverified", "" -> "url_unchecked";
            default -> Sources.LADDER.contains(status) ? status : "url_unchecked";
        };
    }

    // ---- the record ----

    public static final class Catalyst {
        public String id = "", title = "", sourceType = "", verified = "url_unchecked", stage = "other", impact = "positive", duration = "", by = "";
        /** event_time, published_at: 0 when unknown (null in the file); first_seen_at: when the radar first had it; verified_at: last check. */
        public long eventTime, publishedAt, collectedAt, firstSeenAt, verifiedAt;
        public boolean dateKnown, eventKnown;
        public final List<String> urls = new ArrayList<>(), themes = new ArrayList<>(), companies = new ArrayList<>(), counter = new ArrayList<>();
        /** Other ids merged into this one, the models that reported it, addresses the model's own search never returned. */
        public final List<String> aliases = new ArrayList<>(), byAll = new ArrayList<>(), engines = new ArrayList<>(), uncited = new ArrayList<>();
        public final List<Sources.Check> checks = new ArrayList<>();
        public double novelty = 0.5, urgency = 0.5, scale = 0.5, confidence = 0.5;
        public boolean hindsight, corrected, rumorKind;
        /** How many times it was reported (merged reports count once each); the stage the model claimed; the check's note. */
        public int mentions = 1, independent;
        public String stageClaimed = "", note = "", quote = "", engine = "", dateFrom = "";

        /** The moment the catalyst is placed at: its source's date, else when it happened, else when the radar first had it. */
        public long when() { return dateKnown ? publishedAt : eventKnown ? eventTime : firstSeenAt; }
        public Catalyst copy() { return fromJson(toJson()); }

        /** A stable id from what it says and when (the same news collected twice is one catalyst). */
        public static String idFor(String title, long publishedAt) {
            String norm = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            long dayBucket = publishedAt / 86_400_000L;
            return "c" + Long.toHexString((norm.hashCode() * 31L + dayBucket) & 0xffffffffffL);
        }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "catalyst_id", id); Bars.put(o, "title", title);
            Bars.put(o, "event_time", eventKnown ? (Object) eventTime : JSONObject.NULL); Bars.put(o, "published_at", dateKnown ? (Object) publishedAt : JSONObject.NULL);
            Bars.put(o, "date_known", dateKnown); Bars.put(o, "event_known", eventKnown); Bars.put(o, "date_from", dateFrom);
            Bars.put(o, "first_seen_at", firstSeenAt); Bars.put(o, "verified_at", verifiedAt > 0 ? (Object) verifiedAt : JSONObject.NULL);
            Bars.put(o, "collected_at", collectedAt); Bars.put(o, "source_url", urls.isEmpty() ? "" : urls.get(0)); Bars.put(o, "urls", new JSONArray(urls));
            Bars.put(o, "source_type", sourceType); Bars.put(o, "primary_or_secondary", primary(urls) ? "primary" : "secondary");
            Bars.put(o, "verified_status", verified); Bars.put(o, "stage", stage); Bars.put(o, "affected_themes", new JSONArray(themes));
            Bars.put(o, "affected_companies", new JSONArray(companies)); Bars.put(o, "expected_impact", impact);
            Bars.put(o, "novelty", novelty); Bars.put(o, "urgency", urgency); Bars.put(o, "economic_scale", scale); Bars.put(o, "duration", duration);
            Bars.put(o, "confidence", confidence); Bars.put(o, "counter_evidence", new JSONArray(counter)); Bars.put(o, "by", by);
            Bars.put(o, "hindsight", hindsight);
            Bars.put(o, "mentions", mentions); Bars.put(o, "aliases", new JSONArray(aliases)); Bars.put(o, "by_all", new JSONArray(byAll)); Bars.put(o, "engines", new JSONArray(engines));
            Bars.put(o, "uncited", new JSONArray(uncited)); Bars.put(o, "stage_claimed", stageClaimed); Bars.put(o, "verify_note", note);
            Bars.put(o, "quote", quote); Bars.put(o, "engine", engine); Bars.put(o, "corrected", corrected); Bars.put(o, "independent", independent);
            Bars.put(o, "rumor_kind", rumorKind);
            JSONArray cs = new JSONArray();
            for (Sources.Check c : checks) cs.put(c.toJson());
            Bars.put(o, "checks", cs);
            return o;
        }
        public static Catalyst fromJson(JSONObject o) {
            Catalyst c = new Catalyst();
            c.id = o.optString("catalyst_id"); c.title = o.optString("title"); c.eventTime = o.optLong("event_time"); c.publishedAt = o.optLong("published_at");
            c.collectedAt = o.optLong("collected_at"); c.sourceType = o.optString("source_type");
            c.verified = fromOld(o.optString("verified_status", "url_unchecked"));
            c.firstSeenAt = o.optLong("first_seen_at", c.collectedAt); c.verifiedAt = o.optLong("verified_at");
            if (o.has("date_known")) { c.dateKnown = o.optBoolean("date_known") && c.publishedAt > 0; c.eventKnown = o.optBoolean("event_known") && c.eventTime > 0; }
            else {
                // Saved before the times were apart: an unknown date was written as the collection moment itself.
                c.dateKnown = c.publishedAt > 0 && c.publishedAt != c.collectedAt;
                c.eventKnown = c.dateKnown && c.eventTime == c.publishedAt;
                if (!c.dateKnown) c.publishedAt = 0;
                if (!c.eventKnown) c.eventTime = 0;
            }
            c.dateFrom = o.optString("date_from", c.dateKnown ? "model" : "");
            c.mentions = Math.max(1, o.optInt("mentions", 1)); c.independent = o.optInt("independent");
            c.stageClaimed = o.optString("stage_claimed"); c.note = o.optString("verify_note"); c.quote = o.optString("quote"); c.engine = o.optString("engine");
            c.corrected = o.optBoolean("corrected"); c.rumorKind = o.optBoolean("rumor_kind", "rumor".equals(o.optString("verified_status")));
            strings(o.optJSONArray("aliases"), c.aliases); strings(o.optJSONArray("by_all"), c.byAll); strings(o.optJSONArray("engines"), c.engines); strings(o.optJSONArray("uncited"), c.uncited);
            JSONArray cs = o.optJSONArray("checks");
            if (cs != null) for (int i = 0; i < cs.length(); i++) if (cs.optJSONObject(i) != null) c.checks.add(Sources.Check.fromJson(cs.optJSONObject(i)));
            if (c.byAll.isEmpty() && !o.optString("by").isEmpty()) c.byAll.add(o.optString("by"));
            if (c.engines.isEmpty() && !c.engine.isEmpty()) c.engines.add(c.engine);
            c.stage = o.optString("stage", "other"); c.impact = o.optString("expected_impact", "positive"); c.duration = o.optString("duration");
            c.novelty = o.optDouble("novelty", 0.5); c.urgency = o.optDouble("urgency", 0.5); c.scale = o.optDouble("economic_scale", 0.5);
            c.confidence = o.optDouble("confidence", 0.5); c.by = o.optString("by"); c.hindsight = o.optBoolean("hindsight");
            strings(o.optJSONArray("urls"), c.urls); strings(o.optJSONArray("affected_themes"), c.themes);
            strings(o.optJSONArray("affected_companies"), c.companies); strings(o.optJSONArray("counter_evidence"), c.counter);
            if (c.urls.isEmpty() && !o.optString("source_url").isBlank()) c.urls.add(o.optString("source_url"));
            return c;
        }
    }
    static void strings(JSONArray a, List<String> into) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) { String s = a.optString(i, "").trim(); if (!s.isEmpty() && !into.contains(s)) into.add(s); }
    }

    // ---- a theme's catalysts as of a moment ----

    public record Stats(double score, int count, int verified, int hard, int independent, long latest, boolean any) {
        public double verifiedShare() { return count == 0 ? Double.NaN : (double) verified / count; }
        public double hardShare() { return count == 0 ? Double.NaN : (double) hard / count; }
    }
    /** Half-life of a catalyst's weight: three weeks. */
    public static final double HALF_LIFE_DAYS = 21;

    /**
     * The catalyst score of a theme as of a moment: each catalyst's stage × verification × scale × novelty, decayed by age,
     * summed and mapped to 0..100. Only catalysts published by then, and (honest backtests) collected by then: a catalyst
     * collected after the moment is hindsight and stays out unless asked (`hindsightOk`). `researched`: whether research for
     * this theme ever ran by then (no research is "unknown", not zero).
     */
    public static Stats stats(String theme, List<Catalyst> all, long asOf, boolean hindsightOk, boolean researched) {
        double sum = 0; int count = 0, verified = 0, hard = 0; long latest = 0;
        Set<String> sites = new LinkedHashSet<>();
        for (Catalyst c : all) {
            long when = c.when();
            if (!c.themes.contains(theme) || when > asOf || c.verified.equals("refuted")) continue;
            // What the radar could know then: first_seen_at (a later report of the same event does not move it back in time).
            if (!hindsightOk && (c.hindsight || c.firstSeenAt > asOf)) continue;
            double ageDays = Math.max(0, (asOf - when) / 86_400_000.0);
            if (ageDays > 180) continue;
            double w = stageWeight(c.stage) * verifyWeight(c.verified) * (0.5 + c.scale) * (0.5 + c.novelty) * Math.pow(0.5, ageDays / HALF_LIFE_DAYS);
            if (!c.dateKnown && !c.eventKnown) w *= UNDATED;
            if (c.corrected) w *= 0.7;
            if (c.impact.equals("negative")) w = -w * 0.5;
            sum += w; count++;
            boolean ok = confirmed(c.verified);
            if (ok) verified++;
            // A hard catalyst is one whose stage a read source showed (a claimed contract only a model said is not one).
            if (HARD.contains(c.stage) && (ok || c.verified.equals("company_claim") && filed(c))) hard++;
            latest = Math.max(latest, when);
            // Independent outlets: the sites whose read page said it (addresses alone are not sources).
            for (Sources.Check k : c.checks) if (k.read() && k.level().equals("full") && !k.company()) sites.add(k.site());
        }
        double score = 100 * (1 - Math.exp(-Math.max(0, sum) / 1.2));
        return new Stats(Math.round(score * 10) / 10.0, count, verified, hard, sites.size(), latest, researched || count > 0);
    }
    static boolean filed(Catalyst c) {
        for (Sources.Check k : c.checks) if (k.kind().equals("filing") && k.level().equals("full")) return true;
        return false;
    }

    // ---- one event, one catalyst ----

    /** Window for two reports to be one event: three days between dated ones, a week between undated ones' first sightings. */
    static final long DATED_WINDOW = 3 * 86_400_000L, UNDATED_WINDOW = 7 * 86_400_000L;

    /**
     * Whether two reports are one event: an alias of the other; else close in time, about the same theme or company, no clash of
     * numbers ($5M is not $50M) or of stage (a bill and the law it became are two events), and the same title in other words
     * (character pairs, 0.62) or a shared source address with a similar title (0.4).
     */
    public static boolean same(Catalyst a, Catalyst b) {
        if (a.id.equals(b.id) || a.aliases.contains(b.id) || b.aliases.contains(a.id)) return true;
        boolean overlap = false;
        for (String t : a.themes) overlap |= b.themes.contains(t);
        for (String t : a.companies) overlap |= b.companies.contains(t);
        if (!overlap && !(a.themes.isEmpty() && a.companies.isEmpty()) && !(b.themes.isEmpty() && b.companies.isEmpty())) return false;
        boolean dated = (a.dateKnown || a.eventKnown) && (b.dateKnown || b.eventKnown);
        long gap = dated ? Math.abs(a.when() - b.when()) : Math.abs(a.firstSeenAt - b.firstSeenAt);
        if (gap > (dated ? DATED_WINDOW : UNDATED_WINDOW)) return false;
        Set<String> na = Sources.numbers(a.title), nb = Sources.numbers(b.title);
        na.removeIf(n -> n.length() <= 2); nb.removeIf(n -> n.length() <= 2);
        if (!na.isEmpty() && !nb.isEmpty()) { Set<String> both = new LinkedHashSet<>(na); both.retainAll(nb); if (both.isEmpty()) return false; }
        double sim = similarity(a.title, b.title);
        if (!a.stage.equals(b.stage) && !a.stage.equals("other") && !b.stage.equals("other") && sim < 0.85) return false;
        if (sim >= 0.62) return true;
        if (sim < 0.4) return false;
        Set<String> ua = new LinkedHashSet<>();
        for (String u : a.urls) if (!Sources.homepage(u)) ua.add(Sources.normalize(u));
        for (String u : b.urls) if (!Sources.homepage(u) && ua.contains(Sources.normalize(u))) return true;
        return false;
    }
    /** Dice similarity of two titles' character pairs (letters and digits only, lower case): 1 the same, 0 nothing shared. */
    public static double similarity(String a, String b) {
        List<String> x = pairs(a), y = pairs(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        java.util.Map<String, Integer> count = new java.util.HashMap<>();
        for (String p : x) count.merge(p, 1, Integer::sum);
        int common = 0;
        for (String p : y) { Integer n = count.get(p); if (n != null && n > 0) { common++; count.put(p, n - 1); } }
        return 2.0 * common / (x.size() + y.size());
    }
    static List<String> pairs(String s) {
        String t = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
        List<String> out = new ArrayList<>();
        for (int i = 0; i + 1 < t.length(); i++) out.add(t.substring(i, i + 2));
        return out;
    }
    /**
     * Merges a report into the event it repeats: addresses (one per normalized address), themes, companies, the earliest known
     * dates and first sighting, the latest collection, the models that said it, the checks; the lower stage of the two (the
     * stage a source shows is checked again later); a report already merged (an alias) adds nothing to the mentions.
     */
    public static void merge(Catalyst into, Catalyst other) {
        boolean again = other.id.equals(into.id) || into.aliases.contains(other.id);
        if (!again) { into.mentions += other.mentions; into.aliases.add(other.id); }
        for (String a : other.aliases) if (!a.equals(into.id) && !into.aliases.contains(a)) into.aliases.add(a);
        Set<String> seen = new LinkedHashSet<>();
        for (String u : into.urls) seen.add(Sources.normalize(u));
        for (String u : other.urls) if (seen.add(Sources.normalize(u))) into.urls.add(u);
        for (String t : other.themes) if (!into.themes.contains(t)) into.themes.add(t);
        for (String t : other.companies) if (!into.companies.contains(t)) into.companies.add(t);
        for (String t : other.counter) if (!into.counter.contains(t) && into.counter.size() < 5) into.counter.add(t);
        for (String t : other.byAll) if (!into.byAll.contains(t)) into.byAll.add(t);
        for (String t : other.engines) if (!into.engines.contains(t)) into.engines.add(t);
        for (String t : other.uncited) if (!into.uncited.contains(t)) into.uncited.add(t);
        if (other.firstSeenAt > 0 && (into.firstSeenAt == 0 || other.firstSeenAt < into.firstSeenAt)) into.firstSeenAt = other.firstSeenAt;
        into.collectedAt = Math.max(into.collectedAt, other.collectedAt);
        if (other.dateKnown && (!into.dateKnown || other.publishedAt < into.publishedAt)) { into.publishedAt = other.publishedAt; into.dateKnown = true; into.dateFrom = other.dateFrom; }
        if (other.eventKnown && (!into.eventKnown || other.eventTime < into.eventTime)) { into.eventTime = other.eventTime; into.eventKnown = true; }
        if (into.quote.isEmpty()) into.quote = other.quote;
        Set<String> checked = new LinkedHashSet<>();
        for (Sources.Check c : into.checks) checked.add(c.norm());
        for (Sources.Check c : other.checks) if (checked.add(c.norm())) into.checks.add(c);
        if (stageWeight(other.stage) < stageWeight(into.stage) && !other.stage.equals("other")) into.stage = other.stage;
        if (!into.impact.equals(other.impact)) into.impact = "mixed";
        into.confidence = Math.max(into.confidence, other.confidence);
        into.hindsight = into.hindsight && other.hindsight;
        into.rumorKind = into.rumorKind && other.rumorKind;
        if (!into.checks.isEmpty()) {
            Sources.Verdict v = Sources.ladder(into.checks, into.stage, into.rumorKind);
            into.verified = v.status(); into.note = v.note(); into.corrected = v.corrected(); into.independent = v.independent();
        } else if (!into.verified.equals(other.verified)) into.verified = into.rumorKind ? "rumor" : "url_unchecked";
    }
    /**
     * The file's rows as events: the newest row of each id, then reports of one event merged into the first seen (the file keeps
     * every row; reports saved before the merge was there merge here). Rows in file order.
     */
    public static List<Catalyst> canonical(List<Catalyst> rows) {
        java.util.Map<String, Catalyst> latest = new java.util.LinkedHashMap<>();
        for (Catalyst c : rows) latest.put(c.id, c);
        List<Catalyst> sorted = new ArrayList<>(latest.values());
        sorted.sort(java.util.Comparator.comparingLong((Catalyst c) -> c.firstSeenAt > 0 ? c.firstSeenAt : c.collectedAt));
        List<Catalyst> out = new ArrayList<>();
        java.util.Map<String, List<Catalyst>> index = new java.util.HashMap<>();
        java.util.Map<String, Catalyst> byId = new java.util.HashMap<>();
        for (Catalyst c : sorted) {
            Catalyst into = byId.get(c.id);
            if (into == null) for (String a : c.aliases) if ((into = byId.get(a)) != null) break;
            if (into == null) {
                Set<Catalyst> near = new LinkedHashSet<>();
                for (String t : c.themes) near.addAll(index.getOrDefault("t:" + t, List.of()));
                for (String t : c.companies) near.addAll(index.getOrDefault("c:" + t, List.of()));
                if (c.themes.isEmpty() && c.companies.isEmpty()) near.addAll(out);
                for (Catalyst x : near) if (same(x, c)) { into = x; break; }
            }
            if (into != null) {
                merge(into, c);
                byId.put(c.id, into);
                for (String a : c.aliases) byId.put(a, into);
                for (String t : c.themes) index.computeIfAbsent("t:" + t, k -> new ArrayList<>()).add(into);
                for (String t : c.companies) index.computeIfAbsent("c:" + t, k -> new ArrayList<>()).add(into);
                continue;
            }
            out.add(c);
            byId.put(c.id, c);
            for (String a : c.aliases) byId.put(a, c);
            for (String t : c.themes) index.computeIfAbsent("t:" + t, k -> new ArrayList<>()).add(c);
            for (String t : c.companies) index.computeIfAbsent("c:" + t, k -> new ArrayList<>()).add(c);
        }
        return out;
    }
}
