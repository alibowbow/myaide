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
 * Fixed labelled examples (assets/decision-bench/cases.tsv, its version DecisionEvaluationQueue.DATASET). No user screenshots,
 * prompts or live financial information. Every item keeps its rationale: why the supported answer is the right one.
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
        for (String[] r : read) if (!tasks.contains(r[0])) tasks.add(r[0]);
        // Task by task in turn (stable: the file's order within an item number).
        List<String[]> ordered = new ArrayList<>(read);
        ordered.sort(Comparator.comparingInt((String[] r) -> Integer.parseInt(r[1])));
        rows.addAll(ordered);
    }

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
}
