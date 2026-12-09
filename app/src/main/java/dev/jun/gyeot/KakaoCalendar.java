package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opens KakaoTalk's native chat search calendar and can jump directly to a target date. */
final class KakaoCalendar {
    private KakaoCalendar() {}
    private static final int MAX_MONTH_STEPS = 24;

    static boolean control(boolean calendar, String id, String label) {
        String name = id == null ? "" : id.substring(id.lastIndexOf('/')+1).toLowerCase(Locale.ROOT);
        String text = label == null ? "" : label.strip().replaceAll("\\s+","").toLowerCase(Locale.ROOT);
        return calendar ? CALENDAR.contains(text)
            || name.matches("(?:btn_|button_|menu_|action_|search_|iv_|img_)?(?:calendar|search_calendar|search_by_date|date_search|date_picker|calendar_view)(?:_button|_btn|_icon|_image)?")
            : SEARCH.contains(text)
            || name.matches("(?:btn_|button_|menu_|action_|toolbar_|iv_|img_)?(?:chat_|room_|chatroom_)?search(?:_button|_btn|_icon|_image|_menu)?");
    }
    // Labels KakaoTalk and Android use for these two buttons. Whole labels only: "달력 사진" is a picture, not the button.
    private static final Set<String> CALENDAR = Set.of("달력","달력보기","달력열기","달력으로이동","날짜","날짜로이동","날짜이동","날짜검색",
        "날짜로검색","날짜로찾기","날짜선택","날짜선택하기","캘린더","calendar","searchbydate","datepicker");
    private static final Set<String> SEARCH = Set.of("검색","검색하기","대화검색","대화내용검색","대화방검색","채팅검색","채팅방검색","채팅방내검색",
        "대화내검색","채팅내용검색","메시지검색","돋보기","search","searchchat","searchinchat","searchmessages");
    private static final Set<String> PREV_MONTH = Set.of("이전달","지난달","이전월","전달","이전","<","‹","previousmonth","prevmonth","previous","prev");
    private static final Set<String> NEXT_MONTH = Set.of("다음달","다음월","다음",">","›","nextmonth","next");
    private static final Pattern HEADER_YM = Pattern.compile("(20\\d{2})\\s*(?:년|[.\\-/])\\s*(\\d{1,2})\\s*(?:월|\\.)?");
    private static final Pattern DAY_DESC = Pattern.compile("(?:20\\d{2}\\s*년\\s*)?(?:(\\d{1,2})\\s*월\\s*)?(\\d{1,2})\\s*일");

    /** Why "카톡 달력 열기" did not open it: this app's fixed words for the use log. */
    static final String NOT_ROOM = "채팅방 화면 아님", NO_SEARCH = "검색 버튼 없음", NO_PRESS = "검색 버튼이 눌리지 않음",
        NO_CALENDAR = "검색 화면에 달력 버튼 없음", LEFT = "카톡 화면이 바뀜", STOPPED = "중지";
    record Outcome(boolean ok, String why) {
        static Outcome done() { return new Outcome(true, ""); }
        static Outcome failed(String why) { return new Outcome(false, why); }
    }
    record JumpResult(boolean jumped, boolean calendarOpened, LocalDate landedDate, String detail) {
        static JumpResult moved(LocalDate date) { return new JumpResult(true, true, date, "카톡 달력으로 " + date + "로 이동했어요."); }
        static JumpResult openedOnly(String detail) { return new JumpResult(false, true, null, detail); }
        static JumpResult failed(String detail) { return new JumpResult(false, false, null, detail); }
    }

