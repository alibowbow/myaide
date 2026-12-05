package dev.jun.gyeot.core;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * 음성조작 모드's fast path (준: "반응속도가 느리고"): a clear short command the phone does safely by itself (the next or previous
 * song, pause, play again, the sound up, down, off and on, the screen brighter or darker, the home screen, back, the recent
 * apps, the notification panel, the screen held in landscape or portrait, the video in front in full screen: core/VoiceWords.key)
 * is done at once, with no AI request at all, as the same act BuddyActs runs. Only the whole utterance counts, and only one of these exact commands with at most a
 * polite ending: a song's line that has "다음" or "멈춰" in it is never one ("멈춰 버린 시간 속에", "다음 생에도 너를"), nor is
 * a command with anything else said (that goes to the AI). Plain Java (tools/VoiceControlRegression).
 */
public final class VoiceFast {
    private VoiceFast() {}

    /** The act and the bubble's line for one exact command. */
    public record Hit(JSONObject act, String say) {}

    /** Flat command (no spaces, no polite ending) → {tool, key, value, line}. */
    private static final Map<String, String[]> COMMANDS = new LinkedHashMap<>();
    private static void put(String tool, String key, String value, String line, String... said) { for (String s : said) COMMANDS.put(s, new String[]{tool, key, value, line}); }
    static {
        put("media", "command", "next", "다음 곡으로 넘겼어요", "다음곡", "다음노래", "다음곡으로", "다음노래로", "다음곡틀어", "다음노래틀어", "곡넘겨", "노래넘겨", "다음곡재생");
        put("media", "command", "previous", "이전 곡으로 돌렸어요", "이전곡", "이전노래", "앞곡", "앞에곡", "앞노래", "이전곡으로", "이전노래로", "이전곡틀어", "앞곡틀어", "이전곡재생");
        put("media", "command", "pause", "멈췄어요", "일시정지", "일시정지해", "노래멈춰", "음악멈춰", "음악정지", "노래정지", "노래꺼", "음악꺼", "재생멈춰");
        put("media", "command", "play", "다시 틀었어요", "다시틀어", "다시재생", "다시재생해", "이어서틀어", "음악다시틀어", "노래다시틀어", "음악다시재생");
        put("volume", "direction", "up", "소리를 키웠어요", "소리키워", "소리올려", "볼륨올려", "볼륨키워", "볼륨업", "소리크게", "소리좀키워", "소리더키워", "볼륨높여", "소리높여");
        put("volume", "direction", "down", "소리를 줄였어요", "소리줄여", "소리내려", "볼륨내려", "볼륨줄여", "볼륨다운", "소리작게", "소리좀줄여", "소리낮춰", "볼륨낮춰");
        put("volume", "direction", "mute", "소리를 껐어요", "음소거", "음소거해", "소리꺼");
        put("volume", "direction", "unmute", "소리를 다시 켰어요", "음소거해제", "음소거풀어", "소리켜");
        put("brightness", "direction", "up", "화면을 밝게 했어요", "화면밝게", "밝기올려", "밝기높여", "화면더밝게");
        put("brightness", "direction", "down", "화면을 어둡게 했어요", "화면어둡게", "밝기내려", "밝기낮춰", "밝기줄여", "화면더어둡게");
    }
    /** Polite endings and fillers taken off before the match ("다음 곡 틀어 줘요" → 다음곡틀어). */
    private static final Pattern ENDING = Pattern.compile("(?:해주세요|해줘요|해줄래|해줘|주세요|줘요|줄래|줘|해요|요|좀)$");
    private static final Pattern LEAD = Pattern.compile("^(?:좀|저기)");
    /** The longest utterance looked at (flat letters): a command is short; a longer line is the AI's (or a song's). */
    static final int MOST = 14;

    /**
     * The act for words that are exactly one such command; null for anything else (the AI decides), and always null while a
     * navigation prompt was just spoken (navVoice: "다음 안내" … is the navigation's; the AI hears it with that context). Only
     * commands that name what they act on (곡·노래·음악·소리·볼륨·화면·밝기) or are one word nothing else says (일시정지,
     * 음소거): a bare "넘겨", "멈춰", "정지", "재생", "밝게" is a fragment of talk, a DJ or a chorus as often as a command.
     */
    public static Hit match(String words, boolean navVoice) { return navVoice ? null : match(words); }
    public static Hit match(String words) {
        if (words == null) return null;
        String t = words.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·…~。，！？“”‘’「」]+", "");
        if (t.isEmpty()) return null;
        String[] c = null;
        if (t.length() <= MOST) {
            for (int i = 0; i < 2; i++) { String before = t; t = ENDING.matcher(t).replaceFirst(""); t = LEAD.matcher(t).replaceFirst(""); if (t.equals(before)) break; }
            c = COMMANDS.get(t);
        }
        // The phone's own keys and the screen's direction ("홈 화면 가줘", "내 폰 가로 모드로 바꿔 줘", "뒤로 가기", "알림창 내려 줘"):
        // 준's Gemini 디시전 had no such choice (ignore 50%, navigate to ‘홈’ 71%) and a model took 6 s for the rotation.
        if (c == null) c = VoiceWords.key(words);
        if (c == null) return null;
        try {
            JSONObject act = new JSONObject().put("tool", c[0]);
            if ("true".equals(c[2]) || "false".equals(c[2])) act.put(c[1], Boolean.parseBoolean(c[2])); else act.put(c[1], c[2]);
            return new Hit(act, c[3]);
        } catch (Exception never) { return null; }
    }
    /** The commands known, for the checks. */
    static java.util.Set<String> commands() { return COMMANDS.keySet(); }
}
