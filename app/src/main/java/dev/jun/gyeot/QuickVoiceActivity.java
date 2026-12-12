package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import dev.jun.gyeot.core.Brand;
import dev.jun.gyeot.core.GeminiProtocol;

/**
 * "들퍼레 바로 대화": a see-through entry (app shortcut, quick settings tile, assist gesture) that starts the voice assistant, or
 * ends voice when it is already on; the edge button starts 음성조작 모드 here (MODE). It stays (invisibly) on screen until the service holds the
 * microphone, because Android grants a foreground service the microphone only while the app is visible. Without a key or
 * microphone permission it opens 들퍼레, which asks for what is missing.
 */
public final class QuickVoiceActivity extends Activity {
    /**
     * Which mode (준: "기본을 음성조작 모드로 하고", "음성조작 모드상태에서 음성대화모드로 전환해달라고 말하면 그때 켜지는 걸로"): CONTROL
     * (the edge handle's pull: 음성조작 모드 on, or what runs ends) or VOICE; SWITCH: said in the other mode, which ends first. No
     * mode: the voice assistant, as the shortcut, the tile and the assist gesture always started.
     */
    static final String MODE = "gyeot.quick_mode", CONTROL = "control", VOICE = "voice", SWITCH = "gyeot.quick_switch";
    static final String TEXT = "text_answer";
    /** Long enough for the service to start; if voice fails, the error shows in 들퍼레's notification. */
    private static final long WAIT_MS = 4000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable observer = this::check;
    private AppStore store;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Invisible and see-through to touches, so the app underneath keeps working while voice starts.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        store = ((GyeotApp) getApplication()).store();
        if (state != null) { close(); return; }
        // 데이터 탈취 방어: only the app itself, the home screen and the system (the assistant gesture) start voice from here;
        // another app's intent is ignored (voice arms phone control and takes what it hears as the owner's orders).
        if (!VoiceEntry.quickVoiceAllowed(this)) { close(); return; }
        String mode = getIntent().getStringExtra(MODE); boolean switching = getIntent().getBooleanExtra(SWITCH, false);
        // '다시 켜기' on the notice an update left (RunningWork): start only. A mode already on stays on, and neither mode is
        // turned off by it (a second tap, or one after 준 turned it on with the edge handle, never ends anything).
        if (RunningWork.rearmed(this, getIntent()) && (store.voiceActive || store.voiceControlActive)) { close(); return; }
        if (TEXT.equals(mode)) { control(true); return; }
        if (CONTROL.equals(mode)) { control(switching); return; }
        // The Gemini key, or on GPT·Grok (음성 비서 엔진) that voice's sign-in or key.
        boolean ready = VoiceCredentials.assistantUsable(store) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        try {
            if (!ready) { startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.START_VOICE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); close(); return; }
            Intent intent = new Intent(this, AssistantService.class);
            if (store.voiceActive) {
                if (!switching) startService(intent.setAction(AssistantService.END_LIVE));
                close(); return;
            }
            // The two never hear together (both would act on the same words: two tracks skipped, a call heard twice): any entry
            // that starts voice conversation (the tile, the taskbar, the wake word, the assist gesture) ends 음성조작 모드 first.
            if (store.voiceControlActive) VoiceControlService.stop(this, null, "음성 대화가 켜짐");
            intent.setAction(AssistantService.LIVE).putExtra("mode", GeminiProtocol.ASSISTANT);
            if (store.serviceActive) startService(intent); else startForegroundService(intent);
        } catch (Exception e) { store.error(Brand.EUL + " 시작하지 못했어요: " + e.getClass().getSimpleName()); close(); return; }
        store.observe(observer);
        main.postDelayed(this::close, WAIT_MS);
    }
    /**
     * 음성조작 모드 (VoiceControlService): a pull starts it, or ends what runs (core/VoiceControl.edge); said in voice conversation
     * ("음성조작 모드로 바꿔"), voice ends first and it starts. Without the microphone permission its settings page opens.
     */
    private void control(boolean switching) {
        controlling = true;
        try {
            boolean text = TEXT.equals(getIntent().getStringExtra(MODE));
            if (switching) {
                if (store.voiceControlActive && !text) { close(); return; }
                if (store.voiceActive) startService(new Intent(this, AssistantService.class).setAction(AssistantService.END_LIVE));
            } else switch (dev.jun.gyeot.core.VoiceControl.edge(store.voiceControlActive, store.voiceActive)) {
                case END_VOICE -> { startService(new Intent(this, AssistantService.class).setAction(AssistantService.END_LIVE)); close(); return; }
                case END_CONTROL -> { VoiceControlService.stop(this, "음성조작을 껐어요", "가장자리 당김"); close(); return; }
                default -> {}
            }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "control").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                close(); return;
            }
            Intent start = new Intent(this, VoiceControlService.class).setAction(VoiceControlService.START);
            if (text) start.putExtra(MODE, TEXT);
            startForegroundService(start);
            if (store.voiceControlActive) { close(); return; }
        } catch (Exception e) { store.error("음성조작 모드를 시작하지 못했어요: " + e.getClass().getSimpleName()); close(); return; }
        store.observe(observer);
        main.postDelayed(this::close, WAIT_MS);
    }
    private boolean controlling;
    private void check() { if (controlling ? store.voiceControlActive : store.voiceActive) close(); }
    private void close() {
        if (isFinishing()) return;
        finish();
    }
    @Override protected void onDestroy() { store.unobserve(observer); main.removeCallbacksAndMessages(null); super.onDestroy(); }
}
