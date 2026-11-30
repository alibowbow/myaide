package dev.jun.gyeot;

import android.app.AlertDialog;
import android.app.Dialog;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.MyTubeBook;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import static dev.jun.gyeot.MyTubeListTests.*;
import static dev.jun.gyeot.PopupMenuTests.FOLD;
import static dev.jun.gyeot.PopupMenuTests.PHONE;
import static org.junit.Assert.*;

/**
 * 목록 지우기 as on 준's phone (준: "마이튜브 저장목록 지우는게 안돼"). There the network takes its time: the list's pictures, a
 * feed being chosen, a 라이브만 보기 check, an MP3 being made all hold the screen's three work threads for seconds or minutes,
 * and the list's menu, its question and the delete itself were queued behind them, so a chip held showed nothing, 지우기 changed
 * nothing on the screen, and leaving the screen meanwhile dropped the delete (work.shutdownNow). Robolectric's network answered
 * at once, so MyTubeListTests passed. Here every request is held (SlowNetwork) while the lists are changed: the menu, the
 * question and the change must not wait for it. The pictures are mytube_list_delete_*.png in build/ui-verification.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MyTubeListDeleteTests {
    static ActivityController<MyTubeActivity> opened() { ActivityController<MyTubeActivity> c = Robolectric.buildActivity(MyTubeActivity.class).setup(); settle(); return c; }
    /** Videos with pictures to load in a list (each picture a request the network holds). */
    static void fill(MyTube.Feed list, int count, String prefix) throws Exception {
        for (int i = 1; i <= count; i++) book().keep(list.id(), new MyTube.Video(String.format("%s%09d", prefix, i), list.name() + " 영상 " + i, "채널", "", "5:00", "", "직접 저장"));
    }
    /** The list's menu from its chip held (or from 목록 편집): a small card at the button, 목록 지우기 in it. */
    static Dialog menuOf(MyTubeActivity a, Button held, boolean longPress) {
        if (longPress) assertTrue(held.performLongClick()); else assertTrue(held.performClick());
        settle();
        Dialog menu = latest();
        assertTrue("the list's menu at once (Ui.Menu), not " + menu.getClass().getName(), menu instanceof Ui.Sheet);
        PopupMenuTests.compactAt(a, menu, held, "이름 바꾸기", "목록 지우기");
        return menu;
    }
    /** 목록 지우기 → the question, as the phone measures it (320dp), its 지우기 on the card. */
    static AlertDialog askToDelete(MyTubeActivity a, Dialog menu, String shot) throws Exception {
        tapText(decorOf(menu), "목록 지우기");
        assertFalse("the menu closed first", menu.isShowing());
        Dialog d = latest(); assertTrue("asked once (Ui.dialog), not " + d.getClass().getName(), d instanceof AlertDialog);
        AlertDialog ask = (AlertDialog) d;
        PopupMenuTests.asThePhoneMeasures(a, ask);
        if (shot != null) PopupMenuTests.shot(a, ask, shot);
        Button yes = ask.getButton(AlertDialog.BUTTON_POSITIVE);
        assertEquals("지우기", yes.getText().toString());
        assertTrue("지우기 shown on the card", yes.isShown() && yes.getWidth() > 0 && yes.getRight() <= ask.getWindow().getDecorView().getWidth());
        return ask;
    }
    static String message(AlertDialog ask) { return ((TextView) ask.findViewById(android.R.id.message)).getText().toString(); }

    private void deletingWhileTheNetworkIsSlow(String name) throws Exception {
        Shelf shelf = shelf(); MyTubeBook book = book();
        fill(shelf.gym(), 12, "g"); fill(shelf.cook(), 12, "c");
        try (SlowNetwork net = new SlowNetwork()) {
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            assertTrue("운동's pictures are loading (the network holds them)", until(() -> net.held.get() >= 3));
            // The list on screen, from its chip held.
            AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "운동"), true), name);
            assertNotNull("what it asks", PopupMenuTests.text(decorOf(ask), "‘운동’ 목록을 지울까요?"));
            assertEquals("저장한 영상 14개와 채널 1개도 함께 지워져요. 유튜브의 영상은 그대로예요.", message(ask));
            ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
            assertFalse(ask.isShowing());
            assertNull("지우기: gone at once, while the pictures still load", book.feed(shelf.gym().id()));
            assertEquals("gone from the row", List.of("저장", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
            assertEquals("said", "‘운동’ 목록을 지웠어요", ShadowToast.getTextOfLatestToast());
            assertNull("not on the screen", PopupMenuTests.text(decor, "운동 · 저장 목록"));
            assertTrue("its saved videos gone with it", book.pinned(shelf.gym().id()).isEmpty() && book.sources(shelf.gym().id()).isEmpty());
            shotScreen(a, name + "_after");
            // 요리 deleted, then the screen left at once (back), before anything else happened: deleted all the same.
            AlertDialog again = askToDelete(a, menuOf(a, chip(decor, "요리"), true), null);
            again.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            ShadowLooper.idleMainLooper(); // the button's own message: 지우기 heard, nothing after it
            c.pause().stop().destroy();
            assertTrue("a delete asked for is done though the screen closed", until(() -> book.feed(shelf.cook().id()) == null));
            // Opened again: gone, and they stay gone.
            ActivityController<MyTubeActivity> back = opened();
            assertEquals("still gone", List.of("저장", "＋ 새 목록", "요약한 영상"), savedRow(back.get()));
            assertEquals(List.of("저장"), names(book.lists()));
            back.pause().stop().destroy();
        }
    }
    @Test @Config(qualifiers = PHONE) public void deletingWhileTheNetworkIsSlowOnAPhone() throws Exception { deletingWhileTheNetworkIsSlow("mytube_list_delete_slow_phone"); }
    @Test @Config(qualifiers = FOLD) public void deletingWhileTheNetworkIsSlowOnAFold() throws Exception { deletingWhileTheNetworkIsSlow("mytube_list_delete_slow_fold"); }

    /**
     * The question answered while another list's pictures are loading, and the screen left right after (back): the delete is
     * done all the same. It was queued behind the pictures on work, and leaving the screen (work.shutdownNow) dropped it.
     */
    @Test @Config(qualifiers = PHONE) public void aDeleteIsDoneThoughTheScreenClosesRightAfterOnAPhone() throws Exception {
        Shelf shelf = shelf(); MyTubeBook book = book(); fill(shelf.cook(), 12, "c");
        try (SlowNetwork net = new SlowNetwork()) {
            net.hold = false; // the network answers at once while the question opens
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "운동"), true), null);
            // Then 요리's pictures load, taking their time as on the phone, while the question is still open.
            net.hold = true; assertTrue(chip(decor, "요리").performClick());
            assertTrue("요리's pictures are loading", until(() -> net.held.get() >= 3));
            assertTrue("the question still open", ask.isShowing());
            ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            ShadowLooper.idleMainLooper(); // the button's own message: 지우기 heard, nothing after it
            c.pause().stop().destroy();
            assertTrue("a delete asked for is done though the screen closed", until(() -> book.feed(shelf.gym().id()) == null));
            assertEquals(List.of("저장", "요리"), names(book.lists()));
        }
    }

    /**
     * 저장 (the app's own list, where a 저장 with no list chosen goes) and a list the AI named while saving are 준's to delete too,
     * from 목록 편집 as from the chip held; 저장's question says that a 저장 with no list chosen makes it again.
     */
    @Test @Config(qualifiers = PHONE) public void deletingSavedAndAnAiListOnAPhone() throws Exception {
        Shelf shelf = shelf(); MyTubeBook book = book();
        MyTube.Feed ai = book.makeList("나중에 볼 영상", false); fill(ai, 6, "a"); fill(shelf.kept(), 6, "k");
        ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store().settings.edit().putString("mytubeFeed", shelf.kept().id()).commit();
        try (SlowNetwork net = new SlowNetwork()) {
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            assertTrue("저장's pictures are loading", until(() -> net.held.get() >= 3));
            assertNotNull("저장 on screen", PopupMenuTests.text(decor, "저장 · 저장 목록"));
            // 저장, from 목록 편집.
            AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "목록 편집"), false), "mytube_list_delete_saved_phone");
            assertEquals("저장한 영상 6개도 함께 지워져요. 유튜브의 영상은 그대로예요.\n목록을 고르지 않고 저장하면 ‘저장’ 목록이 다시 생겨요.", message(ask));
            ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
            assertNull("저장 deleted", book.feed(shelf.kept().id()));
            assertEquals("‘저장’ 목록을 지웠어요", ShadowToast.getTextOfLatestToast());
            assertEquals(List.of("운동", "요리", "나중에 볼 영상", "＋ 새 목록", "요약한 영상"), savedRow(a));
            // The list the AI named, from its chip held.
            AlertDialog second = askToDelete(a, menuOf(a, chip(decor, "나중에 볼 영상"), true), null);
            assertEquals("저장한 영상 6개도 함께 지워져요. 유튜브의 영상은 그대로예요.", message(second));
            second.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
            assertNull(book.feed(ai.id()));
            assertEquals("‘나중에 볼 영상’ 목록을 지웠어요", ShadowToast.getTextOfLatestToast());
            c.pause().stop().destroy();
            ActivityController<MyTubeActivity> back = opened();
            assertEquals("both stay gone", List.of("운동", "요리", "＋ 새 목록", "요약한 영상"), savedRow(back.get()));
            back.pause().stop().destroy();
        }
    }

    /**
     * A 라이브만 보기 list on screen, deleted while its check is still reading YouTube: gone at once, its check stopped, and the
     * check's end brings nothing back (not the list, not its status line).
     */
    @Test @Config(qualifiers = PHONE) public void deletingALiveOnlyListWhileItIsCheckedOnAPhone() throws Exception {
        shelf(); MyTubeBook book = book();
        MyTube.Feed live = book.makeList("코인 라이브", true); book.liveWatch(live.id(), true);
        book.addSource(live.id(), new MyTube.Channel("", "코인채널", "/@coin", "@coin", "", ""));
        ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store().settings.edit().putString("mytubeFeed", live.id()).commit();
        try (SlowNetwork net = new SlowNetwork()) {
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            assertTrue("its check is reading YouTube", until(() -> net.youtube.get() > 0));
            assertTrue("checking", checking(a));
            AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "● 코인 라이브"), true), "mytube_list_delete_live_phone");
            assertEquals("채널 1개도 함께 지워져요. 유튜브의 영상은 그대로예요.", message(ask));
            ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
            assertNull("gone at once", book.feed(live.id()));
            assertEquals("‘코인 라이브’ 목록을 지웠어요", ShadowToast.getTextOfLatestToast());
            assertEquals(List.of("저장", "운동", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
            net.letGo();
            assertTrue("the check ended", until(() -> !checking(a)));
            settle();
            assertNull("the check's end brings nothing back", book.feed(live.id()));
            assertEquals(List.of("저장", "운동", "요리", "＋ 새 목록", "요약한 영상"), savedRow(a));
            assertNull("its status line gone", PopupMenuTests.find(decor, v -> v instanceof TextView t && v.isShown() && t.getText().toString().contains("코인채널")));
            c.pause().stop().destroy();
            ActivityController<MyTubeActivity> back = opened();
            assertEquals(List.of("저장", "운동", "요리", "＋ 새 목록", "요약한 영상"), savedRow(back.get()));
            back.pause().stop().destroy();
        }
    }

    /** 이 목록에서 빼기 inside a list, while the list's pictures load: out at once, and said. */
    @Test @Config(qualifiers = PHONE) public void takingAVideoOutWhileTheNetworkIsSlowOnAPhone() throws Exception {
        Shelf shelf = shelf(); MyTubeBook book = book(); fill(shelf.gym(), 12, "g");
        try (SlowNetwork net = new SlowNetwork()) {
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            assertTrue(until(() -> net.held.get() >= 3));
            Button gym = chip(decor, "운동");
            tapText(decorOf(menuOf(a, gym, true)), "영상·채널 정리");
            Dialog card = latest(); assertTrue("the list's card at once", card instanceof Ui.Sheet);
            assertNotNull(PopupMenuTests.text(decorOf(card), "저장한 영상 14개"));
            tap(PopupMenuTests.described(decorOf(card), "‘런지 기초 자세’ · 맨 위로, 다른 목록으로 옮기기, 빼기"));
            Dialog menu = latest(); PopupMenuTests.shot(a, menu, "mytube_list_delete_video_phone");
            tapText(decorOf(menu), "이 목록에서 빼기");
            assertTrue("out at once", book.pinned(shelf.gym().id()).stream().noneMatch(v -> v.title().equals("런지 기초 자세")));
            assertEquals("‘런지 기초 자세’ · ‘운동’에서 뺐어요", ShadowToast.getTextOfLatestToast());
            assertNull("not on the screen", PopupMenuTests.text(decor, "런지 기초 자세"));
            assertNotNull("the card redrawn", PopupMenuTests.text(decorOf(card), "저장한 영상 13개"));
            c.pause().stop().destroy();
        }
    }

    /**
     * The phone's network while 마이튜브 opens: every request (a list's pictures, YouTube's pages) takes its time; here each is
     * held until letGo (or the end), then refused (502); held counts them, youtube YouTube's pages.
     */
    static final class SlowNetwork implements AutoCloseable {
        final java.net.ServerSocket server = new java.net.ServerSocket(0, 200, java.net.InetAddress.getLoopbackAddress());
        final java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger held = new java.util.concurrent.atomic.AtomicInteger(), youtube = new java.util.concurrent.atomic.AtomicInteger();
        final java.net.ProxySelector before = java.net.ProxySelector.getDefault();
        /** Off: each request is refused at once (and not counted). */
        volatile boolean hold = true;
        SlowNetwork() throws Exception {
            // A host remembered as unknown by an earlier test would skip the proxy (DirectHttps).
            java.lang.reflect.Field direct = dev.jun.gyeot.core.DirectHttps.class.getDeclaredField("DIRECT"); direct.setAccessible(true);
            ((java.util.Set<?>) direct.get(null)).clear();
            Thread accept = new Thread(() -> {
                while (!server.isClosed()) {
                    try { java.net.Socket s = server.accept(); Thread t = new Thread(() -> serve(s)); t.setDaemon(true); t.start(); }
                    catch (java.io.IOException closed) { return; }
                }
            }, "slow-network"); accept.setDaemon(true); accept.start();
            java.net.Proxy proxy = new java.net.Proxy(java.net.Proxy.Type.HTTP, new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), server.getLocalPort()));
            java.net.ProxySelector.setDefault(new java.net.ProxySelector() {
                @Override public List<java.net.Proxy> select(java.net.URI uri) { return List.of(proxy); }
                @Override public void connectFailed(java.net.URI uri, java.net.SocketAddress at, java.io.IOException e) {}
            });
        }
        private void serve(java.net.Socket s) {
            try (s) {
                java.io.InputStream in = s.getInputStream(); StringBuilder head = new StringBuilder(); int c;
                while ((c = in.read()) >= 0) { head.append((char) c); if (head.toString().endsWith("\r\n\r\n")) break; }
                if (hold) {
                    held.incrementAndGet(); if (head.toString().startsWith("CONNECT www.youtube.com")) youtube.incrementAndGet();
                    go.await(30, java.util.concurrent.TimeUnit.SECONDS);
                }
                s.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                s.getOutputStream().flush();
            } catch (Exception ignored) {}
        }
        void letGo() { go.countDown(); }
        @Override public void close() throws Exception { go.countDown(); java.net.ProxySelector.setDefault(before); server.close(); }
    }
}
