package dev.jun.gyeot;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayDeque;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * One question to the owner before data leaves for a place he did not choose (데이터 탈취 방어): a browser step that would carry
 * what the task read to a new site, a mail to someone he did not name, a connector's first write somewhere. It is the app's small
 * question window (Ui.dialog, 320dp wide) with the site or recipient and the data in it and two buttons, 보내기 and 막기: one tap.
 * It comes up at once on whichever screen of the app is in front; when none is, a notification opens the app and it comes up
 * there. Closing it is 막기. Nothing is sent while it waits, and nothing about it times out: the work that asked waits, and the
 * owner can stop that work as always (cancel). Questions come one at a time, in order. Main thread inside; ask from anywhere.
 */
final class OwnerAsk {
    private OwnerAsk() {}
    static final String CHANNEL = "owner_questions";
    private static final int NOTIFICATION = 7_311;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** A question and where its answer goes (main thread, once). */
    static final class Question {
        final String title, body, yes, no;
        final Class<? extends Activity> opens;
        final Consumer<Boolean> answer;
        boolean done;
        AlertDialog shown; Activity on;
        Question(String title, String body, String yes, String no, Class<? extends Activity> opens, Consumer<Boolean> answer) {
            this.title = title; this.body = body; this.yes = yes; this.no = no; this.opens = opens; this.answer = answer;
        }
    }
    private static final ArrayDeque<Question> waiting = new ArrayDeque<>();
    private static volatile Question showing;
    /** Whether a question is on screen now (SelfGuard: phone control never presses its 보내기/막기). */
    static boolean asking() {
        Question q = showing;
        return q != null && (q.on == null || !(q.on.isFinishing() || q.on.isDestroyed()));
    }
    /** Tests: no question left from a test before. */
    static void clearForTest() { showing = null; waiting.clear(); }
    private static Context app;

    /** Asks; answer hears true for 보내기, false for 막기, on the main thread. The returned question can be withdrawn (cancel). */
    static Question ask(Context context, String title, String body, String yes, String no, Class<? extends Activity> opens, Consumer<Boolean> answer) {
        Question q = new Question(title, body, yes, no, opens == null ? MainActivity.class : opens, answer);
        Context application = context.getApplicationContext();
        MAIN.post(() -> { app = application; waiting.add(q); next(); });
        return q;
    }
    /**
     * Asks and waits for the answer on this (worker) thread: true only for 보내기. stopped ends the wait (the reply or the task was
     * stopped): the question is withdrawn and CancellationException thrown, so nothing is sent.
     */
    static boolean await(Context context, String title, String body, String yes, String no, Class<? extends Activity> opens, BooleanSupplier stopped) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("OwnerAsk.await on the main thread");
        CountDownLatch answered = new CountDownLatch(1); boolean[] allowed = {false};
        Question q = ask(context, title, body, yes, no, opens, yes_ -> { allowed[0] = yes_; answered.countDown(); });
        try {
            while (!answered.await(250, TimeUnit.MILLISECONDS)) if (stopped != null && stopped.getAsBoolean()) { cancel(q); throw new CancellationException("답변을 멈췄어요."); }
        } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); cancel(q); throw new CancellationException("답변을 멈췄어요."); }
        return allowed[0];
    }
    /** The work that asked stopped: its question goes away unanswered (its answer is never heard). */
    static void cancel(Question q) {
        if (q == null) return;
        MAIN.post(() -> {
            if (q.done) return;
            q.done = true; waiting.remove(q);
            if (showing == q) { showing = null; if (q.shown != null && q.shown.isShowing()) q.shown.dismiss(); }
            clearNotice(); next();
        });
    }
    /** An app screen came to the front (GyeotApp): a waiting question comes up on it, or one shown on a screen behind moves to it. */
    static void resumed(Activity activity) {
        MAIN.post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            if (showing != null && showing.on != activity && !showing.done) {
                Question moved = showing; showing = null; moved.on = null;
                AlertDialog old = moved.shown; moved.shown = null;
                if (old != null && old.isShowing()) old.dismiss();
                waiting.addFirst(moved);
            }
            next();
        });
    }
    private static void next() {
        while (!waiting.isEmpty() && waiting.peekFirst().done) waiting.pollFirst();
        if (showing != null || waiting.isEmpty()) return;
        Activity front = app instanceof GyeotApp g ? g.resumed() : null;
        if (front == null || front.isFinishing() || front.isDestroyed()) { notice(waiting.peekFirst()); return; }
        show(front, waiting.pollFirst());
    }
    /** The question on activity (tests call it directly). */
    static AlertDialog show(Activity activity, Question q) {
        showing = q; q.on = activity;
        AlertDialog dialog = Ui.dialog(activity).setTitle(q.title).setMessage(q.body)
            .setPositiveButton(q.yes, (d, which) -> finish(q, true))
            .setNegativeButton(q.no, (d, which) -> finish(q, false)).create();
        q.shown = dialog;
        dialog.setOnDismissListener(d -> {
            if (q.done || q.shown != dialog) return;
            // The screen went away under it (closed, turned): it comes up again on the next screen in front, still unanswered.
            if (activity.isFinishing() || activity.isDestroyed() || activity.isChangingConfigurations()) {
                q.shown = null; q.on = null; if (showing == q) showing = null; waiting.addFirst(q); next(); return;
            }
            finish(q, false);
        });
        clearNotice();
        dialog.show();
        return dialog;
    }
    private static void finish(Question q, boolean allowed) {
        if (q.done) return;
        q.done = true;
        if (showing == q) showing = null;
        q.shown = null; q.on = null;
        try { q.answer.accept(allowed); } finally { next(); }
    }
    /** No screen of the app is in front: a notification that opens it, where the question then comes up. */
    private static void notice(Question q) {
        if (q == null || app == null) return;
        try {
            NotificationManager manager = app.getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "보내기 전 확인", NotificationManager.IMPORTANCE_HIGH));
            PendingIntent open = PendingIntent.getActivity(app, NOTIFICATION, new Intent(app, q.opens).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            String first = q.body.contains("\n") ? q.body.substring(0, q.body.indexOf('\n')) : q.body;
            String text = first + " 눌러서 " + q.yes + " 또는 " + q.no + "를 골라 주세요. 고르기 전에는 보내지 않아요.";
            manager.notify(NOTIFICATION, new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(q.title)
                .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true).setContentIntent(open).build());
        } catch (RuntimeException unavailable) { /* the question still comes up the next time the app is opened */ }
    }
    private static void clearNotice() {
        if (app == null) return;
        try { app.getSystemService(NotificationManager.class).cancel(NOTIFICATION); } catch (RuntimeException ignored) {}
    }
}
