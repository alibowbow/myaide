package dev.jun.gyeot.core;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Locale;

/**
 * A model's answer stream that broke off before it ended (준's 작업창, 2026-12-04: "작업을 마치지 못했어요. read interrupted by close()
 * on another thread", the same after 재개; "왜 중간에 멈춘거야?"). The socket was closed under the read while nobody had pressed
 * stop, and the turn ended with the raw message. A broken round is a model request that never finished: its function calls never
 * ran (they run only after a completed stream), so the same request goes once more, twice at most, after a short pause, unless
 * the broken part had started hosted work (code, a picture) whose result is unknown: that is never replayed. What happened —
 * how long after the request, how long after the last piece, over which connection — is said in the note and in the error.
 */
public final class StreamDrop {
    private StreamDrop() {}
    /** Times the same round is sent again after its stream broke. */
    public static final int RETRIES = 2;
    /** The stream ended (end of input) before the response said it was complete. */
    public static final class Ended extends IllegalStateException {
        public Ended(String message) { super(message); }
    }
    /** A broken stream or a failed connection, not a stop (a stop's InterruptedIOException says "요청을 멈췄어요."). */
    public static boolean dropped(Throwable error) {
        if (error instanceof Ended) return true;
        if (!(error instanceof IOException)) return false;
        return !(error instanceof InterruptedIOException) || error instanceof java.net.SocketTimeoutException
            || !"요청을 멈췄어요.".equals(error.getMessage());
    }
    /** Whether to send the round again: a drop, not stopped, no hosted work started in the broken part, tries left. */
    public static boolean again(Throwable error, int drops, boolean hostedStarted, boolean stopped) {
        return dropped(error) && !stopped && !hostedStarted && drops < RETRIES;
    }
    /** The pause before try n (1-based): 1.5 s, then 4 s. */
    public static long pauseMs(int n) { return n <= 1 ? 1_500 : 4_000; }
    /** "요청 후 3분 12초 · 마지막 조각 뒤 41초 · 직접 연결 · read interrupted by close() on another thread". heard 0: nothing came. */
    public static String why(Throwable error, long sentNanos, long heardNanos, long nowNanos, boolean direct) {
        StringBuilder out = new StringBuilder("요청 후 ").append(span(nowNanos - sentNanos));
        out.append(heardNanos == 0 ? " · 받은 조각 없음" : " · 마지막 조각 뒤 " + span(nowNanos - heardNanos));
        out.append(direct ? " · 직접 연결(공개 DNS)" : " · 휴대폰 연결");
        String message = error == null ? "" : error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage().strip();
        if (!message.isEmpty()) out.append(" · ").append(message.length() > 160 ? message.substring(0, 160) + "…" : message);
        return out.toString();
    }
    /** The note under an answer that went on after a drop. */
    public static String note(String provider, String why) { return provider + " 연결이 응답 도중 끊겨 같은 요청을 다시 보냈어요 (" + why + ")."; }
    /** The stage line while waiting to send again. */
    public static String stage(int n) { return "연결이 끊겨 다시 요청하는 중 (" + n + "/" + RETRIES + ")"; }
    /** The turn's error once the round cannot go on: what broke, when, and what was not repeated. */
    public static String failed(String provider, String why, int tries, boolean hostedStarted) {
        String what = provider + " 연결이 응답 도중 끊겼어요 (" + why + ").";
        if (hostedStarted) return what + " 끊긴 응답이 코드 실행·그림을 시작한 뒤라 결과를 알 수 없어 다시 보내지 않았어요. 기록을 확인한 뒤 ‘재개’를 눌러 이어 가세요.";
        return what + (tries > 0 ? " 같은 요청을 " + tries + "번 다시 보냈지만 또 끊겼어요." : "")
            + " 네트워크가 바뀌었거나 휴대폰이 연결을 닫았을 수 있어요. 앞 단계의 결과는 남아 있으니 ‘재개’를 눌러 이어 가세요.";
    }
    static String span(long nanos) {
        long s = Math.max(0, Math.round(nanos / 1e9));
        return s >= 60 ? String.format(Locale.ROOT, "%d분 %d초", s / 60, s % 60) : s + "초";
    }
}
