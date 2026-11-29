package dev.jun.gyeot;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.DeviceActions;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.NowPlaying;
import dev.jun.gyeot.core.RealtimeVoice;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowMediaController;
import org.robolectric.shadows.ShadowTransportControls;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 지금 재생 (MediaNow): the drive's "다음 곡 재생해줘" with 네이버 지도 in front and YouTube behind it. YouTube's own session is
 * read (title, artist, state, can skip), a command goes to its transport controls rather than as a bare media key, and the
 * answer waits for the session: a new title is "changed" with that title, no change in MediaNow.WAIT_MS is "unchanged" with
 * the title still playing. The watch tells the voice of a pause, not of a position moving on. media_status is offered to the
 * voices and the GPT-Live hands, and 퍼레's media goes to the playing session too. Pure parts: tools/MediaRegression.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class MediaNowTests {
    static final String YT = "com.google.android.youtube";
    Context app; Handler main; final List<MediaSession> sessions = new ArrayList<>();

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication(); main = new Handler(Looper.getMainLooper());
        shadowOf(app.getSystemService(MediaSessionManager.class)).clearControllers();
        PackageInfo info = new PackageInfo(); info.packageName = YT; info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = YT; info.applicationInfo.nonLocalizedLabel = "YouTube";
        shadowOf(app.getPackageManager()).installPackage(info);
    }
    @After public void tearDown() { for (MediaSession s : sessions) s.release(); }

    private MediaController session(String pkg, String title, String artist, int state, long position, long actions) {
        MediaSession s = new MediaSession(app, pkg); sessions.add(s);
        MediaController c = new MediaController(app, s.getSessionToken());
        ShadowMediaController shadow = shadowOf(c);
        shadow.setPackageName(pkg);
        shadow.setMetadata(metadata(title, artist));
        shadow.setPlaybackState(new PlaybackState.Builder().setState(state, position, 1f).setActions(actions).build());
        shadowOf(app.getSystemService(MediaSessionManager.class)).addController(c);
        return c;
    }
    private static MediaMetadata metadata(String title, String artist) {
        return new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 220_000).build();
    }
    private static ShadowTransportControls controls(MediaController c) { return Shadow.extract(c.getTransportControls()); }
    /** The sessions' callbacks come as messages on the main thread (MediaController posts them), as the commands' own steps do. */
    private void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void theStatesAreAndroidsNumbers() throws Exception {
        assertEquals(NowPlaying.PLAYING, NowPlaying.state(PlaybackState.STATE_PLAYING));
        assertEquals(NowPlaying.PAUSED, NowPlaying.state(PlaybackState.STATE_PAUSED));
        assertEquals(NowPlaying.BUFFERING, NowPlaying.state(PlaybackState.STATE_BUFFERING));
        assertEquals(NowPlaying.BUFFERING, NowPlaying.state(PlaybackState.STATE_SKIPPING_TO_NEXT));
        assertEquals(NowPlaying.BUFFERING, NowPlaying.state(PlaybackState.STATE_CONNECTING));
        assertEquals(NowPlaying.PLAYING, NowPlaying.state(PlaybackState.STATE_FAST_FORWARDING));
        assertEquals(NowPlaying.STOPPED, NowPlaying.state(PlaybackState.STATE_STOPPED));
        assertEquals(NowPlaying.STOPPED, NowPlaying.state(PlaybackState.STATE_ERROR));
        assertEquals(NowPlaying.NONE, NowPlaying.state(PlaybackState.STATE_NONE));
    }

    @Test public void readsWhatPlaysBehindTheMap() throws Exception {
        session("com.iloen.melon", "밤양갱", "비비", PlaybackState.STATE_PAUSED, 10_000, PlaybackState.ACTION_PLAY);
        session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT);
        MediaNow.Reading now = MediaNow.read(app, "", true);
        assertTrue(now.access());
        NowPlaying.Snapshot s = now.playing();
        assertEquals("the playing one, though the paused one comes first", YT, s.pkg());
        assertEquals("YouTube", s.app()); assertEquals("입춘", s.title()); assertEquals("한로로", s.artist());
        assertEquals(NowPlaying.PLAYING, s.state()); assertTrue(s.canNext()); assertFalse(s.canPrevious());
        assertEquals(220_000, s.durationMs()); assertTrue(s.positionMs() >= 72_000);
        JSONObject status = NowPlaying.json(s);
        assertTrue(status.toString(), status.getString("say").startsWith("YouTube에서 한로로 ‘입춘’ 재생 중이에요"));
        assertTrue("next: only that it can skip", status.getString("up_next").contains("제목은 알려 주지 않아요"));
        assertEquals("the app named wins", "com.iloen.melon", MediaNow.read(app, "멜론", false).playing().pkg());
        assertEquals("멜론", MediaNow.label(app, "com.iloen.melon"));
        assertEquals("this app's own session is the LP page", "들퍼레 LP", MediaNow.label(app, app.getPackageName()));
    }

    @Test public void nextGoesToYoutubeItselfAndSaysTheNewTitle() throws Exception {
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, PlaybackState.ACTION_SKIP_TO_NEXT);
        List<JSONObject> answers = new ArrayList<>();
        MediaNow.command(app, "next", "", main, MediaNow.WAIT_MS, answers::add);
        idle();
        assertEquals("to YouTube's own transport controls", PlaybackState.ACTION_SKIP_TO_NEXT, controls(yt).getLastPerformedAction());
        assertTrue("waits for the session", answers.isEmpty());
        shadowOf(yt).executeOnMetadataChanged(metadata("사랑하게 될 거야", "한로로")); idle();
        assertEquals(1, answers.size());
        JSONObject r = answers.get(0);
        assertEquals(r.toString(), "changed", r.getString("outcome"));
        assertEquals("다음 곡으로 넘겼어요: 한로로 ‘사랑하게 될 거야’ (YouTube).", r.getString("say"));
        assertEquals("session", r.getString("route"));
        assertTrue("stopped watching", shadowOf(yt).getCallbacks().isEmpty());
        shadowOf(yt).executeOnMetadataChanged(metadata("또 다른 곡", "한로로")); idle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MediaNow.WAIT_MS + 100));
        assertEquals("answered once", 1, answers.size());
    }

    @Test public void nextThatChangesNothingSaysSo() throws Exception {
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, PlaybackState.ACTION_SKIP_TO_NEXT);
        List<JSONObject> answers = new ArrayList<>();
        MediaNow.command(app, "next", "", main, MediaNow.WAIT_MS, answers::add);
        idle();
        shadowOf(yt).executeOnPlaybackStateChanged(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 74_000, 1f).setActions(PlaybackState.ACTION_SKIP_TO_NEXT).build()); idle();
        assertTrue("the same track playing on is no answer yet", answers.isEmpty());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MediaNow.WAIT_MS + 100));
        assertEquals(1, answers.size());
        JSONObject r = answers.get(0);
        assertEquals("unchanged", r.getString("outcome")); assertFalse(r.getBoolean("ok"));
        assertTrue(r.toString(), r.getString("say").contains("그대로") && r.getString("say").contains("‘입춘’"));
        assertFalse(r.getString("say").contains("넘겼어요"));
    }

    /**
     * The drive's "다음 곡" on a player that says the position went to 0 before it says the next item (ExoPlayer/Media3 do):
     * the first callback holds the old title at 0, which used to end the command as "다음 곡으로 넘겼어요: 한로로 ‘입춘’".
     */
    @Test public void nextWaitsForTheNewTitleWhenThePositionResetComesFirst() throws Exception {
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, PlaybackState.ACTION_SKIP_TO_NEXT);
        List<JSONObject> answers = new ArrayList<>();
        MediaNow.command(app, "next", "", main, MediaNow.WAIT_MS, answers::add);
        idle();
        shadowOf(yt).executeOnPlaybackStateChanged(new PlaybackState.Builder().setState(PlaybackState.STATE_BUFFERING, 0, 1f).setActions(PlaybackState.ACTION_SKIP_TO_NEXT).build()); idle();
        assertTrue("the old title at 0 is no answer: " + answers, answers.isEmpty());
        shadowOf(yt).executeOnMetadataChanged(metadata("사랑하게 될 거야", "한로로")); idle();
        assertEquals(1, answers.size());
        assertEquals("다음 곡으로 넘겼어요: 한로로 ‘사랑하게 될 거야’ (YouTube).", answers.get(0).getString("say"));
    }

    /** "다음 곡" timed out as unchanged and the next title came a moment later: that change is not the answer's, so it is told. */
    @Test public void aChangeAfterAnUnchangedAnswerIsNotTakenForIt() throws Exception {
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, PlaybackState.ACTION_SKIP_TO_NEXT);
        List<JSONObject> answers = new ArrayList<>();
        List<NowPlaying.Snapshot> told = new ArrayList<>();
        AutoCloseable watch = MediaNow.watch(app, main, told::add);
        idle();
        MediaNow.command(app, "next", "", main, MediaNow.WAIT_MS, answers::add);
        idle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MediaNow.WAIT_MS + 100));
        assertEquals("unchanged", answers.get(0).getString("outcome"));
        assertTrue("what it said is its own", NowPlaying.told(answers.get(0), told.get(told.size() - 1)));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        shadowOf(yt).executeOnMetadataChanged(metadata("사랑하게 될 거야", "한로로")); idle();
        NowPlaying.Snapshot now = told.get(told.size() - 1);
        assertEquals("사랑하게 될 거야", now.title());
        assertFalse("the new title is news, not the answer's", NowPlaying.told(answers.get(0), now));
        watch.close(); idle();
    }

    /** "지금 정지된 유튜브 재생시켜줘" with YouTube's session gone: Melon, paused behind it, is not started in its place. */
    @Test public void aNamedPlayerWithNoSessionIsNotReplacedByAnother() throws Exception {
        MediaController melon = session("com.iloen.melon", "밤양갱", "비비", PlaybackState.STATE_PAUSED, 10_000, PlaybackState.ACTION_PLAY);
        List<JSONObject> answers = new ArrayList<>();
        MediaNow.command(app, "play", "유튜브", main, MediaNow.WAIT_MS, answers::add);
        idle();
        assertEquals("Melon got nothing", 0, controls(melon).getLastPerformedAction());
        assertEquals(1, answers.size());
        JSONObject r = answers.get(0);
        assertEquals(r.toString(), "not_found", r.getString("outcome")); assertFalse(r.getBoolean("ok"));
        assertFalse(r.getString("say").contains("재생했어요"));
    }

    /** A media call cancelled while the next video loaded was carried out all the same: its result reaches the voice as a note. */
    @Test public void aCancelledMediaCallIsToldAsANote() throws Exception {
        JSONObject result = NowPlaying.result("next", NowPlaying.picked(List.of(new NowPlaying.Snapshot(YT, "YouTube", "입춘", "한로로", NowPlaying.PLAYING, 72_000, -1, true, false, false, "")), ""),
            new NowPlaying.Snapshot(YT, "YouTube", "사랑하게 될 거야", "한로로", NowPlaying.PLAYING, 0, -1, true, false, false, ""), "session", true);
        String note = AssistantService.lateMedia(DeviceActions.MEDIA, result);
        assertTrue(note, note.contains("다음 곡으로 넘겼어요: 한로로 ‘사랑하게 될 거야’") && note.contains("다시 부르지 말고"));
    }

    @Test public void playOnPausedYoutubeAndPlayOnPlaying() throws Exception {
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PAUSED, 72_000, PlaybackState.ACTION_PLAY);
        List<JSONObject> answers = new ArrayList<>();
        MediaNow.command(app, "play", "유튜브", main, MediaNow.WAIT_MS, answers::add);
        idle();
        assertEquals(PlaybackState.ACTION_PLAY, controls(yt).getLastPerformedAction());
        shadowOf(yt).executeOnPlaybackStateChanged(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 72_000, 1f).build()); idle();
        assertEquals("changed", answers.get(0).getString("outcome"));
        assertTrue(answers.get(0).getString("say").startsWith("재생했어요"));
        MediaNow.command(app, "play", "", main, MediaNow.WAIT_MS, answers::add);
        idle();
        assertEquals("already playing: answered at once", 2, answers.size());
        assertEquals("already", answers.get(1).getString("outcome"));
    }

    @Test public void noSessionSendsTheKeyAndSaysItIsUnchecked() throws Exception {
        List<JSONObject> answers = new ArrayList<>();
        MediaNow.command(app, "next", "", main, MediaNow.WAIT_MS, answers::add);
        idle();
        assertEquals("sent", answers.get(0).getString("outcome"));
        assertEquals("key", answers.get(0).getString("route"));
        assertTrue(answers.get(0).getString("say").contains("확인하지 못했어요"));
    }

    @Test public void theWatchTellsOfAPauseNotOfThePositionMovingOn() throws Exception {
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, 0);
        List<NowPlaying.Snapshot> told = new ArrayList<>();
        AutoCloseable watch = MediaNow.watch(app, main, told::add);
        assertNotNull(watch);
        idle();
        assertEquals("what plays as it starts", 1, told.size()); assertEquals("입춘", told.get(0).title());
        shadowOf(yt).executeOnPlaybackStateChanged(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 90_000, 1f).build()); idle();
        assertEquals("a position moving on is nothing", 1, told.size());
        shadowOf(yt).executeOnPlaybackStateChanged(new PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 90_000, 1f).build()); idle();
        assertEquals(2, told.size()); assertEquals(NowPlaying.PAUSED, told.get(1).state());
        shadowOf(yt).executeOnMetadataChanged(metadata("사랑하게 될 거야", "한로로")); idle();
        assertEquals("another track", 3, told.size());
        watch.close(); idle();
        assertTrue("let go", shadowOf(yt).getCallbacks().isEmpty());
        assertTrue(NowPlaying.line(told.get(2), true).contains("방금 바뀌었어요"));
    }

    @Test public void buddysMediaGoesToThePlayingSessionAndMusicPlayingIsOthersOnly() throws Exception {
        MediaController own = session(app.getPackageName(), "좋은 날", "아이유", PlaybackState.STATE_PLAYING, 0, PlaybackState.ACTION_PAUSE);
        assertEquals("this app's own LP page is not other music", Boolean.FALSE, BuddyTalk.musicPlaying(app));
        MediaController yt = session(YT, "입춘", "한로로", PlaybackState.STATE_PLAYING, 72_000, PlaybackState.ACTION_PAUSE);
        assertEquals(Boolean.TRUE, BuddyTalk.musicPlaying(app));
        JSONObject r = DeviceActionRunner.run(app, DeviceActions.parse(DeviceActions.MEDIA, new JSONObject().put("command", "pause"), "", java.time.ZonedDateTime.now()), false);
        assertTrue(r.toString(), r.getBoolean("ok"));
        assertEquals("session", r.getString("route"));
        assertEquals("the first playing in Android's order", PlaybackState.ACTION_PAUSE, controls(own).getLastPerformedAction());
        assertEquals(0, controls(yt).getLastPerformedAction());
    }

    @Test public void theVoicesAndTheHandsGetMediaStatus() throws Exception {
        GeminiProtocol.Options options = new GeminiProtocol.Options();
        JSONArray declared = GeminiProtocol.functionDeclarations(GeminiProtocol.ASSISTANT, options);
        assertTrue(declared.toString().contains("\"" + NowPlaying.FUNCTION + "\""));
        JSONArray realtime = RealtimeVoice.tools(declared);
        boolean found = false;
        for (int i = 0; i < realtime.length(); i++) found |= NowPlaying.FUNCTION.equals(realtime.getJSONObject(i).optString("name"));
        assertTrue("GPT Realtime and the GPT-Live hands: " + realtime, found);
        assertTrue(GeminiProtocol.instructions(GeminiProtocol.ASSISTANT, options).contains(NowPlaying.FUNCTION));
    }
}
