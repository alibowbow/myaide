package dev.jun.gyeot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import dev.jun.gyeot.core.Jsons;
import dev.jun.gyeot.core.WorkBook;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * 퍼레's own reactions picked by a Decisions model (준, 2026-12-07: "도구 및 리액션은 디시전 모델이 판별해서 수행해도 되지 않을까?
 * 모자를 쓴다던지 복장을 바꾼다던지 낚시를 한다던지", "원하는대로 하라하면 랜덤으로해도되고"): GPT-6-Luna said "마녀 모자 눌러쓰고
 * 주사위를 던졌어!" twice and nothing happened. Now the decision (or the words alone) picks, the app does it first, and the AI is
 * told it as a fact; the AI's own line for the same kind is not done twice.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BuddyReactTests {
    private final java.util.function.Function<AppStore, Map.Entry<String, BuddyReact.Decider>> realDeciders = BuddyReact.deciders;
    private final java.util.function.BiFunction<android.content.Context, JSONObject, String> realRunner = BuddyReact.runner;
    private final BuddyTalk.CustomAsk realAsk = BuddyTalk.customAsk;
    private final List<JSONObject> ran = new CopyOnWriteArrayList<>();
    private final List<JSONObject> bodies = new CopyOnWriteArrayList<>();

    @Before public void fakes() {
        BuddyReact.runner = (c, a) -> { ran.add(a); return "dice".equals(a.optString("tool")) ? "4가 나왔어!" : ""; };
    }
    @After public void putBack() { BuddyReact.deciders = realDeciders; BuddyReact.runner = realRunner; BuddyTalk.customAsk = realAsk; }

    private void decides(String wear, double w, String toy, double t, String play, double p) {
        BuddyReact.deciders = store -> Map.entry("Gemini 디시전", body -> {
            bodies.add(body);
            return Jsons.obj("answers", Jsons.obj("wear", Jsons.obj("choice", wear, "confidence", w), "toy", Jsons.obj("choice", toy, "confidence", t), "play", Jsons.obj("choice", play, "confidence", p)));
        });
    }
    private static void settle(java.util.function.BooleanSupplier until) {
        for (int i = 0; i < 300 && !until.getAsBoolean(); i++) {
            try { Thread.sleep(10); } catch (InterruptedException e) { return; }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
        }
    }

    @Test public void theWordsAlonePickPlainAsks() {
        Random r = new Random(7);
        Map<String, JSONObject> a = BuddyReact.local("마녀 모자 쓰고 주사위 던져봐", r);
        assertEquals("마녀 모자", a.get("wear").optJSONArray("items").optString(0));
        assertEquals("dice", a.get("toy").optString("tool"));
        // Misspelled: the die only (the decision reads the hat).
        a = BuddyReact.local("마냥 모자 쓰고 주사위 던져봐.", r);
        assertNull(a.get("wear")); assertEquals("dice", a.get("toy").optString("tool"));
        assertEquals("고양이 귀", BuddyReact.local("고양이 귀 써 봐", r).get("wear").optJSONArray("items").optString(0));
        assertEquals("낚시", BuddyReact.local("낚시 해 봐", r).get("play").optString("play"));
        assertEquals("치우기", BuddyReact.local("주사위 다시 넣어", r).get("toy").optString("toy"));
        assertEquals("기본", BuddyReact.local("옷 다 벗어", r).get("wear").optJSONArray("items").optString(0));
        // Left to 퍼레: picked at random, and said so.
        JSONObject any = BuddyReact.local("아무 옷이나 입어 봐", r).get("wear");
        assertTrue(any.optBoolean("random"));
        assertTrue(BuddyBoard.CLOTHES.containsKey(any.optJSONArray("items").optString(0)));
        JSONObject play = BuddyReact.local("알아서 놀아", r).get("play");
        assertTrue(play.optBoolean("random")); assertTrue(BuddyBoard.PLAYS.containsKey(play.optString("play")));
        JSONObject toy = BuddyReact.local("아무 장난감이나 꺼내 봐", r).get("toy");
        assertTrue(toy.optBoolean("random")); assertFalse("치우기".equals(toy.optString("toy")));
        // Talk is not an ask.
        for (String talk : List.of("오늘 날씨 어때", "마녀 모자 예쁘다", "낚시 좋아해?", "어제 주사위 게임 했어"))
            assertTrue(talk, BuddyReact.local(talk, r).isEmpty());
        assertFalse(BuddyReact.mayAsk("오늘 날씨 어때", ""));
        assertTrue(BuddyReact.mayAsk("마냥 모자 쓰고 주사위 던져봐.", ""));
    }

    @Test public void theRequestOffersEveryThingWithNoneAndRandom() {
        JSONObject body = BuddyReact.request("마냥 모자 쓰고 주사위 던져봐.", "");
        JSONObject q = body.optJSONObject("questions");
        for (String name : List.of("wear", "toy", "play")) {
            JSONObject c = q.optJSONObject(name).optJSONObject("criteria");
            assertTrue(name, c.has("none") && c.has("random"));
            assertTrue(name + " within the API's 255: " + c.length(), c.length() <= 255);
        }
        assertTrue(q.optJSONObject("wear").optJSONObject("criteria").optString("witch").contains("마녀 모자"));
        assertTrue(q.optJSONObject("toy").optJSONObject("criteria").has("roll_dice"));
        assertTrue(q.optJSONObject("toy").optJSONObject("criteria").has("away"));
        assertTrue(q.optJSONObject("play").optJSONObject("criteria").optString("fishing").contains("낚시"));
        assertFalse("the dice is the toy question's", q.optJSONObject("play").optJSONObject("criteria").has("rolldice"));
        // Every wear option is one the page knows.
        for (String k : BuddyReact.WEAR.keySet()) assertTrue(k, BuddyBoard.CLOTHES.containsValue(k));
        // GPT 디시전 takes the same three questions.
        assertEquals(3, dev.jun.gyeot.core.OpenAiDecisions.request(body).optJSONArray("questions").length());
    }

    @Test public void theDecisionPicksAndTheAppDoesItFirst() {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        decides("witch", 0.93, "roll_dice", 0.88, "none", 0.9);
        BuddyReact.Done done = BuddyReact.now(app, app.store(), "마냥 모자 쓰고 주사위 던져봐.", "");
        assertEquals(1, bodies.size());
        assertEquals(2, ran.size());
        assertEquals("마녀 모자", ran.get(0).optJSONArray("items").optString(0));
        assertEquals("dice", ran.get(1).optString("tool"));
        assertTrue(done.line(), done.line().contains("입은 것: 마녀 모자") && done.line().contains("주사위를 굴림: 4가 나왔어!"));
        // An AI's own line of a kind done is not done twice; its other line stays.
        String answer = "마녀 모자 쓰고 굴렸더니 4!\n할일: {\"tool\":\"buddy_outfit\",\"items\":[\"마녀 모자\"]}\n할일: {\"tool\":\"torch\",\"on\":true}";
        String kept = BuddyReact.withoutDone(answer, done);
        assertEquals(1, BuddyPrompt.allActs(kept).size());
        assertEquals("torch", BuddyPrompt.allActs(kept).get(0).optString("tool"));
        assertTrue(kept.startsWith("마녀 모자 쓰고 굴렸더니 4!"));

        // Not sure of the hat: the words alone (no hat there), the die still from the decision.
        ran.clear(); decides("witch", 0.3, "roll_dice", 0.9, "none", 0.9);
        done = BuddyReact.now(app, app.store(), "마냥 모자 쓰고 주사위 던져봐.", "");
        assertEquals(1, ran.size()); assertEquals("dice", ran.get(0).optString("tool"));
        // Left to 퍼레: the decision's random, a real thing of its.
        ran.clear(); decides("none", 0.9, "none", 0.9, "random", 0.8);
        done = BuddyReact.now(app, app.store(), "하고 싶은 거 해 봐", "");
        assertEquals(1, ran.size()); assertTrue(BuddyReact.PLAY.containsKey(BuddyBoard.find(BuddyBoard.PLAYS, ran.get(0).optString("play"))));
        assertTrue(done.line(), done.line().contains("퍼레가 골랐어"));
        // The decision down: the words alone.
        ran.clear(); BuddyReact.deciders = store -> Map.entry("Gemini 디시전", body -> { throw new java.io.IOException("HTTP 500"); });
        BuddyReact.now(app, app.store(), "고양이 귀 써 봐", "");
        assertEquals(1, ran.size()); assertEquals("고양이 귀", ran.get(0).optJSONArray("items").optString(0));
        // Talk: no request at all.
        ran.clear(); bodies.clear(); decides("witch", 0.99, "none", 0.9, "none", 0.9);
        assertFalse(BuddyReact.now(app, app.store(), "오늘 날씨 어때?", "").any());
        assertTrue(bodies.isEmpty()); assertTrue(ran.isEmpty());
    }

    @Test public void severalThingsWrittenAreAllRead() {
        List<JSONObject> two = BuddyPrompt.allActs("좋아!\n할일: {\"tool\":\"buddy_outfit\",\"items\":[\"마녀 모자\"]}\n할일: {\"tool\":\"dice\"}");
        assertEquals(2, two.size());
        assertEquals("buddy_outfit", two.get(0).optString("tool")); assertEquals("dice", two.get(1).optString("tool"));
        assertEquals(1, BuddyPrompt.allActs("켤게!\n할일: {\"tool\":\"torch\",\"on\":true}").size());
        assertTrue(BuddyPrompt.allActs("그냥 얘기").isEmpty());
        assertTrue(BuddyPrompt.allActs("할일: {\"tool\":\"more\"}").isEmpty());
    }

    /** The voice talk with GPT chosen: the decision does the hat and the die before it answers, and it is told so. */
    @Test public void theChosenAiIsToldWhatWasDone() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        AppStore store = app.store();
        BuddyEarTests.connectGpt(store);
        org.robolectric.util.ReflectionHelpers.setField(store.grok, "accountId", "acct");
        ScopedModels.buddy(store).preset(WorkBook.CHATGPT, "gpt-6.1-sol", "low");
        app.getSharedPreferences("buddyTalk", android.content.Context.MODE_PRIVATE).edit().putString("dreamt", java.time.LocalDate.now().toString()).commit();
        decides("witch", 0.93, "roll_dice", 0.88, "none", 0.9);
        List<String> rules = new CopyOnWriteArrayList<>();
        // Writes the hat again besides its words: not put on twice.
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> { rules.add(instructions); return "짜잔, 마녀 모자 쓰고 주사위 굴렸더니 4 나왔어!\n할일: {\"tool\":\"buddy_outfit\",\"items\":[\"마녀 모자\"]}"; };
        List<JSONObject> done = new CopyOnWriteArrayList<>();
        AtomicReference<String> said = new AtomicReference<>();
        BuddyTalk.reply(app, new BuddyTalk.Ask("마냥 모자 쓰고 주사위 던져봐.", List.of(), false, done::add, p -> {}, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertEquals("짜잔, 마녀 모자 쓰고 주사위 굴렸더니 4 나왔어!", said.get());
        assertTrue(rules.get(0), rules.get(0).contains("방금 앱이 퍼레(너)에게 한 일") && rules.get(0).contains("마녀 모자") && rules.get(0).contains("4가 나왔어"));
        assertEquals("the hat and the die, once each", 2, ran.size());
        assertTrue("nothing left for the voice to do: " + done, done.isEmpty());

        // No decision key and a promise of something else, no line: asked once more, quietly, and done.
        ran.clear(); rules.clear(); done.clear(); said.set(null);
        BuddyReact.deciders = s -> null;
        BuddyTalk.customAsk = (st, by, instructions, input, cancel, onText) -> {
            rules.add(instructions);
            return rules.size() == 1 ? "고양이 영상 찾아볼게!" : "찾을게!\n할일: {\"tool\":\"search\",\"query\":\"고양이 영상\"}";
        };
        BuddyTalk.reply(app, new BuddyTalk.Ask("고양이 영상 좀 찾아 줘", List.of(), false, done::add, p -> {}, said::set, why -> said.set("실패: " + why), false, ""));
        settle(() -> said.get() != null);
        assertTrue(said.get(), said.get().startsWith("고양이 영상"));
        assertEquals(2, rules.size()); assertTrue(rules.get(1).contains(BuddyPrompt.DO_IT_NOW));
        assertEquals(1, done.size()); assertEquals("search", done.get(0).optString("tool"));
    }
}
