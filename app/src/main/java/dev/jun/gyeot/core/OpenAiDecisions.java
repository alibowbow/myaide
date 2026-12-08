package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * GPT 디시전 (준: "일단 gpt 디시전 모델도 넣을꺼야", "디시전 모델 선택에 gemini에 openai 것도 추가해줘"): OpenAI's Decisions API
 * (POST /v1/decisions on gpt-6-luna, generally available since 2026-10-22, $0.10 per 1M input tokens and no output charge) as
 * the judge Gemini 디시전 is. The app's decisions are written once, in Gemini's shape (VoiceDecision.request: an input of text
 * parts and questions keyed by name, each a choice with criteria name → meaning); this turns that body into OpenAI's (one input,
 * a questions array, each with its name and choices of value and description) and OpenAI's answers back into Gemini's
 * ({answers: {name: {choice, confidence}}}), so VoiceDecision.choice, DecisionPhone.move and the rest read both the same.
 * The shapes are those OpenAI's reference and guide give (choice questions of 2 to 255 unique choices, each a value and a
 * description; answers in question order, each echoing its question's name, with choice, confidence and probabilities of
 * {value, probability}; a refusal is {name, type} with no choice). Read off search results: developers.openai.com could not be
 * reached from where this was written, so a shape OpenAI does not take shows up as its HTTP error in the phone log.
 * Plain Java (tools/DecisionsRegression).
 */
public final class OpenAiDecisions {
    private OpenAiDecisions() {}
    /** The app's id for the choice (ScopedModels, the model menu): never a chat model's, so nothing sends it to Responses. */
    public static final String MODEL_ID = "gpt-decision";
    /** The model the Decisions API runs on. */
    public static final String MODEL = "gpt-6-luna";
    public static final String ENDPOINT = "https://api.openai.com/v1/decisions";
    /** Its name in the menu and the log. */
    public static final String LABEL = "GPT 디시전";

