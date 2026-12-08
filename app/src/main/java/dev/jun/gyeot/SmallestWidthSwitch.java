package dev.jun.gyeot;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.SmallestWidth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 개발자 옵션의 '최소 너비' set by voice (준: "개발자옵션을 켜놨는데 거기 화면 최소 너비 조절하는게 있거든 그걸 음성조작으로 키우고
 * 줄이게 할 수 있나?"), with 들퍼레 폰 조작 (PhoneService), as the user would: developer options opened, its 최소 너비 row found
 * (the list scrolled toward it), the number typed in its box, 확인 pressed, the screen's own density seen to change, and back
 * to where the user was. Android lets no app set the display's density itself (setForcedDisplayDensity needs
 * WRITE_SECURE_SETTINGS and a hidden API; display_density_forced written alone waits for a reboot). It always ends, with what
 * it saw when it could not; never "done" unless the width was seen. Main thread.
 */
final class SmallestWidthSwitch {
    private SmallestWidthSwitch() {}
    /** Tests put their own: sets the width, done hears "" or why not. */
    interface Runner { void run(Context context, int target, Consumer<String> done); }
    static final Runner PHONE = SmallestWidthSwitch::phone;
    static volatile Runner runner = PHONE;
    /** Tests put their own: {now, the phone's own} in dp. */
    static volatile java.util.function.Function<Context, int[]> widths = SmallestWidthSwitch::phoneWidths;

    static final long LOOK_MS = 300, OPEN_MS = 6000, DIALOG_MS = 3000, APPLY_MS = 6000;
    /** Turns of the list toward the row: developer options is long, the row is in its 드로잉 part. */
    static final int SCROLLS = 30;
    static final String SETTINGS = "com.android.settings";

