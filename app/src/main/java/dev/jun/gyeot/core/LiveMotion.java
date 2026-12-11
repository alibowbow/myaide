package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * The Live2D-style agent avatar's motion (준, 2026-12-11: "live 2d캐릭터를 생성하는 아바타 만들기", "2d라이브 에이전트 아바타",
 * "캐릭터가 말하는 동작 표정 모션등은 다 구현해줘", no microphone or camera driving it): one set of parameters per frame (head turn
 * and tilt, body sway and breath, blink, gaze, brows, the mouth's shape, blush, hair swing, the little marks drawn around it),
 * made from what the agent is doing (state: idle, listening, hearing, thinking, working, speaking, happy, sad, error), the face it
 * makes (expression), a gesture played once (nod, shake, tilt, hop …), the line it says (lip sync from the words' vowels) and a
 * finger on the screen (the eyes and head follow it). Pure Java and its own clock: the app's renderer (LiveAvatarDrawable) asks
 * pose(now) each frame; tools/LiveAvatarRegression checks it.
 */
public final class LiveMotion {
    // ── what can be asked of it ───────────────────────────────────────────────────────
    public static final List<String> STATES = List.of("idle", "listening", "hearing", "thinking", "working", "speaking", "happy", "sad", "error");
    /** The faces, by id, with the words the screen shows. */
    public static final Map<String, String> EXPRESSIONS = new LinkedHashMap<>();
    /** The gestures played once, by id, with the screen's words. */
    public static final Map<String, String> GESTURES = new LinkedHashMap<>();
    /** The mouth shapes drawn (the closed mouth is the face's own). */
    public static final List<String> MOUTHS = List.of("closed", "a", "i", "u", "e", "o", "smile", "frown");
    static {
        EXPRESSIONS.put("neutral", "기본"); EXPRESSIONS.put("smile", "미소"); EXPRESSIONS.put("joy", "신남"); EXPRESSIONS.put("sad", "슬픔");
        EXPRESSIONS.put("angry", "삐짐"); EXPRESSIONS.put("surprised", "놀람"); EXPRESSIONS.put("shy", "부끄"); EXPRESSIONS.put("thinking", "고민");
        EXPRESSIONS.put("wink", "윙크"); EXPRESSIONS.put("love", "좋아"); EXPRESSIONS.put("sleepy", "졸림"); EXPRESSIONS.put("dizzy", "어질");
        EXPRESSIONS.put("starry", "반짝"); EXPRESSIONS.put("pout", "뾰로통");
        GESTURES.put("nod", "끄덕"); GESTURES.put("shake", "도리도리"); GESTURES.put("tilt", "갸웃"); GESTURES.put("hop", "깡총");
        GESTURES.put("bow", "인사"); GESTURES.put("lean", "다가가기"); GESTURES.put("look_around", "두리번"); GESTURES.put("sway", "흔들흔들");
        GESTURES.put("jump", "깜짝"); GESTURES.put("sigh", "한숨"); GESTURES.put("giggle", "키득"); GESTURES.put("jelly", "출렁");
        GESTURES.put("nuzzle", "비비기");
    }
    public static String state(String s) { return s != null && STATES.contains(s) ? s : "idle"; }
    public static String expression(String e) { return e != null && EXPRESSIONS.containsKey(e) ? e : "neutral"; }
    public static boolean gesture(String g) { return g != null && GESTURES.containsKey(g); }

    /** One frame's parameters. Angles: angleX/angleY -1..1 (turn, nod), angleZ and bodyZ in degrees; bodyY is a fraction of the head's height (up is negative). */
    public static final class Pose {
        public float angleX, angleY, angleZ, bodyX, bodyY, bodyZ, breath, squash = 1;
        public float eyeOpenL = 1, eyeOpenR = 1, eyeSmile, eyeWide, gazeX, gazeY, browY, browTilt;
        /** The mouth's shapes and how much of each (they add up to 1 at most; the rest is the face's own closed mouth). */
        public final float[] mouth = new float[MOUTHS.size()];
        public float mouthOpen, blush, hairSwing, hairBack;
        /** Marks drawn beside the head: hearts, sweat drop, dizzy stars, sparkles, a question mark, a thinking dot trail. 0..1 each. */
        public float hearts, sweat, dizzy, sparkle, question, dots;
        /** Starry eyes (stars over the irises) and a pout (lips pushed out, cheeks puffed). 0..1 each. */
        public float star, pout;
        public float mouth(String m) { int i = MOUTHS.indexOf(m); return i < 0 ? 0 : mouth[i]; }
    }

    // ── the expression presets (targets, eased into) ───────────────────────────────────
    private record Face(float eyeOpen, float eyeSmile, float eyeWide, float browY, float browTilt, String mouth, float mouthAmount, float blush,
                        float gazeX, float gazeY, float tilt, boolean wink, float star, float pout) {
        Face(float eyeOpen, float eyeSmile, float eyeWide, float browY, float browTilt, String mouth, float mouthAmount, float blush, float gazeX, float gazeY, float tilt, boolean wink) {
            this(eyeOpen, eyeSmile, eyeWide, browY, browTilt, mouth, mouthAmount, blush, gazeX, gazeY, tilt, wink, 0, 0);
        }
    }
    private static final Map<String, Face> FACES = new LinkedHashMap<>();
    static {
        FACES.put("neutral", new Face(1, 0, 0, 0, 0, "closed", 0, 0, 0, 0, 0, false));
        FACES.put("smile", new Face(1, 0.35f, 0, 0.1f, 0, "smile", 1, 0.25f, 0, 0, 3, false));
        FACES.put("joy", new Face(1, 1, 0, 0.3f, 0, "a", 0.8f, 0.45f, 0, 0, 4, false));
        FACES.put("sad", new Face(0.75f, 0, 0, -0.15f, 0.9f, "frown", 1, 0, 0, 0.35f, -4, false));
        FACES.put("angry", new Face(0.85f, 0, 0, -0.35f, -0.9f, "frown", 0.8f, 0.2f, 0, 0, 0, false));
        FACES.put("surprised", new Face(1.15f, 0, 1, 0.6f, 0, "o", 0.9f, 0, 0, 0, 0, false));
        FACES.put("shy", new Face(0.85f, 0.3f, 0, 0.05f, 0.4f, "smile", 0.8f, 0.9f, 0.55f, 0.3f, 6, false));
        FACES.put("thinking", new Face(0.9f, 0, 0, 0.2f, -0.3f, "closed", 0, 0, -0.55f, -0.6f, -6, false));
        FACES.put("wink", new Face(1, 0.2f, 0, 0.15f, 0, "smile", 1, 0.3f, 0, 0, 5, true));
        FACES.put("love", new Face(1, 0.8f, 0, 0.2f, 0.2f, "smile", 1, 1, 0, 0, 4, false));
        FACES.put("sleepy", new Face(0.35f, 0, 0, -0.1f, 0.3f, "closed", 0, 0.1f, 0, 0.3f, 7, false));
        FACES.put("dizzy", new Face(0.6f, 0, 0, 0.1f, 0.6f, "u", 0.6f, 0.1f, 0, 0, 0, false));
        FACES.put("starry", new Face(1.1f, 0, 0.7f, 0.45f, 0, "a", 0.7f, 0.5f, 0, -0.15f, 3, false, 1, 0));
        FACES.put("pout", new Face(0.88f, 0, 0, -0.25f, -0.55f, "frown", 0.7f, 0.55f, 0.5f, 0.1f, -6, false, 0, 1));
    }

    // ── the clock's state ─────────────────────────────────────────────────────────────
    private final Random random;
    private String state = "idle"; private double stateSince;
    private String face = "neutral", lastFace = "neutral"; private double faceSince = -1e9, faceUntil = Double.MAX_VALUE;
    private String gesture = ""; private double gestureAt, gestureMs;
    private final List<String> queued = new ArrayList<>();
    private List<Lip> lips = List.of(); private double speakAt = -1, speakEnd = -1; private boolean speaking;
    private double nextBlink, blinkAt = -1e9, nextSaccade, nextIdle; private float saccadeX, saccadeY;
    private float touchX, touchY; private double touchAt = -1e9; private boolean touching;
    private double pettingUntil = -1e9, dizzyUntil = -1e9;
    private double lastMs = -1; private float swing, swingV, back, backV, lastAngleX, lastAngleZ;
    private final Pose pose = new Pose();
    private float[] smooth = new float[28]; private boolean primed;

    public LiveMotion() { this(new Random()); }
    public LiveMotion(Random random) { this.random = random; }

    public String state() { return state; }
    public String expression() { return face; }
    public boolean speaking() { return speaking; }

    /** What the agent does now. Entering a state plays its own small gesture (thinking looks up, happy hops …). */
    public void state(String next, double nowMs) {
        String s = state(next);
        if (s.equals(state)) return;
        state = s; stateSince = nowMs;
        switch (s) {
            case "listening" -> play("lean", nowMs);
            case "hearing" -> { if (!"lean".equals(gesture)) play("nod", nowMs); }
            case "thinking" -> { expression("thinking", nowMs, 0); }
            case "happy" -> { expression("joy", nowMs, 2600); play("hop", nowMs); }
            case "sad", "error" -> { expression("sad", nowMs, 4000); play("sigh", nowMs); }
            case "idle" -> { if ("thinking".equals(face)) expression("neutral", nowMs, 0); }
            default -> {}
        }
    }
    /** Makes this face, for ms (0: until another is asked), eased in. */
    public void expression(String next, double nowMs, double ms) {
        String f = expression(next);
        lastFace = face; face = f; faceSince = nowMs; faceUntil = ms > 0 ? nowMs + ms : Double.MAX_VALUE;
        if ("dizzy".equals(f)) dizzyUntil = nowMs + (ms > 0 ? ms : 2500);
    }
    /** Plays a gesture once (a second one waits its turn, at most two waiting). */
    public void play(String g, double nowMs) {
        if (!gesture(g)) return;
        if (gesture.isEmpty()) { gesture = g; gestureAt = nowMs; gestureMs = length(g); }
        else if (queued.size() < 2 && !g.equals(gesture) && !queued.contains(g)) queued.add(g);
    }
    public String gesture() { return gesture; }
    static double length(String g) {
        return switch (g) {
            case "nod" -> 700; case "shake" -> 900; case "tilt" -> 1400; case "hop" -> 600; case "bow" -> 1500; case "lean" -> 1200;
            case "look_around" -> 2400; case "sway" -> 2400; case "jump" -> 700; case "sigh" -> 1600; case "giggle" -> 1100; case "jelly" -> 800;
            case "nuzzle" -> 1600; default -> 800;
        };
    }

    /** It starts saying words now; ms: how long its voice takes when known (≤0: worked out from the words). */
    public void say(String words, double nowMs, double ms) {
        lips = LipSync.timeline(words, ms);
        speakAt = nowMs; speaking = true;
        speakEnd = lips.isEmpty() ? nowMs : nowMs + lips.get(lips.size() - 1).end();
        if (!"speaking".equals(state) && !"happy".equals(state) && !"sad".equals(state)) state("speaking", nowMs);
    }
    /** The voice ended (or was cut): the mouth closes. */
    public void quiet(double nowMs) {
        speaking = false; lips = List.of(); speakEnd = nowMs;
        if ("speaking".equals(state)) state("idle", nowMs);
    }
    /** A finger at this spot (-1..1 across and down the stage, 0,0 the face's middle): the eyes, then the head, follow it. */
    public void touch(float x, float y, boolean down, double nowMs) { touchX = clamp(x, -1.5f, 1.5f); touchY = clamp(y, -1.5f, 1.5f); touching = down; touchAt = nowMs; }
    /** Rubbed on the head (퍼레's 쓰다듬기): eyes smile, blush, hearts, and it leans into the hand. */
    public void pet(double nowMs) { pettingUntil = nowMs + 1800; if (!"love".equals(face)) expression("love", nowMs, 2600); play("nuzzle", nowMs); }
    /** Poked many times in a row (퍼레's 어질어질). */
    public void dizzy(double nowMs) { expression("dizzy", nowMs, 2600); play("jelly", nowMs); }

    // ── the frame ─────────────────────────────────────────────────────────────────────
    /** The pose at this time (ms on any steady clock). Call once per frame; the same Pose object comes back. */
    public Pose pose(double now) {
        double dt = lastMs < 0 ? 16 : Math.max(0, Math.min(100, now - lastMs)); lastMs = now;
        if (now > faceUntil) { lastFace = face; face = "speaking".equals(state) || "idle".equals(state) ? "neutral" : face; faceSince = now; faceUntil = Double.MAX_VALUE;
            if ("thinking".equals(state)) face = "thinking"; }
        if (!gesture.isEmpty() && now - gestureAt >= gestureMs) { gesture = queued.isEmpty() ? "" : queued.remove(0); if (!gesture.isEmpty()) { gestureAt = now; gestureMs = length(gesture); } }
        if (speaking && lips.isEmpty() && now > speakEnd + 200) { /* the voice still plays: babble */ }
        Pose p = pose; float t = (float) (now / 1000.0);
        // idle life: breathing, slow sway, a look somewhere now and then
        p.breath = (float) (0.5 + 0.5 * Math.sin(t * 2 * Math.PI / 3.6));
        // (0.4.872 moved too little to be seen: 준 "모션도 거의 없고". These are several times wider.)
        float ax = (float) (Math.sin(t * 0.53) * 0.26 + Math.sin(t * 0.21 + 1.3) * 0.14), ay = (float) (Math.sin(t * 0.41 + 0.7) * 0.12 + Math.sin(t * 0.83) * 0.04);
        float az = (float) (Math.sin(t * 0.37 + 2.1) * 4.5 + Math.sin(t * 0.9) * 1.2), bx = (float) (Math.sin(t * 0.29) * 0.1), bz = (float) (Math.sin(t * 0.31 + 0.4) * 2.2), by = 0, sq = 1;
        if (now >= nextSaccade) { nextSaccade = now + 700 + random.nextDouble() * 2200; saccadeX = (float) (random.nextGaussian() * 0.4); saccadeY = (float) (random.nextGaussian() * 0.22); }
        float gx = saccadeX, gy = saccadeY;
        if ("idle".equals(state) && gesture.isEmpty() && now >= nextIdle && !speaking) {
            if (nextIdle > 0 && now - touchAt > 3000) {
                double r = random.nextDouble();
                play(r < 0.3 ? "look_around" : r < 0.55 ? "sway" : r < 0.75 ? "tilt" : r < 0.88 ? "nod" : "giggle", now);
                if (random.nextDouble() < 0.35 && "neutral".equals(face)) expression("smile", now, 2200);
            }
            nextIdle = now + 3500 + random.nextDouble() * 4500;
        }
        // speaking: the head dips a little with each open syllable, as people do
        float talkNod = 0;
        if (speaking) { Lip l = LipSync.at(lips, now - speakAt); if (l != null && !"closed".equals(l.mouth())) talkNod = 0.07f * l.open() * (float) Math.sin(Math.PI * Math.min(1, (now - speakAt - l.start()) / Math.max(1, l.end() - l.start()))); }
        // the state's own posture
        float stateIn = ease((float) Math.min(1, (now - stateSince) / 500));
        switch (state) {
            case "listening" -> { ay += 0.08f * stateIn; az += 3 * stateIn; gx *= 0.4f; gy *= 0.4f; }
            case "hearing" -> { ay += 0.1f * stateIn + (float) Math.sin(t * 5.2) * 0.03f; gx *= 0.2f; gy *= 0.2f; }
            case "thinking" -> { ax += -0.12f * stateIn; ay += -0.14f * stateIn; az += -4 * stateIn + (float) Math.sin(t * 1.4) * 1.2f; }
            case "working" -> { ay += 0.18f * stateIn; gy = 0.45f; gx = (float) Math.sin(t * 1.7) * 0.35f; az += (float) Math.sin(t * 3) * 0.8f; }
            case "speaking" -> { ax += (float) Math.sin(t * 2.3) * 0.14f; ay += (float) Math.sin(t * 3.1 + 0.5) * 0.06f + talkNod; az += (float) Math.sin(t * 1.7) * 3f; bz += (float) Math.sin(t * 1.1) * 1.2f; gx *= 0.3f; gy *= 0.3f; }
            case "sad", "error" -> { ay += 0.16f * stateIn; bz += -1.2f * stateIn; }
            default -> {}
        }
        // the face (eased from the last one)
        Face from = FACES.get(lastFace), to = FACES.get(face);
        float k = ease((float) Math.min(1, (now - faceSince) / 260));
        float eyeOpen = lerp(from.eyeOpen, to.eyeOpen, k), eyeSmile = lerp(from.eyeSmile, to.eyeSmile, k), eyeWide = lerp(from.eyeWide, to.eyeWide, k);
        float browY = lerp(from.browY, to.browY, k), browTilt = lerp(from.browTilt, to.browTilt, k), blush = lerp(from.blush, to.blush, k);
        gx += lerp(from.gazeX, to.gazeX, k); gy += lerp(from.gazeY, to.gazeY, k); az += lerp(from.tilt, to.tilt, k);
        float wink = to.wink ? k : from.wink ? 1 - k : 0;
        float star = lerp(from.star, to.star, k), pout = lerp(from.pout, to.pout, k);
        // a finger on the screen: eyes at once, the head a little after
        double sinceTouch = now - touchAt; float follow = touching ? 1 : (float) Math.max(0, 1 - sinceTouch / 1600);
        if (follow > 0) { gx = lerp(gx, touchX, follow); gy = lerp(gy, touchY, follow); ax = lerp(ax, touchX * 0.45f, follow * 0.8f); ay = lerp(ay, touchY * 0.35f, follow * 0.8f); }
        // the gesture
        float gP = gesture.isEmpty() ? 0 : (float) ((now - gestureAt) / gestureMs);
        if (!gesture.isEmpty()) {
            float env = (float) Math.sin(Math.PI * Math.min(1, gP));
            switch (gesture) {
                case "nod" -> ay += (float) Math.sin(gP * Math.PI * 2) * 0.55f * env;
                case "shake" -> ax += (float) Math.sin(gP * Math.PI * 4) * 0.7f * env;
                case "tilt" -> { az += 16 * env; ax += 0.15f * env; gx += 0.3f * env; }
                case "hop" -> { by += -0.22f * (float) Math.max(0, Math.sin(gP * Math.PI)); sq = 1 + 0.06f * (float) Math.sin(gP * Math.PI * 2); }
                case "bow" -> { ay += 0.55f * env; bz += 0; by += 0.04f * env; }
                case "lean" -> { ay += 0.12f * env; az += 5 * env; bx += 0.08f * env; }
                case "look_around" -> { ax += (float) Math.sin(gP * Math.PI * 2) * 0.75f * env; gx += (float) Math.sin(gP * Math.PI * 2) * 0.7f * env; }
                case "sway" -> { bz += (float) Math.sin(gP * Math.PI * 2) * 6 * env; az += (float) Math.sin(gP * Math.PI * 2 + 0.6) * 9 * env; bx += (float) Math.sin(gP * Math.PI * 2) * 0.06f * env; }
                case "jump" -> { by += -0.12f * env; eyeWide = Math.max(eyeWide, env); eyeOpen = Math.max(eyeOpen, 1 + 0.15f * env); }
                case "sigh" -> { ay += 0.25f * env; eyeOpen *= 1 - 0.35f * env; by += 0.03f * env; }
                case "giggle" -> { by += -0.03f * (float) Math.abs(Math.sin(gP * Math.PI * 6)) * env; eyeSmile = Math.max(eyeSmile, env); az += (float) Math.sin(gP * Math.PI * 6) * 2 * env; }
                case "jelly" -> sq = 1 + 0.08f * (float) (Math.sin(gP * Math.PI * 5) * (1 - gP));
                case "nuzzle" -> { az += (float) Math.sin(gP * Math.PI * 3) * 9 * env; ax += (float) Math.sin(gP * Math.PI * 3) * 0.15f * env; eyeSmile = Math.max(eyeSmile, env); }
                default -> {}
            }
        }
        // blinking (none while the eyes smile shut or sleep)
        if (now >= nextBlink) { blinkAt = now; nextBlink = now + 2200 + random.nextDouble() * 3800 + (random.nextDouble() < 0.15 ? -1800 : 0); }
        double b = now - blinkAt; // shut in 70 ms, held 40 ms (seen even at 30 frames a second), open again in 90 ms
        float blink = b < 0 || b > 200 ? 1 : b < 70 ? 1 - ease((float) (b / 70)) : b < 110 ? 0 : ease((float) ((b - 110) / 90));
        float openL = eyeOpen * blink, openR = eyeOpen * blink * (1 - wink);
        // lip sync
        float[] mouth = new float[MOUTHS.size()];
        float open = 0;
        if (speaking) {
            double at = now - speakAt;
            Lip lip = LipSync.at(lips, at);
            if (lip == null && at >= 0) { // the timeline ran out before the voice ended: babble softly
                int beat = (int) (at / 140); String[] babble = {"a", "e", "o", "i", "u", "a", "closed"};
                lip = new Lip(babble[Math.floorMod(beat * 7 + 3, babble.length)], 0, 0, 0.6f);
                if (now - speakEnd > 30_000) quiet(now);
            }
            if (lip != null && !"closed".equals(lip.mouth())) {
                float amount = lip.open();
                double in = at - lip.start(); float envelope = (float) Math.min(1, Math.max(0.25, Math.min(in / 45, (lip.end() - at) / 45 + 0.4)));
                mouth[MOUTHS.indexOf(lip.mouth())] = Math.min(1, amount * envelope);
                open = amount * envelope;
                if (blush < 0.15f) eyeSmile = Math.max(eyeSmile, 0); // speaking keeps the face's eyes
            }
        } else if (!"closed".equals(to.mouth) || !"closed".equals(from.mouth)) {
            if (!"closed".equals(from.mouth)) mouth[MOUTHS.indexOf(from.mouth)] += from.mouthAmount * (1 - k);
            if (!"closed".equals(to.mouth)) mouth[MOUTHS.indexOf(to.mouth)] += to.mouthAmount * k;
            open = mouth[MOUTHS.indexOf("a")] + mouth[MOUTHS.indexOf("o")] * 0.7f;
        }
        // petting: leaning into the hand
        if (now < pettingUntil) { float e = (float) Math.min(1, (pettingUntil - now) / 400); eyeSmile = Math.max(eyeSmile, e); blush = Math.max(blush, e); }
        // hair: a spring driven by the head's turning
        float targetSwing = -(ax - lastAngleX) * 30 - (az - lastAngleZ) * 0.08f;
        float s = (float) (dt / 1000.0);
        swingV += (targetSwing * 6 - swing * 38) * s; swingV *= (float) Math.pow(0.06, s); swing += swingV * s * 10;
        backV += (swing * 0.6f - back * 22) * s; backV *= (float) Math.pow(0.12, s); back += backV * s * 10;
        lastAngleX = ax; lastAngleZ = az;
        // marks
        float hearts = now < pettingUntil || "love".equals(face) ? k : 0;
        float dizzy = now < dizzyUntil ? (float) Math.min(1, (dizzyUntil - now) / 300) : 0;
        float sweat = "sad".equals(face) && "error".equals(state) || "angry".equals(face) ? k * 0.8f : 0;
        float question = "tilt".equals(gesture) && "thinking".equals(state) ? 1 : 0;
        float dots = "thinking".equals(state) ? stateIn : 0;
        float sparkle = "joy".equals(face) || "happy".equals(state) ? k : 0;
        // write the pose, a little smoothed so a jump between targets is never a snap
        float[] raw = {ax, ay, az, bx, by, bz, openL, openR, eyeSmile, eyeWide, gx, gy, browY, browTilt, open, blush, hearts, sweat, dizzy, sparkle, question, dots, sq, wink, star, pout};
        float a = primed ? (float) (1 - Math.pow(0.0008, dt / 1000.0)) : 1; primed = true;
        for (int i = 0; i < raw.length; i++) {
            boolean fast = i == 6 || i == 7 || i == 14 || i == 22; // blinks, the mouth and the jelly need no smoothing
            smooth[i] = fast ? raw[i] : smooth[i] + (raw[i] - smooth[i]) * a;
        }
        p.angleX = clamp(smooth[0], -1, 1); p.angleY = clamp(smooth[1], -1, 1); p.angleZ = clamp(smooth[2], -20, 20);
        p.bodyX = smooth[3]; p.bodyY = smooth[4]; p.bodyZ = clamp(smooth[5], -10, 10);
        p.eyeOpenL = clamp(smooth[6], 0, 1.25f); p.eyeOpenR = clamp(smooth[7], 0, 1.25f); p.eyeSmile = clamp(smooth[8], 0, 1); p.eyeWide = clamp(smooth[9], 0, 1);
        p.gazeX = clamp(smooth[10], -1, 1); p.gazeY = clamp(smooth[11], -1, 1); p.browY = clamp(smooth[12], -1, 1); p.browTilt = clamp(smooth[13], -1, 1);
        p.mouthOpen = clamp(smooth[14], 0, 1); p.blush = clamp(smooth[15], 0, 1);
        p.hearts = smooth[16]; p.sweat = smooth[17]; p.dizzy = smooth[18]; p.sparkle = smooth[19]; p.question = smooth[20]; p.dots = smooth[21]; p.squash = smooth[22];
        p.star = clamp(smooth[24], 0, 1); p.pout = clamp(smooth[25], 0, 1);
        System.arraycopy(mouth, 0, p.mouth, 0, mouth.length);
        float sum = 0; for (float m : p.mouth) sum += m; if (sum > 1) for (int i = 0; i < p.mouth.length; i++) p.mouth[i] /= sum;
        p.hairSwing = clamp(swing, -1, 1); p.hairBack = clamp(back, -1, 1);
        return p;
    }

    // ── lip sync from the words ───────────────────────────────────────────────────────
    /** One mouth shape from start to end ms, opened this much (0..1). */
    public record Lip(String mouth, double start, double end, float open) {}
    public static final class LipSync {
        private LipSync() {}
        /** About how long a syllable sounds in the voices used (Gemini Live, the phone's): ~6.5 a second. */
        public static final double SYLLABLE_MS = 150;
        /** The words' mouth shapes in order, stretched to ms when it is known. Spaces and stops close the mouth a moment. */
        public static List<Lip> timeline(String words, double ms) {
            List<String[]> beats = new ArrayList<>(); // {mouth, weight, open}
            if (words != null) {
                String w = words.strip();
                for (int i = 0; i < w.length(); i++) {
                    char c = w.charAt(i);
                    if (c >= 0xAC00 && c <= 0xD7A3) {
                        int code = c - 0xAC00, vowel = (code / 28) % 21, last = code % 28;
                        beats.add(new String[]{HANGUL[vowel], "1", OPEN[vowel]});
                        if (last == 16 || last == 17 || last == 26) beats.add(new String[]{"closed", "0.35", "0"}); // ㅁ ㅂ ㅍ close the lips
                    } else if (Character.isLetter(c)) {
                        char l = Character.toLowerCase(c);
                        String m = switch (l) { case 'a' -> "a"; case 'e' -> "e"; case 'i', 'y' -> "i"; case 'o' -> "o"; case 'u', 'w' -> "u"; case 'm', 'b', 'p' -> "closed"; default -> ""; };
                        if (!m.isEmpty()) beats.add(new String[]{m, "0.55", "closed".equals(m) ? "0" : "0.7"});
                    } else if (Character.isDigit(c)) { beats.add(new String[]{"i", "0.8", "0.6"}); beats.add(new String[]{"o", "0.8", "0.7"}); }
                    else if (".!?。…".indexOf(c) >= 0) beats.add(new String[]{"closed", "2.2", "0"});
                    else if (",、;:".indexOf(c) >= 0) beats.add(new String[]{"closed", "1.2", "0"});
                    else if (Character.isWhitespace(c) && !beats.isEmpty() && !"closed".equals(beats.get(beats.size() - 1)[0])) beats.add(new String[]{"closed", "0.3", "0"});
                }
            }
            while (!beats.isEmpty() && "closed".equals(beats.get(beats.size() - 1)[0])) beats.remove(beats.size() - 1);
            if (beats.isEmpty()) return List.of();
            double weight = 0; for (String[] b : beats) weight += Double.parseDouble(b[1]);
            double unit = ms > 0 ? ms / weight : SYLLABLE_MS;
            List<Lip> out = new ArrayList<>(); double at = 0;
            for (String[] b : beats) { double len = Double.parseDouble(b[1]) * unit; out.add(new Lip(b[0], at, at + len, Float.parseFloat(b[2]))); at += len; }
            return out;
        }
        /** The shape at ms from the start, null past the end. */
        public static Lip at(List<Lip> lips, double ms) {
            if (lips == null || lips.isEmpty() || ms < 0 || ms >= lips.get(lips.size() - 1).end()) return null;
            int lo = 0, hi = lips.size() - 1;
            while (lo < hi) { int mid = (lo + hi) >>> 1; if (lips.get(mid).end() <= ms) lo = mid + 1; else hi = mid; }
            return lips.get(lo);
        }
        /** The vowel of a syllable (Unicode order ㅏ ㅐ ㅑ ㅒ ㅓ ㅔ ㅕ ㅖ ㅗ ㅘ ㅙ ㅚ ㅛ ㅜ ㅝ ㅞ ㅟ ㅠ ㅡ ㅢ ㅣ) → its mouth. */
        static final String[] HANGUL = {"a", "e", "a", "e", "o", "e", "o", "e", "o", "a", "e", "e", "o", "u", "o", "e", "i", "u", "i", "i", "i"};
        static final String[] OPEN = {"1", "0.75", "0.95", "0.7", "0.8", "0.7", "0.75", "0.7", "0.8", "1", "0.75", "0.7", "0.75", "0.7", "0.8", "0.7", "0.6", "0.7", "0.45", "0.5", "0.55"};
    }

    // ── what a line looks like it means (no AI: the decision model may say better, LiveAvatarMood) ──
    /** {expression, gesture} the words suggest by themselves: an apology looks sad, a question tilts, a cheer smiles. */
    public static String[] guess(String line) {
        String s = line == null ? "" : line.toLowerCase(Locale.ROOT);
        if (s.isBlank()) return new String[]{"neutral", ""};
        if (s.matches("(?s).*(미안|죄송|못\\s?했|못\\s?해|실패|안\\s?돼|안\\s?되|없어요|오류|문제가|sorry|failed|can't).*")) return new String[]{"sad", "sigh"};
        if (s.matches("(?s).*(좋아해|사랑|고마워|감사|최고|♥|❤|love).*")) return new String[]{"love", "giggle"};
        if (s.matches("(?s).*(우와|대박|멋지|예쁘|반짝|amazing|wow!).*")) return new String[]{"starry", "hop"};
        if (s.matches("(?s).*(축하|와!|신나|됐어요|완료|끝났어|성공|해냈|great|done|yay).*")) return new String[]{"joy", "hop"};
        if (s.matches("(?s).*(깜짝|정말요\\?|헉|어머|진짜\\?|놀라|wow|really\\?).*")) return new String[]{"surprised", "jump"};
        if (s.matches("(?s).*(흥|치사|삐졌|몰라).*")) return new String[]{"pout", "shake"};
        if (s.matches("(?s).*(화나|짜증|싫어|그만).*")) return new String[]{"angry", "shake"};
        if (s.matches("(?s).*(부끄|쑥스|헤헤|히히).*")) return new String[]{"shy", "giggle"};
        if (s.matches("(?s).*(졸려|피곤|자야|잘\\s?자).*")) return new String[]{"sleepy", "sigh"};
        if (s.matches("(?s).*(음\\.\\.|글쎄|생각해|알아볼게|찾아볼게|잠시만|잠깐만).*")) return new String[]{"thinking", "tilt"};
        if (s.matches("(?s).*(안녕|반가|어서 와|hello|hi\\b).*")) return new String[]{"smile", "bow"};
        if (s.matches("(?s).*(네|응|맞아|그래요|알겠|좋아요|물론).*")) return new String[]{"smile", "nod"};
        if (s.strip().endsWith("?")) return new String[]{"neutral", "tilt"};
        if (s.contains("!")) return new String[]{"smile", "hop"};
        return new String[]{"smile", ""};
    }

    private static float ease(float x) { x = clamp(x, 0, 1); return x * x * (3 - 2 * x); }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }
}
