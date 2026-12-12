package dev.jun.gyeot.core;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The numbers the owner said, as a note writes them (OwnerSaid): voice transcripts give "공일공 일이삼사 오육칠팔", "세 시 반",
 * "19년식", "육십오만 원", "백삼십오 번" where the note has 010-1234-5678, 3:30, 2019, 650,000 and 135 (검토: 준's own 기억해 by
 * voice was thrown away). Each is given as its digits; a number that only a notification or a page said is still not among
 * them. Pure Java.
 */
public final class SpokenNumbers {
    private SpokenNumbers() {}
    private static final String DIGIT_WORDS = "공영일이삼사오육륙칠팔구";
    private static final String UNIT_WORDS = "십백천만억";
    /** Korean digit and unit words, and digits, in a row (spaces between them joined). */
    private static final Pattern RUN = Pattern.compile("[0-9" + DIGIT_WORDS + UNIT_WORDS + "]+(?:\\s+[0-9" + DIGIT_WORDS + UNIT_WORDS + "]+)*");
    private static final Pattern YEAR = Pattern.compile("(?<![0-9])([0-9]{2})\\s*년");
    private static final String[] HOURS = {"열두", "열한", "한", "두", "세", "네", "다섯", "여섯", "일곱", "여덟", "아홉", "열"};
    private static final int[] HOUR_VALUES = {12, 11, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
    private static final Pattern TIME = Pattern.compile("(오후|저녁|밤)?\\s*(열두|열한|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열|[0-9]{1,2})\\s*시\\s*(반|([0-9]{1,2}|[" + DIGIT_WORDS + "십]+)\\s*분)?");

    /** Every number of 2 digits or more the words say, as digits. */
    public static Set<String> in(String words) {
        Set<String> out = new LinkedHashSet<>();
        if (words == null || words.isBlank()) return out;
        Matcher m = RUN.matcher(words);
        while (m.find()) {
            String run = m.group();
            String joined = run.replaceAll("\\s+", "");
            boolean units = joined.chars().anyMatch(c -> UNIT_WORDS.indexOf(c) >= 0);
            if (!units) {
                // Read digit by digit: "공일공 일이삼사 오육칠팔" → 01012345678, and each group alone.
                String digits = digitByDigit(joined);
                if (digits.length() >= 2) out.add(digits);
                for (String group : run.split("\\s+")) { String one = digitByDigit(group); if (one.length() >= 2) out.add(one); }
            } else {
                // A counted number: 육십오만 → 650000, 65만 → 650000, 백삼십오 → 135; each group alone too ("삼만 오천" → 35000).
                long value = counted(joined);
                if (value >= 10) out.add(Long.toString(value));
                for (String group : run.split("\\s+")) { long one = counted(group); if (one >= 10) out.add(Long.toString(one)); }
            }
        }
        Matcher y = YEAR.matcher(words);
        while (y.find()) { out.add("19" + y.group(1)); out.add("20" + y.group(1)); }
        Matcher t = TIME.matcher(words);
        while (t.find()) {
            int hour = hour(t.group(2));
            if (hour < 0) continue;
            int minute = t.group(3) == null ? 0 : "반".equals(t.group(3)) ? 30 : (int) counted(t.group(4));
            if (minute < 0 || minute > 59) continue;
            String mm = minute < 10 ? "0" + minute : Integer.toString(minute);
            out.add(hour + mm);
            if (t.group(1) != null && hour < 12) out.add((hour + 12) + mm);
            if (hour < 12) out.add((hour + 12) + mm);
        }
        return out;
    }
    private static int hour(String said) {
        if (said.matches("[0-9]+")) { int h = Integer.parseInt(said); return h <= 24 ? h : -1; }
        for (int i = 0; i < HOURS.length; i++) if (HOURS[i].equals(said)) return HOUR_VALUES[i];
        return -1;
    }
    private static String digitByDigit(String said) {
        StringBuilder out = new StringBuilder();
        for (char c : said.toCharArray()) {
            if (c >= '0' && c <= '9') out.append(c);
            else { int d = digit(c); if (d < 0) return ""; out.append(d); }
        }
        return out.toString();
    }
    private static int digit(char c) {
        return switch (c) {
            case '공', '영' -> 0; case '일' -> 1; case '이' -> 2; case '삼' -> 3; case '사' -> 4; case '오' -> 5;
            case '육', '륙' -> 6; case '칠' -> 7; case '팔' -> 8; case '구' -> 9; default -> -1;
        };
    }
    /** A number counted with units (십 백 천 만 억), digits allowed for its parts: -1 when it is none. */
    static long counted(String said) {
        if (said == null || said.isEmpty()) return -1;
        long total = 0, section = 0, current = 0; boolean any = false; StringBuilder digits = new StringBuilder();
        for (char c : said.toCharArray()) {
            if (c >= '0' && c <= '9') { digits.append(c); any = true; continue; }
            if (digits.length() > 0) { current = Long.parseLong(digits.toString()); digits.setLength(0); }
            int d = digit(c);
            if (d >= 0) { current = d; any = true; continue; }
            long unit = switch (c) { case '십' -> 10; case '백' -> 100; case '천' -> 1000; case '만' -> 10_000; case '억' -> 100_000_000; default -> -1; };
            if (unit < 0) return -1;
            any = true;
            if (unit < 10_000) { section += (current == 0 ? 1 : current) * unit; current = 0; }
            else { section += current; total += (section == 0 ? 1 : section) * unit; section = 0; current = 0; }
        }
        if (digits.length() > 0) current = Long.parseLong(digits.toString());
        return any ? total + section + current : -1;
    }
}
