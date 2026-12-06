package dev.jun.gyeot.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * ElevenLabs Scribe (준: "일레븐랩스 스크라이브를 추가하자"): 음성조작 모드's fourth recognizer, beside Gemini 3.5 Transcribe Live,
 * Groq Whisper and the phone's own. Like Whisper it takes one utterance at a time: the voice gate (SpeechGate.voice) closes
 * it, its 16 kHz PCM goes up as a WAV, and the words come back. The key is the user's own (ElevenLabs → API keys, Speech to
 * Text only), kept encrypted on the device and sent only to api.elevenlabs.io. Plain Java (tools/ScribeRegression).
 *
 * <p>What was not seen here: this cloud cannot reach elevenlabs.io, so the request and the answer follow ElevenLabs' public
 * docs as read through search (multipart file + model_id, xi-api-key, {"text": …}; errors as {"detail": {"status", "message"}}),
 * never a real answer. A refusal the code does not know is said with its HTTP status and ElevenLabs' own words.
 */
public final class Scribe {
    private Scribe() {}
    public static final String HOST = "https://api.elevenlabs.io", URL = HOST + "/v1/speech-to-text", SUBSCRIPTION = HOST + "/v1/user/subscription";
    /** Where a key is made (ElevenLabs → Developers → API Keys). */
    public static final String KEYS = "https://elevenlabs.io/app/settings/api-keys";
    /** The batch model and the language said (ISO 639-1; the answer names it in three letters, kor). */
    public static final String MODEL = "scribe_v2", LANGUAGE = "ko";
    /** How long a short utterance's words are waited for. */
    public static final int TIMEOUT_MS = 20_000;
    /** The longest utterance sent (a voice command; the gate never holds more than a few seconds). */
    public static final int MOST_BYTES = 16000 * 2 * 30;

    /** A key as pasted: one word, long enough (ElevenLabs' start with sk_). */
    public static boolean keyLooksRight(String key) {
        String k = key == null ? "" : key.strip();
        return k.length() >= 20 && !k.matches(".*\\s.*");
    }

