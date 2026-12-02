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
        check(WorkBook.GROQ.equals(VoiceControl.defaultEngine(all)), "the mode's own default stays Groq");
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
        System.out.println("Voice backup regression checks passed: " + checks);
    }

    /** The other lines of the same 기록: a yes said short, a website by its name, an app to close, an app's own screen. */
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
        check("do".equals(web.kind()) && "search".equals(web.act().optString("tool")) && "특이점이 온다 갤러리".equals(web.act().optString("query")), "searched at once: " + web.kind() + " " + web.act());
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
        check(NowPlaying.playerFor("", "com.android.chrome").isEmpty() && NowPlaying.playerFor("", "").isEmpty(), "no player in front: YouTube as before");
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
        for (String not : new String[]{"갤러리", "설정", "유튜브", "브라우저", "작업", ""}) check(AppNavigation.ownScreenNamed(not).isEmpty(), "not this app's by that word alone: " + not);
    }
}
