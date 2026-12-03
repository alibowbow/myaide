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
 * theme. Whether a catalyst is verified is decided here from its sources, never by asking models to vote: an official or
 * filing source, or two independent secondary outlets; a company's own press release is a claim; social posts are rumors.
 * A policy's stage matters: a remark weighs less than a law, a law less than a budget, procurement, contract or revenue
 * (expectation turning into spending). Plain Java (tools/MetaRadarRegression).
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
     * verified: an official or filing source, or two different news sites. company_claim: only the company's own release.
     * rumor: only social posts. unverified: one news site, or nothing usable. Models voting is not a source.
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
    static double verifyWeight(String status) {
        return switch (status) {
            case "verified" -> 1.0;
            case "company_claim" -> 0.6;
            case "unverified" -> 0.45;
            case "rumor" -> 0.15;
            default -> 0.0; // refuted
        };
    }

    // ---- the record ----

    public static final class Catalyst {
        public String id = "", title = "", sourceType = "", verified = "unverified", stage = "other", impact = "positive", duration = "", by = "";
        public long eventTime, publishedAt, collectedAt;
        public final List<String> urls = new ArrayList<>(), themes = new ArrayList<>(), companies = new ArrayList<>(), counter = new ArrayList<>();
        public double novelty = 0.5, urgency = 0.5, scale = 0.5, confidence = 0.5;
        public boolean hindsight;

        /** A stable id from what it says and when (the same news collected twice is one catalyst). */
        public static String idFor(String title, long publishedAt) {
            String norm = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            long dayBucket = publishedAt / 86_400_000L;
            return "c" + Long.toHexString((norm.hashCode() * 31L + dayBucket) & 0xffffffffffL);
        }
        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            Bars.put(o, "catalyst_id", id); Bars.put(o, "title", title); Bars.put(o, "event_time", eventTime); Bars.put(o, "published_at", publishedAt);
            Bars.put(o, "collected_at", collectedAt); Bars.put(o, "source_url", urls.isEmpty() ? "" : urls.get(0)); Bars.put(o, "urls", new JSONArray(urls));
            Bars.put(o, "source_type", sourceType); Bars.put(o, "primary_or_secondary", primary(urls) ? "primary" : "secondary");
            Bars.put(o, "verified_status", verified); Bars.put(o, "stage", stage); Bars.put(o, "affected_themes", new JSONArray(themes));
            Bars.put(o, "affected_companies", new JSONArray(companies)); Bars.put(o, "expected_impact", impact);
            Bars.put(o, "novelty", novelty); Bars.put(o, "urgency", urgency); Bars.put(o, "economic_scale", scale); Bars.put(o, "duration", duration);
            Bars.put(o, "confidence", confidence); Bars.put(o, "counter_evidence", new JSONArray(counter)); Bars.put(o, "by", by);
            Bars.put(o, "hindsight", hindsight);
            return o;
        }
        public static Catalyst fromJson(JSONObject o) {
            Catalyst c = new Catalyst();
            c.id = o.optString("catalyst_id"); c.title = o.optString("title"); c.eventTime = o.optLong("event_time"); c.publishedAt = o.optLong("published_at");
            c.collectedAt = o.optLong("collected_at"); c.sourceType = o.optString("source_type"); c.verified = o.optString("verified_status", "unverified");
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
            if (!c.themes.contains(theme) || c.publishedAt > asOf || c.verified.equals("refuted")) continue;
            if (!hindsightOk && (c.hindsight || c.collectedAt > asOf)) continue;
            double ageDays = Math.max(0, (asOf - c.publishedAt) / 86_400_000.0);
            if (ageDays > 180) continue;
            double w = stageWeight(c.stage) * verifyWeight(c.verified) * (0.5 + c.scale) * (0.5 + c.novelty) * Math.pow(0.5, ageDays / HALF_LIFE_DAYS);
            if (c.impact.equals("negative")) w = -w * 0.5;
            sum += w; count++;
            if (c.verified.equals("verified")) verified++;
            if (HARD.contains(c.stage)) hard++;
            latest = Math.max(latest, c.publishedAt);
            for (String u : c.urls) if (!host(u).isEmpty()) sites.add(site(host(u)));
        }
        double score = 100 * (1 - Math.exp(-Math.max(0, sum) / 1.2));
        return new Stats(Math.round(score * 10) / 10.0, count, verified, hard, sites.size(), latest, researched || count > 0);
    }
}
