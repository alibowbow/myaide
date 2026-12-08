package dev.jun.gyeot.core;

import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The screen in front as a picture for the 디시전 judges (준, 2026-12-08: "Gpt나 제미나이 디시전은 멀티모달이 가능하지 않나 / 능력을
 * 제한할 필요 없을듯"): Gemini, GPT and Liquid Decisions all read images, and the app gave them the screen as a list of words only
 * (a button that is an icon was not there at all). The app's decision bodies are written once in Gemini's shape (an input of
 * parts), so the picture is one more part there — {"type":"image","data":base64,"mime_type":"image/jpeg"}, Gemini's own (its docs:
 * an image block of data or uri with a mime_type) — and each judge's converter writes it its way: OpenAI's as an input_image
 * part of a user message with a data: URL (OpenAI's guide: a message's content is input_text and input_image parts, inline
 * base64), Liquid's in its top-level images list as data: URLs (Liquid's docs: up to eight, base64 data URLs, the body under
 * 4.5 MB). Those shapes were read off search results (the docs' hosts could not be reached from where this was written): a judge
 * that refuses a body with a picture is asked again at once without it, and not shown pictures again in this process
 * (refused), so a wrong shape costs one retry and a phone-log line, never the decision.
 *
 * camera: the phone's (PhoneService puts it while connected): the JPEG of the screen in front, or null when it may not be sent
 * — 폰 조작 off, the lock screen, this app, the launcher, a bank app, a password or code on the screen. Plain Java
 * (tools/DecisionsRegression).
 */
public final class DecisionPicture {
    private DecisionPicture() {}
    /** The picture's longer side at most (enough for a phone's buttons and words; about 700 image tokens). */
    public static final int MAX_SIDE = 1024;
    /** How long a decision waits for the picture past what it was doing anyway; past it the decision goes without one. */
    public static final long WAIT_MS = 700;
    /** The phone's camera; tests put their own. */
    public static volatile Supplier<String> camera = () -> null;
    /** Why a judge refused a body with a picture ("" while none did), by judge name. */
    private static final java.util.Map<String, String> REFUSED = new java.util.concurrent.ConcurrentHashMap<>();

    /** The picture part for a JPEG in base64 (Gemini's shape). */
    public static JSONObject part(String jpegBase64) { return obj("type", "image", "data", jpegBase64, "mime_type", "image/jpeg"); }
    /** The body with the picture added to its input (null or blank picture: the body as it was). */
    public static JSONObject with(JSONObject body, String jpegBase64) {
        if (body == null || jpegBase64 == null || jpegBase64.isBlank()) return body;
        JSONArray input = body.optJSONArray("input");
        if (input == null) { input = new JSONArray(); String text = body.optString("input"); if (!text.isEmpty()) input.put(obj("type", "text", "text", text)); put(body, "input", input); }
        input.put(part(jpegBase64));
        return body;
    }
    /** Whether a body has a picture. */
    public static boolean has(JSONObject body) { return !pictures(body).isEmpty(); }
    /** The pictures of a body's input (base64 JPEGs), in order. */
    public static java.util.List<String> pictures(JSONObject body) {
        java.util.List<String> out = new java.util.ArrayList<>();
        JSONArray input = body == null ? null : body.optJSONArray("input");
        for (int i = 0; input != null && i < input.length(); i++) {
            JSONObject p = input.optJSONObject(i);
            if (p != null && "image".equals(p.optString("type")) && !p.optString("data").isBlank()) out.add(p.optString("data"));
        }
        return out;
    }
    /** A copy of the body without its pictures (the text parts as they were). */
    public static JSONObject without(JSONObject body) {
        if (body == null) return null;
        JSONObject copy;
        try { copy = new JSONObject(body.toString()); } catch (Exception never) { return body; }
        JSONArray input = copy.optJSONArray("input");
        if (input == null) return copy;
        JSONArray kept = new JSONArray();
        for (int i = 0; i < input.length(); i++) { JSONObject p = input.optJSONObject(i); if (p == null || !"image".equals(p.optString("type"))) kept.put(input.opt(i)); }
        put(copy, "input", kept);
        return copy;
    }
    /** A data: URL for a JPEG in base64 (OpenAI's and Liquid's shape). */
    public static String dataUrl(String jpegBase64) { return "data:image/jpeg;base64," + jpegBase64; }

    /**
     * A refusal of the body itself — HTTP 400, 413, 415 or 422 — when it carried a picture: the shape or the size of the picture
     * may be what was refused, so it is asked again without one. Any other failure (a key, a limit, the network) is not.
     */
    public static boolean refusedShape(int status) { return status == 400 || status == 413 || status == 415 || status == 422; }
    /** The judge refused a body with a picture: not shown pictures again in this process. */
    public static void refused(String judge, String why) { REFUSED.put(judge, why == null ? "" : why); }
    /** Whether a judge refused a picture before (its next bodies go without one). */
    public static boolean refusedBy(String judge) { return REFUSED.containsKey(judge); }
    /** For tests: forget the refusals. */
    public static void forget() { REFUSED.clear(); }
    /** The body for a judge: as it is, or without its picture when that judge refused one before. */
    public static JSONObject forJudge(String judge, JSONObject body) { return refusedBy(judge) && has(body) ? without(body) : body; }
    /** Put on an answer that came after a picture was refused, so the caller's log says so. */
    public static final String REFUSED_KEY = "picture_refused";
    /** A judge's HTTP refusal, with its status (the clients throw it, its message as before). */
    public static final class Refused extends java.io.IOException {
        public final int status;
        public Refused(int status, String message) { super(message); this.status = status; }
    }
    /** One HTTP ask of a judge (the clients' own). */
    @FunctionalInterface public interface Ask { JSONObject send(JSONObject body) throws Exception; }
    /**
     * A body sent to a judge: without its picture when that judge refused one before; when it is refused now with a picture,
     * once more at once without it (the answer then says so under REFUSED_KEY), and that judge is not shown pictures again.
     */
    // The router owns retries and budget reservations. A required image must reach every attempted model.
    private static final ThreadLocal<Boolean> ONCE = new ThreadLocal<>();
    public static JSONObject singleAttempt(java.util.concurrent.Callable<JSONObject> call) throws Exception {
        Boolean before = ONCE.get();
        ONCE.set(true);
        try { return call.call(); } finally { if (before == null) ONCE.remove(); else ONCE.set(before); }
    }
    public static JSONObject send(String judge, JSONObject body, Ask ask) throws Exception {
        if (Boolean.TRUE.equals(ONCE.get())) return ask.send(body);
        JSONObject sent = forJudge(judge, body);
        try { return ask.send(sent); }
        catch (Refused refusal) {
            if (!has(sent) || !refusedShape(refusal.status)) throw refusal;
            refused(judge, refusal.getMessage());
            JSONObject answer = ask.send(without(sent));
            if (answer != null) put(answer, REFUSED_KEY, refusal.getMessage() == null ? "" : refusal.getMessage());
            return answer;
        }
    }
}
