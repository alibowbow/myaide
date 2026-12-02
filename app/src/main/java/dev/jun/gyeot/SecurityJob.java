package dev.jun.gyeot;

import android.app.job.*;
import android.os.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SecurityJob extends JobService {
    private final ConcurrentHashMap<Integer,AtomicBoolean> active=new ConcurrentHashMap<>();
    @Override public boolean onStartJob(JobParameters params) {
        if (!SecurityWatch.enabled(this)) return false;
        if (((GyeotApp)getApplication()).deferSecurityCheck()) {
            new Handler(Looper.getMainLooper()).post(()->jobFinished(params,true));
            return true;
        }
        AtomicBoolean cancelled=new AtomicBoolean();
        active.put(params.getJobId(),cancelled);
        new Thread(() -> {
            boolean retry=false;
            try {
                var scan=SecurityWatch.refresh(this,()->cancelled.get() || !SecurityWatch.enabled(this));
                if (scan!=null && !cancelled.get() && SecurityWatch.enabled(this)) {
                    // Each urgent change on its own notification; the rest as the one summary that opens 최근 변경.
                    var telling=dev.jun.gyeot.core.ZombieCheck.telling(scan.urgent(),scan.alerts());
                    SecurityWatch.notifyUrgent(this,telling.each());
                    if (telling.summary()>0) SecurityWatch.notifyChanges(this,telling.summary());
                }
            } catch (Exception unavailable) { retry=true; }
            boolean reschedule=retry;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (active.remove(params.getJobId(),cancelled)) jobFinished(params,reschedule);
                // A content-trigger job runs once: watch the settings again (after finishing, so the new one is not stopped with this).
                if (params.getJobId()==SecurityWatch.TRIGGER && !reschedule) SecurityWatch.watchSettings(this);
            });
        },"phone-security-check").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        AtomicBoolean token=active.remove(params.getJobId()); if (token!=null) token.set(true);
        return SecurityWatch.enabled(this);
    }
}
