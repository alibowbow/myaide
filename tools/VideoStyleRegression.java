package dev.jun.gyeot.core;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 마이튜브 그림 스타일 (core/VideoChat; 준, sending a picture the app drew: "자꾸 이런 알록달록한 스타일로만 그려줘"). The prompt
 * writer was told to choose colors "as many and as bold or as soft as it calls for", and each look added "never a limit on
 * colors", while only the medium turned: whatever the medium, the AI wrote vivid multicolor and GPT image fell back to the same
 * pastel boxes in a notebook spread with doodle robots. Now a style is a whole art direction (medium, surface, palette and
 * layout feel) bound to the picture, the shared prompt pushes no colors, and the user's own words win.
 *
 * GPT에게 맡기기 (준, 2026-12-02: "자동은 돌아가기던데 그게 아니라 gpt에게 자유롭게 맡기기로"): the first option was 자동 (돌아가며),
 * the app turning through the directions in a fixed order (AUTO_ORDER, turnAfter, the last style read back from the answer)
 * and binding the one it picked. Now it sets no direction and the prompt tells GPT image to choose the look for that video
 * itself, pushing neither colors nor a medium; several pictures get one look the writer chooses freely; the answer names no
 * style it does not know, and for several pictures (the writer chose, and the writer may not be GPT) never says "GPT가 고름":
 * the writer's own "look" name, or 자유롭게 고름 (review of 004be78, which said GPT가 고름 there). On 3a725d6 this does not compile (styleNote(id, words), FREE, free) and, compiled against it, the
 * free checks fail (the 자동 prompt has no free instruction, the rotation is there). Run by tools/build.py.
 */
final class VideoStyleRegression {
    private static int checked, failed;
    /** -Dcount=true (for running against older code): count every failure instead of stopping at the first. */
    private static final boolean COUNT = Boolean.getBoolean("count");
    private static void check(boolean condition, String why) {
        if (!condition) { if (!COUNT) throw new AssertionError(why); failed++; System.out.println("FAIL " + why); }
        checked++;
    }
    private static final String[] PUSH = {"never a limit on colors", "as many and as bold", "chosen freely", "no fixed palette"};

    public static void main(String[] args) {
        shared();
        directions();
        free();
        noRotation();
        theUserWins();
        kinds();
        review();
        kindsKeepTheirLook();
        if (failed > 0) { System.out.println("MyTube picture style regression: " + failed + " of " + checked + " checks failed"); System.exit(1); }
        System.out.println("MyTube picture style regression checks passed: " + checked);
    }

    /** The prompt every picture shares pushes no colors; the usual look is named, not to fall back to, only under a chosen direction. */
    static void shared() {
        for (String prompt : new String[]{VideoChat.PICTURE, VideoChat.pictures(1), VideoChat.pictures(3, "landscape", "full")})
            for (String push : PUSH) check(!prompt.contains(push), "no push for colors (" + push + ")");
        check(!VideoChat.PICTURE.contains("pastel") && !VideoChat.PICTURE.contains("many bright colors"), "the shared prompt pushes no look either way");
        for (String[] style : VideoChat.STYLES) {
            if (style[0].equals(VideoChat.AUTO)) continue;
            String prompt = VideoChat.pictures(1, "portrait", "normal", VideoChat.direction(style[0]));
            check(prompt.contains("never fall back to the usual look of boxes each in a different pastel, a notebook or journal spread, a leather sketchbook, "
                + "watercolor washes or doodle robots unless the direction or the user asks for that"), style[1] + ": the usual look named, not to fall back to");
            check(prompt.contains("many bright colors only when the direction or the user asks for them"), style[1] + ": many colors only when asked");
        }
    }

