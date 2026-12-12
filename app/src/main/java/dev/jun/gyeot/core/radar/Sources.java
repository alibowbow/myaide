package dev.jun.gyeot.core.radar;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Checking a catalyst against the pages it names (spec §3): a source counts only once its page was retrieved and read, never
 * because of its domain alone. A page is read for its title, its dates (published, modified), its canonical address, whether it
 * marks a correction, which outlets it re-quotes ("according to Reuters"), and whether it says the claim: the finding's quote in
 * the original language, else the claim's numbers, names and tickers, near each other. The ladder then says how far the claim
 * got: url_unchecked → source_retrieved → partially_supported → claim_supported → independently_confirmed (two independent
 * outlets, or a government record), with company_claim (only the company's own release or IR), conflicting and refuted apart.
 * A home page is not a source; a paper supports research, not a contract; a press release is not independent. The page's text is
 * only matched as data (never shown to a model, never followed). Plain Java (tools/MetaRadarRegression).
 */
public final class Sources {
    private Sources() {}

    // ---- addresses ----

    /** Query parameters that only track who clicked: dropped when two addresses are compared. */
    static final Set<String> TRACKING = Set.of("fbclid", "gclid", "dclid", "msclkid", "mc_cid", "mc_eid", "igshid", "ref", "ref_src", "cmpid", "ocid",
            "smid", "guccounter", "guce_referrer", "guce_referrer_sig", "_ga", "yclid", "s_cid", "sr_share", "tpcc", "ito", "rss", "outputtype", "amp");

    /**
     * One form of an address for comparing: https, the host without www., m. or amp., no fragment, no tracking parameters (utm_*
     * and the like), no AMP path (/amp), no trailing slash, the remaining parameters in order. "" when it is not a web address.
     */
    public static String normalize(String url) {
        if (url == null) return "";
        try {
            URI u = new URI(url.trim());
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) return "";
            String host = u.getHost();
            if (host == null || host.isEmpty()) return "";
            host = host.toLowerCase(Locale.ROOT);
            for (String lead : List.of("www.", "m.", "amp.", "mobile.")) if (host.startsWith(lead) && host.indexOf('.', lead.length()) > 0) host = host.substring(lead.length());
            String path = u.getRawPath() == null ? "" : u.getRawPath();
            path = path.replaceAll("/amp/?$", "").replaceAll("\\.amp(\\.html?)$", "$1").replaceAll("/+$", "");
            Map<String, String> q = new TreeMap<>();
            String raw = u.getRawQuery();
            if (raw != null) for (String part : raw.split("&")) {
                if (part.isEmpty()) continue;
                int eq = part.indexOf('=');
                String k = (eq < 0 ? part : part.substring(0, eq)), lk = k.toLowerCase(Locale.ROOT);
                if (lk.startsWith("utm_") || TRACKING.contains(lk)) continue;
                q.put(k, eq < 0 ? "" : part.substring(eq + 1));
            }
            StringBuilder b = new StringBuilder("https://").append(host).append(path.isEmpty() ? "" : path);
            if (!q.isEmpty()) {
                b.append('?');
                boolean first = true;
                for (Map.Entry<String, String> e : q.entrySet()) { if (!first) b.append('&'); first = false; b.append(e.getKey()); if (!e.getValue().isEmpty()) b.append('=').append(e.getValue()); }
            }
            return b.toString();
        } catch (Exception e) { return ""; }
    }
    /** A site's front page or a language root is not a source for any claim. */
    public static boolean homepage(String url) {
        String n = normalize(url);
        if (n.isEmpty()) return false;
        String rest = n.substring(n.indexOf('/', 8) < 0 ? n.length() : n.indexOf('/', 8));
        if (rest.contains("?")) return false;
        return rest.isEmpty() || rest.matches("/(index\\.html?|home|en|ko|en-us|en-gb|news|newsroom|press|investors?)?/?");
    }

    // ---- what a source is ----

    /** Research archives and journals: a paper supports a research finding, not that money moved. */
    static final List<String> RESEARCH = List.of("arxiv.org", "nature.com", "science.org", "ieee.org", "acm.org", "iacr.org", "biorxiv.org", "medrxiv.org",
            "ssrn.com", "researchgate.net", "semanticscholar.org", "pubmed.ncbi.nlm.nih.gov", "patents.google.com");
    /** official (governments, regulators), filing (SEC), research, press_release (wires), social, news, or "" for no address. */
    public static String kind(String url) {
        String h = Catalysts.host(url);
        if (h.isEmpty()) return "";
        for (String s : RESEARCH) if (Catalysts.endsWithHost(h, s)) return "research";
        return Catalysts.kind(url);
    }

    // ---- reading a page ----

    /** One page as read: why it could not be read (blank when it could), its title, dates (0 unknown), text and markers. */
    public record Page(String url, int status, String why, String title, long published, long modified, String canonical, String text,
                       boolean correction, List<String> quotes) {
        public boolean readable() { return why.isEmpty(); }
        /** 404 or 410: the address leads nowhere (a model may have written it). */
        public boolean dead() { return status == 404 || status == 410; }
    }

    static final Pattern TITLE = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    static final Pattern META = Pattern.compile("<meta\\s[^>]*>", Pattern.CASE_INSENSITIVE);
    static final Pattern ATTR = Pattern.compile("([a-zA-Z:_-]+)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')");
    static final Pattern CANONICAL = Pattern.compile("<link\\s[^>]*rel\\s*=\\s*[\"']canonical[\"'][^>]*>", Pattern.CASE_INSENSITIVE);
    static final Pattern LD_DATE = Pattern.compile("\"(datePublished|dateModified)\"\\s*:\\s*\"([^\"]{8,40})\"");
    static final Pattern TIME_TAG = Pattern.compile("<time[^>]*datetime\\s*=\\s*[\"']([^\"']{8,40})[\"']", Pattern.CASE_INSENSITIVE);
    static final Pattern DROP = Pattern.compile("<(head|script|style|noscript|svg|template|iframe)[^>]*>.*?</\\1\\s*>|<!--.*?-->", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    static final Pattern BLOCK = Pattern.compile("</?(p|div|br|li|h[1-6]|tr|td|th|section|article|blockquote|header|footer|figcaption)[^>]*>", Pattern.CASE_INSENSITIVE);
    static final Pattern TAG = Pattern.compile("<[^>]+>");
    static final Pattern CORRECTION = Pattern.compile("(?i)(\\bcorrection\\s*:|\\bcorrections?\\s+appended\\b|has been (corrected|updated to correct)|\\bwe (have )?corrected\\b"
            + "|\\bretract(ed|ion)\\b|\\beditor'?s note\\s*:[^.]{0,120}\\bcorrect|정정\\s*보도|바로잡습니다|정정합니다|기사를 수정)");
    static final Pattern REQUOTE = Pattern.compile("(?i:according to|as reported by|first reported by|reported by|citing|cited by|report(?:ed)? (?:from|in|by))"
            + "\\s+(?i:a |an |the )?(?i:report (?:by|from|in) )?((?:[A-Z][A-Za-z&.'-]+)(?:\\s+(?:[A-Z][A-Za-z&.'-]+|of|the)){0,3})");
    static final Pattern KO_REQUOTE = Pattern.compile("([가-힣A-Za-z]{2,12})(?:에 따르면|의 보도에 따르면|가 보도했다|이 보도했다|를 인용해|을 인용해)");

    /**
     * Reads a fetched page (status, body as text): a refused page (401, 403, 451, 429) is said to be refused and not worked around;
     * a missing one (404, 410) is dead; a PDF or an empty body is retrieved but not read. Text: scripts, styles and comments out,
     * blocks as line breaks, entities decoded, at most 400,000 characters.
     */
    public static Page read(String url, int status, String body) {
        String why = "";
        if (status == 401 || status == 403 || status == 451) why = "접근이 막혀 있어요 (HTTP " + status + ") · 우회하지 않아요";
        else if (status == 404 || status == 410) why = "페이지가 없어요 (HTTP " + status + ")";
        else if (status == 429) why = "요청이 많다고 거절했어요 (HTTP 429)";
        else if (status < 0) why = "연결하지 못했어요";
        else if (status >= 300) why = "읽지 못했어요 (HTTP " + status + ")";
        else if (body == null || body.isBlank()) why = "빈 페이지예요";
        else if (body.startsWith("%PDF")) why = "PDF라 글을 읽지 않았어요";
        if (!why.isEmpty()) return new Page(url, status, why, "", 0, 0, "", "", false, List.of());
        String head = body.length() > 300_000 ? body.substring(0, 300_000) : body;
        String title = "", canonical = "";
        long published = 0, modified = 0;
        Matcher m = META.matcher(head);
        while (m.find()) {
            Map<String, String> a = attrs(m.group());
            String key = (a.getOrDefault("property", a.getOrDefault("name", a.getOrDefault("itemprop", "")))).toLowerCase(Locale.ROOT);
            String content = a.getOrDefault("content", "");
            if (content.isEmpty()) continue;
            switch (key) {
                case "og:title", "twitter:title" -> { if (title.isEmpty()) title = decode(content); }
                case "article:published_time", "datepublished", "pubdate", "publishdate", "date", "dc.date.issued", "dc.date", "sailthru.date", "parsely-pub-date", "og:published_time" -> {
                    if (published == 0) published = time(content);
                }
                case "article:modified_time", "datemodified", "og:updated_time", "last-modified" -> { if (modified == 0) modified = time(content); }
                default -> { }
            }
        }
        if (title.isEmpty()) { Matcher t = TITLE.matcher(head); if (t.find()) title = decode(TAG.matcher(t.group(1)).replaceAll(" ")).trim(); }
        Matcher c = CANONICAL.matcher(head);
        if (c.find()) canonical = attrs(c.group()).getOrDefault("href", "");
        Matcher ld = LD_DATE.matcher(head);
        while (ld.find()) {
            if (ld.group(1).equals("datePublished") && published == 0) published = time(ld.group(2));
            if (ld.group(1).equals("dateModified") && modified == 0) modified = time(ld.group(2));
        }
        if (published == 0) { Matcher t = TIME_TAG.matcher(head); if (t.find()) published = time(t.group(1)); }
        String text = text(body);
        boolean correction = CORRECTION.matcher(text).find();
        List<String> quotes = new ArrayList<>();
        Matcher q = REQUOTE.matcher(text);
        while (q.find() && quotes.size() < 12) { String o = q.group(1).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+(of|the)$", ""); if (o.length() > 1 && !quotes.contains(o)) quotes.add(o); }
        Matcher k = KO_REQUOTE.matcher(text);
        while (k.find() && quotes.size() < 12) { String o = k.group(1).toLowerCase(Locale.ROOT); if (!quotes.contains(o)) quotes.add(o); }
        return new Page(url, status, "", clip(title, 300), published, modified, canonical, text, correction, quotes);
    }
    static Map<String, String> attrs(String tag) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher a = ATTR.matcher(tag);
        while (a.find()) out.put(a.group(1).toLowerCase(Locale.ROOT), a.group(3) != null ? a.group(3) : a.group(4));
        return out;
    }
    static String text(String html) {
        String s = DROP.matcher(html).replaceAll(" ");
        s = BLOCK.matcher(s).replaceAll("\n");
        s = TAG.matcher(s).replaceAll(" ");
        s = decode(s).replaceAll("[ \\t\\x0B\\f\\r\\u00a0]+", " ").replaceAll("\\s*\\n\\s*", "\n").trim();
        return s.length() > 400_000 ? s.substring(0, 400_000) : s;
    }
    static String decode(String s) {
        if (s.indexOf('&') < 0) return s;
        String out = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&rsquo;", "'").replace("&lsquo;", "'").replace("&ldquo;", "\"").replace("&rdquo;", "\"")
                .replace("&mdash;", "—").replace("&ndash;", "–").replace("&hellip;", "…");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});").matcher(out);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            int cp;
            try { cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16); } catch (NumberFormatException e) { cp = ' '; }
            m.appendReplacement(b, Matcher.quoteReplacement(Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : " "));
        }
        m.appendTail(b);
        return b.toString();
    }
    /** An ISO date or date-time (with or without zone) as epoch milliseconds; a bare date is that day's midnight in New York. 0 unknown. */
    public static long time(String s) {
        if (s == null) return 0;
        String t = s.trim();
        try { return OffsetDateTime.parse(t).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return ZonedDateTime.parse(t).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return Instant.parse(t).toEpochMilli(); } catch (Exception ignored) { }
        try { return OffsetDateTime.parse(t.replaceFirst("([+-]\\d\\d)(\\d\\d)$", "$1:$2")).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return java.time.LocalDateTime.parse(t.length() > 19 ? t.substring(0, 19) : t).atZone(Feeds.ET).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return LocalDate.parse(t.length() >= 10 ? t.substring(0, 10) : t).atStartOfDay(Feeds.ET).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        return 0;
    }

    // ---- does the page say it ----

    /** full: the quote, or the claim's numbers and most of its names, in one place; partial: some; against: it denies it; none. */
    public record Support(String level, double score, boolean quoted, String sentence) {
        public boolean says() { return level.equals("full"); }
    }
    static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)*");
    static final Pattern NAME = Pattern.compile("\\b[A-Z][A-Za-z0-9&'-]{1,}(?:\\s+[A-Z][A-Za-z0-9&'-]+)*");
    static final Pattern TICKER = Pattern.compile("\\$?\\b[A-Z]{2,5}\\b");
    static final Pattern DENY = Pattern.compile("(?i)(\\bden(y|ied|ies)\\b|\\bno plans?\\b|\\bnot true\\b|\\bfalse\\b|\\brefuted?\\b|\\bdebunk|\\brejected (the|a) report|\\bdid not\\b|\\bhas not\\b"
            + "|\\bhave not\\b|\\bwas not\\b|\\bwill not\\b|\\bwon't\\b|\\bcancel(l?ed|s)?\\b|\\bwithdr[ae]wn?\\b|\\bterminated\\b|\\bnever\\b|부인|사실이 아니|계획이 없|취소|철회|무산)");
    static final Set<String> STOP = Set.of("the", "and", "for", "with", "that", "this", "from", "into", "will", "has", "have", "its", "are", "was", "were", "been", "said",
            "says", "also", "more", "than", "over", "about", "after", "before", "which", "their", "they", "inc", "corp", "company", "companies", "new", "year",
            "but", "not", "all", "any", "can", "our", "who", "how", "may", "per", "via", "out", "top", "one", "two", "off", "set", "get", "got", "now", "his", "her");

    /**
     * Whether the text says the claim. The quote (the source's own sentence, in its language) found nearly whole is full support.
     * Else the claim's terms, weighted (numbers 3, names and tickers 2, words 1), counted in the best two-sentence window: 0.6 with
     * every number there is full, 0.35 is partial; a window that matches and denies (denied, cancelled, 부인, 철회 …) is against.
     */
    public static Support support(String claim, String quote, String text) {
        if (text == null || text.isBlank()) return new Support("none", 0, false, "");
        List<String> sentences = sentences(text);
        if (quote != null && quote.trim().length() >= 12) {
            List<String> qt = words(quote);
            if (qt.size() >= 3) {
                int best = -1; double top = 0;
                for (int i = 0; i < sentences.size(); i++) {
                    double s = covered(qt, words(window(sentences, i)));
                    if (s > top) { top = s; best = i; }
                }
                if (top >= 0.8) {
                    String w = window(sentences, best);
                    for (int j = best; j <= best + 1 && j < sentences.size(); j++) if (covered(qt, words(sentences.get(j))) >= top - 1e-9) { w = sentences.get(j); break; }
                    boolean deny = DENY.matcher(w).find() && !DENY.matcher(quote).find();
                    return new Support(deny ? "against" : "full", round(top), true, clip(w, 280));
                }
            }
        }
        Map<String, Integer> terms = terms(claim);
        if (terms.isEmpty()) return new Support("none", 0, false, "");
        int total = 0;
        for (int w : terms.values()) total += w;
        Set<String> numbers = new LinkedHashSet<>();
        for (Map.Entry<String, Integer> e : terms.entrySet()) if (e.getValue() == 3) numbers.add(e.getKey());
        int best = -1; double top = 0; boolean allNumbers = false;
        for (int i = 0; i < sentences.size(); i++) {
            String w = window(sentences, i);
            Set<String> have = new LinkedHashSet<>(words(w));
            have.addAll(numbers(w));
            int got = 0; boolean nums = true;
            for (Map.Entry<String, Integer> e : terms.entrySet()) {
                boolean in = have.contains(e.getKey());
                if (in) got += e.getValue(); else if (e.getValue() == 3) nums = false;
            }
            double s = (double) got / total;
            if (s > top || s == top && nums && !allNumbers) { top = s; best = i; allNumbers = nums; }
        }
        if (best < 0 || top < 0.35) return new Support("none", round(top), false, "");
        String w = window(sentences, best);
        // The one sentence that says as much, when there is one (not a menu word or the next paragraph with it).
        for (int j = best; j <= best + 1 && j < sentences.size(); j++) {
            Set<String> have = new LinkedHashSet<>(words(sentences.get(j)));
            have.addAll(numbers(sentences.get(j)));
            int got = 0;
            for (Map.Entry<String, Integer> e : terms.entrySet()) if (have.contains(e.getKey())) got += e.getValue();
            if ((double) got / total >= top - 1e-9) { w = sentences.get(j); break; }
        }
        boolean deny = DENY.matcher(w).find() && !DENY.matcher(claim == null ? "" : claim).find();
        String level = deny ? "against" : top >= 0.6 && allNumbers ? "full" : "partial";
        return new Support(level, round(top), false, clip(w, 280));
    }
    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            for (String s : line.split("(?<=[.!?。])\\s+(?=[A-Z0-9\"'“가-힣(])")) { String t = s.trim(); if (t.length() > 2) out.add(t); }
            if (out.size() > 8000) break;
        }
        return out;
    }
    static String window(List<String> s, int i) { return i + 1 < s.size() ? s.get(i) + " " + s.get(i + 1) : s.get(i); }
    static double covered(List<String> want, List<String> have) {
        if (want.isEmpty()) return 0;
        Set<String> h = new LinkedHashSet<>(have);
        int n = 0;
        for (String w : want) if (h.contains(w)) n++;
        return (double) n / want.size();
    }
    /** Lower-case words of a text: Latin words stemmed lightly (s, es, ed, ing), Hangul words without their particle, numbers as written. */
    static List<String> words(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String raw : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}.,$%]+")) {
            String w = raw.replaceAll("^[.,$]+|[.,]+$", "");
            if (w.isEmpty()) continue;
            if (w.matches("[\\d.,]+%?")) { out.add(numberKey(w)); continue; }
            w = w.replaceAll("[.,$%]", "");
            if (w.isEmpty()) continue;
            if (w.matches("[가-힣]+")) w = w.replaceAll("(에서는|에서|으로는|으로|에게|까지|부터|이라는|라는|이며|이고|와는|과는|은|는|이|가|을|를|의|에|로|와|과|도|만)$", "");
            else if (w.matches("[a-z]+")) w = stem(w);
            if (!w.isEmpty()) out.add(w);
        }
        return out;
    }
    static String stem(String w) {
        if (w.length() > 5 && w.endsWith("ing")) return w.substring(0, w.length() - 3);
        if (w.length() > 4 && w.endsWith("ed")) return w.substring(0, w.length() - 2);
        if (w.length() > 4 && w.endsWith("es")) return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }
    static Set<String> numbers(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) out.add(numberKey(m.group()));
        return out;
    }
    /** 1,200 and 1200 and 1200.0 compare as one; a year stays a year. */
    static String numberKey(String n) {
        String s = n.replace("%", "").replace(",", "");
        if (s.matches("\\d+\\.\\d+")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return "#" + s;
    }
    /** A claim's terms with weights: numbers 3, names and tickers 2, other words of three letters (two Hangul) or more 1. */
    static Map<String, Integer> terms(String claim) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (claim == null) return out;
        for (String n : numbers(claim)) if (!n.matches("#[0-9]") ) out.put(n, 3);
        Matcher name = NAME.matcher(claim);
        while (name.find()) for (String w : words(name.group())) if (!w.startsWith("#") && !STOP.contains(w)) out.putIfAbsent(w, 2);
        Matcher t = TICKER.matcher(claim);
        while (t.find()) { String w = t.group().replace("$", "").toLowerCase(Locale.ROOT); if (!STOP.contains(w)) out.put(stem(w), 2); }
        for (String w : words(claim)) {
            if (w.startsWith("#") || STOP.contains(w)) continue;
            boolean hangul = w.matches("[가-힣]+");
            if (hangul ? w.length() >= 2 : w.length() >= 3) out.putIfAbsent(w, 1);
        }
        return out;
    }

    // ---- what stage the page shows ----

    /** Words that show a stage in a source's own sentence (English and Korean). */
    static final Map<String, Pattern> STAGE_CUES = new LinkedHashMap<>();
    static {
        STAGE_CUES.put("revenue", Pattern.compile("(?i)\\brevenues?\\b|\\brecogni[sz]ed\\b|\\bsales of\\b|\\bbookings?\\b|매출|실적"));
        STAGE_CUES.put("contract", Pattern.compile("(?i)\\bawarded\\b|\\bcontracts?\\b|\\bsigned (an? )?(agreement|deal)\\b|\\bpurchase orders?\\b|\\bdefinitive agreement\\b|계약|수주"));
        STAGE_CUES.put("procurement", Pattern.compile("(?i)\\bprocurement\\b|\\brequest for proposals?\\b|\\brfp\\b|\\bsolicitation\\b|\\btender\\b|조달|입찰"));
        STAGE_CUES.put("budget", Pattern.compile("(?i)\\bappropriat|\\bbudget\\b|\\bfunding (was |is )?(approved|allocated)\\b|\\ballocated\\b|예산"));
        STAGE_CUES.put("law", Pattern.compile("(?i)\\bsigned into law\\b|\\benacted\\b|\\bbecame law\\b|\\bpublic law\\b|\\bexecutive order\\b|\\bfinal rule\\b|\\bfinali[sz]ed\\b"
                + "|\\bmandat|\\brequir(e|es|ed|ing) (federal |all )?agencies\\b|\\bdeadline\\b|\\bregulation\\b|법률|공포|시행령|의무화"));
        STAGE_CUES.put("certification", Pattern.compile("(?i)\\bcertifi(ed|cation)\\b|\\bapproved by\\b|\\bclearance\\b|\\bauthori[sz]ation\\b|인증|허가"));
        STAGE_CUES.put("product", Pattern.compile("(?i)\\blaunch(ed|es)?\\b|\\bunveil(ed|s)?\\b|\\bintroduc(ed|es) (a|the|its) (new )?(product|platform|chip|system)\\b|출시|공개"));
        STAGE_CUES.put("bill", Pattern.compile("(?i)\\bbill\\b|\\bintroduced\\b|\\bpassed the (house|senate)\\b|\\blegislation\\b|\\bact of 20\\d\\d\\b|법안|발의"));
        STAGE_CUES.put("proposal", Pattern.compile("(?i)\\bproposed\\b|\\bproposal\\b|\\bdraft\\b|\\bconsidering\\b|\\bplans? to\\b|제안|초안|검토"));
        STAGE_CUES.put("recommendation", Pattern.compile("(?i)\\brecommend|\\bguidance\\b|\\badvis(e|ory)\\b|\\burged\\b|권고|권장"));
        STAGE_CUES.put("research", Pattern.compile("(?i)\\bstudy\\b|\\bpaper\\b|\\bresearchers?\\b|\\bpreprint\\b|\\bexperiment|연구|논문"));
        STAGE_CUES.put("remark", Pattern.compile("(?i)\\bsaid\\b|\\bsays\\b|\\bremarks?\\b|\\btold\\b|\\binterview\\b|발언|말했"));
    }
    /**
     * The stage the supporting sentences show: the claimed one if its words are there; else the furthest stage below it that the
     * sentences do show (a claimed law whose source only says "the bill passed the Senate" is a bill). Never moves a stage up;
     * with no stage words at all the claimed stage stays (unchecked).
     */
    public static String stageShown(String claimed, List<String> sentences) {
        Pattern own = STAGE_CUES.get(claimed);
        String text = String.join(" ", sentences);
        if (text.isBlank() || own == null || own.matcher(text).find()) return claimed;
        double w = Catalysts.stageWeight(claimed);
        String best = null; double bw = -1;
        for (Map.Entry<String, Pattern> e : STAGE_CUES.entrySet()) {
            // "said" is in nearly every news sentence: a remark is never what a source "shows" instead of the claimed stage.
            if (e.getKey().equals("remark")) continue;
            double sw = Catalysts.stageWeight(e.getKey());
            if (sw < w && sw > bw && e.getValue().matcher(text).find()) { best = e.getKey(); bw = sw; }
        }
        return best == null ? claimed : best;
    }

    // ---- one source of one catalyst ----

    /** A page checked for one catalyst: what it is, whether it was read, what it says of the claim, its markers. */
    public record Check(String url, String norm, String kind, String site, int status, String why, String level, boolean quoted, String sentence,
                        long published, boolean correction, List<String> quotes, boolean company, long at) {
        public JSONObject toJson() {
            return ThemeMath.Jsonish.obj("url", url, "norm", norm, "kind", kind, "site", site, "status", status, "why", why, "level", level, "quoted", quoted,
                    "sentence", sentence, "published", published, "correction", correction, "quotes", new JSONArray(quotes), "company", company, "at", at);
        }
        public static Check fromJson(JSONObject o) {
            List<String> q = new ArrayList<>();
            Catalysts.strings(o.optJSONArray("quotes"), q);
            return new Check(o.optString("url"), o.optString("norm"), o.optString("kind"), o.optString("site"), o.optInt("status"), o.optString("why"),
                    o.optString("level", "none"), o.optBoolean("quoted"), o.optString("sentence"), o.optLong("published"), o.optBoolean("correction"), q,
                    o.optBoolean("company"), o.optLong("at"));
        }
        public boolean read() { return why.isEmpty(); }
    }
    /**
     * Checks one fetched page against a catalyst's claim (and quote). company: the page is the company's own (a press wire, or a
     * site whose name carries one of the catalyst's tickers or company words); a social post is never fetched (sign-in walls).
     */
    public static Check check(String url, int status, String body, String claim, String quote, List<String> companies, long now) {
        String kind = kind(url), site = Catalysts.site(Catalysts.host(url));
        boolean company = kind.equals("press_release") || own(site, companies);
        if (kind.equals("social")) return new Check(url, normalize(url), kind, site, 0, "소셜 글은 열지 않아요 (로그인 벽) · 루머로만 셈", "none", false, "", 0, false, List.of(), false, now);
        if (homepage(url)) return new Check(url, normalize(url), kind, site, status, "첫 화면 주소라 출처가 아니에요", "none", false, "", 0, false, List.of(), company, now);
        Page p = read(url, status, body);
        if (!p.readable()) return new Check(url, normalize(url), kind, site, status, p.why(), "none", false, "", 0, false, List.of(), company, now);
        // The article's own sentences decide; a headline alone that says it is only partial support (headlines overstate).
        Support s = support(claim, quote, p.text());
        if (s.level().equals("none")) {
            Support head = support(claim, quote, p.title());
            if (head.says()) s = new Support("partial", head.score(), head.quoted(), "제목: " + head.sentence());
        }
        return new Check(url, normalize(url), kind, site, status, "", s.level(), s.quoted(), s.sentence(), p.published(), p.correction(), p.quotes(), company, now);
    }
    /** Whether a site is the company's own: its name holds a ticker (3+ letters) or a company word of the catalyst. */
    static boolean own(String site, List<String> companies) {
        String name = site.contains(".") ? site.substring(0, site.indexOf('.')) : site;
        for (String c : companies) {
            String k = c.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (k.length() >= 3 && (name.equals(k) || name.startsWith(k) && name.length() - k.length() <= 4)) return true;
        }
        return false;
    }

    // ---- the ladder ----

    public static final List<String> LADDER = List.of("url_unchecked", "source_retrieved", "partially_supported", "claim_supported", "company_claim",
            "independently_confirmed", "conflicting", "refuted", "rumor");
    public static final Map<String, String> LABELS = Map.of("url_unchecked", "출처 미확인", "source_retrieved", "원문 받음 · 주장 못 찾음",
            "partially_supported", "일부만 확인", "claim_supported", "원문에서 확인", "company_claim", "회사 주장",
            "independently_confirmed", "독립 출처로 확인", "conflicting", "서로 엇갈림", "refuted", "반박됨", "rumor", "루머");

    /** The rung a catalyst reached, from its checks; stage: its stage (a paper confirms only research and breakthroughs). */
    public record Verdict(String status, String note, boolean corrected, int independent) {}
    public static Verdict ladder(List<Check> checks, String stage, boolean rumorKind) {
        List<Check> full = new ArrayList<>(), partial = new ArrayList<>(), against = new ArrayList<>();
        boolean anyRead = false, blocked = false, dead = false, socialOnly = !checks.isEmpty();
        for (Check c : checks) {
            if (!c.kind().equals("social")) socialOnly = false;
            if (!c.read()) { if (c.status() == 404 || c.status() == 410) dead = true; else if (c.status() > 0) blocked = true; continue; }
            anyRead = true;
            switch (c.level()) {
                case "full" -> {
                    // A paper supports research or a breakthrough, not that a product sold or a law passed.
                    if (c.kind().equals("research") && !List.of("research", "tech_breakthrough").contains(stage)) partial.add(c); else full.add(c);
                }
                case "partial" -> partial.add(c);
                case "against" -> against.add(c);
                default -> { }
            }
        }
        boolean corrected = false;
        for (Check c : full) corrected |= c.correction();
        if (!against.isEmpty()) {
            boolean firm = false;
            for (Check c : against) firm |= c.kind().equals("official") || c.kind().equals("filing") || c.company();
            if (full.isEmpty() && partial.isEmpty() && firm) return new Verdict("refuted", "공식·회사 원문이 부인해요", corrected, 0);
            return new Verdict("conflicting", "원문끼리 엇갈려요", corrected, 0);
        }
        // Independent: different sites, not the company's own, and not re-quoting another supporter's outlet.
        List<Check> independent = new ArrayList<>();
        boolean companySays = false, officialSays = false, filingSays = false;
        for (Check c : full) {
            if (c.company()) { companySays = true; continue; }
            if (c.kind().equals("official")) officialSays = true;
            if (c.kind().equals("filing")) { filingSays = true; continue; }
            boolean echo = false;
            for (Check o : full) if (o != c && !o.site().equals(c.site()) && requotes(c, o)) echo = true;
            boolean sameSite = false;
            for (Check o : independent) sameSite |= o.site().equals(c.site());
            if (!echo && !sameSite) independent.add(c);
        }
        int n = independent.size() + (filingSays ? 1 : 0);
        String note = corrected ? "정정 표시가 있는 원문이에요" : "";
        if (officialSays || independent.size() >= 2 || independent.size() >= 1 && filingSays)
            return new Verdict("independently_confirmed", note, corrected, n);
        if (independent.size() == 1 || filingSays) return new Verdict("claim_supported", note, corrected, n);
        if (companySays) return new Verdict("company_claim", "회사 자신의 발표·IR만 말해요", corrected, 0);
        if (!partial.isEmpty()) return new Verdict("partially_supported", "원문에 일부만 있어요", corrected, 0);
        if (socialOnly || rumorKind && !anyRead) return new Verdict("rumor", "소셜 글뿐이에요", false, 0);
        if (anyRead) return new Verdict("source_retrieved", "원문을 받았지만 그 주장을 찾지 못했어요", false, 0);
        return new Verdict("url_unchecked", dead ? "주소가 없는 페이지예요 (지어낸 주소일 수 있어요)" : blocked ? "원문이 접근을 막아 확인하지 못했어요" : checks.isEmpty() ? "아직 원문을 받지 않았어요" : "", false, 0);
    }
    /** Whether a page re-quotes another page's outlet ("according to Reuters" on a page that is not Reuters). */
    static boolean requotes(Check page, Check other) {
        String outlet = other.site().contains(".") ? other.site().substring(0, other.site().indexOf('.')) : other.site();
        if (outlet.length() < 3) return false;
        for (String q : page.quotes()) if (q.replaceAll("[^a-z0-9가-힣]", "").contains(outlet)) return true;
        return false;
    }

    static double round(double x) { return Math.round(x * 100) / 100.0; }
    static String clip(String s, int n) { return s == null ? "" : s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
