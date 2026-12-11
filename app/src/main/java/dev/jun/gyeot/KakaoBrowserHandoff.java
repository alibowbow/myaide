package dev.jun.gyeot;

import android.app.KeyguardManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Native Kakao browser address lookup and a user-started handoff to its browser menu. */
final class KakaoBrowserHandoff {
    private static final String KAKAO = "com.kakao.talk";
    private static final long WAIT_MS = 950L, POLL_MS = 70L;
    private static final int MAX_NODES = 350;
    private static final String NOT_BROWSER = "카톡에서 링크를 연 화면에서만 사용할 수 있어요.";
    private static final String UNAVAILABLE = "카톡 메뉴에서 ‘다른 브라우저로 열기’를 찾지 못했어요. 메뉴에서 직접 열어 주세요.";
    private static final Set<String> MENU = Set.of("더보기", "더 보기", "더보기 메뉴", "메뉴 더보기", "추가 옵션", "more", "more options");
    private static final Set<String> OPEN = Set.of("다른 브라우저로 열기", "외부 브라우저로 열기", "기본 브라우저로 열기",
        "open in another browser", "open in external browser", "open in default browser", "open in browser");
    // Only touched on the main looper. Do not run a second menu sequence while the first button press is pending.
    private static final Set<PhoneService> RUNNING = java.util.Collections.newSetFromMap(new WeakHashMap<>());

    private KakaoBrowserHandoff() {}

    static boolean isBrowser(PhoneService service) {
        try {
            Screen s = screen(service, -1);
            if (s == null) return false;
            Scan base = scan(s.browser());
            return base.web && (base.menu() != null || base.open() != null);
        } catch (RuntimeException stale) { return false; }
    }

    /** Only a full address exposed by the native browser controls identifies the current page. */
    static List<String> addresses(PhoneService service) {
        try {
            Screen s = screen(service, -1);
            if (s == null) return List.of();
            Set<String> urls = new java.util.LinkedHashSet<>();
            ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>(); queue.add(s.browser());
            for (int i = 0; i < MAX_NODES && !queue.isEmpty(); i++) {
                AccessibilityNodeInfo n = queue.removeFirst();
                if (!kakao(n) || web(n) || !n.isVisibleToUser() || n.isPassword()) continue;
                String id = n.getViewIdResourceName();
                if (id != null && id.matches(".*/(?:url|url_bar|url_text|address_bar|address_text|toolbar_url)")) {
                    if (n.getText() != null) KakaoDeskLinks.add(urls, n.getText().toString().strip());
                    if (n.getContentDescription() != null) KakaoDeskLinks.add(urls, n.getContentDescription().toString().strip());
                }
                for (int k = 0; k < n.getChildCount() && queue.size() < MAX_NODES; k++) {
                    var child = n.getChild(k); if (child != null) queue.add(child);
                }
            }
            return List.copyOf(urls);
        } catch (RuntimeException gone) { return List.of(); }
    }

    static void open(PhoneService service, Consumer<String> feedback) {
        Handler main = new Handler(Looper.getMainLooper());
        if (Looper.myLooper() == Looper.getMainLooper()) start(service, feedback, main);
        else main.post(() -> start(service, feedback, main));
    }

    private static void start(PhoneService service, Consumer<String> feedback, Handler main) {
        if (service == null || !RUNNING.add(service)) return;
        try {
            Screen s = screen(service, -1);
            if (s == null) { finish(service, feedback, NOT_BROWSER); return; }
            Scan base = scan(s.browser());
            if (!base.web) { finish(service, feedback, NOT_BROWSER); return; }
            if (base.open() != null) { finishClick(service, feedback, base.open()); return; }
            if (!click(base.menu())) { finish(service, feedback, UNAVAILABLE); return; }
            long deadline = SystemClock.uptimeMillis() + WAIT_MS;
            int window = s.browser().getWindowId();
            main.post(() -> choose(service, feedback, main, window, deadline));
        } catch (RuntimeException stale) { finish(service, feedback, UNAVAILABLE); }
    }

    private static void choose(PhoneService service, Consumer<String> feedback, Handler main, int window, long deadline) {
        try {
            if (SystemClock.uptimeMillis() >= deadline) { finish(service, feedback, UNAVAILABLE); return; }
            Screen s = screen(service, window);
            // Abort on any switch away from the original browser; never act on a different app's menu.
            if (s == null) { finish(service, feedback, UNAVAILABLE); return; }
            Scan front = scan(s.front());
            if (front.open() != null) { finishClick(service, feedback, front.open()); return; }
            main.postDelayed(() -> choose(service, feedback, main, window, deadline), POLL_MS);
        } catch (RuntimeException stale) { finish(service, feedback, UNAVAILABLE); }
    }

    private static void finishClick(PhoneService service, Consumer<String> feedback, Match action) {
        finish(service, feedback, click(action) ? "카톡에 다른 브라우저로 열기를 요청했어요." : UNAVAILABLE);
    }

