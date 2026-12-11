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
 * hips; the eyes blink, smile and look about; the brows lift and tilt; the mouth changes shape with the voice's syllables; the
 * cheeks blush.
 * Third round (준, same day: "이거 능가할 정도의 퀄로 고도화"): the hair in strands (bangs, each side lock, an ahoge, each half of the
 * back hair), each strand a chain of coupled pendulums that lags the head, sags toward gravity when the head tilts and moves in
 * a breeze of its own; ears, arms (swaying from the shoulder), the nose, accessories (each on a chain), the upper and lower
 * lashes (the upper one closes the eye), the eyes' highlights (kept in the white, looking a little behind the iris, twinkling),
 * star eyes, teeth and tongue inside each open mouth, a painted blush, a pout that puffs the cheeks, a shadow under the chin and
 * the head's inertia on the neck. A rig of the second round without these parts still plays: each part it lacks is drawn as before.
 * Pure Java: the app (LiveAvatarDrawable, Canvas.drawBitmapMesh) and tools/LiveAvatarFrames (a software renderer that writes
 * frames to look at) draw the same list from frame().
 */
public final class LiveRig {
    public static final int VERSION = 2;
    // the parts' roles, in drawing order
    public static final String HAIR_BACK = "hair_back", BODY = "body", EYE = "eye", EYE_WHITE = "eye_white", SCLERA = "sclera", IRIS = "iris",
        EYE_CLOSED = "eye_closed", EYE_SMILE = "eye_smile", BROW = "brow", MOUTH = "mouth", HAIR_FRONT = "hair_front",
        // third round (optional: a rig without them draws as before)
        EAR = "ear", ARM = "arm", NOSE = "nose", BLUSH = "blush", SHINE = "shine", LASH = "lash", TEETH = "teeth", TONGUE = "tongue", ACCESSORY = "accessory";

