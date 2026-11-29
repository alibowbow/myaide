package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.AgentPresets;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.MainRequest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 에이전트 바로가기's runs (core/AgentPresets: the home screen's 에이전트 satellite, "증시 뉴스"). A tap runs its preset on the
 * app's own thread, never the main one, as one of 퍼레's jobs (BuddyJobs.AGENT): the small line under the search with 중지
 * ("● 증시 뉴스 찾는 중"), the passing word when it ends ("증시 뉴스 찾았어! 눌러 봐"), "어떻게 돼 가?". Its result, the last one
 * of each preset, is kept in the home screen's prefs (RUNS) and AgentActivity shows it: the answer with its sources as links,
 * or what failed and when. Ended while the home screen is not on screen: a notification opens it. An AI that is not connected
 * is said at once, its tap the connection's settings page (never a dead end). The presets are kept there too (PRESETS);
 * every read and write of them is off the main thread.
 */
final class AgentRunner {
    private AgentRunner() {}
    static final String PRESETS = "agents", RUNS = "agentRuns";
    /** Tests put their own Grok session here (null: the app's own, store.grok). */
    static volatile GrokWorkClient.Session grok;
    /** A preset's run that goes on, by preset id: a second tap says so instead of searching twice. */
    private static final Map<String, BuddyJobs.Job> LIVE = new ConcurrentHashMap<>();
    private static final ExecutorService RUN = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "gyeot-agent"); t.setDaemon(true); return t; });

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(HomeActivity.PREFS, Context.MODE_PRIVATE); }
    /** The presets (the defaults until the user changed them). Blocking: off the main thread. */
    static List<AgentPresets.Preset> presets(Context c) { return AgentPresets.parse(prefs(c).getString(PRESETS, "")); }
    /** Keeps the presets. Off the main thread. */
    static void save(Context c, List<AgentPresets.Preset> list) { prefs(c).edit().putString(PRESETS, AgentPresets.json(list)).apply(); }
    /** A preset's last result ({id, name, engine, ok, text, sources, note, error, fix, started, at, cutoff, hours}), or null. Blocking. */
    static JSONObject result(Context c, String id) {
        try { JSONObject all = new JSONObject(prefs(c).getString(RUNS, "{}")); return all.optJSONObject(id == null ? "" : id); }
        catch (Exception unreadable) { return null; }
    }
    private static synchronized void keep(Context c, JSONObject run) {
        JSONObject all;
        try { all = new JSONObject(prefs(c).getString(RUNS, "{}")); } catch (Exception unreadable) { all = obj(); }
        put(all, run.optString("id"), run);
        // Only the presets there are: a removed one's result goes with it.
        java.util.Set<String> ids = new java.util.HashSet<>(); for (AgentPresets.Preset p : presets(c)) ids.add(p.id());
        JSONArray names = all.names();
        for (int i = 0; names != null && i < names.length(); i++) if (!ids.contains(names.optString(i))) all.remove(names.optString(i));
        prefs(c).edit().putString(RUNS, all.toString()).apply();
    }

    /** The preset's job while it runs (tests), or null. */
    static BuddyJobs.Job running(String id) { BuddyJobs.Job j = LIVE.get(id == null ? "" : id); return j != null && j.running() ? j : null; }
    /**
     * Runs the preset with this id. What to say at once ("" for nothing): it is already running, or it is gone. Not connected,
     * its job ends at once with the way to connect. Blocking only for the prefs: call off the main thread.
     */
    static String start(Context context, String id) { return start(context, id, null); }
    /** As above; done (tests) runs on the run's own thread once it ended and its result is kept. */
    static String start(Context context, String id, Runnable done) {
        Context c = context.getApplicationContext();
        AgentPresets.Preset p = AgentPresets.find(presets(c), id);
        if (p == null) return "그 바로가기는 없어졌어. 에이전트를 다시 눌러 봐.";
        AppStore store = ((GyeotApp) c).store();
        // The AI it uses, connected: else said at once, the tap its connection's page.
        GrokWorkClient.Session session = grok != null ? grok : store.grok;
        ScopedModels.Answer main = null;
        if (AgentPresets.MAIN.equals(p.engine())) try { main = ScopedModels.main(store).answering(); } catch (RuntimeException unsaved) { main = null; }
        boolean ready = AgentPresets.GROK.equals(p.engine()) ? !session.accountId().isBlank() : main != null;
        long now = System.currentTimeMillis();
        BuddyJobs.Job job;
        // Two quick taps: one run.
        synchronized (LIVE) {
            if (running(p.id()) != null) return "‘" + p.name() + "’ 벌써 찾고 있어. 줄에서 중지할 수 있어.";
            job = BuddyJobs.start(BuddyJobs.AGENT, p.name(), p.instruction(), now);
            if (ready) LIVE.put(p.id(), job);
        }
        if (!ready) {
            boolean grokOne = AgentPresets.GROK.equals(p.engine());
            String fix = grokOne ? "settings:grok" : "settings:ai", why = grokOne ? "Grok이 연결되지 않았어요." : "메인 대화에 연결된 AI가 없어요.";
            JSONObject run = obj("id", p.id(), "name", p.name(), "engine", p.engine(), "ok", false, "text", "", "sources", arr(), "note", "",
                "error", why, "fix", fix, "started", now, "at", now, "cutoff", AgentPresets.cutoff(p, now), "hours", p.hours());
            keep(c, run);
            BuddyJobs.opens(job, "fix:" + fix);
            BuddyJobs.end(job, BuddyJobs.State.FAILED, why + " 눌러서 " + (grokOne ? "Grok을 연결해 줘." : "AI를 연결해 줘."), now);
            if (done != null) done.run();
            return "";
        }
        AtomicBoolean stopped = new AtomicBoolean();
        AtomicReference<Runnable> cancel = new AtomicReference<>();
        BuddyJobs.stopper(job, () -> { stopped.set(true); Runnable r = cancel.get(); if (r != null) try { r.run(); } catch (RuntimeException ignored) {} });
        ScopedModels.Answer by = main;
        BuddyJobs.progress(job, -1, by == null ? "Grok" : by.label(store), by == null ? "웹과 X에서 찾는 중" : "웹에서 찾는 중");
        try {
            RUN.execute(() -> {
                try { run(c, store, session, by, p, job, now, stopped, cancel); }
                finally { LIVE.remove(p.id(), job); if (done != null) done.run(); }
            });
        } catch (RuntimeException refused) {
            LIVE.remove(p.id(), job);
            BuddyJobs.end(job, BuddyJobs.State.FAILED, "시작하지 못했어요. 다시 눌러 봐.", System.currentTimeMillis());
        }
        return "";
    }

    private static void run(Context c, AppStore store, GrokWorkClient.Session session, ScopedModels.Answer main, AgentPresets.Preset p,
            BuddyJobs.Job job, long started, AtomicBoolean stopped, AtomicReference<Runnable> cancel) {
        Runnable guard = () -> { if (stopped.get()) throw new CancellationException("stopped"); };
        String instructions = AgentPresets.instructions(p), input = AgentPresets.input(p, started);
        JSONObject run = obj("id", p.id(), "name", p.name(), "engine", p.engine(), "started", started, "cutoff", AgentPresets.cutoff(p, started), "hours", p.hours());
        try {
            String text, note, by; JSONArray sources;
            if (AgentPresets.GROK.equals(p.engine())) {
                WorkClient.Result r = GrokWorkClient.searchWebAndX(session, store.grok.model(), instructions, input, "", AgentPresets.xFrom(p, started), guard, cancel);
                text = r.text; sources = r.sources; note = r.note; by = "Grok · 웹·X 검색";
            } else {
                MainAdapters.Reply r = MainAdapters.send(store, main.selection(), MainRequest.of(instructions, input).tools(true, false), guard, cancel);
                text = r.text(); sources = r.sources(); note = r.note() + (r.unsearched() ? (r.note().isEmpty() ? "" : " ") + "웹 검색 없이 답했어요." : ""); by = main.label(store) + " · 웹 검색";
            }
            guard.run();
            if (text == null || text.isBlank()) throw new IllegalStateException("빈 답을 보냈어요.");
            long at = System.currentTimeMillis();
            put(run, "ok", true); put(run, "text", text.strip()); put(run, "sources", sources == null ? arr() : sources); put(run, "note", note == null ? "" : note.strip());
            put(run, "by", by); put(run, "at", at); put(run, "error", "");
            keep(c, run);
            BuddyJobs.opens(job, "agent:" + p.id());
            BuddyJobs.end(job, BuddyJobs.State.DONE, AgentPresets.headline(text), at);
        } catch (CancellationException stop) {
            BuddyJobs.end(job, BuddyJobs.State.STOPPED, "멈췄어요.", System.currentTimeMillis());
            return;
        } catch (Exception e) {
            if (stopped.get()) { BuddyJobs.end(job, BuddyJobs.State.STOPPED, "멈췄어요.", System.currentTimeMillis()); return; }
            long at = System.currentTimeMillis();
            String who = AgentPresets.GROK.equals(p.engine()) ? "Grok" : main.label(store);
            String why = e instanceof java.io.IOException ? "인터넷이 끊겼거나 " + who + "에 닿지 못했어요." : e.getMessage() == null || e.getMessage().isBlank() ? dev.jun.gyeot.core.Brand.josa(who, "이", "가") + " 답하지 못했어요." : e.getMessage();
            put(run, "ok", false); put(run, "text", ""); put(run, "sources", arr()); put(run, "note", "");
            put(run, "error", why); put(run, "fix", AgentPresets.GROK.equals(p.engine()) ? "settings:grok" : "settings:ai"); put(run, "at", at);
            keep(c, run);
            BuddyJobs.opens(job, "agent:" + p.id());
            BuddyJobs.end(job, BuddyJobs.State.FAILED, AgentPresets.kst(at).substring(11, 16) + "에 " + who + " 오류: " + why, at);
        }
        // Not on the home screen as it ends: a notification that opens it (the home screen says it in passing otherwise).
        if (!HomeActivity.visible && notify(c, p, run)) BuddyJobs.claim(job);
    }

    /** "증시 뉴스 · 15:04" and its first line, a tap opening the result (AgentActivity); false when notifications are off. */
    static boolean notify(Context c, AgentPresets.Preset p, JSONObject run) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        boolean ok = run.optBoolean("ok");
        String when = AgentPresets.kst(run.optLong("at")).substring(11, 16);
        String title = p.name() + " · " + when + (ok ? "" : " · 막힘");
        String line = ok ? AgentPresets.headline(run.optString("text")) : run.optString("error");
        if (line.isEmpty()) line = ok ? "찾았어요. 눌러서 출처와 함께 보기" : "찾지 못했어요. 눌러서 까닭 보기";
        int id = ("agent:" + p.id()).hashCode(); // its own slot and tap for each preset (256 buckets let two share one)
        PendingIntent open = PendingIntent.getActivity(c, id, AgentActivity.result(c, p.id()), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(line).setStyle(new Notification.BigTextStyle().bigText(line))
            .setContentIntent(open).setAutoCancel(true).build();
        try { nm.notify(id, n); return true; } catch (SecurityException off) { return false; }
    }
}
