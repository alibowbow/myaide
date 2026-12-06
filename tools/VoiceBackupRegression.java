package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONObject;

/**
 * 음성조작, 2026-12-03 새벽 기록 (0.4.710): an unsure Gemini 디시전 handed to NVIDIA first, a spoken model change said only as it
 * really is, "재민이 디시전" heard as Gemini 디시전, and a socket that refuses stream_id going on over HTTP.
 */
public final class VoiceBackupRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    private static VoiceControl.Connection on(String engine) { return new VoiceControl.Connection(engine, true, true); }
    public static void main(String[] args) throws Exception {
        // 준: "제미니 디시전 백업이 groq으로 되어있는데 nim으로 바꿔줘".
        List<VoiceControl.Connection> all = List.of(on(WorkBook.GROQ), on(WorkBook.CHATGPT), on(WorkBook.NIM), on(WorkBook.GROK));
        check(WorkBook.NIM.equals(VoiceControl.decisionBackup(all)), "NIM first: " + VoiceControl.decisionBackup(all));
        check(WorkBook.NIM.equals(VoiceControl.defaultEngine(all)), "the mode's own free default is NVIDIA too (준: \"그록은 분당 제한이 빠듯해서\")");
        check(WorkBook.GROQ.equals(VoiceControl.decisionBackup(List.of(on(WorkBook.GROQ), on(WorkBook.CHATGPT), new VoiceControl.Connection(WorkBook.NIM, false, true)))), "NIM not connected: Groq");
        check(WorkBook.CHATGPT.equals(VoiceControl.decisionBackup(List.of(on(WorkBook.CHATGPT), new VoiceControl.Connection(WorkBook.NIM, true, false)))), "a paid NIM key is not taken by itself");
        check(VoiceControl.decisionBackup(List.of(on(WorkBook.GEMINI))).isEmpty(), "never Gemini");

        // 준: "음성조작중 음성조작 모델 바꾸는게 안되는데 됐다고 거짓으로 답해".
        check(VoiceControl.changedLine("Gemini 디시전으로 바꿨어요", "디시전", "디시전", true).equals("Gemini 디시전으로 바꿨어요"), "kept and answering: the matcher's line");
        String fell = VoiceControl.changedLine("Gemini 디시전으로 바꿨어요", "디시전", "GPT-6.1 Terra", true);
        check(!fell.contains("바꿨어요") && fell.contains("GPT-6.1 Terra") && fell.contains("연결"), "chosen but another answers: " + fell);
        String lost = VoiceControl.changedLine("Grok 4.7로 바꿨어요", "Grok 4.7", "GPT-6.1 Terra", false);
        check(lost.startsWith("모델을 바꾸지 못했어요") && lost.contains("GPT-6.1 Terra"), "not kept: " + lost);
        check(VoiceControl.changedLine("x", "Grok 4.7", "", false).contains("쓸 AI가 없어요"), "nothing answers");

        // "모델을 재민이 디시전으로 바꿔줘": the recognizer's 재민이 before 디시전 is Gemini.
        SpokenModels.Offer decision = new SpokenModels.Offer(WorkBook.GEMINI, DecisionPhone.MODEL, "Gemini 디시전", List.of()),
            terra = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.1-terra", "GPT-6.1 Terra", List.of());
        for (String said : new String[]{"모델을 재민이 디시전으로 바꿔줘", "Gemini decision 모델로 바꿔줘", "제미나이 디시전으로 바꿔 줘"}) {
            SpokenModels.Result r = SpokenModels.match(said, List.of(terra, decision), terra);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == decision, said + " → " + r.kind() + " " + (r.offer() == null ? "" : r.offer().label()));
        }
        check(SpokenModels.match("재민이한테 전화해 줘", List.of(terra, decision), terra).kind() != SpokenModels.Kind.CHANGED, "a friend's name is no model");

        // "Unsupported parameter: stream_id" with no param: the socket is given up for HTTP, not the takeover.
        JSONObject noParam = new JSONObject().put("type", "error").put("status", 400).put("error", new JSONObject().put("type", "invalid_request_error").put("message", "Unsupported parameter: stream_id"));
        check(new ResponseSocket.ApiFailure(noParam).transportUnsupported(), "stream_id named only in the message");
        JSONObject other = new JSONObject().put("type", "error").put("status", 400).put("error", new JSONObject().put("message", "Unsupported parameter: temperature").put("param", "temperature"));
        check(!new ResponseSocket.ApiFailure(other).transportUnsupported(), "another refused parameter is not the socket's");
        record1203();
        terra();
        away0137();
        System.out.println("Voice backup regression checks passed: " + checks);
    }

    /** The other lines of the same 기록: a yes said short, a website by its name, an app to close, an app's own screen. */
    /**
     * 준: "지피티 6.1테라로 바꿔달라 아무리말해도 같은 메세지가 떠": the recognizer wrote Terra in Hangul (테라), only "gpt 6.1"
     * was heard, both GPT-6.1 Terra and GPT-6.1-Sol fit, and every try asked "… 중 어느 거요?". A name alone did not answer it.
     */
    private static void terra() {
        SpokenModels.Offer terra = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.1-terra", "GPT-6.1 Terra", List.<String[]>of(new String[]{"high", "높음"}, new String[]{"low", "낮음"}));
        SpokenModels.Offer sol = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.1-sol", "GPT-6.1-Sol", List.of());
        SpokenModels.Offer mini = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.1-mini", "GPT-6.1 mini", List.of());
        SpokenModels.Offer luna = new SpokenModels.Offer(WorkBook.GROK, "grok-5-luna", "Grok 5 Luna", List.of());
        List<SpokenModels.Offer> offers = List.of(terra, sol, mini, luna);
        String[][] said = {
            {"지피티 6.1테라로 바꿔 줘", "GPT-6.1 Terra"}, {"지피티 6.1 테라로 바꿔줘", "GPT-6.1 Terra"}, {"GPT 6.1 테라 모델로 바꿔", "GPT-6.1 Terra"},
            {"지피티 육점일 테라로 바꿔 줘", "GPT-6.1 Terra"}, {"GPT 6.1 솔로 바꿔 줘", "GPT-6.1-Sol"}, {"지피티 6.1 솔로 바꿔", "GPT-6.1-Sol"},
            {"지피티 6.1 미니로 바꿔 줘", "GPT-6.1 mini"}, {"그록 5 루나로 바꿔 줘", "Grok 5 Luna"},
        };
        for (String[] c : said) {
            SpokenModels.Result r = SpokenModels.match(c[0], offers, null);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer().label().equals(c[1]), c[0] + " → " + r.kind() + " " + r.say());
        }
        SpokenModels.Result both = SpokenModels.match("지피티 6.1로 바꿔 줘", offers, null);
        check(both.kind() == SpokenModels.Kind.AMBIGUOUS && both.close().size() == 3, "no name said: still asked " + both.say());
        // The answer to the question: a name or a place alone, with or without 바꿔, and the level said with it.
        List<SpokenModels.Offer> close = List.of(terra, sol);
        String[][] answers = {{"테라", "GPT-6.1 Terra"}, {"테라로 해 줘", "GPT-6.1 Terra"}, {"테라 거", "GPT-6.1 Terra"}, {"솔", "GPT-6.1-Sol"},
            {"솔로", "GPT-6.1-Sol"}, {"Sol", "GPT-6.1-Sol"}, {"첫 번째", "GPT-6.1 Terra"}, {"두 번째 거", "GPT-6.1-Sol"}, {"뒤에 거", "GPT-6.1-Sol"},
            {"마지막 거로", "GPT-6.1-Sol"}, {"지피티 6.1테라로 바꿔 줘", "GPT-6.1 Terra"}};
        for (String[] c : answers) {
            SpokenModels.Result r = SpokenModels.pick(c[0], close);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer().label().equals(c[1]), "answer " + c[0] + " → " + r.kind());
        }
        SpokenModels.Result high = SpokenModels.pick("테라 하이로", close);
        check(high.kind() == SpokenModels.Kind.CHANGED && high.offer() == terra && "high".equals(high.effort()), "answer with a level: " + high.say());
        for (String noise : new String[]{"응", "음악 틀어 줘", "다음 곡", "집으로 가자", "", "바꿔 줘", "지피티 6.1"})
            check(SpokenModels.pick(noise, close).kind() == SpokenModels.Kind.NOT_ASKED, "no answer: " + noise);
        check(SpokenModels.pick("테라", List.of(terra)).kind() == SpokenModels.Kind.NOT_ASKED, "nothing was asked between two");
        // How a Hangul word sounds against a Latin name word: alike where Korean hears them alike, not where it does not.
        String[][] alike = {{"테라", "terra"}, {"솔", "sol"}, {"아스트라", "astra"}, {"루나", "luna"}, {"미니", "mini"}, {"프로", "pro"}, {"플래시", "flash"}, {"소넷", "sonnet"}, {"노바", "nova"}};
        for (String[] c : alike) check(SpokenModels.soundsLike(c[0], c[1]), c[0] + " sounds like " + c[1]);
        String[][] apart = {{"바꿔", "sol"}, {"테라", "sol"}, {"솔", "terra"}, {"해", "h"}, {"줘", "jo"}, {"노래", "nova"}, {"모델", "mini"}};
        for (String[] c : apart) check(!SpokenModels.soundsLike(c[0], c[1]), c[0] + " is not " + c[1]);
        // The question's own voice glued in front of the answer: only what follows it.
        check(VoiceControl.withoutOwnQuestion("GPT-6.1 Terra, GPT-6.1-Sol 중 어느 거요. 이름만 말해 주세요 테라").equals("테라"), "the question's voice cut off");
        check(VoiceControl.withoutOwnQuestion("GPT-6.1 Terra, GPT-6.1-Sol 중 어느 거요 솔").equals("솔"), "cut at the question's end word too");
        // The question's voice heard back after it ended (4 letters or more of it alone) is no command; the answer is.
        String q = VoiceControl.spoken("길안내를 끌까요? ‘응’ 하면 할게요");
        for (String echo : new String[]{"길안내를 끌까요 응 하시면 할 게", "길안내를 끌까", "하시면 할게", "길안내를 끌까요?"}) check(VoiceControl.ownEcho(echo, q), "echo: " + echo);
        for (String answer : new String[]{"응", "응 해 줘", "네", "길안내 꺼 줘", "아니", "다음 곡", ""}) check(!VoiceControl.ownEcho(answer, q), "answer: " + answer);
        check(!VoiceControl.ownEcho("길안내를 끌까요", ""), "no question asked: no echo");
        check(VoiceControl.whichModel(both.say()).endsWith("이름만 말해 주세요"), "the question says a name will do");
        check(VoiceControl.spoken(VoiceControl.whichModel("GPT-6.1 Terra, GPT-6.1-Sol 중 어느 거요?")).contains("이름만 말해 주세요"), "said aloud whole");
    }

    /**
     * 2026-12-03 01:37 기록: "창을 최소화해 줘" (close_app 92%), "창을 내려서 백그라운드 노트를 들어줘" (64%), "유튜브 뮤직 창을 내려줘"
     * (Nemotron: close_app) asked to close the app, which stops the music: the home screen instead, the sound left playing, and not
     * asked when it is an order.
     */
    private static void away0137() {
        JSONObject close = new JSONObject().put("act", "do").put("tool", "close_app");
        JSONObject closeYtm = new JSONObject().put("act", "do").put("tool", "close_app").put("app", "YouTube Music");
        for (String w : new String[]{"창을 최소화해 줘.", "창을 내려서 백그라운드 노트를 들어줘.", "유튜브 뮤직 창을 내려줘.", "백그라운드로 재생해 줘", "창 좀 내려 줘", "홈으로 보내 줘"}) {
            for (JSONObject act : new JSONObject[]{close, closeYtm}) {
                JSONObject meant = VoiceWords.meant(act, w);
                check("phone_key".equals(meant.optString("tool")) && "home".equals(meant.optString("key")), w + " → " + meant);
            }
            check(!VoiceControl.confirmFirst(VoiceWords.meant(close, w), true, w) || !VoiceWords.ordered(w), "an order is done over music too: " + w);
        }
        for (String w : new String[]{"유튜브 뮤직 꺼 줘", "앱 닫아 줘", "창 닫고 백그라운드 꺼 줘", "알림창 내려 줘", "종료해 줘", "유튜브 뮤직 그만"})
            check("close_app".equals(VoiceWords.meant(close, w).optString("tool")) && VoiceWords.meant(closeYtm, w) == closeYtm, "a closing stays: " + w);
        // The app said fills a close that had none (2026-12-06 "유튜브 꺼져."): "유튜브 뮤직 꺼 줘" closes 유튜브 뮤직.
        check("유튜브 뮤직".equals(VoiceWords.meant(close, "유튜브 뮤직 꺼 줘").optString("app")), "the app said: " + VoiceWords.meant(close, "유튜브 뮤직 꺼 줘"));
        JSONObject open = new JSONObject().put("act", "do").put("tool", "open_app").put("app", "유튜브 뮤직");
        check(VoiceWords.meant(open, "창을 최소화해 줘") == open, "only a closing is turned into the home screen");
    }

    private static void record1203() {
        // "홈 화면으로 갈까요?" → "가져." (가 줘): a yes, only with nothing playing and no navigation voice.
        for (String yes : new String[]{"가져.", "가 줘", "그래", "좋아", "해 줘", "응", "네"}) check(VoiceWords.loneYes(yes, false, false), "a yes: " + yes);
        check(!VoiceWords.loneYes("가져.", true, false) && !VoiceWords.loneYes("가져?", false, false) && !VoiceWords.loneYes("가져와", false, false), "not over music, not a question, not another word");
        // Websites by their names: a web search, not the phone's 갤러리 app.
        String[][] sites = {{"특이점이 온다 갤러리 들어가죠.", "특이점이 온다 갤러리"}, {"특이점이 온다 DC 갤러리 들어가 줘", "특이점이 온다 DC 갤러리"},
            {"특길 사이트 들어가죠.", "특길"}, {"룰리웹 들어가죠.", "룰리웹"}, {"루리웹 접속해 줘", "루리웹"}, {"디시인사이드 열어 줘", "디시인사이드"}};
        for (String[] site : sites) check(VoiceWords.site(site[0]).equals(site[1]), site[0] + " → " + VoiceWords.site(site[0]));
        for (String app : new String[]{"갤러리 열어 줘", "내 사진 갤러리 열어 줘", "삼성 갤러리 열어 줘", "크롬 브라우저 열어 줘", "카톡 열어서 엄마한테 보내 줘", "특겔 들어가죠.", "커튼 켜서"})
            check(VoiceWords.site(app).isEmpty(), "not a website: " + app + " → " + VoiceWords.site(app));
        VoiceWords.Local web = VoiceWords.local("특이점이 온다 갤러리 들어가죠.", false, false, false, List.of(), (name, exact) -> null);
        // 2026-12-06: the site itself, not a search for it (WebSites; VoiceControlRegression.web1206).
        check("do".equals(web.kind()) && "open_url".equals(web.act().optString("tool")) && "특이점이 온다 갤러리".equals(web.act().optString("site"))
            && web.act().optString("url").contains("id=thesingularity"), "opened at once: " + web.kind() + " " + web.act());
        check("do".equals(VoiceWords.local("루리웹 들어가 줘", false, true, false, List.of(), (name, exact) -> null).kind()), "at once while a song plays too (only a search opens)");
        VoiceWords.Local app = VoiceWords.local("루리웹 들어가 줘", false, false, false, List.of(), (name, exact) -> "루리웹");
        check("open_app".equals(app.act().optString("tool")), "an installed app of that name opens first");
        // "네이버 지도 꺼 줘" → 디시전 open 66%: closed, never opened.
        JSONObject open = new JSONObject().put("act", "do").put("tool", "open_app").put("app", "네이버지도");
        for (String close : new String[]{"네이버 지도 꺼 줘.", "아니 꺼주라고.", "갤러리 열지 마.", "네이버 지도 닫아 줘", "네이버 지도 종료해"}) {
            JSONObject meant = VoiceWords.meant(open, close);
            check("close_app".equals(meant.optString("tool")) && "네이버지도".equals(meant.optString("app")), close + " → " + meant);
        }
        for (String keep : new String[]{"네이버 지도 열어 줘", "네이버 지도 켜 줘", "크롬 들어가 줘"}) check(VoiceWords.meant(open, keep) == open, "an opening stays: " + keep);
        JSONObject media = new JSONObject().put("act", "do").put("tool", "media").put("command", "pause");
        check(VoiceWords.meant(media, "노래 꺼 줘") == media, "only an opening is turned into a closing");
        // "유튜브 뮤직으로 한로로 입춘 틀어 줘" played in the YouTube app: 디시전's play option dropped the player said.
        JSONObject ytm = VoiceDecision.options("유튜브 뮤직으로 한로로 입춘 틀어줘", List.of(), null, List.of()).acts().get("play");
        check(ytm != null && PlayRequest.YOUTUBE_MUSIC.equals(ytm.optString("app")) && "한로로 입춘".equals(ytm.optString("query")), "the player goes with the song: " + ytm);
        JSONObject melon = VoiceDecision.options("멜론으로 아이유 틀어 줘", List.of(), null, List.of()).acts().get("play");
        check(melon != null && "com.iloen.melon".equals(melon.optString("app")) && "아이유".equals(melon.optString("query")), "멜론: " + melon);
        JSONObject plain = VoiceDecision.options("한로로 입춘 틀어 줘", List.of(), null, List.of()).acts().get("play");
        check(plain != null && !plain.has("app") && "한로로 입춘".equals(plain.optString("query")), "no player said, none chosen here: " + plain);
        check(VoiceDecision.options("유튜브 뮤직으로 한로로 입춘 틀어줘", List.of(), null, List.of()).criteria().get("play").contains("유튜브뮤직"), "the option names the player for the judge");
        // "유튜브 뮤직 앱으로" (YT Music opened) then "…입춘 틀어 줘": the player in front, when none is named.
        check(PlayRequest.YOUTUBE_MUSIC.equals(NowPlaying.playerFor("", PlayRequest.YOUTUBE_MUSIC)), "YT Music in front plays it");
        check(NowPlaying.playerFor("", "com.android.chrome").isEmpty() && NowPlaying.playerFor("", "").isEmpty(), "no player in front: the default");
        check(NowPlaying.playerFor("", PlayRequest.YOUTUBE).isEmpty(), "the YouTube app in front is no reason for a song");
        JSONObject asked = VoiceDecision.options("한로로 입춘 틀어줄래?", List.of(), null, List.of()).acts().get("play");
        check(asked != null && !asked.has("app") && "한로로 입춘".equals(asked.optString("query")), "an ask said as a question is a play: " + asked);
        JSONObject tubed = VoiceDecision.options("유튜브에서 한로로 입춘 틀어줄래?", List.of(), null, List.of()).acts().get("play");
        check(tubed != null && PlayRequest.YOUTUBE.equals(tubed.optString("app")) && "한로로 입춘".equals(tubed.optString("query")), "유튜브에서 …: " + tubed);
        check("com.iloen.melon".equals(NowPlaying.playerFor("com.iloen.melon", PlayRequest.YOUTUBE_MUSIC)), "a player named wins over the one in front");
        // 준: "운전하니까 안보이지 전방주시해야되는데", "폰화면을 못보자나": a question is said aloud, plainly.
        JSONObject send = new JSONObject().put("act", "do").put("tool", "message").put("who", "엄마").put("text", "곧 도착");
        String quiet = VoiceControl.spoken(VoiceControl.confirmQuestion(send, false)), music = VoiceControl.spoken(VoiceControl.confirmQuestion(send, true));
        check(quiet.endsWith("응 하시면 할게요") && !quiet.contains("‘") && !quiet.contains("’"), "said plainly: " + quiet);
        check(music.endsWith("응 해 줘 라고 하시면 할게요"), "over music, how to answer: " + music);
        check(VoiceControl.speakingMs(quiet) > 2000 && VoiceControl.speakingMs("") == 1500, "the microphone waits while it speaks: " + VoiceControl.speakingMs(quiet));
        check(VoiceControl.withoutOwnQuestion("엄마한테 곧 도착 보낼까요? 응 하시면 할게요. 응").equals("응"), "the answer glued after the question's voice");
        check(VoiceControl.withoutOwnQuestion("응 해 줘").equals("응 해 줘"), "an answer alone stays as it is");
        // "마이튜브 켜 줘" → "'마이튜브' 앱은 이 휴대폰에서 못 찾았어요": this app's own screen.
        check("mytube".equals(AppNavigation.ownScreenNamed("마이튜브")) && "mytube".equals(AppNavigation.ownScreenNamed("마이 튜브 앱")), "마이튜브 is this app's");
        for (String not : new String[]{"갤러리", "설정", "유튜브", "작업", "크롬", "삼성 인터넷", "웨일 브라우저", "돌핀 브라우저", "엣지 브라우저", ""}) check(AppNavigation.ownScreenNamed(not).isEmpty(), "not this app's by that word alone: " + not);
        // 2026-12-05 음성조작: "AI 브라우저 들어가줄래?" opened another app called AI 브라우저, "델퍼레 브라우저 들어가 줘" Perplexity:
        // this app's browser by its own names comes first; a bare 브라우저 is ours only when no installed app is named exactly that.
        for (String own : new String[]{"AI 브라우저", "ai브라우저", "에이아이 브라우저", "들퍼레 브라우저", "델퍼레 브라우저", "들프레 브라우저", "들파레 브라우저", "들퍼레의 브라우저", "들퍼레 앱 브라우저", "인앱 브라우저", "앱 브라우저", "우리 브라우저", "들퍼레 AI 브라우저", "AI 브라우저 앱"})
            check("browser".equals(AppNavigation.ownScreenNamed(own)) && AppNavigation.ownFirst(own), "this app's browser, first: " + own);
        check("browser".equals(AppNavigation.ownScreenNamed("브라우저")) && !AppNavigation.ownFirst("브라우저"), "a bare 브라우저: ours after an app of that exact name");
        check(VoiceWords.opens("AI 브라우저 들어가줄래?").equals("AI 브라우저") && VoiceWords.opens("델퍼레 브라우저 들어가 줘.").equals("델퍼레 브라우저"), "the fast path reads the name: " + VoiceWords.opens("AI 브라우저 들어가줄래?"));
        // 2026-12-06 01:13: "AI 브라우저 틀어줘." was no "…열어 줘": 디시전 handed it to the main chat, which said "여기서는 AI 브라우저를
        // 직접 열 수 없어요" (준: "Ai 브라우저 여는거 여전히 안돼", "들퍼레브라우저"). Any verb of opening it, with no AI.
        for (String said : new String[]{"AI 브라우저 틀어줘.", "AI 브라우저 틀어 줘", "들퍼레브라우저 열어 줘", "들퍼레 브라우저 틀어줘", "들퍼레브라우저", "AI 브라우저로 가 줘",
                "들퍼레 브라우저 보여 줘", "에이아이 브라우저 켜 줘", "AI 브라우저 들어가줄래?", "델퍼레 브라우저 띄워 줘."}) {
            VoiceWords.Local l = VoiceWords.local(said, false, false, false, java.util.List.of(), (n, e) -> null);
            check("open_app".equals(l.act() == null ? "" : l.act().optString("tool")) && "browser".equals(AppNavigation.ownScreenNamed(l.act().optString("app"))), "this app's browser opened at once: " + said + " → " + l.kind() + " " + l.act());
        }
        check(VoiceWords.opensOwnBrowser("들퍼레브라우저", true).isEmpty(), "its name alone over music is no order");
        for (String not : new String[]{"크롬 브라우저 틀어 줘", "브라우저 틀어 줘", "노래 틀어 줘", "AI 브라우저에서 탭 하나 새로 띄워 줘", "웹 브라우저 열어 줘"})
            check(VoiceWords.opensOwnBrowser(not, false).isEmpty(), "not an opening of this app's browser: " + not);
        // 준: "퍼레 대화창으로 넘어가는거 없애줘": the orders the main chat got that day (nothing moved on the phone) are orders, never
        // a hand-over; what asks for an answer still goes there.
        for (String order : new String[]{"와치리스트 들어가죠.", "AI 브라우저에서 탭 하나 새로 띄우고 AI 타임스 사이트 들어가 줘.", "현재 화면에 보이는 브라우저에서 탭을 하나 새로 띄워 줘.",
                "AI 브라우저 틀어줘.", "카톡 열어서 엄마 찾아 줘", "트레이딩뷰 들어가 줄래?", "설정에서 블루투스 켜 줘"})
            check(dev.jun.gyeot.core.VoiceBrief.order(order), "an order, never the main chat's: " + order);
        for (String ask : new String[]{"트레이딩뷰의 실스크 차트 분석해 줘.", "오늘 나스닥 어때?", "LAES 뉴스 브리핑해 줘", "내일 날씨 알려 줘", "엔비디아 주가 얼마야", "AI 반도체 조사해 줘", "왜 떨어졌어?"})
            check(!dev.jun.gyeot.core.VoiceBrief.order(ask), "a question for the main chat: " + ask);
        check(AppNavigation.namesOwnBrowser("AI 브라우저에서 탭 하나 새로 띄우고 AI 타임스 사이트 들어가 줘.") && AppNavigation.namesOwnBrowser("들퍼레브라우저에서 네이버 열어 줘")
            && !AppNavigation.namesOwnBrowser("크롬 브라우저에서 네이버 열어 줘") && !AppNavigation.namesOwnBrowser("와치리스트 들어가죠"), "an order for this app's browser, by its name anywhere");
        check(dev.jun.gyeot.core.BrowserSpoken.of("들퍼레 브라우저에서 새 탭 열어 줘") == dev.jun.gyeot.core.BrowserSpoken.Order.NEW_TAB
            && dev.jun.gyeot.core.BrowserSpoken.of("AI 브라우저에서 탭 하나 새로 띄워 줘") == dev.jun.gyeot.core.BrowserSpoken.Order.NEW_TAB, "the browser's own short order, its name said first");
    }
}
