package dev.jun.gyeot;

import static dev.jun.gyeot.core.Jsons.*;
import static dev.jun.gyeot.core.ModelIntelligenceProfile.*;

import android.content.Context;
import android.content.SharedPreferences;

import dev.jun.gyeot.core.*;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;

/** Per-install routing state. Secrets are used only by the selected client's transport. */
final class DecisionIntelligence {
    static final String TASK = "decisionTaskUsd",
            DAY = "decisionDayUsd",
            MONTH = "decisionMonthUsd",
            EVAL = "decisionEvaluationDayUsd";
    static final String FREE = "decisionFreeOnly", PAID = "decisionAllowPaidAuto";
    private final AppStore store;
    private final Context context;
    private final SharedPreferences state;
    private final LinkedHashMap<String, JSONObject> traces = new LinkedHashMap<>();
    private final java.util.Map<String, Double> taskSpend = new java.util.WeakHashMap<>();
    private final DecisionEvaluationQueue queue;
    /**
     * Real outcomes, kept apart from the traces (those keep only the last TRACE_LIMIT decisions for the Decision Center): one row
     * per model build and task type, {right, total, r0..r4, n0..n4, tw, tt} — verified decisions, their confidence bins, and
     * whole tasks that ended (tw achieved of tt). A decision is counted once; a later correction moves it, never adds it again.
     */
    private final JSONObject outcomes;
    private DecisionTrials trials;
    private ExternalBench published;

