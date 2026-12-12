package dev.jun.gyeot.core;

/**
 * What is known of one model on one task, as one number with its doubt: a Beta posterior over its step success. The prior is
 * the most specific published score for the task (DecisionTaskTypes.external) counted as DecisionTaskTypes.priorTrials
 * pseudo-trials; on top come this phone's labelled trials, its verified real decisions (each whole) and whole tasks that ended
 * (each half, as ModelIntelligenceProfile.Measure counts them). With nothing known it is Beta(1, 1): one half.
 *
 * 준 (2026-12-10, "제대로된 체계를 구성한게 맞어? 뜬구름 잡는 소리만 하는데", "너가 직접 서치해서 디자인을 해야지"): a
 * published result was only a tie-break after the phone's own (mostly empty) measure, and an OpenRouter model had to pass the
 * phone's own trials before it was used at all, so AIMultiple's browser results moved nothing. Now they are evidence, weighed
 * against the phone's own as it comes.
 */
public record DecisionEvidence(
        double alpha,
        double beta,
        String index,
        double published,
        double priorTrials,
        double successes,
        double trials) {

    /** One-sided 90%: the success rate the model is at least at, nine times in ten. */
    private static final double Z = 1.2816;

    public static DecisionEvidence of(ModelIntelligenceProfile model, String taskType) {
        String index = model.externalFor(taskType);
        double published = index.isEmpty() ? Double.NaN : model.externalIndices().get(index);
        double w = index.isEmpty() || !Double.isFinite(published) ? 0 : DecisionTaskTypes.priorTrials(index, taskType);
        double p = w > 0 ? DecisionTaskTypes.asSuccess(index, published) : .5;
        ModelIntelligenceProfile.Measure m = model.taskSpecificScores().get(taskType);
        double s = m == null ? 0 : m.correct() + m.realCorrect() + .5 * m.taskWins();
        double n = m == null ? 0 : m.total() + m.realTotal() + .5 * m.taskTotal();
        return new DecisionEvidence(1 + w * p + s, 1 + w * (1 - p) + (n - s), w > 0 ? index : "", published, w, s, n);
    }

    /** The expected success of a step. */
    public double mean() {
        return alpha / (alpha + beta);
    }

    /** The lower one-sided 90% bound (normal approximation of the Beta). */
    public double lower() {
        double m = mean(), k = alpha + beta;
        return Math.max(0, m - Z * Math.sqrt(m * (1 - m) / (k + 1)));
    }

    /** How much is known beyond the uniform start: published pseudo-trials and this phone's own. */
    public double weight() {
        return priorTrials + trials;
    }

    /** "기대 83% · 하한 77%" */
    public String said() {
        return "기대 " + Math.round(mean() * 100) + "% · 하한 " + Math.round(lower() * 100) + "%";
    }
}
