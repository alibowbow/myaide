package dev.jun.gyeot.core;

import dev.jun.gyeot.core.LiveLayers.Img;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Looks at the avatar engine the way 준 sees it: a character is drawn here in layers (as the pictures Nano Banana returns would
 * be: the whole character, bald, faceless, eyes shut, smiling, blank-eyed, every mouth shape, the back hair alone on green;
 * each a little shifted and recolored, as a generated edit is), cut by LiveCut into the rig, played by LiveMotion and LiveRig,
 * and drawn by a small software renderer that does what Canvas.drawBitmapMesh does. Writes contact sheets of expressions,
 * talking and motion to the folder given (default build/live-avatar-frames), and with --check only measures them
 * (LiveAvatarRegression). Also the cut parts one by one.
 */
public final class LiveAvatarFrames {
    static final int W = 768, H = 1024;

    public static void main(String[] args) throws Exception {
        File real = null;
        for (int i = 0; i + 1 < args.length; i++) if ("--real".equals(args[i])) real = new File(args[i + 1]);
        File out = new File(args.length > 0 && args[0].startsWith("--") ? (args.length > 2 ? args[2] : "build/live-avatar-frames") : args.length > 0 ? args[0] : "build/live-avatar-frames");
        out.mkdirs();
        LiveCut.look = (name, m) -> { try { BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB); for (int i = 0; i < m.length; i++) { int v = LiveLayers.clamp255(m[i] * 255); b.setRGB(i % W, i / W, v << 16 | v << 8 | v); } ImageIO.write(b, "png", new File(out, "mask-" + name + ".png")); } catch (Exception e) { throw new RuntimeException(e); } };
        Rig made = makeParts(new Random(7), real, null, null);
        LiveRig rig = made.rig;
        System.out.println("parts: " + rig.parts.size() + " missing: " + made.cut.missing);
        for (LiveRig.Part p : rig.parts) System.out.println("  " + p.role + " " + p.side + " " + p.shape + " " + Math.round(p.w) + "x" + Math.round(p.h));
        // the parts, one by one on a checker
        sheetOfParts(made, new File(out, "parts.png"));
        for (LiveRig.Part p : rig.parts) if (p.role.startsWith("hair")) { Img im = made.images.get(p); BufferedImage bi = new BufferedImage(im.w(), im.h(), BufferedImage.TYPE_INT_ARGB); bi.setRGB(0, 0, im.w(), im.h(), im.px(), 0, im.w()); BufferedImage on = new BufferedImage(im.w(), im.h(), BufferedImage.TYPE_INT_RGB); Graphics2D g = on.createGraphics(); g.setColor(new Color(0x3A4660)); g.fillRect(0, 0, im.w(), im.h()); g.drawImage(bi, 0, 0, null); g.dispose(); ImageIO.write(on, "png", new File(out, "part-" + p.role + ".png")); }
        // expressions
        Map<String, BufferedImage> faces = new LinkedHashMap<>();
        for (String e : LiveMotion.EXPRESSIONS.keySet()) {
            LiveMotion m = new LiveMotion(new Random(1)); double t = 0;
            m.pose(t);
            m.expression(e, 10, 0);
            for (t = 16; t < 900; t += 16) m.pose(t); // settle (no blink falls here: first blink comes after 2.2 s at the earliest? not guaranteed)
            faces.put(e + " " + LiveMotion.EXPRESSIONS.get(e), renderStill(rig, m, t, made));
        }
        grid(faces, 4, new File(out, "expressions.png"));
        // talking: a line, frame by frame
        Map<String, BufferedImage> talk = new LinkedHashMap<>();
        LiveMotion m = new LiveMotion(new Random(2)); double t = 0; m.pose(0);
        m.say("안녕하세요! 오늘 뭐 도와줄까요?", 20, 0);
        for (t = 20; t < 2600; t += 16) {
            LiveMotion.Pose p = m.pose(t);
            if (((int) (t - 20) / 16) % 9 == 0 && talk.size() < 16) talk.put(String.format("%.2fs %s", (t - 20) / 1000, top(p)), render(rig, p, t, made));
            else rig.frame(p, t);
        }
        grid(talk, 4, new File(out, "talking.png"));
        // motion: idle over time and the gestures
        Map<String, BufferedImage> move = new LinkedHashMap<>();
        m = new LiveMotion(new Random(3)); m.pose(0);
        for (t = 0; t < 12000; t += 16) { LiveMotion.Pose p = m.pose(t); if (((int) t / 16) % 94 == 0 && move.size() < 8) move.put(String.format("idle %.1fs", t / 1000), render(rig, p, t, made)); else rig.frame(p, t); }
        for (String g : new String[]{"nod", "shake", "tilt", "hop", "sway", "look_around", "bow", "nuzzle"}) {
            LiveMotion mg = new LiveMotion(new Random(4)); mg.pose(0); double tt;
            for (tt = 16; tt < 400; tt += 16) mg.pose(tt);
            mg.play(g, tt); double at = tt + LiveMotion.length(g) * (g.equals("nod") || g.equals("hop") ? 0.3 : 0.25);
            for (; tt < at; tt += 16) mg.pose(tt);
            move.put(g + " " + LiveMotion.GESTURES.get(g), render(rig, mg.pose(tt), tt, made));
        }
        grid(move, 4, new File(out, "motion.png"));
        // the hair swinging, strand by strand: a shake of the head and a hop, frame by frame, and the settle after
        Map<String, BufferedImage> swing = new LinkedHashMap<>();
        for (String g : new String[]{"shake", "hop"}) {
            LiveMotion mg = new LiveMotion(new Random(6)); mg.pose(0); double tt;
            for (tt = 16; tt < 400; tt += 16) rig.frame(mg.pose(tt), tt);
            mg.play(g, tt); double start = tt, end = tt + LiveMotion.length(g) + 500; int k = 0;
            for (; tt < end; tt += 16) { LiveMotion.Pose p = mg.pose(tt); if (k++ % 8 == 0 && swing.size() < (g.equals("shake") ? 8 : 16)) swing.put(String.format("%s %.2fs", g, (tt - start) / 1000), render(rig, p, tt, made)); else rig.frame(p, tt); }
        }
        grid(swing, 4, new File(out, "swing.png"));
        // gaze: the eyes follow a finger left and right, up and down
        Map<String, BufferedImage> gaze = new LinkedHashMap<>();
        float[][] spots = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        String[] names = {"왼쪽 보기", "오른쪽 보기", "위", "아래"};
        for (int i = 0; i < spots.length; i++) {
            LiveMotion mg = new LiveMotion(new Random(5)); mg.pose(0); double tt;
            mg.touch(spots[i][0], spots[i][1], true, 1);
            for (tt = 16; tt < 700; tt += 16) mg.pose(tt);
            gaze.put(names[i], render(rig, mg.pose(tt), tt, made));
        }
        grid(gaze, 4, new File(out, "gaze.png"));
        System.out.println("frames in " + out.getPath());
    }
    static String top(LiveMotion.Pose p) {
        int best = 0; for (int i = 1; i < p.mouth.length; i++) if (p.mouth[i] > p.mouth[best]) best = i;
        return p.mouth[best] > 0.05f ? LiveMotion.MOUTHS.get(best) + String.format(" %.1f", p.mouth[best]) : "닫힘";
    }

    // ── the drawn test character and its "generated" pictures ───────────────────────
    record Rig(LiveRig rig, LiveCut.Result cut, Map<LiveRig.Part, Img> images, Img master) {}

    static Rig make(Random rnd) {
        Img master = img(draw(new Look()));
        Map<String, Img> pics = new HashMap<>();
        Look bald = new Look(); bald.hair = false; pics.put("bald", gen(bald, rnd));
        Look faceless = new Look(); faceless.features = false; pics.put("faceless", gen(faceless, rnd));
        Look blank = new Look(); blank.iris = false; pics.put("blank_eyes", gen(blank, rnd));
        Look closed = new Look(); closed.eyes = "closed"; pics.put("eyes_closed", gen(closed, rnd));
        Look smile = new Look(); smile.eyes = "smile"; pics.put("eyes_smile", gen(smile, rnd));
        for (String s : new String[]{"a", "i", "u", "e", "o", "smile", "frown"}) { Look l = new Look(); l.mouth = s; pics.put("mouth_" + s, gen(l, rnd)); }
        Look noShine = new Look(); noShine.shine = false; pics.put("no_shine", gen(noShine, rnd));
        Look blush = new Look(); blush.blush = true; pics.put("blush", gen(blush, rnd));
        Look noEars = new Look(); noEars.ears = false; pics.put("no_ears", gen(noEars, rnd));
        Look noArms = new Look(); noArms.arms = false; pics.put("no_arms", gen(noArms, rnd));
        Look noAcc = new Look(); noAcc.accessories = false; pics.put("no_accessories", gen(noAcc, rnd));
        Look back = new Look(); back.onlyBack = true;
        Img backImg = gen(back, rnd);
        Look frontL = new Look(); frontL.onlyFront = true;
        Img frontImg = gen(frontL, rnd);
        float[] frontAlpha = LiveLayers.keyAlpha(frontImg, 0x00FF00);
        float[] backAlpha = LiveLayers.keyAlpha(backImg, 0x00FF00);
        float[] character = LiveLayers.backgroundAlpha(master, LiveLayers.corner(master));
        for (Map.Entry<String, Img> e : pics.entrySet()) {
            double[] range = LiveCut.CHANGE.get(e.getKey());
            LiveLayers.Fit fit = LiveLayers.register(master, e.getValue(), null);
            Img placed = LiveLayers.place(e.getValue(), fit, W, H);
            e.setValue(placed);
            if (range != null) System.out.printf("  %-12s fit %.3f %+.1f %+.1f score %.1f%n", e.getKey(), fit.scale(), fit.dx(), fit.dy(), LiveCut.score(master, placed, character, range[0], range[1]));
        }
        LiveLayers.Fit bf = LiveLayers.register(master, backImg, LiveLayers.layerWeight(master, backImg, backAlpha, character));
        Img backPlaced = LiveLayers.place(backImg, bf, W, H); float[] backA = LiveLayers.place(backAlpha, W, H, bf, W, H);
        LiveLayers.Fit ff = LiveLayers.register(master, frontImg, LiveLayers.layerWeight(master, frontImg, frontAlpha, character));
        System.out.printf("  back fit %.3f %+.1f %+.1f, front fit %.3f %+.1f %+.1f%n", bf.scale(), bf.dx(), bf.dy(), ff.scale(), ff.dx(), ff.dy());
        float[] frontA = LiveLayers.place(frontAlpha, W, H, ff, W, H);
        LiveCut.Result cut = LiveCut.cut(master, character, pics, backPlaced, backA, frontA);
        Map<LiveCut.Piece, String> files = new HashMap<>(); int n = 0;
        for (LiveCut.Piece p : cut.pieces) files.put(p, "p" + (n++) + ".png");
        LiveRig rig = cut.rig(files);
        Map<LiveRig.Part, Img> images = new HashMap<>();
        for (int i = 0; i < cut.pieces.size(); i++) images.put(rig.parts.get(i), cut.pieces.get(i).img());
        return new Rig(rig, cut, images, master);
    }
    /** A generated edit: the look drawn, then moved a pixel or two and its colors nudged, as Nano Banana's edits come back. */
    static Img gen(Look l, Random rnd) { return noisy(draw(l), l.onlyBack || l.onlyFront || l.only != null, rnd); }
    static Img noisy(BufferedImage b, boolean green, Random rnd) {
        BufferedImage moved = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = moved.createGraphics();
        g.setColor(green ? new Color(0x00FF00) : new Color(0xE6E6E6)); g.fillRect(0, 0, W, H);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double s = 1 + (rnd.nextDouble() - 0.5) * 0.01;
        g.translate(W / 2.0 + rnd.nextInt(5) - 2, H / 2.0 + rnd.nextInt(5) - 2); g.scale(s, s); g.translate(-W / 2.0, -H / 2.0);
        g.drawImage(b, 0, 0, null); g.dispose();
        Img img = img(moved);
        int dr = rnd.nextInt(7) - 3, dg = rnd.nextInt(7) - 3, db = rnd.nextInt(7) - 3;
        int[] px = img.px();
        for (int i = 0; i < px.length; i++) {
            int c = px[i]; int noise = rnd.nextInt(5) - 2;
            px[i] = 0xFF000000 | LiveLayers.clamp255(((c >> 16) & 255) + dr + noise) << 16 | LiveLayers.clamp255(((c >> 8) & 255) + dg + noise) << 8 | LiveLayers.clamp255((c & 255) + db + noise);
        }
        return img;
    }

    // ── the fourth form: one part alone on green per step, as LiveAvatarPlan asks Nano Banana 3 for, cut by LiveParts ──
    static Look lookFor(String key) {
        Look l = new Look();
        switch (key) {
            case "blank_eyes" -> { l.only = "eyes"; l.iris = false; }
            case "eyes_closed" -> { l.only = "eyes"; l.eyes = "closed"; }
            case "eyes_smile" -> { l.only = "eyes"; l.eyes = "smile"; }
            default -> { if (key.startsWith("mouth_")) { l.only = "mouth"; l.mouth = key.substring(6); } else l.only = key; }
        }
        return l;
    }
    /** The picture Nano Banana would return for a step: that part alone on green (a kept part only where it shows). */
    static BufferedImage partPicture(LiveAvatarPlan.Step s, BufferedImage full) {
        BufferedImage part = draw(lookFor(s.key()));
        if (s.kind() == LiveAvatarPlan.Kind.KEEP) for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int c = part.getRGB(x, y), f = full.getRGB(x, y);
            if ((c & 0xFFFFFF) == 0x00FF00) continue;
            int d = Math.abs(((c >> 16) & 255) - ((f >> 16) & 255)) + Math.abs(((c >> 8) & 255) - ((f >> 8) & 255)) + Math.abs((c & 255) - (f & 255));
            if (d > 60) part.setRGB(x, y, 0xFF00FF00);
        }
        return part;
    }
    /** The sheet Nano Banana would return for an expression step: each cell's eye or mouth cut from a drawing of that look,
     *  drawn a little bigger than on the character (scale 1.4, as a model draws a sheet), centered in its cell on green, then
     *  nudged as a generated picture is. */
    static Img sheetPicture(LiveAvatarPlan.Step s, Random rnd) {
        boolean eyes = "eye_sheet".equals(s.key());
        int sw = eyes ? 512 : 768, sh = eyes ? 768 : 512, cols = LiveAvatarPlan.cols(s), rows = LiveAvatarPlan.rows(s);
        int cw = sw / cols, ch = sh / rows;
        BufferedImage sheet = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x00FF00)); g.fillRect(0, 0, sw, sh);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        String[] what = LiveAvatarPlan.cells(s);
        for (int i = 0; i < what.length; i++) {
            Look l = new Look();
            if (eyes) { l.only = "eyes"; l.eyes = what[i]; } else { l.only = "mouth"; l.mouth = what[i]; }
            BufferedImage d = draw(l);
            int x0 = eyes ? (i % 2 == 0 ? 0 : W / 2) : 0, x1 = eyes ? (i % 2 == 0 ? W / 2 : W) : W;
            int l0 = W, t0 = H, r0 = -1, b0 = -1;
            for (int y = 0; y < H; y++) for (int x = x0; x < x1; x++) if ((d.getRGB(x, y) & 0xFFFFFF) != 0x00FF00) { l0 = Math.min(l0, x); t0 = Math.min(t0, y); r0 = Math.max(r0, x + 1); b0 = Math.max(b0, y + 1); }
            if (r0 < 0) continue;
            double k = 1.4; int pw = (int) Math.round((r0 - l0) * k), ph = (int) Math.round((b0 - t0) * k);
            int cx = (i % cols) * cw + cw / 2 + rnd.nextInt(7) - 3, cy = (i / cols) * ch + ch / 2 + rnd.nextInt(7) - 3;
            g.drawImage(d.getSubimage(l0, t0, r0 - l0, b0 - t0), cx - pw / 2, cy - ph / 2, pw, ph, null);
        }
        g.dispose();
        Img img = img(sheet); int[] px = img.px();
        for (int i = 0; i < px.length; i++) {
            int c = px[i], noise = rnd.nextInt(5) - 2;
            px[i] = 0xFF000000 | LiveLayers.clamp255(((c >> 16) & 255) + noise) << 16 | LiveLayers.clamp255(((c >> 8) & 255) + noise) << 8 | LiveLayers.clamp255((c & 255) + noise);
        }
        return img;
    }
    /** 준's folder as the app saves it to 들퍼레's 아바타 확인: avatar-<id>-base.png, avatar-<id>-<step>-<try>.png, avatar-<id>-report-<time>.json. */
    static org.json.JSONObject report(File dir) throws Exception {
        if (dir == null) return null;
        File[] r = dir.listFiles((d, n) -> n.endsWith(".json") && n.contains("report"));
        if (r == null || r.length == 0) return null;
        java.util.Arrays.sort(r, (x, y) -> x.getName().compareTo(y.getName()));
        return new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(r[r.length - 1].toPath()), java.nio.charset.StandardCharsets.UTF_8));
    }
    /** The try the app chose for a step (its file name), from the report. */
    static String chosen(File dir, String step) throws Exception {
        org.json.JSONObject r = report(dir); if (r == null) return null;
        org.json.JSONObject st = r.optJSONObject("steps"); if (st == null || st.optJSONObject(step) == null) return null;
        String f = st.getJSONObject(step).optString("file"); return f.isEmpty() ? null : f;
    }
    /** A step's picture: <step>.png, the chosen try, or its last try. */
    static File found(File dir, String step, String chosen) {
        File plain = new File(dir, step + ".png"); if (plain.exists()) return plain;
        File[] all = dir.listFiles((d, n) -> chosen != null ? n.endsWith("-" + chosen) : n.matches(".*-" + java.util.regex.Pattern.quote(step) + "(-[0-9]+)?\\.(png|jpe?g|webp)"));
        if (all == null || all.length == 0) return null;
        java.util.Arrays.sort(all, (x, y) -> x.getName().compareTo(y.getName()));
        return all[all.length - 1];
    }
    /** The rig from one picture per step: drawn here (dir null), or 준's real pictures (dir: base.png and <step>.png). */
    static Rig makeParts(Random rnd, File dir, Map<String, Img> pictures, Map<String, LiveParts.Try> tries) throws Exception {
        BufferedImage full = dir == null ? draw(new Look()) : ImageIO.read(found(dir, "base", null));
        Img master = img(full);
        int key = LiveLayers.chooseKey(master);
        org.json.JSONObject report = report(dir);
        if (report != null) key = report.optInt("key", key);
        float[] character = LiveLayers.backgroundAlpha(master, LiveLayers.corner(master));
        Map<String, LiveParts.Layer> layers = new LinkedHashMap<>();
        for (LiveAvatarPlan.Step s : LiveAvatarPlan.STEPS) {
            Img pic;
            if (dir == null) pic = s.kind() == LiveAvatarPlan.Kind.SHEET ? sheetPicture(s, rnd) : noisy(partPicture(s, full), true, rnd);
            else { File f = found(dir, s.key(), chosen(dir, s.key())); if (f == null) { System.out.println("  " + s.key() + ": 그림 없음"); continue; } pic = img(ImageIO.read(f)); }
            LiveParts.Try t = LiveParts.measure(master, character, s, pic, key);
            System.out.printf("  %-12s %-6s score %6.1f fit %.3f %+.1f %+.1f %s%n", s.key(), s.kind(), t.score(), t.fit().scale(), t.fit().dx(), t.fit().dy(), t.why());
            if (pictures != null) pictures.put(s.key(), pic);
            if (tries != null) tries.put(s.key(), t);
            if (t.usable()) layers.put(s.key(), t.layer());
        }
        LiveCut.Result cut = LiveParts.cut(master, character, layers);
        Map<LiveCut.Piece, String> files = new HashMap<>(); int n = 0;
        for (LiveCut.Piece p : cut.pieces) files.put(p, "p" + (n++) + ".png");
        LiveRig rig = cut.rig(files);
        Map<LiveRig.Part, Img> images = new HashMap<>();
        for (int i = 0; i < cut.pieces.size(); i++) images.put(rig.parts.get(i), cut.pieces.get(i).img());
        return new Rig(rig, cut, images, master);
    }
    static final class Look { boolean hair = true, features = true, iris = true, shine = true, blush, ears = true, arms = true, accessories = true, onlyBack, onlyFront; String eyes = "open", mouth = "closed"; String only; }
    /** Whether a drawing of l draws this part (only: one part alone on green, as Nano Banana's part pictures). */
    static boolean on(Look l, String part) { return l.only == null || l.only.equals(part); }

    static BufferedImage draw(Look l) {
        BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(l.onlyBack || l.onlyFront || l.only != null ? new Color(0x00FF00) : new Color(0xE6E6E6)); g.fillRect(0, 0, W, H);
        Color hairC = new Color(0x6B3E2E), hairD = new Color(0x4A2A20), skin = new Color(0xFFE1CF), skinS = new Color(0xF2C4AE), shirt = new Color(0x5B7BD5), shirtD = new Color(0x41589E);
        double cx = 384, cy = 330, fr = 150; // face center and half width
        // back hair
        if ((l.hair && !l.onlyFront || l.onlyBack) && on(l, "hair_back")) {
            g.setColor(hairD);
            g.fill(new java.awt.geom.RoundRectangle2D.Double(cx - 205, cy - 150, 410, 560, 180, 160));
        }
        if (l.onlyBack) { g.dispose(); return b; }
        if (l.onlyFront) l.hair = true;
        if (!l.onlyFront) {
        // body
        if (on(l, "head")) { g.setColor(skin); g.fillRect((int) cx - 45, (int) cy + 120, 90, 120);
        g.setColor(skinS); g.fillRect((int) cx - 45, (int) cy + 150, 90, 18); }
        GeneralPath body = new GeneralPath();
        body.moveTo(cx - 70, cy + 215); body.curveTo(cx - 200, cy + 230, cx - 235, cy + 300, cx - 250, H); body.lineTo(cx + 250, H); body.curveTo(cx + 235, cy + 300, cx + 200, cy + 230, cx + 70, cy + 215); body.closePath();
        if (on(l, "torso")) { g.setColor(shirt); g.fill(body);
        g.setColor(shirtD); g.setStroke(new BasicStroke(5)); g.draw(body);
        g.setColor(Color.WHITE); GeneralPath collar = new GeneralPath(); collar.moveTo(cx - 70, cy + 215); collar.lineTo(cx, cy + 300); collar.lineTo(cx + 70, cy + 215); collar.closePath(); g.fill(collar);
        if (l.accessories) { g.setColor(new Color(0xE0506A)); GeneralPath bow = new GeneralPath(); bow.moveTo(cx, cy + 260); bow.lineTo(cx - 40, cy + 240); bow.lineTo(cx - 40, cy + 285); bow.closePath(); bow.moveTo(cx, cy + 260); bow.lineTo(cx + 40, cy + 240); bow.lineTo(cx + 40, cy + 285); bow.closePath(); g.fill(bow); g.setColor(new Color(0xB83A52)); g.fill(new Ellipse2D.Double(cx - 9, cy + 251, 18, 18)); }
        }
        // arms: sleeves hanging from the shoulders, the hands below
        if (l.arms && on(l, "arms")) for (int side = -1; side <= 1; side += 2) {
            GeneralPath arm = new GeneralPath(); double sx = cx + side * 175;
            arm.moveTo(sx - side * 10, cy + 228); arm.curveTo(sx + side * 55, cy + 240, sx + side * 75, cy + 330, sx + side * 72, cy + 470);
            arm.lineTo(sx + side * 20, cy + 480); arm.curveTo(sx + side * 18, cy + 380, sx - side * 5, cy + 300, sx - side * 30, cy + 260); arm.closePath();
            g.setColor(shirt); g.fill(arm); g.setColor(shirtD); g.setStroke(new BasicStroke(4)); g.draw(arm);
            g.setColor(skin); g.fill(new Ellipse2D.Double(sx + side * 46 - 24, cy + 468, 48, 58));
            g.setColor(new Color(0xC99A86)); g.setStroke(new BasicStroke(2.5f)); g.draw(new Ellipse2D.Double(sx + side * 46 - 24, cy + 468, 48, 58));
        }
        // ears and head
        if (l.ears && on(l, "head")) { g.setColor(skin); g.fill(new Ellipse2D.Double(cx - fr - 24, cy - 10, 46, 66)); g.fill(new Ellipse2D.Double(cx + fr - 22, cy - 10, 46, 66)); g.setColor(skinS); g.fill(new Ellipse2D.Double(cx - fr - 14, cy + 6, 18, 32)); g.fill(new Ellipse2D.Double(cx + fr - 4, cy + 6, 18, 32)); }
        GeneralPath face = new GeneralPath();
        face.moveTo(cx - fr, cy - 60); face.curveTo(cx - fr, cy - 200, cx + fr, cy - 200, cx + fr, cy - 60);
        face.curveTo(cx + fr, cy + 60, cx + 60, cy + 150, cx, cy + 165); face.curveTo(cx - 60, cy + 150, cx - fr, cy + 60, cx - fr, cy - 60); face.closePath();
        if (on(l, "head")) { g.setColor(skin); g.fill(face);
        g.setColor(new Color(0xC99A86)); g.setStroke(new BasicStroke(3)); g.draw(face); }
        if (l.blush && l.only == null) { g.setColor(new Color(255, 120, 140, 95)); for (int side = -1; side <= 1; side += 2) g.fill(new Ellipse2D.Double(cx + side * 78 - 30, cy + 62, 60, 26)); }
        if (l.features) {
            // nose
            if (on(l, "head")) { g.setColor(new Color(0xD9A38E)); g.fill(new Ellipse2D.Double(cx - 5, cy + 60, 10, 8)); }
            for (int side = -1; side <= 1; side += 2) {
                double ex = cx + side * 62, ey = cy + 20;
                // brows
                if (on(l, "brows")) { g.setColor(hairD); g.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                GeneralPath brow = new GeneralPath(); brow.moveTo(ex - 34, ey - 62 + (side < 0 ? 4 : -2) * 0); brow.quadTo(ex, ey - 78, ex + 34, ey - 64); g.draw(brow); }
                if ("irises".equals(l.only)) { // the irises alone, inside where the whites are
                    java.awt.Shape clip = g.getClip(); g.clip(new Ellipse2D.Double(ex - 38, ey - 32, 76, 62));
                    g.setColor(new Color(0x7E4FC0)); g.fill(new Ellipse2D.Double(ex - 26, ey - 30, 52, 60));
                    g.setColor(new Color(0x3A1F66)); g.fill(new Ellipse2D.Double(ex - 13, ey - 12, 26, 30));
                    g.setColor(new Color(0xB89AF0)); g.fill(new Ellipse2D.Double(ex - 18, ey + 8, 36, 16));
                    if (l.shine) { g.setColor(Color.WHITE); g.fill(new Ellipse2D.Double(ex + 2, ey - 22, 16, 16)); g.fill(new Ellipse2D.Double(ex - 15, ey + 9, 8, 8)); }
                    g.setClip(clip); continue;
                }
                if (!on(l, "eyes")) continue;
                if ("open".equals(l.eyes)) {
                    Ellipse2D white = new Ellipse2D.Double(ex - 38, ey - 32, 76, 62);
                    g.setColor(Color.WHITE); g.fill(white);
                    if (l.iris) {
                        java.awt.Shape clip = g.getClip(); g.clip(white);
                        g.setColor(new Color(0x7E4FC0)); g.fill(new Ellipse2D.Double(ex - 26, ey - 30, 52, 60));
                        g.setColor(new Color(0x3A1F66)); g.fill(new Ellipse2D.Double(ex - 13, ey - 12, 26, 30));
                        g.setColor(new Color(0xB89AF0)); g.fill(new Ellipse2D.Double(ex - 18, ey + 8, 36, 16));
                        if (l.shine) { g.setColor(Color.WHITE); g.fill(new Ellipse2D.Double(ex + 2, ey - 22, 16, 16)); g.fill(new Ellipse2D.Double(ex - 15, ey + 9, 8, 8)); }
                        g.setClip(clip);
                    }
                    g.setColor(new Color(0x2B1B22)); g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    GeneralPath lash = new GeneralPath(); lash.moveTo(ex - 44, ey - 10); lash.quadTo(ex - 10, ey - 44, ex + 44, ey - 22); g.draw(lash);
                    g.setStroke(new BasicStroke(3)); GeneralPath low = new GeneralPath(); low.moveTo(ex - 26, ey + 30); low.quadTo(ex, ey + 36, ex + 26, ey + 30); g.draw(low);
                } else if ("closed".equals(l.eyes)) {
                    g.setColor(new Color(0x2B1B22)); g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    GeneralPath lid = new GeneralPath(); lid.moveTo(ex - 40, ey + 4); lid.quadTo(ex, ey + 26, ex + 40, ey + 4); g.draw(lid);
                    g.setStroke(new BasicStroke(4)); g.drawLine((int) ex - 30, (int) ey + 14, (int) ex - 40, (int) ey + 24); g.drawLine((int) ex + 30, (int) ey + 14, (int) ex + 40, (int) ey + 24);
                } else {
                    g.setColor(new Color(0x2B1B22)); g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    GeneralPath lid = new GeneralPath(); lid.moveTo(ex - 38, ey + 12); lid.quadTo(ex, ey - 22, ex + 38, ey + 12); g.draw(lid);
                }
            }
            // mouth
            double my = cy + 105;
            if (on(l, "mouth")) {
            g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Color in = new Color(0x7A2E3C), tongue = new Color(0xE57A8A), line = new Color(0x8E3E4C);
            switch (l.mouth) {
                case "closed" -> { g.setColor(line); GeneralPath p = new GeneralPath(); p.moveTo(cx - 18, my); p.quadTo(cx, my + 7, cx + 18, my); g.draw(p); }
                case "a" -> { Ellipse2D o = new Ellipse2D.Double(cx - 24, my - 14, 48, 44); g.setColor(in); g.fill(o); java.awt.Shape c0 = g.getClip(); g.clip(o); g.setColor(Color.WHITE); g.fillRect((int) cx - 24, (int) my - 14, 48, 9); g.setColor(tongue); g.fill(new Ellipse2D.Double(cx - 16, my + 10, 32, 22)); g.setClip(c0); }
                case "i" -> { g.setColor(in); g.fill(new Ellipse2D.Double(cx - 32, my - 8, 64, 20)); g.setColor(Color.WHITE); g.fillRect((int) cx - 26, (int) my - 5, 52, 7); }
                case "u" -> { g.setColor(in); g.fill(new Ellipse2D.Double(cx - 10, my - 8, 20, 18)); g.setColor(line); g.draw(new Ellipse2D.Double(cx - 12, my - 10, 24, 22)); }
                case "e" -> { Ellipse2D o = new Ellipse2D.Double(cx - 28, my - 10, 56, 30); g.setColor(in); g.fill(o); java.awt.Shape c0 = g.getClip(); g.clip(o); g.setColor(Color.WHITE); g.fillRect((int) cx - 28, (int) my - 10, 56, 7); g.setColor(tongue); g.fill(new Ellipse2D.Double(cx - 15, my + 5, 30, 14)); g.setClip(c0); }
                case "o" -> { g.setColor(in); g.fill(new Ellipse2D.Double(cx - 18, my - 14, 36, 40)); }
                case "smile" -> { g.setColor(in); GeneralPath p = new GeneralPath(); p.moveTo(cx - 30, my - 4); p.quadTo(cx, my + 4, cx + 30, my - 4); p.quadTo(cx, my + 40, cx - 30, my - 4); g.fill(p); g.setColor(tongue); g.fill(new Ellipse2D.Double(cx - 12, my + 12, 24, 10)); }
                case "frown" -> { g.setColor(line); GeneralPath p = new GeneralPath(); p.moveTo(cx - 20, my + 8); p.quadTo(cx, my - 8, cx + 20, my + 8); g.draw(p); }
                default -> {}
            }
            }
        }
        }
        // front hair: bangs and side locks
        if (l.hair && on(l, "hair_front")) {
            g.setColor(hairC);
            GeneralPath top = new GeneralPath();
            top.moveTo(cx - fr - 18, cy + 10); top.curveTo(cx - fr - 30, cy - 230, cx + fr + 30, cy - 230, cx + fr + 18, cy + 10);
            top.lineTo(cx + fr - 10, cy - 50); top.lineTo(cx + 95, cy - 30); top.lineTo(cx + 70, cy - 70); top.lineTo(cx + 35, cy - 25); top.lineTo(cx + 10, cy - 75);
            top.lineTo(cx - 20, cy - 28); top.lineTo(cx - 50, cy - 72); top.lineTo(cx - 85, cy - 32); top.lineTo(cx - 105, cy - 70); top.lineTo(cx - fr + 10, cy - 45); top.closePath();
            g.fill(top);
            for (int side = -1; side <= 1; side += 2) {
                GeneralPath lock = new GeneralPath(); double x0 = cx + side * (fr + 34);
                lock.moveTo(x0 - side * 28, cy - 70); lock.curveTo(x0 + side * 25, cy + 60, x0 + side * 14, cy + 200, x0 + side * 32, cy + 300);
                lock.lineTo(x0 - side * 14, cy + 255); lock.curveTo(x0 - side * 22, cy + 150, x0 - side * 18, cy + 60, x0 - side * 45, cy - 60); lock.closePath();
                g.fill(lock);
            }
            // an ahoge standing up from the crown
            g.setStroke(new BasicStroke(13, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            GeneralPath ah = new GeneralPath(); ah.moveTo(cx + 4, cy - 160); ah.curveTo(cx - 6, cy - 215, cx + 45, cy - 240, cx + 58, cy - 212); g.draw(ah);
            g.setColor(hairD); g.setStroke(new BasicStroke(3)); g.draw(top);
            g.setColor(new Color(0xA0705C)); g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            GeneralPath shine = new GeneralPath(); shine.moveTo(cx - 90, cy - 150); shine.quadTo(cx, cy - 175, cx + 90, cy - 150); g.draw(shine);
            if (l.accessories && !l.onlyFront) { // a hair clip (kept with the front hair) on the bangs
                java.awt.geom.AffineTransform at = g.getTransform(); g.rotate(-0.4, cx + 92, cy - 110);
                g.setColor(new Color(0xF2C94C)); g.fill(new java.awt.geom.RoundRectangle2D.Double(cx + 62, cy - 120, 60, 18, 10, 10));
                g.setColor(new Color(0xE0506A)); g.fill(new Ellipse2D.Double(cx + 80, cy - 125, 26, 26)); g.setTransform(at);
            }
        }
        g.dispose();
        return b;
    }

    // ── the software renderer (what Canvas.drawBitmapMesh and the clip layer do) ─────
    static BufferedImage renderStill(LiveRig rig, LiveMotion m, double t, Rig made) { return render(rig, m.pose(t), t, made); }
    static BufferedImage render(LiveRig rig, LiveMotion.Pose p, double t, Rig made) {
        List<LiveRig.Draw> draws = rig.frame(p, t);
        float[] canvas = new float[W * H * 4];
        for (int i = 0; i < W * H; i++) { canvas[i * 4] = 0x3A / 255f; canvas[i * 4 + 1] = 0x46 / 255f; canvas[i * 4 + 2] = 0x60 / 255f; canvas[i * 4 + 3] = 1; }
        for (LiveRig.Draw d : draws) {
            if (d.shape != null) { shape(canvas, d.shape); continue; }
            Img tex = made.images.get(d.part);
            if (d.clip == null) { mesh(canvas, tex, d.part, d.verts, d.alpha); continue; }
            float[] layer = new float[W * H * 4], mask = new float[W * H * 4];
            mesh(layer, tex, d.part, d.verts, d.alpha);
            mesh(mask, made.images.get(d.clip), d.clip, d.clipVerts, 1);
            for (int i = 0; i < W * H; i++) { float a = mask[i * 4 + 3]; for (int c = 0; c < 4; c++) layer[i * 4 + c] *= a; }
            over(canvas, layer);
        }
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < W * H; i++) {
            int r = LiveLayers.clamp255(canvas[i * 4] * 255), g = LiveLayers.clamp255(canvas[i * 4 + 1] * 255), b = LiveLayers.clamp255(canvas[i * 4 + 2] * 255);
            out.setRGB(i % W, i / W, r << 16 | g << 8 | b);
        }
        return out;
    }
    /** Premultiplied src over dst. */
    static void over(float[] dst, float[] src) {
        for (int i = 0; i < W * H; i++) { float a = src[i * 4 + 3]; if (a <= 0) continue; for (int c = 0; c < 4; c++) dst[i * 4 + c] = src[i * 4 + c] + dst[i * 4 + c] * (1 - a); }
    }
    /** A part's picture mapped through its mesh: every cell two triangles, each pixel sampled back from the picture (bilinear). */
    static void mesh(float[] dst, Img tex, LiveRig.Part part, float[] verts, float alpha) {
        int cols = part.cols, rows = part.rows;
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            int a = r * (cols + 1) + c, b = a + 1, d = a + cols + 1, e = d + 1;
            tri(dst, tex, part, verts, a, b, e, alpha); tri(dst, tex, part, verts, a, e, d, alpha);
        }
    }
    static void tri(float[] dst, Img tex, LiveRig.Part part, float[] v, int i0, int i1, int i2, float alpha) {
        float x0 = v[i0 * 2], y0 = v[i0 * 2 + 1], x1 = v[i1 * 2], y1 = v[i1 * 2 + 1], x2 = v[i2 * 2], y2 = v[i2 * 2 + 1];
        float u0 = part.rest[i0 * 2] - part.x, w0 = part.rest[i0 * 2 + 1] - part.y, u1 = part.rest[i1 * 2] - part.x, w1 = part.rest[i1 * 2 + 1] - part.y, u2 = part.rest[i2 * 2] - part.x, w2 = part.rest[i2 * 2 + 1] - part.y;
        float sx = tex.w() / part.w, sy = tex.h() / part.h;
        float den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2); if (Math.abs(den) < 1e-6) return;
        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2)))), maxX = Math.min(W - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2)))), maxY = Math.min(H - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        for (int y = minY; y <= maxY; y++) for (int x = minX; x <= maxX; x++) {
            float px = x + 0.5f, py = y + 0.5f;
            float l0 = ((y1 - y2) * (px - x2) + (x2 - x1) * (py - y2)) / den, l1 = ((y2 - y0) * (px - x2) + (x0 - x2) * (py - y2)) / den, l2 = 1 - l0 - l1;
            if (l0 < -1e-4 || l1 < -1e-4 || l2 < -1e-4) continue;
            float u = (l0 * u0 + l1 * u1 + l2 * u2) * sx - 0.5f, w = (l0 * w0 + l1 * w1 + l2 * w2) * sy - 0.5f;
            int c = LiveLayers.sample(tex, u, w);
            float a = ((c >>> 24) / 255f) * alpha; if (a <= 0.002f) continue;
            int i = (y * W + x) * 4;
            dst[i] = ((c >> 16) & 255) / 255f * a + dst[i] * (1 - a);
            dst[i + 1] = ((c >> 8) & 255) / 255f * a + dst[i + 1] * (1 - a);
            dst[i + 2] = (c & 255) / 255f * a + dst[i + 2] * (1 - a);
            dst[i + 3] = a + dst[i + 3] * (1 - a);
        }
    }
    static void shape(float[] dst, LiveRig.Shape s) {
        float ca = ((s.color >>> 24) & 255) / 255f, cr = ((s.color >> 16) & 255) / 255f, cg = ((s.color >> 8) & 255) / 255f, cb = (s.color & 255) / 255f;
        if (s.type == LiveRig.Shape.ELLIPSE) {
            for (int y = Math.max(0, (int) (s.cy - s.ry - 2)); y < Math.min(H, (int) (s.cy + s.ry + 2)); y++) for (int x = Math.max(0, (int) (s.cx - s.rx - 2)); x < Math.min(W, (int) (s.cx + s.rx + 2)); x++) {
                float dx = (x + 0.5f - s.cx) / s.rx, dy = (y + 0.5f - s.cy) / s.ry, d = (float) Math.sqrt(dx * dx + dy * dy);
                float cov = s.soft ? Math.max(0, 1 - d) : Math.max(0, Math.min(1, (1 - d) * Math.min(s.rx, s.ry) + 0.5f));
                put(dst, x, y, cr, cg, cb, ca * cov);
            }
        } else if (s.type == LiveRig.Shape.FILL) {
            fill(dst, s, cr, cg, cb, ca);
        } else if (s.type == LiveRig.Shape.STROKE) {
            float hw = s.width / 2; float[] p = s.points;
            float minX = W, minY = H, maxX = 0, maxY = 0;
            for (int i = 0; i < p.length; i += 2) { minX = Math.min(minX, p[i]); maxX = Math.max(maxX, p[i]); minY = Math.min(minY, p[i + 1]); maxY = Math.max(maxY, p[i + 1]); }
            for (int y = Math.max(0, (int) (minY - hw - 2)); y < Math.min(H, (int) (maxY + hw + 2)); y++) for (int x = Math.max(0, (int) (minX - hw - 2)); x < Math.min(W, (int) (maxX + hw + 2)); x++) {
                float best = Float.MAX_VALUE;
                for (int i = 0; i + 3 < p.length; i += 2) best = Math.min(best, seg(x + 0.5f, y + 0.5f, p[i], p[i + 1], p[i + 2], p[i + 3]));
                float cov = Math.max(0, Math.min(1, hw - best + 0.5f));
                if (cov > 0) put(dst, x, y, cr, cg, cb, ca * cov);
            }
        }
    }
    /** A filled polygon (a sparkle in the eye, the shadow under the chin): coverage from the distance to its edge, blurred when soft. */
    static void fill(float[] dst, LiveRig.Shape s, float cr, float cg, float cb, float ca) {
        float[] p = s.points; if (p == null || p.length < 6) return;
        float f = s.soft ? 7 : 1;
        float minX = W, minY = H, maxX = 0, maxY = 0;
        for (int i = 0; i < p.length; i += 2) { minX = Math.min(minX, p[i]); maxX = Math.max(maxX, p[i]); minY = Math.min(minY, p[i + 1]); maxY = Math.max(maxY, p[i + 1]); }
        int n = p.length / 2;
        for (int y = Math.max(0, (int) (minY - f - 2)); y < Math.min(H, (int) (maxY + f + 2)); y++) for (int x = Math.max(0, (int) (minX - f - 2)); x < Math.min(W, (int) (maxX + f + 2)); x++) {
            float px = x + 0.5f, py = y + 0.5f; boolean in = false; float best = Float.MAX_VALUE;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                float xi = p[i * 2], yi = p[i * 2 + 1], xj = p[j * 2], yj = p[j * 2 + 1];
                if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) in = !in;
                best = Math.min(best, seg(px, py, xi, yi, xj, yj));
            }
            float cov = s.soft ? (in ? Math.min(1, 0.5f + best / (2 * f)) : Math.max(0, 0.5f - best / (2 * f))) : (in ? Math.min(1, best + 0.5f) : Math.max(0, 0.5f - best));
            if (cov > 0) put(dst, x, y, cr, cg, cb, ca * cov);
        }
    }
    static float seg(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy; float t = l == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l));
        float qx = ax + t * dx - px, qy = ay + t * dy - py; return (float) Math.sqrt(qx * qx + qy * qy);
    }
    static void put(float[] dst, int x, int y, float r, float g, float b, float a) {
        int i = (y * W + x) * 4; dst[i] = r * a + dst[i] * (1 - a); dst[i + 1] = g * a + dst[i + 1] * (1 - a); dst[i + 2] = b * a + dst[i + 2] * (1 - a); dst[i + 3] = a + dst[i + 3] * (1 - a);
    }

    // ── sheets ───────────────────────────────────────────────────────────────────────
    static void grid(Map<String, BufferedImage> frames, int cols, File file) throws Exception {
        int cw = 300, ch = 400, n = frames.size(), rows = (n + cols - 1) / cols;
        BufferedImage sheet = new BufferedImage(cols * cw, rows * (ch + 28), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics(); g.setColor(Color.WHITE); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16)); int k = 0;
        for (Map.Entry<String, BufferedImage> e : frames.entrySet()) {
            int x = (k % cols) * cw, y = (k / cols) * (ch + 28);
            // the head and shoulders
            g.drawImage(e.getValue(), x, y, x + cw, y + ch, 384 - 240, 90, 384 + 240, 90 + 640, null);
            g.setColor(Color.BLACK); g.drawString(e.getKey(), x + 6, y + ch + 20); k++;
        }
        g.dispose(); ImageIO.write(sheet, "png", file);
    }
    static void sheetOfParts(Rig made, File file) throws Exception {
        int n = made.rig.parts.size(), cols = 6, cell = 180, rows = (n + cols - 1) / cols;
        BufferedImage sheet = new BufferedImage(cols * cell, rows * (cell + 22), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics(); g.setColor(Color.WHITE); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        for (int i = 0; i < n; i++) {
            LiveRig.Part p = made.rig.parts.get(i); Img im = made.images.get(p);
            int x = (i % cols) * cell, y = (i / cols) * (cell + 22);
            for (int yy = 0; yy < cell; yy++) for (int xx = 0; xx < cell; xx++) sheet.setRGB(x + xx, y + yy, ((xx / 10 + yy / 10) % 2 == 0) ? 0xCCCCCC : 0xFFFFFF);
            BufferedImage bi = new BufferedImage(im.w(), im.h(), BufferedImage.TYPE_INT_ARGB); bi.setRGB(0, 0, im.w(), im.h(), im.px(), 0, im.w());
            float s = Math.min((float) cell / im.w(), (float) cell / im.h());
            g.drawImage(bi, x, y, Math.round(im.w() * s), Math.round(im.h() * s), null);
            g.setColor(Color.BLACK); g.drawString(p.role + (p.side >= 0 ? " " + p.side : "") + (p.shape.isEmpty() ? "" : " " + p.shape), x + 4, y + cell + 15);
        }
        g.dispose(); ImageIO.write(sheet, "png", file);
    }
    static BufferedImage img2(Img im) { BufferedImage b = new BufferedImage(im.w(), im.h(), BufferedImage.TYPE_INT_ARGB); b.setRGB(0, 0, im.w(), im.h(), im.px(), 0, im.w()); return b; }
    static Img img(BufferedImage b) { int[] px = b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()); return new Img(px, b.getWidth(), b.getHeight()); }
}
