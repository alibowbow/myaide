package dev.jun.gyeot;

import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.LiquidDecisions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * Liquid AI (liquid.ai): the user's API key for Liquid 디시전 (d1.3-ultra, core/LiquidDecisions), kept encrypted on the device
 * (SecretStore.LIQUID) and sent only to api.liquid.ai. A pasted key is read against Liquid's model list (no charge): one Liquid
 * says no to (401, 403) is not kept; one that could not be asked (no network) is kept and the first decision says what is
 * wrong. Liquid 디시전 is a paid key's: it is used only where 준 picks it (음성조작's 디시전 card, 폰 조작 디시전), never by itself.
 */
final class LiquidAccount {
    private final SecretStore secrets; private final Runnable changed;
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-liquid"); t.setDaemon(true); return t; });
    volatile String notice = ""; volatile boolean busy;
    LiquidAccount(SecretStore secrets, Runnable changed) { this.secrets = secrets; this.changed = changed; }

    boolean connected() { return secrets.has(SecretStore.LIQUID); }
    String key() { try { return secrets.get(SecretStore.LIQUID); } catch (Exception e) { return ""; } }
    /** The settings row's state. */
    String state() { return connected() ? "연결됨 · " + LiquidDecisions.LABEL + " (" + LiquidDecisions.MODEL + ")" : "연결 안 됨 · " + LiquidDecisions.LABEL; }

    /** Checks a pasted key with Liquid, then keeps it; says why when it does not. */
    void save(String value) {
        String key = value == null ? "" : value.strip();
        if (!LiquidDecisions.keyShape(key)) { notice("키 형식을 확인해 주세요. Liquid 키는 liquid_로 시작해요."); return; }
        busy = true; notice("키를 확인하는 중이에요…");
        network.execute(() -> {
            try {
                Boolean known = checker.apply(key);
                if (Boolean.FALSE.equals(known)) { notice("Liquid가 이 키를 받지 않았어요. 키를 다시 확인해 주세요."); return; }
                secrets.put(SecretStore.LIQUID, key);
                notice(known == null ? "키를 저장했어요 · 지금은 Liquid에 물어보지 못해서 첫 판단 때 확인돼요" : "연결됐어요 · " + LiquidDecisions.LABEL + "을 고를 수 있어요");
            } catch (Exception e) { notice(e.getMessage() == null ? "키를 저장하지 못했어요." : e.getMessage()); }
            finally { busy = false; changed.run(); }
        });
    }
    void remove() {
        try { secrets.put(SecretStore.LIQUID, ""); } catch (Exception ignored) {}
        notice("");
    }
    private void notice(String value) { notice = value; changed.run(); }

    /** Asks Liquid about a key before it is kept; tests put their own. TRUE known, FALSE refused, null not asked. */
    static java.util.function.Function<String, Boolean> checker = key -> check(key, null);
    static Boolean check(String key, AtomicReference<Runnable> cancel) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + key.strip()); headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", LiquidDecisions.MODELS, headers, null, 15_000, cancel)) {
            OpenAiAccount.Http.read(response.body, 64 * 1024);
            if (response.status == 200) return Boolean.TRUE;
            if (response.status == 401 || response.status == 403) return Boolean.FALSE;
            return null;
        } catch (Exception unreachable) { return null; }
    }

    /** As Gemini's: past it the free AI judges. */
    static final int TIMEOUT_MS = GeminiDecisions.TIMEOUT_MS;
    static DecisionPhone.Client client(String key, AtomicReference<Runnable> cancel) { return body -> decide(key, body, cancel); }
    /** One decision: the body in Gemini's shape to Liquid's (LiquidDecisions.request), its answers back in Gemini's. */
    /** The screen's picture is sent (core/DecisionPicture); a body refused with one is asked again at once without it. */
    static JSONObject decide(String key, JSONObject body, AtomicReference<Runnable> cancel) throws Exception {
        if (key == null || key.isBlank()) throw new IllegalStateException("Liquid API 키가 없어요");
        return dev.jun.gyeot.core.DecisionPicture.send("liquid", body, sent -> ask(key, sent, cancel));
    }
    private static JSONObject ask(String key, JSONObject body, AtomicReference<Runnable> cancel) throws Exception {
        JSONObject request = LiquidDecisions.request(body);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + key.strip());
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("POST", LiquidDecisions.ENDPOINT, headers, request.toString().getBytes(StandardCharsets.UTF_8), TIMEOUT_MS, cancel, true)) {
            String text = OpenAiAccount.Http.read(response.body, 1024 * 1024);
            JSONObject json; try { json = new JSONObject(text); } catch (Exception notJson) { json = new JSONObject(); }
            if (response.status != 200) {
                String why = LiquidDecisions.error(json);
                throw new dev.jun.gyeot.core.DecisionPicture.Refused(response.status, "Liquid 디시전 오류 HTTP " + response.status + (why.isBlank() ? "" : " (" + (why.length() > 160 ? why.substring(0, 160) + "…" : why) + ")"));
            }
            return LiquidDecisions.answers(json);
        } finally { if (cancel != null) cancel.set(null); }
    }
}
