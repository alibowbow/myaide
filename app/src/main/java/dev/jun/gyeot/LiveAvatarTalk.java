package dev.jun.gyeot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import dev.jun.gyeot.core.LiveAvatarChat;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.WakeWord;
import dev.jun.gyeot.core.WorkBook;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The avatar's own talk on its stage (core/LiveAvatarChat): 준 speaks (the microphone, written out by the recognizer 음성조작 is set
 * to, its backups after it) or types, the model 음성조작 answers with (VoiceControlService.ai: its engine, model and effort) answers
 * as the avatar, and LiveAvatarActivity says it in 음성조작's voice with the mouth moving, then listens again while the talk is on.
 * Not 음성조작 itself: no phone control here, nothing sent or bought.
 */
final class LiveAvatarTalk {
    interface Listener {
        /** listening (the microphone is open), hearing (words being written out), thinking, idle. Main thread. */
        void stage(String stage);
        /** What 준 said, written out. */
        void heard(String words);
        /** The avatar's answer: its words, face and gesture (either may be ""). */
        void answer(LiveAvatarChat.Answer answer);
        /** Why it could not (said in the bubble). */
        void failed(String why);
    }

    private final Context context;
    private final AppStore store;
    private final Listener listener;
    private final String name;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-avatar-talk"); t.setDaemon(true); return t; });
    private final AtomicReference<Runnable> cancel = new AtomicReference<>();
    private List<LiveAvatarChat.Turn> turns = new ArrayList<>();
    private VoiceCapture capture;
    private SpeechInput.Ear ear;
    private volatile int epoch;
    private volatile boolean closed;

    LiveAvatarTalk(Context context, AppStore store, String name, Listener listener) {
        this.context = context.getApplicationContext(); this.store = store; this.name = name; this.listener = listener;
    }

    // ── hearing ──────────────────────────────────────────────────────────────────────
    /** Opens the microphone for one thing said (needs the permission). */
    void listen() {
        stopHearing();
        int mine = ++epoch;
        List<String> order = VoiceControl.order(store.settings.getString(VoiceControlService.STT, ""), store.settings.getString(VoiceControlService.STT_FIRST, ""));
        boolean cloud = false;
        for (String id : order) if (!VoiceControl.STT_PHONE.equals(id) && usable(id)) cloud = true;
        listener.stage("listening");
        if (!cloud) { phoneEar(mine); return; }
        capture = VoiceCapture.start(9000, new VoiceCapture.Heard() {
            @Override public void began() { if (mine == epoch) listener.stage("hearing"); }
            @Override public void speech(short[] pcm) {
                if (mine != epoch || closed) return;
                listener.stage("hearing");
                work.execute(() -> written(pcm, order, mine));
            }
            @Override public void silent() { if (mine == epoch) { listener.stage("idle"); listener.failed("잘 못 들었어. 다시 말해 줄래?"); } }
            @Override public void failed(String why) { if (mine == epoch) { listener.stage("idle"); listener.failed(VoiceCapture.SILENCED.equals(why) ? "다른 앱이 마이크를 쓰고 있어." : why); } }
        });
    }
    private boolean usable(String id) {
        return switch (id) {
            case VoiceControl.STT_GEMINI -> store.secrets.hasWorkKey() || store.groq.connected();
            case VoiceControl.STT_WHISPER -> store.groq.connected();
            case VoiceControl.STT_SCRIBE -> store.elevenlabs.connected();
            case VoiceControl.STT_GPT -> OpenAiVoices.usable(store);
            case VoiceControl.STT_PHONE -> SpeechInput.available(context);
            default -> false;
        };
    }
    /** The sound written out by the first recognizer in 음성조작's order that can, the next when one fails. */
    private void written(short[] pcm, List<String> order, int mine) {
        byte[] raw = new byte[pcm.length * 2];
        for (int i = 0; i < pcm.length; i++) { raw[i * 2] = (byte) pcm[i]; raw[i * 2 + 1] = (byte) (pcm[i] >> 8); }
        byte[] wav = VoiceControlService.wav(raw);
        String why = "";
        for (String id : order) {
            if (mine != epoch || closed) return;
            if (VoiceControl.STT_PHONE.equals(id) || !usable(id)) continue;
            try {
                String text = switch (id) {
                    case VoiceControl.STT_GEMINI -> {
                        File f = File.createTempFile("avatar-talk", ".wav", context.getCacheDir());
                        try { Files.write(f.toPath(), wav); yield GeminiAudioClient.transcribe(store.secrets.workKey(), f, "audio/wav", () -> {}, cancel); }
                        finally { f.delete(); }
                    }
                    case VoiceControl.STT_WHISPER -> GroqWork.words(wav, VoiceControl.whisperPrompt(List.of()), cancel);
                    case VoiceControl.STT_SCRIBE -> store.elevenlabs.transcribe(wav, cancel);
                    case VoiceControl.STT_GPT -> OpenAiVoices.transcribe(store, wav, List.of(), cancel);
                    default -> null;
                };
                if (text == null) continue;
                String words = text.replace('\n', ' ').strip();
                if (words.isEmpty()) { post(mine, () -> { listener.stage("idle"); listener.failed("잘 못 들었어. 다시 말해 줄래?"); }); return; }
                post(mine, () -> say(words));
                return;
            } catch (Exception e) { why = LiveAvatarMaker.message(e); }
        }
        String reason = why;
        post(mine, () -> { listener.stage("idle"); listener.failed("받아쓰지 못했어" + (reason.isEmpty() ? "." : " · " + reason)); });
    }
    /** The phone's own recognizer, when no other can write the words out. */
    private void phoneEar(int mine) {
        if (!SpeechInput.available(context)) { listener.stage("idle"); listener.failed("받아쓸 수 있는 음성 인식이 없어. 글로 적어 줘."); return; }
        SpeechInput.Ear e = SpeechInput.DEVICE.open(context); ear = e;
        e.start(new SpeechInput.Listener() {
            @Override public void ready() {}
            @Override public void partial(String words) { if (mine == epoch && !words.isBlank()) listener.stage("hearing"); }
            @Override public void ended() {}
            @Override public void heard(String words) { if (mine != epoch) return; if (words == null || words.isBlank()) { listener.stage("idle"); listener.failed("잘 못 들었어. 다시 말해 줄래?"); } else say(words.strip()); }
            @Override public void failed(String reason) { if (mine == epoch) { listener.stage("idle"); listener.failed("잘 못 들었어. 다시 말해 줄래?"); } }
        });
    }
    private void stopHearing() {
        VoiceCapture c = capture; capture = null; if (c != null) c.stop();
        SpeechInput.Ear e = ear; ear = null; if (e != null) e.close();
    }

