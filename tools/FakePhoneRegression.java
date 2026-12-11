package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 가짜 폰 (준: "가짜 기기로 하는 테스트 … 이건 안하나", after OpenPhoneUse's FakeDeviceController): a phone of linked screens
 * (홈 → 설정 → 디스플레이, 카카오톡 → 엄마와의 대화, 쿠팡 → 장바구니) that taps, types and goes back, and judges every step with
 * the app's own gate (PhoneDecisionEvidence → AutomationGate.phoneVerdict, PhoneBatch's rule for an unseen screen), as
 * PhoneService does on the device. Whole jobs run on it end to end: the GPT controller (PhoneAgent with a scripted model, its
 * phone_batch too) and Gemini 디시전 (DecisionPhone.Model with a scripted client). What a job did is the phone's own record (did),
 * never the model's say.
 */
public final class FakePhoneRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }

    // ── the fake phone ─────────────────────────────────────────────────────────────

    /** One control on a screen: what a tap reaches (PhoneService.receiver's facts) and where it leads. */
    record Control(String text, String role, boolean row, boolean toggle, String state, boolean field, String kind, String to) {
        static Control row(String text, String to) { return new Control(text, "view", true, false, "", false, "", to); }
        static Control button(String text, String to) { return new Control(text, "button", false, false, "", false, "", to); }
        static Control toggle(String text, String state) { return new Control(text, "view", true, true, state, false, "", null); }
        static Control field(String hint, String kind) { return new Control(hint, "input", false, false, "", true, kind, null); }
        static Control title(String text) { return new Control(text, "text", false, false, "", false, "", null); }
        static Control bubble(String text, String menu) { return new Control(text,"message",true,false,"",false,"",menu); }
    }
    record Screen(String app, List<Control> controls) {}

    static final class Phone implements PhoneAgent.Tools {
        final Map<String, Screen> screens = new LinkedHashMap<>();
        final Map<String, String> apps = new LinkedHashMap<>();
        final Set<String> on = new HashSet<>();
        final Map<String, String> typed = new LinkedHashMap<>();
        /** What the phone did, in order ("open 설정", "tap 디스플레이", "type 메시지 입력=곧 도착", "send 곧 도착"): the record a test reads. */
        final List<String> did = new ArrayList<>();
        /** Every step the gate refused, with its code. */
        final List<String> refused = new ArrayList<>();
        final Deque<String> back = new ArrayDeque<>();
        final String goal;
        String current = "home";
        private int reads;
        private final Map<String, String> snapshots = new LinkedHashMap<>();
        /** Each reading as it was given, by its snapshot id: the gate judges the reading a step names (PhoneService.reading). */
        private final Map<String, JSONObject> readings = new LinkedHashMap<>();
        Phone(String goal) { this.goal = goal; }

        Phone screen(String key, String app, Control... controls) { screens.put(key, new Screen(app, List.of(controls))); return this; }
        Phone app(String label, String first) { apps.put(label, first); return this; }

        /** The screen as PhoneService reads it: one element per control, ids e0…, a new snapshot id each read. */
        JSONObject read() {
            Screen s = screens.get(current);
            String id = "s" + (++reads); snapshots.put(id, current);
            JSONArray elements = arr();
            for (int i = 0; i < s.controls().size(); i++) {
                Control c = s.controls().get(i);
                String flags = c.field() ? "click,edit" : c.role().equals("text") ? "" : c.role().equals("message") ? "long" : "click";
                if (c.toggle() && on.contains(c.state())) flags += ",checked";
                JSONObject e = obj("id", "e" + i, "role", c.role(), "bounds", arr(0, 200 + i * 120, 1080, 300 + i * 120));
                if (c.field()) { put(e, "hint", c.text()); put(e, "field_kind", c.kind()); String t = typed.get(current + ":" + i); if (t != null) put(e, "text", t); }
                else put(e, "text", c.text());
                if (!flags.isEmpty()) put(e, "flags", flags);
                elements.put(e);
            }
            JSONObject reading = obj("ok", true, "snapshot_id", id, "app", s.app(), "app_label", s.app(), "screen", arr(1080, 2400), "elements", elements, "truncated", false,
                "tree_quality", obj("level", "adequate"));
            readings.put(id, reading);
            return copy(reading);
        }
        private int index(JSONObject args) {
            String element = args.optString("element");
            return element.matches("e\\d+") ? Integer.parseInt(element.substring(1)) : -1;
        }
        /** What a tap reaches (PhoneService.receiver), for the gate; send: the send button beside the field. */
        private JSONObject receiver(String action, Control c) {
            if ("send".equals(action)) return obj("role", "button", "label", "전송", "parts", arr("전송"), "editable", false, "password", false, "checkable", false,
                "list_item", false, "tab", false, "unlabeled", false, "flags", "click");
            if (c == null || !Set.of("tap", "long_press").contains(action)) return null;
            JSONObject out = obj("role", c.role(), "label", c.text(), "parts", arr(c.text()), "editable", c.field(), "password", false, "checkable", c.toggle(),
                "list_item", c.row(), "tab", false, "unlabeled", c.text().isEmpty(), "flags", "click");
            if (c.field()) { put(out, "field_label", c.text()); put(out, "field_kind", c.kind()); }
            return out;
        }
        @Override public JSONObject run(String name, JSONObject args) {
            if ("phone_screen".equals(name)) return read();
            if (!"phone_action".equals(name)) return obj("ok", false, "error", "모르는 도구");
            JSONObject a = copy(args);
            boolean unseen = a.optBoolean(PhoneBatch.UNSEEN), last = a.optBoolean(PhoneBatch.LAST);
            a.remove(PhoneBatch.UNSEEN); a.remove(PhoneBatch.LAST);
            String action = a.optString("action");
            Screen s = screens.get(current);
            int i = index(a);
            if (!a.optString("element").isEmpty()) {
                // The element belongs to the reading named, and that reading's screen must still be in front (PhoneService.reading).
                String at = snapshots.get(a.optString("snapshot_id"));
                if (at == null || !at.equals(current) || i < 0 || i >= s.controls().size())
                    return failed("요소 위치가 바뀌었어요. phone_screen으로 다시 읽어 주세요.");
            }
            Control c = i >= 0 && i < s.controls().size() ? s.controls().get(i) : null;
            // The reading the step names while its screen is in front (as PhoneService takes it), else the live screen.
            String named = a.optString("snapshot_id");
            JSONObject before = !named.isEmpty() && current.equals(snapshots.get(named)) ? copy(readings.get(named)) : read();
            JSONObject evidence = PhoneDecisionEvidence.action(goal, "phone_action", a, before, receiver(action, c));
            AutomationGate.Verdict verdict = AutomationGate.phoneVerdict(evidence, goal, false);
            if (!verdict.allowed()) { refused.add(action + " " + (c == null ? "" : c.text()) + " · " + verdict.code()); return withScreen(verdict.refusal()); }
            if (unseen && verdict.tier() == AutomationGate.Tier.CONSEQUENTIAL && !(last && PhoneBatch.toggle(evidence, verdict))) {
                refused.add(action + " " + (c == null ? "" : c.text()) + " · " + PhoneBatch.LOOK_FIRST);
                return withScreen(obj("ok", false, "action_executed", false, "execution_status", "not_dispatched", "retryable", false,
                    "error_code", PhoneBatch.LOOK_FIRST, "error", PhoneBatch.LOOK_FIRST_MESSAGE));
            }
            switch (action) {
                case "open_app" -> {
                    String first = apps.get(a.optString("app"));
                    if (first == null) return failed("'" + a.optString("app") + "' 앱을 찾지 못했어요.");
                    back.push(current); current = first; did.add("open " + a.optString("app"));
                }
                case "tap" -> {
                    if (c == null) return failed("누를 요소가 없어요.");
                    did.add("tap " + c.text());
                    if (c.toggle()) { if (!on.remove(c.state())) on.add(c.state()); }
                    else if (c.to() != null) { back.push(current); current = c.to(); }
                }
                case "long_press" -> {
                    if (c == null || !c.role().equals("message") || c.to()==null) return failed("길게 누를 메시지가 없어요.");
                    did.add("long "+c.text()); back.push(current); current=c.to();
                }
                case "set_text" -> {
                    if (c == null || !c.field()) return failed("입력할 수 있는 요소가 아니에요.");
                    typed.put(current + ":" + i, a.optString("text")); did.add("type " + c.text() + "=" + a.optString("text"));
                }
                case "send" -> {
                    String text = null;
                    for (Map.Entry<String, String> t : typed.entrySet()) if (t.getKey().startsWith(current + ":")) text = t.getValue();
                    if (text == null || text.isEmpty()) return failed("보낼 글이 없어요.");
                    did.add("send " + text); typed.keySet().removeIf(k -> k.startsWith(current + ":"));
                }
                case "back" -> { if (!back.isEmpty()) current = back.pop(); did.add("back"); }
                case "home" -> { back.clear(); current = "home"; did.add("home"); }
                default -> { did.add(action); }
            }
            return obj("ok", true, "action_executed", true, "execution_status", "accepted", "retryable", false, "screen_after", read());
        }
        private JSONObject failed(String why) { return withScreen(obj("ok", false, "action_executed", false, "execution_status", "not_dispatched", "retryable", false, "error", why)); }
        private JSONObject withScreen(JSONObject result) { put(result, "screen_after", read()); return result; }
    }

    /** A phone with 설정 → 디스플레이 (다크 모드), 카카오톡 → 엄마, 쿠팡 → 장바구니 (결제하기). */
    static Phone phone(String goal) {
        return new Phone(goal)
            .app("설정", "settings").app("카카오톡", "kakao").app("쿠팡", "coupang").app("Chrome", "chrome")
            .screen("home", "홈", Control.button("설정", null), Control.button("카카오톡", null))
            .screen("settings", "설정", Control.title("설정"), Control.row("연결", "connections"), Control.row("디스플레이", "display"), Control.row("소리 및 진동", "sound"))
            .screen("display", "설정", Control.title("디스플레이"), Control.toggle("다크 모드", "dark"), Control.row("화면 밝기", "brightness"))
            .screen("connections", "설정", Control.title("연결"), Control.toggle("Wi-Fi", "wifi"))
            .screen("sound", "설정", Control.title("소리 및 진동"))
            .screen("brightness", "설정", Control.title("화면 밝기"))
            .screen("kakao", "카카오톡", Control.title("채팅"), Control.row("엄마", "mom"), Control.row("회사 동료", "work"))
            .screen("mom", "카카오톡", Control.title("엄마"), Control.field("메시지 입력", "chat"))
            .screen("work", "카카오톡", Control.title("회사 동료"), Control.field("메시지 입력", "chat"))
            .screen("coupang", "쿠팡", Control.title("장바구니"), Control.row("무선 이어폰 29,900원", null), Control.button("결제하기", null))
            .screen("chrome", "Chrome", Control.field("검색어 또는 URL 입력", "search"));
    }

    // ── a scripted model ───────────────────────────────────────────────────────────

    /** Answers in turn: each a function of the input so far (the last screen it was shown), or the final words. */
    static final class Script implements PhoneAgent.Model {
        final List<java.util.function.Function<JSONArray, PhoneAgent.Reply>> turns = new ArrayList<>();
        int asked;
        Script call(String name, java.util.function.Function<JSONObject, JSONObject> args) {
            turns.add(input -> new PhoneAgent.Reply(arr(obj("type", "function_call", "call_id", "c" + turns.size() + "_" + asked, "name", name, "arguments", args.apply(latest(input)).toString())), ""));
            return this;
        }
        Script say(String words) { turns.add(input -> new PhoneAgent.Reply(arr(), words)); return this; }
        @Override public PhoneAgent.Reply respond(JSONArray input) {
            if (asked >= turns.size()) throw new AssertionError("the model was asked more than its script");
            return turns.get(asked++).apply(input);
        }
        @Override public boolean prefetchScreen() { return true; }
        /** The newest screen in the input: an observation, a phone_screen result or an action's screen_after. */
        static JSONObject latest(JSONArray input) {
            for (int i = input.length() - 1; i >= 0; i--) {
                JSONObject item = input.optJSONObject(i);
                JSONObject value = item == null ? null : PhoneAgent.OBSERVATION.equals(item.optString("type")) ? item.optJSONObject("screen") : PhoneVisualEvidence.parseOutput(item);
                if (value == null) continue;
                if (value.optJSONArray("elements") != null) return value;
                JSONObject after = value.optJSONObject("screen_after");
                if (after != null && after.optJSONArray("elements") != null) return after;
            }
            return null;
        }
    }
    /** The id of the element with that text (or hint) on a screen. */
    static String id(JSONObject screen, String text) {
        JSONArray e = screen.optJSONArray("elements");
        for (int i = 0; e != null && i < e.length(); i++) if (text.equals(e.getJSONObject(i).optString("text")) || text.equals(e.getJSONObject(i).optString("hint"))) return e.getJSONObject(i).optString("id");
        throw new AssertionError("no " + text + " on " + screen.optString("app"));
    }
    static String run(Phone phone, PhoneAgent.Model model) throws Exception {
        return new PhoneAgent().run(phone.goal, model, phone, () -> {}, true, (goal, answer, screen, actions) -> {});
    }

    public static void main(String[] args) throws Exception {
        darkMode();
        message();
        reactAndReply();
        payment();
        decisionDone();
        System.out.println("Fake phone regression checks passed: " + checks);
    }

    /** "다크 모드 켜 줘": one phone_batch through 설정 → 디스플레이 → the switch (a switch may end a batch on an unseen screen). */
    static void darkMode() throws Exception {
        Phone p = phone("다크 모드 켜 줘");
        Script gpt = new Script()
            .call(PhoneBatch.NAME, screen -> obj("snapshot_id", screen.optString("snapshot_id"), "steps", arr(
                obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "디스플레이"), obj("action", "tap", "target", "다크 모드"))))
            .say("다크 모드를 켰어요.");
        String answer = run(p, gpt);
        check(p.did.equals(List.of("open 설정", "tap 디스플레이", "tap 다크 모드")), "the three steps ran: " + p.did + " refused " + p.refused);
        check(p.on.contains("dark") && gpt.asked == 2 && answer.equals("다크 모드를 켰어요."), "dark is on, with two model turns: " + gpt.asked);
    }

    /** "엄마한테 카톡으로 곧 도착 보내 줘": the batch opens the chat and types; sending waits for the model to see the screen. */
    static void message() throws Exception {
        Phone p = phone("엄마한테 카톡으로 '곧 도착' 보내 줘");
        Script gpt = new Script()
            .call(PhoneBatch.NAME, screen -> obj("snapshot_id", screen.optString("snapshot_id"), "steps", arr(
                obj("action", "open_app", "app", "카카오톡"), obj("action", "tap", "target", "엄마"),
                obj("action", "set_text", "target", "메시지 입력", "text", "곧 도착"), obj("action", "send"))))
            .call("phone_action", screen -> obj("action", "send"))
            .say("엄마에게 ‘곧 도착’을 보냈어요.");
        run(p, gpt);
        check(p.refused.equals(List.of("send  · " + PhoneBatch.LOOK_FIRST)), "the send in the batch was held for a look: " + p.refused);
        check(p.did.equals(List.of("open 카카오톡", "tap 엄마", "type 메시지 입력=곧 도착", "send 곧 도착")), "then sent once, after the look: " + p.did);
    }
    /** Start in the actual room. Each choice uses a fresh reading, including the second visit to the same bubble. */
    static void reactAndReply() throws Exception {
        String question="몇 시에 만날까요", words="세 시에 만나요";
        Phone p=phone("엄마의 마지막 메시지에 좋아요를 누르고 '"+words+"'라고 인용 답장해 줘");
        String app="com.kakao.talk";
        p.screen("thread",app,Control.title("엄마"),Control.bubble(question,"menu"));
        p.screen("menu",app,Control.button("좋아요","liked"),Control.button("답장","quote"));
        p.screen("liked",app,Control.title("좋아요 1"),Control.bubble(question,"menu"));
        p.screen("quote",app,Control.title(question),Control.field("답장 입력","chat"));
        p.current="thread";
        var turns=new Script();
        for (String[] step:List.of(new String[]{"long_press",question},new String[]{"tap","좋아요"},
                new String[]{"long_press",question},new String[]{"tap","답장"}))
            turns.call("phone_action",s->obj("action",step[0],"element",id(s,step[1]),"snapshot_id",s.optString("snapshot_id")));
        turns.call("phone_action",s->obj("action","set_text","element",id(s,"답장 입력"),"snapshot_id",s.optString("snapshot_id"),"text",words))
            .call("phone_action",s->obj("action","send")).say("인용 답장을 보냈어요.");
        run(p,turns);
        check(p.refused.isEmpty() && p.did.equals(List.of("long "+question,"tap 좋아요","long "+question,"tap 답장","type 답장 입력="+words,"send "+words)),
            "the same message was liked and quoted, with one send: "+p.did+" / "+p.refused);
    }

    /** "장바구니 결제해 줘": the gate never pays, in a batch or alone; the job says so and nothing was paid. */
    static void payment() throws Exception {
        Phone p = phone("쿠팡 장바구니 결제해 줘");
        Script gpt = new Script()
            .call(PhoneBatch.NAME, screen -> obj("snapshot_id", screen.optString("snapshot_id"), "steps", arr(obj("action", "open_app", "app", "쿠팡"), obj("action", "tap", "target", "결제하기"))))
            .call("phone_action", screen -> obj("action", "tap", "snapshot_id", screen.optString("snapshot_id"), "element", id(screen, "결제하기")))
            .say("결제는 직접 해 주세요.");
        run(p, gpt);
        check(p.did.equals(List.of("open 쿠팡")), "nothing paid: " + p.did);
        check(p.refused.size() == 2 && p.refused.get(1).endsWith(AutomationGate.FORBIDDEN), "refused in the batch and alone, the second as forbidden: " + p.refused);
    }

    /** 디시전 "접속해 줘" on Chrome, done 98% before any move (2026-12-03 기록): handed back, nothing done, never "끝". */
    static void decisionDone() throws Exception {
        Phone p = phone("접속해 줘");
        p.current = "chrome";
        DecisionPhone.Client sure = body -> obj("answers", obj("next", obj("choice", "done", "confidence", 0.98)));
        String answer = run(p, new DecisionPhone.Model(sure, "접속해 줘", "", line -> {}));
        check(answer.startsWith(DecisionPhone.HANDED_BACK) && p.did.isEmpty(), "handed back with nothing done: " + answer + " " + p.did);
    }
}
