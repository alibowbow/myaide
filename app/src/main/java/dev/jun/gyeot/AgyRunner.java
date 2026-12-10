package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.WorkInterrupt;
import dev.jun.gyeot.core.WorkSteering;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * One Antigravity turn, the way agy runs as an agent: --input-format/--output-format stream-json, the words streamed as
 * they come (step_update · agent_response · text_delta), a conversation of its own continued with --conversation, the
 * model and reasoning level agy offers (--model, --effort), and the app's own tools offered over MCP.
 *
 * The tools: agy's agent "gyeot" (in /root/gyeot-work/.agents) may use only the MCP server "gyeot"; agy's own commands,
 * file reading and writing and URL reading are denied in its settings. That MCP server is a few lines of bash that hand
 * each JSON-RPC line to the app with curl, on 127.0.0.1 with a token made for this one turn; the app answers it with the
 * room's WorkTools (GitHub, files, pages, calendar …) under the turn's guard, so a stop stops them too.
 */
final class AgyRunner {
    private AgyRunner() {}
    static final String WORK = "/root/gyeot-work";
    /** heard: the user's added words handed to agy at a tool call this turn (AgySteering): they are in the room before the answer. */
    record Result(String text, String conversation, boolean usedTools, int heard) {}

    /** Keep the local GitHub runner in step with the user turns that agy actually receives. */
    static final class RoomTurns implements WorkSteering {
        private final JSONArray history = new JSONArray();
        private final WorkTools tools;
        private final WorkSteering queue;
        private boolean merging;
        RoomTurns(JSONArray turns, WorkTools tools, WorkSteering queue) {
            this.tools = tools;
            this.queue = queue == null ? WorkSteering.NONE : queue;
            update(turns);
        }
        private void update(JSONArray turns) {
            WorkSteering.append(history, turns);
            merging = tools != null && tools.inspectMerge(history);
        }
        String mergeGuidance() { return merging ? tools.instructions() : ""; }
        public boolean pending() { return queue.pending(); }
        public WorkInterrupt interrupt() { return queue.interrupt(); }
        public void interrupted(String text) throws Exception { queue.interrupted(text); }
        public JSONArray take() throws Exception {
            JSONArray added = queue.take();
            if (added.length() > 0) update(added);
            return added;
        }
    }

    static Result run(Context c, String model, String effort, String conversation, String prompt, WorkTools tools,
            Consumer<String> onText, Consumer<String> onStage, Runnable guard, AtomicReference<Runnable> cancel, long timeoutMs) throws Exception {
        return run(c, model, effort, conversation, prompt, prompt, tools, onText, onStage, guard, cancel, timeoutMs, null, "");
    }
    /**
     * The same with the 작업창 room's added instructions (steering, steer id from AgySteering.id, told in the prompt): one sent while
     * agy works reaches it at its next call of the app's tools, not after the whole turn (준: "추가메세지 보낸게 바로 반영이 안돼").
     */
    static Result run(Context c, String model, String effort, String conversation, String prompt, String fullPrompt, WorkTools tools,
            Consumer<String> onText, Consumer<String> onStage, Runnable guard, AtomicReference<Runnable> cancel, long timeoutMs,
            dev.jun.gyeot.core.WorkSteering steering, String steerId) throws Exception {
        if (!AntigravityCli.installed(c)) throw new IllegalStateException("Antigravity CLI가 설치되지 않았어요. 설정 → Antigravity에서 설치하고 로그인해 주세요.");
        String m = model == null || model.isBlank() || AntigravityAccount.DEFAULT.equals(model) ? "" : model;
        if (!m.isEmpty() && !m.matches("[a-z0-9][a-z0-9._-]{1,120}")) throw new IllegalArgumentException("Antigravity 모델 이름을 확인해 주세요.");
        String e = effort == null ? "" : effort.strip();
        String level = e.matches("[a-z0-9_-]{1,20}") ? e : "";
        Start fake = starter;
        return run(fake != null ? fake : (id, bridge) -> {
            prepare(c, bridge);
            return LinuxRuntime.start(c, LinuxRuntime.rootfs(c), command(m, level, id), AntigravityCli.env());
        }, conversation, prompt, fullPrompt, tools, onText, onStage, guard, cancel, timeoutMs, steering, steerId);
    }

