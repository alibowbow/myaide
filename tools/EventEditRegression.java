package dev.jun.gyeot.core;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * The home month card's editor (core/EventEdit; 준: "새로 앱창 안 띄우고 일정 수정 바로 할 수 있게 해줘"): a new event's start
 * and length, a moved start keeping the length, an end before the start refused, all-day as UTC midnights with an exclusive
 * end, the calendars it may write, why an event is only shown (holiday calendar, read-only calendar, someone else's
 * invitation), and what a save or a delete writes: by id for a single event, an exception for "이 일정만", the series row with
 * its rule and first day kept for "모든 반복 일정", a move as one checked copy, never one with guests. Run by tools/build.py.
 */
final class EventEditRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static long at(LocalDateTime t) { return t.atZone(SEOUL).toInstant().toEpochMilli(); }
    static long utc(LocalDate d) { return d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(); }

    public static void main(String[] args) {
        fresh();
        moving();
        allDay();
        values();
        readOnly();
        single();
        repeating();
        deleting();
        review();
        System.out.println("Event edit checks: " + checked + " ok");
    }

    static void fresh() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 14, 20);
        EventEdit.Draft today = EventEdit.fresh(now.toLocalDate(), now, 7);
        same(LocalDateTime.of(2026, 12, 2, 15, 0), today.start(), "today: the next round hour");
        same(LocalDateTime.of(2026, 12, 2, 16, 0), today.end(), "one hour long");
        same(7L, today.calendar(), "into the calendar given");
        EventEdit.Draft other = EventEdit.fresh(LocalDate.of(2026, 12, 9), now, 7);
        same(LocalDateTime.of(2026, 12, 9, 9, 0), other.start(), "another day: 9:00");
        same(LocalDateTime.of(2026, 12, 9, 10, 0), other.end(), "another day: to 10:00");
        check(!other.allDay(), "timed");
    }

    static void moving() {
        EventEdit.Draft d = new EventEdit.Draft("치과", false, LocalDateTime.of(2026, 12, 3, 10, 0), LocalDateTime.of(2026, 12, 3, 11, 30), "", "", 1);
        EventEdit.Draft later = EventEdit.startTime(d, LocalTime.of(15, 0)).draft();
        same(LocalDateTime.of(2026, 12, 3, 16, 30), later.end(), "the end follows the start, 90 minutes kept");
        EventEdit.Draft moved = EventEdit.startDate(d, LocalDate.of(2026, 12, 10)).draft();
        same(LocalDateTime.of(2026, 12, 10, 10, 0), moved.start(), "a new date keeps the time");
        same(LocalDateTime.of(2026, 12, 10, 11, 30), moved.end(), "and the end comes along");
        EventEdit.Change back = EventEdit.endTime(d, LocalTime.of(9, 0));
        check(back.refused(), "an end before the start is refused");
        same(d, back.draft(), "the draft stays as it was");
        check(!back.line().isBlank(), "with a line");
        check(EventEdit.endTime(d, LocalTime.of(10, 0)).refused(), "an end at the start is refused too");
        same(LocalDateTime.of(2026, 12, 3, 12, 0), EventEdit.endTime(d, LocalTime.of(12, 0)).draft().end(), "a later end is taken");
        same(LocalDateTime.of(2026, 12, 4, 11, 30), EventEdit.endDate(d, LocalDate.of(2026, 12, 4)).draft().end(), "the end's date moves on its own");
        check(EventEdit.endDate(d, LocalDate.of(2026, 12, 2)).refused(), "an end date before the start is refused");
    }

    static void allDay() {
        EventEdit.Draft timed = new EventEdit.Draft("여행", false, LocalDateTime.of(2026, 12, 5, 10, 0), LocalDateTime.of(2026, 12, 7, 18, 0), "", "", 1);
        EventEdit.Draft days = EventEdit.allDay(timed, true);
        check(days.allDay(), "on");
        same(LocalDateTime.of(2026, 12, 5, 0, 0), days.start(), "its first day");
        same(LocalDateTime.of(2026, 12, 7, 0, 0), days.end(), "its last day, included");
        EventEdit.Draft midnight = new EventEdit.Draft("밤", false, LocalDateTime.of(2026, 12, 5, 22, 0), LocalDateTime.of(2026, 12, 6, 0, 0), "", "", 1);
        same(LocalDateTime.of(2026, 12, 5, 0, 0), EventEdit.allDay(midnight, true).end(), "ending at midnight does not touch the next day");
        EventEdit.Draft again = EventEdit.allDay(days, false);
        check(!again.allDay(), "off");
        same(LocalDateTime.of(2026, 12, 5, 9, 0), again.start(), "9:00 on its first day");
        same(LocalDateTime.of(2026, 12, 5, 10, 0), again.end(), "one hour");
        check(!EventEdit.endDate(days, LocalDate.of(2026, 12, 5)).refused(), "an all-day event may end on its first day");
        same(LocalDateTime.of(2026, 12, 12, 0, 0), EventEdit.startDate(days, LocalDate.of(2026, 12, 10)).draft().end(), "three days kept when moved");
    }

    static void values() {
        EventEdit.Draft days = new EventEdit.Draft(" 제주 여행 ", true, LocalDateTime.of(2026, 11, 5, 0, 0), LocalDateTime.of(2026, 11, 7, 0, 0), " 제주 ", "", 3);
        Map<String, Object> v = EventEdit.values(days, SEOUL);
        same(utc(LocalDate.of(2026, 11, 5)), v.get(EventEdit.DTSTART), "all day starts at a UTC midnight");
        same(utc(LocalDate.of(2026, 11, 8)), v.get(EventEdit.DTEND), "and ends at the UTC midnight after its last day (exclusive)");
        same("UTC", v.get(EventEdit.TIMEZONE), "in UTC");
        same(1, v.get(EventEdit.ALL_DAY), "all day");
        same("제주 여행", v.get(EventEdit.TITLE), "the title trimmed");
        same("제주", v.get(EventEdit.LOCATION), "the place trimmed");
        check(!v.containsKey(EventEdit.CALENDAR_ID), "an update does not touch its calendar");
        EventEdit.Draft back = EventEdit.Draft.of("제주 여행", utc(LocalDate.of(2026, 11, 5)), utc(LocalDate.of(2026, 11, 8)), true, "", "", 3, SEOUL);
        same(LocalDateTime.of(2026, 11, 7, 0, 0), back.end(), "read back: the exclusive end is its last day");
        EventEdit.Draft timed = new EventEdit.Draft("점심", false, LocalDateTime.of(2026, 11, 29, 12, 0), LocalDateTime.of(2026, 11, 29, 14, 0), "", "", 3);
        Map<String, Object> t = EventEdit.values(timed, SEOUL);
        same(at(LocalDateTime.of(2026, 11, 29, 12, 0)), t.get(EventEdit.DTSTART), "timed in the phone's zone");
        same("Asia/Seoul", t.get(EventEdit.TIMEZONE), "the phone's zone");
        same(0, t.get(EventEdit.ALL_DAY), "not all day");
        same(timed, EventEdit.Draft.of("점심", at(timed.start()), at(timed.end()), false, "", "", 3, SEOUL), "read back the same");
        check(EventEdit.writable(500) && EventEdit.writable(700) && !EventEdit.writable(200) && !EventEdit.writable(100), "contributor and up write");
        check(!EventEdit.create(timed.calendar(0), SEOUL).ok(), "no calendar: refused with a line");
        EventEdit.Plan made = EventEdit.create(timed, SEOUL);
        same(EventEdit.Kind.INSERT, made.writes().get(0).kind(), "a new event is inserted");
        same(3L, made.writes().get(0).values().get(EventEdit.CALENDAR_ID), "into its calendar");
        check(!made.writes().get(0).values().containsKey("hasAlarm") && made.writes().size() == 1, "no reminders invented");
    }

    static EventEdit.Stored mine(long id) { return new EventEdit.Stored(id, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "", "", 0, 0, false, 0, false); }

    static void readOnly() {
        same("", EventEdit.readOnly(mine(1)), "the owner's own event can be changed");
        EventEdit.Stored holiday = new EventEdit.Stored(2, 9, "대한민국의 휴일", 200, "ko.south_korea#holiday@group.v.calendar.google.com", "", false, "", "", 0, 0, false, 0, true);
        check(EventEdit.readOnly(holiday).contains("공휴일"), "a holiday calendar: " + EventEdit.readOnly(holiday));
        EventEdit.Stored shared = new EventEdit.Stored(3, 5, "팀 일정", 200, "team@group.calendar.google.com", "team@group.calendar.google.com", false, "", "", 0, 0, false, 0, false);
        check(EventEdit.readOnly(shared).contains("읽기만"), "a calendar it may only read: " + EventEdit.readOnly(shared));
        EventEdit.Stored invited = new EventEdit.Stored(4, 3, "내 캘린더", 700, "jun@example.com", "boss@example.com", false, "", "", 0, 0, false, 3, false);
        check(EventEdit.readOnly(invited).contains("초대"), "someone else's invitation: " + EventEdit.readOnly(invited));
        EventEdit.Stored open = new EventEdit.Stored(5, 3, "내 캘린더", 700, "jun@example.com", "boss@example.com", true, "", "", 0, 0, false, 3, false);
        same("", EventEdit.readOnly(open), "an invitation that lets guests change it");
        EventEdit.Draft d = new EventEdit.Draft("회의", false, LocalDateTime.of(2026, 12, 3, 10, 0), LocalDateTime.of(2026, 12, 3, 11, 0), "", "", 3);
        check(!EventEdit.save(invited, d, d, at(d.start()), EventEdit.Scope.ONE, SEOUL).ok(), "a read-only event is never saved");
        check(!EventEdit.delete(holiday, 0, EventEdit.Scope.ONE).ok(), "nor deleted");
    }

    static void single() {
        EventEdit.Draft before = new EventEdit.Draft("치과", false, LocalDateTime.of(2026, 11, 12, 10, 0), LocalDateTime.of(2026, 11, 12, 11, 0), "", "", 3);
        EventEdit.Draft after = before.title("치과 검진").place("역삼");
        EventEdit.Plan p = EventEdit.save(mine(7), before, after, at(before.start()), EventEdit.Scope.ONE, SEOUL);
        check(p.ok(), "saved");
        same(1, p.writes().size(), "one write");
        same(EventEdit.Kind.UPDATE, p.writes().get(0).kind(), "an update, not a new event");
        same(7L, p.writes().get(0).id(), "by its id");
        same("치과 검진", p.writes().get(0).values().get(EventEdit.TITLE), "its new title");
        EventEdit.Plan moved = EventEdit.save(mine(7), before, after.calendar(4), at(before.start()), EventEdit.Scope.ONE, SEOUL);
        same(EventEdit.Kind.MOVE, moved.writes().get(0).kind(), "another calendar: moved");
        same(4L, moved.writes().get(0).values().get(EventEdit.CALENDAR_ID), "into it");
        EventEdit.Stored meeting = new EventEdit.Stored(8, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "", "", 0, 0, false, 4, false);
        check(!EventEdit.save(meeting, before, after.calendar(4), at(before.start()), EventEdit.Scope.ONE, SEOUL).ok(), "never a move with guests");
        check(EventEdit.save(meeting, before, after, at(before.start()), EventEdit.Scope.ONE, SEOUL).ok(), "but saved in its calendar");
    }

    static void repeating() {
        // 매주 수요일 07:00–08:00 운동, from 2026-11-04; the instance of 2026-12-02 opened.
        long seriesStart = at(LocalDateTime.of(2026, 11, 4, 7, 0));
        EventEdit.Stored series = new EventEdit.Stored(20, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "FREQ=WEEKLY;BYDAY=WE", "", 0, seriesStart, false, 0, false);
        check(series.repeats(), "a rule repeats");
        EventEdit.Draft before = new EventEdit.Draft("운동", false, LocalDateTime.of(2026, 12, 2, 7, 0), LocalDateTime.of(2026, 12, 2, 8, 0), "", "", 3);
        long instance = at(before.start());
        EventEdit.Draft after = EventEdit.startTime(before, LocalTime.of(6, 30)).draft().title("아침 운동");
        EventEdit.Plan one = EventEdit.save(series, before, after, instance, EventEdit.Scope.ONE, SEOUL);
        same(EventEdit.Kind.EXCEPTION, one.writes().get(0).kind(), "이 일정만: an exception");
        same(20L, one.writes().get(0).id(), "of the series");
        same(instance, one.writes().get(0).values().get(EventEdit.ORIGINAL_INSTANCE_TIME), "for this instance's original time");
        same(at(LocalDateTime.of(2026, 12, 2, 6, 30)), one.writes().get(0).values().get(EventEdit.DTSTART), "at its new time");
        EventEdit.Plan all = EventEdit.save(series, before, after, instance, EventEdit.Scope.ALL, SEOUL);
        same(EventEdit.Kind.UPDATE, all.writes().get(0).kind(), "모든 반복 일정: the series row updated");
        Map<String, Object> v = all.writes().get(0).values();
        same(at(LocalDateTime.of(2026, 11, 4, 6, 30)), v.get(EventEdit.DTSTART), "its first day kept, the new time of day");
        same("P3600S", v.get(EventEdit.DURATION), "its length as DURATION");
        check(v.containsKey(EventEdit.DTEND) && v.get(EventEdit.DTEND) == null, "no DTEND on a repeating row");
        check(!v.containsKey("rrule"), "the rule untouched");
        same("아침 운동", v.get(EventEdit.TITLE), "the new title");
        EventEdit.Draft otherDay = EventEdit.startDate(before, LocalDate.of(2026, 12, 3)).draft();
        check(!EventEdit.save(series, before, otherDay, instance, EventEdit.Scope.ALL, SEOUL).ok(), "the whole series on other days: refused here");
        check(EventEdit.save(series, before, otherDay, instance, EventEdit.Scope.ONE, SEOUL).ok(), "but this one may move");
        check(!EventEdit.save(series, before, after.calendar(4), instance, EventEdit.Scope.ONE, SEOUL).ok(), "a repeating event is not moved to another calendar here");
        // An all-day series.
        EventEdit.Stored birthdays = new EventEdit.Stored(30, 3, "내 캘린더", 700, "jun@example.com", "", false, "FREQ=YEARLY", "", 0, utc(LocalDate.of(2020, 3, 14)), true, 0, false);
        EventEdit.Draft b = new EventEdit.Draft("생일", true, LocalDateTime.of(2027, 3, 14, 0, 0), LocalDateTime.of(2027, 3, 14, 0, 0), "", "", 3);
        Map<String, Object> bv = EventEdit.save(birthdays, b, EventEdit.endDate(b, LocalDate.of(2027, 3, 15)).draft().title("엄마 생일"), utc(LocalDate.of(2027, 3, 14)), EventEdit.Scope.ALL, SEOUL).writes().get(0).values();
        same(utc(LocalDate.of(2020, 3, 14)), bv.get(EventEdit.DTSTART), "an all-day series keeps its first day at UTC midnight");
        same("P2D", bv.get(EventEdit.DURATION), "two days now");
        same("UTC", bv.get(EventEdit.TIMEZONE), "in UTC");
        // An instance already changed once (its own row, with the series as original).
        EventEdit.Stored changed = new EventEdit.Stored(21, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "", "", 20, seriesStart, false, 0, false);
        check(changed.repeats() && changed.exception(), "an exception repeats");
        EventEdit.Plan again = EventEdit.save(changed, before, after, instance, EventEdit.Scope.ONE, SEOUL);
        same(EventEdit.Kind.UPDATE, again.writes().get(0).kind(), "이 일정만 on an exception: updated by its own id");
        same(21L, again.writes().get(0).id(), "its id");
        EventEdit.Plan both = EventEdit.save(changed, before, before.title("아침 운동"), instance, EventEdit.Scope.ALL, SEOUL);
        same(2, both.writes().size(), "모든 반복 일정 from an exception: the series and this one");
        same(20L, both.writes().get(0).id(), "the series row first");
        check(!both.writes().get(0).values().containsKey(EventEdit.DTSTART) && !both.writes().get(0).values().containsKey(EventEdit.DURATION),
            "only its words: the changed instance's time of day is not written onto the series");
        same("아침 운동", both.writes().get(0).values().get(EventEdit.TITLE), "the new title for all");
        same(21L, both.writes().get(1).id(), "then the one opened");
    }

    /** What the review found: a series' changed instances, a point-in-time event. */
    static void review() {
        long seriesStart = at(LocalDateTime.of(2026, 11, 4, 10, 0)), instance = at(LocalDateTime.of(2026, 12, 2, 10, 0));
        EventEdit.Draft before = new EventEdit.Draft("주간 회의", false, LocalDateTime.of(2026, 12, 2, 10, 0), LocalDateTime.of(2026, 12, 2, 11, 0), "", "", 3);
        // A weekly 10:00 series with one week cancelled and one moved: retimed as a whole here, the cancelled week would come
        // back at 11:00 and the moved one show twice (their originalInstanceTime still says 10:00).
        EventEdit.Stored withChanges = new EventEdit.Stored(20, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "FREQ=WEEKLY", "", 0, seriesStart, false, 0, false, 2);
        same(2, withChanges.exceptions(), "its changed instances counted");
        EventEdit.Draft eleven = EventEdit.startTime(before, LocalTime.of(11, 0)).draft();
        EventEdit.Plan retime = EventEdit.save(withChanges, before, eleven, instance, EventEdit.Scope.ALL, SEOUL);
        check(!retime.ok(), "all of a series with changed instances is not retimed here");
        check(retime.refused().contains("이 일정만"), "the line points to 이 일정만 or the calendar app: " + retime.refused());
        check(!EventEdit.save(withChanges, before, before.title("회의").place("3층"), instance, EventEdit.Scope.ALL, SEOUL).writes().isEmpty(), "a title or place for all of them is still fine");
        EventEdit.Draft longer = EventEdit.endTime(before, LocalTime.of(11, 30)).draft();
        check(!EventEdit.save(withChanges, before, longer, instance, EventEdit.Scope.ALL, SEOUL).ok(), "nor a new length");
        check(!EventEdit.save(withChanges, before, EventEdit.allDay(before, true), instance, EventEdit.Scope.ALL, SEOUL).ok(), "nor all day");
        check(EventEdit.save(withChanges, before, eleven, instance, EventEdit.Scope.ONE, SEOUL).ok(), "this one alone may move");
        EventEdit.Stored clean = new EventEdit.Stored(20, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "FREQ=WEEKLY", "", 0, seriesStart, false, 0, false, 0);
        check(EventEdit.save(clean, before, eleven, instance, EventEdit.Scope.ALL, SEOUL).ok(), "a series with no changed instances is retimed");
        EventEdit.Stored opened = new EventEdit.Stored(21, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "", "", 20, seriesStart, false, 0, false, 0);
        same(1, opened.exceptions(), "an exception opened is one of its series' changed instances");
        check(!EventEdit.save(opened, before, eleven, instance, EventEdit.Scope.ALL, SEOUL).ok(), "so all of them is not retimed from it");

        // A point in time (end = start): read as one, saved with only its title changed it stays one (it used to become an hour).
        long point = at(LocalDateTime.of(2026, 12, 3, 9, 0));
        EventEdit.Draft pin = EventEdit.Draft.of("약 먹기", point, point, false, "", "", 3, SEOUL);
        same(pin.start(), pin.end(), "read as a point in time");
        EventEdit.Plan kept = EventEdit.save(mine(50), pin, pin.title("비타민"), point, EventEdit.Scope.ONE, SEOUL);
        check(kept.ok(), "saved with its times untouched: " + kept.refused());
        same(point, kept.writes().get(0).values().get(EventEdit.DTEND), "its end still its start");
        EventEdit.Draft later = EventEdit.startTime(pin, LocalTime.of(10, 0)).draft();
        same(later.start(), later.end(), "moved, it stays a point");
        check(!EventEdit.create(pin, SEOUL).ok(), "a new event still needs an end after its start");
    }

    static void deleting() {
        same(EventEdit.Kind.DELETE, EventEdit.delete(mine(7), 0, EventEdit.Scope.ONE).writes().get(0).kind(), "a single event: deleted by id");
        same(7L, EventEdit.delete(mine(7), 0, EventEdit.Scope.ONE).writes().get(0).id(), "its id");
        long seriesStart = at(LocalDateTime.of(2026, 11, 4, 7, 0)), instance = at(LocalDateTime.of(2026, 12, 2, 7, 0));
        EventEdit.Stored series = new EventEdit.Stored(20, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "FREQ=WEEKLY", "", 0, seriesStart, false, 0, false);
        EventEdit.Write one = EventEdit.delete(series, instance, EventEdit.Scope.ONE).writes().get(0);
        same(EventEdit.Kind.EXCEPTION, one.kind(), "이 일정만: a cancelled exception, the series kept");
        same(EventEdit.CANCELED, one.values().get(EventEdit.STATUS), "cancelled");
        same(instance, one.values().get(EventEdit.ORIGINAL_INSTANCE_TIME), "this instance");
        EventEdit.Write all = EventEdit.delete(series, instance, EventEdit.Scope.ALL).writes().get(0);
        same(EventEdit.Kind.DELETE, all.kind(), "모든 반복 일정: the series deleted");
        same(20L, all.id(), "the series row");
        EventEdit.Stored changed = new EventEdit.Stored(21, 3, "내 캘린더", 700, "jun@example.com", "jun@example.com", false, "", "", 20, seriesStart, false, 0, false);
        same(20L, EventEdit.delete(changed, instance, EventEdit.Scope.ALL).writes().get(0).id(), "from an exception, all: its series");
        EventEdit.Write cancel = EventEdit.delete(changed, instance, EventEdit.Scope.ONE).writes().get(0);
        same(EventEdit.Kind.UPDATE, cancel.kind(), "from an exception, this one: the exception cancelled");
        same(21L, cancel.id(), "its own row");
    }
}
