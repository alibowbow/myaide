package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 준: "712 업뎃이 안되는데?" (2026-12-03): GitHub's release list left v0.4.711-test and v0.4.712-test out for over half an hour
 * after they were published, so the app said 최신 버전이에요 at 0.4.710. Newer test tags the list lacks are read by their tag.
 */
public final class UpdateTagsRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    private static JSONObject release(String version) throws Exception {
        return new JSONObject().put("tag_name", "v" + version + "-test").put("draft", false).put("html_url", "https://github.com/alibowbow/myaide/releases/tag/v" + version + "-test")
            .put("body", "커밋 abc, SHA-256 " + "a".repeat(64))
            .put("assets", new JSONArray().put(new JSONObject().put("name", "gyeot-" + version + "-debug.apk").put("size", 106_000_000)
                .put("browser_download_url", "https://github.com/alibowbow/myaide/releases/download/v" + version + "-test/gyeot-" + version + "-debug.apk")
                .put("url", "https://api.github.com/repos/alibowbow/myaide/releases/assets/1")));
    }
    private static JSONArray tags(String... names) throws Exception { JSONArray a = new JSONArray(); for (String n : names) a.put(new JSONObject().put("name", n)); return a; }
    public static void main(String[] args) throws Exception {
        // The list as GitHub gave it that night: the signing-key draft and 0.4.710 down; the tags already had 0.4.711 and 0.4.712.
        JSONArray listed = new JSONArray().put(new JSONObject().put("tag_name", "gyeot-signing-key").put("draft", true)).put(release("0.4.710")).put(release("0.4.709"));
        JSONArray tagList = tags("v0.4.712-test", "v0.4.711-test", "v0.4.710-test", "gyeot-signing-key", "v0.4.709-test");
        check(UpdateCheck.newest(listed, "0.4.710") == null, "the list alone: up to date (the bug)");
        List<String> missing = UpdateCheck.missingTags(tagList, listed, "0.4.710");
        check(missing.equals(List.of("v0.4.712-test", "v0.4.711-test")), "newest first, only above the installed one: " + missing);
        listed.put(release("0.4.712")); listed.put(release("0.4.711"));
        UpdateCheck.Update found = UpdateCheck.newest(listed, "0.4.710");
        check(found != null && found.version.equals("0.4.712"), "read by tag, 0.4.712 is offered: " + (found == null ? null : found.version));
        check(UpdateCheck.missingTags(tagList, listed, "0.4.710").isEmpty(), "nothing left to look up once listed");
        check(UpdateCheck.missingTags(tags("v0.4.709-test", "v0.4.710-test", "gyeot-signing-key", "v1.0-beta"), new JSONArray(), "0.4.710").isEmpty(), "older, equal, the key and other tags are not looked up");
        check(UpdateCheck.missingTags(tags("v0.4.720-test", "v0.4.719-test", "v0.4.718-test", "v0.4.717-test"), new JSONArray(), "0.4.710").size() == UpdateCheck.TAG_LOOKUPS, "a few lookups at most");
        check(UpdateCheck.releaseByTag("v0.4.712-test").equals("https://api.github.com/repos/alibowbow/myaide/releases/tags/v0.4.712-test") && UpdateCheck.allowedHost("api.github.com"), "by tag on the API host");
        System.out.println("Update tags regression checks passed: " + checks);
    }
}
