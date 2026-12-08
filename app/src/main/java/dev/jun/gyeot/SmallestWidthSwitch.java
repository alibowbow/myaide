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
 * WRITE_SECURE_SETTINGS and a hidden API; display_density_forced written alone waits for a reboot). The width now is the
 * setting's own number (its row "‎1,089 dp", else its box): the app's own reading was steadily 1.6 times off on 준's fold
 * (2026-12-08 21:39–21:47), so each change was said to have failed and "줄여 줘" from 700 set 1089. Done, it goes to the home
 * screen (준: "바꾼 뒤 홈화면까지 돌아가는 걸 매크로로 해줘"). It always ends, with what it saw when it could not. Main thread.
 */
final class SmallestWidthSwitch {
    private SmallestWidthSwitch() {}
    /**
     * What it did: why not ("" when it pressed 확인), the width before (the setting's own number, else the reading) and the
     * width set (the same when it was there already), and whether the screen was seen at it.
     */
    record Result(String why, int before, int after, boolean seen) {
        static Result failed(String why, int before) { return new Result(why, before, before, false); }
    }
    /** Tests put their own: sets the width asked from the width now (widths as phoneWidths reads them). */
    interface Runner { void run(Context context, SmallestWidth.Ask ask, int[] widths, Consumer<Result> done); }
    static final Runner PHONE = SmallestWidthSwitch::phone;
    static volatile Runner runner = PHONE;
    /** Tests put their own: {now, the phone's own, the system reading, the display reading} in dp (-1 unread). */
    static volatile java.util.function.Function<Context, int[]> widths = SmallestWidthSwitch::phoneWidths;

    static final long LOOK_MS = 300, OPEN_MS = 6000, DIALOG_MS = 3000, APPLY_MS = 6000;
    /** Turns of the list toward the row: developer options is long, the row is in its 드로잉 part. */
    static final int SCROLLS = 30;
    static final String SETTINGS = "com.android.settings";

