package dev.jun.gyeot.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Model profiles (identities, never credentials or mutable global provider settings), the members' file-proposal tool names,
 * and the checks on a member's words (core/TeamCrew has the team itself).
 */
public final class TeamPlan {
    /** Every AI a screen can pick; OpenAI API (paid on its key) last, and never in a list the app fills by itself (automatic). */
    public static final java.util.List<String> ENGINES = java.util.List.of(WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.GROK, WorkBook.NIM, WorkBook.ANTIGRAVITY, WorkBook.GROQ, WorkBook.OPENAI);
    public static final String SUBMIT_FILES = "submit_team_files", INSPECT_FILES = "inspect_team_files", APPLY_FILES = "apply_team_changes";
    /** File proposals one lead's answer keeps (TeamChanges), and the model profiles an old team list could hold (read once to move it). */
    public static final int MAX_TASKS = 32, MAX_PROFILES = 200;
    private TeamPlan() {}
    public static String clip(String text, int limit) {
        if (text == null) return "";
        int end = Math.min(text.length(), limit);
        if (end > 0 && end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }
    public static String key(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{1,48}")) throw new IllegalArgumentException("에이전트·작업 ID를 확인해 주세요.");
        return value;
    }
    /**
     * A file proposal a worker wrote as text instead of calling submit_team_files: the first JSON object holding a non-empty
     * "files" array of {path, ...} objects, bare or fenced, or nested in a broken tool call ({"arguments": "..."}, tool_calls).
     * Null when there is none. The caller still validates it through the normal submit path; the shape alone is not trusted.
     */
    public static JSONObject proposal(String text) {
        if (text == null || text.length() > 400_000) return null;
        int start = text.indexOf('{');
        for (int tries = 0; start >= 0 && tries < 200; tries++) {
            int end = closing(text, start);
            if (end < 0) { start = text.indexOf('{', start + 1); continue; }
            Object parsed;
            try { parsed = new JSONObject(text.substring(start, end + 1)); }
            catch (Exception notJson) { start = text.indexOf('{', start + 1); continue; }
            JSONObject found = proposalIn(parsed, 0);
            if (found != null) return found;
            start = text.indexOf('{', end + 1);
        }
        return null;
    }
    private static JSONObject proposalIn(Object value, int depth) {
        if (depth > 6 || value == null) return null;
        if (value instanceof String str) {
            String trimmed = str.strip();
            if (!trimmed.startsWith("{")) return null;
            try { return proposalIn(new JSONObject(trimmed), depth + 1); } catch (Exception notJson) { return null; }
        }
        if (value instanceof JSONArray list) {
            for (int i = 0; i < list.length() && i < 16; i++) { JSONObject found = proposalIn(list.opt(i), depth + 1); if (found != null) return found; }
            return null;
        }
        if (!(value instanceof JSONObject object)) return null;
        JSONArray files = object.optJSONArray("files");
        if (files != null && files.length() > 0 && files.opt(0) instanceof JSONObject first && first.has("path")) {
            String summary = object.opt("summary") instanceof String given ? given.strip() : "";
            return obj("summary", summary.isEmpty() ? "텍스트로 받은 파일 제안" : summary, "files", files);
        }
        for (java.util.Iterator<String> keys = object.keys(); keys.hasNext(); ) {
            JSONObject found = proposalIn(object.opt(keys.next()), depth + 1);
            if (found != null) return found;
        }
        return null;
    }
    /** Index of the brace closing the one at start, skipping JSON strings and escapes; -1 when it never closes. */
    private static int closing(String text, int start) {
        int depth = 0; boolean string = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (string) { if (c == '\\') i++; else if (c == '"') string = false; }
            else if (c == '"') string = true;
            else if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        return -1;
    }
    public static JSONObject profile(JSONObject raw) {
        if (raw == null) throw new IllegalArgumentException("모델 프로필이 비어 있어요.");
        String engine = raw.optString("engine"), model = ModelIds.current(raw.optString("engine"), raw.optString("model").strip());
        if (!ENGINES.contains(engine)
                || model.isEmpty() || model.length() > 160 || model.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c)))
            throw new IllegalArgumentException("에이전트의 제공자와 모델을 확인해 주세요.");
        if (WorkBook.NIM.equals(engine)) NimProtocol.model(model);
        String effort = raw.optString("effort");
        if (!Set.of("", "none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra").contains(effort))
            throw new IllegalArgumentException("에이전트의 생각 깊이를 확인해 주세요.");
        JSONObject result = obj("id", key(raw.optString("id")), "name", clip(raw.optString("name", WorkBook.author(engine)), 60),
            "engine", engine, "model", model, "effort", effort, "speed", WorkBook.CHATGPT.equals(engine) ? GptSpeed.normalize(raw.optString("speed", "standard")) : "standard", "enabled", raw.optBoolean("enabled", true));
        if ("fast".equals(result.optString("speed"))) put(result, "speedConsentEpoch", raw.optString("speedConsentEpoch"));
        if (raw.has("customName")) put(result, "customName", raw.optBoolean("customName"));
        return result;
    }
    public static JSONArray profiles(JSONArray raw) {
        if (raw == null) return arr();
        if (raw.length() > MAX_PROFILES) throw new IllegalArgumentException("팀 프로필은 최대 " + MAX_PROFILES + "개까지 만들 수 있어요.");
        JSONArray result = arr(); Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < raw.length(); i++) {
            JSONObject value = profile(raw.optJSONObject(i));
            if (!ids.add(value.optString("id"))) throw new IllegalArgumentException("에이전트 ID가 중복돼요.");
            result.put(value);
        }
        return result;
    }
    public static Map<String, JSONObject> enabled(JSONArray profiles) {
        Map<String, JSONObject> result = new LinkedHashMap<>();
        JSONArray valid = profiles(profiles);
        for (int i = 0; i < valid.length(); i++) {
            JSONObject value = valid.optJSONObject(i);
            if (value.optBoolean("enabled")) result.put(value.optString("id"), value);
        }
        return result;
    }
}
