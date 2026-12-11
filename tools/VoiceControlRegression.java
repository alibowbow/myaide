package dev.jun.gyeot;

import dev.jun.gyeot.core.BrowserSpoken;
import dev.jun.gyeot.core.BrowserPagesRead;
import dev.jun.gyeot.core.PhoneTools;
import dev.jun.gyeot.core.ScreenPlaces;
import dev.jun.gyeot.core.SmallestWidth;
import dev.jun.gyeot.core.AppNavigation;
import dev.jun.gyeot.core.WebSites;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.DialCall;
import dev.jun.gyeot.core.GroqLimits;
import dev.jun.gyeot.core.Limits;
import dev.jun.gyeot.core.MicShare;
import dev.jun.gyeot.core.OwnerReach;
import static dev.jun.gyeot.core.Jsons.obj;
import dev.jun.gyeot.core.NimProtocol;
import dev.jun.gyeot.core.SelfControl;
import dev.jun.gyeot.core.VoiceDecision;
import dev.jun.gyeot.core.VoiceFast;
import dev.jun.gyeot.core.VideoScreen;
import dev.jun.gyeot.core.VoiceWords;
import dev.jun.gyeot.core.VoiceSteps;
import dev.jun.gyeot.core.SpeechGate;
import dev.jun.gyeot.core.SpokenModels;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.VoiceBrief;
import dev.jun.gyeot.core.WorkBook;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 음성조작 모드 (준: "음성조작 모드 만들어줘", "Llm은 똑똑하니까 다른 네비안내메세지나 노랫소리 같은 잡음은 알아서 거르기", "기본을
 * 음성조작 모드로", "음성조작모드에서 내가 세부 모델명을 지시해서 그걸로 모델도 바꿀 수 있게해줘"): the words that switch or end the
 * mode (and the commands that are not them), a model named by voice as recognizers write it, the recognizers' inventions on
 * music dropped, navigation prompts dropped before any model, the rules and input the model gets (what plays, navigation, the
 * ignore rules), the decision read from its answer (noise never an act), the edge handle's default, the speech-to-text order,
 * the voice gate, and the mode's default AI (free or subscription, never a paid key not picked). Run by tools/build.py.
 *
 * <p>tools/voice_control_eval.py also runs this class: --render cases.json out.json writes the rules and each case's input
 * (and what the phone decided before any model), --decide answers.json out.json reads each model answer as the app does.
 */
final class VoiceControlRegression {
    private static int checked;
    /**
     * 내 목소리면 바로 걸고 보내기 (준: "전화걸기도 가능하게 해줘", "이제 내목소리 화자인식기능 붙였으니", "전화걸기 카톡보내기 기능"):
     * the words read for who and what, done with no question only in the owner's checked voice, never money, a post or an
     * undoing, and over music only as an order.
     */
    /**
     * 내 목소리 전화 without 전화 권한 (2026-12-05: 0.4.748 with CALL_PHONE was refused at install as a phishing app): the dialer's
     * call button is pressed only while it shows that very number, by its whole name, once.
     */
    /**
     * 2026-12-05 12:37~12:45 폰 기록 (펼친 폴드, 길안내·유튜브 뮤직 중): "홈 홈으로 가 줘. 홈 화면" go_home 98% dropped as a mere name;
     * TradingView in front, "와치리스트 켜 줘, 트레이딩뷰에서" and three more ways handed to the main chat four times while the
     * screen never moved; "트레이딩 뷰 와치 리스트 눌러 줘" found no button.
     */
    /**
     * 2026-12-05 15:38 기록 (준: "너무 말이 많아", "필요없는 말을 자꾸 해서 귀가 아퍼", "음성조작에서 갑자기 음성대화로 넘어가지 않게해줘"):
     * "와치리스트 들어가죠." went to the main chat and its briefing was read aloud; a finished job said "… 끝났어! 눌러 봐요." aloud.
     */
    /**
     * 준 2026-12-05 저녁: "Ai브라우저 화면을 띄운상태인데 음성조작으로 브라우저 자유자재 조작이 안돼" ("현재 화면에 보이는 브라우저에서 탭을
     * 하나 새로 띄워 줘" went to the main chat: "지금 보이는 브라우저에 새 탭을 직접 띄울 수는 없어요"), "모든 기능이 에이전트가 사용하기
     * 쉽게 …": the screen in front with its own AI (FrontAgent) takes the words; the AI 브라우저's short orders are done at once.
     */
    private static void front1205() throws Exception {
        java.util.Map<String, BrowserSpoken.Order> orders = new java.util.LinkedHashMap<>();
        orders.put("새 탭 띄워 줘", BrowserSpoken.Order.NEW_TAB);
        orders.put("현재 화면에 보이는 브라우저에서 탭을 하나 새로 띄워 줘.", BrowserSpoken.Order.NEW_TAB);
        orders.put("AI 브라우저에서 새 탭 열어줘", BrowserSpoken.Order.NEW_TAB);
        orders.put("새 탭", BrowserSpoken.Order.NEW_TAB);
        orders.put("탭 하나 더 열어 줘", BrowserSpoken.Order.NEW_TAB);
        orders.put("새 탭 띄우죠", BrowserSpoken.Order.NEW_TAB);
        orders.put("탭 닫아 줘", BrowserSpoken.Order.CLOSE_TAB);
        orders.put("이 탭 닫아", BrowserSpoken.Order.CLOSE_TAB);
        orders.put("새로고침해 줘", BrowserSpoken.Order.RELOAD);
        orders.put("새로 고침", BrowserSpoken.Order.RELOAD);
        orders.put("뒤로 가 줘", BrowserSpoken.Order.BACK);
        orders.put("이전 페이지로", BrowserSpoken.Order.BACK);
        orders.put("앞으로 가 줘", BrowserSpoken.Order.FORWARD);
        orders.put("아래로 내려 줘", BrowserSpoken.Order.DOWN);
        orders.put("좀 내려 줘", BrowserSpoken.Order.DOWN);
        orders.put("스크롤 내려", BrowserSpoken.Order.DOWN);
        orders.put("위로 올려 줘", BrowserSpoken.Order.UP);
        orders.put("맨 위로", BrowserSpoken.Order.TOP);
        orders.put("맨 아래로 가 줘", BrowserSpoken.Order.BOTTOM);
        for (var e : orders.entrySet()) check(BrowserSpoken.of(e.getKey()) == e.getValue(), "the browser's own order: " + e.getKey() + " → " + BrowserSpoken.of(e.getKey()));
        // More than one of them, or something else, is the browser AI's (it opens tabs, finds sites, presses and reads).
        for (String w : new String[]{"AI 브라우저에서 탭 하나 새로 띄우고 AI 타임스 사이트 들어가 줘.", "다음 페이지로 가 줘", "AI 타임스 사이트 들어가 줘", "로그인 버튼 눌러 줘",
                "창 내려 줘", "사랑을 내려 줘 하늘에서", "탭댄스 열어 줘", "유튜브 열어 줘", "이 기사 요약해 줘", "홈 화면 가 줘", "다음 곡"})
            check(BrowserSpoken.of(w) == null, "the browser AI's, not a short order: " + w);
        check(!BrowserSpoken.done(BrowserSpoken.Order.NEW_TAB).isEmpty(), "what it did is said on the screen");
        // The model and 디시전 hear the screen in front, and hand its orders to its AI.
        String line = VoiceControl.frontLine("AI 브라우저", true);
        String in = VoiceControl.input(new VoiceControl.Moment("", false, "", false, List.of(), List.of(), line), "새 탭 띄우고 AI 타임스 들어가 줘");
        check(in.contains("앞 화면: AI 브라우저") && in.contains("ask"), "the model is told the AI 브라우저 is in front: " + in);
        check(!VoiceControl.input(new VoiceControl.Moment("", false, "", false, List.of(), List.of()), "다음 곡").contains("앞 화면"), "nothing said with no such screen");
        check(VoiceControl.frontLine("영상 대화", false).contains("질문") && VoiceControl.frontLine("", true).isEmpty(), "a chat's line, and none without a name");
        VoiceDecision.Options browser = VoiceDecision.options("현재 화면에 보이는 브라우저에서 탭을 하나 새로 띄워 줘", List.of(), null, List.of(), false, "AI 브라우저", true);
        check(browser.criteria().get("ask_ai").contains("AI 브라우저") && browser.criteria().get("ask_ai").contains("new tab"), "디시전's ask_ai names the browser in front: " + browser.criteria().get("ask_ai"));
        check(VoiceDecision.options("이 영상 요약해 줘", List.of(), null, List.of(), false, "영상 대화", false).criteria().get("ask_ai").contains("영상 대화"), "and a chat in front");
        check(VoiceDecision.options("뉴스 알려 줘", List.of(), null, List.of()).criteria().get("ask_ai").contains("answers aloud"), "with none, the main chat's hand-over as before");
        // "앱" says the phone's app, not a site in the browser.
        for (String w : new String[]{"트레이딩뷰 앱 열어 줘", "카톡 어플에서 엄마 찾아 줘", "TradingView app 열어"}) check(VoiceControl.namesApp(w), "calls it an app: " + w);
        for (String w : new String[]{"트레이딩뷰 들어가 줘", "AI 타임스 사이트 들어가 줘", "새 탭 띄워 줘"}) check(!VoiceControl.namesApp(w), "no app said: " + w);
    }
    /**
     * 준: "음악나오거나 운전할때 당 주변소음 상황에서 목소리 인식을 잘 못하고 아무 반응이 없을때가 많아". The gate read the whole band's
     * level, and road noise is mostly rumble: a voice as loud as the noise stood +3 dB over the floor where 9 was needed, so the gate
     * never opened. 음성조작's gate (SpeechGate.voice) reads above 300 Hz with 6 dB: here, made car noise (rumble and a 90 Hz hum)
     * and a made voice (a 130 Hz glottal buzz through three formants, in syllables); the full simulation with real speech clips is
     * in SpeechGate's note.
     */
    /**
     * 2026-12-05 18:45 (music on, 준's checked voice): "진주보다 원래 테슬라 충전소 안내해 줘" went to a misheard name; 10 s later
     * "충주보다 아울렛 테슬라 충전소" was ignored (디시전 58%) and "진주 모다아울렛 슈퍼차저" took Nemotron Ultra 10 s. A place named
     * alone right after this mode started guidance is where to go instead (VoiceWords.rerouted).
     */
    private static void reroute1205() {
        String first = "진주보다 원래 테슬라 충전소";
        check("충주보다 아울렛 테슬라 충전소".equals(VoiceWords.rerouted("충주보다 아울렛 테슬라 충전소", first, 10_000, true, true)), "the log's correction 10 s on, owner over music");
        check("진주 모다아울렛 슈퍼차저".equals(VoiceWords.rerouted("진주 모다아울렛 슈퍼차저", "충주보다 아울렛 테슬라 충전소", 12_000, true, true)), "the log's second correction (shares 아울)");
        check("진주 모다아울렛 슈퍼차저".equals(VoiceWords.rerouted("진주 모다아울렛 슈퍼차저로.", first, 5_000, false, false)), "a particle and a stop are dropped");
        check("사천역".equals(VoiceWords.rerouted("아니, 사천역", "사천집", 20_000, false, false)), "아니, … needs no likeness");
        check("사천공항".equals(VoiceWords.rerouted("거기 말고 사천공항", "집", 20_000, false, false)), "거기 말고 …");
        check("".equals(VoiceWords.rerouted("충주보다 아울렛 테슬라 충전소", first, 61_000, false, true)), "more than a minute on: not a correction");
        check("".equals(VoiceWords.rerouted("충주보다 아울렛 테슬라 충전소", first, -1, false, true)), "no guidance started by this mode");
        check("".equals(VoiceWords.rerouted("충주보다 아울렛 테슬라 충전소", first, 10_000, true, false)), "over music a voice not checked as the owner's");
        check("충주보다 아울렛 테슬라 충전소".equals(VoiceWords.rerouted("충주보다 아울렛 테슬라 충전소", first, 10_000, false, false)), "a quiet car: any voice");
        for (String no : new String[]{"저기 주유소", "다음 휴게소", "휴게소", "주유소", "저기 휴게소 있다", "진주 휴게소 들를까?", "배고프다 휴게소 가자",
                "진주 모다아울렛 슈퍼차저 가는 길에 커피 사 가자", "엄청 막히네", "테슬라 충전소 몇 개 남았어"})
            check("".equals(VoiceWords.rerouted(no, first, 10_000, false, true)), "not a correction: " + no);
        check("진주 모다아울렛".equals(VoiceWords.rerouted("진주 모다아울렛", first, 10_000, false, true)), "an outlet by its name");
        check("".equals(VoiceWords.rerouted("사천역", "집", 10_000, false, true)), "nothing like where it went and no 아니: the model's");
        check(!"".equals(VoiceWords.rerouted("남해 휴게소", "남해고속도로 휴게소", 10_000, false, true)), "a name ending like a verb stem (남해) stays a name");
    }

    /**
     * 2026-12-06 02:57~02:58 (홈 화면, then YouTube playing ‘LPG’): "들판에 하이파이 가죠." ignored (디시전 56%), "LPG 재생기 가져." played
     * ‘LPG’ on YouTube (play 64%), "알피지 말고 엘피 플레이어." 24.6 s in 디시전 → Nemotron Ultra for nothing, "들판의 LP 플레이어" ignored;
     * "다시 홈 화면으로 가죠." took 디시전 (go_home 97%) instead of the quick way. The LP page (들퍼레 하이파이) by its names, no model.
     */
    private static void lp1206() throws Exception {
        for (String w : new String[]{"우측 LP 재생기 가족", "우측 LP 플레이어 들어가죠.", "즉, 들펄의 하이파이 가조", "들판에 하이파이 가죠.", "LPG 재생기 가져.", "알피지 말고 엘피 플레이어.", "들판의 LP 플레이어", "들퍼레 하이파이 가자",
                "하이파이 가자", "LP 플레이어 열어 줘", "엘피 페이지로 넘겨 줘", "턴테이블 보여 줘", "LP 페이지로 가 줘", "아니 LP 재생기", "들퍼레 하이파이"}) {
            for (boolean playing : new boolean[]{false, true}) {
                dev.jun.gyeot.core.VoiceWords.Local l = local(w, false, playing, false);
                same("do", l.kind(), "the LP page, no model" + (playing ? " (over music)" : "") + ": " + w);
                same("home_page", l.act().optString("tool"), "its act: " + w);
                same("LP", l.act().optString("page"), "its page: " + w);
            }
        }
        for (String w : new String[]{"LPG 충전소 가자", "LPG", "하이파이", "LP", "엘피 판 샀어", "턴테이블 위에 돌아가는", "레코드 가게 가자", "카세트 테이프 어디 있지?", "LPG 틀어 줘"})
            check(!VoiceWords.lpPage(w), "not the LP page: " + w);
        does("다시 홈 화면으로 가죠.", false, false, "do", "phone_key", "key", "home");
        does("다시 홈 화면으로 가죠.", true, false, "do", "phone_key", "key", "home");
        for (String[] sample : new String[][]{
                {"우측 LP 플레이어에서 안노로 입춘 틀어줘", "안노로 입춘"},
                {"들퍼레 하이파이에서 한로로 입춘 틀어줄래?", "한로로 입춘"},
                {"여기서 한로로 입춘 틀어줘.", "한로로 입춘"}, {"아이유 밤편지 틀어 줘", "아이유 밤편지"}}) {
            boolean explicit = sample[0].contains("에서");
            for (boolean visible : new boolean[]{false, true}) {
                var l = VoiceWords.local(sample[0], false, true, false, List.of(), null, List.of(), visible);
                if (explicit || visible) {
                    same("lp_song", l.act().optString("tool"), "LP song without a model: " + sample[0]);
                    same(sample[1], l.act().optString("query"), "only the heard song");
                } else check(!"do".equals(l.kind()), "no LP context off the page");
            }
        }
        for (String w : new String[]{"유튜브에서 한로로 입춘 틀어줘", "유튜브 뮤직에서 한로로 입춘 틀어줘",
                "멜론에서 아이유 틀어줘", "다음 곡 틀어줘", "여기서 노래 틀어주고 엄마한테 문자 보내", "아이유 뮤비 틀어줘"}) {
            var l = VoiceWords.local(w, false, true, false, List.of(), null, List.of(), true);
            check(l.act() == null || !"lp_song".equals(l.act().optString("tool")), "not an LP song: " + w);
        }
        same("ask", local("내비 동료 해줘", false, false, true).kind(), "ask about misheard end during guidance");
        check(!"ask".equals(local("내비 동료 해줘", false, false, false).kind()), "no guidance to end");
        check(!"ask".equals(local("내비 동료 해줘", true, false, true).kind()), "not from the navigation speaker");
        for (String w : new String[]{"세로 고정으로 바꿔줘", "화면 가로 고정으로 바꿔줘", "다시 세로 고정으로 바꾸죠."}) {
            var r = local(w, false, false, false);
            same("rotation", r.act().optString("tool"), "orientation lock without a model: " + w);
            same(w.contains("가로") ? "landscape" : "portrait", r.act().optString("mode"), "direction heard");
        }
        check(VoiceDecision.options("LPG 재생기 가져", List.of(), null, List.of()).criteria().containsKey("lp_page"), "디시전 has the LP page to pick");
    }

    /**
     * 2026-12-06 05:37 (TradingView in front): 준's "일봉으로 바꿔줘" was written "일본어로 바꿔줘." (준: "일봉으로 바꿔줘를
     * 일본으로 바꿔줘;;;"). With a chart app in front an order's misheard candle word is the candle, and the phone job is told
     * the chart's interval; anywhere else, or words about Japan, a language or a market, stay as heard.
     */
    /**
     * 2026-12-06 11:27~11:38 기록 (준: "응 해줘가 안 뜨게 해줘"): a site said opened only a search or only Chrome, a channel said
     * over YouTube was ignored, the same ask became two phone jobs, "유튜브 꺼져." was asked about, a destination kept "안내
     * 종료하고", a place not saved only opened Naver Map's search, and a search said over 쿠팡 went to the main chat.
     */
    private static void web1206() {
        // A site, and the browser said with it.
        dev.jun.gyeot.core.VoiceWords.Site s = dev.jun.gyeot.core.VoiceWords.siteSaid("크롬에서 특이점이 온다 갤러리 들어가죠.");
        check(s != null && s.name().equals("특이점이 온다 갤러리") && s.browser().equals("com.android.chrome"), "a site in Chrome: " + s);
        s = dev.jun.gyeot.core.VoiceWords.siteSaid("특이점이 온다 갤러리 접속만 하지 말고 엔터 쳐서 들어가죠.");
        check(s != null && s.name().equals("특이점이 온다 갤러리") && s.browser().isEmpty(), "go-in words are not the name: " + s);
        s = dev.jun.gyeot.core.VoiceWords.siteSaid("크롬에서 네이버 들어가 줘");
        check(s != null && s.name().equals("네이버"), "with a browser named any name is a site: " + s);
        s = dev.jun.gyeot.core.VoiceWords.siteSaid("삼성 인터넷으로 AI 타임스 열어 줘");
        check(s != null && s.browser().equals("com.sec.android.app.sbrowser"), "삼성 인터넷: " + s);
        for (String w : new String[]{"내 갤러리 열어 줘", "네이버 들어가 줘", "크롬 열어 줘", "사진 갤러리 열어 줘", "크롬에서 그거 하고 저거 들어가 줘"})
            check(dev.jun.gyeot.core.VoiceWords.siteSaid(w) == null, "no site: " + w + " → " + dev.jun.gyeot.core.VoiceWords.siteSaid(w));
        String sing = "https://gall.dcinside.com/mgallery/board/lists/?id=thesingularity";
        same(sing, dev.jun.gyeot.core.WebSites.url("특이점이 온다 갤러리"), "the gallery's own address");
        same(sing, dev.jun.gyeot.core.WebSites.url("드립잼이 온다 갤러리"), "misheard by a sound or two");
        same(sing, dev.jun.gyeot.core.WebSites.url("특갤"), "its short name");
        same("https://bbs.ruliweb.com", dev.jun.gyeot.core.WebSites.url("루리웹"), "a known community");
        check(dev.jun.gyeot.core.WebSites.searched(dev.jun.gyeot.core.WebSites.url("GX 타임스")), "an unknown site is the first result");
        check(dev.jun.gyeot.core.WebSites.url("GX 타임스").contains("%5CGX") && dev.jun.gyeot.core.WebSites.url("GX 타임스").contains("kl=kr-kr"), "ducky, Korean first: " + dev.jun.gyeot.core.WebSites.url("GX 타임스"));
        same("https://www.aitimes.com", dev.jun.gyeot.core.WebSites.url("AI 타임스"), "AI 타임스 is known now (2026-12-08)");
        check(!dev.jun.gyeot.core.WebSites.url("루리웹 갤러리").equals(sing), "another gallery is not this one");
        same("", dev.jun.gyeot.core.WebSites.browser("지도"), "no browser");
        dev.jun.gyeot.core.VoiceWords.Local l = local("크롬에서 특이점이 온다 갤러리 들어가죠.", false, false, false);
        check(l.act() != null && "open_url".equals(l.act().optString("tool")) && sing.equals(l.act().optString("url")) && "com.android.chrome".equals(l.act().optString("browser")), "the 11:27 words open the gallery in Chrome: " + l.act());
        same("Chrome에서 ‘특이점이 온다 갤러리’ 열었어요", l.say(), "said");
        l = local("특이점이 온다 갤러리 들어가 줘.", false, false, false);
        check(l.act() != null && sing.equals(l.act().optString("url")) && l.act().optString("browser").isEmpty(), "no browser said: the phone's own: " + l.act());
        l = local("GX 타임스 사이트 들어가 줘", false, false, false);
        check(l.act() != null && l.say().endsWith("첫 검색 결과"), "an unknown site says it is the first result: " + l.say());
        // A channel, and its newest video.
        same("백원자", dev.jun.gyeot.core.VoiceWords.channelSaid("백원자 채널 가죠."), "11:32");
        same("배그원자", dev.jun.gyeot.core.VoiceWords.channelSaid("배그원자 채널 들어가 줘."), "11:32 again");
        same("백원자", dev.jun.gyeot.core.VoiceWords.channelSaid("유튜브에서 백원자 채널 들어가 줘."), "after 유튜브에서");
        for (String w : new String[]{"채널 돌려 줘", "이 채널 들어가 줘", "구독 채널 보여 줘", "백원자 채널 어때?", "백원자 채널 구독해 줘", "다음 채널"})
            same("", dev.jun.gyeot.core.VoiceWords.channelSaid(w), "no channel: " + w);
        l = local("백원자 채널 가죠.", false, false, false);
        check(l.act() != null && "youtube_channel".equals(l.act().optString("tool")) && "백원자".equals(l.act().optString("name")), "a channel is opened, not ignored: " + l.act());
        for (String w : new String[]{"최신 영상 재생해 줘.", "여기서 최신 영상 재생해 줘.", "최근 영상 틀어 줘", "제일 최신 영상 보여 줘"}) check(dev.jun.gyeot.core.VoiceWords.latestSaid(w), "newest video: " + w);
        for (String w : new String[]{"최신 뉴스 알려 줘", "영상 틀어 줘", "최신 영상 어때?"}) check(!dev.jun.gyeot.core.VoiceWords.latestSaid(w), "not the newest video: " + w);
        // The same ask while it runs is one job.
        check(dev.jun.gyeot.core.BuddyJobs.sameAsk("최신 영상 재생해 줘.", "여기서 최신 영상 재생해 줘."), "said twice, 여기서 the second time");
        check(!dev.jun.gyeot.core.BuddyJobs.sameAsk("최신 영상 재생해 줘.", "다시 최신 영상 재생해 줘."), "다시: meant twice");
        check(!dev.jun.gyeot.core.BuddyJobs.sameAsk("최신 영상 재생해 줘.", "구독 버튼 눌러 줘."), "another ask");
        // "유튜브 꺼져." in 준's voice: never asked; the app said is the one closed.
        same("유튜브", dev.jun.gyeot.core.VoiceWords.shuts("유튜브 꺼져."), "꺼져 closes");
        org.json.JSONObject close = dev.jun.gyeot.core.Jsons.obj("act", "do", "tool", "close_app");
        org.json.JSONObject meant = dev.jun.gyeot.core.VoiceWords.meant(close, "유튜브 꺼져.");
        same("유튜브", meant.optString("app"), "the app said fills a close with none");
        check(!VoiceControl.confirmFirst(close, true, "유튜브 꺼져.", true), "11:34: in 준's voice, never asked");
        check(!VoiceControl.confirmFirst(meant, true, "유튜브 꺼져.", false), "with the app said, not asked either");
        check(!VoiceControl.confirmFirst(dev.jun.gyeot.core.Jsons.obj("act", "do", "tool", "navigate_end"), true, "이제 끝내자", true), "the end of guidance in 준's voice: not asked");
        check(VoiceControl.confirmFirst(dev.jun.gyeot.core.Jsons.obj("act", "do", "tool", "navigate_end"), true, "이제 끝내자", false), "a lyric's 끝내자 in another voice: still asked");
        check(VoiceControl.confirmFirst(dev.jun.gyeot.core.Jsons.obj("act", "do", "tool", "phone_job", "app", "카카오톡", "request", "엄마한테 보내 줘"), true, "엄마한테 보내 줘", true), "a send still waits for a yes");
        // A destination without the words before it.
        String[][] places = {{"안내 종료하고 부산 정관 소두방공원", "부산 정관 소두방공원"}, {"내비 끄고 진주역", "진주역"}, {"지금 안내 그만하고 사천역", "사천역"},
            {"사천집 말고 사천역", "사천역"}, {"아니, 진주역", "진주역"}, {"부산 정관 소두방공원", "부산 정관 소두방공원"}, {"안내", "안내"}, {"길안내 꺼 버리고 집", "집"}};
        for (String[] p : places) same(p[1], dev.jun.gyeot.core.VoiceWords.placeOnly(p[0]), "place only: " + p[0]);
        same("부산 정관 소두방공원", VoiceDecision.parts("안내 종료하고 부산 정관 소두방공원으로 안내해 줘.").destination(), "디시전's option is the place");
        org.json.JSONObject nav = dev.jun.gyeot.core.VoiceWords.meant(dev.jun.gyeot.core.Jsons.obj("act", "do", "tool", "navigate", "destination", "안내 종료하고 부산 정관 소두방공원"), "안내 종료하고 부산 정관 소두방공원으로 안내해 줘.");
        same("부산 정관 소두방공원", nav.optString("destination"), "a model's destination is the place");
        // A place not saved: the geocoder's only when it is the name said.
        same("소두방공원", dev.jun.gyeot.core.NaverPlaces.core("부산 정관 소두방공원"), "the core");
        same("소두방공원", dev.jun.gyeot.core.NaverPlaces.core("정관 소두방 공원"), "a short last word joins the one before");
        same("사천역", dev.jun.gyeot.core.NaverPlaces.core("사천역으로"), "one word");
        List<dev.jun.gyeot.core.NaverPlaces.Place> geo = List.of(new dev.jun.gyeot.core.NaverPlaces.Place("부산광역시 기장군 정관읍", "", 35.3, 129.1), new dev.jun.gyeot.core.NaverPlaces.Place("소두방공원", "부산 기장군 정관읍", 35.32, 129.18));
        same("소두방공원", dev.jun.gyeot.core.NaverPlaces.named("부산 정관 소두방공원", geo).name(), "the park, not the town");
        check(dev.jun.gyeot.core.NaverPlaces.named("부산 정관 소두방공원", List.of(geo.get(0))) == null, "a town is never driven to for a park");
        check(dev.jun.gyeot.core.NaverPlaces.named("선수방 공원", geo) == null, "a misheard name is not guessed");
        // Naver Map's search: the row once, then 도착; the search bar's own words are never the row.
        List<dev.jun.gyeot.core.MapArrive.Node> list = List.of(new dev.jun.gyeot.core.MapArrive.Node("부산 정관 소두방공원", true, false, 80),
            new dev.jun.gyeot.core.MapArrive.Node("소두방공원", true, false, 300), new dev.jun.gyeot.core.MapArrive.Node("소두방공원 주차장", true, false, 520),
            new dev.jun.gyeot.core.MapArrive.Node("길찾기", true, false, 900));
        dev.jun.gyeot.core.MapArrive.Step st = dev.jun.gyeot.core.MapArrive.next(list, "소두방공원", "부산 정관 소두방공원", false);
        check(st.kind() == dev.jun.gyeot.core.MapArrive.Kind.ROW && st.index() == 1, "the topmost row with the name, not the bar: " + st);
        same(dev.jun.gyeot.core.MapArrive.Kind.WAIT, dev.jun.gyeot.core.MapArrive.next(list, "소두방공원", "부산 정관 소두방공원", true).kind(), "a row is tapped once");
        List<dev.jun.gyeot.core.MapArrive.Node> card = List.of(new dev.jun.gyeot.core.MapArrive.Node("소두방공원", false, false, 300), new dev.jun.gyeot.core.MapArrive.Node("출발", true, false, 600), new dev.jun.gyeot.core.MapArrive.Node("도착", true, false, 600));
        st = dev.jun.gyeot.core.MapArrive.next(card, "소두방공원", "부산 정관 소두방공원", false);
        check(st.kind() == dev.jun.gyeot.core.MapArrive.Kind.ARRIVE && st.index() == 2, "the card's 도착: " + st);
        List<dev.jun.gyeot.core.MapArrive.Node> other = List.of(new dev.jun.gyeot.core.MapArrive.Node("부산 정관 소두방공원", true, true, 80), new dev.jun.gyeot.core.MapArrive.Node("정관 체육공원", true, false, 300), new dev.jun.gyeot.core.MapArrive.Node("도착", true, false, 600));
        same(dev.jun.gyeot.core.MapArrive.Kind.WAIT, dev.jun.gyeot.core.MapArrive.next(other, "소두방공원", "부산 정관 소두방공원", false).kind(), "a screen without the place: nothing pressed");
        // A search said over an app.
        same("5080 컴퓨터", dev.jun.gyeot.core.VoiceWords.searchSaid("5080 컴퓨터 검색해 줘."), "11:36 over 쿠팡");
        same("한로로", dev.jun.gyeot.core.VoiceWords.searchSaid("한로로 찾아 줘"), "찾아 줘");
        for (String w : new String[]{"오늘 날씨 검색해 줘", "엔비디아 주가 검색해 줘", "이게 무슨 뜻인지 검색해 줘", "5080 컴퓨터 얼마인지 검색해 줘", "쿠팡에서 5080 컴퓨터 검색해 줘"})
            same("", dev.jun.gyeot.core.VoiceWords.searchSaid(w), "looked up, or an app named: " + w);
    }
    private static void chart1206() {
        String tv = "com.tradingview.tradingviewapp";
        check(dev.jun.gyeot.core.ChartWords.app(tv, "TradingView"), "TradingView draws charts");
        check(dev.jun.gyeot.core.ChartWords.app("com.example.x", "영웅문S#"), "a broker by its label");
        check(dev.jun.gyeot.core.ChartWords.app("com.dunamu.exchange", ""), "an exchange by its package");
        check(!dev.jun.gyeot.core.ChartWords.app("com.kakao.talk", "카카오톡"), "카카오톡 is no chart");
        check(!dev.jun.gyeot.core.ChartWords.app("com.google.android.youtube", "YouTube"), "YouTube is no chart");
        String[][] fixes = {
            {"일본어로 바꿔줘.", "일봉으로 바꿔줘."},
            {"일본으로 바꿔 줘", "일봉으로 바꿔 줘"},
            {"일본 으로 보여 줘", "일봉으로 보여 줘"},
            {"차트 일본어로 바꿔줘", "차트 일봉으로 바꿔줘"},
            {"일본 차트로 바꿔 줘", "일봉 차트로 바꿔 줘"},
            {"주본으로 바꿔 줘", "주봉으로 바꿔 줘"},
            {"월본으로 바꿔줘", "월봉으로 바꿔줘"},
            {"원봉으로 변경해 줘", "월봉으로 변경해 줘"},
            {"5분본으로 바꿔줘", "5분봉으로 바꿔줘"},
            {"오분 본으로 바꿔 줘", "오분봉으로 바꿔 줘"},
            {"4시간 본으로 바꿔 줘", "4시간봉으로 바꿔 줘"},
            {"일봉으로 바꿔줘", "일봉으로 바꿔줘"},
        };
        for (String[] f : fixes) same(f[1], dev.jun.gyeot.core.ChartWords.fixed(f[0], true), "read as the chart's: " + f[0]);
        for (String w : new String[]{"일본어로 바꿔줘.", "주본으로 바꿔 줘", "5분본으로 바꿔줘"})
            same(w, dev.jun.gyeot.core.ChartWords.fixed(w, false), "no chart app in front: as heard: " + w);
        for (String w : new String[]{"언어를 일본어로 바꿔 줘", "일본어로 번역해 줘", "자막 일본어로 바꿔 줘", "일본 시장 보여 줘", "일본 지수로 바꿔 줘", "닛케이 일본으로 바꿔 줘",
                "일본 주식 보여 줘", "일본어로 말해 줘", "일본 여행 가자", "일본", "일본 엔화 보여 줘"})
            same(w, dev.jun.gyeot.core.ChartWords.fixed(w, true), "about Japan, a language or a market, even on a chart: " + w);
        check(dev.jun.gyeot.core.ChartWords.fixed("일본 너무 좋아", true).equals("일본 너무 좋아"), "no order: as heard");
        check(dev.jun.gyeot.core.ChartWords.fixed("1번으로 바꿔 줘", true).equals("1번으로 바꿔 줘"), "a number's 번 is no candle");
        String day = dev.jun.gyeot.core.ChartWords.note("일봉으로 바꿔줘.");
        check(day.contains("1일(1D)") && day.contains("1D · D · 1일"), "the job is told the daily candle as the chart writes it: " + day);
        check(dev.jun.gyeot.core.ChartWords.note("주봉으로 바꿔 줘").contains("(1W)"), "weekly");
        check(dev.jun.gyeot.core.ChartWords.note("월봉으로 바꿔 줘").contains("(1M)"), "monthly");
        check(dev.jun.gyeot.core.ChartWords.note("5분봉으로 바꿔 줘").contains("5분(5m)"), "five minutes");
        check(dev.jun.gyeot.core.ChartWords.note("십오분봉으로 바꿔 줘").contains("15분(15m)"), "fifteen minutes said in words");
        check(dev.jun.gyeot.core.ChartWords.note("삼십분봉 보여 줘").contains("30분(30m)"), "thirty minutes");
        check(dev.jun.gyeot.core.ChartWords.note("4시간봉으로 바꿔 줘").contains("4시간(4h)"), "four hours");
        check(dev.jun.gyeot.core.ChartWords.note("연봉으로 바꿔 줘").contains("(12M)"), "yearly");
        same("", dev.jun.gyeot.core.ChartWords.note("일봉 얘기"), "no order: no note");
        same("", dev.jun.gyeot.core.ChartWords.note("트레이딩뷰 열어 줘"), "no candle: no note");
        // The job's note asks for nothing VoiceControl holds for a yes (send, call, pay, delete …).
        check(!VoiceControl.confirmFirst(obj("act", "do", "tool", "phone_job", "app", "TradingView", "request", "일봉으로 바꿔줘 · " + day), true, "일봉으로 바꿔줘"),
            "the chart's note keeps the job a plain one (not held for a yes over music)");
    }

    /**
     * 받아쓰기 힌트와 비교 (준: "왜 최신모델이 받아쓰기를 항상틀려?", "위스퍼로 가자", 2026-12-06): Gemini Transcribe Live takes no hints,
     * so Groq Whisper (free) is told the words of the moment (the app in front, a chart app's candles, the saved places) and the
     * phone's recognizer leans toward the same; while Gemini hears, Whisper hears the same utterance beside it and both go in
     * the phone's log, so which hears 준 better in the car is seen before the default changes.
     */
    /**
     * 2026-12-06 16:26~16:37 기록 (Scribe로 듣던 때): "진주 모다 아울렛 테슬라 충전소로, 충전소로 안내해 줘" went to
     * ‘…충전소로, 충전소’; "트레이딩뷰 열어서 일봉으로 바꿔줘" was a phone job of no app and ended "폰 작업 일 끝났어요".
     */
    private static void scribe1626() {
        same("진주 모다 아울렛 테슬라 충전소", VoiceWords.placeOnly("진주 모다 아울렛 테슬라 충전소로, 충전소"), "the place said again, once and without its 로");
        same("진주 모다 아울렛 테슬라 충전소", VoiceWords.placeOnly("진주 모다 아울렛 테슬라 충전소로, 충전소로"), "said again with its 로");
        same("사천역", VoiceWords.placeOnly("사천역으로, 사천역"), "a station");
        same("세종대로", VoiceWords.placeOnly("세종대로, 세종대로"), "a road keeps its 로");
        same("부산, 해운대", VoiceWords.placeOnly("부산, 해운대"), "two places are not one said again");
        same("강남역", VoiceWords.placeOnly("강남역"), "nothing to take");
        check(VoiceWords.appsLed("트레이딩뷰 열어서 일봉으로 바꿔줘").contains("트레이딩뷰"), "the app the order begins with: " + VoiceWords.appsLed("트레이딩뷰 열어서 일봉으로 바꿔줘"));
        check(VoiceWords.appsLed("카톡에서 엄마 찾아 줘").contains("카톡"), "its 에서 taken off: " + VoiceWords.appsLed("카톡에서 엄마 찾아 줘"));
        check(VoiceWords.appsLed("트레이딩 뷰 열어서 일봉으로 바꿔줘").contains("트레이딩 뷰"), "two words: " + VoiceWords.appsLed("트레이딩 뷰 열어서 일봉으로 바꿔줘"));
        check(VoiceWords.appsLed("다음").isEmpty() && VoiceWords.appsLed(null).isEmpty(), "one word is no app and an order");
        dev.jun.gyeot.core.BuddyJobs.Job none = dev.jun.gyeot.core.BuddyJobs.start(dev.jun.gyeot.core.BuddyJobs.PHONE, "", "일봉으로 바꿔 줘", 1_000);
        dev.jun.gyeot.core.BuddyJobs.end(none, dev.jun.gyeot.core.BuddyJobs.State.DONE, "", 2_000);
        String said = VoiceControl.jobLine(dev.jun.gyeot.core.BuddyJobs.passing(none));
        check(said.startsWith("폰 작업 끝났") && !said.contains("작업 일"), "a job of no app: " + said);
        dev.jun.gyeot.core.BuddyJobs.Job tv = dev.jun.gyeot.core.BuddyJobs.start(dev.jun.gyeot.core.BuddyJobs.PHONE, "TradingView", "일봉으로 바꿔 줘", 1_000);
        dev.jun.gyeot.core.BuddyJobs.end(tv, dev.jun.gyeot.core.BuddyJobs.State.DONE, "", 2_000);
        check(VoiceControl.jobLine(dev.jun.gyeot.core.BuddyJobs.passing(tv)).startsWith("TradingView 일 끝났"), "an app's job: " + VoiceControl.jobLine(dev.jun.gyeot.core.BuddyJobs.passing(tv)));
    }
    private static void hints1206() {
        List<String> tv = VoiceControl.hints("TradingView", true, List.of("집", "사천역 앞", "회사"));
        check(tv.get(0).equals("TradingView"), "the app in front first: " + tv);
        check(tv.containsAll(List.of("일봉", "주봉", "월봉", "5분봉", "4시간봉")), "a chart app's candles: " + tv);
        check(tv.containsAll(List.of("집", "사천역 앞", "회사")), "the saved places: " + tv);
        List<String> kakao = VoiceControl.hints("카카오톡", false, List.of());
        check(kakao.equals(List.of("카카오톡")), "no chart: no candles: " + kakao);
        check(VoiceControl.hints("", false, null).isEmpty(), "nothing known: no hints");
        check(VoiceControl.hints("  ", true, List.of(" ")).equals(VoiceControl.CHART_HINTS), "blank names are none");
        check(!VoiceControl.hints("아주아주아주아주아주아주아주아주 긴 앱 이름입니다", false, List.of()).contains("아주아주아주아주아주아주아주아주 긴 앱 이름입니다"), "a name too long to be a word is left out");
        List<String> many = new java.util.ArrayList<>(); for (int i = 0; i < 40; i++) many.add("곳" + i);
        check(VoiceControl.hints("TradingView", true, many).size() == VoiceControl.HINTS, "HINTS at most");
        // Never a whole command: a short clip Whisper writes back from its prompt is dropped as an echo (VoiceHints.echo).
        for (String w : VoiceControl.hints("YouTube Music", true, List.of("집", "회사"))) {
            check(VoiceFast.match(w) == null, "no hint is a quick command: " + w);
            check(!w.matches(".*(해\\s*줘|틀어|열어|바꿔|가자|켜|꺼)$"), "no hint is an order: " + w);
        }
        String p = VoiceControl.whisperPrompt(tv);
        check(p.startsWith("TradingView, 일봉, 주봉"), "the prompt lists them in order: " + p);
        check(p.codePointCount(0, p.length()) <= dev.jun.gyeot.core.VoiceHints.PROMPT, "PROMPT characters at most: " + p.length());
        same("휴대폰 음성 명령", VoiceControl.whisperPrompt(List.of()), "never empty (Whisper takes a prompt)");
        // What 준 said is not taken for Whisper's echo of its prompt, short as it is.
        for (String said : new String[]{"일봉으로 바꿔줘", "트레이딩뷰 열어 줘", "집으로 가자", "다음 곡", "응"})
            check(!dev.jun.gyeot.core.VoiceHints.echo(said, p, 900), "not an echo: " + said);
        check(dev.jun.gyeot.core.VoiceHints.echo("TradingView, 일봉", p, 900), "the prompt read back from a short clip is one");
        // One at a time, three seconds apart, twelve seconds of sound at most, 300 a day.
        VoiceControl.Compare c = new VoiceControl.Compare();
        check(c.take("2026-12-06", 10_000, 1_500), "the first is compared");
        check(!c.take("2026-12-06", 20_000, 1_500), "one at a time");
        c.done();
        check(!c.take("2026-12-06", 12_000, 1_500), "three seconds apart");
        check(c.take("2026-12-06", 13_000, 1_500), "then the next"); c.done();
        check(!c.take("2026-12-06", 30_000, 13_000), "longer than twelve seconds: not sent");
        check(!c.take("2026-12-06", 40_000, 0), "no sound: not sent");
        long t = 50_000;
        while (c.take("2026-12-06", t, 1_000)) { c.done(); t += 3_000; }
        check(c.today() == VoiceControl.COMPARE_PER_DAY, "300 a day: " + c.today());
        check(c.take("2026-12-07", t, 1_000), "the next day again");
        String diff = VoiceControl.compareLine("일본어로 바꿔줘.", "일봉으로 바꿔줘", 820);
        check(diff.equals("음성조작 · 받아쓰기 비교 · Gemini ‘일본어로 바꿔줘.’ · Whisper ‘일봉으로 바꿔줘’ · 다름 · 0.8초"), diff);
        check(VoiceControl.compareLine("다음 곡.", "다음곡", 500).contains("· 같음 ·"), "spacing and marks aside: the same");
        check(VoiceControl.compareLine("", "다음 곡", 500).contains("Gemini ‘(없음)’"), "Gemini wrote nothing");
        check(VoiceControl.compareLine("", "", 0).endsWith("둘 다 없음"), "neither");
    }

    private static void noise1205() {
        java.util.Random r = new java.util.Random(5);
        int frames = 120, n = frames * 1600;
        double[] car = new double[n]; double b = 0;
        for (int i = 0; i < n; i++) { b = 0.997 * b + r.nextGaussian(); car[i] = b + 6 * Math.sin(2 * Math.PI * 90 * i / 16000.0) + 3 * Math.sin(2 * Math.PI * 180 * i / 16000.0); }
        double[] voice = new double[n];
        double[] f = {700, 1200, 2500}, bw = {130, 150, 250};
        for (int i = 0; i < n; i++) {
            double t = i / 16000.0, v = 0;
            for (int h = 1; h * 130 < 4000; h++) { double hz = h * 130, g = 0; for (int k = 0; k < 3; k++) g += 1 / (1 + Math.pow((hz - f[k]) / bw[k], 2)); v += g / Math.sqrt(h) * Math.sin(2 * Math.PI * hz * t + h); }
            double syllable = Math.max(0, Math.sin(2 * Math.PI * 4 * t)); voice[i] = v * syllable;
        }
        int from = 40 * 1600, to = 70 * 1600; // 3 s of words after 4 s of the road
        double nr = rms(car, 0, n), vr = rms(voice, from, to, true);
        for (double snr : new double[]{0, 5}) {
            byte[][] pcm = mix(car, voice, from, to, 0.03 / nr, 0.03 * Math.pow(10, snr / 20) / vr);
            int before = openDuring(new SpeechGate(100, 400, VoiceSteps.HANG_MS, 2, 9, -52), pcm, 40, 70), after = openDuring(SpeechGate.voice(100, VoiceSteps.HANG_MS), pcm, 40, 70);
            System.out.println("음성조작 목소리 문 · 자동차 소음 " + (int) snr + "dB: 말 30칸 중 연 칸 전 " + before + " → 후 " + after);
            check(after >= 20, "the voice over road noise at " + snr + " dB opens the gate for most of it: " + after);
            check(after > before, "more than the whole band's gate: " + before + " → " + after);
        }
        byte[][] road = mix(car, voice, 0, 0, 0.03 / nr, 0);
        check(openDuring(SpeechGate.voice(100, VoiceSteps.HANG_MS), road, 0, frames) == 0, "the road alone never opens it");
        // A soft voice in a quiet room (−50 dB over a −70 dB room) is still heard; the room alone is not.
        double[] room = new double[n]; for (int i = 0; i < n; i++) room[i] = r.nextGaussian();
        byte[][] quiet = mix(room, voice, from, to, Math.pow(10, -70 / 20.0), Math.pow(10, -50 / 20.0) / vr);
        check(openDuring(SpeechGate.voice(100, VoiceSteps.HANG_MS), quiet, 40, 70) >= 15, "a soft voice in a quiet room");
        check(openDuring(SpeechGate.voice(100, VoiceSteps.HANG_MS), mix(room, voice, 0, 0, Math.pow(10, -70 / 20.0), 0), 0, frames) == 0, "the quiet room alone");
        check(SpeechGate.VOICE_HZ == 300 && SpeechGate.VOICE_MARGIN == 6 && SpeechGate.VOICE_QUIETEST == -55, "the values the simulation chose");
    }
    private static double rms(double[] x, int from, int to) { return rms(x, from, to, false); }
    /** RMS over [from, to); active: only the samples of frames with sound (the voice's syllables, not its gaps). */
    private static double rms(double[] x, int from, int to, boolean active) {
        double sum = 0; int count = 0;
        for (int f = from; f + 1600 <= to; f += 1600) {
            double e = 0; for (int i = f; i < f + 1600; i++) e += x[i] * x[i];
            if (active && e / 1600 < 1e-9) continue;
            sum += e; count += 1600;
        }
        return Math.sqrt(sum / Math.max(1, count));
    }
    private static byte[][] mix(double[] noise, double[] voice, int from, int to, double ng, double vg) {
        int frames = noise.length / 1600; byte[][] out = new byte[frames][3200];
        for (int i = 0; i < frames * 1600; i++) {
            double v = noise[i] * ng + (i >= from && i < to ? voice[i] * vg : 0);
            short s = (short) Math.max(-32768, Math.min(32767, Math.round(v * 32767)));
            out[i / 1600][2 * (i % 1600)] = (byte) s; out[i / 1600][2 * (i % 1600) + 1] = (byte) (s >> 8);
        }
        return out;
    }
    /** Frames in [fromFrame, toFrame) the gate had open (sent). */
    private static int openDuring(SpeechGate g, byte[][] pcm, int fromFrame, int toFrame) {
        int open = 0;
        for (int i = 0; i < pcm.length; i++) { SpeechGate.Step st = g.push(pcm[i]); if (i >= fromFrame && i < toFrame && (g.open() || st.closed())) open++; }
        return open;
    }
    private static void quiet1205() throws Exception {
        // Suggesting endings are orders on the screen too.
        for (String w : new String[]{"와치리스트 들어가죠.", "와치리스트 들어가자", "관심종목 열죠", "차트 띄우죠", "LAES 누르죠", "설정 들어갑시다", "와치리스트 들어가 줘"})
            check(VoiceWords.screenOrder(w), "a screen order: " + w);
        for (String w : new String[]{"와치리스트 분석해 주죠", "LAES 어때", "뉴스 알려 줘"})
            check(!VoiceWords.screenOrder(w), "not a screen order: " + w);
        check(VoiceWords.appsNamed("트레이딩뷰 와치리스트 들어가죠").contains("트레이딩뷰"), "the app named before a suggesting order");
        // A finished job's line: no "눌러 봐" (there is nothing to tap in the bubble), in 해요체.
        same("TradingView 일 끝났어요.", VoiceControl.jobLine("TradingView 일 끝났어! 눌러 봐"), "done");
        same("폰 작업 일 끝났어요.", VoiceControl.jobLine("폰 작업 일 끝났어!"), "done, nothing to tap");
        same("TradingView 일은 막혔어요.", VoiceControl.jobLine("TradingView 일은 막혔어. 눌러서 봐 줘"), "stuck");
        // Only words that ask for voice conversation leave the mode.
        for (String w : new String[]{"음성 대화로 바꿔 줘", "음성대화 모드로 전환해 줘", "실시간 대화 모드 켜 줘", "대화 모드로 바꿔"}) {
            check(VoiceControl.switchSaid(w, false), "asks for it: " + w);
            check(VoiceControl.switchSaid(w, true), "an order, over music too: " + w);
            same(VoiceControl.Command.TO_VOICE, VoiceControl.command(w, false), "the mode's word: " + w);
        }
        check(VoiceControl.switchSaid("음성 대화 모드", false) && !VoiceControl.switchSaid("음성 대화 모드", true), "a name alone: only with nothing playing");
        for (String w : new String[]{"음성 대화 모드로 바꿔. 네, 그리고.", "음성 대화 모드로 바꾸자.", "음성 대화로 바꾸자.",
                "음성조작 모드에서 음성 대화로", "음성 대화로 바꿔줄래?", "음성 대화 모드."}) {
            String heard = VoiceWords.withoutPrompts(VoiceControl.clean(w));
            same("command:TO_VOICE", VoiceWords.local(heard, true, true, true, List.of(), (n, e) -> "", List.of(), false, true).kind(), w);
        }
        for (String w : new String[]{"음성조작 모드.", "음성 조작 모드로 바꾸자", "음성 대화 모드에서 음성 조작 모드로 전환해 줘"})
            same(VoiceControl.Command.TO_CONTROL, VoiceControl.command(w, true, true), w);
        for (String w : new String[]{"음성 대화로 바꾸지 마", "음성 조작 모드로 바꾸자고 했어", "‘음성 대화 모드’", "음성 대화 모드?",
                "음성 대화 모드로 바꿔. 네, 그리고 지도 열어", "다음은 음성 대화 모드", "음성 조작 모드가 뭐야?"})
            same(VoiceControl.Command.NONE, VoiceControl.command(w, true, true), w);
        for (String w : new String[]{"우리 실시간 대화를 시작해 볼까요 오늘의 첫 곡", "음성 대화 꺼 줘", "음성대화 모드 어떻게 켜?", "음성조작 모드로 바꿔", "와치리스트 들어가죠", "다음 곡", ""}) {
            check(!VoiceControl.switchSaid(w, false), "no switch: " + w);
            check(VoiceControl.command(w, false) != VoiceControl.Command.TO_VOICE, "not the switch command: " + w);
        }
        check(VoiceControl.command("음성 대화 꺼 줘", false) == VoiceControl.Command.STOP, "turning voice conversation off is still the end");
        // The briefing: short, nothing added after a cut.
        check(VoiceBrief.SPOKEN <= 300, "a briefing at most 300 letters aloud");
        StringBuilder many = new StringBuilder();
        for (int i = 1; i <= 20; i++) many.append("관심 목록의 ").append(i).append("번째 종목은 오늘 올랐어요. ");
        String said = VoiceBrief.spoken(many.toString());
        check(said.length() <= VoiceBrief.SPOKEN && said.endsWith("요.") && !said.contains("메인 대화"), "cut, nothing more said: " + said);
        String note = VoiceBrief.note("", "와치리스트 보여 줘");
        check(!note.contains("say in one sentence that nothing on the phone's screen was changed") && note.contains("do not talk about the phone's screen"), "no sentence about the phone's screen");
    }

    private static void day1205() throws Exception {
        JSONObject home = new JSONObject().put("act", "do").put("tool", "phone_key").put("key", "home");
        check(!VoiceControl.dropped(home, true, "홈 홈으로 가 줘. 홈 화면"), "an order naming home, then a name heard after it: done over music");
        check(VoiceWords.orderedFor(home, "홈 홈으로 가 줘. 홈 화면"), "the order is one sentence of it");
        check(VoiceControl.dropped(home, true, "홈 화면"), "a name alone over music, voice unknown: dropped as before");
        check(!VoiceControl.dropped(home, true, "홈 화면", true), "the same name in 준's checked voice: done");
        check(VoiceControl.dropped(home, true, "집에 가고 싶어", true), "words naming no key, even in the owner's voice: dropped");
        check(VoiceControl.dropped(home, true, "사랑해 줘. 홈 화면"), "an order naming something else, then the key's name: still a name");
        JSONObject turn = new JSONObject().put("act", "do").put("tool", "rotation").put("mode", "portrait");
        check(VoiceControl.dropped(turn, true, "세로 화면"), "a video's \"세로 화면\": dropped");
        check(!VoiceControl.dropped(turn, true, "세로 화면", true), "in 준's voice: done");
        check(VoiceControl.dropped(turn, false, "가 줘. 다음", true), "naming nothing: dropped, owner or not");

        // An order on the screen in front, handed over: a phone job there.
        for (String w : new String[]{"와치리스트 켜 줘, 트레이딩뷰에서.", "왓챠리스트 켜 줘.", "트레이딩뷰 와치리스트 켜줘 눌러줘.", "트레이딩 뷰 와치 리스트 눌러 줘.", "설정 열어 줘", "차트 띄워 줘"})
            check(VoiceWords.screenOrder(w), "an order on the screen: " + w);
        for (String w : new String[]{"트레이딩뷰의 실스크 차트 분석해 줘.", "오늘 뉴스 알려 줘", "LAES 주가 어때?", "화면 가져와.", "실스크 실스크", "엔비디아 실적 요약해 줘", "와치리스트 종목 뭐야?", ""})
            check(!VoiceWords.screenOrder(w), "a question or no order, still the main chat's: " + w);

        // The button said in Korean, shown in English (or by its Korean name), the app's name and the order inside left out.
        JSONObject tv = new JSONObject().put("snapshot_id", "s9").put("app", "com.tradingview.tradingviewapp").put("elements", new org.json.JSONArray()
            .put(new JSONObject().put("id", "e1").put("text", "Watchlist").put("flags", "click"))
            .put(new JSONObject().put("id", "e2").put("text", "Chart").put("flags", "click"))
            .put(new JSONObject().put("id", "e3").put("desc", "Explore, Tab 3 of 5").put("flags", "click"))
            .put(new JSONObject().put("id", "e4").put("text", "Menu").put("flags", "click"))
            .put(new JSONObject().put("id", "e5").put("text", "SEALSQ Corp").put("flags", "click")));
        for (String said : new String[]{"트레이딩뷰 와치리스트 켜줘", "트레이딩 뷰 와치 리스트", "와치리스트", "워치리스트", "왓챠리스트", "관심 종목", "Watchlist"}) {
            JSONObject hit = VoiceDecision.pressed(tv, said);
            same("e1", hit == null ? "" : hit.optString("element"), "Watchlist for ‘" + said + "’");
        }
        same("e2", String.valueOf(VoiceDecision.pressed(tv, "차트") == null ? "" : VoiceDecision.pressed(tv, "차트").optString("element")), "차트 is Chart (an r after a vowel unsaid)");
        same("e3", String.valueOf(VoiceDecision.pressed(tv, "익스플로어") == null ? "" : VoiceDecision.pressed(tv, "익스플로어").optString("element")), "익스플로어 is the part ‘Explore’ of a tab's description");
        same("e4", String.valueOf(VoiceDecision.pressed(tv, "메뉴 열어 줘") == null ? "" : VoiceDecision.pressed(tv, "메뉴 열어 줘").optString("element")), "메뉴, the order inside left out");
        check(VoiceDecision.pressed(tv, "트레이딩뷰") == null, "the app's own name presses nothing");
        check(VoiceDecision.pressed(tv, "알림") == null, "nothing like it: none");
        check(VoiceDecision.alike("세팅", "settings") && VoiceDecision.sounds("세팅", "settings"), "세팅 sounds like settings");
        check(!VoiceDecision.sounds("엄마", "menu") && !VoiceDecision.sounds("리스트", "chart"), "unlike words are not alike");
        // Exact words still come first: an exact 검색 and an English Search on one screen are not two.
        JSONObject both = new JSONObject().put("snapshot_id", "s10").put("elements", new org.json.JSONArray()
            .put(new JSONObject().put("id", "e1").put("text", "검색").put("flags", "click"))
            .put(new JSONObject().put("id", "e2").put("text", "Search").put("flags", "click")));
        same("e1", VoiceDecision.pressed(both, "검색").optString("element"), "the exact word wins over its other name");
        // Two different controls at the same step are not one.
        JSONObject two = new JSONObject().put("snapshot_id", "s11").put("elements", new org.json.JSONArray()
            .put(new JSONObject().put("id", "e1").put("text", "Watchlist").put("flags", "click"))
            .put(new JSONObject().put("id", "e2").put("text", "관심종목").put("flags", "click")));
        check(VoiceDecision.pressed(two, "와치리스트") == null, "Watchlist and 관심종목 both: not one");
        // The old cases hold (record0129's screen): a run of the words never makes a second 확인 one.
        JSONObject map = new JSONObject().put("snapshot_id", "s7").put("elements", new org.json.JSONArray()
            .put(new JSONObject().put("id", "e4").put("desc", "확인").put("flags", "click"))
            .put(new JSONObject().put("id", "e5").put("text", "확인").put("flags", "click"))
            .put(new JSONObject().put("id", "e1").put("text", "길찾기").put("flags", "click")));
        check(VoiceDecision.pressed(map, "확인 버튼") == null, "two 확인 stay the model's");
        same("e1", VoiceDecision.pressed(map, "네이버 지도 길 찾기").optString("element"), "길 찾기 inside longer words");

        // The same hand-over asked again while it is answered: not handed over twice.
        check(VoiceBrief.again("와치리스트 켜 줘, 트레이딩뷰에서.", "트레이딩뷰 와치리스트 켜줘"), "the same, said another way");
        check(VoiceBrief.again("트레이딩뷰의 실스크 차트 분석해 줘.", "트레이딩뷰 실스크 차트 분석해 줘"), "the same analysis");
        check(!VoiceBrief.again("트레이딩뷰의 실스크 차트 분석해 줘.", "오늘 날씨 알려 줘"), "another question goes");
        check(!VoiceBrief.again("엔비디아 실적 알려 줘", "테슬라 뉴스 알려 줘"), "another company goes");
        // 준's screenshot: from the home screen "트레이딩뷰 와치리스트 …" went to the main chat, which opened its own browser tab.
        check(VoiceWords.appsNamed("트레이딩뷰 와치리스트 열어 줘.").equals(java.util.List.of("트레이딩뷰")), "the app said first: " + VoiceWords.appsNamed("트레이딩뷰 와치리스트 열어 줘."));
        check(VoiceWords.appsNamed("트레이딩 뷰 와치 리스트 눌러 줘.").equals(java.util.List.of("트레이딩 뷰", "트레이딩")), "the app said in two words: " + VoiceWords.appsNamed("트레이딩 뷰 와치 리스트 눌러 줘."));
        check(VoiceWords.appsNamed("와치리스트 켜 줘, 트레이딩뷰에서.").equals(java.util.List.of("트레이딩뷰")), "the app said after: " + VoiceWords.appsNamed("와치리스트 켜 줘, 트레이딩뷰에서."));
        check(VoiceWords.appsNamed("트레이딩뷰 와치리스트 켜줘 눌러줘.").contains("트레이딩뷰"), "two verbs: " + VoiceWords.appsNamed("트레이딩뷰 와치리스트 켜줘 눌러줘."));
        check(VoiceWords.appsNamed("왓챠리스트 켜 줘.").isEmpty(), "no app named: the app in front or the main chat, as before");
        check(VoiceWords.appsNamed("트레이딩뷰 열어 줘").isEmpty(), "the app alone is opening it (VoiceWords.local), not an order inside it");
        check(VoiceWords.appsNamed("트레이딩뷰의 실스크 차트 분석해 줘.").isEmpty(), "an analysis is not an order on a screen");
        java.util.Map<String, String> alias = java.util.Map.of("트레이딩뷰", "tradingview", "트뷰", "tradingview");
        java.util.List<String> apps = java.util.List.of("TradingView", "네이버 지도", "YouTube Music", "카카오톡");
        check("TradingView".equals(dev.jun.gyeot.core.AppNames.one("트레이딩뷰", apps, alias, true)), "트레이딩뷰 is TradingView by its alias");
        check("TradingView".equals(dev.jun.gyeot.core.AppNames.one("트레이딩 뷰", apps, alias, true)), "said in two words too");
        check(dev.jun.gyeot.core.AppNames.one("와치리스트", apps, alias, true) == null, "a word that is no app's name is none");
        String note = VoiceBrief.note("", "트레이딩뷰 와치리스트 열어 줘");
        check(note.contains("browser's tab is not the phone's screen") && note.contains("do not do it in the browser"), "the main chat does not press in its own tab");
    }

    private static void dial1205() {
        same("01012345678", DialCall.digits("010-1234-5678"), "a number's digits");
        same("01012345678", DialCall.digits("+82 10-1234-5678"), "+82 is 0");
        check(DialCall.shows("010-1234-5678", "01012345678"), "the dialer's own grouping");
        check(DialCall.shows("+82 10 1234 5678", "010-1234-5678"), "+82 on the dialer");
        check(DialCall.shows("(010) 1234-5678", "010-1234-5678"), "brackets");
        check(!DialCall.shows("010-1234-5679", "010-1234-5678"), "another number is not pressed for");
        check(!DialCall.shows("엄마 010-1234-5678", "010-1234-5678"), "a recent-calls row holding the number is not the number dialed");
        check(!DialCall.shows("0101234567", "010-1234-5678"), "one digit short");
        check(!DialCall.shows("12", "12"), "too short to tell");
        for (String b : new String[]{"통화", "음성 통화", "음성통화", "Call", "call", "전화 걸기", "발신"}) check(DialCall.button("", b) || DialCall.button(b, ""), "the call button: " + b);
        for (String b : new String[]{"영상 통화", "통화 기록", "통화 종료", "통화 설정", "Video call", "최근 통화", "통화 연결음"}) check(!DialCall.button("", b) && !DialCall.button(b, ""), "never " + b);
        check(DialCall.button("", "통화"), "a button with no text, by its description");
        check(!DialCall.button("키패드", "통화"), "its words first: a 키패드 tab described 통화 is not it");
        check(DialCall.calling("통화 종료", "") && DialCall.calling("", "End call"), "the call screen");
        // Before the press: only the number and the button together; after it: never a second press.
        same(DialCall.Step.PRESS, DialCall.next(false, true, true, false, false), "the number and its button: pressed");
        same(DialCall.Step.WAIT, DialCall.next(false, false, true, false, false), "the button without the number: waited for");
        same(DialCall.Step.WAIT, DialCall.next(false, true, false, false, false), "the number without the button: waited for");
        same(DialCall.Step.FAILED, DialCall.next(false, false, true, false, true), "time up with no number: not pressed");
        same(DialCall.Step.PLACED, DialCall.next(true, true, true, true, false), "the call screen: placed");
        same(DialCall.Step.PLACED, DialCall.next(true, false, false, false, false), "the dialer gave way: placed");
        same(DialCall.Step.WAIT, DialCall.next(true, true, true, false, false), "a slow phone still on the dialer: waited for, never pressed again");
        same(DialCall.Step.FAILED, DialCall.next(true, true, true, false, true), "still the dialer at the end: said, not pressed again");
        check(DialCall.why(false, true, false, 8000, "엄마 / 키패드").contains("번호가 안 보여서 누르지 않았어요 · 보인 글자: 엄마 / 키패드"), "why: the number not seen");
        check(DialCall.why(false, false, false, 8000, "").contains("전화 앱이 8초 안에 안 떴어요"), "why: no dialer");
        check(DialCall.why(true, true, true, 8000, "").contains("통화를 눌렀지만"), "why: pressed, no call screen");
    }
    private static void reach1204() {
        same("엄마", OwnerReach.call("엄마한테 전화해 줘").who(), "a call to someone");
        same("엄마", OwnerReach.call("우리 엄마한테 전화 좀 해 줘.").who(), "우리 and 좀");
        same("엄마", OwnerReach.call("엄마 전화 걸어 줘").who(), "no particle");
        same("김 과장", OwnerReach.call("김 과장님께 전화 걸어 줘").who(), "님께");
        same("아빠", OwnerReach.call("아빠한테 통화해").who(), "통화해");
        for (String no : new String[]{"전화해 줘", "나한테 전화해 줘", "엄마한테 전화해서 돈 보내 달라고 해", "엄마한테 전화했어", "엄마가 전화했어?", "전화 왔어?", "엄마한테 전화할까", "엄마한테 전화해 줘 그리고 문자도"})
            check(OwnerReach.call(no) == null, "not a call said whole: " + no);
        String[][] kakao = {
            {"엄마한테 카톡으로 곧 도착 보내 줘", "엄마", "곧 도착"}, {"엄마한테 카톡 곧 도착이라고 보내 줘", "엄마", "곧 도착"},
            {"엄마한테 곧 도착이라고 카톡 보내 줘", "엄마", "곧 도착"}, {"카톡으로 엄마한테 곧 도착 보내 줘", "엄마", "곧 도착"},
            {"엄마한테 카톡 보내 줘 곧 도착이라고", "엄마", "곧 도착"}, {"엄마한테 카톡으로 사랑해라고 보내 줘.", "엄마", "사랑해"},
            {"여보한테 카톡으로 10분 뒤 도착 보내", "여보", "10분 뒤 도착"}, {"김 과장님한테 카카오톡으로 지금 출발합니다라고 보내 주세요", "김 과장", "지금 출발합니다"},
            {"엄마한테 곧 간다고 카톡 해 줘", "엄마", "곧 간다"}};
        for (String[] k : kakao) {
            OwnerReach.Kakao got = OwnerReach.kakao(k[0]);
            check(got != null, "a 카톡 said whole: " + k[0]);
            same(k[1], got.who(), "who in " + k[0]); same(k[2], got.text(), "what in " + k[0]);
        }
        for (String no : new String[]{"엄마한테 카톡 좀 보내 줘", "엄마한테 카톡으로 보내 줘", "카톡 보내 줘", "단톡방에 카톡으로 안녕 보내 줘", "엄마한테 카톡으로 사진 올려 줘",
                "엄마한테 카톡으로 송금해 줘", "엄마한테 카톡으로 만원 보내 줘 계좌로", "카톡 열어 줘", "엄마한테 카톡 왔어?", "엄마한테 카톡으로 곧 도착 보냈어", "모두에게 카톡으로 안녕 보내 줘"})
            check(OwnerReach.kakao(no) == null, "not a 카톡 to send now: " + no);
        JSONObject call = obj("tool", "call", "who", "엄마");
        check(OwnerReach.direct(call, false, "엄마한테 전화해 줘", true), "the owner's call is placed");
        check(!OwnerReach.direct(call, false, "엄마한테 전화해 줘", false), "an unchecked voice: the old way");
        check(OwnerReach.direct(call, true, "엄마한테 전화해 줘", true), "over music, said as an order");
        check(!OwnerReach.direct(call, true, "엄마한테 전화해 줘 오늘 밤에", true), "over music, not ending as an order (a song sung along)");
        check(!OwnerReach.direct(obj("tool", "call"), false, "전화해 줘", true), "a call to no one");
        JSONObject job = obj("tool", "phone_job", "app", "카카오톡", "request", "엄마에게 곧 도착 보내기");
        check(OwnerReach.direct(job, false, "엄마한테 카톡으로 곧 도착 보내 줘", true), "the owner's 카톡");
        check(OwnerReach.direct(obj("tool", "share", "app", "카카오톡", "text", "곧 도착"), false, "엄마한테 카톡으로 곧 도착 보내 줘", true), "a share the model picked is the same 카톡");
        check(!OwnerReach.direct(job, false, "카톡으로 뭐 좀 보내 줘", true), "who and what not said: the old way");
        check(!OwnerReach.direct(obj("tool", "phone_job", "app", "쿠팡", "request", "장바구니 결제"), false, "쿠팡 결제해 줘", true), "money is never direct");
        check(!OwnerReach.direct(obj("tool", "phone_job", "app", "인스타그램", "request", "사진 올리기"), false, "인스타에 사진 올려 줘", true), "a post is never direct");
        check(!OwnerReach.direct(obj("tool", "open_app", "app", "카카오톡"), false, "카톡 열어 줘", true), "only calls and messages");
        check(OwnerReach.direct(OwnerReach.fast("엄마한테 카톡으로 곧 도착 보내 줘"), false, "엄마한테 카톡으로 곧 도착 보내 줘", true), "our own job (its ‘단톡방에는 보내지 말고’) is direct");
        JSONObject made = OwnerReach.act(obj("tool", "share", "app", "카카오톡", "text", "곧"), "엄마한테 카톡으로 곧 도착 보내 줘");
        same("phone_job", made.optString("tool"), "the 카톡 is the phone job that sends it");
        same("카카오톡", made.optString("app"), "in KakaoTalk");
        check(made.optString("request").contains("‘곧 도착’") && made.optString("request").contains("1:1") && made.optString("request").contains("같은 이름이 여럿이면 보내지 말고"), "the request: the words as said, the 1:1 room, stop when unsure: " + made);
        same(call, OwnerReach.act(call, "엄마한테 전화해 줘"), "a call stays a call");
        same("call", OwnerReach.fast("엄마한테 전화해 줘").optString("tool"), "a call needs no AI");
        same("phone_job", OwnerReach.fast("엄마한테 곧 도착이라고 카톡 보내 줘").optString("tool"), "nor a 카톡 said whole");
        check(OwnerReach.fast("엄마 보고 싶다") == null, "anything else goes to the AI");
        same("‘엄마’에게 카톡 보내는 중이에요 · 끝나면 알려 드려요", OwnerReach.sending(new OwnerReach.Kakao("엄마", "곧 도착")), "the line");
        // The question a call asked over music: its yes places it (VoiceControl's question stays as it was).
        check(VoiceControl.confirmQuestion(call).startsWith("엄마에게 전화 걸까요?"), "the question");
    }
    /**
     * 2026-12-09 09:19 (폰 조작 off, Chrome in front): "크롬 브라우저 새 탭 열어줘." found ‘새 탭’ with 폰 조작 switched on for the
     * find, which then posted its switch-off; the press right after saw it still on and held nothing; the switch-off ran under
     * the press: "‘새 탭’ 못 눌렀어요 · 폰 조작이 중지되어 이전 요청을 취소했어요." Each press now holds (core/OneHold): only the last
     * to let go switches off, and only what was switched on here.
     */
    /** 화면 캡처 by voice (준, 2026-12-10: "음성조작으로 화면 캡쳐 할 수 있게해줘"): the word with its verb, at once, while music plays too. */
    /**
     * 2026-12-10 06:16–06:18 (준의 폰 기록): Gemini Transcribe Live 1 wrote 최소 너비 as "재생 너비" three times (Whisper beside it
     * heard "최소 너비"); Liquid ignored 41–68% and GPT did nothing. "휴대폰 화면 너비 700으로 바꿔 줘" became a phone job that would
     * not open the developer options. Now a width said in dp with 너비 at the start is 최소 너비's, at once (no AI).
     */
    private static void width0616() {
        for (Object[] w : new Object[][]{{"재생 너비 750으로 해 줘.", 750}, {"재생 너비 750", 750}, {". 재생 너비 750으로 변경.", 750}, {"재생 너비 750으로 변경.", 750},
            {"휴대폰 화면 너비 700으로 바꿔 줘.", 700}, {"화면 너비 칠백으로 바꿔 줘", 700}, {"최소 너비 750", 750}, {"너비 600으로 해 줘", 600}, {"폰 화면 너비 820으로 맞춰 줘", 820}}) {
            SmallestWidth.Ask a = SmallestWidth.read((String) w[0]);
            check(a != null && SmallestWidth.Ask.SET.equals(a.how()) && a.value() == (int) w[1], "최소 너비 to " + w[1] + ": " + w[0] + " → " + a);
            VoiceWords.Local l = VoiceWords.local((String) w[0], false, true, false, java.util.List.of(), (n, e) -> "");
            check("do".equals(l.kind()) && "screen_width".equals(l.act().optString("tool")) && l.act().optInt("value") == (int) w[1], "at once, music or not: " + w[0] + " → " + l.act());
        }
        for (String w : new String[]{"표 너비 500으로 해 줘", "엑셀 열 너비 120으로 해 줘", "창 너비 800으로 해 줘", "재생 너비 50으로 해 줘", "화면 너비 몇이야?", "화면 너비 700이야?",
            "재생 시간 750초", "화면 너비 2400으로 바꿔 줘", "재생 너비 750 줄여 줘", "750으로 해 줘", "그 사람 너비 700으로 넓다고 했어"})
            check(SmallestWidth.read(w) == null, "not 최소 너비 set: " + w + " → " + SmallestWidth.read(w));
        // The name said, a step still a step.
        SmallestWidth.Ask step = SmallestWidth.read("최소 너비 50 줄여 줘");
        check(step != null && "down".equals(step.how()) && step.value() == 50, "a step: " + step);
    }

    /** 2026-12-11 13:14: split screen said is done with no AI (one app beside the front one, or two), each name an installed app. */
    /**
     * 2026-12-11 (준: "클로드앱과 클로드듀엣앱을 구분못해", "클로드듀엣앱을 자꾸 클로드를 열어서 음성대화를 켜"): Claude Duet is
     * Anthropic's second app, shown as "Claude Duet". No label was "클로드듀엣" nor began with it nor sounded like it (Hangul
     * against Latin), so the model chose, and 클로드 was all it heard: Claude, its voice chat on. Each word said now meets a
     * word of the label: the alias (클로드 claude) or the loanword's sound (듀엣 duet, 뮤직 music).
     */
    private static void duet1211() {
        java.util.Map<String, String> al = java.util.Map.of("클로드", "claude", "유튜브", "youtube", "크롬", "chrome", "카톡", "카카오톡");
        List<String> apps = List.of("Claude", "Claude Duet", "ChatGPT", "Gemini", "YouTube", "YouTube Music", "Chrome", "카카오톡", "카카오맵", "Netflix", "Telegram", "Discord", "TMAP", "X");
        for (String[] w : new String[][]{{"클로드", "Claude"}, {"클로드 앱", "Claude"}, {"클로드 듀엣", "Claude Duet"}, {"클로드듀엣", "Claude Duet"},
                {"클로드 듀엣 앱", "Claude Duet"}, {"클로드듀엣앱", "Claude Duet"}, {"듀엣", "Claude Duet"}, {"Claude 듀엣", "Claude Duet"},
                {"유튜브 뮤직", "YouTube Music"}, {"유튜브", "YouTube"}, {"넷플릭스", "Netflix"}, {"텔레그램", "Telegram"}, {"디스코드", "Discord"}})
            same(w[1], dev.jun.gyeot.core.AppNames.one(w[0], apps, al, false), "the app said: " + w[0]);
        for (String w : new String[]{"클로드", "클로드 듀엣", "클로드듀엣앱", "유튜브 뮤직"})
            same(dev.jun.gyeot.core.AppNames.one(w, apps, al, false), dev.jun.gyeot.core.AppNames.one(w, apps, al, true), "while a song plays too: " + w);
        same(null, dev.jun.gyeot.core.AppNames.one("듀엣", apps, al, true), "while a song plays a lone 듀엣 is a lyric's");
        for (String w : new String[]{"다크 모드", "모델 변경 메뉴", "티비", "에어컨", "노래", "하늘", "듀엣 곡", "클로드 모네", "카카오"})
            same(null, dev.jun.gyeot.core.AppNames.one(w, apps, al, false), "no app: " + w);
        // Claude alone installed: 클로드 듀엣 is not Claude.
        same(null, dev.jun.gyeot.core.AppNames.one("클로드 듀엣", List.of("Claude", "Chrome"), al, false), "no Claude Duet, not Claude");
        // Were it shown as Duet: the maker's name then the app's own word.
        List<String> duet = List.of("Claude", "Duet", "YouTube");
        for (String w : new String[]{"클로드 듀엣", "클로드듀엣", "듀엣"}) same("Duet", dev.jun.gyeot.core.AppNames.one(w, duet, al, false), "shown as Duet: " + w);
        same("Claude", dev.jun.gyeot.core.AppNames.one("클로드", duet, al, false), "클로드 is still Claude");
        // The model's open_app "Claude" for "클로드 듀엣 열어 줘": the owner's words win; "클로드 열어 줘" keeps Claude.
        same("Claude Duet", dev.jun.gyeot.core.AppNames.insteadOf("Claude", "클로드 듀엣", apps, al), "the words said, not the model's Claude");
        same(null, dev.jun.gyeot.core.AppNames.insteadOf("Claude", "클로드", apps, al), "클로드 said: Claude stays");
        same(null, dev.jun.gyeot.core.AppNames.insteadOf("Claude Duet", "클로드 듀엣", apps, al), "already the one said");
        same("YouTube Music", dev.jun.gyeot.core.AppNames.insteadOf("YouTube", "유튜브 뮤직", apps, al), "유튜브 뮤직 said, YouTube chosen");
        check(dev.jun.gyeot.core.AppNames.sameName("클로드 듀엣", "Claude Duet", al), "word for word the label");
        check(!dev.jun.gyeot.core.AppNames.sameName("클로드", "Claude Duet", al), "half the label is not it");
        // Two apps shown by one name: the package says which.
        check(dev.jun.gyeot.core.AppNames.namedBy("클로드 듀엣", "Claude com anthropic duet", al), "듀엣 in the package");
        check(!dev.jun.gyeot.core.AppNames.namedBy("클로드 듀엣", "Claude com anthropic claude", al), "not in Claude's");
        // Whole orders, no model asked.
        java.util.function.BiFunction<String, Boolean, String> app = (n, exact) -> dev.jun.gyeot.core.AppNames.one(n, apps, al, exact);
        for (String[] w : new String[][]{{"클로드 듀엣 앱 열어 줘", "Claude Duet"}, {"클로드듀엣 켜 줘", "Claude Duet"}, {"클로드 듀엣 열어줄래?", "Claude Duet"},
                {"클로드 듀엣 앱 들어가 줘", "Claude Duet"}, {"듀엣 열어 줘", "Claude Duet"}, {"클로드 열어 줘", "Claude"}}) {
            dev.jun.gyeot.core.VoiceWords.Local l = dev.jun.gyeot.core.VoiceWords.local(w[0], false, false, false, List.of(), app);
            same("open_app", l.act() == null ? null : l.act().optString("tool"), "opened with no model: " + w[0]);
            same(w[1], l.act() == null ? null : l.act().optString("app"), "the app: " + w[0]);
        }
        dev.jun.gyeot.core.VoiceWords.Local shut = dev.jun.gyeot.core.VoiceWords.local("클로드 듀엣 꺼 줘", false, false, false, List.of(), app);
        same("Claude Duet", shut.act() == null ? null : shut.act().optString("app"), "and closed by its name");
    }
    private static void split1211() {
        java.util.Map<String, String> apps = java.util.Map.of("트레이딩뷰", "TradingView", "네이버 지도", "네이버 지도", "네이버지도", "네이버 지도", "유튜브", "YouTube", "카톡", "카카오톡", "크롬", "Chrome");
        java.util.function.BiFunction<String, Boolean, String> app = (n, exact) -> apps.get(n.strip());
        for (Object[] w : new Object[][]{
                {"트레이딩뷰를 화면 분할로 띄워 줄래? 트레이딩뷰 화면 분할로", List.of("TradingView")},
                {"트레이딩뷰와 네이버 지도를 화면 분할로 띄워줄래?", List.of("TradingView", "네이버 지도")},
                {"트레이딩뷰 화면 분할로", List.of("TradingView")},
                {"유튜브랑 카톡 화면 분할해 줘", List.of("YouTube", "카카오톡")},
                {"화면 분할로 유튜브랑 크롬 띄워 줘", List.of("YouTube", "Chrome")},
                {"네이버지도하고 트레이딩뷰 나란히 띄워 줘", List.of("네이버 지도", "TradingView")},
                {"카톡 분할 화면으로 열어 줘", List.of("카카오톡")},
                {"유튜브, 크롬 반반으로 띄워 줘", List.of("YouTube", "Chrome")},
                {"어 트레이딩뷰랑 유튜브 같이 화면 분할로 켜 줘", List.of("TradingView", "YouTube")}}) {
            String words = (String) w[0];
            VoiceWords.Local l = VoiceWords.local(words, false, false, false, List.of(), app);
            check("do".equals(l.kind()) && "split_screen".equals(l.act().optString("tool")) && l.act().optJSONArray("apps").toList().equals(w[1]),
                "split at once: " + words + " → " + l.act());
        }
        // No split: a question about it, no app named, an app not on the phone, the same app twice, words that only hold 분할.
        for (String words : new String[]{"화면 분할 어떻게 해?", "화면 분할 방법 알려 줘", "화면 분할로 띄워 줘", "이거 화면 분할로 해 줘", "두 개 화면 분할로 띄워 줘",
                "인스타그램 화면 분할로 띄워 줘", "유튜브랑 유튜브 화면 분할", "분할 납부 해 줘", "화면 분할 왜 안 돼", "트레이딩뷰 열어 줘"}) {
            VoiceWords.Local l = VoiceWords.local(words, false, false, false, List.of(), app);
            check(l.act() == null || !"split_screen".equals(l.act().optString("tool")), "no split: " + words + " → " + l.act());
        }
        // "내비 전체 화면으로" (no verb) is full screen at once, the navigation's app brought back whole (BuddyActs).
        for (String words : new String[]{"내비 전체 화면으로", "네비 전체 화면으로 해 줘", "지도 전체화면으로 켜 줘", "길안내 화면 전체 화면으로", "네이버 지도 전체 화면으로 해 줘"}) {
            String[] k = VoiceWords.key(words);
            check(k != null && "video_fullscreen".equals(k[0]) && "true".equals(k[2]), "the navigation whole: " + words + " → " + (k == null ? null : String.join(",", k)));
            check(dev.jun.gyeot.core.VideoScreen.meansNavigation(words), "the navigation named: " + words);
        }
        for (String words : new String[]{"전체 화면으로", "유튜브 전체 화면", "영상 전체 화면으로"})
            check(VoiceWords.key(words) == null || !dev.jun.gyeot.core.VideoScreen.meansNavigation(words), "no navigation in: " + words);
        check(!dev.jun.gyeot.core.VideoScreen.meansNavigation("유튜브 전체 화면으로 해 줘"), "a video is a video");
        // A job whose end was never seen: said as that, never the check's note to the model.
        String end = dev.jun.gyeot.core.PhoneTools.unconfirmed(3, "‘Split screen’ 못 눌렀어요. phone_screen으로 다시 읽어 주세요.");
        check(end.startsWith("끝까지 됐는지 화면에서 확인하지 못했어요 · 3단계 함 · 안 된 것: ‘Split screen’ 못 눌렀어요") && !end.contains("phone_screen") && !end.contains("완료 근거"), end);
        check("끝까지 됐는지 화면에서 확인하지 못했어요".equals(dev.jun.gyeot.core.PhoneTools.unconfirmed(0, "")), "no steps, no miss");
        // Whisper reading the hint list back over music (13:13:49, twice): an echo, however long the sound.
        String prompt = VoiceControl.whisperPrompt(List.of("TradingView", "사천집", "정남진물과학관", "외갓집", "모다아울렛"));
        check(dev.jun.gyeot.core.VoiceHints.echo("사천집, 정남진물과학관, 외갓집, 모다아울렛", prompt, 20_000), "the list read back: " + prompt);
        check(!dev.jun.gyeot.core.VoiceHints.echo("사천집으로 가자", prompt, 3_000), "a place said is no echo");
        check(!dev.jun.gyeot.core.VoiceHints.echo("사천집, 그리고 회사", prompt, 3_000), "a list with words of its own is no echo");
    }

    private static void shot1210() {
        for (String w : new String[]{"화면 캡처해 줘", "캡쳐해", "캡처 좀 해 줘", "지금 화면 캡처해 줘", "스크린샷 찍어 줘", "스샷 하나 찍어 줘", "캡처 떠 줘",
                "화면 찍어 줘", "스크린샷 해 줄래?", "화면캡쳐 부탁해", "내 폰 화면 캡처해", "캡처하자", "얼른 캡처해 줘", "스크린 캡처 해 주세요"}) {
            String[] k = VoiceWords.key(w);
            check(k != null && "phone_key".equals(k[0]) && "screenshot".equals(k[2]), "a screenshot: " + w + " → " + (k == null ? null : String.join(",", k)));
            for (boolean playing : new boolean[]{false, true}) {
                VoiceWords.Local l = VoiceWords.local(w, false, playing, false, List.of(), null);
                check(l.act() != null && "phone_key".equals(l.act().optString("tool")) && "screenshot".equals(l.act().optString("key")), "at once" + (playing ? " over music" : "") + ": " + w + " → " + l);
            }
        }
        // Not a screenshot: the name alone, a question, what was captured, a capture to do something with, the camera.
        for (String w : new String[]{"화면 캡처", "캡처", "스크린샷 어디 있어?", "캡처한 거 보여 줘", "캡처해서 분석해 줘", "캡처 기능 어떻게 써?", "사진 찍어 줘", "셀카 찍어 줘",
                "화면 녹화해 줘", "캡처 화면 지워 줘"}) {
            String[] k = VoiceWords.key(w);
            check(k == null || !"screenshot".equals(k[2]), "not a screenshot: " + w);
        }
        JSONObject shot = obj("tool", "phone_key", "key", "screenshot");
        check(VoiceControl.harmless(shot), "a screenshot is not asked about");
        check(VoiceWords.namesAct(shot, "화면 캡처") && VoiceWords.namesAct(shot, "스샷") && !VoiceWords.namesAct(shot, "홈 화면"), "names it");
        check(VoiceControl.dropped(shot, true, "오늘 날씨 좋다") && !VoiceControl.dropped(shot, false, "화면 캡처"), "a model's screenshot for other words is dropped; named, done");
        check(VoiceDecision.options("화면 캡처해 줘", List.of(), null, List.of(), false, "", false).criteria().containsKey("take_screenshot"), "디시전 can pick it");
    }
    private static void hold0919() {
        dev.jun.gyeot.core.PhoneGate gate = new dev.jun.gyeot.core.PhoneGate();
        dev.jun.gyeot.core.OneHold hold = new dev.jun.gyeot.core.OneHold(gate);
        long none = dev.jun.gyeot.core.OneHold.NONE;
        // The find holds, the press holds (no second switch-on), the find lets go first: the press's ticket still stands.
        long find = hold.take(gate::arm);
        check(find != none && gate.armed() && hold.holds() == 1, "the find switches 폰 조작 on");
        long generation = gate.generation();
        long press = hold.take(gate::arm);
        check(press == find && hold.holds() == 2 && gate.generation() == generation, "the press holds the same, nothing switched again");
        long ticket = gate.ticket();
        check(!hold.letGo(find), "the find lets go: not the last, nothing switched off");
        gate.check(ticket);   // (before: "폰 조작이 중지되어 이전 요청을 취소했어요" here)
        check(hold.letGo(press) && hold.holds() == 0, "the press, the last: switched off after it");
        gate.stop();
        // In the order the press now runs (inside the find): the press lets go first, the find last.
        long a = hold.take(gate::arm), b = hold.take(gate::arm);
        check(!hold.letGo(b) && hold.letGo(a), "the last to let go switches off, whichever");
        gate.stop();
        // A switch-off that did run before the press's hold: the press switches 폰 조작 on again and its ticket stands.
        long early = hold.take(gate::arm);
        check(hold.letGo(early), "alone, its let go switches off");
        gate.stop();
        long late = hold.take(gate::arm);
        check(late != none && late != early && gate.armed(), "on again for the press");
        long t2 = gate.ticket(); gate.check(t2);
        check(!hold.letGo(early), "an old hold counts for nothing");
        check(hold.letGo(late), "the press's own let go switches off");
        gate.stop();
        // 폰 조작 on from elsewhere (준's switch, the voice assistant): nothing held, never switched off here.
        gate.arm();
        long theirs = hold.take(gate::arm);
        check(theirs == none && hold.holds() == 0, "on from elsewhere: no hold");
        check(!hold.letGo(theirs) && gate.armed(), "and its let go switches nothing off");
        gate.stop();
        // Switched off and on again elsewhere while held: the hold's let go leaves it on.
        long mine = hold.take(gate::arm);
        gate.stop(); gate.arm();
        check(!hold.letGo(mine) && gate.armed(), "on again elsewhere: left on");
        gate.stop();
        // Switched off elsewhere while held, then a new press: the old hold's let go does not end the new press's.
        long old = hold.take(gate::arm);
        gate.stop();
        long fresh = hold.take(gate::arm);
        check(fresh != old && hold.holds() == 1, "a new hold after the stop");
        check(!hold.letGo(old) && hold.holds() == 1 && gate.armed(), "the old hold's let go leaves the new press's");
        check(hold.letGo(fresh), "the new press's switches off");
        gate.stop();
        // An arm that does not switch on (locked phone: it throws; or it leaves the gate off): nothing held.
        try { hold.take(() -> { throw new IllegalStateException("잠금 화면"); }); check(false, "the arm's refusal goes up"); }
        catch (IllegalStateException locked) { check(hold.holds() == 0 && !gate.armed(), "a refused arm holds nothing"); }
        check(hold.take(() -> {}) == none && hold.holds() == 0, "an arm that leaves it off holds nothing");
    }

    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && "--render".equals(args[0])) { render(Path.of(args[1]), Path.of(args[2])); return; }
        if (args.length >= 3 && "--decide".equals(args[0])) { decideAll(Path.of(args[1]), Path.of(args[2]), args.length > 3 ? Path.of(args[3]) : null); return; }
        commands();
        models();
        inventions();
        guidance();
        prompt();
        decisions();
        edge();
        recognizers();
        gate();
        defaults();
        review();
        fast();
        micShare();
        steps();
        decisionJudge();
        groqLimits();
        promptSize();
        secondReview();
        drive1202();
        review1202();
        drive1203();
        drive1204(); neon1204(); brief1204(); ask1204(); record0129(); reach1204(); dial1205(); day1205(); quiet1205(); front1205(); noise1205(); reroute1205(); lp1206(); chart1206(); web1206(); hints1206(); scribe1626(); selfControl1207(); record1208(); talk1909(); width1909(); room1930(); record1932(); width2139(); log2139(); record0233(); screen1209(); hold0919(); shot1210(); width0616(); split1211(); duet1211();
        System.out.println("Voice control regression checks passed: " + checked);
    }

    /**
     * 준's screenshot (2026-12-04): "네이버 지도에서 ‘길찾기 버튼 눌러줘’ 할까요? ‘응 해 줘’ 하면 할게요 · Nemotron Ultra" over a song
     * ("응 해줘 이거 왜 뜨는거야 쓸데없이?"). A phone job that sends, posts, calls, pays or deletes nothing, said as an order (or in 준's
     * enrolled voice), is done at once on music; a lyric's piece, a job that reaches out or undoes, a call and a macro still ask.
     */
    private static void ask1204() throws Exception {
        JSONObject find = new JSONObject().put("tool", "phone_job").put("app", "네이버 지도").put("request", "길찾기 버튼 눌러줘");
        check(VoiceControl.confirmFirst(find, true), "(before: without the words, any phone job on music was asked)");
        for (String w : new String[]{"길찾기 버튼 눌러줘", "길찾기 버튼 눌러줘.", "네이버 지도에서 길찾기 눌러 줘", "길찾기 눌러 주세요", "지도 좀 확대해 줘", "검색창에 스타벅스 찾아 줘", "출발 버튼 누르죠"})
            check(!VoiceControl.confirmFirst(find, true, w), "an order on music, reaching no one: done: " + w);
        for (String w : new String[]{"길찾기 버튼 눌러줘", "길찾기 버튼"}) check(!VoiceControl.confirmFirst(find, true, w, true), "준's enrolled voice: done: " + w);
        // Not an order: a lyric's piece goes on past its verb (the eval's lines), asked as before.
        for (String w : new String[]{"문을 열어 줘 내 마음의 문을", "나를 데려가 줘 저 멀리 바다로", "불을 꺼 줘 이 밤이 새도록", "종료 버튼을 눌러 주세요 지금 바로", "길찾기 버튼"}) {
            JSONObject job = new JSONObject().put("tool", "phone_job").put("app", "").put("request", w);
            check(VoiceControl.confirmFirst(job, true, w), "a lyric's piece on music waits: " + w);
            check(!VoiceControl.confirmFirst(job, false, w), "(nothing playing: never asked, as before): " + w);
        }
        // Reaching out or undoing: asked on music whatever the words, and the reaching ones with nothing playing too.
        String[][] reach = {{"카카오톡", "엄마한테 늦는다고 보내 줘"}, {"인스타그램", "이 사진 올려 줘"}, {"배민", "장바구니 결제해 줘"}, {"", "엄마한테 전화 걸어 줘"}, {"유튜브", "이 영상에 댓글 달아 줘"}};
        for (String[] r : reach) {
            JSONObject job = new JSONObject().put("tool", "phone_job").put("app", r[0]).put("request", r[1]);
            check(VoiceControl.confirmFirst(job, true, r[1]) && VoiceControl.confirmFirst(job, true, r[1], true) && VoiceControl.confirmFirst(job, false, r[1]), "reaches out: asked: " + r[1]);
        }
        // 2026-12-11 (준: "폰조작에서 유튜브 댓글 열때 열까요?라고 물어보는거 없애줘"): opening or reading YouTube's comments is not asked;
        // writing one, and another app's 댓글, are asked as before.
        for (String[] r : new String[][]{{"유튜브", "댓글 열어 줘"}, {"YouTube", "댓글창 좀 보여 줘"}, {"", "유튜브 댓글 열어줘"}, {"유튜브", "쇼츠 댓글 읽어 줘"}, {"유튜브", "댓글 눌러 줘"}}) {
            JSONObject job = new JSONObject().put("tool", "phone_job").put("app", r[0]).put("request", r[1]);
            check(!VoiceControl.confirmFirst(job, false, r[1]) && !VoiceControl.confirmFirst(job, true, r[1]), "YouTube's comments opened: not asked: " + r[0] + " " + r[1]);
        }
        for (String[] r : new String[][]{{"유튜브", "이 영상에 댓글 달아 줘"}, {"유튜브", "댓글 열어서 좋아요 눌러 줘"}, {"유튜브", "댓글 보고 답글 써 줘"}, {"인스타그램", "댓글 열어 줘"}, {"유튜브", "댓글 열어서 엄마한테 공유해 줘"}}) {
            JSONObject job = new JSONObject().put("tool", "phone_job").put("app", r[0]).put("request", r[1]);
            check(VoiceControl.confirmFirst(job, false, r[1]), "still asked: " + r[0] + " " + r[1]);
        }
        String yt = "com.google.android.youtube";
        for (String label : new String[]{"댓글", "댓글 1,234개", "Comments"}) {
            check(!VoiceControl.confirmFirst(obj("act", "tap", "tool", "tap", "app", yt, "label", label, "request", "댓글 열어 줘"), false), "YouTube's 댓글 button: not asked: " + label);
            check(VoiceControl.confirmFirst(obj("act", "tap", "tool", "tap", "app", "com.instagram.android", "label", label, "request", "댓글 열어 줘"), false) == VoiceControl.reachingButton(label), "another app's: as before: " + label);
        }
        check(VoiceControl.confirmFirst(obj("act", "tap", "tool", "tap", "app", yt, "label", "댓글 등록", "request", "등록 눌러 줘"), false), "YouTube's 댓글 등록 still asked");
        for (String r : new String[]{"이 사진 지워 줘", "단톡방 나가 줘", "예약 취소해 줘", "이 번호 차단해 줘", "토스로 만 원 송금해 줘"})
            check(VoiceControl.confirmFirst(new JSONObject().put("tool", "phone_job").put("request", r), true, r), "undoes: asked on music: " + r);
        // A job whose request is plain but whose words send: the words count too.
        check(VoiceControl.confirmFirst(new JSONObject().put("tool", "phone_job").put("app", "카카오톡").put("request", "엄마 채팅방 열어 줘"), true, "카톡 열어서 엄마한테 사랑해라고 보내 줘"), "words that send: asked");
        // The rest as before: a call, a text, a macro on music.
        check(VoiceControl.confirmFirst(new JSONObject().put("tool", "call").put("who", "엄마"), true, "엄마한테 전화해 줘"), "a call on music: asked");
        check(VoiceControl.confirmFirst(new JSONObject().put("tool", "macro").put("name", "퇴근"), true, "퇴근 매크로 실행해 줘"), "a macro on music: asked");
        check(!VoiceControl.harmless(find) && !VoiceControl.dropped(find, true, "길찾기 버튼 눌러줘"), "a phone job is never dropped as a key is");
    }

    /**
     * 2026-12-05 01:29~01:31 폰 기록: "유튜브는 꺼 줘." went to 디시전 (close_app 57%, no app) and asked "지금 앱을 닫을까요?"; "길 찾기
     * 눌러 줘." was ignored by 디시전 (37%), then 26.6 s of Nemotron Ultra made a phone job and asked about it.
     */
    private static void record0129() throws Exception {
        for (String w : new String[]{"유튜브는 꺼 줘.", "유튜브도 꺼 줘"}) {
            dev.jun.gyeot.core.VoiceWords.Local l = local(w, false, true, false);
            same("close_app", l.act() == null ? "" : l.act().optString("tool"), "closed at once, its particle aside: " + w);
            same("YouTube", l.act().optString("app"), "the app named: " + w);
        }
        // The app's own aliases (BuddyActs.APP_ALIASES) know 유튜브뮤직: 유튜브 뮤직 is not 유튜브.
        java.util.Map<String, String> music = java.util.Map.of("유튜브", "youtube", "유튜브뮤직", "youtubemusic");
        dev.jun.gyeot.core.VoiceWords.Local m = dev.jun.gyeot.core.VoiceWords.local("유튜브 뮤직은 꺼 줘", false, true, false, PLACES,
            (name, exact) -> dev.jun.gyeot.core.AppNames.one(name, PHONE_APPS, music, exact));
        same("YouTube Music", m.act() == null ? "" : m.act().optString("app"), "유튜브 뮤직은: YouTube Music");
        same("네이버 지도", local("네이버 지도 꺼 줘.", false, false, false).act().optString("app"), "a name ending in 도 stays whole");
        for (String w : new String[]{"화면은 꺼 줘", "불은 꺼 줘"}) check(local(w, false, false, false).none(), "no app: the model's: " + w);
        // "<글자> 눌러 줘": the words on the button.
        for (String[] c : new String[][]{{"길 찾기 눌러 줘.", "길 찾기"}, {"길찾기 버튼 눌러줘", "길찾기"}, {"안내 시작 눌러 줘", "안내 시작"}, {"‘저장’ 눌러 주세요", "저장"},
                {"확인 버튼 좀 눌러 줘", "확인"}, {"출발 누르죠", "출발"}})
            same(c[1], dev.jun.gyeot.core.VoiceWords.pressSaid(c[0]), "the label said: " + c[0]);
        for (String w : new String[]{"홈 버튼 눌러 줘", "재생 눌러 줘", "다음 눌러", "그거 눌러 줘", "길 찾기", "눌러 줘", "엄마한테 전화해 줘", "문을 열어 줘 내 마음의 문을"})
            same("", dev.jun.gyeot.core.VoiceWords.pressSaid(w), "not a label to look for: " + w);
        JSONObject screen = new JSONObject().put("snapshot_id", "s7").put("app", "com.nhn.android.nmap").put("elements", new org.json.JSONArray()
            .put(new JSONObject().put("id", "e1").put("text", "길찾기").put("flags", "click"))
            .put(new JSONObject().put("id", "e2").put("text", "출발").put("flags", "click"))
            .put(new JSONObject().put("id", "e3").put("text", "도착").put("flags", "click"))
            .put(new JSONObject().put("id", "e4").put("desc", "확인").put("flags", "click"))
            .put(new JSONObject().put("id", "e5").put("text", "확인").put("flags", "click"))
            .put(new JSONObject().put("id", "e6").put("text", "저장").put("flags", "click,disabled"))
            .put(new JSONObject().put("id", "e7").put("text", "경로 보기").put("flags", "")));
        JSONObject find = VoiceDecision.pressed(screen, "길 찾기");
        check(find != null && "e1".equals(find.optString("element")) && "s7".equals(find.optString("snapshot_id")) && "tap".equals(find.optString("tool")), "the one 길찾기, spaces aside: " + find);
        check(VoiceDecision.pressed(screen, "확인") == null, "two 확인: not one, the model's");
        check(VoiceDecision.pressed(screen, "저장") == null && VoiceDecision.pressed(screen, "경로 보기") == null, "disabled, or no click: none");
        check(VoiceDecision.pressed(screen, "검색") == null && VoiceDecision.pressed(null, "길 찾기") == null, "not on the screen, or no screen: none");
        // The tap goes the 디시전 tap's way: asked only when it sends, calls or pays.
        check(!VoiceControl.confirmFirst(new JSONObject(find.toString()).put("request", "길 찾기 눌러 줘"), true), "길찾기 is not asked, even on music");
        JSONObject send = VoiceDecision.pressed(new JSONObject().put("snapshot_id", "s8").put("elements", new org.json.JSONArray().put(new JSONObject().put("id", "e1").put("text", "전송").put("flags", "click"))), "전송");
        check(send != null && VoiceControl.confirmFirst(send.put("request", "전송 눌러 줘"), false), "전송 waits for a yes");
    }

    /** Switch, back and stop, read before any model; the phone's own commands are none of them. */
    private static void commands() {
        String[] toVoice = {"음성대화 모드로 바꿔 줘", "음성 대화로 전환", "대화 모드 켜 줘", "음성대화 모드로 바꿔줘", "음성 대화 시작해 줘", "음성대화로 돌려 줘", "보이스 대화 모드로", "음성 대화 모드"};
        for (String w : toVoice) same(VoiceControl.Command.TO_VOICE, VoiceControl.command(w), w);
        String[] toControl = {"음성조작 모드로 바꿔", "음성 조작으로 전환해 줘", "조작 모드 켜 줘", "음성조작 모드로 돌아가", "음성조작 모드"};
        for (String w : toControl) same(VoiceControl.Command.TO_CONTROL, VoiceControl.command(w), w);
        String[] stop = {"그만", "종료", "음성조작 꺼", "음성 조작 꺼 줘", "음성조작 모드 종료", "그만해", "이제 그만", "음성조작 모드 끄기", "조작 모드 해제해 줘"};
        for (String w : stop) same(VoiceControl.Command.STOP, VoiceControl.command(w), w);
        String[] none = {"다크 모드로 바꿔 줘", "카톡 열어", "음악 다음 곡", "노래 그만 틀어", "이제 그만 울어요 그대여", "음악 꺼 줘", "절전 모드 켜", "길안내 종료해 줘",
            "라이트 모드로 바꿔 줘", "볼륨 줄여", "운전 모드 켜 줘", "음성 녹음 앱 열어", "대화방 열어 줘", "카톡 대화 보여 줘"};
        for (String w : none) same(VoiceControl.Command.NONE, VoiceControl.command(w), w);
    }

    /** The models the user's connections offer, as ModelPopover lists them. */
    static final List<String[]> GPT_LEVELS = List.of(new String[]{"low", "낮음"}, new String[]{"medium", "중간"}, new String[]{"high", "높음"}, new String[]{"xhigh", "매우 높음"});
    static final List<String[]> CLAUDE_LEVELS = List.of(new String[]{"low", "낮음"}, new String[]{"medium", "중간"}, new String[]{"high", "높음"}, new String[]{"max", "최대"});
    static final List<SpokenModels.Offer> OFFERS = List.of(
        new SpokenModels.Offer(WorkBook.CHATGPT, "m01", "GPT-5.5", GPT_LEVELS),
        new SpokenModels.Offer(WorkBook.CHATGPT, "m02", "GPT-5.5 mini", GPT_LEVELS),
        new SpokenModels.Offer(WorkBook.CHATGPT, "m03", "GPT-5.4", GPT_LEVELS),
        new SpokenModels.Offer(WorkBook.CLAUDE, "m04", "Opus 5.5", CLAUDE_LEVELS),
        new SpokenModels.Offer(WorkBook.CLAUDE, "m05", "Opus 4.7", CLAUDE_LEVELS),
        new SpokenModels.Offer(WorkBook.CLAUDE, "m06", "Sonnet 4.6", CLAUDE_LEVELS),
        new SpokenModels.Offer(WorkBook.GEMINI, "m07", "Gemini 3 Flash", List.of(new String[]{"low", "낮음"}, new String[]{"high", "높음"})),
        new SpokenModels.Offer(WorkBook.GEMINI, "m08", "Gemini 3 Pro", List.of(new String[]{"low", "낮음"}, new String[]{"high", "높음"})),
        new SpokenModels.Offer(WorkBook.ANTIGRAVITY, "m07", "Gemini 3 Flash", List.of()),
        new SpokenModels.Offer(WorkBook.NIM, "m09", "Nemotron Ultra", List.of()),
        new SpokenModels.Offer(WorkBook.NIM, "m10", "Nemotron Super", List.of()),
        new SpokenModels.Offer(WorkBook.GROQ, "m11", "GPT OSS 120B", List.of(new String[]{"low", "낮음"}, new String[]{"high", "높음"})),
        new SpokenModels.Offer(WorkBook.GROQ, "m12", "Qwen3 32B", List.of()));

    private static void model(String words, String engine, String id, String effort) {
        SpokenModels.Result r = SpokenModels.match(words, OFFERS, OFFERS.get(0));
        same(SpokenModels.Kind.CHANGED, r.kind(), words + " (" + SpokenModels.read(words) + ") · " + r.say());
        same(engine + ":" + id, r.offer().engine() + ":" + r.offer().id(), words);
        same(effort, r.effort(), words + " level");
    }
    /** 준's own "Opus5.5 high로 바꿔줘" and the ways recognizers write model names. */
    private static void models() {
        model("Opus5.5 high로 바꿔줘", WorkBook.CLAUDE, "m04", "high");
        model("오퍼스 5.5 하이로 바꿔 줘", WorkBook.CLAUDE, "m04", "high");
        model("오퍼스 오점오 하이로 바꿔", WorkBook.CLAUDE, "m04", "high");
        model("opus 5.5 high로 바꿔", WorkBook.CLAUDE, "m04", "high");
        model("모델 GPT 5.5로 바꿔", WorkBook.CHATGPT, "m01", "");
        model("지피티 오점오로 바꿔 줘", WorkBook.CHATGPT, "m01", "");
        model("gpt-5.5로 바꿔", WorkBook.CHATGPT, "m01", "");
        model("지피티 5.5 미니로 바꿔", WorkBook.CHATGPT, "m02", "");
        model("GPT 5.5 엑스하이로 해 줘", WorkBook.CHATGPT, "m01", "xhigh");
        model("GPT5.5 생각 깊이 높음으로 바꿔", WorkBook.CHATGPT, "m01", "high");
        model("제미나이 3 플래시로 해 줘", WorkBook.GEMINI, "m07", "");
        model("제미나이 삼 플래시로 바꿔", WorkBook.GEMINI, "m07", "");
        model("안티그래비티 제미나이 3 플래시로 바꿔", WorkBook.ANTIGRAVITY, "m07", "");
        model("오퍼스로", WorkBook.CLAUDE, "m04", "");
        model("오퍼스로 바꿔", WorkBook.CLAUDE, "m04", "");
        model("클로드 오퍼스 4.7로 바꿔 줘", WorkBook.CLAUDE, "m05", "");
        model("클로드 오퍼스 사점칠 맥스로", WorkBook.CLAUDE, "m05", "max");
        model("오퍼스 4.7 엑스하이로", WorkBook.CLAUDE, "m05", "max");
        model("소넷으로 바꿔", WorkBook.CLAUDE, "m06", "");
        model("니모트론 울트라로 바꿔", WorkBook.NIM, "m09", "");
        model("네모트론 슈퍼로 바꿔 줘", WorkBook.NIM, "m10", "");
        model("GPT로 바꿔", WorkBook.CHATGPT, "m01", "");
        model("큐웬으로 바꿔", WorkBook.GROQ, "m12", "");
        model("gpt oss로 바꿔 줘", WorkBook.GROQ, "m11", "");
        SpokenModels.Result say = SpokenModels.match("Opus5.5 high로 바꿔줘", OFFERS, null);
        same("Opus 5.5 · 높음으로 바꿨어요", say.say(), "the bubble says the exact model and level");
        same("GPT-5.5로 바꿨어요", SpokenModels.match("모델 GPT 5.5로 바꿔", OFFERS, null).say(), "the bubble line");
        // A level alone: the model in use keeps, its level changes.
        SpokenModels.Result level = SpokenModels.match("생각 깊이 높음으로", OFFERS, OFFERS.get(0));
        same(SpokenModels.Kind.EFFORT, level.kind(), "생각 깊이 높음으로"); same("high", level.effort(), "level"); same("m01", level.offer().id(), "the model in use");
        same(SpokenModels.Kind.EFFORT, SpokenModels.match("생각 깊이 낮게 해 줘", OFFERS, OFFERS.get(3)).kind(), "생각 깊이 낮게");
        // Ambiguous or not connected: nothing changes, the close ones are said.
        SpokenModels.Result two = SpokenModels.match("제미나이로 바꿔", OFFERS, null);
        same(SpokenModels.Kind.AMBIGUOUS, two.kind(), "Gemini 3 Flash or Pro: " + two.say());
        check(two.say().contains("Gemini 3 Flash") && two.say().contains("Gemini 3 Pro"), "the close ones: " + two.say());
        SpokenModels.Result none = SpokenModels.match("GPT 7로 바꿔", OFFERS, null);
        same(SpokenModels.Kind.UNKNOWN, none.kind(), "GPT 7 is not connected");
        check(none.say().contains("GPT-5.5"), "close ones for GPT 7: " + none.say());
        same(SpokenModels.Kind.UNKNOWN, SpokenModels.match("그록 4로 바꿔", OFFERS, null).kind(), "Grok not connected");
        // Not a model change: the phone's own words go on.
        for (String w : new String[]{"다크 모드로 바꿔 줘", "플래시 켜 줘", "라이트 모드로 바꿔 줘", "볼륨 높게 해 줘", "밝기 최대로", "카톡 열어", "프로필 사진 바꿔 줘", "음성대화 모드로 바꿔", "유튜브 프리미엄 열어", "화면 밝기 낮게 해 줘"})
            same(SpokenModels.Kind.NOT_ASKED, SpokenModels.match(w, OFFERS, OFFERS.get(0)).kind(), w);
        same("gpt 5.5", SpokenModels.read("지피티 오점오"), "지피티 오점오");
        same("gpt 5.5", SpokenModels.read("gpt-5.5"), "written with a dash");
        same("opus 5.5 high", SpokenModels.read("Opus5.5 high로"), "Opus5.5 high로");
    }

    /** What recognizers invent on music and silence never reaches a model; the user's words around it do. */
    private static void inventions() {
        for (String w : new String[]{"시청해 주셔서 감사합니다.", "시청해주셔서 감사합니다", "구독과 좋아요 부탁드립니다!", "구독, 좋아요, 알림 설정까지", "MBC 뉴스 이덕영입니다.",
                "(음악)", "♪♪", "[박수]", "감사합니다.", "Thank you for watching!", "다음 영상에서 만나요", "자막 제공 및 자막 편집", ".", "음"})
            same("", VoiceControl.clean(w), "invented: " + w);
        same("다크 모드 켜 줘", VoiceControl.clean("다크 모드 켜 줘 시청해 주셔서 감사합니다"), "the user's words before an invention");
        same("카톡 열어", VoiceControl.clean("카톡 열어"), "plain words stay");
        same("유튜브 구독 목록 열어 줘", VoiceControl.clean("유튜브 구독 목록 열어 줘"), "구독 in a command stays");
    }

    /** Navigation prompts are dropped before any model; commands about directions are not. */
    private static void guidance() {
        for (String w : new String[]{"300미터 앞에서 우회전입니다", "경로를 재탐색합니다", "잠시 후 오른쪽 방향입니다", "500m 앞 좌회전입니다", "과속 단속 구간입니다", "목적지에 도착했습니다. 안내를 종료합니다",
                "1.2킬로미터 앞 서울 방면 오른쪽 방향입니다", "제한 속도 50km 구간입니다", "삼백 미터 앞에서 유턴입니다", "새로운 경로로 안내합니다", "어린이 보호 구역입니다"})
            check(VoiceControl.navigationPrompt(w), "navigation prompt: " + w);
        for (String w : new String[]{"집으로 안내해 줘", "길안내 종료해 줘", "티맵 열어", "근처 주유소 찾아 줘", "다크 모드 켜 줘", "회사까지 길 찾아 줘"})
            check(!VoiceControl.navigationPrompt(w), "a command, not a prompt: " + w);
    }

    /** The model hears what plays, whether navigation runs, the recent words, and the rules that make it ignore noise. */
    private static void prompt() {
        String rules = VoiceControlPrompt.rules();
        for (String must : new String[]{"길안내 음성", "노래 가사", "엄마한테 전화해", "라디오", "함께 탄 사람", "헷갈리면 무시", "{\"act\":\"ignore\"}", "{\"act\":\"switch\"}", "{\"act\":\"stop\"}", "해요체"})
            check(rules.contains(must), "rules say: " + must);
        for (String tool : new String[]{"open_app", "navigate", "play", "media", "phone_setting", "volume", "call", "macro", "phone_job"})
            check(rules.contains("- " + tool + "("), "rules list " + tool);
        for (String tool : new String[]{"web_job", "work_job", "research_job", "buddy_toy", "coin", "day_recall", "remember", "make_music", "schedule_job"})
            check(!rules.contains("- " + tool + "("), "not this mode's: " + tool);
        check(rules.contains("app*"), "required values marked");
        VoiceControl.Moment m = new VoiceControl.Moment("아이유 - 좋은 날 · 멜론", true, "네이버 지도", true,
            List.of(new VoiceControl.Heard(40_000, "카톡 열어 줘", "한 일: open_app 카카오톡"), new VoiceControl.Heard(12_000, "사랑해 너를", "무시함")));
        String in = VoiceControl.input(m, "엄마한테 전화해");
        for (String must : new String[]{"지금 재생: 아이유 - 좋은 날 · 멜론 (재생 중)", "길안내: 네이버 지도 길안내 중", "길안내 음성이 나오고 있었다", "40초 전: \"카톡 열어 줘\" → 한 일: open_app 카카오톡", "12초 전: \"사랑해 너를\" → 무시함", "[이번에 들린 말]\n\"엄마한테 전화해\""})
            check(in.contains(must), "input says: " + must + "\n" + in);
        String quiet = VoiceControl.input(VoiceControl.Moment.NONE, "카톡 열어");
        check(quiet.contains("지금 재생: 없음") && quiet.contains("길안내: 꺼짐") && !quiet.contains("길안내 음성이"), "nothing playing: " + quiet);
        same(3, VoiceControl.keep(List.of(new VoiceControl.Heard(1, "a", ""), new VoiceControl.Heard(1, "b", ""), new VoiceControl.Heard(1, "c", "")), new VoiceControl.Heard(1, "d", ""), 3).size(), "the last few kept");
    }

    /** Only a clear call of this mode's tools with what it needs is an act; everything else is nothing done. */
    private static void decisions() {
        VoiceControl.Decision d = VoiceControl.decide("{\"act\":\"do\",\"tool\":\"open_app\",\"app\":\"카카오톡\",\"say\":\"카카오톡 열었어요\"}");
        same(VoiceControl.Kind.DO, d.kind(), "open_app"); same("카카오톡", d.act().optString("app"), "its app"); same("open_app", d.act().optString("tool"), "its tool");
        same("카카오톡 열었어요", d.say(), "its line"); check(!d.act().has("say") && !d.act().has("act"), "the act holds only the tool's values");
        same(VoiceControl.Kind.DO, VoiceControl.decide("<think>음악이 나오지만 분명한 명령</think>\n```json\n{\"act\":\"do\",\"tool\":\"media\",\"args\":{\"command\":\"next\"},\"say\":\"다음 곡으로 넘겼어요\"}\n```").kind(), "thinking and a fence around it");
        same("next", VoiceControl.decide("좋아요. {\"act\":\"do\",\"tool\":\"media\",\"command\":\"next\"}").act().optString("command"), "a word before the JSON");
        same(VoiceControl.Kind.SWITCH, VoiceControl.decide("{\"act\":\"switch\"}").kind(), "switch");
        same(VoiceControl.Kind.STOP, VoiceControl.decide("{\"act\":\"stop\"}").kind(), "stop");
        // Noise is never an act.
        String[] nothing = {"{\"act\":\"ignore\"}", "", "네, 엄마에게 전화할게요!", "{\"act\":\"do\",\"tool\":\"web_job\",\"request\":\"검색\"}", "{\"act\":\"do\",\"tool\":\"coin\"}",
            "{\"act\":\"do\",\"tool\":\"open_app\"}", "{\"act\":\"do\",\"tool\":\"open_app\",\"app\":\"\"}", "{\"act\":\"do\",\"tool\":\"navigate\",\"destination\":null}",
            "{\"act\":\"answer\",\"say\":\"오늘 날씨는 맑아요\"}", "{\"act\":\"do\"}", "{act: do, tool: call}", null, "{\"act\":\"do\",\"tool\":\"buddy_toy\",\"toy\":\"공\"}"};
        for (String a : nothing) same(VoiceControl.Kind.IGNORE, VoiceControl.decide(a).kind(), "nothing done for: " + a);
        // A contact act while a song plays waits for a spoken yes; with nothing playing it goes.
        org.json.JSONObject call = VoiceControl.decide("{\"act\":\"do\",\"tool\":\"call\",\"who\":\"엄마\"}").act();
        check(VoiceControl.confirmFirst(call, true), "a call while music plays waits for a yes");
        check(!VoiceControl.confirmFirst(call, false), "a call with nothing playing goes");
        check(!VoiceControl.confirmFirst(VoiceControl.decide("{\"act\":\"do\",\"tool\":\"media\",\"command\":\"next\"}").act(), true), "next track never waits");
        same("엄마에게 전화 걸까요? ‘응’ 하면 할게요", VoiceControl.confirmQuestion(call), "the question");
        same("지도를 못 열었어요.", VoiceControl.polite("지도를 못 열었어."), "polite");
        same("앱 이름을 알려 주세요.", VoiceControl.polite("앱 이름을 알려 줘."), "polite 줘");
        same("없는 앱이에요.", VoiceControl.polite("없는 앱이야!"), "polite 이야");
    }

    /** 준: "기본을 음성조작 모드로 하고": a pull starts 음성조작 모드; a pull while it or the voice AI runs ends it. */
    private static void edge() {
        same(VoiceControl.Edge.START_CONTROL, VoiceControl.edge(false, false), "a pull starts 음성조작 모드, not the voice AI");
        same(VoiceControl.Edge.END_CONTROL, VoiceControl.edge(true, false), "a pull while it runs ends it");
        same(VoiceControl.Edge.END_VOICE, VoiceControl.edge(false, true), "a pull during voice conversation ends that");
    }

    /** Gemini Transcribe Live 1 by default; Whisper and the phone's recognizer when chosen or when the chosen one cannot run. */
    private static void recognizers() {
        same(VoiceControl.STT_GEMINI, VoiceControl.stt("", id -> true), "default: Gemini Transcribe Live");
        same(VoiceControl.STT_WHISPER, VoiceControl.stt(VoiceControl.STT_WHISPER, id -> true), "Whisper chosen");
        same(VoiceControl.STT_WHISPER, VoiceControl.stt(VoiceControl.STT_GEMINI, id -> !id.equals(VoiceControl.STT_GEMINI)), "no Gemini key: Whisper");
        same(VoiceControl.STT_PHONE, VoiceControl.stt(VoiceControl.STT_GEMINI, id -> id.equals(VoiceControl.STT_PHONE)), "no key, no Groq: the phone's");
        same("", VoiceControl.stt(VoiceControl.STT_GEMINI, id -> false), "none");
        same("Gemini 키가 없어서 Whisper로 들어요", VoiceControl.sttNote(VoiceControl.STT_GEMINI, VoiceControl.STT_WHISPER), "said once");
        same("", VoiceControl.sttNote(VoiceControl.STT_PHONE, VoiceControl.STT_PHONE), "nothing to say");
    }

    /** The voice gate: silence sends nothing, a voice opens it with the moment before, a pause closes it, steady music closes it. */
    private static void gate() {
        SpeechGate g = new SpeechGate(100);
        int sent = 0; boolean opened = false, closed = false;
        for (int i = 0; i < 30; i++) { SpeechGate.Step s = g.push(tone(0.0008, i)); sent += s.send().size(); }
        same(0, sent, "silence sends nothing");
        for (int i = 0; i < 15; i++) { SpeechGate.Step s = g.push(tone(0.2, i)); sent += s.send().size(); opened |= s.opened(); }
        check(opened, "a voice opens the gate");
        check(sent >= 15 + 2, "the voice and the moment before it are sent: " + sent);
        for (int i = 0; i < 20 && !closed; i++) { SpeechGate.Step s = g.push(tone(0.0008, i)); closed |= s.closed(); }
        check(closed && !g.open(), "a pause closes it (the utterance ends)");
        int after = 0; for (int i = 0; i < 30; i++) after += g.push(tone(0.0008, i)).send().size();
        same(0, after, "silence again sends nothing");
        // Steady loud music: the floor rises and the gate closes again; most of it is not sent.
        SpeechGate m = new SpeechGate(100); int music = 0;
        for (int i = 0; i < 10; i++) m.push(tone(0.0008, i));
        for (int i = 0; i < 600; i++) music += m.push(tone(0.1, i)).send().size();
        check(music < 300, "a minute of steady music is mostly not sent: " + music + " of 600 frames");
        check(!m.open(), "steady music closes the gate");
        int over = 0; boolean again = false;
        for (int i = 0; i < 10; i++) { SpeechGate.Step s = m.push(tone(0.6, i)); over += s.send().size(); again |= s.opened(); }
        check(again && over > 0, "a voice over the music opens it again");
        check(SpeechGate.level(new byte[3200]) <= -100, "silence is -100 dB");
    }
    /** A 100 ms frame of a 220 Hz tone at amplitude a (0..1). */
    private static byte[] tone(double a, int frame) {
        byte[] pcm = new byte[3200];
        for (int i = 0; i < 1600; i++) {
            short s = (short) Math.round(a * 32767 * Math.sin(2 * Math.PI * 220 * (frame * 1600 + i) / 16000.0));
            pcm[2 * i] = (byte) s; pcm[2 * i + 1] = (byte) (s >> 8);
        }
        return pcm;
    }

    /** The default AI: free or subscription only, fast first; a paid key only when the user picked it. */
    private static void defaults() {
        List<VoiceControl.Connection> c = List.of(new VoiceControl.Connection(WorkBook.CLAUDE, true, false), new VoiceControl.Connection(WorkBook.GEMINI, true, false),
            new VoiceControl.Connection(WorkBook.GROQ, true, true), new VoiceControl.Connection(WorkBook.CHATGPT, true, true), new VoiceControl.Connection(WorkBook.NIM, true, true));
        // 준: "음성조작시 자동 ai모델은 Groq보다 Nim을 쓰는게 나을듯 그록은 분당 제한이 빠듯해서", "디시전이 기본 nim이 사고"
        same(WorkBook.NIM, VoiceControl.defaultEngine(c), "NVIDIA's free tier first");
        same(WorkBook.GROQ, VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.GROQ, true, true), new VoiceControl.Connection(WorkBook.CHATGPT, true, true), new VoiceControl.Connection(WorkBook.NIM, false, true))), "Groq next");
        same(WorkBook.CHATGPT, VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.GROQ, false, true), new VoiceControl.Connection(WorkBook.CHATGPT, true, true), new VoiceControl.Connection(WorkBook.NIM, false, true))), "the GPT subscription after");
        same(List.of(WorkBook.GEMINI, DecisionPhone.MODEL), List.of(VoiceControl.defaultChoice(c)), "with a Gemini key the mode's own AI is Gemini 디시전");
        same(List.of(WorkBook.NIM, ""), List.of(VoiceControl.defaultChoice(List.of(new VoiceControl.Connection(WorkBook.GROQ, true, true), new VoiceControl.Connection(WorkBook.NIM, true, true)))), "without one, NVIDIA");
        same(WorkBook.NIM, VoiceControl.decisionBackup(c), "디시전's unsure words: NVIDIA");
        same(List.of(WorkBook.GEMINI, DecisionPhone.MODEL), List.of(VoiceControl.moved(WorkBook.GROQ, c)), "the old default Groq moves once");
        check(VoiceControl.moved(WorkBook.CHATGPT, c) == null && VoiceControl.moved(WorkBook.NIM, c) == null, "a pick of the user's stays");
        check(VoiceControl.moved(WorkBook.GROQ, List.of(new VoiceControl.Connection(WorkBook.GROQ, true, true))) == null, "Groq alone: it stays");
        same("", VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.CLAUDE, true, false), new VoiceControl.Connection(WorkBook.GEMINI, true, false))), "a paid key is never a default");
        same("", VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.GEMINI, true, true))), "Gemini is never a default");
        same(WorkBook.CLAUDE, VoiceControl.engine(WorkBook.CLAUDE, c), "the user's own pick, paid or not");
        same(WorkBook.GROQ, VoiceControl.engine(WorkBook.CLAUDE, List.of(new VoiceControl.Connection(WorkBook.CLAUDE, false, false), new VoiceControl.Connection(WorkBook.GROQ, true, true))), "a pick disconnected: a free one");
        same(WorkBook.NIM, VoiceControl.engine(WorkBook.GEMINI, List.of(new VoiceControl.Connection(WorkBook.GEMINI, false, false), new VoiceControl.Connection(WorkBook.GROQ, true, true), new VoiceControl.Connection(WorkBook.NIM, true, true))), "디시전 disconnected: NVIDIA");
        same("", VoiceControl.engine(WorkBook.CLAUDE, List.of(new VoiceControl.Connection(WorkBook.CLAUDE, false, false), new VoiceControl.Connection(WorkBook.GEMINI, true, false))), "never a paid one instead");
        same("으로", VoiceControl.ro("높음"), "높음으로"); same("로", VoiceControl.ro("GPT-5.5"), "GPT-5.5로"); same("로", VoiceControl.ro("Opus 4.7"), "4.7로"); same("으로", VoiceControl.ro("Gemini 3"), "3으로");
    }

    // ── the review (2026-12-01): each case failed on the first build ─────────────────

    private static void review() {
        // Turning voice conversation off is the end, never voice conversation on; a question about a mode switches nothing.
        for (String w : new String[]{"음성 대화 꺼 줘", "음성대화 끝내", "실시간 대화 그만해", "대화 모드 끄고 싶어"})
            same(VoiceControl.Command.STOP, VoiceControl.command(w), "off, not voice conversation on: " + w);
        for (String w : new String[]{"음성조작 모드 어떻게 켜?", "음성조작 모드 켜는 법 알려 줘", "음성 대화 모드는 뭐야", "실시간 대화", "음성대화 모드로 바꿀 수 있어?"})
            same(VoiceControl.Command.NONE, VoiceControl.command(w), "a question or a bare name switches nothing: " + w);

        // Ordinary commands with 드라마 or 클라우드 in them are not a model change (Llama, Claude).
        List<SpokenModels.Offer> withLlama = new ArrayList<>(OFFERS);
        withLlama.add(new SpokenModels.Offer(WorkBook.GROQ, "m13", "Llama 3.3 70B", List.of()));
        for (String w : new String[]{"드라마 재생해 줘", "유튜브에서 드라마 검색해줘", "드라마 보러 가자", "카메라 파노라마 모드로", "클라우드 사용량 보여 줘", "넷플릭스 드라마 틀어 줘",
            "프로필 사진 바꿔 줘", "하이패스 내역 보여 줘", "클라우드에 사진 올려 줘", "라마다 호텔로 안내해 줘"}) {
            check(!SpokenModels.asked(w), "not a model change: " + w);
            same(SpokenModels.Kind.NOT_ASKED, SpokenModels.match(w, withLlama, withLlama.get(0)).kind(), w);
        }
        check(!SpokenModels.read("드라마").contains("llama"), "드라마 is not llama: " + SpokenModels.read("드라마"));
        model("클로드오퍼스로 바꿔", WorkBook.CLAUDE, "m04", "");
        same(WorkBook.GROQ, SpokenModels.match("라마로 바꿔", withLlama, null).offer().engine(), "라마로 바꿔 is still Llama");
        // The close ones first (the bubble shows two lines).
        check(SpokenModels.match("제미나이로 바꿔", OFFERS, null).say().startsWith("Gemini 3 Flash, Gemini 3 Pro"), "names first: " + SpokenModels.match("제미나이로 바꿔", OFFERS, null).say());
        check(SpokenModels.match("GPT 7로 바꿔", OFFERS, null).say().startsWith("GPT-5.5"), "close ones first: " + SpokenModels.match("GPT 7로 바꿔", OFFERS, null).say());

        // A lyric that names an app and a send or a post becomes a phone job: it waits for a yes, music or not.
        org.json.JSONObject lyric = VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"카카오톡\",\"request\":\"엄마한테 사랑해라고 보내 줘\",\"say\":\"메시지를 보냈어요\"}").act();
        check(VoiceControl.confirmFirst(lyric, true), "a phone job that sends, while music plays, waits");
        check(VoiceControl.confirmFirst(lyric, false), "a phone job that sends waits even with nothing playing");
        check(VoiceControl.confirmFirst(VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"인스타그램\",\"request\":\"이 사진 올려 줘\"}").act(), false), "a post waits");
        check(VoiceControl.confirmFirst(VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"배민\",\"request\":\"지난번 메뉴 장바구니에 담아 줘\"}").act(), true), "any phone job waits while music plays");
        check(!VoiceControl.confirmFirst(VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_job\",\"app\":\"배민\",\"request\":\"지난번 메뉴 장바구니에 담아 줘\"}").act(), false), "a phone job that reaches no one goes with nothing playing");
        org.json.JSONObject macro = VoiceControl.decide("{\"act\":\"do\",\"tool\":\"macro\",\"command\":\"run\",\"name\":\"출근길\"}").act();
        same("출근길", macro.optString("name"), "a macro keeps its name (only a missing tool is read from name)");
        check(VoiceControl.confirmFirst(macro, true), "a macro while music plays waits");
        check(!VoiceControl.confirmFirst(macro, false), "a macro with nothing playing goes");
        same("open_app", VoiceControl.decide("{\"act\":\"do\",\"name\":\"open_app\",\"app\":\"카카오톡\"}").act().optString("tool"), "name as the tool when there is no tool");
        check(VoiceControl.confirmQuestion(lyric).contains("엄마한테 사랑해라고") && VoiceControl.confirmQuestion(lyric).startsWith("카카오톡에서"), "the question says what: " + VoiceControl.confirmQuestion(lyric));

        // The bubble says what was done, not what the model planned.
        same("문자 써 놨어요 · 보내기만 눌러 주세요", VoiceControl.line("message", "엄마한테 '늦는다고' 문자 보냈어요", "", false, false, ""), "a text sits unsent");
        same("엄마 번호 눌러 놨어, 통화만 눌러 주세요.", VoiceControl.line("call", "엄마한테 전화했어요", "엄마 번호 눌러 놨어, 통화만 눌러 줘!", false, false, ""), "the dialer's own line");
        check(!VoiceControl.line("phone_job", "메시지를 보냈어요", "", false, false, "").contains("보냈"), "a phone job just started has sent nothing");
        same("카카오톡에서 해 볼게요.", VoiceControl.line("phone_job", "메시지를 보냈어요", "카카오톡에서 해 볼게", false, false, ""), "the phone job's own start line");
        same("카카오톡 열었어요", VoiceControl.line("open_app", "카카오톡 열었어요", "", false, false, ""), "an act the phone finished: the model's line");
        same("지도를 못 열었어요.", VoiceControl.line("navigate", "집으로 안내할게요", "지도를 못 열었어.", true, false, ""), "missed: the phone's words");

        // The voice gate in a car: noise from the first frame, a command at 1.0–2.5 s.
        java.util.Random r = new java.util.Random(7);
        SpeechGate car = new SpeechGate(100); int closedAt = -1, openFrames = 0;
        for (int i = 0; i < 150; i++) {
            byte[] f = i >= 10 && i < 25 ? mix(noise(0.014, r), tone(0.3, i)) : noise(0.014, r);
            SpeechGate.Step st = car.push(f);
            if (car.open()) openFrames++;
            if (st.closed() && closedAt < 0) closedAt = i;
        }
        check(closedAt >= 25 && closedAt <= 40, "the command ends soon after it is said (frame " + closedAt + "), not 11 s later");
        check(openFrames <= 30, "the road noise is not streamed: open " + openFrames + " of 150 frames");
        SpeechGate steady = new SpeechGate(100); int steadyOpen = 0;
        for (int i = 0; i < 140; i++) { steady.push(noise(0.014, r)); if (steady.open()) steadyOpen++; }
        check(steadyOpen <= 5, "steady noise from the first frame keeps it shut: open " + steadyOpen + " frames");
        // One open stretch is closed after 10 s, whatever keeps it open.
        SpeechGate loud = new SpeechGate(100); int firstClose = -1;
        for (int i = 0; i < 5; i++) loud.push(tone(0.0008, i));
        for (int i = 0; i < 300 && firstClose < 0; i++) { double a = 0.02 * Math.pow(1.02, i); if (loud.push(tone(Math.min(0.9, a), i)).closed()) firstClose = i; }
        check(firstClose > 0 && firstClose <= 102, "a stretch that stays open closes by 10 s: " + firstClose);

        // Gemini Live: nothing piles up across failed connects; tries back off; then another recognizer.
        VoiceControl.LiveLink link = new VoiceControl.LiveLink();
        check(link.mayConnect(0), "the first voice connects");
        for (int i = 0; i < 300; i++) link.hold(new byte[3200]);
        same(VoiceControl.LiveLink.HELD_FRAMES, link.held(), "only the last 8 s are held");
        check(!link.ended(1000, true, false, true), "one failure does not give up");
        same(0, link.held(), "what was held is dropped when the connection fails: never sent later");
        check(!link.mayConnect(1500), "backing off: no new socket at once");
        check(link.mayConnect(3000), "the next voice after the wait tries again");
        check(!link.ended(3100, true, false, true), "second failure");
        check(!link.mayConnect(6000) && link.mayConnect(7100), "longer wait: " + link.failures());
        check(link.ended(7200, true, false, true), "the third gives up (another recognizer, said once)");
        check(!link.ended(9000, true, false, true) && !link.mayConnect(1_000_000), "given up stays given up, said once");
        VoiceControl.LiveLink quota = new VoiceControl.LiveLink();
        check(quota.ended(0, true, false, false), "a key refused or its quota: another recognizer at once");
        VoiceControl.LiveLink away = new VoiceControl.LiveLink();
        away.hold(new byte[2]); away.opened();
        check(!away.ended(0, false, true, true) && away.mayConnect(0), "its time up: the next voice opens a new one at once");
        check(away.ended(0, true, true, false), "an opened one that will not work again gives up");
        check(VoiceControl.liveDown("429 quota", VoiceControl.STT_WHISPER).endsWith("Whisper로 들어요"), "says the other way: " + VoiceControl.liveDown("429 quota", VoiceControl.STT_WHISPER));
    }
    /** A 100 ms frame of noise at amplitude a (rms about a/√3). */
    private static byte[] noise(double a, java.util.Random r) {
        byte[] pcm = new byte[3200];
        for (int i = 0; i < 1600; i++) { short s = (short) Math.round(a * 32767 * (r.nextDouble() * 2 - 1)); pcm[2 * i] = (byte) s; pcm[2 * i + 1] = (byte) (s >> 8); }
        return pcm;
    }
    private static byte[] mix(byte[] a, byte[] b) {
        byte[] out = new byte[a.length];
        for (int i = 0; i + 1 < a.length; i += 2) {
            int s = (short) ((a[i] & 0xff) | (a[i + 1] << 8)) + (short) ((b[i] & 0xff) | (b[i + 1] << 8));
            s = Math.max(-32768, Math.min(32767, s)); out[i] = (byte) s; out[i + 1] = (byte) (s >> 8);
        }
        return out;
    }

    // ── 2026-12-02 (준: "반응속도가 느리고", "듣고 있는지 생각 중인지 … 알 수가 없어", "다른 앱 위에 있을때 인식이 안되는것 같아",
    //    "Groq gpt oss 20b 한도가 안 나와", "Gemini 디시전") ───────────────────────────────────────────────────────────────

    /** A clear short command needs no AI; a song's line or anything said with more never takes the fast path. */
    private static void fast() throws Exception {
        String[][] hits = {{"다음 곡", "media", "next"}, {"다음 곡 틀어 줘", "media", "next"}, {"다음 노래", "media", "next"}, {"노래 넘겨", "media", "next"},
            {"이전 곡", "media", "previous"}, {"앞 곡", "media", "previous"}, {"노래 멈춰", "media", "pause"}, {"일시정지", "media", "pause"}, {"음악 멈춰 줘", "media", "pause"},
            {"다시 틀어 줘", "media", "play"}, {"소리 줄여", "volume", "down"}, {"볼륨 올려 줘", "volume", "up"}, {"음소거", "volume", "mute"}, {"소리 좀 키워 줘요", "volume", "up"},
            {"음소거 해제", "volume", "unmute"}, {"화면 밝게 해 줘", "brightness", "up"}, {"화면 어둡게", "brightness", "down"}, {"다음곡.", "media", "next"}};
        for (String[] h : hits) {
            VoiceFast.Hit hit = VoiceFast.match(h[0]);
            check(hit != null, "fast: " + h[0]);
            same(h[1], hit.act().optString("tool"), "tool of " + h[0]);
            same(h[2], hit.act().optString(h[1].equals("media") ? "command" : "direction"), "value of " + h[0]);
            check(!hit.say().isEmpty(), "a line for " + h[0]);
            same(VoiceControl.Kind.DO, VoiceControl.decide(new org.json.JSONObject(hit.act().toString()).put("act", "do").toString()).kind(), "the fast act is one the mode's checks take: " + h[0]);
        }
        // Lyrics, radio and longer commands are the AI's (or nothing).
        String[] none = {"멈춰 버린 시간 속에", "다음 생에도 너를 사랑해", "볼륨을 높여 오늘 밤은 파티야", "소리 질러", "다음에 만나요", "이 밤이 다음 곡처럼", "카톡 열어",
            "다음 곡 틀어 줘 그리고 소리 줄여", "음악을 틀어 줘 우리 둘만의 노래", "멈춰 서서 바라본 하늘", "다음", "정지 신호입니다", "소리 줄여 줘 엄마가 자", "음성조작 꺼", "그만", "", null};
        for (String w : none) check(VoiceFast.match(w) == null, "not the fast path: " + w);
        // Every command a lyric of the eval would fast-path: none (the eval's noise cases).
        for (String w : new String[]{"엄마한테 전화해 보고 싶다고 말해", "불을 꺼 줘 이 밤이 새도록", "나를 데려가 줘 저 멀리 바다로", "전화를 걸어 줘 나에게 다시 한번"})
            check(VoiceFast.match(w) == null, "a lyric is not a fast command: " + w);
    }

    /** Over another app: Android's silence (its flag or frames of zeros) restarts the capture twice, then says so once; sound back clears it. */
    private static void micShare() {
        MicShare m = new MicShare(); byte[] zeros = new byte[3200], sound = tone(0.1, 0);
        check(MicShare.zeros(zeros) && !MicShare.zeros(sound) && !MicShare.zeros(tone(0.0008, 1)), "zeros are Android's silence, a quiet room is not");
        List<MicShare.Act> acts = new ArrayList<>(); long t = 0;
        for (int i = 0; i < 80; i++, t += 100) { MicShare.Act a = m.frame(t, false, true); if (a != MicShare.Act.NONE) acts.add(a); }
        same(List.of(MicShare.Act.REACQUIRE, MicShare.Act.REACQUIRE, MicShare.Act.TELL), acts, "8 s of zeros: two restarts, then said once");
        check(m.told(), "said");
        // Who records changed: once more at the next silent frame; nothing more until then (within RETRY_MS).
        same(MicShare.Act.NONE, m.frame(t, true, false), "no loop of restarts"); t += 100;
        m.recordingsChanged();
        same(MicShare.Act.REACQUIRE, m.frame(t += 100, true, false), "another app stopped: try again");
        same(MicShare.Act.BACK, m.frame(t += 100, false, false), "the sound back clears it, said");
        same(MicShare.Act.NONE, m.frame(t += 100, false, false), "then nothing");
        // The flag alone (Android says silenced, the frames not quite zeros) is the same.
        MicShare f = new MicShare(); MicShare.Act first = MicShare.Act.NONE; long u = 0;
        for (int i = 0; i < 20 && first == MicShare.Act.NONE; i++, u += 100) first = f.frame(u, true, false);
        same(MicShare.Act.REACQUIRE, first, "silenced flag: restart");
        check(u <= MicShare.SILENT_MS + 200, "within about a second: " + u);
        same(MicShare.Act.NONE, f.frame(u + 100, false, false), "a restart that brought the sound back says nothing");
        // A quiet room is never silence.
        MicShare q = new MicShare(); boolean any = false;
        for (int i = 0; i < 200; i++) any |= q.frame(i * 100L, false, MicShare.zeros(tone(0.0008, i))) != MicShare.Act.NONE;
        check(!any, "a quiet room never restarts the microphone");
        check(!MicShare.line(true).isEmpty() && MicShare.line(false).contains("폰 조작"), "the line says what to do");
        check(MicShare.log("다시 잡음", true, false, true, true, "통화 마이크").contains("다른 앱 녹음 있음"), "the log says who records");
    }

    /** The stages' words, when an utterance's words are whole, and the times line. */
    private static void steps() {
        same("듣는 중", VoiceSteps.word(VoiceSteps.Stage.LISTENING, ""), "listening");
        same("받아쓰는 중", VoiceSteps.word(VoiceSteps.Stage.TRANSCRIBING, ""), "transcribing");
        same("생각 중", VoiceSteps.word(VoiceSteps.Stage.THINKING, "Qwen3 32B"), "thinking");
        same("하는 중", VoiceSteps.word(VoiceSteps.Stage.DOING, ""), "doing");
        same(0L, VoiceSteps.flushAfter(true, true), "Gemini said the turn is complete: at once");
        check(VoiceSteps.atClose() >= 1_000, "as the gate closes, the words wait for Gemini's turn complete, not 250 ms");
        check(VoiceSteps.flushAfter(false, true) < 700, "a late word waits less than before (700 ms)");
        VoiceSteps.Timing t = new VoiceSteps.Timing(1_000); t.closed = 2_400; t.words = 2_700; t.asked = 2_710; t.answered = 3_300; t.done = 3_350; t.how = "GPT OSS 20B";
        same(950L, t.afterSpeech(), "after the last word");
        check(t.line().contains("말끝→끝 0.95초") && t.line().contains("GPT OSS 20B") && t.line().contains("글 0.30초"), "the line: " + t.line());

        // Before and after on one clock: a 1.2 s command, Gemini's last words 300 ms after the stream paused and its turn complete
        // 50 ms after them, then the model (Groq, measured from the token budget below), the act 50 ms.
        long[] before = endOfSpeech(new SpeechGate(100), 900, 700, false), after = endOfSpeech(new SpeechGate(100, 400, VoiceSteps.HANG_MS, 2, 9, -52), -1, -1, true);
        System.out.println("음성조작 말끝→글(가짜 시계): 전 " + before[0] + "+" + before[1] + "=" + (before[0] + before[1]) + "ms, 후 " + after[0] + "+" + after[1] + "=" + (after[0] + after[1]) + "ms");
        check(after[0] + after[1] <= before[0] + before[1] - 700, "the words are whole at least 0.7 s sooner: " + (before[0] + before[1]) + " → " + (after[0] + after[1]));
    }
    /**
     * When the words of a 1.2 s command are whole after its last voiced frame, ms: {the gate closed, then the words flushed}. old:
     * flush oldClose after the close and oldLate after a late final; new: Gemini's turn complete (VoiceSteps.flushAfter).
     */
    private static long[] endOfSpeech(SpeechGate g, long oldClose, long oldLate, boolean fresh) {
        long t = 0, lastVoice = -1, closedAt = -1;
        for (int i = 0; i < 10; i++, t += 100) g.push(tone(0.0008, i));
        for (int i = 0; i < 12; i++, t += 100) { g.push(tone(0.3, i)); lastVoice = t + 100; }
        for (int i = 0; i < 30 && closedAt < 0; i++, t += 100) if (g.push(tone(0.0008, i)).closed()) closedAt = t + 100;
        long finalWords = closedAt + 300, turnDone = finalWords + 50;
        long flush = fresh ? Math.min(Math.min(closedAt + VoiceSteps.atClose(), turnDone + VoiceSteps.flushAfter(true, true)), finalWords + VoiceSteps.flushAfter(false, true)) : Math.max(closedAt + oldClose, finalWords + oldLate);
        return new long[]{closedAt - lastVoice, flush - closedAt};
    }

    /** Gemini 디시전: options the phone made, the words' parts cut by rules (never written), ignore when unsure, the same act checks. */
    private static void decisionJudge() throws Exception {
        VoiceDecision.Parts p = VoiceDecision.parts("강남역으로 안내해 줘");
        same("강남역", p.destination(), "destination");
        same("아이유 좋은 날", VoiceDecision.parts("아이유 좋은 날 틀어 줘").query(), "play query");
        same("", VoiceDecision.parts("음악 틀어 줘").query(), "nothing named to play");
        same("엄마", VoiceDecision.parts("엄마한테 전화해 줘").who(), "call who");
        VoiceDecision.Parts m = VoiceDecision.parts("민수에게 늦는다고 문자 보내 줘");
        same("민수", m.who(), "text who"); same("늦는다", m.text(), "text, as said");
        VoiceDecision.Parts a = VoiceDecision.parts("내일 오전 7시 반에 알람 맞춰 줘");
        same(7, a.hour(), "alarm hour"); same(30, a.minute(), "alarm minute");
        same(19, VoiceDecision.parts("저녁 7시에 깨워 줘").hour(), "evening");
        same(300, VoiceDecision.parts("5분 타이머 맞춰 줘").seconds(), "timer");
        List<VoiceDecision.App> apps = VoiceDecision.rank(List.of(new VoiceDecision.App("카카오톡", "com.kakao.talk"), new VoiceDecision.App("네이버 지도", "com.nhn.android.nmap"), new VoiceDecision.App("카카오톡", "dup")),
            java.util.Map.of("com.nhn.android.nmap", 99L));
        same("네이버 지도", apps.get(0).label(), "most used first"); same(2, apps.size(), "no duplicate names");
        org.json.JSONObject screen = new org.json.JSONObject().put("snapshot_id", "s1").put("app", "com.nhn.android.nmap").put("elements", new org.json.JSONArray()
            .put(new org.json.JSONObject().put("id", "e3").put("text", "안내시작").put("flags", "click"))
            .put(new org.json.JSONObject().put("id", "e4").put("text", "비밀번호").put("flags", "click,password")));
        VoiceDecision.Options o = VoiceDecision.options("강남역으로 안내해 줘", apps, screen, List.of("dark", "wifi"));
        check(o.criteria().containsKey("ignore") && o.criteria().containsKey("navigate") && o.criteria().containsKey("tap_e3") && !o.criteria().containsKey("tap_e4"), "options: " + o.criteria().keySet());
        check(!o.criteria().containsKey("call") && !o.criteria().containsKey("play") && !o.criteria().containsKey("message"), "no act whose words the utterance does not give");
        check(o.criteria().size() <= DecisionPhone.OPTIONS, "within the API's options");
        org.json.JSONObject body = VoiceDecision.request("[이번에 들린 말]\n\"강남역으로 안내해 줘\"", o);
        same(DecisionPhone.MODEL, body.optString("model"), "gemini-decision-1");
        same("choice", body.getJSONObject("questions").getJSONObject("next").optString("type"), "one choice question");
        // The answer: a confident choice is the same act the LLM would give; unsure or unknown is nothing.
        VoiceDecision.Choice go = VoiceDecision.choice(answer("navigate", 0.91), o);
        VoiceControl.Decision d = VoiceControl.decide(go.act().toString());
        same(VoiceControl.Kind.DO, d.kind(), "navigate"); same("강남역", d.act().optString("destination"), "its words, cut from what was said");
        same(VoiceControl.Kind.IGNORE, VoiceControl.decide(VoiceDecision.choice(answer("navigate", 0.4), o).act().toString()).kind(), "below CONFIDENT: nothing");
        same(VoiceControl.Kind.IGNORE, VoiceControl.decide(VoiceDecision.choice(answer("format_phone", 0.99), o).act().toString()).kind(), "not an option: nothing");
        same(VoiceControl.Kind.STOP, VoiceControl.decide(VoiceDecision.choice(answer("stop_mode", 0.9), o).act().toString()).kind(), "stop");
        same("tap", VoiceDecision.choice(answer("tap_e3", 0.9), o).act().optString("act"), "a tap on the screen in front");
        // The same safeguards: a text or a phone job that sends waits for "응".
        VoiceDecision.Options t = VoiceDecision.options("민수에게 늦는다고 문자 보내 줘", apps, null, List.of());
        org.json.JSONObject msg = VoiceControl.decide(VoiceDecision.choice(answer("message", 0.95), t).act().toString()).act();
        check(VoiceControl.confirmFirst(msg, true), "a text while music plays waits for a yes");
        check(VoiceControl.confirmFirst(VoiceControl.decide(VoiceDecision.choice(answer("phone_job", 0.95), t).act().toString()).act(), false), "a phone job that sends waits for a yes");
        // A lyric gives no person, no place: those options are not there to choose.
        VoiceDecision.Options lyric = VoiceDecision.options("사랑해 너를 너무 사랑해", apps, null, List.of());
        check(!lyric.criteria().containsKey("call") && !lyric.criteria().containsKey("navigate") && !lyric.criteria().containsKey("message"), "a lyric: " + lyric.criteria().keySet());
    }
    private static org.json.JSONObject answer(String choice, double confidence) throws Exception {
        return new org.json.JSONObject().put("answers", new org.json.JSONObject().put("next", new org.json.JSONObject().put("choice", choice).put("confidence", confidence)));
    }

    /** Groq's limits per model, from its answers' x-ratelimit headers (GPT OSS 20B had none shown). */
    private static void groqLimits() {
        long now = 1_764_000_000_000L;
        java.util.Map<String, String> headers = java.util.Map.of("x-ratelimit-limit-requests", "1000", "x-ratelimit-remaining-requests", "987", "x-ratelimit-reset-requests", "1m26.4s",
            "x-ratelimit-limit-tokens", "8000", "x-ratelimit-remaining-tokens", "4960", "x-ratelimit-reset-tokens", "22.8s");
        Limits l = Limits.headers(headers, now);
        check(!l.empty(), "Groq's headers read");
        String line = GroqLimits.line("GPT OSS 20B", l, now + 1000, java.time.ZoneId.of("Asia/Seoul"));
        check(line.startsWith("GPT OSS 20B") && line.contains("하루 요청 남은 98%") && line.contains("분당 토큰 남은 62%"), "the model's line: " + line);
        check(!GroqLimits.route("key", "openai/gpt-oss-20b").equals(GroqLimits.route("key", "openai/gpt-oss-120b")), "each model its own row");
        same("", GroqLimits.line("X", Limits.NONE, now, java.time.ZoneId.of("Asia/Seoul")), "none known: no line");
        List<String> shown = GroqLimits.models(List.of("openai/gpt-oss-120b", "whisper-large-v3"), List.of("openai/gpt-oss-20b", "openai/gpt-oss-120b", ""));
        same(List.of("openai/gpt-oss-120b", "whisper-large-v3", "openai/gpt-oss-20b"), shown, "the chosen model shown, once");
    }

    /**
     * The rules sent with each utterance: their size printed, every tool in them. No cap on it (준, 2026-12-08: "상한을 없애"):
     * it was made for Groq's free minute, and the mode's judge on 준's phone is a decision and GPT, not Groq.
     */
    private static void promptSize() {
        String rules = VoiceControlPrompt.rules(), full = VoiceControlPrompt.fullRules();
        String input = VoiceControl.input(new VoiceControl.Moment("아이유 - 좋은 날 · 멜론", true, "네이버 지도", false, List.of(new VoiceControl.Heard(8_000, "다음 곡", "한 일: media next"))), "카톡 열어 줘");
        int before = GroqLimits.tokens(full) + GroqLimits.tokens(input) + 2_000, after = GroqLimits.tokens(rules) + GroqLimits.tokens(input) + VoiceControlService_BRIEF;
        System.out.println("음성조작 Groq 요청 토큰(앱 추정): 전 " + before + " (분당 8,000에 " + 8_000 / before + "번), 후 " + after + " (" + 8_000 / after + "번) · 규칙 " + full.length() + "자 → " + rules.length() + "자");
        check(rules.length() < full.length(), "the short tool lines are shorter");
        for (String tool : VoiceControl.TOOLS) if (!tool.equals("translate") || full.contains("- translate(")) check(rules.contains("- " + tool + "("), "every tool is still there: " + tool);
        // Optimized, never cut (준: "상한을 없애고 최적화는 빡세게 해"): no description ends in "…", every op of hifi and every
        // screen id of self_open is told, and TERSE names only tools of this mode and values those tools have.
        check(!java.util.regex.Pattern.compile("\\S…").matcher(VoiceControlPrompt.toolLines(true)).find(), "no line is cut (a word ending in …; \" …\" is an et cetera)");
        for (String op : dev.jun.gyeot.core.HiFi.OPS) check(rules.contains(op + "=") || rules.contains(op + "·") || rules.contains("·" + op + "=") || op.equals("play") || op.equals("pause") || op.equals("next") || op.equals("previous"), "hifi's " + op + " is told");
        for (String id : new String[]{"radar", "security", "board", "lab", "work", "browser", "mytube", "decor", "settings"}) check(rules.contains(id), "self_open's " + id + " is told");
        org.json.JSONArray declared = BuddyTools.TOOLS;
        for (String[] row : VoiceControlPrompt.TERSE) {
            check(VoiceControl.TOOLS.contains(row[0]), "TERSE names a tool of this mode: " + row[0]);
            org.json.JSONObject props = null;
            for (int i = 0; i < declared.length(); i++) { org.json.JSONObject f = declared.optJSONObject(i).optJSONObject("function"); if (row[0].equals(f.optString("name"))) props = f.optJSONObject("parameters") == null ? null : f.optJSONObject("parameters").optJSONObject("properties"); }
            for (int i = 2; i + 1 < row.length; i += 2) check(props != null && props.has(row[i]), row[0] + " has the value " + row[i]);
        }
        check(rules.contains("소리가 가까운 이름으로 읽는다"), "a misheard name is read by its sound");
    }

    // ── 준's drive of 2026-12-02 on a Galaxy Z Fold (the phone's own log, line by line) ──────────────────────

    /** The apps a Galaxy like 준's has (labels as shown), for the names said. */
    static final List<String> PHONE_APPS = List.of("루리웹", "Chrome", "YouTube", "YouTube Music", "카카오톡", "카카오맵", "카카오 T", "네이버", "네이버 지도", "네이버 웹툰", "TMAP", "갤러리", "카메라", "설정",
        "전화", "메시지", "Samsung Notes", "삼성 인터넷", "Play 스토어", "Gmail", "토스", "쿠팡", "쿠팡이츠", "배달의민족", "당근", "인스타그램", "X", "Netflix", "멜론", "시계", "캘린더", "계산기", "내 파일",
        "날씨", "뽐뿌", "클리앙", "디시인사이드", "에펨코리아", "더쿠", "Claude", "ChatGPT", "Gemini", "Telegram", "디스코드", "스팀", "치지직", "Spotify", "지도", "Google", "드라이브", "포토", "번역", "파파고",
        "밴드", "라인", "티빙", "쿠팡플레이", "업비트", "키움증권", "KB스타뱅킹", "카카오뱅크", "카카오페이");
    static final java.util.Map<String, String> ALIASES = java.util.Map.of("유튜브", "youtube", "크롬", "chrome", "카톡", "카카오톡");
    static final List<dev.jun.gyeot.core.SavedPlaces.Saved> PLACES = List.of(
        new dev.jun.gyeot.core.SavedPlaces.Saved(List.of("집", "우리집"), "창원칸타빌오션뷰", "", 35.1, 128.6),
        new dev.jun.gyeot.core.SavedPlaces.Saved(List.of("회사"), "회사", "", 35.2, 128.6));
    private static dev.jun.gyeot.core.VoiceWords.Local local(String words, boolean navVoice, boolean playing, boolean navigating) {
        return dev.jun.gyeot.core.VoiceWords.local(VoiceControl.clean(words), navVoice, playing, navigating, PLACES, (name, exact) -> dev.jun.gyeot.core.AppNames.one(name, PHONE_APPS, ALIASES, exact));
    }
    private static void does(String words, boolean playing, boolean navigating, String kind, String tool, String key, String value) {
        dev.jun.gyeot.core.VoiceWords.Local l = local(words, false, playing, navigating);
        same(kind, l.kind(), "the phone itself, no model: " + words);
        if (tool != null) same(tool, l.act().optString("tool"), "its act: " + words);
        if (key != null) same(value, l.act().optString(key), "its " + key + ": " + words);
        if (l.act() != null) same(VoiceControl.Kind.DO, VoiceControl.decide(new JSONObject(l.act().toString()).put("act", "do").toString()).kind(), "an act the mode's checks take: " + words);
    }

    /** 2026-12-03 17:58–18:06, 준's drive on the Fold (0.4.717): a place word after a misheard one, a bare "안내해줘", full screen. */
    /**
     * 2026-12-04 14:05 폰 기록: "홈 화면으로 가죠." and "홈 화면 가죠." over YouTube Music, 디시전 go_home 95% twice, and nothing
     * was done: …가죠 was not read as an order, so a key named over music was let go (VoiceControl.dropped).
     */
    /**
     * Gemini 4 Neon's review of 음성조작 (2026-12-04), the parts that held in the code: a phone job running could not be stopped by
     * voice ("그만" ended the mode, the job went on; "멈춰" went to the AI as the music's pause), and a short whole command
     * ("다음 곡") waited the whole HANG_MS after its last word like a sentence with a breath in it.
     */
    /**
     * 맡기기 (준's drive, 2026-12-04 22:12: "트레이딩뷰의 실스크 차트 분석해 줘." was Decision ignore 32% and Nemotron Ultra ignore
     * after 19.8 s, nothing said; 준: "트레이딩뷰 mcp로 laes 데이터 받아서 분석하던지 Ai브라우저로 트뷰를 열어서 분석하던지 한 뒤
     * 요약해서 브리핑"): an ask act and a Decision option hand it to the main chat; what is said at once, the note, the briefing
     * made for the ear, and the words that stop it.
     */
    private static void brief1204() throws Exception {
        String laes = "트레이딩뷰의 실스크 차트 분석해 줘.";
        // The judge: the LLM's ask act (and a tool "ask"), never ignore.
        VoiceControl.Decision d = VoiceControl.decide("{\"act\":\"ask\",\"request\":\"트레이딩뷰에서 SEALSQ(LAES) 차트 분석\",\"say\":\"LAES 차트 볼게요\"}");
        same(VoiceControl.Kind.ASK, d.kind(), "the ask act");
        same(VoiceBrief.TOOL, d.act().optString("tool"), "its tool");
        same("트레이딩뷰에서 SEALSQ(LAES) 차트 분석", d.act().optString("request"), "the judge's reading");
        same("LAES 차트 볼게요", d.say(), "its line");
        same(VoiceControl.Kind.ASK, VoiceControl.decide("{\"act\":\"do\",\"tool\":\"ask\",\"request\":\"나스닥 뉴스\"}").kind(), "a do with the tool ask");
        same(VoiceControl.Kind.ASK, VoiceControl.decide("말할게요 {\"act\":\"ask\",\"query\":\"오늘 날씨\"}").kind(), "a word before it, query for request");
        check(VoiceControl.decide("{\"act\":\"ask\",\"request\":\"" + "가".repeat(500) + "\"}").act().optString("request").length() == 400, "a long request is cut");
        String rules = VoiceControlPrompt.rules();
        check(rules.contains("{\"act\":\"ask\"") && rules.contains("실스크 → SEALSQ"), "the rules hand it over");
        check(rules.contains("사람에게 하는 질문") && rules.contains("휴대폰(AI)에게 맡기는 부탁이면 ask"), "only a question to a person is ignored; one to the phone is handed over");
        // Decision has the option, and a confident choice is the same hand-over.
        List<VoiceDecision.App> apps = List.of(new VoiceDecision.App("트레이딩뷰", "com.tradingview.tradingviewapp"), new VoiceDecision.App("유튜브 뮤직", "com.google.android.apps.youtube.music"));
        VoiceDecision.Options o = VoiceDecision.options(laes, apps, null, List.of());
        check(o.criteria().containsKey("ask_ai"), "Decision offers ask_ai: " + o.criteria().keySet());
        check(o.criteria().size() <= DecisionPhone.OPTIONS, "within the API's options");
        VoiceControl.Decision viaDecision = VoiceControl.decide(VoiceDecision.choice(answer("ask_ai", 0.88), o).act().toString());
        same(VoiceControl.Kind.ASK, viaDecision.kind(), "ask_ai is the hand-over");
        same(laes.strip(), viaDecision.act().optString("request").strip(), "with the words as said");
        check(VoiceDecision.request("x", o).toString().contains("is ask_ai, not ignore"), "Decision is told a request to the AI is not ignore");
        // Words that name work for the AI; a lyric's "말해 줘" does not.
        for (String w : new String[]{laes, "오늘 날씨 어때", "나스닥 뉴스 브리핑해 줘", "엔비디아 주가 알아봐 줘", "작업창에 보고서 맡겨 줘", "연구실에 이거 연구해 달라고 해", "비트코인 시세", "트뷰로 laes 봐 줘"})
            check(VoiceBrief.asks(w), "work for the AI: " + w);
        for (String w : new String[]{"말해 줘 너의 마음을", "사랑한다고 말해 줘", "어디야 지금", "너는 어때", "", "응"})
            check(!VoiceBrief.asks(w), "no work named: " + w);
        // On music, a hand-over goes only with work named, or with the owner's voice checked.
        check(VoiceBrief.dropped("말해 줘 너의 마음을", true, false), "a lyric on music is dropped");
        check(!VoiceBrief.dropped("말해 줘 너의 마음을", true, true), "the owner's checked voice goes");
        check(!VoiceBrief.dropped(laes, true, false), "a chart named goes on music");
        check(!VoiceBrief.dropped("그거 어떻게 됐는지 알려 줘", false, false), "in a quiet car it goes");
        // Said at once: never that it is done.
        same("LAES 차트 볼게요 · " + VoiceBrief.LATER, VoiceBrief.ack("LAES 차트 볼게요."), "the judge's line");
        for (String done : new String[]{"분석했어요", "차트 봤어요.", "알아봤습니다", "", null, "가".repeat(41)})
            same(VoiceBrief.TAKEN + " · " + VoiceBrief.LATER, VoiceBrief.ack(done), "no done line: " + done);
        // The main chat's note: how to answer for the ear, every way to get the data, names by sound.
        String note = VoiceBrief.note("SEALSQ(LAES) \"차트\" 분석", laes);
        for (String part : new String[]{"read aloud", "TradingView", "web search", "browser_tasks", "work_job", "Do not ask anything back", "실스크 → SEALSQ, ticker LAES", "2 or 3 short plain sentences", "no greeting", "no markdown", "SEALSQ(LAES) 'chart' 분석".replace("chart", "차트")})
            check(note.contains(part), "the note says: " + part);
        check(!VoiceBrief.note(laes, laes).contains("its reading"), "no reading when it is the words themselves");
        check(!note.contains("\n"), "one paragraph");
        // The answer made for the ear: no Markdown, links, tables; whole sentences; the rest in 메인 대화.
        String md = "## 결론\n**LAES**는 20일선 위에서 **12%** 올랐어요. [출처](https://www.tradingview.com/symbols/NASDAQ-LAES/)\n\n| 지표 | 값 |\n|---|---|\n| RSI | 71 |\n\n- 거래량이 평소의 3배예요.\n- 저항은 5.2달러예요.";
        String spoken = VoiceBrief.spoken(md);
        check(!spoken.contains("#") && !spoken.contains("**") && !spoken.contains("http") && !spoken.contains("|") && !spoken.contains("\n"), "for the ear: " + spoken);
        check(spoken.contains("12%") || spoken.contains("12퍼센트"), "the numbers stay: " + spoken);
        check(spoken.contains("5.2달러"), "the list's lines stay: " + spoken);
        StringBuilder longer = new StringBuilder();
        for (int i = 1; i <= 40; i++) longer.append("LAES는 ").append(i).append("번째 이유로 지켜볼 만해요. ");
        String cut = VoiceBrief.spoken(longer.toString());
        check(cut.length() <= VoiceBrief.SPOKEN, "at most SPOKEN: " + cut.length());
        check(cut.endsWith("요."), "cut at a sentence's end, nothing added");
        same("짧은 답이에요.", VoiceBrief.spoken("짧은 답이에요."), "a short answer whole");
        check(VoiceBrief.shown(cut).length() <= VoiceBrief.SHOWN + 1, "the bubble's line");
        same("알아보지 못했어요", VoiceBrief.failed(""), "why unknown");
        same("알아보지 못했어요 · 메인 대화에서 사용할 AI를 먼저 연결해 주세요.", VoiceBrief.failed("메인 대화에서 사용할 AI를 먼저 연결해 주세요."), "why");
        check(VoiceBrief.failed("가".repeat(200)).length() < 80, "short");
        // A bare 그만 stops the briefing; its own voice heard back, a lyric's word or a command does not.
        String saying = "LAES는 오늘 12% 올랐어요. 상승세가 멈춰 설지는 내일 거래량을 보면 알 수 있어요.";
        for (String w : new String[]{"그만", "그만해", "그만 해 줘", "됐어", "이제 됐어", "멈춰", "조용히 해", "스톱", "그만 읽어", "LAES는 오늘 12% 그만"})
            check(VoiceBrief.stops(w, saying), "stops the briefing: " + w);
        for (String w : new String[]{"상승세가 멈춰", "다음 곡", "노래 그만", "그만큼 좋아", "", null, "집으로 가자"})
            check(!VoiceBrief.stops(w, saying), "does not stop it: " + w);
        check(!VoiceBrief.stops("오늘은 이제 그만", "LAES는 오늘은 이제 그만 오를 거예요"), "its own 그만 heard back in its sentence");
    }

    private static void neon1204() {
        for (String w : new String[]{"멈춰", "멈춰 줘", "멈춰!", "잠깐", "잠깐만", "아 잠깐", "그만", "그만해", "그만해 줘", "취소", "취소해 줘", "스톱", "stop", "중지", "중단해", "하지 마", "작업 멈춰", "그거 그만", "하던 거 취소"})
            check(VoiceWords.stopsJob(w), "stops the running job: " + w);
        for (String w : new String[]{"멈춰 버린 시간 속에", "노래 멈춰", "음악 꺼", "다음 곡", "취소된 주문 보여 줘", "그만큼 좋아", "이제 그만 울어요 그대", "잠깐 마트 들렀다 가자", "", "응"})
            check(!VoiceWords.stopsJob(w), "not a job's stop: " + w);
        // Sooner only for a whole fast command, and only after QUICK_MS of silence.
        check(VoiceSteps.quickEnd(300, "", "다음 곡", "다음 곡"), "다음 곡: ends after 0.3 s");
        check(VoiceSteps.quickEnd(400, "", "소리 줄여 줘", ""), "소리 줄여 줘");
        check(VoiceSteps.quickEnd(300, "", "홈 화면 가 줘", ""), "홈 화면 가 줘");
        check(VoiceSteps.quickEnd(300, "다음 곡", "", ""), "Gemini already finalised it");
        check(VoiceSteps.quickEnd(300, "", "곡", "다음 곡"), "interims sent as pieces");
        check(VoiceSteps.quickEnd(300, "", "다음 곡", "다음 다음 곡"), "interims sent as the part so far");
        check(!VoiceSteps.quickEnd(200, "", "다음 곡", ""), "not before QUICK_MS");
        check(!VoiceSteps.quickEnd(VoiceSteps.HANG_MS, "", "다음 곡", ""), "the gate's own close past HANG_MS");
        for (String w : new String[]{"네이버 지도 열고", "다음 곡 틀고 집으로", "다음", "멈춰 버린 시간 속에", "집으로 가자", "카톡 열어서 엄마한테", ""})
            check(!VoiceSteps.quickEnd(300, "", w, w), "waits HANG_MS: " + w);
        check(!VoiceSteps.quickEnd(300, null, (String[]) null), "nothing heard yet");
        // On one clock: a 1.2 s "다음 곡" ends 0.3 s after its last word, not 0.8 s.
        SpeechGate g = new SpeechGate(100, 400, VoiceSteps.HANG_MS, 2, 9, -52);
        long t = 0, lastVoice = -1, closedAt = -1;
        for (int i = 0; i < 10; i++, t += 100) g.push(tone(0.0008, i));
        for (int i = 0; i < 12; i++, t += 100) { g.push(tone(0.3, i)); lastVoice = t + 100; }
        for (int i = 0; i < 30 && closedAt < 0; i++, t += 100) {
            boolean shut = g.push(tone(0.0008, i)).closed();
            if (!shut && g.open() && VoiceSteps.quickEnd(g.quietFrames() * 100, "", "다음 곡", "다음 곡") && g.close()) shut = true;
            if (shut) closedAt = t + 100;
        }
        same(300L, closedAt - lastVoice, "a whole fast command ends 0.3 s after its last word");
        System.out.println("음성조작 짧은 명령 말끝→닫힘(가짜 시계): 전 " + VoiceSteps.HANG_MS + "ms, 후 " + (closedAt - lastVoice) + "ms");
    }
    private static void drive1204() throws Exception {
        for (String w : new String[]{"홈 화면으로 가죠.", "홈 화면 가죠.", "홈 화면으로 갑시다", "바탕화면으로 가죠", "홈으로 가죠", "홈으로 갑시다", "홈 화면으로 돌아가죠"}) {
            does(w, true, false, "do", "phone_key", "key", "home");
            check(dev.jun.gyeot.core.VoiceWords.ordered(w), "an order: " + w);
            check(!VoiceControl.dropped(new JSONObject().put("tool", "phone_key").put("key", "home"), true, w), "the model's go_home is done over music: " + w);
        }
        for (String w : new String[]{"가로로 바꾸죠", "세로로 돌립시다"}) does(w, true, false, "do", "rotation", null, null);
        for (String w : new String[]{"집으로 가죠", "회사로 갑시다"}) does(w, false, false, "do", "navigate", null, null);
        for (String w : new String[]{"가죠", "갑시다", "출발하죠"}) check(dev.jun.gyeot.core.VoiceWords.bareGo(w), "a bare order to go: " + w);
        for (String w : new String[]{"소리 줄이죠", "다음 곡 넘기죠", "화면 끄죠", "유튜브 켭시다"}) check(dev.jun.gyeot.core.VoiceWords.ordered(w), "an order: " + w);
        // Still talk: a name alone over music, a lyric's ending that is no order.
        for (String w : new String[]{"홈 화면", "그렇죠", "좋죠", "사랑이죠", "홈으로!"}) {
            check(!dev.jun.gyeot.core.VoiceWords.ordered(w), "not an order: " + w);
            check(VoiceControl.dropped(new JSONObject().put("tool", "phone_key").put("key", "home"), true, w), "let go over music: " + w);
        }
    }

    private static void drive1203() throws Exception {
        // 17:58:29 "천천히 집 가자." (준 said no 천천히: the recognizer wrote it) → 디시전 ignore 79%: one short first word is let go.
        does("천천히 집 가자.", false, false, "do", "navigate", "destination", "집");
        for (String w : new String[]{"빨리 집 가자", "자 집으로 가 줘", "얼른 회사로 가자", "그냥 집 가자"}) does(w, false, false, "do", "navigate", null, null);
        same("회사", local("얼른 회사로 가자", false, false, false).act().optString("destination"), "the place itself is the destination, not ‘얼른 회사’");
        // Whose place it is, with whom, or more than one word before it: not let go; nor while a song plays (a lyric's "…집으로 가자").
        for (String w : new String[]{"친구 집 가자", "엄마 집으로 가자", "너랑 집 가자", "회사 말고 집 가자", "누나네 집 가자", "그녀의 집으로 가자", "바다 보러 집 가자"})
            check(local(w, false, false, false).none(), "not the saved place: " + w + " → " + local(w, false, false, false).kind());
        check(local("천천히 집 가자", false, true, false).none(), "while a song plays only the place word itself counts");
        does("집 가자", true, false, "do", "navigate", "destination", "집");
        // 17:58:55 "안내해줘." → ignore 76%: right after an utterance that named a saved place and was let go, a bare order goes there.
        for (String w : new String[]{"안내해줘.", "안내 시작해 줘", "길안내 해 줘", "출발", "가자", "데려다 줘"}) {
            check(dev.jun.gyeot.core.VoiceWords.bareGo(w), "a bare order to go: " + w);
            dev.jun.gyeot.core.VoiceWords.Local l = dev.jun.gyeot.core.VoiceWords.local(w, false, false, false, PLACES, null, List.of("우리 집으로."));
            same("navigate", l.act() == null ? "" : l.act().optString("tool"), "after an ignored place: " + w);
        }
        same("집", dev.jun.gyeot.core.VoiceWords.local("안내해줘.", false, false, false, PLACES, null, List.of("음…", "천천히 집 가자.")).act().optString("destination"), "the place from the words before");
        same("회사", dev.jun.gyeot.core.VoiceWords.local("출발하자", false, false, false, PLACES, null, List.of("회사.")).act().optString("destination"), "a place said alone, then the order");
        for (List<String> before : List.<List<String>>of(List.of(), List.of("바다 보러 가자"), List.of("친구 집 가자"), List.of("집에 가고 싶어")))
            check(dev.jun.gyeot.core.VoiceWords.local("안내해줘.", false, false, false, PLACES, null, before).none(), "no saved place before: " + before);
        for (String w : new String[]{"안내해 줘서 고마워", "길 좀 안내해 줄래요 손님", "가자고 했잖아", "출발했어"}) check(!dev.jun.gyeot.core.VoiceWords.bareGo(w), "not a bare order: " + w);

        // 18:06:10 "유튜브 화면 전체 크기로 해 줘." and 18:06:17 "…키워 줘." → rotate_landscape 83%, 89% "가로로 고정했어요": no such act.
        for (String w : new String[]{"유튜브 화면 전체 크기로 해 줘.", "유튜브 화면 전체 크기로 키워 줘.", "전체 화면으로 해 줘", "영상 전체화면으로 바꿔 줘", "유튜브 전체 화면 해 줘",
                "영상 꽉 차게 해 줘", "동영상 풀스크린으로 해 줘", "영상 크게 해 줘", "화면 전체로 키워 줘"}) {
            VoiceFast.Hit hit = VoiceFast.match(w);
            check(hit != null && "video_fullscreen".equals(hit.act().optString("tool")) && hit.act().optBoolean("on"), "full screen, at once: " + w + " → " + (hit == null ? "none" : hit.act()));
            does(w, true, true, "do", "video_fullscreen", null, null);
        }
        for (String w : new String[]{"전체 화면 꺼 줘", "전체화면 나가 줘", "전체 화면 해제해", "원래 화면으로 돌려 줘", "유튜브 전체 화면 종료해 줘"}) {
            VoiceFast.Hit hit = VoiceFast.match(w);
            check(hit != null && "video_fullscreen".equals(hit.act().optString("tool")) && !hit.act().optBoolean("on", true), "out of full screen: " + w + " → " + (hit == null ? "none" : hit.act()));
        }
        for (String w : new String[]{"전체 화면", "화면 전체", "전체 크기", "꽉 차게", "가로로 고정해 줘", "소리 크게 해 줘", "화면 밝게 해 줘", "크게 해 줘"}) {
            VoiceFast.Hit hit = VoiceFast.match(w);
            check(hit == null || !"video_fullscreen".equals(hit.act().optString("tool")), "not full screen by itself: " + w);
        }
        same("rotation", VoiceFast.match("가로로 고정해 줘").act().optString("tool"), "the direction stays the direction");
        does("전체 화면 꺼 줘", true, true, "do", "video_fullscreen", null, null);
        // A model's or 디시전's rotation on full-screen words is the full screen; with a direction said, the rotation stays.
        JSONObject turned = VoiceWords.meant(new JSONObject().put("act", "do").put("tool", "rotation").put("mode", "landscape"), "유튜브 화면 전체 크기로 해 줘.");
        same("video_fullscreen", turned.optString("tool"), "rotate_landscape on ‘전체 크기’");
        same("rotation", VoiceWords.meant(new JSONObject().put("act", "do").put("tool", "rotation").put("mode", "landscape"), "가로로 돌려서 전체 화면으로 해 줘").optString("tool"), "a direction said: the rotation");
        VoiceDecision.Options o = VoiceDecision.options("유튜브 화면 전체 크기로 해 줘", List.of(), null, List.of());
        check(o.acts().containsKey("video_fullscreen") && o.acts().containsKey("video_fullscreen_exit"), "디시전 has the choice");
        check(o.criteria().get("rotate_landscape").contains("never for making a video bigger"), "and the rotation says what it is not");
        check(VoiceControl.TOOLS.contains("video_fullscreen") && VoiceControlPrompt.rules().contains("- video_fullscreen("), "the model has the tool");
        same(VoiceControl.Kind.DO, VoiceControl.decide("{\"act\":\"do\",\"tool\":\"video_fullscreen\",\"on\":true}").kind(), "and may call it");
        check(VoiceControl.confirmQuestion(new JSONObject().put("tool", "video_fullscreen").put("on", true)).startsWith("영상을 전체 화면으로 할까요?"), "its question");
        // The buttons and the picture (core/VideoScreen): YouTube's words, in Korean and English.
        for (String w : new String[]{"전체 화면", "전체화면", "전체 화면으로 보기", "Enter full screen", "Full screen", "Fullscreen"}) check(VideoScreen.enters(w) && !VideoScreen.leaves(w), "enters: " + w);
        for (String w : new String[]{"전체 화면 종료", "전체화면 나가기", "Exit full screen", "전체 화면 해제"}) check(VideoScreen.leaves(w) && !VideoScreen.enters(w), "leaves: " + w);
        for (String w : new String[]{"전체 재생", "화면 녹화", "재생", "일시중지", "자막", "설정", "전체 화면 모드에서 시청하려면 휴대전화를 가로로 돌리세요 그리고 더 보기"}) check(!VideoScreen.enters(w) && !VideoScreen.leaves(w), "neither: " + w);
        check(VideoScreen.player("com.google.android.youtube:id/watch_player", "android.widget.FrameLayout"), "YouTube's player");
        check(VideoScreen.player(null, "android.view.SurfaceView") && VideoScreen.player("", "androidx.media3.ui.PlayerView"), "a picture by its class");
        check(!VideoScreen.player("com.google.android.youtube:id/results", "androidx.recyclerview.widget.RecyclerView") && !VideoScreen.player("com.x:id/playlist_title", "android.widget.TextView"), "not a player");
        check(VideoScreen.fills(0, 0, 2160, 1856, 2160, 1856) && VideoScreen.fills(0, 40, 2160, 1820, 2160, 1856), "fills the unfolded screen");
        check(!VideoScreen.fills(0, 120, 1300, 851, 2160, 1856), "the player beside the details: not full screen");
        float[] spot = VideoScreen.showSpot(0, 120, 1300, 851);
        check(spot[0] < 650 - 200 && spot[1] < 120 + 731 / 2f - 80 && spot[1] > 120, "the tap that shows the controls is away from play · pause in the middle");
        same("이미 전체 화면이에요", VideoScreen.line(true, VideoScreen.ALREADY), "already");

        // 17:59:50 "네이버 지도 꺼 줘." → 디시전 close_app 61% "끌게요.": an installed app named with 꺼 줘 is closed at once, by name.
        dev.jun.gyeot.core.VoiceWords.Local shut = local("네이버 지도 꺼 줘.", false, false, false);
        same("close_app", shut.act() == null ? "" : shut.act().optString("tool"), "closed at once");
        same("네이버 지도", shut.act().optString("app"), "the app named");
        check(shut.say().contains("네이버 지도"), "the bubble names it: " + shut.say());
        // While guidance runs, "네이버 지도 꺼 줘" may mean the guidance: the model hears it with navigate_end there.
        check(local("네이버 지도 꺼 줘.", false, false, true).none(), "during guidance: the model's");
        for (String w : new String[]{"화면 꺼 줘", "불 꺼 줘", "에어컨 꺼 줘", "카톡 열어서 엄마한테 꺼 달라고 해"}) {
            dev.jun.gyeot.core.VoiceWords.Local l = local(w, false, false, false);
            check(l.none() || !"close_app".equals(l.act() == null ? "" : l.act().optString("tool")), "no app named exactly: " + w + " → " + l.kind());
        }
    }

    private static void drive1202() throws Exception {
        // F1 20:25:49 … every start: "소리가 0만 옴 · 다른 앱 녹음 없음 · 통화 마이크 → 통화 마이크", then "→ 음성 인식 마이크".
        // Plain zeros (no flag) are the source's, not Android's sharing: the first restart is the other source, at once.
        MicShare zeros = new MicShare(); MicShare.Act first = MicShare.Act.NONE; long t = 0;
        for (; t <= 6_000 && first == MicShare.Act.NONE; t += 100) first = zeros.frame(t, false, true);
        same(MicShare.Act.REACQUIRE, first, "zeros from the start: started again");
        same(MicShare.Next.OTHER, zeros.next(false, true, false), "plain zeros: the other source at the first restart (it was the same one again)");
        same(MicShare.Act.NONE, zeros.frame(t += 100, false, false), "the other source hears: nothing more");
        check(zeros.sounded(), "it sounded");
        // A source that only begins slowly (1.5 s of zeros, then sound) is not started again.
        MicShare slow = new MicShare(); boolean restarted = false;
        for (long u = 0; u < 1_500; u += 100) restarted |= slow.frame(u, false, true) != MicShare.Act.NONE;
        restarted |= slow.frame(1_500, false, false) != MicShare.Act.NONE;
        check(!restarted, "a slow start is not a dead source");
        // F9 20:36:57 "안드로이드가 소리를 막음 · 다른 앱 녹음 있음 · 폰 조작 연결 · 통화 마이크 → 통화 마이크": with 폰 조작 connected the
        // capture Android keeps beside another app's is VOICE_RECOGNITION: one restart, to it.
        same(MicShare.Next.RECOGNITION, new MicShare().next(true, true, false), "silenced with 폰 조작: to VOICE_RECOGNITION at once");
        // Already VOICE_RECOGNITION and still silenced: no restart helps; said once, with what is left to check.
        MicShare kept = new MicShare(); List<MicShare.Act> acts = new ArrayList<>();
        for (long u = 0; u < 5_000; u += 100) { MicShare.Act a = kept.frame(u, true, false, true); if (a != MicShare.Act.NONE) acts.add(a); }
        same(List.of(MicShare.Act.TELL), acts, "no useless restarts");
        check(MicShare.line(true, true).contains("마이크 접근") && !MicShare.line(true, true).contains("다른 앱"), "another app is not the cause then: " + MicShare.line(true, true));
        // Without 폰 조작 (an ordinary app): the same source again, then the other, as before.
        MicShare plain = new MicShare(); long v = 0; MicShare.Act a1 = MicShare.Act.NONE;
        for (; a1 == MicShare.Act.NONE; v += 100) a1 = plain.frame(v, true, false);
        same(MicShare.Next.SAME, plain.next(true, false, false), "an ordinary app: the same source first");
        MicShare.Act a2 = MicShare.Act.NONE; for (; a2 == MicShare.Act.NONE; v += 100) a2 = plain.frame(v, true, false);
        same(MicShare.Next.OTHER, plain.next(true, false, false), "then the other");

        // F2 20:26:02 "룰리앱 들어가줘." → 14.94 s of thinking, "'룰리' 앱은 이 휴대폰에서 못 찾았어요" (루리웹, misheard).
        does("룰리앱 들어가줘.", false, false, "do", "open_app", "app", "루리웹");
        check(local("룰리앱 들어가줘.", false, false, false).say().contains("루리웹"), "the bubble names the app opened");
        same("루리웹", dev.jun.gyeot.core.AppNames.closest("룰리", PHONE_APPS), "the model's own ‘룰리’ finds it too (BuddyActs.bestApp)");
        for (String[] near : new String[][]{{"루리앱", "루리웹"}, {"카카오독", "카카오톡"}, {"뽐부", "뽐뿌"}, {"클리안", "클리앙"}, {"베달의민족", "배달의민족"}, {"맬론", "멜론"}, {"파바고", "파파고"}})
            same(near[1], dev.jun.gyeot.core.AppNames.one(near[0], PHONE_APPS, ALIASES, false), "sounds like: " + near[0]);
        for (String far : new String[]{"문", "마음", "창문", "카카오", "하늘", "사랑", "노래", "우리", "불", "티비", "에어컨", "트렁크", "거기", "주차장", "골목", "다크 모드", "모델 변경 메뉴", "전화기", "개인", "지도자"})
            same(null, dev.jun.gyeot.core.AppNames.one(far, PHONE_APPS, ALIASES, false), "no app, or more than one: " + far);
        does("크롬 실행해 줘", false, false, "do", "open_app", "app", "Chrome");
        does("유튜브 켜 줘", true, false, "do", "open_app", "app", "YouTube");
        does("네이버 지도 띄워 줘", false, false, "do", "open_app", "app", "네이버 지도");
        // While a song plays only an exact name opens; a longer line, a thing in the car, a lyric: the model's, as before.
        for (String w : new String[]{"문을 열어 줘", "마음을 열어 줘", "사랑을 켜 줘", "창문 좀 열어 봐", "트렁크 열어 줘", "불 켜 줘", "티비 켜 줘", "거기로 들어가 줘", "주차장으로 들어가 줘", "골목으로 들어가",
                "카톡 열어서 엄마한테 사랑해라고 보내 줘", "카카오 열어 줘", "다크 모드 켜 줘", "데스크탑 모드로 바꿔줘."})
            check(local(w, false, false, false).none(), "not an app to open by itself: " + w + " → " + local(w, false, false, false).kind());
        check(local("룰리앱 들어가줘", false, true, false).none(), "a misheard name while a song plays: the model's");
        check(local("유튜브 켜 줘", true, true, false).none(), "nothing by itself while the navigation voice speaks");

        // F3 20:27:08 "디시전 · done · 49% · 692ms" → "✓ 퍼레 폰 작업 끝 · 1단계": done at 49%, at the first step, nothing done.
        JSONObject chrome = new JSONObject().put("ok", true).put("snapshot_id", "s1").put("app", "com.android.chrome").put("app_label", "Chrome").put("elements", new JSONArray()
            .put(new JSONObject().put("id", "e1").put("role", "edit").put("text", "ruliweb.com").put("flags", "click,edit"))
            .put(new JSONObject().put("id", "e2").put("role", "button").put("desc", "옵션 더보기").put("flags", "click"))
            .put(new JSONObject().put("id", "e3").put("role", "link").put("text", "유머 게시판").put("flags", "click,long")));
        JSONArray opened = new JSONArray()
            .put(new JSONObject().put("type", "function_call").put("call_id", "buddy_open_1").put("name", "phone_action").put("arguments", "{\"action\":\"open_app\",\"app\":\"Chrome\"}"))
            .put(new JSONObject().put("type", "function_call_output").put("call_id", "buddy_open_1").put("output", new JSONObject().put("ok", true).put("screen_after", chrome).toString()));
        double[] sure = {0.49}; String[] pick = {"done"}; List<JSONObject> asked = new ArrayList<>();
        DecisionPhone.Client fake = body -> { asked.add(body); return answer(pick[0], sure[0]); };
        DecisionPhone.Model job = new DecisionPhone.Model(fake, "이 사이트를 모바일이 아닌 데스크탑 모드로 바꿔 줘", "", line -> {});
        dev.jun.gyeot.core.PhoneAgent.Reply reply = job.respond(new JSONArray(opened.toString()));
        check(reply.output.length() == 0 && reply.text.startsWith(DecisionPhone.HANDED_BACK), "done at 49%: handed back, not finished: " + reply.text);
        String why = DecisionPhone.unfinished(reply.text, job, false);
        check(why != null && why.contains("Chrome에서 멈췄어요") && why.contains("49%"), "the job is not done, and says where and why: " + why);
        check(!why.contains("phone_screen") && !why.contains("Tap ") && !why.contains(DecisionPhone.HANDED_BACK), "in words for a person: " + why);
        same(null, DecisionPhone.unfinished(reply.text, job, true), "another controller took over: its answer stands");
        same(null, DecisionPhone.unfinished("요청한 작업을 마쳤어요. 결과는 지금 화면에 있어요.", job, false), "a finished job is finished");
        // Sure enough to act (60%) but before any move of its own: still not "done".
        sure[0] = 0.6;
        DecisionPhone.Model early = new DecisionPhone.Model(fake, "데스크탑 모드로 바꿔 줘", "", line -> {});
        check(early.respond(new JSONArray(opened.toString())).text.startsWith(DecisionPhone.HANDED_BACK), "done 60% with nothing done: handed back");
        check(DecisionPhone.plain(early.handedBack()).contains("아무것도 하기 전"), "why: " + DecisionPhone.plain(early.handedBack()));
        check(DecisionPhone.move(answer("done", 0.6), chrome, "", DecisionPhone.options(chrome, "", false), "g", 1).report().startsWith("요청한 작업을 마쳤어요"), "done after a move of its own: finished");
        // 2026-12-03 기록: "접속해 줘" on Chrome, done 98% at the first step with nothing done, ended "Chrome 일 끝났어!". Before any
        // move of its own a "done" is a guess however sure: handed back (the GPT takeover looks, or it says nothing was done).
        for (double guess : new double[]{0.9, 0.98}) {
            DecisionPhone.Move m = DecisionPhone.move(answer("done", guess), chrome, "", DecisionPhone.options(chrome, "", false), "g", 0);
            check(m.report().startsWith(DecisionPhone.HANDED_BACK) && m.report().contains("아무것도 하지 않았"), "done " + guess + " with nothing done: handed back: " + m.report());
        }
        // What it may choose on a screen: the app's menu is named as one (데스크톱 사이트 is behind Chrome's ⋮), the phone's keys, a long press.
        java.util.Map<String, String> options = DecisionPhone.options(chrome, "", false);
        check(options.get("tap_e2").contains("opens this app's menu"), "the ⋮ button is told as the menu: " + options.get("tap_e2"));
        check(options.containsKey("home") && options.containsKey("recents") && options.containsKey("notifications") && options.containsKey("long_e3") && !options.containsKey("long_e2"), "keys and a long press: " + options.keySet());
        same("long_press", DecisionPhone.move(answer("long_e3", 0.9), chrome, "", options, "g", 1).action().optString("action"), "a long press");
        same("home", DecisionPhone.move(answer("home", 0.9), chrome, "", options, "g", 1).action().optString("action"), "home");
        check(asked.get(0).getJSONObject("questions").getJSONObject("next").optString("instructions").contains("menu"), "told to look in the menu");
        check(!asked.get(0).getJSONArray("input").getJSONObject(0).optString("text").contains("결제·송금"), "the goal is the owner's words");
        // A "done" the run could not confirm is not offered again until a new move ran.
        sure[0] = 0.9; pick[0] = "tap_e2"; asked.clear();
        JSONArray unconfirmed = new JSONArray(opened.toString()).put(new JSONObject().put("type", dev.jun.gyeot.core.PhoneAgent.OBSERVATION).put("screen", chrome))
            .put(new JSONObject().put("role", "user").put("content", "Completion is not yet verified. Inspect the fresh phone observation."));
        new DecisionPhone.Model(fake, "데스크탑 모드로 바꿔 줘", "", line -> {}).respond(unconfirmed);
        check(!asked.get(0).getJSONObject("questions").getJSONObject("next").getJSONObject("criteria").has("done"), "done is not a choice right after it was not confirmed");

        // F4 20:30:46 "음성 조작 모델 변경 메뉴 띄워줘." → "지금 음성조작 모드예요"; 20:30:52 "모델 변경 메뉴 띄워줘." → 14.15 s, nothing.
        does("음성 조작 모델 변경 메뉴 띄워줘.", false, false, "menu", null, null, null);
        does("모델 변경 메뉴 띄워줘.", false, false, "menu", null, null, null);
        same(VoiceControl.Command.NONE, VoiceControl.command("음성 조작 모델 변경 메뉴 띄워줘."), "변경 is the model's, not the mode's");
        for (String w : new String[]{"모델 메뉴 열어 줘", "모델 바꿔 줘", "모델 선택", "모델 목록 보여 줘", "음성조작 모델 바꿔 줘"}) same("menu", local(w, false, true, true).kind(), "the model menu: " + w);
        for (String w : new String[]{"새 모델로 바꿔 보세요", "모델이 예쁘네", "모델", "모델을 바꾸면 달라질까", "모델하우스 가자"}) check(!dev.jun.gyeot.core.VoiceWords.modelMenu(w), "not the menu: " + w);
        same("model", local("Opus 5.5로 바꿔 줘", false, false, false).kind(), "a model named is still changed by name");
        same(VoiceControl.Command.TO_CONTROL, VoiceControl.command("음성조작 모드로 바꿔"), "the mode's own words stay");
        // The button's place: under the handle, above it when there is no room below, never over the handle's strip.
        same(1_002, dev.jun.gyeot.core.EdgeSpot.companionTop(800, 200, 120, 2_400, 60, 60, 2), "under the handle");
        int above = dev.jun.gyeot.core.EdgeSpot.companionTop(2_150, 200, 120, 2_400, 60, 60, 2);
        check(above + 120 <= 2_150, "above it near the bottom: " + above);

        // F5 20:32:27 "홈 화면 가줘." ignore 50% · 20:32:37 "홈으로 가 줘." navigate 71% (guidance to ‘홈’ started) ·
        // 20:32:46 "휴대폰 홈 화면 가줘." navigate 48% · 20:32:59 "내 폰 홈 화면 가줘." ignore 78% · 20:33:15 "내 폰 가로 모드로 바꿔 줘." ignore 34%.
        for (String w : new String[]{"홈 화면 가줘.", "홈으로 가 줘.", "휴대폰 홈 화면 가줘.", "내 폰 홈 화면 가줘."}) does(w, false, false, "do", "phone_key", "key", "home");
        does("내 폰 가로 모드로 바꿔 줘.", false, false, "do", "rotation", "mode", "landscape");
        does("휴대폰 가로 모드로 바꿔줘.", false, false, "do", "rotation", "mode", "landscape");
        does("세로로 돌려 줘", true, true, "do", "rotation", "mode", "portrait");
        does("뒤로 가기", false, false, "do", "phone_key", "key", "back");
        does("최근 앱 보여 줘", false, false, "do", "phone_key", "key", "recents");
        does("알림창 내려 줘", false, false, "do", "phone_key", "key", "notifications");
        for (String w : new String[]{"홈", "뒤로", "가로", "세로", "뒤로 가 줘", "홈런 쳤어", "홈으로 돌아가는 길에", "뒤로 물러서지 마", "가로등 불빛 아래", "가로수길 가자", "홈쇼핑 틀어 줘", "홈플러스로 가자", "뒤로 가지 마", "가로로 누워"})
            check(VoiceFast.match(w) == null, "talk, a lyric or a place, not a key: " + w);
        check(VoiceFast.match("홈 화면 가줘", true) == null, "no key while the navigation voice speaks");
        same("", VoiceDecision.parts("홈으로 가 줘").destination(), "홈 is the launcher, never a destination");
        same("", VoiceDecision.parts("휴대폰 홈 화면 가줘").destination(), "nor 휴대폰 홈 화면");
        same("홈플러스", VoiceDecision.parts("홈플러스로 안내해 줘").destination(), "a place whose name begins with 홈 is a place");
        VoiceDecision.Options home = VoiceDecision.options("홈으로 가 줘", List.of(), null, List.of("dark"));
        check(!home.criteria().containsKey("navigate"), "no directions to ‘홈’ on offer");
        for (String option : new String[]{"go_home", "go_back", "recent_apps", "notification_panel", "rotate_landscape", "rotate_portrait", "rotate_auto", "close_app"})
            check(home.criteria().containsKey(option), "디시전 has the choice: " + option);
        same("home", VoiceControl.decide(VoiceDecision.choice(answer("go_home", 0.9), home).act().toString()).act().optString("key"), "go_home presses home");
        same("landscape", VoiceControl.decide(VoiceDecision.choice(answer("rotate_landscape", 0.9), home).act().toString()).act().optString("mode"), "rotate_landscape");
        check(!home.criteria().containsKey("navigate_end") && VoiceDecision.options("종료해 줘", List.of(), null, List.of(), true).criteria().containsKey("navigate_end"), "ending guidance is a choice while it guides");
        List<VoiceDecision.App> many = new ArrayList<>(); for (int i = 0; i < 200; i++) many.add(new VoiceDecision.App("앱" + i, "p" + i));
        check(VoiceDecision.options("강남역으로 안내해 줘", many, null, new ArrayList<>(dev.jun.gyeot.core.QuickToggles.ids()), true).criteria().size() <= DecisionPhone.OPTIONS, "still within the API's options");
        // A choice below CONFIDENT is not a judgment: it goes to the free AI. A confident ignore stays ignore.
        check(VoiceDecision.choice(answer("navigate", 0.48), VoiceDecision.options("강남역으로 가 줘", List.of(), null, List.of())).unsure(), "navigate 48%: unsure");
        check(VoiceDecision.choice(answer("ignore", 0.50), home).unsure() && VoiceDecision.choice(answer("ignore", 0.34), home).unsure(), "ignore 50% and 34%: unsure");
        check(!VoiceDecision.choice(answer("ignore", 0.78), home).unsure() && !VoiceDecision.choice(answer("go_home", 0.7), home).unsure(), "a confident choice is taken");
        check(VoiceDecision.choice(answer("format_phone", 0.99), home).unsure(), "not an option: unsure");
        same(VoiceControl.Kind.DO, VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_key\",\"key\":\"home\"}").kind(), "phone_key is one of the mode's tools");
        same(VoiceControl.Kind.IGNORE, VoiceControl.decide("{\"act\":\"do\",\"tool\":\"phone_key\"}").kind(), "a key must be named");

        // F6 20:35:44 "집으로 가자." · 20:35:55 "집에 가자." · 20:36:04 "집으로 가자." → nothing, three times (2 to 3 s of thinking each).
        for (String w : new String[]{"집으로 가자.", "집에 가자.", "우리 집으로 가자", "회사로 가 줘", "이제 집에 가자", "집으로 출발하자"}) does(w, false, false, "do", "navigate", null, null);
        same("집", local("집으로 가자.", false, false, false).act().optString("destination"), "the saved word, as said");
        // 2026-12-03 (준: "응하라고 하는게 흐름을 끊고 진행이 안돼"): over music or another guidance too, at once; no question.
        same("do", local("집에 가자", false, true, false).kind(), "while a song plays: at once");
        same("do", local("집으로 안내해 줘", false, false, true).kind(), "while another guidance runs: at once");
        check(VoiceControl.confirmQuestion(local("집에 가자", false, true, false).act()).startsWith("집으로 안내할까요?"), "the question, still there for the model's own navigate: " + VoiceControl.confirmQuestion(local("집에 가자", false, true, false).act()));
        // A question that does wait, and the same command again: the yes (sameAct), never asked once more.
        check(VoiceControl.sameAct(local("집으로 가자", false, false, false).act(), local("집에 가자", false, false, false).act()), "the same destination is the same act");
        check(!VoiceControl.sameAct(local("집으로 가자", false, false, false).act(), local("회사로 가 줘", false, false, false).act()), "another place is not");
        for (String w : new String[]{"집에 가고 싶어", "집에 가자고 했잖아", "집에 가지 마", "집으로 가는 길에 너를 봤어", "가자", "바다로 가자", "우리 집으로 가자 손잡고", "회사 가기 싫어", "집", "편의점으로 가자", "집에 가서 자자"})
            check(local(w, false, false, false).none(), "not directions by itself: " + w + " → " + local(w, false, false, false).kind());
        check(VoiceControlPrompt.rules().contains("자주 가는 곳") && VoiceControlPrompt.rules().contains("가자"), "the model is told too");
        check(VoiceControl.input(new VoiceControl.Moment("", false, "", false, List.of(), List.of("집", "회사")), "집으로 가자").contains("자주 가는 곳: 집, 회사"), "and given the saved words");

        // F7 20:36:29 "경로 안내를 시작합니다. 내비게이션 종료해 줘." → dropped whole (no ⏱ line): the prompt glued to 준's command.
        same("내비게이션 종료해 줘.", dev.jun.gyeot.core.VoiceWords.withoutPrompts("경로 안내를 시작합니다. 내비게이션 종료해 줘."), "the navigation's sentence cut off, the owner's kept");
        same("내비게이션 종료해 줘", dev.jun.gyeot.core.VoiceWords.withoutPrompts("경로 안내를 시작합니다 내비게이션 종료해 줘"), "with no full stop between them too");
        same("다음 곡", dev.jun.gyeot.core.VoiceWords.withoutPrompts("300미터 앞에서 우회전입니다. 다음 곡"), "a prompt, then a command");
        for (String w : new String[]{"목적지 부근입니다. 안내를 종료합니다", "티맵 안내를 시작합니다. 안전 운전하세요", "잠시 후 고속도로 진입입니다. 오른쪽 차로를 이용하세요", "300미터 앞에서 우회전입니다",
                "이 구간은 사고 다발 구간입니다. 안전 운전하세요", "전방에 과속 단속 카메라가 있습니다. 제한 속도 80킬로미터입니다"})
            same("", dev.jun.gyeot.core.VoiceWords.withoutPrompts(w), "all of it the navigation's: " + w);
        same("집으로 안내해 줘", dev.jun.gyeot.core.VoiceWords.withoutPrompts("집으로 안내해 줘"), "a command stays whole");
        does(dev.jun.gyeot.core.VoiceWords.withoutPrompts("경로 안내를 시작합니다. 내비게이션 종료해 줘."), false, true, "do", "navigate_end", null, null);
        for (String w : new String[]{"길안내 종료해 줘", "네비 꺼 줘", "안내 그만해", "내비 종료", "네이버 지도 길안내 꺼 줘"}) does(w, true, true, "do", "navigate_end", null, null);
        for (String w : new String[]{"안내를 종료합니다", "음성 안내 꺼 줘", "안내해 줘", "길안내 시작", "안내 방송 꺼", "내비 켜 줘", "음악 꺼 줘"}) check(!dev.jun.gyeot.core.VoiceWords.endsGuidance(w), "not the end of guidance: " + w);
        check(VoiceControl.TOOLS.contains("navigate_end") && VoiceControlPrompt.rules().contains("- navigate_end("), "the model has the tool too");
        same(VoiceControl.Kind.DO, VoiceControl.decide("{\"act\":\"do\",\"tool\":\"navigate_end\",\"say\":\"길안내 끌게요\"}").kind(), "and may call it");

        // F8 20:36:52 "종료해 줘." → "음성조작 모드 끝" (준 meant Naver Map's guidance).
        same("ask", local("종료해 줘.", false, false, true).kind(), "a bare 종료 while only guidance runs: the guidance, asked once");
        same("navigate_end", local("종료해 줘.", false, false, true).act().optString("tool"), "its act");
        check(VoiceControl.confirmQuestion(local("종료해 줘.", false, false, true).act()).startsWith("길안내를 끌까요?"), "its question");
        same("ask", local("꺼 줘", false, false, true).kind(), "꺼 줘 too");
        check(local("종료해 줘.", false, true, true).none() && local("종료해 줘.", false, true, false).none(), "with music on: the model reads it with what plays, the mode stays");
        same(VoiceControl.Command.NONE, VoiceControl.command("종료해 줘.", true), "not the mode's end while something runs");
        same("command:STOP", local("종료해 줘.", false, false, false).kind(), "nothing runs: the mode's, as before");
        for (String w : new String[]{"음성조작 종료", "음성 조작 꺼 줘", "음성조작 모드 그만", "그만"}) same("command:STOP", local(w, false, true, true).kind(), "the mode named (or 그만): it ends: " + w);
        check(VoiceControl.namesMode("음성조작 종료해 줘") && !VoiceControl.namesMode("종료해 줘"), "a model's stop needs the mode named while something runs");

        // The eval's noise (tools/voice_control_eval.py: prompts, lyrics, radio, passengers): none is done by the phone itself.
        String eval = Files.readString(Path.of("tools/voice_control_eval.py"), StandardCharsets.UTF_8); int noise = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\('([^'\\n]+)', 'ignore', \\{([^}]*)\\}\\)").matcher(eval);
        while (m.find()) {
            String words = dev.jun.gyeot.core.VoiceWords.withoutPrompts(VoiceControl.clean(m.group(1)));
            boolean playing = m.group(2).contains("'playing'"), navigating = m.group(2).contains("'navigation'"), speaking = m.group(2).contains("'navSpeaking': True");
            noise++;
            if (words.isEmpty()) continue;
            dev.jun.gyeot.core.VoiceWords.Local l = local(words, speaking, playing, navigating);
            check(l.none(), "the eval's noise is not done by the phone itself: " + m.group(1) + " → " + l.kind() + " " + l.act());
        }
        check(noise >= 30, "the eval's noise cases were read: " + noise);
    }

    // ── review of ee26736 (the drive's fixes): what the reviewers found ─────────────────────

    private static String cut(String words) { return dev.jun.gyeot.core.VoiceWords.withoutPrompts(words); }
    private static void review1202() throws Exception {
        // The navigation's sentence glued to the command with a comma (or "·", "…"), not a full stop: the command is still kept.
        for (String glue : new String[]{", ", ",", " · ", "… ", "， "})
            same("내비게이션 종료해 줘", cut("경로 안내를 시작합니다" + glue + "내비게이션 종료해 줘"), "glued with ‘" + glue + "’");
        same("내비게이션 종료해 줘.", cut("경로 안내를 시작합니다. 내비게이션 종료해 줘."), "the log's own line, as before");
        // A decimal point is not a sentence's end, and what is left of the navigation's own words is not the owner's: a number,
        // a fragment with no command's ending ("다음 안내까지", "이어서 좌회전", a road's name), the app's own "안내를 종료" cut short.
        for (String w : new String[]{"1.2킬로미터 앞에서 우회전입니다.", "약 2.5km 앞에서 오른쪽 방향입니다", "3.4킬로미터 직진입니다 다음 안내까지", "잠시 후 오른쪽 방향입니다 이어서 좌회전",
                "잠시 후 좌회전입니다. 창원대로 방면 왼쪽 2개 차로", "목적지 부근입니다. 안내를 종료", "목적지에 도착했습니다. 종료", "경로를 재탐색합니다. 끝", "300미터 앞에서 우회전입니다, 이후 직진",
                "전방 1.5킬로미터 앞에서 좌회전입니다. 2차로", "안내를 시작합니다. 약 12", "경로 안내를 종료합니다. 안내 종료"})
            same("", cut(w), "all of it the navigation's: " + w);
        // The owner's command beside a prompt is kept: before it or after it, a fast command, the mode named.
        same("다음 곡", cut("300미터 앞에서 우회전입니다. 다음 곡"), "a command that names what it acts on");
        same("소리 줄여 줘.", cut("소리 줄여 줘. 300미터 앞에서 우회전입니다."), "the command first, then the prompt");
        same("집으로 안내해 줘", cut("경로를 재탐색합니다 집으로 안내해 줘"), "another destination");
        same("음성조작 종료", cut("목적지에 도착했습니다. 음성조작 종료"), "the mode named");
        same("카톡 열어", cut("잠시 후 오른쪽 방향입니다. 카톡 열어"), "an app to open");
        same("1.5배속으로 틀어 줘", cut("1.5배속으로 틀어 줘"), "no prompt in it: whole, decimals and all");

        // While the navigation voice speaks, the end of guidance is done at once only for an order ("…종료해 줘"): a bare "안내를
        // 종료" is as likely the app's own "안내를 종료합니다" cut short, and goes to the model with that moment.
        same("navigate_end", local("내비게이션 종료해 줘", true, false, true).act().optString("tool"), "an order while the voice speaks: done");
        for (String w : new String[]{"안내를 종료", "안내 종료", "경로 안내 종료", "길안내 종료"}) {
            check(local(w, true, false, true).none(), "the app's own words cut short, while it speaks: " + w);
            same("do", local(w, false, false, true).kind(), "said in a quiet moment it is the owner's: " + w);
        }

        // "<saved place> 가자" by itself is an order only: a question or a statement of one's own going is talk ("집에 갈래?" from
        // a passenger, "이제 집에 갈게" on a hands-free call, FM radio: none is a media session, so nothing "plays").
        for (String w : new String[]{"집에 갈래?", "집에 갈래", "집에 갈게", "이제 집에 갈게.", "회사 갈게요", "집에 가 보자", "회사 출발해", "집으로 출발", "집에 가자?", "집으로 가 줘?", "회사로 안내해 줘?", "집 출발"})
            check(local(w, false, false, false).none(), "not an order to guide: " + w + " → " + local(w, false, false, false).kind());
        for (String w : new String[]{"집으로 가자.", "집에 가자!", "회사로 가 줘", "집에 가 주세요", "집으로 안내해 줘", "집 안내", "회사로 데려다 줘", "이제 집으로 출발하자"}) does(w, false, false, "do", "navigate", null, null);

        // A key or the screen's direction needs its verb: the thing's name alone (a radio's "홈으로!", a video's "세로 화면") is talk.
        for (String w : new String[]{"홈으로", "홈으로!", "홈에", "홈 화면", "홈 화면으로", "바탕화면", "첫 화면", "메인 화면", "홈 버튼", "홈 가", "홈으로 가", "이전 화면", "이전 화면으로", "백 버튼", "최근 앱", "최근 앱 목록", "멀티태스킹", "앱 전환",
                "상태바", "알림창", "알림 패널", "가로 모드", "가로 방향", "세로 화면", "가로 화면으로", "세로 모드로", "가로 모드 전환", "세로 모드 고정", "자동 회전", "화면 자동 회전", "내 폰 홈 화면", "휴대폰 가로 모드"})
            for (boolean playing : new boolean[]{false, true}) for (boolean navigating : new boolean[]{false, true})
                check(local(w, false, playing, navigating).none(), "a name with no verb is not a key: " + w + " → " + local(w, false, playing, navigating).kind());
        String[][] keys = {{"홈 화면 가줘.", "home"}, {"홈으로 가 줘.", "home"}, {"휴대폰 홈 화면 가줘.", "home"}, {"내 폰 홈 화면 가줘.", "home"}, {"홈 화면으로 이동해 줘", "home"}, {"바탕화면 보여 줘", "home"}, {"홈으로 가자", "home"},
            {"홈 버튼 눌러 줘", "home"}, {"홈 화면으로 가", "home"}, {"뒤로 가기", "back"}, {"뒤로 가기 눌러 줘", "back"}, {"이전 화면으로 가 줘", "back"}, {"백 버튼 눌러", "back"}, {"최근 앱 보여 줘", "recents"}, {"최근 앱 열어", "recents"},
            {"알림창 내려 줘", "notifications"}, {"상태바 내려", "notifications"}, {"알림창 좀 열어 줘", "notifications"}};
        for (String[] k : keys) does(k[0], false, false, "do", "phone_key", "key", k[1]);
        String[][] turns = {{"내 폰 가로 모드로 바꿔 줘.", "landscape"}, {"휴대폰 가로 모드로 바꿔줘.", "landscape"}, {"세로로 돌려 줘", "portrait"}, {"가로 모드로 해 줘", "landscape"}, {"화면 세로로 고정해 줘", "portrait"},
            {"가로 모드 해 줘", "landscape"}, {"자동 회전 켜 줘", "auto"}, {"화면 자동 회전으로 해 줘", "auto"}};
        for (String[] k : turns) does(k[0], true, true, "do", "rotation", "mode", k[1]);

        // A lone "응" · "네" · "예" answers a waiting question only in a quiet car. clean() drops each as one letter; before, any of
        // DeviceActions' one-letter yeses (어 · 엉 · 웅 too) was taken whatever played: a song's "예~" sent the held 카톡.
        for (String w : new String[]{"응", "네", "예", "네.", "응!", " 예 "}) {
            same("", VoiceControl.clean(w), "one letter is dropped as noise: " + w);
            check(dev.jun.gyeot.core.VoiceWords.loneYes(w, false, false), "a lone yes in a quiet car: " + w);
            check(!dev.jun.gyeot.core.VoiceWords.loneYes(w, true, false), "not while something plays: " + w);
            check(!dev.jun.gyeot.core.VoiceWords.loneYes(w, false, true), "not while the navigation voice speaks: " + w);
        }
        for (String w : new String[]{"어", "엉", "웅", "어.", "콜", "음", "아", "네?", "예?", "응응응", "네 네 네 네", "예에", "넵"})
            check(!dev.jun.gyeot.core.VoiceWords.loneYes(w, false, false), "never a lone yes: " + w);
        for (String w : new String[]{"응 해 줘", "그래", "네 해 주세요", "네네"})
            check(!VoiceControl.clean(w).isEmpty() && dev.jun.gyeot.core.DeviceActions.affirmative(VoiceControl.clean(w)), "the longer yes is heard as before, music or not: " + w);
        JSONObject job = new JSONObject().put("tool", "phone_job").put("app", "카카오톡").put("request", "엄마한테 사랑해라고 보내 줘");
        check(VoiceControl.confirmQuestion(job, true).endsWith("‘응 해 줘’ 하면 할게요"), "on music the question says the yes that is taken: " + VoiceControl.confirmQuestion(job, true));
        check(VoiceControl.confirmQuestion(job, false).endsWith("‘응’ 하면 할게요") && VoiceControl.confirmQuestion(job).equals(VoiceControl.confirmQuestion(job, false)), "in a quiet car: ‘응’");

        // The end of guidance, or of the app in front, picked by a model or 디시전 for words that say nothing of what: asked first,
        // as the phone's own reading asks ("이제 끝내자" in a song during a drive ended the guidance at once).
        JSONObject endNav = new JSONObject().put("tool", "navigate_end"), closeFront = new JSONObject().put("tool", "close_app"), closeNamed = new JSONObject().put("tool", "close_app").put("app", "YouTube");
        for (String w : new String[]{"이제 끝내자", "꺼 줘", "닫아 줘", "종료해 줘.", "그만하자 이제", "끝났어 우리 사이"}) for (boolean playing : new boolean[]{false, true})
            check(VoiceControl.confirmFirst(endNav, playing, w), "navigate_end on words that name no guidance waits for a yes: " + w);
        for (String w : new String[]{"네이버 지도 길안내 좀 꺼 줄래", "내비 이제 그만 꺼", "안내 끝내 줘", "티맵 종료해"}) for (boolean playing : new boolean[]{false, true})
            check(!VoiceControl.confirmFirst(endNav, playing, w), "the guidance named: done: " + w);
        check(!VoiceControl.confirmFirst(endNav, true), "(without the words there was no question at all)");
        check(VoiceControl.confirmFirst(closeFront, true, "이 앱 꺼 줘") && VoiceControl.confirmFirst(closeFront, false, "꺼 줘") && VoiceControl.confirmFirst(closeNamed, true, "닫아 줘"), "close_app with nothing named: asked");
        check(!VoiceControl.confirmFirst(closeFront, false, "이 앱 닫아 줘") && !VoiceControl.confirmFirst(closeNamed, true, "유튜브 닫아 줘"), "an app named, or nothing playing and the words say ‘이 앱’: done");
        same("길안내를 끌까요? ‘응 해 줘’ 하면 할게요", VoiceControl.confirmQuestion(endNav, true), "its question on music");
        same("지금 앱을 닫을까요? ‘응’ 하면 할게요", VoiceControl.confirmQuestion(closeFront), "close_app's question (it read ‘보낼까요?’)");
        same("‘YouTube’ 닫을까요? ‘응’ 하면 할게요", VoiceControl.confirmQuestion(closeNamed), "with the app");
        check(VoiceControl.confirmFirst(new JSONObject().put("tool", "call").put("who", "엄마"), true, "엄마한테 전화해") && !VoiceControl.confirmFirst(new JSONObject().put("tool", "open_app").put("app", "카카오톡"), true, "카톡 열어"), "the rest as before");

        // A key or the screen's direction a model picks for a name with no order in it (the free model answered phone_key home to
        // a radio's "홈으로!" and rotation to a video's "세로 화면"): never asked (준: "이거 안 뜨게 해줘, 쓸데없는 경우에 물어봐":
        // "홈 화면으로 갈까요?" over YouTube Music). While something plays a name alone is dropped; in a quiet car it is done.
        JSONObject homeKey = new JSONObject().put("tool", "phone_key").put("key", "home"), upright = new JSONObject().put("tool", "rotation").put("mode", "portrait");
        for (String w : new String[]{"홈으로!", "홈으로", "홈 화면", "뒤로", "알림창", "최근 앱", "세로 화면", "가로 모드"}) for (boolean playing : new boolean[]{false, true})
            check(!VoiceControl.confirmFirst(homeKey, playing, w) && !VoiceControl.confirmFirst(upright, playing, w), "a key or the direction is never asked: " + w);
        for (String w : new String[]{"홈으로!", "홈으로", "홈 화면"}) check(VoiceControl.dropped(homeKey, true, w) && !VoiceControl.dropped(homeKey, false, w), "home named: dropped over music, done in a quiet car: " + w);
        for (String w : new String[]{"세로 화면", "세로", "가로 방향으로"}) check(VoiceControl.dropped(upright, true, w) && !VoiceControl.dropped(upright, false, w), "the direction named: the same: " + w);
        for (String w : new String[]{"그대 곁으로", "집에 가고 싶어", "오늘 날씨 좋다"}) for (boolean playing : new boolean[]{false, true})
            check(VoiceControl.dropped(homeKey, playing, w) && VoiceControl.dropped(upright, playing, w), "words that name neither: dropped, music or not: " + w);
        for (String w : new String[]{"홈 화면으로 좀 가 줄래", "첫 화면으로 돌아가 줘", "뒤로 한 번 가 줘", "화면 좀 세로로 돌려", "가로로 눕혀 줘요"}) for (boolean playing : new boolean[]{false, true})
            check(!VoiceControl.dropped(homeKey, playing, w) && !VoiceControl.dropped(upright, playing, w) && !VoiceControl.confirmFirst(homeKey, playing, w), "an order: done: " + w);
        JSONObject back = new JSONObject().put("tool", "phone_key").put("key", "back"), shade = new JSONObject().put("tool", "phone_key").put("key", "notifications"), full = new JSONObject().put("tool", "video_fullscreen").put("on", true);
        check(!VoiceControl.dropped(back, false, "뒤로") && VoiceControl.dropped(back, false, "홈 화면"), "each key by its own name");
        check(!VoiceControl.dropped(shade, false, "알림창") && !VoiceControl.dropped(full, false, "유튜브 전체 화면") && !VoiceControl.dropped(full, false, "영상 크게"), "the shade, full screen");
        check(!VoiceControl.dropped(homeKey, false, "창 내려서 백그라운드로"), "the window put away is the home screen named");
        check(!VoiceControl.dropped(new JSONObject().put("tool", "navigate_end"), true, "이제 끝내자") && !VoiceControl.dropped(new JSONObject().put("tool", "call").put("who", "엄마"), true, "엄마"), "only the harmless are dropped; the rest still ask");
        check(VoiceControlPrompt.rules().contains("이름만 들린"), "the model is told a name alone is a fragment");

        // The confirm after 안내종료 ("안내를 종료할까요?" → 종료 · 확인 · 예 · 네): only a button whose whole words are the answer.
        List<String> yes = BuddyActs_NAV_END_YES;
        for (String shown : new String[]{"예상 도착 21:40", "도착 예정 21:40", "예상 소요 시간", "네거리", "신월네거리", "네이버 예약", "경로 확인", "확인하기", "종료 안 함", "예약", "네이버 지도", "안내를 종료할까요?", "종료하시겠습니까?"})
            same(-1, dev.jun.gyeot.core.PressLabels.whole(shown, yes), "not the confirm's button: " + shown);
        for (String shown : new String[]{"종료", " 확인 ", "예", "네", "안내 종료", "종료하기"}) same(0, dev.jun.gyeot.core.PressLabels.whole(shown, yes), "the confirm's button: " + shown);
        check(dev.jun.gyeot.core.PressLabels.begins("예상 도착 21:40", yes) >= 0 && dev.jun.gyeot.core.PressLabels.begins("경로 확인", yes) >= 0, "(the start button's way took these)");
        same(0, dev.jun.gyeot.core.PressLabels.begins("안내시작 3", List.of("안내 시작", "안내시작")), "안내시작 is still found by its beginning");
        same(-1, dev.jun.gyeot.core.PressLabels.begins("모의 안내 시작", List.of("안내 시작")), "never 모의 안내");
    }
    /** BuddyActs.NAV_END_YES (an Android class: its value here; tests/ui/VoiceControlTests checks they are the same). */
    private static final List<String> BuddyActs_NAV_END_YES = List.of("종료", "확인", "예", "네", "안내종료", "종료하기");

    /** VoiceControlService.BRIEF (an Android class: its value here). */
    private static final int VoiceControlService_BRIEF = 600;

    // ── for tools/voice_control_eval.py ───────────────────────────────────────────────

    /** Each case → what the phone decided before any model (command, invention, navigation prompt, model change) and the input. */
    private static void render(Path cases, Path out) throws Exception {
        JSONArray in = new JSONArray(Files.readString(cases, StandardCharsets.UTF_8)), rendered = new JSONArray();
        for (int i = 0; i < in.length(); i++) {
            JSONObject c = in.getJSONObject(i); String words = c.optString("words");
            List<VoiceControl.Heard> recent = new ArrayList<>();
            JSONArray r = c.optJSONArray("recent");
            for (int j = 0; r != null && j < r.length(); j++) { JSONObject h = r.getJSONObject(j); recent.add(new VoiceControl.Heard(h.optLong("ago", 10_000), h.optString("words"), h.optString("outcome", "무시함"))); }
            VoiceControl.Moment m = new VoiceControl.Moment(c.optString("playing"), c.optBoolean("playingNow", !c.optString("playing").isEmpty()), c.optString("navigation"), c.optBoolean("navSpeaking"), recent);
            // As VoiceControlService.decide: the recognizers' inventions, the navigation's sentences cut off, then the phone's own
            // decisions in their order (core/VoiceWords.local): "fast:<tool>" done at once, "ask:<tool>" after a spoken yes.
            String clean = VoiceControl.clean(words), own = dev.jun.gyeot.core.VoiceWords.withoutPrompts(clean), local;
            if (clean.isEmpty()) local = "invented";
            else if (own.isEmpty()) local = "navigation";
            else {
                dev.jun.gyeot.core.VoiceWords.Local l = dev.jun.gyeot.core.VoiceWords.local(own, c.optBoolean("navSpeaking"), m.playingNow(), !m.navigation().isEmpty(), PLACES,
                    (name, exact) -> dev.jun.gyeot.core.AppNames.one(name, PHONE_APPS, ALIASES, exact));
                local = switch (l.kind()) { case "do" -> "fast:" + l.act().optString("tool"); case "ask" -> "ask:" + l.act().optString("tool"); default -> l.kind(); };
            }
            rendered.put(new JSONObject().put("local", local).put("input", VoiceControl.input(m, own.isEmpty() ? clean : own)));
        }
        Files.writeString(out, new JSONObject().put("rules", VoiceControlPrompt.rules()).put("model", NimProtocol.MODEL).put("endpoint", NimProtocol.ENDPOINT).put("cases", rendered).toString(1), StandardCharsets.UTF_8);
    }
    /** Each model answer read as the app reads it; with the cases, whether its act waits for a spoken yes (confirmFirst). */
    private static void decideAll(Path answers, Path out, Path cases) throws Exception {
        JSONArray in = new JSONArray(Files.readString(answers, StandardCharsets.UTF_8)), decided = new JSONArray();
        JSONArray moments = cases == null ? new JSONArray() : new JSONArray(Files.readString(cases, StandardCharsets.UTF_8));
        for (int i = 0; i < in.length(); i++) {
            VoiceControl.Decision d = VoiceControl.decide(in.isNull(i) ? null : in.optString(i));
            JSONObject c = moments.optJSONObject(i);
            boolean playing = c != null && c.optBoolean("playingNow", !c.optString("playing").isEmpty());
            // As the app asks: with the words (the end of guidance or of the app in front on words that say nothing of what waits too).
            String own = c == null ? "" : dev.jun.gyeot.core.VoiceWords.withoutPrompts(VoiceControl.clean(c.optString("words")));
            boolean waits = d.kind() == VoiceControl.Kind.DO && VoiceControl.confirmFirst(d.act(), playing, own);
            // A key, the direction or full screen for words that do not ask for it is dropped quietly, as the app does: ignored.
            boolean dropped = d.kind() == VoiceControl.Kind.DO && VoiceControl.dropped(dev.jun.gyeot.core.VoiceWords.meant(d.act(), own), playing, own)
                // A hand-over on music whose words name no work (a lyric's "말해 줘") is dropped as the app drops it (VoiceBrief.dropped).
                || d.kind() == VoiceControl.Kind.ASK && VoiceBrief.dropped(own, playing, false);
            decided.put(new JSONObject().put("kind", dropped ? "IGNORE" : d.kind().name()).put("act", d.act() == null ? JSONObject.NULL : d.act()).put("say", d.say()).put("why", d.why()).put("waits", waits));
        }
        Files.writeString(out, decided.toString(1), StandardCharsets.UTF_8);
    }

    // ── review of f95e4ce (the reviewers' findings) ─────────────────────────────────────

    private static void secondReview() throws Exception {
        // A bare word is a fragment of talk, a DJ or a chorus as often as a command: the AI hears it with the moment.
        for (String w : new String[]{"넘겨", "멈춰", "정지", "재생", "재생해", "밝게", "어둡게", "무음", "전곡", "다음거", "다음걸로", "스킵", "잠깐 멈춰", "더 밝게"})
            check(VoiceFast.match(w) == null, "a bare word is not the fast path: " + w);
        check(VoiceFast.match("다음 곡", false) != null && VoiceFast.match("다음 곡", true) == null, "while a navigation prompt was just spoken, no fast path");

        // A sentence with a breath in it: Gemini finalises its first part while the gate stays open; the rest comes ~300 ms after
        // the close and the turn complete 50 ms after. f95e4ce flushed 250 ms after the close (first part alone); now the turn.
        long closedAt = 0, rest = closedAt + 300, turn = rest + 50;
        long before = closedAt + VoiceSteps.flushAfter(false, true), after = Math.min(closedAt + VoiceSteps.atClose(), turn);
        check(before < rest, "the old flush came before the rest of the sentence (" + before + " < " + rest + ")");
        check(after >= rest, "now the flush waits for it: " + after);
        check(VoiceSteps.HANG_MS >= 800, "a breath of 0.8 s does not end an utterance: " + VoiceSteps.HANG_MS);
        same("마이크 막힘", VoiceSteps.word(VoiceSteps.Stage.BLOCKED, ""), "the blocked stage has its word");

        // The phone recognizer: empty listenings in a quiet car are not "another app records"; only with a silenced capture seen.
        MicShare.Recognizer r = new MicShare.Recognizer();
        boolean moved = false; for (int i = 0; i < 10; i++) moved |= r.empty(false);
        check(!moved, "ten quiet listenings: it stays");
        check(!r.empty(true) && !r.empty(true) && r.empty(true), "three silenced listenings in a row: it cannot hear");
        check(!r.empty(true) && !r.empty(false) && !r.empty(true) && !r.empty(true), "a quiet one between starts the count again");
        same("whisper", MicShare.fallback(true), "to Groq Whisper (free)");
        same("", MicShare.fallback(false), "never to the paid Gemini key by itself");

        // Gemini 디시전's tap: one that sends, calls or pays waits for a spoken yes; any other is never asked, and while music
        // plays it is done only when the words name what it presses (VoiceControl.dropped).
        org.json.JSONObject screen = new org.json.JSONObject().put("snapshot_id", "s1").put("app", "com.kakao.talk").put("elements", new org.json.JSONArray()
            .put(new org.json.JSONObject().put("id", "e7").put("text", "전송").put("flags", "click"))
            .put(new org.json.JSONObject().put("id", "e8").put("text", "사진").put("flags", "click")));
        VoiceDecision.Options o = VoiceDecision.options("보내", List.of(), screen, List.of());
        org.json.JSONObject send = VoiceDecision.choice(answer("tap_e7", 0.9), o).act(), photo = VoiceDecision.choice(answer("tap_e8", 0.9), o).act();
        same("tap", send.optString("tool"), "a tap is an act the checks know");
        check(VoiceControl.confirmFirst(send, false), "tap ‘전송’ waits for a yes");
        check(!VoiceControl.confirmFirst(new org.json.JSONObject(photo.toString()).put("request", "사진 눌러"), false), "tap ‘사진’ said plainly with nothing playing: at once");
        check(!VoiceControl.confirmFirst(new org.json.JSONObject(photo.toString()).put("request", "사진"), true), "a plain tap while music plays is not asked");
        check(!VoiceControl.dropped(new org.json.JSONObject(photo.toString()).put("request", "사진"), true, "사진"), "its label named over music: done");
        check(VoiceControl.dropped(new org.json.JSONObject(photo.toString()).put("request", "그대 곁으로"), true, "그대 곁으로"), "a lyric that names nothing on the screen: dropped");
        check(!VoiceControl.dropped(new org.json.JSONObject(photo.toString()).put("request", "그대 곁으로"), false, "그대 곁으로"), "with nothing playing a plain tap is done as before");
        check(!VoiceControl.dropped(send, true, "보내") && VoiceControl.confirmFirst(send, true), "‘전송’ is never dropped: asked");
        // The tap itself is asked only when its button sends, calls or pays (2026-12-08 21:52:05: a 카카오톡 room's row with
        // "새로운 메시지 2개" in it was asked "누를까요? ‘응’ 하면 할게요"): a plain tap on words that send is not, the send is.
        check(!VoiceControl.confirmFirst(new org.json.JSONObject(photo.toString()).put("request", "엄마한테 보내"), false), "words that send, a plain button: at once");
        check(!VoiceControl.confirmFirst(new org.json.JSONObject().put("tool", "tap").put("label", "응사마, 오동혁, 3명, 새로운 메시지 2개, 근데 결국 시간문제여").put("request", "카카오 응사마 오동역 대화창 열어줘"), false), "a chat room's row: at once");
        check(!VoiceControl.confirmFirst(new org.json.JSONObject().put("tool", "tap").put("label", "메시지 입력"), false), "the box to type in: at once");
        for (String b : new String[]{"보내기", "전송", "음성 통화", "결제하기"}) check(VoiceControl.reachingButton(b), "a button that reaches out: " + b);
        check(VoiceControl.confirmQuestion(send).contains("‘전송’ 누를까요?"), "the question: " + VoiceControl.confirmQuestion(send));

        // A short answer's tokens follow how much the model thinks (a flat 600 cut GPT OSS medium/high off mid-thought).
        same(600, GroqLimits.brief("openai/gpt-oss-20b", "low"), "GPT OSS low");
        same(1_500, GroqLimits.brief("openai/gpt-oss-20b", "medium"), "GPT OSS medium");
        same(3_000, GroqLimits.brief("openai/gpt-oss-120b", "high"), "GPT OSS high");
        same(1_500, GroqLimits.brief("openai/gpt-oss-20b", ""), "GPT OSS at Groq's own level (medium)");
        same(600, GroqLimits.brief("qwen/qwen3-32b", "none"), "Qwen without thinking");
        same(1_500, GroqLimits.brief("qwen/qwen3-32b", ""), "Qwen thinking");
        same(600, GroqLimits.brief("llama-3.3-70b-versatile", ""), "a model that does not think");
    }

    /** 2026-12-07: self-control registry, LP/cassette deck & resume, browser panel & tab switch, STT/model fixes, and slimmed Decision options. */
    private static void selfControl1207() throws Exception {
        // Internal destinations opened reliably via SelfControl + VoiceWords.local.
        does("메타레이더 들어가죠", false, false, "do", "self_open", "screen", "radar");
        does("메타 레이더 바로 각이 들어가죠.", false, false, "do", "self_open", "screen", "radar");
        does("바로가기로 메타레이더 들어가줘", false, false, "do", "self_open", "screen", "radar");
        does("들퍼레앱 휴대폰 보안 메뉴로 들어가줘", false, false, "do", "self_open", "screen", "security");
        does("휴대폰 보안 열어줘", false, false, "do", "self_open", "screen", "security");
        does("나의학교 들어가줘", false, false, "do", "self_open", "screen", "board");
        does("연구실 열어줘", false, false, "do", "self_open", "screen", "lab");
        does("작업창 열어줘", false, false, "do", "self_open", "screen", "work");
        does("들퍼레 설정 열어줘", false, false, "do", "self_open", "screen", "settings");
        check(SelfControl.openSaid("설정 열어줘", false) == null, "bare 설정 stays external app");
        check(SelfControl.openSaid("갤러리 열어줘", false) == null, "bare 갤러리 stays external app");
        check(SelfControl.openSaid("아니 AI 브라우저에서 트레이딩뷰 탭 들어가줘.", false) == null, "multi-clause browser tab order is not stolen by self_open");

        // LP / cassette deck switch & non-song resume vs song playback.
        does("엘피플레이어 페이지에서 카세트모드로 전환해줘", false, false, "do", "lp_deck", "deck", "tape");
        does("하세트 모드로 갈까?", false, false, "do", "lp_deck", "deck", "tape");
        does("턴테이블 모드로 바꿔줘", false, false, "do", "lp_deck", "deck", "lp");
        same("", SelfControl.lpDeck("턴테이블 보여 줘"), "a bare 턴테이블 shown is the LP page, not the deck");
        same("", SelfControl.lpDeck("턴테이블로 가 줘"), "a bare 턴테이블 gone to is the LP page too");
        VoiceWords.Local resume1 = VoiceWords.local("음악이 꺼졌는데 재생해 줘.", false, false, false, PLACES,
            (name, exact) -> dev.jun.gyeot.core.AppNames.one(name, PHONE_APPS, ALIASES, exact), List.of(), true);
        same("do", resume1.kind(), "resume stopped music"); same("media", resume1.act().optString("tool"), "media resume"); same("play", resume1.act().optString("command"), "play");
        VoiceWords.Local resume2 = VoiceWords.local("LP 플레이어 재생해 줘.", false, false, false, PLACES,
            (name, exact) -> dev.jun.gyeot.core.AppNames.one(name, PHONE_APPS, ALIASES, exact), List.of(), true);
        same("do", resume2.kind(), "resume LP player"); same("media", resume2.act().optString("tool"), "media resume, not lp_song");
        VoiceWords.Local song = VoiceWords.local("LP 플레이어로 한로로 입춘 틀어줘", false, false, false, PLACES,
            (name, exact) -> dev.jun.gyeot.core.AppNames.one(name, PHONE_APPS, ALIASES, exact), List.of(), true);
        same("lp_song", song.act().optString("tool"), "named song on LP still plays song");
        same("한로로 입춘", song.act().optString("query"), "song query preserved");

        // AI browser panel open/close & tab-by-name switch.
        check(BrowserSpoken.of("AI 대화창 열어줘.") == BrowserSpoken.Order.PANEL_OPEN, "browser panel open");
        check(BrowserSpoken.of("AI 대화창 닫아줘") == BrowserSpoken.Order.PANEL_CLOSE, "browser panel close");
        same("TradingView", BrowserSpoken.switchTab("TradingView 탭으로 가줘"), "switch tab English");
        same("트레이딩뷰", BrowserSpoken.switchTab("아니 AI 브라우저에서 트레이딩뷰 탭 들어가줘."), "switch tab with uppercase AI browser prefix");
        does("아니 AI 브라우저에서 트레이딩뷰 탭 들어가줘.", false, false, "do", "browser_tab", "tab", "트레이딩뷰");
        does("AI 브라우저 들어가서", false, false, "do", "open_app", null, null);

        // STT rotation misrecognitions & compound close-and-home.
        does("아로고정으로 바꿔줘", false, false, "do", "rotation", "mode", "landscape");
        does("바로 고정으로 화면 바꾸죠.", false, false, "do", "rotation", "mode", "landscape");
        does("홈 하면 가로 고정으로 바꾸죠.", false, false, "do", "rotation", "mode", "landscape");
        does("홈 하면 새로 고정으로 바꾸죠.", false, false, "do", "rotation", "mode", "portrait");
        does("네이버 지도 끄고 홈 화면으로 가줘", false, false, "do", "close_app", "app", "네이버 지도");

        // Broken two-part recipient fragment join.
        same("이경훈에게 하이 보내 줘", SelfControl.joinFragment("하이 보내 줘", List.of("이경훈에게")), "joins recipient fragment");
        same("엄마한테 전화해 줘", SelfControl.joinFragment("전화해 줘", List.of("엄마한테")), "joins call recipient fragment");
        same("", SelfControl.joinFragment("오늘 날씨 어때", List.of("이경훈에게")), "non-send tail does not join");

        // Voice-control self model commands & STT effort misrecognition.
        same(VoiceControl.Command.NONE, VoiceControl.command("음성 조작을 Gemini Decision으로 바꾸죠.", false), "model change never hijacked as TO_CONTROL");
        check(SpokenModels.asked("음성 조작을 Gemini Decision으로 바꾸죠."), "recognized as model change");
        check(SpokenModels.asked("Decision Model로 바꿔줘."), "incomplete Decision Model change recognized");
        check(SpokenModels.asked("출원 레벨을 중간으로 바꾸죠."), "출원(추론) effort change recognized");
        List<String[]> levels = List.of(new String[]{"low", "낮음"}, new String[]{"medium", "중간"}, new String[]{"high", "높음"});
        SpokenModels.Offer astra = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.2-astra", "GPT-6.2-Astra", levels);
        SpokenModels.Offer gemDec = new SpokenModels.Offer(WorkBook.GEMINI, "gemini-decision-1", "Gemini 디시전", List.of());
        SpokenModels.Offer gptDec = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-decision-1", "GPT 디시전", List.of());
        SpokenModels.Result effortRes = SpokenModels.match("출원 레벨을 중간으로 바꾸죠.", List.of(astra, gemDec, gptDec), astra);
        same(SpokenModels.Kind.EFFORT, effortRes.kind(), "effort changed via 출원");
        same("medium", effortRes.effort(), "effort is medium");
        SpokenModels.Result ambigDec = SpokenModels.match("Decision Model로 바꿔줘.", List.of(astra, gemDec, gptDec), astra);
        same(SpokenModels.Kind.AMBIGUOUS, ambigDec.kind(), "ambiguous Decision Model asks between both instead of passing to AI");
        same(2, ambigDec.close().size(), "both Decision models offered");

        // Decision includes self-control choices (accepted by VoiceControl.decide) and slims 200 apps to APPS_SLIM while keeping relevant hits.
        List<VoiceDecision.App> many = new ArrayList<>();
        for (int i = 0; i < 199; i++) many.add(new VoiceDecision.App("앱" + i, "p" + i));
        many.add(new VoiceDecision.App("카카오톡", "com.kakao.talk"));
        VoiceDecision.Options o = VoiceDecision.options("카카오톡 열어줘", many, null, List.of(), false, "AI 브라우저", true);
        int openCount = 0; boolean hasKakao = false;
        for (var e : o.acts().entrySet()) {
            if (e.getKey().startsWith("open_")) {
                openCount++;
                if ("카카오톡".equals(e.getValue().optString("app"))) hasKakao = true;
            }
        }
        check(openCount <= VoiceDecision.APPS_SLIM, "slimmed open_ choices: " + openCount);
        check(hasKakao, "relevant app kept even when ranked last");
        for (String key : new String[]{"self_open_radar", "self_open_security", "lp_deck_tape", "lp_deck_lp", "browser_panel_open", "browser_panel_close"}) {
            check(o.criteria().containsKey(key), "Decision includes self-control choice: " + key);
            JSONObject act = VoiceDecision.choice(answer(key, 0.9), o).act();
            same(VoiceControl.Kind.DO, VoiceControl.decide(act.toString()).kind(), "VoiceControl.decide accepts " + key);
        }
    }

    /**
     * 2026-12-08 18:31–18:42 (준: "수행못한 요청 모두 가능하게 개선", "들퍼레 앱 내부 메뉴 세부 기능에 대한 지시 거부"): a place of
     * this app's screen named whole, a site gone to in the AI 브라우저 with no AI, an order on the app in front as a phone job
     * at once, "다시 닫아줘" no app named ‘다시’, "크롬 브라우저", and errors said without a tool's name.
     */
    /**
     * 2026-12-08 19:09–19:15, 음성 대화 (준: "음성조작모드에서는 잘 되던 것들이 음성대화모드에서는 잘 안돼"): "어, 이제 LP 플레이어
     * 들어가볼래" went to a hidden AI 브라우저 task, "빨리 홈 화면을 먼저 가야지" opened this app's 비서, "내 휴대폰 홈으로 가라니까"
     * this app's 내 휴대폰, and "아, 개념 글 들어가보자" over a site in Chrome ran 15.7 s out of sight.
     */
    private static void talk1909() {
        check(VoiceWords.lpPage("어, 이제 LP 플레이어 들어가볼래"), "LP 플레이어 들어가볼래");
        check(VoiceWords.lpPage("LP 플레이어 가보자"), "LP 플레이어 가보자");
        for (String w : new String[]{"빨리 홈 화면을 먼저 가야지", "내 휴대폰 홈으로 가라니까", "홈 화면으로 가야지", "폰 홈 화면으로 가 줘", "어 홈 화면 가 줘"}) {
            String[] k = VoiceWords.key(w);
            check(k != null && "home".equals(k[2]), "the phone's home: " + w);
        }
        for (String w : new String[]{"홈으로 가라", "홈 화면", "홈으로", "홈런이야"}) check(VoiceWords.key(w) == null, "no home key: " + w);
        same("개념 글", VoiceWords.opens("아, 개념 글 들어가보자"), "a button's words with a filler before");
        same("개념글", VoiceWords.opens("개념글 열어볼래"), "열어볼래");
        same("유튜브", VoiceWords.opens("어, 유튜브 열어 줘"), "an app after a filler");
        check(VoiceWords.ordered("개념 글 들어가보자") && VoiceWords.ordered("LP 플레이어 들어가볼래"), "…보자 · …볼래 after a verb are orders");
        check(!VoiceWords.ordered("나중에 보자") && !VoiceWords.ordered("내일 또 볼래"), "a plain 보자 · 볼래 is talk");
        // This app's own screens are not the phone's home, nor the LP page.
        for (String w : new String[]{"야, 홈이 아니야 이거는. 내 휴대폰 홈으로 가라니까", "휴대폰 바탕화면으로 가 줘", "들퍼레 앱 홈 화면 옆 LP 플레이어 열어 줘", "LP 플레이어 들어가 줘"}) {
            AppNavigation.Conversation c = new AppNavigation.Conversation(); c.heard(w);
            same("", c.pending(), "no screen of this app: " + w);
        }
        AppNavigation.Conversation own = new AppNavigation.Conversation(); own.heard("내 휴대폰 열어 줘");
        same("phone", own.pending(), "내 휴대폰 alone is this app's screen");
        own = new AppNavigation.Conversation(); own.heard("내 휴대폰 화면 보여 줘");
        same("phone", own.pending(), "내 휴대폰 화면 is this app's screen");
        check(AppNavigation.INSTRUCTIONS.contains("never say it cannot be done") && AppNavigation.INSTRUCTIONS.contains("LP 플레이어"), "the voice is told the phone's home and the LP page");
    }
    /**
     * 2026-12-08 19:32–19:36: "베사르 민족 앱 들어줘" (배달의민족 앱 열어줘, heard) went to 디시전 and 16.7 s of Nemotron Ultra and
     * found no app; in 음성 대화 "사진 좀 둘러봐줘" on 네이버 지도 was stopped at a tap as "읽기만 요청하셔서".
     */
    private static void record1932() throws Exception {
        same("베사르 민족 앱", VoiceWords.opens("베사르 민족 앱 들어줘."), "an app said with 들어줘");
        same("", VoiceWords.opens("이 노래 들어줘"), "a song to hear is no app to open");
        java.util.List<String> labels = java.util.List.of("배달의민족", "배민1", "카카오톡", "네이버 지도", "쿠팡이츠", "요기요", "배스킨라빈스", "당근", "토스");
        same("배달의민족", dev.jun.gyeot.core.AppNames.heardApp("베사르 민족", labels), "the app it sounds like");
        same("쿠팡이츠", dev.jun.gyeot.core.AppNames.heardApp("코팡이츠", labels), "the app it sounds like");
        same(null, dev.jun.gyeot.core.AppNames.heardApp("사과", labels), "no app like it");
        same(null, dev.jun.gyeot.core.AppNames.closest("베사르 민족", labels), "the strict match stays strict");
        for (String label : new String[]{"사진", "리뷰", "정보", "주변", "사진 3", "이미지 2/30", "방문자 리뷰"})
            check(dev.jun.gyeot.core.PhoneDecisionRisk.navigationControl(new org.json.JSONObject().put("label", label)), "a section or a picture to look at: " + label);
        for (String label : new String[]{"예약", "리뷰 쓰기", "저장", "공유", "다음"})
            check(!dev.jun.gyeot.core.PhoneDecisionRisk.navigationControl(new org.json.JSONObject().put("label", label)), "not a plain look: " + label);
    }
    /** 2026-12-08 19:30, 카톡's chat list: a name heard a little wrong ("이 경운창", "이 경문과 대화") is the room that sounds like it. */
    private static void room1930() throws Exception {
        org.json.JSONArray rows = new org.json.JSONArray()
            .put(new org.json.JSONObject().put("id", "e4").put("text", "이경훈, https://youtube.com/shorts/smQ4UjXM").put("flags", "click"))
            .put(new org.json.JSONObject().put("id", "e5").put("text", "이경희, 내일 봐").put("flags", "click"))
            .put(new org.json.JSONObject().put("id", "e6").put("text", "엄마, 사진").put("flags", "click"))
            .put(new org.json.JSONObject().put("id", "e7").put("text", "친구").put("flags", "click"));
        org.json.JSONObject screen = new org.json.JSONObject().put("snapshot_id", "s9").put("elements", rows);
        for (String[] w : new String[][]{{"이 경운창 들어가죠.", "e4"}, {"이 경문과 대화 들어가죠.", "e4"}, {"이경훈 대화창 들어가죠.", "e4"}, {"이경희 대화창 열어 줘", "e5"}}) {
            org.json.JSONObject tap = VoiceDecision.pressed(screen, VoiceWords.opens(w[0]));
            check(tap != null && w[1].equals(tap.optString("element")), "the room that sounds like it: " + w[0] + " → " + tap);
        }
        for (String w : new String[]{"박민수 대화창 들어가죠", "설정 들어가죠", "이경 들어가죠"}) check(VoiceDecision.pressed(screen, VoiceWords.opens(w)) == null, "no room like it: " + w);
    }
    /** 개발자 옵션의 '최소 너비' by voice (준: "그걸 음성조작으로 키우고 줄이게 할 수 있나?"). */
    private static void width1909() {
        Object[][] asks = {{"최소 너비 키워 줘", "up", 40}, {"최소너비 줄여 줘", "down", 40}, {"최소 너비 조금 키워 줘", "up", 20}, {"최소 너비 50 줄여 줘", "down", 50},
            {"최소 너비 600으로 해 줘", "set", 600}, {"최소 너비 육백으로 바꿔 줘", "set", 600}, {"최소 너비 원래대로 돌려 줘", "reset", 0}, {"최소 넓이 많이 늘려 줄래?", "up", 80},
            {"최소 너비 오십만큼 키워줘", "up", 50}, {"개발자 옵션 최소 너비 키워", "up", 40}, {"최소 너비 기본으로", "reset", 0}};
        for (Object[] a : asks) {
            SmallestWidth.Ask got = SmallestWidth.read((String) a[0]);
            check(got != null && a[1].equals(got.how()) && (int) a[2] == got.value(), "최소 너비: " + a[0] + " → " + got);
        }
        for (String w : new String[]{"최소 너비가 뭐야?", "최소 너비", "화면 크게 해 줘", "최소 너비 어디 있어", "글씨 줄여 줘"}) check(SmallestWidth.read(w) == null, "not an order: " + w);
        same(451, SmallestWidth.target(SmallestWidth.read("최소 너비 키워 줘"), 411, 411), "a step up");
        same(SmallestWidth.MIN, SmallestWidth.target(SmallestWidth.read("최소 너비 많이 줄여 줘"), 340, 411), "never under 320");
        same(SmallestWidth.MIN, SmallestWidth.target(SmallestWidth.read("최소 너비 100으로 해 줘"), 411, 411), "a width said under 320 stops at 320");
        same(822, SmallestWidth.target(SmallestWidth.read("최소 너비 2000으로 해 줘"), 411, 411), "never over twice the phone's own");
        same(411, SmallestWidth.target(SmallestWidth.read("최소 너비 원래대로"), 500, 411), "the phone's own");
        same(411, SmallestWidth.stock(1080, 420), "the phone's own from its pixels and density");
        check(SmallestWidth.reached(450, 451) && !SmallestWidth.reached(440, 451), "a few dp either way");
        check(SmallestWidth.row("최소 너비") && SmallestWidth.row("Smallest width") && !SmallestWidth.row("최소 너비 411dp"), "the row");
        check(SmallestWidth.ok("확인") && SmallestWidth.ok("OK") && !SmallestWidth.ok("취소"), "the button");
        check(SmallestWidth.line(SmallestWidth.read("최소 너비 키워 줘"), 411, 451, 411).equals("최소 너비 411dp → 451dp로 바꿨어요"), "the line");
        check(SmallestWidth.line(SmallestWidth.read("최소 너비 줄여 줘"), 320, 320, 411).contains("320dp보다 줄이지"), "at the floor: said why");
        VoiceWords.Local l = VoiceWords.local("최소 너비 키워 줘", false, false, false, java.util.List.of(), (n, e) -> "");
        check("do".equals(l.kind()) && "screen_width".equals(l.act().optString("tool")) && "up".equals(l.act().optString("how")), "done by the phone with no AI: " + l.act());
    }
    /**
     * 2026-12-08 21:39–21:52 기록 (준: "최소너비 잘 바꾸고 안 바꿔졌다고 말을해"): the app's own reading was steadily 1.6 times off
     * (1717 for 1062, 1129 for 700, 1757 for 1089, 1084 for 670), so every change was "바뀌지 않았어요" and "줄여 줘" from 700
     * set 1089. The width now is the setting's own number ("‎1,089 dp"), and a change is seen by it, the display's density or
     * the readings moving as the setting did. Then: names heard wrong, a bare follow-up, 개발자 옵션 by name, the box itself.
     */
    private static void width2139() {
        same(1089, SmallestWidth.number("\u200e1,089 dp"), "the row's number, a mark and a comma in it");
        same(700, SmallestWidth.number("700"), "the box's number");
        same(-1, SmallestWidth.number("최소 너비"), "no number");
        same(-1, SmallestWidth.number("12"), "not a width");
        SmallestWidth.Look then = new SmallestWidth.Look(1129, -1), now = new SmallestWidth.Look(1757, -1);
        check(SmallestWidth.seen(1089, 700, then, now, -1), "the reading moved just as the setting did: 1129 → 1757 is 700 → 1089");
        check(SmallestWidth.seen(670, 1089, new SmallestWidth.Look(1757, -1), new SmallestWidth.Look(1084, -1), -1), "1757 → 1084 is 1089 → 670");
        check(!SmallestWidth.seen(1089, 700, then, then, -1), "a reading that did not move: not seen");
        check(!SmallestWidth.seen(1089, 700, then, new SmallestWidth.Look(1300, -1), -1), "a reading that moved elsewhere: not seen");
        check(SmallestWidth.seen(1089, 700, then, now, 1089), "the row says it");
        check(SmallestWidth.seen(1089, -1, null, new SmallestWidth.Look(1757, 1090), -1), "the display's density says it");
        check(!SmallestWidth.seen(1089, -1, then, now, -1), "no number before, the readings alone cannot say it");
        same(1049, SmallestWidth.target(SmallestWidth.read("개발자 옵션에서 최소 너비 줄여줘."), 1089, 673), "a step from the setting's own number (it set 1089 from a reading of 1129)");
        check(SmallestWidth.unseen(1089, 670).contains("확인하지 못했어요") && !SmallestWidth.unseen(1089, 670).contains("바뀌지 않았"), "pressed, not seen: never said to have failed");
        // Names heard wrong.
        for (String w : new String[]{"휴대폰 하면 최소노비 줄여줘.", "휴대폰 화면 최소 높이 줄여줘.", "최소한업이 줄여줘."}) {
            SmallestWidth.Ask a = SmallestWidth.read(w);
            check(a != null && "down".equals(a.how()), "heard wrong, still 최소 너비: " + w + " → " + a);
        }
        // A bare follow-up, 최소 너비's only right after it was changed (VoiceControlService keeps when).
        for (Object[] w : new Object[][]{{"어 조금 더 줄여줘.", "down", 20}, {"화면 채선업이 조금 줄여.", "down", 20}, {"밑에서 너비 조금 더 키워줄래?", "up", 20}, {"더 줄여 줘", "down", 40}, {"50 더 키워 줘", "up", 50}}) {
            SmallestWidth.Ask a = SmallestWidth.again((String) w[0]);
            check(a != null && w[1].equals(a.how()) && (int) w[2] == a.value(), "a follow-up: " + w[0] + " → " + a);
        }
        for (String w : new String[]{"소리 좀 줄여 줘", "화면 밝기 줄여 줘", "글씨 키워 줘", "노래 소리 키워 줘", "엄마한테 보낼 사진 줄여 줘", "오늘 날씨 알려 줘"})
            check(SmallestWidth.again(w) == null, "not a follow-up: " + w);
        // 개발자 옵션 by name, and the box itself.
        for (String w : new String[]{"개발자 옵션 열어줘.", "휴대폰 개발자 옵션 열어줘.", "개발자 모드 열어줘.", "개발자 옵션 들어가 줘"}) {
            VoiceWords.Local l = VoiceWords.local(w, false, false, false, java.util.List.of(), (n, e) -> "");
            check("do".equals(l.kind()) && "settings".equals(l.act().optString("tool")) && "developer".equals(l.act().optString("panel")), "opened by name: " + w + " → " + l.act());
        }
        same("display", VoiceWords.settingsPage("디스플레이 설정 열어 줘"), "a screen with 설정 said");
        same("bluetooth", VoiceWords.settingsPage("블루투스 설정 들어가 줘"), "블루투스 설정");
        for (String w : new String[]{"블루투스 켜 줘", "개발자 옵션 어떻게 켜?", "개발자 옵션이 뭔가", "설정 열어 줘"}) same("", VoiceWords.settingsPage(w), "not a screen to open: " + w);
        check(dev.jun.gyeot.core.DeviceActions.PANEL_NAMES.contains("developer"), "the settings tool opens it");
        SmallestWidth.Ask open = SmallestWidth.read("개발자 모드 최소한의 창 열어줘.");
        check(open != null && SmallestWidth.Ask.OPEN.equals(open.how()), "the box opened: " + open);
        check(SmallestWidth.read("최소 너비 창 열어 줘") != null && SmallestWidth.Ask.OPEN.equals(SmallestWidth.read("최소 너비 창 열어 줘").how()), "최소 너비 창 열어 줘");
        same(1089, SmallestWidth.target(open, 1089, 673), "opening sets nothing");
        same("최소 너비 창 열었어요 · 지금 1089dp", SmallestWidth.line(open, 1089, 1089, 673), "said as opened");
    }
    /** The phone log (준: "시간간격 두고 일어난 기록이면 줄 띄우기", "전체복사하기랑 최근 로그 복사하기를 따로"). */
    /**
     * 준's phone log of 2026-12-09 02:33–02:42: the words that did nothing or went the long way. 최소 너비 heard 최선업; 트레이딩 is a
     * page 준 put on the home screen (said with 들퍼레 heard 들펄에); 음성 대화 heard 대하, 음성조작 heard 저장; "보안 설정 점검해 줘"
     * over 휴대폰 보안 is its page; "여, 홈 화면으로 가자" over music; 내 목소리's check scored again at the end of a long utterance.
     */
    /**
     * 2026-12-09 23:3x, 카톡 '응사마 오동혁' 방 (a friend's photo of a laptop listing, "이거 어때보여? 램 32기가 …"): the hand-over went
     * to the main chat with no picture and its AI said "질문과 이미지를 이 대화에서 볼 수 없어". Words that point at the screen take
     * its picture along; an answer to leave in the chat is written by the main chat and sent after a spoken yes.
     */
    private static void screen1209() {
        for (String w : new String[]{"오동혁 질문 분석해서 답변 남겨 줘", "이거 어때 보여?", "이 사진 분석해 줘", "화면에 보이는 거 읽어 줘", "카톡에 온 사진 뭐야",
                "단톡방 질문에 답장 달아 줘", "이거 괜찮은 매물이야?", "이건 뭐야", "이 노트북 어때", "방금 온 메시지 요약해 줘", "이 차트 분석해 줘", "올라온 사진 설명해 줘", "질문에 답 좀 써 줘"})
            check(VoiceBrief.onScreen(w), "points at the screen: " + w);
        for (String w : new String[]{"엔비디아 주가 어때", "오늘 날씨 알려 줘", "트레이딩뷰의 실스크 차트 분석해 줘.", "나스닥 뉴스 브리핑해 줘", "엔비디아 주가 알아봐 줘",
                "비트코인 시세 알려 줘", "LAES 실적 정리해 줘", "그거든 말이야", "같이가자", "질문 있어"})
            check(!VoiceBrief.onScreen(w), "names no screen: " + w);
        for (String w : new String[]{"오동혁 질문 분석해서 답변 남겨 줘", "답장 달아 줘", "이거 답장해 줘", "댓글 써 줘", "답 좀 남겨 줘", "답변 보내 줘"})
            check(VoiceBrief.replyAsked(w), "asks for a reply in the chat: " + w);
        for (String w : new String[]{"이거 어때 보여?", "질문에 답변해 줘", "답해 줘", "엔비디아 분석해 줘", "답변이 뭐야"})
            check(!VoiceBrief.replyAsked(w), "asks for no reply in the chat: " + w);
        String seen = VoiceBrief.screenNote(true, "카카오톡", "", false);
        check(seen.contains("attached") && seen.contains("카카오톡") && seen.contains("do not say you cannot see"), seen);
        check(!seen.contains("message to send"), "no reply asked, no message to send: " + seen);
        String reply = VoiceBrief.screenNote(true, "카카오톡", "", true);
        check(reply.contains("message to send") && reply.contains("Korean"), reply);
        String not = VoiceBrief.screenNote(false, "", "은행 앱이라 찍지 않아요", true);
        check(not.contains("could not be attached") && not.contains("은행 앱이라 찍지 않아요") && not.contains("do not guess") && !not.contains("message to send"), "not seen: why said, no reply: " + not);
        String q = VoiceBrief.replyQuestion("카카오톡", "램 32기가에 1테라면 79만 원은 괜찮은 가격 같아. 배터리 상태만 확인해 봐!");
        check(q.startsWith("‘램 32기가에") && q.contains("카카오톡의 지금 방에 보낼까요?") && q.endsWith("‘응 해 줘’ 하면 보낼게요"), q);
        check(q.length() < 90, "the question stays short: " + q);
        String job = VoiceBrief.replyJob("카카오톡", "괜찮아 보여!");
        check(job.startsWith("카카오톡 지금 열린 방에서만 | ") && job.contains("고치지 말고 그대로") && job.contains("다른 방") && job.endsWith("보낼 글: 괜찮아 보여!"), job);
        // The job sends: its spoken yes is still asked when it is not ours (VoiceControl.confirmFirst on a sending phone job).
        check(VoiceControl.confirmFirst(obj("act", "do", "tool", "phone_job", "app", "카카오톡", "request", job), false), "a sending job waits for a yes");
    }

    private static void record0233() throws Exception {
        SmallestWidth.Ask w = SmallestWidth.read("화면 최선업이 조금만 더 키워줄래?");
        check(w != null && SmallestWidth.Ask.UP.equals(w.how()), "최선업 is 최소 너비: " + w);
        check(SmallestWidth.read("최선을 다해 줄래?") == null, "최선을 다해 is no setting");
        same(VoiceControl.Command.TO_VOICE, VoiceControl.command("음성 대하모드로 가자.", false), "대하모드 is 대화 모드");
        same(VoiceControl.Command.TO_CONTROL, VoiceControl.command("음, 음성 저장 모드로 바꿔줘"), "음성 저장 모드 is 음성조작 모드");
        same(VoiceControl.Command.TO_CONTROL, VoiceControl.command("음성 조작 모드로 바꿔줘"), "음성 조작 모드");
        same(VoiceControl.Command.NONE, VoiceControl.command("음성 저장해 줘"), "a recording saved is not the mode");
        same(VoiceControl.Command.NONE, VoiceControl.command("음성 메모 저장 모드 뭐야?"), "a question is not");
        java.util.List<String> pages = java.util.List.of("LP", "트레이딩", "뉴스 모아보기");
        same("트레이딩", dev.jun.gyeot.core.VoiceWords.homePage("트레이딩 들어가죠.", pages), "a page by its name");
        same("트레이딩", dev.jun.gyeot.core.VoiceWords.homePage("들펄에 트레이딩 들어가죠.", pages), "들퍼레 heard 들펄에 before it");
        same("트레이딩", dev.jun.gyeot.core.VoiceWords.homePage("들퍼레 트레이딩 페이지 열어 줘", pages), "with 페이지");
        same("뉴스 모아보기", dev.jun.gyeot.core.VoiceWords.homePage("뉴스 모아보기로 가자", pages), "a name of two words");
        for (String x : new String[]{"트레이딩뷰 열어 줘", "트레이딩 분석해 줘", "트레이딩", "뉴스 틀어 줘", "유튜브 들어가 줘"})
            same("", dev.jun.gyeot.core.VoiceWords.homePage(x, pages), "not a page: " + x);
        same("", dev.jun.gyeot.core.VoiceWords.homePage("트레이딩 들어가죠", java.util.List.of()), "no pages: nothing");
        java.util.List<String> security = java.util.List.of("보안 설정 점검", "좀비폰 점검", "Wi-Fi 점검", "전체 검사", "앱 점검");
        same("보안 설정 점검", ScreenPlaces.named("보안 설정 점검해 줘.", "휴대폰 보안", security), "보안 설정 점검해 줘");
        same("좀비폰 점검", ScreenPlaces.named("좀비폰 점검 열어 줘", "휴대폰 보안", security), "opened by its name");
        same("전체 검사", ScreenPlaces.named("휴대폰 보안에서 전체 검사 해 줘", "휴대폰 보안", security), "검사 해 줘");
        same("", ScreenPlaces.named("보안 점검이 뭐야?", "휴대폰 보안", security), "a question is not");
        same("", ScreenPlaces.named("이거 확인해 줘", "휴대폰 보안", security), "확인해 with no place's name");
        dev.jun.gyeot.core.VoiceWords.Local home = local("여, 홈 화면으로 가자", false, true, false);
        check("do".equals(home.kind()) && home.act() != null && home.act().toString().contains("home"), "여, 홈 화면으로 가자 over music: home at once · " + home.kind() + " " + home.act());
        // 내 목소리: an utterance that does not pass whole is scored again at its end, three pieces at most, only when long.
        check(dev.jun.gyeot.core.OwnerVoice.parts(16000 * 8, 7700).size() == 3, "a long one: three pieces");
        int[] last = dev.jun.gyeot.core.OwnerVoice.parts(16000 * 8, 7700).get(0);
        check(last[1] == 16000 * 8 && last[1] - last[0] == 32000, "the first is the last two seconds");
        check(dev.jun.gyeot.core.OwnerVoice.parts(16000 * 2, 1600).isEmpty(), "a short one: none");
        check(dev.jun.gyeot.core.OwnerVoice.parts(16000 * 3, 3000).size() == 2, "three seconds: two pieces");
    }
    private static void log2139() {
        dev.jun.gyeot.core.PhoneLogBook book = new dev.jun.gyeot.core.PhoneLogBook();
        for (String l : new String[]{"21:47:24 ● 음성조작 모드 끝", "21:50:10 ● 음성조작 모드", "21:50:13   · 들림 · 개발자 모드 열어줘.", "21:50:16   · ⏱ …",
            "21:50:28   · 들림 · 개발자 모드 최소한의 창 열어줘.", "21:50:29   · ⏱ …", "21:42   · 초 없는 옛 줄", "23:59:58   · 자정 전", "00:00:01   · 자정 뒤"}) book.add(l);
        String t = book.text();
        check(t.contains("21:47:24 ● 음성조작 모드 끝\n\n21:50:10"), "three minutes apart: an empty line\n" + t);
        check(t.contains("21:50:13   · 들림 · 개발자 모드 열어줘.\n21:50:16"), "three seconds apart: none");
        check(t.contains("21:50:16   · ⏱ …\n\n21:50:28"), "twelve seconds apart: an empty line");
        check(t.contains("23:59:58   · 자정 전\n00:00:01"), "over midnight, three seconds: none");
        same(9, book.count(), "the empty lines are not counted");
        dev.jun.gyeot.core.PhoneLogBook recent = new dev.jun.gyeot.core.PhoneLogBook();
        for (String l : new String[]{"21:47:23   · 못 함", "21:47:24 ● 음성조작 모드 끝", "21:50:10 ● 음성조작 모드", "21:50:13   · 들림", "21:50:28   · 들림 둘"}) recent.add(l);
        same("21:50:10 ● 음성조작 모드\n21:50:13   · 들림\n\n21:50:28   · 들림 둘", recent.recentText(), "only the latest burst, since a pause of two minutes");
        same(3, recent.recentCount(), "its lines");
    }
    private static void record1208() throws Exception {
        java.util.List<String> tabs = java.util.List.of("개요", "추천", "추천 종목", "환승", "히트맵", "AI 데스크", "설정");
        for (String[] w : new String[][]{{"추천 보여줘.", "추천"}, {"추천 탭 보여 줘", "추천"}, {"메타 레이더에서 환승 열어 줘", "환승"}, {"히트맵으로 가 줘", "히트맵"},
            {"AI 데스크 탭 열어줘", "AI 데스크"}, {"추천 종목 보여 줘", "추천 종목"}, {"메타 레이더의 설정 화면 보여줘", "설정"}, {"좀 히트맵 보여 줘", "히트맵"}})
            check(w[1].equals(ScreenPlaces.named(w[0], "메타 레이더", tabs)), "a place named: " + w[0]);
        for (String w : new String[]{"추천해 줘", "추천 종목 분석해 줘", "보여줘", "유튜브 보여줘", "추천 뭐야?", "나스닥 보여줘"})
            check(ScreenPlaces.named(w, "메타 레이더", tabs).isEmpty(), "no place: " + w);

        // The AI 브라우저 goes to a site said whole by itself: a new tab when said ("세트로" is 새 탭으로 as heard).
        BrowserSpoken.Go g = BrowserSpoken.go("세트로 AI 타임스 들어가죠.");
        check(g != null && g.newTab() && "AI 타임스".equals(g.name()) && BrowserSpoken.address(g).contains("aitimes.com"), "세트로 AI 타임스");
        g = BrowserSpoken.go("새 탭에서 특이점이 온다 갤러리 들어가죠");
        check(g != null && g.newTab() && BrowserSpoken.address(g).contains("thesingularity"), "새 탭에서 특갤");
        g = BrowserSpoken.go("루리웹 들어가 줘");
        check(g != null && !g.newTab() && BrowserSpoken.address(g).contains("ruliweb"), "a known site in this tab");
        g = BrowserSpoken.go("github.com 열어 줘");
        check(g != null && "https://github.com".equals(BrowserSpoken.address(g)), "an address");
        g = BrowserSpoken.go("새 탭에서 모르는회사 홈페이지 들어가 줘");
        check(g != null && g.newTab() && WebSites.searched(BrowserSpoken.address(g)), "an unknown site: its first result");
        for (String w : new String[]{"개념글 들어가죠", "첫 번째 글 들어가 줘", "댓글 열어 줘", "새 탭 열어 줘", "다음 페이지로 가 줘", "로그인 들어가 줘", "위키백과 들어가서 요약해 줘", "뒤로 가 줘", "목록 들어가 줘", "트레이딩뷰 탭으로 가 줘"})
            check(BrowserSpoken.go(w) == null, "not a site to go to by itself: " + w);
        check(BrowserSpoken.go("위키백과 들어가 줘") != null, "위 inside a name is no position word");

        // An order on the screen in front shown: "이더리움 차트 보여줘" (a phone job there at once, no 10 s of a model).
        for (String w : new String[]{"이더리움 차트 보여줘.", "비트코인 일봉 보여 줘", "와치리스트 보여주세요"}) check(VoiceWords.screenShow(w), "shown on the screen: " + w);
        for (String w : new String[]{"보여줘", "날씨 보여줘", "뉴스 보여 줘", "추천 보여줘", "이 차트 분석해서 보여줘", "시세 보여줘", "오늘 일정이 어떤지 좀 자세하게 알기 쉽게 보여줄래"})
            check(!VoiceWords.screenShow(w), "no order on the screen: " + w);
        check(VoiceWords.screenOrder("트레이딩뷰 차트 켜줘.") && VoiceWords.appsNamed("트레이딩뷰 차트 켜줘.").contains("트레이딩뷰"), "트레이딩뷰 차트 켜줘: an order on TradingView");

        // 19:00: "트레이딩 뷰 이더리움 차트 띄워줘" (GPT 디시전 ask_ai 39%, then 18.7 s of Nemotron Ultra) and "이더리움 차트 띄워줘"
        // over TradingView: an order on TradingView at once, told what symbol to search; its GPT steps think at most 낮음.
        check(VoiceWords.screenOrder("트레이딩 뷰 이더리움 차트 띄워줘.") && VoiceWords.appsNamed("트레이딩 뷰 이더리움 차트 띄워줘.").contains("트레이딩 뷰"), "TradingView named: its phone job");
        check(VoiceWords.screenOrder("이더리움 차트 띄워줘."), "over TradingView: the app in front's");
        check(dev.jun.gyeot.core.ChartWords.symbolNote("이더리움 차트 띄워줘.").contains("이더리움(ETHUSD)으로") && dev.jun.gyeot.core.ChartWords.symbolNote("이더리움 차트 띄워줘.").contains("심볼 검색"), "the symbol to search: " + dev.jun.gyeot.core.ChartWords.symbolNote("이더리움 차트 띄워줘."));
        check(dev.jun.gyeot.core.ChartWords.symbolNote("비트코인 일봉 보여 줘").contains("BTCUSD"), "비트코인");
        check(dev.jun.gyeot.core.ChartWords.symbolNote("테슬라 차트로 바꿔 줘").contains("테슬라(TSLA)로"), "테슬라, its particle");
        // 21:35 "이더리움 차트 켜줄래": 켜줄래 is an order too (the job got no symbol and searched about).
        check(dev.jun.gyeot.core.ChartWords.symbolNote("이더리움 차트 켜줄래").contains("ETHUSD"), "켜줄래 is an order: " + dev.jun.gyeot.core.ChartWords.symbolNote("이더리움 차트 켜줄래"));
        for (String w : new String[]{"이더리움 시세 알려 줘?", "이더리움 뉴스", "유튜브 틀어 줘", "차트 띄워 줘"}) check(dev.jun.gyeot.core.ChartWords.symbolNote(w).isEmpty() || w.contains("시세"), "no symbol: " + w);
        check("low".equals(dev.jun.gyeot.core.Reasoning.atMostLow("high", List.of("low", "medium", "high"))) && "low".equals(dev.jun.gyeot.core.Reasoning.atMostLow("xhigh", List.of("none", "low", "medium", "high", "xhigh"))), "a phone step thinks at most 낮음");
        check("minimal".equals(dev.jun.gyeot.core.Reasoning.atMostLow("minimal", List.of("minimal", "low", "high"))) && "none".equals(dev.jun.gyeot.core.Reasoning.atMostLow("none", List.of("none", "low"))), "a lighter level as it is");
        check("high".equals(dev.jun.gyeot.core.Reasoning.atMostLow("high", List.of("medium", "high"))) && "".equals(dev.jun.gyeot.core.Reasoning.atMostLow("", List.of("low"))), "no low level: as it is");

        // "다시 닫아줘": no app named ‘다시’ (it closed one and paused the music).
        for (String w : new String[]{"다시 닫아줘.", "이제 닫아 줘", "그냥 꺼 줘", "이 앱 닫아 줘", "화면 꺼 줘"}) check(VoiceWords.shuts(w).isEmpty(), "no app named: " + w);
        check("트레이딩뷰".equals(VoiceWords.shuts("트레이딩뷰 꺼 줘")), "an app named");
        check("트레이딩뷰".equals(VoiceWords.shuts("트레이딩뷰 다시 닫아 줘")), "an app named, 다시 after it");

        // Errors as 준 hears them: never a tool's name, never the money line for a step that only failed.
        String stale = "화면이 바뀌었거나 읽은 지 오래됐어요. phone_screen으로 다시 읽어 주세요.";
        check("화면이 바뀌었거나 읽은 지 오래됐어요.".equals(PhoneTools.forOwner(stale)) && PhoneTools.staleScreen(stale), "stale: the reason only");
        check(!PhoneTools.forOwner("들퍼레 화면은 접근성으로 입력하지 않아요. 내부 화면 이동은 app_open_screen, 새 이미지 생성은 음성 비서의 app_generate_image를 사용하세요.").contains("app_"), "no tool names");
        check("그 단계를 하지 못했어요.".equals(PhoneTools.forOwner("phone_screen으로 다시 읽어 주세요.")), "nothing left: a plain reason");
        check(PhoneTools.notDone("", "그 요소가 더 이상 화면에 없어요. phone_screen으로 다시 읽어 주세요.").equals("그 요소가 더 이상 화면에 없어요."), "the step's own error, not the money line");
        check(PhoneTools.NOT_RUN.equals(PhoneTools.notDone("", "")), "nothing known: the old line");
        check(PhoneTools.notDone("결제는 하지 않아요.", "x").equals("결제는 하지 않아요."), "a refusal first");

        // The pages a browser job read, kept to its end.
        BrowserPagesRead read = new BrowserPagesRead();
        read.read("https://gall.dcinside.com/board/view/?id=a&no=1#top", "글 하나", "본문 ".repeat(1000), 3);
        read.read("https://gall.dcinside.com/board/view/?id=a&no=1", "글 하나", "본문", 7);
        read.note("https://gall.dcinside.com/board/view/?id=a&no=1", "그림은 GPU 사진 두 장");
        read.note("https://gall.dcinside.com/board/view/?id=a&no=1", "그림은 GPU 사진 두 장");
        read.read("about:blank", "", "", 8);
        org.json.JSONArray pages = read.json();
        check(pages.length() == 1 && pages.getJSONObject(0).getInt("times_read") == 2 && pages.getJSONObject(0).getInt("first_read_at_step") == 3, "one page by its address, read twice");
        check(pages.getJSONObject(0).getJSONArray("notes").length() == 1, "a note once");
        for (int i = 0; i < 60; i++) read.read("https://example.com/p/" + i, "p" + i, "글 ".repeat(800), 10 + i);
        pages = read.json();
        check(pages.length() == BrowserPagesRead.PAGES, "the newest 40");
        check(pages.getJSONObject(0).getString("start").length() <= BrowserPagesRead.OLD_WORDS + 1 && pages.getJSONObject(pages.length() - 1).getString("start").length() > BrowserPagesRead.OLD_WORDS + 1, "older pages shorter");
    }
}
