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
        /** YouTube's results (null: the two below). */
        volatile List<MyTube.Video> videos;
        @Override List<MyTube.Video> search(String query) throws IOException {
            searched.add(query);
            if (refused != null) throw refused;
            if (videos != null) return videos;
            return List.of(new MyTube.Video("live000001", "한로로 입춘 라이브", "", "", MyTube.LIVE, "", ""),
                new MyTube.Video("hanroro001", "한로로 (HANRORO) - 입춘 Official MV", "한로로", "", "3:52", "", ""));
        }
        /** The singers and songs he listens to. */
        volatile List<String> names = List.of();
        @Override List<String> names(Context c) { return names; }
        /** YouTube Music's 찾기 answer for the words (null: nothing found); finds: the words it was asked for. */
        volatile JSONObject found; final List<String> finds = new ArrayList<>();
        @Override JSONObject find(Context c, String query) { finds.add(query); return found == null ? dev.jun.gyeot.core.YtMusic.found(List.of(), "") : found; }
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
        /**
         * The results page's rows, as ResultPlay chooses among them (null: only the 재생 button above): what a row press finds,
         * and the session once a row is pressed (rowPlays). rowsAsked: the queries a row was looked for with.
         */
        volatile List<dev.jun.gyeot.core.ResultPlay.Seen> rows; volatile NowPlaying.Snapshot rowPlays; final List<String> rowsAsked = new ArrayList<>();
        /** The rows the page shows once its 재생 was pressed (a page still loading its rows when first read). */
        volatile List<dev.jun.gyeot.core.ResultPlay.Seen> rowsAfter;
        @Override dev.jun.gyeot.core.ResultPlay.Press pressPlay(String pkg, String query, NowPlaying.Snapshot playing, boolean rowOnly) {
            if (rows != null) {
                int i = rowOnly ? dev.jun.gyeot.core.ResultPlay.row(rows, 2000, query, playing == null ? "" : playing.title(), playing == null ? "" : playing.artist())
                    : dev.jun.gyeot.core.ResultPlay.choose(rows, 2000, query, playing == null ? "" : playing.title(), playing == null ? "" : playing.artist());
                if (rowOnly) rowsAsked.add(query);
                if (i >= 0 && dev.jun.gyeot.core.ResultPlay.pick(List.of(rows.get(i)), 0) != 0) {
                    pressedIn.add(pkg);
                    if (rowPlays != null) synchronized (looks) { looks.clear(); looks.add(rowPlays); looked = 0; }
                    return new dev.jun.gyeot.core.ResultPlay.Press(rows.get(i).text(), "");
                }
                if (rowOnly) return dev.jun.gyeot.core.ResultPlay.Press.failed("‘" + query + "’ 줄을 못 찾았어요");
            } else if (rowOnly) { rowsAsked.add(query); return dev.jun.gyeot.core.ResultPlay.Press.failed("‘" + query + "’ 줄을 못 찾았어요"); }
            pressedIn.add(pkg);
            if (press.isEmpty() && pressedPlays != null) synchronized (looks) { looks.clear(); looks.add(pressedPlays); looked = 0; }
            if (press.isEmpty() && rowsAfter != null) rows = rowsAfter;
            return press.isEmpty() ? new dev.jun.gyeot.core.ResultPlay.Press("", "") : dev.jun.gyeot.core.ResultPlay.Press.failed(press);
        }
    }
    static NowPlaying.Snapshot music(String title, String state) { return music(title, "", state); }
    static NowPlaying.Snapshot music(String title, String artist, String state) { return new NowPlaying.Snapshot(PlayRequest.YOUTUBE_MUSIC, "YouTube Music", title, artist, state, -1, -1, true, true, false, ""); }
    /** YouTube Music installed, taking a play-from-search as the phone's assistant sends it. */
    private void installMusic() {
        ShadowPackageManager pm = shadowOf(app.getPackageManager());
        install(pm, PlayRequest.YOUTUBE_MUSIC, "YouTube Music");
        ComponentName music = new ComponentName(PlayRequest.YOUTUBE_MUSIC, PlayRequest.YOUTUBE_MUSIC + ".Search");
        pm.addActivityIfNotPresent(music);
        IntentFilter fromSearch = new IntentFilter(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH); fromSearch.addCategory(Intent.CATEGORY_DEFAULT);
        pm.addIntentFilterForActivity(music, fromSearch);
        IntentFilter view = new IntentFilter(Intent.ACTION_VIEW); view.addCategory(Intent.CATEGORY_DEFAULT); view.addDataScheme("https"); view.addDataAuthority("music.youtube.com", null);
        pm.addIntentFilterForActivity(music, view);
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
     * 준 2026-12-06: "서태지 난알아요 재생해줄래? / 한로로 입춘 틀어줄래? / 유튜브뮤직에서 아일릿 노래 틀어줄래? => 유튜브 뮤직에서 재생",
     * "유튜브에서 한로로 입춘 틀어줄래? => 유튜브에서 재생", "기본적으로 노래는 유튜브뮤직에서 틀고 / 앞에 유튜브라고 붙이면 유튜브에서
     * 노래틀기". Both apps on the phone, the YouTube app paused on a video (it was the default, and what plays there was a reason).
     */
    @Test public void aSongPlaysInYouTubeMusicUnlessYouTubeIsSaid() throws Exception {
        installMusic();
        for (String said : new String[]{"서태지 난알아요 재생해줄래?", "한로로 입춘 틀어줄래?", "유튜브뮤직에서 아일릿 노래 틀어줄래?"}) {
            looks(); parts.searched.clear();
            parts.looks.add(youtube("침착맨 라이브 다시보기", NowPlaying.PAUSED));
            parts.looks.add(music("그 곡", NowPlaying.PLAYING));
            PlayRequest asked = PlayRequest.of(said);
            assertNotNull("an ask said as a question is a play: " + said, asked);
            JSONObject result = play(asked);
            List<Intent> opened = started();
            assertFalse(said + " opened something", opened.isEmpty());
            assertEquals(said + " → YouTube Music: " + opened, PlayRequest.YOUTUBE_MUSIC, opened.get(0).getPackage() != null ? opened.get(0).getPackage() : opened.get(0).getComponent().getPackageName());
            assertEquals(said + " as the app's own play-from-search", android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, opened.get(0).getAction());
            assertTrue("YouTube's search is not asked for a song: " + parts.searched, parts.searched.isEmpty());
            assertTrue(result.toString(), result.optString("say").startsWith("YouTube Music에서 "));
        }
        looks(); parts.searched.clear();
        parts.looks.add(music("입춘", NowPlaying.PLAYING));
        parts.looks.add(music("입춘", NowPlaying.PLAYING));
        parts.looks.add(youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PLAYING));
        PlayRequest tube = PlayRequest.of("유튜브에서 한로로 입춘 틀어줄래?");
        assertNotNull(tube);
        JSONObject result = play(tube);
        List<Intent> opened = started();
        assertEquals("유튜브에서 … → YouTube, whatever YouTube Music plays: " + opened, YT, opened.get(0).getPackage());
        assertEquals("https://www.youtube.com/watch?v=hanroro001", String.valueOf(opened.get(0).getData()));
        assertTrue(result.toString(), result.optString("say").startsWith("YouTube에서 "));
        // A video asked for with no player said is YouTube's.
        looks();
        parts.looks.add(null); parts.looks.add(null);
        parts.looks.add(youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PLAYING));
        play(PlayRequest.of("한로로 입춘 뮤비 틀어 줘"));
        assertEquals("a video → YouTube", YT, started().get(0).getPackage());
    }
    /** The session's looks from the first again. */
    private void looks() { synchronized (parts.looks) { parts.looks.clear(); parts.looked = 0; } }
    private static int count(String text, String part) { int n = 0; for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) n++; return n; }
    /** 퍼레's play (음성조작's too): a model's own "app":"유튜브" for words that do not say it is no player, the words' player wins. */
    @Test public void 퍼레sPlayGoesWhereHeSaidNotWhereTheModelWrote() throws Exception {
        installMusic();
        parts.front = "";
        String[][] cases = {
            {"{\"tool\":\"play\",\"query\":\"한로로 입춘\",\"app\":\"유튜브\"}", "한로로 입춘 틀어줄래?", PlayRequest.YOUTUBE_MUSIC},
            {"{\"tool\":\"play\",\"query\":\"서태지 난알아요\"}", "서태지 난알아요 재생해줄래?", PlayRequest.YOUTUBE_MUSIC},
            {"{\"tool\":\"play\",\"query\":\"아일릿 노래\",\"app\":\"YouTube\"}", "유튜브뮤직에서 아일릿 노래 틀어줄래?", PlayRequest.YOUTUBE_MUSIC},
            {"{\"tool\":\"play\",\"query\":\"한로로 입춘\"}", "유튜브에서 한로로 입춘 틀어줄래?", YT},
            {"{\"tool\":\"play\",\"query\":\"한로로 입춘\",\"app\":\"유튜브 뮤직\"}", "유튜브에서 한로로 입춘 틀어줄래?", YT}};
        for (String[] c : cases) {
            looks();
            parts.looks.add(null); parts.looks.add(null);
            parts.looks.add(YT.equals(c[2]) ? youtube("한로로 (HANRORO) - 입춘 Official MV", NowPlaying.PLAYING) : music("그 곡", NowPlaying.PLAYING));
            while (shadow.getNextStartedActivity() != null) { /* the one before */ }
            int done = count(app.store().phoneLogText(), "재생 확인");
            BuddyVoice.Outcome o = BuddyActs.run(app, BuddyTalk.loose(c[0]), c[1], false);
            assertTrue(c[1], o.leaves());
            Intent first = null;
            for (long until = System.currentTimeMillis() + 10_000; first == null && System.currentTimeMillis() < until; ) { shadowOf(Looper.getMainLooper()).idle(); first = shadow.getNextStartedActivity(); Thread.sleep(5); }
            assertNotNull(c[1] + " opened a player", first);
            assertEquals(c[1] + " · " + c[0], c[2], first.getPackage() != null ? first.getPackage() : first.getComponent().getPackageName());
            // The play ends before the next begins (the session's looks are this one's).
            String label = YT.equals(c[2]) ? "YouTube" : "YouTube Music";
            for (long until = System.currentTimeMillis() + 10_000; count(app.store().phoneLogText(), "재생 확인") == done && System.currentTimeMillis() < until; ) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5); }
            String log = app.store().phoneLogText();
            assertTrue(log, log.contains("→ 퍼레 · 재생 · " + label + " · ‘" + BuddyTalk.loose(c[0]).optString("query") + "’") && count(log, "재생 확인") > done);
        }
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
    /**
     * YouTube Music's results for "사랑하게 될 거야" as the 2026-12-05 recording showed them: the search box holding the query, the
     * top card 입춘 by 한로로 with its own button (재생, or 일시중지 while it plays), the chips, then the song rows. topButton: that
     * card's button's words.
     */
    static List<dev.jun.gyeot.core.ResultPlay.Seen> results(String topButton) {
        return List.of(
            new dev.jun.gyeot.core.ResultPlay.Seen("사랑하게 될 거야", "", 90, true, 0, true),
            new dev.jun.gyeot.core.ResultPlay.Seen("노래", "", 170, true, 1, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("동영상", "", 170, true, 2, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("입춘", "", 300, true, 3, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("노래 • 한로로", "", 340, true, 3, false),
            new dev.jun.gyeot.core.ResultPlay.Seen(topButton, "", 420, true, 4, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("사랑하게 될 거야", "", 620, true, 5, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("노래 • 한로로", "", 660, true, 5, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("한로로", "", 780, true, 6, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("아티스트 • 월간 시청자 842만명", "", 820, true, 6, false),
            new dev.jun.gyeot.core.ResultPlay.Seen("재생", "재생", 1900, true, 7, false));
    }
    /**
     * 2026-12-05 01:35: "아니, 유튜브 뮤직에서 한노로 사랑하게 될 거야 틀어 줘" searched "아니, 한노로 사랑하게 될 거야" and pressed the top
     * card's 재생, which played 입춘, and said it played. Now the query has no 아니, and the row of the song asked is pressed, not
     * the top card: what is said is that song.
     */
    @Test public void theRowOfTheSongAskedIsPressedNotTheTopCard() throws Exception {
        installMusic();
        parts.front = PlayRequest.YOUTUBE_MUSIC;
        parts.looks.add(music("오늘은 잠에 들 거예요", NowPlaying.PAUSED));
        parts.rows = results("재생"); parts.rowPlays = music("사랑하게 될 거야", NowPlaying.PLAYING); parts.pressedPlays = music("입춘", NowPlaying.PLAYING); parts.press = "";
        PlayRequest asked = PlayRequest.of("아니, 유튜브 뮤직에서 한노로 사랑하게 될 거야 틀어 줘");
        assertEquals("한노로 사랑하게 될 거야", asked.query);
        JSONObject result = play(asked);
        assertEquals("one press, the row", List.of(PlayRequest.YOUTUBE_MUSIC), parts.pressedIn);
        assertTrue(result.toString(), result.optBoolean("ok") && result.optString("say").contains("사랑하게 될 거야") && !result.optString("say").contains("입춘"));
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("‘사랑하게 될 거야’ 줄을 누름"));
    }
    /**
     * 2026-12-05 12:37 (펼친 폴드, 길안내 중): "유튜브 뮤직으로 한노로 사랑하게 될 거야 틀어 줘" opened YouTube Music beside the map
     * ("옆에 adjacent(홈에서)"), left its results page as it was and said "재생 확인 안 됨 · 6.2초"; the same words again opened it
     * full and its row was pressed. Beside the map the row is pressed too, and the map stays beside it.
     */
    @Test public void besideTheMapTheResultsRowIsPressedToo() throws Exception {
        installMusic();
        parts.front = NMAP; parts.wide = true;
        parts.looks.add(music("오늘은 잠에 들 거예요", NowPlaying.PAUSED));
        parts.rows = results("재생"); parts.rowPlays = music("사랑하게 될 거야", NowPlaying.PLAYING); parts.press = "";
        JSONObject result = play(PlayRequest.of("유튜브 뮤직으로 한노로 사랑하게 될 거야 틀어 줘"));
        assertEquals("opened beside the map", 1, parts.besides.size());
        assertEquals("the row pressed in YouTube Music · " + app.store().phoneLogText(), List.of(PlayRequest.YOUTUBE_MUSIC), parts.pressedIn);
        assertTrue(result.toString(), result.optBoolean("ok") && result.optString("say").contains("사랑하게 될 거야"));
        assertEquals("the map stays beside it", "네이버 지도", result.optString("beside"));
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("‘사랑하게 될 거야’ 줄을 누름") && app.store().phoneLogText().contains("재생 확인"));
    }
    /**
     * 01:36: "입춘 말고 사랑하게 될 거야 들어줘" with 입춘 playing: the top card said 일시중지, so "‘재생’ 버튼을 못 찾았어요". The row is
     * there, and pressed; YouTube Music, as said before 말고, stays the player.
     */
    @Test public void withAnotherSongPlayingTheRowAskedIsStillFound() throws Exception {
        installMusic();
        parts.front = PlayRequest.YOUTUBE_MUSIC;
        parts.looks.add(music("입춘", NowPlaying.PLAYING));
        parts.rows = results("일시중지"); parts.rowPlays = music("사랑하게 될 거야", NowPlaying.PLAYING);
        PlayRequest asked = PlayRequest.of("유튜브 뮤직에서 입춘 말고 사랑하게 될 거야 들어줘");
        assertEquals(PlayRequest.YOUTUBE_MUSIC, asked.app);
        assertEquals("사랑하게 될 거야", asked.query);
        JSONObject result = play(asked);
        assertEquals(List.of(PlayRequest.YOUTUBE_MUSIC), parts.pressedIn);
        assertTrue(result.toString(), result.optBoolean("ok") && result.optString("say").contains("‘사랑하게 될 거야’ 틀었어요"));
    }
    /**
     * The top card's 재생 was what could be pressed (the rows not read yet) and played 입춘: it is not taken for the song asked.
     * The row is looked for and pressed; with no row, it says what plays and that the song was not found, never "틀었어요".
     */
    @Test public void anotherSongPlayedIsNotCalledTheOneAsked() throws Exception {
        installMusic();
        parts.front = PlayRequest.YOUTUBE_MUSIC;
        parts.looks.add(music("오늘은 잠에 들 거예요", NowPlaying.PAUSED));
        parts.press = ""; parts.pressedPlays = music("입춘", NowPlaying.PLAYING);
        parts.rowsAfter = results("일시중지"); parts.rowPlays = music("사랑하게 될 거야", NowPlaying.PLAYING);
        JSONObject result = play(PlayRequest.of("유튜브 뮤직에서 한노로 사랑하게 될 거야 틀어 줘"));
        assertEquals("the 재생, then the row", List.of(PlayRequest.YOUTUBE_MUSIC, PlayRequest.YOUTUBE_MUSIC), parts.pressedIn);
        assertEquals(List.of("한노로 사랑하게 될 거야"), parts.rowsAsked);
        assertTrue(result.toString(), result.optBoolean("ok") && result.optString("say").contains("사랑하게 될 거야"));
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("다른 곡 ‘입춘’이 나와서 ‘사랑하게 될 거야’ 줄을 누름"));

        parts = new Fake(); MediaPlay.parts = parts;
        parts.front = PlayRequest.YOUTUBE_MUSIC;
        parts.looks.add(music("오늘은 잠에 들 거예요", NowPlaying.PAUSED));
        parts.press = ""; parts.pressedPlays = music("입춘", NowPlaying.PLAYING);
        JSONObject wrong = play(PlayRequest.of("유튜브 뮤직에서 한노로 사랑하게 될 거야 틀어 줘"));
        assertFalse(wrong.toString(), wrong.optBoolean("ok"));
        assertTrue(wrong.optString("say"), wrong.optString("say").contains("찾지 못했어요") && wrong.optString("say").contains("입춘") && !wrong.optString("say").contains("틀었어요"));
    }

    /**
     * 2026-12-06 23:29 (폰 기록, 음성조작 · Scribe): "한로로 노래 틀어줘" came as "한으로 노래 틀어줘"; YouTube Music's
     * play-from-search opened its home and searched nothing, "재생 확인 안 됨". Now the misheard name is put right by the singers
     * he listens to (a search for the words as heard finds nothing called 한으로), and YouTube Music opens the singer's own list
     * by its address; a song asked opens with her list after it; a real word with results of its own stays; nothing found is
     * the play-from-search as before.
     */
    @Test public void aMisheardSingerPlaysHerListInYouTubeMusicByItsAddress() throws Exception {
        installMusic();
        parts.front = "";
        parts.names = List.of("한로로", "입춘", "이찬혁", "춤");
        parts.videos = List.of(new MyTube.Video("hanroro0001", "한로로 (HANRORO) - 입춘 Official MV", "한로로", "", "3:52", "", ""),
            new MyTube.Video("other000001", "비 오는 날 듣기 좋은 노래", "플레이리스트", "", "1:02:00", "", ""));
        String list = "OLAK5uy_hanroro_songs01";
        parts.found = dev.jun.gyeot.core.YtMusicArtist.found(new dev.jun.gyeot.core.YtMusicArtist.Songs("한로로", list, false,
            List.<String[]>of(new String[] {"hanroro0001", "입춘", "한로로"}, new String[] {"hanroro0002", "사랑하게 될 거야", "한로로"}), false),
            List.<String[]>of(new String[] {"other000001", "비 오는 날 듣기 좋은 노래", "플레이리스트"}), "");
        parts.looks.add(music("춤 (Vocal. 신세휘)", "이찬혁", NowPlaying.PAUSED));
        parts.looks.add(music("춤 (Vocal. 신세휘)", "이찬혁", NowPlaying.PAUSED));
        parts.looks.add(music("입춘", "한로로", NowPlaying.PLAYING));
        JSONObject result = play(new PlayRequest("", "한으로 노래"));
        List<Intent> opened = started();
        assertFalse("something opened", opened.isEmpty());
        assertEquals("YouTube Music", PlayRequest.YOUTUBE_MUSIC, opened.get(0).getPackage());
        assertEquals("her list by its address", Intent.ACTION_VIEW, opened.get(0).getAction());
        assertEquals("https://music.youtube.com/watch?list=" + list, String.valueOf(opened.get(0).getData()));
        assertEquals("YouTube Music's 찾기 was asked for the name put right", List.of("한로로 노래"), parts.finds);
        assertTrue(result.toString(), result.optBoolean("ok") && result.optBoolean("playing"));
        assertTrue(result.optString("say"), result.optString("say").contains("입춘") && !result.optString("say").contains("춤"));
        String log = app.store().phoneLogText();
        assertTrue(log, log.contains("들은 이름 고침 · ‘한으로’ → ‘한로로’") && log.contains("한로로 노래 전체") && log.contains("곡 주소") && log.contains("재생 확인"));
        assertFalse("no results page to press: " + log, log.contains("‘재생’을 못 누름"));

        // A song of hers: the song by its address with her list after it.
        looks(); parts.finds.clear(); started();
        parts.looks.add(music("입춘", "한로로", NowPlaying.PAUSED));
        parts.looks.add(music("입춘", "한로로", NowPlaying.PAUSED));
        parts.looks.add(music("사랑하게 될 거야", "한로로", NowPlaying.PLAYING));
        result = play(new PlayRequest("", "한로로 사랑하게 될 거야"));
        opened = started();
        assertEquals("https://music.youtube.com/watch?v=hanroro0002&list=" + list, String.valueOf(opened.get(0).getData()));
        assertTrue(result.toString(), result.optBoolean("playing") && result.optString("say").contains("사랑하게 될 거야"));

        // A real word with results of its own (songs called 하늘로) is not put right.
        looks(); parts.finds.clear(); started();
        parts.videos = List.of(new MyTube.Video("sky00000001", "하늘로 (Official Audio)", "어느 가수", "", "3:30", "", ""));
        parts.found = dev.jun.gyeot.core.YtMusic.found(List.<String[]>of(new String[] {"sky00000001", "하늘로", "어느 가수"}), "");
        parts.looks.add(music("입춘", "한로로", NowPlaying.PAUSED));
        parts.looks.add(music("입춘", "한로로", NowPlaying.PAUSED));
        parts.looks.add(music("하늘로", "어느 가수", NowPlaying.PLAYING));
        result = play(new PlayRequest("", "하늘로 노래"));
        assertEquals("the words as heard", List.of("하늘로 노래"), parts.finds);
        assertEquals("https://music.youtube.com/watch?v=sky00000001", String.valueOf(started().get(0).getData()));
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("‘하늘로 노래’ 그대로"));

        // Nothing found: the play-from-search, as before.
        looks(); parts.finds.clear(); started();
        parts.found = null;
        parts.looks.add(music("하늘로", "어느 가수", NowPlaying.PAUSED));
        parts.looks.add(music("밤양갱", "비비", NowPlaying.PLAYING));
        play(new PlayRequest("", "밤양갱"));
        assertEquals(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, started().get(0).getAction());
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("틀 곡을 못 찾아 찾아 틀기로"));
    }
}
