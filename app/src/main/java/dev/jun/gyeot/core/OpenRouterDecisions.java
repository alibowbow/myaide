package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * OpenRouter 디시전 (준, 2026-12-08: "OpenRouter API Key 하나만 등록하면 사용 가능한 모든 Decision Model을 연결할 수 있다"): any
 * model OpenRouter serves on its Decisions API, on 준's OpenRouter key, as the judge Gemini 디시전, GPT 디시전 and Liquid 디시전
 * are. The app's decision bodies are written once in Gemini's shape (VoiceDecision.request, DecisionPhone.request: an input of
 * text parts and the screen's picture, named questions with criteria); this writes OpenRouter's and reads its answers back
 * into Gemini's, so every reader (VoiceDecision.choice, DecisionPhone.move) stays as it is.
 *
 * Read off OpenRouter's own docs (github.com/OpenRouterTeam/docs: guides/features/decisions.mdx, decisions-schema.mdx,
 * guides/community/multimodal-decisions.mdx; openrouter.ai could not be reached from where this was written):
 * POST https://openrouter.ai/api/alpha/decisions with the key as a bearer token; the body is {model, state, questions}. state
 * is the text, or — with a picture — a top-level array of plain strings and image parts {"type":"image_url","image_url":
 * {"url":"data:image/jpeg;base64,…"}} (every Decisions model reads images there; a top-level "images" field is refused with a
 * 400, and text items are plain strings, not {"type":"text"} parts). questions are keyed by name: {type: "choice", instructions,
 * criteria: {option: description}} (noul and score too). The answer is {model (the exact build that served it), provider,
 * answers: {name: {type, …}}, usage: {input_tokens, output_tokens, cost (credits, US dollars)}}: a choice's confidence is its
 * own, else its probability among probabilities, else none (never made up: an answer with neither is read as 0, unsure); a
 * refusal, an unexpected type or a missing key is no answer. Plain Java (tools/OpenRouterDecisionsRegression).
 */
public final class OpenRouterDecisions {
    private OpenRouterDecisions() {}
    /** The app's id for the judge (음성조작's 디시전 card, 폰 조작 디시전): never a chat model's. */
    public static final String MODEL_ID = "openrouter-decision";
    public static final String LABEL = "OpenRouter 디시전";
    public static final String ENDPOINT = "https://openrouter.ai/api/alpha/decisions";

    /** OpenRouter's request for a body written in Gemini's shape, to the model given (an OpenRouter id). */
    public static JSONObject request(JSONObject gemini, String model) {
        String text = OpenAiDecisions.input(gemini == null ? null : gemini.opt("input"));
        List<String> pictures = DecisionPicture.pictures(gemini);
        Object state = text;
        if (!pictures.isEmpty()) {
            JSONArray parts = new JSONArray();
            if (!text.isEmpty()) parts.put(text);
            for (String jpeg : pictures) parts.put(obj("type", "image_url", "image_url", obj("url", DecisionPicture.dataUrl(jpeg))));
            state = parts;
        }
        JSONObject body = obj("model", model == null ? "" : model, "state", state);
        JSONObject asked = gemini == null ? null : gemini.optJSONObject("questions");
        JSONObject questions = obj();
        if (asked != null) for (Iterator<String> it = asked.keys(); it.hasNext(); ) {
            String name = it.next(); JSONObject q = asked.optJSONObject(name);
            if (q == null) continue;
            JSONObject out = obj("type", q.optString("type", "choice"));
            if (!q.optString("instructions").isBlank()) put(out, "instructions", q.optString("instructions"));
            if (q.opt("criteria") != null) put(out, "criteria", q.opt("criteria"));
            put(questions, name, out);
        }
        put(body, "questions", questions);
        return body;
    }

