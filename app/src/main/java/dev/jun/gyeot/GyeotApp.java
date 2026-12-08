package dev.jun.gyeot;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

public final class GyeotApp extends Application {
    private AppStore store;
    private BoardJobs boardJobs;
    BoardJobs boardJobs() {
        if (boardJobs == null) boardJobs = new BoardJobs(this);
        return boardJobs;
    }
    /** The lessons being written, when any were asked for in this process (RunningWork); never makes them. */
    BoardJobs boardJobsIfMade() { return boardJobs; }
    boolean deferSecurityCheck() {
        return store.voiceActive || store.voiceChat != null || (boardJobs != null && boardJobs.activeBoard() != null);
    }
    private int startedActivities;
    /** The activity of this app in front now, if any (main thread). */
    private java.lang.ref.WeakReference<Activity> resumed = new java.lang.ref.WeakReference<>(null);
    /** The phone's light/dark mode changed: the AI 브라우저's pages follow at once (BrowserRuntime.configurationChanged). */
    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        BrowserRuntime.configurationChanged(config);
    }
    @Override public void onCreate() {
        super.onCreate();
        FrontAgent.started(this); RadarEngine.started(); PhoneNets.started();
        // Gecko also starts Android child processes. They must not restore/cancel the main app's work journal.
        if (getPackageName().equals(Application.getProcessName())) {
            // The browser's saved logins (비밀번호 관리자), given to its runtime when it is made.
            BrowserRuntime.prepare = runtime -> LoginVault.attach(this, runtime);
            registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
                @Override public void onActivityStarted(Activity activity) { startedActivities++; }
                @Override public void onActivityStopped(Activity activity) { if (startedActivities > 0) startedActivities--; }
                @Override public void onActivityCreated(Activity activity, Bundle saved) {}
                @Override public void onActivityResumed(Activity activity) { resumed = new java.lang.ref.WeakReference<>(activity); OwnerAsk.resumed(activity); }
                @Override public void onActivityPaused(Activity activity) { if (resumed.get() == activity) resumed = new java.lang.ref.WeakReference<>(null); }
                @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
                @Override public void onActivityDestroyed(Activity activity) {}
            });
            DiagnosticsExport.installCrashRecorder(this);
            store = new AppStore(this);
            // 업데이트 중 작업 (RunningWork): what the last process was cut in is resumed or told; this one's work is kept in view.
            RunningWork.start(this, store);
            // 하루 기록 (core/DayLog): the book is only opened here; nothing is read until a line is kept or asked for.
            DayLogs.start(this, store);
            // Gemini 무료 한도, shared by every Gemini call the app makes on its own.
            GeminiQuotas.use(store);
            if (SecurityWatch.enabled(this)) SecurityWatch.restore(this);
            // 휴대폰 보안 · Wi-Fi 경고: Android calls back when the Wi-Fi changes; an open, fake-twin or proxied one is told once.
            try { WifiGuard.start(this); } catch (RuntimeException unavailable) { /* the Wi-Fi page still checks when opened */ }
            // How Android ended the previous process; a system kill during a call or task gets one notice.
            String exit = DiagnosticsExport.readExits(this);
            if (exit != null) store.exitNotice = exit;
            // Alarms do not survive a phone restart and nothing listens for boot: the 예약 작업 alarm comes back here.
            WorkScheduleAlarm.refresh(this, store);
            // 조건 알림 (사건 트리거): read once and listened for as the triggers need, off the main thread.
            TriggerWatch.start(this);
            // 들퍼레 하이파이: a stop kept for YouTube Music (this song, n songs, n minutes) goes on after the process came back (read off the main thread).
            HiFiRunner.restore(this);
            // The home screen's pages by name for the words ("트레이딩 들어가죠": core/VoiceWords.homePage): read when asked (prefs in memory).
            dev.jun.gyeot.core.VoiceWords.homePages = () -> {
                java.util.List<String> titles = new java.util.ArrayList<>();
                for (dev.jun.gyeot.core.HomeBoard.Slot slot : dev.jun.gyeot.core.HomeBoard.slots(getSharedPreferences(HomeActivity.PREFS, MODE_PRIVATE).getString(HomeActivity.PAGES, ""), "", ""))
                    if (slot.web() && !slot.title().isBlank()) titles.add(slot.title());
                return titles;
            };
            // Pictures and videos saved by an older version were never registered with Android's media index; do it once, off the main thread.
            AppStore saved = store; Thread index = new Thread(() -> {
                MediaIndex.registerExisting(this, saved);
                // Sound files a YouTube fetch left half-made (stopped, failed, the app closed mid-way) go once they are an hour old.
                try { YouTubeAudio.sweep(this, System.currentTimeMillis()); } catch (RuntimeException ignored) {}
                // 미니앱 알림 set for later by a page: alarms do not survive a restart, so each is set again here.
                try { PageNotices.rearm(this); } catch (RuntimeException ignored) {}
                // 남는 한도로 한 일 (SpareWork): its job set for the hours before the free day starts again.
                try { SpareWork.keep(this, saved); } catch (RuntimeException ignored) {}
                // 메타 레이더's schedule (RadarJob), once the user has started the radar: a job that is kept is left as it is
                // (this process may have been started to run it, and setting it again would stop that run).
                try { RadarJob.keep(this); } catch (RuntimeException ignored) {}
                // Every decision call counted (DecisionLog), and OpenRouter's model list: its job as the settings say, and a sync now
                // when the last good list is older than its interval (OpenRouterModels.started).
                saved.decisionLog.load();
                try { saved.openrouterModels.started(this); } catch (RuntimeException ignored) {}
            }, "media-index"); index.setDaemon(true); index.start();
        }
    }
    /** Any of this app's activities is started, not only MainActivity: the app has a visible window. */
    boolean activityVisible() { return startedActivities > 0; }
    /** This app's activity in front now, or null (main thread). */
    Activity resumed() { return resumed.get(); }
    public AppStore store() {
        if (store == null) throw new IllegalStateException("AppStore is only available in the main process");
        return store;
    }
}

