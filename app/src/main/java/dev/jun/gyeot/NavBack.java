package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.Driving;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * The map back in front after a voice assistant job of the app's own, while driving (core/Driving.comeBack). On 준's
 * drive "한로로 입춘 틀어줘" went through a phone task that opened YouTube over 네이버 지도, and nothing ever brought the map
 * back: he drove on with a video screen in front. Now a phone task, or the voice's own steps, that left another app in
 * front brings the navigation app that was there back to the front, through its own task as its icon does (the guidance
 * running in it stays as it was). Never when the user moved on to another app by themselves, asked to see that app, or the
 * job waits for them there; on a wide screen the app was opened beside the map instead (PhoneService.openApp), and a
 * split screen needs no return. The binder reads run on the caller's thread (not the main one), the start on the main one.
 * An app the job left playing (YouTube without background play pauses as the map comes to the front) gets the check a
 * play gets (MediaPlay): a moment after the return, one play signal if it paused, and the log says when it stays paused.
 */
final class NavBack {
    private NavBack() {}
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** The phone as the return sees it (tests put their own). */
    static class Parts {
        String front() { return PhoneService.frontApp(); }
        /** Whether the screen is split now (null: unknown). */
        Boolean split() { return onMain(PhoneService::screenSplit, null); }
        /** An intent started the way Android allows now (DeviceActionRunner.start): its route. */
        String start(Context c, Intent intent, boolean overlay) { return onMain(() -> DeviceActionRunner.start(c, intent, overlay), "notification"); }
        /** Whether an app can open beside the one in front: this app's taskbar is up on a wide screen (as MediaPlay's). */
        boolean wide(Context c) {
            AppStore store = ((GyeotApp) c.getApplicationContext()).store();
            return store.taskbar() && Taskbar.applies(c) && PhoneService.taskbarHidden() != null;
        }
        /** The app's own media session now (null: none, or no 알림 접근). Binder: not on the main thread. */
        dev.jun.gyeot.core.NowPlaying.Snapshot playing(Context c, String pkg) {
            MediaNow.Reading r = MediaNow.read(c, pkg, false);
            return r.playing() != null && pkg.equals(r.playing().pkg()) ? r.playing() : null;
        }
        void play(Context c, String pkg) { MediaNow.send(c, "play", pkg); }
        void sleep(long millis) throws InterruptedException { Thread.sleep(millis); }
    }
    static Parts parts = new Parts();
    private static <T> T onMain(java.util.concurrent.Callable<T> what, T otherwise) {
        if (Looper.myLooper() == Looper.getMainLooper()) { try { return what.call(); } catch (Exception e) { return otherwise; } }
        CompletableFuture<T> done = new CompletableFuture<>();
        MAIN.post(() -> { try { done.complete(what.call()); } catch (Exception e) { done.complete(otherwise); } });
        try { return done.get(10, TimeUnit.SECONDS); } catch (Exception gone) { return otherwise; }
    }

    /** Whether an app a job opens now goes beside the map instead (Driving.beside on this phone). Main thread. */
    static boolean beside(Context c, Driving.State drive, String navBefore) {
        if (!Driving.beside(drive, navBefore, true)) return false;
        try { return parts.wide(c); } catch (RuntimeException unknown) { return false; }
    }

    /**
     * After a job (not on the main thread): brings navBefore back when Driving.comeBack says so, and says the map's name, ""
     * when it did not. brought: the app the job's last step saw (or opened); words: the user's; answer: the job's own.
     */
    static String after(Context c, Driving.State drive, String navBefore, String brought, String words, String answer, boolean overlay) {
        if (drive == null || !drive.driving() || navBefore == null || navBefore.isBlank() || brought == null || brought.isBlank() || brought.equals(navBefore)) return "";
        String front = parts.front();
        Boolean split = brought.equals(front) ? parts.split() : null;
        if (!Driving.comeBack(drive, navBefore, brought, front, c.getPackageName(), split, words, answer)) {
            if (brought.equals(front) && Boolean.TRUE.equals(split)) log(c, "  · " + Driving.label(navBefore) + " 옆에 열려 있어 그대로 둬요");
            return "";
        }
        String map = Driving.label(navBefore);
        Intent nav = c.getPackageManager().getLaunchIntentForPackage(navBefore);
        if (nav == null) { log(c, "  ✗ " + map + "로 돌아가지 못했어요 · 앱을 열 수 없어요"); return ""; }
        dev.jun.gyeot.core.NowPlaying.Snapshot sound = playingNow(c, brought);
        String route = parts.start(c, nav.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), overlay);
        if (!DeviceActionRunner.started(route)) { log(c, "  ✗ " + map + "로 돌아가지 못했어요 · " + route); return ""; }
        log(c, "↩ 길안내로 돌아감 · " + map + " · " + route);
        if (sound != null && sound.moving()) keepPlaying(c, brought, map, sound.app());
        return map;
    }
    private static dev.jun.gyeot.core.NowPlaying.Snapshot playingNow(Context c, String pkg) {
        try { return parts.playing(c, pkg); } catch (RuntimeException unknown) { return null; }
    }
    /** The app was playing as the map came back: a moment later, one play signal if it paused in the background (MediaPlay's check). */
    private static void keepPlaying(Context c, String pkg, String map, String label) {
        try {
            parts.sleep(MediaPlay.SETTLE_MS);
            dev.jun.gyeot.core.NowPlaying.Snapshot later = playingNow(c, pkg);
            if (later == null || later.moving()) return;
            parts.play(c, pkg);
            parts.sleep(MediaPlay.SETTLE_MS);
            later = playingNow(c, pkg);
            boolean paused = later == null || !later.moving();
            log(c, "  · " + map + "로 돌아오니 " + label + "가 멈춰서 재생 신호 · " + (paused ? "그래도 멈춤 (백그라운드 재생이 안 되는 앱일 수 있어요)" : "다시 재생"));
        } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
    }
    private static final java.util.concurrent.ExecutorService RUN = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-nav-back"); t.setDaemon(true); return t; });
    /** after, from the main thread: on this class's own thread. */
    static void later(Context c, Driving.State drive, String navBefore, String brought, String words, String answer, boolean overlay) {
        Context app = c.getApplicationContext();
        try { RUN.execute(() -> { try { after(app, drive, navBefore, brought, words, answer, overlay); } catch (RuntimeException failed) { log(app, "  ✗ 길안내로 돌아가지 못했어요 · " + failed.getClass().getSimpleName()); } }); }
        catch (RuntimeException stopped) { /* none */ }
    }
    private static void log(Context c, String line) { try { ((GyeotApp) c.getApplicationContext()).store().phoneLog(line); } catch (RuntimeException noStore) { /* tests */ } }
}
