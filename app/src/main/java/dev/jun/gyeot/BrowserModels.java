package dev.jun.gyeot;

import dev.jun.gyeot.core.*;
import java.util.*;
import org.json.*;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The AI 브라우저's model: its own choice (ScopedModels.browser), made like every chat's on the model line under its composer
 * with the one model menu (ModelPopover, BrowserComposer), and read here by the browser agent under its brain names (gpt,
 * claude, gemini, grok, nim, antigravity, groq; none for Gemini Live deciding by itself). Every connection the app has is one
 * of them (준: "Ai브라우저에 안티그래비티 모델 선택이 안돼"): the browser had a picker of its own (BrowserModelUi) listing six
 * (Live, GPT, Claude, Gemini, Grok, NIM), and its save took only those, so Antigravity and Groq could not be chosen at all.
 * Work and voice defaults stay independent.
 */
final class BrowserModels {
    /** Where the choice is kept (a ScopedModels selection: engine, models, efforts, speeds). */
    static final String KEY = "browserModels";
    /** The brains the browser agent decides with: every connection of the app (TeamPlan.ENGINES), one each. */
    static final List<String> BRAINS = List.of("gpt", "claude", "gemini", "grok", "nim", "antigravity", "groq", "openai");
    /** Gemini Live deciding by itself (BrowserAgent.startLive): chosen as one of Gemini's models, those of GeminiProtocol.LIVE_MODELS. */
    static final String LIVE = "none";
    /** Said in the model menu for an AI whose requests take no picture (BrowserLook.sees): the browser works from the page's words with it. */
    static final String WORDS_ONLY = "글로만 조작 · 화면 그림은 못 봐요";
    /** Groq's free tier: about one step a minute, a big page cut to its first part. */
    static final String MINUTE = "분당 한 단계쯤 · 큰 페이지는 앞부분만";

    private final AppStore store;
    BrowserModels(AppStore store) { this.store = store; }
    ScopedModels scope() { return ScopedModels.browser(store); }

    /** The app's engine (WorkBook) for a brain or an engine name: gpt and chatgpt are ChatGPT, none (Live) is Gemini. */
    static String engine(String name) {
        return switch (name == null ? "" : name) {
            case "gpt", WorkBook.CHATGPT -> WorkBook.CHATGPT;
            case LIVE -> WorkBook.GEMINI;
            case WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.GROK, WorkBook.NIM, WorkBook.ANTIGRAVITY, WorkBook.GROQ, WorkBook.OPENAI -> name;
            default -> "";
        };
    }
    /** The brain an engine decides as (ChatGPT is gpt); "" for none. */
    static String brainOf(String engine) { String e = engine(engine); return WorkBook.CHATGPT.equals(e) ? "gpt" : e; }
    /** One of Gemini Live's models: the browser's Live control (brain none) when it is the Gemini model chosen. */
    static boolean live(String model) { for (String[] m : GeminiProtocol.LIVE_MODELS) if (m[0].equals(model)) return true; return false; }

    /** The brain the browser decides with now: the choice's AI, Live when its Gemini model is one of Live's. */
    static String brain(AppStore store) {
        try {
            ScopedModels scope = ScopedModels.browser(store); String engine = scope.engine();
            if (WorkBook.GEMINI.equals(engine) && live(scope.model(engine))) return LIVE;
            String brain = brainOf(engine); if (!brain.isEmpty()) return brain;
        } catch (RuntimeException unreadable) { /* the settings could not be read: the choice from before */ }
        return store.settings.getString("browserBrain", store.brain());
    }

    // ── What the menu lists: every AI's models as every chat lists them, Live's among Gemini's ──────────────

