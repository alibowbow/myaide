package dev.jun.gyeot;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import dev.jun.gyeot.core.KeyLayout;

/**
 * 들퍼레 자판의 설정(배치·크기·진동)과 배운 손버릇. 자판 서비스(JunKeyboard)와 설정 → 휴대폰 → 들퍼레 자판 페이지가 같이 쓴다.
 * 앱의 다른 설정과 따로 둔 파일이라 자판이 떠 있는 동안 앱 화면이 없어도 읽힌다.
 */
final class KeyboardSettings {
    /** 설정의 페이지 id(MainActivity.SETTINGS_PAGES). */
    static final String PAGE = "keyboard";
    static final String FILE = "keyboard";
    static final String MODE = "mode", SCALE = "scale", HAPTIC = "haptic", TALL = "tall", EDGE = "edge", DEAD = "dead";
    /** 키 높이: 폭과 따로 줄 높이만(준: "키보드 너비조절만 있고 높이 조절이 없어"). */
    static final float[] TALLS = {0.85f, 1f, 1.15f, 1.3f};
    static final String[] TALL_LABELS = {"낮게", "보통", "높게", "더 높게"};
    static int tallIndex(Context context) { return Math.max(0, Math.min(3, prefs(context).getInt(TALL, 1))); }
    static float tall(Context context) { return TALLS[tallIndex(context)]; }
    static void setTall(Context context, int index) { prefs(context).edit().putInt(TALL, Math.max(0, Math.min(3, index))).apply(); }
    /** 가장자리 여백(KeyLayout.padLeft·padRight에 곱함). */
    static final float[] EDGES = {0.5f, 1f, 1.5f, 2f};
    static final String[] EDGE_LABELS = {"좁게", "보통", "넓게", "더 넓게"};
    static int edgeIndex(Context context) { return Math.max(0, Math.min(3, prefs(context).getInt(EDGE, 1))); }
    static float edge(Context context) { return EDGES[edgeIndex(context)]; }
    /** AI 교정 ✦의 마지막 선택(문장·프롬프트, 1~3단계). */
    static String fixKind(Context context) { return prefs(context).getString("fixKind", dev.jun.gyeot.core.TextFix.SENTENCE); }
    static int fixLevel(Context context) { return Math.max(1, Math.min(3, prefs(context).getInt("fixLevel", 1))); }
    static void setFix(Context context, String kind, int level) { prefs(context).edit().putString("fixKind", kind).putInt("fixLevel", level).apply(); }
    /** 키 사이 경계 무시(KeyTouch.dead: 키 폭의 비율). */
    static final float[] DEADS = {0f, 0.06f, 0.1f, 0.15f};
    static final String[] DEAD_LABELS = {"끔", "좁게", "보통", "넓게"};
    static int deadIndex(Context context) {
        // 준의 터치 기록(2026-12-11)에서 경계 무시는 정말 누르려던 글자(ㅁ, ㅡ)만 버렸다: 기본은 끔, 한 번 끈다(다시 켤 수 있음).
        android.content.SharedPreferences p = prefs(context);
        if (!p.getBoolean("deadOff1", false)) { p.edit().putBoolean("deadOff1", true).putInt(DEAD, 0).apply(); return 0; }
        return Math.max(0, Math.min(3, p.getInt(DEAD, 0)));
    }
    static float dead(Context context) { return DEADS[deadIndex(context)]; }
    static void setDead(Context context, int index) { prefs(context).edit().putInt(DEAD, Math.max(0, Math.min(3, index))).apply(); }
    /** 왼쪽·오른쪽 여백(dp, 준이 슬라이더로 고른 값; 없으면 -1 = 배치마다 기본값). */
    static final int PAD_MOST = 120;
    static int padDp(Context context, boolean left) { return prefs(context).getInt(left ? "padLeft" : "padRight", -1); }
    static void setPadDp(Context context, boolean left, int dp) { prefs(context).edit().putInt(left ? "padLeft" : "padRight", Math.max(0, Math.min(PAD_MOST, dp))).apply(); }
    /** 나눔의 가운데 간격(dp, -1이면 자동). */
    /** 클립보드에 고정하지 않은 글이 남는 시간(ClipHistory.KEEPS: 1시간 기본; 마지막 '저장 안 함'은 앱 메모리에만, 파일을 지운다). */
    static int clipKeepIndex(Context context) { return Math.max(0, Math.min(dev.jun.gyeot.core.ClipHistory.KEEPS.length - 1, prefs(context).getInt("clipKeep", 0))); }
    static long clipKeep(Context context) { return dev.jun.gyeot.core.ClipHistory.KEEPS[clipKeepIndex(context)]; }
    static void setClipKeep(Context context, int index) {
        prefs(context).edit().putInt("clipKeep", Math.max(0, Math.min(dev.jun.gyeot.core.ClipHistory.KEEPS.length - 1, index))).apply();
        JunKeyboard.CLIPS.keepMs = clipKeep(context);
        if (JunKeyboard.CLIPS.keepMs <= 0) { java.io.File file = JunKeyboard.clipFile(context.getApplicationContext()); new Thread(file::delete, "keyboard-clips-off").start(); }
    }
    static final int GAP_MOST = 400;
    static int gapDp(Context context) { return prefs(context).getInt("splitGap", -1); }
    static void setGapDp(Context context, int dp) { prefs(context).edit().putInt("splitGap", dp < 0 ? -1 : Math.min(GAP_MOST, dp)).apply(); }
    static void resetPads(Context context) { prefs(context).edit().remove("padLeft").remove("padRight").apply(); }
    /** 그 배치에서 실제 쓰는 여백(dp). */
    static int padShown(Context context, boolean left, dev.jun.gyeot.core.KeyLayout.Mode mode) {
        int dp = padDp(context, left);
        if (dp >= 0) return dp;
        return Math.round(left ? dev.jun.gyeot.core.KeyLayout.padLeft(mode, 1, edge(context)) : dev.jun.gyeot.core.KeyLayout.padRight(mode, 1, edge(context)));
    }
    static void setEdge(Context context, int index) { prefs(context).edit().putInt(EDGE, Math.max(0, Math.min(3, index))).apply(); }
    static final String[] MODE_IDS = {"split", "center", "wide"};
    static final String[] MODE_LABELS = {"나눔 · 양손 엄지", "가운데 · 좁게", "넓게 · 화면 가득"};
    static final float[] SCALES = {0.9f, 1f, 1.1f};
    static final String[] SCALE_LABELS = {"작게", "보통", "크게"};

