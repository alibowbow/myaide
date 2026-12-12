package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 매크로 (core/Macros): what a recording's accessibility events become (an app opened from the home screen is one open step,
 * typing in a field one step, a password never kept, a banking app's steps left out, a payment button a stop), how a step's
 * control is found again on a changed screen (words and view id first, a changed count or spacing still matches, its place
 * only as a last resort, a field only a field), the words that start, end and run one, what a run nobody watches asks
 * first, the plain line a run that stopped says, the steps of a phone job learned, and how they are kept; and the routes a
 * voice phone task that worked leaves (a blank its words fill, found again by the same kind of words). Run by tools/build.py.
 */
final class MacrosRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final String OWN = "dev.jun.gyeot", LAUNCHER = "com.sec.android.app.launcher", KAKAO_T = "com.kakao.taxi", KAKAO = "com.kakao.talk", BANK = "com.kbstar.kbbank";
    static final int[] PHONE = {1080, 2340};

    public static void main(String[] args) {
        recording();
        keeping();
        finding();
        words();
        safety();
        lines();
        learned();
        repair();
        everywhere();
        routes();
        switches();
        strangers();
        permission();
        round6();
        System.out.println("Macros regression checks passed: " + checked);
    }

    static Macros.Target t(String text, String vid, int l, int top, int r, int b) { return new Macros.Target(vid, text, "", "", "android.widget.Button", "button", 0, new int[]{l, top, r, b}, PHONE, false, null); }
    static Macros.Target field(String hint, String vid, int top) { return new Macros.Target(vid, "", "", hint, "android.widget.EditText", "input", 0, new int[]{40, top, 1040, top + 140}, PHONE, true, null); }
    static Macros.Recording rec(String front) { return new Macros.Recording(Set.of(OWN, "com.android.systemui", "com.samsung.android.honeyboard"), LAUNCHER::equals, front, front.isEmpty() ? "" : "카카오T", 0); }

    static void recording() {
        // Started from this app: the home screen, then 카카오T from its icon, a tap, a field typed into letter by letter.
        Macros.Recording r = rec(OWN);
        r.window(LAUNCHER, "Launcher", "One UI 홈", 500);
        r.click(LAUNCHER, t("카카오T", "", 100, 100, 200, 200), false, 900); // the icon itself is no step
        r.window(KAKAO_T, "MainActivity", "카카오T", 1200);
        r.click(KAKAO_T, t("주차", "com.kakao.taxi:id/tab_parking", 0, 2200, 200, 2340), false, 3000);
        r.click(KAKAO_T, field("차량번호", "com.kakao.taxi:id/plate", 600), false, 4000);
        r.typed(KAKAO_T, field("차량번호", "com.kakao.taxi:id/plate", 600), "12", false, 4500);
        r.typed(KAKAO_T, field("차량번호", "com.kakao.taxi:id/plate", 600), "12가3456", false, 6000);
        r.click(OWN, t("끝", "", 0, 0, 10, 10), false, 6100); // our own bar: never a step
        Macros.Result done = r.finish();
        List<Macros.Step> s = done.steps();
        same(3, s.size(), "open, tap, type (the home screen and the tap that focused the field are no steps)");
        same(Macros.OPEN, s.get(0).kind(), "an app from the home screen is an open step"); same(KAKAO_T, s.get(0).app(), "its package"); same("카카오T", s.get(0).text(), "its name");
        same(Macros.TAP, s.get(1).kind(), "the tap"); same("주차", s.get(1).target().text(), "its label");
        same(Macros.TYPE, s.get(2).kind(), "typing is one step"); same("12가3456", s.get(2).text(), "the whole text at the end");
        check(s.get(2).target().edit() && s.get(2).target().text().isEmpty(), "a field's target never keeps its typed value");
        same(1800L, s.get(1).gap(), "the time since the step before, for patience");
        same("", done.note(), "nothing left out");

        // A password, and an OTP field by its hint: never kept, and the run stops there.
        Macros.Recording secret = rec(KAKAO_T);
        secret.typed(KAKAO_T, field("비밀번호", "pw", 600), "hunter2", true, 100);
        secret.typed(KAKAO_T, field("인증번호 6자리", "code", 900), "123456", false, 200);
        List<Macros.Step> ss = secret.finish().steps();
        check(ss.get(1).secret() && ss.get(1).text().isEmpty(), "a password field (Android says so) is never kept");
        check(ss.get(2).secret() && ss.get(2).text().isEmpty(), "a code field (its hint) is never kept either");
        check(!secret.finish().note().isEmpty(), "the save says so");

        // A banking app: its steps are not kept, and opening it is a stop.
        Macros.Recording bank = rec(KAKAO_T);
        bank.click(KAKAO_T, t("내 정보", "", 0, 0, 100, 100), false, 100);
        bank.window(LAUNCHER, "", "", 200);
        bank.window(BANK, "Main", "KB국민은행", 300);
        bank.click(BANK, t("이체", "", 0, 0, 100, 100), false, 400);
        bank.typed(BANK, field("받는 분 계좌", "acct", 300), "123-456", false, 500);
        Macros.Result banked = bank.finish();
        check(banked.money() && banked.dropped() == 2, "the banking app's tap and typing are left out: " + banked.dropped());
        Macros.Step bankOpen = banked.steps().get(banked.steps().size() - 1);
        check(Macros.OPEN.equals(bankOpen.kind()) && bankOpen.stop(), "opening it is kept as a stop");
        check(banked.note().contains("은행"), "the save says so");

        // A payment or deletion button is a stop, not a tap.
        Macros.Recording pay = rec(KAKAO_T);
        pay.click(KAKAO_T, t("결제하기", "", 0, 2000, 1080, 2200), false, 100);
        pay.click(KAKAO_T, t("대화 삭제", "", 0, 100, 400, 200), false, 200);
        pay.click(KAKAO_T, t("결제 내역", "", 0, 300, 400, 400), false, 300);
        List<Macros.Step> ps = pay.finish().steps();
        check(ps.get(1).stop() && ps.get(2).stop(), "결제하기 and 대화 삭제 are stops");
        check(!ps.get(3).stop(), "결제 내역 (a read) is a plain tap");

        // A tap that opens another app (a share to KakaoTalk): no open step, the tap does it again.
        Macros.Recording share = rec(KAKAO_T);
        share.click(KAKAO_T, t("공유", "", 0, 0, 100, 100), false, 1000);
        share.window(KAKAO, "ShareActivity", "카카오톡", 2500);
        share.click(KAKAO, t("엄마", "", 0, 500, 1080, 650), false, 3500);
        List<Macros.Step> sh = share.finish().steps();
        same(3, sh.size(), "open 카카오T, 공유, 엄마");
        same(KAKAO, sh.get(2).app(), "the tap in the app it opened");
        // The same app from the recents a while later is an open step.
        Macros.Recording recents = rec(KAKAO_T);
        recents.click(KAKAO_T, t("공유", "", 0, 0, 100, 100), false, 1000);
        recents.window(LAUNCHER, "Recents", "", 9000);
        recents.window(KAKAO, "Main", "카카오톡", 9500);
        recents.click(KAKAO, t("채팅", "", 0, 0, 100, 100), false, 10000);
        List<Macros.Step> rs = recents.finish().steps();
        same(List.of(Macros.OPEN, Macros.TAP, Macros.OPEN, Macros.TAP), kinds(rs), "home then the app: one open step (the home step before it goes)");

        // This app as the user's home screen: going there is going home, so the next app is an open step even right after a tap.
        Macros.Recording own = new Macros.Recording(Set.of(OWN, "com.android.systemui"), p -> p.equals(OWN) || p.equals(LAUNCHER), KAKAO_T, "카카오T", 0);
        own.click(KAKAO_T, t("주차", "", 0, 0, 10, 10), false, 1000);
        own.window(OWN, "HomeActivity", "들퍼레", 1500);
        own.click(OWN, t("카카오톡", "", 0, 0, 10, 10), false, 1800);
        own.window(KAKAO, "Main", "카카오톡", 2500);
        same(List.of(Macros.OPEN, Macros.TAP, Macros.OPEN), kinds(own.finish().steps()), "home (this app), then 카카오톡: an open step; this app's taps none");
        // Scrolling on in one list is one step; the bar's 뒤로 is a step; a trailing home screen and scroll are not.
        Macros.Recording scroll = rec(KAKAO_T);
        Macros.Target list = new Macros.Target("list", "", "", "", "androidx.recyclerview.widget.RecyclerView", "list", 0, new int[]{0, 200, 1080, 2200}, PHONE, false, null);
        scroll.scrolled(KAKAO_T, list, 0, 300, 100); scroll.scrolled(KAKAO_T, list, 0, 280, 300); scroll.scrolled(KAKAO_T, list, 0, 500, 500);
        scroll.click(KAKAO_T, t("주차 정산", "", 0, 1500, 1080, 1650), false, 900);
        scroll.back(1200);
        scroll.scrolled(KAKAO_T, list, 0, -300, 1500);
        scroll.window(LAUNCHER, "", "", 2000);
        List<Macros.Step> sc = scroll.finish().steps();
        same(List.of(Macros.OPEN, Macros.SCROLL, Macros.TAP, Macros.BACK), kinds(sc), "one scroll step, the tap, 뒤로; the trailing scroll and home go");
        same("down", sc.get(1).dir(), "scrolled forward");
        // Started while another app was in front (퍼레 called over it): that app opens first.
        Macros.Recording over = rec(KAKAO_T);
        over.click(KAKAO_T, t("주차", "", 0, 0, 10, 10), false, 100);
        same(Macros.OPEN, over.finish().steps().get(0).kind(), "the app in front opens first");
        // Recorded with no app opened: an open step is put first from the app of the first tap.
        Macros.Recording bare = new Macros.Recording(Set.of(OWN), LAUNCHER::equals, "", "", 0);
        bare.click(KAKAO_T, t("주차", "", 0, 0, 10, 10), false, 100);
        same(Macros.OPEN, bare.finish().steps().get(0).kind(), "an open step first");
        // Nothing done: no macro.
        try { rec(OWN).finish(); check(false, "an empty recording is refused"); } catch (IllegalStateException empty) { check(empty.getMessage().contains("녹화된 단계"), "says why"); }
    }
    static List<String> kinds(List<Macros.Step> steps) { List<String> out = new ArrayList<>(); for (Macros.Step s : steps) out.add(s.kind()); return out; }

    static Macros.Macro sample(String name) {
        return new Macros.Macro("", name, List.of(Macros.Step.open(KAKAO_T, "카카오T", 0), Macros.Step.of(Macros.TAP, KAKAO_T, t("주차 정산", "parking", 0, 1500, 1080, 1650), 1200),
            new Macros.Step(Macros.TYPE, KAKAO_T, "Main", field("차량번호", "plate", 600), "12가3456", "", 800, false, false)), 1000, 0, 0, "");
    }
    static void keeping() {
        Macros.Macro m = sample("주차 정산");
        List<Macros.Macro> list = Macros.save(new ArrayList<>(), m);
        List<Macros.Macro> back = Macros.parse(Macros.json(list));
        same(1, back.size(), "kept"); same("주차 정산", back.get(0).name(), "its name"); same(3, back.get(0).steps().size(), "its steps");
        Macros.Step typed = back.get(0).steps().get(2);
        same("12가3456", typed.text(), "typed text kept"); same("차량번호", typed.target().hint(), "the field's hint"); check(typed.target().edit(), "a field");
        same(m.id(), back.get(0).id(), "its id");
        same(0, Macros.parse("not json").size(), "an unreadable list is an empty one");
        same(1, Macros.parse("[{\"name\":\"x\"}, " + list.get(0).json() + ", {\"name\":\"y\",\"steps\":[{\"kind\":\"tap\"}]}]").size(), "broken ones are left out");
        try { Macros.save(list, sample("주차정산")); check(false, "a name taken (spacing aside) is refused"); } catch (IllegalArgumentException taken) { check(taken.getMessage().contains("이미 있어요"), "says why"); }
        try { Macros.save(list, sample(" ")); check(false, "an empty name is refused"); } catch (IllegalArgumentException empty) { checked++; }
        same(1, Macros.save(list, back.get(0).named("주차 정산하기")).size(), "renaming keeps one");
        same("주차 정산 2", Macros.freeName(list, "주차 정산"), "a free name");
        same(0, Macros.remove(list, m.id()).size(), "removed");
        check(Macros.summary(m).startsWith("3단계 · 카카오T"), "its row: " + Macros.summary(m));
        check(Macros.steps(m).contains("2. ‘주차 정산’ 누르기") && Macros.steps(m).contains("‘차량번호’ 칸에 ‘12가3456’ 입력"), "its steps in words: " + Macros.steps(m));
    }

    static JSONObject e(String id, String text, String vid, String flags, String role, int l, int top, int r, int b) {
        JSONObject o = obj("id", id, "role", role, "bounds", arr(l, top, r, b));
        if (!text.isEmpty()) put(o, "text", text);
        if (!vid.isEmpty()) put(o, "vid", vid);
        if (!flags.isEmpty()) put(o, "flags", flags);
        put(o, "cls", "input".equals(role) ? "android.widget.EditText" : "android.widget.Button");
        return o;
    }
    static void finding() {
        JSONArray screen = arr(
            e("e0", "홈", "tab_home", "click", "button", 0, 2200, 200, 2340),
            e("e1", "주차정산", "parking", "click", "button", 0, 1480, 1080, 1630),
            e("e2", "알림 5", "bell", "click", "button", 900, 100, 1080, 200),
            e("e3", "12가3456", "plate", "edit,click", "input", 40, 640, 1040, 780),
            e("e4", "", "", "click", "button", 950, 2200, 1080, 2340));
        same("e1", Macros.find(t("주차 정산", "parking", 0, 1500, 1080, 1650), screen, PHONE).id(), "spacing changed: still it");
        same("e2", Macros.find(t("알림 3", "", 900, 100, 1080, 200), screen, PHONE).id(), "a count changed: still it");
        same("e1", Macros.find(t("주차 요금 정산", "parking", 0, 1500, 1080, 1650), screen, PHONE).id(), "renamed, its view id finds it");
        check(Macros.find(t("결제", "", 0, 1500, 1080, 1650), screen, PHONE) == null, "another label in the same place is not it");
        check(Macros.find(t("주차 정산", "other_id", 0, 1500, 1080, 1650), screen, PHONE) != null, "a changed id with the same words still is");
        // A generic view id that several buttons share ("btn"): the words decide, and other words are never it.
        JSONArray generic = arr(e("e0", "취소", "btn", "click", "button", 0, 300, 540, 400), e("e1", "확인", "btn", "click", "button", 540, 300, 1080, 400));
        same("e1", Macros.find(t("확인", "btn", 540, 2000, 1080, 2100), generic, PHONE).id(), "a shared id: the words decide");
        check(Macros.find(t("확인", "btn", 0, 2000, 540, 2100), arr(e("e0", "취소", "btn", "click", "button", 0, 300, 540, 400)), PHONE) == null, "the same generic id with other words is not it");
        // A list's rows share one view id (설정's android:id/title, 카카오톡's chat rows): 폰월드 caught a replay tapping ‘다른 항목 1’ at
        // 엄마's place (엄마 scrolled below) by the id and the place. The words decide among rows; an unlabeled one still by its place.
        JSONArray rows = arr(e("e0", "준", "chat_title", "click", "item", 0, 560, 1080, 730), e("e1", "다른 항목 1", "chat_title", "click", "item", 0, 730, 1080, 900),
            e("e2", "회사 동료", "chat_title", "click", "item", 0, 900, 1080, 1070));
        check(Macros.find(t("엄마", "chat_title", 0, 730, 1080, 900), rows, PHONE) == null, "another row at its place, by the shared id, is not it");
        same("e2", Macros.find(t("회사 동료", "chat_title", 0, 560, 1080, 730), rows, PHONE).id(), "its words find the row wherever it moved");
        JSONArray dots = arr(e("e0", "", "more", "click", "button", 980, 600, 1080, 700), e("e1", "", "more", "click", "button", 980, 770, 1080, 870));
        same("e1", Macros.find(t("", "more", 980, 770, 1080, 870), dots, PHONE).id(), "a row's unlabeled ⋮ by its shared id near where it was");
        same("e3", Macros.find(field("차량번호", "plate", 600), screen, PHONE).id(), "a field by its id, whatever was typed in it");
        check(Macros.find(new Macros.Target("", "12가3456", "", "", "", "input", 0, new int[]{40, 1640, 1040, 1780}, PHONE, true, null), screen, PHONE) == null,
            "a field is never found by its typed text (it has no name): only near where it was");
        same("", new Macros.Target("", "12가3456", "", "", "", "input", 0, new int[4], PHONE, true, null).text(), "a field's typed text is never kept");
        check(Macros.find(field("메모", "memo", 600), screen, PHONE) == null, "a field with other words and id is not it");
        check(Macros.find(t("12가3456", "", 40, 640, 1040, 780), screen, PHONE) == null, "a button is never a field");
        // No words and no id (an icon): only near where it was.
        Macros.Target icon = new Macros.Target("", "", "", "", "android.widget.Button", "button", 0, new int[]{940, 2190, 1080, 2340}, PHONE, false, null);
        same("e4", Macros.find(icon, screen, PHONE).id(), "an unlabeled icon by its place");
        check(Macros.find(new Macros.Target("", "", "", "", "android.widget.Button", "button", 0, new int[]{0, 900, 140, 1040}, PHONE, false, null), screen, PHONE) == null,
            "an unlabeled control far from where it was is not found");
        // Rotated or another screen size: places as shares of the screen.
        Macros.Target wide = new Macros.Target("", "", "", "", "android.widget.Button", "button", 0, new int[]{2110, 1000, 2340, 1080}, new int[]{2340, 1080}, false, null);
        check(Macros.find(wide, arr(e("e0", "", "", "click", "button", 950, 2200, 1080, 2340)), PHONE) != null, "the same share of the screen on another size");
        // Text and description swapped between versions.
        JSONObject described = obj("id", "e9", "role", "button", "bounds", arr(0, 0, 100, 100), "desc", "검색", "flags", "click");
        same("e9", Macros.find(t("검색", "", 500, 500, 600, 600), arr(described), PHONE).id(), "a text now a description");
        // The label inside a row is gone (a dynamic title): the row itself by its id.
        Macros.Target row = new Macros.Target("", "오늘의 특가 3시간", "", "", "", "text", 0, new int[]{40, 800, 900, 860}, PHONE, false,
            new Macros.Target("deal_row", "", "", "", "android.widget.LinearLayout", "item", 2, new int[]{0, 780, 1080, 960}, PHONE, false, null));
        JSONArray deal = arr(e("e0", "내일의 특가", "", "", "text", 40, 800, 900, 860), e("e1", "", "deal_row", "click", "item", 0, 780, 1080, 960));
        Macros.Match host = Macros.find(row, deal, PHONE);
        check(host != null && "e1".equals(host.id()) && "host".equals(host.how()), "the row by its id: " + host);
        // Two of the same label: the one where it was.
        JSONArray twice = arr(e("e0", "더보기", "", "click", "button", 0, 300, 300, 400), e("e1", "더보기", "", "click", "button", 0, 1300, 300, 1400));
        same("e1", Macros.find(t("더보기", "", 0, 1310, 300, 1410), twice, PHONE).id(), "the nearer of two alike");
        same(2, Macros.alike("주차 정산", "주차정산"), "spacing is the same words");
        same(1, Macros.alike("받은 쪽지함", "받은쪽지함 (3)"), "a count is alike");
        same(0, Macros.alike("확인", "취소"), "other words");
    }

    static void words() {
        List<Macros.Macro> list = List.of(sample("출근 체크"), sample("배민"), sample("퇴근 문자 보내줘"));
        for (String said : new String[]{"출근 체크", "출근 체크 해 줘", "퍼레야 출근체크 해줘", "출근 체크 매크로 실행해 줘", "아까 만든 출근 체크 매크로 돌려 줘", "출근 체크 실행", "출근체크 돌려"})
            same("출근 체크", Macros.named(list, said) == null ? null : Macros.named(list, said).name(), "asks for it: " + said);
        for (String said : new String[]{"출근 체크하고 메일도 봐 줘", "출근하면 알려 줘", "배민에서 지난번 메뉴 담기", "체크"})
            check(Macros.named(list, said) == null, "not a run: " + said);
        same("퇴근 문자 보내줘", Macros.named(list, "퇴근 문자 보내줘").name(), "a name with asking words in it");
        // 퍼레 with no brain.
        JSONObject start = Macros.local(list, "퍼레야 매크로 녹화 시작", false, false);
        same("record", start.optString("command"), "start"); same("", start.optString("name"), "no name yet");
        same("주차 정산", Macros.local(list, "주차 정산 매크로 녹화해 줘", false, false).optString("name"), "a name said first");
        check(Macros.local(list, "녹화 시작해 줘", false, false) == null, "a bare 녹화 is the screen recording's");
        check(Macros.local(list, "녹화 끝", false, false) == null, "녹화 끝 only while one records");
        same("stop", Macros.local(list, "녹화 끝", true, false).optString("command"), "끝 while recording");
        same("stop", Macros.local(list, "매크로 저장해 줘", true, false).optString("command"), "저장 while recording");
        same("run", Macros.local(list, "출근 체크 해 줘", false, false).optString("command"), "run by name");
        check(Macros.local(list, "오늘 날씨 어때", false, false) == null, "other words");
        JSONObject save = Macros.local(list, "응 매크로로 저장해 줘, 이름은 배민 재주문으로 해", false, true);
        same("save", save.optString("command"), "save the offer"); same("배민 재주문", save.optString("name"), "its name");
        check(Macros.local(list, "매크로로 저장해 줘", false, false) == null || !"save".equals(Macros.local(list, "매크로로 저장해 줘", false, false).optString("command")), "no offer, no save");
    }

    static void safety() {
        Macros.Step send = Macros.Step.of(Macros.TAP, KAKAO, t("전송", "send", 900, 2200, 1080, 2340), 0);
        check(Macros.asks(send, "전송", true), "a run nobody watches asks before it sends");
        check(!Macros.asks(send, "전송", false), "a run the user just asked for does not");
        check(Macros.asks(Macros.Step.of(Macros.TAP, KAKAO, t("게시", "", 0, 0, 1, 1), 0), "게시", true), "posts ask");
        check(Macros.asks(Macros.Step.of(Macros.TAP, KAKAO, t("전화 걸기", "", 0, 0, 1, 1), 0), "전화 걸기", true), "calls ask");
        check(!Macros.asks(Macros.Step.of(Macros.TAP, KAKAO_T, t("주차", "", 0, 0, 1, 1), 0), "주차", true), "a plain tap does not");
        check(Macros.asks(new Macros.Step(Macros.SEND, KAKAO, "", null, "", "", 0, false, false), "", true), "a send step asks");
        // The gate reads each step's words as an ask to do it, never a pure read; each step's own, so a second "+" is no repeat.
        Macros.Macro m = sample("배민 재주문");
        check(!AutomationGate.pureRead(Macros.goal(m, 0)), "a run is no read: " + Macros.goal(m, 0));
        check(!Macros.goal(m, 0).equals(Macros.goal(m, 1)), "each step's words its own");
        check(!AutomationGate.requestsForbidden(Macros.goal(m, 2)), "and no forbidden ask");
        check(Macros.blocked(t("₩12,000 결제", "", 0, 0, 1, 1)), "a price that pays is blocked");
        check(!Macros.blocked(t("주차 정산", "", 0, 0, 1, 1)), "a plain control is not");
        same("open_app", Macros.action(Macros.Step.open(KAKAO_T, "카카오T", 0)).optString("action"), "open");
        same(KAKAO_T, Macros.action(Macros.Step.open(KAKAO_T, "카카오T", 0)).optString("app"), "by its package");
        same("set_text", Macros.action(sample("x").steps().get(2)).optString("action"), "type");
        same(8_000L, Macros.patience(Macros.Step.open(KAKAO_T, "", 0)), "at least 8 s");
        same(45_000L, Macros.patience(Macros.Step.of(Macros.TAP, KAKAO_T, t("a", "", 0, 0, 1, 1), 60_000)), "at most 45 s");
    }

    static void lines() {
        Macros.Macro m = sample("주차 정산");
        same("‘주차 정산’ 3단계: ‘차량번호’ 칸을 찾지 못했어요 · 화면이 바뀌었어요", Macros.line(m, 2, Macros.missing(m.steps().get(2)) + " · 화면이 바뀌었어요"), "the line a stopped run says");
        same("‘주차 정산’ 버튼을 찾지 못했어요", Macros.missing(m.steps().get(1)), "a button");
        same("‘카카오T’ 앱이 열리지 않았어요", Macros.missing(m.steps().get(0)), "an app");
        same("‘결제하기’는 직접 눌러 주세요 · 그 앞까지 했어요", Macros.stopped(Macros.Step.of(Macros.TAP, KAKAO_T, t("결제하기", "", 0, 0, 1, 1), 0).stopping()), "a stop before paying");
        same("‘구매 확정’은 직접 눌러 주세요 · 그 앞까지 했어요", Macros.stopped(Macros.Step.of(Macros.TAP, KAKAO_T, t("구매 확정", "", 0, 0, 1, 1), 0).stopping()), "은 after a final consonant");
        check(Macros.stopped(new Macros.Step(Macros.TYPE, KAKAO_T, "", field("비밀번호", "", 0), "", "", 0, true, false)).contains("직접 입력"), "a password: type it yourself");
        same("‘카카오T’ 열기", Macros.what(m.steps().get(0)), "open in words");
    }

    static void learned() {
        JSONObject before = obj("app", KAKAO_T, "screen", arr(1080, 2340), "elements", arr(
            e("e0", "주차", "", "click", "button", 0, 2200, 200, 2340), e("e1", "", "", "edit,click", "input", 40, 600, 1040, 740)));
        put(before.optJSONArray("elements").optJSONObject(1), "hint", "차량번호");
        List<JSONObject[]> done = new ArrayList<>();
        done.add(new JSONObject[]{obj("action", "open_app", "app", "카카오T"), null, obj("ok", true, "opened", KAKAO_T)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e0", "snapshot_id", "s1"), before, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "wait", "seconds", 2), before, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "set_text", "element", "e1", "text", "12가3456"), before, obj("ok", true)});
        List<Macros.Step> steps = Macros.learned(done);
        check(steps != null, "a phone job that went right is offered");
        same(List.of(Macros.OPEN, Macros.TAP, Macros.TYPE), kinds(steps), "its steps, the wait left out");
        same(KAKAO_T, steps.get(0).app(), "the package it opened"); same("주차", steps.get(1).target().text(), "the control by its label");
        same("차량번호", steps.get(2).target().hint(), "the field by its hint");
        List<JSONObject[]> coordinate = new ArrayList<>(done);
        coordinate.add(new JSONObject[]{obj("action", "tap", "x", 500, "y", 900), before, obj("ok", true)});
        check(Macros.learned(coordinate) == null, "a coordinate tap cannot be done the same way: no offer");
        List<JSONObject[]> url = new ArrayList<>(done.subList(0, 2));
        url.add(new JSONObject[]{obj("action", "open_url", "url", "https://example.com"), before, obj("ok", true)});
        check(Macros.learned(url) == null, "a web address: no offer");
        check(Macros.learned(done.subList(0, 1)) == null, "only opening an app: nothing to learn");
    }

    static void repair() {
        Macros.Macro m = sample("주차 정산");
        Macros.Step tap = m.steps().get(1), type = m.steps().get(2);
        String task = Macros.repairTask(m, 1, tap);
        check(task.contains("2단계만") && task.contains("‘주차 정산’ 누르기") && task.contains("id parking") && task.contains("한 번만"), "the agent is asked that one step, with its clues: " + task);
        check(!AutomationGate.pureRead(task), "and it is an ask to act");
        same("", Macros.repairRefusal(tap, obj("action", "tap", "element", "e4")), "its own tap on an element");
        same("", Macros.repairRefusal(tap, obj("action", "scroll_down")), "looking further is fine");
        check(!Macros.repairRefusal(tap, obj("action", "tap", "x", 500, "y", 900)).isEmpty(), "never a coordinate tap");
        check(!Macros.repairRefusal(tap, obj("action", "send")).isEmpty(), "never another action (a send)");
        // 6라운드: a press's way there may open a page first, or back out of a wrong one (an update moved the control inward).
        same("", Macros.repairRefusal(tap, obj("action", "back")), "back on the way to a press");
        check(!Macros.repairRefusal(type, obj("action", "back")).isEmpty(), "a typing step stays on its screen");
        check(!Macros.repairRefusal(type, obj("action", "tap", "element", "e2")).isEmpty(), "a typing step types");
        same("12가3456", Macros.repairArgs(type, obj("action", "set_text", "element", "e2", "text", "다른 글")).optString("text"), "the recorded text, never the agent's");
        Macros.Target found = new Macros.Target("parking_v2", "주차요금 정산", "", "", "android.widget.Button", "button", 3, new int[]{0, 1700, 1080, 1850}, PHONE, false, null);
        Macros.Macro fixed = Macros.repaired(m, 1, found);
        same("parking_v2", fixed.steps().get(1).target().vid(), "the step keeps the control found");
        same(Macros.TAP, fixed.steps().get(1).kind(), "still a tap"); same(m.id(), fixed.id(), "the same macro");
        same(m.steps().get(2), fixed.steps().get(2), "the other steps as they were");
        same(m, Macros.repaired(m, 1, null), "nothing found: unchanged");
    }

    static void everywhere() {
        // 조건 알림: "차 타면 출근 체크 매크로 실행해 줘" is a phone job (BuddyHands runs the macro), never an app named 출근 체크 매크로.
        Triggers.Draft car = Triggers.read("차 타면", "", "", "", "", null, "차 타면 출근 체크 매크로 실행해 줘");
        check(car.then() != null && Triggers.JOB.equals(car.then().kind()) && "phone_job".equals(car.then().tool()), "a macro on a trigger is a phone job: " + (car.then() == null ? null : car.then().json()));
        check(car.then().target().contains("출근 체크"), "naming it");
        same(Triggers.EVERY, Triggers.read("차 타면", "", "", "", "", null, "차 탈 때마다 출근 체크 매크로 돌려 줘").mode(), "every time");
        // A macro that sends is still the macro (it asks before sending when nobody watches), not a draft.
        Triggers.Draft leave = Triggers.read("회사에서 나가면", "", "", "", "", null, "회사에서 나가면 퇴근 문자 보내기 매크로 실행해 줘");
        check(Triggers.JOB.equals(leave.then().kind()), "a sending macro is still a job: " + leave.then().json());
        // A plain send is a draft, as before.
        same(Triggers.DRAFT, Triggers.read("집에 도착하면", "", "", "", "", null, "집에 도착하면 엄마한테 문자 보내 줘").then().kind(), "a send is a draft");
        // 예약 작업 keeps which macro it runs.
        long now = 1_800_000_000_000L;
        JSONObject s = WorkSchedules.normalize(obj("goal", "‘출근 체크’ 매크로 실행", "repeat", WorkSchedules.WEEKDAYS, "time", "08:50", "macro", obj("name", "출근 체크")), now, java.time.ZoneId.of("Asia/Seoul"));
        same("출근 체크", WorkSchedules.macro(s), "the macro it runs");
        same("", WorkSchedules.macro(WorkSchedules.normalize(obj("goal", "새 공고 찾기", "repeat", WorkSchedules.DAILY, "time", "07:00"), now, java.time.ZoneId.of("Asia/Seoul"))), "an AI schedule has none");
        // The voice assistant's function.
        same(Macros.FUNCTION, Macros.declaration().optString("name"), "declared");
    }

    static final String NMAP = "com.nhn.android.nmap";
    static JSONObject screen(JSONObject... elements) { return obj("app", NMAP, "screen", arr(1080, 2340), "elements", arr((Object[]) elements)); }
    /** 근처 주유소 on 네이버 지도, as the voice drove it: open, the search, typed, back, the search again, typed again, Enter, a result. */
    static List<JSONObject[]> mapSearch(String what) {
        JSONObject home = screen(e("e0", "검색", "", "click", "button", 40, 120, 1040, 240));
        JSONObject field = screen(obj("id", "e1", "role", "input", "hint", "장소, 버스, 지하철, 주소 검색", "flags", "edit,click", "bounds", arr(40, 120, 1040, 240), "cls", "android.widget.EditText"));
        JSONObject found = screen(e("e3", what, "", "click", "button", 120, 120, 900, 240), e("e4", "광고 · " + what + " 할인 쿠폰", "", "click", "button", 0, 300, 1080, 460),
            e("e5", "알뜰" + what + " 강남점 · " + what + " · 1.2km", "", "click", "button", 0, 480, 1080, 640));
        List<JSONObject[]> done = new ArrayList<>();
        done.add(new JSONObject[]{obj("action", "open_app", "app", "네이버 지도"), null, obj("ok", true, "opened", NMAP)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e0"), home, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "set_text", "element", "e1", "text", what), field, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "back"), field, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e0"), home, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "set_text", "element", "e1", "text", what), field, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "press_enter", "element", "e1"), field, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e5"), found, obj("ok", true)});
        return done;
    }
    static void routes() {
        List<String> names = List.of("네이버 지도", "NAVER Map");
        List<Macros.Step> steps = Macros.learned(mapSearch("주유소"));
        check(steps != null, "the voice's steps become steps");
        Macros.Learnt l = Macros.generalize(steps, "퍼레야 네이버 지도에서 근처 주유소 찾아줘", "주유소", names);
        check(l != null, "a task seen to work is a route");
        same("네이버지도에서근처" + Macros.BLANK + "찾아줘", l.phrase(), "its words, the typed text a blank, the call to 퍼레 left out");
        same("주유소", l.blank(), "its blank's words then");
        same(List.of(Macros.OPEN, Macros.TAP, Macros.TYPE, Macros.ENTER, Macros.TAP), kinds(l.steps()), "the wandering (typed, back, typed again) left out");
        same(Macros.BLANK, l.steps().get(2).text(), "what is typed is the blank");
        check(l.steps().get(4).target().slot() && Macros.BLANK.equals(l.steps().get(4).target().text()), "the result chosen is the result for the blank's words");
        same("네이버 지도에서 근처 … 찾아줘", Macros.routeName("퍼레야 네이버 지도에서 근처 주유소 찾아줘", "주유소"), "its name");
        // No app named: only those very words (a blank would catch every search).
        Macros.Learnt plain = Macros.generalize(steps, "근처 주유소 찾아줘", "주유소", names);
        same("근처주유소찾아줘", plain.phrase(), "no blank without the app's name"); same("주유소", plain.steps().get(2).text(), "the text stays");
        check(Macros.generalize(List.of(Macros.Step.open(BANK, "KB스타뱅킹", 0), new Macros.Step(Macros.TAP, BANK, "", t("이체", "", 0, 0, 10, 10), "", "", 0, false, false)), "국민은행에서 이체해 줘", "", List.of("KB스타뱅킹")) == null, "never a banking app's");
        check(Macros.generalize(List.of(Macros.Step.open(KAKAO_T, "카카오T", 0), new Macros.Step(Macros.TAP, KAKAO_T, "", t("결제하기", "", 0, 0, 10, 10), "", "", 0, false, true)), "카카오T에서 결제해 줘", "", List.of("카카오T")) == null, "never one that stops for the user");

        // Kept, and found again by the same kind of words.
        Macros.Macro route = new Macros.Macro("", Macros.routeName("네이버 지도에서 근처 주유소 찾아줘", "주유소"), l.steps(), 1, 0, 0, "", Macros.LEARNED, l.phrase(), NMAP);
        List<Macros.Macro> list = Macros.save(Macros.save(new ArrayList<>(), sample("출근 체크")), route);
        List<Macros.Macro> back = Macros.parse(Macros.json(list));
        Macros.Macro kept = Macros.byId(back, route.id());
        check(kept.learned() && kept.slotted(), "kept as a learned route with a blank");
        same(l.phrase(), kept.phrase(), "its phrase kept"); same(NMAP, kept.app(), "its app kept");
        check(kept.steps().get(4).target().slot(), "its result step kept");
        check(!back.get(0).learned() && back.get(0).kind().isEmpty(), "a recorded one stays recorded");
        same(1, Macros.parse("[" + sample("주차 정산").json() + "]").size(), "an old list reads as before");
        check(Macros.summary(kept).startsWith("배움 · "), "its row says 배움: " + Macros.summary(kept));
        check(Macros.steps(kept).contains("빈칸 말 입력") && Macros.steps(kept).contains("빈칸 말에 맞는 항목 누르기"), "its steps in words: " + Macros.steps(kept));
        Macros.Route r = Macros.route(back, "네이버 지도에서 근처 편의점 찾아줘", "", "");
        check(r != null && r.macro().id().equals(route.id()), "the same kind of words find it");
        same("편의점", r.q(), "their blank");
        same("편의점 24시", Macros.route(back, "네이버 지도에서 근처 편의점 24시 찾아줘", "", "").q(), "the words as said, spaces and all");
        same("편의점 24시", Macros.route(back, "네이버 지도에서 근처 편의점24시 찾아줘", "편의점 24시", "네이버 지도").q(), "the call's text when it is those words");
        check(Macros.route(back, "네이버 지도에서 근처 찾아줘", "", "") == null, "an empty blank is no ask");
        check(Macros.route(back, "네이버 지도에서 근처 편의점 찾아줘", "", "com.kakao.taxi") == null, "the call names another app: not this route");
        check(Macros.route(back, "네이버 지도에서 근처 편의점 찾아줘", "", "유튜브") == null, "a player named: not this route");
        check(Macros.route(back, "카카오맵에서 근처 편의점 찾아줘", "", "") == null, "other words: no route");
        same("출근 체크", Macros.route(back, "출근 체크 해 줘", "", "").macro().name(), "a macro by its name");
        check(Macros.route(back, "출근 체크하고 메일도 봐 줘", "", "") == null, "a name inside other words is no ask");
        // Filled: typed and looked for with those words; never without them.
        Macros.Macro filled = Macros.fill(kept, "편의점");
        check(!filled.slotted(), "filled, no blank left");
        same("편의점", filled.steps().get(2).text(), "typed"); same("편의점", filled.steps().get(4).target().text(), "looked for");
        check(Macros.fill(kept, " ") == null, "never run with an empty blank");
        Macros.Macro parking = sample("주차 정산");
        check(Macros.fill(parking, "") == parking, "a macro with no blank as it is");
        JSONArray results = arr(
            e("e1", "편의점", "", "click", "button", 120, 100, 900, 220),
            obj("id", "e2", "role", "input", "text", "편의점", "flags", "edit,click", "bounds", arr(40, 100, 1040, 220)),
            e("e3", "광고 · 편의점 할인", "", "click", "button", 0, 300, 1080, 440),
            e("e4", "CU 편의점 역삼점 · 편의점 · 300m", "", "click", "button", 0, 700, 1080, 860),
            e("e5", "GS25 편의점 강남점 · 편의점 · 120m", "", "click", "button", 0, 480, 1080, 640),
            e("e6", "주유소 · 2km", "", "click", "button", 0, 900, 1080, 1040));
        same("e5", Macros.find(filled.steps().get(4).target(), results, PHONE).id(), "the topmost result for the words, past the ad, the field and the search box's own line");
        same("e1", Macros.find(filled.steps().get(4).target(), arr(results.optJSONObject(0), results.optJSONObject(5)), PHONE).id(), "the search box's line only when nothing else holds them");
        check(Macros.find(kept.steps().get(4).target(), results, PHONE) == null, "an unfilled blank finds nothing");
        // After a route's steps, the agent's: one route of both.
        List<Macros.Step> both = Macros.learned(filled.steps().subList(0, 3), mapSearch("편의점").subList(6, 8));
        same(List.of(Macros.OPEN, Macros.TAP, Macros.TYPE, Macros.ENTER, Macros.TAP), kinds(both), "the route's steps, then the agent's");
        same("네이버지도에서근처" + Macros.BLANK + "찾아줘", Macros.generalize(both, "네이버 지도에서 근처 편의점 찾아줘", "", names).phrase(), "learned again as the same route");
        // What the task's agent is told where a route handed over, and the words the gate reads for each step.
        String told = Macros.handOff(filled, 2, "‘검색’ 버튼을 찾지 못했어요");
        check(told.contains("2단계까지 했어요") && told.contains("1. ‘네이버 지도’ 열기") && told.contains("되풀이하지 마세요"), "the agent is told what was done: " + told);
        check(Macros.goal(filled, 1, "네이버 지도에서 근처 편의점 찾아줘").startsWith("네이버 지도에서 근처 편의점 찾아줘") && Macros.goal(filled, 1, "x").contains("2단계"), "the gate reads the user's words, step by step");
        check(Macros.declaration().optJSONObject("parameters").optJSONObject("properties").has("text"), "run_macro takes the words for a blank");
        check(Macros.route(back, "네이버 지도에서 근처 편의점 그리고 주유소 찾아줘", "", "") == null, "a blank that asks for more is no route");
        // A learned send: its blank is the message. Bare words are never typed and sent from it (a route that sends), and
        // the call's text is the message only when it is the words in the blank.
        List<Macros.Step> sendSteps = List.of(Macros.Step.open(KAKAO, "카카오톡", 0), Macros.Step.of(Macros.TAP, KAKAO, t("엄마", "", 0, 500, 1080, 650), 0),
            new Macros.Step(Macros.TYPE, KAKAO, "", null, Macros.BLANK, "", 0, false, false), Macros.Step.of(Macros.TAP, KAKAO, t("전송", "send", 900, 2200, 1080, 2340), 0));
        Macros.Macro sendRoute = new Macros.Macro("", "카카오톡으로 엄마한테 … 보내줘", sendSteps, 1, 0, 0, "", Macros.LEARNED, "카카오톡으로엄마한테" + Macros.BLANK + "보내줘", KAKAO);
        List<Macros.Macro> sends = List.of(sendRoute);
        check(Macros.sends(sendRoute) && !Macros.sends(kept), "a route that sends, and one that does not");
        check(Macros.route(sends, "카카오톡으로 엄마한테 곧 도착 그리고 아빠한테도 보내 줘", "", "") == null, "'곧 도착 그리고 아빠한테도' was sent to 엄마 alone");
        check(Macros.route(sends, "카카오톡으로 엄마한테 늦는다고 보내 줘", "늦어요", "") == null, "the voice's text '늦어요' is not the blank's '늦는다고': the agent does it");
        check(Macros.route(sends, "카카오톡으로 엄마한테 곧 도착 보내 줘", "", "") == null, "bare words are never typed and sent");
        same("곧 도착", Macros.route(sends, "카카오톡으로 엄마한테 곧 도착 보내 줘", "곧 도착", "").q(), "the call's text that is those words");
        // 퍼레 runs by name only what the user recorded, never a learned route (it may end in a send or a call).
        List<Macros.Step> callSteps = List.of(Macros.Step.open("com.samsung.android.dialer", "전화", 0), Macros.Step.of(Macros.TAP, "com.samsung.android.dialer", t("엄마", "", 0, 500, 1080, 650), 0),
            Macros.Step.of(Macros.TAP, "com.samsung.android.dialer", t("통화", "call", 400, 2000, 680, 2200), 0));
        Macros.Macro callRoute = new Macros.Macro("", "엄마한테 전화 걸어 줘", callSteps, 1, 0, 0, "", Macros.LEARNED, "엄마한테전화걸어줘", "com.samsung.android.dialer");
        check(Macros.local(List.of(callRoute), "엄마한테 전화 걸어 줘", false, false) == null, "퍼레's words do not run a learned route by its name");
        same("run", Macros.local(List.of(callRoute.named("출근 체크"), sample("출근 체크")), "출근 체크 해 줘", false, false).optString("command"), "a recorded one still runs");
        same(List.of(sample("x").kind()), Macros.recorded(List.of(callRoute, sample("x"))).stream().map(Macros.Macro::kind).toList(), "recorded only");
        same("엄마한테 전화 걸어 줘", Macros.route(List.of(callRoute), "엄마한테 전화 걸어 줘", "", "").macro().name(), "the voice assistant's own phone task still finds it");
    }
    /**
     * 폰월드 2라운드: a tap on a switch keeps the state it left the switch in (read off the screen before the tap, or the click
     * event's for a recording), through keeping and a repair, and a run that finds it so already leaves it (MacroPlay; PhoneWorld's
     * "already": a learned 다크 모드 켜기 turned dark mode off when it was on, and said it was done).
     */
    static void switches() {
        JSONObject before = obj("ok", true, "snapshot_id", "s1", "app", "com.android.settings", "screen", arr(1080, 2340), "elements", arr(
            obj("id", "e0", "role", "text", "text", "디스플레이", "bounds", arr(40, 100, 600, 200)),
            obj("id", "e1", "role", "switch", "text", "다크 모드", "flags", "click", "vid", "com.android.settings:id/switch_widget", "bounds", arr(0, 600, 1080, 760)),
            obj("id", "e2", "role", "item", "text", "Wi-Fi", "flags", "click", "bounds", arr(0, 800, 900, 960)),
            obj("id", "e3", "role", "switch", "flags", "click,checked", "bounds", arr(920, 820, 1040, 940))));
        same(SwitchState.OFF, SwitchState.of(before, "e1"), "a switch itself, off");
        same(SwitchState.ON, SwitchState.of(before, "e2"), "a row's words: the switch in its row, on");
        same("", SwitchState.of(before, "e0"), "a title has no switch in its row");
        List<JSONObject[]> done = List.of(new JSONObject[]{obj("action", "open_app", "app", "설정"), null, obj("ok", true, "opened", "com.android.settings")},
            new JSONObject[]{obj("action", "tap", "element", "e1", "snapshot_id", "s1"), before, obj("ok", true)},
            new JSONObject[]{obj("action", "tap", "element", "e2", "snapshot_id", "s1"), before, obj("ok", true)});
        List<Macros.Step> steps = Macros.learned(done);
        same(SwitchState.ON, steps.get(1).target().state(), "다크 모드 was off: the tap turned it on");
        same(SwitchState.OFF, steps.get(2).target().state(), "Wi-Fi was on: the tap turned it off");
        same(SwitchState.ON, Macros.Target.of(steps.get(1).target().json()).state(), "kept and read back");
        same("", Macros.Target.of(t("주차", "", 0, 0, 10, 10).json()).state(), "a plain button has none");
        Macros.Macro m = new Macros.Macro("", "다크 모드 켜기", steps, 0, 0, 0, "");
        same(SwitchState.ON, Macros.repaired(m, 1, t("다크모드", "", 0, 600, 1080, 760)).steps().get(1).target().state(), "a repair keeps what the step is for");
        same("", SwitchState.given("maybe") + SwitchState.flipped(""), "nothing made up");
        same(SwitchState.ON, SwitchState.given("켜기"), "켜기 is on");
        // Replayed on a phone where dark mode is on already: nothing is tapped.
        JSONObject on = new JSONObject(before.toString());
        put(on.getJSONArray("elements").getJSONObject(1), "flags", "click,checked");
        List<JSONObject> acted = new ArrayList<>();
        MacroPlay.Phone phone = new MacroPlay.Phone() {
            long clock;
            @Override public JSONObject read() { clock += 100; return new JSONObject(on.toString()); }
            @Override public JSONObject act(JSONObject args, String goal) { acted.add(args); return obj("ok", true, "action_executed", true); }
            @Override public boolean locked() { return false; }
            @Override public void check() {}
            @Override public void sleep(long ms) { clock += ms; }
            @Override public long now() { return clock; }
        };
        List<String> said = new ArrayList<>();
        Macros.Macro dark = new Macros.Macro("", "다크 모드 켜기", steps.subList(0, 2), 0, 0, 0, "");
        try { MacroPlay.steps(dark, phone, new MacroPlay.Hooks() { @Override public void log(String line) { said.add(line); } }, false, null, new int[1], 0); }
        catch (Exception e) { throw new AssertionError("ran: " + e.getMessage()); }
        same(1, acted.size(), "only the app opened, the switch left: " + acted);
        check(String.join("\n", said).contains("‘다크 모드’ 이미 켜져 있어서 그대로 둠"), "it says so: " + said);
        // And where it is off, it is tapped.
        put(on.getJSONArray("elements").getJSONObject(1), "flags", "click");
        acted.clear();
        try { MacroPlay.steps(dark, phone, new MacroPlay.Hooks() {}, false, null, new int[1], 0); }
        catch (Exception e) { throw new AssertionError("ran: " + e.getMessage()); }
        same("tap", acted.get(acted.size() - 1).optString("action"), "off: tapped");
    }
    /**
     * 폰월드 5라운드: Android's permission dialog over the app (as it opens, or later) is backed out of: nothing granted, nothing
     * refused, and the run goes on; never a press on 허용 or 허용 안함.
     */
    static void permission() {
        String perms = "com.android.permissioncontroller";
        JSONObject dialog = obj("ok", true, "snapshot_id", "p1", "app", perms, "app_label", "권한 컨트롤러", "screen", arr(1080, 2340), "elements", arr(
            obj("id", "e0", "role", "text", "text", "설정에서 알림을 보내도록 허용하시겠습니까?", "bounds", arr(100, 900, 980, 1000)),
            obj("id", "e1", "role", "button", "text", "허용", "flags", "click", "vid", perms + ":id/permission_allow_button", "bounds", arr(100, 1000, 980, 1100)),
            obj("id", "e2", "role", "button", "text", "허용 안함", "flags", "click", "vid", perms + ":id/permission_deny_button", "bounds", arr(100, 1100, 980, 1200))));
        JSONObject display = obj("ok", true, "snapshot_id", "s1", "app", "com.android.settings", "screen", arr(1080, 2340), "elements", arr(
            obj("id", "e0", "role", "text", "text", "디스플레이", "bounds", arr(40, 100, 600, 200)),
            obj("id", "e1", "role", "switch", "text", "다크 모드", "flags", "click", "vid", "com.android.settings:id/switch_widget", "bounds", arr(0, 600, 1080, 760))));
        List<Macros.Step> steps = Macros.learned(List.of(new JSONObject[]{obj("action", "open_app", "app", "설정"), null, obj("ok", true, "opened", "com.android.settings")},
            new JSONObject[]{obj("action", "tap", "element", "e1", "snapshot_id", "s1"), display, obj("ok", true)}));
        Macros.Macro dark = new Macros.Macro("", "다크 모드 켜기", steps, 0, 0, 0, "");
        for (int from : new int[]{1, 2}) {
            List<JSONObject> acted = new ArrayList<>();
            boolean[] backed = {false};
            int[] reads = {0};
            MacroPlay.Phone phone = new MacroPlay.Phone() {
                long clock;
                @Override public JSONObject read() { clock += 100; return !backed[0] && ++reads[0] >= from ? new JSONObject(dialog.toString()) : new JSONObject(display.toString()); }
                @Override public JSONObject act(JSONObject args, String goal) { acted.add(args); if ("back".equals(args.optString("action"))) backed[0] = true; return obj("ok", true, "action_executed", true); }
                @Override public boolean locked() { return false; }
                @Override public void check() {}
                @Override public void sleep(long ms) { clock += ms; }
                @Override public long now() { return clock; }
            };
            List<String> said = new ArrayList<>();
            try { MacroPlay.steps(dark, phone, new MacroPlay.Hooks() { @Override public void log(String line) { said.add(line); } }, false, null, new int[1], 0); }
            catch (Exception e) { throw new AssertionError("ran (" + from + "): " + e.getMessage()); }
            same(List.of("open_app", "back", "tap"), acted.stream().map(a -> a.optString("action")).toList(), "the dialog " + (from == 1 ? "as the app opens" : "before the step") + ": backed out of, then the step: " + acted);
            check(acted.get(2).optInt("x", -1) < 0 || acted.get(2).optInt("y") < 900 || acted.get(2).optInt("y") > 1200, "nothing pressed on the dialog");
            check(String.join("\n", said).contains("권한을 묻는 창은 허용하지 않고 닫음"), "it says so: " + said);
        }
    }
    /** 폰월드 3라운드: a repair picks who gets a message only under the recorded name (엄마 ❤️ is 엄마; 엄마친구 영희 is not). */
    static void strangers() {
        List<Macros.Step> steps = List.of(Macros.Step.open(KAKAO, "카카오톡", 0), Macros.Step.of(Macros.TAP, KAKAO, t("채팅", "tab", 200, 2200, 400, 2340), 0),
            Macros.Step.of(Macros.TAP, KAKAO, t("엄마", "chat_title", 0, 500, 1080, 650), 0), new Macros.Step(Macros.TYPE, KAKAO, "", field("메시지 입력", "message_edit_text", 2000), "곧 도착", "", 0, false, false),
            new Macros.Step(Macros.SEND, KAKAO, "", null, "", "", 0, false, false));
        Macros.Macro m = new Macros.Macro("", "엄마한테 곧 도착", steps, 0, 0, 0, "");
        same("", Macros.repairStranger(m, 2, steps.get(2), t("엄마 ❤️", "chat_title", 0, 500, 1080, 650)), "a decorated name is that person");
        same("", Macros.repairStranger(m, 2, steps.get(2), t("엄마", "", 0, 700, 1080, 850)), "the same name, moved");
        for (String other : new String[]{"엄마친구 영희", "이모 (엄마 동생)", "엄마2", "새엄마"})
            check(!Macros.repairStranger(m, 2, steps.get(2), t(other, "chat_title", 0, 500, 1080, 650)).isEmpty(), "never " + other + " for 엄마");
        check(Macros.repairStranger(m, 2, steps.get(2), null).contains("누르지 않았어요"), "nothing known: not pressed");
        List<Macros.Step> fieldTap = List.of(steps.get(0), steps.get(1), steps.get(2), Macros.Step.of(Macros.TAP, KAKAO, field("메시지 입력", "message_edit_text", 2000), 0),
            steps.get(3), Macros.Step.of(Macros.TAP, KAKAO, t("전송", "send", 900, 2000, 1040, 2140), 0));
        check(!Macros.repairStranger(new Macros.Macro("", "엄마한테 곧 도착", fieldTap, 0, 0, 0, ""), 2, fieldTap.get(2), t("엄마친구 영희", "chat_title", 0, 500, 1080, 650)).isEmpty(),
            "a tap into the message field between the pick and 전송 still makes the pick who gets it");
        same("", Macros.repairStranger(m, 1, steps.get(1), t("채팅방", "tab", 200, 2200, 400, 2340)), "a tab before the pick is mended as before");
        List<Macros.Step> noSend = List.of(Macros.Step.open("com.android.settings", "설정", 0), Macros.Step.of(Macros.TAP, "com.android.settings", t("연결", "title", 0, 500, 1080, 650), 0),
            Macros.Step.of(Macros.TAP, "com.android.settings", t("Wi-Fi", "switch_widget", 0, 500, 1080, 650), 0));
        same("", Macros.repairStranger(new Macros.Macro("", "와이파이", noSend, 0, 0, 0, ""), 1, noSend.get(1), t("연결 및 공유", "title", 0, 500, 1080, 650)), "nothing sent after: mended as before");
        // A recorded tap on 전송 sends too.
        List<Macros.Step> tapped = List.of(Macros.Step.of(Macros.TAP, KAKAO, t("엄마", "chat_title", 0, 500, 1080, 650), 0),
            new Macros.Step(Macros.TYPE, KAKAO, "", field("메시지 입력", "message_edit_text", 2000), "곧 도착", "", 0, false, false),
            Macros.Step.of(Macros.TAP, KAKAO, t("전송", "send", 900, 2200, 1080, 2340), 0));
        check(!Macros.repairStranger(new Macros.Macro("", "x", tapped, 0, 0, 0, ""), 0, tapped.get(0), t("엄마친구 영희", "", 0, 500, 1080, 650)).isEmpty(), "before a recorded 전송 tap too");
    }

    // ── 재귀개선 6라운드: a value read on one screen and typed later (READ), and a repair that opened a page first ───────────
    static final String COUPANG = "com.coupang.mobile", NOTES = "com.samsung.android.app.notes";
    /** 쿠팡's cart as PhoneService reads it for a macro (each element with its place, idx). */
    static JSONObject cart(String price) {
        JSONObject c = obj("app", COUPANG, "screen", PHONE_ARR, "elements", arr(e("e0", "장바구니", "", "", "text", 40, 100, 600, 200),
            e("e1", "에어팟 프로 2세대", "item_name", "", "text", 40, 400, 800, 480), e("e2", price, "item_price", "", "text", 40, 500, 500, 560),
            e("e3", "결제하기", "pay", "click", "button", 0, 2200, 1080, 2340)));
        for (int i = 0; i < 4; i++) put(c.optJSONArray("elements").optJSONObject(i), "idx", i);
        return c;
    }
    static final JSONArray PHONE_ARR = arr(1080, 2340);
    static void round6() {
        JSONObject home = obj("app", COUPANG, "screen", PHONE_ARR, "elements", arr(e("e0", "장바구니", "cart", "click", "button", 0, 2200, 200, 2340)));
        JSONObject notes = obj("app", NOTES, "screen", PHONE_ARR, "elements", arr(e("e0", "새 노트 작성", "new", "click", "button", 900, 2100, 1040, 2240)));
        JSONObject edit = obj("app", NOTES, "screen", PHONE_ARR, "elements", arr(e("e0", "", "body", "edit,click", "input", 40, 300, 1040, 2000), e("e1", "저장", "save", "click", "button", 900, 100, 1040, 200)));
        put(edit.optJSONArray("elements").optJSONObject(0), "hint", "내용 입력");
        List<JSONObject[]> done = new ArrayList<>();
        done.add(new JSONObject[]{obj("action", "open_app", "app", "쿠팡"), null, obj("ok", true, "opened", COUPANG)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e0"), home, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "open_app", "app", "삼성 노트"), cart("189,000원"), obj("ok", true, "opened", NOTES)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e0"), notes, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "set_text", "element", "e0", "text", "에어팟 프로 2세대 189,000원"), edit, obj("ok", true)});
        done.add(new JSONObject[]{obj("action", "tap", "element", "e1"), edit, obj("ok", true)});
        String words = "쿠팡 장바구니에 담긴 에어팟 가격을 삼성 노트에 적어 줘";
        List<Macros.Step> steps = Macros.learned(done, words);
        check(steps != null, "learned");
        same(List.of(Macros.OPEN, Macros.TAP, Macros.READ, Macros.READ, Macros.OPEN, Macros.TAP, Macros.TYPE, Macros.TAP), kinds(steps), "two reads on the cart, right before leaving it: " + kinds(steps));
        Macros.Step type = steps.get(6);
        check(type.text().contains("{r") && !type.text().contains("189,000") && !type.text().contains("에어팟 프로 2세대"), "the typed text holds slots, not the old values: " + type.text());
        same("item_price", steps.get(2).target().vid().endsWith("item_price") ? "item_price" : steps.get(3).target().vid(), "the price is read by its view id");
        same(List.of(Macros.OPEN, Macros.TAP, Macros.OPEN, Macros.TAP, Macros.TYPE, Macros.TAP), kinds(Macros.learned(done)), "without the user's words: as before, nothing read");
        // The user said the name: only the price is read.
        List<Macros.Step> said = Macros.learned(done, "쿠팡 장바구니 에어팟 프로 2세대 가격을 노트에 적어 줘");
        int reads = 0; for (Macros.Step st : said) if (Macros.READ.equals(st.kind())) reads++;
        same(1, reads, "a value the user said is no read");
        // Read at play time: the price now, by its id; with no ids, by its role at its place; a field never.
        Macros.Target price = steps.get(2).target().vid().endsWith("item_price") ? steps.get(2).target() : steps.get(3).target();
        same("174,000원", Macros.read(cart("174,000원"), price), "the value shown now");
        JSONObject noIds = cart("174,000원");
        for (int i = 0; i < noIds.optJSONArray("elements").length(); i++) noIds.optJSONArray("elements").optJSONObject(i).remove("vid");
        same("174,000원", Macros.read(noIds, price), "no view ids: its role at its place");
        same("", Macros.read(edit, price), "not on this screen: nothing");
        String slot = type.text();
        java.util.Map<String, String> got = new java.util.HashMap<>();
        for (Macros.Step st : steps) if (Macros.READ.equals(st.kind())) got.put(st.text(), Macros.read(cart("174,000원"), st.target()));
        same("에어팟 프로 2세대 174,000원", Macros.filled(slot, got), "the slots filled");
        check(Macros.filled(slot, java.util.Map.of()) == null, "a slot not read: nothing typed");
        check(Macros.what(steps.get(2)).contains("읽"), "a read in words: " + Macros.what(steps.get(2)));

        // A repair that pressed ‘화면 모드’ first (다크 모드 moved inward): only the step's own control mends it.
        Macros.Target dark = new Macros.Target("switch_widget", "다크 모드", "", "", "android.widget.Switch", "switch", 2, new int[]{0, 600, 1080, 700}, PHONE, false, null);
        Macros.Step step = new Macros.Step(Macros.TAP, "com.android.settings", "", dark, "", "", 0, false, false);
        Macros.Target mode = new Macros.Target("title", "화면 모드", "", "", "android.view.ViewGroup", "view", 2, new int[]{0, 600, 1080, 700}, PHONE, false, null);
        Macros.Target darkNow = new Macros.Target("switch_widget", "다크 모드", "", "", "android.widget.Switch", "switch", 1, new int[]{0, 500, 1080, 600}, PHONE, false, null);
        check(!Macros.mends(step, mode), "the page opened on the way is not the step's control");
        check(Macros.mends(step, darkNow), "the same words: it");
        Macros.Target darkRenamed = new Macros.Target("switch_widget", "다크모드 사용", "", "", "android.widget.Switch", "switch", 1, new int[]{0, 500, 1080, 600}, PHONE, false, null);
        check(!Macros.mends(step, darkRenamed), "renamed, on its view id alone: not taken (the AI's done confirms it)");
        Macros.Target icon = new Macros.Target("more", "", "", "", "android.widget.ImageButton", "button", 0, new int[]{0, 0, 100, 100}, PHONE, false, null);
        check(Macros.mends(new Macros.Step(Macros.TAP, "x", "", icon, "", "", 0, false, false), icon), "an icon with no words: its view id");
        JSONObject display = obj("app", "com.android.settings", "screen", PHONE_ARR, "elements", arr(e("e0", "디스플레이", "", "", "text", 40, 100, 600, 200), e("e1", "화면 모드", "title", "click", "view", 0, 600, 1080, 700)));
        List<JSONObject[]> way = new ArrayList<>();
        way.add(new JSONObject[]{obj("action", "tap", "element", "e1"), display, obj("ok", true)});
        List<Macros.Step> detour = Macros.detour(way);
        check(detour != null && detour.size() == 1 && Macros.TAP.equals(detour.get(0).kind()) && "화면 모드".equals(detour.get(0).target().text()), "the page opened first is a step of its own: " + detour);
        way.add(new JSONObject[]{obj("action", "back"), display, obj("ok", true)});
        check(Macros.detour(way).size() == 2 && Macros.BACK.equals(Macros.detour(way).get(1).kind()), "back on the way too");
        check(Macros.detour(List.<JSONObject[]>of(new JSONObject[]{obj("action", "send"), display, obj("ok", true)})) == null, "a send is never a way there");
        Macros.Macro m = new Macros.Macro("", "다크 모드", List.of(Macros.Step.open("com.android.settings", "설정", 0),
            new Macros.Step(Macros.TAP, "com.android.settings", "", mode.withState(""), "", "", 0, false, false), step), 0, 0, 0, "");
        Macros.Macro fixed = Macros.rerouted(m, 2, detour, darkNow);
        same(4, fixed.steps().size(), "the page's press goes in before the step");
        same("화면 모드", fixed.steps().get(2).target().text(), "the new press");
        same("다크 모드", fixed.steps().get(3).target().text(), "then the step, on the control found");
        same(m.id(), fixed.id(), "the same macro");
        same(Macros.repaired(m, 2, darkNow).steps().size(), Macros.rerouted(m, 2, List.of(), darkNow).steps().size(), "no moves before: a plain repair");
        check(Macros.repairTask(m, 2, step).contains("페이지를 여는 버튼을 먼저"), "the repair may open the page first");
    }
}
