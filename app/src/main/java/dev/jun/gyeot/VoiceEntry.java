package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import dev.jun.gyeot.core.VoiceCallers;

/** Who started an entry that starts voice (VoiceCallers): the package Android recorded, never one the intent claims. */
final class VoiceEntry {
    private VoiceEntry() {}
    /**
     * The package that started activity, as Android recorded it. Activity.getReferrer() returns the intent's own EXTRA_REFERRER
     * when there is one, which any app can write; with those extras taken out it is the launching package Android checked.
     */
    static String caller(Activity activity, Intent intent) {
        for (Intent i : new Intent[]{intent, activity.getIntent()}) if (i != null) { i.removeExtra(Intent.EXTRA_REFERRER); i.removeExtra(Intent.EXTRA_REFERRER_NAME); }
        Uri referrer;
        try { referrer = activity.getReferrer(); } catch (RuntimeException unreadable) { return null; }
        return referrer != null && "android-app".equals(referrer.getScheme()) ? referrer.getHost() : null;
    }
    /** QuickVoiceActivity: the app, the home screen or the system started it. */
    static boolean quickVoiceAllowed(Activity activity) {
        String caller = caller(activity, activity.getIntent());
        return VoiceCallers.quickVoice(caller, activity.getPackageName(), home(activity), system(activity, caller));
    }
    /** MainActivity's START_VOICE: only from the app itself. */
    static boolean mainStartVoiceAllowed(Activity activity, Intent intent) {
        return VoiceCallers.mainStartVoice(caller(activity, intent), activity.getPackageName());
    }
    private static String home(Activity activity) {
        try {
            ResolveInfo home = activity.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            return home == null || home.activityInfo == null ? null : home.activityInfo.packageName;
        } catch (RuntimeException unknown) { return null; }
    }
    private static boolean system(Activity activity, String caller) {
        if (caller == null) return false;
        try {
            ApplicationInfo info = activity.getPackageManager().getApplicationInfo(caller, 0);
            return (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (Exception unknown) { return false; }
    }
}
