package dev.jun.gyeot.core;

/**
 * Whether the AI browser's page came back on screen after the browser came back to the front, and what to do when it did not
 * (준: "다른데 나갔다 오거나 들퍼레 업데이트 하고 들어오면 자꾸 로드가 고장나", "크롬처럼 바로바로 안 뜨고": a page left white, the address bar
 * and tabs drawn, until the user reloaded it). Gecko tells when the painted page stops being shown (onPaintStatusReset) and when
 * it shows content again (onFirstContentfulPaint); the browser also looks at the page itself (GeckoView.capturePixels): a page
 * that is one colour from edge to edge has nothing drawn on it. In order, a page not drawn in time is put on the screen again
 * (its display let go and taken again), then loaded again, then the user is told, each step once and each written to the
 * phone log with what was seen. A page that is still loading is given time: only one whose loading has not moved for STALL_MS
 * is looked at, and only a blank one is touched. One watch per tab, on the main thread; pure, so tools/PagePaintRegression drives it with a clock.
 */
public final class PagePaint {
    /** What the browser does now. */
    public enum Act { NONE, LOOK, REATTACH, RELOAD, TELL }
    /** From coming on screen to the first look, and between the steps after it. */
    public static final long FIRST_MS = 2_500, AFTER_REATTACH_MS = 2_500, AFTER_RELOAD_MS = 8_000;
    /** A load whose progress has not moved this long has stalled. */
    public static final long STALL_MS = 15_000;

    /** Gecko has shown content since the last reset (or since the page was put on screen). */
    private boolean painted;
    /** When the page was last put on screen; -1 while it is not on screen. */
    private long shownAt = -1;
    /** The step taken: 0 none, 1 put on screen again, 2 loaded again, 3 told. */
    private int step;
    /** When the last step was taken, or the page was put on screen. */
    private long stepAt;
    /** A look was asked for and its answer is awaited. */
    private boolean looking;

    /** Gecko showed content (onFirstContentfulPaint): nothing to do until it stops. */
    public void painted() { painted = true; step = 0; looking = false; }
    /** Gecko stopped showing the painted content (onPaintStatusReset: the screen let go of it, or a new page began). */
    public void reset() { painted = false; }
    /**
     * The page was put on the screen (the browser came to the front, or this tab was chosen). What was painted before counts
     * no more: a page whose content process Android closed while the browser was away showed white though its last paint was
     * fine. A fresh paint, or one look at the page, says it is there.
     */
    public void shown(long now) { shownAt = now; stepAt = now; step = 0; looking = false; painted = false; }
    /**
     * A new page began while this one is on screen (마이튜브's next video, its sign-in): watched again from now, but the steps
     * already taken stand, so a page that stays white even in a new session is told about once and not opened again and again.
     * Off the screen, nothing.
     */
    public void newPage(long now) { if (shownAt < 0) return; stepAt = now; painted = false; looking = false; }
    /** The page left the screen. */
    public void hidden() { shownAt = -1; looking = false; }
    public boolean onScreen() { return shownAt >= 0; }
    public boolean isPainted() { return painted; }
    /** How long the page has been on screen; 0 while it is not. */
    public long since(long now) { return shownAt < 0 ? 0 : now - shownAt; }
    public int step() { return step; }

    /**
     * What to do now. loading: the page is loading; movedAt: when its loading last moved (a progress change, a page start).
     * LOOK asks for a picture of the page, answered with looked().
     */
    public Act check(long now, boolean loading, long movedAt) {
        if (shownAt < 0 || painted || looking || step >= 3) return Act.NONE;
        // A load that moves is left alone, however long it takes; one that has not moved for STALL_MS is looked at like a
        // loaded page (a page that streams forever, drawn, is never loaded again).
        long wait = loading ? STALL_MS : step == 0 ? FIRST_MS : step == 1 ? AFTER_REATTACH_MS : AFTER_RELOAD_MS;
        if (now - Math.max(stepAt, movedAt) < wait) return Act.NONE;
        looking = true; return Act.LOOK;
    }
    /**
     * The picture asked for by LOOK: blank (one colour from edge to edge, or no picture could be taken). A page with something
     * on it counts as painted; a blank one takes the next step.
     */
    public Act looked(long now, boolean blank) {
        if (!looking) return Act.NONE;
        looking = false;
        if (shownAt < 0) return Act.NONE;
        if (!blank) { painted(); return Act.NONE; }
        step++; stepAt = now;
        return step == 1 ? Act.REATTACH : step == 2 ? Act.RELOAD : Act.TELL;
    }

