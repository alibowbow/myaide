package dev.jun.gyeot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.DeviceActions;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.LiveDelegations;
import dev.jun.gyeot.core.LiveHeard;
import dev.jun.gyeot.core.LiveVoiceSession;
import dev.jun.gyeot.core.RealtimeVoice;
import dev.jun.gyeot.core.VoiceAddress;
import dev.jun.gyeot.core.VoiceLatency;
import dev.jun.gyeot.core.VoiceStartupAudio;
import java.util.ArrayDeque;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 음성 비서 on one of GPT's newest voices (GPT-Live, as the Codex apps speak it). The voice is a WebRTC call (LiveCall,
 * bridged): the assistant's own microphone goes up and the answer's sound comes back to its own speaker, so its barge-in
 * and sound routes stay as they are. GPT-Live calls no functions; it hands what needs doing to the app (delegation). The
 * hands are a text-only GPT Realtime connection (RealtimeSession in hands mode) with the assistant's instructions and
 * functions: a handed-off request goes to them, they call the functions as the voice assistant always does (the listener
 * runs them and answers through tool()), and their answer goes back into the delegation for the voice to say. What the
 * app itself asks to be said or answered goes to the hands too, and their answer is said. When GPT-Live does not open,
 * the call ends with the reason; no other voice takes its place.
 *
 * <p>GPT-Live writes down everything the microphone hears, a car's song and navigation voice too, so what it writes down
 * becomes the app's input only once it acts on it (core/LiveHeard): a hand-off, or an answer. While a song or a video
 * plays, a hand-off that nothing marks as said to the assistant goes to the hands to be checked (core/VoiceAddress); they
 * do it as usual, or pass it over, and then its words never become an input and the voice's answer to that is not played.
 * A plain media key ("다음 곡") or a song to play ("한로로 입춘 틀어줘") that needs no checking is done by the app at once
 * (direct), with no turn of the hands. The voice's events are taken on the main thread, in order.
 *
 * <p>The hands' answer reaches the app before GPT-Live says anything (listener.handsAnswer): a phone report is checked on
 * the screen, then said, in one sentence while the user drives; a progress line has the hands go on unheard. GPT-Live's
 * own sound is never held: it comes in real time, so holding it for a check held the whole report (the drive: 4 to 10 s of
 * silence, then a second and a third long report of the same job). A new request for the hands closes the hand-offs still
 * open with a word, so each answer stays with its request.
 */
final class GptLiveSession implements LiveVoiceSession {
    private static final long CONNECT_MS = 20_000, QUIET_MS = 1_500;
    private final Context context; private final AppStore store; private final String voice;
    private final GeminiProtocol.Options options; private final GeminiSession.Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile LiveCall call; private volatile RealtimeSession hands;
    private volatile boolean ready, stopped, handsReady, handsDead, refreshed;
    private volatile VoiceLatency.Call latency;
    private volatile VoiceStartupAudio startupAudio = new VoiceStartupAudio(); private volatile boolean sharedStartup;
    /** Requests the voice handed off, oldest first: each is answered by the hands' next answer (main thread). */
    private final LiveDelegations delegations = new LiveDelegations();
    /** Hand-offs whose hands' answer the app holds now (being checked): the hands owe them nothing until the app asks again. */
    private final java.util.Set<LiveDelegations.Open> held = new java.util.HashSet<>();
    /** The user's turns and the voice's, for when heard words become an input (main thread; hushed() from any). */
    private final LiveHeard turns = new LiveHeard();
    /** The user said the assistant took the song for them: hand-offs are checked more strictly until the song stops. */
    private boolean strict;
    /** What waits for the hands to be ready. */
    private final ArrayDeque<Runnable> handsWaiting = new ArrayDeque<>();
    private final StringBuilder handsWords = new StringBuilder();
    /** After the user spoke over the answer: its late sound is not played until their words come, or a moment passes. */
    private volatile long quietUntil;
    private int handsTries;
    /** The last step GPT-Live's call reached, for why it did not open. */
    private volatile String lastStage = "";

