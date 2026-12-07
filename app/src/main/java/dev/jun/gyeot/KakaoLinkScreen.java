package dev.jun.gyeot;

import android.graphics.Rect;
import android.net.Uri;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoChatPreview;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads local link actions in native Kakao chat rows. AI/notification content eligibility is independent. */
final class KakaoLinkScreen {
    record Card(int window, String room, Message message, String host, String title,
                AccessibilityNodeInfo click, AccessibilityNodeInfo hold) {}
    record Snapshot(KakaoChatScreen.Page page, List<String> urls, List<Card> cards) {}
    private record Item(AccessibilityNodeInfo node, AccessibilityNodeInfo list, Row row, boolean controls) {}
    private record Domain(String host, AccessibilityNodeInfo label) {}
    private static final List<String> URL_KEYS=List.of("href","link_url","linkUrl","targetUrl","target_url","url");
    private static final Snapshot EMPTY = new Snapshot(null, List.of(), List.of());
    private KakaoLinkScreen() {}

    static Snapshot read(PhoneService service, KakaoChatScreen.Scan scan) {
        if (scan != null) { scan.nodes=0; scan.lists=0; scan.texts=0; scan.fields=0; scan.photos=0; }
        try { return read(KakaoChatScreen.root(service), scan); } catch (RuntimeException changed) { return EMPTY; }
    }
    static boolean kakao(AccessibilityNodeInfo n) {
        return n != null && KakaoDeskCore.PKG.contentEquals(String.valueOf(n.getPackageName()));
    }
    static boolean isList(AccessibilityNodeInfo n) {
        String type = String.valueOf(n.getClassName()), id = id(n);
        return type.endsWith("ListView") || type.endsWith("RecyclerView") || n.getCollectionInfo() != null
            || id.matches("(?:chat|chatting|conversation|message|messages)_(?:list|recycler|list_view|recycler_view)");
    }
    static String id(AccessibilityNodeInfo n) {
        String s = n.getViewIdResourceName();
        return s == null ? "" : s.substring(s.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }
    private static boolean preview(String id) {
        return id.contains("scrap") || id.contains("opengraph") || id.contains("open_graph")
            || id.contains("link_preview") || id.startsWith("og_");
    }
    private static boolean blocked(String id) {
        return id.matches(".*(?:profile|avatar|toolbar|composer|chat_input|edit_text|notice|banner|search_bar|share_button|forward_button).*");
    }
    static boolean homeOnly(String url) {
        Uri u=Uri.parse(url);
        return (u.getEncodedPath()==null || u.getEncodedPath().isEmpty() || u.getEncodedPath().equals("/"))
            && u.getEncodedQuery()==null && u.getEncodedFragment()==null;
    }
    private static boolean action(AccessibilityNodeInfo n, boolean hold) {
        int act = hold ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK;
        return n.isEnabled() && ((hold ? n.isLongClickable() : n.isClickable()) || n.getActionList().stream().anyMatch(a -> a.getId()==act));
    }
    private static AccessibilityNodeInfo target(AccessibilityNodeInfo n, AccessibilityNodeInfo row, boolean hold) {
        for (int i=0; n!=null && i<12 && kakao(n) && !isList(n) && !blocked(id(n)); i++,n=n.getParent()) {
            if (action(n,hold)) return n;
            if (n.equals(row)) break;
        }
        return null;
    }
    private static final class Row {
        final AccessibilityNodeInfo root, list;
        final Set<String> urls = new LinkedHashSet<>();
        final Map<String,Domain> domains = new LinkedHashMap<>();
        final Set<String> captions = new LinkedHashSet<>();
        final int top; int index = -1; boolean cardView, messageView, photoView;
        String previous = "";
        Row(AccessibilityNodeInfo n, AccessibilityNodeInfo list, int top) { root=n; this.list=list; this.top=top; }
        void text(AccessibilityNodeInfo node, CharSequence raw) {
            if (raw==null || raw.length()==0) return;
            String text=raw.toString().strip();
            if (text.isEmpty()) return;
            var links=KakaoDeskLinks.links(raw);
            // Some virtual layouts publish the wrapped query on the immediately following text node.
            if (previous.endsWith("=") && text.matches("[A-Za-z0-9%_.~+-]+&[A-Za-z0-9_.~-]+=\\S+")) {
                for (String prefix : KakaoDeskLinks.links(previous)) if (prefix.endsWith("=") && urls.contains(prefix)) {
                    var joined=KakaoDeskLinks.links(prefix+"\n"+text);
                    if (joined.size()==1 && joined.get(0).equals(prefix+text)) { urls.remove(prefix); urls.add(joined.get(0)); }
                }
            }
            previous=text;
            if ((links.isEmpty() || (text.contains(" ") && text.length() > 12 && links.stream().allMatch(KakaoLinkScreen::homeOnly))) && !text.matches("(?:오[전후]\\s*)?[0-9:]+|사진(?: [0-9]+장)?|링크|공유")) captions.add(text);
            for (String url : links) {
                String host=Uri.parse(url).getHost();
                if (homeOnly(url) && (cardView || !text.toLowerCase(Locale.ROOT).contains("://"))) {
                    if (host!=null) domains.putIfAbsent(host.toLowerCase(Locale.ROOT),new Domain(host,node));
                } else urls.add(url);
            }
        }
        String title() {
            return captions.stream().filter(s -> s.contains("에서 ") || s.length()>8).findFirst().orElse(captions.stream().findFirst().orElse("링크 카드"));
        }
    }
    static Snapshot read(AccessibilityNodeInfo root, KakaoChatScreen.Scan scan) {
        if (!kakao(root)) return EMPTY;
        Rect window=new Rect(); root.getBoundsInScreen(window);
        List<Row> rows=new ArrayList<>(); var queue=new ArrayDeque<Item>(); queue.add(new Item(root,null,null,false));
        String room=root.getPaneTitle()==null?"":root.getPaneTitle().toString().strip();
        boolean composer=false, roomMarker=!room.isEmpty();
        for (int visits=0; !queue.isEmpty() && visits<900; visits++) {
            Item frame=queue.removeFirst(); var n=frame.node(); if (!kakao(n) || n.isPassword()) continue;
            String key=id(n), type=String.valueOf(n.getClassName());
            if (type.contains("WebView")) continue;
            if (scan!=null) scan.nodes++;
            if (n.isEditable() || type.endsWith("EditText") || key.matches("(?:message|chat)_edit(_text)?")) {
                if (n.isVisibleToUser() && frame.list()==null) { composer=true; if (scan!=null) scan.fields++; }
                continue;
            }
            if (key.matches("(?:toolbar_title|action_?bar_title|room_title|chat_?room_(?:name|title)|chat_title|title)") && frame.list()==null && n.getText()!=null) {
                room=n.getText().toString().strip(); roomMarker=!room.isEmpty();
            }
            // Inspect toolbar/composer descendants only for structural markers. Their text is never a link candidate.
            boolean controls=frame.controls() || (frame.list()==null && (key.contains("toolbar") || key.contains("composer") || key.contains("chat_input")));
            if (!controls && blocked(key)) continue;
            var list=frame.list(); Row row=frame.row();
            Rect box=new Rect(); n.getBoundsInScreen(box);
            boolean visible=n.isVisibleToUser() && !box.isEmpty() && Rect.intersects(window,box);
            if (!controls && list==null && isList(n)) {
                list=n; row=null; if (scan!=null) scan.lists++;
            } else if (!controls) {
                boolean message=KakaoChatPreview.messageId(n.getViewIdResourceName());
                if (row==null && (list!=null || preview(key) || message || (visible && !n.equals(root) &&
                    (n.isClickable() || n.isLongClickable() || n.getText()!=null || n.getContentDescription()!=null)))) {
                    row=new Row(n,list,box.top); rows.add(row);
                }
                if (row!=null) {
                    row.cardView |= preview(key); row.messageView |= message;
                    if (visible && KakaoDeskPhoto.attachment(type,n.getViewIdResourceName(),n.getContentDescription())) row.photoView=true;
                    if (n.getCollectionItemInfo()!=null) row.index=n.getCollectionItemInfo().getRowIndex();
                    if (visible) {
                        row.text(n,n.getText()); row.text(n,n.getContentDescription());
                        if (preview(key) || message) {
                            for (String name : URL_KEYS) {
                                Object value=n.getExtras().get(name);
                                if (value instanceof String || value instanceof Uri) {
                                    String address=value.toString();
                                    if (!homeOnly(address)) KakaoDeskLinks.add(row.urls,address);
                                }
                            }
                        }
                    }
                }
            }
            for (int i=n.getChildCount()-1; i>=0 && queue.size()<900; i--) {
                var child=n.getChild(i); if (child!=null) queue.addFirst(new Item(child,list,row,controls));
            }
        }
        var urls=new LinkedHashSet<String>(); var cards=new ArrayList<Card>(); var messages=new ArrayList<Message>();
        rows.sort(Comparator.comparingInt(r -> r.top));
        AccessibilityNodeInfo timeline=null; boolean multiple=false;
        for (Row r : rows) {
            if (!composer && !r.cardView && !(roomMarker && r.list!=null) && !r.messageView) continue;
            if (r.list==null && !r.messageView && !r.cardView && (!composer || !roomMarker)) continue;
            if (r.urls.isEmpty() && r.domains.isEmpty() && (r.list==null || (r.captions.isEmpty() && !r.photoView))) continue;
            String title=r.photoView && r.captions.isEmpty() ? "사진" : r.title();
            var message=new Message(r.index, title + "\n" + String.join(" ",r.domains.keySet()), "", List.copyOf(r.urls));
            if (r.list!=null) {
                if (timeline!=null && !timeline.equals(r.list)) multiple=true;
                timeline=r.list; messages.add(message);
            }
            urls.addAll(r.urls);
            for (Domain d : r.domains.values()) {
                if (r.urls.stream().anyMatch(url -> d.host().equalsIgnoreCase(Uri.parse(url).getHost()))) continue;
                cards.add(new Card(root.getWindowId(),room,message,d.host(),KakaoDeskCore.clean(title,90),
                    target(d.label(),r.root,false),target(d.label(),r.root,true)));
            }
        }
        if (scan!=null) scan.texts=messages.size();
        var page = timeline==null || multiple || messages.isEmpty() ? null : new KakaoChatScreen.Page(root.getWindowId(),room,timeline,messages,List.copyOf(urls),List.of());
        return new Snapshot(page,List.copyOf(urls),List.copyOf(cards));
    }
    /** Rebind the action to a single, still-visible source card before sending a native tap. */
    static Card match(Card old, List<Card> now) {
        Card hit=null;
        for (Card c : now) if (old.window()==c.window() && old.room().equals(c.room()) && old.host().equalsIgnoreCase(c.host())
            && old.message().equals(c.message()) && (!old.room().isBlank() ||
                (old.click()!=null && old.click().equals(c.click())) || (old.hold()!=null && old.hold().equals(c.hold())))) {
            if (hit!=null) return null; hit=c;
        }
        return hit;
    }
}
