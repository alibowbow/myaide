package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * API 맵 (준, 2026-12-10: "현재 이 앱에서 api들이 다 어떻게 설정되고 쓰이고 있는지를 한 눈에 볼 수 있고 수정할 수 있는 api맵을
 * 추가해줘"): the app's APIs (each AI connection, the voices' services, the accounts and connectors, the public data read with
 * no key) and its uses (every place that sends a request: the screens' AIs, the voice's model, the ears, the deciders, the
 * work done in the background), and which use goes to which API, first and when it cannot. Plain data, read by the page
 * (ApiMapUi) from what is saved now: nothing here is guessed or kept.
 */
public final class ApiMap {
    private ApiMap() {}

    /** How an API is paid for, said as a word. */
    public enum Cost {
        FREE("무료"), PLAN("구독"), PAID("유료"), TIER("키 등급대로"), DEVICE("기기 안"), NONE("");
        public final String word;
        Cost(String word) { this.word = word; }
    }
    /** The groups of APIs, in the page's order. */
    public static final String AI = "AI", VOICE = "목소리·받아쓰기·디시전", SERVICE = "계정 · 커넥터", OPEN = "키 없이 읽는 데이터";
    public static final List<String> KINDS = List.of(AI, VOICE, SERVICE, OPEN);
    /** The groups of uses, in the page's order. */
    public static final String TALK = "대화 · 작업", SPEECH = "음성", EARS = "받아쓰기", DECIDE = "디시전", BACKGROUND = "뒤에서 하는 일";
    public static final List<String> AREAS = List.of(TALK, SPEECH, EARS, DECIDE, BACKGROUND);
    /** The phone itself (its recognizer, its voice, rules with no model): never "not connected". */
    public static final String DEVICE = "device";

    /**
     * One API: id (an engine's id for the AIs: WorkBook), its name, its group (KINDS), whether it is connected, how ("구독 로그인",
     * "API 키", "로그인 없이"), how it is paid, the settings page that changes it ("" none), and what it is for when no use row
     * names it (an account, a connector, public data: "작업창·메인 대화가 저장소를 읽고 고침"; "" none).
     */
    public record Api(String id, String name, String kind, boolean connected, String how, Cost cost, String page, String role) {
        public Api { how = how == null ? "" : how; cost = cost == null ? Cost.NONE : cost; page = page == null ? "" : page; role = role == null ? "" : role; }
        public Api(String id, String name, String kind, boolean connected, String how, Cost cost, String page) { this(id, name, kind, connected, how, cost, page, ""); }
    }
    /**
     * One use: id, its group (AREAS), its name, what it goes to now ("Claude · Opus 5.5 · 높음"), what takes over when that
     * cannot ("" none), the APIs it reaches (the first is the one it goes to now), and why it is not as chosen ("" when it is:
     * "고른 Grok이 연결 안 됨 · 메인 대화의 AI가 대신").
     */
    public record Use(String id, String area, String name, String now, String then, List<String> apis, String note) {
        public Use { apis = apis == null ? List.of() : List.copyOf(apis); now = now == null ? "" : now; then = then == null ? "" : then; note = note == null ? "" : note; }
        /** The API it goes to now ("" none). */
        public String first() { return apis.isEmpty() ? "" : apis.get(0); }
    }

