package dev.jun.gyeot.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * OpenAI's voice models on the user's OpenAI API key, each where it belongs (준: "이런걸 해당기능에서 선택할 수는 없어?", "Api"):
 *
 * <ul>
 * <li>GPT 실시간 음성 (음성 비서, 메인 대화의 음성 대화, 판서): gpt-realtime-2.1 or the cheaper gpt-realtime-2.1-mini, on the
 *     ChatGPT plan's Codex sign-in as before or on an API key (link);</li>
 * <li>통역: gpt-realtime-translate beside Gemini 4 Live Translate, one session for each listener's language, as OpenAI's
 *     two-way call guide does (wss …/realtime/translations, session.audio.output.language, 24 kHz PCM16 both ways, translated
 *     speech in session.output_audio.delta, its words in session.output_transcript.delta, the speaker's in
 *     session.input_transcript.delta with gpt-realtime-whisper);</li>
 * <li>음성조작 받아쓰기: gpt-transcribe per utterance (POST /v1/audio/transcriptions, multipart; languages and keywords in
 *     place of Whisper's language and prompt, the app's hints as literal keywords).</li>
 * </ul>
 *
 * What was not seen here: this cloud cannot reach api.openai.com or its docs; the shapes follow OpenAI's cookbook (the
 * Realtime Translation guide and the Whisper → GPT-Transcribe migration notebook, read on GitHub), never a real answer. A
 * refusal the code does not know is said with its HTTP status and OpenAI's own words. GPT-Live on an API key (gpt-live-1.1,
 * its own /v1/live/sessions protocol) is not here: the newest voices stay on the Codex sign-in. Plain Java
 * (tools/OpenAiVoiceRegression).
 */
public final class OpenAiVoice {
    private OpenAiVoice() {}

    // ── GPT 실시간 음성 ───────────────────────────────────────────────────────────
    public static final String REALTIME = "gpt-realtime-2.1", REALTIME_MINI = "gpt-realtime-2.1-mini";
    /** id, name, what it is for: the default first. */
    public static final String[][] REALTIME_MODELS = {
        {REALTIME, "GPT Realtime 2.1", "추론·도구 결합 · 기본"},
        {REALTIME_MINI, "GPT Realtime 2.1 mini", "더 싸고 빠름"}};
    /**
     * A realtime talk model's id as the realtime socket takes it (gpt-realtime-2.1, gpt-realtime-mini, gpt-4o-realtime-preview …,
     * any the account's model list offered: VoiceModels), not one that translates or writes down; the default otherwise.
     */
    private static final java.util.regex.Pattern TALK = java.util.regex.Pattern.compile("^gpt-[a-z0-9.-]*realtime[a-z0-9.-]*$");
    private static final java.util.regex.Pattern NOT_TALK = java.util.regex.Pattern.compile("translate|transcribe|whisper|tts");
    public static boolean talkModel(String id) { return id != null && TALK.matcher(id).matches() && !NOT_TALK.matcher(id).find(); }
    /** The saved model when it is a realtime talk model (talkModel), else the default. */
    public static String realtimeModel(String saved) { return talkModel(saved) ? saved : REALTIME; }
    /** How a picker names a realtime model: its known name, else the id in words (gpt-realtime-2.1-mini → GPT Realtime 2.1 mini). */
    public static String realtimeName(String model) {
        for (String[] m : REALTIME_MODELS) if (m[0].equals(model)) return m[1];
        return model == null ? "" : modelWords(model);
    }
    /** gpt-realtime-mini-2025-10-06 → GPT Realtime mini 2025-10-06; gpt-4o-realtime-preview → GPT-4o Realtime preview. */
    public static String modelWords(String id) {
        java.util.regex.Matcher dated = java.util.regex.Pattern.compile("^(.*?)-(\\d{4}-\\d{2}-\\d{2})$").matcher(id);
        String base = dated.matches() ? dated.group(1) : id, date = dated.matches() ? " " + dated.group(2) : "";
        StringBuilder out = new StringBuilder();
        String[] parts = base.split("-");
        for (int i = 0; i < parts.length; i++) {
            String w = parts[i];
            if (i == 0 && w.equals("gpt") && i + 1 < parts.length && parts[i + 1].matches("\\d.*")) { out.append("GPT-").append(parts[++i]); continue; }
            if (out.length() > 0) out.append(' ');
            out.append(w.equals("gpt") ? "GPT" : w.equals("realtime") || w.equals("live") ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : w);
        }
        return out + date;
    }
    public static boolean realtime(String model) { return talkModel(model); }
    public static String realtimeUrl(String model) { return "wss://api.openai.com/v1/realtime?model=" + realtimeModel(model); }
    /** What the GPT voice connects with: the ChatGPT plan's Codex sign-in (as before), or an OpenAI API key that 준 picked. */
    public static final String LINK_CODEX = "codex", LINK_API = "api";
    public static String link(String saved) { return LINK_API.equals(saved) ? LINK_API : LINK_CODEX; }