    /** One picture of the rig, at x,y (rig px) w×h, its mesh's rest points. image: the renderer's own picture of it. */
    public static final class Part {
        public final String role, shape, file; public final int side; public final float x, y, w, h;
        public int cols, rows; public float[] rest;
        public Object image;
        public Part(String role, int side, String shape, String file, float x, float y, float w, float h) {
            this.role = role; this.side = side; this.shape = shape == null ? "" : shape; this.file = file; this.x = x; this.y = y; this.w = w; this.h = h;
            mesh(20);
        }
        /** The mesh: about one cell per cell px (bigger cells for a small view), 1..40 each way. */
        public void mesh(float cell) {
            // small parts still get enough columns to bend smoothly (a brow or a mouth is a curve, not two hinges)
            cols = Math.max(Math.min(8, Math.max(1, Math.round(w / 6))), Math.min(40, Math.round(w / cell)));
            rows = Math.max(Math.min(4, Math.max(1, Math.round(h / 6))), Math.min(40, Math.round(h / cell)));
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

    // ── physics: every strand a chain of pendulums ─────────────────────────────────────
    /**
     * One strand: n segments hanging from a root the head (or body) carries, each with its angle from straight down. Each is
     * pulled back toward where the head holds it (stiffer at the root, sagging toward gravity at the tip as the head tilts),
     * pulled along by its neighbours, damped, swung back by the root's acceleration (a turn or a hop leaves the tip behind) and
     * stirred by a breeze in its own phase.
     */
    static final class Chain {
        final int n; final float[] th, om, k, nx, ny; final float damp, couple, gain, sag, wind, phase;
        float lastX, lastY, lastVx, lastVy; boolean primed;
        Chain(int n, float kRoot, float kTip, float damp, float couple, float gain, float sag, float wind, float phase) {
            this.n = n; th = new float[n]; om = new float[n]; k = new float[n]; nx = new float[n + 1]; ny = new float[n + 1];
            for (int i = 0; i < n; i++) k[i] = kRoot + (kTip - kRoot) * (n == 1 ? 0 : i / (n - 1f));
            this.damp = damp; this.couple = couple; this.gain = gain; this.sag = sag; this.wind = wind; this.phase = phase;
        }
        /** rest: the angle the root holds it at (radians); x, y: where the root is (rig px); len: its length; t: seconds. */
        void step(float rest, float x, float y, float len, float t, float dt, int sub) {
            if (!primed || dt <= 0) {
                if (!primed) { for (int i = 0; i < n; i++) th[i] = rest * (1 - sag * i / Math.max(1, n - 1f)); lastX = x; lastY = y; primed = true; }
                nodes(rest); return;
            }
            float vx = (x - lastX) / dt, vy = (y - lastY) / dt;
            float ax = clamp((vx - lastVx) / dt, -30000, 30000), ay = clamp((vy - lastVy) / dt, -30000, 30000);
            lastX = x; lastY = y; lastVx = vx; lastVy = vy;
            float g = clamp(1 + ay / 3000f, 0.3f, 2.2f), pull = ax / Math.max(40, len) * gain, h = dt / sub;
            for (int s = 0; s < sub; s++) {
                for (int i = 0; i < n; i++) {
                    float f = (i + 1f) / n, rest_i = rest * (1 - sag * i / Math.max(1, n - 1f));
                    float prev = i == 0 ? rest : th[i - 1], next = i == n - 1 ? th[i] : th[i + 1];
                    float breeze = wind * f * (float) (Math.sin(t * 1.3 + phase + i * 0.8) * 0.6 + Math.sin(t * 0.47 + phase * 1.7 + i * 0.3) * 0.4);
                    float acc = -k[i] * g * (th[i] - rest_i) - damp * om[i] + couple * (prev - th[i]) + couple * 0.5f * (next - th[i]) - pull * f + breeze;
                    om[i] += acc * h;
                }
                for (int i = 0; i < n; i++) th[i] = clamp(th[i] + om[i] * h, rest - 0.45f, rest + 0.45f);
            }
            nodes(rest);
        }
        /** The strand's joints, as offsets from the rigid strand (held straight at rest), in strand lengths. */
        private void nodes(float rest) {
            float sr = (float) Math.sin(rest), cr = (float) Math.cos(rest);
            for (int j = 0; j < n; j++) { nx[j + 1] = nx[j] + ((float) Math.sin(th[j]) - sr) / n; ny[j + 1] = ny[j] + ((float) Math.cos(th[j]) - cr) / n; }
        }
        /** The offset at u along the strand (0 root, 1 tip), smooth between the joints (Catmull-Rom). */
        void at(float u, float[] out) {
            float f = clamp(u, 0, 1) * n; int j = Math.min(n - 1, (int) f); float s = f - j;
            int j0 = Math.max(0, j - 1), j3 = Math.min(n, j + 2);
            out[0] = cr(nx[j0], nx[j], nx[j + 1], nx[j3], s); out[1] = cr(ny[j0], ny[j], ny[j + 1], ny[j3], s);
        }
        float tip(float rest) { return th[n - 1] - rest; }
        private static float cr(float p0, float p1, float p2, float p3, float t) {
            return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t);
        }
    }
    /** A part's strands side by side across it (bangs swing strand by strand), each vertex moved by the strands near it. */
    static final class Strands {
        final Chain[] c; final float[] roots; final boolean up, body; final float limit;
        Strands(Chain[] c, float[] roots, boolean up, boolean body, float limit) { this.c = c; this.roots = roots; this.up = up; this.body = body; this.limit = limit; }
    }
    private final Map<Part, Strands> strands = new HashMap<>();
    private final float[] tmp = new float[2], off = new float[2];
    private double lastMs = -1;
    /** The head's lag on the neck (degrees of roll), from a spring that follows where the body carries the neck. */
    private float inertia, lagX, lagV; private boolean lagPrimed;

