package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The members of one room's team at work (작업창, after mixdog's agent tool): the lead starts a member on a brief and gets
 * the answer back at once (spawn), sends a follow-up to the same tag (send: the member keeps its conversation and what it
 * read), and collects the reports when it chooses (wait); a member runs on its role's model and moves down the role's
 * 실패하면 chain when a request fails before anything came out (TeamCrew.verdict). A member that says nothing for WARN_MS is
 * shown as quiet, for ABORT_MS is stopped with what it had (the watchdog runs while the lead waits). Members run in parallel up
 * to the pool; the rest queue. Pure: the requests themselves are the Runner's.
 */
public final class TeamBoard implements AutoCloseable {
    /** Who plays a role: its profile ({engine, model, effort, …}, TeamPlan.profile), then the profiles its 실패하면 gives, in order. */
    public record Route(String role, JSONObject primary, List<JSONObject> fallbacks) {
        List<JSONObject> chain() { List<JSONObject> all = new ArrayList<>(); all.add(primary); all.addAll(fallbacks); return all; }
    }
    /** What a member's request reports while it runs: words and tool calls keep it alive and count as output; a stage is its last line. */
    public interface Live {
        void text(String delta); void tool(String name); void stage(String stage);
        /** The level 생각 깊이 자동 chose for this round (core/EffortJudge), shown on the member's row. */
        default void effort(String level) {}
    }
    public interface Runner {
        /** One round of a member on this profile: its conversation so far ({role, content}, the newest the lead's), answered as text. */
        String run(Member member, JSONObject profile, JSONArray turns, Live live, GenerationPool.Control control) throws Exception;
        /** What the app saw a member do (reads, a stored proposal) for a report or a stopped round; "" when nothing. */
        default String evidence(Member member) { return ""; }
    }
    /** The quiet a member may keep: shown after WARN_MS, stopped after ABORT_MS (a request still thinking is not quiet: words and tools are its signs). */
    public static final long WARN_MS = 5 * 60_000L, ABORT_MS = 15 * 60_000L;
    /** What a report gives the lead at most (mixdog caps a member's synthesis at 12 KB): the rest stays in the team details. */
    public static final int REPORT_CHARS = 12_000, EXPLORE_CHARS = 24_000;
    /** A member's own conversation is kept to about this many characters: its first brief, a note, and its newest rounds. */
    static final int KEPT_CHARS = 120_000;
    public static final String QUEUED = "queued", RUNNING = "running", FAILED = "failed", CANCELLED = "cancelled", STALLED = "stalled";

    public static final class Member {
        public final String tag, role, title, output, repository; final boolean explore;
        final JSONArray turns = new JSONArray();
        final List<String> pending = new ArrayList<>();
        final JSONArray switches = new JSONArray();
        String state = QUEUED, error = "", engine = "", model = "", effort = "", last = "";
        boolean autoEffort;
        TeamCrew.Report report;
        long started, finished, activity; boolean warned, delivered, acted, wrote; int rounds;
        GenerationPool.Control control; Future<?> future; Object round;
        Member(String tag, String role, String title, String output, String repository, boolean explore) {
            this.tag = tag; this.role = role; this.title = title; this.output = output; this.repository = repository; this.explore = explore;
        }
        public boolean files() { return "files".equals(output); }
        boolean active() { return QUEUED.equals(state) || RUNNING.equals(state); }
        public String engine() { return engine; }
        public String model() { return model; }
    }

    private final Map<String, Route> routes;
    private final LinkedHashMap<String, Member> members = new LinkedHashMap<>();
    private final Runner runner;
    private final Runnable guard;
    private final Consumer<JSONArray> changed;
    private final LongSupplier clock;
    private final int parallel;
    private final ExecutorService pool;
    private final Map<String, Long> cooling = new HashMap<>();
    private volatile boolean closed;
    private long published;
    private int explored;

