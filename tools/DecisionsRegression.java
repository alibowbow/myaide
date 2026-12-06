package dev.jun.gyeot.core;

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
        check(qs != null && qs.length() == 1, "one question, as an array");
        JSONObject q = qs.getJSONObject(0);
        check("next".equals(q.optString("name")) && "choice".equals(q.optString("type")), "named next, a choice");
        check(q.optString("instructions").startsWith("You judge a phone's voice control"), "the judge's instructions carried");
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
        check(OpenAiDecisions.questionNames(openai).equals(List.of("next")), "names in order");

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
    }
}
