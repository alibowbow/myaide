package dev.jun.gyeot;

import android.content.Context;
import android.os.SystemClock;
import dev.jun.gyeot.core.AskVoice;
import dev.jun.gyeot.core.GeminiSpeech;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import org.json.JSONObject;

/**
 * 음성조작이 되묻는 말의 Sulafat 녹음 (준: "디시전 되묻는 프리셋 음성은 Sulafat gemini-3.1-flash-tts-preview 이걸로 녹음해줘. 들퍼레
 * 앱에서 자동 저장되게"; the rules in core/AskVoice). The clips live in filesDir/voice-control-asks, one WAV per question as said.
 * Made on one background thread, one request at a time with AskVoice.SPACING_MS between them (the free key's limit), stopping at
 * the first refusal and leaving the making for AskVoice.backoff; what is saved is known in memory (listed once on that thread), so
 * the mode looks a clip up on the main thread without touching the disk. Nothing is made without a Gemini key, and nothing when
 * 설정 → 음성조작 모드 → 말하는 목소리 is the phone's voice.
 */
final class AskClips {
    static final String DIR = "voice-control-asks";
    /** 설정: "sulafat" (the default) or "phone". */
    static final String CHOICE = "voiceControlAskVoice";
    static final String PHONE = "phone", SULAFAT = "sulafat";
    /** Wall-clock ms before which no request is made (after a refusal). */
    static final String WAIT = "voiceControlAskVoiceWait";

    /** One request's outcome: the audio, or the status and body that refused it. */
    record Made(int status, String body, GeminiSpeech.Audio audio) {}
    interface Fetch { Made make(String key, String said) throws Exception; }
    /** Tests put their own (no network); the key, the network check and the spacing likewise. */
    static volatile Fetch fetch = AskClips::request;
    static volatile Callable<String> keys = null;
    static volatile Predicate<Context> online = Speech::online;
    static volatile long spacing = AskVoice.SPACING_MS;

