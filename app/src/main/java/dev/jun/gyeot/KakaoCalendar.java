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
        return calendar ? CALENDAR.contains(text)
            || name.matches("(?:btn_|button_|menu_|action_|search_|iv_|img_)?(?:calendar|search_calendar|search_by_date|date_search|date_picker|calendar_view)(?:_button|_btn|_icon|_image)?")
            : SEARCH.contains(text)
            || name.matches("(?:btn_|button_|menu_|action_|toolbar_|iv_|img_)?(?:chat_|room_|chatroom_)?search(?:_button|_btn|_icon|_image|_menu)?");
    }
    // Labels KakaoTalk and Android use for these two buttons. Whole labels only: "달력 사진" is a picture, not the button.
    private static final Set<String> CALENDAR = Set.of("달력","달력보기","달력열기","달력으로이동","날짜","날짜로이동","날짜이동","날짜검색",
        "날짜로검색","날짜로찾기","날짜선택","날짜선택하기","캘린더","calendar","searchbydate","datepicker");
    private static final Set<String> SEARCH = Set.of("검색","검색하기","대화검색","대화내용검색","대화방검색","채팅검색","채팅방검색","채팅방내검색",
        "대화내검색","채팅내용검색","메시지검색","돋보기","search","searchchat","searchinchat","searchmessages");
    /** Why "카톡 달력 열기" did not open it: this app's fixed words for the use log. */
    static final String NOT_ROOM = "채팅방 화면 아님", NO_SEARCH = "검색 버튼 없음", NO_PRESS = "검색 버튼이 눌리지 않음",
        NO_CALENDAR = "검색 화면에 달력 버튼 없음", LEFT = "카톡 화면이 바뀜", STOPPED = "중지";
    record Outcome(boolean ok, String why) {
        static Outcome done() { return new Outcome(true, ""); }
        static Outcome failed(String why) { return new Outcome(false, why); }
    }
    static AccessibilityNodeInfo button(AccessibilityNodeInfo root, boolean calendar) { return button(root, calendar, null); }
    /** {@code ids}, when given, collects the view id names of the clickable controls seen: KakaoTalk's structure for the log. */
    static AccessibilityNodeInfo button(AccessibilityNodeInfo root, boolean calendar, KakaoChatScreen.Scan ids) {
        if (root == null || !KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()))) return null;
        var queue = new ArrayDeque<AccessibilityNodeInfo>(); queue.add(root);
        var bounds = new Rect(); root.getBoundsInScreen(bounds);
        AccessibilityNodeInfo match = null;
        for (int scanned = 0; !queue.isEmpty() && scanned < 300; scanned++) {
            var n = queue.removeFirst(); String type = String.valueOf(n.getClassName());
            if (!n.isVisibleToUser() || !KakaoDeskCore.PKG.equals(String.valueOf(n.getPackageName())) || n.isEditable() || n.isPassword()
                || type.endsWith("ListView") || type.endsWith("RecyclerView") || type.contains("WebView")) continue;
            var box = new Rect(); n.getBoundsInScreen(box);
            if (ids != null && !box.isEmpty() && n.isClickable() && (calendar || box.centerY() < bounds.top + bounds.height()/3)) ids.head(n);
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
    static void open(PhoneService service, BooleanSupplier active, Consumer<Outcome> done) {
        open(() -> KakaoChatScreen.root(service), active, done);
    }
    static void open(java.util.function.Supplier<AccessibilityNodeInfo> screen, BooleanSupplier active, Consumer<Outcome> done) {
        if (!active.getAsBoolean()) { done.accept(Outcome.failed(STOPPED)); return; }
        var ids = new KakaoChatScreen.Scan();
        try {
            var root = screen.get();
            if (KakaoChatScreen.read(root,null,true) == null) { done.accept(Outcome.failed(NOT_ROOM)); return; }
            var calendar = button(root,true,ids);
            if (calendar != null) { done.accept(pressed(calendar, NO_CALENDAR, ids)); return; }
            var search = button(root,false,ids);
            if (search == null) { done.accept(Outcome.failed(why(NO_SEARCH, ids))); return; }
            if (!search.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { done.accept(Outcome.failed(NO_PRESS)); return; }
            await(screen,active,done,ids,10);
        } catch (RuntimeException unavailable) { done.accept(Outcome.failed(LEFT)); }
    }
    private static Outcome pressed(AccessibilityNodeInfo button, String why, KakaoChatScreen.Scan ids) {
        return button.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? Outcome.done() : Outcome.failed(why(why, ids));
    }
    private static String why(String reason, KakaoChatScreen.Scan ids) {
        return ids.headIds.isEmpty() ? reason : reason + " · 버튼 id " + String.join(",", ids.headIds);
    }
    // Kakao may open its chat search as a screen of its own: any KakaoTalk window that shows the calendar button is the one.
    private static void await(java.util.function.Supplier<AccessibilityNodeInfo> screen,BooleanSupplier active,Consumer<Outcome> done,
                              KakaoChatScreen.Scan ids,int left) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!active.getAsBoolean()) { done.accept(Outcome.failed(STOPPED)); return; }
            try {
                var root = screen.get();
                if (root == null || !KakaoDeskCore.PKG.equals(String.valueOf(root.getPackageName()))) { done.accept(Outcome.failed(LEFT)); return; }
                ids.headIds.clear();
                var button = button(root,true,ids);
                if (button != null) done.accept(pressed(button, NO_CALENDAR, ids));
                else if (left > 1) await(screen,active,done,ids,left-1);
                else done.accept(Outcome.failed(why(NO_CALENDAR, ids)));
            } catch (RuntimeException gone) { done.accept(Outcome.failed(LEFT)); }
        },200);
    }
}
