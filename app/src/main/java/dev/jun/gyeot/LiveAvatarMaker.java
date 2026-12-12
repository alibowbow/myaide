package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import dev.jun.gyeot.core.Drawing;
import dev.jun.gyeot.core.LiveAvatarPlan;
import dev.jun.gyeot.core.LiveCut;
import dev.jun.gyeot.core.LiveLayers;
import dev.jun.gyeot.core.LiveLayers.Box;
import dev.jun.gyeot.core.LiveLayers.Fit;
import dev.jun.gyeot.core.LiveLayers.Img;
import dev.jun.gyeot.core.LiveParts;
import dev.jun.gyeot.core.WorkBook;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 아바타 만들기 (준, 2026-12-11): GPT image draws candidate characters (as many as 준 wants), 준 picks one, and Nano Banana 3 through
 * the Antigravity subscription draws each of the rig's parts alone on a key color (LiveAvatarPlan.STEPS), each tried again until
 * it is good (LiveParts measures every try); LiveParts cuts the rig from them, saved as rig.json (LiveAvatarDrawable plays it).
 * No other way in (준: "레이어작업은 안티그래비티 나노바나나3로 해야돼 무조건"): a picture drawn by another image model is not
 * used, and a part that could not be drawn stops the avatar with that part named on screen, to draw again; nothing is guessed
 * from the original. Every picture Nano Banana returns, and a report, is also saved to the 들퍼레 folder (아바타 확인), so 준
 * can send them back to be checked. One job at a time, in the background; every picture is kept in the avatar's work folder, so
 * a job whose process ended picks up where it stopped (LiveAvatarActivity: 이어서 만들기). Two pictures are asked at once.
 */
final class LiveAvatarMaker {
    private LiveAvatarMaker() {}
    /** The rig's grid: the picture is worked and played at this size (a phone's screen shows it at about this size). */
    static final int W = 768;

    interface Watcher { void changed(Job job); }
    private static final CopyOnWriteArrayList<Watcher> WATCHERS = new CopyOnWriteArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static void watch(Watcher w) { WATCHERS.addIfAbsent(w); }
    static void unwatch(Watcher w) { WATCHERS.remove(w); }
    private static void tell(Job job) { MAIN.post(() -> { for (Watcher w : WATCHERS) w.changed(job); }); }

    /** The job running or last run (null: none since the app started). */
    static volatile Job job;

    /** One step's progress: wait, run, ok (good enough), weak (used, not great), failed (no usable picture: why says why). */
    static final class StepState {
        final LiveAvatarPlan.Step step; volatile String state = "wait"; volatile int tries; volatile double best = Double.NaN; volatile String file = "";
        volatile float scale = 1, dx, dy; volatile String note = "", why = "", model = "";
        /** Every try: its file, the model that drew it, its score and why it was not used. */
        final JSONArray history = new JSONArray();
        StepState(LiveAvatarPlan.Step step) { this.step = step; }
        boolean usable() { return !file.isEmpty() && !Double.isNaN(best) && best < LiveAvatarPlan.BAD; }
        void clear() { state = "wait"; tries = 0; best = Double.NaN; file = ""; why = ""; note = ""; }
        JSONObject json() throws Exception { return new JSONObject().put("state", state).put("tries", tries).put("best", Double.isNaN(best) ? -1 : best).put("file", file).put("scale", scale).put("dx", dx).put("dy", dy).put("why", why).put("model", model).put("history", history); }
        void read(JSONObject j) {
            if (j == null) return;
            state = j.optString("state", "wait"); if ("run".equals(state) || "none".equals(state)) state = "wait";
            tries = j.optInt("tries"); double b = j.optDouble("best", -1); best = b < 0 ? Double.NaN : b; file = j.optString("file");
            scale = (float) j.optDouble("scale", 1); dx = (float) j.optDouble("dx", 0); dy = (float) j.optDouble("dy", 0);
            why = j.optString("why"); model = j.optString("model");
            JSONArray h = j.optJSONArray("history"); if (h != null) for (int i = 0; i < h.length(); i++) history.put(h.opt(i));
        }
    }

