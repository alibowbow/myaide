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

    /** A sound of n samples (16 kHz) of a voice. */
    private static short[] voice(int n) { return java.util.Arrays.copyOf(voice(), n); }
    private static int ends(FakeLink link) { return (int) link.sent.stream().filter(m -> m.optJSONObject("realtimeInput") != null && m.optJSONObject("realtimeInput").optBoolean("audioStreamEnd")).count(); }

    /**
     * 준, 2026-12-06 05:40~05:42 over an app ("앱 위에 있을때 자꾸 혼자이야기해 내가 아무 이야기도 안했는데 자꾸 인식"): a voice
     * unlike his (0.01~0.06), Gemini open and given all of it wrote nothing ("답 없음 1.9초"), Whisper wrote words of its own
     * into the same sound and 퍼레 answered them as a guest's, five times. Now such a sound is no speech: no Whisper request,
     * no answer, and the verdict before it stays (his short "응" after it is still his). His own voice with no words from
     * Gemini still goes to Whisper (a short word is sometimes missed), but Whisper's inventions there are no words.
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
            // 대장님 first.
            say(heard.get(0), voice());
            settle(() -> links.size() == 1 && links.get(0).connected);
            FakeLink link = links.get(0);
            link.listener.ready();
            link.listener.transcript("안녕", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 1);
            assertFalse(asks.get(0).guest());
            asks.get(0).done().accept("");

            settle(() -> heard.size() == 2);
            // An app's sound: a voice unlike his, and Gemini writes nothing of it.
            for (int round = 0; round < 3; round++) {
                int at = heard.size() - 1;
                voices.add(OwnerVoiceTests.THEIRS.clone());
                int ended = ends(link);
                say(heard.get(at), voice());
                settle(() -> ends(link) == ended + 1);
                settle(() -> heard.size() == at + 2);
                assertEquals("listening again, nothing answered (round " + round + ")", at + 2, heard.size());
            }
            assertEquals("nothing answered: " + asks.size(), 1, asks.size());
            assertTrue("Whisper never asked: " + urls, urls.stream().noneMatch(u -> u.contains("transcriptions")));
            String log = app.store().phoneLogText();
            assertTrue(log, log.contains("말소리 없음 · Gemini가 글을 못 찾았고"));
            assertFalse(log, log.contains("Whisper로 다시"));

            // His short "응" after it is still his (the noise's verdict did not stay).
            int before = heard.size();
            voices.add(OwnerVoiceTests.THEIRS.clone()); // too short to tell: the verdict before goes on
            int ended = ends(link);
            say(heard.get(before - 1), voice(8_000));
            settle(() -> ends(link) == ended + 1);
            link.listener.transcript("응", false);
            link.listener.utteranceComplete();
            settle(() -> asks.size() == 2);
            assertEquals("응", asks.get(1).said());
            assertFalse("the noise did not make him a guest", asks.get(1).guest());
            asks.get(1).done().accept("");

            // His voice with no words from Gemini: Whisper hears it, and its invention is no words.
            settle(() -> heard.size() == before + 1);
            whisper.add("감사합니다."); // GroqWork.words already drops "시청해 주셔서 …"; a lone thanks it lets through
            int ended2 = ends(link);
            say(heard.get(before), voice());
            settle(() -> ends(link) == ended2 + 1);
            settle(() -> urls.stream().anyMatch(u -> u.contains("transcriptions")));
            settle(() -> heard.size() == before + 2);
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
     * 준, 2026-12-06 ("말하자 말자 대답하는", "반사두뇌 아이디어 괜춘"): a question that needs thought is the chosen model's (ChatGPT
     * here), the quick brain (Groq) saying a first short word before it; the answer said sentence by sentence as it streams, after
     * that word. A first word later than the answer's first sentence is not said; with ChatGPT and Grok out, the quick brain
     * answers it all; a thing to do written by the chosen model is done, never said.
     */
    @Test public void aThoughtfulQuestionIsTheChosenModelsAfterAQuickFirstWord() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = app.store();
        connectGpt(store);
        BrowserModelTests.groq(store);
        ReflectionHelpers.setField(store.grok, "accountId", "acct");
        ScopedModels.buddy(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "low");
        assertEquals(BuddyTalk.CUSTOM, BuddyTalk.brain(app));
        assertEquals(WorkBook.CHATGPT, BuddyTalk.answerers(store).get(0).engine());
        List<String> groq = new CopyOnWriteArrayList<>(), asked = new CopyOnWriteArrayList<>(), rules = new CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicLong leadDelay = new java.util.concurrent.atomic.AtomicLong();
        GroqWork.net = (url, type, body, timeoutMs, cancel) -> {
            String b = new String(body, java.nio.charset.StandardCharsets.UTF_8); groq.add(b);
            boolean lead = b.contains("첫 반응 한 문장만") || b.contains("\\uccab \\ubc18\\uc751");
            if (lead) Thread.sleep(leadDelay.get());
            return new GroqWork.Reply(200, java.util.Map.of(), new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message", new JSONObject().put("content", lead ? "오, 좋은 질문이야!" : "빠른 답이야!")))).toString());
        };
        java.util.concurrent.atomic.AtomicLong deepDelay = new java.util.concurrent.atomic.AtomicLong(400);
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> {
            asked.add(by.engine()); rules.add(instructions);
            Thread.sleep(deepDelay.get());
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
        assertEquals("the quick first word, then the chosen model's answer", "오, 좋은 질문이야! " + deep, said.get());
        assertEquals(List.of("오, 좋은 질문이야!", "하늘이 파란 건 햇빛이 공기에 부딪혀 흩어지기 때문이야.", "파란빛이 더 잘게 흩어지거든."), parts);
        assertEquals(List.of(WorkBook.CHATGPT), asked);
        assertTrue("told a first word went before it", rules.get(0).contains(dev.jun.gyeot.core.BuddyDeep.AFTER_LEAD.strip()));
        assertEquals("the quick brain asked once, for the first word only", 1, groq.size());
        assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.startsWith("빠른 두뇌 첫마디 + ChatGPT"));

        // The answer's first sentence before the first word: the word is not said.
        groq.clear(); asked.clear(); parts.clear(); said.set(null); leadDelay.set(700); deepDelay.set(0);
        BuddyTalk.reply(app, new BuddyTalk.Ask("바다는 왜 짠 거야? 설명해 줘", List.of(), false, a -> {}, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals(deep, said.get());
        Thread.sleep(900);
        assertFalse("no late first word: " + parts, parts.contains("오, 좋은 질문이야!"));

        // ChatGPT and Grok both out: the quick brain answers it all, after its first word.
        groq.clear(); asked.clear(); parts.clear(); said.set(null); leadDelay.set(0);
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> { asked.add(by.engine()); Thread.sleep(200); throw new java.io.IOException("down"); };
        BuddyTalk.reply(app, new BuddyTalk.Ask("하늘은 왜 파란 거야?", List.of(), false, a -> {}, parts::add, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals("오, 좋은 질문이야! 빠른 답이야!", said.get());
        assertEquals(List.of(WorkBook.CHATGPT, WorkBook.GROK), asked);
        assertTrue(BuddyTalk.answeredBy, BuddyTalk.answeredBy.startsWith("빠른 두뇌 · 글 형식"));

        // A thing to do the chosen model writes its own way (a fenced block): done, never said.
        groq.clear(); asked.clear(); parts.clear(); said.set(null); leadDelay.set(800);
        List<JSONObject> done = new CopyOnWriteArrayList<>();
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
