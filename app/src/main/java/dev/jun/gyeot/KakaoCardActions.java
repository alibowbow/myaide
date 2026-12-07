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
    static AccessibilityNodeInfo copyItem(AccessibilityNodeInfo root, boolean popupWindow) {
        if (!KakaoLinkScreen.kakao(root)) return null;
        var pending=new ArrayDeque<AccessibilityNodeInfo>(); pending.add(root);
        var hits=new LinkedHashSet<AccessibilityNodeInfo>();
        for (int i=0; !pending.isEmpty() && i<480; i++) {
            var n=pending.removeFirst();
            if (!KakaoLinkScreen.kakao(n) || n.isPassword() || n.isEditable()
                || String.valueOf(n.getClassName()).contains("WebView")) continue;
            if (!popupWindow && KakaoLinkScreen.isList(n)) continue;
            if (n.isVisibleToUser() && (COPY.contains(norm(n.getText())) || COPY.contains(norm(n.getContentDescription())))) {
                for (var button=n; button!=null && !button.equals(root) && KakaoLinkScreen.kakao(button)
                    && !KakaoLinkScreen.isList(button); button=button.getParent()) {
                    if (button.isVisibleToUser() && button.isEnabled() && button.isClickable()) { hits.add(button); break; }
                }
            }
            for (int j=0; j<n.getChildCount() && pending.size()<480; j++) {
                var child=n.getChild(j); if (child!=null) pending.add(child);
            }
        }
        return hits.size()==1 ? hits.iterator().next() : null;
    }
    static boolean perform(AccessibilityNodeInfo node, int action) {
        try { return node!=null && node.isVisibleToUser() && node.performAction(action); }
        catch (RuntimeException stale) { return false; }
    }
    static void copy(PhoneService service, KakaoLinkScreen.Card card, BooleanSupplier allowed, Runnable focus,
                     Consumer<String> done) {
        if (!allowed.getAsBoolean()) return;
        try {
            if (copyItem(KakaoChatScreen.root(service),false)!=null ||
                !perform(card.hold(),AccessibilityNodeInfo.ACTION_LONG_CLICK)) { done.accept(""); return; }
            waitMenu(service,card,allowed,focus,done,8);
        } catch (RuntimeException stale) { done.accept(""); }
    }
    private static void waitMenu(PhoneService service, KakaoLinkScreen.Card card, BooleanSupplier allowed,
                                 Runnable focus, Consumer<String> done, int remaining) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!allowed.getAsBoolean()) return;
            try {
                var root=KakaoChatScreen.root(service);
                if (!KakaoLinkScreen.kakao(root)) { done.accept(""); return; }
                boolean newWindow=root.getWindowId()!=card.window();
                var item=copyItem(root,newWindow);
                if (item!=null) {
                    var scan=new KakaoChatScreen.Scan();
                    var page=KakaoLinkScreen.read(root,scan).page();
                    if ((newWindow && scan.fields>0) || (page!=null && !card.room().isBlank() && !page.room().isBlank()
                        && !card.room().equals(page.room()))) { done.accept(""); return; }
                    long started=System.currentTimeMillis();
                    if (!perform(item,AccessibilityNodeInfo.ACTION_CLICK)) { done.accept(""); return; }
                    focus.run(); waitClip(service,card.host(),started,allowed,done,7);
                } else if (remaining>1) waitMenu(service,card,allowed,focus,done,remaining-1);
                else done.accept("");
            } catch (RuntimeException stale) { done.accept(""); }
        },150);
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
                        url=destination(item.getUri()!=null ? item.getUri().toString() : item.getText(),host);
                    }
                }
            } catch (RuntimeException unavailable) { /* Native paste stays available when clipboard access is restricted. */ }
            if (!url.isEmpty() || remaining<=1) done.accept(url);
            else waitClip(service,host,started,allowed,done,remaining-1);
        },120);
    }
    static String destination(CharSequence text,String host) {
        List<String> candidates=KakaoDeskLinks.links(text);
        if (candidates.size()!=1 || KakaoLinkScreen.homeOnly(candidates.get(0))) return "";
        String target=Uri.parse(candidates.get(0)).getHost();
        if (target==null) return "";
        String actual=canonicalHost(target), expected=canonicalHost(host);
        return actual.equals(expected) || actual.endsWith("."+expected) ? candidates.get(0) : "";
    }
    private static String canonicalHost(String host) {
        String h=host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.","");
        return h.equals("twitter.com") ? "x.com" : h;
    }
}
