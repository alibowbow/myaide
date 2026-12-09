package dev.jun.gyeot;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;
import java.util.Map;

/** The chat transcript can sit next to accessory lists or inside a pager on unfolded devices. */
final class KakaoTimeline {
    private KakaoTimeline() {}
    static boolean named(AccessibilityNodeInfo n) {
        String id=KakaoLinkScreen.id(n);
        return id.matches("(?:list_)?(?:chat|chatting|chatroom|chat_room|conversation|message|messages)(?:_(?:message|messages))?_(?:list|recycler)(?:_?view)?|list_(?:chat|messages)|chatlog_list");
    }
    static boolean auxiliary(AccessibilityNodeInfo n) {
        String id=KakaoLinkScreen.id(n);
        return id.matches(".*(?:chat_room_list|chatroom_list|room_list|friend|recommend|emoticon|sticker|profile|reaction|suggest|notice|banner|drawer|toolbar|quick_reply|search_result|attachment_list).*") && !id.contains("message_list");
    }
    /** Unlike chat_list, these IDs specifically identify messages rather than the directory of rooms. */
    static boolean messageList(AccessibilityNodeInfo n) {
        String key=KakaoLinkScreen.id(n);
        return key.equals("chatlog_list") || named(n) && key.contains("message");
    }
    static AccessibilityNodeInfo container(AccessibilityNodeInfo node,AccessibilityNodeInfo inherited) {
        if (!KakaoLinkScreen.isList(node)) return inherited;
        if (inherited==null || auxiliary(node) || named(node)) return node;
        // A generic pager may be a collection too. Prefer a concrete transcript RecyclerView inside it.
        return String.valueOf(inherited.getClassName()).contains("Pager") ? node : inherited;
    }
    static String roomName(AccessibilityNodeInfo n,Rect window,boolean inList) {
        if (inList || n.isEditable() || n.isPassword() || !n.isVisibleToUser()) return "";
        String id=KakaoLinkScreen.id(n);
        if (!id.matches("title|title_text|(?:toolbar|action_?bar|room|chat(?:_?room)?|chatting|header)_(?:title|title_text|name)|(?:toolbar|action_?bar)_(?:chat_?)?room_name")) return "";
        var box=new Rect(); n.getBoundsInScreen(box);
        if (box.isEmpty() || box.centerY()>window.top+window.height()/3) return "";
        CharSequence value=n.getText();
        if (value==null || value.toString().isBlank()) value=n.getContentDescription();
        return value==null?"":value.toString().strip();
    }
    static boolean aboveInput(Rect list, Rect input) {
        int overlap=Math.min(list.right,input.right)-Math.max(list.left,input.left);
        return !list.isEmpty() && list.top<input.top && list.bottom<=input.centerY()+input.height()
            && overlap>0 && overlap*2>=Math.min(list.width(),input.width())
            && input.centerX()>=list.left && input.centerX()<list.right;
    }
    static AccessibilityNodeInfo best(Map<AccessibilityNodeInfo,Integer> evidence) {
        AccessibilityNodeInfo best=null; int score=0; boolean tie=false;
        for (var entry:evidence.entrySet()) {
            var list=entry.getKey(); if (auxiliary(list)) continue;
            int weight=entry.getValue()+(named(list)?1000:0);
            if (weight>score) { best=list; score=weight; tie=false; }
            else if (weight==score) tie=true;
        }
        return tie?null:best;
    }
    static boolean hasScroll(AccessibilityNodeInfo n,int action) {
        return n.getActionList().stream().anyMatch(a->a.getId()==action);
    }
    static int scrollAction(AccessibilityNodeInfo n,int action) {
        if (hasScroll(n,action)) return action;
        int directional=action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId() :
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId();
        return hasScroll(n,directional)?directional:0;
    }
}
