package dev.jun.gyeot.core;

import java.util.ArrayDeque;

/**
 * 들퍼레 자판의 한글 두벌식 조합기 (준, 2026-12-11: "myaide에 자판 만들기", "이 자판 쓰는데 오타가 어마어마"). 호환 자모(ㄱ … ㅣ)를
 * 하나씩 받아 지금 조합 중인 글자와 확정된 글자를 돌려준다. 겹받침(ㄳ ㄵ ㄶ ㄺ …)과 겹모음(ㅘ ㅙ ㅚ ㅝ ㅞ ㅟ ㅢ)을 만들고, 받침 뒤에
 * 모음이 오면 받침(겹받침이면 뒤쪽)을 다음 글자의 초성으로 넘긴다(갑 + ㅏ → 가바, 값 + ㅏ → 갑사). 지우기는 자모 하나씩이다
 * (값 → 갑 → 가 → ㄱ). 안드로이드와 무관한 순수 자바라 tools/KeyboardRegression.java가 그대로 돌린다.
 */
public final class Hangul {
    /** 초성 19자, 중성 21자, 종성 27자(없음 빼고), 모두 호환 자모로. */
    static final String CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    static final String JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    static final String JONG = "ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ";
    /** 겹받침: 앞 + 뒤 → 겹. */
    private static final String[][] JONG_PAIRS = {
        {"ㄱ", "ㅅ", "ㄳ"}, {"ㄴ", "ㅈ", "ㄵ"}, {"ㄴ", "ㅎ", "ㄶ"}, {"ㄹ", "ㄱ", "ㄺ"}, {"ㄹ", "ㅁ", "ㄻ"}, {"ㄹ", "ㅂ", "ㄼ"},
        {"ㄹ", "ㅅ", "ㄽ"}, {"ㄹ", "ㅌ", "ㄾ"}, {"ㄹ", "ㅍ", "ㄿ"}, {"ㄹ", "ㅎ", "ㅀ"}, {"ㅂ", "ㅅ", "ㅄ"}};
    /** 겹모음: 앞 + 뒤 → 겹. */
    private static final String[][] JUNG_PAIRS = {
        {"ㅗ", "ㅏ", "ㅘ"}, {"ㅗ", "ㅐ", "ㅙ"}, {"ㅗ", "ㅣ", "ㅚ"}, {"ㅜ", "ㅓ", "ㅝ"}, {"ㅜ", "ㅔ", "ㅞ"}, {"ㅜ", "ㅣ", "ㅟ"}, {"ㅡ", "ㅣ", "ㅢ"}};

    /** 조합 중인 글자: 초성·중성·종성(각각 호환 자모, 없으면 0). */
    private char cho, jung, jong;
    /** 이 글자를 만든 자모 하나하나 전의 모습(지우기는 하나씩 되돌린다). */
    private final ArrayDeque<char[]> undo = new ArrayDeque<>();
    /** 받은 자모로 확정된 글자들(가져가면 비운다: takeCommitted). */
    private final StringBuilder committed = new StringBuilder();

    public static boolean isConsonant(char c) { return CHO.indexOf(c) >= 0 || JONG.indexOf(c) >= 0; }
    public static boolean isVowel(char c) { return JUNG.indexOf(c) >= 0; }
    public static boolean isJamo(char c) { return isConsonant(c) || isVowel(c); }

    /** 자모 하나를 넣는다. 자모가 아니면 조합을 끝내고 그 글자를 그대로 확정한다. */
    public void type(char c) {
        if (!isJamo(c)) { finish(); committed.append(c); return; }
        if (isVowel(c)) vowel(c); else consonant(c);
    }

    private void consonant(char c) {
        boolean asCho = CHO.indexOf(c) >= 0;
        if (cho == 0 && jung == 0) { if (asCho) start(c, (char) 0, (char) 0); else { committed.append(c); } return; }
        if (jung == 0) { flush(); type(c); return; }                    // 자음만 있음: ㄱ + ㄴ → ㄱㄴ
        if (cho == 0) { flush(); type(c); return; }                     // 모음만 있음: ㅏ + ㄱ → ㅏㄱ
        if (jong == 0) {
            if (JONG.indexOf(c) >= 0) { push(); jong = c; return; }    // 가 + ㄱ → 각 (ㄸ ㅃ ㅉ은 받침이 안 됨)
            flush(); type(c); return;
        }
        String pair = pair(JONG_PAIRS, jong, c);
        if (pair != null) { push(); jong = pair.charAt(0); return; }      // 갑 + ㅅ → 값
        flush(); type(c);
    }

