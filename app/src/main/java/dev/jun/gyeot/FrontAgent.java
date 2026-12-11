package dev.jun.gyeot;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The screen in front that has an AI of its own takes the owner's words, the same way from every agent (준: "Ai브라우저 화면을
 * 띄운상태인데 음성조작으로 브라우저 자유자재 조작이 안돼", "모든 기능이 에이전트가 사용하기 쉽게 유기적으로 에이전트 친화적인 환경을
 * 조성해줘"): before, 음성조작 handed whatever no tool did to the main chat in the background, which works in a tab of its own
 * and answered "지금 보이는 브라우저에 새 탭을 직접 띄울 수는 없어요" while the AI 브라우저 stood open in front.
 * <p>
 * Every chat input (a screen with ui.sendButton: the AI 브라우저, the main chat, 작업창, 영상 대화, 마이튜브 대화, 선생님, 연구실,
 * 프로젝트) puts itself here once with its name, its field and how it sends (as if the words were typed and sent), whether its
 * AI is busy now and how to stop it; tools/build.py's check_front_agents fails a screen with a send button that does not. An
 * agent asks {@link #now()} which one stands in front (its field shown in the resumed screen) and gives it the words with
 * {@link Entry#take}. A screen whose AI acts on the screen itself (the AI 브라우저: tabs, sites, presses, scrolling) says so
 * ({@link Entry#drives}), and may do short orders itself with no AI ({@link Entry#quick}). Main thread for the entries; now() may
 * be asked from any thread.
 */
final class FrontAgent {
    private FrontAgent() {}

    /**
     * One screen's input. name: what the owner calls it ("AI 브라우저"); main: the main chat (음성조작's hand-over already goes
     * there, with its spoken briefing); drives: its AI works on what the screen shows; take: the words sent as typed (false when
     * the screen could not take them); quick: a short order done at once with no AI (false when the words are not one).
     */
    static final class Entry {
        final String name; final boolean main, drives;
        private final WeakReference<Activity> activity; private final WeakReference<View> field;
        private final Predicate<String> take, quick; private final BooleanSupplier busy; private final Runnable stop;
        private BooleanSupplier overlayVisible;
        Entry(Activity activity, String name, View field, boolean main, boolean drives, Predicate<String> take, Predicate<String> quick, BooleanSupplier busy, Runnable stop) {
            this.activity = new WeakReference<>(activity); this.field = new WeakReference<>(field); this.name = name; this.main = main; this.drives = drives;
            this.take = take; this.quick = quick; this.busy = busy; this.stop = stop;
        }
        /** The words sent as if typed and sent here (main thread). */
        boolean take(String words) { try { return take.test(words); } catch (RuntimeException failed) { return false; } }
        /** A short order of this screen's done at once (main thread). */
        boolean quick(String words) { try { return quick != null && quick.test(words); } catch (RuntimeException failed) { return false; } }
        /** Its AI works now (main thread). */
        boolean busy() { try { return busy != null && busy.getAsBoolean(); } catch (RuntimeException failed) { return false; } }
        /** Stops its AI (main thread). */
        void stop() { if (stop != null) try { stop.run(); } catch (RuntimeException ignored) {} }
        boolean shown() {
            Activity a = activity.get(); View f = field.get();
            if (f == null || !f.isAttachedToWindow() || !f.isShown() || f.getWindowVisibility() != View.VISIBLE) return false;
            return overlayVisible != null ? overlayVisible.getAsBoolean() : a != null && a == resumed() && !a.isFinishing();
        }
        boolean of(Activity a) { return activity.get() == a; }
    }

    private static final List<Entry> entries = new ArrayList<>();
    private static Entry overlay;
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Tests: an entry stands in front whatever is shown (null: the real screens). */
    static volatile Entry pretend;

    /** A chat input whose send reads its field: the words go in the field and send runs (taken when the field emptied). */
    static Entry put(Activity activity, String name, EditText field, Runnable send, BooleanSupplier busy, Runnable stop) {
        return put(activity, name, field, false, false, words -> {
            field.setText(words); field.setSelection(field.length());
            send.run();
            return !words.strip().equals(field.getText().toString().strip());
        }, null, busy, stop);
    }
    static Entry put(Activity activity, String name, View field, boolean main, boolean drives, Predicate<String> take, Predicate<String> quick, BooleanSupplier busy, Runnable stop) {
        watch(activity.getApplication());
        Entry e = new Entry(activity, name, field, main, drives, take, quick, busy, stop);
        synchronized (entries) { entries.removeIf(old -> old.activity.get() == null || old.field.get() == null || old.of(activity) && old.field.get() == field); entries.add(e); }
        return e;
    }
    /** A composer attached to an accessibility overlay has no resumed Activity. Its owner checks the current app. */
    static void put(String name, View field, BooleanSupplier visible, Predicate<String> take, BooleanSupplier busy, Runnable stop) {
        Entry entry = new Entry(null, name, field, false, true, take, null, busy, stop);
        entry.overlayVisible = visible;
        field.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View view) { overlay = entry; }
            public void onViewDetachedFromWindow(View view) { if (overlay == entry) overlay = null; }
        });
        if (field.isAttachedToWindow()) overlay = entry;
    }
    /** The screen's inputs are gone (it was destroyed). */
    static void drop(Activity activity) {
        synchronized (entries) { entries.removeIf(e -> e.of(activity) || e.activity.get() == null); }
        synchronized (places) { places.removeIf(p -> p.activity.get() == null || p.activity.get() == activity); }
    }

    // ── Places of a screen with no AI of its own (메타 레이더's tabs) ─────────────────────────────────

    /**
     * A screen of this app whose places words name (core/ScreenPlaces: "추천 보여줘" over 메타 레이더; 2026-12-08 it went to a phone
     * job, which never presses this app's own screens, and failed): its name, the places' names, and how it opens one (true when
     * it did). Main thread for go.
     */
    static final class Places {
        final String name; private final WeakReference<Activity> activity;
        private final java.util.function.Supplier<List<String>> names; private final Predicate<String> go;
        Places(Activity activity, String name, java.util.function.Supplier<List<String>> names, Predicate<String> go) { this.activity = new WeakReference<>(activity); this.name = name; this.names = names; this.go = go; }
        /** The place the words name opened: its name, "" when they name none (main thread). */
        String open(String words) {
            String place;
            try { place = dev.jun.gyeot.core.ScreenPlaces.named(words, name, names.get()); } catch (RuntimeException unreadable) { return ""; }
            if (place.isEmpty()) return "";
            try { return go.test(place) ? place : ""; } catch (RuntimeException failed) { return ""; }
        }
    }
    private static final List<Places> places = new ArrayList<>();
    /** Tests: a screen's places stand in front whatever is shown. */
    static volatile Places pretendPlaces;
    static Places places(Activity activity, String name, java.util.function.Supplier<List<String>> names, Predicate<String> go) {
        watch(activity.getApplication());
        Places p = new Places(activity, name, names, go);
        synchronized (places) { places.removeIf(old -> old.activity.get() == null || old.activity.get() == activity); places.add(p); }
        return p;
    }
    /**
     * The place of the screen in front that the words name, opened there: "메타 레이더 · 추천", "" when no screen of places is in
     * front or the words name none of them. Any thread (waits for the main thread, at most 2 s).
     */
    static String openPlace(String words) {
        String[] out = {""};
        onMain(() -> {
            Places p = pretendPlaces;
            if (p == null) { Activity a = resumed(); synchronized (places) { for (Places one : places) if (a != null && one.activity.get() == a && !a.isFinishing()) p = one; } }
            if (p == null) return false;
            String place = p.open(words);
            if (!place.isEmpty()) out[0] = p.name + " · " + place;
            return !place.isEmpty();
        });
        return out[0];
    }

    /** The resumed screen: the app's own watch (GyeotApp), else this one's (an input put before the app's watch ran). */
    private static Activity resumed() {
        GyeotApp app = APP; Activity a = app == null ? null : app.resumed();
        return a != null ? a : resumed.get();
    }
    private static GyeotApp APP;
    /**
     * A new application (the process started; under Robolectric, every test): the screens the last one put are gone, and its
     * resumed screen is not this one's. Before, a screen a test left resumed stood "in front" for the tests after it (0.4.754
     * to 0.4.756 failed CI: 음성조작's words went to it instead of the phone job or the main chat).
     */
    static void started(GyeotApp app) {
        overlay = null;
        synchronized (entries) { entries.clear(); }
        synchronized (places) { places.clear(); }
        pretendPlaces = null;
        APP = app; resumed = new WeakReference<>(null); watched = null;
    }
    private static Application watched;
    private static void watch(Application app) {
        if (app instanceof GyeotApp g) APP = g;
        if (app == null || app == watched) return;
        watched = app; resumed = new WeakReference<>(null);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { resumed = new WeakReference<>(a); }
            @Override public void onActivityPaused(Activity a) { if (resumed.get() == a) resumed = new WeakReference<>(null); }
            @Override public void onActivityDestroyed(Activity a) { drop(a); }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        });
    }
    /** The input standing in front now: the last put whose field shows in the resumed screen; null for none. Any thread. */
    static Entry now() {
        Entry p = pretend; if (p != null) return p;
        if (Looper.myLooper() == Looper.getMainLooper()) return find();
        Entry[] out = {null}; java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        MAIN.post(() -> { try { out[0] = find(); } finally { done.countDown(); } });
        try { done.await(600, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        return out[0];
    }
    private static Entry find() {
        if (overlay != null && overlay.shown()) return overlay;
        synchronized (entries) { for (int i = entries.size() - 1; i >= 0; i--) if (entries.get(i).shown()) return entries.get(i); }
        return null;
    }
    /** Runs on the main thread and waits for its answer (at most 2 s); false when it did not come. */
    static boolean onMain(java.util.function.BooleanSupplier work) {
        if (Looper.myLooper() == Looper.getMainLooper()) return work.getAsBoolean();
        boolean[] out = {false}; java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        MAIN.post(() -> { try { out[0] = work.getAsBoolean(); } catch (RuntimeException failed) { out[0] = false; } finally { done.countDown(); } });
        try { if (!done.await(2, java.util.concurrent.TimeUnit.SECONDS)) return false; } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return false; }
        return out[0];
    }
}
