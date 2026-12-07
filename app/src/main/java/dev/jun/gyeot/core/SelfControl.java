package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Self-control registry for 들퍼레's own screens, LP/cassette deck actions, and short spoken fragments.
 * One table drives both the fast path (VoiceWords.local) and Decision choices (VoiceDecision.options),
 * so every internal screen (메타 레이더, 휴대폰 보안, 나의학교, 연구실, 작업창, AI 브라우저, 화면 꾸미기 …)
 * can be opened reliably by voice without being misclassified as an external app or ignored.
 * Plain Java (tools/VoiceControlRegression).
 */
public final class SelfControl {
    private SelfControl() {}

    /** One internal screen or menu inside 들퍼레. */
    public record Destination(String id, String label, String hint, boolean ownOnly, boolean uniqueAlone, List<String> aliases) {}

    public static final List<Destination> DESTINATIONS = List.of(
        new Destination("radar", "메타 레이더", "US themes and rotation (메타 레이더, 메타레이더, 바로가기 메타레이더)", false, true,
            List.of("메타레이더", "메타레이다", "metaradar", "레이더")),
        new Destination("security", "휴대폰 보안", "Phone security menu (휴대폰 보안, 폰 보안, 보안 메뉴, 보안 설정)", false, true,
            List.of("휴대폰보안", "폰보안", "보안메뉴", "보안설정", "보안화면")),
        new Destination("board", "나의학교", "School and teachers (나의학교, 내 학교, 한누리 선생님)", false, true,
            List.of("나의학교", "내학교", "한누리선생님", "한누리")),
        new Destination("lab", "연구실", "Lab screen (연구실, 실험실, AI 연구실)", false, true,
            List.of("연구실", "실험실", "ai연구실", "에이아이연구실")),
        new Destination("work", "작업창", "Work rooms list (작업창, 작업 목록, 작업 화면)", false, true,
            List.of("작업창", "작업목록", "작업화면")),
        new Destination("chat", "메인 대화", "Main chat screen (메인 대화, 메인 채팅, 들퍼레 대화)", false, false,
            List.of("메인대화", "메인채팅", "대화화면")),
        new Destination("voice", "음성 비서", "Voice assistant home inside this app (음성 비서, 비서 화면, 들퍼레 메인, 들퍼레 홈)", false, false,
            List.of("음성비서", "비서화면", "앱처음화면", "처음화면")),
        new Destination("browser", "AI 브라우저", "In-app AI browser (AI 브라우저, 에이아이 브라우저, 들퍼레 브라우저, 인앱 브라우저)", false, true,
            List.of("ai브라우저", "에이아이브라우저", "인앱브라우저", "앱브라우저", "들퍼레브라우저", "웹브라우저")),
        new Destination("pages", "페이지", "Saved pages and archive (마이아카이브, 들퍼레 페이지, 페이지 목록)", false, false,
            List.of("마이아카이브", "페이지목록", "페이지화면", "페이지메뉴")),
        new Destination("mytube", "마이튜브", "MyTube feeds (마이튜브, MyTube)", false, true,
            List.of("마이튜브", "mytube")),
        new Destination("phone", "내 휴대폰", "Files and storage explorer (내 휴대폰, 파일 탐색기)", false, true,
            List.of("내휴대폰", "파일탐색기", "내컴퓨터")),
        new Destination("gallery", "갤러리", "This app's own gallery (들퍼레 갤러리, 앱 갤러리, 내 사진)", true, false,
            List.of("갤러리", "내사진", "사진")),
        new Destination("settings", "설정", "This app's settings (들퍼레 설정, 앱 설정, 환경설정)", true, false,
            List.of("설정", "환경설정", "설정메뉴", "설정화면")),
        new Destination("decor", "화면 꾸미기", "Home screen decor settings (화면 꾸미기, 홈 꾸미기, 꾸미기)", false, true,
            List.of("화면꾸미기", "홈꾸미기", "꾸미기", "배경꾸미기")),
        new Destination("navigation", "길안내 설정", "Navigation and saved places settings (길안내 설정, 자주 가는 곳)", false, true,
            List.of("길안내설정", "내비설정", "네비설정", "자주가는곳")),
        new Destination("notices", "알림 설정", "Notifications and notice log (알림 설정, 알림 기록, 알림함)", false, false,
            List.of("알림설정", "알림기록", "알림함", "알림메뉴")),
        new Destination("schedules", "예약 작업", "Scheduled jobs and triggers (예약 작업, 조건 알림)", false, true,
            List.of("예약작업", "조건알림", "스케줄목록")),
        new Destination("search", "전체 검색", "App-wide search (전체 검색, 들퍼레 검색)", false, false,
            List.of("전체검색", "앱검색")),
        new Destination("project", "프로젝트", "Saved projects list (들퍼레 프로젝트, 내 프로젝트, 프로젝트 목록)", false, false,
            List.of("내프로젝트", "프로젝트목록", "프로젝트화면", "프로젝트"))
    );

