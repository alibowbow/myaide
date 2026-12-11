package dev.jun.gyeot;

import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Finds the first relevant row by date, then reads forward only inside the selected interval. */
final class KakaoDateSearch {
    interface Listener {
        void progress(int read, int matches);
        /** Paging back toward the period by scrolling: the date last seen and how many pages so far. */
        default void walking(LocalDate seen, int pages) {}
        void done(KakaoChatScreen.Result result, List<KakaoTextSearch.Hit> matches);
    }
    private final Supplier<KakaoChatScreen.Page> layout,visible;
    private final BooleanSupplier active, stopped;
    private final Listener listener;
    private final KakaoPeriod period;
    private final KakaoTextSearch words;
    private final KakaoChatScreen.Page origin;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<KakaoTextSearch.Hit> hits = new ArrayList<>();
    private static final int MAX_WALK_PAGES = 25;
    private int read, probes, pages;
    private LocalDate day;
    private boolean fromHere, jumped;
    KakaoDateSearch(Supplier<KakaoChatScreen.Page> layout, Supplier<KakaoChatScreen.Page> visible, BooleanSupplier active, BooleanSupplier stopped,
                    KakaoPeriod period, String query, Listener listener) {
        this.layout = layout; this.visible = visible; this.active = active; this.stopped = stopped; this.period = period;
        this.words = query.isBlank() ? null : new KakaoTextSearch(query); this.listener = listener; origin = layout.get();
    }
    void start(boolean fromHere) {
        this.fromHere = fromHere;
        // A room with no title is still this list in this window: sameRoom checks both (준의 기록: "방 이름 없음" ended it here).
        if (origin == null) { unavailable(); return; }
        if (fromHere) {
            if (origin.dates().stream().noneMatch(java.util.Objects::nonNull)) { unavailable(); return; }
            scanCurrent(); return;
        }
        var info = origin.list().getCollectionInfo();
        if (info == null || info.getRowCount() < 1 || !origin.can(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId())) {
            // KakaoTalk on 준's phone gives no row positions ("위치 0"), only scrolling: page back to the period, then read forward.
            if (origin.can(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) { walkBack(origin); return; }
            unavailable(); return;
        }
        seek(origin, 0, info.getRowCount());
    }
    private static LocalDate earliest(KakaoChatScreen.Page p) {
        return p.dates().stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }
    /** Back a page at a time until the first date shown is at or before the period, or the room's beginning. */
    private void walkBack(KakaoChatScreen.Page p) {
        if (!active.getAsBoolean()) return;
        if (stopped.getAsBoolean()) { finish(KakaoDeskLog.State.CANCEL, "중지"); return; }
        LocalDate first = earliest(p);
        listener.walking(first, pages);
        if ((first != null && !first.isAfter(period.first())) || !p.can(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) { here(p); return; }
        if (pages >= MAX_WALK_PAGES) {
            finish(KakaoDeskLog.State.PARTIAL, "최근 " + MAX_WALK_PAGES + "쪽까지만 확인했어요. 이전 날짜는 ‘카톡 달력으로 날짜 이동’을 이용해 주세요.");
            return;
        }
        if (!p.scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) { here(p); return; }
        pages++;
        settle(layout, p, 2, n -> {
            if (n.messages().equals(p.messages())) { here(n); return; }   // The top: nothing older moved in.
            walkBack(n);
        });
    }
    /** Reads forward from the page the walk stopped on. The body is read only from here on. */
    private void here(KakaoChatScreen.Page p) {
        day = null;
        if (p.dates().stream().noneMatch(java.util.Objects::nonNull)) { unavailable(); return; }
        if (words == null) { scan(p, 0); return; }
        var shown = visible.get();
        if (!origin.sameRoom(shown)) { finish(KakaoDeskLog.State.MOVED, "채팅방을 확인하지 못했어요"); return; }
        scan(shown, 0);
    }
    private void scanCurrent() {
        var page = words == null ? layout.get() : visible.get();
        if (!origin.sameRoom(page)) { finish(KakaoDeskLog.State.MOVED, "채팅방을 확인하지 못했어요"); return; }
        scan(page, 0);
    }
    private void unavailable() { finish(KakaoDeskLog.State.PARTIAL, "카톡이 날짜나 행 위치를 제공하지 않아요. 카톡 달력에서 날짜로 이동하거나 대화 TXT를 선택해 주세요."); }
    private void seek(KakaoChatScreen.Page p, int low, int high) {
        if (!active.getAsBoolean()) return;
        if (stopped.getAsBoolean()) { finish(KakaoDeskLog.State.CANCEL, "중지"); return; }
        if (low >= high) {
            int count = origin.list().getCollectionInfo().getRowCount();
            if (low >= count) { finish(KakaoDeskLog.State.DONE, "해당 기간의 메시지가 없어요"); return; }
            position(p, low, n -> scanCurrent()); return;
        }
        if (++probes > 32) { unavailable(); return; }
        int mid = low + (high - low) / 2;
        position(p, mid, n -> {
            int best = -1, gap = Integer.MAX_VALUE;
            for (int i = 0; i < n.messages().size(); i++) {
                int row = n.messages().get(i).row(), distance = Math.abs(mid - row);
                if (row >= low && row < high && n.dates().get(i) != null && distance < gap) { best = i; gap = distance; }
            }
            if (best < 0) { unavailable(); return; }
            int row = n.messages().get(best).row();
            if (n.dates().get(best).isBefore(period.first())) seek(n, row + 1, high);
            else seek(n, low, row);
        });
    }
    private static boolean includes(KakaoChatScreen.Page page, int row) {
        var m = page.messages();
        return !m.isEmpty() && m.get(0).row() >= 0 && m.get(0).row() <= row && m.get(m.size()-1).row() >= row;
    }
    private void position(KakaoChatScreen.Page p, int row, Consumer<KakaoChatScreen.Page> next) {
        if (includes(p, row)) { next.accept(p); return; }
        if (!p.position(row)) { unavailable(); return; }
        settle(layout, p, 3, n -> { if (includes(n,row)) next.accept(n); else unavailable(); });
    }
    private void settle(Supplier<KakaoChatScreen.Page> reader, KakaoChatScreen.Page p, int retries, Consumer<KakaoChatScreen.Page> next) {
        main.postDelayed(() -> {
            if (!active.getAsBoolean()) return;
            if (stopped.getAsBoolean()) { finish(KakaoDeskLog.State.CANCEL, "중지"); return; }
            var n = reader.get();
            if (!origin.sameRoom(n)) { hits.clear(); finish(KakaoDeskLog.State.MOVED, "채팅방이 바뀌어 중단했어요"); return; }
            if (p.messages().equals(n.messages()) && retries > 0) { settle(reader, p, retries - 1, next); return; }
            next.accept(n);
        }, 200);
    }
    private void scan(KakaoChatScreen.Page p, int from) {
        if (!active.getAsBoolean()) return;
        for (int i = 0; i < p.messages().size(); i++) {
            LocalDate shown = p.dates().get(i);
            if (shown != null) day = shown;
            if (i < from || day == null || day.isBefore(period.first())) continue;
            if (day.isAfter(period.last())) { finish(KakaoDeskLog.State.DONE, "기간 검색 마침"); return; }
            if (words == null) {
                int row = p.messages().get(i).row();
                if (row >= 0 && p.position(row)) {
                    main.postDelayed(() -> {
                        if (!active.getAsBoolean()) return;
                        if (stopped.getAsBoolean()) { finish(KakaoDeskLog.State.CANCEL,"중지"); return; }
                        var landed=layout.get();
                        if (!origin.sameRoom(landed)) { finish(KakaoDeskLog.State.MOVED,"채팅방이 바뀌었어요"); return; }
                        for (int j=0; j<landed.messages().size(); j++) {
                            if (landed.messages().get(j).row()==row && period.contains(landed.dates().get(j))) {
                                jumped=true; finish(KakaoDeskLog.State.JUMPED,"날짜 위치로 이동했어요"); return;
                            }
                        }
                        finish(KakaoDeskLog.State.PARTIAL,"날짜 위치를 확인하지 못했어요");
                    },240);
                }
                else if (pages > 0) { jumped=true; finish(KakaoDeskLog.State.JUMPED,"날짜 위치로 이동했어요"); }
                else finish(KakaoDeskLog.State.PARTIAL,"해당 날짜가 현재 화면에 있어요");
                return;
            }
            read++; int start = hits.size(); words.appendNewestFirst(p.messages().get(i), hits);
            Collections.reverse(hits.subList(start, hits.size()));
        }
        listener.progress(read, hits.size());
        if (day == null) { unavailable(); return; }
        var items = p.messages(); int last = items.get(items.size()-1).row();
        var info = p.list().getCollectionInfo();
        if ((info != null && last >= 0 && last == info.getRowCount()-1) || !p.can(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
            finish(KakaoDeskLog.State.DONE, "기간 검색 마침"); return;
        }
        boolean moved = last > 0 && p.position(last - 1);
        if (!moved && !p.scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) { finish(KakaoDeskLog.State.PARTIAL, "확인한 범위"); return; }
        settle(words == null ? layout : visible, p, 2, n -> {
            int overlap = overlap(items, n.messages());
            if (overlap < 0 || overlap >= n.messages().size()) { finish(KakaoDeskLog.State.PARTIAL, "확인한 범위"); return; }
            scan(n, overlap);
        });
    }
    private static int overlap(List<Message> before, List<Message> next) {
        for (int s=Math.min(before.size(),next.size()); s>0; s--)
            if (before.subList(before.size()-s, before.size()).equals(next.subList(0,s))) return s;
        int row = before.get(before.size()-1).row();
        return row >= 0 && next.get(0).row() == row + 1 ? 0 : -1;
    }
    private void finish(KakaoDeskLog.State state, String note) {
        if (!active.getAsBoolean()) return;
        if (!jumped && origin != null && origin.sameRoom(layout.get()) && !origin.messages().isEmpty() && (probes > 0 || read > 0))
            origin.position(origin.messages().get(0).row());
        Collections.reverse(hits);
        String report = period.label() + (fromHere ? " · 현재 위치부터" : "") + " · " + note;
        if (read > 0) report += " · 메시지 " + read + "개";
        listener.done(new KakaoChatScreen.Result(List.of(), report, origin, state), List.copyOf(hits));
    }
}
