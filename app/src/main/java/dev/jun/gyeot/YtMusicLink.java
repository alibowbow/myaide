package dev.jun.gyeot;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.audiofx.Visualizer;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import dev.jun.gyeot.core.Jsons;
import dev.jun.gyeot.core.PlayRequest;
import dev.jun.gyeot.core.YtMusic;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The LP page showing and driving 준's YouTube Music (core/YtMusic has the rules): YouTube Music's own media session, read
 * with 알림 접근 as MediaNow reads sessions, watched on MediaNow's thread (its callbacks there, never the main thread) only while
 * the page asks (it asks about once a second while it shows YouTube Music in sight; 30 s without a word and the watch, the
 * Visualizer and the browse connection are let go). The page's keys go to that session's transport controls; its picture is
 * served from memory; the VU meters read Android's Visualizer on the output mix where the phone allows it; the VOLUME knob is
 * the phone's media volume. Nothing is played or fetched here: his subscription plays in his app. To start his music: YouTube
 * Music's browse tree when it answers this app (it may refuse callers that are not Android Auto), else its own addresses for
 * 좋아요 표시한 음악 and 내 슈퍼믹스 (opened in his app), else its play-from-search; when his app had to come to the front, the
 * home screen's LP page comes back once it plays, where Android lets this app start it.
 */
final class YtMusicLink {
    private YtMusicLink() {}
    static final String PKG = YtMusic.PACKAGE;
    /** How long the watch stays without the page asking. */
    static final long IDLE_MS = 30_000;

