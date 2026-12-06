package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * "X 틀어 줘" as one action: which player, what to search, which item to start, whether it plays, and the one sentence
 * said. On the drive (네이버 지도 in front, YouTube behind it) "유튜브 들어가서 한로로 노래 … 틀어줘" and "한로로 입춘
 * 틀어줘" each went to phone_task: Gemini Decision opened YouTube and gave up ("stuck 52%", "back 28%"), and the voice's
 * hands drove the screen a tap per turn for 50 to 70 seconds, with a stale tap and a press_enter in the wrong place, until
 * the user had to say "한 번 다시 조작해봐". The voice assistant had no play tool, only media keys. Now play_media (and a
 * phone_task that is plainly a play request) opens the item itself: on YouTube the first real video YouTube's own search
 * finds, as its watch page in the YouTube app (it starts by itself), in a music app its play-from-search; then the player's
 * session says whether it plays, and the navigation app comes back to the front. Resume, pause and next stay with the
 * media keys (mediaKey); a request with more in it (comments, a share, a send) stays a phone task. 퍼레's play goes the same
 * way. Pure, so tools/PlayMediaRegression checks it; MediaPlay runs it on the phone.
 */
public final class PlayRequest {
    public static final String FUNCTION = "play_media";
    public static final String YOUTUBE = "com.google.android.youtube", YOUTUBE_MUSIC = "com.google.android.apps.youtube.music";
    /** Navigation apps (core/Driving's list): when one was in front, it comes back after the player started (the map stays the screen while driving). */
    public static final Set<String> NAV_APPS = Driving.NAV.keySet();
    /** The rule the voice gets (DeviceActions.PHONE_RULE adds it to every assistant's instructions). */
    public static final String RULE = " To play a song or a video by its name (X 틀어 줘, X 재생해 줘, X 들려 줘), call " + FUNCTION
        + " with what to search, and the app only when the user said it (a song with no app said plays in YouTube Music; 유튜브에서 … plays in YouTube); never phone_task, phone_screen or phone_action for it. media is only for play, pause, next or previous of what already plays.";

    /** The player's package ("" when the words name none) and what to search for. */
    public final String app, query;
    public PlayRequest(String app, String query) { this.app = app == null ? "" : app.strip(); this.query = query == null ? "" : query.strip(); }
    @Override public String toString() { return (app.isEmpty() ? "" : app + " · ") + query; }

