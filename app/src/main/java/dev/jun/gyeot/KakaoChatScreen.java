package dev.jun.gyeot;

import android.graphics.Rect;
import dev.jun.gyeot.KakaoDeskLog.State;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import dev.jun.gyeot.core.KakaoChatPreview;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.KakaoRoomGuess;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Reads the open Kakao conversation on a user tap. Each page belongs to the same room and message list. */
final class KakaoChatScreen {
    private KakaoChatScreen() {}
    /** list: the transcript-like container a node belongs to; nearest: the closest list above it, which may be a grid inside a row. */
    private record Node(AccessibilityNodeInfo value, AccessibilityNodeInfo list, int row, AccessibilityNodeInfo nearest) {}
    private record Bubble(AccessibilityNodeInfo list, int top, Message message) {}
    private record Stamp(AccessibilityNodeInfo list,int top, java.time.LocalDate date) {}
    /** bounds: inside the Kakao window (its own capture); screen: on the display (화면 보기's capture, the desk hidden). */
    record Photo(Message message, Rect bounds, Rect screen) {
        Photo(Message message, Rect bounds) { this(message, bounds, new Rect(bounds)); }
    }
    /** A photo seen in some list, before it is known which list is the transcript. */
    private record Seen(Photo photo, AccessibilityNodeInfo list, int top) {}
    record Page(int window, String room, AccessibilityNodeInfo list, List<Message> messages, List<String> links, List<Photo> photos, List<java.time.LocalDate> dates) {
        Page(int window, String room, AccessibilityNodeInfo list, List<Message> messages, List<String> links, List<Photo> photos) {
            this(window, room, list, messages, links, photos, java.util.Collections.nCopies(messages.size(), null));
        }
        /**
         * Same window, same transcript list and the same title. With no title at all the list itself is the room: Kakao opens
         * another room as another screen, so its list is another node (준의 기록: "방 이름 없음" stopped every read before).
         */
        boolean sameRoom(Page other) {
            return other != null && room.equals(other.room) && window == other.window && list.equals(other.list);
        }
        boolean can(int action) {
            if (action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                return KakaoTimeline.scrollAction(list,action)!=0;
            return KakaoTimeline.hasScroll(list,action);
        }
        boolean scroll(int action) {
            Bundle args = new Bundle();
            if (android.os.Build.VERSION.SDK_INT >= 35)
                args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_SCROLL_AMOUNT_FLOAT, 0.7f);
            int supported=KakaoTimeline.scrollAction(list,action);
            return supported!=0 && list.performAction(supported,args);
        }
        boolean position(int row) {
            if (row < 0 || !can(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId())) return false;
            Bundle args = new Bundle(); args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, row);
            return list.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId(), args);
        }
    }

    /**
     * The window the desk reads: KakaoTalk's (active, else focused, else the top one), then as before the active application
     * window, the focused one, the top one. With KakaoTalk on one half of a split screen the other half may be active (준의 녹화,
     * "톡이 사라져 자꾸"): the desk stays over KakaoTalk and reads KakaoTalk, not the app beside it.
     */
    static AccessibilityNodeInfo root(PhoneService service) {
        AccessibilityNodeInfo active = null, focused = null, top = null, kakaoFocused = null, kakaoTop = null;
        for (var w : service.getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            var r = w.getRoot();
            if (r == null) continue;
            boolean kakao = r.getPackageName() != null && KakaoDeskCore.PKG.contentEquals(r.getPackageName());
            if (kakao && w.isActive()) return r;
            if (kakao && w.isFocused() && kakaoFocused == null) kakaoFocused = r;
            if (kakao && kakaoTop == null) kakaoTop = r;
            if (w.isActive() && active == null) active = r;
            if (w.isFocused() && focused == null) focused = r;
            if (top == null) top = r;
        }
        if (kakaoFocused != null) return kakaoFocused;
        if (kakaoTop != null) return kakaoTop;
        if (active != null) return active;
        if (focused != null) return focused;
        return top == null ? service.getRootInActiveWindow() : top;
    }
    static Rect bounds(AccessibilityNodeInfo node) {
        Rect box=new Rect(); node.getBoundsInScreen(box); return box;
    }

    /** Two Kakao activities may be visible together. Focus can belong to the room directory. */
    static AccessibilityNodeInfo conversationRoot(PhoneService service) {
        var first=root(service);
        if (!KakaoLinkScreen.kakao(first)) return first;
        var others=new ArrayList<AccessibilityNodeInfo>();
        Rect firstBox=bounds(first);
        for (var w:service.getWindows()) {
            if (w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            var candidate=w.getRoot();
            if (!KakaoLinkScreen.kakao(candidate) || (first.getWindowId()>=0 && candidate.getWindowId()==first.getWindowId())) continue;
            var box=bounds(candidate);
            // An overlapping activity can be a viewer, dialog, or a different room underneath.
            if (!firstBox.isEmpty() && !box.isEmpty() && !Rect.intersects(firstBox,box)) others.add(candidate);
        }
        if (others.isEmpty()) return first;
        int best=roomScore(first); var choice=first;
        for (var other:others) {
            int score=roomScore(other);
            if (score>best) { best=score; choice=other; }
        }
        return choice;
    }
    private static int roomScore(AccessibilityNodeInfo root) {
        var scan=new Scan();
        var page=read(root,scan,true);
        return (scan.fields>0?4:0)+(page==null?0:1)+(page!=null && KakaoTimeline.messageList(page.list())?1:0);
    }

    /** First visible application at the selected area. Never use a different app or a covered room. */
    static AccessibilityNodeInfo windowForArea(PhoneService service,Rect area) {
        for (var w:service.getWindows()) {
            Rect box=new Rect(); w.getBoundsInScreen(box);
            if (!Rect.intersects(box,area)) continue;
            var root=w.getRoot();
            if (w.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && root!=null
                    && service.getPackageName().contentEquals(String.valueOf(root.getPackageName()))) continue;
            return w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION && KakaoLinkScreen.kakao(root) && box.contains(area) && bounds(root).contains(area) ? root : null;
        }
        return null;
    }
    static final class Scan {
        AccessibilityNodeInfo editorPane, composer;
        int nodes,lists,fields,texts,photos,cards,addresses,photosAdopted,photosAway; boolean transcript,roomNamed,roomGuessed,web,ambiguous,forward,backward,indexed;
        /** KakaoTalk's own view id names (never text): the header, the lists and the controls in rows, for the next fix. */
        final Set<String> headIds=new LinkedHashSet<>(), listIds=new LinkedHashSet<>(), tapIds=new LinkedHashSet<>(), photoIds=new LinkedHashSet<>();
        void clear() {
            editorPane=null; composer=null;
            nodes=lists=fields=texts=photos=cards=addresses=photosAdopted=photosAway=0; transcript=roomNamed=roomGuessed=web=ambiguous=forward=backward=indexed=false;
            headIds.clear(); listIds.clear(); tapIds.clear(); photoIds.clear();
        }
        void head(AccessibilityNodeInfo n) { add(headIds,n.getViewIdResourceName(),10); }
        void list(AccessibilityNodeInfo n) {
            String id=n.getViewIdResourceName();
            add(listIds,id!=null?id:String.valueOf(n.getClassName()).replaceAll(".*[.$]","").toLowerCase(java.util.Locale.ROOT),6);
        }
        void tap(AccessibilityNodeInfo n) { add(tapIds,n.getViewIdResourceName(),10); }
        void photo(AccessibilityNodeInfo n) { add(photoIds,n.getViewIdResourceName(),6); }
        private static void add(Set<String> into,String id,int most) {
            String name=dev.jun.gyeot.core.KakaoRoomGuess.idName(id);
            if (!name.isEmpty() && into.size()<most) into.add(name);
        }
        void timeline(AccessibilityNodeInfo list,String room) {
            roomNamed=!room.isBlank(); transcript=list!=null;
            if (list!=null) {
                forward=KakaoTimeline.scrollAction(list,AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0;
                backward=KakaoTimeline.scrollAction(list,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)!=0;
                indexed=KakaoTimeline.hasScroll(list,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId());
            }
        }
    }
    static Page page(PhoneService service) { return page(service, null); }
    static Page layout(PhoneService service) {
        try { return read(conversationRoot(service), null, true); } catch (RuntimeException unavailable) { return null; }
    }
    static Page page(PhoneService service, Scan scan) {
        if (scan!=null) scan.clear();
        try { return read(conversationRoot(service), scan, false); } catch (RuntimeException unavailable) { return null; }
    }
    static Page read(AccessibilityNodeInfo root) { return read(root, null, false); }
    static Page read(AccessibilityNodeInfo root, Scan scan, boolean layoutOnly) {
        if (root == null || !KakaoDeskCore.PKG.contentEquals(String.valueOf(root.getPackageName()))) return null;
        ArrayDeque<Node> queue = new ArrayDeque<>(); queue.add(new Node(root, null, -1, null));
        List<Bubble> bubbles = new ArrayList<>(); List<Photo> photos = new ArrayList<>(); Set<String> links = new LinkedHashSet<>();
        List<Stamp> stamps = new ArrayList<>();
        var senders=new java.util.HashMap<AccessibilityNodeInfo,java.util.Map<Integer,String>>();
        var evidence=new java.util.HashMap<AccessibilityNodeInfo,Integer>();
        List<Seen> seen = new ArrayList<>();
        var lists=new LinkedHashSet<AccessibilityNodeInfo>();
        var heads=new ArrayList<dev.jun.gyeot.core.KakaoRoomGuess.Text>();
        var titles=new ArrayList<dev.jun.gyeot.core.KakaoRoomGuess.Text>();
        String room = root.getPaneTitle() == null ? "" : root.getPaneTitle().toString().strip(); Rect composer = null;
        if (!KakaoRoomGuess.title(room)) room="";
        Rect window = new Rect(); root.getBoundsInScreen(window);
        for (int scans = 0; !queue.isEmpty() && scans < 600; scans++) {
            Node item = queue.removeFirst(); AccessibilityNodeInfo n = item.value();
            if (!n.isVisibleToUser() || !KakaoDeskCore.PKG.contentEquals(String.valueOf(n.getPackageName()))) continue;
            if (scan != null) scan.nodes++;
            String type = String.valueOf(n.getClassName());
            if (n.isPassword()) continue;
            if (type.contains("WebView")) { if (scan!=null) scan.web=true; continue; }
            Rect at = new Rect(); n.getBoundsInScreen(at);
            AccessibilityNodeInfo list=KakaoTimeline.container(n,item.list());
            if (list!=null && list!=item.list() && !KakaoTimeline.auxiliary(list)) lists.add(list);
            if (list!=item.list() && scan!=null) { scan.lists++; scan.list(list); }
            if (list!=null && KakaoTimeline.auxiliary(list)) continue;
            if (KakaoChatPreview.replyDecoration(n.getViewIdResourceName())) continue;
            int row = item.row();
            // A row of the transcript itself, never of a grid inside one (several photos sent at once are a grid of their own:
            // its 0, 1, 2 … would have named every photo after the first rows of the room).
            if (list != null && n.getCollectionItemInfo() != null && (item.nearest() == null || item.nearest().equals(list)))
                row = n.getCollectionItemInfo().getRowIndex();
            String id = n.getViewIdResourceName();
            if (!layoutOnly && list!=null && row>=0 && n.getText()!=null && id!=null
                    && id.matches(".*/(?:sender(?:_name)?|profile_name|chat_sender_name|nickname|nick_name|user_name)")) {
                String name=n.getText().toString().strip();
                if (!name.isEmpty() && name.length()<=80)
                    senders.computeIfAbsent(list,k->new java.util.HashMap<>()).merge(row,name,(a,b)->a.equals(b)?a:"");
            }
            // A date divider by its id or heading, or any other row text that is a whole date line ("2024년 5월 17일 금요일"):
            // KakaoPeriod.date never reads a date out of a sentence, and a message bubble is never a divider.
            if ((list != null && n.isHeading() && !KakaoChatPreview.messageId(id)) || (id != null && id.matches(".*/(?:chat_?|message_?|talk_?|item_?|tv_?|sticky_?|floating_?)?(?:date|date_text|date_divider|date_header|date_indicator|date_view|date_label|date_separator|day_header|date_indicator_text|date_indicator_text_view)"))
                    || (list != null && !KakaoChatPreview.messageId(id))) {
                var tag = KakaoPeriod.date(n.getText() != null ? n.getText().toString() : String.valueOf(n.getContentDescription()));
                if (tag != null && Rect.intersects(at, window)) stamps.add(new Stamp(list,at.top,tag));
            }
            if (list == null && !n.isEditable() && !at.isEmpty() && Rect.intersects(at, window) && at.centerY() < window.top + window.height() * 2 / 5) {
                CharSequence words = n.getText();
                if (words != null && words.length() > 0) heads.add(new dev.jun.gyeot.core.KakaoRoomGuess.Text(words.toString(), at.left, at.top, at.right, at.bottom));
                if (scan != null && (words != null || n.isClickable())) scan.head(n);
            }
            if (list==null && !at.isEmpty() && at.centerY()>=window.centerY()) {
                String field=KakaoLinkScreen.id(n);
                boolean editable=n.isEditable() || type.endsWith("EditText");
                // A collapsed Kakao composer can be a non-editable placeholder until tapped.
                boolean messageField=field.matches("(?:chat_)?(?:message_input|input_message|input_box)(?:_field|_text)?")
                    || "메시지 입력".contentEquals(String.valueOf(n.getText()))
                    || "메시지 입력".contentEquals(String.valueOf(n.getContentDescription()));
                String hint=String.valueOf(n.getHintText())+" "+String.valueOf(n.getContentDescription());
                boolean search=field.contains("search") || hint.contains("검색") || hint.toLowerCase(java.util.Locale.ROOT).contains("search");
                if (!search && (editable || messageField)) {
                    composer=at;
                    if (scan!=null) {
                        scan.fields++;
                        if (scan.composer==null || editable || !scan.composer.isEditable()) scan.composer=n;
                        // Custom-drawn chats can expose their composer but no message list.
                        // Keep the enclosing pane so its pixels can still be read on a split layout.
                        var parent=n.getParent();
                        for (int depth=0;parent!=null && depth<32;depth++,parent=parent.getParent()) {
                            var box=bounds(parent);
                            if (box.contains(at) && box.top<window.centerY() && box.height()>=window.height()/2) {
                                scan.editorPane=parent; break;
                            }
                            if (parent.equals(root)) break;
                        }
                    }
                }
            }
            String name=KakaoTimeline.roomName(n,window,list!=null);
            if (!name.isBlank()) titles.add(new dev.jun.gyeot.core.KakaoRoomGuess.Text(name,at.left,at.top,at.right,at.bottom));
            if (list != null && !at.isEmpty() && Rect.intersects(at, window)
                    && KakaoDeskPhoto.attachment(type, id, n.getContentDescription())) {
                evidence.merge(list,1,Integer::sum);
                String desc = n.getContentDescription() == null ? "" : n.getContentDescription().toString().strip();
                String identity = n.getUniqueId();
                Message photo = new Message(row, "사진", identity != null && !identity.isBlank() ? identity : "visible:" + id + ":" + desc);
                // The attachment's local bounds, never the whole message row (which may also contain a sender or caption).
                Rect local = new Rect();
                if (android.os.Build.VERSION.SDK_INT >= 34) n.getBoundsInWindow(local);
                if (local.isEmpty()) { local.set(at); local.offset(-window.left, -window.top); }
                seen.add(new Seen(new Photo(photo, local, new Rect(at)), list, at.top));
                if (scan != null) { scan.photos++; scan.photo(n); }
            } else if (list != null && !n.isEditable() && !at.isEmpty() && Rect.intersects(at, window) && KakaoChatPreview.messageId(id)) {
                CharSequence text=layoutOnly?null:n.getText();
                if (!layoutOnly && (text==null || text.length()==0)) text=n.getContentDescription();
                String body=text==null?"":KakaoChatPreview.body(text.toString());
                if (layoutOnly) {
                    evidence.merge(list,1,Integer::sum); bubbles.add(new Bubble(list,at.top, new Message(row, "")));
                } else if (!body.isBlank() && KakaoDeskCore.worth("",text.toString())) {
                    evidence.merge(list,1,Integer::sum);
                    if (scan != null) scan.texts++;
                    Set<String> localLinks = new LinkedHashSet<>();
                    KakaoDeskLinks.inText(text, localLinks);
                    links.addAll(localLinks);
                    bubbles.add(new Bubble(list,at.top, new Message(row, body, "", List.copyOf(localLinks))));
                }
            }
            AccessibilityNodeInfo nearest = KakaoLinkScreen.isList(n) ? n : item.nearest();
            for (int i = 0; i < n.getChildCount() && queue.size() < 600; i++) {
                var child = n.getChild(i); if (child != null) queue.addLast(new Node(child, list, row, nearest));
            }
        }
        if (composer!=null && !composer.contains(window)) {
            final Rect input=composer;
            evidence.keySet().removeIf(n -> !KakaoTimeline.aboveInput(bounds(n),input));
            // A transcript of image-only or custom-drawn rows may expose no recognized message IDs.
            if (evidence.isEmpty()) for (var candidate:lists) {
                var box=bounds(candidate);
                if (box.height()>=window.height()/4 && KakaoTimeline.aboveInput(box,input)) evidence.put(candidate,1);
            }
        } else {
            // Without a usable editor rectangle, prefer the list under a room title. The directory's
            // header ("채팅") and its often more numerous preview rows do not identify a conversation.
            var titled=new LinkedHashSet<AccessibilityNodeInfo>();
            for (var candidate:lists) {
                var box=bounds(candidate);
                if (!KakaoRoomGuess.pick(titles,box.left,box.top,box.right).isEmpty()) titled.add(candidate);
            }
            if (!titled.isEmpty()) {
                evidence.keySet().retainAll(titled);
                for (var candidate:titled) evidence.putIfAbsent(candidate,1);
            } else if (evidence.isEmpty()) {
                for (var candidate:lists) if (KakaoTimeline.messageList(candidate) || !room.isEmpty() && KakaoTimeline.named(candidate))
                    evidence.put(candidate,1);
            }
        }
        AccessibilityNodeInfo messages=KakaoTimeline.best(evidence);
        if (messages!=null && !titles.isEmpty()) {
            var box=bounds(messages);
            String title=dev.jun.gyeot.core.KakaoRoomGuess.pick(titles,box.left,box.top,box.right);
            if (!title.isBlank()) room=title;
        }
        if (scan!=null) scan.ambiguous=messages==null && evidence.size()>1;
        if (messages==null || (composer==null && room.isBlank() && !KakaoTimeline.messageList(messages))) return null;
        if (scan!=null) scan.timeline(messages,room);
        if (room.isBlank()) {
            var box=new Rect(); messages.getBoundsInScreen(box);
            room=dev.jun.gyeot.core.KakaoRoomGuess.pick(heads,box.left,box.top,box.right);
            if (scan!=null) scan.roomGuessed=!room.isEmpty();
        }
        bubbles.removeIf(b -> !messages.equals(b.list())); stamps.removeIf(stamp -> !messages.equals(stamp.list()));
        // A photo in the transcript; or one Kakao put in a list of its own that lies inside the transcript (준의 기록: "사진 2"
        // on the screen, "(사진 0개)" in the twenty read). Such a one has no row of the room, so it is found again by sight only.
        // A photo outside the transcript (an album strip under it, a banner above) is not a message.
        Rect box = new Rect(); messages.getBoundsInScreen(box);
        for (Seen s : seen) {
            Photo photo = s.photo();
            if (!messages.equals(s.list())) {
                if (!box.contains(photo.screen().centerX(), photo.screen().centerY())) { if (scan != null) scan.photosAway++; continue; }
                var m = photo.message();
                photo = new Photo(new Message(-1, m.text(), m.photoId().startsWith("visible:") ? m.photoId() : "visible:" + m.photoId()), photo.bounds(), photo.screen());
                if (scan != null) scan.photosAdopted++;
            }
            photos.add(photo); bubbles.add(new Bubble(messages, s.top(), photo.message()));
        }
        links.clear(); for (var bubble:bubbles) links.addAll(bubble.message().links());
        bubbles.sort(Comparator.comparingInt(Bubble::top));
        stamps.sort(Comparator.comparingInt(Stamp::top));
        List<java.time.LocalDate> dates = new ArrayList<>(); int next = 0; java.time.LocalDate day = null;
        for (Bubble bubble : bubbles) {
            while (next < stamps.size() && stamps.get(next).top() <= bubble.top()) day = stamps.get(next++).date();
            dates.add(day);
        }
        var authors=senders.getOrDefault(messages,java.util.Map.of());
        var entries=bubbles.stream().map(Bubble::message).map(m->{
            String name=authors.getOrDefault(m.row(),"");
            return name.isEmpty() || m.photo()?m:new Message(m.row(),m.text(),m.photoId(),m.links(),name);
        }).toList();
        return new Page(root.getWindowId(), room, messages, entries, List.copyOf(links), List.copyOf(photos), dates);
    }

    record Result(List<Message> entries, String source, Page origin, State state) {
        Result(List<Message> entries, String source) { this(entries, source, null, State.DONE); }
        List<String> lines() { return entries.stream().map(Message::text).toList(); }
    }
    static void recent(Supplier<Page> visible, BooleanSupplier active, Consumer<Result> done) {
        Page first = visible.get();
        if (first == null) { done.accept(new Result(List.of(), "열린 채팅방에서 메시지를 읽을 수 없어요.", null, State.NO_ROOM)); return; }
        try { new History(visible, first, active, done, null).latest(first); }
        catch (RuntimeException gone) { done.accept(new Result(List.of(), "채팅 화면을 다시 열어 주세요.", null, State.NO_ROOM)); }
    }

    /** Search retains matches and one page of overlap. It publishes matches while moving toward older messages. */
    static final class Search {
        final KakaoTextSearch query; final BooleanSupplier stop; final java.util.function.IntConsumer progress;
        final List<KakaoTextSearch.Hit> matches = new ArrayList<>(); int read;
        Search(String query, BooleanSupplier stop, java.util.function.IntConsumer progress) {
            this.query = new KakaoTextSearch(query); this.stop = stop; this.progress = progress;
        }
        void visit(List<Message> fresh) {
            read += fresh.size();
            for (int i = fresh.size() - 1; i >= 0; i--) {
                Message m = fresh.get(i);
                query.appendNewestFirst(m, matches);
            }
            progress.accept(read);
        }
    }
    static void search(Supplier<Page> visible, BooleanSupplier active, Search search, Consumer<Result> done) {
        Page first = visible.get();
        if (first == null) { done.accept(new Result(List.of(), "열린 채팅방에서 메시지를 읽을 수 없어요.", null, State.NO_ROOM)); return; }
        try { new History(visible, first, active, done, search).latest(first); }
        catch (RuntimeException gone) { done.accept(new Result(List.of(), "채팅 화면을 다시 열어 주세요.", null, State.NO_ROOM)); }
    }

    /** Uses collection indices when Kakao exposes them, otherwise joins overlapping pages. Never reads a different room. */
    private static final class History {
        final Supplier<Page> visible; final Page first; final BooleanSupplier active; final Consumer<Result> done;
        final Handler main = new Handler(Looper.getMainLooper());
        final List<Message> found = new ArrayList<>();
        int down, up; final Search search;
        History(Supplier<Page> visible, Page first, BooleanSupplier active, Consumer<Result> done, Search search) {
            this.search = search;
            this.visible = visible; this.first = first; this.active = active; this.done = done;
        }
        void after(Consumer<Page> next) {
            main.postDelayed(() -> {
                if (!active.getAsBoolean()) return;
                Page p = visible.get();
                if (!first.sameRoom(p)) { done.accept(new Result(List.of(), "채팅 화면이 바뀌어 가져오기를 중단했어요.", null, State.MOVED)); return; }
                try { next.accept(p); } catch (RuntimeException gone) { done.accept(new Result(List.of(), "채팅 화면을 다시 열어 주세요.", null, State.NO_ROOM)); }
            }, 320);
        }
        void settled(Page before, int retries, Consumer<Page> next) {
            after(p -> {
                if (retries > 0 && p.messages.equals(before.messages)) settled(before, retries - 1, next);
                else next.accept(p);
            });
        }
        void latest(Page p) {
            if (!active.getAsBoolean()) return;
            if (search != null && search.stop.getAsBoolean()) { finish(p, "중지"); return; }
            var collection = p.list.getCollectionInfo();
            int last = collection == null ? -1 : collection.getRowCount() - 1;
            boolean atEnd = last >= 0 && p.messages.get(p.messages.size() - 1).row() == last;
            boolean positionLatest=last>=0 && p.can(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId()) && first.messages.get(0).row()>=0;
            if (!atEnd && (p.can(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) || (down==0 && positionLatest))) {
                if (search == null && down >= 8) { found.addAll(p.messages); finish(p, "읽은 메시지 · 최신 위치 미확인"); return; }
                if ((down == 0 && first.messages.get(0).row() >= 0 && p.position(last)) || p.scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    down++;
                    settled(p, 2, n -> {
                        if (n.messages.equals(p.messages)) {
                            found.addAll(n.messages);
                            if (search == null) finish(n, "현재 보이는 메시지 · 최신 위치 미확인"); else older(n);
                        } else latest(n);
                    });
                    return;
                }
                found.addAll(p.messages); if (search == null) finish(p, "읽은 메시지 · 최신 위치 미확인"); else older(p); return;
            }
            found.addAll(p.messages);
            if (!atEnd && down == 0 && !olderPosition(p) && !p.can(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                finish(p, "현재 보이는 메시지"); return;
            }
            older(p);
        }
        boolean olderPosition(Page p) {
            return p.messages.get(0).row()>0 && p.can(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId());
        }
        void older(Page p) {
            if (search != null && search.read == 0) search.visit(found);
            if (search != null && search.stop.getAsBoolean()) {
                finish(p, "중지"); return;
            }
            if ((search == null && found.size() >= KakaoChatPreview.LIMIT) || p.messages.get(0).row() == 0) {
                finish(p, "최근 메시지"); return;
            }
            if (!olderPosition(p) && !p.can(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                finish(p, "현재 확인한 메시지"); return;
            }
            if (search == null && up >= 8) { finish(p, "최근부터 확인한 메시지"); return; }
            int firstRow = p.messages.get(0).row();
            int previous = Math.max(0, firstRow - Math.max(1, p.messages.size() - 2));
            if (!(firstRow > 0 && p.position(previous)) && !p.scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                finish(p, "최근부터 확인한 메시지"); return;
            }
            up++;
            settled(p, 2, n -> {
                int before = found.size();
                if (!KakaoChatPreview.prepend(found, n.messages)) { finish(n, "최근부터 연속으로 확인한 메시지"); return; }
                if (search != null) {
                    search.visit(found.subList(0, found.size() - before));
                    found.clear(); found.addAll(n.messages);
                }
                older(n);
            });
        }
        void finish(Page p, String label) {
            if (search != null) {
                if (search.read == 0 && !found.isEmpty()) search.visit(found);
                if ((up > 0 || down > 0) && first.sameRoom(p)) p.position(first.messages.get(0).row());
                State state = label.equals("중지") ? State.CANCEL : label.equals("최근 메시지") ? State.DONE : State.PARTIAL;
                String note = state == State.CANCEL ? "중지" : state == State.PARTIAL ? "확인한 범위" : "검색 마침";
                done.accept(new Result(List.of(), note + " · 메시지 " + search.read + "개 확인", first, state));
                return;
            }
            List<Message> lines = found.stream().skip(Math.max(0, found.size() - KakaoChatPreview.LIMIT)).toList();
            Result result = new Result(lines, (first.room.isEmpty() ? "" : first.room + " · ") + label, first, label.equals("최근 메시지") ? State.DONE : State.PARTIAL);
            if ((up != 0 || down != 0) && first.sameRoom(p)) {
                if (!p.position(first.messages.get(0).row()) && up != down) {
                    int action = up > down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
                    restore(p, action, Math.abs(up - down), result); return;
                }
            }
            done.accept(result);
        }
        void restore(Page p, int action, int left, Result result) {
            if (left > 0 && p.can(action) && p.scroll(action)) {
                after(n -> restore(n, action, left - 1, result)); return;
            }
            done.accept(result);
        }
    }
}
