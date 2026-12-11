package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 들퍼레 자판 (core/Hangul, KeyLayout, KeyTouch; 준, 2026-12-11: "이 자판 쓰는데 오타가 어마어마"): 두벌식 조합(모든 11,172자를
 * 자판 순서대로 쳐서 그 글자, 받침 넘기기, 겹받침·겹모음, 자모 하나씩 지우기), 배치(폰·펼친 폴드에서 칸이 겹치지 않고, 나눔은
 * 자음이 왼쪽·모음이 오른쪽, 가운데 틈은 아무 키도 아님), 손가락 고르기(키 가운데는 그 키, ㄱ 다음 경계는 모음, 같은 키 되풀이는
 * 그대로, 손버릇 배우기).
 */
public final class KeyboardRegression {
    private static int checks;

    public static void main(String[] args) {
        composing();
        everySyllable();
        layouts();
        touches();
        lateCursor();
        cursorJump();
        trace();
        edges();
        deadBand();
        habitStaysInLetters();
        textFix();
        splitGap();
        clipsAndEmoji();
        freePads();
        System.out.println("Keyboard regression checks passed: " + checks);
    }

    private static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    private static void same(String expected, String actual, String what) { check(expected.equals(actual), what + ": expected " + expected + " but was " + actual); }

    private static void composing() {
        same("가", Hangul.typeAll("ㄱㅏ"), "ㄱㅏ");
        same("한글", Hangul.typeAll("ㅎㅏㄴㄱㅡㄹ"), "한글");
        same("안녕", Hangul.typeAll("ㅇㅏㄴㄴㅕㅇ"), "안녕");
        same("있어", Hangul.typeAll("ㅇㅣㅆㅇㅓ"), "있어: ㅆ 받침");
        same("값", Hangul.typeAll("ㄱㅏㅂㅅ"), "겹받침");
        same("값이", Hangul.typeAll("ㄱㅏㅂㅅㅇㅣ"), "겹받침 뒤 ㅇ");
        same("갑사", Hangul.typeAll("ㄱㅏㅂㅅㅏ"), "겹받침의 뒤쪽이 다음 초성");
        same("가바", Hangul.typeAll("ㄱㅏㅂㅏ"), "받침이 다음 초성");
        same("닭이", Hangul.typeAll("ㄷㅏㄹㄱㅇㅣ"), "닭이");
        same("달가", Hangul.typeAll("ㄷㅏㄹㄱㅏ"), "ㄺ + ㅏ");
        same("와", Hangul.typeAll("ㅇㅗㅏ"), "겹모음 ㅘ");
        same("원", Hangul.typeAll("ㅇㅜㅓㄴ"), "겹모음 ㅝ");
        same("의", Hangul.typeAll("ㅇㅡㅣ"), "겹모음 ㅢ");
        same("왜", Hangul.typeAll("ㅇㅗㅐ"), "겹모음 ㅙ");
        same("깍두기", Hangul.typeAll("ㄲㅏㄱㄷㅜㄱㅣ"), "깍두기");
        same("깍뚜기", Hangul.typeAll("ㄲㅏㄱㄸㅜㄱㅣ"), "ㄸ은 받침이 안 됨");
        same("ㅋㅋㅋ", Hangul.typeAll("ㅋㅋㅋ"), "자음만");
        same("ㅠㅠ", Hangul.typeAll("ㅠㅠ"), "모음만");
        same("ㅘ", Hangul.typeAll("ㅗㅏ"), "모음만 겹모음");
        same("ㅏㄱ", Hangul.typeAll("ㅏㄱ"), "모음 뒤 자음");
        same("가.ㄴ", Hangul.typeAll("ㄱㅏ.ㄴ"), "기호는 조합을 끝냄");
        same("갑", Hangul.typeAll("ㄱㅏㅂㅅ⌫"), "지우기: 겹받침 → 받침");
        same("가", Hangul.typeAll("ㄱㅏㅂㅅ⌫⌫"), "지우기 두 번");
        same("ㄱ", Hangul.typeAll("ㄱㅏ⌫"), "지우기: 가 → ㄱ");
        same("", Hangul.typeAll("ㄱㅏ⌫⌫"), "지우기: 다 지움");
        same("고", Hangul.typeAll("ㄱㅗㅏ⌫"), "지우기: 과 → 고");
        same("가ㄴ", Hangul.typeAll("ㄱㅏㄴㅏ⌫"), "지우기: 가나 → 가ㄴ");
        same("", Hangul.typeAll("ㄱㅏ⌫⌫⌫"), "지울 게 없으면 앞 글자(입력창)");
        Hangul h = new Hangul();
        check(h.expects() == Hangul.Expect.EITHER, "빈 상태는 고치지 않음");
        h.type('ㄱ'); check(h.expects() == Hangul.Expect.VOWEL, "ㄱ 다음은 모음");
        h.type('ㅏ'); check(h.expects() == Hangul.Expect.EITHER, "가 다음은 아무거나");
        h.type('ㄴ'); check(h.expects() == Hangul.Expect.EITHER, "간 다음은 아무거나");
        h.finish(); same("간", h.takeCommitted(), "끝내기"); check(!h.isComposing(), "끝낸 뒤 비어 있음");
    }