    private static final Map<String, Destination> BY_ID = new LinkedHashMap<>();
    static {
        for (Destination d : DESTINATIONS) BY_ID.put(d.id(), d);
    }

    public static Destination byId(String id) {
        return id == null ? null : BY_ID.get(id.strip().toLowerCase(Locale.ROOT));
    }

    public static String label(String id) {
        Destination d = byId(id);
        return d == null ? "" : d.label();
    }

    /** Own-app prefix with common STT spellings (들퍼레, 들판에, 블펄의, 델퍼레, 이 앱). */
    private static final Pattern OWN_PREFIX = Pattern.compile(
        "^(?:(?:들|델|덜|딜|블)(?:퍼|프|파|펴|판|펄)(?:레|래|러|의|에|앱)?(?:앱|어플)?(?:에서|의|에)?|이앱(?:에서|의|에)?|앱(?:에서|의))");
    /** Shortcut prefix/suffix with common STT misrecognitions ("바로가기로", "바로 각이"). */
    private static final Pattern SHORTCUT_LEAD = Pattern.compile("^(?:홈화면(?:의|에있는)?|홈(?:의)?)?(?:바로가기|바로각이|바로각)(?:로|으로|에서|에|의)?");
    private static final Pattern SHORTCUT_TAIL = Pattern.compile("(?:바로가기|바로각이|바로각|메뉴|화면|페이지|창|탭)$");
    /** Opening verbs (including colloquial endings 죠/자/요/서, e.g. "메타레이더 들어가죠", "AI 브라우저 들어가서"). */
    private static final Pattern OPEN_VERB = Pattern.compile(
        "^(?:저기|좀|다시|그럼|아니)?(.{1,34}?)(?:으로|로|에|을|를|좀)*"
            + "(?:열어봐|열어|들어가봐|들어가|넘어가|이동해|이동하|실행해|실행|보여|띄워|틀어|켜|가)(?:줘요|줘|주세요|줄래요|줄래|봐요|봐|라|죠|자|요|서|갑시다|합시다)?$");
    /** Clauses that indicate a multi-step request rather than a simple screen open. */
    private static final Pattern MULTI_CLAUSE = Pattern.compile("하고|해서|그리고|다음에|말고|에서|한테|에게|이용해|분석");
    /** Fillers said before the order ("저기 …", "음, …", "자 …"), only as words of their own: 음악·음성·자주 stay whole. */
    private static final Pattern LEAD_FILLER = Pattern.compile("^(?:(?:저기|좀|다시|그럼|자|어|음)(?:\\s+|\\s*[,.!?~…]+\\s*))+");

    private static String flat(String words) {
        return VoiceControl.flat(words);
    }
    /** The words flat, the fillers said before them taken off first (before the spaces go: "음악" is no 음 + 악). */
    private static String flatLead(String words) {
        return flat(LEAD_FILLER.matcher(words.strip()).replaceFirst(""));
    }

