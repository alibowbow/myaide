package dev.jun.gyeot.core;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.json.JSONObject;

/**
 * 음성조작 받아쓰기 as it is said (core/LiveTranscribe; 준: "저기 선택메뉴들 모두 라이브로 바꿔줘"): ElevenLabs Scribe Realtime's
 * URL and messages (as its AsyncAPI page and event reference say: input_audio_chunk with audio_base_64, commit, sample_rate; the
 * manual commit an empty chunk that commits; partial and committed transcripts; the errors told apart), GPT Realtime Whisper's
 * (intent=transcription, the session update and its plainer tiers with turn_detection null and the prompt, the appends and the
 * commit, deltas and the completed words, a commit of an empty buffer stepped over), the words read back, a refused socket
 * told apart, the lines said, and which recognizer hears as it is said. Run by tools/build.py.
 */
public final class LiveTranscribeRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        scribe();
        gpt();
        refused();
        ways();
        order();
        System.out.println("LiveTranscribeRegression: " + checks + " checks passed");
    }

    private static void scribe() throws Exception {
        String url = LiveTranscribe.SCRIBE_URL;
        check(url.startsWith("wss://api.elevenlabs.io/v1/speech-to-text/realtime?"), "Scribe's realtime endpoint: " + url);
        for (String q : new String[]{"model_id=scribe_v3_live", "audio_format=pcm_16000", "language_code=ko", "commit_strategy=manual"})
            check(url.contains(q), "Scribe's URL says " + q + " (Scribe v3 Live: 준 \"Scribe v3 live자나 이걸 호출해야지\"): " + url);
        check(url.equals(LiveTranscribe.scribeUrl(false)), "v3 Live is the address");
        String old = LiveTranscribe.scribeUrl(true);
        check(old.contains("model_id=scribe_v2_realtime") && old.replace("scribe_v2_realtime", "scribe_v3_live").equals(url), "v2 Realtime when v3 Live is refused: the same address, only the model: " + old);
        check(LiveTranscribe.name(LiveTranscribe.Kind.SCRIBE).equals("Scribe v3 Live") && LiveTranscribe.name(LiveTranscribe.Kind.SCRIBE, true).equals("Scribe v2 Realtime")
            && LiveTranscribe.name(LiveTranscribe.Kind.GPT).equals("GPT Live Transcribe") && LiveTranscribe.name(LiveTranscribe.Kind.GPT, true).equals("GPT Realtime Whisper"), "each by its model's name");
        check(LiveTranscribe.scribeOld("HTTP 400").equals("이 키로 Scribe v3 Live를 열 수 없어 Scribe v2 Realtime으로 들어요 · HTTP 400"), "the switch said");
        check(!url.contains("keyterms") && !url.contains("token="), "no keyterms (they cost more) and the key never in the URL");
        byte[] pcm = {1, 2, 3, (byte) 0xff};
        JSONObject chunk = LiveTranscribe.scribeChunk(pcm);
        check("input_audio_chunk".equals(chunk.getString("message_type")), "an audio chunk");
        check(java.util.Arrays.equals(pcm, Base64.getDecoder().decode(chunk.getString("audio_base_64"))), "the PCM as it is, in base64");
        check(!chunk.getBoolean("commit") && chunk.getInt("sample_rate") == 16000, "not a commit, 16 kHz");
        check(chunk.length() == 4, "only the four documented fields (previous_text never: only allowed on the first chunk)");
        JSONObject commit = LiveTranscribe.scribeCommit();
        check("input_audio_chunk".equals(commit.getString("message_type")) && commit.getBoolean("commit") && commit.getString("audio_base_64").isEmpty() && commit.getInt("sample_rate") == 16000,
            "the manual commit: an empty chunk that commits " + commit);

        LiveTranscribe.Event e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"session_started\",\"session_id\":\"s1\",\"config\":{\"sample_rate\":16000}}");
        check(e.said() == LiveTranscribe.Said.READY, "session_started: ready");
        e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"partial_transcript\",\"text\":\"다음\"}");
        check(e.said() == LiveTranscribe.Said.PARTIAL && "다음".equals(e.text()), "a partial: the words so far");
        e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"committed_transcript\",\"text\":\"다음 곡\"}");
        check(e.said() == LiveTranscribe.Said.FINAL && "다음 곡".equals(e.text()), "committed: the final words");
        e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"committed_transcript\",\"text\":\"(음악)\"}");
        check(e.said() == LiveTranscribe.Said.FINAL && e.text().isEmpty(), "a bracketed sound alone is no words");
        e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"committed_transcript_with_timestamps\",\"text\":\"다음 곡\",\"words\":[]}");
        check(e.said() == LiveTranscribe.Said.NONE, "the timestamped copy is not the words twice");
        for (String type : new String[]{"auth_error", "quota_exceeded", "unaccepted_terms"}) {
            e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"" + type + "\",\"error\":\"no\"}");
            check(e.said() == LiveTranscribe.Said.REFUSED && type.equals(e.code()), type + ": refused for the run");
        }
        for (String type : new String[]{"rate_limited", "queue_overflow", "resource_exhausted", "commit_throttled", "transcriber_error", "error"}) {
            e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"" + type + "\",\"error\":\"busy\"}");
            check(e.said() == LiveTranscribe.Said.BUSY, type + ": for now");
        }
        for (String type : new String[]{"invalid_request", "input_error", "chunk_size_exceeded"}) {
            e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"" + type + "\",\"error\":\"bad\"}");
            check(e.said() == LiveTranscribe.Said.SHAPE && "bad".equals(e.text()), type + ": the shape refused");
        }
        check(LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"session_time_limit_exceeded\",\"error\":\"t\"}").said() == LiveTranscribe.Said.EXPIRED, "its time ran out: opened again");
        e = LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"insufficient_audio_activity\",\"error\":\"x\"}");
        check(e.said() == LiveTranscribe.Said.FINAL && e.text().isEmpty(), "too little voice: no words for it");
        check(LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "{\"message_type\":\"warning\",\"warning\":\"w\"}").said() == LiveTranscribe.Said.NONE, "a warning stepped over");
        check(LiveTranscribe.read(LiveTranscribe.Kind.SCRIBE, "not json").said() == LiveTranscribe.Said.NONE, "a broken message stepped over");
        check(LiveTranscribe.SCRIBE_IDLE_MS == 15_000, "ElevenLabs closes a socket that heard nothing for 15 s");
    }

    private static void gpt() throws Exception {
        check(LiveTranscribe.GPT_URL.equals("wss://api.openai.com/v1/realtime?intent=transcription"), "transcription intent, no model in the URL");
        List<String> hints = List.of("TradingView", "일봉", "주봉", "집", "<회사>");
        JSONObject full = LiveTranscribe.gptSession(0, hints);
        check("session.update".equals(full.getString("type")), "a session update");
        JSONObject session = full.getJSONObject("session");
        check("transcription".equals(session.getString("type")), "a transcription session");
        JSONObject input = session.getJSONObject("audio").getJSONObject("input");
        JSONObject format = input.getJSONObject("format");
        check("audio/pcm".equals(format.getString("type")) && format.getInt("rate") == 24000, "24 kHz PCM");
        JSONObject t = input.getJSONObject("transcription");
        // gpt-live-transcribe (준: "Gpt모델도 라이브모델로 바꿨어?"): languages (plural, never with language), keywords.
        check("gpt-live-transcribe".equals(t.getString("model")), "GPT Live Transcribe, OpenAI's recommended streaming model: " + t);
        check(t.getJSONArray("languages").length() == 1 && "ko".equals(t.getJSONArray("languages").getString(0)) && !t.has("language"), "languages [ko], never language too: " + t);
        check(t.getJSONArray("keywords").toString().equals("[\"TradingView\",\"일봉\",\"주봉\",\"집\",\"회사\"]") && !t.has("prompt"), "the hints as literal keywords, no angle brackets: " + t);
        check(input.has("turn_detection") && input.isNull("turn_detection"), "turn_detection null: the app commits each utterance");
        check(full.toString().contains("\"turn_detection\":null"), "null written, not left out: " + full);
        JSONObject one = LiveTranscribe.gptSession(1, hints).getJSONObject("session").getJSONObject("audio").getJSONObject("input");
        check(!one.getJSONObject("transcription").has("keywords") && "gpt-live-transcribe".equals(one.getJSONObject("transcription").getString("model")) && one.isNull("turn_detection"), "tier 1: no keywords");
        // gpt-realtime-whisper when the live model is refused: as it was asked before.
        check(LiveTranscribe.OLD_TIER == 2 && LiveTranscribe.gptModel(1).equals("gpt-live-transcribe") && LiveTranscribe.gptModel(2).equals("gpt-realtime-whisper"), "tiers 2 on are gpt-realtime-whisper");
        JSONObject two = LiveTranscribe.gptSession(2, hints).getJSONObject("session").getJSONObject("audio").getJSONObject("input");
        JSONObject wt = two.getJSONObject("transcription");
        check("gpt-realtime-whisper".equals(wt.getString("model")) && "ko".equals(wt.getString("language")) && !wt.has("languages") && "TradingView, 일봉, 주봉, 집, 회사".equals(wt.getString("prompt")) && two.isNull("turn_detection"), "tier 2: Whisper with language and the hints as a prompt: " + two);
        JSONObject three = LiveTranscribe.gptSession(3, hints).getJSONObject("session").getJSONObject("audio").getJSONObject("input");
        check(!three.getJSONObject("transcription").has("prompt") && three.isNull("turn_detection"), "tier 3: no prompt");
        JSONObject four = LiveTranscribe.gptSession(4, hints).getJSONObject("session").getJSONObject("audio").getJSONObject("input");
        check(!four.has("turn_detection") && "ko".equals(four.getJSONObject("transcription").getString("language")), "tier 4: the server's VAD, Korean");
        JSONObject five = LiveTranscribe.gptSession(5, hints).getJSONObject("session").getJSONObject("audio").getJSONObject("input");
        check(five.getJSONObject("transcription").length() == 1, "tier 5: the model alone");
        check(LiveTranscribe.SESSION_TIERS == 6, "six tiers");
        check(LiveTranscribe.manual(0) && LiveTranscribe.manual(3) && !LiveTranscribe.manual(4) && !LiveTranscribe.manual(5), "tiers 0 to 3 commit by hand");
        check(LiveTranscribe.gptOld("model_not_found").equals("이 키로 GPT Live Transcribe를 열 수 없어 GPT Realtime Whisper로 들어요 · model_not_found"), "the switch said");
        JSONObject none = LiveTranscribe.gptSession(0, List.of()).getJSONObject("session").getJSONObject("audio").getJSONObject("input").getJSONObject("transcription");
        check(!none.has("keywords") && !none.has("prompt"), "no hints, no keywords");
        check(!LiveTranscribe.gptSession(2, List.of()).getJSONObject("session").getJSONObject("audio").getJSONObject("input").getJSONObject("transcription").has("prompt"), "no hints, no prompt");
        StringBuilder many = new StringBuilder();
        java.util.List<String> lots = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) lots.add("자주가는곳이름" + i);
        String p = LiveTranscribe.prompt(lots);
        check(p.length() <= LiveTranscribe.PROMPT_MOST && !p.endsWith(", "), "the prompt kept short: " + p.length());
        many.append(p);

        byte[] pcm = {9, 8, 7};
        JSONObject append = LiveTranscribe.gptAppend(pcm);
        check("input_audio_buffer.append".equals(append.getString("type")) && java.util.Arrays.equals(pcm, Base64.getDecoder().decode(append.getString("audio"))), "an append");
        check("input_audio_buffer.commit".equals(LiveTranscribe.gptCommit().getString("type")) && LiveTranscribe.gptCommit().length() == 1, "a commit");

        LiveTranscribe.Event e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"session.created\",\"session\":{}}");
        check(e.said() == LiveTranscribe.Said.CREATED, "created: the update goes out");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"session.updated\"}").said() == LiveTranscribe.Said.READY, "updated: ready");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"conversation.item.input_audio_transcription.delta\",\"item_id\":\"i1\",\"delta\":\"다음 \"}");
        check(e.said() == LiveTranscribe.Said.PIECE && "다음 ".equals(e.text()), "a delta: a piece as it is (spaces kept to join)");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"conversation.item.input_audio_transcription.completed\",\"item_id\":\"i1\",\"transcript\":\" 다음 곡. \"}");
        check(e.said() == LiveTranscribe.Said.FINAL && "다음 곡.".equals(e.text()), "completed: the whole words");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"input_audio_buffer.committed\",\"item_id\":\"i1\"}").said() == LiveTranscribe.Said.COMMITTED, "committed: an item coming");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"conversation.item.input_audio_transcription.failed\",\"item_id\":\"i1\",\"error\":{\"message\":\"x\"}}");
        check(e.said() == LiveTranscribe.Said.FINAL && e.text().isEmpty(), "a failed item: no words, the item done");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"input_audio_buffer.speech_started\"}").said() == LiveTranscribe.Said.NONE, "the server's VAD events stepped over");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"input_audio_buffer_commit_empty\",\"message\":\"Error committing input audio buffer: buffer too small.\"}}");
        check(e.said() == LiveTranscribe.Said.NONE, "a commit of an empty buffer is nothing wrong (the server's VAD took it)");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"unknown_parameter\",\"message\":\"Unknown parameter: 'session.audio.input.transcription.prompt'.\",\"param\":\"session.audio.input.transcription.prompt\"}}");
        check(e.said() == LiveTranscribe.Said.SHAPE, "an unknown parameter: the shape (a plainer session)");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"invalid_value\",\"message\":\"Invalid value\",\"param\":\"session.audio.input.turn_detection\"}}");
        check(e.said() == LiveTranscribe.Said.SHAPE, "an invalid value: the shape");
        e = LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"invalid_api_key\",\"message\":\"Incorrect API key provided\"}}");
        check(e.said() == LiveTranscribe.Said.REFUSED && e.code().contains("invalid_api_key"), "the key refused, before the invalid_ prefix reads it as the shape");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"insufficient_quota\",\"code\":\"insufficient_quota\",\"message\":\"quota\"}}").said() == LiveTranscribe.Said.REFUSED, "the money refused");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"model_not_found\",\"message\":\"The model does not exist\"}}").said() == LiveTranscribe.Said.REFUSED, "a model this key cannot use: refused");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"rate_limit_exceeded\",\"code\":\"rate_limit_exceeded\",\"message\":\"slow\"}}").said() == LiveTranscribe.Said.BUSY, "a rate limit: for now");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"session_expired\",\"message\":\"Your session hit the maximum duration of 60 minutes.\"}}").said() == LiveTranscribe.Said.EXPIRED, "the session's time: opened again");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\",\"error\":{\"type\":\"server_error\",\"message\":\"oops\"}}").said() == LiveTranscribe.Said.BUSY, "a server error: for now");
        check(LiveTranscribe.read(LiveTranscribe.Kind.GPT, "{\"type\":\"error\"}").said() == LiveTranscribe.Said.BUSY, "an error with nothing in it: for now");
    }

    private static void refused() {
        check(LiveTranscribe.refusedOpen(401) == LiveTranscribe.Said.REFUSED && LiveTranscribe.refusedOpen(403) == LiveTranscribe.Said.REFUSED && LiveTranscribe.refusedOpen(402) == LiveTranscribe.Said.REFUSED, "the key or the money");
        check(LiveTranscribe.refusedOpen(404) == LiveTranscribe.Said.SHAPE && LiveTranscribe.refusedOpen(400) == LiveTranscribe.Said.SHAPE, "no such endpoint or shape for this key: per utterance");
        check(LiveTranscribe.refusedOpen(429) == LiveTranscribe.Said.BUSY && LiveTranscribe.refusedOpen(503) == LiveTranscribe.Said.BUSY, "for now");
        check(LiveTranscribe.refusedLine(LiveTranscribe.Kind.SCRIBE, "quota_exceeded", "").equals("ElevenLabs 크레딧이 다 됐어요"), "Scribe's credits");
        check(LiveTranscribe.refusedLine(LiveTranscribe.Kind.SCRIBE, "auth_error", "Double check your API key").equals("ElevenLabs가 이 키를 받지 않아요 · 설정 → AI 연결 → ElevenLabs에서 키를 확인해 주세요"), "Scribe's key, as the per-utterance Scribe says it");
        check(LiveTranscribe.refusedLine(LiveTranscribe.Kind.GPT, "insufficient_quota", "").startsWith("OpenAI API 크레딧이 다 됐거나"), "GPT's credits");
        check(LiveTranscribe.refusedLine(LiveTranscribe.Kind.GPT, "invalid_api_key", "x").equals("OpenAI가 이 API 키를 받지 않아요 · 설정 → AI 연결 → OpenAI API에서 키를 확인해 주세요"), "GPT's key");
        check(LiveTranscribe.refusedLine(LiveTranscribe.Kind.GPT, "model_not_found", "x").equals("이 API 키로는 GPT Realtime Whisper를 쓸 수 없어요"), "GPT's model");
        String line = LiveTranscribe.perUtterance(LiveTranscribe.Kind.GPT, "x".repeat(100));
        check(line.startsWith("GPT Live Transcribe 연결이 안 돼 말이 끝난 뒤 보내요 · ") && line.length() < 110, "per utterance from now, the reason cut: " + line);
        check(LiveTranscribe.perUtterance(LiveTranscribe.Kind.SCRIBE, "").equals("Scribe v3 Live 연결이 안 돼 말이 끝난 뒤 보내요"), "Scribe's");
        check(LiveTranscribe.words("  다음   곡  ").equals("다음 곡") && LiveTranscribe.words("…!").isEmpty() && LiveTranscribe.words("[music]").isEmpty(), "words on one line");
    }

    private static void order() {
        java.util.Set<String> none = java.util.Set.of();
        check(VoiceControl.order("", "").equals(List.of("gemini", "scribe", "gpt", "whisper", "phone")), "Gemini, then the live backups, Whisper, the phone: " + VoiceControl.order("", ""));
        check(VoiceControl.order("", "whisper").equals(List.of("gemini", "whisper", "scribe", "gpt", "phone")), "a backup put first");
        check(VoiceControl.order("", "gemini").equals(VoiceControl.order("", "")), "Gemini is no backup");
        check(VoiceControl.order("gpt", "").equals(List.of("gpt", "gemini", "scribe", "whisper", "phone")), "a primary set (tests, older versions) then Gemini");
        check(VoiceControl.backups("").equals(List.of("scribe", "gpt", "whisper", "phone")), "the backups");
        check(VoiceControl.backupLine(VoiceControl.backups("")).equals("Scribe → GPT → Whisper → 휴대폰"), VoiceControl.backupLine(VoiceControl.backups("")));
        List<String> o = VoiceControl.order("", "");
        check(VoiceControl.next(o, id -> true, none).equals("gemini"), "Gemini first");
        check(VoiceControl.next(o, id -> !id.equals("gemini"), none).equals("scribe"), "no Gemini key: the first backup with its key");
        check(VoiceControl.next(o, id -> id.equals("whisper") || id.equals("phone"), none).equals("whisper"), "no paid backup key: Whisper");
        check(VoiceControl.next(o, id -> true, java.util.Set.of("gemini", "scribe")).equals("gpt"), "the failed ones passed over");
        check(VoiceControl.next(o, id -> false, none).isEmpty(), "none");
        check(VoiceControl.batchBackup(o, id -> true, none, "gemini").equals("scribe"), "a lost utterance: the first that writes one");
        check(VoiceControl.batchBackup(o, id -> true, none, "scribe").equals("gpt"), "not the one that lost it");
        check(VoiceControl.batchBackup(o, id -> id.equals("phone") || id.equals("gemini"), none, "gemini").isEmpty(), "the phone's recognizer writes no sound it is given");
        check(VoiceControl.sttNote("gemini", "scribe").equals("Gemini 키가 없어서 Scribe로 들어요"), VoiceControl.sttNote("gemini", "scribe"));
    }

    private static void ways() {
        check(VoiceControl.sttWay(VoiceControl.STT_GEMINI).equals("실시간"), "Gemini as it is said");
        check(VoiceControl.sttWay(VoiceControl.STT_SCRIBE).equals("실시간"), "Scribe as it is said");
        check(VoiceControl.sttWay(VoiceControl.STT_GPT).equals("실시간"), "GPT as it is said");
        check(VoiceControl.sttWay(VoiceControl.STT_PHONE).equals("실시간"), "the phone's recognizer writes as it goes");
        check(VoiceControl.sttWay(VoiceControl.STT_WHISPER).equals("말 끝나고"), "Groq Whisper has no streaming: after the utterance");
        check(new String("말".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8).equals("말"), "UTF-8 source");
    }
}
