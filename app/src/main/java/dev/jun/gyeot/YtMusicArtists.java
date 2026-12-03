package dev.jun.gyeot;

import dev.jun.gyeot.core.YtMusicArtist;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * 찾기's artist (core/YtMusicArtist): YouTube Music's web player asked as a browser without an account would ask it (its
 * search, the artist's page, the list of the artist's songs). Nothing of his is sent but the words: no account, no cookie but
 * the consent one a fresh browser gets. Blocking: the request thread of /__gyeot/ytm/find.
 */
final class YtMusicArtists {
    private YtMusicArtists() {}

    private static final String UA = "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0";
    private static final int TIMEOUT_MS = 15_000, PAGE_BYTES = 4 * 1024 * 1024, ANSWER_BYTES = 6 * 1024 * 1024;
    /** The web player's page read once in a while (its version and the visitor id it gives a browser without an account). */
    private static volatile String version = "", visitor = "";
    private static volatile long readAt;

    /** The artist the words name and its songs, or null when they name no artist. */
    static YtMusicArtist.Songs find(String words) throws IOException {
        AtomicReference<Runnable> cancel = new AtomicReference<>();
        config(cancel);
        YtMusicArtist.Artist a = YtMusicArtist.artist(post("search", YtMusicArtist.searchBody(words, version), cancel), words);
        if (a == null) return null;
        YtMusicArtist.Songs songs = YtMusicArtist.page(post("browse", YtMusicArtist.browseBody(a.id(), version), cancel), a);
        if (!songs.list().isEmpty() && !songs.shuffled()) {
            // the whole list (the shelf shows five): kept as the shelf's when it cannot be read
            try {
                JSONObject list = post("browse", YtMusicArtist.browseBody("VL" + songs.list(), version), cancel);
                List<String[]> all = YtMusicArtist.listSongs(list);
                if (all.size() >= songs.songs().size()) songs = songs.with(all, YtMusicArtist.hasMore(list));
            } catch (IOException kept) { YtMusicLink.log("LP · 유튜브 뮤직 아티스트 곡 목록을 다 읽지 못함 · " + kept.getMessage()); }
        }
        return songs;
    }

    private static void config(AtomicReference<Runnable> cancel) {
        long now = System.currentTimeMillis();
        if (!version.isEmpty() && now - readAt < 6 * 3600_000L) return;
        String page = null;
        try {
            Map<String, String> h = new LinkedHashMap<>();
            h.put("User-Agent", UA); h.put("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.6"); h.put("Accept", "text/html"); h.put("Cookie", "SOCS=CAI; CONSENT=YES+1");
            try (OpenAiAccount.Http.Exchange r = OpenAiAccount.Http.open("GET", "https://music.youtube.com/", h, null, TIMEOUT_MS, cancel)) {
                if (r.status == 200) page = OpenAiAccount.Http.read(r.body, PAGE_BYTES);
            }
        } catch (IOException | RuntimeException unread) { /* today's version, no visitor id */ }
        version = YtMusicArtist.clientVersion(page, now);
        visitor = YtMusicArtist.visitor(page);
        readAt = page == null ? now - 5 * 3600_000L : now;   // (not read: asked again within the hour)
    }

    private static JSONObject post(String endpoint, byte[] body, AtomicReference<Runnable> cancel) throws IOException {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("User-Agent", UA); h.put("Content-Type", "application/json"); h.put("Accept", "*/*"); h.put("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.6");
        h.put("Origin", "https://music.youtube.com"); h.put("Referer", "https://music.youtube.com/"); h.put("Cookie", "SOCS=CAI; CONSENT=YES+1");
        h.put("X-YouTube-Client-Name", "67"); h.put("X-YouTube-Client-Version", version);
        if (!visitor.isEmpty()) h.put("X-Goog-Visitor-Id", visitor);
        try (OpenAiAccount.Http.Exchange r = OpenAiAccount.Http.open("POST", YtMusicArtist.API + endpoint + "?prettyPrint=false", h, body, TIMEOUT_MS, cancel)) {
            String text = OpenAiAccount.Http.read(r.body, ANSWER_BYTES);
            if (r.status >= 300) throw new IOException("유튜브 뮤직이 " + endpoint + "에 HTTP " + r.status + "로 답함");
            try { return new JSONObject(text); } catch (RuntimeException notJson) { throw new IOException("유튜브 뮤직의 " + endpoint + " 답을 읽지 못함"); }
        }
    }
}