    GptLiveSession(Context context, AppStore store, String voice, GeminiProtocol.Options options, GeminiSession.Listener listener) {
        this.context = context.getApplicationContext(); this.store = store; this.voice = voice; this.options = options; this.listener = listener;
        turns.called(options.assistantName);
    }
    /** Whether the voice assistant speaks with GPT-Live now: a GPT-Live voice chosen, the Codex sign-in, and GPT-Live not refused. */
    static boolean wanted(AppStore store) {
        return store.assistantRealtime() == RealtimeVoice.Kind.GPT && RealtimeVoice.live(store.pickedVoice(RealtimeVoice.Kind.GPT))
            && store.gptLiveOpens();
    }

    // ── connection ───────────────────────────────────────────────────────────
    @Override public void connect(String resume) {
        main.postDelayed(() -> { if (!ready && !stopped) { LiveCall c = call; String missing = c == null ? "" : c.missing(); fallBack("20초 안에 연결되지 않았어요" + (missing.isEmpty() ? "" : " · 아직 안 된 것: " + missing) + (lastStage.isEmpty() ? "" : " · 마지막 단계: " + lastStage)); } }, CONNECT_MS);
        startHands();
        Thread open = new Thread(this::openCall, "gyeot-gpt-live");
        open.setDaemon(true); open.start();
    }
    private void openCall() {
        if (stopped) return;
        String token, account;
        try { token = store.codexImages.voiceToken(null); account = store.codexImages.voiceAccount(); }
        catch (Exception error) { main.post(() -> fallBack(error.getMessage())); return; }
        startCall(token, account);
    }
    private void startCall(String token, String account) {
        String instructions = GeminiProtocol.instructions(GeminiProtocol.ASSISTANT, options) + RealtimeVoice.LIVE_HANDS;
        LiveCall[] made = new LiveCall[1];
        LiveCall c = made[0] = new LiveCall(context, new LiveCall.Listener() {
            @Override public void opened() { main.post(() -> { if (call == made[0]) becomeReady(); }); }
            @Override public void message(String json) { if (call == made[0]) main.post(() -> { if (call == made[0] && !stopped) event(json); }); }
            @Override public void failed(String why, int status) { main.post(() -> callFailed(made[0], token, account, why, status)); }
            @Override public void stage(String text) { if (call == made[0]) { lastStage = text; store.phoneLog("  · GPT 최신 음성 · " + text); } }
            @Override public void audio(byte[] pcm) {
                if (call != made[0] || stopped || System.nanoTime() / 1_000_000 < quietUntil || turns.hushed()) return;
                VoiceLatency.Call measured = latency; if (measured != null) measured.output();
                listener.audio(pcm);
            }
        }, true);
        if (stopped) { c.close(); return; }
        call = c; listener.opened();
        c.start(token, account, RealtimeVoice.liveSession(instructions, voice));
    }
    private void becomeReady() {
        if (stopped || ready) return;
        ready = true;
        VoiceLatency.Call measured = latency; if (measured != null) measured.setupComplete();
        LiveCall c = call;
        for (byte[] pcm : startupAudio.drain(System.nanoTime() / 1_000_000)) if (c != null) c.push(RealtimeVoice.upsample(pcm));
        boolean dropped = startupAudio.takeDropped();
        store.phoneLog("  · GPT 최신 음성(GPT-Live) 연결 · " + RealtimeVoice.voiceName(voice));
        listener.ready();
        if (dropped) listener.startupAudioDropped();
    }
    private void callFailed(LiveCall which, String token, String account, String why, int status) {
        if (stopped || which != call) return;
        // A sign-in's token turned down before the call began: refreshed once, then asked again.
        if (!ready && (status == 401 || status == 403) && !refreshed) {
            refreshed = true; which.close(); call = null;
            Thread again = new Thread(() -> {
                try { startCall(store.codexImages.voiceToken(token), store.codexImages.voiceAccount()); }
                catch (Exception error) { main.post(() -> fallBack(error.getMessage())); }
            }, "gyeot-gpt-live"); again.setDaemon(true); again.start();
            return;
        }
        if (!ready) { fallBack(why); return; }
        stopped = true; closeParts();
        listener.failed("GPT 최신 음성 연결이 끊겼어요" + (why == null || why.isBlank() ? "" : " (" + why + ")"), true);
    }
    /**
     * GPT-Live did not open: the call ends with why, and no other voice takes its place (the user asked for the chosen
     * voice or none). Not retried: the reason is the answer.
     */
    private void fallBack(String why) {
        if (stopped || ready) return;
        stopped = true; closeParts();
        String reason = "GPT 최신 음성(" + RealtimeVoice.voiceName(voice) + ")에 연결하지 못했어요" + (why == null || why.isBlank() ? "." : " · " + why);
        store.phoneLog("  ✗ " + reason);
        listener.failed(reason, false);
    }
    private void closeParts() {
        main.removeCallbacksAndMessages(null);
        LiveCall c = call; call = null; if (c != null) c.close();
        RealtimeSession h = hands; hands = null; if (h != null) h.close();
    }
    @Override public void close() {
        stopped = true; ready = false; closeParts();
        if (!sharedStartup) startupAudio.clear();
    }
    @Override public void afterClosed(Runnable continuation) { continuation.run(); }

