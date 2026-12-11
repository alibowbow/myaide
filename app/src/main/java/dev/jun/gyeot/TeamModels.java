package dev.jun.gyeot;

import dev.jun.gyeot.core.*;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import org.json.*;

/**
 * Provider-independent dispatch, with account identities captured once per work turn. Every turn that answers is counted in
 * the usage ledger under the surface the run came from (작업창 or 예약).
 */
final class TeamModels {
    private final AppStore store;
    private final String grokAccount, claudeKey, geminiKey, surface;
    private final long nimGeneration, gptGeneration, apiGeneration;
    TeamModels(AppStore store) throws Exception { this(store, UsageLedger.WORK); }
    TeamModels(AppStore store, String surface) throws Exception {
        this.store = store; this.surface = surface; grokAccount = store.grok.accountId(); nimGeneration = store.nim.generation(); gptGeneration = store.openai.workFormatGeneration(); apiGeneration = store.openaiApi.workFormatGeneration();
        claudeKey = store.claude.connected() ? key(store.claude::key) : "";
        geminiKey = store.gemini.connected() ? key(store.gemini::key) : "";
    }
    private static String key(java.util.concurrent.Callable<String> read) { try { return read.call(); } catch (Exception e) { return ""; } }
    /**
     * 작업창 on Antigravity: agy as an agent with the room's own tools over MCP (AgyRunner), its words streamed. The room
     * keeps one agy conversation (--conversation): a turn sends only the messages since agy last answered, and a changed
     * room (another model, an edited history, another GitHub repository or permission: WorkTools.setup) starts a new one
     * with the whole conversation.
     */
    private WorkClient.Result antigravity(String model, String effort, boolean fresh, String room, String day, JSONArray turns, String context, WorkTools tools, Consumer<String> pieces, Consumer<String> stage, Runnable guard, java.util.concurrent.atomic.AtomicReference<Runnable> cancel, WorkSteering steering) throws Exception {
        int count = turns == null ? 0 : turns.length();
        String first = count == 0 ? "" : Integer.toHexString(turns.optJSONObject(0) == null ? 0 : turns.optJSONObject(0).optString("content").hashCode());
        String key = surface + ":" + (room == null || room.isBlank() ? first : room);
        AntigravityAccount.Session kept = store.antigravity.session(key);
        String sent = store.antigravity.slug(model, effort);
        // A room whose repository (or its permission) changed since agy's conversation began starts a new one: agy keeps the
        // first turn's instructions and is sent only the new messages, so it would still be told no repository was chosen.
        String setup = tools == null ? "" : tools.setup();
        boolean resume = AntigravityAccount.resumes(kept, fresh, first, sent, setup, count);
        StringBuilder talk = new StringBuilder();
        int unread = 0;
        for (int i = 0; i < count; i++) {
            if (resume && i == kept.sent()) unread = talk.length();
            JSONObject turn = turns.optJSONObject(i); if (turn == null || turn.optString("content").isBlank()) continue;
            talk.append("assistant".equals(turn.optString("role")) ? "AI: " : "사용자: ").append(turn.optString("content").strip()).append("\n\n");
        }
        // The room's added instructions reach agy at its next tool call (AgySteering), with this turn's own steer id.
        boolean steers = steering != null && steering != WorkSteering.NONE && tools != null;
        AgyRunner.RoomTurns roomTurns = new AgyRunner.RoomTurns(turns, tools, steering);
        String steerId = steers ? dev.jun.gyeot.core.AgySteering.id() : "";
        String steerNote = steers ? WorkSteering.GUIDANCE + dev.jun.gyeot.core.AgySteering.guidance(steerId) : "";
        String fullPrompt = WorkBook.instructions(day, false, false, WorkBook.ANTIGRAVITY, false, false, WorkBook.names(tools == null ? null : tools.declarations()))
            + (tools == null ? "" : tools.instructions()) + steerNote + (context == null || context.isBlank() ? "" : "\n\n" + context)
            + "\n\n아래 대화에 이어 사용자의 마지막 말에 답해." + (tools == null ? " 이 방에는 앱의 도구가 없어요." : " 앱의 일(GitHub·파일·페이지 등)은 gyeot 도구로만 해.")
            + "\n\n" + talk.toString().strip();
        String prompt = resume ? "(이어지는 대화)" + roomTurns.mergeGuidance() + (steers ? "\n" + steerNote.strip() : "") + "\n" + talk.substring(unread).strip() : fullPrompt;
        stage.accept("Antigravity가 답하는 중");
        guard.run();
        AgyRunner.Result r;
        try { r = AgyRunner.run(store.antigravity.context(), store.antigravity.slug(model, effort), store.antigravity.flag(model, effort), resume ? kept.id() : "", prompt, fullPrompt, tools, pieces, stage, guard, cancel, 900_000, steers ? roomTurns : null, steerId); }
        catch (Exception failure) {
            if (resume && AgyRunner.missingConversation(failure)) store.antigravity.remember(key, null);
            throw failure;
        }
        // The answer joins the room as the next turn, after the added words agy was handed: it has read up to and including it.
        if (!r.conversation().isEmpty()) store.antigravity.remember(key, new AntigravityAccount.Session(r.conversation(), count + r.heard() + 1, first, sent, AntigravityAccount.setupDigest(setup)));
        return new WorkClient.Result(r.text(), new JSONArray(), new JSONArray(), "", "", new JSONArray(), "", store.antigravity.label(model));
    }
    /** 작업창 on Groq: the room's newest conversation (Groq's per-minute allowance is small), answered as text, no tools. */
    private WorkClient.Result groq(String model, String effort, String day, JSONArray turns, String context, Consumer<String> pieces, Consumer<String> stage, Runnable guard, java.util.concurrent.atomic.AtomicReference<Runnable> cancel) throws Exception {
        StringBuilder talk = new StringBuilder();
        for (int i = turns == null ? 0 : turns.length() - 1; i >= 0 && talk.length() < 4000; i--) {
            JSONObject turn = turns.optJSONObject(i); if (turn == null || turn.optString("content").isBlank()) continue;
            talk.insert(0, ("assistant".equals(turn.optString("role")) ? "AI: " : "사용자: ") + turn.optString("content").strip() + "\n\n");
        }
        String instructions = "오늘: " + day + ". 너는 들퍼레 앱의 작업창에서 Groq로 답하는 AI야. 아래 대화에 이어 사용자의 마지막 말에 답해. "
            + "이 연결에는 앱의 도구(GitHub, 파일, 휴대폰 조작, 검색)가 없으니, 도구가 필요한 일은 할 수 없다고 솔직히 말하고 할 수 있는 만큼만 도와줘."
            + (context == null || context.isBlank() ? "" : "\n\n" + (context.length() > 2000 ? context.substring(0, 2000) : context));
        stage.accept("Groq가 답하는 중");
        guard.run();
        String text = store.groqModels.ask(model, effort, instructions, talk.toString().strip(), cancel);
        guard.run();
        pieces.accept(text);
        return new WorkClient.Result(text, new JSONArray(), new JSONArray(), "", "", new JSONArray(), "", GroqModels.label(model));
    }
    void check(String engine) {
        if (!store.ready(engine)) throw new CancellationException(WorkBook.author(engine) + " 연결이 해제돼 작업을 멈췄어요.");
        try {
            switch (engine) {
                case WorkBook.CHATGPT -> { if (gptGeneration != store.openai.workFormatGeneration()) throw new CancellationException(); }
                case WorkBook.OPENAI -> { if (apiGeneration != store.openaiApi.workFormatGeneration()) throw new CancellationException(); }
                case WorkBook.GROK -> store.grok.check(grokAccount);
                case WorkBook.NIM -> store.nim.check(nimGeneration);
                case WorkBook.ANTIGRAVITY -> { if (!store.antigravity.connected()) throw new CancellationException(); }
                case WorkBook.GROQ -> { if (!store.groq.connected()) throw new CancellationException(); }
                case WorkBook.CLAUDE -> { if (!claudeKey.equals(store.claude.key())) throw new CancellationException(); }
                case WorkBook.GEMINI -> { if (!geminiKey.equals(store.gemini.key())) throw new CancellationException(); }
                default -> throw new IllegalArgumentException("연결되지 않은 제공자입니다.");
            }
        } catch (Exception e) { throw new CancellationException("모델 계정 연결이 변경돼 이전 작업을 멈췄어요."); }
    }
    WorkClient.Result run(JSONObject profile, String day, JSONArray turns, String context, boolean search, boolean code, boolean draw,
            WorkTools tools, String container, String cacheKey, WorkClient.Painter painter, Consumer<String> text, Consumer<String> stage,
            Runnable activity, GenerationPool.Control control) throws Exception {
        return run(profile, day, turns, context, search, code, draw, tools, container, cacheKey, painter, text, stage, activity, control, WorkSteering.NONE);
    }
    WorkClient.Result run(JSONObject profile, String day, JSONArray turns, String context, boolean search, boolean code, boolean draw,
            WorkTools tools, String container, String cacheKey, WorkClient.Painter painter, Consumer<String> text, Consumer<String> stage,
            Runnable activity, GenerationPool.Control control, WorkSteering steering) throws Exception {
        String engine = profile.optString("engine"), model = profile.optString("model"), effort = profile.optString("effort");
        // Fast chosen under another GPT connection than this one: the turn goes at standard speed and says so, never stopped.
        String speed = profile.optString("speed", "standard"), slower = "";
        if (!GptSpeed.consented(profile, store.openai.speedEpoch())) { speed = "standard"; slower = GptSpeed.STANDARD; }
        Runnable guard = () -> { control.check(); check(engine); activity.run(); };
        guard.run();
        // The connection this turn goes out on, and the time to its first piece of answer (the answer's foot shows it).
        String identity = store.usageIdentity(engine), route = store.usageRoute(engine);
        long sent = System.currentTimeMillis(); long[] first = {0};
        Consumer<String> pieces = delta -> { if (first[0] == 0 && delta != null && !delta.isEmpty()) first[0] = Math.max(1, System.currentTimeMillis() - sent); text.accept(delta); };
        WorkClient.Result result;
        try {
            result = switch (engine) {
                case WorkBook.CLAUDE -> ClaudeClient.work(store.claude, model, day, turns, context, search, code, tools, container, effort, pieces, stage, guard, control.request, steering, !profile.optBoolean("strictModel"));
                case WorkBook.GEMINI -> GeminiWorkClient.work(geminiKey, model, day, turns, context, search, code, tools, effort, pieces, stage, guard, control.request, steering);
                case WorkBook.GROK -> GrokWorkClient.work(store.grok, grokAccount, model, day, turns, context, search, code, tools, effort, cacheKey, pieces, stage, guard, control.request, steering);
                case WorkBook.NIM -> NimClient.work(store.nim, nimGeneration, model, day, turns, context, tools, pieces, stage, guard, control.request, steering);
                case WorkBook.ANTIGRAVITY -> antigravity(model, effort, profile.optBoolean("freshAgyContext"), cacheKey, day, turns, context, tools, pieces, stage, guard, control.request, steering);
                case WorkBook.GROQ -> groq(model, effort, day, turns, context, pieces, stage, guard, control.request);
                // OpenAI API: the same Responses API on the key, which takes code_interpreter (ChatGPT's plan refuses it), at standard speed.
                case WorkBook.OPENAI -> WorkClient.run(store.openaiApi, model, day, turns, context, search, code, draw, tools, container, effort, painter, pieces, stage, guard, control.request, steering, "standard");
                default -> WorkClient.run(store.openai, model, day, turns, context, search, code, draw, tools, container, effort, painter, pieces, stage, guard, control.request, steering, speed).noted(slower);
            };
        } catch (dev.jun.gyeot.core.ModelLimit refused) {
            // A used-up limit is kept like an answer's (설정 → 사용량 shows it reached), but the refused turn is no usage row.
            if (!refused.limits.empty()) store.usage.limits(engine, route, identity, refused.limits);
            throw refused;
        }
        store.usage.record(new UsageLedger.Row(System.currentTimeMillis(), surface, engine, result.served.isBlank() ? model : result.served, route, identity, result.usage));
        if (!result.limits.empty()) store.usage.limits(engine, route, identity, result.limits);
        return result.first(first[0]);
    }
}
