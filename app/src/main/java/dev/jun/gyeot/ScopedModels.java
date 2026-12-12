package dev.jun.gyeot;

import dev.jun.gyeot.core.*;
import org.json.*;
import static dev.jun.gyeot.core.Jsons.*;

/** Durable selections owned by a Work room or the recorder, never live account defaults. */
final class ScopedModels {
    static final String KEY = "modelSelection", DEFAULTS = "isolatedModelDefaults", DRAFT = "workDraftModels", RECORDING = "recordingModels";
    private final AppStore store;
    private final String room, setting;
    private JSONObject frozen;
    static ScopedModels frozen(AppStore store, JSONObject selection) { ScopedModels result = new ScopedModels(store, ""); result.frozen = copy(selection); return result; }
    ScopedModels(AppStore store, String room) { this(store, room == null ? "" : room, DRAFT); }
    private ScopedModels(AppStore store, String room, String setting) { this.store = store; this.room = room; this.setting = setting; }
    static ScopedModels main(AppStore store) {
        synchronized(store) {
            if(!store.settings.contains("mainChatModels")) {
                JSONObject value=copy(saved(store,DEFAULTS));
                put(value,"team",obj("enabled",false,"fallback",false,"automatic",false,"parallel",1,"profiles",arr(),"excluded",arr()));
                put(value,"speeds",obj());
                if(!store.settings.edit().putString("mainChatModels",value.toString()).commit())throw new IllegalStateException("메인 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store,"","mainChatModels");
    }
    /** Explorer-only choices, initially copied from account defaults, then independent. */
    static ScopedModels explorer(AppStore store) {
        synchronized(store) {
            if(!store.settings.contains("fileExplorerModels")) {
                JSONObject value=initial(store);
                put(value,"engine",store.settings.getString("fileAiProvider",store.analystChoice()));
                put(value,"speeds",obj());
                if(!store.settings.edit().putString("fileExplorerModels",value.toString()).commit()) throw new IllegalStateException("탐색 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store,"","fileExplorerModels");
    }
    void chooseProfile(String engine,String model,String effort) {
        if(!TeamPlan.ENGINES.contains(engine))throw new IllegalArgumentException("AI를 선택해 주세요.");
        if(model==null||model.isBlank())throw new IllegalArgumentException("모델을 선택해 주세요.");
        new Reasoning.Selections("{}").set(model,effort,new TeamRoster(store).profile(engine,model));
        change(s->{put(s,"engine",engine);put(s.optJSONObject("models"),engine,model);put(s.optJSONObject("efforts"),engine+":"+model,effort);});
    }
    /**
     * A choice set by the app, not by a tap (퍼레 두뇌 taking the main chat's model when Antigravity left it): saved as is, without checking the
     * model against a list the AI may not have given yet (agy lists its models only after a check on the phone).
     */
    void preset(String engine, String model, String effort) {
        change(s -> {
            put(s, "engine", engine);
            JSONObject models = s.optJSONObject("models"); if (models == null) { models = obj(); put(s, "models", models); } put(models, engine, model);
            JSONObject efforts = s.optJSONObject("efforts"); if (efforts == null) { efforts = obj(); put(s, "efforts", efforts); } put(efforts, engine + ":" + model, effort == null ? "" : effort);
        });
    }
    static ScopedModels kakao(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("kakaoDeskModels")) {
                JSONObject value = main(store).snapshot();
                value.remove("team");
                if (!store.settings.edit().putString("kakaoDeskModels", value.toString()).commit())
                    throw new IllegalStateException("톡 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "kakaoDeskModels");
    }
    /** 들퍼레 자판 AI 교정 ✦의 모델(준: "키보드 설정 들어가서 모델 고를 수 있게"): 처음엔 메인 대화의 선택을 옮겨 온다. */
    static ScopedModels keyboard(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("keyboardFixModels")) {
                JSONObject value = main(store).snapshot();
                value.remove("team");
                if (!store.settings.edit().putString("keyboardFixModels", value.toString()).commit())
                    throw new IllegalStateException("자판 교정 모델을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "keyboardFixModels");
    }
    /** 첫 사용 시 메인 대화의 설정만 복사하고 이후에는 텍스트 답변 팝업에서 독립적으로 선택한다. */
    static ScopedModels voiceText(AppStore store) {
        String key = "voiceTextAnswerModels";
        synchronized (store) {
            if (!store.settings.contains(key)) {
                JSONObject value = main(store).snapshot();
                value.remove("team");
                if (!store.settings.edit().putString(key, value.toString()).commit())
                    throw new IllegalStateException("텍스트 답변 모델을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", key);
    }
    static ScopedModels recording(AppStore store) { return new ScopedModels(store, "", RECORDING); }
    /**
     * A screen's choice to read only (API 맵: ApiMapUi): its saved selection as it is, nothing made or written when it was never
     * set (answering() then says the main chat's AI answers for it, as the screen would).
     */
    static ScopedModels peek(AppStore store, String setting) { return new ScopedModels(store, "", setting); }
    /** 판서's own choice of the model that prepares its lessons: copied from the main chat's the first time, independent after. */
    static ScopedModels board(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("boardModels")) {
                JSONObject value = main(store).snapshot();
                if (!store.settings.edit().putString("boardModels", value.toString()).commit()) throw new IllegalStateException("판서 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "boardModels");
    }
    /** 마이튜브 AI's own choice: copied from the main chat's the first time, independent after. */
    /** 페이지 → 프로젝트's own choice (the AI that makes and changes a project): copied from the main chat's the first time. */
    static ScopedModels projects(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("projectModels")) {
                JSONObject value = main(store).snapshot(); value.remove("team");
                if (!store.settings.edit().putString("projectModels", value.toString()).commit()) throw new IllegalStateException("프로젝트 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "projectModels");
    }
    /** 트레이딩's AI chart analysis (프로젝트 → 트레이딩): its own choice, copied from the main chat's the first time. */
    static ScopedModels trading(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("tradingModels")) {
                JSONObject value = main(store).snapshot(); value.remove("team");
                if (!store.settings.edit().putString("tradingModels", value.toString()).commit()) throw new IllegalStateException("트레이딩 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "tradingModels");
    }
    static ScopedModels mytube(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("mytubeModels")) {
                JSONObject value = main(store).snapshot();
                if (!store.settings.edit().putString("mytubeModels", value.toString()).commit()) throw new IllegalStateException("마이튜브 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "mytubeModels");
    }
    /**
     * 퍼레's own brain when the user picks one of the app's AIs for it (준: "퍼레두뇌 설정 메뉴에서 이 앱의 모든 ai 모델을 다 설정할
     * 수 있게 해줘"): copied from the main chat's the first time, independent after. Used when BuddyTalk.brain is CUSTOM.
     */
    static ScopedModels buddy(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("buddyModels")) {
                JSONObject value = main(store).snapshot(); value.remove("team");
                if (!store.settings.edit().putString("buddyModels", value.toString()).commit()) throw new IllegalStateException("퍼레 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "buddyModels");
    }
    /** 이 영상에 대해 물어보세요's own choice: copied from 마이튜브 AI's the first time, independent after. */
    static ScopedModels videoChat(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains("videoChatModels")) {
                JSONObject value = mytube(store).snapshot();
                if (!store.settings.edit().putString("videoChatModels", value.toString()).commit()) throw new IllegalStateException("영상 대화 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", "videoChatModels");
    }
    /**
     * The AI 브라우저's own choice, made on the model line under its composer with the menu every chat has (ModelPopover;
     * 준: "모델 선택 ui가 너무 불편해 다른 대화창이랑 똑같이"), every connection the app has among its AIs. Made once from the
     * browser's earlier choice (BrowserModels.carried), independent of the main chat's after.
     */
    static ScopedModels browser(AppStore store) {
        synchronized (store) {
            if (!store.settings.contains(BrowserModels.KEY)) {
                JSONObject value = BrowserModels.carried(store);
                if (!store.settings.edit().putString(BrowserModels.KEY, value.toString()).commit()) throw new IllegalStateException("브라우저 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", BrowserModels.KEY);
    }
    /**
     * 음성조작 모드's own choice (준: "음성조작 모드 모델 설정 가능하게 해줘"): set on its settings page with the model line and menu
     * every chat has, or by voice ("Opus5.5 high로 바꿔줘", core/SpokenModels). Made once from the main chat's models with Gemini
     * 디시전 when a Gemini key is connected, else a free or subscription AI, NVIDIA first (core/VoiceControl.defaultChoice: never
     * another paid key by itself; none: the user picks), at its lowest thinking level so an instruction is done at once. Moved once
     * from the old default, Groq (VoiceControl.moved). Independent after.
     */
    /** 음성조작 모드's choice when it was made already, else null (a page that only reads it never makes nor writes it). */
    static ScopedModels voiceControlIfSet(AppStore store) {
        return store.settings.contains("voiceControlModels") ? new ScopedModels(store, "", "voiceControlModels") : null;
    }
    static ScopedModels voiceControl(AppStore store) {
        String key = "voiceControlModels";
        synchronized (store) {
            if (!store.settings.contains(key)) {
                JSONObject value = main(store).snapshot(); value.remove("team");
                java.util.List<VoiceControl.Connection> connections = voiceConnections(store);
                String[] first = VoiceControl.defaultChoice(connections);
                // Gemini 디시전 with a Gemini key (준: "디시전이 기본 nim이 사고"), the judge apart; the AI 자동: the free one, NVIDIA first.
                boolean geminiJudge = dev.jun.gyeot.core.DecisionPhone.MODEL.equals(first[1]);
                String engine = geminiJudge ? VoiceControl.defaultEngine(connections) : first[0];
                put(value, "engine", engine);
                if (!engine.isEmpty()) try {
                    TeamRoster roster = new TeamRoster(store); JSONObject models = value.optJSONObject("models");
                    String model = models == null || models.optString(engine).isBlank() ? roster.selected(engine) : ModelIds.current(engine, models.optString(engine));
                    Reasoning.Profile profile = roster.profile(engine, model);
                    String[] levels = profile.values();
                    String low = java.util.Arrays.asList(levels).contains("low") ? "low" : levels.length > 0 ? levels[0] : "";
                    JSONObject efforts = value.optJSONObject("efforts"); if (efforts == null) { efforts = obj(); put(value, "efforts", efforts); }
                    if (!low.isEmpty()) put(efforts, engine + ":" + model, low);
                } catch (Exception unknown) { /* the model's own level */ }
                if (!store.settings.edit().putString(key, value.toString()).putBoolean(MOVED, true).putBoolean(SPLIT, true)
                    .putString(VoiceControlService.JUDGE, geminiJudge ? dev.jun.gyeot.core.DecisionChoice.GEMINI : dev.jun.gyeot.core.DecisionModels.NONE)
                    .putBoolean(VoiceControlService.AI_AUTO, true).commit()) throw new IllegalStateException("음성조작 모델 설정을 저장하지 못했어요.");
            } else if (!store.settings.getBoolean(MOVED, false)) {
                // Made before by itself with Groq first: moved once to Gemini 디시전 (or NVIDIA's free tier); a pick of the user's stays.
                try {
                    JSONObject value = new JSONObject(store.settings.getString(key, "{}"));
                    String[] to = VoiceControl.moved(value.optString("engine"), voiceConnections(store));
                    android.content.SharedPreferences.Editor e = store.settings.edit().putBoolean(MOVED, true);
                    if (to != null) {
                        put(value, "engine", to[0]);
                        if (!to[1].isEmpty()) { JSONObject models = value.optJSONObject("models"); if (models == null) { models = obj(); put(value, "models", models); } put(models, to[0], to[1]); }
                        e.putString(key, value.toString());
                        store.phoneLog("  · 음성조작 기본 AI를 Groq에서 " + (to[1].isEmpty() ? to[0] : "Gemini 디시전") + "으로 옮김 (Groq는 분당 한도가 빠듯함)");
                    }
                    e.apply();
                } catch (Exception broken) { store.settings.edit().putBoolean(MOVED, true).apply(); }
            }
        }
        gptDecisionMoved(store, key);
        judgeSplit(store, key);
        return new ScopedModels(store, "", key);
    }
    /** Whether 음성조작's judge was moved to its own place once (judgeSplit). */
    private static final String SPLIT = "voiceControlJudgeSplit";
    /**
     * 음성조작's judge in its own place (VoiceControlService.JUDGE), apart from its AI (준: "디시전은 다른 모델이랑 같이 두지마"):
     * once for a choice kept before (a judge was a model of its AI, Liquid a word beside it: core/DecisionModels.split), and
     * whenever a judge's id is found among the AI's models since (a choice written that way): the judge chosen, the AI 자동 (what
     * an unsure judge's words went to), the id taken out, the AI's engine the free one. An LLM chosen stays the AI that judges.
     */
    private static void judgeSplit(AppStore store, String key) {
        synchronized (store) {
            boolean once = !store.settings.getBoolean(SPLIT, false);
            JSONObject value; try { value = new JSONObject(store.settings.getString(key, "{}")); } catch (Exception broken) { if (once) store.settings.edit().putBoolean(SPLIT, true).apply(); return; }
            JSONObject models = value.optJSONObject("models");
            String engine = value.optString("engine"), model = models == null ? "" : models.optString(engine);
            boolean found = dev.jun.gyeot.core.DecisionModels.of(engine, model) != null, stray = false;
            if (models != null) for (java.util.Iterator<String> it = models.keys(); it.hasNext(); ) if (dev.jun.gyeot.core.DecisionModels.judge(models.optString(it.next()))) stray = true;
            if (!once && !stray) return;
            android.content.SharedPreferences.Editor edit = store.settings.edit().putBoolean(SPLIT, true);
            if (once || found) {
                dev.jun.gyeot.core.DecisionModels.Split split = dev.jun.gyeot.core.DecisionModels.split(engine, model, store.settings.getString(VoiceControlService.JUDGE, ""));
                edit.putString(VoiceControlService.JUDGE, split.judge()).putBoolean(VoiceControlService.AI_AUTO, split.auto());
            }
            if (stray) {
                java.util.List<String> drop = new java.util.ArrayList<>();
                for (java.util.Iterator<String> it = models.keys(); it.hasNext(); ) { String k = it.next(); if (dev.jun.gyeot.core.DecisionModels.judge(models.optString(k))) drop.add(k); }
                for (String k : drop) models.remove(k);
                if (found) { String free = VoiceControl.decisionBackup(voiceConnections(store)); if (!free.isEmpty()) put(value, "engine", free); }
                edit.putString(key, value.toString());
            }
            edit.apply();
        }
    }
    /**
     * GPT 디시전 was ChatGPT's (0.4.770) until ChatGPT and OpenAI API became two AIs: it runs on the API key, so a choice of it is
     * OpenAI API's from then on. Once.
     */
    private static void gptDecisionMoved(AppStore store, String key) {
        synchronized (store) {
            if (store.settings.getBoolean("voiceControlGptDecisionMoved", false)) return;
            android.content.SharedPreferences.Editor edit = store.settings.edit().putBoolean("voiceControlGptDecisionMoved", true);
            try {
                JSONObject value = new JSONObject(store.settings.getString(key, "{}")); JSONObject models = value.optJSONObject("models");
                if (models != null && OpenAiDecisions.MODEL_ID.equals(models.optString(WorkBook.CHATGPT))) {
                    models.remove(WorkBook.CHATGPT); put(models, WorkBook.OPENAI, OpenAiDecisions.MODEL_ID);
                    if (WorkBook.CHATGPT.equals(value.optString("engine"))) put(value, "engine", WorkBook.OPENAI);
                    edit.putString(key, value.toString());
                }
            } catch (Exception broken) { /* left as it is */ }
            edit.apply();
        }
    }
    /** Whether the old default (Groq first) was looked at once (VoiceControl.moved). */
    private static final String MOVED = "voiceControlMovedFromGroq";
    /** The app's AI connections for 음성조작 모드: connected, and whether a request costs nothing (core/Prices: a plan or a free tier). */
    static java.util.List<VoiceControl.Connection> voiceConnections(AppStore store) {
        java.util.List<VoiceControl.Connection> out = new java.util.ArrayList<>();
        for (String engine : TeamPlan.ENGINES) {
            boolean ready; try { ready = store.ready(engine); } catch (Exception unknown) { ready = false; }
            boolean free = false;
            if (ready && !WorkBook.GEMINI.equals(engine)) try {
                Prices.Billing b = Prices.billing(engine, store.usageRoute(engine), new TeamRoster(store).selected(engine), false, false);
                free = b == Prices.Billing.PLAN || b == Prices.Billing.FREE;
            } catch (Exception unknown) { free = false; }
            out.add(new VoiceControl.Connection(engine, ready, free));
        }
        return out;
    }
    /** 나의학교: one teacher's own choice of the app's AIs, copied from the main chat's the first time, independent after. */
    /**
     * The model that sets up a teacher in 나의학교 (선생님 모시기's AI 채우기; 준: "선택한 ai 모델로 세팅진행", "채우는 모델도 한정적이야"):
     * starts from the main chat's choice and is chosen right in the form; a new teacher then answers with it (tutorFrom).
     */
    static ScopedModels schoolSetup(AppStore store) {
        String key = "schoolSetupModels";
        synchronized (store) {
            if (!store.settings.contains(key)) {
                JSONObject value = main(store).snapshot();
                if (!store.settings.edit().putString(key, value.toString()).commit()) throw new IllegalStateException("선생님 세팅 모델을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", key);
    }
    /** A new teacher answers with the model that set them up. */
    static void tutorFrom(AppStore store, String teacher, ScopedModels from) {
        synchronized (store) { store.settings.edit().putString("tutorModels:" + teacher, from.snapshot().toString()).commit(); }
    }
    static ScopedModels tutor(AppStore store, String teacher) {
        String key = "tutorModels:" + teacher;
        synchronized (store) {
            if (!store.settings.contains(key)) {
                JSONObject value = main(store).snapshot();
                if (!store.settings.edit().putString(key, value.toString()).commit()) throw new IllegalStateException("선생님 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", key);
    }
    /**
     * A 연구실 researcher's own model ("labModels:<project>:<role>"). A new one starts from the main chat's choice with the
     * engine its role suits best among those connected, so the team mixes companies (같은 회사 모델은 같은 실수를 하기 쉬워서).
     */
    static ScopedModels lab(AppStore store, String project, String role) {
        String key = "labModels:" + project + ":" + role;
        synchronized (store) {
            if (!store.settings.contains(key)) {
                JSONObject value = main(store).snapshot();
                for (String engine : labPreference(role)) if (store.ready(engine)) { try { value.put("engine", engine); } catch (Exception ignored) {} break; }
                value.remove("team");
                if (!store.settings.edit().putString(key, value.toString()).commit()) throw new IllegalStateException("연구원 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", key);
    }
    static java.util.List<String> labPreference(String role) {
        return switch (role == null ? "" : role) {
            case "pi" -> java.util.List.of(WorkBook.CLAUDE, WorkBook.CHATGPT, WorkBook.GEMINI, WorkBook.ANTIGRAVITY, WorkBook.GROK, WorkBook.NIM, WorkBook.GROQ);
            case "scout" -> java.util.List.of(WorkBook.GEMINI, WorkBook.GROK, WorkBook.CHATGPT, WorkBook.ANTIGRAVITY, WorkBook.CLAUDE, WorkBook.GROQ, WorkBook.NIM);
            case "theorist" -> java.util.List.of(WorkBook.CHATGPT, WorkBook.ANTIGRAVITY, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.GROK, WorkBook.NIM, WorkBook.GROQ);
            case "experimenter" -> java.util.List.of(WorkBook.CLAUDE, WorkBook.CHATGPT, WorkBook.ANTIGRAVITY, WorkBook.GEMINI, WorkBook.GROK, WorkBook.NIM, WorkBook.GROQ);
            case "critic" -> java.util.List.of(WorkBook.GROK, WorkBook.GEMINI, WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.ANTIGRAVITY, WorkBook.NIM, WorkBook.GROQ);
            default -> java.util.List.of(WorkBook.GROQ, WorkBook.GEMINI, WorkBook.NIM, WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.GROK, WorkBook.ANTIGRAVITY);
        };
    }
    /**
     * 메타 레이더 one research role's own choice ("radarModels:<role>"; 준: "각각 내가 직접 모델을 설정가능하게 해줘(모든 리스트)"),
     * opened from that role's line on the AI 데스크 with the menu every chat has. While the role is still 자동 (RadarAgents.own is
     * false) it is made again each time from the main chat's choice with the AI the role goes to now, so the menu opens on that.
     */
    static ScopedModels radar(AppStore store, String role, String engine, String model, boolean reseed) {
        String key = "radarModels:" + role;
        synchronized (store) {
            if (reseed || !store.settings.contains(key)) {
                JSONObject value = main(store).snapshot(); value.remove("team");
                if (engine != null && !engine.isBlank()) {
                    put(value, "engine", engine);
                    JSONObject models = value.optJSONObject("models"); if (models == null) { models = obj(); put(value, "models", models); }
                    if (model != null && !model.isBlank()) put(models, engine, model);
                }
                if (!store.settings.edit().putString(key, value.toString()).commit()) throw new IllegalStateException("레이더 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", key);
    }
    /**
     * An agent-team role's own model (TeamSeats; 작업창's 에이전트 팀), as a radar role's: seeded from the main chat's choice with the
     * app's pick for the role while it is 자동 (reseed), else what the user chose for it.
     */
    static ScopedModels team(AppStore store, String role, String engine, String model, boolean reseed) {
        String key = "teamModels:" + role;
        synchronized (store) {
            if (reseed || !store.settings.contains(key)) {
                // 생각 깊이 자동 is the role's own, kept when 자동 fills its model again.
                boolean auto = store.settings.contains(key) && new ScopedModels(store, "", key).autoEffort();
                // A role starts at its model's own depth (or the role's lean, TeamSeats.seat), not the main chat's levels.
                JSONObject value = main(store).snapshot(); value.remove("team"); put(value, "autoEffort", auto); put(value, "efforts", obj());
                if (engine != null && !engine.isBlank()) {
                    put(value, "engine", engine);
                    JSONObject models = value.optJSONObject("models"); if (models == null) { models = obj(); put(value, "models", models); }
                    if (model != null && !model.isBlank()) put(models, engine, model);
                }
                if (!store.settings.edit().putString(key, value.toString()).commit()) throw new IllegalStateException("팀 모델 설정을 저장하지 못했어요.");
            }
        }
        return new ScopedModels(store, "", key);
    }
    static ScopedModels teamIfSet(AppStore store, String role) {
        String key = "teamModels:" + role;
        return store.settings.contains(key) ? new ScopedModels(store, "", key) : null;
    }
    /** That role's choice when one was made, else null (reading never makes one). */
    static ScopedModels radarIfSet(AppStore store, String role) {
        String key = "radarModels:" + role;
        return store.settings.contains(key) ? new ScopedModels(store, "", key) : null;
    }
    /** A project's researchers' models are forgotten with it. */
    static void forgetLab(AppStore store, String project) {
        android.content.SharedPreferences.Editor edit = store.settings.edit();
        for (dev.jun.gyeot.core.LabBook.Role r : dev.jun.gyeot.core.LabBook.ROLES) edit.remove("labModels:" + project + ":" + r.id());
        edit.apply();
    }
    static JSONObject copy(JSONObject value) { try { return new JSONObject(value.toString()); } catch (Exception e) { throw new IllegalStateException(e); } }
    static JSONObject saved(AppStore store, String key) {
        try { return new JSONObject(store.settings.getString(key, "{}")); } catch (Exception e) { throw new IllegalStateException("모델 설정을 읽지 못했어요. 기존 설정은 보존했어요.", e); }
    }
    static JSONObject initial(AppStore store) {
        JSONObject result = obj("engine", store.analystChoice(), "models", obj(), "efforts", obj(), "team", obj("mode", TeamSeats.mode(store)));
        TeamRoster roster = new TeamRoster(store);
        for (String engine : TeamPlan.ENGINES) {
            String model = roster.selected(engine); put(result.optJSONObject("models"), engine, model);
            JSONArray catalog = roster.catalog(engine);
            for (int i = 0; i <= catalog.length(); i++) {
                String id = i == catalog.length() ? model : catalog.optJSONObject(i).optString("id");
                if (!id.isBlank()) put(result.optJSONObject("efforts"), engine + ":" + id, rawEffort(store, engine, id));
            }
        }
        // Preserve remembered depths even for custom models not currently in the server catalog.
        for (String[] source : new String[][]{{WorkBook.CHATGPT, "openaiReasoning"}, {WorkBook.OPENAI, "openaiApiReasoning"}, {WorkBook.CLAUDE, "claudeEffort"}, {WorkBook.GEMINI, "geminiWorkEffort"}}) {
            JSONObject saved = saved(store, source[1]); java.util.Iterator<String> keys = saved.keys();
            while (keys.hasNext()) { String model = keys.next(); put(result.optJSONObject("efforts"), source[0] + ":" + model, saved.optString(model)); }
        }
        return result;
    }
    private static String rawEffort(AppStore s, String e, String m) {
        return switch (e) { case WorkBook.CLAUDE -> s.claude.effort(m); case WorkBook.GEMINI -> s.gemini.effort(m);
            case WorkBook.GROK -> s.grok.effort(m); case WorkBook.NIM -> s.nim.effort(m); case WorkBook.ANTIGRAVITY -> s.antigravity.effort(m); case WorkBook.GROQ -> s.groqModels.effort(m);
            case WorkBook.OPENAI -> s.openaiApi.reasoningEffort(m); default -> s.openai.reasoningEffort(m); };
    }
    /** One-time snapshot, not a reconstruction of historical per-room choices which were never stored. */
    static void initialize(AppStore store) {
        if (!store.settings.contains(DEFAULTS)) {
            String defaults = initial(store).toString();
            boolean hadDraft = store.settings.contains(DRAFT), hadRecording = store.settings.contains(RECORDING);
            android.content.SharedPreferences.Editor edit = store.settings.edit().putString(DEFAULTS, defaults);
            if (!hadDraft) edit.putString(DRAFT, defaults);
            if (!hadRecording) edit.putString(RECORDING, defaults);
            if (!edit.commit()) {
                // SharedPreferences updates memory even when disk commit fails. Do not leave a false migration marker.
                android.content.SharedPreferences.Editor rollback = store.settings.edit().remove(DEFAULTS);
                if (!hadDraft) rollback.remove(DRAFT);
                if (!hadRecording) rollback.remove(RECORDING);
                rollback.commit();
                throw new IllegalStateException("모델 설정을 저장하지 못했어요.");
            }
        }
    }
    static boolean migrate(JSONArray threads, JSONObject defaults) {
        boolean changed = false;
        for (int i = 0; i < threads.length(); i++) {
            JSONObject thread = threads.optJSONObject(i); if (thread == null) continue;
            if (!thread.has(KEY)) { put(thread, KEY, copy(defaults)); changed = true; }
            // Legacy queued messages have an engine but no model; freeze the migration-time selection once.
            JSONArray queue = thread.optJSONArray("pendingInstructions");
            for (int q = 0; queue != null && q < queue.length(); q++) {
                JSONObject item = queue.optJSONObject(q); if (item == null) continue;
                if (!item.has(KEY)) { put(item, KEY, copy(thread.optJSONObject(KEY))); changed = true; }
                if (item.has("model")) continue;
                String engine = item.optString("engine"), model = thread.optJSONObject(KEY).optJSONObject("models").optString(engine);
                put(item, "model", model); put(item, "effort", thread.optJSONObject(KEY).optJSONObject("efforts").optString(engine + ":" + model)); changed = true;
            }
        }
        return changed;
    }
    JSONObject snapshot() {
        if (store.scopedModelsUnavailable) throw new IllegalStateException("모델 설정을 저장하지 못했어요. 저장 공간을 확인한 뒤 앱을 다시 열어 주세요.");
        synchronized (store) {
            if (frozen != null) return copy(frozen);
            if (room.isEmpty()) {
                JSONObject selection = saved(store, setting);
                // A new 작업창 starts in 기본 저장소 as it is when the first message goes: the room keeps it from then on.
                if (DRAFT.equals(setting) && !selection.has(REPO)) put(selection, REPO, store.githubRepo());
                return selection;
            }
            // Only this room's selection is copied (AppStore.workSelection): the composer reads it on every redraw.
            JSONObject selection = store.workSelection(room);
            if (selection == null) throw new IllegalStateException("이 작업의 모델 설정을 찾지 못했어요.");
            // Freeze a legacy room's inherited repository in the outgoing turn, just as for a new room.
            if (!selection.has(REPO)) put(selection, REPO, store.githubRepo());
            return selection;
        }
    }
    private void change(java.util.function.Consumer<JSONObject> update) {
        if (frozen != null) throw new IllegalStateException("전송한 모델 설정은 바꿀 수 없어요.");
        synchronized (store) {
            if (room.isEmpty()) {
                // The stored selection, not snapshot(): the draft's repository is 기본 저장소 as it is, never written into the draft.
                if (store.scopedModelsUnavailable) throw new IllegalStateException("모델 설정을 저장하지 못했어요. 저장 공간을 확인한 뒤 앱을 다시 열어 주세요.");
                JSONObject selected = saved(store, setting); update.accept(selected);
                if (!store.settings.edit().putString(setting, selected.toString()).commit()) throw new IllegalStateException("모델 설정을 저장하지 못했어요.");
                store.changed();
            } else try {
                store.changeWorks(list -> { JSONObject thread = WorkBook.find(list, room); if (thread == null) throw new IllegalStateException("이 작업을 찾지 못했어요.");
                    JSONObject selected = thread.optJSONObject(KEY); if (selected == null) throw new IllegalStateException("모델 설정을 찾지 못했어요."); update.accept(selected); return null; });
            } catch (Exception e) { throw new IllegalStateException("모델 설정을 저장하지 못했어요.", e); }
        }
    }
    /** The GitHub repository a 작업창 room works in ("owner/name", "" for none), beside its model; see AppStore.githubRepo(room). */
    static final String REPO = "repo";
    String repo() { if (store.scopedModelsUnavailable) return store.githubRepo(); JSONObject s = snapshot(); return s.has(REPO) ? s.optString(REPO) : store.githubRepo(); }
    /**
     * Chooses the repository: a room's own from its next message on, or for a 작업창 not sent yet (the draft) the one its first
     * message takes into the new room. Never 기본 저장소 itself: that is part of the work connection's identity
     * (AppStore.workConnectionFingerprint), which a tap on the composer must not change.
     */
    void repo(String value) {
        String repo = GitHubTools.repo(value);
        if (value != null && !value.isBlank() && repo.isEmpty()) throw new IllegalArgumentException("owner/저장소 형식으로 골라 주세요.");
        change(s -> put(s, REPO, repo));
    }
    /** A changed default replaces a draft's named repo. An explicit no-repository choice stays local to Work. */
    static void draftFollowsDefault(AppStore store) {
        synchronized (store) {
            JSONObject draft = saved(store, DRAFT);
            if ("".equals(draft.opt(REPO))) return;
            if (draft.remove(REPO) != null && !store.settings.edit().putString(DRAFT, draft.toString()).commit()) throw new IllegalStateException("모델 설정을 저장하지 못했어요.");
        }
    }
    String engine() { if (store.scopedModelsUnavailable) return ""; return snapshot().optString("engine"); }
    String readyEngine() { String e = engine(); return store.ready(e) ? e : ""; }
    /** This scope's saved model for engine, a replaced one read as its successor (core/ModelIds). */
    /** The model chosen here for engine; one this selection has none for (an AI added after it was made) is the AI's own default. */
    String model(String engine) {
        if (store.scopedModelsUnavailable) return "";
        JSONObject m = snapshot().optJSONObject("models"); String saved = m == null ? "" : ModelIds.current(engine, m.optString(engine));
        if (!saved.isBlank() || engine == null || engine.isBlank()) return saved;
        try { return ModelIds.current(engine, new TeamRoster(store).selected(engine)); } catch (Exception unavailable) { return ""; }
    }
    String effort(String engine, String model) { if (store.scopedModelsUnavailable) return ""; JSONObject e = snapshot().optJSONObject("efforts"); return new TeamRoster(store).profile(engine, model).normalize(e == null ? "" : e.optString(engine + ":" + model)); }
    // 구독과 API 키는 같은 모델 이름을 사용해도 다른 연결이다. 속도와 동의를 공유하지 않는다.
    private static String speedsKey(String engine) {
        return WorkBook.OPENAI.equals(engine) ? "openaiApiSpeeds" : "speeds";
    }
    static String speedConsentKey(String engine) {
        return WorkBook.OPENAI.equals(engine) ? "openaiApiSpeedConsentEpoch" : "speedConsentEpoch";
    }
    // 기존 ChatGPT 설정 및 호출부와의 호환을 유지한다.
    String speed(String model) { return speedFor(WorkBook.CHATGPT, model); }
    String speedFor(String engine, String model) {
        if (!WorkBook.gpt(engine) || model == null || model.isBlank() || store.scopedModelsUnavailable) return "standard";
        JSONObject saved = snapshot();
        JSONObject speeds = saved.optJSONObject(speedsKey(engine));
        String value = GptSpeed.normalize(speeds == null ? "standard" : speeds.optString(model, "standard"));
        if ("fast".equals(value) && !store.gpt(engine).speedEpoch().equals(saved.optString(speedConsentKey(engine)))) return "standard";
        return value;
    }
    void speed(String model, String value) {
        speedFor(WorkBook.CHATGPT, model, value, store.openai.speedEpoch());
    }
    void speedFor(String engine, String model, String value, String consentEpoch) {
        if (!WorkBook.gpt(engine) || model == null || model.isBlank())
            throw new IllegalArgumentException("GPT 모델을 먼저 골라 주세요.");
        OpenAiAccount account = store.gpt(engine);
        String speed = GptSpeed.normalize(value);
        if (consentEpoch == null || consentEpoch.isBlank() || !consentEpoch.equals(account.speedEpoch()))
            throw new IllegalStateException("GPT 연결이 바뀌었어요. 모델 설정을 다시 열어 주세요.");
        if ("fast".equals(speed) && (!account.connected() || !GptSpeed.supported(account.describe().optString("mode"), model, account.models())))
            throw new IllegalArgumentException("이 연결과 모델에서 Fast 지원을 확인하지 못했어요.");
        String key = speedsKey(engine), epochKey = speedConsentKey(engine);
        change(s -> {
            if (!consentEpoch.equals(account.speedEpoch()))
                throw new IllegalStateException("GPT 연결이 바뀌어 속도 설정을 저장하지 않았어요.");
            JSONObject speeds = s.optJSONObject(key);
            if (speeds == null || !consentEpoch.equals(s.optString(epochKey))) {
                speeds = obj(); put(s, key, speeds);
            }
            put(s, epochKey, consentEpoch);
            put(speeds, model, speed);
        });
    }
    String effectiveEffort(String engine, String model) { return new TeamRoster(store).profile(engine, model).resolve(effort(engine, model)); }
    void chooseEngine(String engine) { if (!TeamPlan.ENGINES.contains(engine)) throw new IllegalArgumentException("AI를 선택해 주세요."); change(s -> put(s, "engine", engine)); }
    void model(String engine, String model) {
        if (model == null || model.isBlank()) throw new IllegalArgumentException("모델을 선택해 주세요.");
        change(s -> put(s.optJSONObject("models"), engine, model));
    }
    void effort(String engine, String model, String effort) {
        Reasoning.Profile profile = new TeamRoster(store).profile(engine, model);
        Reasoning.Selections validation = new Reasoning.Selections("{}"); validation.set(model, effort, profile);
        change(s -> put(s.optJSONObject("efforts"), engine + ":" + model, effort));
    }
    private JSONObject team() { if (store.scopedModelsUnavailable) return obj(); JSONObject value = snapshot().optJSONObject("team"); return value == null ? obj() : value; }
    /**
     * The room's 위임 방식 (core/TeamCrew: 혼자 · 거들기 · 협업 · 스웜). A room from before the team was rebuilt keeps none and
     * takes the one last chosen anywhere (TeamSeats.mode), 협업 at first.
     */
    String teamMode() { JSONObject t = team(); return t.has("mode") ? TeamCrew.mode(t.optString("mode")) : TeamSeats.mode(store); }
    /** Chooses the room's 위임 방식; new rooms take it too. */
    void teamMode(String mode) {
        String value = TeamCrew.mode(mode);
        change(s -> { JSONObject t = s.optJSONObject("team"); if (t == null) { t = obj(); put(s, "team", t); } put(t, "mode", value); });
        TeamSeats.mode(store, value);
    }
    /** 생각 깊이 자동: a free model judges each request's depth (core/EffortJudge); the level chosen by hand stays for when it cannot. */
    boolean autoEffort() { if (store.scopedModelsUnavailable) return false; return snapshot().optBoolean("autoEffort"); }
    void autoEffort(boolean on) { change(s -> put(s, "autoEffort", on)); }

    // ── 고른 AI가 끊겼을 때 대신 답하기 ─────────────────────────────────────────────

    /** Who answers for a screen: the AI and model, the choice they come from, and whether they stand in for the screen's own. */
    record Answer(String engine, String model, ScopedModels source, boolean fallback) {
        String effort() { return source.effort(engine, model); }
        String effectiveEffort() { return source.effectiveEffort(engine, model); }
        /** The selection to send with (MainAdapters): the source's, with this AI and model chosen. */
        JSONObject selection() {
            JSONObject selected = source.snapshot(); put(selected, "engine", engine);
            JSONObject models = selected.optJSONObject("models"); if (models == null) { models = obj(); put(selected, "models", models); }
            put(models, engine, model); return selected;
        }
        /** "Claude · Opus 4.7", and when it stands in, that it does. */
        String label(AppStore store) { return WorkBook.author(engine) + " · " + new TeamRoster(store, source).label(engine, model) + (fallback ? " · 대신 답함" : ""); }
    }
    /**
     * This screen's own pick while its AI is connected; else the main chat's, else the first connected AI. A screen's choice
     * is copied from the main chat's once, so after that AI was disconnected 판서, 마이튜브, 연구실, 트레이딩 and 퍼레 refused
     * ("판서에 쓸 AI를 먼저 골라 주세요"); now they answer and say who did (Answer.label). null only when no AI is connected.
     */
    Answer answering() {
        String own = engine();
        if (!own.isBlank() && store.ready(own) && !model(own).isBlank()) return new Answer(own, model(own), this, false);
        ScopedModels chat = "mainChatModels".equals(setting) && frozen == null ? this : main(store);
        String chosen = chat.engine();
        if (chat != this && !chosen.isBlank() && store.ready(chosen) && !chat.model(chosen).isBlank()) return new Answer(chosen, chat.model(chosen), chat, true);
        // Never OpenAI API on its own: it is paid on the user's key (the user picks it, then it is the screen's or the chat's own).
        for (String engine : TeamPlan.ENGINES) if (!WorkBook.OPENAI.equals(engine) && store.ready(engine) && !chat.model(engine).isBlank()) return new Answer(engine, chat.model(engine), chat, true);
        return null;
    }
    static final String NO_AI = "연결된 AI가 없어요. 설정 → 연결에서 AI를 하나 연결해 주세요.";

}
