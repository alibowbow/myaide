package dev.jun.gyeot.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 들퍼레 하이파이's YouTube Music for every AI of the app (준: "유튜브 뮤직을 컨트롤 할 수 있는 유용한 매크로들 구상해줘, 들퍼레하이파이에
 * 넣을 것들", "Ai 에이전트들이 쓰기에 쉽게", "기능조작이 자유자재로 원활하게 되는게 중요해"): 퍼레, 음성조작, the voice assistant and the
 * main chat had only play, pause, next, previous and a search to play, while the LP page could pick a row of the queue, move the
 * place, start 좋아요·슈퍼믹스 and an artist's own songs. One tool, hifi, now does all of it for them: a named thing to do (do, one
 * of OPS) and at most a name (q) and a number (n), defaults where they say nothing, so a model never puts steps together. Its
 * answer is what YouTube Music's own session then says (checked), the sentence to say (did, or why with the one tap that fixes it),
 * and what plays with what comes next; a model says did and makes nothing up. Stops are kept as one plan at a time (this song
 * to its end, n songs more, n minutes with the last half minute faded), a new one in place of the old. Shuffle, repeat, like and
 * dislike are YouTube Music's own buttons (custom actions on its session) when it shows them: Android's media controls have none.
 * One declaration (declaration()) makes every AI's tool: 퍼레's and 음성조작's (tool()), the main chat's (ToolSchemas), the voice's.
 * Pure Java (tools/HiFiRegression); the phone side is HiFiRunner over YtMusicLink.
 */
public final class HiFi {
    private HiFi() {}
    public static final String FUNCTION = "hifi";
    /** What it does, in the order the tool lists them. */
    public static final List<String> OPS = List.of("now", "play", "pause", "next", "previous", "liked", "supermix", "artist", "song",
        "restart", "seek", "forward", "back", "pick", "until_end", "more", "sleep", "cancel", "shuffle", "repeat", "like", "dislike");
    /** The ones YouTube Music's session must be there for (a track playing or paused). */
    public static final Set<String> NEEDS_SESSION = Set.of("pause", "next", "previous", "restart", "seek", "forward", "back", "pick",
        "until_end", "more", "shuffle", "repeat", "like", "dislike");
    /** YouTube Music's own buttons (its session's custom actions). */
    public static final Set<String> BUTTONS = Set.of("shuffle", "repeat", "like", "dislike");

    // ── the one declaration ─────────────────────────────────────────────

    static final String DESCRIPTION = "유튜브 뮤직을 조작하고 확인한다. 들퍼레 하이파이의 유튜브 뮤직: 유튜브 뮤직이라고 했거나, 대기열·자리 옮기기·"
        + "멈춤 예약·셔플·반복·좋아요처럼 다른 도구로 못 하는 일에 쓴다. 묻지 말고 바로 부르고, 결과의 did를 그대로 말한다(ok가 false면 why).";
    static final String DO = "하나 고르기. now=지금 곡·다음 곡 · play=다시 틀기 · pause=멈춤 · next·previous=다음·이전 곡 · liked=좋아요 표시한 음악 · supermix=내 슈퍼믹스"
        + " · artist=q 가수 노래만 · song=q 곡(뒤에 그 가수 노래) · restart=처음부터 · seek=n초 자리로 · forward·back=n초 앞·뒤로(기본 10)"
        + " · pick=대기열 n번째(1=다음 곡)나 q 제목 · until_end=이 곡까지만 · more=n곡 더 듣고 멈춤 · sleep=n분 뒤 서서히 멈춤 · cancel=멈춤 예약 취소"
        + " · shuffle·repeat·like·dislike=유튜브 뮤직의 셔플·반복·좋아요·싫어요 버튼";
    static final String Q = "가수·곡 이름. artist, song, pick에서";
    static final String N = "초·곡 수·분·번호. 초(seek·forward·back, 1분 20초=80), 곡 수(more), 분(sleep), 대기열 번호(pick)";

    /**
     * The tool in the voice assistant's form (Live: upper-case types); ToolSchemas.canonical makes everyone else's from it. Each
     * description's first sentence is short: 음성조작 sends only that (VoiceControlPrompt), within Groq's free minute twice over.
     */
    public static JSONObject declaration() {
        return obj("name", FUNCTION, "description", DESCRIPTION, "parameters", obj("type", "OBJECT",
            "properties", obj("do", obj("type", "STRING", "enum", arr(OPS.toArray()), "description", DO),
                "q", obj("type", "STRING", "description", Q), "n", obj("type", "INTEGER", "description", N)),
            "required", arr("do")));
    }
    /** 퍼레's and 음성조작's form (BuddyTools: Groq's {"type":"function","function":{…}}). */
    public static JSONObject tool() { return obj("type", "function", "function", ToolSchemas.canonical(declaration())); }

