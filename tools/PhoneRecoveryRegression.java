package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Phone steps recover instead of erroring (the drive: GPT-Live's hands on YouTube over 네이버 지도). Three failures each gave
 * the work back to the voice and cost a spoken round trip: a tap judged and then refused because YouTube's search page filled
 * in its rows meanwhile ("판단한 대상과 현재 요소가 달라요"), press_enter on a result's words refused as "not a field", and a
 * phone_task that answered ok after Gemini Decision said stuck 52% and back 28%. Now a stale target is found again on the
 * fresh read (the same view, the strict match, then a unique match by words or view id: ScreenMatch.resolve), a routine tap
 * is not refused because the search box completed a word (PhoneDispatchGuard, mutations still are), press_enter becomes what
 * was meant (PhoneEnter), and a task Decision hands back goes on with the GPT controller in the same run (Takeover) or comes
 * back unfinished with what blocked it and the screen to go on from (handedBackResult). DecisionPhone keeps its own
 * CONFIDENT, and nothing here counts steps. Run by tools/build.py.
 */
final class PhoneRecoveryRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    public static void main(String[] args) throws Exception {
        foundAgain();
        guardAtDispatch();
        enterAsMeant();
        handedBack();
        decisionDown();
        reobserve();
        takeover();
        said();
        System.out.println("Phone recovery regression checks passed: " + checked);
    }

    // ── readings: YouTube's search page before and after its suggestion rows filled in ──

    private static JSONObject e(String id, String role, String text, String desc, String flags, int[] box, String vid) {
        JSONObject o = new JSONObject().put("id", id).put("role", role).put("bounds", new JSONArray().put(box[0]).put(box[1]).put(box[2]).put(box[3]));
        if (!text.isEmpty()) o.put("text", text);
        if (!desc.isEmpty()) o.put("desc", desc);
        if (!flags.isEmpty()) o.put("flags", flags);
        if (!vid.isEmpty()) o.put("vid", vid);
        return o;
    }
    private static JSONObject screen(String id, JSONObject... elements) {
        JSONArray all = new JSONArray(); for (JSONObject x : elements) all.put(x);
        return new JSONObject().put("ok", true).put("snapshot_id", id).put("app", "com.google.android.youtube").put("app_label", "YouTube")
            .put("screen", new JSONArray().put(1080).put(2340)).put("elements", all);
    }
    private static int[] box(int top) { return new int[]{0, top, 900, top + 140}; }
    private static int[] fill(int top) { return new int[]{920, top + 30, 1040, top + 110}; }
    private static final String FILL = "com.google.android.youtube:id/search_type_icon", FIELD_ID = "com.google.android.youtube:id/search_edit_text";

    /** The page the model read: the field with a word typed, three suggestion rows, each with its unlabeled ↖ fill button. */
    private static JSONObject typed() {
        return screen("s1", e("e0", "input", "한로로", "", "click,edit,focused", new int[]{0, 100, 1080, 220}, FIELD_ID),
            e("e1", "item", "한로로", "", "click", box(300), ""), e("e2", "button", "", "", "click", fill(300), FILL),
            e("e3", "item", "한로로 입춘", "", "click", box(440), ""), e("e4", "button", "", "", "click", fill(440), FILL),
            e("e5", "item", "한로로 사랑하게 될 거야", "", "click", box(580), ""), e("e6", "button", "", "", "click", fill(580), FILL));
    }
    /** The same page a moment later: the rows replaced by others (most labels gone), the ↖ of the second row the same view. */
    private static JSONObject filled() {
        return screen("s2", e("e0", "input", "한로로 입", "", "click,edit,focused", new int[]{0, 100, 1080, 220}, FIELD_ID),
            e("e1", "item", "한로로 입춘 라이브", "", "click", box(300), ""), e("e2", "button", "", "", "click", fill(300), FILL),
            e("e3", "item", "한로로 입춘 가사", "", "click", box(440), ""), e("e4", "button", "", "", "click", fill(440), FILL),
            e("e5", "item", "한로로 입춘 1시간", "", "click", box(580), ""), e("e6", "button", "", "", "click", fill(580), FILL),
            e("e7", "item", "한로로 입춘 노래방", "", "click", box(720), ""), e("e8", "button", "", "", "click", fill(720), FILL));
    }

    /** The page a moment later with its rows as they were: the field's text grew and one more row came in below. */
    private static JSONObject grown() {
        return screen("s4", e("e0", "input", "한로로 입", "", "click,edit,focused", new int[]{0, 100, 1080, 220}, FIELD_ID),
            e("e1", "item", "한로로", "", "click", box(300), ""), e("e2", "button", "", "", "click", fill(300), FILL),
            e("e3", "item", "한로로 입춘", "", "click", box(440), ""), e("e4", "button", "", "", "click", fill(440), FILL),
            e("e5", "item", "한로로 사랑하게 될 거야", "", "click", box(580), ""), e("e6", "button", "", "", "click", fill(580), FILL),
            e("e7", "item", "한로로 입춘 노래방", "", "click", box(720), ""), e("e8", "button", "", "", "click", fill(720), FILL));
    }
    static void foundAgain() {
        JSONObject before = typed(), after = filled();
        // The drive's failure: the unlabeled ↖ on a page whose rows changed. The strict match refuses it (no label, page changed).
        same(null, ScreenMatch.find(before.getJSONArray("elements"), "e4", after.getJSONArray("elements"), 1080, 2340), "the strict match alone refuses the unlabeled ↖");
        // The very view, but its row now holds '한로로 입춘 가사' (the suggestions filled in and its view was reused): the ↖
        // the model chose was '한로로 입춘''s, so it is not taken for it (it filled the box with the wrong words).
        same(null, ScreenMatch.resolve(before, "e4", after, "e4"), "the ↖ of a row that changed is not the ↖ chosen");
        // Its row as it was (only the field's text grew, and a row came in below): the very view is it.
        ScreenMatch.Rebind bound = ScreenMatch.resolve(before, "e4", grown(), "e4");
        check(bound != null && "e4".equals(bound.to()) && "same_node".equals(bound.how()), "the very view in an unchanged row is found again by its node: " + bound);
        // Four ↖ with the same view id: without the node nothing tells them apart (no guess at a neighbour).
        same(null, ScreenMatch.resolve(before, "e4", after, null), "alike unlabeled buttons are never told apart by place or id");
        // A row recycled for another item: the same view now shows other words, so it is not the row the model chose.
        same(null, ScreenMatch.resolve(before, "e3", after, "e3"), "a recycled row (same view, other words) is not it");
        // Text moved within the page: the strict match still carries a labeled row over, as before.
        JSONObject moved = screen("s3", e("e0", "input", "한로로", "", "click,edit,focused", new int[]{0, 100, 1080, 220}, FIELD_ID),
            e("e1", "item", "광고", "", "click", box(300), ""), e("e2", "item", "한로로", "", "click", box(440), ""),
            e("e3", "item", "한로로 입춘", "", "click", box(580), ""), e("e4", "item", "한로로 사랑하게 될 거야", "", "click", box(720), ""));
        ScreenMatch.Rebind strict = ScreenMatch.resolve(before, "e3", moved, null);
        check(strict != null && "e3".equals(strict.to()) && "same".equals(strict.how()), "a row pushed down by one keeps its label: " + strict);
        // A control named only by its view id, unique on a page that changed: the similar match finds it.
        JSONObject mic = screen("m1", e("e0", "input", "", "", "click,edit", new int[]{0, 100, 900, 220}, FIELD_ID),
            e("e1", "button", "", "", "click", new int[]{920, 120, 1040, 200}, "com.google.android.youtube:id/voice_search"),
            e("e2", "item", "최근 검색", "", "click", box(300), ""));
        JSONObject mic2 = screen("m2", e("e0", "input", "", "", "click,edit", new int[]{0, 100, 900, 220}, FIELD_ID),
            e("e1", "item", "인기 검색어", "", "click", box(260), ""), e("e2", "item", "음악", "", "click", box(400), ""),
            e("e3", "button", "", "", "click", new int[]{920, 120, 1040, 200}, "com.google.android.youtube:id/voice_search"));
        ScreenMatch.Rebind similar = ScreenMatch.resolve(mic, "e1", mic2, null);
        check(similar != null && "e3".equals(similar.to()) && "similar".equals(similar.how()), "a unique view id finds an unlabeled control again: " + similar);
        // Two rows with the very same label: the similar match refuses; only the node says which.
        JSONObject twice = screen("t1", e("e0", "item", "입춘", "", "click", box(300), ""), e("e1", "item", "입춘", "", "click", box(440), ""), e("e2", "item", "다른 곡", "", "click", box(580), ""));
        JSONObject twiceAfter = screen("t2", e("e0", "item", "새 노래", "", "click", box(160), ""), e("e1", "item", "입춘", "", "click", box(900), ""), e("e2", "item", "입춘", "", "click", box(1040), ""), e("e3", "item", "추천", "", "click", box(1180), ""));
        same(null, ScreenMatch.resolve(twice, "e1", twiceAfter, null), "two rows alike are not told apart by words");
        ScreenMatch.Rebind byNode = ScreenMatch.resolve(twice, "e1", twiceAfter, "e2");
        check(byNode != null && "e2".equals(byNode.to()), "the node decides between alike rows: " + byNode);
        // A field goes by its description; its text is what was typed (an autocompleted search box is still the box).
        ScreenMatch.Rebind field = ScreenMatch.resolve(before, "e0", after, "e0");
        check(field != null && "e0".equals(field.to()), "the search box is found again although its text grew: " + field);
    }

    static void guardAtDispatch() {
        JSONObject before = typed(), after = grown();
        JSONObject tap = new JSONObject().put("action", "tap").put("element", "e4").put("snapshot_id", "s1");
        // A routine tap is not refused because the search box completed a word, and finds its ↖ again by the node.
        JSONObject bound = PhoneDispatchGuard.rebind(tap, before, after, true, false, "e4", false);
        same("e4", bound.optString("element"), "the routine tap is bound to the same view");
        same("s4", bound.optString("snapshot_id"), "on the reading of now");
        // Its row reused for another suggestion: refused, whatever the node says.
        try { PhoneDispatchGuard.rebind(tap, before, filled(), true, false, "e4", false); check(false, "the ↖ of a changed row is refused"); }
        catch (IllegalStateException refused) { check(true, "refused"); }
        // A mutation (a submit, a send) still never runs on an input changed since it was judged.
        try { PhoneDispatchGuard.rebind(tap, before, after, true, false, "e4", true); check(false, "a mutation over a changed input is refused"); }
        catch (IllegalStateException refused) { check(refused.getMessage().contains("입력 내용이나 입력칸이 바뀌었어요"), "says the input changed: " + refused.getMessage()); }
        // The old entry point keeps its strictness for callers that do not say (judged consequential, no node).
        try { PhoneDispatchGuard.rebind(tap, before, after, true, false); check(false, "the old entry point stays strict"); }
        catch (IllegalStateException refused) { check(true, "strict"); }
        // A target that became disabled or a password field is refused as before, the node notwithstanding.
        JSONObject off = grown(); off.getJSONArray("elements").getJSONObject(4).put("flags", "click,disabled");
        try { PhoneDispatchGuard.rebind(tap, before, off, true, false, "e4", false); check(false, "a disabled target is refused"); }
        catch (IllegalStateException refused) { check(refused.getMessage().contains("판단한 대상과 현재 요소가 달라요"), "refused as a different element"); }
        // Another window: refused whatever the node.
        try { PhoneDispatchGuard.rebind(tap, before, after, false, false, "e4", false); check(false, "another window is refused"); }
        catch (IllegalStateException refused) { check(refused.getMessage().contains("창이 바뀌었어요"), "says the window changed"); }
        check(PhoneDispatchGuard.inputsChanged(before, after) && !PhoneDispatchGuard.inputsChanged(before, typed()), "inputsChanged tells a changed field");
        // Known by its view id alone: a routine tap goes there, a mutation does not.
        JSONObject mic = screen("m1", e("e0", "button", "", "", "click", new int[]{920, 120, 1040, 200}, "com.google.android.youtube:id/voice_search"), e("e1", "item", "최근 검색", "", "click", box(300), ""));
        JSONObject mic2 = screen("m2", e("e0", "item", "인기", "", "click", box(260), ""), e("e1", "button", "", "", "click", new int[]{920, 120, 1040, 200}, "com.google.android.youtube:id/voice_search"));
        JSONObject press = new JSONObject().put("action", "tap").put("element", "e0").put("snapshot_id", "m1");
        same("e1", PhoneDispatchGuard.rebind(press, mic, mic2, true, false, null, false).optString("element"), "a routine tap finds it by its view id");
        try { PhoneDispatchGuard.rebind(press, mic, mic2, true, false, null, true); check(false, "a mutation is not sent to a control known by its id alone"); }
        catch (IllegalStateException refused) { check(refused.getMessage().contains("판단한 대상과 현재 요소가 달라요"), "refused as a different element"); }
    }

    static void enterAsMeant() {
        // The drive: press_enter on the results page's query text, with no field open. Nothing runs; it says what is there.
        JSONObject results = screen("r1", e("e10", "button", "", "뒤로", "click", new int[]{0, 100, 120, 220}, ""),
            e("e11", "text", "한로로 입춘", "", "", new int[]{140, 100, 900, 220}, ""),
            e("e18", "item", "한로로 (HANRORO) - 입춘 [Official MV]", "", "click", box(400), ""));
        PhoneEnter.Enter none = PhoneEnter.target(results, "e11", null, null);
        same(PhoneEnter.Kind.NONE, none.kind(), "words with no field anywhere are not entered");
        check(none.why().contains("e11") && none.why().contains("한로로 입춘") && none.why().contains("결과를 tap"), "names the element and where to go on: " + none.why());
        // A search bar's frame with its field inside: Enter in that field.
        JSONObject bar = screen("b1", e("e0", "item", "", "검색창", "click", new int[]{0, 80, 1080, 240}, ""),
            e("e1", "input", "입춘", "", "click,edit", new int[]{40, 100, 900, 220}, FIELD_ID), e("e2", "item", "추천", "", "click", box(400), ""));
        PhoneEnter.Enter inside = PhoneEnter.target(bar, "e0", null, null);
        check(inside.kind() == PhoneEnter.Kind.FIELD && "e1".equals(inside.id()), "the field inside the frame takes Enter: " + inside);
        // A row's words while a field holds the focus (or was just typed into): Enter there.
        PhoneEnter.Enter focused = PhoneEnter.target(typed(), "e3", "e0", null);
        check(focused.kind() == PhoneEnter.Kind.FIELD && "e0".equals(focused.id()), "the focused field takes Enter: " + focused);
        PhoneEnter.Enter edited = PhoneEnter.target(typed(), "e3", null, "e0");
        check(edited.kind() == PhoneEnter.Kind.FIELD && "e0".equals(edited.id()), "the field just typed into takes Enter: " + edited);
        // The field itself: unchanged.
        same(new PhoneEnter.Enter(PhoneEnter.Kind.FIELD, "e0", ""), PhoneEnter.target(typed(), "e0", null, null), "a field is entered as it is");
        // A search key: a tap on it, by its label or its view id.
        JSONObject keyed = screen("k1", e("e0", "text", "입춘", "", "", new int[]{0, 100, 900, 220}, ""),
            e("e1", "button", "", "검색", "click", new int[]{920, 100, 1060, 220}, ""),
            e("e2", "button", "", "", "click", new int[]{920, 300, 1060, 420}, "com.example:id/search_go_btn"));
        same(PhoneEnter.Kind.BUTTON, PhoneEnter.target(keyed, "e1", null, null).kind(), "a 검색 key is tapped");
        same(PhoneEnter.Kind.BUTTON, PhoneEnter.target(keyed, "e2", null, null).kind(), "a search_go_btn is tapped");
        // A password field never takes Enter here.
        JSONObject secret = screen("p1", e("e0", "input", "[비밀번호]", "", "click,edit,password", new int[]{0, 100, 900, 220}, ""));
        check(PhoneEnter.target(secret, "e0", "e0", null).kind() != PhoneEnter.Kind.FIELD, "a password field is no field for Enter");
        check(PhoneEnter.key("검색", "", "") && PhoneEnter.key("", "Search", "") && PhoneEnter.key("", "", "com.example:id/btn_search"), "search keys");
        check(!PhoneEnter.key("YouTube 검색", "", "") && !PhoneEnter.key("", "", "com.example:id/search_edit_frame") && !PhoneEnter.key("", "", "com.example:id/search")
            && !PhoneEnter.key("보내기", "", "") && !PhoneEnter.key("검색 결과", "", ""), "a search bar, a frame, a result or a send button is no search key");
    }

    // ── phone_task: Decision's hand-back ──

    private static JSONObject player(String id) {
        return screen(id, e("e0", "button", "", "동영상 최소화", "click", new int[]{0, 100, 120, 220}, ""),
            e("e1", "text", "한로로 - 0+0", "", "", new int[]{0, 700, 1080, 800}, ""), e("e2", "button", "", "일시중지", "click", new int[]{480, 400, 600, 520}, ""));
    }
    private static JSONObject answer(String choice, double confidence) {
        return new JSONObject().put("answers", new JSONObject().put("next", new JSONObject().put("choice", choice).put("confidence", confidence)));
    }
    /** As AssistantService runs it: the app the voice named opens first (decision_open_…), then the controller. */
    private static PhoneAgent.Model opening(PhoneAgent.Model controller) {
        boolean[] first = {true};
        return new PhoneAgent.Model() {
            @Override public PhoneAgent.Reply respond(JSONArray input) throws Exception {
                if (first[0]) { first[0] = false; return new PhoneAgent.Reply(new JSONArray().put(new JSONObject().put("type", "function_call").put("call_id", "decision_open_1")
                    .put("name", "phone_action").put("arguments", new JSONObject().put("action", "open_app").put("app", "YouTube").toString())), ""); }
                return controller.respond(input);
            }
        };
    }
    /** The phone: open_app and taps answer with the player's screen. */
    private static PhoneAgent.Tools phone(List<String> ran) {
        int[] reads = {0};
        return (name, args) -> {
            if ("phone_screen".equals(name)) return player("p" + ++reads[0]);
            ran.add(args.optString("action") + (args.has("element") ? " " + args.optString("element") : ""));
            return new JSONObject().put("ok", true).put("screen_after", player("p" + ++reads[0]));
        };
    }

    /**
     * 폰 조작 디시전 off (DecisionPhone.off) or not answering (its 8 s, the network, the key's limit): the task is handed back at
     * the screen, so the talk model (or the takeover) goes on. A failed decision used to end the whole phone_task as an error.
     */
    static void decisionDown() throws Exception {
        DecisionPhone.Model off = new DecisionPhone.Model(DecisionPhone.off("폰 조작 디시전이 꺼져 있어요"), "유튜브에서 한로로 입춘 틀어 줘", "한로로 입춘", line -> {});
        String text = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(off), phone(new ArrayList<>()), () -> {}, false);
        check(text.startsWith(DecisionPhone.HANDED_BACK) && text.contains("폰 조작 디시전이 꺼져 있어요"), "off: handed back with why: " + text);
        check(off.handedBack() != null && off.handedBack().screen() != null, "off: with the screen to go on from");
        List<String> logged = new ArrayList<>();
        DecisionPhone.Model silent = new DecisionPhone.Model(body -> { throw new java.io.IOException("timeout after 8000 ms"); }, "유튜브에서 한로로 입춘 틀어 줘", "한로로 입춘", logged::add);
        text = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(silent), phone(new ArrayList<>()), () -> {}, false);
        check(text.startsWith(DecisionPhone.HANDED_BACK) && text.contains("디시전이 답하지 못했어요"), "no answer: handed back, not an error: " + text);
        check(logged.stream().anyMatch(l -> l.startsWith("디시전 · 답 없음 · timeout")), "and the phone log says why: " + logged);
        check(silent.handedBack() != null, "kept for the takeover");
    }
    /**
     * DecisionPolicy.REOBSERVE: a screen step close to sure but not sure enough for this model's record is not handed on at once.
     * The screen is read again (it may still have been loading) and the step asked once more, marked so the router does not ask
     * for a third look; whatever comes back then is used.
     */
    static void reobserve() throws Exception {
        List<JSONObject> asked = new ArrayList<>();
        List<String> logged = new ArrayList<>(), order = new ArrayList<>();
        DecisionPhone.Model looking = new DecisionPhone.Model(body -> {
            asked.add(new JSONObject(body.toString()));
            order.add("ask");
            return answer("back", 0.45).put("_policy", "reobserve");
        }, "유튜브에서 한로로 입춘 틀어 줘", "한로로 입춘", logged::add);
        List<String> ran = new ArrayList<>();
        PhoneAgent.Tools phone = phone(ran);
        PhoneAgent.Tools counting = (name, args) -> {
            if ("phone_screen".equals(name)) order.add("screen");
            return phone.run(name, args);
        };
        String text = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(looking), counting, () -> {}, false);
        check(asked.size() == 2, "asked twice, not handed on at the first unsure answer: " + asked.size());
        check(!asked.get(0).has(DecisionPolicy.REOBSERVED), "the first ask is not marked");
        check(asked.get(1).optBoolean(DecisionPolicy.REOBSERVED), "the second ask says the screen was read again");
        same(List.of("ask", "screen", "ask"), order, "the screen was read again between the two asks");
        check(logged.contains("디시전 · 확신이 조금 부족해 화면을 다시 봄"), "the phone log says so: " + logged);
        check(text.startsWith(DecisionPhone.HANDED_BACK), "a second unsure answer is handed on, not looked at a third time: " + text);
    }
    static void handedBack() throws Exception {
        List<JSONObject> asked = new ArrayList<>();
        DecisionPhone.Model stuck = new DecisionPhone.Model(body -> { asked.add(body); return answer("stuck", 0.52); }, "유튜브에서 한로로 입춘 틀어 줘", "한로로 입춘", line -> {});
        List<String> ran = new ArrayList<>();
        String text = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(stuck), phone(ran), () -> {}, false);
        check(text.startsWith(DecisionPhone.HANDED_BACK), "Decision hands the task back: " + text);
        String sent = asked.get(0).getJSONArray("input").getJSONObject(0).getString("text");
        // The drive's request said "Moves so far: (none)" right after the app was opened for it.
        check(sent.contains("1. Open the app YouTube → done") && !sent.contains("(none)"), "Decision is told the app was opened: " + sent);
        DecisionPhone.HandBack back = stuck.handedBack();
        check(back != null && "stuck".equals(back.option()) && back.confidence() == 0.52, "the hand-back is kept: " + back);
        same("p1", back.screen().optString("snapshot_id"), "with the screen it was looking at");
        same(List.of("Open the app YouTube"), back.done(), "and what ran");

        JSONObject result = DecisionPhone.handedBackResult(back);
        check(!result.optBoolean("ok") && "handed_back".equals(result.optString("outcome")) && !result.optBoolean("finished", true), "not ok, not finished: " + result);
        same("p1", result.getJSONObject("screen_after").optString("snapshot_id"), "the voice goes on from that screen");
        check(result.optString("blocked").startsWith("YouTube: ") && result.optString("blocked").contains("52%") && !result.optString("blocked").contains("여기서부터는"), "blocked says where and why: " + result.optString("blocked"));
        same("Open the app YouTube", result.getJSONArray("done").optString(0), "done says what ran");
        check(result.optString("next").contains("phone_screen 없이") && result.optString("next").contains("끝났다고 말하지 마세요"), "next: go on at once, never say done");
        JSONObject pictured = DecisionPhone.handedBackResult(new DecisionPhone.HandBack(back.why(), back.option(), back.confidence(), new JSONObject(back.screen().toString()).put("visual", new JSONObject().put("jpeg_base64", "AAAA")), back.done()));
        check(!pictured.getJSONObject("screen_after").has("visual"), "the screen goes to the voice without its picture");

        // back 28%: below Decision's own CONFIDENT, said with the move it leaned to.
        same(0.55, DecisionPhone.CONFIDENT, "Decision keeps its own confidence");
        DecisionPhone.Model unsure = new DecisionPhone.Model(body -> answer("back", 0.28), "유튜브에서 한로로 입춘 틀어 줘", "한로로 입춘", line -> {});
        new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(unsure), phone(new ArrayList<>()), () -> {}, false);
        check(unsure.handedBack() != null && unsure.handedBack().why().contains("‘Go back one screen’ 28%"), "unsure says the move it leaned to: " + (unsure.handedBack() == null ? null : unsure.handedBack().why()));
        // A sure move is taken and is no hand-back.
        DecisionPhone.Model sure = new DecisionPhone.Model(sureThenDone(), "일시중지 눌러 줘", "", line -> {});
        String done = new PhoneAgent().run("일시중지 눌러 줘", opening(sure), phone(new ArrayList<>()), () -> {}, false);
        check(!done.startsWith(DecisionPhone.HANDED_BACK) && sure.handedBack() == null, "a sure task is not handed back: " + done);
    }
    private static DecisionPhone.Client sureThenDone() {
        int[] n = {0};
        return body -> n[0]++ == 0 ? answer("tap_e2", 0.9) : answer("done", 0.9);
    }

    static void takeover() throws Exception {
        // From Decision's hand-back the GPT controller goes on in the same run, seeing everything so far.
        List<JSONArray> seen = new ArrayList<>(); List<String> lines = new ArrayList<>();
        int[] turn = {0};
        PhoneAgent.Model gpt = input -> {
            seen.add(new JSONArray(input.toString()));
            if (turn[0]++ == 0) return new PhoneAgent.Reply(new JSONArray().put(new JSONObject().put("type", "function_call").put("call_id", "g1").put("name", "phone_action")
                .put("arguments", new JSONObject().put("action", "tap").put("element", "e2").put("snapshot_id", "p1").toString())), "");
            return new PhoneAgent.Reply(new JSONArray(), "입춘을 틀었어요.");
        };
        DecisionPhone.Model stuck = new DecisionPhone.Model(body -> answer("stuck", 0.52), "유튜브에서 한로로 입춘 틀어 줘", "한로로 입춘", line -> {});
        DecisionPhone.Takeover both = new DecisionPhone.Takeover(stuck, () -> gpt, lines::add);
        List<String> ran = new ArrayList<>();
        String text = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(both), phone(ran), () -> {}, false);
        same("입춘을 틀었어요.", text, "the task ends with the GPT controller's checked answer, not a hand-back");
        check(both.taken(), "GPT took over");
        same(List.of("open_app", "tap e2"), ran, "the opening ran once, then GPT's step: nothing done twice");
        String first = seen.get(0).toString();
        check(first.contains("decision_open_1") && "p1".equals(DecisionPhone.latestScreen(seen.get(0)).optString("snapshot_id")), "GPT sees the steps and the screen so far: " + first);
        check(lines.size() == 1 && lines.get(0).contains("stuck 52%") && lines.get(0).contains("GPT가 이어서"), "one line says who took over and why: " + lines);

        // Without a controller to take over (no ChatGPT subscription), the hand-back stays.
        DecisionPhone.Model alone = new DecisionPhone.Model(body -> answer("stuck", 0.52), "유튜브에서 한로로 입춘 틀어 줘", "", line -> {});
        DecisionPhone.Takeover none = new DecisionPhone.Takeover(alone, () -> null, line -> {});
        String back = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(none), phone(new ArrayList<>()), () -> {}, false);
        check(back.startsWith(DecisionPhone.HANDED_BACK) && !none.taken() && alone.handedBack() != null, "no controller: handed back as before");

        // The GPT controller fails on its first call (the plan's limit, the car's connection dropped): Decision's hand-back
        // stands, with its screen, never a bare error blamed on Decision.
        List<String> told = new ArrayList<>();
        PhoneAgent.Model limited = input -> { throw new java.io.IOException("사용량 한도에 닿았어요 (429)"); };
        DecisionPhone.Model gaveUp = new DecisionPhone.Model(body -> answer("stuck", 0.52), "유튜브에서 한로로 입춘 틀어 줘", "", line -> {});
        DecisionPhone.Takeover failed = new DecisionPhone.Takeover(gaveUp, () -> limited, told::add, () -> {});
        String handed = new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(failed), phone(new ArrayList<>()), () -> {}, false);
        check(handed.startsWith(DecisionPhone.HANDED_BACK) && !failed.taken() && gaveUp.handedBack() != null, "GPT could not take over: handed back with its screen");
        check(told.size() == 2 && told.get(1).contains("GPT가 이어 받지 못함") && told.get(1).contains("429"), "one line says GPT could not, and why: " + told);
        // A stop meanwhile still ends the run as one.
        DecisionPhone.Takeover stopping = new DecisionPhone.Takeover(new DecisionPhone.Model(body -> answer("stuck", 0.52), "유튜브", "", line -> {}), () -> limited, line -> {},
            () -> { throw new IllegalStateException("새 음성 지시로 이전 폰 작업을 멈췄어요."); });
        try { new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(stopping), phone(new ArrayList<>()), () -> {}, false); check(false, "a stop is no hand-back"); }
        catch (IllegalStateException stop) { check(stop.getMessage().contains("멈췄어요"), "the stop: " + stop.getMessage()); }

        // A sure Decision never hands over.
        int[] made = {0};
        DecisionPhone.Takeover kept = new DecisionPhone.Takeover(new DecisionPhone.Model(sureThenDone(), "일시중지 눌러 줘", "", line -> {}), () -> { made[0]++; return gpt; }, line -> {});
        new PhoneAgent().run("일시중지 눌러 줘", opening(kept), phone(new ArrayList<>()), () -> {}, false);
        check(!kept.taken() && made[0] == 0, "a sure run stays with Decision and makes no GPT controller");

        // The GPT controller going round in place is still stopped where and why (PhoneProgress), not by a step count.
        PhoneAgent.Model circling = input -> new PhoneAgent.Reply(new JSONArray().put(new JSONObject().put("type", "function_call").put("call_id", "g" + input.length()).put("name", "phone_action")
            .put("arguments", new JSONObject().put("action", "tap").put("element", "e0").put("snapshot_id", "same").toString())), "");
        JSONObject still = player("same");
        PhoneAgent.Tools frozen = (name, args) -> "phone_screen".equals(name) ? still : new JSONObject().put("ok", true).put("screen_after", still);
        DecisionPhone.Takeover round = new DecisionPhone.Takeover(new DecisionPhone.Model(body -> answer("stuck", 0.3), "유튜브", "", line -> {}), () -> circling, line -> {});
        try { new PhoneAgent().run("유튜브에서 한로로 입춘 틀어 줘", opening(round), frozen, () -> {}, false); check(false, "a controller going round in place stops"); }
        catch (IllegalStateException stopped) { check(stopped.getMessage().contains("YouTube"), "says where it stopped: " + stopped.getMessage()); }
    }

    static void said() {
        // The phone log tells a found-again step and Enter run as a tap, never the screen's words.
        JSONObject rebound = new JSONObject().put("ok", true).put("reread", true).put("rebound", new JSONObject().put("from", "e4").put("to", "e7").put("how", "same_node"))
            .put("screen_after", player("p9"));
        String line = VoiceToolLog.reply("phone_action", rebound, 120, null);
        check(line.contains("다시 찾아 실행 · same_node") && line.contains("뒤 화면 YouTube"), "the log tells the step was found again: " + line);
        String entered = VoiceToolLog.reply("phone_action", new JSONObject().put("ok", true).put("as", "press_enter").put("action", "tap"), 80, null);
        check(entered.contains("엔터 대신 검색 버튼"), "the log tells Enter ran as the search key: " + entered);
        String task = VoiceToolLog.reply("phone_task", new JSONObject().put("ok", false).put("outcome", "handed_back"), 2541, null);
        check(task.startsWith("← phone_task handed_back"), "a handed-back task is logged as such, not ok: " + task);
        // The voice is told what a handed_back result means, and to go on from screen_after.
        String declared = PhoneTools.declarations(PhoneTools.GEMINI, true).toString();
        check(declared.contains("handed_back") && declared.contains("screen_after's snapshot_id") && declared.contains("never say the task is done"), "phone_task says how to go on");
        check(PhoneTools.instructions(PhoneTools.GEMINI, true).contains("outcome is handed_back"), "the instructions too");
    }
}
