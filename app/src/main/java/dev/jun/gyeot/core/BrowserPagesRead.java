package dev.jun.gyeot.core;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The pages one browser job has read, kept to its end (BrowserAgent.pagesRead): by address without its #fragment, each with
 * its title, the step it was first read at, the start of its words and the planner's notes on it (an action's "note": what a
 * post said, what its pictures showed). The browser history keeps whole pages for three steps only, so a job that read twenty
 * posts had none of them when it wrote its answer, and went back to read them again (2026-12-08 18:40, a dcinside summary of
 * 44 steps). The newest 40 pages are kept; the start of a page's words is shorter for the older ones. Plain Java
 * (tools/BrowserFeaturesRegression pagesRead).
 */
public final class BrowserPagesRead {
    public static final int PAGES = 40, WORDS = 1400, OLD_WORDS = 400, NOTES = 6, NOTE = 600;
    public static final String RULE = "Pages this job already read, with the start of their words and your own notes. Do not open or read them again unless the page must change; "
        + "write the answer from them and the current page. Note what you need from a page (with note on an action) before you leave it.";
    private final Map<String, JSONObject> pages = new LinkedHashMap<>();

    /** A page read at a step (an address that is no web page is left out). */
    public synchronized void read(String url, String title, String words, int step) {
        String key = key(url);
        if (key.isEmpty()) return;
        JSONObject page = pages.remove(key);
        if (page == null) page = obj("url", url.strip(), "first_read_at_step", step);
        put(page, "title", clip(title == null ? "" : title.strip(), 160));
        String w = words == null ? "" : words.replaceAll("\\s+", " ").strip();
        if (!w.isEmpty()) put(page, "start", clip(w, WORDS));
        put(page, "times_read", page.optInt("times_read") + 1);
        pages.put(key, page);
        while (pages.size() > PAGES) pages.remove(pages.keySet().iterator().next());
    }
    /** The planner's note on a page it read; an empty note or an unread page is nothing. */
    public synchronized void note(String url, String note) {
        String n = note == null ? "" : note.strip();
        JSONObject page = pages.get(key(url));
        if (n.isEmpty() || page == null) return;
        JSONArray notes = page.optJSONArray("notes");
        if (notes == null) { notes = new JSONArray(); put(page, "notes", notes); }
        for (int i = 0; i < notes.length(); i++) if (n.equals(notes.optString(i))) return;
        notes.put(clip(n, NOTE));
        while (notes.length() > NOTES) notes.remove(0);
    }
    public synchronized boolean isEmpty() { return pages.isEmpty(); }
    public synchronized int size() { return pages.size(); }
    /** The pages, oldest first; all but the newest ten carry a shorter start of their words. */
    public synchronized JSONArray json() {
        JSONArray out = new JSONArray();
        int i = 0, n = pages.size();
        for (JSONObject page : pages.values()) {
            JSONObject copy = copy(page);
            if (n - i > 10 && copy.has("start")) put(copy, "start", clip(copy.optString("start"), OLD_WORDS));
            out.put(copy); i++;
        }
        return out;
    }
    /** An address as one page: http(s) only, without its #fragment and a trailing slash. */
    public static String key(String url) {
        String u = url == null ? "" : url.strip();
        if (!u.startsWith("http://") && !u.startsWith("https://")) return "";
        int hash = u.indexOf('#'); if (hash >= 0) u = u.substring(0, hash);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }
    private static String clip(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }
}