    /** Each style is a whole direction: its palette and its layout go into the prompt, bound to the picture. */
    static void directions() {
        Map<String, String[]> carries = Map.of(
            "ink", new String[]{"black and grays only", "white space"},
            "muted", new String[]{"two or three muted colors", "white space"},
            "minimal", new String[]{"one bold accent color", "strict grid"},
            "editorial", new String[]{"one spot color", "column grid"},
            "dark", new String[]{"navy or charcoal", "grid"},
            "chalk", new String[]{"two soft chalk accents", "teacher's board"},
            "collage", new String[]{"desaturated", "layered"},
            "sketchnote", new String[]{"many-colored", "every section in its own"});
        check(VideoChat.STYLES[0][0].equals(VideoChat.AUTO) && VideoChat.AUTO.equals("auto") && VideoChat.direction(VideoChat.AUTO).isEmpty(),
            "GPT에게 맡기기 first, still the saved id auto, no direction of its own");
        check(VideoChat.STYLES.length == carries.size() + 1, "every style checked");
        Set<String> names = new HashSet<>();
        for (String[] style : VideoChat.STYLES) {
            names.add(style[1]);
            if (style[0].equals(VideoChat.AUTO)) continue;
            String[] want = carries.get(style[0]); check(want != null, "known style " + style[0]);
            String direction = VideoChat.direction(style[0]);
            for (String piece : want) check(direction.contains(piece), style[1] + " carries " + piece);
            for (String detail : new String[]{"brief", "normal", "full"}) {
                String prompt = VideoChat.pictures(1, "portrait", detail, direction);
                check(prompt.contains("Art direction for this picture, binding: write it into the prompt (its medium, surface, palette and layout feel) and keep to its colors: "
                    + direction + "."), style[1] + " is written in as binding");
                for (String push : PUSH) check(!prompt.contains(push), style[1] + ": no push for colors (" + push + ")");
            }
            check(VideoChat.styleShort(style[0]).equals(style[1]), "the one line shows its whole name: " + style[1]);
            check(VideoChat.styleNote(style[0], "그래픽 레코딩", 1, "").equals(" · 스타일: " + style[1]) && VideoChat.styleNote(style[0], "흑백으로", 3, "흑백 판화").equals(" · 스타일: " + style[1]),
                "a chosen style is named in the answer: " + style[1]);
        }
        check(names.size() == VideoChat.STYLES.length, "names differ");
        check(VideoChat.styleName(VideoChat.AUTO).equals("GPT에게 맡기기") && VideoChat.styleShort(VideoChat.AUTO).equals("GPT 자유"), "GPT에게 맡기기 by name, short on the one line");
        check(VideoChat.styleName("banana").equals("GPT에게 맡기기") && VideoChat.direction("banana").isEmpty(), "an unknown id is GPT에게 맡기기");
        check(!VideoChat.direction("sketchnote").isEmpty() && VideoChat.styleShort("sketchnote").equals("알록달록 스케치노트"), "the colorful look stays for when it is wanted");
    }

    /**
     * GPT에게 맡기기: no direction from STYLES, the prompt tells GPT image to choose the look for this video itself, pushes neither
     * colors nor a medium, and several pictures carry one look the writer chooses freely.
     */
    static void free() {
        String choose = "write into the prompt that GPT image chooses on its own the visual style, medium and palette that best fit this video's subject and mood";
        for (String detail : new String[]{"brief", "normal", "full"}) for (String shape : new String[]{"portrait", "landscape", "square"}) {
            String one = VideoChat.pictures(1, shape, detail, VideoChat.direction(VideoChat.AUTO));
            check(one.contains(choose), "one picture: GPT image chooses the look (" + detail + ", " + shape + ")");
            check(one.contains("set no style, medium or palette yourself"), "the writer sets no look");
            check(!one.contains("Art direction for this picture"), "no art direction");
            for (String[] style : VideoChat.STYLES) if (!style[2].isEmpty()) check(!one.contains(style[2]), "no preset direction: " + style[1]);
            for (String push : new String[]{"pastel", "never fall back", "many bright colors", "as many and as bold", "black and grays only", "muted"})
                check(!one.contains(push), "no push either way (" + push + ")");
            check(one.contains("photographic, editorial, minimal, hand-drawn, dark, colorful"), "any look may suit");
        }
        for (int n = 2; n <= 4; n++) {
            String many = VideoChat.pictures(n, "portrait", "normal", "");
            check(many.contains("choose one look yourself, freely, as the visual style, medium and palette that best fit this video's subject and mood")
                && many.contains("write that same look (medium, surface, palette, lettering) into every one of the " + n + " prompts"), n + " pictures: one free look in every prompt");
            check(many.contains("each a whole picture in the same style and art direction"), n + " pictures look alike");
            check(!many.contains("Art direction for this picture") && !many.contains("pastel") && !many.contains(choose), n + " pictures: no preset, no push, no look left to each picture");
        }
        // The answer names no style the app does not know.
        check(VideoChat.styleNote(VideoChat.AUTO, "그래픽 레코딩", 1, "").equals(" · 스타일: GPT가 고름"), "one picture left to GPT: GPT가 고름");
        check(VideoChat.styleNote(VideoChat.AUTO, "그래픽 레코딩", 1, "흑백 판화").equals(" · 스타일: GPT가 고름"), "one picture: GPT image chose, not the writer");
        check(VideoChat.styleNote(VideoChat.AUTO, "지브리 스타일로 그려줘", 1, "").isEmpty() && VideoChat.styleNote(VideoChat.AUTO, "지브리 스타일로 그려줘", 3, "지브리").isEmpty(),
            "the user's own look: no name made up");
        for (String[] style : VideoChat.STYLES) if (!style[2].isEmpty()) check(!VideoChat.styleNote(VideoChat.AUTO, "인포그래픽", 1, "").contains(style[1]), "no preset named for GPT's pick: " + style[1]);
        // Several pictures: the look comes from the AI that writes the prompts (any connection), so the answer never says GPT chose it.
        for (int n = 2; n <= 4; n++) {
            check(VideoChat.pictures(n, "portrait", "normal", "").contains("put a short Korean name for the look you chose as \"look\""), n + " pictures: the writer names its look");
            check(VideoChat.styleNote(VideoChat.AUTO, "그래픽 레코딩", n, "").equals(" · 스타일: 자유롭게 고름"), n + " pictures, no name: 자유롭게 고름, not GPT");
            check(VideoChat.styleNote(VideoChat.AUTO, "인포그래픽", n, " 흑백\n판화 ").equals(" · 스타일: 흑백 판화"), n + " pictures: the writer's own name, one line");
            check(!VideoChat.styleNote(VideoChat.AUTO, "인포그래픽", n, "").contains("GPT") && !VideoChat.styleNote(VideoChat.AUTO, "인포그래픽", n, "모노톤").contains("GPT"), n + " pictures: never 'GPT가 고름'");
        }
        check(VideoChat.styleNote(VideoChat.AUTO, "", 3, "가".repeat(40)).equals(" · 스타일: " + "가".repeat(19) + "…"), "a long name stays one short line");
    }

