package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 음성조작 모드 with Gemini 디시전 as the judge (준: "혹시 디시전 모델로만 조작도 가능해? 음성인식만 다른걸로 하고", "Llm 안 거치고 바로
 * 조작", "Gemini 디시전"): the words heard go to one Gemini Decisions request (gemini-decision-1, DecisionPhone's endpoint) whose
 * answer is a choice from options the phone made: the media, sound, brightness, torch and quick-setting acts BuddyActs already
 * does, opening each of the phone's apps, tapping what the screen in front shows, and the acts that need words (where to go,
 * what to play, whom to call or text, a many-step phone job, an alarm or a timer), offered only when this utterance's own words
 * give them, cut out by rules here: Decision never writes text. "ignore" is always there (navigation prompts, lyrics, radio,
 * talk to someone else). A choice below DecisionPhone.CONFIDENT is nothing done. The act then goes the way any model's does
 * (VoiceControl.decide, confirmFirst, BuddyActs and its gates): nothing new is allowed; a tap on the screen goes through
 * PhoneService's gate and waits for a spoken yes as a call does when its label sends, calls or pays, or while music plays
 * (VoiceControl.confirmFirst "tap"). Plain Java (tools/VoiceControlRegression).
 */
public final class VoiceDecision {
    private VoiceDecision() {}

    /** An app on the phone: its name as shown and its package. */
    public record App(String label, String pkg) {}
    /** What the words give for the acts that need words ("" when they give nothing). */
    public record Parts(String destination, String query, String who, String text, int hour, int minute, int seconds) {
        public static final Parts NONE = new Parts("", "", "", "", -1, -1, -1);
    }
    /** The options and what each becomes: the act JSON {"act":"do","tool":…} (or {"act":"ignore"} / {"act":"stop"}). */
    public record Options(Map<String, String> criteria, Map<String, JSONObject> acts) {}
    /** The apps offered at most (the API takes 255 options in all). */
    public static final int APPS = 150;
    /** Screen elements offered at most. */
    public static final int TAPS = 40;

    // ── the words' parts, by rules ──────────────────────────────────────────────────

    private static final Pattern NAV = Pattern.compile("^(.{1,30}?)(?:으로|로|까지|에)?\\s*(?:길\\s*)?(?:안내|가자|가\\s*줘|가줘|길\\s*찾|네비|내비|가는\\s*길)");
    private static final Pattern PLAY = Pattern.compile("^(.{1,40}?)\\s*(?:노래|음악|곡|앨범|플레이리스트)?\\s*(?:좀\\s*)?(?:틀어|재생|들려)");
    private static final Pattern CALL = Pattern.compile("^(.{1,20}?)\\s*(?:한테|에게|께|님께)?\\s*(?:전화|통화)\\s*(?:해|걸|좀|해\\s*줘|걸어)");
    private static final Pattern TEXT = Pattern.compile("^(.{1,20}?)\\s*(?:한테|에게|께)\\s*(.{1,80}?)\\s*(?:이?라고|하고|고)\\s*(?:문자|메시지|메세지|카톡)");
    private static final Pattern ALARM = Pattern.compile("(오전|오후|아침|저녁|밤|새벽)?\\s*(\\d{1,2})\\s*시\\s*(?:(\\d{1,2})\\s*분|(반))?\\s*(?:에)?\\s*(?:알람|깨워)");
    private static final Pattern TIMER = Pattern.compile("(\\d{1,3})\\s*(초|분|시간)\\s*(?:짜리\\s*)?(?:타이머|뒤에\\s*알려|후에\\s*알려)");
    /** Words that name nothing to play or go to ("음악 틀어", "다시 틀어", "거기로 안내"). */
    private static final Pattern VAGUE = Pattern.compile("^(?:음악|노래|곡|아무거나|다시|계속|그거|이거|저거|거기|여기|좀|그|저|뭐|아무|다음|이전)?$");