    /** The models of an AI (a brain or an engine name): its catalog as every chat's menu has it, with Live's after Gemini's. */
    JSONArray models(String name) {
        String engine = engine(name);
        JSONArray list = new TeamRoster(store).catalog(engine);
        if (!WorkBook.GEMINI.equals(engine)) return list;
        JSONArray all = new JSONArray(); Set<String> seen = new HashSet<>();
        for (int i = 0; i < list.length(); i++) { JSONObject item = list.optJSONObject(i); if (item != null && seen.add(item.optString("id"))) all.put(item); }
        for (String[] m : GeminiProtocol.LIVE_MODELS) if (seen.add(m[0])) all.put(obj("id", m[0], "name", m[1].replace(" (기본)", "")));
        return all;
    }
    /** The model's name as the menus show it. */
    String label(String name, String model) {
        String engine = engine(name);
        if (WorkBook.GEMINI.equals(engine) && live(model)) {
            for (String[] m : GeminiProtocol.LIVE_MODELS) if (m[0].equals(model)) { String label = m[1].replace(" (기본)", ""); return label.startsWith("Gemini ") ? label.substring(7) : label; }
        }
        return new TeamRoster(store).label(engine, model == null ? "" : model);
    }
    /** The model's thinking levels: as every chat has them (Antigravity's its variants), Live's own for a Live model. */
    Reasoning.Profile profile(String name, String model) {
        String engine = engine(name);
        if (LIVE.equals(name) || WorkBook.GEMINI.equals(engine) && live(model))
        {
            java.util.List<String> levels = new java.util.ArrayList<>();
            for (String level : GeminiProtocol.thinkingLevels(model)) levels.add(level.toLowerCase(java.util.Locale.ROOT));
            return Reasoning.Profile.of(levels, "medium");
        }
        return new TeamRoster(store).profile(engine, model);
    }
    /** What the browser cannot do with this AI, said in the menu ("" when it can do all): one whose requests take no picture works from the page's words. */
    static String note(String engine) {
        String brain = brainOf(engine);
        if (!BRAINS.contains(brain) || BrowserLook.sees(brain)) return "";
        // Groq's free minute holds about one step: a big page is cut to its first part (core/BrowserFit) and the next step waits
        // for the minute, or goes on with the next AI the browser may use.
        return WorkBook.GROQ.equals(brain) ? WORDS_ONLY + " · " + MINUTE : WORDS_ONLY;
    }

    // ── What the agent reads, by brain ───────────────────────────────────────────

    /** The model the brain decides with: the one chosen for its AI (the AI's own default when none was), Live's for Live. */
    String model(String brain) {
        String engine = engine(brain); if (engine.isEmpty()) return "";
        // The settings unreadable (storage): the AI's own default, as before the browser had a choice of its own; never a task stopped for it.
        String chosen; try { chosen = scope().model(engine); } catch (RuntimeException unreadable) { chosen = ""; }
        if (LIVE.equals(brain)) return live(chosen) ? chosen : store.liveModel();
        // Gemini asked to decide by itself (a step handed on): its chosen model, never a Live one.
        if (chosen.isBlank() || WorkBook.GEMINI.equals(engine) && live(chosen)) return new TeamRoster(store).selected(engine);
        return chosen;
    }
    /** The thinking level the brain decides with for model: the one chosen, else the model's default. */
    String effort(String brain, String model) {
        String chosen; try { chosen = scope().effort(engine(brain), model); } catch (RuntimeException unreadable) { chosen = ""; }
        return profile(brain, model).resolve(chosen);
    }
    /** GPT's speed for model: Fast only when chosen under this GPT connection. */
    String speed(String model) { try { return scope().speed(model); } catch (RuntimeException unreadable) { return "standard"; } }
    /** The AI and model for the browser (퍼레대화's browser_ai): kept as a pick in the menu is, a model the AI does not list refused. */
    void choose(String brain, String model, String effort) {
        String engine = engine(brain);
        if (!BRAINS.contains(brainOf(engine)) || model == null || model.isBlank()) throw new IllegalArgumentException("브라우저 모델을 선택해 주세요.");
        boolean offered = false; JSONArray list = models(engine);
        for (int i = 0; i < list.length(); i++) { JSONObject item = list.optJSONObject(i); offered |= item != null && model.equals(item.optString("id")); }
        if (!offered && !model.equals(scope().model(engine))) throw new IllegalArgumentException("현재 연결에서 제공하는 모델을 선택해 주세요.");
        String level = effort == null ? "" : effort;
        if (!level.isEmpty() && !profile(engine, model).efforts.contains(level)) throw new IllegalArgumentException("이 모델이 지원하는 추론 레벨을 골라 주세요.");
        ScopedModels scope = scope();
        scope.chooseEngine(engine); scope.model(engine, model); scope.effort(engine, model, level);
    }

