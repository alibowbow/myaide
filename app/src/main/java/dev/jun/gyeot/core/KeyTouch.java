package dev.jun.gyeot.core;

import java.util.List;

/**
 * 들퍼레 자판에서 손가락이 닿은 자리 → 키 (오타를 줄이는 곳). 세 가지를 한다:
 * <ol>
 *   <li>가장 가까운 키: 누르는 칸은 틈 없이 이어져 있고, 칸 밖(나눔의 가운데 틈, 자판 가장자리)도 반 키 폭 안이면 가장 가까운
 *   키가 눌린다. 그보다 멀면 아무것도 누르지 않는다(나눔의 빈 가운데).</li>
 *   <li>두벌식이 기대하는 쪽: 초성만 있는 글자(ㄱ) 다음은 거의 늘 모음이라, 자음과 모음이 맞닿은 경계(ㅅ|ㅛ, ㅎ|ㅗ, ㅍ|ㅠ와 위아래
 *   줄) 가까이의 자음에 닿으면 모음으로 읽는다. 경계에서 키 폭의 {@link #SLOP} 안일 때만이고, 방금 누른 키를 다시 누른 것(ㅎㅎ,
 *   ㅋㅋ)은 바꾸지 않는다. 반대쪽(새 글자는 자음)은 고치지 않는다: ㅠㅠ·ㅜㅜ가 퓨가 된다.</li>
 *   <li>손버릇: 준이 키 가운데보다 늘 아래(또는 옆)를 누르면, 확실히 한 키 안을 누른 손가락들의 평균 어긋남을 쪽(왼손·오른손)마다
 *   천천히 배워 그만큼 옮겨서 읽는다(최대 키 높이의 30%·폭의 25%).</li>
 * </ol>
 * 안드로이드와 무관한 순수 자바(tools/KeyboardRegression.java).
 */
public final class KeyTouch {
    /** 경계에서 키 폭의 이만큼 안에 닿았을 때만 두벌식이 기대하는 쪽으로 고친다. */
    public static final float SLOP = 0.22f;
    /** 칸 밖으로 이만큼(키 폭 비율)까지는 가장 가까운 키로 본다. */
    public static final float REACH = 0.5f;
    /** 손버릇을 배우는 빠르기(새 손가락 하나의 몫). */
    static final float LEARN = 0.04f;

    /** 쪽(0 왼쪽·한 덩어리, 1 오른쪽)마다 배운 어긋남(키 폭·높이 비율). 저장·복원은 자판 서비스가 한다. */
    public final float[] dx = new float[2], dy = new float[2];
    /** 쪽마다 배운 손가락 수(처음 몇십 개는 빨리 배우고 그 뒤로는 {@link #LEARN}만큼). */
    public final int[] seen = new int[2];
    /** 고침이 일어난 횟수(시험·기록용). */
    public int corrected;
    /** 마지막 resolve의 단계(터치 기록용): 닿은 키, 손버릇만큼 옮긴 키, 경계 고침이 있었는지. */
    public KeyLayout.Key lastRaw, lastShifted; public boolean lastBoundary, lastDead;
    /**
     * 키 사이 경계 무시(준, 2026-12-11: "버튼의 가장자리는 터치가 안먹히게 해서 오류율을 줄여줘"): 옆 키와 맞닿은 변에서 키 폭(위아래는
     * 키 높이)의 이만큼 안을 누르면 어느 키인지 모르는 손가락이라 아무것도 넣지 않는다. 0이면 끔. 화면 가장자리 쪽 변은 무시하지 않고,
     * 자음 다음 모음 경계 고침이 먼저다.
     */
    public float dead;

    /** 손가락이 닿은 자리의 키. 아무 키도 가깝지 않으면 null. previous는 방금 누른 키(없으면 null). */
    public KeyLayout.Key resolve(List<KeyLayout.Key> keys, float x, float y, Hangul.Expect expect, KeyLayout.Key previous) {
        lastRaw = lastShifted = null; lastBoundary = lastDead = false;
        if (keys.isEmpty()) return null;
        KeyLayout.Key raw = nearest(keys, x, y);
        lastRaw = raw;
        if (raw == null) return null;
        float w = raw.right - raw.left, h = raw.bottom - raw.top;
        // 손버릇만큼 옮겨서 다시 읽는다.
        float sx = x - dx[raw.side] * unitWidth(keys), sy = y - dy[raw.side] * h;
        KeyLayout.Key best = nearest(keys, sx, sy);
        // 손버릇은 글자 키를 기능 키로 옮기지 않고, 모음이 와야 할 자리(자음 하나 조합 중)에서는 숫자 줄로도 옮기지 않는다
        // (준의 기록 #74: 'ㄹ' 다음 ㅔ 윗부분이 0이 됐다; 띄어쓰기 뒤 '1'을 낮게 누른 #33은 숫자 줄로 가야 했다).
        if (best != null && raw.row != 0 && !raw.function() && (best.function() || (best.row == 0 && expect == Hangul.Expect.VOWEL))) best = raw;
        lastShifted = best;
        if (best == null) return null;
        if (expect == Hangul.Expect.VOWEL && isConsonant(best) && (previous == null || !previous.code.equals(best.code))) {
            {
                KeyLayout.Key other = null; float otherD = Float.MAX_VALUE, slop = SLOP * unitWidth(keys);
                for (KeyLayout.Key k : keys) {
                    if (k == best || !isVowel(k)) continue;
                    float d = distance(k, sx, sy);
                    if (d < otherD) { otherD = d; other = k; }
                }
                if (other != null && otherD <= slop) { corrected++; lastBoundary = true; return other; }
            }
        }
        if (dead > 0 && between(keys, best, sx, sy, dead)) { lastDead = true; return null; }
        return best;
    }

