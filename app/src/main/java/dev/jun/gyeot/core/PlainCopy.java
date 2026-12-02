package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An answer as plain text to paste anywhere (준, 2026-12-02: "출처랑 마크다운 자동 제거해서 텍스트로 복사하는 버튼"): no Markdown
 * (headings, bold, italics, code fences and spans, quotes), list items as "• " lines, a link as its words alone, and nothing of
 * where it came from: inline citations ([[1]](…), [1], [^1], 【…】, ¹²), links that read as an address or a site's name, bare
 * addresses, and a list of sources at the end ("출처", "Sources"). One blank line between items and paragraphs. Pure Java:
 * the agent's sheet copies with it (AgentActivity).
 */
public final class PlainCopy {
    private PlainCopy() {}
    /** xAI's inline citation and a numbered link: [[1]](https://…), [1](https://…). */
    private static final Pattern CITE_LINK = Pattern.compile("\\[\\[?\\d{1,3}\\]?\\]\\(https?://[^\\s)]*\\)");
    /** [1], [1, 2], [1][2], [^1], 【1】, 【4†source】. */
    private static final Pattern CITE_MARK = Pattern.compile("\\[\\^?\\d{1,3}(\\s*[,–-]\\s*\\d{1,3})*\\]|【[^】]{0,40}】");
    private static final Pattern SUPERSCRIPT = Pattern.compile("[⁰¹²³⁴⁵⁶⁷⁸⁹]+");
    /** [words](https://…): the words may hold one level of brackets ("Nvidia [NVDA] earnings"), the address balanced ones (Wikipedia's "(company)"). */
    private static final Pattern LINK = Pattern.compile("!?\\[((?:[^\\[\\]]|\\[[^\\[\\]]*\\])*)\\]\\((https?://(?:[^\\s()]|\\([^\\s()]*\\))*)\\)");
    private static final Pattern AUTOLINK = Pattern.compile("<(https?://[^>\\s]+)>");
    private static final Pattern BARE_URL = Pattern.compile("(?<![\\w/])(?:https?://|www\\.)[^\\s<>\"]*[^\\s<>\".,;:!?)\\]】]");
    /** A link's words that are only where it points: an address or a site's name (yna.co.kr, www.reuters.com). */
    private static final Pattern ADDRESS_WORDS = Pattern.compile("(?i)(https?://\\S*|(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?)");
    /**
     * A sources heading or label, alone on its line: what follows it that points somewhere is the list of sources. A bare 참고 ·
     * 참조 · Links is a part of the answer with words of its own (review: "### 참고 / - 오늘 미국 증시는 휴장" was copied as nothing).
     */
    private static final Pattern SOURCES = Pattern.compile("(?i)^\\s*(#{1,6}\\s*)?[*_]*\\s*(출처|참고\\s*(자료|링크|문헌)|sources?|references?|citations?)\\s*[*_]*\\s*[:：]?\\s*[*_]*\\s*$");
    /** "출처: …" on one line. */
    private static final Pattern SOURCES_LINE = Pattern.compile("(?i)^\\s*[-*+]?\\s*[*_]*(출처|sources?|references?)[*_]*\\s*[:：].*$");
    private static final Pattern FENCE = Pattern.compile("^\\s*(```|~~~).*$");
    private static final Pattern FOOTNOTE_DEF = Pattern.compile("^\\s*\\[\\^?\\d{1,3}\\]:\\s.*$");
    private static final Pattern ITEM = Pattern.compile("^(\\s*)([-*+]|\\d{1,3}[.)])\\s+.*$");
    /** A list item's marker at a line's start, kept apart from what is cleaned after it (never glued to a stop: "-: x"). */
    private static final Pattern MARKER = Pattern.compile("^\\s*(?:(?:[-*+]|\\d{1,3}[.)])\\s+|>\\s*|#{1,6}\\s+)");
    /** Where something that only said where it came from was taken out (a link to an address, a citation, an address). */
    private static final char GONE = '\u0000';

    /** The answer as plain text: see the class. Never nothing for an answer with words (one of sources alone keeps them). */
    public static String of(String markdown) {
        if (markdown == null || markdown.isBlank()) return "";
        String plain = of(markdown, true);
        return plain.isBlank() ? of(markdown, false) : plain;
    }
    private static String of(String markdown, boolean dropSources) {
        String[] lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<String> kept = new ArrayList<>();
        boolean code = false, sources = false;
        for (String line : lines) {
            if (FENCE.matcher(line).matches()) { code = !code; continue; }
            if (code) { kept.add(line.stripTrailing()); continue; }
            if (sources) {
                // The list under a sources heading: what points somewhere (a link, an address) goes; words of their own stay.
                if (line.isBlank() || pointsSomewhere(line) || clean(line).isBlank()) continue;
                sources = false;
            }
            if (dropSources && SOURCES.matcher(line).matches()) { sources = true; continue; }
            if (dropSources && SOURCES_LINE.matcher(line).matches() || FOOTNOTE_DEF.matcher(line).matches()) continue;
            String cleaned = clean(line);
            // A list item left with nothing but its marker (it was a citation or an address): gone with it.
            if (!line.isBlank() && cleaned.replaceAll("^\\s*([-*+]|\\d{1,3}[.)])?\\s*", "").replaceAll("[\\s()\\[\\],.·:;|*_-]", "").isEmpty()) continue;
            kept.add(cleaned);
        }
        String plain = Markdown.plain(String.join("\n", kept), true);
        return spaced(plain);
    }

