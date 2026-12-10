package dev.jun.gyeot.core;

import static dev.jun.gyeot.core.ModelIntelligenceProfile.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** First rank eligible models on task evidence, then rank the eligible endpoints of each model. */
public final class AdaptiveDecisionRouter {
    private AdaptiveDecisionRouter() {}

    public record Route(
            ModelIntelligenceProfile model,
            Endpoint endpoint,
            double estimate,
            double quality,
            String reason) {}

    public static List<Route> rank(
            DecisionTaskContext task,
            List<ModelIntelligenceProfile> profiles,
            String mode,
            String provider,
            String pin,
            boolean strict,
            long now) {
        List<List<Route>> groups = new ArrayList<>();
        // The outside prior for this task: each model's standing (0..1) among the models that publish the same index.
        java.util.Map<String, Double> prior = standing(task.taskType(), profiles);
        for (var model : profiles) {
            Measure evidence = model.taskSpecificScores().get(task.taskType());
            if ((strict || "high".equals(task.riskLevel()))
                    && (evidence == null || !evidence.verified())) continue;
            // The expected step success from all that is known (DecisionEvidence): the published score for the task as so many
            // pseudo-trials, then this phone's trials and real outcomes. Unknown is one half, so a model measured poorly for the
            // task (1 in 10 web steps) comes after one not yet measured, and a well published or measured one before it.
            DecisionEvidence known = DecisionEvidence.of(model, task.taskType());
            double quality = known.mean();
            if (task.minimumReliability() > 0
                    && model.taskSpecificReliability().getOrDefault(task.taskType(), -1d)
                            < task.minimumReliability()) continue;
            long latency = model.taskSpecificLatency().getOrDefault(task.taskType(), -1L);
            if (latency > task.deadlineMs()) continue;
            List<Route> paths = new ArrayList<>();
            for (Endpoint e : model.providers()) {
                if (!provider.isEmpty() && !e.provider().equals(provider)
                        || !pin.isEmpty() && !pin.equals(e.id())) continue;
                if (e.retryAt() > now || e.key().equals(task.previousFailure()) || e.quota() == 0)
                    continue;
                if (!e.modalities().containsAll(task.requiredModalities())
                        || !e.types().containsAll(task.requiredCapabilities())) continue;
                if (e.context() > 0 && task.contextLength() > e.context()
                        || e.context() == 0 && task.taskType().equals("long_context_decision"))
                    continue;
                boolean privacyAllowed =
                        switch (task.privacyPolicy()) {
                            case "connected" -> true;
                            case "direct_only" -> !e.provider().equals(DecisionChoice.OPENROUTER);
                            default ->
                                    !"unknown".equals(task.privacyPolicy())
                                            && task.privacyPolicy().equals(e.dataPolicy());
                        };
                if (!privacyAllowed) continue;
                double cost = e.estimate(task);
                if (!e.free()
                        && (DecisionRegistry.FREE_ONLY.equals(mode)
                                || task.costBudget() == 0
                                || !Double.isFinite(cost) && Double.isFinite(task.costBudget())
                                || cost > task.costBudget()
                                || Double.isFinite(e.balance())
                                        && (!Double.isFinite(cost) || cost > e.balance())))
                    continue;
                String index = model.externalFor(task.taskType());
                String reason =
                        evidence == null
                                ? !index.isEmpty()
                                        ? "외부 지수 "
                                                + trim(model.externalIndices().get(index))
                                                + " ("
                                                + DecisionTaskTypes.INDEX_NAMES.getOrDefault(index, index)
                                                + ") · "
                                                + known.said()
                                                + " · 작업별 측정 대기"
                                        : "작업별 측정 대기"
                                : known.said()
                                        + (known.priorTrials() > 0
                                                ? " (외부 " + trim(known.published()) + " 반영)"
                                                : "")
                                        + " · 자체 평가 "
                                        + evidence.correct()
                                        + "/"
                                        + evidence.total()
                                        + " · 실사용 검증 "
                                        + evidence.realCorrect()
                                        + "/"
                                        + evidence.realTotal()
                                        + (evidence.taskTotal() > 0
                                                ? " · 작업 성공 "
                                                        + evidence.taskWins()
                                                        + "/"
                                                        + evidence.taskTotal()
                                                : "");
                paths.add(new Route(model, e, cost, quality, reason));
            }
            if (paths.isEmpty()) continue;
            paths.sort(
                    Comparator.comparingDouble((Route r) -> price(r))
                            .thenComparing(r -> r.endpoint().provider().equals("openrouter"))
                            .thenComparing(r -> r.endpoint().key()));
            groups.add(paths);
        }
        Comparator<Route> order =
                Comparator.comparing(
                                (Route r) ->
                                        DecisionRegistry.FREE_FIRST.equals(mode)
                                                && !r.endpoint().free())
                        .thenComparingLong(
                                r ->
                                        DecisionRegistry.FAST.equals(mode)
                                                ? r.model()
                                                        .taskSpecificLatency()
                                                        .getOrDefault(
                                                                task.taskType(), Long.MAX_VALUE)
                                                : 0)
                        .thenComparingDouble(r -> -r.quality())
                        .thenComparingDouble(
                                r -> -prior.getOrDefault(r.model().canonicalId(), -1d))
                        .thenComparingDouble(AdaptiveDecisionRouter::price)
                        .thenComparingLong(
                                r ->
                                        r.model()
                                                .taskSpecificLatency()
                                                .getOrDefault(task.taskType(), Long.MAX_VALUE))
                        .thenComparing(
                                r ->
                                        !r.endpoint().provider().equals(task.userModelPreference())
                                                && !r.endpoint()
                                                        .id()
                                                        .equals(task.userModelPreference())
                                                && !r.model()
                                                        .canonicalId()
                                                        .equals(task.userModelPreference()))
                        .thenComparing(r -> r.model().canonicalId());
        groups.sort((a, b) -> order.compare(a.get(0), b.get(0)));
        List<Route> out = new ArrayList<>();
        for (var paths : groups) out.addAll(paths);
        return out;
    }

