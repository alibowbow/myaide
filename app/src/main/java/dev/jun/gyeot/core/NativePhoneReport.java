package dev.jun.gyeot.core;

/**
 * The voice model's report after its own phone steps: once a phone_action
 * is asked, what the model says is held until the local completion check has looked at the screen, then played, replaced by
 * a notice, or turned into one more working turn. One phase, one version:
 *
 * <pre>
 * IDLE ──acting()──▶ ACTING ──beginCheck()──▶ CHECKING ──finish: reset()──▶ IDLE
 *                      ▲                          │
 *                      └──── keepWorking() ◀──────┘   (an unverified report gets one more working turn)
 *                      └──── checkEnded(v) ◀──────┘   (a step was asked while the check ran: that check is stale)
 * reset() from any phase: the user spoke, the job was stopped, the connection was replaced, the call started.
 * </pre>
 *
 * The version changes on every acting() and reset(), so a check that started before either is stale (current() is false) and
 * may neither play nor speak; only one check runs at a time.
 *
 * <p>On GPT-Live the voice calls no functions: its hands do, and the app gets their answer before the voice says anything.
 * What is held there is that answer, never the voice's sound, which comes in real time (the drive's reports were held 4 to
 * 10 s, the whole length of the speech, for a check that took 80 to 376 ms). next() says what becomes of it.
 */
public final class NativePhoneReport {
    public enum Phase { IDLE, ACTING, CHECKING }
    private volatile Phase phase = Phase.IDLE;
    private volatile long version;

    /** A phone_action was asked: what the model says next is held for the check. */
    public synchronized void acting() { if (phase != Phase.CHECKING) phase = Phase.ACTING; version++; }
    /** Reports are held (a phone step was asked, or its report is being checked). */
    public boolean holding() { return phase != Phase.IDLE; }
    public Phase phase() { return phase; }
    /** Starts the check of a held report: its version, or -1 when one is already running (a second one never starts). */
    public synchronized long beginCheck() {
        if (phase == Phase.CHECKING) return -1;
        phase = Phase.CHECKING; return version;
    }
    /** That check is still the one to finish: nothing reset or re-armed the report since it began. */
    public boolean current(long checked) { return checked >= 0 && checked == version && phase == Phase.CHECKING; }
    /** An unverified report gets one more working turn: reports stay held for it. */
    public synchronized void keepWorking(long checked) { if (current(checked)) phase = Phase.ACTING; }
    /**
     * A check that ended stale: when a phone step was asked while it ran (acting() moved the version but kept CHECKING, so
     * no second check started), the job is working again, and the next report is held and checked as usual. Before, the
     * phase stayed CHECKING with nothing left to end it, and every later report was dropped as "확인 중".
     */
    public synchronized void checkEnded(long checked) { if (checked >= 0 && checked != version && phase == Phase.CHECKING) phase = Phase.ACTING; }
    /** Nothing held any more: the check finished, the user spoke, the job stopped or the connection changed. */
    public synchronized void reset() { phase = Phase.IDLE; version++; }

    /** What becomes of an answer of GPT-Live's hands before the voice says it. */
    public enum Next {
        /** Said now: no phone step came before it, or a progress line no nudge may follow. */
        SAY,
        /** Nothing yet: a phone step is still out, and its result brings the hands' next answer. */
        WAIT,
        /** Not said: the hands are told to go on with the job, and their next answer is for the same hand-off. */
        NUDGE,
        /** Checked on the screen first, then said (or a notice, or one more working turn). */
        CHECK,
        /** Another check runs: this answer is looked at once that one ends. */
        AFTER_CHECK
    }
    /**
     * What becomes of the hands' answer: phase and pending are the report's phase and the phone calls still out; nudge is
     * whether the job may be nudged on (it is on, its nudges are not spent, the user did not say stop, and the hands did
     * something since the last nudge). Silence or a progress line ("…검색할게요", "여는 중이에요") claims nothing: the job
     * goes on unheard, since the voice said its own short preface as it handed the request off; where no nudge may follow, a
     * progress line is said and silence is checked. A result is checked first. Nothing is held for the voice's sound.
     */
    public static Next next(Phase phase, int pending, String answer, boolean nudge) {
        if (phase == null || phase == Phase.IDLE) return Next.SAY;
        if (phase == Phase.CHECKING) return Next.AFTER_CHECK;
        if (pending > 0) return Next.WAIT;
        boolean silent = answer == null || answer.isBlank();
        if (silent || !PhoneTools.settled(answer)) return nudge ? Next.NUDGE : silent ? Next.CHECK : Next.SAY;
        return Next.CHECK;
    }
}