    /** No turn through the presets: nothing of 자동 (돌아가며) is left in VideoChat or in the panel. */
    static void noRotation() {
        Set<String> members = new HashSet<>();
        for (java.lang.reflect.Field f : VideoChat.class.getDeclaredFields()) members.add(f.getName());
        for (java.lang.reflect.Method m : VideoChat.class.getDeclaredMethods()) members.add(m.getName());
        for (String gone : new String[]{"AUTO_ORDER", "turnAfter", "style", "styleFor", "lastStyle", "styleNamed"}) check(!members.contains(gone), "no rotation: " + gone);
        String panel = source("app/src/main/java/dev/jun/gyeot/VideoAskPanel.java");
        for (String gone : new String[]{"mytubeLookTurn", "mytubeLastStyle", "turnAfter", "lastStyle("}) check(!panel.contains(gone), "the panel turns nothing: " + gone);
        check(panel.contains("VideoChat.direction(style, kind)") && panel.contains("VideoChat.styleNote(style, question.shown(), count, lookNamed)") && panel.contains("lookNamed = plan.optString(\"look\")"), "the panel binds the chosen style and notes it honestly");
    }
    private static String source(String path) {
        for (java.io.File dir = new java.io.File(System.getProperty("user.dir")).getAbsoluteFile(); dir != null; dir = dir.getParentFile()) {
            java.io.File f = new java.io.File(dir, path);
            if (f.isFile()) try { return java.nio.file.Files.readString(f.toPath()); } catch (java.io.IOException e) { throw new AssertionError(e); }
        }
        throw new AssertionError("no " + path);
    }

    /** The user's own words about the look win: left to GPT, theirs is the look; with a style chosen the prompt says theirs wins. */
    static void theUserWins() {
        for (String own : new String[]{"흑백으로 그려줘", "파스텔 톤 인포그래픽으로", "칠판에 쓴 것처럼 그려 줘", "draw it in watercolor", "알록달록하게 그려줘", "지브리 스타일로"})
            check(VideoChat.namesLook(own), "the user's words name the look: " + own);
        for (String kind : new String[]{"그래픽 레코딩", "인포그래픽", "4컷 만화", "핵심만 정리해서 그려줘"})
            check(!VideoChat.namesLook(kind), "a kind is not a look: " + kind);
        check(VideoChat.pictures(1, "portrait", "normal", "").contains("If the user's own words in the last request name a style, look or colors, that is the look: write theirs in instead."), "left to GPT: theirs is the look");
        check(VideoChat.pictures(3, "portrait", "normal", "").contains("If the user's own words in the last request name a style, look or colors, that is the look for all of them."), "several: theirs for all");
        check(VideoChat.pictures(1, "portrait", "normal", VideoChat.direction("ink")).contains("The user's own words in the last request about style, look or colors win over it."), "theirs wins over a chosen style");
    }

