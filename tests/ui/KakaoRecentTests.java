package dev.jun.gyeot;

import android.content.Intent;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class KakaoRecentTests {
    @Test public void photoPreviewIsOnlyTheChosenRegion() {
        assertTrue(KakaoDeskPhoto.attachment("android.widget.ImageView", "com.kakao.talk:id/chat_photo", "사진"));
        assertFalse(KakaoDeskPhoto.attachment("android.widget.ImageView", "com.kakao.talk:id/profile", "사진"));
        assertFalse(KakaoDeskPhoto.attachment("android.widget.ImageView", "com.kakao.talk:id/link_image", "사진"));
        var screenshot = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888);
        screenshot.eraseColor(android.graphics.Color.RED);
        var bounds = new android.graphics.Rect(16, 32, 56, 64);
        var paint = new android.graphics.Paint(); paint.setColor(android.graphics.Color.BLUE);
        new android.graphics.Canvas(screenshot).drawRect(bounds, paint);
        var crop = KakaoDeskPhoto.crop(screenshot, bounds);
        assertEquals(40, crop.getWidth()); assertEquals(32, crop.getHeight());
        assertEquals(android.graphics.Color.BLUE, crop.getPixel(0, 0));
        assertEquals(android.graphics.Color.BLUE, crop.getPixel(39, 31));
        assertNull(KakaoDeskPhoto.crop(screenshot, new android.graphics.Rect(-1, 0, 50, 50)));
        var msg = new Message(12, "사진", "photo_12"); var pic = new KakaoChatScreen.Photo(msg, bounds);
        var ambiguous = new KakaoChatScreen.Page(10, "방", list(new AtomicInteger()), List.of(msg, msg), List.of(), List.of(pic, pic));
        assertNull(KakaoDeskPhoto.find(ambiguous, msg));
    }
    @Test public void logsPersistFitTheLimitAndRespectTheSwitch() {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        var history = new KakaoDeskLog(context); history.clear(); history.enabled(true);
        history.add(KakaoDeskLog.Action.DESK, KakaoDeskLog.State.OPEN);
        for (int i = 0; i < KakaoDeskLog.LIMIT; i++)
            history.record(KakaoDeskLog.Action.HISTORY, KakaoDeskLog.State.PARTIAL, i, 1, 0);
        var reopened = new KakaoDeskLog(context);
        assertEquals(KakaoDeskLog.LIMIT, reopened.lines().split("\n").length);
        assertFalse(reopened.lines().contains("톡 작업대"));
        assertTrue(reopened.lines().contains("사진 1개"));
        reopened.enabled(false); String before = reopened.export();
        history.add(KakaoDeskLog.Action.MARK, KakaoDeskLog.State.FLAG);
        assertEquals(before, history.export());
        reopened.clear(); assertTrue(history.lines().isEmpty());
    }
    @Test public void fiftyOccurrencesAcrossManyPagesCanBeSelectedInAnyOrder() {
        var start = new AtomicInteger(0); var list = list(start);
        var session = new KakaoChatScreen.Search("a", () -> false, read -> {});
        var result = new ArrayList<KakaoChatScreen.Result>();
        KakaoChatScreen.search(() -> new KakaoChatScreen.Page(10, "대화방", list,
            IntStream.range(start.get(), start.get()+8).mapToObj(i -> new Message(i, i < 25 ? "A 회의 a " + i : "끝 " + i)).toList(),
            List.of(), List.of()), () -> true, session, result::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertEquals(1, result.size()); assertEquals(30, session.read); assertEquals(50, session.matches.size());
        assertEquals(24, session.matches.get(0).message().row()); assertEquals(5, session.matches.get(0).start());
        assertEquals(0, session.matches.get(49).message().row()); assertEquals(0, session.matches.get(49).start());
        assertEquals(0, start.get());
        var txt = new KakaoTextSearch("a").fromLines(IntStream.range(0, 25).mapToObj(i -> "A 회의 a " + i).toList());
        assertEquals(session.matches, txt);
        assertTrue(new KakaoTextSearch("a.b").fromLines(List.of("axb", "A.B")).size() == 1);
    }
    @Test public void exportedUtf16ChatReportsBothOccurrencesOnOneLine() throws Exception {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        var path = java.io.File.createTempFile("kakao-test", ".txt", context.getCacheDir()).toPath();
        java.nio.file.Files.writeString(path, "첫째 줄\n회비 회비\n마지막 줄", java.nio.charset.StandardCharsets.UTF_16);
        var state = new android.os.Bundle(); state.putString("uri", android.net.Uri.fromFile(path.toFile()).toString()); state.putString("query", "회비");
        var ctl = org.robolectric.Robolectric.buildActivity(KakaoTextFileActivity.class).create(state).start().resume();
        try {
            var activity = ctl.get();
            android.widget.BaseAdapter results = org.robolectric.util.ReflectionHelpers.getField(activity, "adapter");
            for (int i = 0; i < 150 && results.getCount() == 0; i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle(); }
            assertEquals(2, results.getCount());
            var older = (KakaoTextSearch.Hit)results.getItem(1);
            assertEquals(0, older.start()); assertEquals(1, older.message().row());
        } finally { ctl.pause().stop().destroy(); java.nio.file.Files.deleteIfExists(path); }
    }
    @Test public void linksOpenTheChosenDestinationWithQueryAndFragmentIntact() {
        var urls = new LinkedHashSet<String>();
        KakaoDeskLinks.inText("지도 https://naver.me/xyz?from=chat#map 그리고 www.example.com/a", urls);
        assertEquals(List.of("https://naver.me/xyz?from=chat#map", "https://www.example.com/a"), List.copyOf(urls));
        KakaoDeskLinks.add(urls, "javascript:alert(1)");
        KakaoDeskLinks.add(urls, "https://example.com/ab…");
        assertEquals(2, urls.size());
        String first = urls.iterator().next();
        var browser = KakaoDeskLinks.intent(first, true);
        assertEquals(first, browser.getDataString());
        assertEquals("com.android.chrome", browser.getPackage());
        var app = KakaoDeskLinks.intent(first, false);
        assertTrue((app.getFlags() & Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER) != 0);
        assertNull(app.getPackage()); assertEquals(first, app.getDataString());
    }
    private static AccessibilityNodeInfo list(AtomicInteger start) {
        AccessibilityNodeInfo list = AccessibilityNodeInfo.obtain();
        list.setCollectionInfo(AccessibilityNodeInfo.CollectionInfo.obtain(30, 1, false));
        list.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION);
        list.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        list.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        ((ShadowAccessibilityNodeInfo) shadowOf(list)).setOnPerformActionListener((action, args) -> {
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId()) {
                start.set(Math.min(22, Math.max(0, args.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT)))); return true;
            }
            return false;
        });
        return list;
    }
    private static KakaoChatScreen.Page page(AccessibilityNodeInfo list, int start, String title) {
        return new KakaoChatScreen.Page(10, title, list, IntStream.range(start, start + 8)
            .mapToObj(row -> new Message(row, row == 16 || row == 17 ? "네" : "메시지 " + row)).toList(), List.of(), List.of());
    }
    @Test public void latestTwentyFromOlderViewportPreserveOrderAndRestorePosition() {
        AtomicInteger start = new AtomicInteger(3);
        var list = list(start); List<KakaoChatScreen.Result> out = new ArrayList<>();
        KakaoChatScreen.recent(() -> page(list, start.get(), "모임"), () -> true, out::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        assertEquals(1, out.size());
        assertEquals(20, out.get(0).lines().size());
        assertEquals("메시지 10", out.get(0).lines().get(0));
        assertEquals("메시지 29", out.get(0).lines().get(19));
        assertEquals(List.of("네", "네"), out.get(0).lines().subList(6, 8));
        assertEquals(3, start.get());
    }
    @Test public void positionOnlyListFetchesTwentyAndReturnsToTheSameViewport() {
        var start=new AtomicInteger(3); var list=list(start);
        list.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        list.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        var out=new ArrayList<KakaoChatScreen.Result>();
        KakaoChatScreen.recent(()->page(list,start.get(),"모임"),()->true,out::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        assertEquals(1,out.size()); assertEquals(20,out.get(0).entries().size());
        assertEquals(10,out.get(0).entries().get(0).row()); assertEquals(29,out.get(0).entries().get(19).row());
        assertEquals(3,start.get());
    }
    @Test public void switchRoomDuringReadDiscardsPreviousMessages() {
        AtomicInteger start = new AtomicInteger(22), reads = new AtomicInteger();
        var list = list(start); List<KakaoChatScreen.Result> out = new ArrayList<>();
        KakaoChatScreen.recent(() -> page(list, start.get(), reads.incrementAndGet() == 1 ? "첫 방" : "다른 방"), () -> true, out::add);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals(1, out.size()); assertTrue(out.get(0).lines().isEmpty());
    }
}
