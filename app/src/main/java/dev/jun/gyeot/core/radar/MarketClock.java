package dev.jun.gyeot.core.radar;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/**
 * The US stock market's calendar in Eastern time (daylight saving by the time zone itself, not by a fixed offset): NYSE and
 * Nasdaq holidays (observed dates), the 1 PM early closes, and the sessions (pre-market 4:00, regular 9:30–16:00, after
 * hours to 20:00). Nasdaq's own market-info, when read, overrides the computed day (closures the rules cannot know, such as
 * a day of mourning). Every time shown is given in both ET and KST. Plain Java (tools/MetaRadarRegression).
 */
public final class MarketClock {
    private MarketClock() {}

    public static final ZoneId ET = ZoneId.of("America/New_York"), KST = ZoneId.of("Asia/Seoul");
    public enum Phase { CLOSED("휴장"), PRE("장전"), REGULAR("정규장"), AFTER("장후");
        public final String label; Phase(String label) { this.label = label; } }

    /** A holiday's observed date: Saturday moves to Friday, Sunday to Monday (New Year's on a Saturday is not moved back). */
    static LocalDate observed(LocalDate d, boolean newYear) {
        if (d.getDayOfWeek() == DayOfWeek.SATURDAY) return newYear ? null : d.minusDays(1);
        if (d.getDayOfWeek() == DayOfWeek.SUNDAY) return d.plusDays(1);
        return d;
    }
    static LocalDate nth(int year, int month, DayOfWeek dow, int n) {
        return LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, dow));
    }
    static LocalDate easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3, h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(y, month, day);
    }
    /** The holiday's name when the market is closed for one that day, "" otherwise. */
    public static String holiday(LocalDate d) {
        int y = d.getYear();
        if (d.equals(observed(LocalDate.of(y, 1, 1), true))) return "New Year's Day";
        if (d.equals(nth(y, 1, DayOfWeek.MONDAY, 3))) return "Martin Luther King Jr. Day";
        if (d.equals(nth(y, 2, DayOfWeek.MONDAY, 3))) return "Washington's Birthday";
        if (d.equals(easter(y).minusDays(2))) return "Good Friday";
        if (d.equals(LocalDate.of(y, 5, 31).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY)))) return "Memorial Day";
        if (y >= 2022 && d.equals(observed(LocalDate.of(y, 6, 19), false))) return "Juneteenth";
        if (d.equals(observed(LocalDate.of(y, 7, 4), false))) return "Independence Day";
        if (d.equals(nth(y, 9, DayOfWeek.MONDAY, 1))) return "Labor Day";
        if (d.equals(nth(y, 11, DayOfWeek.THURSDAY, 4))) return "Thanksgiving Day";
        if (d.equals(observed(LocalDate.of(y, 12, 25), false))) return "Christmas Day";
        return "";
    }
    public static boolean tradingDay(LocalDate d) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && holiday(d).isEmpty();
    }
    /** 1 PM closes: the day before Independence Day, the day after Thanksgiving, Christmas Eve (when they are trading days). */
    public static boolean earlyClose(LocalDate d) {
        if (!tradingDay(d)) return false;
        int y = d.getYear();
        // July 3 closes early whenever it is itself a trading day (July 4 on a Saturday makes July 3 the holiday instead).
        if (d.equals(LocalDate.of(y, 7, 3))) return true;
        if (d.equals(nth(y, 11, DayOfWeek.THURSDAY, 4).plusDays(1))) return true;
        return d.getMonthValue() == 12 && d.getDayOfMonth() == 24;
    }
    public static LocalTime close(LocalDate d) { return earlyClose(d) ? LocalTime.of(13, 0) : LocalTime.of(16, 0); }
    public static LocalTime afterClose(LocalDate d) { return earlyClose(d) ? LocalTime.of(17, 0) : LocalTime.of(20, 0); }

    public static Phase phase(Instant now) {
        ZonedDateTime t = now.atZone(ET);
        LocalDate d = t.toLocalDate();
        if (!tradingDay(d)) return Phase.CLOSED;
        LocalTime time = t.toLocalTime();
        if (time.isBefore(LocalTime.of(4, 0))) return Phase.CLOSED;
        if (time.isBefore(LocalTime.of(9, 30))) return Phase.PRE;
        if (time.isBefore(close(d))) return Phase.REGULAR;
        if (time.isBefore(afterClose(d))) return Phase.AFTER;
        return Phase.CLOSED;
    }
    public static LocalDate previousTradingDay(LocalDate d) {
        LocalDate x = d.minusDays(1);
        while (!tradingDay(x)) x = x.minusDays(1);
        return x;
    }
    public static LocalDate nextTradingDay(LocalDate d) {
        LocalDate x = d.plusDays(1);
        while (!tradingDay(x)) x = x.plusDays(1);
        return x;
    }
    /** The last session whose regular hours have finished by now (its daily bar is final). */
    public static LocalDate lastClosed(Instant now) {
        ZonedDateTime t = now.atZone(ET);
        LocalDate d = t.toLocalDate();
        if (tradingDay(d) && !t.toLocalTime().isBefore(close(d))) return d;
        return previousTradingDay(d);
    }
    /** The next moment the given ET time comes on a trading day, after now. */
    public static Instant nextAt(Instant now, LocalTime at) {
        ZonedDateTime t = now.atZone(ET);
        LocalDate d = t.toLocalDate();
        for (int i = 0; i < 10; i++) {
            if (tradingDay(d)) {
                ZonedDateTime when = d.atTime(at).atZone(ET);
                if (when.toInstant().isAfter(now)) return when.toInstant();
            }
            d = d.plusDays(1);
        }
        return now.plusSeconds(86_400);
    }
    /**
     * How much of a normal day's volume has usually traded by this point of the regular session (0..1), from a typical
     * U-shaped intraday profile: heavy first half hour, quiet midday, heavy last half hour. An estimate, and the screen says so.
     */
    public static double volumeShare(Instant now) { return typicalShare(sessionFraction(now)); }
    /** How much of the regular session has passed (0 at the open, 1 at the close; a 1 PM close is a shorter session). */
    public static double sessionFraction(Instant now) {
        ZonedDateTime t = now.atZone(ET);
        LocalDate d = t.toLocalDate();
        double open = 9.5 * 60, end = close(d).getHour() * 60 + close(d).getMinute();
        double minute = t.getHour() * 60 + t.getMinute() + t.getSecond() / 60.0;
        return Math.max(0, Math.min(1, (minute - open) / (end - open)));
    }
    /** The typical U-shaped share at a fraction of the session (used until the app has measured its own: Intraday.Profile). */
    public static double typicalShare(double f) {
        double[] xs = {0, 0.077, 0.25, 0.5, 0.75, 0.923, 1}, ys = {0, 0.12, 0.30, 0.50, 0.68, 0.84, 1};
        for (int i = 1; i < xs.length; i++) if (f <= xs[i]) return ys[i - 1] + (ys[i] - ys[i - 1]) * (f - xs[i - 1]) / (xs[i] - xs[i - 1]);
        return 1;
    }
    static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN);
    /** "12월 3일 10:09 ET · 12월 4일 00:09 KST" */
    public static String both(long ms) {
        if (ms <= 0) return "—";
        Instant i = Instant.ofEpochMilli(ms);
        return HM.format(i.atZone(ET)) + " ET · " + HM.format(i.atZone(KST)) + " KST";
    }
    public static LocalDate etDay(long ms) { return Instant.ofEpochMilli(ms).atZone(ET).toLocalDate(); }
}
