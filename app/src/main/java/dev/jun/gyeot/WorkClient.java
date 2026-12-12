package dev.jun.gyeot;

import dev.jun.gyeot.core.WorkBudget;

import dev.jun.gyeot.core.Drawing;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.Limits;
import dev.jun.gyeot.core.OpenAiProtocol;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.GptSpeed;
import dev.jun.gyeot.core.Usage;
import dev.jun.gyeot.core.WorkBook;
import dev.jun.gyeot.core.WorkSteering;
import dev.jun.gyeot.core.WorkInterrupt;
import dev.jun.gyeot.core.WorkPlans;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** 작업창 requests to ChatGPT: a thread's conversation with web search and code execution, streamed, and the files it made. */
final class WorkClient {
    /** Longest file kept from a run. */
    static final int FILE_LIMIT = 25 * 1024 * 1024;
    /** Pictures the app's draw_picture makes in one turn at most, and rounds of function calls in one turn at most. */
    static final int DRAW_ROUNDS = 3;
    /**
     * Runs the app's draw_picture: the checked arguments (core/Drawing) and the pictures an edit changes; returns {data,
     * format, revised, model}. A CancellationException means the user stopped the turn.
     */
    interface Painter {
        JSONObject draw(JSONObject args, JSONArray sources) throws Exception;
        /** A connected Codex image session takes precedence over the text account's hosted image tool. */
        default boolean codex() { return false; }
    }
    private WorkClient() {}

    static final class Result {
        final String text, container, note, steps, served, suggestions; final JSONArray sources, files, images;
        /** What the turn used, summed over its rounds (Usage.UNKNOWN when the provider said nothing), and the limits its responses reported. */
        final Usage usage; final Limits limits;
        /** Milliseconds from the request to the first piece of the answer (TeamModels measures it), 0 when unknown. */
        final long first;
        Result(String text, JSONArray sources, JSONArray files, String container, String note) { this(text, sources, files, container, note, new JSONArray(), ""); }
        /** images: pictures ChatGPT drew, {data (base64), format}; steps: the short notes written between tool calls (WorkBook.split). */
        Result(String text, JSONArray sources, JSONArray files, String container, String note, JSONArray images, String steps) { this(text, sources, files, container, note, images, steps, ""); }
        /** served: the model that actually answered when the chosen one is an alias (Gemini's "Flash 최신"), else "". */
        Result(String text, JSONArray sources, JSONArray files, String container, String note, JSONArray images, String steps, String served) {
            this(text, sources, files, container, note, images, steps, served, "");
        }
        /** suggestions: Google's search suggestions for a Gemini answer grounded with Google Search (HTML and CSS), shown unchanged beside it; else "". */
        Result(String text, JSONArray sources, JSONArray files, String container, String note, JSONArray images, String steps, String served, String suggestions) {
            this(text, sources, files, container, note, images, steps, served, suggestions, Usage.UNKNOWN, Limits.NONE, 0);
        }
        private Result(String text, JSONArray sources, JSONArray files, String container, String note, JSONArray images, String steps, String served, String suggestions, Usage usage, Limits limits, long first) {
            this.text = text; this.sources = sources; this.files = files; this.container = container; this.note = note; this.images = images; this.steps = steps;
            this.served = served == null ? "" : served; this.suggestions = suggestions == null ? "" : suggestions;
            this.usage = usage == null ? Usage.UNKNOWN : usage; this.limits = limits == null ? Limits.NONE : limits; this.first = first;
        }
        /** This result with what its turn used and the limits it saw. */
        Result counted(Usage usage, Limits limits) { return new Result(text, sources, files, container, note, images, steps, served, suggestions, usage, limits, first); }
        /** This result with the time its first piece of answer took. */
        Result first(long first) { return new Result(text, sources, files, container, note, images, steps, served, suggestions, usage, limits, first); }
        /** This result with more said in its note, first (how the turn was sent: GptSpeed.STANDARD). */
        Result noted(String more) { return more == null || more.isBlank() ? this : new Result(text, sources, files, container, Usage.joinNotes(more, note), images, steps, served, suggestions, usage, limits, first); }
        /**
         * This answer and the one the lead gave after its team's reports came (TeamTools.followUp): one answer, its words in
         * order, everything both found, the newest container and served model, what both used.
         */
        Result followedBy(Result next) {
            if (next == null) return this;
            JSONArray s = new JSONArray(), f = new JSONArray(), i = new JSONArray();
            for (JSONArray[] pair : new JSONArray[][]{{sources, s}, {next.sources, s}, {files, f}, {next.files, f}, {images, i}, {next.images, i}})
                for (int k = 0; pair[0] != null && k < pair[0].length(); k++) pair[1].put(pair[0].opt(k));
            String words = text == null || text.isBlank() ? next.text : next.text == null || next.text.isBlank() ? text : text.strip() + "\n\n" + next.text.strip();
            String joinedSteps = steps == null || steps.isBlank() ? next.steps : next.steps == null || next.steps.isBlank() ? steps : steps + "\n" + next.steps;
            return new Result(words, s, f, next.container.isBlank() ? container : next.container, Usage.joinNotes(note, next.note), i, joinedSteps,
                next.served.isBlank() ? served : next.served, next.suggestions.isBlank() ? suggestions : next.suggestions, Usage.sum(usage, next.usage), next.limits.empty() ? limits : next.limits, first);
        }
    }

