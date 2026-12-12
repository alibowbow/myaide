package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * GPT 디시전 (core/OpenAiDecisions; 준: "디시전 모델 선택에 gemini에 openai 것도 추가해줘"): the app's decisions, written in Gemini's
 * shape, go to OpenAI's Decisions API in its shape (gpt-6-luna, one input, a questions array of choices with value and
 * description) and OpenAI's answers (an array in question order with name, choice, confidence, probabilities; a refusal with no
 * choice) come back in Gemini's, so VoiceDecision.choice and DecisionPhone.move read them as they read Gemini's: a refusal or a
 * missing answer is unsure, never a guess. The shapes are those OpenAI's reference gives as found by search (this cloud cannot
 * reach developers.openai.com). Also the names the voice judge goes by, and spoken "지피티 디시전". Run by tools/build.py.
 */
public final class DecisionsRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    public static void main(String[] args) throws Exception {
        request();
        answers();
        throughTheReaders();
        names();
        spoken();
        liquid();
        judges();
        pictures();
        heard();
        policy();
        taskTypes();
        external();
        published();
        System.out.println("DecisionsRegression: " + checks + " checks passed");
    }

    private static VoiceDecision.Options options() throws Exception {
        Map<String, String> criteria = new LinkedHashMap<>();
        Map<String, JSONObject> acts = new LinkedHashMap<>();
        criteria.put("ignore", "Not a command to the phone"); acts.put("ignore", new JSONObject().put("act", "ignore"));
        criteria.put("media_next", "Skip to the next song"); acts.put("media_next", new JSONObject().put("act", "do").put("tool", "media").put("action", "next"));
        criteria.put("go_home", "Go to the phone's home screen"); acts.put("go_home", new JSONObject().put("act", "do").put("tool", "phone_key").put("key", "home"));
        return new VoiceDecision.Options(criteria, acts);
    }

    private static void request() throws Exception {
        VoiceDecision.Options o = options();
        JSONObject gemini = VoiceDecision.request("지금: 음악 재생 중\n들은 말: 다음 곡", o);
        JSONObject openai = OpenAiDecisions.request(gemini);
        check(OpenAiDecisions.MODEL.equals(openai.optString("model")) && "gpt-6-luna".equals(openai.optString("model")), "gpt-6-luna, never Gemini's model: " + openai.optString("model"));
        check("지금: 음악 재생 중\n들은 말: 다음 곡".equals(openai.optString("input")), "the input as one text: " + openai.opt("input"));
        JSONArray qs = openai.optJSONArray("questions");
        check(qs != null && qs.length() == 2, "two questions (next and heard), as an array");
        JSONObject q = null, h = null;
        for (int i = 0; i < qs.length(); i++) { JSONObject one = qs.getJSONObject(i); if ("next".equals(one.optString("name"))) q = one; if ("heard".equals(one.optString("name"))) h = one; }
        check(q != null && "choice".equals(q.optString("type")), "named next, a choice");
        check(q.optString("instructions").startsWith("Choose what to do"), "the judge's instructions carried");
        check(h != null && h.optJSONArray("choices").length() == 2 && h.optString("instructions").contains("misheard"), "heard: order or noise, misheard words told");
        JSONArray choices = q.optJSONArray("choices");
        check(choices != null && choices.length() == 3, "every option a choice");
        Set<String> values = new HashSet<>();
        for (int i = 0; i < choices.length(); i++) {
            JSONObject c = choices.getJSONObject(i);
            values.add(c.optString("value"));
            check(o.criteria().get(c.optString("value")).equals(c.optString("description")), "the meaning as description: " + c);
            check(c.length() == 2, "only value and description: " + c);
        }
        check(values.equals(o.criteria().keySet()), "the same option names: " + values);
        check(!openai.has("criteria") && !q.has("criteria"), "no Gemini field left");
        check(new HashSet<>(OpenAiDecisions.questionNames(openai)).equals(Set.of("next", "heard")), "names of both");

        // DecisionPhone's request (the phone controller) converts as well.
        JSONObject screen = new JSONObject().put("app", "설정").put("snapshot_id", "s1").put("elements", new JSONArray()
            .put(new JSONObject().put("id", "e1").put("role", "button").put("text", "디스플레이").put("flags", "click")));
        Map<String, String> phone = DecisionPhone.options(screen, "", false);
        JSONObject p = OpenAiDecisions.request(DecisionPhone.request("다크 모드 켜기", "", List.of(), screen, phone));
        check(p.optString("input").contains("Goal: 다크 모드 켜기") && p.optString("input").contains("디스플레이"), "the goal and the screen in the input");
        check(p.getJSONArray("questions").getJSONObject(0).getJSONArray("choices").length() == phone.size(), "every move a choice");

        // Text parts joined; a string stays; nothing at all is an empty text.
        check("a\nb".equals(OpenAiDecisions.input(new JSONArray().put(new JSONObject().put("type", "text").put("text", "a")).put(new JSONObject().put("type", "text").put("text", "b")))), "parts joined");
        check("x".equals(OpenAiDecisions.input("x")) && "".equals(OpenAiDecisions.input(null)), "a string as it is, null empty");
        check(OpenAiDecisions.request(null).getJSONArray("questions").length() == 0, "no body, no question (and no crash)");
    }

    private static void answers() throws Exception {
        List<String> names = List.of("next");
        JSONObject r = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("type", "choice").put("choice", "media_next").put("confidence", 0.91)
            .put("probabilities", new JSONArray().put(new JSONObject().put("value", "media_next").put("probability", 0.91)).put(new JSONObject().put("value", "ignore").put("probability", 0.09)))))
            .put("usage", new JSONObject().put("input_tokens", 812));
        JSONObject g = OpenAiDecisions.answers(r, names);
        JSONObject next = g.getJSONObject("answers").getJSONObject("next");
        check("media_next".equals(next.optString("choice")) && Math.abs(next.optDouble("confidence") - 0.91) < 1e-9, "choice and confidence in Gemini's shape: " + g);
        check(g.getJSONObject("usage").optInt("input_tokens") == 812, "usage carried");

        // No name: matched by its place in the question order.
        JSONObject unnamed = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("type", "choice").put("choice", "go_home").put("confidence", 0.8)));
        check("go_home".equals(OpenAiDecisions.answers(unnamed, names).getJSONObject("answers").getJSONObject("next").optString("choice")), "an unnamed answer by its place");
        // No confidence: the chosen value's probability.
        JSONObject byProbability = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "ignore")
            .put("probabilities", new JSONArray().put(new JSONObject().put("value", "media_next").put("probability", 0.3)).put(new JSONObject().put("value", "ignore").put("probability", 0.7)))));
        check(Math.abs(OpenAiDecisions.answers(byProbability, names).getJSONObject("answers").getJSONObject("next").optDouble("confidence") - 0.7) < 1e-9, "the chosen value's probability");
        // A share in percent.
        JSONObject percent = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "ignore").put("confidence", 92)));
        check(Math.abs(OpenAiDecisions.answers(percent, names).getJSONObject("answers").getJSONObject("next").optDouble("confidence") - 0.92) < 1e-9, "92 → 0.92");
        // Neither: 0, so the reader takes it as unsure.
        JSONObject bare = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "ignore")));
        check(OpenAiDecisions.answers(bare, names).getJSONObject("answers").getJSONObject("next").optDouble("confidence") == 0, "no share is 0");
        // A refusal has no choice: no answer at all.
        JSONObject refusal = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("type", "refusal")));
        check(!OpenAiDecisions.answers(refusal, names).getJSONObject("answers").has("next"), "a refusal is no answer");
        // Answers keyed by name are read too.
        JSONObject keyed = new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", "go_home").put("confidence", 0.66)));
        check("go_home".equals(OpenAiDecisions.answers(keyed, names).getJSONObject("answers").getJSONObject("next").optString("choice")), "keyed answers");
        check(OpenAiDecisions.answers(null, names).getJSONObject("answers").length() == 0 && OpenAiDecisions.answers(new JSONObject(), null).getJSONObject("answers").length() == 0, "nothing read is no answer");

        // OpenAI's error text.
        check("Incorrect API key provided".equals(OpenAiDecisions.error(new JSONObject().put("error", new JSONObject().put("message", " Incorrect API key provided ").put("type", "invalid_request_error")))), "the error's message");
        check("".equals(OpenAiDecisions.error(new JSONObject())) && "".equals(OpenAiDecisions.error(null)), "no error, no text");
    }

    /** The converted answers through the readers the app already has: the same acts, the same unsure. */
    private static void throughTheReaders() throws Exception {
        VoiceDecision.Options o = options();
        List<String> names = List.of("next");
        VoiceDecision.Choice sure = VoiceDecision.choice(OpenAiDecisions.answers(new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("type", "choice").put("choice", "media_next").put("confidence", 0.93))), names), o);
        check(!sure.unsure() && "media".equals(sure.act().optString("tool")) && "next".equals(sure.act().optString("action")), "a sure choice is its act: " + sure);
        VoiceDecision.Choice low = VoiceDecision.choice(OpenAiDecisions.answers(new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "go_home").put("confidence", 0.4))), names), o);
        check(low.unsure() && "ignore".equals(low.act().optString("act")), "below 0.55 nothing is done");
        VoiceDecision.Choice refused = VoiceDecision.choice(OpenAiDecisions.answers(new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("type", "refusal"))), names), o);
        check(refused.unsure() && refused.option().isEmpty(), "a refusal goes to the free AI, unsure");
        VoiceDecision.Choice stranger = VoiceDecision.choice(OpenAiDecisions.answers(new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "call_mom").put("confidence", 0.99))), names), o);
        check(stranger.unsure(), "a value not offered is never done");

        // DecisionPhone reads the converted answer as Gemini's.
        JSONObject screen = new JSONObject().put("app", "설정").put("snapshot_id", "s1").put("elements", new JSONArray()
            .put(new JSONObject().put("id", "e1").put("role", "button").put("text", "디스플레이").put("flags", "click")));
        Map<String, String> phone = DecisionPhone.options(screen, "", false);
        DecisionPhone.Move m = DecisionPhone.move(OpenAiDecisions.answers(new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "tap_e1").put("confidence", 0.88))), names), screen, "", phone, "다크 모드");
        check(!m.finished() && "tap".equals(m.action().optString("action")) && "e1".equals(m.action().optString("element")), "a tap move: " + m);
    }

    private static void names() throws Exception {
        check(OpenAiDecisions.isDecision(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID) && OpenAiDecisions.isDecision(WorkBook.GEMINI, DecisionPhone.MODEL), "both judges");
        // A choice saved under ChatGPT before the two AIs were apart (0.4.770) is still the judge until it is moved.
        check(OpenAiDecisions.isDecision(WorkBook.CHATGPT, OpenAiDecisions.MODEL_ID), "the 0.4.770 choice");
        check(!OpenAiDecisions.isDecision(WorkBook.GEMINI, OpenAiDecisions.MODEL_ID) && !OpenAiDecisions.isDecision(WorkBook.CHATGPT, "gpt-6-luna") && !OpenAiDecisions.isDecision(WorkBook.CHATGPT, DecisionPhone.MODEL), "a chat model is no judge, nor a judge under another AI");
        // The app's id is no chat model's: the GPT model lists never retire or rename it.
        check(!ModelIds.gptOld(OpenAiDecisions.MODEL_ID) && OpenAiDecisions.MODEL_ID.equals(ModelIds.current(WorkBook.CHATGPT, OpenAiDecisions.MODEL_ID)), "kept as it is");
        check(OpenAiDecisions.keyShape("sk-proj-abcdefghijklmnopqrstuvwxyz0123") && OpenAiDecisions.keyShape("  sk-abcdefghijklmnopqrst  "), "keys as typed");
        check(!OpenAiDecisions.keyShape("sk-short") && !OpenAiDecisions.keyShape("AIzaSyabcdefghijklmnopqrstuvwxyz") && !OpenAiDecisions.keyShape("sk-abc defghijklmnopqrstuvwx") && !OpenAiDecisions.keyShape(null), "not a key");
        check("sk-…wxyz".equals(OpenAiDecisions.masked("sk-proj-abcdefghijklmnopqrstuvwxyz")) && "저장됨".equals(OpenAiDecisions.masked("sk-1")), "only the last four shown");
        check(OpenAiDecisions.ENDPOINT.equals("https://api.openai.com/v1/decisions"), "OpenAI's endpoint, nothing else");
    }

    /** "지피티 디시전으로 바꿔 줘": GPT 디시전, not Gemini's; a bare "디시전으로" names both and asks which. */
    private static void spoken() {
        SpokenModels.Offer gemini = new SpokenModels.Offer(WorkBook.GEMINI, DecisionPhone.MODEL, "Gemini 디시전", List.of()),
            gpt = new SpokenModels.Offer(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID, OpenAiDecisions.LABEL, List.of()),
            terra = new SpokenModels.Offer(WorkBook.CHATGPT, "gpt-6.1-terra", "GPT-6.1 Terra", List.of());
        List<SpokenModels.Offer> offers = List.of(terra, gemini, gpt);
        for (String said : new String[]{"지피티 디시전으로 바꿔 줘", "GPT 디시전으로 바꿔줘", "모델을 gpt decision으로 바꿔 줘", "오픈에이아이 디시전으로 바꿔 줘"}) {
            SpokenModels.Result r = SpokenModels.match(said, offers, terra);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == gpt, said + " → " + r.kind() + " " + (r.offer() == null ? "" : r.offer().label()));
        }
        for (String said : new String[]{"제미나이 디시전으로 바꿔 줘", "모델을 재민이 디시전으로 바꿔줘"}) {
            SpokenModels.Result r = SpokenModels.match(said, offers, terra);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == gemini, said + " → " + r.kind() + " " + (r.offer() == null ? "" : r.offer().label()));
        }
        SpokenModels.Result both = SpokenModels.match("디시전으로 바꿔 줘", offers, terra);
        check(both.kind() != SpokenModels.Kind.CHANGED, "디시전 alone names two: not changed by itself → " + both.kind());
        // Liquid 디시전 by name (리퀴드 is read as liquid), never by 디시전 alone.
        SpokenModels.Offer liquid = new SpokenModels.Offer(DecisionModels.LIQUID, LiquidDecisions.MODEL_ID, LiquidDecisions.LABEL, List.of());
        List<SpokenModels.Offer> three = List.of(terra, gemini, gpt, liquid);
        for (String said : new String[]{"리퀴드 디시전으로 바꿔 줘", "Liquid 디시전으로 바꿔줘", "모델 리퀴드로 바꿔 줘"}) {
            SpokenModels.Result r = SpokenModels.match(said, three, terra);
            check(r.kind() == SpokenModels.Kind.CHANGED && r.offer() == liquid, said + " → " + r.kind() + " " + (r.offer() == null ? "" : r.offer().label()));
        }
        check(SpokenModels.match("지피티 디시전으로 바꿔 줘", three, liquid).offer() == gpt, "from Liquid back to GPT 디시전");
        check(SpokenModels.match("디시전으로 바꿔 줘", three, terra).kind() != SpokenModels.Kind.CHANGED, "디시전 alone names three");
    }

    /**
     * Liquid 디시전 (core/LiquidDecisions; 준: "Liquid ai의 디시전 모델 d1.3-ultra를 추가해줘"): the app's Gemini-shaped body is
     * Liquid's System One body (model d1.3-ultra, the input as the state, the same questions with their criteria), and Liquid's
     * answers keyed by name (a choice, its confidence or its probability) are read by the same readers. Shapes as Liquid's docs
     * give them by search (this cloud cannot reach docs.liquid.ai or api.liquid.ai).
     */
    private static void liquid() throws Exception {
        JSONObject gemini = VoiceDecision.request("지금 재생: 한로로 · 입춘\n들은 말: 다음 곡", options());
        JSONObject body = LiquidDecisions.request(gemini);
        check(LiquidDecisions.MODEL.equals(body.optString("model")) && "d1.3-ultra".equals(body.optString("model")), "the model is d1.3-ultra");
        check(LiquidDecisions.ENDPOINT.equals("https://api.liquid.ai/decisions/v1/systemone"), "Liquid's System One endpoint");
        check(body.optString("state").contains("들은 말: 다음 곡") && !body.has("input"), "the input is the state: " + body);
        JSONObject next = body.optJSONObject("questions").optJSONObject("next");
        check(next != null && "choice".equals(next.optString("type")) && next.optJSONObject("criteria").has("media_next") && next.optJSONObject("criteria").has("ignore"), "the same choice question with its criteria");
        check(!next.optString("instructions").isEmpty(), "its instructions kept");
        check(LiquidDecisions.request(null).optString("state").isEmpty() && LiquidDecisions.request(null).optJSONObject("questions").length() == 0, "nothing asked, an empty body");

        VoiceDecision.Options o = options();
        // Keyed by name with a confidence, as Liquid's docs show (a score answer: score, confidence, probabilities map).
        JSONObject keyed = new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("type", "choice").put("choice", "media_next").put("confidence", 0.97)
            .put("probabilities", new JSONObject().put("media_next", 0.97).put("ignore", 0.02).put("go_home", 0.01))));
        VoiceDecision.Choice sure = VoiceDecision.choice(LiquidDecisions.answers(keyed), o);
        check(!sure.unsure() && "media".equals(sure.act().optString("tool")) && "next".equals(sure.act().optString("action")), "a sure Liquid choice is its act: " + sure);
        // No confidence: the chosen value's probability (a map, or a list of {value, probability}).
        JSONObject mapOnly = new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", "go_home").put("probabilities", new JSONObject().put("go_home", 0.81))));
        check(Math.abs(LiquidDecisions.answers(mapOnly).optJSONObject("answers").optJSONObject("next").optDouble("confidence") - 0.81) < 1e-9, "the chosen value's probability (map)");
        JSONObject listOnly = new JSONObject().put("answers", new JSONArray().put(new JSONObject().put("name", "next").put("choice", "go_home")
            .put("probabilities", new JSONArray().put(new JSONObject().put("value", "go_home").put("probability", 0.6)))));
        check(Math.abs(LiquidDecisions.answers(listOnly).optJSONObject("answers").optJSONObject("next").optDouble("confidence") - 0.6) < 1e-9, "the chosen value's probability (list)");
        JSONObject low = new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", "go_home").put("confidence", 0.3)));
        check(VoiceDecision.choice(LiquidDecisions.answers(low), o).unsure(), "below 0.55 nothing is done");
        JSONObject none = new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("type", "choice")));
        check(VoiceDecision.choice(LiquidDecisions.answers(none), o).unsure(), "no choice is unsure, never a guess");
        check(VoiceDecision.choice(LiquidDecisions.answers(new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", "call_mom").put("confidence", 0.99)))), o).unsure(), "a value not offered is never done");
        check(LiquidDecisions.answers(null).optJSONObject("answers").length() == 0, "no answer, nothing");
        // The phone steps read it as Gemini's too.
        JSONObject screen = new JSONObject().put("app", "설정").put("snapshot_id", "s1").put("elements", new JSONArray()
            .put(new JSONObject().put("id", "e1").put("role", "button").put("text", "디스플레이").put("flags", "click")));
        Map<String, String> phone = DecisionPhone.options(screen, "", false);
        DecisionPhone.Move m = DecisionPhone.move(LiquidDecisions.answers(new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", "tap_e1").put("confidence", 0.9)))), screen, "", phone, "다크 모드");
        check(!m.finished() && "tap".equals(m.action().optString("action")) && "e1".equals(m.action().optString("element")), "a Liquid tap move: " + m);

        check("Invalid API key".equals(LiquidDecisions.error(new JSONObject().put("error", new JSONObject().put("message", " Invalid API key ")))), "error message");
        check("Not authenticated".equals(LiquidDecisions.error(new JSONObject().put("detail", "Not authenticated"))), "a detail");
        check("".equals(LiquidDecisions.error(null)) && "".equals(LiquidDecisions.error(new JSONObject())), "no error");
        check(LiquidDecisions.keyShape("liquid_abcdefghijklmnop") && !LiquidDecisions.keyShape("liquid_ab cd efghijklmnop") && !LiquidDecisions.keyShape("short"), "a key's shape");
        check("liquid_…mnop".equals(LiquidDecisions.masked("liquid_abcdefghijklmnop")) && !LiquidDecisions.masked("liquid_abcdefghijklmnop").contains("abcdefgh"), "masked");

        // 폰 조작 디시전: Liquid only when picked, never AUTO's; without its key, Gemini 디시전 with a Gemini key, else off.
        check(DecisionChoice.resolve(DecisionChoice.LIQUID, "", true, true, false, true).liquid(), "picked with its key");
        DecisionChoice.Resolved noKey = DecisionChoice.resolve(DecisionChoice.LIQUID, "", true, false, false, false);
        check(DecisionChoice.GEMINI.equals(noKey.id()) && noKey.why().contains("Liquid"), "no Liquid key: Gemini 디시전, said");
        check(!DecisionChoice.resolve(DecisionChoice.LIQUID, "", false, false, false, false).on(), "no key at all: off");
        for (String voice : new String[]{"", DecisionChoice.VOICE_GEMINI, DecisionChoice.VOICE_GPT, DecisionChoice.VOICE_GROK})
            check(!DecisionChoice.resolve(DecisionChoice.AUTO, voice, true, true, true, true).liquid(), "AUTO never takes the paid Liquid key · " + voice);
        check(java.util.Arrays.asList(DecisionChoice.IDS).contains(DecisionChoice.LIQUID) && "Liquid 디시전".equals(DecisionChoice.label(DecisionChoice.LIQUID)), "in the 폰 조작 디시전 list");
        check(DecisionChoice.about(DecisionChoice.LIQUID).contains("d1.3-ultra"), "what it is");
    }

    /** 음성조작's 디시전 card (core/DecisionModels; 준: "디시전끼리 모아줘"): the judges together, in order, by id (OpenRouter 디시전 the fourth, 2026-12-08). */
    private static void judges() {
        check(DecisionModels.ALL.size() == 5, "four providers and adaptive routing");
        check(DecisionModels.ALL.get(4).name().equals("OpenRouter 디시전") && DecisionModels.judge(OpenRouterDecisions.MODEL_ID), "OpenRouter 디시전 last, known by id");
        check(DecisionModels.of(DecisionModels.OPENROUTER, OpenRouterDecisions.MODEL_ID).key().equals(DecisionChoice.OPENROUTER), "said \"오픈라우터 디시전\": its key");
        // 폰 조작 디시전: OpenRouter only when picked, never AUTO's; without its key and model, Gemini's with a Gemini key, else off.
        check(DecisionChoice.resolve(DecisionChoice.OPENROUTER, "", true, false, false, false, true).openrouter(), "picked with its model: OpenRouter");
        check(DecisionChoice.GEMINI.equals(DecisionChoice.resolve(DecisionChoice.OPENROUTER, "", true, false, false, false, false).id()), "no model: Gemini with a Gemini key");
        check(!DecisionChoice.resolve(DecisionChoice.OPENROUTER, "", false, false, false, false, false).on(), "nothing: off");
        check(!DecisionChoice.resolve(DecisionChoice.AUTO, "", false, false, false, false, true).openrouter(), "AUTO never picks OpenRouter (a paid key)");
        check(java.util.Arrays.asList(DecisionChoice.IDS).contains(DecisionChoice.OPENROUTER), "in 폰 조작 디시전's list");
        check(DecisionModels.ALL.get(1).name().equals("Gemini 디시전") && DecisionModels.ALL.get(2).name().equals("GPT 디시전") && DecisionModels.ALL.get(3).name().equals("Liquid 디시전"), "Gemini, GPT, Liquid");
        check(DecisionModels.judge(DecisionPhone.MODEL) && DecisionModels.judge(OpenAiDecisions.MODEL_ID) && DecisionModels.judge(LiquidDecisions.MODEL_ID) && !DecisionModels.judge("gpt-6-luna"), "judges are known by id");
        check(DecisionModels.of(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID).name().equals("GPT 디시전") && DecisionModels.of(WorkBook.CHATGPT, "gpt-6.1-sol") == null, "of");
        // The judge is kept apart from the AI (준: "음성조작은 디시전을 메인으로 하고 디시전은 다른 모델이랑 같이 두지마").
        check(DecisionModels.byKey(DecisionChoice.GPT).name().equals("GPT 디시전") && DecisionModels.byKey("x") == null, "by key");
        check(DecisionModels.NONE.equals(DecisionModels.key("")) && DecisionModels.NONE.equals(DecisionModels.key("gpt-6.1-sol")) && DecisionChoice.LIQUID.equals(DecisionModels.key(DecisionChoice.LIQUID)), "a stored key or none");
        check(DecisionChoice.GPT.equals(DecisionModels.inEffect(DecisionChoice.GPT, j -> true)), "the judge chosen, with its key");
        check(DecisionModels.NONE.equals(DecisionModels.inEffect(DecisionChoice.GPT, j -> false)), "its key gone: the AI judges");
        check(DecisionModels.NONE.equals(DecisionModels.inEffect(DecisionModels.NONE, j -> true)), "no judge chosen");
        // 0.4.797's selections, moved once: a judge as the model, Liquid beside it, an LLM as the model.
        DecisionModels.Split gem = DecisionModels.split(WorkBook.GEMINI, DecisionPhone.MODEL, "");
        check(DecisionChoice.GEMINI.equals(gem.judge()) && gem.auto(), "Gemini 디시전 as the model: the judge, AI 자동");
        DecisionModels.Split gpt = DecisionModels.split(WorkBook.OPENAI, OpenAiDecisions.MODEL_ID, "");
        check(DecisionChoice.GPT.equals(gpt.judge()) && gpt.auto(), "GPT 디시전 as the model");
        DecisionModels.Split liq = DecisionModels.split(WorkBook.NIM, "nvidia/nemotron-ultra", DecisionChoice.LIQUID);
        check(DecisionChoice.LIQUID.equals(liq.judge()) && liq.auto(), "Liquid beside the model");
        DecisionModels.Split llm = DecisionModels.split(WorkBook.GROQ, "openai/gpt-oss-20b", "");
        check(DecisionModels.NONE.equals(llm.judge()) && !llm.auto(), "an LLM chosen stays the AI that judges");
    }

    /**
     * The screen as a picture for the judges (core/DecisionPicture; 준, 2026-12-08: "Gpt나 제미나이 디시전은 멀티모달이 가능하지
     * 않나 / 능력을 제한할 필요 없을듯"): one more part of the app's Gemini-shaped input, written each judge's way (OpenAI: a user
     * message of input_text and input_image with a data: URL; Liquid: its images list); a body refused with a picture is asked
     * again at once without it and that judge gets none again.
     */
    private static void pictures() throws Exception {
        DecisionPicture.forget();
        VoiceDecision.Options o = options();
        JSONObject gemini = VoiceDecision.request("들은 말: 저거 눌러 줘", o, "QUJD");
        JSONArray input = gemini.getJSONArray("input");
        check(input.length() == 2 && "text".equals(input.getJSONObject(0).optString("type")), "the words first");
        JSONObject image = input.getJSONObject(1);
        check("image".equals(image.optString("type")) && "QUJD".equals(image.optString("data")) && "image/jpeg".equals(image.optString("mime_type")), "Gemini's image part: " + image);
        check(DecisionPicture.has(gemini) && !DecisionPicture.has(VoiceDecision.request("x", o)) && !DecisionPicture.has(VoiceDecision.request("x", o, "")), "a picture only when there is one");
        JSONObject openai = OpenAiDecisions.request(gemini);
        JSONArray messages = openai.getJSONArray("input");
        JSONObject message = messages.getJSONObject(0);
        check(messages.length() == 1 && "user".equals(message.optString("role")), "one user message");
        JSONArray content = message.getJSONArray("content");
        check("input_text".equals(content.getJSONObject(0).optString("type")) && content.getJSONObject(0).optString("text").equals("들은 말: 저거 눌러 줘"), "its text part: " + content);
        check("input_image".equals(content.getJSONObject(1).optString("type")) && "data:image/jpeg;base64,QUJD".equals(content.getJSONObject(1).optString("image_url")), "its image part, a data URL: " + content);
        check(OpenAiDecisions.request(VoiceDecision.request("x", o)).opt("input") instanceof String, "no picture: the input stays one string");
        JSONObject liquid = LiquidDecisions.request(gemini);
        check("들은 말: 저거 눌러 줘".equals(liquid.optString("state")), "Liquid's state is the words only: " + liquid.optString("state"));
        check(liquid.getJSONArray("images").length() == 1 && "data:image/jpeg;base64,QUJD".equals(liquid.getJSONArray("images").getString(0)), "Liquid's images list");
        check(!LiquidDecisions.request(VoiceDecision.request("x", o)).has("images"), "no picture, no images list");
        // The phone steps carry it too.
        JSONObject screen = new JSONObject().put("app", "설정").put("snapshot_id", "s1").put("elements", new JSONArray()
            .put(new JSONObject().put("id", "e1").put("role", "button").put("text", "디스플레이").put("flags", "click")));
        JSONObject step = DecisionPhone.request("다크 모드 켜기", "", List.of(), screen, DecisionPhone.options(screen, "", false), "QUJD");
        check(DecisionPicture.has(step) && DecisionPicture.pictures(step).equals(List.of("QUJD")), "a phone step's picture");
        check(!DecisionPicture.has(DecisionPicture.without(step)) && DecisionPicture.has(step), "without: a copy, the body kept");
        // A body refused with a picture: once more without it, the answer says so, and that judge gets none again.
        List<JSONObject> sent = new ArrayList<>();
        JSONObject answer = DecisionPicture.send("t1", gemini, body -> {
            sent.add(body);
            if (DecisionPicture.has(body)) throw new DecisionPicture.Refused(400, "HTTP 400 (bad image)");
            return new JSONObject().put("answers", new JSONObject());
        });
        check(sent.size() == 2 && DecisionPicture.has(sent.get(0)) && !DecisionPicture.has(sent.get(1)), "refused with a picture: asked again without");
        check(answer.optString(DecisionPicture.REFUSED_KEY).contains("bad image") && DecisionPicture.refusedBy("t1"), "the refusal noted");
        sent.clear();
        DecisionPicture.send("t1", gemini, body -> { sent.add(body); return new JSONObject(); });
        check(sent.size() == 1 && !DecisionPicture.has(sent.get(0)), "that judge gets no picture again");
        sent.clear();
        DecisionPicture.send("t2", gemini, body -> { sent.add(body); return new JSONObject(); });
        check(sent.size() == 1 && DecisionPicture.has(sent.get(0)), "another judge still gets it");
        boolean thrown = false;
        try { DecisionPicture.send("t3", gemini, body -> { throw new DecisionPicture.Refused(401, "HTTP 401"); }); } catch (DecisionPicture.Refused key) { thrown = key.status == 401; }
        check(thrown && !DecisionPicture.refusedBy("t3"), "a key's refusal is not the picture's: thrown, no retry");
        thrown = false;
        try { DecisionPicture.send("t4", VoiceDecision.request("x", o), body -> { throw new DecisionPicture.Refused(400, "HTTP 400"); }); } catch (DecisionPicture.Refused bad) { thrown = true; }
        check(thrown && !DecisionPicture.refusedBy("t4"), "a body with no picture refused: thrown");
        check(DecisionPicture.refusedShape(413) && DecisionPicture.refusedShape(422) && !DecisionPicture.refusedShape(429) && !DecisionPicture.refusedShape(500), "the statuses that may be the picture");
        DecisionPicture.forget();
    }

    /**
     * The heard question (VoiceDecision.choice; 2026-12-08: "이더리움 차트 보여줘" 51% and 48% for two choices that both do it, thrown
     * away to an LLM): an order heard for sure takes a choice from SPLIT, a noise heard for sure is a sure ignore, the two
     * disagreeing is unsure, and an answer without it reads as before.
     */
    private static void heard() throws Exception {
        VoiceDecision.Options o = options();
        java.util.function.BiFunction<Object[], Object[], JSONObject> two = (next, heard) -> {
            try {
                JSONObject a = new JSONObject().put("next", new JSONObject().put("choice", next[0]).put("confidence", next[1]));
                if (heard != null) a.put("heard", new JSONObject().put("choice", heard[0]).put("confidence", heard[1]));
                return new JSONObject().put("answers", a);
            } catch (Exception never) { throw new IllegalStateException(never); }
        };
        VoiceDecision.Choice split = VoiceDecision.choice(two.apply(new Object[]{"go_home", 0.48}, new Object[]{"order", 0.9}), o);
        check(!split.unsure() && "home".equals(split.act().optString("key")), "an order for sure takes a 48% choice: " + split);
        check("go_home 48% · 명령 90%".equals(VoiceDecision.log(split)), "the log says both: " + VoiceDecision.log(split));
        check(VoiceDecision.choice(two.apply(new Object[]{"go_home", 0.30}, new Object[]{"order", 0.9}), o).unsure(), "below SPLIT: unsure");
        check(VoiceDecision.choice(two.apply(new Object[]{"go_home", 0.48}, new Object[]{"order", 0.5}), o).unsure(), "an order not sure: unsure");
        check(VoiceDecision.choice(two.apply(new Object[]{"go_home", 0.9}, new Object[]{"noise", 0.8}), o).unsure(), "a sure act heard as noise: the two disagree, unsure");
        VoiceDecision.Choice noise = VoiceDecision.choice(two.apply(new Object[]{"ignore", 0.4}, new Object[]{"noise", 0.9}), o);
        check(!noise.unsure() && "ignore".equals(noise.act().optString("act")), "noise for sure is a sure ignore: " + noise);
        VoiceDecision.Choice noiseAct = VoiceDecision.choice(two.apply(new Object[]{"media_next", 0.4}, new Object[]{"noise", 0.9}), o);
        check(!noiseAct.unsure() && "ignore".equals(noiseAct.act().optString("act")), "noise for sure over a doubtful act: nothing done");
        check(VoiceDecision.choice(two.apply(new Object[]{"ignore", 0.8}, new Object[]{"order", 0.9}), o).unsure(), "ignore against a sure order: unsure");
        check(VoiceDecision.choice(two.apply(new Object[]{"ignore", 0.45}, new Object[]{"order", 0.9}), o).unsure(), "an order with ignore on top: unsure, never done");
        check(VoiceDecision.choice(two.apply(new Object[]{"call_mom", 0.9}, new Object[]{"order", 0.9}), o).unsure(), "a value not offered is never done");
        check(VoiceDecision.choice(two.apply(new Object[]{"go_home", 0.48}, null), o).unsure() && !VoiceDecision.choice(two.apply(new Object[]{"go_home", 0.7}, null), o).unsure(), "no heard answer: as before");
        // OpenAI's answers list and Liquid's keyed answers carry both.
        JSONObject listed = new JSONObject().put("answers", new JSONArray()
            .put(new JSONObject().put("name", "next").put("choice", "go_home").put("confidence", 0.5))
            .put(new JSONObject().put("name", "heard").put("choice", "order").put("confidence", 0.92)));
        check(!VoiceDecision.choice(OpenAiDecisions.answers(listed, List.of("next", "heard")), o).unsure(), "OpenAI's two answers read");
        JSONObject keyed = new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", "go_home").put("confidence", 0.5))
            .put("heard", new JSONObject().put("choice", "order").put("confidence", 0.92)));
        check(!VoiceDecision.choice(LiquidDecisions.answers(keyed), o).unsure(), "Liquid's two answers read");
        // The screen's buttons keep their room under many apps.
        List<VoiceDecision.App> many = new ArrayList<>();
        for (int i = 0; i < 300; i++) many.add(new VoiceDecision.App("앱" + i, "p" + i));
        JSONArray elements = new JSONArray();
        for (int i = 0; i < 80; i++) elements.put(new JSONObject().put("id", "e" + i).put("text", "버튼" + i).put("flags", "click"));
        VoiceDecision.Options wide = VoiceDecision.options("버튼3 눌러 줘", many, new JSONObject().put("snapshot_id", "s").put("elements", elements), List.of());
        long taps = wide.criteria().keySet().stream().filter(k -> k.startsWith("tap_")).count(), apps = wide.criteria().keySet().stream().filter(k -> k.startsWith("open_")).count();
        check(taps == VoiceDecision.TAPS && apps > 45 && wide.criteria().size() <= DecisionPhone.OPTIONS, "taps " + taps + ", apps " + apps + ", all " + wide.criteria().size());
    }

    /**
     * DecisionPolicy (준, 2026-12-09 2차 고도화 P1-8): one model's 80% is not another's. Its share is read through its calibration
     * for the task, and the next step follows from that, the task's risk and what is left: execute, another model, the screen once
     * more, the caller's language model, or the user. Never raised by a record, never done on a model's word when high-risk.
     */
    private static void policy() {
        var none = (ModelIntelligenceProfile.Calibration) null;
        // Its record says its sure answers (bin 4) are right 1 time in 5: 0.93 reads as (1+1)/(5+2).
        var poor = new ModelIntelligenceProfile.Calibration(new int[] {0, 0, 0, 0, 1}, new int[] {0, 0, 0, 0, 5});
        var good = new ModelIntelligenceProfile.Calibration(new int[] {0, 0, 0, 0, 19}, new int[] {0, 0, 0, 0, 20});
        String R = DecisionTaskTypes.ROUTINE, H = DecisionTaskTypes.HIGH;
        check(DecisionPolicy.next(.93, none, R, false, false, false).next() == DecisionPolicy.Next.EXECUTE, "no record: its word at 0.55");
        check(DecisionPolicy.next(.93, good, R, false, false, false).next() == DecisionPolicy.Next.EXECUTE, "a record that holds: execute");
        check(DecisionPolicy.next(.93, good, R, false, false, false).calibrated() <= .93, "a record never raises a share");
        check(DecisionPolicy.next(.93, poor, R, true, true, false).next() == DecisionPolicy.Next.OTHER_MODEL, "claimed, not backed, another left: another model");
        check(DecisionPolicy.next(.93, poor, R, false, true, false).next() == DecisionPolicy.Next.REOBSERVE, "none left, a screen: look again");
        check(DecisionPolicy.next(.93, poor, R, false, true, true).next() == DecisionPolicy.Next.LLM, "looked again already: the language model");
        check(DecisionPolicy.next(.93, poor, R, false, false, false).next() == DecisionPolicy.Next.LLM, "not a screen: the language model");
        check(DecisionPolicy.next(.93, poor, H, false, false, false).next() == DecisionPolicy.Next.ASK_USER, "high-risk not backed: the user");
        check(DecisionPolicy.next(.7, none, H, true, false, false).next() == DecisionPolicy.Next.ASK_USER, "high-risk at 0.7 (needs 0.8): the user");
        check(DecisionPolicy.next(.85, none, H, false, false, false).next() == DecisionPolicy.Next.EXECUTE, "high-risk at 0.85: execute");
        check(DecisionPolicy.next(.45, none, R, true, true, false).next() == DecisionPolicy.Next.REOBSERVE, "a screen step close under: look again");
        check(DecisionPolicy.next(.2, none, R, true, true, false).next() == DecisionPolicy.Next.LLM, "far under: no second look");
        check(DecisionPolicy.next(.45, none, H, true, true, false).next() == DecisionPolicy.Next.ASK_USER, "a high-risk screen step is never looked at for a yes");
        check(DecisionPolicy.next(Double.NaN, none, R, true, true, false).next() == DecisionPolicy.Next.EXECUTE, "no share: the caller's rules as before");
        check(DecisionPolicy.threshold(R) == DecisionPhone.CONFIDENT && DecisionPolicy.threshold(H) == DecisionPolicy.HIGH_RISK, "thresholds");
        check("other_model".equals(DecisionPolicy.next(.93, poor, R, true, true, false).key()), "its key for the trace");
    }

    /** DecisionTaskTypes: each task's deadline, risk and usual size; an unknown type still has them (extensible). */
    private static void taskTypes() {
        check(DecisionTaskTypes.known().size() >= 18, "the eighteen named task types: " + DecisionTaskTypes.known().size());
        for (String t : java.util.List.of("voice_intent", "app_selection", "native_action", "phone_ui_action", "phone_visual_understanding",
                "browser_navigation", "browser_action", "tool_selection", "model_selection", "task_verification", "error_recovery",
                "security_classification", "prompt_injection_detection", "news_classification", "financial_classification",
                "information_extraction", "long_context_decision", "code_decision"))
            check(DecisionTaskTypes.known().contains(t), "named: " + t);
        check(DecisionTaskTypes.of("voice_intent").deadlineMs() < DecisionTaskTypes.of("phone_ui_action").deadlineMs(), "a voice command is quicker than a screen step");
        check(DecisionTaskTypes.of("long_context_decision").deadlineMs() > DecisionTaskTypes.of("phone_ui_action").deadlineMs(), "a long read has longer");
        check(DecisionTaskTypes.HIGH.equals(DecisionTaskTypes.of("security_classification").risk()), "security is high-risk");
        check(DecisionTaskTypes.HIGH.equals(DecisionTaskTypes.of("prompt_injection_detection").risk()), "injection is high-risk");
        check(DecisionTaskTypes.of("phone_ui_action").screen() && !DecisionTaskTypes.of("news_classification").screen(), "screen tasks");
        var unknown = DecisionTaskTypes.of("a_task_named_later");
        check(unknown.deadlineMs() > 0 && DecisionTaskTypes.ROUTINE.equals(unknown.risk()), "an unknown task gets defaults: " + unknown);
        var ctx = DecisionTaskContext.typical("phone_ui_action", 3500, 1, 1, "");
        check(ctx.requiredModalities().contains("image") && ctx.contextLength() >= 3500 + 4096, "a usual screen step's size, with its picture: " + ctx.contextLength());
    }

    private static ModelIntelligenceProfile profile(String id, Map<String, Double> indices, Map<String, ModelIntelligenceProfile.Measure> scores) {
        var e = new ModelIntelligenceProfile.Endpoint("openrouter", id, id, java.util.Set.of("text", "image"), java.util.Set.of("choice"),
                1_000_000, Map.of(), true, -1, Double.POSITIVE_INFINITY, "connected", 0);
        return new ModelIntelligenceProfile(id, id, id, java.util.List.of(e), java.util.Set.of("text", "image"), java.util.Set.of("choice"),
                1_000_000, scores, Map.of(), Map.of(), Map.of(), Map.of(), -1, "connected", java.util.Set.of(), 0,
                indices.getOrDefault(DecisionTaskTypes.DECISION_INDEX, Double.NaN), indices);
    }

    private static String first(String task, java.util.List<ModelIntelligenceProfile> profiles) {
        var routes = AdaptiveDecisionRouter.rank(DecisionTaskContext.typical(task, 0, 0, Double.POSITIVE_INFINITY, ""),
                profiles, DecisionRegistry.AUTO, "", "", false, 0);
        return routes.isEmpty() ? "" : routes.get(0).model().canonicalId();
    }

    /**
     * 준 (2026-12-09, "브라우저 작업을 잘하는 모델들이 있잖아, 벤치에서"): the published index that speaks for a task orders the models
     * this phone has not measured for it (cyber for security, the decision index where nothing closer is published), and what this
     * phone measured for the task always comes before any index.
     */
    private static void external() {
        check(DecisionTaskTypes.external("security_classification").get(0).equals("cyber_index"), "security: the cyber index first");
        check(DecisionTaskTypes.external("financial_classification").get(0).equals("finance_and_accounting_index"), "finance: its index first");
        for (String t : DecisionTaskTypes.known())
            check(DecisionTaskTypes.external(t).get(DecisionTaskTypes.external(t).size() - 1).equals(DecisionTaskTypes.DECISION_INDEX),
                    "every task ends with the decision index: " + t);
        check(DecisionTaskTypes.external("a_task_named_later").equals(java.util.List.of(DecisionTaskTypes.DECISION_INDEX)), "a new task: the decision index");
        Map<String, ModelIntelligenceProfile.Measure> none = Map.of();
        var a = profile("t/a", Map.of("decision_index", 70d), none);
        var b = profile("t/b", Map.of("decision_index", 60d), none);
        var c = profile("t/c", Map.of("decision_index", 50d, "cyber_index", 90d), none);
        var d = profile("t/d", Map.of("decision_index", 80d, "cyber_index", 40d), none);
        var all = java.util.List.of(a, b, c, d);
        check(c.externalFor("security_classification").equals("cyber_index") && a.externalFor("security_classification").equals("decision_index"),
                "each model's closest published index");
        check("t/d".equals(first("browser_action", all)), "a web step (no web index published): the decision index: " + first("browser_action", all));
        var route = AdaptiveDecisionRouter.rank(DecisionTaskContext.typical("security_classification", 0, 0, Double.POSITIVE_INFINITY, ""),
                all, DecisionRegistry.AUTO, "", "", false, 0);
        check(route.isEmpty(), "security is high-risk: no route without this phone's verified trials, whatever the index");
        // All four verified alike on security: the cyber index breaks the tie, not the decision index.
        var same = Map.of("security_classification", new ModelIntelligenceProfile.Measure(5, 5, 0, 0));
        var verified = java.util.List.of(profile("t/a", a.externalIndices(), same), profile("t/b", b.externalIndices(), same),
                profile("t/c", c.externalIndices(), same), profile("t/d", d.externalIndices(), same));
        check("t/c".equals(first("security_classification", verified)), "security: the best cyber index first, not the best decision index: "
                + first("security_classification", verified));
        var routes = AdaptiveDecisionRouter.rank(DecisionTaskContext.typical("news_classification", 0, 0, Double.POSITIVE_INFINITY, ""),
                all, DecisionRegistry.AUTO, "", "", false, 0);
        check(routes.get(0).reason().contains("Artificial Analysis 디시전") && routes.get(0).reason().contains("80"),
                "the reason names the index and says it is an outside one: " + routes.get(0).reason());
        // Measured web steps beat every index: b answered 8 of 10 web steps.
        var measured = profile("t/b", Map.of("decision_index", 60d), Map.of("browser_action", new ModelIntelligenceProfile.Measure(8, 10, 0, 0)));
        check("t/b".equals(first("browser_action", java.util.List.of(a, measured, c, d))), "this phone's browser trials come before any index");
        var poor = profile("t/b", Map.of("decision_index", 60d), Map.of("browser_action", new ModelIntelligenceProfile.Measure(1, 10, 0, 0)));
        check("t/d".equals(first("browser_action", java.util.List.of(a, poor, c, d))), "a poorly measured model is not lifted by being measured");
        // A model nothing is published of counts as even (one half): after one the index puts above it, before one it puts below
        // (a decision index of 60 is right less than half the time with honest confidence: DecisionTaskTypes.asSuccess).
        var noIndex = profile("t/e", Map.of(), none);
        check(!"t/e".equals(first("browser_action", java.util.List.of(noIndex, a))), "no index after a 70 (.63)");
        check("t/e".equals(first("browser_action", java.util.List.of(noIndex, b))), "no index before a 60 (.45)");
        check(Math.abs(DecisionTaskTypes.asSuccess("decision_index", 62.5) - .5) < 1e-6
                && Math.abs(DecisionTaskTypes.asSuccess("decision_index", 68) - .6) < 1e-6
                && Math.abs(DecisionTaskTypes.asSuccess("decision_index", 82) - .8) < 1e-6
                && DecisionTaskTypes.asSuccess("decision_index", 40) == 0
                && DecisionTaskTypes.asSuccess("aim_browser", 86) == .86, "the decision index read back as an accuracy");
    }

    /**
     * 준 (2026-12-09, "브라우저 벤치 있는데"): AIMultiple's browser tasks (Drex Max 86 … GPT-6 Luna Decisions 44) speak for the
     * browser, its classification for reading tasks, and the general decision index for the rest: the first on one is not the
     * first on all.
     */
    private static void published() throws Exception {
        var bench = ExternalBench.read(java.nio.file.Files.readString(java.nio.file.Path.of("app/src/main/assets/decision-bench/external.tsv")));
        check(Double.valueOf(86).equals(bench.of("nace-ai/drex-max").get("aim_browser")), "Drex Max 86 on the browser tasks");
        check(Double.valueOf(44).equals(bench.of("openai/gpt-6-luna-decisions").get("aim_browser")), "GPT-6 Luna Decisions 44");
        check(Double.valueOf(66).equals(bench.of(DecisionChoice.GEMINI).get("aim_browser")), "the direct Gemini adapter by its provider");
        check(Double.valueOf(60.9).equals(bench.of(DecisionChoice.LIQUID).get("aim_classification")), "d1.3-ultra's classification, direct too");
        check(bench.of("MATILDA JEV v1.5").isEmpty() && bench.of("").isEmpty() && bench.of(null).isEmpty(), "a model not on OpenRouter matches nothing");
        check(DecisionTaskTypes.external("browser_action").get(0).equals("aim_browser"), "the browser: AIMultiple's browser tasks first");
        check(ExternalBench.read("x\tm\tid\tnot a number\nx\tm\tid\t140\n# c\tm\tid\t5").of("id").isEmpty(), "junk, out of range and comments read as nothing");
        Map<String, ModelIntelligenceProfile.Measure> none = Map.of();
        java.util.function.BiFunction<String, Map<String, Double>, Map<String, Double>> with = (id, own) -> {
            Map<String, Double> all = new java.util.HashMap<>(own);
            all.putAll(bench.of(id));
            return all;
        };
        var drex = profile("nace-ai/drex-max", with.apply("nace-ai/drex-max", Map.of()), none);
        var liquid = profile("liquid/d1.3-ultra", with.apply("liquid/d1.3-ultra", Map.of("decision_index", 76d)), none);
        var gemini = profile("google/gemini-decision-1", with.apply("google/gemini-decision-1", Map.of("decision_index", 66d)), none);
        var luna = profile("openai/gpt-6-luna-decisions", with.apply("openai/gpt-6-luna-decisions", Map.of("decision_index", 60d)), none);
        var pool = java.util.List.of(luna, gemini, liquid, drex);
        check("nace-ai/drex-max".equals(first("browser_action", pool)), "the browser: Drex Max, no decision index at all: " + first("browser_action", pool));
        check("liquid/d1.3-ultra".equals(first("news_classification", pool)), "reading the news: d1.3-ultra, first on AIMultiple's classification");
        check("liquid/d1.3-ultra".equals(first("voice_intent", pool)), "a voice command: the decision index (76)");
        var order = AdaptiveDecisionRouter.rank(DecisionTaskContext.typical("browser_action", 0, 0, Double.POSITIVE_INFINITY, ""),
                pool, DecisionRegistry.AUTO, "", "", false, 0);
        check("openai/gpt-6-luna-decisions".equals(order.get(order.size() - 1).model().canonicalId()), "GPT-6 Luna Decisions last for the browser (44)");
        check(order.get(0).reason().startsWith("외부 지수 86 (AIMultiple 브라우저 50작업)"), "the reason says whose result: " + order.get(0).reason());
        var standing = AdaptiveDecisionRouter.standing("browser_action", pool);
        check(standing.get("nace-ai/drex-max") > standing.get("google/gemini-decision-1"), "standing: " + standing);
        evidence(bench, with);
    }

    /**
     * 준 (2026-12-10, "제대로된 체계를 구성한게 맞어? 뜬구름 잡는 소리만 하는데"): a published result is evidence, weighed with
     * this phone's own (DecisionEvidence): AIMultiple's 50 web tasks count 25 trials, so ten good steps here do not outrank a
     * model that finished 86% of them, while the phone's own measure takes over as it grows; and it is what lets an OpenRouter
     * model be routed to before this phone has tested it (AdaptiveDecisionRouter.admittedOnEvidence), never for a high-risk task.
     */
    private static void evidence(ExternalBench bench,
            java.util.function.BiFunction<String, Map<String, Double>, Map<String, Double>> with) {
        Map<String, ModelIntelligenceProfile.Measure> none = Map.of();
        var drex = profile("nace-ai/drex-max", with.apply("nace-ai/drex-max", Map.of()), none);
        var e = DecisionEvidence.of(drex, "browser_action");
        check(e.index().equals("aim_browser") && e.priorTrials() == 25, "Drex Max: AIMultiple's browser tasks as 25 trials: " + e);
        check(Math.abs(e.mean() - 22.5 / 27) < 1e-9, "Beta(1 + 25·.86, 1 + 25·.14): " + e.mean());
        check(e.lower() > .74 && e.lower() < .75, "its lower bound, nine times in ten: " + e.lower());
        check(e.said().equals("기대 83% · 하한 74%"), e.said());
        var nothing = DecisionEvidence.of(profile("t/x", Map.of(), none), "browser_action");
        check(nothing.mean() == .5 && nothing.weight() == 0, "nothing known: one half, no weight");
        check(DecisionEvidence.of(drex, "voice_intent").priorTrials() == 0, "a browser result says nothing of a voice command");
        // Admitted on evidence: 74% and up of AIMultiple's tasks for the browser (bound .61), not 72% (.59); never security.
        java.util.function.ToDoubleFunction<String> bound = id -> DecisionEvidence.of(profile(id, with.apply(id, Map.of()), none), "browser_action").lower();
        for (String in : java.util.List.of("nace-ai/drex-max", "liquid/d1.2-ultra", "baseten/mammoth-1", "liquid/d1-ultra",
                "perplexity/pplx-decider-v1.3:free"))
            check(AdaptiveDecisionRouter.admittedOnEvidence(profile(in, with.apply(in, Map.of()), none), "browser_action"),
                    "admitted for the browser on AIMultiple's result: " + in + " " + bound.applyAsDouble(in));
        for (String out : java.util.List.of("perplexity/pplx-decider-v1.2", "typesafe/jev-1.14", "microsoft/microsoft-decision-1", "nace-ai/drex-v2.0"))
            check(!AdaptiveDecisionRouter.admittedOnEvidence(profile(out, with.apply(out, Map.of()), none), "browser_action"),
                    "not on evidence alone: " + out + " " + bound.applyAsDouble(out));
        check(!AdaptiveDecisionRouter.admittedOnEvidence(drex, "voice_intent"), "no browser result for a voice command");
        var allKnown = profile("t/sec", Map.of("cyber_index", 99d, "decision_index", 99d),
                Map.of("security_classification", new ModelIntelligenceProfile.Measure(40, 40, 0, 0)));
        check(!AdaptiveDecisionRouter.admittedOnEvidence(allKnown, "security_classification"), "a high-risk task: never on evidence");
        // This phone's measure weighs in: Drex Max doing 8 of 40 web steps here falls behind Gemini Decision 1 unmeasured (66).
        var gemini = profile("google/gemini-decision-1", with.apply("google/gemini-decision-1", Map.of("decision_index", 66d)), none);
        var luna = profile("openai/gpt-6-luna-decisions", with.apply("openai/gpt-6-luna-decisions", Map.of()), none);
        var poorHere = profile("nace-ai/drex-max", drex.externalIndices(), Map.of("browser_action", new ModelIntelligenceProfile.Measure(8, 40, 0, 0)));
        check("google/gemini-decision-1".equals(first("browser_action", java.util.List.of(poorHere, gemini))), "measured badly here: behind");
        check(!AdaptiveDecisionRouter.admittedOnEvidence(poorHere, "browser_action"), "and out of the untested routes: " + DecisionEvidence.of(poorHere, "browser_action"));
        // Nine of ten good steps of GPT-6 Luna Decisions (44 there) do not outrank 50 published tasks at 86; eighty right of
        // eighty here do (its own 44 still counts against it: 76 of 80 is .82, short of Drex Max's .83).
        var ten = profile("openai/gpt-6-luna-decisions", luna.externalIndices(), Map.of("browser_action", new ModelIntelligenceProfile.Measure(9, 10, 0, 0)));
        check("nace-ai/drex-max".equals(first("browser_action", java.util.List.of(ten, drex))), "ten steps here do not outweigh fifty tasks there");
        var many = profile("openai/gpt-6-luna-decisions", luna.externalIndices(), Map.of("browser_action", new ModelIntelligenceProfile.Measure(80, 80, 0, 0)));
        check("openai/gpt-6-luna-decisions".equals(first("browser_action", java.util.List.of(many, drex))), "eighty here do: "
                + DecisionEvidence.of(many, "browser_action") + " vs " + DecisionEvidence.of(drex, "browser_action"));
        var route = AdaptiveDecisionRouter.rank(DecisionTaskContext.typical("browser_action", 0, 0, Double.POSITIVE_INFINITY, ""),
                java.util.List.of(many), DecisionRegistry.AUTO, "", "", false, 0).get(0);
        check(route.reason().startsWith("기대 ") && route.reason().contains("(외부 44 반영) · 자체 평가 80/80"), "a measured route's reason: " + route.reason());
    }
}