    // ── the hands ────────────────────────────────────────────────────────────
    private void startHands() {
        if (stopped) return;
        RealtimeSession[] made = new RealtimeSession[1];
        made[0] = new RealtimeSession(store, RealtimeVoice.Kind.GPT, "marin", options, new GeminiSession.Listener() {
            @Override public void ready() { main.post(() -> {
                if (hands != made[0] || stopped) return;
                handsReady = true; handsDead = false;
                while (!handsWaiting.isEmpty()) handsWaiting.removeFirst().run();
            }); }
            @Override public void tools(JSONArray calls) { main.post(() -> { if (hands == made[0] && !stopped) handsCalled(calls); }); }
            @Override public void replied(String id, String name, JSONObject result, long millis, String scheduling) { listener.replied(id, name, result, millis, scheduling); }
            @Override public void outputText(String text) { if (hands == made[0] && text != null) synchronized (handsWords) { handsWords.append(text); } }
            @Override public void turnComplete() { main.post(() -> { if (hands == made[0]) handsAnswered(); }); }
            @Override public void failed(String reason, boolean retryable) { main.post(() -> handsFailed(made[0], reason, retryable)); }
        }, true);
        hands = made[0];
        made[0].connect("");
    }
    private void handsFailed(RealtimeSession which, String reason, boolean retryable) {
        if (stopped || which != hands) return;
        handsReady = false; hands = null;
        store.phoneLog("  · GPT 최신 음성의 앱 기능 연결 끊김 · " + (reason == null ? "" : reason));
        if (retryable && handsTries++ < 3) { main.postDelayed(this::startHands, 1500); return; }
        handsDead = true; held.clear();
        // What waits for the hands is answered now, so the voice is not left waiting.
        for (LiveDelegations.Open d : delegations.clear()) for (JSONObject piece : RealtimeVoice.liveResult(d.id, "지금은 앱 기능을 쓸 수 없어요" + (reason == null || reason.isBlank() ? "." : ": " + reason))) send(piece);
        handsWaiting.clear();
    }
    /** Runs a step on the hands once they are ready (main thread). */
    private void withHands(Runnable step) {
        if (stopped) return;
        if (handsReady && hands != null) step.run(); else if (!handsDead) handsWaiting.addLast(step);
    }
    /** The hands answered: their words go to the app first, then into their hand-off, or are said as the app's own words. Main thread. */
    private void handsAnswered() {
        String text; synchronized (handsWords) { text = handsWords.toString().strip(); handsWords.setLength(0); }
        handsAnswered(text);
    }
    /**
     * The hands' answer, for the hand-off whose message they got last (LiveDelegations.answering; passing words over, the
     * newest one being checked). Nothing goes to GPT-Live until the app says what to say (listener.handsAnswer): a phone
     * report is checked on the screen first, while GPT-Live's own sound plays as it comes; before, the voice said the answer
     * at once and the app held all of that sound for the check, 4 to 10 s of silence on the drive. A progress line says
     * nothing and has the hands go on, so the hand-off stays open for their next answer: one request, one spoken result.
     * For a hand-off being checked, silence is a pass (the rule tells them to stay silent for a song's line), and a short
     * question ("저한테 하신 말씀이에요?") is said without its words going in: they were not a request yet, and taking them in
     * dropped a held report and reset the phone job and its never-send-twice guard. The user's next turn answers it.
     */
    void handsAnswered(String text) {
        LiveDelegations.Open d = delegations.answering(text);
        if (VoiceAddress.passedOver(text) || d != null && d.checking() && text.isBlank()) {
            if (d != null && delegations.release(d)) { held.remove(d); passOver(d); goOn(); }
            return;
        }
        if (d != null) { if (!d.checking() || !VoiceAddress.asks(text)) settle(d); held.add(d); }
        listener.handsAnswer(text, said(d));
    }
    /** Where the app's word on an answer of the hands goes: into its hand-off once (or as the app's own words), a short word meanwhile. */
    private GeminiSession.Said said(LiveDelegations.Open d) {
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        return new GeminiSession.Said() {
            @Override public void result(String text) {
                if (!done.compareAndSet(false, true)) return;
                if (Looper.myLooper() == Looper.getMainLooper()) release(d, text); else main.post(() -> release(d, text));
            }
            @Override public void meanwhile(String text) {
                main.post(() -> {
                    if (done.get() || stopped || text == null || text.isBlank() || d != null && !delegations.isOpen(d)) return;
                    turns.appSpeaks();
                    for (JSONObject piece : RealtimeVoice.liveSays(text)) send(piece);
                });
            }
        };
    }
    /** What the app says of an answer goes into its hand-off; one closed meanwhile has it said as the app's own words. Main thread. */
    private void release(LiveDelegations.Open d, String said) {
        if (stopped) return;
        String text = said == null ? "" : said.strip();
        if (d != null) held.remove(d);
        if (d != null && delegations.release(d)) {
            turns.appSpeaks();
            for (JSONObject piece : RealtimeVoice.liveResult(d.id, text.isEmpty() ? "(끝났어요)" : text)) send(piece);
            return;
        }
        if (!text.isEmpty()) { turns.appSpeaks(); for (JSONObject piece : RealtimeVoice.liveSays(text)) send(piece); }
    }
    /**
     * After a hand-off was passed over as background sound: a job handed off before it, which the hands owe an answer and
     * have no call out for, is picked up again. The lyric's message cut the hands' work on it short (their answer was only
     * the mark), and nothing else would bring that job's answer.
     */
    private void goOn() {
        LiveDelegations.Open job = delegations.head();
        if (job == null || job.checking() || held.contains(job) || unanswered() > 0) return;
        String resume = "[맡긴 일 · 이어서] " + job.request + "\n(방금 것은 주변 소리였어요. 이 일을 이어서 끝내고 결과만 짧게 답하세요. 이미 한 동작은 반복하지 마세요.)";
        delegations.sent(job);
        withHands(() -> { RealtimeSession h = hands; if (h != null) h.text(resume); });
    }
    /**
     * The hands found a hand-off to be background sound: nothing was done, its words never become an input, the voice is
     * told to say nothing and its answer to that is not played. The phone log says what was passed over, while what played.
     */
    private void passOver(LiveDelegations.Open d) {
        String words = d.heard().isEmpty() ? d.request : d.heard();
        store.phoneLog("  · 주변 소리로 보고 넘김" + (d.app.isEmpty() ? "" : " · " + d.app + " 재생 중") + " · ‘" + clip(words, 30) + "’");
        if (d.checking()) store.status(VoiceAddress.passedStatus(options.assistantName));
        listener.heardPartial("");
        turns.passed();
        for (JSONObject piece : RealtimeVoice.liveResult(d.id, VoiceAddress.PASSED)) send(piece);
    }
    /**
     * The hands called functions: each for the hand-off whose message they got last (LiveDelegations.called: while that one
     * is still being checked, a job open before it keeps the steps that read as its own), whose words go in first when it was
     * being checked. Calls after the app's own words (a nudge) are the job's, never a lyric's being checked. Main thread.
     */
    void handsCalled(JSONArray calls) {
        java.util.Set<LiveDelegations.Open> acted = new java.util.LinkedHashSet<>();
        for (int i = 0; i < calls.length(); i++) {
            JSONObject c = calls.optJSONObject(i);
            if (c == null) continue;
            LiveDelegations.Open d = delegations.called(c.optString("id"), words(c.optJSONObject("args")));
            if (d != null) acted.add(d);
        }
        for (LiveDelegations.Open d : acted) settle(d);
        listener.tools(calls);
    }
    /** The words in a call's arguments, to tell which hand-off it is for. */
    private static String words(JSONObject args) {
        StringBuilder out = new StringBuilder();
        if (args != null) for (java.util.Iterator<String> keys = args.keys(); keys.hasNext(); ) { Object v = args.opt(keys.next()); if (v instanceof String text) out.append(text).append(' '); }
        return out.toString();
    }
    /**
     * A hand-off being checked that its hands acted on or answered: its words are the user's after all, and go in now; and
     * as a new request does, it takes the place of the hand-offs still open before it (each closed with a word, and the
     * phone job behind them ends), so their answers do not take its place.
     */
    private void settle(LiveDelegations.Open d) {
        String words = delegations.settle(d);
        if (words == null) return;
        if (!words.isEmpty()) listener.heardBefore(words);
        java.util.List<LiveDelegations.Open> closed = delegations.older(d);
        for (LiveDelegations.Open old : closed) {
            held.remove(old);
            store.phoneLog("  · 앞의 맡긴 일은 새 요청과 함께 답해요 · ‘" + clip(old.request, 30) + "’");
            for (JSONObject piece : RealtimeVoice.liveResult(old.id, old.checking() ? RealtimeVoice.LIVE_DROPPED : RealtimeVoice.LIVE_SUPERSEDED)) send(piece);
        }
        if (!closed.isEmpty()) listener.handsJob();
    }
    @Override public LiveDelegations.Open handedOff(String callId) { return delegations.of(callId); }

