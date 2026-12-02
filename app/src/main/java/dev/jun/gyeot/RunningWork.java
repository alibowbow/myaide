package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.BuddyJobs;
import dev.jun.gyeot.core.InFlight;
import dev.jun.gyeot.core.LabBook;
import dev.jun.gyeot.core.WorkBook;
import dev.jun.gyeot.core.WorkCheckpoint;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What runs in the app now, and what goes on after an update (준: "업데이트하면서도 작업은 돌아가게해줘", "멈추는것 말고",
 * "다른 앱들은 업데이트한다고 작업이 멈추지 않아"). The update never waits for work: Android ends the app's process to install
 * it, and the gap is only the install. Each kind of work is read from where it already keeps its state (a 작업창 room, 연구실's
 * job, 퍼레's jobs, the home agent, a main-chat reply, the browser's journals, a recording, a voice mode …) into one list
 * (core/InFlight.Registry) whenever the app changes, at every step a job reports, and every two seconds while anything runs;
 * a copy of it is written off the main thread whenever it changed and once a minute while anything runs (MARKS: what each
 * job was asked, the step it is at; marks much older than the install were left by a process that died long before and
 * are not continued by themselves: InFlight.fresh). The new
 * version's process (MY_PACKAGE_REPLACED wakes Updated; else the next start) claims it once and, after an update, each job
 * goes on by itself from where it was (InFlight.afterCut), hosted by a small foreground service (Going) whose notice says
 * "업데이트 뒤 이어서 하는 중 · …" and goes when they end: rooms from their checkpoint, a reply into the same message, 퍼레's
 * phone and browser jobs and the browser's tasks from their steps (a send, post or call asks 준 first), 조사·분석, 영상,
 * MP3, 프로젝트, 백업, 리눅스 started again once; voice modes, recording and screen recording get one notice whose '다시 켜기'
 * turns them back on (Android lets no app start a microphone or a screen capture from the background). Each run once.
 */
final class RunningWork {
    private RunningWork() {}
    /** The jobs running now. */
    static final InFlight.Registry NOW = new InFlight.Registry();
    /** The marks of what runs (InFlight.marks) and the ids already resumed or told (at most DONE_KEEP). */
    static final String MARKS = "running-work.json", DONE = "running-work-done.json";
    private static final int DONE_KEEP = 64;
    /** While anything runs the list is read every 2 s (a step a job does not report is caught then); written when it changed. */
    private static final long TICK_MS = 2_000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** One thread for the marks: the last process's are claimed before this one writes its own. */
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-running-work"); t.setDaemon(true); return t; });
    private static volatile Context app;
    private static volatile AppStore store;
    private static volatile long version;
    private static boolean LISTENING;
    /** The last process's marks are claimed once per process (its own marks are this process's from then on). */
    private static final java.util.concurrent.atomic.AtomicBoolean CLAIMED = new java.util.concurrent.atomic.AtomicBoolean();
    private static boolean ticking;
    /** When the marks were last written (main thread). */
    private static long written;
    /** Tests: the main chat's way to go on with a cut reply (else MainChatEngine.carryOnAfterUpdate). */
    static volatile java.util.function.BiPredicate<Long, String> replies;
    /** Tests: jobs added to what the app says runs. */
    static final Map<String, InFlight.Job> EXTRA = new ConcurrentHashMap<>();
    private static final Runnable TICK = () -> { ticking = false; sync(); };
    private static final Runnable SYNC = RunningWork::sync;

    /** The main process starts (GyeotApp): the last process's marks first, then this one's list follows the app. */
    static void start(GyeotApp context, AppStore appStore) {
        app = context.getApplicationContext(); store = appStore;
        if (CLAIMED.compareAndSet(false, true)) DISK.execute(() -> claim(context));
        appStore.observe(RunningWork::sync);
        if (!LISTENING) { LISTENING = true; BuddyJobs.listen(job -> poke()); dev.jun.gyeot.core.BrowserJournal.onStep = RunningWork::poke; }
        poke();
    }
    /** Something may have started or ended: the list is read again soon, on the main thread. */
    static void poke() { MAIN.removeCallbacks(SYNC); MAIN.post(SYNC); }

    /**
     * Reads what runs into the list; the marks are written whenever it changed, a step too (the step a job is at is what an
     * update goes on from), off the main thread. Main thread.
     */
    static void sync() {
        AppStore s = store; if (s == null) return;
        InFlight.Change change = NOW.sync(current(s));
        long now = System.currentTimeMillis();
        // Written again once a minute while anything runs: marks an update cuts are then minutes old at most (InFlight.fresh).
        if (change != InFlight.Change.NONE || NOW.count() > 0 && now - written >= InFlight.HEARTBEAT_MS) { written = now; write(NOW.list()); }
        if (NOW.count() > 0 && !ticking) { ticking = true; MAIN.postDelayed(TICK, TICK_MS); }
    }

