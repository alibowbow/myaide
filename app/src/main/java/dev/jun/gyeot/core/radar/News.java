package dev.jun.gyeot.core.radar;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Narrative-first discovery (Meta Radar §2) and attention measured from what was published (§14). Policy, research, news and
 * filings are collected on their own clocks, whether prices moved or not, from free public sources without keys or logins:
 * the Federal Register's API (rules, proposed rules, presidential documents), arXiv's API (new papers), GDELT's DOC API (news
 * article lists, and the number of articles a day for a theme's words), Hacker News through Algolia's API (what technical
 * readers post, with authors), and SEC EDGAR full-text search (which companies' filings say a technology's words). Then:
 * duplicates removed (the same address, or nearly the same title within three days: one story however many outlets repeated
 * it), events extracted (a rule, a contract, a paper; coverage without an event is only attention), stories that match no
 * watched theme clustered (Discovery.narratives: TF-IDF words, not embeddings), a new and speeding cluster with companies whose
 * filings say its words registered as a candidate theme (its members unconfirmed until sources say so), and each watched
 * theme's attention from article counts, distinct sites and authors, novelty, repeats and press-release share (NaN when the
 * radar has too little: shown as 자료 부족). The AI's own findings are not attention. What a page says is data, never an
 * instruction. Plain Java (tools/MetaRadarRegression).
 */
public final class News {
    private News() {}

    static final ZoneId ET = ZoneId.of("America/New_York");
    public static final String METHOD = "연방 관보·arXiv·GDELT·Hacker News·SEC 전문 검색 (키·로그인 없는 공개 API) · 같은 주소나 3일 안 거의 같은 제목은 한 이야기 · "
            + "사건(규칙·계약·논문 …)만 촉매, 나머지는 관심도 · 테마 밖 이야기는 TF-IDF 낱말로 묶음 (임베딩 아님) · 관심도는 기사 수·사이트·글쓴이·새로움에서, AI가 쓴 결과 수는 안 씀";
    static final String DIR = "news";
    /** Days of collected documents kept, and read for narratives and attention. */
    public static final int KEEP_DAYS = 14, WINDOW_DAYS = 10;