    // The words that end a play request: 틀어 줘, 재생해 줘, 들려 줘, 틀기, 재생 (the voice's own summary often ends so).
    // An ask said as a question is one too (준: "서태지 난알아요 재생해줄래?", "한로로 입춘 틀어줄래?": ASKING), an offer is not (틀어줄까).
    private static final String ASKING = "줄래|주실래|주겠어|주겠니|줄\\s*수\\s*있어|줄\\s*수\\s*있을까|주면\\s*안\\s*돼|줘\\s*볼래|볼래";
    private static final Pattern VERB = Pattern.compile("\\s*(?:을|를)?\\s*(?:좀\\s*)?(?:틀어\\s*(?:줘|주세요|" + ASKING + "|봐|봐줘|줘요|주라)?|틀기|틀자"
        + "|재생\\s*(?:해|해\\s*줘|해\\s*주세요|시켜\\s*줘|시켜\\s*주세요|시켜|(?:해|시켜)\\s*(?:" + ASKING + ")|하기|해봐)?|들려\\s*(?:줘|주세요|" + ASKING + ")|들어\\s*(?:줘|주세요|줄래)|켜\\s*(?:줘|주세요))\\s*(?:요)?[.!~…]*$");
    // A question mark is no bar after such an ask ("…틀어줄래?"); after anything else the words are a question, not a request.
    private static final Pattern ASKED = Pattern.compile("(?:" + ASKING + ")\\s*(?:요)?\\s*[?？]+$");
    // "들어 줘" (the recognizer's "틀어 줘", or "listen to") is a play only for what names a song: a player or a music word said,
    // or three words or more ("한로로 사랑하게 될 거야 들어줘" was ignored at 76%, 2026-12-05 01:34); "이 짐 좀 들어 줘" is not.
    private static final Pattern LISTEN = Pattern.compile("들어\\s*(?:줘|주세요|줄래)\\s*(?:요)?[.!~…]*$");
    private static final Pattern MUSIC_WORD = Pattern.compile("노래|음악|곡|앨범|플레이리스트|믹스|뮤비");
    private static final Pattern THING = Pattern.compile("^(?:이|저|그|이거|저거|그거|이것|저것|그것|내|제)\\s");
    // A correction before the ask: "아니, 유튜브 뮤직에서 …" (the 아니 went into the search, 2026-12-05 01:35), and "입춘 말고 사랑하게
    // 될 거야 들어줘": what follows 말고 is the ask.
    private static final Pattern NO_LEAD = Pattern.compile("^(?:아니|아니야|아니요|아냐|아뇨|그게\\s*아니라|그거\\s*아니고)\\s*[,.!]*\\s+");
    private static final Pattern INSTEAD = Pattern.compile("^.{1,30}?\\s*말고\\s*,?\\s+(?=\\S)");
    /**
     * The ask without a correction said before it ("아니, …", "입춘 말고 …"), for a query a model wrote too. A player named before
     * 말고 stays ("유튜브 뮤직에서 입춘 말고 …" is still YouTube Music), unless the player is what 말고 turns down ("유튜브 말고 …").
     */
    public static String tidy(String words) {
        if (words == null) return "";
        String w = words.strip();
        for (int i = 0; i < 2; i++) {
            String next = NO_LEAD.matcher(w).replaceFirst("").strip();
            Matcher instead = INSTEAD.matcher(next);
            if (instead.find()) {
                String gone = instead.group(), kept = "";
                int no = gone.lastIndexOf("말고");
                Matcher player = APP_WORDS.matcher(gone);
                while (player.find()) if (!gone.substring(player.end(1), no).isBlank()) { kept = player.group().strip(); break; }
                next = (kept.isEmpty() ? "" : kept + " ") + next.substring(instead.end()).strip();
            }
            if (next.equals(w)) break;
            w = next.strip();
        }
        return w;
    }
    // An app named with how it is reached: "유튜브 들어가서", "유튜브에서", "멜론으로", "유튜브 뮤직 앱에서", "유튜브 켜고".
    private static final Pattern APP_WORDS = Pattern.compile("(?i)(유튜브\\s*뮤직|유튜브\\s*음악|유튜브|youtube\\s*music|youtube|yt\\s*music|멜론|melon|스포티파이|spotify|지니\\s*뮤직|지니|genie|삼성\\s*뮤직)"
        + "\\s*(?:앱|어플)?\\s*(?:에\\s*들어가서|들어가서|에서|으로|로|켜고|켜서|열고|열어서|에)?");
    // Words that only fill out the ask ("저", "그", "음", "좀", "한번") and the asking words before it ("찾아서", "검색해서").
    private static final Pattern FILLER = Pattern.compile("(?:^|\\s)(?:저|그|음|어|아|좀|한번|한\\s번|그거|그냥|이거|빨리|지금)(?=\\s|$)");
    private static final Pattern SEARCHING = Pattern.compile("\\s*(?:찾아서|찾아|검색해서|검색해|검색하고|찾고)\\s*$");
    private static final Pattern CALLED = Pattern.compile("^(?:들)?퍼레(?:야|아)?\\s*,?\\s*");
    // More than playing: a comment, a send, a save, a like … stays a phone task of several steps.
    private static final Pattern MORE = Pattern.compile("댓글|보내|공유|저장|좋아요|구독|다운|녹화|알람|문자|카톡|메시지|전화|길\\s*안내|안내해|그리고|다음에|하고\\s|하고$|만들|올려|삭제|지워");
    // Words that resume what was there (재생만, 정지된 걸 다시) rather than look for something new.
    private static final Pattern RESUME = Pattern.compile("재생만|다시\\s*(?:틀|재생)|계속\\s*(?:틀|재생)|이어서|정지된|멈춘|멈춰\\s*있|일시\\s*정지된|하던\\s*거|듣던|보던");
    // A query of only these is no search ("노래 틀어 줘" while a song is paused is a resume).
    private static final Set<String> GENERIC = Set.of("노래", "음악", "영상", "동영상", "뮤비", "곡", "아무거나", "아무노래", "음악좀", "노래좀", "유튜브", "그거", "이거", "저거", "플레이리스트");
    // This app's own 마이튜브 is an in-app screen (AppNavigation), not YouTube.
    private static final Pattern OWN_SCREEN = Pattern.compile("마이\\s*튜브|my\\s*tube", Pattern.CASE_INSENSITIVE);
    // Another app named first ("플로에서", "스마트싱스에서", "티빙 앱으로"): what it plays there is that app's, not a YouTube search.
    private static final Pattern OTHER_APP = Pattern.compile("^\\S+?\\s*(?:앱|어플)?\\s*에서(?:\\s|$)|^\\S+\\s*(?:앱|어플)\\s*(?:으로|로)?(?:\\s|$)");
    // Things that are turned on ("틀어 줘" in Korean) but are no song or video: the air conditioner, the heater, the water,
    // the TV, and the apps that play their own shows. "에어컨 틀어 줘" in the car became a YouTube search for 에어컨.
    private static final Set<String> NOT_MEDIA = Set.of("에어컨", "히터", "난방", "난방기", "온풍기", "선풍기", "보일러", "물", "수돗물", "샤워", "tv", "티비", "텔레비전", "테레비",
        "라디오", "넷플릭스", "netflix", "티빙", "tving", "웨이브", "wavve", "디즈니", "디즈니플러스", "쿠팡플레이", "왓챠", "플로", "flo", "벅스", "bugs", "바이브", "vibe",
        "가습기", "제습기", "공기청정기", "열선", "와이퍼", "환풍기", "조명", "불");

