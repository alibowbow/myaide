package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.DirectHttps;
import dev.jun.gyeot.core.Net;
import dev.jun.gyeot.core.OpenAiLoopback;
import dev.jun.gyeot.core.OpenAiProtocol;
import dev.jun.gyeot.core.PhoneFormats;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.RequestAbort;
import dev.jun.gyeot.core.GptSpeed;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HttpsURLConnection;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * An OpenAI connection. Two of them, two AIs, as Gemini (its API key) and Antigravity (a Google sign-in) are two (준: "구독으로
 * 쓰는것과 api로 쓰는건 구분해줘 / 제미나이 api와 안티그래비티 구분하듯이"): ChatGPT (WorkBook.CHATGPT, store.openai) is "Sign in
 * with ChatGPT", the user's plan pays; OpenAI API (WorkBook.OPENAI, store.openaiApi, api) is an API key paid on the OpenAI Platform
 * account (SecretStore.OPENAI_API), with its own models, levels and settings under the "openaiApi" prefix. A ChatGPT connection
 * made with a key before the split (mode "key") still reads until AppStore moves it over once. Credentials live encrypted in
 * SecretStore; network work runs on a private thread, never the main thread.
 */
final class OpenAiAccount {
    private static final long LOGIN_TIMEOUT_MS = 10 * 60_000L;
    private final Context context;
    private final SecretStore secrets;
    private final SharedPreferences settings;
    private final PhoneFormats phoneFormats;
    private final PhoneFormats workFormats;
    private volatile long phoneSocketRetryAt;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network;
    private final Object signInLock = new Object();
    private volatile JSONObject provider;
    /** The current sign-in attempt; a cancelled attempt's cleanup must not touch a newer one. */
    private volatile Thread login;
    private volatile OpenAiLoopback loopback;
    /** Cached describe() result; settings refresh often, and reading it means a Keystore decryption. */
    private volatile JSONObject described;
    /** Progress or problem of the latest sign-in, shown in settings; empty when there is nothing to say. */
    volatile String notice = "";
    volatile boolean signingIn;
    private final Object modelsLock = new Object();
    private final Object modelSelectionLock = new Object();
    private volatile boolean modelsRefreshing;
    private volatile String modelsError = "";
    private long modelsAttemptAt;
    private boolean modelsRefreshAgain;
    /** The account's model list is read again once a day (ModelWatch.DAY); 목록 새로고침 reads it at once. */
    private static final long MODELS_TTL_MS = dev.jun.gyeot.core.ModelWatch.DAY, MODELS_RETRY_MS = 60_000L;

    /** OpenAI API (an API key, paid), not ChatGPT (a plan sign-in). */
    final boolean api;
    /** Where its credential is (SecretStore) and what its settings start with. */
    private final String secret, prefix;
    private String key(String name) { return prefix + name; }
    OpenAiAccount(Context context, SecretStore secrets, SharedPreferences settings, Runnable changed) { this(context, secrets, settings, changed, false); }
    OpenAiAccount(Context context, SecretStore secrets, SharedPreferences settings, Runnable changed, boolean api) {
        this.context = context.getApplicationContext(); this.secrets = secrets; this.settings = settings; this.changed = changed;
        this.api = api; secret = api ? SecretStore.OPENAI_API : SecretStore.OPENAI; prefix = api ? "openaiApi" : "openai";
        network = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, api ? "gyeot-openai-api" : "gyeot-openai"); t.setDaemon(true); return t; });
        phoneFormats = new PhoneFormats(settings.getString(key("PhoneFormats"), "{}"));
        workFormats = new PhoneFormats(settings.getString(key("WorkFormats"), "{}"));
        if (!api && settings.contains("reasoningEffort")) {
            Reasoning.Selections selections = reasoningSelections();
            selections.migrate(model(), settings.getString("reasoningEffort", ""), reasoningProfile(model()));
            settings.edit().putString(key("Reasoning"), selections.serialize()).remove("reasoningEffort").apply();
        }
    }
    boolean connected() { return secrets.has(secret); }
    /** Its name on screens: "ChatGPT" or "OpenAI API". */
    String name() { return api ? "OpenAI API" : "ChatGPT"; }
    boolean phonePlans(String model) { return phoneFormats.plans(model); }
    long phoneFormatGeneration() { return phoneFormats.generation(); }
    boolean phoneSocketAllowed() { long retry = phoneSocketRetryAt; return retry == 0 || System.nanoTime() - retry >= 0; }
    synchronized void phoneSocketUnavailable(long generation) {
        if (generation == phoneFormats.generation()) phoneSocketRetryAt = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(10);
    }
    synchronized void rememberPhonePlans(String model, long generation) {
        if (phoneFormats.rememberPlans(model, generation)) settings.edit().putString(key("PhoneFormats"), phoneFormats.serialize()).apply();
    }
    boolean workPlans(String model) { return workFormats.plans(model); }
    long workFormatGeneration() { return workFormats.generation(); }
    synchronized void rememberWorkPlans(String model, long generation) {
        if (workFormats.rememberPlans(model, generation)) settings.edit().putString(key("WorkFormats"), workFormats.serialize()).apply();
    }
    private void resetPhoneFormats() {
        phoneFormats.reset(); workFormats.reset(); phoneSocketRetryAt = 0;
        modelsError = ""; synchronized (modelsLock) { modelsAttemptAt = 0; }
        settings.edit().remove(key("Models")).remove(key("ModelsAt")).remove(key("ModelsEpoch")).remove(key("ModelsDiagnostics")).remove(key("ModelsDiagnosticsEpoch")).remove(key("PhoneFormats")).remove(key("WorkFormats")).putString(api ? key("SpeedConsentEpoch") : "speedConsentEpoch", java.util.UUID.randomUUID().toString()).apply();
    }
    /** The saved choice; a retired one (GPT-5.6 or older, core/ModelIds) reads as its successor. */
    String model() {
        String saved = settings.getString(key("Model"), ""), id = dev.jun.gyeot.core.ModelIds.current(dev.jun.gyeot.core.WorkBook.CHATGPT, saved);
        // A voice model saved here (gpt-live-1.1, which a list once offered) answers no text: the first text model of the list does.
        if (id.isEmpty() && !saved.isEmpty()) { JSONArray listed = models(); JSONObject first = listed.length() == 0 ? null : listed.optJSONObject(0); return first == null ? "" : first.optString("id"); }
        return id;
    }
    void model(String id) { synchronized (modelSelectionLock) { settings.edit().putString(key("Model"), id).apply(); } changed.run(); }
    /** The saved catalog, without GPT-5.6 and older, which no picker offers (core/ModelIds); a list saved by an older version may still hold them. */
    JSONArray models() {
        JSONArray saved; try { saved = new JSONArray(settings.getString(key("Models"), "[]")); } catch (Exception e) { return new JSONArray(); }
        JSONArray result = new JSONArray();
        for (int i = 0; i < saved.length(); i++) { JSONObject item = saved.optJSONObject(i); if (item == null || !dev.jun.gyeot.core.ModelIds.gptUnlisted(item.optString("id"))) result.put(saved.opt(i)); }
        return result;
    }
    private Reasoning.Selections reasoningSelections() { return new Reasoning.Selections(settings.getString(key("Reasoning"), "{}")); }
    Reasoning.Profile reasoningProfile(String model) { return Reasoning.profile(model, models()); }
    String speedEpoch() { return settings.getString(api ? key("SpeedConsentEpoch") : "speedConsentEpoch", "initial"); }
    String speed(String model) {
        if (!speedEpoch().equals(settings.getString(key("SpeedEpoch.") + model, ""))) return "standard";
        return GptSpeed.normalize(settings.getString(key("Speed.") + model, "standard"));
    }
    void speed(String model, String value) {
        if (!model.equals(model())) return;
        String speed = GptSpeed.normalize(value);
        if ("fast".equals(speed) && !GptSpeed.supported(describe().optString("mode"), model, models()))
            throw new IllegalArgumentException("이 연결과 모델에서 Fast 지원을 확인하지 못했어요.");
        if (!settings.edit().putString(key("Speed.") + model, speed).putString(key("SpeedEpoch.") + model, speedEpoch()).commit()) throw new IllegalStateException("GPT 속도를 저장하지 못했어요.");
        changed.run();
    }
    String reasoningEffort(String model) { return reasoningSelections().get(model, reasoningProfile(model)); }
    String effectiveReasoningEffort(String model) { return reasoningProfile(model).resolve(reasoningEffort(model)); }
    /**
     * The thinking level of a phone step: the chosen one, at most 낮음 (a phone step waits on it with the screen still; 2026-12-08
     * 19:00, "이더리움 차트 띄워줘" over TradingView: the job's GPT thought 25–35 s on one step and 준 stopped it twice).
     */
    String phoneEffort(String model) { return dev.jun.gyeot.core.Reasoning.atMostLow(effectiveReasoningEffort(model), reasoningProfile(model).efforts); }
    void reasoningEffort(String model, String effort) {
        // Ignore an old spinner's callback after its model was replaced.
        if (!model.equals(model())) return;
        Reasoning.Selections selections = reasoningSelections(); selections.set(model, effort, reasoningProfile(model));
        settings.edit().putString(key("Reasoning"), selections.serialize()).apply(); changed.run();
    }
    /** "chatgpt", "key" or "" with the account label for settings. */
    /** Never takes the credential lock, which a token refresh can hold across a network call; safe on the main thread. */
    JSONObject describe() {
        JSONObject cached = described;
        if (cached != null) return cached;
        return described = describeStored();
    }
    private JSONObject describeStored() {
        try {
            JSONObject stored = load();
            if (stored == null) return obj("mode", "", "label", "");
            return stored.optString("mode").equals("key") ? obj("mode", "key", "label", "API 키 " + mask(stored.optString("apiKey")))
                : obj("mode", "chatgpt", "label", stored.optString("email", stored.optString("name")), "plan", OpenAiProtocol.hasPlanScope(stored.optString("scope")));
        } catch (Exception e) { return obj("mode", "", "label", "", "error", "저장된 " + name() + " 연결 정보를 읽지 못했어요. 다시 연결해 주세요."); }
    }
    private static String mask(String key) { return key.length() <= 8 ? "••••" : key.substring(0, 3) + "…" + key.substring(key.length() - 4); }
    /** OpenAI API keeps the bare key (as 0.4.770 saved it beside the sign-in); ChatGPT its sign-in (or an old key) as JSON. */
    private JSONObject load() throws Exception {
        String raw = secrets.get(secret);
        if (raw.isBlank()) return null;
        return api ? obj("mode", "key", "apiKey", raw.strip()) : new JSONObject(raw);
    }
    private void save(JSONObject value) throws Exception { described = null; secrets.put(secret, api ? value.optString("apiKey") : value.toString()); }
    private void notice(String value) { notice = value; changed.run(); }

    // ── Sign in with ChatGPT ──────────────────────────────────────────────

    /** Opens the browser for sign-in and finishes in the background when the loopback redirect arrives. */
    void signIn() {
        if (api) return;
        Thread attempt;
        synchronized (signInLock) {
            cancelSignIn();
            signingIn = true; notice("브라우저에서 ChatGPT 로그인을 마쳐 주세요. 끝나면 " + Brand.EURO + " 돌아오세요.");
            // Its own thread: waiting up to ten minutes for the browser must not hold up model or revocation requests.
            attempt = new Thread(this::runSignIn, "gyeot-openai-signin"); attempt.setDaemon(true); login = attempt;
        }
        attempt.start();
    }
    private void runSignIn() {
        Thread self = Thread.currentThread();
        try (OpenAiLoopback server = new OpenAiLoopback()) {
            synchronized (signInLock) { if (login != self) return; loopback = server; }
            JSONObject endpoints = provider();
            String state = OpenAiProtocol.randomValue(), nonce = OpenAiProtocol.randomValue(), verifier = OpenAiProtocol.randomValue();
            String saved = settings.getString("openaiClientId", ""), hint = describe().optString("label");
            String url = OpenAiProtocol.authorizeUrl(endpoints.getString("authorization_endpoint"), saved, server.redirectUri, state, nonce, verifier, Brand.NAME, hint.contains("@") ? hint : null);
            main.post(() -> { if (login == self) open(url); });
            OpenAiProtocol.Callback callback = OpenAiProtocol.callback(server.await(state, LOGIN_TIMEOUT_MS), saved.isBlank() ? null : saved);
            // Keep the registration even if the one-time code exchange fails, so a retry does not register the app again.
            settings.edit().putString("openaiClientId", callback.clientId).apply();
            Http.Response response = Http.send("POST", endpoints.getString("token_endpoint"), "application/x-www-form-urlencoded",
                OpenAiProtocol.codeExchange(callback.clientId, callback.code, verifier, server.redirectUri), null, 30_000);
            JSONObject data = response.json();
            if (response.status >= 300) throw new IllegalStateException(OpenAiProtocol.explain(response.status, OpenAiProtocol.message(data, "")));
            long now = System.currentTimeMillis();
            JSONObject tokens = OpenAiProtocol.tokens(data, null, now, false);
            JSONObject who = OpenAiProtocol.identity(data.optString("id_token"), callback.clientId, nonce, now / 1000);
            // Only the current attempt saves: one cancelled or replaced meanwhile (로그인 취소, 연결 해제, a new sign-in), whose
            // code exchange could not be interrupted, must not sign the account back in.
            synchronized (signInLock) {
                if (login != self) return;
                synchronized (this) {
                    tokens.put("mode", "chatgpt").put("clientId", callback.clientId).put("sub", who.optString("sub")).put("email", who.optString("email")).put("name", who.optString("name"));
                    resetPhoneFormats();
                    save(tokens);
                }
            }
            notice(OpenAiProtocol.hasPlanScope(tokens.optString("scope")) ? "" : "로그인은 됐지만 ‘ChatGPT 플랜 사용’을 허용하지 않아 모델을 쓸 수 없어요. 다시 로그인해서 허용해 주세요.");
            refreshModels();
        } catch (Exception error) {
            if (login == self) notice(Net.explain(error));
        } finally {
            synchronized (signInLock) { if (login == self) { login = null; loopback = null; signingIn = false; } }
            changed.run();
        }
    }
    void cancelSignIn() {
        synchronized (signInLock) {
            OpenAiLoopback server = loopback; if (server != null) server.close();
            // The attempt's own "finish in the browser" notice goes with it; an earlier attempt's error stays.
            if (login != null) { login.interrupt(); notice = ""; }
            login = null; loopback = null; signingIn = false;
        }
    }
    private void open(String url) {
        try { context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { cancelSignIn(); notice("브라우저를 열지 못했어요. 기본 브라우저 설정을 확인해 주세요."); }
    }
    private JSONObject provider() throws Exception {
        JSONObject cached = provider;
        if (cached != null) return cached;
        Http.Response response = Http.send("GET", OpenAiProtocol.ISSUER + "/.well-known/openid-configuration", null, null, null, 20_000);
        if (response.status != 200) throw new IllegalStateException("ChatGPT 로그인 설정을 불러오지 못했어요 (" + response.status + ").");
        return provider = OpenAiProtocol.discovery(response.json());
    }

    // ── Credentials for requests ──────────────────────────────────────────

    // ── OpenAI API's key (SecretStore.OPENAI_API) ─────────────────────────────

    /** A key is being checked with OpenAI before it is kept. */
    volatile boolean keyBusy;
    /** The key as settings show it ("sk-…abcd"), kept when it was saved so the screen decrypts nothing. */
    String keyShown() { return settings.getString(key("Shown"), connected() ? "저장됨" : ""); }
    /**
     * OpenAI API: keeps a key after OpenAI was asked whether it knows it (its model list, no charge; GptDecisions.checker): one it
     * refuses is not kept; one that could not be asked (no network) is kept and notice says so. Then its model list is read.
     */
    void saveKey(String key) {
        if (!api) throw new IllegalStateException("ChatGPT는 구독 로그인으로 연결해요. API 키는 OpenAI API에 넣어 주세요.");
        String value = key == null ? "" : key.strip();
        if (!dev.jun.gyeot.core.OpenAiDecisions.keyShape(value)) throw new IllegalArgumentException("OpenAI API 키 형식을 확인해 주세요 (sk-로 시작).");
        keyBusy = true; notice = "OpenAI에 키를 확인하는 중이에요…"; changed.run();
        network.execute(() -> {
            boolean saved = false;
            try {
                Boolean known = GptDecisions.checker.apply(value);
                if (Boolean.FALSE.equals(known)) { notice = "OpenAI가 이 키를 받지 않았어요 · 저장하지 않았어요"; return; }
                synchronized (this) { resetPhoneFormats(); save(obj("mode", "key", "apiKey", value)); }
                settings.edit().putString(key("Shown"), dev.jun.gyeot.core.OpenAiDecisions.masked(value)).apply();
                notice = known == null ? "저장했어요 · 지금은 OpenAI에 확인하지 못했어요" : "저장했어요";
                saved = true;
            } catch (Exception failed) { notice = "키를 저장하지 못했어요"; }
            finally { keyBusy = false; main.post(changed); }
            if (saved) refreshModels();
        });
    }
    /**
     * The key a ChatGPT connection was made with before the split, taken out of it so OpenAI API can have it (AppStore, once);
     * "" when it is a sign-in or nothing. The model and levels chosen with it go along.
     */
    synchronized String takeOldKey() {
        if (api) return "";
        try {
            JSONObject stored = load();
            if (stored == null || !"key".equals(stored.optString("mode"))) return "";
            String old = stored.optString("apiKey").strip();
            described = null; secrets.put(secret, ""); resetPhoneFormats();
            return old;
        } catch (Exception unreadable) { return ""; }
    }
    /** OpenAI API takes a key moved from the ChatGPT connection, with the model and levels chosen there, unless it has one. */
    synchronized void takeOver(String old, String model, String levels) {
        if (!api || old == null || old.isBlank() || connected()) return;
        try {
            save(obj("mode", "key", "apiKey", old));
            SharedPreferences.Editor edit = settings.edit().putString(key("Shown"), dev.jun.gyeot.core.OpenAiDecisions.masked(old));
            if (model != null && !model.isBlank()) edit.putString(key("Model"), model);
            if (levels != null && !levels.isBlank()) edit.putString(key("Reasoning"), levels);
            edit.apply();
            notice = "ChatGPT에 넣었던 API 키를 여기로 옮겼어요";
        } catch (Exception failed) { notice = "ChatGPT에 넣었던 API 키를 옮기지 못했어요 · 다시 넣어 주세요"; }
    }
    /** Bearer token for one request, refreshing a ChatGPT token first when it is about to expire. Call off the main thread. */
    synchronized String bearer() throws Exception {
        JSONObject stored = load();
        if (stored == null) throw new IllegalStateException(api ? "설정 → OpenAI API에서 API 키를 먼저 넣어 주세요." : "설정에서 ChatGPT를 먼저 연결해 주세요.");
        if (stored.optString("mode").equals("key")) return stored.getString("apiKey");
        if (!OpenAiProtocol.hasPlanScope(stored.optString("scope"))) throw new IllegalStateException("ChatGPT 플랜 사용 권한이 없어요. 설정에서 다시 로그인해 허용해 주세요.");
        long now = System.currentTimeMillis();
        if (OpenAiProtocol.shouldRefresh(stored, now)) stored = refresh(stored);
        else if (stored.optLong("expiresAt") <= now) throw new IllegalStateException("ChatGPT 연결을 아직 갱신할 수 없어요. 잠시 후 다시 시도해 주세요.");
        return stored.getString("accessToken");
    }
    boolean usesPlan() { return describe().optString("mode").equals("chatgpt"); }
    /** When this connection was last opened ahead or kept by a request (uptime ms), for warm(). */
    private volatile long warmAt;
    /**
     * Opens the connection to OpenAI ahead while 퍼레 is spoken to (its model list: free), a sign-in's token renewed first when it
     * is due, so the answer's request has neither a TLS handshake nor a renewal to wait for. Not again within WARM_MS of the last
     * (used(): a kept request's connection is still open). Any thread; does its work on its own.
     */
    void warm() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - warmAt < WARM_MS) return;
        warmAt = now;
        Thread t = new Thread(() -> {
            try {
                String token = bearer();
                try (Http.Exchange r = Http.open("GET", OpenAiProtocol.MODELS, Map.of("Authorization", "Bearer " + token, "Accept", "application/json"), null, 8_000, null, true)) {
                    Http.read(r.body, 4 * 1024 * 1024);
                }
            } catch (Exception cold) { warmAt = 0; }
        }, "gyeot-openai-warm");
        t.setDaemon(true); t.start();
    }
    /** A kept request just ended on this connection (BuddyTalk): no warm() needed for a while. */
    void used() { warmAt = android.os.SystemClock.uptimeMillis(); }
    static final long WARM_MS = 45_000;
    /**
     * Hosted tools this kind of connection said it does not support ("code_interpreter", "image_generation", "mcp"): a ChatGPT
     * plan takes only web search and the app's own functions. Not offered again for a week, per sign-in kind, so a request does
     * not fail first every time and OpenAI adding one gets tried again.
     */
    boolean refused(String tool) {
        try { return System.currentTimeMillis() - new JSONObject(settings.getString(refusalKey(), "{}")).optLong(tool) < REFUSAL_MS; } catch (Exception e) { return false; }
    }
    void refuse(String tool) {
        JSONObject refusals; try { refusals = new JSONObject(settings.getString(refusalKey(), "{}")); } catch (Exception e) { refusals = new JSONObject(); }
        try { refusals.put(tool, System.currentTimeMillis()); } catch (Exception ignored) {}
        settings.edit().putString(refusalKey(), refusals.toString()).apply(); changed.run();
    }
    private String refusalKey() { return key("RefusedTools:") + (usesPlan() ? "plan" : "key"); }
    private static final long REFUSAL_MS = 7L * 24 * 60 * 60 * 1000;
    /** Forces the next bearer() to refresh, after the API rejected an apparently valid token. */
    synchronized void expire() throws Exception {
        JSONObject stored = load();
        if (stored != null && stored.optString("mode").equals("chatgpt")) { stored.put("expiresAt", 0).put("earliestRefreshAt", 0); save(stored); }
    }
    private JSONObject refresh(JSONObject stored) throws Exception {
        JSONObject endpoints = provider();
        Http.Response response = Http.send("POST", endpoints.getString("token_endpoint"), "application/x-www-form-urlencoded",
            OpenAiProtocol.refreshRequest(stored.getString("clientId"), stored.optString("refreshToken")), null, 30_000);
        JSONObject data = response.json();
        if (response.status >= 300) {
            String detail = OpenAiProtocol.message(data, "");
            if (response.status == 400 || response.status == 401) notice("ChatGPT 연결이 만료됐어요. 설정에서 다시 로그인해 주세요.");
            throw new IllegalStateException(OpenAiProtocol.explain(response.status == 400 ? 401 : response.status, detail));
        }
        long now = System.currentTimeMillis();
        JSONObject tokens = OpenAiProtocol.tokens(data, stored.optString("scope"), now, true);
        if (!data.optString("id_token").isEmpty()) {
            JSONObject who = OpenAiProtocol.identity(data.optString("id_token"), stored.getString("clientId"), null, now / 1000);
            if (!who.optString("sub").equals(stored.optString("sub"))) throw new IllegalStateException("갱신된 ChatGPT 계정이 연결된 계정과 달라요. 다시 로그인해 주세요.");
        }
        java.util.Iterator<String> keys = tokens.keys();
        while (keys.hasNext()) { String key = keys.next(); stored.put(key, tokens.get(key)); }
        // Refresh tokens rotate: persist the new one before anything else can fail.
        save(stored);
        return stored;
    }
    /** What modelsStatus says when the list is this account's own and current; settings has nothing to add then. */
    static final String MODELS_FRESH = "연결된 계정의 최신 모델 목록이에요.";
    /** A cached catalog is not a permanent entitlement list. Never replace a user's selection. */
    String modelsStatus() {
        if (modelsRefreshing) return "모델 목록 확인 중… 저장된 목록을 표시해요.";
        if (!modelsError.isBlank()) return "목록 갱신 실패 · 저장된 목록을 표시해요. " + modelsError;
        long at = settings.getLong(key("ModelsAt"), 0);
        if (at == 0 || System.currentTimeMillis() < at || System.currentTimeMillis() - at >= MODELS_TTL_MS || !speedEpoch().equals(settings.getString(key("ModelsEpoch"), "")))
            return "저장된 모델 목록이에요. 새로고침해 최신 목록을 확인해 주세요.";
        return models().length() == 0 ? "이 연결의 응답에 표시할 모델이 없어요. 다시 확인해 주세요." : MODELS_FRESH;
    }
    /** Local, allowlisted catalog evidence only; never includes credentials or raw response/error text. */
    String modelsDiagnostics() {
        String report = speedEpoch().equals(settings.getString(key("ModelsDiagnosticsEpoch"), ""))
            ? settings.getString(key("ModelsDiagnostics"), "") : "";
        String version = "";
        try { version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; } catch (Exception ignored) {}
        return "GPT 모델 목록 진단 · 앱 " + version + "\n"
            + (modelsRefreshing ? "목록 조회 중 · 아래는 마지막 완료 결과\n" : "")
            + (report.isBlank() ? "아직 이 연결의 진단 결과가 없어요. 모델 목록을 조회하면 기록돼요." : report)
            + "\n목록 표시 여부만 확인해요. 응답에 없다는 사실만으로 계정 권한이 없다고 단정할 수 없어요.\n토큰·이메일·대화·응답 원문은 포함하지 않아요. 자동 전송하지 않아요.";
    }
    private void saveModelsDiagnostics(String epoch, String mode, int status, String outcome, JSONObject body, JSONArray shown) {
        synchronized (this) {
            if (!epoch.equals(speedEpoch())) return;
            settings.edit().putString(key("ModelsDiagnostics"), dev.jun.gyeot.core.GptCatalogDiagnostics.report(mode, System.currentTimeMillis(), status, outcome, body, shown).toString())
                .putString(key("ModelsDiagnosticsEpoch"), epoch).apply();
        }
    }
    void refreshModelsIfDue() {
        long now = System.currentTimeMillis(), at = settings.getLong(key("ModelsAt"), 0);
        if (speedEpoch().equals(settings.getString(key("ModelsEpoch"), "")) && at > 0 && now >= at && now - at < MODELS_TTL_MS) return;
        requestModels(false);
    }
    /**
     * The voice models this account's list offered ({id, name}: GPT-Live and the realtime talk models, OpenAiProtocol.voiceModels),
     * for the voice pickers; empty before the list was read (the pickers then show their built-in names).
     */
    JSONArray voiceModels() {
        try { return new JSONArray(settings.getString(key("VoiceModels"), "[]")); } catch (Exception broken) { return new JSONArray(); }
    }
    void refreshModelsAsync() { requestModels(true); }
    private void requestModels(boolean force) {
        if (!connected()) return;
        synchronized (modelsLock) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (modelsRefreshing || (!force && modelsAttemptAt != 0 && now - modelsAttemptAt < MODELS_RETRY_MS)) return;
            modelsRefreshing = true; modelsAttemptAt = Math.max(1, now); modelsError = "";
        }
        changed.run();
        network.execute(this::fetchModels);
    }
    /** Called by the serialized sign-in/key-save worker as well as the explicit refresh action. */
    void refreshModels() {
        synchronized (modelsLock) { if (modelsRefreshing) { modelsRefreshAgain = true; return; } modelsRefreshing = true; modelsAttemptAt = Math.max(1, android.os.SystemClock.elapsedRealtime()); modelsError = ""; }
        changed.run(); fetchModels();
    }
    private void fetchModels() {
        String epoch = "", mode = ""; int httpStatus = 0; String outcome = "connection_error";
        try {
            String token;
            synchronized (this) { epoch = speedEpoch(); token = bearer(); mode = describe().optString("mode"); }
            Http.Response response = Http.send("GET", OpenAiProtocol.MODELS, null, null, token, 30_000);
            httpStatus = response.status; outcome = "http_error";
            if (response.status >= 300) throw new IllegalStateException("모델 목록 HTTP " + response.status);
            outcome = "invalid_shape";
            JSONObject body = response.json();
            if (body.optJSONArray("models") == null && body.optJSONArray("data") == null) throw new IllegalStateException("모델 목록 응답을 읽지 못했어요.");
            JSONArray catalog = OpenAiProtocol.models(body);
            synchronized (this) {
                if (!epoch.equals(speedEpoch())) return;
                synchronized (modelSelectionLock) {
                    String selected = model();
                    settings.edit().putString(key("Models"), catalog.toString()).putString(key("VoiceModels"), OpenAiProtocol.voiceModels(body).toString())
                        .putLong(key("ModelsAt"), System.currentTimeMillis())
                        .putString(key("ModelsEpoch"), epoch).putString(key("Model"), OpenAiProtocol.refreshedModel(selected, catalog)).apply();
                }
                modelsError = "";
                saveModelsDiagnostics(epoch, mode, httpStatus, "ok", body, catalog);
            }
        } catch (Exception error) { if (epoch.equals(speedEpoch())) { modelsError = outcome.equals("http_error") ? "서버가 목록 조회를 완료하지 못했어요 (HTTP " + httpStatus + ")."
                : outcome.equals("invalid_shape") ? "모델 목록 응답 형식을 확인하지 못했어요." : "연결 또는 네트워크 상태를 확인해 주세요."; saveModelsDiagnostics(epoch, mode, httpStatus, outcome, null, null); } }
        finally {
            boolean again;
            synchronized (modelsLock) { modelsRefreshing = false; again = modelsRefreshAgain; modelsRefreshAgain = false; }
            changed.run();
            if (again) requestModels(true);
        }
    }
    /** Removes local credentials now; a ChatGPT session is also revoked on the server when reachable. */
    void disconnect() {
        cancelSignIn();
        network.execute(() -> {
            JSONObject revoked;
            synchronized (this) {
                try { revoked = load(); } catch (Exception e) { revoked = null; }
                described = null;
                resetPhoneFormats();
                try { secrets.put(secret, ""); } catch (Exception ignored) {}
            }
            settings.edit().remove(key("Models")).remove(key("Shown")).apply(); notice(api ? "API 키를 지웠어요" : "");
            if (revoked == null || !revoked.optString("mode").equals("chatgpt") || revoked.optString("refreshToken").isEmpty()) return;
            try {
                String endpoint = provider().optString("revocation_endpoint");
                if (endpoint.isEmpty()) throw new IOException("no revocation endpoint");
                Http.Response response = Http.send("POST", endpoint, "application/x-www-form-urlencoded", OpenAiProtocol.revokeRequest(revoked.getString("clientId"), revoked.getString("refreshToken")), null, 15_000);
                if (response.status != 200) throw new IOException("revocation " + response.status);
            } catch (Exception e) { notice("이 기기의 연결 정보는 지웠지만 서버 연결 해제를 확인하지 못했어요. ChatGPT 설정에서 앱 연결을 해제해 주세요."); }
        });
    }

    // ── Plumbing ──────────────────────────────────────────────────────────

    /** Minimal HTTPS client: no redirects (a redirect could forward credentials), bounded bodies. */
    /** HTTPS for OpenAI. When the phone's resolver cannot find a host, the request goes through public DNS instead (DirectHttps). */
    static final class Http {
        static final class Response {
            final int status; final String body;
            Response(int status, String body) { this.status = status; this.body = body; }
            JSONObject json() { try { return new JSONObject(body); } catch (Exception e) { return new JSONObject(); } }
        }
        /**
         * A response head with its body still streaming; close it when done. headers are the response's own, names in lower
         * case; they are read for limit headers (core/Limits) and never logged.
         */
        static final class Exchange implements Closeable {
            final int status; final InputStream body; final Map<String, String> headers; private final Runnable end;
            Exchange(int status, InputStream body, Runnable end) { this(status, body, Map.of(), end); }
            Exchange(int status, InputStream body, Map<String, String> headers, Runnable end) { this.status = status; this.body = body; this.headers = headers == null ? Map.of() : headers; this.end = end; }
            @Override public void close() { end.run(); }
        }
        static Response send(String method, String url, String contentType, String body, String bearer, int timeoutMs) throws IOException {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Accept", "application/json");
            if (bearer != null) headers.put("Authorization", "Bearer " + bearer);
            if (body != null) headers.put("Content-Type", contentType);
            try (Exchange exchange = open(method, url, headers, body == null ? null : body.getBytes(StandardCharsets.UTF_8), timeoutMs, null)) {
                return new Response(exchange.status, read(exchange.body, 4 * 1024 * 1024));
            }
        }
        /**
         * Sends the request and returns once the response head arrives. cancel, when given, always holds an action that aborts
         * the request in flight (safe from any thread, never needed on the main thread). Nothing has been sent when the host
         * lookup fails, so retrying over public DNS cannot repeat a request.
         */
        static Exchange open(String method, String url, Map<String, String> headers, byte[] body, int timeoutMs, AtomicReference<Runnable> cancel) throws IOException {
            return open(method, url, headers, body, timeoutMs, cancel, KEEP.get());
        }
        /**
         * The requests this thread opens keep their connection for the next (kept below): 퍼레's chosen AI, one voice turn after
         * another (BuddyTalk, 준 2026-12-11 "딜레이가 ㄷㄷ": each turn opened a new TLS connection to the AI). Set and removed by
         * the one who asks.
         */
        static final ThreadLocal<Boolean> KEEP = ThreadLocal.withInitial(() -> false);
        /**
         * kept: closing the exchange after its whole body was read leaves the connection to the system's pool for the next
         * request to the same host (no disconnect), so that one needs no new TLS handshake (GroqWork, 음성조작 모드).
         */
        static Exchange open(String method, String url, Map<String, String> headers, byte[] body, int timeoutMs, AtomicReference<Runnable> cancel, boolean kept) throws IOException {
            URI target = URI.create(url);
            String host = target.getHost();
            if (!DirectHttps.preferred(host)) {
                try { return system(method, target, headers, body, timeoutMs, cancel, kept); }
                catch (UnknownHostException error) { DirectHttps.remember(host); }
            }
            DirectHttps.Response response = DirectHttps.send(method, target, headers, body, timeoutMs, HttpsURLConnection.getDefaultHostnameVerifier(), cancel);
            return new Exchange(response.status, response.body, response.headers, response::close);
        }
        private static Exchange system(String method, URI target, Map<String, String> headers, byte[] body, int timeoutMs, AtomicReference<Runnable> cancel, boolean kept) throws IOException {
            HttpURLConnection connection = (HttpURLConnection) target.toURL().openConnection();
            // The stop is in place before any network I/O. A disconnect before the connection exists does nothing, so a stop
            // that comes first (run, or marked STOPPED by its caller) is also checked before the connection starts and before the
            // request goes out.
            AtomicBoolean stopped = new AtomicBoolean();
            Runnable stop = () -> { stopped.set(true); connection.disconnect(); };
            if (!RequestAbort.register(cancel, stop)) throw DirectHttps.stopped();
            try {
                connection.setInstanceFollowRedirects(false); connection.setConnectTimeout(15_000); connection.setReadTimeout(timeoutMs);
                connection.setRequestMethod(method);
                for (Map.Entry<String, String> header : headers.entrySet()) connection.setRequestProperty(header.getKey(), header.getValue());
                if (stopped(stopped, cancel)) throw DirectHttps.stopped();
                if (body != null) { connection.setDoOutput(true); try (OutputStream output = connection.getOutputStream()) { output.write(body); } }
                if (stopped(stopped, cancel)) throw DirectHttps.stopped();
                int status = connection.getResponseCode();
                InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                Map<String, String> received = new LinkedHashMap<>();
                for (Map.Entry<String, java.util.List<String>> field : connection.getHeaderFields().entrySet())
                    if (field.getKey() != null && field.getValue() != null && !field.getValue().isEmpty()) received.put(field.getKey().toLowerCase(java.util.Locale.ROOT), String.join(", ", field.getValue()));
                InputStream stream = input == null ? InputStream.nullInputStream() : input;
                return new Exchange(status, stream, received, kept ? () -> { try { stream.close(); } catch (IOException ignored) {} } : connection::disconnect);
            } catch (IOException error) {
                connection.disconnect();
                // A stopped request never falls back to DirectHttps (open() retries only an unknown host).
                if (error instanceof UnknownHostException && stopped(stopped, cancel)) throw DirectHttps.stopped();
                throw error;
            }
        }
        /** Its stop ran, or its caller marked the request STOPPED (RequestAbort). */
        private static boolean stopped(AtomicBoolean stopped, AtomicReference<Runnable> cancel) {
            return stopped.get() || cancel != null && cancel.get() == RequestAbort.STOPPED;
        }
        static String read(InputStream input, int limit) throws IOException {
            try (InputStream stream = input) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
                while ((count = stream.read(buffer)) > 0) { if (bytes.size() + count > limit) throw new IOException("응답이 너무 커요."); bytes.write(buffer, 0, count); }
                return bytes.toString(StandardCharsets.UTF_8.name());
            }
        }
    }
}