    // ── The line under the composer ───────────────────────────────────────────────

    /** {model, thinking level} for the model line (ModelLine.show); "AI 연결·선택" while the chosen AI is not connected. */
    String[] line() {
        try {
            ScopedModels scope = scope(); String engine = scope.engine();
            if (engine.isBlank() || !store.ready(engine)) return new String[]{"AI 연결·선택", ""};
            String id = scope.model(engine);
            if (id.isBlank()) return new String[]{WorkBook.author(engine) + " · 모델 고르기", ""};
            Reasoning.Profile profile = profile(engine, id); String effort = scope.effort(engine, id);
            String level = profile.efforts.isEmpty() ? "" : MyTubeChat.effortWord(engine, effort.isEmpty() ? profile.defaultEffort : effort);
            return new String[]{label(engine, id) + (WorkBook.CHATGPT.equals(engine) && "fast".equals(scope.speed(id)) ? " · Fast" : ""), level};
        } catch (RuntimeException unavailable) { return new String[]{"AI 연결·선택", ""}; }
    }
    /** What the model menu reads for the browser: these models, names and levels, and what an AI cannot do here. */
    ModelPopover.Catalog catalog() {
        return new ModelPopover.Catalog() {
            @Override public JSONArray models(String engine) { return BrowserModels.this.models(engine); }
            @Override public String label(String engine, String model) { return BrowserModels.this.label(engine, model); }
            @Override public Reasoning.Profile profile(String engine, String model) { return BrowserModels.this.profile(engine, model); }
            @Override public String effortLabel(String engine, String effort) { return MyTubeChat.effortWord(engine, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
            @Override public String note(String engine) { return BrowserModels.note(engine); }
        };
    }

    // ── The choice from before ──────────────────────────────────────────────────

    /**
     * The browser's earlier choice as a ScopedModels selection, read once (ScopedModels.browser): its AI (browserBrain, the
     * voice brain's when never chosen; Live as Gemini with its Live model), each AI's model (browserModel.*), the levels
     * (browserReasoning, "brain:model") and GPT's Fast under the GPT connection it was chosen with (browserSpeed.*).
     */
    static JSONObject carried(AppStore store) {
        android.content.SharedPreferences s = store.settings;
        String brain = s.getString("browserBrain", store.brain());
        JSONObject models = obj(), efforts = obj(), speeds = obj();
        for (String b : BRAINS) { String m = s.getString("browserModel." + b, ""); if (!m.isBlank()) put(models, engine(b), m); }
        if (LIVE.equals(brain)) { String m = s.getString("browserModel." + LIVE, ""); put(models, WorkBook.GEMINI, live(m) ? m : store.liveModel()); }
        JSONObject levels; try { levels = new JSONObject(s.getString("browserReasoning", "{}")); } catch (Exception unreadable) { levels = obj(); }
        for (Iterator<String> keys = levels.keys(); keys.hasNext(); ) {
            String key = keys.next(); int at = key.indexOf(':'); if (at <= 0) continue;
            String engine = engine(key.substring(0, at)); if (!engine.isEmpty()) put(efforts, engine + ":" + key.substring(at + 1), levels.optString(key));
        }
        String epoch = store.openai.speedEpoch();
        for (Map.Entry<String, ?> entry : s.getAll().entrySet()) {
            if (!entry.getKey().startsWith("browserSpeed.")) continue;
            String model = entry.getKey().substring("browserSpeed.".length());
            if (epoch.equals(s.getString("browserSpeedEpoch." + model, ""))) put(speeds, model, GptSpeed.normalize(String.valueOf(entry.getValue())));
        }
        String engine = engine(brain);
        return obj("engine", engine.isEmpty() ? WorkBook.CHATGPT : engine, "models", models, "efforts", efforts, "speeds", speeds, "speedConsentEpoch", epoch);
    }
}
