package dev.jun.gyeot.core;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The home screen's month card edits an event right in the card (준: "새로 앱창 안 띄우고 일정 수정 바로 할 수 있게 해줘"; before,
 * a tap on an event or + started the calendar app). These are its rules, apart from Android: a new event's start and length, a
 * moved start keeping the length, an end that would come before the start refused with a line, all-day and timed (all-day as UTC
 * midnights with the day after the last as its end, as the calendar provider keeps them), the calendars it may write to, why an
 * event can only be read here (a holiday calendar, a calendar it cannot write, an invitation from someone else), and, for a
 * repeating event, what "이 일정만" or "모든 반복 일정" writes. The provider's column names are CalendarContract's (MonthEditTests
 * checks them against it); PhoneCalendar.apply carries a Plan out and checks each row it touches.
 */
public final class EventEdit {
    private EventEdit() {}
    /** CalendarContract's column names and values (android.provider is not here; MonthEditTests holds them equal). */
    public static final String TITLE = "title", DTSTART = "dtstart", DTEND = "dtend", DURATION = "duration", ALL_DAY = "allDay",
        TIMEZONE = "eventTimezone", LOCATION = "eventLocation", DESCRIPTION = "description", CALENDAR_ID = "calendar_id",
        ORIGINAL_INSTANCE_TIME = "originalInstanceTime", STATUS = "eventStatus";
    /** Calendars.CAL_ACCESS_CONTRIBUTOR: the lowest access that may add and change events. Events.STATUS_CANCELED. */
    public static final int CONTRIBUTOR = 500, CANCELED = 2;
    private static final long HOUR = 3_600_000L;

    /**
     * What the editor holds. A timed event's start and end are local times in the phone's zone; an all-day event's are
     * midnights of its first and its last day (the last day included, as the card shows it: 5일~7일 is three days).
     */
    public record Draft(String title, boolean allDay, LocalDateTime start, LocalDateTime end, String place, String note, long calendar) {
        public Draft {
            title = title == null ? "" : title; place = place == null ? "" : place; note = note == null ? "" : note;
        }
        public Draft title(String value) { return new Draft(value, allDay, start, end, place, note, calendar); }
        public Draft place(String value) { return new Draft(title, allDay, start, end, value, note, calendar); }
        public Draft note(String value) { return new Draft(title, allDay, start, end, place, value, calendar); }
        public Draft calendar(long value) { return new Draft(title, allDay, start, end, place, note, value); }
        Draft times(LocalDateTime from, LocalDateTime to) { return new Draft(title, allDay, from, to, place, note, calendar); }
        /** The draft of an event as the provider gives it (an instance's begin and end; all-day as UTC midnights, end exclusive). */
        public static Draft of(String title, long begin, long end, boolean allDay, String place, String note, long calendar, ZoneId zone) {
            return read(title, begin, end, allDay, place, note, calendar, zone);
        }
    }
    /** A change the editor asked for: the draft after it, and a line when it was refused (the draft then as it was). */
    public record Change(Draft draft, String line) {
        public boolean refused() { return !line.isEmpty(); }
    }

    /** A new event on day: at the next round hour on today, at 9:00 on another day; one hour long. */
    public static Draft fresh(LocalDate day, LocalDateTime now, long calendar) {
        LocalDateTime start = day.equals(now.toLocalDate()) ? now.truncatedTo(ChronoUnit.HOURS).plusHours(1) : day.atTime(9, 0);
        return new Draft("", false, start, start.plusHours(1), "", "", calendar);
    }
    /** The start moved: the end moves with it, the length kept. */
    public static Change start(Draft d, LocalDateTime start) {
        if (d.allDay()) start = start.toLocalDate().atStartOfDay();
        Duration length = Duration.between(d.start(), d.end());
        return new Change(d.times(start, start.plus(length)), "");
    }
    public static Change startDate(Draft d, LocalDate date) { return start(d, date.atTime(d.start().toLocalTime())); }
    public static Change startTime(Draft d, LocalTime time) { return start(d, d.start().toLocalDate().atTime(time)); }
    /** The end set: refused with a line when it would not come after the start (on the start's day or later, all day). */
    public static Change end(Draft d, LocalDateTime end) {
        if (d.allDay()) {
            end = end.toLocalDate().atStartOfDay();
            if (end.isBefore(d.start())) return new Change(d, "끝나는 날은 시작하는 날보다 앞설 수 없어요.");
        } else if (!end.isAfter(d.start())) return new Change(d, "끝나는 시각은 시작보다 뒤여야 해요.");
        return new Change(d.times(d.start(), end), "");
    }
    public static Change endDate(Draft d, LocalDate date) { return end(d, date.atTime(d.end().toLocalTime())); }
    public static Change endTime(Draft d, LocalTime time) { return end(d, d.end().toLocalDate().atTime(time)); }
    /**
     * 하루 종일 on: the days the event touches (a timed event ending at midnight does not touch that day); off: 9:00 to 10:00
     * on its first day (an all-day event has no times to keep).
     */
    public static Draft allDay(Draft d, boolean on) {
        if (on == d.allDay()) return d;
        if (on) {
            LocalDate first = d.start().toLocalDate();
            LocalDate last = d.end().toLocalDate();
            if (d.end().toLocalTime().equals(LocalTime.MIDNIGHT) && last.isAfter(first)) last = last.minusDays(1);
            return new Draft(d.title(), true, first.atStartOfDay(), last.atStartOfDay(), d.place(), d.note(), d.calendar());
        }
        LocalDateTime start = d.start().toLocalDate().atTime(9, 0);
        return new Draft(d.title(), false, start, start.plusHours(1), d.place(), d.note(), d.calendar());
    }

