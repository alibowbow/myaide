package dev.jun.gyeot.core;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.json.JSONObject;

/**
 * ElevenLabs Scribe (core/Scribe; 준: "일레븐랩스 스크라이브를 추가하자"): the request one utterance makes (multipart: model_id,
 * language_code, tag_audio_events off, the WAV as file), the words read back (audio events and punctuation alone are no words),
 * ElevenLabs' refusals told apart (the key, its permission, its credits end Scribe for the run; busy and the rest do not), the line
 * each says, the month's credits, and 음성조작 모드's recognizer order with Scribe in it. The bodies are written as ElevenLabs'
 * docs describe them (this cloud cannot reach elevenlabs.io). Run by tools/build.py.
 */
public final class ScribeRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        form();
        words();
        refusals();
        credits();
        recognizers();
        System.out.println("ScribeRegression: " + checks + " checks passed");
    }

    private static void form() {
        byte[] wav = {'R', 'I', 'F', 'F', 0, 1, 2, (byte) 0xff};
        byte[] body = Scribe.form("B0", wav);
        String text = new String(body, StandardCharsets.ISO_8859_1);
        check(text.startsWith("--B0\r\nContent-Disposition: form-data; name=\"model_id\"\r\n\r\nscribe_v3\r\n"), "model_id first, Scribe v3 (준: \"Scribe v3 live자나\"): " + text);
        check(new String(Scribe.form("B0", wav, Scribe.OLD), StandardCharsets.ISO_8859_1).startsWith("--B0\r\nContent-Disposition: form-data; name=\"model_id\"\r\n\r\nscribe_v2\r\n"), "Scribe v2 when v3 is refused");
        check(Scribe.modelRefused(400, "{\"detail\":{\"status\":\"invalid_model\",\"message\":\"Model scribe_v3 is not available\"}}"), "a 400 naming the model: v2 asks again");
        check(Scribe.modelRefused(422, "{\"detail\":[{\"msg\":\"model_id: unexpected value\"}]}"), "a 422 on model_id");
        check(!Scribe.modelRefused(401, "{\"detail\":{\"status\":\"invalid_api_key\",\"message\":\"model\"}}"), "the key is not the model");
        check(!Scribe.modelRefused(400, "{\"detail\":{\"status\":\"invalid_audio\",\"message\":\"audio too short\"}}"), "the audio is not the model");
        check(!Scribe.modelRefused(429, "model busy"), "busy is not the model");
        check(text.contains("name=\"language_code\"\r\n\r\nko\r\n"), "Korean said");
        check(text.contains("name=\"tag_audio_events\"\r\n\r\nfalse\r\n"), "no audio events asked for");
        check(text.contains("name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n"), "the WAV as file");
        check(text.endsWith("\r\n--B0--\r\n"), "closed");
        int at = text.indexOf("audio/wav\r\n\r\n") + "audio/wav\r\n\r\n".length();
        for (int i = 0; i < wav.length; i++) check(body[at + i] == wav[i], "the WAV's bytes as they are, byte " + i);
        check(body.length == at + wav.length + "\r\n--B0--\r\n".length(), "nothing after the closing boundary");
        check(new String(Scribe.form("B1", null), StandardCharsets.UTF_8).contains("--B1--"), "no audio still a whole form");
        check(Scribe.URL.equals("https://api.elevenlabs.io/v1/speech-to-text"), "the batch endpoint");
        check(Scribe.SUBSCRIPTION.startsWith(Scribe.HOST + "/v1/user/"), "credits from the user's subscription");
        check(Scribe.MOST_BYTES == 16000 * 2 * 30, "30 seconds of 16 kHz mono at most");

        check(Scribe.keyLooksRight("sk_0123456789abcdef0123456789abcdef"), "a key");
        check(Scribe.keyLooksRight("  sk_0123456789abcdef0123  "), "pasted with spaces around");
        check(!Scribe.keyLooksRight("sk_short"), "too short");
        check(!Scribe.keyLooksRight("sk_0123456789 abcdef0123456789"), "two words");
        check(!Scribe.keyLooksRight(null), "nothing");
    }

    private static void words() throws Exception {
        check(Scribe.words(new JSONObject("{\"language_code\":\"kor\",\"language_probability\":0.98,\"text\":\"다음 곡\",\"words\":[]}")).equals("다음 곡"), "the text");
        check(Scribe.words(new JSONObject("{\"text\":\"  홈 화면   가 줘 \"}")).equals("홈 화면 가 줘"), "one line, spaces kept single");
        check(Scribe.words(new JSONObject("{\"text\":\"(웃음) 노래 멈춰\"}")).equals("노래 멈춰"), "an audio event is no word");
        check(Scribe.words(new JSONObject("{\"text\":\"[music] 소리 줄여 [applause]\"}")).equals("소리 줄여"), "bracketed events");
        check(Scribe.words(new JSONObject("{\"text\":\"(음악)\"}")).isEmpty(), "an event alone is nothing said");
        check(Scribe.words(new JSONObject("{\"text\":\"...\"}")).isEmpty(), "punctuation alone is nothing said");
        check(Scribe.words(new JSONObject("{\"text\":\"\"}")).isEmpty(), "empty");
        check(Scribe.words(new JSONObject("{}")).isEmpty(), "no text");
        check(Scribe.words(null).isEmpty(), "no answer");
        check(Scribe.words(new JSONObject("{\"text\":\"5분봉으로 바꿔 줘 (차트)\"}")).equals("5분봉으로 바꿔 줘"), "words before an event kept");
    }

    private static void refusals() {
        String quota = "{\"detail\":{\"status\":\"quota_exceeded\",\"message\":\"This request exceeds your quota of 10000. You have 12 credits remaining.\"}}";
        String badKey = "{\"detail\":{\"status\":\"invalid_api_key\",\"message\":\"Invalid API key\"}}";
        String noPermission = "{\"detail\":{\"status\":\"missing_permissions\",\"message\":\"The API key you used is missing the permission speech_to_text to execute this operation.\"}}";
        String validation = "{\"detail\":[{\"loc\":[\"body\",\"file\"],\"msg\":\"field required\",\"type\":\"value_error.missing\"}]}";
        check(Scribe.status(quota).equals("quota_exceeded"), "detail.status read");
        check(Scribe.status("not json").isEmpty(), "not JSON");
        check(Scribe.refusal(401, quota) == Scribe.Refusal.QUOTA, "quota by its status word, whatever the HTTP status");
        check(Scribe.refusal(401, badKey) == Scribe.Refusal.KEY, "the key");
        check(Scribe.refusal(401, "") == Scribe.Refusal.KEY, "401 with no body: the key");
        check(Scribe.refusal(401, noPermission) == Scribe.Refusal.PERMISSION, "the permission, though HTTP says 401");
        check(Scribe.refusal(403, "") == Scribe.Refusal.PERMISSION, "403");
        check(Scribe.refusal(402, "") == Scribe.Refusal.QUOTA, "402 payment");
        check(Scribe.refusal(401, "{\"detail\":{\"status\":\"detected_unusual_activity\"}}") == Scribe.Refusal.QUOTA, "the free tier blocked for unusual activity");
        check(Scribe.refusal(429, "{\"detail\":{\"status\":\"too_many_concurrent_requests\"}}") == Scribe.Refusal.BUSY, "too many at once");
        check(Scribe.refusal(429, "") == Scribe.Refusal.BUSY, "429");
        check(Scribe.refusal(503, "<html>") == Scribe.Refusal.BUSY, "the server");
        check(Scribe.refusal(422, validation) == Scribe.Refusal.OTHER, "a bad request");
        for (Scribe.Refusal r : Scribe.Refusal.values()) check(r.lasting() == Set.of(Scribe.Refusal.KEY, Scribe.Refusal.PERMISSION, Scribe.Refusal.QUOTA).contains(r), "lasting: " + r);

        check(Scribe.message(quota).startsWith("This request exceeds your quota"), "ElevenLabs' own words");
        check(Scribe.message(quota).length() <= 81, "cut to a line");
        check(Scribe.message(validation).equals("field required"), "a validation error's msg");
        check(Scribe.message("{\"detail\":\"Not Found\"}").equals("Not Found"), "a plain detail");
        check(Scribe.message("<html>").isEmpty(), "not JSON");

        check(Scribe.said(Scribe.Refusal.KEY, 401, badKey).contains("설정 → AI 연결 → ElevenLabs"), "the key: where to fix it");
        check(Scribe.said(Scribe.Refusal.PERMISSION, 401, noPermission).contains("Speech to Text"), "the permission named");
        check(Scribe.said(Scribe.Refusal.QUOTA, 401, quota).contains("크레딧") && Scribe.said(Scribe.Refusal.QUOTA, 401, quota).contains("exceeds your quota"), "credits, with ElevenLabs' words");
        check(Scribe.said(Scribe.Refusal.BUSY, 429, "").contains("HTTP 429"), "busy with its status");
        check(Scribe.said(Scribe.Refusal.OTHER, 422, validation).contains("HTTP 422 · field required"), "the rest with status and words");
        for (Scribe.Refusal r : Scribe.Refusal.values()) {
            String line = Scribe.said(r, 401, "{\"detail\":{\"status\":\"x\",\"message\":\"sk_secret_should_not_matter\"}}");
            check(!line.contains("xi-api-key"), "no header named: " + line);
        }
        Scribe.Refused refused = new Scribe.Refused(Scribe.Refusal.QUOTA, 401, "line");
        check(refused.kind == Scribe.Refusal.QUOTA && refused.status == 401 && "line".equals(refused.getMessage()), "the exception carries kind, status and line");
    }

    private static void credits() throws Exception {
        // 2026-12-31 00:00 KST = 2026-12-30 15:00 UTC.
        long reset = java.time.ZonedDateTime.of(2026, 12, 31, 0, 0, 0, 0, java.time.ZoneId.of("Asia/Seoul")).toEpochSecond();
        String line = Scribe.credits(new JSONObject("{\"tier\":\"starter\",\"character_count\":1234,\"character_limit\":30000,\"next_character_count_reset_unix\":" + reset + "}"));
        check(line.equals("남은 크레딧 28,766 / 30,000 · 12월 31일에 다시 채워져요 · starter"), line);
        check(Scribe.credits(new JSONObject("{\"character_count\":0,\"character_limit\":10000}")).equals("남은 크레딧 10,000 / 10,000"), "no reset, no tier");
        // 준: "일레븐랩스 남은 크레딧이 안떠": what is left, low under a tenth, never below zero.
        Scribe.Credits c = Scribe.Credits.of(new JSONObject("{\"character_count\":9500,\"character_limit\":10000,\"tier\":\"free\"}"));
        check(c != null && c.left() == 500 && c.low() && c.detail().equals("free"), "a twentieth left is low");
        Scribe.Credits over = Scribe.Credits.of(new JSONObject("{\"character_count\":12000,\"character_limit\":10000}"));
        check(over != null && over.left() == 0 && over.low() && over.amount().equals("남은 크레딧 0 / 10,000"), "used past the limit is none left");
        check(!Scribe.Credits.of(new JSONObject("{\"character_count\":100,\"character_limit\":10000}")).low(), "plenty is not low");
        check(Scribe.Credits.of(new JSONObject("{\"detail\":{\"status\":\"missing_permissions\"}}")) == null, "no credits, no reading");
        check(Scribe.NO_USER_PERMISSION.contains("User") && Scribe.NO_USER_PERMISSION.contains("Access"), "why there are none says how to show them");
        check(Scribe.credits(new JSONObject("{\"detail\":{\"status\":\"missing_permissions\"}}")).isEmpty(), "no credits in the answer");
        check(Scribe.credits(null).isEmpty(), "nothing");
    }

    private static void recognizers() {
        check(VoiceControl.STTS.indexOf(VoiceControl.STT_SCRIBE) == 2, "Scribe after Whisper, before the phone's own");
        check(VoiceControl.sttLabel(VoiceControl.STT_SCRIBE).equals("ElevenLabs Scribe v3") && VoiceControl.liveLabel(VoiceControl.STT_SCRIBE).equals("ElevenLabs Scribe v3 Live"), "its names: per utterance (scribe_v3), and as 음성조작 hears with it (scribe_v3_live)");
        check(VoiceControl.sttShort(VoiceControl.STT_SCRIBE).equals("Scribe"), "short");
        check(VoiceControl.stt(VoiceControl.STT_SCRIBE, id -> true).equals(VoiceControl.STT_SCRIBE), "chosen and usable");
        check(VoiceControl.stt(VoiceControl.STT_SCRIBE, id -> !id.equals(VoiceControl.STT_SCRIBE)).equals(VoiceControl.STT_GEMINI), "no key: Gemini, the first that can");
        check(VoiceControl.stt(VoiceControl.STT_SCRIBE, id -> id.equals(VoiceControl.STT_PHONE)).equals(VoiceControl.STT_PHONE), "only the phone's own");
        check(VoiceControl.stt(VoiceControl.STT_GEMINI, id -> id.equals(VoiceControl.STT_SCRIBE)).equals(VoiceControl.STT_SCRIBE), "Gemini without a key, Scribe with one: Scribe");
        check(VoiceControl.sttNote(VoiceControl.STT_SCRIBE, VoiceControl.STT_GEMINI).equals("ElevenLabs 키가 없어서 Gemini로 들어요"), VoiceControl.sttNote(VoiceControl.STT_SCRIBE, VoiceControl.STT_GEMINI));
        check(VoiceControl.scribeDown("ElevenLabs가 이 키를 받지 않아요", VoiceControl.STT_WHISPER).equals("ElevenLabs가 이 키를 받지 않아요 · Whisper로 들어요"), "down, heard by the next");
        check(VoiceControl.scribeDown("", "").equals("ElevenLabs Scribe v3를 못 써요 · 음성조작을 껐어요"), "down with none left");
        check(VoiceControl.OWNER_PHONE_STT.contains("Scribe"), "내 목소리만 듣기 names Scribe among the recognizers that check");
    }
}