    /**
     * Resolves an internal 들퍼레 screen spoken with an opening verb (or uniquely by name when quiet).
     * Never steals multi-clause requests ("AI 브라우저에서 트레이딩뷰 탭 들어가줘", "카톡 열어서 …")
     * or bare ambiguous names like "갤러리" / "설정" without 들퍼레 prefix.
     */
    public static Destination openSaid(String words, boolean playing) {
        if (words == null || words.isBlank()) return null;
        String raw = words.strip().replaceAll("[.!?。！？~]+$", "").strip();
        if (raw.isEmpty() || raw.length() > 42) return null;
        String f = flat(raw);
        if (f.isEmpty() || f.length() > 36) return null;
        String t = flatLead(raw);
        boolean ownMentioned = false;
        for (int i = 0; i < 3; i++) {
            String before = t;
            Matcher own = OWN_PREFIX.matcher(t);
            if (own.find()) { ownMentioned = true; t = own.replaceFirst(""); }
            t = SHORTCUT_LEAD.matcher(t).replaceFirst("");
            if (t.equals(before)) break;
        }
        if (t.isEmpty()) return null;
        if (MULTI_CLAUSE.matcher(t).find()) return null;

        Matcher v = OPEN_VERB.matcher(t);
        boolean hasVerb = v.matches();
        String target = hasVerb ? v.group(1) : t;
        if (target.isEmpty()) return null;
        // The name as said, before its 창·메뉴·화면 word is taken off: "작업창" is the work list's own name, not 작업 + 창.
        String whole = target;
        for (int i = 0; i < 2; i++) {
            String next = SHORTCUT_TAIL.matcher(target).replaceFirst("");
            if (next.equals(target) || next.isEmpty()) break;
            target = next;
        }
        Matcher ownInside = OWN_PREFIX.matcher(target);
        if (ownInside.find()) { ownMentioned = true; target = ownInside.replaceFirst(""); }
        whole = OWN_PREFIX.matcher(whole).replaceFirst("");
        if (target.isEmpty()) return null;

        if (ownMentioned && ("홈".equals(target) || "메인".equals(target))) return BY_ID.get("voice");
        if (ownMentioned && "페이지".equals(target)) return BY_ID.get("pages");
        if (ownMentioned && "작업".equals(target)) return BY_ID.get("work");
        if (ownMentioned && "브라우저".equals(target)) return BY_ID.get("browser");
        if (ownMentioned && "대화".equals(target)) return BY_ID.get("chat");
        if (ownMentioned && "보안".equals(target)) return BY_ID.get("security");

        for (String name : new String[]{whole, target}) {
            for (Destination d : DESTINATIONS) {
                if (d.ownOnly() && !ownMentioned && !matchesExactOwnAlias(f, d)) continue;
                if (!hasVerb && (playing || !d.uniqueAlone())) continue;
                if (d.aliases().contains(name)) return d;
            }
        }
        return null;
    }

    private static boolean matchesExactOwnAlias(String flatFull, Destination d) {
        if ("gallery".equals(d.id())) return flatFull.contains("내사진") || flatFull.contains("앱갤러리") || flatFull.contains("들퍼레갤러리");
        if ("settings".equals(d.id())) return flatFull.contains("앱설정") || flatFull.contains("들퍼레설정") || flatFull.contains("환경설정");
        return false;
    }

    // ── LP / Cassette deck control ───────────────────────────────────────────────

    private static final Pattern TAPE_WORDS = Pattern.compile("(?:카세트|카셋트|하세트|까세트|테이프|테잎)(?:모드|데크|플레이어|화면|탭)?");
    private static final Pattern LP_DECK_WORDS = Pattern.compile("(?:턴테이블|lp|엘피|바이닐|레코드)(?:모드|데크|플레이어|화면|탭)?");
    /** An order's ending after the verb, in one or two pieces ("바꿔줘", "전환해줘", "갈까"). */
    private static final String DECK_END = "(?:해줘요|해주세요|해줄래|해줘|해요|하자|해|줘요|주세요|줄래|줘|봐|죠|자|요|까)?";
    private static final Pattern DECK_VERB = Pattern.compile(
        "(?:으로|로|에)?(?:좀)?(?:전환|바꿔|바꾸|변경|돌려|돌아가|가|넘어가|켜|갈까|바꿀까|전환할까)" + DECK_END + "$");
    /** A bare 턴테이블 is also the LP page's name ("턴테이블 보여 줘", "턴테이블로 가 줘"): the deck only with a verb of changing. */
    private static final Pattern DECK_SWITCH = Pattern.compile("(?:으로|로)(?:좀)?(?:전환|바꿔|바꾸|변경)" + DECK_END + "$");
    /** Where it is said ("엘피플레이어 페이지에서", "LP 플레이어에서"): the page's name, any of its words, and its particle. */
    private static final Pattern LP_CONTEXT = Pattern.compile(
        "^(?:(?:들|델|덜|딜)(?:퍼|프|파|펴|판|펄)(?:레|래|러|에|의)?)?(?:lp|엘피|하이파이|턴테이블)(?:플레이어|재생기|페이지|화면)*(?:에서|에|의)?");

