package dev.jun.gyeot;

import dev.jun.gyeot.core.Engine3dShot;
import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.GitHubTools;
import dev.jun.gyeot.core.MergeTask;
import dev.jun.gyeot.core.MergeTargets;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Runs the github_ functions (core/GitHubFunctions) for 작업창 with the user's token, straight to GitHub's REST API: the
 * token stays on the phone. Changes need the user's permission (GitHubTools.write). Direct file edits never touch the
 * default branch; an explicitly requested PR merge uses GitHub's merge endpoint and its repository rules.
 * Every call answers with a JSON object for the engine, {ok:false, error} when it failed. Blocking; network thread only.
 */
final class GitHubRunner extends WorkTools {
    private final GitHubTools github;
    interface Transport {
        OpenAiAccount.Http.Exchange open(String method, String url, Map<String, String> headers, byte[] body,
            int timeoutMs, AtomicReference<Runnable> cancel) throws java.io.IOException;
    }
    private final Transport transport;
    private final AtomicReference<Runnable> cancel;
    /** The user stopped the turn: no more GitHub calls. */
    private final java.util.function.BooleanSupplier stopped;
    /** Default branches looked up in this turn, by repository. */
    private final Map<String, String> defaults = new LinkedHashMap<>();
    private final Map<String, Integer> openedPulls = new LinkedHashMap<>();

    // 자동 병합 후보의 출처만 기록한다. 후보라고 해서 병합 권한이 생기는 것은 아니다.
    // 다른 실행의 브랜치, 모델이 언급한 PR 번호, 협업 알림으로는 이 기록을 만들 수 없다.
    private record LocalHead(String root, String tip, java.util.Set<String> paths) {}
    private record LocalPull(String repo, int number, String head, String base, LocalHead commits) {
        boolean matches(JSONObject pr) {
            return number > 0 && pr != null && pr.optInt("number") == number
                && refMatches(pr.optJSONObject("head"), head, commits.tip())
                && refMatches(pr.optJSONObject("base"), base, commits.root());
        }
        private boolean refMatches(JSONObject ref, String branch, String sha) {
            if (ref == null || ref.optJSONObject("repo") == null) return false;
            return repo.equalsIgnoreCase(ref.optJSONObject("repo").optString("full_name"))
                && branch.equals(ref.optString("ref")) && sha.equalsIgnoreCase(ref.optString("sha"));
        }
    }
    private final Map<String, LocalHead> localHeads = new LinkedHashMap<>();
    private final Map<Integer, LocalPull> localPulls = new LinkedHashMap<>();

    private void noteLocalCommit(String repo, String branch, String path, JSONObject result) {
        if (!chosen || !repo.equalsIgnoreCase(github.repo)) return;
        LocalHead previous = localHeads.remove(branch);
        localPulls.values().removeIf(pr -> pr.head().equals(branch));
        if (previous == null) return;
        JSONObject commit = result == null ? null : result.optJSONObject("commit");
        JSONArray parents = commit == null ? null : commit.optJSONArray("parents");
        if (parents == null || parents.length() != 1 || parents.optJSONObject(0) == null
                || !previous.tip().equalsIgnoreCase(parents.optJSONObject(0).optString("sha"))) return;
        String tip = commit.optString("sha").toLowerCase(java.util.Locale.ROOT);
        if (!tip.matches("[0-9a-f]{40}") || tip.equals(previous.tip())) return;
        java.util.Set<String> paths = new java.util.LinkedHashSet<>(previous.paths());
        paths.add(path);
        localHeads.put(branch, new LocalHead(previous.root(), tip, java.util.Set.copyOf(paths)));
    }

    private void noteLocalPull(String repo, String head, String base, JSONObject made) {
        if (!chosen || !repo.equalsIgnoreCase(github.repo) || head.equals(base)) return;
        LocalHead commits = localHeads.get(head);
        if (commits == null || commits.paths().isEmpty()) return;
        LocalPull candidate = new LocalPull(repo, made.optInt("number"), head, base, commits);
        if (candidate.matches(made) && "open".equals(made.optString("state"))
                && Boolean.FALSE.equals(made.opt("draft")) && !made.optBoolean("merged"))
            localPulls.put(candidate.number(), candidate);
    }

    private MergeTask mergeTask = MergeTask.from(null, "");
    private MergeTask lastRequest = mergeTask;
    private String reviewedHead = "", reviewedBase = "";
    private boolean mergeAttempted;
    private JSONObject mergeOutcome;
    /** A terminal PR/check observation, derived from GitHub data rather than model prose. */
    private JSONObject mergeInspectionOutcome;
    /** Several PRs in one request (MergeTask.numbers): which one is current, and those merged before it. */
    private int mergeIndex;
    private final JSONArray mergedSoFar = new JSONArray();

    GitHubRunner(GitHubTools github, AtomicReference<Runnable> cancel, java.util.function.BooleanSupplier stopped) {
        this(github, cancel, stopped, OpenAiAccount.Http::open);
    }
    GitHubRunner(GitHubTools github, AtomicReference<Runnable> cancel, java.util.function.BooleanSupplier stopped, Transport transport) {
        this.github = github; this.cancel = cancel; this.stopped = stopped; this.transport = transport;
    }
    boolean write() { return github.write; }
    // 설정에서 발급한 허용은 작업 시작 시 한 번 연결한다. 모델 인수나 다른 방의 알림으로 설정할 수 없다.
    private String autoBase = "";
    private java.util.function.BooleanSupplier autoGrant;
    private final java.util.Set<Integer> autoRead = new java.util.HashSet<>();
    private final Map<Integer, Map<String, String>> autoDiffs = new LinkedHashMap<>();
    private final java.util.Set<Integer> autoSent = new java.util.HashSet<>();

    void enableWorkAutoMerge(String base, java.util.function.BooleanSupplier stillAllowed) {
        if (!chosen || !github.write || autoGrant != null || stillAllowed == null || base == null || base.isBlank()) return;
        String checked = GitHubFunctions.branch(base);
        if (!checked.equals(base) || checked.startsWith("refs/") || checked.contains("//") || checked.endsWith(".")) return;
        autoBase = checked;
        autoGrant = stillAllowed;
    }
    private boolean autoAllowed() {
        if (autoGrant == null || autoBase.isEmpty() || !github.write || !chosen || mergeTask.requested || lastRequest.requested
                || stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) return false;
        try { return autoGrant.getAsBoolean(); }
        catch (RuntimeException unavailable) { return false; }
    }
    @Override JSONArray declarations() {
        JSONArray functions = GitHubFunctions.declarations(github.write);
        if (autoAllowed()) for (int i = 0; i < functions.length(); i++) {
            JSONObject f = functions.optJSONObject(i);
            if (f != null && GitHubFunctions.MERGE.equals(f.optString("name")))
                dev.jun.gyeot.core.Jsons.put(f, "description", "설정에서 허용한 대상에 이 실행이 직접 만든 PR만 병합합니다. PR과 전체 diff를 실제로 읽고 검토한 뒤 호출하세요. 현재 커밋과 GitHub 검사를 앱이 재확인합니다. 사용자 보류 지시가 있으면 호출하지 마세요.");
        }
        return functions;
    }
    boolean inspectMerge(JSONArray turns) {
        MergeTask next = MergeTask.from(turns, github.repo);
        next = next.withOpenedPr(openedPulls.getOrDefault(next.repo.toLowerCase(java.util.Locale.ROOT), 0));
        if (lastRequest.sameRequest(next)) return github.write && mergeTask.requested;
        lastRequest = next;
        mergeTask = next;
        reviewedHead = ""; reviewedBase = ""; mergeInspectionOutcome = null; mergeIndex = 0;
        mergeAttempted = false; mergeOutcome = null;
        while (mergedSoFar.length() > 0) mergedSoFar.remove(0);
        if (github.write && next.needsLookup()) {
            try {
                MergeTargets.Target target = MergeTargets.resolve(next, path -> {
                    Reply reply = call("GET", GitHubFunctions.getPath(path), null, null, true);
                    if (reply.status == 404 && path.matches(".*/pulls/[0-9]+")) return null;
                    if (reply.status >= 300) throw new IllegalStateException(reply.error);
                    return reply.json;
                });
                mergeTask = target.task();
                reviewedHead = target.head().toLowerCase(java.util.Locale.ROOT);
                reviewedBase = target.base();
            } catch (java.util.concurrent.CancellationException stopped) { throw stopped; }
            catch (Exception error) { mergeInspectionOutcome = GitHubFunctions.failure(error.getMessage() == null ? "병합할 PR을 조회하지 못했어요." : error.getMessage()); }
        }
        return github.write && mergeTask.requested;
    }
    /** The repository is the one on the conversation's own picker (a 작업창 room): what the user asks about is looked for there first. */
    private boolean chosen;
    GitHubRunner chosen() { chosen = true; return this; }

