package dev.jun.gyeot;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * The few screens of this app that phone control never presses, while they are shown (준: "들퍼레 앱 내부 메뉴 세부 기능에 대한
 * 지시 거부": every screen of this app was refused to the phone agent and voice control, so "추천 탭 보여줘", a menu row, a
 * button of 마이튜브 or 작업창 said aloud were all refused "from accessibility"). What stays the owner's alone: a question this
 * app asks (OwnerAsk: 보내기/막기, 계속/막기 — the guard that would be pressed through), a sheet where a key or token is typed
 * (Ui.secretSheet), 휴대폰 보안 and the 폰 조작 settings page (where phone control itself is allowed or stopped). Everything
 * else of this app is pressed like any app, through the same gate (essential safety measures, AutomationGate).
 */
final class SelfGuard {
    private static final String NAME = dev.jun.gyeot.core.Brand.NAME;
    private SelfGuard() {}
    private static final Map<Object, BooleanSupplier> HELD = Collections.synchronizedMap(new WeakHashMap<>());

    /** Who holds the guard while shown, and whether it holds it now (a page that holds it only on some of its pages). */
    static void hold(Object who, BooleanSupplier now) { if (who != null) HELD.put(who, now == null ? () -> true : now); }
    static void hold(Object who) { hold(who, null); }
    static void release(Object who) { if (who != null) HELD.remove(who); }
    /** Whether a screen of this app that phone control must not press is shown now. */
    static boolean held() {
        if (OwnerAsk.asking()) return true;
        java.util.List<Map.Entry<Object, BooleanSupplier>> now;
        synchronized (HELD) { now = new java.util.ArrayList<>(HELD.entrySet()); }
        for (Map.Entry<Object, BooleanSupplier> e : now) {
            // A screen already closing or closed holds nothing (it went away without its onPause: a crash, a test).
            if (e.getKey() instanceof android.app.Activity a && (a.isFinishing() || a.isDestroyed())) continue;
            try { if (e.getValue().getAsBoolean()) return true; } catch (RuntimeException x) { return true; }
        }
        return false;
    }
    static final String REFUSAL = NAME + "의 묻는 창(보내기·허락), 키 넣는 창, 폰 조작·휴대폰 보안 설정은 폰 조작으로 누르지 않아요 · 직접 눌러 주세요.";
    static void clearForTest() { HELD.clear(); OwnerAsk.clearForTest(); }
}
