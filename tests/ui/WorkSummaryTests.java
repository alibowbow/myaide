package dev.jun.gyeot;

import static org.junit.Assert.*;

import android.graphics.Typeface;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** 작업창의 공개 요약 표시와 요청 옵션을 실제 서버 연결 없이 검사한다. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class WorkSummaryTests {
    private static void field(MainActivity activity, String name, Object value) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(activity, value);
    }

    private static void refresh(MainActivity activity, String value) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod("refreshWorkSummary", String.class);
        m.setAccessible(true);
        m.invoke(activity, value);
    }

    @Test public void expandedSummaryRendersEmphasisAndCompactsParagraphs() throws Exception {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            TextView head = new TextView(activity), body = new TextView(activity);
            field(activity, "workSummaryHead", head);
            field(activity, "workSummaryBody", body);
            body.setVisibility(View.GONE);
            head.setActivated(true);
            String source = "**저장소 확인**\r\n\r\n**검사 결과 확인**\n\n\n변경할 파일을 확인했습니다.";
            refresh(activity, source);
            assertEquals(View.VISIBLE, body.getVisibility());
            assertEquals("저장소 확인\n검사 결과 확인\n변경할 파일을 확인했습니다.", body.getText().toString());
            assertFalse(body.getText().toString().contains("**"));
            assertTrue(body.getText() instanceof Spanned);
            Spanned rich = (Spanned) body.getText();
            boolean bold = false;
            for (StyleSpan span : rich.getSpans(0, 6, StyleSpan.class)) {
                if ((span.getStyle() & Typeface.BOLD) != 0) bold = true;
            }
            assertTrue("강조 구문은 실제 굵은 글씨로 표시", bold);
            CharSequence previous = body.getText();
            refresh(activity, source);
            assertSame("같은 요약은 다시 렌더링하지 않음", previous, body.getText());
            refresh(activity, "");
            assertEquals(View.GONE, head.getVisibility());
            assertEquals(View.GONE, body.getVisibility());
            assertEquals(0, body.length());
            assertNull(body.getTag());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void foldedPreviewIsReadableAndDoesNotSplitUnicode() throws Exception {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            TextView head = new TextView(activity), body = new TextView(activity);
            field(activity, "workSummaryHead", head);
            field(activity, "workSummaryBody", body);
            body.setVisibility(View.GONE);
            String source = "**초기 확인**\n\n" + "가".repeat(195) + "🚀" + "나".repeat(179);
            refresh(activity, source);
            String preview = head.getText().toString();
            assertFalse(preview.contains("**"));
            assertTrue(preview.endsWith("🚀" + "나".repeat(179)));
            assertFalse(preview.contains("\uFFFD"));
            assertEquals(View.GONE, body.getVisibility());
            head.setActivated(true);
            refresh(activity, source);
            assertTrue(body.getText().toString().startsWith("초기 확인"));
            assertTrue(body.length() > 180);
            head.setActivated(false);
            refresh(activity, source);
            assertEquals(View.GONE, body.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void detailedFallsBackOnceWithoutChangingPersistentSettings() throws Exception {
        WorkClient.SummaryPreview preview = new WorkClient.SummaryPreview(value -> {});
        JSONObject persistent = new JSONObject().put("deadline", "24h");
        JSONObject reasoning = new JSONObject().put("experimental", new JSONObject().put("persistent", persistent));
        JSONObject request = new JSONObject().put("reasoning", reasoning);
        assertTrue(preview.prepare(request, "persistent"));
        assertEquals("detailed", reasoning.getString("summary"));
        JSONObject error = new JSONObject().put("error", new JSONObject()
                .put("param", "reasoning.summary").put("code", "unsupported_value")
                .put("message", "Unsupported value: detailed. Supported values: auto."));
        assertTrue(preview.fallbackToAuto(400, error));
        assertTrue(preview.prepare(request, "persistent"));
        assertEquals("auto", reasoning.getString("summary"));
        assertEquals("24h", reasoning.getJSONObject("experimental").getJSONObject("persistent").getString("deadline"));
        assertFalse("상세도 재시도는 한 번만", preview.fallbackToAuto(400, error));
        preview.disable();
        assertFalse(preview.prepare(new JSONObject().put("reasoning", new JSONObject()), "persistent"));
    }

    @Test public void authenticationAndUnrelatedErrorsNeverTriggerSummaryRetry() throws Exception {
        WorkClient.SummaryPreview preview = new WorkClient.SummaryPreview(value -> {});
        JSONObject request = new JSONObject().put("reasoning", new JSONObject().put("effort", "high"));
        assertTrue(preview.prepare(request, "high"));
        JSONObject refused = new JSONObject().put("error", new JSONObject()
                .put("param", "reasoning.summary").put("message", "Organization verification required for detailed reasoning summaries."));
        assertFalse(preview.fallbackToAuto(400, refused));
        assertFalse(preview.fallbackToAuto(401, refused));
        assertFalse(preview.fallbackToAuto(403, refused));
        assertFalse(preview.fallbackToAuto(429, refused));
        JSONObject unrelated = new JSONObject().put("error", new JSONObject()
                .put("param", "tools[0]").put("message", "Unsupported value: detailed."));
        assertFalse(preview.fallbackToAuto(400, unrelated));
        assertEquals("high", request.getJSONObject("reasoning").getString("effort"));
        assertFalse(preview.prepare(new JSONObject().put("reasoning", new JSONObject()), "none"));
        assertFalse(new WorkClient.SummaryPreview(null).prepare(request, "high"));
    }
}
