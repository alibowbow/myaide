package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The pixel work behind the Live2D-style avatar's layers (준, 2026-12-11: GPT draws the character, Nano Banana separates the layers).
 * Nano Banana returns each part on a flat key color; this finds that color's alpha, puts the picture back on the GPT original's
 * grid (an edit can come back shifted or a little scaled), measures how good the separation is, and gives the boxes and masks the
 * rig is made from (the eyes' two blobs, a mouth's box from what changed between two pictures). Pure Java on ARGB int arrays so
 * tools/LiveAvatarRegression can check it without a phone; LiveAvatarMaker turns Bitmaps into arrays and back.
 */
public final class LiveLayers {
    private LiveLayers() {}

    /** The key colors offered, as RGB; the one farthest from the character's own colors is used. */
    public static final int[] KEYS = {0x00FF00, 0xFF00FF, 0x0000FF};
    public static final String[] KEY_NAMES = {"pure green", "pure magenta", "pure blue"};

    /** An image: ARGB pixels, row by row. */
    public record Img(int[] px, int w, int h) {
        public Img { if (px.length != w * h) throw new IllegalArgumentException("size"); }
        public int at(int x, int y) { return px[y * w + x]; }
    }
    /** A box, right and bottom exclusive. */
    public record Box(int left, int top, int right, int bottom) {
        public int width() { return right - left; }
        public int height() { return bottom - top; }
        public float cx() { return (left + right) / 2f; }
        public float cy() { return (top + bottom) / 2f; }
        public boolean empty() { return right <= left || bottom <= top; }
        public Box grow(int by, int w, int h) { return new Box(Math.max(0, left - by), Math.max(0, top - by), Math.min(w, right + by), Math.min(h, bottom + by)); }
        public Box union(Box o) { if (o == null || o.empty()) return this; if (empty()) return o; return new Box(Math.min(left, o.left), Math.min(top, o.top), Math.max(right, o.right), Math.max(bottom, o.bottom)); }
    }
    /** How a returned picture sits on the original's grid: original = scale × (picture resized to the original's size) + (dx, dy). */
    public record Fit(float scale, float dx, float dy, double error) {}

    // ── key color ─────────────────────────────────────────────────────────────────────
    /** Which key color to ask for: the one the character's own colors keep farthest from (its pixels away from the flat background). */
    public static int chooseKey(Img img) {
        int bg = corner(img);
        double[] nearest = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        int step = Math.max(1, (img.w * img.h) / 40000);
        for (int i = 0; i < img.px.length; i += step) {
            int c = img.px[i];
            if (dist(c, bg) < 30) continue;
            for (int k = 0; k < KEYS.length; k++) {
                double d = dist(c, KEYS[k]);
                if (d < nearest[k]) nearest[k] = d;
            }
        }
        int best = 0; for (int k = 1; k < KEYS.length; k++) if (nearest[k] > nearest[best]) best = k;
        return best;
    }
    /** The picture's background: the most common color along its edge. */
    public static int corner(Img img) {
        int[] counts = new int[4096]; long[] r = new long[4096], g = new long[4096], b = new long[4096];
        for (int x = 0; x < img.w; x += 4) { tally(img.at(x, 0), counts, r, g, b); tally(img.at(x, img.h - 1), counts, r, g, b); }
        for (int y = 0; y < img.h; y += 4) { tally(img.at(0, y), counts, r, g, b); tally(img.at(img.w - 1, y), counts, r, g, b); }
        int best = 0; for (int i = 1; i < counts.length; i++) if (counts[i] > counts[best]) best = i;
        int n = Math.max(1, counts[best]); // the mean of the edge pixels in the commonest bin, so a flat backdrop comes back exact
        return 0xFF000000 | (int) (r[best] / n) << 16 | (int) (g[best] / n) << 8 | (int) (b[best] / n);
    }
    private static void tally(int c, int[] counts, long[] r, long[] g, long[] b) {
        int i = q(c); counts[i]++; r[i] += (c >> 16) & 255; g[i] += (c >> 8) & 255; b[i] += c & 255;
    }
    private static int q(int c) { return (((c >> 20) & 15) << 8) | (((c >> 12) & 15) << 4) | ((c >> 4) & 15); }