    // ── 통역 ──────────────────────────────────────────────────────────────────────
    public static final String TRANSLATE_MODEL = "gpt-realtime-translate";
    public static final String TRANSLATE_URL = "wss://api.openai.com/v1/realtime/translations?model=" + TRANSLATE_MODEL;
    /** The speaker's words are written by this one (the guide's input transcription). */
    public static final String TRANSLATE_TRANSCRIBE = "gpt-realtime-whisper";
    /** The 13 languages it speaks (it hears over 70): Spanish … English, as the guide lists them. */
    public static final List<String> TRANSLATE_TARGETS = List.of("es", "pt", "fr", "ja", "ru", "zh", "de", "ko", "hi", "id", "vi", "it", "en");
    /** The interpreter's engine: Gemini Live Translate (the default) or GPT Realtime Translate (the API key). */
    public static final String ENGINE_GEMINI = "gemini", ENGINE_GPT = "gpt";
    public static String engine(String saved) { return ENGINE_GPT.equals(saved) ? ENGINE_GPT : ENGINE_GEMINI; }
    public static boolean translatesTo(String code) {
        if (code == null) return false;
        String base = code.toLowerCase(Locale.ROOT).split("[-_]")[0];
        return TRANSLATE_TARGETS.contains(base);
    }
    /** The targets it cannot speak, in order ("" codes dropped); empty when it speaks them all. */
    public static List<String> unspoken(String[] targets) {
        List<String> out = new ArrayList<>();
        for (String t : targets == null ? new String[0] : targets) if (t != null && !t.isBlank() && !translatesTo(t) && !out.contains(t)) out.add(t);
        return out;
    }
    /**
     * One direction's session: the listener's language, near-field noise reduction (the phone in a hand or on a table between two
     * people), and the speaker's words written down on the first direction only (the interpreter shows one stream of them).
     */
    public static JSONObject translateSession(String target, boolean writeInput) {
        String lang = target == null ? "en" : target.toLowerCase(Locale.ROOT).split("[-_]")[0];
        JSONObject input = obj("noise_reduction", obj("type", "near_field"));
        if (writeInput) put(input, "transcription", obj("model", TRANSLATE_TRANSCRIBE));
        return obj("type", "session.update", "session", obj("audio", obj("input", input, "output", obj("language", lang))));
    }
    /** 24 kHz PCM16 to append (silence too: the session is continuous and not turn-based). */
    public static JSONObject translateAudio(byte[] pcm24) {
        return obj("type", "session.input_audio_buffer.append", "audio", Base64.getEncoder().encodeToString(pcm24 == null ? new byte[0] : pcm24));
    }
    public static JSONObject translateClose() { return obj("type", "session.close"); }