    /**
     * OpenRouter's answers in Gemini's shape: {answers: {name: {choice, confidence}}, usage, model, provider}. A noul answer
     * becomes a choice of "true" or "false" with its probability; a score its rounded score with its confidence. Anything else
     * (a refusal, a box, an unknown type, a choice without its value) is left out: the reader finds no choice, unsure.
     */
    public static JSONObject answers(JSONObject response) {
        JSONObject out = obj("answers", obj());
        if (response == null) return out;
        JSONObject into = out.optJSONObject("answers");
        JSONObject map = response.optJSONObject("answers");
        if (map != null) for (Iterator<String> it = map.keys(); it.hasNext(); ) { String name = it.next(); answer(into, name, map.optJSONObject(name)); }
        if (response.optJSONObject("usage") != null) put(out, "usage", response.optJSONObject("usage"));
        if (!response.optString("model").isBlank()) put(out, "model", response.optString("model"));
        if (!response.optString("provider").isBlank()) put(out, "provider", response.optString("provider"));
        return out;
    }
    private static void answer(JSONObject into, String name, JSONObject a) {
        if (a == null || name == null || name.isEmpty()) return;
        String type = a.optString("type", a.has("choice") ? "choice" : "");
        switch (type) {
            case "choice" -> {
                String choice = a.optString("choice");
                if (choice.isEmpty()) return;
                double confidence = a.optDouble("confidence", Double.NaN);
                if (Double.isNaN(confidence)) { JSONObject p = a.optJSONObject("probabilities"); confidence = p == null ? Double.NaN : p.optDouble(choice, Double.NaN); }
                put(into, name, obj("choice", choice, "confidence", share(confidence)));
            }
            case "noul" -> {
                double yes = a.optDouble("noul", Double.NaN);
                if (Double.isNaN(yes)) return;
                yes = share(yes);
                put(into, name, obj("choice", yes >= 0.5 ? "true" : "false", "confidence", yes >= 0.5 ? yes : 1 - yes, "noul", yes));
            }
            case "score" -> {
                double score = a.optDouble("score", Double.NaN);
                if (Double.isNaN(score)) return;
                put(into, name, obj("choice", String.valueOf(Math.round(score)), "confidence", share(a.optDouble("confidence", Double.NaN)), "score", score));
            }
            default -> { /* refusal, box or a type not known: no answer */ }
        }
    }
    /** A share 0..1 (a value written in percent read as such); none given or unreadable: 0. */
    private static double share(double v) {
        if (Double.isNaN(v) || v < 0) return 0;
        if (v > 1) v = v / 100.0;
        return Math.min(1, v);
    }
    /** What the answer cost, in US dollars (OpenRouter's usage.cost), NaN when it did not say. */
    public static double cost(JSONObject answer) {
        JSONObject usage = answer == null ? null : answer.optJSONObject("usage");
        return usage == null || !usage.has("cost") || usage.isNull("cost") ? Double.NaN : usage.optDouble("cost", Double.NaN);
    }
    /** The error OpenRouter said ({error: {message, code}}, {error: "…"}, {message}), "" when none. */
    public static String error(JSONObject response) {
        if (response == null) return "";
        JSONObject e = response.optJSONObject("error");
        String text = e != null ? e.optString("message") : response.optString("error");
        if (text.isBlank()) text = response.optString("message");
        text = text == null ? "" : text.strip();
        // Which provider said it, when OpenRouter passes a provider's refusal on (error.metadata.provider_name, raw): a 401 from
        // the provider behind a model is not OpenRouter refusing the key.
        JSONObject meta = e == null ? null : e.optJSONObject("metadata");
        if (meta != null) {
            String provider = meta.optString("provider_name", "").strip(), raw = meta.optString("raw", "").strip().replaceAll("\\s+", " ");
            if (raw.length() > 80) raw = raw.substring(0, 80) + "…";
            if (!provider.isEmpty()) text += (text.isEmpty() ? "" : " · ") + "제공자 " + provider;
            if (!raw.isEmpty()) text += (text.isEmpty() ? "" : " · ") + raw;
        }
        return text;
    }
    /** What a failed answer means, said briefly (the key, credits, the model, the shape). */
    public static String refusal(int status, String said) {
        String why = switch (status) {
            case 0 -> "OpenRouter에 닿지 못했어요";
            case 400 -> "OpenRouter가 이 요청 모양을 받지 않았어요";
            case 401 -> "OpenRouter가 이 키를 모른대요";
            case 402 -> "OpenRouter 크레딧이 모자라요";
            case 403 -> "OpenRouter가 이 요청을 막았어요";
            case 404 -> "OpenRouter에 이 모델이 없어요";
            case 408 -> "OpenRouter가 제때 답하지 못했어요";
            case 413 -> "요청(그림)이 이 모델에 너무 커요";
            case 429 -> "OpenRouter 한도에 닿았어요";
            default -> status >= 500 ? "OpenRouter 서버 오류" : "OpenRouter 오류";
        };
        String s = said == null ? "" : said.strip();
        if (s.length() > 160) s = s.substring(0, 160) + "…";
        return LABEL + " · " + why + " (HTTP " + status + ")" + (s.isEmpty() ? "" : " · " + s);
    }

    /** The question names an OpenRouter body asks, in order. */
    public static List<String> questionNames(JSONObject request) {
        List<String> out = new ArrayList<>();
        JSONObject qs = request == null ? null : request.optJSONObject("questions");
        if (qs != null) for (Iterator<String> it = qs.keys(); it.hasNext(); ) out.add(it.next());
        return out;
    }
}