    private Strands strands(Part q) {
        Strands s = strands.get(q);
        if (s != null || strands.containsKey(q)) return s;
        // 준 (2026-12-11): "머리카락이 산발이 안 되게 해줘". Hair is a groomed sheet: stiff near the scalp, only the ends
        // swinging, small and well damped; both sides in one phase (a lock on each side moves the same way, as one head of
        // hair would), and the back hair one sheet across both halves so they never part.
        int m; boolean up = false, body = false; float lim = rx * 0.2f; Chain[] c;
        float ph = q.x * 0.002f + 0.7f;
        switch (q.role) {
            case HAIR_FRONT -> {
                switch (q.shape) {
                    case "side" -> { m = 1; c = new Chain[]{new Chain(4, 120, 46, 9, 40, 0.9f, 0.3f, 0.5f, ph)}; lim = rx * 0.14f; }
                    case "ahoge" -> { m = 1; up = true; c = new Chain[]{new Chain(3, 110, 60, 6, 34, 1.2f, 0, 0.8f, ph)}; lim = rx * 0.12f; }
                    case "bangs" -> { m = 3; c = new Chain[m]; for (int i = 0; i < m; i++) c[i] = new Chain(3, 170, 110, 12, 60, 0.4f, 0.08f, 0.35f, ph + i * 0.35f); lim = rx * 0.05f; }
                    default -> { m = 3; c = new Chain[m]; for (int i = 0; i < m; i++) c[i] = new Chain(3, 140, 70, 10, 50, 0.7f, 0.2f, 0.5f, ph + i * 0.35f); lim = rx * 0.1f; }
                }
            }
            case HAIR_BACK -> { return backSheet(q); }
            case ACCESSORY -> { m = 1; body = "body".equals(q.shape); c = new Chain[]{new Chain(3, 70, body ? 50 : 44, body ? 6 : 5, 24, body ? 1.0f : 1.2f, 0.3f, body ? 0.4f : 0.7f, ph)}; lim = rx * (body ? 0.06f : 0.18f); }
            case ARM -> { m = 1; body = true; c = new Chain[]{new Chain(2, 50, 38, 6, 20, 1.2f, 0.1f, 0.25f, ph)}; }
            default -> { strands.put(q, null); return null; }
        }
        float[] roots = new float[m];
        for (int i = 0; i < m; i++) roots[i] = q.x + q.w * (i + 0.5f) / m;
        s = new Strands(c, roots, up, body, lim);
        strands.put(q, s);
        return s;
    }

    /** The back hair: one sheet of chains across every back part (both halves swing together, never apart). */
    private Strands back;
    private Strands backSheet(Part q) {
        if (back == null) {
            float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE;
            for (Part o : parts) if (HAIR_BACK.equals(o.role)) { x0 = Math.min(x0, o.x); x1 = Math.max(x1, o.x + o.w); }
            int m = 4; Chain[] c = new Chain[m]; float[] roots = new float[m];
            for (int i = 0; i < m; i++) { c[i] = new Chain(4, 90, 34, 8, 46, 1.0f, 0.3f, 0.45f, 0.7f + i * 0.3f); roots[i] = x0 + (x1 - x0) * (i + 0.5f) / m; }
            back = new Strands(c, roots, false, false, rx * 0.16f);
        }
        strands.put(q, back);
        return back;
    }

    private void physics(LiveMotion.Pose p, double nowMs) {
        double dtMs = lastMs < 0 ? 0 : Math.max(0, Math.min(120, nowMs - lastMs)); lastMs = nowMs;
        float dt = (float) (dtMs / 1000.0), t = (float) (nowMs / 1000.0);
        int sub = Math.max(1, (int) Math.ceil(dtMs / 6));
        // the head's inertia: the neck goes where the body takes it, the head comes after
        float bz1 = (float) Math.toRadians(p.bodyZ), nx0 = neckX - bodyCx, ny0 = neckY - bottom;
        float neck = bodyCx + nx0 * (float) Math.cos(bz1) - ny0 * (float) Math.sin(bz1) + p.bodyX * rx;
        if (!lagPrimed || dt <= 0) { if (!lagPrimed) { lagX = neck; lagPrimed = true; } }
        else for (int i = 0; i < sub; i++) { float h = dt / sub; lagV += (70 * (neck - lagX) - 10 * lagV) * h; lagX += lagV * h; }
        inertia = clamp((lagX - neck) / Math.max(1, ry) * 57.3f * 0.7f, -6, 6);
        float headRoll = (float) Math.toRadians(p.angleZ + p.bodyZ + inertia), bodyRoll = bz1;
        java.util.Set<Strands> stepped = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Part q : parts) {
            Strands s = strands(q); if (s == null || !stepped.add(s)) continue;
            float len = Math.max(20, q.h), rootY = s.up ? q.y + q.h : q.y;
            for (int i = 0; i < s.c.length; i++) {
                point(s.roots[i], rootY, ARM.equals(q.role) || s.body ? 0 : 0.6f, s.body ? 0 : 1, p, tmp, 0);
                s.c[i].step(s.body ? bodyRoll : headRoll, tmp[0], tmp[1], len, t, dt, sub);
            }
        }
    }
    /** The strands' move at a rest point of the part (rig px). */
    private void sway(Part q, Strands s, float x, float y, float[] out) {
        float u = s.up ? (q.y + q.h - y) / Math.max(1, q.h) : (y - q.y) / Math.max(1, q.h);
        float len = Math.max(20, q.h), sx = 0, sy = 0, wsum = 0;
        float spread = q.w / s.c.length;
        for (int i = 0; i < s.c.length; i++) {
            float d = (x - s.roots[i]) / Math.max(1, spread), wgt = (float) Math.exp(-d * d * 1.2f);
            s.c[i].at(u, off); sx += off[0] * wgt; sy += off[1] * wgt; wsum += wgt;
        }
        if (wsum <= 0) { out[0] = out[1] = 0; return; }
        // pinned at the root: the top third holds still with the scalp, the ends take the swing
        float pin = clamp((u - 0.25f) / 0.75f, 0, 1); pin = pin * pin * (3 - 2 * pin);
        out[0] = clamp(sx / wsum * len, -s.limit, s.limit) * pin; out[1] = clamp(sy / wsum * len * (s.up ? -1 : 1), -s.limit, s.limit) * pin * 0.5f;
    }

