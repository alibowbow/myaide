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
    final List<String> namedSearches = new ArrayList<>();
    java.util.function.Consumer<JSONObject> namedResult;
    int returnedToDeck;
    /** The test's YouTube Music moving: its queue (by index), whether it takes skipToQueueItem, skips, a media id. */
    List<MediaSession.QueueItem> moving; boolean takesQueueItem, takesSkips, takesMediaId; long movingActions;
    /** How late its song's words come after its playback state says the new item; how long a start by media id takes to load. */
    long wordsLagMs, mediaLoadMs;
    /**
     * YouTube Music's queue as 준's phone showed it (12/6 04:30 녹화): a window that starts at the playing song, its ids kept or
     * (renumbered) counted afresh from 0 at each song, and while it skips (skipGapMs) no active item for a moment. cursor: the
     * playing song's place in moving.
     */
    boolean windowed, renumbered; long skipGapMs; int cursor = -1;
    /** 찾기: what YouTube's search finds, the artist YouTube Music finds for the words (null: none; artistFails: no answer). */
    List<dev.jun.gyeot.core.MyTube.Video> searchFinds = List.of();
    dev.jun.gyeot.core.YtMusicArtist.Songs artistFinds; boolean artistFails;
    final List<String> artistAsked = java.util.Collections.synchronizedList(new ArrayList<>());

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
            @Override List<MediaSession.QueueItem> queue(MediaController c) {
                if (!windowed || cursor < 0) return queue;
                List<MediaSession.QueueItem> w = new ArrayList<>();
                for (int i = cursor; i < moving.size(); i++) w.add(renumbered ? new MediaSession.QueueItem(moving.get(i).getDescription(), i - cursor) : moving.get(i));
                return w;
            }
            @Override CharSequence queueTitle(MediaController c) { return "좋아요 표시한 음악"; }
            @Override void transport(MediaController c, String cmd, long ms, long id) {
                sent.add(cmd + (cmd.equals("seek") ? " " + ms : cmd.equals("queue") ? " " + id : ""));
                if (moving == null) return;
                int at = -1; long active = c.getPlaybackState().getActiveQueueItemId();
                for (int i = 0; i < moving.size(); i++) if (moving.get(i).getQueueId() == active) at = i;
                if (windowed) at = cursor;
                if (cmd.equals("queue") && takesQueueItem) for (int i = 0; i < moving.size(); i++) { if (moving.get(i).getQueueId() == id) move(c, i); }
                if (cmd.equals("next") && takesSkips && at + 1 < moving.size()) {
                    int to = at + 1;
                    if (skipGapMs <= 0) move(c, to);
                    else {
                        // (skipping: no active item for a moment, so the session shares no queue the page can mark)
                        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(movingActions).setActiveQueueItemId(MediaSession.QueueItem.UNKNOWN_ID)
                            .setState(PlaybackState.STATE_SKIPPING_TO_NEXT, 0, 1f, android.os.SystemClock.elapsedRealtime()).build());
                        YtMusicLink.publish();
                        new Handler(android.os.Looper.myLooper()).postDelayed(() -> move(c, to), skipGapMs);
                    }
                }
                // previous past the first seconds of a song is "this song again" (Media3, as YouTube Music's player)
                if (cmd.equals("previous") && takesSkips && at > 0) { if (c.getPlaybackState().getPosition() > 3000) place(c, active, 0); else move(c, at - 1); }
                if (cmd.equals("seek")) place(c, active, ms);
            }
            @Override boolean mayHear(Context c) { return false; }
            @Override void playFrom(MediaController c, String kind, String what) {
                startsSent.add(kind + " " + what);
                if (moving != null && kind.equals("id") && takesMediaId) for (int i = 0; i < moving.size(); i++) {
                    if (!what.equals(moving.get(i).getDescription().getMediaId())) continue;
                    int to = i;
                    if (mediaLoadMs > 0) new Handler(android.os.Looper.myLooper()).postDelayed(() -> move(c, to), mediaLoadMs); else move(c, to);
                    return;
                }
                if (!sessionTakesStarts) return;   // (YouTube Music quietly ignoring a caller it does not know)
                shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_URI)
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f, android.os.SystemClock.elapsedRealtime()).build());
                YtMusicLink.publish();
            }
            @Override void mediaButton(Context c, int code) { sent.add("button " + code); super.mediaButton(c, code); }
            @Override List<dev.jun.gyeot.core.MyTube.Video> search(String words) { return searchFinds; }
            @Override void search(Context c, String words, java.util.function.Consumer<JSONObject> done) {
                namedSearches.add(words); namedResult = done;
            }
            @Override String comeBack(Context c) { returnedToDeck++; return "app"; }
            @Override dev.jun.gyeot.core.YtMusicArtist.Songs artist(String words) throws java.io.IOException {
                artistAsked.add(words);
                if (artistFails) throw new java.io.IOException("유튜브 뮤직이 search에 HTTP 400로 답함");
                return artistFinds;
            }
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
    /** The test's YouTube Music on the queue's item i: its active id, its words, playing. */
    void move(MediaController c, int i) {
        MediaSession.QueueItem it = moving.get(i);
        cursor = i;
        // (its queue starting afresh at the new song, told as YouTube Music tells it: onQueueChanged)
        if (windowed) { List<MediaSession.QueueItem> w = YtMusicLink.parts.queue(c); for (MediaController.Callback cb : shadowOf(c).getCallbacks()) cb.onQueueChanged(w); }
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(movingActions).setActiveQueueItemId(windowed && renumbered ? 0 : it.getQueueId())
            .setState(PlaybackState.STATE_PLAYING, 0, 1f, android.os.SystemClock.elapsedRealtime()).build());
        Runnable words = () -> {
            shadowOf(c).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, it.getDescription().getTitle().toString())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, it.getDescription().getSubtitle() == null ? "아이유" : it.getDescription().getSubtitle().toString())
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000).build());
            YtMusicLink.publish();
        };
        if (wordsLagMs > 0) { YtMusicLink.publish(); new Handler(android.os.Looper.myLooper()).postDelayed(words, wordsLagMs); } else words.run();
    }
    /** The test's YouTube Music at a place in the item it plays (a seek, or previous taken as "this song again"). */
    void place(MediaController c, long active, long ms) {
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(movingActions).setActiveQueueItemId(active)
            .setState(PlaybackState.STATE_PLAYING, ms, 1f, android.os.SystemClock.elapsedRealtime()).build());
        YtMusicLink.publish();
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

    @Test public void namedLpStartsImmediatelyAndOnlyReturnsAfterTheRequestedTrack() throws Exception {
        phone(ytm(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY_FROM_SEARCH), true, true, null);
        int said0 = state().getInt("saidN");
        assertEquals("app", ask("ytm/start?q=" + Uri.encode("한로로의 입춘")).getString("how"));
        assertEquals(List.of("한로로의 입춘"), namedSearches);
        YtMusicLink.settle();
        assertTrue("skip the advertised but ignored session search", startsSent.isEmpty());
        java.util.function.Consumer<JSONObject> older = namedResult;
        ask("ytm/start?q=" + Uri.encode("한로로 입춘"));
        JSONObject success = new JSONObject().put("ok", true).put("checked", true).put("started", true)
            .put("playing", true).put("title", "입춘");
        older.accept(success);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("a newer choice invalidates the old result", 0, returnedToDeck);
        namedResult.accept(new JSONObject().put("ok", false).put("checked", true).put("started", true)
            .put("playing", true).put("title", "다른 곡").put("say", "요청한 곡은 확인되지 않았어요"));
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("a different track playing is not success", 0, returnedToDeck);
        assertEquals(said0 + 1, ask("ytm/state").getInt("saidN"));
        ask("ytm/start?q=" + Uri.encode("한로로 입춘"));
        namedResult.accept(success);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(1, returnedToDeck);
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
    /**
     * 찾기 by an artist's name (준: "한로로 노래 가져오기 … 다른게 유튜브뮤직 알고리즘으로 같이 들어가버려"): her songs first, ≡ all
     * of them and each with her list after it, then the search's; a song of hers starts with her list after it (the session's
     * play-from-uri, his app with the same address when it ignores it); no artist or no answer: the search's rows as before.
     */
    @Test public void anArtistsNameFindsHerSongsAsHerList() throws Exception {
        phone(ytm(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_URI | PlaybackState.ACTION_PLAY_FROM_SEARCH), true, true, null);
        searchFinds = List.of(new dev.jun.gyeot.core.MyTube.Video("CCCCCCCCCC1", "입춘 라이브", "KBS Kpop", "", "", "", ""),
            new dev.jun.gyeot.core.MyTube.Video("BBBBBBBBB00", "입춘 (Official Audio)", "한로로 - Topic", "", "", "", ""));
        artistFinds = new dev.jun.gyeot.core.YtMusicArtist.Songs("한로로", "OLAK5uy_hanroroSongs01", false,
            List.of(new String[] {"BBBBBBBBB00", "입춘", "한로로"}, new String[] {"BBBBBBBBB01", "0+0", "한로로"}), false);
        state();
        org.json.JSONArray items = ask("ytm/find?q=" + Uri.encode("한로로")).getJSONArray("items");
        assertEquals(List.of("한로로"), artistAsked);
        assertEquals("≡ all, her two, the search's one not among hers: " + items, 4, items.length());
        assertEquals("l:OLAK5uy_hanroroSongs01", items.getJSONObject(0).getString("key"));
        assertEquals("한로로 노래 전체", items.getJSONObject(0).getString("title"));
        assertEquals("a:BBBBBBBBB00.OLAK5uy_hanroroSongs01", items.getJSONObject(1).getString("key"));
        assertEquals("v:CCCCCCCCCC1", items.getJSONObject(3).getString("key"));
        assertEquals("sent nothing to the session yet", List.of(), startsSent);

        assertEquals("session", ask("ytm/start?key=" + Uri.encode("a:BBBBBBBBB01.OLAK5uy_hanroroSongs01")).getString("how"));
        YtMusicLink.settle();
        assertEquals(List.of("uri https://music.youtube.com/watch?v=BBBBBBBBB01&list=OLAK5uy_hanroroSongs01"), startsSent);
        waitOut();
        assertEquals("ignored: his app opens the same address, her list after the song", 1, opened.size());
        assertEquals("https://music.youtube.com/watch?v=BBBBBBBBB01&list=OLAK5uy_hanroroSongs01", opened.get(0).getDataString());
        assertEquals(YtMusic.PACKAGE, opened.get(0).getPackage());
        sessionTakesStarts = true;
        ask("ytm/start?key=" + Uri.encode("l:OLAK5uy_hanroroSongs01"));
        YtMusicLink.settle();
        assertEquals("uri https://music.youtube.com/watch?list=OLAK5uy_hanroroSongs01", startsSent.get(1));
        assertFalse("a made-up key plays nothing", ask("ytm/start?key=" + Uri.encode("l:x&v=AAAAAAAAAAA")).getBoolean("ok"));

        artistFinds = null;
        items = ask("ytm/find?q=" + Uri.encode("입춘")).getJSONArray("items");
        assertEquals("a song's name: the search's rows as before", 2, items.length());
        assertEquals("v:CCCCCCCCCC1", items.getJSONObject(0).getString("key"));
        artistFails = true;
        JSONObject f = ask("ytm/find?q=" + Uri.encode("한로로"));
        assertEquals("YouTube Music not answering: the search's rows still", 2, f.getJSONArray("items").length());
        assertEquals("", f.getString("why"));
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

    /**
     * 준: "리스트 눌러도 재생이 안돼". YouTube Music took skipToQueueItem without a word (the same song played on); the row still
     * plays: a song at a time towards it, each step seen on the session, and the page marks it only once the session says so.
     */
    @Test public void aRowPlaysWhenYoutubeMusicIgnoresSkipToQueueItem() throws Exception {
        movingActions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
            | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH;
        MediaController c = ytm(PlaybackState.STATE_PLAYING, movingActions);
        List<MediaSession.QueueItem> q = new ArrayList<>(queue());
        q.add(new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId("m3").setTitle("Shopper").setSubtitle("아이유").build(), 14));
        moving = q; takesQueueItem = false; takesSkips = true; takesMediaId = true;
        phone(c, true, true, q);
        assertEquals("밤편지", state().getString("title"));
        assertTrue(ask("ytm/do?c=queue&id=14").getBoolean("ok"));
        waitOut();
        JSONObject s = ask("ytm/state");
        assertEquals("the row plays: " + sent, "Shopper", s.getString("title"));
        assertEquals("marked as the playing one", 3, s.getInt("at"));
        assertEquals("its queue item first, then two songs on, each seen before the next", List.of("queue 14", "next", "next"), sent);
        // skips ignored too: its media id
        sent.clear(); takesSkips = false;
        assertTrue(ask("ytm/do?c=queue&id=11").getBoolean("ok"));
        waitOut();
        s = ask("ytm/state");
        assertEquals("by its media id at last: " + sent + " " + startsSent, "좋은 날", s.getString("title"));
        assertEquals(List.of("queue 11", "seek 0", "previous"), sent);
        assertEquals(List.of("id m0"), startsSent);
        // nothing takes it: one line to the page (and 폰 기록), the playing song left as it was
        sent.clear(); startsSent.clear(); takesMediaId = false;
        int said0 = s.getInt("saidN");
        ask("ytm/do?c=queue&id=13");
        waitOut(); waitOut();
        s = ask("ytm/state");
        assertEquals("좋은 날", s.getString("title"));
        assertEquals("said once", said0 + 1, s.getInt("saidN"));
        assertTrue(s.getString("said"), s.getString("said").contains("Love wins all"));
        assertTrue("and searched for at the end: " + startsSent, startsSent.contains("search Love wins all 아이유"));
    }
    /** A queue YouTube Music does take: one skipToQueueItem, nothing more. */
    @Test public void aRowYoutubeMusicTakesIsOneKey() throws Exception {
        movingActions = PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM;
        MediaController c = ytm(PlaybackState.STATE_PLAYING, movingActions);
        moving = queue(); takesQueueItem = true; takesSkips = true;
        phone(c, true, true, moving);
        state();
        ask("ytm/do?c=queue&id=13");
        waitOut();
        assertEquals("Love wins all", ask("ytm/state").getString("title"));
        assertEquals(List.of("queue 13"), sent);
    }

    /** The test's YouTube Music on 밤편지 (61 s in) with a queue of four, taking what the test says. */
    MediaController rows(boolean queueItem, boolean skips, boolean mediaId) throws Exception {
        movingActions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
            | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH
            | PlaybackState.ACTION_PLAY_FROM_URI | PlaybackState.ACTION_SEEK_TO;
        MediaController c = ytm(PlaybackState.STATE_PLAYING, movingActions);
        List<MediaSession.QueueItem> q = new ArrayList<>(queue());
        q.add(new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId("m3").setTitle("Shopper").setSubtitle("아이유").build(), 14));
        moving = q; takesQueueItem = queueItem; takesSkips = skips; takesMediaId = mediaId;
        phone(c, true, true, q);
        assertEquals("밤편지", state().getString("title"));
        return c;
    }
    /**
     * A row before the playing one, mid-song: YouTube Music takes previous as "this song again" past its first seconds, so the
     * way back starts the song over first and then goes back (it never moved, and a search replaced his queue).
     */
    @Test public void aRowBackMidSongGetsThere() throws Exception {
        rows(false, true, false);
        ask("ytm/do?c=queue&id=11");
        waitOut();
        assertEquals("back one song: " + sent + " " + startsSent, "좋은 날", ask("ytm/state").getString("title"));
        assertEquals(List.of("queue 11", "seek 0", "previous"), sent);
        assertEquals("no search for a row reached by skipping", List.of(), startsSent);
    }
    /** A step that reaches the row before its song's words come: waited out, not taken for a miss (no restart, no search). */
    @Test public void aRowWhoseWordsComeLateIsNotAMiss() throws Exception {
        rows(false, true, true);
        wordsLagMs = 900;
        ask("ytm/do?c=queue&id=13");
        waitOut();
        assertEquals("Love wins all", ask("ytm/state").getString("title"));
        assertEquals(List.of("queue 13", "next"), sent);
        assertEquals("nothing started over it", List.of(), startsSent);
    }
    /**
     * 12/6 04:30 녹화: ‘ㅈㅣㅂ’, the fourth row, stopped one short at ‘올라!’ with "넘어가지 않았어요". YouTube Music's queue starts
     * at the playing song, so after each skip every row's place moved up one, and while it skips it shares no queue for a moment;
     * the walk took the second step's landing for a step the wrong way. Now it goes by the song and the row's place as the queue
     * is now: three songs on, with its ids kept or counted afresh, and the sheet's queue stays up while it skips.
     */
    @Test public void aRowFourDownInAQueueThatStartsAtThePlayingSongIsReached() throws Exception {
        for (boolean renumber : new boolean[]{false, true}) {
            sent.clear(); startsSent.clear(); YtMusicLink.reset();
            movingActions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH;
            MediaController c = ytm(PlaybackState.STATE_PLAYING, movingActions);
            List<MediaSession.QueueItem> q = new ArrayList<>();
            String[][] songs = {{"流線", "Tsuredure Shokan"}, {"섬광", "전지선"}, {"올라!", "단감자"}, {"ㅈㅣㅂ", "한로로"}, {"What I've Done", "Linkin Park"}, {"청산(靑山)", "적란운"}};
            for (int i = 0; i < songs.length; i++) q.add(new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId("v" + i).setTitle(songs[i][0]).setSubtitle(songs[i][1]).build(), 40 + i));
            moving = q; windowed = true; renumbered = renumber; skipGapMs = 300;
            takesQueueItem = false; takesSkips = true; takesMediaId = false;
            phone(c, true, true, q);
            move(c, 0);
            JSONObject s = state();
            assertEquals("流線", s.getString("title"));
            assertTrue("shared from the playing song", s.getBoolean("shared"));
            long id = s.getJSONArray("queue").getJSONObject(3).getLong("id");
            assertEquals("ㅈㅣㅂ", s.getJSONArray("queue").getJSONObject(3).getString("title"));
            assertTrue(ask("ytm/do?c=queue&id=" + id).getBoolean("ok"));
            waitOut(); waitOut();
            s = ask("ytm/state");
            assertEquals((renumber ? "ids counted afresh: " : "ids kept: ") + sent + " " + startsSent, "ㅈㅣㅂ", s.getString("title"));
            assertEquals("its queue item first, then three songs on", List.of("queue " + id, "next", "next", "next"), sent);
            assertEquals("no start over it", List.of(), startsSent);
            assertEquals("nothing said", "", s.optString("said"));
        }
    }
    /** A start by media id takes a moment to load from the network: waited for as any start, not raced by a search. */
    @Test public void aSlowMediaIdStartIsWaitedFor() throws Exception {
        rows(false, false, true);
        mediaLoadMs = 2500;
        ask("ytm/do?c=queue&id=14");
        waitOut();
        assertEquals("Shopper", ask("ytm/state").getString("title"));
        assertEquals("its media id, and no search raced it", List.of("id m3"), startsSent);
    }
    /** Another song chosen (찾기, 보관함) while a row is on its way: the row's way stops there and never replaces it. */
    @Test public void aNewerStartStopsARowOnItsWay() throws Exception {
        rows(false, false, false);
        ask("ytm/do?c=queue&id=14");
        YtMusicLink.settle();
        assertTrue(ask("ytm/start?key=liked").getBoolean("ok"));
        waitOut(); waitOut();
        assertFalse("the row's search never ran after his new choice: " + startsSent, startsSent.stream().anyMatch(x -> x.startsWith("search")));
        assertTrue("his choice was sent: " + startsSent, startsSent.stream().anyMatch(x -> x.startsWith("uri")));
    }

    /* ── 준: "유튜브뮤직은 턴테이블 효과가 안돼": the tone on YouTube Music's own sound (YtMusicTone) ── */
    final List<String> fx = new ArrayList<>();
    void tone(boolean mixAllowed) {
        YtMusicTone.parts = new YtMusicTone.Parts() {
            @Override YtMusicTone.Fx open(int session, boolean dp) {
                if (session == 0 && !mixAllowed) { fx.add("refused 0"); throw new UnsupportedOperationException("no effects on the output mix"); }
                fx.add("open " + session);
                return new YtMusicTone.Fx() {
                    @Override public boolean control() { return true; }
                    @Override public void set(String mode, double bass) { fx.add("set " + session + " " + mode + " " + bass); }
                    @Override public void release() { fx.add("release " + session); }
                };
            }
            @Override double volumeDb(Context c) { return -10; }
        };
    }
    void broadcast(String action, String pkg, int session) {
        Intent i = new Intent(action).putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, session);
        if (pkg != null) i.putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, pkg);
        app.sendBroadcast(i);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        YtMusicLink.settle(); YtMusicLink.settle();
    }
    JSONObject fxState(String fxBass) throws Exception { ask("ytm/state?" + fxBass); YtMusicLink.settle(); YtMusicLink.settle(); return ask("ytm/state?" + fxBass); }

    @Test public void theSessionBroadcastIsAndroids() {
        assertEquals(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, dev.jun.gyeot.core.VinylTone.OPEN);
        assertEquals(android.media.audiofx.AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, dev.jun.gyeot.core.VinylTone.CLOSE);
    }
    /**
     * YouTube Music's own session from its broadcast (another app's ignored): the effect goes there, the cassette's BASS drives
     * it, its close lets it go, 레코드 lets it go at once, and 30 s without the page asking lets it go.
     */
    @Test public void theToneGoesOnYoutubeMusicsOwnSession() throws Exception {
        tone(true);
        phone(ytm(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PAUSE), true, true, null);
        JSONObject s = fxState("fx=lp&bass=0.5");
        assertEquals("no session known yet, it plays: the output mix", List.of("open 0", "set 0 lp 0.5"), fx);
        assertEquals("global", s.getJSONObject("tone").getString("how"));
        assertTrue("said that it reaches every sound", s.getJSONObject("tone").getString("line").contains("길안내"));
        fx.clear();
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, "com.spotify.music", 55);
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, null, 56);
        assertEquals("another app's session (or one that names none) is not YouTube Music's", List.of(), fx);
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, YtMusic.PACKAGE, 77);
        assertEquals(List.of("release 0", "open 77", "set 77 lp 0.5"), fx);
        assertEquals(77, YtMusicTone.on());
        s = fxState("fx=lp&bass=0.5");
        assertEquals("session", s.getJSONObject("tone").getString("how"));
        assertEquals("on its own session nothing to say", "", s.getJSONObject("tone").getString("line"));
        // the cassette: its tone, and its BASS knob on YouTube Music's sound
        fx.clear();
        fxState("fx=tape&bass=1");
        assertEquals(List.of("set 77 tape 1.0"), fx);
        // its session closed: let go (it plays: the output mix while it does)
        fx.clear();
        broadcast(android.media.audiofx.AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, YtMusic.PACKAGE, 77);
        assertEquals(List.of("release 77", "open 0", "set 0 tape 1.0"), fx);
        // 레코드 chosen: let go at once
        fx.clear();
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, YtMusic.PACKAGE, 78);
        ask("ytm/fx?fx=off&src=page"); YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals(List.of("release 0", "open 78", "set 78 tape 1.0", "release 78"), fx);
        assertEquals(-1, YtMusicTone.on());
        // on again, then 30 s without the page asking (out of sight, gone): let go
        fx.clear();
        fxState("fx=lp&bass=0.5");
        assertEquals(List.of("open 78", "set 78 lp 0.5"), fx);
        YtMusicLink.letGo();
        YtMusicLink.settle();
        assertEquals(List.of("open 78", "set 78 lp 0.5", "release 78"), fx);
        assertEquals(-1, YtMusicTone.on());
    }
    /** No session known: the output mix only while YouTube Music plays (it colours every app's sound), let go the moment it stops. */
    @Test public void theOutputMixOnlyWhileItPlays() throws Exception {
        tone(true);
        MediaController c = ytm(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY_PAUSE);
        phone(c, true, true, null);
        assertEquals("waiting", fxState("fx=lp&bass=0.5").getJSONObject("tone").getString("how"));
        assertEquals("paused: nothing on the mix", List.of(), fx);
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(PlaybackState.STATE_PLAYING, 0, 1f, android.os.SystemClock.elapsedRealtime()).build());
        YtMusicLink.publish(); YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals(List.of("open 0", "set 0 lp 0.5"), fx);
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(PlaybackState.STATE_PAUSED, 0, 0f, android.os.SystemClock.elapsedRealtime()).build());
        YtMusicLink.publish(); YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals("let go the moment it stops", List.of("open 0", "set 0 lp 0.5", "release 0"), fx);
        // 효과 off: nothing, whatever plays
        fx.clear();
        shadowOf(c).setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(PlaybackState.STATE_PLAYING, 0, 1f, android.os.SystemClock.elapsedRealtime()).build());
        fxState("fx=off&bass=0.5");
        YtMusicLink.publish(); YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals(List.of(), fx);
    }
    /** The phone refusing effects on the output mix: shown by the 효과 chip's icon (its few words in the chip's label), only the page's texture left; nothing tried again. */
    @Test public void aRefusedMixIsSaid() throws Exception {
        tone(false);
        phone(ytm(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY_PAUSE), true, true, null);
        JSONObject t = fxState("fx=lp&bass=0.5").getJSONObject("tone");
        assertEquals("refused", t.getString("how"));
        assertTrue(t.getString("line"), t.getString("line").contains("판 소리만"));
        fxState("fx=tape&bass=0.7");
        assertEquals("tried once", List.of("refused 0"), fx);
        // the texture's level: YouTube Music's (no Visualizer level here: a −14 LUFS song's)
        assertEquals(dev.jun.gyeot.core.VinylTone.MUSIC_DB, t.getDouble("ml"), 0.01);
    }
    /**
     * Without 알림 접근 the watch never starts and so never lets go after 30 s: the tone counts the 30 s itself (it stayed on
     * YouTube Music's sound for the process's life once the page was out of sight).
     */
    @Test public void withoutAccessTheToneStillGoesAfter30s() throws Exception {
        tone(true);
        phone(null, true, false, null);
        fxState("fx=lp&bass=0.5");
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, YtMusic.PACKAGE, 91);
        assertEquals(List.of("open 91", "set 91 lp 0.5"), fx);
        for (int i = 0; i < 8; i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5)); YtMusicLink.settle(); }
        assertEquals("let go with nobody asking", List.of("open 91", "set 91 lp 0.5", "release 91"), fx);
        assertEquals(-1, YtMusicTone.on());
    }
    /** An ask sent before 레코드 was chosen and taken after it (the web view's threads keep no order): it does not put the tone back. */
    @Test public void aLateAskAfterRecordsDoesNotPutTheToneBack() throws Exception {
        tone(true);
        phone(ytm(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY_PAUSE), true, true, null);
        fxState("fx=lp&bass=0.5&n=1700000000100");
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, YtMusic.PACKAGE, 92);
        assertEquals(92, YtMusicTone.on());
        fx.clear();
        ask("ytm/fx?fx=off&src=page&n=1700000000300"); YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals(-1, YtMusicTone.on());
        ask("ytm/state?fx=lp&bass=0.5&n=1700000000200"); YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals("the late ask is dropped: " + fx, -1, YtMusicTone.on());
        assertEquals(List.of("release 92"), fx);
        fxState("fx=tape&bass=0.5&n=1700000000400");
        assertEquals("a newer ask is taken", 92, YtMusicTone.on());
    }
    /**
     * A phone that builds DynamicsProcessing but refuses its bands: an Equalizer on that session instead, once (it put an effect
     * on YouTube Music's sound and took it off every second, never trying the Equalizer).
     */
    @Test public void refusedBandsMeanAnEqualizerOnce() throws Exception {
        YtMusicTone.parts = new YtMusicTone.Parts() {
            @Override YtMusicTone.Fx open(int session, boolean dp) {
                fx.add("open " + session + (dp ? " dp" : " eq"));
                return new YtMusicTone.Fx() {
                    @Override public boolean control() { return true; }
                    @Override public void set(String mode, double bass) { if (dp) throw new IllegalArgumentException("bands"); fx.add("set " + session + " " + mode); }
                    @Override public void release() { fx.add("release " + session); }
                    @Override public boolean dp() { return dp; }
                };
            }
            @Override double volumeDb(Context c) { return -10; }
        };
        phone(ytm(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY_PAUSE), true, true, null);
        fxState("fx=lp&bass=0.5");
        broadcast(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, YtMusic.PACKAGE, 93);
        for (int i = 0; i < 4; i++) ask("ytm/state?fx=lp&bass=0.5");
        YtMusicLink.settle(); YtMusicLink.settle();
        assertEquals(List.of("open 0 dp", "release 0", "open 0 eq", "set 0 lp", "release 0", "open 93 dp", "release 93", "open 93 eq", "set 93 lp"), fx);
        assertEquals("session", fxState("fx=lp&bass=0.5").getJSONObject("tone").getString("how"));
    }
    /** The real effect on Robolectric's audio (an effect for a session, made and let go, without a crash). */
    @Test public void theRealEffectIsMadeAndLetGo() {
        YtMusicTone.Fx f;
        try { f = new YtMusicTone.Parts().open(4242, true); }
        catch (RuntimeException | UnsatisfiedLinkError noShadow) { return; }   // (no audio effects on this Robolectric: the seam above is the check)
        f.set("lp", 0.5); f.set("tape", 1);
        f.release();
    }
}
