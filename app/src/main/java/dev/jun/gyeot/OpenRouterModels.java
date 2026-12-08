package dev.jun.gyeot;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import dev.jun.gyeot.core.DecisionBench;
import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.DecisionPicture;
import dev.jun.gyeot.core.DecisionRegistry;
import dev.jun.gyeot.core.DecisionStats;
import dev.jun.gyeot.core.OpenRouterCatalog;
import dev.jun.gyeot.core.OpenRouterDecisions;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * OpenRouter's models on the phone (준, 2026-12-08: OpenRouter 통합 및 AI 모델 자동 갱신): the catalog read with OpenRouter's
 * models API and kept (core/OpenRouterCatalog: files/openrouter/catalog.json, the last good list kept when a read fails), synced
 * when the key is saved, at the app's start when the last sync is older than its interval, every 6 hours by default (a
 * JobScheduler job that waits for a network, so a sync missed offline runs when the network is back), and when 준 asks;
 * OpenRouter 디시전 — the model its mode picks (DecisionRegistry), its client (core/OpenRouterDecisions) — and 디시전 테스트
 * runs of any judge (DecisionBench's ten phone screens) kept by model (files/openrouter/bench.json). Discovered endpoints enter a persistent, budgeted evaluation queue.
 */
final class OpenRouterModels {
    static final int JOB = 4701;
    static final String SYNC_HOURS = "openrouterSyncHours", AUTO_BENCH = "openrouterAutoBench", VERIFIED_ONLY = "openrouterVerifiedOnly",
        MODE = "openrouterDecisionMode", MODEL = "openrouterDecisionModel";
    static final int[] HOURS = {6, 12, 24, 0};

    private final AppStore store; private final File dir; private final Runnable changed;
    private final ExecutorService net = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gyeot-openrouter-models"); t.setDaemon(true); return t; });
    volatile OpenRouterCatalog.Kept kept = OpenRouterCatalog.Kept.none();
    volatile Map<String, DecisionRegistry.Bench> bench = Map.of();
    volatile boolean loaded; volatile String benching = "";
    private final java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean();
    boolean syncing() { return running.get(); }
    /** Goes up with each change (pages redraw on it). */
    volatile int version;

    OpenRouterModels(AppStore store, File root, Runnable changed) { this.store = store; this.dir = new File(root, "openrouter"); this.changed = changed; }

    /** Reads the kept catalog and test results once (off the main thread). */
    void load() { net.execute(this::read); }
    private synchronized void read() {
        if (loaded) return;
        try { File f = new File(dir, "catalog.json"); if (f.exists()) kept = OpenRouterCatalog.kept(text(f)); } catch (Exception unreadable) { /* synced again */ }
        try {
            File f = new File(dir, "bench.json");
            if (f.exists()) {
                JSONObject o = new JSONObject(text(f)); Map<String, DecisionRegistry.Bench> got = new LinkedHashMap<>();
                for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); DecisionRegistry.Bench b = DecisionRegistry.bench(o.optJSONObject(k)); if (b != null) got.put(k, b); }
                bench = got;
            }
        } catch (Exception unreadable) { /* none */ }
        loaded = true; version++; changed.run();
    }
    private static String text(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
    private void write(String name, String text) throws Exception {
        dir.mkdirs();
        File file = new File(dir, name), tmp = new File(dir, name + ".tmp");
        Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(file)) Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    // ── settings ──────────────────────────────────────────────────────────────────────────────────────────────────────────────
    int hours() { int h = store.settings.getInt(SYNC_HOURS, 6); for (int x : HOURS) if (x == h) return h; return 6; }
    void hours(Context c, int h) { store.settings.edit().putInt(SYNC_HOURS, h).apply(); schedule(c); version++; changed.run(); }
    boolean autoBench() { return store.settings.getBoolean(AUTO_BENCH, true); }
    void autoBench(boolean on) { store.settings.edit().putBoolean(AUTO_BENCH, on).apply(); version++; changed.run(); }
    boolean verifiedOnly() { return store.settings.getBoolean(VERIFIED_ONLY, false); }
    void verifiedOnly(boolean on) { store.settings.edit().putBoolean(VERIFIED_ONLY, on).apply(); version++; changed.run(); }
    String mode() { return DecisionRegistry.mode(store.settings.getString(MODE, DecisionRegistry.AUTO)); }
    String pinned() { return store.settings.getString(MODEL, ""); }
    /** A mode; a model picked by 준 (PINNED with its id). */
    void choose(String mode, String model) {
        SharedPreferences.Editor e = store.settings.edit().putString(MODE, DecisionRegistry.mode(mode));
        if (model != null) e.putString(MODEL, model);
        e.apply(); version++; changed.run();
    }

    // ── OpenRouter 디시전 ─────────────────────────────────────────────────────────────────────────────────────────────────────
    /** The model OpenRouter 디시전 uses now (a picture goes with its calls: models that read images first). */
    DecisionRegistry.Pick pick() {
        return pick("voice_intent");
    }
    DecisionRegistry.Pick pick(String taskType) { return store.intelligence.openRouterPick(mode(),taskType); }
    DecisionRegistry.Pick pickFor(String mode) { return store.intelligence.openRouterPick(mode,"voice_intent"); }
    /** The models OpenRouter 디시전 can use (never Gemini's, GPT's or Liquid's own: they go direct), the best known first. */
    List<OpenRouterCatalog.Model> choices() { return DecisionRegistry.byQuality(DecisionRegistry.candidates(kept.models()), bench); }
    /** The picked model's short name for a row ("Microsoft-Decision-1.1"), "" none. */
    String pickName() {
        DecisionRegistry.Pick p = pick();
        if (p.none()) return "";
        return p.model() == null ? p.id() : OpenRouterCatalog.shortName(p.model());
    }
    /** Whether OpenRouter 디시전 can judge: the key is there and a model is picked. */
    /** Whether OpenRouter 디시전 can judge now: a key OpenRouter has not refused, and a model its mode picks. */
    boolean ready() { return store.openrouter.connected() && store.openrouter.downWhy().isEmpty() && !kept.decisions().isEmpty(); }

    /** OpenRouter's answer: its status (0 not reached) and body. */
    record Read(int status, JSONObject body) {}
    /** One GET of OpenRouter; tests put their own. */
    static volatile java.util.function.BiFunction<String, String, Read> reader = OpenRouterModels::get;
    private static Read get(String url, String key) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (key != null && !key.isBlank()) headers.put("Authorization", "Bearer " + key.strip());
        headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange r = OpenAiAccount.Http.open("GET", url, headers, null, 30_000, null)) {
            String text = OpenAiAccount.Http.read(r.body, 32 * 1024 * 1024);
            JSONObject json; try { json = new JSONObject(text); } catch (Exception notJson) { json = new JSONObject(); }
            return new Read(r.status, json);
        } catch (Exception unreachable) { return new Read(0, null); }
    }
    /** One decision POST; tests put their own: (key, request) → status and body. */
    private static final java.util.function.BiFunction<String,JSONObject,Read> NETWORK = (key,body) -> post(key,body,null);
    static volatile java.util.function.BiFunction<String, JSONObject, Read> poster = NETWORK;
    private static Read post(String key, JSONObject request, AtomicReference<Runnable> cancel) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + key.strip());
        headers.put("Content-Type", "application/json"); headers.put("Accept", "application/json");
        try (OpenAiAccount.Http.Exchange r = OpenAiAccount.Http.open("POST", OpenRouterDecisions.ENDPOINT, headers, request.toString().getBytes(StandardCharsets.UTF_8), GeminiDecisions.TIMEOUT_MS, cancel, true)) {
            String text = OpenAiAccount.Http.read(r.body, 2 * 1024 * 1024);
            JSONObject json; try { json = new JSONObject(text); } catch (Exception notJson) { json = new JSONObject(); }
            return new Read(r.status, json);
        } catch (Exception unreachable) { return new Read(0, null); }
    }

    /** OpenRouter 디시전's client for a model (a picture left out for a model that reads none; one refused is asked without). */
    DecisionPhone.Client client(String key, String model) { return client(key,model,null); }
    DecisionPhone.Client client(String key, String model, AtomicReference<Runnable> cancel) {
        OpenRouterCatalog.Model m = kept.byId(model);
        boolean images = m == null || m.takes("image");
        return body -> {
            try { return decide(key, model, images ? body : DecisionPicture.without(body), cancel); }
            catch (DecisionPicture.Refused refused) {
                // 401 ("User not found."): the 디시전 waits, and the key's own answer (free) tells whether OpenRouter does not know the
                // key, knows it as a management key, or knows it and only the 디시전 refused it (OpenRouterAccount.decisionRefused:
                // one phone log line with the key's last four; the page, the menus and 음성조작 say which).
                if (refused.status == 401) store.openrouter.decisionRefused(key, refused.getMessage(), store::phoneLog);
                throw refused;
            }
        };
    }
    static JSONObject decide(String key, String model, JSONObject body) throws Exception {
        return decide(key,model,body,null);
    }
    static JSONObject decide(String key, String model, JSONObject body, AtomicReference<Runnable> cancel) throws Exception {
        if (key == null || key.isBlank()) throw new IllegalStateException("OpenRouter API 키가 없어요");
        if (model == null || model.isBlank()) throw new IllegalStateException("OpenRouter 디시전 모델을 고르지 않았어요");
        return DecisionPicture.send("openrouter:" + model, body, sent -> {
            JSONObject request = OpenRouterDecisions.request(sent, model);
            Read r = poster == NETWORK ? post(key,request,cancel) : poster.apply(key, request);
            if (r == null || r.status() != 200) {
                int status = r == null ? 0 : r.status();
                throw new DecisionPicture.Refused(status, OpenRouterDecisions.refusal(status, OpenRouterDecisions.error(r == null ? null : r.body())));
            }
            return OpenRouterDecisions.answers(r.body());
        });
    }
    /** The client for 폰 조작 and 음성조작, counted in DecisionLog; null when it cannot judge. */
    DecisionPhone.Client judge(String where) {
        String key = store.openrouter.key();
        DecisionRegistry.Pick p = pick();
        if (key.isBlank() || p.none() || store.openrouter.rejected() || store.openrouter.decisionsDown()) return null;
        return DecisionLog.watched(store, where, DecisionRegistry.OPENROUTER, p.id(), client(key, p.id()));
    }

    // ── sync ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────
    /** A sync in the background (why: 키를 넣어서, 앱 시작, 직접 …); one at a time. */
    void sync(String why) { net.execute(() -> syncNow(why)); }
    /** Waits for the work queued before it (tests: a sync a screen started has ended before the next is asked). */
    void drained() throws Exception { net.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS); }
    /** A sync on this thread (the job's): the three reads, paged; the last good list kept on a failure. */
    boolean syncNow(String why) {
        read();
        if (!running.compareAndSet(false, true)) return false;
        version++; changed.run();
        String key = store.openrouter.key();
        long now = System.currentTimeMillis();
        boolean ok = false;
        try {
            List<OpenRouterCatalog.Model> all = pages(OpenRouterCatalog.ALL, key), decisions = pages(OpenRouterCatalog.DECISIONS, key), extractions;
            try { extractions = pages(OpenRouterCatalog.EXTRACTIONS, key); } catch (Exception notServed) { extractions = List.of(); }
            OpenRouterCatalog.Kept before = kept;
            OpenRouterCatalog.Kept after = OpenRouterCatalog.synced(before, OpenRouterCatalog.together(all, decisions, extractions), now);
            write("catalog.json", OpenRouterCatalog.json(after).toString());
            kept = after; ok = true;
            int added = 0; for (OpenRouterCatalog.Change c : after.changes()) if (c.at() == now && !"first".equals(c.kind())) added++;
            store.phoneLog("● OpenRouter 모델 목록 · " + why + " · " + after.models().size() + "개 (디시전 " + after.decisions().size() + "개)" + (added > 0 ? " · 바뀐 것 " + added + "개" : ""));
            updateEvaluations();
        } catch (Exception failed) {
            String said = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
            kept = OpenRouterCatalog.failed(kept, said, now);
            try { write("catalog.json", OpenRouterCatalog.json(kept).toString()); } catch (Exception ignored) {}
            store.phoneLog("  · OpenRouter 모델 목록을 읽지 못함 · " + said + " · 지난 목록을 그대로 써요");
        } finally { running.set(false); version++; changed.run(); }
        return ok;
    }
    private List<OpenRouterCatalog.Model> pages(String query, String key) throws Exception {
        List<OpenRouterCatalog.Model> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String url = OpenRouterCatalog.url(query, 0); int offset = 0;
        while (!url.isEmpty()) {
            seen.add(url);
            // The list is public: read without the key (no charge can come of it, the key goes only with decisions).
            Read r = reader.apply(url, "");
            if (r == null || r.status() != 200 || r.body() == null) {
                int status = r == null ? 0 : r.status();
                throw new java.io.IOException(status == 0 ? "OpenRouter에 닿지 못했어요" : "OpenRouter 모델 목록 HTTP " + status + " " + OpenRouterDecisions.error(r.body()));
            }
            OpenRouterCatalog.Page page = OpenRouterCatalog.page(r.body(), url);
            out.addAll(page.models());
            String next = OpenRouterCatalog.after(page, url, offset, seen);
            offset += page.models().size();
            url = next;
        }
        return out;
    }

    void evaluateNow() { net.execute(() -> { updateEvaluations(); version++; changed.run(); }); }
    void updateEvaluations() {
        try { store.intelligence.discover(); store.intelligence.evaluate(); }
        catch (Exception failed) { store.phoneLog("평가 대기열 · " + failed.getClass().getSimpleName()); }
    }

    // ── 디시전 테스트 ─────────────────────────────────────────────────────────────────────────────────────────────────────────
    /** A test run in the background (준 pressed 테스트): the ten screens asked of a judge's model, the result kept. */
    void bench(String judge, String model, DecisionPhone.Client client, Runnable done) {
        if (!benching.isEmpty() || client == null) return;
        benching = model; version++; changed.run();
        net.execute(() -> { try { runBench(judge, model, client, null); } finally { benching = ""; version++; changed.run(); if (done != null) done.run(); } });
    }
    private DecisionRegistry.Bench runBench(String judge, String model, DecisionPhone.Client client, java.util.function.BooleanSupplier stop) {
        store.intelligence.discover();
        String revision=store.intelligence.benchRevision(judge,model);
        List<DecisionBench.Scenario> all = DecisionBench.scenarios();
        List<DecisionBench.Result> results = new ArrayList<>();
        List<Long> times = new ArrayList<>(); double cost = 0; boolean costed = false;
        DecisionPhone.Client counted = DecisionLog.watched(store, DecisionStats.BENCH, judge, model, client);
        for (DecisionBench.Scenario one : all) {
            if (stop != null && stop.getAsBoolean()) break;
            long started = System.nanoTime(); DecisionBench.Result r;
            try {
                JSONObject answer = counted.decide(one.request());
                JSONObject next = answer.optJSONObject("answers") == null ? null : answer.optJSONObject("answers").optJSONObject("next");
                r = DecisionBench.score(one, next == null ? "" : next.optString("choice"), next == null ? 0 : next.optDouble("confidence", 0), (System.nanoTime() - started) / 1_000_000, null);
                double c = OpenRouterDecisions.cost(answer); if (!Double.isNaN(c)) { cost += c; costed = true; }
            } catch (Exception e) { r = DecisionBench.score(one, "", 0, (System.nanoTime() - started) / 1_000_000, e.getMessage() == null ? "오류" : e.getMessage()); }
            results.add(r);
            if (r.error().isEmpty()) times.add(r.ms());
        }
        store.intelligence.manualBaseline(judge,model,revision,results);
        int right = 0; for (DecisionBench.Result r : results) if (r.right()) right++;
        java.util.Collections.sort(times);
        DecisionRegistry.Bench b = new DecisionRegistry.Bench(right, results.size(), DecisionStats.percentile(times, 50), costed ? cost : Double.NaN, System.currentTimeMillis());
        Map<String, DecisionRegistry.Bench> next = new LinkedHashMap<>(bench); next.put(model, b); bench = next;
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, DecisionRegistry.Bench> e : next.entrySet()) o.put(e.getKey(), DecisionRegistry.json(e.getValue()));
            write("bench.json", o.toString());
        } catch (Exception unwritable) { /* kept in memory */ }
        store.phoneLog("● 디시전 테스트 · " + model + " · " + DecisionBench.summary(results));
        version++; changed.run();
        return b;
    }

    // ── schedule ──────────────────────────────────────────────────────────────────────────────────────────────────────────────
    /** The sync job as the settings say: every hours() while the key is there, none otherwise. Never set again while kept as is. */
    void schedule(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class); if (jobs == null) return;
        try {
            int h = hours();
            boolean directEvaluation=(autoBench() && store.intelligence.hasFreeGemini()) || store.intelligence.limit(DecisionIntelligence.EVAL,0)>0;
            if ((!store.openrouter.connected() && !directEvaluation) || h <= 0) { if (jobs.getPendingJob(JOB) != null) jobs.cancel(JOB); return; }
            JobInfo pending = jobs.getPendingJob(JOB);
            long every = h * 3_600_000L;
            if (pending != null && pending.isPeriodic() && pending.getIntervalMillis() == every) return;
            JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, OpenRouterJob.class)).setPeriodic(every, Math.min(every / 4, 3_600_000L))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build();
            jobs.schedule(job);
        } catch (RuntimeException refused) { /* the next app start sets it */ }
    }
    /** At the app's start: the job as the settings say, and a sync now when the last good one is older than its interval. */
    void started(Context c) {
        read();
        schedule(c);
        if (store.openrouter.connected() && OpenRouterCatalog.due(kept, hours() * 3_600_000L, System.currentTimeMillis())) syncNow("앱 시작 · 목록이 오래됨");
        else updateEvaluations();
    }
}
