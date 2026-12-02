package dev.jun.gyeot.core;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A preset with a time window keeps what it found before while it is still in the window (준, 2026-12-02, over the 'laes'
 * sheet: "기존에 찾았던 24시간 내 뉴스가 없어지고 다섯개 밖에 안 떠.. 기존에 찾았던게 다시 찾기 한 시점부터 24시간 내면 남겨줘": the
 * earlier run's six items, all within 24 hours of 18:24, were gone and the sheet showed the new run's five). A run that ends
 * well is merged with the result before it: the new answer's items, and the items before (with those they kept from runs before
 * them) whose time is at or after this run's start less the window; an old item whose time cannot be read goes (it cannot be
 * told to be in the window). The same news twice (a specific address in common, the same source at the same minute, or
 * nearly the same words) is kept once, the new run's copy. Newest first; the new answer's prose (a heading, a summary) above
 * the items, what it said after them below; citations numbered again over the whole list ([[1]]… each item keeps its own
 * addresses). Each written item says its day ("12월 2일 12:56 · [source](…): words [[1]](…)"), so a later merge never
 * misdates one across midnight; AgentItems reads the written answer back as the same items. Pure Java (AgentRunner keeps it).
 */
public final class AgentMerge {
    private AgentMerge() {}
    /** One item with when it came out (epoch ms; 0 when unknown), whether this run found it, and its place in its answer. */
    public record Entry(long at, AgentItems.Item item, boolean fresh, int order) {}
    /** The merged answer, how many items this run found and how many were kept from before, and the addresses of those kept. */
    public record Result(String text, int fresh, int carried, Set<String> carriedUrls) {}

    private static final Pattern SHORT = Pattern.compile("^(?:(\\d{1,2})월\\s*(\\d{1,2})일\\s+)?(\\d{1,2}):(\\d{2})$");
    /** A time of day later than the run by more than this is the day before (the run takes a while; its minute rounds). */
    private static final long SLACK = 30 * 60_000L;
    private static final Set<String> SOCIAL = Set.of("x.com", "threads.net", "instagram.com", "facebook.com", "youtube.com", "tiktok.com", "reddit.com", "t.me");

    /**
     * When an item came out, from its short time (AgentItems: "15:03" on its run's day, "12월 1일 15:03" another day) and its
     * run's time: a time of day is the latest one (of the day before, the run's day, the day after) not after the run; a day more
     * than a day after the run, the year before. 0 for none.
     */
    public static long when(String shortTime, long ranAt) {
        if (shortTime == null || ranAt <= 0) return 0;
        Matcher m = SHORT.matcher(shortTime.strip());
        if (!m.matches()) return 0;
        int hour = Integer.parseInt(m.group(3)), minute = Integer.parseInt(m.group(4));
        if (hour > 23 || minute > 59) return 0;
        ZonedDateTime ran = Instant.ofEpochMilli(ranAt).atZone(AgentPresets.KST);
        try {
            if (m.group(1) == null) {
                // The latest of the day before, its day and the day after that is not after the run (review: a run started at
                // 23:58 found "00:10", the next day's, and dated it nearly a day earlier).
                for (int days = 1; days >= -1; days--) {
                    long t = ran.toLocalDate().plusDays(days).atTime(hour, minute).atZone(AgentPresets.KST).toInstant().toEpochMilli();
                    if (t <= ranAt + SLACK) return t;
                }
                return 0;
            }
            int month = Integer.parseInt(m.group(1)), day = Integer.parseInt(m.group(2));
            ZonedDateTime t = LocalDate.of(ran.getYear(), month, day).atTime(hour, minute).atZone(AgentPresets.KST);
            if (t.toInstant().toEpochMilli() > ranAt + 86_400_000L) t = LocalDate.of(ran.getYear() - 1, month, day).atTime(hour, minute).atZone(AgentPresets.KST);
            return t.toInstant().toEpochMilli();
        } catch (RuntimeException noSuchDay) { return 0; }
    }

    /** An answer's items with when each came out (read against its own run's time). */
    public static List<Entry> entries(String text, long ranAt, boolean fresh) {
        List<Entry> out = new ArrayList<>();
        int order = 0;
        for (AgentItems.Part part : AgentItems.parts(text, ranAt))
            if (part.isItem()) out.add(new Entry(when(part.item().time(), ranAt), part.item(), fresh, order++));
        return out;
    }

