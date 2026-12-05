package dev.jun.gyeot;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.KeyEvent;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.NowPlaying;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONObject;

/**
 * 지금 재생 on the phone, from the media sessions apps publish (YouTube, Melon, Spotify …, and this app's own LP page): read
 * through 알림 접근, since Android shows another app's sessions only to the notification listener the user allowed
 * (NoticeListener), and made into NowPlaying snapshots. A command goes to the chosen app's own session (its transport controls)
 * instead of as a media key to whichever session Android picks, and its answer waits for that session to say it took effect.
 * A session's details, and its queue above all, come over binder: the voice assistant reads them on this class's own thread
 * (handler()), 퍼레's acts on their own; never the main thread. No session, or no 알림 접근: the media key as a headset sends it,
 * and an answer that says nothing was checked.
 */
final class MediaNow {
    /** How long a command waits for the app's session to show it took effect; then it answers with what plays at that moment. */
    static final long WAIT_MS = 3000;
    private static HandlerThread thread;
    private MediaNow() {}

    /** The thread media sessions are read and watched on. */
    static synchronized Handler handler() {
        if (thread == null) { thread = new HandlerThread("gyeot-media"); thread.start(); }
        return new Handler(thread.getLooper());
    }

    /** The sessions as Android orders them (the one a media key would go to first), with their snapshots; controllers null without 알림 접근. */
    record Reading(List<MediaController> controllers, List<NowPlaying.Snapshot> sessions, int picked) {
        boolean access() { return controllers != null; }
        NowPlaying.Snapshot playing() { return picked < 0 ? null : sessions.get(picked); }
        MediaController controller() { return picked < 0 ? null : controllers.get(picked); }
    }
    /** The active sessions, or null when 알림 접근 is off (or the system will not say). */
    static List<MediaController> controllers(Context c) {
        MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
        if (m == null) return null;
        try { return m.getActiveSessions(new ComponentName(c, NoticeListener.class)); }
        catch (SecurityException noAccess) { return null; }
        catch (RuntimeException unknown) { return null; }
    }
    /** What plays and which session that is (NowPlaying.pick, hint: an app the user named). queue: also its next item. Not on the main thread. */
    static Reading read(Context c, String hint, boolean queue) {
        List<MediaController> all = controllers(c);
        if (all == null) return new Reading(null, List.of(), -1);
        List<NowPlaying.Snapshot> sessions = new ArrayList<>();
        for (MediaController s : all) sessions.add(snapshot(c, s, false));
        int picked = NowPlaying.pick(sessions, hint);
        // Only the chosen one's queue is read: a long playlist is a large parcel.
        if (queue && picked >= 0) sessions.set(picked, snapshot(c, all.get(picked), true));
        return new Reading(all, sessions, picked);
    }
    /** Whether another app's session is playing (BuddyTalk.musicPlaying), or null when that cannot be read. */
    static Boolean othersPlaying(Context c) {
        List<MediaController> all = controllers(c);
        if (all == null) return null;
        try {
            for (MediaController s : all) {
                if (c.getPackageName().equals(s.getPackageName())) continue;
                PlaybackState p = s.getPlaybackState();
                if (p != null && p.getState() == PlaybackState.STATE_PLAYING) return true;
            }
            return false;
        } catch (RuntimeException unknown) { return null; }
    }

