package dev.jun.gyeot.core;

/**
 * 폰 조작 디시전: which Decisions model picks the phone steps (the voice talk's phone_task, 퍼레's and 음성조작's phone jobs, a
 * macro's repair, 퍼레 반응) — one setting in one place (설정 → 음성 대화·조작, and the talk's quick menu). 준 (2026-12-07):
 * "음성대화 모드에서 폰유즈를 할때 대화모델과 디시전 모델늘 각각 선택할 수 있게하고 Gpt live모델은 gpt디시전 모델과 연동되게",
 * "제미나이 목소리 gpt디시전 모델을 선택했을 때는 같은회사가 아니니깐 우리가 억지로 연동시켜야겠지?".
 *
 * AUTO matches the voice: GPT's voice (GPT-Live, GPT Realtime) goes with GPT 디시전 when the OpenAI API key is there — the pairing
 * 준 asked for, on his key — else Gemini 디시전 with a Gemini key (음성조작's own default), else GPT 디시전 when 음성조작 already
 * judges with it, else none (the talk model drives the steps itself). A choice whose key is missing says so: GPT 디시전 without
 * its key goes to Gemini 디시전 when there is a Gemini key; Gemini 디시전 never goes to the paid OpenAI key by itself. Any voice
 * with any decision model works: the app carries the voice's phone_task to the decision model it chose (no company's native link).
 */
public final class DecisionChoice {
    public static final String KEY = "phoneDecision";
    public static final String AUTO = "auto", GEMINI = "gemini", GPT = "gpt", LIQUID = "liquid", OPENROUTER = "openrouter", OFF = "off";
    /** LIQUID: Liquid AI's d1.3-ultra on 준's Liquid key (core/LiquidDecisions); like GPT, only when picked, never AUTO's. */
    /** OPENROUTER: OpenRouter 디시전 on 준's OpenRouter key, its model by its mode (DecisionRegistry); only when picked, never AUTO's. */
    public static final String[] IDS = {AUTO, GEMINI, GPT, LIQUID, OPENROUTER, OFF};
    /** The voice a talk speaks with, for AUTO: "gemini" (Gemini Live), "gpt" (GPT-Live or GPT Realtime), "grok", "" (no voice: 퍼레, 음성조작). */
    public static final String VOICE_GEMINI = "gemini", VOICE_GPT = "gpt", VOICE_GROK = "grok";

    /** What a choice comes to: id GEMINI, GPT or OFF; why a short line when it is not what was chosen (or what AUTO matched). */
    public record Resolved(String id, String why) {
        public boolean on() { return !OFF.equals(id); }
        public boolean gpt() { return GPT.equals(id); }
        public boolean liquid() { return LIQUID.equals(id); }
        public boolean openrouter() { return OPENROUTER.equals(id); }
    }
    private DecisionChoice() {}

    /** A stored value as one of IDS ("" and anything unknown: AUTO). */
    public static String id(String value) {
        for (String id : IDS) if (id.equals(value)) return id;
        return AUTO;
    }
    /** The stored choice, or the old switch (설정 → 폰 조작 'Gemini 디시전으로 빠르게 조작') read once: on is GEMINI, off AUTO. */
    public static String saved(String stored, boolean oldSwitch) {
        if (stored != null && !stored.isBlank()) return id(stored);
        return oldSwitch ? GEMINI : AUTO;
    }

