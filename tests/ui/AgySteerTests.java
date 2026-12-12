package dev.jun.gyeot;

import dev.jun.gyeot.core.AgySteering;
import dev.jun.gyeot.core.WorkSteering;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 준: "추가메세지 보낸게 바로 반영이 안돼", "그래서 작업끝날때까지 대기열에 있어" (2026-12-03): a 작업창 room on Antigravity kept an
 * added instruction ("깃헙") in its queue until the whole turn ended, while agy called the app's tools every few seconds; the
 * other AIs take it at their next request. Now agy's next call of the app's tools answers with the user's added words (the
 * call not run), with the turn's own steer id; without words waiting, the tool runs as before.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=android.app.Application.class)
public class AgySteerTests {
    /** A tool that says it ran, counting its runs. */
    static final class Tools extends WorkTools {
        final List<String> ran = new ArrayList<>();
        @Override JSONArray declarations() {
            try { return new JSONArray().put(new JSONObject().put("name", "github_list").put("description", "list").put("parameters", new JSONObject().put("type", "object").put("properties", new JSONObject()))); }
            catch (Exception e) { throw new IllegalStateException(e); }
        }
        @Override JSONObject run(String name, Object arguments) { ran.add(name); try { return new JSONObject().put("ok", true).put("items", 3); } catch (Exception e) { throw new IllegalStateException(e); } }
    }
    /** The room's queue: words waiting until taken. */
    static final class Queue implements WorkSteering {
        final List<String> waiting = new ArrayList<>();
        @Override public boolean pending() { return !waiting.isEmpty(); }
        @Override public JSONArray take() throws Exception {
            JSONArray out = new JSONArray();
            for (String w : waiting) out.put(new JSONObject().put("role", "user").put("content", w));
            waiting.clear();
            return out;
        }
    }
    private static String call(AgyRunner.Bridge bridge, int id) throws Exception {
        return bridge.answer(new JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", "tools/call")
            .put("params", new JSONObject().put("name", "github_list").put("arguments", new JSONObject().put("repo", "alibowbow/myaide"))).toString());
    }
    private static JSONObject said(String reply) throws Exception {
        return new JSONObject(new JSONObject(reply).getJSONObject("result").getJSONArray("content").getJSONObject(0).getString("text"));
    }

    private static JSONObject tool(AgyRunner.Bridge bridge, String name, JSONObject args) throws Exception {
        return said(bridge.answer(new JSONObject().put("jsonrpc","2.0").put("id", 1).put("method","tools/call")
            .put("params", new JSONObject().put("name",name).put("arguments",args)).toString()));
    }

