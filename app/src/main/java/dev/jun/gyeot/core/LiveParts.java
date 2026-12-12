package dev.jun.gyeot.core;

import dev.jun.gyeot.core.LiveCut.Piece;
import dev.jun.gyeot.core.LiveCut.Result;
import dev.jun.gyeot.core.LiveLayers.Box;
import dev.jun.gyeot.core.LiveLayers.Fit;
import dev.jun.gyeot.core.LiveLayers.Img;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The avatar's parts from Nano Banana 3's pictures, fourth form (준, 2026-12-11, after 0.4.903: "퀄이 너무한데… 도저히 못 쓸 정도",
 * "레이어작업은 안티그래비티 나노바나나3로 해야돼 무조건"). Every picture is one part alone on a flat key color (LiveAvatarPlan): the
 * part is that picture's own pixels where the key is not, nothing more. Nothing is found by comparing a redrawn whole picture
 * with the original, and nothing is guessed from the original when a picture is missing or wrong: measure() says a try is not
 * usable (and why), and cut() stops with Missing, naming the step to draw again. The original only says where things are
 * (registering each picture on its grid) and where the character ends (every part is kept inside its outline, so nothing
 * sticks out past the hair or the shoulders). The expression pieces (the eyes shut or smiling, each mouth shape) come from two
 * sheets drawn at their own size (0.4.906, 19 pictures down to 12): each is cut cell by cell, scaled by the sheet's own open eye
 * or closed mouth to the eyes and mouth measured from their pictures, and set on them. Pure Java: tools/LiveAvatarRegression and tools/LiveAvatarFrames run it.
 */
public final class LiveParts {
    private LiveParts() {}

    /** One step's part on the original's grid: its colors (the key taken out of its edge) and how much of each pixel it is. */
    public record Layer(Img img, float[] alpha) {}
    /** One measured try: the part, where it sat, its score (lower is better) and why it is not usable (empty when it is). */
    public record Try(Layer layer, Fit fit, double score, String why) {
        public boolean usable() { return why.isEmpty() && score < LiveAvatarPlan.BAD; }
    }
    /** A part that could not be made from the pictures: which step to draw again, and why. */
    public static final class Missing extends IllegalStateException {
        public final String step;
        public Missing(String step, String why) { super(why); this.step = step; }
    }

