package dev.jun.gyeot;

import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.DecisionPicture;
import dev.jun.gyeot.core.DecisionStats;
import dev.jun.gyeot.core.OpenRouterDecisions;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Every decision call on this phone, kept (core/DecisionStats: 준, 2026-12-08 "실제 사용 데이터를 기반으로 각 모델의 성능을
 * 기록"): files/decisions/log.jsonl, one line a call, the last DecisionStats.KEPT lines. Written on its own thread (never the
 * main one); read once a process, then kept in memory. A call cancelled by 준 (멈춰, a new utterance) is not counted: it said
 * nothing of the model. watched() wraps any judge's client so 음성조작, the phone steps, 퍼레 반응 and 디시전 테스트 are
 * counted the same way.
 */
final class DecisionLog {
    private final File file; private final Runnable changed;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-decision-log"); t.setDaemon(true); return t; });
    private final List<DecisionStats.Call> calls = new ArrayList<>();
    private volatile boolean loaded; private int written;
    /** Goes up with each call counted (pages redraw on it). */
    volatile int version;

    DecisionLog(File root, Runnable changed) { this.file = new File(new File(root, "decisions"), "log.jsonl"); this.changed = changed; }

    /** Reads the kept lines once (off the main thread). */
    void load() { io.execute(this::read); }
    private void read() {
        if (loaded) return;
        List<DecisionStats.Call> got = List.of();
        try { if (file.exists()) got = DecisionStats.read(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)); } catch (Exception unreadable) { /* starts empty */ }
        synchronized (calls) { calls.addAll(0, got); written = got.size(); }
        loaded = true; version++;
        changed.run();
    }
    boolean loaded() { return loaded; }
    /** The calls kept, oldest first (a copy). */
    List<DecisionStats.Call> calls() { synchronized (calls) { return new ArrayList<>(calls); } }

    void record(DecisionStats.Call call) {
        synchronized (calls) { calls.add(call); while (calls.size() > DecisionStats.KEPT) calls.remove(0); }
        version++;
        io.execute(() -> {
            read();
            try {
                File dir = file.getParentFile(); if (dir != null) dir.mkdirs();
                List<DecisionStats.Call> all;
                synchronized (calls) { all = new ArrayList<>(calls); }
                if (written + 1 > DecisionStats.KEPT * 3 / 2 || !file.exists()) {
                    // Rewritten whole now and then so the file stays the last KEPT lines (to a new file, then renamed).
                    StringBuilder text = new StringBuilder();
                    for (DecisionStats.Call c : all) text.append(DecisionStats.json(c)).append('\n');
                    File tmp = new File(file.getPath() + ".tmp");
                    Files.write(tmp.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
                    if (!tmp.renameTo(file)) Files.write(file.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
                    written = all.size();
                } else {
                    Files.write(file.toPath(), (DecisionStats.json(call) + "\n").getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                    written++;
                }
            } catch (Exception unwritable) { /* kept in memory for this process */ }
            changed.run();
        });
    }

    /** For tests: what has been written (waits for the writer). */
    void flush() { try { io.submit(() -> {}).get(); } catch (Exception ignored) {} }

    /**
     * A judge's client that counts each call: where it came from, the judge and model asked, how long, whether an answer came
     * (with its move's confidence), whether a picture went, the model and provider that served it and the cost, when said.
     */
    static DecisionPhone.Client watched(AppStore store, String where, String judge, String model, DecisionPhone.Client client) {
        if (client == null) return null;
        return body -> {
            long started = System.nanoTime(), at = System.currentTimeMillis();
            boolean picture = DecisionPicture.has(body);
            try {
                JSONObject answer = client.decide(body);
                long ms = (System.nanoTime() - started) / 1_000_000;
                boolean sentPicture = picture && (answer == null || !answer.has(DecisionPicture.REFUSED_KEY));
                store.decisionLog.record(new DecisionStats.Call(at, where, judge, model, answer == null ? "" : answer.optString("model"),
                    answer == null ? "" : answer.optString("provider"), ms, answer != null, answer == null ? "답 없음" : "",
                    DecisionStats.moveConfidence(answer), sentPicture, OpenRouterDecisions.cost(answer)));
                return answer;
            } catch (CancellationException stopped) { throw stopped; }
            catch (Exception failed) {
                if (Thread.currentThread().isInterrupted()) throw failed;
                long ms = (System.nanoTime() - started) / 1_000_000;
                String why = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
                if (why.length() > 160) why = why.substring(0, 160) + "…";
                store.decisionLog.record(new DecisionStats.Call(at, where, judge, model, "", "", ms, false, why, Double.NaN, picture, Double.NaN));
                throw failed;
            }
        };
    }
}