    @Test public void mergeInTheSelectedRoomWorksOnTheFirstCommandAndOnLiveSteering() throws Exception {
        String repo = "alibowbow/myaide", base = "claude/dazzling-thompson-xj63vh", sha = "a".repeat(40);
        for (boolean duringTurn : new boolean[]{false,true}) {
            List<String> writes = new ArrayList<>();
            JSONObject pr = new JSONObject().put("number",121).put("title","카톡 에이전트 2.0 프로토타입").put("state","open")
                .put("head",new JSONObject().put("sha",sha).put("ref","feat/kakao-agent-v2-prototype"))
                .put("base",new JSONObject().put("ref",base));
            String pulls = "repos/" + repo + "/pulls";
            GitHubRunner.Transport api = (method,url,headers,body,timeout,cancel) -> {
                String path = url.substring(dev.jun.gyeot.core.GitHubFunctions.API.length()+1);
                Object data;
                try {
                    if ("GET".equals(method) && path.startsWith(pulls+"?state=open")) data = new JSONArray().put(pr);
                    else if ("GET".equals(method) && path.startsWith(pulls+"/121/files?"))
                        data = new JSONArray().put(new JSONObject().put("filename","app/build.gradle").put("patch","+        versionName '0.4.835'"));
                    else if ("GET".equals(method) && path.equals(pulls+"/121")) data = pr;
                    else if ("PUT".equals(method) && path.equals(pulls+"/121/merge")) {
                        writes.add(path);
                        assertEquals(sha,new JSONObject(new String(body,java.nio.charset.StandardCharsets.UTF_8)).getString("sha"));
                        data = new JSONObject().put("merged",true).put("sha","b".repeat(40));
                    } else throw new AssertionError(method + " " + path);
                } catch (org.json.JSONException error) { throw new AssertionError(error); }
                return new OpenAiAccount.Http.Exchange(200,new java.io.ByteArrayInputStream(data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),() -> {});
            };
            GitHubRunner github = new GitHubRunner(new dev.jun.gyeot.core.GitHubTools("test",true,repo),null,() -> false,api).chosen();
            WorkLedger ledger = new WorkLedger(github);
            Queue queue = new Queue();
            JSONObject merge = new JSONObject().put("repo",repo).put("number",121).put("expected_head_sha",sha).put("base",base).put("merge_method","squash");
            JSONArray turns = new JSONArray().put(new JSONObject().put("role","user").put("content",duringTurn ? "카톡 PR 상태 알려줘" : "머지해줘 835"));
            AgyRunner.RoomTurns room = new AgyRunner.RoomTurns(turns,ledger,queue);
            try (AgyRunner.Bridge bridge = new AgyRunner.Bridge(ledger,null,null,room,AgySteering.id())) {
                if (duringTurn) {
                    assertTrue(tool(bridge,"github_merge_pull_request",merge).getBoolean("unchanged"));
                    queue.waiting.add("머지해줘 835");
                    JSONObject delivered = tool(bridge,"github_merge_pull_request",merge);
                    assertTrue(delivered.getBoolean("skipped_for_user_instruction"));
                    assertTrue(delivered.getString("current_tool_instructions").contains("PR #121"));
                    assertTrue(writes.isEmpty());
                }
                assertTrue(room.mergeGuidance().contains("PR #121"));
                assertTrue(tool(bridge,"github_get",new JSONObject().put("path",pulls+"/121")).getBoolean("ok"));
                assertTrue(tool(bridge,"github_merge_pull_request",merge).getBoolean("merged"));
                assertTrue(tool(bridge,"github_merge_pull_request",merge).getBoolean("merged"));
                assertEquals(List.of(pulls+"/121/merge"),writes);
                assertEquals("room history is owned by the workroom",1,turns.length());
                queue.waiting.add("머지 취소");
                assertTrue(tool(bridge,"github_get",new JSONObject().put("path",pulls+"/121")).getBoolean("skipped_for_user_instruction"));
                assertEquals("",room.mergeGuidance());
            }
        }
    }

    @Test public void anAddedInstructionReachesAgyAtItsNextToolCall() throws Exception {
        Tools tools = new Tools(); Queue queue = new Queue(); List<String> stages = new ArrayList<>();
        String id = AgySteering.id();
        try (AgyRunner.Bridge bridge = new AgyRunner.Bridge(tools, stages::add, null, queue, id)) {
            // Nothing added: the tool runs.
            assertTrue(said(call(bridge, 1)).getBoolean("ok"));
            assertEquals(List.of("github_list"), tools.ran);
            // "깃헙" sent while agy works: its next call is not run and answers with the words and this turn's steer id.
            queue.waiting.add("깃헙");
            JSONObject steered = said(call(bridge, 2));
            assertTrue(steered.toString(), steered.getBoolean("skipped_for_user_instruction"));
            assertEquals(id, steered.getString("steer_id"));
            assertEquals("깃헙", steered.getJSONArray("user_messages").getString(0));
            assertEquals("the call with words waiting did not run", 1, tools.ran.size());
            assertEquals(1, bridge.heard);
            assertTrue(stages.toString(), stages.contains("추가 지시를 Antigravity에 전하는 중"));
            assertFalse("taken once", queue.pending());
            // Called again under the new words: it runs.
            assertTrue(said(call(bridge, 3)).getBoolean("ok"));
            assertEquals(2, tools.ran.size());
        }
    }

    @Test public void withoutTheRoomsQueueTheToolsRunAsBefore() throws Exception {
        Tools tools = new Tools();
        try (AgyRunner.Bridge bridge = new AgyRunner.Bridge(tools, null, null)) {
            assertTrue(said(call(bridge, 1)).getBoolean("ok"));
            assertEquals(1, tools.ran.size());
            assertEquals(0, bridge.heard);
        }
    }
}
