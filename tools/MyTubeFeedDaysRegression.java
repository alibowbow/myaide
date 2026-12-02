package dev.jun.gyeot.core;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.json.JSONObject;

/**
 * 마이튜브 피드의 기간 (core/MyTube): 준: "피드 추가하려는데 기간설정이 안 돼". Only 최신 소식 had a period: a new feed starts as
 * 영상 추천, whose sheet had no 기간 row, and a feed was saved with days only when it was 최신 소식. Now 영상 추천 and 음악 keep
 * the period chosen (제한 없음 unless chosen) and 최신 소식 one always; the search asks YouTube for uploads in it, every
 * candidate is trimmed to it before the AI chooses (so the AI cannot pass it by), the AI is told it, and the feed keeps it.
 * A live broadcast and a 저장 목록 have none. On the old code this does not compile (no Feed.window, searchUrl(query, feed),
 * inPeriod). Run by tools/build.py.
 */
final class MyTubeFeedDaysRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    private static MyTube.Feed feed(MyTube.Kind kind, int days) { return new MyTube.Feed("f1", "피드", kind, "원하는 것", "", days); }
    private static MyTube.Video video(String id, String published) { return new MyTube.Video(id, "영상 " + id, "채널", published, "5:00", "1만회", ""); }
    private static String filter(String url) { return url.substring(url.indexOf("&sp=") + 4); }

    public static void main(String[] args) throws Exception {
        periods();
        search();
        trimmed();
        told();
        kept();
        theAi();
        System.out.println("MyTube feed period regression checks passed: " + checked);
    }

    /** Which feeds have a period, and how it reads. */
    static void periods() {
        same(7, feed(MyTube.Kind.VIDEOS, 7).window(), "영상 추천 keeps the period chosen");
        same(0, feed(MyTube.Kind.VIDEOS, 0).window(), "영상 추천 with none: any time");
        same(365, feed(MyTube.Kind.MUSIC, 365).window(), "음악 keeps the period chosen");
        same(0, feed(MyTube.Kind.MUSIC, 0).window(), "음악 with none: any time");
        same(3, feed(MyTube.Kind.NEWS, 3).window(), "최신 소식 its period");
        same(1, feed(MyTube.Kind.NEWS, 0).window(), "최신 소식 always has one");
        same(0, feed(MyTube.Kind.LIVE, 7).window(), "no period for 라이브 방송");
        same(0, feed(MyTube.Kind.SAVED, 7).window(), "no period for a 저장 목록");
        same(0, new MyTube.Feed("f2", "시황 라이브", MyTube.Kind.NEWS, "증시 생방송", "", 3).window(), "a live-only feed searches broadcasts on air, not uploads");
        check(MyTube.Kind.VIDEOS.dated() && MyTube.Kind.NEWS.dated() && MyTube.Kind.MUSIC.dated(), "영상 추천, 최신 소식 and 음악 take a period");
        check(!MyTube.Kind.LIVE.dated() && !MyTube.Kind.SAVED.dated(), "라이브 방송 and 저장 목록 do not");
        same("제한 없음", MyTube.period(0), "no period"); same("7일", MyTube.period(7), "days"); same("1년", MyTube.period(365), "a year");
        same(" (최근 7일)", feed(MyTube.Kind.VIDEOS, 7).periodNote(), "shown after the feed's name");
        same("", feed(MyTube.Kind.VIDEOS, 0).periodNote(), "nothing shown without one");
        check(List.of(0, 1, 3, 7, 30, 365).equals(java.util.Arrays.stream(MyTube.OPEN_DAYS).boxed().toList()), "영상 추천·음악: 제한 없음, 1일, 3일, 7일, 30일, 1년");
        check(java.util.Arrays.stream(MyTube.NEWS_DAYS).allMatch(d -> d > 0), "최신 소식 has no 제한 없음");
    }

    /** The search asks YouTube for uploads in the period: today, this week, this month, this year; none, videos only. */
    static void search() {
        same("EgQIAxAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.VIDEOS, 7))), "영상 추천 7일: this week");
        same("EgQIAhAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.VIDEOS, 1))), "1일: today");
        same("EgQIAxAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.MUSIC, 3))), "음악 3일: this week");
        same("EgQIBBAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.MUSIC, 30))), "30일: this month");
        same("EgQIBRAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.VIDEOS, 365))), "1년: this year");
        same("EgIQAQ%3D%3D", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.VIDEOS, 0))), "영상 추천 with none: videos only");
        same("EgIQAQ%3D%3D", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.MUSIC, 0))), "음악 with none: videos only");
        same("EgQIAxAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.NEWS, 7))), "최신 소식 as before");
        same("EgQIAhAB", filter(MyTube.searchUrl("ai agent", feed(MyTube.Kind.NEWS, 0))), "최신 소식 a day at least");
        same("EgIQAQ%3D%3D", filter(MyTube.searchUrl("ai agent", 0)), "직접 검색: videos only");
        MyTube.Feed live = feed(MyTube.Kind.LIVE, 7);
        same(MyTube.liveSearchUrl("ai agent"), MyTube.searchUrl("ai agent", live), "a live feed searches broadcasts on air");
        check(MyTube.searchUrl("ai agent", feed(MyTube.Kind.VIDEOS, 7)).startsWith("https://www.youtube.com/results?search_query=ai+agent&sp="), "YouTube's search page");
    }

    /** Every candidate is trimmed to the period before the AI chooses: the AI only ever sees videos in it. */
    static void trimmed() {
        List<MyTube.Video> listed = List.of(video("a", "2일 전"), video("b", "10일 전"), video("c", ""), video("d", "3 weeks ago"), video("e", "11개월 전"), video("f", "2년 전"));
        same(List.of("a"), ids(MyTube.inPeriod(feed(MyTube.Kind.VIDEOS, 7), listed)), "영상 추천 7일");
        same(List.of("a", "b", "d", "e"), ids(MyTube.inPeriod(feed(MyTube.Kind.MUSIC, 365), listed)), "음악 1년 (a video with no age is left out)");
        same(List.of("a", "b", "c", "d", "e", "f"), ids(MyTube.inPeriod(feed(MyTube.Kind.VIDEOS, 0), listed)), "영상 추천 with none: all of it");
        same(List.of("a"), ids(MyTube.inPeriod(feed(MyTube.Kind.NEWS, 3), listed)), "최신 소식 as before");
        List<MyTube.Video> onAir = List.of(new MyTube.Video("l", "생방송", "채널", "", MyTube.LIVE, "", ""));
        same(List.of("l"), ids(MyTube.inPeriod(new MyTube.Feed("f2", "시황 라이브", MyTube.Kind.NEWS, "증시 생방송", "", 3), onAir)), "a broadcast on air (no age) is kept in a live-only feed");
    }
    private static List<String> ids(List<MyTube.Video> videos) { return videos.stream().map(MyTube.Video::id).toList(); }

    /** The AI is told the period when it writes the searches and when it chooses, and the rules say to keep to it. */
    static void told() {
        MyTube.Taste none = new MyTube.Taste(List.of(), List.of());
        String queries = MyTube.queriesInput(feed(MyTube.Kind.VIDEOS, 7), "", List.of(), none, "2026-12-01");
        check(queries.contains("영상 추천 (최근 7일)"), "searches told the period: " + queries);
        String picks = MyTube.picksInput(feed(MyTube.Kind.MUSIC, 365), List.of(video("a", "2일 전")), "", none, 20, "2026-12-01");
        check(picks.contains("음악 (최근 1년 안에 올라온 것만)"), "choosing told the period: " + picks);
        check(!MyTube.queriesInput(feed(MyTube.Kind.VIDEOS, 0), "", List.of(), none, "2026-12-01").contains("최근"), "no period, nothing said");
        check(MyTube.PICKS.contains("When the feed has a period"), "the AI's rules: keep to the period whatever the kind");
        check(MyTube.QUERIES.contains("When the feed has a period"), "the searches' rules: what came out in the period");
        String screen = MyTube.agentInput("", List.of(feed(MyTube.Kind.VIDEOS, 7)), null, "", "", List.of(), List.of(), "2026-12-01");
        check(screen.contains("영상 추천 (최근 7일)"), "마이튜브's AI sees the period of a 영상 추천 feed: " + screen);
    }

    /** Saved and read back with its period; a feed from before (영상 추천 with 0) stays any time. */
    static void kept() throws Exception {
        File dir = Files.createTempDirectory("mytube-days").toFile();
        try {
            MyTubeBook book = new MyTubeBook(dir);
            MyTube.Feed videos = book.save(new MyTube.Feed("", "AI 에이전트", MyTube.Kind.VIDEOS, "AI 에이전트 시연", "", 7));
            MyTube.Feed music = book.save(new MyTube.Feed("", "요즘 노래", MyTube.Kind.MUSIC, "새 노래", "", 30));
            MyTubeBook again = new MyTubeBook(dir);
            same(7, again.feed(videos.id()).days(), "영상 추천 keeps 7일");
            same(30, again.feed(music.id()).days(), "음악 keeps 30일");
            same(7, MyTube.Feed.of(videos.json()).window(), "and its period from its JSON");
            // 피드 정리 reorders and renames: the period stays.
            again.arrange(List.of(music.id(), videos.id()), java.util.Map.of(videos.id(), "AI 에이전트 시연"));
            same(7, new MyTubeBook(dir).feed(videos.id()).days(), "피드 정리's rename keeps 7일");
        } finally { delete(dir); }
    }

    /** 마이튜브's AI makes and changes a feed's period for 영상 추천 and 음악 too ("최근 일주일 영상만"), never for a live feed. */
    static void theAi() throws Exception {
        same(7, MyTube.feedFrom(new JSONObject().put("name", "AI 에이전트").put("kind", "VIDEOS").put("about", "시연").put("days", 7)).days(), "made with 7일");
        same(0, MyTube.feedFrom(new JSONObject().put("name", "AI 에이전트").put("kind", "VIDEOS").put("about", "시연")).days(), "made with none");
        same(30, MyTube.feedFrom(new JSONObject().put("name", "새 노래").put("kind", "MUSIC").put("days", 30)).days(), "음악 made with 30일");
        same(0, MyTube.feedFrom(new JSONObject().put("name", "라이브").put("kind", "LIVE").put("days", 7)).days(), "라이브 방송 has none");
        MyTube.Feed videos = feed(MyTube.Kind.VIDEOS, 0);
        same(3, MyTube.feedEdited(videos, new JSONObject().put("days", 3)).days(), "영상 추천 changed to 3일");
        same(0, MyTube.feedEdited(feed(MyTube.Kind.VIDEOS, 7), new JSONObject().put("days", 0)).days(), "and back to any time");
        same(7, MyTube.feedEdited(feed(MyTube.Kind.VIDEOS, 7), new JSONObject().put("about", "다른 것")).days(), "kept when not named");
        same(3, MyTube.feedEdited(feed(MyTube.Kind.NEWS, 3), new JSONObject().put("days", 0)).days(), "최신 소식 keeps its period on a 0 (not shrunk to 1일)");
        same(14, MyTube.feedEdited(feed(MyTube.Kind.NEWS, 3), new JSONObject().put("days", 14)).days(), "최신 소식 changed to 14일");
        same(7, MyTube.feedFrom(new JSONObject().put("name", "AI 뉴스").put("kind", "NEWS").put("days", 0)).days(), "최신 소식 made with 0: 7일, not 1일");
        same(7, MyTube.feedFrom(new JSONObject().put("name", "AI 뉴스").put("kind", "NEWS")).days(), "최신 소식 made with none: 7일");
        // The AI copies the example's values: the feed_create example must not hand a 영상 추천 or 음악 feed a period nobody asked for.
        String create = MyTube.AGENT.substring(MyTube.AGENT.indexOf("{\"do\":\"feed_create\""), MyTube.AGENT.indexOf("makes a feed"));
        check(create.contains("\"days\":0"), "feed_create's example has no period: " + create);
        check(MyTube.AGENT.contains("VIDEOS and MUSIC 0 (any time) unless the user asks for recent ones"), "the AI knows 영상 추천 and 음악 take a period");
        // 피드 정리 sees each feed's period (two feeds alike but for it are told apart) and keeps it: a rename keeps days.
        check(MyTube.organizeInput(List.of(feed(MyTube.Kind.VIDEOS, 7))).contains("영상 추천 (최근 7일)"), "피드 정리 sees the period");
        // A wish about how recent a named feed is, left undone by the answer, is done as days (not written into the description).
        check(MyTube.wantsFeedChange("AI 에이전트 피드는 최근 일주일 영상만 보여 줘"), "a wish about the period");
        check(MyTube.wantsFeedChange("AI 에이전트 피드 기간 없애 줘"), "a wish to drop the period");
        check(MyTube.FEED_FIX.contains("give days"), "the one-feed change can set days");
        check(MyTube.feedFixInput(feed(MyTube.Kind.VIDEOS, 7), "").contains("기간: 최근 7일"), "and is told the period now");
        check(MyTube.feedFixInput(feed(MyTube.Kind.VIDEOS, 0), "").contains("기간: 제한 없음"), "or that it has none");
        String week = "피드 최근 일주일 영상만 보여 줘";
        JSONObject fix = MyTube.feedFix(feed(MyTube.Kind.VIDEOS, 0), "{\"about\":\"\",\"name\":\"\",\"days\":7,\"reply\":\"최근 7일로 바꿨어요\"}", week);
        check(fix != null && fix.optInt("days") == 7 && !fix.has("about"), "days alone is a change: " + fix);
        same(7, MyTube.feedEdited(feed(MyTube.Kind.VIDEOS, 0), fix).days(), "and is kept");
        check(MyTube.feedFix(feed(MyTube.Kind.VIDEOS, 7), "{\"days\":7}", week) == null, "the same period is no change");
        check(MyTube.feedFix(feed(MyTube.Kind.LIVE, 0), "{\"days\":7}", week) == null, "a live feed takes none");
        check(MyTube.feedFix(feed(MyTube.Kind.NEWS, 3), "{\"days\":0}", "피드 기간 없애 줘") == null, "최신 소식 keeps one");
        // A days the user never asked for (copied from an example) is not a change: "주식 뉴스는 빼 줘" changes only what it gathers.
        JSONObject only = MyTube.feedFix(feed(MyTube.Kind.VIDEOS, 0), "{\"about\":\"AI 에이전트 시연. 주식 뉴스는 제외\",\"days\":7}", "피드에 주식 뉴스는 빼 줘");
        check(only != null && !only.has("days"), "no period unless asked: " + only);
        check(!MyTube.FEED_FIX.contains("\"days\":7"), "the one-feed change's example has no days to copy");
    }

    private static void delete(File f) { File[] in = f.listFiles(); if (in != null) for (File c : in) delete(c); f.delete(); }
}
