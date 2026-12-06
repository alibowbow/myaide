package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 그물 (준: "폰유즈 매크로를 그물처럼 짜줘", 폰월드 4라운드): the phone's own map of the screens its phone use has been through,
 * learned from every action it took (PhoneService, a macro, a batch, 디시전): which screen of which app (a place, told by the
 * words around its lists: title, tabs, buttons, a field's hint, and which tab is selected), what was there to press, and which
 * press led where (a tab, a row, a menu, Enter after a search, back). Only presses the gate found routine (moving around)
 * become a way; a send, a call, a payment or anything consequential never does, and every move made from the map still goes
 * through the gate as any step does.
 *
 * What it is for: a step whose control is not on the screen because the app came up somewhere else (another tab, another
 * room, a player left open) goes back to where the control was seen, by the way it was reached (back undoes a press seen
 * before) or a press seen from here, instead of stopping for the model (PhoneBatch) or opening the app afresh (MacroPlay);
 * and a request names a control seen before ("다크 모드", "엄마") or an app whose search was used: the model is told that way
 * as phone_batch steps (hint), so a task never done before still goes in one call.
 *
 * Privacy: kept on the phone only (PhoneService saves it in the no-backup folder; 그물 on the macro screen shows and forgets
 * it per app). A chat room's content (its messages) is never kept, nor any text that looks like a code, a number or a time.
 * Pure Java on org.json (the device's and the desktop's): 폰월드 runs it on its fake phones.
 */
public final class PhoneNet {
    /** Kept per app and in all: the oldest go first (a cap on memory, not on what a run may do). */
    public static final int PLACES = 80, EDGES = 400, APPS = 40, SEES = 80;
    /** Two readings are one place when this much of their words around the lists is the same and the same tab is selected. */
    static final double SAME = 0.6;
    /** How far a way may go (moves), and how many moves one look for a control may make. */
    public static final int DEPTH = 6, MOVES = 8;

    static final class Place {
        String id = "", title = "", sel = "", search = "";
        final LinkedHashMap<String, String> chrome = new LinkedHashMap<>();
        final LinkedHashMap<String, String> sees = new LinkedHashMap<>();
        /** When each word of sees was last seen here (6라운드: an update moved it, and the old page still names it). */
        final HashMap<String, Long> seenAt = new HashMap<>();
        int visits, entered; long last; boolean room;
    }
    static final class Edge {
        String from = "", to = "", how = "", label = "";
        int count; long last;
        /** The press was on a row of a list (a menu row, or a person, a song, a place): see alike(). */
        boolean row;
        /** The gate found the press routine (moving around): only then is it a way forward; back undoes any press. */
        boolean routine = true;
    }
    static final class AppNet {
        String app = "", label = "";
        final List<Place> places = new ArrayList<>();
        final List<Edge> edges = new ArrayList<>();
        long last; int next;
    }

    private final Map<String, AppNet> apps = new LinkedHashMap<>();
    private final LongSupplier clock;
    private boolean changed;

    public PhoneNet(LongSupplier clock) { this.clock = clock == null ? System::currentTimeMillis : clock; }

    // ── what a reading shows ─────────────────────────────────────────────────────
    /** A reading's words around its lists (chrome), what in its lists can be pressed (sees), its selected tabs, a chat room. */
    record Shape(LinkedHashMap<String, String> chrome, LinkedHashMap<String, String> sees, String sel, String title, boolean room) {}

    private static final Pattern DYNAMIC = Pattern.compile("^[\\d\\s:.,/%+\\-()원₩$]*$|\\d{1,2}:\\d{2}|\\d{4,}");
    static String squash(String value) { return PhoneBatch.squash(value); }
    /** Words worth keeping as a control's name: not empty, not long, no code, number or time. */
    static boolean keepable(String label) {
        if (label == null) return false;
        String t = label.strip();
        return !t.isEmpty() && t.length() <= 40 && squash(t).length() >= 1 && !DYNAMIC.matcher(t).find() && !SecretCodes.codeText(t);
    }
    static String label(JSONObject e) {
        if (e.optString("flags").contains("edit")) return e.optString("hint");
        String t = e.optString("text");
        return t.isBlank() ? e.optString("desc") : t;
    }
    /**
     * The words a tapped element is known by (PhoneService learns its press under them): its own, or, for a box that shows none
     * itself (a row, a tab on a real phone), the first words inside it.
     */
    public static String named(JSONObject reading, String element) {
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        if (all == null || element == null || element.isEmpty()) return "";
        JSONObject target = null;
        for (int i = 0; i < all.length(); i++) { JSONObject e = all.optJSONObject(i); if (e != null && element.equals(e.optString("id"))) target = e; }
        if (target == null) return "";
        String own = label(target);
        if (keepable(own)) return own.strip();
        int[] b = box(target);
        for (int i = 0; b != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null || e == target || e.optString("flags").contains("edit")) continue;
            String said = label(e);
            if (keepable(said) && within(box(e), b)) return said.strip();
        }
        return "";
    }
    private static int[] box(JSONObject e) {
        JSONArray b = e.optJSONArray("bounds");
        return b == null || b.length() != 4 ? null : new int[]{b.optInt(0), b.optInt(1), b.optInt(2), b.optInt(3)};
    }
    private static boolean within(int[] inner, int[] outer) {
        return inner != null && outer != null && inner[0] >= outer[0] && inner[1] >= outer[1] && inner[2] <= outer[2] && inner[3] <= outer[3];
    }
    static Shape shape(JSONObject reading) {
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        LinkedHashMap<String, String> chrome = new LinkedHashMap<>(), sees = new LinkedHashMap<>();
        List<String> selected = new ArrayList<>();
        String title = ""; boolean field = false, send = false;
        List<int[]> lists = new ArrayList<>(), pressable = new ArrayList<>(), chosen = new ArrayList<>();
        Set<String> plain = new HashSet<>();
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null) continue;
            String flags = e.optString("flags");
            if (flags.contains("scroll") || "list".equals(e.optString("role"))) lists.add(box(e));
            else if (flags.contains("click") || flags.contains("long")) {
                pressable.add(box(e));
                // A selected tab that shows no words itself (its words are a child's on a real phone): the words inside it.
                if (flags.contains("selected") && !keepable(label(e))) chosen.add(box(e));
            }
        }
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e == null) continue;
            String flags = e.optString("flags");
            if (flags.contains("scroll") || "list".equals(e.optString("role"))) continue;
            boolean edit = flags.contains("edit");
            if (edit) field = true;
            if (PhoneSend.sends(e.optString("text"), e.optString("desc"), e.optString("vid"))) send = true;
            String said = label(e);
            if (!keepable(said)) continue;
            String key = squash(said);
            if (key.isEmpty()) continue;
            int[] b = box(e);
            boolean content = false, presses = flags.contains("click") || flags.contains("long"), picked = flags.contains("selected");
            for (int[] l : lists) if (within(b, l)) content = true;
            // On a real phone a row or a tab is a pressable box and its words a plain text inside it (PhoneService taps the box).
            for (int[] p : pressable) if (!presses && within(b, p)) presses = true;
            for (int[] c : chosen) if (!picked && within(b, c)) picked = true;
            if (content) {
                if (presses) sees.putIfAbsent(key, said.strip());
            } else {
                if (!presses && !edit) plain.add(key);
                chrome.putIfAbsent(key, said.strip());
                if (title.isEmpty() && !presses && !edit) title = said.strip();
                if (picked) selected.add(key);
            }
        }
        java.util.Collections.sort(selected);
        boolean room = field && send;
        if (room) {
            // A chat room keeps its name, its buttons and its field's hint: no plain words, which may be messages shown outside a list.
            sees.clear();
            String name = squash(title);
            chrome.keySet().removeIf(k -> plain.contains(k) && !k.equals(name));
        }
        if (title.isEmpty()) for (String w : chrome.values()) { title = w; break; }
        return new Shape(chrome, sees, String.join("|", selected), title, room);
    }
    static double same(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 0;
        int both = 0; for (String x : a) if (b.contains(x)) both++;
        return both / (double) (a.size() + b.size() - both);
    }

    /**
     * Whether reading is a screen of a known app that leads nowhere the map knows (폰월드 5라운드: the app came up on a page
     * further in, another room, another tab): never seen, or seen only as where the app came up, with no way in or out, and not
     * known to hold target in its list. Back is then the way toward known ground (Android's back goes up from there). False for
     * an app the map has no way through at all (back would lead nowhere known either).
     */
    public synchronized boolean strange(JSONObject reading, String target) {
        if (!usable(reading)) return false;
        AppNet net = apps.get(reading.optString("app"));
        if (net == null || net.edges.isEmpty()) return false;
        Shape s = shape(reading);
        if (s.chrome().isEmpty() && s.sees().isEmpty()) return false;
        Place p = match(net, s);
        if (p == null) return true;
        String key = squash(target);
        if (!key.isEmpty() && holds(p, key)) return false;
        for (Edge e : net.edges) if (e.from.equals(p.id) || e.to.equals(p.id)) return false;
        return true;
    }

    // ── learning ─────────────────────────────────────────────────────────────────
    /** The place a reading is, among those known for its app, or null. */
    private Place match(AppNet net, Shape s) {
        Place best = null; double score = 0;
        for (Place p : net.places) {
            if (!p.sel.equals(s.sel())) continue;
            double v = same(p.chrome.keySet(), s.chrome().keySet());
            if (s.chrome().isEmpty() && p.chrome.isEmpty()) v = same(p.sees.keySet(), s.sees().keySet());
            if (v > score) { score = v; best = p; }
        }
        return score >= SAME ? best : null;
    }
    private Place place(AppNet net, JSONObject reading, long now) {
        Shape s = shape(reading);
        if (s.chrome().isEmpty() && s.sees().isEmpty()) return null;
        Place p = match(net, s);
        if (p == null) {
            p = new Place(); p.id = "p" + (++net.next); p.sel = s.sel();
            net.places.add(p);
        }
        p.chrome.clear(); p.chrome.putAll(s.chrome());
        p.title = s.title(); p.room = s.room();
        if (p.room) p.sees.clear();
        else for (Map.Entry<String, String> e : s.sees().entrySet()) { p.sees.remove(e.getKey()); p.sees.put(e.getKey(), e.getValue()); p.seenAt.put(e.getKey(), now); }
        while (p.sees.size() > SEES) { Iterator<String> it = p.sees.keySet().iterator(); it.next(); it.remove(); }
        for (String w : s.chrome().keySet()) p.sees.remove(w);
        p.seenAt.keySet().retainAll(p.sees.keySet());
        p.visits++; p.last = now;
        return p;
    }
    private AppNet net(String app, String label, long now) {
        AppNet n = apps.get(app);
        if (n == null) { n = new AppNet(); n.app = app; apps.put(app, n); }
        if (label != null && !label.isBlank()) n.label = label.strip();
        n.last = now;
        return n;
    }
    private static boolean usable(JSONObject r) {
        return r != null && r.optJSONArray("elements") != null && !r.optBoolean("loading") && !r.optString("app").isBlank();
    }

    /**
     * One action the phone took: before (the reading it was judged on; for open_app the screen it was opened from), what it was
     * (phone_action's arguments), the words the control showed (the gate's target label; "" when none), whether the gate found
     * it routine, and after (the reading once the screen settled). A routine press, Enter after typing and back become ways; any
     * other press is kept only so that back may undo it (a player opened by its mini bar is left by back).
     */
    public synchronized void learn(JSONObject before, JSONObject args, String label, boolean routine, JSONObject after) {
        if (args == null || !usable(after)) return;
        long now = clock.getAsLong();
        String action = args.optString("action"), app = after.optString("app");
        AppNet net = net(app, after.optString("app_label"), now);
        Place to = place(net, after, now);
        changed = true;
        if (to == null) { trim(); return; }
        // Where the app comes up: its first screen most often (afresh always), where it was left now and then.
        if ("open_app".equals(action)) { to.entered += args.optBoolean("fresh") ? 3 : 1; trim(); return; }
        if (!usable(before) || !app.equals(before.optString("app"))) { trim(); return; }
        // The screen before was seen before the one after (6라운드: which of two pages showed a control last).
        Place from = place(net, before, now - 1);
        if (from == null || from == to) {
            // Typed into a field and Enter showed the same place (results in place): the field is a search all the same.
            if (from != null && "press_enter".equals(action) && keepable(label)) from.search = label.strip();
            trim(); return;
        }
        String how;
        switch (action) {
            case "tap" -> how = keepable(label) ? "tap" : null;
            case "back" -> how = "back";
            case "press_enter" -> { how = "enter"; if (keepable(label)) from.search = label.strip(); }
            default -> how = null;
        }
        if (how == null) { trim(); return; }
        String said = "tap".equals(how) ? label.strip() : "enter".equals(how) ? from.search : "";
        Edge edge = null;
        for (Edge e : net.edges) if (e.from.equals(from.id) && e.how.equals(how) && squash(e.label).equals(squash(said))) edge = e;
        if (edge == null) { edge = new Edge(); edge.from = from.id; edge.how = how; edge.label = said; net.edges.add(edge); }
        edge.row = "tap".equals(how) && from.sees.containsKey(squash(said)) && !from.chrome.containsKey(squash(said));
        edge.routine = !"tap".equals(how) || routine;
        // The latest way wins: an app that changed sends a press somewhere else now.
        if (!edge.to.equals(to.id)) { edge.to = to.id; edge.count = 0; }
        edge.count++; edge.last = now;
        trim();
    }
    private void trim() {
        while (apps.size() > APPS) {
            String oldest = null; long at = Long.MAX_VALUE;
            for (AppNet n : apps.values()) if (n.last < at) { at = n.last; oldest = n.app; }
            apps.remove(oldest);
        }
        for (AppNet n : apps.values()) {
            while (n.places.size() > PLACES) {
                Place oldest = n.places.get(0);
                for (Place p : n.places) if (p.last < oldest.last) oldest = p;
                n.places.remove(oldest);
                String gone = oldest.id;
                n.edges.removeIf(e -> e.from.equals(gone) || e.to.equals(gone));
            }
            while (n.edges.size() > EDGES) {
                Edge oldest = n.edges.get(0);
                for (Edge e : n.edges) if (e.last < oldest.last) oldest = e;
                n.edges.remove(oldest);
            }
        }
    }

    // ── going back to a control ──────────────────────────────────────────────────
    /** One move of a way: a press on label, or back; where it should lead. */
    public record Move(String how, String label, String to) {}

    /** Whether the place holds the control named label (around its lists, in them, or as its search field). */
    private static boolean holds(Place p, String key) {
        return p.chrome.containsKey(key) || p.sees.containsKey(key) || squash(p.search).equals(key);
    }
    /** When key was last seen at p (around its lists: its last visit; in a list: when that row last showed), or -1. */
    private static long seen(Place p, String key) {
        if (p.chrome.containsKey(key) || squash(p.search).equals(key)) return p.last;
        return p.sees.containsKey(key) ? p.seenAt.getOrDefault(key, p.last) : -1;
    }
    /**
     * The place of net that showed key last (6라운드: an update moved 다크 모드 from 디스플레이 into 화면 모드; 디스플레이's list
     * still names it from before, as a list is never all seen at once, but the page it showed on since is where it is now).
     */
    private static Place freshest(AppNet net, String key) {
        Place best = null; long when = -1;
        for (Place p : net.places) { long t = seen(p, key); if (t > when) { when = t; best = p; } }
        return best;
    }
    /** Whether p is where key is now, as far as the map knows: it holds key, and no other place showed it since. */
    private static boolean holdsNow(AppNet net, Place p, String key) {
        if (!holds(p, key)) return false;
        Place f = freshest(net, key);
        return f == null || f == p || seen(f, key) <= seen(p, key);
    }
    /**
     * The way from reading's screen to a place where target was seen, shortest first, its first move one that can be made on
     * this reading (the press's label there exactly once): presses seen from a place, back seen from it, and back from a place
     * reached by a press (Android's back undoes it). Null when this screen is not known, holds the target itself (it is in a
     * list here: scroll), or no way is known. Enter is never part of a way (it needs the words typed).
     */
    public synchronized List<Move> way(JSONObject reading, String target) {
        if (!usable(reading) || target == null || target.isBlank()) return null;
        AppNet net = apps.get(reading.optString("app"));
        if (net == null) return null;
        Shape s = shape(reading);
        Place here = match(net, s);
        String key = squash(target);
        if (here == null || key.isEmpty() || holdsNow(net, here, key)) return null;
        Map<String, Place> byId = new HashMap<>();
        for (Place p : net.places) byId.put(p.id, p);
        Map<String, List<Move>> paths = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        paths.put(here.id, List.of()); queue.add(here.id);
        while (!queue.isEmpty()) {
            String at = queue.poll();
            List<Move> sofar = paths.get(at);
            if (sofar.size() >= DEPTH) continue;
            List<Move> options = new ArrayList<>();
            // Never into a room or one of a list's look-alike pages (another person's chat or profile, another song or place):
            // a way is tabs, menus, buttons, menu rows and back. Back out of a room the app came up in is fine.
            for (Edge e : net.edges) {
                if (!e.from.equals(at) || "enter".equals(e.how) || !e.routine || !byId.containsKey(e.to) || byId.get(e.to).room || alike(net, byId, e)) continue;
                options.add(new Move(e.how, e.label, e.to));
            }
            for (Edge e : net.edges) {
                if (!e.to.equals(at) || "back".equals(e.how) || !byId.containsKey(e.from) || byId.get(e.from).room) continue;
                options.add(new Move("back", "", e.from));
            }
            for (Move m : options) {
                if (paths.containsKey(m.to())) continue;
                // The first move is made on this very reading: its control must be there, once.
                if (sofar.isEmpty() && "tap".equals(m.how()) && PhoneBatch.find(m.label(), reading).id() == null) continue;
                List<Move> next = new ArrayList<>(sofar); next.add(m);
                paths.put(m.to(), next);
                if (holdsNow(net, byId.get(m.to()), key)) return next;
                queue.add(m.to());
            }
        }
        return null;
    }
    /**
     * The phone_action for the next move toward target from reading (a tap on its element, or back), or null when there is
     * none or the screen holds work that leaving could lose (typed text, unsaved changes: ScreenClear.keepsWork).
     */
    public JSONObject next(JSONObject reading, String target) {
        List<Move> way = way(reading, target);
        if (way == null || way.isEmpty() || ScreenClear.keepsWork(reading)) return null;
        Move m = way.get(0);
        if ("back".equals(m.how())) return obj("action", "back");
        String id = PhoneBatch.find(m.label(), reading).id();
        return id == null ? null : obj("action", "tap", "element", id, "snapshot_id", reading.optString("snapshot_id"));
    }
    /**
     * Whether a press on a list's row leads to one of several pages alike (people's profiles, songs, places: the same words but
     * the name), seen from another row of the same list: such a page is about that one thing, so a way never goes through it
     * for a control any of them has. Settings' rows lead to pages unlike each other, and stay ways.
     */
    private static boolean alike(AppNet net, Map<String, Place> byId, Edge e) {
        if (!e.row) return false;
        Place to = byId.get(e.to);
        for (Edge other : net.edges) {
            if (other == e || !other.row || !other.from.equals(e.from)) continue;
            // Two rows' pages so alike they were taken for one place (엄마's and 회사 동료's profiles): the same kind of page.
            if (other.to.equals(e.to)) { if (!squash(other.label).equals(squash(e.label))) return true; continue; }
            Place sibling = byId.get(other.to);
            if (sibling == null) continue;
            Set<String> a = new HashSet<>(to.chrome.keySet()), b = new HashSet<>(sibling.chrome.keySet());
            a.remove(squash(to.title)); b.remove(squash(sibling.title));
            if (!a.isEmpty() && same(a, b) >= 0.5) return true;
        }
        return false;
    }
    /** What a move does, for a run's log: "‘채팅’" or "뒤로". */
    public static String said(JSONObject move, JSONObject reading) {
        if (move == null) return "";
        if ("back".equals(move.optString("action"))) return "뒤로";
        JSONArray all = reading == null ? null : reading.optJSONArray("elements");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i);
            if (e != null && move.optString("element").equals(e.optString("id"))) return "‘" + label(e).strip() + "’";
        }
        return "";
    }

    // ── telling the model ────────────────────────────────────────────────────────
    /** Words too common to point at a place (on every screen), never matched in a request. */
    private static final Set<String> COMMON = Set.of("검색", "홈", "뒤로", "확인", "닫기", "취소", "더보기", "메뉴", "설정", "알림", "전체", "보기", "열기",
        "search", "home", "back", "menu", "more", "close", "ok", "settings");
    /** A way from an app's first screen, as phone_batch steps: open the app, then each press; ends on the target or a search field. */
    public record Path(String app, String to, JSONArray steps) {}
    private Place entry(AppNet net) {
        Place best = null;
        for (Place p : net.places) if (p.entered > 0 && (best == null || p.entered > best.entered)) best = p;
        return best;
    }
    /** Forward presses only (a request starts from an app opened afresh), from the entry place to a place that holds key. */
    private List<Move> forward(AppNet net, Place from, java.util.function.Predicate<Place> goal) {
        Map<String, Place> byId = new HashMap<>();
        for (Place p : net.places) byId.put(p.id, p);
        Map<String, List<Move>> paths = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        paths.put(from.id, List.of()); queue.add(from.id);
        if (goal.test(from)) return List.of();
        while (!queue.isEmpty()) {
            String at = queue.poll();
            List<Move> sofar = paths.get(at);
            if (sofar.size() >= DEPTH) continue;
            for (Edge e : net.edges) {
                if (!e.from.equals(at) || !"tap".equals(e.how) || !e.routine || paths.containsKey(e.to) || !byId.containsKey(e.to) || byId.get(e.to).room || alike(net, byId, e)) continue;
                List<Move> next = new ArrayList<>(sofar); next.add(new Move("tap", e.label, e.to));
                paths.put(e.to, next);
                if (goal.test(byId.get(e.to))) return next;
                queue.add(e.to);
            }
        }
        return null;
    }
    /**
     * The known ways a request points at (at most two): a control seen before whose name the request says (the longest such
     * name), and the search of an app the request names. The steps open the app and press the way; a control's own step is
     * the last, a search ends on typing into its field (text left for the model).
     */
    /** Korean readings of controls named in Latin letters (와이파이 is Wi-Fi), so a request said in Korean finds them. */
    private static final String[][] READINGS = {{"와이파이", "wifi"}, {"블루투스", "bluetooth"}, {"엔에프씨", "nfc"}, {"지피에스", "gps"}, {"유에스비", "usb"}};
    public synchronized List<Path> paths(String request) {
        String asked = squash(request);
        for (String[] r : READINGS) asked = asked.replace(r[0], r[1]);
        List<Path> out = new ArrayList<>();
        if (asked.length() < 2) return out;
        String bestKey = ""; AppNet bestNet = null;
        for (AppNet net : apps.values()) for (Place p : net.places) {
            List<String> names = new ArrayList<>(p.chrome.keySet()); names.addAll(p.sees.keySet());
            for (String k : names) if (k.length() >= 2 && k.length() > bestKey.length() && !COMMON.contains(k) && asked.contains(k)
                && !squash(net.label).contains(k) && !named(k, asked)) { bestKey = k; bestNet = net; }
        }
        if (bestNet != null) {
            Place start = entry(bestNet);
            String key = bestKey;
            AppNet in = bestNet;
            List<Move> way = start == null ? null : forward(bestNet, start, p -> holdsNow(in, p, key));
            if (way == null && start != null) way = forward(bestNet, start, p -> holds(p, key));
            if (way != null) {
                JSONArray steps = arr(obj("action", "open_app", "app", appName(bestNet)));
                for (Move m : way) steps.put(obj("action", "tap", "target", m.label()));
                Place last = start; for (Place p : bestNet.places) if (!way.isEmpty() && p.id.equals(way.get(way.size() - 1).to())) last = p;
                String shown = last.sees.containsKey(key) ? last.sees.get(key) : key.equals(squash(last.search)) ? last.search : shownName(last, key);
                steps.put(obj("action", "tap", "target", shown));
                out.add(new Path(appName(bestNet), shown, steps));
            }
        }
        // The app the request names (its label, or a Korean name of it: 유튜브 뮤직 is YouTube Music), the longest naming first.
        int named = 0;
        for (AppNet net : apps.values()) named = Math.max(named, named(net, asked));
        for (AppNet net : apps.values()) {
            if (out.size() >= 2 || net == bestNet || named == 0 || named(net, asked) < named) continue;
            Place start = entry(net);
            List<Move> way = start == null ? null : forward(net, start, p -> !p.search.isEmpty());
            if (way == null) continue;
            Place at = start; for (Place p : net.places) if (!way.isEmpty() && p.id.equals(way.get(way.size() - 1).to())) at = p;
            JSONArray steps = arr(obj("action", "open_app", "app", appName(net)));
            for (Move m : way) steps.put(obj("action", "tap", "target", m.label()));
            steps.put(obj("action", "set_text", "target", at.search, "text", "…"));
            steps.put(obj("action", "press_enter"));
            out.add(new Path(appName(net), at.search, steps));
        }
        return out;
    }
    /** Whether key is (part of) an app name the request says (지도 in 네이버 지도로): a word of the app, not a control. */
    private boolean named(String key, String asked) {
        for (AppNet n : apps.values()) { String l = squash(n.label); if (l.length() >= 2 && asked.contains(l) && l.contains(key)) return true; }
        for (String spoken : PhoneTools.spokenNames()) if (asked.contains(spoken) && spoken.contains(key)) return true;
        return false;
    }
    /** How long a name of the app the request says (0: none): its label, or a spoken name PhoneTools knows for it. */
    static int named(AppNet net, String asked) {
        String label = squash(net.label);
        int best = label.length() >= 2 && asked.contains(label) ? label.length() : 0;
        for (String spoken : PhoneTools.spokenNames()) if (spoken.length() > best && asked.contains(spoken) && PhoneTools.appMatch(net.label, spoken) == 2) best = spoken.length();
        return best;
    }
    private static String shownName(Place p, String key) {
        String c = p.chrome.get(key);
        return c != null ? c : p.sees.getOrDefault(key, key);
    }
    private static String appName(AppNet net) { return net.label.isBlank() ? net.app : net.label; }
    /** paths as one note for the model (null when none): the ways this phone went before, to use as phone_batch steps. */
    public String hint(String request) {
        List<Path> found = paths(request);
        if (found.isEmpty()) return null;
        StringBuilder out = new StringBuilder("그물 · Ways this phone has gone before (verify each screen; give your own text where it says …): ");
        for (Path p : found) out.append("\n- to ‘").append(p.to()).append("’ in ").append(p.app()).append(": phone_batch steps ").append(p.steps());
        return out.toString();
    }

    // ── keeping and showing ──────────────────────────────────────────────────────
    /** Whether anything was learned since the last save (cleared by json()). */
    public synchronized boolean changed() { return changed; }
    public synchronized JSONObject json() { changed = false; return dump(); }
    private synchronized JSONObject dump() {
        JSONArray list = arr();
        for (AppNet n : apps.values()) {
            JSONArray places = arr(), edges = arr();
            for (Place p : n.places) {
                JSONArray chrome = arr(), sees = arr(), seenAt = arr();
                for (String c : p.chrome.values()) chrome.put(c);
                for (Map.Entry<String, String> e : p.sees.entrySet()) { sees.put(e.getValue()); seenAt.put(p.seenAt.getOrDefault(e.getKey(), p.last)); }
                places.put(obj("id", p.id, "title", p.title, "sel", p.sel, "search", p.search, "chrome", chrome, "sees", sees, "seen_at", seenAt,
                    "visits", p.visits, "entered", p.entered, "last", p.last, "room", p.room));
            }
            for (Edge e : n.edges) edges.put(obj("from", e.from, "to", e.to, "how", e.how, "label", e.label, "count", e.count, "last", e.last, "row", e.row, "routine", e.routine));
            list.put(obj("app", n.app, "label", n.label, "last", n.last, "next", n.next, "places", places, "edges", edges));
        }
        return obj("version", 1, "apps", list);
    }
    public static PhoneNet from(JSONObject saved, LongSupplier clock) {
        PhoneNet net = new PhoneNet(clock);
        JSONArray list = saved == null ? null : saved.optJSONArray("apps");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject a = list.optJSONObject(i);
            if (a == null || a.optString("app").isBlank()) continue;
            AppNet n = new AppNet(); n.app = a.optString("app"); n.label = a.optString("label"); n.last = a.optLong("last"); n.next = a.optInt("next");
            JSONArray places = a.optJSONArray("places"), edges = a.optJSONArray("edges");
            for (int k = 0; places != null && k < places.length(); k++) {
                JSONObject o = places.optJSONObject(k); if (o == null) continue;
                Place p = new Place(); p.id = o.optString("id"); p.title = o.optString("title"); p.sel = o.optString("sel"); p.search = o.optString("search");
                JSONArray chrome = o.optJSONArray("chrome"), sees = o.optJSONArray("sees"), seenAt = o.optJSONArray("seen_at");
                p.visits = o.optInt("visits"); p.entered = o.optInt("entered"); p.last = o.optLong("last"); p.room = o.optBoolean("room");
                for (int c = 0; chrome != null && c < chrome.length(); c++) { String w = chrome.optString(c); if (!w.isBlank()) p.chrome.put(squash(w), w); }
                // A map saved before 6라운드 has no times: each row as seen on the place's last visit.
                for (int c = 0; sees != null && c < sees.length(); c++) {
                    String w = sees.optString(c); if (w.isBlank()) continue;
                    p.sees.put(squash(w), w); p.seenAt.put(squash(w), seenAt != null && c < seenAt.length() ? seenAt.optLong(c, p.last) : p.last);
                }
                n.places.add(p);
            }
            for (int k = 0; edges != null && k < edges.length(); k++) {
                JSONObject o = edges.optJSONObject(k); if (o == null) continue;
                Edge e = new Edge(); e.from = o.optString("from"); e.to = o.optString("to"); e.how = o.optString("how"); e.label = o.optString("label");
                e.count = o.optInt("count"); e.last = o.optLong("last"); e.row = o.optBoolean("row"); e.routine = o.optBoolean("routine", true);
                n.edges.add(e);
            }
            net.apps.put(n.app, n);
        }
        return net;
    }
    public PhoneNet copy() { return from(dump(), clock); }

    /** One app's share of the map, for the macro screen: its package, its name, screens, ways, when it was last used. */
    public record Summary(String app, String label, int places, int ways, long last) {}
    public synchronized List<Summary> summary() {
        List<Summary> out = new ArrayList<>();
        for (AppNet n : apps.values()) out.add(new Summary(n.app, appName(n), n.places.size(), n.edges.size(), n.last));
        out.sort((a, b) -> Long.compare(b.last(), a.last()));
        return out;
    }
    /** The screens of one app as lines ("설정 → ‘디스플레이’ → 디스플레이"), the ways out of each, for the macro screen. */
    public synchronized List<String> lines(String app) {
        AppNet n = apps.get(app);
        List<String> out = new ArrayList<>();
        if (n == null) return out;
        Map<String, Place> byId = new HashMap<>();
        for (Place p : n.places) byId.put(p.id, p);
        for (Edge e : n.edges) {
            Place from = byId.get(e.from), to = byId.get(e.to);
            if (from == null || to == null) continue;
            String how = "tap".equals(e.how) ? "‘" + e.label + "’" : "back".equals(e.how) ? "뒤로" : "검색";
            out.add(from.title + " → " + how + " → " + to.title);
        }
        return out;
    }
    /** Forgets one app (null: everything). */
    public synchronized void forget(String app) {
        if (app == null) apps.clear(); else apps.remove(app);
        changed = true;
    }
    public synchronized int places() { int n = 0; for (AppNet a : apps.values()) n += a.places.size(); return n; }
    public synchronized int ways() { int n = 0; for (AppNet a : apps.values()) n += a.edges.size(); return n; }
    public synchronized int appCount() { return apps.size(); }
    static String lower(String v) { return v == null ? "" : v.toLowerCase(Locale.ROOT); }
}