    /** The uses that reach this API, those that go to it now first, each once. */
    public static List<Use> usesOf(String api, List<Use> uses) {
        List<Use> first = new ArrayList<>(), then = new ArrayList<>();
        for (Use u : uses) {
            if (api.equals(u.first())) first.add(u);
            else if (u.apis().contains(api)) then.add(u);
        }
        first.addAll(then);
        return first;
    }
    /** "메인 대화, 퍼레 두뇌, 음성조작 판단 외 2", the first max names; "" for none. */
    public static String names(List<Use> uses, int max) {
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (Use u : uses) {
            if (shown == max) break;
            out.append(shown == 0 ? "" : ", ").append(u.name());
            shown++;
        }
        if (uses.size() > shown) out.append(" 외 ").append(uses.size() - shown);
        return out.toString();
    }
    /** How many of the uses go to this API now (not only when another cannot). */
    public static int leading(String api, List<Use> uses) {
        int n = 0;
        for (Use u : uses) if (api.equals(u.first())) n++;
        return n;
    }
    /**
     * An API's line under its name: "구독 로그인 · 구독 · 지금 3곳 · 대신 1곳", "연결 안 됨 · 쓰려는 곳 2" (a use that would go to
     * it waits), "연결됨 · 쓰는 곳 없음".
     */
    public static String apiLine(Api api, List<Use> uses) {
        List<Use> all = usesOf(api.id(), uses);
        int now = leading(api.id(), uses), stand = all.size() - now;
        List<String> parts = new ArrayList<>();
        if (!api.connected()) {
            parts.add(api.how().isBlank() ? "연결 안 됨" : api.how());
            if (now > 0) parts.add("쓰려는 곳 " + now);
            else if (all.isEmpty() && !api.role().isBlank()) parts.add(api.role());
            return String.join(" · ", parts);
        }
        if (!api.how().isBlank()) parts.add(api.how());
        if (api.cost() != Cost.NONE && !api.cost().word.isBlank() && !api.how().contains(api.cost().word)) parts.add(api.cost().word);
        if (all.isEmpty()) parts.add(api.role().isBlank() ? "쓰는 곳 없음" : api.role());
        else {
            if (now > 0) parts.add("지금 " + now + "곳");
            if (stand > 0) parts.add("대신 " + stand + "곳");
        }
        return String.join(" · ", parts);
    }
    /**
     * A use's line under its name (준: "APi맵이 가독성이 많이 떨어져": it was what it goes to, who takes over and why, two or three
     * gray lines a row): what it goes to now and, when it is not as chosen, why in a few words. Who takes over is in useDetail
     * (read out, and in API별 as 대신).
     */
    public static String useLine(Use u) {
        String line = u.now().isBlank() ? "고르지 않음" : u.now();
        if (!u.note().isBlank()) line += " · " + u.note();
        return line;
    }
    /** All of a use: its line, then who takes over ("안 되면 …"), for screen readers. */
    public static String useDetail(Use u) {
        String line = useLine(u);
        if (!u.then().isBlank()) line += " · 안 되면 " + u.then();
        return line;
    }

    /** How a use stands, its dot's colour: waits on an API not connected, goes to a paid key, goes to one that is there, or none. */
    public enum Health { WAITING, PAID, OK, NONE }
    public static Health health(Use u, List<Api> apis) {
        if (waiting(u, apis)) return Health.WAITING;
        if (paid(u, apis)) return Health.PAID;
        return u.first().isEmpty() ? Health.NONE : Health.OK;
    }

