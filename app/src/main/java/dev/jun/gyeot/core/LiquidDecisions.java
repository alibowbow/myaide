package dev.jun.gyeot.core;

import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Liquid 디시전 (준: "Liquid ai의 디시전 모델 d1.3-ultra를 추가해줘 / 설정에서 Api도 추가할 수 있게 해줘"): Liquid AI's hosted
 * decision model d1.3-ultra (2026-11, $0.042 per 1M input tokens and no output charge) as the judge Gemini 디시전 and GPT 디시전
 * are. Liquid's endpoint is POST https://api.liquid.ai/decisions/v1/systemone with the key as a bearer token (keys from the Liquid
 * Console, liquid_…); its body is a model, a state (the text judged) and questions keyed by name, a choice question carrying its
 * criteria map — the System One shape Gemini's Decisions body already has, so the app's body (VoiceDecision.request,
 * DecisionPhone.request: an input of text parts) becomes Liquid's by its input turned into the state. The answers come keyed by
 * question name, a choice with its confidence and its probabilities. Read off search results of Liquid's docs (docs.liquid.ai and
 * api.liquid.ai could not be reached from where this was written): a shape Liquid does not take shows up as its HTTP error in
 * the phone log. Plain Java (tools/DecisionsRegression).
 */
public final class LiquidDecisions {
    private LiquidDecisions() {}
    /** The app's id for the choice (the judge in 음성조작's 디시전 card, 폰 조작 디시전): never a chat model's. */
    public static final String MODEL_ID = "liquid-decision";
    /** The model Liquid runs. */
    public static final String MODEL = "d1.3-ultra";
    public static final String ENDPOINT = "https://api.liquid.ai/decisions/v1/systemone";
    /** Asked when a key is pasted (its model list: no charge). */
    public static final String MODELS = "https://api.liquid.ai/openai/v1/models";
    /** Where 준 makes a key (Liquid's API page; the console is reached from it). */
    public static final String KEYS = "https://www.liquid.ai/api";
    public static final String LABEL = "Liquid 디시전";

    /** Liquid's request for a body written in Gemini's shape: the same questions, the input as the state. */
    public static JSONObject request(JSONObject gemini) {
        JSONObject body = obj("model", MODEL, "state", OpenAiDecisions.input(gemini == null ? null : gemini.opt("input")));
        // A picture of the screen (DecisionPicture) goes in Liquid's top-level images list as a data: URL (its docs: up to eight).
        JSONArray images = new JSONArray();
        for (String jpeg : DecisionPicture.pictures(gemini)) if (images.length() < 8) images.put(DecisionPicture.dataUrl(jpeg));
        if (images.length() > 0) put(body, "images", images);
        JSONObject asked = gemini == null ? null : gemini.optJSONObject("questions");
        JSONObject questions = obj();
        if (asked != null) for (Iterator<String> it = asked.keys(); it.hasNext(); ) { String name = it.next(); JSONObject q = asked.optJSONObject(name); if (q != null) put(questions, name, q); }
        put(body, "questions", questions);
        return body;
    }
    /**
     * Liquid's answers in Gemini's shape ({answers: {name: {choice, confidence}}, usage}): an answer keyed by name (or a list of
     * them, each with its name), its choice; confidence its own, else its probability among probabilities (a map value →
     * probability, or a list of {value, probability}), else 0. An answer with no choice is left out (unsure, never a guess).
     */
    public static JSONObject answers(JSONObject response) {
        JSONObject out = obj("answers", obj());
        if (response == null) return out;
        JSONObject into = out.optJSONObject("answers");
        Object raw = response.opt("answers");
        if (raw instanceof JSONObject map) for (Iterator<String> it = map.keys(); it.hasNext(); ) { String name = it.next(); answer(into, name, map.optJSONObject(name)); }
        else if (raw instanceof JSONArray list) for (int i = 0; i < list.length(); i++) { JSONObject a = list.optJSONObject(i); if (a != null) answer(into, a.optString("name"), a); }
        if (response.optJSONObject("usage") != null) put(out, "usage", response.optJSONObject("usage"));
        if (!response.optString("model").isBlank()) put(out,"model",response.optString("model"));
        return out;
    }
    private static void answer(JSONObject into, String name, JSONObject a) {
        if (a == null || name == null || name.isEmpty()) return;
        String choice = a.optString("choice");
        if (choice.isEmpty() || "refusal".equals(a.optString("type"))) return;
        double confidence = a.optDouble("confidence", Double.NaN);
        if (Double.isNaN(confidence)) confidence = probability(a.opt("probabilities"), choice);
        if (Double.isNaN(confidence) || confidence < 0) confidence = 0;
        if (confidence > 1) confidence = confidence / 100.0;
        put(into, name, obj("choice", choice, "confidence", Math.min(1, confidence)));
    }
    private static double probability(Object probabilities, String value) {
        if (probabilities instanceof JSONObject map) return map.optDouble(value, Double.NaN);
        if (probabilities instanceof JSONArray list) for (int i = 0; i < list.length(); i++) {
            JSONObject p = list.optJSONObject(i);
            if (p != null && value.equals(p.optString("value"))) return p.optDouble("probability", Double.NaN);
        }
        return Double.NaN;
    }
    /** Liquid's error text ({error: {message}}, {error: "…"}, {detail: …}, {message}), "" when none. */
    public static String error(JSONObject response) {
        if (response == null) return "";
        JSONObject e = response.optJSONObject("error");
        String text = e != null ? e.optString("message") : response.optString("error");
        if (text.isBlank()) { Object detail = response.opt("detail"); text = detail == null ? "" : String.valueOf(detail); }
        if (text.isBlank()) text = response.optString("message");
        return text == null ? "" : text.strip();
    }
    /** A key as typed: one word of 16 or more, no spaces (Liquid's start liquid_; a key without it is still tried). */
    public static boolean keyShape(String key) {
        String k = key == null ? "" : key.strip();
        return k.length() >= 16 && !k.matches("(?s).*\\s.*");
    }
    /** A key shown in settings: its start and its last four ("liquid_…abcd"). */
    public static String masked(String key) {
        String k = key == null ? "" : key.strip();
        if (k.length() < 8) return "저장됨";
        return (k.startsWith("liquid_") ? "liquid_…" : "…") + k.substring(k.length() - 4);
    }
}