    /** What a translation session said. */
    public enum Said { READY, AUDIO, OUTPUT_TEXT, INPUT_TEXT, CLOSED, ERROR, OTHER }
    public record Event(Said kind, String text, byte[] audio) {}
    public static Event event(String json) {
        JSONObject e;
        try { e = new JSONObject(json); } catch (Exception notJson) { return new Event(Said.OTHER, "", null); }
        String type = e.optString("type");
        return switch (type) {
            case "session.created", "session.updated" -> new Event(Said.READY, type, null);
            case "session.output_audio.delta" -> {
                byte[] pcm;
                try { pcm = Base64.getDecoder().decode(e.optString("delta")); } catch (IllegalArgumentException bad) { pcm = new byte[0]; }
                yield new Event(Said.AUDIO, "", pcm);
            }
            case "session.output_transcript.delta" -> new Event(Said.OUTPUT_TEXT, e.optString("delta"), null);
            case "session.input_transcript.delta" -> new Event(Said.INPUT_TEXT, e.optString("delta"), null);
            case "session.closed" -> new Event(Said.CLOSED, "", null);
            case "error" -> new Event(Said.ERROR, errorText(e), null);
            default -> new Event(Said.OTHER, type, null);
        };
    }
    /** OpenAI's words for an error event or body: error.message (and its code), cut to a line. */
    public static String errorText(JSONObject body) {
        if (body == null) return "";
        JSONObject error = body.optJSONObject("error");
        String said = error == null ? body.optString("message") : error.optString("message");
        String code = error == null ? "" : error.optString("code", error.optString("type"));
        said = said.replaceAll("\\s+", " ").strip();
        if (said.length() > 120) said = said.substring(0, 120) + "…";
        return code.isBlank() || code.equals("null") || said.contains(code) ? said : said.isEmpty() ? code : said + " (" + code + ")";
    }

    /**
     * 16 kHz PCM16 (the app's microphone, as Gemini takes it) to 24 kHz, by straight lines between samples, kept across chunks so
     * a 100 ms chunk does not click at its edges. One per direction.
     */
    public static final class Upsampler {
        private double pos = 1; private short last; private boolean started;
        public byte[] push(byte[] pcm) {
            int n = pcm == null ? 0 : pcm.length / 2;
            if (n == 0) return new byte[0];
            short[] in = new short[n + 1];
            for (int i = 0; i < n; i++) in[i + 1] = (short) ((pcm[2 * i] & 0xff) | (pcm[2 * i + 1] << 8));
            in[0] = started ? last : in[1];
            started = true;
            ByteArrayOutputStream out = new ByteArrayOutputStream(n * 3 + 4);
            while (pos <= n) {
                int i = (int) Math.floor(pos); double f = pos - i;
                double v = i >= n ? in[n] : in[i] * (1 - f) + in[i + 1] * f;
                int s = (int) Math.round(v);
                out.write(s & 0xff); out.write((s >> 8) & 0xff);
                pos += 2.0 / 3.0;
            }
            pos -= n; last = in[n];
            return out.toByteArray();
        }
    }

