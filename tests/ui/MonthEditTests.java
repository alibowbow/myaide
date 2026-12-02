package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Looper;
import android.provider.CalendarContract;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.EventEdit;
import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * The home month card, bigger on the Fold and editing in place (준, 2026-12-02: "홈화면 캘린더 나 폴드라서 태블릿 크기인데 캘린더
 * 팝업창 더 키워주고 새로 앱창 안 띄우고 일정 수정 바로 할 수 있게 해줘"): on the unfolded Fold two panes over most of the screen
 * with tall cells, on the phone one column as before; a tap on an event opens the editor in the card (no calendar app), a save
 * updates that event by its id, + inserts a new one into the main calendar, a delete asks once, a repeating event asks "이 일정만"
 * or "모든 반복 일정", a read-only one says why, and writing without the permission asks for it and goes on. The calendar is a fake
 * provider with the phone calendar's own URIs and columns.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MonthEditTests {
    static final ZoneId ZONE = ZoneId.systemDefault();
    static long at(int y, int m, int d, int h, int min) { return LocalDateTime.of(y, m, d, h, min).atZone(ZONE).toInstant().toEpochMilli(); }
    static long utc(int y, int m, int d) { return LocalDate.of(y, m, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(); }

    /** The phone's calendar provider, faked: calendars, events, their instances; every write is kept to look at. */
    public static final class Calendars extends ContentProvider {
        static final List<Map<String, Object>> calendars = new ArrayList<>(), instances = new ArrayList<>();
        static final Map<Long, Map<String, Object>> events = new LinkedHashMap<>();
        static final List<String> writes = new ArrayList<>();
        static final List<ContentValues> written = new ArrayList<>();
        static long next = 100;
        @Override public boolean onCreate() { return true; }
        static Cursor rows(String[] projection, List<Map<String, Object>> rows) {
            MatrixCursor c = new MatrixCursor(projection);
            for (Map<String, Object> r : rows) { Object[] row = new Object[projection.length]; for (int i = 0; i < projection.length; i++) row[i] = r.get(projection[i]); c.addRow(row); }
            return c;
        }
        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
            List<String> p = uri.getPathSegments();
            switch (p.get(0)) {
                case "instances": return rows(projection, instances);
                case "calendars":
                    if (p.size() == 1) return rows(projection, calendars);
                    for (Map<String, Object> c : calendars) if (String.valueOf(c.get(CalendarContract.Calendars._ID)).equals(p.get(1))) return rows(projection, List.of(c));
                    return rows(projection, List.of());
                case "events": {
                    Map<String, Object> e = events.get(Long.parseLong(p.get(1)));
                    return rows(projection, e == null ? List.of() : List.of(e));
                }
                case "attendees": {
                    long id = args != null && args.length > 0 ? Long.parseLong(args[0]) : -1;
                    Map<String, Object> e = events.get(id); int n = e == null ? 0 : (int) e.getOrDefault("_guests", 0);
                    List<Map<String, Object>> people = new ArrayList<>(); for (int i = 0; i < n; i++) people.add(Map.of(CalendarContract.Attendees._ID, (long) i));
                    return rows(projection, people);
                }
                default: return rows(projection, List.of());
            }
        }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues values) {
            writes.add("insert " + uri.getPath()); written.add(values);
            long id = next++;
            return Uri.parse("content://" + CalendarContract.AUTHORITY + "/events/" + id);
        }
        @Override public int delete(Uri uri, String selection, String[] args) {
            writes.add("delete " + uri.getPath());
            long id = Long.parseLong(uri.getLastPathSegment());
            instances.removeIf(i -> Long.valueOf(id).equals(i.get(CalendarContract.Instances.EVENT_ID)));
            return events.remove(id) == null ? 0 : 1;
        }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
            writes.add("update " + uri.getPath()); written.add(values);
            return events.containsKey(Long.parseLong(uri.getLastPathSegment())) ? 1 : 0;
        }
    }
    static Map<String, Object> calendar(long id, String name, int access, String owner, int primary, int color) {
        Map<String, Object> c = new HashMap<>();
        c.put(CalendarContract.Calendars._ID, id); c.put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, name); c.put(CalendarContract.Calendars.ACCOUNT_NAME, "jun@example.com");
        c.put(CalendarContract.Calendars.ACCOUNT_TYPE, "com.google"); c.put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, access); c.put(CalendarContract.Calendars.IS_PRIMARY, primary);
        c.put(CalendarContract.Calendars.VISIBLE, 1); c.put(CalendarContract.Calendars.OWNER_ACCOUNT, owner); c.put(CalendarContract.Calendars.CALENDAR_COLOR, color);
        return c;
    }
    static void event(long id, long calendar, String calendarName, String title, long begin, long end, boolean allDay, String rrule, String organizer, int guestsCanModify, int color, long... more) {
        Map<String, Object> e = new HashMap<>();
        e.put(CalendarContract.Events._ID, id); e.put(CalendarContract.Events.CALENDAR_ID, calendar); e.put(CalendarContract.Events.TITLE, title);
        e.put(CalendarContract.Events.DTSTART, begin); e.put(CalendarContract.Events.ALL_DAY, allDay ? 1 : 0); e.put(CalendarContract.Events.RRULE, rrule);
        e.put(CalendarContract.Events.ORGANIZER, organizer); e.put(CalendarContract.Events.GUESTS_CAN_MODIFY, guestsCanModify); e.put(CalendarContract.Events.DELETED, 0);
        e.put(CalendarContract.Events.EVENT_LOCATION, ""); e.put(CalendarContract.Events.DESCRIPTION, "");
        Calendars.events.put(id, e);
        List<Long> begins = new ArrayList<>(); begins.add(begin); for (long m : more) begins.add(m);
        for (long b : begins) {
            Map<String, Object> i = new HashMap<>();
            i.put(CalendarContract.Instances.EVENT_ID, id); i.put(CalendarContract.Instances.TITLE, title); i.put(CalendarContract.Instances.BEGIN, b); i.put(CalendarContract.Instances.END, b + (end - begin));
            i.put(CalendarContract.Instances.ALL_DAY, allDay ? 1 : 0); i.put(CalendarContract.Instances.DISPLAY_COLOR, color); i.put(CalendarContract.Instances.CALENDAR_DISPLAY_NAME, calendarName);
            i.put(CalendarContract.Instances.DESCRIPTION, ""); i.put(CalendarContract.Instances.STATUS, CalendarContract.Instances.STATUS_CONFIRMED);
            Calendars.instances.add(i);
        }
    }

    private Activity a;
    @Before public void setUp() {
        Calendars.calendars.clear(); Calendars.instances.clear(); Calendars.events.clear(); Calendars.writes.clear(); Calendars.written.clear(); Calendars.next = 100;
        Calendars.calendars.add(calendar(3, "내 캘린더", 700, "jun@example.com", 1, 0xff3f51b5));
        Calendars.calendars.add(calendar(4, "가족", 700, "family@group.calendar.google.com", 0, 0xffe67c73));
        Calendars.calendars.add(calendar(9, "대한민국의 휴일", 200, "ko.south_korea#holiday@group.v.calendar.google.com", 0, 0xff2e8b57));
        event(7, 3, "내 캘린더", "치과", at(2026, 11, 12, 10, 0), at(2026, 11, 12, 11, 0), false, null, "jun@example.com", 0, 0xff3f51b5);
        event(30, 3, "내 캘린더", "팀 회의", at(2026, 11, 12, 14, 0), at(2026, 11, 12, 15, 0), false, null, "boss@example.com", 0, 0xff039be5);
        event(20, 3, "내 캘린더", "운동", at(2026, 11, 4, 7, 0), at(2026, 11, 4, 8, 0), false, "FREQ=WEEKLY;BYDAY=WE", "jun@example.com", 0, 0xff33b679,
            at(2026, 11, 11, 7, 0), at(2026, 11, 18, 7, 0), at(2026, 11, 25, 7, 0));
        event(40, 4, "가족", "제주 여행", utc(2026, 11, 5), utc(2026, 11, 8), true, null, "", 0, 0xfff6bf26);
        event(41, 3, "내 캘린더", "LP 정리", at(2026, 11, 12, 16, 0), at(2026, 11, 12, 17, 0), false, null, "jun@example.com", 0, 0xff33b679);
        event(42, 3, "내 캘린더", "저녁", at(2026, 11, 12, 19, 0), at(2026, 11, 12, 20, 0), false, null, "jun@example.com", 0, 0xffe67c73);
        Robolectric.setupContentProvider(Calendars.class, CalendarContract.AUTHORITY);
        a = Robolectric.buildActivity(Activity.class).setup().get();
    }
    private void grant(String... permissions) { shadowOf(a.getApplication()).grantPermissions(permissions); }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private MonthCard open() {
        MonthCard card = new MonthCard(a, new Ui(a), Runnable::run);
        card.show(LocalDate.of(2026, 11, 29)); idle();
        return card;
    }
    /** The view under root described as words (its content description starts with them). */
    static View find(View root, String words) {
        if (root.getContentDescription() != null && root.getContentDescription().toString().startsWith(words) && root.isShown()) return root;
        if (root instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View f = find(g.getChildAt(i), words); if (f != null) return f; }
        return null;
    }
    static boolean shows(View root, String words) {
        if (root instanceof TextView t && t.isShown() && t.getText().toString().contains(words)) return true;
        if (root instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) if (shows(g.getChildAt(i), words)) return true;
        return false;
    }
    private View card(MonthCard card) { return card.shown.getWindow().getDecorView(); }
    /** A tap on day d of the month shown, where the grid draws it. */
    private void tapDay(MonthCard card, LocalDate d) {
        MonthCard.MonthView grid = (MonthCard.MonthView) card.grid();
        int i = (int) java.time.temporal.ChronoUnit.DAYS.between(MonthCard.firstCell(YearMonth.from(d)), d);
        grid.tap((i % 7 + .5f) * grid.getWidth() / 7f, (i / 7 + .5f) * grid.cellH()); idle();
    }
    private void click(MonthCard card, String words) { View v = find(card(card), words); assertNotNull("no ‘" + words + "’ in the card", v); v.performClick(); idle(); }
    private void noAppStarted() {
        assertNull("no calendar app window", shadowOf(a.getApplication()).getNextStartedActivity());
        assertNull("no calendar app window", shadowOf(a).getNextStartedActivity());
    }
    private void layOut(MonthCard card) {
        View root = card(card); WindowSize w = new WindowSize(card);
        root.measure(View.MeasureSpec.makeMeasureSpec(w.width, View.MeasureSpec.EXACTLY), w.height > 0 ? View.MeasureSpec.makeMeasureSpec(w.height, View.MeasureSpec.EXACTLY) : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight()); idle();
    }
    record WindowSize(int width, int height) { WindowSize(MonthCard c) { this(c.shown.getWindow().getAttributes().width, c.shown.getWindow().getAttributes().height); } }
    private void shot(MonthCard card, String name) throws Exception {
        layOut(card);
        View root = card(card);
        Bitmap b = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(0xff2a1450); root.draw(c);
        File dir = new File(System.getProperty("ui.output", "build/ui-verification"), "month-edit"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    private ContentValues lastWritten() { return Calendars.written.get(Calendars.written.size() - 1); }

    @Test public void theColumnNamesAreTheProvidersOwn() {
        assertEquals(CalendarContract.Events.TITLE, EventEdit.TITLE); assertEquals(CalendarContract.Events.DTSTART, EventEdit.DTSTART);
        assertEquals(CalendarContract.Events.DTEND, EventEdit.DTEND); assertEquals(CalendarContract.Events.DURATION, EventEdit.DURATION);
        assertEquals(CalendarContract.Events.ALL_DAY, EventEdit.ALL_DAY); assertEquals(CalendarContract.Events.EVENT_TIMEZONE, EventEdit.TIMEZONE);
        assertEquals(CalendarContract.Events.EVENT_LOCATION, EventEdit.LOCATION); assertEquals(CalendarContract.Events.DESCRIPTION, EventEdit.DESCRIPTION);
        assertEquals(CalendarContract.Events.CALENDAR_ID, EventEdit.CALENDAR_ID); assertEquals(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, EventEdit.ORIGINAL_INSTANCE_TIME);
        assertEquals(CalendarContract.Events.STATUS, EventEdit.STATUS); assertEquals(CalendarContract.Events.STATUS_CANCELED, EventEdit.CANCELED);
        assertEquals(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR, EventEdit.CONTRIBUTOR);
    }

    /** The phone: one column as before; an event tapped opens the editor in the card, saved by its id, no calendar app. */
    @Test public void onThePhoneAnEventIsEditedInTheCard() throws Exception {
        grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        MonthCard card = open();
        float d = a.getResources().getDisplayMetrics().density;
        assertFalse("one column on the phone", card.wide);
        int width = card.shown.getWindow().getAttributes().width;
        assertTrue("nearly the phone's width " + width / d, width >= 380 * d && width <= 500 * d);
        tapDay(card, LocalDate.of(2026, 11, 12));
        assertNotNull("the day's events listed", find(card(card), "오전 10:00 치과"));
        shot(card, "phone_month");
        View page = card(card); layOut(card);
        assertTrue("within 92% of the height " + page.getHeight() / d, page.getHeight() <= 891 * .92f * d + 1);

        click(card, "오전 10:00 치과");
        noAppStarted();
        assertNotNull("the editor, in the card", card.edit);
        EditText name = (EditText) find(card(card), "제목");
        assertEquals("치과", name.getText().toString());
        assertNotNull(find(card(card), "시작 날짜 11월 12일")); assertNotNull(find(card(card), "시작 시각 오전 10:00"));
        assertNotNull(find(card(card), "캘린더 내 캘린더"));
        assertNotNull("the calendar app kept as a link", find(card(card), "캘린더 앱에서 열기"));
        name.setText("치과 검진");
        shot(card, "phone_edit");
        click(card, "일정 저장");
        noAppStarted();
        assertEquals(List.of("update /events/7"), Calendars.writes);
        ContentValues v = lastWritten();
        assertEquals("치과 검진", v.getAsString(CalendarContract.Events.TITLE));
        assertEquals(Long.valueOf(at(2026, 11, 12, 10, 0)), v.getAsLong(CalendarContract.Events.DTSTART));
        assertEquals(Long.valueOf(at(2026, 11, 12, 11, 0)), v.getAsLong(CalendarContract.Events.DTEND));
        assertEquals(ZONE.getId(), v.getAsString(CalendarContract.Events.EVENT_TIMEZONE));
        assertFalse("the calendar is not touched", v.containsKey(CalendarContract.Events.CALENDAR_ID));
        assertNull("back to the day's list", card.edit);
        assertTrue(shows(card(card), "저장했어요"));
    }

    /** The unfolded Fold: two panes over most of the screen, tall cells; the editor in the right pane; + makes a new one there. */
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test public void onTheFoldTheCardIsLargeWithTwoPanes() throws Exception {
        grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        MonthCard card = open();
        float d = a.getResources().getDisplayMetrics().density;
        assertTrue("two panes on the Fold", card.wide);
        WindowSize w = new WindowSize(card);
        assertTrue("most of the Fold's width (before: 500dp) " + w.width / d, w.width >= 780 * d);
        assertTrue("most of its height " + w.height / d, w.height >= 600 * d && w.height <= 701 * .93f * d);
        tapDay(card, LocalDate.of(2026, 11, 12));
        layOut(card);
        MonthCard.MonthView grid = (MonthCard.MonthView) card.grid();
        assertTrue("the month on the left, the day beside it " + grid.getWidth() / d, grid.getWidth() < w.width * .7f && grid.getWidth() > w.width * .5f);
        assertTrue("cells grow with the height (before: 62dp) " + grid.cellH() / d, grid.cellH() >= 90 * d);
        int[] gridAt = new int[2], rowAt = new int[2]; grid.getLocationInWindow(gridAt);
        View row = find(card(card), "오전 10:00 치과"); row.getLocationInWindow(rowAt);
        assertTrue("the day's list beside the month, not under it", rowAt[0] > gridAt[0] + grid.getWidth() && rowAt[1] < gridAt[1] + grid.getHeight() / 2);
        shot(card, "fold_month");

        click(card, "오전 10:00 치과");
        noAppStarted();
        assertNotNull(card.edit); assertNotNull("the editor beside the month", find(card(card), "제목"));
        shot(card, "fold_edit");
        click(card, "목록으로");
        assertNull("back to the list without saving", card.edit); assertTrue(Calendars.writes.isEmpty());

        // + on another day: 9:00 to 10:00, into the main calendar; its date picked on the month, its time in a small card.
        tapDay(card, LocalDate.of(2026, 11, 30));
        click(card, "이 날 새 일정");
        noAppStarted();
        assertTrue(card.edit.fresh());
        assertEquals(LocalDateTime.of(2026, 11, 30, 9, 0), card.edit.draft.start());
        assertEquals(LocalDateTime.of(2026, 11, 30, 10, 0), card.edit.draft.end());
        assertEquals("the main calendar", 3, card.edit.draft.calendar());
        ((EditText) find(card(card), "제목")).setText("LP 가게");
        click(card, "시작 날짜");
        assertEquals("the date is being picked on the month", 1, card.edit.picking);
        assertTrue("and it says so", shows(card(card), "달력에서 시작하는 날을 눌러 주세요"));
        tapDay(card, LocalDate.of(2026, 11, 27));
        assertEquals(0, card.edit.picking);
        assertEquals(LocalDateTime.of(2026, 11, 27, 9, 0), card.edit.draft.start());
        assertEquals("the end follows", LocalDateTime.of(2026, 11, 27, 10, 0), card.edit.draft.end());
        click(card, "시작 시각");
        Dialog times = ShadowDialog.getLatestDialog(); assertTrue("a small card at the chip", times.isShowing() && times != card.shown);
        find(times.getWindow().getDecorView(), "15").performClick(); idle();
        find(times.getWindow().getDecorView(), "30").performClick(); idle();
        assertFalse("a minute closes it", times.isShowing());
        assertEquals(LocalDateTime.of(2026, 11, 27, 15, 30), card.edit.draft.start());
        assertEquals(LocalDateTime.of(2026, 11, 27, 16, 30), card.edit.draft.end());
        shot(card, "fold_new");
        click(card, "일정 저장");
        assertEquals(List.of("insert /events"), Calendars.writes);
        ContentValues v = lastWritten();
        assertEquals("LP 가게", v.getAsString(CalendarContract.Events.TITLE));
        assertEquals(Long.valueOf(3), v.getAsLong(CalendarContract.Events.CALENDAR_ID));
        assertEquals(Long.valueOf(at(2026, 11, 27, 15, 30)), v.getAsLong(CalendarContract.Events.DTSTART));
        assertEquals(Long.valueOf(at(2026, 11, 27, 16, 30)), v.getAsLong(CalendarContract.Events.DTEND));
        assertNull(card.edit);
        noAppStarted();
    }

    /** A fold or unfold with the card up lays it out again, the editor and what was typed kept. */
    @Test public void unfoldingKeepsTheEditor() {
        grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        MonthCard card = open();
        tapDay(card, LocalDate.of(2026, 11, 12)); click(card, "오전 10:00 치과");
        ((EditText) find(card(card), "제목")).setText("치과 (옮김)");
        assertFalse(card.wide);
        org.robolectric.RuntimeEnvironment.setQualifiers("w841dp-h701dp-xhdpi");
        card.resized(); idle();
        assertTrue("two panes once unfolded", card.wide);
        assertNotNull(card.edit);
        assertEquals("치과 (옮김)", ((EditText) find(card(card), "제목")).getText().toString());
    }

    /** 삭제 asks once, then deletes that event by its id. */
    @Test public void deleteAsksOnce() {
        grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        MonthCard card = open();
        tapDay(card, LocalDate.of(2026, 11, 12)); click(card, "오전 10:00 치과");
        click(card, "일정 삭제");
        assertTrue("nothing deleted before the answer", Calendars.writes.isEmpty());
        AlertDialog ask = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(ask.isShowing());
        assertEquals("‘치과’ 일정을 지울까요?", shadowOf(ask).getTitle().toString());
        ask.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); idle();
        assertEquals(List.of("delete /events/7"), Calendars.writes);
        assertNull(card.edit);
        assertNull("gone from the day", find(card(card), "오전 10:00 치과"));
    }

    /** A repeating event asks: 이 일정만 (an exception for this instance) or 모든 반복 일정 (the series row, its rule kept). */
    @Test public void aRepeatingEventAsksWhichOnes() {
        grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        MonthCard card = open();
        tapDay(card, LocalDate.of(2026, 11, 25)); click(card, "오전 7:00 운동");
        assertTrue(card.edit.repeats());
        ((EditText) find(card(card), "제목")).setText("아침 운동");
        click(card, "일정 저장");
        assertTrue("asked first", Calendars.writes.isEmpty());
        Dialog menu = ShadowDialog.getLatestDialog(); assertTrue(menu.isShowing());
        assertNotNull(find(menu.getWindow().getDecorView(), "모든 반복 일정"));
        find(menu.getWindow().getDecorView(), "이 일정만").performClick(); idle();
        assertEquals(List.of("insert /exception/20"), Calendars.writes);
        ContentValues v = lastWritten();
        assertEquals(Long.valueOf(at(2026, 11, 25, 7, 0)), v.getAsLong(CalendarContract.Events.ORIGINAL_INSTANCE_TIME));
        assertEquals("아침 운동", v.getAsString(CalendarContract.Events.TITLE));

        Calendars.writes.clear();
        tapDay(card, LocalDate.of(2026, 11, 25)); click(card, "오전 7:00 운동");
        ((EditText) find(card(card), "제목")).setText("수요 운동");
        click(card, "일정 저장");
        find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "모든 반복 일정").performClick(); idle();
        assertEquals(List.of("update /events/20"), Calendars.writes);
        v = lastWritten();
        assertEquals("the series' first day kept", Long.valueOf(at(2026, 11, 4, 7, 0)), v.getAsLong(CalendarContract.Events.DTSTART));
        assertEquals("P3600S", v.getAsString(CalendarContract.Events.DURATION));
        assertFalse("its rule untouched", v.containsKey(CalendarContract.Events.RRULE));

        // Deleting one of them: the choice in one small menu, this one cancelled as an exception.
        Calendars.writes.clear();
        tapDay(card, LocalDate.of(2026, 11, 25)); click(card, "오전 7:00 운동");
        click(card, "일정 삭제");
        assertTrue(Calendars.writes.isEmpty());
        find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "이 일정만 지우기").performClick(); idle();
        assertEquals(List.of("insert /exception/20"), Calendars.writes);
        assertEquals(Integer.valueOf(CalendarContract.Events.STATUS_CANCELED), lastWritten().getAsInteger(CalendarContract.Events.STATUS));
    }

    /** Someone else's invitation is shown, not changed: the reason and the calendar app's link, no 저장 or 삭제. */
    @Test public void aReadOnlyEventSaysWhy() {
        grant(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        MonthCard card = open();
        tapDay(card, LocalDate.of(2026, 11, 12)); click(card, "오후 2:00 팀 회의");
        assertNotNull(card.edit);
        assertTrue("the reason", shows(card(card), "초대받은 일정이라 주최자(boss@example.com)만 고칠 수 있어요."));
        assertNull("no 저장", find(card(card), "일정 저장")); assertNull("no 삭제", find(card(card), "일정 삭제"));
        assertFalse("the title cannot be changed", find(card(card), "제목").isEnabled());
        assertNotNull(find(card(card), "캘린더 앱에서 열기"));
        noAppStarted();
    }

    /** Without WRITE_CALENDAR a save asks for it, and goes on once it is allowed. */
    @Test public void writingAsksForThePermission() {
        grant(Manifest.permission.READ_CALENDAR);
        MonthCard card = open();
        tapDay(card, LocalDate.of(2026, 11, 12)); click(card, "오전 10:00 치과");
        ((EditText) find(card(card), "제목")).setText("치과 검진");
        click(card, "일정 저장");
        org.robolectric.shadows.ShadowActivity.PermissionsRequest asked = shadowOf(a).getLastRequestedPermission();
        assertNotNull("asked", asked);
        assertEquals(MonthCard.WRITE, asked.requestCode);
        assertTrue(java.util.Arrays.asList(asked.requestedPermissions).contains(Manifest.permission.WRITE_CALENDAR));
        assertTrue("nothing written yet", Calendars.writes.isEmpty());
        grant(Manifest.permission.WRITE_CALENDAR);
        card.answered(MonthCard.WRITE); idle();
        assertEquals(List.of("update /events/7"), Calendars.writes);
        assertEquals("치과 검진", lastWritten().getAsString(CalendarContract.Events.TITLE));
    }
}