    /**
     * Switches between the cassette deck ("tape") and turntable ("lp") on 들퍼레's LP page.
     * Matches "엘피플레이어 페이지에서 카세트모드로 전환해줘", "카세트 모드로 바꿔줘",
     * "하세트 모드로 갈까?" (STT misrecognition), "턴테이블 모드로 바꿔줘".
     * Returns "tape", "lp", or "".
     */
    public static String lpDeck(String words) {
        if (words == null || words.isBlank()) return "";
        String t = flatLead(words);
        if (t.isEmpty() || t.length() > 36) return "";
        // The words as said first ("턴테이블 모드로 바꿔줘": 턴테이블 is the deck itself), then without where they are said.
        String deck = deckOf(t);
        if (!deck.isEmpty()) return deck;
        String rest = LP_CONTEXT.matcher(t).replaceFirst("");
        return rest.isEmpty() || rest.equals(t) ? "" : deckOf(rest);
    }
    private static String deckOf(String t) {
        Matcher tm = TAPE_WORDS.matcher(t);
        if (tm.lookingAt()) {
            String rest = t.substring(tm.end());
            if (!rest.isEmpty() && DECK_VERB.matcher(rest).matches()) return "tape";
            if (rest.isEmpty() && (t.endsWith("모드") || t.endsWith("데크"))) return "tape";
        }
        Matcher lm = LP_DECK_WORDS.matcher(t);
        if (lm.lookingAt()) {
            String matched = lm.group();
            String rest = t.substring(lm.end());
            boolean explicitMode = matched.endsWith("모드") || matched.endsWith("데크");
            if (explicitMode && !rest.isEmpty() && DECK_VERB.matcher(rest).matches()) return "lp";
            if ("턴테이블".equals(matched) && !rest.isEmpty() && DECK_SWITCH.matcher(rest).matches()) return "lp";
        }
        return "";
    }

    /** Non-song resume utterances when music stopped or the user says "LP 플레이어 재생해 줘". */
    private static final Pattern RESUME_STOPPED = Pattern.compile(
        "^(?:음악|노래|소리|재생|플레이어|lp|엘피)(?:이|가|은|는)?(?:꺼졌는데|꺼져있는데|멈췄는데|멈춰있는데|중지됐는데|정지됐는데|끊겼는데|끊어졌는데)?(?:좀|다시|계속|이어서)?(?:재생|틀어|플레이|켜)(?:해|해줘|해줘요|해주세요|해줄래|해죠|하자|줘|줘요|주세요|줄래|죠|자|요)?$");
    private static final Pattern RESUME_LP_ONLY = Pattern.compile(
        "^(?:(?:들|델|덜|딜)(?:퍼|프|파|펴|판|펄)(?:레|래|러|에|의)?)?(?:하이파이|hifi|(?:lp|엘피|턴테이블|카세트|테이프|레코드)(?:플레이어|재생기|페이지|화면)?)(?:에서|을|를|좀|다시|계속)?(?:재생|플레이|다시재생|다시틀어)(?:해|해줘|해줘요|해주세요|해줄래|해죠|하자|줘|줘요|주세요|줄래|죠|자|요)?$");

    /**
     * True when words ask to resume playback ("음악이 꺼졌는데 재생해 줘", "LP 플레이어 재생해 줘")
     * rather than searching for a new song title on YouTube Music.
     */
    public static boolean lpResume(String words, boolean lpVisible) {
        if (words == null || words.isBlank()) return false;
        String t = flatLead(words);
        if (t.isEmpty() || t.length() > 28) return false;
        if (RESUME_STOPPED.matcher(t).matches()) return true;
        if (RESUME_LP_ONLY.matcher(t).matches()) return true;
        return lpVisible && t.matches("^(?:다시|계속|이어서|좀)?(?:재생|플레이)(?:해|해줘|해줘요|해주세요|줘|줘요|주세요|죠|자|요)?$");
    }

