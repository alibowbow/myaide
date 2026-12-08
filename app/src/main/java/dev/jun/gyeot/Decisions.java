package dev.jun.gyeot;

import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.RealtimeVoice;
import dev.jun.gyeot.core.Usage;
import dev.jun.gyeot.core.WorkBook;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * 폰 조작 디시전 on the phone: the one setting (core/DecisionChoice, key "phoneDecision") read with the keys that are there, and
 * the client for what it came to. Every phone step a Decisions model picks goes through here — the voice talk's phone_task, 퍼레's
 * and 음성조작's phone jobs (BuddyHands), a macro's repair, 퍼레 반응 — so a GPT 디시전 step is always counted on OpenAI API's
 * bill. The Gemini key is the voice key, else the work key, everywhere (it was the voice key only in some places).
 */
final class Decisions {
    private Decisions() {}

    /** The choice as saved (the old switch read once). */
    static String chosen(AppStore store) {
        return DecisionChoice.saved(store.settings.getString(DecisionChoice.KEY, ""), store.settings.getBoolean("phoneDecisions", false));
    }
    static void choose(AppStore store, String id) {
        store.settings.edit().putString(DecisionChoice.KEY, DecisionChoice.id(id)).apply();
        store.changed();
    }
    /** What the choice comes to for a talk with this voice (null: no voice — 퍼레, 음성조작, a macro). */
    static DecisionChoice.Resolved resolve(AppStore store, RealtimeVoice.Kind voice) {
        return DecisionChoice.resolve(chosen(store), voiceName(voice), geminiKey(store), GptDecisions.usable(store), controlGpt(store), store.liquid.connected(), store.openrouterModels.ready());
    }
    /** The talk's voice as DecisionChoice names it: null is Gemini Live in a talk; for no talk use resolve(store, null) with talk false. */
    static String voiceName(RealtimeVoice.Kind voice) {
        return voice == RealtimeVoice.Kind.GPT ? DecisionChoice.VOICE_GPT : voice == RealtimeVoice.Kind.GROK ? DecisionChoice.VOICE_GROK : DecisionChoice.VOICE_GEMINI;
    }
    /** For work with no voice (퍼레's phone jobs, a macro): AUTO matches nothing but the keys. */
    static DecisionChoice.Resolved resolveQuiet(AppStore store) {
        return DecisionChoice.resolve(chosen(store), "", geminiKey(store), GptDecisions.usable(store), controlGpt(store), store.liquid.connected(), store.openrouterModels.ready());
    }

    static boolean geminiKey(AppStore store) { return store.secrets.hasKey() || store.secrets.hasWorkKey(); }
    /** The Gemini key a decision goes with: the voice key, else the work key; "" none. */
    static String geminiSecret(AppStore store) {
        try { String key = store.secrets.get(); return key == null || key.isBlank() ? store.secrets.workKey() : key; } catch (Exception unreadable) { return ""; }
    }
    /** Whether 음성조작 judges with GPT 디시전 (read from its saved selection without making one). */
    static boolean controlGpt(AppStore store) {
        if (dev.jun.gyeot.core.DecisionChoice.GPT.equals(store.settings.getString(VoiceControlService.JUDGE, ""))) return true;
        try {
            // A choice kept as it was before 음성조작's judge had a place of its own (VoiceControlService.JUDGE).
            JSONObject saved = new JSONObject(store.settings.getString("voiceControlModels", "{}"));
            JSONObject models = saved.optJSONObject("models");
            return WorkBook.OPENAI.equals(saved.optString("engine")) && models != null && dev.jun.gyeot.core.OpenAiDecisions.MODEL_ID.equals(models.optString(WorkBook.OPENAI));
        } catch (Exception unreadable) { return false; }
    }

    /** The client for a resolved choice (null when it is off or its key cannot be read). surface: UsageLedger's, for GPT's bill. */
    static DecisionPhone.Client client(AppStore store, DecisionChoice.Resolved resolved, String surface, AtomicReference<Runnable> cancel) {
        if (resolved == null || !resolved.on()) return null;
        // Every call counted on this phone (DecisionLog: the 디시전 page's 최근 판단 and 이 폰 결과).
        String where = UsageLedger.VOICE.equals(surface) ? dev.jun.gyeot.core.DecisionStats.TALK : dev.jun.gyeot.core.DecisionStats.PHONE;
        if (resolved.openrouter()) {
            // OpenRouter 디시전 on 준's OpenRouter key, the model its mode picks (OpenRouterModels): the cost OpenRouter says is counted.
            return store.openrouterModels.judge(where);
        }
        if (resolved.liquid()) {
            // Liquid 디시전 on 준's Liquid key (its spending is on Liquid's console: the app does not count it).
            String key = store.liquid.key();
            return key.isBlank() ? null : DecisionLog.watched(store, where, DecisionChoice.LIQUID, dev.jun.gyeot.core.LiquidDecisions.MODEL, LiquidAccount.client(key, cancel));
        }
        if (resolved.gpt()) {
            String key = GptDecisions.key(store);
            if (key.isBlank()) return null;
            return DecisionLog.watched(store, where, DecisionChoice.GPT, dev.jun.gyeot.core.OpenAiDecisions.MODEL, body -> counted(store, surface, GptDecisions.decide(key, body, cancel)));
        }
        String key = geminiSecret(store);
        return key.isBlank() ? null : DecisionLog.watched(store, where, DecisionChoice.GEMINI, DecisionPhone.MODEL, GeminiDecisions.client(key, cancel));
    }
    /** GPT 디시전 bills the input only (its output is free): what a decision used goes into OpenAI API's spending. */
    static JSONObject counted(AppStore store, String surface, JSONObject response) {
        JSONObject told = response == null ? null : response.optJSONObject("usage");
        long in = told == null ? -1 : told.optLong("input_tokens", -1);
        if (in >= 0) {
            JSONObject details = told.optJSONObject("input_tokens_details");
            long cached = Math.min(in, details == null ? 0 : Math.max(0, details.optLong("cached_tokens", 0)));
            UsageLedger.count(store, surface, WorkBook.OPENAI, dev.jun.gyeot.core.OpenAiDecisions.MODEL, new Usage(in - cached, cached, null, 0L, null, in));
        }
        return response;
    }
    /** "Gemini 디시전" / "GPT 디시전" for a resolved choice, for log lines. */
    static String name(DecisionChoice.Resolved resolved) { return DecisionChoice.label(resolved == null ? DecisionChoice.OFF : resolved.id()); }
}
