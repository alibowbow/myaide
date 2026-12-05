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
 */
public final class RadarJob extends JobService {
    static final int JOB = 4501;
    private final AtomicBoolean stopped = new AtomicBoolean();

    @Override public boolean onStartJob(JobParameters params) {
        stopped.set(false);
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
                schedule(getApplicationContext());
                new Handler(Looper.getMainLooper()).post(() -> jobFinished(params, false));
            }
        }, "meta-radar-job").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { stopped.set(true); RadarEngine.get(this).stop(); return false; }

    /** Sets the next run from the settings (or cancels it when the radar is off). Safe from any thread. */
    static void schedule(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class); if (jobs == null) return;
        try {
            org.json.JSONObject s = RadarEngine.get(c).store.settings();
            // Only once the user started the radar (its screen's 시작), and while it is on.
            if (!s.optBoolean("started") || !s.optBoolean("enabled", true)) { if (jobs.getPendingJob(JOB) != null) jobs.cancel(JOB); return; }
            long now = System.currentTimeMillis(), at = Engine.nextRun(RadarEngine.get(c).store, now, s.optInt("every", 30));
            JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, RadarJob.class)).setMinimumLatency(Math.max(0, at - now))
                    .setOverrideDeadline(Math.max(0, at - now) + 20 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build();
            jobs.schedule(job);
            try { Engine.planned(RadarEngine.get(c).store, at, now); } catch (Exception unsaved) { /* the screen shows the last one */ }
        } catch (RuntimeException refused) { /* the next app start sets it */ }
    }
}