    /** {now, the phone's own} smallest width in dp: the shorter side in real pixels at the screen's density now, and at its own. */
    static int[] phoneWidths(Context context) {
        DisplayMetrics real = new DisplayMetrics();
        Display display = ((DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
        if (display != null) display.getRealMetrics(real);
        int shortPx = Math.min(real.widthPixels, real.heightPixels);
        int dpi = Resources.getSystem().getDisplayMetrics().densityDpi;
        int now = SmallestWidth.width(shortPx, dpi);
        if (now <= 0) now = Resources.getSystem().getConfiguration().smallestScreenWidthDp;
        int stock = SmallestWidth.stock(shortPx, DisplayMetrics.DENSITY_DEVICE_STABLE);
        return new int[]{now, stock <= 0 ? now : stock};
    }

    private static void phone(Context context, int target, Consumer<String> done) { new SmallestWidthSwitch.Run(context, target, done).start(); }

    private static final class Run {
        private final Context context; private final int target; private final Consumer<String> done;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final List<String> tried = new ArrayList<>();
        private long until; private int scrolls; private boolean finished;
        Run(Context context, int target, Consumer<String> done) { this.context = context; this.target = target; this.done = done; }

        void start() {
            PhoneService service = PhoneService.current();
            if (service == null) { end("접근성에서 ‘" + Brand.NAME + " 폰 조작’을 켜 주면 바로 할게요"); return; }
            if (SecurityWatch.paused(service)) { end(SecurityWatch.PAUSE_MESSAGE); return; }
            if (Settings.Global.getInt(context.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 1) {
                end("개발자 옵션이 꺼져 있어요 · 설정 → 휴대전화 정보 → 소프트웨어 정보에서 빌드 번호를 일곱 번 누르면 켜져요"); return;
            }
            Intent open = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (!PhoneService.launch(open)) { end("개발자 옵션을 열지 못했어요"); return; }
            tried.add("개발자 옵션 엶");
            until = SystemClock.uptimeMillis() + OPEN_MS;
            main.postDelayed(this::findRow, LOOK_MS * 2);
        }
        /** The 최소 너비 row pressed when shown, else the list turned toward it. */
        private void findRow() {
            if (finished) return;
            PhoneService service = PhoneService.current();
            if (service == null) { end("폰 조작 연결이 끊겼어요"); return; }
            for (AccessibilityNodeInfo root : service.roots()) {
                AccessibilityNodeInfo row = find(root, n -> SmallestWidth.row(text(n)));
                if (row == null) continue;
                AccessibilityNodeInfo press = clickable(row);
                if (press != null && press.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    tried.add("‘최소 너비’ 누름");
                    until = SystemClock.uptimeMillis() + DIALOG_MS;
                    main.postDelayed(this::typeIn, LOOK_MS);
                    return;
                }
            }
            AccessibilityNodeInfo list = null;
            for (AccessibilityNodeInfo root : service.roots()) {
                if (root.getPackageName() == null || !SETTINGS.contentEquals(root.getPackageName())) continue;
                list = largestScrollable(root);
                if (list != null) break;
            }
            if (list != null && scrolls < SCROLLS && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                scrolls++;
                until = SystemClock.uptimeMillis() + OPEN_MS;
                main.postDelayed(this::findRow, LOOK_MS);
                return;
            }
            if (SystemClock.uptimeMillis() < until && list == null) { main.postDelayed(this::findRow, LOOK_MS); return; }
            end("개발자 옵션에서 ‘최소 너비’를 찾지 못했어요" + (scrolls > 0 ? " (" + scrolls + "번 내림)" : ""));
        }
        /** The number typed in the box that came up, then its 확인. */
        private void typeIn() {
            if (finished) return;
            PhoneService service = PhoneService.current();
            if (service == null) { end("폰 조작 연결이 끊겼어요"); return; }
            for (AccessibilityNodeInfo root : service.roots()) {
                AccessibilityNodeInfo box = find(root, AccessibilityNodeInfo::isEditable);
                if (box == null) continue;
                Bundle args = new Bundle(); args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, String.valueOf(target));
                if (!box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) { end("최소 너비 칸에 숫자를 넣지 못했어요"); return; }
                tried.add(target + " 넣음");
                AccessibilityNodeInfo ok = find(root, n -> SmallestWidth.ok(text(n)) && clickable(n) != null);
                if (ok == null || !clickable(ok).performAction(AccessibilityNodeInfo.ACTION_CLICK)) { end("‘확인’ 버튼을 찾지 못했어요"); return; }
                tried.add("확인 누름");
                until = SystemClock.uptimeMillis() + APPLY_MS;
                main.postDelayed(this::seeIt, LOOK_MS);
                return;
            }
            if (SystemClock.uptimeMillis() < until) { main.postDelayed(this::typeIn, LOOK_MS); return; }
            end("‘최소 너비’를 눌렀는데 숫자 넣는 창이 뜨지 않았어요");
        }
        /** The screen's own density seen to give the width, then back to where the user was. */
        private void seeIt() {
            if (finished) return;
            int now = widths.apply(context)[0];
            if (SmallestWidth.reached(now, target)) {
                PhoneService service = PhoneService.current();
                if (service != null && inSettings(service)) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                finished = true; done.accept("");
                return;
            }
            if (SystemClock.uptimeMillis() < until) { main.postDelayed(this::seeIt, LOOK_MS); return; }
            end("확인을 눌렀는데 화면이 " + target + "dp로 바뀌지 않았어요 (지금 " + now + "dp)");
        }
        private boolean inSettings(PhoneService service) {
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            return root != null && root.getPackageName() != null && SETTINGS.contentEquals(root.getPackageName());
        }
        /** Ends with why, what was tried and what the screen showed, in the phone log. */
        private void end(String why) {
            if (finished) return;
            finished = true;
            PhoneService service = PhoneService.current();
            String seen = service == null ? "" : shown(service);
            try {
                ((GyeotApp) context.getApplicationContext()).store().phoneLog("  · 최소 너비 " + target + "dp 못 함 · " + why
                    + (tried.isEmpty() ? "" : " · 한 것: " + String.join(" → ", tried)) + (seen.isEmpty() ? "" : " · 보인 글자: " + seen));
            } catch (RuntimeException noLog) { /* the line still goes back */ }
            done.accept(why);
        }
    }

    // ── reading the screen ────────────────────────────────────────────────────

    static String text(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        return t == null ? "" : t.toString();
    }
    static AccessibilityNodeInfo clickable(AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo up = n; up != null; up = up.getParent()) if (up.isClickable() && up.isEnabled()) return up;
        return null;
    }
    static AccessibilityNodeInfo find(AccessibilityNodeInfo root, java.util.function.Predicate<AccessibilityNodeInfo> p) {
        if (root == null) return null;
        java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>(); queue.add(root);
        int seen = 0;
        while (!queue.isEmpty() && seen++ < 3000) {
            AccessibilityNodeInfo n = queue.poll();
            if (n == null) continue;
            if (n.isVisibleToUser() && p.test(n)) return n;
            for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) queue.add(c); }
        }
        return null;
    }
    private static AccessibilityNodeInfo largestScrollable(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo best = null; long bestArea = 0;
        java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>(); queue.add(root);
        int seen = 0;
        while (!queue.isEmpty() && seen++ < 3000) {
            AccessibilityNodeInfo n = queue.poll();
            if (n == null) continue;
            if (n.isScrollable() && n.isVisibleToUser()) {
                android.graphics.Rect r = new android.graphics.Rect(); n.getBoundsInScreen(r);
                long area = (long) Math.max(0, r.width()) * Math.max(0, r.height());
                if (area > bestArea) { best = n; bestArea = area; }
            }
            for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) queue.add(c); }
        }
        return best;
    }
    /** The words the screen shows now, for the phone log (the first ones, short). */
    private static String shown(PhoneService service) {
        StringBuilder out = new StringBuilder();
        for (AccessibilityNodeInfo root : service.roots()) {
            java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>(); queue.add(root);
            int seen = 0;
            while (!queue.isEmpty() && seen++ < 400 && out.length() < 300) {
                AccessibilityNodeInfo n = queue.poll();
                if (n == null) continue;
                String t = text(n).strip();
                if (!t.isEmpty() && n.isVisibleToUser()) out.append(out.length() == 0 ? "" : " · ").append(t.length() > 24 ? t.substring(0, 24) + "…" : t);
                for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) queue.add(c); }
            }
            if (out.length() > 0) break;
        }
        return out.toString();
    }
}
