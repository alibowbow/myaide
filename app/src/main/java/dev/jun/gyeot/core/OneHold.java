package dev.jun.gyeot.core;

/**
 * 폰 조작 switched on for one press when it was off (음성조작's "<글자> 눌러 줘", a button said by name, 디시전's tap) and off
 * again when the last such press lets go. Each press holds; only the last one to let go switches it off, and only if the gate
 * is still the one switched on here (the user or the voice assistant may have switched it on, off or on again meanwhile).
 *
 * 2026-12-09 09:19 "크롬 브라우저 새 탭 열어줘.": finding ‘새 탭’ on Chrome switched it on and, done, posted its switch-off; the
 * press right after saw it still on, held nothing, and the switch-off then ran under the press: "‘새 탭’ 못 눌렀어요 · 폰 조작이
 * 중지되어 이전 요청을 취소했어요." Now the find and the press both hold, and the gate goes off after the press.
 *
 * Every call on the one thread that switches 폰 조작 (Android's main thread): take, then letGo with what take gave.
 */
public final class OneHold {
    /** What take gives when nothing is held (폰 조작 was already on by someone else, or would not switch on). */
    public static final long NONE = Long.MIN_VALUE;
    private final PhoneGate gate;
    private int holds;
    private long generation = NONE;

    public OneHold(PhoneGate gate) { this.gate = gate; }

    /**
     * One press holds 폰 조작: a hold more when it is on from here already, switched on (arm) when it is off, NONE when it is on
     * from elsewhere (that one is not ours to switch off) or arm would not switch it on. arm may throw (the phone locked …).
     */
    public synchronized long take(Runnable arm) {
        if (holds > 0 && gate.armed() && gate.generation() == generation) { holds++; return generation; }
        if (gate.armed()) return NONE;
        arm.run();
        if (!gate.armed()) return NONE;
        holds = 1;
        generation = gate.generation();
        return generation;
    }

    /**
     * A hold let go (what take gave): true when it was the last and 폰 조작 is still the one switched on here, so the caller
     * switches it off. A hold from before 폰 조작 went off or on again elsewhere counts for nothing.
     */
    public synchronized boolean letGo(long token) {
        if (token == NONE || token != generation || holds <= 0) return false;
        if (--holds > 0) return false;
        return gate.armed() && gate.generation() == generation;
    }

    /** How many presses hold it now (tests). */
    public synchronized int holds() { return holds; }
}