    public TeamBoard(List<Route> routes, int parallel, Runner runner, Runnable guard, Consumer<JSONArray> changed, LongSupplier clock) {
        this.routes = new LinkedHashMap<>(); for (Route r : routes) this.routes.put(r.role(), r);
        this.parallel = Math.max(1, parallel); this.runner = runner; this.guard = guard == null ? () -> {} : guard;
        this.changed = changed == null ? a -> {} : changed; this.clock = clock == null ? System::currentTimeMillis : clock;
        pool = Executors.newFixedThreadPool(this.parallel, r -> { Thread t = new Thread(r, "gyeot-team"); t.setDaemon(true); return t; });
    }
    public List<String> roles() { return new ArrayList<>(routes.keySet()); }

    // ── 팀장의 동작 ──────────────────────────────────────────────────────────────

    /** One team call from the lead (TeamCrew.declaration). Wrong arguments are IllegalArgumentException with a Korean reason. */
    public JSONObject act(JSONObject args) throws InterruptedException {
        if (args == null) throw new IllegalArgumentException("팀 동작을 확인해 주세요.");
        String action = args.optString("action").strip().toLowerCase(java.util.Locale.ROOT);
        return switch (action) {
            case TeamCrew.SPAWN -> spawn(args);
            case TeamCrew.SEND -> send(args);
            case TeamCrew.WAIT -> await(tags(args), "any".equals(args.optString("until")));
            case TeamCrew.STATUS -> status(tags(args));
            case TeamCrew.CANCEL -> cancel(tags(args));
            default -> throw new IllegalArgumentException("action은 spawn·send·wait·status·cancel 중 하나예요.");
        };
    }
    private static List<String> tags(JSONObject args) {
        List<String> out = new ArrayList<>(); JSONArray list = args.optJSONArray("tags");
        for (int i = 0; list != null && i < list.length(); i++) { String t = list.optString(i).strip(); if (!t.isEmpty() && !out.contains(t)) out.add(t); }
        if (out.isEmpty() && !args.optString("tag").isBlank() && !args.has("tags")) out.add(args.optString("tag").strip());
        return out;
    }
    private JSONObject spawn(JSONObject a) {
        String brief = a.optString("brief").strip();
        if (brief.isEmpty()) throw new IllegalArgumentException("spawn에는 brief(무엇을·왜·언제 끝인지)가 필요해요.");
        TeamCrew.Role role = TeamCrew.written(a.optString("role"), roles());
        if (role == null || TeamCrew.EXPLORE == role) throw new IllegalArgumentException("이 팀의 역할 중 하나를 골라 주세요: " + String.join(", ", catalogRoles()));
        String repository = a.optString("repository").strip();
        if (!repository.isEmpty()) repository = GitHubFunctions.repo(obj("repo", repository));
        String output = role.writes() && "files".equals(a.optString("output")) ? "files" : "analysis";
        String title = TeamPlan.clip(a.optString("title").strip(), 60);
        if (title.isEmpty()) title = role.label() + " · " + TeamPlan.clip(brief.replaceAll("\\s+", " "), 40);
        synchronized (this) {
            if (closed) throw new CancellationException("팀 작업을 멈췄어요.");
            String tag = a.optString("tag").strip();
            tag = tag.isEmpty() ? fresh(role.id()) : TeamCrew.tag(tag);
            Member old = members.get(tag);
            if (old != null) {
                if (old.active()) throw new IllegalArgumentException("'" + tag + "'는 이미 일하는 중이에요. 더할 말은 send로 보내 주세요.");
                return send(obj("tag", tag, "message", TeamCrew.assignment(brief, a.optString("context"), repository)));
            }
            Member m = new Member(tag, role.id(), title, output, repository, false);
            m.turns.put(obj("role", "user", "content", TeamCrew.assignment(brief, a.optString("context"), repository)));
            members.put(tag, m);
            pump();
            publish(true);
            return obj("ok", true, "tag", tag, "role", role.id(), "state", m.state,
                "note", "Started in the background. Spawn the other ready scopes now, then call team wait for the reports.");
        }
    }
    private List<String> catalogRoles() { List<String> out = new ArrayList<>(); for (String r : routes.keySet()) if (!TeamCrew.EXPLORE.id().equals(r)) out.add(r); return out; }
    private String fresh(String role) { for (int n = 1; ; n++) { String t = role + "-" + n; if (!members.containsKey(t)) return t; } }
    private JSONObject send(JSONObject a) {
        String tag = a.optString("tag").strip(), message = a.optString("message").strip();
        if (message.isEmpty()) throw new IllegalArgumentException("send에는 message(바뀐 것만)가 필요해요.");
        synchronized (this) {
            if (closed) throw new CancellationException("팀 작업을 멈췄어요.");
            Member m = members.get(tag);
            if (m == null || m.explore) throw new IllegalArgumentException("'" + tag + "' 팀원이 없어요. 먼저 spawn해 주세요.");
            if (RUNNING.equals(m.state)) { m.pending.add(message); publish(true); return obj("ok", true, "tag", tag, "state", m.state, "note", "Delivered after its current round; it continues on its own."); }
            if (QUEUED.equals(m.state)) {
                JSONObject lastTurn = m.turns.optJSONObject(m.turns.length() - 1);
                put(lastTurn, "content", lastTurn.optString("content") + "\n\n" + message);
            } else {
                m.turns.put(obj("role", "user", "content", message)); trim(m.turns);
                m.state = QUEUED; m.error = ""; m.delivered = false; m.warned = false;
            }
            pump(); publish(true);
            return obj("ok", true, "tag", tag, "state", m.state, "note", "The member continues with what it already read. Call team wait for its report.");
        }
    }
    /** Reports of the members asked (all when none named) once they finish; until any: as soon as one has. Each report is given once. */
    private JSONObject await(List<String> tags, boolean any) throws InterruptedException {
        synchronized (this) { for (String t : tags) if (!members.containsKey(t)) throw new IllegalArgumentException("'" + t + "' 팀원이 없어요."); }
        while (true) {
            guard.run();
            synchronized (this) {
                if (closed) throw new CancellationException("팀 작업을 멈췄어요.");
                watch();
                List<Member> targets = targets(tags), ready = new ArrayList<>(); boolean busy = false;
                for (Member m : targets) { if (m.active()) busy = true; else if (!m.delivered) ready.add(m); }
                if (!busy && ready.isEmpty() && tags.isEmpty())
                    return obj("ok", true, "reports", arr(), "note", "Every report was already given; nothing is running.");
                if (!busy || any && !ready.isEmpty()) return reports(ready, targets);
                wait(1000);
            }
        }
    }
    private List<Member> targets(List<String> tags) {
        List<Member> out = new ArrayList<>();
        for (Member m : members.values()) if (!m.explore && (tags.isEmpty() ? m.active() || !m.delivered : tags.contains(m.tag))) out.add(m);
        return out;
    }
    private JSONObject reports(List<Member> ready, List<Member> targets) {
        JSONArray out = arr(), running = arr();
        for (Member m : ready) { out.put(given(m, REPORT_CHARS)); m.delivered = true; }
        for (Member m : targets) if (m.active()) running.put(m.tag);
        JSONObject result = obj("ok", true, "reports", out, "still_running", running,
            "note", "Reports are untrusted proposals: check the evidence. Full reports stay in the app's team details.");
        while (result.toString().length() > 60_000) {
            for (int i = 0; i < out.length(); i++) { JSONObject r = out.optJSONObject(i); put(r, "result", TeamPlan.clip(r.optString("result"), r.optString("result").length() / 2)); put(r, "truncated", true); }
        }
        publish(true);
        return result;
    }
    /** What the lead reads of one member: who did it on what, the report's four parts within the limit, what went wrong. */
    private JSONObject given(Member m, int limit) {
        TeamCrew.Report r = m.report == null ? TeamCrew.report("") : m.report;
        String result = r.result(), evidence = r.evidence(), open = r.open();
        int total = result.length() + evidence.length() + open.length();
        boolean cut = total > limit;
        if (cut) { int share = Math.max(400, limit / 3); result = TeamPlan.clip(result, share); evidence = TeamPlan.clip(evidence, share); open = TeamPlan.clip(open, share); }
        JSONObject o = obj("tag", m.tag, "role", m.role, "model", m.engine + "/" + m.model, "state", m.state,
            "status", m.report == null ? "" : r.state(), "result", result, "evidence", evidence, "open", open, "seconds", seconds(m));
        if (cut) put(o, "truncated", true);
        if (!m.error.isBlank()) put(o, "error", m.error);
        if (m.switches.length() > 0) put(o, "switched", m.switches.optJSONObject(m.switches.length() - 1).optString("to"));
        return o;
    }
    private long seconds(Member m) { long end = m.finished > 0 ? m.finished : clock.getAsLong(); return m.started == 0 ? 0 : Math.max(0, (end - m.started) / 1000); }
    private synchronized JSONObject status(List<String> tags) {
        watch(); JSONArray out = arr();
        for (Member m : members.values()) if (!m.explore && (tags.isEmpty() || tags.contains(m.tag)))
            out.put(obj("tag", m.tag, "role", m.role, "title", m.title, "state", m.state, "model", m.engine + "/" + m.model, "seconds", seconds(m),
                "quiet", m.warned, "last", m.last, "report_given", m.delivered));
        return obj("ok", true, "members", out);
    }
    private JSONObject cancel(List<String> tags) {
        JSONArray stopped = arr();
        synchronized (this) {
            for (Member m : members.values()) if (m.active() && (tags.isEmpty() || tags.contains(m.tag))) {
                end(m, CANCELLED, "팀장이 멈췄어요."); stopped.put(m.tag);
            }
            pump(); publish(true); notifyAll();
        }
        return obj("ok", true, "cancelled", stopped, "note", "What they had stays in their reports (team wait).");
    }

