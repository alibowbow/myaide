package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.KakaoRoomGuess;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 준의 톡 사용 기록(0.4.789~0.4.803): every screen line said "방 이름 없음", '최근 20개 가져오기' ended at the 3~14
 * visible bubbles ("일부만 확인"), '기간 본문 검색' ended at once with 0개, and '카톡 달력 열기' failed in 14ms with no
 * reason. KakaoTalk names its header with an id this app did not know and gives no row positions ("위치 0").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class KakaoRoomTests {
    private static AccessibilityNodeInfo node(String id, CharSequence text, Rect at, AccessibilityNodeInfo... children) {
        var n = AccessibilityNodeInfo.obtain(); n.setPackageName("com.kakao.talk"); n.setClassName("android.view.View");
        if (id != null) n.setViewIdResourceName("com.kakao.talk:id/" + id);
        n.setText(text); n.setEnabled(true); n.setVisibleToUser(true); n.setBoundsInScreen(at);
        for (var child : children) ((ShadowAccessibilityNodeInfo) shadowOf(n)).addChild(child);
        return n;
    }
    private static AccessibilityNodeInfo button(String id, String label, Rect at) {
        var b = node(id, null, at); b.setContentDescription(label); b.setClickable(true); return b;
    }
    /** A chat room: back arrow with the unread badge, the title and member count in an unknown header, the transcript, the field. */
    private static AccessibilityNodeInfo chat(Rect pane, String title, AccessibilityNodeInfo... extra) { return chat(pane, title, true, extra); }
    private static AccessibilityNodeInfo chat(Rect pane, String title, boolean withField, AccessibilityNodeInfo... extra) {
        int x = pane.left, w = pane.width();
        var back = button("btn_back", "뒤로", new Rect(x, 30, x + 60, 90));
        var badge = node("unread_badge", "12", new Rect(x + 60, 40, x + 100, 80));
        var name = node("custom_header_label", title, new Rect(x + 110, 35, x + 400, 85));
        var count = node("custom_header_count", "4", new Rect(x + 410, 40, x + 440, 80));
        var header = node("app_header", null, new Rect(x, 20, x + w, 100), back, badge, name, count);
        var rows = new ArrayList<AccessibilityNodeInfo>();
        for (int i = 0; i < 5; i++) {
            int top = 200 + i * 120;
            rows.add(node("chat_row", null, new Rect(x, top, x + w, top + 100), node("message_text", "메시지 " + i, new Rect(x + 20, top, x + w - 20, top + 100))));
        }
        var list = node("chat_log", null, new Rect(x, 160, x + w, 820), rows.toArray(new AccessibilityNodeInfo[0]));
        list.setClassName("androidx.recyclerview.widget.RecyclerView");
        var field = node("input_box", null, new Rect(x, 830, x + w, 890)); field.setEditable(true); field.setClassName("android.widget.EditText");
        var all = new ArrayList<>(withField ? List.of(header, list, field) : List.of(header, list)); all.addAll(List.of(extra));
        return node("pane", null, pane, all.toArray(new AccessibilityNodeInfo[0]));
    }

    @Test public void theTitleIsTheFirstWordedTextAboveTheTranscript() {
        var texts = List.of(new KakaoRoomGuess.Text("99+", 60, 40, 100, 80), new KakaoRoomGuess.Text("주말 모임", 110, 35, 400, 85),
            new KakaoRoomGuess.Text("4명", 410, 40, 450, 80), new KakaoRoomGuess.Text("공지 내일 7시", 0, 110, 800, 150),
            new KakaoRoomGuess.Text("메뉴", 700, 30, 780, 90));
        assertEquals("주말 모임", KakaoRoomGuess.pick(texts, 0, 160, 800));
        // Beside the transcript, not above it: the chat list pane of an unfolded Fold.
        assertEquals("", KakaoRoomGuess.pick(List.of(new KakaoRoomGuess.Text("전체 대화", 0, 30, 300, 90)), 320, 160, 800));
        assertEquals("", KakaoRoomGuess.pick(List.of(new KakaoRoomGuess.Text("검색", 0, 30, 300, 90), new KakaoRoomGuess.Text("+5", 0, 30, 300, 90)), 0, 160, 800));
        assertEquals("custom_header_label", KakaoRoomGuess.idName("com.kakao.talk:id/custom_header_label"));
        assertEquals("", KakaoRoomGuess.idName("com.kakao.talk:id/제목"));
    }

    @Test public void aRoomWithAnUnknownHeaderIsKnownByItsTitleAndOnlyAChatIsARoom() {
        var scan = new KakaoChatScreen.Scan();
        var page = KakaoChatScreen.read(chat(new Rect(0, 0, 800, 900), "주말 모임"), scan, false);
        assertNotNull(page); assertEquals("주말 모임", page.room()); assertEquals(5, page.messages().size());
        assertTrue(scan.roomGuessed); assertFalse(scan.roomNamed);
        assertTrue(scan.headIds.toString(), scan.headIds.containsAll(List.of("btn_back", "custom_header_label")));
        assertTrue(scan.listIds.toString(), scan.listIds.contains("chat_log"));
        // Unfolded: the chat list on the left has its own header; the room's title is the one over the transcript.
        var left = node("rooms_pane", null, new Rect(0, 0, 320, 900), node("rooms_title", "전체 대화", new Rect(0, 30, 320, 90)));
        var fold = node("root", null, new Rect(0, 0, 1100, 900), left, chat(new Rect(320, 0, 1100, 900), "엄마"));
        assertEquals("엄마", KakaoChatScreen.read(fold, null, false).room());
        // A screen with no message field and no known title stays unread: the guess never makes a list into a room.
        assertNull(KakaoChatScreen.read(chat(new Rect(0, 0, 800, 900), "채팅방 목록 같은 화면", false), null, false));
    }

    /** A transcript that only scrolls, like 준's ("이전/다음/위치 1/0/0"): forward is offered only below the newest. */
    private static AccessibilityNodeInfo scrollOnly(AtomicInteger start, int total, int shown, int step) {
        var list = AccessibilityNodeInfo.obtain();
        Runnable offer = () -> {
            list.removeAction(AccessibilityAction.ACTION_SCROLL_FORWARD); list.removeAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if (start.get() + shown < total) list.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
            if (start.get() > 0) list.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
        };
        offer.run();
        ((ShadowAccessibilityNodeInfo) shadowOf(list)).setOnPerformActionListener((action, args) -> {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) start.set(Math.min(total - shown, start.get() + step));
            else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) start.set(Math.max(0, start.get() - step));
            else return false;
            offer.run(); return true;
        });
        return list;
    }

    @Test public void twentyAreReadByScrollingInARoomWithNoTitleAndTheViewComesBack() {
        var start = new AtomicInteger(22); var list = scrollOnly(start, 30, 8, 5);
        Supplier<KakaoChatScreen.Page> visible = () -> new KakaoChatScreen.Page(10, "", list,
            IntStream.range(start.get(), start.get() + 8).mapToObj(i -> new Message(-1, "메시지 " + i)).toList(), List.of(), List.of());
        var out = new ArrayList<KakaoChatScreen.Result>();
        KakaoChatScreen.recent(visible, () -> true, out::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertEquals(1, out.size());
        assertEquals(KakaoDeskLog.State.DONE, out.get(0).state());
        assertEquals(20, out.get(0).lines().size());
        assertEquals("메시지 10", out.get(0).lines().get(0)); assertEquals("메시지 29", out.get(0).lines().get(19));
        assertEquals("back where the user was", 22, start.get());
        // Another list (another room opened meanwhile) is never joined in.
        start.set(22); var other = scrollOnly(new AtomicInteger(0), 30, 8, 5); var reads = new AtomicInteger();
        out.clear();
        KakaoChatScreen.recent(() -> new KakaoChatScreen.Page(10, "", reads.incrementAndGet() == 1 ? list : other,
            IntStream.range(start.get(), start.get() + 8).mapToObj(i -> new Message(-1, "메시지 " + i)).toList(), List.of(), List.of()), () -> true, out::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        assertEquals(1, out.size()); assertEquals(KakaoDeskLog.State.MOVED, out.get(0).state()); assertTrue(out.get(0).lines().isEmpty());
    }

    private static Supplier<KakaoChatScreen.Page> dated(AtomicInteger start) {
        var list = scrollOnly(start, 60, 8, 5); LocalDate first = LocalDate.of(2024, 1, 1);
        return () -> new KakaoChatScreen.Page(4, "", list,
            IntStream.range(start.get(), start.get() + 8).mapToObj(i -> new Message(-1, i == 13 ? "약속 장소 정했어" : "메시지 " + i)).toList(),
            List.of(), List.of(), IntStream.range(start.get(), start.get() + 8).mapToObj(i -> first.plusDays(i / 3)).toList());
    }
    @Test public void aPeriodIsReachedByPagingBackWhenKakaoGivesNoRowPositions() {
        var start = new AtomicInteger(52); var visible = dated(start);
        var results = new ArrayList<KakaoChatScreen.Result>(); var found = new ArrayList<KakaoTextSearch.Hit>(); var pages = new ArrayList<Integer>();
        var listener = new KakaoDateSearch.Listener() {
            public void progress(int read, int matches) {}
            public void walking(LocalDate seen, int page) { pages.add(page); }
            public void done(KakaoChatScreen.Result result, List<KakaoTextSearch.Hit> matches) { results.add(result); found.addAll(matches); }
        };
        new KakaoDateSearch(visible, visible, () -> true, () -> false, KakaoPeriod.parse("2024-01-05"), "", listener).start(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));
        assertEquals(1, results.size()); assertEquals(KakaoDeskLog.State.JUMPED, results.get(0).state());
        assertTrue("on the day: " + start.get(), start.get() <= 12 && start.get() + 8 > 12);
        assertTrue(pages.size() > 5);
        // With words: only that day's bubbles are read and the match is found.
        var again = new AtomicInteger(52); visible = dated(again); results.clear();
        new KakaoDateSearch(visible, visible, () -> true, () -> false, KakaoPeriod.parse("2024-01-05"), "약속", listener).start(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));
        assertEquals(1, results.size()); assertEquals(KakaoDeskLog.State.DONE, results.get(0).state());
        assertEquals(1, found.size()); assertEquals("약속 장소 정했어", found.get(0).message().text());
    }

    @Test public void theCalendarOpensThroughTheSearchButtonOrSaysWhyNot() {
        var screen = new AtomicReference<AccessibilityNodeInfo>();
        var calendarTaps = new AtomicInteger();
        var calendar = button("search_date_icon", "날짜로 이동", new Rect(700, 820, 780, 890));
        ((ShadowAccessibilityNodeInfo) shadowOf(calendar)).setOnPerformActionListener((a, b) -> { calendarTaps.incrementAndGet(); return true; });
        var searching = node("search_root", null, new Rect(0, 0, 800, 900), node("search_field", "", new Rect(0, 20, 600, 100)), calendar);
        var search = button("toolbar_icon_2", "채팅방 내 검색", new Rect(620, 30, 690, 90));
        ((ShadowAccessibilityNodeInfo) shadowOf(search)).setOnPerformActionListener((a, b) -> { screen.set(searching); return true; });
        screen.set(chat(new Rect(0, 0, 800, 900), "주말 모임", search));
        var out = new ArrayList<KakaoCalendar.Outcome>();
        KakaoCalendar.open(screen::get, () -> true, out::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertEquals(List.of(new KakaoCalendar.Outcome(true, "")), out); assertEquals(1, calendarTaps.get());
        // No search button: the reason and the ids of the buttons that were there, for the next fix.
        out.clear(); screen.set(chat(new Rect(0, 0, 800, 900), "주말 모임"));
        KakaoCalendar.open(screen::get, () -> true, out::add);
        assertEquals(1, out.size()); assertFalse(out.get(0).ok());
        assertTrue(out.get(0).why(), out.get(0).why().startsWith(KakaoCalendar.NO_SEARCH) && out.get(0).why().contains("btn_back"));
        out.clear(); screen.set(node("friends", null, new Rect(0, 0, 800, 900), node("title", "친구", new Rect(0, 30, 300, 90))));
        KakaoCalendar.open(screen::get, () -> true, out::add);
        assertEquals(KakaoCalendar.NOT_ROOM, out.get(0).why());
        assertFalse("a picture of a calendar is not the button", KakaoCalendar.control(true, null, "달력 사진"));
        assertTrue(KakaoCalendar.control(false, null, "채팅방 내 검색"));
    }

    @Test public void theUseLogSaysHowTheRoomWasKnownAndWhyAStepStopped() {
        var log = new KakaoDeskLog(RuntimeEnvironment.getApplication()); log.clear();
        var scan = new KakaoChatScreen.Scan();
        KakaoChatScreen.read(chat(new Rect(0, 0, 800, 900), "주말 모임"), scan, false);
        log.screen(scan);
        log.record(KakaoDeskLog.Action.CALENDAR, KakaoDeskLog.State.FAILED, -1, -1, -1, KakaoCalendar.NO_SEARCH + " · 버튼 id btn_back");
        log.record(KakaoDeskLog.Action.PHONE_GOAL, KakaoDeskLog.State.PARTIAL, -1, -1, -1,
            KakaoDeskTools.why(false, "디시전이 다음 동작을 정하지 못했어요. 현재 화면을 확인해 주세요."));
        String lines = log.lines();
        assertTrue(lines, lines.contains("방 이름 추정") && lines.contains("머리 id btn_back") && lines.contains("목록 id chat_log"));
        assertFalse("never the title or a message", lines.contains("주말 모임") || lines.contains("메시지 0"));
        assertTrue(lines, lines.contains("카톡 달력 열기 · 실행 실패 · 검색 버튼 없음 · 버튼 id btn_back"));
        assertTrue(lines, lines.contains("카톡 연속 조작 · 일부만 확인 · 디시전 멈춤"));
        assertEquals("", KakaoDeskTools.why(true, "다 했어요"));
        assertEquals("중지", KakaoDeskTools.why(false, "톡 폰유즈를 중지했어요."));
        assertEquals("카톡이 앞에 없음", KakaoDeskTools.why(false, "카카오톡이 앞에 있을 때만 실행해요."));
    }
}
