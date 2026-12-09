package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.TextView;
import dev.jun.gyeot.core.KakaoAgentCore;
import dev.jun.gyeot.core.KakaoAgentCore.OmniRoute;
import dev.jun.gyeot.core.KakaoAgentCore.ReplyStyle;
import dev.jun.gyeot.core.KakaoAgentCore.Signal;
import dev.jun.gyeot.core.KakaoAgentCore.SnapMode;
import dev.jun.gyeot.core.KakaoAgentCore.Tone;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.KakaoLook;
import java.util.List;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityWindowInfo;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KakaoAgentV2Tests {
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
    public void contextScanDetectsQuestionScheduleLinksPhotosAndPlace() {
        var messages = List.of(
                new Message(0, "집결은 경상대 칠암캠퍼스 앞에서 하자"),
                new Message(1, "토요일 19:30 레이저아레나 예약했어! 시간 괜찮지?")
        );
        var scan = KakaoAgentCore.scan("진주 통치모임", messages, List.of("https://example.com/reserve"), 2);
        assertEquals("진주 통치모임", scan.room());
        assertTrue(scan.hasQuestion());
        assertTrue(scan.hasSchedule());
        assertTrue(scan.hasPlace());
        assertEquals("경상대 칠암캠퍼스", scan.placeSnippet());
        assertEquals(1, scan.linkCount());
        assertEquals(2, scan.photoCount());
        assertFalse(scan.signals().isEmpty());
        assertEquals(Signal.QUESTION, scan.signals().get(0).kind());
        assertTrue(scan.badge().contains("질문"));
        assertTrue(scan.badge().contains("일정"));
    }

    @Test
    public void omniCommandRoutesAcrossAllCapabilities() {
        assertEquals(OmniRoute.CALENDAR, KakaoAgentCore.route("이번 주 약속 캘린더에 등록해줘"));
        assertEquals(OmniRoute.SCROLL_READ, KakaoAgentCore.route("놓친 대화 쭉 읽어줘"));
        assertEquals(OmniRoute.SEARCH, KakaoAgentCore.route("대화에서 숙소 이름 검색해줘"));
        assertEquals(OmniRoute.VISUAL_READ, KakaoAgentCore.route("이 사진 뭐야?"));
        assertEquals(OmniRoute.VISUAL_REPLY, KakaoAgentCore.route("방금 질문에 자연스럽게 답장 초안 써줘"));
        assertEquals(OmniRoute.PHONE_AGENT, KakaoAgentCore.route("마지막 메시지에 좋아요 눌러줘"));
    }

    @Test
    public void adaptiveLayoutDocksOnFoldAndSheetsOnPhone() {
        var fold = KakaoAgentCore.layout(690, 820, SnapMode.FOCUS, true);
        assertTrue(fold.docked());
        assertTrue(fold.dockRight());
        assertTrue(fold.widthDp() >= 308 && fold.widthDp() <= 368);

        var phonePeek = KakaoAgentCore.layout(380, 800, SnapMode.PEEK, true);
        var phoneExpand = KakaoAgentCore.layout(380, 800, SnapMode.EXPAND, true);
        assertFalse(phonePeek.docked());
        assertTrue(phoneExpand.heightDp() > phonePeek.heightDp());
    }

    @Test
    public void visualTaskParsesThreeToneRepliesAndBackwardCompatiblePayload() throws Exception {
        String rich = "{\"status\":\"ready\",\"text\":\"토요일 19:30 모임 확인 요청입니다.\","
                + "\"reply\":\"응 토요일 19:30 괜찮아!\","
                + "\"replies\":{\"short\":\"응 7시 반 가능해!\",\"warm\":\"챙겨줘서 고마워, 7시 반 완전 가능해!\",\"formal\":\"네, 토요일 19:30 참석 가능합니다.\"}}";
        var parsed = KakaoVisualTask.answer(rich);
        assertTrue(parsed.ready());
        assertTrue(parsed.hasVariants());
        assertEquals("응 7시 반 가능해!", parsed.forStyle(ReplyStyle.SHORT));
        assertEquals("챙겨줘서 고마워, 7시 반 완전 가능해!", parsed.forStyle(ReplyStyle.WARM));
        assertEquals("네, 토요일 19:30 참석 가능합니다.", parsed.forStyle(ReplyStyle.FORMAL));

        String legacy = "{\"status\":\"ready\",\"text\":\"요약\",\"reply\":\"알겠어요\"}";
        var oldParsed = KakaoVisualTask.answer(legacy);
        assertTrue(oldParsed.ready());
        assertFalse(oldParsed.hasVariants());
        assertEquals("알겠어요", oldParsed.reply());
    }

    @Test
    public void roomStorePersistsToneInsightsAndLayoutPrefs() {
        var ctx = RuntimeEnvironment.getApplication();
        KakaoRoomStore.clearInsights(ctx);
        KakaoRoomStore.setTone(ctx, "진주 통치모임", Tone.CASUAL);
        assertEquals(Tone.CASUAL, KakaoRoomStore.tone(ctx, "진주 통치모임"));
        assertEquals(Tone.AUTO, KakaoRoomStore.tone(ctx, "다른 방"));

        KakaoRoomStore.setDockRight(ctx, false);
        assertFalse(KakaoRoomStore.dockRight(ctx));
        KakaoRoomStore.setDockRight(ctx, true);

        KakaoRoomStore.setSnapMode(ctx, SnapMode.EXPAND);
        assertEquals(SnapMode.EXPAND, KakaoRoomStore.snapMode(ctx));
        KakaoRoomStore.setSnapMode(ctx, SnapMode.FOCUS);

        KakaoRoomStore.saveInsight(ctx, "진주 통치모임", "답장 초안", "토요일 19:30 모임", "응 가능해!");
        var list = KakaoRoomStore.insights(ctx, "진주 통치모임");
        assertEquals(1, list.size());
        assertEquals("진주 통치모임", list.get(0).room());
        assertEquals("응 가능해!", list.get(0).draft());
        KakaoRoomStore.clearInsights(ctx);
    }

    @Test
    @Config(qualifiers = "w720dp-h840dp")
    public void deskV2ShowsTabsFoldDockingAndThreeToneReviewSwitch() {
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
        sw.setBoundsInScreen(new Rect(0, 0, 1440, 1680));
        shadowOf(service).setWindows(List.of(win));
        shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        PhoneService.fronts = () -> KakaoDeskCore.PKG;
        KakaoRoomStore.clearInsights(service);
        KakaoRoomStore.setDockRight(service, true);
        KakaoDesk desk = new KakaoDesk(service, store);
        try {
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).putBoolean("screenView", true).commit();
            desk.refresh();
            View handle = ReflectionHelpers.getField(desk, "handle");
            assertNotNull(handle);
            assertTrue(handle.performClick());
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(panel);

            // Fold unfolded screen docks to the right edge.
            var attrs = (WindowManager.LayoutParams) panel.getLayoutParams();
            assertEquals(Gravity.END | Gravity.BOTTOM, attrs.gravity);

            // 3-tab Copilot hub is visible.
            assertNotNull(find(panel, "지금 방"));
            assertNotNull(find(panel, "보관함"));
            assertNotNull(find(panel, "방 설정"));
            View modelLine = panel.findViewWithTag(ModelLine.TAG);
            assertNotNull(modelLine);
            assertTrue(modelLine.performClick());
            android.widget.PopupWindow modelMenu = BrowserModelTests.latest();
            assertNotNull(modelMenu);
            assertTrue(modelMenu.isShowing());
            modelMenu.dismiss();

            // Switch to 방 설정 and verify tone profile controls.
            find(panel, "방 설정").performClick();
            assertNotNull(find(panel, "반말"));
            assertNotNull(find(panel, "왼쪽 도킹"));

            // Back to 지금 방, trigger visual review with 3 tone variants and switch instantly.
            find(panel, "지금 방").performClick();
            var page = KakaoChatScreen.page(service);
            int lease = ReflectionHelpers.getField(desk, "previewLease");
            var richAnswer = new KakaoVisualTask.Answer(true, "질문 분석 결과", "기본 답장",
                    "짧은 답장", "다정한 답장", "정중한 답장");
            ReflectionHelpers.callInstanceMethod(desk, "showVisualAnswer",
                    ClassParameter.from(String.class, "답장해줘"),
                    ClassParameter.from(KakaoLook.Task.class, KakaoLook.Task.REPLY),
                    ClassParameter.from(Runnable.class, () -> {}),
                    ClassParameter.from(KakaoChatScreen.Page.class, page),
                    ClassParameter.from(int.class, lease),
                    ClassParameter.from(KakaoVisualTask.Answer.class, richAnswer),
                    ClassParameter.from(KakaoDeskLog.State.class, KakaoDeskLog.State.DONE),
                    ClassParameter.from(android.graphics.Bitmap.class, null));
            assertNotNull(find(panel, "기본 답장"));
            find(panel, "짧게 답장").performClick();
            assertNotNull(find(panel, "짧은 답장"));
            find(panel, "정중하게 답장").performClick();
            assertNotNull(find(panel, "정중한 답장"));

            // Insight was automatically saved to the non-volatile vault.
            assertFalse(KakaoRoomStore.insights(service, page == null ? "" : page.room()).isEmpty());
        } finally {
            desk.close();
            KakaoRoomStore.clearInsights(service);
            store.settings.edit().putBoolean(KakaoDesk.KEY, oldDesk).putBoolean("screenView", oldScreen).commit();
            controller.destroy();
        }
    }
}
