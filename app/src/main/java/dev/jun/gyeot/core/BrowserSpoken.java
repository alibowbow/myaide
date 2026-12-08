package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * The AI 브라우저's own short orders said whole (음성조작 with the browser in front: "새 탭 띄워 줘", "탭 닫아 줘", "새로고침해 줘",
 * "뒤로 가 줘", "아래로 내려 줘", "맨 위로"), done by the screen at once with no AI (준: "Ai브라우저 화면을 띄운상태인데 음성조작으로
 * 브라우저 자유자재 조작이 안돼": "현재 화면에 보이는 브라우저에서 탭을 하나 새로 띄워 줘" went to the main chat, which answered "지금
 * 보이는 브라우저에 새 탭을 직접 띄울 수는 없어요"). Only the whole utterance as one of these: anything more ("새 탭 띄우고 AI 타임스
 * 들어가 줘") is the browser AI's, which opens tabs, goes to sites, presses and reads. Plain Java (tools/VoiceControlRegression front1205).
 */
public final class BrowserSpoken {
    private BrowserSpoken() {}

    public enum Order { NEW_TAB, CLOSE_TAB, RELOAD, BACK, FORWARD, DOWN, UP, TOP, BOTTOM, PANEL_OPEN, PANEL_CLOSE }

    /** An order's ending: 줘, 주세요, 해 줘, 요, 죠, 자, 줄래, ㅂ시다 … or nothing ("새 탭"). */
    private static final String TAIL = "(해)?(줘|줘요|주세요|줄래|줄래요|봐|봐요|요|죠|자|라|ㅂ시다|줍시다|해요|서)?";
    /** Where it is said ("지금 화면에 보이는 브라우저에서", "AI 브라우저에서", "여기서"), dropped before reading the order. */
    private static final Pattern WHERE = Pattern.compile("^(아니|아니야|그럼)?(지금|현재|여기)?(화면에)?(보이는|떠있는|켜진|열린)?(이|이거|그)?(ai|에이아이|(?:들|델|덜|딜)(?:퍼|프|파|펴)(?:레|래|러)(?:앱)?(?:의)?)?(브라우저)?(에서|에|서)?");
    private static final Pattern NEW_TAB = Pattern.compile("^(새|새로운|빈)?탭(을|를|도|하나|한개|더|새로|좀)*(열어|열|띄워|띄우|만들어|추가해|추가|켜)" + TAIL + "$|^(새|새로운|빈)탭(하나)?$");
    private static final Pattern CLOSE_TAB = Pattern.compile("^(이|지금|현재|이번)?탭(을|를|은|좀)*(닫아|닫|꺼|닫기|없애|지워)" + TAIL + "$");
    private static final Pattern RELOAD = Pattern.compile("^(페이지|화면)?(을|를|좀)?(새로고침|새로고쳐|다시불러와|다시불러)" + TAIL + "$");
    private static final Pattern BACK = Pattern.compile("^(이전|전|앞)페이지(로|로가|로돌아가)" + TAIL + "$|^뒤로(가|가기|돌아가)" + TAIL + "$");
    private static final Pattern FORWARD = Pattern.compile("^앞으로(가|가기)" + TAIL + "$");
    private static final Pattern DOWN = Pattern.compile("^(좀|더|조금|쭉)?(아래로|밑으로|아래|밑)(로)?(좀|더|조금)?(내려|스크롤|넘겨|내리)" + TAIL + "$|^스크롤(좀)?(내려|다운|아래로)" + TAIL + "$|^(좀|더|조금)?내려" + TAIL + "$");
    private static final Pattern UP = Pattern.compile("^(좀|더|조금)?(위로|위)(좀|더|조금)?(올려|스크롤|올리)" + TAIL + "$|^스크롤(좀)?(올려|업|위로)" + TAIL + "$|^(좀|더|조금)?올려" + TAIL + "$");
    private static final Pattern TOP = Pattern.compile("^(페이지)?맨(위|처음|꼭대기)(로|까지)?(가|올려|올라가|스크롤)?" + TAIL + "$");
    private static final Pattern BOTTOM = Pattern.compile("^(페이지)?맨(아래|밑|끝)(으로|로|까지)?(가|내려|내려가|스크롤)?" + TAIL + "$");
    private static final Pattern PANEL_OPEN = Pattern.compile("^(ai|에이아이|브라우저)?(대화창|채팅창|채팅|대화|패널|사이드바|사이드패널)(을|를|좀)*(열어|열|띄워|보여|켜)" + TAIL + "$");
    private static final Pattern PANEL_CLOSE = Pattern.compile("^(ai|에이아이|브라우저)?(대화창|채팅창|채팅|대화|패널|사이드바|사이드패널)(을|를|좀)*(닫아|닫|꺼|숨겨|접어)" + TAIL + "$");
    private static final Pattern SWITCH_TAB = Pattern.compile("^(?:아니|아니야|그럼)?\\s*(?:(?:지금|현재|여기)\\s*)?(?:(?:ai|에이아이|들퍼레|들프레|들판|앱|인앱)\\s*브라우저\\s*(?:에서|에)\\s*)?(.{1,26}?)\\s*탭\\s*(?:으로|로|에|을|를)?\\s*(?:좀\\s*)?(?:가|가자|가죠|갈게|이동해|이동|들어가|들어가자|들어가죠|바꿔|바꾸|바꾸죠|전환해|전환|열어|켜|보여|띄워|눌러)\\s*(?:줘|줘요|주세요|줄래|줄래요|봐|라|죠|자|요|서)?[.!?。！？~]*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SWITCH_TAB_NOT = Pattern.compile("^(?:새|새로운|빈|이|지금|현재|이번|다른|옆|이전|다음)$");

    /** The order these words are as a whole, null for anything else (then the browser AI takes them). */
    public static Order of(String words) {
        if (words == null) return null;
        String t = words.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s.,!?~·…\"'“”‘’]+", "");
        if (t.isEmpty() || t.length() > 30) return null;
        if (PANEL_OPEN.matcher(t).matches()) return Order.PANEL_OPEN;
        if (PANEL_CLOSE.matcher(t).matches()) return Order.PANEL_CLOSE;
        String rest = WHERE.matcher(t).replaceFirst("");
        for (String s : rest.equals(t) ? new String[]{t} : new String[]{rest, t}) {
            if (s.isEmpty()) continue;
            if (PANEL_OPEN.matcher(s).matches()) return Order.PANEL_OPEN;
            if (PANEL_CLOSE.matcher(s).matches()) return Order.PANEL_CLOSE;
            if (NEW_TAB.matcher(s).matches()) return Order.NEW_TAB;
            if (CLOSE_TAB.matcher(s).matches()) return Order.CLOSE_TAB;
            if (RELOAD.matcher(s).matches()) return Order.RELOAD;
            if (BACK.matcher(s).matches()) return Order.BACK;
            if (FORWARD.matcher(s).matches()) return Order.FORWARD;
            if (TOP.matcher(s).matches()) return Order.TOP;
            if (BOTTOM.matcher(s).matches()) return Order.BOTTOM;
            if (DOWN.matcher(s).matches()) return Order.DOWN;
            if (UP.matcher(s).matches()) return Order.UP;
        }
        return null;
    }

    /** The tab name asked to switch to ("TradingView 탭으로 가줘", "AI 브라우저에서 트레이딩뷰 탭 들어가줘"); "" otherwise. */
    public static String switchTab(String words) {
        if (words == null || words.isBlank()) return "";
        if (of(words) != null) return "";
        java.util.regex.Matcher m = SWITCH_TAB.matcher(words.strip());
        if (!m.matches()) return "";
        String name = m.group(1).strip();
        String flat = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s.,!?~·…\"'“”‘’]+", "");
        if (flat.isEmpty() || SWITCH_TAB_NOT.matcher(flat).matches()) return "";
        return name;
    }

    /**
     * A site to go to, said whole with the AI 브라우저 in front ("새 탭에서 특이점이 온다 갤러리 들어가죠", "세트로 AI 타임스 들어가죠" —
     * 새 탭으로 as heard —, "루리웹 들어가 줘", "github.com 열어 줘"): its name, and whether a new tab was said (준: "Ai브라우저에서
     * 새탭 띄우는 것 사이트 들어가는 것은 직접할 수 있는 것임에도 물구하고 굳이 ai대화탭을 열어서 명령내림"). Without a new tab, only a
     * site the name surely is (a known one, its 사이트·홈페이지·갤러리 word, an address): "개념글 들어가죠" is a link of the page, the
     * browser AI's.
     */
    public record Go(String name, boolean newTab) {}
    private static final Pattern NEW_TAB_FIRST = Pattern.compile("^(?:(?:새|새로운|빈)\\s*탭\\s*(?:에서|으로|로|에|을\\s*열고|을\\s*열어서|열고|열어서|띄우고|띄워서|하나\\s*열고)|세트로|새트로|세탭으로|세\\s*탭으로|새탭에)\\s*(.+)$");
    private static final Pattern GO = Pattern.compile("^(?:저기|좀|그럼)?\\s*(.{1,32}?)\\s*(?:을|를|으로|로|에)?\\s*(?:좀\\s*)?(?:들어가|열어|접속해|접속|띄워|가|이동해)\\s*(?:줘|줘요|주세요|줄래|줄래요|죠|자|봐|볼래|요|라)?[.!。~]*$");
    private static final Pattern GO_SITE_WORD = Pattern.compile("(?:웹\\s*사이트|사이트|홈페이지|커뮤니티|커뮤)$");
    private static final Pattern GO_SITE = Pattern.compile("(?:사이트|홈페이지|커뮤니티|커뮤)$|\\S\\s+갤러리$|\\S갤$|닷컴$|^[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|net|org|kr|co\\.kr|io|ai|dev|app|tv|me|jp)(?:/\\S*)?$", Pattern.CASE_INSENSITIVE);
    /** Words in a name that make it a step of a page or more than one order: a post, a link, 그리고 … */
    private static final Pattern GO_NOT = Pattern.compile("하고|해서|그리고|다음에|말고|한테|에게|에서|(?:^|\\s)(?:첫\\s*번째|두\\s*번째|세\\s*번째|마지막|아래|위|뒤|앞|처음|여기|거기|저기|그거|이거|저거|그|이|저)(?:\\s|$)|(?:글|게시글|게시물|댓글|링크|버튼|목록|페이지|탭|로그인|메뉴|창)$");
    public static Go go(String words) {
        if (words == null || words.isBlank() || of(words) != null) return null;
        String w = words.strip().replaceAll("^(?:아니|아니야|그럼)[,\\s]+", "");
        boolean newTab = false;
        java.util.regex.Matcher first = NEW_TAB_FIRST.matcher(w);
        if (first.matches()) { newTab = true; w = first.group(1).strip(); }
        java.util.regex.Matcher m = GO.matcher(w);
        if (!m.matches()) return null;
        String name = m.group(1).strip();
        String bare = GO_SITE_WORD.matcher(name).replaceFirst("").strip();
        if (bare.isEmpty() || GO_NOT.matcher(bare).find()) return null;
        boolean surely = !WebSites.known(bare).isEmpty() || GO_SITE.matcher(name).find();
        if (!newTab && !surely) return null;
        return new Go(bare, newTab);
    }
    /** The address of a site said: the known one, an address as said, else the first result for the name (WebSites.ducky). */
    public static String address(Go g) {
        if (g == null) return "";
        String n = g.name().strip();
        if (n.matches("(?i)^[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}(?:/\\S*)?$")) return "https://" + n.toLowerCase(java.util.Locale.ROOT);
        return WebSites.url(n);
    }

    /** What the screen says it did (its toast; the bubble stays quiet over the screen that shows it). */
    public static String done(Order o) {
        if (o == null) return "";
        return switch (o) {
            case NEW_TAB -> "새 탭을 열었어요";
            case CLOSE_TAB -> "탭을 닫았어요";
            case RELOAD -> "새로고침했어요";
            case BACK -> "이전 페이지로 갔어요";
            case FORWARD -> "다음 페이지로 갔어요";
            case DOWN -> "아래로 내렸어요";
            case UP -> "위로 올렸어요";
            case TOP -> "맨 위로 갔어요";
            case BOTTOM -> "맨 아래로 갔어요";
            case PANEL_OPEN -> "AI 대화창을 열었어요";
            case PANEL_CLOSE -> "AI 대화창을 닫았어요";
        };
    }
}
