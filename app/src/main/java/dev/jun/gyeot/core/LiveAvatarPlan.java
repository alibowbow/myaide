package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;

/**
 * What the Live2D-style avatar is made of and what each picture asks for (준, 2026-12-11: "캐릭터를 gpt로 이용해 만들고",
 * "나노바나나가 레이어를 분리하고", "이미지 장수는 제한없이 퀄리티를 위해 더 생성 가능", "나노바나나3 이용 … 안티그래비티 구독으로").
 * GPT image draws the character (several candidates, 준 picks one); Nano Banana, through the Antigravity subscription, then
 * edits that one picture once per part: a part kept alone on a flat key color (the layers: back hair, body, face, front hair,
 * brows, irises, the whole character), or the same picture with one thing changed (the variants: eyes closed, smiling eyes,
 * empty eyes, each mouth shape). Each step may be drawn again until it is good (tries), and the best try is kept
 * (LiveLayers measures them). Pure Java: tools/LiveAvatarRegression checks the plan.
 */
public final class LiveAvatarPlan {
    private LiveAvatarPlan() {}

    public enum Kind { LAYER, VARIANT }
    /** One picture Nano Banana makes. min/max: the share of the picture the kept part may cover (a layer outside it is not good);
     *  optional: it may come back empty (short hair has no back hair, bangs can hide the brows). */
    public record Step(String key, String label, Kind kind, String ask, double min, double max, boolean optional) {}

    public static final List<Step> STEPS = List.of(
        new Step("cut", "배경 지우기", Kind.LAYER, "the whole character exactly as it is (hair, face, body, clothes)", 0.08, 0.95, false),
        new Step("hair_back", "뒷머리", Kind.LAYER, "ONLY the hair that lies behind the head and body (the back of the hair, long hair falling behind the shoulders). Remove the face, the bangs and front hair, the body and the clothes, and continue the back hair naturally where the head covered it so it is one complete piece", 0.0, 0.6, true),
        new Step("body", "몸·옷", Kind.LAYER, "ONLY the neck, shoulders, torso, arms and clothes. Remove the head and all of the hair, and draw the neck, shoulders and clothes complete where the hair covered them", 0.04, 0.75, false),
        new Step("face", "얼굴", Kind.LAYER, "ONLY the head's skin with its ears, eyes, nose and mouth, as if the character had no hair and no eyebrows: paint plain skin where the eyebrows were, and draw the forehead, the top of the head and the sides of the face complete where the hair covered them. Remove the neck below the jaw and the body", 0.015, 0.4, false),
        new Step("hair_front", "앞머리", Kind.LAYER, "ONLY the front hair: the bangs, the side locks and the hair on top of the head that lies in front of the face. Remove the face, the back hair and the body", 0.0, 0.55, true),
        new Step("brows", "눈썹", Kind.LAYER, "ONLY the two eyebrows, drawn complete even where hair covered them. Remove everything else, the hair too", 0.0, 0.03, true),
        new Step("iris", "눈동자", Kind.LAYER, "ONLY the irises and pupils of both eyes, each drawn as a complete round iris (also the parts the eyelids hide), with their highlights. Remove everything else: the whites of the eyes, the eyelids, the lashes, the skin", 0.0003, 0.03, true),
        new Step("whites", "빈 눈", Kind.VARIANT, "the eyes are empty: the whites of the eyes fill the whole eye openings, with no iris and no pupil. Keep the eyelids, the eyelashes and their shapes exactly", 0, 0, true),
        new Step("eyes_closed", "눈 감기", Kind.VARIANT, "both eyes are gently closed: each eye is a soft closed eyelid line with its lashes, as in a blink. Nothing else changes", 0, 0, false),
        new Step("eyes_smile", "웃는 눈", Kind.VARIANT, "both eyes are closed in a happy smile, curved upward like ^ ^. Nothing else changes", 0, 0, true),
        new Step("mouth_a", "입 ‘아’", Kind.VARIANT, "the mouth is open wide as when saying “ah”", 0, 0, false),
        new Step("mouth_i", "입 ‘이’", Kind.VARIANT, "the mouth is wide and a little open showing the teeth, as when saying “ee”", 0, 0, true),
        new Step("mouth_u", "입 ‘우’", Kind.VARIANT, "the lips are small, round and pushed forward, as when saying “oo”", 0, 0, true),
        new Step("mouth_e", "입 ‘에’", Kind.VARIANT, "the mouth is half open and wide, as when saying “eh”", 0, 0, true),
        new Step("mouth_o", "입 ‘오’", Kind.VARIANT, "the mouth is open in a round O, as when saying “oh”", 0, 0, true),
        new Step("mouth_smile", "미소 입", Kind.VARIANT, "the mouth is a gentle closed smile", 0, 0, true),
        new Step("mouth_frown", "시무룩 입", Kind.VARIANT, "the mouth is a small sad frown curving down", 0, 0, true));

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
        String same = "Keep the exact same canvas, framing, position, size, line art, colors and art style as the input picture: do not move, resize, redraw or restyle anything that is kept. No text, no border.";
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