    /** How much of each pixel is the character rather than the key color: 0 the key, 1 not it, eased between. Also unspills
     *  the key's tint from the edges in place (green fringe on hair). */
    public static float[] keyAlpha(Img img, int key) {
        float[] a = new float[img.px.length];
        int kr = (key >> 16) & 255, kg = (key >> 8) & 255, kb = key & 255;
        for (int i = 0; i < a.length; i++) {
            int c = img.px[i];
            double d = dist(c, key);
            // a pixel much closer to the key's own hue than any skin, hair or cloth counts as key even when shaded
            float v = smooth(60, 150, (float) d);
            a[i] = v;
            if (v > 0 && v < 1) {
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                // take the key's share out of the edge pixel
                float k = 1 - v;
                r = clamp255((r - kr * k) / Math.max(0.15f, v)); g = clamp255((g - kg * k) / Math.max(0.15f, v)); b = clamp255((b - kb * k) / Math.max(0.15f, v));
                img.px[i] = 0xFF000000 | r << 16 | g << 8 | b;
            }
        }
        return a;
    }
    /** A mask from the background color of the original (the GPT picture's flat gray): soft, like keyAlpha. */
    public static float[] backgroundAlpha(Img img, int background) {
        float[] a = new float[img.px.length];
        for (int i = 0; i < a.length; i++) a[i] = smooth(18, 60, (float) dist(img.px[i], background));
        return filled(img, a, background, 20, 10);
    }
    /**
     * The soft alpha made whole inside: only what reaches the picture's edge through pixels near the background color (within
     * reach) is background; everything it encloses is the character, opaque, except real holes (within hole of the color). Light
     * skin or a white shirt near the background's gray would otherwise come out half see-through, the back hair showing through
     * the face. The 1-pixel rim keeps its soft edge.
     */
    public static float[] filled(Img img, float[] a, int background, float reach, float hole) {
        int w = img.w, h = img.h, n = w * h;
        boolean[] out = new boolean[n]; int[] stack = new int[n]; int sp = 0;
        for (int x = 0; x < w; x++) { sp = seed(img, out, stack, sp, x, background, reach); sp = seed(img, out, stack, sp, (h - 1) * w + x, background, reach); }
        for (int y = 0; y < h; y++) { sp = seed(img, out, stack, sp, y * w, background, reach); sp = seed(img, out, stack, sp, y * w + w - 1, background, reach); }
        while (sp > 0) {
            int p = stack[--sp], x = p % w, y = p / w;
            if (x > 0) sp = seed(img, out, stack, sp, p - 1, background, reach);
            if (x < w - 1) sp = seed(img, out, stack, sp, p + 1, background, reach);
            if (y > 0) sp = seed(img, out, stack, sp, p - w, background, reach);
            if (y < h - 1) sp = seed(img, out, stack, sp, p + w, background, reach);
        }
        float[] o = new float[n];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (out[i]) { o[i] = a[i]; continue; }
            boolean rim = false; // within 2 pixels of the background: the anti-aliased edge keeps its soft alpha
            for (int dy = -2; dy <= 2 && !rim; dy++) for (int dx = -2; dx <= 2 && !rim; dx++) { int xx = x + dx, yy = y + dy; rim = xx >= 0 && yy >= 0 && xx < w && yy < h && out[yy * w + xx]; }
            o[i] = rim || dist(img.px[i], background) < hole ? a[i] : 1;
        }
        return o;
    }
    private static int seed(Img img, boolean[] out, int[] stack, int sp, int i, int background, float reach) {
        if (out[i] || dist(img.px[i], background) >= reach) return sp;
        out[i] = true; stack[sp] = i; return sp + 1;
    }

    // ── putting a returned picture back on the grid ───────────────────────────────────
    /** Resizes (bilinear). */
    public static Img resize(Img src, int w, int h) {
        if (src.w == w && src.h == h) return src;
        int[] out = new int[w * h];
        float sx = (float) src.w / w, sy = (float) src.h / h;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out[y * w + x] = sample(src, (x + 0.5f) * sx - 0.5f, (y + 0.5f) * sy - 0.5f);
        return new Img(out, w, h);
    }
    /** Resizes a mask (bilinear). */
    public static float[] resize(float[] m, int w, int h, int nw, int nh) {
        float[] out = new float[nw * nh];
        float sx = (float) w / nw, sy = (float) h / nh;
        for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) out[y * nw + x] = sample(m, w, h, (x + 0.5f) * sx - 0.5f, (y + 0.5f) * sy - 0.5f);
        return out;
    }
    /**
     * Where picture sits on base: picture is first resized to base's size, then the scale and shift that make its pixels (only
     * where weight > 0.5, the part it kept) match base's best are searched, coarse then fine, on small grayscale copies.
     * weight null: every pixel counts.
     */
    public static Fit register(Img base, Img picture, float[] weight) {
        Img pic = resize(picture, base.w, base.h);
        float[] wt = weight == null ? null : weight.length == base.px.length ? weight : resize(weight, picture.w, picture.h, base.w, base.h);
        int sw = 160, sh = Math.max(1, Math.round(160f * base.h / base.w));
        float[] gb = gray(resize(base, sw, sh)), gp = gray(resize(pic, sw, sh));
        float[] ws = wt == null ? null : resize(wt, base.w, base.h, sw, sh);
        double best = Double.MAX_VALUE; float bs = 1, bx = 0, by = 0;
        for (float s = 0.94f; s <= 1.061f; s += 0.02f)
            for (int dy = -8; dy <= 8; dy += 2) for (int dx = -8; dx <= 8; dx += 2) {
                double e = error(gb, gp, ws, sw, sh, s, dx, dy, 3);
                if (e < best) { best = e; bs = s; bx = dx; by = dy; }
            }
        float cs = bs, cx = bx, cy = by;
        for (float s = cs - 0.015f; s <= cs + 0.0151f; s += 0.005f)
            for (float dy = cy - 2; dy <= cy + 2; dy += 0.5f) for (float dx = cx - 2; dx <= cx + 2; dx += 0.5f) {
                double e = error(gb, gp, ws, sw, sh, s, dx, dy, 1);
                if (e < best) { best = e; bs = s; bx = dx; by = dy; }
            }
        float k = (float) base.w / sw;
        return new Fit(bs, bx * k, by * k, best);
    }
    /**
     * Where to compare a layer picture (one part alone on a key color) with the whole character when registering it: where the
     * character shows that part's own color (its visible bit, which the layer must cover) and the background just outside the
     * layer (where it must not be). Most of a back hair layer is hidden in the character behind the face, and compared there
     * the fit drifts to put its dark over what is light (third round).
     */
    public static float[] layerWeight(Img base, Img pic, float[] alpha, float[] character) {
        Img p = resize(pic, base.w, base.h);
        float[] a = alpha.length == base.px.length ? alpha : resize(alpha, pic.w, pic.h, base.w, base.h);
        long r = 0, g = 0, b = 0, n = 0;
        for (int i = 0; i < a.length; i += 3) if (a[i] > 0.9f) { int c = p.px[i]; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++; }
        if (n < 50) return a;
        int own = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        float[] near = grow(a, base.w, base.h, 6), in = grow(a, base.w, base.h, 2), w = new float[a.length]; int seen = 0;
        for (int i = 0; i < w.length; i++) {
            boolean shows = character[i] > 0.5f && in[i] > 0.5f && dist(base.px[i], own) / 1.7320508 < 22;
            boolean outside = character[i] < 0.3f && near[i] > 0.5f;
            if (shows || outside) { w[i] = 1; if (shows) seen++; }
        }
        return seen < a.length * 0.002 ? a : w;
    }
    /** The picture moved onto base's grid by fit (its own size first resized to base's). */
    public static Img place(Img picture, Fit fit, int w, int h) {
        Img pic = resize(picture, w, h);
        int[] out = new int[w * h];
        float cx = w / 2f, cy = h / 2f;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float sx = (x - fit.dx() - cx) / fit.scale() + cx, sy = (y - fit.dy() - cy) / fit.scale() + cy;
            out[y * w + x] = sample(pic, sx, sy);
        }
        return new Img(out, w, h);
    }
    /** A mask moved the same way. */
    public static float[] place(float[] mask, int mw, int mh, Fit fit, int w, int h) {
        float[] m = mw == w && mh == h ? mask : resize(mask, mw, mh, w, h);
        float[] out = new float[w * h];
        float cx = w / 2f, cy = h / 2f;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float sx = (x - fit.dx() - cx) / fit.scale() + cx, sy = (y - fit.dy() - cy) / fit.scale() + cy;
            out[y * w + x] = sample(m, w, h, sx, sy);
        }
        return out;
    }
    private static double error(float[] a, float[] b, float[] w, int sw, int sh, float s, float dx, float dy, int step) {
        double sum = 0, n = 0; float cx = sw / 2f, cy = sh / 2f;
        for (int y = 2; y < sh - 2; y += step) for (int x = 2; x < sw - 2; x += step) {
            float ww = w == null ? 1 : w[y * sw + x];
            if (ww < 0.5f) continue;
            float sx = (x - dx - cx) / s + cx, sy = (y - dy - cy) / s + cy;
            if (sx < 0 || sy < 0 || sx > sw - 1 || sy > sh - 1) { sum += 40; n++; continue; }
            sum += Math.abs(a[y * sw + x] - sample(b, sw, sh, sx, sy)); n++;
        }
        return n < 30 ? Double.MAX_VALUE : sum / n;
    }

    // ── measuring ────────────────────────────────────────────────────────────────────
    /** Mean color difference (0–255) between two same-sized pictures where mask > 0.5 (null: everywhere); NaN with too few pixels. */
    public static double difference(Img a, Img b, float[] mask) {
        double sum = 0; long n = 0;
        for (int i = 0; i < a.px.length; i += 2) {
            if (mask != null && mask[i] <= 0.5f) continue;
            sum += dist(a.px[i], b.px[i]) / 1.7320508; n++;
        }
        return n < 50 ? Double.NaN : sum / n;
    }
    /** The share of the picture where mask > 0.5. */
    public static double coverage(float[] mask) { long n = 0; for (float v : mask) if (v > 0.5f) n++; return (double) n / mask.length; }
    /** The box around mask > threshold, inside within (null: the whole picture); empty when nothing. */
    public static Box box(float[] mask, int w, int h, float threshold, Box within) {
        int l = w, t = h, r = -1, b = -1;
        int x0 = within == null ? 0 : within.left, y0 = within == null ? 0 : within.top, x1 = within == null ? w : within.right, y1 = within == null ? h : within.bottom;
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) if (mask[y * w + x] > threshold) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y; }
        return r < 0 ? new Box(0, 0, 0, 0) : new Box(l, t, r + 1, b + 1);
    }
    /** Connected blobs of mask > threshold (8-neighbour), biggest first, each as {area, left, top, right, bottom}. */
    public static List<int[]> blobs(float[] mask, int w, int h, float threshold) {
        int[] label = new int[w * h]; List<int[]> out = new ArrayList<>(); int[] stack = new int[w * h]; int next = 0;
        for (int i = 0; i < label.length; i++) {
            if (label[i] != 0 || mask[i] <= threshold) continue;
            next++; int sp = 0; stack[sp++] = i; label[i] = next;
            int area = 0, l = w, t = h, r = 0, b = 0;
            while (sp > 0) {
                int p = stack[--sp]; area++; int x = p % w, y = p / w;
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy; if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int q = ny * w + nx; if (label[q] == 0 && mask[q] > threshold) { label[q] = next; stack[sp++] = q; }
                }
            }
            out.add(new int[]{area, l, t, r + 1, b + 1});
        }
        out.sort((a, b) -> b[0] - a[0]);
        return out;
    }
    /** Where two same-sized pictures differ by more than threshold (0–255), as a 0/1 mask, inside within (null: the whole picture). */
    public static float[] changed(Img a, Img b, int threshold, Box within) {
        float[] m = new float[a.px.length];
        int x0 = within == null ? 0 : within.left, y0 = within == null ? 0 : within.top, x1 = within == null ? a.w : within.right, y1 = within == null ? a.h : within.bottom;
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            int i = y * a.w + x; if (dist(a.px[i], b.px[i]) / 1.7320508 > threshold) m[i] = 1;
        }
        return m;
    }
    /** A box-blurred copy (radius r), run twice so edges fall off smoothly. */
    public static float[] blur(float[] m, int w, int h, int r) {
        if (r <= 0) return m.clone();
        float[] a = m.clone(), t = new float[m.length];
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) { float s = 0; int n = 0;
                for (int x = -r; x < w; x++) { if (x + r < w) { s += a[y * w + x + r]; n++; } if (x - r - 1 >= 0) { s -= a[y * w + x - r - 1]; n--; } if (x >= 0) t[y * w + x] = s / n; } }
            for (int x = 0; x < w; x++) { float s = 0; int n = 0;
                for (int y = -r; y < h; y++) { if (y + r < h) { s += t[(y + r) * w + x]; n++; } if (y - r - 1 >= 0) { s -= t[(y - r - 1) * w + x]; n--; } if (y >= 0) a[y * w + x] = s / n; } }
        }
        return a;
    }
    /** Grows (positive) or shrinks (negative) a mask by r pixels, roughly: blur then re-threshold. */
    public static float[] grow(float[] m, int w, int h, int r) {
        float[] b = blur(m, w, h, Math.abs(r));
        float cut = r >= 0 ? 0.08f : 0.92f;
        for (int i = 0; i < b.length; i++) b[i] = b[i] > cut ? 1 : 0;
        return b;
    }
    /** A soft ellipse filling box (1 inside, easing to 0 at the edge over feather of its size). */
    public static float[] ellipse(int w, int h, Box box, float feather) {
        float[] m = new float[w * h];
        float rx = box.width() / 2f, ry = box.height() / 2f, cx = box.cx(), cy = box.cy();
        for (int y = Math.max(0, box.top); y < Math.min(h, box.bottom); y++) for (int x = Math.max(0, box.left); x < Math.min(w, box.right); x++) {
            float dx = (x + 0.5f - cx) / rx, dy = (y + 0.5f - cy) / ry; float d = (float) Math.sqrt(dx * dx + dy * dy);
            m[y * w + x] = 1 - smooth(1 - feather, 1, d);
        }
        return m;
    }
    /** a × b, per pixel. */
    public static float[] times(float[] a, float[] b) { float[] o = new float[a.length]; for (int i = 0; i < o.length; i++) o[i] = a[i] * b[i]; return o; }
    /** a × (1 − b), per pixel. */
    public static float[] minus(float[] a, float[] b) { float[] o = new float[a.length]; for (int i = 0; i < o.length; i++) o[i] = a[i] * (1 - b[i]); return o; }
    /** max(a, b), per pixel. */
    public static float[] max(float[] a, float[] b) { float[] o = new float[a.length]; for (int i = 0; i < o.length; i++) o[i] = Math.max(a[i], b[i]); return o; }

    /** The layer itself: color from base where shown is set (base's pixels keep every layer the same colors), from fill elsewhere
     *  (what Nano Banana painted where base had something else on top), with alpha. */
    public static Img compose(Img base, Img fill, float[] alpha, float[] shown) {
        int[] out = new int[base.px.length];
        for (int i = 0; i < out.length; i++) {
            float a = alpha[i]; if (a <= 0.004f) continue;
            float s = shown == null ? 0 : Math.min(1, Math.max(0, shown[i]));
            int c = s >= 0.999f ? base.px[i] : s <= 0.001f ? fill.px[i] : mix(fill.px[i], base.px[i], s);
            out[i] = Math.round(Math.min(1, a) * 255) << 24 | (c & 0xFFFFFF);
        }
        return new Img(out, base.w, base.h);
    }
    /** A crop of a picture. */
    public static Img crop(Img img, Box box) {
        int[] out = new int[box.width() * box.height()];
        for (int y = 0; y < box.height(); y++) System.arraycopy(img.px, (box.top + y) * img.w + box.left, out, y * box.width(), box.width());
        return new Img(out, box.width(), box.height());
    }
    /** The alpha of an ARGB picture as a mask. */
    public static float[] alpha(Img img) { float[] a = new float[img.px.length]; for (int i = 0; i < a.length; i++) a[i] = (img.px[i] >>> 24) / 255f; return a; }
    /** Near-white, low-saturation pixels: the whites of the eyes. */
    public static float[] whites(Img img, Box within) {
        float[] m = new float[img.px.length];
        for (int y = within.top; y < within.bottom; y++) for (int x = within.left; x < within.right; x++) {
            int c = img.px[y * img.w + x]; int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            m[y * img.w + x] = smooth(196, 230, mn) * (1 - smooth(22, 46, mx - mn)); // whiter and grayer than any skin
        }
        return m;
    }

    /** A copy of pic whose colors inside box are shifted so that where ring > 0.05 (the patch's soft edge) they match base's
     *  on average: a patch drawn over the face shows no lighter or darker frame. */
    public static Img matched(Img base, Img pic, float[] ring, Box box) {
        double[] sum = new double[3]; long n = 0;
        for (int y = box.top; y < box.bottom; y++) for (int x = box.left; x < box.right; x++) {
            int i = y * base.w + x; float r = ring[i];
            if (r < 0.05f || r > 0.6f) continue;
            int a = base.px[i], b = pic.px[i];
            if (dist(a, b) > 60) continue;
            sum[0] += ((a >> 16) & 255) - ((b >> 16) & 255); sum[1] += ((a >> 8) & 255) - ((b >> 8) & 255); sum[2] += (a & 255) - (b & 255); n++;
        }
        int[] out = pic.px.clone();
        if (n < 20) return new Img(out, pic.w, pic.h);
        int dr = (int) Math.round(sum[0] / n), dg = (int) Math.round(sum[1] / n), db = (int) Math.round(sum[2] / n);
        for (int y = box.top; y < box.bottom; y++) for (int x = box.left; x < box.right; x++) {
            int i = y * pic.w + x, c = out[i];
            out[i] = (c & 0xFF000000) | clamp255(((c >> 16) & 255) + dr) << 16 | clamp255(((c >> 8) & 255) + dg) << 8 | clamp255((c & 255) + db);
        }
        return new Img(out, pic.w, pic.h);
    }

    /**
     * How good a layer try is (lower is better): its kept pixels against base where both show the character, and NaN-safe
     * limits on how much it covers. 999 when it is not usable (out of [min, max]); 0 for an optional part that came back empty.
     */
    public static double layerScore(Img base, Img placed, float[] keptAlpha, float[] character, double min, double max, boolean optional) {
        double cover = coverage(keptAlpha);
        if (optional && cover < 0.0015) return 0;
        if (cover < min || cover > max) return 999;
        float[] both = new float[keptAlpha.length];
        for (int i = 0; i < both.length; i++) both[i] = keptAlpha[i] > 0.9f && character[i] > 0.9f ? 1 : 0;
        double d = difference(base, placed, both);
        return Double.isNaN(d) ? (optional ? 0 : 999) : d;
    }
    /** How good a variant try is: the colors where little changed (drift), plus a penalty when much more than a part changed. */
    public static double variantScore(Img base, Img placed) {
        double sum = 0; long n = 0, changed = 0, all = 0;
        for (int i = 0; i < base.px.length; i += 3) {
            double d = dist(base.px[i], placed.px[i]) / 1.7320508; all++;
            if (d > 45) { changed++; continue; }
            sum += d; n++;
        }
        if (n == 0) return 999;
        double share = (double) changed / all;
        return sum / n + 300 * Math.max(0, share - 0.05) + (share < 0.0004 ? 30 : 0);
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────
    public static double dist(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255), dg = ((a >> 8) & 255) - ((b >> 8) & 255), db = (a & 255) - (b & 255);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }
    static float smooth(float e0, float e1, float x) { float t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0))); return t * t * (3 - 2 * t); }
    static int clamp255(float v) { return v < 0 ? 0 : v > 255 ? 255 : Math.round(v); }
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }
    static float[] gray(Img img) { float[] g = new float[img.px.length]; for (int i = 0; i < g.length; i++) { int c = img.px[i]; g[i] = 0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255); } return g; }
    static int sample(Img img, float x, float y) {
        if (x < 0) x = 0; if (y < 0) y = 0; if (x > img.w - 1) x = img.w - 1; if (y > img.h - 1) y = img.h - 1;
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(img.w - 1, x0 + 1), y1 = Math.min(img.h - 1, y0 + 1); float fx = x - x0, fy = y - y0;
        int c00 = img.px[y0 * img.w + x0], c10 = img.px[y0 * img.w + x1], c01 = img.px[y1 * img.w + x0], c11 = img.px[y1 * img.w + x1];
        int out = 0;
        for (int s = 0; s <= 24; s += 8) {
            float v = ((c00 >>> s) & 255) * (1 - fx) * (1 - fy) + ((c10 >>> s) & 255) * fx * (1 - fy) + ((c01 >>> s) & 255) * (1 - fx) * fy + ((c11 >>> s) & 255) * fx * fy;
            out |= clamp255(v) << s;
        }
        return out;
    }
    static float sample(float[] m, int w, int h, float x, float y) {
        if (x < -0.5f || y < -0.5f || x > w - 0.5f || y > h - 0.5f) return 0;
        x = Math.max(0, Math.min(w - 1, x)); y = Math.max(0, Math.min(h - 1, y));
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1); float fx = x - x0, fy = y - y0;
        return m[y0 * w + x0] * (1 - fx) * (1 - fy) + m[y0 * w + x1] * fx * (1 - fy) + m[y1 * w + x0] * (1 - fx) * fy + m[y1 * w + x1] * fx * fy;
    }
}
