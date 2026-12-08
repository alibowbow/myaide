package dev.jun.gyeot.core;

import java.time.ZoneId;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 들퍼레 하이파이 for the AIs (core/HiFi; 준: "유튜브 뮤직을 컨트롤 할 수 있는 유용한 매크로들", "Ai 에이전트들이 쓰기에 쉽게",
 * "기능조작이 자유자재로 원활하게"): one declaration every AI gets (its ops, what must be said), a model's call read the ways models
 * write it (aliases, "1:20", defaults, what cannot be done said), the answer from the session (what plays and comes next), the
 * checks of what a key did (a seek's place, a skip, a song back to its start), the queue row a pick means, 찾기's row for an
 * artist's songs or a song, YouTube Music's own buttons found by their names, and the stops kept (this song, n songs more,
 * n minutes with the last half minute faded, put back unless the user took the volume over). Run by tools/build.py; it does
 * not compile on the code before it.
 */
final class HiFiRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    static final int PLAYING = 3, PAUSED = 2;
    static final long ALL = YtMusic.PLAY | YtMusic.PAUSE | YtMusic.NEXT | YtMusic.PREVIOUS | YtMusic.SEEK | YtMusic.QUEUE_ITEM | YtMusic.PLAY_PAUSE;
    static List<YtMusic.Item> queue() {
        return List.of(new YtMusic.Item(11, "좋은 날", "아이유"), new YtMusic.Item(12, "밤편지", "아이유"), new YtMusic.Item(13, "Love wins all", "아이유"),
            new YtMusic.Item(14, "입춘", "한로로"), new YtMusic.Item(15, "밤편지", "아이유"));
    }
    /** Playing 밤편지 (id 12) at pos ms, said at time at, 233 s long. */
    static YtMusic.Session at(int state, long pos, long at, long active, String title) {
        return new YtMusic.Session(true, true, true, state, pos, at, 1f, ALL, 233_000, title, "아이유", "Palette", "", "", active, queue(), "좋아요 표시한 음악");
    }
    static YtMusic.Session playing(long pos, long at) { return at(PLAYING, pos, at, 12, "밤편지"); }

    public static void main(String[] args) throws Exception {
        declaration();
        parse();
        answers();
        checks();
        picks();
        rows();
        buttons();
        stops();
        words();
        System.out.println("HiFi regression checks passed: " + checked);
    }

    /** One declaration: hifi, its ops in order, do required, the same in the voice's and everyone else's form, short first sentences. */
    static void declaration() throws Exception {
        JSONObject d = HiFi.declaration();
        same("hifi", d.optString("name"), "its name");
        JSONObject p = d.getJSONObject("parameters");
        same("OBJECT", p.optString("type"), "the voice's form: upper-case types");
        JSONArray ops = p.getJSONObject("properties").getJSONObject("do").getJSONArray("enum");
        same(HiFi.OPS.size(), ops.length(), "every op offered");
        for (int i = 0; i < ops.length(); i++) same(HiFi.OPS.get(i), ops.getString(i), "in order");
        same("do", p.getJSONArray("required").getString(0), "do must be said");
        JSONObject t = HiFi.tool();
        same("function", t.optString("type"), "퍼레's form");
        JSONObject f = t.getJSONObject("function");
        same("hifi", f.optString("name"), "퍼레's name");
        same("object", f.getJSONObject("parameters").optString("type"), "lower-case types");
        same("string", f.getJSONObject("parameters").getJSONObject("properties").getJSONObject("do").optString("type"), "do a string");
        same("integer", f.getJSONObject("parameters").getJSONObject("properties").getJSONObject("n").optString("type"), "n a whole number");
        same(HiFi.OPS.size(), f.getJSONObject("parameters").getJSONObject("properties").getJSONObject("do").getJSONArray("enum").length(), "the same ops");
        check(d.optString("description").matches(".*[가-힣].*"), "a Korean description");
        // Each description's first sentence says what it is (음성조작 now writes its own short words: VoiceControlPrompt.TERSE)
        check(HiFi.DESCRIPTION.indexOf(". ") > 0 && HiFi.DESCRIPTION.indexOf(". ") < 24, "a short first sentence: " + HiFi.DESCRIPTION);
        for (String s : new String[]{HiFi.DO, HiFi.Q, HiFi.N}) check(s.indexOf(". ") > 0 && s.indexOf(". ") <= 26, "a short first sentence: " + s);
        for (String op : HiFi.OPS) check(HiFi.DO.contains(op), "each op told: " + op);
        check(HiFi.OPS.containsAll(HiFi.NEEDS_SESSION) && HiFi.OPS.containsAll(HiFi.BUTTONS) && HiFi.OPS.containsAll(HiFi.STARTS), "the sets are ops");
    }

    /** A model's call read: aliases, numbers as written, defaults, ranges; what cannot be done said in words. */
    static void parse() throws Exception {
        same(new HiFi.Ask("next", "", -1), HiFi.parse(obj("do", "next")), "plain");
        same("previous", HiFi.parse(obj("do", "prev")).op(), "prev");
        same("next", HiFi.parse(obj("action", "skip")).op(), "skip, under action");
        same("forward", HiFi.parse(obj("op", "Fast-Forward")).op(), "Fast-Forward");
        same("pause", HiFi.parse(obj("command", "stop")).op(), "stop is a pause (YouTube Music's stop ends its session)");
        same("supermix", HiFi.parse(obj("do", "mix")).op(), "mix");
        same("until_end", HiFi.parse(obj("do", "stop_after")).op(), "stop_after");
        same("now", HiFi.parse(obj("do", "now_playing")).op(), "now_playing");
        same("", HiFi.op("dance"), "an unknown word");
        expectWrong(obj("do", "dance"), "중 하나", "an unknown op");
        expectWrong(obj(), "중 하나", "no op");
        expectWrong(obj("do", "artist"), "가수", "an artist with no name");
        expectWrong(obj("do", "song", "q", "  "), "곡", "a song with no name");
        expectWrong(obj("do", "seek"), "몇 초", "a seek with nowhere");
        expectWrong(obj("do", "pick"), "대기열", "a pick with neither");
        same(10, HiFi.parse(obj("do", "forward")).n(), "forward 10 s by default");
        same(10, HiFi.parse(obj("do", "back", "n", 0)).n(), "back 10 s for 0");
        same(30, HiFi.parse(obj("do", "forward", "n", 30)).n(), "forward 30");
        same(3600, HiFi.parse(obj("do", "forward", "n", 99_999)).n(), "an hour at most");
        same(1, HiFi.parse(obj("do", "more")).n(), "one song more by default");
        same(100, HiFi.parse(obj("do", "more", "n", 5000)).n(), "a hundred songs at most");
        same(30, HiFi.parse(obj("do", "sleep")).n(), "half an hour by default");
        same(720, HiFi.parse(obj("do", "sleep", "n", 100_000)).n(), "twelve hours at most");
        same(80, HiFi.parse(obj("do", "seek", "n", "1:20")).n(), "1:20");
        same(80, HiFi.parse(obj("do", "seek", "n", "80")).n(), "\"80\"");
        same(80, HiFi.parse(obj("do", "seek", "q", "1분 20초")).n(), "1분 20초 in q");
        same(3723, HiFi.parse(obj("do", "seek", "n", "1:02:03")).n(), "1:02:03");
        same(45, HiFi.parse(obj("do", "seek", "seconds", 45)).n(), "seconds");
        same(90, HiFi.parse(obj("do", "seek", "n", 89.6)).n(), "rounded");
        same(12 * 3600, HiFi.parse(obj("do", "seek", "n", 999_999)).n(), "twelve hours at most");
        same(15, HiFi.parse(obj("do", "sleep", "minutes", "15")).n(), "minutes");
        same("한로로", HiFi.parse(obj("do", "artist", "artist", " 한로로 ")).q(), "the name under artist");
        same("입춘", HiFi.parse(obj("do", "song", "query", "입춘\n")).q(), "the name under query, control characters gone");
        same(80, HiFi.parse(obj("do", "song", "q", "x".repeat(200))).q().length(), "80 letters at most");
        same(-1, HiFi.number("soon"), "no number");
        same(-1, HiFi.number(-3), "below zero");
        same(-1, HiFi.seconds("1:2"), "not a clock");
    }
    static void expectWrong(JSONObject a, String says, String why) {
        try { HiFi.parse(a); check(false, why + ": read"); }
        catch (IllegalArgumentException wrong) { check(wrong.getMessage().contains(says), why + ": " + wrong.getMessage()); }
    }

    /** The answer: what plays and comes next, the line, why it cannot be done and its fix. */
    static void answers() throws Exception {
        YtMusic.Session s = playing(61_000, 1_000);
        JSONObject now = HiFi.snapshot(s, 11_000);
        same("밤편지", now.optString("title"), "its title");
        same(true, now.optBoolean("playing"), "playing");
        same("1:11", now.optString("pos"), "its place moved on");
        same("3:53", now.optString("length"), "its length");
        same(3, now.getJSONArray("next").length(), "the next three");
        same("Love wins all", now.getJSONArray("next").getJSONObject(0).optString("title"), "the next first");
        same(1, now.getJSONArray("next").getJSONObject(0).optInt("n"), "numbered as pick takes them");
        same(3, now.optInt("queue_left"), "three left");
        String line = HiFi.nowLine(s, 11_000);
        check(line.startsWith("지금 아이유 ‘밤편지’ · 1:11 / 3:53 · 다음 아이유 ‘Love wins all’"), line);
        check(HiFi.nowLine(at(PAUSED, 61_000, 1_000, 12, "밤편지"), 99_000).startsWith("멈춰 있어요 · 아이유 ‘밤편지’ · 1:01"), "paused, the place kept");
        same("유튜브 뮤직에서 지금 나오는 곡이 없어요", HiFi.nowLine(YtMusic.Session.NONE, 0), "nothing");
        same(0, HiFi.snapshot(null, 0).getJSONArray("next").length(), "nothing: no next");
        same("‘아이유 - 밤편지’", HiFi.what("아이유 - 밤편지", "아이유"), "the artist in the title said once");
        same("‘입춘’", HiFi.what("입춘", ""), "no artist");
        // the answer
        JSONObject r = HiFi.result("next", true, true, "다음 곡", "", "", s, 11_000);
        same(true, r.optBoolean("ok"), "ok"); same(true, r.optBoolean("checked"), "checked"); same("다음 곡", r.optString("say"), "say is did");
        JSONObject no = HiFi.result("next", false, true, "다음 곡", "못 했어요", "notices", s, 11_000);
        same(false, no.optBoolean("checked"), "a failure is never checked"); same("", no.optString("did"), "no did"); same("못 했어요", no.optString("say"), "say is why");
        same("notices", no.optString("fix"), "its fix");
        // what cannot be done here
        YtMusic.Session noApp = new YtMusic.Session(false, true, false, 0, -1, 0, 1f, 0, -1, "", "", "", "", "", -1, null, "");
        YtMusic.Session noAccess = new YtMusic.Session(true, false, false, 0, -1, 0, 1f, 0, -1, "", "", "", "", "", -1, null, "");
        same("store", HiFi.cannot(noApp, "liked")[1], "no app: the Play Store");
        same("store", HiFi.cannot(noApp, "cancel")[1], "no app at all");
        same("notices", HiFi.cannot(noAccess, "next")[1], "no access: 알림 접근");
        same("notices", HiFi.cannot(noAccess, "now")[1], "no access: nothing to read");
        check(HiFi.cannot(noAccess, "liked") == null && HiFi.cannot(noAccess, "song") == null, "starts open his app by their address all the same");
        check(HiFi.cannot(noAccess, "cancel") == null, "a stop kept is let go all the same");
        check(HiFi.cannot(YtMusic.Session.NONE, "next")[0].contains("liked"), "nothing there: what can start it");
        check(HiFi.cannot(YtMusic.Session.NONE, "play") == null, "play with no session: YouTube Music's own play button");
        check(HiFi.cannot(YtMusic.Session.NONE, "sleep") == null && HiFi.cannot(YtMusic.Session.NONE, "now") == null, "a timer and now need no song");
        check(HiFi.cannot(s, "until_end") == null, "with a song, all of it");
        same("을", HiFi.eul("‘입춘’"), "을 after the title, not its quote mark");
        same("를", HiFi.eul("좋아요 표시한 음악 노래"), "를");
        same("로", HiFi.ro("1:20"), "1:20으로? read as said: 로 after 0");
        same("으로", HiFi.ro("‘입춘’"), "으로");
    }

    /** What a key did, read from the session: a seek's place, a skip, a previous that went back to the start. */
    static void checks() throws Exception {
        same(0L, HiFi.seekTo("restart", -1, 90_000, 233_000), "restart: 0");
        same(80_000L, HiFi.seekTo("seek", 80, 10_000, 233_000), "seek: n s");
        same(231_500L, HiFi.seekTo("seek", 999, 10_000, 233_000), "never past the last 1.5 s");
        same(100_000L, HiFi.seekTo("forward", 10, 90_000, 233_000), "forward");
        same(0L, HiFi.seekTo("back", 30, 10_000, 233_000), "back never below 0");
        same(80_000L, HiFi.seekTo("seek", 80, 10_000, -1), "an unknown length: as asked");
        check(HiFi.placed(playing(80_500, 1_000), 80_000, 1_000), "placed within 2.5 s");
        check(!HiFi.placed(playing(61_000, 1_000), 80_000, 1_000), "not placed");
        String key = YtMusic.trackKey(playing(0, 0));
        check(!HiFi.moved(playing(10_000, 0), key), "the same song is no skip");
        check(HiFi.moved(at(PLAYING, 0, 0, 13, "Love wins all"), key), "another song");
        check(!HiFi.moved(YtMusic.Session.NONE, key), "no session");
        check(HiFi.restarted(playing(500, 1_000), 61_000, 1_000), "back to its start");
        check(!HiFi.restarted(playing(500, 1_000), 2_000, 1_000), "it was at its start already: no proof");
        check(HiFi.restarted(playing(4_600, 1_000), 40_000, 1_000), "back to its start, played on while the skip was waited for");
        check(!HiFi.restarted(playing(44_000, 1_000), 40_000, 1_000), "it only played on");
        check(!HiFi.restarted(playing(10_500, 1_000), 6_000, 1_000), "a song near its start that only played on");
        // a start of the song already playing: begun again (its key the same), seen from its place
        check(YtMusic.started(playing(1_200, 1_000), key, true, 90_000, 1_000), "the same song from its start: started");
        check(!YtMusic.started(playing(95_000, 1_000), key, true, 90_000, 1_000), "the same song played on: not started");
        check(!YtMusic.started(playing(1_200, 1_000), key, true, -1, 1_000), "where it was not known: not started");
        same("1분 안 남음", HiFi.describe(HiFi.sleep(1, 0), 10_000, 0, ZoneId.of("Asia/Seoul")).replaceAll(".*\\((.*)\\)", "$1"), "under a minute");
        same("1분 남음", HiFi.describe(HiFi.sleep(1, 0), 200, 0, ZoneId.of("Asia/Seoul")).replaceAll(".*\\((.*)\\)", "$1"), "a minute just set");
    }

    /** The queue row a pick means: n after the playing one (1 the next), or a title (the next ones first). */
    static void picks() throws Exception {
        YtMusic.Session s = playing(0, 0);
        same(13L, HiFi.target(s, 1, "").id(), "1: the next");
        same(14L, HiFi.target(s, 2, "").id(), "2");
        check(HiFi.target(s, 9, "") == null, "past the end");
        check(HiFi.target(s, 0, "") == null, "0 is nothing");
        same(14L, HiFi.target(s, -1, "입춘").id(), "a title");
        same(14L, HiFi.target(s, -1, "한로로 입춘").id(), "artist and title");
        same(15L, HiFi.target(s, -1, "밤편지").id(), "the same title playing now: the next of it, not the one playing");
        same(13L, HiFi.target(s, -1, "love wins").id(), "a part of the title");
        same(11L, HiFi.target(s, -1, "좋은 날").id(), "an earlier one when only it has that title");
        check(HiFi.target(s, -1, "에잇") == null, "not in the queue");
        YtMusic.Session lost = at(PLAYING, 0, 0, 99, "다른 곡");
        check(HiFi.target(lost, 1, "") == null, "the playing one not in the queue: no n-th");
        same(14L, HiFi.target(lost, -1, "입춘").id(), "a title still");
        same(2, HiFi.upcoming(s, 2).size(), "the next ones, at most");
        same(0, HiFi.upcoming(lost, 5).size(), "none when the playing one is not in it");
    }

    /** 찾기's rows: the artist's songs only, a song with the artist's songs after it. */
    static void rows() throws Exception {
        YtMusicArtist.Songs songs = new YtMusicArtist.Songs("한로로", "OLAK5uy_artist", false,
            List.of(new String[]{"aaaaaaaaaaa", "입춘", "한로로"}, new String[]{"bbbbbbbbbbb", "0+0", "한로로"}), false);
        JSONArray items = YtMusicArtist.found(songs, List.<String[]>of(new String[]{"ccccccccccc", "한로로 - 입춘 (Official Audio)", "HANRORO"}), "").getJSONArray("items");
        same("l:OLAK5uy_artist", HiFi.artistRow(items).optString("key"), "the artist's list");
        same("a:aaaaaaaaaaa.OLAK5uy_artist", HiFi.songRow(items, "한로로 입춘").optString("key"), "the song with the artist's songs after it");
        same("a:bbbbbbbbbbb.OLAK5uy_artist", HiFi.songRow(items, "0+0").optString("key"), "another of them");
        same("a:aaaaaaaaaaa.OLAK5uy_artist", HiFi.songRow(items, "잊춘").optString("key"), "no title matches: the first song found");
        JSONArray plain = YtMusic.found(List.<String[]>of(new String[]{"ddddddddddd", "밤편지", "아이유"}, new String[]{"eeeeeeeeeee", "좋은 날", "아이유"}), "").getJSONArray("items");
        check(HiFi.artistRow(plain) == null, "no artist: no list row");
        same("v:eeeeeeeeeee", HiFi.songRow(plain, "좋은 날").optString("key"), "a search row by its title");
        check(HiFi.songRow(new JSONArray(), "x") == null, "nothing found");
    }

    /** YouTube Music's own buttons (its session's custom actions), found by their names as it shows them. */
    static void buttons() throws Exception {
        List<HiFi.Button> ko = List.of(new HiFi.Button("com.google.android.apps.youtube.music.THUMBS_UP", "좋아요"),
            new HiFi.Button("com.google.android.apps.youtube.music.THUMBS_DOWN", "싫어요"),
            new HiFi.Button("shuffle_on", "셔플 사용"), new HiFi.Button("REPEAT_MODE", "반복 사용 중지"));
        same("좋아요", HiFi.button(ko, "like").name(), "like");
        same("싫어요", HiFi.button(ko, "dislike").name(), "dislike: never the like button");
        same("셔플 사용", HiFi.button(ko, "shuffle").name(), "shuffle");
        same("반복 사용 중지", HiFi.button(ko, "repeat").name(), "repeat");
        List<HiFi.Button> en = List.of(new HiFi.Button("ACTION_THUMBS_DOWN", "Dislike"), new HiFi.Button("ACTION_THUMBS_UP", ""), new HiFi.Button("x.y", "Shuffle"));
        same("ACTION_THUMBS_UP", HiFi.button(en, "like").action(), "like by its action when it has no name, never Dislike");
        same("Dislike", HiFi.button(en, "dislike").name(), "dislike in English");
        check(HiFi.button(en, "repeat") == null, "no repeat shown");
        check(HiFi.button(null, "like") == null, "none");
        check(HiFi.undoes(new HiFi.Button("a", "좋아요 취소")) && HiFi.undoes(new HiFi.Button("REMOVE_LIKE", "")), "a like taken back: already liked");
        check(!HiFi.undoes(new HiFi.Button("THUMBS_UP", "좋아요")), "a like to press");
        check(HiFi.onNow(new HiFi.Button("a", "셔플 사용 중지")) && HiFi.onNow(new HiFi.Button("a", "Turn off shuffle")), "a name that turns it off: on now");
        check(!HiFi.onNow(new HiFi.Button("a", "셔플 사용")), "a name that turns it on: off now");
        same("셔플을 켰어요", HiFi.pressed("shuffle", new HiFi.Button("a", "셔플 사용"), new HiFi.Button("a", "셔플 사용 중지")), "turned on");
        same("반복을 껐어요", HiFi.pressed("repeat", new HiFi.Button("a", "반복 사용 중지"), new HiFi.Button("a", "반복 사용")), "turned off");
        same("좋아요를 눌렀어요", HiFi.pressed("like", new HiFi.Button("a", "좋아요"), null), "liked");
        check(HiFi.noButton("repeat").contains("반복") && HiFi.noButton("repeat").contains("앱에서"), "none shown: said, and where it is");
        same("좋아요 · 싫어요 · 셔플 사용 · 반복 사용 중지", HiFi.names(ko), "for 폰 기록");
        same("없음", HiFi.names(List.of()), "none for 폰 기록");
    }

    /** The stops kept: this song, n songs more, n minutes faded at the end and put back. */
    static void stops() throws Exception {
        long t0 = 1_000_000;
        // this song only: paused 0.7 s before its end
        YtMusic.Session s = playing(200_000, t0);
        HiFi.Plan p = HiFi.songs(s, 0, t0);
        same("", HiFi.step(p, s, t0 + 1_000, 10).act(), "not yet");
        same(p, HiFi.step(p, s, t0 + 1_000, 10).next(), "kept");
        HiFi.Step end = HiFi.step(p, s, t0 + 32_400, 10);
        same("pause", end.act(), "at its end");
        check(end.next() == null, "and done");
        same(100L, HiFi.tick(p, s, t0 + 30_000), "a tenth of a second near its end");
        same(20_000L, HiFi.tick(p, playing(0, t0), t0), "20 s at most otherwise");
        check(HiFi.tick(p, playing(150_000, t0), t0) >= 500 && HiFi.tick(p, playing(150_000, t0), t0) <= 20_000, "between");
        // missed its end: the next song starts and is paused at once, put back to 0:00
        YtMusic.Session next = at(PLAYING, 1_000, t0 + 40_000, 13, "Love wins all");
        same("pause_start", HiFi.step(p, next, t0 + 40_000, 10).act(), "the next song: paused at its start");
        // paused by the user: nothing until it plays to its end
        same("", HiFi.step(p, at(PAUSED, 232_900, t0, 12, "밤편지"), t0 + 60_000, 10).act(), "paused: nothing");
        // two songs more: counted by the songs that start
        HiFi.Plan two = HiFi.songs(s, 2, t0);
        HiFi.Step one = HiFi.step(two, next, t0 + 40_000, 10);
        same("", one.act(), "one song on: on"); same(1, one.next().changes(), "one counted");
        same("", HiFi.step(one.next(), at(PLAYING, 232_500, t0 + 40_000, 13, "Love wins all"), t0 + 40_000, 10).act(), "not the last yet");
        HiFi.Plan last = HiFi.step(one.next(), at(PLAYING, 0, t0 + 300_000, 14, "입춘"), t0 + 300_000, 10).next();
        same(2, last.changes(), "two counted");
        same("pause", HiFi.step(last, at(PLAYING, 232_500, t0 + 600_000, 14, "입춘"), t0 + 600_000, 10).act(), "the last one's end");
        same("pause_start", HiFi.step(last, at(PLAYING, 0, t0 + 700_000, 15, "밤편지"), t0 + 700_000, 10).act(), "a third: paused");
        // minutes: faded over the last 30 s, then paused and the volume put back
        HiFi.Plan sleep = HiFi.sleep(10, t0);
        long until = t0 + 600_000;
        same(20_000L, HiFi.tick(sleep, s, t0), "20 s at a time until the fade");
        same(500L, HiFi.tick(sleep, s, until - 20_000), "half a second while it fades");
        same("", HiFi.step(sleep, s, until - 31_000, 12).act(), "before the fade: nothing");
        same(-1, HiFi.step(sleep, s, until - 31_000, 12).volume(), "the volume as it is");
        HiFi.Step f1 = HiFi.step(sleep, s, until - 15_000, 12);
        same(6, f1.volume(), "half way: half the volume");
        same(12, f1.next().fadeFrom(), "the volume before the fade kept");
        HiFi.Step f2 = HiFi.step(f1.next(), s, until - 3_000, 6);
        same(1, f2.volume(), "never below 1 while it plays");
        HiFi.Step done = HiFi.step(f2.next(), s, until, 1);
        same("pause", done.act(), "paused at the time");
        same(12, done.restore(), "and the volume put back");
        check(done.next() == null, "and done");
        // the user took the volume over: no more fading, nothing put back
        HiFi.Step took = HiFi.step(f1.next(), s, until - 10_000, 9);
        same(-2, took.next().fadeFrom(), "taken over");
        same(-1, HiFi.step(took.next(), s, until - 5_000, 9).volume(), "no more fading");
        same(-1, HiFi.step(took.next(), s, until, 9).restore(), "nothing put back");
        same("pause", HiFi.step(took.next(), s, until, 9).act(), "still paused at the time");
        // paused by the user while it faded: the plan ends, the volume back
        HiFi.Step stopped = HiFi.step(f1.next(), at(PAUSED, 100_000, until - 10_000, 12, "밤편지"), until - 9_000, 6);
        check(stopped.next() == null && stopped.restore() == 12 && stopped.act().isEmpty(), "paused by the user: ended, put back");
        // nothing plays at the time: nothing to pause, nothing faded
        same("", HiFi.step(sleep, YtMusic.Session.NONE, until + 1, 5).act(), "nothing plays");
        // a short plan fades half its length
        HiFi.Plan minute = HiFi.sleep(1, t0);
        same(30_000L, HiFi.fade(minute), "a minute: the last half");
        // kept in a file on the wall clock, read back on another elapsed clock
        long wall = 1_800_000_000_000L;
        JSONObject json = f1.next().json(until - 15_000, wall);
        HiFi.Plan back = HiFi.Plan.of(json, 50_000, wall + 2_000);
        same(f1.next().kind(), back.kind(), "its kind");
        same(50_000 + 15_000 - 2_000L, back.until(), "its time on the new clock");
        same(12, back.fadeFrom(), "its fade");
        check(HiFi.Plan.of(obj("kind", "dance"), 0, wall) == null, "not a plan");
        check(HiFi.Plan.of(HiFi.songs(s, 0, 0).json(0, wall), 0, wall + 13 * 3600_000L) == null, "kept more than twelve hours: gone");
        check(HiFi.step(HiFi.songs(s, 0, 0), s, 13 * 3600_000L, 10).next() == null, "a plan older than twelve hours ends");
        // said
        ZoneId seoul = ZoneId.of("Asia/Seoul");
        long wall2330 = java.time.ZonedDateTime.of(2026, 12, 4, 23, 30, 0, 0, seoul).toInstant().toEpochMilli();
        same("23:40에 서서히 멈춰요 (10분 남음)", HiFi.describe(sleep, t0, wall2330, seoul), "the time and the minutes left");
        same("이 곡이 끝나면 멈춰요", HiFi.describe(p, t0, wall2330, seoul), "this song");
        same("2곡 더 듣고 멈춰요", HiFi.describe(two, t0, wall2330, seoul), "two more");
        same("2곡 더 듣고 멈춰요 (남은 1곡)", HiFi.describe(one.next(), t0, wall2330, seoul), "one left");
    }

    /** The main chat offers hifi for YouTube Music by name and the music's controls, not for anything else. */
    static void words() throws Exception {
        for (String yes : new String[]{"유튜브 뮤직에서 한로로 틀어 줘", "YouTube Music 다음 곡", "이 곡까지만 듣고 꺼 줘", "30분 뒤에 음악 꺼 줘", "셔플 켜 줘",
            "대기열 세 번째 곡 틀어", "처음부터 다시", "지금 나오는 노래 뭐야", "좋아요 눌러 줘", "2곡만 더 듣고 멈춰", "노래 좀 틀어 줘", "이전 곡"})
            check(HiFi.asks(yes), "offered: " + yes);
        for (String no : new String[]{"오늘 날씨 어때", "메일 정리해 줘", "다크 모드 켜 줘", "회의록 써 줘", "", null})
            check(!HiFi.asks(no), "not offered: " + no);
        check(HiFi.INSTRUCTIONS.contains("hifi") && HiFi.INSTRUCTIONS.contains("checked"), "the main chat is told to answer from its result");
    }
}
