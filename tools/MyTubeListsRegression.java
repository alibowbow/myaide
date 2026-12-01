package dev.jun.gyeot.core;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * 마이튜브's 저장 목록 (core/MyTubeBook, MyTube): 준's own lists of saved videos (준: "마이튜브 저장목록 편집이 안돼", "새로운
 * 저장목록 만들고 싶은데"). A list made by hand appears at the end of the 저장 row, empty, once per name; renaming keeps
 * everything in it; moving a list moves it in the 저장 row (it used to swap with a 추천 feed the row does not show, so the row
 * never changed); a video moves between lists without being lost and is reordered in its list; and the AI never lands on one
 * of 준's lists by a near name, never rewrites one as a feed, never renames one while ordering the feeds. Run by tools/build.py.
 */
final class MyTubeListsRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("mytube-lists").toFile();
        try {
            making(new MyTubeBook(new File(dir, "making")));
            renaming(new MyTubeBook(new File(dir, "renaming")));
            ordering(new MyTubeBook(new File(dir, "ordering")));
            videos(new MyTubeBook(new File(dir, "videos")));
            deleting(new MyTubeBook(new File(dir, "deleting")));
            deletedStaysGone(new MyTubeBook(new File(dir, "gone")));
            theAi(new MyTubeBook(new File(dir, "ai")));
            keepsAll(new MyTubeBook(new File(dir, "all")));
            savingByName(new MyTubeBook(new File(dir, "named")));
            fromBefore(new MyTubeBook(new File(dir, "before")));
        } finally { delete(dir); }
        System.out.println("MyTube saved-list regression checks passed: " + checked);
    }

    static MyTube.Video video(String id, String title) { return new MyTube.Video(id, title, "채널", "", "3:00", "", ""); }
    static List<String> names(List<MyTube.Feed> feeds) { List<String> out = new ArrayList<>(); for (MyTube.Feed f : feeds) out.add(f.name()); return out; }
    static List<String> titles(List<MyTube.Video> videos) { List<String> out = new ArrayList<>(); for (MyTube.Video v : videos) out.add(v.title()); return out; }
    static List<String> feedNames(MyTubeBook book) { List<String> out = new ArrayList<>(); for (MyTube.Feed f : book.feeds()) if (!f.saved()) out.add(f.name()); return out; }

    /** ＋ 새 목록: at the end of the 저장 row, empty, ready for videos and channels; one list per name; 준's. */
    static void making(MyTubeBook book) throws Exception {
        book.save(new MyTube.Feed("", "AI 뉴스", MyTube.Kind.NEWS, "AI 소식", "", 3));
        MyTube.Feed kept = book.makeList("저장", false);
        MyTube.Feed gym = book.makeList("  운동  ", true);
        same(List.of("저장", "운동"), names(book.lists()), "a new list at the end of the 저장 row, its name trimmed");
        check(gym.saved() && gym.kind() == MyTube.Kind.SAVED, "a 저장 목록, not a feed the AI fills");
        check(book.pinned(gym.id()).isEmpty() && book.videos(gym.id()).isEmpty() && book.sources(gym.id()).isEmpty(), "made empty");
        check(book.mine(gym.id()), "made by 준: his");
        check(!book.mine(kept.id()), "a list the AI named while saving is not his");
        same(gym.id(), book.makeList("운동", true).id(), "the same name again is the list there");
        same(gym.id(), book.makeList("운 동", false).id(), "spaces and case aside, the same list (the AI's new name too)");
        same(2, book.lists().size(), "never a second list of one name");
        same(kept.id(), book.makeList("저장", true).id(), "준 naming the AI's list");
        check(book.mine(kept.id()), "makes it his");
        book.keep(gym.id(), video("aaaaaaaaaaa", "스쿼트"));
        book.addSource(gym.id(), new MyTube.Channel("", "핏채널", "/@fit", "@fit", "", ""));
        same(List.of("스쿼트"), titles(book.videos(gym.id())), "it takes a video at once");
        same(1, book.sources(gym.id()).size(), "and a channel");
        same(gym.id(), book.savedIn("aaaaaaaaaaa").id(), "where a video is saved");
        check(book.savedIn("zzzzzzzzzzz") == null, "a video saved nowhere");
        try { book.makeList("  ", true); check(false, "an empty name makes nothing"); } catch (java.io.IOException expected) { check(expected.getMessage().contains("이름"), "says why"); }
        same(2, book.lists().size(), "nothing made for an empty name");
    }

    /** 이름 바꾸기: the id and all it holds stay; another list's name is refused. */
    static void renaming(MyTubeBook book) throws Exception {
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true);
        book.keep(gym.id(), video("aaaaaaaaaaa", "스쿼트"));
        book.addSource(gym.id(), new MyTube.Channel("", "핏채널", "/@fit", "@fit", "", ""));
        book.liveWatch(gym.id(), true);
        MyTube.Feed renamed = book.renameList(gym.id(), " 헬스 ");
        same(gym.id(), renamed.id(), "the same list");
        same("헬스", book.feed(gym.id()).name(), "its new name, trimmed");
        same(List.of("헬스", "요리"), names(book.lists()), "in its place");
        same(List.of("스쿼트"), titles(book.pinned(gym.id())), "its videos kept");
        same(1, book.sources(gym.id()).size(), "its channels kept");
        check(book.liveWatch(gym.id()) && book.mine(gym.id()), "its 라이브만 보기 and its owner kept");
        check(book.liked(gym.id(), "aaaaaaaaaaa"), "its likes kept");
        try { book.renameList(gym.id(), "요 리"); check(false, "another list's name"); } catch (java.io.IOException expected) { check(expected.getMessage().contains("요리"), "names the list there"); }
        try { book.renameList(gym.id(), ""); check(false, "an empty name"); } catch (java.io.IOException expected) {}
        same("헬스", book.feed(gym.id()).name(), "unchanged by a refused name");
        same("요리", book.feed(cook.id()).name(), "the other list untouched");
    }

    /** 앞으로 · 뒤로: a list moves in the 저장 row, a feed in the 추천 row; each row keeps the other's order. */
    static void ordering(MyTubeBook book) throws Exception {
        MyTube.Feed news = book.save(new MyTube.Feed("", "AI 뉴스", MyTube.Kind.NEWS, "AI", "", 3));
        MyTube.Feed kept = book.makeList("저장", false);
        MyTube.Feed music = book.save(new MyTube.Feed("", "내 음악", MyTube.Kind.MUSIC, "노래", "", 0));
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true);
        // 준's probe on the old code: two 앞으로 left the 저장 row 저장 · 운동 · 요리 (운동 swapped with 내 음악, then with 저장's place behind it).
        check(book.move(gym.id(), true), "운동 moves");
        same(List.of("운동", "저장", "요리"), names(book.lists()), "one place earlier in the 저장 row");
        same(List.of("AI 뉴스", "내 음악"), feedNames(book), "the 추천 row as it was");
        check(!book.move(gym.id(), true), "already first: no move");
        check(book.move(gym.id(), false), "and back");
        same(List.of("저장", "운동", "요리"), names(book.lists()), "one place later");
        check(book.move(kept.id(), false) && book.move(kept.id(), false), "저장 to the end");
        same(List.of("운동", "요리", "저장"), names(book.lists()), "저장 last: it is not pinned first");
        check(!book.move(kept.id(), false), "already last");
        check(book.move(music.id(), true), "a 추천 feed moves");
        same(List.of("내 음악", "AI 뉴스"), feedNames(book), "past the other 추천 feed, not past a list");
        same(List.of("운동", "요리", "저장"), names(book.lists()), "the 저장 row as it was");
        book.orderLists(List.of(kept.id(), cook.id()));
        same(List.of("저장", "요리", "운동"), names(book.lists()), "an order given; the rest after");
        same(List.of("내 음악", "AI 뉴스"), feedNames(book), "the 추천 row untouched");
        // 피드 정리 (the AI's order of the 추천 row) never moves or renames a list, whatever it answers.
        List<MyTube.Feed> feedsOnly = new ArrayList<>(); for (MyTube.Feed f : book.feeds()) if (!f.saved()) feedsOnly.add(f);
        MyTube.Order order = MyTube.order("{\"order\":[\"" + news.id() + "\",\"" + gym.id() + "\",\"" + music.id() + "\"],\"rename\":{\"" + gym.id() + "\":\"AI가 지은 이름\",\"" + news.id() + "\":\"AI 소식\"}}", feedsOnly);
        check(!order.ids().contains(gym.id()) && !order.renames().containsKey(gym.id()), "the AI's order holds no list");
        book.arrange(order.ids(), order.renames());
        same(List.of("저장", "요리", "운동"), names(book.lists()), "the lists' order kept through 피드 정리");
        same(List.of("AI 소식", "내 음악"), feedNames(book), "the 추천 row ordered and renamed");
    }

    /** Inside a list: a video moved to another list (or a new one) is never lost, and reordered in its list. */
    static void videos(MyTubeBook book) throws Exception {
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true), live = book.makeList("코인 라이브", true);
        book.liveWatch(live.id(), true);
        for (String[] v : new String[][]{{"ccccccccccc", "런지"}, {"bbbbbbbbbbb", "김치찌개"}, {"aaaaaaaaaaa", "스쿼트"}}) book.keep(gym.id(), video(v[0], v[1]));
        same(List.of("스쿼트", "김치찌개", "런지"), titles(book.pinned(gym.id())), "newest first");
        MyTube.Video moved = book.moveVideo(gym.id(), cook.id(), "bbbbbbbbbbb");
        same("김치찌개", moved == null ? null : moved.title(), "the video moved");
        same(List.of("스쿼트", "런지"), titles(book.pinned(gym.id())), "gone from where it was");
        same(List.of("스쿼트", "런지"), titles(book.videos(gym.id())), "and from what that list shows");
        same(List.of("김치찌개"), titles(book.pinned(cook.id())), "kept where it went");
        same(List.of("김치찌개"), titles(book.videos(cook.id())), "shown there at once");
        check(book.liked(cook.id(), "bbbbbbbbbbb"), "liked there, as 저장 does");
        check(book.moveVideo(gym.id(), gym.id(), "aaaaaaaaaaa") == null, "into its own list: nothing");
        check(book.moveVideo(gym.id(), cook.id(), "zzzzzzzzzzz") == null, "a video the list does not hold: nothing");
        same(List.of("스쿼트", "런지"), titles(book.pinned(gym.id())), "nothing lost by either");
        // Into a 라이브만 보기 list: kept among its saved videos (목록 편집 lists them), not among the broadcasts it shows.
        book.moveVideo(gym.id(), live.id(), "ccccccccccc");
        same(List.of("런지"), titles(book.pinned(live.id())), "kept in the live list");
        check(book.videos(live.id()).isEmpty(), "not shown as a broadcast");
        // Into a list made for it (새 목록…).
        MyTube.Feed made = book.makeList("하체", true);
        book.moveVideo(gym.id(), made.id(), "aaaaaaaaaaa");
        same(List.of("스쿼트"), titles(book.pinned(made.id())), "in the new list");
        check(book.pinned(gym.id()).isEmpty(), "운동 now empty, as moved");
        // Reordering.
        for (String[] v : new String[][]{{"ddddddddddd", "셋"}, {"eeeeeeeeeee", "둘"}, {"fffffffffff", "하나"}}) book.keep(gym.id(), video(v[0], v[1]));
        same(List.of("하나", "둘", "셋"), titles(book.pinned(gym.id())), "three saved");
        check(book.shift(gym.id(), "ddddddddddd", true), "셋 up");
        same(List.of("하나", "셋", "둘"), titles(book.pinned(gym.id())), "one place earlier");
        same(List.of("하나", "셋", "둘"), titles(book.videos(gym.id())), "what the list shows follows");
        check(!book.shift(gym.id(), "fffffffffff", true), "the first cannot go up");
        check(book.shift(gym.id(), "fffffffffff", false), "하나 down");
        same(List.of("셋", "하나", "둘"), titles(book.videos(gym.id())), "one place later");
        check(book.toTop(gym.id(), "eeeeeeeeeee"), "둘 to the top");
        same(List.of("둘", "셋", "하나"), titles(book.pinned(gym.id())), "first");
        same(List.of("둘", "셋", "하나"), titles(book.videos(gym.id())), "shown first");
        check(!book.toTop(gym.id(), "eeeeeeeeeee"), "already first");
        // A live list's order of saved videos changes; what it shows (the broadcasts on air) is its own.
        book.keep(live.id(), video("ggggggggggg", "방송 다시보기"));
        book.videos(live.id(), List.of(new MyTube.Video("hhhhhhhhhhh", "지금 방송", "코인", "", MyTube.LIVE, "", "")), 1L);
        check(book.shift(live.id(), "ccccccccccc", true), "a live list's saved video up");
        same(List.of("런지", "방송 다시보기"), titles(book.pinned(live.id())), "its saved order");
        same(List.of("지금 방송"), titles(book.videos(live.id())), "its broadcasts as they were");
        book.unpin(gym.id(), "ddddddddddd");
        same(List.of("둘", "하나"), titles(book.pinned(gym.id())), "a video taken out");
    }

    /** 목록 지우기: the list and its files go; the others stay. */
    static void deleting(MyTubeBook book) throws Exception {
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true);
        book.keep(gym.id(), video("aaaaaaaaaaa", "스쿼트")); book.keep(cook.id(), video("bbbbbbbbbbb", "찌개"));
        book.remove(gym.id());
        same(List.of("요리"), names(book.lists()), "the list gone");
        check(!new File(book.dir(), "pins-" + gym.id() + ".json").exists() && !new File(book.dir(), "feed-" + gym.id() + ".json").exists(), "its files gone");
        same(List.of("찌개"), titles(book.pinned(cook.id())), "the other list as it was");
        MyTube.Feed again = book.makeList("운동", true);
        check(book.pinned(again.id()).isEmpty() && book.videos(again.id()).isEmpty(), "a list made again by the name starts empty");
        check(!again.id().equals(cook.id()), "with an id of its own, never another list's");
        same(List.of("찌개"), titles(book.pinned(cook.id())), "요리 untouched by it");
    }

    /**
     * A deleted list stays gone, its files too: what still writes for it afterwards (a 라이브만 보기 check that ends after the
     * delete, the player still on its videos marking one played or liked, a 저장 the AI chose it for before it went) brings none
     * of them back (검토: "A deleted list's data is written back as orphan files after the delete"). A 저장 into it is refused,
     * so the screen says so instead of "저장했어요" with the video in no list.
     */
    static void deletedStaysGone(MyTubeBook book) throws Exception {
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true);
        MyTube.Video squat = video("aaaaaaaaaaa", "스쿼트");
        book.keep(gym.id(), squat); book.liveWatch(gym.id(), true);
        book.remove(gym.id());
        book.videos(gym.id(), List.of(squat), System.currentTimeMillis()); // its check, ending after the delete
        book.playedNow(gym.id(), squat.id()); book.mark(gym.id(), squat, true); // the player still on its videos
        book.addSource(gym.id(), new MyTube.Channel("", "핏채널", "/@fit", "@fit", "", ""));
        boolean refused = false;
        try { book.keep(gym.id(), video("bbbbbbbbbbb", "런지")); } catch (java.io.IOException gone) { refused = true; }
        check(refused, "a 저장 into a deleted list is refused, not said done with the video in no list");
        for (String file : new String[]{"feed-", "taste-", "pins-"}) check(!new File(book.dir(), file + gym.id() + ".json").exists(), file + gym.id() + ".json not made again");
        same(List.of("요리"), names(book.lists()), "still gone");
        check(book.savedIn("bbbbbbbbbbb") == null, "the refused video in no list");
        // Lists and feeds that are there are written as before; a list made again by the name is a new one.
        book.keep(cook.id(), squat); book.playedNow(cook.id(), squat.id());
        same(List.of("스쿼트"), titles(book.pinned(cook.id())), "another list kept into as before");
        same(List.of(squat.id()), book.played(cook.id()), "and played");
        book.playedNow(MyTube.SEARCH_FEED, squat.id());
        same(List.of(squat.id()), book.played(MyTube.SEARCH_FEED), "what plays from a search is remembered as before");
        MyTube.Feed again = book.makeList("운동", true);
        check(!again.id().equals(gym.id()), "made again: a new id");
        book.keep(again.id(), squat);
        same(List.of("스쿼트"), titles(book.pinned(again.id())), "kept into");
    }

    /** The AI: list_create and save into a named list; never a near name onto 준's list, never his list rewritten as a feed. */
    static void theAi(MyTubeBook book) throws Exception {
        MyTube.Feed news = book.save(new MyTube.Feed("", "운동 뉴스", MyTube.Kind.NEWS, "운동 소식", "", 3));
        MyTube.Feed gym = book.makeList("운동", true);
        List<MyTube.Feed> feeds = book.feeds();
        MyTube.Plan plan = MyTube.plan("{\"reply\":\"만들었어요\",\"actions\":[{\"do\":\"list_create\",\"name\":\"운동 영상\"},{\"do\":\"save\",\"list\":\"운동\"}]}");
        same(2, plan.actions().size(), "list_create and save are actions");
        same("list_create", plan.actions().get(0).optString("do"), "list_create kept");
        same("운동", plan.actions().get(1).optString("list"), "save keeps the list named");
        check(MyTube.AGENT.contains("list_create") && MyTube.AGENT.contains("\"list\""), "the AI is told both");
        same(gym.id(), MyTube.listNamed(feeds, "운 동").id(), "a list by its name, spaces aside");
        check(MyTube.listNamed(feeds, "운동 뉴스") == null, "a feed is not a list");
        check(MyTube.listNamed(feeds, "운동 영상") == null, "never a near name");
        // The old lookup took '운동 영상' (no such feed) for 준's list 운동 by a near name, and feed_edit renamed it.
        same(news.id(), MyTube.feedToChange(feeds, "운동 뉴스").id(), "a feed by its name");
        same(gym.id(), MyTube.feedToChange(feeds, "운동").id(), "a list by its exact name");
        same(gym.id(), MyTube.feedToChange(feeds, gym.id()).id(), "a list by its id");
        check(MyTube.feedToChange(feeds, "운동 영상") == null, "a near name never lands on a list");
        same(news.id(), MyTube.feedToChange(feeds, "운동뉴스 피드").id(), "a near name still finds a 추천 feed");
        // "이거 운동 목록에 넣어 줘" names 준's list: the feed fixer (which rewrites a feed and may rename it) never takes it.
        check(MyTube.wantsFeedChange("이거 운동 목록에 넣어 줘"), "words that read as a feed change");
        check(MyTube.feedMentioned(List.of(gym), "이거 운동 목록에 넣어 줘") == null, "a list is never the feed mentioned");
        same(news.id(), MyTube.feedMentioned(feeds, "운동 뉴스에서 광고는 빼 줘").id(), "a 추천 feed still is");
        // 저장's AI naming a list that is there (spaces aside) puts it there: no second list.
        List<MyTube.Feed> lists = book.lists();
        MyTube.SavePick pick = MyTube.savePick("{\"new\":{\"name\":\"운 동\"}}", lists);
        check(pick != null && pick.made() != null, "the AI named a new list");
        same(gym.id(), book.makeList(pick.made().name(), false).id(), "it is the list there");
        check(book.mine(gym.id()), "still 준's");
        same(1, book.lists().size(), "one list");
        // A 저장 목록 changed by the AI keeps all but its name; it gathers nothing.
        JSONObject edit = new JSONObject().put("do", "feed_edit").put("feed", gym.id()).put("about", "스쿼트는 빼 줘").put("days", 1);
        MyTube.Feed edited = MyTube.feedEdited(gym, edit);
        same(gym, edited, "what it holds is not the AI's to rewrite");
    }

    /**
     * No count limit on what 준 keeps (CLAUDE.md: 저장 개수 제한은 두지 않는다): a list kept 200 saved videos and dropped the
     * oldest without a word past that, now also reached by moving videos; its channels stopped at 20 the same way (검토).
     */
    static void keepsAll(MyTubeBook book) throws Exception {
        MyTube.Feed gym = book.makeList("운동", true), cook = book.makeList("요리", true);
        for (int i = 1; i <= 230; i++) book.keep(gym.id(), video(String.format("v%010d", i), "영상 " + i));
        same(230, book.pinned(gym.id()).size(), "every saved video kept");
        same("영상 1", book.pinned(gym.id()).get(229).title(), "the oldest still there");
        same(230, book.videos(gym.id()).size(), "and shown");
        book.keep(cook.id(), video("zzzzzzzzzzz", "옮길 영상"));
        book.moveVideo(cook.id(), gym.id(), "zzzzzzzzzzz");
        same(231, book.pinned(gym.id()).size(), "a video moved in takes no other's place");
        same("영상 1", book.pinned(gym.id()).get(230).title(), "the oldest still there after a move");
        for (int i = 1; i <= 26; i++) book.addSource(gym.id(), new MyTube.Channel("", "채널 " + i, "/@c" + i, "@c" + i, "", ""));
        same(26, book.sources(gym.id()).size(), "every channel kept");
        same("/@c1", book.sources(gym.id()).get(0).path(), "the first channel still there");
    }

    /**
     * The AI's save into a list by name, as 준 said it ("이거 운동 목록에 저장해" → {"do":"save","list":"운동 목록"}): into 운동, not a
     * second list ‘운동 목록’ that would hold the video while 운동 does not (검토). A name not there makes that list, without 목록.
     */
    static void savingByName(MyTubeBook book) throws Exception {
        MyTube.Feed kept = book.makeList("저장", false), gym = book.makeList("운동", true), later = book.makeList("나중에 볼 영상", true);
        for (String said : new String[]{"운동", "운동 목록", "운동목록", "운동 영상", "운동 영상 목록", " 운동  리스트 ", "운동 재생목록", "운동 플레이리스트", "운동 videos", gym.id()})
            same(gym.id(), book.listToSave(said).id(), "‘" + said + "’ is 운동");
        same(later.id(), book.listToSave("나중에 볼 영상").id(), "a name with 영상 in it, as it is");
        same(later.id(), book.listToSave("나중에 볼 영상 목록").id(), "and with 목록 after it");
        same(kept.id(), book.listToSave("저장 목록").id(), "저장 목록 is the list 저장");
        check(!book.mine(kept.id()), "saving into the AI's list leaves it the AI's");
        same(3, book.lists().size(), "no list made for any of those");
        MyTube.Feed made = book.listToSave("홈트 목록");
        same("홈트", made.name(), "a new list without 목록");
        check(book.mine(made.id()), "named by 준: his");
        same("버킷리스트", book.listToSave("버킷리스트").name(), "a name that ends in 리스트 stays whole");
        same("하체 운동", book.listToSave("하체 운동").name(), "another name is another list");
        same(6, book.lists().size(), "three made");
        same("운동", MyTube.newListName("운동 목록"), "the new name");
        same("목록", MyTube.newListName("목록"), "only the word: kept");
        check(MyTube.listToSave(book.lists(), "  ") == null, "no name: none");
        // A rename or a delete still never takes a near name.
        check(MyTube.feedToChange(book.feeds(), "운동 목록") == null, "a near name is not a list to rename or delete");
    }

    /**
     * Lists from before carry no mark of whose they are: the old 마이튜브 made lists for 준 (the channel 저장 sheet's 새 목록) and
     * renamed them (목록 편집), so each counts as his from the update on (the AI asks before renaming it); 저장 stays the app's.
     */
    static void fromBefore(MyTubeBook book) throws Exception {
        MyTube.Feed kept = book.save(MyTube.savedList("저장")), coin = book.save(MyTube.savedList("코인 라이브")), named = book.save(MyTube.savedList("헬스"));
        MyTube.Feed news = book.save(new MyTube.Feed("", "AI 뉴스", MyTube.Kind.NEWS, "AI", "", 3));
        check(!book.mine(coin.id()), "no mark before");
        same(2, book.claimLists(), "two lists marked");
        check(book.mine(coin.id()) && book.mine(named.id()), "his");
        check(!book.mine(kept.id()), "저장 is the app's");
        check(!book.mine(news.id()), "a 추천 feed is no list");
        MyTube.Feed later = book.makeList("AI가 지은 목록", false);
        same(0, book.claimLists(), "once: nothing marked again");
        check(!book.mine(later.id()), "a list the AI names later is not his");
        same(0, new MyTubeBook(book.dir()).claimLists(), "also when 마이튜브 opens again");
        check(!book.mine(later.id()), "still the AI's");
    }

    static void delete(File f) { File[] in = f.listFiles(); if (in != null) for (File c : in) delete(c); f.delete(); }
}