    /** What runs now, read from where each kind keeps it (all in memory: main thread). */
    private static List<InFlight.Job> current(AppStore s) {
        List<InFlight.Job> out = new ArrayList<>(); long now = System.currentTimeMillis();
        if (s.voiceActive) out.add(job("voice", InFlight.Kind.VOICE, "", "", false, now, ""));
        if (s.voiceControlActive) out.add(job("voice-control", InFlight.Kind.VOICE_CONTROL, "", "", false, now, ""));
        // A screen's voice conversation (VoiceBar) is its own kind: it lives on that screen, the voice assistant is another mode.
        if (s.voiceChat != null && !s.voiceActive) out.add(job("voice-chat", InFlight.Kind.VOICE_CHAT, "", "", false, now, surface(s.voiceChat)));
        if (s.recording) out.add(job("recording", InFlight.Kind.RECORDING, "", "", false, now, ""));
        if (ScreenRecordService.running()) out.add(job("screen", InFlight.Kind.SCREEN, "", "", false, now, ""));
        for (String room : s.workLive.ids()) out.add(job("work:" + room, InFlight.Kind.WORK, "", s.workLive.get(room).stage, true, now, room));
        java.util.List<String> tasks = s.tasks.pendingIds();
        if (!tasks.isEmpty()) out.add(job("tasks", InFlight.Kind.TASK, tasks.size() > 1 ? tasks.size() + "개" : "", "", false, now, String.join(",", tasks)));
        String phone = AssistantService.voicePhone;
        if (phone != null) out.add(job("voice-phone", InFlight.Kind.VOICE_PHONE, AssistantService.voicePhoneHeard, phone, false, now,
            dev.jun.gyeot.core.Jsons.obj("request", AssistantService.voicePhoneAsk, "heard", AssistantService.voicePhoneHeard).toString()));
        // The browser's own tasks (not a room's: the room goes on itself; not 퍼레's: read below with its job), by their journals.
        java.util.Set<dev.jun.gyeot.core.BrowserJournal> owned = new java.util.HashSet<>(BuddyHands.WEB_JOURNALS.values());
        for (dev.jun.gyeot.core.BrowserJournal j : dev.jun.gyeot.core.BrowserJournal.runningNow()) {
            if (j.inRoom() || owned.contains(j)) continue;
            out.add(job("browser:" + j.id, InFlight.Kind.BROWSER, j.words(), j.line(now), false, j.started, dev.jun.gyeot.core.Jsons.obj("heard", j.words(), "request", j.ask(), "url", j.at(), "journal", j.report(8, now)).toString()));
        }
        for (Long reply : MainChatEngine.ANSWERING) out.add(job("answer:" + reply, InFlight.Kind.ANSWER, "", MainChatEngine.DOING.getOrDefault(reply, ""), false, now, String.valueOf(reply)));
        if (VideoAskPanel.anyRunning()) out.add(job("mytube", InFlight.Kind.MYTUBE, "", "", false, now, ""));
        String[] mp3 = MyTubeActivity.mp3Now;
        if (mp3 != null) out.add(job("mp3:" + mp3[0], InFlight.Kind.MP3, mp3[1], "", false, now, dev.jun.gyeot.core.Jsons.obj("id", mp3[0], "title", mp3[1]).toString()));
        for (String[] lab : LabRunner.jobsNow()) {
            boolean goesOn = "자율 연구".equals(lab[1]) || "가설→결론".equals(lab[1]);
            out.add(job("lab:" + lab[0] + ":" + lab[1], InFlight.Kind.LAB, lab[1], lab[2], goesOn, now, lab[0]));
        }
        for (JSONObject asked : ProjectMaker.askedNow()) out.add(job("project:" + asked.optString("id"), InFlight.Kind.PROJECT, "", asked.optString("mode"), false, now, asked.toString()));
        if (LinuxRuntime.busy) out.add(job("linux", InFlight.Kind.LINUX, "", "", false, now, ""));
        if (DriveBackupUi.busy()) { String doing = DriveBackupUi.doing(); out.add(job("backup", InFlight.Kind.BACKUP, "", doing.startsWith(DriveBackupUi.RESTORE) ? "복원" : DriveBackupUi.FOLDER.equals(doing) ? "폴더 파일 올리는 중" : "백업", false, now, doing)); }
        String board = app instanceof GyeotApp g && g.boardJobsIfMade() != null ? g.boardJobsIfMade().activeBoard() : null;
        if (board != null) out.add(job("board", InFlight.Kind.BOARD, "", "", false, now, board));
        if (SchoolActivity.SETTING_UP.get() > 0) out.add(job("school", InFlight.Kind.SCHOOL, "", "", false, now, ""));
        BuddyVoice talk = BuddyVoice.current();
        if (talk != null && talk.on()) out.add(job("buddy-voice", InFlight.Kind.BUDDY_VOICE, "", "", false, now, ""));
        for (String[] v : activeVideos(s)) out.add(job("video:" + v[0], InFlight.Kind.VIDEO, "", v[1], false, now, v[0]));
        for (String preset : AgentRunner.liveIds()) {
            AgentRunner.Live live = AgentRunner.going(preset);
            out.add(job("agent:" + preset, InFlight.Kind.AGENT, live == null ? "" : "‘" + live.job().who + "’", "", true, now, preset));
        }
        for (BuddyJobs.Job j : BuddyJobs.running()) {
            InFlight.Kind kind = BuddyJobs.PHONE.equals(j.kind) ? InFlight.Kind.PHONE : BuddyJobs.WEB.equals(j.kind) ? InFlight.Kind.WEB : null;
            if (kind == null) continue; // 작업창, 연구실 and the agent are read above, from their own state.
            String step = (j.step() > 0 ? j.step() + "단계" : "") + (j.last().isBlank() ? "" : (j.step() > 0 ? " · " : "") + j.last());
            // The user's own words (BuddyHands.HEARD) beside the model's request: the job goes on under them, never the request.
            JSONObject ref = dev.jun.gyeot.core.Jsons.obj("request", j.request, "heard", BuddyHands.HEARD.getOrDefault(j.id, ""), "who", j.who, "at", j.step());
            // A macro run (its who is ‘its name’): it goes on from the step it is at.
            if (kind == InFlight.Kind.PHONE && j.who.startsWith("‘") && j.who.endsWith("’") && j.who.length() > 2) dev.jun.gyeot.core.Jsons.put(ref, "macro", j.who.substring(1, j.who.length() - 1));
            dev.jun.gyeot.core.BrowserJournal journal = kind == InFlight.Kind.WEB ? BuddyHands.WEB_JOURNALS.get(j.id) : null;
            if (journal != null) { dev.jun.gyeot.core.Jsons.put(ref, "url", journal.at()); dev.jun.gyeot.core.Jsons.put(ref, "journal", journal.report(8, now)); }
            out.add(job("buddy:" + j.id, kind, j.label, step, false, j.started, ref.toString()));
        }
        out.addAll(EXTRA.values());
        return out;
    }
    /**
     * The video jobs going on, read again only when the videos changed (every change bumps galleryVersion): the list is read
     * every few seconds while anything runs, and the videos' whole history is not copied under the store's lock each time.
     */
    private static long videosSeen = -1;
    private static List<String[]> videosNow = List.of();
    private static List<String[]> activeVideos(AppStore s) {
        long version = s.galleryVersion;
        if (version != videosSeen) { videosNow = s.activeVideos(); videosSeen = version; }
        return videosNow;
    }
    private static String surface(VoiceChat chat) { try { return chat.target == null ? "" : chat.target.surface(); } catch (RuntimeException unknown) { return ""; } }
    private static InFlight.Job job(String id, InFlight.Kind kind, String what, String step, boolean resumable, long started, String ref) {
        return new InFlight.Job(id, kind, what, step, resumable, started, ref);
    }

