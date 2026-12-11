package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import dev.jun.gyeot.core.Drawing;
import dev.jun.gyeot.core.LiveAvatarPlan;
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
                fit = LiveLayers.register(base, pic, a);
                score = LiveLayers.layerScore(base, LiveLayers.place(pic, fit, base.w(), base.h()), LiveLayers.place(a, base.w(), base.h(), fit, base.w(), base.h()), j.character, s.step.min(), s.step.max(), s.step.optional());
            } else {
                fit = LiveLayers.register(base, pic, null);
                score = LiveLayers.variantScore(base, LiveLayers.place(pic, fit, base.w(), base.h()));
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
    /** The rig from the best tries: layers, patches and where things are, written as rig.json and PNGs. */
    private static void build(Job j) {
        try {
            j.note = "레이어를 맞추는 중"; tell(j);
            Img base = j.base(); int w = base.w(), h = base.h();
            Map<String, Img> pics = new HashMap<>(); Map<String, float[]> alphas = new HashMap<>();
            for (StepState s : j.steps.values()) {
                if (!s.usable() || s.best >= 999) continue;
                Bitmap b = decode(Files.readAllBytes(new File(j.work, s.file).toPath())); if (b == null) continue;
                Img pic = img(b, w, h); Fit fit = new Fit(s.scale, s.dx, s.dy, s.best);
                if (s.step.kind() == LiveAvatarPlan.Kind.LAYER) {
                    float[] a = LiveLayers.keyAlpha(pic, LiveLayers.KEYS[j.key]);
                    if (LiveLayers.coverage(a) < 0.0015) continue; // an optional part that is not there
                    alphas.put(s.step.key(), LiveLayers.place(a, w, h, fit, w, h));
                }
                pics.put(s.step.key(), LiveLayers.place(pic, fit, w, h));
            }
            JSONObject rig = rig(j, base, pics, alphas);
            LiveAvatarStore.write(new File(LiveAvatarStore.dir(j.app, j.id), LiveAvatarStore.RIG), rig);
            j.phase = "done"; j.note = ""; j.save();
            if (LiveAvatarStore.current(j.app).isEmpty()) LiveAvatarStore.current(j.app, j.id); else AssistantProfile.refreshAll();
        } catch (Throwable e) {
            j.phase = "failed"; j.error = "리그를 만들지 못했어요 · " + message(e); j.save();
        }
        tell(j);
    }

    static JSONObject rig(Job j, Img base, Map<String, Img> pics, Map<String, float[]> alphas) throws Exception {
        int w = base.w(), h = base.h();
        File dir = LiveAvatarStore.dir(j.app, j.id);
        float[] cut = alphas.containsKey("cut") ? LiveLayers.times(alphas.get("cut"), LiveLayers.grow(j.character, w, h, 6)) : j.character;
        float[] taken = new float[w * h];
        Map<String, float[]> vis = new HashMap<>();
        float[] browsGrown = alphas.containsKey("brows") ? LiveLayers.grow(alphas.get("brows"), w, h, 2) : null;
        for (String key : new String[]{"hair_front", "face", "body", "hair_back"}) {
            float[] a = alphas.get(key); if (a == null) continue;
            float[] v = new float[w * h];
            for (int i = 0; i < v.length; i++) v[i] = Math.min(a[i], cut[i]) * (1 - taken[i]) * ("face".equals(key) && browsGrown != null ? 1 - browsGrown[i] : 1);
            vis.put(key, v);
            for (int i = 0; i < v.length; i++) taken[i] = taken[i] + v[i] * (1 - taken[i]);
        }
        JSONArray layers = new JSONArray();
        float[] rest = LiveLayers.minus(cut, taken);
        String[][] order = {{"hair_back", "-0.6"}, {"rest", "-0.05"}, {"body", "0"}, {"face", "0"}};
        for (String[] o : order) {
            Img layer;
            if ("rest".equals(o[0])) { if (LiveLayers.coverage(rest) < 0.004) continue; layer = LiveLayers.compose(base, base, rest, null); }
            else {
                float[] a = alphas.get(o[0]), v = vis.get(o[0]); if (a == null) continue;
                float[] alpha = new float[a.length]; for (int i = 0; i < a.length; i++) alpha[i] = a[i] * (1 - v[i]) + cut[i] * v[i];
                layer = LiveLayers.compose(base, pics.get(o[0]), alpha, v);
            }
            JSONObject saved = save(dir, o[0] + ".png", layer, null); if (saved == null) continue;
            layers.put(saved.put("id", o[0]).put("depth", Double.parseDouble(o[1])));
        }
        // where the head is: the face layer's box, else the top of the character
        Box all = LiveLayers.box(cut, w, h, 0.5f, null);
        Box head = alphas.containsKey("face") ? LiveLayers.box(alphas.get("face"), w, h, 0.5f, null) : new Box(Math.round(all.cx() - all.width() * 0.3f), all.top(), Math.round(all.cx() + all.width() * 0.3f), Math.round(all.top() + all.height() * 0.42f));
        if (head.empty()) head = new Box(w / 4, h / 10, w * 3 / 4, h / 2);
        Box[] eyes = eyes(base, pics, alphas, head, w, h);
        Box mouth = mouth(base, pics, head, w, h);
        JSONObject eyePatches = new JSONObject(), mouthPatches = new JSONObject();
        for (String v : new String[]{"eyes_closed", "eyes_smile", "whites"}) {
            Img pic = pics.get(v); if (pic == null) continue;
            JSONArray sides = new JSONArray();
            for (int e = 0; e < 2; e++) {
                Box roi = new Box(Math.round(eyes[e].left() - eyes[e].width() * 0.45f), Math.round(eyes[e].top() - eyes[e].height() * 0.75f), Math.round(eyes[e].right() + eyes[e].width() * 0.45f), Math.round(eyes[e].bottom() + eyes[e].height() * 0.6f)).grow(0, w, h);
                float[] ring = LiveLayers.ellipse(w, h, roi, 0.35f);
                Img matched = LiveLayers.matched(base, pic, ring, roi);
                JSONObject saved = save(dir, v + "-" + e + ".png", LiveLayers.compose(matched, matched, LiveLayers.times(ring, cut), null), roi);
                if (saved != null) sides.put(saved);
            }
            if (sides.length() == 2) eyePatches.put(v.replace("eyes_", ""), sides);
        }
        if (pics.containsKey("whites") && alphas.containsKey("iris")) {
            JSONArray sclera = new JSONArray(), iris = new JSONArray();
            for (int e = 0; e < 2; e++) {
                Box eye = eyes[e].grow(Math.max(2, eyes[e].height() / 6), w, h);
                float[] white = LiveLayers.times(LiveLayers.whites(pics.get("whites"), eye), LiveLayers.ellipse(w, h, eye.grow(eye.height() / 4, w, h), 0.2f));
                white = LiveLayers.times(LiveLayers.blur(white, w, h, 1), cut);
                int[] px = new int[w * h]; for (int i = 0; i < px.length; i++) px[i] = Math.round(Math.min(1, white[i] * 1.3f) * 255) << 24 | 0xFFFFFF;
                JSONObject s = save(dir, "sclera-" + e + ".png", new Img(px, w, h), eye);
                Box irisRoi = new Box(Math.round(eyes[e].left() - eyes[e].width() * 0.2f), Math.round(eyes[e].top() - eyes[e].height() * 0.5f), Math.round(eyes[e].right() + eyes[e].width() * 0.2f), Math.round(eyes[e].bottom() + eyes[e].height() * 0.5f)).grow(0, w, h);
                float[] ia = LiveLayers.times(alphas.get("iris"), LiveLayers.ellipse(w, h, irisRoi, 0.1f));
                JSONObject i = save(dir, "iris-" + e + ".png", LiveLayers.compose(pics.get("iris"), pics.get("iris"), ia, null), irisRoi);
                if (s != null && i != null) { sclera.put(s); iris.put(i); }
            }
            if (sclera.length() == 2) { eyePatches.put("sclera", sclera); eyePatches.put("iris", iris); }
        }
        for (String v : new String[]{"mouth_a", "mouth_i", "mouth_u", "mouth_e", "mouth_o", "mouth_smile", "mouth_frown"}) {
            Img pic = pics.get(v); if (pic == null) continue;
            Box roi = new Box(Math.round(mouth.left() - mouth.width() * 0.5f), Math.round(mouth.top() - mouth.height() * 0.7f), Math.round(mouth.right() + mouth.width() * 0.5f), Math.round(mouth.bottom() + mouth.height() * 0.8f)).grow(0, w, h);
            float[] ring = LiveLayers.ellipse(w, h, roi, 0.45f);
            Img matched = LiveLayers.matched(base, pic, ring, roi);
            JSONObject saved = save(dir, v + ".png", LiveLayers.compose(matched, matched, LiveLayers.times(ring, cut), null), roi);
            if (saved != null) mouthPatches.put(v.substring(6), saved);
        }
        if (alphas.containsKey("brows")) {
            float[] a = alphas.get("brows"), hf = vis.get("hair_front");
            float[] v = new float[w * h]; for (int i = 0; i < v.length; i++) v[i] = Math.min(a[i], cut[i]) * (hf == null ? 1 : 1 - hf[i]);
            JSONObject saved = save(dir, "brows.png", LiveLayers.compose(base, pics.get("brows"), a, v), null);
            if (saved != null) { saved.put("id", "brows").put("depth", 0.3); eyePatches.put("brows", saved); }
        }
        // the front hair last, on top of everything
        if (alphas.containsKey("hair_front")) {
            float[] a = alphas.get("hair_front"), v = vis.get("hair_front");
            float[] alpha = new float[a.length]; for (int i = 0; i < a.length; i++) alpha[i] = a[i] * (1 - v[i]) + cut[i] * v[i];
            JSONObject saved = save(dir, "hair_front.png", LiveLayers.compose(base, pics.get("hair_front"), alpha, v), null);
            if (saved != null) layers.put(saved.put("id", "hair_front").put("depth", 0.5));
        }
        if (layers.length() == 0) { // nothing separated: the whole character, the head moved by the rig's warp
            JSONObject saved = save(dir, "whole.png", LiveLayers.compose(base, base, cut, null), null);
            if (saved == null) throw new IllegalStateException("캐릭터가 보이지 않아요.");
            layers.put(saved.put("id", "whole").put("depth", 0));
        }
        thumb(dir, base, head);
        JSONObject json = new JSONObject().put("version", 1).put("name", j.name()).put("made", System.currentTimeMillis()).put("w", w).put("h", h)
            .put("head", new JSONObject().put("cx", head.cx()).put("cy", head.cy()).put("rx", head.width() / 2f).put("ry", head.height() / 2f).put("neckX", head.cx()).put("neckY", head.bottom() - head.height() * 0.04f))
            .put("body", new JSONObject().put("top", all.top()).put("bottom", all.bottom()).put("cx", all.cx()))
            .put("eyes", new JSONArray().put(box(eyes[0])).put(box(eyes[1]))).put("mouth", box(mouth))
            .put("layers", layers).put("eye", eyePatches).put("mouths", mouthPatches).put("thumb", "thumb.png")
            .put("separated", new JSONArray(alphas.keySet())).put("variants", new JSONArray(pics.keySet()));
        return json;
    }
    private static JSONObject box(Box b) throws Exception { return new JSONObject().put("l", b.left()).put("t", b.top()).put("r", b.right()).put("b", b.bottom()); }

    /** The two eyes (picture's left first): what changed when the eyes closed, else the irises, else where eyes usually are. */
    static Box[] eyes(Img base, Map<String, Img> pics, Map<String, float[]> alphas, Box head, int w, int h) {
        Box search = new Box(head.left(), Math.round(head.top() + head.height() * 0.25f), head.right(), Math.round(head.top() + head.height() * 0.82f));
        float min = head.width() * head.height() * 0.002f;
        List<int[]> found = new ArrayList<>();
        if (pics.containsKey("eyes_closed")) found = LiveLayers.blobs(LiveLayers.grow(LiveLayers.changed(base, pics.get("eyes_closed"), 38, search), w, h, 3), w, h, 0.5f);
        if (found.size() < 1 && alphas.containsKey("iris")) found = LiveLayers.blobs(LiveLayers.times(alphas.get("iris"), LiveLayers.ellipse(w, h, search, 0.01f)), w, h, 0.5f);
        List<Box> two = new ArrayList<>();
        for (int[] b : found) { if (b[0] < min) break; two.add(new Box(b[1], b[2], b[3], b[4])); if (two.size() == 2) break; }
        float cx = head.cx();
        if (two.size() == 1) { Box o = two.get(0); two.add(new Box(Math.round(2 * cx - o.right()), o.top(), Math.round(2 * cx - o.left()), o.bottom())); }
        if (two.isEmpty()) {
            int ew = Math.round(head.width() * 0.2f), eh = Math.round(head.height() * 0.12f), ey = Math.round(head.top() + head.height() * 0.55f);
            two.add(new Box(Math.round(cx - head.width() * 0.3f) - ew / 2, ey - eh / 2, Math.round(cx - head.width() * 0.3f) + ew / 2, ey + eh / 2));
            two.add(new Box(Math.round(cx + head.width() * 0.3f) - ew / 2, ey - eh / 2, Math.round(cx + head.width() * 0.3f) + ew / 2, ey + eh / 2));
        }
        two.sort((a, b) -> Float.compare(a.cx(), b.cx()));
        return new Box[]{two.get(0), two.get(1)};
    }
    /** The mouth: what changed when it opened wide (and round), else where a mouth usually is. */
    static Box mouth(Img base, Map<String, Img> pics, Box head, int w, int h) {
        Box search = new Box(Math.round(head.left() + head.width() * 0.2f), Math.round(head.top() + head.height() * 0.6f), Math.round(head.right() - head.width() * 0.2f), Math.min(h, Math.round(head.bottom() + head.height() * 0.08f)));
        Box found = null; float min = head.width() * head.height() * 0.0015f;
        for (String v : new String[]{"mouth_a", "mouth_o"}) {
            if (!pics.containsKey(v)) continue;
            List<int[]> blobs = LiveLayers.blobs(LiveLayers.grow(LiveLayers.changed(base, pics.get(v), 38, search), w, h, 2), w, h, 0.5f);
            if (!blobs.isEmpty() && blobs.get(0)[0] >= min) { int[] b = blobs.get(0); Box box = new Box(b[1], b[2], b[3], b[4]); found = found == null ? box : found.union(box); }
        }
        if (found != null) return found;
        int mw = Math.round(head.width() * 0.2f), mh = Math.round(head.height() * 0.08f), my = Math.round(head.top() + head.height() * 0.82f), cx = Math.round(head.cx());
        return new Box(cx - mw / 2, my - mh / 2, cx + mw / 2, my + mh / 2);
    }

    /** Saves the part of img that shows (alpha), or the crop box; {file, x, y, w, h}, null when nothing shows. */
    private static JSONObject save(File dir, String name, Img img, Box crop) throws Exception {
        Box box = crop != null ? crop : LiveLayers.box(LiveLayers.alpha(img), img.w(), img.h(), 0.01f, null).grow(2, img.w(), img.h());
        if (box.empty() || box.width() < 2 || box.height() < 2) return null;
        Img part = LiveLayers.crop(img, box);
        Bitmap b = Bitmap.createBitmap(part.px(), part.w(), part.h(), Bitmap.Config.ARGB_8888);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(dir, name))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        b.recycle();
        return new JSONObject().put("file", name).put("x", box.left()).put("y", box.top()).put("w", box.width()).put("h", box.height());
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