    // ── what comes from the voice ────────────────────────────────────────────
    /** One event of the voice, on the main thread in the order it came. */
    void event(String json) {
        RealtimeVoice.Event e = RealtimeVoice.parseLive(json);
        switch (e.type()) {
            // READY alone is not a call that is up: LiveCall's opened() is (SDP applied, connected, READY).
            case READY -> {}
            case USER_PARTIAL -> {
                quietUntil = 0;
                VoiceLatency.Call measured = latency; if (measured != null) measured.input();
                tell(turns.partial(e.text()));
            }
            case USER_TEXT -> {
                quietUntil = 0;
                LiveHeard.Told told = turns.said(e.text());
                // Only the final user transcript can end the call, including a final assembled from deltas.
                String words = told.commit() != null ? told.commit() : told.held() != null ? told.held() : told.shown();
                if (words == null || !listener.modeSwitch(words)) tell(told);
            }
            case ANSWER_PARTIAL -> {
                if (turns.hushed()) { turns.answered(e.text()); return; }
                tell(turns.answered(e.text()));
                listener.outputText(e.text());
            }
            case DONE -> {
                tell(turns.done(e.text()));
                VoiceLatency.Call measured = latency; if (measured != null) measured.turnComplete();
                listener.utteranceComplete(); listener.turnComplete();
            }
            case FUNCTION_CALL -> {
                String request = "";
                try { request = new JSONObject(e.text()).optString("request"); } catch (Exception plain) {}
                handOff(e.item(), request);
            }
            case ERROR -> {
                if (RealtimeVoice.harmless(e)) return;
                if (!ready) fallBack("서버 오류 · " + RealtimeVoice.masked(e.text()));
                else store.phoneLog("  · GPT 최신 음성 오류 · " + e.text());
            }
            default -> {}
        }
    }
    /** What LiveHeard says the app is told of the user's words. */
    private void tell(LiveHeard.Told told) {
        if (told.ignored() != null) listener.heardIgnored(told.ignored());
        if (told.held() != null) delegations.heard(told.held());
        if (told.commit() != null) take(told.commit(), told.interim());
        else if (told.shown() != null) listener.heardPartial(told.shown());
    }
    /**
     * The user's words the voice acted on: an input of the app's, and what the hands keep up with (without answering it).
     * They were said before the voice's answer to them (its preface, or the answer itself), so that answer plays on: an input
     * opened here used to flush the speaker, and an answer's first sound, queued before its words arrived, was cut.
     */
    private void take(String words, boolean interim) {
        listener.heardBefore(words, interim);
        if (!interim) withHands(() -> { RealtimeSession h = hands; if (h != null) h.note("[대화] 사용자: " + words); });
    }
    /**
     * A request the voice handed off: to the hands, whose answer goes back into it. The words it came from go in with it,
     * unless a song or a video plays and nothing marks them as said to the assistant: then the hands check them first, with
     * what plays (VoiceAddress.Lane.CHECK). Main thread.
     */
    private void handOff(String id, String request) {
        if (stopped || id == null || id.isBlank()) return;
        LiveHeard.Taken taken = turns.handedOff(request);
        String heard = taken.words();
        VoiceAddress.Scene scene = handsDead ? VoiceAddress.Scene.QUIET : listener.scene();
        if (!scene.media()) strict = false;
        else if (!strict && (VoiceAddress.complaint(heard) || VoiceAddress.complaint(request))) {
            strict = true; store.phoneLog("  · 사용자: 주변 소리를 지시로 받았다고 함 · 노래가 멈출 때까지 더 엄격하게 확인해요");
        }
        VoiceAddress.Lane lane = VoiceAddress.lane(heard, request, scene, taken.afterQuestion(), options.assistantName);
        boolean checking = lane == VoiceAddress.Lane.CHECK;
        if (checking) turns.hold(); else if (!heard.isEmpty()) take(heard, taken.interim());
        // The answer to the voice's own question ("다음 걸 읽어 드릴까요?" → "다음") is the talk's, never a media key at once.
        if (!checking && !taken.afterQuestion() && direct(id, heard, request, scene)) return;
        if (!taken.afterQuestion() && !handsDead && quickly(id, heard, request, lane, scene)) return;
        toHands(id, heard, request, lane, scene);
    }
    /** The rest of a hand-off: to the hands (main thread). */
    private void toHands(String id, String heard, String request, VoiceAddress.Lane lane, VoiceAddress.Scene scene) {
        boolean checking = lane == VoiceAddress.Lane.CHECK;
        if (stopped) return;
        if (handsDead) { turns.appSpeaks(); for (JSONObject piece : RealtimeVoice.liveResult(id, "지금은 앱 기능을 쓸 수 없어요.")) send(piece); return; }
        // A new request for the hands takes the place of what is still open, and of the phone job behind it.
        if (!checking) { closeOpen(); listener.handsJob(); }
        store.phoneLog("→ GPT 최신 음성이 맡긴 일 · " + (checking ? "소리 나는 중이라 확인 · " + (scene.app().isEmpty() ? "" : scene.app() + " · ") : "") + clip(request, 80));
        delegations.add(id, heard, request, checking, scene.app());
        String message = VoiceAddress.handOff(heard, request, lane, scene, strict);
        withHands(() -> { RealtimeSession h = hands; if (h != null) h.text(message); });
    }
    /**
     * A plain media key ("다음 곡", "재생만 시켜 줘") or a song to play ("한로로 입춘 틀어줘"), done by the app at once
     * (PlayRequest.direct): the hands' turn is skipped (the drive's "다음 곡" took 8 s with a preface, a hands' turn and the
     * result), and the hand-off is answered with the one sentence its result says. The hands are told what was done, so the
     * talk stays theirs. Never for words still to be checked (a song may be playing them). False: the hands do it.
     */
    private boolean direct(String id, String heard, String request, VoiceAddress.Scene scene) {
        JSONObject quick = dev.jun.gyeot.core.PlayRequest.direct(heard, request, scene.media());
        if (quick == null) return false;
        String function = quick.optString("name"); JSONObject args = quick.optJSONObject("args");
        boolean[] answered = {false};
        boolean taken = listener.direct(function, args, result -> main.post(() -> {
            if (answered[0]) return;
            answered[0] = true;
            if (stopped) return;
            String say = result == null ? "" : result.optString("say", result.optString("error"));
            if (say.isBlank()) say = result != null && result.optBoolean("ok") ? "했어요." : "하지 못했어요.";
            turns.appSpeaks();
            for (JSONObject piece : RealtimeVoice.liveResult(id, say)) send(piece);
            String words = heard.isEmpty() ? request : heard, done = say;
            withHands(() -> { RealtimeSession h = hands; if (h != null) h.note("[앱이 바로 함] 사용자: " + words + "\n결과: " + done); });
        }));
        if (!taken) return false;
        store.phoneLog("→ GPT 최신 음성이 맡긴 일 · 앱이 바로 함 · " + (DeviceActions.MEDIA.equals(function) ? DeviceActions.mediaLabel(args.optString("command")) : "틀기") + " · " + clip(request, 80));
        return true;
    }
    /**
     * A plain phone command ("홈 화면 가 줘", "유튜브 꺼 줘", "소리 좀 줄여") done the 음성조작 way with no turn of the hands
     * (TalkHands: the words read on the phone, then one pick of the 폰 조작 디시전 — GPT 디시전 with GPT's voice when its key is
     * there: 준, "Gpt live모델은 gpt디시전 모델과 연동되게"). Not for here: the hands get it as before. True: the app answers it.
     */
    private boolean quickly(String id, String heard, String request, VoiceAddress.Lane lane, VoiceAddress.Scene scene) {
        String words = heard.isEmpty() ? request : heard;
        boolean checking = lane == VoiceAddress.Lane.CHECK;
        // Over a song, only the words heard (the voice's own request could make an order of a line of it).
        if (checking && heard.isBlank()) return false;
        boolean[] answered = {false};
        java.util.function.Consumer<JSONObject> then = result -> main.post(() -> {
            if (answered[0]) return;
            answered[0] = true;
            if (stopped) return;
            if (result == null) { toHands(id, heard, request, lane, scene); return; }
            if (checking) store.phoneLog("→ GPT 최신 음성이 맡긴 일 · 소리 나는 중이지만 분명한 명령이라 앱이 바로 함 · " + clip(request, 80));
            String say = result.optString("done");
            if (say.isBlank()) say = result.optBoolean("ok") ? "했어요." : "하지 못했어요.";
            turns.appSpeaks();
            for (JSONObject piece : RealtimeVoice.liveResult(id, say)) send(piece);
            String done = say;
            withHands(() -> { RealtimeSession h = hands; if (h != null) h.note("[앱이 바로 함] 사용자: " + words + "\n결과: " + done); });
        });
        // Over a song or a video, only an order by 음성조작's rules for music, and no decision (words of the song stay the hands').
        boolean taken = checking ? listener.quickOverSound(words, then) : listener.quick(words, then);
        if (taken && !checking) store.phoneLog("→ GPT 최신 음성이 맡긴 일 · 앱이 먼저 봄 · " + clip(request, 80));
        return taken;
    }
    /**
     * Closes every hand-off still open as a new request goes to the hands, each with a word (LIVE_SUPERSEDED: said in a few
     * words, or nothing when the new request covers it; one still being judged as background sound says nothing). Its answer
     * comes with the new one's: the hands answer in one conversation. Logged, so no request goes unanswered without a trace.
     */
    private void closeOpen() {
        for (LiveDelegations.Open old : delegations.supersede()) {
            held.remove(old);
            store.phoneLog("  · 앞의 맡긴 일은 새 요청과 함께 답해요 · ‘" + clip(old.request, 30) + "’");
            for (JSONObject piece : RealtimeVoice.liveResult(old.id, old.checking() ? RealtimeVoice.LIVE_DROPPED : RealtimeVoice.LIVE_SUPERSEDED)) send(piece);
        }
        held.clear();
    }
    private static String clip(String text, int most) { String t = text == null ? "" : text.strip(); return t.length() > most ? t.substring(0, most) + "…" : t; }
    private void send(JSONObject message) {
        java.util.function.Consumer<JSONObject> seen = sent; if (seen != null && !stopped) seen.accept(message);
        LiveCall c = call; if (c != null && !stopped) c.send(message.toString());
    }
    /** Tests: what goes to GPT-Live, as it goes. */
    java.util.function.Consumer<JSONObject> sent;