    /** The phone as the link uses it (tests put their own). */
    static class Parts {
        /** YouTube Music's session, null when it has none; SecurityException without 알림 접근. */
        MediaController controller(Context c) {
            MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
            if (m == null) return null;
            for (MediaController s : m.getActiveSessions(new ComponentName(c, NoticeListener.class))) if (PKG.equals(s.getPackageName())) return s;
            return null;
        }
        /** Told when the phone's sessions change; null when it cannot be watched. SecurityException without 알림 접근. */
        AutoCloseable watch(Context c, Handler on, Runnable changed) {
            MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
            if (m == null) return null;
            MediaSessionManager.OnActiveSessionsChangedListener l = list -> changed.run();
            m.addOnActiveSessionsChangedListener(l, new ComponentName(c, NoticeListener.class), on);
            return () -> m.removeOnActiveSessionsChangedListener(l);
        }
        boolean installed(Context c) {
            try { c.getPackageManager().getApplicationInfo(PKG, 0); return true; } catch (PackageManager.NameNotFoundException | RuntimeException no) { return false; }
        }
        /** YouTube Music's browse service (the one Android Auto uses), null when it has none. */
        ComponentName browseService(Context c) {
            List<ResolveInfo> found = c.getPackageManager().queryIntentServices(new Intent("android.media.browse.MediaBrowserService").setPackage(PKG), 0);
            if (found == null || found.isEmpty() || found.get(0).serviceInfo == null) return null;
            return new ComponentName(PKG, found.get(0).serviceInfo.name);
        }
        /** Its queue as it shares it (null: none) and its title. */
        List<MediaSession.QueueItem> queue(MediaController c) { return c.getQueue(); }
        CharSequence queueTitle(MediaController c) { return c.getQueueTitle(); }
        /** A key to its transport controls. */
        void transport(MediaController c, String cmd, long ms, long id) {
            MediaController.TransportControls t = c.getTransportControls();
            switch (cmd) {
                case "play" -> t.play();
                case "pause" -> t.pause();
                case "stop" -> t.stop();
                case "next" -> t.skipToNext();
                case "previous" -> t.skipToPrevious();
                case "seek" -> { if (ms >= 0) t.seekTo(ms); }
                case "queue" -> { if (id >= 0) t.skipToQueueItem(id); }
                default -> { }
            }
        }
        /**
         * A start through its session (playFromUri, playFromSearch, playFromMediaId). It may quietly ignore one (a caller not on
         * its list, an address it does not take that way): start() watches whether anything new plays, and falls back.
         */
        void playFrom(MediaController c, String kind, String what) {
            MediaController.TransportControls t = c.getTransportControls();
            switch (kind) {
                case "uri" -> t.playFromUri(Uri.parse(what), null);
                case "search" -> t.playFromSearch(what, new Bundle());
                case "id" -> t.playFromMediaId(what, null);
                default -> { }
            }
        }
        /**
         * A media button (down, then up) to YouTube Music itself, as a headset's to the app it last played in: it resumes what it
         * had where its session is gone (■ in its app, its notification swiped, the app closed in the background).
         */
        void mediaButton(Context c, int code) {
            long t = SystemClock.uptimeMillis();
            for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP})
                c.sendBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(PKG).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(t, t, action, code, 0)));
        }
        /** One of its own buttons (a custom action on its session: 셔플, 반복, 좋아요 … as it names them). */
        void custom(MediaController c, String action) { c.getTransportControls().sendCustomAction(action, null); }
        boolean mayHear(Context c) { return c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
        /** The home screen at the LP page again, the way Android allows now (DeviceActionRunner.start; called on the main thread). */
        String comeBack(Context c) {
            Intent page = new Intent(c, HomeActivity.class).putExtra(HomeActivity.PAGE, "LP").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return DeviceActionRunner.start(c, page, false);
        }
        /** 찾기's songs: YouTube's own search results (blocking: a request thread). */
        List<dev.jun.gyeot.core.MyTube.Video> search(String words) throws java.io.IOException { return MyTubeClient.search(words, new java.util.concurrent.atomic.AtomicReference<>()); }
        /** 찾기's artist: the one the words name in YouTube Music and its songs, null for none (blocking: a request thread). */
        dev.jun.gyeot.core.YtMusicArtist.Songs artist(String words) throws java.io.IOException { return YtMusicArtists.find(words); }
        /** "X 틀어 줘" in YouTube Music (MediaPlay: its play-from-search, checked on its session). */
        void search(Context c, String words, Consumer<JSONObject> done) {
            PlayRequest r = PlayRequest.of(Jsons.obj("query", words, "app", PKG));
            if (r == null) { done.accept(Jsons.obj("ok", false)); return; }
            MediaPlay.run(c, r, false, "LP · ", done);
        }
    }
    static Parts parts = new Parts();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Handler h;
    private static synchronized Handler handler() { if (h == null) h = MediaNow.handler(); return h; }

    // What the page is told (read on the web view's request threads, written on the media thread).
    private static volatile YtMusic.Session now = YtMusic.Session.NONE;
    private static volatile long askedAt, levelsAt, retryAt;
    private static volatile Context app;
    private static volatile byte[] art; private static volatile String artKey = "";
    /** Whether the watch runs (the request threads read it: an answer is never made from what a watch that let go left). */
    private static volatile boolean live;
    // The media thread's own.
    private static boolean watching;
    private static AutoCloseable sessions;
    private static MediaController ctl;
    private static List<YtMusic.Item> queue;
    private static String queueTitle = "";
    private static final MediaController.Callback CB = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { publish(); }
        @Override public void onMetadataChanged(MediaMetadata m) { publish(); }
        @Override public void onQueueChanged(List<MediaSession.QueueItem> q) { queue = items(q); publish(); }
        @Override public void onQueueTitleChanged(CharSequence t) { queueTitle = t == null ? "" : t.toString(); publish(); }
        @Override public void onSessionDestroyed() { attach(null); }
    };

    /** The page asked (any of its routes): the watch on (or kept on), the levels too when it wants them. */
    static void touch(Context c, boolean levels) {
        app = c.getApplicationContext() == null ? c : c.getApplicationContext();
        long t = SystemClock.uptimeMillis();
        askedAt = t; if (levels) levelsAt = t;
        Handler on = handler();
        if (!watching && t >= retryAt) { retryAt = t + 3000; on.post(YtMusicLink::begin); }
        if (levels) on.post(YtMusicLink::hear);
    }
    /** The page's state now (core/YtMusic.page), with the phone's media volume and the VU meters' levels since its last ask. */
    static JSONObject state(Context c, boolean levels) { return state(c, levels, null, Double.NaN); }
    /**
     * The same, with the turntable's or the cassette's effect the page wants on YouTube Music's sound (fx: lp, tape, off; null:
     * the page did not say) and its BASS knob (YtMusicTone), and how that went (tone: how, line, ml: YouTube Music's level for
     * the page's texture).
     */
    static JSONObject state(Context c, boolean levels, String fx, double bass) { return state(c, levels, fx, bass, 0); }
    /** n: the page's number on this ask (YtMusicTone.want drops one that arrives after a later one). */
    static JSONObject state(Context c, boolean levels, String fx, double bass, long n) {
        touch(c, levels);
        if (fx != null) YtMusicTone.want(c, fx, bass, true, n);
        fresh();
        JSONObject o = YtMusic.page(now, SystemClock.elapsedRealtime());
        Jsons.put(o, "vol", volume(c));
        Jsons.put(o, "vu", vu);
        JSONArray lv = new JSONArray();
        synchronized (LEVELS) { while (!LEVELS.isEmpty()) lv.put(LEVELS.poll()); }
        Jsons.put(o, "lv", lv);
        Jsons.put(o, "said", said); Jsons.put(o, "saidN", saidN.get());
        List<Double> heard; synchronized (RECENT) { heard = new ArrayList<>(RECENT); }
        Jsons.put(o, "tone", YtMusicTone.state(heard, c));
        return o;
    }
    /** How long a request waits for a watch that was not running to read YouTube Music's session first. */
    static final long FRESH_MS = 600;
    /**
     * Before the page is answered from now: a watch that is not running (let go after 30 s without an ask, never started in this
     * process, refused a moment ago) is started (touch posted it) and its first reading waited for. What the last watch left
     * says "no session" (it let go of it), and answering with that put the record down and up again and dropped the first key.
     */
    private static void fresh() {
        if (live) return;
        CountDownLatch done = new CountDownLatch(1);
        handler().post(done::countDown);   // (after the begin() that touch posted)
        try { done.await(FRESH_MS, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }
    static YtMusic.Session session() { return now; }
    /**
     * YouTube Music's session as it is now for the AIs' hifi (HiFiRunner, on a worker thread): the watch on (or kept on), and its
     * first reading waited for when it was not running.
     */
    static YtMusic.Session look(Context c) { touch(c, false); fresh(); return now; }
    /** Its own buttons as its session shows them now (custom actions; empty when it shows none). */
    static List<dev.jun.gyeot.core.HiFi.Button> buttons() { return buttons; }
    private static volatile List<dev.jun.gyeot.core.HiFi.Button> buttons = List.of();
    /** One of them pressed (on the media thread; the session's next words say what it did). */
    static void press(Context c, String action) {
        touch(c, false);
        handler().post(() -> { MediaController m = ctl; if (m != null) try { parts.custom(m, action); } catch (RuntimeException gone) { /* the next word says so */ } });
    }
    /** A key to the session as it is now, on the media thread (HiFiRunner's stops: never waits for a reading). */
    static void keyNow(String cmd, long ms) {
        MediaController m = ctl;
        if (m != null) try { parts.transport(m, cmd, ms, -1); } catch (RuntimeException gone) { /* the next word says so */ }
    }
    /** Told on the media thread after each of the session's words (HiFiRunner's stop plans look at once); null none. */
    static volatile Runnable changed;
    private static void changed() { Runnable r = changed; if (r != null) try { r.run(); } catch (RuntimeException failed) { /* its own */ } }
    /** The picture of the track now, by its key (null when it is another's or none). */
    static byte[] art(String key) { return key != null && !key.isEmpty() && key.equals(artKey) ? art : null; }

    /* ── the watch, on the media thread ── */
    private static void begin() {
        if (watching || app == null) return;
        boolean installed = parts.installed(app);
        try { sessions = parts.watch(app, handler(), YtMusicLink::sessionsChanged); }
        catch (SecurityException noAccess) { now = without(installed, false); return; }
        catch (RuntimeException unknown) { now = without(installed, false); return; }
        watching = true;
        YtMusicTone.listen(app);
        sessionsChanged();
        live = true;
        handler().postDelayed(IDLE, 10_000);
    }
    private static final Runnable IDLE = new Runnable() { @Override public void run() {
        if (SystemClock.uptimeMillis() - askedAt > IDLE_MS) end(); else handler().postDelayed(this, 10_000);
    } };
    /** Let go: the watch, the session's callback, the Visualizer, the browse connection. */
    static void end() {
        handler().removeCallbacks(IDLE);
        if (sessions != null) try { sessions.close(); } catch (Exception gone) { /* gone */ }
        sessions = null; watching = false; live = false; retryAt = 0;   // (let go, not refused: the next ask starts it again at once)
        attach(null);
        quiet(true);
        if (browser != null) try { browser.disconnect(); } catch (RuntimeException gone) { /* gone */ }
        browser = null; browse = "none"; synchronized (NODES) { NODES.clear(); }
        YtMusicTone.end();   // (30 s without the page asking: nothing keeps colouring YouTube Music after the LP page is gone)
    }
    private static void sessionsChanged() {
        MediaController found;
        try { found = parts.controller(app); }
        catch (SecurityException noAccess) { end(); now = without(parts.installed(app), false); return; }
        catch (RuntimeException unknown) { found = null; }
        if (found != null && ctl != null && found.getSessionToken().equals(ctl.getSessionToken())) { publish(); return; }
        attach(found);
    }
    private static void attach(MediaController c) {
        if (ctl != null) try { ctl.unregisterCallback(CB); } catch (RuntimeException gone) { /* gone */ }
        ctl = c; queue = null; queueTitle = "";
        if (c != null) {
            try { c.registerCallback(CB, handler()); } catch (RuntimeException refused) { /* read as it is now */ }
            try { queue = items(parts.queue(c)); CharSequence t = parts.queueTitle(c); queueTitle = t == null ? "" : t.toString(); } catch (RuntimeException unshared) { queue = null; }
        }
        publish();
    }
    private static List<YtMusic.Item> items(List<MediaSession.QueueItem> q) {
        if (q == null) return null;
        List<YtMusic.Item> out = new ArrayList<>(q.size());
        for (MediaSession.QueueItem i : q) {
            CharSequence t = i.getDescription().getTitle(), a = i.getDescription().getSubtitle();
            out.add(new YtMusic.Item(i.getQueueId(), t == null ? "" : t.toString(), a == null ? "" : a.toString(), i.getDescription().getMediaId()));
        }
        return out;
    }
    private static YtMusic.Session without(boolean installed, boolean access) {
        return new YtMusic.Session(installed, access, false, 0, -1, 0, 1f, 0, -1, "", "", "", "", "", -1, null, "");
    }
    /** The session as it says now, made into what the page is told (its picture compressed once a track). */
    static void publish() {
        try { read(); } finally { changed(); }
    }
    private static void read() {
        MediaController c = ctl;
        boolean installed = app != null && parts.installed(app);
        if (c == null) { boolean was = now.playing(); now = without(installed, true); buttons = List.of(); if (was) YtMusicTone.changed(); return; }
        PlaybackState p; MediaMetadata m;
        try { p = c.getPlaybackState(); m = c.getMetadata(); }
        catch (RuntimeException gone) { boolean was = now.playing(); now = without(installed, true); buttons = List.of(); if (was) YtMusicTone.changed(); return; }   // (its process died while it played: the mix's tone goes now)
        String title = text(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = text(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String album = text(m, MediaMetadata.METADATA_KEY_ALBUM);
        String id = text(m, MediaMetadata.METADATA_KEY_MEDIA_ID);
        long dur = m == null ? -1 : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        YtMusic.Session s = new YtMusic.Session(true, true, true, p == null ? 0 : p.getState(), p == null ? -1 : p.getPosition(), p == null ? 0 : p.getLastPositionUpdateTime(),
            p == null ? 1f : p.getPlaybackSpeed(), p == null ? 0 : p.getActions(), dur > 0 ? dur : -1, title, artist, album, id, "",
            p == null ? -1 : p.getActiveQueueItemId(), queue, queueTitle);
        String key = YtMusic.trackKey(s);
        // (a track's picture once: again only when its words change while it has none, as a picture often comes a moment later)
        if (!key.equals(artFor) || (m != metaSeen && !key.equals(artKey))) { artFor = key; picture(m, key); }
        metaSeen = m;
        boolean was = now.playing();
        now = new YtMusic.Session(s.installed(), s.access(), s.present(), s.state(), s.positionMs(), s.updatedAt(), s.speed(), s.actions(), s.durationMs(),
            s.title(), s.artist(), s.album(), s.mediaId(), art != null && key.equals(artKey) ? artKey : "", s.activeQueueId(), s.queue(), s.queueTitle());
        if (was != now.playing()) YtMusicTone.changed();
        List<dev.jun.gyeot.core.HiFi.Button> own = new ArrayList<>();
        if (p != null && p.getCustomActions() != null) for (PlaybackState.CustomAction a : p.getCustomActions()) {
            CharSequence name = a.getName();
            if (a.getAction() != null) own.add(new dev.jun.gyeot.core.HiFi.Button(a.getAction(), name == null ? "" : name.toString()));
        }
        buttons = List.copyOf(own);
    }
    private static String artFor = "";
    private static MediaMetadata metaSeen;
    /** The track's picture as the session gives it (a bitmap, or a content: address it may read), as a JPEG of at most 480 px. */
    private static void picture(MediaMetadata m, String key) {
        Bitmap b = null;
        if (m != null) for (String k : new String[] {MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            try { b = m.getBitmap(k); } catch (RuntimeException ignored) { b = null; }
            if (b != null) break;
        }
        if (b == null && m != null && app != null) for (String k : new String[] {MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI}) {
            String u = m.getString(k);
            if (u == null || !u.startsWith("content:")) continue;   // (a web address is not fetched: nothing of YouTube is read here)
            try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(u))) { b = in == null ? null : BitmapFactory.decodeStream(in); } catch (Exception | Error unreadable) { b = null; }
            if (b != null) break;
        }
        if (b == null) { art = null; artKey = ""; return; }
        try {
            int w = b.getWidth(), hh = b.getHeight(), most = Math.max(w, hh);
            Bitmap s = most > 480 ? Bitmap.createScaledBitmap(b, Math.max(1, w * 480 / most), Math.max(1, hh * 480 / most), true) : b;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            s.compress(Bitmap.CompressFormat.JPEG, 88, o);
            art = o.toByteArray(); artKey = key;
        } catch (RuntimeException failed) { art = null; artKey = ""; }
    }
    private static String text(MediaMetadata m, String... keys) {
        if (m == null) return "";
        for (String k : keys) { CharSequence v = m.getText(k); if (v != null && !v.toString().isBlank()) return v.toString(); }
        return "";
    }

    /* ── the page's keys ── */
    /**
     * A command to YouTube Music's own session (its transport controls), on the media thread: play, pause, toggle, stop (a
     * pause: core/YtMusic.stopAs), next, previous, seek (ms), queue (an item's id). How it went: "session", "button" (no session,
     * a play key to the app itself, core/YtMusic.resumes), "" (nothing sent).
     */
    static String send(Context c, String command, long ms, long id) {
        touch(c, false);
        String k = YtMusic.command(command);
        if (k.isEmpty()) return "";
        fresh();
        YtMusic.Session s = now;
        if (!s.present()) {
            if (!YtMusic.resumes(s, k)) return "";
            try { parts.mediaButton(app, KeyEvent.KEYCODE_MEDIA_PLAY); } catch (RuntimeException refused) { return ""; }
            log("LP · 유튜브 뮤직 세션 없음 · 재생 버튼으로 이어 틀기");
            return "button";
        }
        if ("queue".equals(k)) { handler().post(() -> pickRow(id)); return "session"; }
        handler().post(() -> {
            PICK_SEQ.incrementAndGet();   // (another key, in its turn on the media thread: a row on its way stops where it is)
            MediaController m = ctl;
            if (m == null) return;
            String cmd = "stop".equals(k) ? YtMusic.stopAs(now) : YtMusic.resolve(k, now);
            try { parts.transport(m, cmd, ms, id); } catch (RuntimeException gone) { /* the session went: the next word says so */ }
        });
        return "session";
    }

    /* ── a row of the queue tapped (준: "리스트 눌러도 재생이 안돼") ── */
    /**
     * How long one way has to show the row playing before the next is tried: skipToQueueItem; a skip step, to show the next song;
     * a start by media id or by search loads a new song from the network, so it has as long as any start (CONFIRM_MS).
     */
    static final long WAY_MS = 1200, STEP_MS = 1500;
    private static final AtomicInteger PICK_SEQ = new AtomicInteger();
    /**
     * A row of YouTube Music's queue played, on the media thread (core/YtMusic.pick): skipToQueueItem alone did nothing on 준's
     * phone (YouTube Music took it without a word; the same song played on), so each way is tried until the session plays that
     * item: skipToQueueItem, then a song at a time towards it (each step seen on the session before the next, so a skip it
     * ignores stops the way there), then playFromMediaId, then playFromSearch with its title and artist. The row is marked by
     * what the session then says (never before); when no way played it, one line to the page and 폰 기록. A newer key ends it.
     */
    private static void pickRow(long id) {
        int seq = PICK_SEQ.incrementAndGet();
        STARTS_SEQ.incrementAndGet();   // (a start's check still waiting would open his app over the row now chosen)
        YtMusic.Session s = now;
        YtMusic.Pick p = YtMusic.pick(s, id);
        if (p == null) { if (s.present() && !s.playing()) key("play"); return; }
        if (YtMusic.landed(s, p.target())) { if (!s.playing()) key("play"); return; }
        new Object() {
            int way = 0, step = 0; String stepFrom = ""; long until; boolean stepping;
            void next() {
                if (seq != PICK_SEQ.get()) return;
                if (way >= p.ways().size()) {
                    log("LP · 유튜브 뮤직 대기열 곡으로 넘어가지 못함 · " + p.target().title() + " · " + String.join(">", p.ways()));
                    tell(YtMusic.pickFailed(p.target()));
                    return;
                }
                String w = p.ways().get(way);
                MediaController m = ctl;
                if (m == null) return;
                try {
                    switch (w) {
                        case "queue" -> parts.transport(m, "queue", -1, p.target().id());
                        case "skip" -> {
                            // (the song now, as the step changes it: YouTube Music's queue starts afresh at each new song)
                            stepping = true; stepFrom = YtMusic.playingKey(now); if (stepFrom.isEmpty()) { way++; next(); return; }
                            // back: to the start of this song first (YouTube Music's player, as Media3's, takes previous past
                            // the first seconds of a song as "this song again", and the way back never moved)
                            if ("previous".equals(p.skip())) parts.transport(m, "seek", 0, -1);
                            parts.transport(m, p.skip(), -1, -1); step++;
                        }
                        case "media" -> parts.playFrom(m, "id", p.target().mediaId());
                        case "search" -> parts.playFrom(m, "search", YtMusic.searchWords(p.target()));
                        default -> { }
                    }
                } catch (RuntimeException refused) { way++; next(); return; }
                until = SystemClock.uptimeMillis() + switch (w) { case "skip" -> STEP_MS; case "queue" -> WAY_MS; default -> CONFIRM_MS; };
                handler().postDelayed(this::look, 200);
            }
            void look() {
                if (seq != PICK_SEQ.get()) return;
                YtMusic.Session n = now;
                if (YtMusic.landed(n, p.target())) { done(""); return; }
                // its queue says it is there, its song's words not yet: waited out, never taken for a miss
                boolean there = YtMusic.reached(n, p.target());
                if (stepping && !there) {
                    // one song on: the next step while the row still lies ahead the same way in the queue as it is now (core/YtMusic.walk)
                    String key = YtMusic.playingKey(n);
                    boolean moved = !key.isEmpty() && !key.equals(stepFrom), forward = p.to() > p.from();
                    int expect = (forward ? 1 : -1) * Math.max(0, p.steps() - step);
                    switch (YtMusic.walk(moved, YtMusic.ahead(n, p.target(), expect), forward, step, p.steps(), SystemClock.uptimeMillis() >= until)) {
                        case STEP -> { next(); return; }
                        case GIVE_UP -> { way++; stepping = false; next(); return; }
                        case WAIT -> { handler().postDelayed(this::look, 200); return; }
                    }
                }
                if (SystemClock.uptimeMillis() < until) { handler().postDelayed(this::look, 200); return; }
                if (there) { done(" · 곡 정보 늦음"); return; }
                way++; stepping = false; next();
            }
            void done(String note) {
                if (!now.playing()) key("play");
                log("LP · 유튜브 뮤직 대기열 곡 재생 · " + p.ways().get(way) + (stepping ? " ×" + step : "") + note);
            }
        }.next();
    }
    /** A plain key to the session as it is now (on the media thread). */
    private static void key(String cmd) {
        MediaController m = ctl;
        if (m != null) try { parts.transport(m, cmd, -1, -1); } catch (RuntimeException gone) { /* the next word says so */ }
    }

    /* ── VOLUME: the phone's media volume ── */
    static double volume(Context c) {
        AudioManager a = c.getSystemService(AudioManager.class);
        if (a == null) return -1;
        try { return YtMusic.volumeOf(a.getStreamVolume(AudioManager.STREAM_MUSIC), a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); } catch (RuntimeException no) { return -1; }
    }
    static double volume(Context c, double v) {
        AudioManager a = c.getSystemService(AudioManager.class);
        if (a == null) return -1;
        try { a.setStreamVolume(AudioManager.STREAM_MUSIC, YtMusic.volumeIndex(v, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0); } catch (RuntimeException refused) { /* do not disturb */ }
        return volume(c);
    }

    /* ── the VU meters: Android's Visualizer on the output mix, where the phone allows it ── */
    private static final ArrayDeque<Double> LEVELS = new ArrayDeque<>();
    private static final List<Double> RECENT = new ArrayList<>();
    private static volatile String vu = "off";
    private static Visualizer vis;
    private static final Visualizer.MeasurementPeakRms PEAK = new Visualizer.MeasurementPeakRms();
    private static final Runnable LISTEN = new Runnable() { @Override public void run() {
        if (vis == null) return;
        long t = SystemClock.uptimeMillis();
        if (t - levelsAt > 2500 || !now.playing()) { quiet(t - levelsAt > 10_000); return; }
        try {
            vis.getMeasurementPeakRms(PEAK);
            double db = YtMusic.levelDb(PEAK.mRms);
            synchronized (LEVELS) { LEVELS.add(db); while (LEVELS.size() > 40) LEVELS.poll(); }
            synchronized (RECENT) { RECENT.add(db); if (RECENT.size() > 60) RECENT.remove(0); }
            vu = YtMusic.silentWhilePlaying(RECENT, 60) ? "silent" : "level";
        } catch (RuntimeException failed) { vu = "refused"; quiet(true); return; }
        handler().postDelayed(this, 50);
    } };
    private static void hear() {
        if (app == null || !now.playing()) return;
        if (!parts.mayHear(app)) { vu = "permission"; return; }
        if (vis == null) {
            if ("refused".equals(vu)) return;
            try {
                Visualizer v = new Visualizer(0);
                v.setEnabled(false);
                v.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS);
                v.setEnabled(true);
                vis = v; synchronized (RECENT) { RECENT.clear(); }
            } catch (RuntimeException | UnsatisfiedLinkError refused) { vu = "refused"; return; }
            handler().post(LISTEN);
        } else { handler().removeCallbacks(LISTEN); handler().post(LISTEN); }
    }
    /** Let go once the page has not asked for levels for 10 s (paused, out of sight, another source). */
    private static final Runnable RELEASE = () -> { if (SystemClock.uptimeMillis() - levelsAt > 10_000) quiet(true); };
    /** The Visualizer paused (let go too when release, else a little later unless asked again). */
    private static void quiet(boolean release) {
        handler().removeCallbacks(LISTEN);
        handler().removeCallbacks(RELEASE);
        if (vis == null) return;
        if (!release) handler().postDelayed(RELEASE, 10_500);
        if (release) { try { vis.setEnabled(false); vis.release(); } catch (RuntimeException gone) { /* gone */ } vis = null; if (!"refused".equals(vu)) vu = "off"; }
    }

    /* ── starting his music ── */
    private static MediaBrowser browser;
    private static volatile String browse = "none", browseWhy = "";
    private static String rootId = "";
    private static final Map<String, List<YtMusic.Node>> NODES = new HashMap<>();
    /**
     * The menu of what to start (core/YtMusic.menu): the browse tree under in ("" its root) when YouTube Music answers this
     * app, asked on the media thread (the page asks again while it says "trying"); its own addresses always.
     */
    static JSONObject menu(Context c, String in) {
        touch(c, false);
        String at = in == null ? "" : in;
        handler().post(() -> browseTo(at));
        List<YtMusic.Node> list;
        synchronized (NODES) { list = NODES.get(at.isEmpty() ? rootId : at); }
        JSONObject o = YtMusic.menu(list == null && "ok".equals(browse) ? "trying" : browse, browseWhy, list);
        Jsons.put(o, "in", at);
        return o;
    }
    private static void browseTo(String in) {
        if (app == null) return;
        if (browser == null) {
            if ("refused".equals(browse)) return;
            ComponentName svc;
            try { svc = parts.browseService(app); } catch (RuntimeException unknown) { svc = null; }
            if (svc == null) { browse = "none"; browseWhy = "유튜브 뮤직에 둘러보기 서비스가 없어요"; return; }
            browse = "trying"; browseWhy = "";
            MediaBrowser[] made = new MediaBrowser[1];
            made[0] = new MediaBrowser(app, svc, new MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() { if (browser != made[0]) return; browse = "ok"; rootId = made[0].getRoot(); load(rootId); }
                @Override public void onConnectionFailed() { refused("유튜브 뮤직이 이 앱에는 둘러보기를 열어 주지 않아요"); }
                @Override public void onConnectionSuspended() { refused("유튜브 뮤직이 둘러보기를 닫았어요"); }
            }, null);
            browser = made[0];
            try { browser.connect(); } catch (RuntimeException failed) { refused("유튜브 뮤직에 연결하지 못했어요"); return; }
            handler().postDelayed(() -> { if (browser == made[0] && "trying".equals(browse)) refused("유튜브 뮤직이 답하지 않아요"); }, 6000);
            return;
        }
        if ("ok".equals(browse)) load(in.isEmpty() ? rootId : in);
    }
    private static void refused(String why) {
        browse = "refused"; browseWhy = why;
        if (browser != null) try { browser.disconnect(); } catch (RuntimeException gone) { /* gone */ }
        browser = null;
    }
    private static void load(String id) {
        MediaBrowser b = browser;
        if (b == null || id == null || id.isEmpty()) return;
        synchronized (NODES) { if (NODES.containsKey(id)) return; }
        try {
            b.subscribe(id, new MediaBrowser.SubscriptionCallback() {
                @Override public void onChildrenLoaded(String parent, List<MediaBrowser.MediaItem> children) {
                    List<YtMusic.Node> out = new ArrayList<>();
                    for (MediaBrowser.MediaItem i : children) {
                        CharSequence t = i.getDescription().getTitle(), s = i.getDescription().getSubtitle();
                        out.add(new YtMusic.Node(i.getMediaId(), t == null ? "" : t.toString(), s == null ? "" : s.toString(), i.isBrowsable(), i.isPlayable()));
                    }
                    synchronized (NODES) { NODES.put(parent, out); }
                    try { b.unsubscribe(parent); } catch (RuntimeException gone) { /* gone */ }
                }
                @Override public void onError(String parent) { synchronized (NODES) { NODES.put(parent, List.of()); } }
            });
        } catch (RuntimeException failed) { synchronized (NODES) { NODES.put(id, List.of()); } }
    }

    /**
     * Starts what the menu offered: an item of the browse tree (its session plays it, the page stays), 좋아요·슈퍼믹스·보관함
     * (his app's session plays the address when it takes one; else his app opens it), or words to search (the session's own
     * play-from-search when it takes one; else MediaPlay's). The answer says how it went; when his app came to the front, the
     * LP page comes back once it plays.
     */
    static JSONObject start(Context c, String key, String words, Consumer<Intent> opener) { return start(c, key, words, opener, true); }
    /**
     * page: the LP page asked (the page comes back once his app plays, and is told when a start was ignored); false for the AIs'
     * hifi (HiFiRunner checks the start itself, and the screen the user is on stays).
     */
    static JSONObject start(Context c, String key, String words, Consumer<Intent> opener, boolean page) {
        PICK_SEQ.incrementAndGet();   // (a newer choice: a queue row still on its way stops where it is, never skipping past this one)
        int seq = STARTS_SEQ.incrementAndGet();  // Invalidate older start callbacks, even when this start needs no session retry.
        touch(c, false);
        fresh();
        YtMusic.Session s = now;
        if (!s.installed()) return Jsons.obj("ok", false, "say", YtMusic.need(s).line());
        if (key != null && key.startsWith("id:")) {
            String id = key.substring(3);
            if (!"ok".equals(browse) || id.isEmpty() || id.length() > 512) return Jsons.obj("ok", false, "say", "둘러보기가 닫혀 있어요");
            String before = YtMusic.trackKey(s);
            handler().post(() -> {
                MediaBrowser b = browser;
                if (b == null || !b.isConnected()) return;
                try { parts.playFrom(new MediaController(app, b.getSessionToken()), "id", id); } catch (RuntimeException failed) { /* below */ }
            });
            confirm(before, s.playing(), YtMusic.position(s, SystemClock.elapsedRealtime()), "고른 곡", null, page);
            return Jsons.obj("ok", true, "how", "browse");
        }
        String before = YtMusic.trackKey(s);
        if (words != null && !words.isBlank()) {
            String q = words.strip();
            if (q.length() > 80) q = q.substring(0, 80);
            String fq = q;
            // LP named requests use the same search/open/verification as direct voice playback. Some
            // YouTube Music sessions advertise FROM_SEARCH but ignore it, costing five seconds.
            if (page) {
                parts.search(c, fq, result -> {
                    if (seq != STARTS_SEQ.get()) return;
                    if (!confirmedSearch(result)) {
                        String unconfirmed = "요청한 곡이 재생됐는지 확인하지 못했어요";
                        tell(result == null ? unconfirmed : result.optString("say", unconfirmed));
                        return;
                    }
                    MAIN.post(() -> {
                        if (seq == STARTS_SEQ.get()) returnToDeck(c);
                    });
                });
                return Jsons.obj("ok", true, "how", "app");
            }
            if (s.present() && s.can(YtMusic.FROM_SEARCH)) {
                handler().post(() -> { MediaController m = ctl; if (m != null) try { parts.playFrom(m, "search", fq); } catch (RuntimeException failed) { /* below */ } });
                confirm(before, s.playing(), YtMusic.position(s, SystemClock.elapsedRealtime()), "'" + fq + "'", () -> parts.search(app, fq, r -> { /* MediaPlay logs the result. */ }), false);
                return Jsons.obj("ok", true, "how", "session");
            }
            parts.search(c, q, r -> { /* MediaPlay's answer goes to the phone log */ });
            return Jsons.obj("ok", true, "how", "app");
        }
        YtMusic.Start st = key != null && key.startsWith("v:") ? found(key.substring(2))
            : key != null && (key.startsWith("l:") || key.startsWith("a:")) ? dev.jun.gyeot.core.YtMusicArtist.start(key) : YtMusic.start(key);
        if (st == null) return Jsons.obj("ok", false, "say", "무엇을 틀지 모르겠어요");
        Uri uri = Uri.parse(st.uri());
        Runnable open = () -> {
            opener.accept(new Intent(Intent.ACTION_VIEW, uri).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            log("LP · 유튜브 뮤직 열기 · " + st.title());
            if (st.plays() && page) comeBack(before);
        };
        if (st.plays() && s.present() && s.can(YtMusic.FROM_URI)) {
            handler().post(() -> { MediaController m = ctl; if (m != null) try { parts.playFrom(m, "uri", st.uri()); } catch (RuntimeException failed) { /* below */ } });
            confirm(before, s.playing(), YtMusic.position(s, SystemClock.elapsedRealtime()), st.title(), open, page);
            return Jsons.obj("ok", true, "how", "session");
        }
        open.run();
        return Jsons.obj("ok", true, "how", "app");
    }
    /** A song found by name (찾기), played by its own address in his YouTube Music (null: not a YouTube id). */
    private static YtMusic.Start found(String id) {
        String uri = YtMusic.videoUri(id);
        return uri.isEmpty() ? null : new YtMusic.Start("v:" + id, "찾은 곡", "", uri, true);
    }
    /**
     * 찾기: songs by name from YouTube's own search (MyTubeClient, as 마이튜브 reads it: no login, nothing of his sent but the
     * words), on the request thread (never the main thread). Each row plays by its address in his YouTube Music. When the words
     * name an artist (한로로, 한로로 노래), YouTube Music's own artist comes first, asked at the same time (core/YtMusicArtist):
     * a row for all the artist's songs and each of them, played with the artist's list after it, so YouTube Music's queue is the
     * artist's songs and not its radio (준: "한로로를 찾기로 찾아서 노래 재생하면 다른게 유튜브뮤직 알고리즘으로 같이 들어가버려").
     */
    static JSONObject find(Context c, String words) { return find(c, words, 30_000); }
    /** artistMs: how long YouTube Music's artist is waited for after YouTube's search answered (a play by voice waits less). */
    static JSONObject find(Context c, String words, long artistMs) {
        touch(c, false);
        String q = words == null ? "" : words.strip();
        if (q.isEmpty()) return YtMusic.found(List.of(), "");
        if (q.length() > 80) q = q.substring(0, 80);
        String fq = q;
        java.util.concurrent.FutureTask<dev.jun.gyeot.core.YtMusicArtist.Songs> artist = new java.util.concurrent.FutureTask<>(() -> {
            try { return parts.artist(fq); }
            catch (Exception failed) { log("LP · 유튜브 뮤직 아티스트를 찾지 못함 · " + failed.getMessage()); return null; }
        });
        Thread asking = new Thread(artist, "ytm-artist");
        asking.setDaemon(true);
        asking.start();
        List<String[]> songs = new ArrayList<>();
        boolean searched = true;
        try { for (dev.jun.gyeot.core.MyTube.Video v : parts.search(q)) songs.add(new String[] {v.id(), v.title(), v.channel()}); }
        catch (Exception failed) { searched = false; }
        dev.jun.gyeot.core.YtMusicArtist.Songs a;
        try { a = artist.get(artistMs, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (Exception late) { artist.cancel(true); a = null; }
        String why = !searched ? "찾지 못했어요 · 인터넷 연결을 확인해 주세요" : songs.isEmpty() ? "'" + q + "'(으)로 찾은 곡이 없어요" : "";
        return dev.jun.gyeot.core.YtMusicArtist.found(a, songs, why);
    }
    /** How long a start through the session has to show something new playing before it counts as ignored. */
    static final long CONFIRM_MS = 5000;
    private static final AtomicInteger STARTS_SEQ = new AtomicInteger();
    /**
     * A start sent through the session, checked (YouTube Music may quietly ignore it): once something new plays within
     * CONFIRM_MS (core/YtMusic.started) nothing more; else it is written to 폰 기록, the page is told, and the way that does not
     * need the session runs (his app opens the address, MediaPlay searches), when there is one. A newer start ends the check.
     */
    private static void confirm(String before, boolean wasPlaying, long beforePos, String what, Runnable fallback, boolean page) {
        int seq = STARTS_SEQ.incrementAndGet();
        long until = SystemClock.uptimeMillis() + CONFIRM_MS;
        Runnable look = new Runnable() { @Override public void run() {
            if (seq != STARTS_SEQ.get()) return;
            touch(app, false);
            if (YtMusic.started(now, before, wasPlaying, beforePos, SystemClock.elapsedRealtime())) return;
            if (SystemClock.uptimeMillis() < until) { handler().postDelayed(this, 400); return; }
            log("LP · 유튜브 뮤직이 세션으로 보낸 재생을 하지 않음 · " + what + (fallback == null ? "" : " · 앱으로 엽니다"));
            if (page) tell(fallback == null ? "유튜브 뮤직이 " + what + "을(를) 틀지 않았어요" : "유튜브 뮤직이 바로 틀지 않아 앱에서 열어요");
            if (fallback != null) try { fallback.run(); } catch (RuntimeException failed) { log("LP · 유튜브 뮤직 열기 실패"); }
        } };
        handler().postDelayed(look, 400);
    }
    /** A new or moving unrelated track is not confirmation of the named request. */
    static boolean confirmedSearch(JSONObject result) {
        return result != null && result.optBoolean("ok") && result.optBoolean("checked")
            && result.optBoolean("started") && result.optBoolean("playing") && !result.optString("title").isBlank();
    }
    private static void returnToDeck(Context c) {
        String route;
        try { route = parts.comeBack(c); } catch (RuntimeException refused) { route = "refused"; }
        log("LP · 유튜브 뮤직 재생 확인 · LP 페이지로 " + (DeviceActionRunner.started(route) ? "돌아옴" : "돌아오지 못함 (" + route + ")"));
    }
    /** A word for the page about a start (said once there: saidN counts them). */
    private static volatile String said = "";
    private static final AtomicInteger saidN = new AtomicInteger();
    private static void tell(String words) { said = words; saidN.incrementAndGet(); }
    /** Once his app plays something new (15 s at most), the home screen's LP page again, where Android lets it come. */
    private static void comeBack(String before) {
        int seq = STARTS_SEQ.get();
        long until = SystemClock.uptimeMillis() + 15_000;
        Runnable look = new Runnable() { @Override public void run() {
            if (seq != STARTS_SEQ.get()) return;
            touch(app, false);
            YtMusic.Session s = now;
            if (s.playing() && !YtMusic.trackKey(s).equals(before)) {
                Context c = app;
                MAIN.post(() -> { if (seq == STARTS_SEQ.get()) returnToDeck(c); });
                return;
            }
            if (SystemClock.uptimeMillis() < until) handler().postDelayed(this, 500);
            else log("LP · 유튜브 뮤직 재생 확인 안 됨 · 15초");
        } };
        handler().postDelayed(look, 800);
    }
    static void log(String line) { try { ((GyeotApp) app).store().phoneLog(line); } catch (RuntimeException | Error noStore) { /* tests */ } }

    /** (for checks) back to nothing. */
    static void reset() {
        Handler on = handler();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        on.post(() -> { try { end(); } finally { done.countDown(); } });
        try { done.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        now = YtMusic.Session.NONE; buttons = List.of(); changed = null; live = false; said = ""; STARTS_SEQ.incrementAndGet(); askedAt = 0; levelsAt = 0; retryAt = 0; art = null; artKey = ""; artFor = ""; vu = "off"; browse = "none"; browseWhy = "";
        synchronized (LEVELS) { LEVELS.clear(); }
        synchronized (RECENT) { RECENT.clear(); }
        parts = new Parts();
        YtMusicTone.reset();
    }
    /** (for checks) the watch let go, as after 30 s without an ask (what it last read stays in now). */
    static void letGo() {
        CountDownLatch done = new CountDownLatch(1);
        handler().post(() -> { try { end(); } finally { done.countDown(); } });
        try { done.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }
    /** (for checks) runs what waits on the media thread, and waits for it. */
    static void settle() {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        handler().post(done::countDown);
        try { done.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }
}
