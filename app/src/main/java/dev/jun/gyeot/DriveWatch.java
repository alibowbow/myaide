package dev.jun.gyeot;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import dev.jun.gyeot.core.Driving;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * While a voice assistant call runs: whether the user drives (core/Driving) and when the navigation app speaks. On 준's
 * drive the call never knew 네이버 지도 was guiding him, and its answers ran over the turn-by-turn prompts. Navigation comes
 * from the notices NoticeListener keeps as they come (no words read, no binder call here), the car from the call's outputs
 * (car(), from AssistantService.routeChanged), the navigation voice from other apps' playback (a player whose use is
 * navigation guidance; Android tells every app which uses play, never what). changed hears the drive's state before and
 * now when it changes; guidance hears whether the navigation voice plays, when that changes. Main thread.
 *
 * <p>A navigation player is a prompt only when it starts while the call watches: one already started as the call begins (a
 * player kept open between beeps, as SoundPool is from its first play until released) made the first 12 s of every call
 * deaf to the microphone and the answer wait, and since it never stopped, no later prompt was seen. Such players, and one
 * that keeps playing past Speaker.GUIDANCE_MS, are counted out; a prompt is one more navigation player than those.
 */
final class DriveWatch implements AutoCloseable {
    private final AudioManager audio;
    private final Handler main;
    private final BiConsumer<Driving.State, Driving.State> changed;
    private final Consumer<Boolean> guidance;
    private final AudioManager.AudioPlaybackCallback playback = new AudioManager.AudioPlaybackCallback() {
        @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) { speak(speaking(configs)); }
    };
    private final Runnable notices = () -> post(this::look);
    private Driving.State state = Driving.State.NONE;
    private boolean car, speaking, closed;
    /** Navigation players that are no prompt: playing as the call began, or for longer than a prompt lasts. */
    private int kept;
    /** Each prompt's own mark: a check GUIDANCE_MS later finds whether it is still the same one. */
    private int prompt;

    /** Starts watching; the state as it is now is told at once when the user drives already (the call began on the road). */
    DriveWatch(Context context, Handler main, boolean car, BiConsumer<Driving.State, Driving.State> changed, Consumer<Boolean> guidance) {
        this.audio = context.getSystemService(AudioManager.class); this.main = main; this.car = car;
        this.changed = changed; this.guidance = guidance;
        NoticeListener.navigationChanged = notices;
        try { if (audio != null) { audio.registerAudioPlaybackCallback(playback, main); kept = navigation(audio.getActivePlaybackConfigurations()); } }
        catch (RuntimeException unavailable) { /* the focus path still gives way to a prompt */ }
        look();
    }
    /** How many players playing now are a navigation voice. */
    static int navigation(List<AudioPlaybackConfiguration> configs) {
        int n = 0;
        if (configs == null) return 0;
        for (AudioPlaybackConfiguration c : configs) {
            AudioAttributes a = c == null ? null : c.getAudioAttributes();
            if (a != null && a.getUsage() == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE) n++;
        }
        return n;
    }
    /** Whether the navigation voice speaks now: more navigation players than those that are no prompt (kept). */
    private boolean speaking(List<AudioPlaybackConfiguration> configs) {
        int n = navigation(configs);
        if (n < kept) kept = n;
        return n > kept;
    }
    /** The phone is in the car or not (the outputs changed). */
    void car(boolean inCar) { if (car == inCar) return; car = inCar; look(); }
    Driving.State state() { return state; }
    private void look() {
        if (closed) return;
        Driving.State now = Driving.of(NoticeListener.navigation(), car), before = state;
        if (now.equals(before)) return;
        state = now; changed.accept(before, now);
    }
    private void speak(boolean now) {
        if (closed || now == speaking) return;
        speaking = now; guidance.accept(now);
        if (!now) return;
        // A player still playing after a prompt's longest is no prompt: counted out, so later prompts are seen again.
        int mine = ++prompt;
        main.postDelayed(() -> {
            if (closed || !speaking || prompt != mine || audio == null) return;
            try { kept = navigation(audio.getActivePlaybackConfigurations()); } catch (RuntimeException unknown) { return; }
            speak(false);
        }, Speaker.GUIDANCE_MS);
    }
    private void post(Runnable r) { if (android.os.Looper.myLooper() == main.getLooper()) r.run(); else main.post(r); }
    @Override public void close() {
        closed = true;
        if (NoticeListener.navigationChanged == notices) NoticeListener.navigationChanged = null;
        try { if (audio != null) audio.unregisterAudioPlaybackCallback(playback); } catch (RuntimeException gone) { /* not registered */ }
    }
}