    /**
     * The play request the words are, or null. Only a request that is purely to play or listen to a thing by its name: it ends
     * in a play verb and names something to search. Resume and next ("재생만 시켜 줘", "다음 곡 틀어 줘", "계속 틀어") stay
     * with media; a request with more to do (search and comment, send, save) stays a phone task.
     */
    public static PlayRequest of(String words) {
        if (words == null) return null;
        String w = CALLED.matcher(words.strip().replaceAll("\\s+", " ")).replaceAll("");
        boolean asked = ASKED.matcher(w).find();
        w = w.replaceAll("[?？]+$", "").strip();
        w = tidy(w);
        if (w.isEmpty() || w.length() > 80 || (asked ? w.contains("?") || w.contains("？") : words.contains("?") || words.contains("？"))) return null;
        if (OWN_SCREEN.matcher(w).find() || !mediaKey(w).isEmpty() || RESUME.matcher(w).find() || MORE.matcher(w).find()) return null;
        Matcher verb = VERB.matcher(w);
        if (!verb.find()) return null;
        String rest = w.substring(0, verb.start()).strip();
        String app = "";
        Matcher named = APP_WORDS.matcher(rest);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (named.find()) {
            if (app.isEmpty()) app = NowPlaying.player(named.group(1));
            out.append(rest, last, named.start()).append(' ');
            last = named.end();
        }
        out.append(rest.substring(last));
        if (OTHER_APP.matcher(out.toString().strip()).find()) return null;
        String q = SEARCHING.matcher(out.toString().strip()).replaceAll("");
        for (int i = 0; i < 3; i++) { String next = FILLER.matcher(" " + q + " ").replaceAll(" ").strip(); if (next.equals(q)) break; q = next; }
        q = q.replaceAll("^(?:에서|으로|로)\\s+", "").replaceAll("\\s*(?:을|를)$", "").replaceAll("\\s+", " ").strip();
        q = once(q);
        // "켜 줘" is a play only with the player named ("유튜브에서 아이유 켜 줘"): else it is a light, the Wi-Fi …
        if (w.matches(".*켜\\s*(?:줘|주세요)\\s*(?:요)?[.!~…]*$") && app.isEmpty()) return null;
        if (q.isEmpty() || GENERIC.contains(key(q))) return null;
        if (LISTEN.matcher(w).find() && app.isEmpty() && !MUSIC_WORD.matcher(w).find() && (q.split("\\s+").length < 3 || THING.matcher(q).find())) return null;
        for (String word : q.split("\\s+")) if (NOT_MEDIA.contains(key(word))) return null;
        return new PlayRequest(app, q);
    }
    /** A phrase said twice in a row once ("한로로 노래 한로로 노래" → "한로로 노래"); the words otherwise. */
    static String once(String q) {
        String[] parts = q.split(" ");
        for (int n = parts.length / 2; n >= 1; n--) {
            if (parts.length < 2 * n) continue;
            for (int at = 0; at + 2 * n <= parts.length; at++) {
                boolean twice = true;
                for (int k = 0; k < n && twice; k++) twice = parts[at + k].equals(parts[at + n + k]);
                if (!twice) continue;
                List<String> kept = new ArrayList<>();
                for (int k = 0; k < parts.length; k++) if (k < at + n || k >= at + 2 * n) kept.add(parts[k]);
                return once(String.join(" ", kept));
            }
        }
        return q;
    }
    /** play_media's own arguments: query, and app (its words or package) when named. Null without a query. */
    public static PlayRequest of(JSONObject args) {
        if (args == null) return null;
        String q = args.isNull("query") ? "" : args.optString("query").strip(), app = args.isNull("app") ? "" : args.optString("app").strip();
        if (q.isEmpty()) return null;
        return new PlayRequest(app.contains(".") ? app : NowPlaying.player(app), q);
    }
    /** play_media's arguments with the user's own words: the player is the one they said (named), never one the model added. */
    public static PlayRequest of(JSONObject args, String heard) {
        PlayRequest r = of(args);
        return r == null ? null : new PlayRequest(named(r.app, heard), r.query);
    }
    // The YouTube app said by its name: 유튜브, 유투브, 유튭, YouTube; never 유튜브 뮤직 (a player of its own).
    private static final Pattern SAYS_YOUTUBE = Pattern.compile("(?i)(?:유튜브|유투브|유튭|youtube)(?!\\s*(?:뮤직|음악|music))");
    private static final Pattern PLAYS = Pattern.compile("틀어|틀자|틀기|재생|들려");
    /**
     * The player a play is taken to name (준: "기본적으로 노래는 유튜브뮤직에서 틀고 / 앞에 유튜브라고 붙이면 유튜브에서 노래틀기"): the one
     * the user's words name, whatever the model wrote; else the model's (app: its words or a package), but never the YouTube
     * app for words that ask for the play and do not say it: models write "app":"유튜브" by habit, and the song then played in
     * the YouTube app. With no words heard (or words that are not the ask: an answer to "뭘 틀까?") the model's stays.
     */
    public static String named(String app, String heard) {
        String a = app == null ? "" : app.strip();
        String pkg = a.contains(".") ? a : NowPlaying.player(a);
        if (heard == null || heard.isBlank()) return pkg;
        String said = playerSaid(heard);
        if (!said.isEmpty()) return said;
        return YOUTUBE.equals(pkg) && PLAYS.matcher(heard).find() ? "" : pkg;
    }
    /** The player the words name with how it is reached or before what to play ("유튜브에서 …", "유튜브 뮤직으로 …", "멜론 앱에서"); "" for none. */
    public static String playerSaid(String words) {
        if (words == null) return "";
        String w = tidy(CALLED.matcher(words.strip().replaceAll("\\s+", " ")).replaceAll(""));
        Matcher named = APP_WORDS.matcher(w);
        return named.find() ? NowPlaying.player(named.group(1)) : "";
    }
    /** Whether the words name the YouTube app itself (not YouTube Music). */
    public static boolean saysYouTube(String words) { return words != null && SAYS_YOUTUBE.matcher(words).find(); }
    /**
     * A phone_task that is plainly a play request, as play_media takes it: the user's words decide (the delegation's own words
     * on GPT-Live, never a later line heard), and with none in yet the voice's request. Its text (the exact words to type)
     * is the search when it is in what was said, and its app the player when the words name none. Null otherwise.
     */
    public static PlayRequest fromTask(JSONObject args, String words) {
        String asked = args == null || args.isNull("request") ? "" : args.optString("request").strip();
        // The task itself must be a play: after a play that did not start, the voice's "재생 버튼 누르기" is a tap to make.
        if (!asked.isEmpty() && of(asked) == null) return null;
        String text = args == null || args.isNull("text") ? "" : args.optString("text").strip();
        String named = args == null || args.isNull("app") ? "" : args.optString("app").strip();
        // An app named that is no player (SmartThings, a TV app): its own task, never a YouTube search.
        if (!named.isEmpty() && !player(named) && NowPlaying.player(named).isEmpty()) return null;
        String said = words == null || words.isBlank() ? asked : words;
        PlayRequest heard = of(said);
        if (heard == null) return null;
        // The task's own app is the player only as the user's words allow (named): its "YouTube" for words that name none is not.
        String app = !heard.app.isEmpty() ? heard.app : named(named, words);
        String q = !text.isEmpty() && key(said).contains(key(text)) && !GENERIC.contains(key(text)) ? text : heard.query;
        return new PlayRequest(app, q);
    }