    static NowPlaying.Snapshot snapshot(Context c, MediaController s, boolean queue) {
        List<MediaSession.QueueItem> items = null;
        if (queue) try { items = s.getQueue(); } catch (RuntimeException unshared) { /* no queue */ }
        PlaybackState p; MediaMetadata m;
        try { p = s.getPlaybackState(); m = s.getMetadata(); } catch (RuntimeException gone) { p = null; m = null; }
        return snapshot(c, s.getPackageName(), p, m, items);
    }
    /** A snapshot from what a session says (its callbacks hand these over too). queue: null when it shares none. */
    static NowPlaying.Snapshot snapshot(Context c, String pkg, PlaybackState p, MediaMetadata m, List<MediaSession.QueueItem> queue) {
        String state = NowPlaying.state(p == null ? PlaybackState.STATE_NONE : p.getState());
        long duration = m == null ? -1 : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if (duration <= 0) duration = -1;
        long position = p == null ? -1 : NowPlaying.position(p.getPosition(), p.getLastPositionUpdateTime(), p.getPlaybackSpeed(), SystemClock.elapsedRealtime(), state, duration);
        long actions = p == null ? 0 : p.getActions();
        boolean shared = false; String next = "";
        if (queue != null && p != null && p.getActiveQueueItemId() != MediaSession.QueueItem.UNKNOWN_ID)
            for (int i = 0; i < queue.size(); i++) {
                if (queue.get(i).getQueueId() != p.getActiveQueueItemId()) continue;
                shared = true;
                if (i + 1 < queue.size()) { CharSequence t = queue.get(i + 1).getDescription().getTitle(); next = t == null ? "" : t.toString(); }
                break;
            }
        return new NowPlaying.Snapshot(pkg, label(c, pkg), text(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            text(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            state, position, duration, (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0, (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0, shared, next);
    }
    private static String text(MediaMetadata m, String... keys) {
        if (m == null) return "";
        for (String key : keys) { CharSequence v = m.getText(key); if (v != null && !v.toString().isBlank()) return v.toString(); }
        return "";
    }
    /** The app's name as the phone shows it; this app's own session is the LP page. */
    static String label(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        if (pkg.equals(c.getPackageName())) return Brand.NAME + " LP";
        try { PackageManager pm = c.getPackageManager(); return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); }
        catch (PackageManager.NameNotFoundException | RuntimeException unknown) {
            for (String[] p : NowPlaying.PLAYERS) if (p[0].equals(pkg)) return p[1];
            return pkg;
        }
    }

    /** A command sent: what the session it went to said before (null for a media key), how it went and whether 알림 접근 is on. */
    record Sent(NowPlaying.Snapshot before, String route, boolean access) {}
    /**
     * Sends a command (play, pause, next, previous) to the session NowPlaying.pick chooses, else as a media key. Any thread
     * (퍼레's media goes through here too, DeviceActionRunner.media); null when not even the key could be sent.
     */
    static Sent send(Context c, String command, String hint) {
        Reading now = read(c, hint, false);
        MediaController target = now.controller();
        if (target != null) {
            try { transport(target.getTransportControls(), command); return new Sent(now.playing(), "session", true); }
            catch (RuntimeException gone) { /* the session went away: the key below */ }
        }
        return key(c, command) ? new Sent(null, "key", now.access()) : null;
    }
    /**
     * That app's own session paused and nothing sent to any other (closing an app by its name: a key would go to the session
     * Android picks, YouTube Music for "유튜브 꺼 줘"). Whether it was playing and was told to pause; null when the sessions
     * cannot be seen (no notification access: nothing known, nothing sent).
     */
    static Boolean pauseOnly(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        List<MediaController> all = controllers(c);
        if (all == null) return null;
        boolean told = false;
        for (MediaController s : all) {
            if (!pkg.equals(s.getPackageName())) continue;
            try {
                PlaybackState p = s.getPlaybackState();
                int st = p == null ? PlaybackState.STATE_NONE : p.getState();
                if (st != PlaybackState.STATE_PLAYING && st != PlaybackState.STATE_BUFFERING) continue;
                s.getTransportControls().pause();
                told = true;
            } catch (RuntimeException gone) { /* its session went */ }
        }
        return told;
    }
    private static void transport(MediaController.TransportControls controls, String command) {
        switch (command) {
            case "play" -> controls.play();
            case "pause" -> controls.pause();
            case "next" -> controls.skipToNext();
            case "previous" -> controls.skipToPrevious();
            default -> throw new IllegalArgumentException(command);
        }
    }
    /** A media button press (down, then up), as a headset sends it, to whichever session Android routes media keys to. */
    private static boolean key(Context c, String command) {
        AudioManager audio = c.getSystemService(AudioManager.class);
        if (audio == null) return false;
        int code = switch (command) {
            case "play" -> KeyEvent.KEYCODE_MEDIA_PLAY; case "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE;
            case "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; default -> KeyEvent.KEYCODE_MEDIA_PREVIOUS;
        };
        long now = SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        audio.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
        return true;
    }

    /**
     * Sends a command and answers once with NowPlaying.result: as soon as the session shows it took effect (a new title, playing,
     * paused), or with what it shows after waitMs. The session is watched before the command goes, so a quick change is not
     * missed. Runs on, and answers on, on's thread (handler(), or the main thread in tests). Never blocks.
     */
    static void command(Context c, String command, String hint, Handler on, long waitMs, Consumer<JSONObject> answer) {
        on.post(() -> {
            Reading now = read(c, hint, false);
            MediaController target = now.controller();
            NowPlaying.Snapshot before = now.playing();
            // The app the user named shows no playback: no key either, which would go to the session Android picks (another app's).
            if (target == null && now.access() && NowPlaying.named(hint)) { answer.accept(NowPlaying.notFound(command, label(c, playerOf(hint)))); return; }
            if (target == null) { answer.accept(key(c, command) ? NowPlaying.result(command, null, null, "key", now.access()) : failed(command)); return; }
            String pkg = target.getPackageName();
            boolean[] finished = {false};
            PlaybackState[] state = {null}; MediaMetadata[] meta = {null};
            // Whether the app said its item since the command: only then is the same title from its start a 다음·이전 (NowPlaying.done).
            boolean[] itemSaid = {false};
            try { state[0] = target.getPlaybackState(); meta[0] = target.getMetadata(); } catch (RuntimeException gone) { /* from the callbacks */ }
            MediaController.Callback[] watch = new MediaController.Callback[1];
            Consumer<NowPlaying.Snapshot> finish = after -> {
                if (finished[0]) return;
                finished[0] = true;
                try { target.unregisterCallback(watch[0]); } catch (RuntimeException gone) { /* gone with it */ }
                answer.accept(NowPlaying.result(command, before, after, "session", true));
            };
            Runnable look = () -> {
                if (finished[0]) return;
                NowPlaying.Snapshot after = snapshot(c, pkg, state[0], meta[0], null);
                if (NowPlaying.done(command, before, after, itemSaid[0])) finish.accept(after);
            };
            watch[0] = new MediaController.Callback() {
                @Override public void onPlaybackStateChanged(PlaybackState s) { state[0] = s; look.run(); }
                @Override public void onMetadataChanged(MediaMetadata m) { meta[0] = m; itemSaid[0] = true; look.run(); }
                @Override public void onSessionDestroyed() { finish.accept(null); }
            };
            try { target.registerCallback(watch[0], on); } catch (RuntimeException refused) { /* answered at the time below */ }
            try { transport(target.getTransportControls(), command); }
            catch (RuntimeException gone) {
                // The session went away as the command went: the key, as without one.
                finished[0] = true;
                try { target.unregisterCallback(watch[0]); } catch (RuntimeException ignored) { /* gone */ }
                answer.accept(key(c, command) ? NowPlaying.result(command, null, null, "key", true) : failed(command));
                return;
            }
            // Already so (재생 while it plays): nothing will change, so the answer comes at once.
            if (NowPlaying.already(command, before)) { finish.accept(before); return; }
            on.postDelayed(() -> { if (!finished[0]) finish.accept(snapshot(c, target, false)); }, waitMs);
        });
    }
    /** The package a hint names: itself when it is one, else the player its words name. */
    private static String playerOf(String hint) { String h = hint.strip(); return NowPlaying.player(h).isEmpty() ? h : NowPlaying.player(h); }
    private static JSONObject failed(String command) {
        String error = "미디어 신호를 보낼 수 없어요.";
        return dev.jun.gyeot.core.Jsons.obj("ok", false, "tool", dev.jun.gyeot.core.DeviceActions.MEDIA, "outcome", "failed",
            "readback", dev.jun.gyeot.core.DeviceActions.mediaLabel(command), "error", error, "say", error);
    }

    /**
     * Watches what plays, for the voice's 지금 재생 note: changed gets the chosen session's snapshot (NowPlaying.pick, null
     * when nothing plays) first as it is, then each time it tells something else (NowPlaying.same: a position moving on is
     * nothing). On on's thread. Null without 알림 접근; close() stops it.
     */
    static AutoCloseable watch(Context c, Handler on, Consumer<NowPlaying.Snapshot> changed) {
        MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
        if (m == null) return null;
        ComponentName me = new ComponentName(c, NoticeListener.class);
        Watch w = new Watch(c, on, changed);
        try { m.addOnActiveSessionsChangedListener(w, me, on); }
        catch (RuntimeException noAccess) { return null; }
        on.post(() -> { List<MediaController> all = controllers(c); if (all != null) w.onActiveSessionsChanged(all); });
        return () -> { try { m.removeOnActiveSessionsChangedListener(w); } catch (RuntimeException gone) {} on.post(w::close); };
    }
    private static final class Watch implements MediaSessionManager.OnActiveSessionsChangedListener {
        private final Context c; private final Handler on; private final Consumer<NowPlaying.Snapshot> changed;
        private final List<MediaController> controllers = new ArrayList<>(); private final List<MediaController.Callback> callbacks = new ArrayList<>();
        private boolean told, closed; private NowPlaying.Snapshot last;
        Watch(Context c, Handler on, Consumer<NowPlaying.Snapshot> changed) { this.c = c; this.on = on; this.changed = changed; }
        @Override public void onActiveSessionsChanged(List<MediaController> now) {
            if (closed) return;
            detach();
            if (now != null) for (MediaController s : now) {
                MediaController.Callback cb = new MediaController.Callback() {
                    @Override public void onPlaybackStateChanged(PlaybackState state) { report(); }
                    @Override public void onMetadataChanged(MediaMetadata metadata) { report(); }
                    @Override public void onSessionDestroyed() { report(); }
                };
                try { s.registerCallback(cb, on); controllers.add(s); callbacks.add(cb); } catch (RuntimeException gone) { /* left out */ }
            }
            report();
        }
        private void report() {
            if (closed) return;
            List<NowPlaying.Snapshot> sessions = new ArrayList<>();
            for (MediaController s : controllers) sessions.add(snapshot(c, s, false));
            NowPlaying.Snapshot now = NowPlaying.picked(sessions, "");
            if (told && NowPlaying.same(last, now)) return;
            told = true; last = now; changed.accept(now);
        }
        private void detach() {
            for (int i = 0; i < controllers.size(); i++) try { controllers.get(i).unregisterCallback(callbacks.get(i)); } catch (RuntimeException gone) {}
            controllers.clear(); callbacks.clear();
        }
        void close() { closed = true; detach(); }
    }
}
