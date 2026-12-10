package dev.jun.gyeot.core;

import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/**
 * 음성조작 받아쓰기 as it is said (준: "저기 선택메뉴들 모두 라이브로 바꿔줘"): ElevenLabs Scribe and GPT Transcribe heard over a
 * streaming socket, as Gemini Transcribe Live 1 is, instead of one WAV after each utterance (the words came only after the
 * voice ended: the gate's 0.8 s, the upload, the model). Plain Java (tools/LiveTranscribeRegression): the URLs, what the app
 * sends, and what each server's messages mean.
 *
 * <ul>
 * <li>ElevenLabs Scribe Realtime: wss …/v1/speech-to-text/realtime, model_id scribe_v2_realtime, pcm_16000, language_code ko,
 *     commit_strategy manual (the app's own voice gate ends an utterance; the server's VAD never sees silence, since only
 *     voice is sent). Audio goes as input_audio_chunk (base64, commit false, sample_rate 16000); the end of an utterance is an
 *     empty chunk with commit true. partial_transcript is the text so far (each replaces the last), committed_transcript the
 *     final words of the segment. The key in xi-api-key. Read off ElevenLabs' AsyncAPI page and event reference (fetched
 *     2026-12-10). The server closes a socket that heard nothing for 15 s; billed by the audio streamed. Keyterms are not
 *     sent (they cost more, as with the per-utterance Scribe).</li>
 * <li>GPT Realtime Whisper: wss …/v1/realtime?intent=transcription (no model in the URL), a session.update of type
 *     transcription with 24 kHz PCM and audio.input.transcription {model gpt-realtime-whisper, language ko, prompt}, and
 *     turn_detection null so the app commits each utterance (input_audio_buffer.commit after the appends). The words come as
 *     conversation.item.input_audio_transcription.delta (a piece) and .completed (the whole). OpenAI's guide could not be read
 *     from this cloud: the shape follows a working example (2026-05) and the search results that quote the guide. A session
 *     update the server refuses is sent again plainer, step by step (SESSION_TIERS): without the prompt, then without
 *     turn_detection (the server's VAD; the commit still ends each utterance), then the model alone.</li>
 * </ul>
 */
public final class LiveTranscribe {
    private LiveTranscribe() {}

    public enum Kind { SCRIBE, GPT }

    // ── ElevenLabs Scribe Realtime ─────────────────────────────────────────────────
    public static final String SCRIBE_MODEL = "scribe_v2_realtime", SCRIBE_LANGUAGE = "ko";
    public static final String SCRIBE_URL = "wss://api.elevenlabs.io/v1/speech-to-text/realtime?model_id=" + SCRIBE_MODEL
        + "&audio_format=pcm_16000&language_code=" + SCRIBE_LANGUAGE + "&commit_strategy=manual";
    /** The server closes a socket after this long with no message from the app (not configurable): the app closes first. */
    public static final long SCRIBE_IDLE_MS = 15_000;
    public static JSONObject scribeChunk(byte[] pcm16k) {
        return obj("message_type", "input_audio_chunk", "audio_base_64", Base64.getEncoder().encodeToString(pcm16k == null ? new byte[0] : pcm16k),
            "commit", false, "sample_rate", 16000);
    }
    /** The end of an utterance: an empty chunk that commits (the docs' manual commit). */
    public static JSONObject scribeCommit() { return obj("message_type", "input_audio_chunk", "audio_base_64", "", "commit", true, "sample_rate", 16000); }