    /**
     * A media key the words ask for, as one of play, pause, next, previous; "" for none. "다음 곡", "잠깐만, 그게 다음 곡 재생해
     * 줘", "재생만 시켜 줘", "노래 멈춰". A question about it ("다음 곡 있어?", "계속 재생 중이야") is no command: media_status answers it.
     */
    public static String mediaKey(String words) {
        if (words == null) return "";
        String w = words.strip();
        // "다음 곡 틀어줄래?" asks for it; any other question does not.
        if (ASKED.matcher(w).find()) w = w.replaceAll("[?？]+$", "").strip();
        if (w.isEmpty() || w.contains("?") || w.contains("？")) return "";
        String t = VoiceTurns.bare(CALLED.matcher(w).replaceAll(""));
        // The filler 음 is not the start of 음악 ("음악 정지" was no command).
        t = t.replaceAll("^(?:잠깐만?|아니|아냐|그게|그거|저기|음(?!악)|어|지금|그럼|그냥)+", "");
        t = t.replaceAll("(?:유튜브뮤직|유튜브|멜론|스포티파이|지니)(?:에서|도|를|을)?", "").replaceAll("(?:노래|음악|영상|곡)(?:을|를|도)?(?=멈춰|정지|일시정지|꺼|그만)", "");
        if (t.isEmpty() || t.codePointCount(0, t.length()) > 18 || t.matches(".*(?:뭐|뭔|무슨|제목|있어|있나|있니|알려|중이|나와|나오).*")) return "";
        if (t.matches("(?:다음|다음꺼|다음거)(?:곡|노래|영상|꺼|거)?(?:으로|로)?(?:넘겨|넘어가|틀어|재생|재생해|가|가줘|해)?(?:줘|주세요|해줘|시켜줘|줄래|주실래)?(?:요)?")) return "next";
        if (t.matches("(?:이전|앞|전)(?:곡|노래|영상|꺼|거)(?:으로|로)?(?:돌려|넘겨|틀어|재생|재생해|가)?(?:줘|주세요|해줘|줄래|주실래)?(?:요)?")) return "previous";
        if (t.matches("(?:일시)?(?:정지|멈춰|멈춤|스톱|그만|꺼)(?:해|시켜)?(?:줘|주세요|줄래|주실래)?(?:요)?")) return "pause";
        if (t.matches("(?:지금)?(?:정지된|멈춘|멈춰있는|일시정지된)?(?:거|것|걸)?(?:다시|계속)?(?:재생|틀어|틀기|켜)(?:해|시켜)?(?:줘|주세요|줄래|주실래)?(?:요)?(?:재생만(?:해|시켜)?(?:줘|주세요)?(?:요)?)?")
            || t.matches(".{0,8}재생만(?:해|시켜)?(?:줘|주세요)?(?:요)?") && !t.contains("다음")) return "play";
        return "";
    }
    /**
     * What GPT-Live's hand-off is when the app can do it at once, with no turn of the hands: {"name": "media", "args":
     * {"command": …}} for a media key, {"name": "play_media", "args": {"query": …, "app": …}} for a play request, or null.
     * Only when the words heard and the voice's request say the same thing (either alone when the other is empty): a short
     * answer heard ("다음", "그거 꺼") read alone as a key skipped the song or paused the music while the voice asked for the
     * next notice or the flashlight. The heard words' search is played. playing: something plays now (a pause only then:
     * "그만" with nothing playing may mean the talk).
     */
    public static JSONObject direct(String heard, String request, boolean playing) {
        boolean h = heard != null && !heard.isBlank(), r = request != null && !request.isBlank();
        String keyHeard = mediaKey(heard), keyAsked = mediaKey(request);
        String key = h && r ? (keyHeard.equals(keyAsked) ? keyAsked : "") : h ? keyHeard : keyAsked;
        if (!key.isEmpty()) return "pause".equals(key) && !playing ? null : obj("name", DeviceActions.MEDIA, "args", obj("command", key));
        if (!keyHeard.isEmpty() || !keyAsked.isEmpty()) return null;
        PlayRequest fromHeard = h ? of(heard) : null, fromAsked = r ? of(request) : null;
        PlayRequest p = h && r ? (fromHeard != null && fromAsked != null && agree(fromHeard, fromAsked) ? fromHeard : null) : h ? fromHeard : fromAsked;
        if (p == null) return null;
        JSONObject args = obj("query", p.query); if (!p.app.isEmpty()) put(args, "app", p.app);
        return obj("name", FUNCTION, "args", args);
    }
    /** Two plays ask for the same thing: the same player (or one names none) and one search holds the other's words. */
    private static boolean agree(PlayRequest a, PlayRequest b) {
        if (!a.app.isEmpty() && !b.app.isEmpty() && !a.app.equals(b.app)) return false;
        String ka = key(a.query), kb = key(b.query);
        return ka.contains(kb) || kb.contains(ka) || words(a.query).stream().allMatch(kb::contains) || words(b.query).stream().allMatch(ka::contains);
    }

