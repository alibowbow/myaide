package dev.jun.gyeot;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import dev.jun.gyeot.core.UpdateHold;
import java.io.File;
import java.util.List;

/**
 * The app's own updater waits for running work before Android's installer opens (준: "업데이트 중에 작업이 중단되지 않도록
 * 해줘"). A verified update is ready: with nothing running (RunningWork) the installer opens as before; with work running it
 * is held, and the update page, the banner and the updater's notice say "작업 2개가 끝나면 업데이트할게요" with a small
 * '지금 설치' (one Ui.dialog naming what stops). The hold ends by itself when the last job ends or after UpdateHold.LIMIT_MS;
 * then the installer opens in front, or, with the app away, one notice opens it (Android's installer asks either way:
 * nothing installs silently). Main thread. The hold lives with the process: if it dies, the work died with it, and the next
 * check offers the update again.
 */
final class UpdateWait {
    private UpdateWait() {}
    /** The verified update held while work runs, and since when. */
    private static File held; private static long since;
    /** The update the hold let go, to open when MainActivity is in front next. */
    private static File go;
    static final int NOTICE = 0x6170;

    /** The update is verified and ready: the installer now, or held while work runs. */
    static void ready(AppStore store, File apk) {
        if (apk == null) return;
        int running = RunningWork.count(store);
        UpdateHold.Move move = UpdateHold.decide(running, held == apk ? since : 0, System.currentTimeMillis(), false);
        if (move == UpdateHold.Move.INSTALL) { release(store, apk); return; }
        if (held != apk) since = System.currentTimeMillis();
        held = apk;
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
        if (UpdateHold.decide(RunningWork.NOW.count(), since, System.currentTimeMillis(), false) == UpdateHold.Move.INSTALL) { release(store, apk); return; }
        String line = line(store);
        if (!line.equals(store.updater.notice)) store.updater.notice(line);
    }
    /** '지금 설치': once asked, naming what stops; then the installer at once. */
    static void askNow(Activity activity, AppStore store) {
        File apk = held; if (apk == null) return;
        List<String> names = RunningWork.names(store);
        if (names.isEmpty()) { release(store, apk); return; }
        Ui.dialog(activity).setTitle("지금 설치할까요?").setMessage(UpdateHold.cuts(names))
            .setNegativeButton("끝나면 설치", null)
            .setPositiveButton("지금 설치", (d, w) -> { if (held == apk) release(store, apk); })
            .show();
    }
    /** MainActivity is in front: an update the hold let go while it was away opens now. */
    static File takeGo() { File apk = go; go = null; return apk != null && apk.isFile() ? apk : null; }
    /** An update the hold let go waits for MainActivity (it opens it in onResume). */
    static boolean letGo() { return go != null; }

    private static void release(AppStore store, File apk) {
        held = null; since = 0;
        Context c = store.updater.context();
        Activity front = c instanceof GyeotApp g ? g.resumed() : null;
        if (front instanceof MainActivity main && !main.isFinishing()) { go = null; main.openInstaller(apk); return; }
        go = apk;
        if (c instanceof GyeotApp g && g.activityVisible()) {
            try { c.startActivity(new Intent(c, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); return; }
            catch (RuntimeException refused) { /* told below */ }
        }
        store.updater.notice("작업이 끝났어요 · 돌아오면 설치 화면을 열어요.");
        notifyReady(c, store);
    }
    /** The app is away: one notice; its tap opens the update page, which opens the installer (or checks again). */
    private static void notifyReady(Context c, AppStore store) {
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        dev.jun.gyeot.core.UpdateCheck.Update update = store.updater.available;
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update").putExtra(MainActivity.UPDATE_NOW, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Notification n = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("업데이트를 설치할 수 있어요" + (update == null ? "" : " · " + update.version))
            .setContentText("하던 작업이 끝났어요. 눌러서 설치 화면을 열어요.").setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, NOTICE, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
        try { nm.notify(NOTICE, n); } catch (RuntimeException refused) { /* notifications off: the update page says it */ }
    }
    /** Tests: no hold left from another test. */
    static void forget() { held = null; since = 0; go = null; }
    /** Tests: the hold began this long ago. */
    static void heldFor(long ms) { if (held != null) since = System.currentTimeMillis() - ms; }
}