    static Draft read(String title, long begin, long end, boolean allDay, String place, String note, long calendar, ZoneId zone) {
        if (allDay) {
            LocalDate first = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate();
            LocalDate last = Instant.ofEpochMilli(Math.max(begin, end - 1)).atZone(ZoneOffset.UTC).toLocalDate();
            if (last.isBefore(first)) last = first;
            return new Draft(title, true, first.atStartOfDay(), last.atStartOfDay(), place, note, calendar);
        }
        // A point in time (end = start) stays one: a save that did not touch the times keeps it so.
        LocalDateTime from = LocalDateTime.ofInstant(Instant.ofEpochMilli(begin), zone), to = LocalDateTime.ofInstant(Instant.ofEpochMilli(Math.max(begin, end)), zone);
        return new Draft(title, false, from, to, place, note, calendar);
    }
    /** DTSTART: an all-day event's first day at UTC midnight, a timed one's start in zone. */
    public static long startMillis(Draft d, ZoneId zone) {
        return d.allDay() ? d.start().toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() : d.start().atZone(zone).toInstant().toEpochMilli();
    }
    /** DTEND: the day after an all-day event's last day at UTC midnight (exclusive), a timed one's end in zone. */
    public static long endMillis(Draft d, ZoneId zone) {
        return d.allDay() ? d.end().toLocalDate().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() : d.end().atZone(zone).toInstant().toEpochMilli();
    }
    /** EVENT_TIMEZONE: UTC for all day (the provider requires it), the phone's zone otherwise. */
    public static String timezone(Draft d, ZoneId zone) { return d.allDay() ? "UTC" : zone.getId(); }
    /** The editor's fields as the provider's values (no calendar, no reminders: those it has stay as they are). */
    public static Map<String, Object> values(Draft d, ZoneId zone) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put(TITLE, d.title().strip()); v.put(DTSTART, startMillis(d, zone)); v.put(DTEND, endMillis(d, zone));
        v.put(ALL_DAY, d.allDay() ? 1 : 0); v.put(TIMEZONE, timezone(d, zone));
        v.put(LOCATION, d.place().strip()); v.put(DESCRIPTION, d.note().strip());
        return v;
    }

    /** A calendar new events may go to and events in it may be changed: contributor access or more. */
    public static boolean writable(int access) { return access >= CONTRIBUTOR; }

    /**
     * What the card knows of a stored event besides its fields: its calendar's access and owner, the organizer and whether
     * guests may change it, its repeat (RRULE, RDATE), and, for one changed instance of a series (an exception row), its
     * series' id, start and whether that is all day. attendees counts its guests (the organizer included); exceptions the rows
     * of its series that change or cancel one instance (an opened exception is one of them).
     */
    public record Stored(long id, long calendar, String calendarName, int access, String owner, String organizer, boolean guestsCanModify,
                         String rrule, String rdate, long originalId, long seriesStart, boolean seriesAllDay, int attendees, boolean holiday, int exceptions) {
        public Stored {
            calendarName = calendarName == null ? "" : calendarName; owner = owner == null ? "" : owner; organizer = organizer == null ? "" : organizer;
            rrule = rrule == null ? "" : rrule; rdate = rdate == null ? "" : rdate;
            exceptions = Math.max(exceptions, originalId > 0 && rrule.isBlank() && rdate.isBlank() ? 1 : 0);
        }
        /** A stored event whose series has no changed instances known. */
        public Stored(long id, long calendar, String calendarName, int access, String owner, String organizer, boolean guestsCanModify,
                      String rrule, String rdate, long originalId, long seriesStart, boolean seriesAllDay, int attendees, boolean holiday) {
            this(id, calendar, calendarName, access, owner, organizer, guestsCanModify, rrule, rdate, originalId, seriesStart, seriesAllDay, attendees, holiday, 0);
        }
        /** A series' own row (the rule is here). */
        public boolean series() { return !rrule.isBlank() || !rdate.isBlank(); }
        /** One changed instance of a series, a row of its own. */
        public boolean exception() { return originalId > 0 && !series(); }
        public boolean repeats() { return series() || exception(); }
        /** The row that holds the rule. */
        public long seriesId() { return exception() ? originalId : id; }
    }
    /**
     * Why the card only shows this event (empty when it may change it): a holiday calendar's day, a calendar it may only read,
     * or an invitation whose organizer is someone else and lets no guest change it.
     */
    public static String readOnly(Stored s) {
        if (s.holiday()) return "공휴일 캘린더의 날이라 여기서 고칠 수 없어요.";
        if (!writable(s.access())) return "‘" + (s.calendarName().isBlank() ? "이" : s.calendarName()) + "’ 캘린더는 읽기만 할 수 있어요.";
        if (!s.organizer().isBlank() && !s.owner().isBlank() && !s.organizer().equalsIgnoreCase(s.owner()) && !s.guestsCanModify())
            return "초대받은 일정이라 주최자(" + s.organizer() + ")만 고칠 수 있어요.";
        return "";
    }

    /** Which of a repeating event a save or a delete is for. */
    public enum Scope { ONE, ALL }
    /** INSERT a new row; UPDATE or DELETE row id; EXCEPTION: a row for one instance of series id; MOVE: id copied (with its reminders) into another calendar, then deleted. */
    public enum Kind { INSERT, UPDATE, EXCEPTION, DELETE, MOVE }
    /** One write to the provider; a null value clears the column. */
    public record Write(Kind kind, long id, Map<String, Object> values) {}
    /** The writes for a save or a delete, or the line saying why not here. */
    public record Plan(List<Write> writes, String refused) {
        public boolean ok() { return refused.isEmpty(); }
        static Plan of(Write... w) { return new Plan(List.of(w), ""); }
        static Plan no(String why) { return new Plan(List.of(), why); }
    }

    /** An end not after the start (an all-day event may end on its first day). */
    static boolean backwards(Draft d) { return d.allDay() ? d.end().isBefore(d.start()) : !d.end().isAfter(d.start()); }
    /** The same, but a point in time (end = start) saved as it was opened, its times not touched, is kept. */
    static boolean backwards(Draft before, Draft after) {
        if (!after.allDay() && after.end().equals(after.start()) && before != null && !before.allDay() && before.start().equals(after.start()) && before.end().equals(after.end())) return false;
        return backwards(after);
    }
    /** Whether a save moves the times of day, the length or 하루 종일 (what a series' changed instances are pinned to). */
    static boolean retimed(Draft before, Draft after) {
        if (before.allDay() != after.allDay()) return true;
        if (!before.start().toLocalTime().equals(after.start().toLocalTime())) return true;
        return !Duration.between(before.start(), before.end()).equals(Duration.between(after.start(), after.end()));
    }
    /** A new event into calendar. */
    public static Plan create(Draft d, ZoneId zone) {
        if (d.calendar() <= 0) return Plan.no("일정을 넣을 캘린더가 없어요. 휴대폰 캘린더 앱에서 구글 계정 동기화를 확인해 주세요.");
        if (backwards(d)) return Plan.no("끝나는 시각은 시작보다 뒤여야 해요.");
        Map<String, Object> v = values(d, zone); v.put(CALENDAR_ID, d.calendar());
        return Plan.of(new Write(Kind.INSERT, 0, v));
    }
    /**
     * A stored event saved: before is the instance as it was opened (instanceBegin its begin), after the editor's draft. A single
     * event is updated by its id (moved by copy when its calendar changed, never with guests); a repeating one as scope says:
     * ONE writes an exception for this instance (or updates the exception row it already is), ALL updates the series row with its
     * rule kept, its first day kept and the new time of day and length (an exception opened is changed too). A whole series
     * moved to other days, or into another calendar, or retimed while some of its instances were changed or cancelled on their
     * own, is refused with a line (the calendar app does that).
     */
    public static Plan save(Stored s, Draft before, Draft after, long instanceBegin, Scope scope, ZoneId zone) {
        String ro = readOnly(s);
        if (!ro.isEmpty()) return Plan.no(ro);
        if (backwards(before, after)) return Plan.no("끝나는 시각은 시작보다 뒤여야 해요.");
        boolean moved = after.calendar() > 0 && after.calendar() != s.calendar();
        Map<String, Object> v = values(after, zone);
        if (!s.repeats()) {
            if (!moved) return Plan.of(new Write(Kind.UPDATE, s.id(), v));
            if (s.attendees() > 1) return Plan.no("참석자가 있는 일정은 다른 캘린더로 옮기면 초대가 끊겨요. 캘린더 앱에서 옮겨 주세요.");
            v.put(CALENDAR_ID, after.calendar());
            return Plan.of(new Write(Kind.MOVE, s.id(), v));
        }
        if (moved) return Plan.no("반복 일정은 여기서 다른 캘린더로 옮기지 못해요. 캘린더 앱에서 옮겨 주세요.");
        if (scope == Scope.ONE) {
            if (s.exception()) return Plan.of(new Write(Kind.UPDATE, s.id(), v));
            v.put(ORIGINAL_INSTANCE_TIME, instanceBegin);
            return Plan.of(new Write(Kind.EXCEPTION, s.id(), v));
        }
        if (!after.start().toLocalDate().equals(before.start().toLocalDate()))
            return Plan.no("반복 일정 전체의 날짜는 여기서 못 바꿔요. ‘이 일정만’으로 저장하거나 캘린더 앱에서 바꿔 주세요.");
        // Its changed or cancelled instances are tied to the old time of day: moved here, a cancelled one would come back and a
        // changed one show twice. The calendar app moves them together.
        if (s.exceptions() > 0 && retimed(before, after))
            return Plan.no("따로 바꾸거나 지운 날이 있는 반복 일정이라 전체 시각은 여기서 못 바꿔요. ‘이 일정만’으로 저장하거나 캘린더 앱에서 바꿔 주세요.");
        List<Write> writes = new ArrayList<>();
        // Times untouched: only the words go to the series (an exception opened has its own time of day, not the series').
        writes.add(new Write(Kind.UPDATE, s.seriesId(), retimed(before, after) ? series(s, after, zone) : words(after)));
        if (s.exception()) writes.add(new Write(Kind.UPDATE, s.id(), v));
        return new Plan(writes, "");
    }
    /**
     * The series row's values for "모든 반복 일정": its first day (as stored: a UTC date for an all-day series, the zone's date
     * otherwise) at the new time of day, its length as DURATION (a repeating row has no DTEND), its rule not touched.
     */
    static Map<String, Object> series(Stored s, Draft after, ZoneId zone) {
        LocalDate first = Instant.ofEpochMilli(s.seriesStart()).atZone(s.seriesAllDay() ? ZoneOffset.UTC : zone).toLocalDate();
        Map<String, Object> v = new LinkedHashMap<>();
        v.put(TITLE, after.title().strip()); v.put(LOCATION, after.place().strip()); v.put(DESCRIPTION, after.note().strip());
        if (after.allDay()) {
            long days = ChronoUnit.DAYS.between(after.start().toLocalDate(), after.end().toLocalDate()) + 1;
            v.put(DTSTART, first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()); v.put(DURATION, "P" + days + "D");
        } else {
            long seconds = Duration.between(after.start(), after.end()).getSeconds();
            v.put(DTSTART, first.atTime(after.start().toLocalTime()).atZone(zone).toInstant().toEpochMilli()); v.put(DURATION, "P" + seconds + "S");
        }
        v.put(DTEND, null); v.put(ALL_DAY, after.allDay() ? 1 : 0); v.put(TIMEZONE, timezone(after, zone));
        return v;
    }
    /** The title, place and memo alone. */
    static Map<String, Object> words(Draft after) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put(TITLE, after.title().strip()); v.put(LOCATION, after.place().strip()); v.put(DESCRIPTION, after.note().strip());
        return v;
    }
    /** A stored event deleted: a single one by its id; one instance of a series as a cancelled exception; ALL the series row. */
    public static Plan delete(Stored s, long instanceBegin, Scope scope) {
        String ro = readOnly(s);
        if (!ro.isEmpty()) return Plan.no(ro);
        if (!s.repeats()) return Plan.of(new Write(Kind.DELETE, s.id(), Map.of()));
        if (scope == Scope.ALL) return Plan.of(new Write(Kind.DELETE, s.seriesId(), Map.of()));
        Map<String, Object> v = new LinkedHashMap<>(); v.put(STATUS, CANCELED);
        if (s.exception()) return Plan.of(new Write(Kind.UPDATE, s.id(), v));
        v.put(ORIGINAL_INSTANCE_TIME, instanceBegin);
        return Plan.of(new Write(Kind.EXCEPTION, s.id(), v));
    }
}
