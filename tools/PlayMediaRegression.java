package dev.jun.gyeot.core;

import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 찾아 틀기 (core/PlayRequest): "X 틀어 줘" as one play, from the drive's own words (네이버 지도 in front, YouTube behind it):
 * what is a play request and what stays a media key or a phone task, the player chosen, the video picked from YouTube's
 * results, whether the player plays what was asked, when the map comes back, what GPT-Live's hand-off the app does at once,
 * the answer said, and that every voice is told to use play_media, never phone_task, for it. Run by tools/build.py.
 */
final class PlayMediaRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final String YT = PlayRequest.YOUTUBE, MELON = "com.iloen.melon", NMAP = "com.nhn.android.nmap", OWN = "dev.jun.gyeot";

    public static void main(String[] args) {
        requests();
        keysAndTasks();
        choosing();
        playing();
        direct();
        answers();
        told();
        resultsPage();
        record0135();
        artist1635();
        heard2329();
        System.out.println("Play media regression checks passed: " + checked);
    }

    /**
     * 2026-12-06 23:29 (음성조작 · Scribe): "한로로 노래 틀어줘" came as "한으로 노래", YouTube Music's play-from-search opened its
     * home. A misheard name is put right by the singers and songs he listens to (HeardNames), unless a search for the words as
     * heard finds things by them; YouTube Music plays the singer's list for a singer, the song with her list after it for a song.
     */
    static void heard2329() {
        List<String> names = List.of("한로로", "입춘", "이찬혁", "춤 (Vocal. 신세휘)", "아이유", "잔나비 (JANNABI)", "볼빨간사춘기", "뉴진스",
            "사랑하게 될 거야", "아일릿", "Hype Boy", "NewJeans");
        String[][] fixed = {
            {"한으로 노래", "한로로 노래"}, {"한노로 잊춘 노래", "한로로 입춘 노래"}, {"한으로의 노래", "한로로의 노래"},
            {"아일렛 노래", "아일릿 노래"}};
        for (String[] f : fixed) { HeardNames.Fix x = HeardNames.fix(f[0], names); same(f[1], x.words(), "put right: " + f[0]); check(x.changed(), f[0]); }
        same("‘한으로’ → ‘한로로’", HeardNames.fix("한으로 노래", names).line(), "the change for the phone log");
        for (String kept : new String[] {"한로로 입춘", "아이유 노래", "아이브 노래", "볼빨간 사춘기 노래", "잔잔한 노래", "신나는 노래", "새로운 노래",
                "이찬혁 노래", "뉴진스 하입보이", "밤양갱", "한올 노래", "사랑하게 될거야", "서태지 난알아요", "그 노래", "아무거나 틀어"})
            same(kept, HeardNames.fix(kept, names).words(), "left as said: " + kept);
        same("한으로 노래", HeardNames.fix("한으로 노래", List.of()).words(), "no names heard yet: nothing put right");
        // Two names as near: neither.
        same("한으로 노래", HeardNames.fix("한으로 노래", List.of("한로로", "한노로")).words(), "two as near are none");
        // The words stand when a search for them finds things by them (songs called 하늘로); else the fix.
        HeardNames.Fix sky = HeardNames.fix("하늘로 노래", names);
        check(sky.changed(), "하늘로 sounds like 한로로");
        check(HeardNames.stands(sky, List.of("하늘로 (Official Audio)", "어느 가수")), "songs called 하늘로: the words stand");
        HeardNames.Fix han = HeardNames.fix("한으로 노래", names);
        check(!HeardNames.stands(han, List.of("한로로 (HANRORO) - 입춘 Official MV", "한로로")), "nothing called 한으로: put right");
        check(!HeardNames.stands(han, List.of()), "no search answer: put right");
        // The names an app writes, cut to the names.
        same(List.of("잔나비"), HeardNames.split("잔나비 (JANNABI)"), "the part in brackets");
        same(List.of("한로로", "입춘"), HeardNames.split("[MV] 한로로 (HANRORO) - 입춘 Official MV"), "a video title");
        same(List.of("한로로"), HeardNames.split("한로로 - Topic"), "a topic channel");
        same(List.of("아이유", "이찬혁"), HeardNames.split("아이유, 이찬혁"), "two singers");
        same(List.of("입춘"), HeardNames.split("입춘 (Vocal. 한로로)"), "the vocal credit");
        same(List.of(), HeardNames.split("춤 (Vocal. 신세휘)"), "a name of one syllable is never one to match");
        // Kept and counted, the oldest dropped past MAX; the file read back; a broken file is none.
        List<HeardNames.Name> kept = HeardNames.add(List.of(), "한로로", 1);
        kept = HeardNames.add(kept, "한로로", 2);
        kept = HeardNames.add(kept, "입춘", 3);
        same(2, kept.get(0).seen(), "counted"); same(List.of("한로로", "입춘"), HeardNames.names(kept), "the most heard first");
        same(HeardNames.names(kept), HeardNames.names(HeardNames.load(HeardNames.save(kept))), "the file read back");
        check(HeardNames.load("{broken").isEmpty(), "a broken file is no names");
        List<HeardNames.Name> many = List.of();
        for (int i = 0; i < HeardNames.MAX + 5; i++) many = HeardNames.add(many, "가수" + i + "번", i);
        same(HeardNames.MAX, many.size(), "at most MAX"); check(!HeardNames.names(many).contains("가수0번"), "the oldest go first");
        // YouTube Music's row for a play: the singer's list for a singer, the song (her list after it) for a song.
        JSONObject found = YtMusicArtist.found(new YtMusicArtist.Songs("한로로", "OLAK5uy_hanroro_songs01", false,
            List.<String[]>of(new String[] {"hanroro0001", "입춘", "한로로"}, new String[] {"hanroro0002", "사랑하게 될 거야", "한로로"}), false),
            List.<String[]>of(new String[] {"other000001", "비 오는 날 듣기 좋은 노래", "플레이리스트"}), "");
        JSONArray items = found.optJSONArray("items");
        for (String singer : new String[] {"한로로", "한로로 노래", "한로로 노래 전체", "한로로의 노래", "한로로 인기곡", "HANRORO 노래", "한로로 노래들 아무거나"})
            same("l:OLAK5uy_hanroro_songs01", HiFi.playRow(items, singer).optString("key"), "the singer's list: " + singer);
        same("a:hanroro0002.OLAK5uy_hanroro_songs01", HiFi.playRow(items, "한로로 사랑하게 될 거야").optString("key"), "her song, her list after it");
        same("a:hanroro0001.OLAK5uy_hanroro_songs01", HiFi.playRow(items, "한로로 입춘").optString("key"), "입춘");
        check(HiFi.onlySinger("한로로 노래", "한로로") && !HiFi.onlySinger("한로로 입춘", "한로로") && !HiFi.onlySinger("아이유 노래", "한로로"), "only the singer");
        JSONArray songs = YtMusic.found(List.<String[]>of(new String[] {"sky00000001", "하늘로", "어느 가수"}), "").optJSONArray("items");
        same("v:sky00000001", HiFi.playRow(songs, "하늘로 노래").optString("key"), "no singer found: the song");
        check(HiFi.playRow(new JSONArray(), "하늘로 노래") == null, "nothing found: none (the play-from-search then)");
        // The answer for a song opened by its address.
        JSONObject unplayed = PlayRequest.result(new PlayRequest.Ran("YouTube Music", "한로로 노래", "address", true, false, "", true, null, false, "", false, false));
        check(unplayed.optString("say").contains("곡을 열었지만") && !unplayed.optBoolean("ok"), "opened, not playing: said so " + unplayed);
    }

    /** 2026-12-06 16:35: "한로로 노래 틀어줘" played 입춘 by HANRORO and was taken for another song (the 한로로 row pressed). */
    static void artist1635() {
        check(ResultPlay.fits("한로로 노래", "입춘", "HANRORO"), "the singer in other letters: any song of hers");
        check(ResultPlay.fits("한로로 노래", "입춘", "한로로"), "in the same letters");
        check(ResultPlay.fits("한로로 입춘", "입춘", "HANRORO"), "the song named and playing");
        String lyrics = "한로로 - 입춘 [입춘] / 가사 Audio Lyrics";
        check(ResultPlay.fits("한로로 입춘", lyrics, "가사 채널"), "lyrics video with uploader in artist metadata");
        check(ResultPlay.fits("한로로의 입춘", lyrics, "가사 채널"), "artist with a possessive particle");
        check(!ResultPlay.fits("한로로 사랑하게 될 거야", lyrics, "가사 채널"), "not another song by that artist");
        check(!ResultPlay.fits("아이유 입춘", lyrics, "가사 채널"), "not another artist with the same song title");
        check(!ResultPlay.fits("한로로 사랑하게 될 거야", "입춘", "HANRORO"), "another song of hers named");
        check(!ResultPlay.fits("아이유 노래", "입춘", "HANRORO"), "another singer");
        check(!ResultPlay.fits("한로로 노래", "Hype Boy", "NewJeans"), "another singer's song");
    }

    static void requests() {
        PlayRequest a = PlayRequest.of("유튜브 들어가서 한로로 노래 저 한로로 노래 틀어줘");
        check(a != null, "the drive's first request is a play");
        same(YT, a.app, "YouTube named"); same("한로로 노래", a.query, "the app phrase, the filler and the repeat gone");
        PlayRequest b = PlayRequest.of("한로로 입춘 틀어줘");
        check(b != null, "the drive's second request is a play"); same("", b.app, "no app named"); same("한로로 입춘", b.query, "its search");
        same(MELON, PlayRequest.of("멜론에서 아이유 좋은날 틀어 줘").app, "Melon named");
        same("아이유 좋은날", PlayRequest.of("멜론에서 아이유 좋은날 틀어 줘").query, "Melon's search");
        same(PlayRequest.YOUTUBE_MUSIC, PlayRequest.of("유튜브 뮤직으로 뉴진스 하입보이 틀어줘").app, "YouTube Music is not YouTube");
        same("아이유 밤편지", PlayRequest.of("퍼레야 아이유 밤편지 좀 틀어 줄래").query, "the name and 좀 gone");
        same("아이유 밤편지", PlayRequest.of("아이유 밤편지 들려줘").query, "들려 줘 plays");
        same("뉴진스", PlayRequest.of("유튜브에서 뉴진스 찾아서 틀어줘").query, "찾아서 틀어 줘 plays what is found");
        same("한로로 입춘", PlayRequest.of("유튜브에서 한로로 입춘 재생").query, "the voice's own summary (재생) too");
        same("아이유 신곡", PlayRequest.of("유튜브에서 아이유 신곡 켜 줘").query, "켜 줘 with the player named");
        check(PlayRequest.of("거실 불 켜 줘") == null, "켜 줘 alone is a light, not a play");
        check(PlayRequest.of("노래 틀어줘") == null, "nothing to search: a resume (media)");
        check(PlayRequest.of("유튜브 틀어줘") == null, "the app alone: no search");
        check(PlayRequest.of("한 번 다시 조작해봐") == null, "no play");
        check(PlayRequest.of("마이튜브에서 노래 틀어 줘") == null, "this app's own 마이튜브 is a screen of its own");
        check(PlayRequest.of("한로로 입춘 틀어줄까?") == null, "a question is no request");
        // "틀어 줘" for what is no song or video: the car's air conditioner, the heater, the water, the TV, a show app, or
        // another app named first. These became YouTube searches for 에어컨, 스마트싱스에서 에어컨, 플로에서 아이유 밤편지.
        for (String said : List.of("에어컨 틀어 줘", "히터 좀 틀어줘", "선풍기 틀어", "TV 틀어 줘", "물 틀어 줘", "넷플릭스 틀어 줘", "라디오 틀어 줘",
                "스마트싱스에서 에어컨 틀어 줘", "플로에서 아이유 밤편지 틀어줘", "벅스에서 아이유 밤편지 틀어 줘", "바이브에서 뉴진스 틀어 줘", "티빙에서 환승연애 틀어 줘", "에어컨 세게 틀어 줘"))
            check(PlayRequest.of(said) == null, "no play: " + said);
        same("한로로 입춘", PlayRequest.of("한로로 입춘 틀어줘").query, "a name ending in 로 is no app (한로로)");
        same("아이유 콘서트에서 부른 밤편지", PlayRequest.of("아이유 콘서트에서 부른 밤편지 틀어 줘").query, "에서 later in the words is part of the search");
        same("한로로 노래", PlayRequest.once("한로로 노래 한로로 노래"), "a phrase said twice, once");
        same("검정치마 Everything 검정치마", PlayRequest.once("검정치마 Everything 검정치마"), "once keeps what is not a phrase said twice in a row");
    }
    static void keysAndTasks() {
        // Resume, pause and next stay media keys, and are not plays.
        same("next", PlayRequest.mediaKey("잠깐만, 그게 다음 곡 재생해줘"), "the drive's 다음 곡");
        same("next", PlayRequest.mediaKey("다음 곡"), "다음 곡");
        same("previous", PlayRequest.mediaKey("이전 곡 틀어 줘"), "이전 곡");
        same("play", PlayRequest.mediaKey("지금 정지된 유튜브 재생시켜줘, 재생만 시켜줘"), "the drive's resume");
        same("play", PlayRequest.mediaKey("다시 틀어 줘"), "다시 틀어 줘");
        same("pause", PlayRequest.mediaKey("노래 멈춰"), "노래 멈춰");
        same("", PlayRequest.mediaKey("계속 재생 중이야"), "a statement about it is media_status's");
        same("", PlayRequest.mediaKey("그 다음 있나"), "a question about the next one is media_status's");
        same("", PlayRequest.mediaKey("다음 곡 제목이 뭐야"), "so is its title");
        check(PlayRequest.of("다음 곡 틀어줘") == null, "다음 곡 is no search");
        check(PlayRequest.of("지금 정지된 유튜브 재생시켜줘, 재생만 시켜줘") == null, "재생만 is a resume");
        check(PlayRequest.of("계속 틀어") == null, "계속 틀어 is a resume");
        // More to do than play: a phone task.
        check(PlayRequest.of("유튜브에서 한로로 검색해서 댓글 달아줘") == null, "a comment stays a phone task");
        check(PlayRequest.of("한로로 입춘 틀고 엄마한테 카톡 보내줘") == null, "a send stays a phone task");
        check(PlayRequest.of("유튜브에서 한로로 입춘 저장해 줘") == null, "a save stays a phone task");
        // A phone_task the voice sent for a play: the user's words decide, its text is the search when it was said.
        JSONObject task = obj("request", "유튜브에서 한로로 노래 재생", "app", "YouTube", "text", "한로로");
        PlayRequest t = PlayRequest.fromTask(task, "유튜브 들어가서 한로로 노래 저 한로로 노래 틀어줘");
        check(t != null, "a phone_task that is a play"); same(YT, t.app, "its app"); same("한로로", t.query, "its text, said by the user, is the search");
        PlayRequest u = PlayRequest.fromTask(obj("request", "한로로 입춘 재생", "app", "YouTube", "text", "한로로 입춘"), "한로로 입춘 틀어줘");
        same("", u.app, "the voice's own YouTube for words that name none is no player said (the default: YouTube Music)"); same("한로로 입춘", u.query, "the search");
        same(MELON, PlayRequest.fromTask(obj("request", "한로로 입춘 재생", "app", "멜론", "text", "한로로 입춘"), "한로로 입춘 틀어줘").app, "another app from the task when the words name none");
        same(YT, PlayRequest.fromTask(obj("request", "한로로 입춘 재생", "app", "YouTube"), "").app, "no words yet: the task's app");
        check(PlayRequest.fromTask(obj("request", "유튜브에서 한로로 입춘 틀기", "text", "입춘"), "카톡으로 엄마한테 곧 간다고 보내줘") == null, "the user's words decide, not the voice's request");
        same("한로로 입춘", PlayRequest.fromTask(obj("request", "유튜브에서 한로로 입춘 틀기"), "").query, "no words yet: the voice's request");
        check(PlayRequest.fromTask(obj("request", "유튜브에서 한로로 검색해서 댓글 달기"), "") == null, "a task that is more stays a task");
        check(PlayRequest.fromTask(obj("request", "SmartThings에서 에어컨 켜기", "app", "SmartThings"), "스마트싱스에서 에어컨 틀어 줘") == null, "an app that is no player keeps its task");
        check(PlayRequest.fromTask(obj("request", "에어컨 틀기", "app", "com.samsung.android.oneconnect"), "") == null, "nor by its package");
        // After a play that did not start, the voice's taps to finish it are no second play of the same words.
        check(PlayRequest.fromTask(obj("request", "YouTube 화면에서 재생 버튼 누르기", "app", "YouTube"), "한로로 입춘 틀어줘") == null, "a tap to press play is a task");
        PlayRequest own = PlayRequest.of(obj("query", "한로로 입춘", "app", "유튜브"));
        same(YT, own.app, "play_media's app words"); same("한로로 입춘", own.query, "play_media's query");
        check(PlayRequest.of(obj("app", "유튜브")) == null, "play_media with nothing to play");
    }
    static void choosing() {
        Set<String> here = Set.of(YT, MELON);
        same(MELON, PlayRequest.app(MELON, YT, here::contains), "the one named wins");
        same(YT, PlayRequest.app("", YT, here::contains), "no YouTube Music here: YouTube");
        same(MELON, PlayRequest.app("", MELON, here::contains), "the one paused now (Melon)");
        same(YT, PlayRequest.app("", NMAP, here::contains), "the map is no player: YouTube, with no YouTube Music here");
        same(YT, PlayRequest.app("com.spotify.music", "", here::contains), "named but not here: YouTube, with no YouTube Music here");
        same(MELON, PlayRequest.app("", "", Set.of(MELON)::contains), "no YouTube: the player here");
        same("", PlayRequest.app("", "", p -> false), "no player at all");
        // 준: "기본적으로 노래는 유튜브뮤직에서 틀고 / 앞에 유튜브라고 붙이면 유튜브에서 노래틀기".
        String YTM = PlayRequest.YOUTUBE_MUSIC;
        Set<String> phone = Set.of(YT, YTM, MELON);
        same(YTM, PlayRequest.app("", "", "한로로 입춘", phone::contains), "a song with no player said: YouTube Music");
        same(YTM, PlayRequest.app("", YT, "한로로 입춘", phone::contains), "the YouTube app playing a video is no reason: YouTube Music");
        same(YTM, PlayRequest.app("", NMAP, "서태지 난알아요", phone::contains), "over the map: YouTube Music");
        same(YT, PlayRequest.app(YT, YTM, "한로로 입춘", phone::contains), "유튜브 said: YouTube, whatever plays");
        same(YTM, PlayRequest.app(YTM, YT, "아일릿 노래", phone::contains), "유튜브 뮤직 said");
        same(MELON, PlayRequest.app("", MELON, "아이유 밤편지", phone::contains), "Melon plays now: there, as before");
        same(YTM, PlayRequest.app("com.spotify.music", "", "아이유", phone::contains), "named but not here: YouTube Music");
        same(YTM, PlayRequest.app("", YT, phone::contains), "nothing known of the ask: YouTube Music");
        for (String v : new String[]{"침착맨 영상", "한로로 입춘 뮤비", "뉴진스 직캠", "오늘 뉴스", "무한도전 예능", "먹방 브이로그", "KBS 뉴스 9"}) {
            check(PlayRequest.video(v), "a video: " + v);
            same(YT, PlayRequest.app("", MELON, v, phone::contains), "a video is YouTube's: " + v);
        }
        for (String v : new String[]{"한로로 입춘", "서태지 난알아요", "아일릿 노래", "드라마 OST", "영화 음악", "라디오 음악", "아이유 신곡", "잔잔한 플레이리스트", ""})
            check(!PlayRequest.video(v), "a song: " + v);
        same(YTM, PlayRequest.app("", "", "침착맨 영상", Set.of(YTM, MELON)::contains), "a video with no YouTube here: YouTube Music");

        // His four sentences: an ask said as a question is a play, and the player is the one said.
        PlayRequest seo = PlayRequest.of("서태지 난알아요 재생해줄래?"), spring = PlayRequest.of("한로로 입춘 틀어줄래?"),
            illit = PlayRequest.of("유튜브뮤직에서 아일릿 노래 틀어줄래?"), tube = PlayRequest.of("유튜브에서 한로로 입춘 틀어줄래?");
        check(seo != null && seo.app.isEmpty() && "서태지 난알아요".equals(seo.query), "재생해줄래?: " + seo);
        check(spring != null && spring.app.isEmpty() && "한로로 입춘".equals(spring.query), "틀어줄래?: " + spring);
        check(illit != null && YTM.equals(illit.app) && "아일릿 노래".equals(illit.query), "유튜브뮤직에서 … 틀어줄래?: " + illit);
        check(tube != null && YT.equals(tube.app) && "한로로 입춘".equals(tube.query), "유튜브에서 … 틀어줄래?: " + tube);
        same(YTM, PlayRequest.app(seo.app, YT, seo.query, phone::contains), "서태지 난알아요 → YouTube Music");
        same(YTM, PlayRequest.app(spring.app, "", spring.query, phone::contains), "한로로 입춘 → YouTube Music");
        same(YTM, PlayRequest.app(illit.app, YT, illit.query, phone::contains), "유튜브뮤직에서 아일릿 노래 → YouTube Music");
        same(YT, PlayRequest.app(tube.app, YTM, tube.query, phone::contains), "유튜브에서 한로로 입춘 → YouTube");
        for (String w : new String[]{"한로로 입춘 틀어 줄래요?", "한로로 입춘 좀 틀어주실래요?", "한로로 입춘 재생해 줄 수 있어?", "한로로 입춘 들려줄래?", "퍼레야 한로로 입춘 틀어줄래?", "한로로 입춘 재생시켜 줄래?", "한로로 입춘 틀어 볼래?"})
            check(PlayRequest.of(w) != null && "한로로 입춘".equals(PlayRequest.of(w).query), "an ask as a question: " + w + " → " + PlayRequest.of(w));
        for (String w : new String[]{"한로로 입춘 틀어줄까?", "한로로 입춘 틀었어?", "지금 뭐 재생 중이야?", "이 노래 누가 틀어줄래? 너야?", "한로로 입춘 재생돼?", "한로로? 입춘 틀어줄래?", "영화 볼래?"})
            check(PlayRequest.of(w) == null, "a question is no request: " + w + " → " + PlayRequest.of(w));
        same("next", PlayRequest.mediaKey("다음 곡 틀어줄래?"), "the next song asked as a question is the key");
        check(PlayRequest.of("다음 곡 틀어줄래?") == null, "and no search for 다음 곡");
        same("pause", PlayRequest.mediaKey("노래 멈춰 줄래?"), "pause asked so");
        same("", PlayRequest.mediaKey("다음 곡 있어?"), "a question about it is no key, as before");

        // The player is the one he said: a model's own 유튜브 for words that do not say it is none (the song played in the YouTube app).
        same("", PlayRequest.named("유튜브", "한로로 입춘 틀어줄래?"), "the model's 유튜브, not said");
        same("", PlayRequest.named(YT, "서태지 난알아요 재생해줄래?"), "the model's package, not said");
        same(YT, PlayRequest.named("유튜브", "유튜브에서 한로로 입춘 틀어줄래?"), "said: YouTube");
        same(YT, PlayRequest.named("", "유튜브에서 한로로 입춘 틀어줄래?"), "said, the model left it out");
        same(YT, PlayRequest.named("유튜브 뮤직", "유튜브로 한로로 입춘 틀어 줘"), "said 유튜브, the model wrote another");
        same(YTM, PlayRequest.named("유튜브", "유튜브 뮤직에서 아일릿 노래 틀어줄래?"), "유튜브 뮤직 said, the model wrote 유튜브");
        same(YTM, PlayRequest.named("YouTube", "유튜브뮤직으로 틀어 줘 아일릿 노래"), "유튜브뮤직 in one word");
        same(MELON, PlayRequest.named("멜론", "아이유 밤편지 틀어 줘"), "another player the model wrote stays");
        same(YT, PlayRequest.named("유튜브", ""), "no words heard: the model's");
        same(YT, PlayRequest.named("유튜브", "한로로 입춘"), "words that are no ask (an answer to 뭘 틀까): the model's");
        same("", PlayRequest.named("", "한로로 입춘 틀어 줘"), "none anywhere");
        check(PlayRequest.saysYouTube("유튜브에서 틀어") && PlayRequest.saysYouTube("유투브로") && PlayRequest.saysYouTube("YouTube에서") && !PlayRequest.saysYouTube("유튜브 뮤직에서") && !PlayRequest.saysYouTube("유튜브뮤직") && !PlayRequest.saysYouTube("YouTube Music") && !PlayRequest.saysYouTube("한로로 입춘"), "유튜브 said, never 유튜브 뮤직");
        same(YT, PlayRequest.of(obj("query", "한로로 입춘", "app", "유튜브"), "유튜브에서 한로로 입춘 틀어줄래?").app, "play_media with the words: said");
        same("", PlayRequest.of(obj("query", "한로로 입춘", "app", "유튜브"), "한로로 입춘 틀어줄래?").app, "play_media with the words: not said");
        same(YT, PlayRequest.of(obj("query", "한로로 입춘", "app", "유튜브"), "").app, "play_media with no words yet: the model's");
        PlayRequest tasked = PlayRequest.fromTask(obj("request", "유튜브에서 한로로 입춘 재생", "app", "YouTube"), "한로로 입춘 틀어줄래?");
        check(tasked != null && tasked.app.isEmpty() && "한로로 입춘".equals(tasked.query), "a phone_task's own YouTube for words that name none: " + tasked);
        List<MyTube.Video> found = List.of(
            new MyTube.Video("live000001", "한로로 입춘 라이브", "채널", "", MyTube.LIVE, "", ""),
            new MyTube.Video("short00001", "입춘 #shorts", "채널", "", MyTube.SHORT, "", ""),
            new MyTube.Video("cover00001", "입춘 커버 (기타)", "누군가", "", "3:41", "", ""),
            new MyTube.Video("hanroro001", "한로로 (HANRORO) - 입춘 Official MV", "한로로", "", "3:52", "", ""));
        same("hanroro001", PlayRequest.pick(found, "한로로 입춘"), "the first whose title holds every word, past the broadcast and the Short");
        same("cover00001", PlayRequest.pick(found, "봄노래"), "none holds them: the first that plays as a video");
        same("", PlayRequest.pick(List.of(found.get(0), found.get(1)), "입춘"), "only a broadcast and a Short: nothing to start");
    }
    static NowPlaying.Snapshot s(String pkg, String title, String state) { return new NowPlaying.Snapshot(pkg, pkg.equals(YT) ? "YouTube" : pkg, title, "", state, -1, -1, true, true, false, ""); }
    static void playing() {
        NowPlaying.Snapshot old = s(YT, "검정치마 - Everything", NowPlaying.PLAYING);
        check(PlayRequest.playing(old, s(YT, "한로로 (HANRORO) - 입춘", NowPlaying.PLAYING), YT, "한로로 입춘"), "a new title plays");
        check(!PlayRequest.playing(old, old, YT, "한로로 입춘"), "the same old song still plays: not yet");
        check(!PlayRequest.playing(old, s(YT, "한로로 (HANRORO) - 입춘", NowPlaying.PAUSED), YT, "한로로 입춘"), "paused is not playing");
        check(!PlayRequest.playing(null, s(MELON, "입춘", NowPlaying.PLAYING), YT, "한로로 입춘"), "another app plays: not this one");
        check(PlayRequest.playing(null, s(YT, "광고", NowPlaying.PLAYING), YT, "한로로 입춘"), "nothing played before: it plays (an ad first is YouTube's)");
        // Paused before, the same track playing after (it resumed): not what was asked.
        check(!PlayRequest.playing(s(YT, "검정치마 - Everything", NowPlaying.PAUSED), old, YT, "한로로 입춘"), "the old paused track resumed is no play of the request");
        check(PlayRequest.playing(s(YT, "한로로 - 입춘", NowPlaying.PAUSED), s(YT, "한로로 - 입춘", NowPlaying.PLAYING), YT, "한로로 입춘"), "the paused request itself started is");
        check(!PlayRequest.opened(s(YT, "검정치마 - Everything", NowPlaying.PAUSED), s(YT, "검정치마 - Everything", NowPlaying.PAUSED), YT, "한로로 입춘"), "the old track left paused is not the item opened");
        check(PlayRequest.opened(s(YT, "검정치마 - Everything", NowPlaying.PAUSED), s(YT, "한로로 (HANRORO) - 입춘", NowPlaying.PAUSED), YT, "한로로 입춘"), "a new title opened paused is");
        NowPlaying.Snapshot same = s(YT, "한로로 - 입춘", NowPlaying.PLAYING);
        check(PlayRequest.playing(same, same, YT, "한로로 입춘"), "asked for what already plays: it plays");
        check(PlayRequest.returnTo(NMAP, YT, OWN), "네이버 지도 comes back");
        check(!PlayRequest.returnTo("com.sec.android.app.launcher", YT, OWN), "the home screen does not");
        check(!PlayRequest.returnTo(OWN, YT, OWN), "nor this app");
        check(!PlayRequest.returnTo(YT, YT, OWN), "nor the player itself");
    }
    static void direct() {
        JSONObject next = PlayRequest.direct("잠깐만, 그게 다음 곡 재생해줘", "다음 곡 재생", true);
        same(DeviceActions.MEDIA, next.optString("name"), "다음 곡 is the media key at once");
        same("next", next.optJSONObject("args").optString("command"), "next");
        JSONObject resume = PlayRequest.direct("지금 정지된 유튜브 재생시켜줘, 재생만 시켜줘", "유튜브 재생", false);
        same("play", resume.optJSONObject("args").optString("command"), "재생만 is play");
        check(PlayRequest.direct("그만", "음악 정지", false) == null, "a pause with nothing playing is left to the hands (그만 may mean the talk)");
        same("pause", PlayRequest.direct("그만", "음악 정지", true).optJSONObject("args").optString("command"), "with music playing it is a pause");
        JSONObject play = PlayRequest.direct("한로로 입춘 틀어줘", "한로로 입춘 틀어줘", true);
        same(PlayRequest.FUNCTION, play.optString("name"), "a play at once");
        same("한로로 입춘", play.optJSONObject("args").optString("query"), "its search");
        same(YT, PlayRequest.direct("", "유튜브에서 한로로 입춘 틀어줘", false).optJSONObject("args").optString("app"), "the voice's request when nothing was heard");
        check(PlayRequest.direct("내가 플레이어에서 직접 '다음' 버튼 눌렀는데, 그 다음 있나", "그 다음 있나", true) == null, "a question about the next song: the hands (media_status)");
        check(PlayRequest.direct("카톡으로 엄마한테 곧 간다고 보내줘", "카톡 보내기", false) == null, "anything else: the hands");
        // A short answer heard is no key when the voice asked for something else: the request must say the same.
        check(PlayRequest.direct("다음", "다음 알림 읽어 줘", true) == null, "'다음' to '다음 걸 읽어 드릴까요?' reads the next notice");
        check(PlayRequest.direct("그거 꺼", "손전등 꺼 줘", true) == null, "'그거 꺼' for the flashlight leaves the music");
        check(PlayRequest.direct("다음 거", "두 번째 검색 결과 열어 줘", true) == null, "nor the next search result");
        same("next", PlayRequest.direct("다음", "다음 곡으로 넘겨 줘", true).optJSONObject("args").optString("command"), "said the same: at once");
        check(PlayRequest.direct("에어컨 틀어 줘", "에어컨 틀어 줘", false) == null, "no play of a device");
        check(PlayRequest.direct("한로로 입춘 틀어줘", "카톡 보내 줘", false) == null, "a play heard but another ask handed off: the hands");
        same("pause", PlayRequest.mediaKey("음악 정지"), "음악 is not the filler 음");
    }
    static void answers() {
        NowPlaying.Snapshot now = new NowPlaying.Snapshot(YT, "YouTube", "한로로 (HANRORO) - 입춘", "한로로", NowPlaying.PLAYING, 1000, 230000, true, true, false, "");
        JSONObject played = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "watch", true, false, "", true, now, true, "네이버 지도", false, false));
        check(played.optBoolean("ok") && played.optBoolean("playing"), "it plays");
        same("YouTube에서 ‘한로로 (HANRORO) - 입춘’ 틀었어요. 네이버 지도로 돌아왔어요.", played.optString("say"), "one sentence: what plays, and the map back");
        same("네이버 지도", played.optString("returned"), "returned");
        JSONObject beside = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "watch", true, false, "", true, now, true, "네이버 지도", true, false));
        check(beside.optString("say").endsWith("네이버 지도 옆에 열었어요."), "beside the map on a wide screen: " + beside.optString("say"));
        NowPlaying.Snapshot spring = new NowPlaying.Snapshot(PlayRequest.YOUTUBE_MUSIC, "YouTube Music", "입춘", "한로로", NowPlaying.PLAYING, 1000, 230000, true, true, false, "");
        JSONObject wrong = PlayRequest.result(new PlayRequest.Ran("YouTube Music", "사랑하게 될 거야", "search", true, false, "", true, spring, true, "", false, false, true));
        check(!wrong.optBoolean("ok") && wrong.optBoolean("playing"), "another song plays: not ok, though something plays");
        same("YouTube Music에서 ‘사랑하게 될 거야’ 곡을 결과에서 찾지 못했어요. 지금 한로로 ‘입춘’ 나와요.", wrong.optString("say"), "says what plays, never 틀었어요");
        JSONObject blocked = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "results", true, false, "유튜브가 지금은 요청이 많다고 거절했어요. 잠시 뒤에 다시 해 주세요.", true, null, false, "", false, false));
        check(!blocked.optBoolean("ok"), "not played");
        check(blocked.optString("say").contains("검색 결과를 읽지 못해서") && blocked.optString("say").contains("첫 영상은 아직 누르지 않았어요"), "what failed, and what it did instead: " + blocked.optString("say"));
        check(!blocked.optString("say").contains("틀었어요"), "never claims it played");
        JSONObject unchecked = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "watch", true, false, "", false, null, false, "", false, false));
        check(unchecked.optString("say").contains("알림 접근") && !unchecked.optString("say").contains("틀었어요"), "without 알림 접근 it says it opened, and how to check: " + unchecked.optString("say"));
        same(false, unchecked.optBoolean("notification_access", true), "and says access is off");
        JSONObject still = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "watch", true, false, "", true, s(YT, "한로로 - 입춘", NowPlaying.PAUSED), false, "", false, false));
        check(!still.optBoolean("ok") && still.optString("say").contains("아직 재생되지 않았어요") && still.optString("say").contains("일시정지"), "opened but paused, said so: " + still.optString("say"));
        JSONObject stopped = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "watch", true, false, "", true, now, true, "네이버 지도", false, true));
        check(!stopped.optBoolean("ok") && stopped.optString("say").contains("돌아오니 멈췄어요"), "it stopped when the map came back, said so: " + stopped.optString("say"));
        JSONObject note = PlayRequest.result(new PlayRequest.Ran("YouTube", "한로로 입춘", "watch", false, true, "", true, null, false, "", false, false));
        check(!note.optBoolean("ok") && note.optString("say").contains("알림"), "not started: the notification to tap: " + note.optString("say"));
    }
    static void told() {
        GeminiProtocol.Options options = new GeminiProtocol.Options();
        JSONArray functions = GeminiProtocol.functionDeclarations(GeminiProtocol.ASSISTANT, options);
        boolean declared = false;
        for (int i = 0; i < functions.length(); i++) if (PlayRequest.FUNCTION.equals(functions.optJSONObject(i).optString("name"))) declared = true;
        check(declared, "every assistant call (and GPT-Live's hands) gets play_media");
        check(DeviceActions.PHONE_RULE.contains(PlayRequest.FUNCTION) && DeviceActions.PHONE_RULE.contains("never phone_task"), "the rule names play_media, never phone_task");
        String decisions = PhoneTools.instructions(PhoneTools.GEMINI, true);
        check(decisions.contains("not playing a song or a video: that is " + PlayRequest.FUNCTION), "phone_task's sentence names the exception");
        check(PhoneTools.instructions(PhoneTools.CHATGPT).contains(PlayRequest.FUNCTION), "GPT phone control too");
    }
    /**
     * 준 2026-12-03 (screenshot): YouTube Music's results page for the misheard "한노로 잊춘 노래" with 입춘 on top and its own 재생,
     * the old song paused in the player bar. The phone presses the top result's words 재생, never the bar's icon (described
     * 재생, no words) nor a label that only holds the word; and "재생해 줘" soon after means that page (core/ResultPlay).
     */
    static void resultsPage() {
        int h = 1980;
        List<ResultPlay.Seen> page = List.of(
            new ResultPlay.Seen("입춘", "", 690, true),
            new ResultPlay.Seen("재생", "", 800, true),
            new ResultPlay.Seen("저장", "", 800, true),
            new ResultPlay.Seen("셔플 재생", "", 400, true),
            new ResultPlay.Seen("오늘은 잠에 들 거예요", "", 1800, true),
            new ResultPlay.Seen("재생", "재생", 1810, true));
        same(1, ResultPlay.pick(page, h), "the top result's 재생, not the player bar's");
        same(-1, ResultPlay.pick(List.of(new ResultPlay.Seen("재생", "", 1810, true)), h), "a 재생 only in the bottom bar: none");
        same(-1, ResultPlay.pick(List.of(new ResultPlay.Seen("재생 목록", "", 300, true), new ResultPlay.Seen("재생", "", 300, false)), h), "neither a label holding the word nor one no click reaches");
        same(1, ResultPlay.pick(List.of(new ResultPlay.Seen("Play", "", 900, true), new ResultPlay.Seen("Play", "", 500, true)), h), "English, the topmost");
        same(0, ResultPlay.pick(List.of(new ResultPlay.Seen(" 재생 ", "", 820, true)), h), "spaces apart");
        String music = PlayRequest.YOUTUBE_MUSIC;
        check(ResultPlay.meansLeft(music, 1_000, music, 1_000 + 30_000), "재생 30 s after, the player in front: the page");
        check(!ResultPlay.meansLeft(music, 1_000, "com.nhn.android.nmap", 31_000), "the map in front: the plain key");
        check(!ResultPlay.meansLeft(music, 1_000, music, 1_000 + ResultPlay.LEFT_MS + 1), "after two minutes: the plain key");
        check(!ResultPlay.meansLeft("", 1_000, music, 2_000), "nothing left: the plain key");
    }

    /**
     * 2026-12-05 01:34~01:36 (준's recording, YouTube Music; 폰 기록): "한로로 사랑하게 될 거야 들어줘" was ignored; "안너로 사랑하게 될
     * 거야 틀어줘" went to the YouTube app while YouTube Music played 입춘; "아니, 유튜브 뮤직에서 한노로 사랑하게 될 거야 틀어 줘" searched
     * "아니, 한노로 …" and pressed the top card's 재생: 입춘, called played; "입춘 말고 사랑하게 될 거야 들어줘" found no 재생 (입춘
     * playing, its card said 일시중지) while the row "사랑하게 될 거야 · 노래 • 한로로" was right there.
     */
    static void record0135() {
        // The asks as they were heard.
        PlayRequest listen = PlayRequest.of("한로로 사랑하게 될 거야 들어줘.");
        check(listen != null && "한로로 사랑하게 될 거야".equals(listen.query), "들어줘 with a song's words is a play: " + listen);
        PlayRequest instead = PlayRequest.of("입춘 말고 사랑하게 될 거야 들어줘.");
        check(instead != null && "사랑하게 될 거야".equals(instead.query), "what follows 말고 is the ask: " + instead);
        PlayRequest no = PlayRequest.of("아니, 유튜브 뮤직에서 한노로 사랑하게 될 거야 틀어 줘.");
        check(no != null && "한노로 사랑하게 될 거야".equals(no.query) && PlayRequest.YOUTUBE_MUSIC.equals(no.app), "the 아니 is no part of the search: " + no);
        same("한노로 사랑하게 될 거야", PlayRequest.tidy("아니, 한노로 사랑하게 될 거야"), "a model's query tidied too");
        same("사랑하게 될 거야", PlayRequest.tidy("입춘 말고 사랑하게 될 거야"), "말고 in a model's query");
        same("한로로 입춘", PlayRequest.tidy("한로로 입춘"), "a plain query stays");
        // A player named before 말고 stays; a player turned down by it goes.
        PlayRequest kept = PlayRequest.of("유튜브 뮤직에서 입춘 말고 사랑하게 될 거야 들어줘");
        check(kept != null && PlayRequest.YOUTUBE_MUSIC.equals(kept.app) && "사랑하게 될 거야".equals(kept.query), "the player before 말고 stays: " + kept);
        PlayRequest turned = PlayRequest.of("유튜브 말고 유튜브 뮤직으로 입춘 틀어 줘");
        check(turned != null && PlayRequest.YOUTUBE_MUSIC.equals(turned.app) && "입춘".equals(turned.query), "the player turned down goes: " + turned);
        PlayRequest melon = PlayRequest.of("멜론 말고 한로로 입춘 틀어 줘");
        check(melon != null && melon.app.isEmpty() && "한로로 입춘".equals(melon.query), "멜론 말고: not 멜론: " + melon);
        same("유튜브 뮤직에서 사랑하게 될 거야", PlayRequest.tidy("아니, 유튜브 뮤직에서 입춘 말고 사랑하게 될 거야"), "both corrections, the player kept");
        for (String w : new String[]{"이 짐 좀 들어 줘", "가방 들어 줘", "이거 좀 들어줘", "무거운 거 들어 줘"}) check(PlayRequest.of(w) == null, "들어 줘 that names no song: " + w);
        for (String w : new String[]{"유튜브 뮤직에서 입춘 들어줘", "한로로 노래 들어줘"}) check(PlayRequest.of(w) != null, "들어 줘 with a player or a music word: " + w);
        check(PlayRequest.of("한로로 입춘 틀어줘") != null && "한로로 입춘".equals(PlayRequest.of("한로로 입춘 틀어줘").query), "틀어 줘 as before");

        // No player said: the music app that plays or was paused on a song, not the YouTube app.
        NowPlaying.Snapshot ytm = new NowPlaying.Snapshot(PlayRequest.YOUTUBE_MUSIC, "YouTube Music", "입춘", "한로로", NowPlaying.PLAYING, -1, -1, true, true, false, "");
        NowPlaying.Snapshot ytmPaused = new NowPlaying.Snapshot(PlayRequest.YOUTUBE_MUSIC, "YouTube Music", "입춘", "한로로", NowPlaying.PAUSED, -1, -1, true, true, false, "");
        NowPlaying.Snapshot youtube = new NowPlaying.Snapshot(YT, "YouTube", "쇼츠", "", NowPlaying.PLAYING, -1, -1, true, true, false, "");
        same(PlayRequest.YOUTUBE_MUSIC, NowPlaying.playerFor("", NMAP, List.of(ytm)), "YouTube Music playing behind the map");
        same(PlayRequest.YOUTUBE_MUSIC, NowPlaying.playerFor("", NMAP, List.of(youtube, ytmPaused)), "paused on a song, the YouTube app's video aside");
        same("", NowPlaying.playerFor("", NMAP, List.of(youtube)), "only the YouTube app: the default (YouTube Music)");
        same("", NowPlaying.playerFor("", NMAP, List.of()), "nothing: the default");
        same("", NowPlaying.playerFor("", YT, List.of(youtube)), "the YouTube app in front is no reason for a song");
        same(PlayRequest.YOUTUBE_MUSIC, NowPlaying.playerFor("", YT, List.of(youtube, ytmPaused)), "YouTube in front, YouTube Music paused on a song");
        same(MELON, NowPlaying.playerFor("", MELON, List.of()), "Melon in front");
        same(MELON, NowPlaying.playerFor(MELON, NMAP, List.of(ytm)), "a player named wins");
        same(PlayRequest.YOUTUBE_MUSIC, NowPlaying.playerFor("", PlayRequest.YOUTUBE_MUSIC, List.of(new NowPlaying.Snapshot(MELON, "Melon", "x", "", NowPlaying.PLAYING, -1, -1, true, true, false, ""))), "the player in front wins over another playing");

        // The results page of the recording: the top card 입춘, rows below with their own second line, the search box above.
        int h = 2000;
        List<ResultPlay.Seen> page = List.of(
            new ResultPlay.Seen("사랑하게 될 거야", "", 40, true, 0, true),
            new ResultPlay.Seen("입춘", "", 300, true, 1, false),
            new ResultPlay.Seen("노래 • 한로로 • 3:09 • 7167만회 재생", "", 330, true, 1, false),
            new ResultPlay.Seen("일시중지", "", 380, true, 2, false),
            new ResultPlay.Seen("저장", "", 380, true, 3, false),
            new ResultPlay.Seen("사랑하게 될 거야", "", 600, true, 4, false),
            new ResultPlay.Seen("노래 • 한로로", "", 630, true, 4, false),
            new ResultPlay.Seen("한로로 - 사랑하게 될 거야 (가사) | Lyrics", "", 700, true, 5, false),
            new ResultPlay.Seen("동영상 • 솔아 •", "", 730, true, 5, false),
            new ResultPlay.Seen("한로로", "", 1100, true, 6, false),
            new ResultPlay.Seen("아티스트 • 월간 시청자 842만명", "", 1130, true, 6, false),
            new ResultPlay.Seen("입춘", "", 1900, true, 7, false));
        same(5, ResultPlay.choose(page, h, "사랑하게 될 거야", "입춘", "한로로"), "입춘 playing, its card 일시중지: the song's row");
        same(5, ResultPlay.choose(page, h, "한노로 사랑하게 될 거야", "", ""), "misheard singer: the song's row, not the top card");
        same(5, ResultPlay.row(page, h, "한노로 사랑하게 될 거야", "입춘", "한로로"), "입춘 played instead: the row");
        same(-1, ResultPlay.row(page, h, "한로로 노래", "", ""), "the singer's songs: no row (the artist row is no song, the long video no match)");
        same(-1, ResultPlay.row(page, h, "아이유 좋은 날", "", ""), "a song not on the page: none");
        same(-1, ResultPlay.row(page, h, "입춘", "입춘", "한로로"), "what already plays is not pressed again");
        List<ResultPlay.Seen> topPlay = List.of(new ResultPlay.Seen("입춘", "", 300, true, 1, false), new ResultPlay.Seen("재생", "", 380, true, 2, false), new ResultPlay.Seen("셔플", "", 380, true, 3, false));
        same(1, ResultPlay.choose(topPlay, h, "한로로 노래", "", ""), "no row fits: the top 재생 as before");
        same(1, ResultPlay.choose(topPlay, h, "한노로 잊춘 노래", "", ""), "the 2026-12-03 case as before");
        // Whether what plays is what was asked.
        check(ResultPlay.fits("한로로 노래", "입춘", "한로로"), "the singer's song: fits");
        check(ResultPlay.fits("한로로 입춘", "입춘", "한로로"), "the song: fits");
        check(ResultPlay.fits("한노로 잊춘 노래", "입춘", "한로로"), "a sound misheard: fits");
        check(!ResultPlay.fits("한노로 사랑하게 될 거야", "입춘", "한로로"), "another song: no");
        check(!ResultPlay.fits("사랑하게 될 거야", "입춘", "한로로"), "another song: no");
        check(ResultPlay.fits("사랑하게 될 거야", "사랑하게 될 거야", "한로로") && ResultPlay.fits("아무 노래", "", ""), "the song, or nothing known: fits");
    }
}
