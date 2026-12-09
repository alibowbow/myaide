package dev.jun.gyeot;

import android.content.Context;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.VoiceAddress;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * GPT-Live's input boundary (the drive: YouTube music and 네이버 지도 guidance around the voice assistant). Every turn GPT-Live
 * writes down used to reach the app as the user's words at once, before GPT-Live decided anything, so a lyric opened a new
 * input: a held phone report was dropped unheard, the phone job reset, and 자동 종료 never came. Now the app hears words as an
 * input only once the voice hands them off or answers them; over music a hand-off nothing marks as said to the assistant
 * goes in only when its hands act on it, and one they pass over never does, nor is the voice's answer to that played.
 * The events are the GPT-Live ones the call receives. Pure parts: tools/LiveInputRegression.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class GptLiveInputTests {
    static final String LYRIC = "약을 빼니까, 지속 40일 후가 약을 빼고 9월입니다.그때 전후 5회 전이다라고 날짜 알림이 날짜 순서대로 정리 좀 해줘.";
    AppStore store; GptLiveSession session; final List<String> heard = new ArrayList<>();
    VoiceAddress.Scene scene = VoiceAddress.Scene.QUIET;
    /** Whether the app takes a plain media key or a play itself (the assistant's listener does), what it did and says. */
    boolean taking; final List<String> directs = new ArrayList<>(); String answer = "";
    /** Whether the app looks at the hands' answers itself (the assistant's listener does), what it got, and what goes to GPT-Live. */
    boolean checking; final List<String> handsAnswers = new ArrayList<>(); final List<GeminiSession.Said> pending = new ArrayList<>();
    final List<JSONObject> sent = new ArrayList<>(); int jobs;
    /** Words taken in as said before the answer playing, so they do not cut it (heardBefore). */
    final List<String> kept = new ArrayList<>();
    /** The mode's words the app took (modeSwitch), and the words it looked at over a song (quickOverSound) with what it did. */
    final List<String> switched = new ArrayList<>(), overSound = new ArrayList<>(); JSONObject overSoundDid; boolean looksOverSound;

    @Before public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        store = ((GyeotApp) app).store();
        session = new GptLiveSession(app, store, "hanul", new GeminiProtocol.Options(), new GeminiSession.Listener() {
            @Override public void transcript(String text, boolean interim) { heard.add((interim ? "interim:" : "input:") + text); }
            @Override public void heardBefore(String text) { heard.add("earlier:" + text); }
            @Override public void heardBefore(String text, boolean interim) { kept.add(text); transcript(text, interim); }
            @Override public void heardPartial(String text) { heard.add("shown:" + text); }
            @Override public void heardIgnored(String text) { heard.add("ignored:" + text); }
            @Override public void outputText(String text) { heard.add("says:" + text); }
            @Override public void tools(JSONArray calls) { heard.add("tools:" + calls.length()); }
            @Override public VoiceAddress.Scene scene() { return scene; }
            @Override public void handsAnswer(String text, GeminiSession.Said said) {
                if (!checking) { said.result(text); return; }
                handsAnswers.add(text); pending.add(said);
            }
            @Override public void handsJob() { jobs++; }
            @Override public boolean modeSwitch(String words) {
                if (dev.jun.gyeot.core.VoiceControl.command(words) != dev.jun.gyeot.core.VoiceControl.Command.TO_CONTROL) return false;
                switched.add(words); return true;
            }
            @Override public boolean quickOverSound(String words, java.util.function.Consumer<JSONObject> done) {
                if (!looksOverSound) return false;
                overSound.add(words); done.accept(overSoundDid); return true;
            }
            @Override public boolean direct(String function, JSONObject args, java.util.function.Consumer<JSONObject> done) {
                if (!taking) return false;
                directs.add(function + " " + args);
                done.accept(new JSONObject(java.util.Map.of("ok", true, "say", answer)));
                return true;
            }
        });
        session.sent = sent::add;
    }
    private void idle() { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); }
    /** What went to GPT-Live as a hand-off's result ("d1: …") or as the app's own words ("say: …"), in order. */
    private List<String> toVoice() {
        List<String> out = new ArrayList<>();
        for (JSONObject m : sent) {
            String text = m.optJSONArray("content") == null ? "" : m.optJSONArray("content").optJSONObject(0).optString("text");
            if ("delegation.context.append".equals(m.optString("type"))) out.add(m.optString("delegation_item_id") + ": " + text);
            else if ("speakable".equals(m.optString("channel"))) out.add("say: " + text);
        }
        return out;
    }
    private void userSays(String piece) { session.event(json("type", "session.input_transcript.delta", "delta", piece)); }
    private void userDone(String words) { session.event(json("type", "turn.done", "turn", new JSONObject(java.util.Map.of("role", "user", "transcript", words)))); }
    private void voiceSays(String piece) { session.event(json("type", "session.output_transcript.delta", "delta", piece)); }
    private void voiceDone() { session.event(json("type", "turn.done", "turn", new JSONObject(java.util.Map.of("role", "assistant", "transcript", "")))); }
    private void handOff(String id, String request) {
        JSONObject item = new JSONObject(java.util.Map.of("id", id, "content", new JSONArray().put(new JSONObject(java.util.Map.of("type", "input_text", "text", request)))));
        session.event(json("type", "delegation.created", "item", item));
    }
    private static String json(Object... pairs) {
        JSONObject o = new JSONObject();
        try { for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]); } catch (Exception bad) { throw new AssertionError(bad); }
        return o.toString();
    }
    private List<String> inputs() { List<String> out = new ArrayList<>(); for (String h : heard) if (h.startsWith("input:") || h.startsWith("interim:") || h.startsWith("earlier:")) out.add(h); return out; }

    @Test public void aLyricTheVoiceLetsPassIsNoInput() {
        userSays("약을 빼니까"); userDone(LYRIC);
        assertTrue("nothing went in: " + heard, inputs().isEmpty());
        assertTrue("it is shown while the voice decides: " + heard, heard.contains("shown:" + LYRIC));
        userSays("다음");
        assertFalse("kept while the voice may still act on it: " + heard, heard.contains("ignored:" + LYRIC));
        voiceDone();
        assertTrue("let pass once the voice's turn ended without it: " + heard, heard.contains("ignored:" + LYRIC));
        assertTrue("and never an input: " + heard, inputs().isEmpty());
    }

    /** The next line of a song began before the voice handed the request off: the request is what goes in. */
    @Test public void aLyricsFirstPieceBeforeTheHandOffDoesNotTakeTheRequestsPlace() {
        userDone("한로로 입춘 틀어줘");
        userSays("약을");
        handOff("d1", "한로로 입춘 틀어줘");
        assertEquals(List.of("input:한로로 입춘 틀어줘"), inputs());
        assertFalse(heard.toString(), heard.contains("ignored:한로로 입춘 틀어줘"));
        userDone("약을 빼니까");
        assertEquals("the line does not go in with it", List.of("input:한로로 입춘 틀어줘"), inputs());
    }
    /** Words the voice answers itself go in as said before that answer, so its first sound, queued before them, plays on. */
    @Test public void answeredWordsDoNotCutTheAnswer() {
        userDone("지금 몇 시야");
        voiceSays("지금은 두 시예요");
        assertEquals(List.of("지금 몇 시야"), kept);
        userDone("한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        assertEquals("handed-off words too", List.of("지금 몇 시야", "한로로 입춘 틀어줘"), kept);
    }

    @Test public void handedOffWordsGoInWithTheHandOffBeforeThePreface() {
        userSays("한로로 입춘"); userDone("한로로 입춘 틀어줘");
        assertTrue("not before the voice acts: " + heard, inputs().isEmpty());
        handOff("d1", "한로로 입춘 틀어줘");
        voiceSays("네, 틀어 볼게요");
        assertEquals(List.of("input:한로로 입춘 틀어줘"), inputs());
        assertTrue("the words go in before the preface is shown: " + heard, heard.indexOf("input:한로로 입춘 틀어줘") < heard.indexOf("says:네, 틀어 볼게요"));
        assertTrue(store.phoneLogText().contains("→ GPT 최신 음성이 맡긴 일 · 한로로 입춘 틀어줘"));
    }

    @Test public void wordsTheVoiceAnswersItselfGoInAsItAnswers() {
        userDone("지금 몇 시야");
        assertTrue(inputs().isEmpty());
        voiceSays("지금은 두 시예요");
        assertEquals(List.of("input:지금 몇 시야"), inputs());
        assertTrue(heard.indexOf("input:지금 몇 시야") < heard.indexOf("says:지금은 두 시예요"));
    }

    @Test public void overMusicAHandOffGoesInOnlyWhenItsHandsAct() throws Exception {
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone("한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        voiceSays("확인해 볼게요");
        assertTrue("checked first, not in yet: " + heard, inputs().isEmpty());
        assertTrue(store.phoneLogText().contains("소리 나는 중이라 확인 · YouTube · 한로로 입춘 틀어줘"));
        session.handsCalled(new JSONArray().put(new JSONObject(java.util.Map.of("id", "c1", "name", "phone_task"))));
        assertEquals("the hands acted: the words go in, without cutting the preface", List.of("earlier:한로로 입춘 틀어줘"), inputs());
        assertTrue("before the hands' call: " + heard, heard.indexOf("earlier:한로로 입춘 틀어줘") < heard.indexOf("tools:1"));
        assertEquals("the call knows its hand-off's words", "한로로 입춘 틀어줘", session.handedOff("c1").words());
    }

    @Test public void aHandOffTheHandsPassOverNeverGoesInAndItsAnswerIsNotPlayed() {
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone(LYRIC);
        handOff("d1", LYRIC);
        voiceDone();
        session.handsAnswered(VoiceAddress.MARK);
        voiceSays("알겠어요, 조용히 있을게요");
        voiceDone();
        assertTrue("never an input: " + heard, inputs().isEmpty());
        assertFalse("the voice's answer to the pass is not played: " + heard, heard.contains("says:알겠어요, 조용히 있을게요"));
        assertTrue(store.phoneLogText().contains("주변 소리로 보고 넘김 · YouTube 재생 중"));
        // The next real request is heard as before.
        userDone("퍼레야 다음 곡");
        handOff("d2", "다음 곡");
        voiceSays("넘길게요");
        assertEquals(List.of("input:퍼레야 다음 곡"), inputs());
        assertTrue(heard.contains("says:넘길게요"));
    }

    /** Told to stay silent, GPT-Live may never answer the pass: its next answer of its own is played and its words go in. */
    @Test public void afterASilentPassTheVoicesNextAnswerIsHeard() {
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone(LYRIC);
        handOff("d1", LYRIC);
        voiceDone();
        session.handsAnswered(VoiceAddress.MARK);
        userDone("퍼레야 지금 몇 시야");
        voiceSays("두 시예요");
        assertTrue("played: " + heard, heard.contains("says:두 시예요"));
        assertEquals(List.of("input:퍼레야 지금 몇 시야"), inputs());
    }
    /** The hands, unsure, ask about a checked line: the question is said, and the line is no input (the held report stays). */
    @Test public void aQuestionAboutACheckedLineLeavesItOut() {
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone(LYRIC);
        handOff("d1", LYRIC);
        session.handsAnswered("저한테 하신 말씀이에요?");
        idle();
        assertTrue("not an input: " + heard, inputs().isEmpty());
        assertEquals(List.of("d1: 저한테 하신 말씀이에요?"), toVoice());
    }
    /** Silence for a checked line is a pass, never "(끝났어요)" said about a lyric. */
    @Test public void silenceForACheckedLineIsAPass() {
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone(LYRIC);
        handOff("d1", LYRIC);
        session.handsAnswered("");
        assertTrue(inputs().isEmpty());
        assertEquals(List.of("d1: " + VoiceAddress.PASSED), toVoice());
    }
    /**
     * A real request said over music while a job is still open: its calls and answer are its own, its words go in, and the
     * job before it is closed with a word. Before, they were paired with the job: the request never went in and waited.
     */
    @Test public void aCheckedRequestTheHandsActOnTakesTheJobsPlace() {
        checking = true;
        userDone("퍼레야 유튜브에서 한로로 노래 틀어줘");
        handOff("d1", "유튜브에서 한로로 노래 틀어줘");
        session.handsCalled(new JSONArray().put(new JSONObject(java.util.Map.of("id", "c1", "name", "phone_action"))));
        session.handsAnswered("검색할게요.");
        session.text(dev.jun.gyeot.core.PhoneTools.NUDGE); idle();
        scene = new VoiceAddress.Scene(true, "YouTube");
        voiceDone();
        userDone("엄마한테 곧 도착한다고 카톡 보내 줘");
        handOff("d2", "엄마한테 곧 도착한다고 카톡 보내 줘");
        int before = jobs;
        JSONObject args = new JSONObject(java.util.Map.of("request", "엄마에게 곧 도착한다고 카카오톡 보내기", "app", "카카오톡"));
        session.handsCalled(new JSONArray().put(new JSONObject(java.util.Map.of("id", "c2", "name", "phone_task", "args", args))));
        assertEquals("its calls are its own", "엄마한테 곧 도착한다고 카톡 보내 줘", session.handedOff("c2").words());
        assertTrue("its words went in: " + heard, inputs().contains("earlier:엄마한테 곧 도착한다고 카톡 보내 줘"));
        assertEquals("the job before it ended", before + 1, jobs);
        assertTrue(toVoice().toString(), toVoice().contains("d1: " + dev.jun.gyeot.core.RealtimeVoice.LIVE_SUPERSEDED));
        session.handsAnswered("엄마에게 ‘곧 도착’이라고 보냈어요.");
        pending.get(pending.size() - 1).result("엄마에게 ‘곧 도착’이라고 보냈어요.");
        assertTrue(toVoice().toString(), toVoice().contains("d2: 엄마에게 ‘곧 도착’이라고 보냈어요."));
    }

    @Test public void theNameOverMusicGoesInAtOnce() {
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone("퍼레야 한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        assertEquals(List.of("input:퍼레야 한로로 입춘 틀어줘"), inputs());
        assertFalse(store.phoneLogText().contains("소리 나는 중이라 확인"));
    }

    @Test public void aLyricHeardWhileTheResultIsSaidStaysOut() {
        userDone("한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        voiceSays("틀어 볼게요"); voiceDone();
        userSays("you약"); userDone(LYRIC);
        session.handsAnswered("유튜브에서 입춘을 틀었어요");
        voiceSays("유튜브에서 입춘을 틀었어요"); voiceDone();
        assertEquals("the held report's turn is not taken for an answer to the lyric", List.of("input:한로로 입춘 틀어줘"), inputs());
        assertTrue(heard.contains("says:유튜브에서 입춘을 틀었어요"));
    }

    /** The drive's "다음 곡": done by the app at once, answered with its result; the hands never get it. */
    @Test public void aPlainMediaKeyIsDoneAtOnceWithoutTheHands() {
        taking = true; answer = "다음 곡으로 넘겼어요: 한로로 ‘입춘’ (YouTube).";
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone("잠깐만, 그게 다음 곡 재생해줘");
        handOff("d1", "다음 곡 재생해줘");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(List.of("media {\"command\":\"next\"}"), directs);
        assertEquals("its words are the input", List.of("input:잠깐만, 그게 다음 곡 재생해줘"), inputs());
        assertTrue(store.phoneLogText(), store.phoneLogText().contains("→ GPT 최신 음성이 맡긴 일 · 앱이 바로 함 · 다음 곡"));
        assertNull("no hand-off waits for the hands", session.handedOff("c1"));
        // The hands' next answer is the app's own words, not this hand-off's.
        session.handsCalled(new JSONArray().put(new JSONObject(java.util.Map.of("id", "c1", "name", "media"))));
        assertNull(session.handedOff("c1"));
    }
    /** "한로로 입춘 틀어줘" said to the assistant: played at once (play_media), its words the hand-off's own. */
    @Test public void aPlayRequestIsPlayedAtOnce() throws Exception {
        taking = true; answer = "YouTube에서 ‘한로로 (HANRORO) - 입춘’ 틀었어요.";
        userDone("한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(1, directs.size());
        assertTrue(directs.get(0), directs.get(0).startsWith(dev.jun.gyeot.core.PlayRequest.FUNCTION + " ") && new JSONObject(directs.get(0).substring(directs.get(0).indexOf('{'))).optString("query").equals("한로로 입춘"));
        assertEquals(List.of("input:한로로 입춘 틀어줘"), inputs());
    }
    /**
     * 2026-12-09 02:41 (GPT-Live over YouTube Music): "음성 저장 모드로 바꿔줘" went to the hands to be checked and the talk went on;
     * "여, 홈 화면으로 가자" waited for the hands and a decision (2.7 s). The mode's words are the app's before anything; over music
     * the app looks at the words heard by 음성조작's rules for music, and what is no order there still goes to the hands.
     */
    @Test public void theModesWordsAndAPlainOrderOverMusicAreTheAppsAtOnce() {
        scene = new VoiceAddress.Scene(true, "YouTube Music"); looksOverSound = true;
        userDone("음, 음성 저장 모드로 바꿔줘");
        idle();
        assertEquals(List.of("음, 음성 저장 모드로 바꿔줘"), switched);
        assertFalse("not handed to the hands: " + store.phoneLogText(), store.phoneLogText().contains("음성 저장 모드로 바꿔줘"));
        assertTrue("the app's look is for words over music only: " + overSound, overSound.isEmpty());
        overSoundDid = new JSONObject(java.util.Map.of("ok", true, "done", "홈 화면으로 갔어요"));
        userDone("여, 홈 화면으로 가자");
        handOff("d2", "홈 화면으로 가 줘");
        idle();
        assertEquals("the words heard, not the voice's request", List.of("여, 홈 화면으로 가자"), overSound);
        assertTrue(toVoice().toString(), toVoice().contains("d2: 홈 화면으로 갔어요"));
        assertTrue(store.phoneLogText(), store.phoneLogText().contains("소리 나는 중이지만 분명한 명령이라 앱이 바로 함"));
        assertFalse("not checked by the hands", store.phoneLogText().contains("소리 나는 중이라 확인 · YouTube Music · 홈 화면으로 가 줘"));
        // A line of the song is no order there: the hands check it as before.
        overSoundDid = null; overSound.clear();
        userDone(LYRIC);
        handOff("d3", "날짜 알림 정리해 줘");
        idle();
        assertEquals(List.of(LYRIC), overSound);
        assertTrue(store.phoneLogText(), store.phoneLogText().contains("소리 나는 중이라 확인 · YouTube Music · 날짜 알림 정리해 줘"));
        assertTrue("no word for it from the app: " + toVoice(), toVoice().stream().noneMatch(v -> v.startsWith("d3:")));
    }
    @Test public void switchBackUsesOnlyCompletedUserAudioEvenWhenMusicPlays() {
        scene = new VoiceAddress.Scene(true, "YouTube Music");
        voiceSays("음성 조작 모드로 바꾸자"); voiceDone();
        handOff("d1", "음성 조작 모드로 바꾸자");
        userSays("음성 조작 모드"); userDone("음성 조작 모드로 바꾸지 마");
        userSays("음성 조작 모드");
        assertTrue(switched.isEmpty());
        userSays("로 바꾸자"); userDone("");
        assertEquals(List.of("음성 조작 모드로 바꾸자"), switched);
    }
    /** Over music a play nothing marks as said to the assistant may be the song's line: checked by the hands, never done at once. */
    @Test public void wordsStillToBeCheckedAreNeverDoneAtOnce() {
        taking = true;
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone("한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        assertTrue("the app did nothing itself: " + directs, directs.isEmpty());
        assertTrue(store.phoneLogText().contains("소리 나는 중이라 확인"));
        // A question about what comes next is the hands' (media_status), whatever plays.
        scene = VoiceAddress.Scene.QUIET;
        userDone("그 다음 있나");
        handOff("d2", "그 다음 있나");
        assertTrue(directs.isEmpty());
    }

    /**
     * The drive's "유튜브 들어가서 한로로 노래 틀어줘": GPT-Live said the hands' answer at once and the app held all of its sound
     * for the check (7.7 s, 7.5 s, 4.2 s, three reports of one job). Now the hands' answer reaches the app first and nothing
     * goes to GPT-Live until the app says what to say; a progress line leaves the hand-off open for the hands' next answer.
     */
    @Test public void theHandsAnswerIsTheAppsBeforeTheVoiceSaysIt() {
        checking = true;
        userDone("유튜브 들어가서 한로로 노래 틀어줘");
        handOff("d1", "유튜브 들어가서 한로로 노래 틀어줘");
        session.handsCalled(new JSONArray().put(new JSONObject(java.util.Map.of("id", "c1", "name", "phone_action"))));
        session.handsAnswered("유튜브에서 한로로 노래를 검색할게요.");
        assertEquals(List.of("유튜브에서 한로로 노래를 검색할게요."), handsAnswers);
        assertTrue("nothing went to the voice yet: " + toVoice(), toVoice().isEmpty());
        assertNotNull("the hand-off stays open for the hands' next answer", session.handedOff("c1"));
        // The app had the hands go on, unheard; their next answer is the same hand-off's.
        session.handsAnswered("유튜브에서 한로로의 ‘입춘’을 틀었어요. 지금 재생 중이에요.");
        assertEquals(2, handsAnswers.size());
        pending.get(1).result("유튜브에서 한로로의 ‘입춘’을 틀었어요.");
        assertEquals("one request, one spoken result", List.of("d1: 유튜브에서 한로로의 ‘입춘’을 틀었어요."), toVoice());
        assertNull("done with it", session.handedOff("c1"));
        pending.get(1).result("again");
        idle();
        assertEquals("a result goes once, and the progress line never", List.of("d1: 유튜브에서 한로로의 ‘입춘’을 틀었어요."), toVoice());
    }
    /** A check that takes a while: a short word meanwhile, the hand-off still open, then the result into it. */
    @Test public void aShortWordWhileTheCheckTakesAWhile() {
        checking = true;
        userDone("카톡으로 엄마한테 곧 도착이라고 보내 줘");
        handOff("d1", "카톡으로 엄마한테 곧 도착이라고 보내 줘");
        session.handsAnswered("엄마에게 ‘곧 도착’이라고 보냈어요.");
        pending.get(0).meanwhile(dev.jun.gyeot.core.PhoneTools.CHECKING_SAID);
        idle();
        pending.get(0).result("엄마에게 ‘곧 도착’이라고 보냈어요.");
        idle();
        assertEquals(List.of("say: " + dev.jun.gyeot.core.PhoneTools.CHECKING_SAID, "d1: 엄마에게 ‘곧 도착’이라고 보냈어요."), toVoice());
        pending.get(0).meanwhile("late");
        idle();
        assertEquals("no word after the result", 2, toVoice().size());
    }
    /**
     * A new request while the hands still owe the last one its answer: the old hand-off is closed with a word and the
     * app's phone job behind it ends (handsJob), so the hands' next answer is the new request's. Before, the old one took
     * it and the new one waited with no answer.
     */
    @Test public void aNewRequestClosesTheOneStillOpen() {
        checking = true;
        userDone("유튜브 들어가서 한로로 노래 틀어줘");
        handOff("d1", "유튜브 들어가서 한로로 노래 틀어줘");
        int before = jobs;
        voiceDone();
        userDone("아니 그거 말고 카톡 열어 줘");
        handOff("d2", "카톡 열어 줘");
        assertEquals("the new hand-off ends the job behind the old one", before + 1, jobs);
        assertEquals(List.of("d1: " + dev.jun.gyeot.core.RealtimeVoice.LIVE_SUPERSEDED), toVoice());
        assertTrue(store.phoneLogText(), store.phoneLogText().contains("앞의 맡긴 일은 새 요청과 함께 답해요 · ‘유튜브 들어가서 한로로 노래 틀어줘’"));
        session.handsAnswered("카톡을 열었어요.");
        pending.get(0).result("카톡을 열었어요.");
        assertEquals(List.of("d1: " + dev.jun.gyeot.core.RealtimeVoice.LIVE_SUPERSEDED, "d2: 카톡을 열었어요."), toVoice());
    }
    /**
     * A lyric handed off while the hands work on a job: their mark is the lyric's, never the job's, and the job they were
     * cut off from is picked up again. Before, the mark passed over the job.
     */
    @Test public void aMarkWhileAJobIsOpenPassesOverTheLyricNotTheJob() {
        checking = true;
        userDone("퍼레야 한로로 입춘 틀어줘");
        handOff("d1", "한로로 입춘 틀어줘");
        scene = new VoiceAddress.Scene(true, "YouTube");
        userDone(LYRIC);
        handOff("d2", LYRIC);
        assertEquals("a hand-off being checked closes nothing", 0, toVoice().size());
        session.handsCalled(new JSONArray().put(new JSONObject(java.util.Map.of("id", "c1", "name", "phone_screen"))));
        session.handsAnswered(VoiceAddress.MARK);
        assertEquals(List.of("d2: " + VoiceAddress.PASSED), toVoice());
        assertEquals("the job is still the hands'", "퍼레야 한로로 입춘 틀어줘", session.handedOff("c1").words());
        assertTrue(handsAnswers.isEmpty());
    }
}
