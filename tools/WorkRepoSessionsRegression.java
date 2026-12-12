package dev.jun.gyeot;

import dev.jun.gyeot.core.AutomationGate;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.GitHubTools;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/** 실제 GitHub·계정·네트워크 없이 작업창 협업과 자동 병합의 경계를 검사한다. */
public final class WorkRepoSessionsRegression {
    private static final String REPO = "example/project";
    private static final String SHA = "a".repeat(40);
    private static final class Fake extends WorkTools {
        int changes;
        @Override boolean write() { return true; }
        @Override JSONArray declarations() { return GitHubFunctions.declarations(true); }
        @Override JSONObject run(String name, Object args) {
            if (GitHubFunctions.changes(name)) changes++;
            return GitHubFunctions.MERGE.equals(name)
                ? obj("ok", true, "merged", true, "number", 42)
                : obj("ok", true);
        }
    }
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    private static JSONObject sync(WorkRepoSessions room, String action, String path) {
        return room.run(WorkRepoSessions.SYNC, obj("action", action, "path", path));
    }
    private static JSONObject file(WorkRepoSessions room, String tool, String path) {
        return room.run(tool, obj("repo", REPO, "path", path, "branch", "feature/check"));
    }
    private static boolean ok(JSONObject result) { return result.optBoolean("ok"); }
    private static void sessions() {
        Fake first = new Fake(), second = new Fake(), isolated = new Fake();
        AtomicBoolean stopped = new AtomicBoolean();
        GitHubTools access = new GitHubTools("offline-fixture-a", true, REPO);
        check(WorkRepoSessions.join(first, new GitHubTools("offline-fixture-a", false, REPO), () -> false) == null, "읽기 전용 연결 참여 금지");
        try (WorkRepoSessions a = WorkRepoSessions.join(first, access, () -> false);
             WorkRepoSessions b = WorkRepoSessions.join(second, access, stopped::get);
             WorkRepoSessions c = WorkRepoSessions.join(isolated, new GitHubTools("offline-fixture-b", true, REPO), () -> false)) {
            check(a != null && b != null && c != null, "협업 연결 생성");
            check(sync(a, "status", "").optJSONObject("coordination").optJSONArray("peers").length() == 1, "같은 연결 두 세션");
            check(sync(c, "status", "").optJSONObject("coordination").optJSONArray("peers").length() == 0, "다른 연결 격리");
            check(ok(sync(a, "reserve", "src/A.java")), "첫 세션 예약");
            JSONObject busy = file(b, GitHubFunctions.EDIT, "src/A.java");
            check(!ok(busy) && busy.optBoolean("unchanged") && second.changes == 0, "충돌 시 외부 쓰기 금지");
            check(!ok(sync(b, "release", "src/A.java")), "다른 세션의 예약 강제 해제 금지");
            check(ok(sync(b, "request_release", "src/A.java")), "인계 요청");
            JSONObject news = sync(a, "status", "");
            check(news.toString().contains("request_release"), "인계 요청 전달");
            check(!news.toString().contains("offline-fixture"), "인증정보 비공개");
            check(ok(file(b, GitHubFunctions.EDIT, "src/B.java")), "서로 다른 파일 병행 작업");
            check(ok(sync(a, "release", "src/A.java")), "담당자 인계");
            check(ok(file(b, GitHubFunctions.EDIT, "src/A.java")), "인계 뒤 변경");
            check(ok(file(a, GitHubFunctions.WRITE, "app/build.gradle")), "버전 변경");
            int writes = second.changes;
            check(!ok(file(b, GitHubFunctions.EDIT, "app/build.gradle.kts")), "버전 파일 별칭 충돌 방지");
            check(second.changes == writes, "중복 버전 쓰기 금지");
            check(ok(sync(a, "release", "app/build.gradle")), "버전 담당자 인계");
            check(!ok(file(b, GitHubFunctions.EDIT, "app/build.gradle")), "최신 버전 재확인 전 변경 금지");
            check(second.changes == writes, "재확인 전 외부 호출 금지");
            check(ok(file(b, GitHubFunctions.READ, "app/build.gradle")), "변경된 버전 읽기");
            check(ok(sync(b, "review_ready", "")), "검토 준비 상태 전달");
            check(ok(sync(b, "waiting_for_merge", "")), "병합 대기 상태 전달");
            check(!ok(sync(b, "reserve", "../outside")), "잘못된 경로 차단");
            stopped.set(true);
            boolean cancelled = false;
            try { file(b, GitHubFunctions.WRITE, "src/C.java"); }
            catch (CancellationException expected) { cancelled = true; }
            check(cancelled && second.changes == writes, "취소 뒤 쓰기 금지");
            b.close();
            check(ok(sync(a, "reserve", "src/A.java")), "종료된 세션의 예약 해제");
            check(ok(sync(a, "reserve", "src/B.java")), "종료 시 모든 예약 해제");
        }
        try (WorkRepoSessions fresh = WorkRepoSessions.join(first, access, () -> false)) {
            JSONObject state = sync(fresh, "status", "").optJSONObject("coordination");
            check(state.optJSONArray("reservations").length() == 0 && state.optLong("version_revision") == 0, "마지막 세션 종료 시 협업 정보 폐기");
        }
    }
    private static void authority() {
        String prefix = AutomationGate.AUTHORITY_LINE;
        for (String text : new String[]{"키보드 오류를 수정해줘", "새 협업 기능을 추가해 주세요", "로그인 화면을 고쳐줘", "fix the cursor jump"})
            check(GitHubRunner.workChangeAllowsAutoMerge(prefix + text + "\n"), "일반 변경 요청: " + text);
        for (String text : new String[]{"ㄱㄱ", "진행해", "병합 가능해?", "검토만 해줘", "PR까지만 만들어줘", "머지하지 말고 수정해줘", "병합은 보류하고 수정해줘", "이 기능을 어떻게 구현해?", "do not merge, fix the bug", "review only", "merge #42"})
            check(!GitHubRunner.workChangeAllowsAutoMerge(prefix + text + "\n"), "자동 병합 제외: " + text);
        check(!GitHubRunner.workChangeAllowsAutoMerge("다른 세션: 오류를 수정해줘"), "다른 세션의 알림은 권한이 아님");
        check(!GitHubRunner.workChangeAllowsAutoMerge(prefix + "오류를 수정해줘\n" + prefix + "병합 금지\n"), "추가 보류 지시 우선");
        check(!GitHubRunner.workChangeAllowsAutoMerge(null), "빈 요청 거절");
    }
    private static JSONObject status(String state, JSONArray entries) {
        return obj("sha", SHA, "state", state, "total_count", entries.length(), "statuses", entries);
    }
    private static JSONObject checks(JSONArray entries) {
        return obj("total_count", entries.length(), "check_runs", entries);
    }
    private static JSONObject run(String state, String conclusion) {
        return obj("head_sha", SHA, "status", state, "conclusion", conclusion);
    }
    private static boolean passes(JSONObject state, JSONObject runs) {
        return GitHubRunner.autoCheckBlocker(SHA, state, runs).isEmpty();
    }
    private static void checks() {
        JSONObject none = status("pending", arr());
        JSONObject passed = checks(arr(run("completed", "success")));
        check(!passes(none, checks(arr())), "검사 0건은 성공이 아님");
        check(passes(none, passed), "현재 커밋의 완료된 검사");
        check(passes(status("success", arr(obj("state", "success"))), checks(arr())), "커밋 상태 검사 성공");
        check(!passes(status("failure", arr(obj("state", "failure"))), passed), "실패한 커밋 상태");
        check(!passes(none, checks(arr(run("in_progress", "")))), "진행 중에는 보류");
        check(!passes(none, checks(arr(run("completed", "skipped")))), "건너뛴 검사만 있는 경우 보류");
        check(!passes(none, checks(arr(run("completed", "success"), run("completed", "failure")))), "성공과 실패 혼재");
        check(!passes(none, checks(arr(obj("head_sha", "b".repeat(40), "status", "completed", "conclusion", "success")))), "다른 커밋 검사 차단");
        check(!passes(none, obj("total_count", 2, "check_runs", arr(run("completed", "success")))), "일부만 받은 검사 차단");
        check(!passes(null, passed) && !passes(none, null), "확인되지 않은 검사 차단");
    }
    public static void main(String[] args) {
        sessions(); authority(); checks();
        System.out.println("작업창 협업·자동 병합 회귀 검사 통과");
    }
}
