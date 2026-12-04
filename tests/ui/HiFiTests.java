package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.HiFi;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.YtMusic;
import dev.jun.gyeot.core.YtMusicArtist;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;
import static dev.jun.gyeot.core.Jsons.obj;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 들퍼레 하이파이 for the AIs (준: "유튜브 뮤직을 컨트롤 할 수 있는 유용한 매크로들", "Ai 에이전트들이 쓰기에 쉽게", "기능조작이
 * 자유자재로 원활하게"): every AI of the app gets the same hifi (퍼레, 음성조작, the voice assistant, the main chat), and a call
 * is done on YouTube Music's own session (a session made here stands for it: it moves as YouTube Music would) and answered
 * with what the session then says: a key that did nothing is said as not done, the queue's row plays, its own buttons
 * (셔플 …) by their names, an artist's songs as the artist's list, without 알림 접근 the app opened and said unchecked, and a
 * stop kept (this song, n minutes faded and the volume put back). The rules are tools/HiFiRegression.java.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class HiFiTests {
    Context app;
    final List<String> sent = Collections.synchronizedList(new ArrayList<>());
    final List<String> startsSent = Collections.synchronizedList(new ArrayList<>());
    /** The test's YouTube Music: its queue, whether it takes skips, its queue rows, starts by address; its own buttons. */
    List<MediaSession.QueueItem> queue = queue();
    boolean takesSkips = true, takesQueueItem = true, takesStarts = true;
    List<String[]> custom = new ArrayList<>();
    YtMusicArtist.Songs artistFinds;
    MediaController session;
    static final long ALL = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT
        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | PlaybackState.ACTION_PLAY_FROM_URI;

    @Before public void setUp() { app = RuntimeEnvironment.getApplication(); YtMusicLink.reset(); HiFiRunner.reset(); }
    @After public void tearDown() { HiFiRunner.reset(); YtMusicLink.reset(); ((GyeotApp) app).store().appVisible = false; }

    static List<MediaSession.QueueItem> queue() {
        List<MediaSession.QueueItem> q = new ArrayList<>();
        String[] titles = {"좋은 날", "밤편지", "Love wins all"};
        for (int i = 0; i < 3; i++) q.add(new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId("m" + i).setTitle(titles[i]).setSubtitle("아이유").build(), 11 + i));
        return q;
    }
    /** YouTube Music playing (or paused on) 밤편지, the queue's second, at 1:01 of 3:53. */
    MediaController ytm(int state) {
        MediaController c = new MediaController(app, new MediaSession(app, "hifi-test").getSessionToken());
        shadowOf(c).setPackageName(YtMusic.PACKAGE);
        session = c;
        at(12, state, 61_000, "밤편지", 233_000);
        return c;
    }
    /** The session on the queue's id, in this state, at this place, its words and its buttons as they are now. */
    void at(long active, int state, long pos, String title, long dur) {
        PlaybackState.Builder b = new PlaybackState.Builder().setActions(ALL).setActiveQueueItemId(active).setState(state, pos, 1f, SystemClock.elapsedRealtime());
        for (String[] a : custom) b.addCustomAction(a[0], a[1], android.R.drawable.ic_media_play);
        shadowOf(session).setPlaybackState(b.build());
        shadowOf(session).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "아이유")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, dur).build());
    }
    PlaybackState state() { return session.getPlaybackState(); }
    long active() { return state().getActiveQueueItemId(); }
    String title() { return session.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE); }

    /** A phone whose YouTube Music has the session made here (null: none), with or without 알림 접근; it moves as it is told. */
    void phone(MediaController c, boolean access) {
        YtMusicLink.parts = new YtMusicLink.Parts() {
            @Override MediaController controller(Context x) { if (!access) throw new SecurityException("no listener"); return c; }
            @Override AutoCloseable watch(Context x, Handler on, Runnable changed) { if (!access) throw new SecurityException("no listener"); return () -> {}; }
            @Override boolean installed(Context x) { return true; }
            @Override android.content.ComponentName browseService(Context x) { return null; }
            @Override List<MediaSession.QueueItem> queue(MediaController x) { return queue; }
            @Override CharSequence queueTitle(MediaController x) { return "좋아요 표시한 음악"; }
            @Override boolean mayHear(Context x) { return false; }
            @Override void transport(MediaController x, String cmd, long ms, long id) {
                sent.add(cmd + (cmd.equals("seek") ? " " + ms : cmd.equals("queue") ? " " + id : ""));
                int i = -1;
                for (int j = 0; j < queue.size(); j++) if (queue.get(j).getQueueId() == active()) i = j;
                long pos = YtMusic.position(YtMusicLink.session(), SystemClock.elapsedRealtime());
                switch (cmd) {
                    case "pause" -> at(active(), PlaybackState.STATE_PAUSED, pos, title(), 233_000);
                    case "play" -> at(active(), PlaybackState.STATE_PLAYING, pos, title(), 233_000);
                    case "seek" -> at(active(), state().getState(), ms, title(), 233_000);
                    case "next" -> { if (takesSkips && i + 1 < queue.size()) move(i + 1); }
                    case "previous" -> { if (takesSkips) { if (pos > 3000 || i <= 0) at(active(), state().getState(), 0, title(), 233_000); else move(i - 1); } }
                    case "queue" -> { if (takesQueueItem) for (int j = 0; j < queue.size(); j++) if (queue.get(j).getQueueId() == id) move(j); }
                    default -> { }
                }
                YtMusicLink.publish();
            }
            @Override void playFrom(MediaController x, String kind, String what) {
                startsSent.add(kind + " " + what);
                if (!takesStarts) return;
                at(99, PlaybackState.STATE_PLAYING, 0, what.contains("v=bbbbbbbbbbb") ? "0+0" : "입춘", 200_000);
                YtMusicLink.publish();
            }
            @Override void custom(MediaController x, String action) {
                sent.add("custom " + action);
                for (String[] a : custom) if (a[0].equals(action)) a[1] = a[1].endsWith(" 중지") ? a[1].substring(0, a[1].length() - 3) : a[1] + " 중지";
                at(active(), state().getState(), state().getPosition(), title(), 233_000);
                YtMusicLink.publish();
            }
            @Override void mediaButton(Context x, int code) { sent.add("button " + code); }
            @Override List<dev.jun.gyeot.core.MyTube.Video> search(String words) { return List.of(); }
            @Override YtMusicArtist.Songs artist(String words) { return artistFinds; }
        };
    }
    /** The session's new words told (as its callback would, on the media thread). */
    void told() { MediaNow.handler().post(YtMusicLink::publish); YtMusicLink.settle(); }
    void move(int i) {
        MediaSession.QueueItem it = queue.get(i);
        at(it.getQueueId(), PlaybackState.STATE_PLAYING, 0, it.getDescription().getTitle().toString(), 233_000);
    }

    /** A call to hifi as an AI makes it, its answer waited for while time goes on (the session read on the media thread). */
    JSONObject hifi(Object... said) throws Exception {
        AtomicReference<JSONObject> got = new AtomicReference<>();
        HiFiRunner.run(app, obj(said), false, got::set);
        for (int i = 0; i < 600 && got.get() == null; i++) {
            Thread.sleep(5);
            YtMusicLink.settle();
            shadowOf(Looper.getMainLooper()).idle();
            if (i > 10) ShadowSystemClock.advanceBy(Duration.ofMillis(150));
        }
        assertNotNull("answered", got.get());
        return got.get();
    }
    /** Time goes on (the media thread's ticks run as it does). */
    void pass(long ms, long step) throws Exception {
        for (long t = 0; t < ms; t += step) { ShadowSystemClock.advanceBy(Duration.ofMillis(step)); YtMusicLink.settle(); Thread.sleep(1); }
        YtMusicLink.settle();
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** One hifi for every AI: 퍼레's tools (and its media group), 음성조작's lines, the voice assistant's Live, the main chat's. */
    @Test public void everyAiGetsTheSameHifi() throws Exception {
        JSONObject buddy = null;
        for (int i = 0; i < BuddyTools.TOOLS.length(); i++) {
            JSONObject f = BuddyTools.TOOLS.getJSONObject(i).getJSONObject("function");
            if (HiFi.FUNCTION.equals(f.optString("name"))) buddy = f;
        }
        assertNotNull("퍼레", buddy);
        JSONArray ops = buddy.getJSONObject("parameters").getJSONObject("properties").getJSONObject("do").getJSONArray("enum");
        assertEquals(HiFi.OPS.size(), ops.length());
        for (int i = 0; i < ops.length(); i++) assertEquals(HiFi.OPS.get(i), ops.getString(i));
        for (String said : new String[]{"셔플 켜 줘", "이 곡까지만 듣고 꺼 줘", "30분 뒤에 노래 꺼 줘", "유튜브 뮤직 다음 곡"})
            assertTrue("퍼레's tools for " + said, BuddyTools.forTurn(said).toString().contains("\"" + HiFi.FUNCTION + "\""));
        assertTrue("음성조작", VoiceControl.TOOLS.contains(HiFi.FUNCTION));
        String lines = VoiceControlPrompt.toolLines(true);
        assertTrue(lines, lines.contains("- hifi(do*: " + String.join("|", HiFi.OPS) + " "));
        JSONArray live = GeminiProtocol.functionDeclarations(GeminiProtocol.ASSISTANT, new GeminiProtocol.Options());
        boolean voice = false;
        for (int i = 0; i < live.length(); i++) voice |= HiFi.FUNCTION.equals(live.getJSONObject(i).optString("name"));
        assertTrue("the voice assistant", voice);
        JSONArray main = new HiFiWorkTools(app).declarations();
        assertEquals(1, main.length());
        assertEquals(HiFi.FUNCTION, main.getJSONObject(0).optString("name"));
        assertEquals(HiFi.OPS.size(), main.getJSONObject(0).getJSONObject("parameters").getJSONObject("properties").getJSONObject("do").getJSONArray("enum").length());
        assertTrue(HiFi.asks("유튜브 뮤직에서 한로로 틀어 줘"));
    }

    /** Keys done and checked on the session: next, previous (back to the song before), a seek, a pause, what plays now. */
    @Test public void keysAreDoneAndCheckedOnItsSession() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        JSONObject now = hifi("do", "now");
        assertTrue(now.toString(), now.getBoolean("ok") && now.getBoolean("checked"));
        assertTrue(now.getString("did"), now.getString("did").startsWith("지금 아이유 ‘밤편지’ · 1:0"));
        assertEquals("Love wins all", now.getJSONObject("now").getJSONArray("next").getJSONObject(0).getString("title"));
        JSONObject next = hifi("do", "next");
        assertTrue(next.toString(), next.getBoolean("ok") && next.getBoolean("checked"));
        assertEquals("다음 곡 · 지금 아이유 ‘Love wins all’", next.getString("did"));
        assertEquals(13, active());
        // previous at 0:00 goes back a song; well into a song it goes to its start first, then back (YouTube Music's own player)
        hifi("do", "seek", "n", "1:20");
        assertEquals(80_000, state().getPosition());
        JSONObject prev = hifi("do", "previous");
        assertTrue(prev.toString(), prev.getBoolean("checked"));
        assertEquals("밤편지", title());
        assertTrue(sent.toString(), sent.containsAll(List.of("seek 0", "previous")));
        JSONObject fwd = hifi("do", "forward", "n", 30);
        assertTrue(fwd.toString(), fwd.getBoolean("checked"));
        assertTrue(fwd.getString("did"), fwd.getString("did").startsWith("30초 앞으로 · 지금 0:3"));
        JSONObject pause = hifi("do", "stop");
        assertTrue(pause.toString(), pause.getBoolean("checked"));
        assertEquals("pause, never stop (YouTube Music's stop ends its session)", PlaybackState.STATE_PAUSED, state().getState());
        assertFalse(sent.contains("stop"));
        assertEquals("이미 멈춰 있어요 · 아이유 ‘밤편지’", hifi("do", "pause").getString("did"));
        JSONObject play = hifi("do", "play");
        assertTrue(play.toString(), play.getBoolean("checked"));
        assertEquals(PlaybackState.STATE_PLAYING, state().getState());
    }

    /** A key YouTube Music did nothing with is said as not done (never "넘겼어요"), and the first song's previous is its start. */
    @Test public void aKeyThatDidNothingIsSaidSo() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        takesSkips = false;
        JSONObject next = hifi("do", "next");
        assertFalse(next.toString(), next.getBoolean("ok"));
        assertEquals("유튜브 뮤직이 다음 곡으로 넘기지 않았어요", next.getString("why"));
        assertEquals(12, active());
        takesSkips = true;
        at(11, PlaybackState.STATE_PLAYING, 40_000, "좋은 날", 233_000);
        told();
        JSONObject first = hifi("do", "previous");
        assertTrue(first.toString(), first.getBoolean("ok"));
        assertTrue(first.getString("did"), first.getString("did").startsWith("앞 곡이 없어 이 곡을 처음부터 틀어요"));
        JSONObject wrong = hifi("do", "dance");
        assertFalse(wrong.getBoolean("ok"));
        assertTrue(wrong.getString("why"), wrong.getString("why").contains("now, play"));
    }

    /** The queue's row by its number (1: the next) or its title; one not there said with how many there are. */
    @Test public void aRowOfTheQueuePlays() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        JSONObject r = hifi("do", "pick", "n", 1);
        assertTrue(r.toString(), r.getBoolean("ok") && r.getBoolean("checked"));
        assertTrue(r.getString("did"), r.getString("did").contains("Love wins all"));
        assertEquals(13, active());
        JSONObject back = hifi("do", "pick", "q", "좋은 날");
        assertTrue(back.toString(), back.getBoolean("checked"));
        assertEquals(11, active());
        JSONObject none = hifi("do", "pick", "n", 9);
        assertFalse(none.getBoolean("ok"));
        assertTrue(none.getString("why"), none.getString("why").startsWith("대기열에 9번째 곡이 없어요 · 다음 곡은 2곡"));
    }

    /** YouTube Music's own buttons by the names it shows: pressed, and what it then shows said; none shown said where it is. */
    @Test public void itsOwnButtonsByTheirNames() throws Exception {
        custom.add(new String[]{"com.google.android.apps.youtube.music.SHUFFLE", "셔플 사용"});
        custom.add(new String[]{"com.google.android.apps.youtube.music.THUMBS_UP", "좋아요"});
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        JSONObject on = hifi("do", "shuffle");
        assertTrue(on.toString(), on.getBoolean("ok") && on.getBoolean("checked"));
        assertEquals("셔플을 켰어요", on.getString("did"));
        assertTrue(sent.contains("custom com.google.android.apps.youtube.music.SHUFFLE"));
        assertEquals("셔플을 껐어요", hifi("do", "shuffle").getString("did"));
        assertTrue(hifi("do", "like").getString("did").startsWith("좋아요를 눌렀어요"));
        JSONObject repeat = hifi("do", "repeat");
        assertFalse(repeat.getBoolean("ok"));
        assertTrue(repeat.getString("why"), repeat.getString("why").contains("반복"));
    }

    /** An artist: YouTube Music's own list of the artist's songs (never its radio after one song), checked as it plays. */
    @Test public void anArtistPlaysTheArtistsList() throws Exception {
        artistFinds = new YtMusicArtist.Songs("한로로", "OLAK5uy_hanroro", false,
            List.of(new String[]{"aaaaaaaaaaa", "입춘", "한로로"}, new String[]{"bbbbbbbbbbb", "0+0", "한로로"}), false);
        phone(ytm(PlaybackState.STATE_PAUSED), true);
        JSONObject r = hifi("do", "artist", "q", "한로로");
        assertTrue(r.toString(), r.getBoolean("ok") && r.getBoolean("checked"));
        assertEquals(1, startsSent.size());
        assertTrue(startsSent.toString(), startsSent.get(0).startsWith("uri ") && startsSent.get(0).contains("list=OLAK5uy_hanroro"));
        assertFalse("not the song's radio", startsSent.get(0).contains("v="));
        assertTrue(r.getString("did"), r.getString("did").contains("한로로") && r.getString("did").contains("틀었어요"));
        // a song: that song with the artist's songs after it
        startsSent.clear();
        JSONObject song = hifi("do", "song", "q", "한로로 0+0");
        assertTrue(song.toString(), song.getBoolean("checked"));
        assertTrue(startsSent.toString(), startsSent.get(0).contains("v=bbbbbbbbbbb") && startsSent.get(0).contains("list=OLAK5uy_hanroro"));
        assertTrue(song.getString("did"), song.getString("did").contains("뒤에") && song.getString("did").contains("이어져요"));
        // the song already playing asked again: begun again from its start (its key the same), never "틀지 않았어요"
        pass(30_000, 1_000);
        JSONObject again = hifi("do", "song", "q", "한로로 0+0");
        assertTrue(again.toString(), again.getBoolean("ok") && again.getBoolean("checked"));
        assertEquals("the app not opened besides", null, shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    }

    /** Without 알림 접근: a key cannot be done (the one fix said); a start opens YouTube Music by its address, said unchecked. */
    @Test public void withoutNotificationAccessTheAppIsOpenedUnchecked() throws Exception {
        phone(null, false);
        JSONObject next = hifi("do", "next");
        assertFalse(next.getBoolean("ok"));
        assertEquals("notices", next.getString("fix"));
        ((GyeotApp) app).store().appVisible = true;
        JSONObject liked = hifi("do", "liked");
        assertTrue(liked.toString(), liked.getBoolean("ok"));
        assertFalse("not seen playing", liked.getBoolean("checked"));
        assertEquals("notices", liked.getString("fix"));
        assertTrue(liked.getString("did"), liked.getString("did").contains("확인하지 못했어요"));
        Intent opened = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(YtMusic.PACKAGE, opened.getPackage());
        assertTrue(opened.getDataString(), opened.getDataString().contains("list=LM"));
        // Android lets nothing start now (no window of this app on screen): said, never "열었어요"
        ((GyeotApp) app).store().appVisible = false;
        JSONObject refused = hifi("do", "supermix");
        assertFalse(refused.toString(), refused.getBoolean("ok"));
        assertTrue(refused.getString("why"), refused.getString("why").contains("열"));
    }

    /** This song only: paused at its end, the next not let play; kept in a file meanwhile, and gone once done or cancelled. */
    @Test public void untilTheEndOfThisSong() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        JSONObject r = hifi("do", "until_end");
        assertTrue(r.toString(), r.getBoolean("ok"));
        assertTrue(r.getString("did"), r.getString("did").startsWith("이 곡이 끝나면 멈춰요 · 아이유 ‘밤편지’ (남은 2:5"));
        assertNotNull("kept", HiFiRunner.kept());
        assertTrue(app.getSharedPreferences("hifi", Context.MODE_PRIVATE).contains("plan"));
        assertTrue(hifi("do", "now").getString("did").contains("이 곡이 끝나면 멈춰요"));
        pass(160_000, 1_000);
        assertFalse("not yet", sent.contains("pause"));
        pass(13_000, 100);
        assertTrue(sent.toString(), sent.contains("pause"));
        assertEquals(PlaybackState.STATE_PAUSED, state().getState());
        assertEquals("밤편지", title());
        assertNull("done", HiFiRunner.kept());
        assertFalse(app.getSharedPreferences("hifi", Context.MODE_PRIVATE).contains("plan"));
        // a cancel
        hifi("do", "play");
        hifi("do", "more", "n", 2);
        assertNotNull(HiFiRunner.kept());
        JSONObject off = hifi("do", "cancel");
        assertTrue(off.getString("did"), off.getString("did").startsWith("멈춤 예약을 지웠어요 (2곡 더 듣고 멈춰요"));
        assertNull(HiFiRunner.kept());
        assertEquals("예약된 멈춤이 없어요", hifi("do", "cancel").getString("did"));
    }

    /** n minutes: the last half minute faded, paused at the time, and the volume put back where it was. */
    @Test public void sleepFadesPausesAndPutsTheVolumeBack() throws Exception {
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 10, 0);
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        JSONObject r = hifi("do", "sleep", "n", 1);
        assertTrue(r.toString(), r.getBoolean("ok"));
        assertTrue(r.getString("did"), r.getString("did").contains("서서히 멈춰요 (1분 남음)"));
        pass(25_000, 1_000);
        assertEquals("before the fade", 10, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        pass(20_000, 500);
        int mid = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        assertTrue("fading: " + mid, mid > 0 && mid < 10);
        assertEquals(PlaybackState.STATE_PLAYING, state().getState());
        pass(17_000, 500);
        assertEquals("paused at the time", PlaybackState.STATE_PAUSED, state().getState());
        pass(1_000, 100);
        assertEquals("the volume put back", 10, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertNull(HiFiRunner.kept());
    }

    /** A stop kept goes on after the process starts again (read back from its file on the media thread). */
    @Test public void aStopKeptGoesOnAfterARestart() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        hifi("do", "sleep", "n", 20);
        String file = app.getSharedPreferences("hifi", Context.MODE_PRIVATE).getString("plan", "");
        assertTrue(file, file.contains("sleep"));
        HiFiRunner.reset();
        assertNull(HiFiRunner.kept());
        app.getSharedPreferences("hifi", Context.MODE_PRIVATE).edit().putString("plan", file).commit();
        HiFiRunner.restore(app);
        YtMusicLink.settle();
        JSONObject back = HiFiRunner.kept();
        assertNotNull("restored", back);
        assertEquals("sleep", back.getString("kind"));
        assertTrue(hifi("do", "now").getString("did").contains("서서히 멈춰요 (20분 남음)"));
    }

    /** 퍼레's act and the main chat's tool answer with what it did (the same checked answer). */
    @Test public void theHandsAndTheMainChatAnswerWhatItDid() throws Exception {
        phone(ytm(PlaybackState.STATE_PLAYING), true);
        AtomicReference<JSONObject> main = new AtomicReference<>();
        Thread t = new Thread(() -> main.set(new HiFiWorkTools(app).run(HiFi.FUNCTION, obj("do", "next").toString())));
        t.start();
        for (int i = 0; i < 400 && t.isAlive(); i++) { Thread.sleep(5); YtMusicLink.settle(); }
        t.join(5_000);
        assertNotNull(main.get());
        assertEquals("다음 곡 · 지금 아이유 ‘Love wins all’", main.get().getString("did"));
        JSONObject refused = new HiFiWorkTools(app).run("phone_job", obj());
        assertFalse(refused.toString(), refused.optBoolean("ok", false));
    }
}
