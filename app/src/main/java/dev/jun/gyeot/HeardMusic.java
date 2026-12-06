package dev.jun.gyeot;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import dev.jun.gyeot.core.HeardNames;
import dev.jun.gyeot.core.NowPlaying;
import dev.jun.gyeot.core.PlayRequest;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The singers and songs 준 listens to (core/HeardNames): what his music apps' media notifications say plays (NoticeListener,
 * YouTube Music, Melon, Spotify …; not the YouTube app, whose video titles are no names), kept in the no-backup folder only
 * (never in 들퍼레 백업 or Drive, never sent anywhere), read once off the main thread and written a little after it changes.
 * A play's words are put right by these names, and by what the music apps' sessions and queues hold now (names()).
 */
final class HeardMusic {
    private HeardMusic() {}
    private static final String FILE = "heard-music.json";
    private static final long SAVE_AFTER_MS = 30_000;
    private static volatile List<HeardNames.Name> kept;
    private static volatile String last = "";
    private static ScheduledExecutorService work;
    private static volatile boolean saving;

    static File file(Context c) { return new File(c.getNoBackupFilesDir(), FILE); }
    private static synchronized ScheduledExecutorService work() {
        if (work == null) work = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "heard-music"); t.setDaemon(true); return t; });
        return work;
    }

    /** The names kept, read from the file the first time (off the main thread: it reads a file). */
    static List<HeardNames.Name> kept(Context context) {
        List<HeardNames.Name> now = kept;
        if (now != null) return now;
        synchronized (HeardMusic.class) {
            if (kept != null) return kept;
            File f = file(context.getApplicationContext());
            List<HeardNames.Name> read = List.of();
            if (f.isFile()) try { read = HeardNames.load(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); } catch (Exception broken) { read = List.of(); }
            kept = read;
            return read;
        }
    }

    /** A music app says what plays (its media notification): the song and the singer counted, on this class's worker. */
    static void saw(Context context, String pkg, CharSequence title, CharSequence artist) {
        if (pkg == null || !NowPlaying.isPlayer(pkg) || PlayRequest.YOUTUBE.equals(pkg)) return;
        String t = title == null ? "" : title.toString().strip(), a = artist == null ? "" : artist.toString().strip();
        if (t.isEmpty() && a.isEmpty()) return;
        String key = pkg + "|" + t + "|" + a;
        if (key.equals(last)) return;   // the same notification again (a progress or a button)
        last = key;
        Context app = context.getApplicationContext();
        work().execute(() -> {
            try {
                long now = System.currentTimeMillis();
                synchronized (HeardMusic.class) {
                    List<HeardNames.Name> k = kept(app);
                    if (!a.isEmpty()) k = HeardNames.add(k, a, now);
                    if (!t.isEmpty()) k = HeardNames.add(k, t, now);
                    kept = k;
                }
                save(app);
            } catch (RuntimeException failed) { /* a name not kept is a name not used */ }
        });
    }

    /**
     * The names a play's words are put right by: the ones kept, and what the music apps' sessions hold now (the song, its
     * singer, their queues: YouTube Music's queue of a mix is mostly the singer asked for). Blocking; never the main thread.
     */
    static List<String> names(Context context) {
        Set<String> out = new LinkedHashSet<>(HeardNames.names(kept(context)));
        List<MediaController> all = MediaNow.controllers(context);
        if (all != null) for (MediaController s : all) {
            String pkg = s.getPackageName();
            if (!NowPlaying.isPlayer(pkg) || PlayRequest.YOUTUBE.equals(pkg)) continue;
            try {
                MediaMetadata m = s.getMetadata();
                if (m != null) {
                    add(out, m.getString(MediaMetadata.METADATA_KEY_TITLE));
                    add(out, m.getString(MediaMetadata.METADATA_KEY_ARTIST));
                    add(out, m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST));
                }
                List<MediaSession.QueueItem> queue = s.getQueue();
                if (queue != null) for (int i = 0; i < queue.size() && i < 100; i++) {
                    android.media.MediaDescription d = queue.get(i).getDescription();
                    add(out, d.getTitle()); add(out, d.getSubtitle());
                }
            } catch (RuntimeException gone) { /* that session left */ }
        }
        return new ArrayList<>(out);
    }
    private static void add(Set<String> out, CharSequence name) { if (name != null && !name.toString().isBlank()) out.addAll(HeardNames.split(name.toString())); }

    private static void save(Context app) {
        if (saving) return;
        saving = true;
        work().schedule(() -> {
            saving = false;
            List<HeardNames.Name> k = kept;
            if (k == null) return;
            File f = file(app), next = new File(f.getPath() + ".new");
            try {
                Files.write(next.toPath(), HeardNames.save(k).getBytes(StandardCharsets.UTF_8));
                if (!next.renameTo(f)) { f.delete(); next.renameTo(f); }
            } catch (Exception failed) { /* kept in memory; written next time */ }
        }, SAVE_AFTER_MS, TimeUnit.MILLISECONDS);
    }

    /** (for checks) nothing kept in memory; the file read again when asked. */
    static void forget() { synchronized (HeardMusic.class) { kept = null; last = ""; } }
}
