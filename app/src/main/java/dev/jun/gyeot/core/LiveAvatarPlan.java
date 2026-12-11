package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;

/**
 * What the Live2D-style avatar is made of and what each picture asks for (준, 2026-12-11: "캐릭터를 gpt로 이용해 만들고",
 * "나노바나나가 레이어를 분리하고", "이미지 장수는 제한없이 퀄리티를 위해 더 생성 가능", "나노바나나3 이용 … 안티그래비티 구독으로").
 * GPT image draws the character (several candidates, 준 picks one); Nano Banana 3, through the Antigravity subscription, then
 * edits that one picture once per step.
 * Fourth form (준, after 0.4.903: "퀄이 너무한데… 도저히 못 쓸 정도", "레이어작업은 안티그래비티 나노바나나3로 해야돼 무조건"):
 * no part is found any more by comparing a redrawn whole picture with the original (that left jagged edges, scalp bits, ghost
 * arms), and nothing is guessed from the original when a picture fails. Every step is one part alone on a flat key color, on the
 * same canvas: KEEP keeps a part exactly as the picture has it (the front hair, the eyes, the brows, the mouth, the arms, the
 * irises, the accessories), MAKE draws a part the picture hides (the back hair whole, the bare head, the body without arms, the
 * eyes without irises), SHAPE draws an expression piece in its place (the eyes shut or smiling, each mouth shape), which
 * LiveParts sets on the eyes and mouth it measured. Each step may be drawn again until it is good (tries); a step that never
 * is stops the avatar, and the making sheet says which part and offers to draw it again. Pure Java: tools/LiveAvatarRegression
 * checks the plan.
 */
public final class LiveAvatarPlan {
    private LiveAvatarPlan() {}

    public enum Kind { KEEP, MAKE, SHAPE }
    /** One picture Nano Banana makes: one part alone on the key color. min/max: the share of the picture the part may cover;
     *  optional: the character may not have it: an empty picture is then a good answer (no step is, for now: accessories stay
     *  in the hair and the body pictures, where they are drawn, so none shows twice). */
    public record Step(String key, String label, Kind kind, String ask, double min, double max, boolean optional) {}

