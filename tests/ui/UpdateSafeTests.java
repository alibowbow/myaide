package dev.jun.gyeot;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.jun.gyeot.core.InFlight;
import dev.jun.gyeot.core.LabBook;
import dev.jun.gyeot.core.UpdateCheck;
import dev.jun.gyeot.core.UpdateHold;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 업데이트 중 작업 (준: "업데이트 중에 작업이 중단되지 않도록 해줘"): the app's own updater opened Android's installer while work
 * ran (the home shortcut did not even look), and the app installed over it; after an update the next process knew nothing of
 * what was cut. Here, with the update verified and ready: a job running holds the installer, the update page says
 * "‘연구실 연구’가 끝나면 업데이트할게요" with a small '지금 설치' (phone and Fold pictures in build/update-safe/); the job ends,
 * the installer opens; '지금 설치' asks once, naming what stops; two hours, it goes. After MY_PACKAGE_REPLACED with marks left
 * by the last process: 자율 연구 goes on once and says so, 퍼레's phone job and a reply are told ('다시 하기' on the phone job
 * only), and a second broadcast does nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UpdateSafeTests {
    private AppStore store;
    private File apk;

    @Before public void ready() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        store = app.store();
        UpdateWait.forget(); RunningWork.EXTRA.clear();
        java.lang.reflect.Field f = LabRunner.class.getDeclaredField("instance"); f.setAccessible(true); f.set(null, null);
        // No check of GitHub from the page while it opens: the update is set here.
        store.settings.edit().putLong("updateCheckedAt", System.currentTimeMillis()).commit();
        java.lang.reflect.Constructor<UpdateCheck.Update> make = UpdateCheck.Update.class.getDeclaredConstructor(String.class, String.class, String.class, String.class, String.class, long.class, List.class);
        make.setAccessible(true);
        store.updater.available = make.newInstance("9.9.9", "https://example.invalid/gyeot.apk", "", "00", "https://example.invalid/release", 1L, List.of());
        File folder = UpdateFiles.folder(app); folder.mkdirs();
        apk = new File(folder, UpdateCheck.readyName("9.9.9")); Files.write(apk.toPath(), new byte[]{1, 2, 3});
        store.updater.ready = apk;
        shadowOf(app.getPackageManager()).setCanRequestPackageInstalls(true);
    }
    @After public void forget() { UpdateWait.forget(); RunningWork.EXTRA.clear(); store.updater.available = null; store.updater.ready = null; }

    private static void idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)); }
    private static boolean says(View v, String words) {
        if (v instanceof TextView t && t.getText().toString().contains(words)) return true;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) if (says(g.getChildAt(i), words)) return true;
        return false;
    }
    private static View find(View v, Predicate<View> match) {
        if (match.test(v)) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View c = find(g.getChildAt(i), match); if (c != null) return c; }
        return null;
    }
    private Activity updatePage() {
        Intent page = new Intent(RuntimeEnvironment.getApplication(), MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update");
        Activity a = Robolectric.buildActivity(MainActivity.class, page).setup().get();
        idle(); return a;
    }
    private static void running(String what) {
        InFlight.Job job = new InFlight.Job("lab:p:" + what, InFlight.Kind.LAB, what, "문헌 조사 중", true, System.currentTimeMillis(), "p");
        RunningWork.EXTRA.put(job.id(), job); RunningWork.poke(); idle();
    }
    private static Intent installer(Activity a) {
        org.robolectric.shadows.ShadowActivity.IntentForResult started;
        while ((started = shadowOf(a).getNextStartedActivityForResult()) != null) if (Intent.ACTION_INSTALL_PACKAGE.equals(started.intent.getAction())) return started.intent;
        return null;
    }
    private static void shot(Activity a, String name) throws Exception { shot(a, null, name); }
    /** The screen, and the question over it (dimmed, the dialog in the middle) when there is one. */
    private static void shot(Activity a, Dialog over, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b); root.draw(canvas);
        if (over != null) {
            View d = over.getWindow().getDecorView();
            int w = over.getWindow().getAttributes().width;
            d.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.AT_MOST));
            d.layout(0, 0, d.getMeasuredWidth(), d.getMeasuredHeight());
            canvas.drawColor(0x99000000);
            canvas.save(); canvas.translate((root.getWidth() - d.getWidth()) / 2f, (root.getHeight() - d.getHeight()) / 2f); d.draw(canvas); canvas.restore();
        }
        File dir = new File(new File(System.getProperty("ui.output", "build/ui-verification")).getAbsoluteFile().getParentFile(), "update-safe"); dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    private void heldThenGoes(String name) throws Exception {
        Activity a = updatePage();
        running("자율 연구");
        UpdateWait.ready(store, apk); idle();
        assertNull("a job runs: Android's installer is not opened", installer(a));
        assertTrue(UpdateWait.holding());
        View decor = a.getWindow().getDecorView();
        assertTrue("the line where the update is offered", says(decor, "‘연구실 연구’가 끝나면 업데이트할게요"));
        View now = find(decor, v -> v instanceof TextView t && t.getText().toString().equals("지금 설치"));
        assertNotNull("a small '지금 설치'", now);
        float density = a.getResources().getDisplayMetrics().density;
        assertTrue("'지금 설치' is a chip, not a bar across the page: " + now.getWidth() / density + "dp", now.getWidth() < decor.getWidth() / 2);
        assertFalse("no big 설치 화면 열기 while it waits", says(decor, "설치 화면 열기"));
        shot(a, name);
        // The job ends: the installer opens by itself.
        RunningWork.EXTRA.clear(); RunningWork.poke(); idle();
        Intent install = installer(a);
        assertNotNull("the last job ended: Android's installer opens", install);
        assertEquals(UpdateFiles.uri(apk), install.getData());
        assertFalse(UpdateWait.holding());
    }
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void phoneHoldsTheInstallerWhileWorkRuns() throws Exception { heldThenGoes("phone_held"); }
    @Test @Config(qualifiers = "w841dp-h701dp-xhdpi") public void foldHoldsTheInstallerWhileWorkRuns() throws Exception { heldThenGoes("fold_held"); }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void installNowAsksOnceNamingWhatStops() throws Exception {
        Activity a = updatePage();
        running("자율 연구");
        UpdateWait.ready(store, apk); idle();
        View now = find(a.getWindow().getDecorView(), v -> v instanceof TextView t && t.getText().toString().equals("지금 설치"));
        while (!now.isClickable() && now.getParent() instanceof View p) now = p;
        int before = ShadowDialog.getShownDialogs().size();
        now.performClick(); idle();
        assertEquals("one question", before + 1, ShadowDialog.getShownDialogs().size());
        Dialog d = ShadowDialog.getLatestDialog();
        assertTrue(d instanceof AlertDialog);
        assertTrue("it names what stops", says(d.getWindow().getDecorView(), "연구실 연구가 멈춰요"));
        float density = a.getResources().getDisplayMetrics().density;
        assertEquals("the app's 320dp question", 320, Math.round(d.getWindow().getAttributes().width / density));
        shot(a, d, "phone_ask");
        ((AlertDialog) d).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle();
        assertNotNull("지금 설치: the installer at once, the job still running", installer(a));
        assertEquals("asked once", before + 1, ShadowDialog.getShownDialogs().size());
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void afterTwoHoursItGoesAnyway() throws Exception {
        Activity a = updatePage();
        running("자율 연구");
        UpdateWait.ready(store, apk); idle();
        assertNull(installer(a));
        UpdateWait.heldFor(UpdateHold.LIMIT_MS); RunningWork.poke(); idle();
        assertNotNull("two hours: the installer opens (Android asks 준 to confirm)", installer(a));
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void theHomeShortcutWaitsToo() throws Exception {
        running("자율 연구");
        Intent shortcut = HtmlWallpaper.target(RuntimeEnvironment.getApplication(), "update");
        Activity a = Robolectric.buildActivity(MainActivity.class, shortcut).setup().get(); idle();
        assertNull("the shortcut no longer opens the installer over running work", installer(a));
        assertTrue(UpdateWait.holding());
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void afterTheUpdateWhatWasCutGoesOnOnceOrIsTold() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        LabBook book = LabRunner.get(app).book();
        LabBook.Project p = book.create("반도체 수요", "내년 반도체 수요는?", "");
        book.autopilot(p.id(), "running");
        long started = System.currentTimeMillis() - 60_000;
        List<InFlight.Job> cut = List.of(
            new InFlight.Job("lab:" + p.id() + ":자율 연구", InFlight.Kind.LAB, "자율 연구", "문헌 조사 중", true, started, p.id()),
            new InFlight.Job("buddy:j1", InFlight.Kind.PHONE, "카카오톡: 엄마한테 카톡 보내 줘", "3단계 · 받는 사람 고름", false, started, "{\"request\":\"엄마한테 카톡 보내 줘\",\"who\":\"카카오톡\"}"),
            new InFlight.Job("answer:7", InFlight.Kind.ANSWER, "", "", false, started, "7"));
        RunningWork.newProcess();
        Files.writeString(new File(app.getFilesDir(), RunningWork.MARKS).toPath(), InFlight.marks(cut, 1, started), StandardCharsets.UTF_8);
        Intent replaced = new Intent(Intent.ACTION_MY_PACKAGE_REPLACED);
        new RunningWork.Updated().onReceive(app, replaced);
        RunningWork.settle(); idle();
        assertEquals("자율 연구 goes on once and says so", 1, resumedNotes(book, p.id()));
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        List<Notification> shown = shadowOf(nm).getAllNotifications();
        Notification lab = with(shown, "업데이트 뒤 이어서 하고 있어요"), phone = with(shown, "퍼레의 폰 조작이 업데이트로 멈췄어요"), reply = with(shown, "메인 대화 답이 업데이트로 멈췄어요");
        assertNotNull("the resumed research says so: " + titles(shown), lab);
        assertNotNull("퍼레's phone job is told, not repeated: " + titles(shown), phone);
        assertTrue("where it was cut", phone.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("‘3단계 · 받는 사람 고름’에서 끊겼어요"));
        assertEquals("'다시 하기' on 퍼레's job", "다시 하기", phone.actions[0].title.toString());
        assertNotNull("the cut reply is told: " + titles(shown), reply);
        assertTrue("its tap: 이어서 답하기", reply.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("이어서 답하기"));
        assertTrue("no '다시 하기' on a reply", reply.actions == null || reply.actions.length == 0);
        int count = shown.size();
        // A second broadcast (and the next start) finds nothing to do.
        new RunningWork.Updated().onReceive(app, replaced);
        RunningWork.settle(); idle();
        assertEquals("nothing told twice", count, shadowOf(nm).getAllNotifications().size());
        assertEquals("nothing resumed twice", 1, resumedNotes(book, p.id()));
    }
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void aResearchThatHadFinishedIsLeftAlone() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        LabBook book = LabRunner.get(app).book();
        LabBook.Project p = book.create("끝난 연구", "질문", "");
        book.autopilot(p.id(), "done");
        RunningWork.newProcess();
        Files.writeString(new File(app.getFilesDir(), RunningWork.MARKS).toPath(),
            InFlight.marks(List.of(new InFlight.Job("lab:" + p.id() + ":자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, 1, p.id())), 1, 1), StandardCharsets.UTF_8);
        new RunningWork.Updated().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        RunningWork.settle(); idle();
        assertEquals("it ended before the update: not started again", 0, resumedNotes(book, p.id()));
        assertTrue("and nothing to tell", shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications().isEmpty());
    }

    // ── the review ──

    private static int installers(Activity a) {
        int n = 0; org.robolectric.shadows.ShadowActivity.IntentForResult started;
        while ((started = shadowOf(a).getNextStartedActivityForResult()) != null) if (Intent.ACTION_INSTALL_PACKAGE.equals(started.intent.getAction())) n++;
        return n;
    }
    /** The last job ended a moment ago and no read of it has run yet when 준 taps the update shortcut: one installer, not two. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void theInstallerOpensOnceWhenTheHoldEndsAtTheTap() throws Exception {
        Activity a = updatePage();
        running("자율 연구");
        UpdateWait.ready(store, apk); idle();
        assertTrue(UpdateWait.holding());
        RunningWork.EXTRA.clear(); // ended, not yet read (the next tick or change would)
        UpdateWait.ready(store, apk); idle();
        assertEquals("one installer", 1, installers(a));
        assertFalse(UpdateWait.holding());
    }
    /** '지금 설치' at the moment the last job ended: one installer. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void installNowWhenTheWorkJustEndedOpensOnce() throws Exception {
        Activity a = updatePage();
        running("자율 연구");
        UpdateWait.ready(store, apk); idle();
        RunningWork.EXTRA.clear();
        int dialogs = ShadowDialog.getShownDialogs().size();
        UpdateWait.askNow(a, store); idle();
        assertEquals("one installer", 1, installers(a));
        assertEquals("nothing to ask: the work ended", dialogs, ShadowDialog.getShownDialogs().size());
    }
    /**
     * The hold ends while the app is away: one notice says the work ended. 준 then starts other work and comes back: the
     * update waits again instead of opening over it.
     */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void anUpdateLetGoWhileAwayWaitsForWorkStartedSince() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        org.robolectric.android.controller.ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class,
            new Intent(app, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update")).setup();
        idle();
        running("자율 연구");
        UpdateWait.ready(store, apk); idle();
        page.pause().stop(); idle();
        RunningWork.EXTRA.clear(); RunningWork.poke(); idle();
        assertFalse(UpdateWait.holding());
        assertTrue(UpdateWait.letGo());
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        Notification ready = with(shadowOf(nm).getAllNotifications(), "업데이트를 설치할 수 있어요");
        assertNotNull("one notice while away", ready);
        assertTrue(ready.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("하던 작업이 끝났어요"));
        // 준 starts a recording, then comes back to the app.
        InFlight.Job rec = new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, System.currentTimeMillis(), "");
        RunningWork.EXTRA.put(rec.id(), rec); RunningWork.poke(); idle();
        page.start().resume(); idle();
        assertNull("not opened over the recording started since", installer(page.get()));
        assertTrue("held again", UpdateWait.holding());
        assertTrue(says(page.get().getWindow().getDecorView(), "‘녹음’이 끝나면 업데이트할게요"));
        RunningWork.EXTRA.clear(); RunningWork.poke(); idle();
        assertNotNull("the recording ended: now it opens", installer(page.get()));
    }
    /** Nothing ran and the app went away during the download: as before, a notice line only, no notification, nothing to the front. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void neverHeldWhileAwayPostsNothing() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        org.robolectric.android.controller.ActivityController<MainActivity> page = Robolectric.buildActivity(MainActivity.class,
            new Intent(app, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "update")).setup();
        idle();
        page.pause().stop(); idle();
        while (shadowOf(app).getNextStartedActivity() != null) { /* what the page itself opened */ }
        UpdateWait.ready(store, apk); idle();
        assertNull("no 'work ended' notification", with(shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications(), "업데이트를 설치할 수 있어요"));
        assertNull("nothing pulled to the front", shadowOf(app).getNextStartedActivity());
        assertFalse(UpdateWait.letGo());
        assertTrue(store.updater.notice, store.updater.notice.contains("설치 화면 열기"));
    }
    /** A crash (the same version): 자율 연구 is not started again by itself (a run that brought the app down would loop); it is told, paused. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void aCrashToldTheResearchNotRestartedIt() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        LabBook book = LabRunner.get(app).book();
        LabBook.Project p = book.create("반도체 수요", "내년 반도체 수요는?", "");
        book.autopilot(p.id(), "running");
        long version = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).getLongVersionCode();
        RunningWork.newProcess();
        Files.writeString(new File(app.getFilesDir(), RunningWork.MARKS).toPath(),
            InFlight.marks(List.of(new InFlight.Job("lab:" + p.id() + ":자율 연구", InFlight.Kind.LAB, "자율 연구", "문헌 조사 중", true, 5, p.id())), version, 5), StandardCharsets.UTF_8);
        new RunningWork.Updated().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        RunningWork.settle(); idle();
        assertEquals("not started again after a crash", 0, resumedNotes(book, p.id()));
        assertEquals("it waits as paused: 이어서 연구 keeps its budget", "paused", book.autopilot(p.id()));
        Notification told = with(shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications(), "연구실 연구가 앱이 닫혀서 멈췄어요");
        assertNotNull("told", told);
        assertTrue(told.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("이어서 연구"));
    }
    /** The next update cuts the same kind again (a new run): told and resumed again, once. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void theNextUpdatesCutOfTheSameKindIsHandledToo() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        LabBook book = LabRunner.get(app).book();
        LabBook.Project p = book.create("두 번 끊긴 연구", "질문", "");
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        for (int round = 1; round <= 2; round++) {
            book.autopilot(p.id(), "running");
            long started = round * 1000L;
            RunningWork.newProcess();
            Files.writeString(new File(app.getFilesDir(), RunningWork.MARKS).toPath(), InFlight.marks(List.of(
                new InFlight.Job("lab:" + p.id() + ":자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, started, p.id()),
                new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, started, "")), round, started), StandardCharsets.UTF_8);
            nm.cancelAll();
            new RunningWork.Updated().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
            RunningWork.settle(); idle();
            assertEquals("round " + round + ": resumed once more", round, resumedNotes(book, p.id()));
            assertNotNull("round " + round + ": the recording is told", with(shadowOf(nm).getAllNotifications(), "녹음이 업데이트로 멈췄어요"));
            LabRunner runner = LabRunner.get(app); runner.stop(p.id());
            for (int i = 0; i < 200 && runner.busy(p.id()); i++) { Thread.sleep(50); idle(); }
            assertFalse("the resumed run ended before the next round", runner.busy(p.id()));
        }
    }
    /** A tap on a cut notice opens where the job is started again. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void aCutNoticeOpensWhereTheJobLives() {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        Intent control = RunningWork.open(app, new InFlight.Job("voice-control", InFlight.Kind.VOICE_CONTROL, "", "", false, 1, ""));
        assertEquals("control", control.getStringExtra(MainActivity.SETTINGS_PAGE));
        assertEquals("backup", RunningWork.open(app, new InFlight.Job("backup", InFlight.Kind.BACKUP, "", "", false, 1, "")).getStringExtra(MainActivity.SETTINGS_PAGE));
        assertEquals("antigravity", RunningWork.open(app, new InFlight.Job("linux", InFlight.Kind.LINUX, "", "", false, 1, "")).getStringExtra(MainActivity.SETTINGS_PAGE));
        Intent board = RunningWork.open(app, new InFlight.Job("board", InFlight.Kind.BOARD, "", "", false, 1, "b7"));
        assertEquals(BoardActivity.class.getName(), board.getComponent().getClassName()); assertEquals("b7", board.getStringExtra(BoardActivity.OPEN));
        Intent project = RunningWork.open(app, new InFlight.Job("project", InFlight.Kind.PROJECT, "", "", false, 1, "pj"));
        assertEquals(ProjectActivity.class.getName(), project.getComponent().getClassName()); assertEquals("pj", project.getStringExtra(ProjectActivity.ID));
        assertEquals(ScreenRecordActivity.class.getName(), RunningWork.open(app, new InFlight.Job("screen", InFlight.Kind.SCREEN, "", "", false, 1, "")).getComponent().getClassName());
        assertEquals(4, RunningWork.open(app, new InFlight.Job("video:v", InFlight.Kind.VIDEO, "", "", false, 1, "v")).getIntExtra("tab", -1));
    }

    private static int readMarksCount(GyeotApp app) throws Exception {
        File f = new File(app.getFilesDir(), RunningWork.MARKS);
        return f.isFile() ? InFlight.read(Files.readString(f.toPath())).jobs().size() : 0;
    }
    private static int resumedNotes(LabBook book, String project) {
        int n = 0; for (LabBook.Note note : book.notes(project)) if (note.text().contains("멈췄던") && note.text().contains("이어서 해요")) n++;
        return n;
    }
    private static Notification with(List<Notification> all, String title) {
        for (Notification n : all) { CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE); if (t != null && t.toString().contains(title)) return n; }
        return null;
    }
    private static List<String> titles(List<Notification> all) { List<String> out = new ArrayList<>(); for (Notification n : all) out.add(String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE))); return out; }
}