    /** A line with a link or an address in it (under a sources heading: a source). */
    private static boolean pointsSomewhere(String line) {
        return CITE_LINK.matcher(line).find() || LINK.matcher(line).find() || AUTOLINK.matcher(line).find() || BARE_URL.matcher(line).find();
    }

    /**
     * One line's citations, links and addresses gone (a link keeps its words), before Markdown.plain takes its marks. What is
     * taken out takes its separator with it ("[yna.co.kr](…): 코스피" → "코스피", "KST — [site](…) — 코스피" → "KST — 코스피",
     * "(see [1](…), [2](…))" → nothing), and a list marker at the line's start is never touched.
     */
    private static String clean(String line) {
        Matcher marker = MARKER.matcher(line);
        String lead = marker.lookingAt() ? line.substring(0, marker.end()) : line.substring(0, line.length() - line.stripLeading().length());
        String rest = cleanWords(line.substring(lead.length()));
        return rest.isEmpty() ? lead.stripTrailing() : lead + rest;
    }
    private static String cleanWords(String line) {
        String gone = String.valueOf(GONE);
        String s = CITE_LINK.matcher(line).replaceAll(gone);
        Matcher link = LINK.matcher(s);
        StringBuilder out = new StringBuilder();
        while (link.find()) {
            String words = link.group(1).strip();
            boolean image = link.group().startsWith("!");
            String kept = image || words.isEmpty() || ADDRESS_WORDS.matcher(words).matches() || words.matches("\\[?\\d{1,3}\\]?") ? gone : words;
            link.appendReplacement(out, Matcher.quoteReplacement(kept));
        }
        link.appendTail(out);
        s = AUTOLINK.matcher(out).replaceAll(gone);
        s = BARE_URL.matcher(s).replaceAll(gone);
        s = CITE_MARK.matcher(s).replaceAll(gone);
        s = SUPERSCRIPT.matcher(s).replaceAll(gone);
        // What was taken out, with what only stood beside it: several in a row are one; at the end, the separator before it
        // goes ("코스피 상승 — [site](…)"); elsewhere the separator after it ("[site](…): 코스피", "— [site](…) — 코스피").
        s = s.replaceAll("\u0000(?:[ \\t]*[,;][ \\t]*\u0000|[ \\t]*\u0000)+", gone);
        s = s.replaceAll("[ \\t]*(?:[,;:·]|[ \\t][—–-])?[ \\t]*\u0000[ \\t]*$", "");
        s = s.replaceAll("[ \\t]*\u0000[ \\t]*(?:[:：,;·]|[—–-](?=[ \\t]))?", " ");
        // Brackets left with nothing in them but a pointer word ("(see )", "(출처: )"), a space before a stop, two spaces.
        s = s.replaceAll("[ \\t]*[(（]\\s*(?:(?i:see|via|cf\\.?|source)|출처|참고)?\\s*[:：,;·]?\\s*[)）]|\\[\\s*\\]", "");
        s = s.replaceAll("(\\S)[ \\t]+([.,;:!?。、])", "$1$2");
        s = s.replaceAll("(?<=\\S)[ \\t]{2,}", " ");
        return s.strip();
    }

    /** One blank line between top-level items and between paragraphs; never more than one; nested items stay with theirs. */
    private static String spaced(String plain) {
        String[] lines = plain.split("\n", -1);
        StringBuilder out = new StringBuilder();
        String before = "";
        for (String line : lines) {
            boolean item = line.startsWith("• ") || line.matches("^\\d{1,3}[.)]\\s.*");
            if (item && !before.isBlank() && out.length() > 0 && !out.toString().endsWith("\n\n")) out.append('\n');
            // A paragraph after an item: a blank line between them too.
            else if (!item && !line.isBlank() && !line.startsWith(" ") && (before.startsWith("• ") || before.matches("^\\d{1,3}[.)]\\s.*"))) out.append('\n');
            out.append(line).append('\n');
            before = line;
        }
        return out.toString().replaceAll("\n{3,}", "\n\n").strip();
    }
}