    /** 설정의 사전 허용을 좁히는 조건이다. 이 함수의 결과만으로 권한을 발급하지 않는다.
     * WorkBook.authority가 표시한 현재 실행의 사용자 지시만 받는다. 명시적인 병합 요청은
     * 기존 MergeTask 경로에서 따로 처리하고, 애매한 표현은 자동 병합에서 제외한다. */
    static boolean workChangeAllowsAutoMerge(String authority) {
        if (authority == null || authority.isBlank() || authority.length() > 4000) return false;
        String prefix = dev.jun.gyeot.core.AutomationGate.AUTHORITY_LINE;
        StringBuilder original = new StringBuilder();
        for (String line : authority.split("\n")) {
            if (line.isBlank()) continue;
            if (!line.startsWith(prefix)) return false;
            original.append(line.substring(prefix.length()).strip()).append(' ');
        }
        String text = java.text.Normalizer.normalize(original.toString(), java.text.Normalizer.Form.NFKC)
            .strip().toLowerCase(java.util.Locale.ROOT);
        if (text.isBlank() || text.matches("(?s).*[?`\"“”‘’<>].*") || text.contains("://")) return false;
        String compact = text.replaceAll("[\\s\\p{Z}]+", "");
        if (compact.matches("(?s).*(?:병합|머지|풀리퀘스트|풀리퀘|보류|금지|취소|철회|중단|중지|멈춰|기다려|나중에|아직|하지마|하지말|하지않|하지는|말고|말아|하지말아|안해|안돼|하면안|건드리지|하지않기|제외하고|먼저물어|물어봐|허락|승인|확인받|확인후|확인하고나서|검토후|검토만|리뷰만|분석만|읽기만|설명만|계획만|제안만|코드만|까지만|될까|가능해|어떻게|방법을|예시로|라면|경우에만).*")) return false;
        if (text.matches("(?s).*(?:\\bpr(?![a-z0-9_])|pull\\s*request|\\bmerge|\\b(?:no|not|never|don.t|dont|without|only|unless|until|if|when|after|wait|hold|stop|cancel|skip|review|explain|plan|example|suggest|could|would|can|should)\\b).*")) return false;
        // 단순 계속 요청, 상태 확인, 자료 문구에 들어 있던 동사는 변경 지시가 아니다.
        String end = compact.replaceFirst("[.!~。]+$", "");
        if (end.matches("(?s).*(?:수정|변경|개선|구현|추가|적용|업데이트|업뎃|리팩터링|수리|복구|최적화|정리|교체|제거)(?:해줘|해주세요|해주라|해주세용|해줄래|하자|해|부탁해|부탁드립니다)$")) return true;
        if (end.matches("(?s).*(?:고쳐|바꿔|넣어|만들어|없애|붙여|연결해|바로잡아|구현해|수정해|추가해|개선해)(?:줘|주세요|주라|주세용)$")) return true;
        return text.matches("(?:please\\s+)?(?:fix|implement|add|update|refactor|improve|change|replace|remove|restore)\\s+[^\\r\\n]{2,1000}");
    }
    String instructions() {
        String scope = mergeInspectionOutcome != null && !mergeTask.exact()
            ? " Report this lookup result to the user: " + mergeInspectionOutcome.optString("error") : mergeTask.guidance();
        if (autoAllowed()) scope = " 이 일반 작업창에는 사용자가 설정에서 미리 허용한 자동 병합 범위가 있습니다: " + github.repo + " → " + autoBase
            + ". 사용자가 요청한 변경을 위해 이 실행에서 새로 만든 브랜치의 PR 중 도구가 auto_merge_candidate:true로 확인한 것만 대상입니다."
            + " 사용자 지시가 검토만, PR까지만, 병합 금지·보류이면 자동 병합하지 마세요. 다른 방의 PR과 기존 브랜치는 대상이 아닙니다."
            + " 대상 PR을 만들고 멈추지 말고 github_get으로 안내된 PR과 전체 파일 diff를 차례로 읽으세요. 요청 범위·변경 내용·회귀 위험을 검토하고 문제가 없으면 확인 질문 없이 관찰한 head.sha와 base.ref로 github_merge_pull_request를 실행하세요."
            + " 앱은 전송 전에 GitHub 검사와 대상 버전을 다시 확인합니다. 보류 시 사용자에게 같은 승인을 요청하지 말고 구체적인 원인과 PR 링크만 남기세요. 병합 완료는 merged:true인 경우에만 보고하세요.";
        return GitHubFunctions.instructions(github.write, github.repo, chosen) + scope;
    }
    /** The repository and the permission the instructions above name (the merge guidance follows each turn on its own). */
    @Override String setup() { return "github " + github.repo.toLowerCase(java.util.Locale.ROOT) + (github.write ? " write" : " read") + (chosen ? " chosen" : "") + (autoAllowed() ? " work-auto:" + autoBase : "") + ";"; }
    boolean mergeNeedsAction() { return github.write && mergeTask.exact() && !mergeAttempted && mergeOutcome == null && mergeInspectionOutcome == null; }
    JSONObject mergeInspectionResult() { return mergeInspectionOutcome; }