    // ── answering ────────────────────────────────────────────────────────────────────
    /** 준's words (said or typed): the avatar's answer comes to listener.answer. */
    void say(String words) {
        if (closed || words == null || words.isBlank()) return;
        stopHearing();
        int mine = ++epoch;
        String w = words.strip();
        listener.heard(w);
        listener.stage("thinking");
        List<LiveAvatarChat.Turn> before = turns;
        work.execute(() -> {
            try {
                String raw = ask(LiveAvatarChat.instructions(name), LiveAvatarChat.input(before, w), mine);
                LiveAvatarChat.Answer a = LiveAvatarChat.read(raw);
                if (a.say().isEmpty()) throw new IllegalStateException("답이 비어 있어요");
                post(mine, () -> {
                    turns = LiveAvatarChat.add(LiveAvatarChat.add(turns, new LiveAvatarChat.Turn(true, w)), new LiveAvatarChat.Turn(false, a.say()));
                    listener.stage("idle"); listener.answer(a);
                });
            } catch (java.util.concurrent.CancellationException stopped) { /* stopped */ }
            catch (Exception e) { String why = LiveAvatarMaker.message(e); post(mine, () -> { listener.stage("idle"); listener.failed(why); }); }
        });
    }
    /** One request to 음성조작's model with the avatar's instructions. */
    private String ask(String instructions, String input, int mine) throws Exception {
        String[] ai = VoiceControlService.ai(store, ScopedModels.voiceControl(store));
        String engine = ai[0], model = ai[1];
        if (engine.isEmpty()) throw new IllegalStateException(VoiceControl.NO_AI);
        String effort = ScopedModels.voiceControl(store).effort(engine, model);
        if (WorkBook.GROQ.equals(engine)) {
            String answer = store.groqModels.askBrief(model, effort, instructions, input, cancel);
            UsageLedger.count(store, UsageLedger.VOICE, engine, model, GroqWork.USED.get() == null ? dev.jun.gyeot.core.Usage.UNKNOWN : GroqWork.USED.get());
            return answer;
        }
        String answer = FileAiOperationsUi.complete(store, FileAiOperationsUi.Connection.capture(store, engine), model, effort, instructions, input, () -> {
            if (mine != epoch || closed) throw new java.util.concurrent.CancellationException();
        }, cancel);
        UsageLedger.count(store, UsageLedger.VOICE, engine, model, dev.jun.gyeot.core.Usage.UNKNOWN);
        return answer;
    }

    private void post(int mine, Runnable r) { main.post(() -> { if (mine == epoch && !closed) r.run(); }); }
    /** Stops hearing and the answer on its way. */
    void stop() {
        epoch++;
        stopHearing();
        Runnable c = cancel.getAndSet(null); if (c != null) try { c.run(); } catch (RuntimeException ignored) {}
        listener.stage("idle");
    }
    void close() { closed = true; stop(); work.shutdownNow(); }
}
