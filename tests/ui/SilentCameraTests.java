package dev.jun.gyeot;

import android.Manifest;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowToast;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 카메라 and 무음카메라 on the home screen's 녹화·녹음 satellite (준, 2026-12-10: "녹화하기 녹음하기 바로가기 카메라모양 아이콘에 내
 * 휴대폰 앱 카메라와 무음카메라도 팝업아이콘으로 뜨게 추가해줘"): through the page's bridge, 카메라 opens the phone's own camera app
 * (its still-photo camera, else the app that takes photos), 무음카메라 this app's SilentCameraActivity; the silent camera's screen
 * fits a phone and an unfolded Fold, asks for the camera once and says how to allow it after. The satellites themselves:
 * tests/browser/launcher.test.js (녹화·녹음, 위성 끌기). Robolectric runs no camera: the photo itself is not taken here.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SilentCameraTests {
    private Application app;

    @Before public void start() { app = RuntimeEnvironment.getApplication(); }

    private static void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    @SuppressWarnings("unchecked")
    private static <T extends View> T find(View v, Class<T> type) {
        if (type.isInstance(v)) return (T) v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { T f = find(g.getChildAt(i), type); if (f != null) return f; }
        return null;
    }
    private static View described(View v, String what) {
        if (v.getContentDescription() != null && what.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View f = described(g.getChildAt(i), what); if (f != null) return f; }
        return null;
    }
    private static TextView saying(View v, String part) {
        if (v instanceof TextView t && t.getText().toString().contains(part)) return t;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { TextView f = saying(g.getChildAt(i), part); if (f != null) return f; }
        return null;
    }
    private static ResolveInfo app(String pkg, String activity) {
        ResolveInfo r = new ResolveInfo(); r.activityInfo = new ActivityInfo(); r.activityInfo.packageName = pkg; r.activityInfo.name = activity;
        r.activityInfo.applicationInfo = new android.content.pm.ApplicationInfo(); r.activityInfo.applicationInfo.packageName = pkg; r.activityInfo.exported = true;
        return r;
    }

    @Test public void theSatellitesCameraAndSilentCameraOpenThroughTheBridge() throws Exception {
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        HomeActivity home = shown.get();
        try {
            idle(100);
            WebView web = find(home.getWindow().getDecorView(), WebView.class);
            Object gate = shadowOf(web).getJavascriptInterface("Gyeot");
            Field secret = HomeActivity.class.getDeclaredField("secret"); secret.setAccessible(true);
            String token = (String) secret.get(home);
            Method call = gate.getClass().getDeclaredMethod("call", String.class, String.class, String.class); call.setAccessible(true);
            java.util.function.Consumer<String> page = which -> { try { call.invoke(gate, token, "camera", "[\"" + which + "\"]"); idle(10); } catch (Exception e) { throw new AssertionError(e); } };
            while (shadowOf(app).getNextStartedActivity() != null) { }

            // No camera app at all: says so, opens nothing.
            page.accept("phone");
            assertNull("nothing to open", shadowOf(app).getNextStartedActivity());
            assertEquals("카메라 앱을 찾지 못했어요.", ShadowToast.getTextOfLatestToast());

            // Only an app that takes photos for others: its own launcher entry.
            var pm = shadowOf(app.getPackageManager());
            pm.addResolveInfoForIntent(new Intent(MediaStore.ACTION_IMAGE_CAPTURE), app("com.example.camera", "com.example.camera.Capture"));
            pm.addActivityIfNotPresent(new ComponentName("com.example.camera", "com.example.camera.Main"));
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("com.example.camera");
            pm.addResolveInfoForIntent(main, app("com.example.camera", "com.example.camera.Main"));
            page.accept("phone");
            Intent opened = shadowOf(app).getNextStartedActivity();
            assertNotNull("the photo-taking app's own screen", opened);
            assertEquals("com.example.camera", opened.getComponent() != null ? opened.getComponent().getPackageName() : opened.getPackage());

            // The phone's still-photo camera (Samsung's 카메라, as 퍼레's camera opens it): that one.
            pm.addResolveInfoForIntent(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), app("com.sec.android.app.camera", "com.sec.android.app.camera.Camera"));
            page.accept("phone");
            opened = shadowOf(app).getNextStartedActivity();
            assertNotNull("the phone's camera app", opened);
            assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, opened.getAction());
            assertTrue("in its own task", (opened.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

            // 무음카메라: this app's silent camera.
            page.accept("silent");
            opened = shadowOf(app).getNextStartedActivity();
            assertNotNull("the silent camera", opened);
            assertEquals(SilentCameraActivity.class.getName(), opened.getComponent().getClassName());
            assertNull("one screen for one tap", shadowOf(app).getNextStartedActivity());
        } finally {
            shown.pause().stop().destroy();
        }
    }

    @Test public void theSilentCameraFitsAPhone() throws Exception { fits("phone"); }
    @Config(qualifiers = "w841dp-h701dp-xxhdpi")
    @Test public void theSilentCameraFitsAnUnfoldedFold() throws Exception { fits("fold"); }

    private void fits(String size) throws Exception {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA);
        var shown = Robolectric.buildActivity(SilentCameraActivity.class).setup();
        SilentCameraActivity cam = shown.get();
        try {
            idle(50);
            View root = cam.getWindow().getDecorView();
            var m = root.getResources().getDisplayMetrics();
            float dp = m.density;
            // The camera says its frames are 1440×1080, shown upright (as a phone held upright shows them): a 3:4 box.
            cam.shape(1440, 1080, true);
            cam.ready(false, true, 1f);
            root.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, m.widthPixels, m.heightPixels);
            TextureView preview = find(root, TextureView.class);
            assertNotNull(preview);
            assertEquals("the photo's shape, 3:4", 0.75, preview.getWidth() / (double) preview.getHeight(), 0.01);
            int[] at = new int[2]; preview.getLocationInWindow(at);
            assertTrue("on the screen: " + at[0] + "," + at[1] + " " + preview.getWidth() + "×" + preview.getHeight(),
                at[0] >= 0 && at[1] >= 0 && at[0] + preview.getWidth() <= m.widthPixels && at[1] + preview.getHeight() <= m.heightPixels);
            View box = (View) preview.getParent();
            assertTrue("as large as fits in its space: " + preview.getWidth() / dp + "×" + preview.getHeight() / dp + " in " + box.getWidth() / dp + "×" + box.getHeight() / dp,
                Math.abs(preview.getWidth() - box.getWidth()) <= 1 || Math.abs(preview.getHeight() - box.getHeight()) <= 1);
            assertTrue("the picture takes most of the screen: " + preview.getHeight() / dp, preview.getHeight() >= Math.min(box.getHeight(), box.getWidth() / 0.75) - 2);
            View shutter = described(root, "찍기"), last = described(root, "마지막 사진"), flip = described(root, "앞 카메라로"), close = described(root, "닫기");
            for (View b : new View[]{shutter, last, flip, close}) {
                assertNotNull(b);
                int[] p = new int[2]; b.getLocationInWindow(p);
                assertTrue("on screen: " + b.getContentDescription(), p[0] >= 0 && p[1] >= 0 && p[0] + b.getWidth() <= m.widthPixels && p[1] + b.getHeight() <= m.heightPixels);
                assertTrue("big enough to press: " + b.getContentDescription() + " " + b.getWidth() / dp, b.getWidth() >= 44 * dp - 1 && b.getHeight() >= 44 * dp - 1);
                assertTrue("not over the picture: " + b.getContentDescription(), p[1] >= at[1] + preview.getHeight() - 1 || p[1] + b.getHeight() <= at[1] + 1);
            }
            assertEquals("the shutter is the round one in the middle", m.widthPixels / 2f, (shutterX(shutter)), 2 * dp);
            assertTrue("a compact shutter: " + shutter.getWidth() / dp, shutter.getWidth() <= 72 * dp);
            assertNotNull("it says it is silent", saying(root, "셔터 소리 없이"));
            assertNotNull("the zoom, 1×", saying(root, "1×"));
            // A volume key takes a photo (none yet: the camera is not running here) and does not change the volume.
            assertTrue(cam.onKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)));
            // A photo saved: the words say where it is, and the last photo can be opened.
            cam.saved(android.net.Uri.parse("content://media/external_primary/images/media/7"));
            assertNotNull(saying(root, "갤러리의 카메라 앨범"));
            assertTrue(last.isEnabled());
            last.performClick();
            Intent view = shadowOf(app).getNextStartedActivity();
            assertNotNull("the photo, in the gallery", view);
            assertEquals(Intent.ACTION_VIEW, view.getAction());
            assertEquals("content://media/external_primary/images/media/7", view.getDataString());
            save(root, "silent_camera_" + size);
        } finally {
            shown.pause().stop().destroy();
        }
    }
    private static float shutterX(View v) { int[] p = new int[2]; v.getLocationInWindow(p); return p[0] + v.getWidth() / 2f; }

    @Test public void withoutTheCameraItAsksOnceThenSaysHowToAllowIt() throws Exception {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA);
        var shown = Robolectric.buildActivity(SilentCameraActivity.class).setup();
        SilentCameraActivity cam = shown.get();
        try {
            idle(50);
            var asked = shadowOf(cam).getLastRequestedPermission();
            assertNotNull("asked for the camera", asked);
            assertArrayEquals(new String[]{Manifest.permission.CAMERA}, asked.requestedPermissions);
            cam.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, new int[]{android.content.pm.PackageManager.PERMISSION_DENIED});
            View root = cam.getWindow().getDecorView();
            TextView words = saying(root, "허용");
            assertNotNull("says how to allow it", words);
            assertTrue(words.getText().toString(), words.getText().toString().startsWith("카메라"));
            // A pause and a return do not ask again on their own.
            shown.pause().resume(); idle(10);
            assertNotNull(saying(root, "허용"));
        } finally {
            shown.pause().stop().destroy();
        }
    }

    private static void save(View root, String name) throws Exception {
        var m = root.getResources().getDisplayMetrics();
        Bitmap b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); root.draw(c);
        File dir = new File(new File(System.getProperty("ui.output", "build/ui-verification")).getParentFile(), "silent-camera"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
}
