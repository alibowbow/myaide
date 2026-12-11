package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Choreographer;

import dev.jun.gyeot.core.LiveMotion;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays a Live2D-style avatar made by 아바타 만들기 (LiveAvatarMaker's rig.json and PNGs): every layer is drawn as a mesh bent each
 * frame by the pose (core/LiveMotion): the head turns and nods with parallax by depth (back hair behind, the face, its features,
 * the front hair in front: a cylinder warp, so the middle moves more than the edge), tilts about the neck, the body sways and
 * breathes, the hair swings after the head; the eyes blink and smile (the closed and smiling patches eased over them), the
 * irises look about inside the whites, the brows lift and tilt, the mouth takes each vowel's shape (its patches), cheeks blush;
 * small marks (hearts, a sweat drop, dizzy stars, sparkles, a question mark, thinking dots) appear beside the head. No radial
 * rays (준 does not like them). head: drawn as a round face for a small place (the main chat's header) instead of the whole
 * character. listen: follows LiveAvatarBus (음성조작's stages and voice, the main chat's reading aloud) while it runs.
 */
final class LiveAvatarDrawable extends Drawable implements Animatable, Choreographer.FrameCallback {
    private final Context context;
    final String id, name;
    private final boolean head, listen;
    private final float W, H, hcx, hcy, rx, ry, neckX, neckY, bottom, bodyCx;
    private final RectF[] eyes = new RectF[2];
    private final RectF mouth;
    private final List<Part> layers = new ArrayList<>();
    private final Map<String, Part[]> eyeParts = new HashMap<>();
    private final Map<String, Part> mouthParts = new HashMap<>();
    private Part browL, browR;
    private final LiveMotion motion = new LiveMotion();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), mask = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
        blush = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), back = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix pre = new Matrix();
    private final float[] point = new float[2];
    private final Path shape = new Path();
    private boolean running;
    private long lastFrame;
    private final long frameNs;
    private LiveMotion.Pose pose;
    private int backdrop;

    /** One picture of the rig: its bitmap, where it sits (rig px), how deep it is, its mesh. */
    private static final class Part {
        final Bitmap bitmap; final float x, y, w, h, depth; final boolean hair; final int cols, rows; final float[] rig, verts;
        Part(Bitmap bitmap, float x, float y, float w, float h, float depth, boolean hair, int cell) {
            this.bitmap = bitmap; this.x = x; this.y = y; this.w = w; this.h = h; this.depth = depth; this.hair = hair;
            cols = Math.max(2, Math.min(24, Math.round(w / cell))); rows = Math.max(2, Math.min(28, Math.round(h / cell)));
            rig = new float[(cols + 1) * (rows + 1) * 2]; verts = new float[rig.length];
            int k = 0;
            for (int r = 0; r <= rows; r++) for (int c = 0; c <= cols; c++) { rig[k++] = x + w * c / cols; rig[k++] = y + h * r / rows; }
        }
    }

    private LiveAvatarDrawable(Context context, String id, JSONObject rig, File dir, boolean head, boolean listen) throws Exception {
        this.context = context.getApplicationContext(); this.id = id; this.head = head; this.listen = listen;
        name = rig.optString("name", "아바타");
        W = (float) rig.getDouble("w"); H = (float) rig.getDouble("h");
        JSONObject hd = rig.getJSONObject("head");
        hcx = (float) hd.getDouble("cx"); hcy = (float) hd.getDouble("cy"); rx = (float) hd.getDouble("rx"); ry = (float) hd.getDouble("ry");
        neckX = (float) hd.optDouble("neckX", hcx); neckY = (float) hd.optDouble("neckY", hcy + ry);
        JSONObject body = rig.optJSONObject("body");
        bottom = body == null ? H : (float) body.optDouble("bottom", H); bodyCx = body == null ? W / 2 : (float) body.optDouble("cx", W / 2);
        JSONArray e = rig.getJSONArray("eyes");
        for (int i = 0; i < 2; i++) eyes[i] = rect(e.getJSONObject(i));
        mouth = rect(rig.getJSONObject("mouth"));
        int sample = head ? 2 : 1, cell = head ? 64 : 40;
        JSONArray ls = rig.getJSONArray("layers");
        for (int i = 0; i < ls.length(); i++) {
            JSONObject l = ls.getJSONObject(i);
            String lid = l.optString("id");
            Part p = part(dir, l, (float) l.optDouble("depth", 0), lid.startsWith("hair"), sample, cell);
            if (p != null) layers.add(p);
        }
        JSONObject eye = rig.optJSONObject("eye");
        if (eye != null) {
            for (String k : new String[]{"closed", "smile", "whites", "sclera", "iris"}) {
                JSONArray two = eye.optJSONArray(k); if (two == null || two.length() < 2) continue;
                Part a = part(dir, two.getJSONObject(0), 0.3f, false, sample, 24), b = part(dir, two.getJSONObject(1), 0.3f, false, sample, 24);
                if (a != null && b != null) eyeParts.put(k, new Part[]{a, b});
            }
            JSONObject brows = eye.optJSONObject("brows");
            if (brows != null) splitBrows(dir, brows, sample);
        }
        JSONObject mouths = rig.optJSONObject("mouths");
        if (mouths != null) for (java.util.Iterator<String> it = mouths.keys(); it.hasNext(); ) {
            String k = it.next(); Part p = part(dir, mouths.getJSONObject(k), 0.3f, false, sample, 24);
            if (p != null) mouthParts.put(k, p);
        }
        if (!eyeParts.containsKey("sclera") || !eyeParts.containsKey("iris") || !eyeParts.containsKey("whites")) { eyeParts.remove("sclera"); eyeParts.remove("iris"); eyeParts.remove("whites"); }
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
        frameNs = head ? 33_000_000L : 16_000_000L;
        pose = motion.pose(SystemClock.uptimeMillis());
    }
    private static RectF rect(JSONObject b) { return new RectF((float) b.optDouble("l"), (float) b.optDouble("t"), (float) b.optDouble("r"), (float) b.optDouble("b")); }
    private Part part(File dir, JSONObject j, float depth, boolean hair, int sample, int cell) {
        Bitmap b = bitmap(new File(dir, j.optString("file")), sample); if (b == null) return null;
        return new Part(b, (float) j.optDouble("x"), (float) j.optDouble("y"), (float) j.optDouble("w", b.getWidth() * sample), (float) j.optDouble("h", b.getHeight() * sample), depth, hair, cell);
    }
    /** The brows, cut in two at the middle between the eyes so each lifts and tilts by itself. */
    private void splitBrows(File dir, JSONObject j, int sample) {
        Bitmap b = bitmap(new File(dir, j.optString("file")), sample); if (b == null) return;
        float x = (float) j.optDouble("x"), y = (float) j.optDouble("y"), w = (float) j.optDouble("w", b.getWidth() * sample), h = (float) j.optDouble("h", b.getHeight() * sample);
        float mid = (eyes[0].centerX() + eyes[1].centerX()) / 2 - x;
        int cut = Math.max(1, Math.min(b.getWidth() - 1, Math.round(mid * b.getWidth() / w)));
        Bitmap left = Bitmap.createBitmap(b, 0, 0, cut, b.getHeight()), right = Bitmap.createBitmap(b, cut, 0, b.getWidth() - cut, b.getHeight());
        float lw = w * cut / b.getWidth();
        browL = new Part(left, x, y, lw, h, 0.3f, false, 24); browR = new Part(right, x + lw, y, w - lw, h, 0.3f, false, 24);
    }
    private static Bitmap bitmap(File f, int sample) {
        if (!f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inPreferredConfig = Bitmap.Config.ARGB_8888; o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /** The avatar in use, or null (none, or unreadable). IO thread. */
    static LiveAvatarDrawable current(Context c, boolean head, boolean listen) {
        String id = LiveAvatarStore.current(c);
        return id.isEmpty() ? null : load(c, id, head, listen);
    }
    static LiveAvatarDrawable load(Context c, String id, boolean head, boolean listen) {
        try {
            JSONObject rig = LiveAvatarStore.rig(c, id);
            return rig == null ? null : new LiveAvatarDrawable(c, id, rig, LiveAvatarStore.dir(c, id), head, listen);
        } catch (Exception | OutOfMemoryError unreadable) { return null; }
    }

    LiveMotion motion() { return motion; }
    void backdrop(int color) { backdrop = color; back.setColor(color); }
    /** Where a point of the view is, in the stage's -1..1 around the face (for the eyes to follow a finger). */
    float[] toFace(float vx, float vy) {
        Rect b = getBounds(); float[] t = transform(b);
        float x = (vx - t[1]) / t[0], y = (vy - t[2]) / t[0];
        return new float[]{(x - hcx) / (rx * 2.2f), (y - hcy) / (ry * 2.2f)};
    }
    /** Whether a point of the view is on the head (petting) or the body. */
    boolean onHead(float vx, float vy) {
        Rect b = getBounds(); float[] t = transform(b);
        float x = (vx - t[1]) / t[0], y = (vy - t[2]) / t[0];
        float dx = (x - hcx) / (rx * 1.25f), dy = (y - hcy) / (ry * 1.3f);
        return dx * dx + dy * dy <= 1;
    }
    boolean onCharacter(float vx, float vy) {
        Rect b = getBounds(); float[] t = transform(b);
        float x = (vx - t[1]) / t[0], y = (vy - t[2]) / t[0];
        return x >= bodyCx - rx * 2.6f && x <= bodyCx + rx * 2.6f && y >= hcy - ry * 1.6f && y <= bottom;
    }

    // ── 음성조작 and the main chat (LiveAvatarBus) ───────────────────────────────────────
    private final LiveAvatarBus.Listener bus = new LiveAvatarBus.Listener() {
        @Override public void state(String s) { motion.state(s, SystemClock.uptimeMillis()); }
        @Override public void speaking(String words, long ms) { motion.say(words, SystemClock.uptimeMillis(), ms); }
        @Override public void quiet() { motion.quiet(SystemClock.uptimeMillis()); }
        @Override public void line(String line, boolean blocked) { react(line, blocked); }
    };
    /** The face and gesture a line looks like: the words' own guess at once, the decision model's choice when it comes. */
    void react(String line, boolean blocked) {
        long now = SystemClock.uptimeMillis();
        if (blocked) { motion.expression("sad", now, 3000); motion.play("sigh", now); return; }
        String[] guess = LiveMotion.guess(line);
        motion.expression(guess[0], now, 3500); if (!guess[1].isEmpty()) motion.play(guess[1], now);
        LiveAvatarMood.choose(context, line, (face, gesture) -> {
            long at = SystemClock.uptimeMillis();
            if (!face.isEmpty() && !face.equals(guess[0])) motion.expression(face, at, 3500);
            if (!gesture.isEmpty() && !gesture.equals(guess[1])) motion.play(gesture, at);
        });
    }
    /** The main chat's mood (AssistantProfile.working: thinking, happy, sad, idle, sleepy). */
    void mood(String mood) {
        long now = SystemClock.uptimeMillis();
        switch (mood == null ? "" : mood) {
            case "thinking" -> motion.state("thinking", now);
            case "happy" -> motion.state("happy", now);
            case "sad" -> motion.state("sad", now);
            case "sleepy" -> { motion.state("idle", now); motion.expression("sleepy", now, 0); }
            case "surprised", "wink", "love", "angry" -> motion.expression(mood, now, 3000);
            default -> { motion.state("idle", now); if ("sleepy".equals(motion.expression())) motion.expression("neutral", now, 0); }
        }
    }

    @Override public void start() {
        if (running) return;
        running = true; lastFrame = 0;
        if (listen) { LiveAvatarBus.listen(bus); motion.state(LiveAvatarBus.lastState, SystemClock.uptimeMillis()); }
        Choreographer.getInstance().postFrameCallback(this);
        invalidateSelf();
    }
    @Override public void stop() {
        if (!running) return;
        running = false;
        if (listen) LiveAvatarBus.unlisten(bus);
        Choreographer.getInstance().removeFrameCallback(this);
    }
    @Override public boolean isRunning() { return running; }
    @Override public void doFrame(long now) {
        if (!running) return;
        if (now - lastFrame >= frameNs) { lastFrame = now; pose = motion.pose(SystemClock.uptimeMillis()); invalidateSelf(); }
        Choreographer.getInstance().postFrameCallback(this);
    }
    /** Frees the pictures (the drawable is not drawn again). */
    void recycle() {
        stop();
        for (Part p : layers) p.bitmap.recycle();
        for (Part[] two : eyeParts.values()) for (Part p : two) p.bitmap.recycle();
        for (Part p : mouthParts.values()) p.bitmap.recycle();
        if (browL != null) { browL.bitmap.recycle(); browR.bitmap.recycle(); }
        layers.clear(); eyeParts.clear(); mouthParts.clear(); browL = browR = null;
    }

    // ── drawing ────────────────────────────────────────────────────────────────────
    /** {scale, left, top}: rig px to view px. The whole character fits the bounds; head: the face fills a round tile. */
    private float[] transform(Rect b) {
        if (head) {
            float side = Math.max(rx, ry) * 2.9f, s = Math.min(b.width(), b.height()) / side;
            return new float[]{s, b.exactCenterX() - hcx * s, b.exactCenterY() - (hcy + ry * 0.12f) * s};
        }
        float top = Math.max(0, hcy - ry * 1.9f), tall = H - top;
        float s = Math.min(b.width() / W, b.height() / tall);
        return new float[]{s, b.exactCenterX() - W * s / 2, b.top + (b.height() - tall * s) - top * s};
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds(); if (b.isEmpty() || layers.isEmpty()) return;
        LiveMotion.Pose p = pose;
        int saved = canvas.save();
        if (head) {
            float r = Math.min(b.width(), b.height()) / 2f;
            if (backdrop != 0) canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, back);
            shape.reset(); shape.addCircle(b.exactCenterX(), b.exactCenterY(), r, Path.Direction.CW); canvas.clipPath(shape);
        }
        float[] t = transform(b);
        canvas.translate(t[1], t[2]); canvas.scale(t[0], t[0]);
        Part hairFront = null;
        for (Part l : layers) {
            if (l.hair && l.depth > 0) { hairFront = l; continue; }
            mesh(canvas, l, null, 255);
        }
        features(canvas, p);
        if (hairFront != null) mesh(canvas, hairFront, null, 255);
        marks(canvas, p, t[0]);
        canvas.restoreToCount(saved);
    }

    private void features(Canvas canvas, LiveMotion.Pose p) {
        // the whites and the moving irises (only when all three were made)
        Part[] whites = eyeParts.get("whites"), sclera = eyeParts.get("sclera"), iris = eyeParts.get("iris");
        if (whites != null) for (int e = 0; e < 2; e++) {
            mesh(canvas, whites[e], null, 255);
            RectF eye = eyes[e];
            float shrink = 1 - 0.12f * p.eyeWide;
            pre.reset();
            pre.postScale(shrink, shrink, eye.centerX(), eye.centerY());
            pre.postTranslate(p.gazeX * eye.width() * 0.22f, p.gazeY * eye.height() * 0.22f);
            RectF area = new RectF(sclera[e].x, sclera[e].y, sclera[e].x + sclera[e].w, sclera[e].y + sclera[e].h);
            area.inset(-eye.width() * 0.4f, -eye.height() * 0.6f);
            int layer = canvas.saveLayer(area, null);
            mesh(canvas, iris[e], pre, 255);
            meshWith(canvas, sclera[e], null, mask);
            canvas.restoreToCount(layer);
        }
        // lids: closed, smiling (per eye: a wink closes one)
        Part[] closed = eyeParts.get("closed"), smile = eyeParts.get("smile");
        for (int e = 0; e < 2; e++) {
            float open = e == 0 ? p.eyeOpenL : p.eyeOpenR;
            float smiling = p.eyeSmile;
            float shut = smooth(0.08f, 0.85f, 1 - Math.min(1, open));
            if (smile != null && smiling > 0.02f) mesh(canvas, smile[e], null, Math.round(255 * Math.min(1, smiling)));
            if (closed != null) {
                float a = smile != null ? shut * (1 - Math.min(1, smiling)) : Math.max(shut, smiling);
                if (a > 0.02f) mesh(canvas, closed[e], null, Math.round(255 * Math.min(1, a)));
            }
        }
        // brows
        if (browL != null) {
            float dy = -p.browY * (eyes[0].height() + eyes[1].height()) * 0.25f;
            for (int side = 0; side < 2; side++) {
                Part br = side == 0 ? browL : browR;
                pre.reset(); pre.postRotate((side == 0 ? -1 : 1) * p.browTilt * 9, br.x + br.w / 2, br.y + br.h / 2); pre.postTranslate(0, dy);
                mesh(canvas, br, pre, 255);
            }
        }
        // the mouth: each shape's patch by its weight (a missing shape borrows the nearest made)
        float[] weight = new float[LiveMotion.MOUTHS.size()];
        for (int i = 1; i < weight.length; i++) {
            float w = p.mouth[i]; if (w <= 0.01f) continue;
            String m = LiveMotion.MOUTHS.get(i), use = has(m) ? m : fallback(m);
            if (use == null) continue;
            weight[LiveMotion.MOUTHS.indexOf(use)] += w;
        }
        for (int i = 1; i < weight.length; i++) if (weight[i] > 0.01f) mesh(canvas, mouthParts.get(LiveMotion.MOUTHS.get(i)), null, Math.round(255 * Math.min(1, weight[i] * 1.35f)));
        // cheeks
        if (p.blush > 0.02f) for (int e = 0; e < 2; e++) {
            RectF eye = eyes[e];
            float cx = eye.centerX() + (e == 0 ? -1 : 1) * eye.width() * 0.12f, cy = eye.bottom + eye.height() * 0.75f, r = Math.max(4, eye.width() * 0.5f);
            deform(cx, cy, 0.3f, false, point);
            blush.setShader(new RadialGradient(point[0], point[1], r, new int[]{0x99FF6F86, 0x00FF6F86}, null, Shader.TileMode.CLAMP));
            blush.setAlpha(Math.round(255 * Math.min(1, p.blush) * 0.8f));
            canvas.save(); canvas.scale(1, 0.62f, point[0], point[1]); canvas.drawCircle(point[0], point[1], r, blush); canvas.restore();
        }
    }
    private boolean has(String m) { return mouthParts.containsKey(m); }
    private String fallback(String m) {
        String[] order = switch (m) { case "i" -> new String[]{"e", "a"}; case "u" -> new String[]{"o", "a"}; case "e" -> new String[]{"a", "i"}; case "o" -> new String[]{"a", "u"}; case "a" -> new String[]{"o", "e"}; default -> new String[]{}; };
        for (String o : order) if (has(o)) return o;
        return null;
    }

    /** The little marks beside the head, in rig px (line widths kept readable when small). */
    private void marks(Canvas canvas, LiveMotion.Pose p, float scale) {
        float t = (float) (SystemClock.uptimeMillis() / 1000.0);
        deform(hcx, hcy - ry * 0.95f, 0.4f, false, point);
        float topX = point[0], topY = point[1], unit = Math.max(rx, ry) * 0.14f;
        if (p.hearts > 0.03f) for (int i = 0; i < 3; i++) {
            float phase = (t * 0.6f + i / 3f) % 1f;
            float x = topX + (i - 1) * rx * 0.75f + (float) Math.sin((t + i) * 2.2f) * unit * 0.6f, y = topY - phase * ry * 0.9f;
            mark.setColor(0xFFFF5C8A); mark.setAlpha(Math.round(255 * p.hearts * (1 - phase)));
            heart(canvas, x, y, unit * (0.8f + 0.3f * i % 2));
        }
        if (p.sweat > 0.03f) {
            float x = hcx + rx * 0.95f, y = hcy - ry * 0.45f + (t * 18 % 1) * 0;
            deform(x, y, 0.4f, false, point);
            mark.setColor(0xFF7CC8FF); mark.setAlpha(Math.round(220 * p.sweat));
            shape.reset(); float s = unit * 1.1f;
            shape.moveTo(point[0], point[1] - s); shape.quadTo(point[0] + s * 0.75f, point[1] + s * 0.1f, point[0], point[1] + s * 0.55f); shape.quadTo(point[0] - s * 0.75f, point[1] + s * 0.1f, point[0], point[1] - s);
            canvas.drawPath(shape, mark);
        }
        if (p.dizzy > 0.03f) for (int i = 0; i < 3; i++) {
            double a = t * 3.2 + i * Math.PI * 2 / 3;
            float x = topX + (float) Math.cos(a) * rx * 0.8f, y = topY + ry * 0.05f + (float) Math.sin(a) * ry * 0.18f;
            mark.setColor(0xFFFFD24A); mark.setAlpha(Math.round(255 * p.dizzy));
            star(canvas, x, y, unit * 0.75f, 5, 0.45f, (float) a);
        }
        if (p.sparkle > 0.03f) for (int i = 0; i < 3; i++) {
            float tw = (float) (0.5 + 0.5 * Math.sin(t * 4 + i * 2.1));
            float x = hcx + (i == 1 ? -1.25f : 1.2f) * rx + (i == 2 ? rx * 0.2f : 0), y = hcy - ry * (i == 2 ? 0.9f : 0.3f + 0.25f * i);
            deform(x, y, 0.4f, false, point);
            mark.setColor(0xFFFFF1A8); mark.setAlpha(Math.round(255 * p.sparkle * tw));
            star(canvas, point[0], point[1], unit * (0.55f + 0.35f * tw), 4, 0.32f, 0);
        }
        if (p.question > 0.03f) {
            mark.setColor(0xFF8F7CFF); mark.setAlpha(Math.round(255 * p.question)); mark.setTextSize(ry * 0.5f); mark.setFakeBoldText(true);
            canvas.drawText("?", topX + rx * 0.85f, topY + ry * 0.1f + (float) Math.sin(t * 3) * unit * 0.3f, mark);
        }
        if (p.dots > 0.03f) for (int i = 0; i < 3; i++) {
            float lift = (float) Math.max(0, Math.sin(t * 5 - i * 0.9));
            mark.setColor(0xFFB7AEFF); mark.setAlpha(Math.round(255 * p.dots * (0.55f + 0.45f * lift)));
            canvas.drawCircle(topX + rx * (0.55f + i * 0.3f), topY - ry * (0.05f + i * 0.14f) - lift * unit * 0.4f, unit * (0.32f + i * 0.08f), mark);
        }
    }
    private void heart(Canvas c, float x, float y, float s) {
        shape.reset();
        shape.moveTo(x, y + s * 0.9f);
        shape.cubicTo(x - s * 1.4f, y - s * 0.1f, x - s * 0.7f, y - s * 1.2f, x, y - s * 0.45f);
        shape.cubicTo(x + s * 0.7f, y - s * 1.2f, x + s * 1.4f, y - s * 0.1f, x, y + s * 0.9f);
        c.drawPath(shape, mark);
    }
    private void star(Canvas c, float x, float y, float r, int points, float inner, float turn) {
        shape.reset();
        for (int i = 0; i < points * 2; i++) {
            double a = turn - Math.PI / 2 + i * Math.PI / points; float rr = i % 2 == 0 ? r : r * inner;
            float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
            if (i == 0) shape.moveTo(px, py); else shape.lineTo(px, py);
        }
        shape.close(); c.drawPath(shape, mark);
    }

    private void mesh(Canvas canvas, Part part, Matrix before, int alpha) {
        if (part == null || alpha <= 0) return;
        paint.setAlpha(alpha);
        meshWith(canvas, part, before, paint);
    }
    private void meshWith(Canvas canvas, Part part, Matrix before, Paint with) {
        float[] src = part.rig, dst = part.verts;
        if (before != null) before.mapPoints(dst, src); else System.arraycopy(src, 0, dst, 0, src.length);
        for (int i = 0; i < dst.length; i += 2) { deform(dst[i], dst[i + 1], part.depth, part.hair, point); dst[i] = point[0]; dst[i + 1] = point[1]; }
        canvas.drawBitmapMesh(part.bitmap, part.cols, part.rows, dst, 0, null, 0, with);
    }

    /**
     * Where a rig point goes in this frame's pose: the body breathes and sways about its bottom, the head turns and nods with
     * parallax by depth (the middle of the face more than its edge) and tilts about the neck, the hair swings after it, all
     * lifted by a hop.
     */
    private void deform(float x, float y, float depth, boolean hair, float[] out) {
        LiveMotion.Pose p = pose;
        float span = Math.max(1, bottom - neckY);
        float bodyT = Math.max(0, Math.min(1, (bottom - y) / span));
        // body: breath lifts the chest, sway turns about the bottom
        float bx = x, by = y - p.breath * 0.018f * ry * bodyT;
        float bz = (float) Math.toRadians(p.bodyZ * bodyT);
        float cos = (float) Math.cos(bz), sin = (float) Math.sin(bz);
        float ox = bx - bodyCx, oy = by - bottom;
        bx = bodyCx + ox * cos - oy * sin + p.bodyX * rx * bodyT; by = bottom + ox * sin + oy * cos;
        // head
        float hw = smooth(neckY + ry * 0.38f, neckY - ry * 0.12f, y);
        float fx = bx, fy = by;
        if (hw > 0) {
            float u = (x - hcx) / rx, v = (y - hcy) / ry;
            float cu = (float) Math.cos(Math.max(-1.3f, Math.min(1.3f, u)) * 1.15f), cv = (float) Math.cos(Math.max(-1.3f, Math.min(1.3f, v)) * 1.15f);
            float par = depth + 0.4f;
            float hx = x + p.angleX * rx * 0.2f * par * Math.max(0.12f, cu) + p.angleX * rx * 0.05f * u * Math.abs(u) * (depth < 0 ? -1 : 1) * 0;
            float hy = y + p.angleY * ry * 0.15f * par * Math.max(0.12f, cv);
            // squash (jelly, hop landing) about the neck
            hx = hcx + (hx - hcx) * p.squash; hy = neckY + (hy - neckY) * (2 - p.squash);
            // tilt about the neck, then ride on the body's sway at the neck
            float az = (float) Math.toRadians(p.angleZ + p.bodyZ);
            float c2 = (float) Math.cos(az), s2 = (float) Math.sin(az);
            float qx = hx - neckX, qy = hy - neckY;
            hx = neckX + qx * c2 - qy * s2; hy = neckY + qx * s2 + qy * c2;
            // the neck's own body move (sway about the bottom at full weight)
            float nx = neckX - bodyCx, ny = neckY - p.breath * 0.018f * ry - bottom;
            float bz1 = (float) Math.toRadians(p.bodyZ), c1 = (float) Math.cos(bz1), s1 = (float) Math.sin(bz1);
            float neckMovedX = bodyCx + nx * c1 - ny * s1 + p.bodyX * rx - neckX, neckMovedY = bottom + nx * s1 + ny * c1 - neckY;
            hx += neckMovedX; hy += neckMovedY;
            fx = bx + (hx - bx) * hw; fy = by + (hy - by) * hw;
        }
        if (hair) {
            float k = Math.max(0, Math.min(1, (y - (hcy - ry * 0.3f)) / (ry * 2.4f)));
            fx += (depth < 0 ? p.hairBack : p.hairSwing) * rx * 0.22f * k * k;
        }
        out[0] = fx; out[1] = fy + p.bodyY * ry * 2;
    }
    private static float smooth(float e0, float e1, float x) { float t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0))); return t * t * (3 - 2 * t); }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return -1; }
    @Override public int getIntrinsicHeight() { return -1; }
}
