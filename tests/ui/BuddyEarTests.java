package dev.jun.gyeot;

import dev.jun.gyeot.core.GeminiProtocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import dev.jun.gyeot.core.NowPlaying;
import dev.jun.gyeot.core.OwnerVoice;
import dev.jun.gyeot.core.WorkBook;
import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/**
 * 퍼레's voice talk on Gemini Transcribe Live 1 with 음성조작's 내 목소리 (준, 2026-12-05: "트랜스크라이브라이브랑 타입캐스트
 * 조합가자", "퍼레에게도 음성조작에 있는 내목소리를 인식 기능연결하자 / 내목소리가 아니면 대화는 가능하지만 폰조작에 제약이 있는 것 /
 * 그리고 우리 대장님이 아니네라고 인지하기"), with a fake Live connection, a fake microphone and a fake speaker model: the sound
 * goes to Gemini as it is said and its words reach the brain; the owner's voice may do things, another voice only talks
 * (no phone actions, its own talk kept, 퍼레 told to notice); a refused key falls to Whisper. Also 퍼레's brain (never
 * Antigravity: "안티그래비티 없애고 내가 선택한 모델로 바로 적용"; the chosen model answers what needs thought after the quick brain's
 * first word: "반사두뇌 아이디어 괜춘"; Grok 4.7 as its backup: "백업으로 그록 4.7") and the song playing now in what 퍼레 reads
 * ("음악틀어주면 그 노래에 대해 이야기 나눌 수도 있고").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BuddyEarTests {
    private final BuddyEar.Opener realOpener = BuddyEar.opener;
    private final BuddyVoice.Mic realMic = BuddyVoice.mic;
    private final java.util.function.Function<AppStore, String> realKey = BuddyVoice.geminiKey;
    private final java.util.function.BiConsumer<android.content.Context, BuddyTalk.Ask> realBrain = BuddyVoice.brain;
    private final OwnerVoiceModel.Opener realModel = OwnerVoiceModel.opener;
    private final GroqWork.Net realNet = GroqWork.net;
    private final BuddyTalk.CustomAsk realAsk = BuddyTalk.customAsk;
    private final ElevenLabsAccount.Net realEleven = ElevenLabsAccount.net;
    private final OpenAiVoices.Net realOpenAi = OpenAiVoices.net;
    private final java.util.function.BiConsumer<AppStore, String> realWarmer = BuddyTalk.warmer;

    @After public void putBack() {
        BuddyEar.opener = realOpener; BuddyVoice.mic = realMic; BuddyVoice.geminiKey = realKey; BuddyVoice.brain = realBrain;
        OwnerVoiceModel.opener = realModel; GroqWork.net = realNet; BuddyTalk.customAsk = realAsk; BuddyTalk.songs = null;
        ElevenLabsAccount.net = realEleven; OpenAiVoices.net = realOpenAi; BuddyTalk.warmer = realWarmer;
        android.app.Application app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("secret", 0).edit().remove(SecretStore.ELEVENLABS).remove(SecretStore.OPENAI_API).remove(SecretStore.TYPECAST).commit();
        OwnerVoiceModel.forget(app); OwnerVoiceModel.deleteModel(app);
    }

    /** One Live connection as the test plays it: what went out, and the listener to answer on. */
    static final class FakeLink implements BuddyEar.Link {
        final String key; final boolean plain; final GeminiSession.Listener listener;
        final List<JSONObject> sent = new CopyOnWriteArrayList<>();
        volatile boolean connected, closed;
        FakeLink(String key, boolean plain, GeminiSession.Listener listener) { this.key = key; this.plain = plain; this.listener = listener; }
        @Override public void connect() { connected = true; }
        @Override public boolean send(JSONObject m) { sent.add(m); return true; }
        @Override public void close() { closed = true; }
        int audio() { int n = 0; for (JSONObject m : sent) if (m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").has("audio")) n++; return n; }
        boolean ended() { for (JSONObject m : sent) if (m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").optBoolean("audioStreamEnd")) return true; return false; }
    }
    /** The microphone as the test plays it: the Heard of each start. */
    private final List<VoiceCapture.Heard> heard = new CopyOnWriteArrayList<>();
    private final List<FakeLink> links = new CopyOnWriteArrayList<>();
    private final List<BuddyTalk.Ask> asks = new CopyOnWriteArrayList<>();
    private final ConcurrentLinkedDeque<float[]> voices = new ConcurrentLinkedDeque<>();

    private static void settle(BooleanSupplier until) {
        for (int i = 0; i < 300 && !until.getAsBoolean(); i++) {
            try { Thread.sleep(10); } catch (InterruptedException e) { return; }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
        }
    }
    /** 1.5 s of a voice (a 220 Hz tone, loud enough to count as voiced). */
    private static short[] voice() {
        short[] s = new short[24_000];
        for (int i = 0; i < s.length; i++) s[i] = (short) (9000 * Math.sin(i * 2 * Math.PI * 220 / 16000.0));
        return s;
    }
    /** One utterance through the fake microphone: its sound as it is said, then the whole of it. */
    private static void say(VoiceCapture.Heard h, short[] pcm) {
        h.began();
        for (int i = 0; i < pcm.length; i += 800) { int n = Math.min(800, pcm.length - i); h.audio(java.util.Arrays.copyOfRange(pcm, i, i + n), n); }
        h.speech(pcm);
    }
    private GyeotApp setUp(boolean enrolled) throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        // A Gemini key is kept (only that it is there is read; the test hands the key itself).
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.GEMINI, "iv:sealed").commit();
        BuddyVoice.geminiKey = s -> "test-gemini-key";
        BuddyEar.opener = (key, plain, listener) -> { FakeLink l = new FakeLink(key, plain, listener); links.add(l); return l; };
        BuddyVoice.mic = (waitMs, h) -> { heard.add(h); return new VoiceCapture(); };
        BuddyVoice.brain = (c, ask) -> asks.add(ask);
        if (enrolled) {
            File m = OwnerVoiceModel.model(app); m.getParentFile().mkdirs();
            try (RandomAccessFile r = new RandomAccessFile(m, "rw")) { r.setLength(OwnerVoice.MODEL_BYTES); }
            OwnerVoiceModel.save(app, new OwnerVoice.Profile(List.of(OwnerVoiceTests.voice(1, 0.12f), OwnerVoiceTests.voice(1, 0.08f), OwnerVoiceTests.voice(1, 0.1f))));
            OwnerVoiceModel.opener = c -> features -> { float[] v = voices.poll(); return v == null ? OwnerVoiceTests.MINE.clone() : v; };
        }
        return app;
    }

    /**
     * The words come from Gemini as they are said; the owner's voice (내 목소리, enrolled) may do things; another voice talks
     * only: no phone actions, a talk of its own that goes on with it, and 퍼레 is told it is not 대장님 and to say it noticed.
     */
    @Test public void geminiHearsAndAGuestOnlyTalks() throws Exception {
        GyeotApp app = setUp(true);
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            assertEquals("퍼레's own ear listens (the Gemini key is there)", 1, heard.size());

            // 대장님: the sound goes out as it is said, the connection opens once, its words reach the brain.
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            assertEquals("the key handed to the connection", "test-gemini-key", link.key);
            assertFalse("Korean first", link.plain);
            assertEquals("nothing out before it opened", 0, link.audio());
            link.listener.ready();
            assertTrue("the held sound goes out once it opens: " + link.audio(), link.audio() >= 3);
            assertTrue("the utterance's end went out", link.ended());
            link.listener.transcript("오늘 기분", false);
            link.listener.transcript("어때", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 1);
            assertEquals(1, asks.size());
            assertEquals("오늘 기분 어때", asks.get(0).said());
            assertFalse("the owner's voice", asks.get(0).guest());
            assertNotNull("the owner's words may do a thing", asks.get(0).doIt());

            // Another voice: talked to, never a thing on the phone.
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            voices.add(OwnerVoiceTests.THEIRS.clone());
            say(heard.get(1), voice());
            settle(() -> link.sent.stream().filter(m -> m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").optBoolean("audioStreamEnd")).count() == 2);
            assertEquals("one connection for the talk", 1, links.size());
            link.listener.transcript("엄마한테 전화해 줘", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 2);
            assertEquals("엄마한테 전화해 줘", asks.get(1).said());
            assertTrue("not 대장님's voice", asks.get(1).guest());
            assertNull("a guest's words never do a thing on the phone", asks.get(1).doIt());
            assertTrue("the talk before is not the guest's", asks.get(1).turns().isEmpty());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("· 퍼레 음성 · 내 목소리가 아님 "));
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("손님 목소리라 대화만"));
            assertFalse("음성조작's words are not 퍼레's", app.store().phoneLogText().contains("퍼레 음성 ·   · 음성조작"));

            // The guest goes on: their own talk is kept with them.
            asks.get(1).done().accept("");
            settle(() -> heard.size() == 3);
            voices.add(OwnerVoiceTests.THEIRS.clone());
            say(heard.get(2), voice());
            settle(() -> link.sent.stream().filter(m -> m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").optBoolean("audioStreamEnd")).count() == 3);
            link.listener.transcript("너 이름이 뭐야", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 3);
            assertTrue(asks.get(2).guest());
            assertTrue("the guest's own talk goes on: " + asks.get(2).turns().size(), asks.get(2).turns().stream().anyMatch(t -> t[1].equals("엄마한테 전화해 줘")));
        } finally { talk.stop(); }
        // 퍼레 is told who it hears and what a guest may ask.
        String rules = BuddyPrompt.voiceRules("너는 퍼레야.", "대장님", true);
        assertTrue(rules, rules.contains("불확실할 때는 누구인지 단정하지 말고"));
        assertTrue(rules, rules.contains("대장님 목소리로만 할 수 있다고"));
        assertFalse("not for the owner", BuddyPrompt.voiceRules("너는 퍼레야.", "대장님", false).contains("목소리가 아니네"));
    }

    /**
     * 준's log 2026-12-11 14:21 ("딜레이가 ㄷㄷ"): "글자로 0.7초(Gemini) · 대답 2.4초 … ChatGPT · GPT-6-Luna · 2.2초", the words held
     * for "내 목소리 0.47 · 480ms" begun only at the end. Now whose voice it is is checked where the voice stopped (Utterance.pause)
     * and that check is the turn's when nothing was said after it: one check, none at the end; a voice that went on after a
     * stop is checked again at the end. The chosen AI's connection is opened while the words are said.
     */
    @Test public void whoseVoiceIsCheckedWhereTheVoiceStoppedAndTheAiIsOpenedAhead() throws Exception {
        GyeotApp app = setUp(true);
        AppStore store = app.store();
        connectGpt(store);
        ScopedModels.buddy(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "");
        assertEquals(BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        List<String> warmed = new CopyOnWriteArrayList<>();
        BuddyTalk.warmer = (st, engine) -> warmed.add(engine);
        java.util.concurrent.atomic.AtomicInteger runs = new java.util.concurrent.atomic.AtomicInteger();
        OwnerVoiceModel.opener = c -> features -> { runs.incrementAndGet(); return OwnerVoiceTests.MINE.clone(); };
        BuddyVoice talk = new BuddyVoice(app, store);
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            VoiceCapture.Heard h = heard.get(0);
            short[] pcm = voice(), stop = java.util.Arrays.copyOf(pcm, pcm.length - 1600);
            h.began();
            settle(() -> warmed.contains(WorkBook.CHATGPT));
            assertTrue("the chosen AI opened while the words are said: " + warmed, warmed.contains(WorkBook.CHATGPT));
            for (int i = 0; i < pcm.length; i += 800) { int n = Math.min(800, pcm.length - i); h.audio(java.util.Arrays.copyOfRange(pcm, i, i + n), n); }
            h.paused(stop);
            settle(() -> runs.get() == 1);
            assertEquals("whose voice, checked where it stopped", 1, runs.get());
            h.speech(pcm, stop);
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            link.listener.transcript("오늘 기분 어때", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 1);
            assertEquals("오늘 기분 어때", asks.get(0).said());
            assertFalse("대장님", asks.get(0).guest());
            assertEquals("the stop's check is the turn's: none at the end", 1, runs.get());
            String log = store.phoneLogText();
            assertEquals(log, 1, log.split("말이 멈출 때 미리", -1).length - 1);

            // Said on after a stop: that check is not the turn's, the end checks its own (its line once, not the stop's).
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            VoiceCapture.Heard h2 = heard.get(1);
            h2.began();
            for (int i = 0; i < pcm.length; i += 800) { int n = Math.min(800, pcm.length - i); h2.audio(java.util.Arrays.copyOfRange(pcm, i, i + n), n); }
            h2.paused(java.util.Arrays.copyOf(pcm, 8000));
            settle(() -> runs.get() == 2);
            h2.speech(pcm, stop);
            settle(() -> runs.get() == 3);
            assertEquals("the end checked its own", 3, runs.get());
            settle(() -> ends(link) == 2);
            link.listener.transcript("그래서 뭐 해", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 2);
            assertFalse(asks.get(1).guest());
            String after = store.phoneLogText();
            assertEquals("the dropped stop's line is not logged: " + after, 1, after.split("말이 멈출 때 미리", -1).length - 1);
        } finally { talk.stop(); }
    }

    /**
     * The voice turn's ask (준, 2026-12-11 "딜레이가 ㄷㄷ"): with no level chosen for 퍼레's model it asks at Low, a level chosen
     * stands; the request keeps its connection open for the next turn (OpenAiAccount.Http.KEEP), and the timing line says the
     * level, the first letters and the end.
     */
    @Test public void aVoiceTurnAsksAtLowOnAKeptConnection() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = app.store();
        connectGpt(store);
        ScopedModels.buddy(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "");
        app.getSharedPreferences("buddyTalk", android.content.Context.MODE_PRIVATE).edit().putString("dreamt", java.time.LocalDate.now().toString()).commit();
        List<String> efforts = new CopyOnWriteArrayList<>(); List<Boolean> kept = new CopyOnWriteArrayList<>();
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> {
            efforts.add(String.valueOf(BuddyTalk.EFFORT.get())); kept.add(OpenAiAccount.Http.KEEP.get());
            Thread.sleep(50);
            onText.accept("좋아! ");
            onText.accept("오늘은 하늘이 맑대.");
            return "좋아! 오늘은 하늘이 맑대.";
        };
        java.util.concurrent.atomic.AtomicReference<String> said = new java.util.concurrent.atomic.AtomicReference<>();
        BuddyTalk.reply(app, new BuddyTalk.Ask("오늘 기분 어때?", List.of(), false, a -> {}, p -> {}, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals("좋아! 오늘은 하늘이 맑대.", said.get());
        assertEquals("기본 on GPT-6.1-Sol (Medium): Low for the voice", List.of("low"), efforts);
        assertEquals("the connection is kept", List.of(true), kept);
        assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.startsWith("ChatGPT") && BuddyTalk.answeredBy.contains(" · 낮음 · 첫 글자 ") && BuddyTalk.answeredBy.contains(" · 끝 "));
        assertFalse("nothing left on the thread", OpenAiAccount.Http.KEEP.get());

        // A level chosen stands.
        ScopedModels.buddy(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "high");
        efforts.clear(); said.set(null);
        BuddyTalk.reply(app, new BuddyTalk.Ask("오늘 기분 어때?", List.of(), false, a -> {}, p -> {}, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals(List.of("high"), efforts);
        assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.contains(" · 높음 · "));
    }

    /**
     * 준, 2026-12-06 (a screenshot and the phone's log): "내 목소리가 누구게?" played the song '나는 누구', "대장님이야 아니야?"
     * got a guess, and a second of the user's own voice over the song was "내 목소리가 아님 0.01 … 손님 목소리라 대화만". Asked
     * whose voice it is, 퍼레 answers from the phone's verdict for that turn with no brain; a voice too short to tell is not
     * called a guest's (the talk goes on as it was, and the brain is told it could not be told); another voice long enough
     * is, and hears so.
     */
    @Test public void whoseVoiceItIsIsAnsweredFromThePhonesVerdict() throws Exception {
        GyeotApp app = setUp(true);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.KOREAN);
        BuddyVoice talk = new BuddyVoice(app, app.store());
        java.lang.reflect.Field turnsField = BuddyVoice.class.getDeclaredField("turns"); turnsField.setAccessible(true);
        @SuppressWarnings("unchecked") List<String[]> turns = (List<String[]>) turnsField.get(talk);
        java.util.function.Predicate<String> said = words -> turns.stream().anyMatch(t -> "assistant".equals(t[0]) && t[1].contains(words));
        java.util.function.IntSupplier ends = () -> links.isEmpty() ? 0 : (int) links.get(0).sent.stream().filter(m -> m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").optBoolean("audioStreamEnd")).count();
        // The phone's voice comes up when 퍼레 has something to say (Robolectric never says so itself).
        Runnable spoken = () -> { android.speech.tts.TextToSpeech tts = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance(); if (tts != null && shadowOf(tts).getOnInitListener() != null) shadowOf(tts).getOnInitListener().onInit(android.speech.tts.TextToSpeech.SUCCESS); };
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);

            // 대장님 asks whose voice it is: the verdict, in 퍼레's words; no brain, so no song is played for "누구게".
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            link.listener.transcript("내 목소리가 누구게?", false);
            link.listener.utteranceComplete();
            settle(() -> said.test("대장님"));
            assertTrue(turns.stream().map(t -> t[0] + ":" + t[1]).collect(java.util.stream.Collectors.toList()).toString(), said.test("대장님 목소리 맞아! 딱 알아봤지~"));
            assertTrue("no brain asked", asks.isEmpty());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("누구 목소리인지 물어서 휴대폰의 판단으로 답함 (OWNER)"));
            spoken.run();
            settle(() -> heard.size() == 2);
            assertEquals("it listens again after its answer", 2, heard.size());

            // A short, different-sounding request after an owner turn has no authority.
            voices.add(OwnerVoiceTests.THEIRS.clone());
            say(heard.get(1), java.util.Arrays.copyOf(voice(), 14_400));
            settle(() -> ends.getAsInt() == 2);
            link.listener.transcript("엄마한테 전화해 줘", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 1);
            assertEquals(1, asks.size());
            assertTrue("no owner permissions inherited from the preceding turn", asks.get(0).guest());
            assertNull("no phone action callback for the disguised voice", asks.get(0).doIt());
            assertTrue("owner history is private", asks.get(0).turns().isEmpty());
            assertEquals("목소리: 방금 말은 누구 목소리인지 가리지 못했어(짧거나 다른 소리가 섞임).", asks.get(0).voice());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("이번 목소리 미확인 · 대화만"));

            // Another voice, long enough to tell, asks: it hears that it does not sound like 대장님 (no brain, nothing of the owner's).
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 3);
            voices.add(OwnerVoiceTests.THEIRS.clone());
            say(heard.get(2), voice());
            settle(() -> ends.getAsInt() == 3);
            link.listener.transcript("대장님이야 아니야?", false);
            link.listener.utteranceComplete();
            settle(() -> said.test("목소리가 아닌 것 같은데"));
            assertTrue(turns.stream().map(t -> t[0] + ":" + t[1]).collect(java.util.stream.Collectors.toList()).toString(), said.test("어라, 대장님 목소리가 아닌 것 같은데? 맞다면 한 번만 더 말해 줘."));
            assertEquals("still no brain for the question", 1, asks.size());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("누구 목소리인지 물어서 휴대폰의 판단으로 답함 (OTHER)"));
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("손님 목소리라 대화만"));
        } finally { talk.stop(); }
        // The brain's own rule and line, for the same question in other words.
        String rules = BuddyPrompt.voiceRules("너는 퍼레야.", "대장님", false);
        assertTrue(rules, rules.contains("'목소리:' 줄에 적힌 대로만 답해"));
        assertTrue(rules, rules.contains("노래를 틀거나 다른 일을 하지 마"));
        String input = BuddyTalk.replyInput(app, "누가 말하는 것 같아?", List.of(), false, "", dev.jun.gyeot.core.VoiceWho.line(dev.jun.gyeot.core.VoiceWho.Kind.OWNER, "대장님"));
        assertTrue(input, input.contains("목소리: 방금 말은 등록된 대장님 목소리와 같아.\n"));
        assertFalse("nothing to tell, no line", BuddyTalk.replyInput(app, "안녕", List.of(), false, "").contains("목소리:"));
    }

    /**
     * 준, 2026-12-10: "타입캐스트 소진시에는 퍼레가 그걸 알리고 음성이 아닌 말풍선으로 답하는걸로": with Typecast connected and the
     * month's credits used up, 퍼레's answer comes in its bubble with no voice (not the phone's voice): first, once a talk, a
     * notice in the bubble that says why ("notice": not kept as its words), then the answer; the next answer in the same talk
     * has no notice again.
     */
    @Test public void spentTypecastAnswersInTheBubbleAndSaysSoOnce() throws Exception {
        GyeotApp app = setUp(false);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.KOREAN);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.TYPECAST, "iv:sealed").commit();
        app.store().settings.edit().putString("typecastVoice", "{\"id\":\"tc_test\"}")
            .putString("typecastMonth", dev.jun.gyeot.core.TypecastCycle.key(java.time.LocalDate.now())).putInt("typecastUsed", TypecastAccount.FREE).commit();
        assertTrue(app.store().typecast.connected());
        assertFalse("the month's credits are used up", app.store().typecast.fits(1));
        List<String> states = new CopyOnWriteArrayList<>();
        BuddyVoice talk = new BuddyVoice(app, app.store());
        java.util.function.Supplier<Long> notices = () -> states.stream().filter(x -> x.startsWith("notice:")).count();
        try {
            talk.attach((state, text) -> states.add(state + ":" + text), then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            link.listener.transcript("안녕", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 1);
            asks.get(0).done().accept("안녕! 오늘 기분 어때?");
            settle(() -> notices.get() == 1);
            settle(() -> states.contains("speaking:안녕! 오늘 기분 어때?"));
            assertEquals("the notice once · " + states, 1L, (long) notices.get());
            String notice = states.stream().filter(x -> x.startsWith("notice:")).findFirst().orElse("");
            assertTrue(notice, notice.contains("타입캐스트 크레딧을 다 써서") && notice.contains("말풍선"));
            assertTrue("the notice before the answer · " + states, states.indexOf(notice) < states.indexOf("speaking:안녕! 오늘 기분 어때?"));
            android.speech.tts.TextToSpeech tts = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertTrue("not the phone's voice", tts == null || shadowOf(tts).getLastSpokenText() == null);
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("타입캐스트 크레딧을 다 써서 목소리 없이 말풍선으로 답함"));
            // It listens again after the answer; the next answer comes in the bubble with no notice.
            settle(() -> heard.size() == 2);
            assertEquals(2, heard.size());
            say(heard.get(1), voice());
            settle(() -> ends(link) == 2);
            link.listener.transcript("좋아", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 2);
            asks.get(1).done().accept("나도 좋아.");
            settle(() -> states.contains("speaking:나도 좋아."));
            assertTrue(states.toString(), states.contains("speaking:나도 좋아."));
            assertEquals("no notice again in the same talk", 1L, (long) notices.get());
            tts = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance();
            assertTrue("still not the phone's voice", tts == null || shadowOf(tts).getLastSpokenText() == null);
        } finally { talk.stop(); }
        assertEquals("타입캐스트 크레딧을 다 써서 목소리 대신 말풍선으로 답할게! 12월 26일에 다시 채워져.", BuddyVoice.spentNotice("12월 26일"));
    }

    /** A sound of n samples (16 kHz) of a voice. */
    private static short[] voice(int n) { return java.util.Arrays.copyOf(voice(), n); }
    private static int ends(FakeLink link) { return (int) link.sent.stream().filter(m -> m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").optBoolean("audioStreamEnd")).count(); }

    /**
     * 준, 2026-12-06 05:40~05:42 over an app ("앱 위에 있을때 자꾸 혼자이야기해 내가 아무 이야기도 안했는데 자꾸 인식"): a voice
     * unlike his (0.01~0.06), Gemini open and given all of it wrote nothing ("답 없음 1.9초"), Whisper wrote words of its own
     * into the same sound and 퍼레 answered them as a guest's, five times. Now such a sound is no speech: no Whisper request,
     * no answer, and the verdict before it stays (his short "응" after it is still his). His own voice with no words from
     * Gemini still goes to Whisper (a short word is sometimes missed), but Whisper's inventions there are no words. Whisper
     * is asked beside Gemini now (whisperHearsBesideGeminiWhenNoWordCame), once the voice is told not to be another's: the
     * app's sounds still never reach it.
     */
    @Test public void aSoundWithNoWordsIsNotAnsweredAsAGuest() throws Exception {
        GyeotApp app = setUp(true);
        BrowserModelTests.groq(app.store());
        List<String> urls = new CopyOnWriteArrayList<>();
        ConcurrentLinkedDeque<String> whisper = new ConcurrentLinkedDeque<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            urls.add(url);
            String text = whisper.poll();
            return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("text", text == null ? "오늘 뉴스 좀 알려 줘" : text).toString());
        };
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            // 대장님 first (said before the connection opened: Whisper, asked beside it, has the words first).
            whisper.add("안녕");
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected && asks.size() == 1);
            FakeLink link = links.get(0);
            assertEquals(1, asks.size());
            assertEquals("안녕", asks.get(0).said());
            assertFalse(asks.get(0).guest());
            // The connection opens after its words were taken: its sound is not sent late (it would be written into the next
            // utterance's words), and Gemini's late words for it are not a second turn.
            link.listener.ready();
            assertEquals("the sound of an utterance already answered is not sent after it", 0, link.audio());
            link.listener.transcript("안녕", false);
            link.listener.utteranceComplete();
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));
            assertEquals(1, asks.size());
            asks.get(0).done().accept("");
            long asked = urls.stream().filter(u -> u.contains("transcriptions")).count();

            settle(() -> heard.size() == 2);
            // An app's sound: a voice unlike his, and Gemini writes nothing of it. The last is under a second of it: too short
            // to call a guest's voice (VoiceWho), yet unlike his all the same: no speech either, and not sent to Whisper.
            for (int round = 0; round < 4; round++) {
                int at = heard.size() - 1;
                voices.add(OwnerVoiceTests.THEIRS.clone());
                int ended = ends(link);
                say(heard.get(at), round == 3 ? voice(6_400) : round == 2 ? voice(14_400) : voice());
                settle(() -> ends(link) == ended + 1);
                settle(() -> heard.size() == at + 2);
                assertEquals("listening again, nothing answered (round " + round + ")", at + 2, heard.size());
            }
            assertEquals("nothing answered: " + asks.size(), 1, asks.size());
            assertEquals("Whisper never asked of them: " + urls, asked, urls.stream().filter(u -> u.contains("transcriptions")).count());
            String log = app.store().phoneLogText();
            assertTrue(log, log.contains("말소리 없음 · Gemini가 글을 못 찾았고"));
            assertFalse(log, log.contains("Whisper로 다시"));

            // A clearly transcribed short reply still gets a conversational answer.
            int before = heard.size();
            voices.add(OwnerVoiceTests.THEIRS.clone()); // too short to authenticate
            int ended = ends(link);
            say(heard.get(before - 1), voice(8_000));
            settle(() -> ends(link) == ended + 1);
            link.listener.transcript("응", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 2);
            assertEquals("응", asks.get(1).said());
            assertTrue("an unverified short reply can converse only", asks.get(1).guest());
            assertNull(asks.get(1).doIt());
            asks.get(1).done().accept("");

            // His voice with no words from Gemini: Whisper hears it, and its invention is no words.
            settle(() -> heard.size() == before + 1);
            whisper.add("감사합니다."); // GroqWork.words already drops "시청해 주셔서 …"; a lone thanks it lets through
            int ended2 = ends(link);
            long askedOfHis = urls.stream().filter(u -> u.contains("transcriptions")).count();
            say(heard.get(before), voice());
            settle(() -> ends(link) == ended2 + 1);
            settle(() -> heard.size() == before + 2);
            assertEquals("his voice with no words from Gemini is heard by Whisper: " + urls, askedOfHis + 1, urls.stream().filter(u -> u.contains("transcriptions")).count());
            assertEquals("Whisper's invention was not answered", 2, asks.size());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("Whisper가 쓴 말이 지어낸 말·되풀이라 넘김"));

            // And a real word of his that Gemini missed is still heard.
            whisper.add("불 꺼 줘");
            int ended3 = ends(link);
            say(heard.get(before + 1), voice());
            settle(() -> ends(link) == ended3 + 1);
            settle(() -> asks.size() == 3);
            assertEquals("불 꺼 줘", asks.get(2).said());
            assertFalse(asks.get(2).guest());
        } finally { talk.stop(); }
        // The rules alone.
        assertTrue(dev.jun.gyeot.core.BuddyHearing.playbackEcho("오늘도 잘 다녀와!", "그래. 오늘도 잘 다녀와!"));
        assertFalse(dev.jun.gyeot.core.BuddyHearing.playbackEcho("응", "응, 오늘도 잘 다녀와!"));
        assertFalse(dev.jun.gyeot.core.BuddyHearing.playbackEcho("오늘 노래 틀어줘", "그래. 오늘도 잘 다녀와!"));
        assertTrue(dev.jun.gyeot.core.BuddyHearing.dropUnheard(true));
        assertFalse(dev.jun.gyeot.core.BuddyHearing.dropUnheard(false));
        assertEquals("", dev.jun.gyeot.core.BuddyHearing.afterUnheard("시청해 주셔서 감사합니다", "퍼레야,"));
        assertEquals("", dev.jun.gyeot.core.BuddyHearing.afterUnheard("MBC 뉴스 이덕영입니다", "퍼레야,"));
        assertEquals("", dev.jun.gyeot.core.BuddyHearing.afterUnheard("감사합니다.", "퍼레야,"));
        assertEquals("written back from its prompt at any length", "", dev.jun.gyeot.core.BuddyHearing.afterUnheard("오늘 날씨가 맑대요", "퍼레야, 오늘 날씨가 맑대요. 산책 갈래?"));
        assertEquals("", dev.jun.gyeot.core.BuddyHearing.afterUnheard(null, "퍼레야,"));
        assertEquals("응", dev.jun.gyeot.core.BuddyHearing.afterUnheard("응", "퍼레야,"));
        assertEquals("네.", dev.jun.gyeot.core.BuddyHearing.afterUnheard("네.", "퍼레야,"));
        assertEquals("불 꺼 줘", dev.jun.gyeot.core.BuddyHearing.afterUnheard("불 꺼 줘", "퍼레야,"));
        assertEquals("", dev.jun.gyeot.core.BuddyHearing.guestWords("구독과 좋아요 부탁드립니다"));
        assertEquals("너 이름이 뭐야", dev.jun.gyeot.core.BuddyHearing.guestWords("너 이름이 뭐야"));
    }

    /**
     * No Whisper (no Groq key): a sound Gemini had all of and wrote nothing of is nothing said, his voice or another's. 퍼레
     * listens again with the same ear (before 0.4.764 it said "다시 말해 줄래?" and the rest of the talk went to the phone's
     * recognizer), another's sound does not make him a guest, and the words after them are heard as before.
     */
    @Test public void withNoWhisperASoundWithNoWordsIsNothingSaid() throws Exception {
        GyeotApp app = setUp(true);
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            VoiceCapture.Heard h = heard.get(0);
            short[] pcm = voice();
            h.began();
            for (int i = 0; i < pcm.length; i += 800) h.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            h.speech(pcm);
            settle(() -> heard.size() == 2);
            assertEquals("it listens again with its own ear", 2, heard.size());
            assertTrue("nothing answered", asks.isEmpty());
            String log = app.store().phoneLogText();
            assertTrue(log, log.contains("Gemini가 글을 못 찾음") && log.contains("말이 없던 것으로"));
            assertFalse(log, log.contains("말소리 없음"));

            // Another's sound the same way, said as such.
            voices.add(OwnerVoiceTests.THEIRS.clone());
            say(heard.get(1), voice());
            settle(() -> heard.size() == 3);
            assertEquals(3, heard.size());
            assertTrue("nothing answered", asks.isEmpty());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("말소리 없음 · Gemini가 글을 못 찾았고"));

            // His words after them: heard by Gemini as before, and his.
            VoiceCapture.Heard h3 = heard.get(2);
            h3.began();
            for (int i = 0; i < pcm.length; i += 800) h3.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            link.listener.transcript("오늘 날씨 어때?", false);
            h3.speech(pcm);
            settle(() -> asks.size() == 1);
            assertEquals(1, asks.size());
            assertEquals("오늘 날씨 어때?", asks.get(0).said());
            assertFalse("the sound before it did not make him a guest", asks.get(0).guest());
        } finally { talk.stop(); }
    }

    @Test public void weakOverlayNoiseWithWhisperAloneDoesNotStartATurn() throws Exception {
        GyeotApp app = setUp(true);
        BrowserModelTests.groq(app.store());
        app.getSharedPreferences("buddyTalk", 0).edit().putBoolean(BuddyVoice.GEMINI_EAR, false).commit();
        List<String> urls = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            urls.add(url);
            return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("text", "음악 틀어 줘").toString());
        };
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.start();
            settle(() -> heard.size() == 1);
            voices.add(OwnerVoiceTests.THEIRS.clone());
            say(heard.get(0), voice(6_400));
            settle(() -> heard.size() == 2);
            assertTrue("no model reply to an unverified 0.4 s sound", asks.isEmpty());
            assertFalse("no transcription request for it", urls.stream().anyMatch(u -> u.contains("transcriptions")));
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("Whisper 재시도 건너뜀"));
            say(heard.get(1), voice());
            settle(() -> asks.size() == 1);
            assertNotNull("a later verified turn can use phone tools", asks.get(0).doIt());
        } finally { talk.stop(); }
    }

    /** A key Gemini refuses for good: this utterance and the rest of the talk are heard by Whisper (Groq), said in the log. */
    /**
     * Gemini Transcribe Live 1 (2026-12-10) is 퍼레's ear; a key that cannot open it yet is heard on 3.5 Transcribe Live at
     * once: a second connection, the held sound sent there, its words reach the brain, the move logged.
     */
    @Test public void aKeyThatCannotOpenTranscribeLive1IsHeardOn35() throws Exception {
        GyeotApp app = setUp(false); // no Groq: without the move the refusal would leave the talk with no Gemini words at all
        GeminiProtocol.transcribeAgain();
        assertEquals("Live 1 first", "models/gemini-transcribe-live-1", GeminiProtocol.setup(GeminiProtocol.DICTATION, new GeminiProtocol.Options(), "").getJSONObject("setup").getString("model"));
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            links.get(0).listener.failed("연결 종료 1008: models/gemini-transcribe-live-1 is not found for API version v1beta, or is not supported for bidiGenerateContent.", false);
            settle(() -> links.size() == 2 && links.get(1).connected);
            assertEquals("the next connection opens 3.5", GeminiProtocol.TRANSCRIBE_35, GeminiProtocol.transcribeModel());
            FakeLink again = links.get(1);
            again.listener.ready();
            assertTrue("the held sound went to 3.5: " + again.audio(), again.audio() >= 3);
            again.listener.transcript("오늘 날씨 어때", false);
            again.listener.utteranceComplete();
            settle(() -> asks.size() == 1);
            assertEquals("오늘 날씨 어때", asks.get(0).said());
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("Gemini Transcribe Live 1을 이 키로 열 수 없어 3.5 Transcribe Live로"));
            assertEquals("the menu says the ear in use", "Gemini 3.5 Transcribe Live", dev.jun.gyeot.core.VoiceControl.sttLabel(dev.jun.gyeot.core.VoiceControl.STT_GEMINI));
        } finally { talk.stop(); GeminiProtocol.transcribeAgain(); }
    }

    @Test public void aRefusedKeyFallsToWhisper() throws Exception {
        GyeotApp app = setUp(false);
        BrowserModelTests.groq(app.store());
        List<String> urls = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { urls.add(url); return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("text", "음악 틀어 줘").toString()); };
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            links.get(0).listener.failed("API key not valid. Please pass a valid API key.", false);
            settle(() -> asks.size() == 1);
            assertEquals("Whisper heard it instead", "음악 틀어 줘", asks.get(0).said());
            assertTrue(urls.toString(), urls.stream().anyMatch(u -> u.contains("transcriptions")));
            assertTrue(app.store().phoneLogText(), app.store().phoneLogText().contains("Gemini 받아쓰기 못 함"));
            // The next utterance does not try Gemini again.
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            say(heard.get(1), voice());
            settle(() -> asks.size() == 2);
            assertEquals("no second connection", 1, links.size());
        } finally { talk.stop(); }
    }

    /**
     * 퍼레's ear is the user's to choose (준: "Gpt transcribe도 있고 일레븐도 있는데" 퍼레만 바꿀 수 없었다): with ElevenLabs
     * Scribe chosen, no Live connection opens and Scribe writes each utterance; a key ElevenLabs refuses for good turns the rest
     * of the talk to Whisper (said in the log); GPT Transcribe and Whisper the same way; the phone's recognizer when chosen.
     */
    @Test public void theChosenEarHearsTheTalk() throws Exception {
        GyeotApp app = setUp(false);
        AppStore store = app.store();
        BrowserModelTests.groq(store);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.ELEVENLABS, "iv:sealed").putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        List<String> groq = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { groq.add(url); return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("text", "위스퍼가 들었어").toString()); };
        List<String> eleven = new CopyOnWriteArrayList<>();
        List<ElevenLabsAccount.Reply> elevenReplies = new CopyOnWriteArrayList<>(List.of(
            new ElevenLabsAccount.Reply(200, "{\"text\":\"스크라이브가 들었어\"}"),
            new ElevenLabsAccount.Reply(401, "{\"detail\":{\"status\":\"invalid_api_key\",\"message\":\"Invalid API key\"}}")));
        ElevenLabsAccount.net = (method, url, key, headers, body, t, c) -> {
            if (!url.contains("speech-to-text")) return new ElevenLabsAccount.Reply(200, "{}");
            eleven.add(url); return elevenReplies.remove(0);
        };
        List<String> openai = new CopyOnWriteArrayList<>();
        OpenAiVoices.net = (url, key, headers, body, timeoutMs, cancel) -> { openai.add(url); return new OpenAiVoices.Reply(200, "{\"text\":\"지피티가 들었어\"}"); };

        // Scribe: no Live connection, Scribe's words; then a refused key: Whisper for the rest of the talk.
        BuddyTalk.ear(store, dev.jun.gyeot.core.VoiceControl.STT_SCRIBE);
        assertEquals("ElevenLabs Scribe v3", BuddyTalk.earLabel(app, store));
        BuddyVoice talk = new BuddyVoice(app, store);
        try {
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> asks.size() == 1);
            assertEquals("스크라이브가 들었어", asks.get(0).said());
            assertTrue("no Gemini connection with Scribe chosen", links.isEmpty());
            assertEquals(1, eleven.size());
            assertTrue("Whisper not asked: " + groq, groq.stream().noneMatch(u -> u.contains("transcriptions")));
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            say(heard.get(1), voice());
            settle(() -> asks.size() == 2);
            assertEquals("Whisper heard it after Scribe refused the key", "위스퍼가 들었어", asks.get(1).said());
            assertTrue(store.phoneLogText(), store.phoneLogText().contains("Scribe 받아쓰기 못 함"));
            asks.get(1).done().accept("");
            settle(() -> heard.size() == 3);
            say(heard.get(2), voice());
            settle(() -> asks.size() == 3);
            assertEquals("Scribe is not asked again in this talk", 2, eleven.size());
        } finally { talk.stop(); }

        // GPT Transcribe.
        asks.clear(); heard.clear();
        BuddyTalk.ear(store, dev.jun.gyeot.core.VoiceControl.STT_GPT);
        talk = new BuddyVoice(app, store);
        try {
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> asks.size() == 1);
            assertEquals("지피티가 들었어", asks.get(0).said());
            assertEquals(1, openai.size());
            assertTrue(links.isEmpty());
        } finally { talk.stop(); }

        // Whisper.
        asks.clear(); heard.clear(); groq.clear();
        BuddyTalk.ear(store, dev.jun.gyeot.core.VoiceControl.STT_WHISPER);
        talk = new BuddyVoice(app, store);
        try {
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> asks.size() == 1);
            assertEquals("위스퍼가 들었어", asks.get(0).said());
            assertTrue(links.isEmpty());
        } finally { talk.stop(); }

        // A paid ear with no key is never taken by itself: the talk hears as before (Gemini here).
        app.getSharedPreferences("secret", 0).edit().remove(SecretStore.ELEVENLABS).commit();
        BuddyTalk.ear(store, dev.jun.gyeot.core.VoiceControl.STT_SCRIBE);
        assertTrue(BuddyTalk.earLabel(app, store), BuddyTalk.earLabel(app, store).contains("ElevenLabs 키가 없어"));
        asks.clear(); heard.clear(); int scribed = eleven.size();
        talk = new BuddyVoice(app, store);
        try {
            talk.start();
            settle(() -> heard.size() == 1);
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            assertEquals("Scribe not asked without its key", scribed, eleven.size());
        } finally { talk.stop(); }
        BuddyTalk.ear(store, dev.jun.gyeot.core.VoiceControl.STT_GEMINI);
    }

    /**
     * 준, 2026-12-06 ("아직도 답변 속도가 너무 느려"; the phone log's "글자로 1.5초" on turn after turn): a sentence Gemini wrote
     * whole while it was said goes to the brain a moment after the voice ends, not after the whole wait for a turn complete
     * that never comes; words that stop mid-sentence wait a little longer for the rest.
     */
    @Test public void aSentenceWrittenAsItWasSaidIsNotWaitedFor() throws Exception {
        assertEquals("a finished sentence: only a late word is waited for", dev.jun.gyeot.core.VoiceSteps.DRAIN_MS, BuddyEar.firstWait("오늘 기분 어때?"));
        assertEquals(dev.jun.gyeot.core.VoiceSteps.DRAIN_MS, BuddyEar.firstWait("음악 틀어 줘"));
        assertEquals("a part waits for the rest", BuddyEar.PART_MS, BuddyEar.firstWait("네이버 지도 열고"));
        assertEquals(BuddyEar.PART_MS, BuddyEar.firstWait("그리고"));
        assertEquals("none yet: as before", dev.jun.gyeot.core.VoiceSteps.atClose(), BuddyEar.firstWait(""));
        assertTrue(BuddyEar.PART_MS < dev.jun.gyeot.core.VoiceSteps.atClose());
        GyeotApp app = setUp(false);
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            VoiceCapture.Heard h = heard.get(0);
            short[] pcm = voice();
            h.began();
            for (int i = 0; i < pcm.length; i += 800) h.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            link.listener.transcript("오늘 기분 어때?", false);
            long from = android.os.SystemClock.uptimeMillis();
            h.speech(pcm);
            settle(() -> asks.size() == 1);
            assertEquals("오늘 기분 어때?", asks.get(0).said());
            long took = android.os.SystemClock.uptimeMillis() - from;
            assertTrue("well before the 1.5 s wait: " + took, took < 900);

            // Words that stop mid-sentence: not taken at once, taken with the rest that comes.
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            VoiceCapture.Heard h2 = heard.get(1);
            h2.began();
            for (int i = 0; i < pcm.length; i += 800) h2.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            link.listener.transcript("네이버 지도 열고", false);
            h2.speech(pcm);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(dev.jun.gyeot.core.VoiceSteps.DRAIN_MS + 100));
            assertEquals("the part alone is not the words", 1, asks.size());
            link.listener.transcript("집으로 안내해 줘", false);
            settle(() -> asks.size() == 2);
            assertEquals("네이버 지도 열고 집으로 안내해 줘", asks.get(1).said());
        } finally { talk.stop(); }
    }

    /**
     * 준's phone log, 2026-12-06 04:24–04:37 ("Gemini 받아쓰기 못 함 (답 없음 1.9초) · Whisper로 다시" on 18 of 45 turns): when
     * Gemini wrote nothing while it was said, Whisper hears the same sound at once, beside Gemini, and the first words are the
     * words; Gemini's late ones are not a second turn.
     */
    @Test public void whisperHearsBesideGeminiWhenNoWordCame() throws Exception {
        GyeotApp app = setUp(false);
        BrowserModelTests.groq(app.store());
        List<String> urls = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { urls.add(url); return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("text", "응 좋아").toString()); };
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            VoiceCapture.Heard h = heard.get(0);
            short[] pcm = voice();
            h.began();
            for (int i = 0; i < pcm.length; i += 800) h.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            long from = android.os.SystemClock.uptimeMillis();
            h.speech(pcm);
            settle(() -> asks.size() == 1);
            assertEquals("Whisper's words, with no wait for Gemini's 1.9 s", "응 좋아", asks.get(0).said());
            assertTrue(urls.toString(), urls.stream().anyMatch(u -> u.contains("transcriptions")));
            long took = android.os.SystemClock.uptimeMillis() - from;
            assertTrue("before Gemini's wait ran out: " + took, took < 1_400);
            assertFalse("no failure of Gemini's is said", app.store().phoneLogText().contains("Gemini 받아쓰기 못 함"));
            // Gemini's words for it, late: not a second turn.
            link.listener.transcript("응 좋아", false);
            link.listener.utteranceComplete();
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2_500));
            assertEquals(1, asks.size());

            // Gemini wrote it as it was said: Whisper is not asked.
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            int before = urls.size();
            VoiceCapture.Heard h2 = heard.get(1);
            h2.began();
            for (int i = 0; i < pcm.length; i += 800) h2.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            link.listener.transcript("오늘 날씨 어때?", false);
            h2.speech(pcm);
            settle(() -> asks.size() == 2);
            assertEquals("오늘 날씨 어때?", asks.get(1).said());
            assertEquals("no Whisper request for it", before, urls.size());
        } finally { talk.stop(); }
    }

    /**
     * 준, 2026-12-11 ("제미나이 트랜스크라이브 라이브1으로 바꿨는데 왜 딜레이가 심하지?"): Transcribe Live 1 writes what is being said
     * only as interims (interimInputTranscription) and sends its final words when the turn ends, where 3.5 sent final pieces
     * as it went. The ear dropped every interim: nothing was "written so far", so no sentence ended sooner, Whisper was asked
     * beside it every turn, and the words waited for the final. Now the interim is the words so far (no Whisper), a final after
     * the end is taken at once, a late final gives way to the interim (and is not the next utterance's), and a final piece
     * with the interim of the rest waits for the rest.
     */
    @Test public void transcribeLive1sInterimsAreTheWordsSoFar() throws Exception {
        assertEquals(BuddyEar.FINAL_WHOLE_MS, BuddyEar.finalWait("음악 틀어 줘"));
        assertEquals(BuddyEar.FINAL_PART_MS, BuddyEar.finalWait("네이버 지도 열고"));
        assertTrue(BuddyEar.FINAL_PART_MS < dev.jun.gyeot.core.VoiceSteps.atClose());
        assertTrue("a final mends its interim", BuddyEar.alike("음악 틀어 줘.", "음악 틀어 줘"));
        assertTrue(BuddyEar.alike("오늘 기분 어때요?", "오늘 기분 어때"));
        assertTrue(BuddyEar.alike("엄마한테 전화해줘", "엄마한테 전화 해 줘"));
        assertFalse("another sentence is not", BuddyEar.alike("네이버 지도 열어 줘", "음악 틀어 줘"));
        assertFalse(BuddyEar.alike("", "음악"));
        GyeotApp app = setUp(false);
        BrowserModelTests.groq(app.store());
        List<String> urls = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> { urls.add(url); return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("text", "다른 말").toString()); };
        BuddyVoice talk = new BuddyVoice(app, app.store());
        try {
            talk.attach((state, text) -> {}, then -> then.run());
            talk.start();
            settle(() -> heard.size() == 1);
            VoiceCapture.Heard h = heard.get(0);
            short[] pcm = voice();
            h.began();
            for (int i = 0; i < 12_000; i += 800) h.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            link.listener.transcript("오늘 기분", true);
            link.listener.transcript("오늘 기분 어때", true);
            assertEquals("the interim is the words so far (VoiceCapture ends the sentence sooner on it)", "오늘 기분 어때", h.soFar());
            for (int i = 12_000; i < pcm.length; i += 800) h.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            long from = android.os.SystemClock.uptimeMillis();
            h.speech(pcm);
            assertTrue("the end goes to Gemini at once (Hybrid VAD)", link.ended());
            link.listener.transcript("오늘 기분 어때?", false);
            settle(() -> asks.size() == 1);
            assertEquals("오늘 기분 어때?", asks.get(0).said());
            long took = android.os.SystemClock.uptimeMillis() - from;
            assertTrue("the final after the end is the whole of it: " + took, took < 250);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));
            assertTrue("Gemini wrote it as it was said: Whisper is not asked " + urls, urls.isEmpty());

            // Its final late: the interim is taken, the late final is no second turn and not the next utterance's words.
            asks.get(0).done().accept("");
            settle(() -> heard.size() == 2);
            VoiceCapture.Heard h2 = heard.get(1);
            h2.began();
            for (int i = 0; i < pcm.length; i += 800) h2.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            link.listener.transcript("음악 틀어 줘", true);
            from = android.os.SystemClock.uptimeMillis();
            h2.speech(pcm);
            settle(() -> asks.size() == 2);
            assertEquals("음악 틀어 줘", asks.get(1).said());
            took = android.os.SystemClock.uptimeMillis() - from;
            assertTrue("well before the 1.5 s wait: " + took, took < BuddyEar.FINAL_WHOLE_MS + 300);
            assertTrue(urls.isEmpty());

            // A final piece with the interim of the rest: the rest is waited for, then the two are the words. The late final
            // of the utterance before, coming as this one begins, is not written into it.
            asks.get(1).done().accept("");
            settle(() -> heard.size() == 3);
            VoiceCapture.Heard h3 = heard.get(2);
            h3.began();
            h3.audio(java.util.Arrays.copyOfRange(pcm, 0, 800), 800);
            link.listener.transcript("음악 틀어 줘.", false);
            link.listener.utteranceComplete();
            assertEquals("nothing late of the last utterance in this one", "", h3.soFar());
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_000));
            assertEquals("the late final is not a second turn", 2, asks.size());
            for (int i = 800; i < pcm.length; i += 800) h3.audio(java.util.Arrays.copyOfRange(pcm, i, i + 800), 800);
            link.listener.transcript("네이버 지도 열고", false);
            link.listener.transcript("집으로 안내", true);
            assertEquals("네이버 지도 열고 집으로 안내", h3.soFar());
            h3.speech(pcm);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(BuddyEar.FINAL_WHOLE_MS));
            assertEquals("the part is not the words yet", 2, asks.size());
            link.listener.transcript("집으로 안내해 줘", false);
            settle(() -> asks.size() == 3);
            assertEquals("네이버 지도 열고 집으로 안내해 줘", asks.get(2).said());
            assertTrue(urls.isEmpty());
        } finally { talk.stop(); }
    }

    /** ChatGPT connected with an API key, GPT-6.1-Sol listed (as ConnectionCheckTests: a sealed placeholder, no request made). */
    static void connectGpt(AppStore store) throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI, "iv:sealed").commit();
        store.settings.edit().putString("openaiModels", new JSONArray().put(new JSONObject().put("id", "gpt-6.1-sol").put("name", "GPT-6.1-Sol")).toString())
            .putString("openaiModel", "gpt-6.1-sol").putLong("openaiModelsAt", System.currentTimeMillis()).putString("openaiModelsEpoch", "initial").commit();
        assertTrue(store.ready(WorkBook.CHATGPT));
    }

    /**
     * 준, 2026-12-06 ("안티그래비티 없애고 내가 선택한 모델로 바로 적용"): a phone with the 2026-12-05 default (Antigravity · Gemini 4
     * Hydrogen) thinks with the main chat's model once; with Antigravity in the main chat too, the quick brains. Antigravity is
     * never asked, picked or as the backup. ChatGPT failing or slow: Grok 4.7 answers; a brain the user taps stays.
     */
    @Test public void antigravityLeavesTheBrainForTheMainChatsModel() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = BrowserModelTests.antigravity();
        android.content.SharedPreferences prefs = app.getSharedPreferences("buddyTalk", 0);
        ScopedModels.buddy(store).preset(WorkBook.ANTIGRAVITY, "gemini-4-hydrogen-low", "low");
        prefs.edit().putBoolean(BuddyTalk.HYDROGEN_SET, true).putString(BuddyTalk.BRAIN, BuddyTalk.CUSTOM).commit();
        connectGpt(store);
        ScopedModels.main(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "low");
        assertEquals(BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        ScopedModels own = ScopedModels.buddy(store);
        assertEquals("the main chat's AI", WorkBook.CHATGPT, own.engine());
        assertEquals("gpt-6.1-sol", own.model(WorkBook.CHATGPT));
        assertEquals("low", own.effort(WorkBook.CHATGPT, "gpt-6.1-sol"));
        assertTrue("once", prefs.getBoolean(BuddyTalk.NO_AGY, false));

        ReflectionHelpers.setField(store.grok, "accountId", "acct");
        List<ScopedModels.Answer> ways = BuddyTalk.answerers(store);
        assertEquals(2, ways.size());
        assertEquals(WorkBook.CHATGPT, ways.get(0).engine());
        assertEquals(WorkBook.GROK, ways.get(1).engine()); assertEquals("grok-4.7", ways.get(1).model());

        // ChatGPT fails: Grok answers, and says why. Slow: Grok after the wait.
        List<String> asked = new CopyOnWriteArrayList<>();
        BuddyTalk.customAsk = (s, by, instructions, input, cancel, onText) -> {
            asked.add(by.engine());
            if (WorkBook.CHATGPT.equals(by.engine())) throw new java.io.IOException("HTTP 500");
            return "그록이 답해";
        };
        assertEquals("그록이 답해", BuddyTalk.askCustom(store, "rules", "hi", null));
        assertEquals(List.of(WorkBook.CHATGPT, WorkBook.GROK), asked);
        assertTrue(BuddyTalk.CUSTOM_BY.get(), BuddyTalk.CUSTOM_BY.get().contains("Grok"));
        asked.clear();
        BuddyTalk.customAsk = (s, by, instructions, input, cancel, onText) -> {
            asked.add(by.engine());
            if (WorkBook.CHATGPT.equals(by.engine())) { Thread.sleep(2_000); return "늦은 답"; }
            return "그록이 먼저";
        };
        assertEquals("그록이 먼저", BuddyTalk.askCustom(store, "rules", "hi", null, 300));
        assertTrue(BuddyTalk.CUSTOM_BY.get(), BuddyTalk.CUSTOM_BY.get().contains("시간 초과"));

        // Antigravity picked again, or as the backup: never asked.
        ScopedModels.buddy(store).preset(WorkBook.ANTIGRAVITY, "gemini-4-neon-low", "low");
        ways = BuddyTalk.answerers(store);
        assertEquals(1, ways.size()); assertEquals(WorkBook.GROK, ways.get(0).engine());
        BuddyTalk.backup(store, WorkBook.ANTIGRAVITY);
        assertTrue("no Antigravity at all", BuddyTalk.answerers(store).stream().noneMatch(w -> WorkBook.ANTIGRAVITY.equals(w.engine())));

        // Antigravity in the main chat too: the quick brains.
        prefs.edit().remove(BuddyTalk.NO_AGY).putString(BuddyTalk.BRAIN, BuddyTalk.CUSTOM).commit();
        ScopedModels.main(store).preset(WorkBook.ANTIGRAVITY, "gemini-4-neon-low", "low");
        assertEquals(BuddyTalk.QWEN, BuddyTalk.brain(app));

        // A brain the user picks stands (the move is made once).
        BuddyTalk.brain(app, BuddyTalk.CUSTOM);
        assertEquals(BuddyTalk.CUSTOM, BuddyTalk.brain(app));
    }

    /**
     * 준, 2026-12-07 ("빠른 두뇌는 도구 보내지마", "빠른 두뇌는 추임새 넣는 용도지 답변 하는 용도가 아냐", "빠른 두뇌는 굳이 안써도 될 것
     * 같기도"): with an AI chosen for 퍼레, it answers every turn, chat and things to do, with this turn's tools in the text form;
     * the quick brain is never asked (no first word, no answer, no stand-in when the chosen AI and its backup fail).
     */
    @Test public void theChosenAiAnswersEveryTurnAndTheQuickBrainIsNotAsked() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = app.store();
        connectGpt(store);
        BrowserModelTests.groq(store);
        ReflectionHelpers.setField(store.grok, "accountId", "acct");
        ScopedModels.buddy(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "low");
        assertEquals(BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        assertEquals(WorkBook.CHATGPT, BuddyTalk.answerers(store).get(0).engine());
        // Tonight's digest (BuddyTalk.dream, 2 to 6 at night) counted as done: run in those hours, it asked the quick brain too.
        app.getSharedPreferences("buddyTalk", android.content.Context.MODE_PRIVATE).edit().putString("dreamt", java.time.LocalDate.now().toString()).commit();
        List<String> groq = new CopyOnWriteArrayList<>(), asked = new CopyOnWriteArrayList<>(), rules = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            groq.add(new String(body, java.nio.charset.StandardCharsets.UTF_8));
            return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message", new JSONObject().put("content", "빠른 답이야!")))).toString());
        };
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> {
            asked.add(by.engine()); rules.add(instructions);
            Thread.sleep(100);
            onText.accept("하늘이 파란 건 햇빛이 ");
            onText.accept("공기에 부딪혀 흩어지기 때문이야. ");
            Thread.sleep(100);
            onText.accept("파란빛이 더 잘게 흩어지거든.");
            return "하늘이 파란 건 햇빛이 공기에 부딪혀 흩어지기 때문이야. 파란빛이 더 잘게 흩어지거든.";
        };
        String deep = "하늘이 파란 건 햇빛이 공기에 부딪혀 흩어지기 때문이야. 파란빛이 더 잘게 흩어지거든.";
        List<String> parts = new CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicReference<String> said = new java.util.concurrent.atomic.AtomicReference<>();
        BuddyTalk.reply(app, new BuddyTalk.Ask("하늘은 왜 파란 거야?", List.of(), false, a -> {}, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals(deep, said.get());
        assertEquals(List.of("하늘이 파란 건 햇빛이 공기에 부딪혀 흩어지기 때문이야.", "파란빛이 더 잘게 흩어지거든."), parts);
        assertEquals(List.of(WorkBook.CHATGPT), asked);
        assertTrue("the quick brain is not asked: " + groq, groq.isEmpty());
        assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.startsWith("ChatGPT"));
        // Only this turn's groups of the text form, and the way to the rest.
        assertTrue("fewer than every example: " + rules.get(0).length(), !rules.get(0).contains(BuddyPrompt.ACTS));
        assertTrue(rules.get(0).contains("{\"tool\":\"more\"}"));

        // Chat too, and a thing to do: the chosen AI, never the quick brain.
        asked.clear(); parts.clear(); said.set(null); rules.clear();
        List<JSONObject> done = new CopyOnWriteArrayList<>();
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> { asked.add(by.engine()); rules.add(instructions); return "알겠어, 공 꺼낼게!\n할일: {\"tool\":\"buddy_toy\",\"toy\":\"공\"}"; };
        BuddyTalk.reply(app, new BuddyTalk.Ask("공 꺼내서 놀아 봐", List.of(), false, done::add, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals("알겠어, 공 꺼낼게!", said.get());
        assertEquals(1, done.size()); assertEquals("공", done.get(0).optString("toy"));
        assertEquals(List.of(WorkBook.CHATGPT), asked);
        assertTrue(groq.toString(), groq.isEmpty());
        assertTrue("the self group's tool is there", rules.get(0).contains("buddy_toy"));

        // A thing not among this turn's groups: "할일: more" alone, then asked once more with them all.
        asked.clear(); parts.clear(); said.set(null); rules.clear(); done.clear();
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> {
            asked.add(by.engine()); rules.add(instructions);
            return rules.size() == 1 ? "할일: {\"tool\":\"more\"}" : "켤게!\n할일: {\"tool\":\"torch\",\"on\":true}";
        };
        BuddyTalk.reply(app, new BuddyTalk.Ask("안녕 퍼레 그거 좀 해 줄래", List.of(), false, done::add, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals("켤게!", said.get());
        assertEquals(2, asked.size());
        assertTrue("all of the text form the second time", rules.get(1).contains(BuddyPrompt.ACTS));
        assertEquals(1, done.size()); assertEquals("torch", done.get(0).optString("tool"));
        assertTrue(groq.toString(), groq.isEmpty());

        // ChatGPT and Grok both out: no quick brain in their place.
        asked.clear(); parts.clear(); said.set(null);
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> { asked.add(by.engine()); Thread.sleep(100); throw new java.io.IOException("down"); };
        BuddyTalk.reply(app, new BuddyTalk.Ask("하늘은 왜 파란 거야?", List.of(), false, a -> {}, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertTrue(said.get(), said.get().startsWith("실패"));
        assertEquals(List.of(WorkBook.CHATGPT, WorkBook.GROK), asked);
        assertTrue(groq.toString(), groq.isEmpty());

        // A thing to do the chosen model writes its own way (a fenced block): done, never said.
        asked.clear(); parts.clear(); said.set(null); done.clear();
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> { asked.add(by.engine()); return "좋아, 주사위로 해 보자!\n```json\n{\"tool\": \"buddy_toy\", \"args\": {\"toy\": \"주사위\"}}\n```"; };
        BuddyTalk.reply(app, new BuddyTalk.Ask("주사위 놀이는 어떻게 하는 거야?", List.of(), false, done::add, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals("좋아, 주사위로 해 보자!", said.get());
        assertEquals(1, done.size()); assertEquals("buddy_toy", done.get(0).optString("tool")); assertEquals("주사위", done.get(0).optString("toy"));
        assertTrue("nothing of the block said: " + parts, parts.stream().noneMatch(p -> p.contains("{") || p.contains("```") || p.contains("tool")));
    }

    /** What plays now goes with what 퍼레 reads, with how to talk of it; nothing when nothing titled plays. */
    @Test public void theSongPlayingIsTalkedAbout() {
        NowPlaying.Snapshot song = new NowPlaying.Snapshot("com.google.android.apps.youtube.music", "YouTube Music", "입춘", "한로로", NowPlaying.PLAYING, 72_000, 220_000, true, true, false, "");
        String line = NowPlaying.talkLine(song);
        assertTrue(line, line.contains("한로로 ‘입춘’ (YouTube Music, 1:12 / 3:40)"));
        assertTrue(line, line.contains("지어내지 말고"));
        assertEquals("paused: not playing now", "", NowPlaying.talkLine(new NowPlaying.Snapshot("x", "YouTube Music", "입춘", "한로로", NowPlaying.PAUSED, 0, 0, true, true, false, "")));
        assertEquals("no title", "", NowPlaying.talkLine(new NowPlaying.Snapshot("x", "YouTube", "", "", NowPlaying.PLAYING, 0, 0, true, true, false, "")));
        assertEquals("", NowPlaying.talkLine(null));
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        BuddyTalk.songs = c -> line;
        String input = BuddyTalk.replyInput(app, "이 노래 누가 불렀어", new ArrayList<>(), false, "");
        assertTrue(input, input.contains("‘입춘’"));
        String chat = BuddyTalk.chatInstructions(app, app.store(), "이 노래 좋다");
        assertTrue(chat, chat.contains("‘입춘’"));
    }
}
