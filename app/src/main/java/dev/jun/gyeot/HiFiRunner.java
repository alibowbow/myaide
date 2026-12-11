package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.jun.gyeot.core.HiFi;
import dev.jun.gyeot.core.YtMusic;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The AIs' hifi on the phone (core/HiFi has the rules): each call read, done on YouTube Music's own session through YtMusicLink
 * (the LP page's link: its watch, its keys, its starts, its queue rows, its search), and answered with what the session then
 * says (checked) or why not, with the one tap that fixes it. One call at a time, in the order asked ("다음 곡, 다음 곡"), on a
 * worker thread; the waits watch the session on the media thread. A stop kept (this song, n songs more, n minutes) is looked at
 * on the media thread whenever the session says something new, and kept in a file so a restarted process goes on with it.
 */
final class HiFiRunner {
    private HiFiRunner() {}
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "hifi"); t.setDaemon(true); return t; });
    /** How long a caller that waits (퍼레, 음성조작) waits for the answer; then it is told the call went out, unchecked. */
    static final long CALL_MS = 9_000;
    /** How long each kind of call watches the session for what it asked. */
    static final long KEY_MS = 3_000, SKIP_MS = 4_000, START_MS = 12_000, PICK_MS = 14_000, BUTTON_MS = 2_500;
    private static volatile Context app;

    /** The call done, its answer to done (on the worker thread). Any thread. */
    static void run(Context c, JSONObject args, boolean overlay, Consumer<JSONObject> done) {
        Context a = c.getApplicationContext() == null ? c : c.getApplicationContext();
        app = a;
        HiFi.Ask ask;
        try { ask = HiFi.parse(args); }
        catch (IllegalArgumentException wrong) {
            JSONObject r = HiFi.result(args == null ? "" : args.optString("do"), false, false, "", wrong.getMessage(), "", null, now());
            log("하이파이 · 못 함 · " + wrong.getMessage());
            done.accept(r);
            return;
        }
        WORK.execute(() -> {
            JSONObject r;
            try { r = act(a, ask, overlay); }
            catch (RuntimeException failed) {
                r = HiFi.result(ask.op(), false, false, "", "유튜브 뮤직을 조작하다 멈췄어요 · " + failed.getClass().getSimpleName(), "", YtMusicLink.session(), now());
            }
            log("하이파이 · " + ask.op() + (ask.q().isEmpty() ? "" : " ‘" + ask.q() + "’") + (ask.n() >= 0 ? " " + ask.n() : "") + " · "
                + (r.optBoolean("ok") ? (r.optBoolean("checked") ? "" : "(확인 못 함) ") + r.optString("did") : "못 함: " + r.optString("why")));
            try { done.accept(r); } catch (RuntimeException failed) { /* the caller's own */ }
        });
    }
    /**
     * The call done and its answer, for a caller that waits (퍼레's acts, 음성조작, the main chat's tools: never the main thread):
     * at most CALL_MS (waitMs), then "보냈어요" unchecked while it goes on. On the main thread it only sends.
     */
    static JSONObject call(Context c, JSONObject args, boolean overlay) { return call(c, args, overlay, CALL_MS); }
    static JSONObject call(Context c, JSONObject args, boolean overlay, long waitMs) {
        String op;
        try { op = HiFi.parse(args).op(); } catch (IllegalArgumentException wrong) { op = ""; }
        AtomicReference<JSONObject> got = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        run(c, args, overlay, r -> { got.set(r); done.countDown(); });
        if (Looper.myLooper() != Looper.getMainLooper()) {
            try { done.await(waitMs, TimeUnit.MILLISECONDS); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        }
        JSONObject r = got.get();
        return r != null ? r : HiFi.result(op, true, false, "유튜브 뮤직에 보냈어요 · 결과는 조금 뒤에 폰 기록에 남아요", "", "", YtMusicLink.session(), now());
    }

    private static long now() { return SystemClock.elapsedRealtime(); }
    private static YtMusic.Session session() { return YtMusicLink.session(); }
    private static JSONObject ok(String op, boolean checked, String did) { return HiFi.result(op, true, checked, did, "", "", session(), now()); }
    private static JSONObject fail(String op, String why, String fix) { return HiFi.result(op, false, false, "", why, fix, session(), now()); }
    private static String playing(YtMusic.Session s) { return s.present() && !s.title().isEmpty() ? HiFi.what(s.title(), s.artist()) : ""; }

    private static JSONObject act(Context c, HiFi.Ask ask, boolean overlay) {
        String op = ask.op();
        YtMusic.Session s = YtMusicLink.look(c);
        String[] no = HiFi.cannot(s, op);
        if (no != null) return fail(op, no[0], no[1]);
        return switch (op) {
            case "now" -> {
                String plan = onMedia(() -> HiFi.describe(plan(), now(), System.currentTimeMillis(), ZoneId.systemDefault()));
                yield ok(op, true, HiFi.nowLine(s, now()) + (plan.isEmpty() ? "" : " · " + plan));
            }
            case "play" -> play(c, s);
            case "pause" -> pause(c, s);
            case "next", "previous" -> skip(c, op, s);
            case "restart", "seek", "forward", "back" -> seek(c, op, ask.n(), s);
            case "pick" -> pick(c, ask, s, overlay);
            case "liked", "supermix" -> { YtMusic.Start st = YtMusic.start(op); yield begin(c, op, op, null, s, overlay, st.title(), ""); }
            case "artist" -> artist(c, ask.q(), s, overlay);
            case "song" -> song(c, op, ask.q(), s, overlay, "");
            case "until_end", "more", "sleep", "cancel" -> plan(op, ask.n(), s);
            case "shuffle", "repeat", "like", "dislike" -> button(c, op);
            default -> fail(op, "do는 " + String.join(", ", HiFi.OPS) + " 중 하나예요", "");
        };
    }

    // ── keys ────────────────────────────────────────────────────────────

    private static JSONObject play(Context c, YtMusic.Session s) {
        if (s.playing()) return ok("play", true, "이미 나오고 있어요 · " + playing(s));
        String how = YtMusicLink.send(c, "play", -1, -1);
        if (how.isEmpty()) return fail("play", "유튜브 뮤직에 이어 틀 곡이 없어요 · 좋아요 음악(liked), 슈퍼믹스(supermix), 가수(artist)나 곡(song)으로 틀 수 있어요", "");
        if (!await(() -> session().playing(), "button".equals(how) ? 6_000 : KEY_MS)) return fail("play", "유튜브 뮤직이 재생하지 않았어요", "");
        String w = playing(session());
        return ok("play", true, w.isEmpty() ? "다시 틀었어요" : "다시 틀었어요 · 지금 " + w);
    }
    private static JSONObject pause(Context c, YtMusic.Session s) {
        if (!s.playing()) return ok("pause", true, "이미 멈춰 있어요" + (playing(s).isEmpty() ? "" : " · " + playing(s)));
        YtMusicLink.send(c, "pause", -1, -1);
        if (!await(() -> !session().playing(), KEY_MS)) return fail("pause", "유튜브 뮤직이 멈추지 않았어요", "");
        return ok("pause", true, "멈췄어요 · " + playing(session()));
    }
    private static JSONObject skip(Context c, String op, YtMusic.Session s) {
        String before = YtMusic.trackKey(s);
        long pos = YtMusic.position(s, now());
        // back a song: to this one's start first (YouTube Music's player takes previous past the first seconds as "this song again")
        if ("previous".equals(op) && pos > 3000 && s.can(YtMusic.SEEK)) YtMusicLink.send(c, "seek", 0, -1);
        YtMusicLink.send(c, op, -1, -1);
        if (!await(() -> HiFi.moved(session(), before), SKIP_MS)) {
            // no song before it: the player only went back to this one's start
            if ("previous".equals(op) && HiFi.restarted(session(), pos, now())) return ok(op, true, "앞 곡이 없어 이 곡을 처음부터 틀어요 · " + playing(session()));
            return fail(op, "유튜브 뮤직이 " + ("next".equals(op) ? "다음" : "이전") + " 곡으로 넘기지 않았어요", "");
        }
        YtMusic.Session n = session();
        return ok(op, true, ("next".equals(op) ? "다음 곡" : "이전 곡") + " · 지금 " + playing(n) + (n.playing() ? "" : " (멈춰 있어요)"));
    }
    private static JSONObject seek(Context c, String op, int n, YtMusic.Session s) {
        if (!s.can(YtMusic.SEEK)) return fail(op, "유튜브 뮤직이 지금 곡에서 자리 옮기기를 받지 않아요", "");
        long pos = YtMusic.position(s, now()), dur = s.durationMs();
        if (pos < 0 && ("forward".equals(op) || "back".equals(op))) return fail(op, "지금 곡의 자리를 몰라 옮기지 못했어요", "");
        long to = HiFi.seekTo(op, n, pos, dur);
        YtMusicLink.send(c, "seek", to, -1);
        if (!await(() -> HiFi.placed(session(), to, now()), KEY_MS)) return fail(op, "유튜브 뮤직이 자리를 옮기지 않았어요", "");
        String at = HiFi.clock(to), w = playing(session());
        String did = switch (op) {
            case "restart" -> "처음부터 틀어요 · " + w;
            case "forward" -> n + "초 앞으로 · 지금 " + at;
            case "back" -> n + "초 뒤로 · 지금 " + at;
            default -> at + HiFi.ro(at) + " 옮겼어요" + ("seek".equals(op) && n * 1000L > to ? " (곡 길이가 " + HiFi.clock(dur) + "예요)" : "");
        };
        return ok(op, true, did);
    }

    // ── the queue ───────────────────────────────────────────────────────

    private static JSONObject pick(Context c, HiFi.Ask ask, YtMusic.Session s, boolean overlay) {
        YtMusic.Item t = HiFi.target(s, ask.n(), ask.q());
        if (t == null) {
            if (!ask.q().isEmpty()) return song(c, "pick", ask.q(), s, overlay, "대기열에 없어 찾아서 ");
            if (s.queue() == null || !YtMusic.queue(s.queue(), s.activeQueueId()).shared()) return fail("pick", "유튜브 뮤직이 대기열을 이 앱에 보여 주지 않아요", "");
            return fail("pick", "대기열에 " + ask.n() + "번째 곡이 없어요 · 다음 곡은 " + HiFi.upcoming(s, 1000).size() + "곡이에요", "");
        }
        String w = HiFi.what(t.title(), t.artist());
        if (YtMusic.landed(s, t)) {
            if (!s.playing()) YtMusicLink.send(c, "play", -1, -1);
            return ok("pick", true, "지금 " + w + HiFi.eul(w) + " 틀고 있어요");
        }
        YtMusicLink.send(c, "queue", -1, t.id());
        if (!await(() -> YtMusic.landed(session(), t) || YtMusic.reached(session(), t), PICK_MS)) return fail("pick", YtMusic.pickFailed(t), "");
        return ok("pick", true, "대기열의 " + w + HiFi.ro(w) + " 넘어갔어요");
    }

    // ── starts ──────────────────────────────────────────────────────────

    /**
     * A start (a key of YtMusicLink.start, or words to search), checked on the session: something new plays. what: how it is
     * named in the answer (what pre-words it needs: "대기열에 없어 찾아서 ‘…’"); after: words after it.
     */
    private static JSONObject begin(Context c, String op, String key, String words, YtMusic.Session s, boolean overlay, String what, String after) {
        String before = YtMusic.trackKey(s);
        boolean was = s.playing();
        long at = YtMusic.position(s, now());
        BooleanSupplier began = () -> YtMusic.started(session(), before, was, at, now());
        AtomicReference<String> route = new AtomicReference<>("");
        JSONObject r = YtMusicLink.start(c, key, words, i -> MAIN.post(() -> {
            String how;
            try { how = DeviceActionRunner.start(c, i, overlay); } catch (RuntimeException refused) { how = "refused"; }
            route.set(how);
        }), false);
        if (!r.optBoolean("ok")) return fail(op, r.optString("say", "무엇을 틀지 모르겠어요"), "");
        if (!s.access()) {
            await(() -> !route.get().isEmpty(), 2_000);
            if (!route.get().isEmpty() && !DeviceActionRunner.started(route.get())) return fail(op, notOpened(route.get()), "");
            return HiFi.result(op, true, false, "유튜브 뮤직에서 " + what + HiFi.eul(what) + " 열었어요 · 알림 접근이 없어 나오는지는 확인하지 못했어요", "", "notices", session(), now());
        }
        boolean on = await(() -> began.getAsBoolean() || (!route.get().isEmpty() && !DeviceActionRunner.started(route.get())), START_MS);
        if (!route.get().isEmpty() && !DeviceActionRunner.started(route.get()) && !began.getAsBoolean()) return fail(op, notOpened(route.get()), "");
        if (!on) return fail(op, "유튜브 뮤직이 아직 " + what + HiFi.eul(what) + " 틀지 않았어요 · 유튜브 뮤직 앱에서 확인해 주세요", "");
        String w = playing(session());
        return ok(op, true, what + HiFi.eul(what) + " 틀었어요" + (w.isEmpty() || w.equals(what) ? "" : " · 지금 " + w) + after);
    }
    private static String notOpened(String route) {
        return "locked".equals(route) ? "화면이 잠겨 있어 유튜브 뮤직을 열지 못했어요 · 잠금을 풀고 다시 말해 주세요"
            : "안드로이드가 지금 유튜브 뮤직을 열게 하지 않아요 · 들퍼레를 열고 다시 말해 주세요";
    }
    /** One artist's songs only: YouTube Music's own list of them (찾기's ≡ row), never its radio after one song. */
    private static JSONObject artist(Context c, String q, YtMusic.Session s, boolean overlay) {
        JSONObject f = YtMusicLink.find(c, q);
        JSONArray items = f.optJSONArray("items");
        JSONObject row = HiFi.artistRow(items);
        if (row != null) return begin(c, "artist", row.optString("key"), null, s, overlay, row.optString("title"), "");
        JSONObject first = items == null ? null : items.optJSONObject(0);
        String why = f.optString("why");
        if (first != null && why.startsWith("유튜브 뮤직이"))
            return begin(c, "artist", first.optString("key"), null, s, overlay, "‘" + first.optString("title") + "’", " · " + why.replace("한 곡씩 틀어요", "이 곡부터 틀었어요 · 뒤는 유튜브 뮤직이 고른 곡이에요"));
        return begin(c, "artist", null, q, s, overlay, "‘" + q + "’", " · 유튜브 뮤직이 그 가수 곡 목록을 주지 않아 찾아서 틀었어요");
    }
    /** A song by its name: the best of 찾기's rows (with the artist's songs after it where YouTube Music gives them), else its search. */
    private static JSONObject song(Context c, String op, String q, YtMusic.Session s, boolean overlay, String pre) {
        JSONObject f = YtMusicLink.find(c, q);
        JSONObject row = HiFi.songRow(f.optJSONArray("items"), q);
        if (row == null) return begin(c, op, null, q, s, overlay, pre + "‘" + q + "’", "");
        String key = row.optString("key"), sub = row.optString("sub");
        String after = key.startsWith("a:") && sub.contains("이어서") ? " · 뒤에" + sub.substring(sub.indexOf("이어서") + 3) + "가 이어져요" : "";
        String who = sub.contains("·") ? sub.substring(0, sub.indexOf('·')).strip() : sub.strip();
        return begin(c, op, key, null, s, overlay, pre + HiFi.what(row.optString("title"), key.startsWith("a:") ? who : ""), after);
    }

    // ── its own buttons ─────────────────────────────────────────────────

    private static volatile String buttonsSeen = "";
    private static JSONObject button(Context c, String op) {
        List<HiFi.Button> all = YtMusicLink.buttons();
        String names = HiFi.names(all);
        if (!names.equals(buttonsSeen)) { buttonsSeen = names; log("하이파이 · 유튜브 뮤직이 보여 주는 버튼: " + names); }
        HiFi.Button b = HiFi.button(all, op);
        if (b == null) return fail(op, HiFi.noButton(op), "");
        if (("like".equals(op) || "dislike".equals(op)) && HiFi.undoes(b))
            return ok(op, true, "이미 " + ("like".equals(op) ? "좋아요" : "싫어요") + "를 눌러 둔 곡이에요 · " + playing(session()));
        YtMusicLink.press(c, b.action());
        boolean changed = await(() -> !Objects.equals(HiFi.button(YtMusicLink.buttons(), op), b), BUTTON_MS);
        HiFi.Button after = HiFi.button(YtMusicLink.buttons(), op);
        return ok(op, changed, HiFi.pressed(op, b, after) + (changed ? "" : " · 바뀌었는지는 유튜브 뮤직이 알려 주지 않았어요"));
    }

    // ── stops kept ──────────────────────────────────────────────────────

    /** The stop kept (the media thread's own). */
    private static HiFi.Plan plan;
    private static HiFi.Plan plan() { return plan; }
    private static final Runnable TICK = HiFiRunner::tick;
    private static JSONObject plan(String op, int n, YtMusic.Session s) {
        return onMedia(() -> {
            HiFi.Plan old = plan;
            if ("cancel".equals(op)) {
                if (old == null) return ok(op, true, "예약된 멈춤이 없어요");
                drop(old, "취소");
                return ok(op, true, "멈춤 예약을 지웠어요 (" + HiFi.describe(old, now(), System.currentTimeMillis(), ZoneId.systemDefault()) + ")");
            }
            if (old != null) drop(old, "새 예약");
            HiFi.Plan p = "sleep".equals(op) ? HiFi.sleep(n, now()) : HiFi.songs(YtMusicLink.session(), "more".equals(op) ? n : 0, now());
            keep(p);
            String said = HiFi.describe(p, now(), System.currentTimeMillis(), ZoneId.systemDefault());
            if ("until_end".equals(op)) {
                YtMusic.Session at = YtMusicLink.session();
                long left = at.durationMs() > 0 ? at.durationMs() - Math.max(0, YtMusic.position(at, now())) : -1;
                said += " · " + playing(at) + (left > 0 ? " (남은 " + HiFi.clock(left) + ")" : "");
            }
            return ok(op, true, said + (old == null ? "" : " · 앞의 예약은 지웠어요"));
        });
    }
    /** A plan from now on (the media thread): kept in the file, looked at as the session speaks. */
    private static void keep(HiFi.Plan p) {
        plan = p;
        YtMusicLink.changed = () -> MediaNow.handler().post(TICK);
        save(p);
        Handler h = MediaNow.handler();
        h.removeCallbacks(TICK);
        h.post(TICK);
    }
    /** A plan ended or replaced: a fade it left is put back when the volume is still the fade's. */
    private static void drop(HiFi.Plan p, String why) {
        if (p != null && "sleep".equals(p.kind()) && p.fadeFrom() >= 0 && p.fadeSet() >= 0 && volume() == p.fadeSet()) volume(p.fadeFrom());
        plan = null;
        YtMusicLink.changed = null;
        MediaNow.handler().removeCallbacks(TICK);
        save(null);
        log("하이파이 · 멈춤 예약 끝 · " + why);
    }
    private static void tick() {
        HiFi.Plan p = plan;
        Context c = app;
        if (p == null || c == null) return;
        YtMusicLink.touch(c, false);
        HiFi.Step st = HiFi.step(p, YtMusicLink.session(), now(), volume());
        switch (st.act()) {
            case "pause" -> YtMusicLink.keyNow("pause", -1);
            case "pause_start" -> { YtMusicLink.keyNow("pause", -1); YtMusicLink.keyNow("seek", 0); }
            default -> { }
        }
        if (st.volume() >= 0) volume(st.volume());
        if (st.next() == null) {
            if (st.restore() >= 0) {
                // (the pause first: the volume comes back once the music has stopped)
                MediaNow.handler().postDelayed(() -> { if (plan == null) volume(st.restore()); }, 600);
            }
            plan = null; YtMusicLink.changed = null; save(null);
            log("하이파이 · 멈춤 예약 끝 · " + st.why());
            return;
        }
        if (!st.next().equals(p)) { plan = st.next(); if (st.next().changes() != p.changes() || st.next().fadeFrom() != p.fadeFrom()) save(st.next()); }
        Handler h = MediaNow.handler();
        h.removeCallbacks(TICK);
        h.postDelayed(TICK, HiFi.tick(plan, YtMusicLink.session(), now()));
    }
    private static int volume() {
        Context c = app;
        AudioManager a = c == null ? null : c.getSystemService(AudioManager.class);
        try { return a == null ? -1 : a.getStreamVolume(AudioManager.STREAM_MUSIC); } catch (RuntimeException no) { return -1; }
    }
    private static void volume(int index) {
        Context c = app;
        AudioManager a = c == null ? null : c.getSystemService(AudioManager.class);
        if (a != null && index >= 0) try { a.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0); } catch (RuntimeException refused) { /* do not disturb */ }
    }
    private static final String PREFS = "hifi", PLAN = "plan";
    private static void save(HiFi.Plan p) {
        Context c = app;
        if (c == null) return;
        SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (p == null) e.remove(PLAN); else e.putString(PLAN, p.json(now(), System.currentTimeMillis()).toString());
        e.apply();
    }
    /** At the app's start: a stop kept before the process ended goes on (read on the media thread). */
    static void restore(Context c) {
        Context a = c.getApplicationContext() == null ? c : c.getApplicationContext();
        MediaNow.handler().post(() -> {
            String kept = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PLAN, "");
            if (kept.isEmpty() || plan != null) return;
            HiFi.Plan p;
            try { p = HiFi.Plan.of(new JSONObject(kept), now(), System.currentTimeMillis()); } catch (Exception broken) { p = null; }
            app = a;
            if (p == null) { save(null); return; }
            log("하이파이 · 멈춤 예약 이어서 · " + HiFi.describe(p, now(), System.currentTimeMillis(), ZoneId.systemDefault()));
            keep(p);
        });
    }

    // ── waiting on the media thread ─────────────────────────────────────

    /** Whether it comes true within ms (the session read on the media thread every 150 ms; the watch kept on meanwhile). */
    static boolean await(BooleanSupplier ok, long ms) {
        Handler h = MediaNow.handler();
        if (Looper.myLooper() == h.getLooper()) return ok.getAsBoolean();
        long until = SystemClock.uptimeMillis() + ms;
        CountDownLatch done = new CountDownLatch(1);
        boolean[] seen = {false};
        h.post(new Runnable() { @Override public void run() {
            Context c = app;
            if (c != null) YtMusicLink.touch(c, false);
            boolean yes;
            try { yes = ok.getAsBoolean(); } catch (RuntimeException failed) { yes = false; }
            if (yes) { seen[0] = true; done.countDown(); return; }
            if (SystemClock.uptimeMillis() >= until) { done.countDown(); return; }
            h.postDelayed(this, 150);
        } });
        try { done.await(ms + 30_000, TimeUnit.MILLISECONDS); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        return seen[0];
    }
    /** Something done on the media thread (the plan's own), its answer waited for. */
    private static <T> T onMedia(java.util.concurrent.Callable<T> work) {
        Handler h = MediaNow.handler();
        if (Looper.myLooper() == h.getLooper()) try { return work.call(); } catch (Exception failed) { throw new IllegalStateException(failed); }
        java.util.concurrent.FutureTask<T> task = new java.util.concurrent.FutureTask<>(work);
        h.post(task);
        try { return task.get(10, TimeUnit.SECONDS); } catch (Exception failed) { throw new IllegalStateException(failed); }
    }

    private static void log(String line) {
        Context c = app;
        try { ((GyeotApp) c).store().phoneLog("  · " + line); } catch (RuntimeException | Error noStore) { /* tests */ }
    }

    /** (for checks) nothing kept, nothing waiting. */
    static void reset() {
        try { onMedia(() -> { plan = null; YtMusicLink.changed = null; MediaNow.handler().removeCallbacks(TICK); return null; }); } catch (RuntimeException ignored) { /* gone */ }
        Context c = app;
        if (c != null) c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        buttonsSeen = "";
    }
    /** (for checks) the plan kept now, as its file says it. */
    static JSONObject kept() { HiFi.Plan p = onMedia(HiFiRunner::plan); return p == null ? null : p.json(now(), System.currentTimeMillis()); }
}
