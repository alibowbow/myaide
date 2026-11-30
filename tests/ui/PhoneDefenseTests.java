package dev.jun.gyeot;

import android.app.AppOpsManager;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;
import java.util.Arrays;
import java.util.function.Predicate;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 휴대폰 보안 · 해킹·좀비폰 방어 on a phone and an unfolded Fold (준: "해킹 방어기능 좀비폰 공격 방어 데이터 탈취 방어"): the home
 * screen's 해킹·좀비폰 방어 rows, 좀비폰 점검 ranking a remote-control trojan first with the switches that turn it off in one
 * tap (a small menu at its row), 데이터 탈취 점검 asking for usage access in one tap, a smishing text warned with 링크 검사, and a
 * new accessibility service told at once, and Wi-Fi 점검 (준: "와이파이 통한 해킹 방어"): an open café Wi-Fi with a proxy and a
 * user certificate, a fake twin of the home Wi-Fi, each with its one-tap fix, and the warning told once when the phone joins.
 * Pictures in build/ui-verification (phone_defence_*.png).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneDefenseTests {
    static final String PHONE = "w411dp-h891dp-xxhdpi", FOLD = "w825dp-h960dp-360dpi";
    static final String TROJAN = "com.android.security.update", WATCH = "com.google.android.apps.wearables.maestro.companion", SPY = "com.example.flashlight";
    private GyeotApp app;

    @Before public void setUp() {
        app = (GyeotApp) RuntimeEnvironment.getApplication();
        SecurityWatch.prefs(app).edit().clear().commit();
        SmishingAlert.forget();
        WifiGuard.reader = null;
    }
    @org.junit.After public void tearDown() { WifiGuard.reader = null; }
    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View child = find(g.getChildAt(i), match); if (child != null) return child; }
        return null;
    }
    private static View word(View root, String label) { return find(root, v -> v instanceof TextView t && t.getText().toString().equals(label)); }
    private static View starting(View root, String label) { return find(root, v -> v instanceof TextView t && t.getText().toString().startsWith(label)); }
    private static View clickable(View v) { while (!v.isClickable() && v.getParent() instanceof View parent) v = parent; return v; }
    private static void tap(View root, String label) { View v = word(root, label); assertNotNull(label, v); assertTrue(label, clickable(v).performClick()); }
    private static void layout(View decor) {
        var metrics = decor.getResources().getDisplayMetrics();
        decor.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
    }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static View await(PhoneSecurityActivity a, Predicate<View> match, String what) throws Exception {
        for (int i = 0; i < 200; i++) {
            idle(); layout(a.getWindow().getDecorView());
            View found = find(a.getWindow().getDecorView(), match); if (found != null) return found;
            Thread.sleep(20);
        }
        fail("never shown: " + what); return null;
    }
    private static View awaitWord(PhoneSecurityActivity a, String label) throws Exception { return await(a, v -> v instanceof TextView t && t.getText().toString().equals(label), label); }

    private PackageInfo install(String id, String label, String installer, int uid, String... permissions) {
        PackageInfo p = new PackageInfo(); p.packageName = id; p.applicationInfo = new ApplicationInfo();
        p.applicationInfo.packageName = id; p.applicationInfo.nonLocalizedLabel = label; p.applicationInfo.uid = uid;
        p.requestedPermissions = permissions; p.requestedPermissionsFlags = new int[permissions.length];
        Arrays.fill(p.requestedPermissionsFlags, PackageInfo.REQUESTED_PERMISSION_GRANTED);
        p.firstInstallTime = p.lastUpdateTime = System.currentTimeMillis() - 2 * 86_400_000L;
        shadowOf(app.getPackageManager()).installPackage(p);
        if (installer != null) shadowOf(app.getPackageManager()).setInstallSourceInfo(id, installer, installer);
        return p;
    }
    /**
     * A remote-control trojan (from a file KakaoTalk handed over: accessibility, device admin, overlay, texts, calls, boot, no icon),
     * a store watch app reading notifications, and a sideloaded flashlight that reads contacts and the location all the time.
     */
    private void phoneWithATrojan() {
        install(TROJAN, "보안 업데이트", "com.kakao.talk", 10_123, "android.permission.READ_SMS", "android.permission.RECEIVE_SMS", "android.permission.SEND_SMS",
            "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.CALL_PHONE", "android.permission.READ_CALL_LOG", "android.permission.SYSTEM_ALERT_WINDOW");
        install(WATCH, "Pixel Buds", "com.android.vending", 10_124);
        install(SPY, "손전등", "com.android.chrome", 10_125, "android.permission.READ_CONTACTS", "android.permission.ACCESS_BACKGROUND_LOCATION", "android.permission.RECORD_AUDIO");
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, TROJAN + "/" + TROJAN + ".Svc");
        Settings.Secure.putString(app.getContentResolver(), "enabled_notification_listeners", WATCH + "/" + WATCH + ".Listener");
        shadowOf(app.getSystemService(DevicePolicyManager.class)).setActiveAdmin(new ComponentName(TROJAN, TROJAN + ".Admin"));
        shadowOf(app.getSystemService(AppOpsManager.class)).setMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, 10_123, TROJAN, AppOpsManager.MODE_ALLOWED);
    }

    private void home(String name, boolean fold) throws Exception {
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class).setup().get();
        View root = a.getWindow().getDecorView(); layout(root);
        View zombie = clickable(word(root, "좀비폰 점검")), data = clickable(word(root, "데이터 탈취 점검")), sms = clickable(word(root, "문자 사기 경고"));
        View wifi = clickable(word(root, "Wi-Fi 점검"));
        float dp = a.getResources().getDisplayMetrics().density;
        for (View row : new View[]{zombie, data, wifi, sms}) assertTrue("a list row, not a big card: " + row.getHeight() / dp, row.getHeight() <= 96 * dp);
        Switch toggle = (Switch) find(sms, v -> v instanceof Switch);
        assertNotNull("문자 사기 경고 has its switch", toggle);
        assertFalse("off until 알림 접근 is allowed", toggle.isChecked());
        assertNotNull("says what it needs", starting(root, "알림 접근(들퍼레 알림 비서)을 허용해야"));
        if (fold) {
            View apps = clickable(word(root, "앱 점검"));
            int[] left = new int[2], right = new int[2]; zombie.getLocationOnScreen(left); apps.getLocationOnScreen(right);
            assertTrue("two columns on the Fold: 해킹·좀비폰 방어 left, 앱 관리 right", left[0] < right[0] && Math.abs(left[1] - right[1]) < 40 * dp);
        }
        PopupMenuTests.shotScreen(a, name);
        // With 알림 접근 allowed it is on by default, and one tap turns it off.
        Settings.Secure.putString(app.getContentResolver(), "enabled_notification_listeners", app.getPackageName() + "/" + NoticeListener.class.getName());
        tap(root, "금융 피해 대응 안내"); a.onBackPressed(); layout(a.getWindow().getDecorView());
        sms = clickable(word(a.getWindow().getDecorView(), "문자 사기 경고"));
        assertTrue("on by default", ((Switch) find(sms, v -> v instanceof Switch)).isChecked());
        assertTrue(sms.performClick()); layout(a.getWindow().getDecorView());
        assertFalse("turned off", SmishingAlert.on(a));
        assertFalse(((Switch) find(clickable(word(a.getWindow().getDecorView(), "문자 사기 경고")), v -> v instanceof Switch)).isChecked());
    }
    @Test @Config(qualifiers = PHONE) public void homeOnAPhone() throws Exception { home("phone_defence_home_phone", false); }
    @Test @Config(qualifiers = FOLD) public void homeOnAFold() throws Exception { home("phone_defence_home_fold", true); }

    private void zombie(String name) throws Exception {
        phoneWithATrojan();
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class).setup().get();
        tap(a.getWindow().getDecorView(), "좀비폰 점검");
        awaitWord(a, "좀비폰 의심 앱 1개");
        View root = a.getWindow().getDecorView();
        View trojan = word(root, "보안 업데이트 · 의심");
        assertNotNull("the trojan, named a suspect", trojan);
        View watch = word(root, "Pixel Buds");
        assertNotNull("the store app reading notifications: to check, not a suspect", watch);
        int[] t = new int[2], w = new int[2]; trojan.getLocationOnScreen(t); watch.getLocationOnScreen(w);
        assertTrue("the suspect first", t[1] < w[1]);
        assertNotNull("why, in plain words", starting(root, "접근성 서비스가 켜져 있어 화면 내용을 읽고 대신 누를 수 있어요"));
        assertNotNull("where it came from", find(root, v -> v instanceof TextView tv && tv.getText().toString().contains("스토어 밖 · 카카오톡에서 받은 파일로 설치")));
        assertNull("not this app", word(root, "들퍼레"));
        PopupMenuTests.shotScreen(a, name);
        assertTrue(clickable(trojan).performClick()); idle();
        Dialog menu = ShadowDialog.getLatestDialog();
        assertTrue("a small menu at the row (Ui.Menu)", menu instanceof Ui.Sheet && menu.isShowing());
        PopupMenuTests.asThePhoneMeasures(a, menu);
        float dp = a.getResources().getDisplayMetrics().density;
        android.graphics.Rect at = PopupMenuTests.bounds(a, menu);
        assertTrue("about 300dp wide, not " + at.width() / dp, at.width() >= 260 * dp && at.width() <= 360 * dp);
        View card = menu.getWindow().getDecorView();
        for (String item : new String[]{"접근성 끄기", "기기 관리자 해제", "다른 앱 위에 표시 끄기", "앱 정보·권한", "인터넷 차단…", "앱 삭제 (관리자 해제 뒤)"}) {
            TextView row = (TextView) word(card, item); assertNotNull(item, row); assertEquals("one line: " + item, 1, row.getLineCount());
        }
        PopupMenuTests.shot(a, menu, name + "_menu");
        tap(card, "접근성 끄기"); idle();
        Intent opened = shadowOf(a).getNextStartedActivity();
        assertNotNull("one tap to the accessibility settings", opened);
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, opened.getAction());
    }
    /**
     * The voice-phishing takeover (검토): AnyDesk installed from Play yesterday with accessibility on is a suspect that names itself
     * a remote-control app, and its menu says what to do if a caller asked for it; a remote app used for a year is in its own
     * section, never under "직접 켠 기능이면 그대로".
     */
    @Test @Config(qualifiers = PHONE) public void aRemoteControlAppFromACall() throws Exception {
        PackageInfo any = install("com.anydesk.anydeskandroid", "AnyDesk", "com.android.vending", 10_130, "android.permission.SYSTEM_ALERT_WINDOW");
        any.firstInstallTime = any.lastUpdateTime = System.currentTimeMillis() - 86_400_000L;
        PackageInfo rust = install("com.carriez.flutter_hbb", "RustDesk", "com.android.vending", 10_131);
        rust.firstInstallTime = rust.lastUpdateTime = System.currentTimeMillis() - 400 * 86_400_000L;
        shadowOf(app.getPackageManager()).installPackage(any); shadowOf(app.getPackageManager()).installPackage(rust);
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "com.anydesk.anydeskandroid/com.anydesk.anydeskandroid.Svc");
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class).setup().get();
        tap(a.getWindow().getDecorView(), "좀비폰 점검");
        awaitWord(a, "좀비폰 의심 앱 1개");
        View root = a.getWindow().getDecorView();
        View anydesk = word(root, "AnyDesk · 의심");
        assertNotNull("AnyDesk installed yesterday: a suspect", anydesk);
        assertNotNull("named a remote-control app", find(root, v -> v instanceof TextView t && t.getText().toString().startsWith("원격 조종 앱이라 다른 사람이")));
        assertNotNull("RustDesk in its own section", word(root, "원격 조종 앱 · 전화로 설치하라고 했다면 사기"));
        assertNotNull(word(root, "RustDesk"));
        assertNull("no calm section for them", word(root, "확인 권장 · 직접 켠 기능이면 그대로"));
        PopupMenuTests.shotScreen(a, "phone_defence_zombie_remote_phone");
        assertTrue(clickable(anydesk).performClick()); idle();
        Dialog menu = ShadowDialog.getLatestDialog();
        assertTrue(menu instanceof Ui.Sheet && menu.isShowing());
        View card = menu.getWindow().getDecorView();
        assertNotNull("what to do after a caller's request", find(card, v -> v instanceof TextView t && t.getText().toString().contains("보이스피싱")));
        assertNotNull(word(card, "접근성 끄기"));
        PopupMenuTests.shot(a, menu, "phone_defence_zombie_remote_phone_menu");
    }
    @Test @Config(qualifiers = PHONE) public void zombieCheckOnAPhone() throws Exception { zombie("phone_defence_zombie_phone"); }
    @Test @Config(qualifiers = FOLD) public void zombieCheckOnAFold() throws Exception { zombie("phone_defence_zombie_fold"); }

    private void data(String name) throws Exception {
        phoneWithATrojan();
        // Usage access not given yet (Robolectric allows every app-op unless told).
        shadowOf(app.getSystemService(AppOpsManager.class)).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.getPackageName(), AppOpsManager.MODE_IGNORED);
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class).setup().get();
        tap(a.getWindow().getDecorView(), "데이터 탈취 점검");
        awaitWord(a, "사용 정보 접근 허용");
        View root = a.getWindow().getDecorView();
        assertNotNull("the sideloaded flashlight reading private data", word(root, "손전등"));
        assertNotNull("what it can read", find(root, v -> v instanceof TextView tv && tv.getText().toString().startsWith("연락처·항상 위치·마이크")));
        PopupMenuTests.shotScreen(a, name);
        tap(root, "사용 정보 접근 허용"); idle();
        Intent opened = shadowOf(a).getNextStartedActivity();
        assertNotNull("one tap to usage access", opened);
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, opened.getAction());
    }
    @Test @Config(qualifiers = PHONE) public void dataTheftOnAPhone() throws Exception { data("phone_defence_data_phone"); }
    @Test @Config(qualifiers = FOLD) public void dataTheftOnAFold() throws Exception { data("phone_defence_data_fold"); }

    private static StatusBarNotification posted(GyeotApp app, String pkg, int id, String title, String text) {
        Notification n = new Notification.Builder(app, "x").setSmallIcon(android.R.drawable.sym_def_app_icon).setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).build();
        return new StatusBarNotification(pkg, pkg, id, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis());
    }
    private Notification warning(String title) throws Exception {
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        for (int i = 0; i < 150; i++) {
            for (Notification n : shadowOf(nm).getAllNotifications())
                if (title.equals(String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE)))) return n;
            Thread.sleep(20);
        }
        return null;
    }
    private void smishing(String name) throws Exception {
        PackageInfo sms = install("com.samsung.android.messaging", "메시지", null, 10_200);
        NoticeListener listener = Robolectric.buildService(NoticeListener.class).create().get();
        listener.onNotificationPosted(posted(app, "com.kakao.talk", 7, "친구", "유튜브 이거 봐 https://youtu.be/abc"));
        listener.onNotificationPosted(posted(app, sms.packageName, 8, "010-1234-5678", "[Web발신] 고객님 택배가 주소지 불명으로 보관 중입니다. 주소 확인 바랍니다 han.gl/abc12"));
        Notification n = warning("사기 의심 · 메시지");
        assertNotNull("the smishing text warned, naming the app it came in", n);
        String text = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertTrue("why and the link's host: " + text, text.contains("택배") && text.contains("han.gl"));
        assertEquals("one tap: 링크 검사", "링크 검사", n.actions[0].title.toString());
        for (Notification other : shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications())
            assertFalse("a friend's YouTube link is not warned", String.valueOf(other.extras.getCharSequence(Notification.EXTRA_TITLE)).contains("카카오톡"));
        Intent open = shadowOf(n.contentIntent).getSavedIntent();
        assertEquals("https://han.gl/abc12", open.getStringExtra("linkToInspect"));
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class, open).setup().get();
        View root = a.getWindow().getDecorView(); layout(root);
        assertNotNull("the warning's reason above the field", find(root, v -> v instanceof TextView t && t.getText().toString().startsWith("사기 의심 · 메시지 · 택배 주소 확인")));
        assertNotNull("checked at once: a short link", word(root, "열기 전 확인 필요"));
        assertNotNull(find(root, v -> v instanceof TextView t && t.getText().toString().startsWith("단축 주소예요")));
        PopupMenuTests.shotScreen(a, name);
        // Turned off, nothing is read.
        SmishingAlert.set(app, false);
        listener.onNotificationPosted(posted(app, sms.packageName, 9, "010-9999-0000", "[국외발신] 우체국 택배 미배달 안내 주소 수정 http://epost-kr.top/x"));
        Thread.sleep(300);
        long warned = shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications().stream()
            .filter(x -> String.valueOf(x.extras.getCharSequence(Notification.EXTRA_TITLE)).startsWith("사기")).count();
        assertEquals("only the first warning", 1, warned);
    }
    @Test @Config(qualifiers = PHONE) public void smishingWarningOnAPhone() throws Exception { smishing("phone_defence_link_phone"); }
    @Test @Config(qualifiers = FOLD) public void smishingWarningOnAFold() throws Exception { smishing("phone_defence_link_fold"); }

    // ── Wi-Fi 점검 ──
    static dev.jun.gyeot.core.WifiRisk.Net cafe() {
        return new dev.jun.gyeot.core.WifiRisk.Net(true, "Free_Cafe_WiFi", "f4:f2:6d:00:00:01", dev.jun.gyeot.core.WifiRisk.OPEN, "10.0.0.5:8080",
            java.util.List.of("mitmproxy"), false, false, java.util.List.of(), 0, "", -1);
    }
    private void wifi(String name) throws Exception {
        WifiGuard.reader = c -> new WifiGuard.Reading(cafe(), 41);
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class).setup().get();
        tap(a.getWindow().getDecorView(), "Wi-Fi 점검");
        awaitWord(a, "확인할 것 4개");
        View root = a.getWindow().getDecorView();
        float dp = a.getResources().getDisplayMetrics().density;
        for (String row : new String[]{"암호 없는 공개 Wi-Fi · Free_Cafe_WiFi", "프록시가 설정돼 있어요 · 10.0.0.5:8080", "직접 설치한 인증서 1개 · mitmproxy", "개인 DNS가 쓰이지 않아요"}) {
            View line = word(root, row); assertNotNull(row, line);
            assertTrue("a compact row: " + row, clickable(line).getHeight() <= 72 * dp);
        }
        assertNotNull("what 퍼레 and the browser do there", find(root, v -> v instanceof TextView t && t.getText().toString().contains("퍼레·AI 브라우저는 비밀번호·인증번호를 대신 넣지 않고")));
        assertNotNull("says what an app cannot see", find(root, v -> v instanceof TextView t && t.getText().toString().startsWith("앱은 공유기 안")));
        View warn = clickable(word(root, "Wi-Fi 경고"));
        assertTrue("the warning switch, on by default", ((Switch) find(warn, v -> v instanceof Switch)).isChecked());
        PopupMenuTests.shotScreen(a, name);
        // One tap: the hostname copied and the 연결 settings opened.
        tap(root, "개인 DNS가 쓰이지 않아요"); idle();
        Intent opened = shadowOf(a).getNextStartedActivity();
        assertNotNull("one tap to the settings", opened);
        assertEquals(Settings.ACTION_WIRELESS_SETTINGS, opened.getAction());
        assertEquals("dns.google", app.getSystemService(android.content.ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
        tap(a.getWindow().getDecorView(), "직접 설치한 인증서 1개 · mitmproxy"); idle();
        assertEquals("com.android.settings.TRUSTED_CREDENTIALS_USER", shadowOf(a).getNextStartedActivity().getAction());
        // Seen on the page: not told again as a notification.
        WifiGuard.tell(app, dev.jun.gyeot.core.WifiRisk.notice(cafe(), dev.jun.gyeot.core.WifiRisk.Seen.NONE, 41));
        assertNull(warning("공개 Wi-Fi 주의 · Free_Cafe_WiFi"));
        // Turned off from the page.
        assertTrue(warn.performClick()); idle();
        assertFalse(WifiGuard.on(app));
    }
    @Test @Config(qualifiers = PHONE) public void wifiCheckOnAPhone() throws Exception { wifi("phone_defence_wifi_phone"); }
    @Test @Config(qualifiers = FOLD) public void wifiCheckOnAFold() throws Exception { wifi("phone_defence_wifi_fold"); }

    /** The home Wi-Fi joined with WPA2 before, now the same name open on another router: 가짜 Wi-Fi 의심, first and in red. */
    @Test @Config(qualifiers = PHONE) public void aFakeTwinOfTheHomeWifi() throws Exception {
        var home = new dev.jun.gyeot.core.WifiRisk.Net(true, "우리집", "88:36:6c:11:22:33", dev.jun.gyeot.core.WifiRisk.PSK, "", java.util.List.of(), false, false, java.util.List.of(), 1, "dns.google", -1);
        for (long handle = 1; handle <= 3; handle++) WifiGuard.observe(app, home, handle);
        assertFalse("the name is kept as a hash", SecurityWatch.prefs(app).getString("wifiSeen", "").contains("우리집"));
        var twin = new dev.jun.gyeot.core.WifiRisk.Net(true, "우리집", "aa:bb:cc:dd:ee:01", dev.jun.gyeot.core.WifiRisk.OPEN, "", java.util.List.of(), false, false, java.util.List.of(), 1, "dns.google", -1);
        WifiGuard.reader = c -> new WifiGuard.Reading(twin, 9);
        PhoneSecurityActivity a = Robolectric.buildActivity(PhoneSecurityActivity.class, new Intent().putExtra("page", "wifi")).setup().get();
        awaitWord(a, "가짜 Wi-Fi 의심");
        View root = a.getWindow().getDecorView();
        TextView first = (TextView) word(root, "같은 이름의 가짜 Wi-Fi 의심 · 우리집");
        assertNotNull(first);
        assertEquals("in red", Ui.ERROR, first.getCurrentTextColor());
        assertNotNull("why", find(root, v -> v instanceof TextView t && t.getText().toString().startsWith("전에 이 이름은 암호가 있는 Wi-Fi(WPA2)였는데 지금은 암호 없이 연결됐어요")));
        PopupMenuTests.shotScreen(a, "phone_defence_wifi_twin_phone");
        // Looking again in the same connection still compares with before it (counted once).
        assertEquals(3, WifiGuard.observe(app, twin, 9).times());
    }

    /** Joining an open Wi-Fi (as Android tells the watcher) is told once, with the one tap; the same network again is not. */
    @Test public void joiningAnOpenWifiIsToldOnce() throws Exception {
        android.net.wifi.WifiInfo info = new android.net.wifi.WifiInfo.Builder().setSsid("Free_Cafe_WiFi".getBytes(java.nio.charset.StandardCharsets.UTF_8))
            .setBssid("f4:f2:6d:00:00:01").build();
        android.net.wifi.WifiInfo.class.getMethod("setCurrentSecurityType", int.class).invoke(info, dev.jun.gyeot.core.WifiRisk.OPEN);
        android.net.Network network = org.robolectric.shadows.ShadowNetwork.newInstance(77);
        WifiGuard.joined(app, network, info);
        Notification n = warning("공개 Wi-Fi 주의 · Free_Cafe_WiFi");
        assertNotNull("told when the phone joins", n);
        assertTrue(String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT)).contains("모바일 데이터"));
        assertEquals("one tap", "개인 DNS 켜기", n.actions[0].title.toString());
        assertEquals("dns", shadowOf(n.actions[0].actionIntent).getSavedIntent().getStringExtra("fix"));
        WifiGuard.joined(app, network, info);
        WifiGuard.joined(app, org.robolectric.shadows.ShadowNetwork.newInstance(78), info);
        long told = shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications().stream()
            .filter(x -> String.valueOf(x.extras.getCharSequence(Notification.EXTRA_TITLE)).startsWith("공개 Wi-Fi")).count();
        assertEquals("once per network", 1, told);
        // Off: nothing is told.
        WifiGuard.set(app, false);
        android.net.wifi.WifiInfo other = new android.net.wifi.WifiInfo.Builder().setSsid("Other_Free".getBytes(java.nio.charset.StandardCharsets.UTF_8)).build();
        android.net.wifi.WifiInfo.class.getMethod("setCurrentSecurityType", int.class).invoke(other, dev.jun.gyeot.core.WifiRisk.OPEN);
        WifiGuard.joined(app, org.robolectric.shadows.ShadowNetwork.newInstance(79), other);
        assertNull(warning("공개 Wi-Fi 주의 · Other_Free"));
    }

    /**
     * A zombie alert, a Wi-Fi warning and a smishing warning at once each keep their own notification and their own tap (검토: they
     * shared ids and request codes, so a café Wi-Fi warning could replace the trojan's alert or send its tap to the wrong page).
     * The inputs are picked to land on the same number under the old scheme.
     */
    @Test public void threeKindsOfWarningKeepTheirOwn() throws Exception {
        String pkg = null;
        for (int i = 0; pkg == null; i++) if ((("com.trojan.app" + i).hashCode() & 0xff) == 20) pkg = "com.trojan.app" + i;   // 34830 + 20
        String key = null;
        for (int i = 0; key == null; i++) if ((("wifi-key-" + i).hashCode() & 0x3f) == 0) key = "wifi-key-" + i;               // 34850 + 0
        var trojan = new dev.jun.gyeot.core.PhoneRisk.App(pkg, "보안 업데이트", false, "com.kakao.talk", true, true, false, false, java.util.Set.of(), false, true, false, false, 0, 0);
        SecurityWatch.notifyUrgent(app, java.util.List.of(dev.jun.gyeot.core.ZombieCheck.alert(trojan, java.util.List.of("접근성"), false)));
        WifiGuard.tell(app, new dev.jun.gyeot.core.WifiRisk.Notice(key, "공개 Wi-Fi 주의 · Cafe", "암호화 안 된 연결", "dns", "개인 DNS 켜기"));
        SmishingAlert.post(app, "메시지", 30, dev.jun.gyeot.core.Smishing.check("com.samsung.android.messaging", "메시지", "",
            "[Web발신] 고객님 택배가 주소지 불명으로 보관 중입니다. 주소 확인 바랍니다 han.gl/abc12"));                                   // 34820 + 30
        Notification zombie = warning("좀비폰 의심 · 보안 업데이트에 접근성 권한"), wifi = warning("공개 Wi-Fi 주의 · Cafe"), sms = warning("사기 의심 · 메시지");
        assertNotNull("the trojan's alert is still there", zombie);
        assertNotNull("the Wi-Fi warning is there", wifi);
        assertNotNull("the smishing warning is there", sms);
        assertEquals("each tap opens its own page: zombie", "zombie", shadowOf(zombie.contentIntent).getSavedIntent().getStringExtra("page"));
        assertEquals("each tap opens its own page: wifi", "wifi", shadowOf(wifi.contentIntent).getSavedIntent().getStringExtra("page"));
        assertEquals("each tap opens its own page: the link", "https://han.gl/abc12", shadowOf(sms.contentIntent).getSavedIntent().getStringExtra("linkToInspect"));
        // Two apps' alerts of one kind do not replace each other either.
        var other = new dev.jun.gyeot.core.PhoneRisk.App("com.other.reader", "알림 읽기", false, "com.android.chrome", true, false, false, true, java.util.Set.of(), false, true, false, false, 0, 0);
        SecurityWatch.notifyUrgent(app, java.util.List.of(dev.jun.gyeot.core.ZombieCheck.alert(other, java.util.List.of("알림 접근"), false)));
        assertNotNull("the first app's alert stays", warning("좀비폰 의심 · 보안 업데이트에 접근성 권한"));
        assertNotNull(warning("좀비폰 의심 · 알림 읽기에 알림 접근 권한"));
    }

    /** A new accessibility service from outside a store is told at once, with the switch that turns it off; a store app's is named calmly. */
    @Test public void aNewAccessibilityServiceIsToldAtOnce() throws Exception {
        SecurityWatch.prefs(app).edit().putBoolean("watch", true).commit();
        install(TROJAN, "보안 업데이트", "com.kakao.talk", 10_123, "android.permission.READ_SMS");
        assertTrue("the first scan keeps a baseline", SecurityWatch.refresh(app, () -> false).urgent().isEmpty());
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, TROJAN + "/" + TROJAN + ".Svc");
        var scan = SecurityWatch.refresh(app, () -> false);
        assertEquals(1, scan.urgent().size());
        var alert = scan.urgent().get(0);
        assertEquals("접근성", alert.kind());
        shadowOf(app.getPackageManager()).addResolveInfoForIntent(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), new android.content.pm.ResolveInfo() {{
            activityInfo = new android.content.pm.ActivityInfo(); activityInfo.packageName = "com.android.settings"; activityInfo.name = "Accessibility";
            activityInfo.applicationInfo = new ApplicationInfo(); activityInfo.applicationInfo.packageName = "com.android.settings"; activityInfo.exported = true; }});
        SecurityWatch.notifyUrgent(app, scan.urgent());
        Notification n = warning("좀비폰 의심 · 보안 업데이트에 접근성 권한");
        assertNotNull("told at once", n);
        assertEquals("one tap to turn it off", "접근성 끄기", n.actions[0].title.toString());
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(n.actions[0].actionIntent).getSavedIntent().getAction());
        assertTrue(String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT)).contains("카카오톡"));
        // The scan after the baseline learned to see apps with no icon adds them without news.
        assertTrue(SecurityWatch.refresh(app, () -> false).urgent().isEmpty());
    }
}
