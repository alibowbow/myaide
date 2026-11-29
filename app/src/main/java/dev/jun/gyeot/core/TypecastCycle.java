package dev.jun.gyeot.core;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * 타입캐스트's month (준: "타입캐스트는 매달 26일이 갱신일이야 사용한도에 뜨게해줘"): the free 15,000 characters fill again on the
 * 26th of every month, not on the 1st, so the count runs from one 26th to the day before the next. Pure Java.
 */
public final class TypecastCycle {
    private TypecastCycle() {}
    public static final int RENEWS_ON = 26;
    /** The day the count running on this day began: this month's 26th from the 26th on, else last month's. */
    public static LocalDate start(LocalDate day) {
        LocalDate here = day.withDayOfMonth(RENEWS_ON);
        return day.getDayOfMonth() >= RENEWS_ON ? here : here.minusMonths(1);
    }
    /** The day the characters fill again: the 26th after this day's count began. */
    public static LocalDate renews(LocalDate day) { return start(day).plusMonths(1); }
    /** The key the count is kept under: its first day ("2026-11-26"). */
    public static String key(LocalDate day) { return start(day).toString(); }
    /**
     * Whether a count kept under this key belongs to the one running on this day. A count kept before the 26th mattered, by
     * calendar month ("2026-11"), counts when it is the month this one began in or the month it is now: kept rather than
     * dropped, so the free characters are never thought more than they are.
     */
    public static boolean current(String kept, LocalDate day) {
        if (kept == null || kept.isBlank()) return false;
        if (kept.equals(key(day))) return true;
        return kept.length() == 7 && (kept.equals(YearMonth.from(start(day)).toString()) || kept.equals(YearMonth.from(day).toString()));
    }
    /** "12월 26일" for the day the characters fill again. */
    public static String renewsWords(LocalDate day) { LocalDate r = renews(day); return r.getMonthValue() + "월 " + r.getDayOfMonth() + "일"; }
    /** Days until they fill again (1 on the 25th). */
    public static long daysLeft(LocalDate day) { return java.time.temporal.ChronoUnit.DAYS.between(day, renews(day)); }
}