    /** The main chat's instruction while hifi is offered (MainChatEngine). */
    public static final String INSTRUCTIONS = " Exception: this conversation also offers hifi, which controls YouTube Music on the user's phone"
        + " (들퍼레 하이파이): what plays and what comes next, play, pause, next, previous, 좋아요 표시한 음악, 내 슈퍼믹스, one artist's songs only,"
        + " a song, a row of the queue, moving in the song, stopping after this song, after n more songs or in n minutes, shuffle, repeat,"
        + " like. When the user asks for any of it, call it at once without asking what they named already, and answer from its result:"
        + " did when ok is true, why and its fix when not; never say it happened when ok is false, and say it was only sent when checked is false.";
    /** Words the main chat offers hifi for: YouTube Music by name, or the music's controls (a word too many costs a few tokens). */
    private static final Pattern ASKS = Pattern.compile("유튜브 ?뮤직|youtube ?music|yt ?music|하이파이|hi-?fi|셔플|반복 ?재생|한 ?곡 ?반복|대기열"
        + "|처음부터|되감|빨리 ?감|\\d+ ?초 ?(앞|뒤)|이 ?곡 ?까지만|곡만 ?더|\\d+ ?분 ?(뒤|후)에? ?.{0,6}(꺼|끄|멈|정지|그만)|수면 ?타이머|잠들"
        + "|좋아요 ?(눌러|표시|해|추가)|싫어요|(노래|음악|곡|플레이리스트).{0,12}(틀어|멈춰|꺼|넘겨|다음|이전|재생|정지|일시)|(다음|이전|지난) ?곡"
        + "|지금 ?(나오는|뭐 ?나와|무슨 ?(노래|곡))|노래만", Pattern.CASE_INSENSITIVE);
    public static boolean asks(String words) { return words != null && ASKS.matcher(words).find(); }

    // ── what a model asks ───────────────────────────────────────────────

