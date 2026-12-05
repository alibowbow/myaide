package dev.jun.gyeot;

import static org.junit.Assert.*;

import dev.jun.gyeot.core.WorkSteering;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * 준's 작업창 (2026-12-04): "작업을 마치지 못했어요. read interrupted by close() on another thread", the same after 재개, and
 * "왜 중간에 멈춘거야?". A ChatGPT round whose stream breaks off is sent once more, twice at most (its calls never ran), the part
 * shown from the broken stream is taken back off the screen, and the note says when and how it broke. A broken part that had
 * started code or a picture is not sent again, nor a stopped one. On the old code the first test fails: the turn ended with the raw
 * message after one request.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class WorkStreamDropTests {
    private AppStore store;
    private WorkClient.Opener real;
    private WorkClient.Bearer realBearer;
    private final List<String> sent = new ArrayList<>();

    @Before public void setUp() throws Exception {
        store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        real = WorkClient.opener; realBearer = WorkClient.bearer;
        WorkClient.bearer = account -> "sk-test-0000000000000000000000";
    }
    @After public void tearDown() { WorkClient.opener = real; WorkClient.bearer = realBearer; }

    private static String sse(JSONObject... events) {
        StringBuilder out = new StringBuilder();
        for (JSONObject e : events) out.append("data: ").append(e).append("\n\n");
        return out.toString();
    }
    private static JSONObject delta(String text) throws Exception { return new JSONObject().put("type", "response.output_text.delta").put("output_index", 0).put("content_index", 0).put("delta", text); }
    private static JSONObject completed(String text) throws Exception {
        JSONObject message = new JSONObject().put("type", "message").put("role", "assistant")
            .put("content", new JSONArray().put(new JSONObject().put("type", "output_text").put("text", text)));
        return new JSONObject().put("type", "response.completed").put("response", new JSONObject().put("id", "resp_1").put("output", new JSONArray().put(message)));
    }
    /** A body that gives its bytes, then breaks the way 준's phone did. */
    private static InputStream breaking(String before) {
        byte[] bytes = before.getBytes(StandardCharsets.UTF_8);
        return new InputStream() {
            int at;
            @Override public int read() throws IOException {
                if (at < bytes.length) return bytes[at++] & 0xff;
                throw new SocketException("read interrupted by close() on another thread");
            }
        };
    }
    /** The rounds in turn: a String is a whole body, an InputStream one that breaks. */
    private void answers(Object... bodies) {
        int[] next = {0};
        WorkClient.opener = (method, url, headers, body, timeoutMs, cancel) -> {
            sent.add(new String(body, StandardCharsets.UTF_8));
            Object b = bodies[Math.min(next[0]++, bodies.length - 1)];
            InputStream in = b instanceof InputStream s ? s : new ByteArrayInputStream(((String) b).getBytes(StandardCharsets.UTF_8));
            return new OpenAiAccount.Http.Exchange(200, in, Map.of(), () -> {});
        };
    }
    /** What the screen shows: every piece, and a taken-back round replaced by what came before it. */
    private static final class Screen implements WorkSteering {
        final StringBuilder draft = new StringBuilder(); final List<String> stages = new ArrayList<>(); int takenBack;
        public boolean pending() { return false; }
        public JSONArray take() { return new JSONArray(); }
        @Override public void interrupted(String retained) { takenBack++; draft.setLength(0); draft.append(retained); }
    }
    private WorkClient.Result run(Screen screen, Runnable activity) throws Exception {
        JSONArray turns = new JSONArray().put(new JSONObject().put("role", "user").put("text", "메타레이더 검수 보고서 써 줘"));
        return WorkClient.run(store.openai, "gpt-5.5", "2026-12-04 03:00 KST", turns, null, false, false, false, null, "", "", null,
            screen.draft::append, screen.stages::add, activity, new AtomicReference<>(), screen, "standard");
    }

    @Test public void aBrokenRoundIsSentAgainAndShownOnce() throws Exception {
        answers(breaking(sse(delta("검수 보고서를 "), delta("쓰는 중"))), sse(delta("검수 보고서: "), delta("문제 없음"), completed("검수 보고서: 문제 없음")));
        Screen screen = new Screen();
        WorkClient.Result result = run(screen, () -> {});
        assertEquals("the round went out twice (it ended with the raw message after one before)", 2, sent.size());
        assertEquals("the same request both times: nothing ran in between", sent.get(0), sent.get(1));
        assertEquals("the answer is the completed round's", "검수 보고서: 문제 없음", result.text);
        assertEquals("the broken part was taken back once, so the screen shows the answer once", 1, screen.takenBack);
        assertEquals("검수 보고서: 문제 없음", screen.draft.toString());
        assertTrue("the stage said it is sending again: " + screen.stages, screen.stages.contains("연결이 끊겨 다시 요청하는 중 (1/2)"));
        assertTrue("the note says how it broke: " + result.note, result.note.contains("응답 도중 끊겨 같은 요청을 다시 보냈어요")
            && result.note.contains("read interrupted by close() on another thread") && result.note.contains("마지막 조각 뒤") && result.note.contains("휴대폰 연결"));
    }

    @Test public void threeBreaksEndTheTurnSayingWhatHappened() throws Exception {
        answers(breaking(sse(delta("하나"))), breaking(sse(delta("둘"))), breaking(""));
        Screen screen = new Screen();
        try { run(screen, () -> {}); fail("three breaks end the turn"); }
        catch (IllegalStateException ended) {
            assertEquals("sent again twice, no more", 3, sent.size());
            assertTrue(ended.getMessage(), ended.getMessage().startsWith("ChatGPT 연결이 응답 도중 끊겼어요 (") && ended.getMessage().contains("2번 다시 보냈지만")
                && ended.getMessage().contains("받은 조각 없음") && ended.getMessage().contains("read interrupted by close() on another thread") && ended.getMessage().contains("재개"));
            assertEquals("nothing of the broken rounds is left on the screen", "", screen.draft.toString());
        }
    }

    @Test public void aBreakAfterCodeStartedIsNotReplayed() throws Exception {
        answers(breaking(sse(new JSONObject().put("type", "response.code_interpreter_call.in_progress"))), sse(completed("다시 돌린 답")));
        try { run(new Screen(), () -> {}); fail("hosted work of unknown result is not run again"); }
        catch (IllegalStateException ended) {
            assertEquals("one request", 1, sent.size());
            assertTrue(ended.getMessage(), ended.getMessage().contains("코드 실행·그림을 시작한 뒤라") && ended.getMessage().contains("다시 보내지 않았어요"));
        }
    }

    @Test public void aStoppedTurnIsNotSentAgain() throws Exception {
        boolean[] stopped = {false};
        answers(new InputStream() {
            @Override public int read() throws IOException { stopped[0] = true; throw new SocketException("Socket closed"); }
        }, sse(completed("멈춘 뒤의 답")));
        try { run(new Screen(), () -> { if (stopped[0]) throw new java.util.concurrent.CancellationException("작업을 멈췄어요."); }); fail("a stop ends the turn"); }
        catch (java.util.concurrent.CancellationException stop) { assertEquals("a stop is never sent again", 1, sent.size()); }
    }
}