    /** The parts the words give, cut out of them as said (trimmed, never reworded). */
    public static Parts parts(String words) {
        String w = words == null ? "" : words.strip().replaceAll("[.!?。！？]+$", "");
        String destination = cut(NAV, w, 1), query = cut(PLAY, w, 1), who = "", text = "";
        Matcher t = TEXT.matcher(w);
        if (t.find()) { who = t.group(1).strip(); text = t.group(2).strip(); }
        else who = cut(CALL, w, 1);
        int hour = -1, minute = -1, seconds = -1;
        Matcher a = ALARM.matcher(w);
        if (a.find()) {
            hour = Integer.parseInt(a.group(2)); minute = a.group(3) != null ? Integer.parseInt(a.group(3)) : a.group(4) != null ? 30 : 0;
            String half = a.group(1) == null ? "" : a.group(1);
            if (hour < 12 && (half.equals("오후") || half.equals("저녁") || half.equals("밤") && hour >= 6)) hour += 12;
            if (hour > 23 || minute > 59) { hour = -1; minute = -1; }
        }
        Matcher m = TIMER.matcher(w);
        if (m.find()) { int n = Integer.parseInt(m.group(1)); seconds = switch (m.group(2)) { case "초" -> n; case "분" -> n * 60; default -> n * 3600; }; }
        return new Parts(destination, query, who, text, hour, minute, seconds);
    }
    private static String cut(Pattern p, String w, int group) {
        Matcher m = p.matcher(w);
        if (!m.find()) return "";
        String s = m.group(group).strip().replaceAll("(?:으로|로|까지|에)$", "").strip();
        // 홈 · 홈 화면 · 바탕화면 is the launcher, never a place ("홈으로 가 줘" was offered as directions to ‘홈’ and taken at 71%).
        if (p == NAV && VoiceWords.homeScreen(s)) return "";
        return VAGUE.matcher(s.replace(" ", "")).matches() ? "" : s;
    }

    // ── the options ──────────────────────────────────────────────────────────────────

