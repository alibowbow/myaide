package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The judges with no LLM (Decisions APIs: Gemini's, OpenAI's, Liquid AI's), together in one place of 음성조작's model menu (준: "음성조작 버블에서 디시전 모델
 * 바꿀때 불편해 / 디시전끼리 모아줘", "제미나이 디시전 지피티 디시전"): before, Gemini 디시전 headed Gemini's list and GPT 디시전
 * OpenAI API's, so going from one to the other went through 다른 AI. Each is chosen as a model of its AI (ScopedModels keeps an
 * engine and its model), so a new one (준: "마이크로소프트 디시전도 추가할꺼야") is one more line here with its AI and key.
 * Plain Java (tools/VoiceModelsRegression).
 */
public final class DecisionModels {
    private DecisionModels() {}

    /**
     * One judge: its key (what 음성조작 keeps: VoiceControlService.JUDGE, the same words as DecisionChoice's), the AI whose key it
     * goes with, its model id, its name, and what it needs when it cannot be used.
     */
    public record Judge(String key, String engine, String id, String name, String need) {}
    /** No judge: the mode's AI judges every utterance itself. */
    public static final String NONE = "none";

    /**
     * Liquid 디시전's place where an AI would be: Liquid AI is no AI of the app's (it only judges), so its judge is kept apart from
     * the mode's AI (VoiceControlService.JUDGE) and this is no engine any list knows.
     */
    public static final String LIQUID = "liquid";
    /**
     * OpenRouter 디시전's place: OpenRouter is no AI of the app's either (here it only judges), and its model is whichever its
     * mode picks from OpenRouter's catalog (DecisionRegistry, OpenRouterModels), so it is one judge, not one a model.
     */
    public static final String OPENROUTER = DecisionRegistry.OPENROUTER;
    /** Every judge, in the menu's order. */
    public static final List<Judge> ALL = List.of(
        new Judge(DecisionChoice.AUTO, "adaptive", "adaptive-decision", "작업별 자동", "연결된 디시전 모델이 필요해요"),
        new Judge(DecisionChoice.GEMINI, WorkBook.GEMINI, DecisionPhone.MODEL, "Gemini 디시전", "Gemini API 키가 필요해요"),
        new Judge(DecisionChoice.GPT, WorkBook.OPENAI, OpenAiDecisions.MODEL_ID, OpenAiDecisions.LABEL, "OpenAI API 키가 필요해요"),
        new Judge(DecisionChoice.LIQUID, LIQUID, LiquidDecisions.MODEL_ID, LiquidDecisions.LABEL, "Liquid API 키가 필요해요 · 설정 → AI 연결 → Liquid AI"),
        new Judge(DecisionChoice.OPENROUTER, OPENROUTER, OpenRouterDecisions.MODEL_ID, OpenRouterDecisions.LABEL, "OpenRouter API 키와 디시전 모델 목록이 필요해요 · 설정 → AI 연결 → OpenRouter"));

    /** The judge of a key ("gemini", "gpt", "liquid"), or null (NONE, or a word it does not know). */
    public static Judge byKey(String key) {
        for (Judge j : ALL) if (j.key().equals(key)) return j;
        return null;
    }
    /** A stored key as one of the judges' or NONE. */
    public static String key(String stored) { return byKey(stored) == null ? NONE : stored; }
    /** The judge in effect: the one chosen while its key is there, else NONE (the mode's AI judges, and says why once). */
    public static String inEffect(String chosen, java.util.function.Predicate<Judge> usable) {
        Judge j = byKey(chosen);
        return j != null && usable.test(j) ? j.key() : NONE;
    }
    /**
     * 음성조작's choice as it was kept before the judge had a place of its own (0.4.797 and before: a judge was "a model" of its AI
     * in ScopedModels, and Liquid 디시전 a word beside it): the judge, and whether the mode's AI is 자동 (the free order, NVIDIA
     * first: what an unsure judge's words went to). An LLM chosen as the model stays the AI that judges (no judge, not 자동).
     */
    public record Split(String judge, boolean auto) {}
    public static Split split(String engine, String model, String stored) {
        if (DecisionChoice.LIQUID.equals(stored)) return new Split(DecisionChoice.LIQUID, true);
        Judge j = of(engine, model);
        if (j != null) return new Split(j.key(), true);
        return new Split(NONE, false);
    }

    /** The judge this engine and model are, or null (an LLM). */
    public static Judge of(String engine, String model) {
        for (Judge j : ALL) if (j.engine().equals(engine) && j.id().equals(model)) return j;
        return null;
    }
    /** Whether a model id is a judge's (whatever AI it is under): it is no LLM's, so no AI's list of models shows it. */
    public static boolean judge(String model) {
        for (Judge j : ALL) if (j.id().equals(model)) return true;
        return false;
    }
    /** The judges among ALL that can be used now (usable answers per judge). */
    public static List<Judge> usable(java.util.function.Predicate<Judge> usable) {
        List<Judge> out = new ArrayList<>();
        for (Judge j : ALL) if (usable.test(j)) out.add(j);
        return out;
    }
}