    /**
     * The new answer (its run started at newRan, with a window of hours) merged with the result before it (its answer and its
     * run's start): see the class. With no window, or nothing before still in it, the new answer as it was written.
     */
    public static Result merge(String newText, long newRan, String oldText, long oldRan, int hours) {
        String fresh = newText == null ? "" : newText;
        List<Entry> now = entries(fresh, newRan, true);
        if (hours <= 0 || oldText == null || oldText.isBlank()) return new Result(fresh, now.size(), 0, Set.of());
        long cutoff = newRan - hours * 3_600_000L;
        List<Entry> kept = new ArrayList<>(now);
        int carried = 0;
        Set<String> urls = new LinkedHashSet<>();
        for (Entry old : entries(oldText, oldRan, false)) {
            if (old.at() <= 0 || old.at() < cutoff) continue;
            boolean twice = false;
            for (Entry k : kept) if (same(k, old)) { twice = true; break; }
            if (twice) continue;
            kept.add(old); carried++;
            if (!old.item().sourceUrl().isEmpty()) urls.add(old.item().sourceUrl());
            for (String[] c : old.item().cites()) urls.add(c[1]);
        }
        if (carried == 0) return new Result(fresh, now.size(), 0, Set.of());
        // Newest first; an item of this run without a time is as new as the run; ties keep this run's first, then their order.
        kept.sort(Comparator.comparingLong((Entry e) -> e.at() > 0 ? e.at() : e.fresh() ? newRan : 0).reversed()
            .thenComparing(e -> !e.fresh()).thenComparingInt(Entry::order));
        return new Result(write(fresh, newRan, kept), now.size(), carried, urls);
    }