    /** 모든 한글 음절을 두벌식 자판 순서(겹모음·겹받침은 두 키)로 치면 그 글자, 뒤에 'ㅇㅏ'를 치면 그 글자 + 아. */
    private static void everySyllable() {
        String[] jungKeys = {"ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅗㅏ", "ㅗㅐ", "ㅗㅣ", "ㅛ", "ㅜ", "ㅜㅓ", "ㅜㅔ", "ㅜㅣ", "ㅠ", "ㅡ", "ㅡㅣ", "ㅣ"};
        String[] jongKeys = {"", "ㄱ", "ㄲ", "ㄱㅅ", "ㄴ", "ㄴㅈ", "ㄴㅎ", "ㄷ", "ㄹ", "ㄹㄱ", "ㄹㅁ", "ㄹㅂ", "ㄹㅅ", "ㄹㅌ", "ㄹㅍ", "ㄹㅎ", "ㅁ", "ㅂ", "ㅂㅅ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"};
        int n = 0;
        for (int l = 0; l < 19; l++) for (int v = 0; v < 21; v++) for (int t = 0; t < 28; t++) {
            String syllable = String.valueOf((char) (0xAC00 + (l * 21 + v) * 28 + t));
            String keys = Hangul.CHO.charAt(l) + jungKeys[v] + jongKeys[t];
            same(syllable, Hangul.typeAll(keys), "음절 " + keys);
            same(syllable + "아", Hangul.typeAll(keys + "ㅇㅏ"), "음절 + 아 " + keys);
            n++;
        }
        check(n == 11172, "11,172자");
    }

    static final float PHONE_W = 412 * 2.625f, FOLD_W = 884 * 2.625f, D = 2.625f;

    private static List<KeyLayout.Key> placed(KeyLayout.Sheet sheet, KeyLayout.Mode mode, float width, float scale) {
        List<KeyLayout.Key> keys = KeyLayout.keys(sheet, mode == KeyLayout.Mode.SPLIT);
        KeyLayout.place(keys, mode, width, 40 * D, D, scale);
        return keys;
    }

