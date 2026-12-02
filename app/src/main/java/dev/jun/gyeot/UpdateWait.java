package dev.jun.gyeot;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.UpdateHold;
import java.io.File;
import java.util.List;
import java.util.Set;

/**
 * The app's own updater waits for running work before Android's installer opens (준: "업데이트 중에 작업이 중단되지 않도록
 * 해줘"). A verified update is ready: with nothing running (RunningWork) the installer opens as before; with work running it
 * is held, and the update page, the banner and the updater's notice say "작업 2개가 끝나면 업데이트할게요" with a small
 * '지금 설치' (one Ui.dialog naming what stops). The hold ends by itself when the last job ends or after UpdateHold.LIMIT_MS;
 * then the installer opens in front, or, with the app away, one notice opens it (Android's installer asks either way:
 * nothing installs silently). An update let go while the app was away is looked at again when MainActivity is back: work
 * started since is waited for (UpdateHold.stillGoes). Main thread. The hold lives with the process: if it dies, the work
 * died with it, and the next check offers the update again.
 */
final class UpdateWait {
    private UpdateWait() {}
    /** The verified update held while work runs, and since when. */
    private static File held; private static long since;
    /** The update the hold let go, to open when MainActivity is in front next; why, and the runs it was let go over. */
    private static File go; private static UpdateHold.Why goWhy = UpdateHold.Why.NONE; private static Set<String> goOver = Set.of();
    static final int NOTICE = 0x6170;

    /** The update is verified and ready: the installer now, or held while work runs. */
    static void ready(AppStore store, File apk) {
        if (apk == null) return;
        boolean wasHeld = held == apk;
        int running = RunningWork.count(store);
        // Reading what runs may itself have let this hold go (RunningWork.sync → check): the installer is open already.
        if (wasHeld && held != apk) return;
        UpdateHold.Move move = UpdateHold.decide(running, wasHeld ? since : 0, System.currentTimeMillis(), false);
        if (move == UpdateHold.Move.INSTALL) { release(store, apk, !wasHeld ? UpdateHold.Why.NONE : running > 0 ? UpdateHold.Why.TIMEOUT : UpdateHold.Why.ENDED); return; }
        if (!wasHeld) { since = System.currentTimeMillis(); RunningWork.hurry(); }
        held = apk; go = null;
        store.updater.notice(line(store));
    }
    /** Holding an update now. */
    static boolean holding() { return held != null; }
    /** The line where the update is offered while it waits ("" when it does not). */
    static String line(AppStore store) {
        if (held == null) return "";
        return UpdateHold.line(RunningWork.NOW.count(), RunningWork.NOW.names());
    }
    /** After each read of what runs (RunningWork.sync): the hold goes when the work ended or it waited long enough. */
    static void check(AppStore store) {
        File apk = held; if (apk == null) return;
        if (!apk.isFile()) { held = null; since = 0; return; }
        int running = RunningWork.NOW.count();
        if (UpdateHold.decide(running, since, System.currentTimeMillis(), false) == UpdateHold.Move.INSTALL) { release(store, apk, running > 0 ? UpdateHold.Why.TIMEOUT : UpdateHold.Why.ENDED); return; }
        String line = line(store);
        if (!line.equals(store.updater.notice)) store.updater.notice(line);
    }
    /** '지금 설치': once asked, naming what stops; then the installer at once. */
    static void askNow(Activity activity, AppStore store) {
        File apk = held; if (apk == null) return;
        List<String> names = RunningWork.names(store);
        // Reading what runs may have let the hold go just now (the last job ended): the installer is open already.
        if (held != apk) return;
        if (names.isEmpty()) { release(store, apk, UpdateHold.Why.ENDED); return; }
        Ui.dialog(activity).setTitle("지금 설치할까요?").setMessage(UpdateHold.cuts(names))
            .setNegativeButton("끝나면 설치", null)
            .setPositiveButton("지금 설치", (d, w) -> { if (held == apk) release(store, apk, UpdateHold.Why.ASKED); })
            .show();
    }
    /**
     * MainActivity is in front again: an update the hold let go while it was away opens now, unless work started since
     * (then it is held again, a new wait). Posted after onResume, so this activity is the front one.
     */
    static void back(AppStore store) {
        File apk = go; UpdateHold.Why why = goWhy; Set<String> over = goOver;
        go = null; goWhy = UpdateHold.Why.NONE; goOver = Set.of();
        if (apk == null || !apk.isFile()) return;
        RunningWork.count(store);
        if (held != null) return;
        if (UpdateHold.stillGoes(over, RunningWork.NOW.keys())) {
            Activity front = store.updater.context() instanceof GyeotApp g ? g.resumed() : null;
            if (front instanceof MainActivity main && !main.isFinishing()) { main.openInstaller(apk); return; }
            go = apk; goWhy = why; goOver = over; return;
        }
        ready(store, apk);
    }
    /** An update the hold let go waits for MainActivity (it opens it in onResume). */
    static boolean letGo() { return go != null; }

    private static void release(AppStore store, File apk, UpdateHold.Why why) {
        held = null; since = 0;
        Context c = store.updater.context();
        Activity front = c instanceof GyeotApp g ? g.resumed() : null;
        if (front instanceof MainActivity main && !main.isFinishing()) { go = null; main.openInstaller(apk); return; }
        if (why == UpdateHold.Why.NONE) {
            // Never held (nothing ran): as before this wait existed, the notice says to come back and press it. Nothing comes
            // to the front by itself and no notification is posted.
            store.updater.notice("내려받고 확인했어요 · " + Brand.EURO + " 돌아와 ‘설치 화면 열기’를 눌러 주세요.");
            return;
        }
        go = apk; goWhy = why; goOver = why == UpdateHold.Why.ENDED ? Set.of() : RunningWork.NOW.keys();
        if (c instanceof GyeotApp g && g.activityVisible()) {
            try { c.startActivity(new Intent(c, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); return; }
            catch (RuntimeException refused) { /* told below */ }
        }
        store.updater.notice(UpdateHold.back(why));
        notifyReady(c, store, why);
    }
    /** The app is away: one notice; its tap opens the update page, which opens the installer (or holds it again). */
    private static void notifyReady(Context c, AppStore store, UpdateHold.Why why) {
        String text = UpdateHold.away(why); if (text == null) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        dev.jun.gyeot.core.UpdateCheck.Update update = store.updater.available;
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Notification n = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("업데이트를 설치할 수 있어요" + (update == null ? "" : " · " + update.version))
            .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, NOTICE, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
        try { nm.notify(NOTICE, n); } catch (RuntimeException refused) { /* notifications off: the update page says it */ }
    }
    /** Tests: no hold left from another test. */
    static void forget() { held = null; since = 0; go = null; goWhy = UpdateHold.Why.NONE; goOver = Set.of(); }
    /** Tests: the hold began this long ago. */
    static void heldFor(long ms) { if (held != null) since = System.currentTimeMillis() - ms; }
}
