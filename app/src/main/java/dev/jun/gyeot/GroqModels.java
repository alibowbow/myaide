package dev.jun.gyeot;

import android.content.SharedPreferences;
import dev.jun.gyeot.core.Reasoning;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Groq as one of the app's engines (WorkBook.GROQ), beside ChatGPT, Claude, Gemini, Grok, NIM and Antigravity: the chat
 * models the user's Groq key lists (GroqAccount), GPT OSS 120B first, each named plainly; GPT OSS takes a reasoning level
 * (낮음 · 보통 · 높음). Answers are text only, within Groq's per-minute token allowance (GroqWork, GeminiQuotas).
 */
final class GroqModels {
    static final String DEFAULT = GroqWork.CHORES;
    private final GroqAccount account; private final SharedPreferences settings; private final Runnable changed;
    GroqModels(GroqAccount account, SharedPreferences settings, Runnable changed) { this.account = account; this.settings = settings; this.changed = changed; }

    boolean connected() { return account.connected(); }
    /** The key's chat models as [{id, name}]: speech, voices and guard models left out; GPT OSS first, compound last. */
    JSONArray models() {
        List<String> ids = new ArrayList<>(); JSONArray listed = account.models();
        for (int i = 0; i < listed.length(); i++) { String id = listed.optString(i); if (chat(id) && !ids.contains(id)) ids.add(id); }
        if (ids.isEmpty()) ids.add(DEFAULT);
        ids.sort(java.util.Comparator.comparingInt(GroqModels::rank).thenComparing(id -> id));
        JSONArray out = new JSONArray();
        for (String id : ids) try { out.put(new JSONObject().put("id", id).put("name", label(id))); } catch (Exception ignored) {}
        return out;
    }
    static boolean chat(String id) {
        String l = id == null ? "" : id.toLowerCase(Locale.ROOT);
        return !l.isBlank() && !l.contains("whisper") && !l.contains("tts") && !l.contains("orpheus") && !l.contains("playai") && !l.contains("guard");
    }
    private static int rank(String id) {
        String l = id.toLowerCase(Locale.ROOT);
        return l.contains("gpt-oss-120b") ? 0 : l.contains("gpt-oss") ? 1 : l.contains("llama") ? 2 : l.contains("qwen") ? 3 : l.contains("kimi") ? 4 : l.startsWith("groq/") ? 9 : 5;
    }
    /** A model's plain name: "openai/gpt-oss-120b" → GPT OSS 120B, "llama-3.3-70b-versatile" → Llama 3.3 70B. */
    static String label(String id) {
        String name = id.contains("/") ? id.substring(id.lastIndexOf('/') + 1) : id;
        if (id.startsWith("groq/")) return "Compound" + (name.contains("mini") ? " Mini" : "") + " (검색)";
        name = name.replace("-versatile", "").replace("-instant", "").replace("-instruct", "");
        StringBuilder out = new StringBuilder();
        for (String part : name.split("[-_]")) {
            if (part.isEmpty()) continue;
            String shown = part.matches("\\d+[bmk]") ? part.toUpperCase(Locale.ROOT)
                : part.equalsIgnoreCase("gpt") || part.equalsIgnoreCase("oss") ? part.toUpperCase(Locale.ROOT)
                : Character.toUpperCase(part.charAt(0)) + part.substring(1);
            out.append(out.length() == 0 ? "" : " ").append(shown);
        }
        return out.toString();
    }
    String model() { String m = settings.getString("groqModel", DEFAULT); return m.isBlank() ? DEFAULT : m; }
    void model(String id) { settings.edit().putString("groqModel", id == null || id.isBlank() ? DEFAULT : id).apply(); changed.run(); }
    /** GPT OSS takes reasoning_effort low · medium · high (Groq's default medium); the others none. */
    Reasoning.Profile profile(String model) {
        return model != null && model.startsWith("openai/gpt-oss") ? Reasoning.Profile.of(List.of("low", "medium", "high"), "medium") : Reasoning.Profile.of(List.of(), "");
    }
    String effort(String model) { return profile(model).normalize(settings.getString("groqEffort", "")); }

    /** Tokens kept for the answer (and GPT OSS's reasoning) within a minute's allowance. */
    static final int ANSWER = 2000;
    /**
     * About how many tokens text takes, on the high side: a Hangul syllable (or any other non-Latin letter) one, anything else
     * a third (English runs about four characters a token). Groq counts the minute's tokens before it answers.
     */
    static int tokens(String text) { return dev.jun.gyeot.core.GroqLimits.tokens(text); }
    /** The model's free tier tokens a minute (core/GeminiQuota.free: GPT OSS 8,000, Llama 12,000), 0 when not known. */
    static int perMinute(String model) { dev.jun.gyeot.core.GeminiQuota.Free free = dev.jun.gyeot.core.GeminiQuota.free(model); return free == null ? 0 : free.tokensPerMinute(); }
    /**
     * Characters of input a request may carry on this model beside instructions and still fit one minute's allowance, counted
     * as Korean (a character a token), 2,000 at least; Integer.MAX_VALUE when the model has no known per-minute limit. The main
     * chat sizes Groq's request to it (MainChatEngine.budget), as 작업창 does with its newest few thousand characters: Groq's
     * 131k window is never the limit on the free tier (준: Groq "한도(분당 토큰)를 기다리는 중" on every longer conversation).
     */
    static int room(String model, String instructions) {
        int minute = perMinute(model == null || model.isBlank() ? DEFAULT : model);
        return minute <= 0 ? Integer.MAX_VALUE : Math.max(2000, minute - ANSWER - tokens(instructions));
    }
    /**
     * The input as one minute's allowance takes it: whole when it fits, else its end (the newest of a conversation and the
     * question) after a note that its start was left out. Only a request too big for any minute is shortened; one that fits
     * a fresh minute goes whole.
     */
    static String fit(String model, String instructions, String input) {
        String text = input == null ? "" : input; int room = room(model, instructions);
        if (room == Integer.MAX_VALUE || tokens(text) <= room) return text;
        String note = "…(Groq 무료 한도(분당 토큰)에 맞춰 앞부분을 줄였어요)\n";
        return note + dev.jun.gyeot.core.MainChatContext.clipStart(text, Math.max(0, room - note.length()));
    }

