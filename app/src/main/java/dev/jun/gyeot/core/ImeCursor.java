package dev.jun.gyeot.core;

import java.util.ArrayDeque;

/**
 * 들퍼레 자판이 커서를 어디로 보냈는지 기억해서, 입력창이 늦게 보낸 커서 알림을 "사용자가 커서를 옮김"으로 읽지 않게 한다
 * (준, 2026-12-11: "받침이 안 쳐져 · 주소창 등에서 한국어가 한ㄱㅜㄱ어가 돼버려"). '한'을 확정하고 'ㄱ'을 조합으로 넣으면
 * 입력창(주소창·웹뷰는 특히)이 그 사이의 알림(조합 없음, 커서는 '한' 뒤)을 뒤늦게 보내는데, 전에는 조합 중에 조합 자리 밖의 알림이
 * 오면 조합을 끝내서 다음 모음이 혼자 남았다(ㄱ + ㅜ → ㄱㅜ). 단, 조합 범위가 남아 있는데 커서가 그 끝을 벗어났다면
 * 방금 지나온 자리라도 실제 이동이다. 옛 조합을 그대로 두면 다음 키가 옛 글자를 바꾸면서 커서까지 그곳으로 되돌아간다.
 * 안드로이드와 무관한 순수 자바라 tools/KeyboardRegression.java가 그대로 돌린다.
 */
public final class ImeCursor {
    private static final int KEEP = 48;
    /** 자판이 아는 커서 자리(모르면 -1), 조합이 시작한 자리. */
    private int cursor = -1, composeStart = -1;
    /** 아직 늦은 알림이 올 수 있는 자리. 최신 위치가 확인되면 오래된 자리는 버린다. */
    private final ArrayDeque<Integer> recent = new ArrayDeque<>();

    /** 새 입력창: 처음 커서(선택이 있으면 모름). */
    public void start(int selStart, int selEnd) {
        recent.clear(); composeStart = -1;
        cursor = selStart >= 0 && selStart == selEnd ? selEnd : -1;
        if (cursor >= 0) recent.add(cursor);
    }

    /** 조합 중 자모를 넣었다: committed는 확정한 글, composing은 지금 조합 중인 글. wasComposing은 넣기 전에 조합 중이었는지. */
    public void typed(boolean wasComposing, String committed, String composing) {
        if (!wasComposing || composeStart < 0) composeStart = cursor;
        if (composeStart < 0) return;
        composeStart += committed.length();
        expect(composeStart + composing.length());
    }

    /** 조합 중 지우기 뒤 남은 조합 글. */
    public void composingNow(String composing) { if (composeStart >= 0) expect(composeStart + composing.length()); }

    /** 조합을 끝냈다(커서는 그대로). */
    public void finished() { composeStart = -1; }

    /** 조합 없이 글을 넣었다. */
    public void committed(String text) { if (cursor >= 0) expect(cursor + text.length()); }

    /** 앞 글자 하나를 지우는 키를 보냈다. */
    public void deletedOne() { if (cursor > 0) expect(cursor - 1); else forget(); }

    /** 자판이 커서를 알 수 없게 됐다(엔터, 선택 지우기). */
    public void forget() { cursor = -1; composeStart = -1; recent.clear(); }

    private void expect(int at) {
        if (cursor == at) return; // ㄱ → 가 → 각은 커서가 한 번만 이동한다.
        cursor = at;
        recent.add(at);
        while (recent.size() > KEEP) recent.poll();
    }

    /**
     * 입력창의 커서 알림. 조합 중이면 이 알림이 조합을 끝내야 하는지(사용자가 커서를 옮겼거나 글을 골랐다) 돌려준다.
     * 조합 중이 아니면 언제나 false이고, 자판이 보낸 자리가 아니면 그 자리를 새로 배운다.
     */
    public boolean moved(boolean composing, int newStart, int newEnd, int candStart, int candEnd) {
        if (newStart < 0 || newEnd < 0) return false; // 입력창이 아직 위치를 모른다.
        boolean hasSpan = candStart >= 0 && candEnd > candStart;
        // 선택하거나 살아 있는 조합의 끝에서 벗어나면 과거 기록보다 입력창을 우선한다.
        if (newStart != newEnd || (composing && hasSpan && newEnd != candEnd)) {
            start(newStart, newEnd);
            return composing;
        }
        if (newEnd == cursor) {
            // 최신 알림까지 도착했다. 웹뷰에서 확정 직후의 조합 없는 중간 알림이
            // 뒤늦게 한 번 더 올 수 있어 바로 앞 조합 경계만 한 번 남긴다.
            boolean boundary = composing && composeStart >= 0 && composeStart != cursor
                    && recent.contains(composeStart);
            recent.clear();
            if (boundary) recent.add(composeStart);
            recent.add(cursor);
            return false;
        }
        if (recent.contains(newEnd)) {
            if (!hasSpan) recent.removeFirstOccurrence(newEnd);
            return false;
        }
        if (composing && hasSpan) {
            // 조합 끝이 맞으면 초기 선택 영역 등으로 몰랐던 위치를 다시 배운다.
            start(newStart, newEnd);
            composeStart = candStart;
            return false;
        }
        if (composing && cursor < 0) return false;
        start(newStart, newEnd);
        return composing;
    }
}
