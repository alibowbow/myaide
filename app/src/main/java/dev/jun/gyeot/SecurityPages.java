package dev.jun.gyeot;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import java.util.List;

/**
 * The system pages where the owner turns a power off (휴대폰 보안 · 좀비폰 점검, its notifications): an app's own switch where
 * Android has one (알림 접근, 다른 앱 위에 표시, 출처를 알 수 없는 앱 설치, 사용 정보 접근, 앱 정보), else the list it is in
 * (접근성, 기기 관리자 앱), with the words of the way there. No app can take another app's power away; these open the page in one tap.
 */
final class SecurityPages {
    private SecurityPages() {}
    static Intent appInfo(String id) { return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", id, null)); }
    static List<Intent> accessibility() { return List.of(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
    /** 기기 관리자 앱: Settings' own list where it is exported, else the security settings it is under. */
    static List<Intent> admins() {
        return List.of(new Intent().setComponent(new ComponentName("com.android.settings", "com.android.settings.Settings$DeviceAdminSettingsActivity")),
            new Intent(Settings.ACTION_SECURITY_SETTINGS));
    }
    /** That listener's own 알림 접근 switch (component "package/class"), else the list. */
    static List<Intent> listener(String component) {
        ComponentName name = component == null ? null : ComponentName.unflattenFromString(component);
        return name == null ? List.of(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            : List.of(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, name.flattenToString()),
                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }
    static List<Intent> overlay(String id) { return List.of(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", id, null)), new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
    static List<Intent> installs(String id) { return List.of(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", id, null)), new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)); }
    /** 사용 정보 접근 for this app (what reading each app's data use needs). */
    static List<Intent> usage(Context c) { return List.of(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null)), new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
    static Intent uninstall(String id) { return new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", id, null)); }
    /** Wi-Fi 점검's pages: the Wi-Fi list (a network's proxy, forgetting it), VPN, the user's certificates, Private DNS (under 연결). */
    static List<Intent> wifi() { return List.of(new Intent(Settings.ACTION_WIFI_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
    static List<Intent> vpn() { return List.of(new Intent(Settings.ACTION_VPN_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
    static List<Intent> certs() { return List.of(new Intent("com.android.settings.TRUSTED_CREDENTIALS_USER"), new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
    static List<Intent> dns() { return List.of(new Intent(Settings.ACTION_WIRELESS_SETTINGS), new Intent(Settings.ACTION_SETTINGS)); }
    /** The way there in words, for the pages that open a list rather than the app's own switch. */
    static String path(String kind) {
        return switch (kind) {
            case "접근성" -> "접근성 → 설치된 앱에서 그 앱을 끄세요.";
            case "기기 관리자" -> "보안 및 개인정보 보호 → 기타 보안 설정 → 기기 관리자 앱에서 그 앱을 끄세요.";
            case "알림 접근" -> "알림 접근에서 그 앱을 끄세요.";
            default -> "";
        };
    }
    /** The first of these this phone can open (an exported page that is there), or null. */
    static Intent best(Context c, List<Intent> choices) {
        PackageManager pm = c.getPackageManager();
        for (Intent intent : choices) {
            try {
                if (intent.getComponent() != null) {
                    ActivityInfo info = pm.getActivityInfo(intent.getComponent(), 0);
                    if (info.exported) return intent;
                } else if (intent.resolveActivity(pm) != null) return intent;
            } catch (PackageManager.NameNotFoundException | RuntimeException absent) { /* the next one */ }
        }
        return null;
    }
    /** Opens the first that opens; false when none did. */
    static boolean open(Context c, List<Intent> choices) {
        for (Intent intent : choices) {
            try { c.startActivity(intent); return true; } catch (RuntimeException absent) { /* the next one */ }
        }
        return false;
    }
}
