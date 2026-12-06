package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import dev.jun.gyeot.core.RequestAbort;
import dev.jun.gyeot.core.radar.Agents;
import dev.jun.gyeot.core.radar.Engine;
import dev.jun.gyeot.core.radar.Events;
import dev.jun.gyeot.core.radar.Radar;
import dev.jun.gyeot.core.radar.RadarStore;
import dev.jun.gyeot.core.radar.ThemeBook;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 메타 레이더 on the phone: one refresh at a time (the job's or the screen's), its files in filesDir/radar (core/radar/RadarStore).
 * A refresh reads the market (Nasdaq, the delayed screener and daily bars; Yahoo only where Nasdaq has nothing), runs the engine,
 * sends the alerts the rules let through, reads SEC filings for the moving themes after a close, then gives the AI looks it
 * earned to the connected AIs (RadarAgents: free and subscription first, within the day's budget in its settings). Nothing here
 * trades, orders or pays. Never on the main thread.
 */
final class RadarEngine {
    static final String CHANNEL = "radar";
    /** Notification ids 4600..4631 (one per theme, by hash), 4640 the daily digest. */
    static final int NOTICE = 4600, DIGEST = 4640;

    private static RadarEngine one;
    /**
     * A new application (the process started; under Robolectric, every test): the engine is made again for it. Before, the
     * first test's engine, with its files and its refresh still running, served every test after it (a run of an earlier
     * test wrote schedule.json under MetaRadarScreenTests in a whole run).
     */
    static synchronized void started() { one = null; netForTest = null; RadarJob.started(); }
    static synchronized RadarEngine get(Context c) {
        if (one == null) one = new RadarEngine(c.getApplicationContext());
        return one;
    }

    final Context app;
    final RadarStore store;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean stop = new AtomicBoolean();
    private final AtomicReference<Runnable> cancel = new AtomicReference<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile String doing = "", error = "";
    private volatile long started, finished;
    private volatile Radar.Run last;
    /** The last refresh's fetch (its provisional bars too), so a run computed again shows the same session. */
    private volatile Engine.Fetch fetched;
    private volatile List<String> notes = List.of();

    private RadarEngine(Context app) {
        this.app = app;
        this.store = new RadarStore(new java.io.File(app.getFilesDir(), "radar").toPath());
    }

    // ---- listening (the screen) ----

    void listen(Runnable r) { listeners.add(r); }
    void unlisten(Runnable r) { listeners.remove(r); }
    private void changed() { for (Runnable r : listeners) try { r.run(); } catch (RuntimeException ignored) {} }
    private void doing(String what) { doing = what; changed(); }

    boolean running() { return running.get(); }
    JSONObject status() {
        JSONObject o = new JSONObject();
        try {
            o.put("running", running.get()).put("doing", doing).put("started", started).put("finished", finished).put("error", error);
            o.put("notes", new JSONArray(notes));
            JSONObject s = store.settings();
            o.put("next", Engine.nextRun(store, System.currentTimeMillis(), s.optInt("every", 30)));
            o.put("enabled", s.optBoolean("enabled", true));
            o.put("research", new JSONObject().put("running", researching.get() != null).put("doing", researchDoing)
                    .put("queued", userAsks.size() + autoAsks.size()).put("user_queued", userAsks.size()));
            o.put("schedule", Engine.schedule(store, System.currentTimeMillis()));
        } catch (org.json.JSONException ignored) { }
        return o;
    }

    /** The newest run: the last refresh's, else one computed from the saved files (pure, no network). Off the main thread. */
    Radar.Run current() {
        Radar.Run r = last;
        if (r != null) return r;
        synchronized (this) {
            if (last != null) return last;
            try { last = Radar.run(Engine.input(store, null, System.currentTimeMillis())); }
            catch (RuntimeException unreadable) { last = null; }
            return last;
        }
    }
    List<String> notes() { return notes; }
    String lastError() { return error == null ? "" : error; }
    /** After the theme book or the catalysts changed (the screen, an AI look): the run again from the files, pure. */
    void recompute() {
        try { last = Radar.run(Engine.input(store, fetched, System.currentTimeMillis())); }
        catch (RuntimeException unreadable) { /* the last one stays */ }
        changed();
    }

    // ---- refreshing ----

    /** Starts a refresh on its own thread unless one runs (false then). research: give the AI looks it earned. */
    boolean start(boolean research) {
        if (!running.compareAndSet(false, true)) return false;
        stop.set(false);
        new Thread(() -> {
            long began = System.currentTimeMillis();
            try { refresh(stop::get, research); }
            finally {
                running.set(false);
                try { Engine.ran(store, "user", began, System.currentTimeMillis(), error.isEmpty() && !stop.get(), stop.get() ? "멈춤" : error, store.settings().optInt("every", 30)); }
                catch (Exception unsaved) { /* said on the screen */ }
                // a failed run, or the close's bars still due, brings the job's next run sooner (Engine.nextRun)
                RadarJob.schedule(app);
                changed();
            }
        }, "meta-radar").start();
        changed();
        return true;
    }
    /** As start, on the caller's thread (the job's); false when one already ran. */
    boolean runHere(BooleanSupplier stopped, boolean research) {
        if (!running.compareAndSet(false, true)) return false;
        stop.set(false);
        try { refresh(() -> stopped.getAsBoolean() || stop.get(), research); return true; }
        finally { running.set(false); changed(); }
    }
    /** Stops the refresh and the AI looks (the screen's 멈춤; the job's stop). */
    void stop() { stop.set(true); RequestAbort.cancel(cancel); stopResearch(); }

    // ---- AI looks: their own queue, so a refresh never waits for a model ----

    /** One look waiting: the ask, the run it is about, and who hears the end (a look the user asked for). */
    private record Queued(Events.Ask ask, Radar.Run run, java.util.function.Consumer<String> told) {}
    private final java.util.concurrent.LinkedBlockingDeque<Queued> userAsks = new java.util.concurrent.LinkedBlockingDeque<>(), autoAsks = new java.util.concurrent.LinkedBlockingDeque<>();
    private final AtomicReference<RadarAgents.Stop> researching = new AtomicReference<>();
    private final AtomicBoolean worker = new AtomicBoolean();
    private volatile String researchDoing = "";

    /** The radar's own looks (after a refresh): queued behind the user's; a look already queued for the same key is not added twice. */
    void queue(List<Events.Ask> asks, Radar.Run run) {
        for (Events.Ask a : asks) {
            boolean dup = false;
            for (Queued q : autoAsks) if (q.ask().key().equals(a.key())) dup = true;
            if (!dup) autoAsks.add(new Queued(a, run, null));
        }
        work();
    }
    /** A look the user asked for: first in line; false when the day's count for the user's looks is used up. */
    boolean ask(Events.Ask ask, java.util.function.Consumer<String> told) {
        if (Events.userLeft(store.settings().optInt("ai_user_per_day", Events.USER_PER_DAY), store.lines("agent_runs.jsonl"), System.currentTimeMillis())
                - userAsks.size() <= 0) return false;
        userAsks.add(new Queued(ask, null, told));
        work();
        return true;
    }
    /** Stops the look in flight (its request aborted) and drops the queued ones; nothing is logged as a failure. */
    void stopResearch() {
        List<Queued> dropped = new ArrayList<>(userAsks);
        userAsks.clear(); autoAsks.clear();
        RadarAgents.Stop s = researching.get();
        if (s != null) s.stop();
        for (Queued q : dropped) if (q.told() != null) q.told().accept("멈췄어요");
    }
    /** Whether looks are running or waiting (the job keeps the process for them). */
    boolean researchBusy() { return researching.get() != null || !userAsks.isEmpty() || !autoAsks.isEmpty(); }
    /** Waits while looks run or wait, until stopped or the time is up (the job's own limit). */
    void awaitResearch(BooleanSupplier stopped, long maxMs) {
        long until = System.currentTimeMillis() + maxMs;
        while (researchBusy() && System.currentTimeMillis() < until) {
            if (stopped.getAsBoolean()) { stopResearch(); return; }
            try { Thread.sleep(500); } catch (InterruptedException e) { stopResearch(); return; }
        }
    }
    private void work() {
        if (!worker.compareAndSet(false, true)) return;
        new Thread(() -> {
            try {
                for (Queued q; (q = userAsks.isEmpty() ? autoAsks.poll() : userAsks.poll()) != null; ) one(q);
            } finally {
                worker.set(false);
                researchDoing = "";
                changed();
                if (!userAsks.isEmpty() || !autoAsks.isEmpty()) work();
            }
        }, "meta-radar-research").start();
    }
    private void one(Queued q) {
        RadarAgents.Stop s = new RadarAgents.Stop(null);
        researching.set(s);
        String said = "조사하지 못했어요.";
        try {
            AppStore appStore = ((GyeotApp) app).store();
            Radar.Run run = q.run() != null ? q.run() : current();
            int answered = RadarAgents.research(appStore, store, run, List.of(q.ask()), paidOk(store.settings()), s, what -> { researchDoing = what; changed(); });
            // The answer's sources read at once (a claim counts as checked only once its page was read): on the look's own stop.
            if (answered > 0 && !s.stopped()) {
                researchDoing = "원문 확인 중"; changed();
                try {
                    Engine.checkSources(store, net(s::stopped, s.inFlight), SOURCE_PAGES, store.settings().optString("sec_contact"), System.currentTimeMillis(),
                            () -> { Thread.sleep(300); if (s.stopped()) throw new InterruptedException("stopped"); }, s::stopped);
                } catch (java.io.IOException | InterruptedException unread) { /* the next refresh reads the rest */ }
            }
            Events.Ask a = q.ask();
            Agents.Role role = Agents.role(a.role());
            said = s.stopped() ? "멈췄어요" : answered > 0 ? "조사를 마쳤어요" : RadarAgents.failure(store, a.key(), role);
            // What the look found counts at once: the run again from the files (tracks moved once, in after).
            if (answered > 0) recompute();
        } catch (RuntimeException e) {
            said = "조사하지 못했어요: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally {
            researching.set(null);
            if (q.told() != null) try { q.told().accept(said); } catch (RuntimeException ignored) { }
        }
    }

    private void refresh(BooleanSupplier stopped, boolean research) {
        started = System.currentTimeMillis(); error = ""; doing("시세 받는 중 (Nasdaq)");
        List<String> said = new ArrayList<>();
        try {
            Engine.Net net = net(stopped);
            Engine.Pace pace = () -> { Thread.sleep(250); if (stopped.getAsBoolean()) throw new InterruptedException("stopped"); };
            long now = System.currentTimeMillis();
            Engine.Fetch f = Engine.collect(store, net, now, pace);
            fetched = f;
            Engine.due(store, f);
            said.addAll(f.notes);
            doing("테마 계산 중");
            Radar.Input in = Engine.input(store, f, now);
            Radar.Run r = Radar.run(in);
            last = r;
            JSONObject settings = store.settings();
            int perDay = settings.optInt("ai_per_day", Events.LOOKS_PER_DAY);
            // Looks still waiting in the queue are not in the log yet: they count against the day's looks already.
            Engine.Outcome o = Engine.after(store, in, r, Math.max(0, perDay - autoAsks.size() - (researching.get() != null ? 1 : 0)), now);
            notify(o.alerts, r.provisional);
            if (o.forecastsAdded > 0) said.add("새 예측 기록 " + o.forecastsAdded + "개");
            if (o.forecastsScored > 0) said.add("채점한 예측 " + o.forecastsScored + "개");
            changed();
            boolean reread = false;
            // the close read from its last quotes (its daily bars not in yet) reads the filings and sources as a closed session's run does
            if ((!r.provisional || r.closing) && !stopped.getAsBoolean()) {
                Set<String> moving = Engine.moving(store, now);
                if (!moving.isEmpty()) {
                    doing("SEC 공시 확인 중 (" + moving.size() + "종목)");
                    try { reread = Engine.sec(store, net, moving, settings.optString("sec_contact"), now, pace) > 0; }
                    catch (IOException e) { said.add("SEC 공시를 읽지 못했어요: " + e.getMessage()); }
                }
                // Watched tickers the market no longer lists: followed by their SEC CIK to a new ticker (or ended as delisted).
                if (!stopped.getAsBoolean()) {
                    try {
                        List<String> ids = Engine.identities(store, net, f, settings.optString("sec_contact"), now, pace);
                        if (!ids.isEmpty()) { said.addAll(ids); reread = true; }
                    } catch (IOException e) { said.add("티커 변경을 확인하지 못했어요: " + e.getMessage()); }
                }
                // Catalysts whose pages were not read yet (a look that answered before, a page that failed): a few pages a run.
                if (!stopped.getAsBoolean()) {
                    doing("촉매 원문 확인 중");
                    try {
                        int pages = Engine.checkSources(store, net, SOURCE_PAGES, settings.optString("sec_contact"), now, pace, stopped);
                        if (pages > 0) { said.add("촉매 원문 " + pages + "개를 읽었어요"); reread = true; }
                    } catch (IOException e) { said.add("촉매 원문을 읽지 못했어요: " + e.getMessage()); }
                }
            }
            // News, policy, papers and filings (each source on its own clock, in sessions and on closed days): after the prices are on
            // the screen, so they never wait for it. Their catalysts, attention and candidate themes count in the run again below; the
            // narratives they found are looked at by the discovery AI from the next refresh.
            if (!stopped.getAsBoolean()) {
                doing("뉴스·정책 수집 중");
                try {
                    Engine.NewsRun nr = Engine.news(store, net, settings.optString("sec_contact"), now, pace);
                    if (nr.added() > 0 || nr.catalysts() > 0 || !nr.registered().isEmpty()) reread = true;
                    if (nr.catalysts() > 0) said.add("뉴스·정책에서 새 촉매 " + nr.catalysts() + "개");
                    if (!nr.registered().isEmpty()) said.add("뉴스 서사에서 후보 테마 " + nr.registered().size() + "개: " + String.join(", ", nr.registered()));
                    if (!nr.failed().isEmpty()) said.add(String.join(", ", nr.failed()) + "에서 받지 못했어요 (데이터 상태에 까닭)");
                } catch (IOException e) { said.add("뉴스·정책을 저장하지 못했어요: " + e.getMessage()); }
            }
            // The looks it earned go to their own queue (one model at a time, the user's first): the next refresh does not wait for them.
            if (research && !o.asks.isEmpty() && !stopped.getAsBoolean() && perDay > 0) {
                queue(o.asks, r);
                said.add("AI 조사 " + o.asks.size() + "건을 차례로 맡겼어요");
            }
            // The filings' risk and the catalysts found count in the scores: the run again for the screen, at once (pure; tracks moved
            // once, in after). Before, new filings waited for the next refresh when no AI look answered. The saved files hold them, so
            // a run computed after a restart has them too.
            if (reread) { last = Radar.run(Engine.input(store, f, System.currentTimeMillis())); changed(); }
            store.audit("refresh", new JSONObject().put("as_of", r.asOf).put("provisional", r.provisional).put("asked", f.asked)
                    .put("failed", f.failed.size()).put("alerts", o.alerts.size()).put("asks", o.asks.size()), System.currentTimeMillis());
        } catch (InterruptedException stoppedNow) {
            said.add("멈췄어요.");
        } catch (Exception e) {
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            said.add("새로 고침이 실패했어요: " + error);
        } finally {
            notes = List.copyOf(said);
            finished = System.currentTimeMillis();
            doing = "";
        }
    }
    static Set<String> paidOk(JSONObject settings) {
        Set<String> out = new LinkedHashSet<>();
        JSONArray a = settings.optJSONArray("paid_ok");
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    /** The market's public pages over the app's HTTP (no keys, no cookies); a stop aborts the request in flight. */
    private Engine.Net net(BooleanSupplier stopped) { return net(stopped, cancel); }
    /** The market's pages as a test answers them (null on a phone: the app's HTTP). */
    static volatile Engine.Net netForTest;
    /** The same with its own abort (the looks' queue stops its page reads without touching a refresh's request). */
    private static Engine.Net net(BooleanSupplier stopped, AtomicReference<Runnable> abort) {
        return (url, headers) -> {
            if (stopped.getAsBoolean()) throw new IOException("stopped");
            Engine.Net test = netForTest;
            if (test != null) return test.get(url, headers);
            abort.set(null);
            try (OpenAiAccount.Http.Exchange ex = OpenAiAccount.Http.open("GET", url, headers, null, 25_000, abort)) {
                return new Engine.Reply(ex.status, OpenAiAccount.Http.read(ex.body, 24 * 1024 * 1024));
            }
        };
    }
    /** Source pages read per refresh, and after each look that answered. */
    static final int SOURCE_PAGES = 12;

    // ---- alerts ----

    private void notify(List<Events.Event> alerts, boolean provisional) {
        if (alerts.isEmpty()) return;
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return;
        if (nm.getNotificationChannel(CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "메타 레이더", NotificationManager.IMPORTANCE_DEFAULT));
        ThemeBook book = store.themes(System.currentTimeMillis());
        for (Events.Event e : alerts) {
            boolean market = "market".equals(e.theme());
            int id = market ? DIGEST : NOTICE + Math.floorMod(e.theme().hashCode(), 32);
            ThemeBook.Theme t = market ? null : book.theme(e.theme());
            Intent tap = new Intent(app, MetaRadarActivity.class).putExtra(MetaRadarActivity.THEME, market ? "" : e.theme())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open = PendingIntent.getActivity(app, id, tap, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            String title = (provisional ? "잠정 · " : "") + e.title();
            String body = (t == null ? "" : t.name + " · ") + e.detail() + (provisional ? "\n장중 지연 시세로 본 잠정 신호예요 (마감 뒤 다시 확인)." : "");
            Notification n = new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(title).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body))
                    .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build();
            try { nm.notify(id, n); } catch (RuntimeException refused) { /* the radar's alerts log still has it */ }
        }
    }

    /** For the screen: every role → the AI it would go to now. */
    JSONArray routing() {
        try { return RadarAgents.routing(((GyeotApp) app).store(), store, paidOk(store.settings())); }
        catch (RuntimeException e) { return new JSONArray(); }
    }
    /** The engines the radar may name in its settings (paid_ok). */
    static Set<String> engines() { return Set.of("chatgpt", "grok", "claude", "gemini", "nim", "groq"); }
}
