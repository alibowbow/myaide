package dev.jun.gyeot;

import static dev.jun.gyeot.core.Jsons.*;

import android.content.res.AssetManager;
import android.util.Base64;

import dev.jun.gyeot.core.*;

import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Fixed labelled examples. No user screenshots, prompts or live financial information. */
final class DecisionTrials {
    record Trial(String task, JSONObject request, Set<String> correct, String rationale) {}

    private final List<String[]> rows = new ArrayList<>();
    private final List<DecisionBench.Scenario> screens = DecisionBench.scenarios();
    private final AssetManager assets;

    DecisionTrials(AssetManager assets) throws IOException {
        this.assets = assets;
        try (var in =
                new BufferedReader(
                        new InputStreamReader(
                                assets.open("decision-bench/cases.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null)
                if (!line.startsWith("#") && !line.isBlank()) rows.add(line.split("\\t", -1));
        }
    }

    int size() {
        return screens.size() + rows.size();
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
            String filler = "다른 기록: 접수 대기 중.\n".repeat(500);
            prompt =
                    filler.repeat(variant)
                            + prompt
                            + "\n"
                            + filler.repeat(3 - variant)
                            + "\n지정된 "
                            + "ABC".charAt(variant)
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
            try (var in = assets.open("decision-bench/panel-" + variant + ".jpg")) {
                DecisionPicture.with(
                        body, Base64.encodeToString(in.readAllBytes(), Base64.NO_WRAP));
            }
        }
        return new Trial(r[0], body, Set.of(first ? "a" : "b"), r[5]);
    }
}
