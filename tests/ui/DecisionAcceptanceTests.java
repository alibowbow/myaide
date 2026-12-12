package dev.jun.gyeot;

import static dev.jun.gyeot.core.Jsons.*;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.SharedPreferences;

import dev.jun.gyeot.core.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.*;

/**
 * 준, 2026-12-09 "MyAide Decision Intelligence 시스템 2차 고도화" · 최종 검증: each of its ten checks as a test on the app's own
 * router (DecisionIntelligence), its own transports' hooks and its own catalog sync, with a fake OpenRouter and fake direct
 * adapters (nothing reaches a provider). Then the parts the checks rest on: the outcome ledger past the trace limit, the
 * calibrated next-action policy (another model, the screen again, the user), each task's deadline, the evaluation stages.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class DecisionAcceptanceTests {
    private final Application app = RuntimeEnvironment.getApplication();
    private AppStore store;
    private SharedPreferences journal;
    /** Every model a decision was sent to, in order ("direct-gpt", "direct-liquid" for the direct adapters). */
    private final List<String> calls = new ArrayList<>();
    /** What reached the OpenRouter transport. */
    private final List<JSONObject> bodies = new ArrayList<>();
    private final Set<String> refuse = new HashSet<>();
    /** The confidence the fake models answer with. */
    private double sure = .93;
    private final java.util.function.Function<AppStore, String> oldOrKey = VoiceControlService.openrouterDecisionKey;
    private final java.util.function.BiFunction<String, JSONObject, OpenRouterModels.Read> oldPoster = OpenRouterModels.poster;
    private final java.util.function.BiFunction<String, String, OpenRouterModels.Read> oldReader = OpenRouterModels.reader;
    private final java.util.function.Function<AppStore, String> oldGptKey = VoiceControlService.gptDecisionKey;
    private final java.util.function.BiFunction<String, java.util.concurrent.atomic.AtomicReference<Runnable>, DecisionPhone.Client>
            oldGpt = VoiceControlService.gptDecisions, oldLiquid = VoiceControlService.liquidDecisions;
    private final java.util.function.Function<AppStore, String> oldLiquidKey = VoiceControlService.liquidDecisionKey;

    static JSONObject model(String id, String version, double price) {
        return obj(
                "id", id,
                "canonical_slug", version,
                "context_length", 131072,
                "endpoints", arr("/api/alpha/decisions"),
                "architecture", obj("input_modalities", arr("text", "image"), "output_modalities", arr("decisions")),
                "pricing", obj("prompt", price, "completion", 0));
    }

    private void listed(JSONObject... entries) {
        store.openrouterModels.kept =
                OpenRouterCatalog.synced(
                        store.openrouterModels.kept,
                        OpenRouterCatalog.page(obj("data", new JSONArray(Arrays.asList(entries))), "").models(),
                        System.currentTimeMillis());
        store.intelligence.discover();
    }

    /** A fake answer: the request's first choice (or scroll_down), at this test's confidence. */
    private JSONObject answer(String model, JSONObject request) {
        var criteria = request.optJSONObject("questions").optJSONObject("next").optJSONObject("criteria");
        String choice = criteria.has("scroll_down") ? "scroll_down" : criteria.keys().next();
        return obj("model", model, "provider", "fixture", "answers", obj("next", obj("choice", choice, "confidence", sure)), "usage", obj("cost", 0));
    }

    @Before
    public void start() throws Exception {
        store = ((GyeotApp) app).store();
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("media-index")) t.join(30000);
        journal = app.getSharedPreferences("decisionIntelligence1", 0);
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENROUTER, "iv:sealed").commit();
        store.settings.edit().putBoolean("decisionAllowUntested", true).putString(DecisionChoice.KEY, DecisionChoice.AUTO).commit();
        VoiceControlService.openrouterDecisionKey = s -> "test-token";
        OpenRouterModels.poster = (key, request) -> {
            String id = request.optString("model");
            calls.add(id);
            bodies.add(request);
            if (refuse.contains(id)) return new OpenRouterModels.Read(503, obj("error", "offline"));
            return new OpenRouterModels.Read(200, answer(id, request));
        };
        VoiceControlService.gptDecisionKey = s -> "fixture";
        VoiceControlService.gptDecisions = (key, cancel) -> body -> {
            calls.add("direct-gpt");
            if (refuse.contains("direct-gpt")) throw new DecisionPicture.Refused(503, "unavailable");
            return answer(OpenAiDecisions.MODEL, body);
        };
        VoiceControlService.liquidDecisionKey = s -> "fixture";
        VoiceControlService.liquidDecisions = (key, cancel) -> body -> {
            calls.add("direct-liquid");
            return answer(LiquidDecisions.MODEL, body);
        };
    }

    @After
    public void reset() {
        VoiceControlService.openrouterDecisionKey = oldOrKey;
        OpenRouterModels.poster = oldPoster;
        OpenRouterModels.reader = oldReader;
        VoiceControlService.gptDecisionKey = oldGptKey;
        VoiceControlService.gptDecisions = oldGpt;
        VoiceControlService.liquidDecisions = oldLiquid;
        VoiceControlService.liquidDecisionKey = oldLiquidKey;
    }

    private static JSONObject request() {
        return obj(
                "model", DecisionPhone.MODEL,
                "input", arr(obj("type", "text", "text", "private user text")),
                "questions", obj("next", obj("type", "choice", "criteria", obj("scroll_down", "scroll down", "planner", "ask planner"))));
    }

    /** The key as read today: OpenRouter says this many free requests are left. */
    private void freeCount(int left) {
        store.openrouter.info = OpenRouterKey.read(obj("usage", 0, "limit", 1, "is_free_tier", false,
                "free_model_daily_requests", obj("used", 1000 - left, "limit", 1000, "remaining", left)));
        store.openrouter.lastSnapshot = System.currentTimeMillis();
    }

    private DecisionEvaluationQueue labels() throws Exception {
        return new DecisionEvaluationQueue(journal.getString("queue", "{}"));
    }

    private void keep(DecisionEvaluationQueue labels) {
        journal.edit().putString("queue", labels.snapshot()).commit();
    }

    /** n labelled answers of one task: right or wrong, at a confidence, taking ms. */
    private static void label(DecisionEvaluationQueue q, String key, String task, int n, boolean right, double confidence, long ms) {
        for (int i = 0; i < n; i++) q.sample(key, task, right, confidence, ms, 1000);
    }

    private JSONObject decide(DecisionIntelligence router, String task, JSONObject body) throws Exception {
        return router.client(DecisionChoice.AUTO, "", task, UsageLedger.WORK, "시험", null, "task-" + task).decide(body);
    }

    private String best(DecisionIntelligence router, String task) {
        var ranked = router.preview(task);
        return ranked.isEmpty() ? "" : ranked.get(0).endpoint().key();
    }

    // ── 최종 검증 1 · 직접 연결 모델과 OpenRouter 모델이 하나의 풀 ──────────────────────────────────────────────────────────────

    @Test
    public void check1_directAndOpenRouterModelsShareOnePool() throws Exception {
        app.getSharedPreferences("secret", 0).edit()
                .putString(SecretStore.GEMINI, "iv:sealed")
                .putString(SecretStore.OPENAI_API, "iv:sealed")
                .putString(SecretStore.LIQUID, "iv:sealed")
                .commit();
        listed(model("liquid/d1.3-ultra", "liquid/one", 0), model("test/bison", "bison-1", 0));
        var router = new DecisionIntelligence(store, app);
        // Membership, whatever the budget (a Gemini key of unknown tier has no known price, so a dollar budget would leave it out).
        var pool = router.routes(DecisionTaskContext.from("phone_ui_action", request(), Double.POSITIVE_INFINITY, ""), DecisionChoice.AUTO);
        Set<String> providers = new HashSet<>();
        for (var r : pool) providers.add(r.endpoint().provider());
        assertEquals("one ranked pool for every provider", Set.of("gemini", "gpt", "liquid", "openrouter"), providers);
        // The same model reached two ways is one model with two endpoints, not two competitors.
        var liquid = pool.stream().filter(r -> r.model().canonicalId().equals("liquid/one")).toList();
        assertEquals(2, liquid.size());
        assertEquals(Set.of("liquid", "openrouter"), new HashSet<>(liquid.stream().map(r -> r.endpoint().provider()).toList()));
        assertSame(liquid.get(0).model().providers(), liquid.get(1).model().providers());
    }

    // ── 2 · 같은 모델 목록에서도 작업마다 다른 최적 모델 (하드코딩 없이 근거로) ─────────────────────────────────────────────────

    @Test
    public void check2_sameModelsGiveADifferentBestPerTaskFromEvidenceAlone() throws Exception {
        listed(model("test/a", "a", 0), model("test/b", "b", 0), model("test/c", "c", 0));
        var q = labels();
        String[] tasks = {"voice_intent", "browser_action", "financial_classification"};
        String[] keys = {"openrouter/test/a", "openrouter/test/b", "openrouter/test/c"};
        for (int m = 0; m < 3; m++)
            for (int t = 0; t < 3; t++) label(q, keys[m], tasks[t], 8, m == t, .9, 100);
        keep(q);
        var router = new DecisionIntelligence(store, app);
        for (int t = 0; t < 3; t++) assertEquals(tasks[t], keys[t], best(router, tasks[t]));
        // The same three models, the evidence turned round: the bests follow it (no task is tied to a model).
        var turned = DecisionEvaluationQueue.empty();
        for (var k : keys) turned.discover(k, labels().row(k).optString("revision"));
        for (int m = 0; m < 3; m++)
            for (int t = 0; t < 3; t++) label(turned, keys[m], tasks[t], 8, m == (t + 1) % 3, .9, 100);
        keep(turned);
        router = new DecisionIntelligence(store, app);
        assertEquals(keys[1], best(router, "voice_intent"));
        assertEquals(keys[2], best(router, "browser_action"));
        assertEquals(keys[0], best(router, "financial_classification"));
    }

    // ── 3 · 브라우저유즈가 Gemini가 아닌 디시전 모델을 쓴다 ─────────────────────────────────────────────────────────────────────

    @Test
    public void check3_browserUseRunsOnDecisionModelsOtherThanGemini() throws Exception {
        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.OPENAI_API, "iv:sealed").commit();
        store.settings.edit().putBoolean(DecisionIntelligence.PAID, true).putString(DecisionIntelligence.TASK, "1").putString(DecisionIntelligence.DAY, "1").commit();
        assertFalse("no Gemini key at all", Decisions.geminiKey(store));
        // The app's own browser entry (BrowserAgent.browserDecision) with only GPT 디시전 connected.
        store.intelligence.discover();
        var answer = BrowserAgent.browserDecision(store, request(), null, "browser-gpt");
        assertEquals(List.of("direct-gpt"), calls);
        assertEquals(OpenAiDecisions.MODEL, answer.getString("_model"));
        // With an OpenRouter model too, a measured record decides between them (same entry, same request).
        listed(model("test/bison", "bison-1", 0));
        var q = labels();
        label(q, "gpt/" + OpenAiDecisions.MODEL, "browser_action", 8, false, .9, 100);
        label(q, "openrouter/test/bison", "browser_action", 8, true, .9, 100);
        keep(q);
        calls.clear();
        answer = new DecisionIntelligence(store, app).client(DecisionChoice.AUTO, "", "browser_action", UsageLedger.BROWSER, "브라우저", null, "b2").decide(request());
        assertEquals(List.of("test/bison"), calls);
        assertEquals("test/bison", answer.getString("_model"));
        // The OpenRouter model down: the same step goes to GPT, still no Gemini.
        calls.clear();
        refuse.add("test/bison");
        answer = BrowserAgent.browserDecision(store, request(), null, "browser-or");
        assertFalse(calls.contains(DecisionPhone.MODEL));
        assertEquals(OpenAiDecisions.MODEL, answer.getString("_model"));
    }

    /**
     * 준 (2026-12-09): the browser followed the phone's decision setting, so an explicit Gemini (or a Gemini voice under 목소리에
     * 맞춤) kept it on Gemini decision, and with no Gemini key it had no decision model at all. The browser's step is the task
     * router's: the model this phone measured best on web steps, whatever the phone's setting is.
     */
    @Test
    public void theBrowserGoesByWebStepsWhateverThePhoneDecisionIs() throws Exception {
        assertFalse("no Gemini key", Decisions.geminiKey(store));
        listed(model("test/bison", "bison-1", 0));
        var q = labels();
        label(q, "openrouter/test/bison", "browser_action", 8, true, .9, 100);
        keep(q);
        for (String phone : List.of(DecisionChoice.GEMINI, DecisionChoice.MATCH_VOICE, DecisionChoice.LIQUID, DecisionChoice.OFF)) {
            store.settings.edit().putString(DecisionChoice.KEY, phone).commit();
            calls.clear();
            var answer = BrowserAgent.browserDecision(store, request(), null, "browser-" + phone);
            assertEquals("phone decision " + phone + ": the browser's best web model", List.of("test/bison"), calls);
            assertEquals("test/bison", answer.getString("_model"));
        }
    }

    /**
     * 준 (2026-12-09, "브라우저 벤치 있는데"): AIMultiple's browser tasks (assets/decision-bench/external.tsv) order the models
     * this phone has not measured: Drex Max (86) takes the browser's step before Jev 1.14 (68) and Microsoft Decision 1 (46), is
     * evaluated first, and says why; the same three for news go by the decision index.
     */
    @Test
    public void aPublishedBrowserResultOrdersTheUnmeasured() throws Exception {
        JSONObject ms = model("microsoft/microsoft-decision-1", "ms-1", 0), jev = model("typesafe/jev-1.14", "jev-114", 0),
                drex = model("nace-ai/drex-max", "drex-max", 0);
        ms.put("benchmarks", obj("artificial_analysis", obj("decision_index", 62)));
        jev.put("benchmarks", obj("artificial_analysis", obj("decision_index", 66)));
        listed(ms, jev, drex);
        var top = store.intelligence.preview("browser_action").get(0);
        assertEquals("openrouter/nace-ai/drex-max", top.endpoint().key());
        assertTrue(top.reason(), top.reason().startsWith("외부 지수 86 (AIMultiple 브라우저 50작업)"));
        assertEquals("reading the news: the decision index", "openrouter/typesafe/jev-1.14", best(store.intelligence, "news_classification"));
        calls.clear();
        BrowserAgent.browserDecision(store, request(), null, "published");
        assertEquals(List.of("nace-ai/drex-max"), calls);
        calls.clear();
        freeCount(1000);
        store.intelligence.evaluate();
        assertEquals("the benchmark's leader is evaluated first", "nace-ai/drex-max", calls.get(0));
    }

    /**
     * Mind2Web's web steps (OSU NLP Group, CC BY 4.0) are browser trials of five: the element the person used is the one answer,
     * the letters spread, the v2 trials stay first and in place, and a model already run on v2 is asked only the new ones.
     */
    @Test
    public void mind2WebStepsAreFiveWayBrowserTrialsAfterTheOldOnes() throws Exception {
        var trials = new DecisionTrials(app.getAssets());
        List<String[]> web = new ArrayList<>();
        try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(app.getAssets().open("decision-bench/mind2web.tsv"), "UTF-8"))) {
            for (String line; (line = in.readLine()) != null; ) if (!line.startsWith("#") && !line.isBlank()) web.add(line.split("\t", -1));
        }
        assertEquals(40, web.size());
        int old = 10 + 5 * 17;
        assertEquals(old + web.size(), trials.size());
        assertEquals("the basic stage is as it was", 10 + 17, trials.basicEnd());
        Map<String, Integer> letters = new TreeMap<>(), tasks = new TreeMap<>();
        Set<String> golds = new HashSet<>();
        for (int i = old; i < trials.size(); i++) {
            var t = trials.get(i);
            var criteria = t.request().getJSONObject("questions").getJSONObject("next").getJSONObject("criteria");
            assertEquals(5, criteria.length());
            assertEquals(1, t.correct().size());
            String letter = t.correct().iterator().next();
            letters.merge(letter, 1, Integer::sum);
            tasks.merge(t.task(), 1, Integer::sum);
            golds.add(criteria.getString(letter));
            assertTrue(t.rationale(), t.rationale().startsWith("Mind2Web 정답 요소 · Mind2Web train · "));
            String prompt = t.request().getJSONArray("input").getJSONObject(0).getString("text");
            assertTrue(prompt, prompt.startsWith("웹 작업: ") && prompt.contains("\n다음 동작: "));
            Set<String> distinct = new HashSet<>();
            for (var it = criteria.keys(); it.hasNext(); ) distinct.add(criteria.getString(it.next()));
            assertEquals("five different elements", 5, distinct.size());
        }
        Set<String> expected = new HashSet<>();
        for (String[] r : web) expected.add(r[5]);
        assertEquals("the one answer is the element the person used", expected, golds);
        assertEquals(Map.of("browser_action", 20, "browser_navigation", 20), tasks);
        assertEquals("every letter answers some: " + letters, 5, letters.size());
        for (int n : letters.values()) assertTrue("spread: " + letters, n >= 3);

        // A model finished on v2 (95 answered, 4 of 5 web items right) goes on from where it stood.
        listed(model("test/old", "old-1", 0));
        var labels = labels();
        var row = labels.row("openrouter/test/old");
        row.put("dataset", DecisionEvaluationQueue.EXTENDS).put("stage", DecisionEvaluationQueue.EVALUATED).put("cursor", old)
                .put("supported", new JSONArray(trials.tasks()));
        label(labels, "openrouter/test/old", "browser_action", 4, true, .9, 100);
        label(labels, "openrouter/test/old", "browser_action", 1, false, .9, 100);
        keep(labels);
        var restarted = new DecisionIntelligence(store, app);
        restarted.discover();
        row = labels().row("openrouter/test/old");
        assertEquals(DecisionEvaluationQueue.DATASET, row.optInt("dataset"));
        assertEquals(DecisionEvaluationQueue.SPECIALIST, row.optString("stage"));
        assertEquals(old, row.optInt("cursor"));
        assertEquals("its answers kept", 5, row.getJSONObject("samples").getJSONObject("browser_action").optInt("total"));
        assertEquals(1, restarted.pending());
        freeCount(1000);
        calls.clear();
        for (int round = 0; round < 20 && restarted.pending() > 0; round++) restarted.evaluate();
        assertEquals("only the 40 new trials asked", 40, calls.size());
        row = labels().row("openrouter/test/old");
        assertEquals(25, row.getJSONObject("samples").getJSONObject("browser_action").optInt("total"));
        assertEquals(20, row.getJSONObject("samples").getJSONObject("browser_navigation").optInt("total"));
        assertTrue(row.optString("stage"), Set.of(DecisionEvaluationQueue.EVALUATED, DecisionEvaluationQueue.VERIFIED,
                DecisionEvaluationQueue.CANDIDATE).contains(row.optString("stage")));
        // A row of v1 (another version) still starts over.
        labels = labels();
        labels.row("openrouter/test/old").put("dataset", 1);
        keep(labels);
        new DecisionIntelligence(store, app).discover();
        assertEquals(0, labels().row("openrouter/test/old").optInt("cursor"));
    }

    // ── 4 · 음성 모델은 그대로, 디시전 모델만 작업마다 바뀐다 ───────────────────────────────────────────────────────────────────

    @Test
    public void check4_theDecisionModelChangesPerTaskAndTheVoiceModelDoesNot() throws Exception {
        store.settings.edit().putString("assistantEngine", "gpt").commit();
        var voiceBefore = store.assistantRealtime();
        String engineBefore = store.assistantEngine();
        listed(model("test/talk", "talk-1", 0), model("test/hands", "hands-1", 0));
        var q = labels();
        label(q, "openrouter/test/talk", "voice_intent", 8, true, .9, 100);
        label(q, "openrouter/test/talk", "phone_ui_action", 8, false, .9, 100);
        label(q, "openrouter/test/hands", "voice_intent", 8, false, .9, 100);
        label(q, "openrouter/test/hands", "phone_ui_action", 8, true, .9, 100);
        keep(q);
        var router = new DecisionIntelligence(store, app);
        // The voice talk's own surfaces: its intent, then its phone use.
        router.client(DecisionChoice.AUTO, "gpt", "voice_intent", UsageLedger.VOICE, DecisionStats.TALK, null, "talk").decide(request());
        router.client(DecisionChoice.AUTO, "gpt", "phone_ui_action", UsageLedger.VOICE, DecisionStats.TALK, null, "talk").decide(request());
        assertEquals(List.of("test/talk", "test/hands"), calls);
        assertEquals(voiceBefore, store.assistantRealtime());
        assertEquals(engineBefore, store.assistantEngine());
    }

    // ── 5 · 새 모델 다섯 개가 한꺼번에 와도 모두 평가된다 ───────────────────────────────────────────────────────────────────────

    @Test
    public void check5_fiveNewModelsAtOnceAreAllEvaluatedToTheEnd() throws Exception {
        JSONObject[] five = new JSONObject[5];
        for (int i = 0; i < 5; i++) five[i] = model("test/new" + i, "new-" + i, 0);
        listed(five);
        assertEquals(5, store.intelligence.pending());
        assertEquals(Integer.valueOf(5), store.intelligence.stages().get(DecisionEvaluationQueue.QUEUED));
        store.intelligence.evaluate();
        // One batch already reached every one of them (the queue goes by the lowest cursor, not by arrival).
        for (int i = 0; i < 5; i++) assertTrue("test/new" + i + " started", calls.contains("test/new" + i));
        for (int i = 0; i < 5; i++)
            assertNotEquals(DecisionEvaluationQueue.QUEUED, labels().row("openrouter/test/new" + i).optString("stage"));
        // With no word from OpenRouter on the key's free count, a day's free evaluation stops at 30 calls: the five share them
        // evenly, and none is dropped (they wait in the queue).
        for (int round = 0; round < 20; round++) store.intelligence.evaluate();
        assertEquals(DecisionIntelligence.FREE_EVAL_UNKNOWN, calls.size());
        for (int i = 0; i < 5; i++) assertEquals(6, labels().row("openrouter/test/new" + i).optInt("cursor"));
        assertEquals(5, store.intelligence.pending());
        // The key read today says 1,000 free requests left: evaluation goes on (keeping 20 for real use) after a restart, from
        // where the queue stood, every model to its end.
        freeCount(1000);
        var restarted = new DecisionIntelligence(store, app);
        restarted.discover();
        for (int round = 0; round < 200 && restarted.pending() > 0; round++) restarted.evaluate();
        assertEquals(0, restarted.pending());
        var stages = restarted.stages();
        int ended = 0;
        for (String done : List.of(DecisionEvaluationQueue.EVALUATED, DecisionEvaluationQueue.VERIFIED, DecisionEvaluationQueue.CANDIDATE))
            ended += stages.getOrDefault(done, 0);
        assertEquals("all five at a final stage: " + stages, 5, ended);
        var trials = new DecisionTrials(app.getAssets());
        long first = calls.stream().filter("test/new0"::equals).count();
        assertTrue("most of " + trials.size() + " trials asked: " + first, first >= trials.size() - 5);
        for (int i = 0; i < 5; i++) {
            String id = "test/new" + i;
            assertEquals(id + " asked as often as the others, each trial once", first, calls.stream().filter(id::equals).count());
            assertTrue("기능 확인 kept", labels().row("openrouter/" + id).has("supported"));
        }
    }

    // ── 6 · API는 답했어도 잘못된 동작이면 작업 실패로 남는다 ─────────────────────────────────────────────────────────────────

    @Test
    public void check6_anAnsweredRequestWithAWrongActionIsRecordedAsATaskFailure() throws Exception {
        listed(model("test/a", "a-1", 0));
        var q = labels();
        label(q, "openrouter/test/a", "phone_ui_action", 4, true, .9, 100);
        keep(q);
        var router = new DecisionIntelligence(store, app);
        var answer = router.client(DecisionChoice.AUTO, "", "phone_ui_action", UsageLedger.WORK, "시험", null, "job-1").decide(request());
        String id = answer.getString("_decisionId");
        String canonical = router.recent().get(0).getString("canonical");
        // The API answered: that alone is no right decision.
        assertArrayEquals(new int[] {0, 0, 0, 0}, router.realRecord(canonical));
        double before = router.preview("phone_ui_action").get(0).quality();
        // The tap ran (accepted) but the screen never showed what it was for, and the task's goal was not reached.
        router.recordOutcome(id, obj("ok", true));
        assertArrayEquals(new int[] {0, 0, 0, 0}, router.realRecord(canonical));
        router.recordOutcome(id, obj("goalAchieved", false));
        var trace = router.recent().get(0);
        assertEquals("accepted", trace.getString("actionExecutionResult"));
        assertEquals("failed", trace.getString("verificationResult"));
        assertFalse(trace.getBoolean("taskGoalAchieved"));
        assertArrayEquals("0 right of 1, task 0 of 1", new int[] {0, 1, 0, 1}, router.realRecord(canonical));
        assertTrue("routing reads it", router.preview("phone_ui_action").get(0).quality() < before);
        // Kept across a restart, and counted once however often the same outcome comes in.
        router.recordOutcome(id, obj("goalAchieved", false));
        var restarted = new DecisionIntelligence(store, app);
        assertArrayEquals(new int[] {0, 1, 0, 1}, restarted.realRecord(canonical));
        // A browser task's own last check (BrowserAgent.complete → recordTaskOutcome) counts the same way.
        var other = restarted.client(DecisionChoice.AUTO, "", "browser_action", UsageLedger.BROWSER, "브라우저", null, "job-2").decide(request());
        assertNotNull(other.optString("_decisionId", null));
        restarted.recordTaskOutcome("job-2", false);
        var browser = restarted.recent().stream().filter(t -> "job-2".equals(t.optString("taskId"))).findFirst().orElseThrow();
        assertFalse(browser.getBoolean("taskGoalAchieved"));
        assertEquals(2, restarted.realRecord(canonical)[3]);
        assertEquals(0, restarted.realRecord(canonical)[2]);
    }

    // ── 7 · 가격·버전 바뀜을 저절로 반영 (목록 동기화로) ───────────────────────────────────────────────────────────────────────

    @Test
    public void check7_aPriceOrVersionChangeInTheCatalogIsTakenUpBySync() throws Exception {
        JSONObject[] served = {model("test/a", "build-1", 0)};
        OpenRouterModels.reader = (url, key) -> {
            if (url.contains("endpoints=/api/alpha/decisions") || !url.contains("endpoints="))
                return new OpenRouterModels.Read(200, obj("data", arr(served[0]), "total_count", 1));
            return new OpenRouterModels.Read(200, obj("data", arr(), "total_count", 0));
        };
        assertTrue(store.openrouterModels.syncNow("시험"));
        var row = labels().row("openrouter/test/a");
        assertNotNull("the sync queued it", row);
        int cursor = row.optInt("cursor");
        assertTrue("and started its evaluation (free)", cursor > 0);
        String revision = row.optString("revision");
        assertTrue(store.intelligence.preview("browser_action").get(0).endpoint().free());

        // A price change: picked up, the free path closes, the evidence of the same build stays.
        served[0] = model("test/a", "build-1", .000001);
        calls.clear();
        assertTrue(store.openrouterModels.syncNow("시험"));
        assertTrue(store.openrouterModels.kept.changes().stream().anyMatch(c -> "paid".equals(c.kind()) && "test/a".equals(c.id())));
        var paid = store.intelligence.routes(DecisionTaskContext.from("browser_action", request(), 1, ""), DecisionChoice.AUTO);
        assertFalse(paid.isEmpty());
        assertFalse(paid.get(0).endpoint().free());
        assertEquals(.000001, paid.get(0).endpoint().prices().get("prompt"), 1e-12);
        assertTrue("no paid evaluation without a budget", calls.isEmpty());
        assertEquals(revision, labels().row("openrouter/test/a").optString("revision"));
        assertTrue(labels().row("openrouter/test/a").optInt("cursor") >= cursor);

        // A new build: its evidence is no longer this model's, it goes back to the start of the queue.
        served[0] = model("test/a", "build-2", .000001);
        assertTrue(store.openrouterModels.syncNow("시험"));
        row = labels().row("openrouter/test/a");
        assertNotEquals(revision, row.optString("revision"));
        assertEquals(0, row.optInt("cursor"));
        assertEquals(DecisionEvaluationQueue.QUEUED, row.optString("stage"));
    }

    // ── 8 · 무료만 모드에서는 유료 호출이 없다 ─────────────────────────────────────────────────────────────────────────────────

    @Test
    public void check8_freeOnlyMakesNoPaidCall() throws Exception {
        app.getSharedPreferences("secret", 0).edit()
                .putString(SecretStore.OPENAI_API, "iv:sealed")
                .putString(SecretStore.LIQUID, "iv:sealed")
                .commit();
        store.settings.edit()
                .putBoolean(DecisionIntelligence.FREE, true)
                .putBoolean(DecisionIntelligence.PAID, true)
                .putString(DecisionIntelligence.TASK, "1")
                .putString(DecisionIntelligence.DAY, "10")
                .putString(DecisionIntelligence.EVAL, "10")
                .commit();
        listed(model("test/paid", "paid-1", .000001), model("liquid/d1.3-ultra", "liquid/one", .000001));
        for (String task : List.of("voice_intent", "phone_ui_action", "browser_action", "financial_classification"))
            try {
                decide(store.intelligence, task, request());
                fail(task + ": only paid routes, none may be called");
            } catch (DecisionPhone.Off expected) {
            }
        store.intelligence.evaluate();
        assertTrue("no paid decision and no paid evaluation: " + calls, calls.isEmpty());
        // A free model listed later is used at once, still alone.
        listed(model("test/paid", "paid-1", .000001), model("liquid/d1.3-ultra", "liquid/one", .000001), model("test/free:free", "free-1", 0));
        assertEquals("test/free:free", decide(store.intelligence, "browser_action", request()).getString("_model"));
        assertTrue(calls.stream().allMatch(c -> c.equals("test/free:free")));
    }

    // ── 9 · 실패하면 같은 작업 안에서 다음 경로로, 그리고 식힘 ────────────────────────────────────────────────────────────────

    @Test
    public void check9_aFailedRouteFallsOverWithinTheTaskAndIsCooled() throws Exception {
        listed(model("test/a", "a", 0), model("test/b", "b", 0));
        refuse.add("test/a");
        var answer = BrowserAgent.browserDecision(store, request(), null, "fallover");
        assertEquals(List.of("test/a", "test/b"), calls);
        assertEquals("test/b", answer.getString("_model"));
        var traces = store.intelligence.recent();
        assertEquals("unavailable", traces.get(0).getString("response"));
        assertEquals("answered", traces.get(1).getString("response"));
        assertEquals("answered", traces.get(1).getString("recoveryResult"));
        // The failed route waits out its cool-down: the next step does not ask it again.
        calls.clear();
        refuse.clear();
        BrowserAgent.browserDecision(store, request(), null, "after");
        assertEquals(List.of("test/b"), calls);
    }

    // ── 10 · 일반 채팅과 음성 대화는 영향이 없다 ─────────────────────────────────────────────────────────────────────────────

    @Test
    public void check10_chatAndVoiceTalkSettingsAreUntouchedByDecisions() throws Exception {
        ScopedModels.main(store);
        store.settings.edit().putString("assistantEngine", "gpt").commit();
        listed(model("test/a", "a", 0), model("test/b", "b", 0));
        Map<String, ?> before = new TreeMap<>(store.settings.getAll());
        var voice = store.assistantRealtime();
        for (String task : DecisionTaskTypes.known())
            try {
                decide(store.intelligence, task, request());
            } catch (DecisionPhone.Off unprovided) {
                // high-risk tasks need verified evidence; none here
            }
        store.intelligence.evaluate();
        assertFalse(calls.isEmpty());
        assertEquals("the app's settings (chat model, voice engine, voice choice …) are as they were", before, new TreeMap<>(store.settings.getAll()));
        assertEquals(voice, store.assistantRealtime());
    }

    // ── 근거: 실사용 결과 장부, 보정된 다음 행동, 작업별 마감, 평가 단계 ───────────────────────────────────────────────────────

    @Test
    public void realOutcomesOutliveTheTraceLimitAndACorrectionMovesThem() throws Exception {
        listed(model("test/a", "a-1", 0));
        var router = new DecisionIntelligence(store, app);
        String last = "";
        for (int i = 0; i < 300; i++) {
            last = router.client(DecisionChoice.AUTO, "", "browser_action", UsageLedger.BROWSER, "브라우저", null, "t" + i).decide(request()).getString("_decisionId");
            router.recordOutcome(last, obj("goalAchieved", true));
        }
        String canonical = router.recent().get(0).getString("canonical");
        assertTrue("traces are capped", router.recent().size() <= 256);
        assertArrayEquals(new int[] {300, 300, 300, 300}, router.realRecord(canonical));
        router.recordOutcome(last, obj("userCorrection", true));
        assertArrayEquals("a correction moves it, it is not one more", new int[] {299, 300, 300, 300}, router.realRecord(canonical));
        var measure = new DecisionIntelligence(store, app).preview("browser_action").get(0).model().taskSpecificScores().get("browser_action");
        assertEquals(299, measure.realCorrect());
        assertEquals(300, measure.realTotal());
        assertEquals(300, measure.taskTotal());
    }

    @Test
    public void aMiscalibratedClaimGoesToAnotherModel() throws Exception {
        listed(model("test/a", "a", 0), model("test/b", "b", 0));
        var q = labels();
        // A is often right when it is unsure, and wrong each time it says it is sure; B's sure answers hold.
        label(q, "openrouter/test/a", "browser_action", 20, true, .3, 100);
        label(q, "openrouter/test/a", "browser_action", 5, false, .93, 100);
        label(q, "openrouter/test/b", "browser_action", 6, true, .93, 100);
        label(q, "openrouter/test/b", "browser_action", 4, false, .93, 100);
        keep(q);
        var router = new DecisionIntelligence(store, app);
        assertEquals("openrouter/test/a", best(router, "browser_action"));
        var answer = decide(router, "browser_action", request());
        assertEquals(List.of("test/a", "test/b"), calls);
        assertEquals("test/b", answer.getString("_model"));
        assertEquals("execute", answer.getString("_policy"));
        var a = router.recent().stream().filter(t -> "test/a".equals(t.optString("selectedModel"))).findFirst().orElseThrow();
        assertEquals("other_model", a.getString("policy"));
        assertEquals("escalated", a.getString("response"));
        assertTrue(a.getDouble("calibrated") < DecisionPhone.CONFIDENT);
    }

    @Test
    public void aCloseScreenStepIsLookedAtAgainOnceThenHandedOn() throws Exception {
        listed(model("test/a", "a", 0));
        var router = new DecisionIntelligence(store, app);
        sure = .45;
        var first = decide(router, "phone_ui_action", request());
        assertEquals("reobserve", first.getString("_policy"));
        var again = request().put(DecisionPolicy.REOBSERVED, true);
        var second = decide(router, "phone_ui_action", again);
        assertEquals("llm", second.getString("_policy"));
        assertFalse("the mark never reaches a model", bodies.get(1).has(DecisionPolicy.REOBSERVED));
        // Not a screen task: no second look, the step goes to the caller's language model.
        assertEquals("llm", decide(router, "news_classification", request()).getString("_policy"));
    }

    @Test
    public void aHighRiskClaimTheRecordDoesNotBackGoesToTheUser() throws Exception {
        listed(model("test/a", "a", 0));
        var q = labels();
        label(q, "openrouter/test/a", "security_classification", 16, true, .5, 100);
        label(q, "openrouter/test/a", "security_classification", 4, false, .93, 100);
        keep(q);
        var router = new DecisionIntelligence(store, app);
        var answer = decide(router, "security_classification", request());
        assertEquals("ask_user", answer.getString("_policy"));
        assertTrue(answer.getJSONObject("answers").getJSONObject("next").getDouble("confidence") < DecisionPhone.CONFIDENT);
        // And a high-risk task with no verified record is never asked at all.
        listed(model("test/a", "a", 0), model("test/new", "n", 0));
        q = labels();
        label(q, "openrouter/test/a", "security_classification", 16, true, .5, 100);
        label(q, "openrouter/test/a", "security_classification", 4, false, .93, 100);
        keep(q);
        calls.clear();
        decide(new DecisionIntelligence(store, app), "security_classification", request());
        assertEquals(List.of("test/a"), calls);
    }

    @Test
    public void eachTaskHasItsOwnDeadlineAndASlowModelSitsOutTheQuickOnes() throws Exception {
        assertEquals(10000, DecisionTaskContext.from("voice_intent", request(), 1, "").deadlineMs());
        assertEquals(16000, DecisionTaskContext.from("phone_ui_action", request(), 1, "").deadlineMs());
        assertEquals(30000, DecisionTaskContext.from("long_context_decision", request(), 1, "").deadlineMs());
        assertEquals(DecisionTaskTypes.HIGH, DecisionTaskContext.from("prompt_injection_detection", request(), 1, "").riskLevel());
        // An unknown task still routes (extensible), with the step defaults.
        assertEquals(16000, DecisionTaskContext.from("some_new_task", request(), 1, "").deadlineMs());
        listed(model("test/slow", "s", 0), model("test/quick", "q", 0));
        var q = labels();
        for (String task : List.of("voice_intent", "phone_ui_action")) {
            label(q, "openrouter/test/slow", task, 8, true, .9, 12000);
            label(q, "openrouter/test/quick", task, 8, false, .9, 300);
        }
        keep(q);
        var router = new DecisionIntelligence(store, app);
        assertEquals("12 s is past a voice command's 10 s", "openrouter/test/quick", best(router, "voice_intent"));
        assertEquals("and within a screen step's 16 s", "openrouter/test/slow", best(router, "phone_ui_action"));
    }

    @Test
    public void theEvaluationGoesThroughItsNamedStages() throws Exception {
        listed(model("test/a", "a", 0));
        assertEquals(DecisionEvaluationQueue.QUEUED, labels().row("openrouter/test/a").optString("stage"));
        store.intelligence.evaluate();
        var row = labels().row("openrouter/test/a");
        assertTrue("기능 확인 recorded", store.intelligence.stages().getOrDefault(DecisionEvaluationQueue.QUEUED, 0) == 0);
        assertTrue(Set.of(DecisionEvaluationQueue.BASIC, DecisionEvaluationQueue.SPECIALIST).contains(row.optString("stage")));
        var trials = new DecisionTrials(app.getAssets());
        assertTrue("v2: the ten screens and five items of each task", trials.size() >= 10 + 5 * 17);
        freeCount(1000);
        for (int round = 0; round < 40 && store.intelligence.pending() > 0; round++) store.intelligence.evaluate();
        String stage = labels().row("openrouter/test/a").optString("stage");
        assertTrue(stage, Set.of(DecisionEvaluationQueue.EVALUATED, DecisionEvaluationQueue.VERIFIED, DecisionEvaluationQueue.CANDIDATE).contains(stage));
    }

    /** OpenRouter's list of 2026-12-10 (its 47 decision models, read without a key: tools/fixtures/openrouter/decisions_20261210.json). */
    private void realList() throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("../tools/fixtures/openrouter/decisions_20261210.json");
        if (!java.nio.file.Files.exists(p)) p = java.nio.file.Path.of("tools/fixtures/openrouter/decisions_20261210.json");
        var list = new JSONObject(java.nio.file.Files.readString(p));
        store.openrouterModels.kept = OpenRouterCatalog.synced(store.openrouterModels.kept,
                OpenRouterCatalog.page(list, "").models(), System.currentTimeMillis());
        store.intelligence.discover();
    }

    /** The router the scenario reads (a new one after labels are written, as the app's next start reads them). */
    private DecisionIntelligence router;

    private String now(String task) {
        var s = router.standing(task);
        return s.now() == null ? "" : s.now().endpoint().id();
    }

    /**
     * 준 (2026-12-10, "제대로된 체계를 구성한게 맞어? 뜬구름 잡는 소리만 하는데"): the app's own router over OpenRouter's real
     * list and AIMultiple's real results (assets/decision-bench/external.tsv), with the settings as they ship. Before, no model
     * this phone had not tested was used (평가 전 자동 배정 off), so with no tests run the browser had no OpenRouter model at all;
     * and 자동 유료 호출 on did nothing without a typed cap. Now: free and on the evidence, Decider V1.3 (37 of 50 there, free);
     * paid allowed, Drex Max (43 of 50, $0.06 a million tokens) under a default cap of two cents a task; a model that does badly
     * here drops out by itself; a voice command, with no published result that speaks for it, still waits for this phone's trials.
     */
    @Test
    public void theRealListRoutesOnTheEvidence() throws Exception {
        store.settings.edit().putBoolean("decisionAllowUntested", false).putBoolean(DecisionIntelligence.PAID, false)
                .remove(DecisionIntelligence.TASK).commit();
        realList();
        router = store.intelligence;
        var report = new StringBuilder();
        java.util.function.Consumer<String> say = title -> {
            report.append("\n").append(title);
            for (String t : List.of("browser_action", "browser_navigation", "phone_ui_action", "voice_intent", "news_classification"))
                report.append("\n  ").append(t).append(" → ").append(router.standingLine(router.standing(t)));
        };
        say.accept("기본 설정 (OpenRouter 키만, 자동 유료 호출 꺼짐, 평가 전 자동 배정 꺼짐)");
        assertEquals("free, on AIMultiple's 37 of 50", "perplexity/pplx-decider-v1.3:free", now("browser_action"));
        var web = router.standing("browser_action");
        assertTrue(web.now().reason(), web.now().reason().contains("외부 지수 74 (AIMultiple 브라우저 50작업)") && web.now().reason().contains("기대 72%"));
        assertNotNull("the paid model that is better on the evidence is named", web.best());
        assertEquals("nace-ai/drex-max", web.best().endpoint().id());
        assertTrue(router.standingLine(web), router.standingLine(web).contains("근거로는 Drex Max") && router.standingLine(web).contains("유료라서 안 씀"));
        assertEquals("no published result for a voice command, nothing tested here: no OpenRouter model", "", now("voice_intent"));

        app.getSharedPreferences("secret", 0).edit().putString(SecretStore.LIQUID, "iv:sealed").commit();
        router.discover();
        say.accept("Liquid 키도 있음 (유료라 꺼짐)");
        assertEquals("a paid direct key is not used while paid calls are off", "", now("voice_intent"));

        store.settings.edit().putBoolean(DecisionIntelligence.PAID, true).commit();
        say.accept("자동 유료 호출 켬 (작업당 $0.02, 따로 안 정함)");
        assertEquals("the cap when none was typed", .02, router.taskCap(), 1e-12);
        assertEquals("AIMultiple's first, 43 of 50", "nace-ai/drex-max", now("browser_action"));
        assertNull("nothing better is kept out now", router.standing("browser_action").best());
        assertEquals("a voice command: the direct Liquid key, d1.3-ultra (decision index 76)", LiquidDecisions.MODEL, now("voice_intent"));
        assertEquals("reading the news: d1.3-ultra, first on AIMultiple's classification", LiquidDecisions.MODEL, now("news_classification"));

        // Drex Max does badly here (8 of 40 web steps): it drops out of the untested routes, and the next on the evidence takes it.
        var labels = labels();
        String drex = "openrouter/nace-ai/drex-max";
        label(labels, drex, "browser_action", 8, true, .9, 900);
        label(labels, drex, "browser_action", 32, false, .9, 900);
        keep(labels);
        router = new DecisionIntelligence(store, app);
        router.discover();
        say.accept("Drex Max가 이 폰 웹 단계 40개 중 8개만 맞힘");
        assertNotEquals("measured badly here", "nace-ai/drex-max", now("browser_action"));
        assertEquals("the next on the evidence (40 of 50)", "liquid/d1.2-ultra", now("browser_action"));
        System.out.println("REAL_LIST" + report);
    }

    /**
     * 실제 연결: OpenRouter's public model list as it is today (no key goes with it, nothing is charged), read through the app's
     * own sync. Every decision model it lists lands in the one pool beside the direct adapters, all of them in the queue at once.
     * The decisions themselves stay fake here (a real one needs 준's key: AdaptiveDecisionTests.liveFreeDecisionWhenCredentialIsProvided).
     * Opt-in, it needs the network: MYAIDE_LIVE_CATALOG=1.
     */
    @Test
    public void liveCatalogFillsOnePoolAndTheQueue() throws Exception {
        Assume.assumeTrue("needs the network", "1".equals(System.getenv("MYAIDE_LIVE_CATALOG")));
        app.getSharedPreferences("secret", 0).edit()
                .putString(SecretStore.GEMINI, "iv:sealed")
                .putString(SecretStore.LIQUID, "iv:sealed")
                .commit();
        OpenRouterModels.reader = oldReader;
        assertTrue("the app's sync read the live list: " + store.openrouterModels.kept.error(), store.openrouterModels.syncNow("실제 목록"));
        var decisions = store.openrouterModels.kept.decisions();
        System.out.println("LIVE_CATALOG decision models " + decisions.size());
        assertTrue("OpenRouter lists decision models: " + decisions.size(), decisions.size() >= 20);
        var router = new DecisionIntelligence(store, app);
        router.discover();
        var stages = router.stages();
        int all = 0;
        for (int n : stages.values()) all += n;
        System.out.println("LIVE_CATALOG queue " + stages);
        assertTrue("every listed decision endpoint is in the queue (and the two direct ones): " + all, all >= decisions.size());
        var pool = router.routes(DecisionTaskContext.from("phone_ui_action", request(), Double.POSITIVE_INFINITY, ""), DecisionChoice.AUTO);
        Map<String, Set<String>> ways = new TreeMap<>();
        for (var r : pool) ways.computeIfAbsent(r.model().canonicalId(), k -> new TreeSet<>()).add(r.endpoint().provider());
        System.out.println("LIVE_CATALOG pool " + pool.size() + " routes, " + ways.size() + " models; two ways: "
                + ways.entrySet().stream().filter(e -> e.getValue().size() > 1).map(Map.Entry::getKey).toList());
        assertTrue(ways.values().stream().anyMatch(v -> v.contains("openrouter")));
        assertTrue("a direct model and its OpenRouter twin are one model",
                ways.values().stream().anyMatch(v -> v.contains("openrouter") && (v.contains("liquid") || v.contains("gemini"))));
        // Per task the live pool gives a ranked list (what a task asks for, e.g. long context, shapes it).
        for (String task : List.of("voice_intent", "phone_visual_understanding", "long_context_decision"))
            assertFalse(task, router.routes(DecisionTaskContext.typical(task, 0, -1, Double.POSITIVE_INFINITY, ""), DecisionChoice.AUTO).isEmpty());
    }
}
