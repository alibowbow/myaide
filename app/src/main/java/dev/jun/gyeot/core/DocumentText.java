package dev.jun.gyeot.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Text out of documents no AI takes as a file: Word, Excel and PowerPoint (docx, xlsx, pptx and their kin), 한글 (hwpx, and
 * hwp 5's body text), OpenDocument, EPUB, a zip archive (what is in it, and the text of its text and document entries), and
 * the readable runs of the old binary Office files (doc, xls, ppt). 작업창, the main chat and the file AI used to refuse them
 * all ("보낼 수 없는 형식이에요"); now they go as text with a line saying what was left out. Pure Java and blocking: callers
 * read off the main thread. Executables are never documents (WorkBook.kind refuses them before this is asked).
 */
public final class DocumentText {
    private DocumentText() {}
    /** The text, and the short line for the user (and the model) about what could not be read or was left out. */
    public record Result(String text, String note) {}

    /** The most bytes of one document read into memory, and of one archive entry inflated: a broken or bomb-like file stops here. */
    public static final long BYTES = 256L * 1024 * 1024, ENTRY = 256L * 1024 * 1024;
    private static final Pattern OOXML = Pattern.compile("(?i).*\\.(docx|docm|dotx|dotm|xlsx|xlsm|xltx|xltm|pptx|pptm|ppsx|ppsm|potx|potm)$");
    private static final Pattern OPEN = Pattern.compile("(?i).*\\.(odt|ott|ods|ots|odp|otp)$");
    private static final Pattern LEGACY = Pattern.compile("(?i).*\\.(doc|dot|xls|xlt|ppt|pps|pot)$");
    private static final Set<String> MIMES = Set.of(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.ms-word.document.macroenabled.12",
        "application/vnd.ms-excel.sheet.macroenabled.12", "application/vnd.ms-powerpoint.presentation.macroenabled.12",
        "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
        "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet", "application/vnd.oasis.opendocument.presentation",
        "application/epub+zip", "application/zip", "application/x-zip-compressed",
        "application/x-hwp", "application/haansofthwp", "application/vnd.hancom.hwp", "application/hwp+zip", "application/vnd.hancom.hwpx", "application/haansofthwpx");

    /** The types a file picker offers for these documents (one with no registered type, a .hwp often, is octet-stream). */
    public static String[] pickerTypes() {
        List<String> types = new ArrayList<>(new java.util.TreeSet<>(MIMES)); types.add("application/octet-stream");
        return types.toArray(new String[0]);
    }
    /** Whether this file is one of the documents read here (by name first, then by type). */
    public static boolean handles(String mime, String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT).strip(), type = mime == null ? "" : mime.toLowerCase(Locale.ROOT).strip();
        if (OOXML.matcher(lower).matches() || OPEN.matcher(lower).matches() || LEGACY.matcher(lower).matches()) return true;
        if (lower.endsWith(".hwp") || lower.endsWith(".hwpx") || lower.endsWith(".epub") || lower.endsWith(".zip")) return true;
        return MIMES.contains(type);
    }

    /** Reads the whole document (at most BYTES) and its text, at most limit characters. */
    public static Result read(InputStream in, String name, String mime, int limit) throws IOException {
        if (in == null) throw new IOException("파일을 열지 못했어요.");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buffer = new byte[64 * 1024]; int count;
        while ((count = in.read(buffer)) > 0) {
            if (bytes.size() + (long) count > BYTES) throw new IOException("문서가 " + (BYTES >> 20) + "MB를 넘어 글을 꺼내지 못했어요.");
            bytes.write(buffer, 0, count);
        }
        return read(bytes.toByteArray(), name, mime, limit);
    }

    public static Result read(byte[] data, String name, String mime, int limit) throws IOException { return read(data, name, mime, limit, 0); }

    private static Result read(byte[] data, String name, String mime, int limit, int depth) throws IOException {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT).strip(), type = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        String shown = name == null || name.isBlank() ? "문서" : name.strip();
        if (data.length == 0) return new Result("", "‘" + shown + "’이(가) 비어 있어요.");
        boolean zip = data.length >= 4 && data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4;
        boolean compound = data.length >= 8 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF && (data[2] & 0xFF) == 0x11 && (data[3] & 0xFF) == 0xE0;
        String text; String note;
        if (zip && (lower.endsWith(".hwpx") || type.contains("hwpx") || type.contains("hwp+zip"))) { text = hwpx(data, limit); note = "서식·그림·표 모양은 빠졌어요."; }
        else if (zip && (lower.matches("(?i).*\\.(xlsx|xlsm|xltx|xltm)$") || type.contains("spreadsheetml") || type.contains("sheet.macro"))) { text = xlsx(data, limit); note = "표는 칸을 탭으로 나눴고, 수식은 계산된 값으로 넣었어요."; }
        else if (zip && (lower.matches("(?i).*\\.(pptx|pptm|ppsx|ppsm|potx|potm)$") || type.contains("presentationml") || type.contains("presentation.macro"))) { text = pptx(data, limit); note = "슬라이드 글만 넣었어요(그림·도형 모양은 빠졌어요)."; }
        else if (zip && (OOXML.matcher(lower).matches() || type.contains("wordprocessingml") || type.contains("ms-word.document"))) { text = docx(data, limit); note = "서식·그림은 빠졌어요."; }
        else if (zip && (OPEN.matcher(lower).matches() || type.contains("opendocument"))) { text = odf(data, limit); note = "서식·그림은 빠졌어요."; }
        else if (zip && (lower.endsWith(".epub") || type.contains("epub"))) { text = epub(data, limit); note = "책의 글만 넣었어요(그림은 빠졌어요)."; }
        else if (zip) { return archive(data, shown, limit, depth); }
        else if (compound && (lower.endsWith(".hwp") || type.contains("hwp"))) { Result hwp = hwp(data, limit); text = hwp.text(); note = hwp.note(); }
        else if (compound) { text = legacy(data, lower, limit); note = "옛 형식이라 읽을 수 있는 글만 골라 넣었어요. 순서·표·서식은 원본과 다를 수 있어요."; }
        else if (lower.endsWith(".hwp")) { return new Result("", "‘" + shown + "’은(는) 한글 97 이전의 옛 형식이라 글을 꺼내지 못했어요. 한글에서 hwpx나 PDF로 저장해 보내 주세요."); }
        else throw new IOException("‘" + shown + "’의 내용이 이름과 다른 형식이라 열지 못했어요.");
        text = tidy(text);
        if (text.length() > limit) { text = text.substring(0, limit); note = note + " 문서가 길어 앞 " + String.format(Locale.ROOT, "%,d", limit) + "자만 넣었어요."; }
        if (text.isBlank()) return new Result("", "‘" + shown + "’에서 글을 찾지 못했어요(그림만 있거나 암호가 걸린 문서일 수 있어요).");
        return new Result(text, note);
    }

    // ── zip-based documents ───────────────────────────────────────────────────

    /** Each entry whose name the filter takes, as its decompressed bytes, by name; at most budget bytes in all. */
    private static Map<String, byte[]> entries(byte[] data, java.util.function.Predicate<String> wanted, long budget) throws IOException {
        Map<String, byte[]> found = new TreeMap<>(DocumentText::natural); long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data), StandardCharsets.UTF_8)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (entry.isDirectory() || !wanted.test(entry.getName())) continue;
                byte[] body = inflate(zip, Math.min(ENTRY, budget - total));
                total += body.length; found.put(entry.getName(), body);
                if (total >= budget) break;
            }
        } catch (IllegalArgumentException badName) { throw new IOException("압축 안의 이름을 읽지 못했어요.", badName); }
        return found;
    }
    private static byte[] inflate(InputStream in, long most) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[32 * 1024]; int count;
        while ((count = in.read(buffer)) > 0) {
            if (out.size() + (long) count > most) { out.write(buffer, 0, (int) Math.max(0, most - out.size())); break; }
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }
    /** slide2 before slide10, section1 before section12. */
    private static int natural(String a, String b) {
        Matcher x = NUMBER.matcher(a), y = NUMBER.matcher(b);
        if (x.matches() && y.matches() && x.group(1).equals(y.group(1))) {
            int compared = Long.compare(Long.parseLong(x.group(2)), Long.parseLong(y.group(2)));
            if (compared != 0) return compared;
        }
        return a.compareTo(b);
    }
    private static final Pattern NUMBER = Pattern.compile("(.*?)(\\d{1,9})\\.[a-z]+$");

    private static String docx(byte[] data, int limit) throws IOException {
        Map<String, byte[]> parts = entries(data, n -> n.equals("word/document.xml") || n.matches("word/(footnotes|endnotes|comments)\\.xml"), budget(limit));
        StringBuilder text = new StringBuilder();
        byte[] body = parts.get("word/document.xml");
        if (body == null) throw new IOException("Word 문서의 본문을 찾지 못했어요.");
        text.append(xml(body, limit));
        for (String extra : new String[]{"word/footnotes.xml", "word/endnotes.xml", "word/comments.xml"}) {
            byte[] part = parts.get(extra); if (part == null || text.length() >= limit) continue;
            String said = xml(part, limit - text.length()).strip();
            if (!said.isEmpty()) text.append("\n\n[").append(extra.contains("comments") ? "메모" : extra.contains("foot") ? "각주" : "미주").append("]\n").append(said);
        }
        return text.toString();
    }
    private static String pptx(byte[] data, int limit) throws IOException {
        Map<String, byte[]> parts = entries(data, n -> n.matches("ppt/slides/slide\\d+\\.xml") || n.matches("ppt/notesSlides/notesSlide\\d+\\.xml"), budget(limit));
        StringBuilder text = new StringBuilder(); int slide = 0;
        for (Map.Entry<String, byte[]> part : parts.entrySet()) {
            if (!part.getKey().startsWith("ppt/slides/") || text.length() >= limit) continue;
            slide++;
            text.append(text.length() == 0 ? "" : "\n\n").append("[슬라이드 ").append(slide).append("]\n").append(xml(part.getValue(), limit - text.length()).strip());
            Matcher number = NUMBER.matcher(part.getKey());
            byte[] notes = number.matches() ? parts.get("ppt/notesSlides/notesSlide" + number.group(2) + ".xml") : null;
            if (notes != null) { String said = xml(notes, limit - text.length()).strip(); if (!said.isEmpty()) text.append("\n(발표자 노트) ").append(said); }
        }
        if (slide == 0) throw new IOException("PowerPoint 문서의 슬라이드를 찾지 못했어요.");
        return text.toString();
    }
    private static String hwpx(byte[] data, int limit) throws IOException {
        Map<String, byte[]> parts = entries(data, n -> n.matches("(?i)Contents/section\\d+\\.xml"), budget(limit));
        if (parts.isEmpty()) throw new IOException("한글 문서의 본문을 찾지 못했어요.");
        StringBuilder text = new StringBuilder();
        for (byte[] part : parts.values()) { if (text.length() >= limit) break; text.append(text.length() == 0 ? "" : "\n\n").append(xml(part, limit - text.length())); }
        return text.toString();
    }
    private static String odf(byte[] data, int limit) throws IOException {
        byte[] content = entries(data, n -> n.equals("content.xml"), budget(limit)).get("content.xml");
        if (content == null) throw new IOException("문서의 본문을 찾지 못했어요.");
        return xml(content, limit);
    }
    private static String epub(byte[] data, int limit) throws IOException {
        Map<String, byte[]> parts = entries(data, n -> n.matches("(?i).*\\.(xhtml|html|htm)$"), budget(limit));
        StringBuilder text = new StringBuilder();
        for (byte[] part : parts.values()) { if (text.length() >= limit) break; text.append(text.length() == 0 ? "" : "\n\n").append(xml(part, limit - text.length())); }
        return text.toString();
    }
    /** Bytes of a document's parts inflated to find limit characters (XML is many times its text). */
    private static long budget(int limit) { return Math.min(BYTES, Math.max(32L * 1024 * 1024, limit * 64L)); }

    /** An Excel workbook: each sheet by name, rows on lines, cells split by tabs, shared strings and inline strings resolved. */
    private static String xlsx(byte[] data, int limit) throws IOException {
        Map<String, byte[]> parts = entries(data, n -> n.equals("xl/sharedStrings.xml") || n.equals("xl/workbook.xml") || n.matches("xl/worksheets/sheet\\d+\\.xml"), budget(limit));
        List<String> shared = new ArrayList<>();
        byte[] strings = parts.get("xl/sharedStrings.xml");
        if (strings != null) scan(strings, new Sink() {
            StringBuilder one; int depth;
            @Override public void start(String tag, String attributes, boolean empty) { if (local(tag).equals("si")) one = new StringBuilder(); if (local(tag).equals("rPh")) depth++; }
            @Override public void end(String tag) { if (local(tag).equals("si") && one != null) { shared.add(one.toString()); one = null; } if (local(tag).equals("rPh")) depth--; }
            @Override public void text(String text, String inside) { if (one != null && depth == 0 && local(inside).equals("t")) one.append(text); }
        });
        List<String> names = new ArrayList<>();
        byte[] book = parts.get("xl/workbook.xml");
        if (book != null) scan(book, new Sink() {
            @Override public void start(String tag, String attributes, boolean empty) { if (local(tag).equals("sheet")) names.add(attribute(attributes, "name")); }
            @Override public void end(String tag) {}
            @Override public void text(String text, String inside) {}
        });
        StringBuilder out = new StringBuilder(); int index = 0;
        for (Map.Entry<String, byte[]> part : parts.entrySet()) {
            if (!part.getKey().startsWith("xl/worksheets/") || out.length() >= limit) continue;
            String title = index < names.size() && !names.get(index).isBlank() ? names.get(index) : "시트 " + (index + 1); index++;
            out.append(out.length() == 0 ? "" : "\n\n").append("[").append(title).append("]\n");
            StringBuilder sheet = new StringBuilder();
            scan(part.getValue(), new Sink() {
                String kind = ""; StringBuilder value; boolean firstCell = true;
                @Override public void start(String tag, String attributes, boolean empty) {
                    String name = local(tag);
                    if (name.equals("row")) firstCell = true;
                    else if (name.equals("c")) { kind = attribute(attributes, "t"); value = new StringBuilder(); if (!firstCell) sheet.append('\t'); firstCell = false; if (empty) value = null; }
                }
                @Override public void end(String tag) {
                    String name = local(tag);
                    if (name.equals("c") && value != null) {
                        String said = value.toString();
                        if (kind.equals("s")) { try { int at = Integer.parseInt(said.strip()); said = at >= 0 && at < shared.size() ? shared.get(at) : ""; } catch (NumberFormatException broken) { said = ""; } }
                        else if (kind.equals("b")) said = said.strip().equals("1") ? "TRUE" : "FALSE";
                        sheet.append(said.replace('\n', ' ').replace('\t', ' ')); value = null;
                    } else if (name.equals("row")) sheet.append('\n');
                }
                @Override public void text(String text, String inside) {
                    if (value == null) return;
                    String name = local(inside);
                    if (name.equals("v") || name.equals("t") && kind.equals("inlineStr")) value.append(text);
                }
                @Override public boolean full() { return sheet.length() >= limit; }
            });
            out.append(sheet.toString().replaceAll("(?m)\\t+$", ""));
        }
        if (index == 0) throw new IOException("Excel 문서의 시트를 찾지 못했어요.");
        return out.toString();
    }

    /** A zip archive: what is in it, then the text of each text file and document inside (one level of nested archives). */
    private static Result archive(byte[] data, String shown, int limit, int depth) throws IOException {
        StringBuilder list = new StringBuilder("[‘" + shown + "’ 압축 파일 안의 목록]\n"), texts = new StringBuilder();
        int files = 0, read = 0, unread = 0, locked = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data), StandardCharsets.UTF_8)) {
            for (ZipEntry entry; ; ) {
                try { entry = zip.getNextEntry(); }
                catch (java.util.zip.ZipException encrypted) { locked++; break; }
                if (entry == null) break;
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                files++;
                if (list.length() < limit / 4) list.append("- ").append(name).append(entry.getSize() >= 0 ? " (" + size(entry.getSize()) + ")" : "").append('\n');
                String leaf = name.substring(name.lastIndexOf('/') + 1);
                boolean text = WorkBook.textName(leaf), document = depth < 1 && handles("", leaf);
                if ((!text && !document) || texts.length() >= limit) { if (!text && !document) unread++; continue; }
                byte[] body;
                try { body = inflate(zip, Math.min(ENTRY, document ? BYTES : limit * 4L + 4)); }
                catch (java.util.zip.ZipException encrypted) { locked++; continue; }
                String said;
                if (text) said = new String(body, StandardCharsets.UTF_8).replace("\u0000", "");
                else { try { Result inner = read(body, leaf, "", limit - texts.length(), depth + 1); said = inner.text(); } catch (IOException unreadable) { said = ""; } }
                if (said.isBlank()) { unread++; continue; }
                read++;
                texts.append("\n[").append(name).append("]\n").append(said.strip()).append('\n');
            }
        } catch (IllegalArgumentException badName) { throw new IOException("압축 안의 이름을 읽지 못했어요.", badName); }
        if (files == 0 && locked == 0) return new Result("", "‘" + shown + "’ 압축 파일이 비어 있어요.");
        String text = list.append("(파일 ").append(files).append("개)\n").append(texts).toString();
        StringBuilder note = new StringBuilder("압축을 풀어 목록과 글 파일 " + read + "개의 내용을 넣었어요.");
        if (unread > 0) note.append(" 그 밖의 ").append(unread).append("개(사진·영상·프로그램 등)는 이름만 넣었어요.");
        if (locked > 0) note.append(" 암호가 걸린 항목은 열지 못했어요.");
        text = tidy(text);
        if (text.length() > limit) { text = text.substring(0, limit); note.append(" 내용이 길어 앞 ").append(String.format(Locale.ROOT, "%,d", limit)).append("자만 넣었어요."); }
        return new Result(text, note.toString());
    }
    private static String size(long bytes) { return bytes >= 1 << 20 ? (bytes >> 20) + "MB" : bytes >= 1024 ? (bytes >> 10) + "KB" : bytes + "B"; }

    // ── XML to text ───────────────────────────────────────────────────────────

    interface Sink {
        void start(String tag, String attributes, boolean empty);
        void end(String tag);
        /** Character data, entities decoded; inside is the innermost open element's tag. */
        void text(String text, String inside);
        default boolean full() { return false; }
    }
    /** Elements whose text is not the document's: field codes, deleted text, the fallback copy of a text box, page heads. */
    private static final Set<String> SKIP = Set.of("instrText", "delText", "Fallback", "head", "script", "style", "rPh", "tabs", "fieldBegin", "metaTag");
    private static final Set<String> LINES = Set.of("p", "h", "br", "tr", "li", "div", "title", "table-row", "line-break", "h1", "h2", "h3", "h4", "h5", "h6", "lineBreak");
    private static final Set<String> CELLS = Set.of("tc", "td", "th", "table-cell", "covered-table-cell");
    private static final Set<String> TABS = Set.of("tab");
    /** The text of one XML part of a document: paragraphs on lines, table cells split by tabs. */
    static String xml(byte[] part, int limit) throws IOException {
        StringBuilder out = new StringBuilder();
        scan(part, new Sink() {
            int skipping;
            @Override public void start(String tag, String attributes, boolean empty) {
                String name = local(tag);
                if (SKIP.contains(name)) { if (!empty) skipping++; return; }
                if (skipping > 0) return;
                if (TABS.contains(name)) out.append('\t');
                else if (name.equals("s") && tag.startsWith("text:")) { int count = 1; try { count = Math.max(1, Math.min(200, Integer.parseInt(attribute(attributes, "text:c")))); } catch (NumberFormatException none) {} out.append(" ".repeat(count)); }
            }
            @Override public void end(String tag) {
                String name = local(tag);
                if (SKIP.contains(name)) { skipping = Math.max(0, skipping - 1); return; }
                if (skipping > 0) return;
                if (LINES.contains(name)) out.append('\n');
                else if (CELLS.contains(name)) out.append('\t');
            }
            @Override public void text(String text, String inside) {
                if (skipping > 0) return;
                // Whitespace between tags is layout, not the document's, except inside a text run.
                if (text.isBlank() && !Set.of("t", "span", "p", "h", "a", "b", "i", "em", "strong", "td", "li").contains(local(inside))) return;
                out.append(text);
            }
            @Override public boolean full() { return out.length() >= limit; }
        });
        return out.toString();
    }
    private static String local(String tag) { int colon = tag.indexOf(':'); return colon >= 0 ? tag.substring(colon + 1) : tag; }
    private static String attribute(String attributes, String name) {
        Matcher m = Pattern.compile("(?:^|\\s)" + Pattern.quote(name) + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").matcher(attributes);
        return m.find() ? decode(m.group(2) != null ? m.group(2) : m.group(3)) : "";
    }
    /** A small tokenizer: tags, comments, CDATA, processing instructions and character data, no DTD or entity expansion. */
    static void scan(byte[] part, Sink sink) throws IOException {
        // One part at a time, already bounded by budget().
        String s = new String(part, charset(part)); int length = s.length(), at = 0;
        StringBuilder text = new StringBuilder(); java.util.ArrayDeque<String> open = new java.util.ArrayDeque<>();
        while (at < length) {
            if (sink.full()) return;
            char c = s.charAt(at);
            if (c != '<') { int next = s.indexOf('<', at); if (next < 0) next = length; text.append(s, at, next); at = next; continue; }
            if (text.length() > 0) { sink.text(decode(text.toString()), open.isEmpty() ? "" : open.peek()); text.setLength(0); }
            if (s.startsWith("<!--", at)) { int end = s.indexOf("-->", at + 4); at = end < 0 ? length : end + 3; continue; }
            if (s.startsWith("<![CDATA[", at)) { int end = s.indexOf("]]>", at + 9); String data = s.substring(at + 9, end < 0 ? length : end); sink.text(data, open.isEmpty() ? "" : open.peek()); at = end < 0 ? length : end + 3; continue; }
            if (s.startsWith("<?", at) || s.startsWith("<!", at)) { int end = s.indexOf('>', at); at = end < 0 ? length : end + 1; continue; }
            int end = tagEnd(s, at + 1); if (end < 0) break;
            String inner = s.substring(at + 1, end); at = end + 1;
            if (inner.startsWith("/")) {
                String tag = inner.substring(1).strip();
                sink.end(tag);
                // Pop up to the matching start (a broken file closes what it left open); a stray end tag pops nothing.
                if (open.contains(tag)) while (!open.pop().equals(tag)) { /* left open */ }
                continue;
            }
            boolean empty = inner.endsWith("/"); if (empty) inner = inner.substring(0, inner.length() - 1);
            int space = 0; while (space < inner.length() && !Character.isWhitespace(inner.charAt(space))) space++;
            String tag = inner.substring(0, space), attributes = inner.substring(space);
            if (tag.isEmpty()) continue;
            sink.start(tag, attributes, empty);
            if (empty) sink.end(tag); else open.push(tag);
        }
        if (text.length() > 0 && !sink.full()) sink.text(decode(text.toString()), open.isEmpty() ? "" : open.peek());
    }
    /** The '>' closing a tag that starts at from, skipping quoted attribute values. */
    private static int tagEnd(String s, int from) {
        char quote = 0;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) { if (c == quote) quote = 0; }
            else if (c == '"' || c == '\'') quote = c;
            else if (c == '>') return i;
        }
        return -1;
    }
    private static java.nio.charset.Charset charset(byte[] part) {
        if (part.length >= 2 && (part[0] & 0xFF) == 0xFF && (part[1] & 0xFF) == 0xFE) return StandardCharsets.UTF_16LE;
        if (part.length >= 2 && (part[0] & 0xFF) == 0xFE && (part[1] & 0xFF) == 0xFF) return StandardCharsets.UTF_16BE;
        return StandardCharsets.UTF_8;
    }
    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);");
    static String decode(String text) {
        if (text.indexOf('&') < 0) return text.indexOf('\uFEFF') >= 0 ? text.replace("\uFEFF", "") : text;
        Matcher m = ENTITY.matcher(text); StringBuilder out = new StringBuilder();
        while (m.find()) {
            String e = m.group(1), value;
            switch (e) {
                case "amp" -> value = "&"; case "lt" -> value = "<"; case "gt" -> value = ">"; case "quot" -> value = "\""; case "apos" -> value = "'"; case "nbsp" -> value = " ";
                default -> {
                    int code; try { code = e.startsWith("#x") ? Integer.parseInt(e.substring(2), 16) : Integer.parseInt(e.substring(1)); } catch (NumberFormatException wrong) { code = -1; }
                    value = code >= 0x20 && Character.isValidCodePoint(code) || code == 9 || code == 10 ? new String(Character.toChars(code)) : "";
                }
            }
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Lines trimmed at their ends, runs of blank lines kept to one, controls other than tab and newline gone. */
    static String tidy(String text) {
        String clean = text.replace("\r\n", "\n").replace('\r', '\n').replace('\u000B', '\n').replace('\f', '\n')
            .replaceAll("[\\x00-\\x08\\x0E-\\x1F\\x7F]", "").replace("\u00A0", " ");
        clean = clean.replaceAll("(?m)[ \\t]+$", "").replaceAll("\\n{3,}", "\n\n");
        return clean.strip();
    }

    // ── 한글 (hwp 5) and the old binary Office files ───────────────────────────

    /**
     * hwp 5: an OLE compound file whose BodyText/SectionN streams hold paragraph records (HWPTAG_PARA_TEXT), deflated when the
     * file header says so. A password or distribution document keeps its body locked: its preview text (PrvText) is what goes.
     */
    static Result hwp(byte[] data, int limit) throws IOException {
        Compound file = new Compound(data);
        byte[] header = file.stream("FileHeader");
        if (header == null || header.length < 40 || !new String(header, 0, 17, StandardCharsets.US_ASCII).equals("HWP Document File")) throw new IOException("한글 문서 머리를 읽지 못했어요.");
        int flags = (header[36] & 0xFF) | (header[37] & 0xFF) << 8 | (header[38] & 0xFF) << 16 | (header[39] & 0xFF) << 24;
        boolean compressed = (flags & 1) != 0, locked = (flags & 2) != 0 || (flags & 4) != 0;
        StringBuilder text = new StringBuilder();
        if (!locked) for (byte[] section : file.storage("BodyText")) {
            if (text.length() >= limit) break;
            byte[] records = compressed ? deflated(section) : section;
            if (records != null) paragraphs(records, text, limit);
        }
        if (!text.toString().isBlank()) return new Result(text.toString(), "서식·그림·표 모양은 빠졌어요.");
        byte[] preview = file.stream("PrvText");
        String shown = preview == null ? "" : new String(preview, StandardCharsets.UTF_16LE).replace("\u0000", "");
        if (shown.isBlank()) return new Result("", locked ? "암호나 배포용으로 잠긴 한글 문서라 본문을 열지 못했어요." : "한글 문서에서 글을 찾지 못했어요.");
        return new Result(shown, (locked ? "암호나 배포용으로 잠긴 한글 문서라" : "본문을 읽지 못해") + " 한글이 문서에 넣어 둔 미리보기 글(앞부분)만 넣었어요.");
    }
    private static byte[] deflated(byte[] section) {
        Inflater inflater = new Inflater(true); ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[64 * 1024];
        try {
            inflater.setInput(section);
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count == 0) { if (inflater.needsInput() || inflater.needsDictionary()) break; }
                out.write(buffer, 0, count);
                if (out.size() > ENTRY) break;
            }
            return out.toByteArray();
        } catch (java.util.zip.DataFormatException broken) { return out.size() > 0 ? out.toByteArray() : null; }
        finally { inflater.end(); }
    }
    /** HWPTAG_PARA_TEXT records (tag 67) as lines: control characters 1-31 are skipped by their size, tab and line breaks kept. */
    static void paragraphs(byte[] records, StringBuilder text, int limit) {
        int at = 0;
        while (at + 4 <= records.length && text.length() < limit) {
            int head = (records[at] & 0xFF) | (records[at + 1] & 0xFF) << 8 | (records[at + 2] & 0xFF) << 16 | (records[at + 3] & 0xFF) << 24;
            int tag = head & 0x3FF; long size = (head >>> 20) & 0xFFF; at += 4;
            if (size == 0xFFF) { if (at + 4 > records.length) break; size = ((records[at] & 0xFF) | (records[at + 1] & 0xFF) << 8 | (records[at + 2] & 0xFF) << 16 | (long) (records[at + 3] & 0xFF) << 24); at += 4; }
            if (size < 0 || at + size > records.length) break;
            if (tag == 67) {
                int end = at + (int) size;
                for (int i = at; i + 1 < end; ) {
                    char c = (char) ((records[i] & 0xFF) | (records[i + 1] & 0xFF) << 8);
                    if (c >= 32) { text.append(c); i += 2; continue; }
                    switch (c) {
                        case 10, 13 -> { text.append('\n'); i += 2; }
                        case 24, 25, 26, 27, 28, 29 -> i += 2;
                        case 30, 31 -> { text.append(' '); i += 2; }
                        case 0 -> i += 2;
                        case 9 -> { text.append('\t'); i += 16; }
                        default -> i += 16;
                    }
                }
                if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append('\n');
            }
            at += (int) size;
        }
    }

    /** The readable runs of an old Word, Excel or PowerPoint file: its main stream's UTF-16 text, else its plain-letter runs. */
    static String legacy(byte[] data, String name, int limit) {
        byte[] stream = null;
        try {
            Compound file = new Compound(data);
            for (String main : new String[]{"WordDocument", "Workbook", "Book", "PowerPoint Document"}) { stream = file.stream(main); if (stream != null) break; }
        } catch (IOException notCompound) { /* the whole file below */ }
        byte[] source = stream == null ? data : stream;
        StringBuilder text = new StringBuilder();
        runs16(source, text, limit);
        if (text.length() < 200) runs8(source, text, limit);
        return text.toString();
    }
    private static boolean readable(char c) {
        return c >= 0x20 && c < 0x7F || c >= 0xA0 && c <= 0xFF || c >= 0xAC00 && c <= 0xD7A3 || c >= 0x3130 && c <= 0x318F
            || c >= 0x2010 && c <= 0x206F || c >= 0x3000 && c <= 0x303F || c >= 0xFF01 && c <= 0xFF5E || c == '\r' || c == '\n' || c == '\t';
    }
    /** UTF-16LE runs that look like writing: plain letters, or Korean with a space in it (random bytes rarely make a space). */
    private static void runs16(byte[] data, StringBuilder text, int limit) {
        for (int offset = 0; offset < 2 && text.length() == 0; offset++) {
            StringBuilder run = new StringBuilder();
            for (int i = offset; i + 1 < data.length && text.length() < limit; i += 2) {
                char c = (char) ((data[i] & 0xFF) | (data[i + 1] & 0xFF) << 8);
                if (readable(c)) { run.append(c); continue; }
                keep(run, text); run.setLength(0);
            }
            keep(run, text);
        }
    }
    private static void keep(StringBuilder run, StringBuilder text) {
        String said = run.toString().strip();
        if (said.length() < 4) return;
        boolean plain = said.chars().allMatch(c -> c < 0x80), spaced = said.indexOf(' ') > 0 || said.indexOf('\r') > 0 || said.indexOf('\n') > 0;
        boolean letters = said.chars().anyMatch(Character::isLetter);
        if (letters && (plain ? said.length() >= 6 && (spaced || said.length() >= 10) : spaced || said.length() >= 20)) text.append(said.replace('\r', '\n')).append('\n');
    }
    /** 8-bit runs of plain letters with a space in them (old Word and Excel keep Western text one byte a letter). */
    private static void runs8(byte[] data, StringBuilder text, int limit) {
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < data.length && text.length() < limit; i++) {
            int b = data[i] & 0xFF;
            if (b >= 0x20 && b < 0x7F || b == '\r' || b == '\n' || b == '\t') { run.append((char) b); continue; }
            String said = run.toString().strip(); run.setLength(0);
            if (said.length() >= 12 && said.indexOf(' ') > 0) text.append(said.replace('\r', '\n')).append('\n');
        }
    }

    /** A minimal OLE compound file reader: the header, FAT and mini FAT, the directory, and streams by name or under a storage. */
    static final class Compound {
        private final byte[] data; private final int sector, mini; private final long cutoff;
        private final int[] fat, miniFat;
        private final List<int[]> entries = new ArrayList<>(); // {type, left, right, child, start, size}
        private final List<String> entryNames = new ArrayList<>();
        private byte[] miniStream;
        Compound(byte[] data) throws IOException {
            this.data = data;
            if (data.length < 512 || (data[0] & 0xFF) != 0xD0 || (data[1] & 0xFF) != 0xCF || (data[2] & 0xFF) != 0x11 || (data[3] & 0xFF) != 0xE0) throw new IOException("OLE 문서가 아니에요.");
            int shift = u16(0x1E), miniShift = u16(0x20);
            if (shift < 7 || shift > 16 || miniShift < 2 || miniShift > shift) throw new IOException("OLE 문서 머리가 잘못됐어요.");
            sector = 1 << shift; mini = 1 << miniShift; cutoff = u32(0x38);
            int fatSectors = (int) Math.min(u32(0x2C), data.length / sector + 1);
            List<Integer> fatList = new ArrayList<>();
            for (int i = 0; i < 109 && fatList.size() < fatSectors; i++) { long s = u32(0x4C + i * 4); if (s >= 0xFFFFFFFAL) break; fatList.add((int) s); }
            long difat = u32(0x44); int guard = 0;
            while (difat < 0xFFFFFFFAL && fatList.size() < fatSectors && guard++ < 100_000) {
                int base = offset((int) difat); if (base < 0) break;
                for (int i = 0; i < sector / 4 - 1 && fatList.size() < fatSectors; i++) { long s = u32(base + i * 4); if (s < 0xFFFFFFFAL) fatList.add((int) s); }
                difat = u32(base + sector - 4);
            }
            fat = new int[fatList.size() * (sector / 4)];
            for (int f = 0; f < fatList.size(); f++) { int base = offset(fatList.get(f)); for (int i = 0; i < sector / 4; i++) fat[f * (sector / 4) + i] = base < 0 || base + i * 4 + 4 > data.length ? -2 : (int) u32(base + i * 4); }
            byte[] directory = chain((int) u32(0x30), Long.MAX_VALUE, false);
            for (int at = 0; at + 128 <= directory.length; at += 128) {
                int nameLength = Math.max(0, Math.min(64, (directory[at + 0x40] & 0xFF) | (directory[at + 0x41] & 0xFF) << 8) - 2);
                entryNames.add(new String(directory, at, nameLength, StandardCharsets.UTF_16LE));
                entries.add(new int[]{directory[at + 0x42] & 0xFF, i32(directory, at + 0x44), i32(directory, at + 0x48), i32(directory, at + 0x4C), i32(directory, at + 0x74), i32(directory, at + 0x78)});
            }
            if (entries.isEmpty()) throw new IOException("OLE 문서 목록이 비어 있어요.");
            byte[] miniFatBytes = chain((int) u32(0x3C), Long.MAX_VALUE, false);
            miniFat = new int[miniFatBytes.length / 4];
            for (int i = 0; i < miniFat.length; i++) miniFat[i] = i32(miniFatBytes, i * 4);
        }
        private int u16(int at) { return (data[at] & 0xFF) | (data[at + 1] & 0xFF) << 8; }
        private long u32(int at) { return at + 4 > data.length ? 0xFFFFFFFEL : ((data[at] & 0xFF) | (data[at + 1] & 0xFF) << 8 | (data[at + 2] & 0xFF) << 16 | (long) (data[at + 3] & 0xFF) << 24); }
        private static int i32(byte[] b, int at) { return (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24; }
        private int offset(int s) { long at = (long) (s + 1) * sector; return s < 0 || at + sector > data.length ? -1 : (int) at; }
        /** A chain of sectors (or of mini sectors in the mini stream), at most size bytes; a loop or a break ends it. */
        private byte[] chain(int start, long size, boolean small) throws IOException {
            int[] table = small ? miniFat : fat; int unit = small ? mini : sector; byte[] source = small ? miniStream() : data;
            ByteArrayOutputStream out = new ByteArrayOutputStream(); int at = start; long steps = 0;
            // ENDOFCHAIN and FREESECT are negative as ints; a loop ends once the chain is longer than the table.
            while (at >= 0 && out.size() < size && steps++ <= table.length) {
                long begin = small ? (long) at * unit : (long) (at + 1) * unit;
                if (begin >= source.length) break;
                out.write(source, (int) begin, (int) Math.min(unit, source.length - begin));
                if (at >= table.length) break;
                at = table[at];
            }
            byte[] all = out.toByteArray();
            return size < all.length ? java.util.Arrays.copyOf(all, (int) size) : all;
        }
        private byte[] miniStream() throws IOException {
            if (miniStream == null) { int[] root = entries.get(0); miniStream = chain(root[4], root[5] & 0xFFFFFFFFL, false); }
            return miniStream;
        }
        private byte[] body(int index) throws IOException {
            int[] e = entries.get(index); long size = e[5] & 0xFFFFFFFFL;
            if (size > ENTRY) size = ENTRY;
            return size < cutoff ? chain(e[4], size, true) : chain(e[4], size, false);
        }
        /** The children of a storage, by walking its red-black tree (a broken tree ends where it breaks). */
        private List<Integer> children(int storage) {
            List<Integer> out = new ArrayList<>(); java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>(); Set<Integer> seen = new java.util.HashSet<>();
            int child = entries.get(storage)[3]; if (child >= 0 && child < entries.size()) todo.push(child);
            while (!todo.isEmpty()) {
                int at = todo.pop(); if (!seen.add(at)) continue; out.add(at);
                int[] e = entries.get(at);
                if (e[1] >= 0 && e[1] < entries.size()) todo.push(e[1]);
                if (e[2] >= 0 && e[2] < entries.size()) todo.push(e[2]);
            }
            return out;
        }
        /** A stream directly under the root. */
        byte[] stream(String name) throws IOException {
            for (int index : children(0)) if (entries.get(index)[0] == 2 && entryNames.get(index).equals(name)) return body(index);
            return null;
        }
        /** The streams of a storage under the root, in their number order (Section0, Section1 … Section10). */
        List<byte[]> storage(String name) throws IOException {
            List<byte[]> out = new ArrayList<>();
            for (int index : children(0)) if (entries.get(index)[0] == 1 && entryNames.get(index).equals(name)) {
                Map<String, Integer> streams = new TreeMap<>(DocumentText::natural);
                for (int child : children(index)) if (entries.get(child)[0] == 2) streams.put(entryNames.get(child) + ".x", child);
                for (int child : streams.values()) out.add(body(child));
            }
            return out;
        }
    }
}
