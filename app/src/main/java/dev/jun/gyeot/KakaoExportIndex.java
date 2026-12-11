package dev.jun.gyeot;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Sparse byte offsets in a user-picked export. No copy of the source file is written. */
final class KakaoExportIndex {
    record Point(int row, long offset) {}
    record Section(LocalDate date, Point first, Point end) {}
    final List<Section> sections = new ArrayList<>();
    final TreeMap<Integer,Point> checkpoints = new TreeMap<>();
    Charset encoding;
    private LocalDate day;
    private Point start;
    Point end;
    void row(int number, long offset, String line) {
        var date = KakaoPeriod.date(line);
        if (number % 512 == 0) checkpoints.put(number, new Point(number,offset));
        if (date == null || date.equals(day)) return;
        Point here = new Point(number,offset);
        if (day != null) sections.add(new Section(day,start,here));
        day = date; start = here;
    }
    void finish(int rows, long bytes) {
        end = new Point(rows,bytes);
        if (day != null) sections.add(new Section(day,start,end));
    }
    List<Section> range(KakaoPeriod period) {
        if (period == null) return end.row() == 0 ? List.of() : List.of(new Section(null,checkpoints.firstEntry().getValue(),end));
        List<Section> spans = new ArrayList<>();
        for (var s : sections) if (period.contains(s.date())) {
            int last = spans.size()-1;
            if (last >= 0 && spans.get(last).end().equals(s.first()))
                spans.set(last, new Section(null,spans.get(last).first(),s.end()));
            else spans.add(s);
        }
        return spans;
    }
    LocalDate at(int row) {
        int lo = 0, hi = sections.size();
        while (lo < hi) {
            int mid = lo + (hi-lo)/2; var s = sections.get(mid);
            if (row < s.first().row()) hi = mid;
            else if (row >= s.end().row()) lo = mid+1;
            else return s.date();
        }
        return null;
    }
    static final class Reader implements Closeable {
        final BufferedInputStream input;
        final Charset encoding;
        long offset;
        private final boolean wide,little;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();
        Reader(InputStream raw, Charset known, long from) throws IOException {
            if (raw == null) throw new IOException("파일을 열 수 없어요.");
            input = new BufferedInputStream(raw);
            try {
                if (known != null) {
                    encoding = known; input.skipNBytes(from); offset = from;
                } else {
                    input.mark(3); int a = input.read(), b = input.read(), c = input.read(); input.reset();
                    if (a == 0xff && b == 0xfe) { encoding = StandardCharsets.UTF_16LE; offset=2; }
                    else if (a == 0xfe && b == 0xff) { encoding=StandardCharsets.UTF_16BE; offset=2; }
                    else { encoding=StandardCharsets.UTF_8; offset = a==0xef && b==0xbb && c==0xbf ? 3 : 0; }
                    input.skipNBytes(offset);
                }
            } catch (IOException failure) { input.close(); throw failure; }
            little = encoding.equals(StandardCharsets.UTF_16LE); wide = little || encoding.equals(StandardCharsets.UTF_16BE);
        }
        String next() throws IOException {
            line.reset(); boolean any = false;
            for (;;) {
                int a = input.read(); if (a < 0) break;
                any = true; offset++; int b = -1, unit = a;
                if (wide) {
                    b = input.read(); if (b < 0) throw new IOException("잘린 UTF-16 글자");
                    offset++; unit = little ? (b << 8) | a : (a << 8) | b;
                }
                if (unit == '\n') break;
                line.write(a); if (wide) line.write(b);
            }
            if (!any) return null;
            String value = line.toString(encoding.name());
            return value.endsWith("\r") ? value.substring(0,value.length()-1) : value;
        }
        @Override public void close() throws IOException { input.close(); }
    }
}
