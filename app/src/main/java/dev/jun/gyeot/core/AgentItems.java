package dev.jun.gyeot.core;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An agent's answer laid out to scan (준, 2026-12-02: "디자인을 가독성 좀 좋게 해줘": each bullet was one dense run of time, an
 * @handle link, the text and a citation chip): the answer's top-level list items, each with when it came out (KST, short:
 * "15:03", another day "12월 1일 15:03") and its source (the link or @handle after the time, or the link at its end) taken out
 * of its words to a quiet line above them, and its inline citations ([[1]](…)) gathered to the end of that line; everything
 * else (a heading, a paragraph, a note) stays as written. Also how old a result is ("3시간 전"). Pure Java (AgentActivity
 * draws it).
 */
public final class AgentItems {
    private AgentItems() {}
    /** One list item: when (may be empty), its source's words and address (may be empty), its words (Markdown), its citations {label, url}. */
    public record Item(String time, String source, String sourceUrl, String body, List<String[]> cites) {}
    /** A part of the answer: an item, or Markdown as it is (prose; item null). */
    public record Part(Item item, String prose) {
        public boolean isItem() { return item != null; }
    }

    private static final String URL = "(https?://(?:[^\\s()]|\\([^\\s()]*\\))+)";
    /** A line that starts a block of its own, not set in: a heading, a quote, a code fence, a table row, a rule. */
    private static final Pattern BLOCK = Pattern.compile("^ {0,3}(#{1,6}\\s|>|```|~~~|\\|.*\\||([-*_]\\s*){3,}$)");
    private static final Pattern TOP_ITEM = Pattern.compile("^(?:[-*+•]|\\d{1,3}[.)])\\s+(.*)$");
    private static final Pattern CITE = Pattern.compile("\\s*\\[\\[(\\d{1,3})\\]\\]\\(" + URL + "\\)|\\s*\\[(\\d{1,3})\\]\\(" + URL + "\\)");
    /** When, at the item's start: a date (2026-12-02, 12월 2일) or none, then the time, KST, bold or bracketed or not. */
    private static final Pattern TIME = Pattern.compile("^\\s*(?:\\*\\*|__)?\\s*[\\[(]?\\s*(?:(\\d{4})[-./](\\d{1,2})[-./](\\d{1,2})\\.?|(\\d{1,2})월\\s*(\\d{1,2})일)?"
        + "\\s*(?:\\(?[월화수목금토일]\\)?\\s*)?(오전|오후)?\\s*(\\d{1,2}):(\\d{2})(?::\\d{2})?\\s*(?:KST|\\(KST\\)|한국\\s*시간)?\\s*[\\])]?\\s*(?:\\*\\*|__)?\\s*[,·:|–—-]?\\s*");
    /** The source right after the time: a link ([@handle](…), [연합뉴스](…)) or a bare @handle, then : or , or a dash. */
    private static final Pattern LEAD_SOURCE = Pattern.compile("^(?:\\*\\*|__)?(?:\\[([^\\]]{1,60})\\]\\(" + URL + "\\)|(@[A-Za-z0-9_]{1,30}))(?:\\*\\*|__)?\\s*(?:[:：,·]|\\s[–—-])\\s*");
    /** The source at the item's end: (출처: [x](…)), — [x](…), ([x](…)). */
    private static final Pattern END_SOURCE = Pattern.compile("\\s*(?:[–—-]\\s*)?[(（]?\\s*(?:출처\\s*[:：]\\s*)?\\[([^\\]]{1,60})\\]\\(" + URL + "\\)\\s*[)）]?\\s*[.。]?\\s*$");

    /** The answer's parts in order: its top-level items (with their lines under them) and the Markdown between them. */
    public static List<Part> parts(String markdown, long ranAt) {
        List<Part> out = new ArrayList<>();
        if (markdown == null || markdown.isBlank()) return out;
        StringBuilder prose = new StringBuilder(), item = null;
        boolean code = false;
        for (String line : markdown.replace("\r\n", "\n").split("\n", -1)) {
            if (line.strip().startsWith("```")) code = !code;
            Matcher top = code ? null : TOP_ITEM.matcher(line);
            if (top != null && top.matches()) {
                if (item != null) out.add(new Part(item(item.toString(), ranAt), null));
                flush(out, prose);
                item = new StringBuilder(top.group(1));
            } else if (item != null && !line.isBlank() && (line.startsWith(" ") || line.startsWith("\t"))) {
                item.append('\n').append(line);
            } else if (item != null && !line.isBlank() && !BLOCK.matcher(line).lookingAt()) {
                // A line straight under an item, not set in: carried on with it (Markdown's lazy continuation), unless it starts
                // a block of its own (a heading, quote, fence, rule or table row ends the item: review, "## 한국 증시" was drawn
                // inside the item above it).
                item.append('\n').append(line);
            } else {
                if (item != null) {
                    out.add(new Part(item(item.toString(), ranAt), null)); item = null;
                    if (line.isBlank()) continue;
                }
                prose.append(line).append('\n');
            }
        }
        if (item != null) out.add(new Part(item(item.toString(), ranAt), null));
        flush(out, prose);
        return out;
    }
    private static void flush(List<Part> out, StringBuilder prose) {
        String text = prose.toString().strip();
        if (!text.isEmpty()) out.add(new Part(null, text));
        prose.setLength(0);
    }

