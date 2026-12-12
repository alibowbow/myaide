package dev.jun.gyeot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.WindowManager;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.LiveTranscribe;
import dev.jun.gyeot.core.MicShare;
import dev.jun.gyeot.core.OwnerReach;
import dev.jun.gyeot.core.OwnerVoice;
import dev.jun.gyeot.core.SpeechGate;
import dev.jun.gyeot.core.VoiceDecision;
import dev.jun.gyeot.core.VoiceSteps;
import dev.jun.gyeot.core.VoiceWords;
import dev.jun.gyeot.core.WorkBook;
import dev.jun.gyeot.core.SpokenModels;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.VoiceBrief;
import dev.jun.gyeot.core.VoiceTextAnswer;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 음성조작 모드 (준: "음성조작 모드 만들어줘", "보이스 ai 쓰지 않고", "Llm 모델로", "나의 음성 지시에 따라 폰조작만 하는 모드", "답은 간결하게
 * 말풍선만으로만", "우측바로 실행", "기본을 음성조작 모드로"): no realtime voice AI. The microphone's words, one utterance at a time
 * (Gemini Transcribe Live 1 by default, Groq Whisper or the phone's recognizer: core/VoiceControl.stt), go first through what
 * the phone decides itself (the recognizers' inventions dropped, switch and stop words, a model named by voice, navigation
 * prompts), then to the model chosen for the mode (ScopedModels.voiceControl) with what plays and whether navigation runs. It
 * may only pick one of the phone's own tools (BuddyTools, done by BuddyActs through the same gates as 퍼레 and the voice
 * assistant: AutomationGate, PhoneGate, PhoneLeak …) or ignore the words; noise is never an act. The answer is one line in a
 * bubble by the edge handle (VoiceControlBubble): no sound, no audio focus. It stays until the handle is pulled again, the
 * words end it, or the notification's 끄기; ending releases the microphone, removes the bubble and resets the flag.
 */
public final class VoiceControlService extends Service {
    static final String START = "gyeot.VC_START", STOP = "gyeot.VC_STOP", MODEL = "gyeot.VC_MODEL", CHANNEL = "voiceControl";
    /** 내 목소리만 듣기 changed in 설정 (its level, the model or the enrolled voice): read again now. */
    static final String OWNER = "gyeot.VC_OWNER";
    /** The answer's tokens at most from a Groq model thinking little (one JSON line; core/GroqLimits.brief: more when it thinks more). */
    static final int BRIEF = 600;

    // ── seams the tests put their own in (never the network or a real microphone there) ──
    /** The clock the times of an utterance are read on. */
    static java.util.function.LongSupplier clock = SystemClock::uptimeMillis;
    /** A capture of the microphone with this audio source (VOICE_RECOGNITION or VOICE_COMMUNICATION; never privacy-sensitive). */
    interface Ear { void start(Microphone.Sink sink) throws Exception; boolean silenced(); void close(); }
    static java.util.function.IntFunction<Ear> ears = source -> {
        Microphone m = new Microphone(false, source);
        return new Ear() {
            @Override public void start(Microphone.Sink sink) throws Exception { m.start(sink); }
            @Override public boolean silenced() { return m.silenced(); }
            @Override public void close() { m.close(); }
        };
    };
    /** Gemini Decisions for 음성조작 모드's judge (DecisionPhone.Client), made from the key. */
    static java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, DecisionPhone.Client> decisions = GeminiDecisions::client;
    /** GPT 디시전 (OpenAI's Decisions API, GptDecisions) made from the key; tests put their own. */
    static java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, DecisionPhone.Client> gptDecisions = GptDecisions::client;
    /** The OpenAI API key GPT 디시전 goes with ("" none). */
    static java.util.function.Function<AppStore, String> gptDecisionKey = GptDecisions::key;
    /** Liquid 디시전 (Liquid AI's d1.3-ultra, LiquidAccount) made from the key; tests put their own. */
    static java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, DecisionPhone.Client> liquidDecisions = LiquidAccount::client;
    /** The Liquid key Liquid 디시전 goes with ("" none). */
    static java.util.function.Function<AppStore, String> liquidDecisionKey = store -> store.liquid.key();
    /** OpenRouter 디시전's client for a model (OpenRouterModels: the key, a picture left out for a model that reads none); tests put their own. */
    static java.util.function.Function<AppStore, String> openrouterDecisionKey = store -> store.openrouter.key();
    static java.util.function.BiFunction<AppStore, String, DecisionPhone.Client> openrouterDecisions = (store, model) -> store.openrouterModels.client(openrouterDecisionKey.apply(store), model);
    /**
     * The mode's judge, apart from its AI (준: "음성조작은 디시전을 메인으로 하고 디시전은 다른 모델이랑 같이 두지마"): a Decisions
     * judge (core/DecisionModels: gemini, gpt, liquid) picks what to do from the phone's options with no LLM, or NONE and the AI
     * judges. The AI (ScopedModels.voiceControl) takes the words a judge is not sure of; 자동 (AI_AUTO) is the free order, NVIDIA
     * first. Until 0.4.797 a judge was kept as a model of its AI (ScopedModels.judgeSplit moves it here, once and whenever a
     * judge's id is found there).
     */
    static final String JUDGE = "voiceControlJudge";
    /** Whether the mode's AI is 자동: the free or subscription order (VoiceControl.DECISION_BACKUP), never a paid key by itself. */
    static final String AI_AUTO = "voiceControlAiAuto";
    /** The judge chosen (a key of DecisionModels, or NONE), its old place moved first. */
    static String judgeChosen(AppStore store) {
        try { ScopedModels.voiceControl(store); } catch (Exception unreadable) { /* read as it is */ }
        return dev.jun.gyeot.core.DecisionModels.key(store.settings.getString(JUDGE, dev.jun.gyeot.core.DecisionModels.NONE));
    }
    /** The judge in effect: the one chosen while its key is there, else NONE (a key deleted leaves the mode's AI judging). */
    static String judging(AppStore store) { return dev.jun.gyeot.core.DecisionModels.inEffect(judgeChosen(store), j -> judgeUsable(store, j)); }
    /** The judge in effect, or null. */
    static dev.jun.gyeot.core.DecisionModels.Judge judgeNow(AppStore store) { return dev.jun.gyeot.core.DecisionModels.byKey(judging(store)); }
    static void judge(AppStore store, String key) { store.settings.edit().putString(JUDGE, dev.jun.gyeot.core.DecisionModels.key(key)).apply(); }
    /** A judge's name as the button, the settings line and the bubble say it: OpenRouter 디시전 by the model it uses ("Jev 1.14"). */
    static String judgeName(AppStore store, dev.jun.gyeot.core.DecisionModels.Judge judge) {
        if (dev.jun.gyeot.core.DecisionModels.OPENROUTER.equals(judge.engine())) { String m = store.openrouterModels.pickName(); if (!m.isEmpty()) return m; }
        return judge.name();
    }
    static boolean liquidJudging(AppStore store) { return dev.jun.gyeot.core.DecisionChoice.LIQUID.equals(judging(store)); }
    static boolean aiAuto(AppStore store) { judgeChosen(store); return store.settings.getBoolean(AI_AUTO, true); }
    static void aiAuto(AppStore store, boolean on) { store.settings.edit().putBoolean(AI_AUTO, on).apply(); }
    /** The bubble's note under the AI when OpenRouter 디시전 cannot be asked: the key refused, or only the 디시전 refusing it for now. */
    static String openRouterNote(AppStore store) {
        if (store.openrouter.rejected()) return dev.jun.gyeot.core.OpenRouterKey.MANAGEMENT.equals(store.openrouter.rejectedWhy()) ? " · OpenRouter 관리용 키" : " · OpenRouter 키 거절됨";
        return store.openrouter.decisionsDown() ? " · OpenRouter 디시전 거절 중" : "";
    }
    /** Whether a judge can be used now: its key is saved. */
    static boolean judgeUsable(AppStore store, dev.jun.gyeot.core.DecisionModels.Judge judge) {
        return switch (judge.engine()) {
            case "adaptive" -> decisionUsable(store) || GptDecisions.usable(store) || store.liquid.connected() || store.openrouterModels.ready();
            case WorkBook.GEMINI -> decisionUsable(store);
            case WorkBook.OPENAI -> GptDecisions.usable(store);
            case dev.jun.gyeot.core.DecisionModels.LIQUID -> store.liquid.connected();
            case dev.jun.gyeot.core.DecisionModels.OPENROUTER -> store.openrouterModels.ready();
            default -> false;
        };
    }
    /**
     * {engine, model} the mode's AI answers with: 자동, the free order (NVIDIA first); else the one picked, or a free one while it
     * is not connected. {"", ""}: none.
     */
    static String[] ai(AppStore store, ScopedModels scope) {
        java.util.List<VoiceControl.Connection> connections = ScopedModels.voiceConnections(store);
        String engine = aiAuto(store) ? VoiceControl.decisionBackup(connections) : VoiceControl.engine(scope.engine(), connections);
        if (engine.isEmpty()) return new String[]{"", ""};
        String model = scope.model(engine);
        if (dev.jun.gyeot.core.DecisionModels.judge(model)) model = new TeamRoster(store).selected(engine);
        return new String[]{engine, model};
    }
    /** The Gemini key 디시전 goes with (the saved key, else the 작업창 key; "" none). */
    static java.util.function.Function<AppStore, String> decisionKey = store -> {
        try { String k = store.secrets.get(); return k == null || k.isBlank() ? store.secrets.workKey() : k; } catch (Exception unreadable) { return ""; }
    };
    /**
     * Who takes a spoken hand-over (core/VoiceBrief; 준: "트레이딩뷰 mcp로 laes 데이터 받아서 분석하던지 Ai브라우저로 트뷰를 열어서
     * 분석하던지 한 뒤 요약해서 브리핑"): the main chat, its question the owner's words as heard and the note for the ear with its
     * instructions only (MainChatEngine.enqueue). Tests put their own.
     */
    interface Briefs {
        /** The words handed over; the reply's id. listener.ended() comes once, however it ends. */
        long ask(AppStore store, String words, String note, MainChatEngine.Listener listener) throws Exception;
        /** As above, with files attached to the question (the phone's screen as a picture), null none. */
        default long ask(AppStore store, String words, org.json.JSONArray files, String note, MainChatEngine.Listener listener) throws Exception { return ask(store, words, note, listener); }
        /** The reply as it ended ({"state":"done", "text":…}, or failed/cancelled with why); null when it is gone. */
        JSONObject reply(AppStore store, long id);
    }
    static Briefs briefs = new Briefs() {
        @Override public long ask(AppStore store, String words, String note, MainChatEngine.Listener listener) throws Exception {
            return ask(store, words, null, note, listener);
        }
        @Override public long ask(AppStore store, String words, org.json.JSONArray files, String note, MainChatEngine.Listener listener) throws Exception {
            return store.mainAssistant.enqueue(words, files, UsageLedger.VOICE, listener, note);
        }
        @Override public JSONObject reply(AppStore store, long id) { return store.mainChat.message(id); }
    };
    /**
     * The screen in front as a picture for a hand-over that points at it (VoiceBrief.onScreen; PhoneService.shot, asked: with 화면
     * 보기 or 폰 조작 on, never a bank app, a password or a code on the screen). Tests put their own.
     */
    static java.util.function.Supplier<PhoneService.Shot> screenCamera = () -> PhoneService.shot(WorkFiles.IMAGE_SIDE, true);
    /** Whether a song or a video plays now (the media sessions, read by 알림 접근; false when it cannot be read). */
    static java.util.function.Predicate<Context> plays = context -> {
        try { dev.jun.gyeot.core.NowPlaying.Snapshot s = MediaNow.read(context, "", false).playing(); return s != null && dev.jun.gyeot.core.NowPlaying.PLAYING.equals(s.state()); }
        catch (RuntimeException unreadable) { return false; }
    };
    /** The last utterance's times (tests read it) and the stages the bubble went through (newest last, the last 24). */
    static volatile VoiceSteps.Timing lastTiming;
    static final List<VoiceSteps.Stage> stages = java.util.Collections.synchronizedList(new ArrayList<>());
    /** The mode's service while it runs (the model picker tells it the new model). */
    private static volatile VoiceControlService running_;
    static VoiceControlService current() { return running_; }
    private static final int NOTIFICATION = 7491;
    /** A contact act waiting for a spoken yes is dropped after this long without one. */
    private static final long CONFIRM_MS = 12_000;

    /** Ends the mode (why: a line for the status, null none). */
    static void stop(Context context, String why) { stop(context, why, ""); }
    /** from: what ended it, for the phone log's line ("가장자리 당김", "음성 대화가 켜짐" …). */
    static void stop(Context context, String why, String from) {
        try { context.startService(new Intent(context, VoiceControlService.class).setAction(STOP).putExtra("why", why).putExtra("from", from)); } catch (RuntimeException notRunning) {}
    }
    /**
     * Switches to the other mode the way the edge handle starts one (QuickVoiceActivity takes the microphone while visible),
     * from the accessibility service when it is on (it may start activities from behind), else as this app.
     */
    static void switchTo(Context context, String mode) {
        Intent intent = new Intent(context, QuickVoiceActivity.class).putExtra(QuickVoiceActivity.MODE, mode).putExtra(QuickVoiceActivity.SWITCH, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PhoneService service = PhoneService.current();
        try { (service != null ? service : context.getApplicationContext()).startActivity(intent); }
        catch (RuntimeException refused) { ((GyeotApp) context.getApplicationContext()).store().error("모드를 바꾸지 못했어요: " + refused.getClass().getSimpleName()); }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-voice-control"); t.setDaemon(true); return t; });
    private AppStore store;
    private Hearing hearing;
    private VoiceControlBubble bubble;
    private volatile VoiceCommandDialog commandEditor;
    private boolean resumePhoneEar;
    private volatile long voiceResumedAt = -1;
    private volatile long screenSession;
    /** The model's own button under the handle (null without the accessibility service or the overlay permission). */
    private VoiceControlModelButton button;
    /** The model menu is open (VoiceControlModelActivity): the bubble stays away from it, the button stays as its chip. */
    private volatile boolean menuOpen;
    // 팝업이 뜨기 전부터 음성 질문을 폰 조작 경로와 분리한다. 0이면 일반 음성조작이다.
    private static final java.util.concurrent.atomic.AtomicLong TEXT_IDS = new java.util.concurrent.atomic.AtomicLong();
    private volatile long textSession;
    private VoiceTextAnswerActivity textPanel;
    private DriveWatch drive;
    private volatile boolean navSpeaking;
    private volatile long navSpokeAt = Long.MIN_VALUE / 4;
    private volatile long epoch;
    private volatile boolean running;
    /** The last few utterances and what came of them (the model's context; main thread writes, worker reads a copy). */
    private final List<Object[]> log = new ArrayList<>();
    /**
     * An act waiting for a spoken yes: a contact act or a phone job while a song played (its words: the ones heard), or the
     * phone's own read-back ("7:00에 알람 맞출까?", readBack: the yes itself is what it hears).
     */
    /** owner: asked in 준's checked voice with 바로 걸고 보내기 on (its yes places the call, sends the 카톡: OwnerReach). */
    private record Held(JSONObject act, String words, boolean readBack, long since, boolean owner) {
        Held(JSONObject act, String words, boolean readBack, long since) { this(act, words, readBack, since, false); }
    }
    /** The last question asked (it stays after waiting is taken by the next words), for a command said again. */
    private volatile Held lastAsked;
    /** The models "… 중 어느 거요?" named, and when (a name or a place alone answers it for a little while: SpokenModels.pick). */
    private volatile List<SpokenModels.Offer> modelsAsked = List.of();
    private volatile long modelsAskedAt;
    private volatile Held waiting;
    private final AtomicReference<Runnable> cancel = new AtomicReference<>();
    private String noteSaid = "";

    @Override public void onCreate() { super.onCreate(); store = ((GyeotApp) getApplication()).store(); }
    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? STOP : intent.getAction();
        if (STOP.equals(action)) { end(intent == null ? null : intent.getStringExtra("why"), intent == null ? "서비스 다시 시작" : intent.getStringExtra("from")); return START_NOT_STICKY; }
        if (MODEL.equals(action)) { if (running) { work.execute(this::warmWhich); relabel(); String m = modelShort(); show(m.isEmpty() ? VoiceControl.NO_AI : "다음 말부터 " + m + VoiceControl.ro(m) + " 판단해요", ""); } else stopSelf(); return START_NOT_STICKY; }
        if (OWNER.equals(action)) { if (running) ownerAgain(); else stopSelf(); return START_NOT_STICKY; }
        try { startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); }
        catch (RuntimeException refused) { store.error("음성조작 모드를 시작하지 못했어요. 마이크 권한을 확인해 주세요."); end(null, "시작 실패"); return START_NOT_STICKY; }
        if (!running) begin();
        if (running && START.equals(action) && QuickVoiceActivity.TEXT.equals(intent.getStringExtra(QuickVoiceActivity.MODE))) openTextPanel();
        return START_NOT_STICKY;
    }

    private Notification notification() { return notification(null); }
    /** line: the last answer, when the bubble could not show it (the lock screen, no overlay); null for the mode's own words. */
    private Notification notification(String line) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        if (notifications.getNotificationChannel(CHANNEL) == null)
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "음성조작 모드", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, NOTIFICATION, new Intent(this, MainActivity.class).putExtra(MainActivity.SETTINGS_PAGE, "control")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent off = PendingIntent.getService(this, NOTIFICATION + 1, new Intent(this, VoiceControlService.class).setAction(STOP).putExtra("from", "알림의 끄기"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(textSession != 0 ? "텍스트 답변 모드" : "음성조작 모드").setContentText(textSession != 0 ? "질문을 듣고 화면에만 답해요 · 폰 조작은 쉬고 있어요" : line == null || line.isBlank() ? "말로 폰을 조작해요 · 소리 없이 말풍선으로 답해요" : line)
            .setStyle(line == null || line.isBlank() ? null : new Notification.BigTextStyle().bigText(line))
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open).addAction(new Notification.Action.Builder(null, "끄기", off).build()).build();
    }

    // ── on and off ───────────────────────────────────────────────────────────────

    private void begin() {
        running = true; long mine = ++epoch; running_ = this;
        store.voiceControlActive = true; store.changed();
        work.execute(this::warmWhich);
        // The apps' names read once now (the first read takes a second or two: 준's first "…들어가줘" spent 1.76 s on it).
        work.execute(() -> { try { BuddyActs.labels(this); if (apps == null) apps = launcherApps(); } catch (RuntimeException unreadable) {} });
        // The questions' Sulafat clips not saved yet are made in the background (one at a time, spaced for the free key).
        AskClips.prepare(this, store);
        bubble = makeBubble();
        button = makeButton(); relabel(); placeButton();
        ownerAgain();
        store.observe(overlays);
        // 화면 녹화's veil the moment it goes up (clearThen writes frames about 120 ms later; store.changed comes after that).
        RecordControl.onVeil(veil);
        try {
            android.content.IntentFilter screen = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF); screen.addAction(Intent.ACTION_SCREEN_ON); screen.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenWatch, screen, Context.RECEIVER_NOT_EXPORTED);
        } catch (RuntimeException unwatched) {}
        dev.jun.gyeot.core.BuddyJobs.listen(jobs);
        drive = new DriveWatch(this, main, false, (before, now) -> {}, speaking -> { navSpeaking = speaking; if (!speaking) navSpokeAt = SystemClock.uptimeMillis(); });
        // Gemini first, the rest its backups (준: "기본을 제미나이로 하고 나머지는 백업요원으로 하자").
        List<String> order = sttOrder();
        String used = VoiceControl.next(order, this::usable, sttDowns);
        String note = VoiceControl.sttNote(order.get(0), used);
        // Which recognizer hears, in the start line (2026-12-06 16:32: the log could not say whether Scribe or Gemini heard).
        store.phoneLog("● 음성조작 모드 · " + modelLabel() + (used.isEmpty() ? "" : " · 받아쓰기 " + VoiceControl.sttShort(used)));
        // A voice-only model saved as the judge (2026-12-07 02:1x: gpt-live-1.1, and every command "답하지 못했어요"): it is no
        // text model, so the connection's first one judges now (ModelIds.current); said once, so the switch is not a surprise.
        String spoken = voiceOnlyJudge(store);
        if (!spoken.isEmpty() && note.isEmpty()) note = spoken + "은 음성 전용이라 " + modelLabel() + "로 판단해요";
        if (!spoken.isEmpty()) store.phoneLog("  · 판단 모델 " + spoken + "은 음성 전용 · 대신 " + modelLabel());
        if (used.isEmpty()) { show(note, ""); recognizerUnavailable(mine, "받아쓰기 없음"); return; }
        if (!note.isEmpty()) show(note, "");
        hear(used, mine);
    }
    /** The judge model saved for this mode when it is a voice-only one (ModelIds.voiceOnly), "" otherwise. */
    static String voiceOnlyJudge(AppStore store) {
        try {
            org.json.JSONObject saved = new org.json.JSONObject(store.settings.getString("voiceControlModels", "{}"));
            org.json.JSONObject models = saved.optJSONObject("models");
            String id = models == null ? "" : models.optString(saved.optString("engine"), "");
            return dev.jun.gyeot.core.ModelIds.voiceOnly(id) ? id : "";
        } catch (Exception unreadable) { return ""; }
    }
    /** Starts hearing with this recognizer (main thread). */
    private void hear(String used, long mine) {
        try {
            hearing = switch (used) {
                case VoiceControl.STT_WHISPER -> new WhisperHearing(used);
                // Scribe and GPT as they are said (StreamEar), per utterance once their stream could not be used this run.
                case VoiceControl.STT_SCRIBE, VoiceControl.STT_GPT -> StreamEar.enabled && !perUtterance.contains(used) ? new LiveHearing(used, "") : new WhisperHearing(used);
                case VoiceControl.STT_PHONE -> new PhoneHearing();
                default -> new LiveHearing(VoiceControl.STT_GEMINI, store.secrets.workKey());
            };
            hearing.start();
            // The phone's own recognizer hands over words, not sound: who said them cannot be checked (said once).
            if (hearing instanceof PhoneHearing && ownerLevel != OwnerVoice.Level.OFF) ownerTell(VoiceControl.OWNER_PHONE_STT);
        }
        catch (Exception failed) { show(VoiceControl.MIC_BUSY, ""); recognizerUnavailable(mine, "마이크를 못 씀"); }
    }
    /**
     * Gemini cannot be reached (tries ran out, or the key or its quota refused): the next recognizer that can run hears from
     * now, and the bubble says why once; with none the mode ends.
     */
    private void liveDown(String reason) {
        main.post(() -> {
            if (!running) return;
            long mine = epoch;
            Hearing h = hearing; hearing = null; if (h != null) h.close();
            sttDowns.add(VoiceControl.STT_GEMINI);
            String next = VoiceControl.next(sttOrder(), VoiceControlService.this::usable, sttDowns);
            store.phoneLog("  · 음성조작 · " + VoiceControl.liveDown(reason, next));
            show(VoiceControl.liveDown(reason, next), "");
            if (next.isEmpty()) { recognizerUnavailable(mine, "받아쓰기 끊김"); return; }
            hear(next, mine);
        });
    }
    /**
     * ElevenLabs refused Scribe for good this run (the key, its Speech to Text permission, its credits: core/Scribe): the next
     * recognizer that can run hears from now (Gemini first, as when nothing was chosen), the bubble and the phone log say why
     * once; with none the mode ends.
     */
    private void scribeDown(String line) { sttDown(VoiceControl.STT_SCRIBE, line); }
    /** The same for a per-utterance recognizer of an API key (Scribe, GPT Transcribe: OpenAI refused the key, the model or the money). */
    private void sttDown(String down, String line) {
        main.post(() -> {
            if (!running) return;
            long mine = epoch;
            // Two words in flight refused together (2026-12-06 16:29:43, said twice): the first one moves the run on (each
            // recognizer once: the next backup refused too moves it on again).
            if (!sttDowns.add(down)) return;
            Hearing h = hearing; hearing = null; if (h != null) h.close();
            String next = VoiceControl.next(sttOrder(), VoiceControlService.this::usable, sttDowns);
            String said = VoiceControl.sttDown(down, line, next);
            store.phoneLog("  · 음성조작 · " + said);
            show(said, "");
            if (next.isEmpty()) { recognizerUnavailable(mine, "받아쓰기 끊김"); return; }
            hear(next, mine);
        });
    }
    private void recognizerUnavailable(long mine, String reason) {
        if (textSession != 0) {
            main.post(() -> { if (running && mine == epoch && textSession != 0) textUnavailable("받아쓰기를 사용할 수 없어 텍스트 답변을 종료했어요."); });
            return;
        }
        if (bubble != null && bubble.shown()) {
            blocked(true);
            show(reason + " · 버블을 눌러 글로 조작할 수 있어요", "");
        } else main.postDelayed(() -> { if (epoch == mine) end(null, reason); }, VoiceControlBubble.SHOWN_MS);
    }

    /** Ends cleanly: the microphone released, the bubble gone, the flag reset, so the edge handle starts it again. */
    private void end(String why) { end(why, ""); }
    /** from: what ended it, in the phone log's line (2026-12-05 12:45 the mode ended right after a briefing, and the log said nothing of why). */
    private void end(String why, String from) {
        boolean was = running; running = false; epoch++; closeCommandEditor();
        dismissTextPanel();
        main.post(this::closeAsker);
        Hearing h = hearing; hearing = null; if (h != null) h.close();
        ownerLevel = OwnerVoice.Level.OFF; ownerClose();
        Runnable stop = cancel.getAndSet(null); if (stop != null) try { stop.run(); } catch (RuntimeException ignored) {}
        DriveWatch d = drive; drive = null; if (d != null) d.close();
        if (was) {
            store.unobserve(overlays); RecordControl.offVeil(veil); dev.jun.gyeot.core.BuddyJobs.unlisten(jobs);
            try { unregisterReceiver(screenWatch); } catch (RuntimeException notRegistered) {}
        }
        if (button != null) button.close(); button = null; menuOpen = false;
        VoiceControlModelActivity.closeNow();
        if (bubble != null && why != null && was) { VoiceControlBubble b = bubble; b.say(why, ""); main.postDelayed(b::close, 1800); }
        else if (bubble != null) bubble.close();
        bubble = null;
        store.voiceControlActive = false; store.changed();
        if (running_ == this) running_ = null;
        LiveAvatarBus.quiet(); LiveAvatarBus.state("idle");
        if (was) store.phoneLog("● 음성조작 모드 끝" + (from == null || from.isBlank() ? "" : " · " + from));
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
    }
    @Override public void onDestroy() {
        if (running) end(null, "서비스가 닫힘");
        work.shutdownNow(); ownerWork.shutdown(); beside.shutdownNow();
        super.onDestroy();
    }

    /** The mode's AI is Groq (read off the microphone's thread: at the start and when the model changes). */
    private volatile boolean warmGroq;
    private void warmWhich() {
        try {
            ScopedModels s = ScopedModels.voiceControl(store);
            warmGroq = WorkBook.GROQ.equals(ai(store, s)[0]);
            if (warmGroq) GroqWork.warm();
        } catch (Exception unknown) { warmGroq = false; }
    }
    /**
     * Opens Groq's connection ahead when the mode's AI is Groq (as the voice begins: the request goes as it ends). Called on the
     * microphone's thread: it only reads a flag; GroqWork.warm does its work on its own thread.
     */
    private void warm() { if (warmGroq) GroqWork.warm(); }
    /**
     * The recognizer heard first when set (tests; before 준 made Gemini the one and the rest its backups, 2026-12-10, 설정 chose
     * it: AppStore moved such a choice to STT_FIRST once). Unset: Gemini Transcribe Live 1.
     */
    static final String STT = "voiceControlStt";
    /** The backup heard first when Gemini cannot (설정 → 음성조작 모드 → 받아쓰기 백업, API 맵); unset: Scribe → GPT → Whisper → 휴대폰. */
    static final String STT_FIRST = "voiceControlSttFirst";
    /** The order heard in (core/VoiceControl.order): Gemini, then the backups. */
    List<String> sttOrder() { return VoiceControl.order(store.settings.getString(STT, ""), store.settings.getString(STT_FIRST, "")); }
    /** Recognizers that failed for good this run (refused, or their tries ran out): passed over for the rest of it. */
    private final java.util.Set<String> sttDowns = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private boolean usable(String id) {
        return switch (id) {
            case VoiceControl.STT_GEMINI -> store.secrets.hasWorkKey();
            case VoiceControl.STT_WHISPER -> store.groq.connected();
            case VoiceControl.STT_SCRIBE -> store.elevenlabs.connected();
            case VoiceControl.STT_GPT -> OpenAiVoices.usable(store);
            case VoiceControl.STT_PHONE -> SpeechInput.available(this);
            default -> false;
        };
    }

    // ── the bubble ───────────────────────────────────────────────────────────────

    /** By the edge handle, as the accessibility service draws it; with the overlay permission otherwise; none without either. */
    private VoiceControlBubble makeBubble() {
        PhoneService service = PhoneService.current();
        VoiceControlBubble b;
        if (service != null) b = new VoiceControlBubble(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        else if (Settings.canDrawOverlays(this)) b = new VoiceControlBubble(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        else return null;
        b.view().setOnClickListener(v -> openCommandEditor(b));
        place(b);
        b.show();
        return b;
    }
    private boolean canType() {
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        return running && textSession == 0 && !menuOpen && !locked() && (power == null || power.isInteractive());
    }

    // ── 음성 질문 → 텍스트 답변. 화면과 세션의 소유권은 메인 스레드에서만 변경한다. ──
    private boolean textScreenAvailable() {
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        return running && !locked() && (power == null || power.isInteractive());
    }
    private void textUnavailable(String reason) {
        android.widget.Toast.makeText(this, reason, android.widget.Toast.LENGTH_LONG).show();
        end(null, "텍스트 답변 화면을 사용할 수 없음");
    }
    void openTextPanel() {
        if (!running || textSession != 0) return;
        if (!textScreenAvailable() || PhoneService.gate.armed()) {
            textUnavailable("잠금을 풀고 폰 조작이 끝난 뒤 텍스트 답변을 열어 주세요."); return;
        }
        long session = TEXT_IDS.incrementAndGet();
        textSession = session;
        closeCommandEditor(); closeMenu();
        waiting = null; lastAsked = null; modelsAsked = List.of(); modelsAskedAt = 0;
        closeAsker(); questionSaid = ""; questionAt = 0; LiveAvatarBus.quiet();
        if (bubble != null) bubble.close();
        if (button != null) button.hide();
        if (hearing == null) { textUnavailable("받아쓰기를 사용할 수 없어요. 마이크와 받아쓰기 설정을 확인해 주세요."); return; }
        told(null);
        Intent intent = VoiceTextAnswerActivity.intent(this, session);
        PhoneService service = PhoneService.current();
        try { (service != null ? service : getApplicationContext()).startActivity(intent); }
        catch (RuntimeException refused) { textUnavailable("텍스트 답변 창을 열지 못했어요."); return; }
        // Android가 백그라운드 화면 시작을 거부해도 조작 모드로 몰래 돌아가지 않는다.
        main.postDelayed(() -> {
            if (running && textSession == session && textPanel == null) textUnavailable("텍스트 답변 창이 열리지 않아 마이크를 껐어요.");
        }, 5000);
    }
    boolean attachTextPanel(VoiceTextAnswerActivity panel, long session) {
        if (session <= 0 || session != textSession || textPanel != null || !textScreenAvailable()) return false;
        textPanel = panel; return true;
    }
    private void dismissTextPanel() {
        if (textSession == 0 && textPanel == null) return;
        VoiceTextAnswerActivity panel = textPanel;
        textPanel = null; screenSession++; voiceResumedAt = clock.getAsLong();
        waiting = null; lastAsked = null; modelsAsked = List.of();
        textSession = 0;
        if (panel != null) panel.closePanel();
    }
    void leaveTextPanel(VoiceTextAnswerActivity panel, boolean resumeControl) {
        if (panel == null || textPanel != panel || textSession == 0) return;
        if (!resumeControl || !textScreenAvailable()) { end(null, "텍스트 답변 종료"); return; }
        dismissTextPanel(); told(null); placeButton();
        if (bubble != null) { place(bubble); bubble.back(); }
        show("음성조작 모드로 돌아왔어요", "");
    }
    private void textWords(long mine, long session, VoiceTextAnswer.Command command, String words) {
        if (!running || mine != epoch || session == 0 || textSession != session) return;
        if (!textScreenAvailable()) { end(null, "텍스트 답변 화면 잠김"); return; }
        VoiceTextAnswerActivity panel = textPanel;
        if (command == VoiceTextAnswer.Command.STOP) { end(null, "말로 텍스트 답변 종료"); return; }
        if (panel == null) return;
        switch (command) {
            case CONTROL -> leaveTextPanel(panel, true);
            case VOICE -> { end(null, "텍스트 답변에서 음성 대화로 전환"); switchTo(this, QuickVoiceActivity.VOICE); }
            case CANCEL -> panel.cancelAnswer();
            case MODEL -> panel.chooseModel();
            case QUESTION -> panel.ask(words);
            case OPEN, STOP -> { }
        }
    }

    private void openCommandEditor(VoiceControlBubble source) {
        if (source != bubble || !source.shown() || commandEditor != null || !canType()) return;
        long mine = epoch, screen = screenSession;
        VoiceCommandDialog editor = new VoiceCommandDialog(source.view().getContext(), source.params().type);
        commandEditor = editor;
        if (hearing instanceof PhoneHearing device) {
            resumePhoneEar = true;
            hearing = null;
            device.close();
        }
        editor.setOnDismissListener(dialog -> {
            if (commandEditor != editor) return;
            voiceResumedAt = clock.getAsLong();
            commandEditor = null;
            resumePhoneEar();
            String text = editor.command();
            if (text == null || mine != epoch || screen != screenSession || !canType()) return;
            VoiceSteps.Timing timing = new VoiceSteps.Timing();
            timing.typed = true;
            timing.screenSession = screen;
            timing.closed = timing.words = clock.getAsLong();
            enqueue(text, false, mine, timing, null);
        });
        try { editor.show(); }
        catch (RuntimeException refused) {
            commandEditor = null;
            resumePhoneEar();
            show("입력창을 열지 못했어요", "");
        }
    }

    private void closeCommandEditor() {
        screenSession++;
        VoiceCommandDialog editor = commandEditor;
        if (editor == null) return;
        voiceResumedAt = clock.getAsLong();
        commandEditor = null;
        editor.dismiss();
        resumePhoneEar();
    }

    private void resumePhoneEar() {
        if (!resumePhoneEar) return;
        resumePhoneEar = false;
        if (running && hearing == null) hear(VoiceControl.STT_PHONE, epoch);
    }

    private void place(VoiceControlBubble b) { int[] s = spot(); b.beside(s[0] == 1, s[1], s[2], s[3]); }
    /** Where the edge handle is: {1 on the right else 0, its top, its strip's width, its height} (px); where it would be without one. */
    private int[] spot() {
        int[] spot = PhoneService.edgeSpot();
        if (spot != null) return spot;
        float d = getResources().getDisplayMetrics().density;
        return new int[]{store.settings.getBoolean("edgeRight", true) ? 1 : 0, store.settings.getInt("edgeY", Math.round(getResources().getDisplayMetrics().heightPixels / 3f)), Math.round(28 * d), Math.round(EdgeButton.HEIGHT_DP * d)};
    }

    // ── the model's own button (VoiceControlModelButton) ───────────────────────────────

    /** As the bubble: the accessibility service's overlay, else with the overlay permission, else none. */
    private VoiceControlModelButton makeButton() {
        PhoneService service = PhoneService.current();
        if (service != null) return new VoiceControlModelButton(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, this::openModelMenu);
        if (Settings.canDrawOverlays(this)) return new VoiceControlModelButton(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, this::openModelMenu);
        return null;
    }
    VoiceControlModelButton modelButton() { return button; }
    /** The bubble, and whether a question waits for its yes (tests read them). */
    VoiceControlBubble bubble() { return bubble; }
    boolean asking() { return waiting != null; }
    /**
     * The button shown where it belongs, or away: with the mode, not on the lock screen or with the screen off (an
     * accessibility overlay draws over the keyguard), not while a phone job taps the screen (PhoneService's gate armed: an
     * injected tap or a look must not meet it) and not while a screen recording writes frames. Main thread.
     */
    private final Runnable overlays = () -> main.post(this::placeButton);
    /** 화면 녹화's veil changed (RecordControl.onVeil, main thread): the button leaves before the first frame is written. */
    private final Runnable veil = this::placeButton;
    private void placeButton() {
        VoiceControlModelButton b = button; if (b == null) return;
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        boolean ok = running && textSession == 0 && !locked() && (power == null || power.isInteractive()) && !PhoneService.gate.armed() && !RecordControl.veiled();
        if (!ok) { b.hide(); return; }
        int[] s = spot(); b.beside(s[0] == 1, s[1], s[2], s[3]); b.show();
    }
    private final android.content.BroadcastReceiver screenWatch = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { main.post(VoiceControlService.this::screenChanged); }
    };
    /**
     * The screen went off, came on, or was unlocked (and after the Fold folds or opens): on the lock screen and with the screen
     * off nothing of the mode is drawn. The button leaves, the bubble too (an accessibility overlay draws over the keyguard:
     * 듣는 중 with its moving bars stayed there until some answer came), and the model menu closes (behind the keyguard it
     * would swallow every line). Unlocked, the bubble is back at the handle with what goes on now. Main thread.
     */
    private void screenChanged() {
        placeButton();
        if (!running) return;
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        if (textSession != 0) {
            if (locked() || power != null && !power.isInteractive()) end(null, "화면 잠금으로 텍스트 답변 종료");
            return;
        }
        if (locked() || power != null && !power.isInteractive()) { closeCommandEditor(); closeMenu(); if (bubble != null) bubble.close(); }
        else if (bubble != null && !menuOpen) {
            place(bubble); bubble.back();
            if (commandEditor != null) commandEditor.fit();
        }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config) { super.onConfigurationChanged(config); main.postDelayed(this::screenChanged, 300); }
    /**
     * The handle moved (dragged and let go, the other side, below Samsung's): the bubble and the button follow it. The bubble
     * did not (준, 2026-12-06 over the AI 브라우저's talk: "듣는 중 버튼이 안 움직여져"): only the button was placed again, so 듣는 중
     * stayed where the handle had been when the mode began, over what 준 moved the handle away from.
     */
    static void handleMoved() { VoiceControlService s = running_; if (s != null) s.main.post(s::followHandle); }
    private void followHandle() {
        // Away (the lock screen, the model menu) it only learns its place: back() shows it there.
        VoiceControlBubble b = bubble; if (b != null) place(b);
        placeButton();
    }
    /**
     * While the handle is dragged (each move): the bubble and the button go along with it, as one thing in the hand. Only their
     * place changes here; whether they may show is looked at when it is let go (handleMoved).
     */
    static void handleDragged() { VoiceControlService s = running_; if (s != null) s.main.post(s::dragAlong); }
    private void dragAlong() {
        int[] at = spot();
        VoiceControlBubble b = bubble; if (b != null) b.beside(at[0] == 1, at[1], at[2], at[3]);
        VoiceControlModelButton m = button; if (m != null && m.shown()) m.beside(at[0] == 1, at[1], at[2], at[3]);
    }
    /** The button's name: the mode's model, read off the main thread. */
    private void relabel() {
        work.execute(() -> { String m = modelShort(); main.post(() -> { if (button != null) { button.label(m); placeButton(); } }); });
    }
    /**
     * The mode's model menu, at the button (a tap on it, or "모델 변경 메뉴 띄워줘"): the one ModelPopover in a see-through window
     * over the app in front (VoiceControlModelActivity), started from the accessibility service when it is connected (it may
     * start activities from behind, as the pull does). A second tap closes it. Main thread.
     */
    void openModelMenu() {
        if (textSession != 0) { if (textPanel != null) textPanel.chooseModel(); return; }
        VoiceControlModelActivity open = VoiceControlModelActivity.open;
        if (open != null) { open.finish(); return; }
        // Behind the keyguard the menu's window would sit unseen and hold every answer back: said (in the notification) instead.
        if (locked()) { show("잠금을 풀면 모델 메뉴를 열 수 있어요", ""); return; }
        int[] s = spot(); float d = getResources().getDisplayMetrics().density;
        int screenWidth; try { screenWidth = getSystemService(WindowManager.class).getCurrentWindowMetrics().getBounds().width(); } catch (RuntimeException unknown) { screenWidth = getResources().getDisplayMetrics().widthPixels; }
        android.graphics.Rect at = button != null ? button.onScreen(screenWidth)
            : new android.graphics.Rect(s[0] == 1 ? screenWidth - s[2] - Math.round(68 * d) : s[2] + Math.round(4 * d), s[1] + s[3], s[0] == 1 ? screenWidth - s[2] - Math.round(4 * d) : s[2] + Math.round(68 * d), s[1] + s[3] + Math.round(44 * d));
        Intent intent = new Intent(this, VoiceControlModelActivity.class).putExtra(VoiceControlModelActivity.AT, new int[]{at.left, at.top, at.width(), at.height()}).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PhoneService service = PhoneService.current();
        try { (service != null ? service : getApplicationContext()).startActivity(intent); }
        catch (RuntimeException refused) { store.phoneLog("  · 음성조작 모델 메뉴를 열지 못함 · " + refused.getClass().getSimpleName()); show("모델 메뉴를 열지 못했어요 · 설정 → 음성조작 모드에서 고를 수 있어요", ""); }
    }
    /** The model menu opened or closed: while it is open the bubble stays away (an overlay would lie over the menu's card). */
    static void menuOpen(boolean on) {
        VoiceControlService s = running_; if (s == null) return;
        s.main.post(() -> {
            // Closed again before this ran (a question closed it): never left "open" with no menu.
            if (s.textSession != 0) { if (on) s.closeMenu(); return; }
            if (on && VoiceControlModelActivity.open == null) return;
            if (s.menuOpen == on) return;
            s.menuOpen = on;
            if (on) {
                s.closeCommandEditor();
                if (s.bubble != null) s.bubble.close();
                // A question waiting for a yes goes away with the bubble: its act is not held unseen.
                Held asked = s.waiting;
                if (asked != null) { s.waiting = null; s.remember(asked.words(), "취소함(모델 메뉴를 엶)"); s.store.phoneLog("  · 음성조작 · 묻던 것을 그만둠 · 모델 메뉴"); }
            }
            else if (s.running && s.bubble != null && !s.locked()) { s.place(s.bubble); s.bubble.back(); }
        });
    }
    /** The model menu closed from here (a question to show, the lock screen); the bubble's place is free again. Main thread. */
    private void closeMenu() { VoiceControlModelActivity.closeNow(); menuOpen = false; }

    // ── a phone job's end (BuddyJobs) ─────────────────────────────────────────────────

    /**
     * A phone job this mode started says "시작했어요 · 끝나면 알려 드려요": its end is said in the bubble (before, nothing came; the
     * log's job ended at once and 준 saw no word of it). Done: the job's passing word; not done: where it stopped and why.
     */
    private final java.util.Set<String> jobsTold = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /**
     * Browser, 작업창 and 연구실 jobs started while the mode runs (a hand-over's work_job, research_job: VoiceJobWorkTools): their
     * end is said too, aloud, as a phone job's is. Ones started elsewhere before stay 퍼레's to tell.
     */
    private final java.util.Set<String> jobsHanded = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.function.Consumer<dev.jun.gyeot.core.BuddyJobs.Job> jobs = job -> {
        if (job == null) return;
        boolean handed = java.util.Set.of(dev.jun.gyeot.core.BuddyJobs.WEB, dev.jun.gyeot.core.BuddyJobs.WORK, dev.jun.gyeot.core.BuddyJobs.RESEARCH).contains(job.kind);
        if (handed && job.running()) { jobsHanded.add(job.id); return; }
        if (handed ? !jobsHanded.remove(job.id) : !dev.jun.gyeot.core.BuddyJobs.PHONE.equals(job.kind)) return;
        if (job.running() || !jobsTold.add(job.id)) return;
        switch (job.state()) {
            // Done: in the bubble only, as every act the mode does (준: "너무 말이 많아", "필요없는 말을 자꾸 해서 귀가 아퍼":
            // "TradingView 일 끝났어! 눌러 봐요." was said aloud); what could not be done is still said.
            case DONE -> show(VoiceControl.jobLine(dev.jun.gyeot.core.BuddyJobs.passing(job)), "");
            case FAILED, WAITING -> { String why = job.result().strip(); failed(why.isEmpty() ? VoiceControl.jobLine(dev.jun.gyeot.core.BuddyJobs.passing(job)) : (why.length() > 70 ? why.substring(0, 70) + "…" : why), ""); }
            default -> {}
        }
    };

    /** An answer line in the bubble (main thread from anywhere); with no bubble window, in the notification. */
    void show(String line, String who) { show(line, who, VoiceControlBubble.SHOWN_MS); }
    /**
     * shownMs: how long it stays (a question waiting for a yes stays until its answer is due). The whole line also goes to the
     * phone's log; when the bubble cannot show it (the lock screen, no overlay) the mode's notification says it instead, so a
     * question asked on the lock screen is seen.
     */
    void show(String line, String who, long shownMs) { show(line, who, shownMs, false); }
    /** blocked: the line says why it cannot hear (the microphone shown off). */
    void show(String line, String who, long shownMs, boolean blocked) {
        if (textSession != 0) return;
        main.post(() -> {
            if (textSession != 0 || line == null || line.isBlank()) return;
            store.status(line);
            store.phoneLog("  · 음성조작 · " + line);
            staged(blocked ? VoiceSteps.Stage.BLOCKED : VoiceSteps.Stage.RESULT);
            LiveAvatarBus.line(line, blocked);
            avatarSays(line, blocked, shownMs);
            boolean shown = false;
            // The model menu is in front (the bubble would lie over its card): the line goes to the mode's notification, as on
            // the lock screen (before, it was marked shown and was nowhere but the phone log).
            if (menuOpen) { /* the notification */ }
            else if (bubble != null && !locked()) { place(bubble); shown = bubble.show(); if (shown) bubble.say(line, who, shownMs, blocked); }
            else if (bubble != null) bubble.close();
            placeButton();
            if (!shown) told(line);
        });
    }
    /**
     * The avatar on the screen (아바타 만들기's stage, LiveAvatarBus.answersAloud) says the answer line too, in 음성조작's own
     * voice, unless the line is already being said (a failure said aloud, a briefing, a question: they call sayLine or the
     * question's voice right after showing it).
     */
    private void avatarSays(String line, boolean blocked, long shownMs) {
        if (blocked || shownMs == CONFIRM_MS || !LiveAvatarBus.answersAloud) return;
        long asked = SystemClock.uptimeMillis();
        main.postDelayed(() -> { if (running && LiveAvatarBus.answersAloud && voicedAt < asked - 20) sayLine(line, false); }, 350);
    }
    /** When a line was last given to a voice (sayLine), so an answer is not said twice. */
    private volatile long voicedAt;
    /** 아바타 만들기's stage: a line said in 음성조작's voice while the mode runs; false when it does not run. */
    static boolean avatarLine(String line) {
        VoiceControlService s = running_;
        if (s == null || !s.running || line == null || line.isBlank()) return false;
        s.sayLine(line, false);
        return true;
    }
    /**
     * A question that waits CONFIRM_MS for a spoken yes. It must be seen while it waits: the model menu in front closes for it
     * (before, the question went only to the phone log and a "응" from anyone in those 12 s ran an act nobody was asked about).
     */
    private void question(String line, String who) {
        main.post(this::closeMenu); show(line, who, CONFIRM_MS);
        questionSaid = VoiceControl.spoken(line); questionAt = SystemClock.uptimeMillis();
        if (eyesAway()) sayAloud(line);
        else store.phoneLog("  · 음성조작 · 질문은 말풍선만 (길안내 중이 아니라)");
    }
    /**
     * Whether a line must be heard, not only seen: road guidance runs (준 watches the road: "운전하니까 안보이지 전방주시해야되는데")
     * or the screen is locked (no bubble). Otherwise the bubble says it, silent (준, 2026-12-08 21:5x: "음성조작 모드에서 음성으로
     * 답하는게 너무 잦아": six failures in eight minutes were said aloud in 4 Live, none on a drive).
     */
    private boolean eyesAway() { return mustHear.test(this); }
    /** Tests put their own: whether a line must be heard (MUST_HEAR: road guidance runs or the screen is locked). */
    static final java.util.function.Predicate<VoiceControlService> MUST_HEAR = s -> s.navigating() || s.locked();
    static volatile java.util.function.Predicate<VoiceControlService> mustHear = MUST_HEAR;

    /**
     * A line of what could not be done, shown, and said aloud only when it must be heard (eyesAway: 준: "운전할때 요청을 해도 아예
     * 반응이 없는 경우들이 많아"). What was done stays silent, as the mode is meant.
     */
    private void failed(String line, String who) { show(line, who); aloud(line); }
    /**
     * Said aloud when it must be heard (eyesAway), the same line at most once a minute (a lyric heard again and again must not
     * repeat an error each time).
     */
    private void aloud(String line) {
        if (line == null || line.isBlank()) return;
        if (!eyesAway()) return;
        long now = SystemClock.uptimeMillis();
        synchronized (saidLately) {
            Long at = saidLately.get(line);
            if (at != null && now - at < 60_000) return;
            saidLately.put(line, now);
            saidLately.values().removeIf(when -> now - when > 60_000);
        }
        sayLine(line, false);
    }
    private final java.util.Map<String, Long> saidLately = new java.util.HashMap<>();

    // ── a question said aloud (준: "운전하니까 안보이지 전방주시해야되는데", "폰화면을 못보자나") ─────────────
    /** The device's own voice for questions only: answers stay in the bubble, silent, as the mode is meant. */
    private android.speech.tts.TextToSpeech asker;
    private volatile boolean askerReady;
    private String askerPending;
    /**
     * Until this uptime the microphone hears the question's own voice: nothing heard then is a command. Set when the voice really
     * starts (onStart), not when it is asked for: 0.4.714 hushed from the asking, the engine not ready yet, and a "응" said at once
     * was dropped for seconds.
     */
    private volatile long hushUntil;
    /** The question last said aloud (as said) and when: heard back alone, a while after its voice ended, it is no command. */
    private volatile String questionSaid = "";
    private volatile long questionAt;
    private volatile String askerSaying = "";
    private android.media.AudioFocusRequest askerFocus;
    private static final android.media.AudioAttributes GUIDANCE = new android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build();
    /**
     * Says the question as navigation guidance does (the music ducks for it), and hushes the microphone while it speaks: its
     * Sulafat clip when one is saved (AskClips, 준: "디시전 되묻는 프리셋 음성은 Sulafat … 녹음해줘"), else the phone's voice this
     * once, the clip made in the background for the next time.
     */
    private void sayAloud(String line) {
        String words = VoiceControl.spoken(line);
        if (words.isEmpty()) return;
        main.post(() -> {
            if (!running || textSession != 0) return;
            stopClip(); askerPending = null; live().stop();
            java.io.File clip = AskClips.saved(this, store, words);
            if (clip != null && playClip(clip, words)) return;
            AskClips.want(this, store, words);
            // Not saved yet: Gemini 4 Live says it (VoiceControlVoice), the phone's voice only when Live cannot.
            if (live().say(words, false, true)) { quietPhone(); return; }
            phoneVoice(words);
        });
    }
    /**
     * 음성조작's Live voice (VoiceControlVoice): made on first use (main thread). Its sound hushes the microphone as the phone's
     * voice does; what it cannot say, the phone's voice says.
     */
    private VoiceControlVoice live() {
        if (live == null) live = new VoiceControlVoice(this, store, new VoiceControlVoice.Listener() {
            @Override public void started(String words, boolean brief) {
                askerSaying = words; questionSaid = words; questionAt = SystemClock.uptimeMillis(); briefing = brief;
                // Until it ends (ended): how long Live takes to say it is not known beforehand.
                hushUntil = SystemClock.uptimeMillis() + LIVE_HUSH_MS;
                LiveAvatarBus.speaking(words, 0);
            }
            @Override public void ended(String words) { briefing = false; hushUntil = SystemClock.uptimeMillis() + 400; LiveAvatarBus.quiet(); }
            @Override public void fellBack(String words, boolean brief, boolean question, String why) {
                hushUntil = 0;
                if (!running || textSession != 0) return;
                if (question) phoneVoice(words); else phoneLine(words, brief);
            }
        });
        return live;
    }
    private VoiceControlVoice live;
    /** The microphone is hushed this long at most while a Live line sounds (its end brings it back at once). */
    private static final long LIVE_HUSH_MS = 180_000;
    /** The phone's voice stops (a question goes to Live and cuts what it was saying). */
    private void quietPhone() {
        queued.clear(); sayings.clear(); askerPending = null;
        if (asker != null) try { asker.stop(); } catch (RuntimeException ignored) {}
    }
    /**
     * A line said aloud that is no question (a hand-over's 알아볼게요, its briefing, why it failed: VoiceBrief), in the phone's
     * voice as guidance after anything already being said; brief: the briefing (a bare 그만 stops it). Its echo is no command.
     */
    private void sayLine(String line, boolean brief) {
        if (textSession != 0) return;
        String words = brief ? line : VoiceControl.spoken(line);
        if (words == null || words.isBlank()) return;
        voicedAt = SystemClock.uptimeMillis();
        main.post(() -> {
            if (!running || textSession != 0) return;
            if (live().say(words, brief, false)) return;
            phoneLine(words, brief);
        });
    }
    /** A line in the phone's voice, after what it is saying (main thread). */
    private void phoneLine(String words, boolean brief) {
        String id = (brief ? BRIEF_ID : LINE_ID) + (++lines);
        sayings.put(id, words);
        if (asker != null && askerReady) { speakNow(words, id); return; }
        queued.add(id);
        phoneVoice(null);
    }
    private static final String QUESTION_ID = "voice-control-question", LINE_ID = "voice-control-line-", BRIEF_ID = "voice-control-brief-";
    private int lines;
    /** What each utterance of the phone's voice says, by its id (lines wait their turn: QUEUE_ADD). */
    private final java.util.Map<String, String> sayings = new java.util.concurrent.ConcurrentHashMap<>();
    /** Lines asked for before the voice engine was ready (main thread). */
    private final List<String> queued = new ArrayList<>();
    /** A briefing is being read now: a bare 그만 stops it (VoiceBrief.stops). */
    private volatile boolean briefing;
    /** Stops what the phone's voice says now and after (main thread): the microphone listens again at once. */
    private void hush() {
        briefing = false; queued.clear(); sayings.clear();
        if (asker != null) try { asker.stop(); } catch (RuntimeException ignored) {}
        if (live != null) live.stop();
        stopClip(); hushUntil = SystemClock.uptimeMillis() + 300; letFocusGo();
    }
    /** The phone's own voice for the question (main thread); null: only the engine started (lines are queued). */
    private void phoneVoice(String words) {
        if (words != null && asker != null && askerReady) { speakNow(words); return; }
        if (words != null) askerPending = words;
        if (asker != null) return;
        asker = new android.speech.tts.TextToSpeech(getApplicationContext(), status -> main.post(() -> {
            askerReady = status == android.speech.tts.TextToSpeech.SUCCESS && asker != null;
            if (!askerReady) { hushUntil = 0; store.phoneLog("  · 음성조작 · 질문을 소리로 말하지 못했어요 (휴대폰 음성 엔진)"); return; }
            asker.setLanguage(java.util.Locale.KOREAN); asker.setAudioAttributes(GUIDANCE);
            asker.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override public void onStart(String id) { main.post(() -> {
                    String w = id == null ? null : sayings.get(id);
                    if (w != null) { askerSaying = w; questionSaid = w; questionAt = SystemClock.uptimeMillis(); if (askerFocus == null) focusFor(); }
                    briefing = id != null && id.startsWith(BRIEF_ID);
                    hushUntil = SystemClock.uptimeMillis() + VoiceControl.speakingMs(askerSaying);
                    LiveAvatarBus.speaking(askerSaying, VoiceControl.speakingMs(askerSaying));
                }); }
                @Override public void onDone(String id) { main.post(() -> { if (id != null) sayings.remove(id); briefing = false; hushUntil = SystemClock.uptimeMillis() + 400; if (sayings.isEmpty()) { letFocusGo(); LiveAvatarBus.quiet(); } }); }
                @Override public void onError(String id) { main.post(() -> { if (id != null) sayings.remove(id); briefing = false; hushUntil = 0; if (sayings.isEmpty()) { letFocusGo(); LiveAvatarBus.quiet(); } }); }
            });
            String next = askerPending; askerPending = null;
            if (next != null && running) speakNow(next);
            for (String id : new ArrayList<>(queued)) { String w = sayings.get(id); if (w != null && running) speakNow(w, id); }
            queued.clear();
        }));
    }
    // ── the question's saved Sulafat clip ─────────────────────────────────────────────
    private android.media.MediaPlayer clipPlayer;
    /** Plays a saved clip as the guidance voice; false when it cannot even start (then the phone's voice says it). */
    private boolean playClip(java.io.File clip, String words) {
        android.media.MediaPlayer p = new android.media.MediaPlayer();
        try {
            p.setAudioAttributes(GUIDANCE);
            p.setDataSource(clip.getPath());
            p.setOnPreparedListener(mp -> {
                if (clipPlayer != mp || !running) return;
                if (asker != null) try { asker.stop(); } catch (RuntimeException ignored) {}
                if (live != null) live.stop();
                focusFor();
                askerSaying = words;
                mp.start();
                int ms = mp.getDuration();
                hushUntil = SystemClock.uptimeMillis() + (ms > 0 ? ms + 300 : VoiceControl.speakingMs(words));
                LiveAvatarBus.speaking(words, ms > 0 ? ms : VoiceControl.speakingMs(words));
                store.phoneLog("  · 음성조작 · 질문을 소리로 (" + dev.jun.gyeot.core.AskVoice.VOICE + ") · " + words);
                AskClips.played(this, words);
            });
            p.setOnCompletionListener(mp -> { if (clipPlayer != mp) return; hushUntil = SystemClock.uptimeMillis() + 400; stopClip(); letFocusGo(); LiveAvatarBus.quiet(); });
            p.setOnErrorListener((mp, what, extra) -> {
                if (clipPlayer != mp) return true;
                hushUntil = 0; stopClip(); letFocusGo(); LiveAvatarBus.quiet();
                store.phoneLog("  · 음성조작 · 저장한 질문 음성이 재생되지 않아 휴대폰 음성으로 · " + what + "/" + extra);
                AskClips.broken(this, store, words);
                if (running) phoneVoice(words);
                return true;
            });
            clipPlayer = p;
            p.prepareAsync();
            return true;
        } catch (Exception unplayable) {
            if (clipPlayer == p) clipPlayer = null;
            try { p.release(); } catch (RuntimeException ignored) {}
            AskClips.broken(this, store, words);
            return false;
        }
    }
    private void stopClip() {
        android.media.MediaPlayer p = clipPlayer; clipPlayer = null;
        if (p != null) try { p.release(); } catch (RuntimeException ignored) {}
    }
    /** The saved clip playing now (tests). */
    android.media.MediaPlayer clipPlayer() { return clipPlayer; }
    private void speakNow(String words) {
        focusFor();
        askerSaying = words;
        asker.speak(words, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, QUESTION_ID);
        store.phoneLog("  · 음성조작 · 질문을 소리로 · " + words);
    }
    /** A line after what is being said (QUEUE_ADD): a briefing is not cut by the 알아볼게요 of the next hand-over. */
    private void speakNow(String words, String id) {
        if (askerFocus == null) focusFor();
        boolean brief = id.startsWith(BRIEF_ID);
        if (asker.speak(words, android.speech.tts.TextToSpeech.QUEUE_ADD, null, id) != android.speech.tts.TextToSpeech.SUCCESS) {
            sayings.remove(id); store.phoneLog("  · 음성조작 · " + (brief ? "브리핑" : "답") + "을 소리로 말하지 못했어요 (휴대폰 음성 엔진)"); return;
        }
        store.phoneLog("  · 음성조작 · " + (brief ? "브리핑을" : "답을") + " 소리로 · " + VoiceBrief.shown(words));
    }
    /** The music ducks while the question speaks (as for navigation guidance). */
    private void focusFor() {
        letFocusGo();
        android.media.AudioManager audio = getSystemService(android.media.AudioManager.class);
        if (audio != null) {
            askerFocus = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(GUIDANCE).build();
            try { audio.requestAudioFocus(askerFocus); } catch (RuntimeException refused) { askerFocus = null; }
        }
    }
    private void letFocusGo() {
        android.media.AudioManager audio = getSystemService(android.media.AudioManager.class);
        android.media.AudioFocusRequest f = askerFocus; askerFocus = null;
        if (audio != null && f != null) try { audio.abandonAudioFocusRequest(f); } catch (RuntimeException ignored) {}
    }
    private void closeAsker() {
        android.speech.tts.TextToSpeech t = asker; asker = null; askerReady = false; askerPending = null; hushUntil = 0;
        briefing = false; queued.clear(); sayings.clear();
        stopClip(); letFocusGo();
        VoiceControlVoice v = live; live = null;
        if (v != null) v.close();
        if (t != null) try { t.stop(); t.shutdown(); } catch (RuntimeException ignored) {}
    }
    /** The mode's notification with this line (the bubble could not show it). */
    private void told(String line) {
        try { getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(line)); } catch (RuntimeException refused) {}
    }
    /** On the lock screen the bubble stays away (as the handle does); what was done is in the notification. */
    private boolean locked() {
        android.app.KeyguardManager k = getSystemService(android.app.KeyguardManager.class);
        return k != null && k.isKeyguardLocked();
    }
    /** The microphone held by another app (true) or back: the bubble keeps 마이크 막힘 until it is back. */
    private volatile boolean micBlocked;
    private void blocked(boolean on) {
        micBlocked = on;
        if (on) staged(VoiceSteps.Stage.BLOCKED);
        main.post(() -> { if (bubble != null && running && textSession == 0) bubble.blocked(on); });
    }
    /** Whether the mode now says it cannot hear (tests read it). */
    boolean micBlocked() { return micBlocked; }
    /** Hearing: 듣는 중 lit (the words heard, lyrics and radio too, are never shown; an answer showing stays). */
    private void hearing() { stage(VoiceSteps.Stage.HEARING, ""); }
    private void rest() { staged(micBlocked ? VoiceSteps.Stage.BLOCKED : VoiceSteps.Stage.LISTENING); main.post(() -> { if (bubble != null && running && textSession == 0) bubble.rest(); }); }
    /** The bubble shows the utterance's stage (받아쓰는 중, 생각 중 with the AI's name, 하는 중); any thread. */
    private void stage(VoiceSteps.Stage stage, String who) {
        staged(stage);
        main.post(() -> { if (bubble != null && running && textSession == 0 && !locked() && !menuOpen) { place(bubble); bubble.show(); bubble.stage(stage, who); } });
    }
    /** The live level for the bubble's bars (the microphone's thread). */
    private void level(double db) { VoiceControlBubble b = bubble; if (b != null) b.level(db); }
    private static void staged(VoiceSteps.Stage stage) {
        LiveAvatarBus.voiceStage(stage.name());
        synchronized (stages) { if (stages.isEmpty() || stages.get(stages.size() - 1) != stage) stages.add(stage); while (stages.size() > 24) stages.remove(0); }
    }

    // ── one utterance ────────────────────────────────────────────────────────────

    /**
     * An utterance's times begin when its gate opened and are carried with its words (each hearing keeps its own: the next
     * utterance may open before the last one's words came, and must neither take nor lose those times).
     */
    private static VoiceSteps.Timing began() { return new VoiceSteps.Timing(clock.getAsLong()); }
    private static VoiceSteps.Timing ended(VoiceSteps.Timing t) { if (t == null) t = new VoiceSteps.Timing(); if (t.closed < 0) t.closed = clock.getAsLong(); return t; }
    /** The words of one utterance (any thread): in order, off the main thread. */
    /** The newest phone job or macro that runs now (BuddyJobs.PHONE, WEB: what acts on the screen or a page for 준), or null. */
    private static dev.jun.gyeot.core.BuddyJobs.Job acting() {
        dev.jun.gyeot.core.BuddyJobs.Job out = null;
        for (dev.jun.gyeot.core.BuddyJobs.Job j : dev.jun.gyeot.core.BuddyJobs.running())
            if (dev.jun.gyeot.core.BuddyJobs.PHONE.equals(j.kind) || dev.jun.gyeot.core.BuddyJobs.WEB.equals(j.kind)) out = j;
        return out;
    }
    private void heard(String words) { heard(words, null); }
    private void heard(String words, VoiceSteps.Timing timing) { heard(words, timing, null); }
    /** voice: the check of who said it (내 목소리만 듣기), running beside the recognizer; null when it is not checked. */
    private void heard(String words, VoiceSteps.Timing timing, java.util.concurrent.Future<VoiceCheck> voice) {
        long mine = epoch;
        boolean nav = navSpeaking || SystemClock.uptimeMillis() - navSpokeAt < 1500;
        VoiceSteps.Timing t = timing;
        if (t == null) { t = new VoiceSteps.Timing(); t.closed = clock.getAsLong(); }
        t.words = clock.getAsLong();
        enqueue(words, nav, mine, t, voice);
    }

    private void enqueue(String words, boolean nav, long mine, VoiceSteps.Timing t, java.util.concurrent.Future<VoiceCheck> voice) {
        long began = t.speech >= 0 ? t.speech : t.closed;
        long screenAtEnqueue = screenSession;
        work.execute(() -> {
            if (mine != epoch || screenAtEnqueue != screenSession || (t.typed ? !typedSessionActive(t)
                    : commandEditor != null || began <= voiceResumedAt)) {
                if (voice != null) voice.cancel(false);
                return;
            }
            try { decide(words, nav, mine, t, voice); }
            catch (RuntimeException broken) { failed("처리하지 못했어요 · " + broken.getClass().getSimpleName(), ""); }
        });
    }
    private boolean typedSessionActive(VoiceSteps.Timing t) {
        return t.screenSession == screenSession && canType();
    }

    private void decide(String raw, boolean nav, long mine) { decide(raw, nav, mine, new VoiceSteps.Timing()); }
    private void decide(String raw, boolean nav, long mine, VoiceSteps.Timing t) { decide(raw, nav, mine, t, null); }
    private void decide(String raw, boolean nav, long mine, VoiceSteps.Timing t, java.util.concurrent.Future<VoiceCheck> voice) {
        // A briefing read aloud (VoiceBrief): a bare 그만 · 됐어 · 멈춰 stops it; anything else heard meanwhile is its own voice.
        if (SystemClock.uptimeMillis() < hushUntil && briefing && VoiceBrief.stops(raw, askerSaying)) {
            remember(raw.strip(), "브리핑 멈춤"); store.phoneLog("  · 음성조작 · 브리핑 멈춤 · " + raw.strip());
            main.post(this::hush); show("멈췄어요 · 나머지는 메인 대화에 있어요", ""); return;
        }
        // The question's own voice (sayAloud) is no command; an answer glued after it keeps only what follows.
        if (!t.typed && SystemClock.uptimeMillis() < hushUntil) { remember(raw == null ? "" : raw, "무시함(질문을 말하는 중)"); rest(); return; }
        if (!t.typed && (waiting != null || !modelsAsked.isEmpty()) && raw != null) raw = VoiceControl.withoutOwnQuestion(raw);
        // The question's voice heard back after it ended (the gate closes and the words come a second later), cut where the
        // recognizer split it ("…할 게"): no command, and the question still waits.
        if (!t.typed && raw != null && SystemClock.uptimeMillis() - questionAt < CONFIRM_MS && VoiceControl.ownEcho(raw, questionSaid)) { remember(raw, "무시함(질문 소리)"); store.phoneLog("  · 음성조작 · 질문 소리라 무시함 · " + raw); rest(); return; }
        String heardWords = t.typed ? raw.strip() : VoiceControl.clean(raw);
        // "응" · "네" · "예" alone is one letter, dropped as a recognizer's noise otherwise: while a question waits ("…‘응’ 하면
        // 할게요") it is that question's yes, in a quiet car only (VoiceWords.loneYes: nothing plays, the navigation voice was not
        // speaking; on music the recognizers write "네." and "예~" by themselves, and there the question asks for ‘응 해 줘’).
        Held asked = waiting;
        if (heardWords.isEmpty() && asked != null && raw != null && SystemClock.uptimeMillis() - asked.since() < CONFIRM_MS && VoiceWords.loneYes(raw, playingNow(), nav)) heardWords = raw.strip();
        if (heardWords.isEmpty()) { rest(); return; }
        // 내 목소리만 듣기: someone else's voice (a passenger, the radio, a song, the question's own voice) is dropped here, quietly,
        // before anything reads the words; a lone "응", no model or no enrolled voice goes on as before.
        long panelSession = textSession, screenBeforeCheck = screenSession;
        if (!ownerSpoke(voice, panelSession == 0 ? heardWords : "", nav)) {
            if (panelSession == 0) remember(heardWords, "무시함(내 목소리 아님)");
            rest(); return;
        }
        if (panelSession != textSession || screenBeforeCheck != screenSession || mine != epoch) return;
        if (panelSession == 0) store.phoneLog(t.typed ? "  · 음성조작 글 입력 · " + excerpt(heardWords) : "  · 음성조작 들림 · " + heardWords);
        // The navigation app's own sentences cut off (the microphone caught "경로 안내를 시작합니다." and the recognizer glued 준's
        // "내비게이션 종료해 줘." to it: the whole was dropped). All of it the navigation's: nothing, and a question waiting for a
        // yes still waits.
        String unprompted = t.typed ? heardWords : VoiceWords.withoutPrompts(heardWords);
        if (unprompted.isEmpty()) { if (panelSession == 0) remember(heardWords, "무시함(길안내 음성)"); rest(); return; }
        // 확인 대기 중인 폰 작업, 앱 바로가기, 화면 조작, 모델 판단보다 먼저 분기한다.
        VoiceTextAnswer.Command textCommand = VoiceTextAnswer.command(unprompted);
        if (panelSession != 0 || textCommand == VoiceTextAnswer.Command.OPEN) {
            if (!t.typed && !ownerSure && (nav || playingNow()) && textCommand != VoiceTextAnswer.Command.STOP && textCommand != VoiceTextAnswer.Command.CANCEL) { rest(); return; }
            if (panelSession != 0) {
                main.post(() -> textWords(mine, panelSession, textCommand, unprompted));
            } else {
                FrontAgent.onMain(() -> {
                    if (running && epoch == mine && screenSession == screenBeforeCheck && textSession == 0) openTextPanel();
                    return true;
                });
            }
            rest(); return;
        }
        // A chart's words misheard (준: "일봉으로 바꿔줘를 일본으로 바꿔줘;;;", TradingView in front): read again as the chart's
        // before anything decides (core/ChartWords; Gemini Transcribe Live takes no phrase hints).
        String words = t.typed ? unprompted : chartWords(unprompted);
        // An act waiting for a yes: a contact act or a phone job while a song played, or the phone's own read-back.
        Held held = waiting;
        if (held != null) {
            waiting = null;
            boolean due = SystemClock.uptimeMillis() - held.since() < CONFIRM_MS;
            if (due && dev.jun.gyeot.core.DeviceActions.affirmative(words)) {
                // Answered: no longer a question for a repeat to answer (0.4.714 kept it 12 s, and a song's "이제 끝내자" right
                // after 준's "응" was taken as the same command said again: the guidance ended with no question).
                lastAsked = null;
                t.how = "응";
                t.decisionId = held.act().optString("_decisionId");
                if ("tap".equals(held.act().optString("tool"))) tap(held.act(), held.words(), mine, t);
                else act(held.act(), held.readBack() ? words : held.words(), "", mine, t, held.owner());
                return;
            }
            if (due && words.matches("^(아니|아냐|아니야|하지 ?마|됐어|취소|그만)\\S*$")) { lastAsked = null; show("안 할게요", ""); remember(words, "취소함"); return; }
        }
        // "… 중 어느 거요?" was asked (준: "지피티 6.1테라로 바꿔달라 아무리말해도 같은 메세지가 떠"): "테라", "솔", "첫 번째" alone
        // is the answer for a little while, with no 바꿔 (before, a name alone was no model change and went to the AI).
        List<SpokenModels.Offer> choices = modelsAsked;
        if (choices.size() > 1 && SystemClock.uptimeMillis() - modelsAskedAt < CONFIRM_MS + 3_000) {
            SpokenModels.Result picked = SpokenModels.pick(words, choices);
            if (picked.kind() == SpokenModels.Kind.CHANGED) { t.how = FAST; setModel(words, picked); return; }
        }
        // A phone job or a macro acting on the screen now: "멈춰", "잠깐", "그만", "취소" stop it first (Gemini 4 Neon's review:
        // barge-in). Before, "그만" ended the mode while the job went on, and "멈춰" went to the AI as the music's pause. A second
        // "그만" with nothing running ends the mode as always.
        dev.jun.gyeot.core.BuddyJobs.Job acting = acting();
        if (acting != null && VoiceWords.stopsJob(words)) {
            t.how = FAST;
            boolean stopped = dev.jun.gyeot.core.BuddyJobs.stop(acting.id);
            remember(words, stopped ? "작업 멈춤: " + acting.label : "무시함(작업이 벌써 끝남)");
            store.phoneLog("  · 음성조작 · " + (stopped ? "하던 작업 멈춤 · " + acting.label : "멈출 작업이 벌써 끝남"));
            t.done = clock.getAsLong(); timed(t);
            show(stopped ? "하던 작업 멈췄어요" : "작업은 벌써 끝났어요", "");
            return;
        }
        // The screen of this app in front that has its own AI (FrontAgent: the AI 브라우저, 작업창, 영상 대화, 선생님 …) takes what
        // is for it (준: "Ai브라우저 화면을 띄운상태인데 음성조작으로 브라우저 자유자재 조작이 안돼"): "멈춰" stops its AI first, and
        // the AI 브라우저's short orders said whole (새 탭, 탭 닫기, 새로고침, 뒤로, 아래로) are done there at once.
        FrontAgent.Entry seen = FrontAgent.now();
        FrontAgent.Entry front = seen == null || seen.main ? null : seen;
        this.front = front;
        if (t.typed && VoiceDecision.needsPlan(words)) {
            judgeCommand(words, false, false, navigating(), mine, t);
            return;
        }
        if (front != null && VoiceWords.stopsJob(words) && FrontAgent.onMain(front::busy)) {
            t.how = FAST;
            FrontAgent.onMain(() -> { front.stop(); return true; });
            remember(words, "작업 멈춤: " + front.name);
            store.phoneLog("  · 음성조작 · " + front.name + "의 AI 작업 멈춤");
            t.done = clock.getAsLong(); timed(t);
            show(front.name + " 작업 멈췄어요", "");
            return;
        }
        // The words as heard for the browser's short orders; a fragment joined below (SelfControl.joinFragment) is the phone's own reading.
        final String quickWords = words;
        if (front != null && front.drives && (t.typed || !playingNow() || ownerSure) && FrontAgent.onMain(() -> front.quick(quickWords))) {
            t.how = FAST; t.done = clock.getAsLong(); timed(t);
            remember(words, "한 일: " + front.name + " · " + words);
            store.phoneLog("  · 음성조작 · " + front.name + "에서 바로 함 · " + words);
            rest();
            return;
        }
        // A place of the screen of this app in front, named whole (core/ScreenPlaces, FrontAgent.places): "추천 보여줘", "추천 탭
        //보여 줘" over 메타 레이더 (2026-12-08 18:33: both went to a phone job, refused on this app, and the refusal was said aloud).
        if (t.typed || !playingNow() || ownerSure) {
            String place = FrontAgent.openPlace(words);
            if (!place.isEmpty()) {
                t.how = FAST; t.done = clock.getAsLong(); timed(t);
                remember(words, "한 일: " + place);
                store.phoneLog("  · 음성조작 · 화면에서 바로 엶 · " + place);
                show(place + " 열었어요", "");
                return;
            }
        }
        // What the phone decides by itself, with no AI request (core/VoiceWords.local, in its order): the mode's model menu
        // ("모델 변경 메뉴 띄워줘"), the mode's own words (a bare 종료 is not the mode's while guidance or music runs), a model named,
        // the end of road guidance, the fast commands (다음 곡, 홈 화면 가 줘, 가로 모드로 …), "<자주 가는 곳>(으)로 가자", and
        // "<앱> 열어 줘 · 들어가 줘" naming one installed app (by its label, or how it sounds: "룰리앱" for 루리웹).
        boolean playing = !t.typed && playingNow(), navigating = navigating();
        java.util.List<dev.jun.gyeot.core.SavedPlaces.Saved> places;
        try { places = store.savedPlaces(); } catch (RuntimeException unreadable) { places = List.of(); }
        List<String> recentIgnored = ignoredLately();
        String joined = t.typed ? "" : dev.jun.gyeot.core.SelfControl.joinFragment(words, recentIgnored);
        if (!joined.isEmpty()) {
            store.phoneLog("  · 음성조작 · 직전 말과 이어 붙임 · ‘" + joined + "’");
            words = joined;
        }
        if (!nav && (!playing || ownerSure) && VoiceWords.chromeNewTab(words)) {
            String request="크롬 앱에서 새 탭을 열어 줘";
            store.phoneLog("  · 음성조작 · Chrome 새 탭 요청으로 읽음");
            t.how=FAST;
            if ("com.android.chrome".equals(PhoneService.frontApp()) && pressLabel(request,"새 탭",mine,t,"com.android.chrome")) return;
            decided(obj("act","do","tool","phone_job","app","Chrome","request",request),"",request,"",t,mine);
            return;
        }
        VoiceWords.Local local = VoiceWords.local(words, nav, playing, navigating, places, (name, exact) -> BuddyActs.oneApp(this, name, exact), recentIgnored, HomeActivity.lpInFront(), ownerSure || t.typed);
        // Right after 최소 너비 was changed, "어 조금 더 줄여줘" or a name heard wrong ("화면 채선업이 조금 줄여") is its, not the volume's
        // (2026-12-08 21:40: 소리 줄이기 32%, 밝기, then phone jobs that stopped in 설정).
        if (!"do".equals(local.kind()) && widthAt > 0 && clock.getAsLong() - widthAt < WIDTH_AGAIN_MS) {
            dev.jun.gyeot.core.SmallestWidth.Ask again = dev.jun.gyeot.core.SmallestWidth.again(words);
            if (again != null) {
                store.phoneLog("  · 음성조작 · 방금 최소 너비를 바꿔서 최소 너비로 읽음 · " + words);
                local = new VoiceWords.Local("do", dev.jun.gyeot.core.Jsons.obj("tool", "screen_width", "how", again.how(), "value", again.value()), "");
            }
        }
        switch (local.kind()) {
            case "menu" -> { t.how = FAST; remember(words, "모델 메뉴를 엶"); t.done = clock.getAsLong(); timed(t); main.post(this::openModelMenu); rest(); return; }
            case "command:STOP" -> { main.post(() -> end("음성조작을 껐어요", "말로 끔")); return; }
            case "command:TO_VOICE" -> { switchToVoice(mine, "음성 대화로 바꿈"); return; }
            case "command:TO_CONTROL" -> { show("지금 음성조작 모드예요", ""); return; }
            case "model" -> { changeModel(words); return; }
            case "do" -> {
                // "AI 타임스 사이트 들어가 줘" with the AI 브라우저 in front: its AI finds the site and goes in, in the tab shown.
                if (front != null && front.drives && (("search".equals(local.act().optString("tool"))) || "open_url".equals(local.act().optString("tool")) && !local.act().optString("site").isEmpty() && local.act().optString("browser").isEmpty())) {
                    // A site the browser goes to by itself (BrowserSpoken.go) is gone to at once; the rest is its AI's.
                    final String said = words;
                    if (FrontAgent.onMain(() -> front.quick(said))) {
                        t.how = FAST; t.done = clock.getAsLong(); timed(t);
                        remember(words, "한 일: " + front.name + " · " + words);
                        store.phoneLog("  · 음성조작 · " + front.name + "에서 바로 함 · " + words);
                        rest(); return;
                    }
                    toFront(front, words, "", t, playing); return;
                }
                t.how = FAST; act(local.act(), words, local.say(), mine, t); return;
            }
            case "ask" -> { t.how = FAST; ask(local.act(), words, "", t, playing); return; }
            default -> {}
        }
        // "최신 영상 틀어 줘" soon after a channel was opened by voice (2026-12-06 11:33: two phone jobs, the second the same ask):
        // that channel's newest video, with no AI.
        if (VoiceWords.latestSaid(words) && BuddyActs.channelLately() != null) { t.how = FAST; act(obj("act", "do", "tool", "youtube_latest"), words, "", mine, t); return; }
        // 내 목소리면 바로 (core/OwnerReach): "엄마한테 전화해 줘", "엄마한테 카톡으로 곧 도착 보내 줘" said whole in 준's checked voice are
        // done with no AI and no question: the call placed, the 카톡 sent in 엄마's room by the phone agent.
        if (ownerReach() && ownerSure) {
            JSONObject reach = OwnerReach.fast(words);
            if (reach != null && OwnerReach.direct(reach, playing, words, true)) { t.how = FAST; act(reach, words, "", mine, t, true); return; }
        }
        // A place named alone right after this mode started guidance is where to go instead (a misheard destination corrected:
        // "충주보다 아울렛 테슬라 충전소" 10 s after guidance to "진주보다 원래 테슬라 충전소" was ignored, 디시전 58%).
        long navAt = navigatedAt;
        String instead = VoiceWords.rerouted(words, navigatedTo, navAt < 0 ? -1 : clock.getAsLong() - navAt, playing, ownerSure);
        if (!instead.isEmpty()) {
            store.phoneLog("  · 음성조작 · 방금 시작한 길안내를 고쳐 말함 · ‘" + navigatedTo + "’ → ‘" + instead + "’");
            t.how = FAST; act(dev.jun.gyeot.core.Jsons.obj("tool", "navigate", "destination", instead), words, "", mine, t); return;
        }
        if ((front == null || !front.drives) && pressSaid(words, mine, t)) return;
        if ((front == null || !front.drives) && openOnScreen(words, mine, t)) return;
        // An order on the screen of the app in front, or of an installed app the words name ("이더리움 차트 보여줘" over TradingView,
        // "트레이딩뷰 차트 켜줘"): a phone job there at once (2026-12-08 18:31–18:32: 디시전 phone_job 51% and 48%, then 10 s of
        // Nemotron Ultra each, and the second only opened the app again). Over music only in 준's checked voice (a lyric's order).
        if (seen == null && (!playing || ownerSure) && (VoiceWords.screenOrder(words) || VoiceWords.screenShow(words)) && VoiceWords.pressSaid(words).isEmpty()) {
            JSONObject job = onScreen(words);
            if (job != null) {
                t.how = FAST;
                store.phoneLog("  · 음성조작 · 화면 조작이라 AI 없이 폰 작업으로 · " + (job.optString("app").isEmpty() ? dev.jun.gyeot.core.Brand.NAME : job.optString("app")));
                decided(job, "", words, "", t, mine);
                return;
            }
        }
        if (!nav && !playing && held==null && front==null && joined.isEmpty()
                && words.matches("그럼\\s*열어\\s*(?:줘요?|주세요)[.!?]?") && acting==null) {
            t.how=FAST; t.done=clock.getAsLong(); timed(t);
            String question="어떤 앱이나 탭을 열까요?";
            remember(words,"대상이 없어 다시 물음"); store.phoneLog("  · 음성조작 · "+question); show(question,""); aloud(question); return;
        }
        judgeCommand(words, nav, playing, navigating, mine, t);
    }

    private void switchToVoice(long mine, String reason) {
        main.post(() -> {
            if (!running || mine != epoch) return;
            show("음성 대화로 바꿀게요", "");
            end(null, reason);
            switchTo(this, QuickVoiceActivity.VOICE);
        });
    }

    private void judgeCommand(String words, boolean nav, boolean playing, boolean navigating, long mine, VoiceSteps.Timing t) {
        ScopedModels scope;
        try { scope = ScopedModels.voiceControl(store); } catch (Exception e) { failed(e.getMessage(), ""); return; }
        // The judge first (a Decisions judge, no LLM), the AI for the words it is not sure of; with no judge, the AI judges.
        dev.jun.gyeot.core.DecisionModels.Judge judge = judgeNow(store);
        String[] ai = ai(store, scope);
        String engine = ai[0], model = ai[1];
        if (judge == null) {
            // A judge chosen whose key is gone: the AI judges, and the log says where the key goes.
            dev.jun.gyeot.core.DecisionModels.Judge gone = dev.jun.gyeot.core.DecisionModels.byKey(judgeChosen(store));
            if (gone != null) store.phoneLog("  · 음성조작 · " + (WorkBook.OPENAI.equals(gone.engine()) ? "OpenAI API 키가 없어서 GPT 디시전을 못 써요 · 설정 → OpenAI API에서 키를 넣어 주세요"
                : dev.jun.gyeot.core.DecisionModels.LIQUID.equals(gone.engine()) ? "Liquid 키가 없어서 Liquid 디시전을 못 써요 · 설정 → AI 연결 → Liquid AI"
                : dev.jun.gyeot.core.DecisionModels.OPENROUTER.equals(gone.engine()) ? "OpenRouter 디시전을 못 써요 · " + (store.openrouter.rejected() ? store.openrouter.rejectedWhy() + " · 설정 → AI 연결 → OpenRouter에서 키를 다시 넣어 주세요" : store.openrouter.decisionsDown() ? store.openrouter.downWhy() : store.openrouter.connected() ? store.openrouterModels.pick().why() : "설정 → AI 연결 → OpenRouter에서 키를 넣어 주세요") : "Gemini 키가 없어서 Gemini 디시전을 못 써요 · 설정 → AI 연결 → Gemini")
                + (engine.isEmpty() ? "" : " · " + (aiAuto(store) ? "무료 AI가 판단" : shortName(engine, model) + "가 판단")));
        }
        if (engine.isEmpty() && judge == null) { failed(VoiceControl.NO_AI, ""); return; }
        String effort = engine.isEmpty() ? "" : scope.effort(engine, model);
        boolean liquid = judge != null && dev.jun.gyeot.core.DecisionModels.LIQUID.equals(judge.engine());
        boolean openrouter = judge != null && dev.jun.gyeot.core.DecisionModels.OPENROUTER.equals(judge.engine());
        // OpenRouter 디시전 chosen with a key OpenRouter refused: the AI judges, and the bubble says why under its name each time
        // (2026-12-09: "User not found." on every utterance, the bubble showing only GPT-6.1 Terra).
        String keyNote = judge == null && dev.jun.gyeot.core.DecisionModels.OPENROUTER.equals(judgeChosen(store)) ? openRouterNote(store) : "";
        String who = judge == null ? shortName(engine, model) + keyNote : liquid ? dev.jun.gyeot.core.LiquidDecisions.LABEL : openrouter ? dev.jun.gyeot.core.OpenRouterDecisions.LABEL : DECISION;
        stage(VoiceSteps.Stage.THINKING, who);
        String input = VoiceControl.input(moment(nav), words, t.typed);
        String answer;
        t.asked = clock.getAsLong(); t.how = who;
        try {
            if (judge != null) {
                answer = decision("adaptive".equals(judge.engine()) ? JUDGE_AUTO : liquid ? JUDGE_LIQUID : openrouter ? JUDGE_OPENROUTER : WorkBook.OPENAI.equals(judge.engine()) ? JUDGE_GPT : JUDGE_GEMINI, words, input, mine, t, navigating);
                if (answer == null) return;
                if (answer == UNSURE) {
                    // Decision was not sure (or did not answer): not silently nothing ("홈 화면 가줘" ignore 50%, "휴대폰 홈 화면
                    // 가줘" navigate 48%): the words go to the mode's AI (자동: a free or subscription one, NVIDIA first:
                    // VoiceControl.DECISION_BACKUP; never Gemini or a paid key by itself), through the same checks.
                    if (engine.isEmpty()) {
                        remember(words, "무시함(디시전 확신 없음)"); timed(t);
                        if (!playing) failed("확신이 없어서 안 했어요 · 다시 말해 주세요", DECISION); else rest();
                        return;
                    }
                    who = shortName(engine, model);
                    store.phoneLog("  · 음성조작 " + (liquid ? "Liquid " : openrouter ? "OpenRouter " : WorkBook.OPENAI.equals(judge.engine()) ? "GPT " : "") + "디시전 확신 없음 → " + who);
                    t.how = DECISION + "→" + who;
                    if (openrouter) who += openRouterNote(store);
                    stage(VoiceSteps.Stage.THINKING, who);
                    answer = llm(engine, model, effort, input, mine);
                }
            } else answer = llm(engine, model, effort, input, mine);
            t.answered = clock.getAsLong();
        } catch (java.util.concurrent.CancellationException stopped) { return; }
        catch (GroqWork.Cut cut) {
            // Cut at its tokens while it thought: said, never taken for "nothing to do" (the command would be lost silently).
            if (mine != epoch) return;
            t.answered = clock.getAsLong(); timed(t);
            failed(cut.getMessage(), who); remember(words, "판단이 잘림");
            return;
        }
        catch (Exception failed) {
            if (mine != epoch) return;
            t.answered = clock.getAsLong(); timed(t);
            failed(who + "가 답하지 못했어요 · " + friendly(failed, "연결을 확인해 주세요"), "");
            remember(words, "모델 오류");
            return;
        }
        if (mine != epoch || t.typed && !typedSessionActive(t)) return;
        VoiceControl.Decision d = VoiceControl.decide(answer);
        if (t.typed && d.kind() == VoiceControl.Kind.ASK && VoiceDecision.needsPlan(words)) {
            if (front != null) toFront(front, words, who, t, false);
            else hand(d, words, who, t, false);
            return;
        }
        if (t.typed && d.kind() == VoiceControl.Kind.DO && VoiceDecision.needsPlan(words)) {
            JSONObject whole = obj("act", "do", "tool", "phone_job", "request", words, "app", d.act().optString("app"));
            decided(whole, "", words, who, t, mine);
            return;
        }
        // A model's "stop" ends the mode only when the words name it, or nothing runs: "종료해 줘" during a drive is the guidance's.
        if (d.kind() == VoiceControl.Kind.STOP && (playing || navigating) && !VoiceControl.namesMode(words)) {
            if (navigating) ask(obj("tool", "navigate_end"), words, who, t, playing);
            else { remember(words, "무시함"); timed(t); rest(); }
            return;
        }
        final String by = who;
        switch (d.kind()) {
            case STOP -> main.post(() -> end("음성조작을 껐어요", "말로 끔 (" + by + ")"));
            case SWITCH -> {
                // Only words that ask for voice conversation leave the mode (준: "음성조작에서 갑자기 음성대화로 넘어가지 않게해줘"):
                // a model's or 디시전's "switch" on anything else (a lyric, a host's talk, a question) is nothing.
                if (VoiceControl.command(words, nav || playing || navigating, ownerSure || t.typed) != VoiceControl.Command.TO_VOICE) { remember(words, "무시함 · 음성 대화로 바꾸라는 말 아님"); store.phoneLog("  · 음성조작 · " + by + "가 음성 대화로 바꾸자고 했지만 그런 말이 아니라 그대로"); timed(t); rest(); }
                else { switchToVoice(mine, "음성 대화로 바꿈 (" + by + ")"); }
            }
            case IGNORE -> {
                remember(words, "무시함"); timed(t);
                if (t.typed) show("어떤 조작을 할지 조금 더 알려 주세요", ""); else rest();
            }
            case ASK -> {
                // An order on the screen in front handed to the main chat ("와치리스트 켜 줘, 트레이딩뷰에서", "… 눌러 줘"): the phone
                // agent does it on that app (VoiceWords.screenOrder), never an answer read aloud while nothing moves.
                FrontAgent.Entry here = front;
                // An answer to leave in the chat on the screen ("이거 답장 남겨 줘"): the main chat reads the screen's picture and writes
                // it, and it is sent after a spoken yes (hand, briefed); the phone agent alone would type a reply to a photo it cannot see.
                boolean reply = here == null && VoiceBrief.replyAsked(words);
                JSONObject job = reply || here != null && (here.drives && !VoiceControl.namesApp(words) || !here.drives && !VoiceWords.screenOrder(words)) ? null : onScreen(words);
                if (job == null && here != null) toFront(here, words, by, t, playing);
                else if (job == null && !reply && VoiceBrief.order(words)) order(words, by, t, mine);
                else if (job == null) hand(d, words, by, t, playing);
                else { store.phoneLog("  · 음성조작 · 화면 조작이라 메인 대화 대신 폰 작업으로 · " + job.optString("app")); decided(job, "", words, by, t, mine); }
            }
            case DO -> decided(d.act(), d.say(), words, by, t, mine);
        }
    }
    /**
     * An act a model or 디시전 chose. With the words: the end of guidance or of the app in front on words that say nothing of what
     * ("꺼 줘") is asked too. A key, the direction, full screen or a plain tap picked for words that do not ask for it: dropped,
     * never asked. A phone job that reaches no one, said as an order ("길찾기 버튼 눌러줘") or in 준's enrolled voice: done, even on music.
     */
    private void decided(JSONObject chosen, String say, String words, String by, VoiceSteps.Timing t, long mine) {
        boolean loud = !t.typed && playingNow();
        JSONObject meant = VoiceWords.meant(chosen, words);
        FrontAgent.Entry here = front;
        String meantTool = meant.optString("tool");
        if (here != null && here.drives && "open_app".equals(meantTool) && !dev.jun.gyeot.core.BrowserSpoken.switchTab(words).isEmpty()
                && FrontAgent.onMain(() -> here.quick(words))) {
            t.done = clock.getAsLong(); timed(t);
            remember(words, "한 일: " + here.name + " 탭 전환");
            store.phoneLog("  · 음성조작 · 외부 앱 대신 " + here.name + " 탭으로 전환 · " + words);
            rest(); return;
        }
        if ("phone_job".equals(meantTool) && dev.jun.gyeot.core.AppNavigation.namesOwnBrowser(words)) {
            order(words, by, t, mine); return;
        }
        if (here != null && "phone_job".equals(meantTool) && forFront(here, meant.optString("app"), words)) { toFront(here, words, by, t, loud); return; }
        // A call or a 카톡 to someone in 준's checked voice (바로 걸고 보내기): no question, the call placed (OwnerReach).
        boolean direct = ownerReach() && OwnerReach.direct(meant, loud, words, ownerSure);
        if (VoiceControl.dropped(meant, loud, words, ownerSure)) { remember(words, "무시함 · 시키는 말 없음"); timed(t); rest(); }
        else if (!direct && VoiceControl.confirmFirst(meant, loud, words, ownerSure)) ask(chosen, words, by, t, loud);
        else act(chosen, words, direct ? "" : say, mine, t, direct);
    }
    /** The screen of this app in front with its own AI for the utterance being decided (FrontAgent; null none or the main chat). */
    private volatile FrontAgent.Entry front;
    /** When this mode last started guidance and where to (VoiceWords.rerouted: a place named alone soon after is where instead). */
    private volatile long navigatedAt = -1;
    private volatile String navigatedTo = "";
    /**
     * A phone job a model chose that is the screen in front's (FrontAgent): on this app, or no app named, or, with the AI 브라우저
     * in front, any app but one the words call an app ("트레이딩뷰 앱 열어 줘" is the app; "트레이딩뷰 들어가 줘" there is the site).
     */
    private boolean forFront(FrontAgent.Entry here, String app, String words) {
        String a = app == null ? "" : app.strip();
        if (a.isEmpty() || a.equals(getPackageName()) || a.equals(MediaNow.label(this, getPackageName()))) return true;
        return here.drives && !VoiceControl.namesApp(words);
    }
    /**
     * The owner's words given to the screen of this app in front that has its own AI (FrontAgent), as if typed there and sent:
     * the AI 브라우저 works on the tab shown, a chat answers there. The screen shows it, so the bubble goes back to 듣는 중 and
     * nothing is said; a screen that could not take it is said aloud. While music plays, words that name no work are a lyric's
     * unless the voice was checked to be the owner's (as a hand-over).
     */
    private void toFront(FrontAgent.Entry here, String words, String who, VoiceSteps.Timing t, boolean playing) {
        if (VoiceBrief.dropped(words, playing, ownerSure)) { remember(words, "무시함 · 맡길 말 아님"); timed(t); rest(); return; }
        stage(VoiceSteps.Stage.DOING, who);
        boolean taken = FrontAgent.onMain(() -> here.take(words));
        t.done = clock.getAsLong(); timed(t);
        if (!taken) {
            remember(words, "못 함: " + here.name);
            store.phoneLog("  · 음성조작 · " + here.name + "에 보내지 못함 · " + words);
            failed(here.name + "에 보내지 못했어요 · 화면에서 직접 보내 주세요", "");
            return;
        }
        remember(words, "한 일: " + here.name + "에 보냄");
        store.phoneLog("  · 음성조작 · 앞 화면(" + here.name + ")의 AI에게 보냄 · " + words);
        rest();
    }
    /** When 최소 너비 was last tried (clock), -1 never; a follow-up within WIDTH_AGAIN_MS is its. */
    private volatile long widthAt = -1;
    static final long WIDTH_AGAIN_MS = 120_000;
    /**
     * The words as a phone job, when they are an order on a screen (VoiceWords.screenOrder): on the installed app they name, else
     * on the app in front when that is not this one or the home screen; null otherwise (the main chat's, as before).
     */
    private JSONObject onScreen(String words) {
        // "5080 컴퓨터 검색해 줘" with 쿠팡 in front (VoiceWords.searchSaid): a search in that app, not the web's read aloud.
        if (!VoiceWords.screenOrder(words) && !VoiceWords.screenShow(words) && VoiceWords.searchSaid(words).isEmpty()) return null;
        // An installed app named with the order ("트레이딩뷰 와치리스트 열어 줘" from the home screen): there, whatever is in front.
        for (String name : VoiceWords.appsNamed(words)) {
            String app = BuddyActs.installedApp(this, name);
            if (app != null) return obj("act", "do", "tool", "phone_job", "app", app, "request", jobRequest(words));
        }
        String front = PhoneService.frontApp();
        // A screen of this app in front (not its home screen): the job goes on there, with no app to open first (opening this app
        // is refused, and it is already in front). Its own questions, keys' sheets and 폰 조작·보안 are still never pressed (SelfGuard).
        if (front != null && front.equals(getPackageName()) && !HomeActivity.resumed)
            return obj("act", "do", "tool", "phone_job", "app", "", "request", dev.jun.gyeot.core.Brand.NAME + " 지금 화면에서 | " + jobRequest(words));
        if (front == null || front.isEmpty() || front.equals(getPackageName()) || front.startsWith("com.android.systemui") || homes().contains(front)) return null;
        return obj("act", "do", "tool", "phone_job", "app", MediaNow.label(this, front), "request", jobRequest(words));
    }
    /** A phone job's request: 준's words, and a chart's candle as the chart writes it (1D, 1W, 5m …) beside them. */
    static String jobRequest(String words) {
        String chart = dev.jun.gyeot.core.ChartWords.note(words), symbol = dev.jun.gyeot.core.ChartWords.symbolNote(words);
        String out = symbol.isEmpty() ? words : words + " · " + symbol;
        return chart.isEmpty() ? out : out + " · " + chart;
    }
    /**
     * An order no tool took: never the main chat's (준: "퍼레 대화창으로 넘어가는거 없애줘", "Ai 브라우저 여는거 여전히 안돼": "와치리스트
     * 들어가죠", "AI 브라우저에서 탭 하나 새로 띄우고 …", "AI 브라우저 틀어줘." were each answered in the main chat while nothing moved
     * on the phone, the last with "여기서는 AI 브라우저를 직접 열 수 없어요"). One naming the AI 브라우저 is given to the browser's own AI,
     * the screen opened (BrowserActivity.openSaying); any other is a phone job on the app it names, else the app in front.
     */
    private void order(String words, String by, VoiceSteps.Timing t, long mine) {
        if (dev.jun.gyeot.core.AppNavigation.namesOwnBrowser(words)) {
            stage(VoiceSteps.Stage.DOING, by);
            boolean opened = BrowserActivity.openSaying(this, words);
            t.done = clock.getAsLong(); timed(t);
            if (!opened) { remember(words, "못 함: AI 브라우저"); store.phoneLog("  · 음성조작 · AI 브라우저를 열지 못함 · " + words); failed("AI 브라우저를 열지 못했어요 · 앱에서 직접 열어 주세요", ""); return; }
            remember(words, "한 일: AI 브라우저에 보냄");
            store.phoneLog("  · 음성조작 · AI 브라우저 명령이라 메인 대화 대신 AI 브라우저의 AI에게 · " + words);
            rest();
            return;
        }
        String app = "";
        // The app named (…에서, …켜 줘), or the one the order begins with ("트레이딩뷰 열어서 일봉으로 바꿔줘": 2026-12-06 16:32 went
        // as a phone job of no app, "폰 작업 일 끝났어요").
        List<String> named = new ArrayList<>(VoiceWords.appsNamed(words)); named.addAll(VoiceWords.appsLed(words));
        for (String name : named) { String a = BuddyActs.installedApp(this, name); if (a != null) { app = a; break; } }
        if (app.isEmpty()) {
            String front = PhoneService.frontApp();
            if (front != null && !front.isEmpty() && !front.equals(getPackageName()) && !front.startsWith("com.android.systemui") && !homes().contains(front)) app = MediaNow.label(this, front);
        }
        store.phoneLog("  · 음성조작 · 명령이라 메인 대화 대신 폰 작업으로" + (app.isEmpty() ? "" : " · " + app));
        decided(obj("act", "do", "tool", "phone_job", "app", app, "request", jobRequest(words)), "", words, by, t, mine);
    }
    /** The words read again as a chart's when a chart or trading app is in front (core/ChartWords); as heard otherwise. */
    private String chartWords(String words) {
        if (!CHART_SOUNDS.matcher(words).find()) return words;
        String front = PhoneService.frontApp();
        if (front == null || front.isEmpty()) return words;
        String fixed = dev.jun.gyeot.core.ChartWords.fixed(words, dev.jun.gyeot.core.ChartWords.app(front, MediaNow.label(this, front)));
        String changed = dev.jun.gyeot.core.ChartWords.changed(words, fixed);
        if (!changed.isEmpty()) store.phoneLog("  · 음성조작 · 차트 앱(" + MediaNow.label(this, front) + ")이라 " + changed + "로 읽음");
        return fixed;
    }
    /** Only words with a sound like a candle's ask which app is in front. */
    private static final java.util.regex.Pattern CHART_SOUNDS = java.util.regex.Pattern.compile("[일주월]\\s?(?:본|봄|뽕)|원\\s?봉|분\\s?(?:본|봄|뽕)|시간\\s?(?:본|봄|뽕)");
    /**
     * What the recognizers lean toward now (core/VoiceControl.hints): the app in front by its name (not a home screen, this
     * app or the system's bars), a chart app's candle words, the saved places.
     */
    private List<String> sttHints() {
        String front = PhoneService.frontApp(), label = "";
        boolean chart = false;
        if (front != null && !front.isEmpty() && !front.equals(getPackageName()) && !front.equals("com.android.systemui") && !homeApps().contains(front)) {
            label = MediaNow.label(this, front);
            chart = dev.jun.gyeot.core.ChartWords.app(front, label);
            if (label.equals(front)) label = "";
        }
        List<String> places = new ArrayList<>();
        try { for (dev.jun.gyeot.core.SavedPlaces.Saved one : store.savedPlaces()) if (!one.words().isEmpty()) places.add(one.words().get(0)); } catch (RuntimeException unreadable) {}
        return VoiceControl.hints(label, chart, places);
    }
    /** The home screens, read once a run. */
    private volatile java.util.Set<String> homeApps;
    private java.util.Set<String> homeApps() { java.util.Set<String> h = homeApps; if (h == null) homeApps = h = homes(); return h; }
    /** The phone's home screens (their packages). */
    private java.util.Set<String> homes() { return homes(this); }
    static java.util.Set<String> homes(android.content.Context c) {
        java.util.Set<String> out = new java.util.HashSet<>();
        try { for (android.content.pm.ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) if (r.activityInfo != null) out.add(r.activityInfo.packageName); }
        catch (RuntimeException unreadable) { /* none known */ }
        return out;
    }
    /** How an utterance done with no AI is named in its times. */
    private static final String FAST = "빠른 길";
    /** Gemini 디시전 was not sure of its choice (or did not answer): the words go to the mode's free AI. */
    private static final String UNSURE = new String("unsure");
    /** An act held for a spoken yes, with its question in the bubble. */
    private void ask(JSONObject act, String words, String who, VoiceSteps.Timing t, boolean playing) {
        act = VoiceWords.meant(act, words);
        // The same command said again while its question waited: the yes (a lone 응 is not heard over the navigation voice).
        Held before = lastAsked;
        if (before != null && SystemClock.uptimeMillis() - before.since() < CONFIRM_MS && VoiceControl.sameAct(before.act(), act)) {
            lastAsked = null; waiting = null; t.how = "다시 말함"; act(act, words, "", epoch, t, before.owner() || ownerReach() && ownerSure); return;
        }
        if (!t.decisionId.isEmpty()) dev.jun.gyeot.core.Jsons.put(act, "_decisionId", t.decisionId);
        String question = VoiceControl.confirmQuestion(act, playing);
        waiting = new Held(act, words, false, SystemClock.uptimeMillis(), ownerReach() && ownerSure); lastAsked = waiting;
        remember(words, "물어봄: " + question);
        t.done = clock.getAsLong(); timed(t);
        question(question, who);
    }
    // ── 맡기기: a request no tool does, handed to the main chat and told aloud (core/VoiceBrief) ──────────
    /** Hand-overs whose answer has not been told yet (reply ids). */
    private final java.util.Set<Long> briefsDue = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Hand-overs asked to leave their answer in the chat on the screen (reply id → the app's name): sent after a spoken yes. */
    private final java.util.Map<Long, String> replyTo = new java.util.concurrent.ConcurrentHashMap<>();
    /** What each hand-over asked (reply id → the words heard): the same asked again while it is answered is not handed over twice. */
    private final java.util.Map<Long, String> briefWords = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * The owner's request handed to the main chat's AI (a TradingView connector, web search, the browser, the app's jobs), said
     * at once ("LAES 차트 볼게요 · 끝나면 말씀드릴게요"), the answer read aloud as a short briefing when it comes; why not, aloud,
     * when it does not. While music plays, words that name no work are a lyric's unless the voice was checked to be the owner's.
     */
    private void hand(VoiceControl.Decision d, String words, String who, VoiceSteps.Timing t, boolean playing) {
        if (VoiceBrief.dropped(words, playing, ownerSure)) { remember(words, "무시함 · 맡길 말 아님"); timed(t); rest(); return; }
        for (Long due : briefsDue) {
            String asked = briefWords.get(due);
            if (asked != null && VoiceBrief.again(asked, words)) {
                remember(words, "무시함 · 앞의 부탁과 같음"); t.done = clock.getAsLong(); timed(t);
                store.phoneLog("  · 음성조작 · 앞의 부탁과 같아서 다시 맡기지 않음 · " + asked);
                handShow(VoiceBrief.ALREADY, "", VoiceControlBubble.SHOWN_MS);
                return;
            }
        }
        String judged = d.act().optString("request");
        String ack = VoiceBrief.ack(d.say());
        // Words that point at the screen ("이거 어때?", "오동혁 질문 분석해서 답변 남겨 줘"): its picture goes along (2026-12-09 23:3x:
        // the main chat's AI answered "응사마 오동혁 방의 질문과 이미지를 이 대화에서 볼 수 없어"); when it cannot, the AI is told why
        // and says so. One asked to leave the answer in that chat gets the message to send, sent only after a spoken yes (briefed).
        org.json.JSONArray files = null; String screenNote = "", screenApp = "";
        if (VoiceBrief.onScreen(words)) {
            PhoneService.Shot shot = null;
            try { shot = screenCamera.get(); } catch (RuntimeException unavailable) {}
            String why = shot == null ? "찍지 못했어요" : shot.why();
            screenApp = shot == null || shot.pkg().isEmpty() ? "" : MediaNow.label(this, shot.pkg());
            if (shot != null && shot.ok()) {
                try {
                    JSONObject file = WorkFiles.attachJpeg(store, java.util.Base64.getDecoder().decode(shot.jpeg()), "화면" + (screenApp.isEmpty() ? "" : " " + screenApp) + ".jpg");
                    org.json.JSONArray one = new org.json.JSONArray().put(file);
                    String refused = dev.jun.gyeot.core.MainAttachments.refusedBy(ScopedModels.main(store).engine(), one);
                    if (refused.isEmpty()) files = one;
                    else { why = "메인 대화의 AI가 사진을 읽지 못해요 · 메인 대화의 모델 줄에서 사진을 읽는 AI로 바꿔 주세요"; store.releaseMainAttachments(List.of(file.optString("id"))); }
                } catch (Exception unkept) { why = "사진을 붙이지 못했어요"; }
            }
            boolean reply = files != null && VoiceBrief.replyAsked(words);
            screenNote = VoiceBrief.screenNote(files != null, screenApp, why, reply);
            store.phoneLog("  · 음성조작 · " + (files != null ? "화면 사진을 붙여 맡김" + (screenApp.isEmpty() ? "" : " · " + screenApp) + (reply ? " · 답장은 묻고 보냄" : "") : "화면을 가리키는 말인데 사진을 못 붙임 · " + why));
            if (!reply) screenApp = null;
        } else screenApp = null;
        String replyIn = screenApp;
        org.json.JSONArray attached = files;
        long[] id = {0};
        MainChatEngine.Listener heard = new MainChatEngine.Listener() {
            @Override public void text(String delta) {}
            // The reply's own thread: the work thread reads it once the request has its id.
            @Override public void ended() { try { work.execute(() -> briefed(id[0], words)); } catch (java.util.concurrent.RejectedExecutionException closed) {} }
        };
        try {
            stage(VoiceSteps.Stage.DOING, "");
            synchronized (id) {
                id[0] = attached == null ? briefs.ask(store, words, VoiceBrief.note(judged, words) + screenNote, heard) : briefs.ask(store, words, attached, VoiceBrief.note(judged, words) + screenNote, heard);
                if (!t.decisionId.isEmpty()) store.intelligence.recordOutcome(t.decisionId, obj("ok", true));
                briefWords.put(id[0], words); briefsDue.add(id[0]);
                if (replyIn != null) replyTo.put(id[0], replyIn);
            }
        } catch (Exception failed) {
            t.done = clock.getAsLong(); timed(t);
            if (!t.decisionId.isEmpty()) store.intelligence.recordOutcome(t.decisionId, obj("ok", false));
            String line = VoiceBrief.failed(friendly(failed, "메인 대화의 AI를 확인해 주세요"));
            remember(words, "못 함: 맡기기"); show(line, ""); aloud(line);
            return;
        }
        t.done = clock.getAsLong(); timed(t);
        remember(words, "한 일: 맡김 · " + (judged.isBlank() ? words : judged));
        store.phoneLog("  · 음성조작 · 메인 대화에 맡김" + (judged.isBlank() || judged.equals(words) ? "" : " · " + judged));
        // In the bubble only: the answer itself is what is said (준: "너무 말이 많아": "알아볼게요. 끝나면 말씀드릴게요" aloud before it).
        handShow(ack, who, VoiceControlBubble.SHOWN_MS); main.post(() -> { if (running) live().warm(); });
        long reply = id[0];
        // A long answer (a browser job, a slow search): said once that it goes on, so a quiet wait is not taken for nothing heard.
        main.postDelayed(() -> {
            if (!running || !briefsDue.contains(reply)) return;
            handShow(VoiceBrief.STILL, "", VoiceControlBubble.SHOWN_MS);
        }, VoiceBrief.STILL_MS);
    }
    /**
     * A hand-over's own line (알아볼게요, 아직 알아보는 중, 앞의 부탁, the briefing's words) in the bubble, but not over the main chat:
     * that screen shows the same request going on and its answer (준: "퍼레화면에 이게 안뜨게 해줘": '아직 알아보는 중이에요 · 끝나면
     * 말씀드릴게요' lay over the chat's '이 답변 중지'). The phone log keeps the line; what is said aloud is said as before.
     */
    private void handShow(String line, String who, long shownMs) {
        if (line == null || line.isBlank()) return;
        FrontAgent.Entry here = FrontAgent.now();
        if (here != null && here.main) { store.phoneLog("  · 음성조작 · " + line + " (메인 대화가 앞이라 말풍선 없이)"); rest(); return; }
        show(line, who, shownMs);
    }
    /** A hand-over's reply ended (the work thread): its briefing read aloud, or why it could not answer. */
    private void briefed(long reply, String words) {
        briefWords.remove(reply);
        String app = replyTo.remove(reply);
        if (!briefsDue.remove(reply) || !running) return;
        JSONObject m = briefs.reply(store, reply);
        String state = m == null ? "" : m.optString("state");
        if ("cancelled".equals(state)) { store.phoneLog("  · 음성조작 · 맡긴 답을 멈춤 · " + words); return; }
        if (!"done".equals(state) || m.optString("text").isBlank()) {
            String line = VoiceBrief.failed(m == null ? "" : m.optString("text"));
            remember(words, "못 함: 맡긴 답"); handShow(line, "", VoiceControlBubble.SHOWN_MS); aloud(line);
            return;
        }
        if (app != null) {
            // The message to leave in the chat: sent by a phone job in the room open now, after a spoken yes (a friend's chat gets
            // nothing the owner did not hear first). Its whole text stays in 메인 대화.
            String message = m.optString("text").strip();
            JSONObject act = obj("act", "do", "tool", "phone_job", "app", app, "request", VoiceBrief.replyJob(app, message));
            waiting = new Held(act, words, false, SystemClock.uptimeMillis()); lastAsked = waiting;
            String q = VoiceBrief.replyQuestion(app, message);
            remember(words, "물어봄: " + q);
            store.phoneLog("  · 음성조작 · 맡긴 답을 " + app + " 방에 보낼지 물어봄 · " + VoiceBrief.shown(message));
            question(q, "");
            return;
        }
        String spoken = VoiceBrief.spoken(m.optString("text"));
        remember(words, "답함: " + VoiceBrief.shown(spoken));
        handShow(VoiceBrief.shown(spoken), "", VoiceBrief.SHOWN_MS);
        sayLine(spoken, true);
    }
    /** Whether road guidance runs now (a navigation app's ongoing notice; false without 알림 접근). */
    private boolean navigating() {
        DriveWatch d = drive; dev.jun.gyeot.core.Driving.State state = d == null ? null : d.state();
        return state != null && state.navigating();
    }
    /** One request to an LLM connection with the mode's rules: its answer (the JSON line VoiceControl.decide reads). */
    private String llm(String engine, String model, String effort, String input, long mine) throws Exception {
        if (WorkBook.GROQ.equals(engine)) {
            String answer = store.groqModels.askBrief(model, effort, VoiceControlPrompt.rules(), input, cancel);
            UsageLedger.count(store, UsageLedger.VOICE, engine, model, GroqWork.USED.get() == null ? dev.jun.gyeot.core.Usage.UNKNOWN : GroqWork.USED.get());
            return answer;
        }
        String answer = FileAiOperationsUi.complete(store, FileAiOperationsUi.Connection.capture(store, engine), model, effort, VoiceControlPrompt.rules(), input, () -> {
            if (mine != epoch) throw new java.util.concurrent.CancellationException();
        }, cancel);
        UsageLedger.count(store, UsageLedger.VOICE, engine, model, dev.jun.gyeot.core.Usage.UNKNOWN);
        return answer;
    }
    /** The utterance's times in the phone log, one short line, and for the tests. */
    private void timed(VoiceSteps.Timing t) {
        if (t.done < 0) t.done = clock.getAsLong();
        lastTiming = t;
        store.phoneLog("  · 음성조작 " + t.line());
    }

    // ── Gemini 디시전 as the judge (core/VoiceDecision) ───────────────────────────────

    /** The launcher's apps, most used first, read once a mode run (off the main thread). */
    private volatile List<VoiceDecision.App> apps;
    /**
     * One Gemini Decisions request over the options the phone made (no LLM: 준 "Llm 안 거치고 바로 조작"): the act JSON for
     * VoiceControl.decide, or null when it was done here (a tap on the screen in front) or nothing is to be done.
     */
    /** gpt: GPT 디시전 (OpenAI's Decisions API) rather than Gemini's; the same options, the same reading of the answer. */
    /** Which judge decides: Gemini 디시전, GPT 디시전 (OpenAI API's key) or Liquid 디시전 (Liquid's key). */
    static final int JUDGE_GEMINI = 0, JUDGE_GPT = 1, JUDGE_LIQUID = 2, JUDGE_OPENROUTER = 3, JUDGE_AUTO = 4;
    private String decision(int judge, String words, String input, long mine, VoiceSteps.Timing t, boolean navigating) throws Exception {
        boolean gpt = judge == JUDGE_GPT, liquid = judge == JUDGE_LIQUID, openrouter = judge == JUDGE_OPENROUTER;
        if (gpt && gptDecisionKey.apply(store).isBlank()) {
            store.phoneLog("  · 음성조작 · OpenAI API 키가 없어서 GPT 디시전을 못 써요 · 설정 → OpenAI API에서 키를 넣어 주세요 · 무료 AI가 판단");
            return UNSURE;
        }
        if (openrouter && (!store.openrouter.downWhy().isEmpty() || openrouterDecisionKey.apply(store).isBlank())) {
            String why=store.openrouter.downWhy().isEmpty() ? "OpenRouter 키가 없어요" : store.openrouter.downWhy();
            store.phoneLog("  · 음성조작 · OpenRouter 디시전을 못 써요 · " + why + " · 무료 AI가 판단");
            return UNSURE;
        }
        String which = openrouter ? "OpenRouter " : liquid ? "Liquid " : gpt ? "GPT " : "";
        if (apps == null) apps = launcherApps();
        // The screen in front as a picture too (core/DecisionPicture: 준 "능력을 제한할 필요 없을듯"), taken while the screen is read.
        java.util.concurrent.CompletableFuture<String> shot = java.util.concurrent.CompletableFuture.supplyAsync(() -> dev.jun.gyeot.core.DecisionPicture.camera.get());
        JSONObject screen = screen(words);
        List<String> settings = new ArrayList<>(dev.jun.gyeot.core.QuickToggles.ids());
        FrontAgent.Entry here = front;
        VoiceDecision.Options options = t.typed && VoiceDecision.needsPlan(words)
            ? VoiceDecision.planOptions(words, here == null ? "" : here.name)
            : VoiceDecision.options(words, apps, screen, settings, navigating, here == null ? "" : here.name, here != null && here.drives);
        String picture; try { picture = shot.get(dev.jun.gyeot.core.DecisionPicture.WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception none) { picture = null; }
        JSONObject response;
        // Every call counted (DecisionLog): the 디시전 page's 최근 판단 and this phone's own numbers for each judge and model.
        String judgeKey = judge == JUDGE_AUTO ? "auto" : openrouter ? "openrouter" : liquid ? "liquid" : gpt ? "gpt" : "gemini";
        var client = store.intelligence.client(judgeKey,"","voice_intent",UsageLedger.VOICE,
            dev.jun.gyeot.core.DecisionStats.VOICE_CONTROL,cancel,java.util.UUID.randomUUID().toString());
        try { response = client.decide(VoiceDecision.request(input, options, picture, t.typed)); }
        catch (java.util.concurrent.CancellationException stopped) { throw stopped; }
        catch (Exception failed) {
            // Decisions did not answer (its 8 s, the network, the key's quota): the words are not lost, the free AI judges.
            if (mine != epoch) return null;
            store.phoneLog("  · 음성조작 " + which + "디시전이 답하지 못함 · " + friendly(failed, failed.getClass().getSimpleName()));
            return UNSURE;
        }
        t.answered = clock.getAsLong();
        VoiceDecision.Choice c = VoiceDecision.choice(response, options);
        store.phoneLog("  · 음성조작 " + which + "디시전" + (openrouter ? " (" + (response.optString("model").isBlank() ? response.optString("_model") : response.optString("model")) + ")" : "") + " · " + VoiceDecision.log(c) + " · 고를 것 " + options.criteria().size() + "개"
            + (picture == null ? "" : response.has(dev.jun.gyeot.core.DecisionPicture.REFUSED_KEY) ? " · 그림은 거절돼 글만 (" + response.optString(dev.jun.gyeot.core.DecisionPicture.REFUSED_KEY) + ")" : " · 화면 그림"));
        if (mine != epoch) return null;
        if (t.typed && !typedSessionActive(t)) return null;
        if (c.unsure() || t.typed && "ignore".equals(c.act().optString("act"))) return UNSURE;
        t.decisionId = response.optString("_decisionId");
        if (!"tap".equals(c.act().optString("act"))) return c.act().toString();
        // A tap on what the screen in front shows: one that sends, calls or pays waits for a spoken yes as a call does
        // (VoiceControl.confirmFirst "tap"); any other is never asked, and while something plays it is done only when the words
        // name what it presses (a lyric may have picked it: VoiceControl.dropped); then PhoneService's own gate.
        JSONObject tap = new JSONObject(c.act().toString()).put("tool", "tap").put("request", words).put("_decisionId",response.optString("_decisionId"));
        boolean loud = !t.typed && playingNow();
        if (VoiceControl.dropped(tap, loud, words, ownerSure)) { remember(words, "무시함 · 시키는 말 없음"); timed(t); rest(); return null; }
        if (VoiceControl.confirmFirst(tap, loud)) { ask(tap, words, DECISION, t, loud); return null; }
        tap(tap, words, mine, t);
        return null;
    }
    /** A tap on the screen in front, through the phone's own gate (PhoneService, AutomationGate), and its line. */
    private void tap(JSONObject tap, String words, long mine, VoiceSteps.Timing t) {
        stage(VoiceSteps.Stage.DOING, "");
        String by = tap.optBoolean("said") ? "" : DECISION;
        long held = armForOne();
        JSONObject result = null;
        try {
            // A page still drawing (a site just opened: 2026-12-08 18:37 "개념글 들어가죠" six seconds after 특이점이 온다 갤러리 opened)
            // changes under the reading: the press ran nothing, so the screen is read again and the same words pressed, twice at most.
            String snapshot = tap.optString("snapshot_id"), element = tap.optString("element");
            for (int attempt = 0; attempt < 3; attempt++) {
                result = phone("phone_action", obj("action", "tap", "snapshot_id", snapshot, "element", element), words, 4_000);
                if (result == null || result.optBoolean("ok") || !dev.jun.gyeot.core.PhoneTools.staleScreen(result.optString("error")) || attempt == 2 || mine != epoch) break;
                SystemClock.sleep(350);
                JSONObject again = VoiceDecision.pressed(screen(words), tap.optString("label"));
                if (again == null) break;
                snapshot = again.optString("snapshot_id"); element = again.optString("element");
                store.phoneLog("  · 음성조작 · 화면이 바뀌어 다시 읽고 ‘" + tap.optString("label") + "’ 다시 누름");
            }
        }
        finally { letGoOne(held, "음성조작의 한 번 누르기가 끝나 끔"); }
        t.done = clock.getAsLong(); timed(t);
        if (mine != epoch) return;
        boolean ok = result != null && result.optBoolean("ok");
        store.intelligence.recordOutcome(tap.optString("_decisionId"),result);
        remember(words, (ok ? "한 일: 누름 " : "못 함: 누름 ") + tap.optString("label"));
        if (ok) show("‘" + tap.optString("label") + "’ 눌렀어요", by);
        else failed("‘" + tap.optString("label") + "’ 못 눌렀어요" + (result == null ? "" : " · " + VoiceControl.polite(dev.jun.gyeot.core.PhoneTools.forOwner(result.optString("error")))), by);
    }
    /**
     * "<글자> 눌러 줘" (2026-12-05 01:30 "길 찾기 눌러 줘" on Naver Maps: 디시전 ignore 37%, then 26.6 s of Nemotron Ultra and a
     * question for a phone job): the one clickable on the screen in front whose words those are, pressed with no AI, through
     * the same gate as 디시전's tap; one that sends, calls or pays waits for a yes. 폰 조작 is switched on for that one press when
     * it was off, as a phone job does, and off again after. None or several such: false, and the words go on to the model.
     */
    private boolean pressSaid(String words, long mine, VoiceSteps.Timing t) {
        return pressLabel(words,VoiceWords.pressSaid(words),mine,t,"");
    }
    private boolean pressLabel(String words,String said,long mine,VoiceSteps.Timing t,String expectedPackage) {
        if (said.isEmpty() || !PhoneService.connected()) return false;
        // Held from the find through the press: switched off after the find, the press right after ran under the switch-off
        // (2026-12-09 09:19 "크롬 브라우저 새 탭 열어줘.": "‘새 탭’ 못 눌렀어요 · 폰 조작이 중지되어 이전 요청을 취소했어요"; core/OneHold).
        long held = armForOne();
        try {
            JSONObject snapshot=screen(words);
            if (!expectedPackage.isEmpty() && (snapshot==null || !expectedPackage.equals(snapshot.optString("app")))) return false;
            JSONObject tap = VoiceDecision.pressed(snapshot, said);
            if (tap == null) { store.phoneLog("  · 음성조작 · 화면에서 ‘" + said + "’ 버튼을 하나로 못 찾아 AI에게"); return false; }
            dev.jun.gyeot.core.Jsons.put(tap, "request", words); dev.jun.gyeot.core.Jsons.put(tap, "said", true);
            t.how = FAST;
            boolean loud = !t.typed && playingNow();
            if (VoiceControl.confirmFirst(tap, loud)) { ask(tap, words, "", t, loud); return true; }
            tap(tap, words, mine, t);
            return true;
        }
        finally { letGoOne(held, "음성조작의 한 번 누르기가 끝나 끔"); }
    }
    /**
     * When "<name> 들어가줘/열어줘" did not match an installed app or internal screen (e.g. a web shortcut icon pinned on the home
     * screen), looks for one matching label on the visible screen and taps it directly.
     */
    private boolean openOnScreen(String words, long mine, VoiceSteps.Timing t) {
        String raw = VoiceWords.opens(words);
        if (raw.isEmpty() || !PhoneService.connected()) return false;
        String label = raw.replaceAll("\\s*(?:바로\\s*가기|바로\\s*각이|바로\\s*각)$", "").strip();
        if (label.length() < 2) return false;
        long held = armForOne();   // through the press, as pressSaid
        try {
            JSONObject tap = VoiceDecision.pressed(screen(words), label);
            if (tap == null) return false;
            dev.jun.gyeot.core.Jsons.put(tap, "request", words); dev.jun.gyeot.core.Jsons.put(tap, "said", true);
            t.how = FAST;
            boolean loud = !t.typed && playingNow();
            if (VoiceControl.confirmFirst(tap, loud)) { ask(tap, words, "", t, loud); return true; }
            tap(tap, words, mine, t);
            return true;
        }
        finally { letGoOne(held, "음성조작의 바로가기 누르기가 끝나 끔"); }
    }
    /**
     * The words for a failure of this mode: its own Korean words, else a network error as one ("연결이 끊겼어요"), never another
     * screen's (MyTubeActivity.friendly said "유튜브에 연결하지 못했어요" for a decision's timeout: 2026-12-08 18:38).
     */
    static String friendly(Exception e, String fallback) {
        String said = e == null ? null : e.getMessage();
        if (said != null && said.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HANGUL)) return dev.jun.gyeot.core.PhoneTools.forOwner(said);
        if (e instanceof java.net.SocketTimeoutException) return "답이 늦어 기다리지 않았어요";
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException) return "인터넷에 연결하지 못했어요";
        if (e instanceof java.io.IOException) return "연결이 끊겼어요";
        return fallback;
    }
    /** The presses holding 폰 조작 switched on for them (core/OneHold); used on the main thread only. */
    static final dev.jun.gyeot.core.OneHold ONE_PRESS = new dev.jun.gyeot.core.OneHold(PhoneService.gate);
    /**
     * 폰 조작 held for one press: switched on when it is off, one hold more when it is on for another press of this mode (what
     * core/OneHold gives, for letGoOne after; OneHold.NONE when it is on from elsewhere or would not come on). Not on the main thread.
     */
    private long armForOne() {
        if (!PhoneService.connected()) return dev.jun.gyeot.core.OneHold.NONE;
        java.util.concurrent.CompletableFuture<Long> done = new java.util.concurrent.CompletableFuture<>();
        main.post(() -> {
            long held;
            try { held = ONE_PRESS.take(PhoneService::arm); } catch (RuntimeException off) { held = dev.jun.gyeot.core.OneHold.NONE; }
            // Given up on already (the main thread was slow): what was held here is let go at once.
            if (!done.complete(held) && ONE_PRESS.letGo(held) && !store.voiceActive) PhoneService.stop("음성조작의 한 번 누르기가 끝나 끔");
        });
        try { return done.get(3, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception slow) { return done.complete(dev.jun.gyeot.core.OneHold.NONE) ? dev.jun.gyeot.core.OneHold.NONE : done.join(); }
    }
    /** A press done with 폰 조작: switched off when it was the last press holding it and it is still the one switched on here. */
    private void letGoOne(long held, String why) {
        if (held == dev.jun.gyeot.core.OneHold.NONE) return;
        main.post(() -> { if (ONE_PRESS.letGo(held) && !store.voiceActive) PhoneService.stop(why); });
    }
    /** The screen in front as 폰 조작 reads it, when 폰 조작 is on; null otherwise or when it does not come in time. */
    private JSONObject screen(String words) {
        if (!PhoneService.connected() || !PhoneService.gate.armed()) return null;
        JSONObject s = phone("phone_screen", new JSONObject(), words, 1_500);
        return s != null && s.optBoolean("ok") ? s : null;
    }
    private JSONObject phone(String tool, JSONObject args, String words, long waitMs) {
        try {
            long ticket = PhoneService.gate.ticket();
            java.util.concurrent.CompletableFuture<JSONObject> done = new java.util.concurrent.CompletableFuture<>();
            PhoneService.run(tool, args, ticket, () -> {}, words, false, done::complete);
            return done.get(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception unread) { return null; }
    }
    private static JSONObject obj(Object... kv) { return dev.jun.gyeot.core.Jsons.obj(kv); }
    /** The phone's launcher apps (their names as shown), most used in the last weeks first when Android lets it say. */
    private List<VoiceDecision.App> launcherApps() { return launcherApps(this); }
    /** As above, for any caller (음성 대화's phone_task: TalkHands). Not on the main thread. */
    static List<VoiceDecision.App> launcherApps(Context context) {
        List<VoiceDecision.App> out = new ArrayList<>();
        try {
            android.content.pm.PackageManager pm = context.getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
                String pkg = r.activityInfo == null ? "" : r.activityInfo.packageName;
                if (pkg.isEmpty() || pkg.equals(context.getPackageName())) continue;
                CharSequence label = r.loadLabel(pm);
                if (label != null && label.length() > 0) out.add(new VoiceDecision.App(label.toString(), pkg));
            }
        } catch (RuntimeException unreadable) {}
        java.util.Map<String, Long> used = new java.util.HashMap<>();
        try {
            android.app.usage.UsageStatsManager u = context.getSystemService(android.app.usage.UsageStatsManager.class);
            long now = System.currentTimeMillis();
            if (u != null) for (java.util.Map.Entry<String, android.app.usage.UsageStats> e : u.queryAndAggregateUsageStats(now - 28L * 86_400_000, now).entrySet())
                used.put(e.getKey(), e.getValue().getTotalTimeInForeground());
        } catch (RuntimeException notAllowed) {}
        return VoiceDecision.rank(out, used);
    }

    /** The act, by the phone's own runner (BuddyActs, its gates and its words for the owner's own), and its one line. */
    private void act(JSONObject act, String words, String said, long mine) { act(act, words, said, mine, new VoiceSteps.Timing()); }
    private void act(JSONObject act, String words, String said, long mine, VoiceSteps.Timing t) { act(act, words, said, mine, t, false); }
    /**
     * owner: asked in 준's checked voice and done with no question, or its question answered (OwnerReach): a 카톡 said with who
     * and what becomes the phone job that sends it in that person's room, a call is placed (BuddyActs' OWNER).
     */
    private void act(JSONObject act, String words, String said, long mine, VoiceSteps.Timing t, boolean owner) {
        OwnerReach.Kakao kakao = owner ? OwnerReach.kakao(words) : null;
        if (owner) {
            JSONObject made = OwnerReach.act(act, words);
            if (made != act) { store.phoneLog("  · 음성조작 · 내 목소리라 카톡을 바로 보냄 · " + kakao.who()); act = made; said = ""; }
        }
        // Words that say to close an app are never an opening (VoiceWords.meant): then the model's own line goes too.
        JSONObject meant = VoiceWords.meant(act, words);
        if (meant != act) {
            store.phoneLog(switch (meant.optString("tool")) {
                case "video_fullscreen" -> "  · 음성조작 · 전체 화면이라는 말이라 화면을 돌리지 않고 영상을 전체 화면으로";
                case "phone_key" -> "  · 음성조작 · 창을 내리라는 말이라 앱을 닫지 않고 홈으로 (소리는 그대로)";
                case "navigate" -> "  · 음성조작 · 목적지 앞말을 떼고 ‘" + meant.optString("destination") + "’(으)로";
                default -> "close_app".equals(act.optString("tool")) ? "  · 음성조작 · 끌 앱은 말한 ‘" + meant.optString("app") + "’" : "  · 음성조작 · 끄라는 말이라 열지 않고 끔";
            });
            act = meant; said = "";
        }
        stage(VoiceSteps.Stage.DOING, "");
        BuddyVoice.Outcome o = BuddyActs.run(this, act, words, true, false, (name, fix) -> show(name + " 열었는데 화면에 안 떴어요", ""), owner);
        t.done = clock.getAsLong(); timed(t);
        String tool = act.optString("tool");
        // Tried, opened or not: a place named again soon after is still where to go (a misheard one corrected).
        if ("navigate".equals(tool)) { navigatedTo = act.optString("destination"); navigatedAt = clock.getAsLong(); }
        else if ("navigate_end".equals(tool)) navigatedAt = -1;
        // 최소 너비 tried: a bare "조금 더 줄여 줘" soon after is its (SmallestWidth.again).
        if ("screen_width".equals(tool)) widthAt = clock.getAsLong();
        if (!t.decisionId.isEmpty() && o != null && o.confirm() == null)
            store.intelligence.recordOutcome(t.decisionId, obj("ok", !o.missed()));
        if (mine != epoch) return;
        String line = o == null ? VoiceControl.polite(BuddyTools.say(act))
            : VoiceControl.line(act.optString("tool"), said, o.say(), o.missed(), o.confirm() != null, BuddyTools.say(act));
        if (kakao != null && o != null && !o.missed() && o.say().isEmpty() && "phone_job".equals(act.optString("tool"))) line = OwnerReach.sending(kakao);
        // The phone's own read-back ("7:00에 알람 맞출까?"): the next "응" sets it; nothing is done yet.
        if (o != null && o.confirm() != null && !o.missed()) {
            if (!t.decisionId.isEmpty()) dev.jun.gyeot.core.Jsons.put(o.confirm(), "_decisionId", t.decisionId);
            waiting = new Held(o.confirm(), words, true, SystemClock.uptimeMillis());
            remember(words, "물어봄: " + line);
            question(line, modelShort());
            return;
        }
        remember(words, (o != null && o.missed() ? "못 함: " : "한 일: ") + BuddyActs.about(act));
        String by = FAST.equals(t.how) || "응".equals(t.how) ? "" : modelShort();
        // What could not be done is said aloud too (운전 중엔 말풍선을 못 본다); what was done shows itself and stays silent.
        if (o != null && o.missed()) { failed(line.isBlank() ? "못 했어요" : line, by); clearWay(); }
        else show(line.isBlank() ? "했어요" : line, by);
    }
    /**
     * What failed for want of a permission, cleared with one tap from a notification (2026-12-05 13:48, "엄마한테 전화해 줘": the
     * 연락처 permission was off after a reinstall and the only way was the app's settings page): 연락처 opens Android's own
     * dialog at once (TriggerActivity). The miss was kept by BuddyActs.run just now.
     */
    private void clearWay() {
        List<BuddyMisses.Miss> misses = BuddyMisses.list(this);
        BuddyMisses.Miss last = misses.isEmpty() ? null : misses.get(0);
        if (last == null || !"contacts".equals(last.fix()) || System.currentTimeMillis() - last.at() > 10_000) return;
        android.content.Intent allow = BuddyMisses.fixIntent(this, last.fix());
        if (allow == null) return;
        PendingIntent tap = PendingIntent.getActivity(this, NOTIFICATION + 3, allow, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            getSystemService(NotificationManager.class).notify(NOTIFICATION + 3, new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("연락처 허용").setContentText(last.why() + " · 누르면 허용 창이 떠요").setStyle(new Notification.BigTextStyle().bigText(last.why() + " · 누르면 허용 창이 떠요"))
                .setAutoCancel(true).setContentIntent(tap).build());
            store.phoneLog("  · 음성조작 · 연락처 권한이 꺼져 있어 알림에 ‘연락처 허용’");
        } catch (RuntimeException refused) { /* the bubble and the voice said it */ }
    }
    /**
     * What was heard in the last minute that nothing was done for, the newest first: "안내해 줘" right after an ignored "(천천히) 집
     * 가자" goes there (VoiceWords.placeBefore).
     */
    private List<String> ignoredLately() {
        long now = SystemClock.uptimeMillis(); List<String> out = new ArrayList<>();
        synchronized (log) {
            for (int i = log.size() - 1; i >= 0; i--) {
                Object[] h = log.get(i);
                if (now - (Long) h[0] > 60_000) break;
                String outcome = (String) h[2];
                if (outcome.startsWith("한 일") || outcome.startsWith("못 함") || outcome.startsWith("물어봄") || outcome.startsWith("취소")) break;
                if (outcome.startsWith("무시함") && !outcome.contains("질문") && !outcome.contains("길안내 음성")) out.add((String) h[1]);
            }
        }
        return out;
    }
    /** An utterance and what came of it, for the next turns (the last six). */
    private void remember(String words, String outcome) {
        synchronized (log) { log.add(new Object[]{SystemClock.uptimeMillis(), excerpt(words), excerpt(outcome)}); while (log.size() > 6) log.remove(0); }
    }

    private static String excerpt(String text) {
        return text.length() <= 400 ? text : text.substring(0, 399) + "…";
    }
    /** What the model hears of the moment: what plays, navigation, the recent utterances (with how long ago, now). */
    private VoiceControl.Moment moment(boolean navVoice) {
        String playing = ""; boolean now = false;
        try {
            MediaNow.Reading r = MediaNow.read(this, "", false);
            dev.jun.gyeot.core.NowPlaying.Snapshot s = r.playing();
            if (s != null && !s.title().isBlank()) {
                playing = s.title() + (s.artist().isBlank() ? "" : " - " + s.artist()) + " · " + s.app();
                now = dev.jun.gyeot.core.NowPlaying.PLAYING.equals(s.state()) || dev.jun.gyeot.core.NowPlaying.BUFFERING.equals(s.state());
            }
        } catch (RuntimeException unreadable) { /* 알림 접근 off: nothing known */ }
        DriveWatch d = drive; String nav = "";
        dev.jun.gyeot.core.Driving.State state = d == null ? null : d.state();
        if (state != null && state.navigating()) nav = dev.jun.gyeot.core.Driving.label(state.navPkg());
        long t = SystemClock.uptimeMillis(); List<VoiceControl.Heard> list = new ArrayList<>();
        synchronized (log) { for (Object[] h : log) list.add(new VoiceControl.Heard(t - (Long) h[0], (String) h[1], (String) h[2])); }
        // 자주 가는 곳's words (집, 회사 …): "집으로 가자" is directions, not talk to a passenger.
        List<String> places = new ArrayList<>();
        try { for (dev.jun.gyeot.core.SavedPlaces.Saved one : store.savedPlaces()) if (!one.words().isEmpty() && places.size() < 8) places.add(one.words().get(0)); } catch (RuntimeException unreadable) {}
        FrontAgent.Entry here = front;
        return new VoiceControl.Moment(playing, now, nav, navVoice, list, places, here == null ? "" : VoiceControl.frontLine(here.name, here.drives));
    }
    private boolean playingNow() { return plays.test(this); }

    // ── the model by voice ──────────────────────────────────────────────────────────

    /**
     * "Opus5.5 high로 바꿔줘": matched on the phone against the models the connections offer (core/SpokenModels), set at once. A
     * judge named ("리퀴드 디시전으로") is the judge; an LLM named is the mode's AI (what judges with no judge, or takes the words
     * a judge is not sure of), the judge kept: the bubble says which.
     */
    private void changeModel(String words) {
        ScopedModels scope;
        try { scope = ScopedModels.voiceControl(store); } catch (Exception e) { show(e.getMessage(), ""); return; }
        List<SpokenModels.Offer> offers = offers(store, scope);
        SpokenModels.Offer current = null;
        dev.jun.gyeot.core.DecisionModels.Judge judge = judgeNow(store);
        String[] ai = ai(store, scope);
        if (judge != null) { for (SpokenModels.Offer o : offers) if (judge.id().equals(o.id())) current = o; }
        else if (!ai[0].isEmpty()) for (SpokenModels.Offer o : offers) if (o.engine().equals(ai[0]) && o.id().equals(ai[1])) current = o;
        setModel(words, SpokenModels.match(words, offers, current));
    }
    /** The model (or level) matched, set, read back and said; a question of several names asked aloud, its names kept for the answer. */
    private void setModel(String words, SpokenModels.Result r) {
        ScopedModels scope;
        try { scope = ScopedModels.voiceControl(store); } catch (Exception e) { show(e.getMessage(), ""); return; }
        modelsAsked = List.of();
        dev.jun.gyeot.core.DecisionModels.Judge named = r.offer() == null ? null : dev.jun.gyeot.core.DecisionModels.of(r.offer().engine(), r.offer().id());
        try {
            switch (r.kind()) {
                case CHANGED -> {
                    if (named != null) judge(store, named.key());
                    else {
                        scope.chooseEngine(r.offer().engine()); scope.model(r.offer().engine(), r.offer().id());
                        if (!r.effort().isEmpty()) scope.effort(r.offer().engine(), r.offer().id(), r.effort());
                        aiAuto(store, false);
                    }
                }
                case EFFORT -> { if (named == null) scope.effort(r.offer().engine(), r.offer().id(), r.effort()); }
                default -> {}
            }
        } catch (Exception failed) { show("모델을 바꾸지 못했어요 · " + failed.getMessage(), ""); return; }
        // Said only as it really is now (준: "음성조작중 음성조작 모델 바꾸는게 안되는데 됐다고 거짓으로 답해": the bubble said
        // "바꿨어요" from the name heard while the button kept the old model): the choice read back, and who answers the next words.
        String said = r.say();
        if (r.kind() == SpokenModels.Kind.CHANGED) {
            boolean kept;
            String chosen;
            dev.jun.gyeot.core.DecisionModels.Judge now = judgeNow(store);
            if (named != null) { chosen = named.name(); kept = now != null && now.key().equals(named.key()); }
            else {
                chosen = shortName(r.offer().engine(), r.offer().id());
                try { String[] ai = ai(store, ScopedModels.voiceControl(store)); kept = r.offer().engine().equals(ai[0]) && r.offer().id().equals(ai[1]); }
                catch (Exception unreadable) { kept = false; }
            }
            String answering = named != null ? modelShort() : kept ? chosen : modelShort();
            said = VoiceControl.changedLine(said, chosen, answering, kept);
            // An AI named while a judge decides: it is the one the judge's unsure words go to (the judge stays: 디시전이 메인).
            if (named == null && kept && now != null) said = chosen + VoiceControl.ro(chosen) + " 바꿨어요 · " + now.name() + "가 확신 없는 말을 맡겨요";
        }
        remember(words, "모델: " + said);
        warmWhich(); relabel();
        if ((r.kind() == SpokenModels.Kind.AMBIGUOUS || r.kind() == SpokenModels.Kind.UNKNOWN) && r.close().size() > 1) {
            // Asked aloud like the mode's other questions (준 drives and does not read the bubble), its answer taken by name.
            modelsAsked = List.copyOf(r.close()); modelsAskedAt = SystemClock.uptimeMillis();
            if (r.kind() == SpokenModels.Kind.AMBIGUOUS) { question(VoiceControl.whichModel(said), ""); return; }
        }
        show(said, "");
    }
    /** The models every connected AI offers, as ModelPopover lists them, with their thinking levels' words. */
    static List<SpokenModels.Offer> offers(AppStore store, ScopedModels scope) {
        List<SpokenModels.Offer> out = new ArrayList<>();
        TeamRoster roster = new TeamRoster(store, scope);
        for (String engine : dev.jun.gyeot.core.TeamPlan.ENGINES) {
            if (!store.ready(engine)) continue;
            JSONArray catalog; try { catalog = roster.catalog(engine); } catch (Exception unknown) { continue; }
            for (int i = 0; i < catalog.length(); i++) {
                String id = catalog.optJSONObject(i).optString("id"); if (id.isBlank()) continue;
                List<String[]> levels = new ArrayList<>();
                try { for (String v : roster.profile(engine, id).efforts) levels.add(new String[]{v, MyTubeChat.effortWord(engine, v)}); } catch (Exception none) {}
                out.add(new SpokenModels.Offer(engine, id, roster.label(engine, id), levels));
            }
            if (WorkBook.GEMINI.equals(engine) && decisionUsable(store)) out.add(new SpokenModels.Offer(engine, DecisionPhone.MODEL, "Gemini " + DECISION, List.of()));
            if (WorkBook.OPENAI.equals(engine) && GptDecisions.usable(store)) out.add(new SpokenModels.Offer(engine, dev.jun.gyeot.core.OpenAiDecisions.MODEL_ID, dev.jun.gyeot.core.OpenAiDecisions.LABEL, List.of()));
        }
        // Liquid 디시전 on its own key (no AI of the app's: kept apart, VoiceControlService.JUDGE).
        if (store.liquid.connected()) out.add(new SpokenModels.Offer(dev.jun.gyeot.core.DecisionModels.LIQUID, dev.jun.gyeot.core.LiquidDecisions.MODEL_ID, dev.jun.gyeot.core.LiquidDecisions.LABEL, List.of()));
        // OpenRouter 디시전 once its key and a model are there ("오픈라우터 디시전으로 바꿔 줘").
        if (store.openrouterModels.ready()) out.add(new SpokenModels.Offer(dev.jun.gyeot.core.DecisionModels.OPENROUTER, dev.jun.gyeot.core.OpenRouterDecisions.MODEL_ID, dev.jun.gyeot.core.OpenRouterDecisions.LABEL, List.of()));
        return out;
    }
    /** Gemini 디시전's short name (the bubble says it while it judges). */
    static final String DECISION = "디시전";
    /** Gemini 디시전 can be picked: a Gemini key is saved (its requests are paid: never picked by the mode itself). */
    static boolean decisionUsable(AppStore store) { return store.secrets.hasKey() || store.secrets.hasWorkKey(); }
    private String modelLabel() { String m = modelShort(); return m.isEmpty() ? "AI 없음" : m; }
    /** Who judges, as the button and the bubble name it: the judge ("Liquid 디시전"), else the AI's model; "" none. */
    private String modelShort() {
        dev.jun.gyeot.core.DecisionModels.Judge judge = judgeNow(store);
        if (judge != null) return judgeName(store, judge);
        try { String[] ai = ai(store, ScopedModels.voiceControl(store)); return ai[0].isEmpty() ? "" : shortName(ai[0], ai[1]); }
        catch (Exception unknown) { return ""; }
    }
    private String shortName(String engine, String model) {
        if (dev.jun.gyeot.core.OpenAiDecisions.isDecision(engine, model)) return DECISION;
        try { return new TeamRoster(store).label(engine, model); } catch (Exception unknown) { return dev.jun.gyeot.core.WorkBook.author(engine); }
    }

    // ── hearing ──────────────────────────────────────────────────────────────────

    // ── 내 목소리만 듣기 (core/OwnerVoice): who said it, checked on the phone beside the recognizer ──────────────────
    /** The check's level now (OFF: nothing is checked); read on the main thread, used on the microphone's thread. */
    private volatile OwnerVoice.Level ownerLevel = OwnerVoice.Level.OFF;
    /** The speaker model runs on its own thread, one utterance at a time, so the recognizer and the judge never wait for it. */
    private final ExecutorService ownerWork = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-owner-voice"); t.setDaemon(true); return t; });
    /** The model, opened on ownerWork (only that thread touches it); whether why it cannot check was said this run. */
    private OwnerVoice.Embedder ownerModel;
    private volatile boolean ownerTold;
    /** A verdict and how long the model took. */
    record VoiceCheck(OwnerVoice.Verdict verdict, long ms) {}
    /** One utterance's audio as the gate sent it (at most MOST_BYTES: the model reads only its first seconds). */
    private static final class Voiced {
        private static final int MOST_BYTES = 16000 * 2 * 12;
        private final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        void reset() { out.reset(); }
        void add(byte[] f) { if (out.size() + f.length <= MOST_BYTES) out.write(f, 0, f.length); }
        byte[] bytes() { return out.toByteArray(); }
    }
    /** The level read again (the mode began, or 설정 changed it): the model opened ahead, or let go. Main thread. */
    private void ownerAgain() {
        ownerLevel = OwnerVoiceModel.level(store); ownerTold = false;
        if (ownerLevel == OwnerVoice.Level.OFF) { ownerClose(); return; }
        if (hearing instanceof PhoneHearing) ownerTell(VoiceControl.OWNER_PHONE_STT);
        OwnerVoice.Level level = ownerLevel;
        try { ownerWork.execute(() -> { if (!OwnerVoiceModel.profile(this).ready()) ownerTell(VoiceControl.OWNER_UNENROLLED); else if (ownerOpen()) store.phoneLog("● 음성조작 · 내 목소리만 듣기 · " + OwnerVoice.label(level)); }); }
        catch (java.util.concurrent.RejectedExecutionException closed) {}
    }
    private void ownerClose() {
        try { ownerWork.execute(() -> { OwnerVoice.Embedder m = ownerModel; ownerModel = null; if (m instanceof AutoCloseable c) try { c.close(); } catch (Exception ignored) {} }); }
        catch (java.util.concurrent.RejectedExecutionException closed) {}
    }
    /** Why nothing is checked, said once a run (the bubble and the phone log). */
    private void ownerTell(String line) { if (ownerTold) return; ownerTold = true; show(line, ""); }
    /** Opens the model on ownerWork; false (said once) when it is not there or cannot run on this phone. */
    private boolean ownerOpen() {
        if (ownerModel != null) return true;
        if (!OwnerVoiceModel.modelReady(this)) { ownerTell(VoiceControl.OWNER_NO_MODEL); return false; }
        long at = SystemClock.uptimeMillis();
        try {
            ownerModel = OwnerVoiceModel.opener.open(this);
            store.phoneLog("  · 음성조작 · 목소리 모델을 " + (SystemClock.uptimeMillis() - at) + "ms에 엶");
            return true;
        } catch (Throwable failed) {
            // A phone the runtime cannot run on (its library refused to load) or a broken file: every voice is heard, as before.
            store.phoneLog("  · 음성조작 · 목소리 모델을 열지 못함 · " + failed);
            ownerTell(VoiceControl.OWNER_BROKEN);
            return false;
        }
    }
    /** Starts checking an utterance's audio (the microphone's thread: no settings read here); null when nothing is checked. */
    private java.util.concurrent.Future<VoiceCheck> ownerCheck(byte[] pcm) {
        OwnerVoice.Level level = ownerLevel;
        if (level == OwnerVoice.Level.OFF || pcm == null || pcm.length == 0) return null;
        long at = SystemClock.uptimeMillis();
        try { return ownerWork.submit(() -> new VoiceCheck(ownerJudge(pcm, level), SystemClock.uptimeMillis() - at)); }
        catch (java.util.concurrent.RejectedExecutionException closed) { return null; }
    }
    private OwnerVoice.Verdict ownerJudge(byte[] pcm, OwnerVoice.Level level) {
        OwnerVoice.Profile owner = OwnerVoiceModel.profile(this);
        if (!owner.ready()) { ownerTell(VoiceControl.OWNER_UNENROLLED); return OwnerVoice.unchecked(); }
        if (!ownerOpen()) return OwnerVoice.unchecked();
        try {
            short[] samples = OwnerVoice.samples(pcm);
            OwnerVoice.Verdict whole = OwnerVoice.judge(owner, OwnerVoiceModel.voice(ownerModel, samples), OwnerVoice.voicedMs(samples), level);
            if (whole.who() != OwnerVoice.Who.OTHER) return whole;
            // A long utterance that is not the owner's whole: its end, where an order is, scored again (the navigation's sentence or a
            // song before 준's words pulled the whole away).
            for (int[] part : OwnerVoice.parts(samples.length, whole.voicedMs())) {
                short[] piece = java.util.Arrays.copyOfRange(samples, part[0], part[1]);
                int voiced = OwnerVoice.voicedMs(piece);
                if (voiced < OwnerVoice.MIN_VOICED_MS) continue;
                OwnerVoice.Verdict v = OwnerVoice.judge(owner, OwnerVoiceModel.voice(ownerModel, piece), voiced, level);
                if (v.who() == OwnerVoice.Who.OWNER) {
                    store.phoneLog(String.format(java.util.Locale.ROOT, "  · 음성조작 · 전체는 %.2f지만 끝 %.1f초가 내 목소리", whole.score(), (part[1] - part[0]) / (double) OwnerVoice.RATE));
                    return v;
                }
            }
            return whole;
        } catch (Throwable failed) { store.phoneLog("  · 음성조작 · 목소리를 확인하지 못함 · " + failed); return OwnerVoice.unchecked(); }
    }
    /**
     * Whether the owner said it (the judge's thread: it waits for the check, which ran beside the recognizer and is mostly done
     * by now). A check that takes too long, fails or was not made lets the words go on: never a command lost to the check.
     */
    private boolean ownerSpoke(java.util.concurrent.Future<VoiceCheck> voice, String words) { return ownerSpoke(voice, words, false); }
    /**
     * navVoice: the navigation app's voice was speaking in this utterance; then a voice that is not the owner's is not dropped
     * (2026-12-09 02:34:51: "네비 동료해줘." scored 0.02 over the navigation's own sentence, and 준 said it three times): the words
     * go on to the rules, which know the navigation's sentences (VoiceControl.navigationPrompt).
     */
    private boolean ownerSpoke(java.util.concurrent.Future<VoiceCheck> voice, String words, boolean navVoice) {
        ownerSure = false;
        if (voice == null) return true;
        VoiceCheck c;
        try { c = voice.get(OWNER_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.TimeoutException slow) { voice.cancel(false); store.phoneLog("  · 음성조작 · 목소리 확인이 " + OWNER_WAIT_MS / 1000.0 + "초 넘게 걸려 가리지 않음"); return true; }
        catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return true; }
        catch (Exception failed) { return true; }
        String line = OwnerVoice.line(c.verdict());
        if (!c.verdict().passes() && navVoice) {
            store.phoneLog(String.format(java.util.Locale.ROOT, "  · 음성조작 · 길안내 음성과 겹쳐 목소리를 가리지 않음 %.2f · %dms", c.verdict().score(), c.ms()));
            return true;
        }
        if (!line.isEmpty()) store.phoneLog(line + " · " + c.ms() + "ms" + (c.verdict().passes() ? "" : " · " + words));
        if (!c.verdict().passes()) lastOther = c;
        ownerSure = c.verdict().who() == OwnerVoice.Who.OWNER;
        return c.verdict().passes();
    }
    /** The last utterance's voice was checked to be the enrolled owner's (내 목소리만 듣기): its question is handed over even on music. */
    private volatile boolean ownerSure;
    /** 설정 → 음성조작 모드 → 내 목소리일 때 전화·카톡: 바로 걸고 보내기 (true, the default) or ‘응’ 듣고 하기. */
    static final String OWNER_REACH = "voiceControlOwnerReach";
    /** Whether a call or a 카톡 in 준's checked voice is done with no question (내 목소리만 듣기 on, and this choice). */
    private boolean ownerReach() { return ownerLevel != OwnerVoice.Level.OFF && store.settings.getBoolean(OWNER_REACH, true); }
    /** How long the judge waits for a check at most. */
    private static final long OWNER_WAIT_MS = 2500;
    /** The last voice dropped as someone else's (tests read it). */
    static volatile VoiceCheck lastOther;

    /** One way of hearing: started once, closed once (the microphone released). */
    private interface Hearing { void start() throws Exception; void close(); }

    /**
     * The microphone for the mode's own hearing, watched for Android giving it silence while another app records (준: "다른 앱
     * 위에 있을때 인식이 안되는것 같아"; core/MicShare): a silenced capture is started again (Android gives the sound to the
     * capture started last), the second time with the other source; when that does not bring it back the bubble says so once
     * and keeps 마이크 막힘 until the sound is back, and a change in who records (AudioManager's callback) or a while later tries
     * again. A capture that cannot be started at all is tried again the same way (no frames come to ask). Each try and its cause
     * go to the phone log. Frames with sound go on to the hearing; when the sound stops coming the hearing ends an utterance it
     * had open (hushed: its gate never sees the quiet that closes it); the level goes to the bubble's bars.
     */
    private final class Mic {
        private final java.util.function.Consumer<byte[]> frames;
        private final Runnable hushed;
        private final MicShare share = new MicShare();
        private volatile Ear ear;
        /**
         * The source this capture opens: the one that gave sound on this phone before (MIC, saved once the other gave only
         * zeros), else VOICE_RECOGNITION: the source an accessibility service's capture keeps while another app records, and
         * the one 준's Fold hears with (VOICE_COMMUNICATION gave zeros there on every start, 2 to 5 s lost).
         */
        private volatile int source = store.settings.getInt(MIC, RECOGNITION) == COMMUNICATION ? COMMUNICATION : RECOGNITION;
        private volatile boolean closed, flag, silent;
        /** This capture has given sound since it opened; a source that gave none (plain zeros, no flag) before the other was tried. */
        private volatile boolean sounded;
        private volatile int dead = -1;
        private boolean firstSaid;
        private long checkAt, openedAt;
        private android.media.AudioManager.AudioRecordingCallback watch;
        /** No capture now (it could not be started): started again later or when who records changes. */
        private final Runnable retry = () -> { if (!closed && ear == null) again(); };
        Mic(java.util.function.Consumer<byte[]> frames, Runnable hushed) { this.frames = frames; this.hushed = hushed; }
        void start() throws Exception {
            open(source);
            try {
                android.media.AudioManager audio = getSystemService(android.media.AudioManager.class);
                watch = new android.media.AudioManager.AudioRecordingCallback() {
                    @Override public void onRecordingConfigChanged(List<android.media.AudioRecordingConfiguration> configs) {
                        synchronized (Mic.this) { share.recordingsChanged(); }
                        if (!closed && ear == null) { main.removeCallbacks(retry); main.post(retry); }
                    }
                };
                if (audio != null) audio.registerAudioRecordingCallback(watch, main);
            } catch (RuntimeException unwatched) { watch = null; }
        }
        private void open(int src) throws Exception {
            Ear e = ears.apply(src);
            e.start(new Microphone.Sink() {
                @Override public void audio(byte[] pcm) { if (ear == e) frame(pcm); }
                @Override public void error(String message) { if (ear == e && !closed) { show("마이크 입력이 끊겼어요", ""); main.post(() -> end(null, "마이크 입력 끊김")); } }
            });
            ear = e; checkAt = 0; openedAt = clock.getAsLong(); sounded = false;
        }
        private void frame(byte[] pcm) {
            if (closed) return;
            if (commandEditor != null) {
                if (!silent) { silent = true; level(-100); hushed.run(); }
                return;
            }
            long now = clock.getAsLong();
            Ear e = ear;
            if (now >= checkAt) { checkAt = now + 500; flag = e != null && e.silenced(); }
            boolean zero = MicShare.zeros(pcm), quiet = flag || zero;
            // Flagged with 폰 조작 connected and already the source Android keeps for it: no restart helps.
            boolean useless = flag && PhoneService.connected() && source == RECOGNITION;
            MicShare.Act act;
            synchronized (this) { act = share.frame(now, flag, zero, useless); }
            switch (act) {
                case REACQUIRE -> main.post(this::again);
                case TELL -> { store.phoneLog(MicShare.log("다시 잡아도 막힘", flag, zero, othersRecording(), PhoneService.connected(), name(source)));
                    blocked(true); String line = MicShare.line(PhoneService.connected(), useless); show(line, "", VoiceControlBubble.SHOWN_MS * 3, true); aloud(line); }
                case BACK -> back();
                default -> { if (!quiet && micBlocked) back(); }
            }
            if (quiet) {
                if (!silent) { silent = true; level(-100); hushed.run(); }
                return;
            }
            silent = false;
            if (!sounded) { sounded = true; firstSound(now); }
            level(SpeechGate.level(pcm));
            frames.accept(pcm);
        }
        /**
         * The first sound of a capture: how long it took, once a mode run, in the phone log (whether a source is dead here or
         * only slow shows there); and a source that hears after the other gave only plain zeros is the one opened first from
         * now on (never after Android's own silencing, which is of the moment).
         */
        private void firstSound(long now) {
            if (!firstSaid) { firstSaid = true; store.phoneLog("● 음성조작 마이크 · " + name(source) + " · 첫 소리 " + Math.max(0, now - openedAt) + "ms"); }
            int was = dead; dead = -1;
            if (was >= 0 && was != source) {
                store.settings.edit().putInt(MIC, source).apply();
                store.phoneLog("● 음성조작 마이크 · 이 폰은 " + name(source) + "로 들어요 (" + name(was) + "는 소리가 0만 옴) · 다음부터 바로 이 마이크로");
            }
        }
        /** The sound is back after it was said that it could not hear. */
        private void back() {
            store.phoneLog(MicShare.log("다시 들림", false, false, othersRecording(), PhoneService.connected(), name(source)));
            blocked(false); show("다시 들려요", "");
        }
        /** Started again with the source the cause calls for (core/MicShare.next); on the main thread. */
        private void again() {
            if (closed) return;
            main.removeCallbacks(retry);
            MicShare.Next which; synchronized (this) { which = share.next(flag, PhoneService.connected(), source == RECOGNITION); }
            int from = source;
            int next = switch (which) { case OTHER -> from == RECOGNITION ? COMMUNICATION : RECOGNITION; case RECOGNITION -> RECOGNITION; default -> from; };
            // Plain zeros (no flag) from a source that never gave sound: remembered as dead here if the other then hears.
            if (!flag && !sounded && next != from) dead = from; else if (flag) dead = -1;
            store.phoneLog(MicShare.log("다시 잡음", flag, !flag, othersRecording(), PhoneService.connected(), name(from) + " → " + name(next)));
            Ear old = ear; ear = null; if (old != null) old.close();
            try { open(next); source = next; }
            catch (Exception refused) {
                store.phoneLog("  · 음성조작 마이크를 다시 잡지 못함 · " + refused.getMessage());
                try { open(from); }
                catch (Exception none) {
                    // No capture at all: said once, kept 마이크 막힘, and tried again later or when who records changes.
                    if (!micBlocked) { blocked(true); show(VoiceControl.MIC_BUSY, "", VoiceControlBubble.SHOWN_MS, true); }
                    main.postDelayed(retry, MicShare.RETRY_MS);
                }
            }
        }
        private String name(int src) { return src == RECOGNITION ? "음성 인식 마이크" : "통화 마이크"; }
        /** The source now (tests read it). */
        int source() { return source; }
        int restarts() { synchronized (this) { return share.restarts(); } }
        /** Whether a capture runs now (tests read it). */
        boolean capturing() { return ear != null; }
        void close() {
            closed = true; main.removeCallbacks(retry);
            Ear e = ear; ear = null; if (e != null) e.close();
            try { android.media.AudioManager audio = getSystemService(android.media.AudioManager.class); if (audio != null && watch != null) audio.unregisterAudioRecordingCallback(watch); } catch (RuntimeException ignored) {}
        }
    }
    /** The setting that keeps the microphone source that hears on this phone (written only when the other gave plain zeros). */
    static final String MIC = "voiceControlMic";
    private static final int RECOGNITION = android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, COMMUNICATION = android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION;
    /** Whether another app records now (its recording configurations; this one's own are not counted while it is closed). */
    private boolean othersRecording() {
        try { android.media.AudioManager a = getSystemService(android.media.AudioManager.class); return a != null && a.getActiveRecordingConfigurations().size() > (hearing instanceof PhoneHearing ? 0 : 1); }
        catch (RuntimeException unknown) { return false; }
    }
    /** Whether a capture Android silenced is listed now (the phone recognizer's, in another process: its only sign). */
    private boolean silencedListed() {
        try {
            android.media.AudioManager a = getSystemService(android.media.AudioManager.class);
            if (a != null) for (android.media.AudioRecordingConfiguration c : a.getActiveRecordingConfigurations()) if (c.isClientSilenced()) return true;
        } catch (RuntimeException unknown) {}
        return false;
    }
    /** The microphone of the hearing now (null for the phone recognizer). */
    private Mic mic() { Hearing h = hearing; return h instanceof LiveHearing g ? g.mic : h instanceof WhisperHearing w ? w.mic : null; }
    /** The microphone's restarts this run (tests read it). */
    int micRestarts() { Mic m = mic(); return m == null ? 0 : m.restarts(); }
    /** Whether the mode's microphone captures now (tests read it). */
    boolean capturing() { Mic m = mic(); return m != null && m.capturing(); }

    /**
     * As it is said: Gemini Transcribe Live 1 (the default), ElevenLabs Scribe v3 Live or GPT Live Transcribe (StreamEar,
     * core/LiveTranscribe; 준: "저기 선택메뉴들 모두 라이브로 바꿔줘"). The microphone through the voice gate (core/SpeechGate: only
     * voice goes, so silence is never sent nor billed), one connection opened at the first voice and kept while it is used (each
     * server or the app closes an idle one; the next voice opens it again, its audio held meanwhile); the end of each utterance
     * is the app's (audioStreamEnd: Gemini's pause, a commit for Scribe and GPT). As the gate closes the words are taken as
     * whole when the server says the turn is complete, or a moment after the last word that came after the close
     * (VoiceSteps.atClose, flushAfter; before, 900 ms after the gate closed and 700 ms after each late word, whatever Gemini
     * said): never just after the close, when only the first part of a sentence with a breath in it may be in. Scribe and GPT:
     * longer for their final words (STREAM_WAIT_MS), and their words so far when none came.
     */
    private final class LiveHearing implements Hearing {
        private final String which, key;
        private final Mic mic = new Mic(this::frame, this::hushed);
        private final SpeechGate gate = SpeechGate.voice(100, VoiceSteps.HANG_MS);
        private final StringBuilder words = new StringBuilder();
        /** The words still coming in the open utterance (interim transcription): the latest, and all together. */
        private String interimLast = "";
        private final StringBuilder interimAll = new StringBuilder();
        /** The microphone's frame (ms), as the gate counts it. */
        private static final int FRAME_MS = 100;
        /** The connection's tries and the audio held while it opens (core/VoiceControl.LiveLink). */
        private final VoiceControl.LiveLink link = new VoiceControl.LiveLink();
        private Stream session;
        private boolean ready, closed, withoutLanguage;
        /** The open utterance's times, and the closed one's waiting for its words. */
        private VoiceSteps.Timing timing, closing;
        private final Runnable flush = this::flush;
        /** The open utterance's audio (for 내 목소리만 듣기), and the check of the closed one waiting for its words. */
        private final Voiced voiced = new Voiced();
        private java.util.concurrent.Future<VoiceCheck> checking;
        /** The closed utterance's sound, for Whisper beside it (compare) and for a stream that ended before its words. */
        private byte[] closingSound;
        /** Scribe or GPT could not be used: what to do once the open utterance has ended (its sound heard another way first). */
        private Runnable down;
        private String downTo = "";
        LiveHearing(String which, String key) { this.which = which; this.key = key; }
        private boolean stream() { return !VoiceControl.STT_GEMINI.equals(which); }
        @Override public void start() throws Exception { mic.start(); }
        private synchronized void frame(byte[] pcm) {
            if (closed) return;
            SpeechGate.Step step = gate.push(pcm);
            if (step.opened()) {
                interimLast = ""; interimAll.setLength(0);
                main.removeCallbacks(flush); hearing(); warm();
                // Voice again before the last one's words were taken: one utterance with them (its times from its start).
                if (closing != null) { timing = closing; timing.closed = -1; closing = null; if (checking != null) checking.cancel(false); checking = null; }
                else { timing = began(); voiced.reset(); }
                // A new utterance with no connection: nothing of before is held, and a socket only when the tries allow one.
                if (session == null && down == null) { link.forget(); if (link.mayConnect(SystemClock.uptimeMillis())) connect(); }
            }
            for (byte[] f : step.send()) {
                if (ready && session != null) session.send(GeminiProtocol.audio(f));
                else if (session != null) link.hold(f);
                voiced.add(f);
            }
            if (step.closed()) closeUtterance();
            // Already one whole fast command ("다음 곡", "소리 줄여", "홈 화면 가 줘"): it ends after QUICK_MS of silence, not
            // HANG_MS (VoiceSteps.quickEnd); words with anything more, or none yet, wait as before.
            else if (gate.open() && VoiceSteps.quickEnd(gate.quietFrames() * FRAME_MS, words.toString(), interimLast, interimAll.toString()) && gate.close()) {
                store.phoneLog("  · 음성조작 · 짧은 명령이라 빨리 닫음");
                closeUtterance();
            }
        }
        /** The sound stopped coming (another app took the microphone): an open utterance ends here. */
        private synchronized void hushed() { if (!closed && gate.close()) closeUtterance(); }
        private void closeUtterance() {
            closing = ended(timing); timing = null;
            if (checking != null) checking.cancel(false);
            byte[] sound = voiced.bytes();
            checking = ownerCheck(sound); closingSound = sound;
            // The stream could not be used: this utterance heard per utterance, then the next way of hearing.
            if (down != null) { handOff(); return; }
            if (ready && session != null) session.send(GeminiProtocol.audioStreamEnd());
            stage(VoiceSteps.Stage.TRANSCRIBING, "");
            main.removeCallbacks(flush); main.postDelayed(flush, stream() ? STREAM_WAIT_MS : VoiceSteps.atClose());
        }
        private void connect() {
            Stream[] self = new Stream[1];
            GeminiSession.Listener listener = new GeminiSession.Listener() {
                @Override public void ready() { sessionReady(self[0]); }
                @Override public void transcript(String text, boolean interim) { said(self[0], text, interim); }
                @Override public void utteranceComplete() { complete(self[0]); }
                @Override public void goAway() { dropped(self[0], null); }
                @Override public void failed(String reason, boolean retryable) { dropped(self[0], reason, retryable); }
            };
            if (stream()) {
                StreamEar ear = new StreamEar(VoiceControl.STT_SCRIBE.equals(which) ? LiveTranscribe.Kind.SCRIBE : LiveTranscribe.Kind.GPT,
                    () -> streamKey(which), VoiceControlService.this::sttHints, listener);
                ear.note = line -> store.phoneLog("  · 음성조작 · " + line);
                self[0] = new Stream() {
                    public void connect() { ear.connect(); }
                    public boolean send(org.json.JSONObject m) { return ear.send(m); }
                    public void close() { ear.close(); }
                    public boolean established() { return ear.established; }
                    public boolean refused() { return ear.refused(); }
                    public boolean broken() { return ear.broken(); }
                };
            } else {
                GeminiProtocol.Options options = new GeminiProtocol.Options();
                if (withoutLanguage) options.speechLanguage = "";
                GeminiSession live = new GeminiSession(key, GeminiProtocol.DICTATION, options, listener);
                self[0] = new Stream() {
                    public void connect() { live.connect(); }
                    public boolean send(org.json.JSONObject m) { return live.send(m); }
                    public void close() { live.close(); }
                    public boolean established() { return live.established; }
                    public boolean refused() { return false; }
                    public boolean broken() { return false; }
                };
            }
            session = self[0]; ready = false;
            session.connect();
        }
        private synchronized void sessionReady(Stream s) {
            if (closed || s != session) return;
            ready = true; link.opened();
            for (byte[] f : link.take()) s.send(GeminiProtocol.audio(f));
            if (!gate.open()) s.send(GeminiProtocol.audioStreamEnd());
        }
        private synchronized void said(Stream s, String text, boolean interim) {
            if (closed || s != session || text == null || text.isBlank()) return;
            String clean = GeminiProtocol.cleanCaption(text);
            // The words still coming, kept both as the latest and all together (whether the server sends the part so far or each
            // new piece): VoiceSteps.quickEnd reads them as the gate waits.
            if (interim) { interimLast = clean; if (interimAll.length() > 0) interimAll.append(' '); interimAll.append(clean); if (gate.open()) hearing(); return; }
            interimLast = ""; interimAll.setLength(0);
            if (words.length() > 0) words.append(' ');
            words.append(clean);
            if (gate.open()) hearing();
            else { main.removeCallbacks(flush); main.postDelayed(flush, VoiceSteps.flushAfter(false, true)); }
        }
        /** The server says the turn is complete: its words are whole now (with the gate closed). */
        private synchronized void complete(Stream s) {
            // Only with words already in (a turn complete that came before its last words waits for them, as before).
            if (closed || s != session || gate.open() || words.length() == 0) return;
            main.removeCallbacks(flush); main.post(flush);
        }
        /**
         * A connection that ended (its time is up, the app closed an idle one, or the network): what was held for it is dropped
         * (never sent later), a failure backs off, the next voice opens a new one when the tries allow; after they run out (or
         * the key or its quota refused) another way hears, said once. Scribe and GPT: a refusal of the key or its credits is
         * another recognizer (sttDown), a refused shape or tries run out the same one per utterance (streamDown); the
         * utterance said meanwhile is heard per utterance first.
         */
        private synchronized void dropped(Stream s, String reason) { dropped(s, reason, true); }
        private synchronized void dropped(Stream s, String reason, boolean retryable) {
            if (s != session) return;
            boolean established = s.established();
            session = null; ready = false; s.close();
            if (!stream() && reason != null && !established && GeminiProtocol.transcribeRefused(reason)) {
                // This key cannot open Transcribe Live 1 yet: 3.5 Transcribe Live at once, the utterance's audio kept.
                store.phoneLog("  · 음성조작 받아쓰기 · " + GeminiProtocol.transcribeMoved(reason));
                if (!closed) main.post(() -> { synchronized (LiveHearing.this) { if (!closed && session == null) connect(); } });
                return;
            }
            if (!stream() && reason != null && !established && !withoutLanguage && GeminiProtocol.languageRefused(reason)) {
                // Asked again without the language at once, the utterance's audio kept.
                withoutLanguage = true;
                if (!closed) main.post(() -> { synchronized (LiveHearing.this) { if (!closed && session == null) connect(); } });
                return;
            }
            if (reason != null) store.phoneLog("  · 음성조작 받아쓰기 연결 끊김 · " + (stream() ? reason : GeminiProtocol.explain(reason)));
            if (stream() && (s.refused() || s.broken())) { goDown(s.refused() ? "next" : "batch", reason == null ? "" : reason); return; }
            if (link.ended(SystemClock.uptimeMillis(), reason != null, established, retryable)) {
                if (stream()) goDown("batch", reason == null ? "" : reason);
                else liveDown(reason == null ? "" : GeminiProtocol.explain(reason));
                return;
            }
            // Dropped after an utterance ended and before any of its words: that one heard per utterance (Scribe or GPT by
            // itself, Gemini's by the first backup that writes one: 준, "나머지는 백업요원으로").
            if (closing != null && words.length() == 0 && interimLast.isBlank()) {
                main.removeCallbacks(flush);
                perOnce(stream() ? which : VoiceControl.batchBackup(sttOrder(), VoiceControlService.this::usable, sttDowns, which));
            }
            if (gate.open() && !closed && link.mayConnect(SystemClock.uptimeMillis())) main.post(() -> { synchronized (LiveHearing.this) { if (!closed && session == null) { link.forget(); connect(); } } });
        }
        /**
         * Scribe or GPT cannot stream (to: "next" another recognizer, "batch" the same one per utterance): an utterance being
         * said is heard per utterance when it ends, one waiting for its words at once, then the hearing moves on.
         */
        private void goDown(String to, String reason) {
            String w = reason;
            down = () -> { if ("next".equals(to)) sttDown(which, w); else streamDown(which, w); };
            downTo = to;
            link.forget();
            if (gate.open()) return;
            if (closing != null && words.length() == 0 && interimLast.isBlank()) { main.removeCallbacks(flush); handOff(); return; }
            // Words already in for the closed utterance: taken now, before the hearing moves on.
            if (closing != null) { main.removeCallbacks(flush); main.post(flush); }
            Runnable d = down; down = null; d.run();
        }
        /** The closed utterance with no words yet, heard per utterance (the key refused: by Whisper when Groq is there); then on. */
        private void handOff() {
            Runnable d = down; down = null;
            perOnce("next".equals(downTo) ? VoiceControl.batchBackup(sttOrder(), VoiceControlService.this::usable, sttDowns, which) : which);
            if (d != null) d.run();
        }
        /** The closed utterance's sound heard once by this recognizer per utterance (none: "" or too short, nothing heard). */
        private void perOnce(String once) {
            VoiceSteps.Timing t = closing; closing = null;
            java.util.concurrent.Future<VoiceCheck> check = checking; checking = null;
            byte[] sound = closingSound; closingSound = null;
            if (sound != null && sound.length >= 16000 * 2 * 4 / 10 && !once.isEmpty() && t != null) {
                stage(VoiceSteps.Stage.TRANSCRIBING, "");
                store.phoneLog("  · 음성조작 · 이 말은 " + VoiceControl.sttShort(once) + "로 다시 받아씀 (말이 끝난 뒤)");
                WhisperHearing per = new WhisperHearing(once, true);
                try { work.execute(() -> per.transcribe(sound, t, check)); } catch (java.util.concurrent.RejectedExecutionException ended) {}
            } else { if (check != null) check.cancel(false); rest(); }
        }
        private void flush() {
            String text; VoiceSteps.Timing t; java.util.concurrent.Future<VoiceCheck> check; byte[] sound;
            synchronized (this) {
                if (closed || gate.open()) return;
                // Said while its connection still opens (the voice held for it): its words are waited for a while longer.
                if (words.length() == 0 && session != null && !ready && closing != null && clock.getAsLong() - closing.closed < OPEN_WAIT_MS) {
                    main.postDelayed(flush, 300); return;
                }
                text = words.toString().strip();
                // Scribe and GPT: their words so far when the final ones did not come in time (their partial is the whole so far).
                if (text.isEmpty() && stream()) text = interimLast.strip();
                words.setLength(0); interimLast = ""; interimAll.setLength(0);
                t = closing; closing = null; check = checking; checking = null; sound = closingSound; closingSound = null;
            }
            if (text.isEmpty()) { if (check != null) check.cancel(false); rest(); } else heard(text, t, check);
            if (!stream()) compare(text, sound);
        }
        @Override public synchronized void close() {
            closed = true; main.removeCallbacks(flush); mic.close(); link.forget();
            if (session != null) session.close(); session = null;
        }
    }
    /** One streaming connection of LiveHearing: Gemini's session or StreamEar's socket. */
    private interface Stream {
        void connect(); boolean send(org.json.JSONObject m); void close();
        boolean established();
        /** The key or its credits were refused (Scribe, GPT). */
        boolean refused();
        /** The request's shape was refused (Scribe, GPT). */
        boolean broken();
    }
    /** An utterance said while its connection opened is waited for this long after it ended (the held voice goes once it opens). */
    static final long OPEN_WAIT_MS = 6_000;
    /** A lost utterance written by a backup is still done this long after it ended (later: dropped, as a tunnel's is). */
    static final long ONCE_FRESH_MS = 12_000;
    /** How long Scribe's and GPT's final words are waited for after an utterance ends (their words so far after that). */
    static final long STREAM_WAIT_MS = 2_500;
    /** Scribe's or GPT's key, read where its socket opens (tests: no AndroidKeyStore to open a saved one). */
    static volatile java.util.function.BiFunction<AppStore, String, String> streamKeys =
        (store, which) -> VoiceControl.STT_SCRIBE.equals(which) ? store.elevenlabs.key() : OpenAiVoices.key(store);
    private String streamKey(String which) { return streamKeys.apply(store, which); }
    /** Scribe's or GPT's stream could not be used: the same recognizer per utterance for the rest of this run, said once. */
    private final java.util.Set<String> perUtterance = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private void streamDown(String which, String reason) {
        main.post(() -> {
            if (!running) return;
            long mine = epoch;
            perUtterance.add(which);
            Hearing h = hearing; hearing = null; if (h != null) h.close();
            String line = LiveTranscribe.perUtterance(VoiceControl.STT_SCRIBE.equals(which) ? LiveTranscribe.Kind.SCRIBE : LiveTranscribe.Kind.GPT, reason);
            store.phoneLog("  · 음성조작 · " + line);
            show(line, "");
            hear(which, mine);
        });
    }

    /** 받아쓰기 비교 (core/VoiceControl.Compare): Whisper beside Gemini, its own thread, never acted on. */
    private final VoiceControl.Compare compared = new VoiceControl.Compare();
    private final ExecutorService beside = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-voice-compare"); t.setDaemon(true); return t; });
    /**
     * The utterance Gemini just wrote (or did not: gemini "") sent to Groq Whisper too, with the same hints Whisper hears with
     * when chosen, and both written side by side in the phone's log ("받아쓰기 비교 · Gemini ‘일본어로 바꿔줘.’ · Whisper
     * ‘일봉으로 바꿔줘’ · 다름"): how to tell which hears 준 better in the car. Only with Groq connected, within its free limits.
     */
    private void compare(String gemini, byte[] pcm) {
        if (pcm == null || pcm.length == 0 || !store.groq.connected()) return;
        long ms = pcm.length * 1000L / (16000 * 2);
        if (!compared.take(java.time.LocalDate.now().toString(), SystemClock.uptimeMillis(), ms)) return;
        try {
            beside.execute(() -> {
                try {
                    long began = SystemClock.uptimeMillis();
                    String whisper = GroqWork.words(wav(pcm), VoiceControl.whisperPrompt(sttHints()), new java.util.concurrent.atomic.AtomicReference<>());
                    if (whisper != null && !(whisper.isBlank() && gemini.isBlank())) store.phoneLog("  · " + VoiceControl.compareLine(gemini, whisper, SystemClock.uptimeMillis() - began));
                } catch (Exception failed) { /* the comparison is only for the log */ }
                finally { compared.done(); }
            });
        } catch (java.util.concurrent.RejectedExecutionException ended) { compared.done(); }
    }
    /** 16 kHz 16-bit mono sound as a WAV. */
    static byte[] wav(byte[] pcm) {
        byte[] out = new byte[44 + pcm.length];
        System.arraycopy(wavHeader(pcm.length), 0, out, 0, 44); System.arraycopy(pcm, 0, out, 44, pcm.length);
        return out;
    }
    /** Groq Whisper (free): each utterance the gate lets through, as a WAV file, written out when the gate closes. */
    /**
     * One utterance at a time: the voice gate closes it, and its sound goes up as a WAV to Groq Whisper, to ElevenLabs Scribe
     * (the user's key, core/Scribe) or to GPT Transcribe (the OpenAI API key, core/OpenAiVoice: the words of the moment as
     * keywords); a refusal for good hears another way from then (sttDown).
     */
    private final class WhisperHearing implements Hearing {
        private final String which;
        /** Only one utterance another hearing lost, written after it was said: dropped when the words come too late. */
        private final boolean once;
        WhisperHearing(String which) { this(which, false); }
        WhisperHearing(String which, boolean once) { this.which = which; this.once = once; }
        /** The words of one utterance, unless they are of one heard for another hearing and came too late (never done long after). */
        private void take(String text, VoiceSteps.Timing t, java.util.concurrent.Future<VoiceCheck> check) {
            if (once && t != null && t.closed >= 0 && clock.getAsLong() - t.closed > ONCE_FRESH_MS) {
                store.phoneLog("  · 음성조작 · 백업이 " + (clock.getAsLong() - t.closed) / 1000 + "초 늦게 받아써서 넘김 · " + text);
                if (check != null) check.cancel(false);
                rest(); return;
            }
            heard(text, t, check);
        }
        private final Mic mic = new Mic(this::frame, this::hushed);
        private final SpeechGate gate = SpeechGate.voice(100, VoiceSteps.HANG_MS);
        private ByteArrayOutputStream utterance = new ByteArrayOutputStream();
        private VoiceSteps.Timing timing;
        private volatile boolean closed;
        @Override public void start() throws Exception { mic.start(); }
        private synchronized void frame(byte[] pcm) {
            if (closed) return;
            SpeechGate.Step step = gate.push(pcm);
            if (step.opened()) { hearing(); timing = began(); warm(); }
            for (byte[] f : step.send()) utterance.write(f, 0, f.length);
            if (step.closed()) finish();
        }
        /** The sound stopped coming (another app took the microphone): an open utterance ends here. */
        private synchronized void hushed() { if (!closed && gate.close()) finish(); }
        private void finish() {
            VoiceSteps.Timing t = ended(timing); timing = null;
            byte[] audio = utterance.toByteArray(); utterance = new ByteArrayOutputStream();
            if (audio.length < 16000 * 2 * 4 / 10) { rest(); return; }
            stage(VoiceSteps.Stage.TRANSCRIBING, "");
            java.util.concurrent.Future<VoiceCheck> check = ownerCheck(audio);
            work.execute(() -> transcribe(audio, t, check));
        }
        private void transcribe(byte[] pcm, VoiceSteps.Timing t, java.util.concurrent.Future<VoiceCheck> check) {
            if (closed || commandEditor != null || t.speech >= 0 && t.speech <= voiceResumedAt) {
                if (check != null) check.cancel(false);
                return;
            }
            if (VoiceControl.STT_SCRIBE.equals(which)) { scribe(pcm, t, check); return; }
            if (VoiceControl.STT_GPT.equals(which)) { gpt(pcm, t, check); return; }
            try {
                // Told the words of the moment first (the app in front, a chart app's candles, the saved places), in Korean;
                // Whisper's words for silence and a short clip that gave its prompt back are nothing (GroqWork.words).
                String text = GroqWork.words(wav(pcm), VoiceControl.whisperPrompt(sttHints()), cancel);
                if (text == null) { failed(VoiceControl.WHISPER_DOWN, ""); return; }
                if (closed) return;
                if (text.isBlank()) { rest(); return; }
                take(text.replace('\n', ' ').strip(), t, check);
            } catch (Exception failed) { if (!closed) failed("받아쓰지 못했어요 · " + friendly(failed, "연결을 확인해 주세요"), ""); }
        }
        /** The utterance by Scribe: its words heard as any recognizer's; a refusal said (for good: another recognizer from now). */
        private void scribe(byte[] pcm, VoiceSteps.Timing t, java.util.concurrent.Future<VoiceCheck> check) {
            byte[] audio = pcm.length > dev.jun.gyeot.core.Scribe.MOST_BYTES ? java.util.Arrays.copyOf(pcm, dev.jun.gyeot.core.Scribe.MOST_BYTES) : pcm;
            byte[] wav = new byte[44 + audio.length];
            System.arraycopy(wavHeader(audio.length), 0, wav, 0, 44); System.arraycopy(audio, 0, wav, 44, audio.length);
            try {
                String text = store.elevenlabs.transcribe(wav, cancel);
                if (closed) return;
                if (text.isEmpty()) { rest(); return; }
                take(text, t, check);
            } catch (dev.jun.gyeot.core.Scribe.Refused no) {
                if (closed) return;
                if (no.kind.lasting()) scribeDown(no.getMessage());
                else { store.phoneLog("  · 음성조작 · " + no.getMessage()); failed(no.getMessage(), ""); }
            } catch (Exception failed) { if (!closed) failed("받아쓰지 못했어요 · " + friendly(failed, "연결을 확인해 주세요"), ""); }
        }
        /** The utterance by GPT Transcribe, told the app in front, a chart's candles and the saved places as keywords. */
        private void gpt(byte[] pcm, VoiceSteps.Timing t, java.util.concurrent.Future<VoiceCheck> check) {
            byte[] audio = pcm.length > dev.jun.gyeot.core.OpenAiVoice.MOST_BYTES ? java.util.Arrays.copyOf(pcm, dev.jun.gyeot.core.OpenAiVoice.MOST_BYTES) : pcm;
            try {
                String text = OpenAiVoices.transcribe(store, wav(audio), sttHints(), cancel);
                if (closed) return;
                if (text.isEmpty()) { rest(); return; }
                take(text, t, check);
            } catch (dev.jun.gyeot.core.OpenAiVoice.Refused no) {
                if (closed) return;
                if (no.kind.lasting()) sttDown(VoiceControl.STT_GPT, no.getMessage());
                else { store.phoneLog("  · 음성조작 · " + no.getMessage()); failed(no.getMessage(), ""); }
            } catch (Exception failed) { if (!closed) failed("받아쓰지 못했어요 · " + friendly(failed, "연결을 확인해 주세요"), ""); }
        }
        @Override public synchronized void close() { closed = true; mic.close(); }
    }

    /**
     * The phone's own recognizer: one listening after another while the mode is on (no Gemini key, no Groq). It runs in another
     * app's process, so while the app in front records Android may give it only silence: three empty listenings in a row while
     * a silenced capture is listed (core/MicShare.Recognizer) and the mode's own microphone hears instead through Groq Whisper
     * (free; Android shares the microphone with the capture started last), said once; without Whisper the bubble says why and
     * keeps 마이크 막힘 until words come again. Never the paid Gemini key by itself (준 chose this recognizer).
     */
    private final class PhoneHearing implements Hearing {
        private SpeechInput.Ear ear;
        private boolean closed, began, mutedSeen;
        private final MicShare.Recognizer muted = new MicShare.Recognizer();
        private VoiceSteps.Timing timing;
        /** Looks for a silenced capture while it listens (the recognizer's is gone by the time it says it heard nothing). */
        private final Runnable look = () -> { if (!closed && silencedListed()) mutedSeen = true; };
        @Override public void start() { main.post(this::listen); }
        private void listen() {
            if (closed) return;
            long listeningSince = clock.getAsLong();
            SpeechInput.Ear e = SpeechInput.DEVICE.open(VoiceControlService.this, sttHints()); ear = e; began = false; mutedSeen = false; timing = null;
            e.start(new SpeechInput.Listener() {
                @Override public void ready() { if (closed) return; main.removeCallbacks(look); main.postDelayed(look, 700); main.postDelayed(look, 1_600); }
                @Override public void partial(String words) { if (closed) return; if (!began) { began = true; timing = began(); } hearing(); }
                @Override public void ended() { if (closed) return; timing = VoiceControlService.ended(timing); stage(VoiceSteps.Stage.TRANSCRIBING, ""); }
                @Override public void heard(String words) {
                    if (closed) return;
                    e.close(); muted.heard(); VoiceSteps.Timing t = timing; timing = null;
                    if (micBlocked) { blocked(false); show("다시 들려요", ""); }
                    if (t == null) t = new VoiceSteps.Timing();
                    if (t.speech < 0) t.speech = listeningSince;
                    VoiceControlService.this.heard(words, VoiceControlService.ended(t)); again(300);
                }
                @Override public void failed(String reason) { if (closed) return; boolean seen = seen(); e.close(); timing = null; rest(); if (!cannotHear(seen)) again(1500); }
                @Override public void silent(String reason) { if (closed) return; boolean seen = seen(); e.close(); timing = null; rest(); if (!cannotHear(seen)) again(200); }
            });
        }
        private boolean seen() { main.removeCallbacks(look); return mutedSeen || silencedListed(); }
        /** Another empty listening: true when it switched to the mode's own microphone (Android silenced the recognizer). */
        private boolean cannotHear(boolean silencedSeen) {
            if (!muted.empty(silencedSeen)) return false;
            String next = MicShare.fallback(usable(VoiceControl.STT_WHISPER)).isEmpty() ? "" : VoiceControl.STT_WHISPER;
            store.phoneLog(MicShare.log("휴대폰 인식기가 빈 소리만 받음", true, false, othersRecording(), PhoneService.connected(), "휴대폰 인식기") + (next.isEmpty() ? "" : " → " + VoiceControl.sttShort(next)));
            if (next.isEmpty()) {
                if (!micBlocked) { blocked(true); String line = MicShare.line(PhoneService.connected()); show(line, "", VoiceControlBubble.SHOWN_MS * 3, true); aloud(line); }
                return false;
            }
            long mine = epoch;
            main.post(() -> {
                if (!running || epoch != mine || hearing != PhoneHearing.this) return;
                close(); hearing = null;
                show("다른 앱이 마이크를 써서 " + VoiceControl.sttShort(next) + "로 들어요", "");
                hear(next, mine);
            });
            return true;
        }
        private void again(long ms) { main.postDelayed(() -> { if (!closed) listen(); }, ms); }
        @Override public void close() { closed = true; main.post(() -> { main.removeCallbacks(look); if (ear != null) ear.close(); ear = null; }); }
    }

    /** A 16 kHz mono 16-bit WAV header for pcm bytes. */
    static byte[] wavHeader(int bytes) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVE".getBytes()).put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
            .putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(bytes);
        return b.array();
    }
}
