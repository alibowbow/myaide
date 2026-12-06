package dev.jun.gyeot.core;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 찾기 by an artist's name (준: "한로로 노래 가져오기 이런게 가능하게 해줘 지금은 한로로를 찾기로 찾아서 노래 재생하면 다른게
 * 유튜브뮤직 알고리즘으로 같이 들어가버려"): one song played by its address is followed by YouTube Music's own radio. When the
 * words name an artist, YouTube Music's web player is asked (its search, artists only; no login, nothing of his but the words)
 * for that artist's page, and the page's 노래 shelf links the playlist of the artist's songs ("모두 보기"). Played as that list
 * (watch?list=, or a song of it with watch?v=…&list=), his YouTube Music's queue is the artist's songs. The requests' bodies and
 * the reading of the answers are here (pure); YtMusicLink sends them. The answers are read by their renderers' names wherever
 * they sit, so a shelf moved inside the page is still found.
 */
public final class YtMusicArtist {
    private YtMusicArtist() {}

    public static final String API = "https://music.youtube.com/youtubei/v1/";
    /** YouTube Music's search filtered to artists (its web player's own parameter for the 아티스트 chip). */
    static final String ARTISTS = "EgWKAQIgAWoMEA4QChADEAQQCRAF";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}"), LIST = Pattern.compile("[A-Za-z0-9_-]{2,80}"), CHANNEL = Pattern.compile("UC[A-Za-z0-9_-]{22}");

    /** The web player's version: its page's when read (1.20261201.01.00), else today's as it writes it. */
    public static String clientVersion(String page, long nowMs) {
        Matcher m = page == null ? null : Pattern.compile("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"(1\\.\\d{8}\\.\\d{2}\\.\\d{2})\"").matcher(page);
        if (m != null && m.find()) return m.group(1);
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        day.setTimeZone(TimeZone.getTimeZone("UTC"));
        return "1." + day.format(new Date(nowMs)) + ".01.00";
    }
    /** The visitor id its page gives a browser without an account (sent back as X-Goog-Visitor-Id), or "". */
    public static String visitor(String page) {
        Matcher m = page == null ? null : Pattern.compile("\"VISITOR_DATA\"\\s*:\\s*\"([A-Za-z0-9%_=-]{8,200})\"").matcher(page);
        return m != null && m.find() ? m.group(1) : "";
    }
    private static JSONObject context(String version) {
        return obj("client", obj("clientName", "WEB_REMIX", "clientVersion", version, "hl", "ko", "gl", "KR"), "user", new JSONObject());
    }
    /** The search for artists by the words. */
    public static byte[] searchBody(String words, String version) {
        return obj("context", context(version), "query", words == null ? "" : words.strip(), "params", ARTISTS).toString().getBytes(StandardCharsets.UTF_8);
    }
    /** A page: the artist's (UC…) or a playlist's (VL…). */
    public static byte[] browseBody(String id, String version) {
        return obj("context", context(version), "browseId", id).toString().getBytes(StandardCharsets.UTF_8);
    }

    /** An artist: YouTube Music's id for the page (UC…) and the name it shows. */
    public record Artist(String id, String name) {}
    /** The first artist the search found whose name is the words' (named): none when the words name a song or no one. */
    public static Artist artist(JSONObject answer, String words) {
        for (JSONObject item : all(answer, "musicResponsiveListItemRenderer")) {
            String id = str(at(item, "navigationEndpoint", "browseEndpoint"), "browseId");
            String type = str(at(item, "navigationEndpoint", "browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig"), "pageType");
            if (!CHANNEL.matcher(id).matches() || !(type.isEmpty() || type.contains("ARTIST"))) continue;
            String name = column(item, 0);
            if (named(words, name)) return new Artist(id, name);
        }
        return null;
    }
    /**
     * Whether the words are this artist's name, or the name and a song or "노래" (한로로, 한로로 노래, 한로로 입춘, HANRORO), spelled
     * either way (한로로 for HANRORO: how it sounds, SpokenModels). A part of a longer name is no match (로로 for 한로로).
     */
    public static boolean named(String words, String name) {
        String w = letters(words), n = letters(name);
        if (n.length() < 2 || w.length() < 1) return false;
        // the name as whole words of them (한로로 노래, 노래 한로로, 한로로의 노래, 잔나비 (JANNABI) as 잔나비 …; never 로로 inside
        // 한로로, nor 아이 for 아이유)
        String[] tokens = (words == null ? "" : words).strip().split("\\s+");
        for (int i = 0; i < tokens.length; i++) {
            StringBuilder run = new StringBuilder();
            for (int j = i; j < tokens.length && run.length() < n.length(); j++) {
                run.append(letters(tokens[j]));
                String r = run.toString();
                if (r.equals(n) || r.startsWith(n) && r.substring(n.length()).matches(OWN)) return true;
            }
        }
        // the name in other letters: 아이유 (IU), 한로로 / HANRORO
        String latin = n.replaceAll("[^a-z]", ""), hangul = n.replaceAll("[^가-힣]", "");
        for (String word : (words == null ? "" : words).split("\\s+")) {
            String h = letters(word).replaceAll("[^가-힣]", ""), l = letters(word).replaceAll("[^a-z]", "");
            if (h.length() >= 2 && latin.length() >= 3 && SpokenModels.soundsLike(h, latin)) return true;
            if (l.length() >= 3 && hangul.length() >= 2 && SpokenModels.soundsLike(hangul, l)) return true;
            if (h.length() >= 2 && h.equals(hangul) || l.length() >= 2 && l.equals(latin)) return true;
        }
        return false;
    }
    /** What may follow the name in the same word: of, songs (한로로의, 한로로노래, 한로로꺼). */
    private static final String OWN = "(?:의|꺼|거|노래|노래들|곡|곡들|님)+";
    private static String letters(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }

    /**
     * The artist's songs: its name, the playlist of its songs (list, without VL) or, when the page links none, its shuffle
     * (shuffled: plays the artist's songs too, in no order), and the songs read so far ({video id, title, artists}); more when
     * YouTube Music has more of the list than one answer holds.
     */
    public record Songs(String artist, String list, boolean shuffled, List<String[]> songs, boolean more) {
        public Songs { artist = artist == null ? "" : YtMusic.clean(artist); list = list == null ? "" : list; songs = songs == null ? List.of() : List.copyOf(songs); }
        public Songs with(List<String[]> all, boolean more) { return new Songs(artist, list, shuffled, all, more); }
    }
    /** The artist's page: its name (the header's, else the search's), its 노래 shelf's list and songs, else its shuffle. */
    public static Songs page(JSONObject answer, Artist found) {
        String name = "";
        for (String header : new String[] {"musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer", "musicHeaderRenderer"}) {
            List<JSONObject> h = all(answer == null ? null : answer.optJSONObject("header"), header);
            if (!h.isEmpty()) { name = text(h.get(0).opt("title")); if (!name.isEmpty()) break; }
        }
        if (name.isEmpty() && found != null) name = found.name();
        String list = "";
        List<String[]> songs = new ArrayList<>();
        List<JSONObject> shelves = all(answer == null ? null : answer.opt("contents"), "musicShelfRenderer");
        if (!shelves.isEmpty()) {
            JSONObject shelf = shelves.get(0);
            for (Object end : new Object[] {at(shelf, "title"), shelf.opt("bottomEndpoint"), shelf.opt("bottomButton")})
                for (JSONObject b : all(end, "browseEndpoint")) {
                    String id = b.optString("browseId", "");
                    if (list.isEmpty() && id.startsWith("VL") && LIST.matcher(id.substring(2)).matches()) list = id.substring(2);
                }
            songs.addAll(items(shelf));
        }
        boolean shuffled = false;
        if (list.isEmpty()) {
            JSONObject header = answer == null ? null : answer.optJSONObject("header");
            for (JSONObject b : all(header, "buttonRenderer")) {
                String p = playlist(b.opt("navigationEndpoint"));
                if (p.isEmpty()) continue;
                String icon = str(b.optJSONObject("icon"), "iconType");
                if (icon.contains("MIX") || icon.contains("RADIO")) continue;   // 뮤직 스테이션: the artist and others like it
                list = p; shuffled = true; break;
            }
        }
        return new Songs(name, list, shuffled, songs, false);
    }
    /** The playlist's own page (VL…): its songs in order, and whether YouTube Music holds more of it than this answer. */
    public static List<String[]> listSongs(JSONObject answer) { return answer == null ? List.of() : items(answer); }
    public static boolean hasMore(JSONObject answer) {
        if (answer == null) return false;
        for (JSONObject shelf : all(answer, "musicPlaylistShelfRenderer"))
            if (shelf.has("continuations") || !all(shelf.opt("contents"), "continuationItemRenderer").isEmpty()) return true;
        return false;
    }
    private static String playlist(Object endpoint) {
        for (String kind : new String[] {"watchEndpoint", "watchPlaylistEndpoint"})
            for (JSONObject w : all(endpoint, kind)) { String p = w.optString("playlistId", ""); if (LIST.matcher(p).matches()) return p; }
        return "";
    }
    /** The songs listed under a shelf or a playlist page, once each, greyed-out (unplayable) ones left out. */
    private static List<String[]> items(Object under) {
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JSONObject item : all(under, "musicResponsiveListItemRenderer")) {
            if (item.optString("musicItemRendererDisplayPolicy", "").contains("GREY_OUT")) continue;
            String id = str(item.optJSONObject("playlistItemData"), "videoId");
            if (!ID.matcher(id).matches()) for (JSONObject w : all(item.opt("overlay"), "watchEndpoint")) { id = w.optString("videoId", ""); if (ID.matcher(id).matches()) break; }
            if (!ID.matcher(id).matches()) for (JSONObject w : all(item.opt("flexColumns"), "watchEndpoint")) { id = w.optString("videoId", ""); if (ID.matcher(id).matches()) break; }
            String title = column(item, 0);
            if (!ID.matcher(id).matches() || title.isEmpty() || !seen.add(id)) continue;
            out.add(new String[] {id, title, column(item, 1)});
        }
        return out;
    }

    // ── the 찾기 rows ──────────────────────────────────────────────────────────

    /** The whole list (l:<list>) and a song of it, its queue the list after it (a:<video id>.<list>). */
    public static String listKey(String list) { return "l:" + list; }
    public static String songKey(String id, String list) { return "a:" + id + "." + list; }
    /** What a key plays: the list from its start, or a song of it and the list after it; null for anything else. */
    public static YtMusic.Start start(String key) {
        if (key == null) return null;
        if (key.startsWith("l:") && LIST.matcher(key.substring(2)).matches())
            return new YtMusic.Start(key, "아티스트 노래", "", "https://music.youtube.com/watch?list=" + key.substring(2), true);
        if (key.startsWith("a:")) {
            String[] p = key.substring(2).split("\\.", -1);
            if (p.length == 2 && ID.matcher(p[0]).matches() && LIST.matcher(p[1]).matches())
                return new YtMusic.Start(key, "고른 곡", "", "https://music.youtube.com/watch?v=" + p[0] + "&list=" + p[1], true);
        }
        return null;
    }
    /**
     * 찾기's rows: the artist's songs first when the words named one (a row for all of them, "한로로 노래 전체 · 이어서", then each
     * song, played with the list after it), then YouTube's search results not among them (played one by one, as before).
     */
    public static JSONObject found(Songs artist, List<String[]> searched, String why) {
        JSONArray items = new JSONArray();
        Set<String> ids = new LinkedHashSet<>();
        String say = why == null ? "" : why;
        if (artist != null && !artist.artist().isEmpty() && LIST.matcher(artist.list()).matches()) {
            String who = artist.artist();
            int n = artist.songs().size();
            String count = n == 0 ? "" : n + "곡" + (artist.more() ? " 넘게" : "") + " · ";
            items.put(obj("key", listKey(artist.list()), "title", who + (artist.shuffled() ? " 노래 셔플" : " 노래 전체"),
                "sub", count + who + " 노래만 이어서 틀어요", "mark", "≡", "artist", true, "who", who));
            if (!artist.shuffled()) for (String[] s : artist.songs()) {
                if (!ids.add(s[0])) continue;
                items.put(obj("key", songKey(s[0], artist.list()), "title", YtMusic.clean(s[1]), "sub", YtMusic.clean(s.length > 2 && !s[2].isBlank() ? s[2] : who) + " · 이어서 " + who + " 노래", "artist", true));
            }
            say = "";
        } else if (artist != null && !artist.artist().isEmpty() && !artist.songs().isEmpty()) {
            for (String[] s : artist.songs()) {
                if (!ids.add(s[0])) continue;
                items.put(obj("key", "v:" + s[0], "title", YtMusic.clean(s[1]), "sub", YtMusic.clean(s.length > 2 ? s[2] : artist.artist())));
            }
            say = "유튜브 뮤직이 " + artist.artist() + "의 곡 목록을 주지 않아 한 곡씩 틀어요";
        }
        JSONArray rest = YtMusic.found(searched, "").optJSONArray("items");
        for (int i = 0; rest != null && i < rest.length(); i++) {
            JSONObject r = rest.optJSONObject(i);
            if (r != null && ids.add(r.optString("key").substring(2))) items.put(r);
        }
        return obj("items", items, "why", items.length() == 0 ? say : (say.startsWith("유튜브 뮤직이") ? say : ""));
    }

    // ── reading the answers by their renderers' names ─────────────────────────

    /** Every object under the given key anywhere below (document order). */
    static List<JSONObject> all(Object under, String key) {
        List<JSONObject> out = new ArrayList<>();
        walk(under, key, out, 0);
        return out;
    }
    private static void walk(Object o, String key, List<JSONObject> out, int depth) {
        if (depth > 60 || o == null) return;
        if (o instanceof JSONObject j) {
            // (Android's org.json has keys(), not keySet())
            for (java.util.Iterator<String> ks = j.keys(); ks.hasNext(); ) {
                String k = ks.next();
                Object v = j.opt(k);
                if (k.equals(key) && v instanceof JSONObject found) out.add(found);
                walk(v, key, out, depth + 1);
            }
        } else if (o instanceof JSONArray a) for (int i = 0; i < a.length(); i++) walk(a.opt(i), key, out, depth + 1);
    }
    private static JSONObject at(JSONObject o, String... path) {
        JSONObject cur = o;
        for (String p : path) { if (cur == null) return null; cur = cur.optJSONObject(p); }
        return cur;
    }
    private static String str(JSONObject o, String key) { return o == null ? "" : o.optString(key, ""); }
    /** A text as YouTube Music writes it ({runs: [{text}]} or {simpleText}). */
    private static String text(Object t) {
        if (!(t instanceof JSONObject j)) return "";
        if (j.has("simpleText")) return YtMusic.clean(j.optString("simpleText"));
        JSONArray runs = j.optJSONArray("runs");
        StringBuilder out = new StringBuilder();
        for (int i = 0; runs != null && i < runs.length(); i++) { JSONObject r = runs.optJSONObject(i); if (r != null) out.append(r.optString("text", "")); }
        return YtMusic.clean(out.toString());
    }
    /** A list item's column: 0 its title, 1 its artists (the artists' own runs, without "노래 •" and the album or length). */
    private static String column(JSONObject item, int n) {
        JSONArray cols = item.optJSONArray("flexColumns");
        JSONObject col = cols == null ? null : cols.optJSONObject(n);
        JSONObject t = col == null ? null : at(col, "musicResponsiveListItemFlexColumnRenderer", "text");
        if (t == null) return "";
        if (n == 0) { JSONArray runs = t.optJSONArray("runs"); JSONObject first = runs == null ? null : runs.optJSONObject(0); return first == null ? text(t) : YtMusic.clean(first.optString("text", "")); }
        // the runs that link an artist's page, else the whole line
        JSONArray runs = t.optJSONArray("runs");
        List<String> who = new ArrayList<>();
        for (int i = 0; runs != null && i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            String page = r == null ? "" : str(at(r, "navigationEndpoint", "browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig"), "pageType");
            if (page.contains("ARTIST")) who.add(YtMusic.clean(r.optString("text", "")));
        }
        return who.isEmpty() ? text(t) : String.join(", ", who);
    }
}