    public static final List<Step> STEPS = List.of(
        new Step("hair_back", "뒷머리", Kind.MAKE, "ONLY the hair that lies behind the head and the body (the back of the hair, long hair falling behind the shoulders), drawn as one complete piece: continue it naturally where the head, the face and the front hair covered it. No face, no bangs or front hair, no body, no clothes", 0.005, 0.6, false),
        new Step("head", "맨얼굴 머리", Kind.MAKE, "ONLY the head and the neck as they look with no hair at all and an empty face: the bare scalp and forehead, the ears with any earrings, the nose, the cheeks, the jaw and the neck, in the face's own skin color and shading. Paint plain smooth skin where the eyebrows, the eyes and the mouth were. No hair of any kind, no body, no clothes", 0.02, 0.3, false),
        new Step("torso", "몸통", Kind.MAKE, "ONLY the body below the neck: the shoulders, the chest and the clothes with everything worn on the body (ribbons, ties, badges, pendants), with both arms removed (no sleeves hanging, no hands): paint the sides of the body and the clothes whole where the arms covered them. No head, no neck, no hair", 0.04, 0.6, false),
        new Step("arms", "팔", Kind.KEEP, "ONLY both arms with their sleeves and hands, exactly as they are", 0.004, 0.35, false),
        new Step("hair_front", "앞머리", Kind.KEEP, "ONLY the hair that lies in front of the face and the body: the bangs, the side locks and the hair on top of the head, with any clips, ribbons or ornaments worn on that hair, exactly as they are", 0.004, 0.4, false),
        new Step("eyes", "눈", Kind.KEEP, "ONLY the two eyes (the whites, the irises, the pupils, the highlights, the eyelids and the lashes), exactly as they are. No skin around them", 0.0004, 0.03, false),
        new Step("brows", "눈썹", Kind.KEEP, "ONLY the two eyebrows, exactly as they are, whole even where hair covers them a little. No skin around them", 0.0001, 0.02, false),
        new Step("mouth", "입", Kind.KEEP, "ONLY the mouth (the lips and their line), exactly as it is. No skin around it", 0.00003, 0.01, false),
        new Step("blank_eyes", "빈 눈", Kind.MAKE, "ONLY the two eyes with the irises and pupils taken out: the whites fill the whole eye openings, and the eyelids, the lashes and the eye shapes stay exactly as they are. No skin around them", 0.0004, 0.03, false),
        new Step("irises", "눈동자", Kind.KEEP, "ONLY the irises with their pupils and highlights, exactly as they are, whole even where the eyelids cover them a little. No whites, no lashes, no skin", 0.0001, 0.02, false),
        new Step("eyes_closed", "감은 눈", Kind.SHAPE, "ONLY the two eyes gently closed, as in a blink: each a soft closed eyelid line with its lashes, in the picture's own line art and colors", 0.00005, 0.03, false),
        new Step("eyes_smile", "웃는 눈", Kind.SHAPE, "ONLY the two eyes closed in a happy smile, each curved upward like ^ ^, in the picture's own line art and colors", 0.00005, 0.03, false),
        new Step("mouth_a", "입 ‘아’", Kind.SHAPE, "ONLY the mouth open wide as when saying “ah”: the lips, the inside of the mouth and the tongue", 0.00003, 0.02, false),
        new Step("mouth_i", "입 ‘이’", Kind.SHAPE, "ONLY the mouth wide and a little open showing the teeth, as when saying “ee”: the lips and the teeth", 0.00003, 0.02, false),
        new Step("mouth_u", "입 ‘우’", Kind.SHAPE, "ONLY the mouth with the lips small, round and pushed forward, a little open, as when saying “oo”", 0.00003, 0.02, false),
        new Step("mouth_e", "입 ‘에’", Kind.SHAPE, "ONLY the mouth half open and wide, as when saying “eh”: the lips and the inside of the mouth", 0.00003, 0.02, false),
        new Step("mouth_o", "입 ‘오’", Kind.SHAPE, "ONLY the mouth open in a round O, as when saying “oh”: the lips and the inside of the mouth", 0.00003, 0.02, false),
        new Step("mouth_smile", "미소 입", Kind.SHAPE, "ONLY the mouth in a happy open smile showing a little of the inside", 0.00003, 0.02, false),
        new Step("mouth_frown", "시무룩 입", Kind.SHAPE, "ONLY the mouth in a small sad frown curving down", 0.00003, 0.02, false));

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
        String rest = " Fill everything else, the background included, with one flat " + keyWords + " color: no gradient, no shadow, no texture, no outline around the part.";
        String same = " Keep the exact same canvas size and framing as the input picture: the part stays at exactly the same position and size, in the same line art, colors and art style, pixel for pixel. Do not move, zoom, crop, resize or restyle anything. One picture only: no text, no labels, no border, no second copy.";
        return switch (step.kind()) {
            case KEEP -> "Edit the input picture. Keep " + step.ask() + "." + rest + same;
            case MAKE -> "Edit the input picture of this character. Draw " + step.ask() + ", at exactly the place and size where it is in the picture." + rest + same;
            case SHAPE -> "Edit the input picture of this character. Draw " + step.ask() + ", at exactly the place and size of that feature in the picture and in the same style, as a clean piece with no skin around it." + rest + same;
        };
    }

    /** A try's measured score (LiveParts.measure) at or under this is good enough: no more tries for that step. */
    public static final double GOOD = 13;
    /** Over this, a try is not used at all: the step is drawn again, and when no try is under it the avatar stops there. */
    public static final double BAD = 40;
    /** How many tries each step gets at most (준 may ask for more: "이미지 장수는 제한없이"). */
    public static int tries(int asked) { return Math.max(1, Math.min(8, asked)); }
}
