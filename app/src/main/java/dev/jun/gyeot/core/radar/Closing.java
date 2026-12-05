package dev.jun.gyeot.core.radar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/**
 * The closed session read from its last quotes while Nasdaq's daily history does not have it yet (준: "마감한지가 한참됐는데;;").
 * 2026-12-04 20:17 ET: NVDA's and SPY's historical bars still ended at 12/3, while the watchlist (and quote info) had the close
 * and the day's shares (NVDA $138.63 −7.93%, 345,830,793; its stamp "2026-12-04T00:00:00", the day with no time). The radar used
 * to stay on 12/3 all weekend: its runs after the close assumed the bars are in by 20:15 ET, and a failed or early run waited
 * for Monday's session. Now such a run is the session's provisional close (Engine.closing: the same path as a session's
 * provisional run, nothing kept until the daily bars come), the bars are asked again within the hour (a few symbols first:
 * CANARY), and a failed run is tried again soon (retryAfter). Plain Java (tools/MetaRadarRegression closing).
 */
public final class Closing {
    private Closing() {}

    /** A run asks this many symbols one session behind before it takes their answer for the rest (none new: the rest wait). */
    public static final int CANARY = 3;
    /** While the closed session's bars are not in, the next run comes within this. */
    public static final long BARS_RETRY_MS = 60 * 60_000L;
    /** A last regular trade this close to the bell is the close (an illiquid stock's last trade can be minutes before it). */
    public static final long NEAR_CLOSE_MS = 30 * 60_000L;

    /**
     * Whether a quote's last trade is the closed session's close: on that day, and either the day with no time (Nasdaq's stamp
     * once the evening session is over, read as the day's ET midnight) or a regular trade in the last NEAR_CLOSE_MS before the
     * bell (up to a minute after it, for the closing cross). An after-hours trade (later than that) is not the close, nor is an
     * earlier trade (a session answer left in a cache).
     */
    public static boolean isClose(long tradeTime, int closedDay) {
        if (tradeTime <= 0) return false;
        ZonedDateTime t = Instant.ofEpochMilli(tradeTime).atZone(MarketClock.ET);
        LocalDate d = LocalDate.ofEpochDay(closedDay);
        if (!t.toLocalDate().equals(d)) return false;
        if (t.toLocalTime().equals(LocalTime.MIDNIGHT)) return true;
        long bell = d.atTime(MarketClock.close(d)).atZone(MarketClock.ET).toInstant().toEpochMilli();
        return tradeTime <= bell + 60_000L && tradeTime >= bell - NEAR_CLOSE_MS;
    }

    /**
     * Whether the closed session's daily bars are still due: the benchmark (SPY) does not have it, or more than a tenth of the
     * symbols asked are still waiting for it.
     */
    public static boolean barsDue(Bars spy, int closedDay, int waiting, int symbols) {
        boolean spyIn = spy != null && spy.size > 0 && spy.lastDay() >= closedDay;
        return !spyIn || waiting * 10 > Math.max(1, symbols);
    }

    /** How long after the failures in a row the next run comes: 15, 30, 60, 120 minutes, then every 4 hours. */
    public static long retryAfter(int failures) {
        if (failures <= 0) return Long.MAX_VALUE;
        return Math.min(4 * 3_600_000L, 15 * 60_000L << Math.min(failures - 1, 4));
    }
}
