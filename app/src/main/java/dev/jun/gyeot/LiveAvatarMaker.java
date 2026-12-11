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
 * 아바타 만들기 (준, 2026-12-11): GPT image draws candidate characters (as many as 준 wants), 준 picks one, and Nano Banana through
 * the Antigravity subscription separates it into the rig's pictures (LiveAvatarPlan.STEPS), each tried again until it is good
 * (LiveLayers measures every try); then the layers, the eye and mouth patches and where the head, eyes and mouth are, as rig.json
 * (LiveAvatarDrawable plays it). One job at a time, in the background; every picture is kept in the avatar's work folder, so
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

    /** One step's progress: wait, run, ok (good enough), weak (used, not great), none (left out: optional and empty, or failed). */
    static final class StepState {
        final LiveAvatarPlan.Step step; volatile String state = "wait"; volatile int tries; volatile double best = Double.NaN; volatile String file = "";
        volatile float scale = 1, dx, dy; volatile String note = "";
        StepState(LiveAvatarPlan.Step step) { this.step = step; }
        boolean usable() { return !file.isEmpty() && !Double.isNaN(best) && best < LiveAvatarPlan.BAD; }
        JSONObject json() throws Exception { return new JSONObject().put("state", state).put("tries", tries).put("best", Double.isNaN(best) ? -1 : best).put("file", file).put("scale", scale).put("dx", dx).put("dy", dy); }
        void read(JSONObject j) {
            if (j == null) return;
            state = j.optString("state", "wait"); if ("run".equals(state)) state = "wait";
            tries = j.optInt("tries"); double b = j.optDouble("best", -1); best = b < 0 ? Double.NaN : b; file = j.optString("file");
            scale = (float) j.optDouble("scale", 1); dx = (float) j.optDouble("dx", 0); dy = (float) j.optDouble("dy", 0);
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
        int tries() { return LiveAvatarPlan.tries(about.optInt("tries", 2)); }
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
            .put("description", description == null ? "" : description.strip()).put("style", style).put("reference", reference != null).put("tries", 2);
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
            for (StepState s : j.steps.values()) { s.state = "wait"; s.tries = 0; s.best = Double.NaN; s.file = ""; }
            j.about.put("chosen", candidate.getName());
        }
        j.about.put("tries", LiveAvatarPlan.tries(tries));
        resume(j);
    }
    /** Runs the steps not done yet, then builds the rig. */
    static void resume(Job j) {
        Job fresh = j.pool.isShutdown() ? reopen(j) : j;
        fresh.phase = "layering"; fresh.error = ""; fresh.note = ""; fresh.stopped.set(false); fresh.save(); tell(fresh);
        List<StepState> left = new ArrayList<>();
        for (StepState s : fresh.steps.values()) if (!"ok".equals(s.state) && !"weak".equals(s.state) && !"none".equals(s.state)) left.add(s);
        AtomicInteger open = new AtomicInteger(left.size());
        Runnable finish = () -> fresh.pool.execute(() -> build(fresh));
        if (left.isEmpty()) { finish.run(); return; }
        // the cut first: the others' scores do not need it, but a failing connection shows at once
        for (StepState s : left) fresh.pool.execute(() -> {
            try { runStep(fresh, s); }
            catch (java.util.concurrent.CancellationException stopped) { s.state = "wait"; }
            catch (Exception e) { s.state = s.usable() ? "weak" : s.step.optional() ? "none" : "none"; s.note = message(e); if (fresh.error.isEmpty() && !s.step.optional()) fresh.error = s.step.label() + ": " + message(e); }
            finally { fresh.save(); tell(fresh); if (open.decrementAndGet() == 0 && !fresh.stopped.get()) finish.run(); }
        });
    }
    private static Job reopen(Job j) { job = null; Job k = open(j.app, j.store, j.id); return k == null ? j : k; }

    private static void runStep(Job j, StepState s) throws Exception {
        Img base = j.base();
        s.state = "run"; tell(j);
        int max = j.tries();
        while (s.tries < max && !j.stopped.get()) {
            int n = ++s.tries; s.note = n > 1 ? n + "번째 그리는 중" : ""; tell(j);
            JSONObject raw = new JSONObject().put("prompt", LiveAvatarPlan.partPrompt(s.step, j.key)).put("aspect", "portrait").put("edit", true).put("renderer", WorkBook.ANTIGRAVITY);
            JSONArray sources = new JSONArray().put(source(j.baseBytes));
            AtomicReference<Runnable> cancel = new AtomicReference<>(); j.cancels.add(cancel);
            byte[] bytes;
            try {
                JSONObject picture = PictureMaker.draw(j.store, Drawing.directArguments(raw.toString()), sources, cancel, () -> { if (j.stopped.get()) throw new java.util.concurrent.CancellationException(); }, false);
                bytes = Base64.getMimeDecoder().decode(picture.optString("data"));
            } catch (java.util.concurrent.CancellationException stopped) { throw stopped; }
            catch (Exception e) { s.note = message(e); if (n >= max) throw e; continue; }
            finally { j.cancels.remove(cancel); }
            Bitmap b = decode(bytes); if (b == null) continue;
            String name = s.step.key() + "-" + n + ".png";
            Files.write(new File(j.work, name).toPath(), bytes);
            Img pic = img(b, base.w(), base.h());
            Fit fit; double score;
            if (s.step.kind() == LiveAvatarPlan.Kind.LAYER) {
                float[] a = LiveLayers.keyAlpha(pic, LiveLayers.KEYS[j.key]);
                fit = LiveLayers.register(base, pic, LiveLayers.layerWeight(base, pic, a, j.character));
                score = LiveLayers.layerScore(base, LiveLayers.place(pic, fit, base.w(), base.h()), LiveLayers.place(a, base.w(), base.h(), fit, base.w(), base.h()), j.character, s.step.min(), s.step.max(), s.step.optional());
            } else {
                fit = LiveLayers.register(base, pic, null);
                score = LiveCut.score(base, LiveLayers.place(pic, fit, base.w(), base.h()), j.character, s.step.min(), s.step.max());
            }
            if (Double.isNaN(s.best) || score < s.best) { s.best = score; s.file = name; s.scale = fit.scale(); s.dx = fit.dx(); s.dy = fit.dy(); }
            j.save();
            if (s.best <= LiveAvatarPlan.GOOD) break;
        }
        if (j.stopped.get()) throw new java.util.concurrent.CancellationException();
        s.state = !s.usable() ? "none" : s.best <= LiveAvatarPlan.GOOD ? "ok" : "weak";
        s.note = "none".equals(s.state) ? (s.step.optional() ? "없이 만들어요" : "잘 나뉘지 않았어요") : "";
    }

    // ── the rig ───────────────────────────────────────────────────────────────────────
    /** The rig from the best tries: LiveCut cuts the parts, each saved as its own PNG, and the rig (LiveRig) as rig.json. */
    private static void build(Job j) {
        try {
            j.note = "부위를 자르는 중"; tell(j);
            Img base = j.base(); int w = base.w(), h = base.h();
            Map<String, Img> pics = new HashMap<>(); Map<String, float[]> alphas = new HashMap<>(); Map<String, Img> layers = new HashMap<>();
            for (StepState s : j.steps.values()) {
                if (!s.usable() || s.best >= 999) continue;
                Bitmap b = decode(Files.readAllBytes(new File(j.work, s.file).toPath())); if (b == null) continue;
                Img pic = img(b, w, h); Fit fit = new Fit(s.scale, s.dx, s.dy, s.best);
                if (s.step.kind() == LiveAvatarPlan.Kind.LAYER) {
                    float[] a = LiveLayers.keyAlpha(pic, LiveLayers.KEYS[j.key]);
                    if (LiveLayers.coverage(a) < 0.0015) continue; // an optional part that is not there
                    alphas.put(s.step.key(), LiveLayers.place(a, w, h, fit, w, h));
                    layers.put(s.step.key(), LiveLayers.place(pic, fit, w, h));
                } else pics.put(s.step.key(), LiveLayers.place(pic, fit, w, h));
            }
            LiveCut.Result cut = LiveCut.cut(base, j.character, pics, layers.get("hair_back"), alphas.get("hair_back"), alphas.get("hair_front"));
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
                .put("missing", new JSONArray(cut.missing)).put("variants", new JSONArray(pics.keySet()));
            float headW = cut.rx * 2;
            thumb(dir, base, new Box(Math.round(cut.hcx - headW / 2), Math.round(cut.top), Math.round(cut.hcx + headW / 2), Math.round(cut.chin)));
            LiveAvatarStore.write(new File(dir, LiveAvatarStore.RIG), rig);
            j.phase = "done"; j.note = ""; j.save();
            if (LiveAvatarStore.current(j.app).isEmpty()) LiveAvatarStore.current(j.app, j.id); else AssistantProfile.refreshAll();
        } catch (Throwable e) {
            j.phase = "failed"; j.error = "리그를 만들지 못했어요 · " + message(e); j.save();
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
    static Img img(Bitmap b, int w, int h) {
        Bitmap s = b.getWidth() == w && b.getHeight() == h ? b : Bitmap.createScaledBitmap(b, w, h, true);
        int[] px = new int[w * h]; s.getPixels(px, 0, w, 0, 0, w, h);
        if (s != b) s.recycle();
        return new Img(px, w, h);
    }
    private static JSONObject source(byte[] bytes) throws Exception { return new JSONObject().put("data", Base64.getEncoder().encodeToString(bytes)).put("mime", "image/png"); }
    static String message(Throwable e) { String m = e.getMessage(); return m == null || m.isBlank() ? e.getClass().getSimpleName() : m.length() > 160 ? m.substring(0, 160) + "…" : m; }
    static byte[] png(Bitmap b) { ByteArrayOutputStream out = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, out); return out.toByteArray(); }
}
