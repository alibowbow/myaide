package dev.jun.gyeot;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.radar.Engine;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 메타 레이더's own schedule (not 예약 작업's): in a US session every 15, 30 or 60 minutes as set (from 09:50 ET), and twice after
 * each close (16:30 ET for the delayed day, 20:15 ET for the daily bars), on any network, once the user started the radar. While
 * the closed session's daily bars are not in (Nasdaq posts them hours after the close) a run comes within the hour, and after a
 * failed run within 15 minutes, doubling (Engine.nextRun, core/radar/Closing). Each run is one RadarEngine refresh with
 * the AI looks it earned; a stop ends it between requests. Turned off in its settings, no job is kept.
 *
 * Android stops a running job when the same id is scheduled again ("If a job with the given ID is currently running, it will
 * be stopped"), so the job is never set again under a run: while this process runs it only the run's own end sets the next
 * one, the app's start leaves a job that is kept as it is (keep), and a stop that is the app's own setting is not a stop.
 */
public final class RadarJob extends JobService {
    static final int JOB = 4501;
    private final AtomicBoolean stopped = new AtomicBoolean();
    /** One at a time: what is read, the job set from it and the plan written are one step (of two callers at once the older view could be the job left). */
    private static final Object SETTING = new Object();
    /** This process's run of the job, from its start until it has set the next one: nothing else sets the job meanwhile. */
    private static volatile boolean running;
    /** The radar was off (or not started) when the job was last looked at: a cancel of the app's own then is a stop. */
    private static volatile boolean off;

    @Override public boolean onStartJob(JobParameters params) {
        stopped.set(false);
        running = true;
        new Thread(() -> {
            RadarEngine engine = RadarEngine.get(this);
            long began = System.currentTimeMillis();
            boolean ok = false, other = false; String why = "";
            try {
                ok = engine.runHere(stopped::get, true);
                // the screen's refresh was running: it is that run (it says how it went), not a failed one of the job's
                if (!ok) other = true;
                else if (!engine.lastError().isEmpty()) { ok = false; why = engine.lastError(); }
                // The looks the refresh earned run in their own queue; the job keeps the process while they do, within its time.
                if (!stopped.get()) engine.awaitResearch(stopped::get, 8 * 60_000L);
            }
            catch (RuntimeException quiet) { why = quiet.getMessage() == null ? quiet.getClass().getSimpleName() : quiet.getMessage(); }
            finally {
                if (!other) try { Engine.ran(engine.store, "job", began, System.currentTimeMillis(), ok && !stopped.get(), stopped.get() ? "시스템이 작업을 멈춤" : why,
                        engine.store.settings().optInt("every", 30)); }
                catch (Exception unsaved) { /* the next run is still set */ }
                // The next run is set before this one is finished, so the radar is never without one. For Android that stops
                // this run (it still counts as running): onStopJob knows it for the app's own doing and stops nothing.
                set(getApplicationContext(), false, true);
                running = false;
                new Handler(Looper.getMainLooper()).post(() -> jobFinished(params, false));
            }
        }, "meta-radar-job").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if (ownDoing(params.getStopReason(), off)) return false;
        stopped.set(true); RadarEngine.get(this).stop(); return false;
    }
    /**
     * Whether a stop is the app's own setting of the job again with the radar on (the run's own end; a caller that set it in
     * the moment before the run began): then nothing of the radar's is stopped. Before, each run's end stopped the engine
     * through this, and with it the AI looks still going and the ones the user had asked for ("멈췄어요"). The radar turned
     * off (the job cancelled) and every stop of the system's are stops.
     */
    static boolean ownDoing(int reason, boolean radarOff) { return reason == JobParameters.STOP_REASON_CANCELLED_BY_APP && !radarOff; }

    /**
     * Sets the next run from the settings (or cancels it when the radar is off). Safe from any thread. While this process
     * runs the job it sets nothing: the run's end does, from what is true then.
     */
    static void schedule(Context c) { set(c, false, false); }
    /**
     * At the app's start: a job that is kept (waiting, or running: this process may have been started for it) is left as it
     * is, set again only for a sooner run while its time has not come (Engine.resets), and set when there is none (a force
     * stop clears an app's jobs). Before, the start set it again whatever was kept, which stopped the run that had just begun.
     */
    static void keep(Context c) { set(c, true, false); }

    private static void set(Context c, boolean start, boolean end) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class); if (jobs == null) return;
        synchronized (SETTING) {
            try {
                dev.jun.gyeot.core.radar.RadarStore store = RadarEngine.get(c).store;
                org.json.JSONObject s = store.settings();
                // Only once the user started the radar (its screen's 시작), and while it is on.
                if (!s.optBoolean("started") || !s.optBoolean("enabled", true)) { off = true; if (jobs.getPendingJob(JOB) != null) jobs.cancel(JOB); return; }
                off = false;
                if (running && !end) return;
                long now = System.currentTimeMillis(), at = Engine.nextRun(store, now, s.optInt("every", 30));
                if (start && !Engine.resets(jobs.getPendingJob(JOB) != null, store.read("schedule.json").optLong("planned"), at, now)) return;
                JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, RadarJob.class)).setMinimumLatency(Math.max(0, at - now))
                        .setOverrideDeadline(Math.max(0, at - now) + 20 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build();
                jobs.schedule(job);
                try { Engine.planned(store, at, now); } catch (Exception unsaved) { /* the screen shows the last one */ }
            } catch (RuntimeException refused) { /* the next app start sets it */ }
        }
    }
    /** A new application (the process started; under Robolectric, every test): no run of the job is this one's yet. */
    static void started() { running = false; off = false; }
}