    /** The multipart body of one request: model_id, language_code, tag_audio_events off, and the WAV as file. */
    public static byte[] form(String boundary, byte[] wav) {
        ByteArrayOutputStream out = new ByteArrayOutputStream((wav == null ? 0 : wav.length) + 1024);
        field(out, boundary, "model_id", MODEL);
        field(out, boundary, "language_code", LANGUAGE);
        field(out, boundary, "tag_audio_events", "false");
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
        if (wav != null) out.write(wav, 0, wav.length);
        write(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }
    private static void field(ByteArrayOutputStream out, String boundary, String name, String value) {
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }
    private static void write(ByteArrayOutputStream out, String text) { byte[] b = text.getBytes(StandardCharsets.UTF_8); out.write(b, 0, b.length); }

    /**
     * The words of an answer, on one line: audio events written in brackets ("(웃음)", "[music]") are not words (tag_audio_events
     * is off, but a model may still write one), nor is an answer of punctuation alone. "" when nothing was said.
     */
    public static String words(JSONObject answer) {
        if (answer == null) return "";
        String text = answer.optString("text");
        text = text.replaceAll("[\\(\\[（【][^\\)\\]）】]{1,24}[\\)\\]）】]", " ").replaceAll("\\s+", " ").strip();
        return text.replaceAll("[\\p{P}\\p{S}\\s]", "").isEmpty() ? "" : text;
    }

    /** Why ElevenLabs said no: the key, its permission, its credits (all three end Scribe for the run), or for now. */
    public enum Refusal {
        KEY, PERMISSION, QUOTA, BUSY, OTHER;
        /** Will not work again this run: the mode hears another way and says why once. */
        public boolean lasting() { return this == KEY || this == PERMISSION || this == QUOTA; }
    }
    /** A refusal as an exception: its kind and the line the bubble and the phone log say. */
    public static final class Refused extends Exception {
        public final Refusal kind; public final int status;
        public Refused(Refusal kind, int status, String line) { super(line); this.kind = kind; this.status = status; }
    }
    /** detail.status of ElevenLabs' error body ("" none): {"detail": {"status": "quota_exceeded", "message": …}}. */
    public static String status(String body) {
        try { JSONObject detail = new JSONObject(body).optJSONObject("detail"); return detail == null ? "" : detail.optString("status").toLowerCase(Locale.ROOT); }
        catch (Exception notJson) { return ""; }
    }
    /** ElevenLabs' own words for a refusal (detail.message, or the first validation error's msg), cut to a line. */
    public static String message(String body) {
        try {
            JSONObject o = new JSONObject(body);
            Object detail = o.opt("detail");
            String said = detail instanceof JSONObject d ? d.optString("message") : detail instanceof JSONArray list && list.optJSONObject(0) != null ? list.optJSONObject(0).optString("msg")
                : detail instanceof String s ? s : o.optString("message");
            said = said.replaceAll("\\s+", " ").strip();
            return said.length() <= 80 ? said : said.substring(0, 80) + "…";
        } catch (Exception notJson) { return ""; }
    }
    public static Refusal refusal(int status, String body) {
        String kind = status(body);
        if (kind.contains("quota") || kind.contains("credit") || kind.contains("payment") || kind.contains("unusual_activity") || status == 402) return Refusal.QUOTA;
        if (kind.contains("permission")) return Refusal.PERMISSION;
        if (kind.contains("api_key") || kind.contains("unauthorized") || kind.contains("auth") || status == 401) return Refusal.KEY;
        if (status == 403) return Refusal.PERMISSION;
        if (status == 429 || status >= 500 || kind.contains("busy") || kind.contains("concurrent") || kind.contains("rate")) return Refusal.BUSY;
        return Refusal.OTHER;
    }
    /** The line said for a refusal (the bubble once, the phone log). */
    public static String said(Refusal r, int status, String body) {
        String own = message(body);
        return switch (r) {
            case KEY -> "ElevenLabs가 이 키를 받지 않아요 · 설정 → AI 연결 → ElevenLabs에서 키를 확인해 주세요";
            case PERMISSION -> "이 키에 Speech to Text 권한이 없어요 · ElevenLabs의 키 설정에서 Speech to Text를 Access로 해 주세요";
            case QUOTA -> "ElevenLabs 크레딧이 다 됐거나 막혔어요" + (own.isEmpty() ? "" : " (" + own + ")");
            case BUSY -> "ElevenLabs가 지금 바빠요 (HTTP " + status + ") · 다음 말은 다시 보내요";
            case OTHER -> "ElevenLabs가 받아쓰지 못했어요 (HTTP " + status + (own.isEmpty() ? "" : " · " + own) + ")";
        };
    }

    /**
     * The month's credits as the settings page shows them ("크레딧 1,234 / 10,000 · 12월 31일 갱신"), "" when the answer has none
     * (a key without the User permission is refused this read, and still transcribes).
     */
    public static String credits(JSONObject subscription) {
        if (subscription == null || !subscription.has("character_limit")) return "";
        long used = subscription.optLong("character_count"), limit = subscription.optLong("character_limit"), reset = subscription.optLong("next_character_count_reset_unix");
        String line = "크레딧 " + String.format(Locale.ROOT, "%,d", used) + " / " + String.format(Locale.ROOT, "%,d", limit) + " 사용";
        if (reset > 0) {
            java.time.LocalDate day = java.time.Instant.ofEpochSecond(reset).atZone(java.time.ZoneId.of("Asia/Seoul")).toLocalDate();
            line += " · " + day.getMonthValue() + "월 " + day.getDayOfMonth() + "일 갱신";
        }
        String tier = subscription.optString("tier");
        return tier.isBlank() ? line : line + " · " + tier;
    }
}
