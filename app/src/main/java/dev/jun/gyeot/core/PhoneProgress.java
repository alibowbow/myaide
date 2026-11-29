package dev.jun.gyeot.core;

import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;

/**
 * Whether one phone job moves on, in place of the old 32-step stop and 6-minute cap (준: "쓸데 없는 제한이 너무 많아"), as
 * BrowserJournal does for the AI browser. PhoneAgent tells it every step. It notices a job going round in place: the same
 * step on a screen that did not change, steps after which the screen stays the same, failure after failure. The first time
 * the model is told to change course; the next time within WARNING_SPAN steps the job stops and says where and why. A screen
 * read only looks and is never stopped. There is no cap on steps: every CHECKPOINT steps it looks back, and a job that in all
 * those steps reached no screen it had not seen (scrolls, swipes and waits do not count: a feed scrolled forever changes the
 * screen every step) and typed nothing stops and says so; a job that did either goes on.
 */
public final class PhoneProgress {
    public enum Verdict { GO, WARN, STOP }
    /** Every this many steps the job is looked back on (the AI browser's number). */
    public static final int CHECKPOINT = 150;
    /** The same step on an unchanged screen this many times again in a row (four tries in all). */
    static final int REPEATS = 3;
    /** Taps, keys, backs and scrolls in a row after which the screen is still the same. */
    static final int UNCHANGED = 10;
    /** Steps in a row that failed or that the gate refused. */
    static final int FAILURES = 5;
    /** A second circle stops the job only this many steps after the first. */
    static final int WARNING_SPAN = 12;
    private static final Set<String> SCROLLS = Set.of("scroll_down", "scroll_up", "swipe", "wait");
    private static final Set<String> CHANGES_SCREEN = Set.of("tap", "long_press", "press_enter", "send", "back", "home", "recents", "notifications",
        "scroll_down", "scroll_up", "swipe", "open_app", "open_url");

    private final Set<String> seen = new HashSet<>();
    private int count, repeats, unchanged, failures, warnings, warnedAt, fresh, typed, lastNewAt;
    private String lastSignature = "", lastScreen = "", why = "", where = "", note = "";