    /** assets/decision-bench/external.tsv, read once (none when it cannot be read). */
    private ExternalBench external() {
        ExternalBench p = published;
        if (p != null) return p;
        try (var in = context.getAssets().open("decision-bench/external.tsv")) {
            p = ExternalBench.read(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception unreadable) {
            p = ExternalBench.none();
        }
        return published = p;
    }
    private static final int TRACE_LIMIT = 256;
    private static final Set<String> CHOICE = Set.of("choice");
    private static final String OR = DecisionChoice.OPENROUTER;

    DecisionIntelligence(AppStore store, Context context) {
        this.store = store;
        this.context = context;
        state = context.getSharedPreferences("decisionIntelligence1", Context.MODE_PRIVATE);
        DecisionEvaluationQueue q;
        try {
            q = new DecisionEvaluationQueue(state.getString("queue", "{}"));
        } catch (Exception damaged) {
            q = DecisionEvaluationQueue.empty();
        }
        queue = q;
        try {
            var list = new org.json.JSONArray(state.getString("traces", "[]"));
            for (int i = 0; i < list.length(); i++) {
                var t = list.optJSONObject(i);
                if (t != null) traces.put(t.optString("decisionId"), t);
            }
        } catch (Exception unreadable) {
            /* Older diagnostic history is optional. */
        }
        JSONObject kept;
        try {
            kept = new JSONObject(state.getString("outcomes", "{}"));
        } catch (Exception damaged) {
            kept = obj();
        }
        outcomes = kept;
        // Traces judged before the ledger existed (0.4.820~0.4.837): folded in once, so nothing measured is lost.
        boolean folded = false;
        for (var t : traces.values())
            if (t.opt("verified") instanceof Boolean v && !t.has("counted")) {
                count(t, null, v);
                folded = true;
            }
        if (folded) saveLedger();
    }

    private static String ledgerKey(String canonical, String revision, String task) {
        return canonical + "\u001f" + revision + "\u001f" + task;
    }

    private JSONObject ledgerRow(JSONObject t) {
        String key = ledgerKey(t.optString("canonical"), t.optString("revision"), t.optString("taskType"));
        JSONObject row = outcomes.optJSONObject(key);
        if (row == null) {
            row = obj();
            put(outcomes, key, row);
        }
        return row;
    }

    private static void bump(JSONObject o, String k, long by) {
        put(o, k, Math.max(0, o.optLong(k) + by));
    }

    /** One decision's verification into the ledger: new (before null), or moved by a correction (before the other way). */
    private void count(JSONObject t, Boolean before, boolean after) {
        if (before != null && before == after) return;
        JSONObject row = ledgerRow(t);
        double raw = t.optDouble("confidence", Double.NaN);
        String bin = Double.isFinite(raw) ? String.valueOf(Math.max(0, Math.min(4, (int) (raw * 5)))) : "";
        if (before == null) {
            bump(row, "total", 1);
            if (!bin.isEmpty()) bump(row, "n" + bin, 1);
        }
        int moved = before == null ? (after ? 1 : 0) : after ? 1 : -1;
        bump(row, "right", moved);
        if (!bin.isEmpty()) bump(row, "r" + bin, moved);
        put(row, "at", System.currentTimeMillis());
        put(t, "counted", after);
    }

    /**
     * A task ended (its goal achieved or not): once for each model build and task type that decided in it. Decisions whose own
     * check is still unknown are not marked right or wrong by it (a good step in a failed task stays unknown).
     */
    private void taskEnded(String taskId, boolean achieved) {
        if (taskId == null || taskId.isBlank()) return;
        Set<String> once = new HashSet<>();
        for (var t : traces.values()) {
            if (!taskId.equals(t.optString("taskId")) || t.has("taskCounted")) continue;
            if (!"answered".equals(t.optString("response"))) continue;
            put(t, "taskCounted", achieved);
            put(t, "taskGoalAchieved", achieved);
            String key = ledgerKey(t.optString("canonical"), t.optString("revision"), t.optString("taskType"));
            if (!once.add(key)) continue;
            JSONObject row = ledgerRow(t);
            bump(row, "tt", 1);
            if (achieved) bump(row, "tw", 1);
            put(row, "at", System.currentTimeMillis());
        }
    }

    private void saveLedger() {
        state.edit().putString("outcomes", outcomes.toString()).apply();
    }

    /** Verified decisions and ended tasks of one model (all its builds and tasks): {right, total, taskWins, taskTotal}. */
    synchronized int[] realRecord(String canonical) {
        int[] r = new int[4];
        String prefix = canonical + "\u001f";
        for (var it = outcomes.keys(); it.hasNext(); ) {
            String key = it.next();
            if (!key.startsWith(prefix)) continue;
            JSONObject row = outcomes.optJSONObject(key);
            r[0] += row.optInt("right");
            r[1] += row.optInt("total");
            r[2] += row.optInt("tw");
            r[3] += row.optInt("tt");
        }
        return r;
    }

    double limit(String key, double fallback) {
        try {
            double n = Double.parseDouble(store.settings.getString(key, ""));
            return Double.isFinite(n) && n >= 0 ? n : fallback;
        } catch (NumberFormatException unset) {
            return fallback;
        }
    }

    boolean freeOnly() {
        return store.settings.getBoolean(FREE, false)
                || DecisionRegistry.FREE_ONLY.equals(store.openrouterModels.mode());
    }

    /**
     * A task's cap when 자동 유료 호출 is on and no cap was set: two cents, about 40 browser steps of the dearest decision model
     * AIMultiple ranks first (Drex Max, $0.06 for a million input tokens; its 50 tasks cost $0.05 there). It was 0 before, so
     * turning the switch on did nothing until a cap was also typed.
     */
    static final double DEFAULT_TASK_USD = .02;

    private double budget(String choice) {
        if (freeOnly()
                || DecisionChoice.AUTO.equals(choice) && !store.settings.getBoolean(PAID, false))
            return 0;
        return limit(TASK, DecisionChoice.AUTO.equals(choice) ? DEFAULT_TASK_USD : Double.POSITIVE_INFINITY);
    }

    /** The cap a task of 자동 유료 호출 has now (the set one, or DEFAULT_TASK_USD). */
    double taskCap() {
        return limit(TASK, DEFAULT_TASK_USD);
    }

    boolean hasFreeGemini() {
        return geminiFree();
    }

    private boolean geminiFree() {
        try {
            var key = GeminiKeyRing.find(store.geminiKeys.keys(), Decisions.geminiSecret(store));
            return key != null && GeminiKeyRing.FREE.equals(key.tier());
        } catch (Exception unknown) {
            return false;
        }
    }

    private static String revision(OpenRouterCatalog.Model m) {
        return String.join(
                "|",
                m.canonical(),
                m.aliasOf(),
                String.valueOf(m.created()),
                String.valueOf(m.context()),
                new TreeSet<>(m.input()).toString(),
                new TreeSet<>(m.output()).toString(),
                new TreeSet<>(m.endpoints()).toString());
    }

    private Endpoint endpoint(
            String provider,
            String id,
            String rev,
            Set<String> media,
            long contextLength,
            Map<String, Double> price,
            boolean free,
            long quota,
            double balance) {
        long epoch = state.getLong("epoch:" + provider + "/" + id, 0);
        return new Endpoint(
                provider,
                id,
                epoch == 0 ? rev : rev + "#served:" + epoch,
                media,
                CHOICE,
                contextLength,
                price,
                free,
                quota,
                balance,
                "unknown",
                state.getLong("retry:" + provider + "/" + id, 0));
    }

    private boolean matchesCatalog(Endpoint e, OpenRouterCatalog.Model m) {
        long epoch = state.getLong("epoch:" + e.key(), 0);
        String rev = revision(m);
        return e.revision().equals(epoch == 0 ? rev : rev + "#served:" + epoch);
    }

    private synchronized boolean observeServed(Endpoint e, JSONObject answer) {
        if (answer == null || answer.optString("model").isBlank()) return false;
        String key = "served:" + e.key(), actual = answer.optString("model");
        String prior = state.getString(key, "");
        if (prior.equals(actual)) return false;
        var edit = state.edit().putString(key, actual);
        boolean changed = !prior.isBlank();
        if (changed) edit.putLong("epoch:" + e.key(), state.getLong("epoch:" + e.key(), 0) + 1);
        edit.commit();
        if (changed) discover();
        return changed;
    }

    private List<ModelIntelligenceProfile> profiles(boolean connectedOnly) {
        Map<String, List<Endpoint>> groups = new LinkedHashMap<>();
        Map<String, OpenRouterCatalog.Model> metadata = new HashMap<>();
        boolean router = store.openrouter.connected() && store.openrouter.downWhy().isEmpty();
        var info = store.openrouter.info;
        for (var m : store.openrouterModels.kept.models()) {
            if (!m.decision() || m.gone()) continue;
            String canonical = m.canonical().isBlank() ? m.id() : m.canonical();
            metadata.put(canonical, m);
            if (!DecisionRegistry.directOf(m.id()).isEmpty())
                metadata.put(DecisionRegistry.directOf(m.id()), m);
            if (connectedOnly && !router) continue;
            var media = new HashSet<>(m.input());
            var e =
                    endpoint(
                            OR,
                            m.id(),
                            revision(m),
                            media,
                            m.context(),
                            m.prices(),
                            m.free(),
                            m.free() ? freeLeft(info) : -1,
                            info == null ? Double.NaN : info.remaining());
            groups.computeIfAbsent(canonical, k -> new ArrayList<>()).add(e);
        }
        for (String provider :
                List.of(DecisionChoice.GEMINI, DecisionChoice.GPT, DecisionChoice.LIQUID)) {
            boolean gemini = provider.equals(DecisionChoice.GEMINI),
                    gpt = provider.equals(DecisionChoice.GPT);
            if (!(gemini
                    ? Decisions.geminiKey(store)
                    : gpt ? GptDecisions.usable(store) : store.liquid.connected())) continue;
            String id =
                    gemini
                            ? DecisionPhone.MODEL
                            : gpt ? OpenAiDecisions.MODEL : LiquidDecisions.MODEL;
            var m = metadata.get(provider);
            String canonical =
                    m == null
                            ? provider + "/" + id
                            : m.canonical().isBlank() ? m.id() : m.canonical();
            var e =
                    endpoint(
                            provider,
                            id,
                            m == null ? id : revision(m),
                            Set.of("text", "image"),
                            m == null ? 0 : m.context(),
                            gemini ? Map.of() : Map.of("prompt", gpt ? .00000010 : .000000042),
                            gemini && geminiFree(),
                            -1,
                            Double.NaN);
            groups.computeIfAbsent(canonical, k -> new ArrayList<>()).add(e);
        }
        List<ModelIntelligenceProfile> out = new ArrayList<>();
        for (var group : groups.entrySet())
            out.add(profile(group.getKey(), group.getValue(), metadata.get(group.getKey())));
        return out;
    }

    private synchronized ModelIntelligenceProfile profile(
            String canonical, List<Endpoint> paths, OpenRouterCatalog.Model m) {
        Map<String, int[]> counts = new HashMap<>();
        Map<String, long[]> times = new HashMap<>();
        Map<String, Calibration> bins = new HashMap<>();
        long at = 0;
        Set<String> sources = new LinkedHashSet<>(), media = new HashSet<>();
        for (Endpoint e : paths) {
            sources.add(e.provider().equals(OR) ? "OpenRouter catalog" : "direct adapter");
            media.addAll(e.modalities());
            var r = queue.row(e.key());
            if (r != null && r.optString("revision").equals(e.revision())) {
                at = Math.max(at, r.optLong("at"));
                var samples = r.optJSONObject("samples");
                for (var it = samples.keys(); it.hasNext(); ) {
                    String task = it.next();
                    var v = samples.optJSONObject(task);
                    var c = counts.computeIfAbsent(task, k -> new int[6]);
                    // One dataset across transports: duplicate runs cannot multiply verification
                    // evidence.
                    if (v.optInt("total") > c[1]) {
                        c[0] = v.optInt("right");
                        c[1] = v.optInt("total");
                        var b = new Calibration(new int[5], new int[5]);
                        for (int i = 0; i < 5; i++) {
                            b.correct()[i] = v.optInt("r" + i);
                            b.totals()[i] = v.optInt("n" + i);
                        }
                        bins.put(task, b);
                        times.put(task, new long[] {v.optLong("ms"), v.optInt("total")});
                    }
                    sources.add("MyAide dataset v" + DecisionEvaluationQueue.DATASET);
                }
            }
        }
        Set<String> revisions = new HashSet<>();
        for (var e : paths) revisions.add(e.revision());
        // Real outcomes from the ledger (kept past the last TRACE_LIMIT traces), for the builds this model is served as now.
        for (var it = outcomes.keys(); it.hasNext(); ) {
            String[] k = it.next().split("\u001f", 3);
            if (k.length < 3 || !canonical.equals(k[0]) || !revisions.contains(k[1])) continue;
            var row = outcomes.optJSONObject(String.join("\u001f", k));
            var c = counts.computeIfAbsent(k[2], x -> new int[6]);
            if (c.length < 6) continue;
            c[2] += row.optInt("right");
            c[3] += row.optInt("total");
            c[4] += row.optInt("tw");
            c[5] += row.optInt("tt");
            if (row.optInt("total") > 0) sources.add("verified action");
            if (row.optInt("tt") > 0) sources.add("task outcome");
            at = Math.max(at, row.optLong("at"));
            var b = bins.computeIfAbsent(k[2], x -> new Calibration(new int[5], new int[5]));
            for (int i = 0; i < 5; i++) {
                b.totals()[i] += row.optInt("n" + i);
                b.correct()[i] += row.optInt("r" + i);
            }
        }
        Map<String, Measure> scores = new HashMap<>();
        Map<String, Double> reliabilities = new HashMap<>();
        Map<String, Long> latency = new HashMap<>();
        counts.forEach(
                (k, c) -> {
                    var v = new Measure(c[0], c[1], c[2], c[3], c[4], c[5]);
                    scores.put(k, v);
                    reliabilities.put(k, v.score());
                });
        times.forEach(
                (k, v) -> {
                    if (v[1] > 0) latency.put(k, v[0] / v[1]);
                });
        if (m != null && Double.isFinite(m.decisionIndex()))
            sources.add("Artificial Analysis decision index");
        // Every index OpenRouter lists for it (the decision index too, for models read before 0.4.840 kept only that one), and
        // the published results of assets/decision-bench/external.tsv (AIMultiple's browser tasks …) by its OpenRouter id or,
        // for a direct adapter, its provider.
        Map<String, Double> indices = new HashMap<>();
        if (m != null) {
            indices.putAll(m.benchmarks());
            if (Double.isFinite(m.decisionIndex()))
                indices.putIfAbsent(DecisionTaskTypes.DECISION_INDEX, m.decisionIndex());
        }
        var published = external();
        indices.putAll(m != null ? published.of(m.id()) : published.of(paths.get(0).provider()));
        if (!indices.isEmpty() && indices.keySet().stream().anyMatch(k -> k.startsWith("aim_")))
            sources.add("AIMultiple AIM-Decision");
        var e = paths.get(0);
        return new ModelIntelligenceProfile(
                e.id(),
                canonical,
                state.getString("served:" + e.key(), m == null ? "" : m.canonical()),
                List.copyOf(paths),
                media,
                CHOICE,
                e.context(),
                scores,
                latency,
                reliabilities,
                bins,
                e.prices(),
                e.quota(),
                e.dataPolicy(),
                sources,
                at,
                m == null ? Double.NaN : m.decisionIndex(),
                java.util.Collections.unmodifiableMap(indices));
    }

    List<AdaptiveDecisionRouter.Route> routes(DecisionTaskContext task, String choice) {
        return routes(task, choice, store.openrouterModels.mode());
    }

    List<AdaptiveDecisionRouter.Route> routes(
            DecisionTaskContext task, String choice, String selectedMode) {
        String provider = choice.equals(DecisionChoice.AUTO) ? "" : choice;
        String mode = freeOnly() ? DecisionRegistry.FREE_ONLY : selectedMode;
        String pin =
                DecisionRegistry.PINNED.equals(selectedMode) && OR.equals(choice)
                        ? store.openrouterModels.pinned()
                        : "";
        if (OR.equals(choice) && DecisionRegistry.PINNED.equals(selectedMode) && pin.isEmpty())
            return List.of();
        var ranked =
                AdaptiveDecisionRouter.rank(
                        task,
                        profiles(true),
                        mode,
                        provider,
                        pin,
                        store.openrouterModels.verifiedOnly(),
                        System.currentTimeMillis());
        if (DecisionChoice.AUTO.equals(choice)
                && !store.settings.getBoolean("decisionAllowUntested", false))
            ranked.removeIf(
                    route ->
                            route.endpoint().provider().equals(OR)
                                    && !admitted(route.model(), task.taskType())
                                    && !AdaptiveDecisionRouter.admittedOnEvidence(route.model(), task.taskType()));
        return ranked;
    }

    /**
     * What the task router uses for a task now, and the model it would use on the evidence if paid calls were allowed (the cap
     * DEFAULT_TASK_USD): the same router, the same admission. best is null when they are the same model or nothing is known.
     */
    record Standing(AdaptiveDecisionRouter.Route now, AdaptiveDecisionRouter.Route best) {
    }

    /** A route's model as people know it: the direct adapter's name, or OpenRouter's name without its company ("Drex Max"). */
    String name(AdaptiveDecisionRouter.Route r) {
        if (r == null) return "";
        var e = r.endpoint();
        if (!e.provider().equals(OR)) return DecisionChoice.label(e.provider());
        var m = store.openrouterModels.kept.byId(e.id());
        String n = m == null || m.name().isBlank() ? e.id() : m.name();
        int colon = n.indexOf(": ");
        return colon > 0 ? n.substring(colon + 2) : n;
    }

    /** "브라우저 동작 · 지금 Decider V1.3 · 근거로는 Drex Max (유료라서 안 씀)" — what Standing says, in a line. */
    String standingLine(Standing s) {
        String now = s.now() == null ? "후보 없음" : name(s.now()) + " · " + s.now().reason();
        return s.best() == null ? now : now + " · 근거로는 " + name(s.best()) + "(" + s.best().reason().replaceAll(" · 작업별 측정 대기$", "") + ") · 유료라서 안 씀";
    }

    Standing standing(String taskType) {
        var now = preview(taskType);
        var paid =
                freeOnly()
                        ? List.<AdaptiveDecisionRouter.Route>of()
                        : routes(typicalTask(taskType, Math.max(limit(TASK, DEFAULT_TASK_USD), DEFAULT_TASK_USD)), DecisionChoice.AUTO);
        var first = now.isEmpty() ? null : now.get(0);
        var best = paid.isEmpty() ? null : paid.get(0);
        if (best == null || first != null && first.model().canonicalId().equals(best.model().canonicalId())
                || best.endpoint().free()) best = null;
        return new Standing(first, best);
    }

    private static boolean admitted(ModelIntelligenceProfile m, String task) {
        Measure specialist = m.taskSpecificScores().get(task);
        Measure b = m.taskSpecificScores().get("phone_ui_action");
        return b != null
                && b.total() >= 10
                && b.correct() >= 7
                && specialist != null
                && specialist.verified();
    }

    DecisionRegistry.Pick openRouterPick(String mode, String type) {
        var routes =
                routes(typicalTask(type, freeOnly() ? 0 : Double.POSITIVE_INFINITY), OR, mode);
        if (routes.isEmpty())
            return new DecisionRegistry.Pick(
                    null,
                    "",
                    DecisionRegistry.FREE_ONLY.equals(mode) ? "무료 디시전 후보 없음" : "조건에 맞는 디시전 후보 없음");
        var best = routes.get(0);
        String id = best.endpoint().id();
        return new DecisionRegistry.Pick(store.openrouterModels.kept.byId(id), id, best.reason());
    }

    List<AdaptiveDecisionRouter.Route> preview(String taskType) {
        return routes(typicalTask(taskType, budget(DecisionChoice.AUTO)), DecisionChoice.AUTO);
    }

    DecisionPhone.Client client(
            String choice,
            String preference,
            String taskType,
            String surface,
            String where,
            AtomicReference<Runnable> cancel,
            String taskId) {
        return new DecisionPhone.Client() {
            public JSONObject decide(JSONObject body) throws Exception {
                String type =
                        taskType.equals("phone_ui_action") && DecisionPicture.has(body)
                                ? "phone_visual_understanding"
                                : taskType;
                // The caller's mark that this screen was read again for the same step: kept here, never sent to a model.
                boolean again = body.optBoolean(REOBSERVED);
                body.remove(REOBSERVED);
                var task = DecisionTaskContext.from(type, body, budget(choice), preference);
                return dispatch(task, choice, body, surface, where, cancel, taskId, again);
            }

            public void outcome(String id, JSONObject receipt) {
                recordOutcome(id, receipt);
            }
        };
    }

    DecisionPhone.Client testClient(String provider, String model) {
        for (var m : profiles(true))
            for (var e : m.providers())
                if (e.provider().equals(provider) && e.id().equals(model)) {
                    if (freeOnly() && !e.free()) return null;
                    return body -> {
                        var task =
                                DecisionTaskContext.from(
                                        "phone_ui_action", body, limit(EVAL, 0), "");
                        double cost = e.estimate(task);
                        var charge = reserve(e, cost, true, provider);
                        if (charge == null) throw new DecisionPhone.Off("평가 예산 또는 무료 한도에 도달했어요");
                        var result =
                                DecisionPicture.singleAttempt(
                                        () ->
                                                transport(
                                                                e,
                                                                UsageLedger.WORK,
                                                                DecisionStats.BENCH,
                                                                null)
                                                        .decide(body));
                        settle(charge, OpenRouterDecisions.cost(result));
                        observeServed(e, result);
                        return result;
                    };
                }
        return null;
    }

    private DecisionPhone.Client transport(
            Endpoint e, String surface, String where, AtomicReference<Runnable> cancel) {
        // Reuse the same adapters as manually selected judges, including cancellation and the
        // billing ledger.
        var voice = DecisionStats.VOICE_CONTROL.equals(where);
        return switch (e.provider()) {
            case DecisionChoice.GPT -> {
                var c =
                        VoiceControlService.gptDecisions.apply(
                                VoiceControlService.gptDecisionKey.apply(store), cancel);
                yield body -> Decisions.counted(store, surface, c.decide(body));
            }
            case DecisionChoice.LIQUID ->
                    VoiceControlService.liquidDecisions.apply(
                            VoiceControlService.liquidDecisionKey.apply(store), cancel);
            case DecisionChoice.GEMINI ->
                    (voice ? VoiceControlService.decisions : BuddyHands.Real.decisionClient)
                            .apply(
                                    voice
                                            ? VoiceControlService.decisionKey.apply(store)
                                            : Decisions.geminiSecret(store),
                                    cancel);
            case OR ->
                    store.openrouterModels.client(
                            VoiceControlService.openrouterDecisionKey.apply(store), e.id(), cancel);
            default -> throw new IllegalStateException("Unknown decision provider");
        };
    }

    /** A request's mark (DecisionPhone.Model) that its screen was read again for this step: taken off before any transport. */
    static final String REOBSERVED = DecisionPolicy.REOBSERVED;

    JSONObject dispatch(
            DecisionTaskContext task,
            String choice,
            JSONObject body,
            String surface,
            String where,
            AtomicReference<Runnable> cancel,
            String taskId)
            throws Exception {
        return dispatch(task, choice, body, surface, where, cancel, taskId, false);
    }

    JSONObject dispatch(
            DecisionTaskContext task,
            String choice,
            JSONObject body,
            String surface,
            String where,
            AtomicReference<Runnable> cancel,
            String taskId,
            boolean reobserved)
            throws Exception {
        if (cancel != null && cancel.get() == RequestAbort.STOPPED)
            throw new CancellationException();
        var stopped = new java.util.concurrent.atomic.AtomicBoolean();
        var network = new AtomicReference<Runnable>();
        Runnable stop =
                () -> {
                    stopped.set(true);
                    RequestAbort.cancel(network);
                };
        if (!RequestAbort.register(cancel, stop)) throw new CancellationException();
        try {
            return attempts(task, choice, body, surface, where, taskId, network, stopped, reobserved);
        } finally {
            if (cancel != null) cancel.compareAndSet(stop, null);
        }
    }

    private JSONObject attempts(
            DecisionTaskContext task,
            String choice,
            JSONObject body,
            String surface,
            String where,
            String taskId,
            AtomicReference<Runnable> network,
            java.util.concurrent.atomic.AtomicBoolean stopped,
            boolean reobserved)
            throws Exception {
        long started = android.os.SystemClock.elapsedRealtime();
        var routes = routes(task, choice);
        var alternatives = new ArrayList<String>();
        for (var r : routes) if (alternatives.size() < 4) alternatives.add(r.endpoint().key());
        int attempts = 0;
        double remaining = task.costBudget();
        Exception lastFailure = null;
        Set<String> refusedAccounts = new HashSet<>();
        for (var route : routes) {
            var e = route.endpoint();
            if (stopped.get()) throw new CancellationException();
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (refusedAccounts.contains(e.provider())) continue;
            // The first route always; a later one only while the task's deadline (DecisionTaskTypes) leaves its usual time.
            long spent = android.os.SystemClock.elapsedRealtime() - started;
            if (attempts >= 3 || attempts > 0 && spent + expected(route, task) > task.deadlineMs()) break;
            if (e.provider().equals(OR)) {
                var current = store.openrouterModels.kept.byId(e.id());
                if (current == null
                        || current.gone()
                        || !current.decision()
                        || !matchesCatalog(e, current)
                        || !current.prices().equals(e.prices())
                        || !store.openrouter.downWhy().isEmpty()) continue;
            }
            double reserve = route.estimate();
            if (reserve > remaining) continue;
            var charge = reserveTask(e, reserve, choice, taskId, task.costBudget());
            if (charge == null) continue;
            if (Double.isFinite(reserve)) remaining -= reserve;
            String id = UUID.randomUUID().toString();
            JSONObject trace =
                    obj(
                            "taskId",
                            taskId,
                            "decisionId",
                            id,
                            "taskType",
                            task.taskType(),
                            "selectedModel",
                            e.id(),
                            "canonical",
                            route.model().canonicalId(),
                            "revision",
                            e.revision(),
                            "provider",
                            e.provider(),
                            "reason",
                            route.reason(),
                            "alternatives",
                            new org.json.JSONArray(alternatives),
                            "retryCount",
                            attempts++,
                            "deadlineMs",
                            task.deadlineMs(),
                            "risk",
                            task.riskLevel(),
                            "inputTokens",
                            task.contextLength() - 4096L * task.images(),
                            "images",
                            task.images(),
                            "at",
                            System.currentTimeMillis());
            long before = android.os.SystemClock.elapsedRealtime();
            try {
                var client =
                        DecisionLog.watched(
                                store,
                                where,
                                e.provider(),
                                e.id(),
                                transport(e, surface, where, network));
                JSONObject answer = DecisionPicture.singleAttempt(() -> client.decide(body));
                if (stopped.get()) throw new CancellationException();
                JSONObject answers = answer == null ? null : answer.optJSONObject("answers");
                if (answers == null
                        || answers.length() == 0
                        || task.images() > 0 && answer.has(DecisionPicture.REFUSED_KEY))
                    throw new java.io.IOException("판단 근거 없음");
                double cost = OpenRouterDecisions.cost(answer);
                if (Double.isFinite(cost) && cost >= 0) put(trace, "cost", cost);
                else if (e.free()) put(trace, "cost", 0);
                settle(charge, cost);
                boolean changedVersion = observeServed(e, answer);
                if (changedVersion
                        && (store.openrouterModels.verifiedOnly()
                                || task.riskLevel().equals("high")
                                || (choice.equals(DecisionChoice.AUTO)
                                        && e.provider().equals(OR)
                                        && !store.settings.getBoolean(
                                                "decisionAllowUntested", false)))) {
                    put(trace, "response", "version_changed");
                    saveTrace(trace);
                    continue;
                }
                put(trace, "latency", android.os.SystemClock.elapsedRealtime() - before);
                put(trace, "actualServedModel", answer.optString("model"));
                put(trace, "servedProvider", answer.optString("provider"));
                double confidence = DecisionStats.moveConfidence(answer);
                if (Double.isFinite(confidence)) put(trace, "confidence", confidence);
                var next = answers.optJSONObject("next");
                if (next != null)
                    put(trace, "selectedAction", safeAction(next.optString("choice")));
                var calibration = route.model().calibrationMetrics().get(task.taskType());
                if (calibration != null)
                    for (var it = answers.keys(); it.hasNext(); ) {
                        var a = answers.optJSONObject(it.next());
                        if (a != null && a.has("confidence"))
                            put(a, "confidence", calibration.apply(a.optDouble("confidence", 0)));
                    }
                put(trace, "response", "answered");
                // What to do with it, from this model's measured record for this task (DecisionPolicy), not one threshold for all.
                boolean more =
                        attempts < routes.size()
                                && attempts < 3
                                && android.os.SystemClock.elapsedRealtime() - started + GeminiDecisions.TIMEOUT_MS
                                        <= task.deadlineMs();
                var verdict =
                        DecisionPolicy.next(
                                confidence,
                                calibration,
                                task.riskLevel(),
                                more,
                                DecisionTaskTypes.of(task.taskType()).screen(),
                                reobserved);
                put(trace, "policy", verdict.key());
                put(trace, "policyWhy", verdict.why());
                if (Double.isFinite(verdict.calibrated())) put(trace, "calibrated", verdict.calibrated());
                if (verdict.next() == DecisionPolicy.Next.OTHER_MODEL) {
                    put(trace, "response", "escalated");
                    saveTrace(trace);
                    recovered(e);
                    continue;
                }
                if (verdict.next() == DecisionPolicy.Next.ASK_USER)
                    // A high-risk answer the model was not sure enough of goes to the user, never done on its word: no caller
                    // may read any of its answers as sure. (LLM needs nothing more: the move's share is already under the
                    // routine threshold, calibrated, and a caller's own second question, such as 음성조작's heard, stays its own.)
                    for (var it = answers.keys(); it.hasNext(); ) {
                        var a = answers.optJSONObject(it.next());
                        if (a != null && a.optDouble("confidence", 0) >= DecisionPhone.CONFIDENT)
                            put(a, "confidence", Math.nextDown(DecisionPhone.CONFIDENT));
                    }
                if (attempts > 1) put(trace, "recoveryResult", "answered");
                saveTrace(trace);
                put(answer, "_decisionId", id);
                put(answer, "_model", e.id());
                put(answer, "_policy", verdict.key());
                recovered(e);
                return answer;
            } catch (CancellationException | InterruptedException cancelled) {
                throw cancelled;
            } catch (Exception unavailable) {
                if (stopped.get()) throw new CancellationException();
                if (Thread.currentThread().isInterrupted()) throw unavailable;
                put(trace, "response", "unavailable");
                put(trace, "latency", android.os.SystemClock.elapsedRealtime() - before);
                saveTrace(trace);
                lastFailure = unavailable;
                if (unavailable instanceof DecisionPicture.Refused r
                        && (r.status == 401 || r.status == 402)) refusedAccounts.add(e.provider());
                else failed(e, unavailable);
            }
        }
        if (lastFailure != null) throw lastFailure;
        throw new DecisionPhone.Off("현재 작업의 권한·예산·검증 조건을 만족하는 디시전 응답이 없어요");
    }

    /**
     * How long a route usually takes for this task: what this phone measured (with room), else the Decisions timeout. A second
     * or third route is tried only while the task's deadline leaves this much.
     */
    private static long expected(AdaptiveDecisionRouter.Route route, DecisionTaskContext task) {
        long measured = route.model().taskSpecificLatency().getOrDefault(task.taskType(), -1L);
        return measured > 0 ? Math.min(GeminiDecisions.TIMEOUT_MS, measured * 3 / 2) : GeminiDecisions.TIMEOUT_MS;
    }

    /** The input a task type's decisions carried on this phone lately: {tokens, images}, {0, 0} with none. */
    synchronized long[] typical(String taskType) {
        long tokens = 0, images = 0, n = 0;
        for (var t : traces.values())
            if (taskType.equals(t.optString("taskType")) && t.has("inputTokens")) {
                tokens += t.optLong("inputTokens");
                images += t.optLong("images");
                n++;
            }
        return n == 0 ? new long[] {0, 0} : new long[] {tokens / n, Math.round((double) images / n)};
    }

    private DecisionTaskContext typicalTask(String taskType, double budget) {
        long[] seen = typical(taskType);
        return DecisionTaskContext.typical(taskType, seen[0], (int) seen[1], budget, "");
    }

    private static String safeAction(String choice) {
        // Some candidate IDs contain app names, addresses or caller-provided labels.
        if (choice.matches("(?:tap|type|long)_e[0-9]+"))
            return choice.substring(0, choice.indexOf('_'));
        return Set.of(
                                "done",
                                "send",
                                "stuck",
                                "scroll_down",
                                "scroll_up",
                                "back",
                                "press_enter",
                                "ask_ai")
                        .contains(choice)
                ? choice
                : "choice";
    }

    private synchronized void saveTrace(JSONObject t) {
        traces.put(t.optString("decisionId"), t);
        while (traces.size() > TRACE_LIMIT) traces.remove(traces.keySet().iterator().next());
        state.edit()
                .putString("traces", new org.json.JSONArray(traces.values()).toString())
                .apply();
        store.decisionLog.version++;
        store.changed();
    }

    synchronized List<JSONObject> recent() {
        return traces.values().stream().map(Jsons::copy).toList();
    }

    synchronized void recordOutcome(String id, JSONObject receipt) {
        var t = traces.get(id);
        if (t == null || receipt == null) return;
        if (receipt.has("ok"))
            put(t, "actionExecutionResult", receipt.optBoolean("ok") ? "accepted" : "failed");
        if (receipt.has("ok")
                && !receipt.optBoolean("ok")
                && !receipt.optBoolean("action_may_have_run")) put(t, "verified", false);
        var effect = receipt.optJSONObject("action_effect");
        if (effect != null && effect.has("input_verified"))
            put(t, "verified", effect.optBoolean("input_verified"));
        if (receipt.opt("goalAchieved") instanceof Boolean) {
            put(t, "goalAchieved", receipt.optBoolean("goalAchieved"));
            put(t, "verified", receipt.optBoolean("goalAchieved"));
        }
        if (receipt.optBoolean("userCorrection")) {
            put(t, "userCorrection", true);
            put(t, "verified", false);
        }
        put(
                t,
                "verificationResult",
                t.has("verified") ? t.optBoolean("verified") ? "passed" : "failed" : "unknown");
        // Into the ledger once (a correction moves it): an answered request is not a right decision until checked.
        if (t.opt("verified") instanceof Boolean after)
            count(t, t.opt("counted") instanceof Boolean b ? b : null, after);
        if (receipt.opt("goalAchieved") instanceof Boolean achieved)
            taskEnded(t.optString("taskId"), achieved);
        saveLedger();
        saveTrace(t);
    }

    /** A task that ended with no decision of its own to mark (a browser task's last check): its decisions' models get it. */
    synchronized void recordTaskOutcome(String taskId, boolean achieved) {
        taskEnded(taskId, achieved);
        saveLedger();
        store.decisionLog.version++;
        store.changed();
    }

    private void failed(Endpoint e, Exception failure) {
        int status = failure instanceof DecisionPicture.Refused r ? r.status : 0;
        int n = Math.min(8, state.getInt("fail:" + e.key(), 0) + 1);
        long wait = status == 429 ? 300000 : Math.min(3600000L, 15000L << (n - 1));
        state.edit()
                .putInt("fail:" + e.key(), n)
                .putLong("retry:" + e.key(), System.currentTimeMillis() + wait)
                .apply();
    }

    private void recovered(Endpoint e) {
        state.edit().remove("fail:" + e.key()).remove("retry:" + e.key()).apply();
    }

    private static String day() {
        return LocalDate.now(ZoneOffset.UTC).toString();
    }

    private static long micros(double usd) {
        return Double.isFinite(usd) ? (long) Math.ceil(usd * 1_000_000) : Long.MAX_VALUE;
    }

    private record Charge(
            double estimated, List<String> periods, String taskId, String accountWindow) {}

    private synchronized Charge reserveTask(
            Endpoint e, double estimate, String choice, String id, double cap) {
        double spent = taskSpend.getOrDefault(id, 0d);
        if (Double.isFinite(cap) && (!Double.isFinite(estimate) || spent + estimate > cap))
            return null;
        var charge = reserve(e, estimate, false, choice);
        if (charge == null) return null;
        if (Double.isFinite(estimate)) taskSpend.put(id, spent + estimate);
        return new Charge(estimate, charge.periods(), id, charge.accountWindow());
    }

    private synchronized Charge reserve(
            Endpoint e, double estimate, boolean evaluation, String choice) {
        if (e.quota() == 0 || System.currentTimeMillis() < state.getLong("retry:" + e.key(), 0))
            return null;
        if (freeOnly() && !e.free()) return null;
        String today = day();
        boolean counted = e.provider().equals(OR) && e.free() && e.quota() >= 0;
        if (evaluation && e.free() && !counted && state.getLong("benchCalls:" + today, 0) >= FREE_EVAL_UNKNOWN) return null;
        if (!e.free() && !evaluation && budget(choice) == 0) return null;
        var edit = state.edit();
        String accountWindow = "";
        long n = micros(estimate);
        if (e.provider().equals(OR)) {
            var current = store.openrouterModels.kept.byId(e.id());
            if (current == null
                    || current.gone()
                    || !matchesCatalog(e, current)
                    || !current.prices().equals(e.prices())) return null;
            accountWindow = accountWindow();
            if (e.free() && e.quota() >= 0) {
                long used = state.getLong(accountWindow + ":free", 0);
                // Evaluation goes as far as the key's own free count allows, less what real decisions keep.
                if (used >= e.quota() - (evaluation ? FREE_KEEP : 0)) return null;
                edit.putLong(accountWindow + ":free", used + 1);
            }
            if (!e.free() && e.balance() >= 0) {
                long used = state.getLong(accountWindow, 0);
                if (n == Long.MAX_VALUE || n > Math.max(0, micros(e.balance()) - used)) return null;
                edit.putLong(accountWindow, used + n);
            } else accountWindow = "";
        }
        List<String> periods =
                new ArrayList<>(List.of("day:" + today, "month:" + today.substring(0, 7)));
        if (evaluation) periods.add("eval:" + today);
        for (String k : periods) {
            double cap =
                    k.startsWith("eval")
                            ? limit(EVAL, 0)
                            : k.startsWith("day")
                                    ? limit(DAY, Double.POSITIVE_INFINITY)
                                    : limit(MONTH, Double.POSITIVE_INFINITY);
            long used = state.getLong(k, 0);
            if (Double.isFinite(cap) && n > Math.max(0, micros(cap) - used)) return null;
            if (n != Long.MAX_VALUE) edit.putLong(k, used + n);
        }
        if (evaluation && e.free())
            edit.putLong("benchCalls:" + today, state.getLong("benchCalls:" + today, 0) + 1);
        return edit.commit() ? new Charge(estimate, periods, null, accountWindow) : null;
    }

    private synchronized void settle(Charge charge, double actual) {
        if (!Double.isFinite(actual) || actual < 0 || !Double.isFinite(charge.estimated())) return;
        long diff = micros(actual) - micros(charge.estimated());
        var edit = state.edit();
        for (String k : charge.periods()) edit.putLong(k, Math.max(0, state.getLong(k, 0) + diff));
        if (!charge.accountWindow().isEmpty())
            edit.putLong(
                    charge.accountWindow(),
                    Math.max(0, state.getLong(charge.accountWindow(), 0) + diff));
        if (charge.taskId() != null)
            taskSpend.computeIfPresent(
                    charge.taskId(), (id, used) -> Math.max(0, used + actual - charge.estimated()));
        edit.commit();
    }

    String flashBaseline(String key, DecisionBench.Scenario scenario) throws Exception {
        String model = "gemini-3.1-flash-lite";
        var price = Prices.of(model);
        var body =
                GeminiAudio.text(
                        DecisionBench.plainInstructions(), DecisionBench.plainInput(scenario));
        put(body, "generationConfig", obj("maxOutputTokens", 128));
        var e =
                endpoint(
                        DecisionChoice.GEMINI,
                        model,
                        model,
                        Set.of("text"),
                        0,
                        Map.of(),
                        geminiFree(),
                        -1,
                        Double.NaN);
        double estimate =
                e.free()
                        ? 0
                        : Prices.usd(
                                price,
                                body.toString()
                                                .getBytes(java.nio.charset.StandardCharsets.UTF_8)
                                                .length
                                        + 64,
                                0,
                                0,
                                128);
        var charge = reserve(e, estimate, true, DecisionChoice.GEMINI);
        if (charge == null) throw new DecisionPhone.Off("Flash-Lite 평가 예산이나 한도가 부족해요");
        return GeminiAudioClient.bench(key, model, body);
    }

    private synchronized void checkpoint() {
        if (!state.edit().putString("queue", queue.snapshot()).commit())
            throw new IllegalStateException("평가 상태 저장 실패");
    }

    synchronized int pending() {
        return queue.pending();
    }

    /**
     * A sync and an app start both reconcile the entire catalog. Trials resume at the last
     * committed cursor.
     */
    synchronized void discover() {
        Set<String> available = new HashSet<>();
        for (var m : profiles(false))
            for (var e : m.providers()) {
                available.add(e.key());
                queue.discover(e.key(), e.revision());
            }
        queue.retain(available);
        checkpoint();
    }

    private boolean evaluating;

    /** Of the key's free requests a day, what evaluation leaves to real decisions (a 50-a-day key: 30 to evaluate, 20 to use). */
    static final int FREE_KEEP = 20;
    /** Free evaluation calls a day when OpenRouter has not said how many the key has (an old key read, a direct free path). */
    static final int FREE_EVAL_UNKNOWN = 30;

    /**
     * Free requests the key has left today: OpenRouter's own count when it was read today (UTC, when its count starts again), its
     * daily limit when it was read on an earlier day, -1 when it does not say. The sync reads the key again (free) every 6 hours.
     */
    private long freeLeft(OpenRouterKey.Info info) {
        if (info == null) return -1;
        return snapshotToday() ? info.freeRemaining() : info.freeLimit();
    }

    private boolean snapshotToday() {
        long at = store.openrouter.lastSnapshot;
        return at > 0
                && LocalDate.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneOffset.UTC).toString().equals(day());
    }