    private static void finish(PhoneService service, Consumer<String> feedback, String message) {
        if (RUNNING.remove(service) && feedback != null) feedback.accept(message);
    }

    private record Match(AccessibilityNodeInfo label, AccessibilityNodeInfo target, AccessibilityNodeInfo root, boolean opening) {}

    private static boolean click(Match match) {
        if (match == null || !match.label().refresh() || !exact(match.label(), match.opening() ? OPEN : MENU)) return false;
        AccessibilityNodeInfo current = action(match.label(), match.root(), match.opening());
        return current != null && current.equals(match.target()) && current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private record Screen(AccessibilityNodeInfo browser, AccessibilityNodeInfo front) {}

    private static Screen screen(PhoneService service, int expected) {
        if (service == null) return null;
        KeyguardManager keyguard = service.getSystemService(KeyguardManager.class);
        PowerManager power = service.getSystemService(PowerManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked() || power == null || !power.isInteractive()) return null;
        List<AccessibilityWindowInfo> windows = service.getWindows();
        AccessibilityNodeInfo front = null;
        // Prefer Android's active application window over a merely focused window behind a popup.
        for (boolean active : new boolean[]{true, false}) {
            for (AccessibilityWindowInfo w : windows) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !(active ? w.isActive() : w.isFocused())) continue;
                front = w.getRoot();
                if (!kakao(front)) return null;
                break;
            }
            if (front != null) break;
        }
        if (front == null) return null;
        boolean frontWeb = scan(front, false).web;
        if (frontWeb) {
            return expected == -1 || expected == front.getWindowId() ? new Screen(front, front) : null;
        }
        // Only while opening this browser's overflow may its native popup temporarily own focus.
        // Do not inspect the content of other unfocused Kakao windows to guess where a popup came from.
        if (expected == -1) return null;
        for (AccessibilityWindowInfo w : windows) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || w.getId() != expected) continue;
            AccessibilityNodeInfo base = w.getRoot();
            if (kakao(base) && scan(base, false).web) return new Screen(base, front);
        }
        return null;
    }

    private static boolean kakao(AccessibilityNodeInfo n) { return n != null && KAKAO.contentEquals(n.getPackageName() == null ? "" : n.getPackageName()); }
    private static boolean web(AccessibilityNodeInfo n) {
        CharSequence cls = n.getClassName();
        return cls != null && ("android.webkit.WebView".contentEquals(cls) || cls.toString().endsWith(".WebView"));
    }

    private static final class Scan {
        boolean web;
        Match menu, open;
        boolean manyMenus, manyOpens;
        Match menu() { return manyMenus ? null : menu; }
        Match open() { return manyOpens ? null : open; }
        void add(Match match) {
            if (match.opening()) { if (open == null) open = match; else if (!open.target().equals(match.target())) manyOpens = true; }
            else { if (menu == null) menu = match; else if (!menu.target().equals(match.target())) manyMenus = true; }
        }
    }

    private static Scan scan(AccessibilityNodeInfo root) { return scan(root, true); }

    private static Scan scan(AccessibilityNodeInfo root, boolean readLabels) {
        Scan scan = new Scan();
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < MAX_NODES; visited++) {
            AccessibilityNodeInfo n = queue.remove();
            if (!kakao(n) || !n.isVisibleToUser()) continue;
            // An arbitrary web page can supply text or accessibility roles. Its descendants are never scanned at all.
            if (web(n)) {
                scan.web = true;
                if (!readLabels) return scan;
                continue;
            }
            if (readLabels) {
                boolean open = exact(n, OPEN);
                if (open || exact(n, MENU)) {
                    AccessibilityNodeInfo action = action(n, root, open);
                    if (action != null) scan.add(new Match(n, action, root, open));
                }
            }
            for (int i = 0; i < n.getChildCount() && queue.size() < MAX_NODES; i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        // Uninspected nodes could contain a second identically labeled control; fail closed.
        if (!queue.isEmpty()) return new Scan();
        return scan;
    }

    private static AccessibilityNodeInfo action(AccessibilityNodeInfo n, AccessibilityNodeInfo root, boolean opening) {
        for (int i = 0; i <= 2 && kakao(n) && !n.equals(root) && !web(n); i++, n = n.getParent()) {
            if (!n.isVisibleToUser() || !n.isEnabled()) return null;
            if (n.isClickable() && (opening || button(n))) return n;
        }
        return null;
    }

    private static boolean button(AccessibilityNodeInfo n) {
        CharSequence c = n.getClassName();
        return c != null && ("android.widget.Button".contentEquals(c) || "android.widget.ImageButton".contentEquals(c)
            || "android.widget.ImageView".contentEquals(c));
    }

    private static boolean exact(AccessibilityNodeInfo n, Set<String> labels) {
        return labels.contains(norm(n.getText())) || labels.contains(norm(n.getContentDescription()));
    }

    private static String norm(CharSequence text) {
        return text == null ? "" : text.toString().strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