    /** OpenAI's request for a body written in Gemini's shape (VoiceDecision.request, DecisionPhone.request). */
    public static JSONObject request(JSONObject gemini) {
        // A picture of the screen (DecisionPicture) goes as OpenAI's guide shows: one user message of an input_text part and an
        // input_image part with a data: URL. With none the input stays one string, as it always was.
        String text = input(gemini == null ? null : gemini.opt("input"));
        java.util.List<String> pictures = DecisionPicture.pictures(gemini);
        Object input = text;
        if (!pictures.isEmpty()) {
            JSONArray content = arr(obj("type", "input_text", "text", text));
            for (String jpeg : pictures) content.put(obj("type", "input_image", "image_url", DecisionPicture.dataUrl(jpeg)));
            input = arr(obj("role", "user", "content", content));
        }
        JSONObject body = obj("model", MODEL, "input", input);
        JSONArray questions = new JSONArray();
        JSONObject asked = gemini == null ? null : gemini.optJSONObject("questions");
        for (String name : names(asked)) {
            JSONObject q = asked.optJSONObject(name); if (q == null) continue;
            JSONObject out = obj("name", name, "type", q.optString("type", "choice"));
            if (!q.optString("instructions").isBlank()) put(out, "instructions", q.optString("instructions"));
            JSONObject criteria = q.optJSONObject("criteria");
            if (criteria != null) {
                JSONArray choices = new JSONArray();
                for (String value : names(criteria)) choices.put(obj("value", value, "description", criteria.optString(value)));
                put(out, "choices", choices);
            }
            questions.put(out);
        }
        put(body, "questions", questions);
        return body;
    }
    /** The input as one text: Gemini's text parts joined (a picture part is not text); a string stays as it is. */
    static String input(Object input) {
        if (input instanceof String s) return s;
        if (!(input instanceof JSONArray parts)) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part != null && !"text".equals(part.optString("type", "text"))) continue;
            String text = part == null ? parts.optString(i) : part.optString("text");
            if (text.isEmpty()) continue;
            if (b.length() > 0) b.append('\n');
            b.append(text);
        }
        return b.toString();
    }
    /** The question names of a request in OpenAI's shape, in order (an answer without a name is matched by its place). */
    public static List<String> questionNames(JSONObject request) {
        List<String> out = new ArrayList<>();
        JSONArray qs = request == null ? null : request.optJSONArray("questions");
        for (int i = 0; qs != null && i < qs.length(); i++) { JSONObject q = qs.optJSONObject(i); out.add(q == null ? "" : q.optString("name")); }
        return out;
    }
    /**
     * OpenAI's answers in Gemini's shape: {answers: {name: {choice, confidence}}, usage}. A refusal, an answer without a choice
     * or one that cannot be read is left out (the reader then finds no choice: unsure, never a guess). confidence is the answer's
     * own, else the probability its probabilities give the chosen value, else 0.
     */
    public static JSONObject answers(JSONObject response, List<String> names) {
        JSONObject out = obj("answers", obj());
        if (response == null) return out;
        Object raw = response.opt("answers");
        if (raw instanceof JSONArray list) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject a = list.optJSONObject(i); if (a == null) continue;
                String name = a.optString("name");
                if (name.isEmpty() && names != null && i < names.size()) name = names.get(i);
                answer(out.optJSONObject("answers"), name, a);
            }
        } else if (raw instanceof JSONObject map) {
            for (String name : names(map)) { JSONObject a = map.optJSONObject(name); if (a != null) answer(out.optJSONObject("answers"), name, a); }
        }
        if (response.optJSONObject("usage") != null) put(out, "usage", response.optJSONObject("usage"));
        if (!response.optString("model").isBlank()) put(out,"model",response.optString("model"));
        return out;
    }
    private static void answer(JSONObject into, String name, JSONObject a) {
        if (name == null || name.isEmpty() || "refusal".equals(a.optString("type"))) return;
        String choice = a.optString("choice");
        if (choice.isEmpty()) return;
        double confidence = a.optDouble("confidence", Double.NaN);
        if (Double.isNaN(confidence)) confidence = probability(a.optJSONArray("probabilities"), choice);
        if (Double.isNaN(confidence) || confidence < 0) confidence = 0;
        if (confidence > 1) confidence = confidence / 100.0;   // a share written in percent
        put(into, name, obj("choice", choice, "confidence", Math.min(1, confidence)));
    }
    private static double probability(JSONArray probabilities, String value) {
        for (int i = 0; probabilities != null && i < probabilities.length(); i++) {
            JSONObject p = probabilities.optJSONObject(i);
            if (p != null && value.equals(p.optString("value"))) return p.optDouble("probability", Double.NaN);
        }
        return Double.NaN;
    }
    /** OpenAI's error text ({error: {message}}), "" when none. */
    public static String error(JSONObject response) {
        JSONObject e = response == null ? null : response.optJSONObject("error");
        String message = e == null ? (response == null ? "" : response.optString("error")) : e.optString("message");
        return message == null ? "" : message.strip();
    }
    /** Whether this engine and model is a decision judge (Gemini 디시전 or GPT 디시전) rather than a model that writes. */
    public static boolean isDecision(String engine, String model) {
        // GPT 디시전 is OpenAI API's (the key); ChatGPT's id is what 0.4.770 saved before the two became two AIs (ScopedModels moves it).
        return WorkBook.GEMINI.equals(engine) && DecisionPhone.MODEL.equals(model) || WorkBook.gpt(engine) && MODEL_ID.equals(model);
    }
    /** An OpenAI API key as typed: sk-…, no spaces. */
    public static boolean keyShape(String key) {
        String k = key == null ? "" : key.strip();
        return k.startsWith("sk-") && k.length() >= 20 && !k.matches("(?s).*\\s.*");
    }
    /** A key shown in settings: its start and its last four ("sk-…abcd"). */
    public static String masked(String key) {
        String k = key == null ? "" : key.strip();
        return k.length() < 8 ? "저장됨" : "sk-…" + k.substring(k.length() - 4);
    }
    private static List<String> names(JSONObject o) {
        List<String> out = new ArrayList<>();
        if (o == null) return out;
        for (Iterator<String> it = o.keys(); it.hasNext(); ) out.add(it.next());
        return out;
    }
}
