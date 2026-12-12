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

    /** A queue item as the session shares it: its id (for skipToQueueItem), title, artist, and its media id ("" none: playFromMediaId). */
    public record Item(long id, String title, String artist, String mediaId) {
        public Item { title = clean(title); artist = clean(artist); mediaId = mediaId == null || mediaId.length() > 512 ? "" : mediaId; }
        public Item(long id, String title, String artist) { this(id, title, artist, ""); }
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

    /**
     * A row of the queue tapped (준: "리스트 눌러도 재생이 안돼": the page sent skipToQueueItem only, and YouTube Music took it
     * without a word while the same song played on). The ways to get there, tried in order until the session plays that item:
     * skipToQueueItem (where it says it takes one), then skipping one song at a time towards it (next or previous, each step
     * seen on the session before the next), then playFromMediaId with the item's own media id, then playFromSearch with its
     * title and artist. from/to: the playing item's place and the row's (from -1: the playing item is not in the queue).
     * null when there is nothing to play (no session, an id not in its queue).
     */
    public record Pick(Item target, int from, int to, List<String> ways) {
        public int steps() { return from < 0 ? 0 : Math.abs(to - from); }
        public String skip() { return to > from ? "next" : "previous"; }
    }
    public static Pick pick(Session s, long id) {
        if (s == null || !s.present() || s.queue() == null) return null;
        int to = -1;
        for (int i = 0; i < s.queue().size(); i++) if (s.queue().get(i).id() == id) { to = i; break; }
        if (to < 0) return null;
        Item t = s.queue().get(to);
        int from = queue(s.queue(), s.activeQueueId()).at();
        List<String> ways = new ArrayList<>();
        if (s.can(QUEUE_ITEM)) ways.add("queue");
        if (from >= 0 && from != to && s.can(to > from ? NEXT : PREVIOUS)) ways.add("skip");
        if (!t.mediaId().isEmpty() && s.can(FROM_MEDIA_ID)) ways.add("media");
        if (!t.title().isEmpty() && s.can(FROM_SEARCH)) ways.add("search");
        return new Pick(t, from, to, List.copyOf(ways));
    }
    /**
     * Whether the session plays the picked item now: its active item is that one (by the queue's id), or, where the active id
     * says nothing of it (a session that renumbers its queue, a start by media id or by search), its title and artist.
     */
    public static boolean landed(Session s, Item target) {
        if (s == null || !s.present() || target == null) return false;
        if (s.activeQueueId() != -1 && s.activeQueueId() == target.id() && same(s.title(), target.title())) return true;
        if (target.title().isEmpty() || !same(s.title(), target.title())) return false;
        return target.artist().isEmpty() || s.artist().isEmpty() || same(s.artist(), target.artist());
    }
    /**
     * Whether the session has reached the item by its queue: its active id is the item's, and its queue's item of that id is the
     * same song (not a renumbered queue). Its playback state says so before its metadata does: a way that reached the row is
     * waited out (not taken for a miss: the next way would restart the song or search a different version), and counts as
     * landed when the words still lag at the end of its wait.
     */
    public static boolean reached(Session s, Item target) {
        if (s == null || !s.present() || target == null || s.activeQueueId() == -1 || s.activeQueueId() != target.id() || s.queue() == null) return false;
        for (Item i : s.queue()) if (i.id() == target.id()) return same(i.title(), target.title());
        return false;
    }
    /** The words a search for the item plays: its title and artist. */
    public static String searchWords(Item t) { return t == null ? "" : (t.title() + " " + t.artist()).strip(); }
    /** The playing item's place in the queue now (-1 unknown): where a skip step landed. */
    public static int at(Session s) { return s == null || !s.present() ? -1 : queue(s.queue(), s.activeQueueId()).at(); }

    /*
     * The walk a song at a time (12/6 04:30 녹화: ‘ㅈㅣㅂ’, four rows down, stopped one short at ‘올라!’ with "넘어가지 않았어요"):
     * YouTube Music's queue is a window that starts at the playing song, so after each skip the queue began at the new song and
     * every place in it had moved up one. The walk compared the playing song's place with its place in the first queue, took
     * the second step's landing (place 0, from place 1) for a step the wrong way and gave up. A step is now seen by the song
     * changing, and how far the row still is by where it stands in the queue as it is now.
     */
    /** ahead's answer when the queue does not say (none shared, the playing item or the row not in it). */
    public static final int UNKNOWN = Integer.MIN_VALUE;
    /** The playing song, as a skip changes it: its title (the queue id when it has none; "" no session). */
    public static String playingKey(Session s) {
        if (s == null || !s.present()) return "";
        String t = norm(s.title());
        return !t.isEmpty() ? t : s.activeQueueId() == -1 ? "" : "#" + s.activeQueueId();
    }
    /**
     * How many skips the row still is from the playing item in the session's queue now (positive: next, negative: previous,
     * 0: it plays), or UNKNOWN. The row is looked for by its id where that row is still the same song, else by its title and
     * artist (a queue that numbers its rows afresh), the one nearest to expect (the skips the walk still expects).
     */
    public static int ahead(Session s, Item target, int expect) {
        if (s == null || !s.present() || target == null || s.queue() == null) return UNKNOWN;
        List<Item> q = s.queue();
        int at = queue(q, s.activeQueueId()).at();
        if (at < 0) return UNKNOWN;
        for (int i = 0; i < q.size(); i++) if (q.get(i).id() == target.id() && same(q.get(i).title(), target.title())) return i - at;
        int best = UNKNOWN;
        for (int i = 0; i < q.size(); i++) {
            Item it = q.get(i);
            if (!same(it.title(), target.title())) continue;
            if (!target.artist().isEmpty() && !it.artist().isEmpty() && !same(it.artist(), target.artist())) continue;
            int d = i - at;
            if (best == UNKNOWN || Math.abs(d - expect) < Math.abs(best - expect)) best = d;
        }
        return best;
    }
    /** What the walk does after it looked at the session: wait for its next word, skip once more, or give this way up. */
    public enum Walk { WAIT, STEP, GIVE_UP }
    /**
     * The walk's next move. moved: the playing song changed since the last skip was sent. left: ahead() now. forward: the row is
     * after the playing song. taken: skips sent; planned: the skips the first queue showed. timeUp: the skip's wait is over.
     * A step that moved the song on is followed by the next while the row still lies ahead the same way (a few more than
     * planned at most, where the queue says so); with the queue silent for the moment (YouTube Music shares none while it
     * skips) its word is waited for, and at the end of the wait the planned count decides.
     */
    public static Walk walk(boolean moved, int left, boolean forward, int taken, int planned, boolean timeUp) {
        if (!moved) return timeUp ? Walk.GIVE_UP : Walk.WAIT;
        if (left == UNKNOWN) return !timeUp ? Walk.WAIT : taken < planned ? Walk.STEP : Walk.GIVE_UP;
        if (left == 0) return timeUp ? Walk.GIVE_UP : Walk.WAIT;
        return (left > 0) == forward && taken < planned + 2 ? Walk.STEP : Walk.GIVE_UP;
    }
    /** What the page is told when no way played the row (one line, said once). */
    public static String pickFailed(Item t) { return "유튜브 뮤직이 '" + (t == null ? "그 곡" : clip(t.title(), 24)) + "'(으)로 넘어가지 않았어요"; }
    private static boolean same(String a, String b) { return norm(a).equals(norm(b)) && !norm(a).isEmpty(); }
    /**
     * A title as compared: no case, no spaces, compatibility forms folded (NFKC: 한로로's ‘ㅈㅣㅂ’ is written in the compatibility
     * jamo, which one side may give in another form).
     */
    private static String norm(String s) {
        // (the spaces out first: jamo spaced apart only join up once nothing stands between them)
        return s == null ? "" : java.text.Normalizer.normalize(s.replaceAll("\\s+", ""), java.text.Normalizer.Form.NFKC).replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
    private static String clip(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "…" : s; }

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
    /**
     * The same, or the song that already played begun again (a start of the song playing keeps its key: it is seen from its
     * place, back near its start). beforePos: where it was (ms; -1 not known).
     */
    public static boolean started(Session s, String before, boolean wasPlaying, long beforePos, long now) {
        if (started(s, before, wasPlaying)) return true;
        String k = s == null ? "" : trackKey(s);
        return !k.isEmpty() && k.equals(before) && fromStart(s, beforePos, now);
    }
    /**
     * The track back near its start from where it was: read after a wait, so it may have played on a few seconds from its start
     * meanwhile (10 s at most, and well before where it was), never a track that only played on.
     */
    public static boolean fromStart(Session s, long beforePos, long now) {
        long p = position(s, now);
        return s != null && s.present() && beforePos > 4000 && p >= 0 && p < Math.min(beforePos - 2000, 10_000);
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

    /**
     * A song found by name (찾기: YouTube's own search, as 마이튜브 reads it, no login), played in his YouTube Music by its address:
     * the video's id (11 letters of YouTube's), never anything else of the page's.
     */
    public static String videoUri(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{11}") ? "https://music.youtube.com/watch?v=" + id : "";
    }
    /** The 찾기 tab's rows: each found song's key (v:<id>), title and channel; only ones with a real id. */
    public static JSONObject found(List<String[]> songs, String why) {
        JSONArray items = new JSONArray();
        if (songs != null) for (String[] v : songs) {
            if (v == null || v.length < 2 || videoUri(v[0]).isEmpty() || clean(v[1]).isEmpty()) continue;
            items.put(obj("key", "v:" + v[0], "title", clean(v[1]), "sub", v.length > 2 ? clean(v[2]) : ""));
        }
        return obj("items", items, "why", why == null ? "" : why);
    }
    /**
     * The 보관함 tab's line when YouTube Music shows this app nothing of his library (its browse tree is Android Auto's): what is
     * missing, plainly; the rows that work without it stay (좋아요 표시한 음악, 내 슈퍼믹스, 보관함 in his app).
     */
    public static String libraryLine(String browse, String why) {
        if ("ok".equals(browse) || "trying".equals(browse)) return "";
        String w = why == null || why.isBlank() ? "유튜브 뮤직이 보관함을 이 앱에 보여 주지 않아요" : why;
        return w + " · 재생목록·앨범은 '보관함의 재생목록'을 눌러 앱에서 골라요";
    }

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
        return obj("browse", b, "why", why == null ? "" : why, "items", items, "links", links, "line", libraryLine(b, why));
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