    /** One collected document (its address made canonical is its id). */
    public record Doc(String id, String source, String url, String title, String text, long at, String site, String author,
                      List<String> tickers, List<String> agencies, String type) {
        public JSONObject toJson() {
            return ThemeMath.Jsonish.obj("id", id, "source", source, "url", url, "title", title, "text", text, "at", at, "site", site,
                    "author", author, "tickers", new JSONArray(tickers), "agencies", new JSONArray(agencies), "type", type);
        }
        public static Doc fromJson(JSONObject o) {
            List<String> t = new ArrayList<>(), a = new ArrayList<>();
            Catalysts.strings(o.optJSONArray("tickers"), t); Catalysts.strings(o.optJSONArray("agencies"), a);
            return new Doc(o.optString("id"), o.optString("source"), o.optString("url"), o.optString("title"), o.optString("text"), o.optLong("at"),
                    o.optString("site"), o.optString("author"), t, a, o.optString("type"));
        }
    }
    static Doc doc(String source, String url, String title, String text, long at, String author, List<String> tickers, List<String> agencies, String type) {
        String canon = Sources.normalize(url);
        if (canon.isEmpty() || title == null || title.isBlank() || at <= 0) return null;
        String host = Catalysts.host(url);
        return new Doc("d" + Long.toHexString(canon.hashCode() & 0xffffffffL) + Integer.toHexString(canon.length()), source, url, clean(title, 300),
                clean(text, 1200), at, Catalysts.site(host), author == null ? "" : author, tickers, agencies, type == null ? "" : type);
    }
    static String clean(String s, int max) {
        if (s == null) return "";
        String t = s.replaceAll("<[^>]{0,200}>", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    // ---- the sources ----

    /** A source and how often it is asked (its own clock, whatever the market does). */
    public record Source(String id, String label, long everyMs, String note) {}
    static final long H = 3_600_000L;
    public static final List<Source> SOURCES = List.of(
            new Source("federal_register", "연방 관보 (규칙·대통령 문서)", 6 * H, "federalregister.gov 공개 API · 키 없음"),
            new Source("arxiv", "arXiv 새 논문", 12 * H, "export.arxiv.org 공개 API · 3초에 한 번"),
            new Source("gdelt", "GDELT 뉴스 목록", 4 * H, "api.gdeltproject.org · 기사 제목·주소·사이트만 (본문은 촉매 원문 확인에서)"),
            new Source("hn", "Hacker News", 4 * H, "hn.algolia.com 공개 API · 글쓴이 포함"),
            new Source("gdelt_volume", "GDELT 테마별 기사 수", 24 * H, "테마 낱말의 하루 기사 수 (30일) · 계산마다 몇 테마씩"),
            new Source("sec_fts", "SEC 공시 전문 검색", 12 * H, "efts.sec.gov · 새 서사의 낱말을 말한 회사 공시 · 설정의 연락처가 있을 때만"));
    public static Source source(String id) { for (Source s : SOURCES) if (s.id.equals(id)) return s; return null; }

    /**
     * Broad watch words for news of change (not the themes' own words: what has no theme yet). Each a GDELT query, asked in turn.
     */
    public static final List<String> WATCH = List.of(
            "\"executive order\" (technology OR semiconductor OR cybersecurity OR energy)", "\"export controls\" (chips OR semiconductor OR quantum OR ai)",
            "\"critical minerals\" OR \"rare earth\"", "\"post-quantum\" OR \"quantum-safe\" OR cryptography mandate",
            "\"small modular reactor\" OR \"nuclear fuel\" OR fusion energy", "\"power grid\" (transformer OR shortage OR data center)",
            "\"defense contract\" (drone OR hypersonic OR counter-drone)", "\"space force\" OR \"satellite constellation\" contract",
            "\"FDA approval\" OR \"breakthrough therapy\"", "\"humanoid robot\" OR \"robotaxi\" OR \"autonomous trucking\"",
            "\"quantum computing\" OR \"quantum computer\" breakthrough", "\"cyberattack\" (\"critical infrastructure\" OR utility OR telecom)",
            "tariff semiconductor OR \"chip act\" OR \"CHIPS Act\"", "\"data center\" (power OR cooling OR liquid cooling) deal",
            "\"solid-state battery\" OR \"sodium-ion\" OR \"battery storage\"", "\"national security memorandum\" OR \"department of war\" OR pentagon award");
    /** arXiv categories asked in turn (new papers in the fields themes come from). */
    public static final List<String> ARXIV = List.of("quant-ph", "cs.CR", "cs.AR", "cs.RO", "eess.SY", "cond-mat.mtrl-sci", "cs.AI");

    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    /** The Federal Register: presidential documents, or significant rules, or a search, published since `since`; 20 newest. */
    public static String federalRegisterUrl(String kind, String term, LocalDate since) {
        StringBuilder u = new StringBuilder("https://www.federalregister.gov/api/v1/documents.json?per_page=20&order=newest");
        for (String f : List.of("title", "type", "abstract", "document_number", "html_url", "publication_date", "agencies")) u.append("&fields%5B%5D=").append(f);
        if (kind.equals("presidential")) u.append("&conditions%5Btype%5D%5B%5D=PRESDOCU");
        else if (kind.equals("significant")) u.append("&conditions%5Bsignificant%5D=1");
        if (term != null && !term.isBlank()) u.append("&conditions%5Bterm%5D=").append(enc(term));
        u.append("&conditions%5Bpublication_date%5D%5Bgte%5D=").append(since);
        return u.toString();
    }
    public static List<Doc> federalRegister(JSONObject j) {
        List<Doc> out = new ArrayList<>();
        JSONArray rs = j == null ? null : j.optJSONArray("results");
        if (rs == null) return out;
        for (int i = 0; i < rs.length(); i++) {
            JSONObject r = rs.optJSONObject(i);
            if (r == null) continue;
            List<String> ag = new ArrayList<>();
            JSONArray a = r.optJSONArray("agencies");
            for (int k = 0; a != null && k < a.length(); k++) {
                JSONObject x = a.optJSONObject(k);
                String n = x == null ? a.optString(k) : x.optString("name", x.optString("raw_name"));
                if (n != null && !n.isBlank()) ag.add(n);
            }
            long at = etMorning(r.optString("publication_date"));
            Doc d = doc("federal_register", r.optString("html_url"), r.optString("title"), r.optString("abstract"), at, "", List.of(), ag, r.optString("type"));
            if (d != null) out.add(d);
        }
        return out;
    }
    /** A date as 8:45 ET that day (the Federal Register's public inspection time), 0 when unreadable. */
    static long etMorning(String date) {
        try { return LocalDate.parse(date.substring(0, Math.min(10, date.length()))).atTime(LocalTime.of(8, 45)).atZone(ET).toInstant().toEpochMilli(); }
        catch (RuntimeException e) { return 0; }
    }

    public static String arxivUrl(String category, int max) {
        return "https://export.arxiv.org/api/query?search_query=cat:" + enc(category) + "&sortBy=submittedDate&sortOrder=descending&max_results=" + max;
    }
    static final Pattern ENTRY = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + Pattern.quote(name) + "(?:\\s[^>]*)?>(.*?)</" + Pattern.quote(name) + ">", Pattern.DOTALL).matcher(xml);
        return m.find() ? m.group(1).trim() : "";
    }
    /** arXiv's Atom feed: each entry's abstract page, title, summary, first author, published time. */
    public static List<Doc> arxiv(String xml) {
        List<Doc> out = new ArrayList<>();
        if (xml == null) return out;
        Matcher m = ENTRY.matcher(xml);
        while (m.find()) {
            String e = m.group(1);
            String url = tag(e, "id");
            Matcher alt = Pattern.compile("<link[^>]*href=\"([^\"]+)\"[^>]*rel=\"alternate\"|<link[^>]*rel=\"alternate\"[^>]*href=\"([^\"]+)\"").matcher(e);
            if (alt.find()) url = alt.group(1) != null ? alt.group(1) : alt.group(2);
            long at;
            try { at = Instant.parse(tag(e, "published")).toEpochMilli(); } catch (RuntimeException bad) { at = 0; }
            Matcher cat = Pattern.compile("primary_category[^>]*term=\"([^\"]+)\"").matcher(e);
            Doc d = doc("arxiv", url, tag(e, "title"), tag(e, "summary"), at, clean(tag(tag(e, "author"), "name"), 80), List.of(), List.of(), cat.find() ? cat.group(1) : "paper");
            if (d != null) out.add(d);
        }
        return out;
    }

