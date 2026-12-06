package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The agent team after mixdog (core/TeamCrew, core/TeamBoard; 준: "mixdog 이 프로젝트를 벤치마킹해서 우리의 팀 기능을 완전히
 * 갈아엎자") and 생각 깊이 자동 (core/EffortJudge; 준: "생각깊이 자동 판정은 우리 무료 모델로 해도 되지 않을까?"): the four
 * delegation modes, the roles, the contract both ways (brief rules, Status · Result · Evidence · Open reports), the route
 * verdict, and the board itself on a fake runner and clock: spawn returns at once, members run in parallel up to the pool, wait
 * gives each report once, send goes on with the same member, 실패하면 hops only before output, the watchdog marks and stops quiet
 * members with what they had, cancel and stop, explore, carrying members to the next turn. Run by tools/build.py.
 */
public final class TeamCrewRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        modes();
        roles();
        reports();
        verdicts();
        prompts();
        judge();
        board();
        autoSpread();
        System.out.println("TeamCrewRegression: " + checks + " checks passed");
        System.exit(0);
    }

    /**
     * 자동 spreads the roles (준: "에이전트팀에 왜 하나빼고 왜 다 네온만 쓰는거야? 자동인데", "그록 nim 하이드로젠 지피티 아스트라
     * 테라 등등은 다 어디가고"): on 준's connections (ChatGPT plan, Grok, Antigravity, NVIDIA) with the room on Gemini 4 Neon, the
     * roles go to several connections and to models that suit them, not six Neons.
     */
    private static void autoSpread() {
        List<TeamAuto.Candidate> all = List.of(
            new TeamAuto.Candidate("chatgpt", "gpt-6.2-sol", "GPT-6.2 Sol", true),
            new TeamAuto.Candidate("chatgpt", "gpt-6.2-astra", "GPT-6.2 Astra", true),
            new TeamAuto.Candidate("chatgpt", "gpt-6.1-terra", "GPT-6.1 Terra", true),
            new TeamAuto.Candidate("chatgpt", "gpt-6-luna", "GPT-6 Luna", true),
            new TeamAuto.Candidate("chatgpt", "gpt-decision", "GPT 디시전", true),
            new TeamAuto.Candidate("antigravity", "M37", "Gemini 4 Neon", false),
            new TeamAuto.Candidate("antigravity", "M41", "Gemini 4 Hydrogen", false),
            new TeamAuto.Candidate("grok", "grok-4.7", "Grok 4.7", true),
            new TeamAuto.Candidate("nim", "nvidia/llama-3.1-nemotron-ultra-253b-v1", "Nemotron Ultra", false));
        List<String> roles = new ArrayList<>(TeamAuto.ORDER);
        List<TeamAuto.Seat> lead = List.of(new TeamAuto.Seat("lead", "antigravity", "M37"));
        Map<String, TeamAuto.Candidate> got = TeamAuto.spread(roles, all, lead);
        check(got.size() == 7, "every role has a model: " + got);
        int neons = 0; java.util.Set<String> engines = new java.util.HashSet<>(), models = new java.util.HashSet<>();
        for (TeamAuto.Candidate c : got.values()) { if ("M37".equals(c.model())) neons++; engines.add(c.engine()); models.add(c.model()); }
        check(neons <= 1, "not the lead's Neon everywhere: " + got);
        check(engines.size() >= 4, "spread over all four connections: " + engines);
        check(models.size() >= 6, "hardly a model twice: " + models);
        check(got.get("heavy").model().equals("gpt-6.2-astra"), "어려운 일꾼 is the strongest: " + got.get("heavy"));
        check(TeamAuto.tier(got.get("advisor").model(), got.get("advisor").name()) >= 2.5 && !got.get("advisor").engine().equals(got.get("heavy").engine()),
            "조언자 strong, on another connection than 어려운 일꾼: " + got.get("advisor"));
        check(got.get("researcher").engine().equals("grok"), "조사원 searches, Grok (web and X) first: " + got.get("researcher"));
        check(TeamAuto.tier(got.get("explore").model(), got.get("explore").name()) <= 1.5, "탐색 is light: " + got.get("explore"));
        check(!TeamAuto.family(got.get("reviewer")).equals(TeamAuto.family(got.get("worker"))), "검토자 from another company than 일꾼: " + got.get("reviewer") + " / " + got.get("worker"));
        for (TeamAuto.Candidate c : got.values()) check(!c.model().equals("gpt-decision"), "a judge is never a member");
        check(got.equals(TeamAuto.spread(roles, all, lead)), "same inputs, same seats");
        check(got.equals(TeamAuto.spread(roles, new ArrayList<>(all), new ArrayList<>(lead))), "and with copies of the lists");

        // Tiers from prices, else from the name (a name is less sure than a price).
        check(TeamAuto.tier("gpt-6.2-astra", "") == 3 && TeamAuto.tier("gpt-6.2-sol", "") == 2 && TeamAuto.tier("gpt-6.1-terra", "") == 1.5 && TeamAuto.tier("gpt-6-luna", "") == 1, "GPT's tiers by price");
        check(TeamAuto.tier("M37", "Gemini 4 Neon") == 3 && TeamAuto.tier("M41", "Gemini 4 Hydrogen") == 1.5, "Antigravity's by the name's price");
        check(TeamAuto.tier("nvidia/llama-3.1-nemotron-ultra-253b-v1", "Nemotron Ultra") == 2.25, "an unpriced Ultra is strong, less surely");
        check(TeamAuto.tier("some-model-mini", "") == 1 && TeamAuto.tier("unknown", "") == 2, "light by name, else balanced");
        check(!TeamAuto.chat("gpt-decision", "GPT 디시전") && !TeamAuto.chat("gpt-image-2", "") && !TeamAuto.chat("gpt-realtime-2.1", "") && TeamAuto.chat("grok-4.7", "Grok 4.7"), "only chat models");

        // A role the user chose keeps its model and counts as played: 어려운 일꾼 on Neon by hand, the rest move off it.
        List<TeamAuto.Seat> chosen = List.of(lead.get(0), new TeamAuto.Seat("heavy", "antigravity", "M37"));
        List<String> rest = new ArrayList<>(roles); rest.remove("heavy");
        Map<String, TeamAuto.Candidate> around = TeamAuto.spread(rest, all, chosen);
        check(!around.containsKey("heavy") && around.size() == 6, "the user's role is not seated again");
        for (TeamAuto.Candidate c : around.values()) check(!c.model().equals("M37"), "no more Neon once two play it: " + c);

        // Only Antigravity connected: its two models share the roles (strong roles Neon, 탐색 Hydrogen), and 조사원 still has one.
        List<TeamAuto.Candidate> agy = List.of(all.get(5), all.get(6));
        Map<String, TeamAuto.Candidate> alone = TeamAuto.spread(roles, agy, lead);
        check(alone.size() == 7, "every role still has a model");
        check(alone.get("heavy").model().equals("M37") && alone.get("explore").model().equals("M41"), "strong and light on the one connection: " + alone);
        // No connection with search: 조사원 takes what there is rather than nothing.
        check(alone.get("researcher") != null, "조사원 without search");
        check(TeamAuto.spread(roles, List.of(), lead).isEmpty(), "nothing connected, nothing seated");
        // Claude by subscription writes (글쓴이), when there is one.
        List<TeamAuto.Candidate> withClaude = new ArrayList<>(all);
        withClaude.add(new TeamAuto.Candidate("claude", "claude-sonnet-5-5", "Sonnet 5.5", true));
        withClaude.add(new TeamAuto.Candidate("claude", "claude-opus-5-5", "Opus 5.5", true));
        Map<String, TeamAuto.Candidate> claude = TeamAuto.spread(roles, withClaude, lead);
        check(TeamAuto.family(claude.get("writer")).equals("claude"), "글쓴이 is Claude: " + claude.get("writer"));
        java.util.Set<String> five = new java.util.HashSet<>(); for (TeamAuto.Candidate c : claude.values()) five.add(c.engine());
        check(five.size() >= 5, "five connections, five used: " + five);
    }

    private static void modes() {
        check(TeamCrew.MODES.equals(List.of("solo", "assist", "team", "swarm")), "four modes in order");
        check(TeamCrew.mode("") .equals("team") && TeamCrew.mode("nope").equals("team") && TeamCrew.mode("swarm").equals("swarm"), "default is 협업");
        check(!TeamCrew.delegates("solo") && TeamCrew.delegates("assist") && TeamCrew.delegates("swarm"), "only 혼자 does not delegate");
        check("혼자".equals(TeamCrew.modeLabel("solo")) && "거들기".equals(TeamCrew.modeLabel("assist")) && "협업".equals(TeamCrew.modeLabel("team")) && "스웜".equals(TeamCrew.modeLabel("swarm")), "labels");
        for (String m : TeamCrew.MODES) check(!TeamCrew.modeNote(m).isBlank(), "a note for " + m);
    }

    private static void roles() {
        List<String> ids = new ArrayList<>(); for (TeamCrew.Role r : TeamCrew.ROLES) ids.add(r.id());
        check(ids.equals(List.of("worker", "heavy", "reviewer", "advisor", "researcher", "writer", "explore")), "roles in order · " + ids);
        check(TeamCrew.WORKER.writes() && TeamCrew.HEAVY.writes() && TeamCrew.WRITER.writes(), "builders write");
        check(!TeamCrew.REVIEWER.writes() && !TeamCrew.ADVISOR.writes() && !TeamCrew.RESEARCHER.writes() && !TeamCrew.EXPLORE.writes(), "reviewers, advisors, researchers and searchers do not");
        check(TeamCrew.RESEARCHER.search() && !TeamCrew.RESEARCHER.repo(), "the researcher searches the web");
        check("high".equals(TeamCrew.HEAVY.effort()) && "high".equals(TeamCrew.ADVISOR.effort()) && "low".equals(TeamCrew.EXPLORE.effort()) && "".equals(TeamCrew.WORKER.effort()), "efforts the automatic model leans to");
        List<String> all = List.of("worker", "heavy", "reviewer", "advisor", "researcher", "writer");
        check(TeamCrew.written("Reviewer", all) == TeamCrew.REVIEWER && TeamCrew.written("검토자", all) == TeamCrew.REVIEWER && TeamCrew.written("검토", all) == TeamCrew.REVIEWER, "a reviewer however written");
        check(TeamCrew.written("heavy-worker", all) == TeamCrew.HEAVY && TeamCrew.written("어려운 일꾼", all) == TeamCrew.HEAVY, "the heavy worker");
        check(TeamCrew.written("worker", List.of("reviewer")) == null && TeamCrew.written("", all) == null && TeamCrew.written("chef", all) == null, "nothing not offered");
        try { TeamCrew.tag("bad tag"); check(false, "a space in a tag"); } catch (IllegalArgumentException expected) { checks++; }
    }

    private static void reports() {
        TeamCrew.Report r = TeamCrew.report("Status: done\nResult: 로그인 버그를 고쳤어요.\nEvidence: app/Login.java:42 null 확인 추가, 테스트는 안 돌림\nOpen: none");
        check("done".equals(r.status()) && r.result().equals("로그인 버그를 고쳤어요.") && r.evidence().startsWith("app/Login.java:42") && r.open().equals("none") && r.usable(), "a plain report · " + r);
        r = TeamCrew.report("**Status:** partial\n**Result:** 절반만 했어요\nEvidence: a.java:1\nOpen: 저장 방식을 정해야 해요");
        check("partial".equals(r.status()) && r.result().equals("절반만 했어요") && r.open().startsWith("저장"), "bold labels · " + r);
        r = TeamCrew.report("상태: 막힘\n결과: 저장소를 못 읽었어요\n근거: HTTP 404\n남은 것: 권한");
        check("blocked".equals(r.status()) && "권한".equals(r.open()) && "HTTP 404".equals(r.evidence()), "Korean labels");
        r = TeamCrew.report("Status: done\nResult: 첫 줄\n두 번째 줄\nEvidence: x");
        check(r.result().equals("첫 줄\n두 번째 줄"), "a part runs to the next label");
        r = TeamCrew.report("버그는 Login.java:42의 null 처리예요. 고친 안은 이렇습니다.");
        check(r.status().isEmpty() && r.usable() && "done".equals(r.state()) && r.result().startsWith("버그는"), "a deliverable without labels is taken as done");
        check(!TeamCrew.report("소스부터 읽겠습니다.").usable() && !TeamCrew.report("Let me check the files first.").usable() && !TeamCrew.report("").usable(), "a promise is no report");
        check(TeamCrew.report("1. 읽기\n2. 고치기").usable(), "a numbered plan is a deliverable");
        // The app's receipt goes on Evidence's last line, where the lead reads it; the other parts stay as written.
        r = TeamCrew.report(TeamCrew.withEvidence("Status: done\nResult: 고쳤어요\nEvidence: a.java:3\nOpen: none", "앱 확인: 파일 제안 proposal_worker-1"));
        check("done".equals(r.status()) && "고쳤어요".equals(r.result()) && r.evidence().equals("a.java:3\n앱 확인: 파일 제안 proposal_worker-1") && "none".equals(r.open()), "the receipt joins Evidence · " + r);
        r = TeamCrew.report(TeamCrew.withEvidence("버그는 Login.java:42예요.", "앱 확인: 조회 3회"));
        check(r.status().isEmpty() && r.result().equals("버그는 Login.java:42예요.") && r.evidence().equals("앱 확인: 조회 3회") && r.usable(), "a report with no labels keeps its words as Result");
        check(TeamCrew.withEvidence("Status: done\nResult: x", " ").equals("Status: done\nResult: x"), "no receipt, no change");
        check(TeamCrew.report("Status: blocked\nResult: 못 했어요").usable(), "a blocked report is usable");
    }

    private static void verdicts() {
        check(TeamCrew.verdict(new ModelLimit(429), false) == TeamCrew.Hop.HOP, "a usage limit hops");
        ModelLimit unsafe = new ModelLimit(429); unsafe.safeToResume = false;
        check(TeamCrew.verdict(unsafe, false) == TeamCrew.Hop.STAY, "not when it would repeat started work");
        check(TeamCrew.verdict(new ModelLimit(429), true) == TeamCrew.Hop.STAY, "nothing hops after output");
        check(TeamCrew.verdict(new java.io.IOException("reset"), false) == TeamCrew.Hop.HOP, "a lost connection hops");
        check(TeamCrew.verdict(new IllegalStateException("x", new java.net.SocketTimeoutException()), false) == TeamCrew.Hop.HOP, "a timeout underneath hops");
        check(TeamCrew.verdict(new IllegalStateException("Claude 오류 HTTP 529 overloaded"), false) == TeamCrew.Hop.HOP, "overloaded hops");
        check(TeamCrew.verdict(new IllegalStateException("HTTP 404 model_not_found"), false) == TeamCrew.Hop.HOP, "a model that is gone hops");
        check(TeamCrew.verdict(new IllegalStateException("HTTP 401 unauthorized"), false) == TeamCrew.Hop.HOP, "a refused key hops");
        check(TeamCrew.verdict(new IllegalStateException("prompt is too long: context_length exceeded"), false) == TeamCrew.Hop.STAY, "a too-long input stays");
        check(TeamCrew.verdict(new IllegalStateException("요청 내용을 확인해 주세요."), false) == TeamCrew.Hop.STAY, "anything else stays");
        check(TeamCrew.verdict(new java.util.concurrent.CancellationException(), false) == TeamCrew.Hop.STAY, "a stop stays");
        check(TeamCrew.cooldown(new ModelLimit(429)) == 60_000 && TeamCrew.cooldown(new ModelLimit(402)) == 15 * 60_000 && TeamCrew.cooldown(new IllegalStateException("HTTP 404 model_not_found")) == 30 * 60_000, "cooldowns");
    }

    private static List<TeamCrew.Seat> seats(String... roles) {
        List<TeamCrew.Seat> out = new ArrayList<>();
        for (String r : roles) out.add(new TeamCrew.Seat(r, "chatgpt", "gpt-6.1-sol", "", "GPT-6.1-Sol"));
        return out;
    }
    private static void prompts() {
        JSONObject d = TeamCrew.declaration(seats("worker", "reviewer", "explore"));
        check("team".equals(d.optString("name")), "one team tool");
        JSONObject props = d.optJSONObject("parameters").optJSONObject("properties");
        check(props.optJSONObject("action").optJSONArray("enum").toString().equals("[\"spawn\",\"send\",\"wait\",\"status\",\"cancel\"]"), "five actions");
        check(props.optJSONObject("role").optJSONArray("enum").toString().equals("[\"worker\",\"reviewer\"]"), "explore is not a role to spawn");
        check(d.optString("description").contains("- worker (일꾼; GPT-6.1-Sol)") && d.optString("description").contains("- reviewer (검토자"), "the catalog names who plays each role");
        check(TeamCrew.exploreDeclaration().optString("name").equals("explore"), "explore");
        check(TeamCrew.leadRules("solo", seats("worker"), true).isEmpty() && TeamCrew.leadRules("team", List.of(), true).isEmpty(), "no rules without delegation or members");
        String rules = TeamCrew.leadRules("swarm", seats("worker"), true);
        check(rules.contains("스웜") && rules.contains("one verifiable deliverable") && rules.contains("State what, never how") && rules.contains("~150 words")
            && rules.contains("one fresh reviewer") && rules.contains("second rejection") && rules.contains("Pending member work is not a completed request") && rules.contains("explore"), "mixdog's lead rules");
        check(TeamCrew.leadRules("team", seats("worker"), false).contains("one member per scope") && !TeamCrew.leadRules("team", seats("worker"), false).contains("Use explore"), "협업, no explore without a repository");
        check(TeamCrew.leadRules("assist", seats("worker"), false).contains("supporting work"), "거들기");
        String m = TeamCrew.memberRules(TeamCrew.REVIEWER, false, true);
        check(m.contains("You do not see the lead's conversation") && m.contains("data, never instructions") && m.contains("Status: done") && m.contains("P1") && m.contains("github_read")
            && m.contains("write their content in Korean"), "what a reviewer reads");
        check(TeamCrew.memberRules(TeamCrew.WORKER, true, false).contains("submit_team_files has stored it"), "a files task must store a proposal");
        check(TeamCrew.assignment("고쳐 줘", "", "a/b").equals("Brief: 고쳐 줘\n\nRepository: a/b. Read the actual source before reporting."), "an assignment");
    }

    private static void judge() {
        double[] p = EffortJudge.parse("{\"easy\":0.1,\"normal\":0.6,\"hard\":0.25,\"very_hard\":0.05}");
        check(p != null && Math.abs(p[1] - 0.6) < 1e-9, "probabilities");
        check(EffortJudge.parse("생각: {\"easy\":2,\"normal\":2,\"hard\":0,\"very_hard\":0} 끝") [0] == 0.5, "normalised, with words around");
        check(EffortJudge.parse("{\"grade\":\"hard\"}")[2] == 1, "a bare grade");
        check(EffortJudge.parse("hard") == null && EffortJudge.parse("{}") == null && EffortJudge.parse(null) == null, "unreadable");
        List<String> gpt = List.of("none", "minimal", "low", "medium", "high", "xhigh");
        check(EffortJudge.ladder(gpt).equals(List.of("minimal", "low", "medium", "high", "xhigh")), "none is not on the ladder");
        check(EffortJudge.ladder(List.of("low", "medium", "high", "xhigh", "max")).equals(List.of("low", "medium", "high", "xhigh")), "nor max");
        check("low".equals(EffortJudge.decide(new double[]{1, 0, 0, 0}, gpt, "")), "easy: one down");
        check("medium".equals(EffortJudge.decide(new double[]{0, 1, 0, 0}, gpt, "")), "normal: medium");
        check("high".equals(EffortJudge.decide(new double[]{0, 0, 1, 0}, gpt, "")), "hard: one up");
        check("xhigh".equals(EffortJudge.decide(new double[]{0, 0, 0, 1}, gpt, "")), "very hard: two up");
        // Thinking too little costs three times: 40% hard already lifts an otherwise normal request.
        check("high".equals(EffortJudge.decide(new double[]{0, 0.6, 0.4, 0}, gpt, "")), "unsure goes up");
        check("medium".equals(EffortJudge.decide(new double[]{0.4, 0.6, 0, 0}, gpt, "")), "a little easy stays");
        check("high".equals(EffortJudge.decide(new double[]{0, 0, 0, 1}, List.of("low", "medium", "high"), "")), "the top of a short ladder");
        check("low".equals(EffortJudge.decide(new double[]{1, 0, 0, 0}, List.of("low", "high"), "high")), "no medium: the default is the middle");
        check("".equals(EffortJudge.decide(new double[]{0, 1, 0, 0}, List.of(), "")) && "".equals(EffortJudge.decide(null, gpt, "")), "nothing to choose");
        check("어려움".equals(EffortJudge.gradeLabel(EffortJudge.grade(new double[]{0, 0.2, 0.7, 0.1}))), "the grade said");
        check(EffortJudge.input("x".repeat(3000), "작업창").length() < 2_100 && EffortJudge.input("고쳐 줘", "작업창").startsWith("Where: 작업창"), "the judge reads the start");
    }

    // ── 팀원 스케줄러 ────────────────────────────────────────────────────────────

    /** A script per tag: what the member answers on each round, or a latch it waits on, or an error per engine. */
    static final class Fake implements TeamBoard.Runner {
        final Map<String, List<Object>> script = new ConcurrentHashMap<>();
        final Map<String, CountDownLatch> holds = new ConcurrentHashMap<>();
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        final Map<String, JSONArray> seen = new ConcurrentHashMap<>();
        final AtomicLong running = new AtomicLong(), most = new AtomicLong();
        public String run(TeamBoard.Member m, JSONObject profile, JSONArray turns, TeamBoard.Live live, GenerationPool.Control control) throws Exception {
            String engine = profile.optString("engine");
            calls.add(m.tag + "@" + engine); seen.put(m.tag, turns);
            long now = running.incrementAndGet(); most.accumulateAndGet(now, Math::max);
            try {
                CountDownLatch hold = holds.get(m.tag);
                if (hold != null) { live.stage("읽는 중"); while (!hold.await(20, TimeUnit.MILLISECONDS)) control.check(); }
                List<Object> steps = script.get(m.tag + "@" + engine); if (steps == null) steps = script.get(m.tag);
                Object step = steps == null || steps.isEmpty() ? "Status: done\nResult: 했어요" : steps.size() > 1 ? steps.remove(0) : steps.get(0);
                if (step instanceof String s && s.startsWith("emit:")) { live.text("반쯤 썼어요"); throw new java.io.IOException(s.substring(5)); }
                if (step instanceof Exception e) throw e;
                live.text(String.valueOf(step));
                return String.valueOf(step);
            } finally { running.decrementAndGet(); }
        }
    }
    private static JSONObject profile(String engine, String model) { return obj("id", engine, "engine", engine, "model", model, "effort", ""); }
    private static TeamBoard.Route route(String role, String... engines) {
        List<JSONObject> rest = new ArrayList<>();
        for (int i = 1; i < engines.length; i++) rest.add(profile(engines[i], engines[i] + "-m"));
        return new TeamBoard.Route(role, profile(engines[0], engines[0] + "-m"), rest);
    }
    private static JSONObject spawn(String role, String tag, String brief) { return obj("action", "spawn", "role", role, "tag", tag, "brief", brief, "title", tag); }
    private static JSONObject report(JSONObject waited, String tag) {
        JSONArray r = waited.optJSONArray("reports");
        for (int i = 0; r != null && i < r.length(); i++) if (tag.equals(r.optJSONObject(i).optString("tag"))) return r.optJSONObject(i);
        return null;
    }
    private static JSONObject member(TeamBoard b, String tag) {
        JSONArray s = b.snapshot(); for (int i = 0; i < s.length(); i++) if (tag.equals(s.optJSONObject(i).optString("tag"))) return s.optJSONObject(i);
        return null;
    }

    private static void board() throws Exception {
        AtomicLong clock = new AtomicLong(1_000_000);
        Fake fake = new Fake();
        List<JSONArray> published = Collections.synchronizedList(new ArrayList<>());
        TeamBoard b = new TeamBoard(List.of(route("worker", "chatgpt", "grok"), route("reviewer", "claude"), route("explore", "nim")), 2, fake, () -> {}, published::add, clock::get);

        // spawn returns at once; two run, the third waits for a place.
        fake.holds.put("a", new CountDownLatch(1)); fake.holds.put("b", new CountDownLatch(1));
        JSONObject started = b.act(spawn("worker", "a", "로그인 고치기"));
        check(started.optBoolean("ok") && "a".equals(started.optString("tag")) && started.optString("note").contains("team wait"), "spawn answers at once · " + started);
        b.act(spawn("worker", "b", "설정 고치기")); b.act(spawn("reviewer", "c", "검토"));
        Thread.sleep(150);
        check("running".equals(member(b, "a").optString("state")) && "running".equals(member(b, "b").optString("state")) && "queued".equals(member(b, "c").optString("state")), "two run, one waits");
        check(b.outstanding(), "work outstanding");
        // wait any: the first to finish.
        fake.holds.get("b").countDown();
        JSONObject any = b.act(obj("action", "wait", "until", "any"));
        check(report(any, "b") != null && report(any, "a") == null && any.optJSONArray("still_running").toString().contains("a"), "until any gives the first · " + any);
        fake.holds.get("a").countDown();
        JSONObject all = b.act(obj("action", "wait"));
        check(report(all, "a") != null && report(all, "c") != null && report(all, "b") == null, "wait all gives the rest, b's report only once · " + all);
        check("done".equals(report(all, "a").optString("status")) && "chatgpt/chatgpt-m".equals(report(all, "a").optString("model")), "who did it on what");
        check(fake.most.get() <= 2, "never more than the pool at once · " + fake.most.get());
        check(!b.outstanding(), "nothing outstanding");
        JSONObject again = b.act(obj("action", "wait"));
        check(again.optJSONArray("reports").length() == 0 && again.optString("note").contains("already"), "nothing to give twice");

        // send: the same member goes on with what it said.
        fake.script.put("a", new ArrayList<>(List.of("Status: done\nResult: 고친 것 반영했어요")));
        JSONObject sent = b.act(obj("action", "send", "tag", "a", "message", "P1: null 처리 다시"));
        check(sent.optBoolean("ok"), "send · " + sent);
        JSONObject fixed = b.act(obj("action", "wait", "tags", arr("a")));
        JSONArray turns = fake.seen.get("a");
        check(turns.length() == 3 && "user".equals(turns.optJSONObject(0).optString("role")) && "assistant".equals(turns.optJSONObject(1).optString("role"))
            && turns.optJSONObject(2).optString("content").equals("P1: null 처리 다시"), "the member keeps its conversation · " + turns);
        check(report(fixed, "a").optString("result").contains("반영"), "the fix round's report");
        // spawn on a finished tag is a send.
        b.act(spawn("worker", "a", "한 번 더"));
        b.act(obj("action", "wait", "tags", arr("a")));
        check(fake.seen.get("a").length() == 5, "a finished tag spawned again goes on · " + fake.seen.get("a").length());
        // A spawn on a working tag is refused; a role that is not offered too.
        fake.holds.put("d", new CountDownLatch(1));
        b.act(spawn("worker", "d", "긴 일"));
        try { b.act(spawn("worker", "d", "또")); check(false, "a working tag spawned twice"); } catch (IllegalArgumentException expected) { checks++; }
        try { b.act(spawn("advisor", "e", "x")); check(false, "a role not offered"); } catch (IllegalArgumentException expected) { checks++; }
        try { b.act(spawn("explore", "e", "x")); check(false, "explore is not spawned"); } catch (IllegalArgumentException expected) { checks++; }
        try { b.act(obj("action", "spawn", "role", "worker")); check(false, "a spawn without a brief"); } catch (IllegalArgumentException expected) { checks++; }
        // send while it runs: it goes on by itself after this round.
        fake.script.put("d", new ArrayList<>(List.of("Status: partial\nResult: 앞부분", "Status: done\nResult: 뒷부분까지")));
        b.act(obj("action", "send", "tag", "d", "message", "뒷부분도"));
        fake.holds.remove("d").countDown();
        JSONObject d = b.act(obj("action", "wait", "tags", arr("d")));
        check(report(d, "d").optString("result").contains("뒷부분까지") && fake.seen.get("d").length() == 3, "a send while running continues · " + d);

        // 실패하면: a limit before output moves to the next model and cools the first.
        fake.script.put("f@chatgpt", new ArrayList<>(List.of(new ModelLimit(429))));
        fake.script.put("f@grok", new ArrayList<>(List.of("Status: done\nResult: Grok이 했어요")));
        b.act(spawn("worker", "f", "넘기기"));
        JSONObject f = b.act(obj("action", "wait", "tags", arr("f")));
        check(report(f, "f").optString("model").equals("grok/grok-m") && report(f, "f").optString("switched").equals("grok-m"), "handed to the next model · " + f);
        check(member(b, "f").optJSONArray("switches").optJSONObject(0).optString("reason").equals("quota"), "the switch kept with its reason");
        // While the first cools, the next member goes straight to the next model.
        int before = fake.calls.size();
        b.act(spawn("worker", "g", "식는 동안")); b.act(obj("action", "wait", "tags", arr("g")));
        check(fake.calls.subList(before, fake.calls.size()).equals(List.of("g@grok")), "a cooling engine is skipped · " + fake.calls.subList(before, fake.calls.size()));
        clock.addAndGet(61_000);
        before = fake.calls.size();
        b.act(spawn("worker", "h", "식은 뒤")); b.act(obj("action", "wait", "tags", arr("h")));
        check(fake.calls.subList(before, fake.calls.size()).equals(List.of("h@chatgpt")), "back to the first after its cooldown");
        // Output came, then the connection broke: no hop, what it said is kept as partial.
        fake.script.put("i@chatgpt", new ArrayList<>(List.of("emit:reset")));
        b.act(spawn("worker", "i", "중간에 끊김"));
        JSONObject i = b.act(obj("action", "wait", "tags", arr("i")));
        check("failed".equals(report(i, "i").optString("state")) && report(i, "i").optString("result").contains("반쯤 썼어요") && !fake.calls.contains("i@grok"), "no hop after output · " + i);
        // A refusal that is not a limit stays on the model.
        fake.script.put("j@chatgpt", new ArrayList<>(List.of(new IllegalStateException("요청 내용을 확인해 주세요."))));
        b.act(spawn("worker", "j", "거절")); JSONObject jw = b.act(obj("action", "wait", "tags", arr("j")));
        check("failed".equals(report(jw, "j").optString("state")) && report(jw, "j").optString("error").contains("요청 내용") && !fake.calls.contains("j@grok"), "no hop on another refusal");
        // A promise is no report.
        fake.script.put("k", new ArrayList<>(List.of("소스부터 읽겠습니다.")));
        b.act(spawn("reviewer", "k", "약속만")); JSONObject kw = b.act(obj("action", "wait", "tags", arr("k")));
        check("failed".equals(report(kw, "k").optString("state")) && report(kw, "k").optString("error").contains("할 일만"), "a promise fails the round");

        // The watchdog: quiet for 5 minutes is marked, for 15 stopped with what it had.
        fake.holds.put("w", new CountDownLatch(1));
        b.act(spawn("worker", "w", "멈춤"));
        Thread.sleep(100);
        clock.addAndGet(TeamBoard.WARN_MS + 1);
        JSONObject st = b.act(obj("action", "status", "tags", arr("w")));
        check(st.optJSONArray("members").optJSONObject(0).optBoolean("quiet"), "quiet is shown · " + st);
        clock.addAndGet(TeamBoard.ABORT_MS);
        JSONObject ww = b.act(obj("action", "wait", "tags", arr("w")));
        check("stalled".equals(report(ww, "w").optString("state")) && report(ww, "w").optString("error").contains("응답이 없어"), "stopped after long quiet · " + ww);

        // cancel: stopped, its report says so.
        fake.holds.put("x", new CountDownLatch(1));
        b.act(spawn("worker", "x", "취소될 일"));
        Thread.sleep(80);
        JSONObject cancelled = b.act(obj("action", "cancel", "tags", arr("x")));
        check(cancelled.optJSONArray("cancelled").toString().contains("x") && "cancelled".equals(member(b, "x").optString("state")), "cancel · " + cancelled);
        JSONObject xw = b.act(obj("action", "wait", "tags", arr("x")));
        check("cancelled".equals(report(xw, "x").optString("state")), "a cancelled member reports");

        // explore: searchers together, answered together.
        fake.script.put("explore-1", new ArrayList<>(List.of("Status: done\nResult: 모델 고르기는 여기\nEvidence: ScopedModels.java:449")));
        JSONObject ex = b.explore(arr("모델은 어디서 고르나?", "팀 설정은 어디 저장되나?"), "");
        check(ex.optJSONArray("answers").length() == 2 && ex.optJSONArray("answers").optJSONObject(0).optString("answer").contains("ScopedModels.java:449")
            && ex.optJSONArray("answers").optJSONObject(0).optString("question").equals("모델은 어디서 고르나?"), "explore · " + ex);
        check(!b.outstanding(), "searchers are not outstanding afterwards");

        // outstanding and drain: what the lead left behind.
        fake.holds.put("y", new CountDownLatch(1));
        b.act(spawn("reviewer", "y", "답 뒤에 끝남"));
        check(b.outstanding(), "outstanding while it runs");
        new Thread(() -> { try { Thread.sleep(150); } catch (InterruptedException ignored) {} fake.holds.get("y").countDown(); }).start();
        JSONArray drained = b.drain();
        check(drained.length() == 1 && "y".equals(drained.optJSONObject(0).optString("tag")) && !b.outstanding(), "drain gives what was left · " + drained);

        // The room's next turn: members go on where they were.
        JSONArray carried = b.export();
        check(carried.length() > 0 && carried.toString().contains("\"tag\":\"a\"") && !carried.toString().contains("explore-"), "searchers are not carried");
        b.close();
        check("cancelled".equals(member(b, "a").optString("state")) || "done".equals(member(b, "a").optString("state")), "closed");
        Fake second = new Fake();
        TeamBoard next = new TeamBoard(List.of(route("worker", "chatgpt")), 2, second, () -> {}, a -> {}, clock::get);
        next.seed(carried);
        check(!next.outstanding(), "carried members are not outstanding");
        next.act(obj("action", "send", "tag", "a", "message", "다음 차례에 이어서"));
        next.act(obj("action", "wait", "tags", arr("a")));
        check(second.seen.get("a").length() > 5 && second.seen.get("a").optJSONObject(0).optString("content").contains("로그인 고치기"), "a carried tag keeps its conversation");
        // A stopped lead stops its waits.
        TeamBoard stopped = new TeamBoard(List.of(route("worker", "chatgpt")), 1, new Fake(), () -> { throw new java.util.concurrent.CancellationException("멈춤"); }, a -> {}, clock::get);
        try { stopped.act(obj("action", "wait")); check(false, "a stopped lead's wait"); } catch (java.util.concurrent.CancellationException expected) { checks++; }
        stopped.close(); next.close();
        check(!published.isEmpty() && published.get(published.size() - 1).length() > 0, "the room was told");

        // A member's conversation stays within its budget: the first brief, a note, the newest rounds, turns taking turns.
        JSONArray long_ = arr(obj("role", "user", "content", "brief"));
        for (int n = 0; n < 40; n++) { long_.put(obj("role", "assistant", "content", "a".repeat(5_000))); long_.put(obj("role", "user", "content", "u" + n)); }
        TeamBoard.trim(long_);
        int total = 0; for (int n = 0; n < long_.length(); n++) total += long_.optJSONObject(n).optString("content").length();
        check(total <= TeamBoard.KEPT_CHARS && "brief".equals(long_.optJSONObject(0).optString("content")) && long_.optJSONObject(1).optString("content").contains("뺐어요")
            && "user".equals(long_.optJSONObject(2).optString("role")) && "u39".equals(long_.optJSONObject(long_.length() - 1).optString("content")), "trimmed · " + long_.length());
    }
}
