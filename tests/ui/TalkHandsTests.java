package dev.jun.gyeot;

import android.content.Context;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 음성 대화 does a plain phone order the 음성조작 way before its model (2026-12-08 19:09–19:15 기록; 준: "음성조작모드에서는 잘
 * 되던 것들이 음성대화모드에서는 잘 안돼"): "어, 이제 LP 플레이어 들어가볼래" went to a hidden AI 브라우저 task, "빨리 홈 화면을
 * 먼저 가야지" and "내 휴대폰 홈으로 가라니까" opened this app's own screens, "아, 개념 글 들어가보자" over Chrome ran 15.7 s out of
 * sight. Now each is done here with no AI; and 개발자 옵션의 '최소 너비' by voice.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class TalkHandsTests {
    private final List<JSONObject> acts = new ArrayList<>(), taps = new ArrayList<>();
    private final java.util.function.BiFunction<Context, String, JSONObject> realScreens = TalkHands.screens;
    private final java.util.function.BiFunction<Context, JSONObject, JSONObject> realTaps = TalkHands.taps;
    private final TalkHands.Runner realRunner = TalkHands.runner;
    private final java.util.function.Function<String, String> realPlaces = TalkHands.screenPlaces;
    private final java.util.function.Supplier<String> realFront = TalkHands.front;
    private final java.util.function.BiFunction<Context, String, String> realInstalled = TalkHands.installed;

    @After public void restore() {
        TalkHands.screens = realScreens; TalkHands.taps = realTaps; TalkHands.runner = realRunner; TalkHands.screenPlaces = realPlaces;
        TalkHands.front = realFront; TalkHands.installed = realInstalled;
        SmallestWidthSwitch.runner = SmallestWidthSwitch.PHONE; SmallestWidthSwitch.widths = SmallestWidthSwitch::phoneWidths;
    }
    private void fakes() throws Exception {
        TalkHands.runner = (c, act, words, overlay) -> { acts.add(act); return new BuddyVoice.Outcome("했어요", false, null); };
        // A site in Chrome: its tabs 전체 · 개념글 · 공지.
        JSONArray elements = new JSONArray()
            .put(new JSONObject().put("id", "e3").put("text", "전체").put("flags", "click"))
            .put(new JSONObject().put("id", "e7").put("text", "개념글").put("flags", "click"))
            .put(new JSONObject().put("id", "e9").put("text", "공지").put("flags", "click"));
        JSONObject screen = new JSONObject().put("ok", true).put("snapshot_id", "s1").put("app", "Chrome").put("elements", elements);
        TalkHands.screens = (c, words) -> screen;
        TalkHands.taps = (c, tap) -> { taps.add(tap); return dev.jun.gyeot.core.Jsons.obj("ok", true); };
        TalkHands.screenPlaces = words -> "";
    }
    private TalkHands.Done quick(String words) {
        Context c = RuntimeEnvironment.getApplication();
        return TalkHands.quick(c, ((GyeotApp) c).store(), words, null, false, false, false, null);
    }

    @Test public void theRecordsWordsAreDoneWithNoAi() throws Exception {
        fakes();
        TalkHands.Done lp = quick("어, 이제 LP 플레이어 들어가볼래");
        assertNotNull("the LP page", lp);
        assertEquals("home_page", lp.act().optString("tool"));
        assertEquals("LP", lp.act().optString("page"));

        TalkHands.Done home = quick("홈 화면을 안 갔잖아. 빨리 홈 화면을 먼저 가야지");
        assertNotNull("the last sentence: the phone's home", home);
        assertEquals("phone_key", home.act().optString("tool")); assertEquals("home", home.act().optString("key"));

        TalkHands.Done phoneHome = quick("야, 홈이 아니야 이거는. 내 휴대폰 홈으로 가라니까");
        assertNotNull("내 휴대폰 홈 is the phone's home", phoneHome);
        assertEquals("home", phoneHome.act().optString("key"));

        TalkHands.Done tab = quick("아, 개념 글 들어가보자");
        assertNotNull("the tab on the screen in front, pressed", tab);
        assertTrue(tab.ok());
        assertEquals(1, taps.size()); assertEquals("e7", taps.get(0).optString("element"));
        assertEquals("‘개념글’ 눌렀어요", tab.line());

        assertNull("a question is the talk's", quick("오늘 날씨 어때"));
        assertNull("no such control: the talk's", quick("댓글 들어가보자"));
    }

    @Test public void theSmallestWidthIsSetFromDeveloperOptions() throws Exception {
        fakes();
        TalkHands.Done width = quick("최소 너비 키워 줘");
        assertNotNull(width);
        assertEquals("screen_width", width.act().optString("tool"));
        assertEquals("up", width.act().optString("how"));

        // BuddyActs: the width asked from the setting's own number (the switch reads it), said once seen.
        int[] now = {411};
        List<Integer> asked = new ArrayList<>();
        SmallestWidthSwitch.widths = c -> new int[]{now[0], 411};
        SmallestWidthSwitch.runner = (c, ask, widths, done) -> {
            int before = now[0], target = dev.jun.gyeot.core.SmallestWidth.target(ask, before, widths[1]);
            if (dev.jun.gyeot.core.SmallestWidth.reached(before, target)) { done.accept(new SmallestWidthSwitch.Result("", before, before, true)); return; }
            asked.add(target); now[0] = target; done.accept(new SmallestWidthSwitch.Result("", before, target, true));
        };
        BuddyVoice.Outcome o = offMain(new JSONObject().put("tool", "screen_width").put("how", "up").put("value", 40));
        assertEquals(List.of(451), asked);
        assertFalse(o.missed());
        assertEquals("최소 너비 411dp → 451dp로 바꿨어요", o.say());
        // Already there: nothing pressed.
        o = offMain(new JSONObject().put("tool", "screen_width").put("how", "set").put("value", 451));
        assertEquals(1, asked.size());
        assertTrue(o.say(), o.say().contains("이미 451dp"));
        // Pressed but not seen (2026-12-08 21:39: the app's reading was 1.6 times off): never said to have failed.
        SmallestWidthSwitch.runner = (c, ask, widths, done) -> done.accept(new SmallestWidthSwitch.Result("", 1089, 670, false));
        o = offMain(new JSONObject().put("tool", "screen_width").put("how", "set").put("value", 670));
        assertFalse(o.missed());
        assertTrue(o.say(), o.say().contains("670dp로 넣고 확인을 눌렀어요") && !o.say().contains("바뀌지 않았"));
        // A failure says why.
        SmallestWidthSwitch.runner = (c, ask, widths, done) -> done.accept(SmallestWidthSwitch.Result.failed("개발자 옵션이 꺼져 있어요", 411));
        o = offMain(new JSONObject().put("tool", "screen_width").put("how", "set").put("value", 100));
        assertTrue(o.missed()); assertTrue(o.say(), o.say().contains("개발자 옵션이 꺼져"));
    }

    /**
     * 2026-12-08 21:35–21:37 (준: "트레이딩뷰 앱을 조작 안하고 엉뚱한 짓을 하고 열었다고 거짓말을 해"): "이더리움 차트 켜줄래" over
     * TradingView became a web search and "트레이딩뷰에서 이더리움 차트 띄워줘" a hidden AI 브라우저 tab. Both are a phone task on
     * TradingView, as 음성조작 does it (TalkHands.appTask, used by the talk's tool calls).
     */
    @Test public void anOrderOnAnAppIsAPhoneTaskThere() {
        Context c = RuntimeEnvironment.getApplication();
        TalkHands.installed = (ctx, name) -> name.replace(" ", "").startsWith("트레이딩뷰") ? "TradingView" : null;
        TalkHands.front = () -> "com.tradingview.tradingviewapp";
        TalkHands.AppTask named = TalkHands.appTask(c, "트레이딩뷰에서 이더리움 차트 띄워줘");
        assertNotNull("the app named", named);
        assertEquals("TradingView", named.app());
        assertTrue(named.request(), named.request().startsWith("트레이딩뷰에서 이더리움 차트 띄워줘") && named.request().contains("ETH"));
        TalkHands.AppTask front = TalkHands.appTask(c, "이더리움 차트 켜줄래");
        assertNotNull("the app in front", front);
        assertFalse("phone task with that app: " + front.args(), front.args().optString("app").isEmpty());
        assertTrue(front.request(), front.request().contains("ETH"));
        assertNull("a question is the talk's", TalkHands.appTask(c, "이더리움 시세 얼마야?"));
        assertNull("the AI 브라우저 is its own", TalkHands.appTask(c, "AI 브라우저에서 이더리움 차트 띄워줘"));
        TalkHands.front = () -> c.getPackageName();
        assertNull("this app in front, nothing named: not an app's", TalkHands.appTask(c, "이더리움 차트 켜줄래"));
        assertNotNull("named, whatever is in front", TalkHands.appTask(c, "트레이딩뷰에서 이더리움 차트 띄워줘"));
    }
    /** BuddyActs.run as the voice runs it: off the main thread, the main looper turning meanwhile. */
    private BuddyVoice.Outcome offMain(JSONObject act) throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        java.util.concurrent.atomic.AtomicReference<BuddyVoice.Outcome> got = new java.util.concurrent.atomic.AtomicReference<>();
        Thread t = new Thread(() -> got.set(BuddyActs.run(c, act, "최소 너비", false)));
        t.start();
        for (int i = 0; i < 400 && t.isAlive(); i++) { shadowOf(Looper.getMainLooper()).idle(); t.join(10); }
        assertFalse("ended", t.isAlive());
        return got.get();
    }
}
