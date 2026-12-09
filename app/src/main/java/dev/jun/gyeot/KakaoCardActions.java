package dev.jun.gyeot;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Follows only the selected native card and Kakao's explicit link-copy menu item. */
final class KakaoCardActions {
    private static final Set<String> COPY = Set.of("링크 복사", "링크 주소 복사", "주소 복사", "url 복사",
        "url 주소 복사", "copy link", "copy link address", "copy url");
    private KakaoCardActions() {}

    private static String norm(CharSequence s) {
        return s == null ? "" : s.toString().strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
    private static final Set<String> SIBLING=Set.of("답장","전달","공유","나에게","삭제","공지","답장하기","전달하기","reply","forward","share","delete");
    private record Entry(AccessibilityNodeInfo node,boolean menu) {}
    private static boolean menuId(AccessibilityNodeInfo n) {
        return KakaoLinkScreen.id(n).matches(".*(?:context_menu|contextmenu|popup|bottom_sheet|action_sheet|message_menu|menu_list|menu_item|action_menu).*")
            || String.valueOf(n.getClassName()).matches(".*(?:PopupWindow|Dialog|MenuView)$");
    }
    /** A menu is frequently an ordinary RecyclerView in the existing chat window. Never treat message text as a command. */
    private static boolean menuItems(AccessibilityNodeInfo root) {
        var nodes=new ArrayDeque<AccessibilityNodeInfo>(); nodes.add(root);
        var siblings=new LinkedHashSet<String>(); boolean copy=false;
        for (int i=0; !nodes.isEmpty() && i<90;i++) {
            var n=nodes.removeFirst();
            if (!KakaoLinkScreen.kakao(n) || n.isEditable() || n.isPassword() || KakaoTimeline.named(n)
                || dev.jun.gyeot.core.KakaoChatPreview.messageId(n.getViewIdResourceName()) || String.valueOf(n.getClassName()).contains("WebView")) continue;
            if (n.isVisibleToUser()) for (String label:List.of(norm(n.getText()),norm(n.getContentDescription()))) {
                if (COPY.contains(label) || label.equals("복사") || label.equals("copy")) copy=true;
                if (SIBLING.contains(label)) siblings.add(label);
            }
            for (int j=0;j<n.getChildCount() && nodes.size()<90;j++) { var child=n.getChild(j); if (child!=null) nodes.add(child); }
        }
        return copy && siblings.size()>=2;
    }
    static AccessibilityNodeInfo copyItem(AccessibilityNodeInfo root, boolean popupWindow) {
        if (!KakaoLinkScreen.kakao(root)) return null;
        var pending=new ArrayDeque<Entry>(); pending.add(new Entry(root,false));
        var explicit=new LinkedHashSet<AccessibilityNodeInfo>(); var plain=new LinkedHashSet<AccessibilityNodeInfo>();
        for (int i=0; !pending.isEmpty() && i<480; i++) {
            var entry=pending.removeFirst(); var n=entry.node();
            if (!KakaoLinkScreen.kakao(n) || n.isPassword() || n.isEditable() || KakaoTimeline.named(n)
                || String.valueOf(n.getClassName()).contains("WebView") || dev.jun.gyeot.core.KakaoChatPreview.messageId(n.getViewIdResourceName())) continue;
            boolean menu=entry.menu() || menuId(n);
            if (!menu && (KakaoLinkScreen.isList(n) || (popupWindow && n.equals(root)))) menu=menuItems(n);
            if (KakaoLinkScreen.isList(n) && !menu && !popupWindow) continue;
            String value=norm(n.getText()), desc=norm(n.getContentDescription());
            boolean specific=COPY.contains(value) || COPY.contains(desc);
            boolean generic=Set.of("복사","copy").contains(value) || Set.of("복사","copy").contains(desc);
            if (generic && !menu) {
                var parent=n.getParent();
                for (int levels=0; parent!=null && !parent.equals(root) && levels<4; levels++,parent=parent.getParent()) {
                    if (KakaoTimeline.named(parent) || dev.jun.gyeot.core.KakaoChatPreview.messageId(parent.getViewIdResourceName())) break;
                    if (menuItems(parent)) { menu=true; break; }
                }
            }
            if (n.isVisibleToUser() && (specific || (generic && menu))) {
                for (var button=n; button!=null && !button.equals(root) && KakaoLinkScreen.kakao(button) && !KakaoLinkScreen.isList(button);button=button.getParent()) {
                    if (button.isVisibleToUser() && button.isEnabled() && button.isClickable()) { (specific?explicit:plain).add(button); break; }
                }
            }
            for (int j=0;j<n.getChildCount() && pending.size()<480;j++) { var child=n.getChild(j); if (child!=null) pending.add(new Entry(child,menu)); }
        }
        var hits=explicit.isEmpty()?plain:explicit;
        return hits.size()==1?hits.iterator().next():null;
    }
    static boolean perform(AccessibilityNodeInfo node, int action) {
        try { return node!=null && node.isVisibleToUser() && node.performAction(action); }
        catch (RuntimeException stale) { return false; }
    }
    static void copy(PhoneService service, KakaoLinkScreen.Card card, BooleanSupplier allowed, Runnable focus,
                     Consumer<String> done) {
        if (!allowed.getAsBoolean()) return;
        try {
            var root=KakaoChatScreen.conversationRoot(service);
            var scan=new KakaoChatScreen.Scan();
            var current=KakaoLinkScreen.read(root,scan);
            var area=current.page()==null?scan.editorPane:current.page().list();
            var target=KakaoLinkScreen.match(card,current.cards());
            if (area==null || target==null || copyItem(KakaoChatScreen.root(service),false)!=null ||
                !perform(target.hold(),AccessibilityNodeInfo.ACTION_LONG_CLICK)) { done.accept(""); return; }
            waitMenu(service,card.window(),card.room(),card.host(),KakaoChatScreen.bounds(area),allowed,focus,done,14);
        } catch (RuntimeException stale) { done.accept(""); }
    }
    static void pick(PhoneService service,BooleanSupplier allowed,Runnable focus,Consumer<String> done) {
        if (!allowed.getAsBoolean()) return;
        try {
            var root=KakaoChatScreen.conversationRoot(service);
            if (!KakaoLinkScreen.kakao(root) || copyItem(root,false)!=null) { done.accept(""); return; }
            var scan=new KakaoChatScreen.Scan();
            var page=KakaoLinkScreen.read(root,scan).page();
            var area=page==null?scan.editorPane:page.list();
            if (area==null) { done.accept(""); return; }
            waitMenu(service,root.getWindowId(),page==null?"":page.room(),"",KakaoChatScreen.bounds(area),allowed,focus,done,100);
        } catch (RuntimeException gone) { done.accept(""); }
    }
    private static void waitMenu(PhoneService service,int window,String room,String host,android.graphics.Rect pane,BooleanSupplier allowed,
                                 Runnable focus, Consumer<String> done, int remaining) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!allowed.getAsBoolean()) return;
            try {
                var root=KakaoChatScreen.root(service);
                if (!KakaoLinkScreen.kakao(root)) { done.accept(""); return; }
                boolean newWindow=root.getWindowId()!=window;
                var item=copyItem(root,newWindow);
                if (item!=null) {
                    var button=KakaoChatScreen.bounds(item);
                    if (button.isEmpty() || button.centerX()<pane.left || button.centerX()>=pane.right) { done.accept(""); return; }
                    var scan=new KakaoChatScreen.Scan();
                    var page=KakaoLinkScreen.read(root,scan).page();
                    if ((newWindow && scan.fields>0) || (page!=null && !room.isBlank() && !page.room().isBlank()
                        && !room.equals(page.room()))) { done.accept(""); return; }
                    long started=System.currentTimeMillis();
                    if (!perform(item,AccessibilityNodeInfo.ACTION_CLICK)) { done.accept(""); return; }
                    focus.run(); waitClip(service,host,started,allowed,done,10);
                } else if (remaining>1) waitMenu(service,window,room,host,pane,allowed,focus,done,remaining-1);
                else done.accept("");
            } catch (RuntimeException stale) { done.accept(""); }
        },240);
    }
    private static void waitClip(PhoneService service,String host,long started,BooleanSupplier allowed,
                                 Consumer<String> done,int remaining) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!allowed.getAsBoolean()) return;
            String url="";
            try {
                var clipboard=service.getSystemService(ClipboardManager.class);
                var description=clipboard==null?null:clipboard.getPrimaryClipDescription();
                if (description!=null && description.getTimestamp()>=started) {
                    ClipData clip=clipboard.getPrimaryClip();
                    if (clip!=null && clip.getDescription().getTimestamp()>=started && clip.getItemCount()==1) {
                        var item=clip.getItemAt(0);
                        url=destination(KakaoDeskLinks.clipLinks(item),host);
                    }
                }
            } catch (RuntimeException unavailable) { /* Native paste stays available when clipboard access is restricted. */ }
            if (!url.isEmpty() || remaining<=1) done.accept(url);
            else waitClip(service,host,started,allowed,done,remaining-1);
        },120);
    }
    static String destination(CharSequence text,String host) {
        return destination(KakaoDeskLinks.links(text),host);
    }
    private static String destination(List<String> candidates,String host) {
        if (candidates.size()!=1 || KakaoLinkScreen.homeOnly(candidates.get(0))) return "";
        String target=Uri.parse(candidates.get(0)).getHost();
        if (target==null) return "";
        String actual=canonicalHost(target), expected=canonicalHost(host);
        return expected.isBlank() || actual.equals(expected) || actual.endsWith("."+expected) ? candidates.get(0) : "";
    }
    private static String canonicalHost(String host) {
        String h=host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.","");
        return h.equals("twitter.com") ? "x.com" : h;
    }
}
