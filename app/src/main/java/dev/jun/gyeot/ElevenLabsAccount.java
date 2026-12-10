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
 * (the month's credits): a key ElevenLabs does not know is not kept; a key without the User permission (Speech to Text alone)
 * is kept, and the page keeps saying why its credits are not there (준: "일레븐랩스 남은 크레딧이 안떠": that was said only at the
 * moment the key was saved). The credits are read again when the settings or 사용량 page opens and after Scribe has heard
 * something (refresh), at most once in REFRESH_MS. Whether it transcribes shows at its first utterance.
 */
final class ElevenLabsAccount {
    private final SecretStore secrets; private final SharedPreferences settings; private final Runnable changed;
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-elevenlabs"); t.setDaemon(true); return t; });
    private static final String CREDITS = "elevenlabsCredits", CHECKED = "elevenlabsCheckedAt", WHY = "elevenlabsCreditsWhy", READ = "elevenlabsSubscription";
    /** Credits are not asked again sooner than this (unless the user taps the row). */
    static final long REFRESH_MS = 2 * 60_000L;
    volatile String notice = ""; volatile boolean busy;
    /** Changes whenever the credits or why they are missing change (UsageUi.fingerprint redraws on it). */
    volatile int version;
    private volatile long tried;
    /** Scribe v3 was refused as a model for this key: Scribe v2 asks from now (this run). */
    static volatile boolean oldModel;
    /** A line for the phone log (the switch to Scribe v2). */
    volatile java.util.function.Consumer<String> log = line -> {};
    ElevenLabsAccount(SecretStore secrets, SharedPreferences settings, Runnable changed) { this.secrets = secrets; this.settings = settings; this.changed = changed; }

    boolean connected() { return secrets.has(SecretStore.ELEVENLABS); }
    String key() { try { return secrets.get(SecretStore.ELEVENLABS); } catch (Exception e) { return ""; } }
    /** The month's credits as last read ("" when the key may not read them, or never read). */
    String credits() { return settings.getString(CREDITS, ""); }
    /** The subscription as last read (null when never read, or the key may not read it). */
    Scribe.Credits reading() {
        String saved = settings.getString(READ, "");
        if (saved.isEmpty()) return null;
        try { return Scribe.Credits.of(new JSONObject(saved)); } catch (Exception unreadable) { return null; }
    }
    /** Why the credits are not shown ("" when they are, or were never asked). */
    String why() { return settings.getString(WHY, ""); }
    /** When the credits were last read (0 never). */
    long checkedAt() { return settings.getLong(CHECKED, 0); }
    /** The settings row's state. */
    String state() {
        if (!connected()) return "연결 안 됨 · 음성조작 받아쓰기(Scribe)";
        Scribe.Credits c = reading();
        return "연결됨 · Scribe" + (c != null ? " · " + c.amount() : !why().isEmpty() ? " · 남은 크레딧 못 읽음" : "");
    }
    /** The credits row's first line: what is left, or that it is not known. */
    String amount() {
        Scribe.Credits c = reading();
        return c != null ? c.amount() : !why().isEmpty() ? "남은 크레딧을 못 읽어요" : busy ? "남은 크레딧을 읽는 중이에요" : "남은 크레딧";
    }
    /** The credits row's second line: when they fill again and when they were read, or why they are not there. */
    String detail(long now) {
        Scribe.Credits c = reading();
        String why = why();
        if (c == null) return !why.isEmpty() ? why : busy ? "ElevenLabs에 묻는 중" : "누르면 ElevenLabs에 물어봐요";
        String at = checkedAt() > 0 ? UsageUi.clock(checkedAt(), java.time.ZoneId.systemDefault()) + "에 읽음" : "";
        String line = c.detail();
        line = line.isEmpty() ? at : at.isEmpty() ? line : line + " · " + at;
        return why.isEmpty() ? line : line + " · 지금은 못 읽었어요 (" + why + ")";
    }
    /**
     * Reads the credits again, quietly, on the network thread: on the page's opening, after Scribe heard something, or (force)
     * when the row is tapped. Not sooner than REFRESH_MS after the last try unless forced.
     */
    void refresh(boolean force) {
        long now = System.currentTimeMillis();
        if (!connected() || busy || !force && now - tried < REFRESH_MS) return;
        // No redraw here: a page that asks while it is drawn is redrawn once the answer is in.
        tried = now; busy = true; version++;
        network.execute(() -> {
            try { read(key()); } catch (Exception e) { keepWhy(e.getMessage() == null ? "연결하지 못했어요" : e.getMessage()); }
            finally { busy = false; version++; changed.run(); }
        });
    }
    private void keepWhy(String why) { settings.edit().putString(WHY, why == null ? "" : why).apply(); }

    /** Checks a pasted key with ElevenLabs, then keeps it; says why when it does not. */
    void save(String value) {
        String key = value == null ? "" : value.strip();
        if (!Scribe.keyLooksRight(key)) { notice("키 형식을 확인해 주세요. ElevenLabs 키는 sk_로 시작해요."); return; }
        busy = true; notice("키를 확인하는 중이에요…");
        network.execute(() -> {
            try { String said = read(key); secrets.put(SecretStore.ELEVENLABS, key); notice(said); }
            catch (Exception e) { notice(e.getMessage() == null ? "키를 확인하지 못했어요." : e.getMessage()); }
            finally { busy = false; tried = System.currentTimeMillis(); version++; changed.run(); }
        });
    }
    /** 연결 확인: the saved key read again. */
    void check() {
        if (!connected()) return;
        busy = true; notice("ElevenLabs에 연결해 보는 중이에요…");
        network.execute(() -> {
            try { notice(read(key())); }
            catch (Exception e) { String why = e.getMessage() == null ? "연결하지 못했어요." : e.getMessage(); keepWhy(why); notice(why); }
            finally { busy = false; tried = System.currentTimeMillis(); version++; changed.run(); }
        });
    }
    void remove() {
        try { secrets.put(SecretStore.ELEVENLABS, ""); } catch (Exception ignored) {}
        settings.edit().remove(CREDITS).remove(CHECKED).remove(WHY).remove(READ).apply(); version++; notice("");
    }
    private void notice(String value) { notice = value; changed.run(); }

    /**
     * The key's subscription read (its credits kept), the line to say; throws when ElevenLabs does not know the key. A key
     * refused only for want of the User permission is a key that works: kept, its credits unshown.
     */
    private String read(String key) throws Exception {
        Reply r = net.send("GET", Scribe.SUBSCRIPTION, () -> key, Map.of("Accept", "application/json"), null, 20_000, null);
        if (r.status / 100 == 2) {
            JSONObject subscription = new JSONObject(r.body);
            Scribe.Credits c = Scribe.Credits.of(subscription);
            String credits = Scribe.credits(subscription);
            SharedPreferences.Editor edit = settings.edit().putString(CREDITS, credits).putLong(CHECKED, System.currentTimeMillis());
            if (c != null) edit.putString(READ, new JSONObject().put("character_count", c.used()).put("character_limit", c.limit())
                .put("next_character_count_reset_unix", subscription.optLong("next_character_count_reset_unix")).put("tier", c.tier()).toString()).putString(WHY, "");
            else edit.remove(READ).putString(WHY, "ElevenLabs의 답에 크레딧이 없었어요");
            edit.apply();
            return "연결됐어요" + (credits.isEmpty() ? "" : " · " + credits);
        }
        Scribe.Refusal why = Scribe.refusal(r.status, r.body);
        if (why == Scribe.Refusal.KEY) throw new IllegalStateException("ElevenLabs가 이 키를 받지 않았어요. 키를 다시 확인해 주세요.");
        if (why == Scribe.Refusal.PERMISSION) {
            // Kept, not only said once: the page goes on saying why there are no credits and how to show them.
            settings.edit().remove(CREDITS).remove(READ).putString(WHY, Scribe.NO_USER_PERMISSION).putLong(CHECKED, System.currentTimeMillis()).apply();
            return "키를 저장했어요 · " + Scribe.NO_USER_PERMISSION;
        }
        if (why == Scribe.Refusal.QUOTA) { keepWhy(Scribe.said(why, r.status, r.body)); return Scribe.said(why, r.status, r.body); }
        throw new IllegalStateException("ElevenLabs에 연결하지 못했어요 (HTTP " + r.status + ").");
    }

    /**
     * One utterance (16 kHz mono PCM as a WAV) as words by Scribe: "" when nothing was said. Throws Scribe.Refused when ElevenLabs
     * says no (its kind tells whether this run should stop asking), other exceptions for the network.
     */
    String transcribe(byte[] wav, AtomicReference<Runnable> cancel) throws Exception {
        if (!connected()) throw new Scribe.Refused(Scribe.Refusal.KEY, 401, "ElevenLabs 키가 없어요 · 설정 → AI 연결 → ElevenLabs");
        String boundary = "gyeot" + System.nanoTime();
        Map<String, String> headers = Map.of("Content-Type", "multipart/form-data; boundary=" + boundary, "Accept", "application/json");
        Reply r = net.send("POST", Scribe.URL, this::key, headers, Scribe.form(boundary, wav, oldModel ? Scribe.OLD : Scribe.MODEL), Scribe.TIMEOUT_MS, cancel);
        // Scribe v3 refused as a model (not the key): the same words asked of Scribe v2, and v2 from now.
        if (r.status / 100 != 2 && !oldModel && Scribe.modelRefused(r.status, r.body)) {
            oldModel = true;
            String own = Scribe.message(r.body);
            log.accept("ElevenLabs · 이 키로 Scribe v3를 쓸 수 없어 Scribe v2로 받아써요 (HTTP " + r.status + (own.isEmpty() ? "" : " · " + own) + ")");
            r = net.send("POST", Scribe.URL, this::key, headers, Scribe.form(boundary, wav, Scribe.OLD), Scribe.TIMEOUT_MS, cancel);
        }
        if (r.status / 100 != 2) {
            Scribe.Refusal why = Scribe.refusal(r.status, r.body);
            throw new Scribe.Refused(why, r.status, Scribe.said(why, r.status, r.body));
        }
        String words = Scribe.words(new JSONObject(r.body));
        // What it used shows on the pages a little later (at most once in REFRESH_MS).
        refresh(false);
        return words;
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