    /**
     * {now, the phone's own, the system reading, the display reading} smallest width in dp: the shorter side in real pixels at
     * the density the app's resources say (system) and at the display's own logical density (display); now is the display's
     * when it read one. Only a guess for the start: the setting's own number is the width the switch goes by.
     */
    static int[] phoneWidths(Context context) {
        DisplayMetrics real = new DisplayMetrics();
        Display display = ((DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
        if (display != null) display.getRealMetrics(real);
        int shortPx = Math.min(real.widthPixels, real.heightPixels);
        int system = SmallestWidth.width(shortPx, Resources.getSystem().getDisplayMetrics().densityDpi);
        int shown = display == null ? 0 : SmallestWidth.width(shortPx, real.densityDpi);
        int now = shown > 0 ? shown : system;
        if (now <= 0) now = Resources.getSystem().getConfiguration().smallestScreenWidthDp;
        int stock = SmallestWidth.stock(shortPx, DisplayMetrics.DENSITY_DEVICE_STABLE);
        return new int[]{now, stock <= 0 ? now : stock, system > 0 ? system : -1, shown > 0 ? shown : -1};
    }
    /** The readings in a widths array (the tests' two-number arrays read none). */
    static SmallestWidth.Look look(int[] w) { return new SmallestWidth.Look(w.length > 2 ? w[2] : -1, w.length > 3 ? w[3] : -1); }

    private static void phone(Context context, SmallestWidth.Ask ask, int[] widths, Consumer<Result> done) { new SmallestWidthSwitch.Run(context, ask, widths, done).start(); }

    private static final class Run {
        private final Context context; private final SmallestWidth.Ask ask; private final int[] widths; private final Consumer<Result> done;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final List<String> tried = new ArrayList<>();
        private long until; private int scrolls, backs; private boolean finished, upward;
        /** The setting's own number before (its row, else its box), the width asked from it, and the readings then. */
        private int fromRow = -1, before = -1, target = -1;
        private SmallestWidth.Look then;
        Run(Context context, SmallestWidth.Ask ask, int[] widths, Consumer<Result> done) { this.context = context; this.ask = ask; this.widths = widths; this.done = done; }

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
        /**
         * The 최소 너비 row pressed when shown (its number read first), else the list turned toward it: down, and up from the
         * bottom when it was not below (2026-12-08 21:40:59: developer options opened low in its list, three turns down
         * reached its end, "찾지 못했어요").
         */
        private void findRow() {
            if (finished) return;
            PhoneService service = PhoneService.current();
            if (service == null) { end("폰 조작 연결이 끊겼어요"); return; }
            for (AccessibilityNodeInfo root : service.roots()) {
                AccessibilityNodeInfo row = find(root, n -> SmallestWidth.row(text(n)));
                if (row == null) continue;
                AccessibilityNodeInfo press = clickable(row);
                fromRow = rowNumber(row);
                if (press != null && press.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    tried.add("‘최소 너비’" + (fromRow > 0 ? "(" + fromRow + "dp)" : "") + " 누름");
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
            if (list != null && scrolls + backs < SCROLLS * 2) {
                if (!upward && scrolls < SCROLLS && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) { scrolls++; turned(); return; }
                if (!upward) upward = true;
                if (backs < SCROLLS && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) { backs++; turned(); return; }
            }
            if (SystemClock.uptimeMillis() < until && list == null) { main.postDelayed(this::findRow, LOOK_MS); return; }
            end("개발자 옵션에서 ‘최소 너비’를 찾지 못했어요" + (scrolls + backs > 0 ? " (" + scrolls + "번 내리고 " + backs + "번 올림)" : ""));
        }
        private void turned() { until = SystemClock.uptimeMillis() + OPEN_MS; main.postDelayed(this::findRow, LOOK_MS); }
        /**
         * The width asked from the setting's own number (the row's, else the box's, else the reading), typed in the box, then
         * its 확인; when it is there already, the box closed with nothing typed.
         */
        private void typeIn() {
            if (finished) return;
            PhoneService service = PhoneService.current();
            if (service == null) { end("폰 조작 연결이 끊겼어요"); return; }
            for (AccessibilityNodeInfo root : service.roots()) {
                AccessibilityNodeInfo box = find(root, AccessibilityNodeInfo::isEditable);
                if (box == null) continue;
                int fromBox = SmallestWidth.number(text(box));
                then = look(SmallestWidthSwitch.widths.apply(context));
                before = fromRow > 0 ? fromRow : fromBox > 0 ? fromBox : widths[0];
                target = SmallestWidth.target(ask, before, widths[1]);
                // "최소 너비 창 열어 줘": the box stays open for the user.
                if (SmallestWidth.Ask.OPEN.equals(ask.how())) { tried.add("창 열어 둠"); finish(new Result("", before, before, true)); return; }
                if (SmallestWidth.reached(before, target)) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    tried.add("이미 " + before + "dp라 닫음");
                    home(service, true);
                    finish(new Result("", before, before, true));
                    return;
                }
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
        /**
         * The width seen (the row's number again, the display's density, the readings moved as the setting did), then the home
         * screen; not seen in APPLY_MS, the home screen too, said as pressed and not seen (never as failed: it may well be).
         */
        private void seeIt() {
            if (finished) return;
            PhoneService service = PhoneService.current();
            SmallestWidth.Look now = look(SmallestWidthSwitch.widths.apply(context));
            int row = service == null ? -1 : rowNow(service);
            if (SmallestWidth.seen(target, before, then, now, row)) {
                log("  · 최소 너비 " + before + "dp → " + target + "dp · 확인함" + readings(row, now));
                home(service, false);
                finish(new Result("", before, target, true));
                return;
            }
            if (SystemClock.uptimeMillis() < until) { main.postDelayed(this::seeIt, LOOK_MS); return; }
            log("  · 최소 너비 " + before + "dp → " + target + "dp · 확인을 눌렀지만 화면에서 확인하지 못함" + readings(row, now) + " · 한 것: " + String.join(" → ", tried));
            home(service, false);
            finish(new Result("", before, target, false));
        }
        /** What was read, for the log: the setting's numbers, then the two readings before → after. */
        private String readings(int row, SmallestWidth.Look now) {
            return " · 설정 줄 " + (fromRow > 0 ? fromRow : "?") + " → " + (row > 0 ? row : "?")
                + " · 화면 밀도 " + num(then == null ? -1 : then.display()) + " → " + num(now.display())
                + " · 시스템 " + num(then == null ? -1 : then.system()) + " → " + num(now.system());
        }
        private static String num(int v) { return v > 0 ? String.valueOf(v) : "?"; }
        /** The 최소 너비 row's number now, when developer options shows it (-1 otherwise). */
        private int rowNow(PhoneService service) {
            for (AccessibilityNodeInfo root : service.roots()) {
                if (root.getPackageName() == null || !SETTINGS.contentEquals(root.getPackageName())) continue;
                AccessibilityNodeInfo row = find(root, n -> SmallestWidth.row(text(n)));
                if (row != null) return rowNumber(row);
            }
            return -1;
        }
        /** Back to the home screen once it is done (준: "바꾼 뒤 홈화면까지 돌아가는 걸 매크로로 해줘"), the box closed first. */
        private void home(PhoneService service, boolean afterBack) {
            if (service == null) return;
            if (afterBack) main.postDelayed(() -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME), LOOK_MS);
            else service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            tried.add("홈 화면");
        }
        private void finish(Result r) { if (finished) return; finished = true; done.accept(r); }
        private void log(String line) {
            try { ((GyeotApp) context.getApplicationContext()).store().phoneLog(line); } catch (RuntimeException noLog) { /* only the log */ }
        }
        /** Ends with why, what was tried and what the screen showed, in the phone log. */
        private void end(String why) {
            if (finished) return;
            PhoneService service = PhoneService.current();
            String seen = service == null ? "" : shown(service);
            log("  · 최소 너비 " + (target > 0 ? target + "dp " : "") + "못 함 · " + why
                + (tried.isEmpty() ? "" : " · 한 것: " + String.join(" → ", tried)) + (seen.isEmpty() ? "" : " · 보인 글자: " + seen));
            finish(Result.failed(why, before > 0 ? before : widths[0]));
        }
    }

    /** The number its row shows beside 최소 너비 ("‎1,089 dp"), read from the row's other words; -1 when none. */
    static int rowNumber(AccessibilityNodeInfo title) {
        AccessibilityNodeInfo row = clickable(title);
        if (row == null) row = title.getParent();
        if (row == null) return -1;
        java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>(); queue.add(row);
        int seen = 0;
        while (!queue.isEmpty() && seen++ < 60) {
            AccessibilityNodeInfo n = queue.poll();
            if (n == null) continue;
            int v = SmallestWidth.row(text(n)) ? -1 : SmallestWidth.number(text(n));
            if (v > 0) return v;
            for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) queue.add(c); }
        }
        return -1;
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