    /** One item's words split into when, its source, its words and its citations (ranAt: the run's own time, for "today"). */
    public static Item item(String words, long ranAt) {
        String s = words.strip();
        // Citations, wherever they are: to the end of the item's quiet line, each once.
        Map<String, String> cites = new LinkedHashMap<>();
        Matcher c = CITE.matcher(s);
        StringBuilder rest = new StringBuilder();
        while (c.find()) {
            String label = c.group(1) != null ? c.group(1) : c.group(3), url = c.group(1) != null ? c.group(2) : c.group(4);
            cites.putIfAbsent(label, url);
            c.appendReplacement(rest, "");
        }
        c.appendTail(rest);
        s = rest.toString().replaceAll("\\(\\s*\\)", "").replaceAll("[ \\t]+([.,;])", "$1").strip();
        String time = "", source = "", url = "";
        Matcher t = TIME.matcher(s);
        // A time on its own ("15:00에 발표된 …" is words, not when the item came out).
        if (t.lookingAt() && t.end() < s.length() && (t.end() > t.end(8) || !Character.isLetterOrDigit(s.charAt(t.end())))) {
            time = shortTime(t, ranAt);
            s = s.substring(t.end());
        }
        Matcher lead = LEAD_SOURCE.matcher(s);
        if (lead.lookingAt() && lead.end() < s.length()) {
            source = lead.group(1) != null ? lead.group(1).strip() : lead.group(3);
            url = lead.group(2) != null ? lead.group(2) : lead.group(3) != null ? "https://x.com/" + lead.group(3).substring(1) : "";
            s = s.substring(lead.end());
        } else {
            Matcher end = END_SOURCE.matcher(s);
            if (end.find() && end.start() > 0 && !end.group(1).matches("\\d{1,3}")) {
                source = end.group(1).strip(); url = end.group(2);
                s = s.substring(0, end.start()).strip();
            }
        }
        if (s.startsWith("**") && !s.substring(2).contains("**")) s = s.substring(2);
        List<String[]> list = new ArrayList<>();
        for (Map.Entry<String, String> e : cites.entrySet()) list.add(new String[]{e.getKey(), e.getValue()});
        return new Item(time, source, url, s.strip(), list);
    }
    private static String shortTime(Matcher t, long ranAt) {
        int hour = Integer.parseInt(t.group(7)), minute = Integer.parseInt(t.group(8));
        if ("오후".equals(t.group(6)) && hour < 12) hour += 12;
        if ("오전".equals(t.group(6)) && hour == 12) hour = 0;
        String hm = String.format(Locale.ROOT, "%02d:%02d", hour, minute);
        int month = 0, day = 0, year = 0;
        if (t.group(1) != null) { year = Integer.parseInt(t.group(1)); month = Integer.parseInt(t.group(2)); day = Integer.parseInt(t.group(3)); }
        else if (t.group(4) != null) { month = Integer.parseInt(t.group(4)); day = Integer.parseInt(t.group(5)); }
        if (month == 0 || ranAt <= 0) return hm;
        LocalDate ran = Instant.ofEpochMilli(ranAt).atZone(AgentPresets.KST).toLocalDate();
        boolean today = ran.getMonthValue() == month && ran.getDayOfMonth() == day && (year == 0 || year == ran.getYear());
        return today ? hm : month + "월 " + day + "일 " + hm;
    }

    /** How long ago: "방금", "12분 전", "3시간 전", "어제", "4일 전" (KST days); "" for no time. */
    public static String age(long at, long now) {
        if (at <= 0) return "";
        long ms = Math.max(0, now - at), minutes = ms / 60_000;
        if (minutes < 1) return "방금";
        if (minutes < 60) return minutes + "분 전";
        ZonedDateTime a = Instant.ofEpochMilli(at).atZone(AgentPresets.KST), n = Instant.ofEpochMilli(now).atZone(AgentPresets.KST);
        long days = java.time.temporal.ChronoUnit.DAYS.between(a.toLocalDate(), n.toLocalDate());
        if (minutes < 24 * 60 && days == 0) return minutes / 60 + "시간 전";
        if (days <= 1) return minutes < 24 * 60 ? minutes / 60 + "시간 전" : "어제";
        return days + "일 전";
    }
}