    // ── the marks on disk ──

    private static void write(List<InFlight.Job> jobs) {
        Context c = app; if (c == null) return;
        DISK.execute(() -> {
            File file = new File(c.getFilesDir(), MARKS);
            try {
                if (jobs.isEmpty()) { file.delete(); return; }
                File temp = new File(c.getFilesDir(), MARKS + ".tmp");
                Files.writeString(temp.toPath(), InFlight.marks(jobs, version(c), System.currentTimeMillis()), StandardCharsets.UTF_8);
                if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file); }
            } catch (Exception unwritable) { DiagnosticsExport.record(c, "update", "작업 표시를 쓰지 못했어요: " + unwritable.getMessage()); }
        });
    }
    /** Tests: as a new process, whose first start or broadcast claims the marks on disk. */
    static void newProcess() { CLAIMED.set(false); settled = false; ROOMS_GOING.clear(); NOW.sync(List.of()); EXTRA.clear(); }
    /** Waits until the marks written so far are on disk and any claim is done (tests, Updated). */
    static void settle() {
        try { DISK.submit(() -> {}).get(10, TimeUnit.SECONDS); } catch (Exception ignored) {}
    }
    private static long version(Context c) {
        if (version != 0) return version;
        try { version = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.PackageInfoFlags.of(0)).getLongVersionCode(); } catch (Exception unknown) { version = 0; }
        return version;
    }

    /**
     * The last process's marks, taken once (the file goes before anything is done, so a second start or broadcast finds
     * nothing). After an update each job goes on by itself (go), hosted by Going; what only 준 can turn back on gets one
     * notice with '다시 켜기'; what cannot go on is told. Disk thread.
     */
    static void claim(Context context) {
        try { claimOnce(context); } finally { settled = true; Runnable r; while ((r = AFTER.poll()) != null) try { r.run(); } catch (RuntimeException ignored) {} }
    }
    /** The claim of the last process's marks is done (or there was none): the plain room recovery may look now. */
    private static volatile boolean settled;
    private static final java.util.concurrent.ConcurrentLinkedQueue<Runnable> AFTER = new java.util.concurrent.ConcurrentLinkedQueue<>();
    static boolean settled() { return settled; }
    /** Runs then once the claim is done (at once when it is), on the thread that finished it: callers post to their own. */
    static void whenSettled(Runnable then) { if (settled) then.run(); else { AFTER.add(then); if (settled && AFTER.remove(then)) then.run(); } }
    /**
     * The rooms the claim hands to AssistantService to go on after an update: reserved before the intent is sent, so the plain
     * recovery a screen asks for (MainActivity onStart: read-only) leaves them to it; AssistantService takes each out as it
     * starts or reports it.
     */
    static final java.util.Set<String> ROOMS_GOING = ConcurrentHashMap.newKeySet();
    private static void claimOnce(Context context) {
        Context c = context.getApplicationContext();
        File file = new File(c.getFilesDir(), MARKS);
        String text = "";
        try { if (file.isFile()) text = Files.readString(file.toPath(), StandardCharsets.UTF_8); } catch (Exception unreadable) { text = ""; }
        file.delete();
        InFlight.Marks marks = InFlight.read(text);
        if (marks.jobs().isEmpty()) return;
        List<String> done = readDone(c);
        InFlight.Plan plan = InFlight.afterCut(marks, version(c), installedAt(c), new HashSet<>(done), j -> fate(c, j));
        writeDone(c, InFlight.handled(done, plan, DONE_KEEP));
        DiagnosticsExport.record(c, "update", (plan.updated() ? "업데이트로" : "앱이 닫혀서") + " 끊긴 작업: 이어서 " + plan.resume().size() + "개, 다시 켜기 " + plan.rearm().size() + "개, 알림 " + plan.report().size() + "개");
        for (InFlight.Job j : marks.jobs()) if (j.kind() == InFlight.Kind.LAB && !done.contains(j.key())) tidyLab(c, j, plan.resume().contains(j));
        for (InFlight.Job j : plan.rearm()) rearm(c, j);
        for (InFlight.Job j : plan.report()) tell(c, j, false, plan.updated(), "");
        if (plan.resume().isEmpty()) return;
        // The continuation's own foreground service: MY_PACKAGE_REPLACED may start one from the background.
        if (plan.updated()) Going.begin(c, plan.resume());
        List<String> rooms = new ArrayList<>();
        for (InFlight.Job j : plan.resume()) {
            if (j.kind() == InFlight.Kind.WORK) { rooms.add(j.ref()); continue; }
            boolean on;
            String why = "";
            try { on = go(c, j, plan.updated()); } catch (Exception failed) { on = false; why = failed.getMessage() == null ? "" : failed.getMessage(); DiagnosticsExport.record(c, "update", j.kind().label + " 이어서 하기 실패: " + why); }
            // (A phone job waiting for the accessibility service keeps its own reason: it is told from its thread.)
            if (!on) { tell(c, j, false, plan.updated(), why.isEmpty() ? WHY.getOrDefault(j.key(), "") : why); WHY.remove(j.key()); }
        }
        if (!rooms.isEmpty()) {
            // After an update the rooms go on by themselves now; after a crash, when the app is opened (read-only).
            if (plan.updated()) {
                ROOMS_GOING.addAll(rooms);
                boolean sent = startAssistant(c, new Intent(c, AssistantService.class).setAction(AssistantService.WORK_RECOVER).putExtra(AssistantService.UPDATED_ROOMS, String.join(",", rooms)));
                // Android refused the start (no broadcast's allowance in this process): told, not lost.
                if (!sent) for (InFlight.Job j : plan.resume()) if (j.kind() == InFlight.Kind.WORK) { ROOMS_GOING.remove(j.ref()); tell(c, j, false, true, "앱이 뒤에서 작업을 다시 시작하지 못했어요"); }
            }
            else for (InFlight.Job j : plan.resume()) if (j.kind() == InFlight.Kind.WORK) tell(c, j, true, false, "");
        }
    }
    /** Why a job could not go on, when the way it was started says so (its key → the words). */
    private static final Map<String, String> WHY = new ConcurrentHashMap<>();
    /** When this version was installed (PackageInfo.lastUpdateTime), 0 when unknown. */
    private static long installedAt(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.PackageInfoFlags.of(0)).lastUpdateTime; } catch (Exception unknown) { return 0; }
    }
    /** A room the update cut that AssistantService could not go on with after all (pool full, connection changed …): told once. */
    static void roomNotGoing(Context c, String room, String title, String why) {
        ROOMS_GOING.remove(room);
        tell(c.getApplicationContext(), new InFlight.Job("work:" + room, InFlight.Kind.WORK, title, "", true, System.currentTimeMillis(), room), false, true, why);
    }
    /** What the job's own state says now that its process is gone. */
    private static InFlight.Fate fate(Context c, InFlight.Job j) {
        try {
            AppStore s = ((GyeotApp) c).store();
            switch (j.kind()) {
                case LAB: return "running".equals(LabRunner.get(c).book().autopilot(j.ref())) ? InFlight.Fate.GOES_ON : InFlight.Fate.ENDED;
                case AGENT: return AgentRunner.cutShort(c, j.ref()) ? InFlight.Fate.GOES_ON : InFlight.Fate.ENDED;
                case WORK: {
                    JSONObject work = WorkBook.find(s.works(), j.ref());
                    if (work == null) return InFlight.Fate.ENDED;
                    if (WorkCheckpoint.eligible(work, System.currentTimeMillis()) && s.canResumeWork(work)) return InFlight.Fate.GOES_ON;
                    return WorkBook.RUNNING.equals(work.optString("state")) || "interrupted".equals(work.optString("state")) || "failed".equals(work.optString("state")) ? InFlight.Fate.STUCK : InFlight.Fate.ENDED;
                }
                case ANSWER: {
                    JSONObject m = s.mainChat.message(Long.parseLong(j.ref()));
                    return m != null && "interrupted".equals(m.optString("state")) ? InFlight.Fate.GOES_ON : InFlight.Fate.ENDED;
                }
                case TASK: {
                    for (String id : j.ref().split(",")) { JSONObject t = s.tasks.get(id); if (t != null && "interrupted".equals(t.optString("state"))) return InFlight.Fate.GOES_ON; }
                    return InFlight.Fate.ENDED;
                }
                case VIDEO: {
                    JSONObject v = dev.jun.gyeot.core.VideoJobs.find(s.videos(), j.ref());
                    if (v == null) return InFlight.Fate.ENDED;
                    // Sent and accepted (a request id): its result is fetched again. Sent but not known to have arrived: never
                    // sent twice (a second video), told. Never sent (it waited its turn when the update came): sent now (go).
                    if (dev.jun.gyeot.core.VideoJobs.resumable(v)) return InFlight.Fate.GOES_ON;
                    if ("queued".equals(j.step()) && dev.jun.gyeot.core.VideoJobs.cutBeforeSending(v)) return InFlight.Fate.GOES_ON;
                    return "unknown".equals(v.optString("state")) ? InFlight.Fate.STUCK : InFlight.Fate.ENDED;
                }
                case PHONE: {
                    String macro = new JSONObject(j.ref().isBlank() ? "{}" : j.ref()).optString("macro");
                    return macro.isBlank() || MacroBook.recorded(c, macro) != null ? InFlight.Fate.GOES_ON : InFlight.Fate.STUCK;
                }
                default: return InFlight.Fate.GOES_ON;
            }
        } catch (Exception unknown) { return InFlight.Fate.STUCK; }
    }
    /** 연구실 after a cut: no stage left 'doing', and a 자율 연구 that does not go on waits as paused (이어서 연구, its budget kept). */
    private static void tidyLab(Context c, InFlight.Job j, boolean resumed) {
        try {
            LabBook book = LabRunner.get(c).book();
            if (book.project(j.ref()) == null) return;
            for (LabBook.Stage s : LabBook.STAGES) if ("doing".equals(book.stage(j.ref(), s.id()))) book.stage(j.ref(), s.id(), "");
            if (!resumed && "running".equals(book.autopilot(j.ref()))) book.autopilot(j.ref(), "paused");
        } catch (Exception ignored) { /* the screen still shows the project */ }
    }
    private static JSONObject ref(InFlight.Job j) { try { return new JSONObject(j.ref().isBlank() || !j.ref().startsWith("{") ? "{}" : j.ref()); } catch (Exception bad) { return new JSONObject(); } }
    /** Starts the job again from where its own state or its marks say; false when it could not (it is then told as cut). Disk thread. */
    static boolean go(Context c, InFlight.Job j, boolean updated) throws Exception {
        AppStore store = ((GyeotApp) c).store();
        switch (j.kind()) {
            case LAB: {
                LabRunner runner = LabRunner.get(c);
                if (!runner.autopilot(j.ref(), true)) {
                    if ("running".equals(runner.book().autopilot(j.ref()))) runner.book().autopilot(j.ref(), "paused");
                    return false;
                }
                // Said only once it goes on (a busy or gone project is told as cut instead).
                try { runner.book().note(j.ref(), "system", "", (updated ? "업데이트로" : "앱이 닫혀서") + " 멈췄던 " + LabBook.eul(j.what().isBlank() ? "연구" : j.what()) + " 이어서 해요.", "", null); } catch (Exception unsaid) { /* it goes on */ }
                return true;
            }
            case AGENT: AgentRunner.forgetCut(c, j.ref()); AgentRunner.start(c, j.ref()); return true;
            case ANSWER: { long reply = Long.parseLong(j.ref()); java.util.function.BiPredicate<Long, String> chat = replies; return chat != null ? chat.test(reply, j.step()) : store.mainAssistant.carryOnAfterUpdate(reply, j.step()); }
            case TASK: {
                int back = store.tasks.requeue(java.util.List.of(j.ref().split(",")));
                if (back == 0) return false;
                try { store.persistTasks(); } catch (Exception unsaved) { /* they still run in this process */ }
                store.changed();
                return startAssistant(c, new Intent(c, AssistantService.class).setAction(AssistantService.TASKS_GO));
            }
            case PHONE: case VOICE_PHONE: {
                // Android binds the app's accessibility service again a moment after the update: a phone job waits for it
                // (on its own thread, up to PHONE_WAIT_MS) instead of failing on the first try.
                if (BuddyHands.engines instanceof BuddyHands.Real && !PhoneService.connected()) {
                    Thread t = new Thread(() -> {
                        long until = System.currentTimeMillis() + PHONE_WAIT_MS;
                        while (!PhoneService.connected() && System.currentTimeMillis() < until) { try { Thread.sleep(500); } catch (InterruptedException stop) { return; } }
                        boolean on; try { on = phone(c, j); } catch (Exception failed) { on = false; }
                        if (!on) tell(c, j, false, updated, PhoneService.connected() ? WHY.getOrDefault(j.key(), "") : "접근성의 폰 조작이 다시 켜지지 않았어요");
                        WHY.remove(j.key());
                    }, "gyeot-phone-again");
                    t.setDaemon(true); t.start(); return true;
                }
                return phone(c, j);
            }
            case WEB: case BROWSER: {
                JSONObject r = ref(j);
                String url = r.optString("url"); if (url.isBlank() && j.kind() == InFlight.Kind.WEB && !"브라우저".equals(r.optString("who"))) url = r.optString("who");
                // The user's own words are its authority (never the model's request): none kept, it is told instead.
                String asked = r.optString("request"), heard = r.optString("heard");
                return started(j, BuddyHands.carryOn(c, true, heard, asked, url, InFlight.carry(j, r.optString("journal"))));
            }
            case VIDEO: {
                // One never sent waits its turn again first (its first and only POST); one sent fetches its result.
                JSONObject v = dev.jun.gyeot.core.VideoJobs.find(store.videos(), j.ref());
                if (dev.jun.gyeot.core.VideoJobs.cutBeforeSending(v)) {
                    boolean back = store.changeVideos(all -> dev.jun.gyeot.core.VideoJobs.requeue(dev.jun.gyeot.core.VideoJobs.find(all, j.ref())));
                    if (!back) return false;
                }
                return startAssistant(c, new Intent(c, AssistantService.class).setAction(AssistantService.VIDEO_RESUME).putExtra("video", j.ref()));
            }
            case MP3: {
                JSONObject r = ref(j); String id = r.optString("id");
                if (id.isBlank()) return false;
                Thread t = new Thread(() -> { String said = MyTubeActivity.makeMp3(c, id, r.optString("title")); MAIN.post(() -> store.status(InFlight.GOES_ON_LINE + " · " + said)); }, "gyeot-mp3-again");
                t.setDaemon(true); t.start(); return true;
            }
            case PROJECT: { JSONObject r = ref(j); return ProjectMaker.get(c).again(r); }
            case BACKUP: return DriveBackupUi.again(c, store, j.ref().isBlank() ? DriveBackupUi.BACKUP : j.ref());
            case LINUX: {
                if (LinuxRuntime.busy) return true;
                Thread t = new Thread(() -> {
                    try { LinuxRuntime.install(c, () -> {}); MAIN.post(() -> store.status(InFlight.GOES_ON_LINE + " · 앱 안 리눅스를 설치했어요")); }
                    catch (Exception failed) { MAIN.post(() -> store.error("앱 안 리눅스를 설치하지 못했어요. " + (failed.getMessage() == null ? "" : failed.getMessage()))); }
                }, "gyeot-linux-again");
                t.setDaemon(true); t.start(); return true;
            }
            default: return false;
        }
    }
    /** 퍼레's phone job, a macro run or the voice assistant's phone task, from where it was cut (its send step asks first). */
    private static boolean phone(Context c, InFlight.Job j) {
        JSONObject r = ref(j);
        if (j.kind() == InFlight.Kind.VOICE_PHONE) return started(j, BuddyHands.carryOn(c, false, r.optString("heard"), r.optString("request"), "", InFlight.carry(j, "")));
        String macro = r.optString("macro");
        if (!macro.isBlank()) {
            dev.jun.gyeot.core.Macros.Macro m = MacroBook.recorded(c, macro);
            // From the step it was at; unattended, so a send, post or call step asks first (MacroRunner).
            return m != null && MacroRunner.start(c, m, true, r.optString("request"), null, Math.max(0, r.optInt("at") - 1)).ok();
        }
        String who = r.optString("who");
        return started(j, BuddyHands.carryOn(c, false, r.optString("heard"), r.optString("request"), who.startsWith("‘") || "폰 작업".equals(who) ? "" : who, InFlight.carry(j, "")));
    }
    /** Whether it started; why not is kept for its notice. */
    private static boolean started(InFlight.Job j, BuddyHands.Started s) {
        if (!s.ok() && s.say() != null && !s.say().isBlank()) WHY.put(j.key(), s.say());
        return s.ok();
    }
    private static final long PHONE_WAIT_MS = 20_000;
    /** Hands work to the assistant's service (its own foreground service: dataSync). False when Android refused it. */
    private static boolean startAssistant(Context c, Intent intent) {
        try { c.startForegroundService(intent); return true; }
        catch (RuntimeException refused) { DiagnosticsExport.record(c, "update", "이어서 하기를 시작하지 못했어요: " + refused.getMessage()); return false; }
    }

    // ── what 준 is told ──

    static final String TAG = "running-work";
    static final String CHANNEL = "update_continue";
    /** One notice per cut job: what it was, where it was cut, and a tap to where it lives; '다시 하기' for 퍼레's jobs. */
    private static void tell(Context c, InFlight.Job j, boolean resumed, boolean updated, String why) {
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        int id = ("cut:" + j.id()).hashCode();
        String title = InFlight.title(j, resumed, updated), text = InFlight.text(j, resumed, updated, why);
        Notification.Builder b = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, id, open(c, j), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (!resumed && j.kind().again) {
            Intent again = new Intent(c, Again.class).putExtra("kind", j.kind().name()).putExtra("ref", j.ref()).putExtra("id", id);
            b.addAction(new Notification.Action.Builder(null, "다시 하기", PendingIntent.getBroadcast(c, id, again, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
        }
        try { nm.notify(TAG, id, b.build()); } catch (RuntimeException refused) { /* notifications off: the screens still say it */ }
    }
    /**
     * A voice mode, a recording or a screen recording the update ended: Android lets no app start a microphone or a screen
     * capture from the background, so it is not started here. One notice says so in a few words; '다시 켜기' (a tap is 준's
     * own action: the screen it opens may start it) turns it back on at once.
     */
    private static void rearm(Context c, InFlight.Job j) {
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        int id = ("cut:" + j.id()).hashCode();
        String title = InFlight.title(j, false, true), text = InFlight.text(j, false, true);
        PendingIntent back = PendingIntent.getActivity(c, id, rearmIntent(c, j), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
            .setContentIntent(back).addAction(new Notification.Action.Builder(null, "다시 켜기", back).build()).build();
        try { nm.notify(TAG, id, n); } catch (RuntimeException refused) { /* notifications off */ }
    }
    /**
     * What '다시 켜기' opens: the screen that starts that mode at once from 준's tap. Start only (REARM): a mode already on is
     * left on (the tap never turns it, or another mode, off); the notice it came from goes (NOTICE, cleared by rearmed).
     */
    static Intent rearmIntent(Context c, InFlight.Job j) {
        Intent i = switch (j.kind()) {
            case VOICE -> new Intent(c, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.VOICE);
            case VOICE_CONTROL -> new Intent(c, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, QuickVoiceActivity.CONTROL);
            case BUDDY_VOICE -> new Intent(c, HomeActivity.class).putExtra(HomeActivity.REARM_TALK, true);
            case RECORDING -> new Intent(c, MainActivity.class).putExtra(MainActivity.REARM, "recording");
            case SCREEN -> new Intent(c, ScreenRecordActivity.class);
            default -> open(c, j);
        };
        return i.putExtra(REARM, true).putExtra(NOTICE_ID, ("cut:" + j.id()).hashCode()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    /** Extras on '다시 켜기': start only, and the notice it came from. */
    static final String REARM = "gyeot.rearm_only", NOTICE_ID = "gyeot.rearm_notice";
    /** Whether intent is a '다시 켜기' (start only); its notice goes either way once the tap is handled. */
    static boolean rearmed(Context c, Intent intent) {
        if (intent == null || !intent.getBooleanExtra(REARM, false)) return false;
        int id = intent.getIntExtra(NOTICE_ID, 0);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null && id != 0) try { nm.cancel(TAG, id); } catch (RuntimeException ignored) {}
        return true;
    }
    /** Where a tap on the notice opens: the place the job lives. */
    static Intent open(Context c, InFlight.Job j) {
        // A screen's voice conversation opens the screen it was on.
        String place = j.kind() == InFlight.Kind.VOICE_CHAT && java.util.Set.of("chat", "work", "browser", "mytube", "board").contains(j.ref()) ? j.ref() : j.kind().place;
        if (place.startsWith("settings:")) return new Intent(c, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, place.substring("settings:".length()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String ref = j.ref().startsWith("{") ? ref(j).optString("id") : j.ref();
        Intent i = switch (place) {
            case "work" -> new Intent(c, MainActivity.class).putExtra("tab", 3).putExtra("work", j.kind() == InFlight.Kind.WORK ? ref : "");
            case "records" -> new Intent(c, MainActivity.class).putExtra("tab", 1);
            case "gallery" -> new Intent(c, MainActivity.class).putExtra("tab", 4);
            case "board" -> ref.isBlank() ? new Intent(c, BoardActivity.class) : new Intent(c, BoardActivity.class).putExtra(BoardActivity.OPEN, ref);
            case "project" -> ref.isBlank() ? new Intent(c, PagesActivity.class) : new Intent(c, ProjectActivity.class).putExtra(ProjectActivity.ID, ref);
            case "screen" -> new Intent(c, ScreenRecordActivity.class);
            case "school" -> new Intent(c, SchoolActivity.class);
            case "chat" -> new Intent(c, MainChatActivity.class);
            case "lab" -> new Intent(c, LabActivity.class).putExtra(LabActivity.OPEN, ref);
            case "home" -> new Intent(c, HomeActivity.class);
            case "browser" -> new Intent(c, BrowserActivity.class);
            case "mytube" -> new Intent(c, MyTubeActivity.class);
            default -> new Intent(c, MainActivity.class);
        };
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private static List<String> readDone(Context c) {
        List<String> out = new ArrayList<>();
        try {
            File f = new File(c.getFilesDir(), DONE); if (!f.isFile()) return out;
            JSONArray a = new JSONArray(Files.readString(f.toPath(), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (Exception unreadable) { /* none */ }
        return out;
    }
    private static void writeDone(Context c, List<String> ids) {
        try { Files.writeString(new File(c.getFilesDir(), DONE).toPath(), new JSONArray(ids).toString(), StandardCharsets.UTF_8); } catch (Exception ignored) {}
    }

    /**
     * The app was replaced by an update (ACTION_MY_PACKAGE_REPLACED, sent to this app alone after it is installed): its
     * process starts here, and the claim (queued by GyeotApp before this) resumes and tells what the update cut. Kept open
     * until that is done; a second broadcast finds no marks.
     */
    public static final class Updated extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
            PendingResult pending = goAsync();
            Context c = context.getApplicationContext();
            // The process started for this broadcast has claimed already (GyeotApp, first on the same thread): this waits for it.
            boolean claim = CLAIMED.compareAndSet(false, true);
            DISK.execute(() -> { try { if (claim) claim(c); } finally { if (pending != null) pending.finish(); } });
        }
    }

    /**
     * The continuation's host after an update (준: "업데이트하면서도 작업은 돌아가게해줘"): a small foreground service (dataSync;
     * MY_PACKAGE_REPLACED may start one from the background) so the new process is kept while what the update cut goes on,
     * with one quiet notice "업데이트 뒤 이어서 하는 중 · 작업창 작업, 메인 대화 답". It goes, and its notice with it, once no job
     * of those kinds runs any more (a short while is given for them to start).
     */
    public static final class Going extends android.app.Service {
        static final int NOTICE = 0x6171;
        /** Longer than a phone job's wait for the accessibility service (PHONE_WAIT_MS): its notice is up while that waits. */
        private static final long GRACE_MS = 30_000, WATCH_MS = 2_000;
        private static volatile List<InFlight.Job> jobs = List.of();
        private static volatile long since;
        static void begin(Context c, List<InFlight.Job> resumed) {
            jobs = List.copyOf(resumed); since = System.currentTimeMillis();
            try { c.startForegroundService(new Intent(c, Going.class)); }
            catch (RuntimeException refused) { DiagnosticsExport.record(c, "update", "이어서 하는 알림을 띄우지 못했어요: " + refused.getMessage()); }
        }
        /** What its notice says (tests). */
        static String line() { return InFlight.going(jobs); }
        private final Runnable watch = this::watch;
        @Override public int onStartCommand(Intent intent, int flags, int startId) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "업데이트 뒤 이어서 하기", NotificationManager.IMPORTANCE_LOW));
            Notification n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(line()).setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, NOTICE, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
            try { startForeground(NOTICE, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC); }
            catch (RuntimeException refused) { stopSelf(); return START_NOT_STICKY; }
            MAIN.removeCallbacks(watch); MAIN.postDelayed(watch, WATCH_MS);
            return START_NOT_STICKY;
        }
        private void watch() {
            java.util.Set<InFlight.Kind> kinds = java.util.EnumSet.noneOf(InFlight.Kind.class);
            for (InFlight.Job j : jobs) kinds.add(j.kind());
            // 퍼레's and the voice assistant's phone and browser jobs go on as 퍼레's jobs.
            if (kinds.contains(InFlight.Kind.VOICE_PHONE)) kinds.add(InFlight.Kind.PHONE);
            if (kinds.contains(InFlight.Kind.BROWSER)) kinds.add(InFlight.Kind.WEB);
            sync();
            boolean going = false;
            for (InFlight.Job j : NOW.list()) going |= kinds.contains(j.kind());
            if (going || System.currentTimeMillis() - since < GRACE_MS) { MAIN.postDelayed(watch, WATCH_MS); return; }
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
        }
        @Override public void onTimeout(int startId, int type) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
        @Override public void onDestroy() { MAIN.removeCallbacks(watch); super.onDestroy(); }
        @Override public android.os.IBinder onBind(Intent intent) { return null; }
    }

    /**
     * '다시 하기' on a cut job of 퍼레's: the same request asked again, from the start, through the same doors and their checks
     * (BuddyHands: no payment, account or banking app; its own asks before sending). Only on 준's tap: never by itself.
     */
    public static final class Again extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            Context c = context.getApplicationContext();
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(TAG, intent.getIntExtra("id", 0));
            InFlight.Kind kind;
            try { kind = InFlight.Kind.valueOf(intent.getStringExtra("kind") == null ? "PHONE" : intent.getStringExtra("kind")); } catch (RuntimeException unknown) { return; }
            JSONObject act = InFlight.again(kind, intent.getStringExtra("ref"));
            if (act == null) return;
            String request = act.optString("request");
            PendingResult pending = goAsync();
            new Thread(() -> {
                try {
                    BuddyHands.Started started = BuddyHands.start(c, act, request);
                    if (!started.ok()) DiagnosticsExport.record(c, "update", "다시 하기: " + started.say());
                } catch (Exception failed) { DiagnosticsExport.record(c, "update", "다시 하기를 못 했어요: " + failed.getMessage()); }
                finally { if (pending != null) pending.finish(); }
            }, "gyeot-again").start();
        }
    }
}