    // ── the frame ────────────────────────────────────────────────────────────────────
    /** What to draw for this pose, in order (the list and its arrays are reused: draw it before asking again). */
    public List<Draw> frame(LiveMotion.Pose p, double nowMs) {
        physics(p, nowMs);
        used = 0; time = (float) (nowMs / 1000.0);
        for (int side = -1; side <= 1; side++) for (Part q : parts) if (HAIR_BACK.equals(q.role) && q.side == side) mesh(q, p, 1, null);
        for (Part q : parts) if (EAR.equals(q.role)) mesh(q, p, 1, null);
        boolean body = false;
        for (Part q : parts) if (BODY.equals(q.role)) { mesh(q, p, 1, null); body = true; }
        if (body) chinShadow(p);
        for (Part q : parts) if (ARM.equals(q.role)) mesh(q, p, 1, null);
        for (Part q : parts) if (ACCESSORY.equals(q.role) && "body".equals(q.shape)) mesh(q, p, 1, null);
        blush(p);
        for (Part q : parts) if (NOSE.equals(q.role)) mesh(q, p, 1, null);
        for (int e = 0; e < 2; e++) eye(e, p);
        for (int e = 0; e < 2; e++) { Part b = part(BROW, e, ""); if (b != null) mesh(b, p, 1, null); }
        mouth(p);
        // the front hair: the bangs (or the whole front hair of a second-round rig), the ahoge, then the side locks over them
        for (Part q : parts) if (HAIR_FRONT.equals(q.role) && !"side".equals(q.shape) && !"ahoge".equals(q.shape)) mesh(q, p, 1, null);
        for (Part q : parts) if (HAIR_FRONT.equals(q.role) && "ahoge".equals(q.shape)) mesh(q, p, 1, null);
        for (Part q : parts) if (HAIR_FRONT.equals(q.role) && "side".equals(q.shape)) mesh(q, p, 1, null);
        for (Part q : parts) if (ACCESSORY.equals(q.role) && !"body".equals(q.shape)) mesh(q, p, 1, null);
        return draws.subList(0, used);
    }
    private float time;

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

