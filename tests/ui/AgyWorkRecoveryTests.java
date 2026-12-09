package dev.jun.gyeot;

import dev.jun.gyeot.core.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static dev.jun.gyeot.core.Jsons.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=android.app.Application.class)
public class AgyWorkRecoveryTests {
    private static final String DROP = "read interrupted by close() on another thread";
    private static final String PULL = GitHubFunctions.PULL;
    private static final JSONObject PR = obj("repo", "owner/repo", "head", "fix/phone", "base", "main", "title", "폰유즈 수정");
    private static String line(JSONObject value) { return value + "\n"; }
    private static InputStream bytes(String text) { return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)); }
    private static InputStream broken(String prefix) {
        return new SequenceInputStream(bytes(prefix), new InputStream() {
            @Override public int read() throws IOException { throw new IOException(DROP); }
        });
    }
    private static String delta(String value) {
        return line(obj("event", "step_update", "step_update", obj("step_type", "agent_response", "text_delta", value)));
    }
    private static String done(String value) {
        return line(obj("event", "result", "result", obj("status", "SUCCESS", "response", value, "conversation_id", "room-abc")));
    }
    /** The same subprocess boundary as the real CLI, with inspectable stdin and stdout. */
    static class Cli extends Process {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        final InputStream output;
        boolean closed;
        Cli(InputStream output) { this.output = output; }
        String prompt() throws Exception { return new JSONObject(sent.toString("UTF-8")).getJSONObject("message").getString("content"); }
        @Override public InputStream getInputStream() { return output; }
        @Override public InputStream getErrorStream() { return bytes(""); }
        @Override public OutputStream getOutputStream() { return sent; }
        @Override public int waitFor() { return 0; }
        @Override public int exitValue() { return 0; }
        @Override public void destroy() { closed = true; try { output.close(); } catch (IOException ignored) {} }
        @Override public Process destroyForcibly() { destroy(); return this; }
    }
    static class Repos extends WorkTools {
        int pulls, edits;
        @Override JSONArray declarations() { return GitHubFunctions.declarations(true); }
        @Override JSONObject run(String name, Object args) {
            if (PULL.equals(name)) return obj("ok", true, "number", ++pulls == 1 ? 111 : 112, "url", "https://github.com/owner/repo/pull/111");
            if (GitHubFunctions.EDIT.equals(name)) edits++;
            return obj("ok", true);
        }
    }
    private static JSONObject call(AgyRunner.Bridge bridge, String name, JSONObject args) throws Exception {
        String rpc = line(obj("id", 1, "method", "tools/call", "params", obj("name", name, "arguments", args)));
        return new JSONObject(new JSONObject(bridge.answer(rpc)).getJSONObject("result").getJSONArray("content").getJSONObject(0).getString("text"));
    }

    private static void assertPullReceipt(String prompt) throws Exception {
        int start = prompt.indexOf("<changes>") + "<changes>".length();
        JSONArray changes = new JSONArray(prompt.substring(start, prompt.indexOf("</changes>", start)));
        JSONObject result = changes.getJSONObject(0).getJSONObject("result");
        assertEquals(111, result.getInt("number"));
        assertEquals("https://github.com/owner/repo/pull/111", result.getString("url"));
    }

    @Test public void twoDropsAfterPublishingUseReceiptsSteeringAndFinalResponse() throws Exception {
        Repos repos = new Repos();
        var queue = new AgySteerTests.Queue();
        List<String> ids = new ArrayList<>(), stages = new ArrayList<>();
        List<Cli> attempts = new ArrayList<>();
        StringBuilder visible = new StringBuilder();
        AgyRunner.Result answer = AgyRunner.run((id, bridge) -> {
            ids.add(id);
            Cli cli;
            if (attempts.isEmpty()) {
                assertEquals(111, call(bridge, PULL, PR).getInt("number"));
                queue.waiting.add("디시전 모델 차이인가?");
                assertTrue(call(bridge, GitHubFunctions.GET, obj("path", "repos/owner/repo")).getBoolean("skipped_for_user_instruction"));
                cli = new Cli(broken(line(obj("event", "start", "session_id", "room-abc")) + delta("PR #111을 열었어요. GPT 인")));
            } else if (attempts.size() == 1) {
                assertEquals(111, call(bridge, PULL, PR).getInt("number"));
                assertFalse(call(bridge, PULL, copy(PR).put("title", "다른 제목")).getBoolean("ok"));
                cli = new Cli(bytes(delta("검증 중") + line(obj("event", "result", "result", obj("status", "FAILED", "error", DROP)))));
            } else {
                assertTrue(call(bridge, GitHubFunctions.EDIT, obj("repo", "owner/repo", "branch", "fix/phone", "path", "other")).getBoolean("ok"));
                cli = new Cli(bytes(delta("중간 설명") + done("PR #111을 확인했고 남은 수정까지 마쳤습니다.")));
            }
            attempts.add(cli);
            return cli;
        }, "", "폰유즈 수정과 결과 보고", "폰유즈 수정과 결과 보고", new WorkLedger(repos), visible::append, stages::add, null, null, 10_000, queue, "steering-id");
        assertEquals(List.of("", "room-abc", "room-abc"), ids);
        for (Cli cli : attempts.subList(1, 3)) {
            assertPullReceipt(cli.prompt());
            assertTrue(cli.prompt(), cli.prompt().contains("디시전 모델 차이인가?") && cli.prompt().contains("GPT 인"));
            assertFalse(cli.prompt(), cli.prompt().contains("폰유즈 수정과 결과 보고"));
        }
        assertTrue(visible.toString().contains("GPT 인"));
        assertEquals(1, repos.pulls); assertEquals(1, repos.edits);
        assertEquals("PR #111을 확인했고 남은 수정까지 마쳤습니다.", answer.text());
        assertEquals(1, answer.heard()); assertTrue(answer.usedTools());
        assertTrue(attempts.stream().allMatch(cli -> cli.closed));
    }

    @Test public void dropBeforeConversationIdRebuildsFromActualResultsAndOriginalTask() throws Exception {
        Repos repos = new Repos(); List<Cli> attempts = new ArrayList<>();
        var result = AgyRunner.run((id, bridge) -> {
            assertEquals("", id);
            Cli cli;
            if (attempts.isEmpty()) {
                call(bridge, PULL, PR);
                cli = new Cli(broken(delta("작업방 초안")));
            } else cli = new Cli(bytes(done("결과 확인")));
            attempts.add(cli);
            return cli;
        }, "", "트레이딩뷰 수정", "트레이딩뷰 수정", new WorkLedger(repos), null, null, null, null, 10_000, null, "");
        String restored = attempts.get(1).prompt();
        assertPullReceipt(restored);
        assertTrue(restored, restored.contains("트레이딩뷰 수정") && restored.contains("작업방 초안"));
        assertEquals(1, repos.pulls); assertEquals("결과 확인", result.text());
    }

    @Test public void forgottenRemoteSessionRebuildsFullRoomAndFinishes() throws Exception {
        Repos repos = new Repos();
        List<String> ids = new ArrayList<>(); List<Cli> attempts = new ArrayList<>();
        var result = AgyRunner.run((id, bridge) -> {
            ids.add(id); Cli cli;
            if (attempts.isEmpty()) {
                call(bridge, PULL, PR);
                cli = new Cli(broken(delta("설명하던 중")));
            } else if (attempts.size() == 1) cli = new Cli(bytes("conversation room-old not found\n"));
            else cli = new Cli(bytes(done("PR #111을 확인했습니다.")));
            attempts.add(cli); return cli;
        }, "room-old", "추가 지시", "이전 대화와 추가 지시", new WorkLedger(repos), null, null, null, null, 2000, null, "");
        assertEquals(List.of("room-old", "room-old", ""), ids);
        assertTrue(attempts.get(2).prompt().contains("이전 대화와 추가 지시"));
        assertPullReceipt(attempts.get(2).prompt());
        assertEquals(1, repos.pulls); assertEquals("PR #111을 확인했습니다.", result.text());
    }

    @Test public void stopDuringAQuietReadKillsOnlyThisProcess() throws Exception {
        var control = new GenerationPool.Control();
        var started = new java.util.concurrent.CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        var count = new AtomicInteger();
        var pipe = new PipedInputStream();
        try (var writer = new PipedOutputStream(pipe)) {
            Cli cli = new Cli(pipe);
            Thread worker = new Thread(() -> {
                try {
                    control.bind();
                    AgyRunner.run((id, bridge) -> { count.incrementAndGet(); started.countDown(); return cli; },
                        "", "작업", "작업", new WorkLedger(null), null, null, control::check, control.request, 900_000, null, "");
                } catch (Throwable e) { failure.set(e); } finally { control.unbind(); }
            });
            worker.start();
            assertTrue(started.await(2, java.util.concurrent.TimeUnit.SECONDS));
            control.stop(); worker.join(2000);
            assertFalse(worker.isAlive()); assertEquals(1, count.get());
            assertTrue(String.valueOf(failure.get()), failure.get() instanceof CancellationException);
            assertTrue(cli.closed);
        }
    }

    @Test public void workCanStreamLongerThanItsInactivityTimeout() throws Exception {
        PipedInputStream pipe = new PipedInputStream();
        PipedOutputStream writer = new PipedOutputStream(pipe);
        AtomicInteger starts = new AtomicInteger();
        var answer = AgyRunner.run((id, bridge) -> {
            assertEquals(1, starts.incrementAndGet());
            Thread producer = new Thread(() -> {
                try (writer) {
                    for (int i = 0; i < 9; i++) {
                        writer.write(delta("진행").getBytes(StandardCharsets.UTF_8)); writer.flush(); Thread.sleep(90);
                    }
                    writer.write(done("완료").getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) { throw new AssertionError(e); }
            });
            producer.start(); return new Cli(pipe);
        }, "", "", "", new WorkLedger(null), null, null, null, null, 400, null, "");
        assertEquals("완료", answer.text());
    }

    @Test public void stopLoginAndRepeatedSilentFailuresAreBounded() throws Exception {
        AtomicInteger count = new AtomicInteger();
        var cancel = new AtomicReference<Runnable>(RequestAbort.STOPPED);
        AgyRunner.Start start = (id, bridge) -> { count.incrementAndGet(); return new Cli(bytes("authentication required\n")); };
        assertThrows(CancellationException.class, () -> AgyRunner.run(start, "", "", "", new WorkLedger(null), null, null, null, cancel, 2000, null, ""));
        assertEquals(0, count.get()); cancel.set(null);
        assertThrows(IllegalStateException.class, () -> AgyRunner.run(start, "", "", "", new WorkLedger(null), null, null, null, cancel, 2000, null, ""));
        assertEquals(1, count.get()); count.set(0);
        IOException lost = assertThrows(IOException.class, () -> AgyRunner.run((id, bridge) -> {
            count.incrementAndGet(); return new Cli(bytes(""));
        }, "", "", "", new WorkLedger(null), null, null, null, null, 2000, null, ""));
        assertTrue(AgyRunner.streamLost(lost)); assertEquals(1 + StreamDrop.RETRIES, count.get());
    }

    @Test public void installedOlderVersionCanFinishItsLatestDraftReadOnly() throws Exception {
        String draft = "처음 " + "중간".repeat(13_000) + " PR #111 · GPT 인";
        JSONObject error = obj("role", WorkBook.ERROR, "text", "작업을 마치지 못했어요. " + DROP, "interruptedDraft", draft, "at", 100L);
        JSONObject room = obj("engine", WorkBook.ANTIGRAVITY, "state", WorkBook.IDLE, "messages", arr(error));
        assertTrue(WorkCheckpoint.canFinishAnswer(room, error));
        assertThrows(IllegalStateException.class, () -> WorkCheckpoint.reopenAnswer(room, 99, "neon", "high", "account", 200));
        WorkCheckpoint.reopenAnswer(room, 100, "neon", "high", "account", 200);
        WorkCheckpoint.resume(room, 201);
        assertTrue(WorkCheckpoint.get(room).getBoolean("readOnly"));
        assertTrue(WorkCheckpoint.context(room).contains("PR #111 · GPT 인"));
        assertFalse(WorkCheckpoint.canFinishAnswer(room, error));
    }
}
