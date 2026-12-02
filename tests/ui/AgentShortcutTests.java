package dev.jun.gyeot;

import android.Manifest;
import android.app.Application;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.AgentPresets;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.GrokWork;
import dev.jun.gyeot.core.Jsons;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 에이전트 바로가기 (준, 2026-11-29: "홈에 에이전트 실행 바로가기 버튼 만들어줘. 그 버튼을 누르면 정해둔 기능 버튼이 위성 팝업 버튼으로
 * 뜨고, 그 중 하나는 grok으로 x포함해서 최신 증시 관련 뉴스만 알려주기. 최신일수록 좋고 12시간 이내 뉴스로만."): the presets kept and
 * edited in the home screen's prefs; 증시 뉴스's request carries the time now and the 12-hour cutoff as exact KST timestamps and asks
 * Grok for web and X search (X from the cutoff's date); its run is one of 퍼레's jobs whose result opens with its sources as links;
 * Grok not connected says so with its settings page one tap away; a failure says what failed and when; the presets' sheet on
 * the home screen is compact.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AgentShortcutTests {
    private Application app;
    private static final String SHOTS = "/tmp/claude-0/-home-user/138b3987-18a5-5339-9471-114de8ffce30/scratchpad/agent";

    /**
     * Grok as the app reaches it (GrokWorkClient.Session): what was asked is kept, the answers are given in turn; or a stream
     * the test feeds event by event (feed, its stop closing it), or what it throws (thrown, an Error too).
     */
    static final class FakeGrok implements GrokWorkClient.Session {
        final String account; final List<JSONObject> asked = new java.util.concurrent.CopyOnWriteArrayList<>(); final List<Object[]> answers = new ArrayList<>();
        volatile java.io.InputStream feed; volatile Throwable thrown;
        FakeGrok(String account) { this.account = account; }
        FakeGrok answer(int status, String body) { answers.add(new Object[]{status, body}); return this; }
        FakeGrok feed(java.io.InputStream body) { feed = body; return this; }
        FakeGrok throwing(Throwable t) { thrown = t; return this; }
        @Override public String accountId() { return account; }
        @Override public void check(String expected) { if (!account.equals(expected)) throw new IllegalStateException("account changed"); }
        @Override public OpenAiAccount.Http.Exchange responses(JSONObject body, String expected, AtomicReference<Runnable> cancel, Runnable guard) {
            asked.add(body);
            if (thrown instanceof Error e) throw e;
            if (thrown instanceof RuntimeException e) throw e;
            java.io.InputStream in = feed;
            if (in != null) {
                // The app's stop closes the connection, as Http.open's does.
                if (cancel != null) cancel.set(() -> { try { in.close(); } catch (java.io.IOException ignored) {} });
                return new OpenAiAccount.Http.Exchange(200, in, () -> {});
            }
            Object[] a = answers.get(Math.min(asked.size() - 1, answers.size() - 1));
            return new OpenAiAccount.Http.Exchange((int) a[0], new ByteArrayInputStream(((String) a[1]).getBytes(StandardCharsets.UTF_8)), () -> {});
        }
    }
    /** A response body the test writes as it goes: each send arrives as Grok would stream it; read blocks until then; close ends it. */
    static final class Feed extends java.io.InputStream {
        private static final byte[] END = new byte[0];
        private final java.util.concurrent.LinkedBlockingQueue<byte[]> queue = new java.util.concurrent.LinkedBlockingQueue<>();
        private byte[] now = new byte[0]; private int at; private volatile boolean closed;
        void send(String event) { queue.add(event.getBytes(StandardCharsets.UTF_8)); }
        void event(JSONObject event) { send("data: " + event + "\n\n"); }
        @Override public void close() { closed = true; queue.add(END); }
        @Override public int read() throws java.io.IOException { byte[] one = new byte[1]; int n = read(one, 0, 1); return n < 0 ? -1 : one[0] & 0xff; }
        @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
            while (at >= now.length) {
                byte[] next;
                try { next = queue.take(); } catch (InterruptedException e) { throw new java.io.InterruptedIOException(); }
                if (next == END) { if (closed) throw new java.io.IOException("Socket closed"); return -1; }
                now = next; at = 0;
            }
            int n = Math.min(len, now.length - at); System.arraycopy(now, at, b, off, n); at += n; return n;
        }
    }
    static final String ANSWER = "- **11월 29일 14:20 KST** 코스피가 외국인 매수로 1.2% 올랐어요. ([연합뉴스](https://www.yna.co.kr/view/1))\n"
        + "- **11월 29일 06:05 KST** 나스닥 선물이 엔비디아 실적 뒤 0.8% 올랐어요. ([@DeItaone](https://x.com/DeItaone/status/1))";
    /** xAI's stream for one answer that cites two pages. */
    static String stream(String text) {
        JSONArray notes = new JSONArray().put(Jsons.obj("type", "url_citation", "url", "https://www.yna.co.kr/view/1", "title", "연합뉴스 · 코스피 외국인 매수에 상승"))
            .put(Jsons.obj("type", "url_citation", "url", "https://x.com/DeItaone/status/1", "title", "@DeItaone on X"));
        return "data: " + Jsons.obj("type", "response.output_text.delta", "delta", text, "output_index", 0, "content_index", 0) + "\n\n"
            + "data: " + Jsons.obj("type", "response.content_part.done", "output_index", 0, "content_index", 0, "part", Jsons.obj("type", "output_text", "text", text, "annotations", notes)) + "\n\n"
            + "data: " + Jsons.obj("type", "response.completed", "response", Jsons.obj("output", new JSONArray(), "usage", Jsons.obj("input_tokens", 10, "output_tokens", 20, "total_tokens", 30))) + "\n\n";
    }

    @Before public void start() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().remove(AgentRunner.PRESETS).remove(AgentRunner.RUNS).remove(AgentRunner.LIVE_RUNS).commit();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        AgentRunner.grok = null; BuddyJobs.clear(); HomeActivity.visible = false;
    }
    @After public void end() {
        // A run a failed check left waiting on its feed is stopped, never carried into the next test.
        for (BuddyJobs.Job j : BuddyJobs.running()) BuddyJobs.stop(j.id);
        AgentRunner.grok = null; BuddyJobs.clear();
    }

    @Test public void presetsAreKeptEditedAndRemoved() {
        List<AgentPresets.Preset> first = AgentRunner.presets(app);
        assertEquals("one preset at first", 1, first.size());
        AgentPresets.Preset stocks = first.get(0);
        assertEquals(AgentPresets.STOCKS, stocks.id()); assertEquals("증시 뉴스", stocks.name());
        assertEquals("Grok by default", AgentPresets.GROK, stocks.engine()); assertEquals("12시간 이내 뉴스로만", 12, stocks.hours());
        assertTrue(stocks.instruction().contains("미국 증시와 한국 증시") && stocks.instruction().contains("웹과 X"));
        // Added, kept, read back.
        AgentPresets.Preset coin = new AgentPresets.Preset(AgentPresets.newId(first, new java.util.Random(7)), "코인 시세", "비트코인 시세와 큰 소식 알려 줘", AgentPresets.GROK, 6);
        AgentRunner.save(app, AgentPresets.put(first, coin));
        List<AgentPresets.Preset> two = AgentRunner.presets(app);
        assertEquals(List.of("증시 뉴스", "코인 시세"), two.stream().map(AgentPresets.Preset::name).toList());
        assertTrue(coin.id().matches("a[0-9a-f]+"));
        // Edited in place (its id kept), the AI changed.
        AgentRunner.save(app, AgentPresets.put(two, new AgentPresets.Preset(coin.id(), "코인", "비트코인만", AgentPresets.MAIN, 0)));
        AgentPresets.Preset edited = AgentPresets.find(AgentRunner.presets(app), coin.id());
        assertEquals("코인", edited.name()); assertEquals(AgentPresets.MAIN, edited.engine()); assertEquals(0, edited.hours());
        assertEquals(2, AgentRunner.presets(app).size());
        // Removed; all removed stays empty (the satellite then shows 편집 alone), unreadable ones are the defaults again.
        AgentRunner.save(app, AgentPresets.remove(AgentRunner.presets(app), coin.id()));
        assertEquals(List.of(AgentPresets.STOCKS), AgentRunner.presets(app).stream().map(AgentPresets.Preset::id).toList());
        AgentRunner.save(app, List.of());
        assertTrue(AgentRunner.presets(app).isEmpty());
        assertEquals(1, AgentPresets.parse("{broken").size());
        assertEquals("a duplicate id or a nameless one is left out", 1, AgentPresets.parse("[{\"id\":\"x\",\"name\":\"a\"},{\"id\":\"x\",\"name\":\"b\"},{\"id\":\"y\",\"name\":\"\"}]").size());
        assertEquals("[{\"id\":\"stocknews\",\"name\":\"증시 뉴스\"}]", AgentPresets.page(AgentPresets.defaults()).toString());
    }

    @Test public void theStockNewsRequestHasItsTwelveHourCutoffAndAsksForWebAndXSearch() throws Exception {
        long now = OffsetDateTime.parse("2026-11-29T15:04:05+09:00").toInstant().toEpochMilli();
        String input = AgentPresets.input(AgentPresets.STOCK_NEWS, now);
        assertTrue(input, input.contains("지금: 2026-11-29 15:04:05 KST (2026-11-29T06:04:05Z)"));
        assertTrue(input, input.contains("기준 시각: 2026-11-29 03:04:05 KST (2026-11-28T18:04:05Z), 지금부터 12시간 전"));
        assertTrue(input, input.contains("기준 시각 이후에 나온 것만") && input.contains("가장 최근 것부터") && input.contains("한국 시간(KST)") && input.contains("출처"));
        assertTrue(input, input.contains("나온 시각을 확인할 수 없는 것은 빼") && input.contains("최근 12시간 안에 나온 소식을 찾지 못했어요") && input.contains("한국어"));
        assertTrue(input, input.startsWith(AgentPresets.STOCK_NEWS.instruction()));
        assertEquals("X search from the cutoff's date (UTC: never after it in KST)", "2026-11-28", AgentPresets.xFrom(AgentPresets.STOCK_NEWS, now));
        assertEquals("no window, no date", "", AgentPresets.xFrom(new AgentPresets.Preset("a1", "a", "b", AgentPresets.GROK, 0), now));
        assertFalse(AgentPresets.input(new AgentPresets.Preset("a1", "a", "b", AgentPresets.GROK, 0), now).contains("기준 시각"));
        String instructions = AgentPresets.instructions(AgentPresets.STOCK_NEWS);
        assertTrue(instructions, instructions.contains("web search and X search") && instructions.contains("Answer in Korean") && instructions.contains("never invent"));
        JSONObject built = GrokWork.request(GrokWork.MODEL, instructions, new JSONArray().put(Jsons.obj("role", "user", "content", input)), true, false, new JSONArray(), "", "", true, true, "2026-11-28");
        assertEquals("[{\"type\":\"web_search\"},{\"type\":\"x_search\",\"from_date\":\"2026-11-28\"}]", built.getJSONArray("tools").toString());
        assertEquals("not a date: left out", "[{\"type\":\"web_search\"},{\"type\":\"x_search\"}]",
            GrokWork.request(GrokWork.MODEL, "i", new JSONArray().put(Jsons.obj("role", "user", "content", "x")), true, false, new JSONArray(), "", "", true, true, "어제").getJSONArray("tools").toString());

        // The run itself, as the satellite's tap starts it: Grok asked once with both searches, the answer kept with its sources.
        FakeGrok grok = new FakeGrok("acct-1").answer(200, stream(ANSWER));
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        assertEquals("", AgentRunner.start(app, AgentPresets.STOCKS, done::countDown));
        BuddyJobs.Job job = BuddyJobs.latestRunning() != null ? BuddyJobs.latestRunning() : BuddyJobs.all().get(BuddyJobs.all().size() - 1);
        assertEquals(BuddyJobs.AGENT, job.kind);
        assertEquals("증시 뉴스 찾는 중", job.label);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(1, grok.asked.size());
        JSONObject sent = grok.asked.get(0);
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        assertNotNull(run);
        long started = run.getLong("started"), cutoff = run.getLong("cutoff");
        assertEquals(12 * 3_600_000L, started - cutoff);
        JSONArray tools = sent.getJSONArray("tools");
        assertEquals("web_search", tools.getJSONObject(0).getString("type"));
        assertEquals("x_search", tools.getJSONObject(1).getString("type"));
        assertEquals(AgentPresets.xFrom(AgentPresets.STOCK_NEWS, started), tools.getJSONObject(1).getString("from_date"));
        String asked = sent.getJSONArray("input").getJSONObject(0).getString("content");
        assertTrue(asked, asked.contains("지금: " + AgentPresets.kst(started)) && asked.contains("기준 시각: " + AgentPresets.kst(cutoff)));
        assertTrue(sent.getString("instructions").contains("X search"));
        assertTrue(run.getBoolean("ok"));
        assertEquals(ANSWER, run.getString("text"));
        assertEquals("Grok · 웹·X 검색", run.getString("by"));
        assertEquals(2, run.getJSONArray("sources").length());
        // The job: done, its tap the result (AgentActivity), its word in passing.
        assertEquals(BuddyJobs.State.DONE, job.state());
        assertEquals("agent:" + AgentPresets.STOCKS, job.open());
        assertEquals("증시 뉴스 찾았어! 눌러 봐", BuddyJobs.passing(job));
        assertEquals("증시 뉴스 · 끝났어", BuddyJobs.line(job, System.currentTimeMillis()));
        Intent opens = BuddyHands.opening(app, job);
        assertEquals(AgentActivity.class.getName(), opens.getComponent().getClassName());
        assertEquals(AgentPresets.STOCKS, opens.getStringExtra(AgentActivity.PRESET));
        // Not on the home screen as it ended: a notification that opens it (and the home screen does not say it again).
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        Notification n = only(shadowOf(nm).getAllNotifications(), x -> String.valueOf(x.extras.getCharSequence(Notification.EXTRA_TITLE)).startsWith("증시 뉴스 · "));
        assertTrue(String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT)).startsWith("11월 29일 14:20 KST 코스피가"));
        Intent tap = shadowOf(n.contentIntent).getSavedIntent();
        assertEquals(AgentActivity.class.getName(), tap.getComponent().getClassName());
        assertEquals(AgentPresets.STOCKS, tap.getStringExtra(AgentActivity.PRESET));
        assertTrue("said once, by the notification", BuddyJobs.untold(System.currentTimeMillis()).isEmpty());
        // The result: the answer with its links, and no list of sources under it.
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, tap).setup().get();
        await(() -> a.sheet != null);
        View panel = sheetView(a.sheet);
        float d = app.getResources().getDisplayMetrics().density;
        assertNotNull(exact(panel, "증시 뉴스"));
        assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains(" · Grok · 웹·X 검색 · 최근 12시간")));
        TextView answer = (TextView) findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("코스피가 외국인 매수로"));
        assertNotNull(answer);
        // Each item's source is a link on its quiet line above its words (준: "가독성 좀 좋게").
        View yna = exact(panel, "연합뉴스"), deItaone = exact(panel, "@DeItaone");
        assertNotNull(yna); assertNotNull(deItaone);
        assertTrue("its links are links", yna.hasOnClickListeners() && deItaone.hasOnClickListeners());
        // No list of sources under the answer (준: "하단에 이 출처표시 없애자"): the links are in the text.
        assertNull(starts(panel, "출처"));
        assertNull(exact(panel, "연합뉴스 · 코스피 외국인 매수에 상승"));
        assertTrue("narrower than a tablet's wall: " + panel.getWidth() / d, panel.getWidth() <= 480 * d);
        assertNotNull(exact(panel, "다시 찾기"));
        save(panel, "agent_result");
        // A source opens from its link.
        while (shadowOf(app).getNextStartedActivity() != null) { }
        yna.performClick();
        Intent page = shadowOf(app).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, page.getAction());
        assertEquals("https://www.yna.co.kr/view/1", page.getDataString());
    }

    @Test public void xSearchsDateRefusedGoesOnceMoreWithoutTheDateOnly() throws Exception {
        String refused = Jsons.obj("error", Jsons.obj("message", "Invalid argument: from_date is not supported for x_search")).toString();
        FakeGrok grok = new FakeGrok("acct-1").answer(400, refused).answer(200, stream(ANSWER));
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(2, grok.asked.size());
        assertTrue(grok.asked.get(0).getJSONArray("tools").getJSONObject(1).has("from_date"));
        assertEquals("X search kept, the date left out", "[{\"type\":\"web_search\"},{\"type\":\"x_search\"}]", grok.asked.get(1).getJSONArray("tools").toString());
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        assertTrue(run.getBoolean("ok"));
        assertTrue(run.getString("note"), run.getString("note").contains("날짜 거르기"));
    }

    /** X search refused outright after the date was dropped: one note, that it was searched on the web only (not that X was). */
    @Test public void xSearchRefusedOutrightLeavesOnlyTheWebNote() throws Exception {
        String refused = Jsons.obj("error", Jsons.obj("message", "x_search is not available for this account", "param", "tools[1]")).toString();
        FakeGrok grok = new FakeGrok("acct-1").answer(400, refused).answer(400, refused).answer(200, stream(ANSWER));
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        assertTrue(run.toString(), run.getBoolean("ok"));
        assertFalse(run.getString("note"), run.getString("note").contains("날짜 없이 X를 찾았어요"));
        assertTrue(run.getString("note"), run.getString("note").contains("웹 검색으로만"));
        assertFalse("\"update\" is not a date", GrokWork.xDateRefused("x_search: update your plan to use it"));
        assertTrue(GrokWork.xDateRefused("x_search does not accept a date range"));
    }
    /** A result opened afresh every time (an older sheet left behind is cleared, not brought back with its old result). */
    @Test public void aResultOpensAfresh() {
        int flags = AgentActivity.result(app, AgentPresets.STOCKS).getFlags();
        assertTrue((flags & Intent.FLAG_ACTIVITY_CLEAR_TASK) != 0);
        assertTrue((flags & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test public void grokNotConnectedSaysSoWithItsSettingsPageOneTapAway() throws Exception {
        FakeGrok grok = new FakeGrok("");
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        // Through the home screen's bridge, as the satellite's tap reaches it: its sheet, nothing searched yet.
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        Intent[] sheetOpened = {null};
        try {
            while (shadowOf(app).getNextStartedActivity() != null) { }
            gate(shown.get()).accept(new String[]{"agent", "[\"stocknews\"]"});
            await(() -> (sheetOpened[0] = nextAgentSheet()) != null);
        } finally { shown.pause().stop().destroy(); }
        assertTrue("opening searches nothing", BuddyJobs.all().isEmpty());
        AgentActivity first = Robolectric.buildActivity(AgentActivity.class, sheetOpened[0]).setup().get();
        await(() -> first.sheet != null && exact(sheetView(first.sheet), "찾기") != null);
        // 찾기: it ends at once, said in this sheet.
        assertTrue(exact(sheetView(first.sheet), "찾기").performClick());
        await(() -> !BuddyJobs.all().isEmpty() && !BuddyJobs.all().get(0).running());
        await(() -> exact(sheetView(first.sheet), "Grok 연결 열기") != null);
        assertTrue("nothing asked", grok.asked.isEmpty());
        BuddyJobs.Job job = BuddyJobs.all().get(0);
        assertEquals(BuddyJobs.State.FAILED, job.state());
        assertEquals("fix:settings:grok", job.open());
        assertEquals("증시 뉴스 · 연결 필요", BuddyJobs.line(job, System.currentTimeMillis()));
        assertTrue(BuddyJobs.passing(job), BuddyJobs.passing(job).startsWith("증시 뉴스는 막혔어. Grok이 연결되지 않았어요. 눌러서 Grok을 연결해 줘"));
        Intent settings = BuddyHands.opening(app, job);
        assertEquals(MainActivity.class.getName(), settings.getComponent().getClassName());
        assertEquals("grok", settings.getStringExtra(MainActivity.SETTINGS_PAGE));
        // Its result sheet says so too, with the same one tap.
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        assertFalse(run.getBoolean("ok")); assertEquals("settings:grok", run.getString("fix"));
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null);
        View panel = sheetView(a.sheet);
        assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("Grok이 연결되지 않았어요")));
        View connect = exact(panel, "Grok 연결 열기"); assertNotNull(connect);
        save(panel, "agent_not_connected");
        while (shadowOf(app).getNextStartedActivity() != null) { }
        ((View) connect.getParent().getParent()).performClick();
        Intent opened = shadowOf(app).getNextStartedActivity();
        assertEquals(MainActivity.class.getName(), opened.getComponent().getClassName());
        assertEquals("grok", opened.getStringExtra(MainActivity.SETTINGS_PAGE));
    }

    @Test public void aFailureSaysWhatFailedAndWhen() throws Exception {
        FakeGrok grok = new FakeGrok("acct-1").answer(401, "{}");
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        BuddyJobs.Job job = BuddyJobs.all().get(0);
        assertEquals(BuddyJobs.State.FAILED, job.state());
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        String when = AgentPresets.kst(run.getLong("at"));
        assertEquals("Grok 로그인이 만료됐어요. 설정 → Grok에서 다시 로그인해 주세요.", run.getString("error"));
        assertTrue(job.result(), job.result().startsWith(when.substring(11, 16) + "에 Grok 오류: Grok 로그인이 만료됐어요"));
        Notification n = only(shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications(), x -> String.valueOf(x.extras.getCharSequence(Notification.EXTRA_TITLE)).endsWith("· 막힘"));
        assertTrue(String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT)).contains("로그인이 만료"));
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null);
        View panel = sheetView(a.sheet);
        assertNotNull("what failed and when", exact(panel, when.substring(11, 19) + "에 막혔어요 · Grok 로그인이 만료됐어요. 설정 → Grok에서 다시 로그인해 주세요."));
        assertNotNull(exact(panel, "Grok 연결 열기"));
        assertNotNull(exact(panel, "다시 찾기"));
        save(panel, "agent_failed");
    }

    @Test public void thePresetsSheetOnTheHomeScreenIsCompactAndKeepsWhatIsChanged() throws Exception {
        float d = app.getResources().getDisplayMetrics().density;
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        try {
            HomeActivity home = shown.get();
            gate(home).accept(new String[]{"agentEdit", "[]"});
            await(() -> home.agentSheet != null && home.agentSheet.isShowing());
            View list = sheetView(home.agentSheet);
            assertNotNull(exact(list, "에이전트 바로가기"));
            View stocks = exact(list, "증시 뉴스"); assertNotNull(stocks);
            assertNotNull(exact(list, "Grok · 웹·X 검색 · 최근 12시간"));
            View add = exact(list, "새로 만들기"); assertNotNull(add);
            View row = (View) stocks.getParent().getParent();
            assertTrue("rows of 48dp, not big cards: " + row.getHeight() / d, row.getHeight() <= 56 * d);
            assertTrue("a short sheet: " + list.getHeight() / d, list.getHeight() <= 320 * d);
            save(list, "agent_presets");
            // 새로 만들기: 이름, 할 일, the AI at the end of its line (Grok by default), 최근 몇 시간.
            ((View) add.getParent().getParent()).performClick(); idle(50);
            Dialog form = ShadowDialog.getLatestDialog();
            View f = sheetView(form);
            assertNotNull(exact(f, "새 에이전트"));
            List<EditText> fields = all(f, EditText.class);
            assertEquals(3, fields.size());
            View grok = exact(f, "Grok"), main = exact(f, "메인 대화 AI");
            assertTrue("Grok by default", grok.isSelected()); assertFalse(main.isSelected());
            View switcher = (View) grok.getParent();
            assertTrue("a small switcher: " + switcher.getHeight() / d, switcher.getHeight() <= 42 * d);
            assertTrue("as wide as its words, not the whole line: " + switcher.getWidth() / d, switcher.getWidth() < f.getWidth() * 0.7f);
            assertTrue("at the end of the AI line", exact(f, "AI").getParent() == switcher.getParent());
            fields.get(0).setText("코인 시세"); fields.get(1).setText("비트코인 시세와 큰 소식만 알려 줘"); fields.get(2).setText("6");
            save(f, "agent_form");
            assertTrue(exact(f, "저장").performClick());
            await(() -> AgentRunner.presets(app).size() == 2);
            AgentPresets.Preset coin = AgentRunner.presets(app).get(1);
            assertEquals("코인 시세", coin.name()); assertEquals(AgentPresets.GROK, coin.engine()); assertEquals(6, coin.hours());
            assertEquals("비트코인 시세와 큰 소식만 알려 줘", coin.instruction());
            // The list again, with it; 증시 뉴스's form filled in as kept; 지우기 removes one after a yes.
            View again = sheetView(ShadowDialog.getLatestDialog());
            assertNotNull(exact(again, "코인 시세"));
            ((View) exact(again, "증시 뉴스").getParent().getParent()).performClick(); idle(50);
            View edit = sheetView(ShadowDialog.getLatestDialog());
            assertNotNull(exact(edit, "에이전트 편집"));
            List<EditText> kept = all(edit, EditText.class);
            assertEquals("증시 뉴스", kept.get(0).getText().toString()); assertEquals("12", kept.get(2).getText().toString());
            assertTrue(kept.get(1).getText().toString().startsWith("최신 증시 뉴스만"));
            assertTrue(exact(edit, "지우기").performClick()); idle(50);
            View sure = sheetView(ShadowDialog.getLatestDialog());
            assertTrue(exact(sure, "지우기").performClick());
            await(() -> AgentRunner.presets(app).size() == 1);
            assertEquals("코인 시세", AgentRunner.presets(app).get(0).name());
        } finally { shown.pause().stop().destroy(); }
    }

    /**
     * 준, 2026-11-30: "홈화면 최신뉴스 에이전트 눌러도 검색중이라고만 뜨고 뉴스는 안 떠". The satellite's tap opens the preset's
     * sheet at once; while Grok works its line says what it does from the stream (thinking, each X and web search as xAI
     * streams them, writing) with its time, and its sheet follows it: the query searched, the searches so far, the last result
     * under 지난 결과 until the answer is written, then the answer as it streams; when it ends the result with its sources
     * takes its place and its word is not said again. The request asks for low effort and leaves parallel calls to xAI.
     */
    @Test public void aTapOpensItsSheetAndTheLineAndSheetFollowWhatGrokDoes() throws Exception {
        long before = System.currentTimeMillis() - 3_600_000L;
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().putString(AgentRunner.RUNS, Jsons.obj(AgentPresets.STOCKS, Jsons.obj("id", AgentPresets.STOCKS, "name", "증시 뉴스",
            "engine", "grok", "ok", true, "text", "- 어제 나온 소식: 코스피가 0.5% 내렸어요.", "sources", new JSONArray(), "note", "", "by", "Grok · 웹·X 검색", "started", before, "at", before, "hours", 12)).toString()).commit();
        Feed feed = new Feed();
        FakeGrok grok = new FakeGrok("acct-1").feed(feed);
        AgentRunner.grok = grok;
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        try {
            java.util.function.Consumer<String[]> tap = gate(shown.get());
            while (shadowOf(app).getNextStartedActivity() != null) { }
            tap.accept(new String[]{"agent", "[\"stocknews\"]"});
            Intent[] opened = {null};
            await(() -> (opened[0] = nextAgentSheet()) != null);
            assertEquals("the tap opens its sheet at once", AgentPresets.STOCKS, opened[0].getStringExtra(AgentActivity.PRESET));
            // Opening reads only (준, 2026-12-02: "단순 열람을 위해 팝업을 열어도 서치가 시작돼서"): its last result, nothing searched.
            AgentActivity a = Robolectric.buildActivity(AgentActivity.class, opened[0]).setup().get();
            await(() -> a.sheet != null && exact(sheetView(a.sheet), "다시 찾기") != null);
            idle(200);
            assertTrue("nothing asked on opening", grok.asked.isEmpty());
            assertNull("no run on opening", BuddyJobs.latestRunning());
            assertNotNull(findView(sheetView(a.sheet), v -> v instanceof TextView t && t.getText().toString().contains("어제 나온 소식")));
            // 다시 찾기: the run, followed in this same sheet.
            assertTrue(exact(sheetView(a.sheet), "다시 찾기").performClick());
            await(() -> BuddyJobs.latestRunning() != null);
            BuddyJobs.Job job = BuddyJobs.latestRunning();
            assertNotNull(job);
            await(() -> !job.open().isEmpty());
            assertEquals("its line opens its sheet while it runs", "agent:" + AgentPresets.STOCKS, job.open());
            await(() -> grok.asked.size() == 1);
            JSONObject sent = grok.asked.get(0);
            assertEquals("the searches do the work: low effort", "low", sent.getJSONObject("reasoning").getString("effort"));
            assertFalse("xAI's own searches may share a turn", sent.has("parallel_tool_calls"));
            assertEquals("증시 뉴스 · Grok에 묻는 중", line(job));
            JSONObject shownJob = jsonOf(job);
            assertEquals("its time on the page", job.started, shownJob.getLong("since"));
            assertTrue(shownJob.getBoolean("open"));
            // A second tap while it runs: its sheet again, never a second search.
            tap.accept(new String[]{"agent", "[\"stocknews\"]"});
            await(() -> nextAgentSheet() != null);
            assertEquals(1, grok.asked.size());

            // xAI's keep-alive is no answer of its own, and never a malformed one.
            feed.send("event: ping\ndata: ping\n\n");
            feed.event(Jsons.obj("type", "response.created", "response", Jsons.obj("id", "resp_1")));
            feed.event(Jsons.obj("type", "response.output_item.added", "output_index", 0, "item", Jsons.obj("type", "reasoning", "id", "rs_1")));
            await(() -> line(job).equals("증시 뉴스 · 생각하는 중"));
            // X search as xAI streams it: a custom_tool_call named after the search, its query in input once it is done.
            feed.event(Jsons.obj("type", "response.output_item.added", "output_index", 1, "item", Jsons.obj("type", "custom_tool_call", "id", "ctc_1", "call_id", "xs_1", "name", "x_keyword_search", "input", "")));
            await(() -> line(job).equals("증시 뉴스 · X 1번 검색"));
            feed.event(Jsons.obj("type", "response.output_item.done", "output_index", 1, "item", Jsons.obj("type", "custom_tool_call", "id", "ctc_1", "call_id", "xs_1", "name", "x_keyword_search",
                "input", Jsons.obj("query", "코스피 외국인 since:2026-11-29").toString(), "status", "completed")));
            feed.event(Jsons.obj("type", "response.output_item.added", "output_index", 2, "item", Jsons.obj("type", "web_search_call", "id", "ws_1", "status", "in_progress")));
            feed.event(Jsons.obj("type", "response.output_item.done", "output_index", 2, "item", Jsons.obj("type", "web_search_call", "id", "ws_1", "status", "completed",
                "action", Jsons.obj("type", "search", "query", "Nasdaq futures Nvidia earnings"))));
            await(() -> line(job).equals("증시 뉴스 · 웹 1번 · X 1번 검색"));
            assertTrue(BuddyJobs.answer(System.currentTimeMillis()), BuddyJobs.answer(System.currentTimeMillis()).contains("지금 웹 1번 · X 1번 검색"));

            // Its sheet: what it does now with the query, the searches so far, its time, 중지, the last result until the answer comes.
            assertEquals(AgentActivity.class.getName(), BuddyHands.opening(app, job).getComponent().getClassName());
            await(() -> findView(sheetView(a.sheet), v -> v instanceof TextView t && t.getText().toString().equals("웹 검색 중 · ‘Nasdaq futures Nvidia earnings’")) != null);
            View panel = sheetView(a.sheet);
            float d = app.getResources().getDisplayMetrics().density;
            assertNotNull(exact(panel, "웹 검색 1번 · X 검색 1번"));
            assertNotNull(starts(panel, "Grok · 웹·X 검색 · 찾는 중 0:"));
            assertNotNull(exact(panel, "중지"));
            assertNotNull("the last result until the new one is written", starts(panel, "지난 결과 · "));
            assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("어제 나온 소식")));
            View now = exact(panel, "웹 검색 중 · ‘Nasdaq futures Nvidia earnings’");
            assertTrue("one short line: " + now.getHeight() / d, now.getHeight() <= 26 * d);
            assertTrue("narrower than a tablet's wall: " + panel.getWidth() / d, panel.getWidth() <= 480 * d);

            // The answer as it streams in: on the line, and in the sheet in place of the last result.
            String first = ANSWER.substring(0, ANSWER.indexOf('\n') + 1), rest = ANSWER.substring(first.length());
            feed.event(Jsons.obj("type", "response.output_item.added", "output_index", 3, "item", Jsons.obj("type", "message", "id", "msg_1", "role", "assistant", "content", new JSONArray())));
            feed.event(Jsons.obj("type", "response.output_text.delta", "output_index", 3, "content_index", 0, "delta", first));
            await(() -> line(job).equals("증시 뉴스 · 답을 쓰는 중"));
            await(() -> findView(sheetView(a.sheet), v -> v instanceof TextView t && t.getText().toString().contains("코스피가 외국인 매수로")) != null);
            panel = sheetView(a.sheet);
            assertNull("the last result gives way", starts(panel, "지난 결과 · "));
            assertNotNull(exact(panel, "답을 쓰는 중"));
            save(panel, "agent_live");

            // It ends: the result with its sources in the same sheet, and its word is not said again (it was just seen).
            JSONArray notes = new JSONArray().put(Jsons.obj("type", "url_citation", "url", "https://www.yna.co.kr/view/1", "title", "연합뉴스 · 코스피 외국인 매수에 상승"))
                .put(Jsons.obj("type", "url_citation", "url", "https://x.com/DeItaone/status/1", "title", "@DeItaone on X"));
            feed.event(Jsons.obj("type", "response.output_text.delta", "output_index", 3, "content_index", 0, "delta", rest));
            feed.event(Jsons.obj("type", "response.content_part.done", "output_index", 3, "content_index", 0, "part", Jsons.obj("type", "output_text", "text", ANSWER, "annotations", notes)));
            feed.event(Jsons.obj("type", "response.completed", "response", Jsons.obj("output", new JSONArray(), "usage", Jsons.obj("input_tokens", 10, "output_tokens", 20, "total_tokens", 30))));
            await(() -> job.state() == BuddyJobs.State.DONE);
            await(() -> exact(sheetView(a.sheet), "다시 찾기") != null);
            panel = sheetView(a.sheet);
            assertNotNull(exact(panel, "다시 찾기"));
            assertNull(exact(panel, "중지"));
            assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains(" · Grok · 웹·X 검색")));
            assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("나스닥 선물이")));
            assertEquals(ANSWER, AgentRunner.result(app, AgentPresets.STOCKS).getString("text"));
            assertTrue("said once, by the sheet that showed it", BuddyJobs.untold(System.currentTimeMillis()).isEmpty());
            assertFalse("no run left behind as cut short", AgentRunner.result(app, AgentPresets.STOCKS).has("cut"));
        } finally { shown.pause().stop().destroy(); }
    }

    /** An Error inside the run (not an Exception) ends its job with what failed, never a line that says 찾는 중 for good. */
    @Test public void anErrorInsideTheRunEndsItWithWhatFailed() throws Exception {
        Thread.UncaughtExceptionHandler was = Thread.getDefaultUncaughtExceptionHandler();
        List<Throwable> uncaught = new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> uncaught.add(e));
        try {
            AgentRunner.grok = new FakeGrok("acct-1").throwing(new NoSuchMethodError("fake"));
            CountDownLatch done = new CountDownLatch(1);
            assertEquals("", AgentRunner.start(app, AgentPresets.STOCKS, done::countDown));
            assertTrue(done.await(10, TimeUnit.SECONDS));
            BuddyJobs.Job job = BuddyJobs.all().get(BuddyJobs.all().size() - 1);
            assertEquals("ended, not running for good: " + uncaught, BuddyJobs.State.FAILED, job.state());
            assertNull("nothing left running", AgentRunner.running(AgentPresets.STOCKS));
            assertTrue("caught, the home screen goes on: " + uncaught, uncaught.isEmpty());
            JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
            assertFalse(run.getBoolean("ok"));
            assertEquals("앱 안에서 오류(NoSuchMethodError)가 나서 멈췄어요. 다시 찾아 줘.", run.getString("error"));
            assertEquals("no connection page for an error in the app", "", run.getString("fix"));
            assertEquals("증시 뉴스 · 막혔어", BuddyJobs.line(job, System.currentTimeMillis()));
            assertTrue(job.result(), job.result().contains("Grok 오류: 앱 안에서 오류(NoSuchMethodError)"));
        } finally {
            // An Error that got away reaches the handler after the run's own finally: it is caught here, not by the app's
            // crash recorder (which would end the test process).
            for (int i = 0; i < 25 && uncaught.isEmpty(); i++) Thread.sleep(20);
            Thread.setDefaultUncaughtExceptionHandler(was);
        }
    }

    /**
     * Grok that sends nothing: when the wait for a byte runs out the run ends saying since when nothing came (not "인터넷이
     * 끊겼거나"), its sheet with 다시 찾기; one stopped while it waits is stopped at once.
     */
    @Test public void aSilentGrokEndsSayingSinceWhenNothingCameAndAStopEndsItAtOnce() throws Exception {
        AgentRunner.grok = new FakeGrok("acct-1").feed(new java.io.InputStream() {
            @Override public int read() throws java.io.IOException {
                try { Thread.sleep(150); } catch (InterruptedException e) { throw new java.io.InterruptedIOException(); }
                throw new java.net.SocketTimeoutException("Read timed out");
            }
        });
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        BuddyJobs.Job job = BuddyJobs.all().get(BuddyJobs.all().size() - 1);
        assertEquals(BuddyJobs.State.FAILED, job.state());
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        String since = AgentPresets.kst(run.getLong("started")).substring(11, 16);
        assertEquals("Grok이 " + since + " 뒤로 아무것도 보내지 않아 기다리다 끊었어요.", run.getString("error"));
        assertEquals("connecting again is not the way on: 다시 찾기 is", "", run.getString("fix"));
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
        await(() -> a.sheet != null);
        View panel = sheetView(a.sheet);
        assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().endsWith("에 막혔어요 · Grok이 " + since + " 뒤로 아무것도 보내지 않아 기다리다 끊었어요.")));
        assertNotNull(exact(panel, "다시 찾기"));
        assertNull("Grok is connected: no row sending the user to connect it", exact(panel, "Grok 연결 열기"));
        save(panel, "agent_silent");

        // Waiting on a Grok that sends nothing, 중지 ends it at once.
        BuddyJobs.clear();
        Feed silent = new Feed();
        AgentRunner.grok = new FakeGrok("acct-1").feed(silent);
        CountDownLatch stopped = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, stopped::countDown);
        BuddyJobs.Job waiting = BuddyJobs.latestRunning();
        assertNotNull(waiting);
        await(() -> waiting.stoppable() && ((FakeGrok) AgentRunner.grok).asked.size() == 1);
        assertTrue(BuddyJobs.stop(waiting.id));
        assertTrue(stopped.await(10, TimeUnit.SECONDS));
        assertEquals(BuddyJobs.State.STOPPED, waiting.state());
        assertEquals("the failure before stays the result", run.getString("error"), AgentRunner.result(app, AgentPresets.STOCKS).getString("error"));
    }

    /**
     * A run the app's end cut short (the app was closed while it searched; 준: "검색중이라고만 뜨고 뉴스는 안 떠"): when the app is
     * back, the home screen says so on its line and in passing (never gone without a word, never "지금 맡아서 하는 일은 없어"),
     * its tap the sheet that says so over the last result; told once, and a later run's result takes its place.
     */
    @Test public void aRunTheAppsEndCutShortIsToldOnTheHomeScreenWhenTheAppIsBack() throws Exception {
        long now = System.currentTimeMillis(), before = now - 6 * 3_600_000L, cut = now - 5 * 60_000L;
        android.content.SharedPreferences prefs = app.getSharedPreferences(HomeActivity.PREFS, 0);
        // What a process that ended mid-run left behind: the last result, and the mark of the run that never came back.
        prefs.edit()
            .putString(AgentRunner.RUNS, Jsons.obj(AgentPresets.STOCKS, Jsons.obj("id", AgentPresets.STOCKS, "name", "증시 뉴스", "engine", "grok", "ok", true, "text", ANSWER,
                "sources", new JSONArray(), "note", "", "by", "Grok · 웹·X 검색", "started", before, "at", before, "hours", 12)).toString())
            .putString(AgentRunner.LIVE_RUNS, Jsons.obj(AgentPresets.STOCKS, cut).toString()).commit();
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        try {
            // The app is back: the home screen's page is ready.
            gate(shown.get()).accept(new String[]{"ready", "[]"});
            BuddyJobs.Job[] told = {null};
            await(() -> (told[0] = BuddyJobs.all().stream().filter(j -> BuddyJobs.AGENT.equals(j.kind) && j.state() == BuddyJobs.State.FAILED).findFirst().orElse(null)) != null);
            BuddyJobs.Job job = told[0];
            String at = AgentRunner.clock(cut, System.currentTimeMillis());
            assertEquals("증시 뉴스 · 막혔어", line(job));
            assertEquals("its tap opens its sheet", "agent:" + AgentPresets.STOCKS, job.open());
            assertEquals("증시 뉴스는 막혔어. " + at + "에 시작한 찾기가 앱이 닫혀서 끝나지 못했어요. 눌러서 다시 찾아 줘.", BuddyJobs.passing(job));
            await(() -> BuddyJobs.untold(System.currentTimeMillis()).isEmpty());
            String asked = BuddyJobs.answer(System.currentTimeMillis());
            assertTrue(asked, asked.contains("막혔어") && asked.contains("앱이 닫혀서"));
            assertFalse("told once: its mark is gone", prefs.getString(AgentRunner.LIVE_RUNS, "{}").contains(AgentPresets.STOCKS));
            // Its sheet from its line: says so, the last result under it, 다시 찾기.
            AgentActivity a = Robolectric.buildActivity(AgentActivity.class, BuddyHands.opening(app, job)).setup().get();
            await(() -> a.sheet != null);
            View panel = sheetView(a.sheet);
            assertNotNull(exact(panel, at + "에 시작한 찾기는 앱이 닫혀서 끝나지 못했어요. 다시 찾기를 눌러 줘요."));
            assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("코스피가 외국인 매수로")));
            assertNotNull(exact(panel, "다시 찾기"));
            save(panel, "agent_cut");
            // Read again (the page again, another sheet): told once.
            gate(shown.get()).accept(new String[]{"ready", "[]"}); idle(200);
            AgentRunner.result(app, AgentPresets.STOCKS);
            assertEquals(1, BuddyJobs.all().stream().filter(j -> BuddyJobs.AGENT.equals(j.kind)).count());
            // Never left behind: a later run's result takes its place (here Grok is not connected).
            AgentRunner.grok = new FakeGrok("");
            AgentRunner.start(app, AgentPresets.STOCKS);
            JSONObject after = AgentRunner.result(app, AgentPresets.STOCKS);
            assertFalse(after.toString(), after.has("cut"));
            assertEquals("Grok이 연결되지 않았어요.", after.getString("error"));
        } finally { shown.pause().stop().destroy(); }
        // Another day's run is said with its date.
        long day = OffsetDateTime.parse("2026-11-30T09:00:00+09:00").toInstant().toEpochMilli();
        assertEquals("15:04", AgentRunner.clock(OffsetDateTime.parse("2026-11-30T15:04:00+09:00").toInstant().toEpochMilli(), day + 8 * 3_600_000L));
        assertEquals("11월 29일 15:04", AgentRunner.clock(OffsetDateTime.parse("2026-11-29T15:04:00+09:00").toInstant().toEpochMilli(), day));
    }

    /**
     * A preset removed in 편집 while it runs: what it found is still kept and shown (its sheet, its job's tap and its
     * notification open it), never "아직 찾은 결과가 없어요" after the answer was seen being written.
     */
    @Test public void aPresetRemovedWhileItRunsStillShowsWhatItFound() throws Exception {
        Feed feed = new Feed();
        FakeGrok grok = new FakeGrok("acct-1").feed(feed);
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        BuddyJobs.Job job = BuddyJobs.latestRunning();
        assertNotNull(job);
        await(() -> grok.asked.size() == 1);
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, BuddyHands.opening(app, job)).setup().get();
        await(() -> a.sheet != null && exact(sheetView(a.sheet), "중지") != null);
        // 편집 → 지우기 while it runs.
        AgentRunner.save(app, List.of());
        feed.send(stream(ANSWER));
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(BuddyJobs.State.DONE, job.state());
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        assertNotNull("what it found is kept", run);
        assertEquals(ANSWER, run.getString("text"));
        await(() -> exact(sheetView(a.sheet), "다시 찾기") != null);
        View panel = sheetView(a.sheet);
        assertNotNull(exact(panel, "증시 뉴스"));
        assertNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().startsWith("아직 찾은")));
        // Its job's tap: the same result.
        AgentActivity b = Robolectric.buildActivity(AgentActivity.class, BuddyHands.opening(app, job)).setup().get();
        await(() -> b.sheet != null);
        assertNotNull(findView(sheetView(b.sheet), v -> v instanceof TextView t && t.getText().toString().contains("나스닥 선물이")));
    }

    /**
     * Followed in its sheet in front (over another app: the home screen not on screen), its end shows there: no notification
     * with a sound for the result being looked at, and its passing word is not said again.
     */
    @Test public void aRunWatchedInItsSheetIsNotNotifiedOfWhatIsOnScreen() throws Exception {
        Feed feed = new Feed();
        FakeGrok grok = new FakeGrok("acct-1").feed(feed);
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        BuddyJobs.Job job = BuddyJobs.latestRunning();
        await(() -> grok.asked.size() == 1);
        AgentActivity a = Robolectric.buildActivity(AgentActivity.class, BuddyHands.opening(app, job)).setup().get();
        await(() -> a.sheet != null && exact(sheetView(a.sheet), "중지") != null);
        assertFalse(HomeActivity.visible);
        feed.send(stream(ANSWER));
        assertTrue(done.await(10, TimeUnit.SECONDS));
        await(() -> exact(sheetView(a.sheet), "다시 찾기") != null);
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        assertTrue("no notification for what is on screen", shadowOf(nm).getAllNotifications().stream()
            .noneMatch(x -> String.valueOf(x.extras.getCharSequence(Notification.EXTRA_TITLE)).startsWith("증시 뉴스 · ")));
        await(() -> BuddyJobs.untold(System.currentTimeMillis()).isEmpty());
    }

    /**
     * The sheet opened just as its run ends (a fast failure, or a slow run's last moment): it shows the new result, never the
     * one before as if it were new (whether it runs is read before its result).
     */
    @Test public void aSheetOpenedAsItsRunEndsShowsTheNewResult() throws Exception {
        long before = System.currentTimeMillis() - 3_600_000L;
        app.getSharedPreferences(HomeActivity.PREFS, 0).edit().putString(AgentRunner.RUNS, Jsons.obj(AgentPresets.STOCKS, Jsons.obj("id", AgentPresets.STOCKS, "name", "증시 뉴스",
            "engine", "grok", "ok", true, "text", "- 어제 나온 소식: 코스피가 0.5% 내렸어요.", "sources", new JSONArray(), "note", "", "by", "Grok · 웹·X 검색", "started", before, "at", before, "hours", 12)).toString()).commit();
        Feed feed = new Feed();
        FakeGrok grok = new FakeGrok("acct-1").feed(feed);
        AgentRunner.grok = grok;
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        await(() -> grok.asked.size() == 1);
        // The sheet's own thread reads; the run ends before the sheet's part on the main thread runs (held here a moment).
        Field liveField = AgentRunner.class.getDeclaredField("LIVE"); liveField.setAccessible(true);
        Object live = liveField.get(null);
        AgentActivity a;
        synchronized (live) {
            a = Robolectric.buildActivity(AgentActivity.class, AgentActivity.result(app, AgentPresets.STOCKS)).setup().get();
            for (int i = 0; i < 500 && reading(); i++) Thread.sleep(10);
            feed.send(stream(ANSWER));
            assertTrue(done.await(10, TimeUnit.SECONDS));
        }
        AgentActivity shown = a;
        await(() -> shown.sheet != null && exact(sheetView(shown.sheet), "다시 찾기") != null);
        View panel = sheetView(shown.sheet);
        assertNotNull(findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("코스피가 외국인 매수로")));
        assertNull("not the result before", findView(panel, v -> v instanceof TextView t && t.getText().toString().contains("어제 나온 소식")));
    }

    /** A cancel the user did not ask for (the AI's own connection changed under it) is a failure said with why, not a silent stop. */
    @Test public void aCancelTheUserDidNotAskForIsSaidAsAFailure() throws Exception {
        AgentRunner.grok = new FakeGrok("acct-1").throwing(new java.util.concurrent.CancellationException("GPT 연결이 바뀌어 이전 요청을 멈췄어요."));
        CountDownLatch done = new CountDownLatch(1);
        AgentRunner.start(app, AgentPresets.STOCKS, done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        BuddyJobs.Job job = BuddyJobs.all().get(BuddyJobs.all().size() - 1);
        assertEquals(BuddyJobs.State.FAILED, job.state());
        JSONObject run = AgentRunner.result(app, AgentPresets.STOCKS);
        assertEquals("GPT 연결이 바뀌어 이전 요청을 멈췄어요.", run.getString("error"));
        assertTrue(BuddyJobs.passing(job), BuddyJobs.passing(job).startsWith("증시 뉴스는 막혔어. "));
        // Which failures offer the connection's page: a refused login or account, never a limit, a silent server or the app.
        assertTrue(AgentRunner.reconnects(new dev.jun.gyeot.core.ProviderError(401, "Grok 로그인이 만료됐어요. 설정 → Grok에서 다시 로그인해 주세요.")));
        assertTrue(AgentRunner.reconnects(new IllegalStateException("Grok 연결이 해제되거나 바뀌었어요. 현재 계정을 확인한 뒤 다시 보내 주세요.")));
        assertFalse(AgentRunner.reconnects(new dev.jun.gyeot.core.ProviderError(500, "Grok 요청을 마치지 못했어요 (HTTP 500).")));
        assertFalse(AgentRunner.reconnects(new java.net.SocketTimeoutException("Read timed out")));
        assertFalse(AgentRunner.reconnects(new NoSuchMethodError("fake")));
    }

    // ── helpers ─────────────────────────────────────────────────────
    /** Whether the sheet's own thread still reads (it has not posted its part yet, nor waits on a lock). */
    private static boolean reading() {
        for (Thread t : Thread.getAllStackTraces().keySet())
            if ("gyeot-agent-result".equals(t.getName()) && t.isAlive() && t.getState() != Thread.State.BLOCKED) return true;
        return false;
    }
    /** The job's line as the home screen shows it now. */
    private static String line(BuddyJobs.Job job) { return BuddyJobs.line(job, System.currentTimeMillis()); }
    /** The job as the home screen's page gets it (BuddyJobs.json). */
    private static JSONObject jsonOf(BuddyJobs.Job job) throws Exception {
        JSONArray all = BuddyJobs.json(System.currentTimeMillis());
        for (int i = 0; i < all.length(); i++) if (all.getJSONObject(i).getString("id").equals(job.id)) return all.getJSONObject(i);
        throw new AssertionError("not on the line");
    }
    /** The next preset's sheet started (AgentActivity), skipping any other screen; null for none yet. */
    private Intent nextAgentSheet() {
        for (Intent i; (i = shadowOf(app).getNextStartedActivity()) != null; )
            if (i.getComponent() != null && AgentActivity.class.getName().equals(i.getComponent().getClassName())) return i;
        return null;
    }
    /** The home screen's one door, as its page calls it: {name, args}. */
    private static java.util.function.Consumer<String[]> gate(HomeActivity home) throws Exception {
        idle(100);
        WebView web = find(home.getWindow().getDecorView(), WebView.class);
        Object gate = shadowOf(web).getJavascriptInterface("Gyeot");
        Field secret = HomeActivity.class.getDeclaredField("secret"); secret.setAccessible(true);
        String token = (String) secret.get(home);
        Method call = gate.getClass().getDeclaredMethod("call", String.class, String.class, String.class); call.setAccessible(true);
        return a -> { try { call.invoke(gate, token, a[0], a[1]); idle(10); } catch (Exception e) { throw new AssertionError(e); } };
    }
    private static void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    /** Until it holds (work off the main thread posts back to it), ten seconds at most. */
    private static void await(BooleanSupplier holds) throws Exception {
        for (int i = 0; i < 500; i++) { idle(10); if (holds.getAsBoolean()) return; Thread.sleep(20); }
        fail("did not happen in time");
    }
    private static Notification only(List<Notification> all, Predicate<Notification> match) {
        List<Notification> found = all.stream().filter(match).toList();
        assertEquals("one notification: " + all.size(), 1, found.size());
        return found.get(0);
    }
    private static View sheetView(Dialog d) {
        View decor = d.getWindow().getDecorView();
        var m = decor.getResources().getDisplayMetrics();
        int width = Math.min(m.widthPixels - Math.round(24 * m.density), Math.round(480 * m.density));
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Math.round(m.heightPixels * .86f), View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        return decor;
    }
    private static <T> T find(View v, Class<T> type) {
        if (type.isInstance(v)) return type.cast(v);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { T t = find(g.getChildAt(i), type); if (t != null) return t; }
        return null;
    }
    private static <T> List<T> all(View v, Class<T> type) { List<View> out = new ArrayList<>(); collect(v, type::isInstance, out); return out.stream().map(type::cast).toList(); }
    private static void collect(View v, Predicate<View> match, List<View> out) {
        if (match.test(v)) out.add(v);
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), match, out);
    }
    private static View findView(View v, Predicate<View> match) { List<View> out = new ArrayList<>(); collect(v, match, out); return out.isEmpty() ? null : out.get(0); }
    private static View exact(View root, String words) { return findView(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().equals(words)); }
    private static View starts(View root, String words) { return findView(root, x -> x instanceof TextView t && x.isShown() && t.getText().toString().startsWith(words)); }
    /** The sheet over a dimmed screen, at the bottom as it shows, for 준. */
    private static void save(View panel, String name) throws Exception {
        var m = panel.getResources().getDisplayMetrics();
        Bitmap b = Bitmap.createBitmap(m.widthPixels, Math.max(m.heightPixels, panel.getHeight() + 40), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(0xff2b2440); c.drawColor(0x66000000);
        c.save(); c.translate((b.getWidth() - panel.getWidth()) / 2f, b.getHeight() - panel.getHeight() - 24 * m.density); panel.draw(c); c.restore();
        for (String dir : new String[]{System.getProperty("ui.output", "build/ui-verification"), SHOTS}) {
            File f = new File(dir); f.mkdirs();
            try (FileOutputStream out = new FileOutputStream(new File(f, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        }
    }
}