    // ── GPT Realtime Whisper ───────────────────────────────────────────────────────
    public static final String GPT_MODEL = "gpt-realtime-whisper";
    public static final String GPT_URL = "wss://api.openai.com/v1/realtime?intent=transcription";
    /** How many plainer session updates there are after the full one (0 full … 3 the model alone). */
    public static final int SESSION_TIERS = 4;
    /** A socket left open with nothing said for this long is closed by the app (opened again at the next voice). */
    public static final long GPT_IDLE_MS = 60_000;
    /** The prompt at most (the app's hints: the app in front, a chart's candles, the saved places). */
    public static final int PROMPT_MOST = 200;
    /**
     * The session update, tier 0 the fullest: 0 model, language, prompt and turn_detection null; 1 without the prompt; 2 the
     * server's VAD left as it is (no turn_detection); 3 the model alone.
     */
    public static JSONObject gptSession(int tier, List<String> hints) {
        JSONObject transcription = obj("model", GPT_MODEL);
        if (tier <= 2) put(transcription, "language", "ko");
        String prompt = prompt(hints);
        if (tier == 0 && !prompt.isEmpty()) put(transcription, "prompt", prompt);
        JSONObject input = obj("format", obj("type", "audio/pcm", "rate", 24000), "transcription", transcription);
        if (tier <= 1) put(input, "turn_detection", JSONObject.NULL);
        return obj("type", "session.update", "session", obj("type", "transcription", "audio", obj("input", input)));
    }
    /** Whether a session tier lets the app end utterances (turn_detection null): else the server's VAD may end them too. */
    public static boolean manual(int tier) { return tier <= 1; }
    /** The hints as one short prompt line ("TradingView, 일봉, 주봉, 집, 회사"), "" none. */
    public static String prompt(List<String> hints) {
        StringBuilder b = new StringBuilder();
        for (String h : OpenAiVoice.keywords(hints)) {
            if (b.length() + h.length() + 2 > PROMPT_MOST) break;
            if (b.length() > 0) b.append(", ");
            b.append(h);
        }
        return b.toString();
    }
    public static JSONObject gptAppend(byte[] pcm24k) {
        return obj("type", "input_audio_buffer.append", "audio", Base64.getEncoder().encodeToString(pcm24k == null ? new byte[0] : pcm24k));
    }
    public static JSONObject gptCommit() { return obj("type", "input_audio_buffer.commit"); }

    // ── what the servers say ───────────────────────────────────────────────────────

    public enum Said {
        /** The socket takes audio now (Scribe session_started, GPT session.updated). */
        READY,
        /** GPT session.created: the session update goes out now. */
        CREATED,
        /** The words so far of the open segment, whole (Scribe partial_transcript; GPT deltas joined by the caller). */
        PARTIAL,
        /** A GPT delta: one more piece of the open item's words. */
        PIECE,
        /** The final words of one segment (Scribe committed_transcript; GPT .completed). */
        FINAL,
        /** GPT input_audio_buffer.committed: one more item whose words are coming. */
        COMMITTED,
        /** A refusal that will come again this run (the key, its credits, the terms): another recognizer hears. */
        REFUSED,
        /** The request's shape was refused (a field, a parameter): before READY a plainer session (GPT), else per utterance. */
        SHAPE,
        /** For now (rate, queue, the server): said, the next voice tries again. */
        BUSY,
        /** The session's time ran out: opened again at the next voice. */
        EXPIRED,
        /** Something to step over (a warning, a commit of an empty buffer, timestamps, an event not used). */
        NONE
    }
    /** One message read: what it is, its text (words, or the error's own words), and the error's code ("" none). */
    public record Event(Said said, String text, String code) {}

