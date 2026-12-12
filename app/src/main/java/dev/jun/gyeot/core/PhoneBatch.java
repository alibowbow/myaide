package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * phone_batch: several phone_action steps in one model call, so a run through menus costs one model turn instead of one per
 * tap. It only chains steps: each one goes through the same guarded executor as a single phone_action (the local gate, target
 * rebinding, the repeat guard, the observation after it), and the batch stops at the first step that did not run or failed.
 *
 * A step names its control by element id (on the screen the model saw) or by its visible label (target), which may be on a
 * screen the model has not seen yet: the step waits up to TARGET_WAIT_MS for exactly one element with that label; still not
 * there, an app's notice over the screen is closed with its closing button and a list is looked through (ScreenClear), each
 * move reported under the step's "cleared". Coordinates
 * belong to the seen screen, so only the first step may use them. Every step after the first, and a first step whose label
 * only showed on a newer screen, is marked unseen: the executor runs it only when the local gate finds it routine (moving
 * around, scrolling, typing into a field, a search) or, as the batch's last step, a switch. Anything else consequential (a
 * send, a post, a submit, a call, another button) is not dispatched and the batch returns the screen, so the model looks first.
 */
public final class PhoneBatch {
    private PhoneBatch() {}
    public static final String NAME = "phone_batch";
    public static final long TARGET_WAIT_MS = 3000, TARGET_POLL_MS = 250;
    /** How far down a label is looked for in a list before turning back (an endless feed has no end): a search's reach, not a cap on the run. */
    public static final int HUNT_SCROLLS = 12;
    /** Executor flags set here, never by a model: the step's screen was not seen by the model; the step is the batch's last. */
    public static final String UNSEEN = "batch_unseen", LAST = "batch_last";
    /** The executor's refusal of a consequential step on a screen the model has not seen: not run, not an error. */
    public static final String LOOK_FIRST = "batch_look_first";
    public static final String LOOK_FIRST_MESSAGE = "처음 보는 화면의 이 단계는 묶음으로 실행하지 않았어요. 화면을 보고 phone_action으로 직접 하세요.";
    /** Keys a step may carry: phone_action's arguments, target instead of element, and no snapshot (the batch has one). */
    private static final Set<String> STEP_KEYS = Set.of("action", "element", "target", "text", "app", "url", "seconds", "until_change", "x", "y", "end_x", "end_y", "state");
    private static final Set<String> COORDINATES = Set.of("x", "y", "end_x", "end_y");

    @FunctionalInterface public interface Sleeper { void sleep(long millis) throws InterruptedException; }

    public static final String DESCRIPTION = "Run several phone_action steps in order in one call, through screens you have not seen yet; every step "
        + "passes the same local checks as phone_action. Use it for a known path (open an app, then tap a menu, then a tab, then type into a "
        + "search box). Name a control by element (an id from snapshot_id's screen) or by target, its exact visible text or description "
        + "(e.g. 디스플레이): a step waits up to 3 seconds for exactly one element with that label to appear, then closes an app's update or event notice over "
        + "it and scrolls the list to find it (listed under the step's cleared). For a tap on a switch give state, on or off: a switch already so is left as it is (the step says already). Only the first step may use x/y "
        + "coordinates or swipe. Steps after the first may move around, scroll, type and search; sending, posting, calling, confirming or "
        + "pressing other buttons there stops the batch without running, except a switch as the last step: look at the returned screen and "
        + "do it with phone_action. The batch stops at the first step that did not run or failed. The result lists each step and has "
        + "screen_after, the screen where it stopped: verify it before going on, and never repeat a step that ran.";