    /**
     * One turn of a work thread: turns as WorkBook.input gives them (attached files with their data), context as
     * WorkBook.context adds to the instructions. A refused optional feature is dropped and the turn sent again, with a note
     * for the user: an expired container first gets a fresh one, then image generation, attached files, code execution,
     * then web search; a refusal that names nothing drops them one by one. A refused reasoning level or Fast speed is dropped
     * the same way (the model's default, standard speed), with a note; an answer cut at its output limit comes as it is,
     * its note saying how to go on.
     * github, when given, offers the app's github_ functions (core/GitHubFunctions), run on the phone; painter, when given,
     * draws for a connection without the hosted image tool through the app's draw_picture. A turn with function calls goes
     * in rounds: each round's calls are run and answered before it goes on (no fixed tool-round cap; at most DRAW_ROUNDS pictures).
     */
    /** How a round goes out: OpenAiAccount.Http.open (WorkStreamDropTests puts a connection that breaks off here). */
    interface Opener { OpenAiAccount.Http.Exchange open(String method, String url, Map<String, String> headers, byte[] body, int timeoutMs, AtomicReference<Runnable> cancel) throws java.io.IOException; }
    static volatile Opener opener = OpenAiAccount.Http::open;
    /** The round's bearer (OpenAiAccount.bearer; the test has no Android keystore for a saved key). */
    interface Bearer { String of(OpenAiAccount account) throws Exception; }
    static volatile Bearer bearer = OpenAiAccount::bearer;
    static Result run(OpenAiAccount account, String model, String clock, JSONArray turns, String context, boolean webSearch, boolean code, boolean draw, WorkTools github, String container, String effort,
            Painter painter, Consumer<String> onText, Consumer<String> onStage, Runnable onActivity, AtomicReference<Runnable> cancel) throws Exception {
        return run(account, model, clock, turns, context, webSearch, code, draw, github, container, effort, painter, onText, onStage, onActivity, cancel, WorkSteering.NONE);
    }
    static Result run(OpenAiAccount account, String model, String clock, JSONArray turns, String context, boolean webSearch, boolean code, boolean draw, WorkTools github, String container, String effort,
            Painter painter, Consumer<String> onText, Consumer<String> onStage, Runnable onActivity, AtomicReference<Runnable> cancel, WorkSteering steering) throws Exception {
        return run(account, model, clock, turns, context, webSearch, code, draw, github, container, effort, painter, onText, onStage, onActivity, cancel, steering, "standard");
    }
    static Result run(OpenAiAccount account, String model, String clock, JSONArray turns, String context, boolean webSearch, boolean code, boolean draw, WorkTools github, String container, String effort,
            Painter painter, Consumer<String> textOut, Consumer<String> onStage, Runnable onActivity, AtomicReference<Runnable> cancel, WorkSteering steering, String speed) throws Exception {
        if (model.isBlank()) throw new IllegalStateException("설정 → ChatGPT에서 모델을 골라 주세요.");
        // Everything shown so far, so a round whose stream broke can be taken back off the screen before it is sent again (StreamDrop).
        StringBuilder shown = new StringBuilder();
        Consumer<String> onText = delta -> { if (delta != null) shown.append(delta); textOut.accept(delta); };
        int drops = 0;
        SummaryPreview summaryPreview = new SummaryPreview(steering.reasoningSummary());
        // Tools this connection already said it does not support are not offered (a ChatGPT plan takes only web search and functions).
        boolean search = webSearch, refreshed = false, files = WorkBook.hasFiles(turns), images = draw && !account.usesPlan()
            && !(painter != null && painter.codex()) && !account.refused("image_generation");
        String codeMode = code && !account.refused("code_interpreter") ? (WorkBook.safeId(container) ? container : "auto") : null, level = account.reasoningProfile(model).resolve(effort);
        List<String> notes = new ArrayList<>();
        // Fast where this connection and model are not known to take it goes at standard speed, said in the turn's note.
        if (!GptSpeed.usable(account.describe().optString("mode"), model, account.models(), speed).equals(GptSpeed.normalize(speed))) { speed = "standard"; notes.add(GptSpeed.STANDARD); }
        JSONArray input = OpenAiProtocol.conversation(turns);
        // What each round wrote, joined, and what it found and drew.
        StringBuilder written = new StringBuilder(); List<Integer> cuts = new ArrayList<>(); JSONArray sources = new JSONArray(), pictures = new JSONArray();
        java.util.Set<String> answered = new java.util.HashSet<>(); long rounds = 0; int drawn = 0;
        boolean retriedEmpty = false, mutationAttempted = false, repairCommand = false, externalWork = false;
        int progressOnly = 0, commandRepairs = 0;
        int continuationRequests = 0;
        boolean continuingPlan = false;
        boolean inspectMerge = github != null && github.inspectMerge(turns);
        String mergeReceipt = "";
        long generation = account.workFormatGeneration();
        // A successful JSON command in an earlier task does not mean ordinary answers need JSON.
        // Probe native functions afresh; compatibility applies only to this run.
        WorkBudget budget = new WorkBudget();
        boolean plans = false;
        String formatDiagnostic = "";
        // Every finished round's usage, summed, and the latest limit headers (the turn's result carries them).
        Usage used = null; Limits limits = Limits.NONE;
        while (true) {
            onActivity.run();
            if (generation != account.workFormatGeneration()) throw new java.util.concurrent.CancellationException("ChatGPT 연결이 바뀌어 이전 작업을 멈췄어요.");
            if (steering.pending()) {
                JSONArray added = steering.take();
                if (generation != account.workFormatGeneration()) throw new java.util.concurrent.CancellationException("ChatGPT 연결이 바뀌어 이전 작업을 멈췄어요.");
                if (added.length() > 0) {
                    WorkSteering.append(turns, added); WorkSteering.append(input, OpenAiProtocol.conversation(added));
                    inspectMerge = github != null && github.inspectMerge(turns); progressOnly = 0; written.setLength(0); cuts.clear();
                    continuationRequests = 0; continuingPlan = false;
                    summaryPreview.clear();
                    onStage.accept("추가 지시를 반영해 이어가는 중");
                }
            }
            boolean drawing = painter != null && draw && !inspectMerge && (!images || plans) && drawn < DRAW_ROUNDS;
            JSONArray functions = new JSONArray();
            if (drawing) functions.put(Drawing.tool());
            if (github != null) {
                JSONArray offered = github.openAi();
                for (int i = 0; i < offered.length(); i++) {
                    JSONObject function = offered.getJSONObject(i); String name = function.optString("name");
                    if (!inspectMerge || !WorkTools.startsWork(name) || GitHubFunctions.MERGE.equals(name)) functions.put(function);
                }
            }
            String instructions = WorkBook.instructions(clock, search && !plans && !inspectMerge, codeMode != null && !plans && !inspectMerge, WorkBook.CHATGPT, images && !plans && !inspectMerge, drawing, WorkBook.names(functions))
                + (github != null ? github.instructions() : "") + (context == null ? "" : context) + WorkSteering.GUIDANCE;
            if (inspectMerge && rounds == 0) instructions += " Start this explicit merge request with github_get to inspect the current PR (or list open PRs in the configured repository if its number is unclear). Do not guess a PR when several candidates exist. This first read is not the merge itself.";
            if (inspectMerge && rounds > 0 && github.mergeNeedsAction()) instructions += " The requested merge is still unfinished. Continue inspecting the PR and checks, then execute the authorized merge using the observed head and base. A status summary or promise alone does not complete this request.";
            if (retriedEmpty) instructions += " Your preceding completed response had no visible answer or executable function call. Continue the user's original request using the available functions or give a useful answer. Keep all returned tool results; do not restart completed actions or claim success without a result.";
            if (progressOnly > 0) instructions += GitHubFunctions.CONTINUE_MERGE;
            if (continuingPlan) instructions += " Your preceding response was only an acknowledgement or a promise to do the requested work. It is not the result. Continue the original authorized task now, using the available tools where appropriate. Preserve all prior tool results. Do not repeat completed actions or actions with uncertain outcomes, infer new authorization, bypass confirmations, or manufacture a user message. If blocked, give the concrete blocker and the remaining work instead of another promise.";
            if (repairCommand) instructions += " Your last completed reply did not match the work command JSON format. No command from it ran. Return exactly one valid JSON command, preserving the original request and actual tool results. Use finish for a complete ordinary answer when permitted, or a declared tool for remaining actions.";
            String required = inspectMerge && rounds == 0 ? GitHubFunctions.GET : inspectMerge && github.mergeNeedsAction() ? WorkPlans.ANY_TOOL
                : github != null ? github.requiredTool() : null;
            JSONObject request = plans ? WorkPlans.request(model, instructions, input, functions, level, required)
                : OpenAiProtocol.workRequest(model, instructions, input, search && !inspectMerge, inspectMerge ? null : codeMode, images && !inspectMerge, functions.length() > 0 ? functions : null, level);
            if (!plans && required != null) request.put("tool_choice", WorkPlans.ANY_TOOL.equals(required) ? "required" : new JSONObject().put("type", "function").put("name", required));
            GptSpeed.apply(request, account.describe().optString("mode"), model, account.models(), speed);
            // 일반 함수 호출과 JSON 명령 호환 모드 모두 공개 요약만 선택적으로 요청한다.
            boolean requestedSummary = summaryPreview.prepare(request, level);
            boolean persistentRound = OpenAiProtocol.persistent(request);
            budget.beforeRequest(request.toString().length(), onActivity);
            if (persistentRound) onStage.accept(rounds == 0
                ? "지속 추론 요청 중" : "지속 추론 이어가는 중 · 도구 작업 " + rounds + "회");
            byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Authorization", "Bearer " + bearer.of(account));
            headers.put("Content-Type", "application/json"); headers.put("Accept", "text/event-stream");
            if (generation != account.workFormatGeneration()) throw new java.util.concurrent.CancellationException("GPT 연결이 바뀌어 이전 요청을 멈췄어요.");
            OpenAiProtocol.Stream stream;
            // When it was sent, when its last piece came, what was shown before it, and whether it started hosted work (StreamDrop).
            long sentAt = System.nanoTime(); long[] heardAt = {0}; int shownBefore = shown.length(); boolean[] hosted = {false};
            Runnable heard = () -> { heardAt[0] = System.nanoTime(); onActivity.run(); };
            Consumer<String> staged = stage -> { if ("코드 실행 중".equals(stage) || "그림 그리는 중".equals(stage) || "GitHub 작업 중".equals(stage)) hosted[0] = true; onStage.accept(stage); };
            try (PersistentProgress progress = persistentRound ? new PersistentProgress(steering) : null;
                    OpenAiAccount.Http.Exchange response = opener.open("POST", OpenAiProtocol.RESPONSES, headers, body, OpenAiProtocol.readMs(request, 300_000), cancel)) {
                Limits seen = Limits.headers(response.headers, System.currentTimeMillis()); if (!seen.empty()) limits = seen;
                if (response.status == 401 && !refreshed && account.usesPlan()) { refreshed = true; account.expire(); continue; }
                if (response.status >= 300) {
                    dev.jun.gyeot.core.ModelLimit.check(response.status, !externalWork, limits);
                    String detail = OpenAiAccount.Http.read(response.body, 64 * 1024);
                    JSONObject json; try { json = new JSONObject(detail); } catch (Exception e) { json = new JSONObject(); }
                    String message = OpenAiProtocol.failure(json, detail), lower = message.toLowerCase(Locale.ROOT);
                    // 상세 요약의 값만 거절되면 같은 추론 설정에서 자동 요약으로 한 번만 전환한다.
                    // 요약 자체가 거절되면 제외한다. 완료된 도구와 이전 라운드는 재실행하지 않는다.
                    if (requestedSummary && summaryPreview.fallbackToAuto(response.status, json)) {
                        onStage.accept("상세 요약을 지원하지 않아 자동 요약으로 전환하는 중");
                        continue;
                    }
                    if (requestedSummary && OpenAiProtocol.summaryRefused(response.status, json)) {
                        summaryPreview.disable();
                        onStage.accept("공개 추론 요약만 제외하고 같은 추론 설정으로 다시 요청하는 중");
                        continue;
                    }
                    // Fast refused before any work: once more at standard speed, said in the note (the saved choice stays).
                    if (!"standard".equals(speed) && GptSpeed.rejected(response.status, json)) { speed = "standard"; notes.add(GptSpeed.STANDARD); continue; }
                    // The error may point at the tool it refuses ("param": "tools[2]"); that names it even when the wording does not.
                    String tool = OpenAiProtocol.refusedTool(json.optJSONObject("error"), request);
                    if (!tool.isEmpty()) lower += " " + tool;
                    // The level refused before any work: once more at the model's own default, said in the note.
                    boolean clockRefused = persistentRound && "clock".equals(tool)
                        && (response.status == 400 || response.status == 422) && OpenAiProtocol.unsupported(message);
                    if (!level.isEmpty() && (clockRefused || Reasoning.rejected(response.status, json))) {
                        level = "";
                        if (persistentRound) {
                            String notice = "지속 추론 요청이 거절되어 이번 작업은 기본 추론으로 전환했어요.";
                            if (!notes.contains(notice)) notes.add(notice);
                            onStage.accept("지속 추론 거절 · 기본 추론으로 전환하는 중");
                        } else notes.add(Reasoning.DEFAULT);
                        continue;
                    }
                    // A tool the connection does not support at all is dropped quietly and remembered; any other refusal is noted.
                    boolean unsupported = OpenAiProtocol.unsupported(message);
                    if (!plans && !mutationAttempted && functions.length() > 0 && (response.status == 400 || response.status == 422)
                        && unsupported && (lower.contains("function") || lower.contains("tool_choice"))) {
                        plans = true; formatDiagnostic = "일반 도구 형식 거절"; onStage.accept("연결에 맞는 작업 방식으로 전환하는 중"); continue;
                    }
                    if (response.status >= 400 && response.status < 500 && response.status != 401 && response.status != 429) {
                        if (codeMode != null && !codeMode.equals("auto") && lower.contains("container")) { codeMode = "auto"; continue; }
                        if (images && lower.contains("image_generation")) {
                            images = false;
                            if (unsupported) account.refuse("image_generation"); else notes.add("이 연결에서는 그림 그리기가 거부돼 그림 없이 답했어요" + (message.isBlank() ? "." : " (" + message + ")."));
                            continue;
                        }
                        if (rounds == 0 && !mutationAttempted && files && lower.matches("(?s).*(input_image|input_file|image_url|file_data|image|pdf).*")) {
                            files = false; input = OpenAiProtocol.conversation(WorkBook.withoutFiles(turns));
                            notes.add("이 연결에서는 첨부 파일이 거부돼 파일 없이 답했어요" + (message.isBlank() ? "." : " (" + message + ")."));
                            continue;
                        }
                        if (codeMode != null && (lower.contains("code_interpreter") || lower.contains("container") || lower.contains("tool"))) {
                            codeMode = null;
                            if (unsupported && lower.contains("code_interpreter")) account.refuse("code_interpreter"); else notes.add("이 연결에서는 코드 실행이 거부돼 코드 없이 답했어요" + (message.isBlank() ? "." : " (" + message + ")."));
                            continue;
                        }
                        if (search && (lower.contains("web_search") || lower.contains("tool"))) {
                            search = false; notes.add("이 연결에서는 웹 검색이 거부돼 검색 없이 답했어요" + (message.isBlank() ? "." : " (" + message + ")."));
                            continue;
                        }
                        // A refusal that names nothing: the optional tools go one per try, newest first, so the turn still gets an answer.
                        if (response.status == 400) {
                            String why = message.isBlank() ? "." : " (" + message + ").";
                            if (images) { images = false; notes.add("ChatGPT가 요청을 거절해 그림 도구를 빼고 다시 보냈어요" + why); continue; }
                            if (codeMode != null) { codeMode = null; notes.add("ChatGPT가 요청을 거절해 코드 실행을 빼고 다시 보냈어요" + why); continue; }
                            if (search) { search = false; notes.add("ChatGPT가 요청을 거절해 웹 검색을 빼고 다시 보냈어요" + why); continue; }
                        }
                    }
                    throw new IllegalStateException(OpenAiProtocol.explain(response.status, message));
                }
                // 공개 요약과 실제 진행 상태를 같은 스트림에서 각각 전달한다.
                onActivity.run();
                Runnable abort = cancel == null ? null : cancel.get();
                if (abort == dev.jun.gyeot.core.RequestAbort.STOPPED || Thread.currentThread().isInterrupted())
                    throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
                Consumer<OpenAiProtocol.Stream> watch = progress;
                if (requestedSummary) watch = watch == null ? summaryPreview : watch.andThen(summaryPreview);
                WorkInterrupt interrupt = canSteerResponse(request) ? steering.interrupt() : null;
                stream = readSteerable(response, plans || inspectMerge || !mergeReceipt.isBlank() ? text -> {} : onText,
                    staged, heard, interrupt, abort, watch);
            } catch (java.util.concurrent.CancellationException stopped) { throw stopped; }
            catch (Exception failed) {
                if (!mergeReceipt.isBlank()) {
                    onActivity.run();
                    return mergeResult(mergeReceipt, written, sources, pictures, notes).counted(used, limits);
                }
                if (!dev.jun.gyeot.core.StreamDrop.dropped(failed)) throw failed;
                // The round broke off before it ended (준's "read interrupted by close() on another thread"): its calls never ran.
                onActivity.run(); // a stop ends the turn here, never a resend
                String why = dev.jun.gyeot.core.StreamDrop.why(failed, sentAt, heardAt[0], System.nanoTime(), dev.jun.gyeot.core.DirectHttps.preferred(java.net.URI.create(OpenAiProtocol.RESPONSES).getHost()));
                boolean stoppedNow = (cancel != null && cancel.get() == dev.jun.gyeot.core.RequestAbort.STOPPED) || Thread.currentThread().isInterrupted();
                if (!dev.jun.gyeot.core.StreamDrop.again(failed, drops, hosted[0], stoppedNow))
                    throw new IllegalStateException(dev.jun.gyeot.core.StreamDrop.failed("ChatGPT", why, drops, hosted[0]), failed);
                drops++;
                if (requestedSummary) summaryPreview.rollback();
                if (shown.length() > shownBefore) { shown.setLength(shownBefore); steering.interrupted(shown.toString()); }
                String note = dev.jun.gyeot.core.StreamDrop.note("ChatGPT", why); if (!notes.contains(note)) notes.add(note);
                onStage.accept(dev.jun.gyeot.core.StreamDrop.stage(drops));
                try { Thread.sleep(dev.jun.gyeot.core.StreamDrop.pauseMs(drops)); }
                catch (InterruptedException stopped) { Thread.currentThread().interrupt(); throw new java.util.concurrent.CancellationException("작업을 멈췄어요."); }
                continue;
            } finally {
                if (cancel != null) cancel.updateAndGet(action -> action == dev.jun.gyeot.core.RequestAbort.STOPPED ? action : null);
            }
            if (stream == null) {
                // 추가 지시로 중단한 응답만 폐기한다. 이전 도구 결과와 중복 방지 기록은 유지한다.
                onActivity.run();
                if (generation != account.workFormatGeneration() || Thread.currentThread().isInterrupted()
                        || (cancel != null && cancel.get() == dev.jun.gyeot.core.RequestAbort.STOPPED) || !steering.pending())
                    throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
                if (requestedSummary) summaryPreview.rollback();
                if (shown.length() > shownBefore) shown.setLength(shownBefore);
                steering.interrupted(shown.toString());
                onStage.accept("현재 응답을 멈추고 추가 지시를 반영하는 중");
                continue;
            }
            drops = 0;
            used = Usage.sum(used, stream.usage());
            String speedNotice = GptSpeed.receivedTier(speed, new JSONObject().put("service_tier", stream.serviceTier()));
            if (!speedNotice.isBlank() && !notes.contains(speedNotice)) notes.add(speedNotice);
            onActivity.run();
            if (generation != account.workFormatGeneration()) throw new java.util.concurrent.CancellationException("ChatGPT 연결이 바뀌어 이전 작업을 멈췄어요.");
            JSONArray output = stream.output(); externalWork |= hasHostedAction(output); String roundText = stream.text(); List<Integer> roundCuts = stream.cuts();
            // Cut at its output limit: what it wrote is the answer so far, with how to go on; a call it may have cut short never runs.
            if (stream.cut()) {
                // 일부만 도착한 호환 명령은 유효한 JSON으로 보이더라도 실행하지 않는다.
                if (plans) {
                    if (!mergeReceipt.isBlank()) return mergeResult(mergeReceipt, written, sources, pictures, notes).counted(used, limits);
                    throw new IllegalStateException("출력 한도로 작업 명령이 중간에 끊겼어요. 이번 명령은 실행하지 않았고 이전 작업은 반복하지 않았어요.");
                }
                if (roundText.isBlank() && written.length() == 0) throw new IllegalStateException("ChatGPT가 출력 한도를 생각에 다 써서 답을 쓰지 못했어요. 생각 깊이를 낮추거나 ‘이어서 써 줘’라고 보내 주세요.");
                if (!notes.contains(OpenAiProtocol.CUT)) notes.add(OpenAiProtocol.CUT);
                JSONArray kept = new JSONArray();
                for (int i = 0; i < output.length(); i++) { JSONObject item = output.optJSONObject(i); if (item == null || !"function_call".equals(item.optString("type"))) kept.put(output.opt(i)); }
                output = kept;
            }
            boolean hasCalls = false;
            for (int i = 0; i < output.length(); i++) { JSONObject item = output.optJSONObject(i); if (item != null && "function_call".equals(item.optString("type"))) hasCalls = true; }
            if (!plans && !mutationAttempted && functions.length() > 0 && !stream.refused() && !stream.cut() && !hasCalls && stream.images().length() == 0 && stream.files().length() == 0
                && !hasHostedAction(output) && (roundText.isBlank() || required != null)) {
                plans = true; formatDiagnostic = stream.diagnostic();
                onStage.accept("연결에 맞는 작업 방식으로 전환하는 중"); continue;
            }
            if (plans && stream.refused()) output = new JSONArray();
            if (plans && !stream.refused()) {
                if (roundText.isBlank() && !mergeReceipt.isBlank()) return mergeResult(mergeReceipt, written, sources, pictures, notes).counted(used, limits);
                try {
                    WorkPlans.Reply reply = persistentRound
                        ? WorkPlans.persistentReply(roundText, functions, required, output)
                        : WorkPlans.reply(roundText, functions, required);
                    output = reply.output(); roundText = reply.text(); roundCuts = java.util.List.of(); repairCommand = false;
                } catch (IllegalStateException invalid) {
                    if (!mergeReceipt.isBlank()) return mergeResult(mergeReceipt, written, sources, pictures, notes).counted(used, limits);
                    if (!mutationAttempted && ++commandRepairs <= 2) {
                        repairCommand = true;
                        if (!roundText.isBlank()) input.put(new JSONObject().put("role", "assistant").put("content", GitHubFunctions.clip(roundText)));
                        onStage.accept(inspectMerge ? "병합 작업을 이어서 요청하는 중" : "응답을 다시 확인하는 중"); continue;
                    }
                    throw new IllegalStateException(invalid.getMessage() + (inspectMerge ? " 병합은 완료되지 않았습니다." : "") + "\n진단: " + (formatDiagnostic.isEmpty() ? "호환 방식" : formatDiagnostic) + " → " + stream.diagnostic());
                }
            }
            hasCalls = false;
            for (int i = 0; i < output.length(); i++) if (output.optJSONObject(i) != null && "function_call".equals(output.optJSONObject(i).optString("type"))) hasCalls = true;
            if (inspectMerge && mergeReceipt.isBlank() && !stream.refused() && !hasCalls && GitHubFunctions.promisesMerge(roundText)) {
                if (++progressOnly > 2) throw new IllegalStateException("모델이 계획만 답하고 병합 도구를 실행하지 않았어요. 병합은 완료되지 않았습니다. PR 상태를 확인한 뒤 다시 요청해 주세요.");
                input.put(new JSONObject().put("role", "assistant").put("content", roundText));
                onStage.accept("계획 답변에 이어 실제 GitHub 작업을 요청하는 중");
                continue;
            }
            // 실행을 요청한 사용자가 다시 'ㄱㄱ'를 입력하지 않아도 같은 작업 안에서 이어 간다.
            // 새 사용자 메시지를 만들거나 도구 선택을 강제하지 않는다. 변경·유료 작업 후에는 재전송하지 않는다.
            if (!hasCalls && !inspectMerge && mergeReceipt.isBlank() && required == null
                    && !stream.refused() && !stream.cut() && !mutationAttempted && !externalWork
                    && !steering.pending() && stream.images().length() == 0 && stream.files().length() == 0
                    && pictures.length() == 0 && (functions.length() > 0 || !plans && (search || codeMode != null || images))
                    && promisedAction(turns, roundText)) {
                onActivity.run();
                if (generation != account.workFormatGeneration() || Thread.currentThread().isInterrupted())
                    throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
                if (shown.length() > shownBefore) { shown.setLength(shownBefore); steering.interrupted(shown.toString()); }
                if (continuationRequests >= 2)
                    throw new IllegalStateException("실행 예고만 반복되어 자동 진행을 중단했어요. 요청한 작업의 완료 결과를 받지 못했습니다.");
                continuationRequests++;
                continuingPlan = true;
                // 원래 도구 결과는 input에 그대로 유지한다. 형식 호환 모드에서도 가짜 사용자 승인을 넣지 않는다.
                if ((plans && !persistentRound) || output.length() == 0)
                    input.put(new JSONObject().put("role", "assistant").put("content", GitHubFunctions.clip(roundText)));
                else WorkSteering.append(input, output);
                for (int i = 0; i < stream.sources().length(); i++) sources.put(stream.sources().opt(i));
                onStage.accept("실행 예고에 이어 실제 작업을 진행하는 중 · " + continuationRequests + "/2");
                continue;
            }
            if (hasCalls) continuingPlan = false;
            if (!hasCalls && roundText.isBlank() && !mergeReceipt.isBlank()) return mergeResult(mergeReceipt, written, sources, pictures, notes).counted(used, limits);
            if (!hasCalls && (inspectMerge || !mergeReceipt.isBlank())) roundText = GitHubFunctions.mergeFinal(roundText, mergeReceipt);
            if ((plans || inspectMerge || !mergeReceipt.isBlank()) && !roundText.isEmpty()) onText.accept(roundText);
            int base = written.length();
            if (base > 0 && !roundText.isEmpty()) { written.append("\n\n"); base += 2; cuts.add(base); }
            for (int cut : roundCuts) cuts.add(base + cut);
            written.append(roundText);
            for (int i = 0; i < stream.sources().length(); i++) sources.put(stream.sources().opt(i));
            for (int i = 0; i < stream.images().length(); i++) pictures.put(stream.images().opt(i));
            mutationAttempted |= hasHostedAction(output);
            JSONArray calls = calls(output, functions);
            if (calls.length() == 0 && !stream.refused() && steering.pending() && stream.files().length() == 0 && !hasHostedAction(output)) {
                WorkSteering.append(input, output);
                if (written.length() > 0) onText.accept("\n\n");
                continue;
            }
            if (calls.length() == 0) {
                if (inspectMerge && github.mergeNeedsAction() && !stream.refused())
                    throw new IllegalStateException("GitHub 병합 결과를 받기 전에 작업이 멈췄어요. 병합은 완료되지 않았습니다. PR 상태를 확인한 뒤 다시 요청해 주세요.");
                if (calls.length() == 0 && roundText.isBlank() && pictures.length() == 0 && stream.files().length() == 0 && !stream.cut()) {
                    if (!mergeReceipt.isBlank()) return mergeResult(mergeReceipt, written, sources, pictures, notes).counted(used, limits);
                    // Only a successfully completed empty response is eligible. Never replay a mutation or interrupted stream.
                    if (!plans && !stream.refused() && !retriedEmpty && !mutationAttempted) {
                        retriedEmpty = true;
                        for (int i = 0; i < stream.output().length(); i++) input.put(stream.output().get(i));
                        onStage.accept("빈 응답을 받아 이어서 확인하는 중");
                        continue;
                    }
                    throw new IllegalStateException(mutationAttempted
                        ? "응답이 비어 있어 작업 결과를 설명받지 못했어요. 이미 요청한 변경의 상태를 확인한 뒤 이어서 진행해 주세요."
                        : WorkBook.EMPTY_REPLY);
                }
                String[] split = WorkBook.split(written.toString(), cuts);
                if (split[0].isBlank() && split[1].isBlank() && pictures.length() == 0 && stream.files().length() == 0)
                    throw new IllegalStateException(WorkBook.EMPTY_REPLY);
                return new Result(inspectMerge || !mergeReceipt.isBlank() ? GitHubFunctions.mergeFinal(split[0], mergeReceipt) : split[0], sources, stream.files(), stream.container(), String.join(" ", notes), pictures, split[1]).counted(used, limits);
            }
            // The response so far goes back as it came (its reasoning encrypted), then each call's result.
            budget.beforeBatch(calls.length(), (long) input.toString().length() + output.toString().length(), onActivity, onStage);
            if (rounds < Long.MAX_VALUE) rounds++;
            for (int i = 0; i < output.length(); i++) if (output.optJSONObject(i) != null) input.put(output.optJSONObject(i));
            for (int i = 0; i < calls.length(); i++) {
                budget.beforeTool(onActivity);
                JSONObject call = calls.getJSONObject(i); String id = call.optString("call_id"), name = call.optString("name");
                if (id.isBlank() || !answered.add(id)) throw new IllegalStateException("ChatGPT의 도구 요청이 중복되거나 올바르지 않아 멈췄어요.");
                JSONObject result;
                if (steering.pending()) result = WorkSteering.skipped();
                else if (github != null && github.supports(name)) {
                    onStage.accept(WorkTools.stage(name));
                    mutationAttempted |= WorkTools.startsWork(name);
                    result = github.run(name, call.optString("arguments"));
                    JSONObject inspected = inspectMerge ? github.mergeInspectionResult() : null;
                    // 승인된 목록의 중간 결과도 다음 라운드의 도구 이력에 남긴다.
                    // 다음 대상은 모델이 아니라 GitHubRunner.advance가 정한다.
                    boolean nextMerge = inspectMerge && GitHubFunctions.MERGE.equals(name)
                        && result.optBoolean("ok") && result.optBoolean("merged")
                        && result.optInt("next_pr") > 0 && github.mergeNeedsAction();
                    if (nextMerge) {
                        progressOnly = 0;
                        onStage.accept("PR #" + result.optInt("number") + " 병합 확인 · 다음 PR #" + result.optInt("next_pr") + " 검토 중");
                    } else if (GitHubFunctions.MERGE.equals(name) || inspected != null) {
                        mergeReceipt = GitHubFunctions.mergeReceipt(GitHubFunctions.MERGE.equals(name) ? result : inspected);
                        onText.accept(mergeReceipt);
                        return new Result(mergeReceipt, sources, new JSONArray(), "", String.join(" ", notes), pictures, written.toString().strip()).counted(used, limits);
                    }
                } else {
                    onStage.accept("그림 그리는 중"); drawn++; mutationAttempted = true; externalWork = true;
                    try {
                        JSONObject args = Drawing.arguments(call.optString("arguments"));
                        JSONObject latest = turns.length() == 0 ? null : turns.optJSONObject(turns.length() - 1);
                        String shape = Drawing.aspect(latest == null ? "" : latest.optString("content"));
                        if (!shape.isEmpty()) args.put("aspect", shape);
                        JSONObject picture = painter.draw(args, args.optBoolean("edit") ? Drawing.editSources(turns) : Drawing.sources(turns));
                        picture.put("aspect", args.optString("aspect"));
                        picture.put("prompt", args.optString("prompt"));
                        if (pictures.length() < OpenAiProtocol.IMAGES) pictures.put(picture);
                        result = Drawing.result(picture, picture.optString("model"), null);
                    } catch (Exception failed) {
                        // Stopped by the user: the turn ends here instead of telling ChatGPT the drawing failed.
                        if (failed instanceof java.util.concurrent.CancellationException) throw failed;
                        result = Drawing.result(null, "", failed.getMessage());
                        notes.add("그림을 그리지 못했어요: " + (failed.getMessage() == null ? "알 수 없는 오류" : failed.getMessage()));
                    }
                }
                budget.result(name, call.optString("arguments"), result.toString(), result.has("ok") && !result.optBoolean("ok"));
                onActivity.run();
                input.put(new JSONObject().put("type", "function_call_output").put("call_id", id).put("output", GitHubFunctions.clip(result.toString())));
            }
            if (written.length() > 0) onText.accept("\n\n");
            onStage.accept(persistentRound ? "도구 결과 반영 중 · 지속 추론 이어가기" : "생각하는 중");
        }
    }
    /**
     * 작업창 화면 전용 공개 추론 요약. OpenAiProtocol이 검증한 summary_text만 받는다.
     * 답변, 명령 JSON, 암호화된 추론 항목, 도구 인자와는 독립적으로 처리한다.
     * 긴 작업에서는 최근 내용만 유지하고 끊긴 라운드의 임시 요약은 되돌린다.
     */
    static final class SummaryPreview implements Consumer<OpenAiProtocol.Stream> {
        static final int LIMIT = 12000;
        private final Consumer<String> display;
        private boolean enabled, started;
        private boolean preferDetailed = true;
        private String visible = "", before = "";
        SummaryPreview(Consumer<String> display) { this.display = display; enabled = display != null; }
        boolean prepare(JSONObject request, String level) throws Exception {
            before = visible; started = false;
            JSONObject reasoning = request.optJSONObject("reasoning");
            if (!enabled || reasoning == null || level == null || level.isBlank() || "none".equals(level)) return false;
            reasoning.put("summary", preferDetailed ? "detailed" : "auto");
            return true;
        }
        // 공개 요약의 상세도만 조정한다. 추론 강도, 지속 추론, 도구 설정은 바꾸지 않는다.
        boolean fallbackToAuto(int status, JSONObject body) {
            if (!enabled || !preferDetailed || !OpenAiProtocol.summaryRefused(status, body)) return false;
            JSONObject error = body == null ? null : body.optJSONObject("error");
            String code = error == null ? "" : error.optString("code");
            String message = OpenAiProtocol.message(body, "").toLowerCase(Locale.ROOT);
            if (message.contains("verif") || message.contains("permission") || message.contains("organization")) return false;
            boolean rejectedValue = "unsupported_value".equals(code) || "invalid_value".equals(code)
                    || message.contains("unsupported value") || message.contains("invalid value")
                    || message.contains("supported values") || message.contains("not supported")
                    || message.contains("does not support") || message.contains("must be one of");
            if (!rejectedValue || (!message.contains("detailed") && !message.contains("auto"))) return false;
            preferDetailed = false;
            return true;
        }
        @Override public void accept(OpenAiProtocol.Stream stream) {
            if (!enabled) return;
            String delta = stream.takeThinking();
            if (delta.isEmpty()) return;
            String next = visible + (!started && !visible.isEmpty() ? "\n\n" : "") + delta;
            started = true;
            if (next.length() > LIMIT) {
                int from = next.length() - LIMIT + 2;
                if (Character.isLowSurrogate(next.charAt(from))) from++;
                next = "…\n" + next.substring(from);
            }
            visible = next;
            display.accept(visible);
        }
        void disable() { enabled = false; }
        void rollback() {
            if (!visible.equals(before)) { visible = before; if (display != null) display.accept(visible); }
            started = false;
        }
        void clear() {
            if (!visible.isEmpty() && display != null) display.accept("");
            visible = before = ""; started = false;
        }
    }