    /** The counter of what this phone spent since the key was last read: from that read when it was today, else from today. */
    private String accountWindow() {
        return snapshotToday() ? "account:" + store.openrouter.lastSnapshot : "account:day:" + day();
    }

    void evaluate() throws Exception {
        synchronized (this) {
            if (evaluating) return;
            evaluating = true;
        }
        try {
            evaluateBatch();
        } finally {
            synchronized (this) {
                evaluating = false;
            }
        }
    }

    private void evaluateBatch() throws Exception {
        if (!store.openrouterModels.autoBench() && limit(EVAL, 0) <= 0) return;
        if (trials == null) trials = new DecisionTrials(context.getAssets());
        int quota = 12;
        List<Endpoint> evaluationOrder = new ArrayList<>();
        var pool = profiles(true);
        // Among models as far along, the ones the published results rank higher are tried first (their mean standing over the
        // tasks they have an index for): the benchmarks' leaders reach this phone's verdict sooner.
        Map<String, Double> outside = new HashMap<>();
        Map<String, Map<String, Double>> byTask = new HashMap<>();
        for (String type : DecisionTaskTypes.known()) byTask.put(type, AdaptiveDecisionRouter.standing(type, pool));
        for (var m : pool) {
            double sum = 0;
            int n = 0;
            for (var task : byTask.values()) {
                Double v = task.get(m.canonicalId());
                if (v != null) { sum += v; n++; }
            }
            for (var e : m.providers()) outside.put(e.key(), n == 0 ? -1 : sum / n);
            evaluationOrder.addAll(m.providers());
        }
        synchronized (this) {
            evaluationOrder.sort(
                    Comparator.comparingInt(
                                    (Endpoint e) ->
                                            queue.row(e.key()) == null
                                                    ? 0
                                                    : queue.row(e.key()).optInt("cursor"))
                            .thenComparingDouble(e -> -outside.getOrDefault(e.key(), -1d)));
        }
        boolean advanced;
        do {
            advanced = false;
            for (var e : evaluationOrder) {
                if (quota == 0) return;
                if (e.free()
                        ? !store.openrouterModels.autoBench()
                        : limit(EVAL, 0) <= 0 || freeOnly()) continue;
                if (e.provider().equals(OR)
                        && (!store.openrouter.downWhy().isEmpty()
                                || VoiceControlService.openrouterDecisionKey
                                        .apply(store)
                                        .isBlank())) continue;
                int cursor;
                synchronized (this) {
                    var row = queue.row(e.key());
                    if (row == null) continue;
                    cursor = row.optInt("cursor");
                }
                if (cursor >= trials.size() || e.retryAt() > System.currentTimeMillis()) continue;
                // 기능 확인: what this endpoint can be asked at all, once per build, before its first trial.
                boolean checked;
                synchronized (this) {
                    checked = queue.checked(e.key());
                }
                if (!checked) {
                    List<String> can = new ArrayList<>(), cannot = new ArrayList<>();
                    for (String type : trials.tasks()) {
                        var one = trials.first(type);
                        if (one == null) continue;
                        (capable(e, one) ? can : cannot).add(type);
                    }
                    synchronized (this) {
                        if (queue.row(e.key()) == null) continue;
                        queue.capability(e.key(), can, cannot);
                        checkpoint();
                    }
                }
                var trial = trials.get(cursor);
                var task =
                        DecisionTaskContext.from(trial.task(), trial.request(), limit(EVAL, 0), "");
                if (capable(e, trial)) {
                    var estimate = e.estimate(task);
                    var charge = reserve(e, estimate, true, DecisionChoice.AUTO);
                    if (charge == null) continue;
                    quota--;
                    long start = android.os.SystemClock.elapsedRealtime();
                    try {
                        var client =
                                DecisionLog.watched(
                                        store,
                                        DecisionStats.BENCH,
                                        e.provider(),
                                        e.id(),
                                        transport(e, UsageLedger.WORK, DecisionStats.BENCH, null));
                        var answer =
                                DecisionPicture.singleAttempt(() -> client.decide(trial.request()));
                        var answers = answer == null ? null : answer.optJSONObject("answers");
                        var a = answers == null ? null : answers.optJSONObject("next");
                        if (a == null || a.optString("choice").isBlank())
                            throw new java.io.IOException("평가 응답 없음");
                        settle(charge, OpenRouterDecisions.cost(answer));
                        if (observeServed(e, answer)) continue;
                        synchronized (this) {
                            if (!currentTrial(e, cursor)) continue;
                            queue.sample(
                                    e.key(),
                                    trial.task(),
                                    trial.correct().contains(a.optString("choice")),
                                    a.optDouble("confidence", Double.NaN),
                                    android.os.SystemClock.elapsedRealtime() - start,
                                    System.currentTimeMillis());
                        }
                        recovered(e);
                    } catch (Exception failed) {
                        failed(e, failed);
                        continue;
                    }
                }
                synchronized (this) {
                    if (!currentTrial(e, cursor)) continue;
                    // 기초 평가 (the screens and every task's first item) → 작업별 평가 → 검증 완료 / 실사용 후보.
                    queue.advance(
                            e.key(),
                            cursor + 1,
                            cursor + 1 == trials.size()
                                    ? queue.finalStage(e.key())
                                    : cursor + 1 < trials.basicEnd()
                                            ? DecisionEvaluationQueue.BASIC
                                            : DecisionEvaluationQueue.SPECIALIST);
                    checkpoint();
                    advanced = true;
                }
            }
        } while (advanced && quota > 0);
    }

