package dev.jun.gyeot;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import dev.jun.gyeot.core.Driving;
import dev.jun.gyeot.core.PlayRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowPackageManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 운전 중 on the phone, from 준's drive (네이버 지도 guiding in front, YouTube music behind it, the edge bar's voice assistant):
 * the navigation notice is kept as it comes and the call told (never an update of it again, never this app's own); the
 * call's DriveWatch knows the drive at once, the car, and the navigation voice among other apps' players; the answer gives
 * way to a prompt (a focus taken for a moment pauses it, never throws it away; only a loss for good does) and waits for the
 * navigation voice before it starts; and after a job that covered the map, the map comes back, unless the user moved on,
 * asked to see that app, or the screen is split. Pure parts: tools/DrivingRegression.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class DrivingTests {
    static final String NMAP = "com.nhn.android.nmap", YT = PlayRequest.YOUTUBE, KAKAO = "com.kakao.talk";
    GyeotApp app; NavBack.Parts was; Fake parts;

    @Before public void setUp() {
        app = (GyeotApp) RuntimeEnvironment.getApplication();
        NoticeListener.forgetNavigation(); NoticeListener.navigationChanged = null;
        was = NavBack.parts; parts = new Fake(); NavBack.parts = parts;
    }
    @After public void tearDown() { NoticeListener.forgetNavigation(); NoticeListener.navigationChanged = null; NavBack.parts = was; }

    private static StatusBarNotification notice(Context c, String pkg, int id, boolean ongoing, String category) {
        Notification n = new Notification.Builder(c, "x").setSmallIcon(R.drawable.ic_notification).setOngoing(ongoing).setCategory(category).build();
        return new StatusBarNotification(pkg, pkg, id, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis());
    }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static void await(BooleanSupplier until, String what) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 5000; !until.getAsBoolean(); Thread.sleep(5)) if (System.currentTimeMillis() > end) fail(what);
    }
    private static AudioAttributes used(int usage) { return new AudioAttributes.Builder().setUsage(usage).build(); }

    @Test public void theNavigationNoticeIsKeptAsItComesAndTheCallTold() {
        NoticeListener listener = Robolectric.buildService(NoticeListener.class).create().get();
        int[] told = {0}; NoticeListener.navigationChanged = () -> told[0]++;
        listener.onNotificationPosted(notice(app, YT, 1, true, Notification.CATEGORY_TRANSPORT));
        assertTrue("YouTube's music notice is no navigation", NoticeListener.navigation().isEmpty()); assertEquals(0, told[0]);
        StatusBarNotification guiding = notice(app, NMAP, 2, true, null);
        listener.onNotificationPosted(guiding);
        assertEquals(1, NoticeListener.navigation().size()); assertEquals(NMAP, NoticeListener.navigation().get(0).pkg()); assertEquals(1, told[0]);
        listener.onNotificationPosted(guiding);
        assertEquals("the guidance updating its distance is told once", 1, told[0]);
        listener.onNotificationPosted(notice(app, "com.some.navi", 3, false, Notification.CATEGORY_NAVIGATION));
        assertEquals("another app's navigation category", 2, NoticeListener.navigation().size());
        listener.onNotificationRemoved(guiding);
        assertEquals(1, NoticeListener.navigation().size()); assertEquals(3, told[0]);
        listener.onNotificationPosted(notice(app, app.getPackageName(), 4, true, Notification.CATEGORY_NAVIGATION));
        assertEquals("this app's own notice never", 1, NoticeListener.navigation().size());
    }

    @Test public void theCallKnowsTheDriveTheCarAndTheNavigationVoice() {
        NoticeListener listener = Robolectric.buildService(NoticeListener.class).create().get();
        listener.onNotificationPosted(notice(app, NMAP, 2, true, null));
        List<Driving.State[]> changes = new ArrayList<>(); List<Boolean> voice = new ArrayList<>();
        DriveWatch watch = new DriveWatch(app, new Handler(Looper.getMainLooper()), false, (before, now) -> changes.add(new Driving.State[]{before, now}), voice::add);
        try {
            assertEquals("driving already as the call began: told at once", 1, changes.size());
            assertTrue(changes.get(0)[1].navigating()); assertEquals(NMAP, changes.get(0)[1].navPkg()); assertFalse(changes.get(0)[0].driving());
            watch.car(true); assertEquals(2, changes.size()); assertTrue(changes.get(1)[1].car());
            watch.car(true); assertEquals("the same outputs again: nothing", 2, changes.size());
            ShadowAudioManager am = shadowOf(app.getSystemService(AudioManager.class));
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_MEDIA)), true); idle();
            assertTrue("YouTube's music is not the navigation voice", voice.isEmpty());
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_MEDIA), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)), true); idle();
            assertEquals("the prompt speaks", List.of(true), voice);
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_MEDIA)), true); idle();
            assertEquals("and stops", List.of(true, false), voice);
            listener.onNotificationRemoved(notice(app, NMAP, 2, true, null)); idle();
            assertEquals(3, changes.size()); assertFalse(watch.state().navigating()); assertTrue("still in the car", watch.state().driving());
        } finally { watch.close(); }
        listener.onNotificationPosted(notice(app, NMAP, 5, true, null)); idle();
        assertEquals("the call over: no more", 3, changes.size());
        assertNull(NoticeListener.navigationChanged);
    }

    @Test public void theAnswerGivesWayToAPromptAndGoesOnAfterIt() throws Exception {
        Speaker speaker = new Speaker(app);
        List<String> told = new ArrayList<>(); speaker.told(line -> { synchronized (told) { told.add(line); } });
        try {
            ShadowAudioManager am = shadowOf(app.getSystemService(AudioManager.class));
            assertTrue(speaker.play(new byte[48000]));
            await(() -> am.getLastAudioFocusRequest() != null, "the answer took the focus");
            java.lang.reflect.Method m = android.media.AudioFocusRequest.class.getDeclaredMethod("getOnAudioFocusChangeListener"); m.setAccessible(true);
            AudioManager.OnAudioFocusChangeListener focus = (AudioManager.OnAudioFocusChangeListener) m.invoke(am.getLastAudioFocusRequest().audioFocusRequest);
            // 네이버 지도's prompt asks to duck: Android does not lower speech, so the answer pauses where it is.
            focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            await(speaker::yielded, "paused for the prompt");
            assertTrue("what is left still to say", speaker.isPlaying());
            assertTrue(speaker.play(new byte[4800]));
            focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
            await(() -> !speaker.yielded(), "goes on after it");
            assertTrue(speaker.isPlaying());
            // A prompt that asks for the focus alone: the answer waits, never thrown away unheard (it was).
            focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
            await(speaker::yielded, "paused for the exclusive prompt");
            assertTrue("kept", speaker.isPlaying());
            focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
            await(() -> !speaker.yielded(), "goes on");
            await(() -> { synchronized (told) { return told.size() >= 2; } }, "each pause told");
            synchronized (told) { assertTrue(told.toString(), told.get(0).contains("멈췄다가 이어서") && told.get(0).contains("다른 앱")); }
            // Another app's music for good: dropped, as before.
            focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
            assertFalse("a loss for good drops it", speaker.isPlaying());
            // The navigation voice already talking: a new answer waits for it before it takes the focus.
            speaker.yieldTo(true);
            assertTrue(speaker.play(new byte[4800]));
            await(speaker::yielded, "the new answer waits for the navigation voice");
            speaker.yieldTo(false);
            await(() -> !speaker.yielded(), "then it is said");
            await(() -> { synchronized (told) { return told.size() >= 3 && told.get(told.size() - 1).contains("길안내 음성"); } }, "the wait for the navigation voice told");
        } finally { speaker.close(); }
    }

    /**
     * A navigation player already started as the call begins (one kept open between beeps) is no prompt: the call's start is
     * not deaf for 12 s, and a prompt that starts later is still seen. One that plays on past a prompt's longest is counted out.
     */
    @Test public void aNavigationPlayerPlayingAsTheCallBeginsIsNoPrompt() {
        ShadowAudioManager am = shadowOf(app.getSystemService(AudioManager.class));
        am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_MEDIA), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)), false);
        List<Boolean> voice = new ArrayList<>();
        DriveWatch watch = new DriveWatch(app, new Handler(Looper.getMainLooper()), false, (before, now) -> {}, voice::add);
        try {
            idle();
            assertTrue("the beep player kept open is no prompt: " + voice, voice.isEmpty());
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_MEDIA), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)), true); idle();
            assertEquals("a prompt that starts now is", List.of(true), voice);
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_MEDIA), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)), true); idle();
            assertEquals(List.of(true, false), voice);
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)), true); idle();
            assertEquals(List.of(true, false, true), voice);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(Speaker.GUIDANCE_MS + 100));
            assertEquals("playing on past a prompt's longest: no prompt", List.of(true, false, true, false), voice);
            am.setActivePlaybackConfigurationsFor(List.of(used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE), used(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)), true); idle();
            assertEquals("and the next prompt is seen", List.of(true, false, true, false, true), voice);
        } finally { watch.close(); }
    }

    /**
     * Another assistant or a ring that holds the focus longer than a prompt: the paused answer is dropped, never resumed over
     * it by taking the focus back (it was, at 12 s).
     */
    @Test public void aFocusKeptPastAPromptsLongestDropsTheAnswer() throws Exception {
        Speaker speaker = new Speaker(app);
        List<String> told = new ArrayList<>(); speaker.told(line -> { synchronized (told) { told.add(line); } });
        try {
            ShadowAudioManager am = shadowOf(app.getSystemService(AudioManager.class));
            assertTrue(speaker.play(new byte[96000]));
            await(() -> am.getLastAudioFocusRequest() != null, "the answer took the focus");
            java.lang.reflect.Method m = android.media.AudioFocusRequest.class.getDeclaredMethod("getOnAudioFocusChangeListener"); m.setAccessible(true);
            AudioManager.OnAudioFocusChangeListener focus = (AudioManager.OnAudioFocusChangeListener) m.invoke(am.getLastAudioFocusRequest().audioFocusRequest);
            focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
            await(speaker::yielded, "paused for the other app");
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(Speaker.GUIDANCE_MS + 100));
            await(() -> !speaker.yielded(), "the wait is over");
            await(() -> !speaker.isPlaying(), "dropped, not resumed over the app that holds the focus");
            synchronized (told) { assertTrue(told.toString(), told.stream().anyMatch(l -> l.contains("돌려주지 않아 대답을 멈춤"))); }
        } finally { speaker.close(); }
    }

    /** The phone as the map's return sees it: what is in front, whether the screen is split, what was started. */
    static final class Fake extends NavBack.Parts {
        volatile String front = YT; volatile Boolean split; volatile boolean wide;
        final List<Intent> started = new ArrayList<>();
        @Override String front() { return front; }
        @Override Boolean split() { return split; }
        @Override String start(Context c, Intent intent, boolean overlay) { started.add(intent); return "accessibility"; }
        @Override boolean wide(Context c) { return wide; }
        /** The brought app's session at each look (the last one staying; none when empty), and the play signals sent. */
        final List<dev.jun.gyeot.core.NowPlaying.Snapshot> sessions = new ArrayList<>(); int looked, plays;
        @Override dev.jun.gyeot.core.NowPlaying.Snapshot playing(Context c, String pkg) { return sessions.isEmpty() ? null : sessions.get(Math.min(looked++, sessions.size() - 1)); }
        @Override void play(Context c, String pkg) { plays++; }
        @Override void sleep(long millis) {}
    }
    private void installMap() {
        ShadowPackageManager pm = shadowOf(app.getPackageManager());
        PackageInfo info = new PackageInfo(); info.packageName = NMAP; info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = NMAP; info.applicationInfo.nonLocalizedLabel = "네이버 지도";
        pm.installPackage(info);
        ComponentName map = new ComponentName(NMAP, NMAP + ".Main");
        pm.addActivityIfNotPresent(map);
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN); launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addIntentFilterForActivity(map, launcher);
    }

    /** The hands tapped the video, the map came back, and YouTube paused in the background: one play signal, and the log says so. */
    @Test public void aPlayerTheJobLeftPlayingKeepsPlayingBehindTheMap() {
        installMap();
        Driving.State nav = new Driving.State(true, false, NMAP);
        parts.sessions.add(new dev.jun.gyeot.core.NowPlaying.Snapshot(YT, "YouTube", "입춘", "한로로", dev.jun.gyeot.core.NowPlaying.PLAYING, 0, -1, true, false, false, ""));
        parts.sessions.add(new dev.jun.gyeot.core.NowPlaying.Snapshot(YT, "YouTube", "입춘", "한로로", dev.jun.gyeot.core.NowPlaying.PAUSED, 0, -1, true, false, false, ""));
        assertEquals("네이버 지도", NavBack.after(app, nav, NMAP, YT, "한로로 입춘 틀어줘", "한로로 ‘입춘’ 틀었어요.", false));
        assertEquals("one play signal", 1, parts.plays);
        assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("네이버 지도로 돌아오니 YouTube가 멈춰서 재생 신호 · 그래도 멈춤"));
        // Paused before the return (the user paused it): left as it is.
        parts.sessions.clear(); parts.looked = 0; parts.plays = 0;
        parts.sessions.add(new dev.jun.gyeot.core.NowPlaying.Snapshot(YT, "YouTube", "입춘", "한로로", dev.jun.gyeot.core.NowPlaying.PAUSED, 0, -1, true, false, false, ""));
        NavBack.after(app, nav, NMAP, YT, "한로로 입춘 틀어줘", "틀었어요.", false);
        assertEquals("nothing played that was not playing", 0, parts.plays);
    }
    @Test public void theMapComesBackAfterTheJobThatCoveredIt() {
        installMap();
        Driving.State nav = new Driving.State(true, false, NMAP);
        assertEquals("네이버 지도", NavBack.after(app, nav, NMAP, YT, "한로로 입춘 틀어줘", "한로로 ‘입춘’ 틀었어요.", false));
        assertEquals(1, parts.started.size());
        Intent back = parts.started.get(0);
        assertEquals("the map's own task, as its icon brings it back", NMAP, back.getComponent().getPackageName());
        assertTrue((back.getFlags() & Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED) != 0 && (back.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertTrue(app.store().phoneLogText().contains("↩ 길안내로 돌아감 · 네이버 지도"));
        parts.started.clear();
        parts.front = KAKAO;
        assertEquals("the user went on to 카톡 by themselves", "", NavBack.after(app, nav, NMAP, YT, "한로로 입춘 틀어줘", "틀었어요.", false));
        parts.front = YT;
        assertEquals("they asked to see YouTube", "", NavBack.after(app, nav, NMAP, YT, "유튜브 열어줘", "유튜브를 열었어요.", false));
        assertEquals("not driving", "", NavBack.after(app, Driving.State.NONE, NMAP, YT, "한로로 입춘 틀어줘", "틀었어요.", false));
        parts.split = true;
        assertEquals("opened beside the map", "", NavBack.after(app, nav, NMAP, YT, "한로로 입춘 틀어줘", "틀었어요.", false));
        assertTrue(app.store().phoneLogText().contains("옆에 열려 있어 그대로 둬요"));
        assertTrue("nothing started", parts.started.isEmpty());
        // A wide screen with the taskbar: what a job opens goes beside the map instead.
        parts.wide = true;
        assertTrue(NavBack.beside(app, nav, NMAP));
        assertFalse(NavBack.beside(app, Driving.State.NONE, NMAP)); assertFalse(NavBack.beside(app, nav, ""));
        parts.wide = false;
        assertFalse(NavBack.beside(app, nav, NMAP));
    }
}
