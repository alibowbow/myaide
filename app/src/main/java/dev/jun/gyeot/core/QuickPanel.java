package dev.jun.gyeot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The phone's quick panel (and 디스플레이 settings) as accessibility shows it, read for one tile (준: "휴대폰 다크모드로 바꾸는게
 * 안돼"). Before, a tile was found only when the clickable view itself carried its name, on the page shown, and the panel
 * turned the first scrollable view it met (the panel's own scroll view, not the pager of tiles). One UI may put the label in
 * a child TextView of a clickable box with no words of its own, read the state first ("꺼짐, 다크 모드"), and keep the tile on
 * page 2 or 3. Here the tile is found by its words anywhere (state words aside), tapped through its clickable box, on any
 * page (the pager that holds it turned toward it), and what the panel showed is kept for the phone log. Pure Java: QuickSwitch
 * turns AccessibilityNodeInfo into Nodes (ref is the node).
 */
public final class QuickPanel {
    private QuickPanel() {}
    /** One view: its words, what it can do, where it is on screen (left, top, right, bottom), its children, and its own node. */
    public record Node(String text, String desc, String state, boolean clickable, boolean enabled, boolean visible, boolean scrollable,
                       boolean checkable, boolean checked, int[] box, List<Node> kids, Object ref) {
        /** Its words as one line: description, text, state. */
        public String words() {
            StringBuilder b = new StringBuilder();
            for (String s : new String[]{desc, text, state}) if (s != null && !s.isBlank()) { if (b.length() > 0) b.append(", "); b.append(s.strip()); }
            return b.toString();
        }
    }
    /**
     * A tile found: the view whose words named it (label), the view to tap (its clickable box, or null when none holds only
     * it), the scrollable view that holds it (null none), whether it shows now, how closely the words named it (0 exactly),
     * and its state (null unknown).
     */
    public record Hit(Node label, Node target, Node pager, boolean visible, int how, Boolean state) {
        /** The view a tap goes to. */
        public Node tap() { return target != null ? target : label; }
        /** It can be tapped now: a clickable box that is enabled. */
        public boolean usable() { return target != null && target.enabled(); }
        /**
         * The exact name before a looser one (wherever it is: its page is turned to), then the one shown. The review: a
         * notification line shown that began with a tile's name beat the real tile on page 2, and was tapped.
         */
        boolean better(Hit o) {
            if (how != o.how) return how < o.how;
            if (visible != o.visible) return visible;
            return target != null && o.target == null;
        }
    }
    /** At most this many views with words in a tile's clickable box: its icon, name, state and one more (a container holds many tiles). */
    static final int TILE_WORDS = 4;

    /** The tile of this toggle in the panel (all its windows under root), shown or on another page; null when it is not there. */
    public static Hit find(QuickToggles.Toggle t, Node root) {
        return best(root, n -> {
            int a = QuickToggles.how(t, n.desc()), b = QuickToggles.how(t, n.text());
            return a < 0 ? b : b < 0 ? a : Math.min(a, b);
        });
    }
    /** In 디스플레이 settings: the choice that makes the phone dark (on) or light (Samsung's 다크 | 라이트, else stock's dark switch row). */
    public static Hit choice(boolean on, Node root) {
        return best(root, n -> {
            int a = QuickToggles.choice(n.desc(), on), b = QuickToggles.choice(n.text(), on);
            return a < 0 ? b : b < 0 ? a : Math.min(a, b);
        });
    }
    private interface Match { int how(Node n); }
    private static Hit best(Node root, Match match) {
        if (root == null) return null;
        Hit best = null;
        Deque<Node> path = new ArrayDeque<>();
        Deque<Object[]> stack = new ArrayDeque<>(); stack.push(new Object[]{root, 0});
        // Depth first with the way down kept (the clickable box and the pager are ancestors).
        while (!stack.isEmpty()) {
            Object[] top = stack.peek(); Node n = (Node) top[0]; int i = (int) top[1];
            if (i == 0) {
                int how = match.how(n);
                if (how >= 0) {
                    Hit h = hit(n, path, how);
                    if (best == null || h.better(best)) best = h;
                }
                path.push(n);
            }
            if (i < n.kids().size()) { top[1] = i + 1; Node c = n.kids().get(i); if (c != null) stack.push(new Object[]{c, 0}); continue; }
            stack.pop(); path.pop();
        }
        return best;
    }
    /** The hit for a view with matching words, its ancestors nearest first. */
    private static Hit hit(Node n, Deque<Node> ancestors, int how) {
        Node target = n.clickable() ? n : null, pager = null;
        for (Node a : ancestors) {
            if (target == null && a.clickable() && wordy(a) <= TILE_WORDS) target = a;
            if (pager == null && a.scrollable()) pager = a;
            if (target != null && pager != null) break;
        }
        boolean visible = n.visible() && (target == null || target.visible());
        return new Hit(n, target, pager, visible, how, state(target != null ? target : n, n));
    }
    /** How many views with words are in this one (itself too). */
    static int wordy(Node n) {
        int count = 0;
        Deque<Node> todo = new ArrayDeque<>(); todo.add(n);
        while (!todo.isEmpty() && count <= TILE_WORDS) {
            Node x = todo.poll();
            if (!x.words().isEmpty()) count++;
            for (Node c : x.kids()) if (c != null) todo.add(c);
        }
        return count;
    }
    /** A tile's state: checked when it is a switch, else its words (the box's, the label's, then any in the box). */
    private static Boolean state(Node box, Node label) {
        if (box.checkable()) return box.checked();
        Boolean s = QuickToggles.state(box.state()); if (s != null) return s;
        s = QuickToggles.state(box.words()); if (s != null) return s;
        s = QuickToggles.state(label.words()); if (s != null) return s;
        Deque<Node> todo = new ArrayDeque<>(box.kids());
        while (!todo.isEmpty()) {
            Node x = todo.poll(); if (x == null) continue;
            if (x.checkable()) return x.checked();
            s = QuickToggles.state(x.words()); if (s != null) return s;
            todo.addAll(x.kids());
        }
        return null;
    }
    /** The scrollable views, the innermost first (the pager of tiles before the panel's own scroll view that holds it). */
    public static List<Node> pagers(Node root) {
        List<Node> out = new ArrayList<>(); List<Integer> depths = new ArrayList<>();
        collect(root, 0, out, depths);
        List<Integer> order = new ArrayList<>(); for (int i = 0; i < out.size(); i++) order.add(i);
        order.sort((a, b) -> Integer.compare(depths.get(b), depths.get(a)));
        List<Node> sorted = new ArrayList<>(); for (int i : order) sorted.add(out.get(i));
        return sorted;
    }
    private static void collect(Node n, int depth, List<Node> out, List<Integer> depths) {
        if (n == null) return;
        if (n.scrollable()) { out.add(n); depths.add(depth); }
        for (Node c : n.kids()) collect(c, depth + 1, out, depths);
    }
    /** Which way to turn a pager toward a view off the page: +1 forward (it is to the right or below), -1 back. */
    public static int toward(Node pager, Node view) {
        if (pager == null || view == null || pager.box() == null || view.box() == null) return 1;
        int[] p = pager.box(), v = view.box();
        return v[2] <= p[0] || v[3] <= p[1] ? -1 : 1;
    }
    /**
     * The words shown now that were not before (a window that came up over the panel: "모바일 데이터를 끌까요?", 취소, 끄기),
     * leaving out the tile's own (its state may change) and a clock's or a count's figures.
     */
    public static List<String> added(List<String> before, List<String> now, List<String> tile) {
        List<String> out = new ArrayList<>();
        for (String w : now) if (!before.contains(w) && !tile.contains(w) && !w.matches("[\\d\\s:.,%/·-]+") && !out.contains(w)) out.add(w);
        return out;
    }
    /** The short words the screen shows (a tile's name, a button), each once, in order: for the phone log, and to see a page turn. */
    public static List<String> shown(Node root, boolean visibleOnly, int most) {
        Set<String> seen = new LinkedHashSet<>();
        Deque<Node> todo = new ArrayDeque<>(); if (root != null) todo.add(root);
        while (!todo.isEmpty() && seen.size() < most) {
            Node n = todo.poll();
            if (!visibleOnly || n.visible()) for (String s : new String[]{n.desc(), n.text()}) if (s != null && !s.isBlank() && s.strip().length() <= 30) seen.add(s.strip());
            for (Node c : n.kids()) if (c != null) todo.add(c);
        }
        return new ArrayList<>(seen);
    }
}