    /** The kind still sets the structure with any style; several pictures keep one direction. */
    static void kinds() {
        for (String[] style : VideoChat.STYLES) {
            String prompt = VideoChat.pictures(1, "landscape", "full", VideoChat.direction(style[0]));
            check(prompt.contains("그래픽 레코딩 / graphic recording: hand-drawn visual notes") && prompt.contains("인포그래픽: bold numbers") && prompt.contains("4컷 만화: four drawn panels"), "kinds kept: " + style[1]);
            check(prompt.contains("its kind as the user asked, which sets what is in it and how it is organized"), "the kind sets the structure");
        }
        check(VideoChat.pictures(2, "portrait", "normal", VideoChat.direction("dark")).contains("each a whole picture in the same style and art direction"), "two pictures, one direction");
        for (int n = 1; n <= 3; n++) check(VideoChat.pictures(n, "portrait", "normal", "").contains("the kind keeps its structure and its own look in it (a graphic recording stays hand-drawn visual notes, a 4컷 만화 keeps its four drawn panels, characters and speech bubbles"), "left to GPT, the kind keeps its structure: " + n);
    }

    /**
     * 검토 (first version of the styles): the + button sent "그래픽 레코딩 스타일로 그려줘", words about style the prompt lets win; the
     * usual ways people name a look ("지브리 스타일로") were missed while plain words ("밝은 미래", "영상 속 사진") counted as a look;
     * 모던 미니멀 forbade characters, which a 4컷 만화 needs; several pictures were told to write the direction into "the prompt".
     */
    static void review() {
        // The + button's words are a kind, not a look; a look named the usual ways is the user's.
        for (String kind : new String[]{"대본을 요약해서 그래픽 레코딩으로 그려줘", "그래픽 레코딩 스타일로 그려줘", "인포그래픽 느낌으로", "4컷 만화 형식으로 그려줘",
            "밝은 미래에 대한 부분을 그려줘", "영상 속 사진 설명을 인포그래픽으로", "어두운 역사 부분을 그려줘"})
            check(!VideoChat.namesLook(kind), "not a look: " + kind);
        for (String look : new String[]{"지브리 스타일로 그려줘", "디즈니 풍으로 그려줘", "웹툰 그림체로", "사진처럼 그려줘", "흑백으로", "in a pixel art style"})
            check(VideoChat.namesLook(look), "a look: " + look);
        // A comic keeps its characters in any direction; several pictures each carry the direction.
        for (String[] style : VideoChat.STYLES) check(!VideoChat.direction(style[0]).contains("no characters"), style[1] + " lets a comic keep its characters");
        String one = VideoChat.pictures(1, "portrait", "normal", VideoChat.direction("minimal"));
        check(one.contains("It sets the look only: the kind keeps its structure and its own look in it (a graphic recording stays hand-drawn visual notes, a 4컷 만화 keeps its four drawn panels, characters and speech bubbles"), "the kind keeps its structure");
        check(one.contains("the kind's name (그래픽 레코딩, 인포그래픽, 만화) is not a look"), "a kind is not a look to the writer either");
        String three = VideoChat.pictures(3, "portrait", "normal", VideoChat.direction("chalk"));
        check(three.contains("binding: write it into every one of the 3 prompts (") && !three.contains("write it into the prompt ("), "every picture carries the direction");
        check(three.contains("each a whole picture in the same style and art direction"), "one direction for the set");
    }

    /** Layout a style may ask of notes that fights a comic's panels and characters. */
    private static final String[] FIGHTS_PANELS = {"pull quotes", "lead number", "only a few simple drawings", "a few large shapes rather than many small boxes", "teacher's board"};
    /** The clauses of a style's medium that would erase a drawn kind's own look. */
    private static final String[] ERASES = {"no hand-drawn", "hand-drawn wobble", "flat vector", "flat illustration", "no mascots", "no doodles",
        "decorative doodles", "no characters", "no texture", "the content as clean charts", "people only as generic figures"};

