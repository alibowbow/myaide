package dev.jun.gyeot;

import android.accessibilityservice.AccessibilityService;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.QuickPanel;
import dev.jun.gyeot.core.QuickToggles;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 빠른 설정 하나를 직접 바꾸기 (준: "휴대폰 다크모드로 바꾸는게 안돼"), for 퍼레 and the voice assistant alike, with 들퍼레 폰 조작
 * (PhoneService): the panel pulled down, pulled again to open fully when only the compact row came, the tile found by its
 * words on any page (QuickPanel: its clickable box, the pager that holds it turned toward it, every pager turned when it is
 * not seen), tapped, the result seen from the phone itself (its own light or dark, or 절전 모드; else the tile's words), and
 * the panel put away. Dark mode with no tile in the panel is picked in 디스플레이 settings instead (Samsung's 라이트 | 다크, stock
 * Android's 어두운 테마 row), then back to where the user was. It always ends, with what was tried and what blocked it in the
 * phone log; never "done" unless it was seen done. One runs at a time: an ask while one runs joins it (the same wish) or
 * waits its turn (two at once tapped the tile twice and turned dark back to light), and the phone is looked at again right
 * before the tap. A second, finger-like tap goes only to the tile still shown, with nothing new come up over the panel.
 *
 * Not tried: UiModeManager.setNightMode needs MODIFY_DAY_NIGHT_MODE, a signature|privileged permission no app can be
 * granted (not by adb either: pm grant takes only runtime and development permissions), and without it the phone only logs
 * "Night mode locked" and changes nothing. WRITE_SECURE_SETTINGS (grantable by adb) can write Settings.Secure ui_night_mode,
 * but UiModeManagerService reads that only when it starts (a reboot or a user switch), so the screen does not change now.
 * Main thread.
 */
final class QuickSwitch {
    /** The phone's own state of a toggle, seen without the panel (dark: its light or dark; 절전 모드), or null; tests put their own. */
    static BiFunction<Context, QuickToggles.Toggle, Boolean> truth = QuickSwitch::phoneTruth;
    static final String SYSTEM_UI = "com.android.systemui";
    /** The panel coming down, a look after a page turn, a poll for the result, how long a tap may take to show, the settings screen (ms). */
    static final long OPEN_MS = 700, LOOK_MS = 550, POLL_MS = 250, SETTLE_MS = 3000, SCREEN_MS = 900, SCREEN_WAIT_MS = 4000;
    /** Looks in one run and turns of one pager each way: the run ends whatever the screen keeps showing (a clock, a song's time). */
    static final int LOOKS = 40, TURNS = 6;
    /** Views read from one screen: the rest of a very long tree is not looked at. Words compared before and after a tap. */
    static final int VIEWS = 3000, WORDS = 400;
    /**
     * A run this old has lost its way (it ends within about a minute whatever the screen does): an ask no longer waits for
     * it. Not a limit on the user's request, only on waiting behind a run that will not end.
     */
    static final long STALE_MS = 120_000;
    /** The run going now, and the asks waiting for it to end (main thread). */
    private static QuickSwitch running;
    private static final ArrayDeque<Runnable> waiting = new ArrayDeque<>();

    private final QuickToggles.Toggle toggle;
    private Boolean want;
    private final Consumer<QuickToggles.Done> done;
    /** Asks for the same while this ran: they hear what it heard. */
    private final List<Consumer<QuickToggles.Done>> joined = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** What was tried, in order, for the phone log. */
    private final List<String> tried = new ArrayList<>();
    /** Pagers (and the way) that showed nothing new when turned, and how often each was turned. */
    private final Set<String> spent = new HashSet<>();
    private final Map<String, Integer> turns = new HashMap<>();
    private String turned, lastShown = "", seen = "", why = "", from = "";
    private int expand, looks, taps;
    private boolean finished, inSettings;
    private QuickPanel.Hit pressed;
    /** The words the panel showed when the tile was tapped: anything new after it is a window that came up over it. */
    private List<String> before = List.of();
    private long until, began;

    private QuickSwitch(QuickToggles.Toggle toggle, Boolean want, Consumer<QuickToggles.Done> done) { this.toggle = toggle; this.want = want; this.done = done; }

    /** Switches toggle on (true), off (false) or over (null); done hears how it went, once. Main thread. */
    static void run(QuickToggles.Toggle toggle, Boolean on, Consumer<QuickToggles.Done> done) {
        PhoneService s = PhoneService.current();
        if (s == null) { done.accept(QuickToggles.Done.failed("접근성의 ‘" + Brand.NAME + " 폰 조작’이 꺼져 있어요", "", QuickToggles.FIX_ACCESSIBILITY)); return; }
        if (SecurityWatch.paused(s)) { done.accept(QuickToggles.Done.failed(SecurityWatch.PAUSE_MESSAGE, "", "")); return; }
        QuickSwitch going = running;
        if (going != null && !going.finished && SystemClock.uptimeMillis() - going.began < STALE_MS) {
            // The same ask (the voice's repeat, 퍼레 and the voice together): it hears that run's result. Another waits its turn,
            // and then starts from what the phone is (on, then off at once: off is done after on, not said "already light").
            if (going.toggle.id().equals(toggle.id()) && (on == null || on.equals(going.want))) { going.joined.add(done); going.tried.add("같은 요청 함께 기다림"); return; }
            Runnable turn = () -> run(toggle, on, done);
            waiting.add(turn);
            new Handler(Looper.getMainLooper()).postDelayed(() -> { if (waiting.remove(turn)) turn.run(); }, STALE_MS);
            return;
        }
        QuickSwitch q = new QuickSwitch(toggle, on, done);
        running = q; q.began = SystemClock.uptimeMillis();
        q.start(s);
    }
    /** The phone's own light or dark (the whole phone's configuration, else the night mode set), 절전 모드; null for the others. */
    static Boolean phoneTruth(Context c, QuickToggles.Toggle t) {
        try {
            if ("dark".equals(t.id())) {
                Boolean n = QuickToggles.night(android.content.res.Resources.getSystem().getConfiguration().uiMode);
                if (n == null && c != null) n = QuickToggles.night(c.getResources().getConfiguration().uiMode);
                android.app.UiModeManager modes = n == null && c != null ? c.getSystemService(android.app.UiModeManager.class) : null;
                if (modes != null) { int m = modes.getNightMode(); n = m == android.app.UiModeManager.MODE_NIGHT_YES ? Boolean.TRUE : m == android.app.UiModeManager.MODE_NIGHT_NO ? Boolean.FALSE : null; }
                return n;
            }
            if ("battery_saver".equals(t.id()) && c != null) { android.os.PowerManager power = c.getSystemService(android.os.PowerManager.class); return power == null ? null : power.isPowerSaveMode(); }
        } catch (RuntimeException unreadable) { /* the panel's words then */ }
        return null;
    }

    private void start(PhoneService s) {
        Boolean now = truth.apply(s, toggle);
        if (want == null && now != null) want = !now;
        if (now != null && now.equals(want)) { finish(new QuickToggles.Done(true, now, QuickToggles.ALREADY, "", "", "")); return; }
        from = activePackage(s);
        s.includeHidden(true);
        pull(s, "빠른 설정 열기");
        later(this::look, OPEN_MS);
    }
    private void later(Runnable r, long ms) { main.postDelayed(() -> { if (!finished) r.run(); }, ms); }
    private void pull(PhoneService s, String what) { s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); tried.add(what); }

    // ── the quick panel ──
    private void look() {
        PhoneService s = PhoneService.current();
        if (s == null) { finish(QuickToggles.Done.failed("접근성 연결이 끊겼어요", seen, QuickToggles.FIX_ACCESSIBILITY)); return; }
        QuickPanel.Node panel = read(s, true);
        List<String> shown = QuickPanel.shown(panel, true, 60);
        if (!shown.isEmpty()) seen = String.join(" / ", QuickPanel.shown(panel, true, 14));
        if (++looks > LOOKS) { close(s); toSettings(s, "빠른 설정을 끝까지 넘겨 봤지만 ‘" + toggle.name() + "’ 타일을 못 찾았어요"); return; }
        if (shown.isEmpty()) {
            if (expand == 0) { expand = 1; pull(s, "빠른 설정 다시 열기"); later(this::look, OPEN_MS); return; }
            close(s); toSettings(s, "빠른 설정 창이 열리지 않았어요"); return;
        }
        String key = String.join("|", shown);
        if (turned != null && key.equals(lastShown)) spent.add(turned);
        boolean pulledAgain = expand == 1 && turned == null && key.equals(lastShown);
        turned = null; lastShown = key;
        QuickPanel.Hit hit = QuickPanel.find(toggle, panel);
        // In the tree but not shown: the panel may be the compact row over the full one (opened fully first), or on another page.
        if (hit != null && !hit.visible() && expand == 0) { expand = 1; pull(s, "빠른 설정 펼치기"); later(this::look, OPEN_MS); return; }
        if (hit != null && !hit.visible() && hit.pager() != null && turn(hit.pager(), QuickPanel.toward(hit.pager(), hit.tap()), "‘" + toggle.name() + "’ 쪽으로 넘기기")) { later(this::look, LOOK_MS); return; }
        if (hit != null) { press(s, hit, panel); return; }
        // The first pull may show only the compact row: pulled again to open it fully (and, when nothing changed and nothing
        // scrolls, dragged down as a finger would), then every page of tiles turned.
        if (expand == 0) { expand = 1; pull(s, "빠른 설정 펼치기"); later(this::look, OPEN_MS); return; }
        List<QuickPanel.Node> pagers = QuickPanel.pagers(panel);
        if (expand == 1) { expand = 2; if (pulledAgain && pagers.isEmpty() && swipeDown(s, panel)) { tried.add("아래로 끌어 펼치기"); later(this::look, OPEN_MS); return; } }
        for (QuickPanel.Node p : pagers) if (turn(p, 1, "다음 쪽") || turn(p, -1, "앞쪽")) { later(this::look, LOOK_MS); return; }
        close(s);
        toSettings(s, "빠른 설정에 ‘" + toggle.name() + "’ 타일이 없어요");
    }
    /** A tile found and shown: tapped (unless the phone or its words say it already is as asked), then the result looked for. */
    private void press(PhoneService s, QuickPanel.Hit hit, QuickPanel.Node panel) {
        if (hit.target() != null && !hit.target().enabled()) {
            // Greyed out (stock Android's 어두운 테마 while 절전 모드 is on): its own words say why.
            close(s);
            toSettings(s, "빠른 설정의 ‘" + toggle.name() + "’ 타일이 지금 눌리지 않아요(" + clip(String.join(", ", QuickPanel.shown(hit.target(), false, 4))) + ")");
            return;
        }
        // Looked at again right before the tap (the phone's own, else the tile's words): it may have become so since the run
        // began (another path, the user), and a tap then turns it back.
        Boolean phone = truth.apply(s, toggle), now = phone != null ? phone : hit.state();
        if (want == null && now != null) want = !now;
        if (now != null && now.equals(want)) { close(s); finish(new QuickToggles.Done(true, now, QuickToggles.ALREADY, "", seen, "")); return; }
        boolean ok = click(hit);
        if (!ok) ok = tapAt(s, hit.tap());
        taps = 1; pressed = hit; before = QuickPanel.shown(panel, true, WORDS); until = SystemClock.uptimeMillis() + SETTLE_MS;
        tried.add("‘" + clip(hit.label().words()) + "’ " + (ok ? "누름" : "누르지 못함"));
        later(this::check, POLL_MS);
    }
    /**
     * After the tap: the phone's own state (or the tile's words) as asked → done. One that stayed as it was is tapped once more
     * where the tile is, as a finger would (the click may not have taken); a tile whose state nothing tells is said as pressed.
     */
    private void check() {
        PhoneService s = PhoneService.current();
        if (s == null) { finish(QuickToggles.Done.failed("접근성 연결이 끊겼어요", seen, QuickToggles.FIX_ACCESSIBILITY)); return; }
        Boolean now = truth.apply(s, toggle);
        if (now == null) { QuickPanel.Node panel = read(s, true); QuickPanel.Hit again = panel == null ? null : QuickPanel.find(toggle, panel); now = again == null ? null : again.state(); }
        if (now != null && (want == null || now.equals(want))) { close(s); finish(new QuickToggles.Done(true, now, QuickToggles.PANEL, "", seen, "")); return; }
        if (now == null) {
            // Nothing tells its state (no switch, no words): pressed once, said as pressed (QuickToggles.said), never tapped again.
            if (SystemClock.uptimeMillis() < until - SETTLE_MS + 1000) { later(this::check, POLL_MS); return; }
            close(s); finish(new QuickToggles.Done(true, null, QuickToggles.PANEL, "", seen, "")); return;
        }
        if (SystemClock.uptimeMillis() < until) { later(this::check, POLL_MS); return; }
        String object = "‘" + toggle.name() + "’" + Brand.josa(toggle.name(), "을", "를").substring(toggle.name().length());
        String reason = "빠른 설정의 " + object + " 눌렀지만 그대로예요";
        if (taps == 1 && pressed != null) {
            taps = 2; until = SystemClock.uptimeMillis() + SETTLE_MS;
            // The tile already says it is as asked (the phone is slow to show it): waited for, never tapped back.
            QuickPanel.Node panel = read(s, true); QuickPanel.Hit again = panel == null ? null : QuickPanel.find(toggle, panel);
            if (again != null && want != null && want.equals(again.state())) { tried.add("타일은 바뀜, 폰 화면 기다림"); later(this::check, POLL_MS); return; }
            // Tapped again only where the tile shows now, with nothing new over the panel: never where it was once the panel
            // is gone (the tap landed in the app in front), nor over a window the tap brought up (a confirmation, its scrim).
            List<String> came = panel == null ? List.of() : QuickPanel.added(before, QuickPanel.shown(panel, true, WORDS), again == null ? List.of() : QuickPanel.shown(again.tap(), false, 8));
            if (again != null && again.visible() && came.isEmpty()) {
                boolean ok = tapAt(s, again.tap());
                tried.add("그 자리를 손가락처럼 탭" + (ok ? "" : " 못 함"));
                if (ok) { later(this::check, POLL_MS); return; }
            } else if (!came.isEmpty()) {
                tried.add("새 창이 떠서 다시 누르지 않음");
                reason = "빠른 설정의 " + object + " 눌렀더니 새 창(" + clip(String.join(" / ", came.subList(0, Math.min(4, came.size())))) + ")이 떠서 더 누르지 않았어요";
            } else {
                tried.add("타일이 안 보여 다시 누르지 않음");
                reason = "빠른 설정의 " + object + " 눌렀지만 그대로였고, 타일이 더 보이지 않아서 다시 누르지 않았어요";
            }
        }
        close(s);
        toSettings(s, reason);
    }

    // ── 디스플레이 settings (dark mode only) ──
    /** Where the quick panel did not do it: dark mode is picked in 디스플레이 settings; another toggle ends here with why. */
    private void toSettings(PhoneService s, String reason) {
        why = reason;
        if (!"dark".equals(toggle.id())) { finish(QuickToggles.Done.failed(reason, seen, "")); return; }
        boolean opened;
        try { opened = PhoneService.launch(new Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (ActivityNotFoundException | SecurityException none) { opened = false; }
        if (!opened) { finish(QuickToggles.Done.failed(reason + ". 디스플레이 설정도 열지 못했어요", seen, QuickToggles.FIX_DISPLAY)); return; }
        tried.add("디스플레이 설정 열기");
        inSettings = true; spent.clear(); turns.clear(); turned = null; lastShown = ""; looks = 0; taps = 0;
        until = SystemClock.uptimeMillis() + SCREEN_WAIT_MS;
        later(this::settingsLook, SCREEN_MS);
    }
    private void settingsLook() {
        PhoneService s = PhoneService.current();
        if (s == null) { finish(QuickToggles.Done.failed(why + ". 접근성 연결이 끊겼어요", seen, QuickToggles.FIX_ACCESSIBILITY)); return; }
        QuickPanel.Node screen = read(s, false);
        List<String> shown = QuickPanel.shown(screen, true, 60);
        if (shown.isEmpty()) {
            if (SystemClock.uptimeMillis() < until && ++looks <= LOOKS) { later(this::settingsLook, LOOK_MS); return; }
            finish(QuickToggles.Done.failed(why + ". 디스플레이 설정 화면이 뜨지 않았어요", seen, QuickToggles.FIX_DISPLAY)); return;
        }
        seen = String.join(" / ", QuickPanel.shown(screen, true, 14));
        String key = String.join("|", shown);
        if (turned != null && key.equals(lastShown)) spent.add(turned);
        turned = null; lastShown = key;
        QuickPanel.Hit choice = QuickPanel.choice(want == null || want, screen);
        if (choice != null && !choice.visible() && choice.pager() != null && ++looks <= LOOKS && turn(choice.pager(), QuickPanel.toward(choice.pager(), choice.tap()), "‘다크’ 쪽으로 넘기기")) { later(this::settingsLook, LOOK_MS); return; }
        if (choice != null && choice.target() != null && !choice.target().enabled()) {
            finish(QuickToggles.Done.failed(why + ". 디스플레이 설정의 ‘" + clip(String.join(", ", QuickPanel.shown(choice.target(), false, 4))) + "’도 지금 눌리지 않아서 그 화면을 열어 뒀어요", seen, QuickToggles.FIX_DISPLAY));
            return;
        }
        if (choice != null && (choice.target() != null || choice.visible())) {
            boolean ok = click(choice);
            if (!ok) ok = tapAt(s, choice.tap());
            tried.add("디스플레이 설정 ‘" + clip(choice.label().words()) + "’ " + (ok ? "누름" : "누르지 못함"));
            until = SystemClock.uptimeMillis() + SETTLE_MS;
            later(this::settingsCheck, POLL_MS);
            return;
        }
        if (++looks <= LOOKS) for (QuickPanel.Node p : QuickPanel.pagers(screen)) if (turn(p, 1, "디스플레이 설정 아래로")) { later(this::settingsLook, LOOK_MS); return; }
        // Left open: the user taps 다크 there (said so).
        finish(QuickToggles.Done.failed(why + ". 디스플레이 설정에서도 ‘" + (want == null || want ? "다크" : "라이트") + "’ 항목을 못 찾아서 그 화면을 열어 뒀어요", seen, QuickToggles.FIX_DISPLAY));
    }
    private void settingsCheck() {
        PhoneService s = PhoneService.current();
        if (s == null) { finish(QuickToggles.Done.failed(why + ". 접근성 연결이 끊겼어요", seen, QuickToggles.FIX_ACCESSIBILITY)); return; }
        Boolean now = truth.apply(s, toggle);
        if (now != null && now.equals(want)) {
            back(s);
            finish(new QuickToggles.Done(true, now, QuickToggles.SETTINGS, "", seen, ""));
            return;
        }
        if (SystemClock.uptimeMillis() < until) { later(this::settingsCheck, POLL_MS); return; }
        finish(QuickToggles.Done.failed(why + ". 디스플레이 설정에서 눌렀지만 그대로라 그 화면을 열어 뒀어요", seen, QuickToggles.FIX_DISPLAY));
    }
    /** Back to where the user was: back out of the settings screen (twice when it opened on an earlier settings page). */
    private void back(PhoneService s) {
        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        tried.add("돌아가기");
        String was = from;
        main.postDelayed(() -> {
            PhoneService t = PhoneService.current(); if (t == null) return;
            String now = activePackage(t);
            if (!now.isEmpty() && now.contains("settings") && !was.contains("settings")) t.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        }, 500);
    }

    // ── the screen ──
    /**
     * The screen as Nodes: the system UI's windows (panel true), else the settings app's window in front (com.android.settings
     * on Samsung and stock Android). Unimportant views are included while this runs (PhoneService.includeHidden).
     */
    private static QuickPanel.Node read(PhoneService s, boolean panel) {
        List<QuickPanel.Node> windows = new ArrayList<>();
        int[] budget = {VIEWS};
        try {
            Set<AccessibilityNodeInfo> done = new HashSet<>();
            for (AccessibilityNodeInfo root : s.roots()) {
                CharSequence pkg = root.getPackageName();
                if (pkg == null || !done.add(root)) continue;
                boolean ui = SYSTEM_UI.contentEquals(pkg);
                // The settings screen only (never the app the user was in, whose words may say 다크 too).
                if (panel != ui || !panel && !pkg.toString().contains("settings")) continue;
                windows.add(node(root, budget));
                if (!panel) break;
            }
        } catch (RuntimeException changing) { /* read again on the next look */ }
        if (windows.isEmpty()) return null;
        return new QuickPanel.Node(null, null, null, false, true, true, false, false, false, null, windows, null);
    }
    private static QuickPanel.Node node(AccessibilityNodeInfo n, int[] budget) {
        budget[0]--;
        List<QuickPanel.Node> kids = new ArrayList<>();
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) kids.add(node(c, budget)); }
        Rect r = new Rect(); n.getBoundsInScreen(r);
        CharSequence text = n.getText(), desc = n.getContentDescription(), state = n.getStateDescription();
        return new QuickPanel.Node(text == null ? null : text.toString(), desc == null ? null : desc.toString(), state == null ? null : state.toString(),
            n.isClickable(), n.isEnabled(), n.isVisibleToUser(), n.isScrollable(), n.isCheckable(), n.isChecked(), new int[]{r.left, r.top, r.right, r.bottom}, kids, n);
    }
    private static String activePackage(PhoneService s) {
        try { AccessibilityNodeInfo r = s.getRootInActiveWindow(); return r == null || r.getPackageName() == null ? "" : r.getPackageName().toString(); }
        catch (RuntimeException gone) { return ""; }
    }
    private static boolean click(QuickPanel.Hit hit) {
        if (hit.target() == null || !(hit.target().ref() instanceof AccessibilityNodeInfo node)) return false;
        try { return node.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (RuntimeException gone) { return false; }
    }
    /** A finger's tap at the middle of a view (not over 들퍼레's own windows). */
    private static boolean tapAt(PhoneService s, QuickPanel.Node view) {
        if (view == null || view.box() == null) return false;
        int[] b = view.box();
        if (b[2] <= b[0] || b[3] <= b[1]) return false;
        return s.tapFree((b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f);
    }
    /** A drag down over the panel, as a finger opens the compact row fully (on the right half: One UI 7 pulls quick settings there). */
    private static boolean swipeDown(PhoneService s, QuickPanel.Node panel) {
        int width = 1080, height = 2340;
        for (QuickPanel.Node w : panel.kids()) if (w.box() != null && w.box()[2] > 0 && w.box()[3] > 0) { width = w.box()[2]; height = Math.max(w.box()[3], height / 2); break; }
        return s.swipe(width * 0.75f, height * 0.15f, width * 0.75f, height * 0.7f, 300);
    }
    /** A pager turned one page (forward +1, back -1), unless that way showed nothing new before or it was turned enough. */
    private boolean turn(QuickPanel.Node pager, int way, String what) {
        if (!(pager.ref() instanceof AccessibilityNodeInfo node)) return false;
        String key = Arrays.toString(pager.box()) + (way > 0 ? "+" : "-");
        if (spent.contains(key)) return false;
        int n = turns.merge(key, 1, Integer::sum);
        if (n > TURNS) { spent.add(key); return false; }
        boolean ok;
        try { ok = node.performAction(way > 0 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD); }
        catch (RuntimeException gone) { ok = false; }
        if (!ok) { spent.add(key); return false; }
        if (n == 1) tried.add(what);
        turned = key;
        return true;
    }
    /** The panel put away (the shade's own dismiss, else back). */
    private void close(PhoneService s) {
        if (inSettings) return;
        if (!s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)) s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }
    private static String clip(String words) { String w = words == null ? "" : words.strip(); return w.length() > 60 ? w.substring(0, 60) + "…" : w; }
    private void finish(QuickToggles.Done d) {
        if (finished) return;
        finished = true;
        PhoneService s = PhoneService.current();
        if (s != null && !tried.isEmpty()) s.includeHidden(false);
        if (s != null && !tried.isEmpty() && s.getApplicationContext() instanceof GyeotApp app) {
            app.store().phoneLog("  · 빠른 설정 ‘" + toggle.name() + "’: " + String.join(" → ", tried));
            if (!d.ok() && !seen.isEmpty()) app.store().phoneLog("  · 보인 글자: " + seen);
        }
        if (running == this) running = null;
        done.accept(d);
        for (Consumer<QuickToggles.Done> c : joined) c.accept(d);
        // The next ask in line, once the panel this one put away has gone (a back out of settings is half a second).
        Runnable next = waiting.poll();
        if (next != null) main.postDelayed(next, OPEN_MS);
    }
}
