package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

/**
 * 들퍼레 자판 터치 기록(준: "자판 로그도 없어 어느구역이 터치됐는지 뭘로 출력이 됐는지 동시에 두구역이 터치됐는지"): 준이 켰을 때만,
 * 손가락마다 닿은 자리(어느 키의 어느 쪽, 키 밖이면 얼마나), 손버릇·경계 고침으로 바뀐 키, 동시에 떠 있던 손가락, 뗀 자리와 미끄러짐,
 * 그리고 무엇이 들어갔는지(조합 중 글자·확정된 글자)를 한 줄씩 남긴다. 쓴 글이 들어 있어서 파일에도 폰 기록에도 쓰지 않고 이 프로세스의
 * 메모리에만 최근 {@link #MAX}줄, 비밀번호 칸은 남기지 않는다. 안드로이드와 무관한 순수 자바(tools/KeyboardRegression.java).
 */
public final class KeyTrace {
    public static final int MAX = 600;
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private long last;

    public synchronized void add(long nowMs, String line) {
        String gap = last == 0 || nowMs - last > 60_000 ? clock(nowMs) : "+" + (nowMs - last) + "ms";
        if (last != 0 && nowMs - last > 3_000) lines.addLast("");
        last = nowMs;
        lines.addLast(gap + " " + line);
        while (lines.size() > MAX) lines.removeFirst();
    }
    public synchronized int size() { int n = 0; for (String l : lines) if (!l.isEmpty()) n++; return n; }
    public synchronized String text() { return String.join("\n", lines); }
    public synchronized void clear() { lines.clear(); last = 0; }

    private static String clock(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(ms);
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND), c.get(java.util.Calendar.MILLISECOND));
    }

    /** 손가락이 닿음: 닿은 키(raw)와 그 안의 자리, 손버릇으로 옮긴 키, 경계 고침, 그때 떠 있던 다른 손가락. */
    public static String down(int finger, int others, float x, float y, KeyLayout.Key raw, KeyLayout.Key shifted, KeyLayout.Key got, boolean boundary, List<KeyLayout.Key> keys) {
        return down(finger, others, x, y, raw, shifted, got, boundary, false, keys);
    }
    public static String down(int finger, int others, float x, float y, KeyLayout.Key raw, KeyLayout.Key shifted, KeyLayout.Key got, boolean boundary, boolean dead, List<KeyLayout.Key> keys) {
        StringBuilder b = new StringBuilder("↓").append(finger);
        if (others > 0) b.append(" [동시 ").append(others + 1).append("손가락]");
        if (raw == null) return b.append(" 키 없음 (").append(Math.round(x)).append(",").append(Math.round(y)).append(")").toString();
        b.append(" 닿은 키 ").append(name(raw)).append(" ").append(where(raw, x, y, keys));
        if (shifted != null && shifted != raw) b.append(" → 손버릇 ").append(name(shifted));
        if (boundary && got != null) b.append(" → 경계 고침 ").append(name(got));
        if (got == null) b.append(dead ? " → 키 사이 경계라 무시" : " → 아무것도 안 누름");
        return b.toString();
    }

    /** 손가락을 뗌(또는 다른 손가락이 내려와 먼저 넣음): 넣은 키, 누른 자리에서 미끄러진 거리. */
    public static String up(int finger, KeyLayout.Key key, float dx, float dy, boolean early, List<KeyLayout.Key> keys) {
        float u = KeyTouch.unitWidth(keys);
        StringBuilder b = new StringBuilder("↑").append(finger).append(early ? " (다음 손가락이 먼저 내려와 넣음)" : "").append(" ").append(key == null ? "없음" : name(key));
        float slide = (float) Math.hypot(dx, dy) / u;
        if (slide >= 0.1f) b.append(String.format(Locale.ROOT, " · 미끄러짐 키 %.1f개", slide));
        return b.toString();
    }

    /** 무엇이 들어갔는지: 확정된 글자와 조합 중 글자. */
    public static String output(String committed, String composing) {
        StringBuilder b = new StringBuilder("  = ");
        if (committed != null && !committed.isEmpty()) b.append("확정 '").append(committed).append("' ");
        b.append("조합 '").append(composing == null ? "" : composing).append("'");
        return b.toString();
    }

    /** 키 이름(기능 키는 이름으로). */
    public static String name(KeyLayout.Key k) {
        return switch (k.code) {
            case KeyLayout.SPACE -> "[띄어쓰기]"; case KeyLayout.DEL -> "[지우기]"; case KeyLayout.ENTER -> "[엔터]";
            case KeyLayout.SHIFT -> "[쉬프트]"; case KeyLayout.LANG -> "[한/영]"; case KeyLayout.SYM -> "[기호]";
            case KeyLayout.BACK -> "[글자로]"; case KeyLayout.PAGE -> "[기호2]";
            default -> k.code;
        };
    }

    /** 키 안의 자리: 위·아래·왼·오른쪽(가운데에서 키 폭·높이의 몇 %), 키 칸 밖이면 '밖'. */
    static String where(KeyLayout.Key k, float x, float y, List<KeyLayout.Key> keys) {
        float u = KeyTouch.unitWidth(keys), h = k.bottom - k.top;
        int ox = Math.round((x - k.centerX()) / u * 100), oy = Math.round((y - k.centerY()) / h * 100);
        boolean out = x < k.left || x > k.right || y < k.top || y > k.bottom;
        String side = (Math.abs(oy) < 20 ? "" : oy > 0 ? "아래" : "위") + (Math.abs(ox) < 20 ? "" : ox > 0 ? "오른쪽" : "왼쪽");
        return "(" + (out ? "칸 밖 " : "") + (side.isEmpty() ? "가운데" : side) + " " + sign(ox) + "%," + sign(oy) + "%)";
    }
    private static String sign(int v) { return v > 0 ? "+" + v : String.valueOf(v); }
}
