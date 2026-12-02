package dev.jun.gyeot.core;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * The home agent's result sheet (준, 2026-12-02: "출처랑 마크다운 자동 제거해서 텍스트로 복사하는 버튼 붙여주고", "디자인을 가독성
 * 좀 좋게 해줘"): core/PlainCopy turns an answer into plain text (no Markdown, no citations, no addresses, no list of sources,
 * a blank line between items), and core/AgentItems splits each item into its time (short, KST), its source and its words, its
 * citations gathered at the end, and says how old a result is. Run by tools/build.py; it does not compile before them.
 */
final class AgentSheetRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ":\nwant <" + want + ">\n got <" + got + ">"); }
    static long at(String iso) { return OffsetDateTime.parse(iso).toInstant().toEpochMilli(); }

    /** As Grok wrote it on 준's screen (2026-12-02, LAES): time, @handle link, words, xAI's inline citation. */
    static final String LAES = String.join("\n",
        "- 2026-12-02 15:03 KST, [@keeithsimple31](https://x.com/keeithsimple31/status/1): 12월 1일 종가 $2.22(+27.59%), 시총 약 $496M. 12월 2일 유로넥스트 그로스 파리 2차 상장을 정리. [[1]](https://x.com/keeithsimple31/status/1)",
        "- 2026-12-02 14:12 KST, [@johnny63137](https://x.com/johnny63137/status/2): 12월 1일 종가 기준 스캔에서 SEALSQ(LAES)가 하루 +27.59%로 새로 과매수 구간에 오른 종목으로 언급. [[2]](https://x.com/johnny63137/status/2)",
        "- 2026-12-02 14:11 KST, [@Stamolka](https://x.com/Stamolka/status/3): 본인 NYSE·나스닥 포트폴리오에서 $LAES가 당일 상승률 상위 3개 중 하나라고 적음. [[3]](https://x.com/Stamolka/status/3)",
        "- 2026-12-02 13:25 KST, [@CeoPapi92](https://x.com/CeoPapi92/status/4): 곧 매수 후보로 $LAES를 $NXDR·$GRAB·$GENI와 함께 거론. [[4]](https://x.com/CeoPapi92/status/4)",
        "- 2026-12-02 12:59 KST, [@DavidScottAdams](https://x.com/DavidScottAdams/status/5): 다음날 스윙 관심 종목에 $LAES를 포함. [[5]](https://x.com/DavidScottAdams/status/5)",
        "- 2026-12-01 23:01 KST, [@conluenty](https://x.com/conluenty/status/6): QS7001의 원격 암호 전환과 현금 약 $463M을 근거로 포스트양자 칩 논리를 게시. [[6]](https://x.com/conluenty/status/6)");

    public static void main(String[] args) {
        plain();
        review();
        items();
        ages();
        System.out.println("Agent sheet checks: " + checked + " ok");
    }

    static void plain() {
        same(String.join("\n\n",
            "• 2026-12-02 15:03 KST, @keeithsimple31: 12월 1일 종가 $2.22(+27.59%), 시총 약 $496M. 12월 2일 유로넥스트 그로스 파리 2차 상장을 정리.",
            "• 2026-12-02 14:12 KST, @johnny63137: 12월 1일 종가 기준 스캔에서 SEALSQ(LAES)가 하루 +27.59%로 새로 과매수 구간에 오른 종목으로 언급.",
            "• 2026-12-02 14:11 KST, @Stamolka: 본인 NYSE·나스닥 포트폴리오에서 $LAES가 당일 상승률 상위 3개 중 하나라고 적음.",
            "• 2026-12-02 13:25 KST, @CeoPapi92: 곧 매수 후보로 $LAES를 $NXDR·$GRAB·$GENI와 함께 거론.",
            "• 2026-12-02 12:59 KST, @DavidScottAdams: 다음날 스윙 관심 종목에 $LAES를 포함.",
            "• 2026-12-01 23:01 KST, @conluenty: QS7001의 원격 암호 전환과 현금 약 $463M을 근거로 포스트양자 칩 논리를 게시."), PlainCopy.of(LAES), "준's LAES answer as plain text");
        check(!PlainCopy.of(LAES).contains("http") && !PlainCopy.of(LAES).contains("[") && !PlainCopy.of(LAES).contains("*"), "no address, bracket or mark left");

        // Headings, bold, italics, code, a numbered list, the source in brackets kept as words, a list of sources dropped.
        String rich = String.join("\n",
            "## 오늘의 **증시**",
            "",
            "코스피는 _조용히_ 올랐어요[1]. 자세한 건 `KOSPI` 지표를 봐요.¹",
            "",
            "- **11월 29일 14:20 KST** 코스피가 외국인 매수로 1.2% 올랐어요. ([연합뉴스](https://www.yna.co.kr/view/1))",
            "- **11월 29일 06:05 KST** 나스닥 선물이 0.8% 올랐어요. ([@DeItaone](https://x.com/DeItaone/status/1)) 【4†source】",
            "  - 엔비디아 실적 뒤 (https://www.reuters.com/x)",
            "1. 첫째 [reuters.com](https://www.reuters.com/a)",
            "2. 둘째 [[2]](https://example.com/b)",
            "",
            "```",
            "code stays",
            "```",
            "",
            "**출처**",
            "- [연합뉴스](https://www.yna.co.kr/view/1)",
            "- https://x.com/DeItaone/status/1",
            "",
            "끝.");
        same(String.join("\n",
            "오늘의 증시",
            "",
            "코스피는 조용히 올랐어요. 자세한 건 KOSPI 지표를 봐요.",
            "",
            "• 11월 29일 14:20 KST 코스피가 외국인 매수로 1.2% 올랐어요. (연합뉴스)",
            "",
            "• 11월 29일 06:05 KST 나스닥 선물이 0.8% 올랐어요. (@DeItaone)",
            "  ◦ 엔비디아 실적 뒤",
            "",
            "1. 첫째",
            "",
            "2. 둘째",
            "",
            "code stays",
            "",
            "끝."), PlainCopy.of(rich), "Markdown, citations, addresses and the sources list gone");
        same("본문만 남아요.", PlainCopy.of("본문만 남아요.\n\nSources: [a](https://a.com), [b](https://b.com)"), "a one-line sources label goes");
        same("", PlainCopy.of(null), "nothing");
        same("@john_doe_x 의 글", PlainCopy.of("[@john_doe_x](https://x.com/john_doe_x) 의 글"), "a handle's underscores are not italics");
        same("위키 문서 참고.", PlainCopy.of("[위키 문서](https://en.wikipedia.org/wiki/SEALSQ_(company)) 참고."), "an address with brackets in it");
    }

    /** What the review found (2026-12-02): real words under a bare 참고 heading, separators left by a removed link, a heading after an item. */
    static void review() {
        // A bare 참고 · 참조 · Links heading is a part of the answer, not a list of sources: its items stay.
        same("참고\n\n• 오늘 미국 증시는 휴장\n\n• 환율 1,400원", PlainCopy.of("### 참고\n- 오늘 미국 증시는 휴장\n- 환율 1,400원"), "items under a bare 참고 stay");
        same("뉴스\n\n참고\n\n• 실적 발표는 내일 장 마감 후\n\n• 환율 1,400원 돌파\n\n끝",
            PlainCopy.of("뉴스\n\n**참고**\n- 실적 발표는 내일 장 마감 후\n- 환율 1,400원 돌파\n\n끝"), "bold 참고 too");
        // Under a real sources heading only what points somewhere goes; words without a link are words.
        same("본문\n\n• 본문에 없던 내용: 환율 1,400원", PlainCopy.of("본문\n\n## 출처\n- [연합뉴스](https://www.yna.co.kr/1)\n- https://x.com/a/1\n- 본문에 없던 내용: 환율 1,400원"), "a sourceless item under 출처 stays");
        // An answer that is nothing but its sources: never copied as nothing.
        check(!PlainCopy.of("## 출처\n- 연합뉴스 https://www.yna.co.kr/1").isBlank(), "never blank when there were words");
        // A removed link or citation takes its separator with it; a list marker is never glued to what follows.
        same("• 코스피 상승", PlainCopy.of("- [yna.co.kr](https://yna.co.kr/1): 코스피 상승"), "an address link and its colon");
        same("1. 환율 상승", PlainCopy.of("1. [yna.co.kr](https://yna.co.kr/1): 환율 상승"), "a numbered item keeps its number");
        same("• 2026-12-02 15:03 KST, 나스닥 상승", PlainCopy.of("- 2026-12-02 15:03 KST, [reuters.com](https://reuters.com/1): 나스닥 상승"), "time, removed site, words");
        same("• 15:03 KST — 코스피 상승", PlainCopy.of("- 15:03 KST — [www.yna.co.kr](https://yna.co.kr/1) — 코스피 상승"), "between two dashes");
        same("Price rose.", PlainCopy.of("Price rose (see [1](https://a.com), [2](https://b.com))."), "a 'see' of citations goes whole");
        same("Nvidia [NVDA] earnings beat.", PlainCopy.of("[Nvidia [NVDA] earnings](https://x.com/a) beat."), "a link's words with brackets in them");
        same("• 코스피 상승", PlainCopy.of("- 코스피 상승 — [yna.co.kr](https://yna.co.kr/1)"), "a site at the end with its dash");

        // A heading, quote, rule or fence right under an item ends it (Grok writes sections without blank lines).
        long ran = at("2026-12-02T15:05:00+09:00");
        List<AgentItems.Part> parts = AgentItems.parts("## 미국 증시\n- 15:03 KST, [@a](https://x.com/a/1): 첫째\n- 14:00 KST, @b: 둘째\n## 한국 증시\n- 13:00 KST, @c: 셋째\n> 참고만 하세요\n---\n끝", ran);
        same(6, parts.size(), "heading, item, item, heading, item, then the quote, rule and end together: " + parts);
        same("둘째", parts.get(2).item().body(), "the heading is not in the item above it");
        check(!parts.get(3).isItem() && parts.get(3).prose().equals("## 한국 증시"), "the heading on its own");
        same("셋째", parts.get(4).item().body(), "the quote is not in the item");
        check(!parts.get(5).isItem() && parts.get(5).prose().startsWith("> 참고만 하세요"), "the quote on its own");
        same("하나\n이어지는 줄", AgentItems.parts("- 14:00 하나\n이어지는 줄", ran).get(0).item().body(), "a plain line under an item still carries on");
    }

    static void items() {
        long ran = at("2026-12-02T15:05:00+09:00");
        List<AgentItems.Part> parts = AgentItems.parts(LAES, ran);
        same(6, parts.size(), "six items");
        AgentItems.Item first = parts.get(0).item();
        same("15:03", first.time(), "the time, short");
        same("@keeithsimple31", first.source(), "the source after the time");
        same("https://x.com/keeithsimple31/status/1", first.sourceUrl(), "its address");
        same("12월 1일 종가 $2.22(+27.59%), 시총 약 $496M. 12월 2일 유로넥스트 그로스 파리 2차 상장을 정리.", first.body(), "the words alone");
        same(1, first.cites().size(), "its citation to the end");
        same("1", first.cites().get(0)[0], "its label");
        same("12월 1일 23:01", parts.get(5).item().time(), "another day's time says its day");

        // The test answer's form: bold time, the source in brackets at the end.
        AgentItems.Item yna = AgentItems.item("**11월 29일 14:20 KST** 코스피가 외국인 매수로 1.2% 올랐어요. ([연합뉴스](https://www.yna.co.kr/view/1))", at("2026-11-29T15:00:00+09:00"));
        same("14:20", yna.time(), "bold time");
        same("연합뉴스", yna.source(), "the source at the end");
        same("코스피가 외국인 매수로 1.2% 올랐어요.", yna.body(), "the words without it");
        AgentItems.Item handle = AgentItems.item("오후 3:07 · @DeItaone: 나스닥 선물 상승", ran);
        same("15:07", handle.time(), "오후");
        same("@DeItaone", handle.source(), "a bare handle");
        same("https://x.com/DeItaone", handle.sourceUrl(), "its page on X");
        AgentItems.Item words = AgentItems.item("15:00에 발표된 지표가 좋았어요.", ran);
        same("", words.time(), "a time inside the words is not when it came out");
        same("15:00에 발표된 지표가 좋았어요.", words.body(), "words kept");

        // Prose around a list stays prose; a list item's lines under it stay with it.
        List<AgentItems.Part> mixed = AgentItems.parts("## 요약\n오늘은 조용했어요.\n\n- 14:00 하나\n  - 둘\n- 13:00 셋\n\n끝.", ran);
        same(4, mixed.size(), "heading+paragraph, two items, the end");
        check(!mixed.get(0).isItem() && mixed.get(0).prose().startsWith("## 요약"), "prose first");
        same("하나\n  - 둘", mixed.get(1).item().body(), "a nested item stays with its item");
        same("끝.", mixed.get(3).prose(), "prose last");
    }

    static void ages() {
        long now = at("2026-12-02T18:05:00+09:00");
        same("방금", AgentItems.age(now - 20_000, now), "just now");
        same("12분 전", AgentItems.age(now - 12 * 60_000, now), "minutes");
        same("3시간 전", AgentItems.age(at("2026-12-02T15:05:00+09:00"), now), "hours");
        same("어제", AgentItems.age(at("2026-12-01T09:00:00+09:00"), now), "yesterday");
        same("4일 전", AgentItems.age(at("2026-11-28T09:00:00+09:00"), now), "days");
        same("", AgentItems.age(0, now), "never");
    }
}
