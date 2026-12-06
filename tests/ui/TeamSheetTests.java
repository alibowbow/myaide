package dev.jun.gyeot;

import android.app.Activity;
import android.app.Dialog;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import dev.jun.gyeot.core.GenerationPool;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.TeamCrew;
import dev.jun.gyeot.core.WorkBook;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 작업창's agent team after mixdog (core/TeamCrew, TeamSeats, TeamTools, WorkTeamUi; 준: "mixdog 이 프로젝트를 벤치마킹해서 우리의
 * 팀 기능을 완전히 갈아엎자", "생각깊이 자동 판정은 우리 무료 모델로 해도 되지 않을까?"). The team's card: the room's 위임 방식 at the
 * end of one line, the 팀장's 실패하면, one row per role whose menu is the model menu every chat has (with 생각 깊이 자동, 자동 (앱이
 * 고름), 실패하면, 끄기). 자동 never seats a paid key. A member on a fake ChatGPT: it gets the brief and its role's rules only, its
 * report comes back once with its model, a member still at work is the lead's follow-up, and 생각 깊이 자동 sends the level a
 * free model judged from its brief.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TeamSheetTests {
    private WorkClient.Opener realOpener = WorkClient.opener;
    private WorkClient.Bearer realBearer = WorkClient.bearer;
    @After public void tearDown() { WorkClient.opener = realOpener; WorkClient.bearer = realBearer; EffortJudges.fake = null; }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); }
    private static View card(PopupWindow menu) { View card = menu.getContentView(); BrowserModelTests.lay(card, menu.getWidth()); return card; }

    /** A room with the Antigravity fixture (a subscription: 자동 seats it) and the anchor the card falls from. */
    private static Object[] screen(AppStore store) throws Exception {
        String id = PopupMenuTests.room("팀 화면");
        Activity a = Robolectric.buildActivity(Activity.class).setup().get(); Ui ui = new Ui(a);
        FrameLayout root = new FrameLayout(a); Button anchor = new Button(a); anchor.setText("팀");
        root.addView(anchor, new FrameLayout.LayoutParams(-2, -2)); a.setContentView(root); idle();
        ScopedModels room = new ScopedModels(store, id);
        room.chooseEngine(WorkBook.ANTIGRAVITY);
        WorkTeamUi team = new WorkTeamUi(a, ui, store, room, (e, m) -> new TeamRoster(store).label(e, m), () -> {});
        return new Object[]{a, team, anchor, room};
    }

    private void theCard(String name) throws Exception {
        AppStore store = BrowserModelTests.antigravity();
        Object[] s = screen(store); Activity a = (Activity) s[0]; WorkTeamUi team = (WorkTeamUi) s[1]; ScopedModels room = (ScopedModels) s[3];
        assertEquals("협업 at first (mixdog's balanced)", TeamCrew.TEAM, room.teamMode());
        team.show((View) s[2]); idle();
        Dialog d = ShadowDialog.getLatestDialog(); assertNotNull("the team's card", d); assertTrue(d.isShowing());
        View decor = d.getWindow().getDecorView();
        for (String label : new String[]{"혼자", "거들기", "협업", "스웜"}) assertNotNull("위임 방식 " + label, PopupMenuTests.text(decor, label));
        assertNotNull("what 협업 does", PopupMenuTests.text(decor, TeamCrew.modeNote(TeamCrew.TEAM)));
        android.widget.TextView label = (android.widget.TextView) PopupMenuTests.text(decor, "위임");
        assertNotNull(label); assertEquals("the line's name stays one line beside the four modes", 1, label.getLineCount());
        View four = PopupMenuTests.text(decor, "스웜");
        int[] at = new int[2], end = new int[2]; four.getLocationOnScreen(at); d.getWindow().getDecorView().getLocationOnScreen(end);
        assertTrue("스웜 inside the card", at[0] + four.getWidth() <= end[0] + d.getWindow().getDecorView().getWidth());
        assertNotNull("the 팀장", PopupMenuTests.text(decor, "팀장"));
        for (TeamCrew.Role r : TeamCrew.ROLES) assertNotNull("a row for " + r.label(), PopupMenuTests.text(decor, r.label()));
        // 자동 seats the subscription the room uses (Antigravity), never a paid key.
        TeamSeats.Seat worker = new TeamSeats(store).seat(TeamCrew.WORKER, room);
        assertNotNull(worker); assertEquals(WorkBook.ANTIGRAVITY, worker.engine()); assertFalse("자동", worker.picked());
        // 준: "에이전트팀에 왜 하나빼고 왜 다 네온만 쓰는거야? 자동인데": the roles spread over what Antigravity offers.
        java.util.Map<String, String> byRole = new java.util.LinkedHashMap<>();
        for (TeamSeats.Seat seated : new TeamSeats(store).plan(room)) byRole.put(seated.role().id(), seated.model());
        assertEquals("every role seated", TeamCrew.ROLES.size(), byRole.size());
        assertTrue("not one model everywhere: " + byRole, new java.util.HashSet<>(byRole.values()).size() >= 3);
        assertEquals("글쓴이 is Claude when there is one: " + byRole, "claude-opus-5-5", byRole.get(TeamCrew.WRITER.id()));
        assertNotNull("the row says so", PopupMenuTests.text(decor, "자동 · Antigravity " + new TeamRoster(store).label(WorkBook.ANTIGRAVITY, byRole.get(TeamCrew.HEAVY.id()))));
        PopupMenuTests.shot(a, d, name);
        // 스웜 at the end of the line: the room's, and new rooms'.
        View swarm = PopupMenuTests.text(decor, "스웜"); while (!swarm.isClickable() && swarm.getParent() instanceof View p) swarm = p;
        assertTrue(swarm.performClick()); idle();
        assertEquals(TeamCrew.SWARM, room.teamMode());
        assertEquals("new rooms take it too", TeamCrew.SWARM, TeamSeats.mode(store));
        assertNotNull("its note now", PopupMenuTests.text(d.getWindow().getDecorView(), TeamCrew.modeNote(TeamCrew.SWARM)));
    }
    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void theTeamsCardOnAPhone() throws Exception { theCard("team_card_phone"); }
    @Test @Config(qualifiers = PopupMenuTests.FOLD) public void theTeamsCardOnAFold() throws Exception { theCard("team_card_fold"); }

    /** A role's row opens the model menu every chat has: a model of its own, 생각 깊이 자동, 자동 again, 실패하면, 끄기. */
    @Test @Config(qualifiers = PopupMenuTests.PHONE) public void aRolesMenuIsTheModelMenu() throws Exception {
        AppStore store = BrowserModelTests.antigravity();
        Object[] s = screen(store); WorkTeamUi team = (WorkTeamUi) s[1]; ScopedModels room = (ScopedModels) s[3];
        TeamSeats seats = new TeamSeats(store);
        team.show((View) s[2]); idle();
        View decor = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        View row = PopupMenuTests.text(decor, "일꾼"); while (!row.isClickable() && row.getParent() instanceof View p) row = p;
        assertTrue(row.performClick()); idle();
        PopupWindow menu = BrowserModelTests.latest(); assertNotNull("the model menu", menu);
        View c = card(menu);
        for (String r : new String[]{"다른 AI", "모델 설정", "자동 (앱이 고름)", "실패하면", "이 역할 끄기"}) assertNotNull(r, BrowserModelTests.row(c, r));
        assertNull("Antigravity's models carry their depth in their names: no depth row", BrowserModelTests.row(c, "생각 깊이"));
        BrowserModelTests.shot(c, "team_role_menu");

        // Another model: the role's own; the room's choice untouched.
        String other = new TeamRoster(store).label(WorkBook.ANTIGRAVITY, "claude-opus-5-5");
        View pick = BrowserModelTests.row(c, other); assertNotNull("another model " + other, pick);
        assertTrue(pick.performClick()); idle();
        TeamSeats.Seat worker = seats.seat(TeamCrew.WORKER, room);
        assertTrue("picked: the role's own", worker.picked());
        assertEquals("claude-opus-5-5", worker.model());
        assertNotEquals("the room's model untouched", "claude-opus-5-5", room.model(WorkBook.ANTIGRAVITY));

        // On a model with levels (ChatGPT's), 생각 깊이 → 자동: a free model will judge each brief; the role stays its own.
        BuddyEarTests.connectGpt(store);
        ScopedModels.team(store, TeamCrew.WORKER.id(), WorkBook.CHATGPT, "gpt-6.1-sol", true); seats.own(TeamCrew.WORKER.id(), true);
        row = PopupMenuTests.text(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "일꾼"); while (!row.isClickable() && row.getParent() instanceof View p) row = p;
        assertTrue(row.performClick()); idle();
        c = card(BrowserModelTests.latest());
        View depthRow = BrowserModelTests.row(c, "생각 깊이"); assertNotNull("ChatGPT's levels: a depth row", depthRow);
        assertTrue(depthRow.performClick()); idle();
        View depth = card(BrowserModelTests.latest());
        View auto = BrowserModelTests.row(depth, ModelPopover.AUTO_DEPTH);
        assertNotNull("자동 heads the depth card", auto);
        BrowserModelTests.shot(depth, "team_role_depth");
        assertTrue(auto.performClick()); idle();
        worker = seats.seat(TeamCrew.WORKER, room);
        assertTrue("생각 깊이 자동 on", worker.profile().optBoolean("autoEffort"));
        assertTrue("still its own", worker.picked());
        assertEquals(WorkBook.CHATGPT, worker.engine());

        // 실패하면 → 넘기지 않음; 자동 (앱이 고름); 끄기.
        row = PopupMenuTests.text(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "일꾼"); while (!row.isClickable() && row.getParent() instanceof View p) row = p;
        assertTrue(row.performClick()); idle();
        c = card(BrowserModelTests.latest());
        assertTrue(BrowserModelTests.row(c, "실패하면").performClick()); idle();
        View picks = card(BrowserModelTests.latest());
        assertTrue(BrowserModelTests.row(picks, "넘기지 않음").performClick()); idle();
        assertEquals(TeamSeats.NONE, seats.fallback(TeamCrew.WORKER.id()));
        assertTrue("넘기지 않음: nobody after it", seats.seat(TeamCrew.WORKER, room).fallbacks().isEmpty());

        row = PopupMenuTests.text(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "일꾼"); while (!row.isClickable() && row.getParent() instanceof View p) row = p;
        assertTrue(row.performClick()); idle();
        assertTrue(BrowserModelTests.row(card(BrowserModelTests.latest()), "자동 (앱이 고름)").performClick()); idle();
        assertFalse("the app's again", seats.own(TeamCrew.WORKER.id()));

        row = PopupMenuTests.text(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "일꾼"); while (!row.isClickable() && row.getParent() instanceof View p) row = p;
        assertTrue(row.performClick()); idle();
        assertTrue(BrowserModelTests.row(card(BrowserModelTests.latest()), "이 역할 끄기").performClick()); idle();
        assertNull("off: the lead is not offered it", seats.seat(TeamCrew.WORKER, room));
        assertNotNull(PopupMenuTests.text(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "꺼짐"));
    }

    /** 자동 never spends a paid key (OpenAI API, a ChatGPT key, Claude's, Gemini); the user may still seat one by hand. */
    @Test public void autoNeverSeatsAPaidKey() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        RuntimeEnvironment.getApplication().getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        store.settings.edit().putString("openaiApiModels", new JSONArray().put(new JSONObject().put("id", "gpt-6-luna").put("name", "GPT-6 Luna")).toString())
            .putString("openaiApiModel", "gpt-6-luna").putLong("openaiApiModelsAt", System.currentTimeMillis()).putString("openaiApiModelsEpoch", "initial").commit();
        BrowserModelTests.groq(store);
        assertTrue(store.ready(WorkBook.OPENAI));
        assertTrue("the key is paid", TeamSeats.paid(store, WorkBook.OPENAI));
        assertFalse("Groq is free", TeamSeats.paid(store, WorkBook.GROQ));
        String id = PopupMenuTests.room("팀 요금");
        ScopedModels room = new ScopedModels(store, id); room.chooseEngine(WorkBook.OPENAI);
        TeamSeats seats = new TeamSeats(store);
        assertNull("no free AI with tools: 자동 seats nobody (not the room's paid key, not toolless Groq)", seats.auto(TeamCrew.WORKER.id(), room));
        assertTrue("no team", seats.plan(room).isEmpty());
        assertEquals("the lead's 자동 실패하면 hands no paid key", 0, seats.leadChain(room, WorkBook.OPENAI).length());
        // By hand: the role's own, paid or not.
        ScopedModels.team(store, TeamCrew.WORKER.id(), WorkBook.OPENAI, "gpt-6-luna", true); seats.own(TeamCrew.WORKER.id(), true);
        TeamSeats.Seat worker = seats.seat(TeamCrew.WORKER, room);
        assertNotNull(worker); assertEquals(WorkBook.OPENAI, worker.engine()); assertTrue(worker.picked());
    }

    /** The team list from before the rebuild: a hand-made 검토 profile becomes the 검토자's model, the first other the 일꾼's; once. */
    @Test public void theOldListSeatsItsModelsOnce() throws Exception {
        AppStore store = BrowserModelTests.antigravity();
        JSONArray old = new JSONArray()
            .put(new JSONObject().put("id", "a1").put("name", "검토").put("customName", true).put("engine", WorkBook.ANTIGRAVITY).put("model", "claude-opus-5-5").put("effort", "").put("enabled", true))
            .put(new JSONObject().put("id", "a2").put("name", "Gemini 4 Neon (High)").put("customName", false).put("engine", WorkBook.ANTIGRAVITY).put("model", "gemini-4-neon-high").put("effort", "").put("enabled", true));
        store.settings.edit().putString("workTeamProfiles", old.toString()).commit();
        TeamSeats seats = new TeamSeats(store);
        seats.migrate();
        assertTrue(seats.own(TeamCrew.REVIEWER.id())); assertEquals("claude-opus-5-5", ScopedModels.teamIfSet(store, "reviewer").model(WorkBook.ANTIGRAVITY));
        assertTrue(seats.own(TeamCrew.WORKER.id())); assertEquals("gemini-4-neon-high", ScopedModels.teamIfSet(store, "worker").model(WorkBook.ANTIGRAVITY));
        assertFalse("the rest stay 자동", seats.own(TeamCrew.HEAVY.id()));
        seats.own(TeamCrew.WORKER.id(), false); seats.migrate();
        assertFalse("once", seats.own(TeamCrew.WORKER.id()));
    }

    // ── 팀원 실행 (가짜 ChatGPT) ────────────────────────────────────────────────

    private static String sse(String text) {
        try {
        JSONObject delta = new JSONObject().put("type", "response.output_text.delta").put("output_index", 0).put("content_index", 0).put("delta", text);
        JSONObject message = new JSONObject().put("type", "message").put("role", "assistant")
            .put("content", new JSONArray().put(new JSONObject().put("type", "output_text").put("text", text)));
        JSONObject done = new JSONObject().put("type", "response.completed").put("response", new JSONObject().put("id", "resp_1").put("output", new JSONArray().put(message)));
        return "data: " + delta + "\n\ndata: " + done + "\n\n";
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }
    /** ChatGPT answers each member by its brief; every request kept. */
    private List<String> fakeGpt(Map<String, String> byBrief) {
        List<String> sent = new CopyOnWriteArrayList<>();
        WorkClient.bearer = account -> "sk-test-0000000000000000000000";
        WorkClient.opener = (method, url, headers, body, timeoutMs, cancel) -> {
            String b = new String(body, StandardCharsets.UTF_8); sent.add(b);
            String answer = "Status: blocked\nResult: 모르는 지시\nEvidence: 없음\nOpen: none";
            for (Map.Entry<String, String> e : byBrief.entrySet()) if (b.contains(e.getKey())) answer = e.getValue();
            return new OpenAiAccount.Http.Exchange(200, new ByteArrayInputStream(sse(answer).getBytes(StandardCharsets.UTF_8)), Map.of(), () -> {});
        };
        return sent;
    }
    private static JSONObject wait(TeamTools team, JSONObject args) { return team.run(TeamCrew.TOOL, args); }

    @Test public void membersWorkFromTheirBriefAndReportOnce() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        BuddyEarTests.connectGpt(store);
        String id = PopupMenuTests.room("팀 실행");
        ScopedModels room = new ScopedModels(store, id); room.chooseEngine(WorkBook.CHATGPT);
        TeamSeats seats = new TeamSeats(store);
        for (String role : new String[]{"worker", "reviewer"}) { ScopedModels.team(store, role, WorkBook.CHATGPT, "gpt-6.1-sol", true); seats.own(role, true); }
        List<TeamSeats.Seat> crew = seats.plan(room);
        assertEquals("the two seated by hand (ChatGPT on a key is paid: 자동 seats no other)", 2, crew.size());
        List<String> sent = fakeGpt(Map.of("Brief: 로그인 버그", "Status: done\nResult: Login.java 42줄의 null 처리가 원인이에요.\nEvidence: Login.java:42\nOpen: none",
            "Brief: 문서 검토", "Status: partial\nResult: 절반 봤어요\nEvidence: README.md:3\nOpen: 나머지 절반"));
        GenerationPool.Control control = new GenerationPool.Control();
        JSONArray[] seen = {null};
        try (TeamTools team = new TeamTools(store, id, new TeamModels(store), TeamCrew.TEAM, crew, "2026-12-06", control, a -> seen[0] = a, null)) {
            JSONArray names = new JSONArray(); JSONArray declared = team.declarations();
            for (int i = 0; i < declared.length(); i++) names.put(declared.getJSONObject(i).getString("name"));
            assertTrue("the lead's team tool " + names, names.toString().contains("\"team\""));
            assertFalse("no explore without GitHub " + names, names.toString().contains("\"explore\""));
            assertTrue("the lead's rules", team.instructions().contains("# Agent team · 협업"));

            JSONObject a = wait(team, new JSONObject().put("action", "spawn").put("role", "worker").put("tag", "login").put("brief", "로그인 버그의 원인을 찾아 줘"));
            assertTrue(a.toString(), a.optBoolean("ok"));
            wait(team, new JSONObject().put("action", "spawn").put("role", "검토자").put("brief", "문서 검토: README의 설치 절을 봐 줘"));
            assertTrue("work is outstanding while they run or report", team.outstanding());
            JSONObject reports = wait(team, new JSONObject().put("action", "wait"));
            JSONArray got = reports.getJSONArray("reports");
            assertEquals(reports.toString(), 2, got.length());
            JSONObject login = null, review = null;
            for (int i = 0; i < got.length(); i++) { JSONObject r = got.getJSONObject(i); if ("login".equals(r.optString("tag"))) login = r; else review = r; }
            assertNotNull(login); assertNotNull(review);
            assertEquals("done", login.optString("status")); assertEquals("Login.java 42줄의 null 처리가 원인이에요.", login.optString("result"));
            assertEquals("chatgpt/gpt-6.1-sol", login.optString("model"));
            assertEquals("partial", review.optString("status")); assertEquals("나머지 절반", review.optString("open"));
            assertEquals("reviewer-1", review.optString("tag"));
            assertFalse("each report given once", team.outstanding());
            assertEquals(0, wait(team, new JSONObject().put("action", "wait")).getJSONArray("reports").length());

            // What the members read: the brief and their role's rules, never the lead's conversation.
            String toWorker = null; for (String b : sent) if (b.contains("로그인 버그")) toWorker = b;
            assertNotNull(toWorker);
            assertTrue("its role's rules", toWorker.contains("You are the 일꾼 (worker)"));
            assertTrue("the report contract", toWorker.contains("Status: done"));
            assertFalse("not the other member's brief", toWorker.contains("README의 설치 절"));
            assertNotNull("the room's progress was published", seen[0]);
            boolean done = false; for (int i = 0; i < seen[0].length(); i++) done |= "done".equals(seen[0].getJSONObject(i).optString("state"));
            assertTrue(seen[0].toString(), done);

            // A send continues the same member with what it said before.
            wait(team, new JSONObject().put("action", "send").put("tag", "login").put("message", "로그인 버그 고친 안도 한 줄로"));
            wait(team, new JSONObject().put("action", "wait").put("tags", new JSONArray().put("login")));
            String again = sent.get(sent.size() - 1);
            assertTrue("its own earlier answer goes with it", again.contains("Login.java 42줄의 null 처리가 원인이에요.") && again.contains("고친 안도 한 줄로"));

            // Carried to the room's next turn.
            JSONArray carried = team.export(); assertEquals(2, carried.length());
            try (TeamTools next = new TeamTools(store, id, new TeamModels(store), TeamCrew.TEAM, crew, "2026-12-06", new GenerationPool.Control(), x -> {}, carried)) {
                JSONObject status = next.run(TeamCrew.TOOL, new JSONObject().put("action", "status"));
                assertEquals("the same members next turn", 2, status.getJSONArray("members").length());
                assertFalse(next.outstanding());
            }
        }
    }

    /** The lead answered while a member worked: the app waits and hands the reports back as its notice, once. */
    @Test public void aMemberStillAtWorkIsTheLeadsFollowUp() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        BuddyEarTests.connectGpt(store);
        String id = PopupMenuTests.room("팀 후속");
        ScopedModels room = new ScopedModels(store, id); room.chooseEngine(WorkBook.CHATGPT);
        TeamSeats seats = new TeamSeats(store);
        ScopedModels.team(store, "worker", WorkBook.CHATGPT, "gpt-6.1-sol", true); seats.own("worker", true);
        fakeGpt(Map.of("Brief: 표 만들기", "Status: done\nResult: 표를 만들었어요\nEvidence: 계산 3줄\nOpen: none"));
        try (TeamTools team = new TeamTools(store, id, new TeamModels(store), TeamCrew.TEAM, seats.plan(room), "2026-12-06", new GenerationPool.Control(), a -> {}, null)) {
            team.run(TeamCrew.TOOL, new JSONObject().put("action", "spawn").put("role", "worker").put("brief", "표 만들기: 세 줄"));
            assertTrue(team.outstanding());
            String notice = team.followUp();
            assertTrue("the app's notice, never the user's words", notice.startsWith("[App notice — not the user's words]"));
            assertTrue("the report in it " + notice, notice.contains("표를 만들었어요"));
            assertFalse("nothing more", team.outstanding());
        }
    }

    /** 생각 깊이 자동 on a role: the free judge rates the brief once and the member's request goes at that level. */
    @Test public void aRolesAutoDepthIsJudgedFromItsBrief() throws Exception {
        AppStore store = ((GyeotApp) RuntimeEnvironment.getApplication()).store();
        BuddyEarTests.connectGpt(store);
        String id = PopupMenuTests.room("팀 깊이");
        ScopedModels room = new ScopedModels(store, id); room.chooseEngine(WorkBook.CHATGPT);
        TeamSeats seats = new TeamSeats(store);
        ScopedModels mine = ScopedModels.team(store, "worker", WorkBook.CHATGPT, "gpt-6.1-sol", true); seats.own("worker", true); mine.autoEffort(true);
        List<String> rated = new CopyOnWriteArrayList<>();
        EffortJudges.fake = input -> { rated.add(input); return "{\"easy\":0,\"normal\":0,\"hard\":1,\"very_hard\":0}"; };
        List<String> sent = fakeGpt(Map.of("Brief: 동시성", "Status: done\nResult: 락 순서를 바꿨어요\nEvidence: Pool.java:88\nOpen: none"));
        JSONArray[] seen = {null};
        try (TeamTools team = new TeamTools(store, id, new TeamModels(store), TeamCrew.TEAM, seats.plan(room), "2026-12-06", new GenerationPool.Control(), a -> seen[0] = a, null)) {
            team.run(TeamCrew.TOOL, new JSONObject().put("action", "spawn").put("role", "worker").put("tag", "pool").put("brief", "동시성 버그: 풀의 교착을 풀어 줘"));
            team.run(TeamCrew.TOOL, new JSONObject().put("action", "wait"));
            assertEquals("judged once", 1, rated.size());
            assertTrue("from the brief " + rated, rated.get(0).contains("동시성 버그"));
            Reasoning.Profile p = new TeamRoster(store).profile(WorkBook.CHATGPT, "gpt-6.1-sol");
            String level = dev.jun.gyeot.core.EffortJudge.decide(new double[]{0, 0, 1, 0}, p.efforts, p.defaultEffort);
            assertFalse("the model has levels " + p.efforts, level.isEmpty());
            assertTrue("sent at the judged level " + level + " · " + sent.get(0), sent.get(0).contains("\"effort\":\"" + level + "\""));
            JSONObject member = seen[0].getJSONObject(0);
            assertEquals(level, member.optString("effort")); assertTrue(member.optBoolean("autoEffort"));
        }
    }
}
