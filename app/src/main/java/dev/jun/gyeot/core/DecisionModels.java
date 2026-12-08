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

    /** One judge: the AI it is chosen under, the model id ScopedModels keeps, its name, and what it needs when it cannot be used. */
    public record Judge(String engine, String id, String name, String need) {}

    /**
     * Liquid 디시전's place where an AI would be: Liquid AI is no AI of the app's (it only judges), so its judge is kept apart from
     * the mode's AI (VoiceControlService.JUDGE) and this is no engine any list knows.
     */
    public static final String LIQUID = "liquid";
    /** Every judge, in the menu's order. */
    public static final List<Judge> ALL = List.of(
        new Judge(WorkBook.GEMINI, DecisionPhone.MODEL, "Gemini 디시전", "Gemini API 키가 필요해요"),
        new Judge(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID, OpenAiDecisions.LABEL, "OpenAI API 키가 필요해요"),
        new Judge(LIQUID, LiquidDecisions.MODEL_ID, LiquidDecisions.LABEL, "Liquid API 키가 필요해요 · 설정 → AI 연결 → Liquid AI"));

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
    /** The menu row's value: the judge in use, else how many can be used now ("2개"), else "키 필요". liquid: Liquid 디시전 judges. */
    public static String value(String engine, String model, List<Judge> usable, boolean liquid) {
        if (liquid) return LiquidDecisions.LABEL;
        Judge now = of(engine, model);
        if (now != null) return now.name();
        return usable == null || usable.isEmpty() ? "키 필요" : usable.size() + "개";
    }
    /** The judges among ALL that can be used now (usable answers per judge). */
    public static List<Judge> usable(java.util.function.Predicate<Judge> usable) {
        List<Judge> out = new ArrayList<>();
        for (Judge j : ALL) if (usable.test(j)) out.add(j);
        return out;
    }
}
