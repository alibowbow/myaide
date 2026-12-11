package dev.jun.gyeot.core;

import dev.jun.gyeot.core.LiveLayers.Box;
import dev.jun.gyeot.core.LiveLayers.Img;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuts the chosen character into the rig's parts (LiveRig), from the original and the pictures Nano Banana made of it
 * (LiveAvatarPlan, each already moved onto the original's grid). The original stays the truth for everything it shows: the
 * front hair is the original's pixels where the bald picture differs, the open eyes, brows and the closed mouth are its pixels
 * where the faceless picture differs; what is under them (the forehead under the bangs, the skin under the eyes) comes from the
 * bald and faceless pictures. Each eye or mouth picture gives only what differs from that bare skin, so a shut eye or an open
 * mouth is drawn on the face with no box around it. Pure Java: tools/LiveAvatarFrames and LiveAvatarRegression run it on a
 * drawn test character.
 */
public final class LiveCut {
    private LiveCut() {}
    /** For tools/LiveAvatarFrames: sees the masks as they are made (null in the app). */
    static java.util.function.BiConsumer<String, float[]> look;
    private static void look(String name, float[] m) { if (look != null && m != null) look.accept(name, m); }

    /** A cut part: its role (LiveRig), side (0 the picture's left, 1 its right, -1 none), shape, picture (the box's size) and box. */
    public record Piece(String role, int side, String shape, Img img, Box box) {}

    public static final class Result {
        public final List<Piece> pieces = new ArrayList<>();
        public int w, h; public float hcx, hcy, rx, ry, top, chin, neckX, neckY, bodyCx, bottom;
        public final float[][] eyes = new float[2][]; public float[] mouth;
        public int ink = 0xFF3A2A30, lip = 0xFFC45C6A;
        /** What could not be made (for the screen: which parts move less). */
        public final List<String> missing = new ArrayList<>();
        public LiveRig rig(Map<Piece, String> files) {
            List<LiveRig.Part> parts = new ArrayList<>();
            for (Piece p : pieces) parts.add(new LiveRig.Part(p.role, p.side, p.shape, files.getOrDefault(p, ""), p.box.left(), p.box.top(), p.box.width(), p.box.height()));
            return new LiveRig(w, h, hcx, hcy, rx, ry, top, chin, neckX, neckY, bodyCx, bottom, eyes, mouth, ink, lip, parts);
        }
    }

    /**
     * master: the chosen character; character: how much of each pixel is it (from the background, or the cut layer); pictures:
     * the Nano Banana pictures by step key (LiveAvatarPlan), on master's grid; hairBack and its alpha: the back hair alone.
     */
    public static Result cut(Img master, float[] character, Map<String, Img> pictures, Img hairBack, float[] hairBackAlpha, float[] hairFrontAlpha) {
        int w = master.w(), h = master.h();
        Result r = new Result(); r.w = w; r.h = h;
        Box all = LiveLayers.box(character, w, h, 0.5f, null);
        if (all.empty()) throw new IllegalStateException("캐릭터가 보이지 않아요");
        // the edge pixels hold some of the background's gray: taken out, so no light rim shows on the app's own background
        master = unmixed(master, character, LiveLayers.corner(master));
        // ── the hair: what the bald picture took away ──
        Img bald = pictures.get("bald");
        float[] hair = null, bodyAlpha = character;
        if (bald != null) {
            float[] baldAlpha = LiveLayers.times(LiveLayers.backgroundAlpha(bald, LiveLayers.corner(bald)), LiveLayers.grow(character, w, h, 2));
            bald = unmixed(bald, baldAlpha, LiveLayers.corner(bald));
            float[] d = soft(master, bald, 24, 58, null);
            float[] hm = new float[w * h];
            for (int i = 0; i < hm.length; i++) hm[i] = Math.max(d[i], 1 - baldAlpha[i]) * character[i];
            hm = keepNear(clean(hm, w, h, 2), w, h, new Box(all.left(), all.top(), all.right(), Math.round(all.top() + all.height() * 0.45f)), 0.0012);
            look("hair_raw_d", d); look("hair_baldAlpha", baldAlpha); look("hair", hm);
            double share = share(hm, character);
            if (share > 0.01 && share < 0.65) { hair = LiveLayers.blur(hm, w, h, 1); bodyAlpha = baldAlpha; }
            else r.missing.add("hair");
        } else r.missing.add("hair");
        float[] hairHard = hair == null ? new float[w * h] : LiveLayers.grow(threshold(hair, 0.5f), w, h, 1);
        Img under = bald != null && hair != null ? bald : master;
        // the face as it is under the hair: the original where no hair covers it, the bald picture where hair did (a brow or an
        // eye's corner under the bangs is whole here, so it can be drawn over them and blink whole)
        Img face = master;
        if (under != master) { int[] fp = master.px().clone(); for (int i = 0; i < fp.length; i++) if (hair[i] > 0.06f) fp[i] = under.px()[i]; face = new Img(fp, w, h); }

        // ── the face's features: what the faceless picture took away ──
        Img faceless = pictures.get("faceless");
        Box search = new Box(all.left(), all.top(), all.right(), Math.round(all.top() + all.height() * 0.62f));
        float[] features = null;
        if (faceless != null) {
            Img fl = shifted(master, faceless, search, hairHard, w, h);
            // where hair covers the face the faceless picture still has the hair: there the features are found below (brows)
            float[] f = LiveLayers.times(soft(master, fl, 13, 38, search), LiveLayers.minus(character, LiveLayers.grow(hairHard, w, h, 4)));
            double share = share(f, character);
            if (share > 0.0008 && share < 0.1) features = whole(clean(f, w, h, 1), w, h, 4); else r.missing.add("features");
        } else r.missing.add("features");
        look("features", features);
        List<Box> blobs = new ArrayList<>();
        if (features != null) for (int[] b : LiveLayers.blobs(LiveLayers.grow(threshold(features, 0.5f), w, h, 3), w, h, 0.5f))
            if (b[0] >= w * h * 0.00004) blobs.add(new Box(b[1], b[2], b[3], b[4]));
        Box[] eyes = pair(blobs, all);
        if (eyes == null) eyes = changedPair(master, pictures.get("eyes_closed"), search, w, h, all);
        if (eyes == null) eyes = guessEyes(all);
        Box mouth = null, browL = null, browR = null;
        float eyeCy = (eyes[0].cy() + eyes[1].cy()) / 2, eyeDist = Math.max(4, eyes[1].cx() - eyes[0].cx());
        for (Box b : blobs) {
            if (b == eyes[0] || b == eyes[1]) continue;
            boolean below = b.cy() > Math.max(eyes[0].bottom(), eyes[1].bottom()) + eyeDist * 0.1f && b.cy() < eyeCy + eyeDist * 1.6f;
            boolean between = b.cx() > eyes[0].cx() - eyeDist * 0.1f && b.cx() < eyes[1].cx() + eyeDist * 0.1f;
            if (below && between && b.width() > eyeDist * 0.08f && (mouth == null || b.cy() > mouth.cy() && b.width() >= mouth.width() * 0.5f || area(b) > area(mouth) * 2)) mouth = b;
            for (int e = 0; e < 2; e++) {
                Box eye = eyes[e];
                boolean above = b.cy() < eye.top() + eye.height() * 0.2f && b.cy() > eye.top() - eyeDist * 0.7f && Math.abs(b.cx() - eye.cx()) < eye.width() * 0.8f;
                if (above && b.width() > eye.width() * 0.4f) { if (e == 0 && (browL == null || area(b) > area(browL))) browL = b; if (e == 1 && (browR == null || area(b) > area(browR))) browR = b; }
            }
        }
        // ── brows under the bangs: in the bald picture, what is not skin in the band above each eye ──
        if (features != null && face != master) {
            float[] more = new float[w * h];
            for (int e = 0; e < 2; e++) {
                Box eye = eyes[e];
                Box band = new Box(Math.round(eye.left() - eye.width() * 0.2f), Math.round(eye.top() - eyeDist * 0.75f), Math.round(eye.right() + eye.width() * 0.2f), Math.round(eye.top() + eye.height() * 0.1f)).grow(0, w, h);
                Box cheek = new Box(eye.left(), eye.bottom() + 2, eye.right(), Math.round(eye.bottom() + 2 + eye.height() * 0.5f)).grow(0, w, h);
                int skin = median(base0(face, cheek, features, w));
                float[] m = new float[w * h];
                for (int y = band.top(); y < band.bottom(); y++) for (int x = band.left(); x < band.right(); x++) { int i = y * w + x; m[i] = LiveLayers.smooth(30, 70, (float) (LiveLayers.dist(face.px()[i], skin) / 1.7320508)) * character[i]; }
                List<int[]> found = LiveLayers.blobs(LiveLayers.grow(threshold(m, 0.5f), w, h, 1), w, h, 0.5f);
                int[] best = null;
                for (int[] b : found) if (b[3] - b[1] > eye.width() * 0.4f && b[4] - b[2] < (b[3] - b[1]) * 0.8f && (best == null || b[0] > best[0])) best = b;
                if (best == null) continue;
                Box bb = new Box(best[1], best[2], best[3], best[4]);
                float[] keep = LiveLayers.times(m, rect(w, h, bb.grow(1, w, h)));
                more = LiveLayers.max(more, keep);
                Box merged = e == 0 ? browL : browR;
                merged = merged == null ? bb : new Box(Math.min(merged.left(), bb.left()), Math.min(merged.top(), bb.top()), Math.max(merged.right(), bb.right()), Math.max(merged.bottom(), bb.bottom()));
                if (e == 0) browL = merged; else browR = merged;
            }
            features = LiveLayers.max(features, more);
        }
        if (mouth == null) mouth = changedOne(master, pictures.get("mouth_a"), new Box(Math.round(eyes[0].cx()), Math.round(eyeCy + eyeDist * 0.3f), Math.round(eyes[1].cx()), Math.min(h, Math.round(eyeCy + eyeDist * 1.6f))), w, h);
        if (mouth == null) { float my = eyeCy + eyeDist * 0.85f, mw = eyeDist * 0.35f; mouth = new Box(Math.round((eyes[0].cx() + eyes[1].cx()) / 2 - mw / 2), Math.round(my - mw * 0.2f), Math.round((eyes[0].cx() + eyes[1].cx()) / 2 + mw / 2), Math.round(my + mw * 0.2f)); }

        // ── where the head is ──
        float[] silhouette = bald != null && hair != null ? bodyAlpha : character;
        r.hcx = (eyes[0].cx() + eyes[1].cx()) / 2;
        int ey = Math.round(eyeCy), cx = Math.round(r.hcx);
        int left = cx, right = cx;
        while (left > 0 && silhouette[ey * w + left - 1] > 0.5f) left--;
        while (right < w - 1 && silhouette[ey * w + right + 1] > 0.5f) right++;
        float faceHalf = (right - left) / 2f;
        r.rx = faceHalf > eyeDist * 0.7f && faceHalf < eyeDist * 1.7f ? faceHalf : eyeDist * 1.05f;
        int t = ey; while (t > 0 && silhouette[(t - 1) * w + cx] > 0.5f) t--;
        r.top = ey - t > eyeDist * 0.5f && ey - t < eyeDist * 2.2f ? t : eyeCy - eyeDist * 1.1f;
        r.chin = Math.max(mouth.bottom() + (mouth.cy() - eyeCy) * 0.42f, eyeCy + eyeDist * 0.9f);
        r.hcy = (r.top + r.chin) / 2; r.ry = (r.chin - r.top) / 2;
        r.neckX = r.hcx; r.neckY = r.chin + r.ry * 0.06f;
        r.bodyCx = all.cx(); r.bottom = all.bottom();
        for (int e = 0; e < 2; e++) r.eyes[e] = new float[]{eyes[e].left(), eyes[e].top(), eyes[e].right(), eyes[e].bottom()};
        r.mouth = new float[]{mouth.left(), mouth.top(), mouth.right(), mouth.bottom()};

        // ── the bare head and body: bald (or the original), with the faceless skin where the features were ──
        Img base = under;
        List<Box> taken = new ArrayList<>();
        if (features != null) {
            taken.add(eyes[0]); taken.add(eyes[1]); taken.add(mouth); if (browL != null) taken.add(browL); if (browR != null) taken.add(browR);
            int[] px = under.px().clone();
            float[] grown = LiveLayers.blur(LiveLayers.grow(threshold(features, 0.4f), w, h, 4), w, h, 2), around = LiveLayers.grow(threshold(features, 0.4f), w, h, 6);
            for (Box b : taken) {
                Box roi = b.grow(Math.round(Math.max(b.width(), b.height()) * 0.35f) + 4, w, h);
                float[] ring = LiveLayers.minus(LiveLayers.minus(rect(w, h, roi), around), hairHard);
                Img skin = matchedTo(under, faceless, ring, roi);
                int plain = median(base0(under, roi, LiveLayers.max(around, hairHard), w));
                for (int y = roi.top(); y < roi.bottom(); y++) for (int x = roi.left(); x < roi.right(); x++) {
                    int i = y * w + x; if (grown[i] <= 0.003f) continue;
                    // the faceless picture's skin, or plain skin where its hair still covers the spot (a brow under the bangs)
                    int fill = hairHard[i] > 0.5f ? plain : skin.px()[i];
                    px[i] = LiveLayers.mix(px[i], fill, Math.min(1, grown[i]));
                }
            }
            base = new Img(px, w, h);
        }
        add(r, "body", -1, "", base, bodyAlpha, all.grow(2, w, h), w, h);
        // ── the hair, front and back: the front hair picture (bangs and side locks alone) says which hair is in front of the face;
        //    the rest of the hair the original shows is the back hair, with the back hair picture's for what the head hides ──
        float[] front = hair, back = null;
        if (hair != null) {
            float[] fa = null;
            if (hairFrontAlpha != null) {
                float[] f = LiveLayers.times(hair, LiveLayers.blur(LiveLayers.grow(threshold(hairFrontAlpha, 0.5f), w, h, 3), w, h, 2));
                double sf = share(f, hair);
                if (sf > 0.15 && sf < 0.98) fa = f; else r.missing.add("hair_front_picture");
            }
            if (fa == null) { // no picture: the hair near the face is the front, what hangs wide or low is the back
                Box near = new Box(Math.round(r.hcx - r.rx * 1.2f), Math.round(r.top - r.ry * 0.5f), Math.round(r.hcx + r.rx * 1.2f), Math.round(r.chin + r.ry * 0.3f));
                fa = LiveLayers.times(hair, LiveLayers.ellipse(w, h, near, 0.12f));
            }
            front = fa;
            back = clean(LiveLayers.minus(hair, threshold(fa, 0.5f)), w, h, 2);
            if (share(back, character) < 0.004) back = null;
        }
        {
            float[] a = null; Img colors = hairBack;
            if (hairBack != null && hairBackAlpha != null) {
                a = keepNear(LiveLayers.times(hairBackAlpha, LiveLayers.grow(character, w, h, 24)), w, h, new Box(all.left(), all.top(), all.right(), Math.round(r.chin)), 0.002);
                if (share(a, character) <= 0.01) a = null;
            }
            if (back != null) {
                // the original's back hair well inside its edge (where it meets the face or the background its pixels are mixed);
                // the edges are the back hair picture's, when there is one
                float[] core = a != null ? LiveLayers.times(back, LiveLayers.grow(threshold(back, 0.5f), w, h, -2)) : back;
                int[] px = (a != null ? hairBack : master).px().clone();
                for (int i = 0; i < px.length; i++) if (core[i] > 0.02f) px[i] = a != null ? LiveLayers.mix(px[i], master.px()[i], Math.min(1, core[i])) : master.px()[i];
                colors = new Img(px, w, h);
                a = a == null ? back : LiveLayers.max(a, core);
            }
            if (a != null) add(r, "hair_back", -1, "", colors, a, LiveLayers.box(a, w, h, 0.02f, null), w, h); else r.missing.add("hair_back");
        }
        // ── the front hair: the original's pixels ──
        if (front != null) add(r, "hair_front", -1, "", master, front, LiveLayers.box(front, w, h, 0.02f, null), w, h);

        // ── features of the original ──
        if (features != null) {
            float[] fm = LiveLayers.blur(LiveLayers.grow(threshold(features, 0.45f), w, h, 1), w, h, 1);
            for (int e = 0; e < 2; e++) add(r, "eye", e, "", face, LiveLayers.times(fm, rect(w, h, eyes[e].grow(3, w, h))), eyes[e].grow(4, w, h), w, h);
            Box[] brows = {browL, browR};
            for (int e = 0; e < 2; e++) if (brows[e] != null) add(r, "brow", e, "", face, LiveLayers.times(fm, rect(w, h, brows[e].grow(3, w, h))), brows[e].grow(4, w, h), w, h);
            add(r, "mouth", -1, "closed", face, LiveLayers.times(fm, rect(w, h, mouth.grow(3, w, h))), mouth.grow(4, w, h), w, h);
            r.ink = darkest(face, fm, eyes[0]);
            r.lip = darkest(face, fm, mouth);
        }
        // ── the eyes' other states: only what differs from bare skin (the front hair is drawn over them anyway) ──
        boolean bare = features != null;
        float[] notHair = new float[w * h]; for (int i = 0; i < notHair.length; i++) notHair[i] = 1 - hairHard[i];
        for (String key : new String[]{"eyes_closed", "eyes_smile"}) {
            Img pic = pictures.get(key); if (pic == null) continue;
            String role = "eyes_closed".equals(key) ? "eye_closed" : "eye_smile";
            for (int e = 0; e < 2; e++) {
                Box eye = eyes[e];
                Box roi = new Box(Math.round(eye.left() - eye.width() * 0.3f), Math.round(eye.top() - eye.height() * 0.5f), Math.round(eye.right() + eye.width() * 0.3f), Math.round(eye.bottom() + eye.height() * 0.8f)).grow(0, w, h);
                Piece p = state(r, role, e, "", face, base, pic, roi, eye, bare, 0.08, notHair, w, h);
                if (p == null) r.missing.add(role + e);
            }
        }
        // ── the eyes' whites and irises (the blank-eyed picture) ──
        Img blank = pictures.get("blank_eyes");
        if (blank != null && bare) {
            List<Piece> trio = new ArrayList<>();
            for (int e = 0; e < 2; e++) {
                Box eye = eyes[e], roi = eye.grow(Math.round(eye.height() * 0.4f) + 3, w, h);
                Img b = shifted(face, blank, roi, LiveLayers.grow(threshold(features, 0.4f), w, h, 2), w, h);
                // the white differs little from the skin: the change is taken softly, its gaps closed and filled
                float[] white = LiveLayers.times(LiveLayers.times(whole(LiveLayers.times(soft(b, base, 12, 36, roi), rect(w, h, roi)), w, h, 3), LiveLayers.ellipse(w, h, roi.grow(4, w, h), 0.2f)), notHair);
                float[] sclera = LiveLayers.times(LiveLayers.whites(b, roi), white);
                float[] iris = LiveLayers.times(soft(face, b, 26, 64, roi), LiveLayers.times(rect(w, h, eye.grow(2, w, h)), threshold(features, 0.3f)));
                double eyeArea = Math.max(1, eye.width() * eye.height()), sArea = sum(sclera, roi, w), iArea = sum(iris, roi, w);
                if (sArea < eyeArea * 0.08 || iArea < eyeArea * 0.06 || iArea > eyeArea * 0.8) { trio.clear(); break; }
                trio.add(piece("eye_white", e, "", b, LiveLayers.blur(white, w, h, 1), roi, w, h));
                trio.add(piece("sclera", e, "", whiteImg(w, h), LiveLayers.blur(sclera, w, h, 1), roi, w, h));
                trio.add(piece("iris", e, "", face, LiveLayers.blur(iris, w, h, 1), eye.grow(3, w, h), w, h));
            }
            if (trio.size() == 6) r.pieces.addAll(trio); else r.missing.add("iris");
        }
        // ── the mouth's shapes ──
        for (String m : new String[]{"a", "i", "u", "e", "o", "smile", "frown"}) {
            Img pic = pictures.get("mouth_" + m); if (pic == null) continue;
            Box roi = new Box(Math.round(mouth.left() - mouth.width() * 0.6f), Math.round(mouth.top() - mouth.height() * 1.2f - eyeDist * 0.06f), Math.round(mouth.right() + mouth.width() * 0.6f), Math.round(mouth.bottom() + mouth.height() * 2 + eyeDist * 0.3f)).grow(0, w, h);
            if (state(r, "mouth", -1, m, face, base, pic, roi, mouth, bare, 0.05, notHair, w, h) == null) r.missing.add("mouth_" + m);
        }
        return r;
    }

    /** One state of an eye or the mouth from its picture: what differs from the bare skin, near the feature, kept when it is enough. */
    private static Piece state(Result r, String role, int side, String shape, Img master, Img base, Img pic, Box roi, Box feature, boolean bare, double least, float[] notHair, int w, int h) {
        Img b = shifted(master, pic, roi, LiveLayers.grow(rect(w, h, feature), w, h, 3), w, h);
        float[] a;
        if (bare) {
            a = LiveLayers.times(LiveLayers.times(soft(b, base, 20, 50, roi), LiveLayers.ellipse(w, h, roi, 0.25f)), notHair);
            a = clean(a, w, h, 1);
            a = LiveLayers.blur(LiveLayers.grow(threshold(a, 0.45f), w, h, 1), w, h, 1);
        } else { // no bare skin to compare with: the whole patch, its edge eased and its colors matched to the face
            float[] ring = LiveLayers.ellipse(w, h, roi, 0.4f);
            b = LiveLayers.matched(master, b, ring, roi);
            a = ring;
        }
        double area = sum(a, roi, w), want = Math.max(1, feature.width() * feature.height()) * least;
        if (area < want) return null;
        Box box = LiveLayers.box(a, w, h, 0.02f, roi); if (box.empty()) return null;
        Piece p = piece(role, side, shape, b, a, box.grow(1, w, h), w, h);
        r.pieces.add(p);
        return p;
    }

    private static void add(Result r, String role, int side, String shape, Img src, float[] alpha, Box box, int w, int h) {
        if (box.empty()) return;
        r.pieces.add(piece(role, side, shape, src, alpha, box, w, h));
    }
    private static Piece piece(String role, int side, String shape, Img src, float[] alpha, Box box, int w, int h) {
        int bw = box.width(), bh = box.height(); int[] px = new int[bw * bh];
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            int i = (box.top() + y) * w + box.left() + x; float a = Math.min(1, alpha[i]);
            if (a > 0.004f) px[y * bw + x] = Math.round(a * 255) << 24 | (src.px()[i] & 0xFFFFFF);
        }
        return new Piece(role, side, shape, new Img(px, bw, bh), box);
    }

    // ── finding the eyes and mouth ───────────────────────────────────────────────────
    /** The two eyes among the blobs: the biggest pair side by side, alike in size and height, in the upper half of the character. */
    static Box[] pair(List<Box> blobs, Box all) {
        Box[] best = null; double bestScore = 0;
        for (int i = 0; i < blobs.size(); i++) for (int j = 0; j < blobs.size(); j++) {
            Box a = blobs.get(i), b = blobs.get(j);
            if (a.cx() >= b.cx()) continue;
            float hgt = Math.max(a.height(), b.height()), wid = Math.max(a.width(), b.width());
            double ra = (double) area(a) / Math.max(1, area(b));
            if (ra > 2.6 || ra < 1 / 2.6) continue;
            if (Math.abs(a.cy() - b.cy()) > hgt * 0.6f) continue;
            float gap = b.left() - a.right();
            if (gap < Math.max(2, wid * 0.06f) || gap > wid * 4) continue;
            if (a.width() < all.width() * 0.025f || a.width() > all.width() * 0.4f) continue;
            if (a.height() < a.width() * 0.2f) continue; // flat: a brow or a mouth line
            double score = area(a) + area(b) - Math.abs(a.cy() - b.cy()) * wid;
            if (score > bestScore) { bestScore = score; best = new Box[]{a, b}; }
        }
        return best;
    }
    private static Box[] changedPair(Img master, Img pic, Box search, int w, int h, Box all) {
        if (pic == null) return null;
        List<Box> blobs = new ArrayList<>();
        for (int[] b : LiveLayers.blobs(LiveLayers.grow(LiveLayers.changed(master, pic, 38, search), w, h, 3), w, h, 0.5f)) if (b[0] >= w * h * 0.00004) blobs.add(new Box(b[1], b[2], b[3], b[4]));
        return pair(blobs, all);
    }
    private static Box changedOne(Img master, Img pic, Box search, int w, int h) {
        if (pic == null || search.empty()) return null;
        List<int[]> blobs = LiveLayers.blobs(LiveLayers.grow(LiveLayers.changed(master, pic, 38, search), w, h, 2), w, h, 0.5f);
        if (blobs.isEmpty() || blobs.get(0)[0] < w * h * 0.00004) return null;
        int[] b = blobs.get(0); return new Box(b[1], b[2], b[3], b[4]);
    }
    private static Box[] guessEyes(Box all) {
        float cx = all.cx(), fw = all.width() * 0.42f, y = all.top() + all.height() * 0.24f, ew = fw * 0.2f, eh = ew * 0.75f;
        return new Box[]{new Box(Math.round(cx - fw * 0.3f - ew / 2), Math.round(y - eh / 2), Math.round(cx - fw * 0.3f + ew / 2), Math.round(y + eh / 2)),
            new Box(Math.round(cx + fw * 0.3f - ew / 2), Math.round(y - eh / 2), Math.round(cx + fw * 0.3f + ew / 2), Math.round(y + eh / 2))};
    }

    // ── masks ────────────────────────────────────────────────────────────────────────
    /** How much two pictures differ per pixel, 0 below lo and 1 above hi (0–255 color distance), inside within (null: all). */
    static float[] soft(Img a, Img b, float lo, float hi, Box within) {
        int w = a.w(); float[] m = new float[a.px().length];
        int x0 = within == null ? 0 : within.left(), y0 = within == null ? 0 : within.top(), x1 = within == null ? w : within.right(), y1 = within == null ? a.h() : within.bottom();
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) { int i = y * w + x; m[i] = LiveLayers.smooth(lo, hi, (float) (LiveLayers.dist(a.px()[i], b.px()[i]) / 1.7320508)); }
        return m;
    }
    /** Small specks and thin threads taken out (shrunk then grown back by r), the rest kept as it was. */
    static float[] clean(float[] m, int w, int h, int r) {
        float[] opened = LiveLayers.grow(LiveLayers.grow(threshold(m, 0.5f), w, h, -r), w, h, r + 1);
        return LiveLayers.times(m, opened);
    }
    /** Only the blobs that reach into near and are big enough (share of the picture). */
    static float[] keepNear(float[] m, int w, int h, Box near, double least) {
        float[] hard = threshold(m, 0.35f);
        int[] label = new int[w * h]; int[] stack = new int[w * h]; float[] keep = new float[w * h]; int next = 0;
        for (int s = 0; s < label.length; s++) {
            if (label[s] != 0 || hard[s] < 0.5f) continue;
            next++; int sp = 0; stack[sp++] = s; label[s] = next; List<Integer> members = new ArrayList<>(); boolean touches = false;
            while (sp > 0) {
                int p = stack[--sp]; members.add(p); int x = p % w, y = p / w;
                if (x >= near.left() && x < near.right() && y >= near.top() && y < near.bottom()) touches = true;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy; if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int q = ny * w + nx; if (label[q] == 0 && hard[q] >= 0.5f) { label[q] = next; stack[sp++] = q; }
                }
            }
            if (touches && members.size() >= w * h * least) for (int p : members) keep[p] = 1;
        }
        return LiveLayers.times(m, LiveLayers.grow(keep, w, h, 2));
    }
    /**
     * A feature whole: the soft mask, with each feature's gaps closed (grown then shrunk by r) and what it rings filled in, so
     * an eye's white, which differs little from the skin, comes with its iris and lashes as one part.
     */
    static float[] whole(float[] m, int w, int h, int r) {
        float[] closed = LiveLayers.grow(LiveLayers.grow(threshold(m, 0.5f), w, h, r), w, h, -r);
        boolean[] out = new boolean[w * h]; int[] stack = new int[w * h]; int sp = 0;
        for (int i = 0; i < w * h; i++) { int x = i % w, y = i / w; if ((x == 0 || y == 0 || x == w - 1 || y == h - 1) && closed[i] < 0.5f) { out[i] = true; stack[sp++] = i; } }
        while (sp > 0) {
            int p = stack[--sp], x = p % w, y = p / w;
            int[] next = {x > 0 ? p - 1 : -1, x < w - 1 ? p + 1 : -1, y > 0 ? p - w : -1, y < h - 1 ? p + w : -1};
            for (int q : next) if (q >= 0 && !out[q] && closed[q] < 0.5f) { out[q] = true; stack[sp++] = q; }
        }
        float[] o = new float[w * h];
        for (int i = 0; i < o.length; i++) o[i] = out[i] ? m[i] : Math.max(m[i], 1);
        return LiveLayers.max(m, LiveLayers.blur(o, w, h, 1));
    }
    static float[] threshold(float[] m, float t) { float[] o = new float[m.length]; for (int i = 0; i < o.length; i++) o[i] = m[i] > t ? 1 : 0; return o; }
    static float[] rect(int w, int h, Box b) { float[] m = new float[w * h]; for (int y = Math.max(0, b.top()); y < Math.min(h, b.bottom()); y++) for (int x = Math.max(0, b.left()); x < Math.min(w, b.right()); x++) m[y * w + x] = 1; return m; }
    static double share(float[] m, float[] of) { double a = 0, b = 0; for (int i = 0; i < m.length; i += 2) { a += m[i] > 0.5f ? 1 : 0; b += of[i] > 0.5f ? 1 : 0; } return b == 0 ? 0 : a / b; }
    static double sum(float[] m, Box b, int w) { double s = 0; for (int y = b.top(); y < b.bottom(); y++) for (int x = b.left(); x < b.right(); x++) s += m[y * w + x]; return s; }
    private static int area(Box b) { return b == null ? 0 : b.width() * b.height(); }
    private static Img whiteImg(int w, int h) { int[] px = new int[w * h]; java.util.Arrays.fill(px, 0xFFFFFFFF); return new Img(px, w, h); }

    /** pic moved by the whole pixels (within ±6) that best match master around roi, not counting skip (the feature that changed). */
    static Img shifted(Img master, Img pic, Box roi, float[] skip, int w, int h) {
        Box ring = roi.grow(Math.max(6, roi.width() / 5), w, h);
        double best = Double.MAX_VALUE; int bx = 0, by = 0;
        for (int dy = -6; dy <= 6; dy++) for (int dx = -6; dx <= 6; dx++) {
            double s = 0; int n = 0;
            for (int y = ring.top(); y < ring.bottom(); y += 2) for (int x = ring.left(); x < ring.right(); x += 2) {
                int i = y * w + x; if (skip[i] > 0.5f) continue;
                int sx = x - dx, sy = y - dy; if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
                s += LiveLayers.dist(master.px()[i], pic.px()[sy * w + sx]); n++;
            }
            if (n > 20 && s / n < best) { best = s / n; bx = dx; by = dy; }
        }
        if (bx == 0 && by == 0) return pic;
        int[] out = pic.px().clone();
        Box area = ring;
        for (int y = area.top(); y < area.bottom(); y++) for (int x = area.left(); x < area.right(); x++) {
            int sx = Math.max(0, Math.min(w - 1, x - bx)), sy = Math.max(0, Math.min(h - 1, y - by));
            out[y * w + x] = pic.px()[sy * w + sx];
        }
        return new Img(out, w, h);
    }
    /** pic's colors inside roi shifted to match base where ring is set (the skin around a feature). */
    static Img matchedTo(Img base, Img pic, float[] ring, Box roi) {
        double[] s = new double[3]; long n = 0; int w = base.w();
        for (int y = roi.top(); y < roi.bottom(); y++) for (int x = roi.left(); x < roi.right(); x++) {
            int i = y * w + x; if (ring[i] < 0.5f) continue;
            int a = base.px()[i], b = pic.px()[i]; if (LiveLayers.dist(a, b) > 70) continue;
            s[0] += ((a >> 16) & 255) - ((b >> 16) & 255); s[1] += ((a >> 8) & 255) - ((b >> 8) & 255); s[2] += (a & 255) - (b & 255); n++;
        }
        if (n < 10) return pic;
        int dr = (int) Math.round(s[0] / n), dg = (int) Math.round(s[1] / n), db = (int) Math.round(s[2] / n);
        int[] out = pic.px().clone();
        for (int y = roi.top(); y < roi.bottom(); y++) for (int x = roi.left(); x < roi.right(); x++) {
            int i = y * w + x, c = out[i];
            out[i] = 0xFF000000 | LiveLayers.clamp255(((c >> 16) & 255) + dr) << 16 | LiveLayers.clamp255(((c >> 8) & 255) + dg) << 8 | LiveLayers.clamp255((c & 255) + db);
        }
        return new Img(out, w, base.h());
    }
    /** img with the background's share taken out of its edge pixels (alpha below 1): c = (c - bg (1 - a)) / a. */
    static Img unmixed(Img img, float[] alpha, int bg) {
        int[] px = img.px().clone(); int br = (bg >> 16) & 255, bgG = (bg >> 8) & 255, bb = bg & 255;
        for (int i = 0; i < px.length; i++) {
            float a = alpha[i]; if (a >= 0.98f || a <= 0.02f) continue;
            int c = px[i]; float k = Math.max(0.25f, a);
            px[i] = 0xFF000000 | LiveLayers.clamp255((((c >> 16) & 255) - br * (1 - a)) / k) << 16 | LiveLayers.clamp255((((c >> 8) & 255) - bgG * (1 - a)) / k) << 8 | LiveLayers.clamp255(((c & 255) - bb * (1 - a)) / k);
        }
        return new Img(px, img.w(), img.h());
    }
    /** The pixels of img inside box that the mask does not cover (the skin around a feature). */
    private static List<Integer> base0(Img img, Box box, float[] mask, int w) {
        List<Integer> px = new ArrayList<>();
        for (int y = box.top(); y < box.bottom(); y++) for (int x = box.left(); x < box.right(); x++) { int i = y * w + x; if (mask[i] < 0.2f) px.add(img.px()[i]); }
        return px;
    }
    /** The median color (by channel). */
    static int median(List<Integer> px) {
        if (px.isEmpty()) return 0xFFFFE0D0;
        int[] r = new int[px.size()], g = new int[px.size()], b = new int[px.size()];
        for (int i = 0; i < r.length; i++) { int c = px.get(i); r[i] = (c >> 16) & 255; g[i] = (c >> 8) & 255; b[i] = c & 255; }
        java.util.Arrays.sort(r); java.util.Arrays.sort(g); java.util.Arrays.sort(b); int k = r.length / 2;
        return 0xFF000000 | r[k] << 16 | g[k] << 8 | b[k];
    }
    /** The darkest fifth of mask's pixels inside box, averaged (the eye's line color, the lips'). */
    static int darkest(Img img, float[] mask, Box box) {
        List<Integer> px = new ArrayList<>(); int w = img.w();
        for (int y = box.top(); y < box.bottom(); y++) for (int x = box.left(); x < box.right(); x++) { int i = y * w + x; if (mask[i] > 0.6f) px.add(img.px()[i]); }
        if (px.size() < 5) return 0xFF3A2A30;
        px.sort((a, b) -> Float.compare(lum(a), lum(b)));
        long r = 0, g = 0, b = 0; int n = Math.max(1, px.size() / 5);
        for (int i = 0; i < n; i++) { int c = px.get(i); r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; }
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }
    private static float lum(int c) { return 0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255); }

    /** How good one Nano Banana picture is for its step (lower is better; over LiveAvatarPlan.BAD unusable): the colors where
     *  little changed (drift), and how much changed against what the step should change (min..max, a share of the character). */
    public static double score(Img master, Img placed, float[] character, double min, double max) {
        double drift = 0; long n = 0, changed = 0, all = 0;
        for (int i = 0; i < master.px().length; i += 3) {
            if (character[i] < 0.5f) continue;
            double d = LiveLayers.dist(master.px()[i], placed.px()[i]) / 1.7320508; all++;
            if (d > 45) { changed++; continue; }
            drift += d; n++;
        }
        if (n == 0 || all == 0) return 999;
        double share = (double) changed / all;
        double out = share < min ? (min - share) / Math.max(min, 1e-6) * 40 : share > max ? (share - max) / max * 40 : 0;
        return drift / n + out;
    }

    /** The steps' expected change, as a share of the character: {min, max}. */
    public static final Map<String, double[]> CHANGE = new LinkedHashMap<>();
    static {
        CHANGE.put("bald", new double[]{0.03, 0.6}); CHANGE.put("faceless", new double[]{0.002, 0.09}); CHANGE.put("blank_eyes", new double[]{0.0004, 0.03});
        CHANGE.put("eyes_closed", new double[]{0.0008, 0.04}); CHANGE.put("eyes_smile", new double[]{0.0008, 0.04});
        for (String m : new String[]{"a", "i", "u", "e", "o", "smile", "frown"}) CHANGE.put("mouth_" + m, new double[]{0.0002, 0.03});
    }
}
