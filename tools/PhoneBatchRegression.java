package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/** phone_batch (PhoneBatch) and the model's view of a screen (PhoneScreenText), on scripted screens without a device. */
public final class PhoneBatchRegression {
    private static int checks;
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
        checks++;
    }
    private static JSONObject element(String id, String role, String text, String flags, int l, int t, int r, int b) {
        JSONObject e = obj("id", id, "role", role, "bounds", arr(l, t, r, b));
        if (!text.isEmpty()) put(e, "text", text);
        if (!flags.isEmpty()) put(e, "flags", flags);
        return e;
    }
    private static JSONObject screen(String id, String app, JSONObject... elements) {
        return obj("ok", true, "snapshot_id", id, "app", app, "app_label", app, "screen", arr(1080, 2400), "elements", arr((Object[]) elements),
            "truncated", false, "tree_quality", obj("level", "adequate", "named_nodes", elements.length, "controls", 1, "visual_recommended", false));
    }
    private static final JSONObject HOME = screen("home1", "launcher", element("e0", "button", "설정", "click", 0, 100, 200, 300));
    private static final JSONObject SETTINGS = screen("set1", "설정",
        element("e0", "text", "설정", "", 40, 100, 400, 180),
        element("e1", "list", "", "scroll", 0, 200, 1080, 2300),
        element("e2", "view", "", "click", 0, 600, 1080, 700),
        element("e3", "text", "디스플레이", "", 40, 610, 500, 660),
        element("e4", "view", "", "click", 0, 700, 1080, 800),
        element("e5", "text", "소리 및 진동", "", 40, 710, 500, 760));
    private static final JSONObject DISPLAY = screen("dis1", "설정",
        element("e0", "text", "디스플레이", "", 40, 100, 400, 180),
        element("e1", "view", "", "click", 0, 600, 1080, 700),
        element("e2", "text", "다크 모드", "", 40, 610, 500, 660),
        element("e3", "switch", "", "click", 900, 610, 1040, 660));

    /** A scripted executor: phone_action results in order, phone_screen readings in order; every call is kept. */
    private static final class Fake implements PhoneAgent.Tools {
        final List<String> names = new ArrayList<>();
        final List<JSONObject> calls = new ArrayList<>();
        final List<JSONObject> actions = new ArrayList<>(), readings = new ArrayList<>();
        @Override public JSONObject run(String name, JSONObject args) {
            names.add(name); calls.add(copy(args));
            if (name.equals("phone_action")) return actions.isEmpty() ? obj("ok", false, "error", "no more") : actions.remove(0);
            return readings.isEmpty() ? obj("ok", false, "error", "no screen") : readings.remove(0);
        }
        int count(String name) { int n = 0; for (String each : names) if (each.equals(name)) n++; return n; }
        JSONObject action(int index) {
            int seen = -1;
            for (int i = 0; i < names.size(); i++) if (names.get(i).equals("phone_action") && ++seen == index) return calls.get(i);
            return null;
        }
    }
    private static JSONObject ran(JSONObject after) { return obj("ok", true, "action_executed", true, "execution_status", "accepted", "screen_after", after); }
    private static JSONObject step(Object... pairs) { return obj(pairs); }
    private static JSONObject batch(JSONObject... steps) { return obj("snapshot_id", "home1", "steps", arr((Object[]) steps)); }

    public static void main(String[] args) throws Exception {
        screenText();
        validation();
        matching();
        runs();
        agent();
        wire();
        plans();
        System.out.println("Phone batch regression checks passed: " + checks);
    }

    private static void screenText() {
        String line = PhoneScreenText.line(element("e3", "button", "검색\n 하기", "click,edit", 500, 200, 580, 224));
        check(line.equals("e3 button @540,212 click,edit | 검색 하기"), "line: " + line);
        String list = PhoneScreenText.line(element("e1", "list", "", "scroll", 0, 200, 1080, 2300));
        check(list.equals("e1 list @540,1250 [0,200,1080,2300] scroll"), "scrollable keeps bounds: " + list);
        JSONObject field = element("e7", "input", "", "edit", 0, 0, 100, 50); put(field, "hint", "검색어"); put(field, "field_kind", "search"); put(field, "desc", "검색창");
        check(PhoneScreenText.line(field).equals("e7 input @50,25 edit | desc: 검색창 | hint: 검색어 | field: search"), "field parts");

        JSONObject result = ran(SETTINGS);
        String text = PhoneScreenText.text(result);
        JSONObject head = new JSONObject(text.substring(0, text.indexOf("\n\n")));
        check(!head.getJSONObject("screen_after").has("elements"), "elements leave the JSON");
        check("adequate".equals(head.getJSONObject("screen_after").optString("tree_quality")), "quality is its level");
        check(text.contains("\n\nscreen_after elements (6, one per line: ") && text.contains("\ne3 text @270,635 | 디스플레이"), "lines after the JSON: " + text);
        check(result.getJSONObject("screen_after").optJSONArray("elements") != null, "the local reading is untouched");

        JSONObject older = PhoneScreenText.older(ran(SETTINGS)).getJSONObject("screen_after");
        check(!older.has("elements") && !older.has("snapshot_id") && !older.has("tree_quality"), "older screen drops ids");
        check(older.optString("older_screen").equals("[earlier screen: 설정 · 설정 | 디스플레이 | 소리 및 진동]"), "digest: " + older.optString("older_screen"));

        JSONObject compact = PhoneScreenText.compact(SETTINGS);
        check(compact.opt("elements") instanceof String && PhoneScreenText.count(compact) == 6 && PhoneScreenText.count(SETTINGS) == 6, "compact form counts");

        JSONArray input = arr(obj("type", PhoneAgent.OBSERVATION, "screen", HOME), obj("type", "function_call", "call_id", "a", "name", "phone_action", "arguments", "{}"),
            obj("type", "function_call_output", "call_id", "a", "output", ran(SETTINGS).toString()), obj("type", "function_call_output", "call_id", "b", "output", obj("ok", true).toString()),
            obj("type", "function_call_output", "call_id", "c", "output", ran(DISPLAY).toString()));
        check(PhoneScreenText.fullScreens(input).equals(java.util.Set.of(2, 4)), "newest two screens stay full");

        // A realistic list screen: the model's text is well under half the JSON it replaces.
        JSONObject[] rows = new JSONObject[60];
        for (int i = 0; i < rows.length; i += 2) {
            rows[i] = element("e" + i, "view", "", "click", 0, 300 + i * 50, 1080, 400 + i * 50);
            rows[i + 1] = element("e" + (i + 1), "text", "설정 항목 " + i, "", 40, 310 + i * 50, 600, 360 + i * 50);
        }
        JSONObject big = screen("big", "설정", rows);
        int before = big.toString().length(), after = PhoneScreenText.text(big).length();
        check(after * 2 < before, "compact text " + after + " vs JSON " + before);
        System.out.println("  screen text: " + after + " chars instead of " + before + " (" + (100 - after * 100 / before) + "% smaller)");
    }

    private static void validation() {
        String[][] bad = {
            {"[]", "empty"},
            {"[{\"action\":\"tap\",\"target\":\"a\"},{\"action\":\"tap\",\"x\":1,\"y\":2}]", "coordinates after the first step"},
            {"[{\"action\":\"tap\",\"target\":\"a\",\"element\":\"e1\"}]", "element and target"},
            {"[{\"action\":\"tap\"}]", "tap without a control"},
            {"[{\"action\":\"fly\"}]", "unknown action"},
            {"[{\"action\":\"back\",\"snapshot_id\":\"x\"}]", "snapshot inside a step"},
            {"[{\"action\":\"back\"},{\"action\":\"swipe\",\"x\":1,\"y\":2,\"end_x\":3,\"end_y\":4}]", "swipe after the first step"},
        };
        for (String[] each : bad) {
            boolean refused = false;
            try { PhoneBatch.steps(obj("steps", new JSONArray(each[0]))); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "refuses " + each[1]);
        }
        JSONArray nine = arr(); for (int i = 0; i < 9; i++) nine.put(obj("action", "back"));
        boolean refused = false;
        try { PhoneBatch.steps(obj("steps", nine)); } catch (IllegalArgumentException expected) { refused = true; }
        check(refused, "at most eight steps");
        // Strict-mode nulls are absent fields.
        List<JSONObject> steps = PhoneBatch.steps(obj("steps", arr(obj("action", "open_app", "app", "설정", "element", JSONObject.NULL, "target", JSONObject.NULL, "x", JSONObject.NULL))));
        check(steps.size() == 1 && !steps.get(0).has("element") && !steps.get(0).has("x"), "nulls dropped");
    }

    private static void matching() {
        check("e3".equals(PhoneBatch.find("디스플레이", SETTINGS).id()), "exact label");
        check("e3".equals(PhoneBatch.find(" 디스플 레이 ", SETTINGS).id()), "spaces ignored");
        check("e5".equals(PhoneBatch.find("소리", SETTINGS).id()), "one partial match");
        check(PhoneBatch.find("없는 메뉴", SETTINGS).id() == null && !PhoneBatch.find("없는 메뉴", SETTINGS).ambiguous(), "missing");
        JSONObject twice = screen("t", "app", element("e0", "button", "확인", "click", 0, 0, 100, 100), element("e1", "button", "확인", "click", 0, 500, 100, 600));
        check(PhoneBatch.find("확인", twice).ambiguous(), "two separate controls are not guessed");
        JSONObject nested = screen("n", "app", element("e0", "view", "알림", "click", 0, 0, 1080, 200), element("e1", "text", "알림", "", 40, 20, 300, 80));
        check("e0".equals(PhoneBatch.find("알림", nested).id()), "a row and its text are one control: the one that acts");
        JSONObject field = element("e9", "input", "", "edit", 0, 0, 1080, 100); put(field, "hint", "검색");
        check("e9".equals(PhoneBatch.find("검색", screen("f", "app", field)).id()), "a field by its hint");

        JSONObject toggle = obj("action", "tap", "target", obj("role", "view", "checkable", true, "label", "다크 모드"));
        check(PhoneBatch.toggle(toggle, new AutomationGate.Verdict(AutomationGate.Tier.CONSEQUENTIAL, AutomationGate.Kind.OTHER, true, "", "")), "a switch row");
        check(!PhoneBatch.toggle(toggle, new AutomationGate.Verdict(AutomationGate.Tier.CONSEQUENTIAL, AutomationGate.Kind.CONFIRM, true, "", "")), "not a confirmation");
        check(!PhoneBatch.toggle(obj("action", "tap", "target", obj("role", "button", "label", "구독")), new AutomationGate.Verdict(AutomationGate.Tier.CONSEQUENTIAL, AutomationGate.Kind.OTHER, true, "", "")), "not a plain button");
    }

    private static void runs() throws Exception {
        // Settings → 디스플레이 → 다크 모드 in one call.
        Fake fake = new Fake();
        fake.actions.add(ran(SETTINGS)); fake.actions.add(ran(DISPLAY)); fake.actions.add(ran(DISPLAY));
        List<Long> slept = new ArrayList<>();
        JSONObject out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이"), step("action", "tap", "target", "다크 모드")),
            HOME, fake, () -> {}, slept::add);
        check(out.optBoolean("ok") && out.optInt("steps_done") == 3 && "accepted".equals(out.optString("execution_status")), "all steps ran: " + out);
        check(fake.count("phone_action") == 3 && fake.count("phone_screen") == 0 && slept.isEmpty(), "no extra reads when labels are there");
        JSONObject first = fake.action(0), second = fake.action(1), third = fake.action(2);
        check(!first.has(PhoneBatch.UNSEEN) && !first.has("snapshot_id") && !first.has(PhoneBatch.LAST), "first step on the seen screen");
        check("set1".equals(second.optString("snapshot_id")) && "e3".equals(second.optString("element")) && second.optBoolean(PhoneBatch.UNSEEN) && !second.has("target"),
            "label resolved on the new screen: " + second);
        check("dis1".equals(third.optString("snapshot_id")) && "e2".equals(third.optString("element")) && third.optBoolean(PhoneBatch.LAST), "the label's own element (the executor taps its clickable row): " + third);
        check("dis1".equals(out.getJSONObject("screen_after").optString("snapshot_id")), "ends on the last screen");

        // A label that shows on the second fresh reading.
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(HOME)); fake.readings.add(HOME); fake.readings.add(SETTINGS); fake.actions.add(ran(DISPLAY));
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이")), HOME, fake, () -> {}, slept::add);
        check(out.optBoolean("ok") && fake.count("phone_screen") == 2 && slept.size() == 2, "waits for the label: " + out);
        check(fake.calls.get(1).optBoolean("text_only"), "waiting reads take no picture");

        // A label that never shows: the batch stops before the step, having run one.
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(HOME)); for (int i = 0; i < 20; i++) fake.readings.add(HOME);
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이"), step("action", "back")), HOME, fake, () -> {}, slept::add);
        long total = 0; for (long each : slept) total += each;
        check(!out.optBoolean("ok") && out.optInt("steps_done") == 1 && out.optInt("stopped_step") == 2 && "partial".equals(out.optString("execution_status")), "stops on a missing label: " + out);
        check("batch_target_missing".equals(out.optString("error_code")) && total == PhoneBatch.TARGET_WAIT_MS && fake.count("phone_action") == 1, "waited 3 s, ran nothing more");
        check(out.optBoolean("action_executed"), "the first step ran");

        // The executor holds back a consequential step on an unseen screen.
        fake = new Fake();
        fake.actions.add(ran(SETTINGS));
        fake.actions.add(obj("ok", false, "action_executed", false, "execution_status", "not_dispatched", "error_code", PhoneBatch.LOOK_FIRST, "error", PhoneBatch.LOOK_FIRST_MESSAGE, "screen_after", DISPLAY));
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이"), step("action", "back")), HOME, fake, () -> {}, slept::add);
        check(PhoneBatch.LOOK_FIRST.equals(out.optString("error_code")) && out.optInt("steps_done") == 1 && fake.count("phone_action") == 2, "stops where the model must look: " + out);
        check(Boolean.FALSE.equals(out.getJSONArray("steps").getJSONObject(1).opt("ran")) && "dis1".equals(out.getJSONObject("screen_after").optString("snapshot_id")), "the held step did not run");

        // A step that may have run but failed: unknown, not repeated.
        fake = new Fake();
        fake.actions.add(obj("ok", false, "error", "시간 초과", "execution_status", "unknown"));
        out = PhoneBatch.run(batch(step("action", "tap", "element", "e0"), step("action", "back")), HOME, fake, () -> {}, slept::add);
        check("unknown".equals(out.getJSONArray("steps").getJSONObject(0).opt("ran")) && out.optBoolean("action_executed") && fake.count("phone_action") == 1, "an ambiguous step ends the batch: " + out);
        check("home1".equals(fake.action(0).optString("snapshot_id")), "element ids use the seen snapshot");

        // Invalid steps never reach the executor.
        fake = new Fake();
        out = PhoneBatch.run(batch(step("action", "tap", "target", "a"), step("action", "tap", "x", 1, "y", 2)), HOME, fake, () -> {}, slept::add);
        check(!out.optBoolean("ok") && "not_dispatched".equals(out.optString("execution_status")) && fake.names.isEmpty(), "invalid batch runs nothing");
    }

    private static void agent() throws Exception {
        Fake fake = new Fake();
        fake.readings.add(HOME);
        fake.actions.add(ran(SETTINGS)); fake.actions.add(ran(DISPLAY));
        List<JSONArray> seen = new ArrayList<>();
        PhoneAgent.Model model = input -> {
            seen.add(new JSONArray(input.toString()));
            if (seen.size() == 1) return new PhoneAgent.Reply(arr(obj("type", "function_call", "call_id", "c1", "name", PhoneBatch.NAME, "arguments",
                batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이")).toString())), "");
            return new PhoneAgent.Reply(arr(), "디스플레이 설정을 열었어요.");
        };
        JSONObject[] verified = new JSONObject[1]; int[] actions = new int[1];
        String answer = new PhoneAgent().run("디스플레이 설정 열어 줘", model, fake, () -> {}, true, (goal, text, screen, count) -> { verified[0] = screen; actions[0] = count; });
        check(answer.equals("디스플레이 설정을 열었어요.") && actions[0] == 2, "both steps count as accepted actions");
        check("dis1".equals(verified[0].optString("snapshot_id")), "the batch's last screen is the latest screen");
        JSONArray second = seen.get(1);
        JSONObject output = second.getJSONObject(second.length() - 1);
        check("function_call_output".equals(output.optString("type")) && new JSONObject(output.optString("output")).optInt("steps_done") == 2, "the model gets the batch result");
    }

    private static void wire() throws Exception {
        JSONArray input = arr(obj("role", "user", "content", "다크 모드 켜 줘"), obj("type", PhoneAgent.OBSERVATION, "screen", HOME),
            obj("type", "function_call", "call_id", "a", "name", "phone_action", "arguments", "{\"action\":\"open_app\",\"app\":\"설정\"}"),
            obj("type", "function_call_output", "call_id", "a", "output", ran(SETTINGS).toString()),
            obj("type", "function_call", "call_id", "b", "name", "phone_action", "arguments", "{}"),
            obj("type", "function_call_output", "call_id", "b", "output", ran(DISPLAY).toString()));
        JSONObject body = OpenAiProtocol.phoneRequest("gpt-test", "2026-12-02 10:00", input, "");
        JSONArray wire = body.getJSONArray("input");
        String observation = wire.getJSONObject(1).optString("content");
        check(observation.startsWith("phone_observation:\n") && observation.contains("older_screen") && !observation.contains("home1"), "the oldest screen is a digest: " + observation);
        String latest = wire.getJSONObject(wire.length() - 1).optString("output");
        check(latest.contains("screen_after elements (4, ") && latest.contains("e2 text @270,635 | 다크 모드") && latest.contains("dis1"), "the newest screen in lines");
        check(wire.getJSONObject(3).optString("output").contains("set1"), "the previous screen stays full");
        check(input.getJSONObject(1).getJSONObject("screen").optJSONArray("elements") != null, "the run's input is unchanged");
        JSONObject batchTool = null;
        JSONArray tools = body.getJSONArray("tools");
        for (int i = 0; i < tools.length(); i++) if (PhoneBatch.NAME.equals(tools.getJSONObject(i).optString("name"))) batchTool = tools.getJSONObject(i);
        check(batchTool != null && batchTool.optBoolean("strict"), "GPT is offered phone_batch");
        JSONObject items = batchTool.getJSONObject("parameters").getJSONObject("properties").getJSONObject("steps").getJSONObject("items");
        check(items.getJSONArray("required").length() == items.getJSONObject("properties").length() && !items.optBoolean("additionalProperties", true), "strict step schema");
        boolean voice = false;
        JSONArray declared = PhoneTools.declarations();
        for (int i = 0; i < declared.length(); i++) voice |= PhoneBatch.NAME.equals(declared.getJSONObject(i).optString("name"));
        check(!voice, "the voice models' own tools stay one step at a time");
    }

    private static void plans() {
        PhoneAgent.Reply reply = PhonePlans.reply("{\"tool\":\"phone_batch\",\"args\":{\"snapshot_id\":\"home1\",\"steps\":[{\"action\":\"open_app\",\"app\":\"설정\"},{\"action\":\"tap\",\"target\":\"디스플레이\"}]},\"message\":\"\"}", null);
        JSONObject call = reply.output.getJSONObject(0);
        check(PhoneBatch.NAME.equals(call.optString("name")) && call.optString("arguments").contains("디스플레이"), "a JSON plan may batch");
        boolean refused = false;
        try { PhonePlans.reply("{\"tool\":\"phone_batch\",\"args\":{\"steps\":[{\"action\":\"tap\",\"target\":\"a\",\"batch_unseen\":true}]},\"message\":\"\"}", null); }
        catch (IllegalStateException expected) { refused = true; }
        check(refused, "a plan cannot set executor flags");
        JSONArray input = arr(obj("role", "user", "content", "x"), obj("type", PhoneAgent.OBSERVATION, "screen", SETTINGS));
        JSONObject request = PhonePlans.request("gpt-test", "now", input, "", null);
        String content = request.getJSONArray("input").getJSONObject(1).optString("content");
        check(content.startsWith("phone_observation:\n") && content.contains("e3 text @270,635 | 디스플레이"), "plans see lines too: " + content);
    }
}
