package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only resolution of the subject of a merge command in its repository. */
public final class MergeTargets {
    private MergeTargets() {}
    public interface Read { Object get(String path) throws Exception; }
    public record Target(MergeTask task, String head, String base) {}
    private static final Pattern VERSION = Pattern.compile("(?i)(?<![\\w.])v?(\\d+(?:\\.\\d+){1,3})(?!\\w|\\.\\d)");
    private static final Pattern VERSION_NAME = Pattern.compile("(?m)^\\+[\\t ]*versionName[\\t ]*(?:=[\\t ]*)?[\"']([^\"']+)[\"']");

    public static Target resolve(MergeTask request, Read read) throws Exception {
        String pulls = "repos/" + request.repo + "/pulls";
        if (request.discussedPr < 0 && request.release.isEmpty())
            throw new IllegalStateException("앞 답변의 PR 중 어느 것을 병합할까요? 현재 저장소는 " + request.repo + "예요.");
        // Usually the user is referring to the PR shown just above the composer. Check that one first,
        // including its release if supplied. This also retrieves an already-merged PR's receipt.
        if (request.discussedPr > 0) {
            Object detail = read.get(pulls + "/" + request.discussedPr);
            if (detail instanceof JSONObject previous && previous.optInt("number") == request.discussedPr && baseMatches(request, previous)
                    && matches(request, previous, read, pulls)) return target(request, previous);
            if (request.release.isEmpty()) throw new IllegalStateException(request.repo + "의 PR #" + request.discussedPr + "과 대상 브랜치를 확인하지 못했어요.");
        }
        List<JSONObject> matches = new ArrayList<>();
        var seen = new HashSet<Integer>();
        String filter = request.base.isEmpty() ? "" : "&base=" + java.net.URLEncoder.encode(request.base, java.nio.charset.StandardCharsets.UTF_8);
        for (int page = 1; ; page++) {
            JSONArray open = (JSONArray) read.get(pulls + "?state=open&per_page=100&page=" + page + filter);
            for (int i = 0; i < open.length(); i++) {
                JSONObject pr = open.getJSONObject(i);
                if ("open".equals(pr.optString("state")) && seen.add(pr.getInt("number")) && baseMatches(request, pr) && matches(request, pr, read, pulls))
                    matches.add(pr);
            }
            if (open.length() < 100 || matches.size() > 1) break;
        }
        String subject = request.release.isEmpty() ? "열린 PR" : "‘" + request.release + "’에 해당하는 PR";
        if (matches.isEmpty()) throw new IllegalStateException(request.repo + "에서 " + subject + "을 찾지 못했어요.");
        if (matches.size() > 1) {
            List<String> ids = new ArrayList<>();
            for (JSONObject pr : matches) ids.add("#" + pr.getInt("number"));
            throw new IllegalStateException(request.repo + "에서 " + subject + "이 여러 개예요. 어느 PR을 병합할까요? " + String.join(", ", ids));
        }
        return target(request, matches.get(0));
    }

    private static Target target(MergeTask request, JSONObject pr) throws org.json.JSONException {
        String sha = pr.getJSONObject("head").getString("sha"), base = pr.getJSONObject("base").getString("ref");
        if (!sha.matches("[0-9a-fA-F]{40}") || base.isBlank() || !baseMatches(request, pr)) throw new IllegalStateException("PR의 커밋과 대상 브랜치를 확인해 주세요.");
        return new Target(request.resolved(pr.getInt("number")), sha, base);
    }

    private static boolean baseMatches(MergeTask request, JSONObject pr) {
        return request.base.isEmpty() || pr.optJSONObject("base") != null && request.base.equals(pr.optJSONObject("base").optString("ref"));
    }
    private static boolean matches(MergeTask request, JSONObject pr, Read read, String pulls) throws Exception {
        int n = pr.getInt("number");
        if (request.release.isEmpty() || request.alsoPrNumber && request.release.equals(String.valueOf(n))) return true;
        // PR #121 had no version in its title, description or branch. Only the added versionName identified it.
        boolean declaresVersion = false;
        for (int page = 1; ; page++) {
            JSONArray files = (JSONArray) read.get(pulls + "/" + n + "/files?per_page=100&page=" + page);
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.getJSONObject(i);
                if (!file.optString("filename").matches("(?:.*/)?build\\.gradle(?:\\.kts)?")) continue;
                Matcher added = VERSION_NAME.matcher(file.optString("patch"));
                while (added.find()) {
                    declaresVersion = true;
                    if (sameVersion(request.release, added.group(1))) return true;
                }
            }
            if (files.length() < 100) break;
        }
        if (declaresVersion) return false;
        for (String label : List.of(pr.optString("title"), pr.getJSONObject("head").optString("ref"))) {
            Matcher version = VERSION.matcher(label);
            while (version.find()) if (sameVersion(request.release, version.group(1))) return true;
        }
        return false;
    }
    private static boolean sameVersion(String requested, String version) {
        return requested.equals(version) || !requested.contains(".") && version.matches("\\d+(?:\\.\\d+)*\\." + Pattern.quote(requested));
    }
}