    private void vowel(char c) {
        if (cho == 0 && jung == 0) { start((char) 0, c, (char) 0); return; }
        if (jung == 0) { push(); jung = c; return; }                    // ㄱ + ㅏ → 가
        if (jong == 0) {
            String pair = pair(JUNG_PAIRS, jung, c);
            if (pair != null) { push(); jung = pair.charAt(0); return; }  // 고 + ㅏ → 과
            flush(); start((char) 0, c, (char) 0); return;
        }
        // 받침 뒤 모음: 받침(겹받침이면 뒤쪽)이 다음 글자의 초성으로 간다.
        char keep = 0, move = jong;
        for (String[] p : JONG_PAIRS) if (p[2].charAt(0) == jong) { keep = p[0].charAt(0); move = p[1].charAt(0); }
        if (CHO.indexOf(move) < 0) { flush(); start((char) 0, c, (char) 0); return; }
        jong = keep; flush();
        start(move, (char) 0, (char) 0); push(); jung = c;
    }

    private void start(char cho, char jung, char jong) { undo.clear(); this.cho = cho; this.jung = jung; this.jong = jong; undo.push(new char[]{0, 0, 0}); }
    private void push() { undo.push(new char[]{cho, jung, jong}); }
    private static String pair(String[][] pairs, char a, char b) {
        for (String[] p : pairs) if (p[0].charAt(0) == a && p[1].charAt(0) == b) return p[2];
        return null;
    }

    /** 조합 중인 글자를 확정 글자로 넘긴다. */
    private void flush() { String now = composing(); committed.append(now); cho = jung = jong = 0; undo.clear(); }

    /** 조합을 끝낸다(띄어쓰기·기호·커서 이동 앞). 끝낸 글자는 takeCommitted로 나온다. */
    public void finish() { flush(); }

    /** 자모 하나를 지운다. 조합 중인 글자가 없어서 지울 게 없으면 false(앞 글자는 입력창이 지운다). */
    public boolean backspace() {
        if (cho == 0 && jung == 0) return false;
        char[] before = undo.isEmpty() ? new char[]{0, 0, 0} : undo.pop();
        cho = before[0]; jung = before[1]; jong = before[2];
        return true;
    }

    /** 처음부터(입력창이 바뀌었거나 사용자가 커서를 옮겼을 때). 조합 중이던 글자는 버린다: 입력창에 이미 있다. */
    public void reset() { cho = jung = jong = 0; undo.clear(); committed.setLength(0); }

    public boolean isComposing() { return cho != 0 || jung != 0; }

    /** 지금 조합 중인 글자(없으면 빈 글). */
    public String composing() {
        if (cho != 0 && jung != 0) {
            int l = CHO.indexOf(cho), v = JUNG.indexOf(jung), t = jong == 0 ? 0 : JONG.indexOf(jong) + 1;
            return String.valueOf((char) (0xAC00 + (l * 21 + v) * 28 + t));
        }
        if (cho != 0) return String.valueOf(cho);
        if (jung != 0) return String.valueOf(jung);
        return "";
    }

    /** 확정된 글자를 가져가고 비운다. */
    public String takeCommitted() { String s = committed.toString(); committed.setLength(0); return s; }

    /** 다음에 무엇이 올지: 초성만 있는 글자(ㄱ) 다음은 모음. KeyTouch가 자음·모음 경계에 닿은 손가락을 고르는 데 쓴다. */
    public Expect expects() { return cho != 0 && jung == 0 ? Expect.VOWEL : Expect.EITHER; }

    public enum Expect { VOWEL, EITHER }

    /** 시험용: 자모를 차례로 넣고 확정 + 조합 중 글자를 돌려준다. */
    public static String typeAll(String jamo) {
        Hangul h = new Hangul(); StringBuilder out = new StringBuilder();
        for (char c : jamo.toCharArray()) {
            if (c == '⌫') { if (!h.backspace()) { out.append(h.takeCommitted()); if (out.length() > 0) out.setLength(out.length() - 1); } continue; }
            h.type(c); out.append(h.takeCommitted());
        }
        return out + h.composing();
    }
}