    /**
     * The options for these words: ignore and stop first, the fixed acts, the acts their own words give, the apps (by use, at
     * most APPS), and the screen's tappable elements (DecisionPhone's reading; at most TAPS, none when null).
     */
    public static Options options(String words, List<App> apps, JSONObject screen, List<String> settings) { return options(words, apps, screen, settings, false); }
    /** navigating: road guidance runs now, so ending it is a choice too. */
    public static Options options(String words, List<App> apps, JSONObject screen, List<String> settings, boolean navigating) {
        Map<String, String> c = new LinkedHashMap<>(); Map<String, JSONObject> acts = new LinkedHashMap<>();
        put(c, acts, "ignore", "Nothing to do: the words are not said to the phone (a navigation prompt, song lyrics, radio or TV, talk or a question to someone in the car, a fragment, or unclear)", obj("act", "ignore"));
        put(c, acts, "stop_mode", "The owner asks to turn this voice control off", obj("act", "stop"));
        put(c, acts, "media_next", "Skip to the next song", act("media", "command", "next"));
        put(c, acts, "media_previous", "Go back to the previous song", act("media", "command", "previous"));
        put(c, acts, "media_pause", "Pause or stop the music that plays", act("media", "command", "pause"));
        put(c, acts, "media_play", "Resume the paused music", act("media", "command", "play"));
        put(c, acts, "volume_up", "Turn the sound up", act("volume", "direction", "up"));
        put(c, acts, "volume_down", "Turn the sound down", act("volume", "direction", "down"));
        put(c, acts, "volume_mute", "Mute the sound", act("volume", "direction", "mute"));
        put(c, acts, "volume_unmute", "Unmute the sound", act("volume", "direction", "unmute"));
        put(c, acts, "brightness_up", "Make the screen brighter", act("brightness", "direction", "up"));
        put(c, acts, "brightness_down", "Make the screen darker", act("brightness", "direction", "down"));
        put(c, acts, "torch_on", "Turn the flashlight on", obj("act", "do", "tool", "torch", "on", true));
        put(c, acts, "torch_off", "Turn the flashlight off", obj("act", "do", "tool", "torch", "on", false));
        // The phone's own keys and the screen's direction: none of these was a choice, so "홈 화면 가줘" came back ignore 50%,
        // "내 폰 가로 모드로 바꿔 줘" ignore 34%.
        put(c, acts, "go_home", "Go to the phone's home screen, leaving the app in front (홈, 홈 화면, 바탕화면; never a road destination)", act("phone_key", "key", "home"));
        put(c, acts, "go_back", "Press Back once (뒤로, 뒤로 가기, 이전 화면)", act("phone_key", "key", "back"));
        put(c, acts, "recent_apps", "Show the recent apps (최근 앱)", act("phone_key", "key", "recents"));
        put(c, acts, "notification_panel", "Pull down the notification panel (알림창)", act("phone_key", "key", "notifications"));
        // A video made to fill the screen is not the screen's direction (2026-12-03 18:06: "유튜브 화면 전체 크기로 해 줘" was
        // rotate_landscape 83%, there being no such option).
        put(c, acts, "video_fullscreen", "Make the video in front fill the whole screen (유튜브·영상 전체 화면, 전체 크기로, 꽉 차게, 크게): not the screen's direction", obj("act", "do", "tool", "video_fullscreen", "on", true));
        put(c, acts, "video_fullscreen_exit", "Bring the video in front out of full screen (전체 화면 꺼 줘, 원래 화면으로)", obj("act", "do", "tool", "video_fullscreen", "on", false));
        put(c, acts, "rotate_landscape", "Hold the screen in landscape (가로 모드, 가로로 돌려); never for making a video bigger or full screen", act("rotation", "mode", "landscape"));
        put(c, acts, "rotate_portrait", "Hold the screen in portrait (세로 모드, 세로로)", act("rotation", "mode", "portrait"));
        put(c, acts, "rotate_auto", "Turn auto-rotate on (자동 회전)", act("rotation", "mode", "auto"));
        put(c, acts, "close_app", "Close the app in front and go to the home screen (이 앱 꺼 줘, 닫아 줘)", obj("act", "do", "tool", "close_app"));
        if (navigating) put(c, acts, "navigate_end", "End the road guidance that runs now (내비게이션 종료, 길안내 꺼 줘, or a bare 종료해 줘 · 꺼 줘 while it guides)", obj("act", "do", "tool", "navigate_end"));
        for (String s : settings == null ? List.<String>of() : settings) {
            put(c, acts, "set_" + s + "_on", "Turn the quick setting “" + s + "” on", obj("act", "do", "tool", "phone_setting", "setting", s, "on", true));
            put(c, acts, "set_" + s + "_off", "Turn the quick setting “" + s + "” off", obj("act", "do", "tool", "phone_setting", "setting", s, "on", false));
        }
        Parts p = parts(words);
        if (!p.destination().isEmpty()) put(c, acts, "navigate", "Start directions to “" + p.destination() + "”", obj("act", "do", "tool", "navigate", "destination", p.destination()));
        // The player said goes with the song (준: "유튜브 뮤직으로 한로로 입춘 틀어달라고 했는데 유튜브 앱으로 틀어줘버려": the option
        // kept only the words before 틀어, the app was lost, and play without an app is YouTube): PlayRequest reads both.
        PlayRequest asked = PlayRequest.of(words);
        if (asked != null) {
            JSONObject play = obj("act", "do", "tool", "play", "query", asked.query);
            if (!asked.app.isEmpty()) Jsons.put(play, "app", asked.app);
            put(c, acts, "play", "Play “" + asked.query + "”" + (asked.app.isEmpty() ? "" : " in " + NowPlaying.label(asked.app)) + " (a song, singer or playlist named)", play);
        } else if (!p.query().isEmpty()) put(c, acts, "play", "Play “" + p.query() + "” (a song, singer or playlist named)", obj("act", "do", "tool", "play", "query", p.query()));
        if (!p.who().isEmpty() && p.text().isEmpty()) put(c, acts, "call", "Call “" + p.who() + "”", obj("act", "do", "tool", "call", "who", p.who()));
        if (!p.who().isEmpty() && !p.text().isEmpty()) put(c, acts, "message", "Write a text to “" + p.who() + "”: “" + p.text() + "”", obj("act", "do", "tool", "message", "who", p.who(), "text", p.text()));
        if (p.hour() >= 0) put(c, acts, "alarm", String.format(Locale.ROOT, "Set an alarm at %02d:%02d", p.hour(), p.minute()), obj("act", "do", "tool", "alarm", "hour", p.hour(), "minute", p.minute()));
        if (p.seconds() > 0) put(c, acts, "timer", "Start a timer of " + p.seconds() + " seconds", obj("act", "do", "tool", "timer", "seconds", p.seconds()));
        String said = words == null ? "" : words.strip();
        if (!said.isEmpty()) put(c, acts, "phone_job", "Do a task in an app that takes several steps on the phone (more than opening an app or one of the options above), as the words say", obj("act", "do", "tool", "phone_job", "request", said));
        // 준's drive of 2026-12-04: "트레이딩뷰의 실스크 차트 분석해 줘" had no option (ignore 32%, then 19.8 s of Nemotron Ultra and
        // nothing): a request for the app's AI is handed to the main chat and its answer said (core/VoiceBrief).
        if (!said.isEmpty()) put(c, acts, "ask_ai", "Hand the owner's request to the app's AI, which answers aloud: a question, an analysis (a stock or chart, TradingView), news, weather, prices, something to look up, sum up or brief, or work for the app (작업창, 연구실, the AI browser) that no option above does",
            obj("act", "ask", "request", said));
        int n = 0;
        for (App app : apps == null ? List.<App>of() : apps) {
            if (n >= APPS || app == null || app.label() == null || app.label().isBlank()) continue;
            put(c, acts, "open_" + n, "Open the app “" + clip(app.label().strip(), 40) + "”", obj("act", "do", "tool", "open_app", "app", app.label().strip()));
            n++;
        }
        JSONArray elements = screen == null ? null : screen.optJSONArray("elements");
        int taps = 0;
        for (int i = 0; elements != null && i < elements.length() && taps < TAPS && c.size() < DecisionPhone.OPTIONS; i++) {
            JSONObject e = elements.optJSONObject(i); if (e == null) continue;
            String id = e.optString("id"), flags = "," + e.optString("flags") + ",";
            String label = (e.optString("text") + " " + e.optString("desc")).strip();
            if (!id.matches("e[0-9]{1,5}") || !flags.contains(",click,") || flags.contains(",disabled,") || flags.contains(",password,") || label.isEmpty()) continue;
            put(c, acts, "tap_" + id, "Tap “" + clip(label, 60) + "” on the screen in front (" + screen.optString("app_label", screen.optString("app", "")) + ")",
                obj("act", "tap", "tool", "tap", "element", id, "snapshot_id", screen.optString("snapshot_id"), "label", clip(label, 40)));
            taps++;
        }
        return new Options(c, acts);
    }
    /**
     * The one tappable element on the screen in front whose words are the label said ("길 찾기" is "길찾기", spaces and marks
     * aside), as the tap act 디시전's options make; null for none, or for several that are not one (two "확인": the model's).
     */
    public static JSONObject pressed(JSONObject screen, String said) {
        String want = AppNames.key(said);
        JSONArray elements = screen == null ? null : screen.optJSONArray("elements");
        if (want.length() < 2 || elements == null) return null;
        JSONObject hit = null;
        for (int i = 0; i < elements.length(); i++) {
            JSONObject e = elements.optJSONObject(i); if (e == null) continue;
            String id = e.optString("id"), flags = "," + e.optString("flags") + ",";
            String text = e.optString("text").strip(), desc = e.optString("desc").strip(), label = (text + " " + desc).strip();
            if (!id.matches("e[0-9]{1,5}") || !flags.contains(",click,") || flags.contains(",disabled,") || flags.contains(",password,") || label.isEmpty()) continue;
            if (!want.equals(AppNames.key(text)) && !want.equals(AppNames.key(desc)) && !want.equals(AppNames.key(label))) continue;
            if (hit != null) return null;
            hit = obj("act", "tap", "tool", "tap", "element", id, "snapshot_id", screen.optString("snapshot_id"), "label", clip(label, 40));
        }
        return hit;
    }
    private static JSONObject act(String tool, String key, String value) { return obj("act", "do", "tool", tool, key, value); }
    private static void put(Map<String, String> c, Map<String, JSONObject> acts, String name, String meaning, JSONObject act) {
        if (c.size() >= DecisionPhone.OPTIONS || c.containsKey(name)) return;
        c.put(name, meaning); acts.put(name, act);
    }
    static String clip(String s, int most) { return s.length() <= most ? s : s.substring(0, most) + "…"; }

