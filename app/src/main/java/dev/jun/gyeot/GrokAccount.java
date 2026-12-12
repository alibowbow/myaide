package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.GrokOAuth;
import dev.jun.gyeot.core.GrokVideo;
import dev.jun.gyeot.core.GrokWork;
import dev.jun.gyeot.core.Reasoning;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** 두 개의 독립적인 Grok 구독 로그인. 사용자가 직접 선택한 계정만 요청에 사용한다. */
final class GrokAccount implements GrokWorkClient.Session {
    private final Context context;
    private final SecretStore secrets;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object state = new Object(), refreshLock = new Object();
    private static final String ACTIVE_SLOT = "activeSubscriptionSlot";
    // 로그인 시도와 실제 사용 중인 연결의 세대를 분리한다. 보조 계정 로그인 취소가 기존 작업을 끊지 않는다.
    private long epoch, loginGeneration;
    private volatile Thread login;
    private final String[] accountIds = {"", ""}; // 기기에서 생성한 세션 식별자만 보관한다.
    private int selected = 1;
    volatile int signingSlot;
    volatile boolean signingIn;
    volatile String notice = "", userCode = "", verificationUrl = "";
    GrokAccount(Context context, SecretStore secrets, Runnable changed) {
        this.context = context.getApplicationContext(); this.secrets = secrets; this.changed = changed;
        selected = prefs(1).getInt(ACTIVE_SLOT, 1) == 2 ? 2 : 1;
        for (int slot = 1; slot <= 2; slot++) {
            try {
                JSONObject saved = load(slot);
                if (saved != null) accountIds[slot - 1] = saved.optString("accountId");
            } catch (Exception e) {
                notice = "Grok 계정 " + slot + "의 저장된 로그인을 읽지 못했어요. 해당 계정만 다시 로그인해 주세요.";
            }
        }
        restoreModelsLocked();
    }
    private static int index(int slot) {
        if (slot != 1 && slot != 2) throw new IllegalArgumentException("Grok 계정 1 또는 계정 2를 골라 주세요.");
        return slot - 1;
    }
    private static String secretKey(int slot) { return index(slot) == 0 ? SecretStore.GROK : SecretStore.GROK_SECOND; }
    String activeSecretKey() { synchronized (state) { return secretKey(selected); } }
    int activeSlot() { synchronized (state) { return selected; } }
    boolean connected(int slot) { synchronized (state) { return !accountIds[index(slot)].isBlank(); } }
    boolean connected() { return !accountId().isBlank(); }
    private android.content.SharedPreferences prefs(int slot) {
        return context.getSharedPreferences(index(slot) == 0 ? "grok-work" : "grok-work-second", Context.MODE_PRIVATE);
    }
    private android.content.SharedPreferences prefs() { return prefs(activeSlot()); }
    private void restoreModelsLocked() {
        warmAt = 0; modelsTried = 0;
        org.json.JSONArray models = new org.json.JSONArray();
        if (!accountIds[selected - 1].isBlank()) {
            try { models = new org.json.JSONArray(prefs(selected).getString("models", "[]")); }
            catch (Exception ignored) {}
        }
        GrokWork.detected(models);
    }
    private void clearCatalogLocked(int slot) {
        prefs(slot).edit().remove("models").remove("voiceModels").remove("modelsAt").remove("model").remove("effort").apply();
    }
    /** 계정 등록만으로는 전환하지 않으며, 한도 도달·해제 때도 다른 구독을 자동 사용하지 않는다. */
    void selectSlot(int slot) {
        int target = index(slot);
        boolean refresh = false;
        synchronized (state) {
            if (signingIn) notice = "진행 중인 Grok 로그인을 마치거나 취소한 뒤 계정을 전환해 주세요.";
            else if (accountIds[target].isBlank()) notice = "Grok 계정 " + slot + "에 먼저 로그인해 주세요.";
            else if (selected == slot) return;
            else if (!prefs(1).edit().putInt(ACTIVE_SLOT, slot).commit()) {
                prefs(1).edit().putInt(ACTIVE_SLOT, selected).apply();
                notice = "사용할 Grok 계정을 저장하지 못해 기존 계정을 유지했어요.";
            } else {
                selected = slot; ++epoch;
                restoreModelsLocked();
                notice = "Grok 계정 " + slot + "을 선택했어요. 다음 요청부터 이 계정을 사용해요.";
                refresh = true;
            }
        }
        changed.run();
        if (refresh) refreshModelsIfDue();
    }
    /** When this connection was last opened ahead or kept by a request (uptime ms), for warm(). */
    private volatile long warmAt;
    /**
     * Opens the connection to xAI ahead while 퍼레 is spoken to (its model list: free), as OpenAiAccount.warm does, so 퍼레's Grok
     * answer has no TLS handshake or token renewal to wait for. Any thread.
     */
    void warm() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - warmAt < OpenAiAccount.WARM_MS || !connected()) return;
        warmAt = now;
        String expected = accountId();
        Thread t = new Thread(() -> {
            try {
                String token = session(expected, null).getString("accessToken");
                check(expected);
                try (OpenAiAccount.Http.Exchange r = OpenAiAccount.Http.open("GET", GrokWork.MODELS, Map.of("Authorization", "Bearer " + token, "Accept", "application/json"), null, 8_000, null, true)) {
                    OpenAiAccount.Http.read(r.body, 4 * 1024 * 1024);
                }
            } catch (Exception cold) { warmAt = 0; }
        }, "gyeot-grok-warm");
        t.setDaemon(true); t.start();
    }
    /** A kept request just ended on this connection (BuddyTalk). */
    void used() { warmAt = android.os.SystemClock.uptimeMillis(); }
    public String accountId() { synchronized (state) { return accountIds[selected - 1]; } }
    /** 연결 재등록과 수동 계정 전환은 이전 연결에서 받은 동의를 재사용하지 않는다. */
    String connectionEpoch() { synchronized (state) { return accountIds[selected - 1] + ":" + epoch; } }
    /** The Grok model chosen here, while xAI still lists it; else Grok 4.7. */
    String model() { String chosen = prefs().getString("model", ""); return GrokWork.listed(chosen) ? chosen : GrokWork.MODEL; }
    /** Grok 4.7 and the newer chat models xAI lists (read once a day at most, refreshModelsIfDue). */
    org.json.JSONArray models() { return GrokWork.models(); }
    void model(String value) { GrokWork.model(value); prefs().edit().putString("model", value).apply(); changed.run(); }
    private volatile long modelsTried;
    /**
     * Reads xAI's model list at most once a day (ModelWatch.due) on a thread of its own, so a newer Grok shows up in every
     * picker without an app update. Quiet: a failed read keeps the list there was and tries again after ten minutes at the
     * earliest.
     */
    void refreshModelsIfDue() {
        long now = System.currentTimeMillis();
        final int slot;
        final long generation;
        final String expected;
        synchronized (state) {
            slot = selected; generation = epoch; expected = accountIds[slot - 1];
            if (expected.isBlank() || !dev.jun.gyeot.core.ModelWatch.due(prefs(slot).getLong("modelsAt", 0), now)
                    || now - modelsTried < 10 * 60_000L) return;
            modelsTried = now;
        }
        Thread read = new Thread(() -> {
            try {
                String token = session(expected, null).getString("accessToken");
                check(expected);
                JSONObject body;
                try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", GrokWork.MODELS, Map.of("Authorization", "Bearer " + token, "Accept", "application/json"), null, 20_000, null)) {
                    if (response.status >= 300) return;
                    body = new JSONObject(OpenAiAccount.Http.read(response.body, 4 * 1024 * 1024));
                }
                org.json.JSONArray found = dev.jun.gyeot.core.ModelWatch.grok(body, GrokWork.MODEL, GrokWork.NAME);
                synchronized (state) {
                    // 전환 전에 시작한 모델 조회가 새 계정의 목록을 덮어쓸 수 없다.
                    if (generation != epoch || selected != slot || !expected.equals(accountIds[slot - 1])) return;
                    prefs(slot).edit().putString("models", found.toString()).putString("voiceModels", dev.jun.gyeot.core.ModelWatch.grokVoice(body, dev.jun.gyeot.core.RealtimeVoice.Kind.GROK.model).toString())
                        .putLong("modelsAt", System.currentTimeMillis()).apply();
                    GrokWork.detected(found);
                }
                main.post(changed);
            } catch (Exception quiet) { /* the saved list stays */ }
        }, "gyeot-grok-models");
        read.setDaemon(true); read.start();
    }
    /** xAI's voice models as its list showed them ({id, name}, ModelWatch.grokVoice), for the voice pickers; empty before a read. */
    org.json.JSONArray voiceModels() { try { return new org.json.JSONArray(prefs().getString("voiceModels", "[]")); } catch (Exception e) { return new org.json.JSONArray(); } }
    Reasoning.Profile profile(String model) { GrokWork.model(model); return GrokWork.profile(); }
    String effort(String model) { return profile(model).normalize(prefs().getString("effort", "")); }
    void effort(String model, String value) {
        if (value == null || !value.isEmpty() && !profile(model).efforts.contains(value)) throw new IllegalArgumentException("Grok의 생각 깊이를 다시 골라 주세요.");
        prefs().edit().putString("effort", value).apply(); changed.run();
    }
    @Override public void check(String expectedAccount) {
        if (expectedAccount == null || expectedAccount.isBlank() || !expectedAccount.equals(accountId()))
            throw new IllegalStateException("Grok 연결이 해제되거나 바뀌었어요. 현재 계정을 확인한 뒤 다시 보내 주세요.");
    }
    @Override public OpenAiAccount.Http.Exchange responses(JSONObject body, String expectedAccount, AtomicReference<Runnable> cancel, Runnable guard) throws Exception {
        GrokWork.model(body.optString("model")); String rejected = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            guard.run(); check(expectedAccount);
            JSONObject credentials = session(expectedAccount, rejected); guard.run(); check(expectedAccount);
            String token = credentials.getString("accessToken");
            OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("POST", GrokWork.RESPONSES,
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json", "Accept", "text/event-stream"),
                body.toString().getBytes(StandardCharsets.UTF_8), 300_000, cancel);
            if (response.status != 401 || attempt > 0) return response;
            response.close(); cancel.set(null); rejected = token;
        }
        throw new IllegalStateException(GrokWork.error(401));
    }
    /**
     * The subscription's token for a spoken conversation (VoiceChat): refreshed when near its end, or when rejected is the
     * one the server just turned down. Blocking: never on the main thread.
     */
    String voiceToken(String rejected) throws Exception {
        String expected = accountId();
        if (expected.isBlank()) throw new IllegalStateException("설정 → Grok에서 구독 계정으로 로그인해 주세요.");
        String token = session(expected, rejected).getString("accessToken");
        check(expected);
        return token;
    }
    private JSONObject load(int slot) throws Exception {
        String value = secrets.get(secretKey(slot));
        return value.isBlank() ? null : new JSONObject(value);
    }
    private void notice(long generation, String value) {
        synchronized (state) { if (!current(generation)) return; notice = value; }
        changed.run();
    }
    void signIn() { signIn(activeSlot()); }
    void signIn(int slot) {
        index(slot);
        synchronized (state) {
            cancelLoginLocked();
            final long generation = loginGeneration;
            signingSlot = slot; signingIn = true;
            notice = "Grok 계정 " + slot + "의 구독 로그인 페이지를 준비하고 있어요.";
            login = new Thread(() -> login(generation, slot), "gyeot-grok-login-" + slot);
            login.setDaemon(true); login.start();
        }
        changed.run();
    }
    private boolean current(long generation) { synchronized (state) { return generation == loginGeneration && signingIn; } }
    private void login(long generation, int slot) {
        boolean refresh = false;
        try {
            OpenAiAccount.Http.Response discovery = OpenAiAccount.Http.send("GET", GrokOAuth.DISCOVERY, "application/json", null, null, 20_000);
            if (discovery.status != 200) throw new IllegalStateException(GrokOAuth.error(discovery.status));
            String endpoint = GrokOAuth.endpoint(discovery.json().optString("token_endpoint"));
            OpenAiAccount.Http.Response start = form(GrokOAuth.DEVICE, GrokOAuth.deviceForm());
            if (start.status != 200) throw new IllegalStateException(GrokOAuth.error(start.status));
            JSONObject device = GrokOAuth.device(start.json(), System.currentTimeMillis());
            synchronized (state) {
                if (!current(generation)) return;
                userCode = device.getString("userCode"); verificationUrl = device.getString("url");
            }
            notice(generation, "Grok 계정 " + slot + "을 등록해요. 브라우저에서 사용할 구독 계정을 확인하고 연결을 승인해 주세요.");
            main.post(() -> { if (current(generation)) openVerification(); });
            long interval = device.getLong("interval") * 1000;
            while (current(generation) && System.currentTimeMillis() < device.getLong("expiresAt")) {
                Thread.sleep(interval); if (!current(generation)) return;
                if (System.currentTimeMillis() >= device.getLong("expiresAt")) break;
                OpenAiAccount.Http.Response response = form(endpoint, GrokOAuth.pollForm(device.getString("deviceCode")));
                JSONObject reply = response.json();
                if (response.status == 200) {
                    JSONObject session = GrokOAuth.tokens(reply, null, endpoint, System.currentTimeMillis());
                    synchronized (state) {
                        if (!current(generation) || signingSlot != slot) return;
                        String id = session.getString("accountId");
                        if (id.isBlank()) throw new IllegalStateException("Grok 연결 정보를 확인하지 못했어요.");
                        // 브라우저 승인이 끝난 뒤에만 요청 당시의 슬롯에 저장한다. 다른 슬롯은 변경하지 않는다.
                        secrets.put(secretKey(slot), session.toString());
                        accountIds[slot - 1] = id;
                        clearCatalogLocked(slot);
                        if (selected == slot) {
                            ++epoch; restoreModelsLocked(); refresh = true;
                            notice = "Grok 계정 " + slot + "을 연결했어요. 현재 사용 중인 계정이에요.";
                        } else {
                            notice = "Grok 계정 " + slot + "을 등록했어요. 사용하려면 이 계정 사용을 눌러 주세요.";
                        }
                    }
                    return;
                }
                String error = reply.optString("error");
                if ("authorization_pending".equals(error)) continue;
                if ("slow_down".equals(error)) { interval += 5000; continue; }
                if ("access_denied".equals(error)) throw new IllegalStateException("Grok 연결 승인이 취소됐어요.");
                if ("expired_token".equals(error)) break;
                throw new IllegalStateException(GrokOAuth.error(response.status));
            }
            notice(generation, "로그인 코드가 만료됐어요. Grok 로그인을 다시 눌러 주세요.");
        } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        catch (Exception e) { notice(generation, e instanceof IllegalStateException || e instanceof IllegalArgumentException ? java.util.Objects.toString(e.getMessage(), "Grok 로그인에 실패했어요.") : "Grok 로그인에 연결하지 못했어요. 네트워크를 확인한 뒤 다시 시도해 주세요."); }
        finally {
            synchronized (state) {
                if (generation == loginGeneration) {
                    login = null; signingIn = false; signingSlot = 0; userCode = ""; verificationUrl = "";
                }
            }
            changed.run();
            if (refresh) refreshModelsIfDue();
        }
    }
    void openVerification() {
        final String url;
        final long generation;
        synchronized (state) {
            if (!signingIn || verificationUrl.isBlank()) return;
            url = verificationUrl; generation = loginGeneration;
        }
        try { context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GrokOAuth.endpoint(url))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { notice(generation, "브라우저를 열지 못했어요. 기본 브라우저를 확인하고 ‘로그인 페이지 열기’를 눌러 주세요."); }
    }
    private void cancelLoginLocked() {
        ++loginGeneration;
        if (login != null) { login.interrupt(); notice = ""; }
        login = null; signingIn = false; signingSlot = 0; userCode = ""; verificationUrl = "";
    }
    void cancelSignIn() {
        synchronized (state) { cancelLoginLocked(); }
        changed.run();
    }
    void disconnect() { disconnect(activeSlot()); }
    void disconnect(int slot) {
        int target = index(slot);
        synchronized (state) {
            if (signingSlot == slot) cancelLoginLocked();
            try {
                secrets.put(secretKey(slot), "");
                accountIds[target] = "";
                clearCatalogLocked(slot);
                if (selected == slot) { ++epoch; restoreModelsLocked(); }
                notice = "이 기기의 Grok 계정 " + slot + " 연결만 해제했어요.";
            } catch (Exception e) { notice = "Grok 계정 " + slot + " 연결을 지우지 못했어요. 다시 시도해 주세요."; }
        }
        changed.run();
    }
    private OpenAiAccount.Http.Response form(String endpoint, String body) throws Exception {
        return OpenAiAccount.Http.send("POST", GrokOAuth.endpoint(endpoint), "application/x-www-form-urlencoded", body, null, 25_000);
    }
    private JSONObject session(String expectedAccount, String rejected) throws Exception {
        synchronized (refreshLock) {
            final JSONObject saved; final long generation; final int slot;
            synchronized (state) {
                check(expectedAccount);
                slot = selected; generation = epoch;
                saved = load(slot);
            }
            if (saved == null || !expectedAccount.equals(saved.optString("accountId")))
                throw new IllegalStateException("Grok 계정 연결이 바뀌었어요. 설정에서 현재 계정을 확인해 주세요.");
            if (saved.optLong("expiresAt") > System.currentTimeMillis() + 120_000 && (rejected == null || !rejected.equals(saved.optString("accessToken")))) return saved;
            String endpoint = GrokOAuth.endpoint(saved.getString("tokenEndpoint"));
            OpenAiAccount.Http.Response response = form(endpoint, GrokOAuth.refreshForm(saved.getString("refreshToken")));
            if (response.status != 200) throw new IllegalStateException(GrokOAuth.error(response.status));
            JSONObject next = GrokOAuth.tokens(response.json(), saved, endpoint, System.currentTimeMillis());
            synchronized (state) {
                // 갱신 도중 다른 계정을 선택해도 회전된 토큰은 원래 슬롯에만 저장한다.
                // 재로그인·연결 해제로 원래 세션이 사라졌다면 저장 자체를 하지 않는다.
                if (!expectedAccount.equals(accountIds[slot - 1]) || !expectedAccount.equals(next.optString("accountId")))
                    throw new IllegalStateException("Grok 연결이 변경되어 이전 요청을 중지했어요.");
                secrets.put(secretKey(slot), next.toString());
                if (generation != epoch || selected != slot)
                    throw new IllegalStateException("Grok 계정이 전환되어 이전 요청을 중지했어요.");
            }
            return next;
        }
    }
    /**
     * The subscription's weekly pool, as the Grok Build CLI's /usage reads it (core/PlanUsage.GROK): blocking, never on the
     * main thread. A rejected token is refreshed once; any other refusal is an IOException naming its status.
     */
    dev.jun.gyeot.core.Limits usage(AtomicReference<Runnable> cancel) throws Exception {
        String expectedAccount = accountId(), rejected = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            JSONObject credentials = session(expectedAccount, rejected);
            String token = credentials.getString("accessToken");
            try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", dev.jun.gyeot.core.PlanUsage.GROK,
                    dev.jun.gyeot.core.PlanUsage.grokHeaders(token), null, 20_000, cancel)) {
                String text = OpenAiAccount.Http.read(response.body, 256 * 1024);
                if (response.status == 401 && attempt == 0) { rejected = token; continue; }
                if (response.status != 200) throw new java.io.IOException(dev.jun.gyeot.core.PlanUsage.failure(response.status));
                check(expectedAccount);
                return dev.jun.gyeot.core.PlanUsage.grok(new JSONObject(text), System.currentTimeMillis());
            } finally { if (cancel != null) cancel.set(null); }
        }
        throw new java.io.IOException(dev.jun.gyeot.core.PlanUsage.failure(401));
    }
    OpenAiAccount.Http.Response video(String method, String url, JSONObject body, String expectedAccount, AtomicReference<Runnable> cancel, Runnable guard) throws Exception {
        if (!(url.equals(GrokVideo.BASE + "/generations") && "POST".equals(method))
            && !(url.startsWith(GrokVideo.BASE + "/") && "GET".equals(method) && url.substring((GrokVideo.BASE + "/").length()).matches("[A-Za-z0-9_-]{1,180}")))
            throw new IllegalArgumentException("Grok 영상 요청 주소가 올바르지 않아요.");
        String rejected = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            guard.run(); JSONObject credentials = session(expectedAccount, rejected); guard.run();
            check(expectedAccount);
            String token = credentials.getString("accessToken");
            try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open(method, url,
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json", "Accept", "application/json"),
                body == null ? null : body.toString().getBytes(StandardCharsets.UTF_8), 60_000, cancel)) {
                String text = OpenAiAccount.Http.read(response.body, 1024 * 1024);
                if (response.status == 401 && attempt == 0) { rejected = token; continue; }
                return new OpenAiAccount.Http.Response(response.status, text);
            } finally { cancel.set(null); }
        }
        throw new IllegalStateException(GrokOAuth.error(401));
    }
}
