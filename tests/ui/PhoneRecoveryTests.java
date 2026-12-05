package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * Phone steps recover on the real executor (PhoneService.run over an accessibility tree), as on the drive's YouTube search
 * page: the model read the page, the suggestion rows filled in, and its tap on a row's unlabeled ↖ was judged and then refused
 * ("판단한 대상과 현재 요소가 달라요"), a spoken round trip. Now the very view is found again on the fresh read and tapped once.
 * press_enter on a search key taps it, and on a search bar's frame enters its field, instead of "입력칸이 아니에요".
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
public class PhoneRecoveryTests {
    private static final String YT = "com.google.android.youtube";
    private PhoneService phone;

    @Before public void start() throws Exception {
        phone = Robolectric.buildService(PhoneService.class).create().get();
        set("instance", phone);
        PhoneService.gate.arm();
    }
    @After public void end() throws Exception { PhoneService.gate.stop(); set("instance", null); }
    private static void set(String name, Object value) throws Exception { Field f = PhoneService.class.getDeclaredField(name); f.setAccessible(true); f.set(null, value); }

    private static AccessibilityNodeInfo node(String cls, String text, String desc, Rect box, boolean clickable, boolean editable) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        n.setPackageName(YT); n.setClassName(cls); n.setBoundsInScreen(box); n.setVisibleToUser(true); n.setEnabled(true);
        n.setClickable(clickable); n.setEditable(editable);
        if (text != null) n.setText(text);
        if (desc != null) n.setContentDescription(desc);
        return n;
    }
    /** A root over these children, sealed as Android hands it (findFocus asks for that). */
    private static AccessibilityNodeInfo root(AccessibilityNodeInfo... children) throws Exception {
        AccessibilityNodeInfo r = node("android.widget.FrameLayout", null, null, new Rect(0, 0, 1080, 2340), false, false);
        for (AccessibilityNodeInfo c : children) ((ShadowAccessibilityNodeInfo) shadowOf(r)).addChild(c);
        AccessibilityNodeInfo.class.getMethod("setSealed", boolean.class).invoke(r, true);
        return r;
    }
    private static Rect row(int top) { return new Rect(0, top, 900, top + 140); }
    private static Rect fill(int top) { return new Rect(920, top + 30, 1040, top + 110); }
    private void show(AccessibilityNodeInfo root) { shadowOf(phone).setRootInActiveWindow(root); }
    private JSONObject run(JSONObject args) {
        AtomicReference<JSONObject> got = new AtomicReference<>();
        PhoneService.run(args.has("action") ? "phone_action" : "phone_screen", args, PhoneService.gate.ticket(), () -> {}, "유튜브에서 한로로 입춘 틀어 줘", false, got::set);
        for (int i = 0; i < 40 && got.get() == null; i++) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        assertNotNull("the phone answered", got.get());
        return got.get();
    }
    private static String id(JSONObject screen, String text, String desc, int top) {
        JSONArray all = screen.optJSONArray("elements");
        for (int i = 0; i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (text != null && !text.equals(e.optString("text"))) continue;
            if (desc != null && !desc.equals(e.optString("desc"))) continue;
            if (top >= 0 && e.optJSONArray("bounds").optInt(1) != top) continue;
            return e.optString("id");
        }
        throw new AssertionError("no element " + text + " " + desc + " at " + top);
    }

    @Test public void aTapOnAPageThatFilledInIsFoundAgainAndRun() throws Exception {
        AccessibilityNodeInfo field = node("android.widget.EditText", "한로로", null, new Rect(0, 100, 1080, 220), true, true);
        AccessibilityNodeInfo arrow = node("android.widget.ImageView", null, null, fill(440), true, false);
        AccessibilityNodeInfo chosen = node("android.view.ViewGroup", "한로로 입춘", null, row(440), true, false);
        show(root(field, node("android.view.ViewGroup", "한로로", null, row(300), true, false), node("android.widget.ImageView", null, null, fill(300), true, false),
            chosen, arrow,
            node("android.view.ViewGroup", "한로로 사랑하게 될 거야", null, row(580), true, false), node("android.widget.ImageView", null, null, fill(580), true, false)));
        JSONObject read = run(new JSONObject());
        assertTrue(read.toString(), read.optBoolean("ok"));
        String tapped = id(read, null, null, 470);
        // The page goes on while the model decides (one more row comes in below); its ↖ is the same view in the same row,
        // and no window event ends the reading.
        show(root(field, node("android.view.ViewGroup", "한로로", null, row(300), true, false), node("android.widget.ImageView", null, null, fill(300), true, false),
            chosen, arrow,
            node("android.view.ViewGroup", "한로로 사랑하게 될 거야", null, row(580), true, false), node("android.widget.ImageView", null, null, fill(580), true, false),
            node("android.view.ViewGroup", "한로로 입춘 노래방", null, row(720), true, false)));
        JSONObject result = run(new JSONObject().put("action", "tap").put("element", tapped).put("snapshot_id", read.getString("snapshot_id")));
        assertTrue("tapped, not refused: " + result, result.optBoolean("ok"));
        assertEquals("found again by the very view", "same_node", result.getJSONObject("rebound").optString("how"));
        assertTrue("the model is told it was found again", result.optBoolean("reread"));
        assertTrue("the ↖ it chose was the one pressed", ((ShadowAccessibilityNodeInfo) shadowOf(arrow)).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK));
        assertNotNull("with the screen after it", result.optJSONObject("screen_after"));
    }
    /**
     * The drive's own case: the suggestions filled in and the ↖ view of '한로로 입춘' now sits in the row of '한로로 입춘 가사'.
     * The same view is not the same control: pressing it filled the box with the wrong words. Refused, with the screen of now.
     */
    @Test public void theArrowOfARowReusedForAnotherSuggestionIsNotPressed() throws Exception {
        AccessibilityNodeInfo field = node("android.widget.EditText", "한로로", null, new Rect(0, 100, 1080, 220), true, true);
        AccessibilityNodeInfo arrow = node("android.widget.ImageView", null, null, fill(440), true, false);
        AccessibilityNodeInfo rowView = node("android.view.ViewGroup", "한로로 입춘", null, row(440), true, false);
        show(root(field, node("android.view.ViewGroup", "한로로", null, row(300), true, false), node("android.widget.ImageView", null, null, fill(300), true, false),
            rowView, arrow,
            node("android.view.ViewGroup", "한로로 사랑하게 될 거야", null, row(580), true, false), node("android.widget.ImageView", null, null, fill(580), true, false)));
        JSONObject read = run(new JSONObject());
        String tapped = id(read, null, null, 470);
        rowView.setText("한로로 입춘 가사");
        show(root(field, node("android.view.ViewGroup", "한로로 입춘 라이브", null, row(300), true, false), node("android.widget.ImageView", null, null, fill(300), true, false),
            rowView, arrow,
            node("android.view.ViewGroup", "한로로 입춘 1시간", null, row(580), true, false), node("android.widget.ImageView", null, null, fill(580), true, false),
            node("android.view.ViewGroup", "한로로 입춘 노래방", null, row(720), true, false)));
        JSONObject result = run(new JSONObject().put("action", "tap").put("element", tapped).put("snapshot_id", read.getString("snapshot_id")));
        assertFalse("refused: " + result, result.optBoolean("ok"));
        assertFalse("the reused ↖ was not pressed", ((ShadowAccessibilityNodeInfo) shadowOf(arrow)).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK));
        assertNotNull("the screen of now to go on from", result.optJSONObject("screen_after"));
    }

    /**
     * A password field is an essential guard: the refusal is the user's to get past, never "do not tell the user and go on"
     * (the voice kept trying and tapped 로그인 with an empty field).
     */
    @Test public void aTapOnAPasswordFieldIsLeftToTheUser() throws Exception {
        AccessibilityNodeInfo password = node("android.widget.EditText", null, "비밀번호", new Rect(0, 400, 1080, 520), true, true);
        password.setPassword(true);
        show(root(node("android.widget.TextView", "로그인", null, new Rect(0, 100, 1080, 220), false, false), password,
            node("android.widget.Button", "로그인", null, new Rect(0, 700, 1080, 820), true, false)));
        JSONObject read = run(new JSONObject());
        JSONObject result = run(new JSONObject().put("action", "tap").put("element", id(read, "[비밀번호]", null, 400)).put("snapshot_id", read.getString("snapshot_id")));
        assertFalse(result.toString(), result.optBoolean("ok"));
        assertTrue("the user's to do: " + result, result.optBoolean("requires_user"));
        assertEquals("user_only", result.optString("error_code"));
        assertFalse("never told to keep it from the user: " + result.optString("next"), result.optString("next").contains("사용자에게 말하지 말고"));
        assertTrue(result.optString("next"), result.optString("next").contains("사용자"));
    }
    @Test public void pressEnterRunsTheSearchKeyOrTheFieldInsideTheBar() throws Exception {
        AccessibilityNodeInfo key = node("android.widget.ImageButton", null, "검색", new Rect(920, 100, 1060, 220), true, false);
        AccessibilityNodeInfo frame = node("android.view.ViewGroup", null, "검색창", new Rect(0, 80, 900, 240), true, false);
        AccessibilityNodeInfo field = node("android.widget.EditText", "입춘", null, new Rect(40, 100, 880, 220), true, true);
        ((ShadowAccessibilityNodeInfo) shadowOf(frame)).addChild(field);
        show(root(frame, key, node("android.widget.TextView", "추천 영상", null, row(400), false, false)));
        JSONObject read = run(new JSONObject());
        JSONObject pressed = run(new JSONObject().put("action", "press_enter").put("element", id(read, null, "검색", -1)).put("snapshot_id", read.getString("snapshot_id")));
        assertTrue("Enter on the search key taps it: " + pressed, pressed.optBoolean("ok"));
        assertEquals("press_enter", pressed.optString("as"));
        assertTrue("the key was pressed", ((ShadowAccessibilityNodeInfo) shadowOf(key)).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK));

        read = run(new JSONObject());
        JSONObject entered = run(new JSONObject().put("action", "press_enter").put("element", id(read, null, "검색창", -1)).put("snapshot_id", read.getString("snapshot_id")));
        assertTrue("Enter on the bar's frame goes to its field: " + entered, entered.optBoolean("ok"));
        assertTrue("the field took Enter", ((ShadowAccessibilityNodeInfo) shadowOf(field)).getPerformedActions().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()));

        // The drive's own case: the query's words on the results page, no field anywhere. Nothing runs, and it says what is there.
        show(root(node("android.widget.TextView", "한로로 입춘", null, new Rect(140, 100, 900, 220), false, false),
            node("android.view.ViewGroup", "한로로 (HANRORO) - 입춘", null, row(400), true, false)));
        read = run(new JSONObject());
        String words = id(read, "한로로 입춘", null, -1);
        JSONObject none = run(new JSONObject().put("action", "press_enter").put("element", words).put("snapshot_id", read.getString("snapshot_id")));
        assertFalse(none.optBoolean("ok"));
        assertEquals("no_field", none.optString("error_code"));
        assertTrue(none.optString("error"), none.optString("error").contains(words) && none.optString("error").contains("결과를 tap"));
        assertTrue("goes on from the screen at once, without asking the user: " + none.optString("next"), none.optString("next").contains("사용자에게 말하지 말고"));
    }
    /**
     * 2026-12-06 05:37:56: a phone job ended "폰 조작이 중지됐어요." three seconds after GPT took over, and nothing in the phone
     * log said who had switched phone control off. Android's onInterrupt (any app may ask every accessibility service to stop
     * its feedback) no longer stops it; a stop that cancels running work says who stopped it.
     */
    @Test public void aStopThatCancelsAJobSaysWhoAndAnInterruptStopsNothing() throws Exception {
        AppStore store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        dev.jun.gyeot.core.PhoneGate.Task job = PhoneService.gate.task();
        try (AutoCloseable watch = PhoneService.gate.watch(job.ticket, () -> job.cancel("폰 조작이 중지됐어요."))) {
            phone.onInterrupt();
            assertNull("an interrupt cancels nothing", job.stopped());
            assertTrue("phone control stays on", PhoneService.gate.armed());
            job.check();
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("Android가 접근성 피드백을 멈추라고 함(onInterrupt) · 하던 작업은 그대로"));
            PhoneService.stopByUser("멈춤 버튼");
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("폰 조작이 중지됐어요.", job.stopped());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("폰 조작 꺼짐 · 멈춤 버튼 · 하던 작업 1개 멈춤"));
        }
        // Nothing running: a stop says nothing.
        int lines = store.phoneLogText().split("\n").length;
        PhoneService.gate.arm();
        PhoneService.stop("퍼레 폰 작업이 끝나 끔");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(store.phoneLogText(), lines, store.phoneLogText().split("\n").length);
    }
}
