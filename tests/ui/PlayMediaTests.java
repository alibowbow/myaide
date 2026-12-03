package dev.jun.gyeot;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.NowPlaying;
import dev.jun.gyeot.core.PlayRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowPackageManager;
import static org.junit.Assert.*;
import static dev.jun.gyeot.core.Jsons.obj;
import static org.robolectric.Shadows.shadowOf;

/**
 * 찾아 틀기 on the phone (MediaPlay), as the drive asked it: 네이버 지도 navigating in front, YouTube behind it, "한로로 입춘
 * 틀어줘". The first real video of YouTube's own results opens as its watch page in the YouTube app, the player's session
 * shows it plays, and 네이버 지도 comes back, with one sentence that names what plays; no phone_screen or phone_action. A
 * search YouTube refused opens its results page and says why, never that it played; without 알림 접근 it says it opened and
 * leaves a tap that opens that setting. 퍼레's play starts the video the same way. Pure parts: tools/PlayMediaRegression.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class PlayMediaTests {
    static final String YT = PlayRequest.YOUTUBE, NMAP = "com.nhn.android.nmap";
    GyeotApp app; ShadowApplication shadow; MediaPlay.Parts was; Fake parts;

    @Before public void setUp() {
        app = (GyeotApp) RuntimeEnvironment.getApplication();
        app.store().appVisible = true;
        shadow = shadowOf(app);
        ShadowPackageManager pm = shadowOf(app.getPackageManager());
        install(pm, YT, "YouTube"); install(pm, NMAP, "네이버 지도");
        ComponentName youtube = new ComponentName(YT, YT + ".UrlActivity");
        pm.addActivityIfNotPresent(youtube);
        IntentFilter view = new IntentFilter(Intent.ACTION_VIEW); view.addCategory(Intent.CATEGORY_DEFAULT); view.addDataScheme("https"); view.addDataAuthority("www.youtube.com", null);
        pm.addIntentFilterForActivity(youtube, view);
        IntentFilter search = new IntentFilter(Intent.ACTION_SEARCH); search.addCategory(Intent.CATEGORY_DEFAULT);
        pm.addIntentFilterForActivity(youtube, search);
        ComponentName map = new ComponentName(NMAP, NMAP + ".Main");
        pm.addActivityIfNotPresent(map);
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN); launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addIntentFilterForActivity(map, launcher);
        while (shadow.getNextStartedActivity() != null) { /* earlier tests' */ }
        app.getSystemService(NotificationManager.class).cancelAll();
        was = MediaPlay.parts; parts = new Fake(); MediaPlay.parts = parts; MediaPlay.pace = 0.01;
    }
    @After public void tearDown() { MediaPlay.parts = was; MediaPlay.pace = 1; }
    private static void install(ShadowPackageManager pm, String pkg, String label) {
        PackageInfo info = new PackageInfo(); info.packageName = pkg; info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = pkg; info.applicationInfo.nonLocalizedLabel = label;
        pm.installPackage(info);
    }

    /** The phone as a play sees it: what is in front, YouTube's results, and the player's session over time. */
    static final class Fake extends MediaPlay.Parts {
        volatile String front = NMAP; volatile IOException refused; volatile boolean access = true, wide;
        final List<NowPlaying.Snapshot> looks = new ArrayList<>(); volatile int looked;
        final List<String> searched = new ArrayList<>();
        @Override List<MyTube.Video> search(String query) throws IOException {
            searched.add(query);
            if (refused != null) throw refused;
            return List.of(new MyTube.Video("live000001", "한로로 입춘 라이브", "", "", MyTube.LIVE, "", ""),
                new MyTube.Video("hanroro001", "한로로 (HANRORO) - 입춘 Official MV", "한로로", "", "3:52", "", ""));
        }
        /** The session at each look, the last one staying. */
        @Override MediaPlay.Look look(Context c, String hint) {
            synchronized (looks) { int i = Math.min(looked++, looks.size() - 1); return new MediaPlay.Look(access, i < 0 ? null : looks.get(i)); }
        }
        @Override String front() { return front; }
        @Override boolean wide(Context c) { return wide; }
        @Override Boolean split() { return wide; }
        /** Beside the map: started as it is (the taskbar's own start is the phone's). */
        @Override String beside(Context c, Intent intent, String front) { besides.add(intent); c.startActivity(intent); return "adjacent(홈에서)"; }
        final List<Intent> besides = new ArrayList<>();
        @Override void sleep(long millis) { /* no waiting in tests */ }
        /** The results page's 재생: press "" (pressed), else why not; once pressed the session shows pressedPlays. */
        volatile String press = "‘재생’ 버튼을 못 찾았어요"; volatile NowPlaying.Snapshot pressedPlays; final List<String> pressedIn = new ArrayList<>();
        @Override String pressPlay(String pkg) {
            pressedIn.add(pkg);
            if (press.isEmpty() && pressedPlays != null) synchronized (looks) { looks.clear(); looks.add(pressedPlays); looked = 0; }
            return press;
        }
    }
    static NowPlaying.Snapshot music(String title, String state) { return new NowPlaying.Snapshot(PlayRequest.YOUTUBE_MUSIC, "YouTube Music", title, "", state, -1, -1, true, true, false, ""); }
    /** YouTube Music installed, taking a play-from-search as the phone's assistant sends it. */
    private void installMusic() {
        ShadowPackageManager pm = shadowOf(app.getPackageManager());
        install(pm, PlayRequest.YOUTUBE_MUSIC, "YouTube Music");
        ComponentName music = new ComponentName(PlayRequest.YOUTUBE_MUSIC, PlayRequest.YOUTUBE_MUSIC + ".Search");
        pm.addActivityIfNotPresent(music);
        IntentFilter fromSearch = new IntentFilter(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH); fromSearch.addCategory(Intent.CATEGORY_DEFAULT);
        pm.addIntentFilterForActivity(music, fromSearch);
    }
    static NowPlaying.Snapshot youtube(String title, String state) { return new NowPlaying.Snapshot(YT, "YouTube", title, "", state, -1, -1, true, true, false, ""); }

    private JSONObject play(PlayRequest r) throws Exception {
        AtomicReference<JSONObject> got = new AtomicReference<>();
        MediaPlay.run(app, r, false, "", got::set);
        for (long until = System.currentTimeMillis() + 10_000; got.get() == null && System.currentTimeMillis() < until; ) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5); }
        assertNotNull("answered", got.get());
        return got.get();
    }
    /** The activities started, in the order they started (Robolectric hands the latest first). */
    private List<Intent> started() { List<Intent> out = new ArrayList<>(); for (Intent i; (i = shadow.getNextStartedActivity()) != null; ) out.add(0, i); return out; }

    @Test public void theDrivesRequestPlaysTheFirstVideoAndTheMapComesBack() throws Exception {
        parts.looks.add(youtube("검정치마 - Everything", NowPlaying.PAUSED));
        parts.looks.add(youtube("검정치마 - Everything", NowPlaying.PAUSED));
        parts.looks.add(youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PLAYING));
        JSONObject result = play(PlayRequest.of("한로로 입춘 틀어줘"));
        assertEquals(List.of("한로로 입춘"), parts.searched);
        List<Intent> opened = started();
        assertEquals("the video, then the map: " + opened, 2, opened.size());
        assertEquals(Intent.ACTION_VIEW, opened.get(0).getAction());
        assertEquals(YT, opened.get(0).getPackage());
        assertEquals("the first real video, past the broadcast", "https://www.youtube.com/watch?v=hanroro001", String.valueOf(opened.get(0).getData()));
        assertEquals("네이버 지도 back to the front", NMAP, opened.get(1).getComponent() != null ? opened.get(1).getComponent().getPackageName() : opened.get(1).getPackage());
        assertTrue(result.toString(), result.optBoolean("ok") && result.optBoolean("playing"));
        assertEquals("YouTube에서 ‘한로로 (HANRORO) - 입춘 Official MV’ 틀었어요. 네이버 지도로 돌아왔어요.", result.optString("say"));
        String log = app.store().phoneLogText();
        assertTrue(log, log.contains("→ 재생 · YouTube · ‘한로로 입춘’") && log.contains("재생 확인") && log.contains("네이버 지도로 돌아옴"));
        assertFalse("no screen reading or taps: " + log, log.contains("phone_screen") || log.contains("phone_action"));
    }
    @Test public void aRefusedSearchOpensTheResultsAndSaysWhyNeverThatItPlayed() throws Exception {
        parts.refused = new IOException("유튜브가 지금은 요청이 많다고 거절했어요. 잠시 뒤에 다시 해 주세요.");
        parts.front = "com.sec.android.app.launcher";
        parts.looks.add(youtube("검정치마 - Everything", NowPlaying.PLAYING));
        JSONObject result = play(PlayRequest.of("유튜브에서 한로로 입춘 틀어줘"));
        List<Intent> opened = started();
        assertEquals(1, opened.size());
        assertEquals("https://www.youtube.com/results?search_query=" + android.net.Uri.encode("한로로 입춘"), String.valueOf(opened.get(0).getData()));
        assertFalse(result.optBoolean("ok"));
        assertTrue(result.optString("say"), result.optString("say").contains("요청이 많다고 거절했어요") && !result.optString("say").contains("틀었어요"));
        assertTrue(app.store().phoneLogText().contains("유튜브 검색 실패"));
    }
    /**
     * YouTube paused on '검정치마 - Everything' (the drive at 01:38) and its search refused: the results page opens and the
     * old song comes back on. That is not the song asked for: no play signal for it, and never "틀었어요" or ok.
     */
    @Test public void aPausedOldSongIsNeverTakenForTheRequest() throws Exception {
        parts.refused = new IOException("유튜브가 지금은 요청이 많다고 거절했어요.");
        parts.looks.add(youtube("검정치마 - Everything", NowPlaying.PAUSED));
        parts.looks.add(youtube("검정치마 - Everything", NowPlaying.PLAYING));
        JSONObject result = play(PlayRequest.of("한로로 입춘 틀어줘"));
        assertFalse(result.toString(), result.optBoolean("ok"));
        assertFalse(result.optBoolean("playing"));
        assertTrue(result.optString("say"), result.optString("say").contains("첫 영상은 아직 누르지 않았어요") && !result.optString("say").contains("Everything"));
        assertFalse("no play signal for the old song", app.store().phoneLogText().contains("재생 신호"));
    }
    @Test public void withoutNotificationAccessItSaysItOpenedAndLeavesTheSetting() throws Exception {
        parts.access = false;
        parts.looks.add(null);
        JSONObject result = play(PlayRequest.of("한로로 입춘 틀어줘"));
        assertEquals(2, started().size());
        assertTrue(result.optBoolean("ok"));
        assertFalse(result.optBoolean("checked"));
        assertTrue(result.optString("say"), result.optString("say").contains("첫 영상을 열었어요") && result.optString("say").contains("알림 접근"));
        boolean setting = false;
        for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            Intent tap = shadowOf(n.getNotification().contentIntent).getSavedIntent();
            if (tap != null && Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS.equals(tap.getAction())) setting = true;
        }
        assertTrue("one tap opens 알림 접근", setting);
    }
    @Test public void openedButPausedGetsOnePlaySignalAndSaysWhatItSees() throws Exception {
        parts.looks.add(youtube("검정치마 - Everything", NowPlaying.PAUSED));
        parts.looks.add(youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PAUSED));
        JSONObject result = play(PlayRequest.of("한로로 입춘 틀어줘"));
        assertFalse(result.optBoolean("ok"));
        assertTrue(result.optString("say"), result.optString("say").contains("아직 재생되지 않았어요") && result.optString("say").contains("일시정지"));
        assertTrue(app.store().phoneLogText().contains("재생 신호"));
    }
    @Test public void onAWideScreenItOpensBesideTheMap() throws Exception {
        parts.wide = true;
        parts.looks.add(null);
        parts.looks.add(youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PLAYING));
        JSONObject result = play(PlayRequest.of("한로로 입춘 틀어줘"));
        List<Intent> opened = started();
        assertEquals("only the video, opened beside; the map stays: " + opened, 1, opened.size());
        assertEquals(1, parts.besides.size());
        assertEquals("https://www.youtube.com/watch?v=hanroro001", String.valueOf(parts.besides.get(0).getData()));
        assertTrue(result.optString("say"), result.optString("say").endsWith("네이버 지도 옆에 열었어요."));
        assertEquals("네이버 지도", result.optString("beside"));
    }
    /** 퍼레's play with the phone locked in the car mount: 퍼레 says why nothing opens, as it did before the play went to MediaPlay. */
    @Test public void 퍼레sPlayOnALockedScreenSaysWhy() throws Exception {
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(true);
        try {
            BuddyVoice.Outcome o = BuddyActs.run(app, BuddyTalk.loose("{\"tool\":\"play\",\"query\":\"아이유 신곡\",\"app\":\"유튜브\"}"), "유튜브에서 아이유 신곡 틀어 줘", false);
            assertTrue(String.valueOf(o.say()), o.say() != null && o.say().contains("잠겨"));
            assertTrue("nothing searched", parts.searched.isEmpty());
        } finally { shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(false); }
    }
    @Test public void 퍼레sPlayStartsTheVideoToo() throws Exception {
        parts.front = "";
        parts.looks.add(youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PLAYING));
        BuddyVoice.Outcome o = BuddyActs.run(app, BuddyTalk.loose("{\"tool\":\"play\",\"query\":\"한로로 입춘\",\"app\":\"유튜브\"}"), "유튜브에서 한로로 입춘 틀어 줘", false);
        assertTrue(o.leaves());
        Intent watch = null;
        for (long until = System.currentTimeMillis() + 10_000; watch == null && System.currentTimeMillis() < until; ) { shadowOf(Looper.getMainLooper()).idle(); watch = shadow.getNextStartedActivity(); Thread.sleep(5); }
        assertNotNull("YouTube opened", watch);
        assertEquals("https://www.youtube.com/watch?v=hanroro001", String.valueOf(watch.getData()));
        assertTrue(app.store().phoneLogText().contains("→ 퍼레 · 재생 · YouTube · ‘한로로 입춘’"));
    }

    /**
     * 준 2026-12-03 (screenshot): "유튜브 뮤직 실행하고 한로로 입춘 틀어달라고 했는데 재생버튼을 안 눌러". YouTube Music took the
     * play-from-search for the misheard "한노로 잊춘 노래" as a search: its results page in front with 입춘 on top, the old song
     * paused in its player bar. The top result's 재생 is pressed, and 입춘 playing is what is said; the old song gets no signal.
     */
    @Test public void aMusicAppThatOnlySearchedGetsItsTopResultPlayed() throws Exception {
        installMusic();
        parts.front = PlayRequest.YOUTUBE_MUSIC;
        parts.looks.add(music("오늘은 잠에 들 거예요", NowPlaying.PAUSED));
        parts.press = ""; parts.pressedPlays = music("입춘", NowPlaying.PLAYING);
        JSONObject result = play(PlayRequest.of("유튜브 뮤직으로 한노로 잊춘 노래 틀어 줘"));
        assertEquals("the results page's 재생, in YouTube Music", List.of(PlayRequest.YOUTUBE_MUSIC), parts.pressedIn);
        assertTrue(result.toString(), result.optBoolean("ok") && result.optBoolean("playing"));
        assertTrue(result.optString("say"), result.optString("say").contains("입춘") && !result.optString("say").contains("잠에 들"));
        String log = app.store().phoneLogText();
        assertTrue(log, log.contains("맨 위 결과의 ‘재생’을 누름") && log.contains("재생 확인"));
        assertFalse(log, log.contains("재생 신호"));
    }
    /**
     * The button could not be pressed: it says so, never that it played, and the "재생해 줘" that follows (준: "재생해달라고 하니깐
     * 다른 노래 띄워져있던걸 눌러") presses that page's 재생 instead of resuming the old song; it then says what plays. Another
     * command, or another app in front, is the plain media key as before.
     */
    @Test public void playRightAfterPressesTheResultsPageNotTheOldSong() throws Exception {
        installMusic();
        parts.front = PlayRequest.YOUTUBE_MUSIC;
        parts.looks.add(music("오늘은 잠에 들 거예요", NowPlaying.PAUSED));
        JSONObject first = play(PlayRequest.of("유튜브 뮤직으로 한로로 입춘 틀어 줘"));
        assertFalse(first.toString(), first.optBoolean("ok"));
        assertFalse(first.optString("say"), first.optString("say").contains("틀었어요"));
        assertTrue(app.store().phoneLogText().contains("검색 결과의 ‘재생’을 못 누름"));
        assertNull("pause is a pause", MediaPlay.pressLeft(app, "pause"));
        parts.press = ""; parts.pressedPlays = music("입춘", NowPlaying.PLAYING); parts.pressedIn.clear();
        AtomicReference<JSONObject> got = new AtomicReference<>();
        Thread t = new Thread(() -> got.set(MediaPlay.pressLeft(app, "play"))); t.start();
        for (long until = System.currentTimeMillis() + 10_000; t.isAlive() && System.currentTimeMillis() < until; ) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5); }
        assertNotNull("재생 means the page left in front", got.get());
        assertEquals(List.of(PlayRequest.YOUTUBE_MUSIC), parts.pressedIn);
        assertTrue(got.get().toString(), got.get().optBoolean("ok") && got.get().optString("say").contains("‘입춘’ 틀었어요"));
        assertTrue(app.store().phoneLogText().contains("남아 있던 검색 결과의 ‘재생’을 누름"));
        AtomicReference<JSONObject> again = new AtomicReference<>(obj());
        Thread t2 = new Thread(() -> again.set(MediaPlay.pressLeft(app, "play"))); t2.start(); t2.join(5000);
        assertNull("used once: the next 재생 is the plain key", again.get());
    }
}
