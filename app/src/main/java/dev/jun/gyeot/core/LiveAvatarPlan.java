package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;

/**
 * What the Live2D-style avatar is made of and what each picture asks for (준, 2026-12-11: "캐릭터를 gpt로 이용해 만들고",
 * "나노바나나가 레이어를 분리하고", "이미지 장수는 제한없이 퀄리티를 위해 더 생성 가능", "나노바나나3 이용 … 안티그래비티 구독으로").
 * GPT image draws the character (several candidates, 준 picks one); Nano Banana, through the Antigravity subscription, then
 * edits that one picture once per step. Second form (after 0.4.872, "레이어는 엉망"): no part is asked to be drawn alone from
 * scratch any more except the hair on a flat key color; every other step is the whole picture with one thing taken away or
 * changed (bald, faceless, the eyes blank, shut, smiling, each mouth shape), on the same canvas, so LiveCut can take each part
 * from the original itself where the two pictures differ. Each step may be drawn again until it is good (tries), and the best
 * try is kept (LiveCut.score, LiveLayers.layerScore). Pure Java: tools/LiveAvatarRegression checks the plan.
 */
public final class LiveAvatarPlan {
    private LiveAvatarPlan() {}

    public enum Kind { LAYER, VARIANT }
    /** One picture Nano Banana makes. min/max: for a layer, the share of the picture the kept part may cover; for a variant, the
     *  share of the character that should change (LiveCut.CHANGE); optional: the avatar is made without it when it fails. */
    public record Step(String key, String label, Kind kind, String ask, double min, double max, boolean optional) {}

    public static final List<Step> STEPS = List.of(
        new Step("bald", "머리카락 지우기", Kind.VARIANT, "the character has no hair at all: remove every hair (the bangs, the side locks, the hair on top and the back hair) and draw the bare scalp, the forehead, the ears and the sides of the face and neck in the same skin color and shading, as they would look under the hair. Keep the eyebrows, the eyes, the nose, the mouth, the body and the clothes exactly as they are", 0.03, 0.6, false),
        new Step("faceless", "이목구비 지우기", Kind.VARIANT, "the face has no eyebrows, no eyes, no nose and no mouth: paint plain smooth skin, in the face's own skin color and shading, where the eyebrows, the eyes with their lashes, the nose and the mouth were. Keep the face's outline, the hair, the body and the clothes exactly as they are", 0.002, 0.09, false),
        new Step("hair_front", "앞머리", Kind.LAYER, "ONLY the hair that lies in front of the face and the body: the bangs, the side locks and the hair on top of the head, exactly where they are. Remove the face, the back hair behind the head and the body", 0.0, 0.55, true),
        new Step("hair_back", "뒷머리", Kind.LAYER, "ONLY the hair that lies behind the head and body (the back of the hair, long hair falling behind the shoulders), and continue it naturally where the head and the front hair covered it so it is one complete piece. Remove the face, the bangs and front hair, the body and the clothes", 0.0, 0.6, true),
        new Step("blank_eyes", "빈 눈", Kind.VARIANT, "the eyes are empty: the whites of the eyes fill the whole eye openings, with no iris and no pupil. Keep the eyelids, the eyelashes and their shapes exactly", 0.0004, 0.03, true),
        new Step("eyes_closed", "눈 감기", Kind.VARIANT, "both eyes are gently closed: each eye is a soft closed eyelid line with its lashes, as in a blink. Nothing else changes", 0.0008, 0.04, false),
        new Step("eyes_smile", "웃는 눈", Kind.VARIANT, "both eyes are closed in a happy smile, curved upward like ^ ^. Nothing else changes", 0.0008, 0.04, true),
        new Step("mouth_a", "입 ‘아’", Kind.VARIANT, "the mouth is open wide as when saying “ah”, showing the inside of the mouth and the tongue", 0.0002, 0.03, false),
        new Step("mouth_i", "입 ‘이’", Kind.VARIANT, "the mouth is wide and a little open showing the teeth, as when saying “ee”", 0.0002, 0.03, true),
        new Step("mouth_u", "입 ‘우’", Kind.VARIANT, "the lips are small, round and pushed forward, a little open, as when saying “oo”", 0.0002, 0.03, true),
        new Step("mouth_e", "입 ‘에’", Kind.VARIANT, "the mouth is half open and wide, as when saying “eh”", 0.0002, 0.03, true),
        new Step("mouth_o", "입 ‘오’", Kind.VARIANT, "the mouth is open in a round O, as when saying “oh”", 0.0002, 0.03, true),
        new Step("mouth_smile", "미소 입", Kind.VARIANT, "the mouth is a happy open smile showing a little of the inside", 0.0002, 0.03, true),
        new Step("mouth_frown", "시무룩 입", Kind.VARIANT, "the mouth is a small sad frown curving down", 0.0002, 0.03, true),
        // third round (준: "이거 능가할 정도의 퀄로 고도화"): more pictures, each with one thing taken away or added, for more parts
        // that move on their own (LiveCut)
        new Step("no_shine", "눈 하이라이트 지우기", Kind.VARIANT, "the eyes have no highlights: remove every white or bright catchlight and sparkle from the irises and paint the iris's own color there, so each iris is plain. The eyelids, the lashes and the shape of the irises stay exactly", 0.00005, 0.01, true),
        new Step("blush", "볼 홍조", Kind.VARIANT, "the cheeks are blushing: a soft pink flush across both cheeks under the eyes, in the picture's own style, with a few fine blush lines if the style uses them", 0.0005, 0.05, true),
        new Step("no_ears", "귀 지우기", Kind.VARIANT, "the character has no ears: remove both ears and paint what is behind them (the hair, the neck or the background) there, as it would look. Nothing else changes", 0.0002, 0.03, true),
        new Step("no_arms", "팔 지우기", Kind.VARIANT, "the character has no arms: remove both arms with their sleeves and hands, and paint the sides of the body and the clothes under them, whole and continuous, and the background beside them. The shoulders, the torso, the head and the hair stay exactly", 0.004, 0.3, true),
        new Step("no_accessories", "장신구 지우기", Kind.VARIANT, "the character wears no accessories: remove every ornament that is not the hair, the face or the main clothes (hair clips, hair ribbons, bows, ties, badges, pendants, straps, earrings, cat ears, hats) and paint what is under each one. Everything else stays exactly", 0.0003, 0.12, true));