    /**
     * 그래픽 레코딩 with 모던 미니멀 (준, 2026-12-02, with the picture: "그래픽레코딩을 골라도 적용이 안되는데? 안에서 모던을 적용하니
     * 충돌난거 아냐?"): the rule was "the kind sets the structure only, the style the look", and 모던 미니멀 said "flat vector …, no
     * mascots or decorative doodles, no hand-drawn wobble, no texture", which erased what makes a graphic recording one: GPT
     * image drew a flat vector infographic grid. Now each kind has its own look bound into the prompt (essence), and for a drawn
     * kind (그래픽 레코딩, 4컷 만화) a style gives only its palette, surface, mood and restraint (direction(id, kind)); 인포그래픽 and
     * words naming no kind keep the whole direction. On db3aac6 this does not compile (kindOf, direction(id, kind), the kind
     * argument); with those added as the old behavior (no kind read, the whole direction) the checks below fail.
     */
    static void kindsKeepTheirLook() {
        // The kind is read from the words the + menu sends and from the user's own.
        Map<String, String> words = Map.of(
            "[그림] 대본을 요약해서 그래픽 레코딩으로 그려줘", VideoChat.RECORDING, "[그림] 핵심 내용과 숫자를 인포그래픽으로 그려줘", VideoChat.INFOGRAPHIC,
            "[그림] 영상 내용을 4컷 만화로 그려줘", VideoChat.COMIC, "그래픽 레코딩 스타일로 그려줘", VideoChat.RECORDING, "스케치노트로 정리해서 그려 줘", VideoChat.RECORDING,
            "만화로 그려줘", VideoChat.COMIC, "draw it as a graphic recording", VideoChat.RECORDING, "핵심만 그려줘", "", "웹툰 그림체로 그려줘", "", "흑백으로 그려줘", "");
        for (Map.Entry<String, String> w : words.entrySet()) check(w.getValue().equals(VideoChat.kindOf(w.getKey())), "the kind of \"" + w.getKey() + "\" is " + w.getValue());
        String panel = source("app/src/main/java/dev/jun/gyeot/VideoAskPanel.java");
        check(panel.contains("VideoChat.kindAsked(sent)") && panel.contains("VideoChat.pictures(count, aspect, detail, look, kind)"), "the panel reads the kind and binds it");
        check(panel.contains("\"대본을 요약해서 그래픽 레코딩으로 그려줘\"") && panel.contains("\"영상 내용을 4컷 만화로 그려줘\""), "the + menu's words are the ones read here");

        Map<String, String[]> essence = Map.of(
            VideoChat.RECORDING, new String[]{"hand-drawn visual notes", "marker and pen lines drawn by hand", "hand lettering", "doodle icons", "arrows and connectors", "hand-drawn frames"},
            VideoChat.COMIC, new String[]{"drawn panels in reading order", "four for a 4컷 만화", "same drawn characters recurring", "speech bubbles"},
            VideoChat.INFOGRAPHIC, new String[]{"charts, big numbers and icons laid out clearly", "in whatever medium the look sets"});
        // The palette, surface and mood a style keeps inside a drawn kind.
        Map<String, String> keeps = Map.of("ink", "black and grays only", "muted", "two or three muted colors", "minimal", "one bold accent color",
            "editorial", "one spot color", "dark", "navy or charcoal", "chalk", "two soft chalk accents", "collage", "desaturated", "sketchnote", "many-colored");
        for (String[] style : VideoChat.STYLES) check(style.length == 4, style[1] + ": a whole direction and its drawn part");
        for (String[] style : VideoChat.STYLES) for (String kind : new String[]{VideoChat.RECORDING, VideoChat.COMIC, VideoChat.INFOGRAPHIC, ""}) for (int n = 1; n <= 3; n += 2) {
            String look = VideoChat.direction(style[0], kind), prompt = VideoChat.pictures(n, "portrait", "normal", look, kind), at = style[1] + " × " + (kind.isEmpty() ? "직접 적기" : kind) + " × " + n;
            int bound = prompt.indexOf("The kind's own look is binding"); String binding = bound < 0 ? "" : prompt.substring(bound);
            for (String piece : essence.getOrDefault(kind, new String[0])) check(binding.contains(piece), at + ": the kind's own look, bound (" + piece + ")");
            if (n > 1 && !kind.isEmpty()) check(binding.contains("Write that into every one of the " + n + " prompts") && !prompt.contains("Write that into the prompt"), at + ": every prompt carries the kind's look");
            if (!kind.isEmpty()) check(prompt.contains("The kind's own look is binding, whatever the style") && prompt.contains("Only the user's own words in the last request may change it."), at + ": bound, the user's words still win");
            else check(!prompt.contains("The kind's own look is binding"), at + ": no kind named, none bound");
            if (style[0].equals(VideoChat.AUTO)) {
                check(look.isEmpty(), at + ": GPT에게 맡기기 sets no look");
                if (!kind.isEmpty()) check(prompt.contains(n == 1 ? "GPT image chooses the rest of the look (palette, surface, mood) within it"
                    : "the one look you choose for them sets only the rest (palette, surface, mood) within it"), at + ": the free look picks only the rest");
                continue;
            }
            if (VideoChat.drawnKind(kind)) {
                for (String erase : ERASES) check(!prompt.contains(erase), at + ": nothing erases the drawing (" + erase + ")");
                check(!prompt.contains(VideoChat.direction(style[0])), at + ": not the whole direction");
                check(look.contains(keeps.get(style[0])), at + ": the style's palette kept (" + keeps.get(style[0]) + ")");
                check(prompt.contains("palette, surface, mood and restraint, inside the kind's own drawn look") && prompt.contains("never a medium that removes the hand drawing"), at + ": the style within the kind");
                check(binding.contains(VideoChat.RECORDING.equals(kind) ? "hand-drawn visual notes" : "drawn panels in reading order"), at + ": drawn, in the binding");
                if (VideoChat.COMIC.equals(kind)) for (String fight : FIGHTS_PANELS) check(!prompt.contains(fight), at + ": nothing fights the panels (" + fight + ")");
                check(!look.contains("serif (Myeongjo-style) title lettering"), at + ": titles hand-lettered too");
            } else {
                check(look.equals(VideoChat.direction(style[0])) && prompt.contains("(its medium, surface, palette and layout feel) and keep to its colors: " + VideoChat.direction(style[0]) + "."), at + ": the whole direction");
            }
        }
        // The one 준 saw.
        String seen = VideoChat.pictures(4, "portrait", "normal", VideoChat.direction("minimal", VideoChat.kindOf("[그림] 대본을 요약해서 그래픽 레코딩으로 그려줘")), VideoChat.kindOf("[그림] 대본을 요약해서 그래픽 레코딩으로 그려줘"));
        check(seen.contains("hand-drawn visual notes") && !seen.contains("no hand-drawn") && !seen.contains("flat vector") && !seen.contains("decorative doodles") && seen.contains("one bold accent color"),
            "모던 미니멀 × 그래픽 레코딩 × 4: hand-drawn, in minimal restraint");
        check(VideoChat.essence("").isEmpty() && VideoChat.direction("banana", VideoChat.RECORDING).isEmpty(), "no kind, no essence; an unknown style still sets no look");
        review1151();
        check(VideoChat.pictures(1, "portrait", "normal", VideoChat.direction("ink")).equals(VideoChat.pictures(1, "portrait", "normal", VideoChat.direction("ink"), "")), "no kind is the prompt it was");
    }

