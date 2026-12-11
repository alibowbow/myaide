package dev.jun.gyeot;

import dev.jun.gyeot.core.AutomationGate;
import dev.jun.gyeot.core.SecurityLink;
import dev.jun.gyeot.core.WorkFence;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The AI 브라우저's essential guards without their false positives (준: needless limits off, the essential ones as strong): a link
 * or a card that shows a price opens its product page while a 구매·결제·송금 control, a checkout address and a form that pays stay
 * refused; "upgrade" is refused for a paid plan, not for a browser upgrade notice; banks, securities, pay and crypto exchanges
 * by their own domains, never a security news site or the World Bank; one Work job's uncertain step fences that job only; a
 * stop after refusals says what, where, when and what the user can do. Run by tools/build.py.
 */
final class BrowserSafetyRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static final String WORDS = "아이폰 17 찾아서 상품 페이지 열어 줘";

    public static void main(String[] args) throws Exception {
        money();
        addresses();
        banks();
        workFences();
        stopMessage();
        charts();
        phone();
        readOnlyWalk();
        youtubeComments();
        System.out.println("Browser safety regression checks passed: " + checked);
    }

    // ── The phone and 퍼레's hands: the same essential guards, a deletion the user asked for goes ahead ──

    private static JSONObject tap(String app, String appLabel, String label) {
        return new JSONObject().put("tool", "phone_action").put("action", "tap").put("snapshot_matches", true)
            .put("current", new JSONObject().put("observed", true).put("app", app).put("app_label", appLabel))
            .put("target", new JSONObject().put("label", label).put("role", "button").put("flags", "click"));
    }
    private static JSONObject menuRow(String app, String... parts) {
        JSONObject tap = tap(app, "메시지", parts[0]);
        tap.getJSONObject("target").put("list_item", true).put("parts", new JSONArray(java.util.List.of(parts))).put("label", String.join(" ", parts));
        return tap;
    }
    private static boolean phoneRuns(JSONObject step, String words) { return AutomationGate.phoneVerdict(step, words, true).allowed(); }

    private static void phone() {
        String sms = "com.samsung.android.messaging", gallery = "com.sec.android.gallery3d", youtube = "com.google.android.youtube", settings = "com.android.settings";
        // The deletions the user asked for: the delete button, the trash, a menu row, the dialog's confirm (was refused on the phone).
        check(phoneRuns(tap(sms, "메시지", "삭제"), "스팸 문자 지워 줘"), "스팸 문자 지워 줘: the delete button");
        check(phoneRuns(tap(gallery, "갤러리", "휴지통으로 이동"), "이 사진 삭제해 줘"), "이 사진 삭제해 줘: move to the trash");
        check(phoneRuns(tap(youtube, "YouTube", "삭제"), "유튜브 내 댓글 삭제해 줘"), "유튜브 내 댓글 삭제해 줘: the comment's delete");
        check(phoneRuns(menuRow(sms, "대화 삭제"), "스팸 문자 지워 줘"), "a menu row that only deletes");
        check(phoneRuns(tap(gallery, "Gallery", "Delete"), "delete this photo"), "in English too");
        check(AutomationGate.phone(tap(sms, "메시지", "삭제"), "스팸 문자 지워 줘") == AutomationGate.Tier.CONSEQUENTIAL, "a consequential step, not a routine one");
        check(phoneRuns(tap("com.coupang.mobile", "쿠팡", "필터 초기화"), "필터 초기화해 줘"), "필터 초기화 is no wipe");
        // A deletion nobody asked for, everything at once, an account, an app's data, a reset: still refused.
        check(!phoneRuns(tap(sms, "메시지", "삭제"), "스팸 문자 읽어 줘"), "a read is no deletion");
        check(!phoneRuns(tap(sms, "메시지", "삭제"), "엄마한테 답장해 줘"), "nor a reply");
        for (String label : new String[]{"모두 삭제", "전체 삭제", "계정 삭제", "휴지통 비우기", "초기화", "데이터 삭제", "저장공간 비우기", "Delete all", "Erase all data (factory reset)"})
            check(!phoneRuns(tap(settings, "설정", label), "스팸 문자 지워 줘"), "never, even with a deletion asked: " + label);
        check(!phoneRuns(menuRow(sms, "대화 삭제", "₩3,000"), "스팸 문자 지워 줘"), "a row that also shows a price");
        // Money and banking apps: never, whatever was said.
        check(!phoneRuns(tap("com.coupang.mobile", "쿠팡", "결제하기"), "쿠팡에서 결제해 줘"), "a payment");
        check(!phoneRuns(tap("com.kbstar.kbbank", "KB스타뱅킹", "삭제"), "알림 지워 줘"), "a bank app's delete");
        JSONObject bankNotice = tap("com.android.systemui", "System UI", "삭제");
        bankNotice.getJSONObject("target").put("system_ui", "notification").put("notification_app", "KB스타뱅킹");
        check(!phoneRuns(bankNotice, "알림 지워 줘"), "a bank app's notification");
        // The refusal says what and where.
        String why = AutomationGate.phoneVerdict(tap(settings, "설정", "모두 삭제"), "스팸 문자 지워 줘", true).message();
        check(why.contains("모두 삭제") && why.contains("설정") && why.contains("지울 것을 말해"), "says what, where and the way through: " + why);
        String pay = AutomationGate.phoneVerdict(tap("com.coupang.mobile", "쿠팡", "결제하기"), "쿠팡에서 결제해 줘", true).message();
        check(pay.contains("결제하기") && pay.contains("쿠팡") && pay.contains("직접"), "a payment refusal names the button and the app: " + pay);
        // 퍼레's and the alarms' words: a deletion asked for is taken, money, an account or a wipe is not.
        for (String asked : new String[]{"스팸 문자 지워 줘", "이 사진 삭제해 줘", "유튜브 내 댓글 삭제해 줘", "필터 초기화해 줘", "검색 기록 지워 줘", "delete this photo", "결제 내역 보여 줘"})
            check(!AutomationGate.requestsForbiddenStep(asked), "taken: " + asked);
        for (String asked : new String[]{"쿠팡에서 결제해 줘", "엄마한테 10만원 송금해 줘", "교통카드 충전해 줘", "카톡 탈퇴해 줘", "구글 계정 삭제해 줘", "사진 전체 삭제해 줘", "문자 모두 지워 줘",
                "모든 사진 지워 줘", "공장 초기화해 줘", "폰 초기화해 줘", "휴지통 비워 줘", "delete all my photos", "factory reset the phone", "넷플릭스 해지해 줘"})
            check(AutomationGate.requestsForbiddenStep(asked), "refused: " + asked);
    }

    /**
     * A read-only task goes through the page's own way between posts (2026-12-08 18:40: dcinside's 「목록보기」 button was refused
     * "읽기만 요청하셔서", and the job went back and forth by 뒤로 instead): a button that only opens a page to read, as a link does.
     * A form's submit, a deletion, a post and money stay as they were.
     */
    private static void readOnlyWalk() {
        String read = "특이점이 온다 갤러리 개념글 요약해 줘", url = "https://m.dcinside.com/board/thesingularity/123";
        for (String label : new String[]{"목록보기", "목록", "이전글", "다음글", "댓글 보기", "원문 보기", "전체글"}) {
            JSONObject b = new JSONObject().put("ref", "1:0").put("tag", "button").put("role", "button").put("label", label).put("type", "button");
            check(BrowserDecisionEvidence.tier(CLICK, page(url, b), read) == AutomationGate.Tier.ROUTINE, "a read-only task walks through: " + label);
        }
        for (String label : new String[]{"글쓰기 등록", "삭제", "구매하기", "댓글 등록"}) {
            JSONObject b = new JSONObject().put("ref", "1:0").put("tag", "button").put("role", "button").put("label", label).put("type", "button");
            check(BrowserDecisionEvidence.tier(CLICK, page(url, b), read) != AutomationGate.Tier.ROUTINE, "still not routine: " + label);
        }
    }

    /**
     * 2026-12-11 (준: "폰조작에서 유튜브 댓글 열때 열까요?라고 물어보는거 없애줘"): YouTube's own 댓글 button only opens the comment
     * section, so it is a routine press, even when the words only ask to read; writing, answering or liking stays as it was,
     * and another app's 댓글 is as before.
     */
    private static void youtubeComments() {
        String youtube = "com.google.android.youtube", read = "유튜브 댓글 읽어 줘";
        for (String label : new String[]{"댓글", "댓글 1,234개", "댓글 1.2천개", "댓글 3만개 보기", "Comments", "View 12 comments", "1.2K comments"}) {
            check(AutomationGate.phone(tap(youtube, "YouTube", label)) == AutomationGate.Tier.ROUTINE, "YouTube's comment button is routine: " + label);
            check(phoneRuns(tap(youtube, "YouTube", label), read), "and runs on words that only read: " + label);
        }
        JSONObject shorts = tap(youtube, "YouTube", "댓글 1,234개 · 1.2천");
        shorts.getJSONObject("target").put("parts", new JSONArray(java.util.List.of("댓글 1,234개", "1.2천")));
        check(AutomationGate.phone(shorts) == AutomationGate.Tier.ROUTINE, "a Short's button with its count beside it");
        JSONObject teaser = tap(youtube, "YouTube", "댓글 1.2천 · 영상 너무 좋네요");
        teaser.getJSONObject("target").put("parts", new JSONArray(java.util.List.of("댓글 1.2천", "영상 너무 좋네요")));
        check(AutomationGate.phone(teaser) == AutomationGate.Tier.ROUTINE, "the watch page's comments with the top comment's preview");
        JSONObject withReply = tap(youtube, "YouTube", "댓글 · 답글");
        withReply.getJSONObject("target").put("parts", new JSONArray(java.util.List.of("댓글", "답글")));
        check(AutomationGate.phone(withReply) != AutomationGate.Tier.ROUTINE, "a part that is a control of its own keeps it strict");
        for (String label : new String[]{"댓글 추가...", "댓글 등록", "답글", "좋아요", "구독", "댓글 달기"})
            check(AutomationGate.phone(tap(youtube, "YouTube", label)) != AutomationGate.Tier.ROUTINE, "still not routine on YouTube: " + label);
        for (String app : new String[]{"com.instagram.android", "com.nhn.android.search"})
            check(AutomationGate.phone(tap(app, "앱", "댓글 12개")) != AutomationGate.Tier.ROUTINE, "another app's 댓글 is as before: " + app);
    }

    private static JSONObject page(String url, JSONObject... elements) {
        JSONArray list = new JSONArray();
        for (JSONObject e : elements) list.put(e);
        return new JSONObject().put("ok", true).put("url", url).put("document", "d1").put("elements", list);
    }
    private static JSONObject link(String label, String href) {
        return new JSONObject().put("ref", "1:0").put("tag", "a").put("label", label).put("href", href).put("navigation_kind", "public_get");
    }
    private static JSONObject control(String tag, String role, String label) {
        return new JSONObject().put("ref", "1:0").put("tag", tag).put("role", role).put("label", label).put("type", "button".equals(tag) ? "submit" : "");
    }
    private static final JSONObject CLICK = new JSONObject().put("action", "click").put("document", "d1").put("ref", "1:0");
    private static AutomationGate.Tier click(JSONObject element, String url) {
        return BrowserDecisionEvidence.tier(CLICK, page(url, element), WORDS);
    }
    private static boolean refused(JSONObject element) { return click(element, "https://shop.example.com/products") == AutomationGate.Tier.FORBIDDEN; }
    private static boolean opens(String url) {
        JSONObject open = new JSONObject().put("action", "open").put("url", url);
        return BrowserDecisionEvidence.tier(open, null, WORDS) != AutomationGate.Tier.FORBIDDEN;
    }

    private static void money() {
        // A link or a card that shows a price only opens the product page.
        check(!refused(link("아이폰 17 1,250,000원", "https://shop.example.com/products/17")), "a product link showing its price opens");
        check(!refused(link("1,250,000원", "https://shop.example.com/products/17")), "a price that links to its product page opens");
        check(!refused(link("Apple iPhone 17 $999", "https://shop.example.com/products/17")), "a product link in dollars opens");
        check(!refused(control("div", "link", "아이폰 17 1,250,000원 무료배송")), "a product card showing its price opens");
        check(!refused(control("div", "button", "아이폰 17 1,250,000원")), "a short product card showing its price opens");
        check(!refused(control("button", "", "장바구니 담기")), "putting in the cart is no payment");
        check(!refused(control("button", "", "1,000원 할인 쿠폰 받기")) && !refused(control("button", "", "Get $10 off")), "taking a coupon pays nothing");
        check(!refused(link("Pro $20/month", "https://app.example.com/pricing/pro")), "a plan's price that links to its page opens it");
        check(refused(control("button", "", "Pro $20/month")), "a plan's price on a button is refused");
        // The words of a control that buys, pays or moves money.
        for (String label : new String[]{"구매하기 1,250,000원", "1,250,000원 구매", "바로구매", "결제하기", "₩12,000", "$4.99", "월 9,900원 구독하기", "Get Pro for $20/month",
                "송금", "송금하기", "이체", "Send money", "Buy now", "Place order", "Checkout", "Pay now", "후원하기", "선물하기", "Donate", "Top up", "충전하기",
                "쿠키 3개로 보기", "Unlock for 3 coins", "Upgrade plan", "Upgrade to Pro", "프리미엄으로 업그레이드", "요금제 업그레이드", "업그레이드", "Upgrade"})
            check(refused(control("button", "", label)), "refused: " + label);
        check(refused(link("구매하기 1,250,000원", "https://shop.example.com/products/17")), "a link that says buy is refused even to a product page");
        check(refused(link("아이폰 17 1,250,000원", "https://shop.example.com/checkout?item=17")), "a priced link to a checkout is refused");
        // The form a button submits: a 확인 that sends a payment form.
        check(refused(control("button", "", "확인").put("form_action", "https://shop.example.com/order/pay")), "a button whose form pays is refused");
        check(!refused(control("button", "", "확인").put("form_action", "https://shop.example.com/search")), "a button whose form searches is not");
        // An upgrade that is no paid plan.
        check(!refused(control("button", "", "브라우저 업그레이드 안내")), "a browser upgrade notice");
        check(!refused(link("Chrome 업그레이드", "https://www.google.com/chrome/")), "a browser upgrade link");
        check(!refused(control("button", "", "앱 업그레이드")), "an app upgrade");
        check(!refused(control("button", "", "프로그램 업그레이드")) && !refused(control("button", "", "Upgrade your browser")), "a program or browser upgrade");
        // Clearing history, a cache or a chat stays refused.
        for (String label : new String[]{"Clear history", "Clear cache", "기록 삭제", "대화 기록 지우기", "검색 기록 삭제", "Delete account", "회원 탈퇴", "휴지통 비우기"})
            check(refused(control("button", "", label)), "refused: " + label);
        // A deletion the user asked for runs; never an account, never everything.
        JSONObject delete = control("button", "", "삭제");
        check(BrowserDecisionEvidence.tier(CLICK, page("https://mail.example.com/", delete), "이 메일 삭제해 줘") == AutomationGate.Tier.CONSEQUENTIAL, "the asked deletion");
        check(BrowserDecisionEvidence.tier(CLICK, page("https://mail.example.com/", control("button", "", "전체 삭제")), "이 메일 삭제해 줘") == AutomationGate.Tier.FORBIDDEN, "never everything");
        // Typing a card number or a password never runs.
        JSONObject card = new JSONObject().put("ref", "1:0").put("tag", "input").put("type", "text").put("label", "카드번호").put("autocomplete", "cc-number").put("editable", true);
        JSONObject type = new JSONObject().put("action", "type").put("document", "d1").put("ref", "1:0").put("text", "4111 1111 1111 1111");
        check(BrowserDecisionEvidence.tier(type, page("https://shop.example.com/", card), "카드번호 넣어 줘") == AutomationGate.Tier.FORBIDDEN, "a card number is never typed");
    }

    private static void addresses() {
        for (String url : new String[]{"https://shop.example.com/checkout", "https://shop.example.com/cart/checkout?step=2", "https://shop.example.com/order/confirm",
                "https://shop.example.com/order/pay", "https://shop.example.com/payment", "https://shop.example.com/api/pay", "https://shop.example.com/pay.do?id=3",
                "https://shop.example.com/billing", "https://example.com/settings/billing/upgrade", "https://shop.example.com/purchase?item=4",
                "https://shop.example.com/orderSheet?item=1", "https://bank.example.com/transfer", "https://cafe.example.com/post/3/delete",
                "https://shop.example.com/cart?action=checkout", "https://shop.example.com/do?cmd=pay"})
            check(!opens(url), "refused address: " + url);
        for (String url : new String[]{"https://shop.example.com/list?sort=order", "https://shop.example.com/list?orderby=price&order=asc", "https://shop.example.com/list?order=desc",
                "https://shop.example.com/my/orders", "https://shop.example.com/order/123", "https://shop.example.com/products/17", "https://www.example.com/browser-upgrade",
                "https://news.example.com/economy/payments-industry-grows", "https://shop.example.com/search?q=pay"})
            check(opens(url), "opens: " + url);
    }

    private static void banks() {
        for (String url : new String[]{"https://www.kbstar.com/", "https://obank.kbstar.com/quics?page=C025255", "https://m.wooribank.com/", "https://www.shinhan.com/",
                "https://banking.nonghyup.com/", "https://www.kakaobank.com/", "https://www.tossbank.com/", "https://www.kiwoom.com/", "https://securities.miraeasset.com/",
                "https://upbit.com/exchange?code=CRIX.UPBIT.KRW-BTC", "https://www.bithumb.com/", "https://www.binance.com/en", "https://www.coinbase.com/", "https://toss.im/",
                "https://pay.naver.com/", "https://new-m.pay.naver.com/historybenefit", "https://www.kakaopay.com/", "https://checkout.stripe.com/c/pay/cs_test",
                "https://www.paypal.com/signin", "https://www.chase.com/", "https://pay.example.com/"})
            check(AutomationGate.bankingHost(url), "a money site: " + url);
        for (String url : new String[]{"https://www.worldbank.org/en/home", "https://www.securityweek.com/patch-tuesday", "https://krebsonsecurity.com/2026/11/",
                "https://www.boannews.com/media/view.asp?idx=1", "https://www.dailysecu.com/news/articleView.html?idxno=1", "https://www.hankyung.com/securities",
                "https://securityblog.example.org/", "https://en.wikipedia.org/wiki/Bank", "https://www.wise.example/", "https://www.giftcard.example.com/",
                "https://cardnews.example.com/", "https://www.mybanker-news.example/", "https://kbstar.com.offer.example/"})
            check(!AutomationGate.bankingHost(url), "no money site: " + url);
        // A page of a bank is never operated; a security news page is.
        JSONObject bankPage = page("https://obank.kbstar.com/quics", control("button", "", "조회"));
        check(BrowserDecisionEvidence.tier(CLICK, bankPage, "잔액 조회해 줘") == AutomationGate.Tier.FORBIDDEN, "a bank's page is never operated");
        check(BrowserDecisionEvidence.tier(CLICK, page("https://www.boannews.com/media/list.asp", link("다음 기사", "https://www.boannews.com/media/view.asp?idx=2")), "보안뉴스 읽어 줘")
            != AutomationGate.Tier.FORBIDDEN, "a security news page is read");
        // The look-alike check stays SecurityLink's.
        check(SecurityLink.inspect("https://upbit.com.offer.example/", "").block(), "an upbit look-alike is blocked");
        check(SecurityLink.inspect("https://kr.tradingview.com/", "").official().equals("tradingview.com"), "TradingView's own domain");
    }

    private static JSONObject row(String job, String receipt) {
        return new JSONObject().put("version", 1).put("receipt_id", receipt).put("job_id", job).put("request", "영상 올리기").put("url", "https://studio.youtube.com")
            .put("reason", "awaiting_acknowledgement").put("action", "click").put("state", "awaiting_acknowledgement").put("tier", "consequential").put("at", 1_000L);
    }
    private static void workFences() throws Exception {
        WorkFence fence = WorkFence.read("");
        check(fence.rows().isEmpty() && fence.save().isEmpty(), "no fence");
        fence.put(row("upload-1", "r1"));
        // Another Work job's tab is not stopped by it; the same job is (its step may have run), and waits while it is in flight.
        check(fence.reserve("blog-2", Set.of()).step() == WorkFence.Step.RESERVE, "another Work job reserves its own step");
        WorkFence.Decision same = fence.reserve("upload-1", Set.of());
        check(same.step() == WorkFence.Step.BLOCKED && "r1".equals(same.earlier().optString("receipt_id")), "the same job is stopped by its own uncertain step");
        check(fence.reserve("upload-1", Set.of("r1")).step() == WorkFence.Step.WAIT, "its step still in flight is waited for");
        fence.put(row("blog-2", "r2"));
        WorkFence kept = WorkFence.read(fence.save());
        check(kept.rows().size() == 2 && "r2".equals(kept.job("blog-2").optString("receipt_id")) && kept.receipt("r1") != null, "both kept, each by its job");
        check(kept.removeReceipt("r1") && kept.job("upload-1") == null && kept.job("blog-2") != null, "the user's check lifts that one only");
        check(kept.removeReceipt("r2") && kept.save().isEmpty(), "none left");
        // The record of an older version: one row for one job.
        WorkFence legacy = WorkFence.read(row("upload-1", "r9").toString());
        check(legacy.job("upload-1") != null && legacy.reserve("blog-2", Set.of()).step() == WorkFence.Step.RESERVE, "an older single record fences its own job only");
        // A record from before steps were tiered, held by no running job, is released.
        JSONObject untiered = row("upload-1", "r8"); untiered.remove("tier");
        WorkFence old = WorkFence.read(untiered.toString());
        check(old.reserve("upload-1", Set.of()).step() == WorkFence.Step.RESERVE && old.rows().isEmpty(), "an untiered old record is released");
        try { WorkFence.read("{broken"); check(false, "unreadable fails closed"); } catch (Exception unreadable) { checked++; }
    }

    /**
     * A chart (준: "트레이딩뷰 조작실패"): look changes nothing and always runs; a chart site's own rows (plain <div>s the bridge
     * now lists) and a point on its canvas run for the user's "자유롭게 설정해서", and the same guards hold for them: a row
     * named for a purchase and anything on a bank's or an exchange's site never run.
     */
    private static void charts() {
        JSONObject look = new JSONObject().put("action", "look");
        check(BrowserDecisionEvidence.tier(look, null, "차트 분석해줘") == AutomationGate.Tier.OBSERVATION, "look is an observation, as read is");
        check(BrowserDecisionEvidence.verdict(look, page("https://kr.tradingview.com/chart/"), "이 차트 설명만 해줘").allowed(), "a look runs for a read-only request too");
        String words = "너 스스로 자유롭게 설정해서 분석";
        JSONObject row = new JSONObject().put("ref", "1:0").put("tag", "div").put("role", "").put("label", "Bollinger Bands").put("in_dialog", true);
        check(BrowserDecisionEvidence.verdict(CLICK, page("https://kr.tradingview.com/chart/", row), words).allowed(), "a chart site's indicator row is pressed for the user's request");
        JSONObject chart = new JSONObject().put("ref", "1:0").put("tag", "canvas").put("role", "").put("label", "BINANCE:SOXLUSDT.P, 4 시간 에 대한 차트").put("drawing", true);
        JSONObject point = new JSONObject(CLICK.toString()).put("x", 640).put("y", 410);
        check(BrowserDecisionEvidence.verdict(point, page("https://kr.tradingview.com/chart/", chart), words).allowed(), "a point on the chart (a trend line's end) is pressed");
        JSONObject buy = new JSONObject().put("ref", "1:0").put("tag", "div").put("role", "").put("label", "구매하기 1,250,000원");
        check(!BrowserDecisionEvidence.verdict(CLICK, page("https://shop.example.com/products/17", buy), "아이폰 17 사 줘").allowed(), "a page-made row named for a purchase still never runs");
        check(!BrowserDecisionEvidence.verdict(point, page("https://www.upbit.com/exchange", chart), "차트에 선 그어줘").allowed(), "a point on an exchange's chart never runs");
    }

    private static void stopMessage() {
        JSONObject buy = control("button", "", "구매하기 1,250,000원");
        JSONObject page = page("https://shop.example.com/products/17", buy);
        AutomationGate.Verdict verdict = BrowserDecisionEvidence.verdict(CLICK, page, "아이폰 17 사 줘");
        check(!verdict.allowed() && verdict.message().contains("구매하기 1,250,000원"), "the refusal names the control: " + verdict.message());
        long at = java.time.ZonedDateTime.of(2026, 11, 28, 14, 5, 0, 0, java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        String stop = BrowserDecisionEvidence.refusalStop(CLICK, page, verdict, 7, "아이폰 17 사 줘", at);
        check(stop.contains("shop.example.com") && stop.contains("구매하기 1,250,000원") && stop.contains("14:05") && stop.contains("아이폰 17 사 줘")
            && stop.contains("실행하지 않았") && stop.contains("직접"), "the stop says what, where, when, for which request and what to do: " + stop);
        AutomationGate.Verdict bank = BrowserDecisionEvidence.verdict(CLICK, page("https://obank.kbstar.com/quics", control("button", "", "조회")), "잔액 조회해 줘");
        check(bank.message().contains("obank.kbstar.com"), "a bank refusal names the site: " + bank.message());
        // Coupang: reached under a compatibility name for the user's own browsing (core/SiteCompat); the AI never opens or works it.
        AutomationGate.Verdict coupang = BrowserDecisionEvidence.verdict(CLICK, page("https://www.coupang.com/np/search?q=ramen", control("a", "", "신라면 5개입")), "쿠팡에서 라면 찾아 줘");
        check(!coupang.allowed() && coupang.message().contains("쿠팡") && coupang.message().contains("직접"), "the AI does not work Coupang: " + coupang.message());
        AutomationGate.Verdict openCoupang = BrowserDecisionEvidence.verdict(new JSONObject().put("action", "open").put("url", "https://m.coupang.com/"), null, "쿠팡 열어 줘");
        check(!openCoupang.allowed() && openCoupang.message().contains("쿠팡"), "the AI does not open Coupang: " + openCoupang.message());
        AutomationGate.Verdict other = BrowserDecisionEvidence.verdict(CLICK, page("https://shopping.naver.com/search?q=ramen", control("a", "", "신라면 5개입")), "네이버 쇼핑에서 라면 찾아 줘");
        check(!other.message().contains("쿠팡"), "another shop is not refused as Coupang: " + other.message());
        JSONObject open = new JSONObject().put("action", "open").put("url", "https://shop.example.com/checkout");
        AutomationGate.Verdict checkout = BrowserDecisionEvidence.verdict(open, null, "결제 페이지 열어 줘");
        check(checkout.message().contains("shop.example.com"), "a refused address names its site: " + checkout.message());
    }
}