    private static final Set<String> saved = ConcurrentHashMap.newKeySet();
    private static volatile boolean listed;
    private static final Deque<String> queue = new ArrayDeque<>();
    private static boolean busy;
    private static long lastAsked = -1;
    private static volatile String told = "";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "ask-clips"); t.setDaemon(true); return t; });
    private AskClips() {}

    static boolean on(AppStore store) { return !PHONE.equals(store.settings.getString(CHOICE, SULAFAT)); }
    static File dir(Context c) { return new File(c.getFilesDir(), DIR); }
    /** The saved clip for the words as said, or null (memory only: safe on the main thread). */
    static File saved(Context c, AppStore store, String said) {
        if (!on(store)) return null;
        String name = AskVoice.file(said);
        return saved.contains(name) ? new File(dir(c), name) : null;
    }
    /** As the mode starts: the presets not saved yet are made, the likeliest first. */
    static void prepare(Context c, AppStore store) {
        if (!on(store)) return;
        synchronized (AskClips.class) { for (String p : AskVoice.presets()) if (!queue.contains(p)) queue.addLast(p); }
        kick(c.getApplicationContext(), store);
    }
    /** A question just said by the phone's voice (no clip yet): made next, for the next time it is asked. */
    static void want(Context c, AppStore store, String said) {
        if (!on(store) || said == null || said.isBlank()) return;
        synchronized (AskClips.class) { queue.remove(said); queue.addFirst(said); }
        kick(c.getApplicationContext(), store);
    }
    /** A clip played now: it is not left for unused. */
    static void played(Context c, String said) {
        File f = new File(dir(c), AskVoice.file(said));
        try { worker.execute(() -> f.setLastModified(System.currentTimeMillis())); } catch (RuntimeException closed) {}
    }
    /** A clip that would not play: it goes and is made again. */
    static void broken(Context c, AppStore store, String said) {
        String name = AskVoice.file(said); saved.remove(name);
        File f = new File(dir(c), name);
        try { worker.execute(f::delete); } catch (RuntimeException closed) {}
        want(c, store, said);
    }
    /** How many presets are saved (-1 before the folder was listed) and how many there are, for the settings' line. */
    static int[] count() {
        if (!listed) return new int[]{-1, AskVoice.presets().size()};
        int n = 0; for (String f : AskVoice.presetFiles()) if (saved.contains(f)) n++;
        return new int[]{n, AskVoice.presets().size()};
    }
    /** Lists the folder now if not yet (the settings page, so its count is known when it is drawn again). */
    static void look(Context c) { if (!listed) { Context app = c.getApplicationContext(); try { worker.execute(() -> list(app)); } catch (RuntimeException closed) {} } }

    private static void kick(Context app, AppStore store) {
        synchronized (AskClips.class) { if (busy) return; busy = true; }
        try { worker.execute(() -> loop(app, store)); }
        catch (RuntimeException closed) { synchronized (AskClips.class) { busy = false; } }
    }
    private static void loop(Context app, AppStore store) {
        try { make(app, store); }
        catch (RuntimeException failed) { store.phoneLog("  · 음성조작 · 질문 음성을 못 만들었어요 · " + failed.getClass().getSimpleName()); }
        finally { synchronized (AskClips.class) { busy = false; } }
    }
    private static void make(Context app, AppStore store) {
        list(app);
        while (true) {
            String said;
            synchronized (AskClips.class) { said = queue.pollFirst(); }
            if (said == null) return;
            String name = AskVoice.file(said);
            if (saved.contains(name)) continue;
            if (!on(store)) { synchronized (AskClips.class) { queue.clear(); } return; }
            if (System.currentTimeMillis() < store.settings.getLong(WAIT, 0)) { back(said); return; }
            String key = key(store);
            if (key.isBlank()) { back(said); once(store, "Gemini 키가 없어 질문은 휴대폰 음성으로 해요"); return; }
            if (!online.test(app)) { back(said); return; }
            long since = SystemClock.elapsedRealtime() - lastAsked;
            if (lastAsked >= 0 && since < spacing) {
                try { Thread.sleep(spacing - since); } catch (InterruptedException stop) { back(said); return; }
            }
            lastAsked = SystemClock.elapsedRealtime();
            Made m;
            try { m = fetch.make(key, said); }
            catch (Exception failed) { back(said); store.phoneLog("  · 음성조작 · 질문 음성을 못 만들었어요 · " + (failed.getMessage() == null ? "연결 안 됨" : failed.getMessage())); return; }
            if (m == null || m.audio() == null) {
                int status = m == null ? 0 : m.status(); String body = m == null ? "" : m.body();
                long wait = AskVoice.backoff(status, body);
                if (status >= 200 && status < 300) { store.phoneLog("  · 음성조작 · 질문 음성이 비어 있어요 · " + said); continue; }
                if (wait > 0) store.settings.edit().putLong(WAIT, System.currentTimeMillis() + wait).apply();
                back(said);
                store.phoneLog("  · 음성조작 · 질문 음성을 못 만들었어요 · " + AskVoice.why(status, body));
                return;
            }
            if (!write(app, name, GeminiSpeech.wav(m.audio().pcm(), m.audio().rate()))) { back(said); store.phoneLog("  · 음성조작 · 질문 음성을 저장하지 못했어요"); return; }
            saved.add(name);
            store.phoneLog("  · 음성조작 · 질문 음성 저장 (" + AskVoice.VOICE + ") · " + said);
        }
    }
    private static void back(String said) { synchronized (AskClips.class) { if (!queue.contains(said)) queue.addFirst(said); } }
    private static void once(AppStore store, String line) { if (line.equals(told)) return; told = line; store.phoneLog("  · 음성조작 · " + line); }
    private static String key(AppStore store) {
        try { Callable<String> k = keys; String v = k != null ? k.call() : store.secrets.workKey(); return v == null ? "" : v.strip(); }
        catch (Exception none) { return ""; }
    }
    /** Lists what is saved (once), and lets go of clips no preset that went unplayed for AskVoice.UNUSED_MS. */
    private static void list(Context app) {
        synchronized (saved) { listOnce(app); }
    }
    private static void listOnce(Context app) {
        if (listed) return;
        File d = dir(app);
        File[] files = d.listFiles();
        Set<String> presets = AskVoice.presetFiles();
        long now = System.currentTimeMillis();
        for (File f : files == null ? new File[0] : files) {
            String n = f.getName();
            if (n.endsWith(".tmp") || f.length() <= 44) { f.delete(); continue; }
            if (!n.endsWith(".wav")) continue;
            if (!presets.contains(n) && now - f.lastModified() > AskVoice.UNUSED_MS) { f.delete(); continue; }
            saved.add(n);
        }
        listed = true;
    }
    /** Written whole, then put in place (a cut write never plays half a question). */
    private static boolean write(Context app, String name, byte[] wav) {
        File d = dir(app);
        if (!d.isDirectory() && !d.mkdirs()) return false;
        File tmp = new File(d, name + ".tmp"), out = new File(d, name);
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(wav); o.getFD().sync(); }
        catch (Exception failed) { tmp.delete(); return false; }
        return tmp.renameTo(out) || (out.delete() && tmp.renameTo(out));
    }
    /** One request to gemini-3.1-flash-tts-preview in Sulafat. */
    private static Made request(String key, String said) throws Exception {
        byte[] body = AskVoice.request(said).toString().getBytes(StandardCharsets.UTF_8);
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("POST", GeminiSpeech.url(AskVoice.MODEL), GeminiWorkClient.apiHeaders(key, "application/json"), body, 60_000, null)) {
            String answer = OpenAiAccount.Http.read(response.body, 16 * 1024 * 1024);
            if (response.status >= 300) return new Made(response.status, answer, null);
            try { return new Made(response.status, "", GeminiSpeech.audio(new JSONObject(answer))); }
            catch (RuntimeException empty) { return new Made(response.status, String.valueOf(empty.getMessage()), null); }
        }
    }
    /** Tests: forgets what was listed and queued. */
    static void reset() {
        synchronized (AskClips.class) { queue.clear(); busy = false; }
        saved.clear(); listed = false; lastAsked = -1; told = "";
        fetch = AskClips::request; keys = null; online = Speech::online; spacing = AskVoice.SPACING_MS;
    }
}
