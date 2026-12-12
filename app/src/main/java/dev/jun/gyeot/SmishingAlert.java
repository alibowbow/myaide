package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.service.notification.StatusBarNotification;
import dev.jun.gyeot.core.Smishing;
import java.util.LinkedHashSet;

/**
 * 문자 사기 경고: a text or messenger message (as its notification shows it, through the 알림 접근 this app already has) that looks
 * like smishing gets a warning notification naming the app it came in and why, with one tap to 링크 검사. The words are read in
 * memory on the phone (core/Smishing) and dropped: nothing is kept, logged or sent. On by default; off in 휴대폰 보안.
 */
final class SmishingAlert {
    private SmishingAlert() {}
    static final String CHANNEL = "phone-security-sms";
    private static final int BASE = 34820;
    /** The messages already warned about (by notification and words), so an update of the same notification is not told again. */
    private static final LinkedHashSet<String> TOLD = new LinkedHashSet<>();

    /** For tests: nothing warned yet. */
    static void forget() { synchronized (TOLD) { TOLD.clear(); } }
    static boolean on(Context c) { return SecurityWatch.prefs(c).getBoolean("smishing", true); }
    static void set(Context c, boolean on) { SecurityWatch.prefs(c).edit().putBoolean("smishing", on).apply(); }

    /** Called with every notification posted (NoticeListener, off the main thread). */
    static void check(Context c, StatusBarNotification posted) {
        if (posted == null || c.getPackageName().equals(posted.getPackageName()) || !on(c)) return;
        Notification n = posted.getNotification();
        if (n == null || posted.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        String pkg = posted.getPackageName(), label = pkg;
        try { PackageManager pm = c.getPackageManager(); label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); } catch (Exception unnamed) { /* the id */ }
        if (!Smishing.watched(pkg, label)) return;
        String[] words = NoticeListener.actWords(posted, true);
        if (words == null) return;
        Smishing.Result result = Smishing.check(pkg, label, words[0], words[1]);
        if (!result.warn()) return;
        String key = posted.getKey() + "|" + words[1].hashCode();
        synchronized (TOLD) {
            if (!TOLD.add(key)) return;
            while (TOLD.size() > 100) TOLD.remove(TOLD.iterator().next());
        }
        post(c, label, key.hashCode(), result);
        // 오류 진단 보고서 learns only that a warning was given, in which app and of what kind: never the words or the link.
        try { ((GyeotApp) c.getApplicationContext()).store().phoneLog("● 문자 사기 경고: " + label + " · " + (result.kind().isEmpty() ? "링크" : result.kind()) + " · " + result.level().word); }
        catch (RuntimeException noStore) { /* the warning was given */ }
    }

    /** The warning: "<level> · <app>", why, the link's host, and 링크 검사 (or 대응 안내 when there is no link). */
    static void post(Context c, String app, int id, Smishing.Result r) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "문자 사기 경고", NotificationManager.IMPORTANCE_HIGH));
        String host = "";
        try { host = r.link().isEmpty() ? "" : java.net.URI.create(r.link()).getHost(); } catch (RuntimeException unreadable) { host = ""; }
        Intent look = new Intent(c, PhoneSecurityActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("warned", r.level().word + " · " + app + " · " + r.why());
        if (!r.link().isEmpty()) look.putExtra("linkToInspect", r.link()); else look.putExtra("page", "recovery");
        // One id for every smishing warning, each its own notification by its tag and its own tap by the intent's identifier (검토:
        // ids from a hash overlapped the zombie and Wi-Fi alerts', and a later warning could replace one of them or redirect its tap).
        int code = BASE;
        String tag = "sms:" + Integer.toHexString(id);
        look.setIdentifier(tag);
        PendingIntent open = PendingIntent.getActivity(c, code, look, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = r.why() + (host == null || host.isEmpty() ? "" : " · 링크: " + host);
        String more = String.join("\n", r.reasons()) + (r.link().isEmpty() ? "\n돈·신분증·인증번호를 보내기 전에 그 사람에게 직접 전화해 확인하세요."
            : "\n링크를 열지 말고 '링크 검사'로 먼저 확인하세요. 모르는 번호면 답하지 마세요.");
        Notification note = new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_lock)
            .setContentTitle(r.level().word + " · " + app).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text + "\n" + more))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_lock).setContentTitle("문자 사기 경고").build())
            .setContentIntent(open).setAutoCancel(true)
            .addAction(new Notification.Action.Builder(null, r.link().isEmpty() ? "대응 안내" : "링크 검사", open).build())
            .build();
        nm.notify(tag, code, note);
    }
}
