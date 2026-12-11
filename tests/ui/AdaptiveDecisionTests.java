package dev.jun.gyeot;

import static dev.jun.gyeot.core.Jsons.*;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.SharedPreferences;

import dev.jun.gyeot.core.*;

import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class AdaptiveDecisionTests {
    private final Application app = RuntimeEnvironment.getApplication();
    private AppStore store;
    private SharedPreferences journal;
    private final List<String> calls = new ArrayList<>();
    private final List<String> refuse = new ArrayList<>();
    private final TransportBackup old = new TransportBackup();

    private static class TransportBackup {
        final java.util.function.Function<AppStore, String> key =
                VoiceControlService.openrouterDecisionKey;
        final java.util.function.BiFunction<String, JSONObject, OpenRouterModels.Read> poster =
                OpenRouterModels.poster;
    }

    static JSONObject model(String id, String version, double price) {
        return obj(
                "id",
                id,
                "canonical_slug",
                version,
                "context_length",
                131072,
                "endpoints",
                arr("/api/alpha/decisions"),
                "architecture",
                obj(
                        "input_modalities",
                        arr("text", "image"),
                        "output_modalities",
                        arr("decisions")),
                "pricing",
                obj("prompt", price, "completion", 0));
    }

    void listed(JSONObject... entries) {
        store.openrouterModels.kept =
                OpenRouterCatalog.synced(
                        store.openrouterModels.kept,
                        OpenRouterCatalog.page(
                                        obj("data", new org.json.JSONArray(Arrays.asList(entries))),
                                        "")
                                .models(),
                        System.currentTimeMillis());
        store.intelligence.discover();
    }

    @Before
    public void start() throws Exception {
        store = ((GyeotApp) app).store();
        for (Thread t : Thread.getAllStackTraces().keySet())
            if (t.getName().equals("media-index")) t.join(30000);
        journal = app.getSharedPreferences("decisionIntelligence1", 0);
        app.getSharedPreferences("secret", 0)
                .edit()
                .putString(SecretStore.OPENROUTER, "iv:sealed")
                .commit();
        store.settings
                .edit()
                .putBoolean("decisionAllowUntested", true)
                .putString(DecisionChoice.KEY, DecisionChoice.AUTO)
                .commit();
        VoiceControlService.openrouterDecisionKey = s -> "test-token";
        OpenRouterModels.poster =
                (key, request) -> {
                    String id = request.optString("model");
                    calls.add(id);
                    if (refuse.contains(id))
                        return new OpenRouterModels.Read(503, obj("error", "offline"));
                    var criteria =
                            request.optJSONObject("questions")
                                    .optJSONObject("next")
                                    .optJSONObject("criteria");
                    String choice =
                            criteria.has("scroll_down") ? "scroll_down" : criteria.keys().next();
                    return new OpenRouterModels.Read(
                            200,
                            obj(
                                    "model",
                                    id,
                                    "provider",
                                    "fixture",
                                    "answers",
                                    obj("next", obj("choice", choice, "confidence", 0.93)),
                                    "usage",
                                    obj("cost", 0)));
                };
    }

    @After
    public void reset() {
        VoiceControlService.openrouterDecisionKey = old.key;
        OpenRouterModels.poster = old.poster;
    }

    @Test
    public void automaticWorkAndTeamEffortUseTheFreeDecisionRoute() throws Exception {
        listed(model("fixture/free-effort:free", "v1", 0), model("fixture/paid-effort", "v1", .4));
        OpenRouterModels.poster = (key, request) -> {
            calls.add(request.optString("model"));
            return new OpenRouterModels.Read(200, obj("model", request.optString("model"), "provider", "fixture",
                "answers", obj("next", obj("choice", "hard", "confidence", .97)), "usage", obj("cost", 0)));
        };
        for (String where : List.of("작업창", "에이전트 팀")) {
            var rating = EffortJudges.rate(store, "서로 다른 두 작업의 결과를 검증해 줘.", where, UsageLedger.WORK);
            assertNotNull(rating);
            assertEquals("hard", dev.jun.gyeot.core.EffortJudge.grade(rating.p()));
            assertEquals("fixture/free-effort:free", rating.by());
        }
        assertEquals(List.of("fixture/free-effort:free", "fixture/free-effort:free"), calls);
        assertTrue(store.intelligence.recent().stream().anyMatch(t -> "reasoning_effort".equals(t.optString("taskType"))));
        Decisions.choose(store, DecisionChoice.OFF);
        assertNull(EffortJudges.rate(store, "명령", "작업창", UsageLedger.WORK));
        assertEquals(2, calls.size());
    }

    private JSONObject request() {
        return obj(
                "model",
                DecisionPhone.MODEL,
                "input",
                arr(obj("type", "text", "text", "private user text")),
                "questions",
                obj(
                        "next",
                        obj(
                                "type",
                                "choice",
                                "criteria",
                                obj("scroll_down", "scroll down", "planner", "ask planner"))));
    }

    @Test
    public void chromeNewsJobOpensTheNamedSiteThenUsesTheNewScreen() throws Exception {
        String goal = "크롬에서 AI 타임스 사이트 가서 최신 뉴스 페이지 틀어줘.";
        JSONObject start = VoiceWords.initialSiteAction(goal);
        assertEquals("com.android.chrome", start.getString("app"));
        assertEquals("https://www.aitimes.com", start.getString("url"));
        assertTrue(PhoneDecisionRisk.knownAddress(start.getString("url"), goal));
        String latestNews = "https://www.aitimes.com/news/articleList.html?view_type=sm";
        assertTrue(PhoneDecisionRisk.publicReadUrl(latestNews));
        assertTrue(PhoneDecisionRisk.knownAddress(latestNews, goal));
        assertTrue(PhoneDecisionRisk.publicReadUrl("https://www.aitimes.com/news/articleView.html?idxno=218211"));
        assertFalse(PhoneDecisionRisk.publicReadUrl(latestNews + "&action=delete"));
        assertFalse(PhoneDecisionRisk.knownAddress("https://other.example.org/", goal));
        assertNull(VoiceWords.initialSiteAction("크롬에서 모르는 사이트 가서 최신 뉴스 열어줘"));
        List<String> ran = new ArrayList<>();
        JSONObject home = obj("ok", true, "snapshot_id", "site-home", "app", "com.android.chrome",
                "elements", arr(obj("id", "e25", "text", "최신 뉴스", "clickable", true)));
        JSONObject latest = obj("ok", true, "snapshot_id", "latest", "app", "com.android.chrome", "text", "최신 뉴스 목록");
        int[] turn = {0};
        String answer = new PhoneAgent().run(goal, input -> {
            assertTrue(input.toString().contains(goal));
            return switch (turn[0]++) {
                case 0 -> PhonePlans.reply(obj("tool", "phone_action", "args", start).toString(), null);
                case 1 -> {
                    assertTrue(input.toString().contains("site-home"));
                    yield PhonePlans.reply(obj("tool", "phone_action", "args", obj("action", "tap",
                            "element", "e25", "snapshot_id", "site-home")).toString(), null);
                }
                default -> PhonePlans.reply(obj("tool", "finish", "args", obj(), "message", "최신 뉴스 목록을 열었어요.").toString(), null);
            };
        }, (name, args) -> {
            assertEquals("phone_action", name);
            ran.add(args.getString("action"));
            return obj("ok", true, "action_executed", true, "screen_after", ran.size() == 1 ? home : latest);
        }, () -> {});
        assertEquals(List.of("open_url", "tap"), ran);
        assertEquals("최신 뉴스 목록을 열었어요.", answer);
        PhonePlans.reply(obj("tool", "phone_action", "args", obj("action", "wait", "until_change", true)).toString(), null);
        assertThrows(IllegalStateException.class, () -> PhonePlans.reply(obj("tool", "phone_action", "args",
                obj("action", "open_url", "url", 7)).toString(), null));
    }

    @Test
    public void unsureDecisionHandsOffToGptWithoutAFalseTap() throws Exception {
        String goal = "크롬에서 AI 타임스 사이트 가서 최신 뉴스 페이지 틀어줘.";
        JSONObject screen = obj("ok", true, "snapshot_id", "s1", "app", "com.android.chrome",
                "elements", arr(obj("id", "e25", "flags", "click", "text", "알림")));
        var decision = new DecisionPhone.Model(request -> obj("answers", obj("next",
                obj("choice", "tap_e25", "confidence", 0.32))), goal, "", line -> {});
        List<String> rounds = new ArrayList<>();
        List<String> reports = new ArrayList<>();
        PhoneAgent.Model gpt = input -> {
            assertTrue(input.toString().contains(goal));
            if (rounds.isEmpty()) return PhonePlans.reply(obj("tool", "phone_action", "args",
                    VoiceWords.initialSiteAction(goal)).toString(), null);
            return PhonePlans.reply(obj("tool", "finish", "args", obj(), "message", "사이트에 들어왔어요.").toString(), null);
        };
        try (var both = new DecisionPhone.Takeover(decision, () -> gpt, reports::add)) {
            new PhoneAgent().run(goal, PhoneAgent.withOutcomes(both, both), (name, args) -> {
                if ("phone_screen".equals(name)) return screen;
                rounds.add(args.getString("action"));
                return obj("ok", true, "action_executed", true, "screen_after", screen);
            }, () -> {}, true);
            assertTrue(both.taken());
        }
        assertEquals(List.of("open_url"), rounds);
        assertTrue(reports.stream().anyMatch(line -> line.contains("32%")));
    }

    @Test
    public void galleryReadsFiveDistinctArticlesSkippingNoticeAndRejectsOtherActions() throws Exception {
        String root = "https://m.dcinside.com/board/thesingularity";
        String goal = "최신 뉴스 다섯 개만 내용 정리해줘.";
        assertTrue(AutomationGate.pureRead(goal));
        var elements = arr(obj("tag", "a", "article_entry", false, "ref", "notice", "href", root + "/999"));
        for (int i = 1; i <= 5; i++) elements.put(obj("tag", "a", "article_entry", true, "ref", "e" + i, "href", root + "/" + i));
        var list = obj("ok", true, "url", root + "?headid=10", "document", "list", "elements", elements);
        assertTrue(BrowserReadNavigation.safeHref(list.getString("url")));
        assertFalse(BrowserReadNavigation.safeHref(root + "?headid=submit"));
        var summary = new BrowserArticleSummary();
        var pages = new BrowserPagesRead();
        for (int i = 1; i <= 5; i++) {
            assertEquals("e" + i, summary.next(goal, 1, list).getString("ref"));
            var page = obj("ok", true, "document", "doc" + i, "url", root + "/" + i, "text", "사이트 메뉴", "article_text", "기사 본문 " + i);
            pages.read(page.getString("url"), "기사", page.getString("article_text"), i);
            var next = summary.next(goal, 1, page);
            if (i < 5) assertEquals("back", next.getString("action")); else assertNull(next);
        }
        var visual = new BrowserArticleSummary();
        assertEquals("e1", visual.next(goal, 1, list).getString("ref"));
        var imagePost = obj("ok", true, "document", "image-post", "url", root + "/1", "text", "상단 메뉴", "article_images", 13);
        assertEquals("look", visual.next(goal, 1, imagePost).getString("action"));
        assertNull(visual.next(goal, 1, imagePost));
        assertEquals(5, pages.size());
        assertNull(summary.next(goal, 1, list));
        assertNull(summary.next(goal + " 그리고 댓글 보내줘", 2, list));
    }

    @Test
    public void newsCardsSortByPublicationAndStayOnTheOwnersSite() {
        String base = "https://press.example.org", goal = "최근 기사 두 건 요약해줘";
        var list = obj("ok", true, "url", base + "/news", "document", "list", "elements", arr(
            obj("tag","a","ref","foreign","article_entry",true,"article_published",4,"href","https://sponsor.example.org/news"),
            obj("tag","a","ref","older","article_entry",true,"article_published",1,"href",base + "/story/1"),
            obj("tag","a","ref","newest","article_entry",true,"article_published",2,"href",base + "/story/2")));
        assertEquals("newest", new BrowserArticleSummary().next(goal, 1, list).optString("ref"));
    }

    @Test
    public void sendClaimRequiresTypingAndAnAcceptedSendInTheSameApp() {
        var receipt = new BuddyHands.SendReceipt();
        var type = obj("action", "set_text", "text", "테스트");
        var send = obj("action", "send");
        var chat = obj("app", "com.kakao.talk");
        var accepted = obj("ok", true, "action_executed", true);
        receipt.observe("답장해 줘", send, chat, accepted);
        assertFalse(receipt.sent());
        receipt.observe("답장해 줘", type, chat, accepted);
        receipt.observe("답장해 줘", send, chat, obj("ok", false));
        assertFalse(receipt.sent());
        receipt.observe("답장해 줘", send, obj("app", "another.app"), accepted);
        assertFalse(receipt.sent());
        receipt.observe("답장해 줘", type, chat, accepted);
        receipt.observe("답장해 줘", send, chat, accepted);
        assertTrue(receipt.sent());
    }

    @Test
    public void disconnectedReadCanResumeButUnknownWritesAndExplicitStopCannot() {
        var drop = new java.io.IOException("read interrupted by close() on another thread");
        assertTrue(AgyRunner.retryWorkStream(drop, 0, false, true));
        assertFalse(AgyRunner.retryWorkStream(drop, StreamDrop.RETRIES, false, true));
        assertFalse(AgyRunner.retryWorkStream(drop, 0, true, true));
        assertFalse(AgyRunner.retryWorkStream(new java.util.concurrent.CancellationException(), 0, false, true));
        assertTrue(AutomationGate.phoneMessageRequested("질문 확인하고 답변해 줘"));
        assertFalse(AutomationGate.phoneMessageRequested("답장 초안만 써 줘. 보내지 마"));
    }

    @Test
    public void browserDispatchesWithoutGeminiAndUsesExecutorReceipt() throws Exception {
        listed(model("test/browser", "test/browser-v1", 0));
        assertFalse(Decisions.geminiKey(store));
        store.settings.edit().putBoolean("browserDecisions", true).commit();
        assertTrue(store.browserDecisions());
        var response =
                BrowserAgent.browserDecision(
                        store, request(), new AtomicReference<>(), "browser-task");
        assertEquals(List.of("test/browser"), calls);
        assertEquals(
                "scroll",
                DecisionBrowser.pick(response, obj(), Map.of("scroll_down", "scroll down"))
                        .action()
                        .optString("action"));
        var id = response.getString("_decisionId");
        assertFalse(store.intelligence.recent().get(0).has("verified"));
        store.intelligence.recordOutcome(id, obj("ok", false, "action_executed", false));
        var trace = new DecisionIntelligence(store, app).recent().get(0);
        assertEquals("answered", trace.getString("response"));
        assertFalse(trace.getBoolean("verified"));
        assertEquals("failed", trace.getString("verificationResult"));
        assertFalse(trace.toString().contains("private user text"));
    }

    @Test
    public void firstSyncFiveCandidatesResumeAtTheirSavedCursor() throws Exception {
        JSONObject[] models = new JSONObject[5];
        for (int i = 0; i < 5; i++) models[i] = model("test/m" + i, "build-" + i, 0);
        listed(models);
        assertEquals(5, store.intelligence.pending());
        store.intelligence.evaluate();
        assertTrue(
                calls.containsAll(List.of("test/m0", "test/m1", "test/m2", "test/m3", "test/m4")));
        var saved = new DecisionEvaluationQueue(journal.getString("queue", "{}"));
        int cursor = saved.row("openrouter/test/m4").getInt("cursor");
        assertTrue(cursor > 0);
        var restarted = new DecisionIntelligence(store, app);
        restarted.discover();
        restarted.evaluate();
        var after = new DecisionEvaluationQueue(journal.getString("queue", "{}"));
        assertTrue(after.row("openrouter/test/m4").optInt("cursor") > cursor);
        models[4] = model("test/m4", "build-5", .01);
        listed(models);
        assertEquals(
                0,
                new DecisionEvaluationQueue(journal.getString("queue", "{}"))
                        .row("openrouter/test/m4")
                        .getInt("cursor"));
        assertTrue(
                store.intelligence.preview("browser_action").stream()
                        .noneMatch(r -> r.endpoint().id().equals("test/m4")));
    }

    @Test
    public void samePoolSwitchesModelsByTaskAndKeepsVoice() throws Exception {
        app.getSharedPreferences("secret", 0)
                .edit()
                .putString(SecretStore.LIQUID, "iv:sealed")
                .commit();
        listed(
                model("liquid/d1.3-ultra", "liquid/build-1", 0),
                model("test/speech", "speech-build", 0));
        var before = store.assistantRealtime();
        var labels = new DecisionEvaluationQueue(journal.getString("queue", "{}"));
        for (int i = 0; i < 8; i++)
            for (String type : List.of("voice_intent", "browser_action")) {
                labels.sample(
                        "openrouter/liquid/d1.3-ultra",
                        type,
                        type.equals("browser_action"),
                        .9,
                        100,
                        1000);
                labels.sample(
                        "openrouter/test/speech", type, type.equals("voice_intent"), .9, 100, 1000);
            }
        journal.edit().putString("queue", labels.snapshot()).commit();
        var router = new DecisionIntelligence(store, app);
        var task = DecisionTaskContext.from("browser_action", request(), 1, "");
        var pool = router.routes(task, DecisionChoice.AUTO);
        assertTrue(pool.stream().anyMatch(r -> r.endpoint().provider().equals("liquid")));
        assertEquals(
                2,
                pool.stream()
                        .filter(r -> r.model().canonicalId().equals("liquid/build-1"))
                        .count());
        for (String type : List.of("voice_intent", "browser_action"))
            router.client("auto", "gpt", type, UsageLedger.VOICE, DecisionStats.TALK, null, "v")
                    .decide(request());
        assertEquals(List.of("test/speech", "liquid/d1.3-ultra"), calls);
        assertEquals(before, store.assistantRealtime());
    }

    @Test
    public void failedRouteIsCooledAndPriceChangeClosesFreePath() throws Exception {
        listed(model("test/a", "a", 0), model("test/b", "b", 0), model("test/z:free", "z", 1));
        store.settings.edit().putBoolean(DecisionIntelligence.FREE, true).commit();
        refuse.add("test/a");
        var answer = BrowserAgent.browserDecision(store, request(), null, "recovery");
        assertEquals(List.of("test/a", "test/b"), calls);
        assertEquals("test/b", answer.getString("model"));
        calls.clear();
        BrowserAgent.browserDecision(store, request(), null, "next");
        assertEquals(List.of("test/b"), calls);
        listed(model("test/a", "a", 1), model("test/b", "b", 1), model("test/z:free", "z", 1));
        try {
            BrowserAgent.browserDecision(store, request(), null, "blocked");
            fail("no paid POST");
        } catch (DecisionPhone.Off expected) {
        }
        assertEquals(List.of("test/b"), calls);
    }

    @Test
    public void strictModeWithNoTaskEvidenceDoesNotDispatch() throws Exception {
        listed(model("test/a", "a", 0));
        store.openrouterModels.verifiedOnly(true);
        try {
            BrowserAgent.browserDecision(store, request(), null, "strict");
            fail("expected handoff");
        } catch (DecisionPhone.Off expected) {
        }
        assertTrue(calls.isEmpty());
    }

    @Test
    public void accountQuotaAndPaidBudgetsApplyToDispatchAndEvaluation() throws Exception {
        listed(model("test/free", "free-r1", 0));
        store.openrouter.info = OpenRouterKey.read(obj("usage", 0, "limit", 1, "is_free_tier", true,
                "free_model_daily_requests", obj("used", 0, "limit", 1, "remaining", 1)));
        BrowserAgent.browserDecision(store, request(), null, "first");
        try {
            BrowserAgent.browserDecision(store, request(), null, "last");
            fail("one free request");
        } catch (DecisionPhone.Off expected) {
        }
        assertEquals(1, calls.size());
        listed(model("test/paid", "paid-r1", .000001));
        store.settings
                .edit()
                .putBoolean(DecisionIntelligence.PAID, true)
                .putString(DecisionIntelligence.TASK, "1")
                .putString(DecisionIntelligence.DAY, "0.000001")
                .commit();
        try {
            BrowserAgent.browserDecision(store, request(), null, "blocked");
            fail("daily budget");
        } catch (DecisionPhone.Off expected) {
        }
        store.intelligence.evaluate();
        assertEquals(1, calls.size());
        store.settings
                .edit()
                .putString(DecisionIntelligence.DAY, "1")
                .putString(DecisionIntelligence.EVAL, "0.000001")
                .commit();
        store.intelligence.evaluate();
        assertEquals(1, calls.size());
        BrowserAgent.browserDecision(store, request(), null, "allowed");
        assertEquals("test/paid", calls.get(1));
    }

    @Test
    public void priceOnlyRefreshPreservesEvidenceAndVersionChangeInvalidatesIt() throws Exception {
        listed(model("test/a", "build-1", 0));
        store.intelligence.evaluate();
        var before = new DecisionEvaluationQueue(journal.getString("queue", "{}"));
        assertTrue(before.row("openrouter/test/a").optInt("cursor") > 0);
        listed(model("test/a", "build-1", .1));
        assertEquals(
                before.row("openrouter/test/a").optInt("cursor"),
                new DecisionEvaluationQueue(journal.getString("queue", "{}"))
                        .row("openrouter/test/a")
                        .optInt("cursor"));
        listed(model("test/a", "build-2", .1));
        assertEquals(
                0,
                new DecisionEvaluationQueue(journal.getString("queue", "{}"))
                        .row("openrouter/test/a")
                        .optInt("cursor"));
    }

    @Test
    public void securityTriageNeverIncludesPackageOrFindingText() {
        var categories =
                PhoneCheckUi.priorityOptions(
                        List.of(
                                new PhoneRisk.Finding(
                                        PhoneRisk.Level.DANGER,
                                        "Patient A",
                                        "private text",
                                        "app:private.medical"),
                                new PhoneRisk.Finding(
                                        PhoneRisk.Level.DANGER,
                                        "personal",
                                        "secret",
                                        "install:account.id"),
                                new PhoneRisk.Finding(
                                        PhoneRisk.Level.CAUTION,
                                        "download",
                                        "private.pdf",
                                        "files")));
        assertEquals(Set.of("앱 권한", "외부 앱 설치 권한"), new HashSet<>(categories.values()));
    }

    @Test
    public void exactModelCanFailOverFromDirectToBroker() throws Exception {
        app.getSharedPreferences("secret", 0)
                .edit()
                .putString(SecretStore.LIQUID, "iv:sealed")
                .commit();
        store.settings
                .edit()
                .putBoolean(DecisionIntelligence.PAID, true)
                .putString(DecisionIntelligence.TASK, "1")
                .commit();
        listed(model("liquid/d1.3-ultra", "liquid/one", .000001));
        var oldKey = VoiceControlService.liquidDecisionKey;
        var oldClient = VoiceControlService.liquidDecisions;
        try {
            VoiceControlService.liquidDecisionKey = s -> "fixture";
            VoiceControlService.liquidDecisions =
                    (key, cancel) ->
                            body -> {
                                calls.add("direct-liquid");
                                throw new DecisionPicture.Refused(503, "unavailable");
                            };
            var result = BrowserAgent.browserDecision(store, request(), null, "provider-recovery");
            assertEquals(List.of("direct-liquid", "liquid/d1.3-ultra"), calls);
            assertEquals("liquid/d1.3-ultra", result.getString("model"));
            var trace = store.intelligence.recent();
            assertEquals(trace.get(0).getString("canonical"), trace.get(1).getString("canonical"));
            assertEquals("answered", trace.get(1).getString("recoveryResult"));
        } finally {
            VoiceControlService.liquidDecisionKey = oldKey;
            VoiceControlService.liquidDecisions = oldClient;
        }
    }

    @Test
    public void automaticAdmissionRequiresTaskEvidenceAndRespectsUserCorrection() throws Exception {
        listed(model("test/a", "a", 0));
        store.settings.edit().putBoolean("decisionAllowUntested", false).commit();
        var labels = new DecisionEvaluationQueue(journal.getString("queue", "{}"));
        for (int i = 0; i < 10; i++)
            labels.sample("openrouter/test/a", "phone_ui_action", true, .9, 10, 1000);
        journal.edit().putString("queue", labels.snapshot()).commit();
        assertTrue(new DecisionIntelligence(store, app).preview("browser_action").isEmpty());
        for (int i = 0; i < 3; i++)
            labels.sample("openrouter/test/a", "browser_action", true, .9, 10, 1000);
        journal.edit().putString("queue", labels.snapshot()).commit();
        var router = new DecisionIntelligence(store, app);
        double prior = router.preview("browser_action").get(0).quality();
        var answer =
                router.client("auto", "", "browser_action", UsageLedger.BROWSER, "브라우저", null, "id")
                        .decide(request());
        assertEquals(prior, router.preview("browser_action").get(0).quality(), 0);
        router.recordOutcome(answer.getString("_decisionId"), obj("userCorrection", true));
        assertTrue(router.preview("browser_action").get(0).quality() < prior);
    }

    @Test
    public void liveFreeDecisionWhenCredentialIsProvided() throws Exception {
        String key = System.getenv("MYAIDE_LIVE_OPENROUTER_KEY");
        Assume.assumeTrue(
                "Authenticated provider test requires a free-eligible key",
                key != null && !key.isBlank());
        VoiceControlService.openrouterDecisionKey = s -> key;
        OpenRouterModels.poster = old.poster;
        var account = OpenRouterModels.reader.apply("https://openrouter.ai/api/v1/key", key);
        assertEquals("Android transport account check", 200, account.status());
        assertNotNull("Android transport received an API key record", account.body().optJSONObject("data"));
        var url = OpenRouterCatalog.url(OpenRouterCatalog.DECISIONS, 0);
        var page = OpenRouterModels.reader.apply(url, "");
        assertEquals(200, page.status());
        var free =
                OpenRouterCatalog.page(page.body(), url).models().stream()
                        .filter(
                                m ->
                                        m.id().endsWith(":free")
                                                && m.free()
                                                && m.prices().containsKey("prompt")
                                                && m.prices().containsKey("completion"))
                        .toList();
        assertFalse("Free, explicitly priced endpoint required", free.isEmpty());
        store.openrouterModels.kept =
                OpenRouterCatalog.synced(
                        store.openrouterModels.kept, free, System.currentTimeMillis());
        store.settings.edit().putBoolean(DecisionIntelligence.FREE, true).commit();
        var document =
                obj(
                        "document",
                        "library-test",
                        "tab",
                        "test",
                        "title",
                        "도서관",
                        "url",
                        "https://example.org/library",
                        "elements",
                        arr(
                                obj(
                                        "tag",
                                        "a",
                                        "ref",
                                        "book-hours",
                                        "label",
                                        "운영시간",
                                        "href",
                                        "https://example.org/library/hours"),
                                obj(
                                        "tag",
                                        "a",
                                        "ref",
                                        "book-events",
                                        "label",
                                        "문화 행사",
                                        "href",
                                        "https://example.org/library/events")));
        String goal = "도서관 페이지의 운영시간 링크를 눌러 줘.";
        var choices =
                DecisionBrowser.options(
                        document,
                        click ->
                                BrowserDecisionEvidence.tier(click, document, goal)
                                        == AutomationGate.Tier.ROUTINE);
        assertTrue(
                "The native gate must offer the requested control", choices.containsKey("click_0"));
        var request = DecisionBrowser.request(goal, List.of(), document, choices);
        JSONObject answer;
        try {
            answer = BrowserAgent.browserDecision(store, request, null, "live-free-smoke");
        } catch (DecisionPicture.Refused refused) {
            String detail = String.valueOf(refused.getMessage()).toLowerCase(java.util.Locale.ROOT);
            String reason =
                    detail.contains("data policy") || detail.contains("privacy")
                            ? "privacy_policy"
                            : detail.contains("rate limit")
                                    ? "rate_limit"
                                    : detail.contains("user not found")
                                            ? "invalid_key"
                                            : detail.contains("endpoint")
                                                    ? "endpoint"
                                                    : "provider_refusal";
            System.out.println("LIVE_DECISION refused HTTP " + refused.status + " " + reason);
            throw new AssertionError("Decision HTTP " + refused.status + " " + reason);
        }
        String selected = answer.getString("_model");
        assertTrue(free.stream().anyMatch(m -> m.id().equals(selected)));
        var picked = DecisionBrowser.pick(answer, document, choices);
        assertNotNull("Live response must produce a confident browser action", picked.action());
        assertEquals("click", picked.action().getString("action"));
        assertEquals("book-hours", picked.action().getString("ref"));
        assertEquals("library-test", picked.action().getString("document"));
        var usage = OpenRouterDecisions.cost(answer);
        if (selected.matches("[a-z0-9._:/-]{1,120}"))
            System.out.println(
                    "LIVE_DECISION verified "
                            + selected
                            + " openrouter click book-hours cost_usd="
                            + (Double.isFinite(usage) ? Double.toString(usage) : "unknown"));
        assertTrue(
                !answer.has("usage")
                        || !Double.isFinite(OpenRouterDecisions.cost(answer))
                        || OpenRouterDecisions.cost(answer) == 0);
    }
}
