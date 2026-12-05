package dev.jun.gyeot;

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
 * 퍼레's voice talk on Gemini 3.5 Transcribe Live with 음성조작's 내 목소리 (준, 2026-12-05: "트랜스크라이브라이브랑 타입캐스트
 * 조합가자", "퍼레에게도 음성조작에 있는 내목소리를 인식 기능연결하자 / 내목소리가 아니면 대화는 가능하지만 폰조작에 제약이 있는 것 /
 * 그리고 우리 대장님이 아니네라고 인지하기"), with a fake Live connection, a fake microphone and a fake speaker model: the sound
 * goes to Gemini as it is said and its words reach the brain; the owner's voice may do things, another voice only talks
 * (no phone actions, its own talk kept, 퍼레 told to notice); a refused key falls to Whisper. Also 퍼레's brain by default
 * (Antigravity · Gemini 4 Hydrogen · low, Grok 4.7 as its backup: "퍼레 대화는 기본으로 안티그래비티 제미나이4 하이드로젠 낮음으로
 * 해줘", "백업으로 그록 4.7") and the song playing now in what 퍼레 reads ("음악틀어주면 그 노래에 대해 이야기 나눌 수도 있고").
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

    @After public void putBack() {
        BuddyEar.opener = realOpener; BuddyVoice.mic = realMic; BuddyVoice.geminiKey = realKey; BuddyVoice.brain = realBrain;
        OwnerVoiceModel.opener = realModel; GroqWork.net = realNet; BuddyTalk.customAsk = realAsk; BuddyTalk.songs = null;
        android.app.Application app = RuntimeEnvironment.getApplication();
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
        assertTrue(rules, rules.contains("'어? 우리 대장님 목소리가 아니네!'"));
        assertTrue(rules, rules.contains("대장님 목소리로만 할 수 있다고"));
        assertFalse("not for the owner", BuddyPrompt.voiceRules("너는 퍼레야.", "대장님", false).contains("목소리가 아니네"));
    }

    /** A key Gemini refuses for good: this utterance and the rest of the talk are heard by Whisper (Groq), said in the log. */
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

    /** Antigravity · Gemini 4 Hydrogen · low by default once, Grok 4.7 when it fails or is slow; a brain the user taps stays. */
    @Test public void hydrogenByDefaultAndGrokAsItsBackup() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = BrowserModelTests.antigravity();
        JSONArray agy = new JSONArray(store.settings.getString("agyModels", "[]"));
        agy.put(new JSONObject().put("id", "gemini-4-hydrogen-high").put("name", "Gemini 4 Hydrogen (High)")).put(new JSONObject().put("id", "gemini-4-hydrogen-low").put("name", "Gemini 4 Hydrogen (Low)"));
        store.settings.edit().putString("agyModels", agy.toString()).commit();
        assertEquals("the default brain", BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        ScopedModels own = ScopedModels.buddy(store);
        assertEquals(WorkBook.ANTIGRAVITY, own.engine());
        assertTrue(own.model(WorkBook.ANTIGRAVITY), own.model(WorkBook.ANTIGRAVITY).startsWith("gemini-4-hydrogen"));
        assertEquals("low", own.effort(WorkBook.ANTIGRAVITY, own.model(WorkBook.ANTIGRAVITY)));

        ReflectionHelpers.setField(store.grok, "accountId", "acct");
        List<ScopedModels.Answer> ways = BuddyTalk.answerers(store);
        assertEquals(2, ways.size());
        assertEquals(WorkBook.ANTIGRAVITY, ways.get(0).engine());
        assertEquals(WorkBook.GROK, ways.get(1).engine()); assertEquals("grok-4.7", ways.get(1).model());

        // Antigravity fails: Grok answers, and says why.
        List<String> asked = new CopyOnWriteArrayList<>();
        BuddyTalk.customAsk = (s, by, instructions, input, cancel) -> {
            asked.add(by.engine());
            if (WorkBook.ANTIGRAVITY.equals(by.engine())) throw new java.io.IOException("agy exited 1");
            return "그록이 답해";
        };
        assertEquals("그록이 답해", BuddyTalk.askCustom(store, "rules", "hi", null));
        assertEquals(List.of(WorkBook.ANTIGRAVITY, WorkBook.GROK), asked);
        assertTrue(BuddyTalk.CUSTOM_BY.get(), BuddyTalk.CUSTOM_BY.get().contains("Grok"));
        // Slow: Grok after the wait.
        asked.clear();
        BuddyTalk.customAsk = (s, by, instructions, input, cancel) -> {
            asked.add(by.engine());
            if (WorkBook.ANTIGRAVITY.equals(by.engine())) { Thread.sleep(2_000); return "늦은 답"; }
            return "그록이 먼저";
        };
        assertEquals("그록이 먼저", BuddyTalk.askCustom(store, "rules", "hi", null, 300));
        assertTrue(BuddyTalk.CUSTOM_BY.get(), BuddyTalk.CUSTOM_BY.get().contains("시간 초과"));

        // A brain the user picks stands (the default is set once).
        BuddyTalk.brain(app, BuddyTalk.QWEN);
        assertEquals(BuddyTalk.QWEN, BuddyTalk.brain(app));
    }

    /**
     * 준, 2026-12-05 ("완전히 망가져버렸어 대화 자체가 안돼"): Antigravity took 7–12 s a turn. The quick brain (Groq) answers too once
     * the chosen AI has been quiet for VOICE_RACE_MS; the first good answer is said, the other stopped, and no backup asked after.
     */
    @Test public void aSlowChosenAiIsRacedByTheQuickBrain() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = BrowserModelTests.antigravity();
        JSONArray agy = new JSONArray(store.settings.getString("agyModels", "[]"));
        agy.put(new JSONObject().put("id", "gemini-4-hydrogen-low").put("name", "Gemini 4 Hydrogen (Low)"));
        store.settings.edit().putString("agyModels", agy.toString()).commit();
        assertEquals("the default brain, Hydrogen", BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        BrowserModelTests.groq(store);
        ReflectionHelpers.setField(store.grok, "accountId", "acct");
        assertEquals(WorkBook.ANTIGRAVITY, BuddyTalk.answerers(store).get(0).engine());
        long was = BuddyTalk.VOICE_RACE_MS; BuddyTalk.VOICE_RACE_MS = 400;
        List<String> groq = new CopyOnWriteArrayList<>(), asked = new CopyOnWriteArrayList<>();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            groq.add(new String(body, java.nio.charset.StandardCharsets.UTF_8));
            return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message", new JSONObject().put("content", "빠른 답이야!")))).toString());
        };
        java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            // Slow: the quick brain's answer is said, Antigravity is stopped, Grok (its backup) is never asked.
            BuddyTalk.customAsk = (st, by, instructions, input, cancel) -> {
                asked.add(by.engine());
                java.util.concurrent.CountDownLatch gone = new java.util.concurrent.CountDownLatch(1);
                cancel.set(() -> { stopped.set(true); gone.countDown(); });
                if (gone.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new java.io.IOException("agy stopped");
                return "늦은 답";
            };
            java.util.concurrent.atomic.AtomicReference<String> said = new java.util.concurrent.atomic.AtomicReference<>();
            long begun = System.currentTimeMillis();
            BuddyTalk.reply(app, new BuddyTalk.Ask("오늘 하루 어땠어?", List.of(), false, a -> {}, null, said::set, why -> said.set("실패: " + why), false, ""));
            settle(() -> said.get() != null && stopped.get());
            assertEquals("빠른 답이야!", said.get());
            assertTrue("not before the race began: " + (System.currentTimeMillis() - begun), System.currentTimeMillis() - begun >= 400);
            assertTrue("Antigravity stopped", stopped.get());
            Thread.sleep(300);
            assertEquals("no backup asked after the quick brain answered", List.of(WorkBook.ANTIGRAVITY), asked);
            assertEquals(1, groq.size());
            assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.startsWith("빠른 두뇌"));

            // Quick: Antigravity's answer is said (its thing to do, written as a fenced block, done), Groq never asked.
            groq.clear(); asked.clear(); said.set(null);
            List<JSONObject> done = new CopyOnWriteArrayList<>();
            BuddyTalk.customAsk = (st, by, instructions, input, cancel) -> { asked.add(by.engine()); return "좋아, 꺼낼게!\n```json\n{\"tool\": \"buddy_toy\", \"args\": {\"toy\": \"주사위\"}}\n```"; };
            BuddyTalk.reply(app, new BuddyTalk.Ask("심심한데 같이 놀자", List.of(), false, done::add, null, said::set, why -> said.set("실패: " + why), false, ""));
            settle(() -> said.get() != null);
            assertEquals("좋아, 꺼낼게!", said.get());
            assertEquals(1, done.size()); assertEquals("buddy_toy", done.get(0).optString("tool")); assertEquals("주사위", done.get(0).optString("toy"));
            Thread.sleep(600);
            assertTrue("the quick brain not asked: " + groq, groq.isEmpty());
            assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.contains("Antigravity"));

            // Antigravity and Grok both fail at once: the quick brain answers without waiting for the race.
            groq.clear(); asked.clear(); said.set(null); BuddyTalk.VOICE_RACE_MS = 10_000;
            BuddyTalk.customAsk = (st, by, instructions, input, cancel) -> { asked.add(by.engine()); throw new java.io.IOException("down"); };
            begun = System.currentTimeMillis();
            BuddyTalk.reply(app, new BuddyTalk.Ask("오늘 하루 어땠어?", List.of(), false, a -> {}, null, said::set, why -> said.set("실패: " + why), false, ""));
            settle(() -> said.get() != null);
            assertEquals("빠른 답이야!", said.get());
            assertTrue("at once", System.currentTimeMillis() - begun < 3_000);
            assertEquals(List.of(WorkBook.ANTIGRAVITY, WorkBook.GROK), asked);
        } finally { BuddyTalk.VOICE_RACE_MS = was; }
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
