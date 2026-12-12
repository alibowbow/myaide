package dev.jun.gyeot.core;

import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Carries an element over from a reading that went stale to a fresh one. Pages redraw a little all the time (a web page
 * finishing a load, the text just typed into a field), and refusing every action after that cost a round trip each time.
 * An element is carried over only when it is plainly the same one: the page is still mostly the same, and exactly one
 * element of the same kind, with the same label, sits about where it was. Anything less certain is refused as before.
 */
public final class ScreenMatch {
    /** Share of the earlier labels still on screen for it to count as the same page. */
    private static final double SAME_PAGE = 0.5;
    /** How far an element may have moved, as a share of the screen's longer side. */
    private static final double NEAR = 0.15;
    private ScreenMatch() {}

    /** The id in after of the element id in before, or null when it is not plainly the same element on the same page. */
    public static String find(JSONArray before, String id, JSONArray after, int width, int height) {
        JSONObject wanted = element(before, id);
        if (wanted == null || after == null) return null;
        if (!samePage(before, after)) return null;
        boolean input = "input".equals(wanted.optString("role"));
        String text = wanted.optString("text"), desc = wanted.optString("desc");
        // An unlabeled control cannot be told apart from its neighbours; a field may have new text, so it goes by place.
        if (!input && text.isEmpty() && desc.isEmpty()) return null;
        int[] box = bounds(wanted); if (box == null) return null;
        double reach = Math.max(width, height) * NEAR;
        String found = null; int matches = 0;
        for (int i = 0; i < after.length(); i++) {
            JSONObject candidate = after.optJSONObject(i); if (candidate == null) continue;
            if (!wanted.optString("role").equals(candidate.optString("role"))) continue;
            int[] other = bounds(candidate); if (other == null) continue;
            boolean same = input ? desc.equals(candidate.optString("desc")) && overlap(box, other) >= 0.5
                : text.equals(candidate.optString("text")) && desc.equals(candidate.optString("desc")) && distance(box, other) <= reach;
            if (!same) continue;
            matches++; found = candidate.optString("id");
        }
        return matches == 1 ? found : null;
    }
    /** Where an element went in a fresher reading: from its id in the reading the model named, to its id now, and how it was known. */
    public record Rebind(String from, String to, String how) {
        public JSONObject json() { return Jsons.obj("from", from, "to", to, "how", how); }
    }
    /**
     * The element id in before, found again in after, or null. Pages redraw while the model decides (YouTube's search page fills
     * in its suggestions under a tap on its ↖ button), and each refusal cost the voice a spoken round trip on the drive. In order:
     * - same_node: sameNode is the key in after of the very view behind it (PhoneService compares the live nodes). It counts
     *   only while it shows what it showed then (role, text and description; a field by its description, its typed text may
     *   change): a list row recycled for another item shows other words, and is not it. A control that carries no words of
     *   its own, or the same words as others on the page (a row's ↖, ⋮, 삭제, 보내기), shows the same in a recycled row: it
     *   counts only while the words beside it in its row are the same too. The drive's ↖ of '한로로 입춘', its view reused
     *   for '한로로 입춘 가사' as the suggestions filled in, filled the box with the wrong words.
     * - same: the strict match (find): the page mostly the same, one element of that kind and label about where it was.
     * - similar: one element, and only one, that a recorded macro would take for it by its words or view id (Macros.score's
     *   "same" identity) with the very same text and description. An unlabeled control goes by its view id there; two alike
     *   are never told apart this way.
     * before and after are readings with their screen size, and the view id, class and place each element has (PhoneService's
     * enriched reading, never a model's). A disabled or password element is left to the caller, which refuses it as before.
     */
    public static Rebind resolve(JSONObject before, String id, JSONObject after, String sameNode) {
        JSONArray was = before == null ? null : before.optJSONArray("elements"), now = after == null ? null : after.optJSONArray("elements");
        JSONObject wanted = element(was, id);
        if (wanted == null || now == null) return null;
        if (sameNode != null && !sameNode.isEmpty()) {
            JSONObject node = element(now, sameNode);
            if (node != null && sameWords(wanted, node) && (unique(was, wanted) || row(was, wanted).equals(row(now, node)))) return new Rebind(id, sameNode, "same_node");
        }
        int[] size = Macros.ints(after.optJSONArray("screen"), 2);
        String strict = find(was, id, now, size[0], size[1]);
        if (strict != null) return new Rebind(id, strict, "same");
        Macros.Target want = Macros.element(before, id);
        if (want == null || !want.named()) return null;
        String found = null; int alike = 0;
        for (int i = 0; i < now.length(); i++) {
            JSONObject candidate = now.optJSONObject(i); if (candidate == null) continue;
            int[] scored = Macros.score(want, candidate, size);
            if (scored == null || scored[1] != 2 || !sameWords(wanted, candidate)) continue;
            alike++; found = candidate.optString("id");
        }
        return alike == 1 ? new Rebind(id, found, "similar") : null;
    }
    /** The same role and words: text and description, a field by its description only (its text is what was typed). */
    private static boolean sameWords(JSONObject a, JSONObject b) {
        if (!a.optString("role").equals(b.optString("role")) || !a.optString("desc").equals(b.optString("desc"))) return false;
        return "input".equals(a.optString("role")) || a.optString("text").equals(b.optString("text"));
    }
    /** The element carries words of its own that no other element of its kind on the page carries. */
    private static boolean unique(JSONArray elements, JSONObject wanted) {
        if (wanted.optString("text").isEmpty() && wanted.optString("desc").isEmpty()) return false;
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject other = elements.optJSONObject(i);
            if (other != null && other != wanted && !other.optString("id").equals(wanted.optString("id")) && sameWords(wanted, other)) return false;
        }
        return true;
    }
    /** The words of the other elements in the element's row (sharing at least half the height of the lower one). */
    private static Set<String> row(JSONArray elements, JSONObject at) {
        Set<String> words = new HashSet<>();
        int[] box = bounds(at); if (box == null) return words;
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject other = elements.optJSONObject(i);
            if (other == null || other.optString("id").equals(at.optString("id"))) continue;
            int[] b = bounds(other); if (b == null) continue;
            int shared = Math.min(box[3], b[3]) - Math.max(box[1], b[1]), lower = Math.min(box[3] - box[1], b[3] - b[1]);
            if (lower <= 0 || shared * 2 < lower) continue;
            String label = (other.optString("text") + " " + other.optString("desc")).strip();
            if (!label.isEmpty() && !"input".equals(other.optString("role"))) words.add(label);
        }
        return words;
    }
    static JSONObject element(JSONArray elements, String id) {
        for (int i = 0; elements != null && i < elements.length(); i++) { JSONObject element = elements.optJSONObject(i); if (element != null && id.equals(element.optString("id"))) return element; }
        return null;
    }
    /** At least half of the earlier labels are still there. */
    static boolean samePage(JSONArray before, JSONArray after) {
        Set<String> was = labels(before), now = labels(after);
        if (was.isEmpty()) return false;
        int kept = 0; for (String label : was) if (now.contains(label)) kept++;
        return kept >= was.size() * SAME_PAGE;
    }
    private static Set<String> labels(JSONArray elements) {
        Set<String> labels = new HashSet<>();
        for (int i = 0; elements != null && i < elements.length(); i++) {
            JSONObject element = elements.optJSONObject(i); if (element == null) continue;
            String label = element.optString("text") + "\u0000" + element.optString("desc");
            if (label.length() > 1) labels.add(label);
        }
        return labels;
    }
    private static int[] bounds(JSONObject element) {
        JSONArray box = element.optJSONArray("bounds");
        if (box == null || box.length() != 4) return null;
        return new int[]{box.optInt(0), box.optInt(1), box.optInt(2), box.optInt(3)};
    }
    private static double distance(int[] a, int[] b) { return Math.hypot((a[0] + a[2]) / 2.0 - (b[0] + b[2]) / 2.0, (a[1] + a[3]) / 2.0 - (b[1] + b[3]) / 2.0); }
    /** Intersection over union of two boxes. */
    private static double overlap(int[] a, int[] b) {
        long w = Math.max(0, Math.min(a[2], b[2]) - Math.max(a[0], b[0])), h = Math.max(0, Math.min(a[3], b[3]) - Math.max(a[1], b[1]));
        long inter = w * h, union = (long) (a[2] - a[0]) * (a[3] - a[1]) + (long) (b[2] - b[0]) * (b[3] - b[1]) - inter;
        return union <= 0 ? 0 : (double) inter / union;
    }
}