    /** The new answer's prose (before and between its items above, without section headings; after them below) and the items. */
    private static String write(String fresh, long newRan, List<Entry> items) {
        List<AgentItems.Part> parts = AgentItems.parts(fresh, newRan);
        int first = -1, last = -1;
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).isItem()) { if (first < 0) first = i; last = i; }
        // An answer in sections (a heading between its items): the list is now in one order, so no section heading is kept, the
        // one above the first item neither (review: "## 한국 증시" stood over the 나스닥 item and the old ones); a heading over an
        // answer of one list stays. Other words between items go above the list.
        boolean sections = false;
        for (int i = first + 1; first >= 0 && i < last; i++) {
            AgentItems.Part p = parts.get(i);
            if (!p.isItem()) for (String line : p.prose().split("\n")) if (HEADING.matcher(line).matches()) sections = true;
        }
        List<String> top = new ArrayList<>(), bottom = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            AgentItems.Part p = parts.get(i);
            if (p.isItem()) continue;
            if (first >= 0 && i > last) { bottom.add(p.prose()); continue; }
            String prose = p.prose();
            if (first >= 0 && (i > first || sections)) prose = unheaded(prose);
            if (!prose.isBlank()) top.add(prose);
        }
        Map<String, Integer> numbers = new LinkedHashMap<>();
        StringBuilder list = new StringBuilder();
        for (Entry e : items) {
            if (list.length() > 0) list.append('\n');
            list.append(line(e, numbers));
        }
        StringBuilder out = new StringBuilder();
        for (String p : top) out.append(p.strip()).append("\n\n");
        out.append(list);
        for (String p : bottom) out.append("\n\n").append(p.strip());
        return out.toString().strip();
    }
    /** A heading's line: "## 미국 증시", or bold words alone ("**미국 증시**", "__미국 증시:__"). */
    private static final Pattern HEADING = Pattern.compile("^\\s{0,3}(?:#{1,6}\\s.*|(?:\\*\\*|__)[^*_]+(?:\\*\\*|__)\\s*[:：]?)\\s*$");
    /** The words without their heading lines. */
    private static String unheaded(String prose) {
        StringBuilder b = new StringBuilder();
        for (String line : prose.split("\n")) if (!HEADING.matcher(line).matches()) b.append(line).append('\n');
        return b.toString().strip();
    }
    /** "- 12월 2일 12:56 · [source](…): words [[1]](…)", its citations numbered in the list's order. */
    static String line(Entry e, Map<String, Integer> numbers) {
        AgentItems.Item it = e.item();
        StringBuilder b = new StringBuilder("- ");
        String stamp = e.at() > 0 ? stamp(e.at()) : it.time();
        if (!stamp.isEmpty()) b.append(stamp).append(" · ");
        if (!it.source().isEmpty()) {
            if (it.sourceUrl().isEmpty()) b.append(it.source()).append(": ");
            else b.append('[').append(it.source()).append("](").append(it.sourceUrl()).append("): ");
        }
        b.append(it.body());
        Set<String> own = new LinkedHashSet<>();
        for (String[] c : it.cites()) own.add(c[1]);
        for (String url : own) {
            Integer n = numbers.get(url);
            if (n == null) { n = numbers.size() + 1; numbers.put(url, n); }
            b.append(" [[").append(n).append("]](").append(url).append(')');
        }
        return b.toString();
    }
    /** "12월 2일 12:56" (KST). */
    static String stamp(long at) {
        ZonedDateTime t = Instant.ofEpochMilli(at).atZone(AgentPresets.KST);
        return t.getMonthValue() + "월 " + t.getDayOfMonth() + "일 " + String.format(Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
    }

    // ── the same news twice ──
    /**
     * The same news: one's source address (a post, an article; not a site's or an account's page) is the other's source or one
     * of its citations, or both cite the very same two or more addresses; or the same source at the same minute; or nearly the
     * same words.
     * Two items that share one of their citations (a press release behind two reports) are two news.
     */
    static boolean same(Entry a, Entry b) {
        String ka = key(a.item().sourceUrl()), kb = key(b.item().sourceUrl());
        Set<String> all_a = keys(addresses(a.item())), all_b = keys(addresses(b.item()));
        if (ka != null && all_b.contains(ka) || kb != null && all_a.contains(kb)) return true;
        Set<String> ca = keys(cites(a.item())), cb = keys(cites(b.item()));
        // The very same citations, two or more (one shared address is a roundup or a release behind two reports: review).
        if (ca.size() >= 2 && ca.equals(cb)) return true;
        String sa = name(a.item().source()), sb = name(b.item().source());
        if (!sa.isEmpty() && sa.equals(sb) && a.at() > 0 && a.at() / 60_000 == b.at() / 60_000) return true;
        return alike(words(a.item().body()), words(b.item().body()));
    }
    private static Set<String> keys(List<String> urls) {
        Set<String> out = new HashSet<>();
        for (String u : urls) { String k = key(u); if (k != null) out.add(k); }
        return out;
    }
    private static List<String> cites(AgentItems.Item it) {
        List<String> out = new ArrayList<>();
        for (String[] c : it.cites()) out.add(c[1]);
        return out;
    }
    private static List<String> addresses(AgentItems.Item it) {
        List<String> out = new ArrayList<>();
        if (!it.sourceUrl().isEmpty()) out.add(it.sourceUrl());
        for (String[] c : it.cites()) out.add(c[1]);
        return out;
    }
    /**
     * An address that names one news (a post, an article) as host and path, or null for a site's, a section's or an account's
     * page (https://www.yna.co.kr, https://www.hankyung.com/finance, https://x.com/handle): two posts of one account are two news.
     */
    static String key(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            URI u = new URI(url.strip());
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            host = host.replaceFirst("^(www|m|mobile)\\.", "");
            if (host.equals("twitter.com")) host = "x.com";
            if (host.isEmpty()) return null;
            String path = u.getRawPath() == null ? "" : u.getRawPath().replaceAll("/+$", "");
            String query = u.getRawQuery() == null ? "" : u.getRawQuery();
            List<String> segments = new ArrayList<>();
            for (String s : path.split("/")) if (!s.isEmpty()) segments.add(s);
            if (SOCIAL.contains(host)) {
                // A post: x.com/handle/status/1, youtube.com/watch?v=…; the account's own page is not one.
                if (!query.isEmpty() && ID.matcher(query).find()) return host + path + "?" + query;
                return segments.size() >= 2 ? host + path : null;
            }
            // A site's section (/finance, /economy/all, /markets) is not one news (review: two reports from one section page were
            // one, and the old went): an article's address has an id (5+ digits, an id in its query), a date, or a long slug.
            if (!query.isEmpty() && ID.matcher(query).find()) return host + path + "?" + query;
            if (segments.isEmpty()) return null;
            String end = segments.get(segments.size() - 1);
            boolean article = DIGITS.matcher(path).find() || DATED.matcher(path).find()
                || end.replaceFirst("\\.[a-z]{2,5}$", "").length() > 20 || end.split("[-_]", -1).length > 3;
            return article ? host + path : null;
        } catch (Exception unreadable) { return null; }
    }
    private static final Pattern ID = Pattern.compile("(?i)(?:^|&)(?:oid|aid|id|idx|idxno|no|seq|nid|v|p|articleid|article_id|newsid|news_id|artid|docid|ncd|arcid)=[^&]+");
    private static final Pattern DIGITS = Pattern.compile("\\d{5,}");
    private static final Pattern DATED = Pattern.compile("/(?:19|20)\\d{2}[/-]\\d{1,2}(?:[/-]\\d{1,2})?(?:/|$)");
    private static String name(String source) { return source == null ? "" : source.strip().replaceFirst("^@", "").toLowerCase(Locale.ROOT); }
    /** The words alone: links' words without their addresses, no marks or spaces, lower case. */
    static String words(String body) {
        String s = body == null ? "" : body.replaceAll("\\[([^\\]]*)\\]\\([^)\\s]*\\)", "$1").replaceAll("https?://\\S+", "");
        StringBuilder b = new StringBuilder();
        s.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).forEach(b::appendCodePoint);
        return b.toString();
    }
    /** Nearly the same words: equal, or (both long enough to tell) nine in ten of their letter pairs shared. */
    static boolean alike(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        if (a.length() < 20 || b.length() < 20) return false;
        Map<String, Integer> pairs = new LinkedHashMap<>();
        for (int i = 0; i + 1 < a.length(); i++) pairs.merge(a.substring(i, i + 2), 1, Integer::sum);
        int shared = 0;
        for (int i = 0; i + 1 < b.length(); i++) {
            String p = b.substring(i, i + 2);
            Integer n = pairs.get(p);
            if (n != null && n > 0) { shared++; pairs.put(p, n - 1); }
        }
        return 2.0 * shared / ((a.length() - 1) + (b.length() - 1)) >= 0.9;
    }
}