    /** Whether an endpoint can be asked a trial: its kind of answer, its modalities (pictures) and its context. */
    private static boolean capable(Endpoint e, DecisionTrials.Trial trial) {
        var task = DecisionTaskContext.from(trial.task(), trial.request(), 0, "");
        return e.types().containsAll(task.requiredCapabilities())
                && e.modalities().containsAll(task.requiredModalities())
                && (e.context() == 0
                        ? !trial.task().equals("long_context_decision")
                        : e.context() >= task.contextLength());
    }

    /** How many endpoints stand at each evaluation stage (DecisionEvaluationQueue.STAGES). */
    synchronized Map<String, Integer> stages() {
        return queue.stages();
    }

    private boolean currentTrial(Endpoint e, int cursor) {
        var row = queue.row(e.key());
        return row != null
                && row.optString("revision").equals(e.revision())
                && row.optInt("cursor") == cursor;
    }

    synchronized String benchRevision(String provider, String model) {
        var row = queue.row(provider + "/" + model);
        return row == null ? "" : row.optString("revision");
    }

    synchronized void manualBaseline(
            String provider, String model, String revision, List<DecisionBench.Result> results) {
        String key = provider + "/" + model;
        if (revision.isEmpty()
                || !revision.equals(benchRevision(provider, model))
                || results.size() != DecisionBench.scenarios().size()
                || results.stream().anyMatch(r -> !r.error().isEmpty())) return;
        var row = queue.row(key);
        row.optJSONObject("samples").remove("phone_ui_action");
        for (var r : results)
            queue.sample(
                    key,
                    "phone_ui_action",
                    r.right(),
                    r.confidence(),
                    r.ms(),
                    System.currentTimeMillis());
        if (row.optInt("cursor") < results.size())
            queue.advance(key, results.size(), DecisionEvaluationQueue.BASIC);
        checkpoint();
    }
}
