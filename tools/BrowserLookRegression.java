package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * AI 브라우저 on a chart (준: "트레이딩뷰 조작실패"): asked "너 스스로 자유롭게 설정해서 분석" on TradingView, it could not add an
 * indicator, said "화면 텍스트의 수치만 읽을 수 있어서 캔들 모양이나 지표의 시각적 흐름은 직접 보지 못했습니다" and handed the
 * choice back ("어떤 지표를 추가할지 정해 주시거나"). Checked: the planner may look (a picture of the tab, BrowserLook) and click a
 * point of a drawing (x, y); the picture leaves the result and rides with the next request only, at a size the vision models
 * take; the planner is told to look rather than say it cannot see, to decide what the user left to it and to say what blocked it;
 * Gemini Live and voice are offered neither; and the two answers go back to the planner once each. Run by tools/build.py.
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
        answers();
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
        check(MainAttachments.turn("task", new JSONArray().put(part)).optJSONObject(0).optJSONArray("files").optJSONObject(0).optString("data").equals(data), "the request carries it as an attached image");
        JSONArray claude = ClaudeProtocol.conversation(MainAttachments.turn("{\"user_request\":\"분석\"}", new JSONArray().put(part)));
        Object content = claude.optJSONObject(0).opt("content");
        check(content instanceof JSONArray blocks && "image".equals(blocks.optJSONObject(0).optString("type")) && "text".equals(blocks.optJSONObject(1).optString("type")), "Claude gets an image block before the step's text: " + content);
        JSONArray gemini = GeminiWork.contents(MainAttachments.turn("step", new JSONArray().put(part)));
        check(gemini.optJSONObject(0).optJSONArray("parts").optJSONObject(0).has("inline_data"), "Gemini gets it inline");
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
        same(BrowserLook.LOOK_FIRST, BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, false, false), "first it is sent back to look");
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, true, false), "then to decide what was left to it");
        same("", BrowserLook.sendBack(ANSWERED, ASKED, "claude", false, true, true), "once each: the same answer then ends the task");
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "claude", true, false, false), "after a look, saying it could not see is its own reading");
        same(BrowserLook.DECIDE, BrowserLook.sendBack(ANSWERED, ASKED, "antigravity", false, false, false), "an AI that cannot take a picture is not sent to look");
        same("", BrowserLook.sendBack(ANALYSED, ASKED, "claude", false, false, false), "an answer with the analysis ends the task");
        same("", BrowserLook.sendBack("어떤 지표를 원하시는지 알려주세요.", "RSI 분석해줘", "claude", true, false, false), "a question is fine when the user did not leave the choice to it");
        check(BrowserLook.LOOK_FIRST.contains("Use look") && BrowserLook.DECIDE.contains("Do not ask the user to choose") && BrowserLook.DECIDE.contains("what stopped it"), "what the planner is told");
    }
}
