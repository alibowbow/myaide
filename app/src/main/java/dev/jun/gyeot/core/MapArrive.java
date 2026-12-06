package dev.jun.gyeot.core;

import java.util.List;

/**
 * The place a voice asked to be driven to, picked on Naver Map's own search (2026-12-06 11:30 기록: "부산 정관 소두방공원으로
 * 안내해 줘" three times; with no coordinates the app could only open nmap://search, and 안내시작 was never pressed because no
 * route was ever opened). Naver Map's search opens on the place itself when one place is meant (its card has 출발 · 도착) or
 * on a list of places: the place's 도착 is pressed once the screen shows the place said (NaverPlaces.core), and on a list its
 * row is tapped first, the topmost that holds the name. The search bar's own words (the query as typed, or an editable field)
 * are never a row. Then DeviceActionRunner presses 안내시작 as for any route. Nothing that sends, calls or pays is near.
 */
public final class MapArrive {
    private MapArrive() {}

    /** A node on the screen: its words, whether a click reaches it (itself or what holds it), whether it is an input field, its top. */
    public record Node(String text, boolean clickable, boolean editable, int top) {}
    public enum Kind { ARRIVE, ROW, WAIT }
    /** What to do now: press the node at index (ARRIVE: 도착, ROW: the place's row), or look again (WAIT, index -1). */
    public record Step(Kind kind, int index) {
        static final Step WAIT = new Step(Kind.WAIT, -1);
    }
    /** Naver Map's button that makes the place the destination. */
    public static final List<String> ARRIVE = List.of("도착", "도착지로 설정", "도착지 설정", "여기로 도착");

    /**
     * The next step on this screen. core: NaverPlaces.core of the destination; query: the destination as searched; rowTapped:
     * a row was tapped already (it is tapped once).
     */
    public static Step next(List<Node> nodes, String core, String query, boolean rowTapped) {
        if (nodes == null || core == null || core.length() < 2) return Step.WAIT;
        boolean shows = false;
        for (Node n : nodes) if (!n.editable() && NaverPlaces.shows(n.text(), core) && !typed(n.text(), query)) { shows = true; break; }
        if (!shows) return Step.WAIT;
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            if (n.clickable() && !n.editable() && PressLabels.whole(n.text(), ARRIVE) >= 0) return new Step(Kind.ARRIVE, i);
        }
        if (rowTapped) return Step.WAIT;
        int best = -1;
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            if (!n.clickable() || n.editable() || typed(n.text(), query) || !NaverPlaces.shows(n.text(), core)) continue;
            if (best < 0 || n.top() < nodes.get(best).top()) best = i;
        }
        return best < 0 ? Step.WAIT : new Step(Kind.ROW, best);
    }
    /** The query as it stands in the search bar (the same words, spaces aside): never the place's row. */
    static boolean typed(String text, String query) {
        String a = flat(text), b = flat(query);
        return !a.isEmpty() && a.equals(b);
    }
    private static String flat(String s) { return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s\\p{Punct}·]+", ""); }
}
