package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * 음성조작 모드 (준: "음성조작 모드 만들어줘", "보이스 ai 쓰지 않고", "Llm 모델로", "나의 음성 지시에 따라 폰조작만 하는 모드", "답은 간결하게
 * 말풍선만으로만", "Llm은 똑똑하니까 다른 네비안내메세지나 노랫소리 같은 잡음은 알아서 거르기"): the microphone's words, one utterance at a
 * time, go to the model chosen for the mode, which may only pick one of the phone's own tools (BuddyTools, run by BuddyActs) or
 * ignore them. Here what needs no phone: the words said to the mode itself (switch to voice conversation, stop), the speech
 * recognizers' known inventions on music and silence, navigation prompts dropped before any model, the rules and the input the
 * model gets (what plays, whether navigation runs, what was heard and done just before), the decision read from its answer
 * (anything not a clear tool call is nothing done), the edge handle's pull, the speech-to-text order, and the mode's default AI
 * (free or subscription only: a paid key is used only when the user picked it). Plain Java (tools/VoiceControlRegression).
 */
public final class VoiceControl {
    private VoiceControl() {}

    // ── words said to the mode itself (before any model) ──────────────────────────────

    /** What the words ask of the mode: nothing (they go on), voice conversation, back to voice control, or the end. */
    public enum Command { NONE, TO_VOICE, TO_CONTROL, STOP }

    private static final Pattern CHANGE = Pattern.compile("바꿔|바꾸|바꿀|전환|켜|변경|돌려|돌아가|시작|가자|하자|해줘|해주세요|해봐|으로$|로$|모드$|열어");
    private static final Pattern VOICE_TALK = Pattern.compile("음성대화|보이스대화|목소리대화|음성으로대화|대화모드|음성모드|라이브대화|실시간대화");
    private static final Pattern CONTROL = Pattern.compile("음성조작|음성으로조작|조작모드|명령모드|음성명령모드");
    private static final Pattern OFF = Pattern.compile("꺼|끄|끈|종료|그만|끝|멈춰|멈추|중지|해제|닫아");
    /** The whole utterance only one of these: the mode ends (a lyric "이제 그만 울어요" is more than this). */
    private static final Pattern BARE_STOP = Pattern.compile("^(?:이제|됐어|자|그냥)?(?:그만|그만해|그만해줘|그만해요|그만할게|그만하자|종료|종료해|종료해줘|끝|끝내|끝내줘|끝내자|끝났어)(?:요)?$");

    /** The words without spaces and punctuation, in lower case. */
    static String flat(String words) {
        return words == null ? "" : words.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·…~。，！？“”‘’「」]+", "");
    }

    /** What the words ask of the mode itself (switching or ending), read on the phone at once. */
    public static Command command(String words) {
        String t = flat(words);
        if (t.isEmpty()) return Command.NONE;
        boolean control = CONTROL.matcher(t).find();
        if (control && OFF.matcher(t).find()) return Command.STOP;
        if (BARE_STOP.matcher(t).matches()) return Command.STOP;
        if (!control && VOICE_TALK.matcher(t).find() && (CHANGE.matcher(t).find() || t.length() <= 8)) return Command.TO_VOICE;
        if (control && (CHANGE.matcher(t).find() || t.length() <= 8)) return Command.TO_CONTROL;
        return Command.NONE;
    }

    // ── what speech recognizers invent on music and silence ───────────────────────────

    private static final String[] INVENTED = {
        "시청해주셔서감사합니다", "시청해주셔서감사드립니다", "시청해주셔서고맙습니다", "시청해주신여러분감사합니다", "봐주셔서감사합니다",
        "구독과좋아요부탁드립니다", "구독좋아요알림설정까지", "구독과좋아요알림설정까지", "구독과좋아요", "구독좋아요알림설정", "구독좋아요", "좋아요와구독", "좋아요구독", "알림설정까지", "알림설정",
        "다음영상에서만나요", "다음영상에서뵙겠습니다", "다음시간에만나요", "오늘도시청해주셔서", "자막제공", "자막by", "한글자막", "자막은",
        "thankyouforwatching", "thanksforwatching", "pleasesubscribe", "subscribe", "likeandsubscribe"
    };
    private static final List<String> LONGEST_FIRST = java.util.Arrays.stream(INVENTED).sorted((a, b) -> b.length() - a.length()).toList();
    /** A subtitle credit is the whole of what a recognizer invents with it. */
    private static final Pattern CREDITS = Pattern.compile("자막\\s*(?:제공|편집|협찬|by)|(?i)subtitles?\\s+by");
    private static final Pattern NEWS_SIGNOFF = Pattern.compile("^(?:mbc|kbs|sbs|ytn|jtbc|obs|tbs|mbn)?뉴스[가-힣]{2,4}입니다$");
    private static final Pattern NOISE_MARKS = Pattern.compile("[\\[(（【][^\\])）】]{0,12}[\\])）】]|[♪♫♬🎵🎶]+");
    private static final Pattern ONLY_THANKS = Pattern.compile("^(?:네|아|음)?(?:감사합니다|고맙습니다|감사해요|감사드립니다|감사)+$");

    /**
     * The words a model should see: the recognizers' known inventions on music and silence ("시청해 주셔서 감사합니다", "구독과
     * 좋아요", "MBC 뉴스 이덕영입니다", "(음악)", "♪") taken out; "" when nothing of the user's is left.
     */
    public static String clean(String heard) {
        if (heard == null || CREDITS.matcher(heard).find()) return "";
        String w = NOISE_MARKS.matcher(heard).replaceAll(" ").strip();
        // Remove each invented phrase wherever it is, spaces or none between its words.
        for (String phrase : LONGEST_FIRST) {
            StringBuilder p = new StringBuilder();
            for (int i = 0; i < phrase.length(); i++) { if (i > 0) p.append("[\\s,.!·]*"); p.append(Pattern.quote(String.valueOf(phrase.charAt(i)))); }
            w = Pattern.compile(p.toString(), Pattern.CASE_INSENSITIVE).matcher(w).replaceAll(" ");
        }
        w = w.replaceAll("\\s+", " ").strip().replaceAll("^[\\p{Punct}·…\\s]+|[\\s,·…]+$", "").strip();
        String t = flat(w);
        if (t.isEmpty() || NEWS_SIGNOFF.matcher(t).matches() || ONLY_THANKS.matcher(t).matches()) return "";
        // One letter, or only signs, is no instruction.
        int letters = 0; for (int i = 0; i < t.length(); i++) if (Character.isLetter(t.charAt(i))) letters++;
        return letters < 2 ? "" : w;
    }

    // ── navigation prompts (dropped before any model) ─────────────────────────────────

    private static final Pattern GUIDANCE = Pattern.compile(
        "\\d[\\d,.]*\\s*(?:미터|m|킬로미터|km|키로)\\s*(?:앞|전방|후|이후|직진)"
        + "|(?:[일이삼사오육칠팔구십백천]+)\\s*(?:미터|키로미터|킬로미터)\\s*(?:앞|전방|후)"
        + "|(?:우회전|좌회전|유턴|직진|우측|좌측)\\s*(?:입니다|하십시오|하세요|하시기|방향입니다|차로|입니다요)"
        + "|경로를\\s*(?:재탐색|다시\\s*탐색|변경|안내)|재탐색합니다|새로운\\s*경로"
        + "|목적지\\s*(?:에\\s*도착|부근|까지|입니다|에\\s*거의)|안내를\\s*(?:시작|종료)합니다|안내를\\s*마칩니다"
        + "|(?:과속|신호|구간)\\s*단속|단속\\s*(?:카메라|구간)|제한\\s*속도|어린이\\s*보호\\s*구역|방지턱"
        + "|(?:톨게이트|요금소|분기점|나들목|교차로|회전\\s*교차로|IC|JC)\\s*(?:에서|입니다|방면|진입)|(?:고속도로|도시고속도로)\\s*(?:진입|출구)"
        + "|(?:오른쪽|왼쪽)\\s*방향(?:입니다|으로\\s*(?:진행|가세요|진입))|차로로\\s*(?:진입|이동|주행)|(?:우측|좌측)\\s*(?:도로|차로)");

    /** Whether the words are a navigation app's prompt ("300미터 앞에서 우회전입니다", "경로를 재탐색합니다"). */
    public static boolean navigationPrompt(String words) {
        return words != null && GUIDANCE.matcher(words).find();
    }

    // ── what the model is told and given ──────────────────────────────────────────────

    /**
     * The phone's tools this mode may use (BuddyTools' declarations, done by BuddyActs): opening and closing apps, directions,
     * music and its controls, sound, brightness, quick settings, alarms and timers, the apps' own ways (a call or a text filled
     * in for the user to send, the camera …), macros, and a multi-step phone job. No answers, no web research, no jobs elsewhere.
     */
    public static final Set<String> TOOLS = Set.of("open_app", "close_app", "navigate", "map_search", "play", "media", "volume", "brightness",
        "phone_setting", "settings", "torch", "rotation", "alarm", "timer", "show_alarms", "show_timers", "call", "message", "share", "email",
        "camera", "gallery", "contacts", "calendar_add", "calendar_view", "memo", "recorder", "app_settings", "downloads", "search", "open_url",
        "home_page", "macro", "phone_job", "translate");
    /** A tool's values that must be there, or the call is nothing (an empty open_app opens nothing). */
    static final Map<String, List<String>> REQUIRED = Map.ofEntries(
        Map.entry("open_app", List.of("app")), Map.entry("navigate", List.of("destination")), Map.entry("map_search", List.of("query")),
        Map.entry("play", List.of("query")), Map.entry("media", List.of("command")), Map.entry("alarm", List.of("hour")),
        Map.entry("timer", List.of("seconds")), Map.entry("torch", List.of("on")), Map.entry("rotation", List.of("mode")),
        Map.entry("phone_setting", List.of("setting")), Map.entry("settings", List.of("panel")), Map.entry("search", List.of("query")),
        Map.entry("open_url", List.of("url")), Map.entry("share", List.of("text")), Map.entry("message", List.of("text")),
        Map.entry("app_settings", List.of("app")), Map.entry("home_page", List.of("page")), Map.entry("memo", List.of("text")),
        Map.entry("phone_job", List.of("request")), Map.entry("calendar_add", List.of("title")), Map.entry("translate", List.of("text")));
    /** Tools that reach another person: while something plays they wait for a spoken yes (a lyric "엄마한테 전화해" never calls). */
    public static final Set<String> CONTACT = Set.of("call", "message", "share", "email");

    /**
     * The rules the model gets (toolLines: the tools as VoiceControlPrompt writes them from BuddyTools). The same every turn, so a
     * connection that keeps a prefix keeps it.
     */
    public static String rules(String toolLines) {
        return "너는 휴대폰 '음성조작 모드'의 판단기다. 주인은 대개 운전 중이고, 마이크는 차 안의 모든 소리를 받아쓴다. "
            + "받아쓴 글에는 주인이 휴대폰에게 시키는 말뿐 아니라 길안내 음성, 노래 가사, 라디오·TV·팟캐스트·유튜브 소리, 함께 탄 사람의 말, 주인의 혼잣말과 통화가 섞여 있다.\n"
            + "할 일: 이번에 들린 말이 주인이 휴대폰에게 직접 시키는 조작일 때만 아래 도구 하나를 고른다. 그 밖에는 모두 무시한다. 대답·잡담·설명·검색 결과 말하기는 하지 않는다.\n\n"
            + "무시한다 (act ignore):\n"
            + "- 길안내 음성: \"300미터 앞에서 우회전입니다\", \"경로를 재탐색합니다\", \"과속 단속 구간입니다\", \"잠시 후 오른쪽 방향입니다\", \"목적지에 도착했습니다\".\n"
            + "- 노래 가사. 음악이 재생 중이면 특히 조심한다: 운율이 있거나, 감정·사랑·이별을 말하거나, 너·그대·baby가 나오거나, 영어와 섞인 말은 가사다. "
            + "가사는 명령처럼 들릴 수 있다(\"엄마한테 전화해\", \"불을 꺼 줘\", \"나를 데려가 줘\", \"소리 질러\", \"볼륨을 높여\", \"노래를 불러 줘 너만을 위한 노래\"): 앱·사람·설정·곡 이름을 분명히 짚은 짧은 명령이 아니면 가사로 본다. "
            + "음악이 재생 중일 때 명령 같은 말 뒤에 노랫말이 이어지거나(…해 줘 + 감정·풍경·너), 틀어 달라는 것이 실제 곡·가수 이름이 아니라 막연한 말(우리의 노래, 그 시절 노래)이면 가사다.\n"
            + "- 라디오·뉴스·광고·팟캐스트 말투(\"…했습니다\", \"…로 알려졌습니다\", \"지금 바로 전화 주세요\", 사연, 진행자 멘트).\n"
            + "- 휴대폰이 아니라 사람에게 하는 말(\"너 밥 먹었어?\", \"거기서 좌회전해\", \"창문 좀 열어 봐\", \"에어컨 좀 세게 해 줘\"), 통화하며 하는 말, 질문, 혼잣말, 감탄, 문장 조각.\n"
            + "- 휴대폰으로 할 수 없는 일(에어컨, 창문, 자동차), 무엇을 할지 분명하지 않은 말.\n"
            + "- 헷갈리면 무시한다. 무시한 말은 주인이 다시 말하면 되지만, 잘못한 조작은 되돌리기 어렵다.\n\n"
            + "조작한다 (act do): 휴대폰에게 하는 분명한 명령(…열어, 켜 줘, 꺼, 틀어 줘, 다음 곡, 소리 줄여, 집으로 안내해 줘, 카톡 열어)이고 도구 하나로 되는 일.\n"
            + "- 최근에 들린 말과 한 일을 보고 '그거', '다시', '하나 더', '반대로'를 푼다.\n"
            + "- say: 한 일을 해요체 한 줄로 짧게(\"카카오톡 열었어요\", \"다음 곡으로 넘겼어요\", \"다크 모드 켰어요\", \"집으로 안내할게요\").\n"
            + "- 노래·영상을 이름으로 틀 때는 play, 재생 중인 음악을 멈추거나 넘길 때는 media, 켜고 끄기만 하면 되는 설정은 phone_setting.\n\n"
            + "모드 바꾸기: 음성 대화(대화 모드)로 바꾸라는 말이면 {\"act\":\"switch\"}, 음성조작을 끄라는 말이면 {\"act\":\"stop\"}.\n\n"
            + "답은 JSON 한 줄만 쓴다. 다른 글, 생각, 설명, 코드 블록은 쓰지 않는다:\n"
            + "{\"act\":\"ignore\"}\n"
            + "{\"act\":\"do\",\"tool\":\"도구 이름\", 그 도구의 값들, \"say\":\"한 줄\"}\n\n"
            + "도구:\n" + (toolLines == null ? "" : toolLines.strip());
    }

    /** An utterance heard before this one: how long ago, its words, what came of it ("무시함", "한 일: open_app 카카오톡"). */
    public record Heard(long agoMs, String words, String outcome) {}
    /**
     * What the model is told of the moment: what plays ("" for nothing; "아이유 - 좋은 날 · 멜론"), whether navigation runs
     * ("" for none; "네이버 지도"), whether the navigation voice was speaking as these words were heard, and the recent utterances.
     */
    public record Moment(String playing, boolean playingNow, String navigation, boolean navSpeaking, List<Heard> recent) {
        public Moment { playing = playing == null ? "" : playing; navigation = navigation == null ? "" : navigation; recent = recent == null ? List.of() : recent; }
        public static final Moment NONE = new Moment("", false, "", false, List.of());
    }

    /** The input for one utterance: the moment, the recent words (oldest first), then the words heard now. */
    public static String input(Moment m, String words) {
        StringBuilder b = new StringBuilder("[상황]\n");
        b.append("지금 재생: ").append(m.playing().isEmpty() ? "없음" : m.playing() + (m.playingNow() ? " (재생 중)" : " (멈춤)")).append('\n');
        b.append("길안내: ").append(m.navigation().isEmpty() ? "꺼짐" : m.navigation() + " 길안내 중").append('\n');
        if (m.navSpeaking()) b.append("이 말이 들릴 때 길안내 음성이 나오고 있었다.\n");
        b.append("\n[최근에 들린 말]\n");
        if (m.recent().isEmpty()) b.append("없음\n");
        for (Heard h : m.recent()) b.append("- ").append(Math.max(1, Math.round(h.agoMs() / 1000.0))).append("초 전: \"").append(h.words()).append("\" → ").append(h.outcome()).append('\n');
        b.append("\n[이번에 들린 말]\n\"").append(words == null ? "" : words.strip()).append("\"");
        return b.toString();
    }

    // ── the model's decision ──────────────────────────────────────────────────────────

    public enum Kind { IGNORE, DO, SWITCH, STOP }
    /** What the model decided: nothing, a tool act ({"tool": …, its values}) with its line, switch to voice talk, or the end. */
    public record Decision(Kind kind, JSONObject act, String say, String why) {
        static Decision ignore(String why) { return new Decision(Kind.IGNORE, null, "", why); }
    }

    private static final Pattern THINK = Pattern.compile("(?s)<think>.*?</think>|(?s)^.*?</think>");

    /**
     * The model's answer read as a decision. Anything that is not one clear call of this mode's tools with what it needs (no JSON,
     * an unknown tool, a missing value, words for an answer) is nothing done: noise never becomes an act.
     */
    public static Decision decide(String answer) {
        if (answer == null) return Decision.ignore("빈 답");
        String text = THINK.matcher(answer).replaceAll("").replaceAll("```(?:json)?", "").strip();
        JSONObject o = firstObject(text);
        if (o == null) return Decision.ignore("JSON 아님");
        String act = o.optString("act", o.optString("action")).strip().toLowerCase(Locale.ROOT);
        switch (act) {
            case "switch", "voice", "to_voice" -> { return new Decision(Kind.SWITCH, null, "", ""); }
            case "stop", "end", "off" -> { return new Decision(Kind.STOP, null, "", ""); }
            case "do", "tool", "act" -> {}
            default -> { return Decision.ignore(act.isEmpty() ? "act 없음" : "무시"); }
        }
        String tool = o.optString("tool", o.optString("name")).strip();
        if (!TOOLS.contains(tool)) return Decision.ignore("쓸 수 없는 도구: " + tool);
        JSONObject call = new JSONObject();
        try {
            call.put("tool", tool);
            JSONObject args = o.optJSONObject("args"); if (args == null) args = o.optJSONObject("arguments");
            for (JSONObject from : args == null ? List.of(o) : List.of(o, args))
                for (java.util.Iterator<String> keys = from.keys(); keys.hasNext();) { String key = keys.next(); if (!Set.of("act", "action", "tool", "name", "say", "args", "arguments").contains(key) && !call.has(key)) call.put(key, from.get(key)); }
        } catch (Exception broken) { return Decision.ignore("값을 읽지 못함"); }
        for (String need : REQUIRED.getOrDefault(tool, List.of())) {
            Object v = call.opt(need);
            if (v == null || v == JSONObject.NULL || v instanceof String s && s.isBlank()) return Decision.ignore(tool + "에 " + need + " 없음");
        }
        // A call or a text goes to someone named (a bare "전화해" from a song names no one).
        if (Set.of("call", "message").contains(tool) && call.optString("who").isBlank() && call.optString("number").isBlank()) return Decision.ignore(tool + "에 받는 사람 없음");
        String say = o.optString("say").strip();
        return new Decision(Kind.DO, call, say.length() > 40 ? say.substring(0, 40) : say, "");
    }
    /** The first JSON object in text (a model may write a word before it), or null. */
    static JSONObject firstObject(String text) {
        for (int start = text.indexOf('{'); start >= 0; start = text.indexOf('{', start + 1)) {
            int depth = 0; boolean quoted = false;
            for (int i = start; i < text.length(); i++) {
                char c = text.charAt(i);
                if (quoted) { if (c == '\\') i++; else if (c == '"') quoted = false; continue; }
                if (c == '"') quoted = true;
                else if (c == '{') depth++;
                else if (c == '}' && --depth == 0) {
                    try { return new JSONObject(text.substring(start, i + 1)); } catch (Exception notJson) { break; }
                }
            }
        }
        return null;
    }

    /** Whether this act waits for a spoken yes: one that reaches another person while something plays (a song may say it). */
    public static boolean confirmFirst(JSONObject act, boolean playing) {
        return act != null && playing && CONTACT.contains(act.optString("tool"));
    }
    /** The bubble's question for an act that waits for a yes ("엄마에게 전화 걸까요? ‘응’ 하면 할게요"). */
    public static String confirmQuestion(JSONObject act) {
        String who = act.optString("who").strip(), app = act.optString("app").strip();
        String what = switch (act.optString("tool")) {
            case "call" -> (who.isEmpty() ? "" : who + "에게 ") + "전화 걸까요?";
            case "message" -> (who.isEmpty() ? "" : who + "에게 ") + "문자 쓸까요?";
            case "email" -> "메일 쓸까요?";
            default -> (app.isEmpty() ? "" : app + "으로 ") + "보낼까요?";
        };
        return what + " ‘응’ 하면 할게요";
    }

    /** A line of the phone's acts (BuddyActs speaks as 퍼레, 반말) as the bubble's 해요체: "지도를 못 열었어." → "지도를 못 열었어요." */
    public static String polite(String line) {
        if (line == null) return "";
        String s = line.strip().replaceAll("[!！]+$", ".");
        Matcher m = Pattern.compile("(줘|어|아|야|해|게|지|네|봐|래)([.?…~]*)$").matcher(s);
        if (!m.find()) return s;
        String end = switch (m.group(1)) { case "줘" -> "주세요"; case "야" -> "예요"; case "해" -> "해요"; case "게" -> "게요"; case "지" -> "지요"; case "네" -> "네요"; case "봐" -> "봐요"; case "래" -> "래요"; default -> m.group(1) + "요"; };
        String mark = m.group(2).isEmpty() ? "." : m.group(2);
        // 거야 → 거예요, 이야 → 이에요
        String head = s.substring(0, m.start());
        if ("야".equals(m.group(1)) && head.endsWith("이")) { head = head.substring(0, head.length() - 1); end = "이에요"; }
        return head + end + mark;
    }

    // ── the edge handle ───────────────────────────────────────────────────────────────

    /** What a pull on the edge handle does (준: "기본을 음성조작 모드로 하고"): ends what runs, else starts 음성조작 모드. */
    public enum Edge { START_CONTROL, END_CONTROL, END_VOICE }
    public static Edge edge(boolean controlOn, boolean voiceOn) {
        if (voiceOn) return Edge.END_VOICE;
        return controlOn ? Edge.END_CONTROL : Edge.START_CONTROL;
    }

    // ── speech to text ────────────────────────────────────────────────────────────────

    /** Gemini 3.5 Transcribe Live (streaming, the default), Groq Whisper (free, per utterance), the phone's own recognizer. */
    public static final String STT_GEMINI = "gemini", STT_WHISPER = "whisper", STT_PHONE = "phone";
    public static final List<String> STTS = List.of(STT_GEMINI, STT_WHISPER, STT_PHONE);
    public static String sttLabel(String id) {
        return switch (id == null ? "" : id) { case STT_WHISPER -> "Groq Whisper"; case STT_PHONE -> "휴대폰 인식기"; default -> "Gemini 3.5 Transcribe Live"; };
    }
    public static String sttShort(String id) {
        return switch (id == null ? "" : id) { case STT_WHISPER -> "Whisper"; case STT_PHONE -> "휴대폰"; default -> "Gemini"; };
    }
    /** The recognizer used: the chosen one when it can run (its key, its sign-in), else the next in STTS that can; "" none. */
    public static String stt(String chosen, Predicate<String> usable) {
        String first = STTS.contains(chosen) ? chosen : STT_GEMINI;
        if (usable.test(first)) return first;
        for (String id : STTS) if (!id.equals(first) && usable.test(id)) return id;
        return "";
    }
    /** Said once in the bubble when another recognizer hears instead of the chosen one ("" when it is the chosen one). */
    public static String sttNote(String chosen, String used) {
        String first = STTS.contains(chosen) ? chosen : STT_GEMINI;
        if (used.equals(first)) return "";
        String why = switch (first) { case STT_WHISPER -> "Groq 연결이 없어"; case STT_PHONE -> "휴대폰 인식기를 못 써"; default -> "Gemini 키가 없어"; };
        return used.isEmpty() ? why + "서 들을 방법이 없어요" : why + "서 " + sttShort(used) + "로 들어요";
    }

    // ── the mode's AI ─────────────────────────────────────────────────────────────────

    /** One of the app's AI connections: connected, and whether a request costs nothing (a subscription or a free tier). */
    public record Connection(String engine, boolean ready, boolean costsNothing) {}
    /**
     * The order a default is taken in (fast first): Groq's free tier, the GPT, Grok and Claude subscriptions, NVIDIA's free tier,
     * Antigravity's subscription (a command line: slower). Gemini is never a default (its key is paid, its free tier may keep
     * what is sent), nor any paid key (준: "저절로 넘겨받는 작업은 무료나 구독우선으로").
     */
    public static final List<String> PREFERRED = List.of(WorkBook.GROQ, WorkBook.CHATGPT, WorkBook.GROK, WorkBook.CLAUDE, WorkBook.NIM, WorkBook.ANTIGRAVITY);
    /** The default AI: the first of PREFERRED that is connected and costs nothing; "" none (the user picks one). */
    public static String defaultEngine(List<Connection> connections) {
        for (String engine : PREFERRED)
            for (Connection c : connections) if (c.engine().equals(engine) && c.ready() && c.costsNothing()) return engine;
        return "";
    }
    /** Who answers: the AI the mode has (the user's pick or its default) while connected, else a free or subscription one; "" none. */
    public static String engine(String chosen, List<Connection> connections) {
        for (Connection c : connections) if (c.engine().equals(chosen) && c.ready()) return chosen;
        return defaultEngine(connections);
    }

    /** "로" or "으로" after the word, read as it is said (digits and Latin letters too: "GPT-5.5로", "높음으로"). */
    public static String ro(String word) {
        String w = word == null ? "" : word.strip();
        if (w.isEmpty()) return "로";
        char c = w.charAt(w.length() - 1);
        if (c >= '가' && c <= '힣') { int fin = (c - '가') % 28; return fin == 0 || fin == 8 ? "로" : "으로"; }
        if (Character.isDigit(c)) return "036".indexOf(c) >= 0 ? "으로" : "로";
        char l = Character.toLowerCase(c);
        return l == 'm' || l == 'n' ? "으로" : "로";
    }

    /** The recent utterances kept for the next turns: the last few, oldest first. */
    public static List<Heard> keep(List<Heard> recent, Heard now, int most) {
        List<Heard> out = new ArrayList<>(recent == null ? List.of() : recent); out.add(now);
        while (out.size() > most) out.remove(0);
        return out;
    }
}
