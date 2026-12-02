package dev.jun.gyeot.core;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * The home agent's result sheet (준, 2026-12-02: "출처랑 마크다운 자동 제거해서 텍스트로 복사하는 버튼 붙여주고", "디자인을 가독성
 * 좀 좋게 해줘"): core/PlainCopy turns an answer into plain text (no Markdown, no citations, no addresses, no list of sources,
 * a blank line between items), and core/AgentItems splits each item into its time (short, KST), its source and its words, its
 * citations gathered at the end, and says how old a result is; core/AgentMerge keeps a windowed preset's earlier items while they
 * are still in its window (준, 2026-12-02: "기존에 찾았던 24시간 내 뉴스가 없어지고 다섯개 밖에 안 떠.. 기존에 찾았던게 다시 찾기 한
 * 시점부터 24시간 내면 남겨줘"). Run by tools/build.py; it does not compile before them.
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
        merge();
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

    /** The 'laes' sheet of 2026-12-02: the run at 12:58 found six (and one from the day before), the one at 18:24 five. */
    static final String EARLIER = String.join("\n",
        "## LAES 소식",
        "- 2026-12-02 12:56 KST, [@gul_ai](https://x.com/gul_ai/status/11): SEALSQ가 양자 보안 칩 공급을 발표했다는 글. [[1]](https://x.com/gul_ai/status/11)",
        "- 2026-12-02 12:05 KST, [@tontons](https://x.com/tontons/status/12): $LAES 거래량이 평소의 세 배라는 글. [[2]](https://x.com/tontons/status/12) [[3]](https://www.sealsq.com/investors/news-releases/abc)",
        "- 2026-12-02 12:04 KST, [로이터](https://www.reuters.com/markets/laes-1): 유로넥스트 파리 상장 일정 확정 보도. [[3]](https://www.sealsq.com/investors/news-releases/abc)",
        "- 2026-12-02 11:18 KST, @kastriot: 2027년 매출 가이던스를 정리한 글.",
        "- 2026-12-02 10:52 KST, [@antonio](https://x.com/antonio/status/14): 장 전 거래에서 8% 올랐다는 글. [[4]](https://x.com/antonio/status/14)",
        "- 2026-12-02 09:54 KST, [@cole](https://x.com/cole/status/15): 공매도 잔고가 줄었다는 글. [[5]](https://x.com/cole/status/15)",
        "- 2026-12-01 17:20 KST, [@old](https://x.com/old/status/16): 하루 전 소식(새 찾기보다 25시간 앞). [[6]](https://x.com/old/status/16)",
        "- 시각이 없는 옛 소식",
        "",
        "옛 요약.");
    static final String LATER = String.join("\n",
        "## LAES 최근 24시간",
        "- 2026-12-02 18:21 KST, [Gul | AI • Quantum • Space Stocks](https://x.com/gul_ai/status/21): Anthropic의 양자 공격 논문에도 $LAES가 27% 올라 2.22달러를 기록했다는 언급. [[1]](https://x.com/gul_ai/status/21)",
        "- 2026-12-02 17:46 KST, [Les Tontons Répliqueurs](https://x.com/tontons/status/22): SealSQ가 일주일 새 124% 올랐다는 언급. [[2]](https://x.com/tontons/status/22)",
        "- 2026-12-02 17:45 KST, [Kastriot](https://x.com/kastriot/status/23): $LAES 2027년을 돌파의 해로 본다는 글. [[3]](https://x.com/kastriot/status/23)",
        "- 2026-12-02 17:08 KST, [Antonio Costa](https://x.com/antonio/status/24): 시간외 +8%, 12월 2일 유로넥스트 그로스 파리에서 기존 보통주가 LAES로 거래 시작이라는 글. [[4]](https://x.com/antonio/status/24)",
        "- 2026-12-02 06:12 KST, [Michael Cole](https://x.com/cole/status/25): 당일 +27.6%에 2.22달러, 거래량 급증이라는 글. [[1]](https://x.com/cole/status/25)",
        "",
        "이상이에요.");

    static void merge() {
        long earlier = at("2026-12-02T12:58:00+09:00"), later = at("2026-12-02T18:24:00+09:00");
        AgentMerge.Result m = AgentMerge.merge(LATER, later, EARLIER, earlier, 24);
        same(5, m.fresh(), "five new");
        same(6, m.carried(), "six kept from before (the one 25 hours before the new run and the timeless one gone)");
        List<AgentItems.Part> parts = AgentItems.parts(m.text(), later);
        List<String> times = new java.util.ArrayList<>(), bodies = new java.util.ArrayList<>();
        for (AgentItems.Part p : parts) if (p.isItem()) { times.add(p.item().time()); bodies.add(p.item().body()); }
        same(List.of("18:21", "17:46", "17:45", "17:08", "12:56", "12:05", "12:04", "11:18", "10:52", "09:54", "06:12"), times, "eleven, newest first");
        check(!m.text().contains("하루 전 소식") && !m.text().contains("시각이 없는 옛 소식"), "the one out of the window and the timeless one went: " + m.text());
        check(m.text().startsWith("## LAES 최근 24시간\n\n- 12월 2일 18:21 · [Gul | AI • Quantum • Space Stocks](https://x.com/gul_ai/status/21): "), "the new heading, then the items with their day: " + m.text());
        check(m.text().endsWith("\n\n이상이에요."), "the new answer's last words below");
        check(!m.text().contains("옛 요약") && !m.text().contains("## LAES 소식"), "the old prose goes");
        // Each item keeps its own source and addresses; citations numbered again over the list, one number per address.
        Map<String, String> label = new java.util.HashMap<>();
        int n = 0;
        for (AgentItems.Part p : parts) {
            if (!p.isItem()) continue;
            for (String[] c : p.item().cites()) {
                String before = label.putIfAbsent(c[1], c[0]);
                if (before == null) { n++; same(String.valueOf(n), c[0], "numbered in order: " + c[1]); }
                else same(before, c[0], "one address, one number: " + c[1]);
            }
        }
        same(10, n, "ten addresses (one shared by two items)");
        AgentItems.Item tontons = item(parts, "$LAES 거래량이 평소의 세 배라는 글.");
        same("@tontons", tontons.source(), "its source");
        same("https://x.com/tontons/status/12", tontons.sourceUrl(), "its source address");
        same(List.of("https://x.com/tontons/status/12", "https://www.sealsq.com/investors/news-releases/abc"), urls(tontons), "its own citations");
        same(List.of("https://www.sealsq.com/investors/news-releases/abc"), urls(item(parts, "유로넥스트 파리 상장 일정 확정 보도.")), "the shared one keeps its number");
        same("https://x.com/kastriot", item(parts, "2027년 매출 가이던스를 정리한 글.").sourceUrl(), "a bare handle kept as its page");
        same(List.of("https://x.com/cole/status/25"), urls(item(parts, "당일 +27.6%에 2.22달러, 거래량 급증이라는 글.")), "a new item's [[1]] that was another's is its own address");
        // Round trip: what is written reads back as the same items, and writing them again changes nothing.
        AgentItems.Item gul = item(parts, "Anthropic의 양자 공격 논문에도 $LAES가 27% 올라 2.22달러를 기록했다는 언급.");
        same("Gul | AI • Quantum • Space Stocks", gul.source(), "a source with marks in its name");
        AgentMerge.Result again = AgentMerge.merge(LATER, later, m.text(), later, 24);
        same(m.text(), again.text(), "merging the same run again changes nothing (each kept once)");
        same(6, again.carried(), "the six from before, once");
        // 복사 copies the whole list.
        String plain = PlainCopy.of(m.text());
        same(11, countBullets(plain), "eleven items copied: " + plain);
        check(plain.contains("• 12월 2일 12:05 · @tontons: $LAES 거래량이 평소의 세 배라는 글.") && !plain.contains("http"), "plain, with its day and source: " + plain);
        // The later merge reads the day each item says (the run before at 18:24, the one now the next day at 12:00, 24 hours).
        AgentMerge.Result next = AgentMerge.merge("- 2026-12-03 11:50 KST, @n: 다음 날 소식.", at("2026-12-03T12:00:00+09:00"), m.text(), later, 24);
        List<String> nextTimes = new java.util.ArrayList<>();
        for (AgentItems.Part p : AgentItems.parts(next.text(), at("2026-12-03T12:00:00+09:00"))) if (p.isItem()) nextTimes.add(p.item().time());
        same(List.of("11:50", "12월 2일 18:21", "12월 2일 17:46", "12월 2일 17:45", "12월 2일 17:08", "12월 2일 12:56", "12월 2일 12:05", "12월 2일 12:04"), nextTimes, "those from before 12:00 the day before go");

        midnight();
        twice();
        unchanged();
        mergeReview();
    }
    /** The merge's review: section pages, one shared roundup, sections, a run across midnight. */
    static void mergeReview() {
        long before = at("2026-12-02T12:58:00+09:00"), now = at("2026-12-02T18:24:00+09:00");
        // A site's section page is not one news: other news from the same sections stays.
        AgentMerge.Result sections = AgentMerge.merge(
            "- 18:21 KST, [한국경제](https://www.hankyung.com/finance): 코스닥이 2% 내렸어요.\n- 17:00 KST, [연합뉴스](https://www.yna.co.kr/economy/all): 환율이 1,400원을 넘었어요.",
            now, "- 12:56 KST, [한국경제](https://www.hankyung.com/finance): 반도체주가 올랐어요.\n- 12:05 KST, [연합뉴스](https://www.yna.co.kr/economy/all): 한국은행이 금리를 묶었어요.", before, 24);
        same(2, sections.carried(), "two other news from the same section pages: " + sections.text());
        for (String section : List.of("https://www.hankyung.com/finance", "https://www.yna.co.kr/economy/all", "https://www.reuters.com/markets",
                "https://news.example.com/news", "https://www.sealsq.com/investors/news-releases/abc", "https://x.com/@laes"))
            same(null, AgentMerge.key(section), "a section, not one news: " + section);
        for (String article : List.of("https://www.hankyung.com/article/202612021234i", "https://www.yna.co.kr/view/AKR20261202000100008",
                "https://n.news.naver.com/mnews/article/001/0015012345", "https://news.naver.com/main/read.naver?oid=001&aid=0015012345",
                "https://www.bloomberg.com/news/articles/2026-12-02/sealsq-shares-jump", "https://www.reuters.com/markets/us/nvidia-shares-rise-after-earnings/",
                "https://www.youtube.com/watch?v=abc123", "https://x.com/a/status/9"))
            check(AgentMerge.key(article) != null, "one news: " + article);
        // One shared citation (a roundup behind two reports) is not the same news.
        AgentMerge.Result roundup = AgentMerge.merge("- 18:21 KST, @c: 셋째 소식. [[1]](https://news.example.com/article/roundup-1202)",
            now, "- 12:56 KST, @a: 첫째 소식. [[1]](https://news.example.com/article/roundup-1202)\n- 12:05 KST, @b: 둘째 소식. [[1]](https://news.example.com/article/roundup-1202)", before, 24);
        same(2, roundup.carried(), "one shared roundup: two news kept: " + roundup.text());
        AgentMerge.Result both = AgentMerge.merge("- 18:21 KST, @c: 새로 쓴 말. [[1]](https://news.example.com/a/202612021) [[2]](https://news.example.com/b/202612022)",
            now, "- 12:56 KST, @a: 옛 말. [[1]](https://news.example.com/a/202612021) [[2]](https://news.example.com/b/202612022)", before, 24);
        same(0, both.carried(), "the very same two citations: one news");
        // An answer in sections: no section heading over the list in one order (the top one neither), bold ones too.
        AgentMerge.Result headed = AgentMerge.merge(String.join("\n", "## 한국 증시", "- 18:21 KST, @k: 코스피 소식.", "", "**미국 증시**", "",
                "- 17:00 KST, @n: 나스닥 소식.", "", "## 코인", "미국 장 뒤 코인은 조용했어요.", "", "- 16:00 KST, @b: 비트코인 소식.", "", "이상이에요."),
            now, "- 12:56 KST, @o: 옛 소식.", before, 24);
        same(String.join("\n", "미국 장 뒤 코인은 조용했어요.", "", "- 12월 2일 18:21 · [@k](https://x.com/k): 코스피 소식.",
            "- 12월 2일 17:00 · [@n](https://x.com/n): 나스닥 소식.", "- 12월 2일 16:00 · [@b](https://x.com/b): 비트코인 소식.",
            "- 12월 2일 12:56 · [@o](https://x.com/o): 옛 소식.", "", "이상이에요."), headed.text(), "no section headings, other words kept");
        AgentMerge.Result titled = AgentMerge.merge("## LAES 최근 24시간\n\n- 18:21 KST, @k: 새 소식.", now, "- 12:56 KST, @o: 옛 소식.", before, 24);
        check(titled.text().startsWith("## LAES 최근 24시간\n\n- "), "a heading over one list stays: " + titled.text());
        // A run that started before midnight dates a time after it on the next day.
        long late = at("2026-12-02T23:58:00+09:00");
        same(at("2026-12-03T00:10:00+09:00"), AgentMerge.when("00:10", late), "after midnight in a run started at 23:58: the next day");
        same(at("2026-12-02T23:40:00+09:00"), AgentMerge.when("23:40", late), "before the run: its day");
        same(at("2026-12-02T00:40:00+09:00"), AgentMerge.when("00:40", late), "more than the slack after the run: its own day");
        AgentMerge.Result night = AgentMerge.merge("- 2026-12-03 00:20 KST, @n: 자정 지나 나온 소식.", late, "- 23:30 KST, @o: 자정 전 소식.\n- 00:10 KST, @m: 막 자정 지난 소식.",
            at("2026-12-02T23:50:00+09:00"), 24);
        check(night.text().contains("- 12월 3일 00:10 · [@m](https://x.com/m): 막 자정 지난 소식."), "written on its day: " + night.text());
        AgentMerge.Result morning = AgentMerge.merge("- 2026-12-03 09:00 KST, @z: 아침 소식.", at("2026-12-03T09:10:00+09:00"), night.text(), late, 9);
        check(morning.text().contains("막 자정 지난 소식") && !morning.text().contains("자정 전 소식"), "kept the next morning within 9 hours (00:10 of 12/3), not 23:30 the day before: " + morning.text());
    }
    /** Across midnight: "23:50" from a run at 23:55 is the day before for a run at 00:20 and the one after it. */
    static void midnight() {
        long first = at("2026-12-01T23:55:00+09:00"), second = at("2026-12-02T00:20:00+09:00"), third = at("2026-12-02T00:40:00+09:00");
        same(at("2026-12-01T23:50:00+09:00"), AgentMerge.when("23:50", second), "a time after the run is the day before");
        same(at("2026-12-02T00:10:00+09:00"), AgentMerge.when("00:10", second), "a time before it, its day");
        same(at("2026-12-01T23:50:00+09:00"), AgentMerge.when("12월 1일 23:50", second), "a day said");
        same(at("2026-12-31T23:50:00+09:00"), AgentMerge.when("12월 31일 23:50", at("2027-01-01T00:10:00+09:00")), "a day of the year before");
        same(0L, AgentMerge.when("", second), "no time");
        AgentMerge.Result m = AgentMerge.merge("- 00:10 KST, @a: 자정 넘어 나온 소식.", second, "- 23:50 KST, @b: 자정 전 소식.", first, 1);
        same(1, m.carried(), "kept: 23:50 is 30 minutes before the run");
        check(m.text().contains("- 12월 1일 23:50 · [@b](https://x.com/b): 자정 전 소식."), "written with its day: " + m.text());
        List<AgentItems.Part> parts = AgentItems.parts(m.text(), second);
        same("00:10", parts.get(0).item().time(), "the new one first");
        same("12월 1일 23:50", parts.get(1).item().time(), "shown with its day");
        AgentMerge.Result later = AgentMerge.merge("- 00:35 KST, @c: 또 다른 소식.", third, m.text(), second, 1);
        same(2, later.carried(), "the next run still dates 23:50 on the day before and keeps it (cutoff 23:40)");
        AgentMerge.Result out = AgentMerge.merge("- 00:55 KST, @c: 또 다른 소식.", at("2026-12-02T00:56:00+09:00"), later.text(), third, 1);
        check(!out.text().contains("자정 전 소식"), "and drops it once out of the hour: " + out.text());
    }
    /** The same news twice is kept once (the new copy); two posts of one account, or one site's two articles, are two. */
    static void twice() {
        long before = at("2026-12-02T12:00:00+09:00"), now = at("2026-12-02T18:00:00+09:00");
        // The same post: the old one cites it, the new one has it as its source.
        AgentMerge.Result post = AgentMerge.merge("- 17:00 KST, [@a](https://x.com/a/status/9): 새로 쓴 같은 소식.",
            now, "- 11:00 KST, @a: 옛날 말로 쓴 소식. [[1]](https://twitter.com/a/status/9/)", before, 24);
        same(0, post.carried(), "one post: the new copy");
        // Two posts of one account (its page alone is not one news), the account written as a bare handle.
        AgentMerge.Result account = AgentMerge.merge("- 17:00 KST, @a: 첫째 글.", now, "- 11:00 KST, @a: 둘째 글.", before, 24);
        same(1, account.carried(), "two posts of one account");
        // The same source at the same minute.
        AgentMerge.Result minute = AgentMerge.merge("- 2026-12-02 11:00 KST, [연합뉴스](https://www.yna.co.kr): 코스피가 1% 올랐어요.",
            now, "- 11:00 KST, [연합뉴스](https://yna.co.kr/): 코스피 1% 상승.", before, 24);
        same(0, minute.carried(), "same source, same minute");
        // Nearly the same words, other marks and spacing.
        AgentMerge.Result words = AgentMerge.merge("- 17:30 KST, @x: 엔비디아가 실적 발표 뒤 시간외에서 5% 올랐어요!",
            now, "- 11:30 KST, @y: **엔비디아가 실적 발표 뒤, 시간외에서 5% 올랐어요.**", before, 24);
        same(0, words.carried(), "nearly the same words");
        // One site's two articles, other words.
        AgentMerge.Result site = AgentMerge.merge("- 17:00 KST, [로이터](https://www.reuters.com/markets/a): 첫 기사.",
            now, "- 11:00 KST, [로이터](https://www.reuters.com/markets/b): 둘째 기사.", before, 24);
        same(1, site.carried(), "two articles of one site");
        same(null, AgentMerge.key("https://www.reuters.com/"), "a site's page is not one news");
        same(null, AgentMerge.key("https://x.com/a"), "an account's page is not one news");
        same("x.com/a/status/9", AgentMerge.key("https://twitter.com/a/status/9/"), "twitter.com is x.com");
        same("example.com/nvidia-shares-rise-after-earnings", AgentMerge.key("https://example.com/nvidia-shares-rise-after-earnings"), "an article at the top of a site");
        // Two copies before: once.
        AgentMerge.Result old = AgentMerge.merge("- 17:00 KST, @z: 새 소식.", now, "- 11:00 KST, @q: 같은 옛 소식이 두 번.\n- 10:00 KST, @q: 같은 옛 소식이 두 번.", before, 24);
        same(1, old.carried(), "the same old news once");
    }
    /** No window: the new answer as it came; nothing before still in the window: as it came too. */
    static void unchanged() {
        long before = at("2026-12-02T12:00:00+09:00"), now = at("2026-12-02T18:00:00+09:00");
        AgentMerge.Result none = AgentMerge.merge(LATER, now, EARLIER, before, 0);
        same(LATER, none.text(), "no window: replaced");
        same(0, none.carried(), "nothing carried");
        AgentMerge.Result out = AgentMerge.merge(LATER, now, "- 2026-12-01 09:00 KST, @old: 오래된 소식.\n- 시각 없는 소식", before, 12);
        same(LATER, out.text(), "nothing in the window: as it came");
        same(LATER, AgentMerge.merge(LATER, now, null, 0, 24).text(), "nothing before");
        // A new answer that found nothing still shows what is in the window, under its words.
        AgentMerge.Result empty = AgentMerge.merge("최근 24시간 안에 나온 소식을 찾지 못했어요.", now, "- 11:00 KST, @a: 아직 24시간 안의 소식.", before, 24);
        same("최근 24시간 안에 나온 소식을 찾지 못했어요.\n\n- 12월 2일 11:00 · [@a](https://x.com/a): 아직 24시간 안의 소식.", empty.text(), "words, then what is still in the window");
        // A new item without a time stays, at the top.
        AgentMerge.Result timeless = AgentMerge.merge("- 시각을 못 찾은 새 소식", now, "- 11:00 KST, @a: 옛 소식.", before, 24);
        same("- 시각을 못 찾은 새 소식\n- 12월 2일 11:00 · [@a](https://x.com/a): 옛 소식.", timeless.text(), "a new timeless item kept");
    }
    private static AgentItems.Item item(List<AgentItems.Part> parts, String body) {
        for (AgentItems.Part p : parts) if (p.isItem() && p.item().body().equals(body)) return p.item();
        throw new AssertionError("no item " + body);
    }
    private static List<String> urls(AgentItems.Item it) {
        List<String> out = new java.util.ArrayList<>();
        for (String[] c : it.cites()) out.add(c[1]);
        return out;
    }
    private static int countBullets(String plain) { int n = 0; for (String l : plain.split("\n")) if (l.startsWith("• ")) n++; return n; }
}