    public static Event read(Kind kind, String message) {
        JSONObject m;
        try { m = new JSONObject(message == null ? "" : message); } catch (Exception notJson) { return new Event(Said.NONE, "", ""); }
        return kind == Kind.SCRIBE ? scribe(m) : gpt(m);
    }
    private static Event scribe(JSONObject m) {
        String type = m.optString("message_type");
        String error = m.optString("error");
        return switch (type) {
            case "session_started" -> new Event(Said.READY, "", "");
            case "partial_transcript" -> new Event(Said.PARTIAL, words(m.optString("text")), "");
            case "committed_transcript" -> new Event(Said.FINAL, words(m.optString("text")), "");
            case "auth_error", "quota_exceeded", "unaccepted_terms" -> new Event(Said.REFUSED, error, type);
            case "rate_limited", "queue_overflow", "resource_exhausted", "commit_throttled", "transcriber_error" -> new Event(Said.BUSY, error, type);
            case "session_time_limit_exceeded" -> new Event(Said.EXPIRED, error, type);
            case "invalid_request", "input_error", "chunk_size_exceeded" -> new Event(Said.SHAPE, error, type);
            // insufficient_audio_activity: nothing to write of what was sent (a commit of a breath): no words.
            case "insufficient_audio_activity" -> new Event(Said.FINAL, "", type);
            case "error" -> new Event(Said.BUSY, error, type);
            default -> new Event(Said.NONE, "", type);
        };
    }
    private static Event gpt(JSONObject m) {
        String type = m.optString("type");
        return switch (type) {
            case "session.created" -> new Event(Said.CREATED, "", "");
            case "session.updated" -> new Event(Said.READY, "", "");
            case "conversation.item.input_audio_transcription.delta" -> new Event(Said.PIECE, m.optString("delta"), "");
            case "conversation.item.input_audio_transcription.completed" -> new Event(Said.FINAL, words(m.optString("transcript")), "");
            // An item that could not be written: no words for it (its error said in the log).
            case "conversation.item.input_audio_transcription.failed" -> new Event(Said.FINAL, "", errorText(m.optJSONObject("error")));
            case "input_audio_buffer.committed" -> new Event(Said.COMMITTED, "", "");
            case "error" -> gptError(m.optJSONObject("error"));
            default -> new Event(Said.NONE, "", "");
        };
    }
    private static Event gptError(JSONObject e) {
        if (e == null) return new Event(Said.BUSY, "", "");
        String code = (e.optString("code") + " " + e.optString("type")).toLowerCase(Locale.ROOT).strip();
        String message = errorText(e), low = message.toLowerCase(Locale.ROOT), param = e.optString("param").toLowerCase(Locale.ROOT);
        // A commit when the buffer is already empty (the server's VAD took it): nothing wrong.
        if (code.contains("commit_empty") || code.contains("buffer_too_small") || low.contains("buffer too small") || low.contains("buffer is empty")) return new Event(Said.NONE, message, code);
        if (code.contains("invalid_api_key") || code.contains("insufficient_quota") || code.contains("billing") || code.contains("model_not_found")
            || code.contains("authentication") || low.contains("incorrect api key") || low.contains("does not have access to model")) return new Event(Said.REFUSED, message, code);
        if (code.contains("rate_limit") || code.contains("server_error") || code.contains("overloaded")) return new Event(Said.BUSY, message, code);
        if (code.contains("session_expired") || low.contains("maximum duration")) return new Event(Said.EXPIRED, message, code);
        if (code.contains("invalid") || code.contains("unknown_parameter") || code.contains("unsupported") || !param.isEmpty()) return new Event(Said.SHAPE, message, code);
        return new Event(Said.BUSY, message, code);
    }
    private static String errorText(JSONObject e) { return e == null ? "" : e.optString("message").strip(); }
    /** The words on one line; "" for punctuation or a bracketed sound alone ("(웃음)", "[music]"). */
    public static String words(String text) {
        String t = (text == null ? "" : text).replaceAll("[\\(\\[（【][^\\)\\]）】]{1,24}[\\)\\]）】]", " ").replaceAll("\\s+", " ").strip();
        return t.replaceAll("[\\p{P}\\p{S}\\s]", "").isEmpty() ? "" : t;
    }

    // ── a refused socket ─────────────────────────────────────────────────────────

    /**
     * Why a connection that never opened was turned down, from the HTTP status the socket library put in its close reason
     * (RealtimeVoice.refused): the key (401, 403), the money (402, 429 for OpenAI's quota), no such endpoint for this key
     * (404), or for now.
     */
    public static Said refusedOpen(int status) {
        if (status == 401 || status == 402 || status == 403) return Said.REFUSED;
        if (status == 404 || status == 400 || status == 422) return Said.SHAPE;
        return Said.BUSY;
    }
    /** The line for a refusal that ends this recognizer for the run (the bubble once, the phone log), as the per-utterance ones say it. */
    public static String refusedLine(Kind kind, String code, String text) {
        String c = code == null ? "" : code;
        if (kind == Kind.SCRIBE) return switch (c) {
            case "quota_exceeded" -> "ElevenLabs 크레딧이 다 됐어요";
            case "unaccepted_terms" -> "ElevenLabs 약관 동의가 필요해요 · ElevenLabs 웹에서 받아 주세요";
            default -> "ElevenLabs가 이 키를 받지 않아요 · 설정 → AI 연결 → ElevenLabs에서 키를 확인해 주세요";
        };
        if (c.contains("quota") || c.contains("billing")) return "OpenAI API 크레딧이 다 됐거나 결제가 막혔어요";
        if (c.contains("model")) return "이 API 키로는 GPT 실시간 받아쓰기를 쓸 수 없어요";
        return "OpenAI가 이 API 키를 받지 않아요 · 설정 → AI 연결 → OpenAI API에서 키를 확인해 주세요";
    }
    /** The line when the stream cannot be used and the same recognizer hears per utterance from now (this run). */
    public static String perUtterance(Kind kind, String why) {
        String w = why == null ? "" : why.strip();
        if (w.length() > 60) w = w.substring(0, 60) + "…";
        return (kind == Kind.SCRIBE ? "Scribe" : "GPT") + " 실시간 연결이 안 돼 말이 끝난 뒤 보내요" + (w.isEmpty() ? "" : " · " + w);
    }
    public static String name(Kind kind) { return kind == Kind.SCRIBE ? "Scribe 실시간" : "GPT 실시간 받아쓰기"; }

    private static JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) put(o, (String) kv[i], kv[i + 1]);
        return o;
    }
    private static void put(JSONObject o, String k, Object v) { try { o.put(k, v); } catch (Exception never) { throw new IllegalStateException(never); } }
}
