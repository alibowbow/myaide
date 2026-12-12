package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.PhoneNet;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/**
 * 그물 (core/PhoneNet) on the phone: one map for every phone use of this app (PhoneService's actions, 퍼레·음성 비서의 폰 작업,
 * 매크로), kept in the no-backup folder only (never in 들퍼레 백업 or Drive), read once off the main thread and written a few
 * seconds after it changes. Every learn runs on one worker so the accessibility thread never waits for it.
 */
final class PhoneNets {
    private PhoneNets() {}
    private static final String FILE = "phone-net.json";
    private static final long SAVE_AFTER_MS = 4_000;
    private static volatile PhoneNet net;
    private static ScheduledExecutorService work;
    private static volatile boolean saving;

    /** A new process (GyeotApp.onCreate): what the last one held is read again from the file when asked for. */
    static void started() { synchronized (PhoneNets.class) { net = null; saving = false; } }

    static File file(Context c) { return new File(c.getNoBackupFilesDir(), FILE); }

    private static synchronized ScheduledExecutorService work() {
        if (work == null) work = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "phone-net"); t.setDaemon(true); return t; });
        return work;
    }

    /** The map, read from the file the first time (call off the main thread: it reads a file). */
    static PhoneNet get(Context context) {
        PhoneNet now = net;
        if (now != null) return now;
        synchronized (PhoneNets.class) {
            if (net != null) return net;
            Context app = context.getApplicationContext();
            PhoneNet read = null;
            File f = file(app);
            if (f.isFile()) {
                try { read = PhoneNet.from(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)), null); }
                catch (Exception broken) { log(app, "그물 · 저장한 길을 읽지 못해 새로 배워요 · " + broken.getClass().getSimpleName()); }
            }
            net = read == null ? new PhoneNet(null) : read;
            return net;
        }
    }

    /** One action the phone took, learned on the worker (PhoneNet.learn), and the map saved a little later. */
    static void learn(Context context, JSONObject before, JSONObject args, String label, boolean routine, JSONObject after) {
        if (args == null || after == null) return;
        Context app = context.getApplicationContext();
        JSONObject b = before == null ? null : copy(before), a = copy(after), how = copy(args);
        work().execute(() -> {
            try { get(app).learn(b, how, label == null ? "" : label, routine, a); save(app); }
            catch (RuntimeException failed) { log(app, "그물 · 배우지 못함 · " + failed.getClass().getSimpleName()); }
        });
    }

    /** The app's whole map is forgotten (null: every app), and the file written at once. */
    static void forget(Context context, String app, Runnable done) {
        Context c = context.getApplicationContext();
        work().execute(() -> {
            get(c).forget(app); write(c);
            log(c, "그물 · " + (app == null ? "모든 앱" : app) + "의 길을 잊음");
            if (done != null) done.run();
        });
    }

    private static void save(Context app) {
        if (saving) return;
        saving = true;
        work().schedule(() -> { saving = false; write(app); }, SAVE_AFTER_MS, TimeUnit.MILLISECONDS);
    }
    /** Everything learned so far, written now (tests; the worker's own order, so a learn sent before is in it). */
    static void flush(Context context) throws Exception {
        Context app = context.getApplicationContext();
        work().submit(() -> write(app)).get();
    }

    private static void write(Context app) {
        PhoneNet now = net;
        if (now == null || !now.changed()) return;
        File f = file(app), part = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(now.json().toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (Exception failed) { log(app, "그물 · 저장하지 못함 · " + failed.getClass().getSimpleName()); return; }
        if (!part.renameTo(f)) log(app, "그물 · 저장 파일을 바꾸지 못함");
    }

    private static void log(Context app, String line) {
        try { ((GyeotApp) app).store().phoneLog(line); } catch (RuntimeException ignored) {}
    }

    private static JSONObject copy(JSONObject o) {
        try { return new JSONObject(o.toString()); } catch (Exception e) { return new JSONObject(); }
    }
}
