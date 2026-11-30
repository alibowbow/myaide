package dev.jun.gyeot;

import dev.jun.gyeot.core.Proactive;
import dev.jun.gyeot.core.Proactive.Card;
import dev.jun.gyeot.core.Proactive.Said;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 오늘의 제안 leaves out what is already over (준, 2026-11-30: "제안에서 날짜 지난것들을 자꾸 제안해", "2주 지난 모임이야기를
 * 자꾸 어떻게 할지 물어봐"): the 11-14~15 진주 통치모임 came back two weeks on as 정산·정리 cards, without its date or with a
 * follow-up word that let any old date through.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class SuggestionDatesTests {
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static long at(int year, int month, int day) { return ZonedDateTime.of(year, month, day, 9, 0, 0, 0, ZONE).toInstant().toEpochMilli(); }
    private static final long NOW = at(2026, 11, 30);
    private static final String NOTE = "## 진행 중인 일\n- 진주 통치모임(11/14~15) 일정·예산 최종 확인\n- 임플란트 교과서 HTML 작업";
    private static Card card(String title, String body, String ask) { return new Card(title, body, ask, ""); }
    private static List<Said> note() { return List.of(new Said(NOTE, 0, false)); }

    /** A follow-up (정산, 정리, 후기) of a day two weeks gone is over too; the day after it, it is still offered. */
    @Test public void followUpsOnlyRightAfterTheDay() {
        assertTrue("정산 two weeks on", Proactive.stale(card("진주 통치모임 정산 정리", "11-14~15 모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘"), NOW, ZONE));
        assertTrue("후기 eleven days on", Proactive.stale(card("여행 후기 정리", "11-14~15 진주 여행 후기를 남겨요", "후기 써 줘"), at(2026, 11, 26), ZONE));
        assertFalse("후기 two days on", Proactive.stale(card("여행 후기 정리", "11/24 진주 여행 후기를 남겨요", "후기 써 줘"), at(2026, 11, 26), ZONE));
        assertFalse("사진 three days on", Proactive.stale(card("모임 사진 정리", "11/27 모임 사진을 모아요", "사진 정리해 줘"), NOW, ZONE));
    }

    /** The year nearest today: 1월 5일 in late December is ahead, 12월 30일 in early January is gone. */
    @Test public void datesNearTheNewYear() {
        assertFalse("next January", Proactive.stale(card("신년회 준비", "1월 5일 신년회 장소를 정해요", "신년회 장소 찾아 줘"), at(2026, 12, 20), ZONE));
        assertTrue("last December", Proactive.stale(card("송년회 준비", "12월 30일 송년회 장소를 정해요", "송년회 장소 찾아 줘"), at(2027, 1, 5), ZONE));
    }

    /** A card without a date about the note's meeting two weeks gone is left out; one for something else, or still on, is kept. */
    @Test public void undatedCardsAboutAPastMeeting() {
        Card settle = card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘");
        assertTrue("the meeting two weeks gone", Proactive.stale(settle, NOW, ZONE, note()));
        assertTrue("asked what to do about it", Proactive.stale(card("통치모임 어떻게 할까요?", "진주 통치모임 일정을 어떻게 할지 정해요", "통치모임 어떻게 할지 같이 정하자"), NOW, ZONE, note()));
        assertFalse("without the material it cannot tell", Proactive.stale(settle, NOW, ZONE));
        assertFalse("its own follow-up, the day after", Proactive.stale(card("진주 통치모임 사진 정리", "모임 사진을 모아요", "사진 정리해 줘"), at(2026, 11, 16), ZONE, note()));
        assertFalse("before the meeting", Proactive.stale(card("진주 통치모임 예산 검토", "예산을 다시 봐요", "예산 다시 봐 줘"), at(2026, 11, 12), ZONE, note()));
        assertFalse("other work", Proactive.stale(card("임플란트 교과서 이어서 작성", "교과서 HTML을 이어 써요", "임플란트 교과서 이어서 써 줘"), NOW, ZONE, note()));
        assertFalse("nothing to do with it", Proactive.stale(card("AI 모델 카탈로그 업데이트", "새 모델을 더해요", "카탈로그 업데이트해 줘"), NOW, ZONE, note()));
        // Still on: a date ahead for it, or the user brought it up since yesterday.
        List<Said> next = List.of(new Said(NOTE, 0, false), new Said("진주 통치모임 다음 모임은 12/13", at(2026, 11, 20), false));
        assertFalse("a next meeting ahead", Proactive.stale(settle, NOW, ZONE, next));
        List<Said> asked = List.of(new Said(NOTE, 0, false), new Said("통치모임 정산 아직 못 했네, 진주 모임 회비 얼마였지?", at(2026, 11, 29), true));
        assertFalse("the user asked about it yesterday", Proactive.stale(settle, NOW, ZONE, asked));
        List<Said> long_ago = List.of(new Said(NOTE, 0, false), new Said("통치모임 정산 아직 못 했네, 진주 모임 회비 얼마였지?", at(2026, 11, 17), true));
        assertTrue("…but not two weeks ago", Proactive.stale(settle, NOW, ZONE, long_ago));
        List<Said> kept = List.of(new Said(NOTE, 0, false), new Said("진주 통치모임 정산 얘기", at(2026, 11, 29), false));
        assertTrue("…nor a fact kept since (only the user's own doing says it is still on)", Proactive.stale(settle, NOW, ZONE, kept));
    }

    /** A plan said as 다음 주 토요일 counts from when it was said: two weeks on it is over; said yesterday it is ahead. */
    @Test public void plansSaidWithoutADate() {
        Card place = card("동창 모임 장소 정하기", "진주 동창 모임 장소를 아직 못 정하셨어요", "동창 모임 장소 찾아 줘");
        String said = "다음 주 토요일 진주 동창 모임 장소 좀 찾아 줘";
        assertTrue("said on the 12th", Proactive.stale(place, NOW, ZONE, List.of(new Said(said, at(2026, 11, 12), true))));
        assertFalse("said yesterday", Proactive.stale(place, NOW, ZONE, List.of(new Said(said, at(2026, 11, 29), true))));
        assertFalse("a plan word without an event is not a plan", Proactive.stale(card("교과서 마저 쓰기", "임플란트 교과서를 이어 써요", "교과서 이어서 써 줘"), NOW, ZONE, List.of(new Said("내일 임플란트 교과서 마저 쓰자", at(2026, 11, 12), true))));
        assertEquals("내일 is the next day", java.time.LocalDate.of(2026, 11, 13), Proactive.soon("내일 회의", java.time.LocalDate.of(2026, 11, 12)));
        assertEquals("다음 주 토요일, at the latest that week's end", java.time.LocalDate.of(2026, 11, 22), Proactive.soon("다음 주 토요일 모임", java.time.LocalDate.of(2026, 11, 12)));
    }

    /** The questions to know the user (퍼레가 챙겨 왔어요) leave out the meeting gone, and keep the rest. */
    @Test public void questionsAboutAPastMeeting() {
        assertTrue(Proactive.stale(new Card("진주 통치모임은 어떻게 하실 거예요?", "", "", ""), NOW, ZONE, note()));
        assertFalse(Proactive.stale(new Card("주말엔 보통 뭐 하세요?", "", "", ""), NOW, ZONE, note()));
    }

    /**
     * On the phone: the 모임 card put away ten days ago stays off today's list, in other words too, behind 45 put away since
     * (only the newest 30 reactions were kept, so it came back); a card taken leaves the list, and the 30 days are kept.
     */
    @Test public void putAwayStaysOffTodaysList() throws Exception {
        AppStore store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        long now = System.currentTimeMillis(), day = 86_400_000L;
        JSONArray feedback = Proactive.react(new JSONArray(), card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘"), false, now - 10 * day);
        for (int i = 0; i < 45; i++) feedback = Proactive.react(feedback, card("다른 제안 " + i, "", "해 줘"), false, now - 9 * day + i * 3_600_000L);
        JSONArray today = new JSONArray().put(card("통치모임 정산 어떻게 할까요?", "진주 모임 회비를 나눠요", "회비 나눠 줘").json())
            .put(card("임플란트 교과서 이어서 작성", "교과서 HTML을 이어 써요", "임플란트 교과서 이어서 써 줘").json());
        store.settings.edit().putBoolean("proactive", true).putString("briefDay", Proactive.day(now, ZoneId.systemDefault()))
            .putString("briefCards", today.toString()).putString("briefFeedback", feedback.toString()).commit();
        List<Card> shown = Briefing.cards(store);
        assertEquals(shown.toString(), 1, shown.size());
        assertEquals("임플란트 교과서 이어서 작성", shown.get(0).title());
        Briefing.react(store, shown.get(0), true);
        assertTrue(Briefing.cards(store).isEmpty());
        assertEquals("every reaction of the 30 days", 47, new JSONArray(store.settings.getString("briefFeedback", "[]")).length());
    }

    /**
     * The memories the morning reads (and the facts that date a card) count 다음 주 토요일 from when it was said, not from the
     * update that added 회비 3만 원 two weeks on: that moved the 모임 gone into next week.
     */
    @Test public void memoriesCountFromWhenSaid() throws Exception {
        AppStore store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        ZoneId zone = ZoneId.systemDefault();
        long now = System.currentTimeMillis(), day = 86_400_000L, said = now - 18 * day, updated = now - 3 * day;
        String first = "다음 주 토요일 진주 통치모임", text = "다음 주 토요일 진주 통치모임, 회비 3만 원";
        String id = store.changeMemory(list -> dev.jun.gyeot.core.Memory.add(list, dev.jun.gyeot.core.Memory.ABOUT, first, null, said)).optString("id");
        assertTrue(store.changeMemory(list -> dev.jun.gyeot.core.Memory.edit(list, id, text, updated)));
        String line = Proactive.remembered(text, said, now, zone);
        assertTrue(Briefing.memories(store).toString(), Briefing.memories(store).contains(line));
        assertFalse(line, line.equals(Proactive.remembered(text, updated, now, zone)));
        boolean dated = false;
        for (Said fact : Briefing.facts(store)) if (fact.text().equals(text)) { assertEquals("the fact is dated when it was said", said, fact.at()); dated = true; }
        assertTrue(dated);
    }

    /**
     * A date's year comes from when it was said, and a date in the note or a card is not read as months ahead: in late November
     * this spring's 3월 14일 결혼식 was read as next March (104일 뒤), and a year-old line's 1월 5일 as this coming January.
     */
    @Test public void yearsFromWhenItWasSaid() {
        assertEquals("3월 14일(261일 전) 결혼식 다녀옴, 5/2(212일 전) 세미나 발표", Proactive.dated("3월 14일 결혼식 다녀옴, 5/2 세미나 발표", NOW, ZONE));
        assertTrue("this March is over", Proactive.stale(card("3월 14일 결혼식 준비", "", ""), NOW, ZONE));
        assertTrue("this May is over", Proactive.stale(card("5/2 세미나 자료 검토", "", ""), NOW, ZONE));
        assertEquals("a line said a year ago", "[345일 전] 나: 1월 5일(329일 전) 신년회 장소 정했어", Proactive.dated("[345일 전] 나: 1월 5일 신년회 장소 정했어", NOW, ZONE));
        assertEquals("내년 says which year", "내년 3월 14일(104일 뒤) 학회 발표", Proactive.dated("내년 3월 14일 학회 발표", NOW, ZONE));
        assertEquals("a year written with it", "2025-12-05(360일 전) 송년회, 2026년 12월 5일(5일 뒤) 송년회", Proactive.dated("2025-12-05 송년회, 2026년 12월 5일 송년회", NOW, ZONE));
        // A memory saved in August about December's wedding: led by when, so its date is read from then and it is still ahead.
        String wedding = Proactive.remembered("12월 5일 사촌 결혼식", at(2026, 8, 20), NOW, ZONE);
        assertEquals("[102일 전] 12월 5일 사촌 결혼식", wedding);
        assertEquals("[102일 전] 12월 5일(5일 뒤) 사촌 결혼식", Proactive.dated(wedding, NOW, ZONE));
        assertFalse("the wedding ahead is kept", Proactive.stale(card("사촌 결혼식 준비", "축의금과 옷을 챙겨요", "결혼식 준비물 알려 줘"), NOW, ZONE, List.of(new Said("12월 5일 사촌 결혼식", at(2026, 8, 20), false))));
        // Said last December about January: that January, gone now.
        assertTrue("last winter's 신년회", Proactive.stale(card("신년회 장소 예약", "신년회 장소를 잡아요", "신년회 장소 찾아 줘"), NOW, ZONE, List.of(new Said("1월 5일 신년회", at(2025, 12, 20), false))));
    }

    /** A card that names the meeting by one word (통치모임) or by its place and kind (진주 모임) is about it too. */
    @Test public void theMeetingByOneWord() {
        assertTrue(Proactive.stale(card("통치모임 정산 어떻게 할까요?", "지난 모임 비용 정산을 아직 안 하셨다면 같이 정리해요", "통치모임 정산 도와줘"), NOW, ZONE, note()));
        assertTrue(Proactive.stale(card("진주 모임 정산", "진주 모임 비용을 정리해요", "정산 도와줘"), NOW, ZONE, note()));
        assertTrue(Proactive.stale(card("통치 모임 후기", "후기를 남겨요", "후기 써 줘"), NOW, ZONE, note()));
        assertFalse("another kind of meeting", Proactive.stale(card("독서 모임 책 고르기", "다음 책을 골라요", "책 추천해 줘"), NOW, ZONE, note()));
    }

    /** A date beside a later plan (예약한 날), a weekly event, and the group's next meeting do not end the plan. */
    @Test public void otherDatesDoNotEndAPlan() {
        assertFalse("booked on the 20th for December", Proactive.stale(card("제주 여행 준비물 체크", "다음 달 제주 여행 짐을 미리 챙겨요", "짐 목록 만들어 줘"), NOW, ZONE,
            List.of(new Said("11월 20일에 12월 제주 여행 항공권 예약함", at(2026, 11, 20), false))));
        assertFalse("every Saturday", Proactive.stale(card("테니스 동호회 모임 준비", "라켓과 물을 챙겨요", "준비물 알려 줘"), at(2026, 11, 28), ZONE,
            List.of(new Said("매주 토요일 테니스 동호회 모임에 나간다", at(2026, 10, 1), false))));
        assertFalse("토요일마다", Proactive.stale(card("진주 테니스 모임 준비", "라켓을 챙겨요", "준비물 알려 줘"), at(2026, 11, 28), ZONE,
            List.of(new Said("토요일마다 진주 테니스 모임에 나간다", at(2026, 10, 1), false))));
        assertFalse("정기 모임", Proactive.stale(card("진주 통치모임 준비", "모임 장소를 정해요", "장소 찾아 줘"), NOW, ZONE,
            List.of(new Said(NOTE, 0, false), new Said("진주 통치모임은 매달 둘째 주 토요일 정기 모임", at(2026, 10, 1), false))));
        assertTrue("…but every day's 일정 in an answer does not keep the meeting on", Proactive.stale(card("진주 통치모임 준비", "모임 장소를 정해요", "장소 찾아 줘"), NOW, ZONE,
            List.of(new Said(NOTE, 0, false), new Said("매일 아침 진주 통치모임 일정을 알려 드릴게요", at(2026, 11, 2), false))));
        assertFalse("the next meeting in December", Proactive.stale(card("진주 통치모임 12월 장소 정하기", "다음 모임 장소를 골라요", "장소 찾아 줘"), NOW, ZONE,
            List.of(new Said(NOTE + "\n- 12월 통치모임 장소 미정", 0, false))));
    }

    /** A range across months (11/28~12/2) ends on 12/2: the trip is under way on the 30th. */
    @Test public void rangesAcrossMonths() {
        String trip = "- 제주 여행(11/28~12/2) 렌터카·숙소 확인";
        assertEquals("- 제주 여행(11/28~12/2(2일 뒤)) 렌터카·숙소 확인", Proactive.dated(trip, NOW, ZONE));
        Card car = card("제주 여행 렌터카 반납 준비", "렌터카 반납 시간과 장소를 확인해요", "렌터카 반납 장소 알려 줘");
        assertFalse("during the trip", Proactive.stale(car, NOW, ZONE, List.of(new Said(trip, 0, false))));
        assertTrue("…not after it", Proactive.stale(car, at(2026, 12, 6), ZONE, List.of(new Said(trip, 0, false))));
        assertFalse("its own range", Proactive.stale(card("제주 여행 일정 확인", "11월 28일~12월 2일 제주 여행", "일정 정리해 줘"), NOW, ZONE));
        assertFalse("over the new year", Proactive.stale(card("여행 일정 확인", "12/28~1/3 여행", "일정 정리해 줘"), at(2027, 1, 2), ZONE));
    }

    /** The user saying it is over (끝났어, 그만 물어봐) is not them bringing it up again. */
    @Test public void sayingItIsOver() {
        Card settle = card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘");
        long evening = ZonedDateTime.of(2026, 11, 29, 20, 0, 0, 0, ZONE).toInstant().toEpochMilli();
        assertTrue("끝났어", Proactive.stale(settle, NOW, ZONE, List.of(new Said(NOTE, 0, false), new Said("진주 통치모임은 이미 끝났어, 그만 물어봐", evening, true))));
        assertFalse("아직 안 끝났어", Proactive.stale(settle, NOW, ZONE, List.of(new Said(NOTE, 0, false), new Said("진주 통치모임 정산은 아직 안 끝났어", evening, true))));
    }

    /** The marks are for the model's reading only: the note keeps none, and an old mark is replaced, not added to. */
    @Test public void marksAreNotKept() {
        assertEquals("## 진행 중인 일\n- 회사 송년회 12/5 장소 예약\n- 진주 모임 다음 주", Proactive.profile("## 진행 중인 일\n- 회사 송년회 12/5(5일 뒤) 장소 예약\n- [16일 전] 진주 모임 다음 주"));
        assertEquals("12/5(2일 전) 송년회", Proactive.dated("12/5(5일 뒤) 송년회", at(2026, 12, 7), ZONE));
        assertTrue(Proactive.PROFILE, Proactive.PROFILE.contains("never as 내일, 다음 주"));
    }

    /** The marks are counted in the material's limit: chat full of dates still fits (it came to 20,622 of 14,000). */
    @Test public void datedMaterialStaysInBounds() {
        StringBuilder chat = new StringBuilder();
        for (int i = 0; i < 400; i++) chat.append("[3일 전] 답: SOXL 11/27 종가, 12/3 실적, 12/10 FOMC\n");
        String brief = Proactive.briefInput(NOW, ZONE, NOTE, "", chat.toString(), List.of(), List.of(), new JSONArray(), "");
        assertTrue("brief " + brief.length(), brief.length() <= Proactive.MATERIAL_LIMIT);
        assertTrue(brief, brief.contains("12/10(10일 뒤) FOMC") && brief.contains("진주 통치모임(11/14~15(15일 전))"));
        String profile = Proactive.profileInput(NOW, ZONE, NOTE, false, "", List.of(), chat.toString(), List.of(), List.of());
        assertTrue("profile " + profile.length(), profile.length() <= Proactive.MATERIAL_LIMIT);
    }

    /** What the model reads: every date with how far it is from now, chat lines with when they were said, the header as it was. */
    @Test public void materialShowsHowFarEachDateIs() throws Exception {
        assertEquals("진주 통치모임(11/14~15(15일 전)) 준비, 12월 5일(5일 뒤) 송년회, 11-30(오늘)", Proactive.dated("진주 통치모임(11/14~15) 준비, 12월 5일 송년회, 11-30", NOW, ZONE));
        assertEquals("a space after a date stays after it", "12/5(5일 뒤) 송년회", Proactive.dated("12/5 송년회", NOW, ZONE));
        assertEquals("no date, the same text", "SOXL 3.12% 하락", Proactive.dated("SOXL 3.12% 하락", NOW, ZONE));
        String input = Proactive.briefInput(NOW, ZONE, NOTE, "", "", List.of(), List.of(), new JSONArray(), "");
        assertTrue(input, input.startsWith("지금: 2026-11-30 월요일 09:00\n"));
        assertTrue(input, input.contains("진주 통치모임(11/14~15(15일 전))"));
        String profile = Proactive.profileInput(NOW, ZONE, NOTE, false, "", List.of(), "", List.of(), List.of());
        assertTrue(profile, profile.contains("진주 통치모임(11/14~15(15일 전))"));
        assertEquals("[16일 전] 다음 주 토요일(11/21) 진주 모임", Proactive.remembered("다음 주 토요일 진주 모임", at(2026, 11, 14), NOW, ZONE));
        assertEquals("a fact without a plan word as it is", "임플란트 교과서를 쓰고 있다", Proactive.remembered("임플란트 교과서를 쓰고 있다", at(2026, 11, 14), NOW, ZONE));
        // The main chat's lines, as Briefing gives them: led by when, 다음 주 토요일 with the day it meant (the 21st, said on the
        // 12th), and a request answered still counts as done.
        List<JSONObject> rows = List.of(new JSONObject().put("role", "user").put("text", "다음 주 토요일 진주 모임 장소 찾아 줘").put("created", at(2026, 11, 12)),
            new JSONObject().put("role", "assistant").put("text", "세 곳을 찾았어요").put("created", at(2026, 11, 12)),
            new JSONObject().put("role", "user").put("text", "고마워").put("created", NOW));
        String chat = Briefing.chat(rows, NOW, ZONE);
        assertEquals("[18일 전] 나: 다음 주 토요일(11/21) 진주 모임 장소 찾아 줘\n[18일 전] 답: 세 곳을 찾았어요\n[오늘] 나: 고마워", chat);
        assertEquals(List.of("다음 주 토요일(11/21) 진주 모임 장소 찾아 줘"), Briefing.finished(new JSONArray(), chat));
        // In the morning's material that day is dated like any other: nine days gone.
        String brief = Proactive.briefInput(NOW, ZONE, "", "", chat, List.of(), List.of(), new JSONArray(), "");
        assertTrue(brief, brief.contains("[18일 전] 나: 다음 주 토요일(11/21(9일 전)) 진주 모임 장소 찾아 줘"));
    }

    /**
     * Today's list shown again later that day keeps a card for a plan months ahead (its date was read with the material when
     * it was made): a 학회 발표 120 days on, read again on its own, went as this year's, gone. Its time today passing still
     * takes a card off.
     */
    @Test public void todaysListKeepsAPlanMonthsAhead() throws Exception {
        AppStore store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        long now = System.currentTimeMillis(); ZoneId zone = ZoneId.systemDefault();
        java.time.LocalDate talk = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(120);
        String title = talk.getMonthValue() + "월 " + talk.getDayOfMonth() + "일 학회 발표 준비";
        JSONArray today = new JSONArray().put(card(title, "발표 슬라이드 뼈대를 잡아요", "발표 준비 계획 세워 줘").json())
            .put(card("새벽 회의 준비", "오늘 새벽 0시 1분 회의 자료를 챙겨요", "회의 자료 챙겨 줘").json());
        store.settings.edit().putBoolean("proactive", true).putString("briefDay", Proactive.day(now, zone))
            .putString("briefCards", today.toString()).putString("briefFeedback", "[]").commit();
        List<Card> shown = Briefing.cards(store);
        List<String> titles = new java.util.ArrayList<>(); for (Card c : shown) titles.add(c.title());
        assertEquals("the plan ahead stays, today's 0:01 is gone", List.of(title), titles);
    }

    /**
     * A memory whose date came in with a later change ("회사 송년회 준비 담당은 나" in May, 12월 5일 added five days ago) is dated
     * from that change in the morning's facts and the note's material, so the party ahead is not read as last year's.
     */
    @Test public void memoryDatesFromWhenTheyCame() throws Exception {
        AppStore store = ((GyeotApp) org.robolectric.RuntimeEnvironment.getApplication()).store();
        ZoneId zone = ZoneId.systemDefault();
        long now = System.currentTimeMillis(), day = 86_400_000L, written = now - 210 * day, added = now - 5 * day;
        java.time.LocalDate party = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(5);
        String first = "회사 송년회 준비 담당은 나", text = "회사 송년회 " + party.getMonthValue() + "월 " + party.getDayOfMonth() + "일, 준비 담당은 나";
        String id = store.changeMemory(list -> dev.jun.gyeot.core.Memory.add(list, dev.jun.gyeot.core.Memory.ABOUT, first, null, written)).optString("id");
        assertTrue(store.changeMemory(list -> dev.jun.gyeot.core.Memory.edit(list, id, text, added)));
        boolean dated = false;
        for (Said fact : Briefing.facts(store)) if (fact.text().equals(text)) { assertEquals("the fact is dated when its date came in", added, fact.at()); dated = true; }
        assertTrue(dated);
        String line = null; for (String m : Briefing.memories(store)) if (m.contains("회사 송년회")) line = Proactive.dated(m, now, zone);
        assertTrue(line, line != null && line.contains("일(5일 뒤)"));
        assertFalse(Proactive.stale(card("송년회 장소 예약", "회사 송년회 장소를 미리 잡아요", "송년회 장소 찾아 줘"), now, zone, Briefing.facts(store)));
    }
}

