package dev.jun.gyeot;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;

/**
 * OpenRouter's model list read again (OpenRouterModels.schedule: every 6 hours by default, with a network; a run missed offline
 * comes when the network is back). The sync keeps the last good list when it fails, so a stopped run loses nothing.
 */
public final class OpenRouterJob extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        AppStore store = ((GyeotApp) getApplication()).store();
        new Thread(() -> {
            // The key's own count of free requests is read again too (free; its count starts again at UTC midnight), so real
            // decisions and evaluation go by today's number, not the one from when the settings page was last open.
            try { if (store.openrouter.connected()) { store.openrouter.refresh(false); store.openrouterModels.syncNow("자동 동기화"); } else store.openrouterModels.updateEvaluations(); }
            catch (RuntimeException quiet) { /* the next run */ }
            finally { new Handler(Looper.getMainLooper()).post(() -> jobFinished(params, false)); }
        }, "openrouter-sync").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { return false; }
}