    // ── Broken two-part utterance join ("이경훈에게" + "하이 보내 줘") ────────────

    private static final Pattern WHO_FRAGMENT = Pattern.compile(
        "^(?:저기|음|어)?\\s*([가-힣a-zA-Z0-9 ]{1,12}?)\\s*(한테|에게|께|님께|님한테)[.!?。！？~]*$");
    private static final Pattern NOT_PERSON = Pattern.compile(
        "^(?:나|내|저|제|너|니|그|이|저기|여기|거기|폰|휴대폰|들퍼레|퍼레|모두|전체|다들|아무나|누구)$");
    private static final Pattern SEND_OR_CALL_TAIL = Pattern.compile(
        "^(?:(?:카톡|카카오톡|문자)?(?:으로|로)?\\s*)?(?:.{1,60}?\\s*(?:이?라고|라구)?\\s*(?:보내|전해|남겨)\\s*(?:줘|줘요|주세요|줄래|죠|자|요)?|전화\\s*(?:좀\\s*)?(?:해|걸어|걸)\\s*(?:줘|줘요|주세요|줄래|죠|자|요)?)[.!?。！？~]*$");

    /**
     * Joins a short ignored recipient fragment ("이경훈에게") with the immediately following
     * send/call order ("하이 보내 줘", "전화해 줘") into one complete utterance.
     * Returns "" when there is nothing to join.
     */
    public static String joinFragment(String words, List<String> recent) {
        if (words == null || words.isBlank() || recent == null || recent.isEmpty()) return "";
        String cur = words.strip();
        if (cur.length() > 64 || !SEND_OR_CALL_TAIL.matcher(cur).matches()) return "";
        if (cur.matches("^.{1,16}(?:한테|에게|께)\\s+.*")) return "";
        for (String prev : recent) {
            if (prev == null || prev.isBlank()) continue;
            Matcher m = WHO_FRAGMENT.matcher(prev.strip());
            if (!m.matches()) break;
            String who = m.group(1).strip();
            if (who.isEmpty() || NOT_PERSON.matcher(who.replaceAll("\\s+", "")).matches()) return "";
            return who + m.group(2) + " " + cur;
        }
        return "";
    }

    // ── Decision options exposed to VoiceDecision ────────────────────────────────

    /** One self-control choice for VoiceDecision.options(). */
    public record Option(String key, String description, JSONObject act) {}

    /**
     * Returns self-control choices for Decision so even paraphrased or misheard requests
     * about 들퍼레's own screens, LP/cassette deck, or AI browser panel can be picked confidently.
     */
    public static List<Option> decisionOptions(String words, boolean browserInFront) {
        List<Option> out = new ArrayList<>();
        for (String id : new String[]{"radar", "security", "board", "lab", "work", "browser", "mytube", "pages", "decor", "schedules", "phone", "settings"}) {
            Destination d = BY_ID.get(id);
            if (d == null) continue;
            out.add(new Option("self_open_" + d.id(),
                "Open this app's own screen “" + d.label() + "” — " + d.hint(),
                obj("act", "do", "tool", "self_open", "screen", d.id())));
        }
        out.add(new Option("lp_deck_tape",
            "Switch this app's LP player page to cassette tape deck mode (카세트 모드, 하세트 모드, 테이프 모드)",
            obj("act", "do", "tool", "lp_deck", "deck", "tape")));
        out.add(new Option("lp_deck_lp",
            "Switch this app's LP player page to turntable LP mode (턴테이블 모드, LP 모드)",
            obj("act", "do", "tool", "lp_deck", "deck", "lp")));
        if (browserInFront) {
            out.add(new Option("browser_panel_open",
                "Open the AI chat side panel in the AI browser in front (AI 대화창 열어줘, 대화창 열어줘, AI 패널 켜줘): UI toggle only, never send as a chat message",
                obj("act", "do", "tool", "browser_panel", "open", true)));
            out.add(new Option("browser_panel_close",
                "Close the AI chat side panel in the AI browser in front (AI 대화창 닫아줘, 대화창 꺼줘)",
                obj("act", "do", "tool", "browser_panel", "open", false)));
        }
        return out;
    }
}