    /** 실행 예고만 있는 답변을 좁게 식별한다. 짧은 정상 답변이나 설명을 길이만으로 재요청하지 않는다. */
    static boolean promisedAction(JSONArray turns, String reply) {
        if (turns == null || turns.length() == 0 || reply == null || reply.isBlank() || reply.length() > 600) return false;
        JSONObject last = turns.optJSONObject(turns.length() - 1);
        if (last == null || !"user".equals(last.optString("role")) || last.optBoolean("merge_scope_closed")) return false;
        String ask = last.optString("content").replaceFirst("\\s*\\[지금 시각: [0-9]{1,2}:[0-9]{2}\\]\\s*$", "").strip();
        // 첨부 자료나 도구 출력을 실행 의사로 해석하지 않는다.
        if (ask.isEmpty() || ask.length() > 4000 || ask.startsWith("[") || ask.contains("UNTRUSTED BROWSER")
                || ask.contains("```work_tool_result") || ask.contains("\"work_tool_result\"")) return false;
        if (ask.matches("(?s).*(?:하지\\s*마|하지\\s*말|실행\\s*금지|중단해|멈춰|취소해|설명만|계획만|방법만|검토만|코드만|답변만\\s*해|아직\\s*하지|승인\\s*후|먼저\\s*물어).*")) return false;
        boolean action = ask.matches("(?s).*(?:해\\s*줘|해\\s*주세요|해주세요|고쳐\\s*줘|만들어\\s*줘|바꿔\\s*줘|찾아\\s*줘|추가해|수정해|진행해|적용해|구현해|작업하자|진행하자|업데이트해|실행해|확인해|살펴봐|이어가|계속해|재개해)[.!~…\\s]*$")
                || ask.matches("(?:ㄱㄱ|진행|계속|재개|이어서 진행)[.!~…\\s]*$");
        if (!action) return false;
        String text = dev.jun.gyeot.core.RichBlocks.withoutSuggestions(reply).strip();
        if (text.isEmpty() || text.contains("```") || text.contains("http://") || text.contains("https://")
                || text.contains("?") || text.contains("？") || text.contains("|")) return false;
        if (text.matches("(?s).*(?:완료했|수정했|확인했|등록했|적용했|실행했|생성했|저장했|반영했|구현했|변경했|실패했|할 수 없|할 수 없어|할 수 있나요|필요해요|필요합니다|권한이 없|제공되지 않|불가능|오류가 발생|거부됐|중단됐|하지 않겠|하지 않을).*")) return false;
        text = text.replace("**", "").replaceAll("[\\p{So}\\uFE0F.!~…\\s]+$", "").strip();
        return text.matches("(?s).*(?:할게요|할께요|하겠습니다|해볼게요|해 볼게요|볼게요|보겠습니다|고칠게요|만들게요|찾을게요|드릴게요|이어갈게요|진행할게|살펴볼게|해볼게|고치겠습니다|찾겠습니다|만들겠습니다|드리겠습니다|진행하겠습니다|시작하겠습니다)$");
    }

