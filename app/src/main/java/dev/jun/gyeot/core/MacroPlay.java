package dev.jun.gyeot.core;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * A macro's steps done again (MacroRunner's loop, in plain Java so 폰월드 (tools/PhoneWorld) can run it on its fake phones with a
 * fake clock): each step's control looked for on the screen until it shows and holds still (Macros.find), a recorded scroll
 * only when the control is not there yet, Enter once after typing, the app opened afresh once when it came up where it was
 * left, and a stop that says which step, what was not found and why. The phone, the clock, the asks and the AI repair are the
 * caller's (MacroRunner on the device): every step still goes through PhoneService and its gate there.
 */
public final class MacroPlay {
    private MacroPlay() {}

    /** The phone as a run sees it, on the run's clock (MacroRunner's is real time scaled by its pace). */
    public interface Phone {
        /** A reading with each element's vid, cls and idx (PhoneService.macroScreen). */
        JSONObject read() throws Exception;
        /** One phone_action under the gate, with goal as the user's words. */
        JSONObject act(JSONObject args, String goal) throws Exception;
        boolean locked();
        /** Throws when the run was stopped. */
        void check() throws Exception;
        void sleep(long ms) throws InterruptedException;
        long now();
    }
    /** What the run tells and asks its caller. */
    public interface Hooks {
        /** Step i begins. */
        default void step(int i, Macros.Step step) {}
        /** A line for the phone log. */
        default void log(String line) {}
        /** Whether the user lets step i do what (a send in a run nobody watches): false for no or no answer. */
        default boolean ask(int i, String what) throws Exception { return false; }
        /** Step i's control is gone: done once by the phone agent (null: no AI to ask). */
        default Repair repair(int i, Macros.Step step) throws Exception { return null; }
        /** The repair used this control: the macro keeps it. */
        default void repaired(int i, Macros.Target target) {}
        /** A step mended with moves before it (Macros.rerouted): kept so the next run goes that way with no AI. */
        default void rerouted(int i, java.util.List<Macros.Step> before, Macros.Target target) { if (target != null) repaired(i, target); }
        /** The phone's map (그물), for a way back to a control the app came up away from; null for none. */
        default PhoneNet net() { return null; }
    }
    /**
     * What the phone agent made of a gone step: whether it did it, on which control (null when not known), and why not; before:
     * the moves it made on the way to the step's control (another page first), as steps, empty when none.
     */
    public record Repair(boolean done, Macros.Target target, String why, java.util.List<Macros.Step> before) {
        public Repair(boolean done, Macros.Target target, String why) { this(done, target, why, java.util.List.of()); }
        public Repair { before = before == null ? java.util.List.of() : java.util.List.copyOf(before); }
    }

    /**
     * Why a run stopped where it did: before a step the user does themselves (waiting), or not done (else). missing: the step's
     * app was in front and its control was not there (the one a repair can mend, the one a voice route hands over).
     */
    public static final class Stop extends Exception {
        public final boolean waiting, missing;
        public Stop(boolean waiting, String why, boolean missing) { super(why); this.waiting = waiting; this.missing = missing; }
        Stop(String why) { this(false, why, false); }
    }

