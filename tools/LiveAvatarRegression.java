package dev.jun.gyeot.core;

import java.util.List;
import java.util.Random;

/**
 * 아바타 만들기 (core/LiveMotion, LiveLayers, LiveAvatarPlan): the mouth takes each Hangul vowel's shape and closes on ㅁㅂㅍ and
 * stops, a line's look guessed from its words, the pose stays in range while it idles, blinks, talks, makes faces and plays
 * every gesture, touch and petting; the key color is one the picture lacks, the key is cut out, a moved and scaled part is
 * found where it sits, a changed variant scores worse than an unchanged one, and every step has a prompt.
 */
public final class LiveAvatarRegression {
    private static int checks;
    private static void ok(boolean c, String what) { checks++; if (!c) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        lips(); looks(); motion(); layers(); plan(); quota(); chat(); rig(); parts();
        System.out.println("Live avatar checks passed: " + checks);
    }

    static void lips() {
        List<LiveMotion.Lip> l = LiveMotion.LipSync.timeline("안녕하세요", 0);
        ok(l.size() == 5, "five syllables: " + l.size());
        ok(l.get(0).mouth().equals("a") && l.get(3).mouth().equals("e") && l.get(4).mouth().equals("o"), "안 a, 세 e, 요 o");
        List<LiveMotion.Lip> bap = LiveMotion.LipSync.timeline("밥 먹자", 0);
        ok(bap.get(1).mouth().equals("closed"), "ㅂ closes the lips");
        List<LiveMotion.Lip> stretched = LiveMotion.LipSync.timeline("안녕. 반가워", 3000);
        ok(Math.abs(stretched.get(stretched.size() - 1).end() - 3000) < 1, "stretched to the voice's length");
        ok(LiveMotion.LipSync.at(stretched, 5000) == null, "nothing past the end");
        ok(LiveMotion.LipSync.timeline("...", 0).isEmpty(), "no words, no mouth");
        ok(LiveMotion.LipSync.at(l, 10).mouth().equals("a"), "the first shape at the start");
    }

    static void looks() {
        ok(LiveMotion.guess("미안해요, 그건 못 했어요").equals(new String[0]) || LiveMotion.guess("미안해요, 그건 못 했어요")[0].equals("sad"), "sorry looks sad");
        ok(LiveMotion.guess("고마워!")[0].equals("love"), "thanks looks loving");
        ok(LiveMotion.guess("다 끝났어요")[0].equals("joy"), "done looks glad");
        ok(LiveMotion.guess("어디로 갈까?")[1].equals("tilt"), "a question tilts");
        ok(LiveMotion.guess("안녕하세요")[1].equals("bow"), "hello bows");
        ok(LiveMotion.guess("우와 대박!")[0].equals("starry"), "wow looks starry");
        ok(LiveMotion.guess("흥, 몰라")[0].equals("pout"), "a huff pouts");
        for (String g : LiveMotion.GESTURES.keySet()) ok(LiveMotion.gesture(g), "gesture known: " + g);
        ok(!LiveMotion.gesture("fly"), "unknown gesture");
    }

