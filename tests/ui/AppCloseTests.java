package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Rect;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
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
 * 앱 끄기 (close_app; 준: "유튜브랑 유튜브뮤직을 구분 못하고", "유튜브가 파업창으로 띄워져있는걸 인식못해 종료도 못시켜"): with
 * YouTube and YouTube Music both playing, "유튜브 꺼 줘" pauses YouTube's own session only (before, the pause went to whichever
 * played, often YouTube Music) and closes its picture-in-picture window instead of pressing home under it; "유튜브 뮤직 꺼 줘"
 * leaves YouTube's window alone; an app that is not in front is not sent home over; "팝업 꺼 줘" is the window itself; a window
 * that would not close says so with what was seen. The screen and the window's close are the test's (PhoneService.fronts, pips,
 * pipCloser); the real ways (dismiss, drag to ✕, menu 닫기) need a phone. Pure parts: tools/AppCloseRegression.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class AppCloseTests {
    static final String YT = "com.google.android.youtube", YTM = "com.google.android.apps.youtube.music", HOME = "com.sec.android.app.launcher";
    GyeotApp app; final List<MediaSession> sessions = new ArrayList<>();
    MediaController yt, ytm;
    final List<String> closed = new ArrayList<>();
    String closeAnswer = "";
    boolean floating;

    @Before public void setUp() {
        app = (GyeotApp) RuntimeEnvironment.getApplication();
        shadowOf(app.getSystemService(MediaSessionManager.class)).clearControllers();
        install(YT, "YouTube"); install(YTM, "YouTube Music");
        yt = session(YT, "입춘", "한로로"); ytm = session(YTM, "밤편지", "아이유");
        PhoneService.pips = () -> floating ? new PhoneService.Pip(YT, "YouTube", new Rect(640, 1500, 1040, 1725)) : null;
        PhoneService.pipCloser = pkg -> { closed.add(pkg); if (closeAnswer.isEmpty()) floating = false; return closeAnswer; };
        app.store().appVisible = true;   // starts go through, as from 퍼레 in front (DeviceActionRunner.route)
        while (shadowOf(app).getNextStartedActivity() != null) { }
    }
    @After public void tearDown() {
        app.store().appVisible = false;
        PhoneService.pips = null; PhoneService.pipCloser = null; PhoneService.fronts = null;
        for (MediaSession s : sessions) s.release();
    }

    private void install(String pkg, String label) {
        PackageInfo info = new PackageInfo(); info.packageName = pkg; info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = pkg; info.applicationInfo.nonLocalizedLabel = label;
        shadowOf(app.getPackageManager()).installPackage(info);
    }
    private MediaController session(String pkg, String title, String artist) {
        MediaSession s = new MediaSession(app, pkg); sessions.add(s);
        MediaController c = new MediaController(app, s.getSessionToken());
        ShadowMediaController shadow = shadowOf(c);
        shadow.setPackageName(pkg);
        shadow.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, artist).build());
        shadow.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 30_000, 1f).setActions(PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY).build());
        shadowOf(app.getSystemService(MediaSessionManager.class)).addController(c);
        return c;
    }
    private static boolean paused(MediaController c) { return ((ShadowTransportControls) Shadow.extract(c.getTransportControls())).getLastPerformedAction() == PlaybackState.ACTION_PAUSE; }
    private BuddyVoice.Outcome close(String name, String heard) throws Exception {
        BuddyVoice.Outcome o = BuddyActs.run(app, new JSONObject().put("tool", "close_app").put("app", name), heard, false);
        shadowOf(Looper.getMainLooper()).idle();
        return o;
    }
    private boolean wentHome() {
        for (Intent i; (i = shadowOf(app).getNextStartedActivity()) != null; ) if (i.hasCategory(Intent.CATEGORY_HOME)) return true;
        return false;
    }

    @Test public void floatingYouTubeIsClosedAndOnlyItsSoundStops() throws Exception {
        // 준's case: YouTube in its small window over the home screen, YouTube Music playing too.
        floating = true; PhoneService.fronts = () -> HOME;
        BuddyVoice.Outcome o = close("유튜브", "유튜브 꺼 줘");
        assertEquals("its window, by its package", List.of(YT), closed);
        assertTrue("YouTube's own session paused", paused(yt));
        assertFalse("never YouTube Music (before: the pause went to whatever played)", paused(ytm));
        assertFalse("no home under the window (before: home left it floating)", wentHome());
        assertEquals("유튜브 작은 창 닫았어.", o.say());
        assertFalse(o.missed());
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("앱 끄기 ‘유튜브’ (" + YT + ") · 작은 창 " + YT + " · 작은 창 닫음 · 소리 멈춤"));
    }

    @Test public void youTubeMusicIsNotYouTube() throws Exception {
        // "유튜브 뮤직 꺼 줘" with YouTube Music in front and YouTube floating: YouTube Music's sound, home; the window stays.
        floating = true; PhoneService.fronts = () -> YTM;
        BuddyVoice.Outcome o = close("유튜브 뮤직", "유튜브 뮤직 꺼 줘");
        assertTrue(paused(ytm));
        assertFalse("YouTube plays on in its window", paused(yt));
        assertTrue("YouTube's window left alone", closed.isEmpty());
        assertTrue("home, from YouTube Music in front", wentHome());
        assertEquals("the brain's 끌게! says it", "", o.say());
        assertEquals("by its own words, not the launcher's 유튜브", YTM, BuddyActs.appPackage(app, "유튜브 뮤직"));
        assertEquals(YTM, BuddyActs.appPackage(app, "유튜브뮤직 앱"));
        assertEquals(YT, BuddyActs.appPackage(app, "유튜브"));
        assertEquals("the window itself is no app", "", BuddyActs.appPackage(app, "팝업창"));
    }

    @Test public void anAppBehindIsNotSentHomeOver() throws Exception {
        // "유튜브 꺼 줘" while YouTube Music is in front and YouTube plays behind: YouTube's sound only, YouTube Music stays.
        PhoneService.fronts = () -> YTM;
        BuddyVoice.Outcome o = close("유튜브", "유튜브 꺼 줘");
        assertTrue(paused(yt)); assertFalse(paused(ytm));
        assertFalse("YouTube Music in front stays", wentHome());
        assertTrue(closed.isEmpty());
        assertEquals("유튜브 소리 멈췄어. 화면에는 안 떠 있어.", o.say());
    }

    @Test public void thePopupItselfAndOneThatWouldNotClose() throws Exception {
        floating = true; PhoneService.fronts = () -> HOME;
        BuddyVoice.Outcome o = close("팝업", "팝업 꺼 줘");
        assertEquals("any window, whoever's", List.of(""), closed);
        assertTrue("its sound: the window's app", paused(yt)); assertFalse(paused(ytm));
        assertEquals("작은 창 닫았어.", o.say());
        assertFalse(wentHome());
        // A window that stays: said, with the words seen kept in the phone log, and a miss for 퍼레 to tell.
        floating = true; closed.clear(); closeAnswer = "작은 창이 그대로예요 · 보인 글자: 설정 / 전체 화면";
        o = close("유튜브", "유튜브 꺼 줘");
        assertEquals(List.of(YT), closed);
        assertTrue(o.missed());
        assertEquals("유튜브 작은 창을 못 닫았어, 소리는 멈췄어. 창을 아래 ✕로 끌어 내리면 닫혀.", o.say());
        assertTrue(app.store().phoneLogText().contains("작은 창 못 닫음: 작은 창이 그대로예요 · 보인 글자: 설정 / 전체 화면"));
        assertFalse("no home under it either", wentHome());
    }

    @Test public void withoutTheScreenOnlyItsOwnSoundAndHome() throws Exception {
        // 폰 조작 off: the screen cannot be read, so home as before, but the pause is still YouTube's own, never YouTube Music's.
        PhoneService.pips = null;
        BuddyVoice.Outcome o = close("유튜브", "유튜브 꺼 줘");
        assertTrue(paused(yt)); assertFalse(paused(ytm));
        assertTrue(wentHome());
        assertTrue(closed.isEmpty());
        assertEquals("", o.say());
    }
}
