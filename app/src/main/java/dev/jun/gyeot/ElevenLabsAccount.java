package dev.jun.gyeot;

import android.content.SharedPreferences;
import dev.jun.gyeot.core.Scribe;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * ElevenLabs (elevenlabs.io): the user's API key for Scribe, 음성조작 모드's speech to text (core/Scribe), kept encrypted on the
 * device (SecretStore.ELEVENLABS) and sent only to api.elevenlabs.io. A pasted key is read against the account's subscription
 * (the month's credits): a key ElevenLabs does not know is not kept; a key without the User permission (Speech to Text alone,
 * as 준 was told to make it) is kept, and only the credits go unshown. Whether it transcribes shows at its first utterance.
 */
final class ElevenLabsAccount {
    private final SecretStore secrets; private final SharedPreferences settings; private final Runnable changed;
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-elevenlabs"); t.setDaemon(true); return t; });
    private static final String CREDITS = "elevenlabsCredits", CHECKED = "elevenlabsCheckedAt";
    volatile String notice = ""; volatile boolean busy;
    ElevenLabsAccount(SecretStore secrets, SharedPreferences settings, Runnable changed) { this.secrets = secrets; this.settings = settings; this.changed = changed; }

    boolean connected() { return secrets.has(SecretStore.ELEVENLABS); }
    String key() { try { return secrets.get(SecretStore.ELEVENLABS); } catch (Exception e) { return ""; } }
    /** The month's credits as last read ("" when the key may not read them, or never read). */
    String credits() { return settings.getString(CREDITS, ""); }
    /** The settings row's state. */
    String state() {
        if (!connected()) return "연결 안 됨 · 음성조작 받아쓰기(Scribe)";
        String c = credits();
        return "연결됨 · Scribe" + (c.isEmpty() ? "" : " · " + c);
    }

    /** Checks a pasted key with ElevenLabs, then keeps it; says why when it does not. */
    void save(String value) {
        String key = value == null ? "" : value.strip();
        if (!Scribe.keyLooksRight(key)) { notice("키 형식을 확인해 주세요. ElevenLabs 키는 sk_로 시작해요."); return; }
        busy = true; notice("키를 확인하는 중이에요…");
        network.execute(() -> {
            try { String said = read(key); secrets.put(SecretStore.ELEVENLABS, key); notice(said); }
            catch (Exception e) { notice(e.getMessage() == null ? "키를 확인하지 못했어요." : e.getMessage()); }
            finally { busy = false; changed.run(); }
        });
    }
    /** 연결 확인: the saved key read again. */
    void check() {
        if (!connected()) return;
        busy = true; notice("ElevenLabs에 연결해 보는 중이에요…");
        network.execute(() -> {
            try { notice(read(key())); }
            catch (Exception e) { notice(e.getMessage() == null ? "연결하지 못했어요." : e.getMessage()); }
            finally { busy = false; changed.run(); }
        });
    }
    void remove() {
        try { secrets.put(SecretStore.ELEVENLABS, ""); } catch (Exception ignored) {}
        settings.edit().remove(CREDITS).remove(CHECKED).apply(); notice("");
    }
    private void notice(String value) { notice = value; changed.run(); }

    /**
     * The key's subscription read (its credits kept), the line to say; throws when ElevenLabs does not know the key. A key
     * refused only for want of the User permission is a key that works: kept, its credits unshown.
     */
    private String read(String key) throws Exception {
        Reply r = net.send("GET", Scribe.SUBSCRIPTION, () -> key, Map.of("Accept", "application/json"), null, 20_000, null);
        if (r.status / 100 == 2) {
            String credits = Scribe.credits(new JSONObject(r.body));
            settings.edit().putString(CREDITS, credits).putLong(CHECKED, System.currentTimeMillis()).apply();
            return "연결됐어요" + (credits.isEmpty() ? "" : " · " + credits);
        }
        Scribe.Refusal why = Scribe.refusal(r.status, r.body);
        if (why == Scribe.Refusal.KEY) throw new IllegalStateException("ElevenLabs가 이 키를 받지 않았어요. 키를 다시 확인해 주세요.");
        if (why == Scribe.Refusal.PERMISSION) { settings.edit().remove(CREDITS).apply(); return "키를 저장했어요 · 남은 크레딧은 키에 User 권한이 있어야 보여요"; }
        if (why == Scribe.Refusal.QUOTA) return Scribe.said(why, r.status, r.body);
        throw new IllegalStateException("ElevenLabs에 연결하지 못했어요 (HTTP " + r.status + ").");
    }

    /**
     * One utterance (16 kHz mono PCM as a WAV) as words by Scribe: "" when nothing was said. Throws Scribe.Refused when ElevenLabs
     * says no (its kind tells whether this run should stop asking), other exceptions for the network.
     */
    String transcribe(byte[] wav, AtomicReference<Runnable> cancel) throws Exception {
        if (!connected()) throw new Scribe.Refused(Scribe.Refusal.KEY, 401, "ElevenLabs 키가 없어요 · 설정 → AI 연결 → ElevenLabs");
        String boundary = "gyeot" + System.nanoTime();
        Reply r = net.send("POST", Scribe.URL, this::key, Map.of("Content-Type", "multipart/form-data; boundary=" + boundary, "Accept", "application/json"),
            Scribe.form(boundary, wav), Scribe.TIMEOUT_MS, cancel);
        if (r.status / 100 != 2) {
            Scribe.Refusal why = Scribe.refusal(r.status, r.body);
            throw new Scribe.Refused(why, r.status, Scribe.said(why, r.status, r.body));
        }
        return Scribe.words(new JSONObject(r.body));
    }

    record Reply(int status, String body) {}
    /** One request to ElevenLabs; key is read only here, on the way out, as xi-api-key (GroqWork.Net's way). */
    interface Net { Reply send(String method, String url, java.util.function.Supplier<String> key, Map<String, String> headers, byte[] body, int timeoutMs, AtomicReference<Runnable> cancel) throws Exception; }
    /** The network (tests put a fake one here). The connection is kept for the next utterance (no new TLS handshake each time). */
    static volatile Net net = (method, url, key, headers, body, timeoutMs, cancel) -> {
        String k = key.get();
        if (k == null || k.isBlank()) throw new Scribe.Refused(Scribe.Refusal.KEY, 401, "저장된 ElevenLabs 키를 읽지 못했어요 · 설정 → AI 연결 → ElevenLabs에서 다시 넣어 주세요");
        Map<String, String> all = new java.util.HashMap<>(headers); all.put("xi-api-key", k);
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open(method, url, all, body, timeoutMs, cancel, true)) {
            return new Reply(response.status, OpenAiAccount.Http.read(response.body, 2 * 1024 * 1024));
        }
    };
}
