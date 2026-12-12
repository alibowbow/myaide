package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * eyes without irises), SHEET draws the expression pieces on one sheet each (the eyes open, shut and smiling; the mouth
 * closed and in each shape), which LiveParts cuts cell by cell, scales by the sheet's own open eye or closed mouth and sets on
 * the eyes and mouth it measured. (SHAPE, one expression piece per picture in its place, is no step any more since 0.4.912:
 * 19 pictures came down to 12.) Each step may be drawn again until it is good (tries); a step that never
 * is stops the avatar, and the making sheet says which part and offers to draw it again. Pure Java: tools/LiveAvatarRegression
 * checks the plan.
 */
public final class LiveAvatarPlan {
    private LiveAvatarPlan() {}

    public enum Kind { KEEP, MAKE, SHAPE, SHEET }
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
        new Step("eye_sheet", "눈 표정", Kind.SHEET, "a sheet of this character's eyes in a grid of 2 columns and 3 rows, one eye in each cell: the left column is always the eye on the left side of the input picture, the right column the eye on the right side. Row 1: each eye open exactly as it is in the input picture. Row 2: each eye gently closed as in a blink, a soft closed eyelid line with its lashes. Row 3: each eye closed in a happy smile, curved upward like ^", 0.002, 0.5, false),
        new Step("mouth_sheet", "입 모양", Kind.SHEET, "a sheet of this character's mouth in a grid of 4 columns and 2 rows, one mouth in each cell, in this order from left to right, the top row first: 1. the mouth closed exactly as it is in the input picture; 2. open wide as when saying “ah”, showing the inside and the tongue; 3. wide and a little open showing the teeth, as when saying “ee”; 4. small, round and pushed forward, a little open, as when saying “oo”; 5. half open and wide, as when saying “eh”; 6. open in a round O, as when saying “oh”; 7. a happy open smile showing a little of the inside; 8. a small sad frown curving down", 0.001, 0.5, false));

    // ── the expression sheets (준, 2026-12-12: "1번 표정 묶기"): the eyes shut and smiling on one picture, the mouth shapes on
    // another, 19 pictures down to 12. Each sheet carries the feature as the picture has it (open eyes, closed mouth) as its
    // first cells: LiveParts scales every piece by it to the eye or mouth measured on the picture, and sets it there.
    /** What each cell of the eye sheet is, row by row (2 columns: the left eye, the right eye). */
    public static final String[] EYE_CELLS = {"open", "open", "closed", "closed", "smile", "smile"};
    /** What each cell of the mouth sheet is, row by row (4 columns). */
    public static final String[] MOUTH_CELLS = {"closed", "a", "i", "u", "e", "o", "smile", "frown"};
    /** A sheet's cells, its columns and its rows (null for a step that is not a sheet). */
    public static String[] cells(Step step) { return "eye_sheet".equals(step.key()) ? EYE_CELLS : "mouth_sheet".equals(step.key()) ? MOUTH_CELLS : null; }
    public static int cols(Step step) { return "eye_sheet".equals(step.key()) ? 2 : "mouth_sheet".equals(step.key()) ? 4 : 1; }
    public static int rows(Step step) { String[] c = cells(step); return c == null ? 1 : c.length / cols(step); }
    /** The picture's shape asked of Nano Banana: a sheet as its grid is (2:3 for the eyes, 3:2 for the mouths); a part as the
     *  character picture is. */
    public static String aspect(Step step) { return "mouth_sheet".equals(step.key()) ? "landscape" : "portrait"; }
    /** A cell's name in Korean, for the line that says which cell is missing. */
    public static String cellName(Step step, int cell) {
        String c = cells(step)[cell];
        if ("eye_sheet".equals(step.key())) return (cell % 2 == 0 ? "왼" : "오른") + switch (c) { case "open" -> " 뜬 눈"; case "closed" -> " 감은 눈"; default -> " 웃는 눈"; };
        return switch (c) { case "closed" -> "다문 입"; case "a" -> "입 ‘아’"; case "i" -> "입 ‘이’"; case "u" -> "입 ‘우’"; case "e" -> "입 ‘에’"; case "o" -> "입 ‘오’"; case "smile" -> "미소 입"; default -> "시무룩 입"; };
    }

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
            case SHEET -> "Using the input picture of this character as the reference, draw " + step.ask() + ". Draw every feature at the same size as it is in the input picture, centered in its own cell, all cells the same size, with wide empty space between the cells, in exactly the same line art, colors and art style. Only the features themselves: no skin, no face, no hair around them, no grid lines, no borders, no text, no labels, no numbers." + rest;
        };
    }

    /** A try's measured score (LiveParts.measure) at or under this is good enough: no more tries for that step. */
    public static final double GOOD = 13;
    /** Over this, a try is not used at all: the step is drawn again, and when no try is under it the avatar stops there. */
    public static final double BAD = 40;
    /** How many tries each step gets at most (준 may ask for more: "이미지 장수는 제한없이"). */
    public static int tries(int asked) { return Math.max(1, Math.min(8, asked)); }

    // ── Antigravity's image quota (준, 0.4.904: every part came back "image generation quota exceeded … HTTP 429") ──────────
    // The parts are asked for one at a time. A 429 with a reset of a minute or less is waited out and the same try asked again;
    // a longer or unnamed one stops the avatar at once, with one line saying when Antigravity draws again. The parts already
    // drawn stay; drawing again asks only for the rest.
    /** The longest reset the maker waits out by itself (a per-minute limit); a longer one stops and says when. */
    public static final long QUOTA_WAIT = 90_000;
    /** How many short waits one try may take before the maker stops and says so. */
    public static final int QUOTA_WAITS = 6;
    private static final Pattern QUOTA = Pattern.compile("(?i)(\\b429\\b|resource_?exhausted|quota (?:was )?exceeded|exhausted your capac|rate_?limit_?exceeded|too many requests)");
    private static final Pattern AFTER = Pattern.compile("(?i)reset (?:after|in)\\s*((?:\\d+(?:\\.\\d+)?\\s*(?:ms|h|m|s)\\s*)+)");
    private static final Pattern DELAY = Pattern.compile("(?i)\"?(?:quotaResetDelay|retryDelay)\"?\\s*[:=]\\s*\"?((?:\\d+(?:\\.\\d+)?\\s*(?:ms|h|m|s)\\s*)+)");
    private static final Pattern UNIT = Pattern.compile("(?i)(\\d+(?:\\.\\d+)?)\\s*(ms|h|m|s)");
    /** True when an error says the image quota or rate limit ran out. */
    public static boolean quota(String error) { return error != null && QUOTA.matcher(error).find(); }
    /** How long until Antigravity draws again, as the error says it (milliseconds); -1 when it names no time. */
    public static long resetAfter(String error) {
        if (error == null) return -1;
        long best = -1;
        for (Pattern p : List.of(AFTER, DELAY)) {
            Matcher m = p.matcher(error);
            while (m.find()) { long v = span(m.group(1)); if (v >= 0) best = Math.max(best, v); }
        }
        return best;
    }
    private static long span(String text) {
        Matcher u = UNIT.matcher(text); double ms = 0; boolean any = false;
        while (u.find()) {
            any = true; double v = Double.parseDouble(u.group(1));
            switch (u.group(2).toLowerCase(Locale.ROOT)) { case "h" -> ms += v * 3_600_000; case "m" -> ms += v * 60_000; case "s" -> ms += v * 1000; default -> ms += v; }
        }
        return any ? Math.round(ms) : -1;
    }
    /** The one line the making sheet shows: when Antigravity draws again, at the hour, in 준's time (at: epoch ms; -1 unknown). */
    public static String quotaLine(long at, long now, java.time.ZoneId zone) {
        String head = "안티그래비티 그림 쿼터가 다 찼어요";
        if (at <= 0) return head + " · 다시 되는 시각은 오류에 나오지 않았어요";
        long left = Math.max(0, at - now);
        if (left < 60_000) return head + " · 1분 안에 다시 돼요";
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(at).atZone(zone), n = java.time.Instant.ofEpochMilli(now).atZone(zone);
        int h = t.getHour(); String clock = (h < 12 ? "오전 " : "오후 ") + (h % 12 == 0 ? 12 : h % 12) + ":" + String.format(Locale.ROOT, "%02d", t.getMinute());
        long days = java.time.temporal.ChronoUnit.DAYS.between(n.toLocalDate(), t.toLocalDate());
        String day = days == 0 ? "" : days == 1 ? "내일 " : t.getMonthValue() + "월 " + t.getDayOfMonth() + "일 ";
        long min = (left + 59_999) / 60_000; String in = min < 60 ? min + "분 뒤" : min < 48 * 60 ? (min / 60) + "시간" + (min % 60 == 0 ? "" : " " + (min % 60) + "분") + " 뒤" : (min / 1440) + "일 뒤";
        return head + " · " + day + clock + "쯤 다시 돼요 (" + in + ")";
    }
}