    // ── state ────────────────────────────────────────────────────────────────
    @Override public boolean ready() { return ready; }
    @Override public String resumeHandle() { return ""; }
    @Override public void resumeHandle(String handle) {}
    @Override public boolean reasoning() { return false; }
    @Override public void latency(VoiceLatency.Call call) { latency = call; }
    @Override public boolean browserQuietOutput() { return false; }
    @Override public int unanswered() { RealtimeSession h = hands; return h == null ? 0 : h.unanswered(); }
    @Override public boolean waiting(String id) { RealtimeSession h = hands; return h != null && h.waiting(id); }
    /** The hands (GPT) take pictures: a look at the screen goes to them. */
    @Override public boolean sees() { return true; }
    /** The hands' answer is checked before the voice says it; the voice's sound is never held. */
    @Override public boolean checksHandsReport() { return true; }

    // ── the microphone ───────────────────────────────────────────────────────
    @Override public boolean audio(byte[] pcm) {
        if (stopped) return false;
        int level = VoiceStartupAudio.rms(pcm);
        if (level >= 160) { VoiceLatency.Call measured = latency; if (measured != null) measured.voiced(level); }
        LiveCall c = call;
        for (byte[] frame : startupAudio.accept(pcm, ready, System.nanoTime() / 1_000_000)) if (c != null) { c.push(RealtimeVoice.upsample(frame)); VoiceLatency.Call measured = latency; if (measured != null) measured.pcmSent(); }
        return true;
    }
    @Override public void appSound(long from, long to) { startupAudio.appSound(from, to); }
    @Override public void keepStartupAudio(VoiceStartupAudio shared) { if (shared != null) { shared.keepLead(); startupAudio = shared; sharedStartup = true; } }
    @Override public void primeFirstTurn(String text) {}
    @Override public void clearStartupAudio() { startupAudio.clear(); }
    @Override public void endAudio() {}
    /** The phone speaker's barge-in: the rest of the answer's sound is not played; GPT-Live hears the user and stops. */
    @Override public void bargeIn() {
        quietUntil = System.nanoTime() / 1_000_000 + QUIET_MS;
        // Posted: LiveHeard is the main thread's, and the sink calls this on the microphone's thread.
        main.post(turns::interrupted);
        VoiceLatency.Call measured = latency; if (measured != null) measured.interrupted();
        listener.interrupted();
    }