    /** One call: what to do, the name (""), the number (-1: none said). */
    public record Ask(String op, String q, int n) {}
    private static final Map<String, String> SAME = Map.ofEntries(
        Map.entry("prev", "previous"), Map.entry("previous_song", "previous"), Map.entry("back_song", "previous"), Map.entry("last", "previous"),
        Map.entry("skip", "next"), Map.entry("next_song", "next"), Map.entry("resume", "play"), Map.entry("continue", "play"), Map.entry("unpause", "play"),
        Map.entry("stop", "pause"), Map.entry("mix", "supermix"), Map.entry("my_supermix", "supermix"), Map.entry("likes", "liked"),
        Map.entry("liked_songs", "liked"), Map.entry("favorites", "liked"), Map.entry("start_over", "restart"), Map.entry("beginning", "restart"),
        Map.entry("replay", "restart"), Map.entry("rewind", "back"), Map.entry("backward", "back"), Map.entry("ff", "forward"),
        Map.entry("fast_forward", "forward"), Map.entry("queue", "pick"), Map.entry("jump", "pick"), Map.entry("play_queue", "pick"),
        Map.entry("this_song", "until_end"), Map.entry("end", "until_end"), Map.entry("stop_after", "until_end"), Map.entry("songs", "more"),
        Map.entry("timer", "sleep"), Map.entry("sleep_timer", "sleep"), Map.entry("unset", "cancel"), Map.entry("cancel_stop", "cancel"),
        Map.entry("thumbs_up", "like"), Map.entry("thumbs_down", "dislike"), Map.entry("loop", "repeat"), Map.entry("random", "shuffle"),
        Map.entry("state", "now"), Map.entry("status", "now"), Map.entry("what", "now"), Map.entry("now_playing", "now"),
        Map.entry("artist_songs", "artist"), Map.entry("play_artist", "artist"), Map.entry("play_song", "song"), Map.entry("search", "song"));
    /** The op a word names ("" for none): one of OPS, or a name models use for one ("prev", "skip", "rewind" …). */
    public static String op(String said) {
        String k = said == null ? "" : said.strip().toLowerCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
        if (OPS.contains(k)) return k;
        return SAME.getOrDefault(k, "");
    }
    /**
     * A model's call read (an object as Live sends it, or as the text models' JSON gives it): its op and values, with the
     * defaults (forward and back 10 s, more 1 song, sleep 30 minutes); IllegalArgumentException with the words to say when it
     * cannot be done (an unknown op, a song with no name, a seek with no place).
     */
    public static Ask parse(JSONObject args) {
        JSONObject a = args == null ? new JSONObject() : args;
        String op = op(first(a, "do", "op", "action", "command"));
        if (op.isEmpty()) throw new IllegalArgumentException("do는 " + String.join(", ", OPS) + " 중 하나예요");
        String q = one(first(a, "q", "query", "name", "title", "song", "artist"), 80);
        int n = number(a.opt("n"));
        if (n < 0) n = number(firstObject(a, "seconds", "minutes", "count", "number", "at"));
        if (n < 0 && "seek".equals(op)) n = seconds(q);
        switch (op) {
            case "artist", "song" -> { if (q.isEmpty()) throw new IllegalArgumentException("어떤 " + ("artist".equals(op) ? "가수" : "곡") + "인지 q에 주세요"); }
            case "seek" -> { if (n < 0) throw new IllegalArgumentException("몇 초 자리로 옮길지 n에 주세요 (1분 20초=80)"); n = Math.min(n, 12 * 3600); }
            case "forward", "back" -> n = n <= 0 ? 10 : Math.min(n, 3600);
            case "more" -> n = n <= 0 ? 1 : Math.min(n, 100);
            case "sleep" -> n = n <= 0 ? 30 : Math.min(n, 12 * 60);
            case "pick" -> { if (n <= 0 && q.isEmpty()) throw new IllegalArgumentException("대기열 몇 번째인지(n, 1=다음 곡)나 곡 제목(q)을 주세요"); }
            default -> { }
        }
        return new Ask(op, q, n);
    }
    private static String first(JSONObject a, String... keys) {
        for (String k : keys) { Object v = a.opt(k); if (v instanceof String s && !s.isBlank()) return s; }
        return "";
    }
    private static Object firstObject(JSONObject a, String... keys) {
        for (String k : keys) { Object v = a.opt(k); if (v != null && v != JSONObject.NULL) return v; }
        return null;
    }
    /** A whole number a model sent (a number, "80", "1:20"), -1 for none. */
    static int number(Object v) {
        if (v instanceof Number num) { double d = num.doubleValue(); return Double.isNaN(d) || d < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, Math.round(d)); }
        if (v instanceof String s) {
            String t = s.strip();
            if (t.matches("\\d{1,7}")) return Integer.parseInt(t);
            return seconds(t);
        }
        return -1;
    }
    /** "1:20" or "1:02:03" as seconds, "1분 20초" too; -1 when it is neither. */
    static int seconds(String s) {
        String t = s == null ? "" : s.strip();
        java.util.regex.Matcher c = Pattern.compile("^(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})$").matcher(t);
        if (c.matches()) return (c.group(1) == null ? 0 : Integer.parseInt(c.group(1)) * 3600) + Integer.parseInt(c.group(2)) * 60 + Integer.parseInt(c.group(3));
        java.util.regex.Matcher k = Pattern.compile("^(?:(\\d{1,3})\\s*분)?\\s*(?:(\\d{1,4})\\s*초)?$").matcher(t);
        if (!t.isEmpty() && k.matches() && (k.group(1) != null || k.group(2) != null))
            return (k.group(1) == null ? 0 : Integer.parseInt(k.group(1)) * 60) + (k.group(2) == null ? 0 : Integer.parseInt(k.group(2)));
        return -1;
    }
    private static String one(String s, int most) {
        String t = s == null ? "" : s.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
        return t.length() > most ? t.substring(0, most).strip() : t;
    }

    // ── what the session says ───────────────────────────────────────────

    /** "1:23" ("" unknown). */
    public static String clock(long ms) {
        if (ms < 0) return "";
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
    /** "한로로 ‘입춘’", the title alone when the artist is in it or none. */
    public static String what(String title, String artist) {
        String t = title == null ? "" : title.strip(), a = artist == null ? "" : artist.strip();
        if (t.isEmpty()) return a.isEmpty() ? "지금 곡" : a + "의 곡";
        boolean in = !a.isEmpty() && t.toLowerCase(Locale.ROOT).contains(a.toLowerCase(Locale.ROOT));
        return (a.isEmpty() || in ? "" : a + " ") + "‘" + t + "’";
    }
    /** The items after the one playing (the queue's next ones), at most most; none when the playing item is not in it. */
    public static List<YtMusic.Item> upcoming(YtMusic.Session s, int most) {
        List<YtMusic.Item> out = new ArrayList<>();
        if (s == null || !s.present()) return out;
        YtMusic.Queue q = YtMusic.queue(s.queue(), s.activeQueueId());
        if (!q.shared()) return out;
        for (int i = q.at() + 1; i < q.items().size() && out.size() < most; i++) out.add(q.items().get(i));
        return out;
    }
    /** What plays, for the answer: title, artist, playing, place and length, the next three, how many are left in the queue. */
    public static JSONObject snapshot(YtMusic.Session s, long now) {
        if (s == null || !s.present()) return obj("playing", false, "title", "", "artist", "", "next", arr());
        JSONArray next = arr(); int k = 1;
        for (YtMusic.Item i : upcoming(s, 3)) next.put(obj("n", k++, "title", i.title(), "artist", i.artist()));
        YtMusic.Queue q = YtMusic.queue(s.queue(), s.activeQueueId());
        return obj("title", s.title(), "artist", s.artist(), "playing", s.playing(), "pos", clock(YtMusic.position(s, now)),
            "length", clock(s.durationMs()), "next", next, "queue_left", q.shared() ? q.items().size() - q.at() - 1 : -1,
            "queue_title", s.queueTitle());
    }
    /** "지금 한로로 ‘입춘’ · 1:23 / 3:40 · 다음 ‘0+0’" ("멈춰 있어요" when paused). */
    public static String nowLine(YtMusic.Session s, long now) {
        if (s == null || !s.present() || (s.title().isEmpty() && !s.playing())) return "유튜브 뮤직에서 지금 나오는 곡이 없어요";
        String place = clock(YtMusic.position(s, now)), length = clock(s.durationMs());
        StringBuilder b = new StringBuilder(s.playing() ? "지금 " : "멈춰 있어요 · ").append(what(s.title(), s.artist()));
        if (!place.isEmpty()) b.append(" · ").append(place).append(length.isEmpty() ? "" : " / " + length);
        List<YtMusic.Item> next = upcoming(s, 1);
        if (!next.isEmpty()) b.append(" · 다음 ").append(what(next.get(0).title(), next.get(0).artist()));
        return b.toString();
    }

    /** The answer every call gets: ok, did (or why and the tap that fixes it), whether the session showed it (checked), what plays. */
    public static JSONObject result(String op, boolean ok, boolean checked, String did, String why, String fix, YtMusic.Session s, long now) {
        String said = ok ? did : why;
        return obj("ok", ok, "do", op, "checked", ok && checked, "did", ok ? did : "", "why", ok ? "" : why, "fix", fix == null ? "" : fix,
            "say", said, "now", snapshot(s, now));
    }
    /**
     * Why nothing can be done on this phone now, as {words, the tap that fixes it}, or null: no app (the Play Store); no 알림 접근
     * for what reads or drives its session (starts still open his app by their address, only unchecked); nothing there for what
     * needs a track playing or paused.
     */
    public static String[] cannot(YtMusic.Session s, String op) {
        if (s == null || !s.installed()) return new String[]{"유튜브 뮤직 앱이 이 폰에 없어요", "store"};
        if ("cancel".equals(op)) return null;
        if (!s.access() && !STARTS.contains(op)) return new String[]{"유튜브 뮤직을 조작하려면 알림 접근을 허용해 주세요", "notices"};
        if (NEEDS_SESSION.contains(op) && (!s.present() || (s.title().isEmpty() && !s.playing())))
            return new String[]{"유튜브 뮤직에서 지금 나오는 곡이 없어요 · 좋아요 음악(liked), 슈퍼믹스(supermix), 가수(artist)나 곡(song)으로 틀 수 있어요", ""};
        return null;
    }
    /** What starts music of its own (by an address or a search: his app opens it when its session does not take it). */
    public static final Set<String> STARTS = Set.of("liked", "supermix", "artist", "song");
    /** 을/를 after a name as said ("‘입춘’을", "한로로를"). */
    public static String eul(String word) { String w = word == null ? "" : word; return Brand.josa(bare(w), "을", "를").substring(bare(w).length()); }
    /** 으로/로 after a name ("한로로로", "‘입춘’으로"). */
    public static String ro(String word) { String w = word == null ? "" : word; return Brand.euro(bare(w)).substring(bare(w).length()); }
    private static String bare(String w) { return w.replaceAll("[’'\"”」)\\s]+$", ""); }

    // ── checks of what the session then says ────────────────────────────

    /** The place a seek goes to (ms): restart 0, seek n s, forward and back n s from now; never past the song's last 1.5 s. */
    public static long seekTo(String op, int n, long pos, long dur) {
        long p = Math.max(0, pos), to = switch (op) {
            case "restart" -> 0;
            case "seek" -> n * 1000L;
            case "forward" -> p + n * 1000L;
            case "back" -> Math.max(0, p - n * 1000L);
            default -> p;
        };
        if (dur > 0) to = Math.min(to, Math.max(0, dur - 1500));
        return Math.max(0, to);
    }
    /** A seek shown: the place within 2.5 s of where it went. */
    public static boolean placed(YtMusic.Session s, long to, long now) {
        long p = YtMusic.position(s, now);
        return s != null && s.present() && p >= 0 && Math.abs(p - to) <= 2500;
    }
    /** A skip shown: another track than before. */
    public static boolean moved(YtMusic.Session s, String beforeKey) {
        if (s == null || !s.present()) return false;
        String k = YtMusic.trackKey(s);
        return !k.isEmpty() && !k.equals(beforeKey);
    }
    /**
     * A previous with no song before it: the same track from its start (it was past its first seconds). Read after the wait for a
     * skip, so the song has played on a few seconds from its start meanwhile: near its start (10 s at most) and well before where
     * it was, never a song that only played on.
     */
    public static boolean restarted(YtMusic.Session s, long beforePos, long now) { return YtMusic.fromStart(s, beforePos, now); }
    /** The queue's item a pick means: the n-th after the one playing (1 = the next), or the one titled q (the next ones first). */
    public static YtMusic.Item target(YtMusic.Session s, int n, String q) {
        if (s == null || !s.present() || s.queue() == null || s.queue().isEmpty()) return null;
        YtMusic.Queue queue = YtMusic.queue(s.queue(), s.activeQueueId());
        if (q == null || q.isBlank()) {
            if (n <= 0 || !queue.shared()) return null;
            int i = queue.at() + n;
            return i < queue.items().size() ? queue.items().get(i) : null;
        }
        String want = norm(q);
        YtMusic.Item best = null; int bestScore = 0;
        List<YtMusic.Item> order = new ArrayList<>();
        int from = Math.max(0, queue.at() + 1);
        for (int i = from; i < queue.items().size(); i++) order.add(queue.items().get(i));
        for (int i = 0; i < from && i < queue.items().size(); i++) order.add(queue.items().get(i));
        for (YtMusic.Item i : order) {
            int score = match(want, norm(i.title()), norm(i.artist()));
            if (score > bestScore) { best = i; bestScore = score; }
        }
        return best;
    }
    /** How well the words name a song: its title exactly 4, "artist title" 3, the title in the words or the words in the title 2. */
    static int match(String want, String title, String artist) {
        if (want.isEmpty() || title.isEmpty()) return 0;
        if (want.equals(title)) return 4;
        if (!artist.isEmpty() && (want.equals(artist + " " + title) || want.equals(title + " " + artist))) return 3;
        if ((title.length() >= 2 && want.contains(title)) || (want.length() >= 2 && title.contains(want))) return 2;
        return 0;
    }
    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[‘’'\"“”「」()\\[\\]{}·.,!?~\\-_/]+", " ").replaceAll("\\s+", " ").strip();
    }

    /** 찾기's row for an artist's songs only (l:, all of them or a shuffle of them), or null. */
    public static JSONObject artistRow(JSONArray items) {
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject r = items.optJSONObject(i);
            if (r != null && r.optString("key").startsWith("l:")) return r;
        }
        return null;
    }
    /**
     * The row "X 틀어 줘" plays in YouTube Music (MediaPlay, 2026-12-06 23:29: its play-from-search opened the app's home and
     * searched nothing): the singer's whole list when the words name the singer only (한로로, 한로로 노래, 한로로 인기곡), never
     * one song with YouTube Music's radio after it; else the song's row (songRow: the one asked with the singer's list after it,
     * else YouTube's first). Null when nothing was found.
     */
    public static JSONObject playRow(JSONArray items, String q) {
        JSONObject artist = artistRow(items);
        if (artist != null) {
            String who = artist.optString("who", "");
            if (who.isEmpty()) who = artist.optString("title").replaceAll("\\s*노래\\s*(전체|셔플)$", "");
            if (onlySinger(q, who)) return artist;
        }
        return songRow(items, q);
    }
    private static final Pattern FILLER = Pattern.compile("노래들?|곡들?|음악|전체|모음|아무거나|아무곡|플레이리스트|인기곡|인기노래|히트곡|대표곡|명곡|의|꺼|거|님|좀|들");
    /** Whether the words are the singer's name and nothing but words for her songs. */
    public static boolean onlySinger(String q, String who) {
        String w = norm(q).replace(" ", ""), n = norm(who).replace(" ", "");
        if (n.isEmpty() || w.isEmpty()) return false;
        String rest;
        if (w.contains(n)) rest = w.replace(n, "");
        else {
            StringBuilder b = new StringBuilder();
            boolean named = false;
            for (String t : (q == null ? "" : q).strip().split("\\s+")) {
                if (YtMusicArtist.named(t, who)) { named = true; continue; }
                b.append(norm(t).replace(" ", ""));
            }
            if (!named) return false;
            rest = b.toString();
        }
        return FILLER.matcher(rest).replaceAll("").isEmpty();
    }
    /**
     * 찾기's row for a song by its words: the best title match (one with the artist's list after it before a lone one), else the
     * first song found (YouTube's own order), null when none.
     */
    public static JSONObject songRow(JSONArray items, String q) {
        String want = norm(q);
        JSONObject best = null, first = null; int bestScore = 0;
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject r = items.optJSONObject(i);
            if (r == null) continue;
            String key = r.optString("key");
            if (!key.startsWith("a:") && !key.startsWith("v:")) continue;
            if (first == null) first = r;
            String sub = r.optString("sub");
            int score = match(want, norm(r.optString("title")), norm(sub.contains("·") ? sub.substring(0, sub.indexOf('·')) : sub)) * 2 + (key.startsWith("a:") ? 1 : 0);
            if (score > bestScore && score > 1) { best = r; bestScore = score; }
        }
        return best != null ? best : first;
    }

    // ── YouTube Music's own buttons ─────────────────────────────────────

    /** A custom action on its session: its action string and the name it shows. */
    public record Button(String action, String name) {}
    private static final Pattern SHUFFLE = Pattern.compile("셔플|shuffle|무작위|랜덤|random", Pattern.CASE_INSENSITIVE),
        REPEAT = Pattern.compile("반복|repeat|loop", Pattern.CASE_INSENSITIVE),
        DISLIKE = Pattern.compile("싫어요|dislike|thumbs? ?down|마음에 들지 않|비추천", Pattern.CASE_INSENSITIVE),
        LIKE = Pattern.compile("좋아요|like|thumbs? ?up|마음에 들어|추천", Pattern.CASE_INSENSITIVE),
        UNDO = Pattern.compile("취소|해제|삭제|되돌|remove|undo|unlike|undislike|clear", Pattern.CASE_INSENSITIVE),
        ON_NOW = Pattern.compile("끄기|사용 ?중지|사용 ?안 ?함|해제|\\boff\\b|disable|turn off", Pattern.CASE_INSENSITIVE);
    private static String words(Button b) { return b == null ? "" : (b.name() + " " + b.action().replaceAll("[._]+", " ")).strip(); }
    /** The button an op presses, or null when YouTube Music shows none for it. */
    public static Button button(List<Button> all, String op) {
        if (all == null) return null;
        for (Button b : all) {
            String w = words(b);
            boolean hit = switch (op) {
                case "shuffle" -> SHUFFLE.matcher(w).find();
                case "repeat" -> REPEAT.matcher(w).find();
                case "dislike" -> DISLIKE.matcher(w).find();
                case "like" -> LIKE.matcher(w).find() && !DISLIKE.matcher(w).find();
                default -> false;
            };
            if (hit) return b;
        }
        return null;
    }
    /** A like or dislike button that takes it back (it shows "좋아요 취소"): already so, nothing pressed. */
    public static boolean undoes(Button b) { return b != null && UNDO.matcher(words(b)).find(); }
    /** A toggle's name that turns it off ("셔플 사용 중지"): it is on now. */
    public static boolean onNow(Button b) { return b != null && ON_NOW.matcher(b.name() == null ? "" : b.name()).find(); }
    /** The buttons' names in a line, for 폰 기록 (what YouTube Music shows this app). */
    public static String names(List<Button> all) {
        List<String> out = new ArrayList<>();
        if (all != null) for (Button b : all) out.add(b.name().isBlank() ? b.action() : b.name());
        return out.isEmpty() ? "없음" : String.join(" · ", out);
    }
    /** What a button press did, by its name before and after. */
    public static String pressed(String op, Button before, Button after) {
        String thing = switch (op) { case "shuffle" -> "셔플"; case "repeat" -> "반복"; case "like" -> "좋아요"; default -> "싫어요"; };
        if ("like".equals(op) || "dislike".equals(op)) return thing + "를 눌렀어요";
        if (after != null && before != null && !after.name().equals(before.name()))
            return onNow(after) ? thing + "을 켰어요" : onNow(before) ? thing + "을 껐어요" : thing + " 버튼을 눌렀어요 · 지금 ‘" + after.name() + "’";
        return thing + " 버튼을 눌렀어요";
    }
    /** Why a button cannot be pressed: YouTube Music shows this app none for it. */
    public static String noButton(String op) {
        String thing = switch (op) { case "shuffle" -> "셔플"; case "repeat" -> "반복"; case "like" -> "좋아요"; default -> "싫어요"; };
        return "유튜브 뮤직이 이 앱에는 " + thing + " 버튼을 열어 주지 않아요 · 유튜브 뮤직 앱에서 눌러 주세요";
    }

    // ── one stop at a time: this song, n songs more, n minutes ───────────

    /** How long before the end of the last song it is paused (the next one never starts), the fade's length, a plan's longest life. */
    public static final long END_MS = 700, FADE_MS = 30_000, LONGEST_MS = 12 * 3600_000L;
    /**
     * A stop kept: kind "end" (songs more after this one: 0 for this song only, the track it was on and how many changed since)
     * or "sleep" (until, on the elapsed clock); made: when; fadeFrom: the volume before the fade (-1 not yet, -2 the user took
     * it over: no more fading, nothing put back); fadeSet: the volume the fade set last.
     */
    public record Plan(String kind, int songs, String lastKey, int changes, long until, long made, int fadeFrom, int fadeSet) {
        public JSONObject json(long now, long wall) {
            return obj("kind", kind, "songs", songs, "lastKey", lastKey, "changes", changes, "until", until > 0 ? wall + (until - now) : 0,
                "made", wall - (now - made), "fadeFrom", fadeFrom, "fadeSet", fadeSet);
        }
        /** A plan kept in a file, on this process's elapsed clock (null when it is not one, or ended long ago). */
        public static Plan of(JSONObject o, long now, long wall) {
            if (o == null) return null;
            String kind = o.optString("kind");
            if (!"end".equals(kind) && !"sleep".equals(kind)) return null;
            long made = now - (wall - o.optLong("made", wall)), until = o.optLong("until", 0) > 0 ? now + (o.optLong("until") - wall) : 0;
            if (now - made > LONGEST_MS || ("sleep".equals(kind) && until <= 0)) return null;
            return new Plan(kind, Math.max(0, o.optInt("songs")), o.optString("lastKey"), Math.max(0, o.optInt("changes")), until, made,
                o.optInt("fadeFrom", -1), o.optInt("fadeSet", -1));
        }
    }
    public static Plan songs(YtMusic.Session s, int more, long now) { return new Plan("end", Math.max(0, more), YtMusic.trackKey(s), 0, 0, now, -1, -1); }
    public static Plan sleep(int minutes, long now) { return new Plan("sleep", 0, "", 0, now + Math.max(1, minutes) * 60_000L, now, -1, -1); }
    /**
     * What a plan does now. act: "" nothing, "pause", "pause_start" (a pause at the next song's start, put back to 0:00); volume:
     * the media volume to set now (-1 none); restore: the volume to put back once paused (-1 none); next: the plan after it (null:
     * ended); why: how it ended (for 폰 기록).
     */
    public record Step(Plan next, String act, int volume, int restore, String why) {
        static Step keep(Plan p) { return new Step(p, "", -1, -1, ""); }
    }
    /** The plan's step for what the session says now (now: the elapsed clock), with the media volume as it is (vol). */
    public static Step step(Plan p, YtMusic.Session s, long now, int vol) {
        if (p == null) return new Step(null, "", -1, -1, "없음");
        if (now - p.made() > LONGEST_MS) return new Step(null, "", -1, -1, "12시간이 지나 거둠");
        if ("end".equals(p.kind())) {
            if (s == null || !s.present()) return Step.keep(p);
            String key = YtMusic.trackKey(s);
            if (!key.isEmpty() && !key.equals(p.lastKey())) {
                int changes = p.changes() + 1;
                if (changes > p.songs()) return new Step(null, "pause_start", -1, -1, "다음 곡으로 넘어가 멈춤");
                return Step.keep(new Plan(p.kind(), p.songs(), key, changes, p.until(), p.made(), p.fadeFrom(), p.fadeSet()));
            }
            long dur = s.durationMs(), pos = YtMusic.position(s, now);
            if (p.changes() == p.songs() && s.playing() && dur > 0 && pos >= 0 && pos >= dur - END_MS) return new Step(null, "pause", -1, -1, "곡이 끝나 멈춤");
            return Step.keep(p);
        }
        boolean playing = s != null && s.playing();
        boolean untouched = p.fadeFrom() >= 0 && p.fadeSet() >= 0 && vol == p.fadeSet();
        if (now >= p.until()) return new Step(null, playing ? "pause" : "", -1, untouched ? p.fadeFrom() : -1, "시간이 되어 멈춤");
        long length = fade(p), start = p.until() - length;
        if (now < start || p.fadeFrom() == -2) return Step.keep(p);
        int from = p.fadeFrom();
        if (from == -1) {
            if (!playing) return Step.keep(p);
            if (vol <= 1) return Step.keep(new Plan(p.kind(), p.songs(), p.lastKey(), p.changes(), p.until(), p.made(), -2, -1));
            from = vol;
        } else {
            if (!playing) return new Step(null, "", -1, untouched ? from : -1, "사용자가 멈춤");
            if (p.fadeSet() >= 0 && vol != p.fadeSet()) return Step.keep(new Plan(p.kind(), p.songs(), p.lastKey(), p.changes(), p.until(), p.made(), -2, -1));
        }
        int target = (int) Math.max(1, Math.min(from, Math.round(from * (double) (p.until() - now) / length)));
        Plan next = new Plan(p.kind(), p.songs(), p.lastKey(), p.changes(), p.until(), p.made(), from, target);
        return new Step(next, "", target == vol ? -1 : target, -1, "");
    }
    /** The fade's length: the last half minute, or half of a shorter plan. */
    static long fade(Plan p) { return Math.min(FADE_MS, Math.max(1, (p.until() - p.made()) / 2)); }
    /**
     * How long until the plan looks again: a tenth of a second near the end of the last song, half a second while it fades,
     * else until that comes (20 s at most). A new song, a pause or a seek is looked at at once (YtMusicLink tells of each word).
     */
    public static long tick(Plan p, YtMusic.Session s, long now) {
        if (p == null) return 20_000;
        if ("sleep".equals(p.kind())) { long wait = p.until() - fade(p) - now; return wait > 500 ? Math.min(wait, 20_000) : 500; }
        if (s != null && s.playing() && p.changes() == p.songs() && s.durationMs() > 0) {
            long pos = YtMusic.position(s, now);
            if (pos >= 0) { long left = s.durationMs() - pos; return left < 4000 ? 100 : Math.min(Math.max(500, left - 4000), 20_000); }
        }
        return 20_000;
    }
    /** The plan in words: "23:40에 서서히 멈춰요 (12분 남음)", "이 곡이 끝나면 멈춰요", "2곡 더 듣고 멈춰요 (남은 1곡)". */
    public static String describe(Plan p, long now, long wall, ZoneId zone) {
        if (p == null) return "";
        if ("sleep".equals(p.kind())) {
            long left = Math.max(0, p.until() - now);
            String at = DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(wall + left).atZone(zone));
            long minutes = (left + 59_999) / 60_000;
            return at + "에 서서히 멈춰요 (" + (left <= 55_000 ? "1분 안 남음" : minutes + "분 남음") + ")";
        }
        if (p.songs() == 0) return "이 곡이 끝나면 멈춰요";
        int left = p.songs() - p.changes();
        return p.songs() + "곡 더 듣고 멈춰요" + (left == p.songs() ? "" : " (남은 " + left + "곡)");
    }
}
