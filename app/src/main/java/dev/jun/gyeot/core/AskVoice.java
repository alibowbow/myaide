package dev.jun.gyeot.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONObject;

/**
 * 음성조작이 되묻는 말의 목소리 (준: "디시전 되묻는 프리셋 음성은 Sulafat gemini-3.1-flash-tts-preview 이걸로 녹음해줘. 들퍼레 앱에서
 * 자동 저장되게"): each question the mode says aloud is recorded once with Gemini's Sulafat voice on gemini-3.1-flash-tts-preview
 * and kept as a WAV file in the app; a saved clip is played, one not made yet is said by the phone's voice that once and made for
 * the next time. The questions that are always the same (presets) are made ahead, one at a time, spaced out for the free key.
 */
public final class AskVoice {
    public static final String MODEL = "gemini-3.1-flash-tts-preview";
    public static final String VOICE = "Sulafat";
    /** Between two requests: the free key's speech models allow a few a minute. */
    public static final long SPACING_MS = 21_000;
    /** A clip that is no preset and was not played for this long goes (a question with a name in it, asked once). */
    public static final long UNUSED_MS = 60L * 24 * 60 * 60 * 1000;
    private AskVoice() {}

    /** The saved file's name for the words as said: the model and voice are in it, so another voice is another clip. */
    public static String file(String said) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest((MODEL + "\n" + VOICE + "\n" + norm(said)).getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder("ask-");
            for (int i = 0; i < 12; i++) out.append(String.format(Locale.ROOT, "%02x", hash[i]));
            return out.append(".wav").toString();
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
    private static String norm(String said) { return said == null ? "" : said.replaceAll("\\s+", " ").strip(); }

    /** The request: the question as said, in Sulafat (no delivery note: it would be read aloud by some previews). */
    public static JSONObject request(String said) { return GeminiSpeech.request(norm(said), VOICE, null); }

    /**
     * The questions that never change, as said aloud (VoiceControl.spoken of VoiceControl.confirmQuestion), each with the quiet
     * car's yes and the one said over music, the likeliest first (준's logs: 앱 닫기, 길안내 끄기, 홈).
     */
    public static List<String> presets() {
        Set<String> out = new LinkedHashSet<>();
        List<JSONObject> acts = new ArrayList<>();
        acts.add(act("close_app"));
        acts.add(act("navigate_end"));
        acts.add(act("phone_key", "key", "home"));
        acts.add(act("phone_key", "key", "back"));
        acts.add(act("phone_key", "key", "recents"));
        acts.add(act("phone_key", "key", "notifications"));
        acts.add(act("video_fullscreen", "on", true));
        acts.add(act("video_fullscreen", "on", false));
        acts.add(act("rotation", "mode", "landscape"));
        acts.add(act("rotation", "mode", "portrait"));
        acts.add(act("rotation", "mode", "auto"));
        acts.add(act("navigate"));
        acts.add(act("call"));
        acts.add(act("message"));
        acts.add(act("email"));
        acts.add(act("share"));
        acts.add(act("macro"));
        for (JSONObject a : acts) {
            out.add(VoiceControl.spoken(VoiceControl.confirmQuestion(a, false)));
            out.add(VoiceControl.spoken(VoiceControl.confirmQuestion(a, true)));
        }
        return List.copyOf(out);
    }
    private static JSONObject act(String tool, Object... kv) {
        JSONObject a = new JSONObject();
        Jsons.put(a, "tool", tool);
        for (int i = 0; i + 1 < kv.length; i += 2) Jsons.put(a, (String) kv[i], kv[i + 1]);
        return a;
    }
    /** File names of the presets (they are kept however long they go unplayed). */
    public static Set<String> presetFiles() { Set<String> out = new LinkedHashSet<>(); for (String p : presets()) out.add(file(p)); return out; }

    /**
     * How long to leave the making after a refusal (ms): 0 for a passing failure (no network, a cut answer: tried again at the
     * next start), a few minutes for a minute's limit, hours for the day's limit, a day for a key or a model this key cannot use.
     */
    public static long backoff(int status, String body) {
        String b = body == null ? "" : body.toLowerCase(Locale.ROOT);
        if (status == 429) return b.contains("perday") || b.contains("per_day") || b.contains("per day") || b.contains("daily") ? 6L * 60 * 60 * 1000 : 10L * 60 * 1000;
        if (status == 400 || status == 401 || status == 403 || status == 404) return 24L * 60 * 60 * 1000;
        if (status >= 500) return 15L * 60 * 1000;
        return 0;
    }
    /** A short reason for the phone's log ("한도", "키", "모델") from the status. */
    public static String why(int status, String body) {
        String b = body == null ? "" : body.toLowerCase(Locale.ROOT);
        if (status == 429) return "Gemini 무료 한도에 걸림";
        if (status == 404 || b.contains("not found") || b.contains("is not supported")) return "이 키로 " + MODEL + "을 쓸 수 없음";
        if (status == 401 || status == 403) return "Gemini 키가 거절됨";
        if (status == 400) return "요청이 거절됨";
        if (status >= 500) return "Gemini 서버 오류";
        return status <= 0 ? "연결 안 됨" : "HTTP " + status;
    }
}