    /** 키 칸 안에서 옆 키와 맞닿은 변의 띠(폭·높이의 band) 안인가. */
    static boolean between(List<KeyLayout.Key> keys, KeyLayout.Key k, float x, float y, float band) {
        if (x < k.left || x > k.right || y < k.top || y > k.bottom) return false;
        float bw = band * unitWidth(keys), bh = band * (k.bottom - k.top), e = 1f;
        for (KeyLayout.Key o : keys) {
            if (o == k) continue;
            boolean rows = o.top < y && y < o.bottom, cols = o.left < x && x < o.right;
            if (rows && Math.abs(o.right - k.left) < e && x - k.left < bw) return true;
            if (rows && Math.abs(o.left - k.right) < e && k.right - x < bw) return true;
            if (cols && Math.abs(o.bottom - k.top) < e && y - k.top < bh) return true;
            if (cols && Math.abs(o.top - k.bottom) < e && k.bottom - y < bh) return true;
        }
        return false;
    }

    /** 확실히 한 키 안(가운데 60%)을 누른 손가락으로 손버릇을 배운다. 지우기 바로 앞의 손가락은 배우지 않는다(자판이 부르지 않음). */
    public void learn(KeyLayout.Key key, float x, float y, List<KeyLayout.Key> keys) {
        if (key == null || key.function()) return;
        float u = unitWidth(keys), h = key.bottom - key.top;
        float ox = (x - key.centerX()) / u, oy = (y - key.centerY()) / h;
        // 이미 배운 어긋남에서 본다: 가운데에서만 보면 키 높이의 30%보다 아래를 늘 누르는 손은 하나도 배우지 못했다.
        int s = key.side;
        if (Math.abs(ox - dx[s]) > 0.45f || Math.abs(oy - dy[s]) > 0.45f || Math.abs(ox) > 0.5f || Math.abs(oy) > 0.55f) return;
        float rate = rate(seen[s]);
        dx[s] = clamp(dx[s] + (ox - dx[s]) * rate, 0.25f);
        dy[s] = clamp(dy[s] + (oy - dy[s]) * rate, 0.3f);
        if (seen[s] < Integer.MAX_VALUE) seen[s]++;
    }

    /** n번째 손가락의 몫: 처음엔 평균(1/(n+8))처럼 빨리, 그 뒤 {@link #LEARN}. */
    public static float rate(int n) { return Math.max(LEARN, 1f / (n + 8)); }

    private static float clamp(float v, float limit) { return Math.max(-limit, Math.min(limit, v)); }

    static boolean isVowel(KeyLayout.Key k) { return k.code.length() == 1 && Hangul.isVowel(k.code.charAt(0)); }
    static boolean isConsonant(KeyLayout.Key k) { return k.code.length() == 1 && Hangul.isConsonant(k.code.charAt(0)); }

    /** 글자 키 하나의 폭(가장 좁은 글자 키). */
    public static float unitWidth(List<KeyLayout.Key> keys) {
        float u = Float.MAX_VALUE;
        for (KeyLayout.Key k : keys) if (k.row == 1) u = Math.min(u, (float) ((k.right - k.left) / k.unitW));
        return u == Float.MAX_VALUE ? 1 : u;
    }

    static KeyLayout.Key nearest(List<KeyLayout.Key> keys, float x, float y) {
        KeyLayout.Key best = null; float bestD = Float.MAX_VALUE;
        for (KeyLayout.Key k : keys) { float d = distance(k, x, y); if (d < bestD) { bestD = d; best = k; } }
        if (best == null) return null;
        return bestD <= REACH * unitWidth(keys) ? best : null;
    }

    /** 칸까지의 거리(칸 안이면 0). */
    static float distance(KeyLayout.Key k, float x, float y) {
        float ddx = x < k.left ? k.left - x : x > k.right ? x - k.right : 0;
        float ddy = y < k.top ? k.top - y : y > k.bottom ? y - k.bottom : 0;
        return (float) Math.hypot(ddx, ddy);
    }
}
