package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 들퍼레 자판 클립보드(준, 2026-12-11: "그리고 클립보드가 없어"): 복사한 글을 최근 것부터 {@link #MAX}개. 같은 글은 맨 위로 올리고,
 * 빈 글·공백뿐인 글·비밀로 표시된 글(안드로이드의 민감한 클립)은 남기지 않는다. 파일에 쓰지 않고 자판 프로세스의 메모리에만 둔다.
 * 안드로이드와 무관한 순수 자바(tools/KeyboardRegression.java).
 */
public final class ClipHistory {
    public static final int MAX = 30, LONGEST = 20_000;
    private final List<String> clips = new ArrayList<>();

    /** 새로 복사한 글. 남겼으면 true. */
    public synchronized boolean add(String text, boolean sensitive) {
        if (sensitive || text == null || text.isBlank()) return false;
        String clip = text.length() > LONGEST ? text.substring(0, LONGEST) : text;
        clips.remove(clip);
        clips.add(0, clip);
        while (clips.size() > MAX) clips.remove(clips.size() - 1);
        return true;
    }
    public synchronized List<String> all() { return new ArrayList<>(clips); }
    public synchronized void remove(String clip) { clips.remove(clip); }
    public synchronized void clear() { clips.clear(); }

    /** 카드에 보일 한 줄(줄바꿈·연속 공백을 하나로, 앞뒤 공백 빼고, 길면 …). */
    public static String shown(String clip, int most) {
        String one = clip.replaceAll("\\s+", " ").trim();
        return one.length() > most ? one.substring(0, Math.max(1, most - 1)) + "…" : one;
    }
}
