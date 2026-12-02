package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.AgentLive;
import dev.jun.gyeot.core.AgentMerge;
import dev.jun.gyeot.core.AgentPresets;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.MainRequest;
import dev.jun.gyeot.core.WorkBook;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 에이전트 바로가기's runs (core/AgentPresets: the home screen's 에이전트 satellite, "증시 뉴스"). Its sheet's 찾기 runs its preset on the
 * app's own thread, never the main one, as one of 퍼레's jobs (BuddyJobs.AGENT): the small line under the search with 중지,
 * which says what the AI does as it goes ("● 증시 뉴스 · 웹 2번 · X 3번 검색 0:42", core/AgentLive) and opens the live sheet
 * (AgentActivity: the answer as it is written), the passing word when it ends ("증시 뉴스 찾았어! 눌러 봐"), "어떻게 돼 가?".
 * Its result, the last one of each preset, is kept in the home screen's prefs (RUNS) and AgentActivity shows it: the answer
 * with its sources as links, or what failed and when. A run always ends (준, 2026-11-30: "에이전트 눌러도 검색중이라고만 뜨고
 * 뉴스는 안 떠"): whatever it throws, an Error too, ends its job with what failed; one the app's end cut short (LIVE_RUNS) is
 * told as soon as the app is back (recover: its line and passing word on the home screen, its sheet). Ended while neither the
 * home screen nor its sheet is in front: a notification opens it. An AI that is not connected is said at once, its tap the
 * connection's settings page (never a dead end); the connection's page is offered only for a failure connecting fixes. The
 * presets are kept there too (PRESETS); every read and write of them is off the main thread.
 */
final class AgentRunner {
    private AgentRunner() {}
    static final String PRESETS = "agents", RUNS = "agentRuns";
    /** The runs going on, by preset id → when each started: one still there when the app is back was cut short (recover). */
    static final String LIVE_RUNS = "agentLive";
    /** Tests put their own Grok session here (null: the app's own, store.grok). */
    static volatile GrokWorkClient.Session grok;
    /** A preset's run that goes on: its job (a second tap opens it instead of searching twice) and what its AI does now. */
    record Live(BuddyJobs.Job job, AgentLive state) {}
    private static final Map<String, Live> LIVE = new ConcurrentHashMap<>();
    private static final ExecutorService RUN = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "gyeot-agent"); t.setDaemon(true); return t; });

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(HomeActivity.PREFS, Context.MODE_PRIVATE); }
    /** The presets (the defaults until the user changed them). Blocking: off the main thread. */
    static List<AgentPresets.Preset> presets(Context c) { return AgentPresets.parse(prefs(c).getString(PRESETS, "")); }
    /** Keeps the presets. Off the main thread. */
    static void save(Context c, List<AgentPresets.Preset> list) { prefs(c).edit().putString(PRESETS, AgentPresets.json(list)).apply(); }
    /**
     * A preset's last result ({id, name, engine, ok, text, sources, note, error, fix, started, at, cutoff, hours}), or null;
     * with cut (when it started) when a run after it was cut short by the app's end and never came back (recover). Blocking.
     */
    static JSONObject result(Context c, String id) {
        recover(c);
        try { JSONObject all = new JSONObject(prefs(c).getString(RUNS, "{}")); return all.optJSONObject(id == null ? "" : id); }
        catch (Exception unreadable) { return null; }
    }
    private static synchronized void keep(Context c, JSONObject run) {
        JSONObject all;
        try { all = new JSONObject(prefs(c).getString(RUNS, "{}")); } catch (Exception unreadable) { all = obj(); }
        String own = run.optString("id");
        // A failed run keeps the result before it to read and copy ("last"; review: a failed 다시 찾기 wiped the news one could
        // read a minute before). A stopped run keeps the result as it was; a cut one is a copy that carries its own.
        JSONObject before = all.optJSONObject(own);
        if (!run.optBoolean("ok") && !run.has("last") && before != null) {
            JSONObject last = before.optBoolean("ok") ? before : before.optJSONObject("last");
            if (last != null && !last.optString("text").isBlank())
            {
                JSONObject copy = obj("text", last.optString("text"), "at", last.optLong("at"), "started", last.optLong("started", last.optLong("at")), "by", last.optString("by"));
                // What it was asked and its sources too: a good run after this one merges with it (review).
                if (last.has("sources")) put(copy, "sources", last.opt("sources"));
                if (last.has("asked")) put(copy, "asked", last.optString("asked"));
                put(run, "last", copy);
            }
        }
        put(all, own, run);
        // Only the presets there are: a removed one's result goes with it, but never the one kept now (a preset removed while
        // it ran: its job, word and notification open this result, which shows under its kept name).
        java.util.Set<String> ids = new java.util.HashSet<>(); for (AgentPresets.Preset p : presets(c)) ids.add(p.id());
        ids.add(own);
        JSONArray names = all.names();
        for (int i = 0; names != null && i < names.length(); i++) if (!ids.contains(names.optString(i))) all.remove(names.optString(i));
        prefs(c).edit().putString(RUNS, all.toString()).apply();
    }
    /**
     * A run that found something is kept merged with the result before it while that is still in the preset's window (준,
     * 2026-12-02: "기존에 찾았던게 다시 찾기 한 시점부터 24시간 내면 남겨줘", core/AgentMerge): its text the merged list, how many
     * are new and kept (fresh, carried), and the sources of the kept items after its own. No window, or nothing before still in
     * it: kept as it came. Blocking.
     */
    private static synchronized void keepFound(Context c, JSONObject run) {
        int hours = run.optInt("hours");
        JSONObject before = hours > 0 ? kept(c, run.optString("id")) : null;
        JSONObject prev = before == null ? null : before.optBoolean("ok") ? before : before.optJSONObject("last");
        // Only what the same request found (review: a preset edited to another topic keeps its id; the old topic's news is not
        // this one's). A result kept before the request was written down is taken as this one's.
        if (prev != null && prev.has("asked") && !prev.optString("asked").equals(run.optString("asked"))) prev = null;
        if (prev != null && !prev.optString("text").isBlank()) {
            try {
                AgentMerge.Result m = AgentMerge.merge(run.optString("text"), run.optLong("started"), prev.optString("text"),
                    prev.optLong("started", prev.optLong("at")), hours);
                if (m.carried() > 0) {
                    JSONArray sources = arr(), mine = run.optJSONArray("sources"), theirs = prev.optJSONArray("sources");
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (int i = 0; mine != null && i < mine.length(); i++) {
                        JSONObject s = mine.optJSONObject(i); if (s != null) seen.add(s.optString("uri"));
                        sources.put(mine.opt(i));
                    }
                    for (int i = 0; theirs != null && i < theirs.length(); i++) {
                        JSONObject s = theirs.optJSONObject(i);
                        if (s != null && m.carriedUrls().contains(s.optString("uri")) && seen.add(s.optString("uri"))) sources.put(s);
                    }
                    put(run, "text", m.text()); put(run, "fresh", m.fresh()); put(run, "carried", m.carried()); put(run, "sources", sources);
                }
            } catch (RuntimeException unmerged) {
                // A merge that went wrong never turns a good search into a failure (review): the new answer as it came.
            }
        }
        keep(c, run);
    }
    /** What a preset asks (its instruction, or its name when it has none, as AgentPresets.instructions reads it). */
    static String asked(AgentPresets.Preset p) { return p.instruction().isEmpty() ? p.name() : p.instruction(); }
    /** A new run of it starts: the word that one before was cut short goes (a result with nothing else goes with it). */
    private static synchronized void uncut(Context c, String id) {
        JSONObject all;
        try { all = new JSONObject(prefs(c).getString(RUNS, "{}")); } catch (Exception unreadable) { return; }
        JSONObject run = all.optJSONObject(id);
        if (run == null || !run.has("cut")) return;
        if (run.has("at")) run.remove("cut"); else all.remove(id);
        prefs(c).edit().putString(RUNS, all.toString()).apply();
    }
    /**
     * Runs the app's end cut short, told once the app is back (준: "검색중이라고만 뜨고 뉴스는 안 떠": a run that vanished with
     * the app must never look like nothing happened): each mark left in LIVE_RUNS by a run not in this process is moved to its
     * result as cut (its last result kept under it, its sheet says so) and becomes an ended job, its line and passing word on
     * the home screen ("증시 뉴스는 막혔어. 15:04에 시작한 찾기가 앱이 닫혀서 끝나지 못했어요…") a tap from its sheet. A run of
     * this process always has its LIVE entry while its mark is there (put before marking, unmarked before it goes). Read
     * whenever a result is (the home screen's page, a tap, a sheet). Blocking: off the main thread.
     */
    static void recover(Context context) {
        Context c = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        List<Object[]> cutShort = new java.util.ArrayList<>();
        synchronized (AgentRunner.class) {
            JSONObject marks;
            try { marks = new JSONObject(prefs(c).getString(LIVE_RUNS, "{}")); } catch (Exception unreadable) { marks = obj(); }
            if (marks.length() == 0) return;
            List<AgentPresets.Preset> presets = presets(c);
            JSONArray names = marks.names(); boolean changed = false;
            for (int i = 0; names != null && i < names.length(); i++) {
                String id = names.optString(i); long started = marks.optLong(id);
                // Its LIVE entry was put before its mark (a lock on this class between), so a mark seen here shows its entry too.
                if (LIVE.containsKey(id)) continue;
                marks.remove(id); changed = true;
                AgentPresets.Preset p = AgentPresets.find(presets, id);
                if (p == null || started <= 0) continue;
                JSONObject run = kept(c, id);
                JSONObject cut;
                try { cut = run == null ? obj("id", id, "name", p.name(), "engine", p.engine(), "hours", p.hours()) : new JSONObject(run.toString()); }
                catch (Exception copy) { cut = obj("id", id, "name", p.name(), "engine", p.engine(), "hours", p.hours()); }
                put(cut, "cut", started);
                keep(c, cut);
                cutShort.add(new Object[]{p, started});
            }
            if (changed) prefs(c).edit().putString(LIVE_RUNS, marks.toString()).apply();
        }
        long now = System.currentTimeMillis();
        for (Object[] t : cutShort) {
            AgentPresets.Preset p = (AgentPresets.Preset) t[0]; long started = (Long) t[1];
            BuddyJobs.Job job = BuddyJobs.start(BuddyJobs.AGENT, p.name(), p.instruction(), started);
            BuddyJobs.opens(job, "agent:" + p.id());
            BuddyJobs.end(job, BuddyJobs.State.FAILED, clock(started, now) + "에 시작한 찾기가 앱이 닫혀서 끝나지 못했어요. 눌러서 다시 찾아 줘.", now);
        }
    }
    /** The kept result alone, as it is (recover's own read). */
    private static JSONObject kept(Context c, String id) {
        try { return new JSONObject(prefs(c).getString(RUNS, "{}")).optJSONObject(id); } catch (Exception unreadable) { return null; }
    }
    /** "15:04" today (KST), "11월 29일 15:04" another day. */
    static String clock(long at, long now) {
        String a = AgentPresets.kst(at), n = AgentPresets.kst(now);
        if (a.substring(0, 10).equals(n.substring(0, 10))) return a.substring(11, 16);
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(at).atZone(AgentPresets.KST);
        return t.getMonthValue() + "월 " + t.getDayOfMonth() + "일 " + a.substring(11, 16);
    }
    /** The run that started then starts (on) or is over: kept so that one the app's end cut short is said as such. */
    private static synchronized void marked(Context c, String id, long started, boolean on) {
        JSONObject all;
        try { all = new JSONObject(prefs(c).getString(LIVE_RUNS, "{}")); } catch (Exception unreadable) { all = obj(); }
        if (on) put(all, id, started); else if (all.optLong(id) == started) all.remove(id); else return;
        prefs(c).edit().putString(LIVE_RUNS, all.toString()).apply();
    }

    /** The preset's run while it goes, its job and what its AI does as one (read together: never one of a run that just ended), or null. */
    /** The presets whose runs go on now (RunningWork: an update waits for them, and resumes one it cut). */
    static java.util.Set<String> liveIds() { return java.util.Set.copyOf(LIVE.keySet()); }
    /**
     * The cut run's mark is taken without telling it as cut (RunningWork starts it again after an update and says so itself:
     * else recover would add "앱이 닫혀서 끝나지 못했어요" next to the new run). Blocking.
     */
    static synchronized void forgetCut(Context c, String id) {
        if (LIVE.containsKey(id)) return;
        JSONObject all;
        try { all = new JSONObject(prefs(c.getApplicationContext()).getString(LIVE_RUNS, "{}")); } catch (Exception unreadable) { return; }
        if (all.remove(id) != null) prefs(c.getApplicationContext()).edit().putString(LIVE_RUNS, all.toString()).apply();
    }
    /** A run of this preset was cut short by the app's end: its mark is there and no run of it goes on here. Blocking. */
    static boolean cutShort(Context c, String id) {
        if (LIVE.containsKey(id)) return false;
        try { return new JSONObject(prefs(c.getApplicationContext()).getString(LIVE_RUNS, "{}")).has(id); } catch (Exception unreadable) { return false; }
    }
    static Live going(String id) { Live l = LIVE.get(id == null ? "" : id); return l != null && l.job().running() ? l : null; }
    /** The preset's job while it runs, or null. */
    static BuddyJobs.Job running(String id) { Live l = going(id); return l == null ? null : l.job(); }
    /** What the preset's run does now while it runs (the live sheet reads it, in memory), or null. */
    static AgentLive live(String id) { Live l = going(id); return l == null ? null : l.state(); }
    /**
     * Runs the preset with this id. What to say at once ("" for nothing: it started, or it runs already and its sheet is the
     * answer): only that it is gone. Not connected, its job ends at once with the way to connect. Blocking only for the prefs:
     * call off the main thread.
     */
    static String start(Context context, String id) { return start(context, id, null); }
    /** As above; done (tests) runs on the run's own thread once it ended and its result is kept. */
    static String start(Context context, String id, Runnable done) {
        Context c = context.getApplicationContext();
        // One the app's end cut short is told before a new one's mark takes its place.
        recover(c);
        AgentPresets.Preset p = AgentPresets.find(presets(c), id);
        if (p == null) return "그 바로가기는 없어졌어. 에이전트를 다시 눌러 봐.";
        AppStore store = ((GyeotApp) c).store();
        // The AI it uses, connected: else said at once, the tap its connection's page.
        GrokWorkClient.Session session = grok != null ? grok : store.grok;
        ScopedModels.Answer main = null;
        if (AgentPresets.MAIN.equals(p.engine())) try { main = ScopedModels.main(store).answering(); } catch (RuntimeException unsaved) { main = null; }
        boolean ready = AgentPresets.GROK.equals(p.engine()) ? !session.accountId().isBlank() : main != null;
        long now = System.currentTimeMillis();
        BuddyJobs.Job job; Live live;
        AgentLive state = new AgentLive(p.id(), main == null ? "Grok" : WorkBook.author(main.engine()), now);
        // Two quick taps: one run (the second opens its sheet).
        synchronized (LIVE) {
            if (running(p.id()) != null) return "";
            job = BuddyJobs.start(BuddyJobs.AGENT, p.name(), p.instruction(), now);
            live = new Live(job, state);
            if (ready) LIVE.put(p.id(), live);
        }
        if (!ready) {
            boolean grokOne = AgentPresets.GROK.equals(p.engine());
            String fix = grokOne ? "settings:grok" : "settings:ai", why = grokOne ? "Grok이 연결되지 않았어요." : "메인 대화에 연결된 AI가 없어요.";
            JSONObject run = obj("id", p.id(), "name", p.name(), "engine", p.engine(), "ok", false, "text", "", "sources", arr(), "note", "",
                "error", why, "fix", fix, "started", now, "at", now, "cutoff", AgentPresets.cutoff(p, now), "hours", p.hours());
            keep(c, run);
            BuddyJobs.opens(job, "fix:" + fix);
            BuddyJobs.end(job, BuddyJobs.State.FAILED, why + " 눌러서 " + (grokOne ? "Grok을 연결해 줘." : "AI를 연결해 줘."), now);
            if (done != null) done.run();
            return "";
        }
        AtomicBoolean stopped = new AtomicBoolean();
        AtomicReference<Runnable> cancel = new AtomicReference<>();
        BuddyJobs.stopper(job, () -> { stopped.set(true); Runnable r = cancel.get(); if (r != null) try { r.run(); } catch (RuntimeException ignored) {} });
        ScopedModels.Answer by = main;
        // Its tap opens the live sheet from the start: what it does and the answer as it is written.
        BuddyJobs.opens(job, "agent:" + p.id());
        BuddyJobs.progress(job, -1, by == null ? "Grok" : by.label(store), state.doing());
        marked(c, p.id(), now, true);
        uncut(c, p.id());
        try {
            RUN.execute(() -> {
                try { run(c, store, session, by, p, job, state, now, stopped, cancel); }
                catch (Throwable missed) { ended(c, p, job, state, now, stopped.get(), missed); }
                finally {
                    // Never left running: whatever happened above, the job ends here at the latest.
                    if (job.running()) BuddyJobs.end(job, BuddyJobs.State.FAILED, "앱 안에서 멈췄어요. 다시 찾아 줘.", System.currentTimeMillis());
                    try { marked(c, p.id(), now, false); } catch (RuntimeException unsaved) { /* said as cut short next time: better than nothing */ }
                    LIVE.remove(p.id(), live);
                    if (done != null) done.run();
                }
            });
        } catch (RuntimeException refused) {
            marked(c, p.id(), now, false); LIVE.remove(p.id(), live);
            BuddyJobs.end(job, BuddyJobs.State.FAILED, "시작하지 못했어요. 다시 눌러 봐.", System.currentTimeMillis());
        }
        return "";
    }

    private static void run(Context c, AppStore store, GrokWorkClient.Session session, ScopedModels.Answer main, AgentPresets.Preset p,
            BuddyJobs.Job job, AgentLive state, long started, AtomicBoolean stopped, AtomicReference<Runnable> cancel) {
        Runnable guard = () -> { if (stopped.get()) throw new CancellationException("stopped"); };
        String site = main == null ? "Grok" : main.label(store);
        // What the AI does, to its line as it changes (BuddyJobs tells the home screen only a change).
        Runnable tell = () -> BuddyJobs.progress(job, -1, site, state.doing());
        java.util.function.Consumer<String> onText = delta -> { state.text(delta); state.heard(System.currentTimeMillis()); tell.run(); };
        java.util.function.Consumer<String> onStage = stage -> { state.stage(stage); tell.run(); };
        java.util.function.Consumer<dev.jun.gyeot.core.OpenAiProtocol.Stream> watch = stream -> { state.heard(System.currentTimeMillis()); state.searches(stream.searches()); tell.run(); };
        JSONObject run = obj("id", p.id(), "name", p.name(), "engine", p.engine(), "started", started, "cutoff", AgentPresets.cutoff(p, started), "hours", p.hours(), "asked", asked(p));
        try {
            String instructions = AgentPresets.instructions(p), input = AgentPresets.input(p, started);
            String text, note, by; JSONArray sources;
            if (AgentPresets.GROK.equals(p.engine())) {
                WorkClient.Result r = GrokWorkClient.searchWebAndX(session, store.grok.model(), instructions, input, AgentPresets.EFFORT, AgentPresets.xFrom(p, started), guard, cancel, onText, onStage, watch);
                text = r.text; sources = r.sources; note = r.note; by = "Grok · 웹·X 검색";
            } else {
                state.stage("웹에서 찾는 중"); tell.run();
                MainAdapters.Reply r = MainAdapters.send(store, main.selection(), MainRequest.of(instructions, input).tools(true, false).onText(onText), guard, cancel);
                text = r.text(); sources = r.sources(); note = r.note() + (r.unsearched() ? (r.note().isEmpty() ? "" : " ") + "웹 검색 없이 답했어요." : ""); by = main.label(store) + " · 웹 검색";
            }
            guard.run();
            if (text == null || text.isBlank()) throw new IllegalStateException("빈 답을 보냈어요.");
            long at = System.currentTimeMillis();
            put(run, "ok", true); put(run, "text", text.strip()); put(run, "sources", sources == null ? arr() : sources); put(run, "note", note == null ? "" : note.strip());
            put(run, "by", by); put(run, "at", at); put(run, "error", "");
            keepFound(c, run);
            BuddyJobs.end(job, BuddyJobs.State.DONE, AgentPresets.headline(text), at);
        } catch (Throwable e) {
            // A stop the user asked for is a stop; any other (a connection that changed, CancellationException too) failed.
            ended(c, p, job, state, started, stopped.get(), e);
            return;
        }
        told(c, p, job, run);
    }
    /**
     * It failed (any Throwable, an Error too): what failed and when is kept and said, the job ends; only a stop the user asked
     * for is a stop (a CancellationException of the AI's own, "GPT 연결이 바뀌어 이전 요청을 멈췄어요.", is said as a failure).
     */
    private static void ended(Context c, AgentPresets.Preset p, BuddyJobs.Job job, AgentLive state, long started, boolean stopped, Throwable e) {
        if (!job.running()) return;
        if (stopped) { BuddyJobs.end(job, BuddyJobs.State.STOPPED, "멈췄어요.", System.currentTimeMillis()); return; }
        long at = System.currentTimeMillis();
        boolean grokOne = AgentPresets.GROK.equals(p.engine());
        String who = grokOne ? "Grok" : state.by;
        String why = why(e, who, state.heard() > 0 ? state.heard() : started);
        // The connection's page only where connecting again is the way on; else 다시 찾기 is (a silent server, the internet, a limit).
        String fix = !reconnects(e) ? "" : grokOne ? "settings:grok" : "settings:ai";
        JSONObject run = obj("id", p.id(), "name", p.name(), "engine", p.engine(), "started", started, "cutoff", AgentPresets.cutoff(p, started), "hours", p.hours(),
            "asked", asked(p), "ok", false, "text", "", "sources", arr(), "note", "", "error", why, "fix", fix, "at", at);
        try { keep(c, run); } catch (RuntimeException unsaved) { /* the job still says it */ }
        BuddyJobs.end(job, BuddyJobs.State.FAILED, AgentPresets.kst(at).substring(11, 16) + "에 " + who + " 오류: " + why, at);
        told(c, p, job, run);
    }
    /**
     * What failed, in words a person can act on: Grok sent nothing since a time (the 300-second wait for a byte ran out), the
     * server could not be reached, the internet is off, or the AI's own words; an Error inside the app is named, never a hang.
     */
    static String why(Throwable e, String who, long heard) {
        String message = e.getMessage() == null ? "" : e.getMessage().strip();
        if (e instanceof java.net.SocketTimeoutException) {
            if (message.toLowerCase(java.util.Locale.ROOT).contains("connect")) return who + " 서버에 연결하지 못했어요(연결이 늦어 끊었어요).";
            return subject(who) + " " + AgentPresets.kst(heard).substring(11, 16) + " 뒤로 아무것도 보내지 않아 기다리다 끊었어요.";
        }
        if (e instanceof java.net.UnknownHostException) return "인터넷에 연결되어 있지 않아 " + who + "에 닿지 못했어요.";
        if (e instanceof java.io.IOException) return "인터넷이 끊겼거나 " + who + "에 닿지 못했어요.";
        if (e instanceof Error) return "앱 안에서 오류(" + e.getClass().getSimpleName() + ")가 나서 멈췄어요. 다시 찾아 줘.";
        if (e instanceof CancellationException && message.isEmpty()) return who + " 연결이 바뀌어 멈췄어요. 다시 찾아 줘.";
        return message.isEmpty() ? subject(who) + " 답하지 못했어요." : message;
    }
    /**
     * Whether connecting again is the way on: the login or the account was refused (401, 403) or the connection went ("연결이
     * 해제", "로그인", "설정 →" in the AI's own words); never for a server that went silent, the internet, a limit or the app.
     */
    static boolean reconnects(Throwable e) {
        if (e instanceof dev.jun.gyeot.core.ModelLimit) return false;
        if (e instanceof dev.jun.gyeot.core.ProviderError refused) return refused.status == 401 || refused.status == 403;
        if (!(e instanceof IllegalStateException)) return false;
        String m = e.getMessage() == null ? "" : e.getMessage();
        return m.contains("연결이 해제") || m.contains("로그인") || m.contains("설정 →") || m.contains("연결되지 않");
    }
    /** "Grok이", "Claude가": the AI's name as it is read (그록, 엔비디아 님 end on a consonant; Latin letters have no 받침 to read). */
    private static String subject(String who) {
        return who + (who.matches("(?i).*(grok|groq|nim)") ? "이" : dev.jun.gyeot.core.Brand.josa(who, "이", "가").substring(who.length()));
    }
    /**
     * Neither the home screen nor its sheet following it in front as it ends: a notification that opens it (the home screen
     * says it in passing otherwise; a sheet that followed it shows it in place, so no notification for what is on screen).
     */
    private static void told(Context c, AgentPresets.Preset p, BuddyJobs.Job job, JSONObject run) {
        try { if (!HomeActivity.visible && !AgentActivity.watching(job) && notify(c, p, run)) BuddyJobs.claim(job); }
        catch (RuntimeException unposted) { /* its line and word still say it */ }
    }

    /** "증시 뉴스 · 15:04" and its first line, a tap opening the result (AgentActivity); false when notifications are off. */
    static boolean notify(Context c, AgentPresets.Preset p, JSONObject run) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        boolean ok = run.optBoolean("ok");
        String when = AgentPresets.kst(run.optLong("at")).substring(11, 16);
        String title = p.name() + " · " + when + (ok ? "" : " · 막힘");
        String line = ok ? AgentPresets.headline(run.optString("text")) : run.optString("error");
        if (line.isEmpty()) line = ok ? "찾았어요. 눌러서 출처와 함께 보기" : "찾지 못했어요. 눌러서 까닭 보기";
        int id = ("agent:" + p.id()).hashCode(); // its own slot and tap for each preset (256 buckets let two share one)
        PendingIntent open = PendingIntent.getActivity(c, id, AgentActivity.result(c, p.id()), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(line).setStyle(new Notification.BigTextStyle().bigText(line))
            .setContentIntent(open).setAutoCancel(true).build();
        try { nm.notify(id, n); return true; } catch (SecurityException off) { return false; }
    }
}
