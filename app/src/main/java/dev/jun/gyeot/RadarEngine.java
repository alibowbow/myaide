package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import dev.jun.gyeot.core.RequestAbort;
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
            o.put("next", Engine.nextRun(System.currentTimeMillis(), s.optInt("every", 30)));
            o.put("enabled", s.optBoolean("enabled", true));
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
            try { refresh(stop::get, research); }
            finally { running.set(false); changed(); }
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
    void stop() { stop.set(true); RequestAbort.cancel(cancel); }

    private void refresh(BooleanSupplier stopped, boolean research) {
        started = System.currentTimeMillis(); error = ""; doing("시세 받는 중 (Nasdaq)");
        List<String> said = new ArrayList<>();
        try {
            Engine.Net net = net(stopped);
            Engine.Pace pace = () -> { Thread.sleep(250); if (stopped.getAsBoolean()) throw new InterruptedException("stopped"); };
            long now = System.currentTimeMillis();
            Engine.Fetch f = Engine.collect(store, net, now, pace);
            fetched = f;
            said.addAll(f.notes);
            doing("테마 계산 중");
            Radar.Input in = Engine.input(store, f, now);
            Radar.Run r = Radar.run(in);
            last = r;
            JSONObject settings = store.settings();
            int perDay = settings.optInt("ai_per_day", 16);
            Engine.Outcome o = Engine.after(store, in, r, perDay, now);
            notify(o.alerts, r.provisional);
            if (o.forecastsAdded > 0) said.add("새 예측 기록 " + o.forecastsAdded + "개");
            if (o.forecastsScored > 0) said.add("채점한 예측 " + o.forecastsScored + "개");
            changed();
            boolean reread = false;
            if (!r.provisional && !stopped.getAsBoolean()) {
                Set<String> moving = Engine.moving(store, now);
                if (!moving.isEmpty()) {
                    doing("SEC 공시 확인 중 (" + moving.size() + "종목)");
                    try { reread = Engine.sec(store, net, moving, settings.optString("sec_contact"), now, pace) > 0; }
                    catch (IOException e) { said.add("SEC 공시를 읽지 못했어요: " + e.getMessage()); }
                }
            }
            if (research && !o.asks.isEmpty() && !stopped.getAsBoolean() && perDay > 0) {
                AppStore appStore = ((GyeotApp) app).store();
                Set<String> paidOk = paidOk(settings);
                int answered = RadarAgents.research(appStore, store, r, o.asks, paidOk, stopped, this::doing);
                said.add("AI 조사 " + answered + "/" + o.asks.size() + "건");
                reread |= answered > 0;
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
    private Engine.Net net(BooleanSupplier stopped) {
        return (url, headers) -> {
            if (stopped.getAsBoolean()) throw new IOException("stopped");
            cancel.set(null);
            try (OpenAiAccount.Http.Exchange ex = OpenAiAccount.Http.open("GET", url, headers, null, 25_000, cancel)) {
                return new Engine.Reply(ex.status, OpenAiAccount.Http.read(ex.body, 24 * 1024 * 1024));
            }
        };
    }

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