    static AccessibilityNodeInfo button(AccessibilityNodeInfo root, boolean calendar) { return button(root, calendar, null); }
    /** {@code ids}, when given, collects the view id names of the clickable controls seen: KakaoTalk's structure for the log. */
    static AccessibilityNodeInfo button(AccessibilityNodeInfo root, boolean calendar, KakaoChatScreen.Scan ids) {
        if (root == null || !KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()))) return null;
        var queue = new ArrayDeque<AccessibilityNodeInfo>(); queue.add(root);
        var bounds = new Rect(); root.getBoundsInScreen(bounds);
        AccessibilityNodeInfo match = null;
        for (int scanned = 0; !queue.isEmpty() && scanned < 300; scanned++) {
            var n = queue.removeFirst(); String type = String.valueOf(n.getClassName());
            if (!n.isVisibleToUser() || !KakaoDeskCore.PKG.equals(String.valueOf(n.getPackageName())) || n.isEditable() || n.isPassword()
                || type.endsWith("ListView") || type.endsWith("RecyclerView") || type.contains("WebView")) continue;
            var box = new Rect(); n.getBoundsInScreen(box);
            if (ids != null && !box.isEmpty() && n.isClickable() && (calendar || box.centerY() < bounds.top + bounds.height()/3)) ids.head(n);
            if (!box.isEmpty() && (calendar || box.centerY() < bounds.top + bounds.height()/3) && (control(calendar,n.getViewIdResourceName(),String.valueOf(n.getContentDescription()))
                || control(calendar,null,String.valueOf(n.getText())))) {
                var b=n;
                for (int parent=0; b!=null && parent<3 && !b.isClickable(); parent++) b=b.getParent();
                if (b!=null && b.isClickable() && b.isEnabled()) { if (match!=null && !match.equals(b)) return null; match=b; }
            }
            for (int i=0; i<n.getChildCount() && queue.size()<300; i++) { var child=n.getChild(i); if (child!=null) queue.addLast(child); }
        }
        return match;
    }

    static YearMonth parseMonthHeader(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher m = HEADER_YM.matcher(text.strip());
        if (!m.find()) return null;
        try {
            int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2));
            return mo >= 1 && mo <= 12 ? YearMonth.of(y, mo) : null;
        } catch (Exception invalid) { return null; }
    }

    static boolean navControl(boolean prev, String id, String label) {
        String name = id == null ? "" : id.substring(id.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        String text = label == null ? "" : label.strip().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if (prev) {
            return PREV_MONTH.contains(text)
                    || name.matches("(?:btn_|button_|iv_|img_|calendar_|month_)?(?:prev|previous|left|before)(?:_month|_btn|_button|_arrow|_icon)?");
        }
        return NEXT_MONTH.contains(text)
                || name.matches("(?:btn_|button_|iv_|img_|calendar_|month_)?(?:next|right|after)(?:_month|_btn|_button|_arrow|_icon)?");
    }

    static Integer parseDayNumber(String text, String desc, YearMonth shown) {
        if (text != null) {
            String t = text.strip();
            if (t.matches("\\d{1,2}")) {
                int d = Integer.parseInt(t);
                if (d >= 1 && d <= (shown == null ? 31 : shown.lengthOfMonth())) return d;
            }
        }
        if (desc != null) {
            Matcher m = DAY_DESC.matcher(desc);
            if (m.find()) {
                if (shown != null && m.group(1) != null && Integer.parseInt(m.group(1)) != shown.getMonthValue()) return null;
                int d = Integer.parseInt(m.group(2));
                if (d >= 1 && d <= (shown == null ? 31 : shown.lengthOfMonth())) return d;
            }
        }
        return null;
    }

    static YearMonth visibleMonth(AccessibilityNodeInfo root) {
        if (root == null) return null;
        var queue = new ArrayDeque<AccessibilityNodeInfo>();
        queue.add(root);
        for (int scanned = 0; !queue.isEmpty() && scanned < 350; scanned++) {
            var n = queue.removeFirst();
            if (!n.isVisibleToUser()) continue;
            YearMonth ym = parseMonthHeader(n.getText() == null ? null : n.getText().toString());
            if (ym != null) return ym;
            ym = parseMonthHeader(n.getContentDescription() == null ? null : n.getContentDescription().toString());
            if (ym != null) return ym;
            for (int i = 0; i < n.getChildCount() && queue.size() < 350; i++) {
                var child = n.getChild(i);
                if (child != null) queue.addLast(child);
            }
        }
        return null;
    }

    static AccessibilityNodeInfo monthNavButton(AccessibilityNodeInfo root, boolean prev) {
        if (root == null) return null;
        var queue = new ArrayDeque<AccessibilityNodeInfo>();
        queue.add(root);
        for (int scanned = 0; !queue.isEmpty() && scanned < 350; scanned++) {
            var n = queue.removeFirst();
            if (!n.isVisibleToUser()) continue;
            if (navControl(prev, n.getViewIdResourceName(), n.getContentDescription() == null ? null : n.getContentDescription().toString())
                    || navControl(prev, null, n.getText() == null ? null : n.getText().toString())) {
                var b = n;
                for (int p = 0; b != null && p < 3 && !b.isClickable(); p++) b = b.getParent();
                if (b != null && b.isClickable() && b.isEnabled()) return b;
            }
            for (int i = 0; i < n.getChildCount() && queue.size() < 350; i++) {
                var child = n.getChild(i);
                if (child != null) queue.addLast(child);
            }
        }
        return null;
    }

    record DayChoice(AccessibilityNodeInfo node, int day) {}

    /** Picks the exact enabled day cell if present, else the nearest enabled day on or after target in the month. */
    static DayChoice pickDayNode(AccessibilityNodeInfo root, LocalDate target, YearMonth shown) {
        if (root == null || target == null) return null;
        var queue = new ArrayDeque<AccessibilityNodeInfo>();
        queue.add(root);
        DayChoice exact = null, after = null, nearest = null;
        int want = target.getDayOfMonth();
        for (int scanned = 0; !queue.isEmpty() && scanned < 450; scanned++) {
            var n = queue.removeFirst();
            if (!n.isVisibleToUser() || n.isEditable()) continue;
            Integer day = parseDayNumber(
                    n.getText() == null ? null : n.getText().toString(),
                    n.getContentDescription() == null ? null : n.getContentDescription().toString(),
                    shown);
            if (day != null) {
                var b = n;
                for (int p = 0; b != null && p < 3 && !b.isClickable(); p++) b = b.getParent();
                if (b != null && b.isClickable() && b.isEnabled()) {
                    if (day == want) { exact = new DayChoice(b, day); break; }
                    if (day > want && (after == null || day < after.day())) after = new DayChoice(b, day);
                    if (nearest == null || Math.abs(day - want) < Math.abs(nearest.day() - want)) nearest = new DayChoice(b, day);
                }
            }
            for (int i = 0; i < n.getChildCount() && queue.size() < 450; i++) {
                var child = n.getChild(i);
                if (child != null) queue.addLast(child);
            }
        }
        if (exact != null) return exact;
        return after != null ? after : nearest;
    }

    static void open(PhoneService service, BooleanSupplier active, Consumer<Outcome> done) {
        open(() -> KakaoChatScreen.root(service), active, done);
    }
    static void open(Supplier<AccessibilityNodeInfo> screen, BooleanSupplier active, Consumer<Outcome> done) {
        if (!active.getAsBoolean()) { done.accept(Outcome.failed(STOPPED)); return; }
        var ids = new KakaoChatScreen.Scan();
        try {
            var root = screen.get();
            if (KakaoChatScreen.read(root,null,true) == null) { done.accept(Outcome.failed(NOT_ROOM)); return; }
            var calendar = button(root,true,ids);
            if (calendar != null) { done.accept(pressed(calendar, NO_CALENDAR, ids)); return; }
            var search = button(root,false,ids);
            if (search == null) { done.accept(Outcome.failed(why(NO_SEARCH, ids))); return; }
            if (!search.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { done.accept(Outcome.failed(NO_PRESS)); return; }
            await(screen,active,done,ids,10);
        } catch (RuntimeException unavailable) { done.accept(Outcome.failed(LEFT)); }
    }

    /** Opens Kakao's chat search calendar via magnifying glass and taps the target date (or nearest active chat date). */
    static void jumpToDate(PhoneService service, LocalDate target, BooleanSupplier active, Consumer<JumpResult> done) {
        jumpToDate(() -> KakaoChatScreen.root(service), target, active, done);
    }

    static void jumpToDate(Supplier<AccessibilityNodeInfo> screen, LocalDate target, BooleanSupplier active, Consumer<JumpResult> done) {
        if (target == null) { done.accept(JumpResult.failed("이동할 날짜가 없어요.")); return; }
        open(screen, active, out -> {
            if (!out.ok()) { done.accept(JumpResult.failed(out.why())); return; }
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> navigateCalendar(screen, target, active, done, 0, 5), 260);
        });
    }

    private static void navigateCalendar(Supplier<AccessibilityNodeInfo> screen, LocalDate target,
                                         BooleanSupplier active, Consumer<JumpResult> done,
                                         int steps, int waitTries) {
        if (!active.getAsBoolean()) { done.accept(JumpResult.failed(STOPPED)); return; }
        Handler h = new Handler(Looper.getMainLooper());
        try {
            var root = screen.get();
            if (root == null || !KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()))) {
                done.accept(JumpResult.failed(LEFT)); return;
            }
            YearMonth shown = visibleMonth(root);
            if (shown == null) {
                if (waitTries > 1) h.postDelayed(() -> navigateCalendar(screen, target, active, done, steps, waitTries - 1), 220);
                else done.accept(JumpResult.openedOnly("카톡 달력을 열었어요. 원하는 날짜를 눌러 이동해 주세요."));
                return;
            }
            YearMonth want = YearMonth.from(target);
            if (shown.equals(want)) {
                DayChoice pick = pickDayNode(root, target, shown);
                if (pick != null && pick.node().performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    done.accept(JumpResult.moved(LocalDate.of(shown.getYear(), shown.getMonthValue(), pick.day())));
                } else {
                    done.accept(JumpResult.openedOnly(shown.getYear() + "년 " + shown.getMonthValue() + "월 달력을 열었어요. 대화가 있는 날짜를 눌러 주세요."));
                }
                return;
            }
            if (steps >= MAX_MONTH_STEPS) {
                done.accept(JumpResult.openedOnly("카톡 달력을 열었어요. 상단 연도·월을 눌러 " + want.getYear() + "년 " + want.getMonthValue() + "월로 이동해 주세요."));
                return;
            }
            boolean goPrev = want.isBefore(shown);
            AccessibilityNodeInfo nav = monthNavButton(root, goPrev);
            if (nav == null || !nav.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                done.accept(JumpResult.openedOnly("카톡 달력을 열었어요. 원하는 월·날짜를 직접 눌러 주세요."));
                return;
            }
            h.postDelayed(() -> navigateCalendar(screen, target, active, done, steps + 1, 3), 220);
        } catch (RuntimeException unavailable) {
            done.accept(JumpResult.failed(LEFT));
        }
    }

    private static Outcome pressed(AccessibilityNodeInfo button, String why, KakaoChatScreen.Scan ids) {
        return button.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? Outcome.done() : Outcome.failed(why(why, ids));
    }
    private static String why(String reason, KakaoChatScreen.Scan ids) {
        return ids.headIds.isEmpty() ? reason : reason + " · 버튼 id " + String.join(",", ids.headIds);
    }
    // Kakao may open its chat search as a screen of its own: any KakaoTalk window that shows the calendar button is the one.
    private static void await(Supplier<AccessibilityNodeInfo> screen,BooleanSupplier active,Consumer<Outcome> done,
                              KakaoChatScreen.Scan ids,int left) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!active.getAsBoolean()) { done.accept(Outcome.failed(STOPPED)); return; }
            try {
                var root = screen.get();
                if (root == null || !KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()))) { done.accept(Outcome.failed(LEFT)); return; }
                ids.headIds.clear();
                var button = button(root,true,ids);
                if (button != null) done.accept(pressed(button, NO_CALENDAR, ids));
                else if (left > 1) await(screen,active,done,ids,left-1);
                else done.accept(Outcome.failed(why(NO_CALENDAR, ids)));
            } catch (RuntimeException gone) { done.accept(Outcome.failed(LEFT)); }
        },200);
    }
}
