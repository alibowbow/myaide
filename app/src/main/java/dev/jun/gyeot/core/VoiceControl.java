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

    // Accept the recognizer's near matches for 조작/대화 only as part of a mode name.
    private static final String TALK_NAME = "(?:(?:음성대화|보이스대화|목소리대화|음성으로대화|라이브대화|실시간대화)(?:모드)?|대화모드|음성모드|음성(?:대하|대와|대아)모드)";
    private static final String CONTROL_NAME = "(?:(?:음성조작|음성으로조작)(?:모드)?|조작모드|(?:음성)?명령모드|음성(?:저장|조장|조각|좌작|자작)모드)";
    private static final Pattern VOICE_TALK = Pattern.compile(TALK_NAME), CONTROL = Pattern.compile(CONTROL_NAME);
    private static final String POLITE = "(?:줘(?:요)?|주세요|줄래(?:요)?|봐(?:요)?|요)?";
    private static final String SWITCH_VERB = "(?:바꿔|돌려|돌아가|넘어가|켜|열어|가|해)" + POLITE
        + "|(?:전환|변경|시작|복귀)(?:해" + POLITE + "|하자|하죠|합시다)?"
        + "|바꾸(?:자|죠)|돌아가자|넘어가자|가자|하자|켜자";
    private static final Pattern SWITCH_REQUEST = Pattern.compile("(?:음|어|응|이제|다시)?(?:(?:" + TALK_NAME + "|" + CONTROL_NAME + ")에서)?"
        + "(" + TALK_NAME + "|" + CONTROL_NAME + ")((?:으로|로|을|를)?)(?:좀)?(" + SWITCH_VERB + ")?");
    // Dictation can append a separate hesitation after a complete command.
    private static final Pattern TRAILING_FILLER = Pattern.compile("[.!。！,，]\\s*(?:네|예|응)\\s*[,，]?\\s*(?:그리고)?[.!。！]*$");
    private static final Pattern OFF = Pattern.compile("꺼|끄|끈|종료|그만|끝|멈춰|멈추|중지|해제|닫아");
    /** The whole utterance only one of these: the mode ends (a lyric "이제 그만 울어요" is more than this). */
    private static final Pattern BARE_STOP = Pattern.compile("^(?:이제|됐어|자|그냥)?(?:그만|그만해|그만해줘|그만해요|그만할게|그만하자|종료|종료해|종료해줘|끝|끝내|끝내줘|끝내자|끝났어)(?:요)?$");
    /**
     * Of those, the ones that name nothing to end (종료, 끝): while road guidance or music runs they are about that, not the
     * mode (준 said "종료해 줘" to end Naver Map's guidance and the mode ended instead); "그만" stays the mode's word.
     */
    private static final Pattern BARE_END = Pattern.compile("^(?:이제|됐어|자|그냥)?(?:종료|종료해|종료해줘|끝|끝내|끝내줘|끝내자|끝났어)(?:요)?$");

    /** The words without spaces and punctuation, in lower case. */
    static String flat(String words) {
        return words == null ? "" : words.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·…~。，！？“”‘’「」]+", "");
    }

    /** Whether the words name one of the modes (음성조작, 음성 대화): only then may a model's "stop" end the mode while something runs. */
    public static boolean namesMode(String words) { String t = flat(words); return CONTROL.matcher(t).find() || VOICE_TALK.matcher(t).find(); }

    /** A question about the modes ("음성조작 모드 어떻게 켜?", "켜는 법 알려 줘") switches nothing. */
    private static final Pattern QUESTION = Pattern.compile("어떻게|방법|는법|하는법|뭐야|뭔데|뭐지|뭐예요|알려|설명|왜|언제|어디|무슨|되나|될까|할까|나요|까요");

    public static Command command(String words) { return command(words, false); }
    public static Command command(String words, boolean busy) { return command(words, busy, false); }

    /** A complete destination or command. Over background audio a bare name needs a trusted input. */
    public static Command command(String words, boolean busy, boolean allowBareName) {
        String raw = words == null ? "" : words.strip();
        String t = flat(raw);
        if (t.isEmpty()) return Command.NONE;
        if (BARE_STOP.matcher(t).matches()) return busy && BARE_END.matcher(t).matches() ? Command.NONE : Command.STOP;
        if (QUESTION.matcher(t).find() || (raw.endsWith("?") || raw.endsWith("？")) && !t.matches(".*줄래(?:요)?$")) return Command.NONE;
        if (VOICE_TALK.matcher(t).find() || CONTROL.matcher(t).find()) {
            if (OFF.matcher(t).find() && !t.contains("지마") && !t.contains("지말") && !t.contains("하지않")) return Command.STOP;
            // Keep quotes and internal sentence punctuation out of the grammar. A mention, another command or a
            // negation after a plausible prefix must not be taken as a completed switch.
            String request = TRAILING_FILLER.matcher(raw).replaceFirst("").replaceAll("[.!?。！？…~]+$", "")
                .replaceFirst("^(음|어|응)\\s*[,，]\\s*", "$1").replaceAll("\\s+", "");
            java.util.regex.Matcher match = SWITCH_REQUEST.matcher(request);
            if (match.matches()) {
                String name = match.group(1), particle = match.group(2);
                boolean control = CONTROL.matcher(name).matches();
                if (match.group(3) == null && !particle.endsWith("로")) {
                    if (!particle.isEmpty() || !request.endsWith(name) || !control && !name.endsWith("모드")) return Command.NONE;
                    boolean canonical = name.equals("음성대화모드") || name.equals("음성조작모드");
                    if (busy && !(allowBareName && canonical)) return Command.NONE;
                }
                return control ? Command.TO_CONTROL : Command.TO_VOICE;
            }
        }
        return Command.NONE;
    }

    public static boolean switchSaid(String words, boolean busy) { return command(words, busy) == Command.TO_VOICE; }

    /**
     * A finished job's line in the bubble (준: "너무 말이 많아", "필요없는 말을 자꾸 해서 귀가 아퍼": "TradingView 일 끝났어! 눌러 봐요."
     * was said aloud): 퍼레's notification words without their "눌러 봐" (there is nothing to tap in a bubble), in 해요체.
     */
    public static String jobLine(String passing) {
        String s = passing == null ? "" : passing.strip().replaceAll("\\s*(?:눌러서 봐 줘|눌러 봐요?|눌러서 확인해 줘)[.!]?$", "").strip();
        return polite(s);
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
        + "|(?:오른쪽|왼쪽)\\s*방향(?:입니다|으로\\s*(?:진행|가세요|진입))|차로로\\s*(?:진입|이동|주행)|(?:우측|좌측)\\s*(?:도로|차로)"
        + "|안전\\s*운전\\s*하(?:세요|십시오)|안내를\\s*시작하겠습니다");

    /** Whether the words are a navigation app's prompt ("300미터 앞에서 우회전입니다", "경로를 재탐색합니다"). */
    public static boolean navigationPrompt(String words) {
        return words != null && GUIDANCE.matcher(words).find();
    }

    // ── what the model is told and given ──────────────────────────────────────────────

    /**
     * The phone's tools this mode may use (BuddyTools' declarations, done by BuddyActs): opening and closing apps, directions,
     * music and its controls (들퍼레 하이파이 too: YouTube Music driven and checked), sound, brightness, quick settings, alarms and timers, the apps' own ways (a call or a text filled
     * in for the user to send, the camera …), macros, and a multi-step phone job. No answers, no web research, no jobs elsewhere.
     */
    public static final Set<String> TOOLS = Set.of("open_app", "close_app", "navigate", "map_search", "play", "media", "volume", "brightness",
        "phone_setting", "settings", "torch", "rotation", "video_fullscreen", "phone_key", "navigate_end", "alarm", "timer", "show_alarms", "show_timers", "call", "message", "share", "email",
        "camera", "gallery", "contacts", "calendar_add", "calendar_view", "memo", "recorder", "app_settings", "downloads", "search", "open_url",
        "home_page", "self_open", "lp_deck", "browser_tab", "browser_panel", "macro", "phone_job", "translate", HiFi.FUNCTION);
    /** A tool's values that must be there, or the call is nothing (an empty open_app opens nothing). */
    static final Map<String, List<String>> REQUIRED = Map.ofEntries(
        Map.entry("open_app", List.of("app")), Map.entry("navigate", List.of("destination")), Map.entry("map_search", List.of("query")),
        Map.entry("play", List.of("query")), Map.entry("media", List.of("command")), Map.entry("alarm", List.of("hour")),
        Map.entry("timer", List.of("seconds")), Map.entry("torch", List.of("on")), Map.entry("rotation", List.of("mode")),
        Map.entry("phone_setting", List.of("setting")), Map.entry("settings", List.of("panel")), Map.entry("search", List.of("query")),
        Map.entry("open_url", List.of("url")), Map.entry("share", List.of("text")), Map.entry("message", List.of("text")),
        Map.entry("app_settings", List.of("app")), Map.entry("home_page", List.of("page")), Map.entry("memo", List.of("text")),
        Map.entry("phone_job", List.of("request")), Map.entry("calendar_add", List.of("title")), Map.entry("translate", List.of("text")),
        Map.entry("phone_key", List.of("key")), Map.entry("self_open", List.of("screen")), Map.entry("lp_deck", List.of("deck")),
        Map.entry("browser_tab", List.of("tab")), Map.entry("browser_panel", List.of("open")), Map.entry(HiFi.FUNCTION, List.of("do")));
    /** Tools that reach another person: while something plays they wait for a spoken yes (a lyric "엄마한테 전화해" never calls). */
    public static final Set<String> CONTACT = Set.of("call", "message", "share", "email");

    /**
     * The rules the model gets (toolLines: the tools as VoiceControlPrompt writes them from BuddyTools). The same every turn, so a
     * connection that keeps a prefix keeps it.
     */
    public static String rules(String toolLines) {
        return "너는 휴대폰 '음성조작 모드'의 판단기다. 주인은 대개 운전 중이고, 마이크는 차 안의 모든 소리를 받아쓴다: 주인이 휴대폰에 시키는 말, "
            + "길안내 음성, 노래 가사, 라디오·TV·유튜브 소리, 함께 탄 사람의 말, 주인의 혼잣말과 통화. "
            + "받아쓰기는 앱·장소·곡·사람 이름을 비슷한 소리로 잘못 적곤 한다: 소리가 가까운 이름으로 읽는다(잘못 들린 명령도 명령).\n"
            + "할 일: 이번에 들린 말이 주인이 휴대폰에게 시키는 조작이면 도구 하나를, 휴대폰(AI)에게 맡기는 부탁이면 ask를 고르고, 그 밖에는 모두 무시한다.\n\n"
            + "무시 (ignore):\n"
            + "- 길안내 음성(\"300미터 앞에서 우회전입니다\").\n"
            + "- 노래 가사: 운율·감정·사랑·이별, 너·그대·baby, 영어 섞인 말. 가사는 명령처럼 들린다(\"엄마한테 전화해\", \"불을 꺼 줘\", \"볼륨을 높여\"): "
            + "음악 중에는 앱·사람·설정·곡 이름을 짚은 짧은 명령만 명령이다. 명령 뒤에 노랫말이 이어지거나, 실제 곡이 아닌 막연한 것(우리의 노래)을 틀라는 말도 가사다.\n"
            + "- 라디오·뉴스·광고 말투(…했습니다, 지금 전화 주세요, 사연).\n"
            + "- 사람에게 하는 말과 사람에게 하는 질문(\"너 밥 먹었어?\", \"거기서 좌회전해\", \"창문 좀 열어 봐\"), 통화, 혼잣말, 감탄, 문장 조각.\n"
            + "- 휴대폰으로 못 하는 일(에어컨·창문·자동차), 무엇을 할지 모를 말. 헷갈리면 무시한다: 무시한 말은 다시 말하면 되지만 잘못한 조작은 되돌리기 어렵다.\n\n"
            + "조작 (do): 휴대폰에게 하는 분명한 명령이고 도구 하나로 되는 일.\n"
            + "- [상황]의 자주 가는 곳 + 가자·가 줘·안내해 줘(\"집으로 가자\")는 navigate, destination은 그 이름 그대로(몇 글자만 같은 곳은 들은 그대로: 사천역 ≠ 사천집). \"집에 갈래?\"는 사람에게 하는 말.\n"
            + "- 홈·홈 화면·바탕화면은 phone_key home, 뒤로는 phone_key back(길안내 아님), 화면 캡처·스크린샷은 phone_key screenshot. 시키는 말 없이 이름만 들린 \"홈으로\", \"세로 화면\", \"알림창\"은 조각이라 무시.\n"
            + "- 길안내 중의 막연한 \"종료해 줘\"·\"꺼 줘\"는 navigate_end, 음악만 나오면 media pause.\n"
            + "- 최근에 들린 말과 한 일로 '그거'·'다시'·'하나 더'·'반대로'를 푼다.\n"
            + "- say: 한 일을 해요체 한 줄로(\"카카오톡 열었어요\").\n\n"
            + "맡김 (ask): 도구로 안 되는 부탁(종목·차트 분석, 뉴스·날씨, 조사·요약, 작업창·연구실 같은 앱 기능). request는 주인의 말(잘못 들린 이름만 고침: 실스크 → SEALSQ).\n"
            + "모드: 음성 대화로 바꾸라면 {\"act\":\"switch\"}, 음성조작·음성 대화를 짚어 끄라면 {\"act\":\"stop\"}.\n\n"
            + "답은 JSON 한 줄만(다른 글·생각·설명·코드 블록 없이):\n"
            + "{\"act\":\"ignore\"}\n"
            + "{\"act\":\"do\",\"tool\":\"도구 이름\", 그 도구의 값들, \"say\":\"한 줄\"}\n"
            + "{\"act\":\"ask\",\"request\":\"부탁\",\"say\":\"한 줄\"}\n\n"
            + "도구:\n" + (toolLines == null ? "" : toolLines.strip());
    }

    /** An utterance heard before this one: how long ago, its words, what came of it ("무시함", "한 일: open_app 카카오톡"). */
    public record Heard(long agoMs, String words, String outcome) {}
    /**
     * What the model is told of the moment: what plays ("" for nothing; "아이유 - 좋은 날 · 멜론"), whether navigation runs
     * ("" for none; "네이버 지도"), whether the navigation voice was speaking as these words were heard, and the recent utterances.
     */
    public record Moment(String playing, boolean playingNow, String navigation, boolean navSpeaking, List<Heard> recent, List<String> places, String front) {
        public Moment { playing = playing == null ? "" : playing; navigation = navigation == null ? "" : navigation; recent = recent == null ? List.of() : recent; places = places == null ? List.of() : places; front = front == null ? "" : front; }
        /** With no screen of the app in front that has its own AI. */
        public Moment(String playing, boolean playingNow, String navigation, boolean navSpeaking, List<Heard> recent, List<String> places) { this(playing, playingNow, navigation, navSpeaking, recent, places, ""); }
        /** Without the saved places' words (자주 가는 곳: "집", "회사" …). */
        public Moment(String playing, boolean playingNow, String navigation, boolean navSpeaking, List<Heard> recent) { this(playing, playingNow, navigation, navSpeaking, recent, List.of()); }
        public static final Moment NONE = new Moment("", false, "", false, List.of());
    }

    private static final Pattern APP_WORD = Pattern.compile("(앱|어플|애플리케이션|어플리케이션)(을|를|에서|으로|로|에|은|는|도|이|가)?(\\s|$)|\\bapp\\b", Pattern.CASE_INSENSITIVE);
    /** The words call what they name an app ("트레이딩뷰 앱 열어 줘", "카톡 어플에서"): the phone's app, not a site in the AI 브라우저. */
    public static boolean namesApp(String words) { return words != null && APP_WORD.matcher(words).find(); }

    /**
     * The screen of this app in front that has its own AI, as the model reads it (FrontAgent): "" for none. drives: that AI
     * works on the screen itself (the AI 브라우저: tabs, sites, presses, scrolling), so orders for the screen go to it as ask.
     */
    public static String frontLine(String name, boolean drives) {
        if (name == null || name.isBlank()) return "";
        return drives ? name.strip() + " (이 화면의 AI가 새 탭·사이트 열기·검색·누르기·스크롤·읽기를 한다: 이 화면에서 할 일이나 이 화면에 대한 말은 ask)"
            : name.strip() + " (이 화면의 AI에게 하는 질문·부탁은 ask)";
    }

    /** The input for one utterance: the moment, the recent words (oldest first), then the words heard now. */
    public static String input(Moment m, String words) { return input(m, words, false); }
    public static String input(Moment m, String words, boolean typed) {
        StringBuilder b = new StringBuilder("[상황]\n");
        b.append("지금 재생: ").append(m.playing().isEmpty() ? "없음" : m.playing() + (m.playingNow() ? " (재생 중)" : " (멈춤)")).append('\n');
        b.append("길안내: ").append(m.navigation().isEmpty() ? "꺼짐" : m.navigation() + " 길안내 중").append('\n');
        if (m.navSpeaking()) b.append("이 말이 들릴 때 길안내 음성이 나오고 있었다.\n");
        if (!m.places().isEmpty()) b.append("자주 가는 곳: ").append(String.join(", ", m.places())).append('\n');
        if (!m.front().isEmpty()) b.append("앞 화면: ").append(m.front()).append('\n');
        b.append("\n[최근에 들린 말]\n");
        if (m.recent().isEmpty()) b.append("없음\n");
        for (Heard h : m.recent()) b.append("- ").append(Math.max(1, Math.round(h.agoMs() / 1000.0))).append("초 전: \"").append(h.words()).append("\" → ").append(h.outcome()).append('\n');
        b.append(typed ? "\n[사용자가 직접 입력한 명령 · 전체 요청을 수행]\n\"" : "\n[이번에 들린 말]\n\"").append(words == null ? "" : words.strip()).append("\"");
        return b.toString();
    }

    // ── the model's decision ──────────────────────────────────────────────────────────

    public enum Kind { IGNORE, DO, SWITCH, STOP, ASK }
    /**
     * What the model decided: nothing, a tool act ({"tool": …, its values}) with its line, switch to voice talk, the end, or a
     * request handed to the main chat's AI (ASK: {"tool":"ask","request": the judge's reading, "" none}, core/VoiceBrief).
     */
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
            case "ask", "question", "delegate", "hand", "brief" -> { return ask(o); }
            case "do", "tool", "act" -> { if (VoiceBrief.TOOL.equals(o.optString("tool").strip())) return ask(o); }
            default -> { return Decision.ignore(act.isEmpty() ? "act 없음" : "무시"); }
        }
        // "name" is the tool only when there is no "tool" (a macro's own "name" is its value).
        boolean named = !o.has("tool");
        String tool = (named ? o.optString("name") : o.optString("tool")).strip();
        if (!TOOLS.contains(tool)) return Decision.ignore("쓸 수 없는 도구: " + tool);
        JSONObject call = new JSONObject();
        try {
            call.put("tool", tool);
            JSONObject args = o.optJSONObject("args"); if (args == null) args = o.optJSONObject("arguments");
            Set<String> own = named ? Set.of("act", "action", "tool", "name", "say", "args", "arguments") : Set.of("act", "action", "tool", "say", "args", "arguments");
            for (JSONObject from : args == null ? List.of(o) : List.of(o, args))
                for (java.util.Iterator<String> keys = from.keys(); keys.hasNext();) { String key = keys.next(); if ((from == args ? !Set.of("tool", "act", "say").contains(key) : !own.contains(key)) && !call.has(key)) call.put(key, from.get(key)); }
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
    /** A request handed to the main chat (VoiceBrief): the judge's reading of the words ("" when it gave none) and its line. */
    private static Decision ask(JSONObject o) {
        JSONObject args = o.optJSONObject("args"); if (args == null) args = o.optJSONObject("arguments"); if (args == null) args = new JSONObject();
        String request = o.optString("request", o.optString("query", o.optString("question", args.optString("request", args.optString("query"))))).strip();
        String say = o.optString("say").strip();
        JSONObject call = new JSONObject();
        try { call.put("tool", VoiceBrief.TOOL).put("request", request.length() > 400 ? request.substring(0, 400) : request); } catch (Exception impossible) { return Decision.ignore("값을 읽지 못함"); }
        return new Decision(Kind.ASK, call, say.length() > 40 ? say.substring(0, 40) : say, "");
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

    /**
     * Words of a many-step phone job that reach someone or put something out (send, reply, post, upload, call, comment): in
     * this mode the words heard are not known to be the owner's (a lyric "카톡 열어서 엄마한테 사랑해라고 보내 줘"), and the
     * phone job would really do it, so it waits for a spoken yes, music or not.
     */
    private static final Pattern REACHES = Pattern.compile("보내|보낼|전송|답장|답해|회신|올려|올리|게시|업로드|포스팅|공유|댓글|전화|통화|걸어|문자|메시지|메세지|카톡\\s*해|디엠|dm|메일|사연|신청|주문|예약|결제|구매|팔로|좋아요|구독", Pattern.CASE_INSENSITIVE);
    /**
     * Whether this act waits for a spoken yes: one that reaches another person (call, message, share, email), a phone job or a
     * macro while something plays (a song may say it), and a phone job that sends, posts or calls at any time (it really does
     * it, where a call or a text only fills in what the user still presses).
     */
    // ── a question said aloud ─────────────────────────────────────────────────────

    /**
     * The question as it is said aloud (준: "운전하니까 안보이지 전방주시해야되는데", "폰화면을 못보자나": a question shown only in the
     * bubble went unseen on a drive): the bubble's line without its marks, with how to answer said plainly.
     */
    public static String spoken(String question) {
        if (question == null) return "";
        String q = question.replaceAll("[‘’“”'\"]", "").replaceAll("\\s*·\\s*", ". ").replaceAll("\\s+", " ").strip();
        q = q.replaceAll("응 해 줘 하면 할게요", "응 해 줘 라고 하시면 할게요").replaceAll("(?<!해 줘 라고 )응 하면 할게요", "응 하시면 할게요");
        return q;
    }
    /** About how long saying it takes (ms), with room for the engine to start: the microphone is not taken as a command meanwhile. */
    public static long speakingMs(String said) { return said == null ? 0 : 1500 + 130L * said.replace(" ", "").length(); }
    /**
     * The words heard without the question's own voice in front of them: the recognizer may glue "…하시면 할게요" and the "응"
     * after it into one utterance; only what follows the question's last word stays.
     */
    public static String withoutOwnQuestion(String heard) {
        if (heard == null) return "";
        int at = -1, end = 0;
        for (String last : new String[]{"할게요", "말해 주세요", "말해주세요", "어느 거요", "어느 거예요"}) { int i = heard.lastIndexOf(last); if (i > at) { at = i; end = i + last.length(); } }
        return at < 0 ? heard : heard.substring(end).replaceAll("^[\\s.,!?]+", "").strip();
    }
    /**
     * Whether words heard are only the question's own voice coming back through the microphone (a part of it, four letters or
     * more, spaces and marks aside): "길안내를 끌까요 응 하시면 할 게" is, a lone "응" (the answer) is not.
     */
    public static boolean ownEcho(String heard, String question) {
        if (heard == null || question == null || question.isBlank()) return false;
        String h = heard.replaceAll("[^가-힣A-Za-z0-9]", ""), q = question.replaceAll("[^가-힣A-Za-z0-9]", "");
        return h.length() >= 4 && q.contains(h);
    }
    /** What the bubble and the voice ask when a spoken model name fits several: the names, and that a name alone will do. */
    public static String whichModel(String names) { return names + " · 이름만 말해 주세요"; }

    /**
     * Whether two acts are the same one: the same tool on the same thing (destination, app, query, who and text, key, mode …).
     * A question waits ("집으로 안내할까요?") and the same command comes again: that is the yes (the repeat asked again before).
     */
    public static boolean sameAct(JSONObject a, JSONObject b) {
        if (a == null || b == null || !a.optString("tool").equals(b.optString("tool")) || a.optString("tool").isEmpty()) return false;
        for (String key : new String[]{"destination", "app", "query", "who", "text", "key", "mode", "setting", "request", "element", "command", "direction", "screen", "deck", "tab"})
            if (!VoiceControl.flat(a.optString(key)).equals(VoiceControl.flat(b.optString(key)))) return false;
        return true;
    }
    public static boolean confirmFirst(JSONObject act, boolean playing) {
        if (act == null) return false;
        String tool = act.optString("tool");
        // Gemini 디시전's tap on the screen in front (core/VoiceDecision): "전송", "통화", "결제" on a chat or the dialer (a lyric
        // "…보내" may have picked it) waits for a yes as a call or a phone job does. Any other tap is never asked (dropped).
        // Only a button that is the send, call or pay itself (its whole label is short): a chat room's row with "새로운 메시지 2개" in
        // it, or the box "메시지 입력", is a plain tap (2026-12-08 21:52:05: "‘응사마, 오동혁, 3명, 새로운 메시지…’ 누를까요?").
        // YouTube's own 댓글 button (its comment section, "댓글 1.2천개") only opens the comments: pressed without asking (준,
        // 2026-12-11: "폰조작에서 유튜브 댓글 열때 열까요?라고 물어보는거 없애줘"). Any other app's 댓글 button is asked as before.
        if ("tap".equals(tool)) return reachingButton(act.optString("label"))
            && !(YouTubeComments.youtubeApp(act.optString("app")) && YouTubeComments.openerLabel(act.optString("label")));
        if ("phone_job".equals(tool) && reaches(act.optString("request") + " " + act.optString("app"))) return true;
        return playing && (CONTACT.contains(tool) || "phone_job".equals(tool) || "macro".equals(tool));
    }
    /**
     * With the words heard: also the end of road guidance on words that do not say what ends ("이제 끝내자", "꺼 줘": the rules
     * and Gemini 디시전's choice both read a bare 종료 during a drive as navigate_end, and a lyric or a passenger says the same),
     * and closing the app in front on such words, or with no app named while something plays. The phone's own reading asks
     * for the same words (VoiceWords.local); "내비게이션 종료해 줘" and "유튜브 닫아 줘" say what, and are done.
     */
    public static boolean confirmFirst(JSONObject act, boolean playing, String words) { return confirmFirst(act, playing, words, false); }
    /**
     * ownerSure: the enrolled owner's voice said the words (내 목소리만 듣기). A phone job that sends, posts, calls, pays or
     * deletes nothing is not asked while music plays when the words end as an order ("길찾기 버튼 눌러줘") or were the owner's
     * voice (준: "응 해줘 이거 왜 뜨는거야 쓸데없이?": "네이버 지도에서 ‘길찾기 버튼 눌러줘’ 할까요? ‘응 해 줘’ 하면 할게요" over a
     * song). With nothing playing it was never asked; on music, a lyric's piece rarely ends as an order ("문을 열어 줘 내 마음의
     * 문을", "나를 데려가 줘 저 멀리 바다로") and is asked as before, as is every job that reaches out (보내 줘, 올려 줘 …).
     */
    public static boolean confirmFirst(JSONObject act, boolean playing, String words, boolean ownerSure) {
        if (playing && plainJob(act, words) && (ownerSure || VoiceWords.ordered(words))) return false;
        if (confirmFirst(act, playing)) return true;
        String tool = act == null ? "" : act.optString("tool");
        // In 준's checked voice the end of guidance or of an app is never asked (준: "응 해줘가 안 뜨게 해줘", 2026-12-06 11:34
        // "유튜브 꺼져." in his voice 0.45 → "지금 앱을 닫을까요?"): a lyric or a passenger is not heard in it, and both are undone at once.
        if (ownerSure && ("navigate_end".equals(tool) || "close_app".equals(tool))) return false;
        if ("navigate_end".equals(tool)) return !VoiceWords.namesGuidance(words);
        if ("close_app".equals(tool)) return VoiceWords.bareOff(words) || playing && act.optString("app").isBlank();
        // A key, the screen's direction, full screen and a plain tap are never asked (준: "이거 안 뜨게 해줘, 쓸데없는 경우에 물어봐":
        // "홈 화면으로 갈까요?" over YouTube Music's queue). Each is undone in a second; one picked for noise is dropped quietly (dropped).
        return false;
    }
    /**
     * A phone job that reaches no one and undoes nothing: neither its request, its app nor the words send, post, call, text,
     * pay, order (REACHES) nor delete, withdraw, transfer or reset (UNDOES). What it does is a press, a scroll, a search on the
     * screen in front ("길찾기 버튼 눌러줘"), and the phone's own gates still hold for anything else.
     */
    static boolean plainJob(JSONObject act, String words) {
        if (act == null || !"phone_job".equals(act.optString("tool"))) return false;
        String all = act.optString("request") + " " + act.optString("app") + " " + (words == null ? "" : words);
        return !act.optString("request").isBlank() && !reaches(all) && !UNDOES.matcher(all).find();
    }
    /**
     * Whether words send, post, call, text, pay or order (REACHES). Opening or reading YouTube's comments ("유튜브 댓글 열어 줘",
     * "쇼츠 댓글 보여 줘") reaches no one: its 댓글 is not counted (YouTubeComments.withoutOpening); writing one still is.
     */
    static boolean reaches(String words) { return REACHES.matcher(YouTubeComments.withoutOpening(words)).find(); }
    /** A button whose label is the send, call or pay itself: short, saying it, not a box to type in or to search. */
    public static boolean reachingButton(String label) {
        String f = flat(label);
        return !f.isEmpty() && f.length() <= 8 && REACHES.matcher(f).find() && !f.matches(".*(?:입력|검색|쓰기|작성).*");
    }
    private static final Pattern UNDOES = Pattern.compile("삭제|지워|지우|지운|탈퇴|해지|송금|이체|입금|충전|초기화|포맷|차단|신고|나가기|방\\s*나가|로그아웃|취소");

    /** What is undone in a second, so never asked: a key, the screen's direction, full screen, a tap on what neither sends, calls nor pays. */
    public static boolean harmless(JSONObject act) {
        if (act == null) return false;
        String tool = act.optString("tool");
        if ("tap".equals(tool)) return !confirmFirst(act, false);
        return "phone_key".equals(tool) || "rotation".equals(tool) || "video_fullscreen".equals(tool);
    }
    /**
     * A harmless act a model or 디시전 picked for words that do not ask for it: dropped quietly, neither done nor asked. It was
     * asked before ("홈 화면으로 갈까요?" while YouTube Music played, the radio's "홈으로!", a video's "세로 화면"), a question
     * about nothing 준 said. Words that end as an order are done, as before. With nothing playing, words that name it ("홈 화면",
     * "세로로") are 준's and done; while a song, a video or the radio plays they may be its, so a name alone is dropped (the
     * whole command "홈 화면 가 줘" is the phone's fast path and is done at once). A tap with nothing playing is done as before;
     * while something plays, only when the words name what it presses.
     */
    public static boolean dropped(JSONObject act, boolean playing, String words) { return dropped(act, playing, words, false); }
    /**
     * owner: the voice was checked to be 준's (내 목소리만 듣기). A key, the direction or full screen named in 준's own voice is
     * his even while a song plays (a lyric is not sung in his enrolled voice); unnamed it is still dropped. A sentence that is
     * an order naming the act counts, with more heard after it (VoiceWords.orderedFor: "홈 홈으로 가 줘. 홈 화면").
     */
    public static boolean dropped(JSONObject act, boolean playing, String words, boolean owner) {
        if (!harmless(act) || VoiceWords.ordered(words) || VoiceWords.orderedFor(act, words)) return false;
        if ("tap".equals(act.optString("tool"))) return playing && !VoiceWords.namesAct(act, words);
        return playing && !owner || !VoiceWords.namesAct(act, words);
    }
    /** The bubble's question for an act that waits for a yes ("엄마에게 전화 걸까요? ‘응’ 하면 할게요"). */
    public static String confirmQuestion(JSONObject act) { return confirmQuestion(act, false); }
    /**
     * playing: something plays now. Then a lone "응" is not taken (VoiceWords.loneYes: the recognizers write "네." and "예~" on
     * music by themselves), and the question says the yes that is: ‘응 해 줘’.
     */
    public static String confirmQuestion(JSONObject act, boolean playing) {
        String who = act.optString("who").strip(), app = act.optString("app").strip();
        String what = switch (act.optString("tool")) {
            case "call" -> (who.isEmpty() ? "" : who + "에게 ") + "전화 걸까요?";
            case "message" -> (who.isEmpty() ? "" : who + "에게 ") + "문자 쓸까요?";
            case "email" -> "메일 쓸까요?";
            case "phone_job" -> (app.isEmpty() ? "" : app + "에서 ") + "‘" + cut(act.optString("request").strip(), 22) + "’ 할까요?";
            case "tap" -> "‘" + cut(act.optString("label").strip(), 22) + "’ 누를까요?";
            case "macro" -> "매크로" + (act.optString("name").isBlank() ? "" : " ‘" + cut(act.optString("name").strip(), 14) + "’") + " 할까요?";
            case "navigate" -> { String to = cut(act.optString("destination").strip(), 14); yield (to.isEmpty() ? "길" : to + ro(to)) + " 안내할까요?"; }
            case "navigate_end" -> "길안내를 끌까요?";
            case "close_app" -> (app.isEmpty() ? "지금 앱을" : "‘" + cut(app, 14) + "’") + " 닫을까요?";
            case "phone_key" -> switch (act.optString("key")) { case "back" -> "뒤로 갈까요?"; case "recents" -> "최근 앱을 열까요?"; case "notifications" -> "알림창을 내릴까요?"; case "screenshot" -> "화면을 캡처할까요?"; default -> "홈 화면으로 갈까요?"; };
            case "rotation" -> switch (act.optString("mode")) { case "landscape" -> "화면을 가로로 돌릴까요?"; case "portrait" -> "화면을 세로로 돌릴까요?"; default -> "자동 회전을 켤까요?"; };
            case "video_fullscreen" -> act.optBoolean("on", true) ? "영상을 전체 화면으로 할까요?" : "전체 화면에서 나올까요?";
            default -> (app.isEmpty() ? "" : app + ro(app) + " ") + "보낼까요?";
        };
        return what + (playing ? " ‘응 해 줘’ 하면 할게요" : " ‘응’ 하면 할게요");
    }
    private static String cut(String s, int most) { return s.length() <= most ? s : s.substring(0, most).strip() + "…"; }

    /**
     * Acts whose result is not done by the phone itself when they return: a call dialed or a text written for the user to press,
     * a share sheet, an email, a phone job just started, a macro. The bubble never says the model's planned line for them ("문자
     * 보냈어요" while it sits unsent): BuddyActs' own line, else these words.
     */
    static final Map<String, String> UNFINISHED = Map.of(
        "call", "번호 눌러 놨어요 · 통화만 눌러 주세요", "message", "문자 써 놨어요 · 보내기만 눌러 주세요",
        "email", "메일 써 놨어요 · 보내기만 눌러 주세요", "share", "보낼 곳을 골라 주세요",
        "phone_job", "시작했어요 · 끝나면 알려 드려요", "macro", "매크로 시작했어요");
    /**
     * The bubble's line after an act: what the phone's runner said (BuddyActs' outcome, its 반말 made 해요체) when it said
     * something, or missed, or asks; for an act the phone finishes itself (open_app, media, volume …) the model's line of what
     * was done; for one it does not finish, fixed words of where it stands; else the tool's own words (fallback).
     */
    public static String line(String tool, String modelSay, String actsLine, boolean missed, boolean asks, String fallback) {
        String acts = actsLine == null ? "" : actsLine.strip();
        if (missed || asks || !acts.isEmpty()) return polite(acts.isEmpty() ? "잘 안 됐어요." : acts);
        String fixed = UNFINISHED.get(tool == null ? "" : tool);
        if (fixed != null) return fixed;
        String said = modelSay == null ? "" : modelSay.strip();
        if (!said.isEmpty()) return said;
        String own = polite(fallback);
        return own.isBlank() ? "했어요" : own;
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

    /**
     * Gemini Transcribe Live 1 (streaming, the default), Groq Whisper (free, per utterance: Groq has no streaming), ElevenLabs
     * Scribe (the user's key: core/Scribe; 준: "일레븐랩스 스크라이브를 추가하자"), GPT Transcribe (the OpenAI API key:
     * core/OpenAiVoice; 준: "이런걸 해당기능에서 선택할 수는 없어?", "Api"), the phone's own recognizer. 음성조작 hears Scribe and
     * GPT as they are said too (core/LiveTranscribe: Scribe v3 Live, GPT Live Transcribe; 준: "저기 선택메뉴들 모두 라이브로
     * 바꿔줘"), per utterance only when that stream cannot be used. In this order the next one
     * that can run hears when the chosen one cannot (stt). The settings row lists them in this order too.
     */
    public static final String STT_GEMINI = "gemini", STT_WHISPER = "whisper", STT_SCRIBE = "scribe", STT_GPT = "gpt", STT_PHONE = "phone";
    public static final List<String> STTS = List.of(STT_GEMINI, STT_WHISPER, STT_SCRIBE, STT_GPT, STT_PHONE);
    public static String sttLabel(String id) {
        return switch (id == null ? "" : id) { case STT_WHISPER -> "Groq Whisper Large v3"; case STT_SCRIBE -> "ElevenLabs Scribe v3"; case STT_GPT -> "GPT Transcribe"; case STT_PHONE -> "휴대폰 인식기"; default -> GeminiProtocol.transcribeLabel(); };
    }
    /**
     * Each recognizer by the exact name of the model 음성조작 hears with (준: "각각의 정확한 모델명을 입력해야지 제미니처럼 실시간
     * 모델이 따로 다 있자나"): Scribe and GPT stream there, so their realtime models (ElevenLabs Scribe v3 Live,
     * scribe_v3_live; GPT Live Transcribe, gpt-live-transcribe); sttLabel names the per-utterance ones (Scribe v3,
     * GPT Transcribe) that 퍼레's ear and 받아쓰기 모드 use.
     */
    public static String liveLabel(String id) {
        return switch (id == null ? "" : id) { case STT_SCRIBE -> "ElevenLabs Scribe v3 Live"; case STT_GPT -> "GPT Live Transcribe"; default -> sttLabel(id); };
    }
    /** liveLabel with how it hears where its name does not say it: "Groq Whisper Large v3 · 말 끝나고", "휴대폰 인식기 · 실시간". */
    public static String liveName(String id) {
        return switch (id == null ? "" : id) { case STT_WHISPER -> sttLabel(id) + " · 말 끝나고"; case STT_PHONE -> sttLabel(id) + " · 실시간"; default -> liveLabel(id); };
    }
    /**
     * How 음성조작 hears with it: as it is said (실시간: Gemini, Scribe and GPT stream, the phone's recognizer writes as it goes),
     * or after the utterance ends (말 끝나고: Groq Whisper, which has no streaming; and Scribe or GPT when their stream could
     * not be used that run).
     */
    public static String sttWay(String id) { return STT_WHISPER.equals(id) ? "말 끝나고" : "실시간"; }
    public static String sttShort(String id) {
        return switch (id == null ? "" : id) { case STT_WHISPER -> "Whisper"; case STT_SCRIBE -> "Scribe"; case STT_GPT -> "GPT"; case STT_PHONE -> "휴대폰"; default -> "Gemini"; };
    }
    /**
     * 음성조작 hears with Gemini Transcribe Live 1, and the others are its backups (준: "기본을 제미나이로 하고 나머지는 백업요원으로
     * 하자"): when Gemini cannot (no key, its connection keeps failing, the key or quota refused) the first backup that can run
     * hears, as it is said too (Scribe v3 Live, GPT Live Transcribe), then Groq Whisper (free, after the utterance), then the
     * phone's recognizer. 준 may put one backup first (설정 → 음성조작 모드 → 받아쓰기 백업, API 맵); a backup on a paid key
     * hears only when its key is in (put in for this by 준).
     */
    public static final List<String> BACKUPS = List.of(STT_SCRIBE, STT_GPT, STT_WHISPER, STT_PHONE);
    /** The order 음성조작 hears in: primary (Gemini unless set: tests, older versions), then the backups, first one first. */
    public static List<String> order(String primary, String firstBackup) {
        List<String> out = new java.util.ArrayList<>();
        out.add(STTS.contains(primary) ? primary : STT_GEMINI);
        if (!out.contains(STT_GEMINI)) out.add(STT_GEMINI);
        if (BACKUPS.contains(firstBackup) && !out.contains(firstBackup)) out.add(firstBackup);
        for (String b : BACKUPS) if (!out.contains(b)) out.add(b);
        return out;
    }
    /** The backups in their order (order without the primary): what the settings row and the API map say. */
    public static List<String> backups(String firstBackup) {
        List<String> out = new java.util.ArrayList<>(order(STT_GEMINI, firstBackup)); out.remove(STT_GEMINI); return out;
    }
    /** The first in order that can run and has not failed this run; "" none. */
    public static String next(List<String> order, Predicate<String> usable, java.util.Set<String> down) {
        for (String id : order) if (!down.contains(id) && usable.test(id)) return id;
        return "";
    }
    /**
     * A backup that writes one utterance after it was said (Scribe, GPT Transcribe, Whisper per utterance), for an utterance
     * the hearing one lost (its connection dropped before any word of it); "" none.
     */
    public static String batchBackup(List<String> order, Predicate<String> usable, java.util.Set<String> down, String not) {
        for (String id : order)
            if ((STT_SCRIBE.equals(id) || STT_GPT.equals(id) || STT_WHISPER.equals(id)) && !id.equals(not) && !down.contains(id) && usable.test(id)) return id;
        return "";
    }
    /** "Scribe → GPT → Whisper → 휴대폰". */
    public static String backupLine(List<String> backups) {
        StringBuilder b = new StringBuilder();
        for (String id : backups) { if (b.length() > 0) b.append(" → "); b.append(sttShort(id)); }
        return b.toString();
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
        String why = switch (first) { case STT_WHISPER -> "Groq 연결이 없어"; case STT_SCRIBE -> "ElevenLabs 키가 없어"; case STT_GPT -> "OpenAI API 키가 없어"; case STT_PHONE -> "휴대폰 인식기를 못 써"; default -> "Gemini 키가 없어"; };
        return used.isEmpty() ? why + "서 들을 방법이 없어요" : why + "서 " + sttShort(used) + "로 들어요";
    }

    /**
     * Gemini Live's connection for this mode, decided without the phone. Audio heard while it opens is held for the utterance
     * now heard only (its last HELD_FRAMES), and dropped when the connection ends without opening: never sent later, so a
     * command said in a tunnel is not done minutes after (it may already have been taken back). A connection that fails before
     * it opens backs off (2, 4, 8 … s, at most a minute; the next voice after that tries again, never a loop); after GIVE_UP in a
     * row, or one that will not work again (the key refused, its quota), the mode hears another way (Whisper, the phone's
     * recognizer) and says why once. A connection whose time ran out (goAway) opens again at the next voice at once.
     */
    public static final class LiveLink {
        /** 8 s of 100 ms frames. */
        public static final int HELD_FRAMES = 80;
        public static final int GIVE_UP = 3;
        private final java.util.ArrayDeque<byte[]> held = new java.util.ArrayDeque<>();
        private int failures;
        private long notBefore;
        private boolean gaveUp;
        /** Whether a connection may be opened now: not while backing off, never after giving up. */
        public boolean mayConnect(long now) { return !gaveUp && now >= notBefore; }
        /** A frame while the connection opens (the current utterance's last HELD_FRAMES only). */
        public void hold(byte[] frame) { held.addLast(frame); while (held.size() > HELD_FRAMES) held.removeFirst(); }
        /** The held frames, sent now that it opened (and no longer held). */
        public List<byte[]> take() { List<byte[]> out = new ArrayList<>(held); held.clear(); return out; }
        public int held() { return held.size(); }
        public void forget() { held.clear(); }
        /** It opened: the tries start over. */
        public void opened() { failures = 0; notBefore = 0; }
        /**
         * It ended: what was held is dropped. failed: with an error (not its time up); established: it had opened; retryable:
         * the error may pass. True once, when this ends the tries (another recognizer now).
         */
        public boolean ended(long now, boolean failed, boolean established, boolean retryable) {
            held.clear();
            if (!failed || established && retryable) return false;
            failures++;
            if (!retryable || failures >= GIVE_UP) { boolean first = !gaveUp; gaveUp = true; return first; }
            notBefore = now + Math.min(60_000L, 2_000L << Math.min(5, failures - 1));
            return false;
        }
        public boolean gaveUp() { return gaveUp; }
        public int failures() { return failures; }
    }
    /** Said once when Gemini cannot be reached and another recognizer hears instead ("" none). */
    public static String liveDown(String reason, String next) {
        String why = reason == null || reason.isBlank() ? "" : " (" + cut(reason.strip(), 24) + ")";
        return next.isEmpty() ? "Gemini 받아쓰기에 연결이 안 돼요" + why + " · 음성조작을 껐어요" : "Gemini 받아쓰기에 연결이 안 돼요" + why + " · " + sttShort(next) + "로 들어요";
    }

    // ── what the recognizers lean toward, and Whisper beside Gemini ─────────────────
    /**
     * The words 음성조작's recognizers lean toward (Whisper's prompt, the phone recognizer's biasing strings): the app in front
     * by its name, a chart app's candle words (Gemini Transcribe Live takes no hints: "일봉으로 바꿔줘" came as "일본어로 바꿔줘."
     * in front of TradingView, 2026-12-06), and the saved places. Never whole commands: a short clip Whisper writes back from its
     * prompt is dropped as an echo (core/VoiceHints.echo), so "다음 곡" in the prompt would drop the real "다음 곡".
     */
    public static List<String> hints(String frontLabel, boolean chart, List<String> places) {
        List<String> out = new ArrayList<>();
        String front = frontLabel == null ? "" : frontLabel.strip();
        if (!front.isEmpty() && front.length() <= 24) out.add(front);
        if (chart) for (String w : CHART_HINTS) if (!out.contains(w)) out.add(w);
        for (String place : places == null ? List.<String>of() : places) {
            String w = place == null ? "" : place.strip();
            if (!w.isEmpty() && w.length() <= 16 && !out.contains(w) && out.size() < HINTS) out.add(w);
        }
        return out.size() > HINTS ? new ArrayList<>(out.subList(0, HINTS)) : out;
    }
    public static final List<String> CHART_HINTS = List.of("일봉", "주봉", "월봉", "1분봉", "5분봉", "15분봉", "1시간봉", "4시간봉", "캔들", "차트");
    public static final int HINTS = 20;
    /** Whisper's prompt from the hints: the words in a row, VoiceHints.PROMPT characters at most; never empty (Whisper's prompt). */
    public static String whisperPrompt(List<String> hints) {
        StringBuilder p = new StringBuilder();
        for (String h : hints == null ? List.<String>of() : hints) {
            String more = (p.length() == 0 ? "" : ", ") + h;
            if (p.codePointCount(0, p.length()) + more.codePointCount(0, more.length()) > VoiceHints.PROMPT) break;
            p.append(more);
        }
        return p.length() == 0 ? "휴대폰 음성 명령" : p.toString();
    }

    /**
     * 받아쓰기 비교: while Gemini hears, the same utterance also goes to Groq Whisper (free, with the hints) and both texts are
     * written side by side in the phone's log, never acted on; it is how to tell whether Gemini stays the default. One at a
     * time, COMPARE_GAP_MS apart, COMPARE_PER_DAY a day, clips of COMPARE_MOST_MS at most (Groq's free Whisper: 20 a minute,
     * 2,000 a day).
     */
    public static final long COMPARE_GAP_MS = 3_000, COMPARE_MOST_MS = 12_000;
    public static final int COMPARE_PER_DAY = 300;
    public static final class Compare {
        private long last = Long.MIN_VALUE / 2; private String day = ""; private int count; private boolean busy;
        /** Whether this utterance is compared (and if so, one is now taken): today's date, now in ms, the clip's length. */
        public synchronized boolean take(String today, long now, long clipMs) {
            if (busy || clipMs <= 0 || clipMs > COMPARE_MOST_MS || now - last < COMPARE_GAP_MS) return false;
            if (!today.equals(day)) { day = today; count = 0; }
            if (count >= COMPARE_PER_DAY) return false;
            count++; last = now; busy = true;
            return true;
        }
        /** The comparison taken has ended (its answer, or none). */
        public synchronized void done() { busy = false; }
        public synchronized int today() { return count; }
    }
    /** The log line: both texts (none: "(없음)"), whether they say the same (spacing and marks aside), Whisper's time. */
    public static String compareLine(String gemini, String whisper, long ms) {
        String g = gemini == null ? "" : gemini.strip(), w = whisper == null ? "" : whisper.strip();
        String same = g.isEmpty() && w.isEmpty() ? "둘 다 없음" : bare(g).equals(bare(w)) ? "같음" : "다름";
        return "음성조작 · 받아쓰기 비교 · Gemini ‘" + (g.isEmpty() ? "(없음)" : cut(g, 40)) + "’ · Whisper ‘" + (w.isEmpty() ? "(없음)" : cut(w, 40)) + "’ · " + same
            + (ms > 0 ? " · " + String.format(Locale.ROOT, "%.1f초", ms / 1000.0) : "");
    }
    private static String bare(String words) { return words.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", ""); }

    // ── what the bubble says of the mode itself ─────────────────────────────────────
    public static final String NO_AI = "쓸 AI가 없어요 · 설정 → 음성조작 모드에서 골라 주세요";
    public static final String WHISPER_DOWN = "Groq Whisper를 못 써요 · 한도나 연결을 확인해 주세요";
    /** Scribe refused for good this run (core/Scribe.Refusal.lasting): its line, then the recognizer that hears instead. */
    public static String scribeDown(String why, String next) { return sttDown(STT_SCRIBE, why, next); }
    /** A per-utterance recognizer (Scribe, GPT Transcribe) refused for good this run: its line, then the one that hears instead. */
    public static String sttDown(String id, String why, String next) {
        String line = why == null || why.isBlank() ? sttLabel(id) + "를 못 써요" : why.strip();
        return next == null || next.isEmpty() ? line + " · 음성조작을 껐어요" : line + " · " + sttShort(next) + "로 들어요";
    }
    public static final String MIC_BUSY = "마이크를 켜지 못했어요 · 다른 앱이 쓰는지 확인해 주세요";
    /** 내 목소리만 듣기 is on but cannot check (core/OwnerVoice): every voice is heard as before, said once a run. */
    public static final String OWNER_UNENROLLED = "내 목소리를 아직 등록하지 않아 모든 목소리를 들어요 · 설정 → 음성조작 모드",
        OWNER_NO_MODEL = "목소리 모델이 없어 모든 목소리를 들어요 · 설정 → 음성조작 모드에서 받아 주세요",
        OWNER_BROKEN = "이 폰에서 목소리 모델을 열지 못해 모든 목소리를 들어요",
        OWNER_PHONE_STT = "휴대폰 인식기는 소리를 주지 않아 모든 목소리를 들어요 · 받아쓰기를 Gemini·Whisper·Scribe·GPT로 바꾸면 가려요";

    // ── the mode's AI ─────────────────────────────────────────────────────────────────

    /** One of the app's AI connections: connected, and whether a request costs nothing (a subscription or a free tier). */
    public record Connection(String engine, boolean ready, boolean costsNothing) {}
    /**
     * The order a free AI is taken in: NVIDIA's free tier first (준: "음성조작시 자동 ai모델은 Groq보다 Nim을 쓰는게 나을듯 그록은
     * 분당 제한이 빠듯해서": Groq's GPT OSS 20B takes 8,000 tokens a minute, two commands), then Groq's, the GPT, Grok and Claude
     * subscriptions, Antigravity's subscription (a command line: slower). Gemini is never taken by itself here (its key is paid),
     * nor any paid key (준: "저절로 넘겨받는 작업은 무료나 구독우선으로").
     */
    public static final List<String> PREFERRED = List.of(WorkBook.NIM, WorkBook.GROQ, WorkBook.CHATGPT, WorkBook.GROK, WorkBook.CLAUDE, WorkBook.ANTIGRAVITY);
    /** The free AI: the first of PREFERRED that is connected and costs nothing; "" none (the user picks one). */
    public static String defaultEngine(List<Connection> connections) {
        for (String engine : PREFERRED)
            for (Connection c : connections) if (c.engine().equals(engine) && c.ready() && c.costsNothing()) return engine;
        return "";
    }
    /**
     * The mode's own AI when it is first made (준: "디시전이 기본 nim이 사고"): Gemini 디시전 when a Gemini key is connected
     * (its unsure words go to DECISION_BACKUP, NVIDIA first), else the free AI. {engine, model} ("" model: the engine's own).
     */
    public static String[] defaultChoice(List<Connection> connections) {
        for (Connection c : connections) if (WorkBook.GEMINI.equals(c.engine()) && c.ready()) return new String[]{WorkBook.GEMINI, DecisionPhone.MODEL};
        return new String[]{defaultEngine(connections), ""};
    }
    /**
     * A choice made before by itself, moved once to the new default: Groq was the first default (its minute ran out); any other
     * engine is the user's own pick and stays. null: it stays.
     */
    public static String[] moved(String stored, List<Connection> connections) {
        if (!WorkBook.GROQ.equals(stored)) return null;
        String[] now = defaultChoice(connections);
        return now[0].isEmpty() || now[0].equals(WorkBook.GROQ) ? null : now;
    }
    /**
     * Who takes the words when Gemini 디시전 was not sure of its choice (준: "음성조작에서 제미니 디시전 백업이 groq으로 되어있는데
     * nim으로 바꿔줘": the unsure words went to Groq's GPT OSS 20B, which ran out of its minute's tokens): the free order, NVIDIA
     * first. Free or subscription only, as PREFERRED.
     */
    public static final List<String> DECISION_BACKUP = PREFERRED;
    /** The AI an unsure Gemini 디시전 hands the words to: the first of DECISION_BACKUP connected and costing nothing; "" none. */
    public static String decisionBackup(List<Connection> connections) {
        for (String engine : DECISION_BACKUP)
            for (Connection c : connections) if (c.engine().equals(engine) && c.ready() && c.costsNothing()) return engine;
        return "";
    }
    /**
     * What the bubble says after a model was named: the matcher's line when the choice was kept and that model answers now;
     * otherwise what did happen, never "바꿨어요". said: the matcher's line; chosen: the model named; answering: who answers the
     * next words ("" none); kept: the choice read back is the one named.
     */
    public static String changedLine(String said, String chosen, String answering, boolean kept) {
        if (!kept) return "모델을 바꾸지 못했어요 · 지금은 " + (answering.isEmpty() ? "쓸 AI가 없어요" : answering + VoiceControl.ro(answering) + " 판단해요");
        if (answering.equals(chosen)) return said;
        return chosen + VoiceControl.ro(chosen) + " 골랐지만 연결이 안 돼서 " + (answering.isEmpty() ? "쓸 AI가 없어요" : "지금은 " + answering + VoiceControl.ro(answering) + " 판단해요");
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

    /** "은" or "는" after the word, read as it is said ("gpt 7은", "opus는"). */
    public static String eunNeun(String word) { return "으로".equals(ro(word)) || endsInConsonant(word) ? "은" : "는"; }
    private static boolean endsInConsonant(String word) {
        String w = word == null ? "" : word.strip();
        if (w.isEmpty()) return false;
        char c = w.charAt(w.length() - 1);
        if (c >= '가' && c <= '힣') return (c - '가') % 28 != 0;
        if (Character.isDigit(c)) return "013678".indexOf(c) >= 0;
        return "lmnbkpt".indexOf(Character.toLowerCase(c)) >= 0;
    }

    /** The recent utterances kept for the next turns: the last few, oldest first. */
    public static List<Heard> keep(List<Heard> recent, Heard now, int most) {
        List<Heard> out = new ArrayList<>(recent == null ? List.of() : recent); out.add(now);
        while (out.size() > most) out.remove(0);
        return out;
    }
}
