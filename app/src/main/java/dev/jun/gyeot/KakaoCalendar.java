package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Opens the native chat search calendar. It never clicks a day or a chat bubble for the user. */
final class KakaoCalendar {
    private KakaoCalendar() {}
    static boolean control(boolean calendar, String id, String label) {
        String name = id == null ? "" : id.substring(id.lastIndexOf('/')+1).toLowerCase(Locale.ROOT);
        String text = label == null ? "" : label.strip().replaceAll("\\s+","").toLowerCase(Locale.ROOT);
        return calendar ? Set.of("달력","달력보기","날짜로이동","날짜검색","날짜선택","calendar","searchbydate").contains(text)
            || name.matches("(?:btn_|button_|menu_|action_|search_)?(?:calendar|search_calendar|search_by_date|date_search)(?:_button|_btn|_icon)?")
            : Set.of("검색","대화검색","대화내용검색","채팅방검색","search","searchchat").contains(text)
            || name.matches("(?:btn_|button_|menu_|action_|toolbar_)(?:chat_)?search(?:_button|_btn|_icon)?");
    }
    static AccessibilityNodeInfo button(AccessibilityNodeInfo root, boolean calendar) {
        if (root == null || !KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()))) return null;
        var queue = new ArrayDeque<AccessibilityNodeInfo>(); queue.add(root);
        var bounds = new Rect(); root.getBoundsInScreen(bounds);
        AccessibilityNodeInfo match = null;
        for (int scanned = 0; !queue.isEmpty() && scanned < 300; scanned++) {
            var n = queue.removeFirst(); String type = String.valueOf(n.getClassName());
            if (!n.isVisibleToUser() || !KakaoDeskCore.PKG.equals(String.valueOf(n.getPackageName())) || n.isEditable() || n.isPassword()
                || type.endsWith("ListView") || type.endsWith("RecyclerView") || type.contains("WebView")) continue;
            var box = new Rect(); n.getBoundsInScreen(box);
            if (!box.isEmpty() && (calendar || box.centerY() < bounds.top + bounds.height()/3) && (control(calendar,n.getViewIdResourceName(),String.valueOf(n.getContentDescription()))
                || control(calendar,null,String.valueOf(n.getText())))) {
                var b=n;
                for (int parent=0; b!=null && parent<3 && !b.isClickable(); parent++) b=b.getParent();
                if (b!=null && b.isClickable() && b.isEnabled()) { if (match!=null && !match.equals(b)) return null; match=b; }
            }
            for (int i=0; i<n.getChildCount() && queue.size()<300; i++) { var child=n.getChild(i); if (child!=null) queue.addLast(child); }
        }
        return match;
    }
    static void open(PhoneService service, BooleanSupplier active, Consumer<Boolean> done) {
        if (!active.getAsBoolean()) { done.accept(false); return; }
        try {
            var root = KakaoChatScreen.root(service);
            if (KakaoChatScreen.read(root,null,true) == null) { done.accept(false); return; }
            var calendar = button(root,true);
            if (calendar != null) { done.accept(calendar.performAction(AccessibilityNodeInfo.ACTION_CLICK)); return; }
            var search = button(root,false);
            if (search == null || !search.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { done.accept(false); return; }
            await(service,root.getWindowId(),active,done,6);
        } catch (RuntimeException unavailable) { done.accept(false); }
    }
    private static void await(PhoneService service,int window,BooleanSupplier active,Consumer<Boolean> done,int left) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!active.getAsBoolean()) { done.accept(false); return; }
            try {
                var root = KakaoChatScreen.root(service);
                if (root == null || root.getWindowId()!=window) { done.accept(false); return; }
                var button = button(root,true);
                if (button != null) done.accept(button.performAction(AccessibilityNodeInfo.ACTION_CLICK));
                else if (left > 1) await(service,window,active,done,left-1);
                else done.accept(false);
            } catch (RuntimeException gone) { done.accept(false); }
        },180);
    }
}