    // ── 음성조작 받아쓰기 ───────────────────────────────────────────────────────────
    public static final String TRANSCRIBE_MODEL = "gpt-transcribe", TRANSCRIBE_URL = "https://api.openai.com/v1/audio/transcriptions";
    public static final int TRANSCRIBE_TIMEOUT_MS = 20_000;
    /** The longest utterance sent (a voice command). */
    public static final int MOST_BYTES = 16000 * 2 * 30;
    /** Keywords sent, at most (the app's hints: the app in front, a chart's candles, the saved places). */
    public static final int MOST_KEYWORDS = 20;
    /**
     * The hints as keywords: one line each, none with &lt; or &gt; (a bad keyword rejects the whole request, the notebook says),
     * no blank or repeated one, at most MOST_KEYWORDS of at most 60 characters.
     */
    public static List<String> keywords(List<String> hints) {
        Set<String> out = new LinkedHashSet<>();
        for (String h : hints == null ? List.<String>of() : hints) {
            if (h == null) continue;
            String k = h.replaceAll("[\\r\\n\\t]+", " ").replaceAll("[<>]", "").replaceAll(" {2,}", " ").strip();
            if (k.isEmpty() || k.length() > 60) continue;
            out.add(k);
            if (out.size() == MOST_KEYWORDS) break;
        }
        return new ArrayList<>(out);
    }
    /**
     * The multipart body: model, Korean as the one expected language (languages, never language with it), the keywords, JSON
     * back, and the WAV as file. Arrays go as name[] fields, as OpenAI's SDK sends them in a form.
     */
    public static byte[] transcribeForm(String boundary, byte[] wav, List<String> keywords) {
        ByteArrayOutputStream out = new ByteArrayOutputStream((wav == null ? 0 : wav.length) + 2048);
        field(out, boundary, "model", TRANSCRIBE_MODEL);
        field(out, boundary, "languages[]", "ko");
        for (String k : keywords(keywords)) field(out, boundary, "keywords[]", k);
        field(out, boundary, "response_format", "json");
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
        if (wav != null) out.write(wav, 0, wav.length);
        write(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }
    private static void field(ByteArrayOutputStream out, String boundary, String name, String value) {
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }
    private static void write(ByteArrayOutputStream out, String text) { byte[] b = text.getBytes(StandardCharsets.UTF_8); out.write(b, 0, b.length); }
    /** The words on one line; "" when nothing was said (an answer of punctuation or a bracketed sound alone). */
    public static String words(JSONObject answer) {
        if (answer == null) return "";
        String text = answer.optString("text").replaceAll("[\\(\\[（【][^\\)\\]）】]{1,24}[\\)\\]）】]", " ").replaceAll("\\s+", " ").strip();
        return text.replaceAll("[\\p{P}\\p{S}\\s]", "").isEmpty() ? "" : text;
    }

    /** Why OpenAI said no: the key, the model (not open to this key), the money (quota), for now (rate, server), or other. */
    public enum Refusal {
        KEY, MODEL, QUOTA, BUSY, OTHER;
        /** Will not work again this run: the mode hears another way and says why once. */
        public boolean lasting() { return this == KEY || this == MODEL || this == QUOTA; }
    }
    public static final class Refused extends Exception {
        public final Refusal kind; public final int status;
        public Refused(Refusal kind, int status, String line) { super(line); this.kind = kind; this.status = status; }
    }
    public static Refusal refusal(int status, String body) {
        JSONObject json; try { json = new JSONObject(body == null ? "" : body); } catch (Exception notJson) { json = new JSONObject(); }
        JSONObject error = json.optJSONObject("error");
        String code = error == null ? "" : (error.optString("code") + " " + error.optString("type")).toLowerCase(Locale.ROOT);
        String message = error == null ? "" : error.optString("message").toLowerCase(Locale.ROOT);
        if (code.contains("insufficient_quota") || code.contains("billing") || status == 402) return Refusal.QUOTA;
        if (code.contains("model_not_found") || message.contains("does not have access to model") || message.contains("model") && (status == 403 || status == 404)) return Refusal.MODEL;
        if (status == 401 || code.contains("invalid_api_key")) return Refusal.KEY;
        if (status == 403) return Refusal.KEY;
        if (status == 429 || status >= 500) return Refusal.BUSY;
        return Refusal.OTHER;
    }
    /** The line said for a refusal (the bubble once, the phone log). */
    public static String said(Refusal r, int status, String body) {
        String own;
        try { own = errorText(new JSONObject(body == null ? "" : body)); } catch (Exception notJson) { own = ""; }
        if (own.length() > 80) own = own.substring(0, 80) + "…";
        return switch (r) {
            case KEY -> "OpenAI가 이 API 키를 받지 않아요 · 설정 → AI 연결 → OpenAI API에서 키를 확인해 주세요";
            case MODEL -> "이 API 키로는 GPT Transcribe를 쓸 수 없어요" + (own.isEmpty() ? "" : " (" + own + ")");
            case QUOTA -> "OpenAI API 크레딧이 다 됐거나 결제가 막혔어요" + (own.isEmpty() ? "" : " (" + own + ")");
            case BUSY -> "OpenAI가 지금 바빠요 (HTTP " + status + ") · 다음 말은 다시 보내요";
            case OTHER -> "GPT Transcribe가 받아쓰지 못했어요 (HTTP " + status + (own.isEmpty() ? "" : " · " + own) + ")";
        };
    }
}