    /**
     * Where an API stands, the page's sections in this order: used now or taking over (USED), a use waits on it and it is not
     * connected (WAITING), connected with no use (IDLE), neither (OFF, folded into one row), public data read with no key (OPEN).
     */
    public enum State {
        USED("쓰는 중"), WAITING("연결이 필요해요"), IDLE("연결됐지만 쓰는 곳 없음"), OFF("연결 안 됨"), OPEN("키 없이 읽는 데이터");
        public final String title;
        State(String title) { this.title = title; }
    }
    public static State state(Api a, List<Use> uses) {
        if (OPEN.equals(a.kind())) return State.OPEN;
        boolean used = !usesOf(a.id(), uses).isEmpty();
        if (a.connected()) return used ? State.USED : State.IDLE;
        return leading(a.id(), uses) > 0 ? State.WAITING : State.OFF;
    }
    /** The APIs by State, in its order, the empty ones left out, each in the order given. */
    public static Map<State, List<Api>> byState(List<Api> apis, List<Use> uses) {
        Map<State, List<Api>> out = new LinkedHashMap<>();
        for (State st : State.values()) out.put(st, new ArrayList<>());
        for (Api a : apis) out.get(state(a, uses)).add(a);
        // The ones most used first (the order given among the same).
        out.get(State.USED).sort((x, y) -> Integer.compare(usesOf(y.id(), uses).size(), usesOf(x.id(), uses).size()));
        out.values().removeIf(List::isEmpty);
        return out;
    }
    /**
     * An API's one line in its section: used, how it is connected and where it goes ("구독 로그인 · 메인 대화, 새 작업창 외 10");
     * waited on, the uses waiting ("통역 모델, 음성조작 받아쓰기 외 2"); else how and what it is for.
     */
    public static String apiShort(Api a, List<Use> uses) {
        List<Use> its = usesOf(a.id(), uses);
        return switch (state(a, uses)) {
            case USED -> join(a.how(), names(its, 3));
            case WAITING -> names(its.stream().filter(u -> a.id().equals(u.first())).toList(), 3);
            case IDLE -> join(a.how(), a.role().isBlank() ? "쓰는 곳 없음" : a.role());
            case OFF -> a.role();
            case OPEN -> join(a.role(), its.isEmpty() ? "" : names(its, 2));
        };
    }
    /** How many go to it: "12곳", "12곳 · 대신 3" ("" when none). */
    public static String count(Api a, List<Use> uses) {
        int all = usesOf(a.id(), uses).size(), now = leading(a.id(), uses);
        if (all == 0) return "";
        // Public data is read beside the AI (the radar's prices), never in its stead.
        if (OPEN.equals(a.kind())) return all + "곳";
        return now == 0 ? "대신 " + all : now + "곳" + (all > now ? " · 대신 " + (all - now) : "");
    }
    private static String join(String a, String b) { return a.isBlank() ? b : b.isBlank() ? a : a + " · " + b; }
    /** Whether this use waits on an API that is not connected (its first, the phone aside): the map says so in red. */
    public static boolean waiting(Use u, List<Api> apis) {
        String first = u.first();
        if (first.isEmpty() || DEVICE.equals(first)) return false;
        Api a = find(first, apis);
        return a != null && !a.connected();
    }
    /** The uses whose API now is paid for by the use (a paid key): said apart, so what costs money is seen at once. */
    public static boolean paid(Use u, List<Api> apis) {
        Api a = find(u.first(), apis);
        return a != null && a.connected() && a.cost() == Cost.PAID;
    }
    public static Api find(String id, List<Api> apis) {
        for (Api a : apis) if (a.id().equals(id)) return a;
        return null;
    }
    /** {connected, uses, paid, waiting}: the page's first line, as numbers. */
    public static int[] counts(List<Api> apis, List<Use> uses) {
        int connected = 0;
        for (Api a : apis) if (a.connected() && !DEVICE.equals(a.id()) && !OPEN.equals(a.kind())) connected++;
        int paid = 0, waiting = 0;
        for (Use u : uses) { if (paid(u, apis)) paid++; if (waiting(u, apis)) waiting++; }
        return new int[]{connected, uses.size(), paid, waiting};
    }
    /** "연결 9곳 · 기능 24곳 · 유료로 도는 곳 2 · 연결이 필요한 곳 1": the page's first line. */
    public static String summary(List<Api> apis, List<Use> uses) {
        int connected = 0;
        for (Api a : apis) if (a.connected() && !DEVICE.equals(a.id()) && !OPEN.equals(a.kind())) connected++;
        int paid = 0, waiting = 0;
        for (Use u : uses) { if (paid(u, apis)) paid++; if (waiting(u, apis)) waiting++; }
        List<String> parts = new ArrayList<>();
        parts.add("연결 " + connected + "곳");
        parts.add("기능 " + uses.size() + "곳");
        if (paid > 0) parts.add("유료 " + paid + "곳");
        if (waiting > 0) parts.add("연결 필요 " + waiting + "곳");
        return String.join(" · ", parts);
    }
    /** The APIs by group, in KINDS' order (a group nobody knows last), each in the order given. */
    public static Map<String, List<Api>> byKind(List<Api> apis) {
        Map<String, List<Api>> out = new LinkedHashMap<>();
        for (String k : KINDS) out.put(k, new ArrayList<>());
        for (Api a : apis) out.computeIfAbsent(a.kind(), k -> new ArrayList<>()).add(a);
        out.values().removeIf(List::isEmpty);
        return out;
    }
    /** The uses by group, in AREAS' order, each in the order given. */
    public static Map<String, List<Use>> byArea(List<Use> uses) {
        Map<String, List<Use>> out = new LinkedHashMap<>();
        for (String a : AREAS) out.put(a, new ArrayList<>());
        for (Use u : uses) out.computeIfAbsent(u.area(), k -> new ArrayList<>()).add(u);
        out.values().removeIf(List::isEmpty);
        return out;
    }
    /** A key said by its last four characters only ("••••1c96"), never more of it. */
    public static String keyTail(String key) {
        String k = key == null ? "" : key.strip();
        return k.length() < 8 ? "••••" : "••••" + k.substring(k.length() - 4);
    }
}