    /**
     * Each step of m from step from, at[0] the step at; throws Stop where it stops. words: the user's words that just asked for
     * it (a voice route: the gate reads them, and a step that does not match hands over at once), null for a run of its own.
     */
    public static void steps(Macros.Macro m, Phone p, Hooks h, boolean unattended, String words, int[] at, int from) throws Exception {
        String after = ""; Macros.Step scroll = null;
        boolean quick = words != null;
        // The values READ steps read this run, by slot.
        Map<String, String> read = new HashMap<>();
        for (int i = from; i < m.steps().size(); i++) {
            at[0] = i;
            Macros.Step step = m.steps().get(i);
            p.check();
            h.step(i, step);
            if (step.stop() || step.secret()) throw new Stop(true, Macros.line(m, i, Macros.stopped(step)), false);
            if (Macros.EXPLICIT_STEPS.equals(m.kind()) && !step.app().equals(p.read().optString("app")))
                throw new Stop(Macros.line(m, i, "매크로를 만든 앱이 앞에 없어 멈췄어요"));
            String goal = quick ? Macros.goal(m, i, words) : Macros.goal(m, i);
            switch (step.kind()) {
                // Looked for only when the next control is not on the screen yet (a fling is no fixed distance).
                case Macros.SCROLL -> {
                    if (!Macros.EXPLICIT_STEPS.equals(m.kind())) { scroll = step; continue; }
                    JSONObject result = p.act(Macros.action(step), goal);
                    if (!result.optBoolean("ok")) throw new Stop(Macros.line(m, i, result.optString("error", "스크롤을 실행하지 못했어요.")));
                    p.sleep(250);
                }
                case Macros.OPEN -> open(m, i, step, p, h, goal);
                case Macros.READ -> { read(m, i, step, p, h, read, goal); continue; }
                case Macros.TYPE -> {
                    String text = Macros.filled(step.text(), read);
                    if (text == null) throw new Stop(Macros.line(m, i, "앞 화면에서 읽을 값을 읽지 못해서 ‘" + Macros.what(step) + "’ 전에 멈췄어요"));
                    targeted(m, i, step.with(text, step.gap()), scroll, after, p, h, unattended, quick, goal);
                }
                case Macros.TAP, Macros.LONG -> targeted(m, i, step, scroll, after, p, h, unattended, quick, goal);
                default -> {
                    if (Macros.asks(step, Macros.SEND.equals(step.kind()) ? "보내기" : "", unattended) && !h.ask(i, Macros.what(step)))
                        throw new Stop(Macros.line(m, i, "‘" + Macros.what(step) + "’ 전에 답이 없어서 멈췄어요"));
                    JSONObject value = p.act(Macros.action(step), goal);
                    if (!value.optBoolean("ok")) throw new Stop(Macros.line(m, i, Macros.what(step) + " · " + value.optString("error", "되지 않았어요")));
                }
            }
            scroll = null; after = step.kind();
            h.log("  · " + (i + 1) + ". " + Macros.what(step));
        }
        at[0] = m.steps().size();
    }

