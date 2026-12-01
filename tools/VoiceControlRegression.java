package dev.jun.gyeot;

import dev.jun.gyeot.core.NimProtocol;
import dev.jun.gyeot.core.SpeechGate;
import dev.jun.gyeot.core.SpokenModels;
import dev.jun.gyeot.core.VoiceControl;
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
        System.out.println("Voice control regression checks passed: " + checked);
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

    /** Gemini 3.5 Transcribe Live by default; Whisper and the phone's recognizer when chosen or when the chosen one cannot run. */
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
        same(WorkBook.GROQ, VoiceControl.defaultEngine(c), "Groq's free tier first");
        same(WorkBook.CHATGPT, VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.GROQ, false, true), new VoiceControl.Connection(WorkBook.CHATGPT, true, true), new VoiceControl.Connection(WorkBook.NIM, true, true))), "the GPT subscription next");
        same("", VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.CLAUDE, true, false), new VoiceControl.Connection(WorkBook.GEMINI, true, false))), "a paid key is never a default");
        same("", VoiceControl.defaultEngine(List.of(new VoiceControl.Connection(WorkBook.GEMINI, true, true))), "Gemini is never a default");
        same(WorkBook.CLAUDE, VoiceControl.engine(WorkBook.CLAUDE, c), "the user's own pick, paid or not");
        same(WorkBook.GROQ, VoiceControl.engine(WorkBook.CLAUDE, List.of(new VoiceControl.Connection(WorkBook.CLAUDE, false, false), new VoiceControl.Connection(WorkBook.GROQ, true, true))), "a pick disconnected: a free one");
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
            String clean = VoiceControl.clean(words), local;
            VoiceControl.Command command = VoiceControl.command(clean);
            if (clean.isEmpty()) local = "invented";
            else if (command != VoiceControl.Command.NONE) local = "command:" + command;
            else if (VoiceControl.navigationPrompt(clean)) local = "navigation";
            else if (SpokenModels.asked(clean)) local = "model";
            else local = "";
            rendered.put(new JSONObject().put("local", local).put("input", VoiceControl.input(m, clean)));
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
            boolean waits = d.kind() == VoiceControl.Kind.DO && VoiceControl.confirmFirst(d.act(), playing);
            decided.put(new JSONObject().put("kind", d.kind().name()).put("act", d.act() == null ? JSONObject.NULL : d.act()).put("say", d.say()).put("why", d.why()).put("waits", waits));
        }
        Files.writeString(out, decided.toString(1), StandardCharsets.UTF_8);
    }
}