    // What is watched, not listened to: the YouTube app's, whatever the default. The soft words (a drama's OST is a song) only
    // without a word for music.
    private static final Pattern VIDEO = Pattern.compile("(?i)동영상|영상|비디오|뮤비|뮤직\\s*비디오|직캠|쇼츠|shorts|브이로그|vlog|먹방|예고편|유튜버");
    private static final Pattern VIDEO_SOFT = Pattern.compile("뉴스|예능|강의|강좌|리뷰|하이라이트|다큐|드라마|영화|애니|방송|채널|중계");
    private static final Pattern SONG_WORD = Pattern.compile("(?i)노래|음악|곡|앨범|ost|주제가|플레이리스트|믹스|라디오");
    /** Whether what is asked for is a video (영상, 뮤비, 뉴스, 예능 …) rather than a song. */
    public static boolean video(String query) {
        if (query == null || query.isBlank()) return false;
        return VIDEO.matcher(query).find() || VIDEO_SOFT.matcher(query).find() && !SONG_WORD.matcher(query).find();
    }
    /** The player with nothing known of what is asked (app(named, current, "", installed)). */
    public static String app(String named, String current, Predicate<String> installed) { return app(named, current, "", installed); }
    /**
     * The player (준: "기본적으로 노래는 유튜브뮤직에서 틀고 / 앞에 유튜브라고 붙이면 유튜브에서 노래틀기"): the one named (when it is
     * here); a video asked for is YouTube's; else the music app that plays or waits now (Melon; the YouTube app's own session is
     * no reason, a song played there before only because it was the default); else YouTube Music; else YouTube; else any player
     * here; "" when none is. Before, YouTube was the default and a song with no player said opened as a video.
     */
    public static String app(String named, String current, String query, Predicate<String> installed) {
        Predicate<String> here = installed == null ? p -> true : installed;
        if (named != null && !named.isBlank() && here.test(named)) return named;
        if (video(query) && here.test(YOUTUBE)) return YOUTUBE;
        if (current != null && !current.isBlank() && player(current) && !YOUTUBE.equals(current) && here.test(current)) return current;
        if (here.test(YOUTUBE_MUSIC)) return YOUTUBE_MUSIC;
        if (here.test(YOUTUBE)) return YOUTUBE;
        for (String[] p : NowPlaying.PLAYERS) if (here.test(p[0])) return p[0];
        return "";
    }
    /** Whether the package is one of the players (NowPlaying.PLAYERS). */
    public static boolean player(String pkg) { for (String[] p : NowPlaying.PLAYERS) if (p[0].equals(pkg)) return true; return false; }