    /** The Decisions request: the moment and the words (VoiceControl.input), one choice question over the options. */
    public static JSONObject request(String input, Options options) {
        String instructions = "You judge a phone's voice control while its owner usually drives. The microphone hears everything in the car: "
            + "navigation prompts, song lyrics, radio, people talking, the owner's own talk. Choose an act only when the words just heard are the owner "
            + "plainly telling the phone to do that one thing; otherwise choose ignore. Lyrics while music plays often sound like commands (call mom, turn it up): "
            + "ignore them unless the words are a short, plain command naming an app, a person, a setting or a song. "
            + "Choose ignore for noise; a short plain command to the phone (go to the home screen, go back, landscape, open an app, end the guidance) has its own option: choose that one. "
            + "The owner asking the phone's AI something (analyze a chart, what's the news, look this up, brief me) is ask_ai, not ignore; a question in a song or on the radio is ignore.";
        return obj("model", DecisionPhone.MODEL, "input", arr(obj("type", "text", "text", input == null ? "" : clip(input, 8000))),
            "questions", obj("next", obj("type", "choice", "instructions", instructions, "criteria", new JSONObject(options.criteria()))));
    }
    /**
     * What came of an answer: the act JSON (a model's answer, for VoiceControl.decide; ignore when unsure or unknown), the choice
     * and its share. unsure: the choice was below DecisionPhone.CONFIDENT (or not one of the options): nothing is done on it, and
     * it is not a judgment of noise either ("휴대폰 홈 화면 가줘" navigate 48%, "홈 화면 가줘" ignore 50%): the words go to the
     * mode's free AI instead of being dropped without a word. A confident ignore stays ignore.
     */
    public record Choice(String option, double confidence, JSONObject act, boolean unsure) {
        public Choice(String option, double confidence, JSONObject act) { this(option, confidence, act, false); }
    }
    public static Choice choice(JSONObject response, Options options) {
        JSONObject answer = response == null || response.optJSONObject("answers") == null ? null : response.optJSONObject("answers").optJSONObject("next");
        String option = answer == null ? "" : answer.optString("choice");
        double confidence = answer == null ? 0 : answer.optDouble("confidence", 0);
        JSONObject act = options.acts().get(option);
        if (act == null || confidence < DecisionPhone.CONFIDENT) return new Choice(option, confidence, obj("act", "ignore"), true);
        return new Choice(option, confidence, act, false);
    }
    /** The choices as a line for the phone log ("media_next 92%"). */
    public static String log(Choice c) { return (c.option().isEmpty() ? "답 없음" : c.option()) + " " + Math.round(c.confidence() * 100) + "%"; }
    /** The apps, most used first then by name, without duplicates by name. */
    public static List<App> rank(List<App> apps, Map<String, Long> used) {
        List<App> out = new ArrayList<>(); java.util.Set<String> names = new java.util.HashSet<>();
        for (App a : apps) if (a != null && a.label() != null && names.add(a.label().strip().toLowerCase(Locale.ROOT))) out.add(a);
        out.sort((x, y) -> {
            long ux = used == null ? 0 : used.getOrDefault(x.pkg(), 0L), uy = used == null ? 0 : used.getOrDefault(y.pkg(), 0L);
            return ux != uy ? Long.compare(uy, ux) : x.label().compareTo(y.label());
        });
        return out;
    }
}
