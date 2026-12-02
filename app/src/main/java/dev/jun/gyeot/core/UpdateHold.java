package dev.jun.gyeot.core;

import java.util.List;

/**
 * When the app's own updater hands a verified update to Android's installer (준: "업데이트 중에 작업이 중단되지 않도록 해줘").
 * Installing ends the app's process, so while work runs (InFlight) the installer waits: one short line says so where the
 * update is offered, with a small '지금 설치'. It goes on by itself when the last job ends, or after LIMIT_MS (work that
 * never ends must not keep the app old for good); '지금 설치' goes now after one question that names what stops. Either way
 * Android's installer asks 준 to confirm: nothing installs silently.
 */
public final class UpdateHold {
    private UpdateHold() {}
    /** How long an update waits for running work at most. */
    public static final long LIMIT_MS = 2 * 60 * 60_000L;

    public enum Move { INSTALL, WAIT }

    /**
     * running: jobs running now; since: when the wait began (0: it has not); asked: 준 pressed '지금 설치'. Waits only while
     * work runs and the wait is younger than LIMIT_MS.
     */
    public static Move decide(int running, long since, long now, boolean asked) {
        if (asked || running <= 0) return Move.INSTALL;
        if (since > 0 && now - since >= LIMIT_MS) return Move.INSTALL;
        return Move.WAIT;
    }

    /** The line where the update is offered: "작업 2개가 끝나면 업데이트할게요", one job by its name. */
    public static String line(int running, List<String> names) {
        if (running <= 0) return "";
        if (running == 1 && names != null && names.size() == 1) return "‘" + names.get(0) + "’" + (LabBook.batchim(names.get(0)) ? "이" : "가") + " 끝나면 업데이트할게요";
        return "작업 " + running + "개가 끝나면 업데이트할게요";
    }

    /** The one question before '지금 설치': what stops, and what comes of it. */
    public static String cuts(List<String> names) {
        String list = names == null || names.isEmpty() ? "하던 작업" : String.join(", ", names);
        return "지금 설치하면 앱이 다시 시작돼서 " + LabBook.ida(list) + " 멈춰요. 이어서 할 수 있는 건 업데이트 뒤 이어서 하고, 나머지는 무엇이 끊겼는지 알려 드릴게요.";
    }
}