    interface Start { Process open(String conversation, Bridge bridge) throws Exception; }
    /** Tests only: a stand-in agy (its input and output) in place of the one in the Linux runtime; null on the phone. */
    static volatile Start starter;

    static Result run(Start start, String conversation, String prompt, String fullPrompt, WorkTools tools, Consumer<String> onText,
            Consumer<String> onStage, Runnable guard, AtomicReference<Runnable> cancel, long timeoutMs,
            dev.jun.gyeot.core.WorkSteering steering, String steerId) throws Exception {
        TurnProgress progress = new TurnProgress();
        progress.conversation = validConversation(conversation);
        String nextPrompt = prompt;
        WorkLedger ledger = tools instanceof WorkLedger l ? l : null;
        try (Bridge bridge = tools != null && tools.declarations().length() > 0 ? new Bridge(tools, onStage, guard, steering, steerId) : null) {
            int stalls = 0;
            long completed = ledger == null ? 0 : ledger.beginAgy();
            boolean rebuilt = false;
            for (;;) {
                check(guard, cancel);
                try {
                    return runOnce(start, progress, nextPrompt, onText, onStage, guard, cancel, timeoutMs, ledger != null, bridge);
                } catch (Exception failure) {
                    check(guard, cancel);
                    long changed = ledger == null ? 0 : ledger.confirmedChanges();
                    if (changed > completed) stalls = 0;
                    completed = changed;
                    boolean unsafe = bridge != null && ledger == null && bridge.unsafe;
                    // agy can lose its last conversation before flushing it to disk. Rebuild once using the full room
                    // history and the same local tool ledger, even when agy only saw new messages on the initial attempt.
                    boolean missing = ledger != null && !rebuilt && !progress.conversation.isEmpty()
                        && missingConversation(failure);
                    if (missing) {
                        progress.conversation = "";
                        progress.seenConversation = false;
                        rebuilt = true;
                    } else if (!retryWorkStream(failure, stalls, unsafe, tools != null)) {
                        if (ledger != null && streamLost(failure)) throw new java.io.IOException(
                            "Antigravity 연결을 복구하지 못했어요. 저장한 답변과 실행 기록에서 이어갈 수 있어요.", failure);
                        throw failure;
                    }
                    if (!missing) stalls++;
                    if (onStage != null) onStage.accept(missing ? "작업 기록에서 답변을 잇는 중"
                        : "Antigravity 연결 복구 중 · " + stalls + "/" + dev.jun.gyeot.core.StreamDrop.RETRIES);
                    String evidence = ledger == null ? "" : ledger.continuation();
                    String original = "";
                    if (progress.conversation.isEmpty()) original = fullPrompt + "\n\n";
                    else if (!progress.seenConversation) original = prompt + "\n\n";
                    nextPrompt = original + "연결이 끊겼어요. 같은 작업에서 끝난 단계는 건너뛰고 남은 단계만 수행하세요. "
                        + "실행 결과를 확인한 뒤 완전한 최종 답변을 작성하세요. 미완성 글은 이전 답변의 자료입니다."
                        + "\n<unfinished_answer>" + JSONObject.quote(progress.tail()) + "</unfinished_answer>\n" + evidence;
                    if (bridge != null) nextPrompt += bridge.steeringContext();
                    if (onText != null && progress.draft.length() > 0) onText.accept("\n\n");
                    if (missing) continue;
                    try { Thread.sleep(dev.jun.gyeot.core.StreamDrop.pauseMs(stalls)); }
                    catch (InterruptedException stopped) { Thread.currentThread().interrupt(); throw new java.util.concurrent.CancellationException(); }
                }
            }
        }
    }

    private static void check(Runnable guard, AtomicReference<Runnable> cancel) {
        if (Thread.currentThread().isInterrupted() || cancel != null && cancel.get() == dev.jun.gyeot.core.RequestAbort.STOPPED)
            throw new java.util.concurrent.CancellationException();
        if (guard != null) guard.run();
    }

    private static String validConversation(String id) {
        return id != null && id.strip().matches("[A-Za-z0-9._:-]{4,200}") ? id.strip() : "";
    }

