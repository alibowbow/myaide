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

    @Before public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        store = ((GyeotApp) app).store();
        session = new GptLiveSession(app, store, "hanul", new GeminiProtocol.Options(), new GeminiSession.Listener() {
            @Override public void transcript(String text, boolean interim) { heard.add((interim ? "interim:" : "input:") + text); }
            @Override public void heardBefore(String text) { heard.add("earlier:" + text); }
            @Override public void heardPartial(String text) { heard.add("shown:" + text); }
            @Override public void heardIgnored(String text) { heard.add("ignored:" + text); }
            @Override public void outputText(String text) { heard.add("says:" + text); }
            @Override public void tools(JSONArray calls) { heard.add("tools:" + calls.length()); }
            @Override public VoiceAddress.Scene scene() { return scene; }
            @Override public boolean direct(String function, JSONObject args, java.util.function.Consumer<JSONObject> done) {
                if (!taking) return false;
                directs.add(function + " " + args);
                done.accept(new JSONObject(java.util.Map.of("ok", true, "say", answer)));
                return true;
            }
        });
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
        assertTrue("let pass when the next turn started: " + heard, heard.contains("ignored:" + LYRIC));
        assertTrue("and never an input: " + heard, inputs().isEmpty());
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
}
