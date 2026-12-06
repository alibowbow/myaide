package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * The functions one 메인 대화 answer really ran, kept with it (준's 스샷: GPT-6.2-Sol analysed NET "TradingView … 기준", and asked
 * "트레이딩뷰 mcp 사용한거야?" said "MCP를 실제로 사용했는지는 확인할 수 없어요 · 제가 볼 수 있는 기록에는 MCP 호출이나 조회 결과가
 * 없어요", then "어떤 원본 데이터를 썼는지 확인할 수 없어요 … 정정할게요"): the history held each answer's words only, so a later
 * turn could not tell a TradingView answer from a made-up one. Now the app counts every function a reply runs (connector
 * functions under their connector's name), the answer keeps the count in its usage record ("tools"), its foot names it
 * ("TradingView 3회"), and the history line says it after the quoted text, where the text cannot forge it ("[tools used: …]",
 * or "[tools used: none]"). Answers from before this record carry nothing. Pure Java.
 */
public final class ToolsUsed {
    /** The app's own functions by name prefix, as the foot names them; any other name is shown as it is. */
    private static final String[][] APP = {
        {"github_", "GitHub"}, {"gmail", "Gmail"}, {"drive_", "Drive"}, {"python", "파이썬"}, {"page", "페이지"}, {"project", "프로젝트"},
        {"school_", "나의학교"}, {"hifi", "유튜브 뮤직"}, {"browser", "브라우저"}, {"quick_", "빠른 설정"}, {"calendar", "일정"},
        {"archive", "마이아카이브"}, {"folder", "들퍼레 폴더"}};
    /** How many sources (connectors, the app's own) the foot names before "외 N". */
    static final int FOOT_NAMES = 2;

    private final Map<String, Integer> counts = new LinkedHashMap<>(), failed = new LinkedHashMap<>();
    private final Map<String, String> labels = new LinkedHashMap<>(), tools = new LinkedHashMap<>();

    /** One run of function (a connector's: its connector's name and the server's tool name, else null); failed when it said so. */
    public synchronized void ran(String function, String connector, String tool, boolean failedRun) {
        String name = function == null ? "" : function.strip();
        if (name.isEmpty()) return;
        counts.merge(name, 1, Integer::sum);
        if (failedRun) failed.merge(name, 1, Integer::sum);
        labels.putIfAbsent(name, connector != null && !connector.isBlank() ? connector.strip() : label(name));
        tools.putIfAbsent(name, tool != null && !tool.isBlank() ? tool.strip() : name);
    }
    public synchronized boolean any() { return !counts.isEmpty(); }
    /** [{"function", "label", "tool", "n", "failed"?}] in the order they first ran; [] when none ran. */
    public synchronized JSONArray json() {
        JSONArray out = arr();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            JSONObject one = obj("function", e.getKey(), "label", labels.get(e.getKey()), "tool", tools.get(e.getKey()), "n", e.getValue());
            int bad = failed.getOrDefault(e.getKey(), 0);
            if (bad > 0) put(one, "failed", bad);
            out.put(one);
        }
        return out;
    }
    /** A function's short name for the foot: its group among the app's own, else the name as it is. */
    public static String label(String function) {
        String name = function == null ? "" : function.toLowerCase(Locale.ROOT);
        for (String[] group : APP) if (name.startsWith(group[0])) return group[1];
        return function == null ? "" : function;
    }
    /** The record an answer keeps (its usage record's "tools"), or null for an answer from before the record. */
    public static JSONArray of(String usage) {
        if (usage == null || usage.isBlank()) return null;
        try { return new JSONObject(usage).optJSONArray("tools"); } catch (Exception broken) { return null; }
    }
    /** "TradingView 3회 · 파이썬 1회", "TradingView 3회 외 2", with "(실패 1)" where runs failed; "" for none or no record. */
    public static String foot(JSONArray used) {
        Map<String, int[]> by = grouped(used);
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, int[]> e : by.entrySet()) {
            if (parts.size() == FOOT_NAMES) break;
            parts.add(e.getKey() + " " + e.getValue()[0] + "회" + (e.getValue()[1] > 0 ? "(실패 " + e.getValue()[1] + ")" : ""));
        }
        String line = String.join(" · ", parts);
        return by.size() > FOOT_NAMES ? line + " 외 " + (by.size() - FOOT_NAMES) : line;
    }
    /** 이 답의 정보: "쓴 도구 · TradingView get_quote 2회, get_ohlcv 1회 · 파이썬 python_run 1회(실패 1)", "쓴 도구 없음", "" for no record. */
    public static String info(JSONArray used) {
        if (used == null) return "";
        Map<String, List<String>> by = new LinkedHashMap<>();
        for (int i = 0; i < used.length(); i++) {
            JSONObject one = used.optJSONObject(i); if (one == null) continue;
            int n = Math.max(1, one.optInt("n", 1)), bad = Math.max(0, one.optInt("failed"));
            by.computeIfAbsent(clean(one.optString("label", label(one.optString("function")))), k -> new ArrayList<>())
                .add(clean(one.optString("tool", one.optString("function"))) + " " + n + "회" + (bad > 0 ? "(실패 " + bad + ")" : ""));
        }
        if (by.isEmpty()) return "쓴 도구 없음";
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : by.entrySet()) parts.add(e.getKey() + " " + String.join(", ", e.getValue()));
        return "쓴 도구 · " + String.join(" · ", parts);
    }
    /**
     * What the history line adds after the answer's quoted text: " [tools used: TradingView (get_ohlcv ×2, get_quote ×1); 파이썬
     * (python_run ×1, failed 1)]", " [tools used: none]" for an answer that ran none, "" for one from before the record.
     */
    public static String history(JSONArray used) {
        if (used == null) return "";
        if (used.length() == 0) return " [tools used: none]";
        Map<String, List<String>> by = new LinkedHashMap<>();
        for (int i = 0; i < used.length(); i++) {
            JSONObject one = used.optJSONObject(i); if (one == null) continue;
            String label = clean(one.optString("label", label(one.optString("function")))), tool = clean(one.optString("tool", one.optString("function")));
            int n = Math.max(1, one.optInt("n", 1)), bad = Math.max(0, one.optInt("failed"));
            by.computeIfAbsent(label, k -> new ArrayList<>()).add(tool + " ×" + n + (bad > 0 ? ", failed " + bad : ""));
        }
        if (by.isEmpty()) return " [tools used: none]";
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : by.entrySet()) parts.add(e.getKey() + " (" + String.join("; ", e.getValue()) + ")");
        return " [tools used: " + String.join("; ", parts) + "]";
    }
    /** Runs and failures per label, in the order they first ran. */
    private static Map<String, int[]> grouped(JSONArray used) {
        Map<String, int[]> by = new LinkedHashMap<>();
        for (int i = 0; used != null && i < used.length(); i++) {
            JSONObject one = used.optJSONObject(i); if (one == null) continue;
            String label = clean(one.optString("label", label(one.optString("function"))));
            if (label.isEmpty()) continue;
            int[] sum = by.computeIfAbsent(label, k -> new int[2]);
            sum[0] += Math.max(1, one.optInt("n", 1)); sum[1] += Math.max(0, one.optInt("failed"));
        }
        return by;
    }
    /** A name as one plain line: no brackets that could close the record, at most 60 characters (a connector's name is the user's). */
    private static String clean(String s) {
        String t = (s == null ? "" : s).replaceAll("[\\[\\]\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();
        return t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }
}