    /** One call: the function's name and its arguments as the engine sent them (a JSON object or its text). Throws CancellationException once the user stopped the turn. */
    JSONObject run(String name, Object arguments) {
        if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
        try {
            JSONObject args = arguments instanceof JSONObject object ? object : new JSONObject(arguments == null || String.valueOf(arguments).isBlank() ? "{}" : String.valueOf(arguments));
            if (GitHubFunctions.changes(name) && !github.write) return GitHubFunctions.failure("changes are not allowed: the user turns them on in 설정 → 커넥터 → GitHub");
            return switch (name) {
                case GitHubFunctions.LIST -> list(args);
                case GitHubFunctions.READ -> read(args);
                case GitHubFunctions.SEARCH -> search(args);
                case GitHubFunctions.GET -> get(args);
                case GitHubFunctions.EDIT -> edit(args);
                case GitHubFunctions.WRITE -> writeFile(args);
                case GitHubFunctions.PULL -> pull(args);
                case GitHubFunctions.MERGE -> {
                    if (!mergeTask.requested && autoGrant != null) yield automaticMerge(args);
                    JSONObject result = merge(args);
                    if (!mergeAttempted && !result.optBoolean("merged")) yield result.put("unchanged", true);
                    mergeOutcome = result;
                    yield advance(result);
                }
                default -> GitHubFunctions.failure("unknown function " + name);
            };
        } catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) { return GitHubFunctions.failure(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
    }

    private JSONObject list(JSONObject args) throws Exception {
        String repo = GitHubFunctions.repo(args), path = GitHubFunctions.path(args.optString("path"), false);
        Reply reply = call("GET", GitHubFunctions.contents(repo, path, args.optString("ref")), null, null);
        if (reply.json instanceof JSONArray items) return ok().put("path", path).put("entries", GitHubFunctions.listing(items));
        return GitHubFunctions.failure(path + " is a file; read it with github_read");
    }
    private JSONObject read(JSONObject args) throws Exception {
        String repo = GitHubFunctions.repo(args), path = GitHubFunctions.path(args.optString("path"), true);
        String content = raw(repo, path, args.optString("ref"));
        JSONObject part = GitHubFunctions.lines(content, args.optInt("start_line", 1), args.optInt("end_line", 0));
        return ok().put("path", path).put("total_lines", part.getInt("total_lines")).put("start_line", part.getInt("start")).put("end_line", part.getInt("end"))
            .put("more_lines", part.getBoolean("more")).put("text", part.getString("text"));
    }
    private JSONObject search(JSONObject args) throws Exception {
        String repo = GitHubFunctions.repo(args), query = args.optString("query").strip();
        if (query.isEmpty()) return GitHubFunctions.failure("query is empty");
        if (!args.optString("path").isBlank()) {
            String path = GitHubFunctions.path(args.optString("path"), true), content = raw(repo, path, args.optString("ref"));
            return ok().put("source", "direct_file").put("path", path).put("matches", GitHubFunctions.findLines(content, query));
        }
        Reply reply = call("GET", GitHubFunctions.API + "/search/code?per_page=30&q=" + java.net.URLEncoder.encode(query + " repo:" + repo, StandardCharsets.UTF_8), null, null);
        JSONArray matches = GitHubFunctions.matches((JSONObject) reply.json);
        return ok().put("matches", matches).put("source", "github_index").put("note", matches.length() == 0 ? "GitHub 검색 인덱스에 없을 수 있어요. 파일 경로를 알면 path와 ref를 넣어 실제 파일에서 query 문자열을 검색하세요. 0건이 소스에 없다는 뜻은 아닙니다." : "");
    }
    private JSONObject get(JSONObject args) throws Exception {
        String path = GitHubFunctions.getPath(args.optString("path"));
        String route = path.split("\\?", 2)[0], repo = GitHubFunctions.API + "/repos/" + mergeTask.repo;
        boolean prRead = mergeTask.exact() && route.equalsIgnoreCase(repo + "/pulls/" + current());
        boolean statusRead = mergeTask.exact() && !reviewedHead.isEmpty() && route.equalsIgnoreCase(repo + "/commits/" + reviewedHead + "/status");
        boolean checksRead = mergeTask.exact() && !reviewedHead.isEmpty() && route.equalsIgnoreCase(repo + "/commits/" + reviewedHead + "/check-runs");
        Reply reply;
        try { reply = call("GET", path, null, null); }
        catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) {
            if (prRead || statusRead || checksRead) mergeInspectionOutcome = GitHubFunctions.failure("병합 확인 중 GitHub 조회에 실패했어요. " + e.getMessage());
            throw e;
        }
        String already = "";
        if (prRead) {
            observeMergePr(reply.json instanceof JSONObject pr ? pr : new JSONObject());
            // Already merged, with more to go: on to the next one in the list.
            if (mergeInspectionOutcome != null && mergeInspectionOutcome.optBoolean("merged") && mergeIndex + 1 < mergeTask.numbers.size())
                already = advance(mergeInspectionOutcome).optString("note");
        }
        if (statusRead && reply.json instanceof JSONObject status && java.util.Set.of("pending", "failure", "error").contains(status.optString("state"))
                && (status.optInt("total_count") > 0 || status.optJSONArray("statuses") != null && status.getJSONArray("statuses").length() > 0))
            mergeInspectionOutcome = GitHubFunctions.failure("PR의 커밋 검사가 아직 성공하지 않았어요. GitHub 검사 상태: " + status.optString("state"));
        if (checksRead && reply.json instanceof JSONObject checks && checks.optJSONArray("check_runs") != null) {
            JSONArray runs = checks.getJSONArray("check_runs");
            for (int i = 0; i < runs.length(); i++) {
                JSONObject run = runs.optJSONObject(i);
                if (run != null && (!"completed".equals(run.optString("status")) || !java.util.Set.of("success", "neutral", "skipped").contains(run.optString("conclusion"))))
                    mergeInspectionOutcome = GitHubFunctions.failure("PR의 GitHub 검사가 진행 중이거나 성공하지 않았어요. 검사 결과를 확인한 뒤 다시 요청해 주세요.");
            }
        }
        String rawData = String.valueOf(GitHubFunctions.compactGet(route, reply.json));
        String visible = GitHubFunctions.clip(rawData);
        JSONObject answer = ok().put("data", visible);
        if (!localPulls.isEmpty() && autoAllowed()) observeAutoReview(path, reply.json, rawData.equals(visible), answer);
        return already.isEmpty() ? answer : answer.put("note", already);
    }
    /** The PR of the request now being merged (the first, then each next one after a merge). */
    private int current() { return mergeTask.numbers.isEmpty() ? 0 : mergeTask.numbers.get(Math.min(mergeIndex, mergeTask.numbers.size() - 1)); }
    /**
     * One PR of a list is done. Merged with more to go: it is kept, the next becomes current with a fresh review, and the
     * result names it. Not merged (or the last one): the result says which were merged before and which were not.
     */
    private JSONObject advance(JSONObject result) {
        if (mergeTask.numbers.size() < 2) return result;
        try {
            int done = current();
            if (result.optBoolean("merged") && mergeIndex + 1 < mergeTask.numbers.size()) {
                mergedSoFar.put(done); mergeIndex++;
                reviewedHead = ""; reviewedBase = ""; mergeAttempted = false; mergeOutcome = null; mergeInspectionOutcome = null;
                return result.put("next_pr", current()).put("note", "PR #" + done + " 병합 완료. 다음 PR #" + current() + "도 같은 방법으로: 먼저 repos/" + mergeTask.repo + "/pulls/" + current() + "를 읽고 확인한 뒤 병합하세요.");
            }
            JSONArray merged = new JSONArray(mergedSoFar.toString()), left = new JSONArray();
            if (result.optBoolean("merged")) merged.put(done);
            for (int i = mergeIndex + (result.optBoolean("merged") ? 1 : 0); i < mergeTask.numbers.size(); i++) left.put(mergeTask.numbers.get(i));
            result.put("merged_prs", merged).put("not_merged_prs", left);
            if (left.length() > 0) result.put("note", "PR #" + done + "에서 멈췄어요. 그 뒤의 PR은 병합하지 않았어요: " + left);
            return result;
        } catch (org.json.JSONException impossible) { return result; }
    }
    private void observeMergePr(JSONObject pr) throws Exception {
        JSONObject head = pr.optJSONObject("head"), base = pr.optJSONObject("base");
        if (head == null || base == null || !head.optString("sha").matches("[0-9a-fA-F]{40}") || base.optString("ref").isBlank()) {
            mergeInspectionOutcome = GitHubFunctions.failure("PR의 커밋과 대상 브랜치를 확인하지 못했어요."); return;
        }
        String sha = head.optString("sha").toLowerCase(java.util.Locale.ROOT), target = base.optString("ref");
        if ((!mergeTask.base.isEmpty() && !mergeTask.base.equals(target)) || (!reviewedHead.isEmpty() && (!reviewedHead.equals(sha) || !reviewedBase.equals(target)))) {
            mergeInspectionOutcome = GitHubFunctions.failure("PR의 커밋 또는 대상 브랜치가 승인한 대상과 달라요. 변경 내용을 확인한 뒤 다시 요청해 주세요."); return;
        }
        if (reviewedHead.isEmpty()) { reviewedHead = sha; reviewedBase = target; }
        if (pr.optBoolean("merged")) {
            mergeInspectionOutcome = pr.optString("merge_commit_sha").matches("[0-9a-fA-F]{40}")
                ? merged(pr, current(), sha, target, "", true)
                : GitHubFunctions.failure("PR은 병합됨으로 표시되지만 병합 커밋을 확인하지 못했어요.").put("outcome", "unknown");
        } else if (!"open".equals(pr.optString("state"))) mergeInspectionOutcome = GitHubFunctions.failure("닫힌 PR은 병합할 수 없어요. PR 상태를 확인하세요.");
        else if (pr.optBoolean("draft")) mergeInspectionOutcome = GitHubFunctions.failure("아직 초안인 PR이에요. 검토 준비 상태로 바꾼 뒤 병합하세요.");
        else if (Boolean.FALSE.equals(pr.opt("mergeable")) || "dirty".equals(pr.optString("mergeable_state"))) mergeInspectionOutcome = GitHubFunctions.failure("병합 충돌이 있어요. 작업 브랜치에서 충돌을 해결한 뒤 다시 요청해 주세요.");
        else if ("blocked".equals(pr.optString("mergeable_state"))) mergeInspectionOutcome = GitHubFunctions.failure("PR의 검사·리뷰 조건을 먼저 확인해야 해요. GitHub 병합 상태: blocked");
    }
    private JSONObject edit(JSONObject args) throws Exception {
        String repo = GitHubFunctions.repo(args), path = GitHubFunctions.path(args.optString("path"), true), branch = working(repo, args.optString("branch"), args.optString("base"));
        String madeFrom = createdFrom;
        JSONObject meta = (JSONObject) call("GET", GitHubFunctions.contents(repo, path, branch), null, null).json;
        String before = raw(repo, path, branch);
        String after = GitHubFunctions.apply(before, args.optJSONArray("edits"));
        if (after.equals(before)) return GitHubFunctions.failure("the edits change nothing");
        JSONObject commit = put(repo, path, branch, after, meta.optString("sha"), args.optString("message", "Update " + path));
        JSONObject done = ok().put("branch", branch).put("path", path).put("commit", commit.optJSONObject("commit") == null ? "" : commit.optJSONObject("commit").optString("html_url"))
            .put("note", "Committed. Open a pull request with github_pull_request when the work is done.");
        if (!madeFrom.isEmpty()) done.put("created_from", madeFrom);
        return done;
    }
    private JSONObject writeFile(JSONObject args) throws Exception {
        String repo = GitHubFunctions.repo(args), path = GitHubFunctions.path(args.optString("path"), true), branch = working(repo, args.optString("branch"), args.optString("base"));
        String madeFrom = createdFrom, sha = "";
        Reply existing = call("GET", GitHubFunctions.contents(repo, path, branch), null, null, true);
        if (existing.status < 300 && existing.json instanceof JSONObject meta) sha = meta.optString("sha");
        JSONObject commit = put(repo, path, branch, args.optString("content"), sha, args.optString("message", (sha.isEmpty() ? "Add " : "Update ") + path));
        JSONObject done = ok().put("branch", branch).put("path", path).put("created", sha.isEmpty()).put("commit", commit.optJSONObject("commit") == null ? "" : commit.optJSONObject("commit").optString("html_url"));
        if (!madeFrom.isEmpty()) done.put("created_from", madeFrom);
        return done;
    }
    private JSONObject pull(JSONObject args) throws Exception {
        String repo = GitHubFunctions.repo(args), head = GitHubFunctions.branch(args.optString("head"));
        String base = args.optString("base").isBlank() ? defaultBranch(repo) : GitHubFunctions.branch(args.optString("base"));
        JSONObject body = new JSONObject().put("title", args.optString("title", head)).put("head", head).put("base", base).put("body", args.optString("body"));
        JSONObject made = (JSONObject) call("POST", GitHubFunctions.API + "/repos/" + repo + "/pulls", body.toString(), "application/json").json;
        int number = made.optInt("number");
        if (number > 0) openedPulls.merge(repo.toLowerCase(java.util.Locale.ROOT), number, (one, two) -> one.equals(two) ? one : -1);
        noteLocalPull(repo, head, base, made);
        JSONObject result = ok().put("number", made.optInt("number")).put("url", made.optString("html_url"));
        if (autoAllowed() && repo.equalsIgnoreCase(github.repo)) {
            LocalPull p = localPulls.get(number);
            boolean candidate = p != null && p.base().equals(autoBase) && p.head().equals(head) && p.matches(made);
            result.put("auto_merge_candidate", candidate);
            if (candidate) {
                String route = "repos/" + repo + "/pulls/" + number;
                result.put("review_pr", route).put("review_files", route + "/files?per_page=100")
                    .put("note", "현재 실행의 자동 병합 후보예요. 지정한 두 경로를 순서대로 읽고 변경 내용을 검토하세요. 검토를 통과하면 다시 묻지 말고 병합 도구를 호출하세요.");
            } else result.put("note", "현재 실행이 만든 브랜치·커밋 연결 또는 허용 대상이 일치하지 않아 자동 병합에서 제외했어요.");
        }
        return result;
    }
    /** App-owned proposal application: one new branch/ref, never an update to an existing branch. */
    JSONObject commitFiles(String repo, String branch, JSONArray files, String message) throws Exception {
        if (!github.write) return GitHubFunctions.failure("GitHub 쓰기 허용이 필요해요.");
        repo = GitHubFunctions.repo(new JSONObject().put("repo", repo)); branch = GitHubFunctions.branch(branch);
        if (!branch.matches("team/[a-f0-9]{32}") || files.length() == 0 || files.length() > 64) return GitHubFunctions.failure("팀 작업 브랜치와 파일 목록을 확인해 주세요.");
        String base = defaultBranch(repo), api = GitHubFunctions.API + "/repos/" + repo;
        JSONObject reference = (JSONObject)call("GET", api + "/git/ref/heads/" + GitHubFunctions.encodePath(base), null, null).json;
        String parent = reference.getJSONObject("object").getString("sha");
        if (!parent.matches("[a-fA-F0-9]{40}")) throw new IllegalStateException("기준 커밋을 확인하지 못했어요.");
        JSONObject commit = (JSONObject)call("GET", api + "/git/commits/" + parent, null, null).json;
        String baseTree = commit.getJSONObject("tree").getString("sha"); JSONArray entries = new JSONArray();
        if (!baseTree.matches("[a-fA-F0-9]{40}")) throw new IllegalStateException("기준 파일 트리를 확인하지 못했어요.");
        JSONObject treeListing = (JSONObject)call("GET", api + "/git/trees/" + baseTree + "?recursive=1", null, null).json;
        Map<String,String> modes = new LinkedHashMap<>(); JSONArray nodes = treeListing.optJSONArray("tree");
        for (int i = 0; nodes != null && i < nodes.length(); i++) { JSONObject node = nodes.optJSONObject(i); if (node != null) modes.put(node.optString("path"), node.optString("mode")); }
        java.util.Set<String> paths = new java.util.HashSet<>();
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.getJSONObject(i); String path = GitHubFunctions.path(file.optString("path"), true), content;
            if (!paths.add(path)) throw new IllegalArgumentException("같은 파일의 제안이 겹쳐요.");
            String mode = "100644";
            if ("edit".equals(file.optString("mode"))) {
                mode = modes.getOrDefault(path, "");
                if (!mode.equals("100644") && !mode.equals("100755")) throw new IllegalStateException("편집할 일반 파일의 권한을 확인하지 못했어요: " + path);
                content = GitHubFunctions.apply(raw(repo, path, parent), file.getJSONArray("edits"));
            }
            else if ("create".equals(file.optString("mode"))) {
                Reply exists = call("GET", GitHubFunctions.contents(repo, path, parent), null, null, true);
                if (exists.status != 404) throw new IllegalStateException(exists.status < 300 ? "이미 있는 파일을 새 파일 제안으로 덮어쓸 수 없어요: " + path : exists.error);
                content = file.getString("content");
            } else throw new IllegalArgumentException("파일 제안 방식을 확인해 주세요.");
            entries.put(new JSONObject().put("path", path).put("mode", mode).put("type", "blob").put("content", content));
        }
        JSONObject tree = (JSONObject)call("POST", api + "/git/trees", new JSONObject().put("base_tree", baseTree).put("tree", entries).toString(), "application/json").json;
        JSONObject made = (JSONObject)call("POST", api + "/git/commits", new JSONObject().put("message", message).put("tree", tree.getString("sha")).put("parents", new JSONArray().put(parent)).toString(), "application/json").json;
        String sha = made.getString("sha");
        if (!sha.matches("[a-fA-F0-9]{40}")) throw new IllegalStateException("반영 커밋을 확인하지 못했어요.");
        try { call("POST", api + "/git/refs", new JSONObject().put("ref", "refs/heads/" + branch).put("sha", sha).toString(), "application/json"); }
        catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception failure) {
            Reply check = call("GET", api + "/git/ref/heads/" + GitHubFunctions.encodePath(branch), null, null, true);
            if (check.status >= 300 || !(check.json instanceof JSONObject value) || !sha.equals(value.optJSONObject("object") == null ? "" : value.getJSONObject("object").optString("sha")))
                return GitHubFunctions.failure("팀 브랜치 생성 결과를 확인하지 못했어요. 중복 반영하지 말고 브랜치를 조회해 주세요.").put("outcome", "unknown").put("branch", branch).put("commit_sha", sha);
        }
        return ok().put("repo", repo).put("branch", branch).put("base", base).put("base_sha", parent).put("commit_sha", sha)
            .put("commit", "https://github.com/" + repo + "/commit/" + sha).put("files", files.length()).put("merged", false)
            .put("note", "팀 제안을 새 브랜치의 한 커밋으로 반영했습니다. PR을 열고 검사 결과를 확인하세요. main은 변경하지 않았습니다.");
    }

    private static boolean openLocal(LocalPull p, JSONObject pr) {
        return p.matches(pr) && "open".equals(pr.optString("state")) && Boolean.FALSE.equals(pr.opt("draft"))
            && Boolean.FALSE.equals(pr.opt("merged")) && pr.optInt("changed_files", -1) == p.commits().paths().size();
    }

    // 파일명만 받은 compare 요약, 잘린 응답, 바이너리, 다른 실행이 섞인 변경은 검토 근거로 인정하지 않는다.
    private static Map<String, String> localDiff(LocalPull p, Object value) {
        if (!(value instanceof JSONArray files) || files.length() == 0 || files.length() > 100
                || files.length() != p.commits().paths().size()) return null;
        Map<String, String> patches = new LinkedHashMap<>();
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file == null || !(file.opt("patch") instanceof String patch) || patch.isBlank()) return null;
            String path = file.optString("filename"), status = file.optString("status");
            if (!p.commits().paths().contains(path) || patches.containsKey(path)
                    || !("added".equals(status) || "modified".equals(status)) || path.startsWith(".github/workflows/")) return null;
            int adds = 0, removes = 0;
            for (String line : patch.split("\n")) {
                if (line.startsWith("+")) adds++;
                if (line.startsWith("-")) removes++;
            }
            if (adds != file.optInt("additions", -1) || removes != file.optInt("deletions", -1) || adds + removes == 0) return null;
            patches.put(path, status + "\n" + patch);
        }
        return patches;
    }
    private void observeAutoReview(String path, Object payload, boolean complete, JSONObject answer) throws Exception {
        for (LocalPull p : localPulls.values()) {
            if (!p.base().equals(autoBase) || autoSent.contains(p.number())) continue;
            String url = GitHubFunctions.API + "/repos/" + p.repo() + "/pulls/" + p.number();
            if (url.equalsIgnoreCase(path)) {
                autoRead.remove(p.number()); autoDiffs.remove(p.number());
                if (complete && payload instanceof JSONObject pr && openLocal(p, pr)) autoRead.add(p.number());
                answer.put("auto_pr_verified", autoRead.contains(p.number()));
            } else if ((url + "/files?per_page=100").equalsIgnoreCase(path)) {
                autoDiffs.remove(p.number());
                Map<String, String> changes = complete && autoRead.contains(p.number()) ? localDiff(p, payload) : null;
                if (changes != null) autoDiffs.put(p.number(), changes);
                answer.put("auto_diff_verified", changes != null);
                if (changes == null) answer.put("auto_hold", "현재 PR에 포함된 변경 전체를 확인하지 못했어요. 일부만 읽은 상태로 자동 병합하지 않아요.");
            }
        }
    }

    private static JSONObject autoHold(String reason) throws Exception {
        return GitHubFunctions.failure(reason).put("unchanged", true).put("auto_merge_held", true);
    }

    // GitHub의 빈 status 응답은 pending일 수 있다. 성공한 검사 0건을 통과로 해석하지 않는다.
    static String autoCheckBlocker(String sha, JSONObject status, JSONObject checks) {
        if (status == null || checks == null || !sha.equalsIgnoreCase(status.optString("sha"))) return "현재 커밋의 검사 응답을 확인하지 못했어요.";
        JSONArray statuses = status.optJSONArray("statuses"), runs = checks.optJSONArray("check_runs");
        if (statuses == null || runs == null || status.optInt("total_count", -1) != statuses.length()
                || checks.optInt("total_count", -1) != runs.length()) return "GitHub 검사 목록이 불완전해요.";
        if (statuses.length() > 0 && !"success".equals(status.optString("state"))) return "커밋 검사가 진행 중이거나 실패했어요.";
        for (int i = 0; i < statuses.length(); i++) {
            JSONObject item = statuses.optJSONObject(i);
            if (item == null || !"success".equals(item.optString("state"))) return "성공하지 않은 커밋 검사가 있어요.";
        }
        int passed = statuses.length();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject item = runs.optJSONObject(i);
            if (item == null || !sha.equalsIgnoreCase(item.optString("head_sha"))) return "다른 커밋의 검사 결과가 섞여 있어요.";
            if (!"completed".equals(item.optString("status"))) return "GitHub 검사가 아직 진행 중이에요.";
            String conclusion = item.optString("conclusion");
            if ("success".equals(conclusion)) passed++;
            else if (!"neutral".equals(conclusion) && !"skipped".equals(conclusion)) return "성공하지 않은 GitHub 검사가 있어요: " + conclusion;
        }
        return passed > 0 ? "" : "현재 커밋에서 성공한 검사가 0건이라 자동 병합을 보류했어요.";
    }

    private JSONObject automaticMerge(JSONObject args) throws Exception {
        if (!autoAllowed()) return autoHold("자동 병합 허용이 꺼졌거나 작업 범위가 바뀌었어요.");
        String repo = GitHubFunctions.repo(args), text = String.valueOf(args.opt("number"));
        if (!repo.equalsIgnoreCase(github.repo) || !text.matches("[1-9][0-9]{0,8}")) return autoHold("허용된 저장소와 PR 번호가 아니에요.");
        int n = Integer.parseInt(text);
        LocalPull p = localPulls.get(n);
        if (p == null || !p.repo().equalsIgnoreCase(repo) || !autoBase.equals(p.base()) || !autoBase.equals(args.optString("base"))
                || !p.commits().tip().equalsIgnoreCase(args.optString("expected_head_sha"))) return autoHold("현재 실행에서 만든 PR·커밋·대상 브랜치와 일치하지 않아요.");
        if (autoSent.contains(n)) return GitHubFunctions.failure("이미 전송한 병합 요청이에요. PR 상태만 조회하세요.").put("outcome", "unknown");
        if (!autoRead.contains(n) || !autoDiffs.containsKey(n)) return autoHold("PR과 전체 변경 내역을 먼저 읽고 검토해야 해요.");
        String root = GitHubFunctions.API + "/repos/" + p.repo(), url = root + "/pulls/" + n, sha = p.commits().tip();
        String method = args.optString("merge_method").strip();
        try {
            JSONObject info = (JSONObject) call("GET", root, null, null).json;
            if (method.isEmpty()) method = info.optBoolean("allow_merge_commit") ? "merge" : info.optBoolean("allow_squash_merge") ? "squash" : info.optBoolean("allow_rebase_merge") ? "rebase" : "";
            boolean allowed = switch (method) {
                case "merge" -> info.optBoolean("allow_merge_commit");
                case "squash" -> info.optBoolean("allow_squash_merge");
                case "rebase" -> info.optBoolean("allow_rebase_merge");
                default -> false;
            };
            if (!allowed) return autoHold("저장소에서 허용한 병합 방식이 아니에요.");
            Object files = call("GET", url + "/files?per_page=100", null, null).json;
            if (!autoDiffs.get(n).equals(localDiff(p, files))) return autoHold("검토 후 변경 내역이 달라졌어요.");
            JSONObject status = (JSONObject) call("GET", root + "/commits/" + sha + "/status?per_page=100", null, null).json;
            JSONObject checks = (JSONObject) call("GET", root + "/commits/" + sha + "/check-runs?per_page=100", null, null).json;
            String blocked = autoCheckBlocker(sha, status, checks);
            if (!blocked.isEmpty()) return autoHold(blocked);
            JSONObject pr = (JSONObject) call("GET", url, null, null).json;
            if (!openLocal(p, pr) || !Boolean.TRUE.equals(pr.opt("mergeable")) || !"clean".equals(pr.optString("mergeable_state")))
                return autoHold("커밋·기준 브랜치가 변경됐거나 충돌·필수 리뷰 등 병합 조건이 충족되지 않았어요.");
            if (!autoAllowed() || localPulls.get(n) != p) return autoHold("전송 전에 작업 또는 자동 병합 허용이 변경됐어요.");
            return submitMerge(url, pr, n, sha, p.base(), method, true);
        } catch (java.util.concurrent.CancellationException cancelled) { throw cancelled; }
        catch (Exception failure) {
            if (autoSent.contains(n)) return GitHubFunctions.failure("병합 전송 뒤 결과를 확정하지 못했어요. PR 상태만 조회하세요.").put("outcome", "unknown");
            return autoHold("자동 병합 사전 검증 실패: " + (failure.getMessage() == null ? "GitHub 응답을 확인할 수 없어요." : failure.getMessage()));
        }
    }

    /** Merge only the reviewed head into the requested base; GitHub enforces protection, permissions and required checks. */
    private JSONObject merge(JSONObject args) throws Exception {
        if (!mergeTask.exact()) {
            if (mergeInspectionOutcome != null) return mergeInspectionOutcome;
            return GitHubFunctions.failure(mergeTask.requested ? "어느 저장소의 PR을 병합할지 확인해 주세요." : "현재 지시에 PR 병합 요청이 없어요.");
        }
        String repo = GitHubFunctions.repo(args), numberText = String.valueOf(args.opt("number"));
        if (!numberText.matches("[1-9][0-9]{0,8}")) return GitHubFunctions.failure("number must be a positive pull request number");
        int number = Integer.parseInt(numberText);
        String expected = args.optString("expected_head_sha").strip().toLowerCase(java.util.Locale.ROOT);
        if (!expected.matches("[0-9a-f]{40}")) return GitHubFunctions.failure("expected_head_sha must be the full head.sha read from the current PR");
        String base = GitHubFunctions.branch(args.optString("base")), method = args.optString("merge_method").strip();
        if (!method.isEmpty() && !java.util.Set.of("merge", "squash", "rebase").contains(method)) return GitHubFunctions.failure("merge_method must be merge, squash or rebase");
        if (!repo.equalsIgnoreCase(mergeTask.repo) || number != current() || !expected.equals(reviewedHead) || !base.equals(reviewedBase))
            return GitHubFunctions.failure("승인한 PR의 실제 조회 결과와 병합 대상이 일치하지 않아요. 정확한 PR을 github_get으로 먼저 읽어 주세요. 변경된 커밋이나 다른 대상은 새 승인이 필요해요.");
        if (mergeInspectionOutcome != null) return mergeInspectionOutcome;
        String url = GitHubFunctions.API + "/repos/" + repo + "/pulls/" + number;
        // A second model tool call, even with a new call ID, must never replay a mutation.
        if (mergeAttempted) {
            if (mergeOutcome != null && !"unknown".equals(mergeOutcome.optString("outcome"))) return mergeOutcome;
            JSONObject result = verifyMerge(url, new JSONObject(), number, expected, base, method);
            if (result.optBoolean("merged")) mergeOutcome = result;
            return result;
        }
        JSONObject pr = (JSONObject) call("GET", url, null, null).json;
        if (!matches(pr, expected, base)) return GitHubFunctions.failure("PR의 커밋 또는 대상 브랜치가 바뀌었어요. github_get으로 PR을 다시 읽고 변경 내용을 확인하세요.");
        if (pr.optBoolean("merged")) {
            if (!pr.optString("merge_commit_sha").matches("[0-9a-fA-F]{40}")) return GitHubFunctions.failure("PR은 병합됨으로 표시되지만 병합 커밋을 확인하지 못했어요.").put("outcome", "unknown");
            return merged(pr, number, expected, base, "", true);
        }
        if (!pr.optString("state").equals("open")) return GitHubFunctions.failure("닫힌 PR은 병합할 수 없어요. PR 상태를 확인하세요.");
        if (pr.optBoolean("draft")) return GitHubFunctions.failure("아직 초안인 PR이에요. 검토 준비 상태로 바꾼 뒤 병합하세요.");
        if (Boolean.FALSE.equals(pr.opt("mergeable")) || pr.optString("mergeable_state").equals("dirty"))
            return GitHubFunctions.failure("병합 충돌이 있어요. 작업 브랜치에서 충돌을 해결한 뒤 PR을 다시 확인하세요.");
        if (method.isEmpty()) {
            JSONObject info = (JSONObject) call("GET", GitHubFunctions.API + "/repos/" + repo, null, null).json;
            method = info.optBoolean("allow_merge_commit") ? "merge" : info.optBoolean("allow_squash_merge") ? "squash" : info.optBoolean("allow_rebase_merge") ? "rebase" : "";
            if (method.isEmpty()) return GitHubFunctions.failure("저장소에서 허용한 병합 방식을 확인하지 못했어요. 저장소 설정을 읽고 merge_method를 지정하세요.");
        }
        return submitMerge(url, pr, number, expected, base, method, false);
    }

    private JSONObject submitMerge(String url, JSONObject pr, int number, String expected, String base, String method, boolean automatic) throws Exception {
        JSONObject body = new JSONObject().put("sha", expected).put("merge_method", method);
        Reply reply;
        if (automatic) {
            if (!autoAllowed()) return autoHold("자동 병합 허용이 철회됐어요.");
            if (!autoSent.add(number)) return GitHubFunctions.failure("이미 병합 요청을 보냈어요. 상태만 조회하세요.").put("outcome", "unknown");
        } else mergeAttempted = true;
        try { reply = call("PUT", url + "/merge", body.toString(), "application/json", true); }
        catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) {
            return verifyMerge(url, pr, number, expected, base, method);
        }
        if (reply.status >= 500) return verifyMerge(url, pr, number, expected, base, method).put("http_error", reply.error);
        if (reply.status >= 300) {
            String hint = switch (reply.status) {
                case 401, 403 -> " 토큰의 저장소 접근 및 Contents·Pull requests 쓰기 권한, GitHub의 거절 사유를 확인하세요.";
                case 405 -> " 필수 검사·리뷰·병합 규칙 또는 충돌 때문에 GitHub가 병합을 허용하지 않았어요. PR 상태를 확인하세요.";
                case 409 -> " PR에 새 커밋이 추가됐어요. PR을 다시 읽고 검토한 뒤 새 head.sha로 요청하세요.";
                case 422 -> " PR 상태와 저장소에서 허용하는 병합 방식을 확인하세요.";
                default -> " PR 상태와 GitHub가 반환한 이유를 확인하세요.";
            };
            return GitHubFunctions.failure(reply.error + hint).put("url", pr.optString("html_url"));
        }
        if (!(reply.json instanceof JSONObject)) return verifyMerge(url, pr, number, expected, base, method);
        JSONObject result = (JSONObject) reply.json;
        if (!(result.opt("merged") instanceof Boolean)) return verifyMerge(url, pr, number, expected, base, method);
        if (!result.optBoolean("merged")) return GitHubFunctions.failure("GitHub가 병합 완료를 확인하지 않았어요: " + result.optString("message")).put("url", pr.optString("html_url"));
        if (!result.optString("sha").matches("[0-9a-fA-F]{40}")) return verifyMerge(url, pr, number, expected, base, method);
        return merged(pr, number, expected, base, method, false).put("merge_sha", result.optString("sha")).put("message", result.optString("message"));
    }
    /** A lost/malformed response or server error can hide a completed merge. Read once; never replay PUT. */
    private JSONObject verifyMerge(String url, JSONObject pr, int number, String head, String base, String method) throws Exception {
        if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
        try {
            JSONObject after = (JSONObject) call("GET", url, null, null).json;
            if (matches(after, head, base) && after.optBoolean("merged") && after.optString("merge_commit_sha").matches("[0-9a-fA-F]{40}"))
                return merged(after, number, head, base, method, true).put("verified_after_connection_error", true);
        } catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception ignored) {}
        return GitHubFunctions.failure("병합 결과를 확정할 수 없어요. PR의 merged 상태를 다시 확인하세요. 병합 요청을 자동으로 반복하지 마세요.")
            .put("outcome", "unknown").put("url", pr.optString("html_url"));
    }
    private static boolean matches(JSONObject pr, String sha, String base) {
        return pr.optJSONObject("head") != null && pr.optJSONObject("base") != null
            && sha.equalsIgnoreCase(pr.optJSONObject("head").optString("sha")) && base.equals(pr.optJSONObject("base").optString("ref"));
    }
    private static JSONObject merged(JSONObject pr, int number, String head, String base, String method, boolean already) throws Exception {
        return ok().put("merged", true).put("already_merged", already).put("number", number).put("url", pr.optString("html_url"))
            .put("base", base).put("head_sha", head).put("merge_sha", pr.optString("merge_commit_sha")).put("merge_method", method);
    }

    /** Where the last working() call made a new branch from ("" when the branch already existed). */
    private String createdFrom = "";
    /**
     * The branch to change: checked, never the default one; when it does not exist yet it is made from base (a branch,
     * tag or commit), or from the default branch when base is empty.
     */
    private String working(String repo, String requested, String base) throws Exception {
        createdFrom = "";
        String branch = GitHubFunctions.branch(requested), main = defaultBranch(repo);
        if (branch.equals(main)) throw new IllegalArgumentException("never change the default branch (" + main + "): use a new branch and open a pull request");
        Reply found = call("GET", GitHubFunctions.API + "/repos/" + repo + "/branches/" + GitHubFunctions.encodePath(branch), null, null, true);
        if (found.status == 404) {
            String from = base == null || base.isBlank() ? main : base.strip(), sha = startPoint(repo, from);
            Reply created = call("POST", GitHubFunctions.API + "/repos/" + repo + "/git/refs", new JSONObject().put("ref", "refs/heads/" + branch).put("sha", sha).toString(), "application/json");
            createdFrom = from + " @ " + sha;
            if (chosen && repo.equalsIgnoreCase(github.repo)) {
                localHeads.remove(branch);
                localPulls.values().removeIf(pr -> pr.head().equals(branch));
                if (created.status == 201 && created.json instanceof JSONObject ref
                        && ("refs/heads/" + branch).equals(ref.optString("ref"))
                        && ref.optJSONObject("object") != null && sha.equalsIgnoreCase(ref.optJSONObject("object").optString("sha")))
                    localHeads.put(branch, new LocalHead(sha, sha, java.util.Set.of()));
            }
        } else if (found.status >= 300) throw new IllegalStateException(found.error);
        return branch;
    }
    /** The commit a new branch starts at: a full sha as given, else the branch head, else what GitHub resolves (a tag or short sha). */
    private String startPoint(String repo, String ref) throws Exception {
        if (ref.matches("[0-9a-fA-F]{40}")) return ref.toLowerCase(java.util.Locale.ROOT);
        String name = GitHubFunctions.branch(ref);
        Reply head = call("GET", GitHubFunctions.API + "/repos/" + repo + "/git/ref/heads/" + GitHubFunctions.encodePath(name), null, null, true);
        if (head.status < 300 && head.json instanceof JSONObject headRef && headRef.optJSONObject("object") != null
                && headRef.getJSONObject("object").optString("sha").matches("[0-9a-fA-F]{40}")) return headRef.getJSONObject("object").optString("sha");
        Reply commit = call("GET", GitHubFunctions.API + "/repos/" + repo + "/commits/" + GitHubFunctions.encodePath(name), null, null, true);
        if (commit.status < 300 && commit.json instanceof JSONObject resolved && resolved.optString("sha").matches("[0-9a-fA-F]{40}")) return resolved.optString("sha");
        throw new IllegalArgumentException("base not found: " + name + " (use an existing branch, tag or commit sha)");
    }
    private String defaultBranch(String repo) throws Exception {
        String known = defaults.get(repo);
        if (known != null) return known;
        String branch = ((JSONObject) call("GET", GitHubFunctions.API + "/repos/" + repo, null, null).json).optString("default_branch", "main");
        defaults.put(repo, branch);
        return branch;
    }
    private JSONObject put(String repo, String path, String branch, String content, String sha, String message) throws Exception {
        JSONObject body = new JSONObject().put("message", message).put("branch", branch).put("content", Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8)));
        if (sha != null && !sha.isBlank()) body.put("sha", sha);
        JSONObject result = (JSONObject) call("PUT", GitHubFunctions.contents(repo, path, null), body.toString(), "application/json").json;
        noteLocalCommit(repo, branch, path, result);
        return result;
    }
    private <T> T readWithReconnect(java.util.concurrent.Callable<T> operation) throws Exception {
        for (int attempt = 0; ; attempt++) {
            if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            try { return operation.call(); }
            catch (java.io.IOException error) {
                if (!dev.jun.gyeot.core.StreamDrop.again(error, attempt, false, stopped.getAsBoolean())) throw error;
                try { Thread.sleep(dev.jun.gyeot.core.StreamDrop.pauseMs(attempt + 1)); }
                catch (InterruptedException stop) { Thread.currentThread().interrupt(); throw new java.util.concurrent.CancellationException(); }
            }
        }
    }

    /**
     * 전용 3D 촬영은 이 작업창에서 engine 저장소를 선택했을 때만 제공한다.
     * 기존 GitHub 읽기 연결을 사용하므로 토큰을 WebView나 모델에 넘길 필요가 없다.
     * 저장소·커밋·모듈 경로를 임의로 지정하는 새 도구는 공개하지 않는다.
     */
    boolean offersEngine3d() {
        return chosen && Engine3dShot.REPO.equalsIgnoreCase(github.repo)
                && github.token != null && !github.token.isBlank() && !stopped.getAsBoolean();
    }

    /** 고정된 장면 묶음을 준비하는 작업 스레드에서만 호출한다. */
    byte[] engine3dSource(String path) throws Exception {
        return engine3dSource(path, false);
    }

    byte[] engine3dSource(String path, boolean summer) throws Exception {
        if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new java.util.concurrent.CancellationException("3D 촬영 준비를 멈췄어요.");
        if (!offersEngine3d()) throw new IllegalStateException("이 작업창에서 engine 저장소를 선택하고 GitHub 읽기 연결을 확인해 주세요.");
        if (!Engine3dPage.allowedPath(path, summer) || Engine3dShot.SUMMER_PAGE.equals(path))
            throw new IllegalArgumentException("촬영용으로 허용하지 않은 3D 모듈이에요.");
        // 같은 장면에 쓰이는 엔진과 작품 모듈은 모두 같은 고정 커밋에서 받는다.
        String revision = summer ? Engine3dShot.SUMMER_REVISION : Engine3dShot.REVISION;
        String source = raw(Engine3dShot.REPO, path, revision);
        if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new java.util.concurrent.CancellationException("3D 촬영 준비를 멈췄어요.");
        if (source == null || source.isBlank()) throw new IllegalStateException("3D 촬영에 필요한 모듈이 비어 있어요: " + path);
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 4 * 1024 * 1024) throw new IllegalStateException("촬영 모듈 크기 제한을 넘었어요: " + path);
        return bytes;
    }

    /** A file's text at a ref, any size up to 10 MB (the raw media type). */
    private String raw(String repo, String path, String ref) throws Exception {
        if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
        return readWithReconnect(() -> rawOnce(repo, path, ref));
    }
    private String rawOnce(String repo, String path, String ref) throws Exception {
        Map<String, String> headers = headers("application/vnd.github.raw+json");
        try (OpenAiAccount.Http.Exchange response = transport.open("GET", GitHubFunctions.contents(repo, path, ref), headers, null, 60_000, cancel)) {
            String text = OpenAiAccount.Http.read(response.body, 10 * 1024 * 1024);
            if (response.status >= 300) throw new IllegalStateException(problem(response.status, text));
            return text;
        } finally { if (cancel != null) cancel.set(null); }
    }

    private static final class Reply { int status; Object json; String error = ""; }
    private Reply call(String method, String url, String body, String type) throws Exception { return call(method, url, body, type, false); }
    /** A REST call; a failed one throws unless soft, when its status and error come back instead. */
    private Reply call(String method, String url, String body, String type, boolean soft) throws Exception {
        if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException("작업을 멈췄어요.");
        if ("GET".equals(method)) return readWithReconnect(() -> callOnce(method, url, body, type, soft));
        return callOnce(method, url, body, type, soft);
    }
    private Reply callOnce(String method, String url, String body, String type, boolean soft) throws Exception {
        Map<String, String> headers = headers("application/vnd.github+json");
        if (type != null) headers.put("Content-Type", type);
        try (OpenAiAccount.Http.Exchange response = transport.open(method, url, headers, body == null ? null : body.getBytes(StandardCharsets.UTF_8), 60_000, cancel)) {
            String text = OpenAiAccount.Http.read(response.body, 4 * 1024 * 1024);
            Reply reply = new Reply(); reply.status = response.status;
            try { reply.json = text.strip().startsWith("[") ? new JSONArray(text) : new JSONObject(text.isBlank() ? "{}" : text); } catch (Exception e) { reply.json = new JSONObject(); }
            if (response.status >= 300) {
                reply.error = problem(response.status, text);
                if (!soft) throw new IllegalStateException(reply.error);
            }
            return reply;
        } finally { if (cancel != null) cancel.set(null); }
    }
    private Map<String, String> headers(String accept) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + github.token); headers.put("Accept", accept);
        headers.put("X-GitHub-Api-Version", "2022-11-28"); headers.put("User-Agent", "gyeot-app");
        return headers;
    }
    /** GitHub's own words for a failure, with the status; never the token. */
    private static String problem(int status, String text) {
        String message = "";
        try { message = new JSONObject(text).optString("message"); } catch (Exception ignored) {}
        String hint = status == 401 ? " (the GitHub token is wrong or expired)" : status == 403 ? " (the token may lack permission for this repository or action)" : status == 404 ? " (not found, or the token cannot see it)" : status == 409 ? " (the resource changed meanwhile; read it again)" : status == 422 ? " (GitHub refused the values)" : "";
        return "GitHub " + status + (message.isBlank() ? "" : ": " + message) + hint;
    }
    private static JSONObject ok() { try { return new JSONObject().put("ok", true); } catch (Exception e) { throw new IllegalStateException(e); } }
}

