package dev.jun.gyeot;

import android.app.Activity;
import android.app.job.JobScheduler;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 메타 레이더's screen on the phone side (준: "위 시스템을 구축하고 홈화면 바로가기도 만들어줘"): the home shortcut opens it
 * (HtmlWallpaper.target "radar"), the web view fills the screen and is served only from the app (its page with the app's colors
 * in, /api/* from the radar's files; any other address is refused), an empty radar answers {"empty":true} so the page offers 시작,
 * nothing runs on its own before the user started it (no job), and once started its own job is set (not 예약 작업's). The page
 * itself is drawn in tests/browser/radar.test.js.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class MetaRadarScreenTests {
    private static WebView webIn(View v) {
        if (v instanceof WebView w) return w;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { WebView w = webIn(g.getChildAt(i)); if (w != null) return w; }
        return null;
    }
    private static WebResourceRequest get(String url) {
        Uri u = Uri.parse(url);
        return new WebResourceRequest() {
            @Override public Uri getUrl() { return u; }
            @Override public boolean isForMainFrame() { return false; }
            @Override public boolean isRedirect() { return false; }
            @Override public boolean hasGesture() { return false; }
            @Override public String getMethod() { return "GET"; }
            @Override public Map<String, String> getRequestHeaders() { return Map.of(); }
        };
    }
    private static String body(WebResourceResponse r) throws Exception { return new String(r.getData().readAllBytes(), StandardCharsets.UTF_8); }

    @Test public void theHomeShortcutOpensTheRadar() {
        Intent target = HtmlWallpaper.target(RuntimeEnvironment.getApplication(), "radar");
        assertNotNull("the shortcut opens something", target);
        assertEquals(MetaRadarActivity.class.getName(), target.getComponent().getClassName());
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void itsPageIsServedByTheAppOnly() throws Exception {
        Activity a = Robolectric.buildActivity(MetaRadarActivity.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        WebView web = webIn(a.getWindow().getDecorView());
        assertNotNull("a web view", web);
        ViewGroup.LayoutParams lp = web.getLayoutParams();
        assertTrue("the whole screen (inside the system bars)", lp.width == ViewGroup.LayoutParams.MATCH_PARENT && lp.height == ViewGroup.LayoutParams.MATCH_PARENT);
        assertEquals(MetaRadarActivity.BASE, shadowOf(web).getLastLoadedUrl());
        WebViewClient client = shadowOf(web).getWebViewClient();

        WebResourceResponse page = client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE));
        assertEquals("text/html", page.getMimeType());
        String html = body(page);
        assertTrue("its page", html.contains("<title>메타 레이더</title>"));
        assertFalse("the app's colors put in", html.contains("/*APP_COLORS*/"));
        assertTrue("as CSS variables: " + MetaRadarActivity.colors(), html.contains("--bg:rgba(") && html.contains("--accent:rgba("));

        JSONObject overview = new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/overview"))));
        assertTrue("an empty radar: the page offers 시작 " + overview, overview.optBoolean("empty"));
        JSONObject status = new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/status"))));
        assertFalse("not running", status.optBoolean("running"));
        assertFalse("not started by the user yet", status.optBoolean("started_radar"));
        assertFalse(status.optBoolean("has_data"));
        JSONObject settings = new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/settings"))));
        assertTrue("its settings with the engines it may name " + settings, settings.has("engines") && settings.has("alerts") && settings.optInt("ai_per_day", -1) >= 0);
        JSONArray paid = settings.optJSONArray("paid_ok");
        assertTrue("no paid AI allowed until the user ticks one", paid == null || paid.length() == 0);
        JSONObject unknown = new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/anything"))));
        assertTrue(unknown.has("error") || unknown.optBoolean("empty"));

        WebResourceResponse outside = client.shouldInterceptRequest(web, get("https://example.com/x.js"));
        assertEquals("another site is refused", 404, outside.getStatusCode());
        assertEquals(0, outside.getData().readAllBytes().length);
        WebResourceResponse file = client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "../secrets"));
        assertEquals(404, file.getStatusCode());
    }

    /** Weekday bars ending on the last closed session, so 환승 분석 needs no network (Engine.ensure keeps what it has). */
    private static dev.jun.gyeot.core.radar.Bars bars(String sym, int n, java.util.function.IntToDoubleFunction price) {
        java.time.LocalDate d = dev.jun.gyeot.core.radar.MarketClock.lastClosed(java.time.Instant.now());
        java.util.List<java.time.LocalDate> days = new java.util.ArrayList<>();
        while (days.size() < n) { if (d.getDayOfWeek().getValue() <= 5) days.add(0, d); d = d.minusDays(1); }
        java.util.List<dev.jun.gyeot.core.radar.Bars.Bar> list = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) { double c = price.applyAsDouble(i); list.add(new dev.jun.gyeot.core.radar.Bars.Bar((int) days.get(i).toEpochDay(), c, c * 1.01, c * 0.99, c, 3_000_000)); }
        return dev.jun.gyeot.core.radar.Bars.of(sym, list, "test", 0, false);
    }

    /**
     * 환승 분석 on the phone's side (준: "A주식 B주식 티커를 각각 입력하면 환승하는게 어떤지 평가해주고"): /api/switch answers before the
     * radar's first 시작, a wrong pair is said and not run, and a run (bars already kept, no AI connected) saves the comparison with
     * Android's org.json, tells the page twice (numbers, then the AI), and keeps why the AI did not answer.
     */
    @Test public void aSwitchIsComparedBeforeTheRadarRuns() throws Exception {
        Activity a = Robolectric.buildActivity(MetaRadarActivity.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        WebView web = webIn(a.getWindow().getDecorView());
        WebViewClient client = shadowOf(web).getWebViewClient();
        JSONObject page = new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/switch"))));
        assertTrue("answers before 시작 " + page, page.has("items") && page.getJSONArray("items").length() == 0 && !page.optBoolean("has_radar") && !page.optBoolean("empty"));
        Object bridge = shadowOf(web).getJavascriptInterface("RadarApp");
        java.lang.reflect.Method start = bridge.getClass().getMethod("switchStart", String.class, String.class);
        assertTrue(start.isAnnotationPresent(android.webkit.JavascriptInterface.class));
        assertEquals("A와 B가 같은 종목이에요", start.invoke(bridge, "ionq", "IONQ "));
        assertTrue(String.valueOf(start.invoke(bridge, "삼성전자", "LAES")).contains("영문"));
        assertEquals("BRK.B", RadarSwitch.ticker(" brk/b"));

        RadarEngine engine = RadarEngine.get(a);
        for (String sym : new String[]{"SPY", "QQQ", "IWM"}) engine.store.putBars(bars(sym, 300, i -> 400 + i * 0.2));
        engine.store.putBars(bars("AAA", 300, i -> 50 + Math.sin(i / 5.0)));
        engine.store.putBars(bars("BBB", 300, i -> 20 * Math.pow(1.003, i)));
        java.util.List<String[]> told = new java.util.concurrent.CopyOnWriteArrayList<>();
        AppStore app = ((GyeotApp) a.getApplication()).store();
        assertEquals("", RadarSwitch.start(app, engine.store, () -> null, "aaa", "bbb", (id, said) -> told.add(new String[]{id, said})));
        assertTrue("one at a time", RadarSwitch.start(app, engine.store, () -> null, "AAA", "CCC", (id, said) -> {}).contains("진행 중"));
        for (int i = 0; i < 200 && RadarSwitch.running() != null; i++) Thread.sleep(50);
        assertNull("finished", RadarSwitch.running());
        assertEquals("the page told twice: the numbers, then the AI " + told.size(), 2, told.size());
        String id = told.get(0)[0];
        assertTrue(id.startsWith("AAA-BBB-") && told.get(0)[1].isEmpty() && told.get(1)[0].equals(id));
        assertTrue("the AI's failure said " + told.get(1)[1], told.get(1)[1].startsWith("AI 의견은 받지 못했어요"));
        JSONObject saved = new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/switch?id=" + id)))).getJSONObject("result");
        assertTrue("B gaining on A leans to the switch " + saved.optDouble("score"), saved.optDouble("score") > 8 && saved.optString("error").isEmpty());
        assertTrue("every part, the chart, the table", saved.getJSONArray("parts").length() >= 7 && saved.getJSONObject("chart").getJSONArray("d").length() > 100
                && saved.getJSONArray("table").length() >= 15);
        assertTrue("the AI's failure kept with it " + saved.optJSONObject("ai"), saved.getJSONObject("ai").has("error") && !saved.getJSONObject("ai").optBoolean("ok"));
        assertTrue("without the radar: said, no candidates", saved.getJSONArray("notes").toString().contains("새로 고치면") && saved.getJSONArray("alternatives").length() == 0);
        assertEquals("listed", id, new JSONObject(body(client.shouldInterceptRequest(web, get(MetaRadarActivity.BASE + "api/switch")))).getJSONArray("items").getJSONObject(0).getString("id"));
    }

    /**
     * GyeotApp's start sets the radar's job too (RadarJob.schedule on its "media-index" thread, after the media index): on a slow
     * machine that came after this test's own schedule and set the job from what it read before (CI, 0.4.766: the job 35 hours
     * off on a Saturday night). The app's start is let finish first.
     */
    private static void settled() throws InterruptedException {
        for (Thread t : Thread.getAllStackTraces().keySet()) if ("media-index".equals(t.getName())) t.join(20_000);
    }

    @Test public void nothingRunsBeforeTheUserStartsIt() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        settled();
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        RadarEngine engine = RadarEngine.get(c);
        engine.store.putSettings(new JSONObject().put("enabled", true));
        RadarJob.schedule(c);
        assertNull("not started: no job of its own", jobs.getPendingJob(RadarJob.JOB));
        engine.store.putSettings(new JSONObject().put("enabled", true).put("started", true).put("every", 30));
        RadarJob.schedule(c);
        assertNotNull("started: its own job", jobs.getPendingJob(RadarJob.JOB));
        assertTrue("persisted, on any network", jobs.getPendingJob(RadarJob.JOB).isPersisted());
        engine.store.putSettings(new JSONObject().put("enabled", false).put("started", true));
        RadarJob.schedule(c);
        assertNull("turned off: no job kept", jobs.getPendingJob(RadarJob.JOB));
    }

    /**
     * 준: "마감한지가 한참됐는데;;" — after a failed run, or while the closed session's daily bars are not in, the job comes back
     * soon (15 minutes after a failure, within the hour while the bars are due), never later than its slot; else as before.
     */
    @Test public void aFailedOrWaitingRunComesBackSoon() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        settled();
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        RadarEngine engine = RadarEngine.get(c);
        engine.store.putSettings(new JSONObject().put("enabled", true).put("started", true).put("every", 30));
        long now = System.currentTimeMillis(), slot = dev.jun.gyeot.core.radar.Engine.nextRun(now, 30) - now;
        int closed = (int) dev.jun.gyeot.core.radar.MarketClock.lastClosed(java.time.Instant.ofEpochMilli(now)).toEpochDay();

        engine.store.write("schedule.json", new JSONObject().put("failures", 1));
        RadarJob.schedule(c);
        long wait = jobs.getPendingJob(RadarJob.JOB).getMinLatencyMillis();
        assertTrue("a failed run: within 15 minutes (" + wait + ")", wait <= Math.min(slot, 15 * 60_000L) + 5_000);
        assertEquals("the screen's next run is the job's", engine.store.read("schedule.json").optLong("planned"), engine.status().optLong("next"), 60_000);

        engine.store.write("schedule.json", new JSONObject().put("bars_due", closed));
        RadarJob.schedule(c);
        wait = jobs.getPendingJob(RadarJob.JOB).getMinLatencyMillis();
        assertTrue("the close's bars due: within the hour (" + wait + ")", wait <= Math.min(slot, 60 * 60_000L) + 5_000);

        engine.store.write("schedule.json", new JSONObject().put("bars_due", closed - 3).put("failures", 0));
        RadarJob.schedule(c);
        wait = jobs.getPendingJob(RadarJob.JOB).getMinLatencyMillis();
        assertEquals("an older session's wait and no failures: the slot as before", slot, wait, 10_000);
    }

    /** A job's parameters as Android would hand them (its constructor is hidden): every field empty, the stop reason as given. */
    private static android.app.job.JobParameters params(int stopReason) throws Exception {
        java.lang.reflect.Constructor<?> most = null;
        for (java.lang.reflect.Constructor<?> k : android.app.job.JobParameters.class.getDeclaredConstructors()) if (most == null || k.getParameterCount() > most.getParameterCount()) most = k;
        most.setAccessible(true);
        Class<?>[] types = most.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) args[i] = types[i] == int.class ? (Object) 0 : types[i] == long.class ? (Object) 0L : types[i] == boolean.class ? (Object) false : null;
        android.app.job.JobParameters p = (android.app.job.JobParameters) most.newInstance(args);
        org.robolectric.util.ReflectionHelpers.setField(p, "mStopReason", stopReason);
        return p;
    }

    /**
     * Android stops a running job when its id is scheduled again ("If a job with the given ID is currently running, it will be
     * stopped"), and the radar set its job again at the app's start, at a refresh's end and at each run's own end: a process
     * started to run the job stopped that run ("시스템이 작업을 멈춤", again in 15 minutes), and a refresh that ended while the job
     * waited for the AI looks stopped them, the ones the user asked for too ("멈췄어요"). Now the app's start leaves a kept job
     * as it is once its time has come, sets it again before that only for a sooner run, and sets one when none is kept; while
     * this process runs the job only the run's own end sets the next one; and a stop that is the app's own setting stops nothing.
     */
    @Test public void theJobIsNotSetAgainUnderItsRun() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        settled();
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        RadarEngine engine = RadarEngine.get(c);
        engine.store.putSettings(new JSONObject().put("enabled", true).put("started", true).put("every", 30));

        // the app's start: none kept (a force stop clears an app's jobs) → set, its plan written
        RadarJob.keep(c);
        android.app.job.JobInfo first = jobs.getPendingJob(RadarJob.JOB);
        assertNotNull("none kept: the start sets it", first);
        assertTrue("its plan written", engine.store.read("schedule.json").optLong("planned") > System.currentTimeMillis());
        // kept, its time come (it may be running: this process may have been started for it) → left, whatever is true now
        engine.store.write("schedule.json", new JSONObject().put("planned", System.currentTimeMillis() - 2_000).put("failures", 1));
        RadarJob.keep(c);
        assertSame("its time come: left as it is", first, jobs.getPendingJob(RadarJob.JOB));
        // kept, its time hours off, a failure since → the sooner run is set
        engine.store.write("schedule.json", new JSONObject().put("planned", System.currentTimeMillis() + 3 * 3_600_000L).put("failures", 1));
        RadarJob.keep(c);
        android.app.job.JobInfo sooner = jobs.getPendingJob(RadarJob.JOB);
        assertNotSame("a sooner run asked before its time: set again", first, sooner);
        assertTrue("within 15 minutes (" + sooner.getMinLatencyMillis() + ")", sooner.getMinLatencyMillis() <= 15 * 60_000L + 5_000);
        // kept, nothing sooner → left
        RadarJob.keep(c);
        assertSame("the same run: left", sooner, jobs.getPendingJob(RadarJob.JOB));
        // the radar off: the start cancels it as before
        engine.store.putSettings(new JSONObject().put("enabled", false).put("started", true));
        RadarJob.keep(c);
        assertNull("off: no job kept", jobs.getPendingJob(RadarJob.JOB));
        engine.store.putSettings(new JSONObject().put("enabled", true).put("started", true).put("every", 30));
        engine.store.write("schedule.json", new JSONObject());
        RadarJob.schedule(c);
        android.app.job.JobInfo kept = jobs.getPendingJob(RadarJob.JOB);
        assertNotNull(kept);

        // a run of the job in this process (its first request held): nothing else sets the job under it
        java.util.concurrent.CountDownLatch asked = new java.util.concurrent.CountDownLatch(1), let = new java.util.concurrent.CountDownLatch(1);
        RadarEngine.netForTest = (url, headers) -> {
            asked.countDown();
            try { let.await(30, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            throw new java.io.IOException("offline");
        };
        RadarJob job = Robolectric.setupService(RadarJob.class);
        android.app.job.JobParameters run = params(android.app.job.JobParameters.STOP_REASON_UNDEFINED);
        assertTrue("the run goes on on its own thread", job.onStartJob(run));
        assertTrue("the run asks the market", asked.await(30, java.util.concurrent.TimeUnit.SECONDS));
        engine.store.write("schedule.json", new JSONObject().put("planned", System.currentTimeMillis() + 3 * 3_600_000L).put("failures", 1));
        RadarJob.schedule(c);   // a refresh's end, the settings saved
        RadarJob.keep(c);       // the app's start
        assertSame("under a run nothing sets the job again", kept, jobs.getPendingJob(RadarJob.JOB));
        // the app's own setting comes to the run as a stop of Android's: nothing of the radar's is stopped for it
        assertFalse(job.onStopJob(params(android.app.job.JobParameters.STOP_REASON_CANCELLED_BY_APP)));
        assertTrue("the run goes on", engine.running());

        // the system stops the run: it ends, is written as stopped, and its own end sets the next run (a failure: within 15 minutes)
        assertFalse(job.onStopJob(params(android.app.job.JobParameters.STOP_REASON_TIMEOUT)));
        let.countDown();
        long until = System.currentTimeMillis() + 30_000;
        while (jobs.getPendingJob(RadarJob.JOB) == kept && System.currentTimeMillis() < until) Thread.sleep(20);
        android.app.job.JobInfo next = jobs.getPendingJob(RadarJob.JOB);
        assertNotSame("the run's own end set the next one", kept, next);
        // (the plan is written right after the job is set)
        while (!engine.store.read("schedule.json").has("set_at") && System.currentTimeMillis() < until) Thread.sleep(20);
        JSONObject left = engine.store.read("schedule.json");
        assertEquals("the stopped run is written as that", "시스템이 작업을 멈춤", left.optString("last_error"));
        assertEquals("one more failure in a row", 2, left.optInt("failures"));
        assertTrue("after two failures: within 30 minutes (" + next.getMinLatencyMillis() + ")", next.getMinLatencyMillis() <= 30 * 60_000L + 5_000);
        assertEquals("the plan is the job's", left.optLong("planned") - left.optLong("set_at"), next.getMinLatencyMillis(), 1_000);
        // the run over: the job is set as before
        until = System.currentTimeMillis() + 10_000;
        android.app.job.JobInfo after = next;
        while (after == next && System.currentTimeMillis() < until) { Thread.sleep(20); RadarJob.schedule(c); after = jobs.getPendingJob(RadarJob.JOB); }
        assertNotSame("after the run the job is set again as before", next, after);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("the run told Android it was finished", ((org.robolectric.shadows.ShadowJobService) org.robolectric.shadow.api.Shadow.extract(job)).getIsJobFinished());

        // which stops are the app's own
        assertTrue("its own setting with the radar on", RadarJob.ownDoing(android.app.job.JobParameters.STOP_REASON_CANCELLED_BY_APP, false));
        assertFalse("the radar turned off (the job cancelled) is a stop", RadarJob.ownDoing(android.app.job.JobParameters.STOP_REASON_CANCELLED_BY_APP, true));
        for (int reason : new int[]{android.app.job.JobParameters.STOP_REASON_UNDEFINED, android.app.job.JobParameters.STOP_REASON_TIMEOUT, android.app.job.JobParameters.STOP_REASON_PREEMPT,
                android.app.job.JobParameters.STOP_REASON_DEVICE_STATE, android.app.job.JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY, android.app.job.JobParameters.STOP_REASON_USER,
                android.app.job.JobParameters.STOP_REASON_QUOTA, android.app.job.JobParameters.STOP_REASON_APP_STANDBY, android.app.job.JobParameters.STOP_REASON_BACKGROUND_RESTRICTION})
            assertFalse("the system's stop " + reason, RadarJob.ownDoing(reason, false));
    }
}
