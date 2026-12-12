package dev.jun.gyeot;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.DeviceActions;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/**
 * Fires a DeviceActions description. The torch and media commands need no activity and run at once. An
 * activity starts only where Android allows it from the background: from a visible app window, from the bound accessibility
 * service, or with a visible overlay; otherwise a tap-to-open notification carries the same intent. Never from AssistantService.
 * AppNavigator starts this app's own screens through the same routes and notification.
 */
final class DeviceActionRunner {
    static final String CHANNEL = "results";
    /** Tap-to-open notifications use ids NOTIFICATION to NOTIFICATION + SLOTS - 1, clear of the app's other ids (10 to 3823). */
    static final int NOTIFICATION = 4110, SLOTS = 32;
    private static int nextSlot;
    private DeviceActionRunner() {}

    /** overlayVisible: this app's floating bubble is on screen now. */
    static JSONObject run(Context context, DeviceActions.Action action, boolean overlayVisible) {
        if (SecurityWatch.paused(context)) return dev.jun.gyeot.core.Jsons.obj("ok",false,"error",SecurityWatch.PAUSE_MESSAGE);
        if (DeviceActions.TORCH.equals(action.tool)) return torch(context, action);
        if (DeviceActions.ROTATION.equals(action.tool)) return rotation(context, action, overlayVisible);
        if (DeviceActions.QUICK.equals(action.tool)) return quick(context, action, overlayVisible, "");
        if (DeviceActions.MEDIA.equals(action.tool)) return media(context, action);
        PackageManager packages = context.getPackageManager();
        DeviceActions.Launch chosen = null; Intent intent = null;
        for (DeviceActions.Launch launch : action.launches) {
            Intent candidate = intent(launch);
            if (!pin(packages, candidate)) continue;
            chosen = launch; intent = candidate; break;
        }
        if (chosen == null) return DeviceActions.noApp(action);
        // An alarm or timer goes to the clock app only after a heard yes; until then the result is the read-back question.
        if (action.needsConfirmation()) return DeviceActions.ask(action);
        String route;
        try { route = start(context, intent, overlayVisible); }
        catch (ActivityNotFoundException gone) { return DeviceActions.noApp(action); }
        // 하루 기록: a route, a place or a map search that opened (퍼레's and the voice assistant's alike).
        if (started(route) && DeviceActions.NAVIGATE.equals(action.tool)) { DayLogs.navigated(action, chosen); pressStart(context, chosen); }
        return started(route) ? DeviceActions.result(action, chosen, route) : notify(context, action, chosen, route);
    }
    /**
     * Starts an activity the way Android allows from the background right now (DeviceActions.route): from a visible window of
     * this app, from the bound accessibility service, or with the overlay permission (from Android 15 only while the bubble is
     * visible). Returns the route; "locked" and "notification" mean it did not start, and the caller posts its tap-to-open
     * notification instead. System intents and this app's own screens (AppNavigator) start only here.
     */
    static String start(Context context, Intent intent, boolean overlayVisible) {
        String route = route(context, overlayVisible);
        try {
            if ("accessibility".equals(route) && PhoneService.launch(intent)) return route;
            if ("app".equals(route) || "overlay".equals(route)) {
                context.getApplicationContext().startActivity(intent);
                return route;
            }
        } catch (ActivityNotFoundException gone) { throw gone; }
        catch (RuntimeException refused) { /* Android refused the start: the notification still reaches the user. */ }
        return "locked".equals(route) ? route : "notification";
    }
    static boolean started(String route) { return "app".equals(route) || "accessibility".equals(route) || "overlay".equals(route); }
    /**
     * The way start() would take now, without starting anything: "locked" or "notification" when Android lets no start
     * through (퍼레's play says so at once, before its work goes to another thread).
     */
    static String route(Context context, boolean overlayVisible) {
        GyeotApp app = context.getApplicationContext() instanceof GyeotApp own ? own : null;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return DeviceActions.route(keyguard != null && keyguard.isKeyguardLocked(), app != null && (app.store().appVisible || app.activityVisible()),
            PhoneService.connected(), Settings.canDrawOverlays(context), overlayVisible, Build.VERSION.SDK_INT);
    }

