package dev.jun.gyeot.core;

import dev.jun.gyeot.core.PagePaint.Act;

/**
 * core/PagePaint: the AI browser's page back on screen (준: "다른데 나갔다 오거나 들퍼레 업데이트 하고 들어오면 자꾸 로드가 고장나", a page
 * left white under the address bar until reloaded). With a clock: a page that paints is left alone, a fine page with no fresh
 * paint is looked at once and left alone, a white one is put on screen again, then loaded again, then told about, each once;
 * a moving load is never touched, a stalled one is looked at first; a page that is all black or all one colour is drawn.
 */
public final class PagePaintRegression {
    private static int checks;
    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static void is(Act want, Act got, String what) { check(want == got, what + ": " + got + " (wanted " + want + ")"); }

    public static void main(String[] args) {
        // A page that paints after coming back: nothing, ever.
        PagePaint p = new PagePaint();
        p.shown(1_000);
        is(Act.NONE, p.check(2_000, false, 0), "before the first look");
        p.painted();
        for (long t = 2_000; t < 60_000; t += 500) is(Act.NONE, p.check(t, false, 0), "painted at " + t);

        // A fine page with no fresh paint event: one look, something on it, left alone.
        p = new PagePaint(); p.painted(); p.shown(0);
        check(!p.isPainted(), "a page put back on screen is not taken as painted from before");
        is(Act.NONE, p.check(PagePaint.FIRST_MS - 1, false, 0), "just before the look");
        is(Act.LOOK, p.check(PagePaint.FIRST_MS, false, 0), "the look");
        is(Act.NONE, p.check(PagePaint.FIRST_MS + 500, false, 0), "while the look is awaited");
        is(Act.NONE, p.looked(PagePaint.FIRST_MS + 600, false), "something on it");
        check(p.isPainted(), "a page with something on it counts as painted");
        for (long t = 3_000; t < 60_000; t += 500) is(Act.NONE, p.check(t, false, 0), "left alone at " + t);

        // A white page: put on screen again, loaded again, told about, each once; then nothing more.
        p = new PagePaint(); p.shown(0);
        is(Act.LOOK, p.check(2_500, false, 0), "first look");
        is(Act.REATTACH, p.looked(2_600, true), "white: on screen again");
        is(Act.NONE, p.check(2_600 + PagePaint.AFTER_REATTACH_MS - 1, false, 0), "time after putting it back");
        is(Act.LOOK, p.check(2_600 + PagePaint.AFTER_REATTACH_MS, false, 0), "second look");
        is(Act.RELOAD, p.looked(5_200, true), "still white: loaded again");
        // The reload starts a load: moving, it is left alone however long it takes.
        long t = 5_300;
        for (; t < 40_000; t += 500) is(Act.NONE, p.check(t, true, t - 200), "a moving load at " + t);
        // Loaded, still white.
        is(Act.NONE, p.check(t, false, t - 100), "just loaded");
        is(Act.LOOK, p.check(t + PagePaint.AFTER_RELOAD_MS, false, t - 100), "the look after the reload");
        is(Act.TELL, p.looked(t + PagePaint.AFTER_RELOAD_MS + 50, true), "still white: told");
        check(p.step() == 3, "three steps");
        for (long u = t; u < t + 120_000; u += 1_000) is(Act.NONE, p.check(u, false, 0), "nothing after telling");
        // A paint after all of that: the watch is over.
        p.painted(); check(p.isPainted() && p.step() == 0, "painted at last");

        // White, but the second look finds it drawn (the reattach worked).
        p = new PagePaint(); p.shown(0);
        p.check(2_500, false, 0); is(Act.REATTACH, p.looked(2_500, true), "reattach");
        p.check(5_000, false, 0); is(Act.NONE, p.looked(5_000, false), "back after the reattach");
        is(Act.NONE, p.check(30_000, false, 0), "left alone");

        // A paint event between the steps ends it too.
        p = new PagePaint(); p.shown(0);
        p.check(2_500, false, 0); p.looked(2_500, true);
        p.painted(); is(Act.NONE, p.check(10_000, false, 0), "painted after the reattach");

        // A load that stalls is looked at first, and only a blank one is touched (a page that streams forever stays).
        p = new PagePaint(); p.shown(0);
        is(Act.NONE, p.check(PagePaint.STALL_MS - 1, true, 0), "loading, not yet stalled");
        is(Act.LOOK, p.check(PagePaint.STALL_MS, true, 0), "stalled: look");
        is(Act.NONE, p.looked(PagePaint.STALL_MS, false), "drawn: left loading");
        is(Act.NONE, p.check(200_000, true, 0), "a drawn, streaming page is never reloaded");
        p = new PagePaint(); p.shown(0);
        p.check(PagePaint.STALL_MS, true, 0); is(Act.REATTACH, p.looked(PagePaint.STALL_MS, true), "stalled and white: on screen again first");
        is(Act.NONE, p.check(PagePaint.STALL_MS + PagePaint.STALL_MS - 1, true, 0), "a stalled load waits STALL_MS between steps");
        is(Act.LOOK, p.check(PagePaint.STALL_MS * 2, true, 0), "look again");
        is(Act.RELOAD, p.looked(PagePaint.STALL_MS * 2, true), "then loaded again");

        // Leaving the screen stops the watch; an answer that comes after does nothing; coming back starts anew.
        p = new PagePaint(); p.shown(0);
        is(Act.LOOK, p.check(2_500, false, 0), "look");
        p.hidden();
        is(Act.NONE, p.looked(2_600, true), "a late answer after leaving");
        is(Act.NONE, p.check(9_000, false, 0), "hidden");
        check(!p.onScreen() && p.since(9_000) == 0, "off screen");
        p.shown(10_000); is(Act.LOOK, p.check(12_500, false, 0), "back again: watched anew");
        check(p.since(12_500) == 2_500, "since");
        // A look answered twice counts once.
        is(Act.REATTACH, p.looked(12_600, true), "answer"); is(Act.NONE, p.looked(12_700, true), "the same answer again");
        // A reset while painted brings the watch back only once the page is on screen.
        p = new PagePaint(); p.shown(0); p.painted(); p.reset(); check(!p.isPainted(), "reset");
        is(Act.LOOK, p.check(2_500, false, 0), "reset on screen: looked at");

        // What a picture says.
        check(PagePaint.blank(fill(48 * 48, 0xFFFFFFFF), 48, 48), "all white: blank");
        check(PagePaint.blank(fill(48 * 48, 0xFFFAFBFC), 48, 48), "near white: blank");
        check(PagePaint.blank(fill(48 * 48, PagePaint.DARK_CLEAR), 48, 48), "Gecko's dark clear colour: blank");
        check(!PagePaint.blank(fill(48 * 48, 0xFF000000), 48, 48), "all black (a video before it plays): drawn");
        check(!PagePaint.blank(fill(48 * 48, 0xFF1A73E8), 48, 48), "all one brand colour: drawn");
        int[] text = fill(48 * 48, 0xFFFFFFFF); text[30 * 48 + 20] = 0xFF202124;
        check(!PagePaint.blank(text, 48, 48), "white with one dark pixel of text: drawn");
        int[] faint = fill(48 * 48, 0xFFFFFFFF); faint[10] = 0xFFFAFAFA;
        check(PagePaint.blank(faint, 48, 48), "a hair of difference is still blank");
        int[] big = fill(1080 * 1920, 0xFFFFFFFF); check(PagePaint.blank(big, 1080, 1920), "a full-size white picture");
        big[960 * 1080 + 540] = 0xFF000000; big[0] = 0xFFFFFFFF;
        // A pixel off the sample grid may be missed; one on it is not.
        int sx = 1080 / 48 * 10, sy = 1920 / 48 * 10; big[sy * 1080 + sx] = 0xFF000000;
        check(!PagePaint.blank(big, 1080, 1920), "drawn where the grid samples");
        check(PagePaint.blank(null, 48, 48) && PagePaint.blank(new int[3], 48, 48) && PagePaint.blank(new int[0], 0, 0), "no picture counts as blank");

        // What the phone log says.
        String reattach = PagePaint.line(Act.REATTACH, "aitimes.com", 2_500);
        check(reattach.contains("aitimes.com") && reattach.contains("2.5초") && reattach.contains("다시 붙임"), reattach);
        check(PagePaint.line(Act.RELOAD, "", 5_000).contains("페이지 · 5.0초") && PagePaint.line(Act.RELOAD, "", 5_000).contains("다시 불러옴"), "reload line");
        check(PagePaint.line(Act.TELL, "x.com", 21_000).contains("다시 불러와도"), "tell line");
        check(PagePaint.line(Act.NONE, "x.com", 1).isEmpty() && PagePaint.line(Act.LOOK, "x.com", 1).isEmpty(), "no line for nothing");
        check(PagePaint.held("x.com", 5_000).contains("AI 작업 중"), "held line");
        check(PagePaint.STUCK.contains("새로고침"), "the status says what to do");
        // 마이튜브 (준, 2026-12-10: "가끔 그런 현상이 있어 로그인도 안되고 재생도 안 되고 흰 화면만 뜨는 경우"): the same watch on its
        // own page, also at each new page (the next video, the sign-in). A new page is watched from its start, but the steps
        // taken stand: a page white even in a new session is put back, opened anew and told about once each, never looped.
        p = new PagePaint(); p.shown(0);
        is(Act.LOOK, p.check(2_500, false, 0), "마이튜브: first look");
        is(Act.REATTACH, p.looked(2_600, true), "white: on screen again");
        is(Act.LOOK, p.check(5_100, false, 0), "second look");
        is(Act.RELOAD, p.looked(5_200, true), "still white: opened anew");
        p.newPage(5_300);                                    // the new session's page begins
        check(p.step() == 2, "the steps stand across a new page: " + p.step());
        is(Act.NONE, p.check(5_300 + PagePaint.STALL_MS - 1, true, 5_300), "its load, moving, is left alone");
        is(Act.NONE, p.check(5_300 + PagePaint.AFTER_RELOAD_MS - 1, false, 5_300), "time after opening anew");
        is(Act.LOOK, p.check(5_300 + PagePaint.AFTER_RELOAD_MS, false, 5_300), "third look");
        is(Act.TELL, p.looked(13_400, true), "white again: told");
        p.newPage(14_000);
        for (long u = 14_000; u < 80_000; u += 500) is(Act.NONE, p.check(u, false, 14_000), "told once, no loop at " + u);
        p.shown(90_000);
        check(p.step() == 0, "back on the screen (마이튜브 opened again): fresh chances");
        // The next video paints: everything starts over; a new page off the screen does nothing.
        p = new PagePaint(); p.shown(0);
        is(Act.LOOK, p.check(2_500, false, 0), "look");
        is(Act.REATTACH, p.looked(2_600, true), "white once");
        p.painted();
        check(p.step() == 0 && p.isPainted(), "painted: the steps start over");
        p.newPage(10_000);
        check(!p.isPainted(), "a new page is not painted until it says so");
        is(Act.NONE, p.check(10_000 + PagePaint.FIRST_MS - 1, false, 10_000), "the new page's time");
        is(Act.LOOK, p.check(10_000 + PagePaint.FIRST_MS, false, 10_000), "the new page looked at");
        is(Act.NONE, p.looked(12_600, false), "a black video page is drawn");
        p = new PagePaint(); p.newPage(5_000);
        check(!p.onScreen(), "a new page off the screen stays off it");
        for (long u = 5_000; u < 40_000; u += 500) is(Act.NONE, p.check(u, false, 5_000), "off the screen at " + u);
        // Its own words in the phone log and on its screen.
        check(PagePaint.tubeLine(Act.REATTACH, "m.youtube.com", 2_600).equals("마이튜브 · m.youtube.com · 화면에 나온 뒤 2.6초 동안 한 색 화면이라 화면에 다시 붙임"), PagePaint.tubeLine(Act.REATTACH, "m.youtube.com", 2_600));
        check(PagePaint.tubeLine(Act.RELOAD, "accounts.google.com", 5_200).equals("마이튜브 · accounts.google.com · 5.2초 동안 그려지지 않아 페이지를 새로 열어 그 자리부터"), PagePaint.tubeLine(Act.RELOAD, "accounts.google.com", 5_200));
        check(PagePaint.tubeLine(Act.TELL, null, 13_400).startsWith("마이튜브 · 페이지 · 새로 열어도 13.4초"), PagePaint.tubeLine(Act.TELL, null, 13_400));
        check(PagePaint.tubeLine(Act.NONE, "x", 0).isEmpty() && PagePaint.TUBE_STUCK.contains("다시 열어"), "nothing for NONE, and what to do when stuck");
        check(PagePaint.line(Act.REATTACH, "aitimes.com", 2_500).startsWith("AI 브라우저 · "), "the AI browser's own words stay");
        System.out.println("PagePaintRegression OK · " + checks + " checks");
    }
    private static int[] fill(int n, int colour) { int[] a = new int[n]; java.util.Arrays.fill(a, colour); return a; }
}
