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
        clearing();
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
        // 6라운드: an older screen the request speaks of (a price read on 쿠팡's cart, used three screens on in 삼성 노트) stays in full.
        JSONObject cart = screen("cart", "쿠팡", element("e0", "text", "장바구니", "", 40, 100, 600, 200), element("e1", "text", "에어팟 프로 2세대", "", 40, 400, 800, 480),
            element("e2", "text", "189,000원", "", 40, 500, 500, 560));
        JSONObject notes = screen("notes", "삼성 노트", element("e0", "button", "새 노트 작성", "click", 900, 2100, 1040, 2240));
        JSONObject edit = screen("edit", "삼성 노트", element("e0", "input", "", "click,edit", 40, 300, 1040, 2000));
        java.util.function.BiFunction<String, JSONObject, JSONObject> out = (id, screen) -> obj("type", "function_call_output", "call_id", id, "output", obj("ok", true, "screen_after", screen).toString());
        JSONArray memo = arr(obj("role", "user", "content", "쿠팡 장바구니에 담긴 에어팟 가격을 삼성 노트에 적어 줘"),
            out.apply("a", HOME), out.apply("b", cart), out.apply("c", HOME), out.apply("d", notes), out.apply("e", edit));
        check(PhoneScreenText.fullScreens(memo).equals(java.util.Set.of(2, 4, 5)), "the cart the request names stays full beside the newest two: " + PhoneScreenText.fullScreens(memo));
        JSONArray other = new JSONArray(memo.toString()); other.put(0, obj("role", "user", "content", "새 노트 하나 만들어 줘"));
        check(PhoneScreenText.fullScreens(other).equals(java.util.Set.of(4, 5)), "a request that names nothing on it: only the newest two");
        JSONArray twice = arr(memo.get(0), out.apply("a", cart), out.apply("b", cart), out.apply("c", cart), out.apply("d", notes), out.apply("e", edit));
        check(PhoneScreenText.fullScreens(twice).size() == 3, "the same page read again counts once");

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
        // No cap on steps (CLAUDE.md: no count limits): a long known path is one batch.
        JSONArray many = arr(); for (int i = 0; i < 30; i++) many.put(obj("action", "back"));
        check(PhoneBatch.steps(obj("steps", many)).size() == 30, "thirty steps are one batch");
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

    /**
     * 폰월드 1라운드: an app's notice is closed with its closing button only, a row below the fold is looked for in the list,
     * an action's result waits a little for a loading screen, and a search bar is navigation (ScreenClear, PhoneTools.loading,
     * PhoneDecisionRisk). Before, the batch stopped at each of these for a model turn (PhoneWorld: 80 of 96 runs, 5.47 turns).
     */
    private static void clearing() throws Exception {
        JSONObject kakaoNotice = screen("k1", "com.kakao.talk", element("e0", "text", "오늘의 이벤트", "", 140, 1000, 940, 1100),
            element("e1", "button", "닫기", "click", 140, 1130, 940, 1230), element("e2", "button", "오늘 하루 보지 않기", "click", 140, 1260, 940, 1360));
        check("e2".equals(ScreenClear.closer(kakaoNotice)), "the one that keeps it away comes first");
        JSONObject update = screen("u1", "app", element("e0", "text", "새 버전을 사용할 수 있어요", "", 0, 0, 10, 10),
            element("e1", "button", "업데이트", "click", 0, 20, 10, 30), element("e2", "button", "나중에", "click", 0, 40, 10, 50));
        check("e2".equals(ScreenClear.closer(update)), "나중에, never 업데이트");
        for (String[] none : new String[][]{{"업데이트", "확인"}, {"허용", "거부"}, {"취소", "아니요"}, {"계속", "동의"}}) {
            JSONObject s2 = screen("n", "app", element("e0", "button", none[0], "click", 0, 0, 10, 10), element("e1", "button", none[1], "click", 0, 20, 10, 30));
            check(ScreenClear.closer(s2) == null, "never pressed: " + String.join(", ", none));
        }
        JSONObject discard = screen("d1", "app", element("e0", "text", "작성 중인 글이 있어요. 나갈까요?", "", 0, 0, 10, 10), element("e1", "button", "닫기", "click", 0, 20, 10, 30));
        check(ScreenClear.closer(discard) == null, "work that may be lost: nothing closed");
        JSONObject typed = screen("t1", "app", element("e0", "input", "곧 도착", "edit", 0, 0, 10, 10), element("e1", "button", "닫기", "click", 0, 20, 10, 30));
        check(ScreenClear.closer(typed) == null, "a field holds typed text: nothing closed");
        JSONObject icon = element("e1", "image", "", "click", 900, 100, 1000, 200); put(icon, "desc", "닫기");
        check("e1".equals(ScreenClear.closer(screen("i1", "app", element("e0", "text", "추천 앱", "", 0, 0, 10, 10), icon))), "an ✕ icon by its description");
        check(ScreenClear.closer(screen("w1", "app", element("e0", "text", "닫기", "", 0, 0, 10, 10))) == null, "words that cannot be pressed are no button");
        check("e1".equals(ScreenClear.list(SETTINGS)), "the settings list");
        check(ScreenClear.list(screen("c1", "app", element("e0", "list", "", "scroll", 0, 300, 1080, 420))) == null, "a sideways chip row holds no row below");

        // Loading: a spinner in the middle, or over a screen of few words; an action's result waits for it up to LOAD_WAIT_MS.
        check(PhoneTools.loading(List.of(new int[]{490, 1150, 590, 1250}), 30, 1080, 2400), "a spinner in the middle");
        check(!PhoneTools.loading(List.of(new int[]{1000, 60, 1060, 120}), 30, 1080, 2400), "a small one in the top bar of a full page is not");
        check(PhoneTools.loading(List.of(new int[]{1000, 60, 1060, 120}), 2, 1080, 2400), "over a nearly empty page it is");
        check(!PhoneTools.loading(List.of(new int[]{0, 1150, 1080, 1160}), 30, 1080, 2400), "a full-width bar over a page is not");
        check(PhoneTools.loadWait(false, 0, 100) == 0 && PhoneTools.loadWait(true, 0, 100) == PhoneTools.LOAD_POLL_MS
            && PhoneTools.loadWait(true, 0, 3900) == 100 && PhoneTools.loadWait(true, 0, 4000) == 0, "waits up to 4 s from the action");

        // A search bar opens the app's search screen: routine, so a batch goes on through it; a label that deletes is not.
        for (String[] bar : new String[][]{{"장소, 버스, 지하철, 주소 검색", "yes"}, {"Search YouTube Music", "yes"}, {"노래, 앨범, 아티스트 검색", "yes"},
                {"검색 기록 삭제", "no"}, {"Search and delete", "no"}, {"결제 수단 검색", "no"}}) {
            JSONObject seen = screen("b1", "com.nhn.android.nmap", element("e0", "button", bar[0], "click", 40, 110, 1040, 200));
            JSONObject receiver = obj("role", "button", "label", bar[0], "parts", arr(bar[0]), "editable", false, "password", false, "checkable", false,
                "list_item", false, "tab", false, "unlabeled", false, "flags", "click");
            JSONObject evidence = PhoneDecisionEvidence.action("네이버 지도로 사천역 길안내 해 줘", "phone_action", obj("action", "tap", "element", "e0", "snapshot_id", "b1"), seen, receiver);
            check(PhoneDecisionRisk.routine("action", evidence) == bar[1].equals("yes"), "search bar " + bar[0] + " → " + bar[1]);
        }

        // A batch whose label is under KakaoTalk's event notice closes it (not marked unseen: the app read it) and goes on.
        JSONObject chats = screen("k2", "com.kakao.talk", element("e0", "list", "", "scroll", 0, 300, 1080, 2200), element("e1", "item", "엄마", "click", 0, 400, 1080, 560));
        Fake fake = new Fake(); List<Long> slept = new ArrayList<>();
        fake.actions.add(ran(kakaoNotice)); for (int i = 0; i < 20; i++) fake.readings.add(kakaoNotice);
        fake.actions.add(ran(chats)); fake.actions.add(ran(DISPLAY));
        JSONObject out = PhoneBatch.run(batch(step("action", "open_app", "app", "카카오톡"), step("action", "tap", "target", "엄마")), HOME, fake, () -> {}, slept::add);
        check(out.optBoolean("ok") && out.optInt("steps_done") == 2, "closed and went on: " + out);
        JSONObject closer = fake.action(1), tap = fake.action(2);
        check("e2".equals(closer.optString("element")) && "k1".equals(closer.optString("snapshot_id")) && !closer.has(PhoneBatch.UNSEEN), "the closing button, as seen: " + closer);
        check("e1".equals(tap.optString("element")) && "k2".equals(tap.optString("snapshot_id")) && tap.optBoolean(PhoneBatch.UNSEEN), "then 엄마 on the screen under it: " + tap);
        check("closed ‘오늘 하루 보지 않기’".equals(out.getJSONArray("steps").getJSONObject(1).getJSONArray("cleared").optString(0)), "the step says what it cleared: " + out);

        // A row below the fold: the list scrolls down until it shows.
        JSONObject top = screen("s0", "설정", element("e0", "text", "설정", "", 40, 100, 400, 180), element("e1", "list", "", "scroll", 0, 200, 1080, 2300),
            element("e2", "text", "다른 항목 1", "", 40, 610, 500, 660));
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(top)); for (int i = 0; i < 20; i++) fake.readings.add(top);
        fake.actions.add(ran(SETTINGS)); fake.actions.add(ran(DISPLAY));
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이")), HOME, fake, () -> {}, slept::add);
        check(out.optBoolean("ok") && "scroll_down".equals(fake.action(1).optString("action")) && "e1".equals(fake.action(1).optString("element")), "scrolled to it: " + out);
        check("e3".equals(fake.action(2).optString("element")) && "set1".equals(fake.action(2).optString("snapshot_id")), "and tapped it there");

        // An endless feed: down as far as HUNT_SCROLLS, then back up; no label, the batch stops as before.
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(top)); for (int i = 0; i < 20; i++) fake.readings.add(top);
        for (int i = 0; i < 60; i++) fake.actions.add(ran(screen("f" + i, "설정", element("e1", "list", "", "scroll", 0, 200, 1080, 2300), element("e2", "text", "글 " + i, "", 40, 610, 500, 660))));
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이")), HOME, fake, () -> {}, slept::add);
        int downs = 0, ups = 0;
        for (int i = 1; i < fake.count("phone_action"); i++) { String a = fake.action(i).optString("action"); if (a.equals("scroll_down")) downs++; if (a.equals("scroll_up")) ups++; }
        check("batch_target_missing".equals(out.optString("error_code")) && downs == PhoneBatch.HUNT_SCROLLS && ups == PhoneBatch.HUNT_SCROLLS, "turned back after " + downs + " down, " + ups + " up");

        // 폰월드 2라운드: a switch step says the state it wants; one already so is left (dark mode on already stays on).
        JSONObject darkOn = screen("dis2", "설정", element("e0", "text", "디스플레이", "", 40, 100, 400, 180), element("e1", "view", "", "click", 0, 600, 1080, 700),
            element("e2", "text", "다크 모드", "", 40, 610, 500, 660), element("e3", "switch", "", "click,checked", 900, 610, 1040, 660));
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(SETTINGS)); fake.actions.add(ran(darkOn));
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이"), step("action", "tap", "target", "다크 모드", "state", "on")),
            HOME, fake, () -> {}, slept::add);
        JSONObject last = out.getJSONArray("steps").getJSONObject(2);
        check(out.optBoolean("ok") && fake.count("phone_action") == 2 && "on".equals(last.optString("already")) && Boolean.FALSE.equals(last.opt("ran")), "on already: left: " + out);
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(SETTINGS)); fake.actions.add(ran(DISPLAY)); fake.actions.add(ran(darkOn));
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "설정"), step("action", "tap", "target", "디스플레이"), step("action", "tap", "target", "다크 모드", "state", "켜기")),
            HOME, fake, () -> {}, slept::add);
        check(out.optBoolean("ok") && fake.count("phone_action") == 3 && !fake.action(2).has("state") && "e2".equals(fake.action(2).optString("element")), "off: tapped, state not passed on: " + fake.action(2));
        for (String bad : new String[]{"[{\"action\":\"back\",\"state\":\"on\"}]", "[{\"action\":\"tap\",\"target\":\"a\",\"state\":\"maybe\"}]"}) {
            boolean refused = false;
            try { PhoneBatch.steps(obj("steps", new JSONArray(bad))); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "state only on a tap, on or off: " + bad);
        }
        check(PhoneTools.openAiBatch().toString().contains("\"state\""), "the model is offered state");

        // Only 업데이트 and 확인 on the notice: nothing pressed, the batch stops for the model to look.
        JSONObject onlyUpdate = screen("o1", "app", element("e0", "button", "업데이트", "click", 0, 0, 10, 10), element("e1", "button", "확인", "click", 0, 20, 10, 30));
        fake = new Fake(); slept.clear();
        fake.actions.add(ran(onlyUpdate)); for (int i = 0; i < 20; i++) fake.readings.add(onlyUpdate);
        out = PhoneBatch.run(batch(step("action", "open_app", "app", "앱"), step("action", "tap", "target", "디스플레이")), HOME, fake, () -> {}, slept::add);
        check("batch_target_missing".equals(out.optString("error_code")) && fake.count("phone_action") == 1, "pressed nothing: " + out);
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
