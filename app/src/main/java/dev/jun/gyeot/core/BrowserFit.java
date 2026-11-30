package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The AI 브라우저's step for an AI that takes only so many tokens a minute (Groq's free tier: GPT OSS 8,000, Llama 3.3 12,000,
 * the planner's instructions about 3,600 of them). A step is the request, the last three pages and the steering rules as one
 * JSON, and a page alone may hold 12,000 characters of text and 150 controls: sent whole it was over the minute on nearly
 * every page, so Groq, chosen on the model line, decided no step (with no other AI connected every task ended at step 1).
 * It goes whole when it fits; else, in order, until it fits: the controls' empty and false fields left out (the planner is
 * told so), the earlier pages left out (their actions stay), and the newest page cut to its first part, its controls and its
 * text alike (the dialog's and the on-screen controls come first), with how much is shown and how to reach the rest. Nothing
 * the AI does not take is cut: an AI with no minute's allowance gets the step whole.
 */
public final class BrowserFit {
    private BrowserFit() {}
    /** How many tokens a text takes for the AI (on the high side). */
    public interface Count { int tokens(String text); }
    /** Said with a step whose controls' empty and false fields were left out. */
    public static final String DEFAULTS = "Fields an element does not list are false or empty.";
    /** Said with a step whose earlier pages were left out. */
    public static final String EARLIER = "This AI connection takes only so many tokens a minute: the pages before the newest one were left out (their actions are kept). Read again to see a page.";

    /**
     * The step as sent: whole when it fits room tokens, else made to fit as above; null when it does not fit even with the
     * newest page left out entirely (the request, the user's messages or what the job kept are bigger than the minute).
     */
    public static String fit(JSONObject step, int room, Count count) {
        String whole = step == null ? "{}" : step.toString();
        if (count.tokens(whole) <= room) return whole;
        if (room <= 0) return null;
        JSONObject t;
        try { t = new JSONObject(whole); } catch (Exception e) { return null; }
        JSONArray history = t.optJSONArray("browser_history");
        int newest = -1;
        for (int i = 0; history != null && i < history.length(); i++) {
            JSONObject entry = history.optJSONObject(i);
            if (entry != null && entry.optJSONObject("observation") != null) newest = i;
        }
        // The controls' empty and false fields: nothing is lost.
        boolean trimmed = false;
        for (int i = 0; history != null && i < history.length(); i++) {
            JSONObject entry = history.optJSONObject(i), seen = entry == null ? null : entry.optJSONObject("observation");
            JSONArray elements = seen == null ? null : seen.optJSONArray("elements");
            for (int j = 0; elements != null && j < elements.length(); j++) trimmed |= defaults(elements.optJSONObject(j));
        }
        if (trimmed) put(t, "element_fields", DEFAULTS);
        String s = t.toString();
        if (count.tokens(s) <= room) return s;
        // The earlier pages: their actions stay, so nothing is done twice.
        boolean earlier = false;
        for (int i = 0; history != null && i < newest; i++) {
            JSONObject entry = history.optJSONObject(i);
            if (entry != null && entry.remove("observation") != null) earlier = true;
        }
        if (earlier) put(t, "earlier_pages", EARLIER);
        s = t.toString();
        if (count.tokens(s) <= room) return s;
        if (newest < 0) return null;
        // The newest page cut to its first part: the largest share of its controls and its text that fits.
        JSONObject page = history.optJSONObject(newest).optJSONObject("observation");
        JSONArray elements = page.optJSONArray("elements");
        String text = page.optString("text", "");
        int n = elements == null ? 0 : elements.length(), length = text.length();
        if (n == 0 && length == 0) return null;
        int low = 0, high = 1000; String best = null;
        while (low <= high) {
            int share = (low + high) >>> 1;
            String tried = cut(t, history, newest, page, elements, text, share);
            if (count.tokens(tried) <= room) { best = tried; low = share + 1; } else high = share - 1;
        }
        return best;
    }
    /** The step with its newest page at share thousandths of its controls and of its text, said in it. */
    private static String cut(JSONObject t, JSONArray history, int newest, JSONObject page, JSONArray elements, String text, int share) {
        int n = elements == null ? 0 : elements.length(), shownElements = (int) Math.ceil(n * share / 1000.0), shownText = (int) ((long) text.length() * share / 1000);
        if (shownText > 0 && shownText < text.length() && Character.isHighSurrogate(text.charAt(shownText - 1))) shownText--;
        JSONObject copy;
        try { copy = new JSONObject(page.toString()); } catch (Exception e) { return "{}"; }
        if (elements != null) { JSONArray kept = new JSONArray(); for (int i = 0; i < shownElements; i++) kept.put(elements.opt(i)); put(copy, "elements", kept); }
        if (page.has("text")) put(copy, "text", text.substring(0, shownText));
        put(copy, "shortened", obj("elements_shown", shownElements, "elements_total", n, "text_shown", shownText, "text_total", text.length(),
            "note", "This AI connection takes only so many tokens a minute, so this page was cut to its first part (an open dialog's and the on-screen controls come first). "
                + "Act on what is shown; to reach the rest, scroll or find, then read."));
        JSONObject entry = history.optJSONObject(newest);
        Object before = entry.opt("observation");
        put(entry, "observation", copy);
        String s = t.toString();
        put(entry, "observation", before);
        return s;
    }
    /** An element's false and empty fields left out (ref, tag and label stay whatever they hold); whether any was. */
    private static boolean defaults(JSONObject element) {
        if (element == null) return false;
        boolean any = false;
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (java.util.Iterator<String> k = element.keys(); k.hasNext(); ) keys.add(k.next());
        for (String key : keys) {
            if (key.equals("ref") || key.equals("tag") || key.equals("label")) continue;
            Object v = element.opt(key);
            if (Boolean.FALSE.equals(v) || "".equals(v)) { element.remove(key); any = true; }
        }
        return any;
    }
}
