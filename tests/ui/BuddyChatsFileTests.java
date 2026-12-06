package dev.jun.gyeot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;
import android.webkit.WebView;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * 퍼레와 대화's talks are kept in the app's own file too (준: "퍼레와 대화 기록이 안돼", "대체 어디에 저장하고 있어?": they were only
 * in the page's own storage, which a WebView reset or a reinstall loses and the app's backup never saw), and the home screen starts
 * from that file; and the phone's back gesture turns the home screen's pages from its side (준: "왼쪽 페이지 넘기기가 잘 안돼").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class, qualifiers = PopupMenuTests.PHONE)
public class BuddyChatsFileTests {
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); }
    private static JSONObject talks(String text, long saved) throws Exception {
        JSONObject t = new JSONObject().put("id", "c1").put("title", "주사위").put("turns", new JSONArray()
            .put(new JSONObject().put("who", "me").put("text", text)).put(new JSONObject().put("who", "ai").put("text", "데구르르… 4!")));
        return new JSONObject().put("list", new JSONArray().put(t)).put("cur", "c1").put("saved", saved);
    }

    @Test public void theTalksAreKeptInTheAppsFile() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        File f = BuddyTalks.screenFile(app);
        assertNull("none yet", BuddyTalks.screen(app));
        BuddyTalks.screen(app, talks("주사위 던져 봐", 5).toString()); BuddyTalks.settle();
        JSONObject back = BuddyTalks.screen(app);
        assertNotNull("kept", back);
        assertEquals("주사위 던져 봐", back.getJSONArray("list").getJSONObject(0).getJSONArray("turns").getJSONObject(0).getString("text"));
        assertEquals("in the app's files, which its backup has", new File(new File(app.getFilesDir(), "buddy"), "chats.json"), f);
        assertFalse("no half-written file left", new File(f.getPath() + ".tmp").exists());
        // Not its list, not JSON, or too big: the file stays as it was.
        BuddyTalks.screen(app, "{\"cur\":\"x\"}"); BuddyTalks.screen(app, "not json"); BuddyTalks.screen(app, null);
        BuddyTalks.screen(app, "{\"list\":[],\"x\":\"" + "가".repeat(BuddyTalks.SCREEN_MAX) + "\"}"); BuddyTalks.settle();
        assertEquals(5, BuddyTalks.screen(app).getLong("saved"));
        Files.write(f.toPath(), "{broken".getBytes(StandardCharsets.UTF_8));
        assertNull("an unreadable file is none", BuddyTalks.screen(app));
    }

    @Test public void theHomeScreenSavesAndStartsFromThem() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        BuddyTalks.screen(app, talks("볼링 하자", 7).toString()); BuddyTalks.settle();
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        try {
            HomeActivity home = shown.get();
            // The page is given them as it starts (off the main thread: the page's request thread).
            Method page = HomeActivity.class.getDeclaredMethod("page"); page.setAccessible(true);
            String html = (String) page.invoke(home);
            assertTrue("the page starts from the file", html.contains("\"chats\":{") && html.contains("볼링 하자"));
            // The page's save reaches the file.
            java.util.function.Consumer<String[]> gate = BuddyBrainMenuTests.gate(home);
            gate.accept(new String[]{"chatsSave", new JSONArray().put(talks("주사위 던져 봐", 9).toString()).toString()});
            BuddyTalks.settle();
            assertEquals(9, BuddyTalks.screen(app).getLong("saved"));
            assertTrue(BuddyTalks.screen(app).toString().contains("주사위 던져 봐"));
        } finally { shown.pause().stop().destroy(); }
    }

    @Test public void theBackGestureTurnsThePagesFromItsSide() throws Exception {
        org.robolectric.android.controller.ActivityController<HomeActivity> shown = Robolectric.buildActivity(HomeActivity.class).setup();
        try {
            HomeActivity home = shown.get(); idle();
            WebView web = PopupMenuTests.find(home.getWindow().getDecorView(), v -> v instanceof WebView) instanceof WebView w ? w : null;
            assertNotNull(web);
            Field ready = HomeActivity.class.getDeclaredField("ready"); ready.setAccessible(true); ready.set(home, true);
            Field f = HomeActivity.class.getDeclaredField("sideBack"); f.setAccessible(true);
            android.window.OnBackAnimationCallback back = (android.window.OnBackAnimationCallback) f.get(home);
            assertNotNull("Android 14 on", back);
            back.onBackStarted(new android.window.BackEvent(10, 900, 0, android.window.BackEvent.EDGE_LEFT));
            assertEquals("launcher.backStart&&launcher.backStart(-1)", shadowOf(web).getLastEvaluatedJavascript());
            back.onBackProgressed(new android.window.BackEvent(200, 900, 0.4f, android.window.BackEvent.EDGE_LEFT));
            assertEquals("launcher.backMove&&launcher.backMove(0.4)", shadowOf(web).getLastEvaluatedJavascript());
            back.onBackInvoked();
            assertEquals("launcher.backEnd?launcher.backEnd(true):launcher.back()", shadowOf(web).getLastEvaluatedJavascript());
            back.onBackStarted(new android.window.BackEvent(1070, 900, 0, android.window.BackEvent.EDGE_RIGHT));
            assertEquals("launcher.backStart&&launcher.backStart(1)", shadowOf(web).getLastEvaluatedJavascript());
            back.onBackCancelled();
            assertEquals("launcher.backEnd&&launcher.backEnd(false)", shadowOf(web).getLastEvaluatedJavascript());
            back.onBackStarted(new android.window.BackEvent(0, 0, 0, android.window.BackEvent.EDGE_NONE));
            assertEquals("no side (the button bar): the page's own back", "launcher.backStart&&launcher.backStart(0)", shadowOf(web).getLastEvaluatedJavascript());
        } finally { shown.pause().stop().destroy(); }
    }
}