    public static String gdeltUrl(String query, String timespan, int max) {
        return "https://api.gdeltproject.org/api/v2/doc/doc?query=" + enc(query + " sourcelang:english") + "&mode=artlist&format=json&maxrecords=" + max
                + "&timespan=" + timespan + "&sort=datedesc";
    }
    static final DateTimeFormatter GDELT_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    static long gdeltTime(String s) {
        try { return LocalDateTime.parse(s, GDELT_TIME).toInstant(ZoneOffset.UTC).toEpochMilli(); } catch (RuntimeException e) { return 0; }
    }
    /** GDELT's article list: address, title, when it was seen, the site. */
    public static List<Doc> gdelt(JSONObject j) {
        List<Doc> out = new ArrayList<>();
        JSONArray a = j == null ? null : j.optJSONArray("articles");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            String title = x.optString("title");
            Doc d = doc("gdelt", x.optString("url"), title, "", gdeltTime(x.optString("seendate")), "", tickersIn(title), List.of(), "news");
            if (d != null) out.add(d);
        }
        return out;
    }
    /** A theme's words as one GDELT query: its first few phrases, quoted, OR'd. */
    public static String themeQuery(ThemeBook.Theme t) {
        List<String> ks = new ArrayList<>();
        for (String k : t.keywords) {
            String w = k.trim().toLowerCase(Locale.ROOT).replace("\"", "");
            if (w.length() < 3 || ks.contains(w)) continue;
            ks.add(w);
            if (ks.size() >= 4) break;
        }
        if (ks.isEmpty()) return "";
        List<String> q = new ArrayList<>();
        for (String k : ks) q.add("\"" + k + "\"");
        return q.size() == 1 ? q.get(0) : "(" + String.join(" OR ", q) + ")";
    }
    public static String gdeltVolumeUrl(String query) {
        return "https://api.gdeltproject.org/api/v2/doc/doc?query=" + enc(query + " sourcelang:english") + "&mode=timelinevolraw&format=json&timespan=30d";
    }
    /** GDELT's raw volume timeline: articles a day (epoch day → count). Empty when unreadable. */
    public static Map<Integer, Integer> gdeltVolume(JSONObject j) {
        Map<Integer, Integer> out = new java.util.TreeMap<>();
        JSONArray tl = j == null ? null : j.optJSONArray("timeline");
        if (tl == null) return out;
        for (int s = 0; s < tl.length(); s++) {
            JSONObject series = tl.optJSONObject(s);
            JSONArray data = series == null ? null : series.optJSONArray("data");
            if (data == null) continue;
            String name = series.optString("series").toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && !name.contains("article")) continue;
            for (int i = 0; i < data.length(); i++) {
                JSONObject p = data.optJSONObject(i);
                if (p == null) continue;
                long t = gdeltTime(p.optString("date"));
                if (t <= 0 || !p.has("value")) continue;
                out.merge((int) Math.floorDiv(t, 86_400_000L), (int) Math.round(p.optDouble("value", 0)), Integer::sum);
            }
            break;
        }
        return out;
    }

    public static String hnUrl(long since) {
        return "https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=50&numericFilters=" + enc("created_at_i>" + since / 1000);
    }
    /** Hacker News stories (Algolia): the story's link (else its discussion), title, author, time. */
    public static List<Doc> hn(JSONObject j) {
        List<Doc> out = new ArrayList<>();
        JSONArray a = j == null ? null : j.optJSONArray("hits");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            String url = x.optString("url");
            if (url.isEmpty() || "null".equals(url)) url = "https://news.ycombinator.com/item?id=" + x.optString("objectID");
            long at = x.optLong("created_at_i") * 1000;
            if (at <= 0) try { at = Instant.parse(x.optString("created_at")).toEpochMilli(); } catch (RuntimeException e) { at = 0; }
            Doc d = doc("hn", url, x.optString("title"), x.optString("story_text"), at, x.optString("author"), tickersIn(x.optString("title")), List.of(), "social");
            if (d != null) out.add(d);
        }
        return out;
    }

    public static String secSearchUrl(String query, LocalDate from, LocalDate to) {
        return "https://efts.sec.gov/LATEST/search-index?q=" + enc(query) + "&dateRange=custom&startdt=" + from + "&enddt=" + to + "&forms=8-K,6-K,10-K,10-Q,S-1,424B4";
    }
    static final Pattern SEC_NAME = Pattern.compile("^(.*?)\\s*\\(([A-Z0-9.\\-]{1,7}(?:,\\s*[A-Z0-9.\\-]{1,7})*)\\)\\s*\\(CIK");
    /** EDGAR full-text search: each filing's company, tickers (from the display name), form, date and address. */
    public static List<Doc> secSearch(JSONObject j, String query) {
        List<Doc> out = new ArrayList<>();
        JSONObject hits = j == null ? null : j.optJSONObject("hits");
        JSONArray a = hits == null ? null : hits.optJSONArray("hits");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            JSONObject s = h == null ? null : h.optJSONObject("_source");
            if (s == null) continue;
            JSONArray names = s.optJSONArray("display_names");
            String company = "";
            List<String> tickers = new ArrayList<>();
            for (int k = 0; names != null && k < names.length(); k++) {
                Matcher m = SEC_NAME.matcher(names.optString(k).trim());
                if (m.find()) {
                    if (company.isEmpty()) company = m.group(1).trim();
                    for (String t : m.group(2).split(",")) if (!t.isBlank() && !tickers.contains(t.trim())) tickers.add(t.trim());
                } else if (company.isEmpty()) company = names.optString(k).replaceAll("\\(CIK.*", "").trim();
            }
            String id = h.optString("_id"), adsh = s.optString("adsh"), cik = "";
            JSONArray ciks = s.optJSONArray("ciks");
            if (ciks != null && ciks.length() > 0) cik = ciks.optString(0).replaceFirst("^0+", "");
            String file = id.contains(":") ? id.substring(id.indexOf(':') + 1) : "";
            String url = !cik.isEmpty() && !adsh.isEmpty() ? "https://www.sec.gov/Archives/edgar/data/" + cik + "/" + adsh.replace("-", "") + "/" + file
                    : "https://efts.sec.gov/LATEST/search-index?q=" + enc(query) + "#" + id;
            String form = s.optString("form", s.optString("file_type"));
            Doc d = doc("sec_fts", url, company + " " + form + " — " + query, "", etMorning(s.optString("file_date")), company, tickers, List.of(), form);
            if (d != null) out.add(d);
        }
        return out;
    }

    static final Pattern TICKER = Pattern.compile("\\((?:NASDAQ|NYSE|NYSE American|NYSE Arca|AMEX|OTCQX|OTCQB|Nasdaq|Cboe)\\s*:\\s*([A-Z][A-Z0-9.\\-]{0,5})\\)|\\$([A-Z]{1,5})\\b");
    /** Tickers a title names: "(NASDAQ: LAES)", "$LAES". */
    static List<String> tickersIn(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        Matcher m = TICKER.matcher(s);
        while (m.find()) { String t = m.group(1) != null ? m.group(1) : m.group(2); if (!out.contains(t)) out.add(t); }
        return out;
    }

    // ---- the store: one file a day (news/<epoch day>.jsonl), the same document once ----

    static Path file(Path dir, int day) { return dir.resolve(DIR).resolve(day + ".jsonl"); }
    public static List<Integer> daysOn(Path dir) {
        List<Integer> out = new ArrayList<>();
        Path d = dir.resolve(DIR);
        if (!Files.isDirectory(d)) return out;
        try (Stream<Path> s = Files.list(d)) {
            s.forEach(p -> { String n = p.getFileName().toString(); if (n.endsWith(".jsonl")) try { out.add(Integer.parseInt(n.substring(0, n.length() - 6))); } catch (NumberFormatException ignored) { } });
        } catch (IOException ignored) { }
        out.sort(null);
        return out;
    }
    /** Adds the documents not kept yet (by id), each in its own day's file; days past KEEP_DAYS go. Returns how many were new. */
    public static int keep(Path dir, List<Doc> docs, long now) throws IOException {
        if (docs.isEmpty()) return 0;
        int today = (int) Math.floorDiv(now, 86_400_000L);
        Set<String> have = new HashSet<>();
        for (Doc d : read(dir, now, KEEP_DAYS)) have.add(d.id);
        Map<Integer, StringBuilder> add = new java.util.TreeMap<>();
        int n = 0;
        for (Doc d : docs) {
            if (d == null || !have.add(d.id)) continue;
            int day = (int) Math.floorDiv(Math.min(d.at, now), 86_400_000L);
            if (day < today - KEEP_DAYS) continue;
            add.computeIfAbsent(day, k -> new StringBuilder()).append(d.toJson()).append('\n');
            n++;
        }
        for (Map.Entry<Integer, StringBuilder> e : add.entrySet()) {
            Path p = file(dir, e.getKey());
            Files.createDirectories(p.getParent());
            Files.writeString(p, e.getValue().toString(), StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        }
        for (int d : daysOn(dir)) if (d < today - KEEP_DAYS) Files.deleteIfExists(file(dir, d));
        return n;
    }
    /** The documents of the last `days` days (oldest day first), read once while the files stay the same. */
    public static List<Doc> read(Path dir, long now, int days) {
        int today = (int) Math.floorDiv(now, 86_400_000L);
        StringBuilder sig = new StringBuilder(dir.toAbsolutePath().toString()).append('@').append(today).append('/').append(days);
        List<Integer> use = new ArrayList<>();
        for (int d : daysOn(dir)) if (d >= today - days && d <= today + 1) use.add(d);
        for (int d : use) { Path f = file(dir, d); try { sig.append('|').append(d).append(':').append(Files.size(f)).append(':').append(Files.getLastModifiedTime(f).toMillis()); } catch (IOException e) { sig.append("|?"); } }
        String key = sig.toString();
        synchronized (News.class) { if (key.equals(lastKey)) return lastDocs; }
        List<Doc> out = new ArrayList<>();
        for (int d : use) {
            try {
                for (String line : Files.readAllLines(file(dir, d), StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    try { out.add(Doc.fromJson(new JSONObject(line))); } catch (Exception torn) { /* a torn last line after a crash */ }
                }
            } catch (IOException ignored) { }
        }
        List<Doc> fixed = Collections.unmodifiableList(out);
        synchronized (News.class) { lastKey = key; lastDocs = fixed; }
        return fixed;
    }
    private static String lastKey;
    private static List<Doc> lastDocs = List.of();

    // ---- duplicates: one story however often it was repeated ----

    /** Documents about the same thing: the lead (the earliest), every report's sites and authors. */
    public record Story(String id, Doc lead, List<Doc> reports, Set<String> sites, Set<String> authors, long first, long last) {
        public int size() { return reports.size(); }
        /** Press-release wires among the reports. */
        public double promo() {
            int p = 0;
            for (Doc d : reports) if (Catalysts.kind(d.url).equals("press_release")) p++;
            return reports.isEmpty() ? 0 : (double) p / reports.size();
        }
        public String text() { return lead.title + " " + lead.text; }
    }
    static Set<String> titleWords(String title) {
        Set<String> out = new LinkedHashSet<>();
        for (String w : title.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 3 && !Discovery.STOP.contains(w)) out.add(w);
        return out;
    }
    /** Two titles that share this share of their words (Jaccard) within three days are the same story. */
    public static final double SAME_STORY = 0.6;
    public static List<Story> stories(List<Doc> docs) {
        List<Doc> sorted = new ArrayList<>(docs);
        sorted.sort(Comparator.comparingLong(Doc::at).thenComparing(Doc::id));
        List<Story> out = new ArrayList<>();
        List<Set<String>> words = new ArrayList<>();
        Map<String, List<Integer>> index = new HashMap<>();
        Map<String, Integer> byUrl = new HashMap<>();
        for (Doc d : sorted) {
            String canon = Sources.normalize(d.url);
            Integer same = byUrl.get(canon);
            Set<String> w = titleWords(d.title);
            if (same == null && w.size() >= 3) {
                Map<Integer, Integer> shared = new HashMap<>();
                for (String x : w) for (int s : index.getOrDefault(x, List.of())) shared.merge(s, 1, Integer::sum);
                double best = SAME_STORY;
                for (Map.Entry<Integer, Integer> e : shared.entrySet()) {
                    Story s = out.get(e.getKey());
                    if (d.at - s.last > 3 * 86_400_000L) continue;
                    Set<String> o = words.get(e.getKey());
                    double j = (double) e.getValue() / (w.size() + o.size() - e.getValue());
                    if (j >= best) { best = j; same = e.getKey(); }
                }
            }
            if (same == null) {
                int k = out.size();
                out.add(new Story("s" + d.id.substring(1), d, new ArrayList<>(List.of(d)), new LinkedHashSet<>(List.of(d.site)),
                        new LinkedHashSet<>(d.author.isEmpty() ? List.of() : List.of(d.author)), d.at, d.at));
                words.add(w);
                for (String x : w) index.computeIfAbsent(x, q -> new ArrayList<>()).add(k);
                byUrl.put(canon, k);
            } else {
                Story s = out.get(same);
                if (s.reports.stream().noneMatch(r -> r.id.equals(d.id))) s.reports.add(d);
                s.sites.add(d.site);
                if (!d.author.isEmpty()) s.authors.add(d.author);
                out.set(same, new Story(s.id, s.lead, s.reports, s.sites, s.authors, s.first, Math.max(s.last, d.at)));
                byUrl.put(canon, same);
            }
        }
        return out;
    }

    // ---- events: what happened, apart from coverage ----

    /** An event a story reports: its kind, stage (Catalysts.STAGES), the companies and agencies it names. */
    public record Event(String kind, String stage, boolean official) {}
    static final Pattern CONTRACT = Pattern.compile("\\b(contract|awarded?|award|order|purchase order|procurement|task order|selected by)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern MONEY = Pattern.compile("\\b(funding|grant|appropriat\\w*|budget|\\$\\s?\\d+(?:\\.\\d+)?\\s?(?:million|billion|m|b)\\b)", Pattern.CASE_INSENSITIVE);
    static final Pattern LAW = Pattern.compile("\\b(signs?|signed|enact\\w*|final rule|into law|executive order|mandate[sd]?)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern BILL = Pattern.compile("\\b(bill|act introduced|legislation|proposed rule|draft rule|proposal)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern CERT = Pattern.compile("\\b(certifi\\w+|approval|approved|clearance|fips|validated)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern PRODUCT = Pattern.compile("\\b(launch\\w*|unveil\\w*|releases?|introduc\\w+|ships?|shipping|partnership|partners with|agreement|acquir\\w+|merger)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern BREAK = Pattern.compile("\\b(breakthrough|first[- ]ever|record|milestone|demonstrat\\w+)\\b", Pattern.CASE_INSENSITIVE);
    /**
     * The event in a story, or null when it is coverage only (an opinion, an explainer, a stock move): coverage counts in
     * attention, not as a catalyst. Official documents are events by what they are (a rule, a presidential document, a filing).
     */
    public static Event event(Story s) {
        Doc d = s.lead;
        String t = d.title + " " + (d.source.equals("federal_register") ? d.text : "");
        switch (d.source) {
            case "federal_register" -> {
                String type = d.type.toLowerCase(Locale.ROOT);
                if (type.startsWith("presidential")) return new Event("policy", LAW.matcher(t).find() ? "law" : "proposal", true);
                if (type.equals("rule")) return new Event("policy", "law", true);
                if (type.startsWith("proposed")) return new Event("policy", "proposal", true);
                if (CONTRACT.matcher(t).find()) return new Event("policy", "procurement", true);
                return new Event("policy", "recommendation", true);
            }
            case "arxiv" -> { return new Event("research", "research", false); }
            case "sec_fts" -> { return new Event("corporate", "other", true); }
            case "hn" -> { return null; }
            default -> { }
        }
        if (CONTRACT.matcher(t).find() && (MONEY.matcher(t).find() || t.toLowerCase(Locale.ROOT).matches(".*\\b(army|navy|air force|space force|pentagon|dod|darpa|nasa|doe)\\b.*")))
            return new Event("corporate", "contract", false);
        if (LAW.matcher(t).find()) return new Event("policy", "law", false);
        if (BILL.matcher(t).find()) return new Event("policy", "bill", false);
        if (MONEY.matcher(t).find() && t.toLowerCase(Locale.ROOT).matches(".*\\b(government|federal|department|congress|senate|house|agency)\\b.*")) return new Event("policy", "budget", false);
        if (CERT.matcher(t).find()) return new Event("corporate", "certification", false);
        if (BREAK.matcher(t).find()) return new Event("research", "tech_breakthrough", false);
        if (PRODUCT.matcher(t).find()) return new Event("corporate", "product", false);
        return null;
    }

    // ---- themes: which watched theme a story is about ----

    /** The theme phrases a text says (whole words, case ignored). */
    public static List<String> says(String text, ThemeBook.Theme t) {
        List<String> out = new ArrayList<>();
        String low = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}.+\\-]+", " ") + " ";
        for (String k : t.keywords) {
            String w = k.trim().toLowerCase(Locale.ROOT);
            if (w.length() < 3 || out.contains(w)) continue;
            if (low.contains(" " + w.replaceAll("[^\\p{L}\\p{N}.+\\-]+", " ") + " ")) out.add(w);
        }
        return out;
    }
    /**
     * A story is about a theme when it says one of the theme's phrases of two or more words (or a hyphenated or long one), or two
     * of its words: one short word alone ("gpu", "npu") is too common a coincidence.
     */
    public static boolean about(Story s, ThemeBook.Theme t) {
        List<String> hit = says(s.text(), t);
        if (hit.size() >= 2) return true;
        for (String h : hit) if (h.contains(" ") || h.contains("-") || h.length() >= 9) return true;
        return false;
    }

    // ---- attention (§14) ----

    /** A theme's attention and what it was made of; score NaN when there is too little to say (자료 부족). */
    public record Attention(String theme, double score, int stories, int stories3, int sites, int authors, double novelty, double promo, double repeats,
                            int articles3, double articlesBase, double ratio, boolean volume, String note) {
        public JSONObject toJson() {
            return ThemeMath.Jsonish.obj("theme", theme, "score", Bars.num(score), "stories", stories, "stories_3d", stories3, "sites", sites, "authors", authors,
                    "novelty", Bars.num(novelty), "promo", Bars.num(promo), "repeats", Bars.num(repeats), "articles_3d", articles3, "articles_base", Bars.num(articlesBase),
                    "ratio", Bars.num(ratio), "volume", volume, "note", note);
        }
    }
    /**
     * attention = 0.55 × rise (articles a day over the last 3 complete UTC days against the 27 before, from GDELT's counts: log2 of the ratio,
     * ×4 = 1) + 0.25 × breadth (distinct sites of its stories in 10 days, 8 = 1) + 0.20 × novelty (its stories first seen in the
     * last 3 days), then × (1 − ½ press-release share) × (1 − ¼ repeated share). Without GDELT's counts the rise comes from the
     * radar's own stories (3 days against the 7 before) and needs 4 or more; with fewer than 3 stories and no counts: NaN.
     */
    public static Attention attention(ThemeBook.Theme t, List<Story> about, Map<Integer, Integer> volume, long now) {
        long d3 = now - 3 * 86_400_000L, d10 = now - 10 * 86_400_000L;
        int n = 0, n3 = 0, docs = 0, promoDocs = 0;
        Set<String> sites = new LinkedHashSet<>(), authors = new LinkedHashSet<>();
        for (Story s : about) {
            if (s.last < d10) continue;
            n++; if (s.first >= d3) n3++;
            sites.addAll(s.sites); authors.addAll(s.authors);
            docs += s.size(); promoDocs += Math.round(s.promo() * s.size());
        }
        double promo = docs == 0 ? 0 : (double) promoDocs / docs, repeats = docs == 0 ? 0 : 1 - (double) n / docs;
        double novelty = n == 0 ? Double.NaN : (double) n3 / n;
        int today = (int) Math.floorDiv(now, 86_400_000L);
        int a3 = 0; double base = Double.NaN, ratio = Double.NaN;
        boolean hasVolume = volume != null && volume.size() >= 14;
        if (hasVolume) {
            int b = 0, bn = 0;
            for (Map.Entry<Integer, Integer> e : volume.entrySet()) {
                // complete UTC days only (GDELT counts by UTC day; the day under way has hardly begun in the American evening)
                int age = today - e.getKey();
                if (age >= 1 && age <= 3) a3 += e.getValue();
                else if (age >= 4 && age <= 30) { b += e.getValue(); bn++; }
            }
            base = bn == 0 ? Double.NaN : (double) b / bn;
            ratio = Bars.good(base) ? (a3 / 3.0 + 0.5) / (base + 0.5) : Double.NaN;
        } else if (n >= 4) {
            int before = n - n3;
            ratio = (n3 / 3.0 + 0.2) / (before / 7.0 + 0.2);
        }
        if (!Bars.good(ratio) && n < 3)
            return new Attention(t.id, Double.NaN, n, n3, sites.size(), authors.size(), novelty, promo, repeats, a3, base, ratio, hasVolume,
                    "자료 부족 · 10일 동안 이 테마 낱말의 글 " + n + "건" + (hasVolume ? "" : ", 기사 수 아직 없음"));
        double rise = Bars.good(ratio) ? Math.max(0, Math.min(1, Math.log(ratio) / Math.log(2) / 2)) : 0;
        double breadth = Math.min(1, sites.size() / 8.0);
        double score = (0.55 * rise + 0.25 * breadth + 0.20 * (Bars.good(novelty) ? novelty : 0)) * (1 - 0.5 * promo) * (1 - 0.25 * repeats);
        String note = (hasVolume ? "기사 수 최근 3일 하루 " + Math.round(a3 / 3.0) + "건 · 그 전 " + (Bars.good(base) ? Math.round(base) : 0) + "건 (GDELT)"
                : "수집한 글로만 (GDELT 기사 수 아직 없음)") + " · 글 " + n + "건 · 사이트 " + sites.size() + "곳" + (authors.isEmpty() ? "" : " · 글쓴이 " + authors.size() + "명")
                + (promo > 0 ? " · 보도자료 " + Math.round(promo * 100) + "%" : "") + (repeats > 0 ? " · 반복 보도 " + Math.round(repeats * 100) + "%" : "");
        return new Attention(t.id, Math.max(0, Math.min(1, score)), n, n3, sites.size(), authors.size(), novelty, promo, repeats, a3, base, ratio, hasVolume, note);
    }

    // ---- the run: stories, events for themes, narratives, attention ----

    /** A new narrative (Discovery.Narrative) with its stories' titles and links and the companies whose filings say its words. */
    public record Found(String key, Discovery.Narrative n, List<Story> stories, List<String> companies, List<String> tickers) {
        public JSONObject toJson() {
            JSONObject o = n.toJson();
            JSONArray st = new JSONArray();
            for (Story s : stories) if (st.length() < 8) st.put(ThemeMath.Jsonish.obj("title", s.lead.title, "url", s.lead.url, "site", s.lead.site, "source", s.lead.source,
                    "at", s.first, "reports", s.size()));
            Bars.put(o, "key", key); Bars.put(o, "stories", st); Bars.put(o, "companies", new JSONArray(companies)); Bars.put(o, "tickers", new JSONArray(tickers));
            Bars.put(o, "name", name(n));
            return o;
        }
    }
    /** A narrative's name: its strongest two phrases (two-word terms first). */
    public static String name(Discovery.Narrative n) {
        List<String> out = new ArrayList<>();
        for (String t : n.terms()) if (t.contains(" ") && out.size() < 2 && out.stream().noneMatch(o -> o.contains(t) || t.contains(o))) out.add(t);
        for (String t : n.terms()) if (out.size() < 2 && out.stream().noneMatch(o -> o.contains(t) || t.contains(o))) out.add(t);
        return String.join(" · ", out);
    }

    public record Result(List<Story> stories, Map<String, List<Story>> byTheme, Map<String, Event> events, List<Found> found,
                         Map<String, Attention> attention, int docs) {}

    /** The threshold of Discovery.narratives for stories (titles and abstracts are short). */
    public static final double CLUSTER = 0.3;

    /** The pipeline over the kept documents. volumes: theme id → GDELT's articles a day; secHits: narrative key → filings found. */
    public static Result run(List<Doc> docs, ThemeBook book, Map<String, Map<Integer, Integer>> volumes, Map<String, List<Doc>> secHits, long now) {
        List<Doc> recent = new ArrayList<>();
        for (Doc d : docs) if (d.at >= now - WINDOW_DAYS * 86_400_000L && !d.source.equals("sec_fts")) recent.add(d);
        List<Story> stories = stories(recent);
        Map<String, List<Story>> byTheme = new LinkedHashMap<>();
        Map<String, Event> events = new HashMap<>();
        List<ThemeBook.Theme> themes = book.watched();
        List<Story> loose = new ArrayList<>();
        for (Story s : stories) {
            Event e = event(s);
            if (e != null) events.put(s.id, e);
            boolean any = false;
            for (ThemeBook.Theme t : themes) if (about(s, t)) { byTheme.computeIfAbsent(t.id, k -> new ArrayList<>()).add(s); any = true; }
            if (!any) loose.add(s);
        }
        // narratives among the stories no watched theme claims (one document per story, so repeats do not make a cluster)
        List<Discovery.Doc> ds = new ArrayList<>();
        Map<String, Story> byId = new HashMap<>();
        for (Story s : loose) { ds.add(new Discovery.Doc(s.id, s.text(), s.lead.site, s.first)); byId.put(s.id, s); }
        Map<String, String> words = new LinkedHashMap<>();
        for (ThemeBook.Theme t : book.themes) if (!t.status.equals("archived")) words.put(t.id, t.name + " " + String.join(" ", t.keywords));
        List<Found> found = new ArrayList<>();
        for (Discovery.Narrative n : Discovery.narratives(ds, words, now, CLUSTER)) {
            if (!n.candidate()) continue;
            List<Story> st = new ArrayList<>();
            for (String id : n.docIds()) if (byId.containsKey(id)) st.add(byId.get(id));
            st.sort(Comparator.comparingLong((Story s) -> -s.first));
            String key = key(n);
            List<String> companies = new ArrayList<>(), tickers = new ArrayList<>();
            for (Doc d : secHits == null ? List.<Doc>of() : secHits.getOrDefault(key, List.of())) {
                if (!d.author.isEmpty() && !companies.contains(d.author)) companies.add(d.author);
                for (String t : d.tickers) if (!tickers.contains(t)) tickers.add(t);
            }
            found.add(new Found(key, n, st, companies, tickers));
        }
        Map<String, Attention> att = new LinkedHashMap<>();
        for (ThemeBook.Theme t : themes)
            att.put(t.id, attention(t, byTheme.getOrDefault(t.id, List.of()), volumes == null ? null : volumes.get(t.id), now));
        return new Result(stories, byTheme, events, found, att, recent.size());
    }
    /** A narrative's key: its three strongest terms, sorted (the same narrative found again keeps its key). */
    public static String key(Discovery.Narrative n) {
        List<String> t = new ArrayList<>(n.terms().subList(0, Math.min(3, n.terms().size())));
        Collections.sort(t);
        return "n_" + Long.toHexString(String.join("|", t).hashCode() & 0xffffffffL);
    }
    /** The query a narrative's companies are searched with: its two strongest phrases, quoted. */
    public static String secQuery(Discovery.Narrative n) {
        List<String> out = new ArrayList<>();
        for (String t : n.terms()) if (t.contains(" ") && out.size() < 2) out.add("\"" + t + "\"");
        for (String t : n.terms()) if (out.size() < 2 && !t.contains(" ") && out.stream().noneMatch(o -> o.contains(t))) out.add("\"" + t + "\"");
        return String.join(" ", out);
    }

    /**
     * A story as a catalyst of the themes it is about (one catalyst a story, however many reports: §2). Official documents read
     * from their own API count as the document itself (claim_supported: the record says what its title says); a news title is
     * unchecked until the radar reads its page (Engine.checkSources); a paper is research.
     */
    public static Catalysts.Catalyst catalyst(Story s, Event e, List<String> themes, long now) {
        Catalysts.Catalyst c = new Catalysts.Catalyst();
        Doc d = s.lead;
        c.title = d.title; c.publishedAt = d.at; c.dateKnown = true; c.dateFrom = d.source; c.firstSeenAt = now; c.collectedAt = now;
        c.id = Catalysts.Catalyst.idFor(d.title, d.at);
        for (Doc r : s.reports) if (!c.urls.contains(r.url)) c.urls.add(r.url);
        c.themes.addAll(themes);
        for (Doc r : s.reports) for (String t : r.tickers) if (!c.companies.contains(t)) c.companies.add(t);
        c.stage = e.stage; c.stageClaimed = e.stage;
        c.mentions = s.size(); c.independent = s.sites.size();
        c.sourceType = d.source.equals("federal_register") ? "official" : d.source.equals("arxiv") ? "research" : Catalysts.kind(d.url);
        c.by = "수집 · " + label(d.source); c.engine = "news"; c.engines.add("news"); c.byAll.add(c.by);
        if (e.official) { c.verified = "claim_supported"; c.verifiedAt = now; c.note = "공식 API에서 받은 문서 자체 (" + label(d.source) + ")"; }
        else if (d.source.equals("arxiv")) { c.verified = "claim_supported"; c.verifiedAt = now; c.note = "논문 초록 (동료 심사 전일 수 있음)"; }
        else { c.verified = "url_unchecked"; c.note = "기사 제목만 받음 · 원문은 촉매 원문 확인에서 읽어요"; }
        c.novelty = 0.6; c.confidence = e.official ? 0.7 : 0.4;
        return c;
    }
    static String label(String source) { Source s = source(source); return s == null ? source : s.label; }
}
