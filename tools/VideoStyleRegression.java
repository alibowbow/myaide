package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 마이튜브 그림 스타일 (core/VideoChat; 준, sending a picture the app drew: "자꾸 이런 알록달록한 스타일로만 그려줘"). The prompt
 * writer was told to choose colors "as many and as bold or as soft as it calls for", and each look added "never a limit on
 * colors", while only the medium turned: whatever the medium, the AI wrote vivid multicolor and GPT image fell back to the same
 * pastel boxes in a notebook spread with doodle robots. Now a style is a whole art direction (medium, surface, palette and
 * layout feel) bound to the picture, 자동 turns through directions whose palettes differ and never repeats a video's last one,
 * the shared prompt pushes no colors and names the usual look as one not to fall back to, and the user's own words win. On the
 * old code this does not compile (no STYLES, style, styleFor, lastStyle). Run by tools/build.py.
 */
final class VideoStyleRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static final String[] PUSH = {"never a limit on colors", "as many and as bold", "chosen freely", "no fixed palette"};

    public static void main(String[] args) {
        shared();
        directions();
        auto();
        theUserWins();
        kinds();
        review();
        System.out.println("MyTube picture style regression checks passed: " + checked);
    }

    /** The prompt every picture shares pushes no colors and names the usual look as one not to fall back to. */
    static void shared() {
        for (String prompt : new String[]{VideoChat.PICTURE, VideoChat.pictures(1), VideoChat.pictures(3, "landscape", "full")}) {
            for (String push : PUSH) check(!prompt.contains(push), "no push for colors (" + push + ")");
            check(prompt.contains("never fall back to the usual look of boxes each in a different pastel, a notebook or journal spread, a leather sketchbook, "
                + "watercolor washes or doodle robots unless the direction or the user asks for that"), "the usual look named, not to fall back to");
            check(prompt.contains("many bright colors only when the direction or the user asks for them"), "many colors only when asked");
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
        check(VideoChat.STYLES[0][0].equals(VideoChat.AUTO) && VideoChat.direction(VideoChat.AUTO).isEmpty(), "자동 first, no direction of its own");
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
            check(VideoChat.styleNamed(style[1]).equals(style[0]), "a name leads back to its style");
        }
        check(names.size() == VideoChat.STYLES.length, "names differ");
        check(VideoChat.styleShort(VideoChat.AUTO).equals("자동") && VideoChat.styleName("banana").equals("자동 (돌아가며)"), "자동 by name; an unknown id is 자동");
        check(!VideoChat.direction("sketchnote").isEmpty() && VideoChat.styleShort("sketchnote").equals("알록달록 스케치노트"), "the colorful look stays for when it is wanted");
    }

    /** 자동: the whole direction turns (palette too), consecutive pictures differ, and a video never gets its last one again. */
    static void auto() {
        List<String> run = new ArrayList<>(); String last = "";
        for (int t = 0; t < VideoChat.AUTO_ORDER.length; t++) { last = VideoChat.style(VideoChat.AUTO, t, last); run.add(last); }
        check(new HashSet<>(run).size() == VideoChat.AUTO_ORDER.length, "N pictures in a row, N different directions: " + run);
        for (int i = 1; i < run.size(); i++) check(!run.get(i).equals(run.get(i - 1)), "never the same twice in a row: " + run);
        check(run.contains("ink") && run.contains("dark") && run.contains("muted") && run.contains("sketchnote"), "black and white, dark, muted and many colors among them: " + run);
        // The turn is kept for all videos; one video's last picture is never repeated, whatever the turn.
        for (int t = 0; t < 20; t++) for (String before : VideoChat.AUTO_ORDER) check(!VideoChat.style(VideoChat.AUTO, t, before).equals(before), "turn " + t + " after " + before);
        // Its last style is read back from the conversation (the answer names it).
        List<VideoChat.Turn> turns = new ArrayList<>(List.of(VideoChat.Turn.user("그래픽 레코딩", "[그림] …", false),
            VideoChat.Turn.model("[[picture:mytube-picture-1]]\n그림을 그렸어요" + VideoChat.styleNote("minimal") + " · 갤러리와 들퍼레/이미지에 저장했어요.", "GPT 이미지", false),
            VideoChat.Turn.user("이 부분 더 자세히", "이 부분 더 자세히", false), VideoChat.Turn.model("설명이에요.", "AI", false)));
        check(VideoChat.lastStyle(turns).equals("minimal"), "the last picture's style: " + VideoChat.lastStyle(turns));
        int minimalTurn = java.util.Arrays.asList(VideoChat.AUTO_ORDER).indexOf("minimal");
        check(!VideoChat.styleFor(VideoChat.AUTO, minimalTurn, VideoChat.lastStyle(turns), "인포그래픽").equals("minimal"), "not the same look again for that video");
        check(VideoChat.lastStyle(List.of(VideoChat.Turn.model("그냥 답", "AI", false))).isEmpty(), "no picture yet: no last style");
        // A style chosen stays chosen.
        for (int t = 0; t < 9; t++) check(VideoChat.style("editorial", t, "editorial").equals("editorial"), "the style chosen every time");
    }

    /** The user's own words about the look win: with 자동 no direction goes; with a style chosen the prompt says theirs wins. */
    static void theUserWins() {
        for (String own : new String[]{"흑백으로 그려줘", "파스텔 톤 인포그래픽으로", "칠판에 쓴 것처럼 그려 줘", "draw it in watercolor", "알록달록하게 그려줘"})
            check(VideoChat.styleFor(VideoChat.AUTO, 3, "", own).isEmpty(), "자동 leaves the look to the user's words: " + own);
        for (String kind : new String[]{"그래픽 레코딩", "인포그래픽", "4컷 만화", "핵심만 정리해서 그려줘"})
            check(!VideoChat.styleFor(VideoChat.AUTO, 3, "", kind).isEmpty(), "a kind is not a look: " + kind);
        check(VideoChat.styleFor("ink", 0, "", "알록달록하게 그려줘").equals("ink"), "a chosen style still goes with the user's words");
        check(VideoChat.pictures(1, "portrait", "normal", VideoChat.direction("ink")).contains("The user's own words in the last request about style, look or colors win over it."), "theirs wins");
    }

    /** The kind still sets the structure with any style; several pictures keep one direction. */
    static void kinds() {
        for (String[] style : VideoChat.STYLES) {
            String prompt = VideoChat.pictures(1, "landscape", "full", VideoChat.direction(style[0]));
            check(prompt.contains("그래픽 레코딩 / graphic recording: visual notes") && prompt.contains("인포그래픽: bold numbers") && prompt.contains("4컷 만화: four panels"), "kinds kept: " + style[1]);
            check(prompt.contains("its kind as the user asked, which sets what is in it and how it is organized"), "the kind sets the structure");
        }
        check(VideoChat.pictures(2, "portrait", "normal", VideoChat.direction("dark")).contains("each a whole picture in the same style and art direction"), "two pictures, one direction");
    }

    /**
     * 검토: what the first version let through. (1) 신문·잡지 편집 has a · of its own, so the answer's note was read back as
     * "신문", no style, and 자동 could draw that video editorial again. (2) The turn only went up by one, so after 자동 stepped past
     * a video's last style the next picture (another video) got the same style back to back. (3) The + button sent "그래픽
     * 레코딩 스타일로 그려줘", words about style the prompt lets win; and the usual ways people name a look ("지브리 스타일로")
     * were missed while plain words ("밝은 미래", "영상 속 사진") counted as a look. (4) 모던 미니멀 forbade characters, which a
     * 4컷 만화 needs, and several pictures were told to write the direction into "the prompt".
     */
    static void review() {
        for (String[] style : VideoChat.STYLES) {
            if (style[0].equals(VideoChat.AUTO)) continue;
            List<VideoChat.Turn> turns = List.of(VideoChat.Turn.user("인포그래픽", "[그림] …", false),
                VideoChat.Turn.model("[[picture:mytube-picture-2]]\n그림을 그렸어요" + VideoChat.styleNote(style[0]) + " · 갤러리와 들퍼레/이미지에 저장했어요.", "GPT 이미지", false));
            check(VideoChat.lastStyle(turns).equals(style[0]), "read back: " + style[1] + " -> " + VideoChat.lastStyle(turns));
            List<VideoChat.Turn> two = List.of(VideoChat.Turn.model("[[picture:mytube-picture-3]][[picture:mytube-picture-4]]\n2장을 그렸어요" + VideoChat.styleNote(style[0])
                + " · 갤러리와 들퍼레/이미지에 저장했어요. 1장은 못 그렸어요: 한도", "GPT 이미지", false));
            check(VideoChat.lastStyle(two).equals(style[0]), "read back with more after: " + style[1]);
        }
        // As the panel does it: 자동, one turn kept for all videos plus the last style it gave; pictures of three videos in turn.
        int turn = 0; String lastAuto = ""; java.util.Map<Integer, String> lastOf = new java.util.HashMap<>(); String before = "";
        java.util.Map<String, Integer> times = new java.util.HashMap<>();
        for (int n = 0; n < 48; n++) {
            int video = n % 3 == 2 ? 0 : n % 3;   // video 0 twice as often
            String got = VideoChat.styleFor(VideoChat.AUTO, turn, lastOf.getOrDefault(video, ""), lastAuto, "그래픽 레코딩");
            check(!got.isEmpty() && !got.equals(before), "자동 never the same twice in a row, across videos: picture " + n + " " + got);
            check(!got.equals(lastOf.getOrDefault(video, "")), "nor the video's last: " + got);
            turn = VideoChat.turnAfter(got, turn); lastAuto = got; lastOf.put(video, got); before = got; times.merge(got, 1, Integer::sum);
        }
        check(times.size() == VideoChat.AUTO_ORDER.length, "자동 still comes round to every style: " + times);
        // The + button's words are a kind, not a look; a look named the usual ways is the user's.
        for (String kind : new String[]{"대본을 요약해서 그래픽 레코딩으로 그려줘", "그래픽 레코딩 스타일로 그려줘", "인포그래픽 느낌으로", "4컷 만화 형식으로 그려줘",
            "밝은 미래에 대한 부분을 그려줘", "영상 속 사진 설명을 인포그래픽으로", "어두운 역사 부분을 그려줘"})
            check(!VideoChat.namesLook(kind), "not a look: " + kind);
        for (String look : new String[]{"지브리 스타일로 그려줘", "디즈니 풍으로 그려줘", "웹툰 그림체로", "사진처럼 그려줘", "흑백으로", "in a pixel art style"})
            check(VideoChat.namesLook(look), "a look: " + look);
        // A comic keeps its characters in any direction; several pictures each carry the direction.
        for (String[] style : VideoChat.STYLES) check(!VideoChat.direction(style[0]).contains("no characters"), style[1] + " lets a comic keep its characters");
        String one = VideoChat.pictures(1, "portrait", "normal", VideoChat.direction("minimal"));
        check(one.contains("It sets the look only: the kind keeps its structure in it (a 4컷 만화 keeps its four panels, characters and speech bubbles"), "the kind keeps its structure");
        check(one.contains("the kind's name (그래픽 레코딩, 인포그래픽, 만화) is not a look"), "a kind is not a look to the writer either");
        String three = VideoChat.pictures(3, "portrait", "normal", VideoChat.direction("chalk"));
        check(three.contains("binding: write it into every one of the 3 prompts (") && !three.contains("write it into the prompt ("), "every picture carries the direction");
        check(three.contains("each a whole picture in the same style and art direction"), "one direction for the set");
    }
}