    /**
     * chosen: the stored choice. voice: VOICE_* or "". geminiKey: a Gemini key is saved (voice or work). gptKey: OpenAI API is
     * connected. controlGpt: 음성조작 judges with GPT 디시전.
     */
    public static Resolved resolve(String chosen, String voice, boolean geminiKey, boolean gptKey, boolean controlGpt) {
        return resolve(chosen, voice, geminiKey, gptKey, controlGpt, false);
    }
    /** liquidKey: a Liquid AI key is saved. Liquid 디시전 without it goes to Gemini 디시전 when there is a Gemini key, else off. */
    public static Resolved resolve(String chosen, String voice, boolean geminiKey, boolean gptKey, boolean controlGpt, boolean liquidKey) {
        return resolve(chosen, voice, geminiKey, gptKey, controlGpt, liquidKey, false);
    }
    /** openrouter: the OpenRouter key is saved and OpenRouter 디시전 has a model; without, as Liquid's: Gemini 디시전 with a Gemini key, else off. */
    public static Resolved resolve(String chosen, String voice, boolean geminiKey, boolean gptKey, boolean controlGpt, boolean liquidKey, boolean openrouter) {
        switch (id(chosen)) {
            case OPENROUTER:
                if (openrouter) return new Resolved(OPENROUTER, "");
                return geminiKey ? new Resolved(GEMINI, "OpenRouter 디시전을 못 써서 Gemini 디시전으로 해요") : new Resolved(OFF, "OpenRouter 디시전을 못 써서 디시전 없이 해요");
            case LIQUID:
                if (liquidKey) return new Resolved(LIQUID, "");
                return geminiKey ? new Resolved(GEMINI, "Liquid API 키가 없어 Gemini 디시전으로 해요") : new Resolved(OFF, "Liquid API 키가 없어 디시전 없이 해요");
            case GEMINI:
                return geminiKey ? new Resolved(GEMINI, "") : new Resolved(OFF, "Gemini 키가 없어 디시전 없이 해요");
            case GPT:
                if (gptKey) return new Resolved(GPT, "");
                return geminiKey ? new Resolved(GEMINI, "OpenAI API 키가 없어 Gemini 디시전으로 해요") : new Resolved(OFF, "OpenAI API 키가 없어 디시전 없이 해요");
            case OFF:
                return new Resolved(OFF, "");
            default:
                if (VOICE_GPT.equals(voice) && gptKey) return new Resolved(GPT, "GPT 음성에 맞춤");
                if (geminiKey) return new Resolved(GEMINI, VOICE_GPT.equals(voice) ? "OpenAI API 키가 없어 Gemini 디시전" : VOICE_GEMINI.equals(voice) ? "Gemini 음성에 맞춤" : "");
                if (controlGpt && gptKey) return new Resolved(GPT, "음성조작과 같게");
                return new Resolved(OFF, "디시전 키가 없어 대화 AI가 직접 해요");
        }
    }

    /** The menu's names. */
    public static String label(String id) {
        return switch (id(id)) {
            case GEMINI -> "Gemini 디시전";
            case GPT -> OpenAiDecisions.LABEL;
            case LIQUID -> LiquidDecisions.LABEL;
            case OPENROUTER -> OpenRouterDecisions.LABEL;
            case OFF -> "끔";
            default -> "자동";
        };
    }
    /** One line under each choice. */
    public static String about(String id) {
        return switch (id(id)) {
            case GEMINI -> "Gemini 키로 · 무료 키는 하루 1만 번";
            case GPT -> "OpenAI API 키로 · 100만 토큰 입력 $0.10";
            case LIQUID -> "Liquid API 키로 · d1.3-ultra · 100만 토큰 입력 $0.042";
            case OPENROUTER -> "OpenRouter 키로 · 모델은 설정 → 디시전에서";
            case OFF -> "대화 AI가 화면을 읽고 직접 눌러요 · 느려요";
            default -> "음성에 맞춰요 · GPT 음성은 GPT 디시전, 그 밖은 Gemini 디시전";
        };
    }
    /** What a row shows: the choice, and for AUTO what it came to ("자동 · Gemini 디시전"). */
    public static String shown(String chosen, Resolved now) {
        String c = id(chosen);
        if (!AUTO.equals(c)) return now != null && !now.id().equals(c) ? label(c) + " → " + label(now.id()) : label(c);
        return "자동 · " + (now == null ? "" : OFF.equals(now.id()) ? "꺼짐" : label(now.id()));
    }
}
