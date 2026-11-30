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
}
