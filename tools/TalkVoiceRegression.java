package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The voice talk and 음성조작 as one (준, 2026-12-07: "음성대화 모드에서 폰유즈를 할때 대화모델과 디시전 모델늘 각각 선택할 수
 * 있게하고 Gpt live모델은 gpt디시전 모델과 연동되게", "제미나이 목소리 gpt디시전 모델을 선택했을 때는 같은회사가 아니니깐 우리가
 * 억지로 연동시켜야겠지?", "음성대화에서 바로바로 설정가능한것 음성모델, 그 음성의 목소리, 디시전 모델", "내가 음성지시를 내려도
 * 모댈 변경을 해줘야하고"): what 폰 조작 디시전 comes to with each voice and key (DecisionChoice), and the words said in a talk that
 * change its model, thinking level, voice or decision (TalkSpoken) — and the words that do not. Run by tools/build.py.
 */
public final class TalkVoiceRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    private static void same(Object want, Object got, String message) { check(java.util.Objects.equals(want, got), message + ": want " + want + ", got " + got); }

    public static void main(String[] args) {
        choice();
        decisions();
        voices();
        models();
        others();
        System.out.println("TalkVoiceRegression: " + checks + " checks passed");
    }

    // ── 폰 조작 디시전 ──────────────────────────────────────────────────────────────

    static void choice() {
        // AUTO goes with the voice: GPT's voice with GPT 디시전 on the OpenAI API key, Gemini's with Gemini 디시전.
        same(DecisionChoice.GPT, DecisionChoice.resolve("", DecisionChoice.VOICE_GPT, true, true, false).id(), "GPT voice, both keys: GPT 디시전");
        same(DecisionChoice.GEMINI, DecisionChoice.resolve("", DecisionChoice.VOICE_GEMINI, true, true, false).id(), "Gemini voice, both keys: Gemini 디시전");
        same(DecisionChoice.GEMINI, DecisionChoice.resolve("", DecisionChoice.VOICE_GPT, true, false, false).id(), "GPT voice without the OpenAI key: Gemini 디시전, bridged");
        check(DecisionChoice.resolve("", DecisionChoice.VOICE_GPT, true, false, false).why().contains("OpenAI API 키가 없어"), "and why");
        same(DecisionChoice.GPT, DecisionChoice.resolve("", DecisionChoice.VOICE_GEMINI, false, true, true).id(), "no Gemini key, 음성조작 on GPT 디시전: GPT 디시전");
        // The paid key is never taken by itself: a Gemini voice with no Gemini key and 음성조작 not on GPT 디시전 is off.
        same(DecisionChoice.OFF, DecisionChoice.resolve("", DecisionChoice.VOICE_GEMINI, false, true, false).id(), "AUTO never takes the OpenAI key by itself");
        same(DecisionChoice.OFF, DecisionChoice.resolve("", DecisionChoice.VOICE_GROK, false, false, false).id(), "no key: the talk model drives");
        // Any voice with any decision model: 준's own choice, across companies.
        same(DecisionChoice.GPT, DecisionChoice.resolve(DecisionChoice.GPT, DecisionChoice.VOICE_GEMINI, true, true, false).id(), "Gemini voice with GPT 디시전 as chosen");
        same(DecisionChoice.GEMINI, DecisionChoice.resolve(DecisionChoice.GEMINI, DecisionChoice.VOICE_GPT, true, true, false).id(), "GPT voice with Gemini 디시전 as chosen");
        same(DecisionChoice.GEMINI, DecisionChoice.resolve(DecisionChoice.GPT, DecisionChoice.VOICE_GPT, true, false, false).id(), "GPT 디시전 without its key: Gemini's, said");
        same(DecisionChoice.OFF, DecisionChoice.resolve(DecisionChoice.GEMINI, DecisionChoice.VOICE_GEMINI, false, true, false).id(), "Gemini 디시전 without its key never goes to the paid one");
        same(DecisionChoice.OFF, DecisionChoice.resolve(DecisionChoice.OFF, DecisionChoice.VOICE_GPT, true, true, true).id(), "off is off");
        // The old switch ('Gemini 디시전으로 빠르게 조작') read once.
        same(DecisionChoice.GEMINI, DecisionChoice.saved("", true), "the old switch on: Gemini 디시전");
        same(DecisionChoice.AUTO, DecisionChoice.saved("", false), "the old switch off: AUTO");
        same(DecisionChoice.OFF, DecisionChoice.saved("off", true), "a saved choice wins over the old switch");
        same(DecisionChoice.AUTO, DecisionChoice.id("nonsense"), "unknown: AUTO");
    }

    // ── words said in a talk ───────────────────────────────────────────────────────

    private static final String GPT_OFFER = "gpt-live-realtime-voice", GROK_OFFER = "grok-realtime-voice";
    private static List<SpokenModels.Offer> offers() {
        List<SpokenModels.Offer> out = new ArrayList<>();
        for (String[] m : GeminiProtocol.BUILT_IN_LIVE) {
            List<String[]> e = new ArrayList<>();
            for (String level : GeminiProtocol.thinkingLevels(m[0])) e.add(new String[]{level.toLowerCase(Locale.ROOT), level});
            out.add(new SpokenModels.Offer(WorkBook.GEMINI, m[0], m[1], e));
        }
        out.add(new SpokenModels.Offer(WorkBook.CHATGPT, GPT_OFFER, "GPT 음성", List.of()));
        out.add(new SpokenModels.Offer(WorkBook.GROK, GROK_OFFER, "Grok 실시간 음성", List.of()));
        return out;
    }
    private static final List<TalkSpoken.Voice> GEMINI_VOICES = List.of(new TalkSpoken.Voice("", "기본 (모델 선택)"), new TalkSpoken.Voice("Aoede", "Aoede · 산뜻한 여성"),
        new TalkSpoken.Voice("Kore", "Kore · 단단한 여성"), new TalkSpoken.Voice("Sulafat", "Sulafat · 따뜻한 여성"), new TalkSpoken.Voice("Puck", "Puck · 경쾌한 남성"),
        new TalkSpoken.Voice("Charon", "Charon · 또렷한 남성"), new TalkSpoken.Voice("Fenrir", "Fenrir · 들뜬 남성"));
    private static final List<TalkSpoken.Voice> GPT_VOICES = List.of(new TalkSpoken.Voice("hanul", "한울 · 한국어 · 최신"), new TalkSpoken.Voice("haetsal", "햇살 · 한국어 · 최신"),
        new TalkSpoken.Voice("marin", "marin · 실시간"), new TalkSpoken.Voice("cedar", "cedar · 실시간"));
    private static SpokenModels.Offer live4() { return offers().get(0); }
    private static TalkSpoken.Ask said(String words) { return TalkSpoken.read(words, offers(), live4(), GEMINI_VOICES, "Aoede"); }

    static void decisions() {
        for (String[] c : new String[][]{
            {"디시전 꺼 줘", DecisionChoice.OFF}, {"폰 조작 디시전 끄자", DecisionChoice.OFF}, {"디시전 없이 해", DecisionChoice.OFF},
            {"GPT 디시전으로 바꿔 줘", DecisionChoice.GPT}, {"지피티 디시전으로 바꿔", DecisionChoice.GPT}, {"디시전은 지피티로 해 줘", DecisionChoice.GPT},
            {"제미나이 디시전으로 바꿔 줘", DecisionChoice.GEMINI}, {"디시전 제미나이로", DecisionChoice.GEMINI}, {"재민이 디시전으로 해", DecisionChoice.GEMINI},
            {"디시전 자동으로 해 줘", DecisionChoice.AUTO}, {"디시전 다시 켜 줘", DecisionChoice.AUTO},
            {"음성은 제미나이로 두고 디시전은 GPT로 바꿔", DecisionChoice.GPT}}) {
            TalkSpoken.Ask a = said(c[0]);
            same(TalkSpoken.Slot.DECISION, a.slot(), c[0]);
            check(a.changed(), c[0] + " changes: " + a.say());
            same(c[1], a.decision(), c[0]);
        }
        check(said("디시전 꺼 줘").say().equals("폰 조작 디시전을 껐어요"), "said: " + said("디시전 꺼 줘").say());
        check(said("GPT 디시전으로 바꿔 줘").say().equals("폰 조작 디시전을 GPT 디시전으로 바꿨어요"), said("GPT 디시전으로 바꿔 줘").say());
        // Asked about, not changed: the talk answers.
        for (String q : new String[]{"디시전이 뭐야?", "디시전 어떻게 바꿔?", "디시전 바꿀 수 있어?", "디시전 좋네"}) same(TalkSpoken.Slot.NONE, said(q).slot(), q);
        // A change with nothing named: asked which.
        TalkSpoken.Ask which = said("디시전 바꿔 줘");
        check(which.slot() == TalkSpoken.Slot.DECISION && !which.changed() && which.say().contains("골라"), "which one: " + which);
    }

    static void voices() {
        for (String[] c : new String[][]{{"목소리 Kore로 바꿔 줘", "Kore"}, {"목소리 코레로 바꿔", "Kore"}, {"Puck 목소리로 바꿔 줘", "Puck"}, {"목소리를 퍽으로 바꿔 줘", "Puck"},
            {"목소리 카론으로 변경해 줘", "Charon"}, {"목소리 술라팟으로 해 줘", "Sulafat"}, {"기본 목소리로 바꿔 줘", ""}}) {
            TalkSpoken.Ask a = said(c[0]);
            same(TalkSpoken.Slot.VOICE, a.slot(), c[0]);
            check(a.changed() && a.voice() != null, c[0] + " changes: " + a);
            same(c[1], a.voice().id(), c[0]);
        }
        // A man's voice, a woman's, another one: the next of that kind after the one in use.
        same("Puck", said("남자 목소리로 바꿔 줘").voice().id(), "a man's voice");
        same("Kore", said("여자 목소리로 바꿔 줘").voice().id(), "a woman's voice: the next after Aoede");
        same("Kore", said("다른 목소리로 바꿔 줘").voice().id(), "another voice: the next");
        // GPT's voices: their Korean names.
        TalkSpoken.Ask hanul = TalkSpoken.read("목소리 한울로 바꿔 줘", offers(), offers().get(5), GPT_VOICES, "marin");
        check(hanul.changed() && "hanul".equals(hanul.voice().id()), "한울: " + hanul);
        TalkSpoken.Ask haetsal = TalkSpoken.read("햇살 목소리로 바꿔", offers(), offers().get(5), GPT_VOICES, "marin");
        check(haetsal.changed() && "haetsal".equals(haetsal.voice().id()), "햇살: " + haetsal);
        // None like it: not changed, with examples.
        TalkSpoken.Ask none = said("목소리 아이유로 바꿔 줘");
        check(none.slot() == TalkSpoken.Slot.VOICE && !none.changed() && none.say().startsWith("그 목소리는 지금 음성에 없어요"), "unknown voice: " + none);
        // Not a change: about the voice.
        for (String q : new String[]{"목소리 좋다", "목소리 어떻게 바꿔?", "네 목소리 예쁘네", "목소리 바꿀 수 있어?"}) same(TalkSpoken.Slot.NONE, said(q).slot(), q);
    }

    static void models() {
        TalkSpoken.Ask gpt = said("GPT 음성으로 바꿔 줘");
        check(gpt.slot() == TalkSpoken.Slot.MODEL && gpt.changed() && GPT_OFFER.equals(gpt.offer().id()), "GPT 음성: " + gpt);
        check(said("지피티로 바꿔 줘").changed() && GPT_OFFER.equals(said("지피티로 바꿔 줘").offer().id()), "지피티로");
        check(said("그록 음성으로 바꿔").changed() && GROK_OFFER.equals(said("그록 음성으로 바꿔").offer().id()), "그록 음성");
        TalkSpoken.Ask four = said("제미나이 4 라이브로 바꿔 줘");
        check(four.changed() && GeminiProtocol.LIVE_4.equals(four.offer().id()), "제미나이 4 라이브: " + four);
        TalkSpoken.Ask old = TalkSpoken.read("제미나이 3.8 라이브로 바꿔 줘", offers(), offers().get(5), GPT_VOICES, "marin");
        check(old.changed() && GeminiProtocol.LIVE.equals(old.offer().id()), "3.8 Live, not Extended Thinking: " + old);
        TalkSpoken.Ask liveAlone = TalkSpoken.read("라이브로 바꿔 줘", offers(), offers().get(5), GPT_VOICES, "marin");
        check(liveAlone.changed() && GeminiProtocol.LIVE_4.equals(liveAlone.offer().id()), "라이브 alone is Gemini's newest: " + liveAlone);
        TalkSpoken.Ask withLevel = said("제미나이 4 라이브 높음으로 바꿔 줘");
        check(withLevel.changed() && "high".equals(withLevel.effort()), "with a level: " + withLevel);
        TalkSpoken.Ask depth = said("생각 깊이 높게 해 줘");
        check(depth.slot() == TalkSpoken.Slot.DEPTH && "high".equals(depth.effort()), "the level alone: " + depth);
        check(said("생각 깊이 최소로 바꿔 줘").slot() == TalkSpoken.Slot.DEPTH && "minimal".equals(said("생각 깊이 최소로 바꿔 줘").effort()), "최소");
        TalkSpoken.Ask noLevel = TalkSpoken.read("생각 깊이 높게 해 줘", offers(), offers().get(5), GPT_VOICES, "marin");
        check(!noLevel.changed(), "GPT 음성 has no level: " + noLevel);
        // A model no offer has, said as the voice's: not changed, said why. Without a word of the voice: the talk's to answer.
        TalkSpoken.Ask claudeVoice = said("음성 모델 클로드로 바꿔 줘");
        check(claudeVoice.slot() == TalkSpoken.Slot.MODEL && !claudeVoice.changed(), "Claude is no voice model: " + claudeVoice);
        same(TalkSpoken.Slot.NONE, said("클로드로 바꿔 줘").slot(), "클로드로 alone is not the talk's");
    }

    static void others() {
        for (String w : new String[]{"드라마 재생해 줘", "클라우드 사용량 보여 줘", "유튜브 뮤직 켜 줘", "음성조작 모드로 바꿔", "엄마한테 전화해 줘", "다음 곡", "날씨 어때?",
            "다크 모드로 바꿔 줘", "화면 밝기 올려 줘", "", "  "})
            same(TalkSpoken.Slot.NONE, said(w).slot(), "‘" + w + "’ is the talk's");
    }
}
