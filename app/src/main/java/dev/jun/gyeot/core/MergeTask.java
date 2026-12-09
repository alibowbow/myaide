package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Only a user turn can request a merge. The selected room and the preceding discussion can identify its subject.
 * History is replayed in order: a question, cancellation, unrelated task or terminal answer closes the
 * scope. A short continuation can retain a still-active scope but cannot create or revive one.
 * A release shorthand or an unnamed PR is resolved against GitHub before a write. Head/base pins come from GET.
 * Several PRs named as one plain list ("#76이랑 #77", "#76, #77", "PR 76 and 77") are merged in that order, one at a time;
 * numbers with other words between them ("PR 27 머지해 줘 (fixes #12)") stay ambiguous.
 */
public final class MergeTask {
    public final boolean requested;
    public final String repo, base;
    /** The first PR to merge (0 for none); numbers: all of them, in the order named. */
    public final int number;
    public final List<Integer> numbers;
    final String release;
    final boolean alsoPrNumber;
    final int discussedPr;
    /** The most PRs one request may name. */
    static final int MOST = 10;
    /** What may stand between the numbers of one list: spaces, commas, "이랑", "과", "and", "번", another "PR" or "#" before the next. */
    private static final Pattern LIST_GAP = Pattern.compile("(?i)(?:[\\s,，·/&+]|번|이랑|랑|하고|그리고|및|와|과|and)*");
    /** "머지하고 진행", "병합한 뒤 다음 단계로 진행해 줘": merge first, then continue the current work. */
    private static final String NEXT_STEP = "(?s).*(?:머지|병합)\\s*(?:하고|한\\s*(?:뒤|후|다음)(?:에)?|후(?:에)?)\\s*(?:바로\\s*)?(?:다음\\s*(?:단계|작업)(?:으로|로)?\\s*)?(?:진행|계속)\\s*(?:해\\s*줘|해\\s*주세요|해|하자)?[.!~ ]*";
    /** One standalone number such as "27" or "27번", only inside an explicit merge command; never "3분", "2개", "0.4.77" or "01:30". */
    private static final String BARE_NUMBER = "(?<![0-9A-Za-z가-힣._#/:-])([1-9][0-9]{0,8})(?:\\s*번)?(?:이랑|랑|하고|과|와|을|를|은|는|이|가)?(?![0-9A-Za-z가-힣%/:_-]|[.,]\\d)";
    private static final Pattern RELEASE = Pattern.compile("(?i)(?<![a-z0-9._/-])(?:v?(\\d+(?:\\.\\d+){1,3})|(?:버전\\s*|version\\s+|v)(\\d+)|(\\d+)\\s*버전)(?![a-z0-9_]|\\.\\d)");
    private static final Pattern PR_REF = Pattern.compile("(?i)(?:\\bpr\\s*#?\\s*|pull request\\s*#?\\s*|#)([1-9][0-9]{0,8})(?![0-9])(?!\\s*(?:개|건))");
    private MergeTask(boolean requested, String repo, List<Integer> numbers, String base) {
        this(requested, repo, numbers, base, "", false, 0);
    }
    private MergeTask(boolean requested, String repo, List<Integer> numbers, String base, String release, boolean alsoPrNumber, int discussedPr) {
        this.requested = requested; this.repo = repo; this.numbers = List.copyOf(numbers); this.number = numbers.isEmpty() ? 0 : numbers.get(0); this.base = base;
        this.release = release; this.alsoPrNumber = alsoPrNumber; this.discussedPr = discussedPr;
    }
    public boolean needsLookup() { return requested && !repo.isEmpty() && numbers.isEmpty(); }
    /** A PR created by the room's own GitHub tool while the current answer was still running. */
    public MergeTask withOpenedPr(int pr) {
        if (!needsLookup() || discussedPr != 0 || pr == 0) return this;
        return new MergeTask(requested, repo, numbers, base, release, alsoPrNumber, pr);
    }
    public boolean sameRequest(MergeTask other) {
        return requested == other.requested && repo.equalsIgnoreCase(other.repo) && numbers.equals(other.numbers) && base.equals(other.base)
            && release.equals(other.release) && alsoPrNumber == other.alsoPrNumber && discussedPr == other.discussedPr;
    }
    MergeTask resolved(int pr) { return new MergeTask(requested, repo, List.of(pr), base); }
    public boolean exact() { return requested && !repo.isEmpty() && number > 0; }
    public String guidance() {
        if (!requested) return " No active explicit merge authorization exists in this turn. Read-only questions and check requests do not authorize merging. Do not call github_merge_pull_request.";
        if (!exact()) return " The user requested a merge but its exact repository and PR number are missing or ambiguous. Inspect read-only if useful, then ask for the exact target; do not select or merge a candidate yourself.";
        if (numbers.size() > 1) {
            StringBuilder list = new StringBuilder(); for (int n : numbers) list.append(list.length() == 0 ? "#" : ", #").append(n);
            return " Active user-authorized merge scope: " + repo + " PRs " + list + ", in this order" + (base.isEmpty() ? ", each into its existing base" : ", into " + base)
                + ". Merge them one at a time, starting with #" + number + ": read exactly repos/" + repo + "/pulls/{number} for the current one, pin its head SHA and base, check it, merge it;"
                + " the merge result names the next PR (next_pr). Stop at the first that cannot be merged and report which were merged and which were not."
                + " Never switch targets or refresh a changed head and merge it automatically. Report blockers honestly.";
        }
        return " Active user-authorized merge scope: " + repo + " PR #" + number + (base.isEmpty() ? " into this PR's existing base" : " into " + base)
            + ". First read exactly repos/" + repo + "/pulls/" + number + ". Pin the observed head SHA and base. Never switch targets or refresh a changed head and merge it automatically. Report blockers honestly.";
    }
    public static MergeTask from(JSONArray turns, String configuredRepo) {
        MergeTask active = empty();
        String contextRepo = GitHubTools.repo(configuredRepo), contextBase = "";
        List<Integer> contextNumbers = List.of();
        int discussed = 0;
        for (int i = 0; turns != null && i < turns.length(); i++) {
            JSONObject turn = turns.optJSONObject(i);
            if (turn == null) continue;
            if (turn.optBoolean("merge_scope_closed")) { active = empty(); contextRepo = GitHubTools.repo(configuredRepo); contextNumbers = List.of(); contextBase = ""; discussed = 0; continue; }
            String role = turn.optString("role"), text = clean(turn.optString("content"));
            if (role.equals("assistant")) {
                // A PR mentioned in the answer is a referent for a later user command, never permission.
                if (active.requested && !GitHubFunctions.promisesMerge(text)) { active = empty(); contextNumbers = List.of(); contextBase = ""; }
                discussed = discussedPr(text, contextRepo);
                continue;
            }
            if (!role.equals("user")) continue;
            if (continuation(text)) { if (!active.requested) { contextNumbers = List.of(); contextBase = ""; } continue; }
            boolean direct = direct(text);
            Target target = target(text, direct);
            if (!direct) {
                discussed = 0;
                active = empty(); contextNumbers = List.of(); contextBase = "";
                // A user-named PR can supply context to the very next explicit merge instruction.
                // A later bare continuation still cannot authorize a merge.
                if (safe(text) && !target.numbers.isEmpty() && !target.ambiguous) {
                    contextRepo = target.repo.isEmpty() ? GitHubTools.repo(configuredRepo) : target.repo;
                    contextNumbers = target.numbers; contextBase = target.base;
                } else contextRepo = GitHubTools.repo(configuredRepo);
                continue;
            }
            String repo = target.repo.isEmpty() ? contextRepo : target.repo;
            boolean sameRepo = target.repo.isEmpty() || target.repo.equalsIgnoreCase(contextRepo);
            boolean inherit = sameRepo && target.numbers.isEmpty() && target.release.isEmpty();
            List<Integer> numbers = inherit ? contextNumbers : target.numbers;
            String base = target.base.isEmpty() && inherit ? contextBase : target.base;
            if (target.ambiguous) { repo = ""; numbers = List.of(); }
            int hint = sameRepo ? (contextNumbers.size() == 1 ? contextNumbers.get(0) : discussed) : 0;
            active = new MergeTask(true, repo, numbers, base, target.release, target.alsoPrNumber, numbers.isEmpty() ? hint : 0);
            contextRepo = repo; contextNumbers = numbers; contextBase = base;
        }
        return active;
    }
    private static MergeTask empty() { return new MergeTask(false, "", List.of(), ""); }
    private static int discussedPr(String text, String repo) {
        if (repo.isBlank()) return 0;
        Matcher named = Pattern.compile("(?i)(?<![a-z0-9._/-])([a-z0-9-]+/[a-z0-9._-]+)\\s*(?:의\\s*)?(?:pr\\s*#?\\s*|#)\\d+").matcher(text);
        while (named.find()) if (!named.group(1).equalsIgnoreCase(repo)) return -1;
        Matcher links = Pattern.compile("(?i)github\\.com/([a-z0-9-]+/[a-z0-9._-]+)/pull/([1-9][0-9]{0,8})(?!\\d)").matcher(text);
        int found = 0;
        while (links.find()) {
            int n = Integer.parseInt(links.group(2));
            if (!links.group(1).equalsIgnoreCase(repo) || found != 0 && found != n) return -1;
            found = n;
        }
        Matcher refs = Pattern.compile("(?i)(?:\\bpr|pull request)\\s*#?\\s*([1-9][0-9]{0,8})(?!\\d)").matcher(text);
        while (refs.find()) {
            int n = Integer.parseInt(refs.group(1));
            if (found != 0 && found != n) return -1;
            found = n;
        }
        return found;
    }
    private static String clean(String text) {
        return text.replaceFirst("\\s*\\[지금 시각: [^\\]]*\\]\\s*$", "").replaceAll("`([a-zA-Z0-9._/#-]+)`", "$1").strip();
    }
    private static boolean safe(String text) {
        return text.length() <= 500 && !text.contains("\n") && !text.matches("(?s).*[\"'`“”‘’].*")
            && !text.matches("(?is).*(말고|하지|마세요|취소|중지|멈춰|설명|방법|어떻게|번역|예시|테스트|통과하면|이미지|사진|그림|영상|셀|표를|문서|don.t|do not|cancel|stop|explain|how to|if |after |when |unless |until |only |provided |assuming |condition|경우|조건|통과.*면).*");
    }
    static boolean direct(String text) {
        text = text.toLowerCase(Locale.ROOT);
        if (text.matches("(?s).*(?:\\bor\\b|또는|아니면).*") ) return false;
        if (!safe(text) || text.matches("(?is).*(가능|할 수|[?？]|can you|could you|whether|보류|(?:안|못)\\s*(?:머지|병합|합쳐)|\\bnever\\s+merge).*") ) return false;
        return text.matches("(?s).*(?:머지|병합)(?:을)?\\s*(?:해\\s*줘|해\\s*주세요|해\\s*주세용|해주세요|해|하자|(?:진행|짓행)\\s*(?:해\\s*줘)?)(?:\\s+(?:(?:pr\\s*#?|#|버전\\s*|version\\s+|v)?\\d+(?:\\.\\d+){0,3})(?:번|\\s*버전)?)?[.!~ ]*")
            || text.matches("(?s).*(?:머지|병합)\\s*부탁(?:해요?|드립니다)[.!~ ]*")
            || text.matches("(?is)(?:이\\s*pr|그\\s*pr|(?:pr\\s*)?#?\\d+(?:번)?)\\s*(?:머지|병합)[.!~ ]*")
            || text.matches("(?s).*(?:pr|풀\\s*리퀘스트|#\\d+).*합쳐\\s*(?:줘|주세요)[.!~ ]*")
            || text.matches(NEXT_STEP)
            || text.matches("(?:please\\s+)?merge\\s+(?:(?:this\\s+|the\\s+)?(?:pr\\b|pull request\\b|https://github\\.com/).*|(?:it|this|#?\\d+|v?\\d+(?:\\.\\d+)+)[.! ]*)");
    }
    private static boolean continuation(String text) {
        text = text.toLowerCase(Locale.ROOT);
        return text.matches("(?:ㄱㄱ|고고|진행|진행해|바로\\s*진행(?:해)?|아니\\s*그냥\\s*바로\\s*진행|계속해|진행해\\s*줘|go ahead|continue)[.!~ ]*");
    }
    private static final class Target { String repo = "", base = "", release = ""; final List<Integer> numbers = new ArrayList<>(); boolean ambiguous, alsoPrNumber; int lastEnd = -1; }
    private static Target target(String text, boolean command) {
        Target result = new Target();
        // A slash in "claude/release에 머지해줘" belongs to the base, not to a second owner/repository.
        Matcher base = Pattern.compile("(?i)(?:\\b(?:into|to)\\s+([a-z0-9._/-]+)\\s*$|(?<![a-z0-9._/-])([a-z0-9._/-]+)(?:\\s*브랜치)?(?:에|으로|로)\\s*(?=병합|머지))").matcher(text);
        if (base.find()) {
            result.base = (base.group(1) != null ? base.group(1) : base.group(2)).replaceFirst("\\.+$", "");
            text = text.substring(0, base.start()) + " " + text.substring(base.end());
        } else if (text.contains("메인")) result.base = "main";
        Matcher repos = Pattern.compile("(?i)(?<![a-z0-9._/-])(?:https://github\\.com/)?([a-z0-9-]{1,39}/[a-z0-9._-]{1,100})(?:/pull/([1-9][0-9]{0,8}))?").matcher(text);
        while (repos.find()) {
            String repo = repos.group(1).toLowerCase(Locale.ROOT);
            if (!result.repo.isEmpty() && !result.repo.equals(repo)) result.ambiguous = true;
            result.repo = repo;
            if (repos.group(2) != null) addNumber(result, text, repos.start(), repos.end(), Integer.parseInt(repos.group(2)));
        }
        Matcher numbers = PR_REF.matcher(text);
        while (numbers.find()) addNumber(result, text, numbers.start(), numbers.end(), Integer.parseInt(numbers.group(1)));
        if (command && result.numbers.isEmpty()) {
            Matcher version = RELEASE.matcher(text);
            if (version.find()) {
                result.release = version.group(1) != null ? version.group(1) : version.group(2) != null ? version.group(2) : version.group(3);
                if (version.find() || Pattern.compile(BARE_NUMBER).matcher(RELEASE.matcher(text).replaceAll(" ")).find()) result.ambiguous = true;
            } else {
                Matcher bare = Pattern.compile(BARE_NUMBER).matcher(text);
                while (bare.find()) addNumber(result, text, bare.start(), bare.end(), Integer.parseInt(bare.group(1)));
                if (result.numbers.size() == 1 && !text.contains("번")) {
                    result.release = String.valueOf(result.numbers.remove(0));
                    result.alsoPrNumber = true;
                }
            }
        }
        return result;
    }
    /**
     * One PR number found at [start, end): a further one joins the list only when nothing but a list's joining words stands
     * between it and the one before; otherwise the numbers are ambiguous. The same number again changes nothing.
     */
    private static void addNumber(Target target, String text, int start, int end, int number) {
        if (target.numbers.contains(number)) { target.lastEnd = Math.max(target.lastEnd, end); return; }
        if (!target.numbers.isEmpty() && !(start >= target.lastEnd && LIST_GAP.matcher(text.substring(target.lastEnd, start)).matches())) target.ambiguous = true;
        if (target.numbers.size() >= MOST) target.ambiguous = true; else target.numbers.add(number);
        target.lastEnd = end;
    }
}
