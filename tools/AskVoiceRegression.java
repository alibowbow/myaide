package dev.jun.gyeot.core;

import java.util.List;
import java.util.Set;
import org.json.JSONObject;

/**
 * 준: "디시전 되묻는 프리셋 음성은 Sulafat gemini-3.1-flash-tts-preview 이걸로 녹음해줘. 들퍼레 앱에서 자동 저장되게" (2026-12-03).
 * The request is Sulafat on gemini-3.1-flash-tts-preview with the question as said and nothing else; every question the mode
 * asks with no name in it is a preset (each with the quiet car's yes and the one over music), and the clip the mode looks up for
 * a question is the very file a preset was saved as; a refusal leaves the making for a while that fits it.
 */
public final class AskVoiceRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    private static JSONObject act(String tool, String k, Object v) { JSONObject a = new JSONObject(); a.put("tool", tool); if (k != null) a.put(k, v); return a; }
    /** What the service looks up for an act's question (VoiceControlService.sayAloud). */
    private static String lookedUp(JSONObject act, boolean playing) { return AskVoice.file(VoiceControl.spoken(VoiceControl.confirmQuestion(act, playing))); }

    public static void main(String[] args) {
        // The request: Sulafat, audio only, the words as said (no delivery note to be read aloud).
        JSONObject r = AskVoice.request("지금 앱을 닫을까요? 응 하시면 할게요");
        check("Sulafat".equals(r.getJSONObject("generationConfig").getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName")), "voice: " + r);
        check("AUDIO".equals(r.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0)), "audio only");
        check("지금 앱을 닫을까요? 응 하시면 할게요".equals(r.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")), "the words as said: " + r);
        check(GeminiSpeech.url(AskVoice.MODEL).endsWith("/models/gemini-3.1-flash-tts-preview:generateContent"), GeminiSpeech.url(AskVoice.MODEL));
        check(GeminiSpeech.VOICES.contains(AskVoice.VOICE) && GeminiSpeech.voice(AskVoice.VOICE).equals("Sulafat"), "a Gemini voice");

        // The file: one per question as said, stable, the spacing of the words aside.
        String a = AskVoice.file("길안내를 끌까요? 응 하시면 할게요");
        check(a.equals(AskVoice.file(" 길안내를 끌까요?  응 하시면 할게요 ")), "the same words, the same clip");
        check(!a.equals(AskVoice.file("길안내를 끌까요? 응 해 줘 라고 하시면 할게요")), "the yes over music is another clip");
        check(a.matches("ask-[0-9a-f]{24}\\.wav"), a);

        // The presets: the fixed questions, both yeses, nothing with a quote mark, the likeliest first.
        List<String> presets = AskVoice.presets();
        check(presets.size() == 34, "17 questions × 2: " + presets.size() + " " + presets);
        check(presets.get(0).equals("지금 앱을 닫을까요? 응 하시면 할게요") && presets.get(1).equals("지금 앱을 닫을까요? 응 해 줘 라고 하시면 할게요"), "앱 닫기 first: " + presets.subList(0, 2));
        check(presets.contains("길안내를 끌까요? 응 하시면 할게요") && presets.contains("홈 화면으로 갈까요? 응 해 줘 라고 하시면 할게요"), "길안내·홈");
        for (String p : presets) check(!p.matches(".*[‘’“”'\"·].*") && p.endsWith("할게요"), "said as a sentence: " + p);
        Set<String> files = AskVoice.presetFiles();
        check(files.size() == presets.size(), "one file each");
        // Each fixed question the mode asks is looked up as the very file its preset was saved as.
        String[][] fixed = {{"close_app", null, null}, {"navigate_end", null, null}, {"phone_key", "key", "home"}, {"phone_key", "key", "back"},
            {"phone_key", "key", "recents"}, {"phone_key", "key", "notifications"}, {"rotation", "mode", "landscape"}, {"rotation", "mode", "portrait"},
            {"rotation", "mode", "auto"}, {"email", null, null}, {"call", null, null}, {"message", null, null}, {"navigate", null, null}};
        for (String[] f : fixed) for (boolean playing : new boolean[]{false, true})
            check(files.contains(lookedUp(act(f[0], f[1], f[2]), playing)), "a preset: " + String.join(" ", f[0], String.valueOf(f[2])) + " " + playing);
        check(files.contains(lookedUp(act("video_fullscreen", "on", false), true)), "전체 화면에서 나오기");
        // A question with a name in it is no preset: it is made the first time it is asked.
        check(!files.contains(lookedUp(act("call", "who", "엄마"), false)), "엄마에게 전화: asked, then made");
        check(!files.contains(lookedUp(act("close_app", "app", "유튜브 뮤직"), false)), "‘유튜브 뮤직’ 닫기: asked, then made");

        // A refusal leaves the making for a while that fits it; a passing failure does not.
        check(AskVoice.backoff(429, "{\"error\":{\"message\":\"Quota exceeded for metric: generate_requests_per_model_per_day\"}}") == 6L * 3600_000, "the day's limit: hours");
        check(AskVoice.backoff(429, "Quota exceeded ... PerMinute") == 10L * 60_000, "a minute's limit: minutes");
        check(AskVoice.backoff(404, "models/gemini-3.1-flash-tts-preview is not found") == 24L * 3600_000, "a model this key cannot use: a day");
        check(AskVoice.backoff(403, "") == 24L * 3600_000 && AskVoice.backoff(503, "") == 15L * 60_000, "key, server");
        check(AskVoice.backoff(0, "") == 0 && AskVoice.backoff(200, "") == 0, "no network: the next start");
        check(AskVoice.why(404, "").contains(AskVoice.MODEL) && AskVoice.why(429, "").contains("한도") && AskVoice.why(403, "").contains("키"), "the reasons said");
        check(!AskVoice.why(403, "key=AIzaSyFAKE").contains("AIza"), "no key in the log");
        System.out.println("AskVoiceRegression: " + checks + " checks passed");
    }
}