    /**
     * The video to start among YouTube's results, by id ("" none): the first that is neither on air nor a Short whose title
     * holds every word of the query, else the first that is neither. YouTube's own order otherwise; ads are not in it.
     */
    public static String pick(List<MyTube.Video> found, String query) {
        if (found == null) return "";
        List<String> words = words(query);
        for (MyTube.Video v : found) if (playable(v) && !words.isEmpty() && words.stream().allMatch(k -> key(v.title()).contains(k))) return v.id();
        for (MyTube.Video v : found) if (playable(v)) return v.id();
        return "";
    }
    private static boolean playable(MyTube.Video v) { return v != null && v.id() != null && !v.id().isBlank() && !v.live() && !v.shortForm(); }
    /** The query's words as compared (no particles of one letter, nothing generic). */
    static List<String> words(String query) {
        List<String> out = new ArrayList<>();
        for (String w : (query == null ? "" : query).split("\\s+")) { String k = key(w); if (k.length() >= 1 && !GENERIC.contains(k)) out.add(k); }
        return out;
    }
    /**
     * Whether the player plays what was asked: its session (pkg) plays, and it is not just the same track that was there
     * before, playing or paused (a new title, or a title that holds a word of the query, or that app had no session before).
     * An ad before the video plays under the right app: that counts, its title is said as the app gives it.
     */
    public static boolean playing(NowPlaying.Snapshot before, NowPlaying.Snapshot after, String pkg, String query) {
        if (after == null || !after.pkg().equals(pkg) || !after.moving()) return false;
        // Paused before is no proof: the old track resumed (YouTube's results page after a refused search, a music app that
        // opened on its last song) was called "틀었어요".
        if (before == null || !before.pkg().equals(pkg)) return true;
        if (!after.title().equals(before.title())) return true;
        for (String w : words(query)) if (key(after.title()).contains(w)) return true;
        return false;
    }
    /**
     * Whether a paused session is the item asked for, opened paused, so one play signal may start it: a title other than the
     * one there before, or one that holds a word of the query. The old track left paused is never resumed in its place.
     */
    public static boolean opened(NowPlaying.Snapshot before, NowPlaying.Snapshot after, String pkg, String query) {
        if (after == null || !after.pkg().equals(pkg)) return false;
        if (before == null || !before.pkg().equals(pkg) || !after.title().equals(before.title())) return true;
        for (String w : words(query)) if (key(after.title()).contains(w)) return true;
        return false;
    }
    /** Whether the app in front before (front) comes back after the player starts: a navigation app, not the player itself nor this app. */
    public static boolean returnTo(String front, String player, String own) {
        return front != null && NAV_APPS.contains(front) && !front.equals(player) && !front.equals(own);
    }