    /**
     * One answer: the instructions and the input, on the model at the level chosen. Blocking. An input too big for the
     * model's minute is shortened to fit (fit); a minute already spent is a limit like any provider's (ModelLimit, worded as
     * core/Fallback reads one), so the main chat hands the turn to the next model rather than waiting forever.
     */
    String ask(String model, String effort, String instructions, String input, AtomicReference<Runnable> cancel) throws Exception {
        String m = model == null || model.isBlank() ? DEFAULT : model;
        return answer(m, effort, instructions, fit(m, instructions, input), cancel);
    }
    /** How a browser step too big for any of Groq's minutes begins: no wait helps it (BrowserAgent goes on with another AI). */
    static final String TOO_BIG = "Groq 무료 한도(분당 토큰)보다 큰 요청이에요";
    /**
     * One AI 브라우저 step (its request, last pages and rules as one JSON, which a cut start would break), made to fit the
     * model's minute by core/BrowserFit: whole when it fits; else the earlier pages left out and the newest cut to its first
     * part, said in the step. Before, a step bigger than the minute was refused unsent (askWhole), which was nearly every page:
     * Groq decided no step, and alone it ended every task at step 1. A step that does not fit even without its page is a limit
     * (ModelLimit, TOO_BIG), so the next AI the browser may use takes it.
     */
    String askStep(String model, String effort, String instructions, String step, AtomicReference<Runnable> cancel) throws Exception {
        String m = model == null || model.isBlank() ? DEFAULT : model;
        int minute = perMinute(m);
        String sent = minute <= 0 ? step : dev.jun.gyeot.core.BrowserFit.fit(new JSONObject(step), minute - ANSWER - tokens(instructions), GroqModels::tokens);
        if (sent == null)
            throw new dev.jun.gyeot.core.ModelLimit(429, String.format(Locale.ROOT, "%s: 이 작업의 지시와 기록만으로 분당 %,d토큰을 넘어요.", TOO_BIG, minute), dev.jun.gyeot.core.Limits.NONE);
        return answer(m, effort, instructions, sent, cancel);
    }
    /**
     * A short answer (음성조작 모드's one JSON line): at most most tokens are asked for (max_completion_tokens, GPT OSS's reasoning
     * included) and only those are kept for it in the minute's count, where a chat keeps ANSWER (2,000): with the rules and the
     * moment that was about 5,700 of GPT OSS's 8,000 a minute, so a second command within the minute was refused on the phone.
     */
    String askBrief(String model, String effort, String instructions, String input, AtomicReference<Runnable> cancel) throws Exception {
        String m = model == null || model.isBlank() ? DEFAULT : model;
        return answer(m, effort, instructions, fit(m, instructions, input), brief(m, effort), cancel);
    }
    /** The tokens a short answer may take with this model and thinking level (core/GroqLimits.brief). */
    int brief(String model, String effort) {
        String m = model == null || model.isBlank() ? DEFAULT : model;
        return dev.jun.gyeot.core.GroqLimits.brief(m, profile(m).resolve(effort == null ? "" : effort));
    }
    /** What one short answer keeps of the minute: the rules, the input and most for the answer. */
    static int briefTokens(String instructions, String input, int most) { return tokens(instructions) + tokens(input) + most; }
    private String answer(String m, String effort, String instructions, String sent, AtomicReference<Runnable> cancel) throws Exception {
        return answer(m, effort, instructions, sent, 0, cancel);
    }
    private String answer(String m, String effort, String instructions, String sent, int most, AtomicReference<Runnable> cancel) throws Exception {
        int tokens = tokens(instructions) + tokens(sent) + (most > 0 ? most : ANSWER);
        if (!GroqWork.ready(m, tokens))
            throw new dev.jun.gyeot.core.ModelLimit(429, "Groq 사용 한도(분당 토큰)에 걸렸어요. 1분쯤 뒤에 다시 보내거나 다른 AI를 골라 주세요.", dev.jun.gyeot.core.Limits.NONE);
        String level = profile(m).resolve(effort == null ? "" : effort);
        JSONArray turns = new JSONArray().put(new JSONObject().put("role", "user").put("content", sent));
        return GroqWork.converse(m, instructions == null ? "" : instructions, turns, level.isEmpty() ? null : level, most > 0 ? 0.2 : 0.5, most, most > 0 ? 20_000 : 120_000, cancel);
    }
}
