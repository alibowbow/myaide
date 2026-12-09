package dev.jun.gyeot;

import android.content.Intent;
import android.graphics.Rect;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ScrollView;
import android.widget.TextView;
import dev.jun.gyeot.core.KakaoAgentCore.ReplyStyle;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.KakaoLook;
import dev.jun.gyeot.core.WorkBook;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import org.robolectric.shadows.ShadowAccessibilityWindowInfo;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WorkAndKakaoEnhancementsTests {
    private final Supplier<String> savedFront = PhoneService.fronts;

    @After
    public void restore() {
        PhoneService.fronts = savedFront;
    }

    private static View find(View v, String text) {
        if (text.equals(v.getContentDescription()) || (v instanceof TextView t && text.contentEquals(t.getText()))) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) {
            View hit = find(g.getChildAt(i), text);
            if (hit != null) return hit;
        }
        return null;
    }

    @Test
    public void workThreadShowsDateDividersTimestampsAndOpensAtBottom() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = app.store();
        long day1 = LocalDateTime.of(2026, 12, 8, 9, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long day2 = LocalDateTime.of(2026, 12, 9, 21, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        String[] idHolder = {""};
        store.changeWorks(works -> {
            JSONObject thread = WorkBook.create(works, "첫째 날 질문", day1);
            idHolder[0] = thread.optString("id");
            JSONArray msgs = thread.optJSONArray("messages");
            for (int i = 0; i < 12; i++) {
                long t = i < 6 ? day1 + i * 60_000L : day2 + (i - 6) * 60_000L;
                try {
                    msgs.put(new JSONObject().put("role", i % 2 == 0 ? WorkBook.USER : "assistant")
                            .put("text", "긴 테스트 메시지 번호 " + i + "\n".repeat(4))
                            .put("by", WorkBook.GEMINI)
                            .put("at", t));
                } catch (Exception ignored) {}
            }
            return null;
        });
        String id = idHolder[0];

        Intent intent = new Intent().putExtra("tab", 3).putExtra("work", id);
        var controller = Robolectric.buildActivity(MainActivity.class, intent).setup();
        try {
            MainActivity activity = controller.get();
            View root = activity.getWindow().getDecorView();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));

            assertNotNull(find(root, MainActivity.workDayLabel(day1)));
            assertNotNull(find(root, MainActivity.workDayLabel(day2)));
            assertNotNull(find(root, MainActivity.workTimeLabel(day1)));

            ScrollView scroll = ReflectionHelpers.getField(activity, "scroll");
            View body = ReflectionHelpers.getField(activity, "body");
            assertNotNull(scroll);
            assertNotNull(body);
            // Measure and layout to verify bottom scroll after opening fresh.
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            if (body.getHeight() > scroll.getHeight()) {
                assertTrue("work screen should open near bottom, scrollY=" + scroll.getScrollY(),
                        scroll.getScrollY() > 0);
            }
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void kakaoCalendarJumpNavigatesMonthsAndClicksTargetDay() {
        assertEquals(YearMonth.of(2024, 5), KakaoCalendar.parseMonthHeader("2024년 5월"));
        assertEquals(YearMonth.of(2024, 5), KakaoCalendar.parseMonthHeader("2024.05"));
        assertTrue(KakaoCalendar.navControl(true, "com.kakao.talk:id/btn_prev_month", ""));
        assertTrue(KakaoCalendar.navControl(false, null, "다음 달"));
        assertEquals(Integer.valueOf(18), KakaoCalendar.parseDayNumber("18", null, YearMonth.of(2024, 5)));

        // Simulated state machine: room -> calendar (2024-06) -> prev month (2024-05) -> tap day 18.
        AtomicInteger step = new AtomicInteger(0);
        AtomicInteger clickedDay = new AtomicInteger(0);
        Supplier<AccessibilityNodeInfo> screen = () -> {
            int s = step.get();
            if (s == 0) {
                var search = KakaoPhotoTests.view("search_button", null, new Rect(700, 10, 780, 70));
                search.setContentDescription("검색");
                search.setClickable(true);
                ((ShadowAccessibilityNodeInfo) shadowOf(search)).setOnPerformActionListener((a, args) -> {
                    if (a == AccessibilityNodeInfo.ACTION_CLICK) { step.set(1); return true; }
                    return false;
                });
                return KakaoPhotoTests.view("root", null, new Rect(0, 0, 800, 1000),
                        KakaoPhotoTests.view("title", "모임", new Rect(10, 0, 300, 60)),
                        search,
                        KakaoPhotoTests.list("message_list", new Rect(0, 80, 800, 780),
                                KakaoPhotoTests.view("message_text", "안녕", new Rect(20, 100, 300, 160))));
            }
            if (s == 1) {
                var cal = KakaoPhotoTests.view("search_calendar", null, new Rect(600, 10, 680, 70));
                cal.setContentDescription("달력");
                cal.setClickable(true);
                ((ShadowAccessibilityNodeInfo) shadowOf(cal)).setOnPerformActionListener((a, args) -> {
                    if (a == AccessibilityNodeInfo.ACTION_CLICK) { step.set(2); return true; }
                    return false;
                });
                return KakaoPhotoTests.view("root", null, new Rect(0, 0, 800, 1000), cal);
            }
            String header = s == 2 ? "2024년 6월" : "2024년 5월";
            var prev = KakaoPhotoTests.view("prev_month", null, new Rect(40, 120, 120, 180));
            prev.setContentDescription("이전 달");
            prev.setClickable(true);
            ((ShadowAccessibilityNodeInfo) shadowOf(prev)).setOnPerformActionListener((a, args) -> {
                if (a == AccessibilityNodeInfo.ACTION_CLICK) { step.set(3); return true; }
                return false;
            });
            var day18 = KakaoPhotoTests.view("day_18", "18", new Rect(300, 400, 380, 460));
            day18.setClickable(true);
            ((ShadowAccessibilityNodeInfo) shadowOf(day18)).setOnPerformActionListener((a, args) -> {
                if (a == AccessibilityNodeInfo.ACTION_CLICK) { clickedDay.set(18); return true; }
                return false;
            });
            return KakaoPhotoTests.view("root", null, new Rect(0, 0, 800, 1000),
                    KakaoPhotoTests.view("month_header", header, new Rect(200, 120, 500, 180)),
                    prev, day18);
        };

        AtomicReference<KakaoCalendar.JumpResult> result = new AtomicReference<>();
        KakaoCalendar.jumpToDate(screen, LocalDate.of(2024, 5, 18), () -> true, result::set);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertNotNull(result.get());
        assertTrue(result.get().jumped());
        assertEquals(LocalDate.of(2024, 5, 18), result.get().landedDate());
        assertEquals(18, clickedDay.get());
    }

    @Test
    public void analysisShowsOnlyAnalysisWithOnDemandPresetReplyButtons() {
        var controller = Robolectric.buildService(PhoneService.class).create();
        PhoneService service = controller.get();
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean oldDesk = store.settings.getBoolean(KakaoDesk.KEY, false);
        boolean oldScreen = store.screenView();
        var root = KakaoPhotoTests.room();
        ReflectionHelpers.setField(root, "mWindowId", 7);
        var win = AccessibilityWindowInfo.obtain();
        ShadowAccessibilityWindowInfo sw = Shadow.extract(win);
        sw.setType(AccessibilityWindowInfo.TYPE_APPLICATION);
        sw.setRoot(root);
        sw.setActive(true);
        sw.setBoundsInScreen(new Rect(0, 0, 800, 1000));
        shadowOf(service).setWindows(List.of(win));
        shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        PhoneService.fronts = () -> KakaoDeskCore.PKG;
        KakaoDesk desk = new KakaoDesk(service, store);
        try {
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).putBoolean("screenView", true).commit();
            desk.refresh();
            ((View) ReflectionHelpers.getField(desk, "handle")).performClick();
            View panel = ReflectionHelpers.getField(desk, "panel");
            int lease = ReflectionHelpers.getField(desk, "previewLease");
            var page = KakaoChatScreen.page(service);

            ReflectionHelpers.callInstanceMethod(desk, "showVisualAnswer",
                    ClassParameter.from(String.class, "대화 분석해줘"),
                    ClassParameter.from(KakaoLook.Task.class, KakaoLook.Task.READ),
                    ClassParameter.from(Runnable.class, () -> {}),
                    ClassParameter.from(KakaoChatScreen.Page.class, page),
                    ClassParameter.from(int.class, lease),
                    ClassParameter.from(KakaoVisualTask.Answer.class, new KakaoVisualTask.Answer(true, "핵심 요약: 토요일 19:30 모임 확정")),
                    ClassParameter.from(KakaoDeskLog.State.class, KakaoDeskLog.State.DONE),
                    ClassParameter.from(android.graphics.Bitmap.class, null));

            assertNotNull(find(panel, "핵심 요약: 토요일 19:30 모임 확정"));
            assertNull("analysis-only screen should not auto-open send reply button", find(panel, "답장 보내기"));
            for (ReplyStyle style : ReplyStyle.values()) {
                assertNotNull("preset button: " + style.label, find(panel, style.label + " 답장 생성"));
            }
        } finally {
            desk.close();
            store.settings.edit().putBoolean(KakaoDesk.KEY, oldDesk).putBoolean("screenView", oldScreen).commit();
            controller.destroy();
        }
    }

    @Test
    public void workElapsedFormatterAndNullCancelGuardWorkCleanly() {
        assertEquals("0초", MainActivity.formatWorkElapsed(0));
        assertEquals("42초", MainActivity.formatWorkElapsed(42));
        assertEquals("1분", MainActivity.formatWorkElapsed(60));
        assertEquals("2분 15초", MainActivity.formatWorkElapsed(135));

        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = app.store();
        assertThrows(java.io.IOException.class, () ->
                MyTubeClient.askScoped(store, ScopedModels.schoolSetup(store), "test", "hello", null, null));
    }
}
