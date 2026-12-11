package dev.jun.gyeot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.os.Handler;
import android.os.SystemClock;
import dev.jun.gyeot.core.Jsons;
import dev.jun.gyeot.core.VinylTone;
import java.util.List;
import org.json.JSONObject;

/**
 * The turntable's or the cassette's tone on 준's YouTube Music (준: "유튜브뮤직은 턴테이블 효과가 안돼"; the rules in core/VinylTone),
 * on YouTube Music's own audio session, through android.media.audiofx (MODIFY_AUDIO_SETTINGS is enough for an effect on
 * another app's session; that is how equalizer apps work).
 *
 * Which session (what Android gives an app, as found, not guessed):
 *   - YouTube Music's own, from its AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION broadcast (EXTRA_PACKAGE_NAME,
 *     EXTRA_AUDIO_SESSION). Flow Equalizer's list of players that send it names YouTube Music among the supported ones and
 *     YouTube among the ones that do not (docs.androxus.com/flow-equalizer/supported-and-unsupported-music-players). It is an
 *     implicit broadcast, which Android 8 and later do not deliver to receivers in the manifest (esper.io, "Why Android
 *     equalizer apps are so inconsistent"), so a manifest receiver would never hear it: the receiver here is registered at run
 *     time (exported: it comes from another app) as soon as the app's process runs with 알림 접근 (NoticeListener keeps the
 *     process, so a YouTube Music started before the LP page opened is heard too) and stays for the process's life. Whether
 *     his phone's YouTube Music sends it is written to 폰 기록 ("세션 … 열림" or, on the output mix, "소리 번호 모름").
 *   - Otherwise no app can find another app's session (AudioPlaybackConfiguration's session id is system-only; DUMP is not for
 *     an app from the store): the output mix (session 0), deprecated for effects and refused by many phones, only while he
 *     chose 유튜브 뮤직, it plays and the LP page is in use; it colours every app's sound then (directions too: the page says so
 *     once). Refused: said once, and the page's own sounds stay.
 * The effect: DynamicsProcessing's pre-EQ (every band at or under 0 dB: never louder), or an Equalizer where the phone has no
 * DynamicsProcessing. It is let go when 유튜브 뮤직 is no longer the source, 효과 is off, the page has not asked for 30 s (out
 * of sight, gone), YouTube Music's session closes, or the output mix's music stops; and it dies with this app's process
 * (Android releases a dead client's effects). All of it on MediaNow's thread, never the main thread.
 */
final class YtMusicTone {
    private YtMusicTone() {}

    /** An effect on one session. */
    interface Fx { boolean control(); void set(String mode, double bass); void release(); default boolean dp() { return false; } }
    /** The phone as the tone uses it (tests put their own). */
    static class Parts {
        /**
         * The effect on this session: DynamicsProcessing (where dp: not after the phone refused its bands there), else an
         * Equalizer; a RuntimeException when the phone refuses both.
         */
        Fx open(int session, boolean dp) {
            if (dp) try { return new Dp(session); } catch (RuntimeException | UnsatisfiedLinkError noDp) { /* an Equalizer */ }
            return new Eq(session);
        }
        /** The phone's media volume in dB where it plays now (0 unknown). */
        double volumeDb(Context c) {
            AudioManager a = c.getSystemService(AudioManager.class);
            if (a == null) return 0;
            try {
                int type = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
                for (AudioDeviceInfo d : a.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    int t = d.getType();
                    if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET) { type = t; break; }
                }
                return a.getStreamVolumeDb(AudioManager.STREAM_MUSIC, a.getStreamVolume(AudioManager.STREAM_MUSIC), type);
            } catch (RuntimeException unknown) { return 0; }
        }
        /** Hears the sessions' broadcasts (another app's: exported), on this handler. */
        void listen(Context c, BroadcastReceiver r, Handler on) {
            IntentFilter f = new IntentFilter(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
            f.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            c.registerReceiver(r, f, null, on, Context.RECEIVER_EXPORTED);
        }
    }
    static Parts parts = new Parts();

