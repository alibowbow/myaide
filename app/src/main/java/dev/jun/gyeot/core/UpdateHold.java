package dev.jun.gyeot.core;

import java.util.Collection;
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

    /**
     * Why the installer is opened: nothing ran (it was never held: as before, no notice is posted and nothing comes to the
     * front), the work it waited for ended, it waited LIMIT_MS, or 준 pressed '지금 설치'.
     */
    public enum Why { NONE, ENDED, TIMEOUT, ASKED }

    /** The notice when the app is away and a held update was let go; null when none is posted (it was never held). */
    public static String away(Why why) {
        return switch (why) {
            case ENDED -> "하던 작업이 끝났어요. 눌러서 설치 화면을 열어요.";
            case TIMEOUT -> "작업을 2시간 기다렸어요. 눌러서 설치 화면을 열어요. 설치하면 아직 하던 작업은 멈춰요.";
            case ASKED -> "눌러서 설치 화면을 열어요.";
            case NONE -> null;
        };
    }
    /** The updater's notice then (null: the installer's own words, as before). */
    public static String back(Why why) {
        return switch (why) {
            case ENDED -> "작업이 끝났어요 · 돌아오면 설치 화면을 열어요.";
            case TIMEOUT -> "2시간 기다렸어요 · 돌아오면 설치 화면을 열어요.";
            case ASKED -> "돌아오면 설치 화면을 열어요.";
            case NONE -> null;
        };
    }
    /**
     * An update let go while the app was away is opened when 준 is back, but only over the work it was let go with: work
     * started since then is held again (a new wait). After the time-out or '지금 설치', the jobs it gave up on may still run
     * (waitedFor: their ids); after the work ended, none may.
     */
    public static boolean stillGoes(Collection<String> waitedFor, Collection<String> runningNow) {
        for (String id : runningNow) if (waitedFor == null || !waitedFor.contains(id)) return false;
        return true;
    }
}
