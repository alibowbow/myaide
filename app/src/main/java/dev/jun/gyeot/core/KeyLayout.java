package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 들퍼레 자판의 키 자리 (준, 2026-12-11: 폴드를 펼친 화면에서 삼성 키보드 두벌식이 화면 가로 전체로 퍼져 오타가 많았다). 키는
 * 단위(1 = 글자 키 하나 폭)로 적은 10단위 줄 다섯이고, 화면 폭과 배치에 따라 픽셀 자리가 정해진다:
 * <ul>
 *   <li>{@link Mode#SPLIT} 나눔: 두벌식의 자음 쪽은 왼손, 모음 쪽은 오른손 엄지 밑에. 줄마다 원래 자판을 자른 자리(위 두 줄은
 *   5단위, 가운데 두 줄은 5.5단위)에서 갈라 왼쪽은 화면 왼쪽 끝에, 오른쪽은 오른쪽 끝에 붙인다. 키 폭은 엄지가 닿는 만큼
 *   (화면 폭의 36%를 5.5단위로, 최소 44dp·최대 60dp).</li>
 *   <li>{@link Mode#CENTER} 가운데: 한 덩어리를 좁게(키 폭 최대 44dp) 가운데에.</li>
 *   <li>{@link Mode#WIDE} 넓게: 화면 폭 전체(폰 화면의 보통 자판).</li>
 * </ul>
 * 키를 누르는 칸(hit)은 보이는 키 사이 틈까지 채운다: 틈을 눌러도 가까운 키가 눌린다(KeyTouch). 안드로이드와 무관한 순수 자바.
 */
public final class KeyLayout {
    public enum Mode { SPLIT, CENTER, WIDE }
    /** 자판의 종류: 한글, 영문, 기호 두 장. */
    public enum Sheet { HANGUL, HANGUL_SHIFT, ENGLISH, ENGLISH_SHIFT, SYMBOLS, SYMBOLS_2 }

    public static final String SHIFT = "⇧", DEL = "⌫", LANG = "한/영", SYM = "!#1", SPACE = "␣", ENTER = "⏎", PAGE = "1/2", BACK = "가";

    /** 키 하나: 넣는 값(code), 단위 자리, 픽셀 칸(hit: 누르는 칸, 틈 없이), 어느 쪽 덩어리인지(side: 0 왼쪽·한 덩어리, 1 오른쪽). */
    public static final class Key {
        public final String code; public final double unitX, unitW; public final int row;
        public float left, top, right, bottom; public int side;
        /** 보이는 키의 양옆(누르는 칸 left/right는 틈과 줄 끝까지 넓힌 것). */
        public float drawLeft, drawRight;
        Key(String code, double unitX, double unitW, int row) { this.code = code; this.unitX = unitX; this.unitW = unitW; this.row = row; }
        public boolean letter() { return code.length() == 1 && !code.equals(" "); }
        public boolean function() { return !letter(); }
        public float centerX() { return (left + right) / 2; }
        public float centerY() { return (top + bottom) / 2; }
        @Override public String toString() { return code + "[" + (int) left + "," + (int) top + "," + (int) right + "," + (int) bottom + "]"; }
    }

    private static final String NUMBERS = "1234567890";
    private static final String[] HANGUL = {"ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ"};
    private static final String[] HANGUL_SHIFT = {"ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ"};
    private static final String[] ENGLISH = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] SYMBOLS = {"!@#$%^&*()", "-_=+;:'\"/", ",.~`\\|?"};
    private static final String[] SYMBOLS_2 = {"[]{}<>₩€£¥", "°•○●□■♡♥☆", "★※¶§×÷≠"};

    /** 다섯 줄의 키를 단위 자리로(아직 픽셀 없음). split이면 아래 줄의 띄어쓰기를 둘로 나눈다. */
    public static List<Key> keys(Sheet sheet, boolean split) {
        String[] rows = switch (sheet) {
            case HANGUL -> HANGUL; case HANGUL_SHIFT -> HANGUL_SHIFT;
            case ENGLISH -> ENGLISH; case ENGLISH_SHIFT -> upper(ENGLISH);
            case SYMBOLS -> SYMBOLS; case SYMBOLS_2 -> SYMBOLS_2;
        };
        boolean symbols = sheet == Sheet.SYMBOLS || sheet == Sheet.SYMBOLS_2;
        List<Key> keys = new ArrayList<>();
        for (int i = 0; i < 10; i++) keys.add(new Key(String.valueOf(NUMBERS.charAt(i)), i, 1, 0));
        for (int i = 0; i < rows[0].length(); i++) keys.add(new Key(String.valueOf(rows[0].charAt(i)), i, 1, 1));
        for (int i = 0; i < rows[1].length(); i++) keys.add(new Key(String.valueOf(rows[1].charAt(i)), 0.5 + i, 1, 2));
        keys.add(new Key(symbols ? PAGE : SHIFT, 0, 1.5, 3));
        for (int i = 0; i < rows[2].length(); i++) keys.add(new Key(String.valueOf(rows[2].charAt(i)), 1.5 + i, 1, 3));
        keys.add(new Key(DEL, 8.5, 1.5, 3));
        keys.add(new Key(symbols ? BACK : SYM, 0, 1.5, 4));
        keys.add(new Key(LANG, 1.5, 1, 4));
        if (split) { keys.add(new Key(SPACE, 2.5, 2.5, 4)); keys.add(new Key(SPACE, 5, 2.5, 4)); }
        else { keys.add(new Key(",", 2.5, 1, 4)); keys.add(new Key(SPACE, 3.5, 4, 4)); }
        keys.add(new Key(".", 7.5, 1, 4));
        keys.add(new Key(ENTER, 8.5, 1.5, 4));
        return keys;
    }

    private static String[] upper(String[] rows) { String[] out = new String[rows.length]; for (int i = 0; i < rows.length; i++) out[i] = rows[i].toUpperCase(); return out; }

    /** 줄마다 나눔 배치를 가르는 자리(단위): 이 자리보다 왼쪽에서 시작하는 키는 왼손 쪽. */
    static double splitAt(int row) { return row <= 1 ? 5 : row == 4 ? 5 : 5.5; }

    /** 키 폭(픽셀). density = dp당 픽셀, scale = 크기 설정(작게 0.9, 보통 1, 크게 1.1). */
    public static float unit(Mode mode, float width, float density, float scale) {
        float dp = width / density;
        return switch (mode) {
            case WIDE -> width / 10f;
            case CENTER -> Math.min(width / 10f, 44 * density * scale);
            case SPLIT -> clamp(dp * 0.36f / 5.5f, 44, 60) * scale * density;
        };
    }

    /** 줄 높이(픽셀). */
    public static float rowHeight(Mode mode, float density, float scale) {
        return (mode == Mode.SPLIT ? 52 : 50) * density * scale;
    }

    /**
     * 화면 가장자리 여백(픽셀, 왼쪽·오른쪽). 맨 끝 키는 엄지가 닿기 힘들어(준, 2026-12-11: "양쪽 가장자리는 약간의 여백을 좀 줘
     * 가장 가장자리는 타이핑 하기가 빡세 특히 왼쪽이 더 그럼") 나눔은 왼쪽 24dp·오른쪽 16dp, 화면 가득은 왼쪽 10dp·오른쪽 6dp.
     */
    public static float padLeft(Mode mode, float density) { return padLeft(mode, density, 1); }
    public static float padRight(Mode mode, float density) { return padRight(mode, density, 1); }
    /**
     * edge: '가장자리 여백' 설정(좁게 0.5 · 보통 1 · 넓게 1.5 · 더 넓게 2). 화면 가득은 0.4.865에서 왼쪽 10dp·오른쪽 6dp라 전과 거의
     * 같아 보였다(준: "좌우 여백 만들어 달라했는데 왜 안 만들었어"): 보통이 왼쪽 24dp·오른쪽 16dp(나눔은 32dp·22dp). 가운데 배치는 이미 양옆이 비어 그대로.
     */
    public static float padLeft(Mode mode, float density, float edge) {
        return mode == Mode.CENTER ? 6 * density : (mode == Mode.SPLIT ? 32 : 24) * edge * density;
    }
    public static float padRight(Mode mode, float density, float edge) {
        return mode == Mode.CENTER ? 6 * density : (mode == Mode.SPLIT ? 22 : 16) * edge * density;
    }

    /** 나눔이 들어갈 만큼 넓은 화면인가(두 덩어리 사이에 최소 한 키 폭의 틈). */
    public static boolean splitFits(float width, float density, float scale) {
        float u = unit(Mode.SPLIT, width, density, scale);
        return width >= 11.5f * u + padLeft(Mode.SPLIT, density) + padRight(Mode.SPLIT, density);
    }

    /**
     * 키를 픽셀 칸에 놓는다. top은 첫 줄의 위, pad는 화면 가장자리 여백. 누르는 칸은 키 사이 틈 없이 이어진다(보이는 키는 그리는
     * 쪽이 안쪽으로 줄인다).
     */
    public static void place(List<Key> keys, Mode mode, float width, float top, float density, float scale) { place(keys, mode, width, top, density, scale, 1); }

    /** tall: 키 높이 설정(폭은 그대로 두고 줄 높이만 곱한다; 준: "키보드 너비조절만 있고 높이 조절이 없어"). */
    public static void place(List<Key> keys, Mode mode, float width, float top, float density, float scale, float tall) { place(keys, mode, width, top, density, scale, tall, 1); }

    /** edge: 가장자리 여백 설정(곱). */
    public static void place(List<Key> keys, Mode mode, float width, float top, float density, float scale, float tall, float edge) {
        place(keys, mode, width, top, density, scale, tall, padLeft(mode, density, edge), padRight(mode, density, edge));
    }

    /**
     * padL·padR: 왼쪽·오른쪽 여백(픽셀; 준: "여백 크기는 임의로 조정가능하게"). 키가 너무 작아지지 않게 두 여백은 합쳐 화면 폭의
     * {@link #MOST_PAD}까지만 쓴다(넘으면 같은 비율로 줄임). 가운데 배치는 양옆이 이미 비어 쓰지 않는다.
     */
    public static final float MOST_PAD = 0.3f;
    public static void place(List<Key> keys, Mode mode, float width, float top, float density, float scale, float tall, float padL, float padR) {
        place(keys, mode, width, top, density, scale, tall, padL, padR, -1);
    }

    /** 나눔의 가운데 간격에서 키 폭이 갈 수 있는 범위(dp; 준: "나눔 자판 중앙 간격 … 조절할 수 있게"). */
    public static final float GAP_KEY_LEAST = 32, GAP_KEY_MOST = 96;

    /** 나눔의 가운데 간격(픽셀): 두 덩어리 사이 빈 폭은 여백을 뺀 폭 − 10키 폭이다. */
    public static float splitGap(float width, float u, float padL, float padR) { return width - padL - padR - 10 * u; }

    /**
     * gap: 나눔의 가운데 간격(픽셀, 음수면 자동). 간격을 정하면 키 높이는 그대로 두고 키 폭을 그 간격에 맞춘다(좁히면 키가 넓어지고
     * 넓히면 좁아진다, {@link #GAP_KEY_LEAST}~{@link #GAP_KEY_MOST}dp 안에서). 다른 배치에는 쓰지 않는다.
     */
    public static void place(List<Key> keys, Mode mode, float width, float top, float density, float scale, float tall, float padL, float padR, float gap) {
        float u = unit(mode, width, density, scale), h = rowHeight(mode, density, scale) * tall;
        if (mode == Mode.CENTER) { padL = padLeft(mode, density); padR = padRight(mode, density); }
        padL = Math.max(0, padL); padR = Math.max(0, padR);
        float most = MOST_PAD * width;
        if (padL + padR > most) { float k = most / (padL + padR); padL *= k; padR *= k; }
        if (mode == Mode.SPLIT) {
            // 나눔은 두 덩어리 사이 한 키 폭은 남긴다.
            float room = width - 11.5f * u;
            if (padL + padR > room) { float k = Math.max(0, room) / (padL + padR); padL *= k; padR *= k; }
            if (gap >= 0) u = Math.max(GAP_KEY_LEAST * density, Math.min(GAP_KEY_MOST * density, (width - padL - padR - gap) / 10f));
        }
        if (mode == Mode.WIDE) u = (width - padL - padR) / 10f;
        float origin = mode == Mode.CENTER ? (width - 10 * u) / 2 : padL;
        for (Key k : keys) {
            k.top = top + k.row * h; k.bottom = k.top + h;
            boolean right = mode == Mode.SPLIT && k.unitX >= splitAt(k.row) - 1e-9;
            k.side = right ? 1 : 0;
            if (right) { k.left = (float) (width - padR - (10 - k.unitX) * u); k.right = (float) (width - padR - (10 - k.unitX - k.unitW) * u); }
            else { k.left = (float) (origin + k.unitX * u); k.right = (float) (origin + (k.unitX + k.unitW) * u); }
            k.drawLeft = k.left; k.drawRight = k.right;
        }
        // Every row's first and last key reach the edges of its block: the second row is half a key in, and in 나눔 the right
        // block's rows start at 5 or 5.5 units, so a touch beside them still lands (Samsung leaves a dead half key at each end).
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Key k : keys) { lo[k.side] = Math.min(lo[k.side], k.left); hi[k.side] = Math.max(hi[k.side], k.right); }
        // 가장자리 여백은 보이는 키만 안쪽으로 옮긴다: 여백을 누른 손가락은 그 줄 맨 끝 키다(넓은 여백도 죽은 자리가 아니게).
        if (mode != Mode.CENTER) { lo[0] = 0; hi[mode == Mode.SPLIT ? 1 : 0] = width; }
        for (int row = 0; row < 5; row++) for (int side = 0; side < 2; side++) {
            Key first = null, last = null;
            for (Key k : keys) {
                if (k.row != row || k.side != side) continue;
                if (first == null || k.left < first.left) first = k;
                if (last == null || k.right > last.right) last = k;
            }
            if (first != null) first.left = lo[side];
            if (last != null) last.right = hi[side];
        }
    }

    /** 다섯 줄 높이. */
    public static float height(Mode mode, float density, float scale) { return height(mode, density, scale, 1); }
    public static float height(Mode mode, float density, float scale, float tall) { return 5 * rowHeight(mode, density, scale) * tall; }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