    /** The screen the job starts on: seen, not new. */
    public synchronized void look(JSONObject screen) {
        String key = key(screen);
        if (key.isEmpty()) return;
        seen.add(key); lastScreen = key; place(screen);
    }
    /** Reads in a row (phone_screen, phone_apps …) on a screen that did not change: the model is nudged, never stopped. */
    static final int READS = 6;
    private int reads;
    /**
     * A tool call that only looks (a screen read, the app list): never a circle that stops, but it counts toward the
     * CHECKPOINT, so reading forever still ends there; READS in a row on an unchanged screen nudge the model once.
     */
    public synchronized Verdict read(JSONObject screen) {
        count++;
        String key = key(screen);
        if (screen != null) place(screen);
        boolean same = key.isEmpty() || key.equals(lastScreen);
        if (!key.isEmpty()) { seen.add(key); lastScreen = key; }
        if (checkpoint()) return Verdict.STOP;
        reads = same ? reads + 1 : 0;
        if (reads < READS) return Verdict.GO;
        reads = 0; why = "화면을 " + READS + "번 읽기만 하고 아무것도 하지 않았어요";
        return Verdict.WARN;
    }
    /** At a CHECKPOINT: true (stop, why set) when nothing new came in the window; otherwise its line is noted and the window starts again. */
    private boolean checkpoint() {
        if (count % CHECKPOINT != 0) return false;
        if (fresh == 0 && typed == 0) {
            why = CHECKPOINT + "단계 동안 새 화면으로 가지 않았고 입력한 글도 없어요 · 마지막으로 새 화면이 나오거나 글을 넣은 건 " + (count - lastNewAt) + "단계 전이에요";
            return true;
        }
        note = CHECKPOINT + "단계마다 확인: 새 화면 " + fresh + "개 · 입력 " + typed + "번";
        fresh = 0; typed = 0;
        return false;
    }
    /**
     * One phone_action that was asked for. action: its kind (tap, scroll_down …); signature: what it did to what (the same
     * signature twice is the same step); after: the screen after it (null when none came); failed: it did not run (failed or
     * refused). WARN the first time the job goes round in place, STOP the next time within WARNING_SPAN steps, or at a
     * CHECKPOINT with no new screen and nothing typed since the last one.
     */
    public synchronized Verdict step(String action, String signature, JSONObject after, boolean failed) {
        count++;
        String key = failed ? "" : key(after), act = action == null ? "" : action;
        if (after != null) place(after);
        boolean same = !key.isEmpty() && key.equals(lastScreen);
        if (!failed && "set_text".equals(act)) { typed++; lastNewAt = count; }
        if (!key.isEmpty() && seen.add(key) && !SCROLLS.contains(act)) { fresh++; lastNewAt = count; }
        if (checkpoint()) return Verdict.STOP;
        reads = 0;
        String sign = signature == null ? "" : signature;
        repeats = same && sign.equals(lastSignature) ? repeats + 1 : 0;
        unchanged = CHANGES_SCREEN.contains(act) && !failed ? (same ? unchanged + 1 : 0) : unchanged;
        failures = failed ? failures + 1 : 0;
        lastSignature = sign;
        if (!key.isEmpty()) lastScreen = key;
        String circle = repeats >= REPEATS ? "같은 동작(" + clip(sign.replace('|', ' '), 40) + ")을 " + (repeats + 1) + "번 해도 화면이 그대로예요"
            : unchanged >= UNCHANGED ? "동작을 " + unchanged + "번 했는데 화면이 바뀌지 않았어요"
            : failures >= FAILURES ? failures + "번 연달아 실행되지 않았어요(실패했거나 자동으로 하지 않는 동작)" : "";
        if (circle.isEmpty()) return Verdict.GO;
        repeats = 0; unchanged = 0; failures = 0; why = circle;
        if (warnings > 0 && count - warnedAt > WARNING_SPAN) warnings = 0;
        warnedAt = count;
        return ++warnings >= 2 ? Verdict.STOP : Verdict.WARN;
    }
    /** Why the last step said WARN or STOP. */
    public synchronized String why() { return why; }
    /** The app the job was in last ("카카오톡"), "" when no screen came. */
    public synchronized String where() { return where; }
    public synchronized int count() { return count; }
    /** The checkpoint line the last step passed, once; "" otherwise. */
    public synchronized String takeNote() { String line = note; note = ""; return line; }
    /** The words a stopped job ends with: where, after how many steps, why, and what the user can do. */
    public synchronized String stopped() {
        return "폰 조작을 멈췄어요" + (where.isEmpty() ? "" : " (" + where + ", " + count + "단계째)") + ": " + why
            + ". 이미 한 동작은 반복하지 않았어요. 화면을 확인하고 남은 일을 다시 맡겨 주세요.";
    }
    /** What the model is told the first time: the circle, and to change course. */
    public synchronized String nudge() {
        return "Progress check by the app: " + why + ". You are going round in place. Change course now: try a different control, scroll the other way, go back, "
            + "or open the screen another way. If nothing moves the task forward, stop using tools and tell the user in Korean exactly where and why you are stuck.";
    }
    private void place(JSONObject screen) {
        if (screen == null || !screen.optBoolean("ok")) return;
        String label = screen.optString("app_label").isBlank() ? screen.optString("app") : screen.optString("app_label");
        if (!label.isBlank()) where = clip(label, 40);
    }
    /** A screen told apart by its app and its controls' words and places; "" for none. */
    static String key(JSONObject screen) {
        if (screen == null || !screen.optBoolean("ok")) return "";
        String semantic = ActionEffect.semantic(screen);
        return screen.optString("app") + ":" + Integer.toHexString(semantic.hashCode()) + ":" + semantic.length();
    }
    private static String clip(String text, int max) {
        String s = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
