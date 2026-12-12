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
 * (settle); passed over, they never become an input. A hand-off stays open after its hands answer until the app releases
 * it (release): their answer to a phone job is checked before the voice says it, and a progress line has them go on
 * instead, so their next answer belongs to the same request.
 *
 * <p>The hands answer in one conversation, so a call or an answer is for the hand-off whose message they got last (target),
 * not the oldest open one: a request said over music while a job was still open (a hand-off to be checked) was paired with
 * that job, so it never went in, its calls ran on the job's words and its answer went to the job. When that last message was
 * one to be checked and a job is still open, the call or answer is the newer one's only when its words read as it (the
 * job's own steps go on meanwhile, and a lyric checked meanwhile must not take them). The app's own words (a nudge, a
 * report) are for the job, never for one being checked. A hand-off the hands act on after all takes the place of the
 * older ones (older), as a new request does. Main thread (GptLiveSession). Pure Java.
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
    /** The hand-off whose message the hands got last; null after the app's own words with no job open. */
    private Open last;

    /** A new hand-off, whose message goes to the hands now. */
    public Open add(String id, String heard, String request, boolean checking, String app) {
        Open d = new Open(id, heard, request, checking, app);
        open.addLast(d);
        last = d;
        return d;
    }
    /** A message for this hand-off went to the hands again (the app has them go on with it). */
    public void sent(Open d) { if (d != null && open.contains(d)) last = d; }
    /** The app's own words went to the hands (a nudge, a report): what they do next is for the job (the oldest open not being checked), or none. */
    public void appTurn() {
        last = null;
        for (Open d : open) if (!d.checking) { last = d; break; }
    }
    /**
     * The hand-off a call or an answer of the hands is for (text: its words, the call's arguments or the answer): the one
     * whose message they got last; while that one is still being checked and a job is open before it, the job's, unless
     * the words read more as the newer one's. Null for none (the app's own words, with no job).
     */
    Open target(String text) {
        Open t = last != null && open.contains(last) ? last : null;
        if (t == null || !t.checking) return t;
        Open job = null;
        for (Open d : open) { if (d == t) break; if (!d.checking) { job = d; break; } }
        if (job == null) return t;
        String said = VoiceTurns.bare(text);
        return overlap(said, VoiceTurns.bare(t.words())) > overlap(said, VoiceTurns.bare(job.words())) ? t : job;
    }
    /** How many two-letter pieces of a are in b. */
    private static int overlap(String a, String b) {
        int n = 0;
        for (int i = 0; i + 2 <= a.length(); i++) if (b.contains(a.substring(i, i + 2))) n++;
        return n;
    }
    /** The hand-off the hands work on now: the oldest not answered. */
    public Open head() { return open.peekFirst(); }
    public boolean isEmpty() { return open.isEmpty(); }
    /**
     * The hand-off an answer of the hands is for, still open: one that passes words over (VoiceAddress.MARK) is for the
     * newest hand-off being checked (a lyric handed off while the hands worked on a job), and so are silence and a short
     * question ("저한테 하신 말씀이에요?") right after a message to be checked: the rule has them answer it so when unsure.
     * Any other is target's. It stays open until the app releases it: the app checks a phone report before the voice says
     * it, or has the hands go on with the job, and their next answer is then for the same hand-off (one request, one spoken result).
     */
    public Open answering(String answer) {
        if (VoiceAddress.passedOver(answer)) {
            java.util.Iterator<Open> newest = open.descendingIterator();
            while (newest.hasNext()) { Open d = newest.next(); if (d.checking) return d; }
        }
        Open t = last != null && open.contains(last) ? last : null;
        if (t != null && t.checking && (answer == null || answer.isBlank() || VoiceAddress.asks(answer))) return t;
        return target(answer);
    }
    /** The hand-off is answered and done with its calls: true once, false when it was not open (closed already). */
    public boolean release(Open d) {
        if (d == null || !open.remove(d)) return false;
        calls.values().removeIf(c -> c == d);
        if (last == d) last = null;
        return true;
    }
    /**
     * A hand-off the hands acted on after all (one that was being checked): every hand-off still open before it is closed
     * now, oldest first, and given back so the voice gets a word for each, as supersede does for a new request.
     */
    public List<Open> older(Open d) {
        List<Open> closed = new ArrayList<>();
        if (d == null || !open.contains(d)) return closed;
        while (!open.isEmpty() && open.peekFirst() != d) closed.add(open.removeFirst());
        calls.values().removeIf(closed::contains);
        return closed;
    }
    public boolean isOpen(Open d) { return d != null && open.contains(d); }
    /**
     * A new request goes to the hands: every hand-off still open is closed now, oldest first, and given back so the voice
     * gets a word for each. The hands answer in one conversation, and the new message makes them answer it with what they
     * were doing, so an older hand-off left open would take the new one's answer and the new one would wait for ever.
     */
    public java.util.List<Open> supersede() {
        java.util.List<Open> closed = new ArrayList<>(open);
        open.clear(); calls.clear(); last = null;
        return closed;
    }
    /** A function call of the hands, with no words to go by: see called(callId, text). */
    public Open called(String callId) { return called(callId, ""); }
    /** A function call of the hands (text: its arguments' words): made for target's hand-off, which is given back (null: none). */
    public Open called(String callId, String text) {
        Open d = target(text);
        if (d != null && callId != null && !callId.isBlank()) calls.put(callId, d);
        return d;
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
        open.clear(); calls.clear(); last = null;
        return all;
    }
    private static String clean(String text) { return text == null ? "" : text.strip(); }
}