    public static Step step(String key) { for (Step s : STEPS) if (s.key().equals(key)) return s; return null; }

    /** The drawing styles offered, by id, with their words for the screen and for GPT image. */
    public static final String[][] STYLES = {
        {"anime", "애니", "Japanese anime style, clean line art and soft cel shading"},
        {"webtoon", "웹툰", "Korean webtoon style, clean line art, soft gradients"},
        {"chibi", "치비", "cute chibi style with a big head and small body, thick clean lines"},
        {"pastel", "파스텔", "soft pastel illustration with gentle watercolor-like shading and clean outlines"},
        {"semi", "반실사", "semi-realistic digital painting with clean edges and soft lighting"}};
    public static String style(String id) { for (String[] s : STYLES) if (s[0].equals(id)) return s[2]; return STYLES[0][2]; }

    /** The flat background GPT draws on (LiveLayers.corner finds it again). */
    public static final String BACKGROUND = "#E6E6E6";

    /**
     * GPT image's prompt for one candidate character: 준's words (who it is, what it wears) in a pose a talking avatar can be
     * made from: front facing, symmetric, upright, arms away from the face, eyes and brows visible, mouth closed, on a flat
     * background with room above the head. reference: a picture is attached to start from.
     */
    public static String characterPrompt(String description, String styleId, boolean reference) {
        String who = description == null ? "" : description.strip();
        if (who.length() > 1200) who = who.substring(0, 1200);
        StringBuilder p = new StringBuilder();
        p.append(reference ? "Using the attached picture as the reference for the character's look, draw " : "Draw ")
            .append("an original character for a Live2D-style talking avatar")
            .append(who.isEmpty() ? ": a friendly assistant character with a clear, likeable design" : ": " + who).append(". ")
            .append("Style: ").append(style(styleId)).append(". ")
            .append("One character only, the upper body from the waist up, facing straight at the viewer in a symmetric neutral pose, the head upright and centered in the upper half of the picture with empty space above it, ")
            .append("the arms relaxed down at the sides and away from the face and hair, nothing held in the hands. ")
            .append("Eyes open and looking straight at the viewer, both eyebrows clearly visible, the hair not covering the eyes, the mouth closed in a calm, gentle expression. ")
            .append("Plain flat light gray background (").append(BACKGROUND).append(") and nothing else: no props, no text, no logo, no frame, no floor, no cast shadow. ")
            .append("The whole head and hair are inside the picture.");
        return p.toString();
    }

    /** Nano Banana's prompt for a step, on the key color (LiveLayers.KEYS[key]). */
    public static String partPrompt(Step step, int key) {
        String keyWords = LiveLayers.KEY_NAMES[key] + String.format(Locale.ROOT, " (#%06X)", LiveLayers.KEYS[key]);
        String same = "Keep the exact same canvas size, framing, position, size, line art, colors and art style as the input picture, pixel for pixel: do not move, zoom, crop, resize, redraw or restyle anything that is kept, and keep the flat background exactly as it is. No text, no border.";
        if (step.kind() == Kind.LAYER)
            return "Edit the input picture. Keep " + step.ask() + ". Fill everything else with one flat " + keyWords
                + " color with no gradient, no shadow and no texture. " + same;
        return "Edit the input picture: the same character, the same pose and the same background. Change only one thing: " + step.ask() + ". " + same;
    }

    /** A try's measured score at or under this is good enough: no more tries for that step. */
    public static final double GOOD = 13;
    /** Over this, a try is not used at all. */
    public static final double BAD = 40;
    /** How many tries each step gets at most (준 may ask for more: "이미지 장수는 제한없이"). */
    public static int tries(int asked) { return Math.max(1, Math.min(8, asked)); }
}
