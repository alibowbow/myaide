package dev.jun.gyeot.core;

import java.util.List;

/**
 * How the words on an app's screen name a button the phone presses by itself (PhoneService.pressWhenShown). Two ways: a long
 * label that says what it does and counts down by itself (네이버 지도's 안내시작: "안내시작 ③", "안내 시작하기") is found by its
 * beginning; a confirm's short answer (종료 · 확인 · 예 · 네 after "안내를 종료할까요?") only as the whole of a button's words: on
 * a map "예상 도착 21:40", "도착 예정", "○○네거리", "네이버 예약" and "경로 확인" all begin with or hold one of those letters, and
 * the lowest of them was pressed instead of the confirm. Plain Java (tools/VoiceControlRegression).
 */
public final class PressLabels {
    private PressLabels() {}

    /** How these words name a start button: 0 they begin with a label ("안내시작", "안내시작 3", "안내 시작하기"), 1 they contain one, -1 not (and never "모의 안내"). */
    public static int begins(String text, List<String> labels) {
        String t = text == null ? "" : text.replaceAll("[\\s\\u00a0]+", "");
        if (t.isEmpty() || t.contains("모의") || t.length() > 40) return -1;
        int how = -1;
        for (String label : labels) {
            String l = label.replaceAll("\\s+", "");
            if (t.startsWith(l)) return 0;
            if (t.contains(l) && t.length() <= l.length() + 12) how = 1;
        }
        return how;
    }
    /** 0 when the whole of these words is one of the labels (spaces apart: "안내 종료" for 안내종료), else -1. */
    public static int whole(String text, List<String> labels) {
        String t = text == null ? "" : text.replaceAll("[\\s\\u00a0]+", "");
        if (t.isEmpty()) return -1;
        for (String label : labels) if (t.equals(label.replaceAll("\\s+", ""))) return 0;
        return -1;
    }
}
