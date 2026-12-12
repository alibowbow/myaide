package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * 음성조작 모드's words read on the phone, before any model (준, after a drive with the mode on a Galaxy Z Fold: "폰유즈가 쓰레기
 * 같아. 제대로 되는게 없어", "왜 우리앱은.."). That day's log: a model thought 15 to 23 s over "룰리앱 들어가줘" and "모델 변경 메뉴
 * 띄워줘"; "홈으로 가 줘" started road guidance to ‘홈’; "집으로 가자" three times did nothing; "경로 안내를 시작합니다. 내비게이션
 * 종료해 줘." was dropped whole as a navigation prompt; "종료해 줘" ended the mode instead of the guidance. Here, whole
 * utterances only (a longer line is a song's, a talk's or the model's): an app to open by name, the phone's own keys (home, back,
 * recent apps, the notification panel) and the screen's direction, the mode's model menu, the navigation app's sentences cut
 * from the owner's, the end of road guidance, a bare "종료해 줘" that names nothing, and "<saved place>(으)로 가자". Plain Java
 * (tools/VoiceControlRegression).
 */
public final class VoiceWords {
    private VoiceWords() {}

    /** Polite endings taken off before a whole-utterance match ("…바꿔 줘요" → …바꿔). */
    private static final Pattern END = Pattern.compile("(?:해주세요|해줘요|해줄래|해줘|주세요|줘요|줄래|줘|해요|요|좀)$");
    private static String bare(String words) {
        String t = VoiceControl.flat(words);
        for (int i = 0; i < 2; i++) { String before = t; t = END.matcher(t).replaceFirst(""); if (t.equals(before)) break; }
        return t;
    }

    // ── "<app> 열어 / 들어가 / 켜 / 실행 / 띄워" ─────────────────────────────────────

    private static final Pattern OPEN = Pattern.compile("^(?:저기|좀)?\\s*([가-힣a-zA-Z0-9 ._+&-]{1,24}?)\\s*(?:을|를|으로|로|에)?\\s*(?:좀\\s*)?(?:열어|열어봐|열어\\s*봐|들어가|들어가\\s*봐|실행해|실행|켜|띄워|띄워\\s*봐)\\s*(?:볼래요|볼래|보자|봅시다|봐요|줘|줘요|줄래|주세요|봐|라|죠|자|요)?[.!?。]*$");
    private static final Pattern OPEN_HEARD = Pattern.compile("^([가-힣a-zA-Z0-9 ._+&-]{1,24}?\\s*(?:앱|어플))\\s*(?:을|를)?\\s*(?:좀\\s*)?들어\\s*(?:줘|줘요|줄래|주세요)[.!?。]*$");
    /**
     * This app's browser opened by its name, any verb of opening it ("AI 브라우저 틀어줘.", "들퍼레브라우저 열어 줘", "AI 브라우저로 가
     * 줘", "들퍼레 브라우저 보여 줘", "AI 브라우저 들어가서"), or by its name alone in a quiet car.
     */
    private static final Pattern OWN_OPEN = Pattern.compile("^(?:저기|좀)?\\s*(.{1,24}?)\\s*(?:을|를|으로|로|에|좀)?\\s*(?:좀\\s*)?(?:열어|열어\\s*봐|들어가|들어가\\s*봐|실행해|실행|켜|띄워|틀어|보여|가)\\s*(?:줘|줘요|줄래|줄래요|주세요|봐|라|죠|자|요|서)?[.!?。]*$");
    /** The name of this app's browser said with a verb of opening it, or alone (not while something plays); "" otherwise. */
    public static String opensOwnBrowser(String words, boolean playing) {
        if (words == null || words.isBlank()) return "";
        String w = words.strip().replaceAll("[.!?。]+$", "").strip();
        Matcher m = OWN_OPEN.matcher(w);
        String name = m.matches() ? m.group(1).strip() : playing ? "" : w;
        return "browser".equals(AppNavigation.ownScreenNamed(name)) && AppNavigation.ownFirst(name) ? name : "";
    }
    /**
     * The LP page of the home screen (들퍼레 하이파이) by its names, as a recognizer writes them: 2026-12-06 02:58, "들판에 하이파이
     * 가죠." ignored by 디시전 (56%), "LPG 재생기 가져." played ‘LPG’ on YouTube (play 64%), "알피지 말고 엘피 플레이어." 25 s in a
     * model for nothing, "들판의 LP 플레이어" ignored. 들퍼레 (들판에·들판의·델퍼레 …) 하이파이, LP (엘피·LPG·알피지) 플레이어·재생기·
     * 페이지, 턴테이블, 레코드·카세트 플레이어; a bare 하이파이 or LP only with a verb.
     */
    private static final Pattern LP_NAME = Pattern.compile("^(?:(?:우측|오른쪽)(?:의|에있는)?)?(?:(?:들|델|덜|딜)(?:퍼|프|파|펴|판|펄)(?:레|래|러|에|의|레의|레에)?)?"
        + "(?:하이파이|hifi|(?:lp|엘피|lpg|엘피지|알피|알피지|레코드|카세트|테이프)(?:플레이어|재생기|페이지|판)|턴테이블|lp|엘피)(?:페이지|화면|판)?$");
    private static final Pattern LP_STRONG = Pattern.compile("플레이어|재생기|페이지|턴테이블|(?:들|델|덜|딜)(?:퍼|프|파|펴|판)");
    /** "… 가자 / 가죠 / 가져(가자) / 갑시다 / 넘겨 / 열어 / 켜 / 띄워 / 보여 / 틀어 / 들어가 / 이동해 (줘)". */
    private static final Pattern LP_GO = Pattern.compile("^(.{1,24}?)(?:으로|로|에|좀)*(?:가자|가죠|가조|가져|가족|가|갑시다|넘겨|넘어가|열어|켜|띄워|보여|틀어|들어가|이동해|이동하자|돌려)"
        + "(?:볼래요|볼래|보자|봅시다|볼까|줘|줘요|주세요|줄래|줄래요|봐|자|죠|요)?$");
    /**
     * Whether words go to the LP page: one of its names with a verb of going or opening, or a name that can mean nothing else
     * (LP 플레이어, 들퍼레 하이파이) alone; "X 말고 Y" or "아니 Y" goes by Y. Never a song to play: "LPG 재생기" is the page, not ‘LPG’.
     */
    public static boolean lpPage(String words) {
        if (words == null || words.isBlank()) return false;
        String t = VoiceControl.flat(words);
        int instead = t.lastIndexOf("말고");
        if (instead >= 0) t = t.substring(instead + 2);
        t = t.replaceFirst("^(?:아니|아니야|아니고|아니요|그게아니라)", "").replaceFirst("^(?:어|아|자|음|그럼|이제|일단|저기|좀|다시|그)+", "");
        if (words.strip().startsWith("즉,")) t = t.replaceFirst("^즉", "");
        if (t.isEmpty() || t.length() > 30) return false;
        Matcher go = LP_GO.matcher(t);
        if (go.matches() && LP_NAME.matcher(go.group(1)).matches()) return true;
        return LP_NAME.matcher(t).matches() && LP_STRONG.matcher(t).find();
    }
    /** The names of the pages 준 put on the home screen (화면 꾸미기: LP, 트레이딩 …), read by the app (GyeotApp); none in tests. */
    public static volatile java.util.function.Supplier<List<String>> homePages = List::of;
    /** 들퍼레 as it is written down before a page's name: 들퍼레, 들펄에, 들펄의, 델퍼레 …, with 의·에·앱·홈 화면 after it. */
    private static final Pattern OURS = Pattern.compile("^(?:(?:들|델|덜|딜)(?:퍼|프|파|펴|판|펄)(?:레|래|러)?(?:의|에|에서)?)(?:앱|홈|홈화면)?(?:의|에|에서)?");
    /**
     * A page of the home screen 준 put there, by its name with a verb of going or opening (2026-12-09 02:36: "트레이딩 들어가죠." and
     * "들펄에 트레이딩 들어가죠." were judged for nothing by a model): that page's name as saved, "" otherwise. The name said is
     * the page's whole name or its start (two letters at least), never longer: "트레이딩뷰 열어 줘" is the app, not a page 트레이딩.
     */
    public static String homePage(String words, List<String> titles) {
        if (words == null || words.isBlank() || titles == null || titles.isEmpty()) return "";
        String t = VoiceControl.flat(words).replaceFirst("^(?:아니|어|아|자|음|그럼|이제|일단|저기|좀|다시|그)+", "");
        t = OURS.matcher(t).replaceFirst("");
        Matcher go = LP_GO.matcher(t);
        // 틀어 is a song's or a video's ("뉴스 틀어 줘"), never a page's.
        if (!go.matches() || t.contains("틀어")) return "";
        String name = go.group(1).replaceFirst("(?:페이지|화면|판)$", "");
        if (name.length() < 2) return "";
        for (String title : titles) if (VoiceControl.flat(title).equals(name)) return title;
        if (name.length() < 3) return "";
        for (String title : titles) { String f = VoiceControl.flat(title); if (f.startsWith(name)) return title; }
        return "";
    }
    // A player named as the place of playback, or a song requested on the LP page already in front.
    private static final Pattern LP_FROM = Pattern.compile("^(.{1,26}?)(?:에서|으로|로)\\s+(.+)$");
    static String lpSong(String words, boolean lpVisible) {
        if (SelfControl.lpResume(words, lpVisible) || !SelfControl.lpDeck(words).isEmpty()) return "";
        String request = PlayRequest.tidy(words);
        Matcher from = LP_FROM.matcher(request);
        boolean named = from.matches() && LP_NAME.matcher(VoiceControl.flat(from.group(1))).matches();
        if (!named && !lpVisible) return "";
        if (named) request = from.group(2);
        request = request.replaceFirst("^여기서\\s+", "");
        PlayRequest song = PlayRequest.of(request);
        if (song == null || !song.app.isEmpty() || PlayRequest.video(song.query)) return "";
        if (LP_NAME.matcher(VoiceControl.flat(song.query)).matches()) return "";
        return song.query;
    }
    /** A sound or word said before the order ("아, 개념 글 들어가보자", "어 이제 …", "자, …"): not part of what is named. */
    // "여, 홈 화면으로 가자" (2026-12-09 02:41, 어 heard 여) and "어..." too.
    private static final Pattern LEAD_SOUND = Pattern.compile("^(?:(?:아|어|여|야|자|음|흠|오|그럼|그러면|이제|그래|좋아|오케이|일단|우선)(?:\\s*[,.!~…]+\\s*|\\s+))+");
    static String withoutFiller(String words) { return words == null ? "" : LEAD_SOUND.matcher(words.strip()).replaceFirst("").strip(); }
    /** Words that make it more than one thing to open ("카톡 열어서 엄마한테 보내 줘"). */
    private static final Pattern MORE = Pattern.compile("하고|해서|그리고|다음에|말고|에서|한테|에게");
    /**
     * The name said in a whole-utterance "…열어 줘 / 들어가 줘 / 켜 줘 / 실행해 줘 / 띄워 줘"; "" otherwise. Whether it is an app is the
     * phone's to say (AppNames.one over the installed labels): "문을 열어 줘" names 문, and no app is called that.
     */
    /**
     * Two apps side by side, said (2026-12-11 13:14: "트레이딩뷰를 화면 분할로 띄워 줄래?" only opened TradingView, and "트레이딩뷰와
     * 네이버 지도를 화면 분할로 띄워줄래?" was a phone job that tapped about for 42 s and failed): the app names, one ("A를 화면 분할로":
     * beside the app in front) or two, as said; none when the words ask no split, or name no app ("화면 분할 어떻게 해?").
     */
    public static List<String> splitSaid(String words) {
        if (words == null || words.isBlank()) return List.of();
        for (String sentence : words.split("[?？.!。\n]+")) {
            String one = withoutFiller(sentence).strip();
            if (one.isEmpty() || ASKING_HOW.matcher(one).find()) continue;
            Matcher m = SPLIT_AFTER.matcher(one);
            String names = m.matches() ? m.group(1) : "";
            if (names.isEmpty()) { m = SPLIT_BEFORE.matcher(one); names = m.matches() ? m.group(1) : ""; }
            if (names.isEmpty()) continue;
            List<String> out = new ArrayList<>();
            for (String part : SPLIT_AND.split(names.strip())) {
                // Only the object mark comes off: "네이버 지도" ends in 도, "카카오 T" in no mark at all.
                String name = part.strip().replaceFirst("(?<=\\S)(?:을|를)$", "").strip();
                if (name.isEmpty() || name.length() > 20 || NOT_AN_APP.matcher(name).matches()) return List.of();
                if (out.contains(name)) return List.of(); // the same app twice: not a split anyone means
                out.add(name);
            }
            if (out.isEmpty() || out.size() > 2) return List.of();
            return out;
        }
        return List.of();
    }
    /** How the split is said: 화면 분할, 분할 화면, 화면 나누기, 나눠서, 나란히, 반반, 멀티 윈도우 (with 으로·로·해서). */
    private static final String SPLIT_HOW = "(?:화면\\s*분할|분할\\s*화면|분할|화면\\s*(?:을\\s*)?나누기|화면\\s*(?:을\\s*)?나눠서|나눠서|나란히|반반|멀티\\s*윈도우?|멀티\\s*창)"
        + "\\s*(?:모드|창|화면)?\\s*(?:으로|로|해서|에)?";
    private static final String SPLIT_DO = "(?:같이\\s*|함께\\s*|둘\\s*다\\s*)?(?:띄워|열어|켜|보여|실행해|만들어|해|놔|둬|띄우|열)?\\s*(?:줘|줘요|줄래|줄래요|주세요|주라|봐|볼래|줄\\s*수\\s*있어|주실래요|라|자)?";
    /** "<A(와 B)>(를) 화면 분할로 띄워 줘", "트레이딩뷰 화면 분할로". */
    private static final Pattern SPLIT_AFTER = Pattern.compile("^(.+?)\\s*(?:같이\\s*|함께\\s*)?" + SPLIT_HOW + "\\s*" + SPLIT_DO + "$");
    /** "화면 분할로 <A(랑 B)> 띄워 줘". */
    private static final Pattern SPLIT_BEFORE = Pattern.compile("^" + SPLIT_HOW + "\\s*(.+?)\\s*(?:을|를)?\\s*(?:같이\\s*|함께\\s*|둘\\s*다\\s*)?(?:띄워|열어|켜|보여|실행해|놔|둬)\\s*(?:줘|줘요|줄래|줄래요|주세요|주라|봐|볼래|주실래요)?$");
    /** The joint between two names: 와·과·랑·이랑·하고 after a name, a comma, 그리고, 및. */
    private static final Pattern SPLIT_AND = Pattern.compile("(?<=\\S)(?:와|과|이랑|랑|하고)\\s+|\\s*,\\s*|\\s+(?:그리고|및)\\s+");
    /** A question about how to split, not an ask to. */
    private static final Pattern ASKING_HOW = Pattern.compile("어떻게|방법|뭐야|되나|할\\s*수\\s*있(?:어|나)\\s*$|안\\s*돼|왜");
    /** Words that are no app's name. */
    private static final Pattern NOT_AN_APP = Pattern.compile("(?:이|그|저|지금|다른|두|아무)?\\s*(?:거|것|앱|어플|창|화면|두\\s*개|둘|앱들|이거|그거|저거)|이거|그거|저거|지금|둘|두\\s*개|화면");

    public static String opens(String words) {
        if (words == null) return "";
        Matcher m = OPEN.matcher(withoutFiller(words));
        // "<이름> 앱 들어줘" (열어 줘 heard 들어줘, 2026-12-08 19:32): with 앱 said, an opening; the name keeps 앱 (BuddyActs.oneApp).
        if (!m.matches()) { m = OPEN_HEARD.matcher(withoutFiller(words)); if (!m.matches()) return ""; }
        String name = m.group(1).strip();
        return MORE.matcher(name).find() ? "" : name;
    }

    // Limit dictation corrections to a complete browser + tab command. A bare "그럼" has no app target.
    private static final Pattern CHROME_TAB = Pattern.compile(
        "(?:(?:구글)?(?:크롬|chrome)(?:브라우저)?|그럼(?:브라우저|문화우저)|크롬문화우저)(?:에서|에|으로|로)?(?:새|세|새로운)탭(?:을|하나)?(?:좀)?(?:열어|띄워|만들어)(?:줘요?|주세요|줄래요?)?");
    public static boolean chromeNewTab(String words) {
        return CHROME_TAB.matcher(VoiceControl.flat(words)).matches();
    }
    private static final Pattern PRESS = Pattern.compile("^(?:저기|좀)?\\s*(.{1,24}?)\\s*(?:버튼|아이콘|탭)?\\s*(?:을|를)?\\s*(?:좀\\s*)?(?:눌러|누르자|누르죠|누릅시다|클릭해|터치해)\\s*(?:줘|줘요|주세요|봐|봐요|줄래|줄래요|라)?[.!?。]*$");
    /** Keys and media have their own ways (VoiceFast, phone_key): "홈 버튼 눌러", "재생 눌러" are never a label to look for. */
    private static final java.util.Set<String> PRESS_NOT = java.util.Set.of("재생", "정지", "멈춤", "일시정지", "다음", "이전", "홈", "뒤로", "뒤로가기", "전원", "볼륨", "그거", "이거", "저거", "버튼");
    /**
     * The words on a button said in a whole "<글자> 눌러 줘" ("길 찾기 눌러 줘" → "길 찾기"), "" otherwise. Which element that is,
     * and whether there is exactly one, is the screen's to say (VoiceDecision.pressed).
     */
    public static String pressSaid(String words) {
        if (words == null) return "";
        Matcher m = PRESS.matcher(words.strip());
        if (!m.matches()) return "";
        String label = m.group(1).strip().replaceAll("[‘’'\"“”]", "").strip();
        return label.isEmpty() || PRESS_NOT.contains(AppNames.key(label)) ? "" : label;
    }

    private static final Pattern SHUT = Pattern.compile("^(?:저기|좀)?\\s*([가-힣a-zA-Z0-9 ._+&-]{1,24}?)\\s*(?:앱|어플)?\\s*(?:을|를)?\\s*(?:좀\\s*)?(?:꺼\\s*버려|꺼져|꺼|닫아\\s*버려|닫아|닫어|종료시켜|종료해|종료|끄자|닫자)\\s*(?:줘|줘요|줄래|주세요|라)?[.!?。]*$");
    /**
     * The name said in a whole-utterance "<앱> 꺼 줘 / 닫아 줘 / 종료해 줘"; "" otherwise. Whether it is an app is the phone's to say,
     * as for opens (2026-12-03 기록: "네이버 지도 꺼 줘" waited for 디시전, close_app 61%, and the bubble said only "끌게요").
     */
    public static String shuts(String words) {
        if (words == null) return "";
        Matcher m = SHUT.matcher(words.strip());
        if (!m.matches()) return "";
        // Words around the name are no app (2026-12-08 18:35 "다시 닫아줘." closed an app named ‘다시’, the music playing too).
        String name = NOT_NAME.matcher(" " + m.group(1).strip() + " ").replaceAll(" ").strip();
        return name.isEmpty() || MORE.matcher(name).find() ? "" : name;
    }
    /** Words that say when or how, not what: 다시, 이제, 그냥, 얼른, 빨리, 지금, 그거·이거·저거, 이 앱 … */
    private static final Pattern NOT_NAME = Pattern.compile("(?<=\\s)(?:다시|이제|그냥|얼른|빨리|지금|바로|일단|그럼|그거|이거|저거|그것|이것|저것|그|이|저|이\\s*앱|그\\s*앱|앱|어플|화면|창)(?=\\s)");

    // ── the phone's keys and the screen's direction ──────────────────────────────

    private static final String PHONE = "(?:내|우리)?(?:휴대폰|핸드폰|스마트폰|폰)?(?:의)?";
    /** Before the name: a filler. After the verb: a polite or plain ending ("…가 줘", "…내려 주세요", "…돌려 봐"). */
    private static final String LEAD = "^(?:저기|좀|다시|얼른|빨리|어|아|여|자|이제|그럼|일단|먼저)*", P = "(?:줘|줘요|주세요|줄래|줄래요|요|봐|봐요|라|라니까|라니깐|라고|야지|야돼|야해)?", ASKED = "(?:줘|줘요|주세요|줄래|줄래요|라니까|라니깐|라고|야지|야돼|야해)";
    // Every one needs its verb (가 · 이동해 · 눌러 · 보여 · 내려 · 바꿔 · 돌려 …): the thing's name alone ("홈으로!" on baseball radio,
    // "세로 화면" · "가로 모드" in a video about Shorts, "알림창") is talk, and was done at once. A bare 홈 (no 화면) also needs
    // 가자 or the asking ending: "홈으로 가" is a third-base coach's.
    private static final Pattern HOME = Pattern.compile(LEAD + PHONE + "(?:(?:홈화면|바탕화면|메인화면|첫화면)(?:으로|로|에|을|를)?(?:좀|먼저|빨리|얼른)*(?:(?:가|이동하|나가|돌아가)죠|(?:갑|이동합|나갑|돌아갑)시다|가|가자|이동해|나가|돌아가|보여|열어|띄워)" + P
        + "|홈(?:으로|에)(?:좀|먼저|빨리|얼른)*(?:가자|가죠|갑시다|(?:가|이동해|나가|돌아가)" + ASKED + ")|홈버튼(?:을|좀)*눌러" + P + "|홈가" + ASKED + ")$");
    private static final Pattern BACK = Pattern.compile(LEAD + "(?:뒤로가기(?:버튼)?(?:을|를|좀)*(?:눌러|해)?" + P + "|백버튼(?:을|좀)*눌러" + P + "|(?:이전화면|전화면)(?:으로)?(?:좀)?(?:가|돌아가|이동해)" + P + ")$");
    private static final Pattern RECENTS = Pattern.compile(LEAD + PHONE + "(?:최근앱|최근실행앱|최근에쓴앱|최근화면|실행중인앱|멀티태스킹|앱전환)(?:목록|화면)?(?:을|를|좀)*(?:보여|열어|띄워|눌러|켜|해)" + P + "$");
    private static final Pattern NOTICES = Pattern.compile(LEAD + PHONE + "(?:알림창|알림패널|알림센터|상태바|상단바)(?:을|를|좀)*(?:내려|열어|보여|띄워|펼쳐)" + P + "$");
    // 화면 캡처 (준, 2026-12-10: "음성조작으로 화면 캡쳐 할 수 있게해줘"): the phone's own screenshot, as power + volume down. The
    // word with its verb ("화면 캡처해 줘", "캡쳐 떠 줘", "스크린샷 찍어", "스샷 하나 찍어 줘", "화면 찍어 줘"); "캡처한 거 보여 줘",
    // "캡처해서 분석해 줘" and the name alone are not: those go on to the screen's picture (VoiceBrief.onScreen) or the model.
    private static final String SHOT_NAME = "(?:화면|스크린)?(?:캡처|캡쳐|캡춰|스크린샷|스샷|스크린캡처|스크린캡쳐)";
    private static final Pattern SHOT = Pattern.compile(LEAD + PHONE + "(?:지금|이)?(?:" + SHOT_NAME + "(?:을|를|좀|한장|하나|한번)*(?:해|떠|찍어|따|해놔|떠놔|찍어놔|하자|하죠|합시다|해주라|부탁해|좀해)"
        + "|화면(?:을|를|좀|한장|하나|한번)*(?:찍어|찍어놔|찍자|찍죠))" + P + "$");
    private static final Pattern SHUT_AND_HOME = Pattern.compile("^(?:저기|좀)?\\s*([가-힣a-zA-Z0-9 ._+&-]{1,24}?)\\s*(?:앱|어플)?\\s*(?:을|를)?\\s*(?:좀\\s*)?(?:끄고|닫고|종료하고)\\s*(?:홈\\s*화면|바탕\\s*화면|홈)(?:으로|로|에)?\\s*(?:가|가자|가죠|이동해|돌아가|나가)\\s*(?:줘|줘요|주세요|줄래|봐|라|죠|자|요)?[.!?。]*$");
    private static final Pattern TURN = Pattern.compile(LEAD + PHONE + "(?:홈하면|홈화면|화면)?(?:을|를|좀)*(가로|세로|(?:아로|바로|새로)(?=모드|방향|화면|고정))(?:(?:모드|방향|화면|고정)(?:으로|로)?|으로|로)(?:화면(?:을|를)?)?(?:좀)?(?:바꾸죠|돌리죠|바꿉시다|돌립시다|바꿔|돌려|전환해|변경해|고정해|해놔|해|눕혀|세워)" + P + "$");
    private static final Pattern AUTO = Pattern.compile(LEAD + PHONE + "(?:화면)?자동회전(?:을|를|으로|로|좀)*(?:켜|해놔|해|바꿔)" + P + "$");
    /** What full screen is called: the whole screen, its whole size, filling it ("전체 화면", "전체 크기", "꽉 차게", "풀스크린"). */
    static final String FULL_WORDS = "(?:전체화면|전체크기|화면전체|풀스크린|풀화면|꽉차게|꽉찬화면|화면가득|가득차게|최대화면|최대크기)";
    // The video in front in full screen (2026-12-03 18:06 기록: "유튜브 화면 전체 크기로 해 줘", "…키워 줘" held the screen in
    // landscape twice: there was no such act). With its verb, as the keys; "전체 화면 꺼 줘" · "원래 화면으로" brings it back.
    private static final String VIDEO = "(?:유튜브|영상|동영상|비디오|넷플릭스|티빙|마이튜브)?(?:화면)?(?:을|를|좀)*";
    /** The navigation by its name: 내비 · 네비 · 길안내 · 지도 apps (BuddyActs brings its app back whole). */
    private static final String NAV_APP = "(?:내비|네비|내비게이션|네비게이션|길안내|지도|네이버지도|카카오맵|카카오내비|티맵|구글지도|구글맵)";
    private static final Pattern FULL = Pattern.compile(LEAD + VIDEO + FULL_WORDS + "(?:으로|로)?(?:좀)?(?:해|해놔|키워|바꿔|만들어|보여|봐|켜|전환해|변경해|띄워|늘려)" + P + "$"
        + "|" + LEAD + "(?:유튜브|영상|동영상|비디오)(?:화면)?(?:을|를|좀)*(?:크게)(?:해|키워|보여|봐|만들어)" + P + "$"
        // The navigation's app back whole, its name said, the verb or not ("내비 전체 화면으로", 2026-12-11 13:14: 디시전 then no video found).
        + "|" + LEAD + NAV_APP + "(?:화면)?(?:을|를|좀)*" + FULL_WORDS + "(?:으로|로)?(?:좀)?(?:해|해놔|키워|바꿔|만들어|보여|봐|켜|전환해|변경해|띄워|늘려)?" + P + "$");
    private static final Pattern UNFULL = Pattern.compile(LEAD + VIDEO + "(?:" + FULL_WORDS + "(?:을|를|좀|에서)*(?:꺼|끄자|나가|나와|해제해|해제|풀어|끝내|종료해|종료|취소해|취소)"
        + "|(?:원래|작은)화면(?:으로|로)(?:돌려|해|바꿔|돌아가|와))" + P + "$");
    /** The longest such command (flat letters, its ending too). */
    static final int KEY_MOST = 20;
    /**
     * {tool, key, value, line} for a whole-utterance key or direction command ("홈 화면 가줘", "내 폰 가로 모드로 바꿔 줘", "뒤로
     * 가기", "최근 앱 보여 줘", "알림창 내려 줘"); null otherwise. A bare 홈·뒤로·가로·세로, a name with no verb ("홈 화면", "홈으로",
     * "최근 앱", "알림창", "가로 모드", "세로 화면") and "뒤로 가 줘" (said to a driver too) are not: the model hears those with the
     * moment. line "" leaves the words to the phone's own ("가로로 고정했어요").
     */
    public static String[] key(String words) {
        String t = VoiceControl.flat(words);
        if (t.isEmpty() || t.length() > KEY_MOST) return null;
        if (HOME.matcher(t).matches()) return new String[]{"phone_key", "key", "home", "홈 화면으로 갔어요"};
        if (BACK.matcher(t).matches()) return new String[]{"phone_key", "key", "back", "뒤로 갔어요"};
        if (RECENTS.matcher(t).matches()) return new String[]{"phone_key", "key", "recents", "최근 앱을 열었어요"};
        if (NOTICES.matcher(t).matches()) return new String[]{"phone_key", "key", "notifications", "알림창을 내렸어요"};
        if (SHOT.matcher(t).matches()) return new String[]{"phone_key", "key", "screenshot", ""};
        Matcher m = TURN.matcher(t);
        if (m.matches()) {
            String dir = m.group(1);
            boolean landscape = "가로".equals(dir) || "아로".equals(dir) || "바로".equals(dir);
            return new String[]{"rotation", "mode", landscape ? "landscape" : "portrait", ""};
        }
        if (AUTO.matcher(t).matches()) return new String[]{"rotation", "mode", "auto", ""};
        if (FULL.matcher(t).matches()) return new String[]{"video_fullscreen", "on", "true", ""};
        if (UNFULL.matcher(t).matches()) return new String[]{"video_fullscreen", "on", "false", ""};
        return null;
    }
    /** "홈", "홈 화면", "휴대폰 홈 화면", "바탕화면": the launcher, never a place to drive to ("홈으로 가 줘" started guidance to ‘홈’). */
    public static boolean homeScreen(String destination) {
        return VoiceControl.flat(destination).replaceAll("(으로|로|에|까지)$", "").matches(PHONE + "(?:홈|홈화면|바탕화면|메인화면|첫화면)");
    }

    // ── the mode's model menu ────────────────────────────────────────────────────

    private static final Pattern MODEL_MENU = Pattern.compile("^(?:음성조작|음성으로조작|조작모드|조작)?(?:의)?(?:ai)?모델(?:을|를|좀)?"
        + "(?:(?:변경|선택|설정|고르기|바꾸기|고르는|바꾸는)?(?:메뉴|목록|리스트|창|화면)(?:을|를|좀)?(?:띄워|열어|보여|켜|불러|나오게해)?|변경|변경해|바꿔|바꾸자|바꿀래|바꾸고싶어|선택|선택해|선택할래|골라|고를래|고를게)$");
    /**
     * "모델 변경 메뉴 띄워줘", "음성 조작 모델 변경 메뉴 띄워줘", "모델 바꿔 줘" with no model named: the mode's model menu opens (the
     * first was read as "음성조작 모드로 바꿔", the second sat 14 s in a model that has no such tool). A model named ("Opus로 바꿔
     * 줘") is SpokenModels'.
     */
    public static boolean modelMenu(String words) {
        String t = bare(words);
        return !t.isEmpty() && t.length() <= 20 && MODEL_MENU.matcher(t).matches();
    }

    // ── road guidance: its sentences cut off, its end ────────────────────────────

    /** A sentence in the navigation's own register ("오른쪽 차로를 이용하세요", "…안내하겠습니다"); "…해 주세요" is the owner's. */
    private static final Pattern APP_SPEECH = Pattern.compile("(?:니다|니까|십시오|(?<!주)세요|게요|바랍니다)$");
    /**
     * Where a sentence ends: its mark (a point between digits is a decimal's: "1.2킬로미터"), or the navigation's ending
     * followed by a space, a comma, "·" or "…" (the recognizer glues its sentence to the next with any of them).
     */
    private static final Pattern SENTENCE = Pattern.compile("(?<=[!?。！？])\\s*|(?<=\\.)(?!\\d)\\s*|(?<=니다|십시오|세요)[\\s,，·…]+(?=\\S)");
    /** How an order to the phone ends ("…종료해 줘", "…꺼", "…열어", "…가자"): the navigation's own fragments never do. */
    // The suggesting endings are orders too (…가죠, …갑시다, …바꾸죠): "홈 화면으로 가죠" over YouTube Music was dropped as a mere
    // name (2026-12-04 폰 기록, go_home 95% twice, nothing done).
    private static final Pattern OWNER_END = Pattern.compile("(?:가죠|하죠|켜죠|끄죠|틀죠|열죠|닫죠|보죠|바꾸죠|돌리죠|넘기죠|멈추죠|내리죠|올리죠|줄이죠|키우죠|띄우죠|누르죠|끝내죠"
        + "|갑시다|합시다|켭시다|끕시다|틉시다|엽시다|닫읍시다|봅시다|바꿉시다|돌립시다|넘깁시다|멈춥시다|내립시다|올립시다|줄입시다|키웁시다|띄웁시다|누릅시다|끝냅시다"
        + "|줘|줘요|주세요|줄래|줄래요|해|해요|해라|하자|가자|꺼|켜|끄자|틀어|열어|닫아|올려|내려|줄여|키워|높여|낮춰|넘겨|멈춰|바꿔|돌려|띄워|보여|눌러|끝내|그만|들어가|실행|찾아|알려"
        + "|(?:가|들어가|열어|켜|띄워|눌러|틀어|바꿔|넘겨|꺼|닫아)(?:보자|볼래|볼래요))$");
    /**
     * The words without the navigation app's sentences ("경로 안내를 시작합니다. 내비게이션 종료해 줘." → "내비게이션 종료해 줘."): the
     * recognizer glues the prompt the microphone caught to the command said right after it, and the whole was dropped. "" when
     * all of it was the navigation's. Beside a prompt, a piece is the owner's only when it reads as an order (owners): what
     * is left of the navigation's own words (a number cut at its decimal point, "다음 안내까지", "이어서 좌회전", a road's name,
     * its "안내를 종료" cut short) is dropped with it, never sent to a model nor read as a command.
     */
    public static String withoutPrompts(String words) {
        if (words == null) return "";
        String all = words.strip();
        if (!VoiceControl.navigationPrompt(all)) return all;
        StringBuilder kept = new StringBuilder();
        for (String s : SENTENCE.split(all)) {
            if (s.isBlank() || VoiceControl.navigationPrompt(s) || !owners(s)) continue;
            if (kept.length() > 0) kept.append(' ');
            kept.append(s.strip());
        }
        return kept.toString();
    }
    /**
     * Words that stop what the phone is doing for 준 now (a phone job, a macro): "멈춰", "잠깐", "그만", "취소", "스톱", "중지",
     * "작업 멈춰" (Gemini 4 Neon's review: barge-in). While a phone job ran, "그만" ended the mode and the job went on, and "멈춰"
     * went to the AI as a pause of the music. Only short whole words (a lyric "멈춰 버린 시간 속에" is more than this); stopping
     * is always safe to do, so music playing changes nothing.
     */
    public static boolean stopsJob(String words) {
        String t = VoiceControl.flat(words);
        return !t.isEmpty() && t.length() <= 12 && (STOP_JOB.matcher(t).matches() || BuddyJobs.asksStop(words));
    }
    private static final Pattern STOP_JOB = Pattern.compile("^(?:아|야|자|어|잠깐|잠깐만|일단|그냥|이제)?(?:잠깐|잠깐만|잠시만|멈춰|멈춰줘|멈춰봐|멈춰요|멈추세요|그만|그만해|그만해줘|그만둬|그만해요|취소|취소해|취소해줘|스톱|stop|중지|중지해|중지해줘|중단|중단해|하지마|하지마요)(?:요)?$");
    /** Whether the words end as an order to the phone does ("…가 줘", "…바꿔", "…내려 줄래"); a name alone ("홈으로", "세로 화면") does not. */
    public static boolean ordered(String words) { return OWNER_END.matcher(VoiceControl.flat(words)).find(); }
    /**
     * Whether one sentence of the words is an order naming what the act does, with more heard after it (2026-12-05 12:43 기록:
     * "홈 홈으로 가 줘. 홈 화면" over YouTube Music, 디시전 go_home 98%, dropped as a mere name because the words end in "홈 화면";
     * "휴대폰 홈 화면으로 가 줘." had to be said again).
     */
    public static boolean orderedFor(JSONObject act, String words) {
        if (words == null) return false;
        for (String s : CLAUSE.split(words)) if (!s.isBlank() && ordered(s) && namesAct(act, s)) return true;
        return false;
    }
    private static final Pattern CLAUSE = Pattern.compile("(?<!\\d)[.!?。！？,，]+(?!\\d)\\s*");
    /**
     * Words 디시전 or a model handed to the main chat (ask_ai) that are an order on the screen in front, not a question
     * (2026-12-05 12:44, TradingView in front: "와치리스트 켜 줘, 트레이딩뷰에서." ask_ai 79%, then "왓챠리스트 켜 줘.", "트레이딩뷰
     * 와치리스트 켜줘 눌러줘.", "트레이딩 뷰 와치 리스트 눌러 줘." — four hand-overs; the main chat read the watchlist through the
     * TradingView connector and nothing on the screen moved): a whole "<글자> 눌러 줘", or a short order ending in 켜 · 열어 ·
     * 띄워 · 눌러 · 들어가 (a "…에서" place may follow) with nothing asked (분석, 알려, 요약, 뉴스, 어때 …). They become a phone job
     * on the app in front (the phone agent sees it and presses), never an answer read aloud.
     */
    public static boolean screenOrder(String words) {
        if (words == null || words.isBlank()) return false;
        if (!pressSaid(words).isEmpty()) return true;
        String t = VoiceControl.flat(words);
        if (t.length() > 40 || ASKING.matcher(t).find()) return false;
        return SCREEN_VERB.matcher(VoiceControl.flat(PLACE_AFTER.matcher(words).replaceAll(""))).find();
    }
    /**
     * "<무엇> 보여 줘" on the screen in front ("이더리움 차트 보여줘" over TradingView: 2026-12-08 18:31, 디시전 phone_job 51%, then
     * 10 s of Nemotron Ultra before the same phone job), short, asking nothing (분석, 뉴스, 어때 …) and looking nothing up (날씨, 시세,
     * 뜻 …): an order on that screen, as screenOrder's.
     */
    public static boolean screenShow(String words) {
        if (words == null || words.isBlank()) return false;
        String t = VoiceControl.flat(words);
        if (t.length() > 30 || ASKING.matcher(t).find() || INFO.matcher(words).find()) return false;
        return SHOW_VERB.matcher(VoiceControl.flat(PLACE_AFTER.matcher(words).replaceAll(""))).find() && t.length() > 5;
    }
    private static final Pattern SHOW_VERB = Pattern.compile("보여(?:줘|줘요|주세요|봐|봐요|줄래|줄래요|줘라)$|보여주(?:죠|세요)$|봅시다$|보자$");
    /**
     * The names an order on a screen may give its app by ("트레이딩뷰 와치리스트 열어 줘", "트레이딩 뷰 와치 리스트 눌러 줘",
     * "와치리스트 켜 줘, 트레이딩뷰에서"): the place said after it (one or two words before 에서), then its first two words and its
     * first word, each only with something left to do there besides the order's verb. The caller takes one only when it is an
     * installed app's whole name or known alias (BuddyActs.installedApp): from the home screen such words went to the main chat,
     * which opened the watchlist in its own browser tab while the phone stayed as it was (2026-12-05, 준: "쓸데없이 퍼레대화로 들어갔네").
     */
    public static List<String> appsNamed(String words) {
        List<String> out = new ArrayList<>();
        if (words == null || !screenOrder(words)) return out;
        Matcher place = PLACE_NAME.matcher(words.strip());
        if (place.find()) {
            String two = place.group(1) == null ? "" : place.group(1) + " " + place.group(2);
            if (!two.isEmpty()) out.add(two);
            out.add(place.group(2));
        }
        String[] w = VERB_TAIL.matcher(PLACE_AFTER.matcher(words).replaceAll("").replaceAll("[.,!?。，！？]", " ")).replaceAll("").strip().split("\\s+");
        if (w.length >= 3) out.add(w[0] + " " + w[1]);
        if (w.length >= 2) out.add(w[0]);
        out.removeIf(String::isBlank);
        return out;
    }
    /**
     * The suggesting endings of the same verbs (2026-12-05 15:38, TradingView in front: "와치리스트 들어가죠." went to the main chat,
     * ask_ai 68%, and its briefing was read aloud while nothing on the screen moved).
     */
    private static final String SUGGESTED = "켜죠|열죠|띄우죠|누르죠|들어가죠|켭시다|엽시다|띄웁시다|누릅시다|들어갑시다";
    private static final Pattern PLACE_NAME = Pattern.compile("(?:^|[\\s,，])(?:([가-힣A-Za-z0-9]{1,12})\\s)?([가-힣A-Za-z0-9]{1,12})에서[.!?。\\s]*$"),
        VERB_TAIL = Pattern.compile("\\s*(?:을|를)?\\s*(?:(?:켜|열어|띄워|눌러|들어가|클릭해|터치해|선택해)\\s*(?:줘|줘요|주세요|봐|봐요|줄래|줄래요|죠|자|요)?|" + SUGGESTED + ")\\s*$");
    /** A place said after the order ("…켜 줘, 트레이딩뷰에서."): one or two words ending in 에서. */
    private static final Pattern PLACE_AFTER = Pattern.compile("(?:^|[\\s,，])(?:[가-힣A-Za-z0-9]{1,12}\\s)?[가-힣A-Za-z0-9]{1,12}에서[.!?。\\s]*$");
    private static final Pattern SCREEN_VERB = Pattern.compile("(?:(?:켜|열어|띄워|눌러|들어가|클릭해|터치해|선택해)(?:줘|줘요|주세요|봐|봐요|줄래|줄래요|죠|자|요)?|" + SUGGESTED + ")$"),
        ASKING = Pattern.compile("분석|알려|요약|정리|조사|뉴스|브리핑|설명|어때|어떤|뭐야|뭔지|무슨|얼마|왜|언제|몇|예측|전망|추천|찾아봐|검색해|말해");
    /**
     * A piece heard beside a navigation prompt is the owner's: three letters or more, not in the navigation's register, and
     * ending as an order does, or one of the commands that name what they act on (다음 곡, 소리 줄여), or naming the mode
     * (음성조작 종료) or its model menu.
     */
    private static boolean owners(String piece) {
        String t = VoiceControl.flat(piece);
        int letters = 0; for (int i = 0; i < t.length(); i++) if (Character.isLetter(t.charAt(i))) letters++;
        if (letters < 3 || APP_SPEECH.matcher(t).find()) return false;
        return OWNER_END.matcher(t).find() || VoiceFast.match(piece) != null || VoiceControl.namesMode(piece) || modelMenu(piece);
    }

    private static final Pattern END_GUIDANCE = Pattern.compile("^(?:네이버지도|네이버|티맵|카카오내비|카카오맵|구글지도|지도)?(?:내비게이션|네비게이션|내비|네비|길안내|경로안내|길찾기|안내)(?:를|을|은|는|좀|이제)?"
        + "(?:종료|종료해|꺼|끄자|끝내|끝내자|취소|취소해|그만|그만해|중지|중지해|멈춰|닫아|안해도돼)$");
    /** "내비게이션 종료해 줘", "길안내 꺼 줘", "안내 그만": the owner ends the road guidance (the app's own "안내를 종료합니다" is not this). */
    public static boolean endsGuidance(String words) {
        String t = bare(words);
        return !t.isEmpty() && t.length() <= 18 && END_GUIDANCE.matcher(t).matches();
    }
    /** Whether the words say what to end: the guidance, the navigation, a map app ("이제 끝내자", "꺼 줘" say nothing). */
    public static boolean namesGuidance(String words) { return GUIDANCE_NAMED.matcher(VoiceControl.flat(words)).find(); }
    private static final Pattern GUIDANCE_NAMED = Pattern.compile("내비|네비|길안내|경로안내|길찾기|안내|지도|티맵|tmap|카카오맵|맵");
    private static final Pattern BARE_OFF = Pattern.compile("^(?:이제|그냥|이거|그거)?(?:종료|종료해|꺼|끄자|끝|끝내|끝내자|닫아|취소|취소해)$");
    /** A bare "종료해 줘", "꺼 줘", "닫아 줘" that names nothing: what it ends is what runs (the guidance, the music), never the mode by itself. */
    public static boolean bareOff(String words) { return BARE_OFF.matcher(bare(words)).matches(); }

    // ── "<saved place>(으)로 가자" ────────────────────────────────────────────────

    // An order only: 가자, 가 줘, 가 주세요, 출발하자, 안내(해 줘), 데려다 줘. Not one's own going or a question ("집에 갈래?",
    // "이제 집에 갈게", "집에 가 보자", "회사 출발해": a passenger, a hands-free call, FM radio), and never with a question mark.
    private static final Pattern GO = Pattern.compile("^(?:이제|그럼|자|우리)?\\s*(.{1,12}?)\\s*(?:으로|로|에|까지)?\\s*"
        + "(?:가자|가죠|갑시다|가\\s*줘|가\\s*주세요|출발하자|출발하죠|출발합시다|(?:길\\s*)?안내(?:\\s*해)?(?:\\s*(?:줘|주세요))?|데려다\\s*(?:줘|주세요))(?:요)?[.!。！]*$");
    /**
     * The saved place (내비게이션 → 자주 가는 곳) a whole-utterance "…(으)로 가자 / 가 줘 / 안내해 줘" names by one of its own
     * words; null when it names none ("바다로 가자", "집에 가고 싶어", "집으로 가자 손잡고") or is not an order ("집에 갈래?", "집에
     * 갈게", "집으로 출발"). "집으로 가자" three times in a row did nothing: the model took 가자 for talk to someone in the car.
     */
    public static SavedPlaces.Saved goes(String words, List<SavedPlaces.Saved> places) { return goes(words, places, false); }
    /**
     * playing: a song plays now. Then only the place word itself before the order counts; with nothing playing, one short word
     * before it is let go (2026-12-03 18:00 기록: 준 said "집 가자", the recognizer wrote "천천히 집 가자." and Gemini 디시전 took
     * it for talk, ignore 79%) unless it says whose place it is ("친구 집", "엄마네 집") or with whom ("너랑 집 가자").
     */
    public static SavedPlaces.Saved goes(String words, List<SavedPlaces.Saved> places, boolean playing) {
        String said = placeSaid(words, places, playing);
        return said.isEmpty() ? null : place(said, places);
    }
    private static SavedPlaces.Saved place(String said, List<SavedPlaces.Saved> places) {
        String key = SavedPlaces.key(said);
        if (key.isEmpty()) return null;
        for (SavedPlaces.Saved one : places) for (String w : one.words()) if (SavedPlaces.key(w).equals(key)) return one;
        return SavedPlaces.own(said) ? SavedPlaces.match(said, places) : null;
    }
    /** A word before a place that says whose it is or with whom one goes: never let go of ("친구 집", "엄마네 집", "너랑 집"). */
    private static final Pattern WHOSE = Pattern.compile("(?:의|네|님|씨|와|과|랑|하고|한테|도)$|^(?:친구|엄마|아빠|어머니|아버지|형|누나|오빠|언니|동생|할머니|할아버지|"
        + "이모|고모|삼촌|부모님|선생님|사장님|여친|남친|애인|와이프|남편|아내|딸|아들|너|니|내|제|그|저|이|새|옛|큰|작은|본|남의)$");
    /**
     * The words for the saved place a "…(으)로 가자" names ("" for none): all before the order, or with nothing playing that
     * without one short first word ("천천히 집" → "집"), so navigate gets the place, never "천천히 집" to search the map for.
     */
    /** A bare order to go with no place in it ("안내해 줘", "길안내 시작해", "가자", "출발", "데려다 줘"). */
    private static final Pattern BARE_GO = Pattern.compile("^(?:그럼|자|이제|빨리|얼른)?(?:길안내|경로안내|안내)(?:시작)?(?:해|해줘|해줘요|해주세요|줘|해요|시작해|시작해줘)?$"
        + "|^(?:그럼|자|이제|빨리|얼른)?(?:가자|가죠|갑시다|가줘|가줘요|출발|출발해|출발하자|출발하죠|출발합시다|출발해줘|데려다줘|데려다줘요)$");
    public static boolean bareGo(String words) { return BARE_GO.matcher(VoiceControl.flat(words)).matches(); }
    /**
     * The saved place a bare "안내해 줘" right after means: what one of the utterances just before, that nothing was done for,
     * named ("천천히 집 가자." ignored, then "안내해줘." ignored too: 2026-12-03 17:58), or "" for none. recent: those words, the
     * newest first (the service keeps only the last minute's).
     */
    public static String placeBefore(String words, List<String> recent, List<SavedPlaces.Saved> places, boolean playing) {
        if (recent == null || recent.isEmpty() || !bareGo(words)) return "";
        for (String r : recent) {
            if (r == null || r.isBlank()) continue;
            String said = placeSaid(r, places, playing);
            if (!said.isEmpty()) return said;
            // A place said alone, before the order came ("집으로." … "안내해 줘").
            String alone = r.strip().replaceAll("[.!?。！？]+$", "").strip();
            if (!alone.isEmpty() && alone.length() <= 12 && place(alone, places) != null) return alone.replaceAll("(?:으로|로|에|까지)$", "");
        }
        return "";
    }
    public static String placeSaid(String words, List<SavedPlaces.Saved> places, boolean playing) {
        if (words == null || places == null || places.isEmpty()) return "";
        String said = placeSaid(words);
        if (said.isEmpty()) return "";
        if (place(said, places) != null) return said;
        String[] w = said.split("\\s+");
        if (playing || w.length != 2 || w[0].length() > 4 || WHOSE.matcher(w[0]).find()) return "";
        return place(w[1], places) != null ? w[1] : "";
    }
    // ── a saved place the user did not say ─────────────────────────────────────────

    /** A place anyone goes to by its name (…역, 터미널, 공항, 시청, 병원 …): never one of the user's saved places by a likeness of sound. */
    private static final Pattern PUBLIC = Pattern.compile("(?:역|기차역|간이역|터미널|정류장|정류소|공항|항|시청|군청|구청|도청|주민센터|행정복지센터|병원|의원|보건소|공원|대학교|대학|"
        + "학교|시장|마트|백화점|아울렛|해수욕장|해변|휴게소|나들목|IC|ic|톨게이트|대교|성당|교회|도서관|박물관|미술관|경찰서|지구대|소방서|우체국|은행|호텔|리조트|"
        + "캠핑장|골프장|경기장|체육관|운동장|수목원|유원지|산|섬|항구|부두|댐|저수지|광장|타워|충전소|슈퍼차저|충전기|주유소|주차장)$");
    /** 퍼레 called at the start ("퍼레야, …"). */
    private static final Pattern CALLED = Pattern.compile("^(?:들)?퍼레(?:야|아)?[\\s,.!~]*");
    /**
     * Where to go when the brain chose a saved place (자주 가는 곳) for words that never say it (준: "사천역 간이역 가자를 사천집 가자로
     * 알아들어", 2026-12-03): the place the user named, when it is one anyone goes to by its name (…역, 터미널, 공항 …) and no word
     * of the saved place is in what was said; else destination as the brain gave it. "엄마네 가자" for 엄마집 (the brain's
     * reading of 준's own words) and "우리 집 가자" for 집 stay as they were.
     */
    public static String heardPlace(String destination, String heard, List<SavedPlaces.Saved> places) {
        SavedPlaces.Saved saved = destination == null ? null : SavedPlaces.match(destination, places);
        if (saved == null || heard == null || heard.isBlank()) return destination;
        String words = CALLED.matcher(heard.strip()).replaceFirst("").strip();
        if (SavedPlaces.says(words, saved)) return destination;
        String said = placeSaid(words);
        if (said.isEmpty()) said = publicWords(words);
        said = said.replaceAll("(?:으로|로|에|까지|쪽으로|쪽)$", "").strip();
        String flat = said.replaceAll("\\s+", "");
        if (flat.isEmpty() || SavedPlaces.own(said) || !PUBLIC.matcher(flat).find() && !publicWord(said)) return destination;
        return said;
    }
    private static boolean publicWord(String said) {
        for (String w : said.split("\\s+")) if (PUBLIC.matcher(w.replaceAll("(?:으로|로|에|까지)$", "")).find() && w.length() >= 2) return true;
        return false;
    }
    /** "사천역 간이역 가는 길 알려 줘" → "사천역 간이역": the first word that names a public place, with the next one when it does too. */
    private static String publicWords(String words) {
        String[] w = words.split("\\s+");
        for (int i = 0; i < w.length; i++) {
            String one = w[i].replaceAll("(?:으로|로|에|까지|에서)$", "");
            if (one.length() < 2 || !PUBLIC.matcher(one).find()) continue;
            if (i + 1 < w.length) { String next = w[i + 1].replaceAll("(?:으로|로|에|까지|에서)$", ""); if (next.length() >= 2 && PUBLIC.matcher(next).find()) return one + " " + next; }
            return one;
        }
        return "";
    }

    // ── a destination corrected right after guidance started ───────────────────────

    /** How long after this mode started guidance a place named alone is taken as where to go instead. */
    public static final long REROUTE_MS = 60_000;
    /** "아니", "거기 말고": a change of where to go said outright (then the new place need not look like the old one). */
    private static final Pattern NOT_THAT = Pattern.compile("^(?:아니|아니야|아니요|아뇨|아니고|아니라|그게\\s*아니라|(?:아니\\s*)?(?:거기|그거|그곳)\\s*말고)[,\\s]+");
    /** A word that makes the words a sentence (a passenger, the radio: "저기 휴게소 있다"), not a place named alone. */
    private static final Pattern SAID_AS_SENTENCE = Pattern.compile("(?:줘|줘요|주세요|해줘|해요|하자|했어|했네|가자|갈래|갈까|가요|있어|있다|있네|없어|없다|봐|봐요|네요|어요|아요|습니다|니다|이야|예요|에요|이다|거든|잖아|싶어|싶다|고파|고프다)$");
    /** A place with no name of its own ("저기 주유소", "다음 휴게소", "휴게소"): not a destination. */
    private static final Pattern NO_NAME = Pattern.compile("^(?:저기|여기|거기|저쪽|이쪽|그쪽|저|이|그|다음|앞|옆|근처|아까|무슨|어느|어떤|이번|저번|가까운|제일|첫|첫번째)*$");
    /**
     * Where to go instead when a place is named alone soon after this mode started guidance to one (sinceNav: ms since, -1 for
     * none; before: where it went): a misheard destination corrected (2026-12-05 18:45, music on, 준's voice: "진주보다 원래
     * 테슬라 충전소 안내해 줘" went to a misheard name, then "충주보다 아울렛 테슬라 충전소" was ignored, 디시전 58%, and "진주
     * 모다아울렛 슈퍼차저" took Nemotron Ultra 10 s). The words must end in a place anyone goes to by its name (…충전소, …슈퍼차저,
     * …역, …휴게소) with a name before it, and share two letters with where it went, unless they say it is not that ("아니,
     * …", "거기 말고 …"); "" for anything else: more than five words or 25 letters, a question, a sentence (…있다, …했어), a place
     * with no name ("저기 주유소"), over music in a voice not checked as the owner's.
     */
    public static String rerouted(String words, String before, long sinceNav, boolean playing, boolean owner) {
        if (words == null || sinceNav < 0 || sinceNav > REROUTE_MS || playing && !owner) return "";
        String t = CALLED.matcher(words.strip()).replaceFirst("").strip();
        if (t.contains("?") || t.contains("？")) return "";
        t = t.replaceAll("[.!。！~]+$", "").strip();
        Matcher not = NOT_THAT.matcher(t);
        boolean changed = not.lookingAt();
        if (changed) t = t.substring(not.end()).strip();
        t = t.replaceAll("(?:으로|로|에|까지|쪽으로|쪽)$", "").strip();
        if (t.isEmpty() || t.length() > 25) return "";
        String[] w = t.split("[\\s,]+");
        if (w.length > 5) return "";
        for (String one : w) if (SAID_AS_SENTENCE.matcher(one).find()) return "";
        String flat = t.replaceAll("[\\s,]+", "");
        Matcher end = PUBLIC.matcher(flat);
        if (!end.find()) return "";
        String name = flat.substring(0, end.start());
        if (name.length() < 2 || NO_NAME.matcher(name).matches()) return "";
        if (!changed && !sharesTwo(flat, before == null ? "" : before.replaceAll("[\\s,.]+", ""))) return "";
        return t;
    }
    private static boolean sharesTwo(String a, String b) {
        for (int i = 0; i + 2 <= a.length(); i++) if (b.contains(a.substring(i, i + 2))) return true;
        return false;
    }

    // ── a waiting question's yes ──────────────────────────────────────────────────

    // 준's "가져." (가 줘) after "홈 화면으로 갈까요?" went to the model as noise (2026-12-03 기록): the short ways of saying yes, as
    // the recognizer writes them, are a yes too; still only with nothing playing and no navigation voice (loneYes).
    private static final Pattern LONE_YES = Pattern.compile("^(?:응|응응|네|네네|예|그래|그래요|좋아|좋아요|오케이|ok|해|해줘|해줘요|가줘|가줘요|가져|가자|그렇게해|그렇게해줘)$");
    /**
     * A lone "응" · "네" · "예" (one letter: dropped as a recognizer's noise otherwise, so 준's own bare "응" never reached the
     * question that asks for it) answers a waiting question only in a quiet car: nothing plays and the navigation voice was
     * not speaking. On music the same letter is the recognizers' commonest artefact (an ad-lib "예~", an invented "네."), and
     * "어" · "엉" · "웅" are never taken alone; there the yes is longer ("응 해 줘", "그래": VoiceControl.confirmQuestion says so).
     */
    public static boolean loneYes(String raw, boolean playing, boolean navVoice) {
        if (raw == null || playing || navVoice || raw.strip().endsWith("?") || raw.strip().endsWith("？")) return false;
        return LONE_YES.matcher(VoiceControl.flat(raw)).matches();
    }

    // ── what the phone decides by itself, in order ───────────────────────────────

    /**
     * What the phone decides for an utterance before any model. kind: "" (the model judges), "menu" (the mode's model menu),
     * "command:STOP" · "command:TO_VOICE" · "command:TO_CONTROL" (the mode itself), "model" (a model named: SpokenModels), "do"
     * (act at once, with the bubble's line say: "" leaves it to the phone's own words) or "ask" (act after a spoken yes).
     */
    public record Local(String kind, JSONObject act, String say) {
        static final Local NONE = new Local("", null, "");
        public boolean none() { return kind.isEmpty(); }
    }
    private static Local of(String kind, String say, Object... act) { return new Local(kind, Jsons.obj(act), say); }
    /**
     * The order 음성조작 모드 reads an utterance in (VoiceControlService.decide; tools/voice_control_eval.py renders the same):
     * the model menu, the mode's own words (a bare 종료 not the mode's while something runs), a model named, the end of road
     * guidance (an order only while the navigation voice speaks), a bare "종료해 줘" while only guidance runs (asked: nothing in it says what), the fast commands (VoiceFast: none
     * while the navigation voice was speaking), a saved place to go to (asked while music or another guidance runs), an app to
     * open by its name. words: already cleaned (VoiceControl.clean) and without the navigation's sentences (withoutPrompts).
     * app: the one installed app a spoken name means (its label) or null, exact names only when the flag is set (a song plays).
     */
    // ── a website, not an app ───────────────────────────────────────────────────

    /** "<name> 들어가 · 열어 · 접속해 · 가 줘": a site's name and its verb, the name with its 사이트·홈페이지 word (cut off after). */
    private static final Pattern SITE_GO = Pattern.compile("^(?:저기|좀)?\\s*(.{1,30}?)\\s*(?:을|를|으로|로|에)?\\s*(?:좀\\s*)?(?:들어가|열어|접속해|접속|띄워|가)\\s*(?:줘|줘요|주세요|줄래|죠|자|봐|볼래)?[.!]?$");
    private static final Pattern SITE_WORD = Pattern.compile("\\s*(?:웹\\s*사이트|사이트|홈페이지|커뮤니티|커뮤)$");
    /** What makes a name a website: its own word, a community's gallery after a name ("특이점이 온다 갤러리"), DCInside, a web name. */
    private static final Pattern SITE = Pattern.compile("(?:사이트|홈페이지|커뮤니티|커뮤)$|\\S\\s+갤러리$|\\S갤$|디시|dc\\s*인사이드|dcinside|(?<!\\s)웹$|닷컴$|\\.(?:com|net|kr|org)$", Pattern.CASE_INSENSITIVE);
    /** A gallery that is the phone's or this app's own pictures, never a website. */
    private static final Pattern OWN_GALLERY = Pattern.compile("(?:내|사진|휴대폰|핸드폰|폰|삼성|갤럭시|구글|들퍼레|앱)\\s*갤러리$");
    /**
     * The website a whole "<site> 들어가 줘" names, for a web search ("특이점이 온다 갤러리 들어가죠", "루리웹 들어가 줘", "특갤 사이트
     * 열어 줘"); "" when the words name no website. 2026-12-03's 기록: those went to the phone's 갤러리 app ("갤러리 열게요") or were
     * ignored. Asked after the installed apps (local): an app with that name opens instead.
     */
    public static String site(String words) { Site s = siteSaid(words); return s == null ? "" : s.name(); }
    /** A website said: its name, and the browser said with it (its package, "" for the phone's own). */
    public record Site(String name, String browser) {}
    /** A browser named first: "크롬에서 …", "삼성 인터넷으로 …", "크롬 열고 …", "크롬 켜서 …". */
    private static final Pattern IN_BROWSER = Pattern.compile("^(구글\\s*크롬|크롬|chrome|삼성\\s*인터넷|인터넷|네이버\\s*웨일|웨일|파이어폭스|firefox|엣지|edge|오페라)\\s*(?:에서|으로|로|\\s열고|\\s켜고|\\s켜서|\\s열어서)\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    /** What 준 added to say it should really be gone into (11:28 "… 접속만 하지 말고 엔터 쳐서 들어가죠"): not part of the name. */
    private static final Pattern GO_IN = Pattern.compile("\\s*(?:(?:접속|검색)만\\s*하지\\s*말고|엔터\\s*(?:를\\s*)?(?:쳐서|치고|눌러서|누르고)|바로|직접)\\s*");
    /**
     * The website a whole "<site> 들어가 줘" names ("특이점이 온다 갤러리 들어가죠", "루리웹 들어가 줘", "특갤 사이트 열어 줘"), and the
     * browser said before it ("크롬에서 특이점이 온다 갤러리 들어가죠": 2026-12-06 11:27, 디시전 opened only Chrome); null when the
     * words name no website. With a browser named, any name is a site; else it needs a site's word (SITE). 2026-12-03's 기록:
     * such words went to the phone's 갤러리 app or were ignored. Asked after the installed apps (local): an app opens instead.
     */
    public static Site siteSaid(String words) {
        if (words == null) return null;
        String w = GO_IN.matcher(words.strip()).replaceAll(" ").strip();
        String browser = "";
        Matcher b = IN_BROWSER.matcher(w);
        if (b.matches()) { browser = WebSites.browser(b.group(1)); w = b.group(2).strip(); }
        Matcher m = SITE_GO.matcher(w);
        if (!m.matches()) return null;
        String name = m.group(1).strip();
        if (name.isEmpty() || MORE.matcher(name).find() || OWN_GALLERY.matcher(name).find() || browser.isEmpty() && !SITE.matcher(name).find()) return null;
        String query = SITE_WORD.matcher(name).replaceFirst("").strip();
        return query.isEmpty() ? null : new Site(query, browser);
    }

    private static final Pattern SITE_THEN = Pattern.compile("^(.{1,40}?)\\s*(?:사이트|홈페이지)(?:에|로)?\\s*(?:가서|들어가서|열고|접속해서)\\s+(.+)$");
    /** A named browser and a known site before a further instruction. The remaining goal stays in the phone agent. */
    public static JSONObject initialSiteAction(String words) {
        if (words == null) return null;
        Matcher browser = IN_BROWSER.matcher(words.strip());
        if (!browser.matches()) return null;
        Matcher visit = SITE_THEN.matcher(browser.group(2));
        if (!visit.matches()) return null;
        String url = WebSites.exact(visit.group(1));
        return url.isEmpty() ? null : Jsons.obj("action", "open_url", "url", url, "app", WebSites.browser(browser.group(1)));
    }

    // ── a YouTube channel, and its newest video ──────────────────────────────────

    /** "<이름> 채널 가죠 · 들어가 줘 · 열어 줘 · 보여 줘 · 틀어 줘", maybe after "유튜브에서". */
    private static final Pattern CHANNEL = Pattern.compile("^(?:유튜브\\s*(?:에서|으로|로)?\\s+)?(.{1,24}?)\\s*(?:유튜브\\s*)?채널\\s*(?:에|으로|로|을|를)?\\s*(?:좀\\s*)?"
        + "(?:가죠|가자|갑시다|가\\s*줘|가\\s*주세요|들어가\\s*(?:줘|줘요|주세요|죠|자)?|들어갑시다|열어\\s*(?:줘|줘요|주세요)?|보여\\s*(?:줘|줘요|주세요)?|틀어\\s*(?:줘|줘요|주세요)?|띄워\\s*(?:줘|줘요|주세요)?)[.!。]*$");
    /**
     * The channel a whole "<이름> 채널 가죠" names (2026-12-06 11:32 기록, YouTube in front: "백원자 채널 가죠." and "배그원자 채널
     * 들어가 줘." were both ignored by 디시전, "유튜브에서 백원자 채널 들어가 줘." took a phone job of 23 seconds); "" for none.
     */
    public static String channelSaid(String words) {
        Matcher m = words == null ? null : CHANNEL.matcher(words.strip());
        if (m == null || !m.matches()) return "";
        String name = m.group(1).strip();
        return name.length() < 2 || MORE.matcher(name).find() || VAGUE_CHANNEL.matcher(name).matches() ? "" : name;
    }
    private static final Pattern VAGUE_CHANNEL = Pattern.compile("(?:이|그|저|내|우리|구독|구독한|다른|다음|이전)\\s*(?:거|것)?");
    /** "최신 영상 재생해 줘", "여기서 최신 영상 틀어 줘", "새 영상 보여 줘", "제일 최근 영상 틀어 줘". */
    private static final Pattern LATEST = Pattern.compile("^(?:여기서|거기서|이\\s*채널에서|그\\s*채널\\s*(?:에서|의)?)?\\s*(?:제일|가장)?\\s*(?:최신|최근|새|마지막)\\s*(?:영상|동영상|거|업로드)\\s*(?:을|를|좀)?\\s*"
        + "(?:재생해|틀어|보여|켜|열어)\\s*(?:줘|줘요|주세요|봐|줄래)?[.!。]*$");
    /** Whether the words ask for the newest video of the channel just opened. */
    public static boolean latestSaid(String words) { return words != null && LATEST.matcher(words.strip()).matches(); }

    // ── a search in the app in front ──────────────────────────────────────────────

    /** "<무엇> 검색해 줘 · 찾아 줘", short. */
    private static final Pattern SEARCH_ORDER = Pattern.compile("^(.{1,30}?)\\s*(?:을|를)?\\s*(?:좀\\s*)?(?:검색해|검색|찾아)\\s*(?:줘|줘요|주세요|봐|봐요|줄래|줄래요|죠|자)?[.!。]*$");
    /** What is looked up rather than looked for in an app (날씨, 뉴스, 주가 …): the main chat's, as before. */
    private static final Pattern INFO = Pattern.compile("날씨|뉴스|주가|시세|환율|뜻|의미|몇\\s*시|결과|점수|소식|어때|얼마|왜|방법|하는\\s*법|누구|뭐|언제|어디");
    /**
     * The thing to search for in the app in front ("5080 컴퓨터 검색해 줘." with 쿠팡 in front, 2026-12-06 11:36: 디시전 ask_ai 68%,
     * the main chat searched the web and briefed shop prices a minute later; then "쿠팡에서 5080 컴퓨터 검색해 줘." did it); ""
     * when the words are not such an order or ask for news, weather or a meaning (looked up, not searched in an app).
     */
    public static String searchSaid(String words) {
        Matcher m = words == null ? null : SEARCH_ORDER.matcher(words.strip());
        if (m == null || !m.matches()) return "";
        String what = m.group(1).strip();
        return what.length() < 2 || INFO.matcher(what).find() || MORE.matcher(what).find() ? "" : what;
    }

    // ── an app to close, not to open ─────────────────────────────────────────────

    /** Words that close or keep shut ("네이버 지도 꺼 줘", "갤러리 열지 마", "종료해", "닫아"); and the ones that open. */
    private static final Pattern CLOSE = Pattern.compile("꺼|끄|닫아|닫|종료|열지\\s*마|켜지\\s*마|그만"), OPENS = Pattern.compile("열어|들어가|실행|띄워|켜(?!지)");
    /** Whether the words say to close (and nothing says to open). */
    public static boolean closes(String words) { return words != null && CLOSE.matcher(words).find() && !OPENS.matcher(words).find(); }
    /**
     * The act as the words meant it: an app opened on words that say to close it is closed instead (2026-12-03 기록: "네이버 지도 꺼
     * 줘" → 디시전 open 66% → "네이버지도 열게요"). close_app only stops the sound and leaves for the home screen, so taking it is safe.
     * Anything else is the act unchanged.
     */
    public static JSONObject meant(JSONObject act, String words) {
        // The screen held in landscape on words that say full screen and no direction (디시전 rotate_landscape 83%, 89% for "유튜브
        // 화면 전체 크기로 해 줘"): the video in front fills the screen instead.
        if (act != null && "rotation".equals(act.optString("tool")) && fullScreenWords(words)) return Jsons.obj("act", "do", "tool", "video_fullscreen", "on", true);
        // An app closed on words that only put its window away (2026-12-03 01:37 기록: "창을 최소화해 줘" 92%, "창을 내려서
        // 백그라운드로 …" 64%, "유튜브 뮤직 창을 내려줘" → close_app, which stops the music): the home screen, the sound left playing.
        if (act != null && "close_app".equals(act.optString("tool")) && awayOnly(words)) return Jsons.obj("act", "do", "tool", "phone_key", "key", "home");
        // A destination with the words before it (placeOnly): the place alone, said back and searched for as that.
        if (act != null && "navigate".equals(act.optString("tool"))) {
            String to = act.optString("destination"), place = placeOnly(to);
            if (!place.equals(to)) { JSONObject fixed = Jsons.copy(act); Jsons.put(fixed, "destination", place); return fixed; }
        }
        // Closing with no app on words that name it (2026-12-06 11:34 기록: "유튜브 꺼져." → 디시전 close_app 87% with no app → "지금
        // 앱을 닫을까요? ‘응 해 줘’ 하면 할게요", 준: "응 해줘가 안 뜨게 해줘"): the app said.
        if (act != null && "close_app".equals(act.optString("tool")) && act.optString("app").isBlank() && !shuts(words).isEmpty())
            return Jsons.obj("act", "do", "tool", "close_app", "app", shuts(words));
        if (act == null || !"open_app".equals(act.optString("tool")) || !closes(words)) return act;
        return Jsons.obj("act", "do", "tool", "close_app", "app", act.optString("app"));
    }
    /** "창 최소화", "창을 내려", "백그라운드로", "홈으로 보내" and nothing that closes (꺼·닫·종료·그만); never the notification shade. */
    private static final Pattern AWAY = Pattern.compile("최소화|백그라운드|창\\s*(?:을|를)?\\s*(?:좀\\s*)?(?:내려|숨겨|치워)|홈\\s*으로\\s*(?:보내|내려)"), PUT_AWAY_NOT = Pattern.compile("꺼|끄|닫|종료|그만|없애");
    public static boolean awayOnly(String words) {
        String w = words == null ? "" : words;
        return AWAY.matcher(w).find() && !PUT_AWAY_NOT.matcher(w).find() && !w.contains("알림");
    }
    private static final Pattern NAMES_HOME = Pattern.compile("홈|바탕화면|메인화면|첫화면"), NAMES_BACK = Pattern.compile("뒤로|이전화면|전화면|백버튼"),
        NAMES_RECENTS = Pattern.compile("최근앱|최근실행|최근에쓴|최근화면|실행중인앱|멀티태스킹|앱전환"), NAMES_NOTICES = Pattern.compile("알림창|알림패널|알림센터|상태바|상단바"),
        NAMES_SHOT = Pattern.compile("캡처|캡쳐|캡춰|스크린샷|스샷|화면찍"),
        NAMES_TURN = Pattern.compile("가로|세로|회전|방향|눕혀|세워"), NAMES_FULL = Pattern.compile(FULL_WORDS + "|원래화면|작은화면|크게");
    /**
     * Whether the words name what the act does, verb or not: the key's own name ("홈 화면", "뒤로", "최근 앱", "알림창"; the home
     * screen also for "창 내려 줘", "백그라운드로"), the direction ("가로", "세로", "회전"), full screen ("전체 화면", "크게"), or
     * the label of what a tap presses. A model's key picked for words that name none of these is its guess at noise.
     */
    public static boolean namesAct(JSONObject act, String words) {
        if (act == null) return false;
        String t = VoiceControl.flat(words);
        if (t.isEmpty()) return false;
        return switch (act.optString("tool")) {
            case "phone_key" -> switch (act.optString("key")) {
                case "back" -> NAMES_BACK.matcher(t).find();
                case "recents" -> NAMES_RECENTS.matcher(t).find();
                case "notifications" -> NAMES_NOTICES.matcher(t).find();
                case "screenshot" -> NAMES_SHOT.matcher(t).find();
                default -> NAMES_HOME.matcher(t).find() || awayOnly(words);
            };
            case "rotation" -> NAMES_TURN.matcher(t).find();
            case "video_fullscreen" -> NAMES_FULL.matcher(t).find();
            case "tap" -> { String label = VoiceControl.flat(act.optString("label")); yield label.length() >= 1 && t.contains(label); }
            default -> false;
        };
    }
    private static final Pattern FULL_SAID = Pattern.compile(FULL_WORDS), TURN_SAID = Pattern.compile("가로|세로|회전|돌려|눕혀|방향");
    /** Whether the words ask for full screen and say nothing of the screen's direction. */
    public static boolean fullScreenWords(String words) {
        String t = VoiceControl.flat(words);
        return FULL_SAID.matcher(t).find() && !TURN_SAID.matcher(t).find();
    }

    public static Local local(String words, boolean navVoice, boolean playing, boolean navigating, List<SavedPlaces.Saved> places, BiFunction<String, Boolean, String> app) {
        return local(words, navVoice, playing, navigating, places, app, List.of());
    }
    /** recent: what was heard in the last minute that nothing was done for, the newest first (placeBefore). */
    public static Local local(String words, boolean navVoice, boolean playing, boolean navigating, List<SavedPlaces.Saved> places, BiFunction<String, Boolean, String> app, List<String> recent) {
        return local(words, navVoice, playing, navigating, places, app, recent, false);
    }
    public static Local local(String words, boolean navVoice, boolean playing, boolean navigating, List<SavedPlaces.Saved> places,
                              BiFunction<String, Boolean, String> app, List<String> recent, boolean lpVisible) {
        return local(words, navVoice, playing, navigating, places, app, recent, lpVisible, false);
    }
    public static Local local(String words, boolean navVoice, boolean playing, boolean navigating, List<SavedPlaces.Saved> places,
                              BiFunction<String, Boolean, String> app, List<String> recent, boolean lpVisible, boolean allowBareMode) {
        if (words == null || words.isBlank()) return Local.NONE;
        if (modelMenu(words)) return new Local("menu", null, "");
        VoiceControl.Command command = VoiceControl.command(words, navVoice || playing || navigating, allowBareMode);
        if (command != VoiceControl.Command.NONE) return new Local("command:" + command.name(), null, "");
        if (SpokenModels.asked(words)) return new Local("model", null, "");
        // While the navigation voice was speaking, only an order ("…종료해 줘"); its own "안내를 종료(합니다)" cut short is the model's.
        if (endsGuidance(words) && (!navVoice || ordered(words))) return of("do", "", "tool", "navigate_end");
        if (navigating && !navVoice && VoiceControl.flat(words).matches("(?:내비|네비)동료해(?:줘|주세요)"))
            return of("ask", "", "tool", "navigate_end");
        if (navigating && !playing && bareOff(words)) return of("ask", "", "tool", "navigate_end");
        VoiceFast.Hit fast = VoiceFast.match(words, navVoice);
        if (fast != null) return new Local("do", fast.act(), fast.say());
        if (navVoice) return Local.NONE;
        // 개발자 옵션의 '최소 너비' (준: "그걸 음성조작으로 키우고 줄이게 할 수 있나?"): "최소 너비 키워 줘", "600으로 해 줘", "원래대로".
        SmallestWidth.Ask width = SmallestWidth.read(words);
        if (width != null) return of("do", "", "tool", "screen_width", "how", width.how(), "value", width.value());
        // A settings screen of the phone named ("개발자 옵션 열어줘", "디스플레이 설정 들어가 줘"): opened (2026-12-08 21:50, ignored).
        String panel = settingsPage(words);
        if (!panel.isEmpty()) return of("do", "", "tool", "settings", "panel", panel);
        // Two apps side by side ("트레이딩뷰와 네이버 지도를 화면 분할로 띄워 줘"; one: beside the app in front), each an installed app.
        List<String> split = app == null ? List.of() : splitSaid(words);
        if (!split.isEmpty()) {
            org.json.JSONArray labels = new org.json.JSONArray();
            for (String name : split) { String label = app.apply(name, playing); if (label == null || label.isBlank()) { labels = null; break; } labels.put(label); }
            if (labels != null && (labels.length() == 1 || !labels.optString(0).equals(labels.optString(1))))
                return of("do", "", "tool", "split_screen", "apps", labels);
        }
        // A saved place to go to: at once, over music or another guidance too (준: "응하라고 하는게 흐름을 끊고 진행이 안돼": "집으로
        // 안내할까요? ‘응’ 하면 할게요" on a drive, where the navigation voice kept a lone 응 from being heard). Said wrongly, "길안내 꺼 줘".
        String to = placeSaid(words, places, playing);
        if (to.isEmpty()) to = placeBefore(words, recent, places, playing);
        if (!to.isEmpty()) return of("do", "", "tool", "navigate", "destination", to);
        String browser = opensOwnBrowser(words, playing);
        if (!browser.isEmpty()) return of("do", "AI 브라우저 열었어요", "tool", "open_app", "app", browser);
        String deck = SelfControl.lpDeck(words);
        if (!deck.isEmpty()) return of("do", "tape".equals(deck) ? "카세트 모드로 바꿨어요" : "LP 턴테이블 모드로 바꿨어요", "tool", "lp_deck", "deck", deck);
        if (SelfControl.lpResume(words, lpVisible)) return of("do", "다시 틀었어요", "tool", "media", "command", "play");
        if (lpPage(words)) return of("do", "LP 페이지로 넘겼어요", "tool", "home_page", "page", "LP");
        String page = homePage(words, homePages.get());
        if (!page.isEmpty()) return of("do", "‘" + page + "’ 페이지로 넘겼어요", "tool", "home_page", "page", page);
        String song = lpSong(words, lpVisible);
        if (!song.isEmpty()) return of("do", "", "tool", "lp_song", "query", song);
        if (AppNavigation.namesOwnBrowser(words)) {
            String tabName = BrowserSpoken.switchTab(words);
            if (!tabName.isEmpty()) return of("do", "AI 브라우저에서 ‘" + tabName + "’ 탭을 열게요", "tool", "browser_tab", "tab", tabName);
        }
        SelfControl.Destination own = SelfControl.openSaid(words, playing);
        if (own != null) return of("do", own.label() + " 열었어요", "tool", "self_open", "screen", own.id());
        // "<앱> 끄고 홈 화면으로 가줘": closeApp already stops the app's sound and returns to home.
        Matcher shutHome = SHUT_AND_HOME.matcher(words.strip());
        if (shutHome.matches() && app != null) {
            String target = shutHome.group(1).strip();
            String label = app.apply(target, false);
            if (label != null && !label.isBlank()) return of("do", label + " 끄고 홈으로 갔어요", "tool", "close_app", "app", label);
            return of("do", "홈 화면으로 갔어요", "tool", "phone_key", "key", "home");
        }
        // A site in a browser said by name ("크롬에서 특이점이 온다 갤러리 들어가죠"): that site in that browser, never the browser alone.
        Site site = siteSaid(words);
        if (site != null && !site.browser().isEmpty()) return siteAct(site);
        // A YouTube channel by its name: opened in YouTube (BuddyActs finds it), not ignored as talk.
        String channel = channelSaid(words);
        if (!channel.isEmpty()) return of("do", "", "tool", "youtube_channel", "name", channel);
        String named = opens(words);
        if (!named.isEmpty() && app != null) {
            String label = app.apply(named, playing);
            if (label != null && !label.isBlank()) return of("do", label + " 열었어요", "tool", "open_app", "app", label);
        }
        // Not while guidance runs: "네이버 지도 꺼 줘" may mean the guidance, and the model has navigate_end then.
        String shut = navigating ? "" : shuts(words);
        if (!shut.isEmpty() && app != null) {
            // Its exact name only: a name that only sounds like an app's ("화면 꺼 줘") is the model's to hear. Said with its
            // particle ("유튜브는 꺼 줘", 2026-12-05 01:29: no app "유튜브는", 디시전 close_app with no app, "지금 앱을 닫을까요?"): the name before it.
            String label = app.apply(shut, true);
            if ((label == null || label.isBlank()) && shut.matches(".+?(?:은|는|도)$")) label = app.apply(shut.substring(0, shut.length() - 1).strip(), true);
            if (label != null && !label.isBlank()) return of("do", label + " 껐어요", "tool", "close_app", "app", label);
        }
        // A website by its name: the site itself (WebSites: a known address, else the first result for the name).
        if (site != null) return siteAct(site);
        return Local.NONE;
    }
    /** The act that opens a site said (open_url with its name and browser), and what is said of it. */
    private static Local siteAct(Site site) {
        String url = WebSites.url(site.name()), in = WebSites.browserName(site.browser());
        String say = (in.isEmpty() ? "" : in + "에서 ") + "‘" + site.name() + "’ 열었어요" + (WebSites.searched(url) ? " · 첫 검색 결과" : "");
        return of("do", say, "tool", "open_url", "url", url, "site", site.name(), "browser", site.browser());
    }

    // ── a destination without what came before it ──────────────────────────────────

    /** The guidance ended first ("안내 종료하고 …", "내비 끄고 …", "지금 안내 그만하고 …"): an order about the guidance, not the place. */
    private static final Pattern ENDED_FIRST = Pattern.compile("^(?:지금|현재|그)?\\s*(?:길\\s*)?(?:안내|내비게이션|네비게이션|내비|네비|경로|길찾기)\\s*(?:를|을|는|은)?\\s*"
        + "(?:종료|끄|꺼|그만|중지|취소|멈추|멈춰|끝내|끝)[가-힣]*(?:\\s+(?:버리|두|놓)[가-힣]*)?\\s+");
    /** "X 말고 Y" (the place before 말고 is not it), and fillers that lead a correction (아니, 그럼, 다시, 이번엔). */
    private static final Pattern NOT_THIS_PLACE = Pattern.compile("^.{1,30}?\\s*(?:말고|대신에|대신|아니고|아니라)\\s*,?\\s+"),
        FILLER = Pattern.compile("^(?:아니|아니야|아냐|그럼|그러면|다시|이번엔|이번에는|자)\\s*,?\\s+");
    /**
     * The place in a destination a model or 디시전 cut out with what was said before it (2026-12-06 11:30 기록: "안내 종료하고 부산
     * 정관 소두방공원으로 안내해 줘" → 디시전 navigate to ‘안내 종료하고 부산 정관 소두방공원’, said back as such and searched for): the
     * guidance ended first, "X 말고 Y" and a leading 아니·다시 taken off. The destination as given when nothing would be left.
     */
    public static String placeOnly(String destination) {
        if (destination == null) return "";
        String d = destination.strip();
        for (int i = 0; i < 4; i++) {
            String next = d;
            for (Pattern p : new Pattern[]{ENDED_FIRST, NOT_THIS_PLACE, FILLER}) next = p.matcher(next).replaceFirst("").strip();
            next = saidAgain(next);
            if (next.equals(d) || next.isEmpty()) break;
            d = next;
        }
        return d;
    }
    /**
     * A place said again after a comma, its end once more (2026-12-06 16:34: "진주 모다 아울렛 테슬라 충전소로, 충전소로 안내해 줘" →
     * 디시전 navigate to ‘…충전소로, 충전소’, searched as such): the first saying, and its 로 taken off when what is left ends in a
     * place anyone goes to by name (…충전소, …역; a road's 로 as 세종대로 stays). The destination as given otherwise.
     */
    static String saidAgain(String d) {
        int comma = Math.max(d.lastIndexOf(','), d.lastIndexOf('，'));
        if (comma <= 0 || comma >= d.length() - 1) return d;
        String head = d.substring(0, comma).strip(), tail = d.substring(comma + 1).strip();
        String h = TO.matcher(head).replaceFirst(""), t = TO.matcher(tail).replaceFirst("");
        String hs = h.replaceAll("\\s+", ""), ts = t.replaceAll("\\s+", "");
        if (ts.length() >= 2 && hs.endsWith(ts) && PUBLIC.matcher(hs).find()) return h.strip();
        String raw = head.replaceAll("\\s+", ""), again = tail.replaceAll("\\s+", "");
        return again.length() >= 2 && raw.endsWith(again) ? head : d;
    }
    private static final Pattern TO = Pattern.compile("(?:으로|로|에|까지)$");
    /**
     * The app an order begins with ("트레이딩뷰 열어서 일봉으로 바꿔줘", "카톡에서 엄마 찾아 줘"): its first two words, the first word
     * as said and without its particle (에서·에·을·를·으로·로·은·는·이·가). Only names of installed apps count (BuddyActs.installedApp).
     */
    public static List<String> appsLed(String words) {
        List<String> out = new ArrayList<>();
        if (words == null) return out;
        String[] w = words.strip().replaceAll("[.,!?。，！？]", " ").strip().split("\\s+");
        if (w.length < 2) return out;
        if (w.length >= 3) out.add(w[0] + " " + LED.matcher(w[1]).replaceFirst(""));
        out.add(w[0]);
        out.add(LED.matcher(w[0]).replaceFirst(""));
        out.removeIf(String::isBlank);
        return new ArrayList<>(new java.util.LinkedHashSet<>(out));
    }
    private static final Pattern LED = Pattern.compile("(?:에서|에|을|를|으로|로|은|는|이|가)$");

    /**
     * The phone's settings screen the words open (DeviceActions' panel names): 개발자 옵션 · 개발자 모드 by its name alone, the
     * others with 설정 said ("디스플레이 설정 열어 줘", "블루투스 설정 들어가 줘": a bare "블루투스 켜 줘" is a switch, not a screen).
     * Only an order to open, go in or show; "" otherwise.
     */
    public static String settingsPage(String words) {
        if (words == null || words.isBlank()) return "";
        String f = VoiceControl.flat(words).replaceAll("[?？]+$", "");
        if (!SETTINGS_VERB.matcher(f).find() || SETTINGS_ASKED.matcher(f).find()) return "";
        if (f.matches(".*개발자(?:옵션|모드|설정|메뉴|화면).*")) return "developer";
        java.util.regex.Matcher m = SETTINGS_NAMED.matcher(f);
        if (!m.find()) return "";
        String name = m.group(1);
        for (String[] p : SETTINGS_PANELS) if (name.matches(p[0])) return p[1];
        return "";
    }
    private static final Pattern SETTINGS_VERB = Pattern.compile("(?:열어|들어가|띄워|보여)(?:봐|볼래|보자)?(?:줘|줘요|주세요|줄래|줄래요|죠|자|라|요)?$|가(?:줘|줘요|주세요|줄래|죠|자)$");
    private static final Pattern SETTINGS_ASKED = Pattern.compile("어떻게|어디|뭐야|있어$|돼$|되나");
    private static final Pattern SETTINGS_NAMED = Pattern.compile("(디스플레이|화면|블루투스|와이파이|wifi|와이파이|소리|사운드|알림|배터리|절전|위치|gps|날짜|시간|언어|키보드|애플리케이션|앱|데이터|비행기모드|방해금지|nfc)(?:설정|세팅)");
    private static final String[][] SETTINGS_PANELS = {{"디스플레이|화면", "display"}, {"블루투스", "bluetooth"}, {"와이파이|wifi", "wifi"},
        {"소리|사운드", "sound"}, {"알림", "notifications"}, {"배터리|절전", "battery"}, {"위치|gps", "location"}, {"날짜|시간", "date"},
        {"언어", "language"}, {"키보드", "keyboard"}, {"애플리케이션|앱", "apps"}, {"데이터", "data"}, {"비행기모드", "airplane"},
        {"방해금지", "dnd"}, {"nfc", "nfc"}};

    /** The word said for the place in a "…로 가자" (what navigate gets as its destination). */
    public static String placeSaid(String words) {
        Matcher m = words == null ? null : GO.matcher(words.strip());
        return m != null && m.matches() ? m.group(1).strip() : "";
    }
}
