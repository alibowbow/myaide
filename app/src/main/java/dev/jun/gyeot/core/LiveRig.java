package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The avatar's rig, second form (준, 2026-12-11, after 0.4.872: "표정도 하나도 못 짓고 레이어는 엉망이고", "모션도 거의 없고 입으로
 * 말도 못하고", measured against the repository 준 gave, Misakago/langcore-live2d-studio; its method only, none of its code or art):
 * the character in parts (back hair, the body and head without hair or features, each eye open / shut / smiling, the eye's
 * whites and its iris kept inside them, each brow, the mouth in every shape, the front hair), each drawn as a mesh bent every
 * frame. The head turns on a cylinder with parallax by depth and rolls about the neck; the body breathes and sways about its
 * hips; the hair hangs on springs that lag the head; the eyes blink, smile and look about; the brows lift and tilt; the mouth
 * changes shape with the voice's syllables; the cheeks blush. Pure Java: the app (LiveAvatarDrawable, Canvas.drawBitmapMesh)
 * and tools/LiveAvatarFrames (a software renderer that writes frames to look at) draw the same list from frame().
 */
public final class LiveRig {
    public static final int VERSION = 2;
    // the parts' roles, in drawing order
    public static final String HAIR_BACK = "hair_back", BODY = "body", EYE = "eye", EYE_WHITE = "eye_white", SCLERA = "sclera", IRIS = "iris",
        EYE_CLOSED = "eye_closed", EYE_SMILE = "eye_smile", BROW = "brow", MOUTH = "mouth", HAIR_FRONT = "hair_front";

    /** One picture of the rig, at x,y (rig px) w×h, its mesh's rest points. image: the renderer's own picture of it. */
    public static final class Part {
        public final String role, shape, file; public final int side; public final float x, y, w, h;
        public int cols, rows; public float[] rest;
        public Object image;
        public Part(String role, int side, String shape, String file, float x, float y, float w, float h) {
            this.role = role; this.side = side; this.shape = shape == null ? "" : shape; this.file = file; this.x = x; this.y = y; this.w = w; this.h = h;
            mesh(28);
        }
        /** The mesh: about one cell per cell px (bigger cells for a small view), 1..40 each way. */
        public void mesh(float cell) {
            cols = Math.max(1, Math.min(40, Math.round(w / cell))); rows = Math.max(1, Math.min(40, Math.round(h / cell)));
            rest = new float[(cols + 1) * (rows + 1) * 2];
            int k = 0;
            for (int r = 0; r <= rows; r++) for (int c = 0; c <= cols; c++) { rest[k++] = x + w * c / cols; rest[k++] = y + h * r / rows; }
        }
        String key() { return key(role, side, shape); }
        static String key(String role, int side, String shape) { return role + "|" + side + "|" + (shape == null ? "" : shape); }
    }

    /** A drawn shape (blush, a hand-drawn stand-in for a missing eye or mouth picture), in frame px. */
    public static final class Shape {
        public static final int ELLIPSE = 0, STROKE = 1, FILL = 2;
        public int type, color; public float width, cx, cy, rx, ry; public boolean soft; public float[] points;
    }

    /** One thing to draw this frame: a part's mesh (verts, alpha, clipped to clip's mesh when set) or a shape. */
    public static final class Draw {
        public Part part, clip; public float alpha = 1; public float[] verts, clipVerts; public Shape shape;
    }

    public final float W, H, hcx, hcy, rx, ry, top, chin, neckX, neckY, bodyCx, bottom;
    /** The eyes (picture's left first) and the mouth as {left, top, right, bottom}. */
    public final float[][] eyes; public final float[] mouth;
    /** The eye lines' color and the lips' color (the hand-drawn stand-ins use them). */
    public final int ink, lip;
    public final List<Part> parts = new ArrayList<>();
    private final Map<String, Part> byKey = new HashMap<>();
    private final List<Draw> draws = new ArrayList<>();
    private int used;

