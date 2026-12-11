package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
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
import dev.jun.gyeot.core.LiveRig;

import org.json.JSONObject;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Plays a Live2D-style avatar made by 아바타 만들기 (rig.json v2, core/LiveRig, and a PNG per part, cut by core/LiveCut): every part is
 * a mesh that LiveRig bends each frame by the pose (core/LiveMotion): the head turns on a cylinder with parallax by depth (back hair,
 * body, eyes, brows, mouth, front hair), nods, tilts about the neck, the body sways and breathes, the hair swings on springs; the eyes
 * blink (the open eye squashes, then the shut picture), smile (^^), the irises look about clipped by the whites, the brows lift and
 * tilt, the mouth takes each vowel's own picture, cheeks blush; small marks (hearts, a sweat drop, dizzy stars, sparkles, a question
 * mark, thinking dots) appear beside the head. No radial rays (준 does not like them). head: drawn as a round face for a small place
 * (the main chat's header). listen: follows LiveAvatarBus (음성조작's stages and voice, the main chat's reading aloud) while it runs.
 * An avatar made before (rig v1) loads as null; old() tells it, and LiveAvatarActivity offers to cut it again.
 */
final class LiveAvatarDrawable extends Drawable implements Animatable, Choreographer.FrameCallback {
    private final Context context;
    final String id, name;
    private final boolean head, listen;
    private final LiveRig rig;
    private final float W, H, hcx, hcy, rx, ry, bottom, bodyCx;
    private final Map<LiveRig.Part, Bitmap> bitmaps = new HashMap<>();
    private final LiveMotion motion = new LiveMotion();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), mask = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
        fill = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), back = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] point = new float[2];
    private final Path shape = new Path();
    private final RectF area = new RectF();
    private boolean running;
    private long lastFrame;
    private final long frameNs;
    private LiveMotion.Pose pose;
    private int backdrop;

    private LiveAvatarDrawable(Context context, String id, JSONObject json, File dir, boolean head, boolean listen) throws Exception {
        this.context = context.getApplicationContext(); this.id = id; this.head = head; this.listen = listen;
        name = json.optString("name", "아바타");
        rig = LiveRig.read(json);
        W = rig.W; H = rig.H; hcx = rig.hcx; hcy = rig.hcy; rx = rig.rx; ry = rig.ry; bottom = rig.bottom; bodyCx = rig.bodyCx;
        int sample = head ? 2 : 1;
        if (head) rig.cells(36);
        for (LiveRig.Part p : rig.parts) {
            Bitmap b = bitmap(new File(dir, p.file), sample);
            if (b != null) bitmaps.put(p, b);
        }
        if (bitmaps.isEmpty()) throw new IllegalStateException("no pictures");
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
        frameNs = head ? 33_000_000L : 16_000_000L;
        pose = motion.pose(SystemClock.uptimeMillis());
    }
    private static Bitmap bitmap(File f, int sample) {
        if (!f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inPreferredConfig = Bitmap.Config.ARGB_8888; o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }
    /** Whether the avatar was made before the parts were cut one by one (it plays only once cut again). */
    static boolean old(Context c, String id) {
        JSONObject rig = LiveAvatarStore.rig(c, id);
        return rig != null && rig.optInt("version", 1) < LiveRig.VERSION;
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
        for (Bitmap b : bitmaps.values()) b.recycle();
        bitmaps.clear();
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
        Rect b = getBounds(); if (b.isEmpty() || bitmaps.isEmpty()) return;
        LiveMotion.Pose p = pose;
        int saved = canvas.save();
        if (head) {
            float r = Math.min(b.width(), b.height()) / 2f;
            if (backdrop != 0) canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, back);
            shape.reset(); shape.addCircle(b.exactCenterX(), b.exactCenterY(), r, Path.Direction.CW); canvas.clipPath(shape);
        }
        float[] t = transform(b);
        canvas.translate(t[1], t[2]); canvas.scale(t[0], t[0]);
        for (LiveRig.Draw d : rig.frame(p, SystemClock.uptimeMillis())) {
            if (d.shape != null) { shape(canvas, d.shape); continue; }
            Bitmap bm = bitmaps.get(d.part); if (bm == null) continue;
            int alpha = Math.round(255 * Math.max(0, Math.min(1, d.alpha))); if (alpha <= 0) continue;
            if (d.clip == null) { paint.setAlpha(alpha); canvas.drawBitmapMesh(bm, d.part.cols, d.part.rows, d.verts, 0, null, 0, paint); continue; }
            // the iris, cut to the white of its eye: drawn in a layer, then the white's own shape keeps only what is inside it
            Bitmap clip = bitmaps.get(d.clip); if (clip == null) continue;
            bounds(d.clipVerts, area); area.inset(-2, -2);
            int layer = canvas.saveLayer(area, null);
            paint.setAlpha(alpha); canvas.drawBitmapMesh(bm, d.part.cols, d.part.rows, d.verts, 0, null, 0, paint);
            canvas.drawBitmapMesh(clip, d.clip.cols, d.clip.rows, d.clipVerts, 0, null, 0, mask);
            canvas.restoreToCount(layer);
        }
        marks(canvas, p, t[0]);
        canvas.restoreToCount(saved);
    }
    private static void bounds(float[] v, RectF out) {
        float l = Float.MAX_VALUE, tp = Float.MAX_VALUE, r = -Float.MAX_VALUE, bt = -Float.MAX_VALUE;
        for (int i = 0; i < v.length; i += 2) { l = Math.min(l, v[i]); r = Math.max(r, v[i]); tp = Math.min(tp, v[i + 1]); bt = Math.max(bt, v[i + 1]); }
        out.set(l, tp, r, bt);
    }
    /** A drawn shape: a cheek's soft oval, a drawn lid line or spiral, a drawn mouth. */
    private void shape(Canvas canvas, LiveRig.Shape s) {
        switch (s.type) {
            case LiveRig.Shape.ELLIPSE -> {
                fill.setShader(null); fill.setColor(s.color);
                if (s.soft) {
                    float r = Math.max(1, s.rx);
                    fill.setShader(new RadialGradient(s.cx, s.cy, r, new int[]{s.color, s.color & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                    canvas.save(); canvas.scale(1, Math.max(0.05f, s.ry / r), s.cx, s.cy); canvas.drawCircle(s.cx, s.cy, r, fill); canvas.restore();
                    fill.setShader(null);
                } else { area.set(s.cx - s.rx, s.cy - s.ry, s.cx + s.rx, s.cy + s.ry); canvas.drawOval(area, fill); }
            }
            case LiveRig.Shape.STROKE, LiveRig.Shape.FILL -> {
                if (s.points == null || s.points.length < 4) return;
                shape.reset(); shape.moveTo(s.points[0], s.points[1]);
                for (int i = 2; i < s.points.length; i += 2) shape.lineTo(s.points[i], s.points[i + 1]);
                if (s.type == LiveRig.Shape.FILL) {
                    // a soft fill (the shadow under the chin) is blurred at its edge; a hard one (a sparkle in the eye) is not
                    shape.close(); fill.setColor(s.color);
                    if (s.soft) fill.setMaskFilter(new BlurMaskFilter(Math.max(2, Math.max(rx, ry) * 0.05f), BlurMaskFilter.Blur.NORMAL));
                    canvas.drawPath(shape, fill); fill.setMaskFilter(null);
                }
                else { stroke.setColor(s.color); stroke.setStrokeWidth(s.width); canvas.drawPath(shape, stroke); }
            }
            default -> { }
        }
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

    /** Where a point by the head goes in this frame's pose (the marks ride along with the head). */
    private void deform(float x, float y, float depth, boolean hair, float[] out) { rig.point(x, y, depth, hair ? 2 : 1, pose, out, 0); }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return -1; }
    @Override public int getIntrinsicHeight() { return -1; }
}