    private KeyboardSettings() {}

    static SharedPreferences prefs(Context context) { return context.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    /** 넓은 화면(펼친 폴드)에서 고른 배치. 처음에는 나눔. */
    static int modeIndex(Context context) {
        String id = prefs(context).getString(MODE, "split");
        for (int i = 0; i < MODE_IDS.length; i++) if (MODE_IDS[i].equals(id)) return i;
        return 0;
    }
    static void setMode(Context context, int index) { prefs(context).edit().putString(MODE, MODE_IDS[Math.max(0, Math.min(2, index))]).apply(); }

    /** 이 폭에서 실제로 쓰는 배치: 나눔이 안 들어가는 폰 화면은 넓게, 가운데는 폰에서도 고를 수 있다. */
    static KeyLayout.Mode mode(Context context, float width, float density) {
        int index = modeIndex(context);
        if (index == 0) return KeyLayout.splitFits(width, density, scale(context)) ? KeyLayout.Mode.SPLIT : KeyLayout.Mode.WIDE;
        if (index == 1) return width / density >= 600 ? KeyLayout.Mode.CENTER : KeyLayout.Mode.WIDE;
        return KeyLayout.Mode.WIDE;
    }

    static int scaleIndex(Context context) { return Math.max(0, Math.min(2, prefs(context).getInt(SCALE, 1))); }
    static float scale(Context context) { return SCALES[scaleIndex(context)]; }
    static void setScale(Context context, int index) { prefs(context).edit().putInt(SCALE, Math.max(0, Math.min(2, index))).apply(); }

    /** 키 진동 세기(약하게 · 보통 · 강하게): 길이(ms)와 세기(1~255). */
    static final int[][] BUZZ = {{6, 45}, {10, 90}, {16, 160}};
    static final String[] BUZZ_LABELS = {"약하게", "보통", "강하게"};
    static int buzzIndex(Context context) { return Math.max(0, Math.min(2, prefs(context).getInt("buzz", 1))); }
    static void setBuzz(Context context, int index) { prefs(context).edit().putInt("buzz", Math.max(0, Math.min(2, index))).apply(); }
    static boolean haptic(Context context) { return prefs(context).getBoolean(HAPTIC, true); }
    static void setHaptic(Context context, boolean on) { prefs(context).edit().putBoolean(HAPTIC, on).apply(); }

    /** 터치 기록(준이 켰을 때만, 메모리에만, 켠 뒤 30분까지): core/KeyTrace. */
    static final dev.jun.gyeot.core.KeyTrace TRACE = new dev.jun.gyeot.core.KeyTrace();
    static final long TRACE_MS = 30 * 60_000L;
    private static volatile long traceUntil;
    static boolean tracing() { return System.currentTimeMillis() < traceUntil; }
    static void setTracing(boolean on) { traceUntil = on ? System.currentTimeMillis() + TRACE_MS : 0; }
    static long traceLeftMs() { return Math.max(0, traceUntil - System.currentTimeMillis()); }

    /** 배운 손버릇(쪽마다 x·y 어긋남, 키 폭·높이 비율, 배운 손가락 수). */
    static void loadHabit(Context context, float[] dx, float[] dy, int[] seen) {
        SharedPreferences p = prefs(context);
        for (int i = 0; i < 2; i++) { dx[i] = p.getFloat("dx" + i, 0); dy[i] = p.getFloat("dy" + i, 0); seen[i] = p.getInt("seen" + i, 0); }
    }
    /** 손버릇을 지운 횟수: 떠 있는 자판이 지운 뒤의 손버릇을 옛 값으로 덮지 않게. */
    static int habitClears(Context context) { return prefs(context).getInt("habitClears", 0); }
    static void saveHabit(Context context, float[] dx, float[] dy, int[] seen, int corrected) {
        SharedPreferences.Editor e = prefs(context).edit();
        for (int i = 0; i < 2; i++) { e.putFloat("dx" + i, dx[i]); e.putFloat("dy" + i, dy[i]); e.putInt("seen" + i, seen[i]); }
        if (corrected > 0) e.putInt("corrected", prefs(context).getInt("corrected", 0) + corrected);
        e.apply();
    }
    static void clearHabit(Context context) {
        SharedPreferences.Editor e = prefs(context).edit();
        for (int i = 0; i < 2; i++) { e.remove("dx" + i); e.remove("dy" + i); e.remove("seen" + i); }
        e.remove("corrected").putInt("habitClears", habitClears(context) + 1).apply();
    }
    /** 배운 손버릇 한 줄(설정 페이지): 왼손·오른손이 키 가운데보다 얼마나 아래(위)를 누르는지, 배운 손가락 수. */
    static String habitLine(Context context) {
        float[] dx = new float[2], dy = new float[2]; int[] seen = new int[2]; loadHabit(context, dx, dy, seen);
        int corrected = prefs(context).getInt("corrected", 0), total = seen[0] + seen[1];
        if (total == 0) return "아직 배운 손가락이 없어요 · 지우지 않은 글자마다 배워요";
        String line = (seen[1] == 0 ? side(dy[0]) : "왼손 " + side(dy[0]) + " · 오른손 " + side(dy[1])) + " · 글자 " + total + "개로 배움";
        return corrected > 0 ? line + " · 경계 고침 " + corrected + "번" : line;
    }
    private static String side(float dy) {
        int percent = Math.round(Math.abs(dy) * 100);
        return percent < 1 ? "가운데" : "키 높이의 " + percent + "% " + (dy > 0 ? "아래" : "위");
    }

    static ComponentName component(Context context) { return new ComponentName(context, JunKeyboard.class); }

    /** 안드로이드 설정 → 키보드 목록에서 켜져 있는가. */
    static boolean enabled(Context context) {
        InputMethodManager imm = context.getSystemService(InputMethodManager.class);
        if (imm == null) return false;
        try {
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) if (component(context).equals(info.getComponent())) return true;
        } catch (RuntimeException e) { return false; }
        return false;
    }

    /** 지금 쓰는 자판이 들퍼레 자판인가. */
    static boolean chosen(Context context) {
        String current = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName name = current == null ? null : ComponentName.unflattenFromString(current);
        return component(context).equals(name);
    }
}