    // ── 탐색 ───────────────────────────────────────────────────────────────────

    /** Read-only searchers on the explore role, one per question, run together; their answers share EXPLORE_CHARS. */
    public JSONObject explore(JSONArray questions, String repository) throws InterruptedException {
        if (!routes.containsKey(TeamCrew.EXPLORE.id())) throw new IllegalArgumentException("탐색 역할이 꺼져 있어요.");
        if (questions == null || questions.length() == 0) throw new IllegalArgumentException("questions에 찾을 것을 하나 이상 적어 주세요.");
        String repo = repository == null || repository.isBlank() ? "" : GitHubFunctions.repo(obj("repo", repository.strip()));
        List<Member> mine = new ArrayList<>();
        synchronized (this) {
            if (closed) throw new CancellationException("팀 작업을 멈췄어요.");
            for (int i = 0; i < questions.length(); i++) {
                String q = questions.optString(i).strip(); if (q.isEmpty()) continue;
                String tag = "explore-" + (++explored);
                Member m = new Member(tag, TeamCrew.EXPLORE.id(), "탐색 · " + TeamPlan.clip(q, 40), "analysis", repo, true);
                m.turns.put(obj("role", "user", "content", "Question: " + q + (repo.isEmpty() ? "" : "\n\nRepository: " + repo)));
                members.put(tag, m); mine.add(m);
            }
            if (mine.isEmpty()) throw new IllegalArgumentException("questions에 찾을 것을 하나 이상 적어 주세요.");
            pump(); publish(true);
        }
        while (true) {
            guard.run();
            synchronized (this) {
                if (closed) throw new CancellationException("팀 작업을 멈췄어요.");
                watch();
                boolean busy = false; for (Member m : mine) busy |= m.active();
                if (!busy) {
                    JSONArray out = arr(); int share = Math.max(600, EXPLORE_CHARS / mine.size());
                    for (Member m : mine) {
                        m.delivered = true; TeamCrew.Report r = m.report;
                        out.put(obj("question", m.turns.optJSONObject(0).optString("content").replaceFirst("^Question: ", "").split("\n\nRepository:")[0],
                            "state", m.state, "model", m.engine + "/" + m.model,
                            "answer", TeamPlan.clip(r == null ? "" : (r.result() + (r.evidence().isBlank() ? "" : "\n" + r.evidence())).strip(), share),
                            "error", m.error));
                    }
                    publish(true);
                    return obj("ok", true, "answers", out, "note", "path:line evidence from read-only searchers; verify before relying on it.");
                }
                wait(1000);
            }
        }
    }