    /**
     * A READ step: what its place shows now, into its slot (the screen may still be coming: looked at until the step's patience
     * runs out). Never the text it showed when learned: a place that shows nothing stops the run before anything is typed.
     */
    private static void read(Macros.Macro m, int i, Macros.Step step, Phone p, Hooks h, Map<String, String> read, String goal) throws Exception {
        long until = p.now() + Macros.patience(step);
        int scrolled = 0;
        while (true) {
            p.check();
            JSONObject screen = p.read();
            String now = screen.optBoolean("ok", true) && step.app().equals(screen.optString("app")) ? Macros.read(screen, step.target()) : "";
            if (!now.isEmpty()) {
                read.put(step.text(), now);
                h.log("  · " + (i + 1) + ". 값 읽음 · ‘" + Macros.cut(now, 24) + "’" + (now.equals(step.target().text()) ? "" : " (배울 때는 ‘" + Macros.cut(step.target().text(), 24) + "’)"));
                return;
            }
            if (p.now() > until) throw new Stop(Macros.line(m, i, "‘" + Macros.cut(step.target().label(), 20) + "’ 자리의 값을 화면에서 찾지 못했어요"));
            // Below the fold (a sideways screen shows fewer rows): down the screen's list, twice at most.
            String list = step.app().equals(screen.optString("app")) ? ScreenClear.list(screen) : null;
            if (scrolled < 2 && list != null && !list.isEmpty()) {
                scrolled++;
                p.act(obj("action", "scroll_down", "snapshot_id", screen.optString("snapshot_id"), "element", list), goal);
                continue;
            }
            p.sleep(300);
        }
    }
    private static void open(Macros.Macro m, int i, Macros.Step step, Phone p, Hooks h, String goal) throws Exception {
        JSONObject value = p.act(Macros.action(step), goal);
        if (!value.optBoolean("ok")) throw new Stop(Macros.line(m, i, AutomationGate.refused(value) ? value.optString("error") : Macros.missing(step) + " · " + value.optString("error", "")));
        long until = p.now() + 10_000;
        String seen = "";
        int backed = 0;
        while (p.now() < until) {
            p.check();
            JSONObject screen = p.read();
            if (screen.optBoolean("ok") && step.app().equals(screen.optString("app"))) return;
            // Android's permission dialog over the app as it opens: nothing granted, nothing refused; backed out of (twice at most).
            if (ScreenClear.permissionAsk(screen) && backed < 2) {
                backed++;
                if (p.act(obj("action", "back"), goal).optBoolean("ok")) h.log("  · 권한을 묻는 창은 허용하지 않고 닫음");
                continue;
            }
            seen = screen.optString("app_label", screen.optString("app"));
            p.sleep(400);
        }
        throw new Stop(Macros.line(m, i, Macros.missing(step) + (seen.isEmpty() ? "" : " · 지금 ‘" + seen + "’ 화면이에요")));
    }
    /** A control found where it is now, in that reading. */
    private record Found(JSONObject screen, Macros.Match match) {}
    private static void targeted(Macros.Macro m, int i, Macros.Step step, Macros.Step scroll, String after, Phone p, Hooks h, boolean unattended, boolean quick, String goal) throws Exception {
        long until = p.now() + Macros.patience(step);
        boolean asked = false;
        while (true) {
            Found found;
            try { found = locate(m, i, step, scroll, after, p, h, until, quick, goal); }
            catch (Stop gone) {
                // A voice route hands the step to its task's own agent instead of asking another AI to mend it.
                if (!gone.missing || quick) throw gone;
                // Its control is gone (an update moved or renamed it): the phone agent does this one step, once, and the macro
                // keeps the control it used, so the next run needs no AI again.
                Repair r = h.repair(i, step);
                if (r == null) throw gone;
                if (!r.done()) throw new Stop(gone.getMessage() + " · AI로 찾아봐도 없었어요");
                // The moves before it are kept only with the control they led to (without it the gone step would stay as it was).
                if (r.target() != null && !r.before().isEmpty()) h.rerouted(i, r.before(), r.target());
                else if (r.target() != null) h.repaired(i, r.target());
                h.log("  · " + (i + 1) + "단계를 AI가 찾아서 했어요" + (r.target() == null ? "" : " · ‘" + r.target().label() + "’로 고쳐 둠")
                    + (r.before().isEmpty() ? "" : " · 앞에 " + r.before().size() + "단계를 더함(" + Macros.what(r.before().get(0)) + (r.before().size() > 1 ? " …" : "") + ")"));
                return;
            }
            String label = label(found);
            // A switch the step turns on (or off) that is on (off) already is left as it is: tapping it would undo the task.
            String want = step.target() == null ? "" : step.target().state();
            if (!want.isEmpty() && Macros.TAP.equals(step.kind()) && want.equals(SwitchState.of(found.screen, found.match.id()))) {
                h.log("  · " + (i + 1) + ". ‘" + label + "’ 이미 " + (SwitchState.ON.equals(want) ? "켜져" : "꺼져") + " 있어서 그대로 둠");
                return;
            }
            if (!asked && Macros.asks(step, label, unattended)) {
                if (!h.ask(i, "‘" + label + "’ 누르기")) throw new Stop(Macros.line(m, i, "‘" + label + "’ 누르기 전에 답이 없어서 멈췄어요"));
                asked = true;
            }
            JSONObject args = Macros.action(step);
            put(args, "element", found.match.id()); put(args, "snapshot_id", found.screen.optString("snapshot_id"));
            JSONObject value = p.act(args, goal);
            if (value.optBoolean("ok")) return;
            if (AutomationGate.refused(value)) throw new Stop(Macros.line(m, i, value.optString("error")));
            // Known not to have run (the screen moved between the reading and the tap): found again and tried again. A step that
            // may have run is never done twice.
            boolean notRun = "not_dispatched".equals(value.optString("execution_status")) || Boolean.FALSE.equals(value.opt("action_executed"));
            if (!notRun || p.now() > until) throw new Stop(Macros.line(m, i, Macros.what(step) + " · " + value.optString("error", "되지 않았어요")));
        }
    }
    /**
     * The step's control on the screen, once it shows and holds still (found twice in the same place), before until. When it
     * is not there and the screen is still: a scroll recorded before it scrolls that way until it shows or the list ends;
     * after typing, Enter is pressed once (a search the keyboard's key ran); right after an app opened, the app is opened once
     * more from its first screen (it came up where it was left; on its first screen already, nothing is lost). Otherwise the
     * run stops, saying what was not found and what shows. Before any of that, an app's notice over the screen (a new version,
     * today's event) is closed with the button that only closes it (ScreenClear.closer, never the same one twice on the same
     * screen); and last, the list is looked through for a row below the fold: down to its end, then up to its top
     * (ScreenClear.list). quick (a voice route): never that fresh start (it would end the navigation the map shows), and once
     * the step's app holds still with nothing left to try, it stops there at once.
     */
    private static Found locate(Macros.Macro m, int i, Macros.Step step, Macros.Step scroll, String after, Phone p, Hooks h, long until, boolean quick, String goal) throws Exception {
        int[] held = null; String still = ""; boolean scrollEnd = scroll == null, entered = !Macros.TYPE.equals(after), restarted = quick || !Macros.OPEN.equals(after);
        long since = p.now(); String other = "", error = ""; int calmFor = 0, hunt = 1, netMoves = 0;
        Set<String> closed = new HashSet<>(), been = new HashSet<>();
        PhoneNet net = h.net(); String wanted = step.target() == null ? "" : step.target().label();
        while (p.now() < until) {
            p.check();
            JSONObject screen = p.read();
            if (!screen.optBoolean("ok")) {
                error = screen.optString("error");
                if (p.locked()) throw new Stop(Macros.line(m, i, "폰이 잠겼어요 · 잠금을 풀고 다시 실행해 주세요"));
                held = null; p.sleep(400); continue;
            }
            String app = screen.optString("app");
            // Android's permission dialog over the app: nothing granted, nothing refused; backed out of, once per screen.
            if (ScreenClear.permissionAsk(screen) && closed.add(signature(screen) + "#permission")) {
                if (p.act(obj("action", "back"), goal).optBoolean("ok")) h.log("  · 권한을 묻는 창은 허용하지 않고 닫음");
                held = null; still = ""; calmFor = 0; continue;
            }
            if (!step.app().isEmpty() && !step.app().equals(app)) {
                other = screen.optString("app_label", app); held = null;
                p.sleep(400); continue;
            }
            other = "";
            Macros.Match match = Macros.find(step.target(), screen.optJSONArray("elements"), Macros.size(screen));
            if (match != null) {
                if (held != null && Arrays.equals(held, match.box())) return new Found(screen, match);
                held = match.box(); p.sleep(250); continue;
            }
            held = null;
            String sign = signature(screen); boolean calm = sign.equals(still); still = sign;
            calmFor = calm ? calmFor + 1 : 0;
            if (calm) {
                // An app's notice over the screen: closed with its closing button, once per screen and button.
                String closer = ScreenClear.closer(screen);
                if (closer != null && closed.add(sign + "#" + closer)) {
                    String what = ScreenClear.label(screen, closer);
                    JSONObject value = p.act(obj("action", "tap", "element", closer, "snapshot_id", screen.optString("snapshot_id")), goal);
                    if (value.optBoolean("ok")) h.log("  · 앱의 알림 창을 ‘" + what + "’으로 닫음");
                    still = ""; calmFor = 0; continue;
                }
                if (!scrollEnd) {
                    Macros.Match list = scroll.target() == null ? null : Macros.find(scroll.target(), screen.optJSONArray("elements"), Macros.size(screen));
                    JSONObject args = Macros.action(scroll);
                    if (list != null) { put(args, "element", list.id()); put(args, "snapshot_id", screen.optString("snapshot_id")); }
                    JSONObject value = p.act(args, goal);
                    if (!value.optBoolean("ok")) scrollEnd = true;
                    // Scrolled and nothing new came: the list's end.
                    JSONObject next = p.read();
                    if (!next.optBoolean("ok") || signature(next).equals(sign)) scrollEnd = true;
                    still = ""; continue;
                }
                if (!entered) { entered = true; p.act(obj("action", "press_enter"), goal); still = ""; calmFor = 0; continue; }
                // The map's way back to where the control was seen, right after the app opened (it came up on another tab, room
                // or player): before opening it afresh, and in a voice route too (going back ends no navigation the way a fresh
                // start does). Further on, a control not there means another screen than recorded: never gone elsewhere for it.
                if (net != null && Macros.OPEN.equals(after) && !wanted.isBlank() && netMoves < PhoneNet.MOVES && been.add(sign)) {
                    JSONObject way = net.next(screen, wanted);
                    if (way != null) {
                        netMoves++; put(way, PhoneBatch.UNSEEN, true);
                        String what = PhoneNet.said(way, screen);
                        JSONObject value = p.act(way, goal);
                        if (value.optBoolean("ok")) h.log("  · 그물: " + what + "(으)로 ‘" + wanted + "’ 있던 화면으로");
                        else netMoves = PhoneNet.MOVES;
                        still = ""; calmFor = 0; continue;
                    }
                }
                if (!restarted && p.now() - since > 2500) {
                    restarted = true;
                    JSONObject fresh = Macros.action(Macros.Step.open(step.app(), "", 0)); put(fresh, "fresh", true);
                    p.act(fresh, goal); still = ""; continue;
                }
                // The row may sit below the fold (a list that grew): looked for down to the list's end, then up to its top.
                String list = hunt == 0 || !restarted ? null : ScreenClear.list(screen);
                if (list != null) {
                    JSONObject value = p.act(obj("action", hunt > 0 ? "scroll_down" : "scroll_up", "element", list, "snapshot_id", screen.optString("snapshot_id")), goal);
                    JSONObject next = p.read();
                    if (!value.optBoolean("ok") || !next.optBoolean("ok") || signature(next).equals(sign)) hunt = hunt > 0 ? -1 : 0;
                    still = ""; calmFor = 0; continue;
                }
                if (restarted) hunt = 0;
                // Held still twice over with nothing left to try: the task's agent takes it from this screen.
                if (quick && calmFor >= 2) throw new Stop(false, Macros.line(m, i, Macros.missing(step) + " · 화면이 달라요"), true);
            }
            p.sleep(400);
        }
        String why = !other.isEmpty() ? "지금 ‘" + other + "’ 화면이에요" : !error.isEmpty() ? error : "화면이 바뀌었어요";
        throw new Stop(false, Macros.line(m, i, Macros.missing(step) + " · " + why), other.isEmpty() && error.isEmpty());
    }
    /** The words a reading's element shows (for the gate's kind and the ask), else "". */
    private static String label(Found found) {
        JSONArray all = found.screen.optJSONArray("elements");
        for (int k = 0; all != null && k < all.length(); k++) {
            JSONObject e = all.optJSONObject(k);
            if (e != null && found.match.id().equals(e.optString("id"))) { String t = e.optString("text"); return t.isEmpty() || e.optString("flags").contains("edit") ? e.optString("desc") : t; }
        }
        return "";
    }
    /** What a reading shows, to tell a screen that moved from one that holds still. */
    public static String signature(JSONObject screen) {
        StringBuilder out = new StringBuilder(screen.optString("app"));
        JSONArray all = screen.optJSONArray("elements");
        for (int k = 0; all != null && k < all.length(); k++) { JSONObject e = all.optJSONObject(k); if (e != null) out.append('|').append(e.optString("text")).append(e.optString("desc")).append(e.optJSONArray("bounds")); }
        return out.toString();
    }
}
