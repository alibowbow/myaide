package dev.jun.gyeot.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 그물 (core/PhoneNet) on screens shaped as a real phone reads them (PhoneService.Snapshot: a row or a tab is a pressable box
 * and its words a plain text inside it, a field's text is its hint when empty): what is learned, which ways are walked, what is
 * never kept, what the model is told, and the saved file.
 */
public final class PhoneNetRegression {
    private static int checks;
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
        checks++;
    }
    private static JSONObject el(String id, String role, String text, String flags, int l, int t, int r, int b) {
        JSONObject e = obj("id", id, "role", role, "bounds", arr(l, t, r, b));
        if (!text.isEmpty()) put(e, "text", text);
        if (!flags.isEmpty()) put(e, "flags", flags);
        return e;
    }
    private static JSONObject field(String id, String hint, String text, int l, int t, int r, int b) {
        JSONObject e = el(id, "input", text, "click,edit", l, t, r, b);
        put(e, "hint", hint);
        return e;
    }
    private static JSONObject screen(String id, String app, String label, JSONObject... elements) {
        return obj("ok", true, "snapshot_id", id, "app", app, "app_label", label, "screen", arr(1080, 2400), "elements", arr((Object[]) elements));
    }
    private static final String SET = "com.android.settings", KAKAO = "com.kakao.talk", YTM = "com.google.android.apps.youtube.music";
    private static final JSONObject HOME = screen("h", "launcher", "홈", el("e0", "button", "설정", "click", 0, 100, 200, 300));
    // 설정: rows are clickable boxes with their words as plain text inside (Samsung, Pixel).
    private static final JSONObject SETTINGS = screen("s1", SET, "설정",
        el("e0", "text", "설정", "", 40, 100, 400, 180),
        el("e1", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e2", "view", "", "click", 0, 600, 1080, 700),
        el("e3", "text", "디스플레이", "", 40, 610, 500, 660),
        el("e4", "view", "", "click", 0, 700, 1080, 800),
        el("e5", "text", "연결", "", 40, 710, 500, 760),
        el("e6", "view", "", "click", 0, 800, 1080, 900),
        el("e7", "text", "소리 및 진동", "", 40, 810, 500, 860));
    private static final JSONObject DISPLAY = screen("s2", SET, "설정",
        el("e0", "text", "디스플레이", "", 40, 100, 400, 180),
        el("e1", "button", "", "click", 0, 100, 40, 180),
        el("e2", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e3", "view", "", "click", 0, 600, 1080, 700),
        el("e4", "text", "다크 모드", "", 40, 610, 500, 660),
        el("e5", "switch", "", "click,checked", 900, 610, 1040, 660),
        el("e6", "view", "", "click", 0, 700, 1080, 800),
        el("e7", "text", "밝기", "", 40, 710, 500, 760));
    private static final JSONObject CONNECT = screen("s3", SET, "설정",
        el("e0", "text", "연결", "", 40, 100, 400, 180),
        el("e1", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e2", "view", "", "click", 0, 600, 1080, 700),
        el("e3", "text", "Wi-Fi", "", 40, 610, 500, 660),
        el("e4", "view", "", "click", 0, 700, 1080, 800),
        el("e5", "text", "블루투스", "", 40, 710, 500, 760));
    // 카카오톡: bottom tabs are boxes whose words are a child's; the selected one carries "selected".
    private static JSONObject kakaoTab(String id, String tab, JSONObject... rows) {
        JSONObject[] all = new JSONObject[8 + rows.length];
        boolean friends = tab.equals("친구");
        all[0] = el("e0", "text", tab, "", 40, 100, 400, 180);
        all[1] = el("e1", "button", "", "click", 900, 100, 1000, 180); put(all[1], "desc", "검색");
        all[2] = el("e2", "list", "", "scroll", 0, 200, 1080, 2100);
        all[3] = el("e3", "tab", "", friends ? "click,selected" : "click", 0, 2200, 360, 2400);
        all[4] = el("e4", "text", "친구", "", 100, 2300, 260, 2350);
        all[5] = el("e5", "tab", "", friends ? "click" : "click,selected", 360, 2200, 720, 2400);
        all[6] = el("e6", "text", "채팅", "", 460, 2300, 620, 2350);
        all[7] = el("e7", "text", "오후 3:02", "", 800, 120, 880, 160);
        System.arraycopy(rows, 0, all, 8, rows.length);
        return screen(id + tab, KAKAO, "카카오톡", all);
    }
    private static JSONObject row(String id, String name, int top) { return el(id, "view", name, "click", 0, top, 1080, top + 100); }
    private static final JSONObject FRIENDS = kakaoTab("k", "친구", row("e8", "엄마", 300), row("e9", "회사 동료", 400));
    private static final JSONObject CHATS = kakaoTab("k", "채팅", row("e8", "엄마", 300), row("e9", "회사 동료", 400));
    private static JSONObject room(String id, String name, String message) {
        return screen(id, KAKAO, "카카오톡",
            el("e0", "text", name, "", 40, 100, 600, 180),
            el("e1", "button", "", "click", 0, 100, 40, 180),
            el("e2", "list", "", "scroll", 0, 200, 1080, 2100),
            el("e3", "text", "안녕 잘 지내?", "", 40, 300, 700, 360),
            // A bubble some app shows outside its list: never kept.
            el("e4", "text", message, "", 40, 2110, 700, 2150),
            field("e5", "메시지 입력", "메시지 입력", 0, 2200, 900, 2300),
            el("e6", "button", "전송", "click", 900, 2200, 1080, 2300));
    }
    private static JSONObject profile(String id, String name) {
        return screen(id, KAKAO, "카카오톡",
            el("e0", "text", name, "", 40, 300, 600, 380),
            el("e1", "button", "1:1 채팅", "click", 0, 2000, 360, 2100),
            el("e2", "button", "보이스톡", "click", 360, 2000, 720, 2100),
            el("e3", "button", "페이스톡", "click", 720, 2000, 1080, 2100),
            el("e4", "button", "선물하기", "click", 0, 2100, 360, 2200));
    }
    private static final JSONObject YTM_HOME = screen("y1", YTM, "YouTube Music",
        el("e0", "text", "홈", "", 40, 100, 300, 180),
        el("e1", "button", "", "click", 900, 100, 1000, 180),
        el("e2", "list", "", "scroll", 0, 200, 1080, 2100),
        el("e3", "view", "빠른 선곡", "click", 0, 300, 1080, 400));
    static { put(YTM_HOME.optJSONArray("elements").optJSONObject(1), "desc", "검색"); }
    private static final JSONObject YTM_SEARCH = screen("y2", YTM, "YouTube Music",
        el("e0", "button", "", "click", 0, 100, 80, 180),
        field("e1", "노래, 앨범, 아티스트 검색", "노래, 앨범, 아티스트 검색", 80, 100, 1000, 180));
    private static final JSONObject YTM_RESULTS = screen("y3", YTM, "YouTube Music",
        el("e0", "button", "", "click", 0, 100, 80, 180),
        field("e1", "노래, 앨범, 아티스트 검색", "한로로", 80, 100, 1000, 180),
        el("e2", "list", "", "scroll", 0, 200, 1080, 2100),
        el("e3", "view", "입춘", "click", 0, 300, 1080, 400));

    private static long now = 1_000;
    private static PhoneNet fresh() { return new PhoneNet(() -> now += 1_000); }
    private static JSONObject tap(JSONObject reading, String element) { return obj("action", "tap", "element", element, "snapshot_id", reading.optString("snapshot_id")); }
    private static void press(PhoneNet net, JSONObject before, String element, boolean routine, JSONObject after) {
        net.learn(before, tap(before, element), PhoneNet.named(before, element), routine, after);
    }
    private static PhoneNet settings() {
        PhoneNet net = fresh();
        net.learn(HOME, obj("action", "open_app", "app", "설정", "fresh", true), "", true, SETTINGS);
        press(net, SETTINGS, "e2", true, DISPLAY);
        net.learn(DISPLAY, obj("action", "back"), "", true, SETTINGS);
        press(net, SETTINGS, "e4", true, CONNECT);
        return net;
    }

    public static void main(String[] args) throws Exception {
        // ── a real phone's rows and tabs ─────────────────────────────────────────────
        check(PhoneNet.named(SETTINGS, "e2").equals("디스플레이"), "a row box is known by the words inside it");
        check(PhoneNet.named(SETTINGS, "e3").equals("디스플레이"), "a text is known by its own words");
        check(PhoneNet.named(SETTINGS, "e9").isEmpty() && PhoneNet.named(SETTINGS, "").isEmpty(), "no element, no name");
        check(PhoneNet.named(YTM_SEARCH, "e1").equals("노래, 앨범, 아티스트 검색"), "a field is known by its hint");
        check(PhoneNet.named(KAKAO_ROOM, "e5").equals("메시지 입력"), "the chat field too, never its typed words");

        // phone_batch's label on a real phone: 채팅 the title and 채팅 the tab's words (a child of the pressable tab) is the tab.
        check("e6".equals(PhoneBatch.find("채팅", CHATS).id()), "the title and the tab of one name: the tab: " + PhoneBatch.find("채팅", CHATS));
        JSONObject twoRows = kakaoTab("t", "채팅", row("e8", "엄마", 300), row("e9", "엄마", 400));
        check(PhoneBatch.find("엄마", twoRows).ambiguous(), "two rows of one name: not guessed");

        PhoneNet net = settings();
        check(net.appCount() == 1 && net.places() == 3, "설정: three places (main, 디스플레이, 연결): " + net.places());
        check(net.ways() == 3, "two presses and a back: " + net.ways());
        List<PhoneNet.Move> way = net.way(SETTINGS, "다크 모드");
        check(way != null && way.size() == 1 && way.get(0).how().equals("tap") && way.get(0).label().equals("디스플레이"), "to 다크 모드 from 설정: press 디스플레이: " + way);
        JSONObject next = net.next(SETTINGS, "다크 모드");
        check(next != null && next.optString("action").equals("tap") && List.of("e2", "e3").contains(next.optString("element")), "next: a tap on 디스플레이's row: " + next);
        check(PhoneNet.said(next, SETTINGS).isEmpty() || PhoneNet.said(next, SETTINGS).contains("디스플레이"), "said names the row");
        way = net.way(DISPLAY, "블루투스");
        check(way != null && way.size() == 2 && way.get(0).how().equals("back") && way.get(1).label().equals("연결"), "디스플레이 → 블루투스: back, then 연결: " + way);
        check(net.next(DISPLAY, "블루투스").optString("action").equals("back"), "next from 디스플레이 is back");
        check(net.way(DISPLAY, "다크 모드") == null, "the control is here: no way (it is scrolled to)");
        check(net.way(DISPLAY, "없는 버튼") == null, "a control never seen: no way");
        check(net.way(HOME, "다크 모드") == null, "a screen of another app: no way");
        check(net.way(screen("x", SET, "설정", el("e0", "text", "개인정보 보호", "", 40, 100, 400, 180), el("e1", "button", "권한 관리자", "click", 0, 300, 1080, 400)), "다크 모드") == null,
            "a screen the map does not know: no way");

        // The first move must be on this very reading.
        JSONObject noRow = screen("s1b", SET, "설정", el("e0", "text", "설정", "", 40, 100, 400, 180), el("e1", "list", "", "scroll", 0, 200, 1080, 2300),
            el("e4", "view", "", "click", 0, 700, 1080, 800), el("e5", "text", "연결", "", 40, 710, 500, 760),
            el("e6", "view", "", "click", 0, 800, 1080, 900), el("e7", "text", "소리 및 진동", "", 40, 810, 500, 860));
        check(net.way(noRow, "다크 모드") == null, "디스플레이 scrolled away: no first move, no way");

        // Typed work is never left behind.
        JSONObject typing = screen("s1c", SET, "설정", el("e0", "text", "설정", "", 40, 100, 400, 180), el("e1", "list", "", "scroll", 0, 200, 1080, 2300),
            el("e2", "view", "", "click", 0, 600, 1080, 700), el("e3", "text", "디스플레이", "", 40, 610, 500, 660),
            el("e4", "view", "", "click", 0, 700, 1080, 800), el("e5", "text", "연결", "", 40, 710, 500, 760),
            el("e6", "view", "", "click", 0, 800, 1080, 900), el("e7", "text", "소리 및 진동", "", 40, 810, 500, 860),
            field("e8", "설정 검색", "다크", 0, 1000, 1080, 1100));
        check(net.way(typing, "다크 모드") != null && net.next(typing, "다크 모드") == null, "a field holding typed words: no move away");
        check(!ScreenClear.keepsWork(YTM_SEARCH), "an empty field reads its hint back as its text: not typing");
        check(ScreenClear.keepsWork(YTM_RESULTS), "a field holding 한로로 is typing");

        // ── what is never a way ─────────────────────────────────────────────────────
        PhoneNet risky = fresh();
        risky.learn(HOME, obj("action", "open_app", "app", "설정"), "", true, SETTINGS);
        press(risky, SETTINGS, "e2", false, DISPLAY);
        check(risky.way(SETTINGS, "다크 모드") == null, "a press the gate did not find routine is never walked forward");
        List<PhoneNet.Move> undo = risky.way(DISPLAY, "연결");
        check(undo != null && undo.size() == 1 && undo.get(0).how().equals("back"), "but back undoes it: " + undo);
        PhoneNet entered = fresh();
        entered.learn(HOME, obj("action", "open_app", "app", "YouTube Music"), "", true, YTM_HOME);
        entered.learn(YTM_HOME, tap(YTM_HOME, "e1"), "검색", true, YTM_SEARCH);
        entered.learn(YTM_SEARCH, obj("action", "press_enter", "element", "e1"), PhoneNet.named(YTM_SEARCH, "e1"), true, YTM_RESULTS);
        check(entered.way(YTM_RESULTS, "빠른 선곡") == null || entered.way(YTM_RESULTS, "빠른 선곡").stream().noneMatch(m -> m.how().equals("enter")),
            "Enter is never part of a way");
        check(entered.way(YTM_SEARCH, "입춘") == null, "results reached only by Enter: no way to them");
        PhoneNet other = fresh();
        other.learn(HOME, tap(HOME, "e0"), "설정", true, SETTINGS);
        check(other.ways() == 0, "a press from another app's screen is no way inside this one");
        other.learn(SETTINGS, obj("action", "scroll_down"), "", true, DISPLAY);
        check(other.ways() == 0, "a scroll is no way");
        other.learn(SETTINGS, obj("action", "tap", "x", 500, "y", 650), "", true, DISPLAY);
        check(other.ways() == 0, "a tap with no words is no way");
        JSONObject loading = copy(DISPLAY); put(loading, "loading", true);
        other.learn(SETTINGS, tap(SETTINGS, "e2"), "디스플레이", true, loading);
        check(other.ways() == 0, "a screen still loading is not learned");

        // ── 카카오톡: tabs, rooms, look-alike pages ───────────────────────────────────────
        PhoneNet kakao = fresh();
        kakao.learn(HOME, obj("action", "open_app", "app", "카카오톡", "fresh", true), "", true, FRIENDS);
        press(kakao, FRIENDS, "e5", true, CHATS);
        check(kakao.places() == 2, "친구 and 채팅 are two places: the selected tab is a child's words on a real phone: " + kakao.places());
        press(kakao, CHATS, "e8", true, KAKAO_ROOM);
        kakao.learn(KAKAO_ROOM, obj("action", "back"), "", true, CHATS);
        press(kakao, CHATS, "e9", true, room("r2", "회사 동료", "내일 회의 몇 시?"));
        kakao.learn(room("r2", "회사 동료", "내일 회의 몇 시?"), obj("action", "back"), "", true, CHATS);
        String saved = kakao.json().toString();
        check(!saved.contains("안녕 잘 지내") && !saved.contains("오늘 저녁") && !saved.contains("내일 회의"), "no message in a room is kept: " + saved);
        check(!saved.contains("3:02"), "no time is kept");
        check(saved.contains("엄마") && saved.contains("메시지 입력"), "a room keeps its name and its field's hint");
        check(kakao.way(CHATS, "메시지 입력") == null, "a way never goes into a room (회사 동료's room has the field too)");
        List<PhoneNet.Move> out = kakao.way(KAKAO_ROOM, "친구");
        check(out != null && out.get(0).how().equals("back"), "out of a room the app came up in: back: " + out);
        // Profiles alike: a way never goes through one person's page for what every page has.
        press(kakao, FRIENDS, "e8", true, profile("p1", "엄마"));
        kakao.learn(profile("p1", "엄마"), obj("action", "back"), "", true, FRIENDS);
        press(kakao, FRIENDS, "e9", true, profile("p2", "회사 동료"));
        kakao.learn(profile("p2", "회사 동료"), obj("action", "back"), "", true, FRIENDS);
        check(kakao.way(CHATS, "보이스톡") == null, "보이스톡 is on every profile: no way through 엄마's page");
        check(kakao.way(FRIENDS, "보이스톡") == null, "nor from 친구");

        // ── what the model is told ──────────────────────────────────────────────────────
        String dark = net.hint("다크 모드 켜 줘");
        check(dark != null && dark.startsWith("그물 · ") && dark.contains("open_app") && dark.contains("디스플레이") && dark.contains("다크 모드"), "다크 모드: open 설정, 디스플레이, 다크 모드: " + dark);
        PhoneNet wifi = settings();
        String wf = wifi.hint("와이파이 꺼 줘");
        check(wf != null && wf.contains("Wi-Fi") && wf.contains("연결"), "와이파이 is Wi-Fi: " + wf);
        check(net.hint("오늘 날씨 어때?") == null, "nothing known: no note");
        check(net.hint("설정 열어 줘") == null, "설정 is too common a word to point at a place");
        String search = entered.hint("유튜브 뮤직에서 한로로 틀어 줘");
        check(search != null && search.contains("set_text") && search.contains("노래, 앨범, 아티스트 검색") && search.contains("press_enter") && search.contains("검색"),
            "the app named: its search, its field, the words left to the model: " + search);
        check(!search.contains("한로로"), "the note never carries the request's own words");
        String mom = kakao.hint("엄마한테 카톡 보내 줘");
        check(mom == null || !mom.contains("메시지 입력") && !mom.contains("전송"), "never a way into a room or a send: " + mom);

        // ── kept and forgotten ──────────────────────────────────────────────────────────
        PhoneNet back = PhoneNet.from(net.json(), null);
        check(back.places() == net.places() && back.ways() == net.ways(), "the file holds the same map");
        check(back.way(DISPLAY, "블루투스").toString().equals(net.way(DISPLAY, "블루투스").toString()), "and the same ways");
        check(!net.changed(), "json() is a save: nothing left to write");
        press(net, SETTINGS, "e6", true, screen("s4", SET, "설정", el("e0", "text", "소리 및 진동", "", 40, 100, 400, 180), el("e1", "button", "벨소리", "click", 0, 300, 1080, 400)));
        check(net.changed(), "a new way is left to write");
        check(PhoneNet.from(new JSONObject(), null).appCount() == 0 && PhoneNet.from(null, null).appCount() == 0, "a missing or empty file is an empty map");
        List<PhoneNet.Summary> sums = kakao.summary();
        check(sums.size() == 1 && sums.get(0).label().equals("카카오톡") && sums.get(0).ways() > 0, "summary per app: " + sums);
        check(!kakao.lines(KAKAO).isEmpty() && kakao.lines(KAKAO).get(0).contains("→"), "lines: screen → press → screen");
        PhoneNet both = PhoneNet.from(net.json(), null);
        both.learn(HOME, obj("action", "open_app", "app", "카카오톡"), "", true, FRIENDS);
        check(both.appCount() == 2, "two apps");
        both.forget(KAKAO);
        check(both.appCount() == 1 && both.changed(), "forget one app");
        both.forget(null);
        check(both.appCount() == 0, "forget all");

        // ── caps on memory, not on use ─────────────────────────────────────────────────
        PhoneNet many = fresh();
        for (int i = 0; i < PhoneNet.PLACES + 20; i++) {
            JSONObject a = screen("a" + i, SET, "설정", el("e0", "text", "페이지 가" + (char) ('가' + i), "", 0, 100, 400, 180), el("e1", "button", "다음 " + (char) ('가' + i), "click", 0, 300, 400, 400));
            JSONObject b = screen("b" + i, SET, "설정", el("e0", "text", "페이지 나" + (char) ('가' + i), "", 0, 100, 400, 180), el("e1", "button", "끝 " + (char) ('가' + i), "click", 0, 300, 400, 400));
            press(many, a, "e1", true, b);
        }
        check(many.places() <= PhoneNet.PLACES, "an app keeps at most " + PhoneNet.PLACES + " places: " + many.places());

        // ── PhoneBatch walks the map after open_app (a detour, then the control) ─────────
        PhoneNet walk = settings();
        JSONObject[] at = {SETTINGS};
        List<String> did = new java.util.ArrayList<>();
        PhoneAgent.Tools tools = (name, a) -> {
            if (name.equals("phone_screen")) return at[0];
            did.add(a.optString("action") + ":" + a.optString("element"));
            if (a.optString("action").equals("open_app")) { at[0] = DISPLAY; return obj("ok", true, "screen_after", DISPLAY); }
            if (a.optString("action").equals("back")) { at[0] = SETTINGS; return obj("ok", true, "screen_after", SETTINGS); }
            if (at[0] == SETTINGS && List.of("e2", "e3").contains(a.optString("element"))) { at[0] = DISPLAY; return obj("ok", true, "screen_after", DISPLAY); }
            if (at[0] == SETTINGS && List.of("e4", "e5").contains(a.optString("element"))) { at[0] = CONNECT; return obj("ok", true, "screen_after", CONNECT); }
            return obj("ok", true, "screen_after", at[0]);
        };
        JSONObject batch = obj("steps", arr(obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "블루투스")));
        JSONObject ran = PhoneBatch.run(batch, HOME, tools, () -> {}, ms -> {}, walk);
        check(did.contains("back:") && did.stream().anyMatch(d -> d.equals("tap:e4") || d.equals("tap:e5")), "설정 came up on 디스플레이: back, 연결, then 블루투스: " + did + " " + ran);
        check(ran.toString().contains("그물"), "the batch says it went by the map: " + ran);
        did.clear(); at[0] = SETTINGS;
        JSONObject noOpen = PhoneBatch.run(obj("steps", arr(obj("action", "tap", "target", "다크 모드"))), SETTINGS, tools, () -> {}, ms -> {}, walk);
        check(!did.contains("tap:e2") && !did.contains("tap:e3"), "no detour unless the app was just opened (a step mid-task stays where the model put it): " + did + " " + noOpen);

        round5();
        round6();
        System.out.println("PhoneNetRegression: " + checks + " checks passed");
    }
    private static final JSONObject KAKAO_ROOM = room("r1", "엄마", "오늘 저녁 뭐 먹어?");

    // ── 폰월드 5라운드: Android's permission dialog, a screen the map has no way through, the keyboard's first back ─────────
    private static final String PERMS = "com.android.permissioncontroller";
    private static JSONObject permissionAsk(boolean ids) {
        JSONObject allow = el("e2", "button", "앱 사용 중에만 허용", "click", 100, 1100, 980, 1200), deny = el("e3", "button", "허용 안함", "click", 100, 1220, 980, 1320);
        if (ids) { put(allow, "vid", PERMS + ":id/permission_allow_foreground_only_button"); put(deny, "vid", PERMS + ":id/permission_deny_button"); }
        return screen("pa" + ids, PERMS, "권한 컨트롤러", el("e0", "text", "카카오톡에서 알림을 보내도록 허용하시겠습니까?", "", 100, 900, 980, 1000),
            el("e1", "button", "허용", "click", 100, 1000, 980, 1100), allow, deny);
    }
    private static final JSONObject PRIVACY = screen("s5", SET, "설정", el("e0", "text", "개인정보 보호", "", 40, 100, 400, 180),
        el("e1", "button", "권한 관리자", "click", 0, 300, 1080, 400));
    /** A fake phone for one batch: answers to open_app (in turn), back (in turn) and taps by element, all recorded in did. */
    private static PhoneAgent.Tools phone(JSONObject[] at, List<String> did, List<JSONObject> opens, List<JSONObject> backs, java.util.Map<String, JSONObject> taps) {
        return (name, a) -> {
            if (name.equals("phone_screen")) return at[0];
            String action = a.optString("action");
            did.add(action + ":" + a.optString("element"));
            JSONObject to = action.equals("open_app") && !opens.isEmpty() ? opens.remove(0)
                : action.equals("back") && !backs.isEmpty() ? backs.remove(0)
                : action.equals("tap") ? taps.getOrDefault(at[0].optString("snapshot_id") + ":" + a.optString("element"), at[0]) : at[0];
            at[0] = to;
            return obj("ok", true, "screen_after", to);
        };
    }
    private static java.util.Map<String, JSONObject> settingsTaps() {
        return new java.util.HashMap<>(java.util.Map.of("s1:e2", DISPLAY, "s1:e3", DISPLAY, "s1:e4", CONNECT, "s1:e5", CONNECT));
    }
    static void round5() throws Exception {
        check(ScreenClear.permissionAsk(permissionAsk(true)), "Android's permission dialog, by its buttons' ids");
        check(ScreenClear.permissionAsk(permissionAsk(false)), "and by its 허용 안함 with no ids");
        check(ScreenClear.permissionAsk(screen("pg", "com.google.android.permissioncontroller", "", el("e0", "button", "Allow", "click", 0, 900, 1080, 1000),
            el("e1", "button", "Don’t allow", "click", 0, 1000, 1080, 1100))), "Google's permission controller in English");
        check(!ScreenClear.permissionAsk(screen("ka", KAKAO, "카카오톡", el("e0", "text", "알림을 허용하시겠어요?", "", 0, 900, 1080, 1000),
            el("e1", "button", "허용", "click", 0, 1000, 540, 1100), el("e2", "button", "허용 안함", "click", 540, 1000, 1080, 1100))), "an app's own ask is not Android's dialog");
        check(!ScreenClear.permissionAsk(screen("pp", PERMS, "권한 컨트롤러", el("e0", "text", "앱 권한", "", 40, 100, 400, 180),
            el("e1", "view", "카메라", "click", 0, 300, 1080, 400), el("e2", "view", "위치", "click", 0, 400, 1080, 500))), "the permission controller's settings pages are no dialog");
        check(!ScreenClear.permissionAsk(null) && !ScreenClear.permissionAsk(SETTINGS), "nothing, or a plain screen");

        PhoneNet seen = settings();
        check(seen.strange(PRIVACY, "다크 모드"), "a 설정 page the map never saw: strange");
        check(!seen.strange(SETTINGS, "다크 모드") && !seen.strange(DISPLAY, "블루투스") && !seen.strange(CONNECT, "다크 모드"), "places the map has ways through: not strange");
        check(!seen.strange(FRIENDS, "엄마"), "an app the map has no way through: never strange (back would lead nowhere known either)");
        check(!seen.strange(HOME, "설정") && !seen.strange(null, "다크 모드"), "the launcher or nothing: no");
        seen.learn(HOME, obj("action", "open_app", "app", "설정"), "", true, PRIVACY);
        check(seen.strange(PRIVACY, "다크 모드"), "seen only as where the app came up, no way in or out: still strange");
        check(!seen.strange(PRIVACY, "권한 관리자"), "but not when it holds the target");

        // The batch backs out of the permission dialog at once (no wait), grants nothing, and goes on.
        JSONObject[] at = {HOME};
        List<String> did = new java.util.ArrayList<>();
        long[] slept = {0};
        JSONObject ran = PhoneBatch.run(obj("steps", arr(obj("action", "open_app", "app", "카카오톡"), obj("action", "tap", "target", "엄마"))), HOME,
            phone(at, did, new java.util.ArrayList<>(List.of(permissionAsk(true))), new java.util.ArrayList<>(List.of(FRIENDS)), new java.util.HashMap<>()),
            () -> {}, ms -> slept[0] += ms, null);
        check(did.equals(List.of("open_app:", "back:", "tap:e8")), "open, back out of the dialog, then 엄마: " + did);
        check(slept[0] < PhoneBatch.TARGET_WAIT_MS && ran.toString().contains("permission dialog backed out of"), "no wait for it and it says so: " + slept[0] + " " + ran);

        // Up on a 설정 page the map has no way through: back toward known ground, then the map's way.
        at[0] = HOME; did.clear();
        ran = PhoneBatch.run(obj("steps", arr(obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "다크 모드"))), HOME,
            phone(at, did, new java.util.ArrayList<>(List.of(PRIVACY)), new java.util.ArrayList<>(List.of(SETTINGS)), settingsTaps()), () -> {}, ms -> {}, settings());
        check(did.size() == 4 && did.get(1).equals("back:") && List.of("tap:e2", "tap:e3").contains(did.get(2)) && at[0] == DISPLAY, "back, 디스플레이, 다크 모드: " + did);
        check(ran.toString().contains("그물 뒤로"), "it says it backed out of a screen it did not know: " + ran);

        // That back left the app (the page was the app's first): the app is opened again, and the way goes on from there.
        at[0] = HOME; did.clear();
        ran = PhoneBatch.run(obj("steps", arr(obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "다크 모드"))), HOME,
            phone(at, did, new java.util.ArrayList<>(List.of(PRIVACY, SETTINGS)), new java.util.ArrayList<>(List.of(HOME)), settingsTaps()), () -> {}, ms -> {}, settings());
        check(did.stream().filter(d -> d.equals("open_app:")).count() == 2 && at[0] == DISPLAY, "back went home: open 설정 again, then the way: " + did);
        check(ran.toString().contains("앱 다시 열기"), "and says so: " + ran);
        // Opened again on the same strange page: once only, no going round between it and the home screen.
        at[0] = HOME; did.clear();
        PhoneBatch.run(obj("steps", arr(obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "다크 모드"))), HOME,
            phone(at, did, new java.util.ArrayList<>(List.of(PRIVACY, PRIVACY, PRIVACY, PRIVACY)), new java.util.ArrayList<>(List.of(HOME, HOME, HOME)), settingsTaps()),
            () -> {}, ms -> {}, settings());
        check(did.stream().filter(d -> d.equals("open_app:")).count() == 2 && did.stream().filter(d -> d.equals("back:")).count() == 1, "reopened once: " + did);

        // A back that left the screen as it was (the keyboard was up and took it): once more, then the way.
        at[0] = HOME; did.clear();
        ran = PhoneBatch.run(obj("steps", arr(obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "블루투스"))), HOME,
            phone(at, did, new java.util.ArrayList<>(List.of(DISPLAY)), new java.util.ArrayList<>(List.of(DISPLAY, SETTINGS)), settingsTaps()), () -> {}, ms -> {}, settings());
        check(did.stream().filter(d -> d.equals("back:")).count() == 2 && List.of("tap:e4", "tap:e5").contains(did.get(3)) && at[0] == CONNECT, "back, back, 연결, 블루투스: " + did);
        // But only once: a back that never moves is not walked again and again.
        at[0] = HOME; did.clear();
        PhoneBatch.run(obj("steps", arr(obj("action", "open_app", "app", "설정"), obj("action", "tap", "target", "블루투스"))), HOME,
            phone(at, did, new java.util.ArrayList<>(List.of(DISPLAY)), new java.util.ArrayList<>(List.of(DISPLAY, DISPLAY, DISPLAY, DISPLAY)), settingsTaps()), () -> {}, ms -> {}, settings());
        check(did.stream().filter(d -> d.equals("back:")).count() == 2, "a back that goes nowhere: twice at most: " + did);
    }

    // ── 6라운드 (실패 뒤 회복): an update moved 다크 모드 from 디스플레이's list into 화면 모드 ───────────────────────────────
    private static final JSONObject DISPLAY_NOW = screen("s6", SET, "설정",
        el("e0", "text", "디스플레이", "", 40, 100, 400, 180),
        el("e1", "button", "", "click", 0, 100, 40, 180),
        el("e2", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e3", "view", "", "click", 0, 600, 1080, 700),
        el("e4", "text", "화면 모드", "", 40, 610, 500, 660),
        el("e6", "view", "", "click", 0, 700, 1080, 800),
        el("e7", "text", "밝기", "", 40, 710, 500, 760));
    private static final JSONObject MODE = screen("s7", SET, "설정",
        el("e0", "text", "화면 모드", "", 40, 100, 400, 180),
        el("e1", "button", "", "click", 0, 100, 40, 180),
        el("e2", "list", "", "scroll", 0, 200, 1080, 2300),
        el("e3", "view", "", "click", 0, 600, 1080, 700),
        el("e4", "text", "라이트", "", 40, 610, 500, 660),
        el("e5", "view", "", "click", 0, 700, 1080, 800),
        el("e6", "text", "다크 모드", "", 40, 710, 500, 760),
        el("e7", "switch", "", "click", 900, 710, 1040, 760));
    static void round6() throws Exception {
        PhoneNet net = settings();
        // After the update: 설정 → 디스플레이 (no 다크 모드 in its list now) → 화면 모드, where it is.
        net.learn(CONNECT, obj("action", "back"), "", true, SETTINGS);
        press(net, SETTINGS, "e2", true, DISPLAY_NOW);
        press(net, DISPLAY_NOW, "e3", true, MODE);
        List<PhoneNet.Move> way = net.way(SETTINGS, "다크 모드");
        check(way != null && way.size() == 2 && way.get(0).label().equals("디스플레이") && way.get(1).label().equals("화면 모드"),
            "from 설정: 디스플레이, then 화면 모드 (where it was seen last), not 디스플레이's list from before: " + way);
        way = net.way(DISPLAY_NOW, "다크 모드");
        check(way != null && way.size() == 1 && way.get(0).label().equals("화면 모드"), "on 디스플레이 it is no longer scrolled to: 화면 모드: " + way);
        check(net.way(MODE, "다크 모드") == null, "on 화면 모드 it is here");
        JSONObject next = net.next(DISPLAY_NOW, "다크 모드");
        check(next != null && List.of("e3", "e4").contains(next.optString("element")), "next: 화면 모드's row: " + next);
        String hint = net.hint("다크 모드 켜 줘");
        check(hint != null && hint.contains("\"화면 모드\"") && hint.indexOf("디스플레이") < hint.indexOf("화면 모드"), "the note goes the new way: " + hint);
        // Kept in the saved map, and read back.
        PhoneNet again = PhoneNet.from(net.json(), () -> now += 1_000);
        way = again.way(DISPLAY_NOW, "다크 모드");
        check(way != null && way.size() == 1 && way.get(0).label().equals("화면 모드"), "the times are saved with the map: " + way);
        check(net.json().toString().contains("seen_at"), "saved as seen_at");
        // A map saved before 6라운드 (no times): each row as seen on its page's last visit; it loads and still goes somewhere.
        JSONObject old = net.json();
        JSONArray apps = old.optJSONArray("apps");
        for (int i = 0; i < apps.length(); i++) { JSONArray places = apps.optJSONObject(i).optJSONArray("places"); for (int k = 0; k < places.length(); k++) places.optJSONObject(k).remove("seen_at"); }
        PhoneNet before = PhoneNet.from(old, () -> now += 1_000);
        check(before.places() == net.places() && before.way(SETTINGS, "다크 모드") != null, "an old map loads with its ways");
        // A control on two pages at once (엄마 on 친구 and on 채팅): the page it was last seen on; both stay known.
        PhoneNet kakao = fresh();
        kakao.learn(HOME, obj("action", "open_app", "app", "카카오톡", "fresh", true), "", true, FRIENDS);
        press(kakao, FRIENDS, "e5", true, CHATS);
        check(kakao.way(FRIENDS, "엄마") != null && kakao.way(FRIENDS, "엄마").get(0).label().equals("채팅"), "seen last on 채팅: " + kakao.way(FRIENDS, "엄마"));
        check(kakao.way(CHATS, "엄마") == null, "on 채팅: here");
        check(kakao.way(FRIENDS, "회사 동료") != null, "the same for each row");
    }
}
