package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.OwnerVoice;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Where 음성조작's 내 목소리만 듣기 keeps its things, on the phone only: the speaker model (downloaded once when the user turns
 * it on, from its pinned revision, kept only when its size and SHA-256 match core/OwnerVoice) and the owner's enrolled voice.
 * Both are in the app's no-backup folder: the 26 MB model is not carried into 들퍼레 backups, and the owner's voice never leaves
 * the phone. Blocking calls run off the main thread. Tests put their own model in (opener) and a sparse file of the model's size.
 */
final class OwnerVoiceModel {
    private OwnerVoiceModel() {}
    /** The setting: OFF, LOOSE, NORMAL, STRICT (core/OwnerVoice.Level). */
    static final String LEVEL = "voiceControlOwner";

    static OwnerVoice.Level level(AppStore store) { return OwnerVoice.level(store.settings.getString(LEVEL, "")); }
    static void level(AppStore store, OwnerVoice.Level level) { store.settings.edit().putString(LEVEL, level.name()).apply(); }

    static File dir(Context c) { return new File(c.getNoBackupFilesDir(), "owner-voice"); }
    static File model(Context c) { return new File(dir(c), OwnerVoice.MODEL_FILE); }
    private static File profileFile(Context c) { return new File(dir(c), "owner.json"); }
    /** The model is here (its size checked; its fingerprint was checked when it was saved). */
    static boolean modelReady(Context c) { File f = model(c); return f.isFile() && f.length() == OwnerVoice.MODEL_BYTES; }

    // ── the download ──
    static volatile boolean busy;
    static volatile long done;
    private static volatile boolean cancelled;
    static void cancel() { cancelled = true; }

    /** Downloads and checks the model (blocking: a background thread). Says why when it cannot; changed() as it goes. */
    static void download(Context c, Runnable changed) throws Exception {
        synchronized (OwnerVoiceModel.class) { if (busy) throw new IllegalStateException("이미 받는 중이에요."); busy = true; }
        cancelled = false; done = 0; changed.run();
        File dir = dir(c), target = model(c), part = new File(dir, OwnerVoice.MODEL_FILE + ".part");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("저장할 곳을 만들지 못했어요.");
            if (modelReady(c)) return;
            if (dir.getUsableSpace() < OwnerVoice.MODEL_BYTES + 20_000_000L) throw new IOException("저장 공간이 모자라요. " + mb(OwnerVoice.MODEL_BYTES) + "가 필요해요.");
            HttpURLConnection http = (HttpURLConnection) new URL(OwnerVoice.MODEL_URL).openConnection();
            http.setInstanceFollowRedirects(true); http.setConnectTimeout(20_000); http.setReadTimeout(60_000);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new BufferedInputStream(http.getInputStream()); OutputStream out = new FileOutputStream(part)) {
                if (http.getResponseCode() != 200) throw new IOException("모델을 받지 못했어요 (HTTP " + http.getResponseCode() + ").");
                byte[] buffer = new byte[64 * 1024]; long got = 0, shown = 0; int n;
                while ((n = in.read(buffer)) > 0) {
                    if (cancelled) throw new IOException("받기를 멈췄어요.");
                    got += n; if (got > OwnerVoice.MODEL_BYTES) throw new IOException("받은 파일이 예상보다 커요.");
                    out.write(buffer, 0, n); digest.update(buffer, 0, n); done = got;
                    if (got - shown > 1_000_000) { shown = got; changed.run(); }
                }
            } finally { http.disconnect(); }
            if (part.length() != OwnerVoice.MODEL_BYTES || !OwnerVoice.MODEL_SHA256.equals(hex(digest.digest())))
                throw new IOException("받은 파일이 정해 둔 크기·지문(SHA-256)과 달라서 쓰지 않았어요. 다시 시도해 주세요.");
            if (!part.renameTo(target)) throw new IOException("받은 모델을 저장하지 못했어요.");
        } finally {
            part.delete();
            busy = false; changed.run();
        }
    }
    /** Removes the model (the enrolled voice is kept). */
    static void deleteModel(Context c) { model(c).delete(); }
    static String mb(long bytes) { return String.format(Locale.ROOT, "%.1fMB", bytes / 1_048_576.0); }
    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x)); return s.toString(); }

    // ── the owner's voice (read once, kept in memory while the file is the same) ──
    private static OwnerVoice.Profile cached;
    private static long cachedStamp = Long.MIN_VALUE;
    /** The enrolled voice (blocking: not the main thread). */
    static synchronized OwnerVoice.Profile profile(Context c) {
        File f = profileFile(c);
        long stamp = f.isFile() ? f.lastModified() * 31 + f.length() : -1;
        if (cached != null && stamp == cachedStamp) return cached;
        OwnerVoice.Profile p = OwnerVoice.Profile.empty();
        if (stamp != -1) try { p = OwnerVoice.Profile.read(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); } catch (IOException unreadable) {}
        cached = p; cachedStamp = stamp;
        return p;
    }
    /** What the settings page shows without reading the file (null until it was read once). */
    static synchronized OwnerVoice.Profile known() { return cached; }
    static synchronized void save(Context c, OwnerVoice.Profile p) throws IOException {
        File dir = dir(c); if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("저장할 곳을 만들지 못했어요.");
        File f = profileFile(c), tmp = new File(dir, "owner.json.part");
        Files.write(tmp.toPath(), p.json().getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(f)) { tmp.delete(); throw new IOException("목소리를 저장하지 못했어요."); }
        cached = p; cachedStamp = f.lastModified() * 31 + f.length();
    }
    static synchronized void forget(Context c) { profileFile(c).delete(); cached = OwnerVoice.Profile.empty(); cachedStamp = -1; }

    // ── running it ──
    interface Opener { OwnerVoice.Embedder open(Context c) throws Exception; }
    /** Opens the model (ONNX Runtime); a test puts its own. */
    static volatile Opener opener = c -> new OwnerVoiceOnnx(model(c).getPath());
    /** One utterance's voice (blocking: the caller's thread): its 256 numbers made unit, or null. */
    static float[] voice(OwnerVoice.Embedder model, short[] pcm) throws Exception {
        float[][] features = OwnerVoice.features(pcm);
        return features.length == 0 ? null : OwnerVoice.unit(model.embed(features));
    }
}