    // ── one try ──────────────────────────────────────────────────────────────────────
    /** How good one Nano Banana picture is for its step, and its part on base's grid. */
    public static Try measure(Img base, float[] character, LiveAvatarPlan.Step step, Img picture, int key) {
        if (step.kind() == LiveAvatarPlan.Kind.SHEET) return measureSheet(step, picture, key);
        int w = base.w(), h = base.h();
        Img sized = LiveLayers.resize(picture, w, h);
        Img pic = new Img(sized.px().clone(), w, h); // keyAlpha takes the key out of the edge pixels in place
        float[] a = LiveLayers.keyAlpha(pic, LiveLayers.KEYS[key]);
        despill(pic, a, LiveLayers.KEYS[key], w, h);
        bleed(pic, a, w, h, 4);
        double cover = LiveLayers.coverage(a);
        Fit still = new Fit(1, 0, 0, 0);
        if (step.optional() && cover < 0.0008) return new Try(new Layer(pic, new float[w * h]), still, 0, "");
        if (cover > 0.8) return new Try(new Layer(pic, a), still, 999, "배경이 키 색으로 칠해지지 않았어요");
        if (cover < step.min() * 0.5) return new Try(new Layer(pic, a), still, 999, "부위가 거의 그려지지 않았어요");
        Fit fit = step.kind() == LiveAvatarPlan.Kind.SHAPE ? still : fit(base, pic, a);
        boolean moved = fit.scale() != 1 || fit.dx() != 0 || fit.dy() != 0;
        Img placed = moved ? LiveLayers.place(pic, fit, w, h) : pic;
        float[] pa = specks(moved ? LiveLayers.place(a, w, h, fit, w, h) : a, w, h);
        // what lies outside the character's outline: none of a good part does (a bare scalp wider than the hair, a ghost arm)
        float[] inside = LiveLayers.grow(character, w, h, 6);
        double all = 0, out = 0;
        for (int i = 0; i < pa.length; i++) if (pa[i] > 0.5f) { all++; if (inside[i] < 0.5f) out++; }
        double outside = all == 0 ? 0 : out / all;
        pa = LiveLayers.times(pa, LiveLayers.blur(LiveLayers.grow(character, w, h, 2), w, h, 1));
        cover = LiveLayers.coverage(pa);
        Layer layer = new Layer(placed, pa);
        if (cover < step.min()) return new Try(layer, fit, 999, "부위가 너무 작게 그려졌어요");
        if (cover > step.max()) return new Try(layer, fit, 999, "다른 부위까지 같이 남았어요");
        double score; String why;
        switch (step.kind()) {
            case KEEP -> {
                float[] both = new float[pa.length];
                for (int i = 0; i < both.length; i++) both[i] = pa[i] > 0.9f && character[i] > 0.9f ? 1 : 0;
                double d = LiveLayers.difference(base, placed, both);
                score = (Double.isNaN(d) ? 30 : d) + outside * 300; why = "원본과 색이나 자리가 달라요";
            }
            case MAKE -> { score = 4 + outside * 300; why = "캐릭터 밖으로 삐져나왔어요"; }
            default -> {
                String shape = shapeCheck(step.key(), pa, w, h);
                if (!shape.isEmpty()) return new Try(layer, fit, 999, shape);
                score = 4 + outside * 300; why = "캐릭터 밖으로 삐져나왔어요";
            }
        }
        return new Try(layer, fit, score, score >= LiveAvatarPlan.BAD ? why : "");
    }
    /**
     * Where a part picture sits on the original: the part's own pixels matched against the original at full size, a few pixels
     * and a few percent either way (a generated edit drifts that much, no more). The difference is capped, so where the part is
     * hidden in the original (the scalp under the hair, the back hair behind the face) it weighs the same at every place and
     * only what shows decides. A picture-wide match (LiveLayers.register, at 160 px) cannot see a thin brow or a closed mouth.
     */
    static Fit fit(Img base, Img pic, float[] a) {
        int w = base.w(), h = base.h(), n = 0;
        for (float v : a) if (v > 0.9f) n++;
        if (n < 12) return new Fit(1, 0, 0, 0);
        int[] all = new int[n]; int k = 0;
        for (int i = 0; i < a.length; i++) if (a[i] > 0.9f) all[k++] = i;
        int[] coarse = every(all, 1500), fine = every(all, 6000);
        double best = Double.MAX_VALUE; float bs = 1, bx = 0, by = 0;
        float reach = Math.max(8, Math.min(w, h) * 0.03f), step = Math.max(1.5f, reach / 8);
        for (float s = 0.96f; s <= 1.0401f; s += 0.01f)
            for (float dy = -reach; dy <= reach + 0.01f; dy += step) for (float dx = -reach; dx <= reach + 0.01f; dx += step) {
                double e = cost(base, pic, coarse, s, dx, dy, w, h, best);
                if (e < best) { best = e; bs = s; bx = dx; by = dy; }
            }
        float cs = bs, cx = bx, cy = by; best = cost(base, pic, fine, bs, bx, by, w, h, Double.MAX_VALUE);
        for (float s = cs - 0.01f; s <= cs + 0.01001f; s += 0.0025f)
            for (float dy = cy - step; dy <= cy + step + 0.01f; dy += 0.5f) for (float dx = cx - step; dx <= cx + step + 0.01f; dx += 0.5f) {
                double e = cost(base, pic, fine, s, dx, dy, w, h, best);
                if (e < best) { best = e; bs = s; bx = dx; by = dy; }
            }
        return new Fit(bs, bx, by, best);
    }
    private static int[] every(int[] all, int most) {
        if (all.length <= most) return all;
        int[] out = new int[most]; double k = all.length / (double) most;
        for (int i = 0; i < most; i++) out[i] = all[(int) (i * k)];
        return out;
    }
    /** Mean capped color difference between the part's pixels and the original where the fit puts them (stops past stop). */
    private static double cost(Img base, Img pic, int[] at, float s, float dx, float dy, int w, int h, double stop) {
        float cx = w / 2f, cy = h / 2f; double sum = 0, limit = (stop - 200 * Math.abs(s - 1) - 0.08 * (Math.abs(dx) + Math.abs(dy)) * 768.0 / Math.max(w, h)) * at.length;
        for (int j = 0; j < at.length; j++) {
            int i = at[j]; float x = s * (i % w - cx) + cx + dx, y = s * (i / w - cy) + cy + dy;
            double d = x < 0 || y < 0 || x > w - 1 || y > h - 1 ? 60 : Math.min(60, LiveLayers.dist(pic.px()[i], LiveLayers.sample(base, x, y)));
            sum += d; if (sum > limit) return Double.MAX_VALUE;
        }
        // a small pull toward no move at all: where the part matches equally well in many places (a flat bare scalp mostly
        // hidden under the hair), the place it was drawn at wins
        return sum / at.length + 0.08 * (Math.abs(dx) + Math.abs(dy)) * 768.0 / Math.max(w, h) + 200 * Math.abs(s - 1);
    }
    /**
     * The key's tint taken out of the part's edge, in place: within a few pixels of the key, a pixel whose key channels stand
     * above its other channels has them taken back out (a white edge mixed with green is white again and that much see-through, not mint).
     * Only near the key, so a part's own color is left alone; the key is the one the character's colors keep farthest from.
     */
    static void despill(Img pic, float[] a, int key, int w, int h) {
        float[] keyed = new float[a.length];
        for (int i = 0; i < a.length; i++) keyed[i] = a[i] < 0.5f ? 1 : 0;
        float[] near = LiveLayers.grow(keyed, w, h, 3);
        boolean kr = ((key >> 16) & 255) > 128, kg = ((key >> 8) & 255) > 128, kb = (key & 255) > 128;
        int[] px = pic.px();
        for (int i = 0; i < px.length; i++) {
            if (near[i] < 0.5f) continue;
            int c = px[i], r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            int in = 255, out = 0;
            if (kr) in = Math.min(in, r); else out = Math.max(out, r);
            if (kg) in = Math.min(in, g); else out = Math.max(out, g);
            if (kb) in = Math.min(in, b); else out = Math.max(out, b);
            int spill = in - out; if (spill <= 0) continue;
            // the key's share of the pixel: its color is the part's mixed with that much key, so it is that much see-through
            float k = Math.min(0.95f, spill / 255f), keep = 1 - k;
            a[i] = Math.min(a[i], keep);
            int kR = (key >> 16) & 255, kG = (key >> 8) & 255, kB = key & 255;
            r = LiveLayers.clamp255((r - kR * k) / keep); g = LiveLayers.clamp255((g - kG * k) / keep); b = LiveLayers.clamp255((b - kB * k) / keep);
            px[i] = 0xFF000000 | r << 16 | g << 8 | b;
        }
    }
    /**
     * The part's own colors spread a few pixels out over the key around it, in place. Where the part is drawn over a pixel it
     * only partly covers (its soft edge, scaled or moved on the phone) the color mixed in is then its own, not the key's: no
     * green line around the whites, the lashes or the hair.
     */
    static void bleed(Img pic, float[] a, int w, int h, int passes) {
        int[] px = pic.px(); boolean[] known = new boolean[a.length];
        for (int i = 0; i < a.length; i++) known[i] = a[i] >= 0.5f;
        for (int pass = 0; pass < passes; pass++) {
            boolean[] next = known.clone(); int[] out = px.clone(); boolean any = false;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int i = y * w + x; if (known[i]) continue;
                int r = 0, g = 0, b = 0, n = 0;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int xx = x + dx, yy = y + dy; if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                    int j = yy * w + xx; if (!known[j]) continue;
                    int c = px[j]; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
                }
                if (n == 0) continue;
                out[i] = 0xFF000000 | (r / n) << 16 | (g / n) << 8 | (b / n); next[i] = true; any = true;
            }
            System.arraycopy(out, 0, px, 0, px.length); known = next;
            if (!any) break;
        }
    }
    /** Specks away from the part (a stray dot of color left on the key) taken out: blobs much smaller than the biggest. */
    static float[] specks(float[] a, int w, int h) {
        List<int[]> blobs = LiveLayers.blobs(LiveLayers.grow(LiveCut.threshold(a, 0.4f), w, h, 2), w, h, 0.5f);
        if (blobs.size() < 2) return a;
        int least = Math.max(40, Math.round(blobs.get(0)[0] * 0.02f));
        float[] keep = new float[a.length]; boolean drop = false;
        for (int[] b : blobs) {
            if (b[0] < least) { drop = true; continue; }
            Box bb = new Box(b[1], b[2], b[3], b[4]).grow(2, w, h);
            for (int y = bb.top(); y < bb.bottom(); y++) for (int x = bb.left(); x < bb.right(); x++) keep[y * w + x] = 1;
        }
        return drop ? LiveLayers.times(a, keep) : a;
    }
    /** An expression piece is whole: both eyes, side by side, or one mouth. Empty when it is. */
    static String shapeCheck(String key, float[] a, int w, int h) {
        List<int[]> blobs = LiveLayers.blobs(LiveLayers.grow(LiveCut.threshold(a, 0.4f), w, h, 2), w, h, 0.5f);
        if (blobs.isEmpty()) return "그려진 것이 없어요";
        if (key.startsWith("eyes_")) {
            if (blobs.size() < 2 || blobs.get(1)[0] < blobs.get(0)[0] * 0.3) return "두 눈이 따로 그려지지 않았어요";
            int[] p = blobs.get(0), q = blobs.get(1);
            int ph = p[4] - p[2], qh = q[4] - q[2];
            boolean apart = p[3] <= q[1] || q[3] <= p[1];
            if (!apart || Math.abs((p[2] + p[4]) - (q[2] + q[4])) / 2f > Math.max(ph, qh) * 1.5f + 8) return "두 눈의 높이나 자리가 맞지 않아요";
            return "";
        }
        long total = 0; for (int[] b : blobs) total += b[0];
        if (blobs.get(0)[0] < total * 0.6) return "입이 한 덩어리로 그려지지 않았어요";
        if (blobs.get(0)[3] - blobs.get(0)[1] > w * 0.35f) return "입이 너무 크게 그려졌어요";
        return "";
    }

    // ── the expression sheets ──────────────────────────────────────────────────────────
    /** A sheet's cells, row by row: each the box of what is drawn in it (on the sheet's own grid), or why they are not usable. */
    public record Sheet(Box[] cells, String why) {}
    /**
     * A sheet picture at its own size (not on the character's grid: the pieces are cut from it and scaled onto the measured eyes
     * and mouth). Usable when every cell holds one feature, the features keep to their cells, and their sizes agree with the
     * sheet's reference cells (the open eyes, the closed mouth).
     */
    static Try measureSheet(LiveAvatarPlan.Step step, Img picture, int key) {
        int w = picture.w(), h = picture.h();
        Img pic = new Img(picture.px().clone(), w, h);
        float[] a = LiveLayers.keyAlpha(pic, LiveLayers.KEYS[key]);
        despill(pic, a, LiveLayers.KEYS[key], w, h);
        bleed(pic, a, w, h, 4);
        Fit still = new Fit(1, 0, 0, 0);
        double cover = LiveLayers.coverage(a);
        if (cover > 0.8) return new Try(new Layer(pic, a), still, 999, "배경이 키 색으로 칠해지지 않았어요");
        if (cover < step.min()) return new Try(new Layer(pic, a), still, 999, "표정이 거의 그려지지 않았어요");
        if (cover > step.max()) return new Try(new Layer(pic, a), still, 999, "표정 말고 얼굴까지 그려졌어요");
        a = sheetSpecks(a, w, h);
        Sheet sh = sheet(step, a, w, h);
        Layer layer = new Layer(pic, a);
        return sh.why().isEmpty() ? new Try(layer, still, 4, "") : new Try(layer, still, 999, sh.why());
    }
    /** Specks on a sheet taken out: blobs far smaller than the biggest (a closed mouth is a thin line, so the bar is low). */
    static float[] sheetSpecks(float[] a, int w, int h) {
        List<int[]> blobs = LiveLayers.blobs(LiveLayers.grow(LiveCut.threshold(a, 0.4f), w, h, 1), w, h, 0.5f);
        if (blobs.size() < 2) return a;
        int least = Math.max(12, Math.round(blobs.get(0)[0] * 0.004f));
        float[] keep = new float[a.length]; boolean drop = false;
        for (int[] b : blobs) {
            if (b[0] < least) { drop = true; continue; }
            Box bb = new Box(b[1], b[2], b[3], b[4]).grow(2, w, h);
            for (int y = bb.top(); y < bb.bottom(); y++) for (int x = bb.left(); x < bb.right(); x++) keep[y * w + x] = 1;
        }
        return drop ? LiveLayers.times(a, keep) : a;
    }
    /**
     * The cells of a sheet: the drawn rows found from the gaps between them (the sheet need not be an even grid), then in each
     * row the drawn columns the same way. More bands than cells: the closest are joined (a mouth whose lips are drawn apart is
     * one); fewer: the missing cell is named by where the bands are on the even grid.
     */
    public static Sheet sheet(LiveAvatarPlan.Step step, float[] a, int w, int h) {
        int cols = LiveAvatarPlan.cols(step), rows = LiveAvatarPlan.rows(step);
        Box[] cells = new Box[cols * rows];
        float[] rowSum = new float[h];
        for (int i = 0; i < a.length; i++) if (a[i] > 0.5f) rowSum[i / w]++;
        List<int[]> rb = bands(rowSum, 1);
        if (rb.size() < rows) return new Sheet(cells, "표정이 " + rows + "줄로 그려지지 않았어요 (" + rb.size() + "줄)");
        join(rb, rows);
        for (int r = 0; r < rows; r++) {
            int y0 = rb.get(r)[0], y1 = rb.get(r)[1];
            float[] colSum = new float[w];
            for (int y = y0; y < y1; y++) for (int x = 0; x < w; x++) if (a[y * w + x] > 0.5f) colSum[x]++;
            List<int[]> cb = bands(colSum, 1);
            if (cb.size() < cols) {
                boolean[] seen = new boolean[cols];
                for (int[] b : cb) seen[Math.min(cols - 1, (b[0] + b[1]) / 2 * cols / w)] = true;
                for (int c = 0; c < cols; c++) if (!seen[c]) return new Sheet(cells, LiveAvatarPlan.cellName(step, r * cols + c) + "이 그려지지 않았어요");
                return new Sheet(cells, (r + 1) + "번째 줄의 표정이 " + cols + "개로 나뉘지 않았어요");
            }
            join(cb, cols);
            for (int c = 0; c < cols; c++) {
                int x0 = cb.get(c)[0], x1 = cb.get(c)[1], top = y1, bottom = y0;
                for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) if (a[y * w + x] > 0.5f) { top = Math.min(top, y); bottom = Math.max(bottom, y + 1); }
                if (bottom <= top) return new Sheet(cells, LiveAvatarPlan.cellName(step, r * cols + c) + "이 그려지지 않았어요");
                cells[r * cols + c] = new Box(x0, top, x1, bottom);
            }
        }
        // a whole face in a cell, not the feature alone: the cell is nearly square-filled and far bigger than the others
        String[] what = LiveAvatarPlan.cells(step);
        if ("eye_sheet".equals(step.key())) {
            Box l = cells[0], rr = cells[1];
            float ratio = Math.max(l.width(), rr.width()) / (float) Math.max(1, Math.min(l.width(), rr.width()));
            if (ratio > 1.8f) return new Sheet(cells, "두 뜬 눈의 크기가 달라요");
            for (int i = 2; i < cells.length; i++) {
                float k = cells[i].width() / (float) Math.max(1, cells[i % 2].width());
                // a shut or smiling eye is a lid line: never much taller than the open eye
                if (k < 0.45f || k > 2.2f || cells[i].height() > cells[i % 2].height() * 1.5f + 4) return new Sheet(cells, LiveAvatarPlan.cellName(step, i) + "의 크기가 뜬 눈과 맞지 않아요");
            }
            for (Box b : cells) if (b.height() > b.width() * 2.5f) return new Sheet(cells, "눈 말고 다른 것까지 그려졌어요");
        } else {
            Box closed = cells[0];
            for (int i = 1; i < cells.length; i++) {
                float k = cells[i].width() / (float) Math.max(1, closed.width());
                if (k < 0.5f || k > 6f) return new Sheet(cells, LiveAvatarPlan.cellName(step, i) + "의 크기가 다문 입과 맞지 않아요");
            }
            for (int i = 0; i < cells.length; i++) if (cells[i].height() > cells[i].width() * 2.2f) return new Sheet(cells, LiveAvatarPlan.cellName(step, i) + " 말고 다른 것까지 그려졌어요");
        }
        if (what.length != cells.length) return new Sheet(cells, "표정 칸 수가 맞지 않아요");
        return new Sheet(cells, "");
    }
    /** Runs where sum is over least, as [from, to). */
    private static List<int[]> bands(float[] sum, float least) {
        List<int[]> out = new ArrayList<>(); int start = -1;
        for (int i = 0; i <= sum.length; i++) {
            boolean on = i < sum.length && sum[i] > least;
            if (on && start < 0) start = i;
            if (!on && start >= 0) { out.add(new int[]{start, i}); start = -1; }
        }
        return out;
    }
    /** The two bands with the narrowest gap joined, until there are n. */
    private static void join(List<int[]> b, int n) {
        while (b.size() > n) {
            int best = 0, gap = Integer.MAX_VALUE;
            for (int i = 0; i + 1 < b.size(); i++) { int g = b.get(i + 1)[0] - b.get(i)[1]; if (g < gap) { gap = g; best = i; } }
            b.set(best, new int[]{b.get(best)[0], b.get(best + 1)[1]}); b.remove(best + 1);
        }
    }

    // ── the rig's parts ─────────────────────────────────────────────────────────────
    /**
     * master: the chosen character; character: how much of each pixel is it; layers: the best try of every step, by key, on
     * master's grid. Missing names the step to draw again when a part cannot be found in its picture.
     */
    public static Result cut(Img master, float[] character, Map<String, Layer> layers) {
        int w = master.w(), h = master.h();
        Result r = new Result(); r.w = w; r.h = h;
        for (LiveAvatarPlan.Step s : LiveAvatarPlan.STEPS) if (!s.optional() && layers.get(s.key()) == null) throw new Missing(s.key(), "그림이 없어요");
        Box all = LiveLayers.box(character, w, h, 0.5f, null);
        if (all.empty()) throw new IllegalStateException("캐릭터가 보이지 않아요");

        // ── where the face is: the eyes, the brows and the mouth from their own pictures ──
        Layer eyesL = layers.get("eyes"), browsL = layers.get("brows"), mouthL = layers.get("mouth"), headL = layers.get("head");
        List<Box> eyeBlobs = boxes(eyesL.alpha(), w, h, w * h * 0.00004);
        Box[] eyes = LiveCut.pair(eyeBlobs, all);
        if (eyes == null) eyes = sideBySide(eyeBlobs);
        if (eyes == null) throw new Missing("eyes", "눈 두 개를 찾지 못했어요");
        float eyeCy = (eyes[0].cy() + eyes[1].cy()) / 2, eyeDist = Math.max(4, eyes[1].cx() - eyes[0].cx());
        Box[] brows = new Box[2];
        List<Box> browBlobs = boxes(browsL.alpha(), w, h, w * h * 0.00002);
        for (int e = 0; e < 2; e++) {
            Box eye = eyes[e];
            for (Box b : browBlobs) if (b.cy() < eye.cy() && b.cy() > eye.top() - eyeDist * 0.9f && Math.abs(b.cx() - eye.cx()) < eye.width() * 0.9f
                && (brows[e] == null || LiveCut.area(b) > LiveCut.area(brows[e]))) brows[e] = b;
            if (brows[e] == null) throw new Missing("brows", "눈 위에서 눈썹을 찾지 못했어요");
        }
        Box mouth = null;
        for (Box b : boxes(mouthL.alpha(), w, h, w * h * 0.00001))
            if (b.cy() > eyeCy + eyeDist * 0.15f && b.cy() < eyeCy + eyeDist * 1.7f && b.cx() > eyes[0].cx() && b.cx() < eyes[1].cx()
                && (mouth == null || LiveCut.area(b) > LiveCut.area(mouth))) mouth = b;
        if (mouth == null) throw new Missing("mouth", "눈 아래에서 입을 찾지 못했어요");

        // ── where the head is: the bare head's own outline ──
        float[] head = headL.alpha();
        r.hcx = (eyes[0].cx() + eyes[1].cx()) / 2;
        int ey = Math.round(eyeCy), cx = Math.round(r.hcx);
        if (head[ey * w + cx] < 0.5f) throw new Missing("head", "맨얼굴 머리가 눈 자리에 없어요");
        int left = cx, right = cx;
        while (left > 0 && head[ey * w + left - 1] > 0.5f) left--;
        while (right < w - 1 && head[ey * w + right + 1] > 0.5f) right++;
        float faceHalf = (right - left) / 2f;
        if (faceHalf < eyeDist * 0.6f || faceHalf > eyeDist * 2.2f) throw new Missing("head", "맨얼굴 머리의 크기가 얼굴과 맞지 않아요");
        r.rx = faceHalf;
        int t = ey; while (t > 0 && head[(t - 1) * w + cx] > 0.5f) t--;
        if (ey - t < eyeDist * 0.4f || ey - t > eyeDist * 2.6f) throw new Missing("head", "맨얼굴 머리의 정수리가 맞지 않아요");
        r.top = t;
        r.chin = Math.max(mouth.bottom() + (mouth.cy() - eyeCy) * 0.42f, eyeCy + eyeDist * 0.9f);
        r.hcy = (r.top + r.chin) / 2; r.ry = (r.chin - r.top) / 2;
        r.neckX = r.hcx; r.neckY = r.chin + r.ry * 0.06f;
        Box torsoBox = LiveLayers.box(layers.get("torso").alpha(), w, h, 0.5f, null);
        if (torsoBox.empty() || torsoBox.top() < r.hcy) throw new Missing("torso", "몸통이 목 아래에 그려지지 않았어요");
        r.bodyCx = torsoBox.cx(); r.bottom = all.bottom();
        for (int e = 0; e < 2; e++) r.eyes[e] = new float[]{eyes[e].left(), eyes[e].top(), eyes[e].right(), eyes[e].bottom()};
        r.mouth = new float[]{mouth.left(), mouth.top(), mouth.right(), mouth.bottom()};

        // ── the back hair, each half swinging on its own (they overlap a little down the middle, so no seam shows at rest) ──
        Layer back = layers.get("hair_back");
        {
            float[] a = back.alpha(); int split = Math.round(r.hcx); float[] la = a.clone(), ra = a.clone();
            for (int i = 0; i < a.length; i++) { int x = i % w; if (x >= split + 8) la[i] = 0; if (x < split - 8) ra[i] = 0; }
            if (LiveCut.share(la, a) > 0.12 && LiveCut.share(ra, a) > 0.12) {
                LiveCut.add(r, "hair_back", 0, "", back.img(), la, LiveLayers.box(la, w, h, 0.02f, null), w, h);
                LiveCut.add(r, "hair_back", 1, "", back.img(), ra, LiveLayers.box(ra, w, h, 0.02f, null), w, h);
            } else LiveCut.add(r, "hair_back", -1, "", back.img(), a, LiveLayers.box(a, w, h, 0.02f, null), w, h);
        }
        // ── the body: the bare head and neck under the body without arms (the collar over the neck) ──
        {
            Layer torso = layers.get("torso");
            float[] ha = headL.alpha(), ta = torso.alpha(), ba = new float[w * h]; int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++) {
                float at = Math.min(1, ta[i]), ah = Math.min(1, ha[i]) * (1 - at), sum = at + ah;
                ba[i] = sum; if (sum <= 0.002f) continue;
                px[i] = LiveLayers.mix(headL.img().px()[i], torso.img().px()[i], at / sum);
            }
            Box bb = LiveLayers.box(ba, w, h, 0.02f, null).grow(2, w, h);
            LiveCut.add(r, "body", -1, "", new Img(px, w, h), ba, bb, w, h);
        }
        // ── the arms: each side's own piece, its top fading into the body's shoulder so the seam stays clean as it swings ──
        {
            Layer arms = layers.get("arms"); int cut = Math.round(r.bodyCx);
            for (int e = 0; e < 2; e++) {
                float[] m = arms.alpha().clone();
                for (int i = 0; i < m.length; i++) if ((i % w < cut) != (e == 0)) m[i] = 0;
                boolean[] hb = new boolean[m.length]; for (int i = 0; i < m.length; i++) hb[i] = m[i] > 0.5f;
                boolean[] big = LiveCut.largest(hb, w, h); float[] keep = new float[m.length]; int n = 0;
                for (int i = 0; i < m.length; i++) if (big[i]) { keep[i] = 1; n++; }
                if (n < w * h * 0.001) throw new Missing("arms", (e == 0 ? "왼쪽" : "오른쪽") + " 팔을 찾지 못했어요");
                m = LiveLayers.times(m, LiveLayers.blur(LiveLayers.grow(keep, w, h, 2), w, h, 1));
                Box ab = LiveLayers.box(m, w, h, 0.02f, null);
                int fade = Math.max(3, Math.round(ab.height() * 0.16f));
                for (int y = ab.top(); y < Math.min(h, ab.top() + fade); y++) {
                    float ft = (y - ab.top()) / (float) fade, k = ft * ft * (3 - 2 * ft);
                    for (int x = Math.max(0, ab.left()); x < Math.min(w, ab.right()); x++) m[y * w + x] *= k;
                }
                LiveCut.add(r, "arm", e, "", arms.img(), m, ab.grow(1, w, h), w, h);
            }
        }
        // ── the front hair in strands (bangs, side locks, an ahoge) ──
        Layer front = layers.get("hair_front");
        LiveCut.frontHair(r, front.img(), front.alpha(), w, h);
        r.missing.remove("ahoge"); // none to stand up is no fault

        // ── the open eyes, the brows and the closed mouth, from their own pictures ──
        for (int e = 0; e < 2; e++) {
            Box eb = eyes[e].grow(4, w, h);
            LiveCut.add(r, "eye", e, "", eyesL.img(), LiveLayers.times(eyesL.alpha(), LiveCut.rect(w, h, eyes[e].grow(3, w, h))), eb, w, h);
            Box bb = brows[e].grow(4, w, h);
            LiveCut.add(r, "brow", e, "", browsL.img(), LiveLayers.times(browsL.alpha(), LiveCut.rect(w, h, brows[e].grow(3, w, h))), bb, w, h);
        }
        LiveCut.add(r, "mouth", -1, "closed", mouthL.img(), LiveLayers.times(mouthL.alpha(), LiveCut.rect(w, h, mouth.grow(3, w, h))), mouth.grow(4, w, h), w, h);
        r.ink = LiveCut.darkest(eyesL.img(), eyesL.alpha(), eyes[0]);
        r.lip = LiveCut.darkest(mouthL.img(), mouthL.alpha(), mouth);

        // ── the whites and the irises: the white with its lids under, the iris over it, kept inside the white ──
        Layer blank = layers.get("blank_eyes"), irises = layers.get("irises");
        int[] wp = new int[w * h]; java.util.Arrays.fill(wp, 0xFFFFFFFF); Img white = new Img(wp, w, h);
        List<Piece> trio = new ArrayList<>();
        for (int e = 0; e < 2; e++) {
            Box eye = eyes[e], roi = eye.grow(Math.round(eye.height() * 0.3f) + 3, w, h);
            float[] wa = LiveLayers.times(blank.alpha(), LiveCut.rect(w, h, roi));
            float[] sclera = LiveLayers.times(LiveLayers.whites(blank.img(), roi), LiveCut.threshold(wa, 0.6f));
            float[] ia = LiveLayers.times(irises.alpha(), LiveCut.rect(w, h, eye.grow(3, w, h)));
            double area = Math.max(1, eye.width() * eye.height()), sa = LiveCut.sum(sclera, roi, w), iaSum = LiveCut.sum(ia, roi, w);
            if (LiveCut.sum(wa, roi, w) < area * 0.15) throw new Missing("blank_eyes", "빈 눈이 눈 자리에 없어요");
            if (sa < area * 0.06) throw new Missing("blank_eyes", "빈 눈에 흰자가 보이지 않아요");
            if (iaSum < area * 0.05 || iaSum > area * 0.9) throw new Missing("irises", "눈동자가 눈 자리에 맞지 않아요");
            trio.add(LiveCut.piece("eye_white", e, "", blank.img(), wa, roi, w, h));
            trio.add(LiveCut.piece("sclera", e, "", white, LiveLayers.blur(sclera, w, h, 1), roi, w, h));
            trio.add(LiveCut.piece("iris", e, "", irises.img(), ia, eye.grow(3, w, h), w, h));
        }
        r.pieces.addAll(trio);

        // ── the eyes shut and smiling, from the eye sheet: each scaled by the sheet's own open eye on that side to the eye
        // measured on the picture, and set on it (a shut lid a little below the eye's middle, where a blink closes; where it sat in
        // its cell says nothing: the model centers each piece in its cell) ──
        {
            LiveAvatarPlan.Step step = LiveAvatarPlan.step("eye_sheet");
            Layer s = layers.get("eye_sheet"); int sw = s.img().w(), shh = s.img().h();
            Sheet sh = sheet(step, s.alpha(), sw, shh);
            if (!sh.why().isEmpty()) throw new Missing("eye_sheet", sh.why());
            String[] what = LiveAvatarPlan.cells(step); int cols = LiveAvatarPlan.cols(step);
            for (int i = 0; i < what.length; i++) {
                if ("open".equals(what[i])) continue;
                int e = i % cols; Box eye = eyes[e], ref = sh.cells()[e], piece = sh.cells()[i];
                float scale = Math.max(0.2f, Math.min(5f, eye.width() / (float) Math.max(1, ref.width())));
                float x = eye.cx(), y = eye.cy() + eye.height() * ("closed".equals(what[i]) ? 0.15f : 0.05f);
                r.pieces.add(moved("closed".equals(what[i]) ? "eye_closed" : "eye_smile", e, "", s, piece.grow(2, sw, shh), scale, x, y, w, h));
            }
        }
        // ── each mouth shape, from the mouth sheet: scaled by the sheet's own closed mouth to the mouth measured on the picture,
        // set on it with its top kept near the closed mouth's (a mouth opens downward) ──
        {
            LiveAvatarPlan.Step step = LiveAvatarPlan.step("mouth_sheet");
            Layer s = layers.get("mouth_sheet"); int sw = s.img().w(), shh = s.img().h();
            Sheet sh = sheet(step, s.alpha(), sw, shh);
            if (!sh.why().isEmpty()) throw new Missing("mouth_sheet", sh.why());
            String[] what = LiveAvatarPlan.cells(step);
            Box ref = sh.cells()[0];
            float scale = Math.max(0.2f, Math.min(5f, mouth.width() / (float) Math.max(1, ref.width())));
            for (int i = 1; i < what.length; i++) {
                Box piece = sh.cells()[i];
                float hh = piece.height() * scale;
                float x = mouth.cx(), y = mouth.cy() + 0.25f * (hh - mouth.height());
                Piece p = moved("mouth", -1, what[i], s, piece.grow(2, sw, shh), scale, x, y, w, h);
                r.pieces.add(p);
                LiveCut.splitMouth(r, p);
            }
        }
        return r;
    }

    /** The blobs of a part's alpha (grown a little, so a lid line and its lashes are one), biggest first, at least least px. */
    static List<Box> boxes(float[] a, int w, int h, double least) {
        List<Box> out = new ArrayList<>();
        for (int[] b : LiveLayers.blobs(LiveLayers.grow(LiveCut.threshold(a, 0.4f), w, h, 2), w, h, 0.5f)) if (b[0] >= least) out.add(new Box(b[1], b[2], b[3], b[4]));
        return out;
    }
    /** Two blobs side by side at about one height (closed or flat eyes that LiveCut.pair takes for brows): the two biggest. */
    static Box[] sideBySide(List<Box> blobs) {
        if (blobs.size() < 2) return null;
        Box a = blobs.get(0), b = blobs.get(1);
        if (LiveCut.area(b) * 3 < LiveCut.area(a) || !(a.right() <= b.left() || b.right() <= a.left())) return null;
        if (Math.abs(a.cy() - b.cy()) > Math.max(a.height(), b.height()) * 1.2f + 6) return null;
        return a.cx() < b.cx() ? new Box[]{a, b} : new Box[]{b, a};
    }
    /** A piece of a layer (inside from) scaled by scale about its center and set with its center at cx, cy. */
    static Piece moved(String role, int side, String shape, Layer src, Box from, float scale, float cx, float cy, int w, int h) {
        int bw = Math.max(1, Math.round(from.width() * scale)), bh = Math.max(1, Math.round(from.height() * scale));
        int left = Math.round(cx - bw / 2f), top = Math.round(cy - bh / 2f);
        left = Math.max(0, Math.min(w - bw, left)); top = Math.max(0, Math.min(h - bh, top));
        int[] px = new int[bw * bh];
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            float sx = from.left() + (x + 0.5f) / scale - 0.5f, sy = from.top() + (y + 0.5f) / scale - 0.5f;
            if (sx < from.left() - 0.5f || sy < from.top() - 0.5f || sx > from.right() - 0.5f || sy > from.bottom() - 0.5f) continue;
            float a = Math.min(1, LiveLayers.sample(src.alpha(), src.img().w(), src.img().h(), sx, sy));
            if (a <= 0.004f) continue;
            px[y * bw + x] = Math.round(a * 255) << 24 | (LiveLayers.sample(src.img(), sx, sy) & 0xFFFFFF);
        }
        return new Piece(role, side, shape, new Img(px, bw, bh), new Box(left, top, left + bw, top + bh));
    }
}