    // ── what goes to the model ──────────────────────────────────────────────
    /** The app's own turn that wants an answer: the hands answer it (with functions if need be) and the voice says it. */
    @Override public void text(String text) {
        main.post(() -> { held.clear(); delegations.appTurn(); withHands(() -> { RealtimeSession h = hands; if (h != null) h.text(text); }); });
    }
    @Override public void browserReport(String text) { text(text); }
    /** Context without a reply: for the hands, and for the voice on its commentary channel. */
    @Override public void note(String text) {
        main.post(() -> {
            withHands(() -> { RealtimeSession h = hands; if (h != null) h.note(text); });
            for (JSONObject piece : RealtimeVoice.liveNotes(text)) send(piece);
        });
    }
    @Override public void tool(String id, String name, JSONObject value) { tool(id, name, value, null); }
    @Override public void tool(String id, String name, JSONObject value, String scheduling) {
        RealtimeSession h = hands; if (h != null) h.tool(id, name, value, scheduling); else listener.replied(id, name, value, -1, scheduling);
    }
    @Override public void browserTool(String id, String name, JSONObject value, boolean speak) {
        tool(id, name, value, speak ? null : "SILENT");
    }
    @Override public void cameraFrame(String jpegBase64) {}
    @Override public boolean image(String jpegBase64) {
        RealtimeSession h = hands; return h != null && h.image(jpegBase64);
    }
    @Override public boolean imageTurn(String jpegBase64, String app, String text) {
        RealtimeSession h = hands; return h != null && h.imageTurn(jpegBase64, app, text);
    }
}
