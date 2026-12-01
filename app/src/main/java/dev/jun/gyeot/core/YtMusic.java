package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The LP page playing 준's own YouTube Music (준: "우측페이지 lp 카세트를 유튜브 뮤직과 연동시켜줘", "나의 구독중인 유튜브 뮤직을"):
 * his subscription plays in his YouTube Music app, and the page's turntable and radio-cassette show and drive it through the
 * app's media session (YtMusicLink reads it with 알림 접근, as MediaNow does). What the session says becomes the page's state
 * here: the track and its place (moved on between the session's words by its speed while it plays), whether it really plays,
 * what the keys can do, its queue when it shares one; and why it cannot show anything (no app, no 알림 접근, nothing playing)
 * with the one tap that fixes it. Pure Java (tools/YtMusicRegression checks it); the Android side is YtMusicLink, the page
 * vinyl.js and tape.js.
 */
public final class YtMusic {
    private YtMusic() {}
    public static final String PACKAGE = PlayRequest.YOUTUBE_MUSIC;
    /** The page's two sources: its own records and 내 음악, or YouTube Music. */
    public static final String PAGE = "page", YTM = "ytm";
    /** The choice as the page keeps it: YouTube Music only when it says so exactly, else the page's own music. */
    public static String source(String said) { return YTM.equals(said == null ? "" : said.strip()) ? YTM : PAGE; }

    /** android.media.session.PlaybackState's ACTION_* bits (tests/ui/LpYtMusicTests checks them against Android's). */
    public static final long STOP = 1, PAUSE = 2, PLAY = 4, PREVIOUS = 16, NEXT = 32, SEEK = 256, PLAY_PAUSE = 512,
        FROM_MEDIA_ID = 1024, FROM_SEARCH = 2048, QUEUE_ITEM = 4096, FROM_URI = 8192;

    /** A queue item as the session shares it: its id (for skipToQueueItem), title, artist. */
    public record Item(long id, String title, String artist) {
        public Item { title = clean(title); artist = clean(artist); }
    }
    /**
     * What YouTube Music's session says now. installed: the app is on the phone; access: 알림 접근 lets its session be read;
     * present: it has a session. state: PlaybackState's STATE_*; positionMs and updatedAt (SystemClock.elapsedRealtime of
     * that position) and speed as PlaybackState says; actions its ACTION_* bits; durationMs -1 when unknown; artKey: the
     * picture's key ("" none); activeQueueId -1 (UNKNOWN_ID) when none; queue null when it shares none.
     */
    public record Session(boolean installed, boolean access, boolean present, int state, long positionMs, long updatedAt, float speed,
                          long actions, long durationMs, String title, String artist, String album, String mediaId, String artKey,
                          long activeQueueId, List<Item> queue, String queueTitle) {
        public static final Session NONE = new Session(true, true, false, 0, -1, 0, 1f, 0, -1, "", "", "", "", "", -1, null, "");
        public Session {
            title = clean(title); artist = clean(artist); album = clean(album); queueTitle = clean(queueTitle);
            mediaId = mediaId == null ? "" : mediaId; artKey = artKey == null ? "" : artKey;
            queue = queue == null ? null : List.copyOf(queue);
        }
        public String word() { return present ? NowPlaying.state(state) : NowPlaying.NONE; }
        /** Really playing (or about to: buffering, skipping): what spins the record and the reels. */
        public boolean playing() { return present && (NowPlaying.PLAYING.equals(word()) || NowPlaying.BUFFERING.equals(word())); }
        public boolean can(long action) { return (actions & action) != 0; }
    }

    /** The queue as the page lists it, and where the playing item is in it (-1: not in it, or no queue). */
    public record Queue(List<Item> items, int at) {
        public boolean shared() { return at >= 0; }
    }
    /** The session's queue, with the active item's place: shared only when the playing item is in it. */
    public static Queue queue(List<Item> items, long activeId) {
        if (items == null || items.isEmpty()) return new Queue(List.of(), -1);
        int at = -1;
        if (activeId != -1) for (int i = 0; i < items.size(); i++) if (items.get(i).id() == activeId) { at = i; break; }
        return new Queue(items, at);
    }

    /** Where the track is now, in ms: the session's last word moved on by its speed while it plays, never past its end (-1 unknown). */
    public static long position(Session s, long now) {
        if (s == null || !s.present()) return -1;
        // (between a skip and the new track's first word the session says buffering: the place is where it said, not moving)
        String w = NowPlaying.PLAYING.equals(s.word()) ? NowPlaying.PLAYING : NowPlaying.PAUSED;
        return NowPlaying.position(s.positionMs(), s.updatedAt(), s.speed(), now, w, s.durationMs());
    }

    /** A track's key for the page (it knows a new track by it): the session's media id, else its title and artist. */
    public static String trackKey(Session s) {
        if (s == null || !s.present() || (s.title().isEmpty() && s.mediaId().isEmpty())) return "";
        String base = s.mediaId().isEmpty() ? s.title() + "\n" + s.artist() : s.mediaId();
        return "t" + Long.toHexString(fnv(base));
    }

    /**
     * The one line the page shows when it cannot show YouTube Music, and the fix a tap opens: no app (the Play Store), no 알림
     * 접근 (its settings: Android shows another app's session only to the notification listener the user allowed), nothing
     * there (the menu of what to play). "" when it plays or is paused with a track.
     */
    public record Need(String line, String fix) {}
    public static Need need(Session s) {
        if (s == null || !s.installed()) return new Need("유튜브 뮤직 앱이 이 폰에 없어요", "store");
        if (!s.access()) return new Need("유튜브 뮤직을 이 판에 보이려면 알림 접근을 허용해 주세요", "notices");
        if (!s.present() || (s.title().isEmpty() && !s.playing())) return new Need("유튜브 뮤직이 쉬고 있어요 · 틀 것을 고르세요", "menu");
        return new Need("", "");
    }

    /**
     * The page's state (PieceExtras /__gyeot/ytm/state): the app, the access, the track and its place in seconds, whether it
     * plays, what the keys can do, the queue (all of it: the page draws 40 rows at a time), what to show when it cannot.
     */
    public static JSONObject page(Session s, long now) {
        if (s == null) s = Session.NONE;
        Need n = need(s);
        long pos = position(s, now), dur = s.present() ? s.durationMs() : -1;
        Queue q = queue(s.queue(), s.activeQueueId());
        JSONArray items = new JSONArray();
        for (Item it : q.items()) items.put(obj("id", it.id(), "title", it.title(), "artist", it.artist()));
        JSONObject can = obj("play", s.can(PLAY) || s.can(PLAY_PAUSE), "pause", s.can(PAUSE) || s.can(PLAY_PAUSE), "stop", s.can(STOP),
            "next", s.can(NEXT), "prev", s.can(PREVIOUS), "seek", s.can(SEEK), "queue", s.can(QUEUE_ITEM) && q.shared(),
            "search", s.can(FROM_SEARCH), "uri", s.can(FROM_URI));
        return obj("app", s.installed(), "access", s.access(), "session", s.present(), "state", s.word(), "playing", s.playing(),
            "id", trackKey(s), "title", s.title(), "artist", s.artist(), "album", s.album(), "art", s.artKey(),
            "dur", dur > 0 ? dur / 1000.0 : -1, "pos", pos >= 0 ? pos / 1000.0 : -1,
            "rate", NowPlaying.PLAYING.equals(s.word()) ? (double) s.speed() : 0.0, "can", can,
            "queue", items, "at", q.at(), "shared", q.shared(), "qtitle", s.queueTitle(), "line", n.line(), "fix", n.fix());
    }

    /** The commands the page sends (its keys, its list, its arm): anything else is nothing. */
    public static String command(String c) {
        String k = c == null ? "" : c.strip().toLowerCase(Locale.ROOT);
        return switch (k) {
            case "play", "pause", "toggle", "stop", "next", "previous", "seek", "queue" -> k;
            case "prev" -> "previous";
            default -> "";
        };
    }
    /** A seek's place in ms from the page's word, or -1 (not a number, below zero). */
    public static long millis(String said) {
        try { long v = Long.parseLong(said == null ? "" : said.strip()); return v >= 0 ? v : -1; } catch (NumberFormatException no) { return -1; }
    }
    /** toggle as the session is now: pause while it plays, else play. */
    public static String resolve(String command, Session s) {
        if (!"toggle".equals(command)) return command;
        return s != null && s.playing() ? "pause" : "play";
    }
    /**
     * ■: a pause, even where the session could stop. A tape's ■ keeps its place; YouTube Music's stop ends its session (it leaves
     * the active sessions, its notification goes), and ▶ then had nothing to resume and opened 틀기 ⌄ instead, the song and the
     * queue he was on lost.
     */
    public static String stopAs(Session s) { return "pause"; }
    /**
     * Whether a key with no session to take it goes to the app as a media button: only play (or toggle) to an app that is there
     * and whose sessions are read (so "no session" is known, not guessed), which resumes what it had (its session swiped away,
     * the app closed in the background, ■ in its own app); the page offers what to play only when nothing comes of it.
     */
    public static boolean resumes(Session s, String command) {
        return s != null && s.installed() && s.access() && !s.present() && ("play".equals(command) || "toggle".equals(command));
    }
    /**
     * Whether a start sent through the session took (it may quietly ignore one): another track than before, or playing where it
     * was not.
     */
    public static boolean started(Session s, String before, boolean wasPlaying) {
        if (s == null || !s.present()) return false;
        String k = trackKey(s);
        return (!k.isEmpty() && !k.equals(before == null ? "" : before)) || (!wasPlaying && s.playing());
    }

    /** The page's VOLUME knob (0 … 1) as the phone's media volume step, and back. */
    public static int volumeIndex(double v, int max) {
        if (max <= 0 || Double.isNaN(v)) return 0;
        return (int) Math.round(Math.max(0, Math.min(1, v)) * max);
    }
    public static double volumeOf(int index, int max) { return max <= 0 ? 0 : Math.max(0, Math.min(1, index / (double) max)); }

    /**
     * The VU meters from Android's Visualizer on the output mix (its peak/RMS in millibels): dBFS, -96 for silence. A
     * Visualizer that only ever reads silence while YouTube Music plays (a phone or a track that keeps its sound from
     * capture) is no level: the page then shows only that it plays, and says so.
     */
    public static double levelDb(int millibels) { return millibels <= -9600 ? -96 : millibels / 100.0; }
    public static boolean silentWhilePlaying(List<Double> dbs, int enough) {
        if (dbs == null || dbs.size() < enough) return false;
        for (double d : dbs) if (d > -90) return false;
        return true;
    }

    /**
     * Ways to start 준's music in his app when nothing plays yet (YouTube Music's own addresses, opened by his app with his
     * account; nothing read from YouTube here): 좋아요 표시한 음악 and 내 슈퍼믹스 play, 보관함 opens his playlists.
     */
    public record Start(String key, String title, String sub, String uri, boolean plays) {}
    public static final List<Start> STARTS = List.of(
        new Start("liked", "좋아요 표시한 음악", "유튜브 뮤직에서 좋아요를 누른 곡", "https://music.youtube.com/watch?list=LM", true),
        new Start("supermix", "내 슈퍼믹스", "유튜브 뮤직이 고른 내 믹스", "https://music.youtube.com/watch?list=RTM", true),
        new Start("library", "보관함의 재생목록", "유튜브 뮤직 앱에서 열어요", "https://music.youtube.com/library/playlists", false));
    public static Start start(String key) { for (Start s : STARTS) if (s.key().equals(key)) return s; return null; }

    /** A browsed item (YouTube Music's browse tree, when it answers this app): its id, title, subtitle, browsable or playable. */
    public record Node(String id, String title, String sub, boolean browsable, boolean playable) {
        public Node { id = id == null ? "" : id; title = clean(title); sub = clean(sub); }
    }
    /**
     * The menu the page shows: the browse tree's items when YouTube Music answered (browse "ok"), its state otherwise
     * ("trying" while it is asked, "refused" when it would not answer this app, "none" when it has no browse service), and
     * always the ways that work without it.
     */
    public static JSONObject menu(String browse, String why, List<Node> nodes) {
        JSONArray links = new JSONArray();
        for (Start s : STARTS) links.put(obj("key", s.key(), "title", s.title(), "sub", s.sub(), "plays", s.plays()));
        JSONArray items = new JSONArray();
        if (nodes != null) for (Node n : nodes) {
            if (n.id().isEmpty() || n.id().length() > 512 || n.title().isEmpty() || !(n.browsable() || n.playable())) continue;
            items.put(obj("id", n.id(), "title", n.title(), "sub", n.sub(), "kind", n.playable() ? "play" : "browse"));
        }
        String b = browse == null || browse.isEmpty() ? "none" : browse;
        return obj("browse", b, "why", why == null ? "" : why, "items", items, "links", links);
    }

    private static long fnv(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001b3L; }
        return h & 0x7fffffffffffffffL;
    }
    static String clean(String s) {
        String t = s == null ? "" : s.replaceAll("\\p{Cntrl}", " ").strip();
        return t.length() > 200 ? t.substring(0, 200) : t;
    }
    /** For the page's checks: the queue mapped back (ids in order). */
    public static List<Long> ids(Queue q) { List<Long> out = new ArrayList<>(); for (Item i : q.items()) out.add(i.id()); return out; }
}