    public LiveRig(float w, float h, float hcx, float hcy, float rx, float ry, float top, float chin, float neckX, float neckY, float bodyCx, float bottom,
                   float[][] eyes, float[] mouth, int ink, int lip, List<Part> parts) {
        W = w; H = h; this.hcx = hcx; this.hcy = hcy; this.rx = rx; this.ry = ry; this.top = top; this.chin = chin; this.neckX = neckX; this.neckY = neckY;
        this.bodyCx = bodyCx; this.bottom = bottom; this.eyes = eyes; this.mouth = mouth; this.ink = ink; this.lip = lip;
        for (Part p : parts) add(p);
    }
    public void add(Part p) { parts.add(p); byKey.put(p.key(), p); }
    public Part part(String role, int side, String shape) { return byKey.get(Part.key(role, side, shape)); }
    /** Bigger mesh cells for a small view (the main chat's round face). */
    public void cells(float cell) { for (Part p : parts) p.mesh(cell); }

    // ── reading and writing rig.json ─────────────────────────────────────────────────
    public static LiveRig read(JSONObject j) throws org.json.JSONException {
        if (j.optInt("version", 1) < VERSION) throw new IllegalArgumentException("old rig");
        JSONObject hd = j.getJSONObject("head"), body = j.getJSONObject("body");
        JSONArray e = j.getJSONArray("eyes");
        float[][] eyes = {box(e.getJSONObject(0)), box(e.getJSONObject(1))};
        List<Part> parts = new ArrayList<>();
        JSONArray ps = j.getJSONArray("parts");
        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.getJSONObject(i);
            parts.add(new Part(p.getString("role"), p.optInt("side", -1), p.optString("shape"), p.getString("file"),
                (float) p.getDouble("x"), (float) p.getDouble("y"), (float) p.getDouble("w"), (float) p.getDouble("h")));
        }
        return new LiveRig((float) j.getDouble("w"), (float) j.getDouble("h"), f(hd, "cx"), f(hd, "cy"), f(hd, "rx"), f(hd, "ry"), f(hd, "top"), f(hd, "chin"),
            f(hd, "neckX"), f(hd, "neckY"), f(body, "cx"), f(body, "bottom"), eyes, box(j.getJSONObject("mouth")),
            (int) j.optLong("ink", 0xFF3A2A30L), (int) j.optLong("lip", 0xFFC45C6AL), parts);
    }
    public JSONObject json() throws org.json.JSONException {
        JSONArray ps = new JSONArray();
        for (Part p : parts) ps.put(new JSONObject().put("role", p.role).put("side", p.side).put("shape", p.shape).put("file", p.file).put("x", p.x).put("y", p.y).put("w", p.w).put("h", p.h));
        return new JSONObject().put("version", VERSION).put("w", W).put("h", H)
            .put("head", new JSONObject().put("cx", hcx).put("cy", hcy).put("rx", rx).put("ry", ry).put("top", top).put("chin", chin).put("neckX", neckX).put("neckY", neckY))
            .put("body", new JSONObject().put("cx", bodyCx).put("bottom", bottom))
            .put("eyes", new JSONArray().put(boxJson(eyes[0])).put(boxJson(eyes[1]))).put("mouth", boxJson(mouth))
            .put("ink", ink & 0xFFFFFFFFL).put("lip", lip & 0xFFFFFFFFL).put("parts", ps);
    }
    private static float f(JSONObject o, String k) throws org.json.JSONException { return (float) o.getDouble(k); }
    private static float[] box(JSONObject b) throws org.json.JSONException { return new float[]{f(b, "l"), f(b, "t"), f(b, "r"), f(b, "b")}; }
    private static JSONObject boxJson(float[] b) throws org.json.JSONException { return new JSONObject().put("l", b[0]).put("t", b[1]).put("r", b[2]).put("b", b[3]); }

    // ── the hair's springs ───────────────────────────────────────────────────────────
    /** A damped spring that follows where the head carries the hair's root; the hair hangs back by how far it lags. */
    static final class Spring {
        final float k, c; float x, v, y, vy; boolean primed;
        Spring(float k, float c) { this.k = k; this.c = c; }
        void step(float tx, float ty, float dt) {
            if (!primed) { x = tx; y = ty; primed = true; return; }
            float a = k * (tx - x) - c * v; v += a * dt; x += v * dt;
            float ay = k * 0.8f * (ty - y) - c * vy; vy += ay * dt; y += vy * dt;
        }
    }
    private final Spring front = new Spring(110, 5.5f), side = new Spring(55, 3.2f), back = new Spring(32, 2.4f);
    private float frontX, frontY, sideX, sideY, backX, backY, breeze;
    private double lastMs = -1;

    private void physics(LiveMotion.Pose p, double nowMs) {
        double dt = lastMs < 0 ? 16 : Math.max(0, Math.min(120, nowMs - lastMs)); lastMs = nowMs;
        // where the head carries the hair (rig px): its turn, roll and the body's moves
        float roll = (float) Math.toRadians(p.angleZ + p.bodyZ);
        float hx = p.angleX * rx * 0.35f + p.bodyX * rx + roll * ry * 1.5f, hy = p.bodyY * ry * 2 + p.angleY * ry * 0.15f;
        int n = Math.max(1, (int) Math.ceil(dt / 8));
        for (int i = 0; i < n; i++) { float s = (float) (dt / n / 1000.0); front.step(hx, hy, s); side.step(hx, hy, s); back.step(hx, hy, s); }
        float lim = rx * 0.45f;
        frontX = clamp((front.x - hx) * 1.6f, -lim, lim); frontY = clamp((front.y - hy) * 1.2f, -lim, lim);
        sideX = clamp((side.x - hx) * 1.9f, -lim, lim); sideY = clamp((side.y - hy) * 1.3f, -lim, lim);
        backX = clamp((back.x - hx) * 2.1f, -lim, lim); backY = clamp((back.y - hy) * 1.4f, -lim, lim);
        breeze = (float) (Math.sin(nowMs / 1000.0 * 1.3) * 0.6 + Math.sin(nowMs / 1000.0 * 0.47 + 1.1) * 0.4);
    }

    // ── the frame ────────────────────────────────────────────────────────────────────
    /** What to draw for this pose, in order (the list and its arrays are reused: draw it before asking again). */
    public List<Draw> frame(LiveMotion.Pose p, double nowMs) {
        physics(p, nowMs);
        used = 0;
        for (Part q : parts) if (HAIR_BACK.equals(q.role)) mesh(q, p, 1, null);
        for (Part q : parts) if (BODY.equals(q.role)) mesh(q, p, 1, null);
        for (int e = 0; e < 2; e++) eye(e, p);
        for (int e = 0; e < 2; e++) { Part b = part(BROW, e, ""); if (b != null) mesh(b, p, 1, null); }
        mouth(p);
        blush(p);
        for (Part q : parts) if (HAIR_FRONT.equals(q.role)) mesh(q, p, 1, null);
        return draws.subList(0, used);
    }

    private Draw next() {
        if (used == draws.size()) draws.add(new Draw());
        Draw d = draws.get(used++); d.part = null; d.clip = null; d.shape = null; d.alpha = 1;
        return d;
    }
    private void mesh(Part q, LiveMotion.Pose p, float alpha, Part clip) {
        if (alpha <= 0.01f) return;
        Draw d = next(); d.part = q; d.alpha = Math.min(1, alpha);
        if (d.verts == null || d.verts.length != q.rest.length) d.verts = new float[q.rest.length];
        warpPart(q, p, d.verts, false);
        if (clip != null) {
            d.clip = clip;
            if (d.clipVerts == null || d.clipVerts.length != clip.rest.length) d.clipVerts = new float[clip.rest.length];
            warpPart(clip, p, d.clipVerts, true);
        }
    }

    /** Each eye: open (or its whites with the iris inside), shut, smiling, by how open and how happy it is. */
    private void eye(int e, LiveMotion.Pose p) {
        float open = e == 0 ? p.eyeOpenL : p.eyeOpenR;
        Part openPart = part(EYE, e, ""), white = part(EYE_WHITE, e, ""), sclera = part(SCLERA, e, ""), iris = part(IRIS, e, "");
        Part closed = part(EYE_CLOSED, e, ""), smile = part(EYE_SMILE, e, "");
        // the open eye squashes as it shuts (warpPart) and gives way to the shut picture only near the end, quickly, so the two
        // pictures are never seen half and half (a ghost of both)
        float shut = smooth(0.3f, 0.16f, open);
        float smiling = smooth(0.42f, 0.56f, p.eyeSmile) * (1 - shut);
        float dizzy = Math.min(1, p.dizzy);
        float openW = (1 - shut) * (1 - smiling) * (1 - dizzy);
        boolean trio = white != null && sclera != null && iris != null;
        if (trio) { mesh(white, p, openW, null); mesh(iris, p, openW, sclera); }
        else if (openPart != null) mesh(openPart, p, openW, null);
        if (closed != null) mesh(closed, p, shut * (1 - dizzy), null); else if (shut > 0.01f) lid(e, p, shut * (1 - dizzy), false);
        if (smile != null) mesh(smile, p, smiling * (1 - dizzy), null); else if (smiling > 0.01f) lid(e, p, smiling * (1 - dizzy), true);
        if (dizzy > 0.01f) swirl(e, p, dizzy);
    }
    /** A drawn eyelid line, when no picture of it was made: shut (a soft arc down) or smiling (an arc up, ^). */
    private void lid(int e, LiveMotion.Pose p, float alpha, boolean smiling) {
        float[] b = eyes[e]; float w = b[2] - b[0], h = b[3] - b[1], cy = b[1] + h * (smiling ? 0.62f : 0.6f);
        int n = 9; float[] pts = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float t = i / (n - 1f), x = b[0] + w * (0.08f + 0.84f * t), arc = (float) Math.sin(Math.PI * t);
            float y = cy + (smiling ? -arc * h * 0.32f : arc * h * 0.16f);
            point(x, y, 0.55f, 1, p, pts, i * 2);
        }
        Shape s = shape(Shape.STROKE, withAlpha(ink, alpha)); s.width = Math.max(2, h * 0.12f); s.points = pts;
    }
    /** Dizzy eyes: a spiral over each eye. */
    private void swirl(int e, LiveMotion.Pose p, float alpha) {
        float[] b = eyes[e]; float cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2, r = Math.min(b[2] - b[0], b[3] - b[1]) * 0.48f;
        // cover the eye with skin-colored nothing is not possible here: the open eye fades out (openW), the spiral is drawn on the skin
        int n = 40; float[] pts = new float[n * 2];
        for (int i = 0; i < n; i++) {
            double a = i * 0.42 + (e == 0 ? 0 : Math.PI); float rr = r * (0.15f + 0.85f * i / (n - 1f));
            point(cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr, 0.55f, 1, p, pts, i * 2);
        }
        Shape s = shape(Shape.STROKE, withAlpha(ink, alpha)); s.width = Math.max(2, r * 0.13f); s.points = pts;
    }

    /** The mouth: each shape's picture by its weight (a missing one borrows the nearest), the neutral one for the rest. */
    private void mouth(LiveMotion.Pose p) {
        Part neutral = part(MOUTH, -1, "closed");
        float[] w = new float[LiveMotion.MOUTHS.size()];
        float drawn = 0, missing = 0;
        for (int i = 1; i < w.length; i++) {
            float v = p.mouth[i]; if (v <= 0.005f) continue;
            String m = LiveMotion.MOUTHS.get(i), use = part(MOUTH, -1, m) != null ? m : fallback(m);
            if (use == null) { missing += v; continue; }
            w[LiveMotion.MOUTHS.indexOf(use)] += v; drawn += v;
        }
        // a shape comes in fast (a mouth half there over the shut one reads as a ghost) and opens by its mesh (warpPart)
        float rest = 1 - smooth(0.04f, 0.2f, drawn);
        if (neutral != null && rest > 0.005f) mesh(neutral, p, rest, null);
        float top = 0; for (int i = 1; i < w.length; i++) top = Math.max(top, w[i]);
        for (int i = 1; i < w.length; i++) if (w[i] > 0.005f) mesh(part(MOUTH, -1, LiveMotion.MOUTHS.get(i)), p, smooth(0.04f, 0.2f, w[i]) * (w[i] >= top ? 1 : smooth(0.2f, 0.75f, w[i] / Math.max(0.01f, top))), null);
        if (missing > 0.01f) drawnMouth(p, Math.min(1, missing));
    }
    private String fallback(String m) {
        String[] order = switch (m) {
            case "i" -> new String[]{"e", "a", "smile"}; case "u" -> new String[]{"o", "a"}; case "e" -> new String[]{"a", "i"};
            case "o" -> new String[]{"a", "u"}; case "a" -> new String[]{"o", "e"}; case "smile" -> new String[]{"i", "e"}; default -> new String[]{};
        };
        for (String o : order) if (part(MOUTH, -1, o) != null) return o;
        return null;
    }
    /** A drawn open mouth, when no picture of the shape was made: dark inside, a little tongue. */
    private void drawnMouth(LiveMotion.Pose p, float amount) {
        float mw = mouth[2] - mouth[0], cx = (mouth[0] + mouth[2]) / 2, cy = (mouth[1] + mouth[3]) / 2 + (mouth[3] - mouth[1]) * 0.15f;
        float o = Math.max(0.2f, Math.min(1, p.mouthOpen)) * amount;
        float wide = p.mouth("i") + p.mouth("e") + p.mouth("smile") * 0.8f, round = p.mouth("u") + p.mouth("o");
        float rx0 = mw * (0.3f + 0.12f * wide - 0.1f * round), ry0 = mw * 0.24f * o * (1 + 0.3f * round - 0.3f * wide);
        float[] c = new float[2]; point(cx, cy, 0.55f, 1, p, c, 0);
        Shape in = shape(Shape.ELLIPSE, withAlpha(darker(lip, 0.45f), amount)); in.cx = c[0]; in.cy = c[1]; in.rx = rx0; in.ry = Math.max(1.5f, ry0);
        if (ry0 > 3) { Shape t = shape(Shape.ELLIPSE, withAlpha(0xFFE68A95, amount)); t.cx = c[0]; t.cy = c[1] + ry0 * 0.45f; t.rx = rx0 * 0.55f; t.ry = ry0 * 0.45f; }
    }
    /** Cheeks: two soft pink ovals under the eyes. */
    private void blush(LiveMotion.Pose p) {
        if (p.blush <= 0.02f) return;
        for (int e = 0; e < 2; e++) {
            float[] b = eyes[e]; float w = b[2] - b[0], h = b[3] - b[1];
            float[] c = new float[2]; point((b[0] + b[2]) / 2 + (e == 0 ? -1 : 1) * w * 0.12f, b[3] + h * 0.75f, 0.5f, 1, p, c, 0);
            Shape s = shape(Shape.ELLIPSE, withAlpha(0xFFFF6F86, Math.min(1, p.blush) * 0.6f)); s.soft = true; s.cx = c[0]; s.cy = c[1]; s.rx = w * 0.6f; s.ry = w * 0.28f;
        }
    }
    private Shape shape(int type, int color) {
        Draw d = next(); Shape s = new Shape(); s.type = type; s.color = color; d.shape = s; return s;
    }

    // ── bending the parts ────────────────────────────────────────────────────────────
    /** The part's mesh for this pose: its own move first (an eye shutting, a brow lifting, the iris looking), then the head's and body's. */
    private void warpPart(Part q, LiveMotion.Pose p, float[] out, boolean asClip) {
        float[] src = q.rest;
        float depth; int kind;
        switch (q.role) {
            case HAIR_BACK -> { depth = -0.55f; kind = 3; }
            case BODY -> { depth = 0; kind = 0; }
            case HAIR_FRONT -> { depth = 0.85f; kind = 2; }
            case BROW -> { depth = 0.6f; kind = 1; }
            default -> { depth = 0.55f; kind = 1; }
        }
        // the part's own move, as a little affine: scale about a pivot, turn, shift
        float sx = 1, sy = 1, px = 0, py = 0, rot = 0, tx = 0, ty = 0;
        int e = q.side;
        if (e >= 0 && e < 2 && (EYE.equals(q.role) || EYE_WHITE.equals(q.role) || SCLERA.equals(q.role) || IRIS.equals(q.role) || EYE_CLOSED.equals(q.role) || EYE_SMILE.equals(q.role))) {
            float[] b = eyes[e]; float ew = b[2] - b[0], eh = b[3] - b[1];
            px = (b[0] + b[2]) / 2; py = b[1] + eh * 0.78f;
            float open = e == 0 ? p.eyeOpenL : p.eyeOpenR;
            boolean opens = EYE.equals(q.role) || EYE_WHITE.equals(q.role) || SCLERA.equals(q.role) || IRIS.equals(q.role);
            float wide = 1 + 0.1f * p.eyeWide;
            sx = wide; sy = wide * (opens ? (open >= 1 ? Math.min(1.25f, open) : 0.12f + 0.88f * Math.max(0, open)) * (1 - 0.4f * Math.min(1, p.eyeSmile / 0.5f)) : 1);
            if (IRIS.equals(q.role) && !asClip) {
                tx = p.gazeX * ew * 0.2f; ty = p.gazeY * eh * 0.16f;
                float shrink = 1 - 0.18f * p.eyeWide; sx *= shrink; sy *= shrink;
            }
        } else if (BROW.equals(q.role) && e >= 0) {
            float eh = ((eyes[0][3] - eyes[0][1]) + (eyes[1][3] - eyes[1][1])) / 2;
            px = q.x + q.w / 2; py = q.y + q.h / 2;
            ty = -p.browY * eh * 0.5f - p.eyeWide * eh * 0.15f;
            rot = (float) Math.toRadians((e == 0 ? -1 : 1) * p.browTilt * 14);
        } else if (MOUTH.equals(q.role) && !"closed".equals(q.shape)) {
            px = (mouth[0] + mouth[2]) / 2; py = mouth[1] + (mouth[3] - mouth[1]) * 0.3f;
            float o = Math.min(1, p.mouthOpen * 1.2f + 0.35f);
            sy = 0.65f + 0.4f * o; sx = 0.95f + 0.08f * o;
        }
        float cr = (float) Math.cos(rot), sr = (float) Math.sin(rot);
        for (int i = 0; i < src.length; i += 2) {
            float x = src[i] - px, y = src[i + 1] - py;
            x *= sx; y *= sy;
            float x2 = x * cr - y * sr, y2 = x * sr + y * cr;
            point(x2 + px + tx, y2 + py + ty, depth, kind, p, out, i);
        }
    }

    /**
     * Where a rig point goes: the body breathes and sways about its hips; the head (and all on it) turns on a cylinder, the middle
     * of the face more than its edge and the front more than the back (parallax by depth), nods, rolls about the neck and rides
     * on the body; the hair hangs back on its springs, more toward its tips; a hop lifts it all.
     * kind: 0 the body (the head's share fades out down the neck), 1 on the head, 2 front hair, 3 back hair.
     */
    public void point(float x, float y, float depth, int kind, LiveMotion.Pose p, float[] out, int at) {
        float span = Math.max(1, bottom - neckY);
        float bodyT = clamp((bottom - y) / span, 0, 1);
        // the body
        float breath = p.breath - 0.5f;
        float bx = x + (x - bodyCx) * breath * 0.012f * bodyT, by = y - breath * ry * 0.05f * bodyT * bodyT;
        float bz = (float) Math.toRadians(p.bodyZ) * bodyT, cb = (float) Math.cos(bz), sb = (float) Math.sin(bz);
        float ox = bx - bodyCx, oy = by - bottom;
        bx = bodyCx + ox * cb - oy * sb + p.bodyX * rx * bodyT; by = bottom + ox * sb + oy * cb;
        float fx = bx, fy = by;
        float hw = kind == 0 ? smooth(neckY + ry * 0.32f, neckY - ry * 0.12f, y) : kind >= 2 ? 1 - 0.45f * smooth(neckY, neckY + ry * 2.5f, y) : 1;
        if (hw > 0) {
            float u = (x - hcx) / rx, v = (y - hcy) / ry;
            float cu = (float) Math.cos(clamp(u, -1.4f, 1.4f) * 1.1f), cv = (float) Math.cos(clamp(v, -1.4f, 1.4f) * 1.1f);
            float hx = x + p.angleX * rx * (0.11f * Math.max(0.1f, cu) + 0.17f * depth + 0.03f);
            float hy = y + p.angleY * ry * (0.08f * Math.max(0.1f, cv) + 0.12f * depth + 0.02f);
            hy = hcy + (hy - hcy) * (1 - 0.05f * Math.abs(p.angleY));
            // squash and stretch (jelly, a hop's landing) about the neck
            hx = hcx + (hx - hcx) * p.squash; hy = neckY + (hy - neckY) * (2 - p.squash);
            // roll about the neck
            float az = (float) Math.toRadians(p.angleZ + p.bodyZ), c2 = (float) Math.cos(az), s2 = (float) Math.sin(az);
            float qx = hx - neckX, qy = hy - neckY;
            hx = neckX + qx * c2 - qy * s2; hy = neckY + qx * s2 + qy * c2;
            // the neck rides on the body (its breath and sway, at full weight)
            float nx = neckX - bodyCx, ny = neckY - breath * ry * 0.05f - bottom, bz1 = (float) Math.toRadians(p.bodyZ), c1 = (float) Math.cos(bz1), s1 = (float) Math.sin(bz1);
            hx += bodyCx + nx * c1 - ny * s1 + p.bodyX * rx - neckX; hy += bottom + nx * s1 + ny * c1 - neckY;
            fx = bx + (hx - bx) * hw; fy = by + (hy - by) * hw;
        }
        if (kind >= 2) {
            float t = clamp((y - (top + ry * 0.2f)) / (ry * 2.6f), 0, 1), k = (float) Math.pow(t, 1.4);
            float dx, dy;
            if (kind == 3) { dx = backX; dy = backY; }
            else { float s = clamp((Math.abs(x - hcx) / rx - 0.45f) / 0.6f, 0, 1); dx = frontX + (sideX - frontX) * s; dy = frontY + (sideY - frontY) * s; }
            float wave = breeze * rx * 0.025f * (float) Math.sin(y / Math.max(1, ry) * 1.7);
            fx += (dx + wave) * k; fy += dy * k * 0.35f;
        }
        out[at] = fx; out[at + 1] = fy + p.bodyY * ry * 2;
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────
    static float smooth(float e0, float e1, float x) { float t = clamp((x - e0) / (e1 - e0), 0, 1); return t * t * (3 - 2 * t); }
    static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }
    static int withAlpha(int color, float a) { return Math.round(clamp(a, 0, 1) * ((color >>> 24) & 255)) << 24 | (color & 0xFFFFFF); }
    static int darker(int c, float k) { return (c & 0xFF000000) | Math.round(((c >> 16) & 255) * k) << 16 | Math.round(((c >> 8) & 255) * k) << 8 | Math.round((c & 255) * k); }
}
