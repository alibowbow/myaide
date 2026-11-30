package dev.jun.gyeot.core;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * 빠른 설정 다크 모드 (준: "휴대폰 다크모드로 바꾸는게 안돼"): the words that ask for it on the phone (LocalAnswers: 다크 테마, 해제,
 * 라이트 모드로 = off, never "라이트 켜" or "화면 어둡게"), a tile's words as One UI reads them (the state first, a label under a
 * clickable box with no words, the tile on another page: QuickPanel), 디스플레이 settings' 다크 and not "다크 모드 설정", and
 * the answer: never done unless the phone was seen as asked, a failure says why and the one tap forward. Run by tools/build.py.
 */
final class QuickToggleRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 11, 30, 21, 5, 0, 0, ZoneId.of("Asia/Seoul"));
    static final QuickToggles.Toggle DARK = QuickToggles.of("dark");

    public static void main(String[] args) throws Exception {
        words();
        tiles();
        panel();
        settings();
        answers();
        System.out.println("Quick toggle regression checks passed: " + checked);
    }

    /** What 준 says, answered on the phone at once with the very tool the brain would call. */
    private static void words() {
        String[][] dark = {
            {"다크모드 켜", "true"}, {"다크 모드로 바꿔 줘", "true"}, {"휴대폰 다크모드로 바꿔줘", "true"}, {"폰 다크 모드로 전환해 줘", "true"},
            {"다크 테마 켜 줘", "true"}, {"어두운 모드로 바꿔 줘", "true"}, {"다크 모드로 변경해 줘", "true"}, {"다크모드 켜 둬", "true"},
            {"다크 모드 꺼", "false"}, {"다크 모드 꺼 줘", "false"}, {"다크모드 해제해 줘", "false"}, {"다크 모드 해제", "false"},
            {"라이트 모드로 바꿔 줘", "false"}, {"라이트 모드로 해 줘", "false"}, {"라이트모드로 전환", "false"}, {"밝은 테마로 바꿔 줘", "false"},
        };
        for (String[] d : dark) {
            LocalAnswers.Answer a = LocalAnswers.of(d[0], NOW, null);
            check(a != null && a.act() != null, "answered on the phone: " + d[0]);
            same("phone_setting", a.act().optString("tool"), d[0]);
            same("dark", a.act().optString("setting"), d[0]);
            same(Boolean.parseBoolean(d[1]), a.act().optBoolean("on"), d[0] + " on");
        }
        // Not dark mode: a light ("라이트 켜"), the brightness ("화면 좀 어둡게 해 줘" is the brain's brightness).
        for (String other : new String[]{"라이트 켜 줘", "화면 좀 어둡게 해 줘", "어둡게 해 줘", "다크 초콜릿 사 줘"}) {
            LocalAnswers.Answer a = LocalAnswers.of(other, NOW, null);
            check(a == null || a.act() == null || !"phone_setting".equals(a.act().optString("tool")), "not a quick setting: " + other);
        }
        // The main chat offers quick_setting only when the words ask to switch one (QuickWorkTools).
        for (String ask : new String[]{"휴대폰 다크모드로 바꿔 줄래?", "라이트 모드로 해 줘", "다크 모드 좀 켜 주세요", "블루투스 꺼 줘"}) check(QuickToggles.asks(ask), "asks: " + ask);
        for (String talk : new String[]{"다크 모드가 뭐야?", "오늘 날씨 어때", "이 코드 바꿔 줘", ""}) check(!QuickToggles.asks(talk), "does not ask: " + talk);
        // The others still go as before.
        same(false, LocalAnswers.of("블루투스 꺼", NOW, null).act().optBoolean("on"), "블루투스 꺼");
        same("battery_saver", LocalAnswers.of("절전 모드 켜 줘", NOW, null).act().optString("setting"), "절전 모드");
    }

    /** A tile's words: the name with its state before or after it, or in another order. */
    private static void tiles() {
        for (String w : new String[]{"다크 모드", "다크 모드, 꺼짐", "꺼짐, 다크 모드", "다크 모드 꺼짐", "다크 모드, 사용 안 함, 스위치", "Dark mode, Off", "Off, Dark mode",
                "Dark theme, On at sunset", "어두운 테마", "다크 모드, 일몰 시 켜기"})
            check(QuickToggles.names(DARK, w), "names the dark tile: " + w);
        for (String w : new String[]{"편안하게 화면 보기", "절전 모드", "Night Light", "", "꺼짐", "밝기"})
            check(!QuickToggles.names(DARK, w), "not the dark tile: " + w);
        same(Boolean.FALSE, QuickToggles.state("꺼짐, 다크 모드"), "off first");
        same(Boolean.FALSE, QuickToggles.state("Off, Dark mode"), "English off first");
        same(Boolean.TRUE, QuickToggles.state("다크 모드, 켜짐"), "on after");
        same(Boolean.FALSE, QuickToggles.state("다크 모드, 사용 안 함"), "사용 안 함");
        same(null, QuickToggles.state("Location"), "no state in 'Location'");
        same(null, QuickToggles.state("다크 모드"), "no state");
        same(Boolean.FALSE, QuickToggles.state("다크 모드 꺼짐"), "state after the name, no comma");
        // A schedule after the name is not the state (stock Android's secondary label; the old ",on" test read it as on).
        same(null, QuickToggles.state("Dark theme, On at sunset"), "a schedule is not a state");
        same(null, QuickToggles.state("다크 모드, 일몰 시 켜짐"), "a Korean schedule is not a state");
        same(Boolean.TRUE, QuickToggles.night(0x21), "dark uiMode");
        same(Boolean.FALSE, QuickToggles.night(0x11), "light uiMode");
        same(null, QuickToggles.night(0x01), "undefined uiMode");
    }

    // ── One UI's quick panel as accessibility shows it ──
    private static QuickPanel.Node n(String text, String desc, boolean click, boolean visible, int[] box, QuickPanel.Node... kids) {
        return new QuickPanel.Node(text, desc, null, click, true, visible, false, false, false, box, List.of(kids), text != null ? text : desc);
    }
    private static QuickPanel.Node scroll(int[] box, QuickPanel.Node... kids) { return new QuickPanel.Node(null, null, null, false, true, true, true, false, false, box, List.of(kids), "scroll" + box[0] + box[1]); }
    /** One UI's tile: a clickable box without words, its icon, its label (and state). */
    private static QuickPanel.Node tile(String label, String state, boolean visible, int x) {
        int[] box = {x, 560, x + 230, 800};
        return state == null ? n(null, null, true, visible, box, n(null, null, false, visible, box), n(label, null, false, visible, box))
            : n(null, null, true, visible, box, n(null, null, false, visible, box), n(label, null, false, visible, box), n(state, null, false, visible, box));
    }
    private static void panel() {
        // The label under a clickable box with no words: the box is what is tapped, its state from the words under it.
        QuickPanel.Node box = tile("다크 모드", "꺼짐", true, 540);
        QuickPanel.Node page1 = n(null, null, false, true, new int[]{0, 540, 1080, 1400}, tile("소리", null, true, 40), tile("자동 회전", null, true, 290), box);
        QuickPanel.Node root = scroll(new int[]{0, 0, 1080, 2340}, n("12:30", null, false, true, new int[]{40, 60, 300, 140}), page1);
        QuickPanel.Hit hit = QuickPanel.find(DARK, root);
        check(hit != null, "found under its box");
        check(hit.target() == box, "the box is tapped, not the label: " + hit.target());
        check(hit.visible() && hit.usable(), "shown and usable");
        same(Boolean.FALSE, hit.state(), "its state from the words in the box");
        // The page of tiles is clickable as a whole (a container): never the target for one tile.
        QuickPanel.Node bare = n("다크 모드", null, false, true, new int[]{540, 560, 770, 800});
        QuickPanel.Node clickablePage = n(null, null, true, true, new int[]{0, 540, 1080, 1400}, n("소리", null, false, true, new int[]{40, 560, 270, 800}),
            n("자동 회전", null, false, true, new int[]{290, 560, 520, 800}), n("손전등", null, false, true, new int[]{790, 560, 1020, 800}), n("비행기 탑승 모드", null, false, true, new int[]{40, 820, 270, 1060}), bare);
        QuickPanel.Hit loose = QuickPanel.find(DARK, scroll(new int[]{0, 0, 1080, 2340}, clickablePage));
        check(loose != null && loose.target() == null && loose.tap() == bare, "a container holding many tiles is not the tile: tapped where its label is");
        // The state first, in a stock switch's description.
        QuickPanel.Node sw = new QuickPanel.Node(null, "꺼짐, 다크 모드", null, true, true, true, false, true, true, new int[]{540, 560, 770, 800}, List.of(), "sw");
        QuickPanel.Hit first = QuickPanel.find(DARK, scroll(new int[]{0, 0, 1080, 2340}, sw));
        check(first != null && first.target() == sw, "state words first still name it");
        same(Boolean.TRUE, first.state(), "a switch says its state by checked");
        // The tile on page 2, behind the panel's own scroll view: the pager of tiles (innermost) is turned, forward.
        QuickPanel.Node hidden = tile("다크 모드", null, false, 1080 + 40);
        QuickPanel.Node pages = scroll(new int[]{0, 540, 1080, 1400}, n(null, null, false, true, new int[]{0, 540, 1080, 1400}, tile("소리", null, true, 40)),
            n(null, null, false, false, new int[]{1080, 540, 2160, 1400}, hidden));
        QuickPanel.Node outer = scroll(new int[]{0, 0, 1080, 2340}, n("12:30", null, false, true, new int[]{40, 60, 300, 140}), pages);
        QuickPanel.Hit away = QuickPanel.find(DARK, outer);
        check(away != null && !away.visible(), "found off the page");
        check(away.pager() == pages, "its pager is the pager of tiles, not the panel's scroll view");
        same(1, QuickPanel.toward(away.pager(), away.tap()), "turned forward");
        same(-1, QuickPanel.toward(away.pager(), n(null, null, true, false, new int[]{-1080, 560, -850, 800})), "turned back to a page before");
        List<QuickPanel.Node> order = QuickPanel.pagers(outer);
        check(order.size() == 2 && order.get(0) == pages, "pagers innermost first: " + order.size());
        // A tile shown beats the same words off the page.
        QuickPanel.Node shownTile = tile("다크 모드", null, true, 540);
        QuickPanel.Hit pick = QuickPanel.find(DARK, scroll(new int[]{0, 0, 1080, 2340}, n(null, null, false, false, new int[]{1080, 540, 2160, 1400}, tile("다크 모드", null, false, 1120)), shownTile));
        check(pick != null && pick.target() == shownTile, "the shown tile first");
        // Nothing named it: none (the panel is turned, then 디스플레이 settings).
        check(QuickPanel.find(DARK, scroll(new int[]{0, 0, 1080, 2340}, tile("소리", null, true, 40), tile("편안하게 화면 보기", null, true, 290))) == null, "no dark tile");
        List<String> words = QuickPanel.shown(outer, true, 14);
        check(words.contains("소리") && words.contains("12:30") && !words.contains("다크 모드"), "the words shown, for the log: " + words);
    }

    /** 디스플레이 settings: Samsung's 라이트 | 다크, never 다크 모드 설정; stock Android's 어두운 테마 row. */
    private static void settings() {
        QuickPanel.Node light = n(null, null, true, true, new int[]{60, 300, 500, 900}, n("라이트", null, false, true, new int[]{60, 800, 500, 860}));
        QuickPanel.Node darkChoice = n(null, null, true, true, new int[]{580, 300, 1020, 900}, n("다크", null, false, true, new int[]{580, 800, 1020, 860}));
        QuickPanel.Node more = n(null, null, true, true, new int[]{0, 940, 1080, 1100}, n("다크 모드 설정", null, false, true, new int[]{60, 960, 1000, 1040}));
        QuickPanel.Node samsung = scroll(new int[]{0, 200, 1080, 2340}, light, darkChoice, more);
        QuickPanel.Hit on = QuickPanel.choice(true, samsung), off = QuickPanel.choice(false, samsung);
        check(on != null && on.target() == darkChoice, "다크 for on");
        check(off != null && off.target() == light, "라이트 for off");
        same(-1, QuickToggles.choice("다크 모드 설정", true), "다크 모드 설정 opens another page");
        QuickPanel.Node row = n(null, null, true, true, new int[]{0, 1200, 1080, 1360}, n("어두운 테마", null, false, true, new int[]{60, 1220, 900, 1300}));
        QuickPanel.Node stock = scroll(new int[]{0, 200, 1080, 2340}, n(null, null, true, true, new int[]{0, 300, 1080, 460}, n("밝기 수준", null, false, true, new int[]{60, 320, 900, 400})), row);
        check(QuickPanel.choice(true, stock).target() == row && QuickPanel.choice(false, stock).target() == row, "stock's switch row either way");
    }

    /** What is said: done only when seen; a failure says why and the way forward; already so says so. */
    private static void answers() throws Exception {
        DeviceActions.Action on = DeviceActions.quick("dark", true), off = DeviceActions.quick("dark", false);
        JSONObject done = DeviceActions.quickResult(on, new QuickToggles.Done(true, true, QuickToggles.PANEL, "", "", ""));
        check(done.optBoolean("ok"), "done");
        same("다크 모드로 바꿨어요.", done.optString("say"), "done, in the assistant's words");
        same("다크 모드로 바꿨어.", done.optString("casual"), "done, in 퍼레's");
        same("on", done.optString("state"), "state");
        same("이미 라이트 모드예요.", DeviceActions.quickResult(off, new QuickToggles.Done(true, false, QuickToggles.ALREADY, "", "", "")).optString("say"), "already light");
        same("이미 다크 모드야.", DeviceActions.quickResult(on, new QuickToggles.Done(true, true, QuickToggles.ALREADY, "", "", "")).optString("casual"), "already dark");
        String elsewhere = DeviceActions.quickResult(on, new QuickToggles.Done(true, true, QuickToggles.SETTINGS, "", "", "")).optString("say");
        check(elsewhere.contains("디스플레이 설정") && elsewhere.contains("다크 모드로 바꿨어요"), "done in 디스플레이 settings says where: " + elsewhere);
        JSONObject failed = DeviceActions.quickResult(on, QuickToggles.Done.failed("빠른 설정에 ‘다크 모드’ 타일이 없어요. 디스플레이 설정에서도 ‘다크’ 항목을 못 찾아서 그 화면을 열어 뒀어요", "소리 / 자동 회전", QuickToggles.FIX_DISPLAY));
        check(!failed.optBoolean("ok"), "not done");
        same("display", failed.optString("fix"), "the way forward");
        String say = failed.optString("say");
        check(say.startsWith("다크 모드를 바꾸지 못했어요.") && say.contains("타일이 없어요") && say.contains("‘다크’를 누르면 돼요"), "why and the way: " + say);
        check(!say.contains("켤게요") && !say.contains("켰어요"), "never said done: " + say);
        String noControl = DeviceActions.quickResult(on, QuickToggles.Done.failed("접근성의 ‘" + Brand.NAME + " 폰 조작’이 꺼져 있어서 직접 바꿀 수 없어요", "", QuickToggles.FIX_ACCESSIBILITY)).optString("casual");
        check(noControl.contains("폰 조작") && noControl.contains("켜 주면"), "the accessibility switch as the way: " + noControl);
        String pressed = DeviceActions.quickResult(DeviceActions.quick("nfc", null), new QuickToggles.Done(true, null, QuickToggles.PANEL, "", "", "")).optString("say");
        check(pressed.contains("눌렀어요") && !pressed.contains("켰") && !pressed.contains("껐"), "a tile whose state is not read is said as pressed: " + pressed);
        JSONObject started = DeviceActions.quickStarted(on);
        check(started.optString("say").contains("바꾸는 중") && !started.optString("say").contains("켰"), "started is not done: " + started);
    }
}
