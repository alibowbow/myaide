package dev.jun.gyeot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.jun.gyeot.core.PagePaint;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.MyTubeBook;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;

/**
 * 마이튜브's player: one page of the app's own browser engine (the AI 브라우저's, so a YouTube sign-in there is the
 * player's too: with Premium there are no ads) playing YouTube's phone page, one video of the queue after another. The
 * browser bridge on the page (content.js, mytube) says when the video plays, pauses and ends; at its end the next one
 * loads, and a music feed that runs out chooses more songs by itself. The page shows in 마이튜브's screen while it is open
 * (attach); with 화면 꺼져도 계속 재생 on it keeps playing without it (MyTubeService holds the app up), otherwise it pauses.
 * One for the app; main thread.
 */
final class MyTubePlayer {
    private static MyTubePlayer instance;
    static synchronized MyTubePlayer get(Context context) { if (instance == null) instance = new MyTubePlayer(context.getApplicationContext()); return instance; }
    /** The setting: go on playing with the screen off or another app in front (for YouTube Premium members). */
    static final String BACKGROUND = "mytubeBackground";
    /** The setting: the picture quality (core/MyTube's QUALITY_CODES). */
    static final String QUALITY = "mytubeQuality";

    private final Context context; private final AppStore store; private final MyTubeBook book;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private GeckoSession session; private WebExtension.Port port; private GeckoView view;
    private MyTube.Feed feed; private final List<MyTube.Video> queue = new ArrayList<>(); private int at = -1;
    private boolean playing, wantPlay, refilling, onScreen;
    /** The page bridge is bound to this page: until then a load waits (the page would load with no one to start it). */
    private boolean bound; private String pendingUri;
    /** Paused because 마이튜브's screen was left with 화면 꺼져도 계속 재생 off: it goes on when the screen comes back. */
    private boolean leftPaused;
    /** YouTube's sign-in is open in the page; the pages it went through (address without its query, for the phone log). */
    private boolean signingIn, sawAccounts, onYouTube; private final List<String> signInPath = new ArrayList<>();
    /** 유튜브 화면: a YouTube page shown as YouTube shows it (a channel with its tabs and sorting, Shorts with their swipe). */
    private boolean browsing; private String browseUrl = "";
    /** 배속: the speed every video plays at (sent again as each one starts, since YouTube resets it). */
    private float rate = 1f;
    /** YouTube's own sign-in: Google's, coming back through YouTube's sign-in handler so YouTube itself is signed in. */
    static final String SIGN_IN = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&hl=ko&continue="
        + java.net.URLEncoder.encode("https://www.youtube.com/signin?action_handle_signin=true&app=m&hl=ko&next=" + java.net.URLEncoder.encode("https://m.youtube.com/", java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.UTF_8);
    private String status = "";
    /**
     * The page back on screen (core/PagePaint, as the AI browser's; 준, 2026-12-10: "가끔 그런 현상이 있어 로그인도 안되고 재생도 안
     * 되고 흰 화면만 뜨는 경우"): watched from when the page is put on 마이튜브's screen and at each new page, until Gecko says it
     * showed something or a picture of it has something on it. A white one is put on the screen again, then opened anew where it
     * was, then 마이튜브 says so; each step once, in the phone log. The page's loading (onPageStart … onPageStop) and when it last
     * moved, so a load that moves is left alone. The page's address, for the log.
     */
    private final PagePaint paint = new PagePaint();
    private boolean loading; private long movedAt; private String pageUrl = "";
    /** What the page said of the picture: the quality playing, those the video has, and whether it can be changed there. */
    private String qualityNow = ""; private List<String> levels = List.of(); private boolean qualitySettable = true;
    private final AtomicReference<Runnable> cancel = new AtomicReference<>();
    /** A capture asked of the page, told when it is saved (or why not). */
    private java.util.function.Consumer<String> capturing;

    private MyTubePlayer(Context context) {
        this.context = context; this.store = ((GyeotApp) context).store(); this.book = MyTubeClient.book(context);
    }
    void listen(Runnable l) { listeners.addIfAbsent(l); }
    void unlisten(Runnable l) { listeners.remove(l); }
    private void changed() { for (Runnable l : listeners) l.run(); MyTubeService.update(context); }

    MyTube.Feed feed() { return feed; }
    MyTube.Video current() { return at >= 0 && at < queue.size() ? queue.get(at) : null; }
    List<MyTube.Video> queue() { return new ArrayList<>(queue); }
    int index() { return at; }
    boolean playing() { return playing; }
    boolean active() { return current() != null; }
    String status() { return status; }
    boolean signingIn() { return signingIn; }
    boolean browsing() { return browsing; }
    String browseUrl() { return browseUrl; }
    float rate() { return rate; }
    /** On unless turned off: the screen left (home, another app, the screen off) keeps it playing. */
    boolean background() { return store.settings.getBoolean(BACKGROUND, true); }
    boolean liked() { MyTube.Video v = current(); return v != null && feed != null && book.liked(feed.id(), v.id()); }
    /** The chosen quality (a QUALITY_CODES code). */
    String quality() { String q = store.settings.getString(QUALITY, "auto"); return q == null ? "auto" : q; }
    /** What plays now, for the screen: "720p", or "" before the page said. */
    String qualityNow() { return MyTube.qualityName(qualityNow); }
    boolean qualitySettable() { return qualitySettable; }
    /** The qualities this video has, as they read (1080p, 720p, …). */
    List<String> levels() { List<String> out = new ArrayList<>(); for (String l : levels) { String n = MyTube.qualityName(l); if (!n.isEmpty() && !"자동".equals(n)) out.add(n); } return out; }
    /** A new quality: kept, and applied to what plays. */
    void quality(String code) {
        store.settings.edit().putString(QUALITY, code).apply();
        sendQuality("quality"); changed();
    }

    // ── the page ─────────────────────────────────────────────────────────────
    private GeckoSession session() {
        if (session != null) return session;
        GeckoSession s = new GeckoSession(new GeckoSessionSettings.Builder().userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_MOBILE).build());
        // The video plays with sound without a tap on the page.
        s.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession session, ContentPermission permission) {
                if (permission.permission == PERMISSION_AUTOPLAY_AUDIBLE || permission.permission == PERMISSION_AUTOPLAY_INAUDIBLE) return GeckoResult.fromValue(ContentPermission.VALUE_ALLOW);
                return null;
            }
        });
        // The page's process killed (the phone needed memory) or crashed: opened again where it was, so playing or a
        // sign-in does not just stop.
        s.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onKill(GeckoSession session) { main.post(() -> revive(s, false)); }
            @Override public void onCrash(GeckoSession session) { main.post(() -> revive(s, true)); }
            @Override public void onFirstContentfulPaint(GeckoSession session) { main.post(() -> { if (s == MyTubePlayer.this.session) drawn(); }); }
            @Override public void onPaintStatusReset(GeckoSession session) { main.post(() -> { if (s == MyTubePlayer.this.session) { paint.reset(); watchPaint(); } }); }
        });
        s.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStart(GeckoSession session, String url) { main.post(() -> {
                if (s != MyTubePlayer.this.session) return;
                long now = SystemClock.elapsedRealtime(); loading = true; movedAt = now; paint.newPage(now); watchPaint();
            }); }
            @Override public void onProgressChange(GeckoSession session, int progress) { main.post(() -> { if (s == MyTubePlayer.this.session) movedAt = SystemClock.elapsedRealtime(); }); }
            @Override public void onPageStop(GeckoSession session, boolean success) { main.post(() -> { if (s == MyTubePlayer.this.session) { loading = false; movedAt = SystemClock.elapsedRealtime(); } }); }
        });
        s.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public void onLocationChange(GeckoSession session, String url, List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean gesture) {
                main.post(() -> { if (s == MyTubePlayer.this.session && url != null) pageUrl = url; followed(url); });
            }
        });
        BrowserRuntime shared = BrowserRuntime.get(context);
        s.open(shared.runtime);
        shared.bridge().accept(extension -> { s.getWebExtensionController().setMessageDelegate(extension, new WebExtension.MessageDelegate() {
            @Override public void onConnect(WebExtension.Port connected) {
                if (connected.sender.session != s || !connected.sender.isTopLevel()) { connected.disconnect(); return; }
                connected.setDelegate(new WebExtension.PortDelegate() {
                    @Override public void onPortMessage(Object message, WebExtension.Port source) {
                        if (!(message instanceof JSONObject json)) return;
                        main.post(() -> {
                            if (json.optBoolean("ready")) {
                                port = source;
                                if (active()) { if (wantPlay) sendQuality("watch"); else send("pause"); }
                                // A YouTube page in the player (a Short above all): the page drops its own top bar.
                                if (browsing) send("browse");
                                // Each YouTube page tells whether it is signed in (마이튜브 설정's 유튜브 로그인 line); during
                                // the sign-in, once back on YouTube from Google's pages.
                                if (!signingIn || sawAccounts && onYouTube) send("account");
                            }
                            JSONObject event = json.optJSONObject("mytube");
                            if (event != null && source == port) heard(event);
                        });
                    }
                    @Override public void onDisconnect(WebExtension.Port source) { main.post(() -> { if (port == source) port = null; }); }
                });
            }
        }, BrowserEngine.NATIVE);
            // Bound before the first page loads: a page loaded earlier would have no one to start it.
            main.post(() -> { bound = true; String uri = pendingUri; pendingUri = null; if (uri != null && session == s) s.loadUri(uri); });
        }, failed -> main.post(() -> {
            // Without the bridge the page still loads: its own ▶ plays it (the app cannot start or follow it).
            bound = true; String uri = pendingUri; pendingUri = null; if (uri != null && session == s) s.loadUri(uri);
            status = "플레이어 연결을 준비하지 못했어요 · 화면의 ▶로 재생할 수 있어요 · 앱을 다시 열면 고쳐져요"; changed();
        }));
        session = s;
        return s;
    }
    private void send(String command) {
        WebExtension.Port p = port;
        if (p != null) try { p.postMessage(dev.jun.gyeot.core.Jsons.obj("mytube", command)); } catch (RuntimeException gone) {}
    }
    /** A command that carries the chosen quality (watch: start this page's video; quality: apply it now). */
    private void sendQuality(String command) {
        WebExtension.Port p = port;
        if (p != null) try { p.postMessage(dev.jun.gyeot.core.Jsons.obj("mytube", dev.jun.gyeot.core.Jsons.obj("command", command, "quality", quality()))); } catch (RuntimeException gone) {}
    }
    /** Opens an address in the page once the bridge is bound to it. */
    private void open(String uri) {
        GeckoSession s = session(); s.setActive(true);
        if (bound) s.loadUri(uri); else pendingUri = uri;
    }
    /** Shows the page in 마이튜브's screen (its GeckoView); what was paused by leaving goes on. */
    void attach(GeckoView shown) {
        onScreen = true;
        if (view != shown) { view = shown; shown.setSession(session()); }
        session().setActive(true);
        // Put on the screen (back to 마이튜브, a video or the sign-in chosen): watched afresh until it shows something.
        paint.shown(SystemClock.elapsedRealtime()); watchPaint();
        if (leftPaused) { leftPaused = false; if (active() && !wantPlay) resume(); }
    }
    /**
     * The screen is gone (another menu, another app, the screen off), always the same way: with 화면 꺼져도 계속 재생 it plays
     * on (MyTubeService holds the app up), without it it pauses (also a video still loading, and one the page would start
     * by itself) and goes on when the screen is back. A sign-in waiting on another app (a code, a prompt) stays as it is.
     */
    void detach(GeckoView shown) {
        onScreen = false; paint.hidden(); main.removeCallbacks(paintWatch);
        if (view == shown) { try { shown.releaseSession(); } catch (RuntimeException ignored) {} view = null; }
        if (session == null) return;
        if (signingIn) { session.setActive(true); return; }
        if (!active()) { session.setActive(false); return; }
        if (background()) { session.setActive(true); if (wantPlay || playing) MyTubeService.start(context); return; }
        if (wantPlay || playing) { pause(); leftPaused = true; status = "화면을 떠나서 멈췄어요 · 돌아오면 이어서 재생해요"; changed(); }
        session.setActive(false);
    }
    /** The page's process went away: the page opens again, at the video or sign-in it was on. */
    private void revive(GeckoSession which, boolean closed) {
        if (which != session) return;
        store.phoneLog("마이튜브 · 페이지가 " + (closed ? "멈춰" : "휴대폰 메모리 정리로 닫혀") + " 다시 열었어요");
        reopen(which, closed);
    }
    /** The page opened again where it was: in a new session (closed) or the same one. The paint watch's steps stand. */
    private void reopen(GeckoSession which, boolean closed) {
        port = null;
        if (closed) {
            GeckoView shown = view; session = null; bound = false; pendingUri = null; loading = false;
            try { which.close(); } catch (RuntimeException ignored) {}
            if (shown != null) {
                try { shown.releaseSession(); } catch (RuntimeException ignored) {}
                view = shown; shown.setSession(session()); session().setActive(true);
                paint.newPage(SystemClock.elapsedRealtime()); watchPaint();
            }
        }
        if (signingIn) open(SIGN_IN);
        else if (browsing) open(browseUrl);
        else if (active()) { boolean resume = wantPlay || playing; load(at); if (!resume) { wantPlay = false; status = "멈춤"; changed(); } }
    }

    // ── the page back on screen (core/PagePaint) ─────────────────────────────
    private void watchPaint() { main.removeCallbacks(paintWatch); if (onScreen && view != null && paint.onScreen()) main.postDelayed(paintWatch, 500); }
    private final Runnable paintWatch = new Runnable() {
        @Override public void run() {
            GeckoView shown = view; GeckoSession s = session;
            if (!onScreen || shown == null || s == null) return;
            PagePaint.Act act = paint.check(SystemClock.elapsedRealtime(), loading, movedAt);
            if (act == PagePaint.Act.LOOK) look(shown, s); else paintStep(act);
            if (paint.onScreen() && !paint.isPainted() && paint.step() < 3) main.postDelayed(this, 500);
        }
    };
    /** Gecko showed the page: nothing more to do, and a word that it could not be drawn goes. */
    private void drawn() {
        paint.painted();
        if (PagePaint.TUBE_STUCK.equals(status)) { status = ""; changed(); }
    }
    /** One picture of the page as it is on screen: blank (one clear colour, or none could be taken) takes the next step. */
    private void look(GeckoView shown, GeckoSession s) {
        GeckoResult<android.graphics.Bitmap> shot;
        try { shot = shown.capturePixels(); } catch (RuntimeException failed) { shot = null; }
        java.util.function.Consumer<Boolean> seen = blank -> main.post(() -> {
            if (view != shown || session != s) return;
            if (!blank) { drawn(); return; }
            paintStep(paint.looked(SystemClock.elapsedRealtime(), true));
        });
        if (shot == null) { seen.accept(true); return; }
        shot.accept(bitmap -> seen.accept(blankPicture(bitmap)), failure -> seen.accept(true));
    }
    /** The picture sampled on a 48 × 48 grid (core/PagePaint.blank); the bitmap is let go. */
    private static boolean blankPicture(android.graphics.Bitmap bitmap) {
        if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return true;
        try {
            int n = 48, w = bitmap.getWidth(), h = bitmap.getHeight(); int[] samples = new int[n * n];
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) samples[y * n + x] = bitmap.getPixel(Math.min(w - 1, x * w / n), Math.min(h - 1, y * h / n));
            return PagePaint.blank(samples, n, n);
        } finally { bitmap.recycle(); }
    }
    /** A step for a page that stayed white, written to the phone log with how long. */
    private void paintStep(PagePaint.Act act) {
        if (act == null || act == PagePaint.Act.NONE || act == PagePaint.Act.LOOK) return;
        GeckoView shown = view; GeckoSession s = session;
        if (shown == null || s == null) return;
        String host = ""; try { host = android.net.Uri.parse(pageUrl).getHost(); } catch (RuntimeException ignored) {}
        store.phoneLog(PagePaint.tubeLine(act, host, paint.since(SystemClock.elapsedRealtime())));
        switch (act) {
            // The display let go and taken again: Gecko starts drawing this page into the screen anew.
            case REATTACH -> { try { shown.releaseSession(); } catch (RuntimeException ignored) {} s.setActive(true); shown.setSession(s); }
            // A new page where it was (the video, the sign-in, the YouTube page): its content process asked anew.
            case RELOAD -> reopen(s, true);
            case TELL -> { status = PagePaint.TUBE_STUCK; changed(); }
            default -> { }
        }
    }

    // ── playing ──────────────────────────────────────────────────────────────
    /** Plays the list from index, as the given feed's. */
    void play(MyTube.Feed from, List<MyTube.Video> list, int index) {
        if (list == null || list.isEmpty()) return;
        feed = from; queue.clear(); queue.addAll(list); load(Math.max(0, Math.min(index, list.size() - 1)));
    }
    private void load(int index) {
        at = index; MyTube.Video v = current(); if (v == null) return; retried.clear();
        signingIn = false; browsing = false;
        // Off the screen without background play, the next video waits (paused) for the screen to come back.
        wantPlay = onScreen || background(); playing = false; qualityNow = ""; levels = List.of(); qualitySettable = true;
        status = wantPlay ? "불러오는 중" : "다음 영상 준비됨 · 돌아오면 재생해요"; if (!wantPlay) leftPaused = true;
        open(MyTube.watch(v.id()));
        if (feed != null) try { book.playedNow(feed.id(), v.id()); } catch (Exception ignored) {}
        if (background()) MyTubeService.start(context);
        changed();
    }
    /** Pauses what plays (or is about to), else plays: as the page is, not as it was asked. */
    void toggle() { if (playing || wantPlay && "불러오는 중".equals(status)) pause(); else resume(); }
    void pause() { wantPlay = false; send("pause"); status = "멈춤"; changed(); }
    /** When the page stopped by itself and was played again (the last minute's tries), so a page that keeps stopping is not fought. */
    private final java.util.ArrayDeque<Long> retried = new java.util.ArrayDeque<>();
    private boolean retry(MyTube.Video v, JSONObject event) {
        long now = System.currentTimeMillis();
        while (!retried.isEmpty() && now - retried.peekFirst() > 60_000) retried.removeFirst();
        if (retried.size() >= 3) return false;
        retried.addLast(now);
        store.phoneLog("마이튜브 · 페이지가 스스로 멈춰 다시 재생 (" + retried.size() + "/3) · " + state(event));
        status = "끊겨서 다시 재생하는 중… (" + retried.size() + "/3)"; changed();
        main.postDelayed(() -> { if (current() == v && !playing && wantPlay && active()) send("play"); }, 1500);
        return true;
    }
    /** Why it stays stopped after the tries, in words: no data (the connection), or a play the page refused. */
    private static String stopped(JSONObject event) {
        String why = event.optString("why");
        if (event.optInt("ready", 4) < 3 && event.optDouble("ahead", 0) < 1) return "영상 데이터가 오지 않아 멈췄어요 · 인터넷이 느리거나 유튜브가 응답하지 않아요 · ▶를 눌러 다시 해 보세요";
        if (!why.isEmpty()) return "유튜브 페이지가 재생을 거부했어요 (" + why + ") · ▶를 눌러 보세요";
        return "유튜브 페이지가 스스로 멈췄어요 · ▶를 눌러 다시 재생해요";
    }
    private static String state(JSONObject event) {
        return "준비 " + event.optInt("ready", -1) + " · 네트워크 " + event.optInt("net", -1) + " · 앞에 받아 둔 " + event.optDouble("ahead", 0) + "초" + (event.optString("why").isEmpty() ? "" : " · " + event.optString("why"));
    }
    void resume() { if (!active()) return; retried.clear(); wantPlay = true; if (session != null) session.setActive(true); send("play"); status = "재생 중"; if (background()) MyTubeService.start(context); changed(); }
    void previous() { if (at > 0) load(at - 1); }
    /** 앞뒤 이동: seconds forward (or back, negative) from where the video is. */
    void seek(int seconds) { if (active()) post(dev.jun.gyeot.core.Jsons.obj("command", "seek", "by", seconds)); }
    /** 타임라인: to this second of the video, when it is the one playing; false when another one is. */
    boolean seekTo(String id, int second) {
        MyTube.Video v = current(); if (v == null || !v.id().equals(id)) return false;
        post(dev.jun.gyeot.core.Jsons.obj("command", "seek", "to", Math.max(0, second)));
        if (!playing) resume();
        return true;
    }
        /** 배속: 0.25 to 2; it stays for the next videos too. */
    void rate(float value) { rate = Math.max(0.25f, Math.min(2f, value)); if (active()) sendRate(); changed(); }
    private void sendRate() { post(dev.jun.gyeot.core.Jsons.obj("command", "rate", "rate", (double) rate)); }
    private void post(JSONObject command) {
        WebExtension.Port p = port;
        if (p != null) try { p.postMessage(dev.jun.gyeot.core.Jsons.obj("mytube", command)); } catch (RuntimeException gone) {}
    }
    /**
     * 유튜브 화면: a YouTube page in the player's page, as YouTube shows it (a channel's page with its 동영상 · Shorts · 라이브 tabs
     * and 인기순, a Short with its swipe to the next); what played stops. 끝내기 brings the list back.
     */
    void browse(String url) {
        wantPlay = false; playing = false; queue.clear(); at = -1; leftPaused = false; signingIn = false;
        browsing = true; browseUrl = url; status = "";
        open(url); changed();
    }
    void next() {
        if (at + 1 < queue.size()) { load(at + 1); return; }
        // A music feed goes on: more songs chosen afresh, away from what just played.
        if (feed != null && feed.kind() == MyTube.Kind.MUSIC) { refill(); return; }
        wantPlay = false; playing = false; status = "목록을 다 봤어요"; changed();
    }
    void like() {
        MyTube.Video v = current(); if (v == null || feed == null) return;
        try { if (book.liked(feed.id(), v.id())) book.unlike(feed.id(), v.id()); else book.mark(feed.id(), v, true); } catch (Exception ignored) {}
        changed();
    }
    /** Not for me: remembered (the next choice stays away from it) and the next one plays. */
    void skip() {
        MyTube.Video v = current(); if (v == null) return;
        if (feed != null) try { book.mark(feed.id(), v, false); } catch (Exception ignored) {}
        next();
    }
    /** Stops and forgets the queue; the page goes blank. */
    void stop() {
        wantPlay = false; playing = false; queue.clear(); at = -1; status = "";
        Runnable abort = cancel.getAndSet(null); if (abort != null) abort.run();
        pendingUri = null;
        signingIn = false; browsing = false; leftPaused = false;
        if (session != null) { session.loadUri("about:blank"); session.setActive(onScreen); }
        MyTubeService.stop(context); changed();
    }
    /** Opens YouTube's sign-in in the player's page (the AI 브라우저 shares it). */
    void signIn() {
        wantPlay = false; playing = false; queue.clear(); at = -1; status = "유튜브 로그인"; leftPaused = false;
        signingIn = true; browsing = false; sawAccounts = false; onYouTube = false; signInPath.clear();
        store.phoneLog("마이튜브 · 유튜브 로그인 시작");
        open(SIGN_IN);
        changed();
    }

    private void heard(JSONObject event) {
        String what = event.optString("event"); MyTube.Video v = current();
        if ("account".equals(what)) { signedIn(event.optBoolean("loggedIn"), event.optBoolean("known")); return; }
        if ("frame".equals(what)) { framed(event); return; }
        // Only the video this queue is on: an ad, or a video YouTube moved on to by itself, is not it. A start that never
        // came is told from any page (a sign-in or check page has no video id).
        if (v == null || !"stuck".equals(what) && !v.id().equals(MyTube.idOf(event.optString("url")))) return;
        switch (what) {
            // The page plays (by the app's word, by itself or by a tap on it): followed, never fought.
            case "playing" -> {
                // Off the screen without background play nothing plays (the page starting a video by itself included).
                if (!onScreen && !background()) { send("pause"); leftPaused = true; return; }
                playing = true; wantPlay = true; status = event.optBoolean("ad") ? "광고 재생 중" : "재생 중";
                // 마이튜브 plays: 배경음악 (Lyria) stops.
                LyriaPlayer.stopIfPlaying();
                if (rate != 1f && !event.optBoolean("ad")) sendRate(); // YouTube starts each video at 1×
                changed();
            }
            case "paused" -> {
                playing = false;
                // The page stopped by itself while it should play (its data stopped coming, a play it refused): played
                // again, up to three times a minute, then the reason is shown (준: "이런 재생이 안되는 오류는 왜일까").
                if (event.optBoolean("self") && !event.optBoolean("ad") && retry(v, event)) return;
                wantPlay = false; status = event.optBoolean("self") ? stopped(event) : "멈춤"; changed();
            }
            case "stalling" -> {
                status = "영상 데이터가 오지 않아요 · " + (event.optDouble("ahead", 0) < 1 ? "인터넷이 느리거나 끊긴 것 같아요" : "불러오는 중이에요");
                store.phoneLog("마이튜브 · 재생이 멈칫함 · " + state(event)); changed();
            }
            case "ended" -> next();
            case "error" -> { status = "재생할 수 없는 영상이라 다음으로 넘겨요"; changed(); main.postDelayed(() -> { if (current() == v) next(); }, 1500); }
            case "stuck" -> {
                status = "재생이 시작되지 않았어요 · 화면의 ▶를 눌러 보세요";
                store.phoneLog("마이튜브 · 재생이 시작되지 않음 · " + event.optString("page") + " · 플레이어 " + (event.optBoolean("player") ? "있음" : "없음")
                    + " · 상태 " + event.opt("state") + " · 영상 " + (event.optBoolean("video") ? "있음(" + event.optInt("ready") + ")" : "없음")
                    + (event.optString("why").isEmpty() ? "" : " · " + event.optString("why")));
                changed();
            }
            case "quality" -> {
                qualityNow = event.optString("quality"); qualitySettable = event.optBoolean("settable", true);
                List<String> got = new ArrayList<>(); org.json.JSONArray list = event.optJSONArray("levels");
                for (int i = 0; list != null && i < list.length(); i++) got.add(list.optString(i));
                levels = got; changed();
            }
            default -> {}
        }
    }
    /** The page went to another address: a video of the queue chosen on the page is followed; the start of a new load is not news. */
    private void followed(String url) {
        if (signingIn) { signInStep(url); return; }
        if (browsing) { if (url != null && url.startsWith("http") && !url.equals(browseUrl)) { browseUrl = url; changed(); } return; }
        String id = MyTube.idOf(url);
        if (id.isEmpty()) return;
        for (int i = 0; i < queue.size(); i++) if (queue.get(i).id().equals(id) && i != at) { at = i; changed(); return; }
    }
    /**
     * 캡처: the frame on screen now, saved in 들퍼레/마이튜브 캡처 as a JPEG named by the video and where in it. The page draws
     * the frame at the video's own size; when it cannot (a protected video), the player's view is captured instead.
     */
    void capture(java.util.function.Consumer<String> done) {
        if (!active()) { done.accept("재생 중인 영상이 없어요."); return; }
        if (capturing != null) { done.accept("캡처하는 중이에요."); return; }
        capturing = done;
        if (port == null) { fromScreen(MyTube.captureName(current().title(), 0, java.time.LocalDateTime.now())); return; }
        send("frame");
        java.util.function.Consumer<String> asked = done;
        main.postDelayed(() -> { if (capturing == asked) fromScreen(MyTube.captureName(current() == null ? "" : current().title(), 0, java.time.LocalDateTime.now())); }, 6000);
    }
    private void framed(JSONObject event) {
        if (capturing == null) return;
        MyTube.Video v = current();
        String name = MyTube.captureName(v == null ? event.optString("title") : v.title(), event.optDouble("time", 0), java.time.LocalDateTime.now());
        String data = event.optString("data");
        if (data.isEmpty()) { fromScreen(name); return; }
        byte[] bytes;
        try { bytes = android.util.Base64.decode(data, android.util.Base64.DEFAULT); } catch (IllegalArgumentException broken) { fromScreen(name); return; }
        // The page's frame is black when the phone's decoder draws the video (the page cannot read that layer).
        android.graphics.Bitmap frame = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        boolean black = frame == null || blank(frame); if (frame != null) frame.recycle();
        if (black) { fromScreen(name); return; }
        saveCapture(name, bytes);
    }
    /**
     * The screen as the phone shows it, cut to the player (PhoneService, 폰 조작): the one capture that sees a video the
     * phone draws itself. Without it, or when it fails, the player's own view.
     */
    private void fromScreen(String name) {
        GeckoView shown = view;
        if (shown == null || !shown.isShown() || !PhoneService.connected()) { fromView(name, null); return; }
        int[] at = new int[2]; shown.getLocationOnScreen(at);
        android.graphics.Rect area = new android.graphics.Rect(at[0], at[1], at[0] + shown.getWidth(), at[1] + shown.getHeight());
        PhoneService.shootArea(area, (picture, why) -> {
            if (picture != null && !blank(picture)) { saveCapture(name, jpeg(picture)); return; }
            if (picture != null) picture.recycle();
            fromView(name, why);
        });
    }
    /** The player's own view as it shows (its page, without a video the phone draws itself). */
    private void fromView(String name, String why) {
        GeckoView shown = view;
        if (shown == null) { finishCapture("마이튜브 화면이 열려 있을 때 캡처할 수 있어요."); return; }
        try {
            shown.capturePixels().accept(bitmap -> {
                if (bitmap == null) { finishCapture("화면을 캡처하지 못했어요."); return; }
                if (blank(bitmap)) { bitmap.recycle(); finishCapture(blackWhy(why)); return; }
                saveCapture(name, jpeg(bitmap));
            }, failed -> main.post(() -> finishCapture("화면을 캡처하지 못했어요.")));
        } catch (RuntimeException failed) { finishCapture("화면을 캡처하지 못했어요."); }
    }
    /** Why the capture would only be black, and what makes it work. */
    private static String blackWhy(String why) {
        if (!PhoneService.connected()) return "영상은 휴대폰이 따로 그려서 앱 안에서 캡처하면 까맣게 나와요 · 설정에서 ‘폰 조작’을 켜면 화면 그대로 캡처해요";
        return "영상 장면을 캡처하지 못했어요" + (why == null || why.isBlank() ? "" : " · " + why) + " · 보호된 영상은 캡처가 막혀 있어요";
    }
    private static byte[] jpeg(android.graphics.Bitmap picture) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out); picture.recycle();
        return out.toByteArray();
    }
    /** Black (or nearly): no pixel of a sparse grid brighter than the darkest grays. */
    static boolean blank(android.graphics.Bitmap picture) {
        int w = picture.getWidth(), h = picture.getHeight(); if (w <= 0 || h <= 0) return true;
        int brightest = 0;
        for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
            int c = picture.getPixel(Math.min(w - 1, x * w / 24 + w / 48), Math.min(h - 1, y * h / 24 + h / 48));
            brightest = Math.max(brightest, (((c >> 16) & 0xff) + ((c >> 8) & 0xff) + (c & 0xff)) / 3);
        }
        return brightest < 24;
    }
    private void saveCapture(String name, byte[] bytes) {
        Thread work = new Thread(() -> {
            String said;
            try {
                SharedMediaOutput.save(context, "mytube-capture-" + java.util.UUID.randomUUID(), SharedMediaOutput.CAPTURES, name, "image/jpeg", bytes, () -> {});
                said = "들퍼레/" + SharedMediaOutput.CAPTURES + "에 저장했어요 · " + name;
            } catch (Exception e) { said = "캡처를 저장하지 못했어요" + (e.getMessage() == null ? "." : " · " + e.getMessage()); }
            String told = said; main.post(() -> finishCapture(told));
        }, "gyeot-mytube-capture");
        work.setDaemon(true); work.start();
    }
    private void finishCapture(String said) { java.util.function.Consumer<String> done = capturing; capturing = null; if (done != null) done.accept(said); }

    /** A page of the sign-in: noted (address without its query), and a refusal from Google said as it is. */
    private void signInStep(String url) {
        java.net.URI u; try { u = java.net.URI.create(url); } catch (RuntimeException bad) { return; }
        String host = u.getHost() == null ? "" : u.getHost(), path = u.getPath() == null ? "" : u.getPath(), step = host + path;
        if (host.isEmpty() || !signInPath.isEmpty() && signInPath.get(signInPath.size() - 1).equals(step)) return;
        if (signInPath.size() < 30) signInPath.add(step);
        if (host.startsWith("accounts.google.")) sawAccounts = true;
        // YouTube's own page (not its sign-in handler, which goes on by itself): where it can say whether it is signed in.
        onYouTube = (host.equals("youtube.com") || host.endsWith(".youtube.com")) && !path.startsWith("/signin") && !host.startsWith("accounts.");
        if (path.contains("/signin/rejected") || path.contains("/disallowed")) {
            status = "Google이 이 화면에서의 로그인을 막았어요 · 잠시 뒤 다시 하거나 AI 브라우저에서 로그인해 보세요";
            store.phoneLog("마이튜브 · Google이 로그인을 거절함 · " + String.join(" → ", signInPath)); changed();
        }
    }
    static final String ACCOUNT = "mytubeAccount", ACCOUNT_AT = "mytubeAccountAt";
    /** The sign-in state YouTube last told (in, out, or "" when never), and when. */
    String account() { return store.settings.getString(ACCOUNT, ""); }
    /** Asks the page now in the player (if any) again, e.g. as 마이튜브 opens. */
    void checkAccount() { if (!signingIn) send("account"); }
    long accountAt() { return store.settings.getLong(ACCOUNT_AT, 0); }
    /** What YouTube said of its sign-in: kept for the settings line; after Google's sign-in, signed in (back to the list), or not yet. */
    private void signedIn(boolean in, boolean known) {
        if (known) { store.settings.edit().putString(ACCOUNT, in ? "in" : "out").putLong(ACCOUNT_AT, System.currentTimeMillis()).apply(); changed(); }
        if (!signingIn) return;
        store.phoneLog("마이튜브 · 유튜브 로그인 " + (in ? "됨" : known ? "안 됨" : "확인 못 함") + " · " + String.join(" → ", signInPath));
        if (in) {
            stop();
            try { android.widget.Toast.makeText(context, "유튜브에 로그인됐어요", android.widget.Toast.LENGTH_SHORT).show(); } catch (RuntimeException ignored) {}
            return;
        }
        status = known ? "아직 유튜브에 로그인되지 않았어요 · 다시 로그인해 주세요" : "유튜브 로그인 · 로그인을 마쳤으면 ‘끝내기’를 눌러 주세요";
        changed();
    }
    private void refill() {
        if (refilling || feed == null) return;
        refilling = true; status = "다음 곡을 고르는 중"; changed();
        MyTube.Feed now = feed;
        Thread work = new Thread(() -> {
            String failure = null; List<MyTube.Video> more = List.of();
            try { more = MyTubeClient.refresh(context, store, now, step -> main.post(() -> { status = step; changed(); }), cancel); }
            catch (Exception e) { failure = e.getMessage(); }
            List<MyTube.Video> got = more; String why = failure;
            main.post(() -> {
                refilling = false;
                if (feed != now) return;
                if (got.isEmpty()) { wantPlay = false; status = why == null ? "더 고를 곡이 없어요" : why; changed(); return; }
                int from = queue.size(); queue.addAll(got); load(from);
            });
        }, "gyeot-mytube-refill");
        work.setDaemon(true); work.start();
    }
}
