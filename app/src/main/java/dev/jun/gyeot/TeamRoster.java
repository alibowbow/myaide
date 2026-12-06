package dev.jun.gyeot;

import dev.jun.gyeot.core.*;
import java.util.*;
import org.json.*;
import static dev.jun.gyeot.core.Jsons.*;

/** Each connection's models, labels and 생각 깊이 profiles, for model menus and the agent team. Reads settings and catalogs only; never starts account requests. */
final class TeamRoster {
    private final AppStore store;
    private final ScopedModels selection;
    TeamRoster(AppStore store) { this(store, null); }
    TeamRoster(AppStore store, ScopedModels selection) { this.store = store; this.selection = selection; }
    JSONArray catalog(String engine) {
        return switch (engine) {
            case WorkBook.CHATGPT -> store.openai.models(); case WorkBook.CLAUDE -> store.claude.models();
            // OpenAI API: the models ChatGPT's plan does not have first, those it has after, marked (OpenAiApiModels).
            case WorkBook.OPENAI -> OpenAiApiModels.ordered(store.openaiApi.models(), store.openai.connected() ? store.openai.models() : arr());
            case WorkBook.GEMINI -> store.gemini.models(); case WorkBook.GROK -> store.grok.models(); case WorkBook.GROQ -> store.groqModels.models(); case WorkBook.ANTIGRAVITY -> store.antigravity.models(); case WorkBook.NIM -> store.nim.models();
            default -> arr();
        };
    }
    String selected(String engine) {
        if (selection != null) return selection.model(engine);
        return switch (engine) {
            case WorkBook.CHATGPT -> store.openai.model(); case WorkBook.OPENAI -> store.openaiApi.model(); case WorkBook.CLAUDE -> store.claude.model();
            case WorkBook.GEMINI -> store.gemini.model(); case WorkBook.GROK -> store.grok.model(); case WorkBook.GROQ -> store.groqModels.model(); case WorkBook.ANTIGRAVITY -> store.antigravity.model(); case WorkBook.NIM -> store.nim.model();
            default -> "";
        };
    }
    Reasoning.Profile profile(String engine, String model) {
        // Gemini 디시전 and GPT 디시전 choose; they do not think at a level.
        if (dev.jun.gyeot.core.OpenAiDecisions.isDecision(engine, model)) return Reasoning.Profile.of(List.of(), "");
        return switch (engine) {
            case WorkBook.CHATGPT -> store.openai.reasoningProfile(model); case WorkBook.OPENAI -> store.openaiApi.reasoningProfile(model); case WorkBook.CLAUDE -> store.claude.profile(model);
            case WorkBook.GEMINI -> store.gemini.profile(model); case WorkBook.GROK -> store.grok.profile(model); case WorkBook.GROQ -> store.groqModels.profile(model); case WorkBook.ANTIGRAVITY -> store.antigravity.profile(model); case WorkBook.NIM -> store.nim.profile(model);
            default -> Reasoning.Profile.of(List.of(), "");
        };
    }
    String effort(String engine, String model) {
        if (selection != null) return selection.effectiveEffort(engine, model);
        return profile(engine, model).resolve(switch (engine) {
            case WorkBook.CHATGPT -> store.openai.reasoningEffort(model); case WorkBook.OPENAI -> store.openaiApi.reasoningEffort(model); case WorkBook.CLAUDE -> store.claude.effort(model);
            case WorkBook.GEMINI -> store.gemini.effort(model); case WorkBook.GROK -> store.grok.effort(model); case WorkBook.GROQ -> store.groqModels.effort(model); case WorkBook.ANTIGRAVITY -> store.antigravity.effort(model); case WorkBook.NIM -> store.nim.effort(model);
            default -> "";
        });
    }
    String label(String engine, String model) {
        // Antigravity: a model chosen at one of its levels (a variant's slug) is still shown by the model's name.
        if (WorkBook.ANTIGRAVITY.equals(engine)) return store.antigravity.label(model);
        // Gemini 디시전 (음성조작 모드's judge with no LLM: VoiceControlService.decision).
        if (WorkBook.GEMINI.equals(engine) && dev.jun.gyeot.core.DecisionPhone.MODEL.equals(model)) return "Gemini 디시전";
        if (WorkBook.gpt(engine) && dev.jun.gyeot.core.OpenAiDecisions.MODEL_ID.equals(model)) return dev.jun.gyeot.core.OpenAiDecisions.LABEL;
        JSONArray models = WorkBook.OPENAI.equals(engine) ? store.openaiApi.models() : catalog(engine); String name = model;
        for (int i = 0; i < models.length(); i++) {
            JSONObject item = models.optJSONObject(i);
            if (item != null && model.equals(item.optString("id")) && !item.optString("name").isBlank()) { name = item.optString("name"); break; }
        }
        if (WorkBook.OPENAI.equals(engine) && name.equals(model)) name = OpenAiApiModels.name(model);
        return WorkBook.CLAUDE.equals(engine) && name.startsWith("Claude ") ? name.substring(7)
            : WorkBook.GEMINI.equals(engine) && name.startsWith("Gemini ") ? name.substring(7) : name;
    }
}