    /**
     * Review of 1151fbf: a redraw ("다시 그려줘") lost the kind, since only the words sent now were read, and got 모던 미니멀's whole
     * direction again; "만화풍으로" and "만화처럼" (a drawing style) bound panels and speech bubbles, "만화 스타일 인포그래픽" was a
     * comic and "그래픽 레코딩 말고 인포그래픽으로" a graphic recording (the first named won); 신문·잡지 asked a graphic recording for
     * serif title lettering against its hand lettering and a comic for pull quotes, 모던 미니멀 a comic for "only a few simple
     * drawings"; several pictures were told to write the kind's look into "the prompt". On 1151fbf this does not compile
     * (kindAsked); with kindAsked added as the old reading (the words sent now only) the checks below fail.
     */
    static void review1151() {
        Map<String, String> words = Map.of("만화풍으로 그려줘", "", "만화처럼 그려줘", "", "만화 같은 느낌으로 그려 줘", "", "만화 스타일 인포그래픽으로 그려줘", VideoChat.INFOGRAPHIC,
            "그래픽 레코딩 말고 인포그래픽으로 그려줘", VideoChat.INFOGRAPHIC, "인포그래픽 대신 4컷 만화로 그려줘", VideoChat.COMIC, "만화 캐릭터가 나오는 인포그래픽", VideoChat.INFOGRAPHIC,
            "4컷 만화 형식으로 그려줘", VideoChat.COMIC, "만화 스타일로 그려줘", VideoChat.COMIC, "draw it as a comic-like infographic", VideoChat.INFOGRAPHIC);
        for (Map.Entry<String, String> w : words.entrySet()) check(w.getValue().equals(VideoChat.kindOf(w.getKey())), "the kind of \"" + w.getKey() + "\" is " + w.getValue());

        // A redraw keeps the kind of the picture before it; its own words still name another.
        VideoChat.Turn recording = VideoChat.Turn.user("그래픽 레코딩", VideoChat.DRAW + "대본을 요약해서 그래픽 레코딩으로 그려줘", false), drawn = VideoChat.Turn.model("[[picture:a]]", "GPT", false);
        java.util.List<VideoChat.Turn> talk = new java.util.ArrayList<>(java.util.List.of(recording, drawn, VideoChat.Turn.user("다시 그려줘", "다시 그려줘", false)));
        check(VideoChat.RECORDING.equals(VideoChat.kindAsked(talk)), "다시 그려줘 after 그래픽 레코딩 is a graphic recording");
        talk.add(drawn); talk.add(VideoChat.Turn.user("이 영상 만화 원작이야?", "이 영상 만화 원작이야?", false)); talk.add(VideoChat.Turn.model("아니요.", "GPT", false));
        talk.add(VideoChat.Turn.user("4장으로 다시 그려줘", "4장으로 다시 그려줘", false));
        check(VideoChat.RECORDING.equals(VideoChat.kindAsked(talk)), "4장으로 다시 그려줘, two redraws and a question later, is still a graphic recording");
        String redraw = VideoChat.pictures(4, "portrait", "normal", VideoChat.direction("minimal", VideoChat.kindAsked(talk)), VideoChat.kindAsked(talk));
        check(redraw.contains("hand-drawn visual notes: marker and pen lines") && !redraw.contains("flat vector") && !redraw.contains("no hand-drawn"), "the redraw is hand-drawn in minimal restraint");
        talk.add(drawn); talk.add(VideoChat.Turn.user("인포그래픽으로 다시 그려줘", "인포그래픽으로 다시 그려줘", false));
        check(VideoChat.INFOGRAPHIC.equals(VideoChat.kindAsked(talk)), "a redraw that names another kind is that kind");
        check(VideoChat.kindAsked(java.util.List.of(VideoChat.Turn.user("일반 요약", "4컷 만화로 요약", true), VideoChat.Turn.model("…", "Gemini", true), VideoChat.Turn.user("핵심만 그려줘", "핵심만 그려줘", false))).isEmpty(),
            "no picture asked a kind before: none");
        check(VideoChat.kindAsked(java.util.List.of(VideoChat.Turn.user("핵심만 그려줘", VideoChat.DRAW + "핵심만 그려줘", false))).isEmpty(), "핵심만 그려줘: no kind");

        // The style's layout fits the kind.
        String editorial = VideoChat.direction("editorial", VideoChat.RECORDING);
        check(editorial.contains("hand-lettered titles") && !editorial.contains("title lettering") && editorial.contains("pull quotes and a big lead number"), "신문·잡지 × 그래픽 레코딩: hand-lettered serif titles, its pull quotes kept");
        for (String id : new String[]{"editorial", "minimal", "muted", "chalk"}) {
            String comic = VideoChat.direction(id, VideoChat.COMIC);
            for (String fight : FIGHTS_PANELS) check(!comic.contains(fight), id + " × 4컷 만화: nothing fights the panels (" + fight + ")");
        }
        check(VideoChat.direction("chalk", VideoChat.RECORDING).contains("teacher's board"), "칠판 × 그래픽 레코딩 keeps the teacher's board");
        check(VideoChat.direction("editorial", VideoChat.INFOGRAPHIC).equals(VideoChat.direction("editorial")), "인포그래픽 keeps the whole direction");
        String three = VideoChat.pictures(3, "portrait", "normal", VideoChat.direction("ink", VideoChat.INFOGRAPHIC), VideoChat.INFOGRAPHIC);
        check(three.contains("Write that into every one of the 3 prompts; the style above sets its medium") && three.contains("each picture is an infographic"), "인포그래픽 × 3: every prompt");
    }
}