    /**
     * How a play went, as MediaPlay saw it. label: the player's name; route: "watch" (the video's own page), "results"
     * (YouTube's results page), "address" (YouTube Music's own page of what was found), "search" (the app's play-from-search),
     * "app" (its own search); started: Android let it start
     * (else a tap-to-open notification is up, or nothing could); searchError: why YouTube's search could not be read ("" when
     * it was); access: 알림 접근 (without it nothing can be checked); after: the player's session at the end (null: none);
     * played: PlayRequest.playing; back: the navigation app's name it went back to ("" none); beside: opened beside the map on
     * a wide screen; pausedBack: it stopped when the map came back; other: a music app plays another song than the one asked
     * (its results page's top card, 입춘 for "…사랑하게 될 거야", 2026-12-05 01:35), and that song's row was not found.
     */
    public record Ran(String label, String query, String route, boolean started, boolean notified, String searchError, boolean access,
                      NowPlaying.Snapshot after, boolean played, String back, boolean beside, boolean pausedBack, boolean other) {
        public Ran(String label, String query, String route, boolean started, boolean notified, String searchError, boolean access,
                   NowPlaying.Snapshot after, boolean played, String back, boolean beside, boolean pausedBack) {
            this(label, query, route, started, notified, searchError, access, after, played, back, beside, pausedBack, false);
        }
    }
    /** play_media's answer: ok only when it is known to play (or, unchecked, at least started), and the one sentence to say. */
    public static JSONObject result(Ran r) {
        String q = "‘" + r.query + "’";
        String where = r.label + "에서 ";
        String say;
        boolean ok;
        if (!r.started) {
            ok = false;
            say = r.notified ? "지금은 " + r.label + " 앱을 바로 열 수 없어서 알림으로 남겼어요. 알림을 누르면 " + q + " 화면이 열려요."
                : r.label + " 앱을 열지 못했어요. 화면 잠금을 풀었는지, 다른 앱 위에 표시 권한이 있는지 봐 주세요.";
        } else if (!r.searchError.isEmpty() && "results".equals(r.route)) {
            ok = r.played;
            say = "유튜브 검색 결과를 읽지 못해서(" + r.searchError.replaceAll("[.。]+$", "") + ") " + q + " 검색 화면을 열었어요."
                + (r.played ? " 지금 " + playingWhat(r.after) + " 나와요." : " 첫 영상은 아직 누르지 않았어요.");
        } else if (!r.access) {
            ok = true;
            say = where + q + ("watch".equals(r.route) ? " 첫 영상을 열었어요." : "address".equals(r.route) ? " 곡을 열었어요." : " 틀어 달라고 보냈어요.")
                + " 재생되는지는 " + Brand.NAME + "에 ‘알림 접근’을 허용하면 확인해 드려요.";
        } else if (r.played && r.pausedBack) {
            ok = false;
            say = where + playingWhat(r.after) + " 틀었는데, " + r.back + "로 돌아오니 멈췄어요. 다시 틀까요?";
        } else if (r.played && r.other) {
            // Never "틀었어요" for a song not asked (it was called played: 입춘 for "사랑하게 될 거야").
            ok = false;
            say = where + q + " 곡을 결과에서 찾지 못했어요. 지금 " + playingWhat(r.after) + " 나와요." + (r.back.isEmpty() ? "" : " " + r.back + "로 돌아왔어요.");
        } else if (r.played) {
            ok = true;
            say = where + playingWhat(r.after) + " 틀었어요." + (r.beside ? " " + r.back + " 옆에 열었어요." : !r.back.isEmpty() ? " " + r.back + "로 돌아왔어요." : "");
        } else {
            ok = false;
            String now = r.after == null ? "재생 정보가 없어요" : r.after.pkg().isEmpty() ? "" : "지금 " + NowPlaying.say(r.after).replaceAll("[.。]$", "");
            say = where + q + ("watch".equals(r.route) ? " 영상을 열었지만" : "address".equals(r.route) ? " 곡을 열었지만" : " 찾아 틀기를 보냈지만") + " 아직 재생되지 않았어요" + (now.isEmpty() ? "." : " (" + now + ").")
                + (r.back.isEmpty() ? "" : " " + r.back + "로 돌아왔어요.");
        }
        JSONObject value = obj("ok", ok, "tool", FUNCTION, "app", r.label, "query", r.query, "route", r.route, "started", r.started,
            "playing", r.played, "checked", r.access, "say", say);
        if (r.after != null && r.after.titled()) put(value, "title", r.after.title());
        if (!r.searchError.isEmpty()) put(value, "search_error", r.searchError);
        if (!r.back.isEmpty()) put(value, r.beside ? "beside" : "returned", r.back);
        if (!r.access) put(value, "notification_access", false);
        return value;
    }
    /** "한로로 ‘입춘’" as the session says it, the query when it says nothing. */
    private static String playingWhat(NowPlaying.Snapshot s) {
        if (s == null || !s.titled()) return "요청한 곡이";
        String title = s.title(), artist = s.artist();
        boolean inTitle = !artist.isEmpty() && title.toLowerCase(Locale.ROOT).contains(artist.toLowerCase(Locale.ROOT));
        return (artist.isEmpty() || inTitle ? "" : artist + " ") + "‘" + title + "’";
    }

    /** The tool for the voice assistant (Live's form). */
    public static JSONObject declaration() {
        return obj("name", FUNCTION, "description", "Find and play a song or a video by its name (X 틀어 줘, X 재생해 줘, X 틀어줄래?). With no app said a song plays in YouTube Music and a video in YouTube. "
            + "It opens the item itself, checks that it plays, and brings the map back when it was in front. Never phone_task for this. Say its say sentence.",
            "parameters", obj("type", "OBJECT", "properties", obj(
                "query", obj("type", "STRING", "description", "What to search for, as the user said it (artist and title), without the app's name or the asking words"),
                "app", obj("type", "STRING", "description", "Only when the user said the player (유튜브에서 … → 유튜브; 유튜브 뮤직, 멜론, 스포티파이). Never add one they did not say: leave it out")), "required", arr("query")));
    }

    static String key(String text) { return NowPlaying.key(text); }
}
