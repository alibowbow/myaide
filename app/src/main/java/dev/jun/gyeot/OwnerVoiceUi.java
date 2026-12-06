package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.OwnerVoice;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 설정 → 음성조작 모드 → 내 목소리만 듣기 (core/OwnerVoice): one choice row (끔 · 느슨하게 · 보통 · 엄격하게) and, while it is on,
 * the row that enrolls the owner's voice. Turning it on downloads the speaker model once (its size shown, then checked) and
 * then opens the enrollment sheet: three sentences read one by one, each cut where it ends (VoiceCapture), turned into the
 * voice's numbers by the model, checked to be the same voice, and kept on the phone only. A running mode is told at once.
 */
final class OwnerVoiceUi {
    /** Downloads and the model's work for enrolling, one at a time, off the main thread. */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-owner-voice-ui"); t.setDaemon(true); return t; });
    private static final String[] LABELS = {"끔", "느슨하게", "보통", "엄격하게"};
    private static final int MIC = 43;

    private final Activity activity;
    private final Ui ui;
    private final AppStore store;
    private final Runnable redraw;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView state;
    /** The page drawn last (a redraw makes a new one): a download's progress goes to its row. */
    private static OwnerVoiceUi latest;

    OwnerVoiceUi(Activity activity, Ui ui, AppStore store, Runnable redraw) { this.activity = activity; this.ui = ui; this.store = store; this.redraw = redraw; }

    /** The rows, added to the group. */
    void addTo(LinearLayout group) {
        latest = this;
        OwnerVoice.Level level = OwnerVoiceModel.level(store);
        ui.addRow(group, ui.choiceRow("내 목소리만 듣기", "내 목소리만 듣기", "", LABELS, OwnerVoice.LEVELS.indexOf(level), index -> choose(OwnerVoice.LEVELS.get(index))), true);
        OwnerVoice.Profile known = OwnerVoiceModel.known();
        if (level == OwnerVoice.Level.OFF && (known == null || !known.ready())) {
            // Enrolled before and turned off: its row (to enroll again or delete) once the file is read.
            if (known == null) WORK.execute(() -> { if (OwnerVoiceModel.profile(activity).ready()) main.post(this::changed); });
            return;
        }
        boolean enrolled = known != null && known.ready();
        View forget = enrolled ? ui.smallChip("지우기", this::forget) : ui.chevron();
        LinearLayout row = ui.listRow(R.drawable.ic_mic, Ui.TEAL, "내 목소리 등록", line(), forget, this::enroll);
        ui.addRow(group, row, true);
        state = ((Ui.ListRow) row).parts.subtitle();
        if (state != null) { state.setSingleLine(false); state.setMaxLines(2); }
        show();
        if (known == null) WORK.execute(() -> { OwnerVoiceModel.profile(activity); main.post(this::changed); });
    }
    /** The footer under the group: what it does, where it is kept, and the model's credit. */
    static String note() {
        return "‘내 목소리만 듣기’는 등록한 내 목소리일 때만 음성조작이 말을 받아요(옆 사람·라디오·노래 가사는 무시). 짧은 대답(‘응’)과 휴대폰 인식기로 받아쓴 말은 가리지 않아요. "
            + "목소리 정보와 모델은 이 휴대폰에만 두고 백업하지 않아요. " + OwnerVoice.CREDIT;
    }

    /** The enroll row's second line, as things are now. */
    private void show() { if (state != null) state.setText(line()); }
    private static String line() {
        OwnerVoice.Profile known = OwnerVoiceModel.known();
        if (OwnerVoiceModel.busy) return "목소리 모델 받는 중 · " + OwnerVoiceModel.mb(OwnerVoiceModel.done) + " / " + OwnerVoiceModel.mb(OwnerVoice.MODEL_BYTES);
        if (known == null) return "확인 중…";
        if (known.ready()) return "등록했어요 · 누르면 다시 등록해요";
        return "문장 세 개를 읽어 등록해요 · 등록 전에는 모든 목소리를 들어요";
    }
    private static void progress() { OwnerVoiceUi l = latest; if (l != null) l.show(); }
    private void changed() { if (!activity.isDestroyed()) { show(); redraw.run(); } }