    static void motion() {
        LiveMotion m = new LiveMotion(new Random(7));
        double t = 0; boolean blinked = false, opened = false;
        for (; t < 12_000; t += 33) {
            LiveMotion.Pose p = m.pose(t); inRange(p, "idle " + t);
            if (p.eyeOpenL < 0.25f) blinked = true;
        }
        ok(blinked, "it blinks while idle");
        m.say("안녕하세요 오늘도 반가워요", t, 2500);
        float most = 0;
        for (double end = t + 2500; t < end; t += 33) { LiveMotion.Pose p = m.pose(t); inRange(p, "talk"); most = Math.max(most, p.mouthOpen); if (p.mouthOpen > 0.3f) opened = true; }
        ok(opened, "the mouth opens while talking: " + most);
        m.quiet(t);
        LiveMotion.Pose after = null;
        for (double end = t + 800; t < end; t += 33) after = m.pose(t);
        ok(after.mouthOpen < 0.15f, "quiet closes the mouth: " + after.mouthOpen);
        // the babble when the length is unknown and the words are not
        m.say("", t, 0); for (int i = 0; i < 20; i++) inRange(m.pose(t += 33), "babble");
        m.quiet(t);
        for (String e : LiveMotion.EXPRESSIONS.keySet()) {
            m.expression(e, t, 1500);
            for (int i = 0; i < 30; i++) inRange(m.pose(t += 33), "face " + e);
            ok(m.expression().equals(e), "the face is " + e);
        }
        LiveMotion.Pose smiling = null; m.expression("joy", t, 0); for (int i = 0; i < 30; i++) smiling = m.pose(t += 33);
        ok(smiling.eyeSmile > 0.3f, "joy smiles with the eyes");
        for (String g : LiveMotion.GESTURES.keySet()) {
            m.play(g, t);
            for (int i = 0; i < 120; i++) inRange(m.pose(t += 33), "gesture " + g);
        }
        for (String s : LiveMotion.STATES) { m.state(s, t); for (int i = 0; i < 40; i++) inRange(m.pose(t += 33), "state " + s); ok(m.state().equals(s), "state " + s); }
        m.state("nonsense", t); ok(m.state().equals("idle"), "an unknown state is idle");
        m.touch(1.4f, -1.4f, true, t); LiveMotion.Pose look = null; for (int i = 0; i < 30; i++) look = m.pose(t += 33);
        ok(look.gazeX > 0.2f && look.gazeY < -0.1f, "the eyes follow the finger");
        m.touch(0, 0, false, t);
        m.pet(t); LiveMotion.Pose pet = null; for (int i = 0; i < 20; i++) pet = m.pose(t += 33);
        ok(pet.hearts > 0.2f, "petting shows hearts");
        m.dizzy(t); LiveMotion.Pose dz = null; for (int i = 0; i < 20; i++) dz = m.pose(t += 33);
        ok(dz.dizzy > 0.2f, "dizzy shows stars");
    }
    private static void inRange(LiveMotion.Pose p, String when) {
        float[] all = {p.angleX, p.angleY, p.angleZ, p.bodyX, p.bodyY, p.bodyZ, p.breath, p.squash, p.eyeOpenL, p.eyeOpenR, p.eyeSmile, p.eyeWide, p.gazeX, p.gazeY,
            p.browY, p.browTilt, p.mouthOpen, p.blush, p.hairSwing, p.hairBack, p.hearts, p.sweat, p.dizzy, p.sparkle, p.question, p.dots};
        for (float v : all) ok(Float.isFinite(v), "finite at " + when);
        ok(Math.abs(p.angleX) <= 1.2f && Math.abs(p.angleY) <= 1.2f, "head turn in range at " + when + ": " + p.angleX + "," + p.angleY);
        ok(Math.abs(p.angleZ) <= 25 && Math.abs(p.bodyZ) <= 15, "tilt in range at " + when + ": " + p.angleZ + "," + p.bodyZ);
        ok(p.eyeOpenL >= -0.01f && p.eyeOpenL <= 1.4f && p.eyeOpenR >= -0.01f && p.eyeOpenR <= 1.4f, "eyes in range at " + when);
        ok(p.squash > 0.7f && p.squash < 1.3f, "squash in range at " + when + ": " + p.squash);
        float sum = 0; for (float w : p.mouth) { ok(w >= -0.001f && w <= 1.001f, "mouth weight in range at " + when); sum += w; }
        ok(sum <= 1.05f, "mouth weights add to 1 at most at " + when + ": " + sum);
    }

