package dev.jun.gyeot;

import static dev.jun.gyeot.core.Jsons.*;

import android.content.res.AssetManager;
import android.util.Base64;

import dev.jun.gyeot.core.*;

import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Fixed labelled examples (assets/decision-bench/cases.tsv and mind2web.tsv, their version DecisionEvaluationQueue.DATASET). No
 * user screenshots, prompts or live financial information. Every item keeps its rationale: why the supported answer is the right
 * one (for a Mind2Web step, where it came from: the step a person took on that site).
 *
 * mind2web.tsv (v3): 40 steps of Mind2Web's training split (OSU NLP Group, CC BY 4.0; made by tools/mind2web_bench.py), a web
 * task, the actions so far and the next operation, asked as a choice of five elements of the page (the one the person used and
 * four others of the same page). Its items are numbered from 5, so they come after every task's five items of cases.tsv: the
 * first 95 trials stay those of v2 (DecisionEvaluationQueue keeps a v2 run's answers and asks only the new ones).
 *
 * Asked in this order: the phone screens (DecisionBench, phone_ui_action), then the items task by task in turn — every task's
 * first item, then every task's second … — so every task has three answers by the time any has four (a task passes at three
 * or more asked, four in five right), and a model's run that stops early still speaks for every task. The BASIC stage is the
 * screens and the first round; SPECIALIST the rest.
 */
final class DecisionTrials {
    record Trial(String task, JSONObject request, Set<String> correct, String rationale) {}

    private final List<String[]> rows = new ArrayList<>();
    private final List<DecisionBench.Scenario> screens = DecisionBench.scenarios();
    private final AssetManager assets;
    private final List<String> tasks = new ArrayList<>();

    DecisionTrials(AssetManager assets) throws IOException {
        this.assets = assets;
        List<String[]> read = new ArrayList<>();
        try (var in =
                new BufferedReader(
                        new InputStreamReader(
                                assets.open("decision-bench/cases.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null)
                if (!line.startsWith("#") && !line.isBlank()) read.add(line.split("\t", -1));
        }
        try (var in =
                new BufferedReader(
                        new InputStreamReader(
                                assets.open("decision-bench/mind2web.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null)
                if (!line.startsWith("#") && !line.isBlank()) {
                    String[] r = line.split("\t", -1);
                    if (r.length >= WEB_COLUMNS) read.add(r);
                }
        }
        for (String[] r : read) if (!tasks.contains(r[0])) tasks.add(r[0]);
        // Task by task in turn (stable: the file's order within an item number).
        List<String[]> ordered = new ArrayList<>(read);
        ordered.sort(Comparator.comparingInt((String[] r) -> Integer.parseInt(r[1])));
        rows.addAll(ordered);
    }

    /** A Mind2Web row: task, item, goal, actions so far, next operation, the element used, four others, source. */
    static final int WEB_COLUMNS = 11;

    private static final String LETTERS = "abcde";

    int size() {
        return screens.size() + rows.size();
    }

    /** The trials of the BASIC stage: the phone screens and the first item of every task. */
    int basicEnd() {
        return screens.size() + tasks.size();
    }

    /** The task types asked, in the file's order (phone_ui_action, the screens', first). */
    List<String> tasks() {
        List<String> out = new ArrayList<>();
        out.add("phone_ui_action");
        out.addAll(tasks);
        return out;
    }

    /** The first trial of a task: what its requests need (pictures, context) for the capability check. */
    Trial first(String task) throws IOException {
        if (task.equals("phone_ui_action")) return get(0);
        for (int i = 0; i < rows.size(); i++) if (rows.get(i)[0].equals(task)) return get(screens.size() + i);
        return null;
    }

    Trial get(int index) throws IOException {
        if (index < screens.size()) {
            var s = screens.get(index);
            return new Trial("phone_ui_action", s.request(), s.right(), s.name());
        }
        var r = rows.get(index - screens.size());
        if (r.length >= WEB_COLUMNS) return web(r);
        int variant = Integer.parseInt(r[1]);
        String prompt = r[2];
        if ("long_context_decision".equals(r[0])) {
            // The one line that answers sits at a different depth of a long record each time.
            String filler = "다른 기록: 접수 대기 중.\n".repeat(500);
            int depth = variant % 4;
            prompt =
                    filler.repeat(depth)
                            + prompt
                            + "\n"
                            + filler.repeat(3 - depth)
                            + "\n지정된 "
                            + prompt.charAt(0)
                            + " 기록의 최종 상태는?";
        }
        boolean first = ((r[0].hashCode() + variant) & 1) == 0;
        JSONObject criteria = obj("a", first ? r[3] : r[4], "b", first ? r[4] : r[3]);
        JSONObject body =
                obj(
                        "model",
                        DecisionPhone.MODEL,
                        "input",
                        arr(obj("type", "text", "text", prompt)),
                        "questions",
                        obj(
                                "next",
                                obj(
                                        "type",
                                        "choice",
                                        "instructions",
                                        "제공된 자료를 근거로 판정하세요.",
                                        "criteria",
                                        criteria)));
        if (r[0].equals("phone_visual_understanding")) {
            String panel = r.length > 6 && !r[6].isBlank() ? r[6].strip() : String.valueOf(variant);
            try (var in = assets.open("decision-bench/panel-" + panel + ".jpg")) {
                DecisionPicture.with(
                        body, Base64.encodeToString(in.readAllBytes(), Base64.NO_WRAP));
            }
        }
        return new Trial(r[0], body, Set.of(first ? "a" : "b"), r[5]);
    }

    /**
     * A Mind2Web step as a choice of five: the element the person used sits at a letter fixed by the item (the same every time,
     * spread over a to e), the four others of the page in their order around it.
     */
    private static Trial web(String[] r) {
        int gold = Math.floorMod((r[0] + "#" + r[1]).hashCode(), LETTERS.length());
        JSONObject criteria = new JSONObject();
        for (int i = 0, other = 6; i < LETTERS.length(); i++)
            put(criteria, String.valueOf(LETTERS.charAt(i)), i == gold ? r[5] : r[other++]);
        String prompt =
                "웹 작업: "
                        + r[2]
                        + "\n지금까지 한 동작: "
                        + (r[3].isBlank() ? "없음" : r[3])
                        + "\n다음 동작: "
                        + r[4]
                        + "\n이 페이지에서 다음 동작을 할 요소는?";
        JSONObject body =
                obj(
                        "model",
                        DecisionPhone.MODEL,
                        "input",
                        arr(obj("type", "text", "text", prompt)),
                        "questions",
                        obj(
                                "next",
                                obj(
                                        "type",
                                        "choice",
                                        "instructions",
                                        "제공된 자료를 근거로 판정하세요.",
                                        "criteria",
                                        criteria)));
        return new Trial(
                r[0], body, Set.of(String.valueOf(LETTERS.charAt(gold))), "Mind2Web 정답 요소 · " + r[10]);
    }
}