    /** GeckoView's clear colour for a page in the dark theme (GeckoView.DEFAULT_DARK_COLOR); white otherwise. */
    public static final int DARK_CLEAR = 0xFF2A2A2E;
    /**
     * Whether a picture of the page has nothing drawn on it: every sampled pixel the same colour, give or take a little, and
     * that colour the one Gecko clears an undrawn page to (white, or its dark grey). A page that is all black (a video before it
     * plays) or all one brand colour is drawn and stays. pixels: ARGB, width × height, sampled on a grid of about 48 × 48.
     */
    public static boolean blank(int[] pixels, int width, int height) {
        if (pixels == null || width <= 0 || height <= 0 || pixels.length < width * height) return true;
        int first = pixels[0], stepX = Math.max(1, width / 48), stepY = Math.max(1, height / 48);
        if (!clear(first)) return false;
        for (int y = 0; y < height; y += stepY)
            for (int x = 0; x < width; x += stepX) {
                int p = pixels[y * width + x];
                if (Math.abs(((p >> 16) & 0xff) - ((first >> 16) & 0xff)) > 6 || Math.abs(((p >> 8) & 0xff) - ((first >> 8) & 0xff)) > 6
                    || Math.abs((p & 0xff) - (first & 0xff)) > 6) return false;
            }
        return true;
    }
    private static boolean clear(int p) {
        int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
        if (r >= 240 && g >= 240 && b >= 240) return true;
        return Math.abs(r - ((DARK_CLEAR >> 16) & 0xff)) <= 6 && Math.abs(g - ((DARK_CLEAR >> 8) & 0xff)) <= 6 && Math.abs(b - (DARK_CLEAR & 0xff)) <= 6;
    }

    /** The phone log's line for a step: "AI 브라우저 · aitimes.com · 2.5초 동안 그려지지 않아 화면에 다시 붙임". */
    public static String line(Act act, String host, long since) {
        String where = host == null || host.isBlank() ? "페이지" : host;
        String secs = String.format(java.util.Locale.ROOT, "%.1f", since / 1000.0);
        return switch (act) {
            case REATTACH -> "AI 브라우저 · " + where + " · 화면에 나온 뒤 " + secs + "초 동안 한 색 화면이라 화면에 다시 붙임";
            case RELOAD -> "AI 브라우저 · " + where + " · " + secs + "초 동안 그려지지 않아 다시 불러옴";
            case TELL -> "AI 브라우저 · " + where + " · 다시 불러와도 " + secs + "초 동안 그려지지 않음";
            default -> "";
        };
    }
    /** The phone log's line when the reload was held back: an AI task works in the tab, and a reload would undo its step. */
    public static String held(String host, long since) {
        return "AI 브라우저 · " + (host == null || host.isBlank() ? "페이지" : host) + " · " + String.format(java.util.Locale.ROOT, "%.1f", since / 1000.0)
            + "초 동안 그려지지 않았지만 AI 작업 중인 탭이라 다시 불러오지 않음";
    }
    /** What the browser's status line says when the page could not be brought back. */
    public static final String STUCK = "페이지가 그려지지 않아요 · 새로고침을 눌러 주세요";

    /**
     * 마이튜브's player, the same watch (준, 2026-12-10: "가끔 그런 현상이 있어 로그인도 안되고 재생도 안 되고 흰 화면만 뜨는 경우"): its page
     * is a GeckoSession of its own in the same Gecko, white the same way. Its second step opens a new page at the video or
     * sign-in it was on (a reload in the same session would ask the same content process that may be gone), so its words say so.
     */
    public static String tubeLine(Act act, String host, long since) {
        String where = host == null || host.isBlank() ? "페이지" : host;
        String secs = String.format(java.util.Locale.ROOT, "%.1f", since / 1000.0);
        return switch (act) {
            case REATTACH -> "마이튜브 · " + where + " · 화면에 나온 뒤 " + secs + "초 동안 한 색 화면이라 화면에 다시 붙임";
            case RELOAD -> "마이튜브 · " + where + " · " + secs + "초 동안 그려지지 않아 페이지를 새로 열어 그 자리부터";
            case TELL -> "마이튜브 · " + where + " · 새로 열어도 " + secs + "초 동안 그려지지 않음";
            default -> "";
        };
    }
    /** 마이튜브's status line when its page could not be brought back. */
    public static final String TUBE_STUCK = "화면이 그려지지 않아요 · 마이튜브를 닫았다가 다시 열어 주세요";
}
