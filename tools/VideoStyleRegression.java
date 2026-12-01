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
}
