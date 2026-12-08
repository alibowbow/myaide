package dev.jun.gyeot;

import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.OpenAiDecisions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * GPT 디시전: OpenAI's Decisions API (core/OpenAiDecisions) with the user's OpenAI API key in the Authorization header. One POST
 * per decision, blocking, off the main thread; the body goes in Gemini's shape and comes back in it, so it is a
 * DecisionPhone.Client as GeminiDecisions' is. A refusal or a slow answer is an error the caller hands on (음성조작: the free AI
 * judges); nothing here retries. The key is OpenAI API's (WorkBook.OPENAI, SecretStore.OPENAI_API), paid on the OpenAI Platform
 * account, so 디시전 is never picked by itself.
 */
final class GptDecisions {
    /** As Gemini's: past it the free AI judges. */
    static final int TIMEOUT_MS = GeminiDecisions.TIMEOUT_MS;
    private GptDecisions() {}

    static DecisionPhone.Client client(String key, AtomicReference<Runnable> cancel) {
        return body -> decide(key, body, cancel);
    }
    /** The screen's picture is sent (core/DecisionPicture); a body refused with one is asked again at once without it. */
    static JSONObject decide(String key, JSONObject body, AtomicReference<Runnable> cancel) throws Exception {
        if (key == null || key.isBlank()) throw new IllegalStateException("OpenAI API 키가 없어요");
        return dev.jun.gyeot.core.DecisionPicture.send("gpt", body, sent -> ask(key, sent, cancel));
    }
    private static JSONObject ask(String key, JSONObject body, AtomicReference<Runnable> cancel) throws Exception {
        JSONObject request = OpenAiDecisions.request(body);
        List<String> names = OpenAiDecisions.questionNames(request);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + key.strip());
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("POST", OpenAiDecisions.ENDPOINT, headers, request.toString().getBytes(StandardCharsets.UTF_8), TIMEOUT_MS, cancel, true)) {
            String text = OpenAiAccount.Http.read(response.body, 1024 * 1024);
            JSONObject json; try { json = new JSONObject(text); } catch (Exception notJson) { json = new JSONObject(); }
            if (response.status != 200) {
                String why = OpenAiDecisions.error(json);
                throw new dev.jun.gyeot.core.DecisionPicture.Refused(response.status, "GPT 디시전 오류 HTTP " + response.status + (why.isBlank() ? "" : " (" + (why.length() > 160 ? why.substring(0, 160) + "…" : why) + ")"));
            }
            return OpenAiDecisions.answers(json, names);
        } finally { if (cancel != null) cancel.set(null); }
    }

    /** The key GPT 디시전 goes with: OpenAI API's; "" none. */
    static String key(AppStore store) {
        try { return store.secrets.get(SecretStore.OPENAI_API); } catch (Exception unreadable) { return ""; }
    }
    /** GPT 디시전 can be picked: OpenAI API is connected (its key is saved). Reads no secret. */
    static boolean usable(AppStore store) { return store.openaiApi.connected(); }

    /** Asks OpenAI about a key before it is kept (OpenAiAccount.saveKey); tests put their own. */
    static java.util.function.Function<String, Boolean> checker = key -> check(key, null);
    /**
     * Whether OpenAI knows a typed key, by reading its model list (no charge): TRUE it does, FALSE it said no (401, 403), null
     * it could not be asked (no network, OpenAI down): the key is saved then and the next decision says what is wrong.
     */
    static Boolean check(String key, AtomicReference<Runnable> cancel) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + key.strip()); headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", "https://api.openai.com/v1/models", headers, null, 15_000, cancel)) {
            OpenAiAccount.Http.read(response.body, 64 * 1024);
            if (response.status == 200) return Boolean.TRUE;
            if (response.status == 401 || response.status == 403) return Boolean.FALSE;
            return null;
        } catch (Exception unreachable) { return null; }
    }
}