    static final class Job {
        final String id; final Context app; final AppStore store; final File work;
        final JSONObject about;
        /** drawing: candidates are being drawn or can be; layering; done; failed (error says why). */
        volatile String phase = "drawing", error = "", note = "";
        final List<File> candidates = new CopyOnWriteArrayList<>();
        final AtomicInteger drawing = new AtomicInteger();
        final Map<String, StepState> steps = new LinkedHashMap<>();
        final AtomicBoolean stopped = new AtomicBoolean();
        final List<AtomicReference<Runnable>> cancels = new CopyOnWriteArrayList<>();
        final ExecutorService pool = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "gyeot-live-avatar"); t.setDaemon(true); return t; });
        private Img base; private float[] character; private byte[] baseBytes; private int key = -1;
        Job(Context app, AppStore store, String id, JSONObject about) {
            this.app = app; this.store = store; this.id = id; this.about = about; this.work = LiveAvatarStore.work(app, id);
            for (LiveAvatarPlan.Step s : LiveAvatarPlan.STEPS) steps.put(s.key(), new StepState(s));
        }
        String name() { return about.optString("name", "아바타"); }
        int tries() { return LiveAvatarPlan.tries(about.optInt("tries", 3)); }
        /** The parts that could not be drawn, by name. */
        List<String> failed() { List<String> out = new ArrayList<>(); for (StepState s : steps.values()) if ("failed".equals(s.state)) out.add(s.step.label()); return out; }
        /** The image model the parts were drawn with, as the CLI named it (empty: not named). */
        String model() { for (StepState s : steps.values()) if (!s.model.isEmpty()) return s.model; return ""; }
        boolean busy() { return drawing.get() > 0 || "layering".equals(phase); }
        int done() { int n = 0; for (StepState s : steps.values()) if (!"wait".equals(s.state) && !"run".equals(s.state)) n++; return n; }
        synchronized void save() {
            try {
                JSONObject st = new JSONObject(); for (Map.Entry<String, StepState> e : steps.entrySet()) st.put(e.getKey(), e.getValue().json());
                about.put("phase", phase).put("steps", st).put("key", key);
                LiveAvatarStore.write(new File(work, LiveAvatarStore.JOB), about);
            } catch (Exception ignored) { /* the next save writes it */ }
        }
        synchronized Img base() throws Exception {
            if (base == null) {
                baseBytes = Files.readAllBytes(new File(work, "base.png").toPath());
                Bitmap b = decode(baseBytes);
                int h = Math.round((float) W * b.getHeight() / b.getWidth());
                base = img(b, W, h);
                character = LiveLayers.backgroundAlpha(base, LiveLayers.corner(base));
                if (key < 0) key = LiveLayers.chooseKey(base);
            }
            return base;
        }
    }

    // ── starting ──────────────────────────────────────────────────────────────────────
    /** A new avatar: count candidates drawn by GPT image from 준's words (and a reference picture, when given). */
    static Job start(Context context, AppStore store, String name, String description, String style, byte[] reference, int count) throws Exception {
        Job running = job;
        if (running != null && running.busy()) throw new IllegalStateException("만들던 아바타가 아직 진행 중이에요.");
        String id = LiveAvatarStore.newId();
        JSONObject about = new JSONObject().put("name", name == null || name.isBlank() ? "아바타" : name.strip()).put("made", System.currentTimeMillis())
            .put("description", description == null ? "" : description.strip()).put("style", style).put("reference", reference != null).put("tries", 3);
        Job j = new Job(context.getApplicationContext(), store, id, about);
        if (!j.work.isDirectory() && !j.work.mkdirs()) throw new IllegalStateException("저장할 폴더를 만들지 못했어요.");
        if (reference != null) Files.write(new File(j.work, "reference.png").toPath(), reference);
        j.save();
        job = j; tell(j);
        more(j, count);
        return j;
    }
    /** An avatar left unfinished (the app was closed while it was made): its candidates and the steps already done. */
    static Job open(Context context, AppStore store, String id) {
        Job running = job;
        if (running != null && running.id.equals(id)) return running;
        JSONObject about = LiveAvatarStore.read(new File(LiveAvatarStore.work(context, id), LiveAvatarStore.JOB));
        if (about == null) return null;
        Job j = new Job(context.getApplicationContext(), store, id, about);
        File[] files = j.work.listFiles((d, n) -> n.startsWith("cand-"));
        if (files != null) { java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified())); for (File f : files) j.candidates.add(f); }
        JSONObject st = about.optJSONObject("steps");
        if (st != null) for (Map.Entry<String, StepState> e : j.steps.entrySet()) e.getValue().read(st.optJSONObject(e.getKey()));
        j.key = about.optInt("key", -1);
        String phase = about.optString("phase", "drawing");
        j.phase = "done".equals(phase) ? "done" : new File(j.work, "base.png").isFile() ? "paused" : "drawing";
        if ("quota".equals(phase) && "paused".equals(j.phase)) { j.phase = "quota"; j.error = quotaError(j); }
        job = j;
        return j;
    }
    /** Stops what runs (the pictures being drawn are dropped; what is saved stays). */
    static void stop(Job j) {
        if (j == null) return;
        j.stopped.set(true);
        for (AtomicReference<Runnable> c : j.cancels) { Runnable r = c.get(); if (r != null) try { r.run(); } catch (RuntimeException ignored) {} }
        j.pool.shutdownNow();
        if ("layering".equals(j.phase)) j.phase = "paused";
        j.note = "멈췄어요"; j.save(); tell(j);
    }

    // ── candidates (GPT image) ────────────────────────────────────────────────────────
    /** count more candidates. */
    static void more(Job given, int count) {
        if ("layering".equals(given.phase)) return;
        Job j = given.pool.isShutdown() || given.stopped.get() ? reopen(given) : given;
        j.stopped.set(false);
        j.phase = "drawing"; j.error = "";
        for (int i = 0; i < Math.max(1, count); i++) {
            j.drawing.incrementAndGet(); tell(j);
            j.pool.execute(() -> {
                try { drawCandidate(j); }
                catch (java.util.concurrent.CancellationException stopped) { /* stopped */ }
                catch (Exception e) { j.error = message(e); }
                finally { j.drawing.decrementAndGet(); tell(j); }
            });
        }
    }
    private static void drawCandidate(Job j) throws Exception {
        String route = AssistantProfileUi.route(j.store);
        boolean reference = new File(j.work, "reference.png").isFile();
        String prompt = LiveAvatarPlan.characterPrompt(j.about.optString("description"), j.about.optString("style"), reference);
        JSONObject raw = new JSONObject().put("prompt", prompt).put("aspect", "portrait").put("edit", reference).put("codex", "codex".equals(route));
        if (route.isEmpty()) {
            if (!j.store.antigravity.connected()) throw new IllegalStateException("캐릭터를 그릴 GPT 이미지 연결이 없어요. 설정 → ChatGPT에서 연결해 주세요.");
            raw.put("renderer", WorkBook.ANTIGRAVITY); j.note = "GPT 이미지 연결이 없어서 나노바나나로 그려요";
        }
        JSONArray sources = new JSONArray();
        if (reference) sources.put(source(Files.readAllBytes(new File(j.work, "reference.png").toPath())));
        AtomicReference<Runnable> cancel = new AtomicReference<>(); j.cancels.add(cancel);
        try {
            JSONObject picture = PictureMaker.draw(j.store, Drawing.directArguments(raw.toString()), sources, cancel, () -> { if (j.stopped.get()) throw new java.util.concurrent.CancellationException(); }, "codex".equals(route));
            byte[] bytes = Base64.getMimeDecoder().decode(picture.optString("data"));
            if (bytes.length == 0 || decode(bytes) == null) throw new IllegalStateException("그림이 오지 않았어요.");
            File f = new File(j.work, "cand-" + System.currentTimeMillis() + "-" + j.candidates.size() + ".png");
            Files.write(f.toPath(), bytes);
            j.candidates.add(f);
        } finally { j.cancels.remove(cancel); }
    }

    // ── layers (Nano Banana) ──────────────────────────────────────────────────────────
    /** 준 picked this candidate: Nano Banana separates it, tries times at most per step. */
    static void choose(Job j, File candidate, int tries) throws Exception {
        if (!j.store.antigravity.connected()) throw new IllegalStateException("레이어를 나누려면 안티그래비티 연결이 필요해요. 설정 → AI 연결 → 안티그래비티에서 로그인해 주세요.");
        if (candidate != null) {
            Files.copy(candidate.toPath(), new File(j.work, "base.png").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            for (StepState s : j.steps.values()) { s.clear(); s.model = ""; }
            j.about.put("chosen", candidate.getName());
        }
        j.about.put("tries", LiveAvatarPlan.tries(tries));
        resume(j);
    }
    /** Antigravity said its image quota ran out: the try it was on is given back, and the avatar stops (not each part with it). */
    static final class OutOfQuota extends Exception {
        final long at; final String text;
        OutOfQuota(long at, String text) { super(text); this.at = at; this.text = text; }
    }
    /** The one line for a quota stop: when Antigravity draws again, and what stays. */
    private static String quotaError(Job j) {
        int have = 0; for (StepState s : j.steps.values()) if ("ok".equals(s.state) || "weak".equals(s.state)) have++;
        int left = j.steps.size() - have;
        return LiveAvatarPlan.quotaLine(j.about.optLong("quotaUntil", -1), System.currentTimeMillis(), java.time.ZoneId.systemDefault())
            + (have > 0 ? " · 받은 부위 " + have + "개는 그대로 두고" : "") + " · 다시 그리면 남은 " + left + "개만 이어서 받아요";
    }
    private static void quotaStop(Job j, OutOfQuota q) {
        try { j.about.put("quotaUntil", q.at).put("quotaText", q.text.length() > 4000 ? q.text.substring(0, 4000) : q.text).put("quotaAt", System.currentTimeMillis()); }
        catch (Exception ignored) { /* the line still says it ran out */ }
        j.phase = "quota"; j.note = ""; j.error = quotaError(j);
        report(j); j.save(); tell(j);
    }
    /** Runs the steps not done yet, one at a time (a failed step again from its first try), then builds the rig when every
     *  part is there. Antigravity's image quota is shared: asking for every part at once spent it in a moment (0.4.904). */
    static void resume(Job j) {
        Job fresh = j.pool.isShutdown() ? reopen(j) : j;
        fresh.phase = "layering"; fresh.error = ""; fresh.note = ""; fresh.stopped.set(false); fresh.save(); tell(fresh);
        List<StepState> left = new ArrayList<>();
        for (StepState s : fresh.steps.values()) if (!"ok".equals(s.state) && !"weak".equals(s.state)) { if ("failed".equals(s.state)) s.clear(); left.add(s); }
        Runnable finish = () -> fresh.pool.execute(() -> {
            List<String> failed = fresh.failed();
            if (failed.isEmpty()) { build(fresh); return; }
            fresh.phase = "failed"; fresh.note = "";
            fresh.error = "나노바나나3로 그리지 못한 부위가 있어요 · " + String.join(", ", failed) + " · 다시 그리면 그 부위만 다시 그려요";
            report(fresh); fresh.save(); tell(fresh);
        });
        fresh.about.remove("quotaUntil"); fresh.about.remove("quotaText");
        if (left.isEmpty()) { finish.run(); return; }
        fresh.pool.execute(() -> {
            for (StepState s : left) {
                if (fresh.stopped.get()) return;
                try { runStep(fresh, s); }
                catch (java.util.concurrent.CancellationException stopped) { s.state = "wait"; return; }
                catch (OutOfQuota q) {
                    s.state = s.usable() ? (s.best <= LiveAvatarPlan.GOOD ? "ok" : "weak") : "wait"; s.why = ""; s.note = "";
                    quotaStop(fresh, q); return;
                }
                catch (Exception e) { s.state = "failed"; s.why = "나노바나나3 호출이 실패했어요 · " + message(e); }
                finally { fresh.save(); tell(fresh); }
            }
            if (!fresh.stopped.get()) finish.run();
        });
    }
    private static Job reopen(Job j) { job = null; Job k = open(j.app, j.store, j.id); return k == null ? j : k; }

    private static void runStep(Job j, StepState s) throws Exception {
        Img base = j.base();
        s.state = "run"; s.why = ""; tell(j);
        int max = j.tries(), waits = 0; String last = "";
        while (s.tries < max && !j.stopped.get()) {
            int n = ++s.tries; s.note = n > 1 ? n + "번째 그리는 중" : ""; tell(j);
            JSONObject raw = new JSONObject().put("prompt", LiveAvatarPlan.partPrompt(s.step, j.key)).put("aspect", LiveAvatarPlan.aspect(s.step)).put("edit", true).put("renderer", WorkBook.ANTIGRAVITY);
            JSONArray sources = new JSONArray().put(source(j.baseBytes));
            AtomicReference<Runnable> cancel = new AtomicReference<>(); j.cancels.add(cancel);
            JSONObject picture;
            try {
                picture = PictureMaker.draw(j.store, Drawing.directArguments(raw.toString()), sources, cancel, () -> { if (j.stopped.get()) throw new java.util.concurrent.CancellationException(); }, false);
            } catch (java.util.concurrent.CancellationException stopped) { throw stopped; }
            catch (Exception e) {
                String full = full(e);
                if (LiveAvatarPlan.quota(full)) {
                    // the quota ran out: this try is given back; a short limit is waited out, a long one stops the avatar
                    s.tries--; long delay = LiveAvatarPlan.resetAfter(full);
                    if (delay >= 0 && delay <= LiveAvatarPlan.QUOTA_WAIT && waits++ < LiveAvatarPlan.QUOTA_WAITS) {
                        long until = System.currentTimeMillis() + delay + 1500;
                        while (System.currentTimeMillis() < until) {
                            if (j.stopped.get()) throw new java.util.concurrent.CancellationException();
                            s.note = "쿼터 대기 · " + Math.max(1, (until - System.currentTimeMillis() + 999) / 1000) + "초"; tell(j);
                            try { Thread.sleep(Math.min(1000, Math.max(1, until - System.currentTimeMillis()))); }
                            catch (InterruptedException stopped) { throw new java.util.concurrent.CancellationException(); }
                        }
                        s.note = ""; continue;
                    }
                    s.note = ""; throw new OutOfQuota(delay < 0 ? -1 : System.currentTimeMillis() + delay, full);
                }
                last = "나노바나나3 호출이 실패했어요 · " + message(e);
                tried(s, "", "", "", Double.NaN, last); continue;
            } finally { j.cancels.remove(cancel); }
            String model = picture.optString("imageModel"), kind = picture.optString("imageModelKind", "unknown");
            if (!model.isEmpty()) s.model = model;
            byte[] bytes = Base64.getMimeDecoder().decode(picture.optString("data"));
            Bitmap b = decode(bytes);
            String name = s.step.key() + "-" + n + ".png";
            if (b != null) { Files.write(new File(j.work, name).toPath(), bytes); keep(j, name, bytes); }
            if ("other".equals(kind)) {
                // another account model drew it: another try draws with the same one, so this part stops here
                last = model + "로 그려져서 쓰지 않았어요 · 나노바나나3로 그린 그림만 써요";
                tried(s, name, model, kind, Double.NaN, last);
                break;
            }
            if (b == null) { last = "나노바나나3가 읽을 수 있는 그림을 주지 않았어요"; tried(s, "", model, kind, Double.NaN, last); continue; }
            LiveParts.Try t = LiveParts.measure(base, j.character, s.step, picture(b, s.step, base.w(), base.h()), j.key);
            tried(s, name, model, kind, t.score(), t.why());
            if (!t.usable()) { last = t.why().isEmpty() ? "부위가 잘 그려지지 않았어요" : t.why(); continue; }
            if (Double.isNaN(s.best) || t.score() < s.best) { s.best = t.score(); s.file = name; s.scale = t.fit().scale(); s.dx = t.fit().dx(); s.dy = t.fit().dy(); }
            j.save();
            if (s.best <= LiveAvatarPlan.GOOD) break;
        }
        if (j.stopped.get()) throw new java.util.concurrent.CancellationException();
        s.state = !s.usable() ? "failed" : s.best <= LiveAvatarPlan.GOOD ? "ok" : "weak";
        s.why = "failed".equals(s.state) ? (last.isEmpty() ? "잘 그려지지 않았어요" : last) : "";
        s.note = "";
    }
    private static void tried(StepState s, String file, String model, String kind, double score, String why) {
        try { synchronized (s.history) { s.history.put(new JSONObject().put("file", file).put("model", model).put("kind", kind).put("score", Double.isNaN(score) ? -1 : Math.round(score * 10) / 10.0).put("why", why)); } }
        catch (Exception ignored) { /* the history is only for the report */ }
    }

    // ── the check pictures, in the 들퍼레 folder ─────────────────────────────────────────
    /** One Nano Banana picture, kept in the 들퍼레 folder's 아바타 확인 (the avatar's own folder keeps it too). */
    private static void keep(Job j, String name, byte[] bytes) {
        try {
            String file = folder(j) + "-" + name;
            SharedMediaOutput.save(j.app, "live-avatar-" + j.id + "-" + name + "-" + bytes.length, SharedMediaOutput.AVATAR, file, "image/" + (bytes.length > 3 && (bytes[0] & 0xFF) == 0xFF ? "jpeg" : "png"), bytes, () -> {});
        } catch (Throwable e) { j.note = "확인용 그림을 들퍼레 폴더에 저장하지 못했어요 · " + message(e); }
    }
    private static String folder(Job j) { return "avatar-" + j.id.replaceAll("[^A-Za-z0-9_-]", ""); }
    /** The report (each step's tries, scores, the model and why), and the original, in the 들퍼레 folder. */
    static void report(Job j) {
        try {
            JSONObject r = new JSONObject().put("avatar", j.id).put("name", j.name()).put("key", j.key).put("phase", j.phase).put("error", j.error).put("quota", j.about.optString("quotaText"))
                .put("model", j.model()).put("made", System.currentTimeMillis());
            JSONObject st = new JSONObject();
            for (Map.Entry<String, StepState> e : j.steps.entrySet()) st.put(e.getKey(), e.getValue().json());
            r.put("steps", st);
            byte[] bytes = r.toString(1).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            SharedMediaOutput.save(j.app, "live-avatar-" + j.id + "-report-" + System.currentTimeMillis(), SharedMediaOutput.AVATAR, folder(j) + "-report-" + System.currentTimeMillis() + ".json", "application/json", bytes, () -> {});
            if (!j.about.optBoolean("baseSaved")) {
                j.base();
                SharedMediaOutput.save(j.app, "live-avatar-" + j.id + "-base", SharedMediaOutput.AVATAR, folder(j) + "-base.png", "image/png", j.baseBytes, () -> {});
                j.about.put("baseSaved", true);
            }
        } catch (Throwable e) { j.note = "확인용 기록을 들퍼레 폴더에 저장하지 못했어요 · " + message(e); }
    }

    // ── the rig ───────────────────────────────────────────────────────────────────────
    /** The rig from the best tries: LiveParts cuts the parts, each saved as its own PNG, and the rig (LiveRig) as rig.json. */
    private static void build(Job j) {
        try {
            j.note = "부위를 자르는 중"; tell(j);
            Img base = j.base(); int w = base.w(), h = base.h();
            Map<String, LiveParts.Layer> layers = new HashMap<>();
            for (StepState s : j.steps.values()) {
                Bitmap b = s.usable() ? decode(Files.readAllBytes(new File(j.work, s.file).toPath())) : null;
                if (b == null) { s.state = "failed"; s.why = "고른 그림을 읽지 못했어요"; continue; }
                LiveParts.Try t = LiveParts.measure(base, j.character, s.step, picture(b, s.step, w, h), j.key);
                if (!t.usable()) { s.state = "failed"; s.why = t.why(); continue; }
                layers.put(s.step.key(), t.layer());
            }
            if (!j.failed().isEmpty()) throw new LiveParts.Missing("", "다시 그려야 할 부위가 있어요");
            LiveCut.Result cut = LiveParts.cut(base, j.character, layers);
            File dir = LiveAvatarStore.dir(j.app, j.id);
            Map<LiveCut.Piece, String> files = new HashMap<>(); int n = 0;
            for (LiveCut.Piece p : cut.pieces) {
                String name = "p" + (n++) + "-" + p.role() + (p.side() >= 0 ? "-" + p.side() : "") + (p.shape().isEmpty() ? "" : "-" + p.shape()) + ".png";
                Bitmap b = Bitmap.createBitmap(p.img().px(), p.img().w(), p.img().h(), Bitmap.Config.ARGB_8888);
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(dir, name))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
                b.recycle();
                files.put(p, name);
            }
            JSONObject rig = cut.rig(files).json().put("name", j.name()).put("made", System.currentTimeMillis()).put("thumb", "thumb.png")
                .put("missing", new JSONArray(cut.missing)).put("model", j.model()).put("parts", "nb3-layers");
            float headW = cut.rx * 2;
            thumb(dir, base, new Box(Math.round(cut.hcx - headW / 2), Math.round(cut.top), Math.round(cut.hcx + headW / 2), Math.round(cut.chin)));
            LiveAvatarStore.write(new File(dir, LiveAvatarStore.RIG), rig);
            j.phase = "done"; j.note = ""; report(j); j.save();
            if (LiveAvatarStore.current(j.app).isEmpty()) LiveAvatarStore.current(j.app, j.id); else AssistantProfile.refreshAll();
        } catch (LiveParts.Missing m) {
            StepState s = j.steps.get(m.step);
            if (s != null) { s.state = "failed"; s.why = m.getMessage(); }
            j.phase = "failed"; j.note = "";
            j.error = "부위를 맞추지 못했어요 · " + String.join(", ", j.failed()) + " · 다시 그리면 그 부위만 다시 그려요";
            report(j); j.save();
        } catch (Throwable e) {
            j.phase = "failed"; j.error = "리그를 만들지 못했어요 · " + message(e); report(j); j.save();
        }
        tell(j);
    }

    /** A square picture of the head for lists. */
    private static void thumb(File dir, Img base, Box head) throws Exception {
        int side = Math.round(Math.max(head.width(), head.height()) * 1.5f), cx = Math.round(head.cx()), cy = Math.round(head.cy());
        Box sq = new Box(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2).grow(0, base.w(), base.h());
        Img part = LiveLayers.crop(base, sq);
        Bitmap b = Bitmap.createBitmap(part.px(), part.w(), part.h(), Bitmap.Config.ARGB_8888);
        Bitmap s = Bitmap.createScaledBitmap(b, 256, Math.max(1, Math.round(256f * part.h() / part.w())), true);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(dir, "thumb.png"))) { s.compress(Bitmap.CompressFormat.PNG, 100, out); }
        if (s != b) s.recycle(); b.recycle();
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────
    static Bitmap decode(byte[] bytes) {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inPreferredConfig = Bitmap.Config.ARGB_8888; o.inMutable = false;
        return bytes == null || bytes.length == 0 ? null : BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
    }
    /** A step's picture as LiveParts measures it: a part on the character's grid; an expression sheet at its own size (its
     *  width at most 1024, so a big picture costs no more to cut). */
    static Img picture(Bitmap b, LiveAvatarPlan.Step step, int w, int h) {
        if (step.kind() != LiveAvatarPlan.Kind.SHEET) return img(b, w, h);
        int sw = Math.min(1024, b.getWidth()), sh = Math.max(1, Math.round(b.getHeight() * sw / (float) b.getWidth()));
        return img(b, sw, sh);
    }
    static Img img(Bitmap b, int w, int h) {
        Bitmap s = b.getWidth() == w && b.getHeight() == h ? b : Bitmap.createScaledBitmap(b, w, h, true);
        int[] px = new int[w * h]; s.getPixels(px, 0, w, 0, 0, w, h);
        if (s != b) s.recycle();
        return new Img(px, w, h);
    }
    private static JSONObject source(byte[] bytes) throws Exception { return new JSONObject().put("data", Base64.getEncoder().encodeToString(bytes)).put("mime", "image/png"); }
    /** The whole error, causes included (message() cuts it for the screen; the reset time is at its end). */
    private static String full(Throwable e) {
        StringBuilder b = new StringBuilder();
        for (Throwable t = e; t != null && b.length() < 8000; t = t.getCause()) { String m = t.getMessage(); if (m != null) b.append(b.length() > 0 ? " · " : "").append(m); }
        return b.toString();
    }
    static String message(Throwable e) { String m = e.getMessage(); return m == null || m.isBlank() ? e.getClass().getSimpleName() : m.length() > 160 ? m.substring(0, 160) + "…" : m; }
    static byte[] png(Bitmap b) { ByteArrayOutputStream out = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, out); return out.toByteArray(); }
}
