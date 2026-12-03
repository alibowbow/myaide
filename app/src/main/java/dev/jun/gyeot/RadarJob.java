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
 * each close (16:30 ET for the delayed day, 20:15 ET for the daily bars), on any network, once the user started the radar. Each run is one RadarEngine refresh with
 * the AI looks it earned; a stop ends it between requests. Turned off in its settings, no job is kept.
 */
public final class RadarJob extends JobService {
    static final int JOB = 4501;
    private final AtomicBoolean stopped = new AtomicBoolean();

    @Override public boolean onStartJob(JobParameters params) {
        stopped.set(false);
        new Thread(() -> {
            try { RadarEngine.get(this).runHere(stopped::get, true); }
            catch (RuntimeException quiet) { /* the next run tries again */ }
            finally {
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
            long now = System.currentTimeMillis(), at = Engine.nextRun(now, s.optInt("every", 30));
            JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, RadarJob.class)).setMinimumLatency(Math.max(0, at - now))
                    .setOverrideDeadline(Math.max(0, at - now) + 20 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build();
            jobs.schedule(job);
        } catch (RuntimeException refused) { /* the next app start sets it */ }
    }
}
