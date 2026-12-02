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
 * What runs in the app now, by the names the user knows (준: "업데이트 중에 작업이 중단되지 않도록 해줘"). Installing an update
 * replaces the app and ends its process, with everything in it. Each kind of work is read from where it already keeps its
 * state (a 작업창 room, 연구실's job, 퍼레's jobs, the home agent, a main-chat reply, a recording, a voice mode …) into one
 * list (core/InFlight.Registry) whenever the app changes and every few seconds while anything runs. The updater waits while
 * the list is not empty (UpdateWait). A copy of the list is written off the main thread (MARKS), so the next process (after
 * the update's ACTION_MY_PACKAGE_REPLACED, Updated, or simply the next start after a crash) knows what was cut: after an
 * update, 연구실's 자율 연구, the home agent's search and a 작업창 room go on by themselves, once per run (their own saved
 * state says where; after a crash only the room's read-only recovery does, the others are told); 퍼레's
 * phone and browser jobs and everything else are told in one notice each, with where they were cut and, for 퍼레's jobs, a
 * '다시 하기' that asks for them again (Again). Nothing that sends, posts or calls is repeated by itself.
 */
final class RunningWork {
    private RunningWork() {}
    /** The jobs running now. */
    static final InFlight.Registry NOW = new InFlight.Registry();
    /** The marks of what runs (InFlight.marks) and the ids already resumed or told (at most DONE_KEEP). */
    static final String MARKS = "running-work.json", DONE = "running-work-done.json";
    private static final int DONE_KEEP = 64;
    /** While an update waits the list is read every 2 s (the installer opens soon after the last job ends), else every 10 s. */
    private static final long STEP_WRITE_MS = 10_000, TICK_MS = 2_000, IDLE_TICK_MS = 10_000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** One thread for the marks: the last process's are claimed before this one writes its own. */
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-running-work"); t.setDaemon(true); return t; });
    private static volatile Context app;
    private static volatile AppStore store;
    private static volatile long version;
    private static long wroteAt;
    private static boolean LISTENING;
    /** The last process's marks are claimed once per process (its own marks are this process's from then on). */
    private static final java.util.concurrent.atomic.AtomicBoolean CLAIMED = new java.util.concurrent.atomic.AtomicBoolean();
    private static boolean ticking;
    /** Tests: jobs added to what the app says runs. */
    static final Map<String, InFlight.Job> EXTRA = new ConcurrentHashMap<>();
    private static final Runnable TICK = () -> { ticking = false; sync(); };
    private static final Runnable SYNC = RunningWork::sync;

    /** The main process starts (GyeotApp): the last process's marks first, then this one's list follows the app. */
    static void start(GyeotApp context, AppStore appStore) {
        app = context.getApplicationContext(); store = appStore;
        if (CLAIMED.compareAndSet(false, true)) DISK.execute(() -> claim(context));
        appStore.observe(RunningWork::sync);
        if (!LISTENING) { LISTENING = true; BuddyJobs.listen(job -> poke()); }
        poke();
    }
    /** Something may have started or ended: the list is read again soon, on the main thread. */
    static void poke() { MAIN.removeCallbacks(SYNC); MAIN.post(SYNC); }
    /** An update starts waiting: from now on the list is read every TICK_MS (it was every IDLE_TICK_MS). Main thread. */
    static void hurry() { MAIN.removeCallbacks(TICK); ticking = false; poke(); }

    /** The kinds running now, by their names (main thread). */
    static List<String> names(AppStore s) { if (store == null) store = s; sync(); return NOW.names(); }
    /** How many jobs run now (main thread). */
    static int count(AppStore s) { if (store == null) store = s; sync(); return NOW.count(); }

    /** Reads what runs into the list; the marks are written when it changed (a step only now and then). Main thread. */
    static void sync() {
        AppStore s = store; if (s == null) return;
        InFlight.Change change = NOW.sync(current(s));
        long now = System.currentTimeMillis();
        if (change == InFlight.Change.SET || change == InFlight.Change.STEP && now - wroteAt > STEP_WRITE_MS) { wroteAt = now; write(NOW.list()); }
        if (NOW.count() > 0 && !ticking) { ticking = true; MAIN.postDelayed(TICK, UpdateWait.holding() ? TICK_MS : IDLE_TICK_MS); }
        UpdateWait.check(s);
    }

    /** What runs now, read from where each kind keeps it (all in memory: main thread). */
    private static List<InFlight.Job> current(AppStore s) {
        List<InFlight.Job> out = new ArrayList<>(); long now = System.currentTimeMillis();
        if (s.voiceActive) out.add(job("voice", InFlight.Kind.VOICE, "", "", false, now, ""));
        if (s.voiceControlActive) out.add(job("voice-control", InFlight.Kind.VOICE_CONTROL, "", "", false, now, ""));
        if (s.voiceChat != null) out.add(job("voice-chat", InFlight.Kind.VOICE, "", "", false, now, ""));
        if (s.recording) out.add(job("recording", InFlight.Kind.RECORDING, "", "", false, now, ""));
        if (ScreenRecordService.running()) out.add(job("screen", InFlight.Kind.SCREEN, "", "", false, now, ""));
        for (String room : s.workLive.ids()) out.add(job("work:" + room, InFlight.Kind.WORK, "", s.workLive.get(room).stage, true, now, room));
        int tasks = s.tasks.pendingCount();
        if (tasks > 0) out.add(job("tasks", InFlight.Kind.TASK, tasks > 1 ? tasks + "개" : "", "", false, now, ""));
        String phone = AssistantService.voicePhone;
        if (phone != null) out.add(job("voice-phone", InFlight.Kind.VOICE_PHONE, "", phone, false, now, ""));
        if (BrowserEngine.anyTaskRunning()) out.add(job("browser", InFlight.Kind.BROWSER, "", "", false, now, ""));
        for (Long reply : MainChatEngine.ANSWERING) out.add(job("answer:" + reply, InFlight.Kind.ANSWER, "", "", false, now, String.valueOf(reply)));
        if (VideoAskPanel.anyRunning()) out.add(job("mytube", InFlight.Kind.MYTUBE, "", "", false, now, ""));
        if (MyTubeActivity.mp3Running) out.add(job("mp3", InFlight.Kind.MP3, "", "", false, now, ""));
        for (String[] lab : LabRunner.jobsNow()) {
            boolean goesOn = "자율 연구".equals(lab[1]) || "가설→결론".equals(lab[1]);
            out.add(job("lab:" + lab[0] + ":" + lab[1], InFlight.Kind.LAB, lab[1], lab[2], goesOn, now, lab[0]));
        }
        if (ProjectMaker.anyRunning()) out.add(job("project", InFlight.Kind.PROJECT, "", "", false, now, ProjectMaker.anyRunningId()));
        if (LinuxRuntime.busy) out.add(job("linux", InFlight.Kind.LINUX, "", "", false, now, ""));
        if (DriveBackupUi.busy()) out.add(job("backup", InFlight.Kind.BACKUP, "", "", false, now, ""));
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
            out.add(job("buddy:" + j.id, kind, j.label, step, false, j.started, dev.jun.gyeot.core.Jsons.obj("request", j.request, "who", j.who).toString()));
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
    static void newProcess() { CLAIMED.set(false); NOW.sync(List.of()); EXTRA.clear(); }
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
     * nothing): each job the plan resumes goes on and says so, each other is told. Disk thread.
     */
    static void claim(Context context) {
        Context c = context.getApplicationContext();
        File file = new File(c.getFilesDir(), MARKS);
        String text = "";
        try { if (file.isFile()) text = Files.readString(file.toPath(), StandardCharsets.UTF_8); } catch (Exception unreadable) { text = ""; }
        file.delete();
        InFlight.Marks marks = InFlight.read(text);
        if (marks.jobs().isEmpty()) return;
        List<String> done = readDone(c);
        InFlight.Plan plan = InFlight.afterCut(marks, version(c), new HashSet<>(done), j -> fate(c, j));
        writeDone(c, InFlight.handled(done, plan, DONE_KEEP));
        DiagnosticsExport.record(c, "update", (plan.updated() ? "업데이트로" : "앱이 닫혀서") + " 끊긴 작업: 이어서 " + plan.resume().size() + "개, 알림 " + plan.report().size() + "개");
        for (InFlight.Job j : marks.jobs()) if (j.kind() == InFlight.Kind.LAB && !done.contains(j.key())) tidyLab(c, j, plan.resume().contains(j));
        for (InFlight.Job j : plan.resume()) {
            boolean on = resume(c, j, plan.updated());
            tell(c, j, on, plan.updated());
        }
        for (InFlight.Job j : plan.report()) tell(c, j, false, plan.updated());
    }
    /** What the job's own state says now that its process is gone. */
    private static InFlight.Fate fate(Context c, InFlight.Job j) {
        try {
            switch (j.kind()) {
                case LAB: return "running".equals(LabRunner.get(c).book().autopilot(j.ref())) ? InFlight.Fate.GOES_ON : InFlight.Fate.ENDED;
                case AGENT: return AgentRunner.cutShort(c, j.ref()) ? InFlight.Fate.GOES_ON : InFlight.Fate.ENDED;
                case WORK: {
                    AppStore s = ((GyeotApp) c).store();
                    JSONObject work = WorkBook.find(s.works(), j.ref());
                    if (work == null) return InFlight.Fate.ENDED;
                    if (WorkCheckpoint.eligible(work, System.currentTimeMillis()) && s.canResumeWork(work)) return InFlight.Fate.GOES_ON;
                    return WorkBook.RUNNING.equals(work.optString("state")) || "interrupted".equals(work.optString("state")) || "failed".equals(work.optString("state")) ? InFlight.Fate.STUCK : InFlight.Fate.ENDED;
                }
                default: return InFlight.Fate.STUCK;
            }
        } catch (RuntimeException unknown) { return InFlight.Fate.STUCK; }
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
    /** Starts the job again where its own state says; false when it could not (it is then told as cut). */
    private static boolean resume(Context c, InFlight.Job j, boolean updated) {
        try {
            switch (j.kind()) {
                case LAB: {
                    LabRunner runner = LabRunner.get(c);
                    if (!runner.autopilot(j.ref(), true)) {
                        if ("running".equals(runner.book().autopilot(j.ref()))) runner.book().autopilot(j.ref(), "paused");
                        return false;
                    }
                    // Said only once it goes on (a busy or gone project is told as cut instead).
                    runner.book().note(j.ref(), "system", "", (updated ? "업데이트로" : "앱이 닫혀서") + " 멈췄던 " + LabBook.eul(j.what().isBlank() ? "연구" : j.what()) + " 이어서 해요.", "", null);
                    return true;
                }
                case AGENT: AgentRunner.forgetCut(c, j.ref()); AgentRunner.start(c, j.ref()); return true;
                case WORK: return true; // The room goes on when the app is opened (MainActivity's read-only recovery): the notice opens it.
                default: return false;
            }
        } catch (Exception failed) { return false; }
    }

    // ── what 준 is told ──

    static final String TAG = "running-work";
    /** One notice per cut job: what it was, where it was cut, and a tap to where it lives; '다시 하기' for 퍼레's jobs. */
    private static void tell(Context c, InFlight.Job j, boolean resumed, boolean updated) {
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return;
        if (nm.getNotificationChannel(DeviceActionRunner.CHANNEL) == null) nm.createNotificationChannel(new NotificationChannel(DeviceActionRunner.CHANNEL, "작업 결과", NotificationManager.IMPORTANCE_DEFAULT));
        int id = ("cut:" + j.id()).hashCode();
        String title = InFlight.title(j, resumed, updated), text = InFlight.text(j, resumed, updated);
        Notification.Builder b = new Notification.Builder(c, DeviceActionRunner.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, id, open(c, j), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (!resumed && j.kind().again) {
            Intent again = new Intent(c, Again.class).putExtra("kind", j.kind().name()).putExtra("ref", j.ref()).putExtra("id", id);
            b.addAction(new Notification.Action.Builder(null, "다시 하기", PendingIntent.getBroadcast(c, id, again, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
        }
        try { nm.notify(TAG, id, b.build()); } catch (RuntimeException refused) { /* notifications off: the screens still say it */ }
    }
    /** Where a tap on the notice opens: the place the job lives. */
    static Intent open(Context c, InFlight.Job j) {
        String place = j.kind().place;
        if (place.startsWith("settings:")) return new Intent(c, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, place.substring("settings:".length()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent i = switch (place) {
            case "work" -> new Intent(c, MainActivity.class).putExtra("tab", 3).putExtra("work", j.kind() == InFlight.Kind.WORK ? j.ref() : "");
            case "records" -> new Intent(c, MainActivity.class).putExtra("tab", 1);
            case "gallery" -> new Intent(c, MainActivity.class).putExtra("tab", 4);
            case "board" -> j.ref().isBlank() ? new Intent(c, BoardActivity.class) : new Intent(c, BoardActivity.class).putExtra(BoardActivity.OPEN, j.ref());
            case "project" -> j.ref().isBlank() ? new Intent(c, PagesActivity.class) : new Intent(c, ProjectActivity.class).putExtra(ProjectActivity.ID, j.ref());
            case "screen" -> new Intent(c, ScreenRecordActivity.class);
            case "school" -> new Intent(c, SchoolActivity.class);
            case "chat" -> new Intent(c, MainChatActivity.class);
            case "lab" -> new Intent(c, LabActivity.class).putExtra(LabActivity.OPEN, j.ref());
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
