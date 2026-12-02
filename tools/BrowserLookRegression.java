package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * AI 브라우저 on a chart (준: "트레이딩뷰 조작실패"): asked "너 스스로 자유롭게 설정해서 분석" on TradingView, it could not add an
 * indicator, said "화면 텍스트의 수치만 읽을 수 있어서 캔들 모양이나 지표의 시각적 흐름은 직접 보지 못했습니다" and handed the
 * choice back ("어떤 지표를 추가할지 정해 주시거나"). Checked: the planner may look (a picture of the tab, BrowserLook) and click a
 * point of a drawing (x, y); the picture leaves the result and rides with the next request only, at a size the vision models
 * take; the planner is told to look rather than say it cannot see, to decide what the user left to it and to say what blocked it;
 * Gemini Live and voice are offered neither; and the two answers go back to the planner once each, on a chart and never on a
 * page of words, a courtesy at the end of an answer never read as handing the choice back. After a switch to an AI that reads
 * words only, no picture is claimed. The picture is painted over where the read hides things (sign-in, code, card fields), and
 * not sent when those cannot be placed. Run by tools/build.py.
 */
final class BrowserLookRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    private static String refused(java.util.function.Supplier<Object> call) {
        try { call.get(); } catch (IllegalArgumentException e) { return e.getMessage(); }
        return null;
    }
    // 준's own words and the answer the browser AI gave him (its last two paragraphs).
    static final String ASKED = "너 스스로 자유롭게 설정해서 분석";
    static final String ANSWERED = "차트를 직접 바꿔 가며 분석하려 했지만 완료하지 못했습니다. 지표 검색창에서 이동평균 계열 지표를 찾아 추가하려는 시도가 여러 번 있었으나, 현재 차트에는 이동평균선이 추가되어 있지 않고 지표는 기존 RSI만 보입니다.\n"
        + "화면 텍스트의 수치만 읽을 수 있어서 캔들 모양이나 지표의 시각적 흐름은 직접 보지 못했습니다. 이동평균선, 볼린저밴드, MACD 중 어떤 지표를 추가할지 정해 주시거나, 다시 진행하라고 하시면 제가 골라 추가해서 분석하겠습니다. 이 내용은 투자 조언이 아닙니다.";
    static final String ANALYSED = "SOXLUSDT.P 4시간봉: 20 이동평균(38.1) 위에서 종가 38.98, 볼린저밴드 상단 39.6에 다가가고 있어요. RSI(14) 62.79로 70 아래라 과매수 직전입니다. "
        + "지지는 38.74, 저항은 39.22이고, 차트에서 11월 말부터 저점이 높아지는 흐름이 보여요. 이 내용은 투자 조언이 아닙니다.";
    public static void main(String[] args) {
        actions();
        prompts();
        picture();
        covers();
        answers();
        honest();
        withheld();
        groqStep();
        System.out.println("BrowserLookRegression: " + checked + " checks passed");
    }

    /** look and a point click are browser_control actions; Gemini Live and voice are not offered them. */
    static void actions() {
        JSONObject look = BrowserTools.validate(new JSONObject().put("action", "look"));
        same("look", look.optString("action"), "look is an action (the old engine refused it: 지원하지 않는 브라우저 동작이에요)");
        JSONObject point = BrowserTools.validate(new JSONObject().put("action", "click").put("document", "d").put("ref", "3:0").put("x", 812).put("y", "430.5")
            .put("picture_width", 99999).put("picture_height", 1));
        check(point.optDouble("x") == 812 && point.optDouble("y") == 430.5, "a click keeps its point (a numeral in a string too): " + point);
        check(!point.has("picture_width") && !point.has("picture_height"), "the picture's size is the engine's to give, never the plan's: " + point);
        check(refused(() -> BrowserTools.validate(new JSONObject().put("action", "click").put("document", "d").put("ref", "3:0").put("x", -4).put("y", 3))) != null, "a point off the picture is refused");
        check(refused(() -> BrowserTools.validate(new JSONObject().put("action", "click").put("document", "d").put("ref", "3:0").put("x", "왼쪽").put("y", 3))) != null, "a point that is not a number is refused");
        check(refused(() -> BrowserTools.validate(new JSONObject().put("action", "type").put("document", "d").put("ref", "3:0").put("text", "a").put("x", 1).put("y", 1))) != null, "only a click takes a point");
        check(refused(() -> BrowserTools.validate(new JSONObject().put("action", "click").put("x", 1).put("y", 1))) != null, "a point click still names the drawing it presses (document, ref)");
        JSONObject plan = BrowserTools.plan("{\"action\":\"look\"}");
        same("look", plan.optString("action"), "the planner's look is read as a step");
        String declared = BrowserTools.declaration().toString();
        check(declared.contains("\"look\"") && declared.contains("\"x\"") && declared.contains("\"y\""), "browser_control offers look and a point");
        String live = BrowserTools.liveDeclaration().toString();
        check(!live.contains("\"look\"") && !live.contains("\"x\"") && live.contains("\"read\"") && live.contains("\"click\""), "Gemini Live (no planner step to carry a picture) gets every action but look: " + live);
        String voice = BrowserTools.voiceDeclaration().toString();
        check(!voice.contains("\"look\"") && !voice.contains("\"x\""), "voice reads, switches and stops only");
        same("페이지 그림 보는 중", BrowserTools.actionLabel("look"), "look's status line");
    }

    /** The planner is told to look, to press points, to decide what was left to it and to say what blocked it. */
    static void prompts() {
        String planner = BrowserTools.plannerInstructions();
        check(planner.contains("look reads the page again and takes a picture of the tab"), "the planner knows look");
        check(planner.contains("Never say you cannot see the page or its chart: look."), "the planner never says it cannot see");
        check(planner.contains("click with x and y") && planner.contains("a trend line: click the tool's button, then click the line's two ends"), "the planner knows a point click and a chart tool's two points");
        check(planner.contains("type the indicator's name in its search box, then click its row"), "the planner knows a chart site's indicators dialog");
        check(planner.contains("try the other language, as 이동평균 or Moving Average"), "and that its names may be in the other language (\"이동평균\" finds only MACD there)");
        check(planner.contains("an indicator is added when its name shows in the chart's legend"), "the planner checks the legend before adding an indicator again");
        check(planner.contains("A sign-up, sign-in or upgrade box that comes up after a click is what blocked that step") && planner.contains("never sign up or sign in for the user")
            && planner.contains("https://s.tradingview.com/widgetembed/?symbol="), "a signed-out chart's free-account box is what blocked adding the indicator: said, never signed up for, and the widget chart (indicators without an account) used instead");
        check(planner.contains("make them yourself") && planner.contains("never end by asking the user to choose"), "the planner decides what the user left to it");
        check(planner.contains("finish blocked and say what you tried, on which site and control, and what stopped it"), "a blocked task says what was tried, where, and what stopped it");
    }

    /** look's picture: out of the result, an image part the size the vision models take, kept apart from the history. */
    static void picture() {
        int[] phone = BrowserLook.size(2560, 1800);
        check(phone[0] <= BrowserLook.LONG_SIDE && phone[1] <= BrowserLook.LONG_SIDE && (long) phone[0] * phone[1] <= BrowserLook.PIXELS, "a large picture is made smaller: " + phone[0] + "x" + phone[1]);
        check(Math.abs((double) phone[0] / phone[1] - 2560.0 / 1800) < 0.01, "its shape kept");
        int[] small = BrowserLook.size(800, 600);
        check(small[0] == 800 && small[1] == 600, "a small picture is sent as taken");
        String data = "/9j/" + "A".repeat(4000);
        JSONObject seen = new JSONObject().put("ok", true).put("document", "d").put("elements", new JSONArray()).put("picture_data", data)
            .put("picture_mime", "image/jpeg").put("picture_width", 1324).put("picture_height", 868);
        JSONObject part = BrowserLook.take(seen);
        check(part != null && WorkBook.IMAGE.equals(part.optString("kind")) && "image/jpeg".equals(part.optString("mime")) && data.equals(part.optString("data")), "the picture becomes an image part: " + (part == null ? null : part.optString("kind")));
        check(!seen.has("picture_data") && !seen.toString().contains(data), "the picture's bytes leave the result (they never go into the planner's history)");
        check(seen.optJSONObject("picture") != null && seen.optJSONObject("picture").optInt("width") == 1324 && seen.optJSONObject("picture").optInt("height") == 868, "the result keeps the picture's size: " + seen.optJSONObject("picture"));
        JSONObject unseen = new JSONObject().put("ok", true).put("look_failed", "이 탭이 지금 그려지고 있지 않아요");
        check(BrowserLook.take(unseen) == null && !unseen.has("picture"), "a look without a picture keeps its read and says why");
        for (String brain : new String[]{"claude", "gpt", "grok", "gemini", "nim"}) check(BrowserLook.sees(brain), brain + " takes the picture");
        check(!BrowserLook.sees("antigravity") && !BrowserLook.sees("none"), "Antigravity and Live direct do not");
        check(BrowserLook.files(part, "claude") != null && BrowserLook.files(part, "claude").optJSONObject(0) == part && BrowserLook.files(null, "claude") == null, "the next request carries the picture");
        check(BrowserLook.files(part, "antigravity") == null, "a step moved to Antigravity by a usage limit carries none (it got an 'attached image' it never had)");
        check(!BrowserLook.sees("groq") && BrowserLook.files(part, "groq") == null, "Groq (words only) carries none either");
        // Antigravity chosen in the browser (준: "Ai브라우저에 안티그래비티 모델 선택이 안돼"): its answer says once that the drawing was not seen.
        String words = BrowserLook.wordsOnly("RSI는 55예요.", "Antigravity");
        check(words.startsWith("RSI는 55예요.") && words.endsWith("Antigravity" + BrowserLook.WORDS_ONLY_SAID), "a words-only AI's answer says it read the page's words: " + words);
        same(words, BrowserLook.wordsOnly(words, "Antigravity"), "said once");
        same(ANSWERED.strip(), BrowserLook.wordsOnly(ANSWERED, "Antigravity"), "not when the answer says it could not see the drawing already");
        check(BrowserLook.WORDS_ONLY.startsWith("No picture is attached") && BrowserLook.WORDS_ONLY.contains("never describe a drawn part") && BrowserLook.ATTACHED.startsWith("The image attached"),
            "and is told no picture is attached, never that one is");
        JSONObject covered = new JSONObject().put("ok", true).put("picture_data", data).put("picture_width", 800).put("picture_height", 600).put("picture_covered", 2);
        BrowserLook.take(covered);
        check(!covered.has("picture_covered") && covered.optJSONObject("picture").optString("note").contains("Grey boxes cover 2 parts hidden from you"), "a picture painted over says so: " + covered.optJSONObject("picture"));
        check(MainAttachments.turn("task", new JSONArray().put(part)).optJSONObject(0).optJSONArray("files").optJSONObject(0).optString("data").equals(data), "the request carries it as an attached image");
        JSONArray claude = ClaudeProtocol.conversation(MainAttachments.turn("{\"user_request\":\"분석\"}", new JSONArray().put(part)));
        Object content = claude.optJSONObject(0).opt("content");
        check(content instanceof JSONArray blocks && "image".equals(blocks.optJSONObject(0).optString("type")) && "text".equals(blocks.optJSONObject(1).optString("type")), "Claude gets an image block before the step's text: " + content);
        JSONArray gemini = GeminiWork.contents(MainAttachments.turn("step", new JSONArray().put(part)));
        check(gemini.optJSONObject(0).optJSONArray("parts").optJSONObject(0).has("inline_data"), "Gemini gets it inline");
    }

    /**
     * The words-only line is said only while the last look's picture reached no AI: Antigravity looked at a TradingView chart
     * (its picture held back), its limit moved the task to GPT, GPT looked and answered from the candles, and the answer still
     * ended with "Antigravity는 화면 그림을 받지 못해서 … 보지 못하고 페이지 글로만 확인했어요".
     */
    static void withheld() {
        java.util.function.UnaryOperator<String> name = ai -> ai.equals("antigravity") ? "Antigravity" : ai;
        BrowserLook.Withheld w = new BrowserLook.Withheld();
        same("RSI 55, 캔들은 상승 추세예요.", w.answer("RSI 55, 캔들은 상승 추세예요.", name), "no look held back: the answer as given");
        w.heldBack("antigravity");
        check(w.answer("RSI는 55예요.", name).endsWith("Antigravity" + BrowserLook.WORDS_ONLY_SAID), "held back from Antigravity: said");
        w.delivered();
        same("RSI 55, 캔들은 상승 추세예요.", w.answer("RSI 55, 캔들은 상승 추세예요.", name), "GPT then got a look's picture: not said (it saw the candles)");
        same("", w.from(), "nothing withheld any more");
        w.heldBack("antigravity"); w.heldBack("groq");
        check(w.answer("RSI는 55예요.", name).endsWith("groq" + BrowserLook.WORDS_ONLY_SAID), "the last AI it was held back from is named");
        System.out.println("Words-only line only while no look's picture reached an AI: ok");
    }

    /**
     * Groq decides the browser's steps: its free minute (GPT OSS 8,000 tokens, the planner's instructions about 3,600 of them)
     * is smaller than a step on a long page with the last pages (12,000 characters of text and 150 controls each), so the step
     * was refused unsent on nearly every page (askWhole) and Groq alone ended every task at step 1. BrowserFit makes it fit: the
     * earlier pages left out (their actions kept), the newest cut to its first part, said in the step; whole when it fits.
     */
    static void groqStep() {
        BrowserFit.Count count = text -> { long wide = 0; for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= 0x0300) wide++; return (int) (wide + (text.length() - wide + 2) / 3); };
        int room = 8000 - 2000 - count.tokens(BrowserTools.plannerInstructions()) - 300;
        JSONArray history = new JSONArray();
        StringBuilder words = new StringBuilder(); while (words.length() < 12000) words.append("오늘의 주요 뉴스 제목과 요약이 이어지는 문단입니다. ");
        for (int page = 0; page < 3; page++) {
            JSONArray elements = new JSONArray();
            for (int i = 0; i < 150; i++) elements.put(new JSONObject().put("ref", page + ":" + i).put("tag", "a").put("type", "").put("label", "기사 " + i + " 제목이 여기 있어요")
                .put("disabled", false).put("role", "").put("editable", false).put("readonly", false).put("selected", false).put("current", false)
                .put("selection_hint", false).put("checked", false).put("placeholder", "").put("href", "https://news.naver.com/article/" + i).put("navigation_kind", "public_get"));
            JSONObject seen = new JSONObject().put("ok", true).put("document", "doc" + page).put("title", "네이버 뉴스").put("url", "https://news.naver.com/").put("text", words.substring(0, 12000)).put("elements", elements);
            history.put(page == 0 ? new JSONObject().put("observation", seen) : new JSONObject().put("action", new JSONObject().put("action", "click").put("ref", (page - 1) + ":3")).put("observation", seen));
        }
        JSONObject step = new JSONObject().put("user_request", "오늘 경제 뉴스 세 개 요약해 줘").put("user_messages", new JSONArray().put("오늘 경제 뉴스 세 개 요약해 줘")).put("browser_history", history);
        check(count.tokens(step.toString()) > 8000, "the step as it is: over the minute (" + count.tokens(step.toString()) + " tokens)");
        String sent = BrowserFit.fit(step, room, count);
        check(sent != null && count.tokens(sent) <= room, "fitted into the minute: " + (sent == null ? "null" : count.tokens(sent) + " tokens of " + room));
        JSONObject fitted = new JSONObject(sent);
        JSONArray kept = fitted.getJSONArray("browser_history");
        same(3, kept.length(), "every step of the history kept");
        check(!kept.getJSONObject(0).has("observation") && !kept.getJSONObject(1).has("observation") && kept.getJSONObject(1).getJSONObject("action").optString("ref").equals("0:3"),
            "the earlier pages left out, their actions kept (nothing is done twice)");
        JSONObject newest = kept.getJSONObject(2).getJSONObject("observation");
        JSONArray shown = newest.getJSONArray("elements");
        check(shown.length() > 0 && shown.getJSONObject(0).optString("ref").equals("2:0") && shown.getJSONObject(0).optString("href").endsWith("/0"), "the newest page's first controls are there: " + shown.length());
        check(!shown.getJSONObject(0).has("disabled") && fitted.optString("element_fields").equals(BrowserFit.DEFAULTS), "false and empty fields left out, and said");
        JSONObject cut = newest.getJSONObject("shortened");
        check(cut.getInt("elements_total") == 150 && cut.getInt("elements_shown") == shown.length() && cut.getInt("text_total") == 12000 && cut.getInt("text_shown") == newest.getString("text").length()
            && cut.getString("note").contains("scroll or find"), "the step says how much of the page is shown and how to reach the rest: " + cut);
        check(fitted.optString("earlier_pages").equals(BrowserFit.EARLIER), "and that the earlier pages were left out");
        same("오늘 경제 뉴스 세 개 요약해 줘", fitted.getString("user_request"), "the request whole");
        JSONObject small = new JSONObject().put("user_request", "검색").put("browser_history", new JSONArray().put(new JSONObject().put("observation", new JSONObject().put("text", "짧은 페이지").put("elements", new JSONArray()))));
        same(small.toString(), BrowserFit.fit(small, room, count), "a step that fits goes whole");
        JSONObject huge = new JSONObject().put("user_request", words.toString()).put("browser_history", new JSONArray());
        check(BrowserFit.fit(huge, room, count) == null, "a request bigger than the minute by itself does not fit (the next AI takes it)");
        System.out.println("Groq's browser step fits its minute: ok");
    }

    /** The answers a task does not end on, once each: "I could not see it" when it could look, and choices handed back. */
    static void answers() {
        check(BrowserLook.blind(ANSWERED), "the answer 준 got says it could not see the chart");
        check(BrowserLook.blind("I can only read the text on the page, so I cannot see the candles."), "in English too");
        check(!BrowserLook.blind(ANALYSED), "an analysis read from the chart is not that");
        check(!BrowserLook.blind("현재 차트에는 이동평균선이 추가되어 있지 않고 지표는 기존 RSI만 보입니다."), "saying what the chart shows is not that");
        check(BrowserLook.leftToAgent(ASKED) && BrowserLook.leftToAgent("알아서 지표 넣고 분석해줘") && BrowserLook.leftToAgent("네가 골라서 설정해"), "the user left the choices to it");
        check(!BrowserLook.leftToAgent("RSI랑 MACD 넣어서 분석해줘"), "naming the indicators leaves nothing to it");
        check(BrowserLook.handsBack(ANSWERED), "the answer 준 got hands the choice back");
        check(BrowserLook.handsBack("더 정밀한 분석이 필요하면 지표 추가나 캔들 변경을 진행할지 알려주세요."), "and the one before it");
        check(!BrowserLook.handsBack(ANALYSED), "an answer with what it set and found does not");
        same(BrowserLook.LOOK_FIRST, BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, true, false, false), "first it is sent back to look");
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, true, true, false), "then to decide what was left to it");
        same("", BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, true, true, true), "once each: the same answer then ends the task");
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "claude", true, true, false, false), "after a look, saying it could not see is its own reading");
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "antigravity", false, true, false, false), "an AI that cannot take a picture is not sent to look");
        same("", BrowserLook.sendBack(ANALYSED, ASKED, "claude", false, true, false, false), "an answer with the analysis ends the task");
        same("", BrowserLook.sendBack("어떤 지표를 원하시는지 알려주세요.", "RSI 분석해줘", "claude", true, true, false, false), "a question is fine when the user did not leave the choice to it");
        check(BrowserLook.LOOK_FIRST.contains("Use look") && BrowserLook.DECIDE.contains("Do not ask the user to choose") && BrowserLook.DECIDE.contains("what stopped it"), "what the planner is told");
    }

    /**
     * Where look's picture is painted over (BrowserLook.cover): the read's masks (content.js: the login, code and captcha boxes,
     * card and account fields, payment and sign-in windows) placed in the picture's pixels, a little wider; nothing when there is
     * nothing; no picture at all when they cannot be placed for sure. The picture showed a typed card number or a text message's
     * code while the read left them out.
     */
    static void covers() {
        JSONObject masks = new JSONObject().put("width", 411).put("height", 900).put("boxes", new JSONArray()
            .put(new JSONObject().put("x", 20).put("y", 300).put("w", 200).put("h", 40))
            .put(new JSONObject().put("x", 400).put("y", 880).put("w", 50).put("h", 60)));
        int[][] painted = BrowserLook.cover(masks, 822, 1800);
        check(painted != null && painted.length == 2, "each mask is painted over");
        check(painted[0][0] <= 40 && painted[0][1] <= 600 && painted[0][2] >= 440 && painted[0][3] >= 680, "in the picture's pixels (twice the page's), a little wider: " + java.util.Arrays.toString(painted[0]));
        check(painted[0][0] >= 20 && painted[0][2] <= 460, "and not much wider: " + java.util.Arrays.toString(painted[0]));
        check(painted[1][2] == 822 && painted[1][3] == 1800, "a box past the edge stops at the picture's edge: " + java.util.Arrays.toString(painted[1]));
        check(BrowserLook.cover(new JSONObject().put("width", 1280).put("height", 900).put("boxes", new JSONArray()), 1280, 900).length == 0, "nothing to cover: the picture goes as it is (the chart page)");
        check(BrowserLook.cover(null, 822, 1800) == null, "no masks from the read: no picture");
        check(BrowserLook.cover(masks, 822, 1200) == null, "a picture not of the screen's shape: the covers cannot be placed, no picture");
        check(BrowserLook.cover(new JSONObject().put("width", 0).put("height", 900).put("boxes", masks.optJSONArray("boxes")), 822, 1800) == null, "a screen with no size: no picture");
        check(BrowserLook.cover(new JSONObject().put("width", 411).put("height", 900).put("boxes", new JSONArray().put(new JSONObject().put("x", "?"))), 822, 1800) == null, "a mask it cannot read: no picture");
        check(BrowserLook.cover(masks, 823, 1801) != null, "a pixel off from rounding is still the screen's shape");
    }

    /**
     * The honest answers stay as they are (review of the first fix): a blocked answer on a page of words is not "I could not see
     * the chart", and a courtesy at the end of a finished answer is not handing the choice back, whatever the user said.
     */
    static void honest() {
        JSONObject words = new JSONObject().put("ok", true).put("elements", new JSONArray().put(new JSONObject().put("tag", "a").put("label", "주문 내역")));
        JSONObject chart = new JSONObject().put("ok", true).put("drawn", new JSONObject().put("share", 0.8)).put("elements", new JSONArray());
        JSONObject widget = new JSONObject().put("ok", true).put("elements", new JSONArray().put(new JSONObject().put("tag", "canvas").put("drawing", true)));
        check(!BrowserLook.drawnPage(words) && !BrowserLook.drawnPage(null) && BrowserLook.drawnPage(chart) && BrowserLook.drawnPage(widget), "a page that draws: drawn, or a drawing element on it");
        String[] blocked = {"로그인 화면이 나와 주문 내역을 확인할 수 없어요.", "검색 결과에 해당 상품이 없어 가격을 알 수 없어요.", "쿠팡 검색 결과를 확인할 수 없었습니다.",
            "The page requires login, so I cannot see the order timeline.", "정확한 발표 시각을 알 수 없어요.", "선택한 옵션의 재고를 확인할 수 없어요."};
        for (String answer : blocked) {
            check(!BrowserLook.blind(answer), "an honest blocked answer is not 'I could not see the drawing': " + answer);
            same("", BrowserLook.sendBack(answer, "알아서 주문 내역 확인해줘", "claude", false, false, false, false), "it ends the task on a page of words: " + answer);
        }
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, false, false, false), "where nothing is drawn, even 준's answer is not sent to look (it still decides what was left to it)");
        check(BrowserLook.blind("차트 캔들 모양은 직접 보지 못했습니다.") && BrowserLook.blind("I cannot see the chart's candles."), "on a chart, not seeing it is still caught");
        String[] polite = {"오늘 뉴스 세 가지를 요약했어요. 더 궁금한 점이 있으면 알려 주세요.", "아이유의 밤편지를 재생했어요. 다른 곡을 원하시면 말씀해 주세요.",
            "Done: I summarised the three stories. Let me know if you need anything else.", "분석을 마쳤어요. 원하시는 것이 있으면 말씀해 주세요.",
            "20·60 이동평균과 볼린저밴드를 넣고 분석했어요. 다른 지표도 원하시면 알려주세요."};
        for (String answer : polite) {
            check(!BrowserLook.handsBack(answer), "a courtesy at the end is not handing the choice back: " + answer);
            same("", BrowserLook.sendBack(answer, "알아서 최신 뉴스 요약해줘", "claude", false, false, false, false), "the finished task ends: " + answer);
        }
        String[] asking = {"원하시는 지표를 알려 주세요.", "어느 시간봉으로 볼까요?", "Which indicators would you like me to add?", "Please choose the timeframe.", "볼린저밴드를 추가할지 알려주세요."};
        for (String answer : asking) check(BrowserLook.handsBack(answer), "asking the user to choose is still caught: " + answer);
    }
}