    static void layers() {
        int w = 160, h = 200, gray = 0xFFE6E6E6;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double dx = (x - 80) / 40.0, dy = (y - 80) / 50.0;
            px[y * w + x] = dx * dx + dy * dy <= 1 ? (y < 70 ? 0xFF4A2F7A : 0xFFF2C8B0) : gray;
        }
        LiveLayers.Img base = new LiveLayers.Img(px, w, h);
        int key = LiveLayers.chooseKey(base);
        ok(key >= 0 && key < LiveLayers.KEYS.length, "a key color");
        ok(LiveLayers.corner(base) == gray, "the background is the corner color");
        float[] cut = LiveLayers.backgroundAlpha(base, gray);
        ok(cut[0] < 0.1f && cut[80 * w + 80] > 0.9f, "the background cut away");
        // a part on the key color: the top half kept, moved 6 px right and 4 down, 2% larger
        int k = LiveLayers.KEYS[key];
        int[] part = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float sx = (x - 6 - 80) / 1.02f + 80, sy = (y - 4 - 100) / 1.02f + 100;
            int ix = Math.round(sx), iy = Math.round(sy);
            int c = ix >= 0 && iy >= 0 && ix < w && iy < h ? px[iy * w + ix] : gray;
            part[y * w + x] = c == 0xFF4A2F7A || (c != gray && iy < 90) ? c : k;
        }
        LiveLayers.Img pic = new LiveLayers.Img(part, w, h);
        float[] a = LiveLayers.keyAlpha(pic, k);
        ok(a[0] < 0.05f && a[(int) (60 * 1.02 + 4) * w + 86] > 0.9f, "the key color cut out");
        LiveLayers.Fit fit = LiveLayers.register(base, pic, a);
        LiveLayers.Img placed = LiveLayers.place(pic, fit, w, h);
        float[] back = LiveLayers.place(a, w, h, fit, w, h);
        double moved = LiveLayers.difference(base, placed, back);
        ok(moved < 20, "the part found where it sits: " + fit + " diff " + moved);
        // variants
        ok(LiveLayers.variantScore(base, base) >= 0, "a score");
        int[] eyes = px.clone(); for (int y = 75; y < 85; y++) for (int x = 60; x < 100; x++) eyes[y * w + x] = 0xFF111111;
        LiveLayers.Img changed = new LiveLayers.Img(eyes, w, h);
        float[] diff = LiveLayers.changed(base, changed, 40, null);
        LiveLayers.Box b = LiveLayers.box(diff, w, h, 0.5f, null);
        ok(b.left() >= 58 && b.right() <= 102 && b.top() >= 73 && b.bottom() <= 87, "the changed box: " + b);
        ok(LiveLayers.blobs(diff, w, h, 0.5f).size() == 1, "one changed blob");
        int[] whole = px.clone(); for (int i = 0; i < whole.length; i++) whole[i] = 0xFF000000 | (~whole[i] & 0xFFFFFF);
        ok(LiveLayers.variantScore(base, new LiveLayers.Img(whole, w, h)) > LiveLayers.variantScore(base, changed), "a picture changed everywhere scores worse than a small change");
    }

    static void chat() {
        LiveAvatarChat.Answer a = LiveAvatarChat.read("```json\n{\"say\":\"안녕! 반가워.\",\"face\":\"joy\",\"move\":\"hop\"}\n```");
        ok(a.say().equals("안녕! 반가워.") && a.face().equals("joy") && a.move().equals("hop"), "the answer read from a code block: " + a);
        LiveAvatarChat.Answer b = LiveAvatarChat.read("{\"say\":\"음…\",\"face\":\"FURIOUS\",\"move\":\"fly\"}");
        ok(b.say().equals("음…") && b.face().isEmpty() && b.move().isEmpty(), "unknown faces and moves dropped");
        ok(LiveAvatarChat.read("그냥 **말**로 답했어").say().equals("그냥 말로 답했어"), "plain words said as they are");
        java.util.List<LiveAvatarChat.Turn> turns = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) turns = LiveAvatarChat.add(turns, new LiveAvatarChat.Turn(i % 2 == 0, "말 " + i));
        ok(turns.size() == LiveAvatarChat.KEEP * 2, "the last turns kept");
        String in = LiveAvatarChat.input(turns, "오늘 어때?");
        ok(in.endsWith("JSON 한 줄만.") && in.contains("준: 오늘 어때?") && !in.contains("말 0\n"), "the input: the last turns, then the words");
        ok(LiveAvatarChat.instructions("루미").contains("루미") && LiveAvatarChat.instructions("").contains("joy"), "the instructions name it and its faces");
    }

    static void rig() throws Exception {
        java.util.List<LiveRig.Part> parts = new java.util.ArrayList<>();
        parts.add(new LiveRig.Part(LiveRig.BODY, -1, "", "body.png", 0, 0, 200, 300));
        parts.add(new LiveRig.Part(LiveRig.EYE, 0, "", "e0.png", 60, 90, 30, 20));
        parts.add(new LiveRig.Part(LiveRig.EYE, 1, "", "e1.png", 110, 90, 30, 20));
        parts.add(new LiveRig.Part(LiveRig.EYE_CLOSED, 0, "", "c0.png", 60, 90, 30, 20));
        parts.add(new LiveRig.Part(LiveRig.MOUTH, -1, "closed", "m.png", 90, 140, 20, 8));
        parts.add(new LiveRig.Part(LiveRig.MOUTH, -1, "a", "ma.png", 88, 136, 24, 16));
        LiveRig r = new LiveRig(200, 300, 100, 110, 50, 60, 50, 170, 100, 175, 100, 300, new float[][]{{60, 90, 90, 110}, {110, 90, 140, 110}}, new float[]{90, 140, 110, 148}, 0xFF332222, 0xFFCC6677, parts);
        LiveRig back = LiveRig.read(r.json());
        ok(back.parts.size() == parts.size() && back.part(LiveRig.MOUTH, -1, "a") != null && back.chin == 170, "the rig written and read again");
        boolean old = false; try { LiveRig.read(new org.json.JSONObject().put("version", 1)); } catch (IllegalArgumentException e) { old = true; }
        ok(old, "an old rig is told apart");
        LiveMotion m = new LiveMotion(new java.util.Random(3)); m.pose(0);
        m.say("아아아", 10, 0);
        boolean open = false;
        for (double t = 10; t < 600; t += 16) for (LiveRig.Draw d : back.frame(m.pose(t), t)) if (d.part != null && "a".equals(d.part.shape) && d.alpha > 0.5f) open = true;
        ok(open, "talking shows the open mouth's picture");
        LiveMotion w = new LiveMotion(new java.util.Random(4)); w.pose(0); w.expression("wink", 5, 0);
        boolean shut = false; for (double t = 5; t < 900; t += 16) for (LiveRig.Draw d : back.frame(w.pose(t), t)) if (d.part != null && LiveRig.EYE_CLOSED.equals(d.part.role) && d.alpha > 0.5f) shut = true;
        ok(shut, "a wink shuts an eye with its picture");
        // the third round's parts: strands that swing and come back, teeth and tongue inside the open mouth, star eyes, a pout
        java.util.List<LiveRig.Part> more = new java.util.ArrayList<>(parts);
        more.add(new LiveRig.Part(LiveRig.HAIR_BACK, 0, "", "hb0.png", 40, 30, 60, 240));
        more.add(new LiveRig.Part(LiveRig.HAIR_FRONT, -1, "bangs", "hf.png", 40, 30, 120, 70));
        more.add(new LiveRig.Part(LiveRig.HAIR_FRONT, 0, "side", "hs.png", 40, 60, 20, 140));
        more.add(new LiveRig.Part(LiveRig.HAIR_FRONT, -1, "ahoge", "ha.png", 95, 10, 12, 24));
        more.add(new LiveRig.Part(LiveRig.EAR, 0, "", "ear.png", 44, 100, 10, 20));
        more.add(new LiveRig.Part(LiveRig.ARM, 0, "", "arm.png", 20, 190, 30, 100));
        more.add(new LiveRig.Part(LiveRig.NOSE, -1, "", "n.png", 97, 125, 6, 5));
        more.add(new LiveRig.Part(LiveRig.TEETH, -1, "a", "ta.png", 88, 136, 24, 16));
        more.add(new LiveRig.Part(LiveRig.TONGUE, -1, "a", "ga.png", 88, 136, 24, 16));
        more.add(new LiveRig.Part(LiveRig.SHINE, 0, "main", "s0.png", 70, 92, 6, 6));
        more.add(new LiveRig.Part(LiveRig.ACCESSORY, 0, "head", "acc.png", 120, 40, 20, 10));
        LiveRig third = LiveRig.read(new LiveRig(200, 300, 100, 110, 50, 60, 50, 170, 100, 175, 100, 300, new float[][]{{60, 90, 90, 110}, {110, 90, 140, 110}}, new float[]{90, 140, 110, 148}, 0xFF332222, 0xFFCC6677, more).json());
        ok(third.parts.size() == more.size() && third.part(LiveRig.TONGUE, -1, "a") != null && third.part(LiveRig.HAIR_FRONT, -1, "ahoge") != null, "the new parts written and read again");
        LiveRig.Part side = third.part(LiveRig.HAIR_FRONT, 0, "side");
        LiveMotion sh = new LiveMotion(new java.util.Random(5)); sh.pose(0);
        double tt = 0; for (; tt < 400; tt += 16) third.frame(sh.pose(tt), tt);
        sh.play("shake", tt); float swing = 0; boolean finite = true;
        for (double end = tt + LiveMotion.length("shake") + 3000; tt < end; tt += 16)
            for (LiveRig.Draw d : third.frame(sh.pose(tt), tt)) if (d.verts != null) {
                for (float v : d.verts) finite &= Float.isFinite(v);
                if (d.part == side) { int tip = d.verts.length - 2; swing = Math.max(swing, Math.abs(d.verts[tip] - side.rest[tip])); }
            }
        ok(finite && swing > 3 && swing < 200, "a shake swings the side lock's tip and the strands stay bounded: " + swing);
        boolean teeth = false, tongue = false;
        LiveMotion tk = new LiveMotion(new java.util.Random(6)); tk.pose(0); tk.say("아아아아", 10, 0);
        for (double t = 10; t < 700; t += 16) for (LiveRig.Draw d : third.frame(tk.pose(t), t)) if (d.part != null && d.alpha > 0.5f) {
            if (LiveRig.TEETH.equals(d.part.role) && d.clip != null && "a".equals(d.clip.shape)) teeth = true;
            if (LiveRig.TONGUE.equals(d.part.role) && d.clip != null) tongue = true;
        }
        ok(teeth && tongue, "the teeth and the tongue shown inside the open mouth, clipped by it");
        LiveMotion st = new LiveMotion(new java.util.Random(7)); st.pose(0); st.expression("starry", 5, 0);
        boolean star = false; for (double t = 5; t < 900; t += 16) for (LiveRig.Draw d : third.frame(st.pose(t), t)) if (d.shape != null && d.shape.type == LiveRig.Shape.FILL && d.shape.points.length >= 16) star = true;
        ok(star, "starry eyes draw their stars");
        LiveMotion po = new LiveMotion(new java.util.Random(8)); po.pose(0); po.expression("pout", 5, 0);
        float pout = 0; for (double t = 5; t < 900; t += 16) pout = po.pose(t).pout;
        ok(pout > 0.8f, "a pout held");
    }

    /** Antigravity's 429: noticed, its reset read (a short one is waited out, a long one says when), never a plain failure. */
    static void quota() {
        String seen = "Antigravity 이미지 도구가 작업을 마치지 못했어요. image generation quota exceeded, try again later: transport error (ResourceExhausted, HTTP 429): You have exhausted your capacity on this model. Your quota will reset after 2h14m30s.";
        ok(LiveAvatarPlan.quota(seen), "the 0.4.904 error is a quota stop");
        ok(LiveAvatarPlan.resetAfter(seen) == (2 * 3600 + 14 * 60 + 30) * 1000L, "2h14m30s: " + LiveAvatarPlan.resetAfter(seen));
        ok(LiveAvatarPlan.resetAfter("Your quota will reset after 3s.") == 3000, "3s");
        ok(LiveAvatarPlan.resetAfter("\"quotaResetDelay\": \"167.621173ms\"") == 168, "ms is not minutes: " + LiveAvatarPlan.resetAfter("\"quotaResetDelay\": \"167.621173ms\""));
        ok(LiveAvatarPlan.resetAfter("reset after 3s. quotaResetDelay: 3.643589217s") == 3644, "the longer of two");
        ok(LiveAvatarPlan.resetAfter("You have exhausted your capac") == -1, "a cut message names no time");
        ok(LiveAvatarPlan.quota("You have exhausted your capac"), "even cut, it is the quota");
        ok(!LiveAvatarPlan.quota("Antigravity가 편집 원본을 받지 못했어요. CLI를 업데이트해 주세요."), "another failure is not");
        ok(!LiveAvatarPlan.quota("부위가 4290px"), "a number with 429 in it is not");
        ok(LiveAvatarPlan.resetAfter("Your quota will reset after 1h") <= LiveAvatarPlan.QUOTA_WAIT == false, "an hour is not waited out");
        ok(LiveAvatarPlan.resetAfter("reset after 45s") <= LiveAvatarPlan.QUOTA_WAIT, "45 seconds is waited out");
        java.time.ZoneId seoul = java.time.ZoneId.of("Asia/Seoul");
        long now = java.time.ZonedDateTime.of(2026, 12, 12, 4, 8, 0, 0, seoul).toInstant().toEpochMilli();
        String line = LiveAvatarPlan.quotaLine(now + (2 * 3600 + 14 * 60 + 30) * 1000L, now, seoul);
        ok(line.equals("안티그래비티 그림 쿼터가 다 찼어요 · 오전 6:22쯤 다시 돼요 (2시간 15분 뒤)"), line);
        line = LiveAvatarPlan.quotaLine(now + 22 * 3600_000L, now, seoul);
        ok(line.contains("내일 오전 2:08쯤"), line);
        ok(LiveAvatarPlan.quotaLine(-1, now, seoul).contains("오류에 나오지 않았어요"), "no time named");
    }
    static void plan() {
        ok(LiveAvatarPlan.STEPS.size() >= 10, "the steps");
        for (LiveAvatarPlan.Step s : LiveAvatarPlan.STEPS)
            for (int key = 0; key < LiveLayers.KEYS.length; key++) { String p = LiveAvatarPlan.partPrompt(s, key); ok(p != null && p.length() > 40, "a prompt for " + s.key()); }
        ok(LiveAvatarPlan.step("eye_sheet") != null && LiveAvatarPlan.step("nope") == null, "steps by key");
        ok(LiveAvatarPlan.STEPS.size() <= 12, "12 pictures an avatar at most (준: 표정 묶기): " + LiveAvatarPlan.STEPS.size());
        ok(LiveAvatarPlan.step("mouth_a") == null && LiveAvatarPlan.step("eyes_closed") == null, "no expression piece drawn on its own any more");
        ok(LiveAvatarPlan.cells(LiveAvatarPlan.step("eye_sheet")).length == 6 && LiveAvatarPlan.rows(LiveAvatarPlan.step("eye_sheet")) == 3, "the eye sheet: 2 by 3");
        ok(LiveAvatarPlan.cells(LiveAvatarPlan.step("mouth_sheet")).length == 8 && LiveAvatarPlan.rows(LiveAvatarPlan.step("mouth_sheet")) == 2, "the mouth sheet: 4 by 2");
        ok("landscape".equals(LiveAvatarPlan.aspect(LiveAvatarPlan.step("mouth_sheet"))) && "portrait".equals(LiveAvatarPlan.aspect(LiveAvatarPlan.step("eye_sheet"))) && "portrait".equals(LiveAvatarPlan.aspect(LiveAvatarPlan.step("head"))), "each picture's shape");
        ok(!LiveAvatarPlan.partPrompt(LiveAvatarPlan.step("mouth_sheet"), 0).contains("same canvas size"), "a sheet is not asked on the character's canvas");
        for (String k : new String[]{"hair_back", "head", "torso", "arms", "hair_front", "eyes", "brows", "mouth", "blank_eyes", "irises", "eye_sheet", "mouth_sheet"})
            ok(LiveAvatarPlan.step(k) != null && !LiveAvatarPlan.step(k).optional(), "every part drawn on its own and none left out: " + k);
        ok(LiveAvatarPlan.step("bald") == null && LiveAvatarPlan.step("faceless") == null, "no whole-picture redraws to diff");
        for (LiveAvatarPlan.Step s : LiveAvatarPlan.STEPS) ok(LiveAvatarPlan.partPrompt(s, 0).contains("#00FF00"), "each part on the key color: " + s.key());
        ok(LiveAvatarPlan.tries(0) == 1 && LiveAvatarPlan.tries(99) == 8, "tries kept 1 to 8");
        String c = LiveAvatarPlan.characterPrompt("은발 단발 소녀", "chibi", true);
        ok(c.contains("은발") && c.toLowerCase().contains("chibi"), "the character prompt keeps the words and the style");
    }

    /** The fourth form: one picture per part (as LiveAvatarFrames draws them, as Nano Banana 3 is asked for), cut by LiveParts. */
    static void parts() throws Exception {
        java.util.Map<String, LiveLayers.Img> pics = new java.util.HashMap<>();
        java.util.Map<String, LiveParts.Try> tries = new java.util.HashMap<>();
        LiveAvatarFrames.Rig made = LiveAvatarFrames.makeParts(new java.util.Random(7), null, pics, tries);
        for (LiveAvatarPlan.Step s : LiveAvatarPlan.STEPS) ok(tries.get(s.key()).usable() && tries.get(s.key()).score() <= LiveAvatarPlan.GOOD, "a clean part picture measures good: " + s.key() + " " + tries.get(s.key()).score());
        ok(made.cut().missing.isEmpty(), "nothing missing: " + made.cut().missing);
        java.util.Set<String> roles = new java.util.HashSet<>();
        int green = 0;
        for (LiveCut.Piece p : made.cut().pieces) {
            roles.add(p.role() + (p.shape().isEmpty() ? "" : ":" + p.shape()));
            for (int c : p.img().px()) { int al = c >>> 24, r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255; if (al > 40 && g > r + 40 && g > b + 40) green++; }
        }
        for (String r : new String[]{"hair_back", "body", "arm", "hair_front:bangs", "eye", "brow", "mouth:closed", "eye_white", "sclera", "iris", "eye_closed", "eye_smile", "mouth:a", "mouth:i", "mouth:u", "mouth:e", "mouth:o", "mouth:smile", "mouth:frown", "teeth:a", "tongue:a"})
            ok(roles.contains(r), "the rig has " + r);
        ok(green < 20, "no key green left on the parts' edges: " + green);
        LiveRig rig = made.rig();
        ok(rig.part(LiveRig.EYE_CLOSED, 0, "") != null && rig.part(LiveRig.EYE_CLOSED, 1, "") != null, "both eyes shut with their own pictures");
        LiveLayers.Img master = made.master();
        float[] character = LiveLayers.backgroundAlpha(master, LiveLayers.corner(master));
        java.util.Map<String, LiveParts.Layer> layers = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, LiveParts.Try> e : tries.entrySet()) layers.put(e.getKey(), e.getValue().layer());
        int w = master.w(), h = master.h();
        // the sheet pieces, drawn 1.4 times too big on the sheet, come back at the character's own size and place
        LiveCut.Piece closed = null, open = null; LiveCut.Piece[] shut = new LiveCut.Piece[2], eye = new LiveCut.Piece[2];
        for (LiveCut.Piece p : made.cut().pieces) {
            if ("mouth".equals(p.role())) { if ("closed".equals(p.shape())) closed = p; if ("a".equals(p.shape())) open = p; }
            if ("eye_closed".equals(p.role())) shut[p.side()] = p;
            if ("eye".equals(p.role())) eye[p.side()] = p;
        }
        ok(closed != null && open != null && Math.abs(open.box().cx() - closed.box().cx()) < 4, "the open mouth set on the closed one: " + (open == null ? "none" : open.box().cx() + " vs " + closed.box().cx()));
        ok(open != null && open.box().top() >= closed.box().top() - closed.box().height() - 4, "the open mouth opens downward from the closed one");
        for (int e = 0; e < 2; e++) {
            ok(shut[e] != null && eye[e] != null, "both eyes shut: " + e);
            if (shut[e] == null || eye[e] == null) continue;
            float k = shut[e].box().width() / (float) eye[e].box().width();
            ok(k > 0.75f && k < 1.25f, "the shut eye as wide as the eye, not the sheet's size: " + k);
            ok(Math.abs(shut[e].box().cx() - eye[e].box().cx()) < eye[e].box().width() * 0.2f, "the shut eye on its eye: " + shut[e].box().cx() + " vs " + eye[e].box().cx());
        }
        // a sheet with a cell left empty is refused, and the cell is named
        LiveLayers.Img sheet = pics.get("mouth_sheet"); int sw = sheet.w(), sh = sheet.h(); int[] holed = sheet.px().clone();
        for (int y = sh / 2; y < sh; y++) for (int x = sw * 3 / 4; x < sw; x++) holed[y * sw + x] = 0xFF00FF00;
        LiveParts.Try holedTry = LiveParts.measure(master, character, LiveAvatarPlan.step("mouth_sheet"), new LiveLayers.Img(holed, sw, sh), 0);
        ok(!holedTry.usable() && holedTry.why().contains("시무룩"), "a mouth sheet missing its frown is refused by name: " + holedTry.why());
        // a sheet of mouths with one drawn as big as a face is refused
        LiveLayers.Img es = pics.get("eye_sheet"); int ew = es.w(), eh = es.h(); int[] big = es.px().clone();
        for (int y = eh / 3 + 20; y < eh * 2 / 3 - 20; y++) for (int x = 30; x < ew / 2 - 30; x++) big[y * ew + x] = 0xFF884422;
        ok(!LiveParts.measure(master, character, LiveAvatarPlan.step("eye_sheet"), new LiveLayers.Img(big, ew, eh), 0).usable(), "a shut eye drawn far bigger than the open one is refused");
        // a part left out stops the avatar and names the part, nothing guessed in its place
        java.util.Map<String, LiveParts.Layer> less = new java.util.HashMap<>(layers); less.remove("eye_sheet");
        String named = ""; try { LiveParts.cut(master, character, less); } catch (LiveParts.Missing m) { named = m.step; }
        ok("eye_sheet".equals(named), "a missing part named: " + named);
        // a picture whose background is not the key, or an empty one, is not used
        int[] gray = new int[w * h]; java.util.Arrays.fill(gray, 0xFFE6E6E6);
        ok(!LiveParts.measure(master, character, LiveAvatarPlan.step("eyes"), new LiveLayers.Img(gray, w, h), 0).usable(), "a picture with no key background is refused");
        int[] empty = new int[w * h]; java.util.Arrays.fill(empty, 0xFF00FF00);
        ok(!LiveParts.measure(master, character, LiveAvatarPlan.step("eyes"), new LiveLayers.Img(empty, w, h), 0).usable(), "an empty picture is refused");
        // the whole character handed back as the eyes: too much is left
        ok(!LiveParts.measure(master, character, LiveAvatarPlan.step("eyes"), pics.get("torso"), 0).usable(), "another part handed back as the eyes is refused");
    }
}
