package dev.jun.gyeot;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.provider.Settings;
import android.webkit.WebResourceResponse;
import dev.jun.gyeot.core.YtMusic;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * The LP page with 준's YouTube Music (준: "우측페이지 lp 카세트를 유튜브 뮤직과 연동시켜줘", "나의 구독중인 유튜브 뮤직을"): the page's
 * /__gyeot/ytm/… routes (PieceExtras → YtMusicLink) read YouTube Music's own media session (a session made here stands for
 * it) and send its transport controls the page's keys; without 알림 접근 or without the app they say so with the one tap
 * that fixes it; the VOLUME knob is the media volume; and while the page shows YouTube Music, LpService shows no second media
 * notification and the app takes no audio focus (LpMedia), even when the page's own music was playing a moment before. The
 * page side is tests/browser/vinyl_ytm.test.js; the rules tools/YtMusicRegression.java.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LpYtMusicTests {
    Context app;
    final List<Intent> opened = new ArrayList<>();
    final List<String> sent = new ArrayList<>();
    /** Starts sent through the session, and whether the session takes them (the test's YouTube Music then plays). */
    final List<String> startsSent = new ArrayList<>();
    boolean sessionTakesStarts;

    @Before public void setUp() { app = RuntimeEnvironment.getApplication(); LpMedia.reset(); YtMusicLink.reset(); }
    @After public void tearDown() { YtMusicLink.reset(); LpMedia.reset(); }

    JSONObject ask(String path) throws Exception {
        WebResourceResponse r = PieceExtras.handle(app, LpPlaybackTests.get(path), opened::add);
        assertEquals(path, 200, r.getStatusCode());
        try (InputStream in = r.getData()) { ByteArrayOutputStream o = new ByteArrayOutputStream(); in.transferTo(o); return new JSONObject(o.toString(StandardCharsets.UTF_8)); }
    }
    /** The page asks twice: the first starts the watch on the media thread, the second reads what it found. */
    JSONObject state() throws Exception { ask("ytm/state"); YtMusicLink.settle(); YtMusicLink.settle(); return ask("ytm/state"); }

    /** A phone whose YouTube Music has this session (null: none), installed or not, with or without 알림 접근. */
    void phone(MediaController session, boolean installed, boolean access, List<MediaSession.QueueItem> queue) {
        YtMusicLink.parts = new YtMusicLink.Parts() {
            @Override MediaController controller(Context c) { if (!access) throw new SecurityException("no listener"); return session; }
            @Override AutoCloseable watch(Context c, Handler on, Runnable changed) { if (!access) throw new SecurityException("no listener"); return () -> {}; }
            @Override boolean installed(Context c) { return installed; }
            @Override android.content.ComponentName browseService(Context c) { return null; }
            @Override List<MediaSession.QueueItem> queue(MediaController c) { return queue; }
            @Override CharSequence queueTitle(MediaController c) { return "좋아요 표시한 음악"; }
            @Override void transport(MediaController c, String cmd, long ms, long id) { sent.add(cmd + (cmd.equals("seek") ? " " + ms : cmd.equals("queue") ? " " + id : "")); }
            @Override boolean mayHear(Context c) { return false; }
            @Override void playFrom(MediaController c, String kind, String what) {
                startsSent.add(kind + " " + what);
                if (!sessionTakesStarts) return;   // (YouTube Music quietly ignoring a caller it does not know)
                shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_URI)
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f, android.os.SystemClock.elapsedRealtime()).build());
                YtMusicLink.publish();
            }
            @Override void mediaButton(Context c, int code) { sent.add("button " + code); super.mediaButton(c, code); }
        };
    }
    MediaController ytm(int state, long actions) {
        MediaController c = new MediaController(app, new MediaSession(app, "ytm-test").getSessionToken());
        shadowOf(c).setPackageName(YtMusic.PACKAGE);
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(actions).setActiveQueueItemId(12).setState(state, 61_000, 1f, android.os.SystemClock.elapsedRealtime()).build());
        Bitmap art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); art.eraseColor(Color.rgb(212, 73, 91));
        shadowOf(c).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "밤편지").putString(MediaMetadata.METADATA_KEY_ARTIST, "아이유")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Palette").putLong(MediaMetadata.METADATA_KEY_DURATION, 233_000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art).build());
        return c;
    }
    static List<MediaSession.QueueItem> queue() {
        List<MediaSession.QueueItem> q = new ArrayList<>();
        String[] titles = {"좋은 날", "밤편지", "Love wins all"};
        for (int i = 0; i < 3; i++) q.add(new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId("m" + i).setTitle(titles[i]).setSubtitle("아이유").build(), 11 + i));
        return q;
    }

    @Test public void theActionBitsAreAndroids() {
        assertEquals(PlaybackState.ACTION_STOP, YtMusic.STOP); assertEquals(PlaybackState.ACTION_PAUSE, YtMusic.PAUSE); assertEquals(PlaybackState.ACTION_PLAY, YtMusic.PLAY);
        assertEquals(PlaybackState.ACTION_SKIP_TO_PREVIOUS, YtMusic.PREVIOUS); assertEquals(PlaybackState.ACTION_SKIP_TO_NEXT, YtMusic.NEXT); assertEquals(PlaybackState.ACTION_SEEK_TO, YtMusic.SEEK);
        assertEquals(PlaybackState.ACTION_PLAY_PAUSE, YtMusic.PLAY_PAUSE); assertEquals(PlaybackState.ACTION_PLAY_FROM_MEDIA_ID, YtMusic.FROM_MEDIA_ID);
        assertEquals(PlaybackState.ACTION_PLAY_FROM_SEARCH, YtMusic.FROM_SEARCH); assertEquals(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM, YtMusic.QUEUE_ITEM); assertEquals(PlaybackState.ACTION_PLAY_FROM_URI, YtMusic.FROM_URI);
        assertEquals(PlayRequestPackage.YTM, YtMusic.PACKAGE);
    }
    /** (the package the voice assistant's 찾아 틀기 plays YouTube Music in: the same app) */
    static final class PlayRequestPackage { static final String YTM = dev.jun.gyeot.core.PlayRequest.YOUTUBE_MUSIC; }

    /** Without 알림 접근 the page gets one line and its fix, and the fix's one tap opens that permission's own screen. */
    @Test public void withoutNotificationAccessOneLineAndOneTap() throws Exception {
        phone(null, true, false, null);
        JSONObject s = state();
        assertFalse(s.toString(), s.getBoolean("access"));
        assertEquals("notices", s.getString("fix"));
        assertTrue(s.getString("line"), s.getString("line").contains("알림 접근"));
        assertFalse(s.getBoolean("playing"));
        ask("ytm/allow");
        assertEquals(1, opened.size());
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, opened.get(0).getAction());
        assertTrue(opened.get(0).getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME).endsWith("NoticeListener"));
        assertFalse("a key with no session is not sent", ask("ytm/do?c=play").getBoolean("ok"));
    }

    /** Without the app: the Play Store, at its page. */
    @Test public void withoutTheAppThePlayStore() throws Exception {
        phone(null, false, true, null);
        JSONObject s = state();
        assertEquals("store", s.getString("fix"));
        assertTrue(s.getString("line").contains("없어요"));
        ask("ytm/store");
        assertEquals(1, opened.size());
        assertTrue(opened.get(0).getData().toString(), opened.get(0).getData().toString().contains("id=" + YtMusic.PACKAGE));
    }

    /** Its session on the page (track, place, playing, queue, picture) and the page's keys to its transport controls. */
    @Test public void itsSessionIsShownAndDriven() throws Exception {
        long all = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
            | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM;
        MediaController c = ytm(PlaybackState.STATE_PLAYING, all);
        phone(c, true, true, queue());
        JSONObject s = state();
        assertTrue(s.toString(), s.getBoolean("session"));
        assertEquals("밤편지", s.getString("title")); assertEquals("아이유", s.getString("artist")); assertEquals("Palette", s.getString("album"));
        assertTrue(s.getBoolean("playing"));
        assertEquals(233.0, s.getDouble("dur"), 0.01);
        assertTrue("its place: " + s.getDouble("pos"), Math.abs(s.getDouble("pos") - 61) < 2);
        assertEquals(3, s.getJSONArray("queue").length());
        assertEquals("the playing item's place in it", 1, s.getInt("at"));
        assertEquals("좋아요 표시한 음악", s.getString("qtitle"));
        assertEquals("", s.getString("line"));
        String art = s.getString("art");
        assertFalse("its picture kept", art.isEmpty());
        WebResourceResponse pic = PieceExtras.handle(app, LpPlaybackTests.get("ytm/art?v=" + art), opened::add);
        assertEquals(200, pic.getStatusCode()); assertEquals("image/jpeg", pic.getMimeType());
        assertEquals("another key: nothing", 404, PieceExtras.handle(app, LpPlaybackTests.get("ytm/art?v=nope"), opened::add).getStatusCode());
        // the keys
        assertTrue(ask("ytm/do?c=pause").getBoolean("ok"));
        ask("ytm/do?c=next"); ask("ytm/do?c=prev"); ask("ytm/do?c=seek&ms=90000"); ask("ytm/do?c=queue&id=13"); ask("ytm/do?c=stop"); ask("ytm/do?c=toggle");
        assertFalse("anything else is not sent", ask("ytm/do?c=rm").getBoolean("ok"));
        YtMusicLink.settle();
        assertEquals("■ is a pause even where it could stop (its stop ends the session: ▶ had nothing to resume)",
            List.of("pause", "next", "previous", "seek 90000", "queue 13", "pause", "pause"), sent);
        // a session that cannot stop is paused by ■
        sent.clear();
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(PlaybackState.STATE_PAUSED, 61_000, 0f).build());
        YtMusicLink.publish(); YtMusicLink.settle();
        ask("ytm/do?c=stop"); ask("ytm/do?c=toggle"); YtMusicLink.settle();
        assertEquals(List.of("pause", "play"), sent);
        assertFalse(ask("ytm/state").getBoolean("playing"));
    }

    /**
     * The watch let go (30 s without an ask: YouTube Music or the screen off for a while, or a new process): the page's first
     * ask after it is answered from YouTube Music's session as it is, not "nothing there" from the watch that let go (the
     * record went down and up again, the bar said "쉬고 있어요", and a key in that second was dropped or opened 틀기 ⌄).
     */
    @Test public void theFirstAnswerAfterTheWatchLetGoIsItsSessionNow() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PAUSE), true, true, null);
        assertTrue(state().getBoolean("session"));
        YtMusicLink.letGo();
        JSONObject first = ask("ytm/state");
        assertTrue("the first answer after the watch let go: " + first, first.getBoolean("session"));
        assertTrue(first.getBoolean("playing"));
        assertEquals("밤편지", first.getString("title"));
        assertEquals("", first.getString("line"));
        // and a key as the first ask goes to the session
        YtMusicLink.letGo();
        JSONObject k = ask("ytm/do?c=pause");
        assertTrue("a key right after the watch let go is sent: " + k, k.getBoolean("ok"));
        YtMusicLink.settle();
        assertEquals(List.of("pause"), sent);
    }
    /** A fresh process (nothing read yet) asked first: the same. */
    @Test public void theFirstAnswerInANewProcessIsItsSessionNow() throws Exception {
        phone(ytm(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY_PAUSE), true, true, null);
        JSONObject first = ask("ytm/state");
        assertTrue(first.toString(), first.getBoolean("session"));
        assertEquals("", first.getString("line"));
    }

    /**
     * ▶ with no session (■ in its app, its notification swiped, the app closed in the background): a play key to YouTube Music
     * itself, which resumes what it had; not sent to another app, and nothing without 알림 접근 (tested above).
     */
    @Test public void playWithNoSessionIsAPlayKeyToYoutubeMusic() throws Exception {
        phone(null, true, true, null);
        JSONObject s = state();
        assertFalse(s.getBoolean("session"));
        JSONObject k = ask("ytm/do?c=play");
        assertTrue(k.toString(), k.getBoolean("ok"));
        assertEquals("button", k.getString("how"));
        List<Intent> keys = new ArrayList<>();
        for (Intent i : shadowOf((android.app.Application) app).getBroadcastIntents()) if (Intent.ACTION_MEDIA_BUTTON.equals(i.getAction())) keys.add(i);
        assertEquals("down and up", 2, keys.size());
        for (Intent i : keys) {
            assertEquals("to YouTube Music only", YtMusic.PACKAGE, i.getPackage());
            assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY, ((android.view.KeyEvent) i.getParcelableExtra(Intent.EXTRA_KEY_EVENT)).getKeyCode());
        }
        assertFalse("no other key goes to an app with no session", ask("ytm/do?c=next").getBoolean("ok"));
    }

    /**
     * 좋아요 표시한 음악 sent through the session (it says it takes an address): when nothing new plays within a few seconds (it
     * ignored this app), his app opens the address instead, 폰 기록 says so and the page is told; when it plays, nothing more.
     */
    @Test public void aStartTheSessionIgnoresFallsBackToHisApp() throws Exception {
        phone(ytm(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_URI | PlaybackState.ACTION_PLAY_FROM_SEARCH), true, true, null);
        int said0 = state().getInt("saidN");
        JSONObject r = ask("ytm/start?key=liked");
        assertEquals("session", r.getString("how"));
        YtMusicLink.settle();
        assertEquals(List.of("uri https://music.youtube.com/watch?list=LM"), startsSent);
        assertTrue("nothing opened yet", opened.isEmpty());
        waitOut();
        assertEquals("his app opens it instead", 1, opened.size());
        assertEquals(Intent.ACTION_VIEW, opened.get(0).getAction());
        assertEquals(YtMusic.PACKAGE, opened.get(0).getPackage());
        assertEquals("https://music.youtube.com/watch?list=LM", opened.get(0).getDataString());
        JSONObject s = ask("ytm/state");
        assertEquals("the page is told once", said0 + 1, s.getInt("saidN"));
        assertTrue(s.getString("said"), s.getString("said").contains("앱에서 열어요"));
    }
    @Test public void aStartTheSessionTakesIsLeftAlone() throws Exception {
        sessionTakesStarts = true;
        phone(ytm(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_URI), true, true, null);
        int said0 = state().getInt("saidN");
        assertEquals("session", ask("ytm/start?key=supermix").getString("how"));
        YtMusicLink.settle();
        waitOut();
        assertTrue("nothing opened: it plays " + opened, opened.isEmpty());
        assertEquals(said0, ask("ytm/state").getInt("saidN"));
    }
    /** Past the check's few seconds on Robolectric's clock (the media thread's delayed looks run as it moves). */
    void waitOut() {
        for (int i = 0; i < 20; i++) {
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(400));
            YtMusicLink.settle();
        }
        shadowOf(android.os.Looper.getMainLooper()).idle();
        YtMusicLink.settle();
    }

    /** The VOLUME knob: the phone's media volume, and the page reads it back. */
    @Test public void theVolumeKnobIsTheMediaVolume() throws Exception {
        AudioManager a = app.getSystemService(AudioManager.class);
        int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        JSONObject v = ask("ytm/volume?v=0.5");
        assertEquals(Math.round(0.5 * max), a.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(YtMusic.volumeOf(a.getStreamVolume(AudioManager.STREAM_MUSIC), max), v.getDouble("vol"), 1e-9);
    }

    /**
     * While the page shows YouTube Music (src=ytm), LpService shows no second media notification and the app takes no focus:
     * the page's own music playing a moment before loses both at once, and a page that starts on YouTube Music starts neither.
     */
    @Test public void youtubeMusicOnThePageNeverDoubleNotifies() throws Exception {
        LpPlaybackTests t = new LpPlaybackTests(); t.app = app;
        // the page's own record playing: its notification and the focus, as before
        t.say("playing=1&title=a&artist=b&album=Tidewater%20Hours&hidden=0&deck=lp");
        Intent show = shadowOf((android.app.Application) app).getNextStartedService();
        assertNotNull(show);
        LpService svc = Robolectric.buildService(LpService.class, show).create().startCommand(0, 1).get();
        assertTrue(LpService.running()); assertTrue(LpMedia.holdsFocus()); assertTrue(LpMedia.playing());
        // 유튜브 뮤직 chosen (YouTube Music playing with its own notification): ours goes, the focus is let go
        t.say("playing=1&title=%EB%B0%A4%ED%8E%B8%EC%A7%80&artist=%EC%95%84%EC%9D%B4%EC%9C%A0&album=YouTube%20Music&hidden=0&deck=lp&src=ytm");
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse("no notification of ours over YouTube Music's", LpService.running());
        assertFalse("no focus taken from it", LpMedia.holdsFocus());
        assertFalse("퍼레 hears YouTube Music's own session, not the page's", LpMedia.playing());
        NotificationCheck.none(app);
        // said again every 2 s while YouTube Music plays: still nothing
        t.say("playing=1&title=x&artist=&album=YouTube%20Music&hidden=1&deck=tape&src=ytm");
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNull(shadowOf((android.app.Application) app).getNextStartedService());
        assertFalse(LpMedia.holdsFocus());
        svc.onDestroy();
    }
    /** A fresh page opening on YouTube Music: no service started at all. */
    @Test public void aPageOpeningOnYoutubeMusicStartsNoService() throws Exception {
        LpPlaybackTests t = new LpPlaybackTests(); t.app = app;
        t.say("playing=1&title=a&artist=b&album=YouTube%20Music&hidden=0&deck=lp&src=ytm");
        assertNull(shadowOf((android.app.Application) app).getNextStartedService());
        assertFalse(LpMedia.holdsFocus()); assertFalse(LpService.running());
        assertTrue(LpMedia.state().ytm());
    }
    /** The LP notification is not among the ones shown. */
    static final class NotificationCheck {
        static void none(Context c) {
            for (android.service.notification.StatusBarNotification n : c.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
                if (n.getId() == LpService.NOTIFICATION && (n.getNotification().flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) fail("the LP notification is still up");
        }
    }

    /** Locked: nothing of his music (the state, the picture, the menu) but the keys, as the lock screen's own media controls. */
    @Test public void lockedItSaysNothingButTakesKeys() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY_PAUSE), true, true, null);
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(true);
        JSONObject s = ask("ytm/state");
        assertTrue(s.optBoolean("locked")); assertFalse(s.toString().contains("밤편지"));
        assertTrue(ask("ytm/menu").optBoolean("locked"));
        state(); // (the watch is on: a key goes)
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(false);
        state();
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(true);
        assertTrue(ask("ytm/do?c=pause").getBoolean("ok"));
        YtMusicLink.settle();
        assertEquals(List.of("pause"), sent);
    }
}
