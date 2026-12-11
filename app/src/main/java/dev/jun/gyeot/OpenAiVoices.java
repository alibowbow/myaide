package dev.jun.gyeot;

import dev.jun.gyeot.core.OpenAiVoice;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * OpenAI's voice models on an API key (core/OpenAiVoice): which key, whether there is one, and GPT Transcribe's one request.
 * The key is OpenAI API's (설정 → AI 연결 → OpenAI API, SecretStore.OPENAI_API), else the GPT voice's own key (설정 → 목소리와
 * 대화, SecretStore.OPENAI_VOICE): both are OpenAI Platform keys, paid, and used only where 준 picked an OpenAI voice model.
 */
final class OpenAiVoices {
    private OpenAiVoices() {}

    /** Whether an OpenAI Platform key is saved (reads no secret: the main thread may ask). */
    static boolean usable(AppStore store) { return store.openaiApi.connected() || store.secrets.has(SecretStore.OPENAI_VOICE); }
    /** The key: OpenAI API's, else the voice's own; "" none. Never on the main thread (it decrypts). */
    static String key(AppStore store) {
        try {
            String api = store.secrets.get(SecretStore.OPENAI_API);
            return api.isBlank() ? store.secrets.get(SecretStore.OPENAI_VOICE) : api;
        } catch (Exception unreadable) { return ""; }
    }

    record Reply(int status, String body) {}
    /** One request to OpenAI; the key is read here only, on the way out (tests put a fake one here). */
    interface Net { Reply send(String url, java.util.function.Supplier<String> key, Map<String, String> headers, byte[] body, int timeoutMs, AtomicReference<Runnable> cancel) throws Exception; }
    static volatile Net net = (url, key, headers, body, timeoutMs, cancel) -> {
        String k = key.get();
        if (k == null || k.isBlank()) throw new OpenAiVoice.Refused(OpenAiVoice.Refusal.KEY, 401, "OpenAI API 키가 없어요 · 설정 → AI 연결 → OpenAI API");
        Map<String, String> all = new java.util.HashMap<>(headers); all.put("Authorization", "Bearer " + k.strip());
        // The connection is kept for the next utterance (no new TLS handshake each time).
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("POST", url, all, body, timeoutMs, cancel, true)) {
            return new Reply(response.status, OpenAiAccount.Http.read(response.body, 1024 * 1024));
        }
    };

    /**
     * One utterance (16 kHz mono PCM as a WAV) as words by GPT Transcribe, told the words of the moment as keywords: "" when
     * nothing was said. Throws OpenAiVoice.Refused when OpenAI says no (its kind tells whether this run should stop asking).
     */
    static String transcribe(AppStore store, byte[] wav, List<String> hints, AtomicReference<Runnable> cancel) throws Exception {
        String boundary = "gyeot" + System.nanoTime();
        Reply r = net.send(OpenAiVoice.TRANSCRIBE_URL, () -> key(store),
            Map.of("Content-Type", "multipart/form-data; boundary=" + boundary, "Accept", "application/json"),
            OpenAiVoice.transcribeForm(boundary, wav, hints), OpenAiVoice.TRANSCRIBE_TIMEOUT_MS, cancel);
        if (r.status / 100 != 2) {
            OpenAiVoice.Refusal why = OpenAiVoice.refusal(r.status, r.body);
            throw new OpenAiVoice.Refused(why, r.status, OpenAiVoice.said(why, r.status, r.body));
        }
        return OpenAiVoice.words(new JSONObject(r.body));
    }
}
