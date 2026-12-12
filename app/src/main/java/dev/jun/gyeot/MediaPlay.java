package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.HeardNames;
import dev.jun.gyeot.core.HiFi;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.NowPlaying;
import dev.jun.gyeot.core.PlayRequest;
import dev.jun.gyeot.core.YtMusic;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * "X 틀어 줘" done on the phone, the one place both the voice assistant's play_media and 퍼레's play go through: the player
 * (core/PlayRequest.app), on YouTube the first real video its own search finds (MyTubeClient.search, no key) opened as its
 * watch page in the YouTube app, which starts it by itself; in a music app its play-from-search. Then the player's own
 * session (MediaNow) says whether it plays, one play signal goes if it opened paused, and the navigation app that was in
 * front comes back (on a wide screen with this app's taskbar the player opens beside it instead, so the map never goes).
 * The answer is one sentence (PlayRequest.result) that says what plays, or what did not and why; nothing is claimed that
 * the session did not show. Search, the session reads and the waits run on this class's own thread; only the starts go to
 * the main thread. Each step goes to 폰 조작 기록 (no title of what plays: that is the user's).
 */
final class MediaPlay {
    private MediaPlay() {}
    /** How often the player's session is looked at while it starts. */
    static final long LOOK_MS = 300;
    /** After the map came back: the moment given to the player before it is looked at again (it may pause in the background). */
    static final long SETTLE_MS = 1000;
    /** Times are multiplied by this (tests make it small). */
    static volatile double pace = 1;
    private static long ms(long value) { return Math.max(1, Math.round(value * pace)); }
    private static final ExecutorService RUN = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-play"); t.setDaemon(true); return t; });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** What plays: whether 알림 접근 lets it be read at all, and the session MediaNow picks (the one named first), null for none. */
    record Look(boolean access, NowPlaying.Snapshot playing) {}
    /** The phone as a play uses it (tests put their own). */
    static class Parts {
        /** YouTube's own results for the words (videos only). Blocking. */
        List<MyTube.Video> search(String query) throws IOException { return MyTubeClient.search(query, new java.util.concurrent.atomic.AtomicReference<>()); }
        /** The singers and songs he listens to (HeardMusic: kept, and his music apps' sessions now). Blocking. */
        List<String> names(Context c) { return HeardMusic.names(c); }
        /** YouTube Music's 찾기 for the words (YouTube's search and YouTube Music's artist, no login): its rows. Blocking. */
        JSONObject find(Context c, String query) { return YtMusicLink.find(c, query, ARTIST_MS); }
        Look look(Context c, String hint) { MediaNow.Reading r = MediaNow.read(c, hint, false); return new Look(r.access(), r.playing()); }
        String front() { return PhoneService.frontApp(); }
        boolean installed(Context c, String pkg) {
            PackageManager pm = c.getPackageManager();
            try { pm.getApplicationInfo(pkg, 0); return true; } catch (PackageManager.NameNotFoundException | RuntimeException none) { /* below */ }
            return pm.getLaunchIntentForPackage(pkg) != null;
        }
        /** An intent started the way Android allows now (DeviceActionRunner.start), on the main thread: its route. */
        String start(Context c, Intent intent, boolean overlay) { return onMain(() -> DeviceActionRunner.start(c, intent, overlay), "notification"); }
        /** Whether the player can open beside the app in front: this app's taskbar is up on a wide screen. */
        boolean wide(Context c) {
            AppStore store = ((GyeotApp) c.getApplicationContext()).store();
            return store.taskbar() && Taskbar.applies(c) && PhoneService.taskbarHidden() != null;
        }
        /** Starts the intent beside the app in front (Taskbar.besideStart): how it went. */
        String beside(Context c, Intent intent, String front) {
            return onMain(() -> Taskbar.besideStart(intent, intent.getPackage(), front, i -> { if (!PhoneService.launch(i)) throw new IllegalStateException("접근성 꺼짐"); }), "실행 거절");
        }
        /** Whether the screen is split now (null: unknown). */
        Boolean split() { return onMain(PhoneService::screenSplit, null); }
        /**
         * Presses, on the results page the player left in front, the row of the song asked when one fits, else the top result's
         * play button (PhoneService.pressResultPlay); rowOnly: only such a row (another song plays). playing: what plays now.
         * Blocking.
         */
        dev.jun.gyeot.core.ResultPlay.Press pressPlay(String pkg, String query, NowPlaying.Snapshot playing, boolean rowOnly) {
            CompletableFuture<dev.jun.gyeot.core.ResultPlay.Press> done = new CompletableFuture<>();
            String title = playing == null ? "" : playing.title(), artist = playing == null ? "" : playing.artist();
            MAIN.post(() -> { try { PhoneService.pressResultPlay(pkg, query, title, artist, rowOnly, PRESS_MS, done::complete); } catch (RuntimeException failed) { done.complete(dev.jun.gyeot.core.ResultPlay.Press.failed("화면을 읽지 못했어요")); } });
            try { return done.get(PRESS_MS + 3000, TimeUnit.MILLISECONDS); } catch (Exception gone) { return dev.jun.gyeot.core.ResultPlay.Press.failed("화면이 답하지 않았어요"); }
        }
        void sleep(long millis) throws InterruptedException { Thread.sleep(millis); }
    }
    static Parts parts = new Parts();
    /** How long the results page's play button is looked for. */
    static final long PRESS_MS = 2500;
    /** How long YouTube Music's artist is waited for once YouTube's search answered (a play by voice: the singer's list or not). */
    static final long ARTIST_MS = 4000;
    /**
     * The player and words of the last play that was not confirmed while its results page stayed in front, and when: a "재생해
     * 줘" soon after means that page's button (core/ResultPlay.meansLeft), never the old song in the player bar.
     */
    private static volatile String leftPkg = "", leftQuery = "";
    private static volatile long leftAt;
    private static <T> T onMain(java.util.concurrent.Callable<T> what, T otherwise) {
        if (Looper.myLooper() == Looper.getMainLooper()) { try { return what.call(); } catch (Exception e) { return otherwise; } }
        CompletableFuture<T> done = new CompletableFuture<>();
        MAIN.post(() -> { try { done.complete(what.call()); } catch (Exception e) { done.complete(otherwise); } });
        try { return done.get(10, TimeUnit.SECONDS); } catch (Exception gone) { return otherwise; }
    }

    /**
     * Plays the request; done gets play_media's answer once, on this class's thread. who: the phone log's prefix ("퍼레 · ").
     * overlay: 퍼레's or the assistant's window is over another app (starts from behind are allowed then).
     */
    static void run(Context c, PlayRequest request, boolean overlay, String who, Consumer<JSONObject> done) {
        Context app = c.getApplicationContext();
        RUN.execute(() -> {
            JSONObject result;
            try { result = play(app, request, overlay, who == null ? "" : who); }
            catch (InterruptedException stop) { Thread.currentThread().interrupt(); result = obj("ok", false, "tool", PlayRequest.FUNCTION, "say", "재생을 멈췄어요."); }
            catch (RuntimeException failed) {
                String why = failed.getMessage() == null ? "알 수 없는 문제" : failed.getMessage();
                log(app, "  ✗ " + who + "재생 · " + why);
                result = obj("ok", false, "tool", PlayRequest.FUNCTION, "error", why, "say", "틀지 못했어요: " + why);
            }
            try { done.accept(result); } catch (RuntimeException ignored) { /* the caller's */ }
        });
    }

    static JSONObject play(Context c, PlayRequest r, boolean overlay, String who) throws InterruptedException {
        if (r == null || r.query.isEmpty()) return obj("ok", false, "tool", PlayRequest.FUNCTION, "error_code", "no_query", "say", "무엇을 틀지 알려 주세요. 가수나 곡 이름이면 돼요.");
        long began = now();
        String front = parts.front(), own = c.getPackageName();
        Look before = parts.look(c, "");
        String pkg = PlayRequest.app(r.app, before.playing() == null ? "" : before.playing().pkg(), r.query, p -> parts.installed(c, p));
        if (pkg.isEmpty()) return obj("ok", false, "tool", PlayRequest.FUNCTION, "error_code", "no_player", "say", "노래나 영상을 틀 앱(유튜브, 멜론 …)이 이 폰에 없어요.");
        String label = MediaNow.label(c, pkg);
        boolean lpNamed = "LP · ".equals(who) && PlayRequest.YOUTUBE_MUSIC.equals(pkg);
        log(c, "→ " + who + "재생 · " + label + " · ‘" + r.query + "’");
        // A name the recognizer misheard ("한로로 노래" heard as "한으로 노래", 2026-12-06 23:29), put right by the singers and
        // songs he listens to (core/HeardNames), unless a search for the words as heard finds things by those words.
        List<MyTube.Video> heardFound = null;
        HeardNames.Fix fix;
        try { fix = HeardNames.fix(r.query, parts.names(c)); } catch (RuntimeException unread) { fix = HeardNames.fix(r.query, List.of()); }
        if (fix.changed()) {
            List<String> seen = new ArrayList<>();
            try { heardFound = parts.search(r.query); for (MyTube.Video v : heardFound) { seen.add(v.title()); seen.add(v.channel()); } }
            catch (IOException | RuntimeException unread) { heardFound = null; }
            if (HeardNames.stands(fix, seen)) log(c, "  · ‘" + r.query + "’ 그대로 · 그 말로 찾은 결과가 있어요");
            else {
                log(c, "  · 들은 이름 고침 · " + fix.line() + " (전에 들은 노래에서)");
                r = new PlayRequest(r.app, fix.words());
                heardFound = null;
            }
        }
        // YouTube: the first real video its own search finds (no ads, no Shorts), so the watch page starts it.
        String id = "", searchError = "";
        if (PlayRequest.YOUTUBE.equals(pkg)) {
            long asked = now();
            try {
                id = PlayRequest.pick(heardFound != null ? heardFound : parts.search(r.query), r.query);
                if (id.isEmpty()) searchError = "틀 만한 영상이 없었어요";
                log(c, "  · 유튜브 검색 " + seconds(asked) + (id.isEmpty() ? " · 틀 영상 없음" : " · 첫 영상"));
            } catch (IOException | RuntimeException unread) {
                searchError = unread.getMessage() == null || unread.getMessage().isBlank() ? "검색 결과를 읽지 못했어요" : unread.getMessage();
                log(c, "  · 유튜브 검색 실패 " + seconds(asked) + " · " + searchError);
            }
        }
        // YouTube Music: what it plays found first and opened by its own address (the singer's list for a singer, else the song
        // with the singer's list after it), as the LP page's 찾기 plays it. Its play-from-search only when nothing was found:
        // 2026-12-06 23:29 it opened the app's home and searched nothing ("재생 확인 안 됨", the old song in the player bar).
        String address = "";
        if (PlayRequest.YOUTUBE_MUSIC.equals(pkg)) {
            long asked = now();
            JSONObject row = null;
            try { JSONObject found = parts.find(c, r.query); row = found == null ? null : HiFi.playRow(found.optJSONArray("items"), r.query); }
            catch (RuntimeException unread) { row = null; }
            if (lpNamed && row != null && !row.optString("key").startsWith("l:")) {
                String artist = row.optString("sub").split("·", 2)[0].strip();
                if (!dev.jun.gyeot.core.ResultPlay.fits(r.query, row.optString("title"), artist)) row = null;
            }
            YtMusic.Start st = row == null ? null : start(row.optString("key"));
            if (st != null) address = st.uri();
            log(c, "  · 유튜브 뮤직 찾기 " + seconds(asked) + (st == null ? " · 틀 곡을 못 찾아 찾아 틀기로" : row.optString("key").startsWith("l:") ? " · " + row.optString("title") : " · ‘" + row.optString("title") + "’"));
        }
        PackageManager pm = c.getPackageManager();
        boolean wide = PlayRequest.returnTo(front, pkg, own) && parts.wide(c);
        String kind = "", route = "", how = "";
        Intent opened = null;
        for (Intent t : intents(pkg, r.query, id, address)) {
            if (t.resolveActivity(pm) == null) continue;
            kind = t.getStringExtra(KIND); t.removeExtra(KIND); opened = t;
            if (wide) { how = parts.beside(c, t, front); if (how != null && how.startsWith("adjacent")) { route = "beside"; break; } }
            route = parts.start(c, t, overlay);
            break;
        }
        if (opened == null) {
            log(c, "  ✗ " + who + label + "에서 찾아 틀 방법이 없어요");
            return obj("ok", false, "tool", PlayRequest.FUNCTION, "error_code", "no_way", "app", label, "say", label + "에서 찾아 틀 수가 없어요. 앱이 최신인지 봐 주세요.");
        }
        boolean beside = "beside".equals(route), started = beside || DeviceActionRunner.started(route);
        log(c, "  · " + label + " 열기 · " + kindWords(kind) + " · " + (beside ? "옆에 " + how : route));
        if (!started) {
            // Locked, or Android let no start through: a tap-to-open notification, which the user's own tap may open.
            boolean notified = DeviceActionRunner.post(c, opened, label + "에서 ‘" + r.query + "’ 틀기 · 탭해서 열기");
            return PlayRequest.result(new PlayRequest.Ran(label, r.query, kind, false, notified, searchError, before.access(), null, false, "", false, false));
        }
        // Whether it plays, from the player's own session.
        Look after = await(c, pkg, before, r.query);
        boolean played = after.access() && PlayRequest.playing(before.playing(), after.playing(), pkg, r.query);
        if (after.access() && !played && ("watch".equals(kind) || "address".equals(kind)) && after.playing() != null && !after.playing().moving()
                && PlayRequest.opened(before.playing(), after.playing(), pkg, r.query)
                && (!lpNamed || dev.jun.gyeot.core.ResultPlay.fits(r.query, after.playing().title(), after.playing().artist()))) {
            // The video's own page opened it paused: one play signal to its own session. Never to the old track left paused
            // (a results page, a search, an app that opened on its last song): that resumed it and was called "틀었어요".
            MediaNow.send(c, "play", pkg);
            log(c, "  · 열렸지만 멈춰 있어서 재생 신호");
            after = await(c, pkg, before, r.query);
            played = PlayRequest.playing(before.playing(), after.playing(), pkg, r.query);
        }
        if (after.access() && !played && !PlayRequest.YOUTUBE.equals(pkg) && !"address".equals(kind)) {
            // A music app that took the play-from-search as a search (YouTube Music with a misheard name): its results page is in
            // front. The row of the song asked when one fits (its top card may be another song: 입춘 for "…사랑하게 될 거야"), else
            // the top result's own 재생 button. Pressed, as the user would (준 2026-12-03), never the old song. Beside the map too
            // (2026-12-05 12:37: opened "옆에 adjacent(홈에서)" during guidance, its results page left as it was, "재생 확인 안 됨";
            // the same words said again opened it full and its row was pressed): pressResultPlay reads every window of that app.
            dev.jun.gyeot.core.ResultPlay.Press press = parts.pressPlay(pkg, r.query, after.playing(), lpNamed);
            if (press.pressed()) {
                log(c, press.row().isEmpty() ? "  · 검색 결과만 떠서 맨 위 결과의 ‘재생’을 누름" : "  · 검색 결과만 떠서 ‘" + press.row() + "’ 줄을 누름");
                after = await(c, pkg, before, r.query);
                played = PlayRequest.playing(before.playing(), after.playing(), pkg, r.query);
            } else log(c, "  · 검색 결과의 ‘재생’을 못 누름 · " + press.why());
        }
        boolean isOther = false;
        if (after.access() && played && !PlayRequest.YOUTUBE.equals(pkg) && after.playing() != null && (lpNamed || beside || pkg.equals(parts.front()))
                && !dev.jun.gyeot.core.ResultPlay.fits(r.query, after.playing().title(), after.playing().artist())) {
            // Another song plays (YouTube Music's top result 입춘 for "아니, 한노로 사랑하게 될 거야", called played before): the row
            // of the one asked, when the results show it; else it stays, and the answer names what plays.
            String other = after.playing().title();
            // Opened by its address, the player shows what plays and no results to choose from.
            dev.jun.gyeot.core.ResultPlay.Press press = "address".equals(kind) ? dev.jun.gyeot.core.ResultPlay.Press.failed("곡 주소로 열어 고를 결과가 없어요")
                : parts.pressPlay(pkg, r.query, after.playing(), true);
            if (press.pressed()) {
                log(c, "  · 다른 곡 ‘" + other + "’이 나와서 ‘" + press.row() + "’ 줄을 누름");
                Look again = await(c, pkg, after, r.query);
                if (again.access() && PlayRequest.playing(after.playing(), again.playing(), pkg, r.query)) after = again;
                else log(c, "  · 눌렀지만 ‘" + other + "’ 그대로");
            } else log(c, "  · 다른 곡 ‘" + other + "’이 나옴 · 결과에서 그 곡 줄을 못 찾음");
            isOther = after.playing() != null && !dev.jun.gyeot.core.ResultPlay.fits(r.query, after.playing().title(), after.playing().artist());
        }
        if (after.access() && !played && pkg.equals(parts.front()) && !"address".equals(kind)) { leftPkg = pkg; leftQuery = r.query; leftAt = now(); }
        else if (played) leftPkg = "";
        log(c, "  · " + (!after.access() ? "재생 확인 못 함 · 알림 접근 꺼짐" : isOther ? "요청한 곡 재생 확인 안 됨 · 다른 곡 재생 중 · " + seconds(began) : played ? "재생 확인 " + seconds(began) : "재생 확인 안 됨 · " + seconds(began)));
        // Back to the map: beside it on a wide screen (the screen split), else the navigation app to the front again.
        String back = ""; boolean pausedBack = false;
        if (beside && Boolean.FALSE.equals(parts.split())) { beside = false; log(c, "  · 화면이 나뉘지 않았어요"); }
        if (PlayRequest.returnTo(front, pkg, own)) {
            String map = MediaNow.label(c, front);
            if (beside) back = map;
            else {
                Intent nav = pm.getLaunchIntentForPackage(front);
                // The map's own task, as its icon brings it back: the navigation running there stays as it was.
                if (nav != null && DeviceActionRunner.started(parts.start(c, nav.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), overlay))) {
                    back = map; log(c, "  · " + map + "로 돌아옴");
                    if (played) {
                        parts.sleep(ms(SETTLE_MS));
                        Look later = parts.look(c, pkg);
                        if (later.playing() != null && pkg.equals(later.playing().pkg()) && !later.playing().moving()) {
                            MediaNow.send(c, "play", pkg);
                            parts.sleep(ms(SETTLE_MS));
                            later = parts.look(c, pkg);
                            pausedBack = later.playing() == null || !later.playing().moving();
                            log(c, "  · " + map + "로 돌아오니 " + label + "가 멈춰서 재생 신호 · " + (pausedBack ? "그래도 멈춤" : "다시 재생"));
                        }
                    }
                } else log(c, "  · " + map + "로 돌아가지 못했어요");
            }
        }
        if (!after.access()) DeviceActionRunner.post(c, BuddyMisses.fixIntent(c, "notices"), "탭해서 열기 · 알림 접근 허용 (틀었는지 확인)");
        return PlayRequest.result(new PlayRequest.Ran(label, r.query, kind, true, false, searchError, after.access(), after.playing(), played, back, beside, pausedBack, isOther));
    }
    /**
     * "재생해 줘" (play) soon after a play that was not confirmed, with that player's page still in front (준 2026-12-03: it
     * resumed the song left in YouTube Music's player bar instead of 입춘 on the results page): that page's play button is pressed
     * and what plays then is said. Null when it does not apply (another command, nothing left, another app in front, the main
     * thread): the plain play goes. Blocking: off the main thread only.
     */
    static JSONObject pressLeft(Context c, String command) {
        if (!"play".equals(command) || Looper.myLooper() == Looper.getMainLooper()) return null;
        String pkg = leftPkg, query = leftQuery;
        if (!dev.jun.gyeot.core.ResultPlay.meansLeft(pkg, leftAt, parts.front(), now())) return null;
        leftPkg = "";
        Context app = c.getApplicationContext();
        String label = MediaNow.label(app, pkg);
        try {
            Look before = parts.look(app, pkg);
            dev.jun.gyeot.core.ResultPlay.Press press = parts.pressPlay(pkg, query, before.playing(), false);
            String why = press.why();
            if (!press.pressed()) {
                log(app, "  ✗ 재생 · " + label + " 검색 결과의 ‘재생’을 못 누름 · " + why);
                return obj("ok", false, "tool", dev.jun.gyeot.core.DeviceActions.MEDIA, "error", why,
                    "say", label + " 검색 결과의 재생 버튼을 못 눌렀어요. 화면에서 눌러 주세요.");
            }
            log(app, "→ 재생 · " + label + " · 남아 있던 검색 결과의 " + (press.row().isEmpty() ? "‘재생’" : "‘" + press.row() + "’ 줄") + "을 누름");
            Look after = await(app, pkg, before, query);
            boolean played = after.access() && PlayRequest.playing(before.playing(), after.playing(), pkg, query);
            log(app, "  · " + (!after.access() ? "재생 확인 못 함 · 알림 접근 꺼짐" : played ? "재생 확인" : "재생 확인 안 됨"));
            String title = played && after.playing() != null ? after.playing().title() : "";
            return obj("ok", played || !after.access(), "tool", dev.jun.gyeot.core.DeviceActions.MEDIA, "outcome", played ? "playing" : "pressed",
                "say", played ? (title.isBlank() ? label + "에서 틀었어요." : "‘" + title + "’ 틀었어요.")
                    : !after.access() ? "검색 결과의 재생을 눌렀어요." : "검색 결과의 재생을 눌렀는데 아직 재생이 확인되지 않아요.");
        } catch (InterruptedException stop) { Thread.currentThread().interrupt(); return null; }
    }
    /** The player's session until it plays what was asked, for BuddyActs.PLAYING_MS at most; at once without 알림 접근. */
    private static Look await(Context c, String pkg, Look before, String query) throws InterruptedException {
        // The wall clock: this thread's wait is real time (a test's paused main looper does not move SystemClock).
        long until = System.nanoTime() + ms(BuddyActs.PLAYING_MS) * 1_000_000;
        Look now = parts.look(c, pkg);
        while (now.access() && !PlayRequest.playing(before.playing(), now.playing(), pkg, query) && System.nanoTime() - until < 0) {
            parts.sleep(ms(LOOK_MS));
            now = parts.look(c, pkg);
        }
        return now;
    }

    private static final String KIND = "gyeot.play.kind";
    /**
     * The intents to try, in order, each marked with how it plays: YouTube's watch page for the video found (the app starts
     * it), else its results page and its own search; YouTube Music and the other players their play-from-search (what the
     * phone's assistant uses), then their own search.
     */
    static List<Intent> intents(String pkg, String query, String videoId) { return intents(pkg, query, videoId, ""); }
    /** address: a music app's own address for what was found (YouTube Music's watch page of a song or a singer's list), first. */
    static List<Intent> intents(String pkg, String query, String videoId, String address) {
        List<Intent> out = new ArrayList<>();
        if (address != null && !address.isEmpty() && !PlayRequest.YOUTUBE.equals(pkg))
            out.add(mark(new Intent(Intent.ACTION_VIEW, Uri.parse(address)).setPackage(pkg), "address"));
        if (PlayRequest.YOUTUBE.equals(pkg)) {
            if (videoId != null && !videoId.isEmpty()) out.add(mark(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + Uri.encode(videoId))).setPackage(pkg), "watch"));
            out.add(mark(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))).setPackage(pkg), "results"));
        } else {
            out.add(mark(new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, query)
                .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*"), "search"));
        }
        out.add(mark(new Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, query).putExtra("query", query), "app"));
        return out;
    }
    /** A row's key of YouTube Music's 찾기 as what opens it: a song's (v:), a song with its singer's list after it (a:), a list (l:). */
    static YtMusic.Start start(String key) {
        if (key == null) return null;
        if (key.startsWith("v:")) { String uri = YtMusic.videoUri(key.substring(2)); return uri.isEmpty() ? null : new YtMusic.Start(key, "찾은 곡", "", uri, true); }
        return dev.jun.gyeot.core.YtMusicArtist.start(key);
    }
    private static Intent mark(Intent i, String kind) { return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(KIND, kind); }
    private static String kindWords(String kind) {
        return switch (kind == null ? "" : kind) { case "watch" -> "첫 영상"; case "results" -> "검색 결과"; case "search" -> "찾아 틀기"; case "address" -> "곡 주소"; default -> "앱 검색"; };
    }
    private static String seconds(long since) { return String.format(java.util.Locale.ROOT, "%.1f초", (now() - since) / 1000.0); }
    private static long now() { return System.nanoTime() / 1_000_000; }
    private static void log(Context c, String line) { try { ((GyeotApp) c.getApplicationContext()).store().phoneLog(line); } catch (RuntimeException noStore) { /* tests */ } }
}
