package dev.jun.gyeot;

import android.content.Context;
import android.os.PowerManager;
import android.view.View;
import android.view.WindowManager;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.List;
import java.util.function.Supplier;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KakaoDeskTests {
    private static boolean hasDescription(View v, String label) {
        if (label.equals(v.getContentDescription())) return true;
        if (v instanceof android.view.ViewGroup group) for (int i = 0; i < group.getChildCount(); i++)
            if (hasDescription(group.getChildAt(i), label)) return true;
        return false;
    }

    private static View button(View v, String text) {
        if (text.equals(v.getContentDescription()) || (v instanceof android.widget.TextView t && text.contentEquals(t.getText()))) return v;
        if (v instanceof android.view.ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View hit = button(group.getChildAt(i), text);
            if (hit != null) return hit;
        }
        return null;
    }
    @Test public void panelIsOptInAndOnlyOverKakaoTalk() {
        var controller = Robolectric.buildService(PhoneService.class).create();
        PhoneService service = controller.get();
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean old = store.settings.getBoolean(KakaoDesk.KEY, false);
        Supplier<String> front = PhoneService.fronts;
        KakaoDesk desk = new KakaoDesk(service, store);
        try {
            shadowOf(service).setWindows(List.of());
            shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
            PhoneService.fronts = () -> KakaoDeskCore.PKG;
            store.settings.edit().putBoolean(KakaoDesk.KEY, false).commit();
            desk.refresh();
            assertNull(ReflectionHelpers.getField(desk, "handle"));
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).commit();
            desk.refresh();
            View chip = ReflectionHelpers.getField(desk, "handle");
            assertNotNull("KakaoTalk gets a side handle", chip);
            assertTrue(chip.performClick());
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(panel);
            for (String label : List.of("대화 분석", "링크 열기", "폰유즈", "매크로", "사용 기록", "최근 카톡 알림"))
                assertTrue("quick menu entry: " + label, hasDescription(panel, label));
            WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) panel.getLayoutParams();
            assertNotEquals("outside touches still reach KakaoTalk", 0, attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            // 준: "카카오 팝업톡기능 캡쳐나 녹화 막지 말아줘": screenshots and screen recordings show the desk as it is.
            assertEquals("the desk is not kept out of screenshots or recordings", 0, attrs.flags & WindowManager.LayoutParams.FLAG_SECURE);
            assertEquals("nor its handle", 0, ((WindowManager.LayoutParams) chip.getLayoutParams()).flags & WindowManager.LayoutParams.FLAG_SECURE);
            button(panel, "매크로").performClick();
            for (String label : List.of("약속을 캘린더에", "질문 모아 답장 초안", "공감한 뒤 인용 답장", "내 매크로 만들기"))
                assertNotNull(label, button(panel, label));
            button(panel, "← 작업대").performClick();
            button(panel,"폰유즈").performClick();
            assertNull(button(panel,"위로 스크롤")); assertNull(button(panel,"아래로 스크롤"));
            assertNotNull(button(panel,"카톡에서 실행"));
            button(panel,"GPT 디시전").performClick(); assertNotNull(button(panel,"✓ GPT 디시전"));
            button(panel,"AI 모델").performClick(); assertNotNull(button(panel,"✓ AI 모델"));
            button(panel,"← 작업대").performClick();
            assertNotNull(button(panel, "본문 검색"));
            var fifty = new KakaoTextSearch("a").fromLines(java.util.stream.IntStream.rangeClosed(1, 50).mapToObj(i -> i + " a").toList());
            ReflectionHelpers.callInstanceMethod(desk, "searchResults",
                ReflectionHelpers.ClassParameter.from(String.class, "a"),
                ReflectionHelpers.ClassParameter.from(KakaoChatScreen.Result.class, new KakaoChatScreen.Result(List.of(), "50개 확인")),
                ReflectionHelpers.ClassParameter.from(List.class, fifty), ReflectionHelpers.ClassParameter.from(int.class, 0));
            android.widget.ListView hits = ReflectionHelpers.getField(desk, "resultList");
            assertEquals(50, hits.getCount());
            hits.performItemClick(hits.getAdapter().getView(49, null, hits), 49, 49);
            assertNotNull(button(panel, "1 a"));
            button(panel, "← 검색 결과").performClick();
            button(panel, "새 검색").performClick(); button(panel, "← 작업대").performClick();
            button(panel, "사용 기록").performClick();
            assertNotNull(button(panel, "사용 기록 켜짐 · 끄기"));
            button(panel, "방금 동작에 문제 표시").performClick();
            button(panel, "기록 복사").performClick();
            var clip = service.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
            assertNotNull(clip);
            String copied = clip.getItemAt(0).getText().toString();
            assertTrue(copied.contains("Android API"));
            assertTrue(copied.indexOf("톡 작업대 · 열림") < copied.indexOf("문제 표시 · 직전 동작 확인"));
            button(panel, "기록 지우기").performClick();
            button(panel, "모두 지우기").performClick();
            assertNotNull(button(panel, "아직 기록이 없어요."));
            PhoneService.fronts = () -> "com.example.other";
            desk.refresh();
            assertNull("the panel closes outside Kakao", ReflectionHelpers.getField(desk, "panel"));
            assertNull(ReflectionHelpers.getField(desk, "handle"));
        } finally {
            desk.close(); PhoneService.fronts = front;
            store.settings.edit().putBoolean(KakaoDesk.KEY, old).commit();
            controller.destroy();
        }
    }
}
