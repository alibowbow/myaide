package dev.jun.gyeot;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.BrowserTools;
import dev.jun.gyeot.core.BrowserPersistence;
import dev.jun.gyeot.core.BrowserConversation;
import dev.jun.gyeot.core.BrowserPrompts;
import dev.jun.gyeot.core.BrowserTaskContext;
import java.net.URI;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;
import org.mozilla.geckoview.*;
import static dev.jun.gyeot.core.Jsons.*;

/** One persistent Gecko profile. Only our bundled extension can talk to native browser tools. */
final class BrowserEngine {
    static final String EXTENSION = "browser@gyeot.local", NATIVE = "gyeot_browser";
    private static BrowserEngine instance;
    // Every Work engine shares this queue: guard read/check/write and receipt settlement are atomic
    // with respect to other jobs. It also avoids one permanently idle storage thread per Work job.
    private static final java.util.concurrent.ExecutorService WORK_STORAGE_IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "browser-work-storage"); thread.setDaemon(true); return thread;
    });
    private static final String WORK_PENDING_KEY = "browser.work.pending.v1";
    private static final List<java.lang.ref.WeakReference<BrowserEngine>> workEngines = new ArrayList<>();
    private static final Set<String> activeWorkReceipts = java.util.concurrent.ConcurrentHashMap.newKeySet();
    static void stopExisting(String message) { if (instance != null) instance.stopAll(message); }
    /** Whether the AI browser is working on a task right now (a saved login's use record says so). */
    static void stopForProtection() {
        stopExisting(SecurityWatch.PAUSE_MESSAGE);
        for (var ref : new ArrayList<>(workEngines)) {
            BrowserEngine engine = ref.get();
            if (engine != null) engine.stopAll(SecurityWatch.PAUSE_MESSAGE);
        }
    }
    static boolean busy() { BrowserEngine e = instance; return e != null && e.anyRunning(); }
    /** A browser task runs now in the app's browser (RunningWork); never makes the browser. */
    static boolean anyTaskRunning() { BrowserEngine e = instance; return e != null && e.anyRunning(); }
    static BrowserEngine get(Context context) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Browser must run on the main thread");
        if (instance == null) instance = new BrowserEngine(context.getApplicationContext());
        return instance;
    }
    static BrowserEngine forWork(Context context) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Browser must run on the main thread");
        return forWork(context, "https://www.google.com/");
    }
    static BrowserEngine forWork(Context context, String url) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Browser must run on the main thread");
        String initialUrl = BrowserTools.url(url);
        BrowserEngine engine = new BrowserEngine(context.getApplicationContext(), true);
        engine.current.url = initialUrl;
        return engine;
    }
    /** Stable existing Work job ID; a newly generated run/lease is not recovery identity. */
    static BrowserEngine forWork(Context context, String url, String workScope) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Browser must run on the main thread");
        if (workScope == null || !workScope.matches("[A-Za-z0-9_.:-]{1,160}")) throw new IllegalArgumentException("Invalid Work recovery scope");
        BrowserEngine engine = new BrowserEngine(context.getApplicationContext(), true, workScope);
        engine.current.url = BrowserTools.url(url); return engine;
    }
    /** Native recovery UI only; page/model claims never call this API. The newest Work job's unconfirmed step. */
    static void pendingWorkMutation(Context context, Consumer<JSONObject> callback) { pendingWorkMutation(context, "", callback); }
    /** The unconfirmed step of this receipt (a notification's), else the newest; "more" tells how many other jobs have one. */
    static void pendingWorkMutation(Context context, String receipt, Consumer<JSONObject> callback) {
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        Handler main = new Handler(Looper.getMainLooper());
        WORK_STORAGE_IO.execute(() -> {
            JSONObject result;
            try {
                dev.jun.gyeot.core.WorkFence fence = readWorkFence(store);
                JSONObject pending = receipt == null || receipt.isBlank() ? null : fence.receipt(receipt);
                if (pending == null) pending = fence.newest();
                result = pending == null ? obj("ok", true, "pending", false) : new JSONObject(pending.toString());
                put(result, "ok", true); put(result, "pending", pending != null); put(result, "more", Math.max(0, fence.rows().size() - 1));
                if (pending != null) put(result, "active", activeWorkReceipts.contains(pending.optString("receipt_id")));
            } catch (Exception failure) { result = obj("ok", false, "pending", true, "error_code", "work_recovery_unreadable"); }
            final JSONObject value = result; main.post(() -> callback.accept(value));
        });
    }
    /** Explicit user inspection releases exactly one receipt; this is not a success/replay claim. */
    static void acknowledgeWorkMutation(Context context, String receiptId, Consumer<Boolean> callback) {
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        Handler main = new Handler(Looper.getMainLooper());
        WORK_STORAGE_IO.execute(() -> {
            boolean cleared = false; String scope = "";
            try {
                dev.jun.gyeot.core.WorkFence fence = readWorkFence(store);
                JSONObject pending = fence.receipt(receiptId);
                if (pending != null && !activeWorkReceipts.contains(receiptId)) {
                    scope = pending.getString("job_id");
                    BrowserTaskContext task = readWorkTask(store, scope);
                    if (task.confirmMutationInspected(receiptId)
                            || task.lastMutationId().equals(receiptId) && !task.mutationUnresolved()) {
                        store.secrets.put(workTaskKey(scope), task.snapshot());
                        // Only this job's fence: the other jobs' stay as they are.
                        fence.removeReceipt(receiptId);
                        store.secrets.put(WORK_PENDING_KEY, fence.save()); cleared = true;
                    }
                }
            } catch (Exception failure) { /* Preserve the guard unless every required write succeeded. */ }
            final boolean success = cleared; final String resolvedScope = scope;
            main.post(() -> {
                if (success) {
                    workEngines.removeIf(ref -> ref.get() == null);
                    for (java.lang.ref.WeakReference<BrowserEngine> ref : workEngines) {
                        BrowserEngine engine = ref.get();
                        if (engine != null && engine.store == store && engine.workScope.equals(resolvedScope) && engine.restoreTab != null) {
                            engine.restoreTab.task.confirmMutationInspected(receiptId); engine.changed();
                        }
                    }
                }
                callback.accept(success);
            });
        });
    }
    /** Every Work job's fence (core/WorkFence), each row checked; an unreadable or invalid one fails closed (no dispatch). */
    private static dev.jun.gyeot.core.WorkFence readWorkFence(AppStore store) throws Exception {
        String saved = store.secrets.get(WORK_PENDING_KEY);
        if (saved == null) throw new IllegalStateException("Unreadable Work recovery record");
        dev.jun.gyeot.core.WorkFence fence = dev.jun.gyeot.core.WorkFence.read(saved);
        for (JSONObject row : fence.rows()) checkWorkRow(row);
        return fence;
    }
    private static void checkWorkRow(JSONObject row) throws Exception {
        if (row.optInt("version") != 1 || !validIdentity(row.optString("receipt_id"))
                || !row.optString("job_id").matches("[A-Za-z0-9_.:-]{1,160}")
                || !(row.opt("request") instanceof String) || row.getString("request").length() > BrowserPrompts.REQUEST_LIMIT
                || !(row.opt("url") instanceof String) || !safeWorkUrl(row.getString("url")).equals(row.getString("url"))
                || !row.optString("reason").matches("[a-z][a-z0-9_]{0,79}")
                || !Set.of("click", "type", "select", "press", "vault_fill").contains(row.optString("action"))
                || !row.optString("state").equals("awaiting_acknowledgement")) throw new IllegalArgumentException("Invalid Work recovery record");
    }
    private static BrowserTaskContext readWorkTask(AppStore store, String scope) throws Exception {
        String saved = store.secrets.get(workTaskKey(scope)); BrowserTaskContext task = new BrowserTaskContext();
        if (saved == null || !task.restore(saved)) throw new IllegalStateException("Unreadable Work task");
        return task;
    }
    private static String safeWorkOrigin(String url) {
        try {
            URI uri = new URI(BrowserTools.url(url));
            return new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), null, null, null).toString();
        } catch (Exception invalid) { return "https://www.google.com"; }
    }
    private static String safeWorkUrl(String url) {
        try {
            URI uri = new URI(BrowserTools.url(url));
            String path = uri.getPath() == null ? "" : uri.getPath();
            if (BrowserTools.googleLogin(url) || path.toLowerCase(Locale.ROOT).matches(".*(?:login|signin|oauth|auth|token|password).*"))
                return safeWorkOrigin(url);
            return new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), path, null, null).toString();
        } catch (Exception invalid) { return "https://www.google.com"; }
    }
    static void show(Context context) {
        context.startActivity(new Intent(context, BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }
    static final class Tab {
        String id = UUID.randomUUID().toString().substring(0, 8);
        /** attach: a file the AI got ready for this tab's next file chooser (an upload), until uploadUntil (uptime ms). */
        dev.jun.gyeot.core.BrowserUploads.Entry upload; long uploadUntil;
        volatile String conversationId = UUID.randomUUID().toString();
        long navigationEpoch;
        volatile boolean retained = true;
        /**
         * 시크릿 탭: Gecko's private mode, so cookies, logins and site data live apart from the other tabs and go with it; it is
         * never restored, and its AI conversation is deleted when it closes.
         */
        final boolean secret;
        final GeckoSession session;
        /**
         * The tab whose page opened this one as its window (a sign-in popup: Google's for TradingView, which closes itself when
         * done): the page goes back to it, not to whichever tab is beside it.
         */
        Tab opener;
        Tab() { this(false); }
        Tab(boolean secret) {
            this.secret = secret;
            session = secret ? new GeckoSession(new GeckoSessionSettings.Builder().usePrivateMode(true).build()) : new GeckoSession();
        }
        final BrowserTaskContext task = new BrowserTaskContext();
        String unreadTask = "";
        JSONObject lastReadObservation; // ephemeral, same-document proof for public GET recovery only
        boolean taskChanged;
        String recoveringMutationId = "";
        String url = "https://www.google.com/", title = "새 탭", document = "";
        boolean back, forward, loading, needsLoad, loadFailed;
        String loadingUrl = "";
        final Set<String> acceptedRedirectUrls = new HashSet<>();
        int progress;
        int zoomPercent = 100, appliedZoom = -1;
        boolean zoomFailed;
        boolean desktop, settingsChanged;
        /** The compatibility user agent now set on the session ("" the browser's own). */
        String agent = "";
        // Retained after an AI task ends: late native focus must not summon the IME.
        // Cleared only by actual input handoff on this live tab; never a global keyboard setting.
        boolean automationInput;
        WebExtension.Port port;
        GeckoDisplay display;
        android.media.ImageReader surface;
        // A PDF opens in Gecko's own viewer, where the page bridge never runs (askPdf).
        long pdfEpoch = -1, pdfAskedAt = Long.MIN_VALUE / 2;
        boolean pdfAsking;
        int pdfSaving;
        // The words of the PDF in the viewer (BrowserPdfText), for the navigation it was read in; reads answer from them.
        int pdfReading, pdfOffset;
        JSONObject pdfText;
        long pdfTextEpoch = -1;
        // The label of the page's link a file being handed to workDownload came from ("" when unknown); untrusted page text.
        String downloadLabel = "";
        // The label of the element the last click pressed: a file its script sends has no link address to name it by.
        String clickLabel = "";
        // The picture the last look took of this tab (BrowserLook): its page, and its size, for the point clicks read from it.
        String lookDocument = ""; int lookWidth, lookHeight;
        /** Whether the page came back on screen after the browser came to the front (core/PagePaint), on the main thread. */
        final dev.jun.gyeot.core.PagePaint paint = new dev.jun.gyeot.core.PagePaint();
        /** When this tab's loading last moved (a page start, a progress change), elapsed realtime ms. */
        long movedAt;
    }
    final Handler main = new Handler(Looper.getMainLooper());
    final List<Tab> tabs = new ArrayList<>();
    final dev.jun.gyeot.core.BrowserJobs jobs = new dev.jun.gyeot.core.BrowserJobs();
    final GeckoRuntime runtime;
    final AppStore store;
    final Context context;
    final boolean workEngine;
    private volatile boolean disposed;
    private boolean disposing;
    java.util.function.BiConsumer<Tab, WebResponse> workDownload;
    private final BrowserPersistence persistence;
    private final java.util.concurrent.Executor storageIo;
    private final String workScope;
    /**
     * A Work job whose only effects may safely happen twice, on this host alone (YouTubeGeminiWeb: one question typed to
     * Gemini). Its steps there take no global Work fence and leave none: another job's unsettled step does not stop it, and
     * a stop in the middle of it does not stop the jobs after it. Set by native code for its own job, never by a page or a
     * model; "" for every other job.
     */
    String repeatSafeHost = "";
    /** Work jobs that are repeat-safe by their name (YouTubeGeminiWeb's), whose leftover fences may be released (releaseRepeatSafeWork). */
    static final String REPEAT_SAFE_SCOPE = "youtube-";
    private boolean workTaskWritable;
    private boolean restoring = true, restorePending = true;
    private boolean tabsWritable;
    private Tab restoreTab;
    private boolean restoreTabReplaced;
    Tab current;
    boolean visible, paused;
    String status = "브라우저 준비 중";
    final List<String> activity = new ArrayList<>();
    String lastRequest = "", resultState = "idle";
    // These fields project only the visible tab's lane for existing UI callers.
    // Task callbacks use lease-scoped APIs and never change visible selection.
    String lastAsk = "", lastStats = "";
    final BrowserConversation transcript = new BrowserConversation();
    private boolean transcriptWritable;
    boolean transcriptStorageWarning, taskStorageWarning;
    long progressStartedElapsed, progressUpdatedElapsed;
    boolean historyRestorePending() { return restorePending; }
    /** The AI the browser decides with: the one chosen on the model line under its composer (BrowserModels, ScopedModels.browser). */
    String brain() { return BrowserModels.brain(store); }
    String brainName() { return switch (brain()) { case "gpt" -> "GPT"; case "claude" -> "Claude"; case "gemini" -> "Gemini"; case "grok" -> "Grok"; case "nim" -> "NVIDIA NIM"; case "antigravity" -> "Antigravity"; case "groq" -> "Groq"; case "openai" -> "OpenAI API"; default -> "Live 직접 판단"; }; }
    boolean connected() { return connected(brain()); }
    /** Whether a browser AI can be used now: its connection is set up. */
    boolean connected(String brain) { return switch (brain) { case "gpt" -> store.openai.connected(); case "openai" -> store.openaiApi.connected(); case "claude" -> store.claude.connected(); case "grok" -> store.grok.connected(); case "nim" -> store.nim.connected(); case "antigravity" -> store.antigravity.connected(); case "groq" -> store.groq.connected(); case "gemini" -> store.gemini.connected() || store.secrets.hasKey(); default -> store.secrets.hasKey(); }; }
    Runnable observer;

    /** A lease owns one tab and one conversation for its entire lifetime. */
    private static final class Lane {
        final long id;
        final Tab owner;
        final String conversation;
        volatile Runnable onCancel;
        boolean paused;
        volatile boolean completed;
        Pending pending;
        String status = "준비됐어요", lastAsk = "", lastRequest = "", lastStats = "", resultState = "idle", transcriptRequest = "";
        /** The user's own words for this lane's task (AutomationGate.userWords of its request and corrections), for 이어서 맡기기. */
        String taskWords = "";
        long requestStarted, progressStartedElapsed, progressUpdatedElapsed;
        final List<String> activity = new ArrayList<>();
        /** Changes this lane's own task dispatched; observedUncertain: the unconfirmed one of them the task has read the page after. */
        final Set<String> ownMutations = new HashSet<>();
        String observedUncertain = "";
        java.util.function.BiFunction<String, String, Boolean> steering;
        /** The tabs this task works in: its own, those it opened and those it moved to; one task per tab (BrowserTaskTabs). */
        final dev.jun.gyeot.core.BrowserTaskTabs<Tab> tabs;
        /** What this task copied or cut (Control+c, Control+x), for its Control+v: never the phone's clipboard. */
        String clipboard = "";
        Lane(long id, Tab owner) { this.id = id; this.owner = owner; conversation = owner.conversationId; tabs = new dev.jun.gyeot.core.BrowserTaskTabs<>(owner); }
    }
    private final java.util.concurrent.ConcurrentHashMap<Long, Lane> lanes = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Tab, Lane> tabLanes = new IdentityHashMap<>();
    private long nextLease, viewEpoch;
    private final Set<Tab> stopping = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private Lane lane(Tab tab) {
        if (!live(tab)) return null;
        Lane existing = tabLanes.get(tab);
        if (existing != null && !existing.conversation.equals(tab.conversationId)) {
            lanes.remove(existing.id); tabLanes.remove(tab);
        }
        return tabLanes.computeIfAbsent(tab, t -> { Lane l = new Lane(++nextLease, t); lanes.put(l.id, l); return l; });
    }
    private Lane lane(long lease) { return lanes.get(lease); }
    private Lane selected() { return lane(current); }
    /** The step waiting on this tab: its own task's, or that of a task working in it from another tab. */
    private Pending pending(Tab tab) {
        if (tab == null) return null;
        Lane own = tabLanes.get(tab);
        if (own != null && own.pending != null && own.pending.tab == tab) return own.pending;
        for (Lane l : lanes.values()) if (l.pending != null && l.pending.tab == tab) return l.pending;
        return null;
    }
    private boolean working(Tab tab) { Lane l = tabLanes.get(tab); return l != null && (l.onCancel != null || l.pending != null) || pending(tab) != null || taskUsing(tab) != null; }
    /**
     * The running task that works in this tab: the tab's own task, or one that opened it or moved to it (BrowserTaskTabs);
     * null when none. One task per tab: another task never takes it.
     */
    private Lane taskUsing(Tab tab) {
        if (tab == null) return null;
        Lane own = tabLanes.get(tab);
        if (own != null && own.onCancel != null) return own;
        for (Lane l : lanes.values()) if (l.onCancel != null && l.tabs.uses(tab)) return l;
        return null;
    }
    /** The tab a running task's steps go to now: its own until it opens or moves to another; null when the lease runs none. */
    /** What this lease's task copied or cut (its own clipboard, never the phone's): what its Control+v would paste. */
    String clipboard(long lease) { Lane l = lane(lease); return l == null ? "" : l.clipboard; }
    Tab workTab(long lease) {
        Lane l = lane(lease); if (!valid(lease)) return null;
        Tab focus = l.tabs.focus(); return live(focus) ? focus : l.owner;
    }
    /** How a task's journal names the tab a step ran in: "" for its own tab, else "탭 3" (its place in the tab strip). */
    String stepTab(long lease, String tabId) {
        Lane l = lane(lease);
        if (l == null || tabId == null || tabId.isBlank() || tabId.equals(l.owner.id)) return "";
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).id.equals(tabId)) return "탭 " + (i + 1);
        return "";
    }
    long activeTaskLease() {
        Lane selected = tabLanes.get(current);
        if (selected != null && taskRunning(selected)) return selected.id;
        for (Lane l : lanes.values()) if (taskRunning(l)) return l.id;
        return -1;
    }
    /**
     * A lane runs a task while it holds the task's cancel, on a tab the browser still has. A lane
     * whose tab was discarded can never be stopped or finished through its lease, so it is not running: it must not hold
     * the job's notification or report a job as running forever.
     */
    private static boolean taskRunning(Lane l) { return l.onCancel != null && l.owner.retained; }
    /**
     * Whether the tab is kept live for a running task while out of sight: the task's own tab, the tab it is on now and the tab
     * its step waits on. Other tabs it opened rest until it goes to them (a page each is not drawn for nothing).
     */
    private boolean rendering(Tab tab) {
        Lane own = tabLanes.get(tab);
        if (own != null && own.onCancel != null) return true;
        for (Lane l : lanes.values()) if (l.onCancel != null && (l.tabs.focus() == tab || l.pending != null && l.pending.tab == tab)) return true;
        return false;
    }
    boolean anyRunning() { return lanes.values().stream().anyMatch(BrowserEngine::taskRunning); }
    boolean running() { Lane l = selected(); return l != null && l.onCancel != null; }
    /** An AI task works in this tab now (its tab shows the AI mark): its own task, or one working in it from another tab. */
    boolean aiWorking(Tab tab) { return taskUsing(tab) != null; }
    boolean running(long lease) { Lane l = lane(lease); return valid(lease) && l.onCancel != null; }
    Tab tabForLease(long lease) { Lane l = lane(lease); return valid(lease) ? l.owner : null; }
    Tab taskTab(long lease) { return tabForLease(lease); }
    void installSteering(long lease, java.util.function.BiFunction<String, String, Boolean> callback) {
        Lane l = lane(lease); if (valid(lease) && l.onCancel != null) l.steering = callback;
    }
    boolean steerTask(String visible, String actual) {
        Lane l = selected();
        return l != null && l.onCancel != null && l.steering != null && canAcceptTask(actual) && l.steering.apply(visible, actual);
    }
    boolean acceptSteering(long lease, String visible, String actual) {
        Lane l = lane(lease);
        if (!valid(lease) || l.onCancel == null || l.owner != current || !canAcceptTask(actual)) return false;
        int dropped = l.owner.task.accept(actual); l.owner.taskChanged = true; l.lastAsk = visible; l.lastRequest = actual;
        if (dropped > 0) record(lease, forgotten(dropped));
        l.taskWords = (l.taskWords + "\n" + dev.jun.gyeot.core.AutomationGate.userWords(actual)).strip();
        l.transcriptRequest = transcript.request(l.conversation, visible);
        persistTranscript(); changed(); return true;
    }
    /** A running task's status line (setTaskStatus), "" when that lease runs no task. */
    String taskStatus(long lease) { Lane l = lane(lease); return l != null && valid(lease) && taskRunning(l) && l.status != null ? l.status : ""; }
    void setTaskStatus(long lease, String text) {
        Lane l = lane(lease); if (!valid(lease) || l.completed) return;
        if (!Objects.equals(l.status, text)) l.progressUpdatedElapsed = android.os.SystemClock.elapsedRealtime();
        l.status = text; changed();
    }
    void acceptBackgroundRequest(long lease, String text) {
        Lane l = lane(lease); if (!valid(lease) || l.completed) return;
        l.lastRequest = text; l.taskWords = dev.jun.gyeot.core.AutomationGate.userWords(text); changed();
    }
    void record(String text) { Lane l = selected(); if (l != null) record(l.id, text); }
    void record(long lease, String text) {
        Lane l = lane(lease); if (!valid(lease) || l.completed) return;
        l.progressUpdatedElapsed = android.os.SystemClock.elapsedRealtime(); l.activity.add(text);
        if (l.activity.size() > ACTIVITY) l.activity.remove(0); changed();
    }
    /** Lines 작업 상세 keeps for a task (it draws the newest few and the rest on request). */
    static final int ACTIVITY = 200;
    /** A quiet line in 작업 상세 when a tab's long task memory let its oldest turns go (BrowserTaskContext.USER_BUDGET). */
    private static String forgotten(int dropped) { return "이 탭의 작업 기억이 길어 가장 오래된 지시 " + dropped + "개는 기억에서 뺐어요 · 대화 기록은 그대로예요"; }
    /** A step's outcome line (BrowserAgent's journal) in place of the "…하는 중" line its start added. */
    void recordStep(long lease, String started, String text) {
        Lane l = lane(lease); if (!valid(lease) || l.completed) return;
        if (!l.activity.isEmpty() && l.activity.get(l.activity.size() - 1).equals(started)) l.activity.remove(l.activity.size() - 1);
        record(lease, text);
    }
    // Existing UI/voice callers still assign these fields. Capture such changes only
    // against the lane that was projected, never against a newly selected tab.
    private Lane projected;
    private String projectedStatus = status, projectedAsk = lastAsk, projectedRequest = lastRequest, projectedStats = lastStats, projectedResult = resultState;
    private boolean projectedPaused;
    private void absorbProjection() {
        if (projected == null || lane(projected.id) != projected) return;
        if (!Objects.equals(status, projectedStatus)) projected.status = status;
        if (!Objects.equals(lastAsk, projectedAsk)) projected.lastAsk = lastAsk;
        if (!Objects.equals(lastRequest, projectedRequest)) projected.lastRequest = lastRequest;
        if (!Objects.equals(lastStats, projectedStats)) projected.lastStats = lastStats;
        if (!Objects.equals(resultState, projectedResult)) projected.resultState = resultState;
        if (paused != projectedPaused) projected.paused = paused;
    }
    private void project() {
        absorbProjection();
        Lane l = selected(); if (l == null) return;
        projected = l;
        projectedPaused = paused = l.paused; projectedStatus = status = l.status;
        projectedAsk = lastAsk = l.lastAsk; projectedRequest = lastRequest = l.lastRequest;
        projectedStats = lastStats = l.lastStats; projectedResult = resultState = l.resultState;
        activity.clear(); activity.addAll(l.activity);
        progressStartedElapsed = l.progressStartedElapsed; progressUpdatedElapsed = l.progressUpdatedElapsed;
    }
    static final class PromptToken {
        final Tab tab; final GeckoSession session; final String conversation, url, document;
        final long lease, viewEpoch, navigationEpoch;
        PromptToken(Tab tab, long lease, long viewEpoch) {
            this.tab = tab; session = tab.session; conversation = tab.conversationId;
            this.lease = lease; this.viewEpoch = viewEpoch; navigationEpoch = tab.navigationEpoch;
            url = tab.url; document = tab.document;
        }
    }
    PromptToken promptToken(GeckoSession session) {
        if (!visible || current == null || current.session != session || !liveSession(session)) return null;
        return new PromptToken(current, lease(), viewEpoch);
    }
    /**
     * A page's file chooser answered from the phone's picker (준: "Ai 브라우저에서 클로드 쓸때 파일 첨부가 안돼"): the picker is an
     * activity of its own, so the browser stops and starts again while it is open (visible and viewEpoch change) and validPrompt
     * dropped every file picked. The file still goes to the same tab's same page: its session open, not navigated away.
     */
    boolean validFilePrompt(PromptToken token) {
        return token != null && liveSession(token.session) && tabs.contains(token.tab) && token.tab.session == token.session
            && token.navigationEpoch == token.tab.navigationEpoch && token.url.equals(token.tab.url);
    }
    boolean validPrompt(PromptToken token) {
        return token != null && visible && current == token.tab && current.session == token.session
            && token.viewEpoch == viewEpoch && token.navigationEpoch == current.navigationEpoch
            && token.url.equals(current.url) && token.document.equals(current.document)
            && token.conversation.equals(current.conversationId) && valid(token.lease);
    }
    JSONObject pendingTabMutation(PromptToken token) {
        if (workEngine || !validPrompt(token) || restorePending || !token.tab.unreadTask.isEmpty())
            return obj("ok", false, "pending", true);
        Tab tab = token.tab; JSONObject receipt = tab.task.pendingMutation();
        if (receipt.optString("id").isEmpty()) return obj("ok", true, "pending", false);
        try {
            JSONObject saved = new JSONObject(tab.task.snapshot()), recovery = saved.optJSONObject("recovery_context");
            JSONObject context = recovery == null ? saved : recovery;
            JSONArray requests = context.optJSONArray("requests");
            String request = requests == null || requests.length() == 0 ? "" : requests.optString(0);
            JSONObject live = context.optJSONObject("liveness");
            return obj("ok", true, "pending", true, "receipt_id", receipt.optString("id"), "action", receipt.optString("action"),
                "request", receipt.optString("request", request), "url", receipt.optString("url", recovery == null ? safeWorkUrl(tab.url) : recovery.optString("origin", safeWorkUrl(tab.url))),
                "reason", live == null ? "awaiting_acknowledgement" : live.optString("reason", "awaiting_acknowledgement"),
                "stop_reason", context.optString("result"), "active", working(tab) || !tab.recoveringMutationId.isEmpty());
        } catch (Exception unreadable) { return obj("ok", false, "pending", true); }
    }
    /** Confirmation commits to this exact original tab; later selection cannot retarget it. */
    void acknowledgeTabMutation(PromptToken token, String receiptId, Consumer<Boolean> callback) {
        if (workEngine || !validPrompt(token) || restorePending || !tabsWritable || !transcriptWritable
                || working(token.tab) || !token.tab.unreadTask.isEmpty() || !token.tab.recoveringMutationId.isEmpty()
                || !token.tab.task.pendingMutation().optString("id").equals(receiptId) || receiptId.isEmpty()) {
            callback.accept(false); return;
        }
        Tab tab = token.tab; tab.recoveringMutationId = receiptId;
        persist(saved -> {
            if (saved) tab.task.confirmMutationInspected(receiptId);
            if (tab.recoveringMutationId.equals(receiptId)) tab.recoveringMutationId = "";
            callback.accept(saved); changed();
        });
    }
    private String taskSnapshot(Tab tab) {
        if (tab.recoveringMutationId.isEmpty()) return tab.task.snapshot();
        BrowserTaskContext resolved = new BrowserTaskContext();
        if (!resolved.restore(tab.task.snapshot()) || !resolved.confirmMutationInspected(tab.recoveringMutationId))
            throw new IllegalStateException("Recovery receipt changed");
        return resolved.snapshot();
    }
    private boolean refreshPosted;
    private WebExtension extension;
    private String extensionError = "";
    private long sequence;
    private GeckoSession.PromptDelegate prompts;
    java.util.function.BiConsumer<Tab,String> externalAppLink;
    /** A link to another app the user tapped on the page in front (tel:, mailto:, intent:// …): the screen hands it to Android (BrowserAppLinks). */
    java.util.function.BiConsumer<Tab,String> appLink;
    boolean canOpenExternalApp(Tab tab) {
        return live(tab) && !workEngine && visible && current == tab && !running() && pending(current) == null && taskUsing(tab) == null
            && dev.jun.gyeot.core.BrowserYouTubeLinks.origin(tab.url)
            && !tab.needsLoad && !tab.loading && !tab.loadFailed && tab.session.isOpen();
    }
    /**
     * A page asked to open a link that is not a web page (tel:, mailto:, sms:, market:, intent:// …). The user's own tap on
     * the page in front goes to Android as Chrome does (appLink → BrowserAppIntent). An AI step, or the page reacting to one,
     * keeps the old refusal: a page never makes the AI open the phone's apps; the task hears it and can tell the user to tap.
     */
    private void appLinkRequested(Tab tab, String uri, boolean gesture) {
        Lane ai = taskUsing(tab);
        boolean front = !workEngine && visible && current == tab;
        switch (dev.jun.gyeot.core.BrowserAppLinks.decide(uri, gesture, front, ai != null || pending(tab) != null)) {
            case HANDOFF -> {
                if (appLink != null) appLink.accept(tab, uri);
                else { status = "이 앱 링크는 지금 열 수 없어요. 브라우저 화면에서 다시 눌러 주세요."; changed(); }
            }
            case REFUSE -> {
                String app = dev.jun.gyeot.core.BrowserAppLinks.label(uri);
                if (ai != null) {
                    ai.tabs.event(obj("app_link_refused", obj("app", app, "scheme", dev.jun.gyeot.core.BrowserAppLinks.scheme(uri)), "note",
                        "The page tried to open another app (" + app + "). An AI step never opens the phone's apps: nothing was opened. If the user needs it, tell them to tap that link on the page themselves."));
                    record(ai.id, "다른 앱(" + app + ") 링크는 AI가 열지 않아요 · 직접 누르면 열려요");
                } else if (front) { status = app + " 링크는 직접 눌러야 열려요. 웹페이지는 그대로 유지했어요."; changed(); }
            }
            case NOT_APP -> { if (front) { status = "이 앱 링크는 열 수 없어요. 웹페이지는 그대로 유지했어요."; changed(); } }
        }
    }
    private static final class Pending {
        long generation; String id; Tab tab; WebExtension.Port port, dispatchPort; Consumer<JSONObject> callback;
        boolean sent, mutation, dispatched, observingNavigation, rereadRejected, preparingMutation, mutationSaved, settlingMutation;
        boolean reloadedForRead; // a read found no page to read (a black screen) and loaded the page again once
        String dispatchId = "", readReceiptId = "", dispatchDocument = "";
        // Why the page refused the step before the fresh read that answers it (a point over another control, a changed element).
        String rejectedWhy = "";
        boolean actionAcknowledged;
        boolean navigationProposalAccepted, recoveryChecked;
        boolean pdfAnswered; // pdfOpened answers it; the readiness loop stops
        boolean routine; // the gate classified this step routine (BrowserAgent): it leaves no fence
        boolean repeatSafe; // a step of a repeat-safe Work job on its own site (repeatSafeHost): no global fence, settled as dispatched
        boolean nativeTap; // a click on the page's upload button while a file is ready: tapped for real (BrowserTouch)
        String uploadToken = ""; // a file being put straight into the page's file field (put_file), by this token
        JSONObject fileStarted; // the file a click on a file control started fetching instead of navigating (scriptedFile)
        // The page a load left (open, a followed link): back to it when the load turns out to be a file (downloadedInstead).
        WebExtension.Port leftPort; String leftUrl = "", leftDocument = ""; boolean downloadedInstead;
        String action = "", navigationAction = "", previousDocument = "", previousUrl = "", navigationTarget = "", committedUrl = "";
        int sends;
        long deadline;
    }
    private BrowserEngine(Context context) { this(context, false); }
    private BrowserEngine(Context context, boolean workEngine) { this(context, workEngine, ""); }
    private BrowserEngine(Context context, boolean workEngine, String workScope) {
        this.context = context; this.workEngine = workEngine; this.workScope = workScope;
        store = ((GyeotApp) context).store();
        storageIo = workEngine ? WORK_STORAGE_IO : java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "browser-storage"); thread.setDaemon(true); return thread;
        });
        persistence = new BrowserPersistence(new BrowserPersistence.Disk() {
            public String get(String key) throws Exception { return store.secrets.get(key); }
            public void put(String key, String value) throws Exception { store.secrets.put(key, value); }
        }, storageIo);
        BrowserRuntime shared = BrowserRuntime.get(context);
        runtime = shared.runtime;
        shared.bridge().accept(value -> {
            if (disposed) return;
            extension = value;
            // Bind before the first load. Reloading every restored page used to duplicate
            // network work and could discard freshly entered page content.
            for (Tab tab : tabs) bind(tab);
            if (current != null) activate(current);
            if (status.equals("브라우저 준비 중")) status = "준비됐어요"; changed();
        }, error -> { if (disposed) return; extensionError = "브라우저 AI 연결을 준비하지 못했어요. 앱을 다시 열어 주세요."; status = extensionError; if (current != null) activate(current); changed(); });
        // Show browser chrome immediately. Keystore reads must not block the first frame.
        restoreTab = addTab("https://www.google.com/", false); restoreTab.needsLoad = true;
        if (workEngine) {
            workEngines.add(new java.lang.ref.WeakReference<>(this));
            restoring = false; restorePending = !workScope.isEmpty(); status = "준비됐어요";
            if (restorePending) storageIo.execute(() -> {
                String saved;
                try { saved = store.secrets.get(workTaskKey()); } catch (Exception failure) { saved = null; }
                final String loaded = saved;
                main.post(() -> {
                    if (disposed) return;
                    workTaskWritable = loaded != null && restoreTab.task.restore(loaded);
                    taskStorageWarning = !workTaskWritable;
                    restorePending = false;
                    if (!workTaskWritable) restoreTab.unreadTask = loaded == null ? "unreadable_work_task" : loaded;
                    changed();
                });
            });
        } else persistence.load(saved -> main.post(() -> restore(saved)));
        if (!workEngine && store.settings.getBoolean("browserRunning", false)) {
            status = "이전 브라우저 작업이 앱 종료로 중단됐어요. 다시 실행하려면 지시해 주세요.";
            store.settings.edit().putBoolean("browserRunning", false).apply();
        }
    }
    private void restore(BrowserPersistence.Saved saved) {
        // Untouched: nothing was opened, typed or begun on the placeholder tab before the saved tabs came back.
        boolean untouched = restoring && tabs.stream().noneMatch(this::working);
        restoring = false; restorePending = false;
        transcriptWritable = transcript.restore(saved.conversation(), saved.result());
        transcriptStorageWarning = !transcriptWritable;
        List<String> urls = new ArrayList<>();
        List<Integer> zooms = new ArrayList<>();
        List<Boolean> desktops = new ArrayList<>();
        List<String> tasks = new ArrayList<>(), ids = new ArrayList<>(), conversations = new ArrayList<>();
        Set<String> restoredIds = new HashSet<>(), restoredConversations = new HashSet<>();
        int savedSelected = -1;
        tabsWritable = saved.tabs() != null;
        // Every saved tab comes back: there is no cap on tabs (준: "탭갯수 제한 없애"), and a tab out of sight loads only when shown.
        try { JSONArray values = new JSONArray(saved.tabs() == null || saved.tabs().isBlank() ? "[]" : saved.tabs()); for (int i = 0; i < values.length(); i++) {
            try {
                JSONObject entry = values.optJSONObject(i);
                if (entry != null && entry.has("task") && !(entry.opt("task") instanceof String)) throw new IllegalArgumentException("Invalid tab task memory");
                if (entry != null && ((entry.has("id") && !(entry.opt("id") instanceof String)) || (entry.has("conversation") && !(entry.opt("conversation") instanceof String)))) throw new IllegalArgumentException("Invalid tab identity");
                String id = entry == null ? "" : entry.optString("id", ""), conversation = entry == null ? "" : entry.optString("conversation", "");
                if ((!id.isEmpty() && (!validIdentity(id) || !restoredIds.add(id)))
                        || (!conversation.isEmpty() && (!validIdentity(conversation) || conversation.startsWith("__") || !restoredConversations.add(conversation))))
                    throw new IllegalArgumentException("Duplicate or invalid tab identity");
                urls.add(BrowserTools.url(entry == null ? values.getString(i) : entry.getString("url")));
                ids.add(id); conversations.add(conversation);
                zooms.add(entry == null ? 100 : clampZoom(entry.optInt("zoom", 100)));
                desktops.add(entry != null && entry.optBoolean("desktop"));
                tasks.add(entry == null ? "" : entry.optString("task", ""));
                if (entry != null && entry.optBoolean("selected")) savedSelected = urls.size() - 1;
            } catch (Exception ignored) { tabsWritable = false; }
        } } catch (Exception ignored) { tabsWritable = false; }
        taskStorageWarning = !tabsWritable;
        if (savedSelected < 0) savedSelected = urls.size() - 1;
        if (!urls.isEmpty() && untouched) {
            for (Tab tab : tabs) tab.retained = false;
            tabs.clear(); // The placeholder has never opened a GeckoSession.
            for (int i = 0; i < urls.size(); i++) { String url = urls.get(i); Tab tab = addTab(url, false); tab.zoomPercent = zooms.get(i); tab.desktop = desktops.get(i); restoreIdentity(tab, ids.get(i), conversations.get(i)); restoreTask(tab, tasks.get(i), urls.get(i)); tab.title = BrowserTools.origin(url); tab.needsLoad = true; }
            current = tabs.get(savedSelected);
        } else if (!urls.isEmpty()) {
            // A new address replaces only the previously active saved tab. Preserve
            // the other tabs without switching away from or reloading the user's page.
            Tab selected = current; List<Tab> liveTabs = new ArrayList<>(tabs);
            if (!liveTabs.contains(restoreTab)) transcript.archive(conversations.get(savedSelected));
            if (!restoreTabReplaced && liveTabs.contains(restoreTab)) {
                restoreTab.url = urls.get(savedSelected); if (!restoreTab.settingsChanged) { restoreTab.zoomPercent = zooms.get(savedSelected); restoreTab.desktop = desktops.get(savedSelected); } restoreTab.title = BrowserTools.origin(restoreTab.url);
            }
            if (liveTabs.contains(restoreTab)) { restoreIdentity(restoreTab, ids.get(savedSelected), conversations.get(savedSelected)); restoreTask(restoreTab, tasks.get(savedSelected), urls.get(savedSelected)); }
            tabs.clear();
            for (int i = 0; i < urls.size(); i++) {
                if (i == savedSelected) continue;
                Tab tab = addTab(urls.get(i), false); tab.zoomPercent = zooms.get(i); tab.desktop = desktops.get(i); restoreIdentity(tab, ids.get(i), conversations.get(i)); restoreTask(tab, tasks.get(i), urls.get(i)); tab.title = BrowserTools.origin(tab.url); tab.needsLoad = true;
            }
            tabs.addAll(liveTabs); current = selected;
            persist();
        }
        taskStorageWarning = !tabsWritable || tabs.stream().anyMatch(tab -> !tab.unreadTask.isEmpty());
        Set<String> activeScopes = new HashSet<>();
        for (Tab tab : tabs) activeScopes.add(tab.conversationId);
        transcript.archiveDetached(activeScopes);
        // Upgrade once to a single committed snapshot; the legacy result is archive-only.
        persist(); showTaskState(); activate(current); changed();
    }
    private static boolean validIdentity(String value) { return value != null && value.matches("[A-Za-z0-9_-]{1,80}"); }
    private void restoreIdentity(Tab tab, String id, String conversation) {
        if (tab.taskChanged) { // Never reassign a scope that already owns a live accepted request.
            if (!conversation.isEmpty() && !conversation.equals(tab.conversationId)) transcript.archive(conversation);
            return;
        }
        if (!id.isEmpty()) tab.id = id;
        if (!conversation.isEmpty()) tab.conversationId = conversation;
    }
    private void restoreTask(Tab tab, String saved, String sourceUrl) {
        boolean restored = tab.taskChanged ? tab.task.restoreMutationFence(saved, safeWorkUrl(sourceUrl)) : tab.task.restore(saved);
        if (!restored) { tab.unreadTask = saved; taskStorageWarning = true; }
    }
    private void showTaskState() {
        Lane l = selected(); if (l == null || l.onCancel != null) return;
        l.lastAsk = current.task.lastRequest(); l.lastRequest = l.lastAsk; l.lastStats = "";
        l.taskWords = dev.jun.gyeot.core.AutomationGate.userWords(l.lastRequest);
        l.resultState = current.task.state();
        l.status = current.task.lastResult().isBlank() ? "준비됐어요" : current.task.lastResult();
        project();
    }
    boolean canAcceptTask(String request) {
        return !restorePending && tabsWritable && transcriptWritable && current != null
            && !transcript.isArchived(current.conversationId) && current.task.canAccept(request);
    }
    String taskContext(long lease) {
        Lane l = lane(lease);
        return !valid(lease) || l.transcriptRequest.isEmpty() ? "" : l.owner.task.context();
    }
    boolean mutationUnresolved(long lease) {
        Lane l = lane(lease); return valid(lease) && l.owner.task.mutationUnresolved();
    }
    JSONObject pendingMutation(long lease) {
        Lane l = lane(lease); return valid(lease) ? l.owner.task.pendingMutation() : obj();
    }
    void recordTaskLiveness(long lease, String phase, String reason) {
        Lane l = lane(lease); if (!valid(lease)) return;
        l.owner.task.liveness(phase, reason); l.owner.taskChanged = true; persistTask(l.owner, null);
    }
    /** The user's own words of the visible tab's last task, carried by 이어서 맡기기 (BrowserPrompts.resume). */
    String taskWords() { Lane l = selected(); return l == null ? "" : l.taskWords; }
    String taskContext() { return taskContext(lease()); }
    long begin(Runnable cancel) {
        if (SecurityWatch.paused(context)) throw new IllegalStateException(SecurityWatch.PAUSE_MESSAGE);
        Lane old = selected();
        if (stopping.contains(current)) throw new IllegalStateException("작업을 중지하는 중이에요.");
        if (old == null) throw new IllegalStateException("탭이 닫혔어요.");
        if (old.onCancel != null || old.pending != null)
            throw new IllegalStateException("이 탭의 작업이 진행 중이에요. 현재 작업에 지시하거나 중지해 주세요.");
        // One task per tab: a tab another tab's task opened or moved to stays that task's until it ends.
        Lane other = taskUsing(current);
        if (other != null && other != old)
            throw new IllegalStateException("이 탭은 다른 탭의 AI 작업이 쓰고 있어요. 그 작업이 끝나거나, 그 탭의 진행 줄에서 '작업 중지'를 누른 뒤 지시해 주세요.");
        // A task begun before the saved tabs are back (a voice browser_task right after the app starts) owns this tab:
        // restore keeps it (and its conversation), as it keeps a tab the user typed an address into, instead of
        // discarding it as an untouched placeholder and leaving the task on no tab. restoring itself stays as it is: it
        // also holds back loads and saves until restore lands.
        if (restoring) current.taskChanged = true;
        lanes.remove(old.id);
        Lane l = new Lane(++nextLease, current); tabLanes.put(current, l); lanes.put(l.id, l);
        l.onCancel = Objects.requireNonNull(cancel);
        l.progressStartedElapsed = l.progressUpdatedElapsed = android.os.SystemClock.elapsedRealtime();
        l.resultState = "running";
        activate(current); changed(); return l.id;
    }
    private void persistTranscript() { persist(); }
    String conversationId() { return current == null ? "" : current.conversationId; }
    long conversationVersion() { return transcript.version(); }
    int conversationSize() { return transcript.size(conversationId()); }
    boolean hasConversation() { return conversationSize() > 0 || current != null && (!current.task.lastRequest().isBlank() || !current.task.lastResult().isBlank() || !current.unreadTask.isBlank()); }
    JSONArray conversationWindow(int limit) { return transcript.window(conversationId(), limit); }
    String conversationLastAnswer() { return transcript.lastAnswer(conversationId()); }
    boolean isActiveConversation(String id) { return id != null && tabs.stream().anyMatch(tab -> id.equals(tab.conversationId)); }
    JSONArray archivedConversations() { return transcript.archives(); }
    JSONArray archivedWindow(String id, int limit) { return transcript.window(id, limit); }
    boolean canManageConversations() { return !running() && pending(current) == null && !restorePending && tabsWritable && transcriptWritable; }
    boolean taskOnCurrentTab() { return true; }
    private void archiveConversation(Tab tab) {
        // A secret tab leaves no conversation behind; any other is kept in the 대화 기록.
        if (tab != null && tab.secret) { try { transcript.delete(tab.conversationId); } catch (RuntimeException ignored) {} }
        else if (tab != null) transcript.archive(tab.conversationId);
    }
    boolean deleteConversation(String id) { return deleteConversation(id, saved -> {}); }
    boolean deleteConversation(String id, Consumer<Boolean> callback) {
        if (!canManageConversations() || id == null || id.isBlank()) return false;
        for (Tab tab : tabs) if (id.equals(tab.conversationId) && working(tab)) return false;
        boolean found = transcript.has(id);
        for (Tab tab : tabs) if (id.equals(tab.conversationId)) found = true;
        if (!found) return false;
        stop(""); // Retire callbacks belonging to the deleted/previous idle conversation.
        for (Tab tab : tabs) if (id.equals(tab.conversationId) && tab != current) stop(tab, "");
        viewEpoch++;
        transcript.delete(id);
        for (Tab tab : tabs) if (id.equals(tab.conversationId)) {
            tab.task.fresh(); tab.taskChanged = true; tab.unreadTask = "";
            tab.conversationId = UUID.randomUUID().toString();
        }
        Lane l=selected();l.transcriptRequest="";l.activity.clear();
        showTaskState(); persist(callback); changed(); return true;
    }
    void acceptRequest(long lease, String visible, String actual) {
        Lane l = lane(lease); if (!valid(lease) || l.completed || !l.transcriptRequest.isEmpty()) return;
        int dropped = l.owner.task.accept(actual); l.owner.taskChanged = true;
        l.lastAsk = visible; l.lastRequest = actual; l.lastStats = ""; l.requestStarted = System.currentTimeMillis();
        if (dropped > 0) record(lease, forgotten(dropped));
        l.taskWords = dev.jun.gyeot.core.AutomationGate.userWords(actual);
        transcript.ensure(l.conversation, BrowserTools.origin(l.owner.url));
        l.transcriptRequest = transcript.request(l.conversation, visible);
        persistTranscript(); changed();
    }
    boolean freshConversation() {
        if (!canManageConversations() || current == null) return false;
        stop(""); // Late completion or acceptance must not enter the new conversation.
        viewEpoch++;
        archiveConversation(current);
        current.task.fresh(); current.taskChanged = true; current.unreadTask = "";
        current.conversationId = UUID.randomUUID().toString();
        persistTranscript();
        Lane l=selected();l.lastAsk="";l.lastStats="";l.lastRequest="";l.transcriptRequest="";
        l.activity.clear();l.resultState="idle";l.status="준비됐어요";changed();return true;
    }
    // Work jobs already live inside AssistantService foreground ownership. Starting another
    // service after a model reply while the Activity is hidden may be prohibited by Android.
    void holdJob(long lease) {
        if (workEngine || !running(lease)) return;
        BrowserTaskService.hold(context, lease); store.settings.edit().putBoolean("browserRunning", true).apply(); RunningWork.poke();
    }
    void finishJob(long lease, JSONObject value) {
        Lane l = lane(lease); if (!valid(lease) || l.completed) return;
        absorbProjection();
        Pending unfinished = l.pending; settleUnsent(unfinished); l.pending = null;
        l.onCancel = null; l.steering = null; l.completed = true;
        if (unfinished != null && unfinished.dispatched) {
            put(value, "ok", false); put(value, "action_may_have_run", true);
            put(value, "error", "실행한 동작의 결과를 확인하지 못했어요. 반복 실행하지 말고 해당 탭을 확인해 주세요.");
            l.status = value.optString("error");
        }
        l.resultState = BrowserTools.resultState(value);
        saveAnswer(l);
        l.lastStats = BrowserPrompts.stats(value.optInt("steps"), System.currentTimeMillis() - l.requestStarted);
        releaseJob(l, value.optBoolean("requires_user"));
        settleDisplays(); changed();
        if (unfinished != null) unfinished.callback.accept(obj("ok", false, "cancelled", true,
            "action_may_have_run", unfinished.dispatched, "error", "작업이 끝나 이전 동작의 응답은 더 이상 사용하지 않아요."));
    }
    private void saveAnswer(Lane l) {
        if (transcript.answer(l.transcriptRequest, l.status, l.resultState)) {
            l.lastStats = BrowserPrompts.stats(0, System.currentTimeMillis() - l.requestStarted);
        }
        l.owner.task.finish(l.status, l.resultState); l.owner.taskChanged = true; persistTask(l.owner, null);
    }
    private void releaseJob(Lane l, boolean requiresUser) {
        if (workEngine) return;
        store.settings.edit().putBoolean("browserRunning", anyRunning()).apply();
        BrowserTaskService.release(context, l.id, l.status, requiresUser, anyRunning());
    }
    private void settleDisplays() {
        for (Tab t : tabs) {
            if (visible && t == current || rendering(t)) activate(t);
            else if (t.session.isOpen()) { t.session.setActive(false); releaseDisplay(t); }
        }
    }
    long lease() {
        Lane l = selected();
        if (l != null && l.completed) {
            lanes.remove(l.id);
            Lane idle = new Lane(++nextLease, l.owner);
            idle.paused = l.paused; idle.status = l.status; idle.lastAsk = l.lastAsk;
            idle.lastRequest = l.lastRequest; idle.lastStats = l.lastStats; idle.resultState = l.resultState; idle.taskWords = l.taskWords;
            idle.activity.addAll(l.activity); tabLanes.put(l.owner, idle); lanes.put(idle.id, idle); l = idle;
            project();
        }
        return l == null ? -1 : l.id;
    }
    boolean valid(long lease) { Lane l = lane(lease); return !disposed && l != null && !l.completed && !stopping.contains(l.owner) && l.owner.retained && l.conversation.equals(l.owner.conversationId); }
    /** A Work job owns these sessions exclusively; never closes the browser UI sessions. */
    void disposeWork() {
        if (!workEngine || disposed || disposing) return;
        disposing = true;
        try { stopAll("작업 브라우저를 닫았어요"); }
        catch (RuntimeException ignored) { /* Consumer failures must not retain native sessions. */ }
        finally {
            disposed = true; workDownload = null; observer = null;
            List<Tab> closing = new ArrayList<>(tabs);
            // Secret tabs are not restored: their conversations go now, not left behind unarchived.
            for (Tab tab : closing) if (tab.secret) try { transcript.delete(tab.conversationId); } catch (RuntimeException ignored) {}
            for (Tab tab : closing) tab.retained = false;
            tabs.clear(); current = null;
            for (Tab tab : closing) {
                if (tab.display != null) {
                    try { tab.display.surfaceDestroyed(); } catch (RuntimeException ignored) { }
                    try { tab.session.releaseDisplay(tab.display); } catch (RuntimeException ignored) { }
                    tab.display = null;
                }
                if (tab.surface != null) {
                    try { tab.surface.close(); } catch (RuntimeException ignored) { }
                    tab.surface = null;
                }
                try { if (tab.session.isOpen()) tab.session.close(); } catch (RuntimeException ignored) { }
            }
            disposing = false;
        }
    }
    void stop(String message){stop(current,message);}
    void stop(Tab tab,String message){Lane l=lane(tab);if(l!=null)stopTask(l.id,message);}
    void stopTask(long lease, String message) { stopTask(lease, message, false); }
    /** Why the engine stopped a task (stopTask's message; requires_user when it waits for the user), given once to the task's own answer. */
    private final Map<Long, JSONObject> stops = new LinkedHashMap<>();
    JSONObject stopped(long lease) { JSONObject why = stops.remove(lease); return why == null ? obj() : why; }
    /** needsUser: the task stopped for the user to answer something (a site's question): its result says so and asks for them. */
    void stopTask(long lease, String message, boolean needsUser) {
        Lane l = lane(lease); if (!valid(lease)) return;
        absorbProjection();
        Runnable cancel = l.onCancel; Pending pending = l.pending;
        settleUnsent(pending);
        boolean active = cancel != null || pending != null;
        l.onCancel = null; l.steering = null; l.pending = null; l.completed = true;
        if (!message.isBlank()) l.status = message;
        else if (active) l.status = "브라우저 작업을 중지했어요";
        if (active) {
            l.resultState = needsUser ? "paused" : "stopped";
            l.owner.task.liveness("interrupted", "engine_stopped");
            saveAnswer(l);
        }
        // Retire before arbitrary callbacks: neither a cancelled model nor a
        // reentrant approval can dispatch under the old lease.
        lanes.remove(l.id); stopping.add(l.owner);
        Lane replacement = new Lane(++nextLease, l.owner);
        replacement.paused = l.paused; replacement.status = l.status;
        replacement.lastAsk = l.lastAsk; replacement.lastRequest = l.lastRequest; replacement.taskWords = l.taskWords;
        replacement.lastStats = l.lastStats; replacement.resultState = l.resultState;
        replacement.activity.addAll(l.activity);
        replacement.progressStartedElapsed = l.progressStartedElapsed;
        replacement.progressUpdatedElapsed = l.progressUpdatedElapsed;
        tabLanes.put(l.owner, replacement); lanes.put(replacement.id, replacement);
        if (cancel != null && !message.isBlank()) {
            stops.put(l.id, obj("message", message, "requires_user", needsUser));
            while (stops.size() > 16) stops.remove(stops.keySet().iterator().next());
        }
        project(); releaseJob(l, needsUser || l.paused && !active);
        try { if (cancel != null) cancel.run(); }
        finally {
            try {
                if (pending != null) pending.callback.accept(obj("ok", false, "cancelled", true,
                    "action_may_have_run", pending.dispatched,
                    "error", "브라우저 작업을 중지했어요. 이전 동작을 다시 실행하지 마세요."));
            } finally { stopping.remove(l.owner); projected = null; project(); settleDisplays(); changed(); }
        }
    }
    /** Steering withdraws unexecuted plans. Dispatched effects retain one observation. */
    void invalidatePlan(long lease) {
        Lane l = lane(lease); if (!valid(lease) || l.pending == null) return;
        Pending p = l.pending;
        if (p.dispatched) return;
        settleUnsent(p);
        l.pending = null;
        p.callback.accept(obj("ok", false, "stale_plan", true, "error_code", "stale_plan", "action_executed", false,
            "error", "새 지시가 도착해 이전 읽기·미실행 계획을 취소했어요."));
        settleDisplays();
    }
    void stopAll(String message) {
        for (Lane l : new ArrayList<>(lanes.values())) if (l.onCancel != null || l.pending != null) {
            try { stopTask(l.id, message); } catch (RuntimeException ignored) { /* Stop the remaining owners as well. */ }
        }
    }
    void manual(){
        Lane l=selected();if(l!=null&&(l.onCancel!=null||l.pending!=null)){l.paused=true;stopTask(l.id,"직접 조작 중 · AI가 멈췄어요");}
        // The user took over a tab another tab's task was working in: that task stops too, so the two never race on one page.
        Lane other=taskUsing(current);if(other!=null&&other!=l){other.paused=true;stopTask(other.id,"직접 조작 중 · AI가 쓰던 다른 탭을 직접 만져서 멈췄어요");}
    }
    void loginMode(boolean enable){Lane l=selected();if(l!=null)l.paused=enable;stop(enable?"로그인은 직접 진행해 주세요":"AI를 다시 사용할 수 있어요");}
    void attach(Runnable observer, GeckoSession.PromptDelegate delegate) {
        this.observer = observer; this.prompts = delegate; visible = true; viewEpoch++; comings++;
        for (Tab tab : tabs) releaseDisplay(tab);
        for (Tab tab : tabs) tab.session.setPromptDelegate(gatedPrompts);
        activate(current);
        for(Lane l:lanes.values())if(l.onCancel!=null&&live(l.owner))activate(l.owner);
        changed();
        main.post(this::askHeld); // A site's question that waited for this tab comes up now.
    }
    void detach() {
        visible = false; viewEpoch++; observer = null; prompts = null; externalAppLink = null; appLink = null; screenPixels = null;
        for (Tab tab : tabs) tab.session.setPromptDelegate(backgroundPrompts);
        // GeckoView releases its display; the session and extension keep working in the foreground service.
        // The page that was on screen stays awake for AWAKE_MS (without a display): back within a minute, it is there at once,
        // as in Chrome (준: "크롬처럼 바로바로 안 뜨고"). Put to sleep at once, Gecko lowered its process and freed its memory
        // ten seconds later (GeckoSession's memory pressure), and the page came back slowly or white.
        long turn = ++comings; Tab shown = current;
        main.post(() -> {
            if (visible || turn != comings) return;
            for (Tab tab : tabs) if (tab.session.isOpen()) {
                boolean active = rendering(tab) || tab==current&&(store.voiceActive||voiceChatHere());
                if (!active && tab == shown) { tab.session.setActive(true); releaseDisplay(tab); continue; }
                tab.session.setActive(active);
                if (active) backgroundDisplay(tab); else releaseDisplay(tab);
            }
        });
        main.postDelayed(() -> {
            if (visible || turn != comings || shown == null || !live(shown) || !shown.session.isOpen()) return;
            if (rendering(shown) || shown == current && (store.voiceActive || voiceChatHere())) return;
            shown.session.setActive(false); releaseDisplay(shown);
        }, AWAKE_MS);
    }
    /** How long the page on screen stays awake after the browser leaves the screen. */
    static final long AWAKE_MS = 60_000;
    /** Counts the screen's comings and goings (attach, detach): a late sleep of the page left on screen belongs to one going. */
    private long comings;
    /**
     * The page on screen did not come back (core/PagePaint) and is loaded again: unless a task works in it, whose step a reload
     * would undo (then it is only said). False when it was not.
     */
    boolean reloadBlank(Tab tab) {
        if (!live(tab) || taskUsing(tab) != null) return false;
        if (!tab.session.isOpen()) { tab.needsLoad = true; activate(tab); changed(); return true; }
        tab.movedAt = android.os.SystemClock.elapsedRealtime(); tab.session.reload(); changed(); return true;
    }
    void changed() {
        project();
        // Gecko emits location/title/progress/port callbacks in bursts. Render once per
        // frame instead of rebuilding the native chrome for each callback.
        if (observer == null || refreshPosted) return;
        refreshPosted = true;
        main.postDelayed(() -> { refreshPosted = false; if (observer != null) { observer.run(); settleDisplays(); } }, 16);
    }
    Tab newTab(String url, boolean open) { return newTab(url, open, false); }
    /** A tab in private mode (시크릿 탭): nothing of it is kept once it closes. */
    Tab newSecretTab(String url) { return newTab(url, true, true); }
    Tab newTab(String url, boolean open, boolean secret) {
        BrowserTools.url(url);
        restoring = false;
        Tab tab = addTab(url, open, secret); persist(); return tab;
    }
    private boolean live(Tab tab) { return !disposed && tab != null && tabs.contains(tab); }
    boolean liveSession(GeckoSession session) { return !disposed && tabs.stream().anyMatch(tab -> tab.session == session); }
    private Tab addTab(String url, boolean open) { return addTab(url, open, false); }
    private Tab addTab(String url, boolean open, boolean secret) {
        if (disposed) throw new IllegalStateException("작업 브라우저가 종료됐어요.");
        // No cap on tabs, a Work job's own included (준: "탭갯수 제한 없애", "쓸데 없는 제한이 너무 많아"): a tab out of sight is
        // paused and lets its display go.
        Tab tab = new Tab(secret); tab.url = BrowserTools.url(url); tabs.add(tab); current = tab; viewEpoch++;
        tab.session.setPromptDelegate(gatedPrompts);
        tab.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession session, LoadRequest request) {
                if (!live(tab)) return GeckoResult.fromValue(AllowOrDeny.DENY);
                if (blockSecurityLink(request.uri)) return GeckoResult.fromValue(AllowOrDeny.DENY);
                try {
                    BrowserTools.url(request.uri);
                    // Redirects can fail before location commit, without a second PageStart.
                    // Record accepted targets without replacing a newer explicit loading URL.
                    if (request.isRedirect && tab.loading) tab.acceptedRedirectUrls.add(request.uri);
                    if (scriptedFile(tab, request)) return GeckoResult.fromValue(AllowOrDeny.DENY);
                    // A site that only lets Chrome in (core/SiteCompat: Coupang): the name changes before the page is asked for,
                    // so this request stops and the same address loads again under it (and back on the way out).
                    if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT && named(tab, request.uri)) {
                        String uri = request.uri;
                        main.post(() -> { if (live(tab) && tab.session.isOpen()) { tab.loading = true; tab.loadFailed = false; tab.loadingUrl = uri; tab.port = null; tab.document = ""; tab.session.loadUri(uri); } });
                        return GeckoResult.fromValue(AllowOrDeny.DENY);
                    }
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                }
                catch (Exception e) {
                    String target = dev.jun.gyeot.core.BrowserYouTubeLinks.appLink(request.uri, tab.url, request.triggerUri,
                        request.hasUserGesture, request.isRedirect, request.isDirectNavigation);
                    if (target != null && canOpenExternalApp(tab) && externalAppLink != null) { externalAppLink.accept(tab, target); return GeckoResult.fromValue(AllowOrDeny.DENY); }
                    appLinkRequested(tab, request.uri, request.hasUserGesture);
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }
            }
            @Override public void onLocationChange(GeckoSession session, String url, List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean gesture) {
                if (!live(tab)) return;
                // A session opened before its page is asked for (the browser's extension not ready yet, as after an update) first
                // tells the blank document it starts with: never the tab's address (준: "자꾸 블랭크로 바껴 / 특히 업데이트하고난
                // 후": a restored claude.ai tab then loaded about:blank under its old title, core/BrowserTools.placeholder).
                if (BrowserTools.placeholder(url, tab.url, tab.needsLoad, tab.loading ? tab.loadingUrl : "")) return;
                tab.url = url;
                navigationCommitted(tab, url);
                if (tab == current && BrowserTools.googleLogin(url)) status = "Google 로그인 · 직접 진행해 주세요";
                persist(); changed();
            }
            @Override public void onCanGoBack(GeckoSession session, boolean value) { if (!live(tab)) return; tab.back = value; changed(); }
            @Override public void onCanGoForward(GeckoSession session, boolean value) { if (!live(tab)) return; tab.forward = value; changed(); }
            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession session, String uri) {
                if (!live(tab) || blockSecurityLink(uri)) return GeckoResult.fromValue(null);
                // A page a task works in opened a new window (a target=_blank link, window.open): it opens as a tab that task may
                // use (BrowserTaskTabs.popup), the task goes on, and the user's screen stays where it was (준: "쓸데 없는 제한이 너무 많아").
                Lane user = taskUsing(tab);
                try {
                    Tab selected = current; long epoch = viewEpoch;
                    restoring = false;
                    Tab popup = addTab(uri, false, tab.secret);
                    if (user != null || !workEngine && !visible) {
                        current = selected; // No screen/tab-close action was requested by the user.
                        if (user != null) viewEpoch = epoch; // and the screen did not change
                        showTaskState();
                    }
                    popup.desktop = tab.desktop; popup.zoomPercent = tab.zoomPercent; popup.opener = tab; desktopSettings(popup); persist();
                    if (user != null) {
                        user.tabs.popup(popup, obj("tab", popup.id, "url", safeUrl(uri), "from_tab", tab.id));
                        record(user.id, "새 탭이 열렸어요 · " + hostOf(uri));
                    }
                    main.post(() -> { if (popup.session.isOpen() && live(popup)) { if (current == popup || rendering(popup)) activate(popup); else popup.session.setActive(false); changed(); } });
                    return GeckoResult.fromValue(popup.session);
                }
                catch (Exception e) {
                    if (user != null) {
                        user.tabs.event(obj("new_tab_refused", obj("url", safeUrl(uri)), "note", "The page tried to open a new tab, which could not open (" + e.getMessage() + "). Open that address with open or open_tab if the task needs it."));
                        record(user.id, "새 탭을 열지 못했어요 · " + e.getMessage());
                    } else status = e.getMessage();
                    changed(); return GeckoResult.fromValue(null);
                }
            }
            @Override public GeckoResult<String> onLoadError(GeckoSession session, String uri, WebRequestError error) {
                if (!live(tab)) return null;
                // Ignore a late failure from a document superseded by another navigation.
                if (!Objects.equals(uri, tab.loadingUrl) && !tab.acceptedRedirectUrls.contains(uri)) return null;
                tab.loading = false; tab.loadFailed = true; tab.port = null; tab.document = "";
                String message = "페이지를 열지 못했어요. 주소와 연결을 확인해 주세요.";
                Pending p = pending(tab);
                if (p != null && p.tab == tab && valid(p.generation)) finish(p,readinessFailure(p, "page_load_failed", message));
                else if (tab == current && !running() && resultState.equals("idle")) status = message;
                changed(); return null;
            }
        });
        tab.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStart(GeckoSession session, String url) { if (!live(tab)) return; tab.movedAt = android.os.SystemClock.elapsedRealtime(); tab.navigationEpoch++; tab.loading = true; tab.loadFailed = false; tab.loadingUrl = url; tab.acceptedRedirectUrls.clear(); tab.progress = 0; tab.appliedZoom = -1; tab.zoomFailed = false; tab.port = null; tab.document = "";
                Pending p = pending(tab); if (p != null && p.tab == tab && !p.navigationAction.isEmpty()) p.committedUrl = "";
                changed(); }
            @Override public void onProgressChange(GeckoSession session, int progress) { if (!live(tab)) return; tab.movedAt = android.os.SystemClock.elapsedRealtime(); tab.progress = Math.max(0, Math.min(100, progress)); changed(); }
            @Override public void onPageStop(GeckoSession session, boolean success) { if (!live(tab)) return; tab.loading = false; changed(); }
        });
        tab.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onExternalResponse(GeckoSession session, WebResponse response) {
                if (!live(tab)) { try { if (response.body != null) response.body.close(); } catch (java.io.IOException ignored) { } return; }
                // A step's page load that turned out to be a file: the tab stays on its page, and the step is answered now.
                Pending step = pending(tab);
                if (step != null && valid(step.generation) && !step.downloadedInstead && tab.port == null
                        && (step.action.equals("open") || step.navigationAction.equals("read_get"))) downloadedInstead(step, response.uri);
                handOver(tab, response, fileLabel(tab, response.uri));
            }
            @Override public void onTitleChange(GeckoSession session, String title) { if (!live(tab)) return; tab.title = title; changed(); }
            @Override public void onCloseRequest(GeckoSession session) { close(tab); }
            @Override public void onCrash(GeckoSession session) { if (!live(tab)) return; recoverPage(tab, "페이지가 멈춰서 다시 불러왔어요. 하던 일은 이어서 맡겨 주세요."); }
            // Android closed the page's process (often while the app was in the background, for memory): the screen went black
            // and stayed so. It is loaded again by itself; the work on it stops and says why.
            @Override public void onKill(GeckoSession session) { if (!live(tab)) return; recoverPage(tab, "휴대폰이 메모리를 비우느라 페이지를 닫아서 다시 불러왔어요. 하던 일은 이어서 맡겨 주세요."); }
            // Whether the page is on the screen (core/PagePaint): content shown, or no longer shown (the screen let it go).
            @Override public void onFirstContentfulPaint(GeckoSession session) { if (live(tab)) tab.paint.painted(); }
            @Override public void onPaintStatusReset(GeckoSession session) { if (live(tab)) tab.paint.reset(); }
        });
        bind(tab);
        if (open) { tab.needsLoad = true; activate(tab); }
        if (!running()) showTaskState();
        changed(); return tab;
    }
    /** The page's process ended: the work on the tab stops with message, and the page is loaded again. */
    private void recoverPage(Tab tab, String message) {
        stopAffected(tab, message); tab.port = null; tab.document = ""; tab.loading = false; tab.loadFailed = false; tab.needsLoad = true;
        main.post(() -> { if (live(tab) && (tab == current || rendering(tab))) { activate(tab); changed(); } });
    }
    /**
     * The user gave this tab a new instruction, from any surface (the browser's own box, voice, 퍼레's job, a background
     * request), while an earlier task's step on it is unconfirmed: that step is settled (the new task reads the page first and
     * is told about it; the step is never reported as done) instead of refusing every click and keystroke of the new task.
     * Not for a Work job's tab: no one gives it a new instruction, each run is its job again, and its fence is lifted by the
     * user's check of the job's notification.
     */
    boolean releaseForNewRequest(long lease) {
        Lane l = lane(lease);
        if (workEngine || !valid(lease) || l.pending != null) return false;
        Tab tab = l.owner;
        if (!tab.task.mutationUnresolved() || !tab.recoveringMutationId.isEmpty()) return false;
        String id = tab.task.pendingMutation().optString("id");
        if (l.ownMutations.contains(id) || !tab.task.settleForNewRequest(id)) return false;
        tab.taskChanged = true; persistTask(tab, null); changed(); return true;
    }
    private void stopAffected(Tab tab, String message) {
        Lane l = tabLanes.get(tab); if (l != null) stopTask(l.id, message);
    }
    void close(Tab tab) {
        if (disposed || tab == null || !tabs.contains(tab)) return;
        if (tab == restoreTab) restoreTabReplaced = true;
        restoring = false; viewEpoch++;
        // Closing an unrelated background tab must not stop another tab's AI job. A tab with no work of its own (one a task
        // opened and closes) is only removed: stopping its idle lane would post a result notification for nothing.
        Lane own = tabLanes.get(tab);
        if (own != null && (own.onCancel != null || own.pending != null)) stopAffected(tab,"");
        removeTab(tab);
    }
    private void removeTab(Tab tab) {
        int closedIndex = tabs.indexOf(tab);
        if (closedIndex < 0) return;
        archiveConversation(tab);
        tab.retained = false; tabs.remove(closedIndex); Lane removed=tabLanes.remove(tab);if(removed!=null)lanes.remove(removed.id); tab.port = null; tab.document = ""; releaseDisplay(tab); if (tab.session.isOpen()) tab.session.close();
        if (split == tab) split = null;
        if (tabs.isEmpty()) newTab("https://www.google.com/", true);
        else if (current == tab) current = tab.opener != null && tabs.contains(tab.opener) ? tab.opener : tabs.get(Math.min(closedIndex, tabs.size() - 1));
        for (Tab other : tabs) if (other.opener == tab) other.opener = null;
        Question asked = questions.remove(tab);
        if (asked != null && !asked.prompt.isComplete()) asked.answer.complete(asked.prompt.dismiss());
        // A tab another tab's task worked in went away (the task closed it, the page closed itself, the user did): the task's
        // steps go back to its own tab, and a step waiting on it is answered now; the task goes on.
        for (Lane l : new ArrayList<>(lanes.values())) {
            if (l.owner == tab || !l.tabs.uses(tab)) continue;
            l.tabs.closed(tab);
            Pending waiting = l.pending;
            if (waiting != null && waiting.tab == tab && valid(waiting.generation))
                finish(waiting, obj("ok", true, "tab_closed", true, "tab", tab.id, "action_may_have_run", waiting.dispatched,
                    "note", "That tab closed (the page closed itself, or it was closed). " + (waiting.dispatched ? "The step was sent before it closed and may have run. " : "")
                        + "Steps now go to this task's own tab (" + l.owner.id + "): read it, or tabs to see the open tabs."));
        }
        showTaskState(); activate(current); persist(); changed();
    }
    void navigate(String value) {
        String url = BrowserTools.url(value);
        if (blockSecurityLink(url)) return;
        if (current == restoreTab) restoreTabReplaced = true;
        restoring = false; manual(); current.url = url;
        current.needsLoad = true; activate(current); changed();
    }
    void select(Tab tab) {
        if (!live(tab)) return;
        if (current != tab) viewEpoch++; absorbProjection(); current = tab; showTaskState(); activate(tab); persist(); changed();
        main.post(this::askHeld);
    }
    /** The tab with this id, or null. */
    Tab tab(String id) { for (Tab t : tabs) if (t.id.equals(id)) return t; return null; }
    /** A page Chrome would open when no app takes a tapped app link (browser_fallback_url): in the same tab, if it is still in front. */
    void openFallback(Tab tab, String url) {
        if (!live(tab) || current != tab) return;
        try { navigate(url); } catch (IllegalArgumentException notWeb) { /* never a non-web address */ }
    }
    private boolean blockSecurityLink(String url) {
        var link = dev.jun.gyeot.core.SecurityLink.inspect(url, "");
        if (!link.block()) return false;
        status = "휴대폰 보안 · 이동 차단 · " + link.reason();
        changed();
        return true;
    }
    static int clampZoom(int percent) { return Math.max(ZOOM_LEAST, Math.min(ZOOM_MOST, percent)); }
    /** Page zoom from a quarter to three times (as wide as Chrome's, a little wider at the small end). */
    static final int ZOOM_LEAST = 25, ZOOM_MOST = 300;
    /**
     * Page layout zoom, separate from system font scale and pinch zoom. Never reloads forms. A task running in the tab goes
     * on: how the page is shown is the user's to change while the AI works (the next read sees the page as it is then).
     */
    void setZoom(Tab tab, int percent) {
        if (tab == null || !tabs.contains(tab)) return;
        tab.settingsChanged = true; tab.appliedZoom = -1; tab.zoomFailed = false; tab.zoomPercent = clampZoom(percent); applyZoom(tab); persist(); changed();
    }
    private void applyZoom(Tab tab) {
        if (tab.port == null) return;
        try { tab.port.postMessage(obj("page_zoom", tab.zoomPercent, "desktop", tab.desktop)); }
        catch (Exception e) { if (tab == current) status = "페이지 연결 뒤 확대·축소를 다시 적용할게요."; }
    }

    /** 데스크톱 보기 on or off; like the zoom it leaves a running task going (the page reloads and the task reads it again). */
    void setDesktop(Tab tab, boolean desktop) {
        if (tab == null || !tabs.contains(tab)) return;
        changeDesktop(tab, desktop); changed();
    }
    private void desktopSettings(Tab tab) {
        tab.session.getSettings().setUserAgentMode(tab.desktop ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        tab.session.getSettings().setViewportMode(tab.desktop ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
    }
    private void changeDesktop(Tab tab, boolean desktop) {
        tab.settingsChanged = true;
        if (tab.desktop == desktop) return;
        tab.desktop = desktop; desktopSettings(tab); named(tab, tab.url); tab.port = null; tab.document = "";
        if (tab.session.isOpen() && !tab.needsLoad) { tab.loadFailed = false; tab.session.reload(); }
        else { tab.needsLoad = true; activate(tab); }
        persist();
    }
    /** 권한 모드: '읽기만' keeps the AI to reading (BrowserActivity's AI menu sets it); '조작 허용' is the default. */
    static final String READ_ONLY = "browserReadOnly";
    boolean readOnly() { return store != null && store.settings.getBoolean(READ_ONLY, false); }
    /** 화면 분할: the tab shown beside the current one on a wide screen (kept live and active while shown), or null. */
    Tab split;
    void split(Tab tab) {
        if (tab != null && (!tabs.contains(tab) || tab == current)) tab = null;
        if (split == tab) return;
        Tab old = split; split = tab;
        if (old != null && old != current && old.session.isOpen() && !rendering(old)) old.session.setActive(false);
        if (tab != null && current != null) activate(current);
        changed();
    }
    private void activate(Tab tab) {
        if (disposed || (workEngine && !anyRunning()) || restoring || tab == null || (restorePending && tab == restoreTab && !restoreTabReplaced)) return;
        if (split == tab || split != null && !tabs.contains(split)) split = null;
        // Do not close inactive sessions: login, history, forms and page work stay alive.
        for (Tab other : tabs) if (other != tab && other.session.isOpen()) {
            // Keep the visible page (and the one beside it in 화면 분할) attached while a tool operates an offscreen tab.
            boolean retained = visible && (other == current || other == split) || rendering(other);
            if (!retained) { other.session.setActive(false); releaseDisplay(other); }
        }
        show(tab, visible&&tab==current || rendering(tab) || store.voiceActive || voiceChatHere());
        if (split != null && split != tab) show(split, visible);
    }
    private void show(Tab tab, boolean active) {
        desktopSettings(tab);
        if (!tab.session.isOpen()) {
            // A popup is opened by Gecko after onNewSession returns, not by us.
            if (!tab.needsLoad) return;
            tab.session.open(runtime);
        }
        tab.session.setActive(active); if (tab != split) backgroundDisplay(tab);
        if (tab.needsLoad && (extension != null || !extensionError.isBlank())) {
            tab.needsLoad = false; tab.loading = true; tab.loadFailed = false; tab.loadingUrl = tab.url; tab.acceptedRedirectUrls.clear(); tab.progress = 0;
            if (blockSecurityLink(tab.url)) { tab.loading=false; tab.loadFailed=true; changed(); return; }
            tab.port = null; tab.document = ""; named(tab, tab.url); tab.session.loadUri(tab.url);
        }
    }
    /**
     * The name the tab gives this address (core/SiteCompat: Chrome on the few sites that refuse this browser, its own
     * everywhere else), set on the session; true when it changed (the load under way was asked for under the old one).
     */
    private boolean named(Tab tab, String url) {
        String want = dev.jun.gyeot.core.SiteCompat.userAgent(url, tab.desktop);
        if (want.equals(tab.agent)) return false;
        tab.agent = want;
        tab.session.getSettings().setUserAgentOverride(want.isEmpty() ? null : want);
        return true;
    }
    private static String workTaskKey(String scope) { return "browser.work.task.v1." + scope; }
    private String workTaskKey() { return workTaskKey(workScope); }
    /** Runs only on WORK_STORAGE_IO. A stale queued snapshot cannot undo manual inspection. */
    private void saveWorkTask(String snapshot) throws Exception {
        BrowserTaskContext next = new BrowserTaskContext();
        if (!next.restore(snapshot)) throw new IllegalArgumentException("Invalid Work snapshot");
        BrowserTaskContext old = readWorkTask(store, workScope);
        String pendingId = next.pendingMutation().optString("id");
        if (!pendingId.isEmpty() && old.lastMutationId().equals(pendingId) && old.lastMutationState().equals("user_inspected"))
            next.confirmMutationInspected(pendingId);
        store.secrets.put(workTaskKey(), next.snapshot());
        dev.jun.gyeot.core.WorkFence fence = readWorkFence(store);
        JSONObject guard = fence.job(workScope);
        if (guard != null) {
            String receipt = guard.optString("receipt_id");
            if (next.lastMutationId().equals(receipt) && !next.mutationUnresolved()) {
                fence.remove(workScope); store.secrets.put(WORK_PENDING_KEY, fence.save());
            } else if (next.pendingMutation().optString("id").equals(receipt)) {
                JSONObject state = new JSONObject(next.snapshot());
                JSONObject live = state.optJSONObject("liveness");
                if (live != null) put(guard, "reason", live.optString("reason", "awaiting_acknowledgement"));
                String stopped = next.lastResult();
                if (!stopped.isBlank()) put(guard, "stop_reason", stopped.substring(0, Math.min(stopped.length(), BrowserPrompts.REQUEST_LIMIT)));
                fence.put(guard); store.secrets.put(WORK_PENDING_KEY, fence.save());
            }
        }
    }
    private void persistTask(Tab tab, Consumer<Boolean> completion) {
        if (!workEngine) { persist(completion); return; }
        if (workScope.isEmpty() || !workTaskWritable || restorePending || tab != restoreTab) {
            if (completion != null) completion.accept(false); return;
        }
        String snapshot = tab.task.snapshot();
        storageIo.execute(() -> {
            boolean saved;
            try { saveWorkTask(snapshot); saved = true; } catch (Exception failure) { saved = false; }
            final boolean durable = saved;
            main.post(() -> { taskStorageWarning = !durable; if (completion != null) completion.accept(durable); changed(); });
        });
    }
    private void settleUnsent(Pending p) {
        if (p == null) return;
        if (p != null && !p.dispatched && !p.dispatchId.isEmpty()
                && p.tab.task.settleMutation(p.dispatchId, false)) {
            p.settlingMutation = workEngine;
            persistTask(p.tab, saved -> { if (workEngine) { p.settlingMutation = false; activeWorkReceipts.remove(p.dispatchId); } });
        } else if (workEngine && !p.settlingMutation) activeWorkReceipts.remove(p.dispatchId);
    }
    private void acknowledgeMutation(Pending p, JSONObject result) {
        if (!p.mutation || !p.dispatched || p.dispatchId.isEmpty()) return;
        // Only this matching bundled-extension reply is an acknowledgement. A later read is not.
        boolean acknowledged = Boolean.TRUE.equals(result.opt("action_accepted"))
            || p.action.equals("vault_fill") && Boolean.TRUE.equals(result.opt("filled")) && Boolean.TRUE.equals(result.opt("ok"))
            // put_file: the page's own script put the file into the field and said so.
            || !p.uploadToken.isEmpty() && Boolean.TRUE.equals(result.opt("ok")) && !result.optString("attached").isEmpty();
        boolean rejectedBeforeEffect = Boolean.TRUE.equals(result.opt("stale_observation"));
        if ((acknowledged || rejectedBeforeEffect) && p.tab.task.settleMutation(p.dispatchId, acknowledged)) {
            p.settlingMutation = workEngine;
            persistTask(p.tab, saved -> { if (workEngine) { p.settlingMutation = false; activeWorkReceipts.remove(p.dispatchId); } });
        }
    }
    private static String navigationHash(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hash = new StringBuilder(); for (byte b : digest) hash.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            return hash.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    /** Trusted extension proposes before dispatch. Native GET replaces, never replays, DOM events. */
    private void acceptReadNavigation(Pending p, JSONObject reply) {
        JSONObject proof = reply.optJSONObject("navigation_proposal");
        String destination = proof == null ? "" : proof.optString("url");
        if (p.navigationProposalAccepted || !p.mutation || !Set.of("click", "press").contains(p.action)
                || !Boolean.FALSE.equals(reply.opt("action_executed")) || proof == null
                || !"GET".equals(proof.optString("method"))
                || p.tab.document.isBlank() || !p.tab.document.equals(proof.optString("document"))
                || p.port != p.tab.port || !dev.jun.gyeot.core.BrowserReadNavigation.safeHref(destination)
                || !p.tab.task.pendingMutation().optString("id").equals(p.dispatchId)) {
            finish(p, error("읽기 이동의 실제 대상을 확인하지 못했어요. 동작을 반복하지 않았어요.")); return;
        }
        p.navigationProposalAccepted = true; p.dispatched = false; p.sends++;
        p.previousDocument = p.tab.document; p.previousUrl = p.tab.url;
        p.leftPort = p.tab.port; p.leftUrl = p.tab.url; p.leftDocument = p.tab.document;
        p.navigationTarget = destination; p.navigationAction = "read_get"; p.readReceiptId = p.dispatchId;
        if (!p.tab.task.prepareReadNavigation(p.dispatchId, navigationHash(destination), navigationHash(p.previousDocument))) {
            finish(p, error("읽기 이동 기록이 바뀌어 실행하지 않았어요.")); return;
        }
        persistTask(p.tab, saved -> {
            if (!isPending(p) || !valid(p.generation)) return;
            if (!saved) { finish(p, error("읽기 이동 복구 기록을 저장하지 못해 실행하지 않았어요.")); return; }
            if (keepsFile(destination)) { fileLink(p, destination); return; }
            p.dispatched = true; p.sent = false; p.port = null; p.tab.port = null;
            p.tab.url = destination; p.tab.needsLoad = true; p.tab.loadFailed = false;
            record(p.generation, "확인된 공개 링크로 이동하는 중"); activate(p.tab);
            if (isPending(p) && valid(p.generation)) sendWhenReady(p, obj("action", "read"), p.deadline);
        });
    }
    /** File addresses a Work browser keeps instead of opening: documents, sound, video and archives (not pages, not pictures). */
    private static final Set<String> FILE_TYPES = Set.of("pdf", "hwp", "hwpx", "zip", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "mp3", "m4a", "wav", "mp4");
    /**
     * Whether the browser keeps the address as a file instead of opening it: the path names one of FILE_TYPES. A Work browser
     * keeps it as the job's file; the app's own browser saves it to the phone's 다운로드, except a PDF, which opens in its
     * viewer to be read (pdfOpened).
     */
    private boolean keepsFile(String url) {
        if (disposed || workEngine && workDownload == null) return false;
        try {
            String path = URI.create(BrowserTools.url(url)).getPath();
            int dot = path == null ? -1 : path.lastIndexOf('.');
            String type = dot > path.lastIndexOf('/') ? path.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
            return FILE_TYPES.contains(type) && (workEngine || !type.equals("pdf"));
        } catch (RuntimeException invalid) { return false; }
    }
    /**
     * An observed public link to a file, in a Work browser: the GET the click proposed is made here, as the job's download,
     * and the tab stays on its page (its document and refs unchanged), so the next link can follow at once.
     */
    private void fileLink(Pending p, String destination) {
        Tab tab = p.tab; String before = tab.task.snapshot();
        if (!tab.task.settleReadNavigation(p.readReceiptId, navigationHash(destination), navigationHash("file:" + destination + ":" + p.previousDocument))) {
            finish(p, error("파일 링크 기록이 바뀌어 받지 않았어요. 동작을 반복하지 않았어요.")); return;
        }
        p.recoveryChecked = true; p.settlingMutation = true;
        persistTask(tab, saved -> {
            p.settlingMutation = false;
            if (!saved) tab.task.restoreMutationFence(before); else activeWorkReceipts.remove(p.readReceiptId);
            if (!isPending(p) || !valid(p.generation)) return;
            if (!saved) { finish(p, error("파일 링크 기록을 저장하지 못해 받지 않았어요.")); return; }
            p.dispatched = true; record(p.generation, "파일을 받는 중");
            JSONObject result = fetchFile(tab, destination, linkLabel(tab, destination));
            put(result, "public_get_navigation_verified", true); finish(p, result);
        });
    }
    /** Fetches a file address with the browser's own network and hands the response to the job as a download. */
    private JSONObject fetchFile(Tab tab, String url, String label) {
        GeckoResult<WebResponse> fetched;
        try { fetched = new GeckoWebExecutor(runtime).fetch(new WebRequest.Builder(url).referrer(tab.url).build()); }
        catch (RuntimeException failed) { return obj("ok", false, "error", "파일을 받기 시작하지 못했어요."); }
        if (fetched == null) return obj("ok", false, "error", "파일을 받기 시작하지 못했어요.");
        fetched.accept(response -> main.post(() -> handOver(tab, response, label)),
            failed -> main.post(() -> handOver(tab, new WebResponse.Builder(url).statusCode(0).body(new java.io.ByteArrayInputStream(new byte[0])).build(), label)));
        return obj("ok", true, "file_download", true, "download_started", true, "tab", tab.id, "url", safeUrl(url), "document", tab.document, "link_text", label,
            "message", "파일 주소라 페이지를 옮기지 않고 " + (workEngine ? "이 작업의 파일로" : "휴대폰의 다운로드 폴더에") + " 받고 있어요. 탭은 지금 페이지에 그대로 있고, 지금 요소 ref도 그대로 쓸 수 있어요. 같은 파일을 다시 받지 말고 다음 링크로 이어 가세요.");
    }
    /**
     * A click on a control named for a file ("국어영역_문제지.pdf") whose script then sends the page to the file's address: in
     * a Work browser that address is fetched as the job's download and the page stays where it is, as with a link to a file,
     * so no PDF viewer opens and the next button follows at once. The click's own answer reports the file (fileInto).
     */
    private boolean scriptedFile(Tab tab, GeckoSession.NavigationDelegate.LoadRequest request) {
        Pending p = pending(tab);
        if (!workEngine || workDownload == null || disposed || request.isRedirect || request.isDirectNavigation
                || request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT
                || p == null || p.tab != tab || !valid(p.generation) || !"click".equals(p.action) || !p.dispatched
                || !p.navigationAction.isEmpty() || p.fileStarted != null || !BrowserDecisionEvidence.fileControl(tab.clickLabel)) return false;
        p.fileStarted = fetchFile(tab, request.uri, tab.clickLabel);
        record(p.generation, "파일을 받는 중");
        return true;
    }
    private static void fileInto(JSONObject value, JSONObject started) {
        if (!started.optBoolean("ok")) { put(value, "file_download_error", started.optString("error")); return; }
        put(value, "file_download", true); put(value, "download_started", true); put(value, "file_url", started.optString("url"));
        put(value, "link_text", started.optString("link_text"));
        put(value, "file_message", "누른 버튼이 파일을 열려고 해서, 페이지를 옮기지 않고 이 작업의 파일로 받고 있어요. 탭은 지금 페이지에 그대로 있어요. 같은 파일을 다시 받지 말고 다음 버튼으로 이어 가세요.");
    }
    private void handOver(Tab tab, WebResponse response, String label) {
        if (!workEngine && !disposed && live(tab)) { saveDownload(tab, response); return; }
        if (disposed || workDownload == null || !live(tab)) {
            try { if (response.body != null) response.body.close(); } catch (java.io.IOException ignored) { }
            return;
        }
        tab.downloadLabel = label == null ? "" : label;
        try { workDownload.accept(tab, response); } finally { tab.downloadLabel = ""; }
    }
    /**
     * A file in the app's own browser (the user's download, or a file an AI step opened): it goes to the phone's 다운로드 folder,
     * or music to 들퍼레/음악 when that is connected (BrowserDownloads). The tab's line says how it went, and a task working in
     * the tab hears it with its next step.
     */
    private void saveDownload(Tab tab, WebResponse response) {
        Lane own = lane(tab), task = taskUsing(tab);
        final long shown = own == null ? -1 : own.id, working = task == null ? -1 : task.id;
        BrowserDownloads.save(context, response, saved -> {
            String line = saved.optString("message");
            if (valid(shown)) { setTaskStatus(shown, line); record(shown, line); }
            Lane worker = lane(working);
            if (worker != null && valid(working)) {
                if (working != shown) record(working, line);
                JSONObject file = copy(saved); file.remove("message");
                worker.tabs.event(obj("file_saved", file, "note", saved.optBoolean("ok")
                    ? "The file was saved in the phone's 다운로드 folder (name, size). Do not download it again." : "The file was not saved: " + line));
            }
        });
    }
    /**
     * A step's load (open, or a link it followed) turned out to be a file the site sends to be saved, not a page: the tab is
     * still on the page it was on, so it goes back to that page's bridge and the step is answered now instead of waiting for a
     * page that never comes. A link followed this way settles its read-navigation record as a file link (fileLink).
     */
    private void downloadedInstead(Pending p, String uri) {
        Tab tab = p.tab; p.downloadedInstead = true;
        tab.port = p.leftPort; tab.document = p.leftDocument; tab.url = p.leftUrl.isEmpty() ? tab.url : p.leftUrl;
        tab.loading = false; tab.needsLoad = false; tab.loadFailed = false;
        JSONObject value = obj("ok", true, "file_download", true, "download_started", true, "tab", tab.id, "url", safeUrl(uri), "document", tab.document,
            "message", (workEngine ? "그 주소는 파일이라 이 작업의 파일로 받고 있어요. " : "그 주소는 파일이라 휴대폰의 다운로드 폴더에 받고 있어요. ")
                + "탭은 원래 페이지에 그대로 있고 지금 ref도 그대로 써요. 같은 파일을 다시 받지 마세요.");
        if (p.navigationAction.equals("read_get") && !p.readReceiptId.isBlank() && !p.recoveryChecked) {
            String before = tab.task.snapshot();
            if (tab.task.settleReadNavigation(p.readReceiptId, navigationHash(p.navigationTarget), navigationHash("file:" + p.navigationTarget + ":" + p.previousDocument))) {
                p.recoveryChecked = true; p.settlingMutation = true;
                persistTask(tab, saved -> {
                    p.settlingMutation = false;
                    if (!saved) tab.task.restoreMutationFence(before); else activeWorkReceipts.remove(p.readReceiptId);
                    if (!isPending(p) || !valid(p.generation)) return;
                    if (!saved) { finish(p, error("파일 링크 기록을 저장하지 못했어요. 동작을 반복하지 않았어요.")); return; }
                    p.dispatched = true; put(value, "public_get_navigation_verified", true); finish(p, value);
                });
                return;
            }
        }
        finish(p, value);
    }
    /** The label of the element with this ref on the tab's last read page; "" when there is none. Untrusted page text. */
    private static String elementLabel(Tab tab, String ref) {
        JSONArray elements = tab.lastReadObservation == null ? null : tab.lastReadObservation.optJSONArray("elements");
        for (int i = 0; elements != null && i < elements.length() && ref != null && !ref.isBlank(); i++) {
            JSONObject element = elements.optJSONObject(i);
            if (element != null && ref.equals(element.optString("ref"))) return clip(element.optString("label"));
        }
        return "";
    }
    private static String clip(String label) {
        String plain = label == null ? "" : label.replaceAll("\\s+", " ").strip();
        return plain.length() > 120 ? plain.substring(0, 120) : plain;
    }
    /** What a file arriving at this address is called on the page: its link's label, else the label of the element last clicked. */
    private static String fileLabel(Tab tab, String url) {
        String label = linkLabel(tab, url);
        return label.isEmpty() ? tab.clickLabel : label;
    }
    /** The label of the link to this address on the tab's last read page; "" when it showed none. Untrusted page text. */
    private static String linkLabel(Tab tab, String url) {
        JSONArray elements = tab.lastReadObservation == null ? null : tab.lastReadObservation.optJSONArray("elements");
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject element = elements.optJSONObject(i);
            if (element == null || element.optString("href").isBlank() || !sameNavigationUrl(element.optString("href"), url)) continue;
            return clip(element.optString("label"));
        }
        return "";
    }
    /** Exact receipt, fresh document and native URL only; arbitrary reads cannot settle effects. */
    private boolean recoverReadNavigation(Pending p, JSONObject result) {
        if (p.recoveryChecked || p.readReceiptId.isBlank() || !valid(p.generation)
                || !result.optBoolean("ok") || result.optBoolean("requires_user") || p.port == null || p.port != p.tab.port
                || result.optString("document").isBlank() || !result.optString("document").equals(p.tab.document)
                || result.optJSONArray("elements") == null || !sameNavigationUrl(p.tab.url, p.port.sender.url)
                || !safeUrl(p.tab.url).equals(result.optString("url"))) return false;
        String before = p.tab.task.snapshot();
        if (!p.tab.task.settleReadNavigation(p.readReceiptId, navigationHash(p.tab.url), navigationHash(p.tab.document))) return false;
        p.recoveryChecked = true; p.settlingMutation = workEngine;
        persistTask(p.tab, saved -> {
            p.settlingMutation = false;
            if (!saved) p.tab.task.restoreMutationFence(before);
            else if (workEngine) activeWorkReceipts.remove(p.readReceiptId);
            if (!isPending(p) || !valid(p.generation)) return;
            if (!saved) { finish(p, error("공개 페이지는 열렸지만 복구 기록 저장을 확인하지 못했어요.")); return; }
            put(result, "public_get_navigation_verified", true);
            put(result, "navigation_performed", true); finish(p, result);
        });
        return true;
    }
    /** Whether a step on this tab is a repeat-safe job's, on its own site (repeatSafeHost). */
    private boolean repeatSafe(Tab tab) {
        if (!workEngine || repeatSafeHost.isEmpty() || tab == null || tab.url == null) return false;
        try { String host = java.net.URI.create(tab.url).getHost(); return host != null && host.equalsIgnoreCase(repeatSafeHost); }
        catch (RuntimeException malformed) { return false; }
    }
    /**
     * Releases the Work fences earlier repeat-safe jobs left (REPEAT_SAFE_SCOPE: one question typed to Gemini, which may
     * safely be sent twice) when no running job holds them, as such jobs left before they took none. Any other job's fence
     * stays for the user to look at (Work 실행 확인). Native code only; done hears on the main thread whether one went.
     */
    static void releaseRepeatSafeWork(Context context, Consumer<Boolean> done) {
        AppStore store = ((GyeotApp) context.getApplicationContext()).store();
        Handler main = new Handler(Looper.getMainLooper());
        WORK_STORAGE_IO.execute(() -> {
            boolean released = false;
            try {
                dev.jun.gyeot.core.WorkFence fence = readWorkFence(store);
                boolean leftover = false;
                for (JSONObject row : fence.rows())
                    if (row.optString("job_id").startsWith(REPEAT_SAFE_SCOPE) && !activeWorkReceipts.contains(row.optString("receipt_id")))
                        leftover |= fence.remove(row.optString("job_id"));
                if (leftover) { store.secrets.put(WORK_PENDING_KEY, fence.save()); released = true; }
            } catch (Exception unreadable) { /* The fence stays. */ }
            final boolean value = released;
            if (done != null) main.post(() -> done.accept(value));
        });
    }
    private JSONObject mutationBlocked() { return mutationBlocked(null); }
    /** The tab's own unconfirmed step as a record for mutationBlocked (its receipt, action, site and request; no time). */
    private static JSONObject earlierStep(Tab tab) {
        JSONObject step = tab.task.pendingMutation();
        if (step.optString("id").isEmpty()) return null;
        put(step, "receipt_id", step.optString("id"));
        return step;
    }
    /**
     * A change refused because an earlier one's result is unknown. The fence is the tab's own (a Work job's, or this tab's):
     * other tabs and other Work jobs go on. With the earlier step's record (earlier), the answer says which step it was (when,
     * on which site, what it did, for what request), that reading still works, and how the user lifts the block: in the app's
     * browser a new instruction to that tab does it, from any surface; a Work job's one tap on its notification. The AI can
     * then look for the earlier result itself and tell the user exactly what to check.
     */
    private JSONObject mutationBlocked(JSONObject earlier) {
        JSONObject out = obj("ok", false, "requires_user", true, "error_code", "mutation_unresolved", "action_executed", false,
            "action_may_have_run", false, "previous_action_may_have_run", true, "retryable", false, "reads_allowed", true,
            "error", workEngine
                ? "이 Work 작업의 이전 변경 결과가 불확실해 현재 변경은 실행하지 않았어요. 다른 Work 작업은 그대로 해요. 읽기로 상태를 확인한 뒤 알림의 '이전 작업 확인'(또는 브라우저 메뉴 → 확인 필요한 작업)에서 직접 확인해 주세요."
                : "이 탭의 이전 변경 결과가 불확실해 현재 변경은 실행하지 않았어요. 읽기로 상태를 확인해 주세요. 이 탭에 새로 지시하면(브라우저 창·음성·퍼레 어디서든) 그 표시가 풀리고 페이지를 먼저 읽고 이어 가요.");
        if (earlier == null) return out;
        String site = siteOf(earlier.optString("url")), action = stepName(earlier.optString("action")), asked = earlier.optString("request");
        if (asked.length() > 300) asked = asked.substring(0, 300) + "…";
        long at = earlier.optLong("at");
        String when = at > 0 ? new java.text.SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(new Date(at)) + "에" : "앞서";
        put(out, "previous_step", obj("site", site, "action", earlier.optString("action"), "at", at > 0 ? at : JSONObject.NULL, "request", asked,
            "reason", earlier.optString("stop_reason", earlier.optString("reason"))));
        if (!workEngine) {
            put(out, "error", "이 탭에서 " + when + " " + site + "에서 '" + action + "'을 한 뒤 결과를 확인하지 못해서, 같은 일이 두 번 일어나지 않도록 이번 변경은 실행하지 않았어요."
                + " 페이지 읽기는 돼요: " + site + "에서 그 동작이 실제로 됐는지 먼저 읽어서 확인하세요. 이 탭에 새로 지시하면(브라우저 창·음성·퍼레 어디서든) 그 표시가 풀려요."
                + (asked.isBlank() ? "" : " 이전 요청: " + asked));
            return out;
        }
        put(out, "error", "이 Work 작업이 " + when + " " + site + "에서 '" + action + "'을 한 뒤 결과를 확인하지 못했어요. 같은 일이 두 번 일어나지 않도록 이 작업의 클릭·입력 같은 변경만 막았고(다른 Work 작업은 그대로 해요), 이번 변경은 실행하지 않았어요."
            + " 주소 열기와 페이지 읽기는 돼요: " + site + "에서 그 작업이 실제로 됐는지(이미 올라간 글·영상·초안 등) 먼저 읽어서 확인하고, 사용자에게 알림의 '이전 작업 확인'(또는 브라우저 메뉴 → 확인 필요한 작업)을 눌러 차단을 풀어 달라고 한 뒤 다시 하세요."
            + (asked.isBlank() ? "" : " 이전 요청: " + asked));
        BrowserTaskService.askWorkReview(context, earlier.optString("receipt_id"), site, action);
        return out;
    }
    private static String siteOf(String url) {
        try { String host = URI.create(url == null ? "" : url).getHost(); return host == null || host.isBlank() ? "같은 사이트" : host; }
        catch (RuntimeException malformed) { return "같은 사이트"; }
    }
    private static String stepName(String action) {
        return switch (action == null ? "" : action) {
            case "click" -> "누르기"; case "type" -> "입력"; case "select" -> "선택"; case "press" -> "키 누르기"; case "vault_fill" -> "로그인 정보 입력"; default -> "변경";
        };
    }
    private void prepareDispatch(Pending p, Runnable dispatch) {
        if (!isPending(p) || !valid(p.generation)) return;
        if (p.mutationSaved) { dispatch.run(); return; }
        if (p.preparingMutation) return;
        if (p.tab.task.mutationUnresolved()) { finish(p, mutationBlocked(earlierStep(p.tab))); return; }
        p.dispatchId = UUID.randomUUID().toString();
        if (!p.tab.task.prepareMutation(p.dispatchId, p.action)) { finish(p, mutationBlocked()); return; }
        Lane owner = lane(p.generation);
        if (owner != null) owner.ownMutations.add(p.dispatchId);
        String request = p.action.equals("vault_fill") ? "사용자가 저장된 로그인 정보 입력을 승인함" : owner == null ? "" : owner.lastRequest;
        try { p.tab.task.mutationContext(p.dispatchId, request, safeWorkUrl(p.tab.url)); }
        catch (IllegalArgumentException invalidContext) { settleUnsent(p); finish(p, obj("ok", false, "action_executed", false, "error", "변경 요청의 복구 문맥을 저장할 수 없어 실행하지 않았어요.")); return; }
        if (workEngine) activeWorkReceipts.add(p.dispatchId);
        p.tab.taskChanged = true; p.preparingMutation = true;
        Consumer<Boolean> ready = saved -> {
            p.preparingMutation = false;
            if (!isPending(p) || !valid(p.generation)) return;
            if (!saved) {
                settleUnsent(p);
                finish(p, obj("ok", false, "error_code", "mutation_persistence_failed", "action_executed", false,
                    "retryable", false, "error", "변경 동작의 복구 기록을 저장하지 못해 실행하지 않았어요. 저장 상태를 확인해 주세요.")); return;
            }
            if (!p.tab.task.pendingMutation().optString("id").equals(p.dispatchId)) {
                finish(p, mutationBlocked()); return;
            }
            p.mutationSaved = true; dispatch.run();
        };
        // A routine step needs no durable record: if the app stops mid-step, nothing is left that must not be repeated. Nor does
        // a repeat-safe job's step on its own site: doing it twice is harmless, so it takes no global fence.
        if (p.routine || p.repeatSafe) { ready.accept(true); return; }
        if (!workEngine) { persistTask(p.tab, ready); return; }
        // A Work job keeps one durable record, for its own tab: a change in another tab it opened has nowhere to be kept, so it
        // does not run, and the job is told how to go on (that address in its own tab), instead of ending on a storage error.
        if (p.tab != restoreTab && restoreTab != null && workTaskWritable && !restorePending) {
            p.preparingMutation = false; settleUnsent(p);
            finish(p, dev.jun.gyeot.core.BrowserTaskTabs.refusal("work_other_tab", "Work 작업은 자기 탭에서만 누르기·입력 같은 변경을 기록해요. 이 탭에서는 실행하지 않았어요. 읽기와 링크 이동은 돼요: 이 페이지 주소를 작업 탭에서 open 해서 이어 가세요."));
            return;
        }
        if (workScope.isEmpty() || !workTaskWritable || restorePending || p.tab != restoreTab) { ready.accept(false); return; }
        // Reserve this job's fence, then dispatch only after both encrypted records commit. Serial Work IO means a run of the
        // same job cannot observe an empty guard and submit its effect twice; another job's fence never stops this one.
        String snapshot = p.tab.task.snapshot();
        JSONObject record = obj("version", 1, "receipt_id", p.dispatchId, "job_id", workScope,
            "request", request, "url", safeWorkUrl(p.tab.url), "reason", "awaiting_acknowledgement",
            "action", p.action, "state", "awaiting_acknowledgement", "tier", "consequential", "at", System.currentTimeMillis());
        reserveWorkDispatch(p, snapshot, record, ready);
    }
    private void reserveWorkDispatch(Pending p, String snapshot, JSONObject record, Consumer<Boolean> ready) {
        if (!isPending(p) || !valid(p.generation)) return;
        storageIo.execute(() -> {
            boolean saved = false, blocked = false, waiting = false; JSONObject earlier = null;
            try {
                // Only this job's own row decides (core/WorkFence.reserve); a record from before steps were tiered that no
                // running job holds is released there, so an ordinary click does not stop later browser work.
                dev.jun.gyeot.core.WorkFence fence = readWorkFence(store);
                dev.jun.gyeot.core.WorkFence.Decision decision = fence.reserve(workScope, activeWorkReceipts);
                switch (decision.step()) {
                    case WAIT -> { waiting = true; earlier = decision.earlier(); }
                    case BLOCKED -> { blocked = true; earlier = decision.earlier(); }
                    case RESERVE -> {
                        store.secrets.put(workTaskKey(), snapshot);
                        fence.put(record); store.secrets.put(WORK_PENDING_KEY, fence.save()); saved = true;
                    }
                }
            } catch (Exception failure) { /* No durable reservation, no dispatch. */ }
            final boolean durable = saved, conflict = blocked, awaitActive = waiting; final JSONObject previous = earlier;
            main.post(() -> {
                if (!isPending(p) || !valid(p.generation)) return;
                if (awaitActive) {
                    setTaskStatus(p.generation, "이 작업의 이전 동작이 끝나기를 기다리는 중이에요");
                    main.postDelayed(() -> reserveWorkDispatch(p, snapshot, record, ready), 150);
                } else if (conflict) {
                    p.preparingMutation = false; settleUnsent(p);
                    if (isPending(p) && valid(p.generation)) finish(p, mutationBlocked(previous));
                } else ready.accept(durable);
            });
        });
    }
    private void persist() { persist(null); }
    private void persist(Consumer<Boolean> completion) {
        if (workEngine || restoring || restorePending || !tabsWritable || !transcriptWritable) {
            if (completion != null) completion.accept(false);
            return;
        }
        JSONArray urls = arr();
        for (Tab tab : tabs) try {
            if (tab.secret) continue; // never restored
            // A tab at no web address (a blank popup a page opened) is not restored; it no longer keeps every other tab from
            // being saved (BrowserTools.url threw, and the whole save was given up).
            if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) continue;
            URI u = URI.create(BrowserTools.url(tab.url));
            boolean login = BrowserTools.googleLogin(tab.url);
            // Keep interrupted task memory, never the authentication URL, query or redirect token.
            if (login && tab.task.lastRequest().isBlank() && tab.unreadTask.isBlank() && !tab.task.mutationUnresolved()) continue;
            String restoreUrl = login ? "https://www.google.com/" : BrowserTools.origin(tab.url) + (u.getRawPath() == null ? "/" : u.getRawPath());
            urls.put(obj("id", tab.id, "conversation", tab.conversationId, "url", restoreUrl, "zoom", tab.zoomPercent, "desktop", tab.desktop, "selected", tab == current,
                "task", tab.unreadTask.isEmpty() ? taskSnapshot(tab) : tab.unreadTask));
        } catch (Exception ignored) { taskStorageWarning = true; if (completion != null) completion.accept(false); return; }
        persistence.state(urls.toString(), transcript.snapshot(), saved -> main.post(() -> {
            taskStorageWarning = !saved || tabs.stream().anyMatch(tab -> !tab.unreadTask.isEmpty());
            transcriptStorageWarning = !saved;
            if (completion != null) completion.accept(saved);
            changed();
        }));
    }
    private void bind(Tab tab) {
        if (extension == null) return;
        tab.session.getWebExtensionController().setMessageDelegate(extension, new WebExtension.MessageDelegate() {
            @Override public void onConnect(WebExtension.Port port) {
                if (!live(tab)) { port.disconnect(); return; }
                if (port.sender.session != tab.session || !port.sender.isTopLevel() || !EXTENSION.equals(port.sender.webExtension.id)) { port.disconnect(); return; }
                try { BrowserTools.url(port.sender.url); } catch (Exception e) { port.disconnect(); return; }
                tab.port = port;
                port.setDelegate(new WebExtension.PortDelegate() {
                    @Override public void onPortMessage(Object message, WebExtension.Port source) {
                        if (!live(tab) || !(message instanceof JSONObject json)) return;
                        JSONObject receipt = json.optJSONObject("action_receipt");
                        if (receipt != null) {
                            Pending operation = pending(tab);
                            // A queued receipt from the original port remains valid after navigation.
                            // A new page, retired lease or other operation cannot acknowledge this click.
                            if (operation != null && valid(operation.generation) && operation.dispatched
                                    && operation.dispatchPort == source && operation.id.equals(receipt.optString("id"))
                                    && !operation.dispatchDocument.isBlank() && operation.dispatchDocument.equals(receipt.optString("document"))
                                    && Set.of("click", "press").contains(operation.action) && operation.action.equals(receipt.optString("action"))
                                    && !operation.navigationProposalAccepted && Boolean.TRUE.equals(receipt.opt("action_accepted"))) {
                                acknowledgeMutation(operation, receipt);
                                operation.actionAcknowledged = true;
                            }
                            return; // Dispatch acknowledgement is never a result/page observation.
                        }
                        if (source != tab.port) return;
                        if (json.optBoolean("ready")) { tab.document = json.optString("document"); applyZoom(tab); changed(); return; }
                        if (json.optBoolean("page_zoom")) {
                            tab.zoomFailed = !json.optBoolean("ok");
                            if (json.optBoolean("ok")) tab.appliedZoom = json.optInt("percent", -1);
                            changed();
                            if (!json.optBoolean("ok") && tab == current) { status = "페이지 확대·축소를 적용하지 못했어요."; changed(); }
                            return;
                        }
                        Pending p = pending(tab);
                        if (p != null && p.port == source && p.id.equals(json.optString("id")) && valid(p.generation)) {
                            JSONObject value = json.optJSONObject("result");
                            if (value == null) value = error("페이지 응답을 읽지 못했어요.");
                            if (value.optJSONObject("navigation_proposal") != null) {
                                acceptReadNavigation(p, value); return;
                            }
                            acknowledgeMutation(p, value);
                            // The file went into the page's field: nothing is left ready for a chooser.
                            if (!p.uploadToken.isEmpty() && value.optBoolean("ok") && !value.optString("attached").isEmpty()) { p.tab.upload = null; p.nativeTap = false; }
                            if (p.nativeTap && value.optJSONObject("tap") != null) { JSONObject at = value.optJSONObject("tap"); p.nativeTap = false; BrowserTouch.tap(p.tab.session, at.optDouble("x", -1), at.optDouble("y", -1)); }
                            if (value.optBoolean("stale_observation") && !p.rereadRejected) {
                                p.rereadRejected = true; p.sends++; p.rejectedWhy = value.optString("error");
                                record(p.generation,"바뀐 페이지의 요소를 다시 확인하는 중");
                                sendWhenReady(p, obj("action", "read"), p.deadline); return;
                            }
                            if (p.rereadRejected) { put(value, "previous_action_rejected", true); if (!p.rejectedWhy.isEmpty()) put(value, "rejected_because", p.rejectedWhy); }
                            if (p.fileStarted != null) fileInto(value, p.fileStarted);
                            if (value.optBoolean("requires_user")) setTaskStatus(p.generation,BrowserTools.observationError(value));
                            put(value, "tab", tab.id); put(value, "desktop", tab.desktop); put(value, "zoom", tab.zoomPercent); finish(p,value); changed();
                        }
                    }
                    @Override public void onDisconnect(WebExtension.Port source) {
                        if (!live(tab)) return;
                        if (tab.port == source) { tab.port = null; tab.document = ""; }
                        Pending p = pending(tab);
                        if (p != null && p.port == source && p.sent && valid(p.generation)) observeNavigation(p);
                    }
                });
            }
        }, NATIVE);
    }
    private void backgroundDisplay(Tab tab) {
        if (visible && tab == current || (!rendering(tab) && !store.voiceActive && !voiceChatHere()) || tab.display != null || !tab.session.isOpen()) return;
        // A real offscreen surface keeps layout and viewport-based controls available without an Activity.
        int width = Math.min(1080, context.getResources().getDisplayMetrics().widthPixels);
        int height = Math.min(1920, context.getResources().getDisplayMetrics().heightPixels);
        tab.surface = android.media.ImageReader.newInstance(Math.max(360, width), Math.max(640, height), android.graphics.PixelFormat.RGBA_8888, 2);
        tab.surface.setOnImageAvailableListener(reader -> { try (android.media.Image image = reader.acquireLatestImage()) { } catch (Exception ignored) { } }, main);
        try { tab.display = tab.session.acquireDisplay(); }
        catch (IllegalStateException stillAttached) {
            // GeckoView may still own the old visible tab until its next frame.
            // Leave pending tools intact and retry after the observer releases it.
            tab.surface.close(); tab.surface = null;
            main.postDelayed(() -> { if (live(tab) && working(tab)) backgroundDisplay(tab); }, 50);
            return;
        }
        tab.display.surfaceChanged(new GeckoDisplay.SurfaceInfo.Builder(tab.surface.getSurface()).size(Math.max(360, width), Math.max(640, height)).build());
    }
    private void releaseDisplay(Tab tab) {
        if (tab.display != null) { tab.display.surfaceDestroyed(); tab.session.releaseDisplay(tab.display); tab.display = null; }
        if (tab.surface != null) { tab.surface.close(); tab.surface = null; }
    }
    JSONObject tabList() {
        JSONArray list = arr();
        for (Tab t : tabs) list.put(obj("tab", t.id, "title", BrowserTools.googleLogin(t.url) ? "Google 로그인" : t.title, "url", safeUrl(t.url), "selected", t == current, "desktop", t.desktop, "zoom", t.zoomPercent));
        return obj("ok", true, "tabs", list, "working_tab", current == null ? "" : current.id);
    }
    /** The open tabs as a task sees them: its own, the one it is on, those it opened, and those another task uses (busy). */
    private JSONObject tabList(Lane l) {
        JSONObject value = tabList();
        JSONArray list = value.optJSONArray("tabs");
        Tab on = live(l.tabs.focus()) ? l.tabs.focus() : l.owner;
        for (int i = 0; list != null && i < list.length() && i < tabs.size(); i++) {
            JSONObject row = list.optJSONObject(i); Tab t = tabs.get(i);
            put(row, "own", t == l.owner); put(row, "current", t == on);
            if (l.tabs.opened(t)) put(row, "opened_by_task", true);
            Lane other = taskUsing(t);
            if (other != null && other != l) put(row, "busy", true);
            if (t.secret) put(row, "secret", true);
        }
        put(value, "working_tab", on.id); put(value, "own_tab", l.owner.id);
        return value;
    }
    private static String hostOf(String url) { String host = dev.jun.gyeot.core.BrowserJournal.host(url); return host.isEmpty() ? "새 페이지" : host; }
    static String safeUrl(String url) { try { URI u = URI.create(BrowserTools.url(url)); return BrowserTools.origin(url) + (BrowserTools.googleLogin(url) ? "" : u.getRawPath()); } catch (Exception e) { return ""; } }
    static JSONObject error(String message) { return obj("ok", false, "error", message); }
    /** A spoken conversation is going on with the browser (VoiceTargets.browser): its page stays live to be read while hidden. */
    private boolean voiceChatHere() { VoiceChat chat = store.voiceChat; return chat != null && "browser".equals(chat.target.surface()); }
    private static boolean sameNavigationUrl(String left, String right) {
        try { return URI.create(BrowserTools.url(left)).normalize().equals(URI.create(BrowserTools.url(right)).normalize()); }
        catch (IllegalArgumentException invalid) { return false; }
    }
    private void navigationCommitted(Tab tab, String url) {
        Pending p = pending(tab);
        if (p == null || p.tab != tab || p.navigationAction.isEmpty() || !valid(p.generation)) return;
        boolean expected = p.navigationAction.equals("read_get") ? sameNavigationUrl(url, p.navigationTarget) : p.navigationAction.equals("open")
            ? sameNavigationUrl(url, p.navigationTarget) || tab.acceptedRedirectUrls.contains(url)
            : !sameNavigationUrl(url, p.previousUrl);
        p.committedUrl = expected ? url : "";
    }
    void execute(JSONObject input, long lease, Consumer<JSONObject> callback) { execute(input, lease, false, callback); }
    /**
     * routine: the agent's own gate classified this step routine (a link, tab, menu or file control: repeating it changes
     * nothing). Such a step is never fenced: not across Work jobs, and not after it ends. Only app code passes true.
     */
    void execute(JSONObject input, long lease, boolean routine, Consumer<JSONObject> callback) {
        if (!valid(lease)) { callback.accept(error("작업이 중지됐어요.")); return; }
        Lane l=lane(lease);
        if (restorePending) { main.postDelayed(() -> execute(input, lease, callback), 50); return; }
        JSONObject args;
        try { args = BrowserTools.validate(input); } catch (Exception e) { callback.accept(error(e.getMessage())); return; }
        String action = args.optString("action");
        if (action.equals("stop")) { l.paused = true; stopTask(lease,"AI 작업을 중지했어요"); callback.accept(obj("ok", true, "stopped", true)); return; }
        if (l.paused) { callback.accept(obj("ok", false, "requires_user", true, "error", "직접 조작 모드예요. 브라우저에서 AI 계속을 누르거나 새 지시를 입력해 주세요.")); return; }
        if (l.pending != null) { callback.accept(error("이전 브라우저 동작이 끝난 뒤 다시 요청해 주세요.")); return; }
        if (action.equals("tabs")) { callback.accept(tabList(l)); return; }
        if (action.equals(dev.jun.gyeot.core.BrowserLook.ACTION)) { look(lease, routine, args, callback); return; }
        if (action.equals("open_tab")) { openTab(l, lease, routine, args, callback); return; }
        // Several tabs per task (준: "쓸데 없는 제한이 너무 많아"): a step goes to the tab it names, else to the tab the task is on.
        Tab tab = live(l.tabs.focus()) ? l.tabs.focus() : l.owner;
        if (!args.optString("tab").isBlank()) tab = tab(args.optString("tab"));
        if (action.equals("close")) {
            JSONObject refused = l.tabs.closing(tab); // only a tab this task opened
            if (refused != null) { callback.accept(refused); return; }
            close(tab); callback.accept(tabList(l)); return;
        }
        {
            // The task works in that tab from now on, unless another running task uses it (one task per tab). A secret tab's
            // pages never go into an ordinary tab's kept conversation: a task is given there itself.
            Lane other = taskUsing(tab);
            JSONObject refused = tab != null && tab.secret && !l.owner.secret && !l.tabs.uses(tab)
                ? dev.jun.gyeot.core.BrowserTaskTabs.refusal("secret_tab", "시크릿 탭의 내용은 이 탭의 대화에 남기지 않아요. 그 탭에서 따로 맡겨 주세요.")
                : l.tabs.use(tab, other != null && other != l);
            if (refused != null) { callback.accept(refused); return; }
        }

        boolean observedReadNavigation = action.equals("open") && dev.jun.gyeot.core.BrowserReadNavigation.allowed(tab.lastReadObservation, tab.document, args.optString("url"));
        JSONObject userNavigation = BrowserTools.explicitNavigation(l.lastAsk.isBlank() ? l.lastRequest : l.lastAsk);
        boolean explicitBack = action.equals("back") && args.optBoolean("navigation_only") && tab.back
            && userNavigation != null && "back".equals(userNavigation.optString("action"));
        if (tab.task.mutationUnresolved() && !Set.of("read", "scroll", "switch").contains(action) && !observedReadNavigation && !explicitBack) {
            // The running task's own step whose confirmation never came (a page busy uploading, a receipt lost) does not end
            // the task: the page is read first and the task decides again from what it shows; once it has, the step is
            // settled and work goes on. Another task's unconfirmed step stays fenced in this tab only: a new instruction to the
            // tab lifts it (releaseForNewRequest), a Work job's the user's check of its notification.
            String unresolved = tab.task.pendingMutation().optString("id");
            if (!l.ownMutations.contains(unresolved)) { callback.accept(mutationBlocked(earlierStep(tab))); return; }
            if (!unresolved.equals(l.observedUncertain)) {
                execute(obj("action", "read"), lease, false, value -> {
                    put(value, "action_executed", false); put(value, "previous_action_rejected", true); put(value, "earlier_step_unconfirmed", true);
                    put(value, "replan_hint", "Nothing was executed now. The step before this one was sent but the page never confirmed it; this fresh page shows what happened. "
                        + "If it already took effect (a file attached, a form saved, a post made), go on from here and never repeat it. Choose again with these refs.");
                    callback.accept(value);
                });
                return;
            }
            if (!tab.task.settleObservedByTask(unresolved)) { callback.accept(mutationBlocked()); return; }
            l.observedUncertain = ""; tab.taskChanged = true;
            persistTask(tab, saved -> { if (workEngine) activeWorkReceipts.remove(unresolved); });
        }
        // Only explicit native UI selection changes the visible conversation: a task's other tabs open and work beside it.
        if (!extensionError.isBlank()) { callback.accept(obj("ok", false, "error_code", "bridge_install_failed", "error", extensionError)); return; }
        // A PDF in the viewer whose words were read: a read shows them, a scroll moves through them (pdfPage).
        if (!workEngine && pdfShown(tab) && Set.of("read", "scroll").contains(action)) {
            callback.accept(pdfPage(tab, action.equals("scroll") ? args.optString("direction", "down") : "")); return;
        }
        if (action.equals("open") && keepsFile(args.optString("url"))) { record(lease, "파일을 받는 중"); callback.accept(fetchFile(tab, args.optString("url"), linkLabel(tab, args.optString("url")))); return; }
        if (action.equals("back") && !tab.back) { callback.accept(obj("ok", false, "error_code", "no_history", "action_executed", false, "retryable", false, "error", "돌아갈 이전 페이지가 없어요. 이동할 주소를 알려 주세요.")); return; }
        // 권한 모드 '읽기만': the AI reads, scrolls, follows links and opens pages, and never types, chooses or presses on one
        // (a key that only moves or selects, QUIET_KEYS, changes nothing and goes through).
        if (readOnly() && (Set.of("type", "select", "attach").contains(action) || action.equals("press") && !BrowserTools.QUIET_KEYS.contains(args.optString("text"))
                || action.equals("click") && !routine)) {
            callback.accept(obj("ok", false, "error_code", "read_only_mode", "action_executed", false, "retryable", false,
                "error", "읽기만 모드예요: 페이지에 입력하거나 고르거나 누르는 동작은 하지 않아요. 읽기·스크롤·링크 이동으로만 이어 가고, 필요하면 사용자에게 AI 메뉴 → 권한 모드에서 '조작 허용'으로 바꿔 달라고 말해 주세요.")); return;
        }
        if (action.equals("attach")) { callback.accept(stageUpload(tab, lease, args.optString("file"))); return; }
        if (action.equals("click")) tab.clickLabel = elementLabel(tab, args.optString("ref"));
        // A point on a drawing is read from the last look's picture of this page: its size turns it into the page's pixels.
        if (action.equals("click") && args.has("x")) {
            if (tab.lookWidth <= 0 || !tab.lookDocument.equals(args.optString("document"))) {
                // Nothing is pressed; the planner gets the page again and why, and goes on (an error here would end its task).
                execute(obj("action", "read", "tab", tab.id), lease, false, value -> {
                    put(value, "action_executed", false); put(value, "previous_action_rejected", true);
                    put(value, "rejected_because", "x and y are pixels of a look picture of this page, and there is none since it changed or scrolled. Use look first, then click with x and y read from that picture.");
                    callback.accept(value);
                });
                return;
            }
            put(args, "picture_width", tab.lookWidth); put(args, "picture_height", tab.lookHeight);
        }
        if (action.equals("scroll")) tab.lookDocument = "";
        // Control+v pastes what this task copied (its own clipboard), never the phone's.
        if (action.equals("press") && args.optString("text").matches("(?:Control|Meta)\\+v")) put(args, "paste", l.clipboard);
        Pending p = new Pending(); p.id = Long.toString(++sequence); p.tab = tab; p.generation = lease; p.callback = callback; p.action = action; p.readReceiptId = tab.task.pendingMutation().optString("id");
        p.routine = routine; p.repeatSafe = repeatSafe(tab);
        if (args.optBoolean("navigation_only") && Set.of("open", "back").contains(action)) {
            p.navigationAction = action; p.previousDocument = tab.document; p.previousUrl = tab.url; p.navigationTarget = args.optString("url");
        }
        p.mutation = Set.of("click", "type", "select", "press").contains(action);
        p.deadline = android.os.SystemClock.uptimeMillis() + 20000;
        tab.automationInput = true;
        l.pending = p; if (!action.equals("read")) record(lease,BrowserTools.actionLabel(action));
        if (Set.of("open", "back", "forward", "reload", "set_mode").contains(action)) p.dispatched = true;
        if (action.equals("open")) { p.leftPort = tab.port; p.leftUrl = tab.url; p.leftDocument = tab.document; tab.url = args.optString("url"); tab.needsLoad = true; }
        if (action.equals("set_mode")) changeDesktop(tab, args.optString("mode").equals("desktop"));
        activate(tab);
        if (l.pending != p || !valid(lease)) return; // Native loading can fail synchronously.
        switch (action) {
            case "open" -> { tab.port = null; args = obj("action", "read"); }
            case "back" -> { if (tab.back) { tab.loadFailed = false; tab.port = null; tab.session.goBack(); } args = obj("action", "read"); }
            case "forward" -> { if (tab.forward) { tab.loadFailed = false; tab.port = null; tab.session.goForward(); } args = obj("action", "read"); }
            case "reload" -> { tab.loadFailed = false; tab.port = null; tab.session.reload(); args = obj("action", "read"); }
            case "switch", "set_mode" -> args = obj("action", "read");
        }
        // A file is ready for this tab: it goes straight into the page's file field (put_file), the way automation puts a file
        // in, so no chooser has to open — an offscreen tab has no one to touch it. The bytes go to the page first, in pieces;
        // a page with no file field gets the old real tap (its chooser takes the file, stagedUpload).
        if (action.equals("click") && tab.upload != null && android.os.SystemClock.uptimeMillis() <= tab.uploadUntil) {
            dev.jun.gyeot.core.BrowserUploads.Entry file = tab.upload; Tab target = tab;
            String token = UUID.randomUUID().toString(); p.uploadToken = token; p.nativeTap = true;
            JSONObject put = obj("action", "put_file", "ref", args.optString("ref"), "document", args.optString("document"), "token", token,
                "name", file.name(), "type", file.mime(), "native_tap", true);
            p.deadline = android.os.SystemClock.uptimeMillis() + 240_000;
            record(lease, "파일을 페이지로 보내는 중 · " + file.name());
            streamUpload(target, file, token, () -> { if (isPending(p) && valid(p.generation)) { changed(); sendWhenReady(p, put, p.deadline); } },
                why -> { if (isPending(p) && valid(p.generation)) finish(p, obj("ok", false, "action_executed", false, "retryable", true, "error", why)); });
            changed(); return;
        }
        changed(); sendWhenReady(p, args, p.deadline);
    }
    private boolean isPending(Pending p){Lane l=lane(p.generation);return l!=null&&l.pending==p;}
    /**
     * Where the browser screen draws a tab it shows (BrowserActivity's GeckoView, or the one beside it in 화면 분할), for look;
     * null, or a null answer, when no screen shows it. A tab out of sight draws on its own surface (tab.display).
     */
    java.util.function.Function<Tab, GeckoResult<android.graphics.Bitmap>> screenPixels;
    private static final java.util.concurrent.ExecutorService LOOK_IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-browser-look"); t.setDaemon(true); return t; });
    /**
     * look (BrowserLook): the page read as read does, then the tab as it is drawn now, as a picture the planner's next request
     * carries: a chart's candles and lines are drawn on a canvas no text holds (준: "트레이딩뷰 조작실패"). The picture is a
     * JPEG at most BrowserLook.LONG_SIDE on its long side, encoded off the main thread; a look that cannot take one still gives
     * the read, saying why (look_failed). What the read keeps from the AI is painted over first (the read's masks, placed by
     * BrowserLook.cover): the login, code and captcha boxes, card and account fields, payment and sign-in windows. A picture
     * whose covers cannot be placed for sure is not sent.
     */
    private void look(long lease, boolean routine, JSONObject args, Consumer<JSONObject> callback) {
        JSONObject read = copy(args); put(read, "action", "read"); put(read, "masks", true);
        execute(read, lease, routine, value -> {
            // Where the picture is painted over: the engine's own, never in what the planner reads.
            // The app's own PDF view has no page form to cover.
            JSONObject masks = value.optBoolean("pdf") ? obj("width", 1, "height", 1, "boxes", arr()) : value.optJSONObject("masks"); value.remove("masks");
            Tab tab = tab(value.optString("tab"));
            if (!value.optBoolean("ok") || value.optBoolean("requires_user") || value.optString("document").isBlank() || tab == null || !live(tab)) { callback.accept(value); return; }
            if (masks == null) { put(value, "look_failed", "페이지에서 가릴 칸(로그인·인증·카드 입력)을 확인하지 못해 그림을 찍지 않았어요. 다시 look 하거나 글과 요소로 이어 가세요."); callback.accept(value); return; }
            GeckoResult<android.graphics.Bitmap> shot = null;
            try {
                if (tab.display != null) shot = tab.display.capturePixels();
                else if (screenPixels != null) shot = screenPixels.apply(tab);
            } catch (RuntimeException unavailable) { shot = null; }
            if (shot == null) { put(value, "look_failed", "이 탭이 지금 그려지고 있지 않아 그림을 찍지 못했어요. 글과 요소로 이어 가세요."); callback.accept(value); return; }
            String document = value.optString("document");
            shot.accept(bitmap -> {
                if (bitmap == null) { put(value, "look_failed", "탭의 그림을 받지 못했어요."); callback.accept(value); return; }
                LOOK_IO.execute(() -> {
                    String data = "", why = "탭의 그림을 만들지 못했어요."; int[] size = dev.jun.gyeot.core.BrowserLook.size(bitmap.getWidth(), bitmap.getHeight()); int covered = 0;
                    android.graphics.Bitmap scaled = null, sent = null;
                    try {
                        int[][] boxes = dev.jun.gyeot.core.BrowserLook.cover(masks, size[0], size[1]);
                        if (boxes == null) why = "그림이 화면과 모양이 달라 가릴 칸(로그인·인증·카드 입력)의 자리를 맞출 수 없어 보내지 않았어요. 글과 요소로 이어 가세요.";
                        else {
                            scaled = size[0] == bitmap.getWidth() && size[1] == bitmap.getHeight() ? bitmap : android.graphics.Bitmap.createScaledBitmap(bitmap, size[0], size[1], true);
                            sent = boxes.length == 0 || scaled.isMutable() ? scaled : scaled.copy(android.graphics.Bitmap.Config.ARGB_8888, true);
                            if (sent != null && boxes.length > 0) {
                                android.graphics.Canvas canvas = new android.graphics.Canvas(sent);
                                android.graphics.Paint grey = new android.graphics.Paint(); grey.setColor(0xFF6B6F76); grey.setStyle(android.graphics.Paint.Style.FILL);
                                for (int[] box : boxes) canvas.drawRect(box[0], box[1], box[2], box[3], grey);
                                covered = boxes.length;
                            }
                            if (sent != null) {
                                java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
                                sent.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, jpeg);
                                data = android.util.Base64.encodeToString(jpeg.toByteArray(), android.util.Base64.NO_WRAP);
                            }
                        }
                    } catch (RuntimeException | OutOfMemoryError failed) { data = ""; }
                    finally {
                        if (sent != null && sent != scaled && sent != bitmap) sent.recycle();
                        if (scaled != null && scaled != bitmap) scaled.recycle();
                        bitmap.recycle();
                    }
                    String picture = data, failed = why; int hidden = covered;
                    main.post(() -> {
                        if (picture.isEmpty()) { put(value, "look_failed", failed); callback.accept(value); return; }
                        if (live(tab)) { tab.lookDocument = document; tab.lookWidth = size[0]; tab.lookHeight = size[1]; }
                        put(value, "picture_data", picture); put(value, "picture_mime", "image/jpeg"); put(value, "picture_width", size[0]); put(value, "picture_height", size[1]);
                        if (hidden > 0) put(value, "picture_covered", hidden);
                        callback.accept(value);
                    });
                });
            }, failure -> { put(value, "look_failed", "탭의 그림을 찍지 못했어요" + (failure == null || failure.getMessage() == null ? "." : ": " + failure.getMessage())); callback.accept(value); });
        });
    }
    /**
     * open_tab: the address opens in a new tab beside the user's (the screen stays on the tab they look at), the task works
     * there next and may close it; a secret tab's task opens a secret tab. A file's address is kept without a tab (keepsFile).
     */
    private void openTab(Lane l, long lease, boolean routine, JSONObject args, Consumer<JSONObject> callback) {
        String url = args.optString("url");
        Tab from = live(l.tabs.focus()) ? l.tabs.focus() : l.owner;
        if (keepsFile(url)) { record(lease, "파일을 받는 중"); callback.accept(fetchFile(from, url, linkLabel(from, url))); return; }
        if (blockSecurityLink(url)) { callback.accept(dev.jun.gyeot.core.BrowserTaskTabs.refusal("security_link", "휴대폰 보안이 막은 주소라 열지 않았어요. " + status)); return; }
        Tab shown = current, opened; long epoch = viewEpoch;
        try { opened = newTab(url, false, l.owner.secret); }
        catch (RuntimeException refused) {
            callback.accept(dev.jun.gyeot.core.BrowserTaskTabs.refusal("tab_not_opened", message(refused, "새 탭을 열지 못했어요.") + " 지금 탭에서 open으로 이어 가세요.")); return;
        }
        if (shown != null && live(shown)) { current = shown; viewEpoch = epoch; showTaskState(); }
        opened.desktop = from.desktop; opened.zoomPercent = from.zoomPercent; opened.opener = from; desktopSettings(opened);
        l.tabs.opened(opened, null);
        record(lease, "새 탭 · " + hostOf(url));
        persist(); changed();
        execute(obj("action", "open", "url", url, "tab", opened.id), lease, routine, value -> { put(value, "tab_opened", true); callback.accept(value); });
    }
    /** The tab shows a PDF in the viewer whose words were read for this navigation (pdfOpened, BrowserPdfText). */
    private static boolean pdfShown(Tab tab) {
        return tab.port == null && tab.pdfText != null && tab.pdfText.optBoolean("ok") && tab.pdfTextEpoch == tab.navigationEpoch && tab.pdfEpoch == tab.navigationEpoch;
    }
    /** A PDF's words are given this many characters at a time, as a page's text is. */
    private static final int PDF_WINDOW = 12000;
    /** The PDF's words from where the task reads (a scroll moves a window down or up), with what lies above and below. */
    private JSONObject pdfPage(Tab tab, String direction) {
        String text = tab.pdfText.optString("text");
        int before = tab.pdfOffset;
        if ("down".equals(direction) && tab.pdfOffset + PDF_WINDOW < text.length()) tab.pdfOffset += PDF_WINDOW;
        else if ("up".equals(direction)) tab.pdfOffset = Math.max(0, tab.pdfOffset - PDF_WINDOW);
        int from = Math.min(tab.pdfOffset, text.length()), to = Math.min(text.length(), from + PDF_WINDOW);
        int pages = tab.pdfText.optInt("pages"), read = tab.pdfText.optInt("pages_read", pages);
        JSONObject page = obj("ok", true, "pdf", true, "tab", tab.id, "url", safeUrl(tab.url), "title", tab.title, "document", tab.document,
            "elements", arr(), "text", text.substring(from, to), "pages", pages, "pages_read", read, "text_from", from, "text_length", text.length(),
            "more_below", to < text.length(), "more_above", from > 0, "desktop", tab.desktop, "zoom", tab.zoomPercent,
            "message", "PDF 문서의 글이에요(휴대폰의 PDF 읽기로 꺼냈어요). 화면은 PDF 보기 그대로예요."
                + (to < text.length() ? " 뒤에 더 있어요: scroll down으로 이어 읽어요." : "")
                + (tab.pdfText.optBoolean("truncated") ? " 아주 긴 문서라 앞쪽 " + read + "쪽까지만 읽었어요." : ""));
        if (!direction.isEmpty()) put(page, "scroll", obj("moved", tab.pdfOffset != before, "what", "pdf_text"));
        return page;
    }
    /** A step on a tab whose PDF viewer has no bridge: its words when they were read (the app's own browser), else why not. */
    private JSONObject pdfAnswer(Pending p, JSONObject args) {
        Tab tab = p.tab;
        if (workEngine || tab.pdfText == null || tab.pdfTextEpoch != tab.navigationEpoch) return pdfResult(tab, false);
        if (!tab.pdfText.optBoolean("ok")) return obj("ok", false, "pdf", true, "tab", tab.id, "url", safeUrl(tab.url),
            "error_code", tab.pdfText.optString("error_code", "pdf_unreadable"), "retryable", false, "error", tab.pdfText.optString("error"));
        JSONObject page = pdfPage(tab, "");
        if (!"read".equals(args.optString("action"))) {
            put(page, "action_executed", false);
            put(page, "note", "PDF 보기 화면이라 누르거나 입력할 곳이 없어요. 읽기와 스크롤만 돼요: 다른 페이지는 open 하거나 back 하세요.");
        }
        if (p.recoveryChecked && p.navigationAction.equals("read_get")) put(page, "public_get_navigation_verified", true);
        return page;
    }
    /**
     * The app's own browser reads the words of the PDF in the viewer (its own copy, PdfFileSaver, read by BrowserPdfText) so a
     * task can read it while the page stays shown. Returns whether reading began; the waiting step is answered by it (pdfAnswer).
     */
    private boolean readPdf(Tab tab, long epoch) {
        if (workEngine || disposed || !BrowserPdfText.available()) return false;
        GeckoResult<WebResponse> kept;
        try { kept = tab.session.getPdfFileSaver().save(); } catch (RuntimeException unavailable) { return false; }
        if (kept == null) return false;
        tab.pdfReading++;
        Runnable done = () -> { tab.pdfReading = Math.max(0, tab.pdfReading - 1); changed(); };
        kept.accept(response -> BrowserPdfText.read(context, response, text -> main.post(() -> {
            if (live(tab) && tab.navigationEpoch == epoch) {
                tab.pdfText = text; tab.pdfTextEpoch = epoch; tab.pdfOffset = 0;
                if (text.optBoolean("ok")) tab.document = "pdf-" + UUID.randomUUID();
            }
            done.run();
        })), failed -> main.post(done));
        return true;
    }
    private void sendWhenReady(Pending p, JSONObject args, long deadline) {
        if (!isPending(p) || !valid(p.generation) || p.pdfAnswered) return;
        if (lane(p.generation).paused) { finish(p,error("브라우저 작업이 중지됐어요.")); return; }
        if (!extensionError.isBlank()) { finish(p,obj("ok", false, "error_code", "bridge_install_failed", "error", extensionError)); return; }
        if (p.tab.loadFailed) { finish(p,readinessFailure(p, "page_load_failed", "페이지를 열지 못했어요. 주소와 연결을 확인해 주세요.")); return; }
        // The DOM bridge is ready at document_end. Images/ads may still be loading;
        // they must not hold up reading or interacting with an already available page.
        boolean navigationReady = p.navigationAction.isEmpty() || !p.committedUrl.isBlank() && p.tab.port != null
            && sameNavigationUrl(p.tab.url, p.committedUrl) && sameNavigationUrl(p.tab.port.sender.url, p.committedUrl);
        if (navigationReady && p.tab.port != null && !p.tab.document.isBlank() && !p.tab.needsLoad) {
            if (p.mutation && !args.optString("action").equals("read") && !p.mutationSaved) {
                prepareDispatch(p, () -> sendWhenReady(p, args, deadline)); return;
            }
            p.port = p.tab.port; p.sent = true;
            if (p.mutation && !args.optString("action").equals("read")) {
                p.dispatched = true; p.dispatchPort = p.port; p.dispatchDocument = p.tab.document;
            }
            p.observingNavigation = false;
            int attempt = ++p.sends;
            try { p.port.postMessage(obj("id", p.id, "args", args)); }
            catch (Exception e) { finish(p, obj("ok", false, "action_may_have_run", p.dispatched, "error", "페이지 연결이 바뀌었어요. 동작을 반복하지 말고 먼저 페이지를 확인해 주세요.")); return; }
            main.postDelayed(() -> {
                if (isPending(p) && p.sends == attempt) {
                    if (p.port != p.tab.port && android.os.SystemClock.uptimeMillis() < p.deadline) observeNavigation(p);
                    else finish(p,obj("ok", false, "action_may_have_run", p.dispatched, "error", "페이지 응답을 확인하지 못했어요. 동작을 반복하지 말고 먼저 페이지를 다시 읽어 주세요."));
                }
            }, 6000);
        } else if (p.tab.port == null && p.tab.pdfEpoch == p.tab.navigationEpoch && p.tab.pdfSaving == 0 && p.tab.pdfReading == 0) finish(p, pdfAnswer(p, args));
        // A PDF still being kept turns back to its page when kept, and one being read is answered with its words: wait for
        // those a while longer than for a page.
        // A read that finds no page to read (a black screen: the page's process ended, its script never came back) loads the
        // page again once and waits for it, instead of telling the user to come back later.
        else if (android.os.SystemClock.uptimeMillis() >= deadline && extension != null && !p.reloadedForRead && !p.dispatched
                && "read".equals(args.optString("action")) && p.tab.pdfSaving == 0 && p.tab.pdfReading == 0) {
            p.reloadedForRead = true; record(p.generation, "페이지가 응답하지 않아 다시 불러오는 중");
            p.tab.port = null; p.tab.document = ""; p.tab.loading = false; p.tab.loadFailed = false;
            if (p.tab.session.isOpen()) p.tab.session.reload(); else { p.tab.needsLoad = true; activate(p.tab); }
            long more = android.os.SystemClock.uptimeMillis() + 25_000; p.deadline = Math.max(p.deadline, more);
            main.postDelayed(() -> sendWhenReady(p, args, more), 300);
        }
        else if (android.os.SystemClock.uptimeMillis() >= ((p.tab.pdfSaving > 0 || p.tab.pdfReading > 0) && p.tab.pdfEpoch == p.tab.navigationEpoch ? deadline + 90_000 : deadline)) finish(p,readinessFailure(p, extension == null ? "bridge_not_ready" : "page_not_ready", "페이지를 다시 불러와도 읽지 못했어요. 주소창 옆 새로고침을 한 번 눌러 준 뒤 다시 맡겨 주세요."));
        else { if (p.tab.port == null) askPdf(p.tab); main.postDelayed(() -> sendWhenReady(p, args, deadline), 150); }
    }
    /**
     * A PDF opens in Gecko's own PDF viewer, where the page bridge never runs, so a read would wait for nothing. While a
     * tab has no bridge, ask Gecko (at most every 700 ms) whether its document is that viewer.
     */
    private void askPdf(Tab tab) {
        long now = android.os.SystemClock.uptimeMillis();
        if (tab.pdfAsking || now - tab.pdfAskedAt < 700 || tab.needsLoad || tab.loadFailed || tab.pdfEpoch == tab.navigationEpoch || !tab.session.isOpen()) return;
        tab.pdfAsking = true; tab.pdfAskedAt = now; long epoch = tab.navigationEpoch;
        GeckoResult<Boolean> asked;
        try { asked = tab.session.isPdfJs(); } catch (RuntimeException unavailable) { tab.pdfAsking = false; return; }
        if (asked == null) { tab.pdfAsking = false; return; }
        asked.accept(pdf -> main.post(() -> {
            tab.pdfAsking = false;
            if (Boolean.TRUE.equals(pdf) && live(tab) && tab.navigationEpoch == epoch && tab.port == null && tab.pdfEpoch != epoch) pdfOpened(tab, epoch);
        }), failed -> main.post(() -> tab.pdfAsking = false));
    }
    /**
     * The tab's document is a PDF in Gecko's viewer. A Work browser keeps the PDF itself as the job's download (the
     * same as a file the site sends to be saved) and, once it is kept, goes back to the page it came from so the job
     * goes on from a page it can read; the operation waiting on this tab is answered now instead of timing out.
     */
    private void pdfOpened(Tab tab, long epoch) {
        tab.pdfEpoch = epoch;
        boolean saving = false;
        // The app's own browser: the PDF stays shown and its words are read for the task (the step waits for them).
        boolean reading = readPdf(tab, epoch);
        if (workEngine && workDownload != null && !disposed) {
            GeckoResult<WebResponse> kept;
            try { kept = tab.session.getPdfFileSaver().save(); } catch (RuntimeException unavailable) { kept = null; }
            if (kept != null) {
                saving = true; tab.pdfSaving++;
                kept.accept(response -> main.post(() -> deliverPdf(tab, epoch, response)),
                    failed -> main.post(() -> { tab.pdfSaving = Math.max(0, tab.pdfSaving - 1); changed(); }));
            }
        }
        Pending p = pending(tab);
        if (p == null || p.tab != tab || !valid(p.generation)) { changed(); return; }
        if (!reading) p.pdfAnswered = true;
        // An observed public link that opened a PDF arrived where it was proposed to go: the viewer is the new document there.
        if (p.navigationAction.equals("read_get") && !p.readReceiptId.isBlank() && !p.recoveryChecked && sameNavigationUrl(tab.url, p.navigationTarget)) {
            String before = tab.task.snapshot();
            if (tab.task.settleReadNavigation(p.readReceiptId, navigationHash(p.navigationTarget), navigationHash("pdf:" + epoch + ":" + tab.url))) {
                p.recoveryChecked = true; p.settlingMutation = workEngine;
                JSONObject result = pdfResult(tab, saving);
                persistTask(tab, saved -> {
                    p.settlingMutation = false;
                    if (!saved) tab.task.restoreMutationFence(before);
                    else if (workEngine) activeWorkReceipts.remove(p.readReceiptId);
                    if (!isPending(p) || !valid(p.generation)) return;
                    if (!saved) { finish(p, error("PDF 문서는 열렸지만 복구 기록 저장을 확인하지 못했어요.")); return; }
                    if (reading) return; // its words answer the step once read (sendWhenReady → pdfAnswer)
                    put(result, "public_get_navigation_verified", true); finish(p, result);
                });
                return;
            }
        }
        if (reading) { changed(); return; }
        finish(p, pdfResult(tab, saving));
    }
    private void deliverPdf(Tab tab, long epoch, WebResponse response) {
        Runnable kept = () -> main.post(() -> {
            tab.pdfSaving = Math.max(0, tab.pdfSaving - 1);
            // Back to the page the PDF was opened from, once the file is kept; a PDF opened directly has none and stays.
            if (live(tab) && tab.pdfSaving == 0 && returnsFromPdf(tab, epoch)) { tab.loadFailed = false; tab.port = null; tab.session.goBack(); }
            changed();
        });
        java.io.InputStream body = response.body;
        if (disposed || workDownload == null || !live(tab) || body == null) {
            try { if (body != null) body.close(); } catch (java.io.IOException ignored) { }
            kept.run(); return;
        }
        try { response.setReadTimeoutMillis(30_000); } catch (RuntimeException ignored) { }
        java.io.InputStream watched = new java.io.FilterInputStream(body) {
            private boolean closed;
            @Override public void close() throws java.io.IOException { try { super.close(); } finally { if (!closed) { closed = true; kept.run(); } } }
        };
        WebResponse.Builder copy = new WebResponse.Builder(response.uri).statusCode(response.statusCode).body(watched);
        if (response.headers != null) for (Map.Entry<String, String> header : response.headers.entrySet()) copy.addHeader(header.getKey(), header.getValue());
        handOver(tab, copy.build(), fileLabel(tab, tab.url));
    }
    /** Only a plain way back: never past a change whose outcome is unknown (that stays for the user to check). */
    private boolean returnsFromPdf(Tab tab, long epoch) {
        return tab.navigationEpoch == epoch && tab.back && tab.session.isOpen() && !tab.task.mutationUnresolved();
    }
    private JSONObject pdfResult(Tab tab, boolean saving) {
        String url = safeUrl(tab.url);
        if (saving) return obj("ok", true, "pdf", true, "tab", tab.id, "url", url, "download_started", true, "returns_to_previous_page", returnsFromPdf(tab, tab.navigationEpoch),
            "message", "이 주소는 PDF 문서예요. PDF 보기 화면은 읽을 수 없어서 문서를 이 작업의 파일로 받고 있어요. "
                + (returnsFromPdf(tab, tab.navigationEpoch) ? "다 받으면 이 탭은 PDF를 연 이전 페이지로 돌아가요. 다음 동작 전에 read로 지금 페이지를 확인하세요. " : "이 탭에는 돌아갈 이전 페이지가 없어요. 다음 페이지는 open 하세요. ")
                + "같은 PDF를 다시 열지 마세요.");
        return obj("ok", false, "pdf", true, "tab", tab.id, "url", url, "error_code", "pdf_viewer", "retryable", false,
            "error", workEngine ? "이 탭은 PDF 문서를 보여 주고 있어서 읽을 수 없어요. 이 PDF는 이미 받았거나 받지 못했어요(작업 결과의 artifacts 확인). 다른 페이지를 open 하세요."
                : BrowserPdfText.available() ? "PDF 문서가 PDF 보기 화면으로 열렸지만 글을 꺼내지 못했어요. 뒤로 가거나 다른 페이지로 이동해 주세요."
                : "PDF 문서가 PDF 보기 화면으로 열렸어요. 이 휴대폰에는 PDF의 글을 꺼내는 기능이 없어서(안드로이드 15부터) 내용을 읽을 수 없어요. 뒤로 가거나 다른 페이지로 이동해 주세요.");
    }
    // Readiness recovery is never permission to replay a dispatched action or a mutation.
    private static JSONObject readinessFailure(Pending p, String code, String message) {
        // Native URL knowledge survives a missing bridge. Never turn a known login
        // screen into permission to navigate away just because its DOM is unavailable.
        if (BrowserTools.googleLogin(p.tab.url) || BrowserTools.googleLogin(p.tab.loadingUrl)
                || p.tab.acceptedRedirectUrls.stream().anyMatch(BrowserTools::googleLogin))
            return obj("ok", false, "requires_user", true, "error_code", "authentication_required",
                "guard_reason", "auth_host", "action_may_have_run", p.dispatched, "error", "인증은 직접 진행해 주세요. 이 화면에서 나가려면 뒤로 가기 또는 공개 HTTPS 홈페이지로 이동을 새로 지시해 주세요.");
        boolean untouchedRead = !p.mutation && p.sends == 0;
        return obj("ok", false, "error_code", untouchedRead ? code : "page_observation_failed",
            "action_may_have_run", p.dispatched, "error", message);
    }
    /** Navigation destroys the old content port. Only read the new document; never replay its click or submission. */
    private void observeNavigation(Pending p) {
        if (!isPending(p) || p.observingNavigation || !valid(p.generation)) return;
        p.observingNavigation = true; p.sent = false; p.sends++; p.port = null;
        record(p.generation,"새 페이지를 확인하는 중");
        sendWhenReady(p, obj("action", "read"), p.deadline);
    }
    // The Activity must capture a token when opening the saved-login chooser.
    // Origin-only approvals cannot distinguish two tabs on the same site.
    void fillVault(String origin, String username, String password, Consumer<JSONObject> result) {
        result.accept(error("저장된 로그인 입력은 대상 탭 확인이 필요해요. 이 버전에서는 직접 입력해 주세요."));
    }
    void fillVault(PromptToken token, String origin, String username, String password, Consumer<JSONObject> result) {
        if (!validPrompt(token) || token.tab.port == null || !BrowserTools.origin(token.tab.url).equals(origin) || !origin.startsWith("https://")) {
            result.accept(error("승인한 HTTPS 탭이 바뀌었어요. 해당 탭에서 다시 확인해 주세요.")); return;
        }
        Tab target = token.tab;
        loginMode(true);
        Pending p = new Pending(); p.tab = target; p.port = target.port;
        p.id = Long.toString(++sequence); p.generation = lease(); p.callback = result;
        p.action = "vault_fill"; p.mutation = true; selected().pending = p;
        PromptToken approved = promptToken(target.session);
        prepareDispatch(p, () -> {
            if (!validPrompt(approved) || target.port != p.port) {
                settleUnsent(p); finish(p, obj("ok", false, "action_executed", false, "error", "승인한 로그인 대상이 바뀌어 입력하지 않았어요.")); return;
            }
            p.dispatched = p.sent = true;
            try { p.port.postMessage(obj("id", p.id, "args", obj("action", "vault_fill", "origin", origin, "username", username, "password", password))); }
            catch (RuntimeException error) { finish(p, obj("ok", false, "action_may_have_run", true, "error", "입력 결과를 확인하지 못했어요. 화면을 확인해 주세요.")); return; }
            main.postDelayed(() -> { if (isPending(p)) finish(p, obj("ok", false, "action_may_have_run", true, "error", "입력 결과를 확인하지 못했어요. 화면을 확인해 주세요.")); }, 5000);
        });
    }
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> needUser(GeckoSession session, GeckoSession.PromptDelegate.BasePrompt prompt) {
        Tab target = null; for (Tab t : tabs) if (t.session == session) target = t;
        Lane captured = target == null ? null : lane(target);
        final long lease = captured == null ? -1 : captured.id;
        main.post(() -> {
            Lane l = lane(lease);
            if (!valid(lease) || l.owner.session != session) return;
            l.paused = true;
            stopTask(lease, "해당 탭에서 웹사이트의 요청을 직접 확인해 주세요");
        });
        return GeckoResult.fromValue(prompt.dismiss());
    }
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> routePrompt(GeckoSession session,
            GeckoSession.PromptDelegate.BasePrompt prompt,
            java.util.function.Supplier<GeckoResult<GeckoSession.PromptDelegate.PromptResponse>> show) {
        if (!liveSession(session) || !visible || current == null || current.session != session || prompts == null)
            return needUser(session, prompt);
        GeckoResult<GeckoSession.PromptDelegate.PromptResponse> source = show.get();
        if (source == null) return null;
        // The UI helper may synchronously hand control to the user (retiring the
        // automation lease). Bind the resulting manual session after that handoff.
        PromptToken token = promptToken(session);
        GeckoResult<GeckoSession.PromptDelegate.PromptResponse> guarded = new GeckoResult<>();
        boolean file = prompt instanceof GeckoSession.PromptDelegate.FilePrompt;
        source.accept(response -> {
            if (file ? validFilePrompt(token) : validPrompt(token)) guarded.complete(response);
            else guarded.completeExceptionally(new IllegalStateException("Stale browser prompt target"));
        }, guarded::completeExceptionally);
        return guarded;
    }
    private Tab tabOf(GeckoSession session) { for (Tab t : tabs) if (t.session == session) return t; return null; }
    private static String site(Tab tab) { String host = tab == null ? "" : dev.jun.gyeot.core.BrowserJournal.host(tab.url); return host.isEmpty() ? "웹사이트" : host; }
    /**
     * A site's alert while a task works in its tab: accepted (확인, its only button), its words go to the task with its next
     * step (BrowserSiteDialogs.accepted) and the task goes on. null when no task works there: the alert is the user's then.
     */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> taskAlert(GeckoSession session, GeckoSession.PromptDelegate.AlertPrompt prompt) {
        Tab tab = tabOf(session); Lane l = taskUsing(tab);
        if (l == null || dev.jun.gyeot.core.BrowserSiteDialogs.route(dev.jun.gyeot.core.BrowserSiteDialogs.Kind.ALERT, true) != dev.jun.gyeot.core.BrowserSiteDialogs.Route.ACCEPT) return null;
        l.tabs.event(dev.jun.gyeot.core.BrowserSiteDialogs.accepted(site(tab), prompt.message));
        record(l.id, dev.jun.gyeot.core.BrowserSiteDialogs.acceptedLine(site(tab), prompt.message));
        return GeckoResult.fromValue(prompt.dismiss());
    }
    /**
     * A site's question (confirm, prompt, leave page, a form sent again, sign-in, choice) can finalize a purchase or a deletion,
     * so the user answers it. A task working in its tab stops, saying which site asked what (BrowserSiteDialogs.stopped); the
     * question is shown at once on the tab in front, and otherwise waits, unanswered, for the user to open its tab (a
     * notification opens it). A Work job's tab is never in front: its question is declined, as before.
     */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> question(GeckoSession session, GeckoSession.PromptDelegate.BasePrompt prompt,
            dev.jun.gyeot.core.BrowserSiteDialogs.Kind kind, String message,
            java.util.function.Function<GeckoSession.PromptDelegate, GeckoResult<GeckoSession.PromptDelegate.PromptResponse>> show) {
        Tab tab = tabOf(session);
        if (tab == null || !liveSession(session)) return GeckoResult.fromValue(prompt.dismiss());
        boolean front = !workEngine && visible && current == tab && prompts != null;
        Lane l = taskUsing(tab);
        if (l != null) {
            l.paused = true;
            stopTask(l.id, dev.jun.gyeot.core.BrowserSiteDialogs.stopped(kind, site(tab), message, front), true);
            if (!workEngine && !front) BrowserTaskService.siteQuestion(context, tab.id, dev.jun.gyeot.core.BrowserSiteDialogs.question(kind, site(tab), message));
        }
        if (front) return routePrompt(session, prompt, () -> show.apply(prompts));
        if (workEngine) return GeckoResult.fromValue(prompt.dismiss());
        return hold(tab, prompt, show);
    }
    /** A site's question that came while its tab was out of sight: it waits until that tab is in front of the user (askHeld). */
    private static final class Question {
        final GeckoSession.PromptDelegate.BasePrompt prompt;
        final java.util.function.Function<GeckoSession.PromptDelegate, GeckoResult<GeckoSession.PromptDelegate.PromptResponse>> show;
        final GeckoResult<GeckoSession.PromptDelegate.PromptResponse> answer = new GeckoResult<>();
        Question(GeckoSession.PromptDelegate.BasePrompt prompt, java.util.function.Function<GeckoSession.PromptDelegate, GeckoResult<GeckoSession.PromptDelegate.PromptResponse>> show) { this.prompt = prompt; this.show = show; }
    }
    private final Map<Tab, Question> questions = new IdentityHashMap<>();
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> hold(Tab tab, GeckoSession.PromptDelegate.BasePrompt prompt,
            java.util.function.Function<GeckoSession.PromptDelegate, GeckoResult<GeckoSession.PromptDelegate.PromptResponse>> show) {
        Question earlier = questions.remove(tab);
        if (earlier != null && !earlier.prompt.isComplete()) earlier.answer.complete(earlier.prompt.dismiss());
        Question asked = new Question(prompt, show); questions.put(tab, asked);
        // The page took its question back (it moved on): nothing is shown later.
        try { prompt.setDelegate(new GeckoSession.PromptDelegate.PromptInstanceDelegate() {
            @Override public void onPromptDismiss(GeckoSession.PromptDelegate.BasePrompt gone) { main.post(() -> { if (questions.get(tab) == asked) questions.remove(tab); }); }
        }); } catch (RuntimeException unsupported) { /* shown when the tab comes up; a finished one is skipped (isComplete) */ }
        main.post(this::askHeld);
        return asked.answer;
    }
    /** Shows the question held for the tab in front, once the browser's screen is there to show it. */
    private void askHeld() {
        if (!visible || prompts == null || current == null || disposed) return;
        Question asked = questions.remove(current);
        if (asked == null || asked.prompt.isComplete()) return;
        GeckoResult<GeckoSession.PromptDelegate.PromptResponse> shown;
        try { shown = asked.show.apply(prompts); } catch (RuntimeException failed) { shown = null; }
        if (shown == null) { asked.answer.complete(asked.prompt.dismiss()); return; }
        shown.accept(asked.answer::complete, failed -> { if (!asked.prompt.isComplete()) asked.answer.complete(asked.prompt.dismiss()); });
    }
    /**
     * Gecko's popup blocker asks whether a page may open a new window. While a task works in the tab, its own step (a click
     * or key it sent) opens it, as a tab the task may use (onNewSession); a window the page opens by itself is blocked and
     * the task hears where it pointed. Without a task the user decides, as before.
     */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> popupPrompt(GeckoSession s, GeckoSession.PromptDelegate.PopupPrompt p, boolean gated) {
        Tab tab = tabOf(s); Lane l = taskUsing(tab);
        if (l == null) return gated ? routePrompt(s, p, () -> prompts.onPopupPrompt(s, p)) : needUser(s, p);
        Pending step = pending(tab);
        if (step != null && lane(step.generation) == l && (step.dispatched || step.sent)) return GeckoResult.fromValue(p.confirm(AllowOrDeny.ALLOW));
        l.tabs.event(obj("popup_blocked", obj("url", p.targetUri == null ? "" : safeUrl(p.targetUri)), "note",
            "The page tried to open a new window by itself (not after this task's step); it was blocked. Open the address with open_tab if the task needs it."));
        record(l.id, "페이지가 스스로 연 새 창은 막았어요 · " + hostOf(p.targetUri));
        return GeckoResult.fromValue(p.confirm(AllowOrDeny.DENY));
    }
    private final GeckoSession.PromptDelegate gatedPrompts = new GeckoSession.PromptDelegate() {
        @Override public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt p) { GeckoResult<PromptResponse> accepted = taskAlert(s, p); return accepted != null ? accepted : routePrompt(s, p, () -> prompts.onAlertPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.CONFIRM, p.message, d -> d.onButtonPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.PROMPT, p.message, d -> d.onTextPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession s, AuthPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.AUTH, p.message, d -> d.onAuthPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession s, BeforeUnloadPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.LEAVE, "", d -> d.onBeforeUnloadPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onRepostConfirmPrompt(GeckoSession s, RepostConfirmPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.REPOST, "", d -> d.onRepostConfirmPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onPopupPrompt(GeckoSession s, PopupPrompt p) { return popupPrompt(s, p, true); }
        @Override public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt p) { GeckoResult<PromptResponse> staged = stagedUpload(s, p); return staged != null ? staged : routePrompt(s, p, () -> prompts.onFilePrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.CHOICE, p.message == null || p.message.isBlank() ? p.title : p.message, d -> d.onChoicePrompt(s, p)); }
        // Saved logins: keeping one the user just typed, or which account to fill (비밀번호 관리자). Off the page in front, nothing is kept or filled.
        @Override public GeckoResult<PromptResponse> onLoginSave(GeckoSession s, AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption> p) {
            if (!liveSession(s) || !visible || current == null || current.session != s || prompts == null) return GeckoResult.fromValue(p.dismiss());
            return routePrompt(s, p, () -> prompts.onLoginSave(s, p));
        }
        @Override public GeckoResult<PromptResponse> onLoginSelect(GeckoSession s, AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption> p) {
            if (!liveSession(s) || !visible || current == null || current.session != s || prompts == null) return GeckoResult.fromValue(p.dismiss());
            return routePrompt(s, p, () -> prompts.onLoginSelect(s, p));
        }
    };
    private final GeckoSession.PromptDelegate backgroundPrompts = new GeckoSession.PromptDelegate() {
        @Override public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt p) { GeckoResult<PromptResponse> accepted = taskAlert(s, p); return accepted != null ? accepted : needUser(s, p); }
        @Override public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.CONFIRM, p.message, d -> d.onButtonPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.PROMPT, p.message, d -> d.onTextPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession s, AuthPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.AUTH, p.message, d -> d.onAuthPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession s, BeforeUnloadPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.LEAVE, "", d -> d.onBeforeUnloadPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onRepostConfirmPrompt(GeckoSession s, RepostConfirmPrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.REPOST, "", d -> d.onRepostConfirmPrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onPopupPrompt(GeckoSession s, PopupPrompt p) { return popupPrompt(s, p, false); }
        @Override public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt p) { GeckoResult<PromptResponse> staged = stagedUpload(s, p); return staged != null ? staged : needUser(s, p); }
        @Override public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt p) { return question(s, p, dev.jun.gyeot.core.BrowserSiteDialogs.Kind.CHOICE, p.message == null || p.message.isBlank() ? p.title : p.message, d -> d.onChoicePrompt(s, p)); }
        @Override public GeckoResult<PromptResponse> onLoginSave(GeckoSession s, AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption> p) { return GeckoResult.fromValue(p.dismiss()); }
        @Override public GeckoResult<PromptResponse> onLoginSelect(GeckoSession s, AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption> p) { return GeckoResult.fromValue(p.dismiss()); }
    };
    /** attach: gets a file the app fetched for the user ready for this tab's next file chooser (two minutes); nothing else can be attached. */
    private JSONObject stageUpload(Tab tab, long lease, String reference) {
        dev.jun.gyeot.core.BrowserUploads.Entry e = dev.jun.gyeot.core.BrowserUploads.find(reference, System.currentTimeMillis());
        if (e == null) e = folderUpload(lease, reference);
        if (e == null) return obj("ok", false, "error_code", "attach_not_allowed", "action_executed", false, "retryable", false,
            "error", "그 파일은 첨부할 수 없어요. drive_download로 받은 파일(돌려준 uri나 이름), 또는 사용자가 올려 달라고 한 들퍼레 폴더 파일(영상/x.mp4처럼)만 첨부할 수 있어요.");
        tab.upload = e; tab.uploadUntil = android.os.SystemClock.uptimeMillis() + 120_000;
        record(lease, "파일 첨부 준비 · " + e.name());
        return obj("ok", true, "attached", e.name(), "action_executed", true,
            "next", "Now click the page's own upload or select-file button; its file chooser receives " + e.name() + " by itself.");
    }
    /**
     * A file in the user's 들퍼레 folder (영상/x.mp4, or 들퍼레/영상/x.mp4) for attach, when the user's own words for this task ask
     * to upload and name the file or the folder; null otherwise or when it is not there. The folder is reached through the
     * app's own documents provider, as everything else that writes there.
     */
    private dev.jun.gyeot.core.BrowserUploads.Entry folderUpload(long lease, String reference) {
        String ref = reference == null ? "" : reference.strip().replace('\\', '/');
        if (ref.startsWith(ManagedSharedStorage.ROOT_NAME + "/")) ref = ref.substring(ManagedSharedStorage.ROOT_NAME.length() + 1);
        if (ref.isEmpty() || ref.contains("..") || ref.startsWith("/") || ref.startsWith(".") || ref.contains("//")) return null;
        Lane l = lane(lease); String words = l == null ? "" : l.lastRequest + "\n" + l.lastAsk;
        String name = ref.substring(ref.lastIndexOf('/') + 1), stem = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
        boolean pointed = !stem.isBlank() && words.contains(stem) || words.contains(ManagedSharedStorage.ROOT_NAME) || words.contains("폴더");
        if (!pointed || !dev.jun.gyeot.core.AutomationGate.asksForAction(words)) return null;
        try (ManagedSharedStorage.Access access = ManagedSharedStorage.access(context); ManagedSharedStorage.Node node = access.node(ManagedSharedStorage.ROOT_NAME + "/" + ref, false)) { node.check(); }
        catch (Exception missing) { return null; }
        String mime = java.net.URLConnection.guessContentTypeFromName(name);
        return new dev.jun.gyeot.core.BrowserUploads.Entry(ManagedSharedStorage.document(ref).toString(), name, mime == null ? "application/octet-stream" : mime, System.currentTimeMillis());
    }
    /** Reads the files put into pages, off the main thread. */
    private static final java.util.concurrent.ExecutorService UPLOAD_IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-browser-upload"); t.setDaemon(true); return t; });
    private static final int UPLOAD_PIECE = 512 * 1024;
    /**
     * Sends a file the AI got ready (a content URI the app wrote) to the tab's page, in base64 pieces of 512 KB, one after
     * another on the main thread, then says how many there were; done runs once all went to this same page, failed if
     * the page changed or the file could not be read. The page keeps them only under token (content.js put_file).
     */
    private void streamUpload(Tab tab, dev.jun.gyeot.core.BrowserUploads.Entry file, String token, Runnable done, Consumer<String> failed) {
        WebExtension.Port port = tab.port;
        if (port == null) { failed.accept("페이지와 아직 연결되지 않았어요. 페이지를 읽은 뒤 다시 해 주세요."); return; }
        UPLOAD_IO.execute(() -> {
            int pieces = 0; String why = null;
            try (java.io.InputStream in = context.getContentResolver().openInputStream(android.net.Uri.parse(file.uri()))) {
                if (in == null) throw new java.io.IOException("파일을 열지 못했어요.");
                byte[] buffer = new byte[UPLOAD_PIECE];
                while (true) {
                    int filled = 0, n;
                    while (filled < buffer.length && (n = in.read(buffer, filled, buffer.length - filled)) > 0) filled += n;
                    if (filled == 0) break;
                    String data = android.util.Base64.encodeToString(buffer, 0, filled, android.util.Base64.NO_WRAP);
                    int index = pieces++;
                    java.util.concurrent.CountDownLatch sent = new java.util.concurrent.CountDownLatch(1); boolean[] alive = {true};
                    main.post(() -> {
                        try { if (tab.port != port || !live(tab)) alive[0] = false; else port.postMessage(obj("upload_chunk", obj("token", token, "index", index, "data", data))); }
                        catch (RuntimeException gone) { alive[0] = false; }
                        finally { sent.countDown(); }
                    });
                    sent.await();
                    if (!alive[0]) { why = "파일을 보내는 사이 페이지가 바뀌었어요. 다시 해 주세요."; break; }
                    Thread.sleep(10);
                }
            } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); why = "파일 보내기를 멈췄어요."; }
            catch (Exception unreadable) { why = "첨부할 파일을 읽지 못했어요."; }
            String trouble = why; int total = pieces;
            main.post(() -> {
                if (trouble != null) { failed.accept(trouble); return; }
                if (total == 0) { failed.accept("첨부할 파일이 비어 있어요."); return; }
                try { if (tab.port != port) throw new IllegalStateException(); port.postMessage(obj("upload_done", obj("token", token, "total", total))); }
                catch (RuntimeException gone) { failed.accept("파일을 보내는 사이 페이지가 바뀌었어요. 다시 해 주세요."); return; }
                done.run();
            });
        });
    }
    /** The file chooser a page opened, answered with the file the AI got ready for that tab (while its task runs), or null to ask the user. */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> stagedUpload(GeckoSession s, GeckoSession.PromptDelegate.FilePrompt p) {
        for (Tab t : new ArrayList<>(tabs)) {
            if (t.session != s || t.upload == null) continue;
            dev.jun.gyeot.core.BrowserUploads.Entry e = t.upload; boolean fresh = android.os.SystemClock.uptimeMillis() <= t.uploadUntil; t.upload = null;
            Lane l = taskUsing(t); // the tab's own task, or one working in it from another tab
            if (!fresh || l == null || l.onCancel == null) return null;
            try { record(l.id, "파일 첨부 · " + e.name()); return GeckoResult.fromValue(p.confirm(context, android.net.Uri.parse(e.uri()))); }
            catch (RuntimeException failed) { return null; }
        }
        return null;
    }
    private void finish(Pending p,JSONObject result) {
        if(p==null||!isPending(p))return;
        if (recoverReadNavigation(p, result)) return;
        settleUnsent(p);lane(p.generation).pending=null;
        if ((p.routine || p.repeatSafe) && p.mutation && p.dispatched && !p.dispatchId.isEmpty()
                && (p.routine ? p.tab.task.settleRoutine(p.dispatchId) : p.tab.task.settleRepeatSafe(p.dispatchId))) {
            activeWorkReceipts.remove(p.dispatchId); p.tab.taskChanged = true; persistTask(p.tab, null);
        }
        if (result.optBoolean("ok") && !result.optBoolean("requires_user") && !result.optString("document").isBlank()
                && result.optString("document").equals(p.tab.document) && result.optJSONArray("elements") != null)
            p.tab.lastReadObservation = copy(result);
        Lane owning = lane(p.generation);
        if (owning != null && !p.mutation && p.tab.task.mutationUnresolved() && result.optBoolean("ok") && result.optJSONArray("elements") != null
                && !result.optString("document").isBlank() && result.optString("document").equals(p.tab.document)
                && owning.ownMutations.contains(p.tab.task.pendingMutation().optString("id")))
            owning.observedUncertain = p.tab.task.pendingMutation().optString("id");
        if (p.tab.task.mutationUnresolved() && !p.mutation) {
            put(result, "previous_mutation_unresolved", true);
            put(result, "recovery_rule", "Earlier mutation remains unresolved. Safe reading and observed public GET links may continue; never repeat a submission or infer its success.");
        }
        if (p.mutation && !p.dispatched) put(result, "action_executed", false);
        if (p.actionAcknowledged) put(result, "action_accepted", true);
        if (p.mutation && p.tab.task.mutationUnresolved()) put(result, "action_may_have_run", p.dispatched);
        if (!p.navigationAction.isEmpty()) {
            put(result, "navigation_attempted", true);
            boolean fresh = !p.committedUrl.isBlank() && p.port != null && sameNavigationUrl(p.tab.url, p.committedUrl) && sameNavigationUrl(p.port.sender.url, p.committedUrl)
                && !result.optString("document").isBlank() && !result.optString("document").equals(p.previousDocument)
                && (!p.previousDocument.isBlank() || !sameNavigationUrl(p.previousUrl, p.committedUrl))
                && (result.optBoolean("requires_user") ? BrowserTools.origin(p.committedUrl).equals(result.optString("url")) : safeUrl(p.committedUrl).equals(result.optString("url")))
                && result.optJSONArray("elements") != null;
            put(result, "navigation_performed", fresh);
        }
        if (owning != null) {
            // What this task copied or cut stays with it for its Control+v; the phone's clipboard gets it only when the user asked to copy.
            Object copied = result.remove("copied");
            if (copied instanceof String text && !text.isEmpty()) {
                owning.clipboard = text; put(result, "copied_characters", text.length());
                if (!workEngine && owning.taskWords.matches("(?is).*(복사|클립보드|copy|clipboard).*")) toPhoneClipboard(text);
            }
            JSONArray events = owning.tabs.drain();
            if (events.length() > 0) put(result, "events", events);
            // The newest tab a page opened during the step, on the result itself as well (BrowserJournal's checkpoint reads new_tab).
            for (int i = events.length() - 1; i >= 0; i--) {
                JSONObject opened = events.optJSONObject(i) == null ? null : events.optJSONObject(i).optJSONObject("new_tab");
                if (opened != null) { put(result, "new_tab", opened); break; }
            }
            if (owning.tabs.several() && !result.has("own_tab")) put(result, "own_tab", owning.owner.id);
        }
        p.callback.accept(result);
        settleDisplays();
    }
    private void toPhoneClipboard(String text) {
        try {
            android.content.ClipboardManager board = context.getSystemService(android.content.ClipboardManager.class);
            if (board != null) board.setPrimaryClip(android.content.ClipData.newPlainText("브라우저 AI", text));
        } catch (RuntimeException unavailable) { /* this task's own copy stays */ }
    }
}



