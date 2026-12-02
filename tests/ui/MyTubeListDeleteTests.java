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
            // What the check found for it is not written back (검토: "A deleted list's data is written back as orphan files").
            for (String file : new String[]{"feed-", "taste-", "pins-"}) assertFalse(file + "<its id>.json made again", new java.io.File(book.dir(), file + live.id() + ".json").exists());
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
     * 마이튜브's 3 work threads held by long jobs as on the phone, not by its pictures (검토: "the stand-in network never answers"):
     * three 추천 feeds being chosen afresh, each waiting on YouTube for as long as it takes (a feed's choosing takes seconds to a
     * minute there), while the list's pictures are refused at once. The list's menu, its question and the delete must not wait for
     * them: before 4fc9d6e they all went through those threads.
     */
    @Test @Config(qualifiers = PHONE) public void deletingWhileFeedsAreChosenOnAPhone() throws Exception {
        Shelf shelf = shelf(); MyTubeBook book = book(); fill(shelf.gym(), 12, "g");
        book.save(new MyTube.Feed("", "요리 채널", MyTube.Kind.VIDEOS, "요리 영상", "@cook", 0));
        try (SlowNetwork net = new SlowNetwork()) {
            net.holds = head -> head.startsWith("CONNECT www.youtube.com"); // YouTube's pages wait; the pictures are refused at once
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            for (String feed : new String[]{"AI 뉴스", "내 음악", "요리 채널"}) assertTrue(feed, chip(decor, feed).performClick());
            assertTrue("three feeds being chosen, each waiting on YouTube", until(() -> net.youtube.get() >= 3));
            AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "운동"), true), null);
            ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
            assertNull("gone at once, while the feeds are still chosen", book.feed(shelf.gym().id()));
            assertEquals("‘운동’ 목록을 지웠어요", ShadowToast.getTextOfLatestToast());
            c.pause().stop().destroy();
        }
    }

    /** The playing video's 저장 chip (a tap: where the AI picks, or 저장; it reads 저장됨 · 목록 while the last one saved shows). */
    static Button saveChip(MyTubeActivity a) throws Exception { java.lang.reflect.Field chip = MyTubeActivity.class.getDeclaredField("saveChip"); chip.setAccessible(true); return (Button) chip.get(a); }
    /** The player as if it played these videos of this list (no page loads in a test). */
    @SuppressWarnings("unchecked")
    static MyTubePlayer playing(MyTube.Feed from, List<MyTube.Video> videos, int at) throws Exception {
        noGecko();
        MyTubePlayer p = MyTubePlayer.get(org.robolectric.RuntimeEnvironment.getApplication());
        java.lang.reflect.Field feed = MyTubePlayer.class.getDeclaredField("feed"), queue = MyTubePlayer.class.getDeclaredField("queue"), index = MyTubePlayer.class.getDeclaredField("at");
        feed.setAccessible(true); queue.setAccessible(true); index.setAccessible(true);
        feed.set(p, from); List<MyTube.Video> q = (List<MyTube.Video>) queue.get(p); q.clear(); q.addAll(videos); index.setInt(p, at);
        return p;
    }
    /**
     * With a video in the player the screen shows its page, which starts the browser engine's own thread; its native library is
     * not there in a test, and that thread's error would end the test run (the app's crash recorder exits). That one is let go;
     * any other thread's error still goes to the recorder.
     */
    static void noGecko() {
        Thread.UncaughtExceptionHandler was = Thread.getDefaultUncaughtExceptionHandler();
        if (was instanceof NoGecko) return;
        Thread.setDefaultUncaughtExceptionHandler(new NoGecko(was));
    }
    record NoGecko(Thread.UncaughtExceptionHandler was) implements Thread.UncaughtExceptionHandler {
        @Override public void uncaughtException(Thread t, Throwable e) {
            if ("Gecko".equals(t.getName())) { System.out.println("no browser engine in a test: " + e); return; }
            if (was != null) was.uncaughtException(t, e); else { e.printStackTrace(); }
        }
    }
    /** A player of this test's app: one made in an earlier test keeps that test's book (MyTubePlayer.get is one for the app). */
    static void freshPlayer() throws Exception {
        java.lang.reflect.Field one = MyTubePlayer.class.getDeclaredField("instance"); one.setAccessible(true); one.set(null, null);
    }
    static MyTube.Video clip(String id, String title) { return new MyTube.Video(id, title, "핏채널", "", "4:00", "", ""); }

    /**
     * 저장 while the list's pictures load, with no AI connected: saved at once (into 저장), and the AI's "운동에 저장해" at once
     * too; 저장 tapped and the screen left right after is saved all the same (검토: "The plain 저장 button and the AI's '…에
     * 저장해' still write the lists on the shared work pool": queued behind the pictures, and leaving dropped it).
     */
    @Test @Config(qualifiers = PHONE) public void savingWhileTheNetworkIsSlowOnAPhone() throws Exception {
        freshPlayer(); Shelf shelf = shelf(); MyTubeBook book = book(); fill(shelf.gym(), 12, "g");
        try (SlowNetwork net = new SlowNetwork()) {
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
            assertTrue("운동's pictures are loading", until(() -> net.held.get() >= 3));
            assertEquals("no AI connected", "", MyTubeClient.myTubeModel(((GyeotApp) a.getApplication()).store()));
            playing(shelf.gym(), List.of(clip("ppppppppppp", "플랭크 3분")), 0);
            assertTrue(saveChip(a).performClick()); settle();
            assertNotNull("saved at once, into 저장", book.savedIn("ppppppppppp"));
            assertEquals(shelf.kept().id(), book.savedIn("ppppppppppp").id());
            assertEquals("‘저장’ 목록에 저장했어요 · 다른 목록은 ‘저장됨’을 눌러요", ShadowToast.getTextOfLatestToast());
            // The AI's (or 음성 대화's) "요리에 저장해": done and said at once.
            playing(shelf.gym(), List.of(clip("qqqqqqqqqqq", "된장찌개")), 0);
            assertEquals("‘요리’ 목록에 저장했어요", MyTubeListTests.act(a, new org.json.JSONObject().put("do", "save").put("list", "요리")));
            assertEquals("된장찌개", book.pinned(shelf.cook().id()).get(0).title());
            // 저장 tapped, and the screen left at once.
            playing(shelf.gym(), List.of(clip("rrrrrrrrrrr", "버피 테스트")), 0);
            assertTrue(saveChip(a).performClick());
            ShadowLooper.idleMainLooper();
            c.pause().stop().destroy();
            assertTrue("saved though the screen closed", until(() -> book.savedIn("rrrrrrrrrrr") != null));
        } finally { playing(null, List.of(), -1); }
    }

    /**
     * 저장 with an AI to choose the list, the screen left before it could ask (its request waiting behind the pictures): the
     * video goes into 저장 rather than nowhere, and the AI's own 저장 hears so (it was never told before: "아직 하는 중이에요").
     */
    @Test @Config(qualifiers = PHONE) public void aSaveTheAiHadNoTimeToPlaceIsKeptOnAPhone() throws Exception {
        freshPlayer(); Shelf shelf = shelf(); MyTubeBook book = book(); fill(shelf.gym(), 12, "g");
        GyeotApp app = (GyeotApp) org.robolectric.RuntimeEnvironment.getApplication();
        app.getSharedPreferences("secret", android.content.Context.MODE_PRIVATE).edit().putString(SecretStore.NIM, "iv:sealed").commit();
        try (SlowNetwork net = new SlowNetwork()) {
            ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get();
            assertNotEquals("an AI connected", "", MyTubeClient.myTubeModel(app.store()));
            assertTrue("운동's pictures are loading", until(() -> net.held.get() >= 3));
            playing(shelf.gym(), List.of(clip("sssssssssss", "스트레칭 5분")), 0);
            String[] told = {null};
            a.act(new org.json.JSONObject().put("do", "save"), s -> told[0] = s);
            ShadowLooper.idleMainLooper();
            c.pause().stop().destroy();
            assertTrue("saved though the AI never chose", until(() -> book.savedIn("sssssssssss") != null));
            assertEquals(shelf.kept().id(), book.savedIn("sssssssssss").id());
            assertTrue("the AI's 저장 heard: " + told[0], until(() -> told[0] != null));
            assertTrue(told[0], told[0].startsWith("‘저장’ 목록에 저장했어요"));
        } finally { playing(null, List.of(), -1); }
    }

    /**
     * The AI chose a list that was deleted while it thought: the video goes into 저장 and says so, not into the deleted list's
     * files with "저장했어요" (검토: "a save can land in a list that was just deleted").
     */
    @Test @Config(qualifiers = PHONE) public void aSaveIntoAListJustDeletedIsKeptOnAPhone() throws Exception {
        freshPlayer(); Shelf shelf = shelf(); MyTubeBook book = book();
        ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
        MyTube.Video video = clip("ttttttttttt", "케틀벨 스윙");
        AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "운동"), true), null);
        ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
        assertNull(book.feed(shelf.gym().id()));
        String[] told = {null};
        // Where the AI's answer arrives (savePicked: the list it chose, from before the delete).
        java.lang.reflect.Method picked = MyTubeActivity.class.getDeclaredMethod("savePicked", MyTube.Video.class, MyTube.SavePick.class, java.util.function.Consumer.class);
        picked.setAccessible(true);
        picked.invoke(a, video, new MyTube.SavePick(shelf.gym(), null), (java.util.function.Consumer<String>) s -> told[0] = s); settle();
        assertEquals("‘운동’ 목록이 지워져서 ‘저장’ 목록에 저장했어요", told[0]);
        assertEquals(shelf.kept().id(), book.savedIn("ttttttttttt").id());
        for (String file : new String[]{"feed-", "taste-", "pins-"}) assertFalse(file + "<운동>.json", new java.io.File(book.dir(), file + shelf.gym().id() + ".json").exists());
        c.pause().stop().destroy();
    }

    /**
     * The list that plays, deleted: the player goes on with the video, but marking it played or liked brings none of the list's
     * files back (검토: "MyTubePlayer.load keeps playing from the deleted list … taste-<id>.json with played ids and liked titles").
     */
    @Test @Config(qualifiers = PHONE) public void deletingTheListThatPlaysOnAPhone() throws Exception {
        freshPlayer(); Shelf shelf = shelf(); MyTubeBook book = book();
        ActivityController<MyTubeActivity> c = opened(); MyTubeActivity a = c.get(); View decor = a.getWindow().getDecorView();
        try {
            MyTubePlayer player = playing(shelf.gym(), book.pinned(shelf.gym().id()), 0);
            AlertDialog ask = askToDelete(a, menuOf(a, chip(decor, "운동"), true), null);
            ask.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
            assertNull(book.feed(shelf.gym().id()));
            player.like(); settle();
            // (A next video marks itself played the same way, book.playedNow: tools/MyTubeListsRegression; no page loads in a test.)
            for (String file : new String[]{"feed-", "taste-", "pins-"}) assertFalse(file + "<운동>.json made again", new java.io.File(book.dir(), file + shelf.gym().id() + ".json").exists());
            assertNull("still gone", book.feed(shelf.gym().id()));
        } finally { playing(null, List.of(), -1); c.pause().stop().destroy(); }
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
        /** Which requests are held (their first line, "CONNECT host:443 …"); the others are refused at once. All by default. */
        volatile java.util.function.Predicate<String> holds = head -> true;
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
                if (hold && holds.test(head.toString())) {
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
