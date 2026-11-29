package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONObject;

/**
 * Only real requests are requests, on GPT-Live (the drive's log: 네이버 지도 in front, YouTube music playing). Words become an
 * input only once the voice acts on them (core/LiveHeard): a lyric it lets pass is never an input, so it cannot drop a held
 * report, reset the phone job or keep the call alive. A hand-off over music that nothing marks as said to the assistant is
 * checked by the hands first (core/VoiceAddress), with only two lanes: the app never drops a turn. A hands' call knows its
 * hand-off (core/LiveDelegations), so it runs on those words at once instead of waiting 1.5 s for words that never come.
 * The fixtures are the log's own lines. Run by tools/build.py.
 */
final class LiveInputRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    static final String LYRIC_1 = "you약 할 때부터 지속 40일 후는 약 사용 당시 9월입니다. 당시 후 5회 전입니다 이벤트이고, 기간이 차례대로 가면 9월을 쭉 찾아주시면";
    static final String LYRIC_2 = "약을 빼니까, 지속 40일 후가 약을 빼고 9월입니다.그때 전후 5회 전이다라고 날짜 알림이 날짜 순서대로 정리 좀 해줘.";
    static final VoiceAddress.Scene YOUTUBE = new VoiceAddress.Scene(true, "YouTube");

    public static void main(String[] args) {
        lanes();
        handOffText();
        passing();
        complaints();
        questions();
        heardTurns();
        appTurnsAndHush();
        delegations();
        rules();
        System.out.println("Live input regression checks passed: " + checked);
    }

    static void lanes() {
        // Nothing plays: everything goes on as it was said, garbled or not.
        same(VoiceAddress.Lane.ACT, VoiceAddress.lane(LYRIC_1, LYRIC_1, VoiceAddress.Scene.QUIET, false, ""), "no media: as before");
        // Music plays: the two lyric hand-offs of 01:49:48 and 01:52:21 are checked.
        same(VoiceAddress.Lane.CHECK, VoiceAddress.lane(LYRIC_1, LYRIC_1, YOUTUBE, false, ""), "01:49:48 over YouTube");
        same(VoiceAddress.Lane.CHECK, VoiceAddress.lane(LYRIC_2, LYRIC_2, YOUTUBE, false, ""), "01:52:21 over YouTube");
        // Said to the assistant over the music: its name first (misheard too), a thing said to the music, a correction.
        for (String said : List.of("퍼레야 한로로 입춘 틀어줘", "버레야 다음 곡", "들퍼레 소리 좀 줄여 줘", "다음 곡", "소리 좀 줄여 줘", "아니 그거 말고", "잠깐만, 그게 다음 곡 재생해줘", "취소해"))
            same(VoiceAddress.Lane.ACT, VoiceAddress.lane(said, said, YOUTUBE, false, ""), "said to the assistant: " + said);
        // The voice may drop the name from its request: the heard words still count.
        same(VoiceAddress.Lane.ACT, VoiceAddress.lane("퍼레야 한로로 입춘 틀어줘", "한로로 입춘 틀어줘", YOUTUBE, false, ""), "the name was heard");
        // Real requests without the name are checked, never dropped: the hands do them in the same turn.
        for (String said : List.of("한로로 입춘 틀어줘", "한 번 다시 조작해봐", "플레이어", "유튜브 들어가서 한로로 노래 저 한로로 노래 틀어줘"))
            same(VoiceAddress.Lane.CHECK, VoiceAddress.lane(said, said, YOUTUBE, false, ""), "checked over music: " + said);
        // The turn right after the voice asked something answers it.
        same(VoiceAddress.Lane.ACT, VoiceAddress.lane("플레이어", "플레이어", YOUTUBE, true, ""), "an answer to its question");
        // A name the user gave: said first, it counts as the name.
        same(VoiceAddress.Lane.ACT, VoiceAddress.lane("자비스 다음 노래 틀어줘", "다음 노래 틀어줘", YOUTUBE, false, "자비스"), "the user's own name for it");
        same(VoiceAddress.Lane.CHECK, VoiceAddress.lane(LYRIC_1, LYRIC_1, YOUTUBE, false, "자비스"), "a lyric with another name");
        // Two lanes, never a drop.
        same(2, VoiceAddress.Lane.values().length, "only ACT and CHECK: the app itself never drops a turn");
    }

    static void handOffText() {
        same("[맡긴 일] 한로로 입춘 틀어줘", VoiceAddress.handOff("한로로 입춘 틀어줘", "한로로 입춘 틀어줘", VoiceAddress.Lane.ACT, YOUTUBE, false), "ACT is as before");
        String checking = VoiceAddress.handOff("한로로 입춘 틀어줘", "한로로 입춘 틀어줘", VoiceAddress.Lane.CHECK, YOUTUBE, false);
        check(checking.startsWith("[맡긴 일 · YouTube에서 노래나 영상 소리가 나는 중] 한로로 입춘 틀어줘"), "CHECK names what plays: " + checking);
        check(!checking.contains("들린 말"), "the same words are not said twice: " + checking);
        String told = VoiceAddress.handOff("퍼레 한로로 입춘", "한로로 입춘 틀어줘", VoiceAddress.Lane.CHECK, YOUTUBE, true);
        check(told.contains("지시로 받았다고") && told.contains("(들린 말: 퍼레 한로로 입춘)"), "strict and the heard words: " + told);
        check(VoiceAddress.handOff("", "다음 곡", VoiceAddress.Lane.CHECK, VoiceAddress.Scene.QUIET, false).startsWith("[맡긴 일 · 노래나 영상 소리가 나는 중] 다음 곡"), "no app name known");
    }

    static void passing() {
        check(VoiceAddress.passedOver("[주변 소리]"), "the mark");
        check(VoiceAddress.passedOver(" [주변 소리] \n"), "the mark with spaces");
        check(!VoiceAddress.passedOver("한로로 입춘을 틀었어요"), "a real answer");
        check(!VoiceAddress.passedOver(""), "nothing");
        check(VoiceAddress.passedOver(VoiceAddress.PASSED), "what the voice is told starts with the mark, so a stray echo is caught too");
        same("노래 소리로 들려서 넘겼어요 · 저한테 하신 말이면 ‘퍼레야’ 하고 다시 말해 주세요", VoiceAddress.passedStatus(""), "how to get through");
        check(VoiceAddress.passedStatus("자비스").contains("‘자비스야’"), "with the user's name for it");
    }

    static void complaints() {
        check(VoiceAddress.complaint("무슨 소리야 지금 노래 나오고 있는 건데"), "01:52:48");
        check(VoiceAddress.complaint("나한테 한 말 아니야"), "not said to you");
        check(VoiceAddress.complaint("그거 노래 가사잖아"), "lyrics");
        check(!VoiceAddress.complaint("노래 틀어줘"), "a request");
        check(!VoiceAddress.complaint("다음 노래"), "a media command");
        check(!VoiceAddress.complaint("노래 소리 좀 줄여 줘"), "turning it down");
        check(!VoiceAddress.complaint("유튜브 들어가서 한로로 노래 틀어줘"), "01:39:16");
    }

    static void questions() {
        check(VoiceAddress.asks("어떤 곡을 틀까요?"), "a question mark");
        check(VoiceAddress.asks("유튜브에서 틀어 드릴까요"), "a question ending");
        check(VoiceAddress.asks("저한테 하신 말씀이에요? "), "trailing space");
        check(!VoiceAddress.asks("한로로 입춘을 틀었어요."), "a statement");
        check(!VoiceAddress.asks(""), "nothing");
    }

    static void heardTurns() {
        // A lyric the voice does not act on: shown, never an input; told as let pass when the next turn starts.
        LiveHeard h = new LiveHeard();
        LiveHeard.Told t = h.partial("약을 빼니까");
        same(null, t.commit(), "a partial alone is no input"); same("약을 빼니까", t.shown(), "shown");
        t = h.said(LYRIC_2);
        same(null, t.commit(), "a final lyric alone is no input"); same(LYRIC_2, t.shown(), "shown");
        t = h.partial("다음");
        same(null, t.ignored(), "kept while the voice may still act on it"); same(null, t.commit(), "and not in");
        same(LYRIC_2, h.done(null).ignored(), "let pass once the voice's turn ended without it");
        h = new LiveHeard();
        h.said(LYRIC_1); h.partial("약을"); h.said("약을 빼니까");
        same(LYRIC_1, h.partial("9월").ignored(), "or once two turns came after it with no act of the voice's");
        // A request the voice hands off: its words go with the hand-off.
        h = new LiveHeard();
        h.partial("한로로 입춘"); h.said("한로로 입춘 틀어줘");
        LiveHeard.Taken taken = h.handedOff();
        same("한로로 입춘 틀어줘", taken.words(), "the hand-off takes the words"); check(!taken.interim(), "final words");
        same(LiveHeard.Told.NOTHING, h.answered("네, 틀어 볼게요"), "the voice's preface takes in nothing more");
        // Words the voice answers itself: they go in as it answers.
        h = new LiveHeard();
        h.said("지금 몇 시야");
        t = h.answered("지금은");
        same("지금 몇 시야", t.commit(), "answered words go in"); check(!t.interim(), "as final words");
        same(LiveHeard.Told.NOTHING, h.answered(" 두 시예요"), "once");
        // An answer that came only with the turn's end (no pieces) still takes the words in.
        h = new LiveHeard();
        h.said("고마워");
        same("고마워", h.done("천만에요").commit(), "an answer seen only at its end");
        // Acted on before the words were final: the rest of them goes in as it comes.
        h = new LiveHeard();
        h.partial("다음 곡");
        taken = h.handedOff();
        same("다음 곡", taken.words(), "the pieces so far"); check(taken.interim(), "still coming");
        same("다음 곡 틀어줘", h.said("다음 곡 틀어줘").commit(), "the final words go straight in");
        // ... unless that hand-off is checked: then they are its words, and do not go in.
        h = new LiveHeard();
        h.partial("한로로");
        h.handedOff(); h.hold();
        t = h.said("한로로 입춘 틀어줘");
        same(null, t.commit(), "a checked hand-off's words do not go in"); same("한로로 입춘 틀어줘", t.held(), "they go to it");
        // The next turn starts over.
        t = h.partial("또");
        same(null, t.ignored(), "nothing pending was let pass"); same("또", t.shown(), "a new turn");
        // The next line of a song began before the voice acted: the request, not the line, is what it acted on (the
        // car's microphone is open between the user's words and the answer).
        h = new LiveHeard();
        h.said("한로로 입춘 틀어줘"); h.partial("약을");
        taken = h.handedOff("한로로 입춘 틀어줘");
        same("한로로 입춘 틀어줘", taken.words(), "the hand-off takes the ended request, not the line now coming"); check(!taken.interim(), "final");
        same(null, h.said("약을 빼니까").commit(), "the line's words do not go in with it");
        h = new LiveHeard();
        h.said("지금 몇 시야"); h.partial("약을 빼니까");
        t = h.answered("지금은 두 시예요");
        same("지금 몇 시야", t.commit(), "the answer takes in the question, not the line"); same(null, t.ignored(), "nothing let pass");
        same(LiveHeard.Told.NOTHING, h.answered(" 그리고"), "one turn per answer: the line is not taken in after it");
        same(null, h.said("약을 빼니까 9월입니다").commit(), "nor at its end");
        // ... unless the voice's request reads as the words still coming (the user went on talking).
        h = new LiveHeard();
        h.said("음"); h.partial("다음 곡 틀어");
        taken = h.handedOff("다음 곡 틀어줘");
        same("다음 곡 틀어", taken.words(), "the request matches the words coming"); check(taken.interim(), "still coming");
        // A line that began while the voice was answering is not that answer's words; the voice's next turn may answer it.
        h = new LiveHeard();
        h.said("지금 몇 시야"); h.answered("지금은");
        h.partial("you약 할 때"); 
        same(LiveHeard.Told.NOTHING, h.answered(" 두 시예요"), "sung over the answer: not taken in by it");
        h.said(LYRIC_1);
        same(LiveHeard.Told.NOTHING, h.answered(" 오후요"), "nor once it ended");
        h.done(null);
        same(LYRIC_1, h.answered("그건 노래 같아요").commit(), "the voice's next turn answers it");
        // Said over the voice's answer, then the next line began: kept through that answer's end for the voice's next turn.
        h = new LiveHeard();
        h.said("한로로 입춘 틀어줘"); h.handedOff(); h.appSpeaks(); h.answered("유튜브에서 틀었어요");
        h.said("다음 곡도 틀어줘"); h.partial("약을");
        same(null, h.done(null).ignored(), "words said over the voice's turn are not let pass at its end");
        same("다음 곡도 틀어줘", h.handedOff("다음 곡도 틀어줘").words(), "its next act takes them");
        h = new LiveHeard();
        h.said("지금 몇 시야"); h.answered("지금은");
        h.partial("잠깐만"); h.interrupted();
        same("잠깐만", h.answered(" 두").commit(), "said over the answer to stop it: its next words answer them");
        // The turn after the voice asked answers it, once.
        h = new LiveHeard();
        h.said("노래 틀어줘"); h.handedOff();
        h.answered("어떤 곡을 틀까요?"); h.done(null);
        h.partial("플");
        check(h.said("플레이어").shown() != null && h.handedOff().afterQuestion(), "the answer to its question");
        h.done(null);
        h.said("다음 거"); check(!h.handedOff().afterQuestion(), "only the one turn after it");
    }

    static void appTurnsAndHush() {
        // A lyric heard while the voice says a hand-off's result (a held phone report) stays unanswered: it does not go in.
        LiveHeard h = new LiveHeard();
        h.said("한로로 입춘 틀어줘"); h.handedOff();
        h.answered("틀어 볼게요"); h.done(null);
        h.partial("you약 할 때부터"); h.said(LYRIC_1);
        h.appSpeaks();
        same(LiveHeard.Told.NOTHING, h.answered("유튜브에서 입춘을 틀었어요"), "the result's speech answers no lyric");
        same(LiveHeard.Told.NOTHING, h.done("유튜브에서 입춘을 틀었어요"), "nor its end");
        same(null, h.partial("다음").ignored(), "kept one turn");
        same(LYRIC_1, h.done(null).ignored(), "the lyric was let pass");
        // The result came while the voice still said its preface: the preface's end does not end the result's turn.
        h = new LiveHeard();
        h.said("다음 곡 틀어줘"); h.handedOff();
        h.answered("넘길게요");
        h.appSpeaks();
        h.done(null);
        h.said(LYRIC_1);
        same(LiveHeard.Told.NOTHING, h.answered("다음 곡으로 넘겼어요"), "the result said after the preface answers no lyric");
        h.done(null);
        same(LYRIC_1, h.answered("그건 노래 가사 같아요").commit(), "a later answer of the voice's own answers what it heard");
        // Passed over while the voice was still saying its preface: its answer to that is not played, through both turn ends.
        h = new LiveHeard();
        h.said(LYRIC_2); h.handedOff(); h.hold();
        h.answered("잠시만요");
        h.passed();
        check(h.hushed(), "hushed after a pass");
        same(LiveHeard.Told.NOTHING, h.answered("알겠어요"), "nothing taken in while hushed");
        h.done(null);
        check(h.hushed(), "the preface's end is not the end of the hush");
        h.answered("네"); h.done(null);
        check(!h.hushed(), "the answer to the pass ended it");
        // A pass after the preface ended: the next turn's end ends it; so do the app's own words and a new hand-off.
        h = new LiveHeard();
        h.said(LYRIC_2); h.handedOff(); h.hold(); h.done(null);
        h.passed(); check(h.hushed(), "hushed");
        h.said(LYRIC_1); check(h.hushed(), "the next lyric line does not end it");
        h.done(null); check(!h.hushed(), "one turn of the voice");
        h.passed(); h.appSpeaks(); check(!h.hushed(), "the app's own words end it");
        h.passed(); h.said("퍼레야 다음 곡"); h.handedOff(); check(!h.hushed(), "a new hand-off ends it");
        // Told to stay silent, the voice may never answer the pass: its next answer of its own is not lost.
        h = new LiveHeard();
        h.said(LYRIC_2); h.handedOff(); h.hold(); h.done(null);
        h.passed();
        h.said("퍼레야 지금 몇 시야");
        check(!h.hushed(), "words said to the assistant end it");
        same("퍼레야 지금 몇 시야", h.answered("두 시예요").commit(), "and its answer takes them in");
        h = new LiveHeard();
        h.said(LYRIC_2); h.handedOff(); h.hold(); h.done(null);
        h.passed();
        h.partial("지금"); h.said("지금 몇 시야");
        check(h.hushed(), "a turn without the name keeps it while the voice may still answer the pass");
        same("지금 몇 시야", h.answered("두 시예요").commit(), "a turn of the voice after a whole new turn of the user's is an answer to it");
        check(!h.hushed(), "so it is played");
    }

    static void delegations() {
        LiveDelegations d = new LiveDelegations();
        LiveDelegations.Open first = d.add("d1", "한로로 입춘 틀어줘", "한로로 입춘 틀어줘", false, "");
        d.called("c1");
        same(first, d.of("c1"), "a hands' call while d1 is open is d1's");
        same("한로로 입춘 틀어줘", d.of("c1").words(), "its words");
        same(null, d.settle(first), "an ordinary hand-off has nothing to settle");
        same(first, d.answering("유튜브에서 입춘을 틀었어요"), "the hands' answer is d1's");
        check(d.release(first), "released once the app says what to say");
        same(null, d.of("c1"), "its calls are done with it");
        d.called("c2");
        same(null, d.of("c2"), "a call made for no hand-off");
        // A checked hand-off keeps its words until the hands act on it, once.
        LiveDelegations.Open checked = d.add("d2", "한로로", "한로로 입춘 틀어줘", true, "YouTube");
        d.heard("한로로 입춘 틀어줘");
        same("한로로 입춘 틀어줘", checked.heard(), "the rest of its turn");
        same("한로로 입춘 틀어줘", d.settle(checked), "settled: its words go in");
        same(null, d.settle(checked), "once");
        check(!checked.checking(), "an ordinary one now");
        // Words: what was heard, or the voice's request when it says more, or both.
        same("유튜브 들어가서 한로로 노래 틀어줘", new LiveDelegations().add("x", "한로로 노래 틀어줘", "유튜브 들어가서 한로로 노래 틀어줘", false, "").words(), "the request says more");
        same("한로로 입춘 틀어줘", new LiveDelegations().add("x", "한로로 입춘 틀어줘", "입춘 틀어줘", false, "").words(), "the heard words say more");
        same("다음 곡\n소리 줄여 줘", new LiveDelegations().add("x", "다음 곡", "소리 줄여 줘", false, "").words(), "both");
        same("다음 곡", new LiveDelegations().add("x", "", "다음 곡", false, "").words(), "only the request");
        same(1, d.clear().size(), "clear gives what was open");
        check(d.isEmpty(), "and nothing is left");
        // A request said over music while a job is open (to be checked): the hands' calls and answer that read as it are its.
        d = new LiveDelegations();
        LiveDelegations.Open job = d.add("d1", "퍼레야 유튜브에서 한로로 노래 틀어줘", "유튜브에서 한로로 노래 틀어줘", false, "");
        d.appTurn();
        same(job, d.called("c0", ""), "after the app's own nudge a call is the job's");
        LiveDelegations.Open kakao = d.add("d2", "엄마한테 곧 도착한다고 카톡 보내 줘", "엄마한테 곧 도착한다고 카톡 보내 줘", true, "YouTube");
        same(kakao, d.called("c1", "엄마에게 곧 도착한다고 카카오톡 보내기 카카오톡"), "a call that reads as the newer request is its");
        same(job, d.called("c2", "tap e4"), "a step with no words of its own stays the job's");
        same(kakao, d.answering("엄마에게 곧 도착이라고 보냈어요"), "so is an answer that reads as it");
        same(List.of(job), d.older(kakao), "acted on after all, it closes the job before it");
        check(!d.isOpen(job) && d.isOpen(kakao), "the newer one stays");
        same(null, d.of("c0"), "the job's calls go with it");
        // A lyric checked while a job's steps go on: the job keeps its steps and its result.
        d = new LiveDelegations();
        job = d.add("d1", "퍼레야 한로로 입춘 틀어줘", "한로로 입춘 틀어줘", false, "");
        LiveDelegations.Open lyric = d.add("d2", LYRIC_2, LYRIC_2, true, "YouTube");
        same(job, d.called("c1", "한로로 입춘"), "the job's search is the job's");
        same(job, d.answering("유튜브에서 한로로 ‘입춘’을 틀었어요"), "and so is its result");
        same(lyric, d.answering(VoiceAddress.MARK), "the mark is the lyric's");
        same(lyric, d.answering("저한테 하신 말씀이에요?"), "and so is a short question right after it");
        same(lyric, d.answering(""), "and silence");
        d.appTurn();
        same(job, d.called("c3", ""), "the app's own nudge is for the job, never the lyric");
        same(job, d.answering("저한테 하신 말씀이에요?"), "after the app's own words the lyric is not the last message");
        d = new LiveDelegations();
        d.add("d1", LYRIC_2, LYRIC_2, true, "YouTube");
        d.appTurn();
        same(null, d.called("c1", ""), "the app's own words with no job: a call for none");
        // What reads the user's own words takes what was heard, never the voice's wording of it.
        LiveDelegations.Open spam = new LiveDelegations().add("x", "스팸 문자 정리해 줘", "스팸 문자 삭제해 줘", false, "");
        check(AutomationGate.requestsDeletion(spam.words()) && !AutomationGate.requestsDeletion(spam.heard()),
            "the voice's '삭제해' is not a deletion the user asked for: the gate reads heard()");
        LiveDelegations.Open yes = new LiveDelegations().add("x", "응", "응, 7시 알람 맞춰 줘", false, "");
        check(DeviceActions.affirmative(yes.heard()) && !DeviceActions.affirmative(yes.words()), "a spoken yes is heard(), the bare word");
    }

    static void rules() {
        GeminiProtocol.Options options = new GeminiProtocol.Options();
        check(GeminiProtocol.instructions(GeminiProtocol.ASSISTANT, options).contains(VoiceAddress.RULE), "every voice is told sound around the user is not the user");
        check(RealtimeVoice.HANDS.contains(VoiceAddress.MARK), "the hands know the mark");
        JSONObject tuned = RealtimeVoice.session(RealtimeVoice.Kind.GPT, "i", "marin", null, true).optJSONObject("session").optJSONObject("audio").optJSONObject("input");
        same("far_field", tuned.optJSONObject("noise_reduction").optString("type"), "GPT Realtime reduces noise around the phone's microphone");
        same("low", tuned.optJSONObject("turn_detection").optString("eagerness"), "and keeps its patient turns");
        JSONObject plain = RealtimeVoice.session(RealtimeVoice.Kind.GPT, "i", "marin", null, false).optJSONObject("session").optJSONObject("audio").optJSONObject("input");
        check(!plain.has("noise_reduction"), "the plain session a server falls back to has none");
        check(!RealtimeVoice.liveSession("i", "hanul").has("audio") || !RealtimeVoice.liveSession("i", "hanul").optJSONObject("audio").has("input"), "GPT-Live gets no input field it might refuse");
    }
}
