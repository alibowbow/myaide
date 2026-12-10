package dev.jun.gyeot.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.json.JSONObject;

/**
 * OpenAI's voice models on the API key, each in its own place (core/OpenAiVoice; 준: "이런걸 해당기능에서 선택할 수는 없어?",
 * "Api"): GPT 실시간 음성's model (gpt-realtime-2.1 or -mini) and what it connects with; the interpreter's GPT Realtime Translate
 * (one session per listener's language, 24 kHz PCM16 both ways, the 13 languages it speaks, its events); 음성조작's GPT Transcribe
 * (multipart with languages[] and keywords[], the words read back, OpenAI's refusals told apart) and its place among the
 * recognizers. The shapes follow OpenAI's cookbook (this cloud cannot reach api.openai.com). Run by tools/build.py.
 */
public final class OpenAiVoiceRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        realtime();
        translate();
        upsample();
        transcribe();
        refusals();
        recognizers();
        System.out.println("OpenAiVoiceRegression: " + checks + " checks passed");
    }

    private static void realtime() {
        check(OpenAiVoice.realtimeModel("").equals("gpt-realtime-2.1"), "the default");
        check(OpenAiVoice.realtimeModel("gpt-realtime-2.1-mini").equals("gpt-realtime-2.1-mini"), "mini kept");
        // Any realtime model a list offered is kept (준: "저 모델들이 엄청 많을텐데 다 누락"); what is no realtime model is the default.
        check(OpenAiVoice.realtimeModel("gpt-4o-realtime-preview").equals("gpt-4o-realtime-preview"), "an older realtime model kept");
        check(OpenAiVoice.realtimeModel("gpt-4o-transcribe").equals("gpt-realtime-2.1"), "a transcriber is no talk: the default");
        check(OpenAiVoice.realtimeModel("gpt-realtime-translate").equals("gpt-realtime-2.1"), "the translator is no talk: the default");
        check(OpenAiVoice.realtimeModel("gpt-live-1.1-codex").equals("gpt-realtime-2.1"), "GPT-Live is its own protocol: the default");
        check(OpenAiVoice.realtimeName("gpt-4o-realtime-preview").equals("GPT-4o Realtime preview"), "a listed one's name · " + OpenAiVoice.realtimeName("gpt-4o-realtime-preview"));
        check(OpenAiVoice.realtimeUrl("gpt-realtime-2.1-mini").equals("wss://api.openai.com/v1/realtime?model=gpt-realtime-2.1-mini"), "the socket of mini");
        check(OpenAiVoice.realtimeUrl(null).equals(RealtimeVoice.Kind.GPT.url()), "the default socket is the one GPT always used");
        check(RealtimeVoice.Kind.GPT.model.equals(OpenAiVoice.REALTIME), "the voice's own model is the default");
        check(OpenAiVoice.realtimeName("gpt-realtime-2.1-mini").equals("GPT Realtime 2.1 mini"), "its name");
        check(OpenAiVoice.realtime("gpt-realtime-2.1-mini") && !OpenAiVoice.realtime("gpt-live-1.1-codex"), "which are realtime models");
        check(OpenAiVoice.link("api").equals(OpenAiVoice.LINK_API) && OpenAiVoice.link("").equals(OpenAiVoice.LINK_CODEX) && OpenAiVoice.link("x").equals(OpenAiVoice.LINK_CODEX), "the sign-in unless the key was picked");
    }

    private static void translate() {
        check(OpenAiVoice.TRANSLATE_URL.equals("wss://api.openai.com/v1/realtime/translations?model=gpt-realtime-translate"), "the translations socket");
        check(OpenAiVoice.TRANSLATE_TARGETS.size() == 13, "13 languages out");
        for (String code : new String[]{"ko", "en", "ja", "zh", "es", "fr", "de", "vi", "id", "ru", "pt", "it", "hi"}) check(OpenAiVoice.translatesTo(code), "speaks " + code);
        check(OpenAiVoice.translatesTo("ko-KR") && OpenAiVoice.translatesTo("ZH"), "a region or a case is the same language");
        check(!OpenAiVoice.translatesTo("th") && !OpenAiVoice.translatesTo("ar") && !OpenAiVoice.translatesTo(null), "Thai and Arabic it hears but does not speak");
        // Every language the interpreter offers is either spoken or named as not.
        for (String[] l : InterpreterConfig.LANGUAGES) check(OpenAiVoice.translatesTo(l[2]) || l[2].equals("th") || l[2].equals("ar"), "the interpreter's " + l[2]);
        check(OpenAiVoice.unspoken(new InterpreterConfig("ko", "th", InterpreterConfig.AUTO).targets()).equals(List.of("th")), "Korean ↔ Thai: Thai cannot be spoken");
        check(OpenAiVoice.unspoken(new InterpreterConfig("ko", "en", InterpreterConfig.AUTO).targets()).isEmpty(), "Korean ↔ English: both spoken");
        check(OpenAiVoice.unspoken(new InterpreterConfig("ar", "ko", InterpreterConfig.A_TO_B).targets()).isEmpty(), "Arabic → Korean: only Korean is spoken");

        JSONObject first = OpenAiVoice.translateSession("en", true);
        check(first.optString("type").equals("session.update"), "a session update");
        JSONObject audio = first.optJSONObject("session").optJSONObject("audio");
        check(audio.optJSONObject("output").optString("language").equals("en"), "the listener's language: " + first);
        check(audio.optJSONObject("input").optJSONObject("transcription").optString("model").equals("gpt-realtime-whisper"), "the speaker's words written on the first direction");
        check(audio.optJSONObject("input").optJSONObject("noise_reduction").optString("type").equals("near_field"), "near field");
        check(!first.optJSONObject("session").has("instructions") && !first.optJSONObject("session").has("voice") && !audio.optJSONObject("output").has("voice"), "no prompt and no voice: it takes neither");
        JSONObject second = OpenAiVoice.translateSession("ko-KR", false);
        check(!second.optJSONObject("session").optJSONObject("audio").optJSONObject("input").has("transcription"), "the second direction writes nothing (one stream of the speaker's words)");
        check(second.optJSONObject("session").optJSONObject("audio").optJSONObject("output").optString("language").equals("ko"), "ko-KR as ko");

        byte[] pcm = {1, 2, 3, 4};
        JSONObject append = OpenAiVoice.translateAudio(pcm);
        check(append.optString("type").equals("session.input_audio_buffer.append"), "appended");
        check(java.util.Arrays.equals(Base64.getDecoder().decode(append.optString("audio")), pcm), "base64 of the PCM");
        check(OpenAiVoice.translateClose().optString("type").equals("session.close"), "closed by the client");

        OpenAiVoice.Event said = OpenAiVoice.event("{\"type\":\"session.output_audio.delta\",\"delta\":\"" + Base64.getEncoder().encodeToString(new byte[]{9, 8, 7, 6}) + "\"}");
        check(said.kind() == OpenAiVoice.Said.AUDIO && java.util.Arrays.equals(said.audio(), new byte[]{9, 8, 7, 6}), "translated speech");
        check(OpenAiVoice.event("{\"type\":\"session.output_transcript.delta\",\"delta\":\"Hello\"}").text().equals("Hello"), "its words");
        check(OpenAiVoice.event("{\"type\":\"session.input_transcript.delta\",\"delta\":\"안녕\"}").kind() == OpenAiVoice.Said.INPUT_TEXT, "the speaker's words");
        check(OpenAiVoice.event("{\"type\":\"session.updated\",\"session\":{}}").kind() == OpenAiVoice.Said.READY, "ready when updated");
        check(OpenAiVoice.event("{\"type\":\"session.created\"}").kind() == OpenAiVoice.Said.READY, "ready when created");
        check(OpenAiVoice.event("{\"type\":\"session.closed\"}").kind() == OpenAiVoice.Said.CLOSED, "closed by the server");
        OpenAiVoice.Event error = OpenAiVoice.event("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"code\":\"unsupported_language\",\"message\":\"Language xx is not supported.\"}}");
        check(error.kind() == OpenAiVoice.Said.ERROR && error.text().equals("Language xx is not supported. (unsupported_language)"), error.text());
        check(OpenAiVoice.event("not json").kind() == OpenAiVoice.Said.OTHER, "not JSON is nothing");
        check(OpenAiVoice.event("{\"type\":\"session.output_audio.delta\",\"delta\":\"%%%\"}").audio().length == 0, "bad base64 is no sound, not a crash");
        check(OpenAiVoice.engine("gpt").equals(OpenAiVoice.ENGINE_GPT) && OpenAiVoice.engine(null).equals(OpenAiVoice.ENGINE_GEMINI), "Gemini unless GPT was picked");
    }

    private static byte[] pcm(short... samples) {
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) { out[2 * i] = (byte) samples[i]; out[2 * i + 1] = (byte) (samples[i] >> 8); }
        return out;
    }
    private static short[] samples(byte[] pcm) {
        short[] out = new short[pcm.length / 2];
        for (int i = 0; i < out.length; i++) out[i] = (short) ((pcm[2 * i] & 0xff) | (pcm[2 * i + 1] << 8));
        return out;
    }
    private static void upsample() {
        // 100 ms of 16 kHz is 100 ms of 24 kHz, chunk after chunk.
        OpenAiVoice.Upsampler up = new OpenAiVoice.Upsampler();
        int in = 0, out = 0;
        for (int c = 0; c < 50; c++) { out += up.push(new byte[3200]).length; in += 3200; check(Math.abs(out - in * 3 / 2) <= 4, "kept at 3:2 after chunk " + c + ": " + out + " for " + in); }
        // A straight line stays straight across the chunks' edges (no click where one chunk ends).
        OpenAiVoice.Upsampler line = new OpenAiVoice.Upsampler();
        List<Short> all = new ArrayList<>();
        short v = 0;
        for (int c = 0; c < 4; c++) {
            short[] chunk = new short[160]; for (int i = 0; i < chunk.length; i++) chunk[i] = v += 30;
            for (short s : samples(line.push(pcm(chunk)))) all.add(s);
        }
        for (int i = 1; i < all.size(); i++) check(Math.abs(all.get(i) - all.get(i - 1) - 20) <= 1, "a ramp of 30 per 16 kHz sample is 20 per 24 kHz sample at " + i + ": " + all.get(i - 1) + " → " + all.get(i));
        check(all.get(0) == 30, "starts on the first sample");
        check(new OpenAiVoice.Upsampler().push(new byte[0]).length == 0 && new OpenAiVoice.Upsampler().push(null).length == 0, "nothing in, nothing out");
        short[] loud = samples(new OpenAiVoice.Upsampler().push(pcm((short) 32767, (short) -32768, (short) 32767, (short) -32768)));
        for (short s : loud) check(s >= -32768 && s <= 32767, "never past 16 bits");
    }

    private static void transcribe() {
        check(OpenAiVoice.TRANSCRIBE_URL.equals("https://api.openai.com/v1/audio/transcriptions") && OpenAiVoice.TRANSCRIBE_MODEL.equals("gpt-transcribe"), "the endpoint and the model");
        List<String> kept = OpenAiVoice.keywords(List.of("TradingView", "일봉", "a<b>c", "두 줄\n이름", "  ", "TradingView", "x".repeat(61)));
        check(kept.equals(List.of("TradingView", "일봉", "abc", "두 줄 이름")), "one line each, no < or >, no blank, no repeat, not too long: " + kept);
        List<String> many = new ArrayList<>(); for (int i = 0; i < 30; i++) many.add("곳" + i);
        check(OpenAiVoice.keywords(many).size() == OpenAiVoice.MOST_KEYWORDS, "at most 20");
        check(OpenAiVoice.keywords(null).isEmpty(), "none");
        byte[] wav = {'R', 'I', 'F', 'F', 0, 1, 2, (byte) 0xff};
        byte[] body = OpenAiVoice.transcribeForm("B0", wav, List.of("TradingView", "일봉"));
        String text = new String(body, StandardCharsets.UTF_8);
        check(text.startsWith("--B0\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\ngpt-transcribe\r\n"), "model first: " + text);
        check(text.contains("name=\"languages[]\"\r\n\r\nko\r\n"), "Korean as the expected language");
        check(!text.contains("name=\"language\""), "never language beside languages");
        check(text.contains("name=\"keywords[]\"\r\n\r\nTradingView\r\n") && text.contains("name=\"keywords[]\"\r\n\r\n일봉\r\n"), "each keyword its own field");
        check(!text.contains("name=\"prompt\""), "the hints as keywords, no prompt to give back");
        check(text.contains("name=\"response_format\"\r\n\r\njson\r\n"), "JSON back");
        check(text.contains("name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n"), "the WAV as file");
        String raw = new String(body, StandardCharsets.ISO_8859_1);
        int at = raw.indexOf("audio/wav\r\n\r\n") + "audio/wav\r\n\r\n".length();
        for (int i = 0; i < wav.length; i++) check(body[at + i] == wav[i], "the WAV's bytes as they are, byte " + i);
        check(raw.endsWith("\r\n--B0--\r\n"), "closed");
        check(!new String(OpenAiVoice.transcribeForm("B1", wav, List.of()), StandardCharsets.UTF_8).contains("keywords"), "no keyword field without hints");

        check(OpenAiVoice.words(new JSONObject("{\"text\":\"다음 곡\",\"languages\":[{\"code\":\"ko\"}]}")).equals("다음 곡"), "the words");
        check(OpenAiVoice.words(new JSONObject("{\"text\":\" 일봉으로\\n바꿔 줘 \"}")).equals("일봉으로 바꿔 줘"), "one line");
        check(OpenAiVoice.words(new JSONObject("{\"text\":\"...\"}")).isEmpty(), "punctuation alone is nothing");
        check(OpenAiVoice.words(new JSONObject("{\"text\":\"[음악]\"}")).isEmpty(), "a bracketed sound alone is nothing");
        check(OpenAiVoice.words(new JSONObject("{\"text\":\"\",\"languages\":[]}")).isEmpty(), "an empty answer (languages [] is no error)");
        check(OpenAiVoice.words(null).isEmpty(), "none");
    }

    private static void refusals() {
        check(OpenAiVoice.refusal(401, "{\"error\":{\"message\":\"Incorrect API key provided\",\"type\":\"invalid_request_error\",\"code\":\"invalid_api_key\"}}") == OpenAiVoice.Refusal.KEY, "a bad key");
        check(OpenAiVoice.refusal(429, "{\"error\":{\"message\":\"You exceeded your current quota\",\"type\":\"insufficient_quota\",\"code\":\"insufficient_quota\"}}") == OpenAiVoice.Refusal.QUOTA, "no credit is the money, not busy");
        check(OpenAiVoice.refusal(429, "{\"error\":{\"message\":\"Rate limit reached\",\"type\":\"requests\",\"code\":\"rate_limit_exceeded\"}}") == OpenAiVoice.Refusal.BUSY, "a rate limit is for now");
        check(OpenAiVoice.refusal(404, "{\"error\":{\"message\":\"The model `gpt-transcribe` does not exist or you do not have access to it.\",\"code\":\"model_not_found\"}}") == OpenAiVoice.Refusal.MODEL, "the model not open to the key");
        check(OpenAiVoice.refusal(403, "{\"error\":{\"message\":\"Project does not have access to model gpt-transcribe\"}}") == OpenAiVoice.Refusal.MODEL, "a project without the model");
        check(OpenAiVoice.refusal(503, "") == OpenAiVoice.Refusal.BUSY && OpenAiVoice.refusal(500, "oops") == OpenAiVoice.Refusal.BUSY, "the server, for now");
        check(OpenAiVoice.refusal(400, "{\"error\":{\"message\":\"Invalid file format.\"}}") == OpenAiVoice.Refusal.OTHER, "other");
        check(OpenAiVoice.Refusal.KEY.lasting() && OpenAiVoice.Refusal.QUOTA.lasting() && OpenAiVoice.Refusal.MODEL.lasting(), "key, model and money end it for the run");
        check(!OpenAiVoice.Refusal.BUSY.lasting() && !OpenAiVoice.Refusal.OTHER.lasting(), "busy and the rest do not");
        check(OpenAiVoice.said(OpenAiVoice.Refusal.KEY, 401, "").equals("OpenAI가 이 API 키를 받지 않아요 · 설정 → AI 연결 → OpenAI API에서 키를 확인해 주세요"), "the key's line");
        check(OpenAiVoice.said(OpenAiVoice.Refusal.BUSY, 429, "").equals("OpenAI가 지금 바빠요 (HTTP 429) · 다음 말은 다시 보내요"), "busy");
        String other = OpenAiVoice.said(OpenAiVoice.Refusal.OTHER, 400, "{\"error\":{\"message\":\"Invalid file format.\"}}");
        check(other.equals("GPT Transcribe가 받아쓰지 못했어요 (HTTP 400 · Invalid file format.)"), other);
        check(OpenAiVoice.said(OpenAiVoice.Refusal.QUOTA, 429, "{\"error\":{\"message\":\"You exceeded your current quota\",\"code\":\"insufficient_quota\"}}").startsWith("OpenAI API 크레딧이 다 됐거나"), "money");
        OpenAiVoice.Refused r = new OpenAiVoice.Refused(OpenAiVoice.Refusal.MODEL, 404, "line");
        check(r.kind == OpenAiVoice.Refusal.MODEL && r.status == 404 && "line".equals(r.getMessage()), "the exception carries kind, status and line");
    }

    private static void recognizers() {
        check(VoiceControl.STTS.equals(List.of(VoiceControl.STT_GEMINI, VoiceControl.STT_WHISPER, VoiceControl.STT_SCRIBE, VoiceControl.STT_GPT, VoiceControl.STT_PHONE)), "GPT after Scribe, before the phone's own: " + VoiceControl.STTS);
        check(VoiceControl.sttLabel(VoiceControl.STT_GPT).equals("GPT Transcribe") && VoiceControl.liveLabel(VoiceControl.STT_GPT).equals("GPT Live Transcribe"), "its names: per utterance, and as 음성조작 hears with it");
        check(VoiceControl.sttShort(VoiceControl.STT_GPT).equals("GPT"), "short");
        check(VoiceControl.stt(VoiceControl.STT_GPT, id -> true).equals(VoiceControl.STT_GPT), "chosen and usable");
        check(VoiceControl.stt(VoiceControl.STT_GPT, id -> !id.equals(VoiceControl.STT_GPT)).equals(VoiceControl.STT_GEMINI), "no key: Gemini");
        check(VoiceControl.sttNote(VoiceControl.STT_GPT, VoiceControl.STT_WHISPER).equals("OpenAI API 키가 없어서 Whisper로 들어요"), VoiceControl.sttNote(VoiceControl.STT_GPT, VoiceControl.STT_WHISPER));
        check(VoiceControl.sttDown(VoiceControl.STT_GPT, "OpenAI가 이 API 키를 받지 않아요", VoiceControl.STT_GEMINI).equals("OpenAI가 이 API 키를 받지 않아요 · Gemini로 들어요"), "down, heard by the next");
        check(VoiceControl.sttDown(VoiceControl.STT_GPT, "", "").equals("GPT Transcribe를 못 써요 · 음성조작을 껐어요"), "down with none left");
        check(VoiceControl.scribeDown("", "").equals("ElevenLabs Scribe v3를 못 써요 · 음성조작을 껐어요"), "Scribe's line as before");
        check(VoiceControl.OWNER_PHONE_STT.contains("GPT"), "내 목소리만 듣기 names GPT among the recognizers that check");
    }
}
