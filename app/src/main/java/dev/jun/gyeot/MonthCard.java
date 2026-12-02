package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.provider.CalendarContract;
import android.text.Editable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import dev.jun.gyeot.core.EventEdit;
import dev.jun.gyeot.core.KoreanHolidays;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The home screen's date, as a month (준: "캘린더가 너무 작게 떠", "일욜이랑 공휴일이 붉은색으로 표시되지 않아"; before that "가벼운
 * 구글캘린더", "갤럭시 폰에서 위젯으로 있는 구글캘린더 같이 가벼운 버전"), drawn here as Galaxy's calendar widget draws it: 일요일 and
 * 공휴일 in red, 토요일 in blue, today in a filled circle, each day's holiday name and its first events in the cell. The events are
 * the phone's calendar (the user's Google Calendar, synced by the phone's account: PhoneCalendar), read off the main thread for
 * the month shown. Swiped sideways, or ‹ ›, the month changes. Without the calendar permission the month still shows (fixed
 * holidays only) with one line to allow it.
 *
 * <p>On a wide window (an unfolded Fold, 준: "나 폴드라서 태블릿 크기인데 캘린더 팝업창 더 키워주고") the card takes most of the
 * screen in two panes, the month on the left with cells as tall as the height allows and as many events in each as fit, the
 * chosen day on the right; on a phone (or the Fold's cover screen) it is one column, the day under the month, scrolling within
 * 92% of the height. A fold or unfold while it shows lays it out again (HomeActivity hands on its configuration change).
 *
 * <p>An event is changed right in the card ("새로 앱창 안 띄우고 일정 수정 바로 할 수 있게 해줘"; before, a tap on one and + started
 * the calendar app): a tap on it, or +, opens the editor in the day's pane: 제목, 하루 종일, 시작 and 끝 (the date picked on the
 * month itself, the time in a small card at its chip), 장소, 메모, 캘린더, then 저장 and 삭제, with 캘린더 앱에서 열기 kept as a
 * link. The rules are core/EventEdit; the writes PhoneCalendar.apply, off the main thread, after asking for WRITE_CALENDAR when
 * it is missing. A repeating event asks once whether it is this one or all of them; an event the card may only read says why.
 * Main thread.
 */
final class MonthCard {
    /** The calendar permission asked from the card (HomeActivity hands the answer back: reload). */
    static final int PERMISSION = 7553;
    /** Writing asked from the editor's 저장 or 삭제 (HomeActivity hands the answer back: the save goes on). */
    static final int WRITE = 7554;
    /** Wider than this (dp), the card is two panes. */
    static final int WIDE = 600;
    /** One event in a day: its id (to open it), title, times, whether all day, its calendar's color and name. */
    record Item(long id, String title, long begin, long end, boolean allDay, int color, String calendar) {}
    /** A day as the card shows it: its events, its holiday's name (or a 기념일's), whether it is off. */
    static final class Day { final List<Item> items = new ArrayList<>(); String holiday = ""; boolean off; }

    /** The editor while it is open in the day's pane. opened is null for a new event; begin is the opened instance's begin. */
    static final class Edit {
        EventEdit.Draft draft, before; final PhoneCalendar.Opened opened; final long begin;
        final String readOnly;
        String line = "", calendarName = ""; int calendarColor;
        /** The date being picked on the month: 0 none, 1 the start, 2 the end. */
        int picking;
        boolean busy;
        List<PhoneCalendar.Calendar> calendars = new ArrayList<>();
        Edit(EventEdit.Draft draft, PhoneCalendar.Opened opened, long begin) {
            this.draft = draft; this.before = draft; this.opened = opened; this.begin = begin;
            readOnly = opened == null ? "" : EventEdit.readOnly(opened.stored());
            if (opened != null) { calendarName = opened.calendar(); calendarColor = opened.color(); calendars = opened.calendars(); }
        }
        boolean fresh() { return opened == null; }
        boolean repeats() { return opened != null && opened.stored().repeats(); }
    }

    private final Activity activity; private final Ui ui; private final Executor io;
    private LocalDate today; private YearMonth month; private LocalDate selected;
    private Map<LocalDate, Day> days = new HashMap<>();
    private int loading;
    /** The card while it shows (tests look at it). */
    Dialog shown;
    /** The editor while it is open (tests look at it). */
    Edit edit;
    /** Whether the card is two panes now. */
    boolean wide;
    /** What waits for WRITE_CALENDAR (a save or a delete). */
    private Runnable pending;
    /** A line over the day's list (저장했어요, or why an event could not be opened). */
    private String note = "";
    private int laidW, laidH;
    /** Bumped whenever what the day's pane shows is decided anew (an event opened, +, back, the card shown or closed): an
     *  event read for an older decision is not shown over a newer one. */
    private int opening;
    /** WRITE_CALENDAR is being asked (a second ask would be answered at once with nothing, losing the save). */
    private boolean asking;
    /** The editor the pane holds now (redrawn only when another opens: a month change or a reload leaves its fields alone). */
    private Edit drawn;
    private Button saveButton; private LinearLayout calendarHolder;
    private TextView title, lineView; private MonthView grid; private LinearLayout pane, permission, times; private ScrollView scroller;

    MonthCard(Activity activity, Ui ui, Executor io) { this.activity = activity; this.ui = ui; this.io = io; }

