package dev.jun.gyeot;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.regex.Pattern;

/** Calendar ranges are inclusive; a date mentioned inside a chat bubble is never a timestamp. */
record KakaoPeriod(LocalDate first, LocalDate last, String label) {
    private static final Pattern RANGE = Pattern.compile("^(\\d{4})(?:[-.](\\d{1,2})(?:[-.](\\d{1,2}))?)?$");
    private static final Pattern DATE = Pattern.compile("^\\s*(?:[-─]+\\s*)?(\\d{4})\\s*(?:년|[-./])\\s*(\\d{1,2})\\s*(?:월|[-./])\\s*(\\d{1,2})(?:일|\\.)?\\s*(.*)$");
    private static final Pattern SUFFIX = Pattern.compile("^(?:(?:[월화수목금토일]요일|\\([월화수목금토일]\\))\\s*)?(?:[-─]+|(?:오전|오후|AM|PM)?\\s*\\d{1,2}:\\d{2}(?::\\d{2})?\\s*(?:AM|PM)?\\s*[,，].*)?$", Pattern.CASE_INSENSITIVE);
    static KakaoPeriod parse(String input) {
        String raw = input.strip();
        if (raw.isEmpty()) return null;
        var m = RANGE.matcher(raw);
        if (m.matches()) try {
            int year = Integer.parseInt(m.group(1));
            if (year < 1) throw new DateTimeException("year");
            if (m.group(2) == null) return new KakaoPeriod(LocalDate.of(year,1,1), LocalDate.of(year,12,31), year + "년");
            var month = YearMonth.of(year,Integer.parseInt(m.group(2)));
            if (m.group(3) == null) return new KakaoPeriod(month.atDay(1),month.atEndOfMonth(), year + "년 " + month.getMonthValue() + "월");
            var date = month.atDay(Integer.parseInt(m.group(3)));
            return new KakaoPeriod(date,date,date.toString());
        } catch (DateTimeException invalid) { /* same input hint below */ }
        throw new IllegalArgumentException("연도(2024), 연월(2024-05), 날짜(2024-05-18) 중 하나를 입력해 주세요.");
    }
    static LocalDate date(String text) {
        if (text == null) return null;
        var m = DATE.matcher(text);
        if (!m.matches() || !SUFFIX.matcher(m.group(4)).matches()) return null;
        try { return LocalDate.of(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3))); }
        catch (DateTimeException invalid) { return null; }
    }
    boolean contains(LocalDate date) { return date != null && !date.isBefore(first) && !date.isAfter(last); }
}