    private static void layouts() {
        check(KeyLayout.padLeft(KeyLayout.Mode.SPLIT, D) > KeyLayout.padRight(KeyLayout.Mode.SPLIT, D) && KeyLayout.padRight(KeyLayout.Mode.SPLIT, D) >= 12 * D, "나눔 가장자리 여백, 왼쪽이 더 넓게");
        {
            java.util.List<KeyLayout.Key> fold = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true);
            KeyLayout.place(fold, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1);
            float minL = Float.MAX_VALUE, maxR = 0;
            for (KeyLayout.Key k : fold) { minL = Math.min(minL, k.drawLeft); maxR = Math.max(maxR, k.drawRight); }
            check(minL >= 24 * D - 0.5f && FOLD_W - maxR >= 16 * D - 0.5f, "펼친 폴드 나눔: 맨 끝 키가 가장자리에서 떨어짐 " + minL / D + " · " + (FOLD_W - maxR) / D);
        }
        check(!KeyLayout.splitFits(PHONE_W, D, 1), "폰 화면에는 나눔이 안 들어감");
        check(KeyLayout.splitFits(FOLD_W, D, 1), "펼친 폴드에는 나눔");
        check(KeyLayout.splitFits(FOLD_W, D, 1.1f), "펼친 폴드에는 크게도 나눔");
        for (KeyLayout.Sheet sheet : KeyLayout.Sheet.values()) for (KeyLayout.Mode mode : KeyLayout.Mode.values()) for (float width : new float[]{PHONE_W, FOLD_W}) {
            if (mode == KeyLayout.Mode.SPLIT && !KeyLayout.splitFits(width, D, 1)) continue;
            List<KeyLayout.Key> keys = placed(sheet, mode, width, 1);
            String where = sheet + " " + mode + " " + (int) width;
            check(keys.size() >= 37, where + ": 키 수 " + keys.size());
            for (KeyLayout.Key a : keys) {
                check(a.left >= 0 && a.right <= width + 0.5f, where + ": 화면 안 " + a);
                check(a.right - a.left >= 30 * D, where + ": 너무 좁은 키 " + a);
                check(a.drawLeft >= a.left - 0.5f && a.drawRight <= a.right + 0.5f, where + ": 보이는 키는 누르는 칸 안 " + a);
                float unitPx = mode == KeyLayout.Mode.WIDE ? (width - KeyLayout.padLeft(mode, D) - KeyLayout.padRight(mode, D)) / 10f : KeyLayout.unit(mode, width, D, 1);
                check(Math.abs((a.drawRight - a.drawLeft) - (float) a.unitW * unitPx) < 1, where + ": 보이는 키 폭은 단위 그대로 " + a);
                for (KeyLayout.Key b : keys) if (a != b) {
                    boolean overlap = a.left < b.right - 0.5f && b.left < a.right - 0.5f && a.top < b.bottom - 0.5f && b.top < a.bottom - 0.5f;
                    check(!overlap, where + ": 겹침 " + a + " " + b);
                }
            }
            if (mode == KeyLayout.Mode.SPLIT) {
                float leftEnd = 0, rightStart = Float.MAX_VALUE, u = KeyLayout.unit(mode, width, D, 1);
                for (KeyLayout.Key k : keys) if (k.side == 0) leftEnd = Math.max(leftEnd, k.right); else rightStart = Math.min(rightStart, k.left);
                check(rightStart - leftEnd >= u * 0.9f, where + ": 나눔의 가운데 틈 " + (rightStart - leftEnd));
                check(u >= 44 * D * 0.99f && u <= 60 * D * 1.01f, where + ": 엄지에 맞는 키 폭 " + u / D + "dp");
                if (sheet == KeyLayout.Sheet.HANGUL || sheet == KeyLayout.Sheet.HANGUL_SHIFT)
                    for (KeyLayout.Key k : keys) {
                        if (KeyTouch.isConsonant(k)) check(k.side == 0, where + ": 자음은 왼손 " + k);
                        if (KeyTouch.isVowel(k)) check(k.side == 1, where + ": 모음은 오른손 " + k);
                    }
                int spaces = 0, deletes = 0;
                for (KeyLayout.Key k : keys) { if (k.code.equals(KeyLayout.SPACE)) spaces++; if (k.code.equals(KeyLayout.DEL)) deletes++; }
                check(spaces == 2 && deletes == 1, where + ": 띄어쓰기는 양손, 지우기는 오른손");
            }
            if (mode == KeyLayout.Mode.CENTER) check(KeyLayout.unit(mode, width, D, 1) <= 44 * D + 0.5f, where + ": 가운데는 좁게");
        }
        // 펼친 폴드의 넓게는 삼성 자판처럼 키가 넓고(오타의 원인), 나눔은 키가 그보다 좁고 엄지 밑에 모인다.
        float wide = KeyLayout.unit(KeyLayout.Mode.WIDE, FOLD_W, D, 1), split = KeyLayout.unit(KeyLayout.Mode.SPLIT, FOLD_W, D, 1);
        check(split < wide * 0.75f, "나눔의 키는 넓게보다 좁다: " + split / D + " < " + wide / D);
    }

    private static KeyLayout.Key key(List<KeyLayout.Key> keys, String code) {
        for (KeyLayout.Key k : keys) if (k.code.equals(code)) return k;
        throw new AssertionError("no key " + code);
    }

    private static void touches() {
        for (KeyLayout.Sheet sheet : KeyLayout.Sheet.values()) for (KeyLayout.Mode mode : KeyLayout.Mode.values()) for (float width : new float[]{PHONE_W, FOLD_W}) {
            if (mode == KeyLayout.Mode.SPLIT && !KeyLayout.splitFits(width, D, 1)) continue;
            List<KeyLayout.Key> keys = placed(sheet, mode, width, 1);
            KeyTouch touch = new KeyTouch();
            for (KeyLayout.Key k : keys) {
                check(touch.resolve(keys, k.centerX(), k.centerY(), Hangul.Expect.EITHER, null) == k, sheet + " " + mode + ": 가운데를 누르면 그 키 " + k);
                check(touch.resolve(keys, k.centerX(), k.centerY(), Hangul.Expect.VOWEL, null) == k, sheet + " " + mode + ": 가운데는 고치지 않음 " + k);
            }
        }
        List<KeyLayout.Key> split = placed(KeyLayout.Sheet.HANGUL, KeyLayout.Mode.SPLIT, FOLD_W, 1);
        KeyTouch touch = new KeyTouch();
        float y = key(split, "ㅅ").centerY();
        check(touch.resolve(split, FOLD_W / 2, y, Hangul.Expect.EITHER, null) == null, "나눔의 가운데 틈은 아무 키도 아님");
        KeyLayout.Key gLeft = key(split, "ㅂ");
        check(touch.resolve(split, 1, gLeft.centerY(), Hangul.Expect.EITHER, null) == gLeft, "화면 왼쪽 끝은 ㅂ");

        List<KeyLayout.Key> wide = placed(KeyLayout.Sheet.HANGUL, KeyLayout.Mode.WIDE, PHONE_W, 1);
        KeyLayout.Key s = key(wide, "ㅅ"), yo = key(wide, "ㅛ"), h = key(wide, "ㅎ"), o = key(wide, "ㅗ"), m = key(wide, "ㅁ"), i = key(wide, "ㅣ");
        float w = s.right - s.left, nearBorder = s.right - 0.1f * w, inside = s.right - 0.4f * w;
        check(touch.resolve(wide, nearBorder, s.centerY(), Hangul.Expect.VOWEL, null) == yo, "ㄱ 다음 ㅅ|ㅛ 경계는 ㅛ");
        check(touch.resolve(wide, nearBorder, s.centerY(), Hangul.Expect.EITHER, null) == s, "기대가 없으면 고치지 않음");
        check(touch.resolve(wide, nearBorder, s.centerY(), Hangul.Expect.VOWEL, s) == s, "같은 키 되풀이(ㅅㅅ)는 그대로");
        check(touch.resolve(wide, inside, s.centerY(), Hangul.Expect.VOWEL, null) == s, "경계에서 먼 ㅅ은 ㅅ");
        check(touch.resolve(wide, h.right - 0.1f * w, h.centerY(), Hangul.Expect.VOWEL, null) == o, "ㄱ 다음 ㅎ|ㅗ 경계는 ㅗ");
        check(touch.resolve(wide, o.left + 0.1f * w, o.centerY(), Hangul.Expect.VOWEL, null) == o, "모음은 그대로");
        check(touch.resolve(wide, o.left + 0.1f * w, o.centerY(), Hangul.Expect.EITHER, null) == o, "모음은 그대로(아무거나)");
        check(touch.corrected == 2, "고친 횟수 " + touch.corrected);
        check(touch.resolve(wide, m.left - 0.4f * w, m.centerY(), Hangul.Expect.EITHER, null) == m, "ㅁ 왼쪽의 빈 반 키도 ㅁ");
        check(touch.resolve(wide, i.right + 0.4f * w, i.centerY(), Hangul.Expect.EITHER, null) == i, "ㅣ 오른쪽의 빈 반 키도 ㅣ");

        // 손버릇: 늘 키 가운데보다 25% 아래를 누르면 그만큼 옮겨서 읽어, 윗줄 키의 아래 끝을 지나 아랫줄 위를 눌러도 윗줄 키.
        KeyTouch habit = new KeyTouch();
        List<KeyLayout.Key> letters = new ArrayList<>();
        for (KeyLayout.Key k : wide) if (k.letter() && !Character.isDigit(k.code.charAt(0))) letters.add(k);
        for (int round = 0; round < 300; round++) {
            KeyLayout.Key k = letters.get(round % letters.size());
            float ty = k.centerY() + 0.25f * (k.bottom - k.top);
            KeyLayout.Key got = habit.resolve(wide, k.centerX(), ty, Hangul.Expect.EITHER, null);
            check(got == k, "손버릇 배우는 중 " + k + " → " + got);
            habit.learn(got, k.centerX(), ty, wide);
        }
        check(habit.dy[0] > 0.2f && habit.dy[0] <= 0.3f, "아래로 누르는 손버릇을 배움 " + habit.dy[0]);
        KeyLayout.Key d = key(wide, "ㄷ"), below = key(wide, "ㅇ");
        float lowTouch = d.bottom + 0.1f * (d.bottom - d.top), dx = d.left + 0.7f * (d.right - d.left);
        check(new KeyTouch().resolve(wide, dx, lowTouch, Hangul.Expect.EITHER, null) == below, "배우기 전에는 아랫줄 ㅇ");
        check(habit.resolve(wide, dx, lowTouch, Hangul.Expect.EITHER, null) == d, "배운 뒤 ㄷ 아래 끝을 지난 손가락은 ㄷ");
        habit.learn(key(wide, KeyLayout.SPACE), 0, 0, wide);
        check(habit.dy[0] > 0.2f, "기능 키는 배우지 않음");
        for (int round = 0; round < 2000; round++) habit.learn(d, d.centerX(), d.centerY() + 0.29f * (d.bottom - d.top), wide);
        check(habit.dy[0] <= 0.3f, "손버릇은 키 높이의 30%까지만 " + habit.dy[0]);

        // "손버릇 업데이트가 안 돼": 가운데에서 30% 넘게 아래를 누르는 손은 하나도 배우지 못했고, 처음 몇십 글자로는 거의 안 움직였다.
        KeyTouch low = new KeyTouch();
        for (int round = 0; round < 30; round++) {
            KeyLayout.Key k = letters.get(round % letters.size());
            low.learn(k, k.centerX(), k.centerY() + 0.38f * (k.bottom - k.top), wide);
        }
        check(low.seen[0] == 30, "키 높이의 38% 아래도 배움 " + low.seen[0]);
        check(low.dy[0] > 0.25f, "글자 30개면 눈에 보이게 배움 " + low.dy[0]);
        KeyTouch noisy = new KeyTouch();
        noisy.learn(d, d.centerX(), d.centerY() + 0.2f * (d.bottom - d.top), wide);
        check(noisy.dy[0] > 0.015f && noisy.dy[0] < 0.05f, "첫 글자 하나로는 조금만 " + noisy.dy[0]);
        check(KeyTouch.rate(1000) == 0.04f && KeyTouch.rate(0) == 0.125f, "배우는 빠르기");
        int before = noisy.seen[0];
        noisy.learn(d, d.centerX(), d.bottom + 2f * (d.bottom - d.top), wide);
        check(noisy.seen[0] == before, "키에서 먼 손가락은 배우지 않음");
    }

    /** 가장자리 여백(준: "좌우 여백 만들어 달라했는데 왜 안 만들었어"): 화면 가득도 보이게, 설정으로 더 넓게. */
    private static void edges() {
        for (float edge : new float[]{0.5f, 1, 1.5f, 2}) for (float width : new float[]{PHONE_W, FOLD_W}) {
            List<KeyLayout.Key> keys = KeyLayout.keys(KeyLayout.Sheet.HANGUL, false);
            KeyLayout.place(keys, KeyLayout.Mode.WIDE, width, 0, D, 1, 1, edge);
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (KeyLayout.Key k : keys) { lo = Math.min(lo, k.drawLeft); hi = Math.max(hi, k.drawRight); }
            check(Math.abs(lo - 24 * edge * D) < 0.5f && Math.abs(width - hi - 16 * edge * D) < 0.5f, "화면 가득 여백 " + edge + " · " + lo / D + "dp, " + (width - hi) / D + "dp");
            if (edge == 1) check(lo >= 24 * D && width - hi >= 16 * D, "보통도 눈에 보이는 여백");
            KeyLayout.Key first = keys.get(0);
            check(new KeyTouch().resolve(keys, 1, first.centerY(), Hangul.Expect.EITHER, null) != null, "여백을 눌러도 가장 가까운 키 " + edge);
        }
    }

    /** 키 사이 경계 무시(준: "버튼의 가장자리는 터치가 안먹히게"): 옆 키와 맞닿은 띠는 아무것도 안 넣고, 키 가운데·화면 쪽 변은 그대로. */
    private static void deadBand() {
        List<KeyLayout.Key> keys = KeyLayout.keys(KeyLayout.Sheet.HANGUL, false);
        KeyLayout.place(keys, KeyLayout.Mode.WIDE, PHONE_W, 0, D, 1);
        KeyLayout.Key d = key(keys, "ㄷ"), g = key(keys, "ㄱ");
        KeyTouch t = new KeyTouch(); t.dead = 0.1f;
        float u = KeyTouch.unitWidth(keys);
        check(t.resolve(keys, d.centerX(), d.centerY(), Hangul.Expect.EITHER, null) == d, "가운데는 그대로");
        check(t.resolve(keys, d.right - 0.03f * u, d.centerY(), Hangul.Expect.EITHER, null) == null && t.lastDead, "ㄷ|ㄱ 경계는 무시");
        check(t.resolve(keys, g.left + 0.03f * u, g.centerY(), Hangul.Expect.EITHER, null) == null, "ㄱ쪽 경계도 무시");
        check(t.resolve(keys, d.right - 0.15f * u, d.centerY(), Hangul.Expect.EITHER, null) == d, "띠 밖은 ㄷ");
        check(t.resolve(keys, d.centerX() + 0.2f * u, d.bottom - 0.03f * (d.bottom - d.top), Hangul.Expect.EITHER, null) == null, "아랫줄과의 경계도 무시");
        KeyLayout.Key first = null; for (KeyLayout.Key k : keys) if (k.row == 1 && (first == null || k.left < first.left)) first = k;
        check(t.resolve(keys, 2, first.centerY(), Hangul.Expect.EITHER, null) == first, "화면 가장자리 쪽은 무시하지 않음");
        KeyLayout.Key h = key(keys, "ㅎ"), o = key(keys, "ㅗ");
        check(t.resolve(keys, h.right - 0.03f * u, h.centerY(), Hangul.Expect.VOWEL, null) == o, "모음 경계 고침이 먼저");
        t.dead = 0;
        check(t.resolve(keys, d.right - 0.03f * u, d.centerY(), Hangul.Expect.EITHER, null) == d, "끄면 전처럼");
    }

    /** 손버릇은 글자를 숫자 줄로 옮기지 않는다(준의 기록 #74: ㅔ 윗부분 → 0). */
    private static void habitStaysInLetters() {
        List<KeyLayout.Key> keys = KeyLayout.keys(KeyLayout.Sheet.HANGUL, false);
        KeyLayout.place(keys, KeyLayout.Mode.WIDE, PHONE_W, 0, D, 1);
        KeyLayout.Key e = key(keys, "ㅔ");
        KeyTouch t = new KeyTouch(); t.dy[0] = t.dy[1] = 0.25f;
        float h = e.bottom - e.top;
        check(t.resolve(keys, e.centerX(), e.top + 0.03f * h, Hangul.Expect.VOWEL, null) == e, "ㅔ 윗부분은 ㅔ");
        KeyLayout.Key b = key(keys, "ㅂ");
        KeyLayout.Key one = t.resolve(keys, b.centerX(), b.top + 0.2f * (b.bottom - b.top), Hangul.Expect.EITHER, null);
        check(one != null && one.code.equals("1"), "띄어쓰기 뒤 ㅂ 윗부분은 손버릇대로 1 (준의 기록 #33) " + (one == null ? null : one.code));
        KeyLayout.Key g = key(keys, "ㄱ");
        check(t.resolve(keys, g.centerX(), g.bottom - 0.02f * (g.bottom - g.top) + 0.3f * h, Hangul.Expect.EITHER, null) != null, "아래로 옮기는 건 그대로");
    }

    /** AI 교정 답 다듬기(준: "말투는 유지하고 오타와 문법적 어색함을 교정"): 고친 글만 남기고, 원래 글에 있던 것은 떼지 않는다. */
    private static void textFix() {
        check(TextFix.clean("```\n오늘 뭐 해?\n```", "오늘 머 해?").equals("오늘 뭐 해?"), "울타리");
        check(TextFix.clean("교정: 밥 먹었어?", "밥 먹엇어?").equals("밥 먹었어?"), "머리말");
        check(TextFix.clean("\"알겠어 ㅋㅋ\"", "알겟어 ㅋㅋ").equals("알겠어 ㅋㅋ"), "감싼 따옴표");
        check(TextFix.clean("\"인용\"", "\"인용\"").equals("\"인용\""), "원래 따옴표는 그대로");
        check(TextFix.clean("<글>\n첫 줄\n둘째 줄\n</글>", "첫줄\n둘째줄").equals("첫 줄\n둘째 줄"), "줄바꿈 그대로");
        check(!TextFix.changed("그대로야", "그대로야") && TextFix.changed("그대로야", "그대로 야"), "바뀐 것");
        check(TextFix.INSTRUCTIONS.contains("말투는 그대로") && TextFix.input("x").contains("<글>"), "지시");
        for (int l = 1; l <= 3; l++) {
            check(TextFix.instructions(TextFix.SENTENCE, l).contains(l + "단계") && TextFix.instructions(TextFix.SENTENCE, l).contains("말투는 그대로"), "문장 " + l + "단계");
            check(TextFix.instructions(TextFix.PROMPT, l).contains(l + "단계") && TextFix.instructions(TextFix.PROMPT, l).contains("지어내지 않는다"), "프롬프트 " + l + "단계");
        }
        check(TextFix.instructions(TextFix.SENTENCE, 9).contains("3단계") && TextFix.instructions(TextFix.PROMPT, 0).contains("1단계"), "단계 범위");
        check(TextFix.clean("다듬은 프롬프트: 요약해 줘", "요약해줘").equals("요약해 줘"), "프롬프트 머리말");
        check(TextFix.aiApp("com.openai.chatgpt") && TextFix.aiApp("com.anthropic.claude") && !TextFix.aiApp("com.kakao.talk") && !TextFix.aiApp(null), "AI 앱");
    }

    /** 클립보드·이모지(준: "클립보드가 없어", "이모지 넣는것도 없어"). */
    private static void clipsAndEmoji() {
        ClipHistory h = new ClipHistory();
        check(!h.add("  ", false) && !h.add(null, false) && !h.add("비밀", true), "빈 글·민감한 클립은 안 남김");
        h.add("하나", false); h.add("둘", false); h.add("하나", false);
        check(h.all().equals(java.util.List.of("하나", "둘")), "같은 글은 맨 위로 " + h.all());
        for (int i = 0; i < 40; i++) h.add("글 " + i, false);
        check(h.all().size() == ClipHistory.MAX && h.all().get(0).equals("글 39"), "최근 30개");
        h.remove("글 39"); check(!h.all().contains("글 39"), "하나 지우기");
        h.clear(); check(h.all().isEmpty(), "모두 지우기");
        check(ClipHistory.shown("가\n  나\t다", 10).equals("가 나 다") && ClipHistory.shown("가나다라마바", 4).equals("가나다…"), "카드 한 줄");
        // 남기는 시간·고정·파일(준: "그러면 자체적으로 구현해", "클립보드는 텍스트 복사만").
        ClipHistory k = new ClipHistory();
        k.keepMs = 3_600_000L;
        k.add("오래된 글", false, 0); k.add("고정할 글", false, 0); k.add("새 글", false, 3_000_000L);
        check(k.pin("고정할 글", true, 0), "고정");
        check(k.all(4_000_000L).equals(java.util.List.of("고정할 글", "새 글")), "한 시간 지난 글만 빠지고 고정은 남음 " + k.all(4_000_000L));
        k.clear(); check(k.all(4_000_000L).equals(java.util.List.of("고정할 글")), "모두 지우기는 고정을 남김");
        k.add("여러\n줄 \\ 글", false, 4_000_000L);
        ClipHistory back = new ClipHistory(); back.keepMs = 3_600_000L;
        back.load(k.save(), 4_100_000L);
        check(back.all(4_100_000L).equals(k.all(4_100_000L)) && back.pinned("고정할 글") && !back.pinned("여러\n줄 \\ 글"), "파일로 남기고 다시 읽음 " + back.all(4_100_000L));
        back.load("다른 파일", 0); back.load("clips 1\nx|1|나쁜 줄\n-|abc|숫자 아님\n", 0);
        check(back.all(4_100_000L).size() == 2, "모르는 꼴은 버림");
        check(k.pin("고정할 글", false, 5_000_000L) && k.all(5_500_000L).contains("고정할 글") && !k.all(9_000_000L).contains("고정할 글"), "풀면 그때부터 다시 셈");
        ClipHistory mem = new ClipHistory(); mem.keepMs = 0; mem.add("메모리", false, 0);
        check(mem.all(Long.MAX_VALUE / 2).equals(java.util.List.of("메모리")), "저장 안 함이면 시간으로 안 뺌");
        int all = 0;
        for (int g = 0; g < Emojis.GROUPS.length; g++) {
            java.util.List<String> list = Emojis.of(g);
            check(list.size() >= 20 && new java.util.HashSet<>(list).size() == list.size(), "이모지 묶음 " + Emojis.GROUPS[g][1]);
            all += list.size();
        }
        check(all > 300, "이모지 " + all);
        java.util.List<String> recent = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) Emojis.used(recent, "e" + i);
        Emojis.used(recent, "e39");
        check(recent.size() == Emojis.RECENT && recent.get(0).equals("e39") && new java.util.HashSet<>(recent).size() == recent.size(), "최근 이모지");
    }

    /** 여백은 dp 그대로(준: "여백 크기는 임의로 조정가능하게"), 합쳐 화면 30%까지. */
    private static void freePads() {
        List<KeyLayout.Key> keys = KeyLayout.keys(KeyLayout.Sheet.HANGUL, false);
        KeyLayout.place(keys, KeyLayout.Mode.WIDE, PHONE_W, 0, D, 1, 1, 40 * D, 5 * D);
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (KeyLayout.Key k : keys) { lo = Math.min(lo, k.drawLeft); hi = Math.max(hi, k.drawRight); }
        check(Math.abs(lo - 40 * D) < 0.5f && Math.abs(PHONE_W - hi - 5 * D) < 0.5f, "왼 40·오른 5dp");
        KeyLayout.place(keys, KeyLayout.Mode.WIDE, PHONE_W, 0, D, 1, 1, 300 * D, 300 * D);
        lo = Float.MAX_VALUE; hi = -Float.MAX_VALUE;
        for (KeyLayout.Key k : keys) { lo = Math.min(lo, k.drawLeft); hi = Math.max(hi, k.drawRight); }
        check(lo + (PHONE_W - hi) <= KeyLayout.MOST_PAD * PHONE_W + 1, "합쳐 30%까지");
        List<KeyLayout.Key> fold = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true);
        KeyLayout.place(fold, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 120 * D, 120 * D);
        float gapL = 0, gapR = FOLD_W;
        for (KeyLayout.Key k : fold) if (k.row == 1) { if (k.side == 0) gapL = Math.max(gapL, k.drawRight); else gapR = Math.min(gapR, k.drawLeft); }
        check(gapR - gapL >= KeyLayout.unit(KeyLayout.Mode.SPLIT, FOLD_W, D, 1) * 0.99f, "나눔은 가운데 한 키 폭을 남김");
    }

    /** 터치 기록(준: "어느구역이 터치됐는지 뭘로 출력이 됐는지 동시에 두구역이 터치됐는지"): 닿은 키·자리, 손버릇·경계 고침, 동시 손가락, 들어간 글자. */
    private static void trace() {
        List<KeyLayout.Key> wide = KeyLayout.keys(KeyLayout.Sheet.HANGUL, false);
        KeyLayout.place(wide, KeyLayout.Mode.WIDE, 1080, 0, 2.625f, 1);
        KeyLayout.Key h = key(wide, "ㅎ"), o = key(wide, "ㅗ");
        float w = h.right - h.left;
        KeyTouch touch = new KeyTouch();
        KeyLayout.Key got = touch.resolve(wide, h.right - 0.1f * w, h.centerY(), Hangul.Expect.VOWEL, null);
        String down = KeyTrace.down(2, 1, h.right - 0.1f * w, h.centerY(), touch.lastRaw, touch.lastShifted, got, touch.lastBoundary, wide);
        check(got == o && touch.lastRaw == h && touch.lastBoundary, "경계 고침 단계 " + touch.lastRaw + " " + got);
        check(down.startsWith("↓2 [동시 2손가락] 닿은 키 ㅎ (오른쪽 +") && down.endsWith("→ 경계 고침 ㅗ"), down);
        touch.dy[0] = 0.3f;
        KeyLayout.Key d = key(wide, "ㄷ");
        float lowY = d.bottom + 0.1f * (d.bottom - d.top);
        got = touch.resolve(wide, d.centerX(), lowY, Hangul.Expect.EITHER, null);
        down = KeyTrace.down(3, 0, d.centerX(), lowY, touch.lastRaw, touch.lastShifted, got, touch.lastBoundary, wide);
        check(got == d && down.contains("→ 손버릇 ㄷ") && !down.contains("동시") && down.contains("위"), down);
        check(KeyTrace.up(2, o, 0, 0, true, wide).equals("↑2 (다음 손가락이 먼저 내려와 넣음) ㅗ"), KeyTrace.up(2, o, 0, 0, true, wide));
        check(KeyTrace.up(1, key(wide, KeyLayout.SPACE), w * 0.5f, 0, false, wide).contains("[띄어쓰기] · 미끄러짐 키 0.5개"), "미끄러짐");
        check(KeyTrace.output("한", "ㄱ").equals("  = 확정 '한' 조합 'ㄱ'"), KeyTrace.output("한", "ㄱ"));
        KeyTrace t = new KeyTrace();
        for (int i = 0; i < KeyTrace.MAX + 50; i++) t.add(1_000_000L + i, "줄 " + i);
        check(t.size() == KeyTrace.MAX && t.text().endsWith("+1ms 줄 " + (KeyTrace.MAX + 49)), "최근 600줄");
        t.add(1_000_000L + KeyTrace.MAX + 5_000, "쉰 뒤");
        check(t.text().endsWith("\n\n+4951ms 쉰 뒤"), "3초 넘게 쉬면 빈 줄");
        t.clear(); check(t.size() == 0 && t.text().isEmpty(), "지우기");
    }

    /** 입력창이 커서 알림을 늦게 보내도(주소창·웹뷰) 조합이 끊기지 않는다: 한국어가 한ㄱㅜㄱ어가 되던 것. */
    private static void lateCursor() {
        for (int lag = 0; lag <= 3; lag++) {
            same("한국어", typeLate("ㅎㅏㄴㄱㅜㄱㅇㅓ", lag, "앞글 "), "늦은 알림 " + lag + "번");
            same("값이 읽어요", typeLate("ㄱㅏㅂㅅㅇㅣ ㅇㅣㄹㄱㅇㅓㅇㅛ", lag, ""), "겹받침 늦은 알림 " + lag + "번");
        }
        ImeCursor c = new ImeCursor();
        c.start(3, 3);
        c.typed(false, "", "ㄱ");
        c.typed(true, "", "가");
        check(!c.moved(true, 4, 4, 3, 4), "조합 끝 알림은 그대로");
        check(!c.moved(true, 3, 3, -1, -1), "자판이 보냈던 자리의 늦은 알림은 그대로");
        check(c.moved(true, 0, 0, -1, -1), "손가락으로 맨 앞에 두면 조합을 끝냄");
        check(!c.moved(false, 7, 7, -1, -1), "조합이 없으면 끝낼 것도 없음");
        c.typed(false, "", "ㄴ");
        check(!c.moved(true, 8, 8, -1, -1), "새로 배운 자리에서 이어 감");
        check(c.moved(true, 2, 5, -1, -1), "글을 고르면 조합을 끝냄");
        ImeCursor unknown = new ImeCursor();
        unknown.start(-1, -1);
        unknown.typed(false, "", "ㄱ");
        check(!unknown.moved(true, 0, 0, -1, -1), "커서를 모를 때 조합 없는 알림은 끊지 않음");
    }

    /** 방금 지나온 자리를 손가락으로 다시 고르면 다음 자모가 옛 글자를 덮지 않아야 한다. */
    private static void cursorJump() {
        ImeCursor c = new ImeCursor();
        c.start(3, 3);
        c.typed(false, "", "ㄱ");
        c.typed(true, "", "가");
        check(!c.moved(true, 4, 4, 3, 4), "현재 조합 끝 확인");
        check(c.moved(true, 3, 3, 3, 4), "방금 입력한 글자 앞으로 옮겨도 옛 조합 종료");
        c.typed(false, "", "ㄴ");
        check(!c.moved(true, 4, 4, 3, 4), "옮긴 자리에서 새 초성 시작");
        c.typed(true, "", "나");
        check(!c.moved(true, 4, 4, 3, 4), "옮긴 자리에서 모음 조합 유지");
        check(c.moved(true, 4, 2, 3, 4), "역방향 드래그 선택도 이전 조합 종료");

        c.start(0, 0);
        c.typed(false, "", "ㅎ");
        c.typed(true, "한", "ㄱ");
        c.typed(true, "국", "ㅇ");
        check(!c.moved(true, 3, 3, 2, 3), "마지막 조합 위치 확인");
        check(c.moved(true, 1, 1, -1, -1), "이미 확인한 두 글자 전 위치는 실제 이동");

        c.start(8, 8);
        c.typed(false, "", "ㄱ");
        c.typed(true, "", "가");
        c.typed(true, "", "각");
        check(!c.moved(true, 9, 9, 8, 9), "같은 자리에서 받침 조합");
        check(!c.moved(true, 8, 8, -1, -1), "직전 경계의 늦은 알림 한 번 허용");
        check(c.moved(true, 8, 8, -1, -1), "같은 경계로 다시 옮기면 실제 이동");

        c.start(-1, -1);
        c.typed(false, "", "ㅁ");
        check(!c.moved(true, -1, -1, -1, -1), "위치 미확정 알림은 조합 유지");
        check(!c.moved(true, 12, 12, 11, 12), "처음 알게 된 조합 끝을 기억");
        check(c.moved(true, 5, 5, -1, -1), "위치를 배운 뒤 조합 표시 없이 옮겨도 종료");

        c.start(4, 4);
        c.typed(false, "", "ㄱ");
        c.typed(true, "가", "ㄴ");
        check(!c.moved(true, 5, 5, 4, 5), "한 글자 늦은 정상 조합 끝 알림");
        check(!c.moved(true, 6, 6, 5, 6), "최신 조합까지 이어짐");
        check(c.moved(true, 5, 5, 5, 6), "같은 숫자라도 조합 끝을 벗어나면 이동");
    }

    /** 가짜 입력창: 자모를 치고, 커서 알림은 lag번 키 뒤에 온다(확정 직후의 조합 없는 알림도). */
    private static String typeLate(String keys, int lag, String before) {
        Hangul h = new Hangul();
        ImeCursor c = new ImeCursor();
        StringBuilder text = new StringBuilder(before);
        String comp = "";
        c.start(text.length(), text.length());
        java.util.ArrayDeque<int[]> pending = new java.util.ArrayDeque<>();
        for (char k : keys.toCharArray()) {
            if (k == ' ') {
                h.finish(); h.takeCommitted(); c.finished(); text.append(comp); comp = "";
                c.committed(" "); text.append(' ');
                pending.add(new int[]{text.length(), -1, -1, 0});
            } else {
                boolean was = h.isComposing();
                h.type(k);
                String done = h.takeCommitted(), now = h.composing();
                c.typed(was, done, now);
                text.append(done);
                if (!done.isEmpty()) pending.add(new int[]{text.length(), -1, -1, 0});
                comp = now;
                pending.add(new int[]{text.length() + comp.length(), text.length(), text.length() + comp.length(), 0});
            }
            for (int[] u : pending) u[3]++;
            while (!pending.isEmpty() && pending.peek()[3] > lag) {
                int[] u = pending.poll();
                if (c.moved(h.isComposing(), u[0], u[0], u[1], u[2])) { h.reset(); text.append(comp); comp = ""; }
            }
        }
        return text.append(comp).substring(before.length());
    }

    /** 나눔 가운데 간격: 정한 간격대로 두 덩어리 사이가 비고, 좁히면 키가 넓어지며, 범위 밖은 키 폭 한계에서 멈춘다. */
    private static void splitGap() {
        for (float want : new float[]{40, 120, 250}) {
            List<KeyLayout.Key> fold = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true);
            KeyLayout.place(fold, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 32 * D, 22 * D, want * D);
            float leftEnd = -1, rightStart = Float.MAX_VALUE;
            for (KeyLayout.Key k : fold) if (k.row == 0) { if (k.side == 0) leftEnd = Math.max(leftEnd, k.drawRight); else rightStart = Math.min(rightStart, k.drawLeft); }
            check(Math.abs((rightStart - leftEnd) / D - want) < 1.5f, "가운데 간격 " + want + "dp → " + (rightStart - leftEnd) / D);
        }
        List<KeyLayout.Key> a = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true), b = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true);
        KeyLayout.place(a, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 32 * D, 22 * D, 200 * D);
        KeyLayout.place(b, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 32 * D, 22 * D, 60 * D);
        check(b.get(0).drawRight - b.get(0).drawLeft > a.get(0).drawRight - a.get(0).drawLeft, "간격을 좁히면 키가 넓어짐");
        List<KeyLayout.Key> c = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true);
        KeyLayout.place(c, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 32 * D, 22 * D, 0);
        check((c.get(0).drawRight - c.get(0).drawLeft) / D <= KeyLayout.GAP_KEY_MOST + 0.01f, "키 폭 한계");
        List<KeyLayout.Key> auto = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true), old = KeyLayout.keys(KeyLayout.Sheet.HANGUL, true);
        KeyLayout.place(auto, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 32 * D, 22 * D, -1);
        KeyLayout.place(old, KeyLayout.Mode.SPLIT, FOLD_W, 0, D, 1, 1, 32 * D, 22 * D);
        check(auto.get(3).left == old.get(3).left, "자동은 그대로");
    }
}