    private static final class TurnProgress {
        String conversation = "";
        boolean seenConversation;
        final StringBuilder draft = new StringBuilder();
        void append(String s) {
            draft.append(s);
            if (draft.length() > 16_000) draft.delete(0, draft.length() - 12_000);
        }
        String tail() { return draft.substring(Math.max(0, draft.length() - 12_000)); }
        void remember(String id) {
            String valid = validConversation(id);
            if (!valid.isEmpty()) { conversation = valid; seenConversation = true; }
        }
    }

    static boolean retryWorkStream(Throwable error, int attempt, boolean sideEffects, boolean work) {
        return work && !sideEffects && attempt < dev.jun.gyeot.core.StreamDrop.RETRIES && streamLost(error);
    }

    static boolean missingConversation(Throwable error) {
        String reason = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
        return reason.matches("(?s).*(conversation|session)[^\\n]{0,100}(not found|does not exist|invalid id).*");
    }

    static boolean streamLost(Throwable error) {
        boolean lost = false;
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof java.util.concurrent.CancellationException || t instanceof InterruptedException) return false;
            String message = String.valueOf(t.getMessage()).toLowerCase(Locale.ROOT);
            if (t instanceof java.io.EOFException || t instanceof java.net.SocketTimeoutException
                    || message.contains("read interrupted by close") || message.contains("connection reset")
                    || message.contains("unexpected end of stream") || message.contains("broken pipe")) lost = true;
        }
        return lost;
    }

    private static Result runOnce(Start start, TurnProgress progress, String prompt, Consumer<String> onText,
            Consumer<String> onStage, Runnable guard, AtomicReference<Runnable> cancel, long timeoutMs,
            boolean workRoom, Bridge bridge) throws Exception {
        long begun = System.currentTimeMillis(); long[] firstLine = {0}, firstWord = {0};
        Process p = start.open(progress.conversation, bridge);
        long started = System.currentTimeMillis();
        Runnable stop = p::destroyForcibly;
        if (!dev.jun.gyeot.core.RequestAbort.register(cancel, stop)) { p.destroyForcibly(); throw new java.util.concurrent.CancellationException(); }
        OutputStream in = p.getOutputStream();
        try (AgyOutput output = new AgyOutput(p.getInputStream(), timeoutMs, workRoom)) {
            in.write(message(prompt).getBytes(StandardCharsets.UTF_8));
            in.flush();
            StringBuilder text = new StringBuilder(), other = new StringBuilder(); Boolean ok = null; String failure = "", answer = "";
            for (String line; (line = output.next(bridge)) != null; ) {
                if (guard != null) guard.run();
                if (firstLine[0] == 0) firstLine[0] = System.currentTimeMillis();
                String t = line.strip(); if (!t.startsWith("{")) { if (other.length() < 4000) other.append(t).append('\n'); continue; }
                JSONObject ev; try { ev = new JSONObject(t); } catch (Exception notJson) { continue; }
                String conv = ev.optString("conversation_id", ev.optString("session_id", ""));
                progress.remember(conv);
                String kind = ev.optString("event");
                if (!kind.isEmpty()) output.progress();
                if ("step_update".equals(kind)) {
                    JSONObject step = ev.optJSONObject("step_update"); if (step == null) continue;
                    String type = step.optString("step_type");
                    if ("agent_response".equals(type)) { String d = step.optString("text_delta"); if (!d.isEmpty()) { if (firstWord[0] == 0) firstWord[0] = System.currentTimeMillis(); text.append(d); progress.append(d); if (onText != null) onText.accept(d); } }
                    else if ("tool".equals(type) && onStage != null) onStage.accept("Antigravity가 도구를 쓰는 중");
                } else if ("result".equals(kind)) {
                    JSONObject r = ev.optJSONObject("result"); if (r == null) r = new JSONObject();
                    progress.remember(r.optString("conversation_id", r.optString("session_id")));
                    ok = "SUCCESS".equals(r.optString("status"));
                    answer = r.optString("response"); failure = r.optString("error", r.optString("status"));
                    break;
                }
            }
            long end = System.currentTimeMillis();
            last = String.format(Locale.ROOT, "agy 띄우기 %.1f초 · 첫 출력 %.1f초 · 첫 글자 %.1f초 · 끝 %.1f초", (started - begun) / 1000.0,
                firstLine[0] == 0 ? -1 : (firstLine[0] - begun) / 1000.0, firstWord[0] == 0 ? -1 : (firstWord[0] - begun) / 1000.0, (end - begun) / 1000.0);
            if (ok == null) {
                if (other.toString().isBlank())
                    throw new java.io.EOFException("Antigravity 응답 스트림이 결과 전에 끊겼어요.");
                String why = LinuxTerminal.plain(other.toString()).strip();
                if (streamLost(new java.io.IOException(why))) throw new java.io.EOFException("Antigravity 응답 스트림이 끊겼어요.");
                if (why.matches("(?is).*(authentication required|not (?:logged|signed)[- ]?in|login required|unauthenticated).*")) throw new IllegalStateException("Antigravity에 로그인해 주세요 (설정 → Antigravity → 로그인).");
                throw new IllegalStateException("Antigravity가 답하지 못했어요" + (why.isEmpty() ? "." : ": " + clip(why)));
            }
            if (!ok) throw new IllegalStateException("Antigravity가 답하지 못했어요: " + clip(failure.isBlank() ? answer : failure));
            String whole = answer.isBlank() ? text.toString() : answer;
            if (text.length() == 0 && !whole.isEmpty() && onText != null) onText.accept(whole);
            return new Result(whole.strip(), progress.conversation, bridge != null && bridge.used, bridge == null ? 0 : bridge.heard);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt(); throw new java.util.concurrent.CancellationException();
        } finally {
            if (cancel != null) cancel.compareAndSet(stop, null);
            p.destroyForcibly();
            try { in.close(); } catch (java.io.IOException alreadyClosed) { }
        }
    }

    /**
     * The command line of a turn: agy and its flags only (model, level, conversation), never the prompt, which goes on its input
     * (message). A prompt passed as an argument stops at Linux's 128 KiB for one argument ("Argument list too long"): the AI
     * 브라우저's step (its page, the last pages and the request) passed that from its second step on a long page.
     */
    /** Where the last turn's time went (agy started, its first line, its first words, its end), for the phone log. */
    static volatile String last = "";
    /** " (that)" after an answer by Antigravity (by is who answered, BuddyTalk.CUSTOM_BY), else "". */
    static String timing(String by) { return by != null && by.contains("Antigravity") && !last.isEmpty() ? " (" + last + ")" : ""; }
    static String command(String model, String effort, String conversation) {
        return "cd " + WORK + " && exec " + AntigravityCli.BINARY + " --input-format stream-json --output-format stream-json --agent gyeot --disable-slash-commands"
            + (conversation.isEmpty() ? "" : " --conversation " + conversation) + (model.isEmpty() ? "" : " --model " + model) + (effort.isEmpty() ? "" : " --effort " + effort);
    }
    /** The prompt as agy's stream-json input takes it: one line, of any length. */
    static String message(String prompt) {
        try { return new JSONObject().put("event", "user").put("message", new JSONObject().put("content", prompt == null ? "" : prompt)).toString() + "\n"; }
        catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    /**
     * agy's agent and settings in its own home and work folder: the "gyeot" agent (no commands, its tools only), agy's own
     * file, command and URL tools denied, and the app's MCP server when this turn has tools (none otherwise).
     */
    private static void prepare(Context c, Bridge bridge) throws Exception {
        File root = LinuxRuntime.rootfs(c), work = new File(root, WORK.substring(1)), agents = new File(work, ".agents/agents");
        agents.mkdirs();
        write(new File(agents, "gyeot.md"), "---\nname: gyeot\ndescription: 들퍼레 app assistant\nmainAgent: true\nsubagent: false\ncommandExecutionPolicy: off\ntools: []\n---\n"
            + "Answer the user's message. For anything on GitHub, files, pages, the calendar or the phone, use only the provided gyeot MCP tools.\n");
        JSONObject servers = new JSONObject();
        if (bridge != null) {
            File script = new File(root, "root/.gyeot/mcp-bridge.sh"); script.getParentFile().mkdirs();
            write(script, "#!/bin/bash\n# 들퍼레: each MCP line to the app (127.0.0.1, this turn's token), its answer back.\nurl=\"$1\"; token=\"$2\"\n"
                + "while IFS= read -r line; do\n  [ -z \"$line\" ] && continue\n"
                + "  out=$(printf '%s' \"$line\" | curl -s -X POST -H \"Authorization: Bearer $token\" -H 'Content-Type: application/json' --data-binary @- \"$url\")\n"
                + "  [ -n \"$out\" ] && printf '%s\\n' \"$out\"\ndone\n");
            android.system.Os.chmod(script.getPath(), 0700);
            servers.put("gyeot", new JSONObject().put("command", "/bin/bash").put("args", new JSONArray().put("/root/.gyeot/mcp-bridge.sh").put("http://127.0.0.1:" + bridge.port + "/mcp").put(bridge.token)));
        }
        write(new File(work, ".agents/mcp_config.json"), new JSONObject().put("mcpServers", servers).toString(2));
        File settingsFile = new File(root, (AntigravityCli.HOME + "/.gemini/antigravity-cli/settings.json").substring(1)); settingsFile.getParentFile().mkdirs();
        JSONObject settings; try { settings = settingsFile.isFile() ? new JSONObject(new String(Files.readAllBytes(settingsFile.toPath()), StandardCharsets.UTF_8)) : new JSONObject(); } catch (Exception broken) { settings = new JSONObject(); }
        settings.put("toolPermission", "request-review").put("artifactReviewPolicy", "asks-for-review")
            .put("permissions", new JSONObject().put("deny", new JSONArray().put("command(*)").put("read_file(*)").put("write_file(*)").put("read_url(*)"))
                .put("allow", bridge == null ? new JSONArray() : new JSONArray().put("mcp(gyeot/*)")));
        write(settingsFile, settings.toString(2));
    }
    private static void write(File f, String text) throws Exception { Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8)); }
    private static String clip(String s) { String t = LinuxTerminal.plain(s == null ? "" : s).strip(); return t.length() > 300 ? t.substring(0, 300) + "…" : t; }

    /** The app's side of the MCP server: JSON-RPC over HTTP on 127.0.0.1, answered with the turn's WorkTools. */
    static final class Bridge implements AutoCloseable {
        private boolean closing;
        final int port; final String token; volatile boolean unsafe, used, busy; volatile int heard;
        volatile long activity = System.nanoTime();
        private final JSONArray addedWords = new JSONArray();

        private synchronized String steeringContext() {
            return addedWords.length() == 0 ? "" : "\n사용자가 이 실행에 추가한 지시 (받은 순서): " + addedWords;
        }
        private final ServerSocket server; private final WorkTools tools; private final Consumer<String> onStage; private final Runnable guard;
        private final dev.jun.gyeot.core.WorkSteering steering; private final String steerId;
        Bridge(WorkTools tools, Consumer<String> onStage, Runnable guard) throws Exception { this(tools, onStage, guard, null, ""); }
        Bridge(WorkTools tools, Consumer<String> onStage, Runnable guard, dev.jun.gyeot.core.WorkSteering steering, String steerId) throws Exception {
            this.tools = tools; this.onStage = onStage; this.guard = guard; this.steering = steering; this.steerId = steerId == null ? "" : steerId;
            byte[] b = new byte[24]; new SecureRandom().nextBytes(b); StringBuilder t = new StringBuilder(); for (byte x : b) t.append(String.format(Locale.ROOT, "%02x", x)); token = t.toString();
            server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")); port = server.getLocalPort();
            Thread accept = new Thread(this::serve, "agy-mcp"); accept.setDaemon(true); accept.start();
        }
        private void serve() {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) { s.setSoTimeout(30_000); handle(s); } catch (Exception closed) { if (server.isClosed()) return; }
            }
        }
        private void handle(Socket s) throws Exception {
            InputStream in = s.getInputStream(); String head = readHead(in); if (head == null) return;
            int length = 0; boolean authorized = false;
            for (String line : head.split("\r\n")) {
                String lower = line.toLowerCase(Locale.ROOT);
                if (lower.startsWith("content-length:")) length = Integer.parseInt(line.substring(15).strip());
                if (lower.startsWith("authorization:") && line.substring(14).strip().equals("Bearer " + token)) authorized = true;
            }
            if (!authorized || length < 0 || length > 4_000_000) { reply(s, 403, ""); return; }
            byte[] body = new byte[length]; int at = 0; while (at < length) { int n = in.read(body, at, length - at); if (n < 0) break; at += n; }
            String answer = answer(new String(body, 0, at, StandardCharsets.UTF_8));
            reply(s, 200, answer);
        }
        /** One JSON-RPC message's reply ("" for a notification). */
        String answer(String text) {
            JSONObject msg; try { msg = new JSONObject(text); } catch (Exception e) { return error(null, -32700, "parse error"); }
            Object id = msg.opt("id"); String method = msg.optString("method");
            if (id == null) return "";
            try {
                JSONObject result = switch (method) {
                    case "initialize" -> new JSONObject().put("protocolVersion", msg.optJSONObject("params") == null ? "2025-06-18" : msg.optJSONObject("params").optString("protocolVersion", "2025-06-18"))
                        .put("capabilities", new JSONObject().put("tools", new JSONObject())).put("serverInfo", new JSONObject().put("name", "gyeot").put("version", "1"));
                    case "ping" -> new JSONObject();
                    case "tools/list" -> {
                        JSONArray list = new JSONArray(), offered = dev.jun.gyeot.core.RealtimeVoice.tools(tools.declarations());
                        for (int i = 0; i < offered.length(); i++) { JSONObject f = offered.optJSONObject(i);
                            list.put(new JSONObject().put("name", f.optString("name")).put("description", f.optString("description")).put("inputSchema", f.optJSONObject("parameters"))); }
                        yield new JSONObject().put("tools", list);
                    }
                    case "tools/call" -> {
                        JSONObject p = msg.optJSONObject("params"); String name = p == null ? "" : p.optString("name");
                        if (!tools.supports(name)) yield new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", "이 도구는 없어요: " + name))).put("isError", true);
                        if (guard != null) guard.run();
                        // The user's added words first: this call is not run, agy reads them and decides again (AgySteering).
                        if (steering != null && !steerId.isEmpty() && steering.pending()) {
                            JSONArray added = steering.take();
                            if (added.length() > 0) {
                                JSONObject delivery = dev.jun.gyeot.core.AgySteering.answer(added, steerId);
                                if (steering instanceof RoomTurns room && !room.mergeGuidance().isEmpty())
                                    delivery.put("current_tool_instructions", room.mergeGuidance());
                                synchronized (this) {
                                    heard += dev.jun.gyeot.core.AgySteering.users(added);
                                    dev.jun.gyeot.core.WorkSteering.append(addedWords, delivery.optJSONArray("user_messages"));
                                }
                                if (onStage != null) onStage.accept("추가 지시를 Antigravity에 전하는 중");
                                yield new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", delivery.toString()))).put("isError", false);
                            }
                        }
                        if (onStage != null) onStage.accept(WorkTools.stage(name));
                        synchronized (this) {
                            if (closing) throw new java.util.concurrent.CancellationException();
                            used = true;
                            if (!java.util.Set.of("github_list", "github_read", "github_search", "github_get").contains(name)) unsafe = true;
                            busy = true; activity = System.nanoTime();
                        }
                        JSONObject out;
                        try { out = tools.run(name, p.optJSONObject("arguments") == null ? new JSONObject() : p.optJSONObject("arguments")); }
                        finally { activity = System.nanoTime(); busy = false; }
                        yield new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", out == null ? "{}" : out.toString())))
                            .put("isError", out != null && out.has("error"));
                    }
                    default -> null;
                };
                if (result == null) return error(id, -32601, "method not found: " + method);
                return new JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString();
            } catch (Exception e) { return error(id, -32000, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
        }
        private static String error(Object id, int code, String message) {
            try { return new JSONObject().put("jsonrpc", "2.0").put("id", id == null ? JSONObject.NULL : id).put("error", new JSONObject().put("code", code).put("message", message)).toString(); }
            catch (Exception e) { return ""; }
        }
        private static String readHead(InputStream in) throws Exception {
            StringBuilder b = new StringBuilder(); int c, size = 0;
            while ((c = in.read()) >= 0) { b.append((char) c); if (++size > 16_384) return null; if (b.length() >= 4 && b.substring(b.length() - 4).equals("\r\n\r\n")) return b.toString(); }
            return null;
        }
        private static void reply(Socket s, int status, String body) throws Exception {
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            OutputStream out = s.getOutputStream();
            out.write(("HTTP/1.1 " + status + (status == 200 ? " OK" : " Forbidden") + "\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(b); out.flush();
        }
        @Override public synchronized void close() { closing = true; try { server.close(); } catch (Exception ignored) {} }
    }
}
