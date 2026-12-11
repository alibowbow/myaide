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
        character = pinholes(character, w, h);
        Box all = LiveLayers.box(character, w, h, 0.5f, null);
        if (all.empty()) throw new IllegalStateException("캐릭터가 보이지 않아요");
        // the edge pixels hold some of the background's gray: taken out, so no light rim shows on the app's own background
        master = unmixed(master, character, LiveLayers.corner(master));
        // ── accessories (third round): what the no-accessories picture took away. Each is cut from the original; then they are
        //    taken out of the original and of every picture that still shows them, so the hair, face and body under them are
        //    found as if none were worn ──
        Img orig = master; float[] character0 = character;
        Map<String, Img> pics = new LinkedHashMap<>(pictures);
        Img noAcc = pics.remove("no_accessories");
        float[] accSoft = null; List<int[]> accBlobs = new ArrayList<>();
        if (noAcc != null) {
            float[] d = clean(LiveLayers.times(soft(master, noAcc, 26, 60, null), character), w, h, 2);
            for (int[] b : LiveLayers.blobs(LiveLayers.grow(threshold(d, 0.5f), w, h, 2), w, h, 0.5f)) if (b[0] >= w * h * 0.0002 && accBlobs.size() < 6) accBlobs.add(b);
            double s = share(d, character);
            if (!accBlobs.isEmpty() && s > 0.0002 && s < 0.12) {
                accSoft = whole(d, w, h, 3);
                float[] cover = LiveLayers.blur(LiveLayers.grow(threshold(accSoft, 0.3f), w, h, 2), w, h, 1);
                float[] noAccAlpha = LiveLayers.backgroundAlpha(noAcc, LiveLayers.corner(noAcc));
                int[] px = master.px().clone(); float[] ch = character.clone();
                for (int i = 0; i < px.length; i++) {
                    float c = Math.min(1, cover[i]); if (c <= 0.003f) continue;
                    px[i] = LiveLayers.mix(px[i], noAcc.px()[i], c); ch[i] += (Math.min(character[i], noAccAlpha[i]) - character[i]) * c;
                }
                master = new Img(px, w, h); character = ch;
                for (Map.Entry<String, Img> e : pics.entrySet()) e.setValue(withoutAccessories(e.getValue(), orig, master, cover, accBlobs, w, h));
                look("accessories", accSoft);
            } else { accBlobs.clear(); r.missing.add("accessories"); }
        }
        // ── the hair: what the bald picture took away ──
        Img bald = pics.get("bald");
        float[] hair = null, bodyAlpha = character;
        if (bald != null) {
            float[] baldAlpha = pinholes(LiveLayers.times(LiveLayers.backgroundAlpha(bald, LiveLayers.corner(bald)), LiveLayers.grow(character, w, h, 2)), w, h);
            bald = unmixed(bald, baldAlpha, LiveLayers.corner(bald));
            float[] d = soft(master, bald, 24, 58, null);
            float[] hm = new float[w * h];
            for (int i = 0; i < hm.length; i++) hm[i] = Math.max(d[i], 1 - baldAlpha[i]) * character[i];
            hm = keepNear(clean(hm, w, h, 2), w, h, new Box(all.left(), all.top(), all.right(), Math.round(all.top() + all.height() * 0.45f)), 0.0012, 5);
            // and the line across it (that brow, where a spike covers it) closed
            hm = LiveLayers.max(hm, LiveLayers.times(LiveLayers.grow(LiveLayers.grow(threshold(hm, 0.5f), w, h, 4), w, h, -4), character));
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
        Img faceless = pics.get("faceless");
        Box search = new Box(all.left(), all.top(), all.right(), Math.round(all.top() + all.height() * 0.62f));
        float[] features = null;
        if (faceless != null) {
            Img fl = shifted(master, faceless, search, hairHard, w, h);
            // where hair covers the face the faceless picture still has the hair: there the features are found below (brows)
            float[] f = LiveLayers.times(soft(master, fl, 13, 38, search), LiveLayers.minus(character, LiveLayers.grow(hairHard, w, h, 4)));
            double share = share(f, character);
            if (share > 0.0008 && share < 0.1) {
                features = whole(clean(f, w, h, 1), w, h, 4);
                // thin dark lines beside them (a lower lash) that the cleaning took for specks: theirs too, or the bare head keeps them
                float[] near = LiveLayers.grow(threshold(features, 0.5f), w, h, 10);
                float[] thin = new float[w * h];
                for (int i = 0; i < thin.length; i++) if (near[i] > 0.5f && f[i] > 0.35f && lum(master.px()[i]) < lum(fl.px()[i]) - 35) thin[i] = 1;
                features = LiveLayers.max(features, LiveLayers.blur(LiveLayers.grow(thin, w, h, 1), w, h, 1));
            } else r.missing.add("features");
        } else r.missing.add("features");
        look("features", features);
        List<Box> blobs = new ArrayList<>();
        if (features != null) for (int[] b : LiveLayers.blobs(LiveLayers.grow(threshold(features, 0.5f), w, h, 3), w, h, 0.5f))
            if (b[0] >= w * h * 0.00004) blobs.add(new Box(b[1], b[2], b[3], b[4]));
        Box[] eyes = pair(blobs, all);
        if (eyes == null) eyes = changedPair(master, pics.get("eyes_closed"), search, w, h, all);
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
        if (mouth == null) mouth = changedOne(master, pics.get("mouth_a"), new Box(Math.round(eyes[0].cx()), Math.round(eyeCy + eyeDist * 0.3f), Math.round(eyes[1].cx()), Math.min(h, Math.round(eyeCy + eyeDist * 1.6f))), w, h);
        if (mouth == null) { float my = eyeCy + eyeDist * 0.85f, mw = eyeDist * 0.35f; mouth = new Box(Math.round((eyes[0].cx() + eyes[1].cx()) / 2 - mw / 2), Math.round(my - mw * 0.2f), Math.round((eyes[0].cx() + eyes[1].cx()) / 2 + mw / 2), Math.round(my + mw * 0.2f)); }
        // ── the nose (third round): what the faceless picture took away between the eyes and the mouth, on the middle line ──
        Box nose = null; float midX = (eyes[0].cx() + eyes[1].cx()) / 2;
        for (Box b : blobs) {
            if (b == eyes[0] || b == eyes[1] || b == mouth || b == browL || b == browR) continue;
            if (b.cy() > eyeCy + eyeDist * 0.1f && b.bottom() <= mouth.top() + 2 && Math.abs(b.cx() - midX) < eyeDist * 0.3f && b.width() < eyeDist * 0.5f
                && (nose == null || area(b) > area(nose))) nose = b;
        }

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
            taken.add(eyes[0]); taken.add(eyes[1]); taken.add(mouth); if (browL != null) taken.add(browL); if (browR != null) taken.add(browR); if (nose != null) taken.add(nose);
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
        // ── ears and arms (third round): what the no-ears and no-arms pictures took away; the body is left with what those
        //    pictures show under them (the head's edge, the chest), the back hair with the rest ──
        float[][] earA = new float[2][], armA = new float[2][];
        {
            int[] px = base.px().clone(); float[] ba = bodyAlpha.clone(); boolean changed = false;
            Img noEars = pics.get("no_ears");
            if (noEars != null) {
                Box band = new Box(Math.round(r.hcx - r.rx * 1.7f), Math.round(r.top + r.ry * 0.3f), Math.round(r.hcx + r.rx * 1.7f), Math.round(r.chin)).grow(0, w, h);
                float[] d = LiveLayers.times(soft(master, noEars, 22, 55, band), character);
                for (int y = band.top(); y < band.bottom(); y++) for (int x = band.left(); x < band.right(); x++) if (Math.abs(x - r.hcx) < r.rx * 0.55f) d[y * w + x] = 0;
                d = clean(d, w, h, 2);
                for (int[] b : LiveLayers.blobs(LiveLayers.grow(threshold(d, 0.5f), w, h, 2), w, h, 0.5f)) {
                    if (b[0] < w * h * 0.0002) break;
                    Box bb = new Box(b[1], b[2], b[3], b[4]); int side = bb.cx() < r.hcx ? 0 : 1;
                    if (earA[side] != null || bb.height() > r.ry * 1.1f || bb.width() > r.rx * 0.8f) continue;
                    earA[side] = LiveLayers.blur(whole(LiveLayers.times(d, rect(w, h, bb.grow(1, w, h))), w, h, 3), w, h, 1);
                }
                if (earA[0] == null && earA[1] == null) r.missing.add("ears");
                else {
                    Box cheek = new Box(eyes[0].left(), eyes[0].bottom() + 2, eyes[0].right(), Math.round(eyes[0].bottom() + 2 + eyes[0].height() * 0.5f)).grow(0, w, h);
                    int skin = median(base0(base, cheek, hairHard, w));
                    for (float[] ea : earA) if (ea != null) {
                        float[] g = LiveLayers.grow(threshold(ea, 0.3f), w, h, 2);
                        for (int i = 0; i < g.length; i++) if (g[i] > 0) {
                            if (LiveLayers.dist(noEars.px()[i], skin) / 1.7320508 < 40) px[i] = noEars.px()[i]; // the head's edge runs on
                            else ba[i] *= 1 - Math.min(1, ea[i] * 2);
                        }
                    }
                    changed = true; look("ears", LiveLayers.max(earA[0] == null ? new float[w * h] : earA[0], earA[1] == null ? new float[w * h] : earA[1]));
                }
            }
            Img noArms = pics.get("no_arms");
            if (noArms != null) {
                Box below = new Box(all.left(), Math.round(r.chin + r.ry * 0.1f), all.right(), all.bottom()).grow(0, w, h);
                float[] d = clean(LiveLayers.times(soft(master, noArms, 24, 58, below), character), w, h, 3);
                double sh = share(d, character);
                if (sh > 0.004 && sh < 0.35) {
                    float[] arm = LiveLayers.blur(whole(d, w, h, 4), w, h, 1);
                    float[] noArmsAlpha = LiveLayers.times(LiveLayers.backgroundAlpha(noArms, LiveLayers.corner(noArms)), LiveLayers.grow(character, w, h, 2));
                    float[] cover = LiveLayers.blur(LiveLayers.grow(threshold(arm, 0.3f), w, h, 2), w, h, 1);
                    Box ab = LiveLayers.box(cover, w, h, 0.02f, null).grow(12, w, h);
                    float[] ring = LiveLayers.minus(LiveLayers.minus(LiveLayers.grow(threshold(cover, 0.1f), w, h, 10), threshold(cover, 0.02f)), hairHard);
                    Img under2 = matchedTo(base, noArms, ring, ab);
                    // the no-arms picture lets the side hair fall where the arm was: that hair is the hair's, not the chest's, so
                    // there the body keeps what it had (or a lock's tip would stay painted on the body when the lock swings)
                    int hairC = median(base0(master, all, LiveLayers.minus(rect(w, h, all), hairHard), w));
                    for (int i = 0; i < px.length; i++) {
                        float c = Math.min(1, cover[i]); if (c <= 0.003f) continue;
                        if (LiveLayers.dist(under2.px()[i], hairC) < 70 && LiveLayers.dist(px[i], hairC) > 70) c *= 0;
                        float keep = noArmsAlpha[i] * (hairBackAlpha == null ? 1 : 1 - Math.min(1, hairBackAlpha[i]));
                        px[i] = LiveLayers.mix(px[i], under2.px()[i], c); ba[i] += (keep - ba[i]) * c;
                    }
                    for (int e = 0; e < 2; e++) {
                        float[] m = arm.clone(); int cut = Math.round(r.bodyCx);
                        for (int i = 0; i < m.length; i++) if ((i % w < cut) != (e == 0)) m[i] = 0;
                        m = LiveLayers.times(m, LiveLayers.minus(character, LiveLayers.grow(hairHard, w, h, 3))); // not the hair lying over it, its outline, or what shows behind its edge
                        List<int[]> ob = LiveLayers.blobs(m, w, h, 0.5f); // the arm itself, not a speck that changed beside it
                        if (!ob.isEmpty()) m = LiveLayers.times(m, rect(w, h, new Box(ob.get(0)[1], ob.get(0)[2], ob.get(0)[3], ob.get(0)[4]).grow(2, w, h)));
                        if (!ob.isEmpty()) { // only the arm's own piece: specks and slivers beside it (an outline bit at the shoulder) dropped
                            boolean[] hb = new boolean[m.length]; for (int i = 0; i < m.length; i++) hb[i] = m[i] > 0.5f;
                            boolean[] big = largest(hb, w, h); float[] keep = new float[m.length]; for (int i = 0; i < m.length; i++) keep[i] = big[i] ? 1 : 0;
                            m = LiveLayers.times(m, LiveLayers.blur(LiveLayers.grow(keep, w, h, 2), w, h, 1));
                        }
                        if (share(m, character) > 0.002) armA[e] = m;
                    }
                    changed = true; look("arms", arm);
                } else r.missing.add("arms");
            }
            if (changed) { base = new Img(px, w, h); bodyAlpha = ba; }
        }
        for (int e = 0; e < 2; e++) if (earA[e] != null) { Box eb = LiveLayers.box(earA[e], w, h, 0.02f, null).grow(1, w, h); if (!eb.empty()) r.pieces.add(bled(piece("ear", e, "", face, earA[e], eb, w, h))); }
        if (bodyAlpha != null) {
            // thin burrs on the body's outline below the chin (outline bits left where an arm or a lock was taken off) showed as
            // dark scraps on the shoulders: they keep their place in the outline (no notch opens) but take the color of the
            // cloth next to them
            int rr = Math.max(3, Math.round(r.rx * 0.035f)), chinY = Math.round(r.chin + r.ry * 0.15f);
            float[] hard = threshold(bodyAlpha, 0.5f);
            float[] open = LiveLayers.grow(LiveLayers.grow(hard, w, h, -rr), w, h, rr);
            int[] bp = base.px().clone(); boolean any = false;
            for (int i = 0; i < bp.length; i++) {
                if (i / w <= chinY || hard[i] < 0.5f || open[i] > 0.5f) continue;
                int x = i % w, y = i / w, best = -1, bd = Integer.MAX_VALUE;
                for (int d = 1; d <= rr * 3 && best < 0; d++)
                    for (int[] o : new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}, {d, d}, {-d, d}}) {
                        int xx = x + o[0], yy = y + o[1]; if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                        int j = yy * w + xx; if (open[j] > 0.5f && d < bd) { bd = d; best = j; }
                    }
                if (best >= 0) { bp[i] = base.px()[best]; any = true; }
            }
            // flecks of hair color left inside the cloth (bits of a lock's edge the cut kept) take the cloth's color too
            if (hairHard != null) {
                int hairTone = median(base0(master, all, LiveLayers.minus(rect(w, h, all), hairHard), w));
                float[] fleck = new float[bp.length];
                for (int i = 0; i < bp.length; i++) if (i / w > chinY && hard[i] > 0.5f && LiveLayers.dist(bp[i], hairTone) < 60) fleck[i] = 1;
                int small = Math.max(16, Math.round(r.rx * 0.12f * r.rx * 0.12f));
                for (int[] b : LiveLayers.blobs(fleck, w, h, 0.5f)) {
                    if (b[0] > small) continue;
                    int reach = Math.max(4, Math.max(b[3] - b[1], b[4] - b[2]) + 3);
                    for (int y = b[2]; y < b[4]; y++) for (int x = b[1]; x < b[3]; x++) {
                        int i = y * w + x; if (fleck[i] < 0.5f) continue;
                        int best = -1;
                        for (int d = 1; d <= reach && best < 0; d++)
                            for (int[] o : new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}, {d, d}, {-d, -d}, {d, -d}, {-d, d}}) {
                                int xx = x + o[0], yy = y + o[1]; if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                                int j = yy * w + xx; if (hard[j] > 0.5f && fleck[j] < 0.5f) { best = j; break; }
                            }
                        if (best >= 0) { bp[i] = bp[best]; any = true; }
                    }
                }
            }
            // on the outer shoulders the rim keeps only cloth and its own outline: pale or brown specks there (the edge of a lock
            // or of an arm blended into the cloth) take the cloth's color, and small notches in the rim are closed
            {
                float[] inner = LiveLayers.grow(hard, w, h, -1);
                List<Integer> cl = new ArrayList<>(), ol = new ArrayList<>();
                for (int i = 0; i < bp.length; i++) {
                    if (i / w <= chinY || hard[i] < 0.5f) continue;
                    if (inner[i] < 0.5f) ol.add(bp[i]); else if (open[i] > 0.5f) cl.add(bp[i]);
                }
                int cloth = median(cl), line = median(ol), band = rr * 3;
                float[] deep = LiveLayers.grow(hard, w, h, -band);
                float[] closed = LiveLayers.grow(LiveLayers.grow(hard, w, h, rr), w, h, -rr);
                float[] alpha = bodyAlpha.clone(); boolean shut = false;
                for (int i = 0; i < bp.length; i++) {
                    int x = i % w, y = i / w;
                    if (y <= chinY || Math.abs(x - r.bodyCx) < r.rx * 0.6f) continue;
                    if (closed[i] > 0.5f && hard[i] < 0.5f && y > chinY + rr) { alpha[i] = 1; shut = true; bp[i] = line; any = true; continue; }
                    if (hard[i] < 0.5f || deep[i] > 0.5f) continue;
                    if (LiveLayers.dist(bp[i], cloth) > 90 && LiveLayers.dist(bp[i], line) > 90) {
                        int best = -1;
                        for (int d = 1; d <= band && best < 0; d++)
                            for (int[] o : new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}}) {
                                int xx = x + o[0], yy = y + o[1]; if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                                int j = yy * w + xx;
                                if (hard[j] > 0.5f && (LiveLayers.dist(bp[j], cloth) <= 90 || LiveLayers.dist(bp[j], line) <= 90)) { best = j; break; }
                            }
                        bp[i] = best >= 0 ? bp[best] : cloth; any = true;
                    }
                }
                if (shut) bodyAlpha = alpha;
            }
            if (any) base = new Img(bp, w, h);
        }
        add(r, "body", -1, "", base, bodyAlpha, all.grow(2, w, h), w, h);
        for (int e = 0; e < 2; e++) if (armA[e] != null) {
            // where a lock lay over the arm the arm is not seen: filled with the arm's own color, so a lock swinging away
            // shows sleeve, not a notch with the lock's outline round it
            float[] hard = threshold(armA[e], 0.5f);
            int rr = Math.max(4, Math.round(r.rx * 0.08f));
            float[] gap = LiveLayers.times(LiveLayers.minus(LiveLayers.grow(LiveLayers.grow(hard, w, h, rr), w, h, -rr), hard), LiveLayers.grow(hairHard, w, h, 5));
            Img src = master; float[] a = armA[e];
            if (share(gap, hard) > 0.002) {
                int sleeve = median(base0(master, LiveLayers.box(hard, w, h, 0.5f, null), LiveLayers.minus(rect(w, h, LiveLayers.box(hard, w, h, 0.5f, null)), LiveLayers.grow(hard, w, h, -3)), w));
                int[] px = master.px().clone(); a = a.clone();
                float[] soft = LiveLayers.blur(gap, w, h, 1);
                for (int i = 0; i < px.length; i++) if (soft[i] > 0.01f) { px[i] = LiveLayers.mix(px[i], sleeve, gap[i] > 0.5f ? 1 : soft[i]); a[i] = Math.max(a[i], soft[i]); }
                src = new Img(px, w, h);
            }
            // the arm's top, where it was torn off the shoulder, is ragged with outline bits: it fades into the body's own shoulder
            // over the top part, so the seam stays clean as the arm swings
            Box ab = LiveLayers.box(a, w, h, 0.02f, null);
            if (!ab.empty()) {
                if (a == armA[e]) a = a.clone();
                int ah = ab.bottom() - ab.top(), fade = Math.max(3, Math.round(ah * 0.16f));
                for (int y = ab.top(); y < Math.min(h, ab.top() + fade); y++) {
                    float ft = (y - ab.top()) / (float) fade, k = ft * ft * (3 - 2 * ft);
                    for (int x = Math.max(0, ab.left()); x < Math.min(w, ab.right()); x++) a[y * w + x] *= k;
                }
            }
            add(r, "arm", e, "", src, a, LiveLayers.box(a, w, h, 0.02f, null).grow(1, w, h), w, h);
        }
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
            if (a != null) {
                // each half of the back hair swings on its own (they overlap a little down the middle, so no seam shows at rest)
                int split = Math.round(r.hcx); float[] la = a.clone(), ra = a.clone();
                for (int i = 0; i < a.length; i++) { int x = i % w; if (x >= split + 8) la[i] = 0; if (x < split - 8) ra[i] = 0; }
                if (share(la, a) > 0.12 && share(ra, a) > 0.12) {
                    add(r, "hair_back", 0, "", colors, la, LiveLayers.box(la, w, h, 0.02f, null), w, h);
                    add(r, "hair_back", 1, "", colors, ra, LiveLayers.box(ra, w, h, 0.02f, null), w, h);
                } else add(r, "hair_back", -1, "", colors, a, LiveLayers.box(a, w, h, 0.02f, null), w, h);
            } else r.missing.add("hair_back");
        }
        // ── the front hair: the original's pixels ──
        if (front != null) frontHair(r, master, front, w, h);

        // ── features of the original ──
        float[] fm = null;
        if (features != null) {
            fm = LiveLayers.blur(LiveLayers.grow(threshold(features, 0.45f), w, h, 1), w, h, 1);
            for (int e = 0; e < 2; e++) add(r, "eye", e, "", face, LiveLayers.times(fm, rect(w, h, eyes[e].grow(3, w, h))), eyes[e].grow(4, w, h), w, h);
            Box[] brows = {browL, browR};
            for (int e = 0; e < 2; e++) if (brows[e] != null) add(r, "brow", e, "", face, LiveLayers.times(fm, rect(w, h, brows[e].grow(3, w, h))), brows[e].grow(4, w, h), w, h);
            add(r, "mouth", -1, "closed", face, LiveLayers.times(fm, rect(w, h, mouth.grow(3, w, h))), mouth.grow(4, w, h), w, h);
            if (nose != null) add(r, "nose", -1, "", face, LiveLayers.times(fm, rect(w, h, nose.grow(3, w, h))), nose.grow(4, w, h), w, h);
            r.ink = darkest(face, fm, eyes[0]);
            r.lip = darkest(face, fm, mouth);
        }
        // ── the eyes' other states: only what differs from bare skin (the front hair is drawn over them anyway) ──
        boolean bare = features != null;
        float[] notHair = new float[w * h]; for (int i = 0; i < notHair.length; i++) notHair[i] = 1 - hairHard[i];
        for (String key : new String[]{"eyes_closed", "eyes_smile"}) {
            Img pic = pics.get(key); if (pic == null) continue;
            String role = "eyes_closed".equals(key) ? "eye_closed" : "eye_smile";
            for (int e = 0; e < 2; e++) {
                Box eye = eyes[e];
                Box roi = new Box(Math.round(eye.left() - eye.width() * 0.3f), Math.round(eye.top() - eye.height() * 0.5f), Math.round(eye.right() + eye.width() * 0.3f), Math.round(eye.bottom() + eye.height() * 0.8f)).grow(0, w, h);
                Piece p = state(r, role, e, "", face, base, pic, roi, eye, bare, 0.08, notHair, others(fm, eye, new Box[]{eyes[1 - e], browL, browR, nose, mouth}, w, h), w, h);
                if (p == null) r.missing.add(role + e);
            }
        }
        // ── the eyes' whites and irises (the blank-eyed picture); the lashes (dark lines outside the white, above and below it) and
        //    the highlights (what the no-shine picture took away inside the iris; the iris gets that picture's color under them) ──
        Img blank = pics.get("blank_eyes"), noShine = pics.get("no_shine");
        if (blank != null && bare) {
            List<Piece> trio = new ArrayList<>(); boolean fine = true;
            for (int e = 0; e < 2 && fine; e++) {
                Box eye = eyes[e], roi = eye.grow(Math.round(eye.height() * 0.4f) + 3, w, h);
                float[] skip = LiveLayers.grow(threshold(features, 0.4f), w, h, 2);
                Img b = shifted(face, blank, roi, skip, w, h);
                // the white differs little from the skin: the change is taken softly, its gaps closed and filled
                float[] white = LiveLayers.times(LiveLayers.times(whole(LiveLayers.times(soft(b, base, 12, 36, roi), rect(w, h, roi)), w, h, 3), LiveLayers.ellipse(w, h, roi.grow(4, w, h), 0.2f)), notHair);
                float[] sclera = LiveLayers.times(LiveLayers.whites(b, roi), white);
                float[] iris = LiveLayers.times(soft(face, b, 26, 64, roi), LiveLayers.times(rect(w, h, eye.grow(2, w, h)), threshold(features, 0.3f)));
                double eyeArea = Math.max(1, eye.width() * eye.height()), sArea = sum(sclera, roi, w), iArea = sum(iris, roi, w);
                if (sArea < eyeArea * 0.08 || iArea < eyeArea * 0.06 || iArea > eyeArea * 0.8) { fine = false; break; }
                // highlights
                Img irisSrc = face;
                if (noShine != null) {
                    Img ns = shifted(face, noShine, roi, skip, w, h);
                    float[] zone = LiveLayers.grow(threshold(iris, 0.3f), w, h, 2);
                    // a highlight is near white in the original (what else changed there is the iris shifted a little)
                    float[] bright = new float[w * h]; Box ez = eye.grow(2, w, h);
                    for (int y = ez.top(); y < ez.bottom(); y++) for (int x = ez.left(); x < ez.right(); x++) { int i = y * w + x, c = face.px()[i]; int R = (c >> 16) & 255, G = (c >> 8) & 255, B = c & 255; bright[i] = LiveLayers.smooth(175, 215, lum(c)) * LiveLayers.smooth(70, 35, Math.max(R, Math.max(G, B)) - Math.min(R, Math.min(G, B))); }
                    float[] ds = clean(LiveLayers.times(LiveLayers.times(soft(face, ns, 26, 64, ez), zone), bright), w, h, 1);
                    List<int[]> sb = LiveLayers.blobs(ds, w, h, 0.5f);
                    // drawn in the highlight's own color, so its soft edge doesn't carry the iris around it
                    long sr = 0, sg = 0, sbl = 0, sn = 0;
                    for (int y = ez.top(); y < ez.bottom(); y++) for (int x = ez.left(); x < ez.right(); x++) { int i = y * w + x; if (ds[i] > 0.7f) { int c = face.px()[i]; sr += (c >> 16) & 255; sg += (c >> 8) & 255; sbl += c & 255; sn++; } }
                    int glow = sn == 0 ? 0xFFFFFFFF : 0xFF000000 | (int) (sr / sn) << 16 | (int) (sg / sn) << 8 | (int) (sbl / sn);
                    int[] gp = new int[w * h]; java.util.Arrays.fill(gp, glow); Img glowImg = new Img(gp, w, h);
                    float[] subs = new float[w * h]; boolean any = false;
                    for (int k = 0; k < sb.size(); k++) {
                        int[] q = sb.get(k); if (q[0] < 4) break;
                        float[] m = LiveLayers.times(ds, rect(w, h, new Box(q[1], q[2], q[3], q[4]).grow(1, w, h)));
                        if (k == 0) trio.add(piece("shine", e, "main", glowImg, LiveLayers.blur(m, w, h, 1), new Box(q[1], q[2], q[3], q[4]).grow(3, w, h), w, h));
                        else subs = LiveLayers.max(subs, m);
                        any = true;
                    }
                    Box subBox = LiveLayers.box(subs, w, h, 0.02f, eye.grow(2, w, h));
                    if (!subBox.empty()) trio.add(piece("shine", e, "sub", glowImg, LiveLayers.blur(subs, w, h, 1), subBox.grow(3, w, h), w, h));
                    if (any) {
                        float[] beneath = LiveLayers.blur(LiveLayers.grow(threshold(ds, 0.2f), w, h, 1), w, h, 1);
                        int[] ip = face.px().clone();
                        for (int y = roi.top(); y < roi.bottom(); y++) for (int x = roi.left(); x < roi.right(); x++) { int i = y * w + x; if (beneath[i] > 0.003f) ip[i] = LiveLayers.mix(ip[i], ns.px()[i], Math.min(1, beneath[i])); }
                        irisSrc = new Img(ip, w, h);
                        iris = LiveLayers.max(iris, LiveLayers.times(beneath, zone));
                    } else r.missing.add("shine" + e);
                }
                // lashes
                // dark lines around the white (also where they lie over its edge), not the pupil inside the iris
                float[] near = LiveLayers.max(LiveLayers.grow(threshold(sclera, 0.3f), w, h, -3), LiveLayers.grow(threshold(iris, 0.5f), w, h, -2));
                Box sbx = LiveLayers.box(sclera, w, h, 0.5f, roi); float scy = sbx.empty() ? eye.cy() : sbx.cy();
                float skinLum = lum(median(base0(base, eye, new float[w * h], w)));
                float[] upper = new float[w * h], lower = new float[w * h];
                Box eb = eye.grow(2, w, h);
                for (int y = eb.top(); y < eb.bottom(); y++) for (int x = eb.left(); x < eb.right(); x++) {
                    int i = y * w + x; if (near[i] > 0.5f || features[i] < 0.3f || hairHard[i] > 0.5f) continue;
                    float v = LiveLayers.smooth(skinLum - 45, skinLum - 110, lum(face.px()[i]));
                    if (y < scy) upper[i] = v; else lower[i] = v;
                }
                upper = clean(upper, w, h, 1); lower = clean(lower, w, h, 1);
                boolean lashes = sum(upper, eb, w) > eyeArea * 0.03;
                if (lashes) {
                    float[] lash = LiveLayers.max(upper, lower);
                    white = LiveLayers.minus(white, LiveLayers.blur(LiveLayers.grow(threshold(lash, 0.5f), w, h, 1), w, h, 1));
                }
                white = LiveLayers.times(white, LiveLayers.blur(LiveLayers.grow(threshold(sclera, 0.3f), w, h, 3), w, h, 1)); // the white, not what changed around it
                trio.add(piece("eye_white", e, "", b, LiveLayers.blur(white, w, h, 1), roi, w, h));
                trio.add(piece("sclera", e, "", whiteImg(w, h), LiveLayers.blur(sclera, w, h, 1), roi, w, h));
                trio.add(piece("iris", e, "", irisSrc, LiveLayers.blur(iris, w, h, 1), eye.grow(3, w, h), w, h));
                if (lashes) {
                    trio.add(piece("lash", e, "upper", face, LiveLayers.blur(upper, w, h, 1), LiveLayers.box(upper, w, h, 0.02f, eb).grow(2, w, h), w, h));
                    Box lb = LiveLayers.box(lower, w, h, 0.02f, eb);
                    if (sum(lower, eb, w) > eyeArea * 0.008 && !lb.empty()) trio.add(piece("lash", e, "lower", face, LiveLayers.blur(lower, w, h, 1), lb.grow(2, w, h), w, h));
                } else r.missing.add("lash" + e);
            }
            if (fine) r.pieces.addAll(trio); else r.missing.add("iris");
        }
        // ── the mouth's shapes ──
        for (String m : new String[]{"a", "i", "u", "e", "o", "smile", "frown"}) {
            Img pic = pics.get("mouth_" + m); if (pic == null) continue;
            Box roi = new Box(Math.round(mouth.left() - mouth.width() * 0.6f), Math.round(mouth.top() - mouth.height() * 1.2f - eyeDist * 0.06f), Math.round(mouth.right() + mouth.width() * 0.6f), Math.round(mouth.bottom() + mouth.height() * 2 + eyeDist * 0.3f)).grow(0, w, h);
            Piece p = state(r, "mouth", -1, m, face, base, pic, roi, mouth, bare, 0.05, notHair, others(fm, mouth, new Box[]{eyes[0], eyes[1], browL, browR, nose}, w, h), w, h);
            if (p == null) r.missing.add("mouth_" + m); else splitMouth(r, p);
        }
        // ── a painted blush (third round): what the blushing picture changed on the cheeks ──
        Img blushPic = pics.get("blush");
        if (blushPic != null && bare) {
            float ew = (eyes[0].width() + eyes[1].width()) / 2f, eh = (eyes[0].height() + eyes[1].height()) / 2f;
            Box cheeks = new Box(Math.round(eyes[0].left() - ew * 0.5f), Math.round(Math.min(eyes[0].bottom(), eyes[1].bottom()) - eh * 0.1f), Math.round(eyes[1].right() + ew * 0.5f), Math.round(mouth.bottom() + eyeDist * 0.05f)).grow(0, w, h);
            float[] featureZone = LiveLayers.grow(threshold(features, 0.3f), w, h, 4);
            Img bp = shifted(face, blushPic, cheeks, featureZone, w, h);
            Box around = cheeks.grow(14, w, h);
            bp = matchedTo(face, bp, LiveLayers.minus(LiveLayers.minus(rect(w, h, around), rect(w, h, cheeks)), hairHard), around);
            float[] d = LiveLayers.times(LiveLayers.times(soft(face, bp, 7, 24, cheeks), LiveLayers.ellipse(w, h, cheeks, 0.3f)), LiveLayers.minus(LiveLayers.times(notHair, character), featureZone));
            d = LiveLayers.blur(clean(d, w, h, 2), w, h, 3);
            if (sum(d, cheeks, w) > ew * eh * 0.15) { add(r, "blush", -1, "", bp, d, cheeks, w, h); look("blush", d); } else r.missing.add("blush");
        }
        // ── the accessories, from the original as it was ──
        if (accSoft != null) {
            int k = 0;
            for (int[] b : accBlobs) {
                Box bb = new Box(b[1], b[2], b[3], b[4]).grow(2, w, h);
                float[] a = LiveLayers.blur(LiveLayers.times(LiveLayers.times(accSoft, rect(w, h, bb)), character0), w, h, 1);
                add(r, "accessory", k++, bb.cy() < r.chin ? "head" : "body", orig, a, bb.grow(1, w, h), w, h);
            }
        }
        return r;
    }

    /** One state of an eye or the mouth from its picture: what differs from the bare skin, near the feature, kept when it is enough. */
    /** The other features' pixels near this one (a nose, a brow's tip): a state picture that still shows them unchanged has not
     *  made them part of this state. */
    private static float[] others(float[] fm, Box own, Box[] near, int w, int h) {
        if (fm == null) return null;
        float[] o = new float[w * h];
        for (Box b : near) if (b != null) o = LiveLayers.max(o, LiveLayers.times(fm, rect(w, h, b.grow(3, w, h))));
        return LiveLayers.minus(LiveLayers.grow(threshold(o, 0.2f), w, h, 2), LiveLayers.grow(rect(w, h, own), w, h, 1));
    }

    private static Piece state(Result r, String role, int side, String shape, Img master, Img base, Img pic, Box roi, Box feature, boolean bare, double least, float[] notHair, float[] others, int w, int h) {
        Img b = shifted(master, pic, roi, LiveLayers.grow(rect(w, h, feature), w, h, 3), w, h);
        float[] a;
        if (bare) {
            a = LiveLayers.times(LiveLayers.times(soft(b, base, 20, 50, roi), LiveLayers.ellipse(w, h, roi, 0.25f)), notHair);
            a = clean(a, w, h, 1);
            if (role.equals("mouth")) { // teeth differ little from skin: near white and gray beside the mouth's dark inside are its too
                float[] by = LiveLayers.grow(threshold(a, 0.45f), w, h, 5);
                for (int y = roi.top(); y < roi.bottom(); y++) for (int x = roi.left(); x < roi.right(); x++) {
                    int i = y * w + x; if (by[i] < 0.5f || notHair[i] < 0.5f) continue;
                    int c = b.px()[i], k = base.px()[i];
                    if (lum(c) > 205 && chroma(c) < 30 && chroma(k) - chroma(c) > 12) a[i] = 1;
                }
            }
            a = LiveLayers.blur(LiveLayers.grow(threshold(a, 0.45f), w, h, 1), w, h, 1);
        } else { // no bare skin to compare with: the whole patch, its edge eased and its colors matched to the face
            float[] ring = LiveLayers.ellipse(w, h, roi, 0.4f);
            b = LiveLayers.matched(master, b, ring, roi);
            a = ring;
        }
        // specks that changed beside it are not it
        if (others != null) { // a bit that is mostly another feature (a nose, a brow's tip) still showing: not this state's
            for (int[] q : LiveLayers.blobs(a, w, h, 0.3f)) {
                int in = 0, all = 0;
                for (int y = q[2]; y <= Math.min(h - 1, q[4]); y++) for (int x = q[1]; x <= Math.min(w - 1, q[3]); x++) { int i = y * w + x; if (a[i] > 0.3f) { all++; if (others[i] > 0.5f) in++; } }
                boolean above = q[4] < feature.top() - 2; // wholly above the feature (a brow's tip under the bangs): not this state's either
                if (above) { Box bb = new Box(q[1], q[2], q[3] + 1, q[4] + 1).grow(1, w, h); for (int y = bb.top(); y < bb.bottom(); y++) for (int x = bb.left(); x < bb.right(); x++) a[y * w + x] = 0; }
                else if (all > 0 && in > all * 0.5) { Box bb = new Box(q[1], q[2], q[3] + 1, q[4] + 1).grow(2, w, h); for (int y = bb.top(); y < bb.bottom(); y++) for (int x = bb.left(); x < bb.right(); x++) if (others[y * w + x] > 0.5f || a[y * w + x] < 0.3f) a[y * w + x] = 0; }
            }
        }
        List<int[]> parts = LiveLayers.blobs(a, w, h, 0.3f);
        if (parts.size() > 1) { float[] keep = new float[w * h]; for (int[] q : parts) if (q[0] >= parts.get(0)[0] * 0.05) keep = LiveLayers.max(keep, rect(w, h, new Box(q[1], q[2], q[3], q[4]).grow(2, w, h))); a = LiveLayers.times(a, keep); }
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

    /** A picture with the accessories taken out where it still shows them (each one judged whole: a picture that redrew the place,
     *  such as the bald one where a clip sat on the hair, keeps its own pixels there). */
    private static Img withoutAccessories(Img pic, Img orig, Img clean, float[] cover, List<int[]> blobs, int w, int h) {
        int[] px = null;
        for (int[] b : blobs) {
            Box bb = new Box(b[1], b[2], b[3], b[4]).grow(4, w, h);
            double d = 0; int n = 0;
            for (int y = bb.top(); y < bb.bottom(); y++) for (int x = bb.left(); x < bb.right(); x++) { int i = y * w + x; if (cover[i] > 0.8f) { d += LiveLayers.dist(pic.px()[i], orig.px()[i]) / 1.7320508; n++; } }
            if (n == 0 || d / n > 28) continue;
            if (px == null) px = pic.px().clone();
            for (int y = bb.top(); y < bb.bottom(); y++) for (int x = bb.left(); x < bb.right(); x++) { int i = y * w + x; float c = Math.min(1, cover[i]); if (c > 0.003f) px[i] = LiveLayers.mix(px[i], clean.px()[i], c); }
        }
        return px == null ? pic : new Img(px, w, h);
    }

    /**
     * The front hair in strands (third round): an ahoge (a thin strand standing above the head: what an opening of the hair takes
     * away up top), each side lock (the hair beside the face below the bangs' line) and the bangs. Each overlaps the bangs a little
     * where they meet (drawn over them), so no seam shows when they swing apart.
     */
    private static void frontHair(Result r, Img src, float[] front, int w, int h) {
        float[] hard = threshold(front, 0.5f);
        int rr = Math.max(3, Math.round(r.rx * 0.07f));
        float[] opened = LiveLayers.grow(LiveLayers.grow(hard, w, h, -rr), w, h, rr + 1);
        Box thick = LiveLayers.box(opened, w, h, 0.5f, null);
        float[] thin = new float[w * h]; int yTop = Math.round(r.top + r.ry * 0.15f);
        for (int i = 0; i < thin.length; i++) { int x = i % w, y = i / w; if (y < yTop && Math.abs(x - r.hcx) < r.rx * 0.75f && hard[i] > 0 && opened[i] < 0.5f) thin[i] = 1; }
        float[] ahoge = null, strand = null;
        for (int[] b : LiveLayers.blobs(thin, w, h, 0.5f)) {
            if (b[0] < rr * rr * 3) break;
            if (thick.empty() || b[2] > thick.top() - rr) continue; // it must stand above the hair
            strand = LiveLayers.times(thin, rect(w, h, new Box(b[1], b[2], b[3], b[4]).grow(1, w, h)));
            ahoge = LiveLayers.times(front, LiveLayers.grow(strand, w, h, 3));
            break;
        }
        float line = r.hcy - r.ry * 0.3f, reach = r.rx * 0.62f;
        float[][] side = new float[2][]; float[] taken = new float[w * h];
        for (int e = 0; e < 2; e++) {
            float[] region = new float[w * h];
            for (int i = 0; i < region.length; i++) { int x = i % w, y = i / w; float dx = x - r.hcx; if (y > line && Math.abs(dx) > reach && (dx < 0) == (e == 0)) region[i] = 1; }
            float[] m = LiveLayers.times(front, LiveLayers.blur(region, w, h, 1));
            if (share(m, front) < 0.03) continue;
            side[e] = m; taken = LiveLayers.max(taken, LiveLayers.grow(region, w, h, -6));
        }
        float[] bangs = LiveLayers.minus(front, taken);
        if (strand != null) bangs = LiveLayers.minus(bangs, LiveLayers.grow(strand, w, h, 3)); // all of it, edge too (no ghost left)
        add(r, "hair_front", -1, side[0] == null && side[1] == null && ahoge == null ? "" : "bangs", src, bangs, LiveLayers.box(bangs, w, h, 0.02f, null), w, h);
        if (ahoge != null) add(r, "hair_front", -1, "ahoge", src, ahoge, LiveLayers.box(ahoge, w, h, 0.02f, null).grow(1, w, h), w, h);
        else r.missing.add("ahoge");
        for (int e = 0; e < 2; e++) if (side[e] != null) add(r, "hair_front", e, "side", src, side[e], LiveLayers.box(side[e], w, h, 0.02f, null), w, h);
    }

    /** A piece whose rim takes its inside's color: its edge pixels were mixed with what lay behind it (and un-mixed from the
     *  background, which overshoots), and drawn over something else they would show as a colored ring. Its drawn outline, darker
     *  than it, stays. */
    static Piece bled(Piece p) {
        Img im = p.img(); int bw = im.w(), bh = im.h(); int[] px = im.px(), out = px.clone();
        List<Integer> core = new ArrayList<>(); for (int c : px) if ((c >>> 24) >= 250) core.add(c);
        if (core.size() < 20) return p;
        int mid = median(core); boolean[] good = new boolean[px.length];
        for (int i = 0; i < px.length; i++) good[i] = (px[i] >>> 24) >= 240 && LiveLayers.dist(px[i], mid) / 1.7320508 < 45;
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            int i = y * bw + x, a = px[i] >>> 24; if (a == 0 || good[i] || lum(px[i]) < lum(mid) - 35) continue; // a drawn outline stays
            long r = 0, g = 0, b = 0, n = 0;
            for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) {
                int xx = x + dx, yy = y + dy; if (xx < 0 || yy < 0 || xx >= bw || yy >= bh || !good[yy * bw + xx]) continue;
                int c = px[yy * bw + xx]; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
            }
            if (n > 0) out[i] = a << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            else if (a > 200) out[i] = a << 24 | (mid & 0xFFFFFF);
        }
        return new Piece(p.role(), p.side(), p.shape(), new Img(out, bw, bh), p.box());
    }

    /** The biggest 4-connected piece of a mask, opened by one px first (a one-px rim is no tooth). */
    private static boolean[] largest(boolean[] m, int w, int h) {
        boolean[] er = new boolean[m.length], op = new boolean[m.length];
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) { int i = y * w + x; er[i] = m[i] && m[i - 1] && m[i + 1] && m[i - w] && m[i + w]; }
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) { int i = y * w + x; op[i] = m[i] && (er[i] || er[i - 1] || er[i + 1] || er[i - w] || er[i + w]); }
        int[] label = new int[m.length], stack = new int[m.length]; int best = 0, bestN = 0, next = 0;
        for (int s = 0; s < m.length; s++) {
            if (!op[s] || label[s] != 0) continue;
            next++; int sp = 0, n = 0; stack[sp++] = s; label[s] = next;
            while (sp > 0) { int q = stack[--sp]; n++; int x = q % w; int[] nb = {x > 0 ? q - 1 : -1, x < w - 1 ? q + 1 : -1, q - w, q + w}; for (int t : nb) if (t >= 0 && t < m.length && op[t] && label[t] == 0) { label[t] = next; stack[sp++] = t; } }
            if (n > bestN) { bestN = n; best = next; }
        }
        boolean[] out = new boolean[m.length]; for (int i = 0; i < m.length; i++) out[i] = best != 0 && label[i] == best; return out;
    }
    private static int chroma(int c) { int R = (c >> 16) & 255, G = (c >> 8) & 255, B = c & 255; return Math.max(R, Math.max(G, B)) - Math.min(R, Math.min(G, B)); }
    private static int width(boolean[] m, int w) { int l = w, r = -1; for (int i = 0; i < m.length; i++) if (m[i]) { l = Math.min(l, i % w); r = Math.max(r, i % w); } return r - l + 1; }
    private static int count(boolean[] m) { int n = 0; for (boolean b : m) if (b) n++; return n; }

    /**
     * An open mouth's teeth and tongue (third round), by their color inside its picture: near white and gray up top, pink and
     * light below. The mouth keeps its dark inside where they were, so they can move in it (the teeth with the upper lip, the
     * tongue with the jaw), kept inside its shape.
     */
    private static void splitMouth(Result r, Piece p) {
        Img im = p.img(); int bw = im.w(), bh = im.h(); int[] px = im.px();
        boolean[] teeth = new boolean[px.length], tongue = new boolean[px.length], inside = new boolean[px.length];
        // the mouth's inside: what lies two px in from its edge, and darker than the lips' outline around it (the skin's blend with the
        // dark inside at the rim is the tongue's pink, and skin itself is near white)
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            boolean in = true;
            for (int dy = -3; dy <= 3 && in; dy++) for (int dx = -3; dx <= 3 && in; dx++) { int xx = x + dx, yy = y + dy; in = xx >= 0 && yy >= 0 && xx < bw && yy < bh && (px[yy * bw + xx] >>> 24) >= 200; }
            inside[y * bw + x] = in;
        }
        int nt = 0, ng = 0, n = 0; List<Integer> dark = new ArrayList<>();
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            int i = y * bw + x, c = px[i]; if ((c >>> 24) < 200) continue;
            int R = (c >> 16) & 255, G = (c >> 8) & 255, B = c & 255, mx = Math.max(R, Math.max(G, B)), mn = Math.min(R, Math.min(G, B)); float l = lum(c);
            // teeth sit against the upper lip, so not two px in: near white and gray (skin, and its blend at the rim, is warmer)
            if (l > 205 && mx - mn < 30 && y < bh * 0.7f) { teeth[i] = true; nt++; continue; }
            if (!inside[i]) continue; n++;
            if (R >= 150 && R - G >= 45 && R - B >= 15 && l >= 100 && l <= 215 && y > bh * 0.3f) { tongue[i] = true; ng++; }
            else if (l < 120) dark.add(c);
        }
        int least = Math.max(6, n / 40);
        teeth = largest(teeth, bw, bh); tongue = largest(tongue, bw, bh); nt = count(teeth); ng = count(tongue);
        boolean hasT = nt >= least && width(teeth, bw) >= bw * 0.25f, hasG = ng >= least;
        if (!hasT && !hasG) return;
        int cavity = dark.size() >= 5 ? median(dark) : LiveRig.darker(r.lip, 0.45f);
        int[] mouth = px.clone(), tp = new int[px.length], gp = new int[px.length];
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
            int i = y * bw + x; boolean t = false, g = false;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int xx = x + dx, yy = y + dy; if (xx < 0 || yy < 0 || xx >= bw || yy >= bh) continue;
                int j = yy * bw + xx; t |= hasT && teeth[j]; g |= hasG && tongue[j];
            }
            if (!t && !g) continue;
            int a = px[i] >>> 24; if (a == 0) continue;
            mouth[i] = a << 24 | (cavity & 0xFFFFFF);
            if (t) tp[i] = px[i]; else if (g) gp[i] = px[i];
        }
        int at = r.pieces.indexOf(p);
        r.pieces.set(at, new Piece(p.role(), p.side(), p.shape(), new Img(mouth, bw, bh), p.box()));
        if (hasG) r.pieces.add(at + 1, new Piece("tongue", -1, p.shape(), new Img(gp, bw, bh), p.box()));
        if (hasT) r.pieces.add(at + 1, new Piece("teeth", -1, p.shape(), new Img(tp, bw, bh), p.box()));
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
    static float[] keepNear(float[] m, int w, int h, Box near, double least) { return keepNear(m, w, h, near, least, 0); }
    /** The same, with pieces within gap px of each other counted as one (a bangs' tips cut off from it by a brow drawn the same
     *  dark color in both pictures still belong to it). */
    static float[] keepNear(float[] m, int w, int h, Box near, double least, int gap) {
        float[] own = threshold(m, 0.35f), hard = gap > 0 ? LiveLayers.grow(own, w, h, gap) : own;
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
            if (touches && members.size() >= w * h * least) for (int p : members) if (own[p] >= 0.5f) keep[p] = 1;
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
    /** Small holes inside the character (a pupil that happens to be the background's color): the character's, not background,
     *  or the face under them would show the hair behind through pinholes. Gaps that reach the edge or are large stay open. */
    static float[] pinholes(float[] a, int w, int h) {
        float[] gap = new float[w * h]; for (int i = 0; i < gap.length; i++) gap[i] = a[i] < 0.5f ? 1 : 0;
        int most = Math.max(4, Math.round(w * h * 0.0004f));
        float[] o = null;
        for (int[] b : LiveLayers.blobs(gap, w, h, 0.5f)) {
            if (b[0] > most || b[1] == 0 || b[2] == 0 || b[3] >= w - 1 || b[4] >= h - 1) continue;
            if (o == null) o = a.clone();
            for (int y = b[2]; y < b[4]; y++) for (int x = b[1]; x < b[3]; x++) { int i = y * w + x; if (gap[i] > 0.5f) o[i] = 1; }
        }
        if (o == null) return a;
        float[] filled = new float[w * h]; for (int i = 0; i < o.length; i++) if (o[i] > a[i]) filled[i] = 1;
        filled = LiveLayers.grow(filled, w, h, 1); // the soft rim of each filled hole too
        for (int i = 0; i < o.length; i++) if (filled[i] > 0.5f) o[i] = 1;
        return o;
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
    static float lum(int c) { return 0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255); }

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
        CHANGE.put("no_shine", new double[]{0.00005, 0.01}); CHANGE.put("blush", new double[]{0.0005, 0.05}); CHANGE.put("no_ears", new double[]{0.0002, 0.03});
        CHANGE.put("no_arms", new double[]{0.004, 0.3}); CHANGE.put("no_accessories", new double[]{0.0003, 0.12});
    }
}
