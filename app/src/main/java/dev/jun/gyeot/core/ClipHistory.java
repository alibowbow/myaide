package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 들퍼레 자판 클립보드(준, 2026-12-11: "그리고 클립보드가 없어", "기존 삼성키보드에서 쓰던걸 가져와", "그러면 자체적으로 구현해",
 * "클립보드는 텍스트 복사만 적용해야지"): 복사한 글만, 최근 것부터. 같은 글은 맨 위로 올리고, 빈 글·공백뿐인 글·비밀로 표시된 글
 * (안드로이드의 민감한 클립)은 남기지 않는다. Gboard·FlorisBoard처럼 고정(📌)한 글은 지울 때까지 남고 맨 앞에 서며, 고정하지 않은 글은
 * {@link #keepMs}가 지나면 빠지고 {@link #MAX}개까지. {@link #save}·{@link #load}는 한 줄에 한 글(파일은 JunKeyboard가 백업에 안
 * 들어가는 폴더에 둔다; 삼성 키보드의 기록은 삼성의 보호된 곳에 있어 다른 앱이 읽지 못한다). 안드로이드와 무관한 순수 자바
 * (tools/KeyboardRegression.java).
 */
public final class ClipHistory {
    public static final int MAX = 30, PINNED_MAX = 50, LONGEST = 20_000;
    /** 고정하지 않은 글이 남는 시간: 1시간 · 6시간 · 24시간 · 7일 · 0(앱 메모리에만, 파일 없음). */
    public static final long[] KEEPS = {3_600_000L, 6 * 3_600_000L, 24 * 3_600_000L, 7 * 24 * 3_600_000L, 0};
    public static final String[] KEEP_LABELS = {"1시간", "6시간", "24시간", "7일", "저장 안 함"};

    public static final class Clip {
        public final String text; public final long at; public final boolean pinned;
        Clip(String text, long at, boolean pinned) { this.text = text; this.at = at; this.pinned = pinned; }
    }
    private final List<Clip> clips = new ArrayList<>();
    /** 고정하지 않은 글이 남는 시간(ms); 0이면 시간으로 빼지 않는다(앱 메모리에만 둘 때). */
    public volatile long keepMs = KEEPS[0];

    /** 새로 복사한 글(지금 시각으로). 남겼으면 true. */
    public synchronized boolean add(String text, boolean sensitive) { return add(text, sensitive, System.currentTimeMillis()); }
    public synchronized boolean add(String text, boolean sensitive, long now) {
        if (sensitive || text == null || text.isBlank()) return false;
        String clip = text.length() > LONGEST ? text.substring(0, LONGEST) : text;
        // 이미 맨 앞의 글이면 바뀐 게 없다(전에는 true라 판 열기 → 알림 → 다시 읽기가 끝없이 돌아 자판이 죽었다).
        if (!clips.isEmpty() && clips.get(0).text.equals(clip)) return false;
        boolean pinned = false;
        for (int i = clips.size() - 1; i >= 0; i--) if (clips.get(i).text.equals(clip)) { pinned |= clips.get(i).pinned; clips.remove(i); }
        clips.add(0, new Clip(clip, now, pinned));
        trim(now);
        return true;
    }
    /** 남은 글: 고정한 것 먼저, 그다음 최근 것부터. 시간이 지난 글은 여기서 빠진다. */
    public synchronized List<String> all() { return all(System.currentTimeMillis()); }
    public synchronized List<String> all(long now) {
        trim(now);
        List<String> out = new ArrayList<>();
        for (Clip c : clips) if (c.pinned) out.add(c.text);
        for (Clip c : clips) if (!c.pinned) out.add(c.text);
        return out;
    }
    public synchronized boolean pinned(String text) {
        for (Clip c : clips) if (c.text.equals(text)) return c.pinned;
        return false;
    }
    /** 고정하거나 푼다. 바뀌었으면 true(고정은 {@link #PINNED_MAX}개까지). 풀면 지금부터 다시 센다. */
    public synchronized boolean pin(String text, boolean on) { return pin(text, on, System.currentTimeMillis()); }
    public synchronized boolean pin(String text, boolean on, long now) {
        for (int i = 0; i < clips.size(); i++) {
            Clip c = clips.get(i);
            if (!c.text.equals(text) || c.pinned == on) continue;
            if (on && pinnedCount() >= PINNED_MAX) return false;
            clips.set(i, new Clip(c.text, on ? c.at : now, on));
            return true;
        }
        return false;
    }
    private int pinnedCount() { int n = 0; for (Clip c : clips) if (c.pinned) n++; return n; }
    public synchronized void remove(String clip) { clips.removeIf(c -> c.text.equals(clip)); }
    /** 모두 지우기: 고정한 글은 남는다(Gboard처럼). */
    public synchronized void clear() { clips.removeIf(c -> !c.pinned); }
    /** 고정한 글까지 모두. */
    public synchronized void clearAll() { clips.clear(); }

    private void trim(long now) {
        if (keepMs > 0) clips.removeIf(c -> !c.pinned && now - c.at > keepMs);
        int unpinned = 0;
        for (int i = 0; i < clips.size(); i++) if (!clips.get(i).pinned && ++unpinned > MAX) { clips.remove(i); i--; }
    }

    /** 파일에 쓸 글: 첫 줄 "clips 1", 그다음 한 줄에 하나 "p|시각|글" 또는 "-|시각|글"(글의 \ 와 줄바꿈은 \\ · \n · \r). */
    public synchronized String save() {
        StringBuilder out = new StringBuilder("clips 1\n");
        for (Clip c : clips) out.append(c.pinned ? 'p' : '-').append('|').append(c.at).append('|').append(escape(c.text)).append('\n');
        return out.toString();
    }
    /** {@link #save}의 글을 읽어 더한다(이미 있는 글은 그대로). 시간이 지난 글은 빠진다. 모르는 꼴은 버린다. */
    public synchronized void load(String saved, long now) {
        if (saved == null || !saved.startsWith("clips 1\n")) return;
        for (String line : saved.substring(8).split("\n")) {
            int a = line.indexOf('|'), b = a < 0 ? -1 : line.indexOf('|', a + 1);
            if (a != 1 || b < 0 || (line.charAt(0) != 'p' && line.charAt(0) != '-')) continue;
            long at;
            try { at = Long.parseLong(line.substring(a + 1, b)); } catch (NumberFormatException bad) { continue; }
            String text = unescape(line.substring(b + 1));
            if (text.isBlank()) continue;
            boolean known = false;
            for (Clip c : clips) if (c.text.equals(text)) { known = true; break; }
            if (!known) clips.add(new Clip(text.length() > LONGEST ? text.substring(0, LONGEST) : text, at, line.charAt(0) == 'p'));
        }
        clips.sort((x, y) -> Long.compare(y.at, x.at));
        trim(now);
    }
    static String escape(String s) { return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r"); }
    static String unescape(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) { char n = s.charAt(++i); out.append(n == 'n' ? '\n' : n == 'r' ? '\r' : n); }
            else out.append(ch);
        }
        return out.toString();
    }

    /** 카드에 보일 한 줄(줄바꿈·연속 공백을 하나로, 앞뒤 공백 빼고, 길면 …). */
    public static String shown(String clip, int most) {
        String one = clip.replaceAll("\\s+", " ").trim();
        return one.length() > most ? one.substring(0, Math.max(1, most - 1)) + "…" : one;
    }
}