    /** The lower bound (DecisionEvidence.lower) an untested OpenRouter model needs for a task to be routed to on evidence. */
    public static final double ADMIT_LOWER = .6;
    /** How much evidence (published pseudo-trials and this phone's trials) that bound must rest on. */
    public static final double ADMIT_WEIGHT = 10;

    /**
     * Whether what is known of a model is enough to route a task to it before this phone's own trials have passed it: never for
     * a high-risk task (that still needs this phone's verified trials), and otherwise when the evidence for the task weighs at
     * least ADMIT_WEIGHT trials and says, nine times in ten, at least ADMIT_LOWER. AIMultiple's 50 browser tasks count 25, so
     * a model that finished 37 of them (74%) is in for the browser (bound .61) and one that finished 36 (72%) is not (.59);
     * the phone's own trials then move the bound either way, and a model that does badly here drops out by itself.
     */
    public static boolean admittedOnEvidence(ModelIntelligenceProfile model, String taskType) {
        if (DecisionTaskTypes.HIGH.equals(DecisionTaskTypes.of(taskType).risk())) return false;
        DecisionEvidence known = DecisionEvidence.of(model, taskType);
        return known.weight() >= ADMIT_WEIGHT && known.lower() >= ADMIT_LOWER;
    }

    /**
     * Each model's standing for a task among the given models (by canonical id): where its score sits (0..1, ties halved) among
     * the models that publish the same index, the index being the most specific one it has for the task. Models with none are left
     * out.
     */
    public static java.util.Map<String, Double> standing(String taskType, List<ModelIntelligenceProfile> profiles) {
        java.util.Map<String, Double> out = new java.util.HashMap<>();
        for (var model : profiles) {
            String index = model.externalFor(taskType);
            if (index.isEmpty()) continue;
            double v = model.externalIndices().get(index), below = 0, same = 0, all = 0;
            for (var other : profiles) {
                Double o = other.externalIndices().get(index);
                if (o == null || !Double.isFinite(o)) continue;
                all++;
                if (o < v) below++;
                else if (o == v) same++;
            }
            out.put(model.canonicalId(), (below + .5 * same) / all);
        }
        return out;
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10d);
    }

    private static double price(Route r) {
        return Double.isFinite(r.estimate()) ? r.estimate() : Double.POSITIVE_INFINITY;
    }
}
