package dev.jun.gyeot.core;

import dev.jun.gyeot.core.Proactive.Card;
import dev.jun.gyeot.core.Proactive.Said;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.json.JSONArray;

/**
 * 오늘의 제안 never brings back a day already over (준, 2026-11-30: "제안에서 날짜 지난것들을 자꾸 제안해", "2주 지난
 * 모임이야기를 자꾸 어떻게 할지 물어봐"). The 11-14~15 진주 통치모임, two weeks gone on Monday the 30th: a card about it with
 * its date or without, with a follow-up word (정산, 정리), from the note or from "다음 주 토요일" said on the 12th; the
 * relative words in the material shown with the day they meant; the note's distances never piling up; a time today that has
 * passed; and a card put away (however many came after it, however it is worded) or taken that stays gone, while a card for
 * a day still ahead and an undated one keep coming. Run by tools/build.py.
 */
final class SuggestionsRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static long at(int month, int day, int hour, int minute) { return ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, SEOUL).toInstant().toEpochMilli(); }
    /** Monday 2026-11-30, 09:00 in Seoul: the 진주 통치모임 was on the 14th and 15th. */
    static final long NOW = at(11, 30, 9, 0);
    static final String NOTE = "## 진행 중인 일\n- 진주 통치모임(11/14~15) 일정·예산 최종 확인\n- 임플란트 교과서 HTML 작업";
    static Card card(String title, String body, String ask) { return new Card(title, body, ask, ""); }

    public static void main(String[] args) {
        twoWeeksGone();
        relativeWords();
        distancesNeverPileUp();
        timeToday();
        putAwayStaysAway();
        takenStaysGone();
        System.out.println("SuggestionsRegression: " + checked + " checks passed");
    }

    /** The 모임 two weeks gone: with its date and a follow-up word, without its date from the note, and from 다음 주 토요일 said on the 12th. */
    static void twoWeeksGone() {
        check(Proactive.stale(card("진주 통치모임 정산 정리", "11-14~15 모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘"), NOW, SEOUL),
            "a follow-up (정산, 정리) of a day two weeks gone is over too");
        check(!Proactive.stale(card("모임 사진 정리", "11/28 모임 사진을 모아요", "사진 정리해 줘"), NOW, SEOUL), "a follow-up two days on is still offered");
        List<Said> note = List.of(new Said(NOTE, 0, false));
        Card settle = card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘");
        check(Proactive.stale(settle, NOW, SEOUL, note), "a card without the date, about the note's 모임 two weeks gone");
        check(Proactive.stale(card("통치모임 어떻게 할까요?", "진주 통치모임 일정을 어떻게 할지 정해요", "통치모임 어떻게 할지 같이 정하자"), NOW, SEOUL, note),
            "asking what to do about it");
        check(!Proactive.stale(card("임플란트 교과서 이어서 작성", "교과서 HTML을 이어 써요", "임플란트 교과서 이어서 써 줘"), NOW, SEOUL, note), "other work is kept");
        check(!Proactive.stale(card("AI 모델 카탈로그 업데이트", "새 모델을 더해요", "카탈로그 업데이트해 줘"), NOW, SEOUL, note), "an undated card about nothing dated is kept");
        Card place = card("동창 모임 장소 정하기", "진주 동창 모임 장소를 아직 못 정하셨어요", "동창 모임 장소 찾아 줘");
        String said = "다음 주 토요일 진주 동창 모임 장소 좀 찾아 줘";
        check(Proactive.stale(place, NOW, SEOUL, List.of(new Said(said, at(11, 12, 20, 0), true))), "다음 주 토요일 said on the 12th was the 21st");
        check(!Proactive.stale(place, NOW, SEOUL, List.of(new Said(said, at(11, 29, 20, 0), true))), "said yesterday, it is ahead");
    }

    /** The material's 내일, 다음 주 토요일, 지난 금요일 … with the day they meant, counted from when they were said. */
    static void relativeWords() {
        long thursday12 = at(11, 12, 20, 0), saturday14 = at(11, 14, 10, 0);
        same("다음 주 토요일(11/21) 진주 모임 장소 찾아 줘", Proactive.resolved("다음 주 토요일 진주 모임 장소 찾아 줘", thursday12, NOW, SEOUL), "next week's Saturday");
        same("내일(11/15) 회의 준비해야 해", Proactive.resolved("내일 회의 준비해야 해", saturday14, NOW, SEOUL), "내일");
        same("오늘(11/12) 모임 재밌었어. 어제(11/11) 회의도", Proactive.resolved("오늘 모임 재밌었어. 어제 회의도", thursday12, NOW, SEOUL), "오늘 and 어제 said then");
        same("토요일(11/14) 모임 어디서 하지", Proactive.resolved("토요일 모임 어디서 하지", thursday12, NOW, SEOUL), "a plan's weekday: the coming one");
        same("지난 금요일(11/6) 모임 사진 보내 줘", Proactive.resolved("지난 금요일 모임 사진 보내 줘", thursday12, NOW, SEOUL), "지난 금요일");
        same("이번 주 금요일(11/13) 회식", Proactive.resolved("이번 주 금요일 회식", thursday12, NOW, SEOUL), "이번 주 금요일");
        same("다음 주(11/16~22)에 출장 가", Proactive.resolved("다음 주에 출장 가", thursday12, NOW, SEOUL), "a week");
        same("이번 주말(~11/1) 여행 짐 싸기", Proactive.resolved("이번 주말 여행 짐 싸기", at(10, 28, 9, 0), NOW, SEOUL), "a weekend across a month's end");
        same("매주 토요일 모임이 있어", Proactive.resolved("매주 토요일 모임이 있어", thursday12, NOW, SEOUL), "a habit's weekday is no one day");
        same("토요일엔 보통 쉬어", Proactive.resolved("토요일엔 보통 쉬어", thursday12, NOW, SEOUL), "nor a weekday without a plan");
        same("다음 주제 정하자", Proactive.resolved("다음 주제 정하자", thursday12, NOW, SEOUL), "주제 is not a week");
        for (String other : new String[]{"오늘날 모임 문화", "오늘의집에서 산 선반", "그제서야 회의가 끝났어", "국민내일배움카드 신청"})
            same(other, Proactive.resolved(other, thursday12, NOW, SEOUL), "not a day inside another word");
        same("내일 회의", Proactive.resolved("내일 회의", NOW - 3_600_000L, NOW, SEOUL), "said today, the words mean what they say");
        same("내일(11/15) 회의", Proactive.resolved("내일(11/15) 회의", saturday14, NOW, SEOUL), "already with its day");
        same("[16일 전] 다음 주 토요일(11/21) 진주 모임", Proactive.remembered("다음 주 토요일 진주 모임", saturday14, NOW, SEOUL), "a memory: when, and the day it meant");
        String input = Proactive.briefInput(NOW, SEOUL, "", "", "[18일 전] 나: " + Proactive.resolved("다음 주 토요일 진주 모임 장소 찾아 줘", thursday12, NOW, SEOUL),
            List.of(), List.of(), new JSONArray(), "");
        check(input.contains("[18일 전] 나: 다음 주 토요일(11/21(9일 전)) 진주 모임 장소 찾아 줘"), "the morning's material says the 모임 was nine days ago:\n" + input);
    }

    /** The note keeps plain dates; the material dates them afresh each time, never twice. */
    static void distancesNeverPileUp() {
        String yesterday = Proactive.dated("진주 통치모임(11/14~15) 준비", at(11, 29, 9, 0), SEOUL);
        same("진주 통치모임(11/14~15(14일 전)) 준비", yesterday, "dated the day before");
        same("진주 통치모임(11/14~15(15일 전)) 준비", Proactive.dated(yesterday, NOW, SEOUL), "dated again: the new distance, not a second one");
        same("## 진행 중인 일\n- 진주 통치모임(11/14~15) 정산\n- 송년회 12월 5일 장소", Proactive.profile("## 진행 중인 일\n- [16일 전] 진주 통치모임(11/14~15(15일 전)) 정산\n- 송년회 12월 5일(5일 뒤) 장소"),
            "the note as kept: without the material's distances");
        same("점심(오늘) 메뉴 고르기", Proactive.profile("점심(오늘) 메뉴 고르기"), "words of the user's own in brackets stay");
        String brief = Proactive.briefInput(NOW, SEOUL, Proactive.profile("- 진주 통치모임(11/14~15(14일 전))"), "", "", List.of(), List.of(), new JSONArray(), "");
        check(brief.contains("진주 통치모임(11/14~15(15일 전))") && !brief.contains("14일 전"), "the material: one distance, today's:\n" + brief);
    }

    /** A time today that has passed ends a card about it; a follow-up of it, another day's, and a card without a time do not. */
    static void timeToday() {
        Card ready = card("진주 모임 준비", "오늘 오후 3시 모임 전에 장소를 다시 확인해요", "모임 장소 확인해 줘");
        check(!Proactive.stale(ready, at(11, 30, 14, 0), SEOUL), "before 3 pm it is still ahead");
        check(Proactive.stale(ready, at(11, 30, 16, 0), SEOUL), "after 3 pm it is over");
        check(!Proactive.stale(card("회의 내용 정리", "오후 3시 회의 내용을 정리해요", "회의록 정리해 줘"), at(11, 30, 16, 0), SEOUL), "a follow-up of it is just beginning");
        check(!Proactive.stale(card("회의 준비", "내일 오후 3시 회의 자료를 챙겨요", "회의 자료 정리해 줘"), at(11, 30, 16, 0), SEOUL), "tomorrow's is ahead");
        Card seminar = card("세미나 듣기", "오후 3시~5시 세미나를 들어요", "세미나 링크 열어 줘");
        check(!Proactive.stale(seminar, at(11, 30, 16, 0), SEOUL), "until its end it is on");
        check(Proactive.stale(seminar, at(11, 30, 17, 30), SEOUL), "after its end it is over");
        check(!Proactive.stale(card("11/30 오후 3시 발표 준비", "발표 자료를 다듬어요", "발표 자료 봐 줘"), at(11, 30, 14, 0), SEOUL), "today's date and a time ahead");
        check(Proactive.stale(card("11/30 오후 3시 발표 준비", "발표 자료를 다듬어요", "발표 자료 봐 줘"), at(11, 30, 15, 30), SEOUL), "today's date and a time gone");
        for (String body : new String[]{"SOXL 3.12% 하락, 1.5배 레버리지 점검", "3시간 걸리는 작업을 이어 해요", "임플란트 교과서를 이어 써요"})
            check(!Proactive.stale(card("이어서 하기", body, "이어서 해 줘"), at(11, 30, 23, 0), SEOUL), "no time of day: " + body);
    }

    /** Put away (✕) stays away its whole 30 days, however many came after it and however the model words it again. */
    static void putAwayStaysAway() {
        Card settle = card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘");
        JSONArray feedback = Proactive.react(new JSONArray(), settle, false, at(11, 20, 9, 0));
        // Five a day put away after it, nine days running.
        String[] others = {"주식 공부 계획", "운동 루틴 짜기", "책 추천 받기", "블로그 글감 찾기", "영어 단어 복습"};
        for (int day = 21; day <= 29; day++) for (int i = 0; i < others.length; i++) feedback = Proactive.react(feedback, card(others[i] + " " + day + "-" + i, "", "해 줘"), false, at(11, day, 9, i));
        check(feedback.length() > Proactive.FEEDBACK, "every one of the 30 days is kept: " + feedback.length());
        same(Proactive.FEEDBACK, Proactive.feedback(feedback).split("\n").length, "the morning's material shows the newest only");
        check(Proactive.putAway(feedback, settle, NOW, SEOUL), "the same card, 45 put away later");
        check(Proactive.putAway(feedback, card("통치모임 정산 어떻게 할까요?", "진주 모임 회비를 나눠요", "회비 나눠 줘"), NOW, SEOUL), "the same thing in other words");
        check(!Proactive.putAway(feedback, card("임플란트 교과서 이어서 작성", "교과서 HTML을 이어 써요", "이어서 써 줘"), NOW, SEOUL), "other work comes");
        check(!Proactive.putAway(feedback, card("동창 모임 장소 찾기", "동창들과 볼 곳을 찾아요", "장소 찾아 줘"), NOW, SEOUL), "another 모임 comes");
        check(!Proactive.putAway(feedback, card("통치모임 진주 송년회 장소", "12/13 송년회 장소를 정해요", "장소 찾아 줘"), NOW, SEOUL), "the next one, on a day ahead, comes");
        check(!Proactive.putAway(feedback, settle, at(12, 21, 9, 0), SEOUL), "after 30 days it may come again");
    }

    /** A card taken (맡기기) is answered: not asked again, unless it names a day still ahead. */
    static void takenStaysGone() {
        JSONArray feedback = Proactive.react(new JSONArray(), card("진주 통치모임 장소 정하기", "모임 장소를 아직 못 정했어요", "모임 장소 찾아 줘"), true, at(11, 12, 9, 0));
        check(Proactive.putAway(feedback, card("진주 통치모임 장소 정하기", "모임 장소를 정해요", "장소 찾아 줘"), NOW, SEOUL), "taken, it is not asked again");
        feedback = Proactive.react(feedback, card("오늘 오후 3시 팀 회의 준비", "회의 자료를 챙겨요", "회의 자료 정리해 줘"), true, at(11, 29, 9, 0));
        check(!Proactive.putAway(feedback, card("오늘 오후 3시 팀 회의 준비", "회의 자료를 챙겨요", "회의 자료 정리해 줘"), NOW, SEOUL), "today's meeting again: a day ahead");
        check(Proactive.putAway(feedback, card("오늘 오후 3시 팀 회의 준비", "회의 자료를 챙겨요", "회의 자료 정리해 줘"), at(11, 30, 15, 30), SEOUL), "…until its time is gone");
        check(!Proactive.putAway(feedback, card("AI 모델 카탈로그 업데이트", "새 모델을 더해요", "카탈로그 업데이트해 줘"), NOW, SEOUL), "others come");
        same(LocalDate.of(2026, 11, 30), java.time.Instant.ofEpochMilli(NOW).atZone(SEOUL).toLocalDate(), "today");
    }
}