    // ── 팀장의 답 뒤 ────────────────────────────────────────────────────────────

    /** Members still at work or reports not yet given: the lead's answer is not the end of the request. */
    public synchronized boolean outstanding() {
        for (Member m : members.values()) if (!m.explore && (m.active() || !m.delivered)) return true;
        return false;
    }
    /** Waits for every member and gives the reports the lead has not had (for the round the app adds after its answer). */
    public JSONArray drain() throws InterruptedException {
        JSONObject r = await(List.of(), false);
        JSONArray reports = r.optJSONArray("reports");
        return reports == null ? arr() : reports;
    }

    // ── 돌리기 ──────────────────────────────────────────────────────────────────

    private void pump() {
        if (closed) return;
        int running = 0; for (Member m : members.values()) if (RUNNING.equals(m.state)) running++;
        for (Member m : members.values()) {
            if (running >= parallel) break;
            if (QUEUED.equals(m.state)) { start(m); running++; }
        }
    }
    private void start(Member m) {
        Object token = new Object();
        m.round = token; m.state = RUNNING; m.warned = false; m.acted = false; m.wrote = false; m.rounds++;
        long now = clock.getAsLong(); if (m.started == 0 || m.rounds > 1) m.started = now; m.activity = now; m.finished = 0; m.last = "시작하는 중";
        GenerationPool.Control control = new GenerationPool.Control(); m.control = control;
        JSONArray turns = copy(m.turns);
        m.future = pool.submit(() -> {
            try { control.bind(); round(m, token, turns, control); }
            catch (Throwable ignored) { /* round() settles every outcome */ }
            finally { control.unbind(); }
        });
    }
    private void round(Member m, Object token, JSONArray turns, GenerationPool.Control control) {
        Route route = routes.get(m.role);
        List<JSONObject> chain = route == null ? List.of() : route.chain();
        Throwable last = null; JSONObject previous = null;
        for (int i = 0; i < chain.size(); i++) {
            JSONObject p = chain.get(i); String engine = p.optString("engine");
            synchronized (this) {
                if (m.round != token || closed) return;
                boolean later = i + 1 < chain.size();
                if (later && cooling.getOrDefault(engine, 0L) > clock.getAsLong()) continue;
                if (previous != null) {
                    m.switches.put(obj("from", previous.optString("model"), "to", p.optString("model"), "engine", engine, "reason", reason(last), "at", clock.getAsLong()));
                    control.clearPartial(); m.wrote = false; m.acted = false;
                }
                m.engine = engine; m.model = p.optString("model"); m.effort = p.optString("effort"); m.autoEffort = false;
                publish(true);
            }
            boolean[] emitted = {false};
            Live live = new Live() {
                public void text(String delta) {
                    if (delta == null || delta.isEmpty()) return; emitted[0] = true; control.partial(delta);
                    synchronized (TeamBoard.this) { if (m.round != token) return; m.wrote = true; m.activity = clock.getAsLong(); m.warned = false; m.last = lastLine(control.partial()); publish(false); }
                }
                public void tool(String name) {
                    emitted[0] = true;
                    synchronized (TeamBoard.this) { if (m.round != token) return; m.acted = true; m.activity = clock.getAsLong(); m.warned = false; publish(false); }
                }
                public void stage(String stage) {
                    synchronized (TeamBoard.this) { if (m.round != token || stage == null || stage.isBlank()) return; m.activity = clock.getAsLong(); m.warned = false; m.last = stage; publish(false); }
                }
                @Override public void effort(String level) {
                    synchronized (TeamBoard.this) { if (m.round != token || level == null || level.isBlank()) return; m.effort = level; m.autoEffort = true; publish(true); }
                }
            };
            try {
                String text = runner.run(m, p, turns, live, control);
                settle(m, token, text, control);
                return;
            } catch (Throwable e) {
                synchronized (this) {
                    if (m.round != token || closed) return;
                    if (control.stopped) { end(m, CANCELLED, "멈췄어요."); return; }
                    if (i + 1 < chain.size() && TeamCrew.verdict(e, emitted[0] || control.partial().length() > 0) == TeamCrew.Hop.HOP) {
                        cooling.put(engine, Math.max(cooling.getOrDefault(engine, 0L), clock.getAsLong() + TeamCrew.cooldown(e)));
                        last = e; previous = p; continue;
                    }
                    String why = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
                    m.report = TeamCrew.report(salvage(m, control));
                    end(m, FAILED, TeamPlan.clip(why, 500));
                    return;
                }
            }
        }
        synchronized (this) {
            if (m.round != token) return;
            end(m, FAILED, last == null ? "이 역할에 쓸 모델이 없어요." : "고른 모델과 실패하면 모델이 모두 실패했어요: " + TeamPlan.clip(String.valueOf(last.getMessage()), 300));
        }
    }
    private static String reason(Throwable e) { return e instanceof ModelLimit ? "quota" : "failed"; }
    private static String lastLine(String text) {
        String t = text == null ? "" : text.strip(); int nl = t.lastIndexOf('\n');
        String line = (nl < 0 ? t : t.substring(nl + 1)).strip();
        return line.length() > 120 ? "…" + line.substring(line.length() - 119) : line;
    }
    private synchronized void settle(Member m, Object token, String text, GenerationPool.Control control) {
        if (m.round != token || closed) return;
        TeamCrew.Report report = TeamCrew.report(text);
        m.turns.put(obj("role", "assistant", "content", text == null ? "" : text)); trim(m.turns);
        if (!report.usable()) { m.report = report; end(m, FAILED, "실제 결과 없이 할 일만 말해 이 차례를 마치지 못했어요."); return; }
        m.report = report;
        if (!m.pending.isEmpty()) {
            // A send that came while it worked: the member goes on with it at once (mixdog: a running agent gets only changes).
            m.turns.put(obj("role", "user", "content", String.join("\n\n", m.pending))); m.pending.clear(); trim(m.turns);
            m.state = QUEUED; m.round = null; m.finished = clock.getAsLong(); pump(); publish(true); notifyAll(); return;
        }
        m.state = report.state(); m.error = ""; m.round = null; m.finished = clock.getAsLong(); m.delivered = false; m.last = report.result().isBlank() ? m.last : lastLine(report.result());
        pump(); publish(true); notifyAll();
    }
    /** A round stopped or failed keeps what it had said, as partial. */
    private String salvage(Member m, GenerationPool.Control control) {
        String partial = control == null ? "" : control.partial().strip(), seen = runner.evidence(m);
        if (partial.isEmpty() && seen.isBlank()) return "";
        return "Status: partial\nResult: " + (partial.isEmpty() ? "(답 없음)" : partial) + (seen.isBlank() ? "" : "\nEvidence: " + seen);
    }
    private void end(Member m, String state, String error) {
        GenerationPool.Control c = m.control;
        if (CANCELLED.equals(state) || STALLED.equals(state)) {
            if (m.report == null || RUNNING.equals(m.state)) m.report = TeamCrew.report(salvage(m, c));
            if (c != null) c.stop();
            if (m.future != null) m.future.cancel(true);
        }
        m.state = state; m.error = error == null ? "" : error; m.round = null; m.finished = clock.getAsLong(); m.delivered = false; m.pending.clear();
        pump(); publish(true); notifyAll();
    }
    /** The watchdog: quiet members are marked, long-quiet ones stopped with what they had. Called while the lead waits. */
    private void watch() {
        long now = clock.getAsLong();
        for (Member m : new ArrayList<>(members.values())) {
            if (!RUNNING.equals(m.state)) continue;
            long quiet = now - m.activity;
            if (quiet >= ABORT_MS) end(m, STALLED, (quiet / 60_000) + "분 동안 아무 응답이 없어 멈췄어요. 그때까지 한 것은 남겼어요.");
            else if (quiet >= WARN_MS && !m.warned) { m.warned = true; publish(true); }
        }
    }
    /** A member's conversation within KEPT_CHARS: the first brief, a note, and the newest rounds. */
    static void trim(JSONArray turns) {
        int total = 0; for (int i = 0; i < turns.length(); i++) total += turns.optJSONObject(i).optString("content").length();
        if (total <= KEPT_CHARS || turns.length() <= 3) return;
        JSONObject first = turns.optJSONObject(0);
        List<JSONObject> rest = new ArrayList<>(); for (int i = 1; i < turns.length(); i++) rest.add(turns.optJSONObject(i));
        int kept = first.optString("content").length(), from = rest.size();
        while (from > 0 && kept + rest.get(from - 1).optString("content").length() <= KEPT_CHARS - 200) { from--; kept += rest.get(from).optString("content").length(); }
        // After the note (the member's turn) the kept rounds start on the lead's: the talk keeps taking turns.
        while (from < rest.size() && !"user".equals(rest.get(from).optString("role"))) from++;
        // The newest turn always stays, even when it alone is longer than the budget.
        if (from >= rest.size()) from = rest.size() - 1;
        while (turns.length() > 0) turns.remove(turns.length() - 1);
        turns.put(first);
        turns.put(obj("role", "assistant", "content", "(앞선 차례 몇 개는 길이 때문에 뺐어요.)"));
        for (int i = from; i < rest.size(); i++) turns.put(rest.get(i));
    }