    void show() { show(LocalDate.now()); }
    /** The card at this month, today marked and chosen. */
    void show(LocalDate now) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        today = now; month = YearMonth.from(now); selected = now; edit = null; pending = null; note = ""; opening++;
        build();
        load();
    }
    /** The window changed size (folded, unfolded, turned): the card laid out again for it, the month, the day and the editor kept. */
    void resized() {
        if (shown == null || activity.isFinishing()) return;
        int[] size = window();
        if (size[0] == laidW && size[1] == laidH) return;
        build();
    }
    /** The activity window's size in dp (its configuration, which a fold or unfold changes). */
    private int[] window() {
        Configuration c = activity.getResources().getConfiguration(); float density = activity.getResources().getDisplayMetrics().density;
        int w = c.screenWidthDp > 0 ? c.screenWidthDp : Math.round(activity.getResources().getDisplayMetrics().widthPixels / density);
        int h = c.screenHeightDp > 0 ? c.screenHeightDp : Math.round(activity.getResources().getDisplayMetrics().heightPixels / density);
        return new int[]{w, h};
    }

    private void build() {
        Dialog old = shown; shown = null;
        if (old != null) { old.setOnDismissListener(null); try { old.dismiss(); } catch (RuntimeException ignored) {} }
        int[] size = window(); int screenW = size[0], screenH = size[1]; laidW = screenW; laidH = screenH; drawn = null;
        wide = screenW >= WIDE;
        int widthDp = wide ? Math.min(screenW - 48, 920) : Math.min(500, screenW - 24);
        int heightDp = Math.round(screenH * .92f);

        LinearLayout card = ui.column(); card.setBackground(ui.shape(Ui.CARD, 26)); card.setClipToOutline(true); card.setElevation(ui.dp(12));
        card.setPadding(ui.dp(wide ? 16 : 12), ui.dp(8), ui.dp(wide ? 16 : 12), ui.dp(12));
        card.addView(head());
        LinearLayout week = weekNames();
        grid = new MonthView();
        permission = ui.row(); permission.setVisibility(View.GONE);
        pane = ui.column(); pane.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(4));
        if (wide) {
            // The month on the left (its cells as tall as the card lets them be), the chosen day on the right.
            LinearLayout panes = ui.row(); panes.setGravity(Gravity.TOP);
            LinearLayout left = ui.column();
            left.addView(week); left.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1)); left.addView(permission, new LinearLayout.LayoutParams(-1, -2));
            panes.addView(left, new LinearLayout.LayoutParams(0, -1, 60));
            View line = new View(activity); line.setBackgroundColor(Ui.SEPARATOR);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, ui.dp(0.5f)), -1); lp.leftMargin = ui.dp(12); lp.rightMargin = ui.dp(8); panes.addView(line, lp);
            scroller = new ScrollView(activity); scroller.setVerticalScrollBarEnabled(false); scroller.addView(pane);
            panes.addView(scroller, new LinearLayout.LayoutParams(0, -1, 40));
            card.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            // One column: the day under the month, the whole card scrolling within 92% of the height.
            Capped scroll = new Capped(activity); scroll.most = ui.dp(heightDp - 64); scroll.setVerticalScrollBarEnabled(false); scroller = scroll;
            LinearLayout body = ui.column();
            body.addView(week); body.addView(grid, new LinearLayout.LayoutParams(-1, -2)); body.addView(permission, new LinearLayout.LayoutParams(-1, -2));
            body.addView(pane, new LinearLayout.LayoutParams(-1, -2));
            scroll.addView(body);
            card.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        }

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        // The wide card fills its window (not a fixed height): when the keyboard shrinks the window, the card shrinks with it and
        // the editor's pane scrolls the focused field and 저장 into sight instead of being cut off under the keyboard.
        dialog.setContentView(card, new ViewGroup.LayoutParams(ui.dp(widthDp), wide ? -1 : -2));
        dialog.setCanceledOnTouchOutside(edit == null);
        // Back closes the editor first (its draft not saved), then the card.
        dialog.setOnKeyListener((d, key, e) -> {
            if (key != KeyEvent.KEYCODE_BACK || edit == null) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) leaveEditor();
            return true;
        });
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ui.dp(widthDp), wide ? ui.dp(heightDp) : -2); w.setGravity(Gravity.CENTER);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.32f);
            // The editor's fields take the keyboard; the card shrinks above it.
            w.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
        dialog.setOnDismissListener(d -> { if (shown == dialog) { shown = null; edit = null; pending = null; opening++; } });
        shown = dialog;
        redraw();
        dialog.show();
        drawPermission();
    }
    /** ‹ 2026년 11월 › (the title back to today), then + and the calendar app at the end. */
    private LinearLayout head() {
        int side = wide ? 44 : 40;
        LinearLayout head = ui.row(); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(icon(R.drawable.ic_nav_back, "이전 달", () -> move(-1)), new LinearLayout.LayoutParams(ui.dp(side), ui.dp(side)));
        title = ui.text("", wide ? 20 : 18, 700, Ui.TEXT); title.setGravity(Gravity.CENTER); title.setOnClickListener(v -> { month = YearMonth.from(today); if (edit == null || edit.picking == 0) selected = today; redraw(); load(); });
        title.setContentDescription("오늘로"); Ui.pressable(title, true);
        title.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        head.addView(title, new LinearLayout.LayoutParams(-2, ui.dp(side)));
        head.addView(icon(R.drawable.ic_nav_forward, "다음 달", () -> move(1)), new LinearLayout.LayoutParams(ui.dp(side), ui.dp(side)));
        head.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        head.addView(icon(R.drawable.ic_add, "이 날 새 일정", this::create), new LinearLayout.LayoutParams(ui.dp(side), ui.dp(side)));
        head.addView(icon(R.drawable.ic_calendar, "캘린더 앱에서 열기", this::openApp), new LinearLayout.LayoutParams(ui.dp(side), ui.dp(side)));
        return head;
    }
    /** 일 월 화 수 목 금 토: 일 in red, 토 in blue. */
    private LinearLayout weekNames() {
        LinearLayout week = ui.row(); week.setPadding(0, ui.dp(4), 0, ui.dp(2));
        String[] names = {"일", "월", "화", "수", "목", "금", "토"};
        for (int i = 0; i < 7; i++) {
            TextView w = ui.text(names[i], wide ? 13 : 12, 600, i == 0 ? Ui.RED : i == 6 ? Ui.BLUE : Ui.MUTED); w.setGravity(Gravity.CENTER);
            week.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return week;
    }
    void close() {
        Dialog d = shown; shown = null; edit = null; pending = null; opening++;
        if (d != null) { try { d.dismiss(); } catch (RuntimeException ignored) {} }
    }
    /** The permission was answered: the events of the month shown. */
    void reload() { if (shown != null) load(); }
    /**
     * A permission asked from the card was answered: reading reloads the month; writing goes on with the save or delete. An
     * answer with no results is Android cancelling a second ask while the first is still up: the first one's answer counts.
     * Writing asks for reading too, so a read allowed there brings the month's events in even when writing was not allowed.
     */
    void answered(int request, int[] results) {
        if (request == PERMISSION) { reload(); return; }
        if (request != WRITE || results == null || results.length == 0) return;
        asking = false;
        Runnable next = pending; pending = null;
        if (PhoneCalendar.writable(activity)) { if (next != null && shown != null) next.run(); else reload(); return; }
        if (readable()) reload();
        if (edit != null) say("캘린더 쓰기를 허용해야 여기서 저장하고 지울 수 있어요.");
    }

    private ImageView icon(int res, String name, Runnable action) {
        ImageView v = ui.quietIcon(res, name, action); v.setImageTintList(ColorStateList.valueOf(Ui.TEXT)); return v;
    }
    private void move(int by) {
        month = month.plusMonths(by);
        if (edit == null || edit.picking == 0) selected = month.equals(YearMonth.from(today)) ? today : month.atDay(1);
        redraw(); load();
    }
    private boolean readable() {
        try { return activity.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED; } catch (RuntimeException e) { return false; }
    }
    /** The 6 weeks shown, Sunday first: the first cell and the day after the last. */
    static LocalDate firstCell(YearMonth month) { LocalDate first = month.atDay(1); return first.minusDays(first.getDayOfWeek().getValue() % 7); }
    static int weeks(YearMonth month) { return (int) Math.ceil((java.time.temporal.ChronoUnit.DAYS.between(firstCell(month), month.atEndOfMonth()) + 1) / 7.0); }

    private void drawPermission() {
        boolean may = readable();
        permission.removeAllViews(); permission.setVisibility(may ? View.GONE : View.VISIBLE);
        if (may) return;
        TextView ask = ui.pill("일정도 보려면 캘린더 허용", R.drawable.ic_calendar, true, () -> {
            try { activity.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, PERMISSION); } catch (RuntimeException ignored) {}
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.topMargin = ui.dp(6); permission.setGravity(Gravity.CENTER_HORIZONTAL); permission.addView(ask, p);
    }
    /** The month's events from the phone's calendar, off the main thread; the answer only if the month is still the one shown. */
    private void load() {
        if (shown == null) return;
        int ask = ++loading; YearMonth want = month;
        boolean may = readable();
        drawPermission();
        if (!may) { fill(want, new HashMap<>()); return; }
        LocalDate from = firstCell(want), to = from.plusDays(weeks(want) * 7L);
        Context app = activity.getApplicationContext();
        try {
            io.execute(() -> {
                Map<LocalDate, Day> found = read(app, from, to);
                activity.runOnUiThread(() -> { if (ask == loading && want.equals(month)) fill(want, found); });
            });
        } catch (RuntimeException stopped) { fill(want, new HashMap<>()); }
    }
    private static final String[] COLUMNS = {CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.CALENDAR_DISPLAY_NAME, CalendarContract.Instances.DESCRIPTION,
        CalendarContract.Instances.STATUS};
    /** Every visible calendar's events in [from, to), by day (an event over several days on each). */
    static Map<LocalDate, Day> read(Context c, LocalDate from, LocalDate to) {
        Map<LocalDate, Day> out = new HashMap<>();
        ZoneId zone = ZoneId.systemDefault();
        Uri.Builder uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, from.atStartOfDay(zone).toInstant().toEpochMilli() - 86_400_000L); ContentUris.appendId(uri, to.atStartOfDay(zone).toInstant().toEpochMilli() + 86_400_000L);
        try (Cursor q = c.getContentResolver().query(uri.build(), COLUMNS, CalendarContract.Instances.VISIBLE + "=1", null, CalendarContract.Instances.BEGIN + " ASC")) {
            while (q != null && q.moveToNext()) {
                if (q.getInt(8) == CalendarContract.Instances.STATUS_CANCELED) continue;
                Item item = new Item(q.getLong(0), q.isNull(1) ? "" : q.getString(1), q.getLong(2), q.getLong(3), q.getInt(4) == 1, q.isNull(5) ? Ui.ACCENT : q.getInt(5) | 0xff000000, q.isNull(6) ? "" : q.getString(6));
                add(out, item, q.isNull(7) ? "" : q.getString(7), from, to, zone);
            }
        } catch (RuntimeException unreadable) { /* the month without them */ }
        return out;
    }
    /** An event onto each day it covers (all-day ones are UTC midnights); a holiday calendar's events mark the day instead. */
    static void add(Map<LocalDate, Day> out, Item item, String description, LocalDate from, LocalDate to, ZoneId zone) {
        ZoneId at = item.allDay() ? ZoneOffset.UTC : zone;
        LocalDate start = Instant.ofEpochMilli(item.begin()).atZone(at).toLocalDate();
        LocalDate end = Instant.ofEpochMilli(Math.max(item.begin(), item.end() - 1)).atZone(at).toLocalDate();
        boolean holiday = KoreanHolidays.holidayCalendar(item.calendar());
        for (LocalDate d = start.isBefore(from) ? from : start; !d.isAfter(end) && d.isBefore(to); d = d.plusDays(1)) {
            Day day = out.computeIfAbsent(d, k -> new Day());
            if (!holiday) { day.items.add(item); continue; }
            boolean off = KoreanHolidays.dayOff(item.title(), description);
            // A day off's name before a 기념일's (one day can have both).
            if (off && !day.off) { day.off = true; day.holiday = item.title(); }
            else if (day.holiday.isEmpty()) day.holiday = item.title();
        }
    }
    /** The month's days (the fixed holidays added), drawn. */
    void fill(YearMonth which, Map<LocalDate, Day> found) {
        if (!which.equals(month)) return;
        LocalDate first = firstCell(which);
        for (int i = 0; i < weeks(which) * 7; i++) {
            LocalDate d = first.plusDays(i); String fixed = KoreanHolidays.fixed(d);
            if (fixed == null) continue;
            Day day = found.computeIfAbsent(d, k -> new Day());
            // The calendar's own name for it stays (it may say more, 대체공휴일); a 기념일's gives way.
            if (!day.off) { day.off = true; day.holiday = fixed; }
        }
        days = found; redraw();
    }
    /** Red for 일요일 and a day off, blue for 토요일, else the text color (tests read it). */
    int ink(LocalDate d) {
        Day day = days.get(d);
        if (d.getDayOfWeek() == DayOfWeek.SUNDAY || day != null && day.off) return Ui.RED;
        return d.getDayOfWeek() == DayOfWeek.SATURDAY ? Ui.BLUE : Ui.TEXT;
    }
    Day day(LocalDate d) { return days.get(d); }
    /** The month's grid (tests read its cell height). */
    View grid() { return grid; }

    private void redraw() {
        if (title == null || shown == null) return;
        title.setText(month.getYear() + "년 " + month.getMonthValue() + "월");
        grid.requestLayout(); grid.invalidate();
        describeGrid();
        drawPane();
    }
    private void describeGrid() {
        String what = edit != null && edit.picking != 0 ? " · " + (edit.picking == 1 ? "시작하는 날" : "끝나는 날") + "을 고르는 중이에요" : " · 날짜를 누르면 그날 일정이 보여요";
        grid.setContentDescription(title.getText() + " 달력" + what);
    }
    /** The day's list, or the editor: built when it opens, after that only its times, its line and its buttons brought up to date. */
    private void drawPane() {
        if (pane == null) return;
        if (shown != null) shown.setCanceledOnTouchOutside(edit == null);
        if (edit == null) drawList();
        else if (drawn != edit) drawEditor();
        else { drawTimes(); showLine(); drawActions(); }
    }
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN);
    private String dayName(LocalDate d) { return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일 " + d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN); }
    /** The chosen day in its pane: its name, its holiday, its events (a tap opens one here), or 일정 없음. */
    private void drawList() {
        lineView = null; times = null; drawn = null; saveButton = null; calendarHolder = null;
        pane.removeAllViews();
        Day day = days.get(selected);
        TextView head = ui.text(dayName(selected) + (day != null && !day.holiday.isEmpty() ? " · " + day.holiday : ""), wide ? 15 : 14, 650, ink(selected));
        head.setPadding(ui.dp(2), 0, 0, ui.dp(4)); pane.addView(head);
        if (!note.isEmpty()) { TextView n = ui.text(note, 12.5f, 500, Ui.MUTED); n.setPadding(ui.dp(2), 0, 0, ui.dp(4)); pane.addView(n); }
        if (day == null || day.items.isEmpty()) {
            TextView none = ui.text("일정 없음", 13, 450, Ui.MUTED); none.setPadding(ui.dp(2), ui.dp(2), 0, ui.dp(4)); pane.addView(none); return;
        }
        ZoneId zone = ZoneId.systemDefault();
        for (Item it : day.items) {
            LinearLayout row = ui.row(); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(ui.dp(wide ? 44 : 40)); row.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
            View bar = new View(activity); bar.setBackground(ui.shape(it.color(), 2));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.dp(4), ui.dp(28)); bp.rightMargin = ui.dp(10); row.addView(bar, bp);
            String when = it.allDay() ? "하루 종일" : TIME.format(Instant.ofEpochMilli(it.begin()).atZone(zone));
            TextView t = ui.text(when, 12, 500, Ui.MUTED); row.addView(t, new LinearLayout.LayoutParams(ui.dp(72), -2));
            TextView what = ui.text(it.title().isBlank() ? "(제목 없음)" : it.title(), 14, 520, Ui.TEXT); what.setSingleLine(true); what.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(what, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> openEvent(it)); Ui.pressable(row, true); row.setContentDescription(when + " " + it.title() + ", 열기");
            pane.addView(row);
        }
    }

    /** An event of the day in the editor, read off the main thread (its repeat, its calendar's access, its organizer). */
    private void openEvent(Item it) {
        Context app = activity.getApplicationContext(); ZoneId zone = ZoneId.systemDefault();
        int ticket = ++opening;
        try {
            io.execute(() -> {
                PhoneCalendar.Opened opened; String why = "";
                try { opened = PhoneCalendar.open(app, it.id(), it.begin(), it.end(), zone); }
                catch (RuntimeException unreadable) { opened = null; why = unreadable instanceof SecurityException ? "캘린더 권한이 없어 열지 못했어요." : ""; }
                PhoneCalendar.Opened found = opened; String because = why;
                activity.runOnUiThread(() -> {
                    // Only when nothing newer was decided meanwhile (+ pressed, back, another event, the card closed or shown again).
                    if (shown == null || ticket != opening || edit != null) return;
                    if (found == null) { note = because.isEmpty() ? "‘" + it.title() + "’ 일정을 읽지 못했어요. 캘린더에서 지워졌을 수 있어요." : because; drawPane(); return; }
                    note = ""; edit = new Edit(found.draft(), found, it.begin()); drawPane(); grid.invalidate();
                });
            });
        } catch (RuntimeException stopped) { /* the executor is gone: the activity is ending */ }
    }
    /** + : a new event on the chosen day in the editor, into the calendar picked in 설정 (else the main one). */
    private void create() {
        if (shown == null) return;
        Edit open = edit;
        if (open != null && open.busy) return;
        if (open != null && !open.draft.equals(open.before)) {
            // What was typed is not thrown away unasked.
            Ui.dialog(activity).setTitle("고치던 내용을 두고 새 일정을 만들까요?").setNegativeButton("계속 고치기", null)
                .setPositiveButton("새 일정", (d, w) -> { if (edit == open) { edit = null; startNew(); } }).show();
            return;
        }
        startNew();
    }
    private void startNew() {
        if (shown == null) return;
        opening++;
        LocalDate day = selected;
        Edit e = new Edit(EventEdit.fresh(day, today.atTime(LocalTime.now()), 0), null, 0);
        e.calendarName = "기본 캘린더"; e.calendarColor = Ui.ACCENT;
        edit = e; note = ""; drawPane(); grid.invalidate();
        if (!readable()) return;
        Context app = activity.getApplicationContext();
        try {
            io.execute(() -> {
                PhoneCalendar.Targets t;
                try { t = PhoneCalendar.targets(app); } catch (RuntimeException unreadable) { t = null; }
                PhoneCalendar.Targets found = t;
                activity.runOnUiThread(() -> {
                    if (edit != e || found == null) return;
                    e.calendars = found.calendars();
                    if (found.main() != null && e.draft.calendar() <= 0) {
                        // The before moves along: a calendar filled in is not something 준 typed.
                        boolean untouched = e.draft.equals(e.before);
                        e.draft = e.draft.calendar(found.main().id()); e.calendarName = found.main().name(); e.calendarColor = found.main().color();
                        if (untouched) e.before = e.draft;
                    }
                    if (edit == e && shown != null) drawCalendar();
                });
            });
        } catch (RuntimeException stopped) { /* the executor is gone */ }
    }
    private void leaveEditor() {
        edit = null; opening++; drawPane(); if (grid != null) { grid.invalidate(); describeGrid(); }
    }

    /**
     * The editor: 제목, 하루 종일, 시작·끝 (date on the month, time in a small card), 장소, 메모, 캘린더, then 저장 · 삭제 and
     * 캘린더 앱에서 열기. A read-only event shows the same, unchangeable, with the reason.
     */
    private void drawEditor() {
        Edit e = edit; pane.removeAllViews(); drawn = e;
        boolean ro = !e.readOnly.isEmpty();
        LinearLayout head = ui.row(); head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon(R.drawable.ic_nav_back, "목록으로", this::leaveEditor); back.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        head.addView(back, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
        TextView h = ui.text(e.fresh() ? "새 일정" : ro ? "일정" : "일정 고치기", 15, 700, Ui.TEXT); h.setPadding(ui.dp(4), 0, 0, 0);
        head.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        pane.addView(head);

        EditText name = field("제목", e.draft.title(), 1, s -> e.draft = e.draft.title(s), !ro);
        if (e.fresh()) name.requestFocus();
        Switch all = ui.toggle("하루 종일", e.draft.allDay(), on -> { if (on == e.draft.allDay()) return; e.draft = EventEdit.allDay(e.draft, on); e.picking = 0; e.line = ""; drawTimes(); grid.invalidate(); describeGrid(); });
        all.setTextSize(14); all.setPadding(ui.dp(2), ui.dp(4), 0, ui.dp(4)); all.setEnabled(!ro);
        pane.addView(all, new LinearLayout.LayoutParams(-1, -2));
        times = ui.column(); pane.addView(times, new LinearLayout.LayoutParams(-1, -2)); drawTimes();
        field("장소", e.draft.place(), 1, s -> e.draft = e.draft.place(s), !ro);
        field("메모", e.draft.note(), 2, s -> e.draft = e.draft.note(s), !ro);
        calendarHolder = ui.column(); pane.addView(calendarHolder, new LinearLayout.LayoutParams(-1, -2)); drawCalendar();

        lineView = ui.text("", 12.5f, 500, Ui.ERROR); lineView.setPadding(ui.dp(2), ui.dp(4), 0, 0); pane.addView(lineView);
        showLine();

        LinearLayout actions = ui.row(); actions.setGravity(Gravity.CENTER_VERTICAL); actions.setPadding(0, ui.dp(8), 0, 0);
        saveButton = null;
        if (!ro) {
            Button[] save = {null};
            save[0] = ui.button("저장", true, () -> save(save[0]));
            save[0].setContentDescription("일정 저장"); saveButton = save[0];
            actions.addView(save[0], new LinearLayout.LayoutParams(-2, -2));
            if (!e.fresh()) {
                TextView[] del = {null};
                del[0] = ui.ghost("삭제", () -> remove(del[0])); del[0].setTextColor(Ui.ERROR); del[0].setContentDescription("일정 삭제");
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, -2); dp.leftMargin = ui.dp(6); actions.addView(del[0], dp);
            }
        }
        actions.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        if (!e.fresh()) {
            TextView app = ui.ghost("캘린더 앱에서 열기", () -> openInApp(e)); app.setTextSize(12.5f);
            actions.addView(app, new LinearLayout.LayoutParams(-2, -2));
        }
        pane.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        drawActions();
    }
    /** 저장 while a write is on its way: 저장 중…, not pressable. */
    private void drawActions() {
        Edit e = edit; if (e == null || saveButton == null) return;
        saveButton.setText(e.busy ? "저장 중…" : "저장"); saveButton.setEnabled(!e.busy);
    }
    private void drawCalendar() {
        Edit e = edit; if (e == null || calendarHolder == null) return;
        calendarHolder.removeAllViews(); calendarHolder.addView(calendarRow(e, !e.readOnly.isEmpty()), new LinearLayout.LayoutParams(-1, -2));
    }
    /** A compact field of the editor, keeping the draft as it is typed (so a fold, unfold or a redraw keeps it). */
    private EditText field(String hint, String value, int lines, Consumer<String> typed, boolean enabled) {
        EditText f = ui.input(hint, lines); f.setTextSize(15); f.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        f.setText(value); f.setContentDescription(hint); f.setEnabled(enabled);
        if (!enabled) f.setTextColor(Ui.MUTED);
        f.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { typed.accept(s.toString()); }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = ui.dp(6); pane.addView(f, p);
        return f;
    }
    /** 시작 and 끝: a date chip (picked on the month) and a time chip (a small card at it), and the line while a date is picked. */
    private void drawTimes() {
        Edit e = edit; if (e == null || times == null) return;
        times.removeAllViews();
        boolean ro = !e.readOnly.isEmpty();
        for (int which = 1; which <= 2; which++) {
            LocalDateTime at = which == 1 ? e.draft.start() : e.draft.end();
            int side = which;
            LinearLayout row = ui.row(); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, ui.dp(3), 0, ui.dp(3));
            TextView label = ui.text(which == 1 ? "시작" : "끝", 13, 550, Ui.MUTED); row.addView(label, new LinearLayout.LayoutParams(ui.dp(40), -2));
            LocalDate date = at.toLocalDate();
            TextView day = ui.pill(date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 (" + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")", 0, e.picking == which, () -> pickDate(side));
            day.setContentDescription((which == 1 ? "시작 날짜 " : "끝나는 날짜 ") + dayName(date) + (e.picking == which ? ", 달력에서 고르는 중" : ""));
            day.setEnabled(!ro);
            if (!ro) dayActions(day, side);
            row.addView(day, new LinearLayout.LayoutParams(-2, -2));
            if (!e.draft.allDay()) {
                TextView[] time = {null};
                time[0] = ui.pill(TIME.format(at), 0, false, () -> pickTime(side, time[0]));
                time[0].setContentDescription((which == 1 ? "시작 시각 " : "끝나는 시각 ") + TIME.format(at)); time[0].setEnabled(!ro);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2); tp.leftMargin = ui.dp(6); row.addView(time[0], tp);
            }
            times.addView(row);
        }
        if (e.picking != 0) {
            TextView hint = ui.text("달력에서 " + (e.picking == 1 ? "시작하는 날" : "끝나는 날") + "을 눌러 주세요", 12.5f, 550, Ui.ACCENT);
            hint.setPadding(ui.dp(40), ui.dp(2), 0, ui.dp(2)); times.addView(hint);
        }
    }
    /**
     * The date chip's own way for TalkBack (the month is one drawn view, its days not reachable one by one): 전날로 and
     * 다음 날로 move that date a day, as a tap on the month would.
     */
    private void dayActions(View chip, int which) {
        chip.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.day_earlier, "전날로"));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.day_later, "다음 날로"));
            }
            @Override public boolean performAccessibilityAction(View host, int action, android.os.Bundle args) {
                if (action != R.id.day_earlier && action != R.id.day_later) return super.performAccessibilityAction(host, action, args);
                Edit e = edit; if (e == null) return false;
                LocalDate at = (which == 1 ? e.draft.start() : e.draft.end()).toLocalDate().plusDays(action == R.id.day_later ? 1 : -1);
                e.picking = which; picked(at);
                return true;
            }
        });
    }
    private void showLine() {
        if (lineView == null || edit == null) return;
        String text = edit.line.isEmpty() ? edit.readOnly : edit.line;
        lineView.setText(text); lineView.setTextColor(edit.line.isEmpty() ? Ui.MUTED : Ui.ERROR);
        lineView.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }
    private void say(String line) { if (edit == null) return; edit.line = line; showLine(); }
    /** The date chip: the month picks it (tapped again, it stops); on one column the month is scrolled into sight. */
    private void pickDate(int which) {
        Edit e = edit; if (e == null || !e.readOnly.isEmpty()) return;
        e.picking = e.picking == which ? 0 : which; e.line = "";
        LocalDate at = (which == 1 ? e.draft.start() : e.draft.end()).toLocalDate();
        if (e.picking != 0 && !YearMonth.from(at).equals(month)) { month = YearMonth.from(at); redraw(); load(); }
        else { drawTimes(); showLine(); grid.invalidate(); describeGrid(); }
        if (e.picking != 0 && !wide && scroller != null) scroller.smoothScrollTo(0, 0);
    }
    /** A day tapped on the month while a date is picked. */
    private void picked(LocalDate d) {
        Edit e = edit;
        EventEdit.Change change = e.picking == 1 ? EventEdit.startDate(e.draft, d) : EventEdit.endDate(e.draft, d);
        if (change.refused()) { e.line = change.line(); showLine(); return; }
        e.draft = change.draft(); e.picking = 0; e.line = "";
        if (!YearMonth.from(d).equals(month)) { month = YearMonth.from(d); redraw(); load(); backToTimes(); return; }
        drawTimes(); showLine(); grid.invalidate(); describeGrid();
        backToTimes();
    }
    /** On one column the month was scrolled into sight to pick on it: back down to the times (and 저장 under them). */
    private void backToTimes() {
        if (wide || scroller == null || times == null || pane == null) return;
        ScrollView s = scroller; View t = times, p = pane;
        s.post(() -> s.smoothScrollTo(0, Math.max(0, p.getTop() + t.getTop() - ui.dp(8))));
    }
    /** The time chip: a small card at it, hours then minutes in five-minute steps (a minute tapped closes it). */
    private void pickTime(int which, View chip) {
        Edit e = edit; if (e == null || !e.readOnly.isEmpty()) return;
        // A date being picked stops: its highlight, line and ring go (a day tapped after would otherwise do nothing).
        if (e.picking != 0) { e.picking = 0; drawTimes(); grid.invalidate(); describeGrid(); }
        Ui.Sheet sheet = ui.selectionSheet(which == 1 ? "시작 시각" : "끝나는 시각", null); sheet.primary.setVisibility(View.GONE);
        TextView problem = ui.text("", 12, 500, Ui.ERROR); problem.setVisibility(View.GONE);
        LinearLayout hours = ui.column(), minutes = ui.column();
        Runnable[] mark = {null};
        mark[0] = () -> {
            LocalTime now = (which == 1 ? e.draft.start() : e.draft.end()).toLocalTime();
            cells(hours, 24, 6, now.getHour(), h -> {
                EventEdit.Change c = which == 1 ? EventEdit.startTime(e.draft, LocalTime.of(h, now.getMinute())) : EventEdit.endTime(e.draft, LocalTime.of(h, now.getMinute()));
                if (c.refused()) { problem.setText(c.line()); problem.setVisibility(View.VISIBLE); return; }
                problem.setVisibility(View.GONE); e.draft = c.draft(); e.line = ""; drawTimes(); showLine(); grid.invalidate(); mark[0].run();
            }, h -> String.valueOf(h), h -> h + "시");
            cells(minutes, 12, 6, now.getMinute() % 5 == 0 ? now.getMinute() / 5 : -1, m -> {
                LocalTime t = LocalTime.of(now.getHour(), m * 5);
                EventEdit.Change c = which == 1 ? EventEdit.startTime(e.draft, t) : EventEdit.endTime(e.draft, t);
                if (c.refused()) { problem.setText(c.line()); problem.setVisibility(View.VISIBLE); return; }
                e.draft = c.draft(); e.line = ""; drawTimes(); showLine(); grid.invalidate(); sheet.dismiss();
            }, m -> String.format(Locale.ROOT, "%02d", m * 5), m -> String.format(Locale.ROOT, "%02d분", m * 5));
        };
        mark[0].run();
        sheet.body.addView(ui.text("시", 12, 600, Ui.MUTED)); sheet.body.addView(hours);
        TextView m = ui.text("분", 12, 600, Ui.MUTED); m.setPadding(0, ui.dp(8), 0, 0); sheet.body.addView(m); sheet.body.addView(minutes);
        sheet.body.addView(problem);
        ui.popup(sheet, chip);
    }
    /** count cells, perRow to a row, the chosen one in the accent; a tap hands its index to pick. */
    private void cells(LinearLayout into, int count, int perRow, int chosen, java.util.function.IntConsumer pick, java.util.function.IntFunction<String> label, java.util.function.IntFunction<String> spoken) {
        into.removeAllViews(); LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % perRow == 0) { row = ui.row(); into.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(36))); }
            int index = i;
            TextView cell = ui.text(label.apply(i), 14, i == chosen ? 700 : 500, i == chosen ? Ui.ACCENT : Ui.TEXT); cell.setGravity(Gravity.CENTER);
            cell.setBackground(ui.shape(i == chosen ? Ui.ACCENT_SOFT : Color.TRANSPARENT, 10));
            cell.setOnClickListener(v -> pick.accept(index)); Ui.pressable(cell, true); cell.setContentDescription(spoken.apply(i));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.setMargins(ui.dp(1), ui.dp(1), ui.dp(1), ui.dp(1));
            row.addView(cell, p);
        }
    }
    /** 캘린더: its color and name; a tap opens a small menu of the writable calendars (a new event, or a single event to move). */
    private LinearLayout calendarRow(Edit e, boolean ro) {
        LinearLayout row = ui.row(); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(ui.dp(40)); row.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
        TextView label = ui.text("캘린더", 13, 550, Ui.MUTED); row.addView(label, new LinearLayout.LayoutParams(ui.dp(52), -2));
        View dot = new View(activity); dot.setBackground(ui.shape(e.calendarColor == 0 ? Ui.ACCENT : e.calendarColor, 99));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(10), ui.dp(10)); dp.rightMargin = ui.dp(8); row.addView(dot, dp);
        TextView name = ui.text(e.calendarName.isBlank() ? "캘린더" : e.calendarName, 14, 520, Ui.TEXT); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        boolean choose = !ro && e.calendars.size() > 1;
        if (choose) {
            ImageView down = new ImageView(activity); down.setImageResource(R.drawable.ic_chevron_down); down.setImageTintList(ColorStateList.valueOf(Ui.MUTED));
            row.addView(down, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
            row.setOnClickListener(v -> {
                Ui.Menu menu = ui.menu("캘린더");
                for (PhoneCalendar.Calendar c : e.calendars) menu.choice(c.name(), c.id() == e.draft.calendar(), () -> {
                    e.draft = e.draft.calendar(c.id()); e.calendarName = c.name(); e.calendarColor = c.color(); e.line = ""; drawCalendar(); showLine();
                });
                menu.show(row);
            });
            Ui.pressable(row, true);
        }
        row.setContentDescription("캘린더 " + name.getText() + (choose ? ", 바꾸기" : ""));
        return row;
    }

    /** 저장: WRITE_CALENDAR first when missing (the save goes on once allowed), the choice once for a repeating event. */
    private void save(View anchor) {
        Edit e = edit; if (e == null || e.busy || !e.readOnly.isEmpty()) return;
        if (!askWrite(() -> save(anchor))) return;
        if (e.repeats()) {
            ui.menu("반복 일정 저장").item("이 일정만", () -> write(e, EventEdit.Scope.ONE, false)).item("모든 반복 일정", () -> write(e, EventEdit.Scope.ALL, false)).show(anchor);
            return;
        }
        write(e, EventEdit.Scope.ONE, false);
    }
    /** 삭제: asked once (a repeating event: this one or all, in a small menu; another: one dialog), then deleted. */
    private void remove(View anchor) {
        Edit e = edit; if (e == null || e.busy || e.fresh() || !e.readOnly.isEmpty()) return;
        if (!askWrite(() -> remove(anchor))) return;
        String name = e.before.title().isBlank() ? "(제목 없음)" : e.before.title();
        if (e.repeats()) {
            ui.menu("‘" + name + "’ 반복 일정을 지울까요?").danger("이 일정만 지우기", () -> write(e, EventEdit.Scope.ONE, true))
                .danger("모든 반복 일정 지우기", () -> write(e, EventEdit.Scope.ALL, true)).show(anchor);
            return;
        }
        Ui.dialog(activity).setTitle("‘" + name + "’ 일정을 지울까요?").setNegativeButton("취소", null)
            .setPositiveButton("지우기", (d, w) -> write(e, EventEdit.Scope.ONE, true)).show();
    }
    /** False (and asked) when the card may not write the calendar yet; then holds next for the answer. */
    private boolean askWrite(Runnable next) {
        if (PhoneCalendar.writable(activity)) return true;
        pending = next;
        if (asking) return false;   // already asked: its answer goes on with this
        asking = true;
        try { activity.requestPermissions(PhoneCalendar.PERMISSIONS, WRITE); }
        catch (RuntimeException refused) { asking = false; pending = null; say("캘린더 쓰기 권한을 물을 수 없었어요."); }
        return false;
    }
    /** The plan carried out off the main thread, then the month read again and the day's list shown with the change. */
    private void write(Edit e, EventEdit.Scope scope, boolean delete) {
        if (edit != e || e.busy) return;
        e.busy = true; e.line = ""; showLine(); drawActions();
        Context app = activity.getApplicationContext(); ZoneId zone = ZoneId.systemDefault();
        EventEdit.Draft wanted = e.draft;
        try {
            io.execute(() -> {
                String why = ""; EventEdit.Draft d = wanted;
                try {
                    if (!delete && e.fresh() && d.calendar() <= 0) {
                        PhoneCalendar.Targets t = PhoneCalendar.targets(app);
                        if (t.main() != null) d = d.calendar(t.main().id());
                    }
                    EventEdit.Plan plan = delete ? EventEdit.delete(e.opened.stored(), e.begin, scope)
                        : e.fresh() ? EventEdit.create(d, zone) : EventEdit.save(e.opened.stored(), e.before, d, e.begin, scope, zone);
                    if (!plan.ok()) why = plan.refused(); else PhoneCalendar.apply(app, plan);
                } catch (SecurityException denied) { why = "캘린더 쓰기 권한이 없어 저장하지 못했어요.";
                } catch (RuntimeException failed) { why = failed.getMessage() == null || failed.getMessage().isBlank() ? "캘린더가 받지 않았어요." : failed.getMessage(); }
                String because = why; LocalDate landed = d.start().toLocalDate();
                activity.runOnUiThread(() -> written(e, because, delete, landed));
            });
        } catch (RuntimeException stopped) { e.busy = false; say("지금은 저장할 수 없어요. 다시 눌러 주세요."); drawActions(); }
    }
    private void written(Edit e, String why, boolean delete, LocalDate landed) {
        e.busy = false;
        if (shown == null) return;
        if (edit != e) {
            // The editor was left (back, ←, +) while it wrote: the outcome still shows over the day's list, the month read again.
            note = why.isEmpty() ? (delete ? "지웠어요." : "저장했어요.") : why;
            if (why.isEmpty()) load(); else if (edit == null) drawList();
            return;
        }
        if (!why.isEmpty()) { e.line = why; showLine(); drawActions(); return; }
        edit = null; note = delete ? "지웠어요." : "저장했어요.";
        if (!delete) { selected = landed; month = YearMonth.from(landed); }
        redraw(); load();
    }
    /** 캘린더 앱에서 열기 for the event in the editor (kept, not the way in). */
    private void openInApp(Edit e) {
        if (e.opened == null) { openApp(); return; }
        long id = e.opened.stored().id(); ZoneId zone = ZoneId.systemDefault();
        Intent view = new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, EventEdit.endMillis(e.before, zone))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { activity.startActivity(view); close(); } catch (RuntimeException none) { openApp(); }
    }
    /** The calendar app at the chosen day. */
    private void openApp() {
        long at = selected.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(at)).build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); close(); }
        catch (RuntimeException none) { /* no calendar app */ }
    }

    /** A scroll view no taller than most (the one-column card within 92% of the screen). */
    static final class Capped extends ScrollView {
        int most;
        Capped(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) {
            if (most > 0) {
                int cap = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(h));
                h = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
            }
            super.onMeasure(w, h);
        }
    }

    /**
     * The weeks of the month, drawn (42 views would be slow to lay out each month): each day's number (today in a filled circle,
     * the chosen one ringed, the other months' faint), its holiday's name in red (a 기념일's quiet), then its events as small
     * colored labels, as many as the cell holds, and "+N". On a wide card the cells take the height there is. While the editor
     * is open its days are washed, and the date being picked is ringed. A tap chooses a day (or the date being picked); a
     * sideways swipe changes the month.
     */
    final class MonthView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint number = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final GestureDetector gestures;
        private final boolean big = wide;
        MonthView() {
            super(activity);
            float sp = activity.getResources().getDisplayMetrics().scaledDensity;
            number.setTextAlign(Paint.Align.CENTER); number.setTextSize((big ? 17 : 14) * sp);
            small.setTextSize((big ? 11 : 9.5f) * sp);
            ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(ui.dp(2)); ring.setColor(Ui.ACCENT);
            gestures = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapUp(MotionEvent e) { tap(e.getX(), e.getY()); return true; }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (a == null || Math.abs(vx) < Math.abs(vy) * 1.2f || Math.abs(b.getX() - a.getX()) < ui.dp(40)) return false;
                    move(vx < 0 ? 1 : -1); return true;
                }
            });
        }
        float cellH() { return big ? Math.max(ui.dp(48), getHeight() / (float) weeks(month)) : ui.dp(62); }
        @Override protected void onMeasure(int w, int h) {
            if (big) setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? ui.dp(100) * weeks(month) : MeasureSpec.getSize(h));
            else setMeasuredDimension(MeasureSpec.getSize(w), Math.round(cellH() * weeks(month)));
        }
        @Override public boolean onTouchEvent(MotionEvent e) { return gestures.onTouchEvent(e) || super.onTouchEvent(e); }
        /** The day under (x, y). */
        LocalDate at(float x, float y) {
            int col = Math.min(6, Math.max(0, (int) (x / (getWidth() / 7f)))), row = Math.min(weeks(month) - 1, Math.max(0, (int) (y / cellH())));
            return firstCell(month).plusDays(row * 7L + col);
        }
        void tap(float x, float y) {
            LocalDate d = at(x, y);
            if (edit != null && edit.picking != 0) { picked(d); return; }
            if (!YearMonth.from(d).equals(month)) { month = YearMonth.from(d); selected = d; redraw(); load(); return; }
            selected = d; invalidate();
            if (edit == null) drawList();
        }
        @Override protected void onDraw(Canvas c) {
            float cw = getWidth() / 7f, ch = cellH(); LocalDate first = firstCell(month);
            float numberY = ui.dp(big ? 19 : 15), radius = ui.dp(big ? 15 : 12), top = ui.dp(big ? 37 : 30), label = ui.dp(big ? 16 : 11), step = ui.dp(big ? 18 : 12.5f);
            LocalDate from = null, to = null, picking = null;
            if (edit != null) {
                from = edit.draft.start().toLocalDate(); to = edit.draft.allDay() || edit.draft.end().toLocalTime().isAfter(LocalTime.MIDNIGHT) ? edit.draft.end().toLocalDate() : edit.draft.end().toLocalDate().minusDays(1);
                if (to.isBefore(from)) to = from;
                if (edit.picking != 0) picking = edit.picking == 1 ? from : edit.draft.end().toLocalDate();
            }
            for (int i = 0; i < weeks(month) * 7; i++) {
                LocalDate d = first.plusDays(i); boolean inMonth = YearMonth.from(d).equals(month);
                float x = (i % 7) * cw, y = (i / 7) * ch, cx = x + cw / 2, ny = y + numberY;
                int alpha = inMonth ? 255 : 90;
                if (from != null && !d.isBefore(from) && !d.isAfter(to)) { fill.setColor(Ui.ACCENT_SOFT); c.drawRoundRect(new RectF(x + ui.dp(1), y + ui.dp(1), x + cw - ui.dp(1), y + ch - ui.dp(1)), ui.dp(8), ui.dp(8), fill); }
                if (d.equals(today)) { fill.setColor(Ui.ACCENT); c.drawCircle(cx, ny, radius, fill); }
                else if (d.equals(selected) && edit == null) { fill.setColor(Ui.ACCENT_SOFT | 0x22000000); c.drawCircle(cx, ny, radius, fill); }
                if (d.equals(picking)) c.drawCircle(cx, ny, radius + ui.dp(2), ring);
                number.setColor(d.equals(today) ? Ui.ON_ACCENT : ink(d)); number.setAlpha(alpha);
                number.setFakeBoldText(d.equals(today) || d.equals(selected));
                c.drawText(String.valueOf(d.getDayOfMonth()), cx, ny - (number.descent() + number.ascent()) / 2, number);
                Day day = days.get(d); float line = y + top;
                if (day == null) continue;
                if (!day.holiday.isEmpty()) {
                    small.setColor(day.off ? Ui.RED : Ui.MUTED); small.setAlpha(alpha); small.setTextAlign(Paint.Align.CENTER);
                    c.drawText(TextUtils.ellipsize(day.holiday, small, cw - ui.dp(4), TextUtils.TruncateAt.END).toString(), cx, line + label * .72f, small);
                    line += label;
                }
                int room;
                if (big) {
                    // As many labels as the cell holds; when some are left, the last line says +N.
                    float space = y + ch - ui.dp(3) - line;
                    int fits = Math.max(0, (int) (space / step));
                    room = day.items.size() <= fits ? day.items.size() : Math.max(0, (int) ((space - ui.dp(13)) / step));
                } else room = Math.min(day.items.size(), day.holiday.isEmpty() ? 2 : 1);
                for (int k = 0; k < room; k++) {
                    Item it = day.items.get(k);
                    RectF r = new RectF(x + ui.dp(2), line, x + cw - ui.dp(2), line + label);
                    fill.setColor((it.color() & 0x00ffffff) | (Ui.DARK ? 0x55000000 : 0x33000000)); fill.setAlpha(inMonth ? fill.getAlpha() : 40); c.drawRoundRect(r, ui.dp(3), ui.dp(3), fill);
                    small.setColor(Ui.TEXT); small.setAlpha(alpha); small.setTextAlign(Paint.Align.LEFT);
                    c.drawText(TextUtils.ellipsize(it.title(), small, cw - ui.dp(big ? 10 : 8), TextUtils.TruncateAt.END).toString(), r.left + ui.dp(big ? 4 : 2), r.bottom - ui.dp(big ? 4 : 2.5f), small);
                    line += step;
                }
                if (day.items.size() > room) {
                    small.setColor(Ui.MUTED); small.setAlpha(alpha); small.setTextAlign(Paint.Align.CENTER);
                    c.drawText("+" + (day.items.size() - room), cx, Math.min(y + ch - ui.dp(2), line + label * .72f), small);
                }
            }
        }
    }
}
