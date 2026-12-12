package dev.jun.gyeot;

import dev.jun.gyeot.core.GenerationPool;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.GitHubTools;
import dev.jun.gyeot.core.WorkBook;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 준: "작업창에서 깃헙 저장소 선택없음으로 대화하다가 중간에 저장소를 설정했는데 인식을 못하고 저장소를 알려달라고해".
 * Antigravity keeps one agy conversation per room and is sent only the new messages; the GitHub instructions (the repository,
 * or "No GitHub repository is selected … ask which one to use") went with the first turn only. A repository chosen later
 * now starts agy's conversation again with the whole room and the new instructions; an unchanged room still continues it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class AgyRepoChangeTests {
    private static final String ROOM = "room-repo";
    /** One turn of the stand-in agy: the conversation it was told to continue and what it was sent. */
    record Turn(String conversation, String prompt) {}
    private final List<String> conversations = new ArrayList<>();
    private final List<AgyWorkRecoveryTests.Cli> clis = new ArrayList<>();

    @After public void noFake() { AgyRunner.starter = null; }

    private void fake() {
        AgyRunner.starter = (conversation, bridge) -> {
            String reply = "{\"event\":\"result\",\"result\":{\"status\":\"SUCCESS\",\"response\":\"알겠어요\",\"conversation_id\":\"conv-" + (clis.size() + 1) + "\"}}\n";
            AgyWorkRecoveryTests.Cli cli = new AgyWorkRecoveryTests.Cli(new ByteArrayInputStream(reply.getBytes(StandardCharsets.UTF_8)));
            conversations.add(conversation); clis.add(cli);
            return cli;
        };
    }
    private static GitHubRunner repo(String name, boolean write) {
        return new GitHubRunner(new GitHubTools("ghp_test", write, name), new java.util.concurrent.atomic.AtomicReference<>(), () -> false).chosen();
    }
    private static JSONArray talk(String... lines) throws Exception {
        JSONArray turns = new JSONArray();
        for (int i = 0; i < lines.length; i++) turns.put(new JSONObject().put("role", i % 2 == 0 ? "user" : "assistant").put("content", lines[i]));
        return turns;
    }
    /** One 작업창 turn on Antigravity, as AssistantService.runWork sends it (TeamModels.run with the room's tools). */
    private Turn sent(AppStore store, WorkTools tools, String... lines) throws Exception {
        JSONObject profile = new JSONObject().put("engine", WorkBook.ANTIGRAVITY).put("model", "gemini-4-neon").put("effort", "high");
        int before = clis.size();
        WorkClient.Result r = new TeamModels(store).run(profile, "2026-12-10", talk(lines), "", false, false, false, tools, "", ROOM,
            null, t -> {}, s -> {}, () -> {}, new GenerationPool.Control());
        assertEquals("알겠어요", r.text);
        assertEquals("one agy run a turn", before + 1, clis.size());
        return new Turn(conversations.get(conversations.size() - 1), clis.get(clis.size() - 1).prompt());
    }

    @Test public void aRepositoryChosenMidConversationReachesAntigravity() throws Exception {
        AppStore store = BrowserModelTests.antigravity();
        fake();
        // 1) No repository: agy is told so, and to ask which one if the request needs one.
        Turn first = sent(store, repo("", false), "앱 버그 좀 봐 줘");
        assertEquals("", first.conversation());
        assertTrue(first.prompt(), first.prompt().contains("No GitHub repository is selected for this workroom"));
        // 2) The same room, still no repository: agy's conversation goes on with only the new message.
        Turn same = sent(store, repo("", false), "앱 버그 좀 봐 줘", "어느 저장소에서 볼까요?", "메인 화면이 느려");
        assertEquals("conv-1", same.conversation());
        assertTrue(same.prompt(), same.prompt().startsWith("(이어지는 대화)"));
        assertTrue(same.prompt(), same.prompt().contains("메인 화면이 느려"));
        assertFalse(same.prompt(), same.prompt().contains("You can work on the user's GitHub repositories"));
        // 3) The repository chosen on the composer's picker: a new conversation with the whole room and the new instructions.
        Turn chosen = sent(store, repo("alibowbow/myaide", false), "앱 버그 좀 봐 줘", "어느 저장소에서 볼까요?", "메인 화면이 느려", "어디서 볼까요? 저장소를 알려 주세요.", "저장소 골랐어");
        assertEquals("a changed repository starts agy afresh", "", chosen.conversation());
        assertTrue(chosen.prompt(), chosen.prompt().contains("The user chose the GitHub repository alibowbow/myaide"));
        assertTrue(chosen.prompt(), chosen.prompt().contains("do not ask for the repository again"));
        assertFalse(chosen.prompt(), chosen.prompt().contains("No GitHub repository is selected"));
        assertTrue("the whole room goes with it", chosen.prompt().contains("앱 버그 좀 봐 줘") && chosen.prompt().contains("저장소 골랐어"));
        // 4) Then that conversation goes on as before.
        Turn after = sent(store, repo("alibowbow/myaide", false), "앱 버그 좀 봐 줘", "어느 저장소에서 볼까요?", "메인 화면이 느려", "어디서 볼까요? 저장소를 알려 주세요.", "저장소 골랐어", "알겠어요", "고쳐 줘");
        assertEquals("conv-3", after.conversation());
        assertTrue(after.prompt(), after.prompt().startsWith("(이어지는 대화)") && after.prompt().contains("고쳐 줘"));
        // 5) Turning 저장소 바꾸기 허용 on changes what agy may do: a new conversation too.
        Turn write = sent(store, repo("alibowbow/myaide", true), "앱 버그 좀 봐 줘", "어느 저장소에서 볼까요?", "메인 화면이 느려", "어디서 볼까요? 저장소를 알려 주세요.", "저장소 골랐어", "알겠어요", "고쳐 줘", "알겠어요", "PR 열어 줘");
        assertEquals("", write.conversation());
        assertTrue(write.prompt(), write.prompt().contains("read and change"));
    }

    @Test public void aConversationKeptBeforeTheUpdateStartsAgainOnce() throws Exception {
        AppStore store = BrowserModelTests.antigravity();
        fake();
        // As 0.4.840 and before kept it: no setup recorded (the room may have chosen a repository since).
        store.antigravity.remember(UsageLedger.WORK + ":" + ROOM, new AntigravityAccount.Session("conv-old", 1, Integer.toHexString("앱 버그 좀 봐 줘".hashCode()), store.antigravity.slug("gemini-4-neon", "high")));
        Turn t = sent(store, repo("alibowbow/myaide", false), "앱 버그 좀 봐 줘", "어느 저장소에서 볼까요?", "저장소 골랐어");
        assertEquals("", t.conversation());
        assertTrue(t.prompt(), t.prompt().contains("The user chose the GitHub repository alibowbow/myaide"));
        Turn next = sent(store, repo("alibowbow/myaide", false), "앱 버그 좀 봐 줘", "어느 저장소에서 볼까요?", "저장소 골랐어", "알겠어요", "고쳐 줘");
        assertEquals("conv-1", next.conversation());
    }

    @Test public void theSetupNamesTheRepositoryAndPermissionOnly() throws Exception {
        assertNotEquals(repo("", false).setup(), repo("alibowbow/myaide", false).setup());
        assertNotEquals(repo("alibowbow/myaide", false).setup(), repo("alibowbow/engine", false).setup());
        assertNotEquals(repo("alibowbow/myaide", false).setup(), repo("alibowbow/myaide", true).setup());
        assertEquals("the same repository spelled otherwise", repo("alibowbow/myaide", false).setup(), repo("Alibowbow/MyAide", false).setup());
        // The turn's merge guidance (which follows every turn on its own) does not change it.
        GitHubRunner r = repo("alibowbow/myaide", false); String before = r.setup();
        r.inspectMerge(talk("PR 7 머지해 줘"));
        assertEquals(before, r.setup());
        // Combined tools carry it; tools without GitHub have none.
        assertEquals(r.setup(), WorkTools.combine(new AgyWorkRecoveryTests.Repos(), r).setup());
        assertEquals("", new AgyWorkRecoveryTests.Repos().setup());
        // The kept digest is not the repository's name.
        assertFalse(AntigravityAccount.setupDigest(r.setup()).contains("myaide"));
        assertEquals("-", AntigravityAccount.setupDigest(""));
        // Every engine is told a repository chosen mid-conversation replaces the earlier none.
        assertTrue(GitHubFunctions.instructions(false, "alibowbow/myaide", true).contains("do not ask for the repository again"));
    }
}
