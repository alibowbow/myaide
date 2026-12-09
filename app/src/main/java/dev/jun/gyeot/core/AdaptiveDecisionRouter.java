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
        for (var model : profiles) {
            Measure evidence = model.taskSpecificScores().get(task.taskType());
            if ((strict || "high".equals(task.riskLevel()))
                    && (evidence == null || !evidence.verified())) continue;
            double quality = evidence == null ? -1 : evidence.score();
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
                String reason =
                        evidence == null
                                ? Double.isFinite(model.externalIndex())
                                        ? "외부 지수 " + model.externalIndex() + " · 작업별 측정 대기"
                                        : "작업별 측정 대기"
                                : "자체 평가 "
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
                                r ->
                                        Double.isFinite(r.model().externalIndex())
                                                ? -r.model().externalIndex()
                                                : 1)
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

    private static double price(Route r) {
        return Double.isFinite(r.estimate()) ? r.estimate() : Double.POSITIVE_INFINITY;
    }
}