    /** The steps of a batch call, checked before anything runs. */
    public static List<JSONObject> steps(JSONObject args) {
        JSONArray raw = args == null ? null : args.optJSONArray("steps");
        if (raw == null || raw.length() == 0) throw new IllegalArgumentException("phone_batch에는 steps가 필요해요.");
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < raw.length(); i++) {
            JSONObject given = raw.optJSONObject(i);
            if (given == null) throw new IllegalArgumentException((i + 1) + "단계가 올바르지 않아요.");
            JSONObject step = PhoneTools.arguments(given);
            java.util.Iterator<String> keys = given.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!STEP_KEYS.contains(key)) throw new IllegalArgumentException((i + 1) + "단계에 쓸 수 없는 값(" + key + ")이 있어요.");
            }
            String action = step.optString("action"), target = step.optString("target").strip(), element = step.optString("element");
            boolean named = !target.isEmpty() || !element.isEmpty(), point = step.has("x") || step.has("y");
            if (!PhoneTools.ACTIONS.contains(action)) throw new IllegalArgumentException((i + 1) + "단계의 동작을 알 수 없어요.");
            if (!target.isEmpty() && !element.isEmpty()) throw new IllegalArgumentException((i + 1) + "단계는 element와 target 중 하나만 써 주세요.");
            if (i > 0) for (String key : COORDINATES) if (step.has(key)) throw new IllegalArgumentException("좌표는 첫 단계에서만 쓸 수 있어요. 다음 화면의 요소는 target으로 지정해 주세요.");
            if (Set.of("tap", "long_press").contains(action) && !named && !(step.has("x") && step.has("y")))
                throw new IllegalArgumentException((i + 1) + "단계에 누를 요소(target 또는 element)가 필요해요.");
            if ("set_text".equals(action) && !named) throw new IllegalArgumentException((i + 1) + "단계에 입력칸(target 또는 element)이 필요해요.");
            if ("swipe".equals(action) && !(step.has("x") && step.has("y") && step.has("end_x") && step.has("end_y")))
                throw new IllegalArgumentException("swipe는 첫 단계에서 좌표로만 쓸 수 있어요.");
            if ("open_app".equals(action) && step.optString("app").isBlank()) throw new IllegalArgumentException((i + 1) + "단계에 열 앱이 필요해요.");
            if ("open_url".equals(action) && step.optString("url").isBlank()) throw new IllegalArgumentException((i + 1) + "단계에 열 주소가 필요해요.");
            if (named && point) throw new IllegalArgumentException((i + 1) + "단계는 요소와 좌표 중 하나만 써 주세요.");
            if (step.has("state")) {
                String state = SwitchState.given(step.opt("state"));
                if (state.isEmpty() || !"tap".equals(action) || !named) throw new IllegalArgumentException((i + 1) + "단계의 state는 스위치를 누르는 tap에 on 또는 off로만 써 주세요.");
                put(step, "state", state);
            }
            if (!target.isEmpty()) put(step, "target", target);
            out.add(step);
        }
        return out;
    }

    /**
     * Whether a consequential step is a plain tap on a switch or check box (or on a row whose tap flips one), which the gate
     * judged no send, post, submit, call or confirmation: the one consequential step a batch may end with on an unseen screen.
     */
    public static boolean toggle(JSONObject evidence, AutomationGate.Verdict verdict) {
        JSONObject target = evidence == null ? null : evidence.optJSONObject("target");
        if (target == null || verdict == null || verdict.kind() != AutomationGate.Kind.OTHER || !"tap".equals(evidence.optString("action"))) return false;
        if (target.optBoolean("missing") || target.optBoolean("password") || target.optBoolean("editable")) return false;
        return target.optBoolean("checkable") || Set.of("switch", "check").contains(target.optString("role"));
    }

    /** The element a step's label names on one screen: its id, or why there is none to take. */
    public record Match(String id, boolean ambiguous) {
        static final Match NONE = new Match(null, false), AMBIGUOUS = new Match(null, true);
    }
    /**
     * The one element whose text or description is the label (ignoring case, spaces and marks), or a field whose hint is; failing
     * that, the one element whose words contain it. Several that are one control (a row and the text inside it) count once;
     * several separate ones are ambiguous, so nothing is guessed.
     */
    public static Match find(String label, JSONObject screen) {
        String want = squash(label);
        JSONArray elements = screen == null ? null : screen.optJSONArray("elements");
        if (want.isEmpty() || elements == null) return Match.NONE;
        List<JSONObject> exact = new ArrayList<>(), partial = new ArrayList<>();
        for (int i = 0; i < elements.length(); i++) {
            JSONObject e = elements.optJSONObject(i);
            if (e == null || e.optString("id").isEmpty()) continue;
            String text = squash(e.optString("text")), desc = squash(e.optString("desc"));
            boolean field = e.optString("flags").contains("edit");
            if (text.equals(want) || desc.equals(want) || field && squash(e.optString("hint")).equals(want)) exact.add(e);
            else if (want.length() >= 2 && (text.contains(want) || desc.contains(want))) partial.add(e);
        }
        return one(exact.isEmpty() ? partial : exact, elements);
    }
    /**
     * Whether e is pressed by a tap: it acts itself, or (on a real phone) its words are a plain text inside a pressable box
     * that is not a list or a whole page (a tab, a row).
     */
    private static boolean pressed(JSONObject e, JSONArray elements) {
        if (acts(e)) return true;
        JSONArray all = elements;
        long page = 0;
        for (int i = 0; all != null && i < all.length(); i++) { JSONObject o = all.optJSONObject(i); if (o != null) page = Math.max(page, area(o)); }
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null || o == e) continue;
            String flags = o.optString("flags");
            if (!(flags.contains("click") || flags.contains("long")) || flags.contains("scroll") || "list".equals(o.optString("role"))) continue;
            if (area(o) * 5 > page * 2) continue;
            if (inside(e, o)) return true;
        }
        return false;
    }
    private static Match one(List<JSONObject> found, JSONArray elements) {
        if (found.isEmpty()) return Match.NONE;
        if (found.size() == 1) return new Match(found.get(0).optString("id"), false);
        // One control shown by several nodes: every match lies inside the largest one. Take the one that acts, else the innermost.
        JSONObject outer = found.get(0);
        for (JSONObject e : found) if (area(e) > area(outer)) outer = e;
        boolean apart = false;
        for (JSONObject e : found) if (!inside(e, outer)) apart = true;
        if (apart) {
            // Separate ones: a page's title and its tab of the same name (카카오톡's 채팅) is one control to press, the tab.
            // Several that can be pressed are ambiguous still.
            List<JSONObject> pressable = new ArrayList<>();
            for (JSONObject e : found) if (pressed(e, elements)) pressable.add(e);
            return pressable.size() == 1 ? new Match(pressable.get(0).optString("id"), false) : Match.AMBIGUOUS;
        }
        List<JSONObject> acting = new ArrayList<>();
        for (JSONObject e : found) if (acts(e)) acting.add(e);
        if (acting.size() == 1) return new Match(acting.get(0).optString("id"), false);
        JSONObject inner = found.get(0);
        for (JSONObject e : found) if (area(e) < area(inner)) inner = e;
        return new Match(inner.optString("id"), false);
    }
    private static boolean acts(JSONObject e) {
        String flags = e.optString("flags");
        return flags.contains("click") || flags.contains("edit") || flags.contains("long") || Set.of("button", "switch", "check", "input", "tab").contains(e.optString("role"));
    }
    private static long area(JSONObject e) {
        JSONArray b = e.optJSONArray("bounds");
        return b == null || b.length() != 4 ? 0 : (long) Math.max(0, b.optInt(2) - b.optInt(0)) * Math.max(0, b.optInt(3) - b.optInt(1));
    }
    private static boolean inside(JSONObject e, JSONObject outer) {
        JSONArray b = e.optJSONArray("bounds"), o = outer.optJSONArray("bounds");
        if (b == null || o == null || b.length() != 4 || o.length() != 4) return e == outer;
        return b.optInt(0) >= o.optInt(0) && b.optInt(1) >= o.optInt(1) && b.optInt(2) <= o.optInt(2) && b.optInt(3) <= o.optInt(3);
    }
    static String squash(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·•…]+", "");
    }
    private static boolean valid(JSONObject screen) {
        return screen != null && screen.optBoolean("ok") && !screen.optString("snapshot_id").isBlank() && screen.optJSONArray("elements") != null;
    }

    /**
     * Runs a batch. seen is the screen the model last saw (its snapshot_id names element ids); tools is the run's guarded tool
     * executor, called with phone_action for each step and phone_screen (text only) while a label is awaited.
     */
    public static JSONObject run(JSONObject args, JSONObject seen, PhoneAgent.Tools tools, Runnable guard, Sleeper sleeper) throws Exception {
        return run(args, seen, tools, guard, sleeper, null);
    }
    /**
     * As above, with the phone's map (그물, PhoneNet; null for none): a label still not there after the wait and a notice closed
     * is first gone back to by the way the map knows (the app came up on another tab, room or player), before the list here is
     * looked through. Those moves are the app's own, each judged by the gate as a step on an unseen screen (routine only).
     */
    public static JSONObject run(JSONObject args, JSONObject seen, PhoneAgent.Tools tools, Runnable guard, Sleeper sleeper, PhoneNet net) throws Exception {
        List<JSONObject> steps;
        try { steps = steps(args); }
        catch (IllegalArgumentException invalid) {
            return obj("ok", false, "action_executed", false, "execution_status", "not_dispatched", "retryable", false, "error", invalid.getMessage());
        }
        String seenId = args.optString("snapshot_id");
        if (seenId.isBlank() && seen != null) seenId = seen.optString("snapshot_id");
        JSONObject current = valid(seen) ? seen : null, failed = null;
        JSONArray log = arr();
        int done = 0, stoppedAt = -1;
        // The map's ways are taken only right after the app opened (it came up on another tab, room or player): further on, a
        // label not there means this screen is not the one expected, and going elsewhere for it could reach another person's room.
        String lastRan = "";
        String reason = null, code = null;
        for (int i = 0; i < steps.size(); i++) {
            guard.run();
            JSONObject step = steps.get(i), call = copy(step);
            call.remove("target"); call.remove("state");
            String action = step.optString("action"), target = step.optString("target");
            boolean unseen = i > 0;
            JSONObject entry = obj("step", i + 1, "action", action);
            if (!target.isEmpty()) put(entry, "target", target);
            if (!step.optString("element").isEmpty()) put(entry, "element", step.optString("element"));
            if (!target.isEmpty()) {
                // A label: look on the newest screen, then on fresh readings while a new screen is still coming.
                JSONObject screen = current;
                Match match = valid(screen) ? find(target, screen) : Match.NONE;
                long waited = 0; int hunt = 1, scrolls = 0, netMoves = 0, backStayed = 0; boolean strangeBack = false, reopened = false;
                Set<String> closed = new HashSet<>(), been = new HashSet<>(); JSONArray cleared = arr();
                while (match.id() == null && !match.ambiguous()) {
                    // (Android's permission dialog over the app: no wait for it to go by itself)
                    if (waited >= TARGET_WAIT_MS || ScreenClear.permissionAsk(screen)) {
                        // Not there after the wait: an app's notice over it is closed (ScreenClear.closer, once per screen and
                        // button), else the list is looked through, down to its end and then up to its top (ScreenClear.list).
                        // These are the app's own moves on a screen it read, not the model's steps: judged by the gate as seen.
                        if (!valid(screen)) break;
                        String sign = MacroPlay.signature(screen), closer = ScreenClear.closer(screen), list = null;
                        JSONObject move = null, way = null;
                        been.add(sign);
                        if (ScreenClear.permissionAsk(screen) && closed.add(sign + "#permission")) {
                            // Android's permission dialog: nothing granted, nothing refused; back out of it (폰월드 5라운드).
                            move = obj("action", "back");
                            cleared.put("permission dialog backed out of (nothing granted)");
                        } else if (closer != null && closed.add(sign + "#" + closer)) {
                            move = obj("action", "tap", "element", closer, "snapshot_id", screen.optString("snapshot_id"));
                            cleared.put("closed ‘" + ScreenClear.label(screen, closer) + "’");
                        } else if (net != null && "open_app".equals(lastRan) && netMoves < PhoneNet.MOVES && (way = net.next(screen, target)) != null) {
                            // The map's way back to where the label was seen: one move, then the label is looked for again.
                            move = way; put(move, UNSEEN, true); netMoves++;
                            cleared.put("그물 " + PhoneNet.said(way, screen));
                        } else if (net != null && "open_app".equals(lastRan) && netMoves < PhoneNet.MOVES && net.strange(screen, target) && !ScreenClear.keepsWork(screen)) {
                            // A screen of the app that leads nowhere the map knows (it came up further in): back toward known ground.
                            way = obj("action", "back"); move = way; put(move, UNSEEN, true); netMoves++; strangeBack = true;
                            cleared.put("그물 뒤로 (처음 보는 화면)");
                        } else if (hunt != 0 && scrolls < HUNT_SCROLLS * 2 && (list = ScreenClear.list(screen)) != null) {
                            move = obj("action", hunt > 0 ? "scroll_down" : "scroll_up", "element", list, "snapshot_id", screen.optString("snapshot_id"));
                        }
                        if (move == null) break;
                        JSONObject moved = tools.run("phone_action", move); guard.run();
                        JSONObject read = moved == null ? null : moved.optJSONObject("screen_after");
                        if (!valid(read)) { read = tools.run("phone_screen", obj("text_only", true)); guard.run(); }
                        if (!valid(read)) { failed = read; current = null; break; }
                        // A way that came round to a screen it already was on goes no further, but for one back that left the
                        // screen as it was: the keyboard was up, and Android's first back only hides it (폰월드 5라운드).
                        boolean stayed = MacroPlay.signature(read).equals(sign);
                        boolean keyboardBack = way != null && "back".equals(way.optString("action")) && stayed && backStayed++ == 0;
                        if (keyboardBack) been.remove(sign);
                        if (way != null && !keyboardBack && (moved == null || !moved.optBoolean("ok") || been.contains(MacroPlay.signature(read)))) netMoves = PhoneNet.MOVES;
                        // Gone out of the app (back from its first screen): no more of the map's moves, but a back from a screen it
                        // did not know is undone by opening the app again, once (it comes up at its first screen, or where it was):
                        // from a screen not yet been on, the map's way goes on from there.
                        if (way != null && !read.optString("app").equals(screen.optString("app")) && !ScreenClear.permissionAsk(screen)) {
                            int left = netMoves;
                            netMoves = PhoneNet.MOVES;
                            if (strangeBack && !reopened) {
                                reopened = true;
                                JSONObject again = obj("action", "open_app", "app", screen.optString("app")); put(again, UNSEEN, true);
                                JSONObject opened = tools.run("phone_action", again); guard.run();
                                JSONObject back = opened == null ? null : opened.optJSONObject("screen_after");
                                if (!valid(back)) { back = tools.run("phone_screen", obj("text_only", true)); guard.run(); }
                                if (valid(back)) { read = back; if (!been.contains(MacroPlay.signature(back))) netMoves = left; }
                                cleared.put("앱 다시 열기");
                            }
                        }
                        strangeBack = false;
                        if (list != null) {
                            boolean down = hunt > 0, still = moved == null || !moved.optBoolean("ok") || MacroPlay.signature(read).equals(sign);
                            scrolls++;
                            if (!still) cleared.put(down ? "scrolled down" : "scrolled up");
                            // The list's end; an endless feed has none, so past HUNT_SCROLLS down the search turns back up.
                            if (still || down && scrolls >= HUNT_SCROLLS) hunt = down ? -1 : 0;
                        }
                        unseen = true; screen = read; current = read;
                        match = find(target, screen);
                        // A closed notice may still be leaving: a short look again before the next move.
                        waited = TARGET_WAIT_MS - (list == null ? 1000 : 0);
                        continue;
                    }
                    sleeper.sleep(TARGET_POLL_MS); waited += TARGET_POLL_MS; guard.run();
                    JSONObject read = tools.run("phone_screen", obj("text_only", true)); guard.run();
                    // The screen is unknown now: no older reading is passed off as the current one.
                    if (!valid(read)) { failed = read; current = null; break; }
                    if (read != screen) unseen = true;
                    screen = read; current = read;
                    match = find(target, screen);
                }
                if (cleared.length() > 0) put(entry, "cleared", cleared);
                if (match.id() == null) {
                    stoppedAt = i;
                    code = match.ambiguous() ? "batch_target_ambiguous" : "batch_target_missing";
                    reason = failed != null && !failed.optString("error").isBlank() ? failed.optString("error")
                        : match.ambiguous() ? "‘" + target + "’이(가) 화면에 여러 개 있어 고르지 않았어요. element로 지정해 주세요."
                        : "‘" + target + "’을(를) " + (TARGET_WAIT_MS / 1000) + "초 동안 화면에서 찾지 못했어요.";
                    put(entry, "ran", false); put(entry, "error", reason); log.put(entry);
                    break;
                }
                put(call, "snapshot_id", screen.optString("snapshot_id")); put(call, "element", match.id());
                put(entry, "element", match.id());
            } else if (!step.optString("element").isEmpty() || step.has("x")) {
                put(call, "snapshot_id", seenId);
            } else if (PhoneTools.TARGETED.contains(action) && current != null) {
                put(call, "snapshot_id", current.optString("snapshot_id"));
            }
            // A switch already in the state the step asks for is left: tapping it would undo the task (폰월드 2라운드).
            String want = step.optString("state");
            if (!want.isEmpty()) {
                JSONObject on = call.optString("snapshot_id").equals(seenId) && seen != null ? seen : current;
                if (on != null && want.equals(SwitchState.of(on, call.optString("element")))) {
                    done++; put(entry, "ran", false); put(entry, "already", want); log.put(entry);
                    continue;
                }
            }
            if (unseen) put(call, UNSEEN, true);
            if (i == steps.size() - 1) put(call, LAST, true);
            JSONObject result = tools.run("phone_action", call);
            guard.run();
            JSONObject after = result == null ? null : result.optJSONObject("screen_after");
            // After a step that ran without a readable screen, the next label is looked for on fresh readings only.
            if (valid(after)) current = after;
            else if (result != null && result.optBoolean("ok")) current = null;
            if (result == null || !result.optBoolean("ok")) {
                stoppedAt = i; failed = result;
                reason = result == null ? "폰 동작 결과를 받지 못했어요." : result.optString("error", "이 단계를 실행하지 못했어요.");
                code = result == null ? null : result.optString("error_code", null);
                boolean mayHaveRun = result == null || !(Boolean.FALSE.equals(result.opt("action_executed")) || "not_dispatched".equals(result.optString("execution_status")));
                put(entry, "ran", mayHaveRun ? "unknown" : false); put(entry, "error", reason); log.put(entry);
                break;
            }
            done++; lastRan = action;
            put(entry, "ran", true);
            JSONObject effect = result.optJSONObject("action_effect");
            if (effect != null && !effect.optString("kind").isEmpty()) put(entry, "effect", effect.optString("kind"));
            if (!result.optString("opened").isEmpty()) put(entry, "opened", result.optString("opened"));
            log.put(entry);
        }
        boolean all = stoppedAt < 0;
        JSONObject out = obj("ok", all, "steps_done", done, "steps_total", steps.size(), "steps", log);
        boolean lastMayHaveRun = failed != null && log.length() > 0 && "unknown".equals(log.optJSONObject(log.length() - 1).opt("ran"));
        put(out, "action_executed", done > 0 || lastMayHaveRun);
        put(out, "execution_status", all ? "accepted" : done > 0 ? "partial" : lastMayHaveRun ? failed.optString("execution_status", "unknown") : "not_dispatched");
        put(out, "retryable", false);
        if (current != null) put(out, "screen_after", current);
        if (!all) {
            put(out, "stopped_step", stoppedAt + 1);
            put(out, "error", (stoppedAt + 1) + "단계에서 멈췄어요: " + reason);
            if (code != null && !code.isEmpty()) put(out, "error_code", code);
        }
        put(out, "next", all
            ? "Every step ran. Verify the task on screen_after; do not repeat any step."
            : "Steps marked ran:true ran; never repeat them. A step with ran:\"unknown\" may have run: check screen_after before anything else. Continue from screen_after with the next new step.");
        return out;
    }
}
