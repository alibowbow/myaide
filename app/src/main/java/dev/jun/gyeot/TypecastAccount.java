package dev.jun.gyeot;

import android.content.SharedPreferences;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import dev.jun.gyeot.core.TypecastUsage;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Typecast (typecast.ai): the voice of 퍼레 on the home screen (준: "Api 추가에 타입캐스트도 넣어줘", "타입캐스트 음성 api 한달에
 * 15000자 무료인데 이걸 홈화면 퍼레 음성대화에 넣을꺼야", "어울리는 귀여운 목소리로 설정해줘"). The user's API key is kept encrypted
 * on the device (SecretStore.TYPECAST) and sent only to api.typecast.ai. A key is saved once Typecast's voice list answers to
 * it; then 퍼레's voice is chosen: the voices Typecast recommends for a cute, bright, young character are checked against its
 * list (a child or a teen first, for anime, games or conversation, with a happy emotion) and the best is taken, with the
 * next few kept to choose from on the settings page. What 퍼레 says is checked against the month's credits as Typecast
 * counts them (core/TypecastUsage: its own number, asked when 사용량 opens and after speaking, at most once a minute; one
 * credit a character), which fill again on the 26th of every month (TypecastCycle); past them 퍼레 speaks with the phone's
 * own voice. The app also counts what it sends, for what was sent after asking and for when Typecast cannot be asked.
 */
final class TypecastAccount {
    static final String API = "https://api.typecast.ai", KEYS = "https://typecast.ai/developers/api";
    /** The free plan's credits a month, until Typecast says what the key's plan has (core/TypecastUsage). */
    static final int FREE = TypecastUsage.FREE;
    private static final String VOICES = "typecastVoices", VOICE = "typecastVoice", USED = "typecastUsed", MONTH = "typecastMonth", READING = "typecastReading",
        SINCE = "typecastSince", COUNTING = "typecastCounting";
    /** What 퍼레 sounds like, for Typecast's recommendations. */
    static final String WANTED = "귀엽고 밝고 상냥한 어린 캐릭터 목소리, 한국어 대화, 애니메이션 마스코트";
    private final SecretStore secrets; private final SharedPreferences settings; private final Runnable changed;
    private final ScheduledExecutorService network = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "gyeot-typecast"); t.setDaemon(true); return t; });
    volatile String notice = ""; volatile boolean busy;
    /**
     * Asking Typecast for the month's credits: when it was last asked, whether it is being asked, why the last ask failed
     * (blank when it did not) and when; version changes whenever any of it does (UsageUi.fingerprint redraws on it).
     */
    private volatile long tried, lastSent, problemAt; private volatile boolean asking; private volatile String problem = ""; volatile int version;
    /** Asks that failed in a row: the ask after speaking is tried again later each time (TypecastUsage.settleAt). */
    private volatile int failures;
    /** Typecast's last answer (core/TypecastUsage.Reading), read from the settings once. */
    private volatile TypecastUsage.Reading reading; private volatile boolean loaded;
    /** The ask after speaking, once Typecast has counted the last sentence (TypecastUsage.settleAt). */
    private java.util.concurrent.ScheduledFuture<?> settle;
    /** What was sent in the last few minutes, {when, credits}: an ask right after may not see it yet (TypecastUsage.unsettled). */
    private final java.util.ArrayDeque<long[]> recent = new java.util.ArrayDeque<>();
    TypecastAccount(SecretStore secrets, SharedPreferences settings, Runnable changed) {
        this.secrets = secrets; this.settings = settings; this.changed = changed;
        // The day this phone began counting what it sends (TypecastUsage.since): from then on every request is counted.
        if (!settings.contains(COUNTING)) settings.edit().putString(COUNTING, java.time.LocalDate.now().toString()).apply();
    }
    /** How Typecast is asked for this key's month (GET /v1/users/me/subscription, core/TypecastUsage); replaced in tests. */
    interface Subscription { String read(String key) throws Exception; }
    static volatile Subscription subscription = TypecastAccount::subscription;
    /** The time asks, sends and the row's "3분 전" are measured by (ms); replaced in tests. */
    static volatile java.util.function.LongSupplier clock = System::currentTimeMillis;
    static long now() { return clock.getAsLong(); }
    /** When the ask after speaking is planned (clock ms), -1 for none. */
    volatile long settleWhen = -1;

    boolean connected() { return secrets.has(SecretStore.TYPECAST); }
    String key() { try { return secrets.get(SecretStore.TYPECAST); } catch (Exception e) { return ""; } }
    /** When a connection to Typecast was last opened ahead (uptime ms), for warm(). */
    private static volatile long warmAt;
    /**
     * Opens the connection to Typecast ahead (its month's usage: free) while the user speaks, so 퍼레's first sentence of the
     * answer does not wait for a TLS handshake (the stream keeps the connection: BuddyVoice). At most once in two minutes; any
     * thread; nothing without a key.
     */
    void warm() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - warmAt < 120_000 || !connected()) return;
        warmAt = now;
        Thread t = new Thread(() -> {
            String k = key(); if (k == null || k.isBlank()) { warmAt = 0; return; }
            try (OpenAiAccount.Http.Exchange r = OpenAiAccount.Http.open("GET", API + TypecastUsage.PATH, Map.of("X-API-KEY", k, "Accept", "application/json"), null, 8_000, null, true)) {
                OpenAiAccount.Http.read(r.body, 64 * 1024);
            } catch (Exception cold) { warmAt = 0; }
        }, "gyeot-typecast-warm");
        t.setDaemon(true); t.start();
    }
    /** 퍼레's voice: {id, name, model, emotions, age, gender, preview}; empty before a key. */
    JSONObject voice() { try { return new JSONObject(settings.getString(VOICE, "{}")); } catch (Exception e) { return new JSONObject(); } }
    /** The voices kept to choose from, best first. */
    JSONArray candidates() { try { return new JSONArray(settings.getString(VOICES, "[]")); } catch (Exception e) { return new JSONArray(); } }
    void choose(JSONObject voice) { if (voice != null && !voice.optString("id").isBlank()) { settings.edit().putString(VOICE, voice.toString()).apply(); changed.run(); } }
    /** Credits the app itself sent since the last 26th (Typecast fills them again on the 26th: core/TypecastCycle). */
    int own() { return dev.jun.gyeot.core.TypecastCycle.current(settings.getString(MONTH, ""), java.time.LocalDate.now()) ? settings.getInt(USED, 0) : 0; }
    /** Since when the phone's own count of this month runs; null when an earlier version began it (TypecastUsage.since). */
    java.time.LocalDate since(java.time.LocalDate day) { return TypecastUsage.since(settings.getString(MONTH, ""), settings.getString(SINCE, ""), settings.getString(COUNTING, ""), day); }
    /** Typecast's last answer, or null. */
    TypecastUsage.Reading reading() {
        if (!loaded) { reading = TypecastUsage.Reading.of(settings.getString(READING, "")); loaded = true; }
        return reading;
    }
    /** The month's credits as shown and checked: Typecast's number plus what was sent after asking, else the app's own count. */
    TypecastUsage.Shown shown() { return TypecastUsage.shown(reading(), own(), java.time.LocalDate.now()); }
    int used() { return shown().used(); }
    /** "4,179 / 15,000 크레딧". */
    String amount() { return TypecastUsage.amount(shown()); }
    /** The amount with whose number it is: "4,179 / 15,000 크레딧 · 타입캐스트 3분 전", "321 / 15,000 크레딧 · 이 폰에서 센 값". */
    String brief() { return TypecastUsage.brief(shown(), now()); }
    /** The row's line under it: when they fill again, whose number it is and since when, and why Typecast was not asked. */
    String detail(java.time.LocalDate day) { return TypecastUsage.detail(TypecastUsage.shown(reading(), own(), day), day, now(), asking, problem, problemAt, since(day)); }
    /** Why the last ask failed, blank when it did not. */
    String problem() { return problem; }
    /** Credits sent to Typecast (its answer came: a 2xx), counted when they are spent; Typecast is asked once it has counted them. */
    synchronized void count(int credits) {
        java.time.LocalDate today = java.time.LocalDate.now();
        int before = own(); java.time.LocalDate from = since(today);
        SharedPreferences.Editor e = settings.edit().putString(MONTH, dev.jun.gyeot.core.TypecastCycle.key(today)).putInt(USED, before + Math.max(0, credits));
        (from == null ? e.remove(SINCE) : e.putString(SINCE, from.toString())).apply();
        lastSent = now(); version++;
        recent.addLast(new long[]{lastSent, Math.max(0, credits)});
        while (!recent.isEmpty() && recent.peekFirst()[0] <= lastSent - TypecastUsage.SETTLE_MS) recent.removeFirst();
        settleLater();
    }
    /** "12월 26일": when the credits fill again. */
    String renews() { return dev.jun.gyeot.core.TypecastCycle.renewsWords(java.time.LocalDate.now()); }
    /** Whether this many more credits still fit in the month's (Typecast's number); when not, Typecast is asked again (a minute apart). */
    boolean fits(int credits) {
        boolean fits = shown().fits(credits);
        if (!fits) refresh(false);
        return fits;
    }
    /** Typecast refused speech: 402 is its "not enough credits", so its own number is asked (a minute apart) and shown. */
    void refused(int status) { if (status == 402) refresh(false); }
    /**
     * Asks Typecast for the month's credits on its own thread: unless forced (준 tapped the row or 지금 다시 확인), at most once
     * a minute. What it says is kept with the app's own count at that moment, so what is sent after it is added to it.
     */
    void refresh(boolean force) {
        if (!connected()) return;
        long now = now();
        synchronized (this) {
            if (asking || !TypecastUsage.due(tried, now, force)) return;
            asking = true; tried = now;
        }
        version++;
        try { network.execute(this::ask); } catch (java.util.concurrent.RejectedExecutionException stopped) { asking = false; }
    }
    private void ask() {
        try {
            String key = key(); long at = now(); int base;
            // What was sent just before may not be in Typecast's answer yet: it stays added until the ask after it settles.
            synchronized (this) { base = own() - TypecastUsage.unsettled(recent, at); }
            TypecastUsage.Reading r = TypecastUsage.parse(subscription.read(key), at, java.time.LocalDate.now(), base);
            settings.edit().putString(READING, r.json().toString()).apply();
            reading = r; loaded = true; problem = ""; failures = 0;
        } catch (java.io.IOException offline) { problem = "연결하지 못했어요"; problemAt = now(); failures++; }
        catch (Exception refused) { problem = refused.getMessage() == null || refused.getMessage().isBlank() ? "답을 받지 못했어요" : refused.getMessage(); problemAt = now(); failures++; }
        finally { asking = false; version++; settleLater(); changed.run(); }
    }
    /** When Typecast's kept answer was asked, 0 for none. */
    private long answered() { TypecastUsage.Reading r = reading(); return r == null ? 0 : r.at(); }
    /**
     * Plans the ask after speaking (TypecastUsage.settleAt): one at a time (a later sentence moves it later), never within a
     * minute of the last ask; none once Typecast answered after the last sentences settled. After every ask it is planned
     * again, so an ask that came too early or failed leaves the next one planned.
     */
    private synchronized void settleLater() {
        if (settle != null) settle.cancel(false);
        settle = null; settleWhen = -1;
        if (!connected()) return;
        long when = TypecastUsage.settleAt(lastSent, answered(), tried, failures);
        if (when < 0) return;
        settleWhen = when;
        try { settle = network.schedule(this::settleNow, Math.max(0, when - now()), TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.RejectedExecutionException stopped) { settle = null; settleWhen = -1; }
    }
    /** The planned ask: asked when it is time (its end plans the next, if any), else planned again for then. */
    void settleNow() {
        long when; synchronized (this) { when = TypecastUsage.settleAt(lastSent, answered(), tried, failures); }
        if (when < 0) { synchronized (this) { settleWhen = -1; } return; }
        if (when > now()) settleLater(); else refresh(false);
    }
    /** Typecast's answer for this key's month (sent only to api.typecast.ai); why not, in words, when it does not answer. */
    static String subscription(String key) throws Exception {
        if (key == null || key.isBlank()) throw new IllegalStateException("저장된 키를 읽지 못했어요");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", API + TypecastUsage.PATH, Map.of("X-API-KEY", key, "Accept", "application/json"), null, 15_000, null)) {
            String body = OpenAiAccount.Http.read(response.body, 64 * 1024);
            if (response.status >= 300) throw new IllegalStateException(TypecastUsage.refused(response.status));
            return body;
        }
    }

    /** Checks a pasted key with Typecast's voice list, then keeps it and chooses 퍼레's voice; says why when it does not. */
    void save(String value) {
        String key = value == null ? "" : value.strip();
        if (key.isEmpty() || key.contains(" ") || key.length() < 16) { notice("키 형식을 확인해 주세요. 타입캐스트 API 콘솔의 키를 붙여 넣어요."); return; }
        busy = true; notice("키를 확인하고 퍼레 목소리를 고르는 중이에요…");
        network.execute(() -> {
            try { JSONArray picked = pick(key); secrets.put(SecretStore.TYPECAST, key); keep(picked); forgetReading(); notice(""); refresh(true); }
            catch (Exception e) { notice(e.getMessage() == null ? "키를 확인하지 못했어요." : e.getMessage()); }
            finally { busy = false; changed.run(); }
        });
    }
    /** 다시 고르기: the voices asked again with the saved key. */
    void check() {
        if (!connected()) return;
        busy = true; notice("타입캐스트에 연결해 보는 중이에요…");
        network.execute(() -> {
            try { JSONArray picked = pick(key()); keep(picked); notice("연결돼요 · 목소리 후보 " + picked.length() + "개"); }
            catch (Exception e) { notice(e.getMessage() == null ? "연결하지 못했어요." : e.getMessage()); }
            finally { busy = false; changed.run(); }
        });
    }
    void remove() {
        try { secrets.put(SecretStore.TYPECAST, ""); } catch (Exception ignored) {}
        settings.edit().remove(VOICES).remove(VOICE).apply(); forgetReading(); settleLater(); notice("");
    }
    /** Another key may be another account: its answer is asked again. */
    private void forgetReading() { settings.edit().remove(READING).apply(); reading = null; loaded = true; problem = ""; tried = 0; failures = 0; version++; }
    /** The candidates kept; the chosen voice stays when it is still among them, else the best is taken. */
    private void keep(JSONArray picked) {
        String now = voice().optString("id"); JSONObject chosen = null;
        for (int i = 0; i < picked.length(); i++) if (picked.optJSONObject(i).optString("id").equals(now)) chosen = picked.optJSONObject(i);
        if (chosen == null && picked.length() > 0) chosen = picked.optJSONObject(0);
        SharedPreferences.Editor e = settings.edit().putString(VOICES, picked.toString());
        if (chosen != null) e.putString(VOICE, chosen.toString());
        e.apply();
    }
    private void notice(String value) { notice = value; changed.run(); }

    /** The cute voices for 퍼레, best first (at most eight): recommended ones that pass the checks, then the best of the list. */
    static JSONArray pick(String key) throws Exception {
        JSONArray all = new JSONArray(get(key, "/v3/voices", 4 * 1024 * 1024));
        JSONArray recommended = new JSONArray();
        try { recommended = new JSONArray(get(key, "/v1/voices/recommendations?count=10&query=" + URLEncoder.encode(WANTED, StandardCharsets.UTF_8.name()), 256 * 1024)); }
        catch (Exception unavailable) { /* the list alone decides */ }
        java.util.Map<String, Double> boost = new java.util.HashMap<>();
        for (int i = 0; i < recommended.length(); i++) { JSONObject r = recommended.optJSONObject(i); if (r != null) boost.put(r.optString("voice_id"), 6.0 * Math.max(0.3, r.optDouble("score", .5))); }
        java.util.List<JSONObject> scored = new java.util.ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject v = all.optJSONObject(i); if (v == null || !"original".equals(v.optString("voice_type", "original"))) continue;
            JSONObject model = best(v.optJSONArray("models")); if (model == null) continue;
            double score = cute(v, model) + boost.getOrDefault(v.optString("voice_id"), 0.0);
            JSONObject name = v.optJSONObject("voice_name");
            JSONArray emotions = model.optJSONArray("emotions");
            scored.add(new JSONObject().put("id", v.optString("voice_id")).put("name", name == null ? v.optString("voice_name") : name.optString("kor", name.optString("eng")))
                .put("model", model.optString("version")).put("emotions", emotions == null ? new JSONArray() : emotions)
                .put("age", v.optString("age")).put("gender", v.optString("gender")).put("preview", v.optString("preview_url")).put("score", score));
        }
        if (scored.isEmpty()) throw new IllegalStateException("타입캐스트에서 쓸 수 있는 목소리를 찾지 못했어요.");
        scored.sort((a, b) -> Double.compare(b.optDouble("score"), a.optDouble("score")));
        JSONArray out = new JSONArray();
        for (int i = 0; i < scored.size() && out.length() < 8; i++) out.put(scored.get(i));
        return out;
    }
    /** How well a voice fits 퍼레: young, for anime/games/conversation, able to sound happy. */
    private static double cute(JSONObject v, JSONObject model) {
        double s = switch (v.optString("age")) { case "child" -> 5; case "teenager" -> 4; case "young_adult" -> 1.5; default -> 0; };
        JSONArray uses = v.optJSONArray("use_cases");
        for (int i = 0; uses != null && i < uses.length(); i++) switch (uses.optString(i)) { case "Anime" -> s += 2.5; case "Game" -> s += 1; case "Conversational" -> s += 1.5; default -> {} }
        if ("female".equals(v.optString("gender"))) s += .5;
        JSONArray emotions = model.optJSONArray("emotions");
        for (int i = 0; emotions != null && i < emotions.length(); i++) if ("happy".equals(emotions.optString(i)) || "toneup".equals(emotions.optString(i))) { s += 1; break; }
        return s;
    }
    /** The newest model the voice speaks with. */
    private static JSONObject best(JSONArray models) {
        String[] order = {"ssfm-v31", "ssfm-v30", "ssfm-v21"};
        for (String want : order) for (int i = 0; models != null && i < models.length(); i++) { JSONObject m = models.optJSONObject(i); if (m != null && want.equals(m.optString("version"))) return m; }
        return models != null && models.length() > 0 ? models.optJSONObject(0) : null;
    }
    static String get(String key, String path, int limit) throws Exception {
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", API + path, Map.of("X-API-KEY", key, "Accept", "application/json"), null, 20_000, null)) {
            String body = OpenAiAccount.Http.read(response.body, limit);
            if (response.status == 401 || response.status == 403) throw new IllegalStateException("타입캐스트가 이 키를 받지 않았어요. 키를 다시 확인해 주세요.");
            if (response.status >= 300) throw new IllegalStateException("타입캐스트에 연결하지 못했어요 (HTTP " + response.status + ").");
            return body;
        }
    }
}
