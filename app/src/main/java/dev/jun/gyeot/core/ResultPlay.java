package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A music app's results page left on the screen by "X 틀어 줘" (준, 2026-12-03: "유튜브 뮤직 실행하고 한로로 입춘 틀어달라고 했는데
 * 재생버튼을 안 눌러"): YouTube Music took the play-from-search for a misheard "한노로 잊춘 노래" as a search, showed 입춘 as its top
 * result with its own 재생 button, and played nothing; "재생해 줘" then resumed the old song in the player bar. Which button on
 * that page the phone presses: one whose visible words (the node's text, not only its description) are wholly a play label,
 * the topmost, never in the player bar and tabs at the bottom (an icon there is described "재생" with no words). Plain Java
 * (tools/PlayMediaRegression).
 */
public final class ResultPlay {
    private ResultPlay() {}

    /** The words of a results page's play button: Korean and English (YouTube Music, Melon, …). */
    public static final List<String> LABELS = List.of("재생", "재생하기", "Play");
    /** Below this share of the window's height: the player bar and the tabs, never the result's button. */
    public static final double BOTTOM = 0.86;
    /** How long "재생해 줘" after a play that was not confirmed means that page's button: two minutes. */
    public static final long LEFT_MS = 120_000;

    /**
     * One node seen: its visible words, its description, where its top is, whether a click reaches it (itself or above), the
     * clickable it reaches (group: the same number for the texts of one result row, -1 unknown), and whether it is a text field
     * (the search box holds the query itself).
     */
    public record Seen(String text, String description, int top, boolean reachable, int group, boolean editable) {
        public Seen(String text, String description, int top, boolean reachable) { this(text, description, top, reachable, -1, false); }
    }
    /** What a press did: the row's words when a result row was pressed ("" for the play button), why not ("" when pressed). */
    public record Press(String row, String why) {
        public static Press failed(String why) { return new Press("", why == null || why.isEmpty() ? "누르지 못했어요" : why); }
        public boolean pressed() { return why.isEmpty(); }
    }

    /** The index of the button to press among the nodes seen in the player's window (height: the window's), -1 for none. */
    public static int pick(List<Seen> seen, int height) {
        int best = -1;
        for (int i = 0; i < seen.size(); i++) {
            Seen s = seen.get(i);
            if (s == null || !s.reachable() || PressLabels.whole(s.text(), LABELS) < 0) continue;
            if (height > 0 && s.top() > height * BOTTOM) continue;
            if (best < 0 || s.top() < seen.get(best).top()) best = i;
        }
        return best;
    }
    /**
     * The result row to press for the song asked (query), -1 for none (2026-12-05 01:35: YouTube Music showed 입춘 on top for "아니,
     * 한노로 사랑하게 될 거야", the top 재생 played 입춘; then with 입춘 playing its card said 일시중지 and nothing was pressed, while
     * the row "사랑하게 될 거야 · 노래 • 한로로" was right there). A row whose title the query holds (most of it), or that holds the
     * query: never the search box, the player bar, a chip, a row that is an artist, album or playlist (its own line says so),
     * nor what already plays. A song row first, then the closest title, then the topmost.
     */
    public static int row(List<Seen> seen, int height, String query, String playingTitle, String playingArtist) {
        String q = wanted(query, "");
        if (q.length() < 2 || seen == null) return -1;
        String playing = key(playingTitle), artist = key(playingArtist);
        int best = -1; double bestScore = -1;
        for (int i = 0; i < seen.size(); i++) {
            Seen s = seen.get(i);
            if (s == null || !s.reachable() || s.editable() || s.text() == null) continue;
            if (height > 0 && (s.top() < 0 || s.top() > height * BOTTOM)) continue;
            String k = key(s.text());
            if (k.length() < 2 || GENERIC.contains(k) || k.equals(playing) || k.equals(artist) || KIND.matcher(s.text().strip()).find()) continue;
            // Most of one in the other: "사랑하게 될 거야" in "한노로 사랑하게 될 거야" is; "한로로" in a long video title is not.
            if (!q.contains(k) && !k.contains(q) || Math.min(k.length(), q.length()) < Math.max(k.length(), q.length()) * 0.4) continue;
            List<String> line = group(seen, i);
            boolean other = false, song = false;
            for (String t : line) { if (NOT_SONG.matcher(t.strip()).find()) other = true; if (SONG.matcher(t.strip()).find()) song = true; }
            if (other) continue;
            double score = (double) Math.min(k.length(), q.length()) / Math.max(k.length(), q.length()) + (song ? 0.5 : 0) + (k.equals(q) ? 1 : 0);
            if (score > bestScore + 1e-9 || Math.abs(score - bestScore) <= 1e-9 && s.top() < seen.get(best).top()) { best = i; bestScore = score; }
        }
        return best;
    }
    /** The row asked for when one fits, else the topmost play button (pick). */
    public static int choose(List<Seen> seen, int height, String query, String playingTitle, String playingArtist) {
        int r = row(seen, height, query, playingTitle, playingArtist);
        return r >= 0 ? r : pick(seen, height);
    }
    /**
     * Whether what plays is what was asked: its title in the query or the query in its title, the singer's name and the words
     * that only say "a song" aside ("한로로 노래" with 입춘 by 한로로: yes; "한노로 사랑하게 될 거야" with 입춘: no). Nothing known: yes.
     */
    public static boolean fits(String query, String title, String artist) {
        String t = key(title), q = wanted(query, artist);
        if (t.isEmpty() || q.isEmpty()) return true;
        if (q.contains(t) || t.contains(q) || soundsIn(q, t)) return true;
        // A lyrics video may report its channel as artist, but carry "artist - song [album]" in the title.
        // Match the same artist prefix and then the song, not the uploader or a generic word in the title.
        String[] by = title.split("\\s+[-–—]\\s+", 2);
        if (by.length == 2) {
            String performer = key(by[0]), asked = wanted(query, "");
            if (performer.length() >= 2 && asked.startsWith(performer)) {
                String song = asked.substring(performer.length()).replaceFirst("^의", "");
                if (song.length() >= 2 && key(by[1]).contains(song)) return true;
            }
        }
        // The singer said in other letters (2026-12-06 16:35: "한로로 노래" with 입춘 by HANRORO was taken for another song, and the
        // results' 한로로 row pressed): what is left once the name is aside is the song asked, none for "노래".
        if (artist == null || artist.isBlank() || !YtMusicArtist.named(query, artist)) return false;
        StringBuilder rest = new StringBuilder();
        for (String w : query.strip().split("\\s+")) if (!YtMusicArtist.named(w, artist)) rest.append(w).append(' ');
        String r = wanted(rest.toString(), "");
        return r.isEmpty() || r.contains(t) || t.contains(r) || soundsIn(r, t);
    }
    /** The title heard inside the query a little wrong ("한노로 잊춘" holds 입춘: the recognizer's one sound): a part of it that near. */
    static boolean soundsIn(String q, String t) {
        if (t.length() < 2) return false;
        for (int n = Math.max(2, t.length() - 1); n <= t.length() + 1; n++)
            for (int at = 0; at + n <= q.length(); at++) if (AppNames.far(q.substring(at, at + n), t) <= 0.2) return true;
        return false;
    }
    /** The query's words as one key, the words that only say "a song" and the singer aside. */
    static String wanted(String query, String artist) {
        StringBuilder out = new StringBuilder();
        for (String w : (query == null ? "" : query).split("\\s+")) { String k = key(w); if (!k.isEmpty() && !GENERIC.contains(k)) out.append(k); }
        String q = out.toString(), a = key(artist);
        return a.length() >= 2 ? q.replace(a, "") : q;
    }
    /** The texts of the row seen at i (its group), itself included. */
    private static List<String> group(List<Seen> seen, int i) {
        List<String> out = new ArrayList<>();
        int g = seen.get(i).group();
        if (g < 0) { out.add(seen.get(i).text()); return out; }
        for (Seen s : seen) if (s != null && s.group() == g && s.text() != null) out.add(s.text());
        return out;
    }
    private static String key(String text) { return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·•]", ""); }
    /** Words that say only "a song" (and the results page's chips). */
    static final Set<String> GENERIC = Set.of("노래", "음악", "곡", "뮤비", "가사", "라이브", "동영상", "영상", "앨범", "아티스트", "재생목록", "커뮤니티재생목록",
        "추천재생목록", "프로필", "팟캐스트", "에피소드", "song", "songs", "video", "videos", "album", "albums", "artist", "artists", "playlist", "playlists", "mv");
    /** A result row's own line that says it is no song: an artist, an album, a playlist … ("아티스트 • 월간 시청자 842만명"). */
    private static final Pattern NOT_SONG = Pattern.compile("^(?:아티스트|앨범|싱글|EP|재생목록|커뮤니티 재생목록|추천 재생목록|프로필|팟캐스트|에피소드|Artist|Album|Single|Playlist|Profile|Podcast|Episode)(?:\\s*[•·]|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SONG = Pattern.compile("^(?:노래|Song)\\s*[•·]", Pattern.CASE_INSENSITIVE);
    /** A row's own second line ("노래 • 한로로", "동영상 • 솔아", "아티스트 • …"): never a title to match. */
    private static final Pattern KIND = Pattern.compile("^(?:노래|동영상|아티스트|앨범|싱글|EP|재생목록|프로필|팟캐스트|에피소드|Song|Video|Artist|Album|Single|Playlist|Profile|Podcast|Episode)\\s*[•·]", Pattern.CASE_INSENSITIVE);

    /**
     * Whether "재생" now means the page left by an unconfirmed play: one was left (at, its time; pkg, its player) within
     * LEFT_MS, and that player is the app in front.
     */
    public static boolean meansLeft(String leftPkg, long leftAt, String front, long now) {
        return leftPkg != null && !leftPkg.isEmpty() && leftPkg.equals(front) && now - leftAt >= 0 && now - leftAt <= LEFT_MS;
    }
}