    /** The intent a launch describes. Only the fixed actions, URIs and extras DeviceActions builds; never parsed from text. */
    static Intent intent(DeviceActions.Launch launch) {
        Intent intent = new Intent(launch.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!launch.data.isEmpty()) intent.setData(Uri.parse(launch.data));
        for (Map.Entry<String, Object> extra : launch.extras.entrySet()) {
            Object value = extra.getValue();
            if (value instanceof Integer number) intent.putExtra(extra.getKey(), number.intValue());
            else if (value instanceof Boolean flag) intent.putExtra(extra.getKey(), flag.booleanValue());
            else if (value instanceof String text) intent.putExtra(extra.getKey(), text);
            else if (value instanceof List<?> list) {
                ArrayList<Integer> numbers = new ArrayList<>();
                for (Object item : list) numbers.add((Integer) item);
                intent.putIntegerArrayListExtra(extra.getKey(), numbers);
            }
        }
        return intent;
    }
    /**
     * Whether an app handles the intent. The handling app is pinned, so the start and a notification go only to it; when several
     * apps handle it and none is the default, it stays open for Android's chooser.
     */
    static boolean pin(PackageManager packages, Intent intent) {
        List<ResolveInfo> handlers = packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (handlers.isEmpty()) return false;
        ResolveInfo preferred = packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        String chosen = handlers.size() == 1 && handlers.get(0).activityInfo != null ? handlers.get(0).activityInfo.packageName : null;
        if (preferred != null && preferred.activityInfo != null)
            for (ResolveInfo handler : handlers)
                if (handler.activityInfo != null && handler.activityInfo.packageName.equals(preferred.activityInfo.packageName)) chosen = handler.activityInfo.packageName;
        if (chosen != null) intent.setPackage(chosen);
        return true;
    }
    private static JSONObject notify(Context context, DeviceActions.Action action, DeviceActions.Launch launch, String route) {
        DeviceActions.Launch shown = launch.forTap();
        Intent tap = intent(shown);
        pin(context.getPackageManager(), tap);
        return post(context, tap, DeviceActions.notificationText(action, shown)) ? DeviceActions.notified(action, shown, route) : DeviceActions.blocked(action);
    }
    /** A tap-to-open notification on the 작업 결과 channel for an intent that could not start now; false when notifications are off. */
    static boolean post(Context context, Intent tap, String text) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (notifications == null || !notifications.areNotificationsEnabled()) return false;
        if (notifications.getNotificationChannel(CHANNEL) == null) notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        // A tap is the user's own action, which Android lets open the screen. Its own id and request code keep it and its
        // extras apart from another fallback that the user has not tapped yet.
        int id = slot(notifications);
        PendingIntent open = PendingIntent.getActivity(context, id, tap, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(Brand.NAME).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).build();
        try { notifications.notify(id, notification); }
        catch (SecurityException off) { return false; }
        return true;
    }
    /** The next tap-to-open id that no shown notification holds; when all are shown, the next one in turn is reused. */
    static int slot(NotificationManager notifications) {
        Set<Integer> shown = new HashSet<>();
        for (StatusBarNotification active : notifications.getActiveNotifications()) shown.add(active.getId());
        int id = NOTIFICATION + nextSlot;
        for (int i = 1; i <= SLOTS && shown.contains(id); i++) id = NOTIFICATION + (nextSlot + i) % SLOTS;
        nextSlot = (id - NOTIFICATION + 1) % SLOTS;
        return id;
    }
    /** The back camera's flash; turning it on needs no permission. */
    /**
     * 화면 방향: auto-rotate off with the screen held portrait (rotation 0) or landscape (90), or auto-rotate on again. It needs
     * ‘시스템 설정 변경’ for this app; without it that screen opens and the result says so. The current way the screen faces
     * decides a toggle.
     */
    private static JSONObject rotation(Context context, DeviceActions.Action action, boolean overlayVisible) {
        if (!android.provider.Settings.System.canWrite(context)) {
            Intent allow = new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + context.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { start(context, allow, overlayVisible); } catch (RuntimeException ignored) { /* Said below. */ }
            return DeviceActions.failed(action, "화면 방향을 바꾸려면 ‘시스템 설정 변경’을 허용해야 해요. 허용 화면을 열었으니 들퍼레를 켜 주고 다시 말해 주세요.");
        }
        android.content.ContentResolver settings = context.getContentResolver();
        try {
            String mode = action.readback;
            if ("auto".equals(mode)) {
                android.provider.Settings.System.putInt(settings, android.provider.Settings.System.ACCELEROMETER_ROTATION, 1);
                return DeviceActions.result(action, null, "direct");
            }
            if ("toggle".equals(mode)) {
                android.view.Display display = context.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
                int now = display == null ? android.view.Surface.ROTATION_0 : display.getRotation();
                mode = now == android.view.Surface.ROTATION_0 || now == android.view.Surface.ROTATION_180 ? "landscape" : "portrait";
            }
            android.provider.Settings.System.putInt(settings, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0);
            android.provider.Settings.System.putInt(settings, android.provider.Settings.System.USER_ROTATION, "landscape".equals(mode) ? android.view.Surface.ROTATION_90 : android.view.Surface.ROTATION_0);
            return DeviceActions.result(DeviceActions.rotation(mode), null, "direct");
        } catch (RuntimeException refused) { return DeviceActions.failed(action, "화면 방향을 바꾸지 못했어요."); }
    }
    /** Whether this opened Naver Map on a screen with its 안내 시작 (navigation, or a route by car, on foot or by bicycle). */
    static boolean naverStart(DeviceActions.Launch launch) {
        return launch != null && "네이버 지도".equals(launch.app) && ("navigation".equals(launch.outcome) || "route".equals(launch.outcome) && !launch.data.startsWith("nmap://route/public"));
    }
    /**
     * Naver Map's 안내시작 pressed as soon as it shows (준: "길안내 요청시 안내시작을 바로 안 눌러줘", "안내시작을 바로 안 눌러"), for
     * every way a route is opened (퍼레, the voice assistant, …), while 길안내 설정's "안내 시작 버튼 대신 누르기" is on and 들퍼레 폰
     * 조작 is switched on in accessibility. Pressed or not, the phone log says so (and what the map showed instead).
     */
    static void pressStart(Context context, DeviceActions.Launch launch) {
        if (!naverStart(launch) || !(context.getApplicationContext() instanceof GyeotApp app)) return;
        AppStore store = app.store();
        if (!store.pressNavigationStart()) return;
        if (!PhoneService.connected()) { store.phoneLog("  · 네이버 지도 ‘안내 시작’ 못 누름: 접근성의 ‘" + Brand.NAME + " 폰 조작’이 꺼져 있어요"); return; }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> PhoneService.pressWhenShown("com.nhn.android.nmap", PhoneService.NAVER_START, 30_000,
            label -> store.phoneLog("  · 네이버 지도 ‘" + label + "’ 눌렀어요"),
            why -> store.phoneLog("  · 네이버 지도 ‘안내 시작’ 못 누름: " + why)));
    }
    /**
     * Naver Map opened on its search for a place with no coordinates (no 지역 검색 key, the geocoder had no place of that name):
     * its place picked as a finger would (PhoneService.pressPlace: the row once, then 도착), then 안내시작 as for any route.
     * Only with 안내 시작 누르기 on and 폰 조작 connected; each step and a miss with the words seen go to the phone log.
     */
    static void arriveThenStart(Context context, String destination) {
        if (!(context.getApplicationContext() instanceof GyeotApp app)) return;
        AppStore store = app.store();
        if (!store.pressNavigationStart()) return;
        if (!PhoneService.connected()) { store.phoneLog("  · 네이버 지도 검색에서 ‘도착’ 못 누름: 접근성의 ‘" + Brand.NAME + " 폰 조작’이 꺼져 있어요"); return; }
        String core = dev.jun.gyeot.core.NaverPlaces.core(destination);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> PhoneService.pressPlace("com.nhn.android.nmap", core, destination, 15_000,
            label -> {
                store.phoneLog("  · 네이버 지도 검색에서 ‘" + core + "’의 ‘" + label + "’ 눌렀어요");
                PhoneService.pressWhenShown("com.nhn.android.nmap", PhoneService.NAVER_START, 30_000,
                    pressed -> store.phoneLog("  · 네이버 지도 ‘" + pressed + "’ 눌렀어요"),
                    why -> store.phoneLog("  · 네이버 지도 ‘안내 시작’ 못 누름: " + why));
            },
            why -> store.phoneLog("  · 네이버 지도 검색에서 고르지 못함: " + why)));
    }
    /** How long a caller off the main thread waits for a quick setting's checked result (QuickSwitch always ends well before). */
    static final long QUICK_WAIT_MS = 30_000;
    /**
     * A quick setting switched (준: "휴대폰 절전모드로 전환 같은거 수행을 못해", "다크모드 절전모드 이런 것 가능하게", "휴대폰 다크모드로
     * 바꾸는게 안돼"; 퍼레 and the voice assistant alike), answered with the checked result: off the main thread it waits for it
     * (the brains' threads), on the main thread it is started and said as being done. Before, "켤게요" came back at once,
     * ok, and a tile not found was only a toast. who names the asker in the phone log ("퍼레 · ").
     */
    static JSONObject quick(Context context, DeviceActions.Action action, boolean overlayVisible, String who) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { quick(context, action, overlayVisible, who, result -> {}); return DeviceActions.quickStarted(action); }
        java.util.concurrent.CompletableFuture<JSONObject> result = new java.util.concurrent.CompletableFuture<>();
        quick(context, action, overlayVisible, who, result::complete);
        try { return result.get(QUICK_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException slow) { return DeviceActions.quickStarted(action); }
        catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return DeviceActions.quickStarted(action); }
    }
    /**
     * The same, answered once on the main thread (the voice assistant answers its call then, as with media): from the phone's
     * quick panel with 들퍼레 폰 조작 (PhoneService.quickToggle → QuickSwitch; dark mode with no tile from 디스플레이 settings);
     * without it, its settings screen opened and the way to have it done said. Another toggle the panel could not switch
     * opens its settings screen too. The phone log says what came of it.
     */
    static void quick(Context context, DeviceActions.Action action, boolean overlayVisible, String who, java.util.function.Consumer<JSONObject> answer) {
        dev.jun.gyeot.core.QuickToggles.Toggle toggle = DeviceActions.toggle(action);
        Boolean on = DeviceActions.wantedOn(action);
        AppStore store = context.getApplicationContext() instanceof GyeotApp app ? app.store() : null;
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.post(() -> {
            if (!PhoneService.connected()) {
                boolean opened = openPanel(context, toggle, overlayVisible);
                // Off in accessibility, or on there while Android has not connected it (after an update): which, in plain words.
                String why = PhoneService.diagnosis(context, true);
                if (why.isEmpty()) why = "접근성의 ‘" + Brand.NAME + " 폰 조작’이 연결되어 있지 않아요.";
                dev.jun.gyeot.core.QuickToggles.Done off = dev.jun.gyeot.core.QuickToggles.Done.failed(why + (opened ? " " + ("dark".equals(toggle.id()) ? "디스플레이" : toggle.name()) + " 설정 화면은 열어 뒀어요." : ""), "", dev.jun.gyeot.core.QuickToggles.FIX_ACCESSIBILITY);
                if (store != null) store.phoneLog("  · " + who + toggle.name() + " 못 바꿈: " + why);
                answer.accept(DeviceActions.quickResult(action, off));
                return;
            }
            PhoneService.quickToggle(toggle, on, d -> {
                dev.jun.gyeot.core.QuickToggles.Done told = d;
                // The panel could not switch it and it has no screen of its own to pick in here: its settings screen, for the user.
                if (!d.ok() && !"dark".equals(toggle.id()) && d.fix().isEmpty() && openPanel(context, toggle, overlayVisible))
                    told = new dev.jun.gyeot.core.QuickToggles.Done(false, d.state(), d.route(), d.why() + ". " + toggle.name() + " 설정 화면은 열어 뒀어요", d.seen(), d.fix());
                if (store != null) store.phoneLog("  · " + who + (told.ok() ? dev.jun.gyeot.core.QuickToggles.said(toggle, on, told, false) : toggle.name() + " 못 바꿈: " + told.why()));
                answer.accept(DeviceActions.quickResult(action, told));
            });
        });
    }
    /** The toggle's own settings screen opened for the user (DeviceActions.panelFor); whether it opened (a tap-to-open notification is not). */
    private static boolean openPanel(Context context, dev.jun.gyeot.core.QuickToggles.Toggle toggle, boolean overlayVisible) {
        try {
            JSONObject r = run(context, DeviceActions.parse(DeviceActions.SETTINGS, dev.jun.gyeot.core.Jsons.obj("panel", DeviceActions.panelFor(toggle)), "", java.time.ZonedDateTime.now()), overlayVisible);
            return r.optBoolean("ok") && started(r.optString("route"));
        } catch (RuntimeException none) { return false; }
    }
    private static JSONObject torch(Context context, DeviceActions.Action action) {
        CameraManager cameras = context.getSystemService(CameraManager.class);
        if (cameras == null) return DeviceActions.failed(action, "이 폰에서는 손전등을 쓸 수 없어요.");
        try {
            for (String id : cameras.getCameraIdList()) {
                CameraCharacteristics camera = cameras.getCameraCharacteristics(id);
                Integer facing = camera.get(CameraCharacteristics.LENS_FACING);
                if (!Boolean.TRUE.equals(camera.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) || facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                cameras.setTorchMode(id, action.torchOn);
                return DeviceActions.result(action, null, "direct");
            }
            return DeviceActions.failed(action, "이 폰에는 손전등으로 쓸 뒤쪽 플래시가 없어요.");
        } catch (CameraAccessException | IllegalArgumentException busy) {
            return DeviceActions.failed(action, "카메라를 쓰는 중이라 손전등을 " + (action.torchOn ? "켤" : "끌") + " 수 없어요.");
        }
    }
    /**
     * Play, pause, next or previous to the session that plays (MediaNow.send: that app's own transport controls), else as a
     * media key to whichever session Android routes keys to. Not checked afterwards: that is the voice assistant's way
     * (MediaNow.command), which says what plays then.
     */
    private static JSONObject media(Context context, DeviceActions.Action action) {
        // "재생해 줘" right after a play left a music app's results page in front: that page's 재생, not the old song (MediaPlay.pressLeft).
        JSONObject left = MediaPlay.pressLeft(context, DeviceActions.mediaCommand(action));
        if (left != null) return left;
        MediaNow.Sent sent = MediaNow.send(context, DeviceActions.mediaCommand(action), "");
        if (sent == null) return DeviceActions.failed(action, "미디어 신호를 보낼 수 없어요.");
        JSONObject result = DeviceActions.result(action, null, sent.route());
        if (sent.before() != null) dev.jun.gyeot.core.Jsons.put(result, "app", sent.before().app());
        return result;
    }
}