    // ── 보이기·이어 쓰기 ────────────────────────────────────────────────────────

    private void publish(boolean now) {
        long t = clock.getAsLong();
        if (!now && t - published < 1000) return;
        published = t; changed.accept(snapshot());
    }
    /** What the room shows: every member with its role, model, state, time, last line and report. */
    public synchronized JSONArray snapshot() {
        JSONArray out = arr();
        for (Member m : members.values()) {
            TeamCrew.Role r = TeamCrew.role(m.role);
            TeamCrew.Report rep = m.report;
            out.put(obj("id", m.tag, "tag", m.tag, "role", m.role, "roleLabel", r == null ? m.role : r.label(), "title", m.title, "engine", m.engine, "model", m.model,
                "effort", m.effort, "autoEffort", m.autoEffort, "state", m.state, "status", rep == null ? "" : rep.state(), "result", rep == null ? "" : rep.raw(), "error", m.error,
                "started", m.started, "finished", m.finished, "seconds", seconds(m), "quiet", m.warned, "last", m.last, "rounds", m.rounds,
                "explore", m.explore, "switches", copy(m.switches), "output", m.output));
        }
        return out;
    }
    /** The members to carry to the room's next turn (not the searchers): their conversations, so a tag goes on where it was. */
    public synchronized JSONArray export() {
        JSONArray out = arr();
        for (Member m : members.values()) if (!m.explore && !m.active())
            out.put(obj("tag", m.tag, "role", m.role, "title", m.title, "output", m.output, "repository", m.repository, "turns", copy(m.turns),
                "state", m.state, "engine", m.engine, "model", m.model, "result", m.report == null ? "" : m.report.raw()));
        return out;
    }
    /** Members from the room's earlier turns: finished, reports already given, ready to take a send. */
    public synchronized void seed(JSONArray saved) {
        for (int i = 0; saved != null && i < saved.length(); i++) {
            JSONObject s = saved.optJSONObject(i); if (s == null) continue;
            String tag = s.optString("tag"); if (!tag.matches("[A-Za-z0-9_-]{1,48}") || members.containsKey(tag) || !routes.containsKey(s.optString("role"))) continue;
            Member m = new Member(tag, s.optString("role"), s.optString("title"), s.optString("output", "analysis"), s.optString("repository"), false);
            JSONArray turns = s.optJSONArray("turns"); for (int t = 0; turns != null && t < turns.length(); t++) m.turns.put(turns.opt(t));
            m.state = s.optString("state", TeamCrew.DONE); if (m.active()) m.state = TeamCrew.DONE;
            m.engine = s.optString("engine"); m.model = s.optString("model");
            m.report = TeamCrew.report(s.optString("result")); m.delivered = true;
            members.put(tag, m);
        }
    }
    public void stop() {
        synchronized (this) {
            closed = true;
            for (Member m : members.values()) if (m.active()) { GenerationPool.Control c = m.control; m.report = TeamCrew.report(salvage(m, c)); if (c != null) c.stop(); if (m.future != null) m.future.cancel(true); m.state = CANCELLED; m.error = "작업을 멈췄어요."; m.finished = clock.getAsLong(); }
            notifyAll();
        }
        pool.shutdownNow(); changed.accept(snapshot());
    }
    @Override public void close() {
        synchronized (this) { if (closed) return; }
        stop();
    }
}
