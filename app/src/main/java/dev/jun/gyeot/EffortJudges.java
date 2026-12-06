package dev.jun.gyeot;

import dev.jun.gyeot.core.EffortJudge;
import dev.jun.gyeot.core.Reasoning;
import dev.jun.gyeot.core.WorkBook;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 생각 깊이 자동 on the phone: the request's start goes to a free model (Groq's GPT OSS 20B, else NVIDIA) and its rating becomes
 * the level (core/EffortJudge). At most EffortJudge.WAIT_MS: a judge that is late, refused or unreadable leaves the level chosen
 * by hand, and the request goes on. Blocking; never on the main thread.
 */
final class EffortJudges {
    private EffortJudges() {}
    /** The level the judge chose, its grade, how long it took and who judged; null when it could not. */
    record Verdict(String level, String grade, long ms, String by) {
        /** The note under the answer: "생각 깊이 자동 · 어려움 → 높음 · Groq 0.4초". */
        String note(String levelLabel) { return "생각 깊이 자동 · " + EffortJudge.gradeLabel(grade) + " → " + levelLabel + " · " + by + " " + String.format(java.util.Locale.ROOT, "%.1f초", ms / 1000.0); }
    }
    /** For tests: a judge in place of the network (request text → the judge's raw answer). */
    static volatile java.util.function.Function<String, String> fake;
    static boolean available(AppStore store) { return fake != null || store.groq.connected() || store.nim.connected(); }
    /** The judge's rating of a request (its four probabilities), how long it took and who judged; null when it could not. */
    record Rating(double[] p, long ms, String by) {}
    static Verdict judge(AppStore store, String request, String where, Reasoning.Profile profile, String surface) {
        if (profile == null || EffortJudge.ladder(profile.efforts).isEmpty()) return null;
        Rating r = rate(store, request, where, surface);
        return r == null ? null : verdict(r, profile);
    }
    /** The level this rating gives on this model (a member's fallback model has its own ladder); null when it has no levels. */
    static Verdict verdict(Rating r, Reasoning.Profile profile) {
        if (r == null || profile == null) return null;
        String level = EffortJudge.decide(r.p(), profile.efforts, profile.defaultEffort);
        return level.isEmpty() ? null : new Verdict(level, EffortJudge.grade(r.p()), r.ms(), r.by());
    }
    static Rating rate(AppStore store, String request, String where, String surface) {
        if (request == null || request.isBlank() || !available(store)) return null;
        long begun = System.nanoTime();
        AtomicReference<Runnable> stop = new AtomicReference<>();
        String input = EffortJudge.input(request, where);
        String by = fake != null ? "테스트" : store.groq.connected() ? "Groq" : "NVIDIA";
        CompletableFuture<String> asked = CompletableFuture.supplyAsync(() -> {
            try {
                if (fake != null) return fake.apply(input);
                if (store.groq.connected()) {
                    String text = GroqWork.chat(EffortJudge.MODEL, EffortJudge.instructions(), input, "low", EffortJudge.WAIT_MS, stop);
                    UsageLedger.count(store, surface, WorkBook.GROQ, EffortJudge.MODEL, GroqWork.USED.get());
                    return text;
                }
                WorkClient.Result r = NimClient.complete(store.nim, store.nim.generation(), BuddyTalk.NIM_MODEL, EffortJudge.instructions(), input, () -> {}, stop);
                UsageLedger.count(store, surface, WorkBook.NIM, BuddyTalk.NIM_MODEL, r.usage);
                return r.text;
            } catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        });
        String answer;
        try { answer = asked.get(EffortJudge.WAIT_MS, TimeUnit.MILLISECONDS); }
        catch (Exception lateOrRefused) {
            Runnable s = stop.get(); if (s != null) try { s.run(); } catch (RuntimeException ignored) {}
            asked.cancel(true);
            return null;
        }
        double[] p = EffortJudge.parse(answer);
        return p == null ? null : new Rating(p, (System.nanoTime() - begun) / 1_000_000, by);
    }
}
