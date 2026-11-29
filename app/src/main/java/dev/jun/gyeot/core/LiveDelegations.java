package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The requests GPT-Live handed off, oldest first, each answered by its hands' next answer, and which hand-off each of the
 * hands' function calls was made for. The app used to know only the last words it heard: GPT-Live's spoken preface closes
 * the input before the hands' first call, so every phone_task and every back or home step waited up to 1.5 s for "the
 * user's words" that never came (log: '말을 기다리는 중 · 최대 1.5초', back 2,071 ms for a 50 ms step), then ran on stale
 * words, and a song's line heard meanwhile could have become the task. A call now carries its hand-off's own words
 * (Open.words). A hand-off to be checked (VoiceAddress.Lane.CHECK) keeps its words until the hands act on it or answer it
 * (settle); passed over, they never become an input. Main thread (GptLiveSession). Pure Java.
 */
public final class LiveDelegations {
    /**
     * One hand-off: GPT-Live's id for it, the user's words it came from (heard), the request as the voice put it, whether
     * it waits to be checked, and the app whose sound played then ("" when none or unknown).
     */
    public static final class Open {
        public final String id, request, app;
        private String heard;
        private boolean checking;
        Open(String id, String heard, String request, boolean checking, String app) {
            this.id = id; this.heard = clean(heard); this.request = clean(request); this.checking = checking; this.app = clean(app);
        }
        public String heard() { return heard; }
        public boolean checking() { return checking; }
        /**
         * The user's words for this hand-off, for a phone task's goal and the gate that reads it: what was heard, or the
         * voice's request when it says more (a request said over two turns, the first of which GPT-Live let pass), or both.
         */
        public String words() {
            if (heard.isEmpty()) return request;
            if (request.isEmpty()) return heard;
            String h = VoiceTurns.bare(heard), r = VoiceTurns.bare(request);
            if (h.contains(r)) return heard;
            if (r.contains(h)) return request;
            return heard + "\n" + request;
        }
    }
    private final ArrayDeque<Open> open = new ArrayDeque<>();
    private final Map<String, Open> calls = new HashMap<>();

    public Open add(String id, String heard, String request, boolean checking, String app) {
        Open d = new Open(id, heard, request, checking, app);
        open.addLast(d);
        return d;
    }
    /** The hand-off the hands work on now: the oldest not answered. */
    public Open head() { return open.peekFirst(); }
    public boolean isEmpty() { return open.isEmpty(); }
    /** The hands answered: their answer is the oldest hand-off's, which is done with its calls. */
    public Open answered() {
        Open d = open.pollFirst();
        if (d != null) calls.values().removeIf(c -> c == d);
        return d;
    }
    /** A function call of the hands: it is made for the hand-off they work on now. */
    public void called(String callId) {
        Open d = open.peekFirst();
        if (d != null && callId != null && !callId.isBlank()) calls.put(callId, d);
    }
    /** The hand-off a call was made for, while it is open; null for a call made for none (the app's own words). */
    public Open of(String callId) { return callId == null ? null : calls.get(callId); }
    /** More words of the turn the newest hand-off to be checked came from: they are its words now. */
    public void heard(String words) {
        Open d = open.peekLast();
        if (d != null && d.checking && words != null && !words.isBlank()) d.heard = words.strip();
    }
    /** The hands acted on a hand-off or answered it: one being checked is an ordinary one now, and its words go in (once). Null otherwise. */
    public String settle(Open d) {
        if (d == null || !d.checking) return null;
        d.checking = false;
        return d.heard;
    }
    /** Every open hand-off, oldest first, now closed (the hands are gone). */
    public List<Open> clear() {
        List<Open> all = new ArrayList<>(open);
        open.clear(); calls.clear();
        return all;
    }
    private static String clean(String text) { return text == null ? "" : text.strip(); }
}