    private void choose(OwnerVoice.Level level) {
        OwnerVoiceModel.level(store, level);
        tellMode();
        if (level == OwnerVoice.Level.OFF) { redraw.run(); return; }
        WORK.execute(() -> {
            boolean ready = OwnerVoiceModel.profile(activity).ready();
            main.post(() -> { if (!activity.isDestroyed()) { redraw.run(); if (!ready) enroll(); } });
        });
    }
    /** The model first when it is not here (its size said), then the sheet. */
    private void enroll() {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
            Toast.makeText(activity, "목소리를 등록하려면 마이크 권한이 필요해요", Toast.LENGTH_SHORT).show();
            return;
        }
        if (OwnerVoiceModel.busy) { Toast.makeText(activity, "목소리 모델을 받는 중이에요", Toast.LENGTH_SHORT).show(); return; }
        WORK.execute(() -> {
            // Whether the model is here is a look at the disk: not the main thread.
            if (OwnerVoiceModel.modelReady(activity)) { main.post(() -> { if (!activity.isDestroyed()) sheet(); }); return; }
            main.post(() -> Toast.makeText(activity, "목소리 모델(" + OwnerVoiceModel.mb(OwnerVoice.MODEL_BYTES) + ")을 한 번 받아요", Toast.LENGTH_SHORT).show());
            String failed = null;
            try { OwnerVoiceModel.download(activity, () -> main.post(OwnerVoiceUi::progress)); }
            catch (Exception e) { failed = e.getMessage() == null || e.getMessage().isBlank() ? "연결을 확인해 주세요" : e.getMessage(); }
            String why = failed;
            main.post(() -> {
                if (activity.isDestroyed()) return;
                progress();
                if (why != null) { store.phoneLog("  · 음성조작 · 목소리 모델을 받지 못함 · " + why); Toast.makeText(activity, "목소리 모델을 받지 못했어요 · " + why, Toast.LENGTH_LONG).show(); return; }
                store.phoneLog("  · 음성조작 · 목소리 모델을 받음 (" + OwnerVoiceModel.mb(OwnerVoice.MODEL_BYTES) + ", 지문 확인)");
                tellMode();
                sheet();
            });
        });
    }

    private VoiceCapture listening;
    /** Hears one sentence (the microphone); a test puts its own. */
    interface Capture { VoiceCapture start(long waitMs, VoiceCapture.Heard heard); }
    static Capture capture = VoiceCapture::start;
    /**
     * The three sentences, read one by one. The mode is turned off first (one microphone: the sheet hears the voice to keep).
     * The model is opened once for the sheet and let go when it closes.
     */
    private void sheet() {
        if (store.voiceControlActive) VoiceControlService.stop(activity, "목소리를 등록하는 동안 음성조작을 껐어요", "목소리 등록");
        Ui.Sheet sheet = ui.selectionSheet("내 목소리 등록", "아래 문장을 하나씩, 평소 명령하듯 소리 내어 읽어 주세요");
        LinearLayout group = ui.group(); TextView[] states = new TextView[OwnerVoice.LINES.length];
        for (int i = 0; i < OwnerVoice.LINES.length; i++) {
            LinearLayout row = ui.listRow(R.drawable.ic_mic, Ui.TEAL, OwnerVoice.LINES[i], "읽기 전", null, null);
            ui.addRow(group, row, true);
            states[i] = ((Ui.ListRow) row).parts.subtitle();
        }
        sheet.body.addView(group);
        TextView about = ui.text("차 안에서 쓴다면 차 안에서 등록하면 더 잘 알아봐요. 목소리 정보는 이 휴대폰에만 있어요.", 13, 450, Ui.MUTED);
        about.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), 0); sheet.body.addView(about);
        List<float[]> voices = new ArrayList<>(); int[] at = {0};
        OwnerVoice.Embedder[] model = {null}; boolean[] closed = {false};
        sheet.primary.setText("1번 읽기");
        sheet.primary.setOnClickListener(v -> {
            if (listening != null) return;
            if (at[0] >= OwnerVoice.LINES.length) { sheet.dismiss(); return; }
            if (at[0] == 0) { voices.clear(); for (TextView t : states) if (t != null) t.setText("읽기 전"); }
            int i = at[0]; say(states[i], "듣고 있어요… 지금 읽어 주세요");
            sheet.primary.setEnabled(false);
            listening = capture.start(8000, new VoiceCapture.Heard() {
                @Override public void began() { say(states[i], "듣는 중…"); }
                @Override public void speech(short[] pcm) {
                    listening = null; say(states[i], "목소리를 읽는 중…");
                    WORK.execute(() -> {
                        float[] voice = null; String why = null;
                        try {
                            if (OwnerVoice.voicedMs(pcm) < OwnerVoice.ENROLL_VOICED_MS) why = "너무 짧았어요. 문장을 끝까지 읽어 주세요";
                            else {
                                if (model[0] == null && !closed[0]) model[0] = OwnerVoiceModel.opener.open(activity);
                                voice = model[0] == null ? null : OwnerVoiceModel.voice(model[0], pcm);
                                if (voice == null) why = "목소리를 읽지 못했어요. 다시 읽어 주세요";
                            }
                        } catch (Throwable failed) {
                            store.phoneLog("  · 음성조작 · 목소리 등록 실패 · " + failed);
                            why = "이 폰에서 목소리 모델을 열지 못했어요";
                        }
                        float[] got = voice; String said = why;
                        main.post(() -> heard(sheet, states, voices, at, i, got, said));
                    });
                }
                @Override public void silent() { listening = null; sheet.primary.setEnabled(true); say(states[i], "소리가 들리지 않았어요"); sheet.primary.setText((i + 1) + "번 다시 읽기"); }
                @Override public void failed(String why) { listening = null; sheet.primary.setEnabled(true); say(states[i], VoiceCapture.SILENCED.equals(why) ? "다른 앱이 마이크를 쓰고 있어요" : why); sheet.primary.setText((i + 1) + "번 다시 읽기"); }
            });
        });
        sheet.setOnDismissListener(d -> {
            if (listening != null) { listening.stop(); listening = null; }
            WORK.execute(() -> { closed[0] = true; if (model[0] instanceof AutoCloseable c) try { c.close(); } catch (Exception ignored) {} model[0] = null; });
            changed();
        });
        sheet.show();
    }
    private void heard(Ui.Sheet sheet, TextView[] states, List<float[]> voices, int[] at, int i, float[] voice, String why) {
        if (activity.isDestroyed() || !sheet.isShowing()) return;
        sheet.primary.setEnabled(true);
        if (voice == null) { say(states[i], why); sheet.primary.setText((i + 1) + "번 다시 읽기"); return; }
        voices.add(voice); say(states[i], "기억했어요"); at[0]++;
        if (at[0] < OwnerVoice.LINES.length) { sheet.primary.setText((at[0] + 1) + "번 읽기"); return; }
        double agree = OwnerVoice.agreement(voices);
        store.phoneLog(String.format(java.util.Locale.ROOT, "  · 음성조작 · 목소리 등록 · 세 문장이 서로 %.2f", agree));
        if (agree < OwnerVoice.AGREE) {
            at[0] = 0; voices.clear(); sheet.primary.setText("처음부터 다시");
            Toast.makeText(activity, "세 문장의 목소리가 서로 많이 달라요. 한 사람이 조용한 곳에서 다시 읽어 주세요", Toast.LENGTH_LONG).show();
            return;
        }
        OwnerVoice.Profile profile = new OwnerVoice.Profile(voices);
        sheet.primary.setEnabled(false);
        WORK.execute(() -> {
            String failed = null;
            try { OwnerVoiceModel.save(activity, profile); } catch (Exception e) { failed = e.getMessage(); }
            String unsaved = failed;
            main.post(() -> {
                if (activity.isDestroyed()) return;
                sheet.primary.setEnabled(true);
                if (unsaved != null) { Toast.makeText(activity, "목소리를 저장하지 못했어요 · " + unsaved, Toast.LENGTH_LONG).show(); return; }
                if (OwnerVoiceModel.level(store) == OwnerVoice.Level.OFF) OwnerVoiceModel.level(store, OwnerVoice.Level.NORMAL);
                tellMode();
                sheet.primary.setText("완료"); sheet.subheading.setText("등록했어요");
                Toast.makeText(activity, "이제 음성조작이 내 목소리만 들어요", Toast.LENGTH_SHORT).show();
            });
        });
    }
    private void forget() {
        Ui.dialog(activity).setTitle("내 목소리를 지울까요?").setMessage("지우면 음성조작이 모든 목소리를 들어요. 모델은 남겨 둬요(다시 등록할 때 받지 않아요).")
            .setNegativeButton("취소", null).setPositiveButton("지우기", (d, w) -> WORK.execute(() -> {
                OwnerVoiceModel.forget(activity);
                main.post(() -> { if (activity.isDestroyed()) return; OwnerVoiceModel.level(store, OwnerVoice.Level.OFF); tellMode(); Toast.makeText(activity, "내 목소리를 지웠어요", Toast.LENGTH_SHORT).show(); changed(); });
            })).show();
    }
    private static void say(TextView view, String words) { if (view != null) view.setText(words); }
    /** A running mode reads the level, the model and the voice again. */
    private void tellMode() {
        if (!store.voiceControlActive) return;
        try { activity.startService(new Intent(activity, VoiceControlService.class).setAction(VoiceControlService.OWNER)); } catch (RuntimeException notRunning) {}
    }
}
