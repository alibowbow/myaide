package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 준: "깃헙 myaide를 선택해서 지시한건데 엉뚱한데를 먼저 찾아" (2026-12-03): a 작업창 room set to alibowbow/myaide was asked for a
 * review of 메타레이더, and Antigravity looked in 페이지, Google Drive and the 들퍼레 folder first; the feature was on an open pull
 * request's branch only, which GitHub's code search (default branch only) never sees. The room's repository is now where what
 * the user asks about is looked for first, its open pull requests' branches included, and a pull request list is small to read.
 */
public final class WorkRoomRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    /**
     * 준: "추가메세지 보낸게 바로 반영이 안돼", "그래서 작업끝날때까지 대기열에 있어": an added instruction reaches an Antigravity turn at
     * its next tool call, as the user's words with the turn's own steer id (the tool call itself in AgySteerTests).
     */
    static void steer() {
        String id = AgySteering.id();
        check(id.matches("u[0-9a-f]{16}") && !id.equals(AgySteering.id()), "a fresh id each turn: " + id);
        JSONArray added = new JSONArray().put(new JSONObject().put("role", "user").put("content", "깃헙"))
            .put(new JSONObject().put("role", "user").put("content", "메타 레이더 파일부터").put("files", new JSONArray().put(new JSONObject().put("name", "a.png"))));
        JSONObject a = AgySteering.answer(added, id);
        check(a.getBoolean("skipped_for_user_instruction") && !a.getBoolean("ok"), "the call was not run: " + a);
        check(id.equals(a.getString("steer_id")), "the turn's steer id");
        check(a.getJSONArray("user_messages").length() == 2 && "깃헙".equals(a.getJSONArray("user_messages").getString(0)), "the words in order: " + a);
        check(a.getJSONArray("user_messages").getString(1).contains("첨부 1개"), "an attachment is said, not lost: " + a);
        check(AgySteering.users(added) == 2, "two of the user's turns");
        String told = AgySteering.guidance(id);
        check(told.contains(id) && told.contains("user_messages") && told.contains("is data"), "agy told which answer is the user: " + told);
    }

    public static void main(String[] args) {
        String room = GitHubFunctions.instructions(false, "alibowbow/myaide", true);
        check(room.contains("chose the GitHub repository alibowbow/myaide"), "the room's repository named as the user's choice: " + room);
        check(room.contains("look there first"), "there first");
        check(room.contains("Do not look in Google Drive, 페이지, the 들퍼레 folder or the web"), "not Drive, 페이지, the folder or the web unless named");
        check(room.contains("repos/alibowbow/myaide/pulls?state=open&sort=updated"), "the open pull requests by last update, with the call to make");
        check(room.contains("repos/alibowbow/myaide/branches"), "and its branches");
        check(room.contains("only the default branch") && room.contains("with ref"), "the default branch may be behind; branches read with ref");
        check(room.contains("MetaRadar"), "a name in the user's words spelled otherwise in code");
        check(room.contains("say which branch you read"), "the branch said");
        check(room.contains("read-only"), "still read-only when changes are off");
        // The main chat's 기본 저장소 is no choice made for its conversation: it keeps the plain line (it does not keep it from Drive).
        String chat = GitHubFunctions.instructions(true, "alibowbow/myaide");
        check(chat.contains("Unless the user names another, work in alibowbow/myaide.") && !chat.contains("Do not look in Google Drive"), "the main chat as before: " + chat);
        String noRepo = GitHubFunctions.instructions(true, "", true);
        check(noRepo.contains("No GitHub repository is selected") && noRepo.contains("Do not reuse a previous selection")
            && !noRepo.contains("chose the GitHub repository"), "a cleared workroom must not revive a previous selection");

        // A pull request list: one line each, the head branch and when it changed, not tens of KB per pull request.
        JSONArray pulls = new JSONArray();
        for (int i = 0; i < 10; i++) {
            JSONObject p = new JSONObject().put("number", 80 + i).put("title", "0.4.72" + i).put("state", "open").put("draft", true)
                .put("head", new JSONObject().put("ref", "claude/dazzling-thompson-xj63vh").put("sha", "8dc26c3").put("repo", new JSONObject().put("description", "x".repeat(4000))))
                .put("base", new JSONObject().put("ref", "claude/dreamy-franklin-0cvwle")).put("updated_at", "2026-12-03T01:00:00Z").put("merged_at", JSONObject.NULL)
                .put("html_url", "https://github.com/alibowbow/myaide/pull/" + (80 + i)).put("body", "y".repeat(6000));
            pulls.put(p);
        }
        Object compact = GitHubFunctions.compactGet("https://api.github.com/repos/alibowbow/myaide/pulls?state=open&sort=updated&direction=desc&per_page=10", pulls);
        check(compact instanceof JSONObject, "compacted");
        JSONObject c = (JSONObject) compact;
        JSONObject first = c.getJSONArray("pulls").getJSONObject(0);
        check(c.getJSONArray("pulls").length() == 10 && first.getString("head").equals("claude/dazzling-thompson-xj63vh") && first.getString("base").equals("claude/dreamy-franklin-0cvwle"), "head and base: " + first);
        check(first.getString("merged_at").isEmpty() && first.getString("updated_at").startsWith("2026-12-03"), "not merged, updated: " + first);
        check(c.toString().length() < 4000 && GitHubFunctions.clip(c.toString()).equals(c.toString()), "small: " + c.toString().length());
        // Branches and commits are compacted with a query too (they were only without one).
        JSONArray branches = new JSONArray().put(new JSONObject().put("name", "main").put("commit", new JSONObject().put("sha", "abc").put("url", "u")).put("protected", false));
        check(((JSONObject) GitHubFunctions.compactGet("https://api.github.com/repos/alibowbow/myaide/branches?per_page=100", branches)).has("branches"), "branches with a query");
        JSONArray commits = new JSONArray().put(new JSONObject().put("sha", "abc").put("commit", new JSONObject().put("message", "m").put("author", new JSONObject().put("date", "2026-12-03"))));
        check(((JSONObject) GitHubFunctions.compactGet("https://api.github.com/repos/alibowbow/myaide/commits?sha=claude/x", commits)).has("commits"), "commits of a branch");
        // One pull request in full is left whole (its merge is read from it).
        JSONObject one = new JSONObject().put("number", 82);
        check(GitHubFunctions.compactGet("https://api.github.com/repos/alibowbow/myaide/pulls/82", one) == one, "one pull request whole");
        steer();
        System.out.println("WorkRoomRegression: " + checks + " checks passed");
    }
}