    static final class Dp implements Fx {
        final DynamicsProcessing dp; String set = "";
        Dp(int session) {
            DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, VinylTone.CUTOFFS.length, false, 0, false, 0, false).build();
            dp = new DynamicsProcessing(0, session, cfg);
            try { dp.setEnabled(true); } catch (RuntimeException refused) { dp.release(); throw refused; }
        }
        @Override public boolean control() { try { return dp.hasControl(); } catch (RuntimeException gone) { return false; } }
        @Override public void set(String mode, double bass) {
            String k = mode + bass;
            if (k.equals(set)) return;
            double[] g = VinylTone.bands(mode, bass, VinylTone.CUTOFFS);
            for (int i = 0; i < g.length; i++) dp.setPreEqBandAllChannelsTo(i, new DynamicsProcessing.EqBand(true, (float) VinylTone.CUTOFFS[i], (float) g[i]));
            set = k;
        }
        @Override public void release() { try { dp.setEnabled(false); } catch (RuntimeException gone) { /* gone */ } dp.release(); }
        @Override public boolean dp() { return true; }
    }
    static final class Eq implements Fx {
        final Equalizer eq; String set = "";
        Eq(int session) {
            eq = new Equalizer(0, session);
            try { eq.setEnabled(true); } catch (RuntimeException refused) { eq.release(); throw refused; }
        }
        @Override public boolean control() { try { return eq.hasControl(); } catch (RuntimeException gone) { return false; } }
        @Override public void set(String mode, double bass) {
            String k = mode + bass;
            if (k.equals(set)) return;
            short n = eq.getNumberOfBands(); short[] range = eq.getBandLevelRange();
            int[] centres = new int[n]; for (short b = 0; b < n; b++) centres[b] = eq.getCenterFreq(b);
            short[] lv = VinylTone.levels(mode, bass, centres, range[0], range[1]);
            for (short b = 0; b < n; b++) eq.setBandLevel(b, lv[b]);
            set = k;
        }
        @Override public void release() { try { eq.setEnabled(false); } catch (RuntimeException gone) { /* gone */ } eq.release(); }
    }

    // What the page asked last (written on the request threads).
    private static volatile String mode = VinylTone.OFF;
    private static volatile double bass = 0.5;
    private static volatile boolean chosen;
    private static volatile long askedAt;
    private static volatile String how = VinylTone.OFF;
    /** The page's number on its last ask taken (rising: an ask that arrives after a later one is not taken, see want). */
    private static long lastN;
    // The media thread's own.
    private static int known = VinylTone.NONE, on = VinylTone.NONE;
    private static boolean globalRefused;
    private static volatile boolean listening;
    private static volatile long listenFailedAt = -60_000;
    /** Sessions where the phone built DynamicsProcessing but refused its bands: an Equalizer there instead (never again each ask). */
    private static final java.util.Set<Integer> DP_REFUSED = new java.util.HashSet<>();
    private static Fx fx;
    /** What the effect was last set to (it is set again only when the mode or the knob changes). */
    private static String setTo = "";
    private static Context app;

    // (one Handler: MediaNow.handler() makes a new one each call, and removeCallbacks only finds what the same one posted)
    private static Handler h;
    private static synchronized Handler handler() { if (h == null) h = MediaNow.handler(); return h; }
    /**
     * The 30 s without an ask counted here too (not only by YtMusicLink's watch, which never starts without 알림 접근 and so never
     * lets go): while the effect is on, apply() runs again when the last ask is 30 s old, and lets it go then.
     */
    private static final Runnable EXPIRE = YtMusicTone::apply;

    /** The app's process hears YouTube Music's session broadcasts from now on (once; any thread). */
    static void listen(Context c) {
        Context a = c.getApplicationContext() == null ? c : c.getApplicationContext();
        handler().post(() -> {
            app = a;
            if (listening) return;
            try { parts.listen(a, RECEIVER, handler()); listening = true; }
            catch (RuntimeException refused) { listenFailedAt = SystemClock.uptimeMillis(); log("LP · 유튜브 뮤직 세션 알림을 들을 수 없음"); }
        });
    }
    private static final BroadcastReceiver RECEIVER = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { heard(i.getAction(), i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME), i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)); }
    };
    /** A session broadcast (on the media thread): YouTube Music's own opened or closed (core/VinylTone.heard). */
    static void heard(String action, String pkg, int session) {
        String what = VinylTone.heard(action, pkg, session);
        if (what.isEmpty()) return;
        if ("open".equals(what)) {
            if (session != known) log("LP · 유튜브 뮤직 소리 세션 " + session + " 열림");
            known = session;
        } else if (session == known) {
            known = VinylTone.NONE;
            log("LP · 유튜브 뮤직 소리 세션 " + session + " 닫힘");
            if (on == session) let("세션 닫힘");
        }
        apply();
    }

    /**
     * The page's ask (from /__gyeot/ytm/state and /ytm/fx, a request thread): the effect it wants (off, the turntable's, the
     * cassette's), the BASS knob, and whether 유튜브 뮤직 is the source.
     */
    static void want(Context c, String m, double b, boolean ytm) { want(c, m, b, ytm, 0); }
    /**
     * n: the page's number on this ask (rising on the page; 0 none). The web view hands requests to a pool of threads in no fixed
     * order, so an ask sent before 레코드 was chosen could be taken after its /ytm/fx?src=page and put the tone back on YouTube
     * Music: an ask numbered below the last one taken is dropped (core/VinylTone.stale).
     */
    static synchronized void want(Context c, String m, double b, boolean ytm, long n) {
        if (VinylTone.stale(n, lastN)) return;
        if (n > 0) lastN = Math.max(lastN, n);
        if (!listening && SystemClock.uptimeMillis() - listenFailedAt > 60_000) listen(c);   // (once it took, nothing more; one that failed again a minute on)
        mode = VinylTone.mode(m); bass = Double.isNaN(b) ? 0.5 : Math.max(0, Math.min(1, b)); chosen = ytm; askedAt = SystemClock.uptimeMillis();
        handler().post(YtMusicTone::apply);
    }
    /** YouTube Music's session changed (playing or not: the output mix goes the moment it stops). */
    static void changed() { handler().post(YtMusicTone::apply); }
    /** Let go now (the watch let go: 30 s without an ask; on the media thread). */
    static void end() { chosen = false; let("LP 페이지를 30초 넘게 안 씀"); how = VinylTone.OFF; }

    /** Where the effect should be now (core/VinylTone.target), put there or let go; on the media thread. */
    static void apply() {
        long t0 = SystemClock.uptimeMillis();
        VinylTone.Want w = new VinylTone.Want(mode, bass, chosen, t0 - askedAt < YtMusicLink.IDLE_MS, YtMusicLink.session().playing());
        int t = VinylTone.target(w, known, globalRefused);
        if (t != on) {
            let(t == VinylTone.NONE ? VinylTone.offWhy(w, globalRefused) : "다른 소리로 옮김");
            if (t != VinylTone.NONE) attach(t);
        }
        Handler hh = handler();
        hh.removeCallbacks(EXPIRE);
        if (fx != null) hh.postDelayed(EXPIRE, Math.max(50, askedAt + YtMusicLink.IDLE_MS - t0 + 50));
        if (fx != null) {
            if (!fx.control()) { status(VinylTone.LOST); return; }
            String k = w.mode() + " " + w.bass();
            if (!k.equals(setTo)) {
                try { fx.set(w.mode(), w.bass()); setTo = k; }
                catch (RuntimeException refused) { setRefused(refused); return; }
            }
            status(on > 0 ? VinylTone.SESSION : VinylTone.MIX);
        } else if (!w.on()) status(VinylTone.OFF);
        else if (globalRefused && known <= 0) status(VinylTone.REFUSED);
        else status(VinylTone.WAITING);
    }
    /**
     * The phone made the effect but refused its bands (a maker's DynamicsProcessing that will not take these cutoffs): never the
     * same again each ask (that put an effect on YouTube Music's sound and took it off every second): DynamicsProcessing refused
     * there means an Equalizer on that session; an Equalizer refused too means that session as refused as a failed attach.
     */
    private static void setRefused(RuntimeException refused) {
        int s = on; boolean wasDp = fx != null && fx.dp();
        log("LP · 유튜브 뮤직 음색 설정 거절 · " + (s > 0 ? "세션 " + s : "세션 0") + " · " + (wasDp ? "DynamicsProcessing" : "Equalizer") + " · " + refused.getClass().getSimpleName());
        let("설정 거절");
        if (wasDp) { DP_REFUSED.add(s); apply(); return; }
        if (s > 0) known = VinylTone.NONE; else globalRefused = true;
        apply();
    }
    private static void attach(int session) {
        try {
            fx = parts.open(session, !DP_REFUSED.contains(session)); on = session; setTo = "";
            log("LP · 유튜브 뮤직 소리에 판 음색을 입힘 · " + (session > 0 ? "세션 " + session : "소리 번호 모름 · 폰 전체 소리(세션 0)"));
        } catch (RuntimeException | UnsatisfiedLinkError refused) {
            fx = null; on = VinylTone.NONE;
            log("LP · 유튜브 뮤직 음색 거절 · " + (session > 0 ? "세션 " + session : "세션 0") + " · " + refused.getClass().getSimpleName());
            if (session > 0) known = VinylTone.NONE;   // (a session that is gone: the output mix next, while it plays)
            else globalRefused = true;
            apply();
        }
    }
    private static void let(String why) {
        if (fx == null) { on = VinylTone.NONE; return; }
        try { fx.release(); } catch (RuntimeException gone) { /* gone */ }
        log("LP · 유튜브 뮤직 소리에 입힌 판 음색을 뗌 · " + why + " · 재생은 그대로");
        fx = null; on = VinylTone.NONE;
    }
    private static void status(String h) { how = h; }

    /** What the page is told: how the tone went (core/VinylTone: session, global, refused, lost, waiting, off) and its line. */
    static JSONObject state(List<Double> heardDb, Context c) {
        double vdb;
        try { vdb = parts.volumeDb(c); } catch (RuntimeException unknown) { vdb = 0; }
        return Jsons.obj("how", how, "line", VinylTone.line(how), "ml", VinylTone.musicDb(heardDb, vdb));
    }

    private static void log(String line) { YtMusicLink.log(line); }

    /** (for checks) the session the effect is on (-1 none), the one YouTube Music said, and back to nothing. */
    static int on() { return on; }
    static int known() { return known; }
    static String how() { return how; }
    static void reset() {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        handler().post(() -> {
            try { let("검사"); handler().removeCallbacks(EXPIRE); known = VinylTone.NONE; globalRefused = false; listening = false; listenFailedAt = -60_000; how = VinylTone.OFF; mode = VinylTone.OFF; chosen = false; askedAt = 0; DP_REFUSED.clear(); synchronized (YtMusicTone.class) { lastN = 0; } }
            finally { done.countDown(); }
        });
        try { done.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        parts = new Parts();
    }
}