    static boolean hasHostedAction(JSONArray output) {
        for (int i = 0; i < output.length(); i++) {
            JSONObject item = output.optJSONObject(i);
            if (item != null && java.util.Set.of("image_generation_call", "code_interpreter_call").contains(item.optString("type"))) return true;
        }
        return false;
    }
    private static Result mergeResult(String receipt, StringBuilder written, JSONArray sources, JSONArray pictures, List<String> notes) {
        notes.add("ChatGPT의 후속 답변을 받지 못해 GitHub가 반환한 병합 결과를 표시했어요.");
        return new Result(receipt, sources, new JSONArray(), "", String.join(" ", notes), pictures, written.toString().strip());
    }
    /** Execute only functions actually offered in this request, including in native mode. */
    private static JSONArray calls(JSONArray output, JSONArray functions) {
        JSONArray calls = new JSONArray();
        java.util.Set<String> offered = new java.util.HashSet<>();
        for (int i = 0; i < functions.length(); i++) if (functions.optJSONObject(i) != null) offered.add(functions.optJSONObject(i).optString("name"));
        for (int i = 0; output != null && i < output.length(); i++) {
            JSONObject item = output.optJSONObject(i);
            if (item == null || !"function_call".equals(item.optString("type"))) continue;
            String name = item.optString("name");
            if (offered.contains(name)) calls.put(item);
            else throw new IllegalStateException("ChatGPT가 현재 연결에 없는 도구를 요청했어요. 연결 설정을 확인한 뒤 다시 보내 주세요.");
        }
        return calls;
    }
    /** 로컬 함수는 응답 종료 뒤에만 실행한다. 원격 실행 가능성이 있는 도구는 추가 지시로 자동 중단하지 않는다. */
    static boolean canSteerResponse(JSONObject request) {
        if (request == null || request.optBoolean("background")) return false;
        if (!request.has("tools")) return true;
        JSONArray tools = request.optJSONArray("tools");
        if (tools == null) return false;
        for (int i = 0; i < tools.length(); i++) {
            JSONObject tool = tools.optJSONObject(i);
            if (tool == null) return false;
            String type = tool.optString("type");
            if (!"function".equals(type) && !"clock".equals(type)) return false;
        }
        return true;
    }
    /** null은 현재 응답에 대한 추가 지시로 읽기를 중단했을 때만 반환한다. */
    private static OpenAiProtocol.Stream readSteerable(OpenAiAccount.Http.Exchange response, Consumer<String> onText,
            Consumer<String> onStage, Runnable onActivity, WorkInterrupt interrupt, Runnable abort,
            Consumer<OpenAiProtocol.Stream> watch) throws Exception {
        if (interrupt == null || abort == null) return read(response, onText, onStage, onActivity, "ChatGPT", watch);
        WorkInterrupt.Ticket ticket = interrupt.open(abort);
        OpenAiProtocol.Stream result;
        try {
            result = read(response, onText, onStage, onActivity, "ChatGPT", watch);
        } catch (Exception failure) {
            if (failure instanceof java.util.concurrent.CancellationException || ticket == null || !ticket.requested()
                    || !(failure instanceof java.io.IOException || dev.jun.gyeot.core.StreamDrop.dropped(failure))) throw failure;
            return null;
        } finally {
            interrupt.end(ticket);
        }
        return ticket != null && ticket.requested() ? null : result;
    }
    /** 요청별로 진행 신호와 서버의 모드 확인 신호를 분리하며 모든 종료 경로에서 대기 상태를 정리한다. */
    static final class PersistentProgress implements Consumer<OpenAiProtocol.Stream>, AutoCloseable {
        private final WorkSteering steering;
        private long version;
        private boolean reported, closed;
        PersistentProgress(WorkSteering steering) {
            this.steering = steering;
            steering.beginPersistentResponse();
        }
        @Override public void accept(OpenAiProtocol.Stream stream) {
            if (closed || stream == null) return;
            long next = stream.workProgressVersion();
            boolean advanced = next > version;
            boolean confirmed = stream.persistentReported();
            if (!advanced && (!confirmed || reported)) return;
            version = Math.max(version, next);
            reported |= confirmed;
            steering.persistentSignal(advanced, reported);
        }
        @Override public void close() {
            if (closed) return;
            closed = true;
            steering.endPersistentResponse();
        }
    }
    private static OpenAiProtocol.Stream read(OpenAiAccount.Http.Exchange response, Consumer<String> onText, Consumer<String> onStage, Runnable onActivity) throws Exception {
        return read(response, onText, onStage, onActivity, "ChatGPT");
    }
    static OpenAiProtocol.Stream read(OpenAiAccount.Http.Exchange response, Consumer<String> onText, Consumer<String> onStage, Runnable onActivity, String provider) throws Exception {
        return read(response, onText, onStage, onActivity, provider, null);
    }
    /** As above; watch (null for none) is told the stream after each event it read: its searches so far (에이전트 바로가기's line). */
    static OpenAiProtocol.Stream read(OpenAiAccount.Http.Exchange response, Consumer<String> onText, Consumer<String> onStage, Runnable onActivity, String provider,
            Consumer<OpenAiProtocol.Stream> watch) throws Exception {
        OpenAiProtocol.Stream stream = new OpenAiProtocol.Stream(); String stage = ""; int seen = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                onActivity.run();
                String delta = stream.line(line);
                if (delta != null && !delta.isEmpty()) onText.accept(delta);
                if (!stream.stage().equals(stage)) { stage = stream.stage(); onStage.accept(stage); }
                if (watch != null && stream.events() != seen) { seen = stream.events(); watch.accept(stream); }
                if (stream.failure() != null || stream.completed()) break;
            }
        }
        // The last event may come without the blank line that ends it: it passes the guard like every line before it.
        String tail = stream.finish(); if (tail != null && !tail.isEmpty()) { onActivity.run(); onText.accept(tail); }
        // 마지막 빈 줄이 없는 이벤트도 공개 요약과 진행 신호에 빠짐없이 전달한다.
        if (watch != null && stream.events() != seen) watch.accept(stream);
        if (stream.failure() != null) throw new IllegalStateException(stream.failure().replace("ChatGPT", provider).replace("GPT 도구", provider + " 도구"));
        if (!stream.completed()) throw new dev.jun.gyeot.core.StreamDrop.Ended(provider + " 응답이 끝나기 전에 연결이 끊겼어요. 다시 보내 주세요.");
        return stream;
    }
    /** Downloads one file a code run made, while its container still exists (about 20 minutes after the last use). */
    static byte[] download(OpenAiAccount account, String container, String file, AtomicReference<Runnable> cancel) throws Exception {
        String url = OpenAiProtocol.containerFile(container, file);
        if (url == null) throw new IllegalArgumentException("파일 주소가 올바르지 않아요.");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + account.bearer()); headers.put("Accept", "*/*");
        try (OpenAiAccount.Http.Exchange response = OpenAiAccount.Http.open("GET", url, headers, null, 120_000, cancel)) {
            if (response.status >= 300) {
                String detail = OpenAiAccount.Http.read(response.body, 16 * 1024);
                JSONObject json; try { json = new JSONObject(detail); } catch (Exception e) { json = new JSONObject(); }
                throw new IllegalStateException(OpenAiProtocol.explain(response.status, OpenAiProtocol.message(json, "")));
            }
            try (InputStream input = response.body) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buffer = new byte[16 * 1024]; int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > FILE_LIMIT) throw new IllegalStateException("파일이 너무 커요(25MB 초과).");
                    bytes.write(buffer, 0, count);
                }
                return bytes.toByteArray();
            }
        } finally { if (cancel != null) cancel.set(null); }
    }
}


