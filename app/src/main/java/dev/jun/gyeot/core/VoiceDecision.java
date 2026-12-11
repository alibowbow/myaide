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
    /**
     * The apps offered at most (the API takes 255 options in all; the apps the words name come first). It was 45 (APPS_SLIM, so
     * the confidence would not spread over unrelated apps): an app past the 45th was no choice at all ("베사르 민족 앱 들어줘"), and
     * a share spread over choices no longer throws the answer away (the heard question, choice()).
     */
    public static final int APPS = 150;
    /** As APPS (kept for its callers). */
    public static final int APPS_SLIM = APPS;
    /** Screen elements offered at most (was 40). */
    public static final int TAPS = 60;
    /**
     * A choice below DecisionPhone.CONFIDENT is still taken at this share or more when the heard question says, at
     * CONFIDENT or more, that the words were an order to the phone (2026-12-08: "이더리움 차트 보여줘" was 51% and 48% for two
     * choices that both do it, and thrown away to an LLM's 10 to 20 s).
     */
    public static final double SPLIT = 0.35;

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
        String destination = VoiceWords.placeOnly(cut(NAV, w, 1)), query = cut(PLAY, w, 1), who = "", text = "";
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
    /** Picks apps relevant to the utterance first, then fills up to APPS in use order. */
    static List<App> pickApps(String words, List<App> apps) {
        if (apps == null || apps.isEmpty()) return List.of();
        String w = words == null ? "" : words.strip();
        String flat = w.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}]+", "");
        String[] parts = w.isEmpty() ? new String[0] : w.split("\\s+");
        List<App> matched = new ArrayList<>(), rest = new ArrayList<>();
        for (App app : apps) {
            if (app == null || app.label() == null || app.label().isBlank()) continue;
            String label = app.label().strip();
            String lflat = label.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}]+", "");
            boolean hit = !flat.isEmpty() && !lflat.isEmpty() && (flat.contains(lflat) || lflat.contains(flat));
            if (!hit) {
                for (String p : parts) {
                    if (p.length() < 2) continue;
                    if (alike(p, label) || sounds(p, label)) { hit = true; break; }
                }
            }
            if (hit) matched.add(app); else rest.add(app);
        }
        List<App> out = new ArrayList<>(Math.min(APPS, matched.size() + rest.size()));
        for (App a : matched) { if (out.size() < APPS) out.add(a); }
        for (App a : rest) { if (out.size() < APPS) out.add(a); }
        return out;
    }

    public static Options options(String words, List<App> apps, JSONObject screen, List<String> settings) { return options(words, apps, screen, settings, false); }
    /** navigating: road guidance runs now, so ending it is a choice too. */
    public static Options options(String words, List<App> apps, JSONObject screen, List<String> settings, boolean navigating) { return options(words, apps, screen, settings, navigating, "", false); }
    /**
     * front: the screen of this app in front that has its own AI ("AI 브라우저", "영상 대화"; "" none, FrontAgent), which ask_ai
     * then names; drives: that AI works on the screen itself, so its orders (a new tab, a site, a press, a scroll) are ask_ai.
     */
    public static Options options(String words, List<App> apps, JSONObject screen, List<String> settings, boolean navigating, String front, boolean drives) {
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
        put(c, acts, "take_screenshot", "Take a screenshot of the screen now with the phone's own capture, kept in the gallery (화면 캡처, 캡쳐, 스크린샷, 스샷, 화면 찍어)", act("phone_key", "key", "screenshot"));
        // A video made to fill the screen is not the screen's direction (2026-12-03 18:06: "유튜브 화면 전체 크기로 해 줘" was
        // rotate_landscape 83%, there being no such option).
        put(c, acts, "video_fullscreen", "Make the video in front fill the whole screen (유튜브·영상 전체 화면, 전체 크기로, 꽉 차게, 크게): not the screen's direction", obj("act", "do", "tool", "video_fullscreen", "on", true));
        put(c, acts, "video_fullscreen_exit", "Bring the video in front out of full screen (전체 화면 꺼 줘, 원래 화면으로)", obj("act", "do", "tool", "video_fullscreen", "on", false));
        put(c, acts, "rotate_landscape", "Hold the screen in landscape (가로 모드, 가로로 돌려); never for making a video bigger or full screen", act("rotation", "mode", "landscape"));
        put(c, acts, "rotate_portrait", "Hold the screen in portrait (세로 모드, 세로로)", act("rotation", "mode", "portrait"));
        put(c, acts, "rotate_auto", "Turn auto-rotate on (자동 회전)", act("rotation", "mode", "auto"));
        put(c, acts, "close_app", "Close the app in front and go to the home screen (이 앱 꺼 줘, 닫아 줘)", obj("act", "do", "tool", "close_app"));
        // This app's LP page (들퍼레 하이파이, a recognizer writes 들판에 하이파이, LPG 재생기): 2026-12-06 02:58 "LPG 재생기 가져." was
        // play ‘LPG’ 64%, there being no such choice.
        put(c, acts, "lp_page", "Show this app's LP record player page on the home screen (들퍼레 하이파이, 하이파이, LP 플레이어, LP 재생기, 엘피 페이지, 턴테이블; heard as 들판에 하이파이, LPG 재생기): never a song to play", obj("act", "do", "tool", "home_page", "page", "LP"));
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
        String inFront = front == null ? "" : front.strip();
        if (!said.isEmpty()) put(c, acts, "ask_ai", inFront.isEmpty()
            ? "Hand the owner's request to the app's AI, which answers aloud: a question, an analysis (a stock or chart, TradingView), news, weather, prices, something to look up, sum up or brief, or work for the app (작업창, 연구실, the AI browser) that no option above does"
            : drives ? "Hand the owner's words to the AI of the screen in front (" + inFront + "), which works on that screen: open a new tab or a site, search, press a link or button, scroll, read or sum up the page, answer about it, or anything else for that screen no option above does"
            : "Hand the owner's request to the AI of the screen in front (" + inFront + "): a question or a request for it, or anything no option above does",
            obj("act", "ask", "request", said));
        // Self-control destinations and front-screen UI actions (메타 레이더, 휴대폰 보안, 카세트 모드, AI 대화창 …).
        for (SelfControl.Option self : SelfControl.decisionOptions(words, drives)) {
            if (c.size() >= DecisionPhone.OPTIONS - 2) break;
            put(c, acts, self.key(), self.description(), self.act());
        }
        // The screen's own buttons keep their room: the apps fill what is left of the API's 255 (they used to come first and
        // could leave the taps none).
        JSONArray elements = screen == null ? null : screen.optJSONArray("elements");
        List<JSONObject> taps = new ArrayList<>();
        for (int i = 0; elements != null && i < elements.length() && taps.size() < TAPS; i++) {
            JSONObject e = elements.optJSONObject(i); if (e == null) continue;
            String id = e.optString("id"), flags = "," + e.optString("flags") + ",";
            String label = (e.optString("text") + " " + e.optString("desc")).strip();
            if (!id.matches("e[0-9]{1,5}") || !flags.contains(",click,") || flags.contains(",disabled,") || flags.contains(",password,") || label.isEmpty()) continue;
            taps.add(e);
        }
        int n = 0, room = DecisionPhone.OPTIONS - taps.size();
        for (App app : pickApps(words, apps)) {
            if (n >= APPS || c.size() >= room) break;
            if (app == null || app.label() == null || app.label().isBlank()) continue;
            put(c, acts, "open_" + n, "Open the app “" + clip(app.label().strip(), 40) + "”", obj("act", "do", "tool", "open_app", "app", app.label().strip()));
            n++;
        }
        for (JSONObject e : taps) {
            if (c.size() >= DecisionPhone.OPTIONS) break;
            String id = e.optString("id"), label = (e.optString("text") + " " + e.optString("desc")).strip();
            put(c, acts, "tap_" + id, "Tap “" + clip(label, 60) + "” on the screen in front (" + screen.optString("app_label", screen.optString("app", "")) + ")",
                obj("act", "tap", "tool", "tap", "element", id, "snapshot_id", screen.optString("snapshot_id"), "app", screen.optString("app"), "label", clip(label, 40)));
        }
        return new Options(c, acts);
    }
    /**
     * The one tappable element on the screen in front whose words are the label said ("길 찾기" is "길찾기", spaces and marks
     * aside), as the tap act 디시전's options make; null for none, or for several that are not one (two "확인": the model's).
     * 2026-12-05 기록 (TradingView in front): "트레이딩뷰 와치리스트 켜줘 눌러줘" and "트레이딩 뷰 와치 리스트 눌러 줘" found nothing
     * and went to the main chat, which read the watchlist through the connector and pressed nothing. Now, when the words as said
     * find none: the order inside them is left out (켜 줘 · 열어 줘), a "…에서" place, then shorter runs of the words said
     * (the app's own name falls away: "와치 리스트"), longest first; each matches a control's words, or one part of them
     * ("Watchlist, Tab 1 of 5"), as said, as a word known by both names (와치리스트 · 관심종목 · Watchlist), or a Hangul word
     * sounding like the control's Latin one (차트 · Chart, 세팅 · Settings). Exact words come first; two different controls at
     * the same step are not one, and nothing is pressed.
     */
    public static JSONObject pressed(JSONObject screen, String said) {
        JSONArray elements = screen == null ? null : screen.optJSONArray("elements");
        if (AppNames.key(said).length() < 2 || elements == null) return null;
        List<JSONObject> taps = new ArrayList<>();
        for (int i = 0; i < elements.length(); i++) {
            JSONObject e = elements.optJSONObject(i); if (e == null) continue;
            String id = e.optString("id"), flags = "," + e.optString("flags") + ",";
            String label = (e.optString("text").strip() + " " + e.optString("desc").strip()).strip();
            if (!id.matches("e[0-9]{1,5}") || !flags.contains(",click,") || flags.contains(",disabled,") || flags.contains(",password,") || label.isEmpty()) continue;
            taps.add(e);
        }
        for (List<String> step : saidSteps(said)) {
            for (boolean exact : new boolean[]{true, false}) {
                JSONObject hit = null;
                for (JSONObject e : taps) {
                    if (!names(e, step, exact)) continue;
                    if (hit != null && hit != e) return null;
                    hit = e;
                }
                if (hit != null) {
                    String label = (hit.optString("text").strip() + " " + hit.optString("desc").strip()).strip();
                    return obj("act", "tap", "tool", "tap", "element", hit.optString("id"), "snapshot_id", screen.optString("snapshot_id"), "app", screen.optString("app"), "label", clip(label, 40));
                }
            }
        }
        JSONObject heard = heardName(taps, said);
        if (heard == null) return null;
        String label = (heard.optString("text").strip() + " " + heard.optString("desc").strip()).strip();
        return obj("act", "tap", "tool", "tap", "element", heard.optString("id"), "snapshot_id", screen.optString("snapshot_id"), "app", screen.optString("app"), "label", clip(label, 40), "heard", true);
    }
    /** Room words after a name said ("이경훈 대화창", "이경훈과 대화", "엄마 채팅방"), and the particle before them. */
    private static final Pattern ROOM_WORDS = Pattern.compile("(?:과|와|이랑|랑|하고|의)?(?:대화창|대화방|채팅방|채팅창|톡방|단톡방|채팅|대화|방|창)$");
    /**
     * A name heard a little wrong (2026-12-08 19:30, 카톡's chat list: "이 경운창 들어가죠", "이 경문과 대화 들어가죠" for 이경훈's
     * room; 디시전 ignored both, once after 13 s of Nemotron Ultra): the one control whose first words, Hangul, sound closest to the
     * name said, room words aside; 3 to 8 letters, within a quarter of their sounds (AppNames.far) and clearly closer than any
     * other control. Only when nothing matched as said; a control that sends, calls or pays is still asked about by the caller.
     */
    static JSONObject heardName(List<JSONObject> taps, String said) {
        String name = AppNames.key(said);
        for (int i = 0; i < 3; i++) { String less = ROOM_WORDS.matcher(name).replaceFirst(""); if (less.equals(name)) break; name = less; }
        if (!name.matches("[가-힣]{3,8}")) return null;
        JSONObject best = null; double bestFar = 2, second = 2;
        for (JSONObject e : taps) {
            String first = AppNames.key((e.optString("text").isBlank() ? e.optString("desc") : e.optString("text")).split("[,\\n·|(]")[0]);
            if (!first.matches("[가-힣]{2,10}")) continue;
            double far = AppNames.far(name, first);
            if (far < bestFar) { if (best == null || !AppNames.key(best.optString("text")).equals(AppNames.key(e.optString("text")))) second = bestFar; bestFar = far; best = e; }
            else if (far < second) second = far;
        }
        return best != null && bestFar <= 0.25 && second - bestFar >= 0.1 ? best : null;
    }
    /** Whether a control's words are one of these (exact: as said, spaces and marks aside; else by both names or by sound). */
    private static boolean names(JSONObject e, List<String> wants, boolean exact) {
        String text = e.optString("text").strip(), desc = e.optString("desc").strip();
        List<String> parts = new ArrayList<>(List.of(text, desc, (text + " " + desc).strip()));
        for (String whole : List.of(text, desc)) for (String part : whole.split("[,\\n·|]")) if (!part.isBlank()) parts.add(part.strip());
        for (String want : wants) for (String part : parts) {
            String have = AppNames.key(part);
            if (have.isEmpty()) continue;
            if (exact ? want.equals(have) : alike(want, have)) return true;
        }
        return false;
    }
    /** The ways the words said are looked for, step by step (each step a list of keys); see pressed. */
    static List<List<String>> saidSteps(String said) {
        List<List<String>> out = new ArrayList<>();
        String raw = AppNames.key(said);
        String plain = said == null ? "" : ORDER_INSIDE.matcher(PLACE_INSIDE.matcher(said.strip()).replaceAll(" ")).replaceAll(" ").strip();
        List<String> first = new ArrayList<>(List.of(raw));
        if (!AppNames.key(plain).equals(raw) && AppNames.key(plain).length() >= 2) first.add(AppNames.key(plain));
        out.add(first);
        String[] words = plain.isEmpty() ? new String[0] : plain.split("\\s+");
        for (int n = words.length - 1; n >= 1; n--) {
            List<String> step = new ArrayList<>();
            for (int at = 0; at + n <= words.length; at++) {
                String run = AppNames.key(String.join("", java.util.Arrays.copyOfRange(words, at, at + n)));
                if ((run.matches(".*[가-힣].*") ? run.length() >= 2 : run.length() >= 3) && !step.contains(run) && !first.contains(run)) step.add(run);
            }
            if (!step.isEmpty()) out.add(step);
        }
        return out;
    }
    /** An order inside the words said ("…켜 줘 눌러 줘": the label is what comes before it). */
    private static final Pattern ORDER_INSIDE = Pattern.compile("\\s*(?:을|를)?\\s*(?:켜|열어|띄워|보여|틀어|실행해)\\s*(?:줘|줘요|주세요|봐)?\\s*[.,!?]*\\s*$");
    /** Where it is said to be ("트레이딩뷰에서"): not the control's words. */
    private static final Pattern PLACE_INSIDE = Pattern.compile("(?:^|[,\\s])[가-힣A-Za-z0-9]{1,12}에서(?=[,.!?\\s]|$)");
    /** Words a control may show by either name (a Korean phone shows an app's English tab, or its Korean one). */
    private static final List<java.util.Set<String>> BOTH_NAMES = List.of(
        java.util.Set.of("watchlist", "watchlists", "와치리스트", "워치리스트", "왓치리스트", "왓챠리스트", "와치", "워치", "관심종목", "관심목록", "관심리스트"),
        java.util.Set.of("settings", "setting", "설정", "세팅", "환경설정"),
        java.util.Set.of("search", "검색", "서치"),
        java.util.Set.of("menu", "메뉴"),
        java.util.Set.of("chart", "charts", "차트"),
        java.util.Set.of("alerts", "alert", "얼럿", "알러트", "알림"),
        java.util.Set.of("notifications", "notification", "알림"),
        java.util.Set.of("profile", "프로필"),
        java.util.Set.of("library", "보관함", "라이브러리"));
    /** The same word by its other name, or a Hangul word sounding like the control's Latin one. */
    public static boolean alike(String want, String have) {
        if (want.equals(have)) return true;
        for (java.util.Set<String> both : BOTH_NAMES) if (both.contains(want) && both.contains(have)) return true;
        return sounds(want, have) || sounds(have, want);
    }
    /**
     * A Hangul word said for a control's Latin word: as SpokenModels hears model names, with how Korean writes English UI words
     * (watch → 와치: tch as ch; chart → 차트: an r after a vowel unsaid; explore → 익스플로어: a last e unsaid). One letter apart for longer words.
     */
    public static boolean sounds(String hangul, String latin) {
        if (!hangul.matches("[가-힣]{2,}") || !latin.matches("[a-z]{3,}")) return false;
        String a = SpokenModels.sound(SpokenModels.romanize(hangul)), b = SpokenModels.sound(latin.replace("tch", "ch").replace("x", "ks").replaceAll("(?<=[^aeiou])e$", "").replaceAll("(?<=[aeiou])r(?=[^aeiou]|$)", ""));
        if (a.length() < 3 || b.length() < 3) return false;
        return a.equals(b) || Math.min(a.length(), b.length()) >= 5 && SpokenModels.distance(a, b) <= 1;
    }
    private static JSONObject act(String tool, String key, String value) { return obj("act", "do", "tool", tool, key, value); }
    private static void put(Map<String, String> c, Map<String, JSONObject> acts, String name, String meaning, JSONObject act) {
        if (c.size() >= DecisionPhone.OPTIONS || c.containsKey(name)) return;
        c.put(name, meaning); acts.put(name, act);
    }
    private static final java.util.regex.Pattern SEQUENCE = java.util.regex.Pattern.compile(
        "그리고|그다음|그런 다음|한 다음|한 뒤|하고 나서|한 후|열고|열어서|찾아서|누르고|보내고|확인하고|검색하고|저장하고|(?i)\\b(?:and then|after that|followed by)\\b");

    /** Route a whole task before trying shortcuts that can execute just one of its steps. */
    public static boolean needsPlan(String words) {
        return words.length() > 240 || words.indexOf('\n') >= 0 || SEQUENCE.matcher(words).find();
    }

    public static Options planOptions(String words, String front) {
        Map<String, String> criteria = new LinkedHashMap<>();
        Map<String, JSONObject> acts = new LinkedHashMap<>();
        put(criteria, acts, "phone_job", "Operate the phone or apps through all requested steps", obj("act", "do", "tool", "phone_job", "request", words));
        put(criteria, acts, "ask_ai", "Give the complete request to the AI for writing, research, or work in the current workspace " + front, obj("act", "ask", "request", words));
        return new Options(criteria, acts);
    }

    static String clip(String s, int most) { return s.length() <= most ? s : s.substring(0, most) + "…"; }

    /** The Decisions request: the moment and the words (VoiceControl.input), the heard question and the choice over the options. */
    public static JSONObject request(String input, Options options) { return request(input, options, null); }
    /**
     * As above with the screen in front as a picture (core/DecisionPicture; null none). Two questions in one request: heard
     * (is it the owner telling the phone something, or noise) and next (which option). heard keeps noise out by itself, so next
     * need not be sure between two choices that both do what was said (choice()).
     */
    public static JSONObject request(String input, Options options, String picture) { return request(input, options, picture, false); }

    public static JSONObject request(String input, Options options, String picture, boolean typed) {
        if (typed) {
            JSONObject next = obj("type", "choice", "instructions",
                "The user typed this command deliberately. Choose the option that completes the entire request, including all steps and constraints. Use the displayed app and recent context when relevant.",
                "criteria", new JSONObject(options.criteria()));
            return DecisionPicture.with(obj("model", DecisionPhone.MODEL, "input", arr(obj("type", "text", "text", input)), "questions", obj("next", next)), picture);
        }
        String heard = "A phone's voice control hears everything in the owner's car: navigation prompts, song lyrics, radio, people talking, the owner's own talk. "
            + "Is this the owner telling the phone, or asking its AI, to do something? The words come from speech recognition, which often mishears "
            + "names of apps, places, songs and people as similar-sounding words: a misheard order is still an order. "
            + "Lyrics and a navigation prompt read like orders too: what plays and the words heard before tell them apart.";
        String instructions = "Choose what to do for the words just heard. A short plain command to the phone (go to the home screen, go back, landscape, open an app, end the guidance) has its own option: choose that one. "
            + "Read misheard words by their sound (a name close to an app, place or song offered is that one). "
            + "The owner asking the phone's AI something (analyze a chart, what's the news, look this up, brief me) is ask_ai, not ignore; a question in a song or on the radio is ignore. "
            + "Lyrics while music plays often sound like commands (call mom, turn it up): ignore them unless they are a short, plain command. "
            + "When a picture of the screen is given, it shows what is in front: use it for which control is meant.";
        JSONObject body = obj("model", DecisionPhone.MODEL, "input", arr(obj("type", "text", "text", input == null ? "" : clip(input, 8000))),
            "questions", obj("next", obj("type", "choice", "instructions", instructions, "criteria", new JSONObject(options.criteria())),
                "heard", obj("type", "choice", "instructions", heard, "criteria", obj(
                    "order", "The owner is telling the phone, or asking its AI, to do something now (also when some words were misheard)",
                    "noise", "Not said to the phone: a navigation prompt, song lyrics, radio or TV, someone else talking, talk to a person, or a fragment"))));
        return DecisionPicture.with(body, picture);
    }
    /**
     * What came of an answer: the act JSON (a model's answer, for VoiceControl.decide; ignore when unsure or unknown), the choice
     * and its share. unsure: the choice was below DecisionPhone.CONFIDENT (or not one of the options): nothing is done on it, and
     * it is not a judgment of noise either ("휴대폰 홈 화면 가줘" navigate 48%, "홈 화면 가줘" ignore 50%): the words go to the
     * mode's free AI instead of being dropped without a word. A confident ignore stays ignore.
     */
    public record Choice(String option, double confidence, JSONObject act, boolean unsure, String heard, double heardShare) {
        public Choice(String option, double confidence, JSONObject act) { this(option, confidence, act, false, "", 0); }
        public Choice(String option, double confidence, JSONObject act, boolean unsure) { this(option, confidence, act, unsure, "", 0); }
    }
    /**
     * The answer read with its heard question (an answer without one reads as before): a choice at CONFIDENT is taken unless
     * heard says noise at CONFIDENT (the two disagree: unsure); a heard noise at CONFIDENT is a confident ignore, whatever next
     * was; a heard order at CONFIDENT takes next's act at SPLIT or more (two choices that both do it share the rest); anything
     * else is unsure (the free AI judges).
     */
    public static Choice choice(JSONObject response, Options options) {
        JSONObject answers = response == null ? null : response.optJSONObject("answers");
        JSONObject answer = answers == null ? null : answers.optJSONObject("next"), told = answers == null ? null : answers.optJSONObject("heard");
        String option = answer == null ? "" : answer.optString("choice");
        double confidence = answer == null ? 0 : answer.optDouble("confidence", 0);
        String heard = told == null ? "" : told.optString("choice");
        double share = told == null ? 0 : told.optDouble("confidence", 0);
        boolean order = "order".equals(heard) && share >= DecisionPhone.CONFIDENT, noise = "noise".equals(heard) && share >= DecisionPhone.CONFIDENT;
        JSONObject act = options.acts().get(option);
        boolean ignoring = act != null && "ignore".equals(act.optString("act"));
        JSONObject nothing = obj("act", "ignore");
        if (act != null && confidence >= DecisionPhone.CONFIDENT) {
            if (noise && !ignoring || order && ignoring) return new Choice(option, confidence, nothing, true, heard, share);
            return new Choice(option, confidence, act, false, heard, share);
        }
        if (noise) return new Choice(option, confidence, nothing, false, heard, share);
        if (order && act != null && !ignoring && confidence >= SPLIT) return new Choice(option, confidence, act, false, heard, share);
        return new Choice(option, confidence, nothing, true, heard, share);
    }
    /** The choices as a line for the phone log ("media_next 92%", and " · 명령 88%" / " · 잡음 90%" with the heard answer). */
    public static String log(Choice c) {
        String line = (c.option().isEmpty() ? "답 없음" : c.option()) + " " + Math.round(c.confidence() * 100) + "%";
        if (!c.heard().isEmpty()) line += " · " + ("order".equals(c.heard()) ? "명령" : "noise".equals(c.heard()) ? "잡음" : c.heard()) + " " + Math.round(c.heardShare() * 100) + "%";
        return line;
    }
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