    /** Each eye: open (or its whites with the iris inside, its highlights, its lashes), shut, smiling, by how open and how happy it is. */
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
        if (trio) {
            mesh(white, p, openW, null); mesh(iris, p, openW, sclera);
            // the highlights: the big one steady, the small one twinkling
            Part main = part(SHINE, e, "main"), sub = part(SHINE, e, "sub");
            float tw = 0.75f + 0.25f * (float) Math.sin(time * 3.1 + e * 1.7);
            if (main != null) mesh(main, p, openW * (1 - 0.6f * p.star), sclera);
            if (sub != null) mesh(sub, p, openW * tw * (1 - 0.6f * p.star), sclera);
            if (p.star > 0.01f) stars(e, p, openW * p.star);
            Part low = part(LASH, e, "lower"), upper = part(LASH, e, "upper");
            if (low != null) mesh(low, p, openW, null);
            if (upper != null) mesh(upper, p, openW, null);
        }
        else if (openPart != null) mesh(openPart, p, openW, null);
        if (closed != null) mesh(closed, p, shut * (1 - dizzy), null); else if (shut > 0.01f) lid(e, p, shut * (1 - dizzy), false);
        if (smile != null) mesh(smile, p, smiling * (1 - dizzy), null); else if (smiling > 0.01f) lid(e, p, smiling * (1 - dizzy), true);
        if (!trio && p.star > 0.01f) stars(e, p, openW * p.star);
        if (dizzy > 0.01f) swirl(e, p, dizzy);
    }
    /** Star eyes: a four-pointed star over the iris (where it looks), a small one beside it. */
    private void stars(int e, LiveMotion.Pose p, float alpha) {
        if (alpha <= 0.01f) return;
        float[] b = eyes[e]; float ew = b[2] - b[0], eh = b[3] - b[1];
        float cx = (b[0] + b[2]) / 2 + p.gazeX * ew * 0.2f, cy = b[1] + eh * 0.52f + p.gazeY * eh * 0.16f;
        float pulse = 1 + 0.12f * (float) Math.sin(time * 5 + e);
        star(cx, cy, Math.min(ew, eh) * 0.34f * pulse, 0.32f, time * 0.6f + e, withAlpha(0xFFFFF3A8, alpha), p);
        star(cx, cy, Math.min(ew, eh) * 0.2f * pulse, 0.36f, time * 0.6f + e, withAlpha(0xFFFFFFFF, alpha), p);
        star(cx - ew * 0.2f, cy - eh * 0.22f, Math.min(ew, eh) * 0.1f, 0.4f, -time + e, withAlpha(0xFFFFFFFF, alpha * 0.9f), p);
    }
    private void star(float cx, float cy, float r, float inner, float turn, int color, LiveMotion.Pose p) {
        int n = 8; float[] pts = new float[n * 2];
        for (int i = 0; i < n; i++) {
            double a = turn * 0.2 - Math.PI / 2 + i * Math.PI / 4; float rr = i % 2 == 0 ? r : r * inner;
            point(cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr, 0.6f, 1, p, pts, i * 2);
        }
        Shape s = shape(Shape.FILL, color); s.points = pts;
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
        for (int i = 1; i < w.length; i++) if (w[i] > 0.005f) {
            String m = LiveMotion.MOUTHS.get(i); Part shape = part(MOUTH, -1, m);
            float a = smooth(0.04f, 0.2f, w[i]) * (w[i] >= top ? 1 : smooth(0.2f, 0.75f, w[i] / Math.max(0.01f, top)));
            mesh(shape, p, a, null);
            // inside it: the teeth held to the upper lip, the tongue riding on the jaw (each kept inside the mouth's own shape)
            Part teeth = part(TEETH, -1, m), tongue = part(TONGUE, -1, m);
            if (tongue != null) mesh(tongue, p, a, shape);
            if (teeth != null) mesh(teeth, p, a, shape);
        }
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
        Part painted = part(BLUSH, -1, "");
        if (painted != null) { mesh(painted, p, Math.min(1, p.blush * 1.15f), null); return; }
        for (int e = 0; e < 2; e++) {
            float[] b = eyes[e]; float w = b[2] - b[0], h = b[3] - b[1];
            float[] c = new float[2]; point((b[0] + b[2]) / 2 + (e == 0 ? -1 : 1) * w * 0.12f, b[3] + h * 0.75f, 0.5f, 1, p, c, 0);
            Shape s = shape(Shape.ELLIPSE, withAlpha(0xFFFF6F86, Math.min(1, p.blush) * 0.6f)); s.soft = true; s.cx = c[0]; s.cy = c[1]; s.rx = w * 0.6f; s.ry = w * 0.28f;
        }
    }
    /** A soft shadow under the chin, on the neck: its top edge rides on the head (so it never covers the chin), its foot on the body. */
    private void chinShadow(LiveMotion.Pose p) {
        int n = 9; float[] pts = new float[n * 4]; float half = rx * 0.42f, drop = ry * 0.11f;
        for (int i = 0; i < n; i++) {
            float u = i / (n - 1f) * 2 - 1, x = hcx + u * half;
            float y = chin - (chin - hcy) * (1 - (float) Math.sqrt(1 - u * u * 0.42f * 0.42f)) - ry * 0.02f;
            point(x, y, 0, 1, p, pts, i * 2);
            point(x, y + drop * (1 - u * u * 0.7f), 0, 0, p, pts, (2 * n - 1 - i) * 2);
        }
        Shape s = shape(Shape.FILL, withAlpha(darker(lip, 0.55f), 0.16f)); s.points = pts; s.soft = true;
    }
    private Shape shape(int type, int color) {
        Draw d = next(); Shape s = new Shape(); s.type = type; s.color = color; d.shape = s; return s;
    }

    // ── bending the parts ────────────────────────────────────────────────────────────
    /** The part's mesh for this pose: its own move first (an eye shutting, a brow lifting, the iris looking), then the head's and body's, then its strands' swing. */
    private void warpPart(Part q, LiveMotion.Pose p, float[] out, boolean asClip) {
        float[] src = q.rest;
        float depth; int kind;
        switch (q.role) {
            case HAIR_BACK -> { depth = -0.55f; kind = 5; }
            case BODY, ARM -> { depth = 0; kind = 0; }
            case EAR -> { depth = -0.15f; kind = 1; }
            case HAIR_FRONT -> { depth = 0.85f; kind = 4; }
            case ACCESSORY -> { boolean onBody = "body".equals(q.shape); depth = onBody ? 0 : 0.9f; kind = onBody ? 0 : 4; }
            case BROW -> { depth = 0.6f; kind = 1; }
            case NOSE -> { depth = 0.78f; kind = 1; }
            case BLUSH -> { depth = 0.5f; kind = 1; }
            default -> { depth = 0.55f; kind = 1; }
        }
        // the part's own move, as a little affine: scale about a pivot, turn, shift
        float sx = 1, sy = 1, px = 0, py = 0, rot = 0, tx = 0, ty = 0;
        // 준 (2026-12-11): "부드럽게 휘어지게 해줘". Parts bend instead of turning stiff: the brow arches and tilts along a curve,
        // the arm bends from a shoulder that stays on the body (its turn grows down the arm), the closed mouth's corners curl.
        float browBend = 0, browArch = 0, armBend = 0, curl = 0;
        int e = q.side;
        boolean eyePart = EYE.equals(q.role) || EYE_WHITE.equals(q.role) || SCLERA.equals(q.role) || IRIS.equals(q.role) || SHINE.equals(q.role);
        if (e >= 0 && e < 2 && (eyePart || EYE_CLOSED.equals(q.role) || EYE_SMILE.equals(q.role) || LASH.equals(q.role))) {
            float[] b = eyes[e]; float ew = b[2] - b[0], eh = b[3] - b[1];
            px = (b[0] + b[2]) / 2; py = b[1] + eh * 0.78f;
            float open = e == 0 ? p.eyeOpenL : p.eyeOpenR;
            float wide = 1 + 0.1f * p.eyeWide;
            float squash = (open >= 1 ? Math.min(1.25f, open) : 0.12f + 0.88f * Math.max(0, open)) * (1 - 0.4f * Math.min(1, p.eyeSmile / 0.5f));
            sx = wide; sy = wide * (eyePart ? squash : 1);
            if ((IRIS.equals(q.role) || SHINE.equals(q.role)) && !asClip) {
                // the iris looks about; its highlights follow a little behind (they sit on the eye's surface, not in it)
                float k = SHINE.equals(q.role) ? 0.8f : 1;
                tx = p.gazeX * ew * 0.2f * k; ty = p.gazeY * eh * 0.16f * k;
                float shrink = 1 - 0.18f * p.eyeWide; sx *= shrink; sy *= shrink;
                if (SHINE.equals(q.role) && "sub".equals(q.shape)) tx += (float) Math.sin(time * 0.9 + e) * ew * 0.015f;
            }
            if (LASH.equals(q.role)) {
                // the upper lash rides the white's top edge down as the eye shuts; the lower one lifts a little in a smile
                float cy = q.y + q.h / 2;
                if ("upper".equals(q.shape)) { ty = (py + (cy - py) * wide * squash) - cy; sy = wide * (0.8f + 0.2f * Math.min(1, squash)); py = cy; }
                else ty = -p.eyeSmile * eh * 0.08f;
            }
        } else if (BROW.equals(q.role) && e >= 0) {
            float eh = ((eyes[0][3] - eyes[0][1]) + (eyes[1][3] - eyes[1][1])) / 2;
            px = q.x + q.w / 2; py = q.y + q.h / 2;
            ty = -p.browY * eh * 0.5f - p.eyeWide * eh * 0.15f;
            browBend = (float) Math.toRadians((e == 0 ? -1 : 1) * p.browTilt * 14); browArch = p.eyeWide * eh * 0.14f + Math.max(0, p.browY) * eh * 0.1f;
        } else if (MOUTH.equals(q.role) || TEETH.equals(q.role) || TONGUE.equals(q.role)) {
            float mw = mouth[2] - mouth[0], mh = mouth[3] - mouth[1];
            px = (mouth[0] + mouth[2]) / 2; py = mouth[1] + mh * 0.3f;
            if ("closed".equals(q.shape) && p.pout <= 0.01f) curl = p.eyeSmile * mh * 0.35f;
            if (p.pout > 0.01f && ("closed".equals(q.shape) || "frown".equals(q.shape))) { // a pout: lips pushed together and up a little
                sx = 1 - 0.32f * p.pout; sy = 1 + 0.25f * p.pout; ty = -mh * 0.25f * p.pout;
            } else if (!"closed".equals(q.shape)) {
                float o = Math.min(1, p.mouthOpen * 1.2f + 0.35f);
                sy = 0.65f + 0.4f * o; sx = 0.95f + 0.08f * o;
                // the teeth keep their size, held to the upper lip; the tongue drops with the jaw
                if (TEETH.equals(q.role) && !asClip) sy = 1;
                if (TONGUE.equals(q.role) && !asClip) ty = p.mouthOpen * Math.max(mh, mw * 0.3f) * 0.12f;
            }
        } else if (ARM.equals(q.role)) {
            // from the shoulder: its strand's swing, and out a little with each breath
            boolean left = e == 0;
            px = left ? q.x + q.w * 0.7f : q.x + q.w * 0.3f; py = q.y + q.h * 0.04f;
            Strands s = strands(q);
            float swing = s == null ? 0 : s.c[0].tip((float) Math.toRadians(p.bodyZ)) * 0.55f;
            armBend = clamp(swing, -0.35f, 0.35f) + (p.breath - 0.5f) * 0.025f * (left ? 1 : -1);
        }
        Strands sw = ARM.equals(q.role) ? null : strands(q);
        float cr = (float) Math.cos(rot), sr = (float) Math.sin(rot);
        boolean puff = BODY.equals(q.role) && p.pout > 0.01f;
        for (int i = 0; i < src.length; i += 2) {
            float x = src[i] - px, y = src[i + 1] - py;
            x *= sx; y *= sy;
            float x2 = x * cr - y * sr, y2 = x * sr + y * cr;
            if (browBend != 0 || browArch != 0) { // along the brow: tilted more toward its ends, arched in its middle
                float xn = clamp(x / Math.max(1, q.w * 0.5f), -1.2f, 1.2f);
                y2 += browBend * x * (0.65f + 0.35f * Math.abs(xn)) - browArch * (1 - xn * xn);
            }
            if (curl != 0) { float xn = clamp(x / Math.max(1, (mouth[2] - mouth[0]) * 0.5f), -1.3f, 1.3f); y2 -= curl * xn * xn * xn * xn; }
            if (armBend != 0) { // the turn grows from nothing at the shoulder to all of it at the hand: a bend, not a hinge
                float t = clamp(y / Math.max(1, q.h * 0.96f), 0, 1), k = t * t * (3 - 2 * t), a = armBend * k;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float bx2 = x2 * ca - y2 * sa, by2 = x2 * sa + y2 * ca; x2 = bx2; y2 = by2;
            }
            float fx = x2 + px + tx, fy = y2 + py + ty;
            if (puff) { // the cheeks puff out round the pout (a soft bulge under each eye's outer half)
                for (int k = 0; k < 2; k++) {
                    float[] b = eyes[k]; float ew = b[2] - b[0];
                    float ccx = (b[0] + b[2]) / 2 + (k == 0 ? -1 : 1) * ew * 0.35f, ccy = b[3] + (b[3] - b[1]) * 0.9f;
                    float dx = (src[i] - ccx) / (ew * 0.8f), dy = (src[i + 1] - ccy) / (ew * 0.7f), g = (float) Math.exp(-(dx * dx + dy * dy) * 1.6f);
                    fx += (k == 0 ? -1 : 1) * g * ew * 0.07f * p.pout;
                }
            }
            point(fx, fy, depth, kind, p, out, i);
            if (sw != null) { sway(q, sw, src[i], src[i + 1], off); out[i] += off[0]; out[i + 1] += off[1]; }
        }
    }

    /**
     * Where a rig point goes: the body breathes and sways about its hips; the head (and all on it) turns on a cylinder, the middle
     * of the face more than its edge and the front more than the back (parallax by depth), nods, rolls about the neck and rides
     * on the body, a little behind it (inertia); a hop lifts it all.
     * kind: 0 the body (the head's share fades out down the neck), 1 on the head, 2 or 4 front hair, 3 or 5 back hair (hair
     * follows the head less far down; its swing is its strands', added by warpPart).
     */
    public void point(float x, float y, float depth, int kind, LiveMotion.Pose p, float[] out, int at) {
        float span = Math.max(1, bottom - neckY);
        float bodyT = clamp((bottom - y) / span, 0, 1);
        // the body
        float breath = p.breath - 0.5f;
        float bx = x + (x - bodyCx) * breath * 0.012f * bodyT, by = y - breath * ry * 0.05f * bodyT * bodyT;
        // the shoulders rise a little with each breath in
        float shoulder = smooth(neckY - ry * 0.1f, neckY + ry * 0.25f, y) * (1 - smooth(neckY + ry * 0.6f, neckY + ry * 1.4f, y)) * smooth(rx * 0.35f, rx * 0.9f, Math.abs(x - bodyCx));
        by -= breath * ry * 0.035f * shoulder;
        float bz = (float) Math.toRadians(p.bodyZ) * bodyT, cb = (float) Math.cos(bz), sb = (float) Math.sin(bz);
        float ox = bx - bodyCx, oy = by - bottom;
        bx = bodyCx + ox * cb - oy * sb + p.bodyX * rx * bodyT; by = bottom + ox * sb + oy * cb;
        float fx = bx, fy = by;
        float hw = kind == 0 ? smooth(neckY + ry * 0.42f, neckY - ry * 0.3f, y) : kind >= 2 ? 1 - 0.45f * smooth(neckY, neckY + ry * 2.5f, y) : 1;
        if (hw > 0) {
            float u = (x - hcx) / rx, v = (y - hcy) / ry;
            float cu = (float) Math.cos(clamp(u, -1.4f, 1.4f) * 1.1f), cv = (float) Math.cos(clamp(v, -1.4f, 1.4f) * 1.1f);
            float hx = x + p.angleX * rx * (0.11f * Math.max(0.1f, cu) + 0.17f * depth + 0.03f);
            float hy = y + p.angleY * ry * (0.08f * Math.max(0.1f, cv) + 0.12f * depth + 0.02f);
            hy = hcy + (hy - hcy) * (1 - 0.05f * Math.abs(p.angleY));
            // squash and stretch (jelly, a hop's landing) about the neck
            hx = hcx + (hx - hcx) * p.squash; hy = neckY + (hy - neckY) * (2 - p.squash);
            // roll about the neck
            float az = (float) Math.toRadians(p.angleZ + p.bodyZ + inertia), c2 = (float) Math.cos(az), s2 = (float) Math.sin(az);
            float qx = hx - neckX, qy = hy - neckY;
            hx = neckX + qx * c2 - qy * s2; hy = neckY + qx * s2 + qy * c2;
            // the neck rides on the body (its breath and sway, at full weight)
            float nx = neckX - bodyCx, ny = neckY - breath * ry * 0.05f - bottom, bz1 = (float) Math.toRadians(p.bodyZ), c1 = (float) Math.cos(bz1), s1 = (float) Math.sin(bz1);
            hx += bodyCx + nx * c1 - ny * s1 + p.bodyX * rx - neckX; hy += bottom + nx * s1 + ny * c1 - neckY;
            fx = bx + (hx - bx) * hw; fy = by + (hy - by) * hw;
        }
        out[at] = fx; out[at + 1] = fy + p.bodyY * ry * 2;
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────
    static float smooth(float e0, float e1, float x) { float t = clamp((x - e0) / (e1 - e0), 0, 1); return t * t * (3 - 2 * t); }
    static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }
    static int withAlpha(int color, float a) { return Math.round(clamp(a, 0, 1) * ((color >>> 24) & 255)) << 24 | (color & 0xFFFFFF); }
    static int darker(int c, float k) { return (c & 0xFF000000) | Math.round(((c >> 16) & 255) * k) << 16 | Math.round(((c >> 8) & 255) * k) << 8 | Math.round((c & 255) * k); }
}
