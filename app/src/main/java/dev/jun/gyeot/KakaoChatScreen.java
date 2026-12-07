package dev.jun.gyeot;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import dev.jun.gyeot.core.KakaoChatPreview;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Reads the current KakaoTalk conversation only after a user tap, with no screenshot or OCR. */
final class KakaoChatScreen {
    private KakaoChatScreen() {}
    private record Node(AccessibilityNodeInfo value, boolean chatList) {}
    private record Found(int top, String words) {}
    static List<String> preview(PhoneService service) {
        try {
            for (var w : service.getWindows()) {
                if (!w.isFocused() || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                return read(w.getRoot());
            }
            return read(service.getRootInActiveWindow());
        } catch (RuntimeException unavailable) { return List.of(); }
    }
    static List<String> read(AccessibilityNodeInfo root) {
        if (root == null || !KakaoDeskCore.PKG.contentEquals(root.getPackageName() == null ? "" : root.getPackageName())) return List.of();
        ArrayDeque<Node> queue = new ArrayDeque<>(); queue.add(new Node(root, false));
        List<Found> visible = new ArrayList<>();
        boolean composer = false;
        Rect window = new Rect(); root.getBoundsInScreen(window);
        for (int scans = 0; !queue.isEmpty() && scans < 600; scans++) {
            Node item = queue.removeFirst(); AccessibilityNodeInfo n = item.value();
            String type = String.valueOf(n.getClassName());
            if (type.contains("WebView") || n.isPassword()) return List.of();
            if (!n.isVisibleToUser()) continue;
            Rect at = new Rect(); n.getBoundsInScreen(at);
            boolean list = item.chatList() || type.endsWith("RecyclerView") || type.endsWith("ListView");
            if (!list && (n.isEditable() || type.endsWith("EditText")) && !at.isEmpty() && at.centerY() >= window.centerY()) composer = true;
            String id = n.getViewIdResourceName();
            if (list && !n.isEditable() && n.getText() != null && !at.isEmpty() && Rect.intersects(at, window) && KakaoChatPreview.messageId(id))
                visible.add(new Found(at.top, n.getText().toString()));
            for (int i = 0; i < n.getChildCount() && queue.size() < 600; i++) {
                AccessibilityNodeInfo c = n.getChild(i); if (c != null) queue.addLast(new Node(c, list));
            }
        }
        if (!composer) return List.of();
        visible.sort(Comparator.comparingInt(Found::top));
        // Keep the latest visible portion, while preserving top-to-bottom order.
        return KakaoChatPreview.safeLines(visible.subList(Math.max(0, visible.size() - 14), visible.size()).stream().map(Found::words).toList());
    }
}
