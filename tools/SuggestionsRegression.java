package dev.jun.gyeot.core;

import dev.jun.gyeot.core.Proactive.Card;
import dev.jun.gyeot.core.Proactive.Said;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 오늘의 제안 never brings back a day already over (준, 2026-11-30: "제안에서 날짜 지난것들을 자꾸 제안해", "2주 지난
 * 모임이야기를 자꾸 어떻게 할지 물어봐"). The 11-14~15 진주 통치모임, two weeks gone on Monday the 30th: a card about it with
 * its date or without, with a follow-up word (정산, 정리), from the note or from "다음 주 토요일" said on the 12th; the
 * relative words in the material shown with the day they meant; the note's distances never piling up; a time today that has
 * passed; and a card put away (however many came after it, however it is worded) or taken that stays gone, while a card for
 * a day still ahead and an undated one keep coming. After review: a card's bare 오늘, 지난 토요일 or 어제 is no day ahead; a
 * card's body (its reason) never hides other work; taken work keeps coming; a time of a habit, of yesterday or after an event
 * ends nothing; a bare 토요일 said the day after is the one gone; a memory's 다음 주 토요일 counts from when it was said, not
 * from its last update. From the other review of the same fix (merged): a date's year from when it was said and never months
 * ahead for the note or a card, the 모임 named by one word, a later plan's date (예약한 날), a weekly 모임 and the next one
 * keeping a plan on, a range across a month's end, "이미 끝났어" not bringing it up again, and the material's marks counted in
 * its limit. After review of the merge: a memory's date read from when it came into it, a plan saved months ahead still
 * ahead, one date read alike in a card, the note and the chat (and the note keeping the year the material gave it), another
 * 모임 in the same place kept, and no stray (5일 뒤) kept in the note. Run by tools/build.py.
 */
final class SuggestionsRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static long on(int year, int month, int day) { return ZonedDateTime.of(year, month, day, 9, 0, 0, 0, SEOUL).toInstant().toEpochMilli(); }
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
        noDayAheadByItsWords();
        bodiesNameOtherWork();
        takenWorkKeepsComing();
        timesNotToday();
        weekdaysGone();
        memoriesCountFromWhenSaid();
        yearsFromWhenSaid();
        meetingByOneWord();
        otherDatesKeepAPlan();
        rangesAcrossMonths();
        sayingItIsOver();
        marksNotKept();
        memoryDatesFromWhenTheyCame();
        plansSavedMonthsAhead();
        oneDateReadAlike();
        anotherMeetingInTheSamePlace();
        strayMarksNotKept();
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

    /**
     * A card's own words that name no day ahead (오늘, 지난 토요일, 어제 밤 10시) never let back the 모임 put away or taken: every
     * card is for today, so the reworded card "오늘 회비 정산을 마무리해요" came back.
     */
    static void noDayAheadByItsWords() {
        JSONArray put = Proactive.react(new JSONArray(), card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘"), false, at(11, 20, 9, 0));
        check(Proactive.putAway(put, card("통치모임 회비 정산", "오늘 회비 정산을 마무리해요", "회비 정산 도와줘"), NOW, SEOUL), "오늘 alone is no day ahead");
        check(Proactive.putAway(put, card("통치모임 회비 정산", "지난 토요일 모임 회비 정산을 마무리해요", "회비 정산 도와줘"), NOW, SEOUL), "지난 토요일 is gone");
        check(Proactive.putAway(put, card("통치모임 회비 정산", "어제 밤 10시에 말한 대로 회비를 나눠요", "회비 나눠 줘"), NOW, SEOUL), "어제 밤 10시 is gone");
        check(Proactive.putAway(put, card("통치모임 회비 정산", "토요일 모임 회비 정산을 마무리해요", "회비 정산 도와줘"), NOW, SEOUL), "a follow-up's bare 토요일, two days on, is the one gone");
        check(!Proactive.putAway(put, card("통치모임 회비 정산", "12/13 모임 전에 회비를 걷어요", "회비 걷어 줘"), NOW, SEOUL), "a day ahead still comes");
        JSONArray taken = Proactive.react(new JSONArray(), card("진주 통치모임 장소 정하기", "모임 장소를 아직 못 정했어요", "모임 장소 찾아 줘"), true, at(11, 12, 9, 0));
        check(Proactive.putAway(taken, card("진주 통치모임 장소 정하기", "오늘 모임 장소를 정해 볼까요?", "장소 찾아 줘"), NOW, SEOUL), "taken, then asked again for 오늘");
        JSONArray earlier = Proactive.react(new JSONArray(), card("오늘 오후 3시 팀 회의 준비", "회의 자료를 챙겨요", "회의 자료 정리해 줘"), true, NOW - 3_600_000L);
        check(Proactive.putAway(earlier, card("오늘 오후 3시 팀 회의 준비", "회의 자료를 챙겨요", "회의 자료 정리해 줘"), NOW, SEOUL), "taken an hour ago for the same 회의: answered");
    }

    /** A card's body gives its reason, which names the user's other work: putting it away hides the card, not that work. */
    static void bodiesNameOtherWork() {
        JSONArray put = Proactive.react(new JSONArray(), card("치과 세미나 자료 찾기", "임플란트 교과서 작업에 쓸 최신 논문을 모아요", "세미나 자료 찾아 줘"), false, at(11, 29, 9, 0));
        check(!Proactive.putAway(put, card("임플란트 교과서 이어서 작성", "교과서 HTML을 이어 써요", "임플란트 교과서 이어서 써 줘"), NOW, SEOUL), "the main work its body named still comes");
        check(Proactive.putAway(put, card("세미나 자료 치과 논문", "논문을 모아요", "논문 찾아 줘"), NOW, SEOUL), "the card itself in other words stays away");
    }

    /** Taken work (맡기기) is no question answered: its next step, and the same work again, keep coming. */
    static void takenWorkKeepsComing() {
        JSONArray taken = Proactive.react(new JSONArray(), card("석션덴쳐 교과서 3장 이어 쓰기", "3장을 이어 써요", "3장 이어 써 줘"), true, at(11, 29, 9, 0));
        check(!Proactive.putAway(taken, card("석션덴쳐 교과서 4장 이어 쓰기", "4장을 이어 써요", "4장 이어 써 줘"), NOW, SEOUL), "the next step");
        check(!Proactive.putAway(taken, card("석션덴쳐 교과서 3장 이어 쓰기", "3장을 마저 써요", "3장 마저 써 줘"), NOW, SEOUL), "the same work again");
        JSONArray put = Proactive.react(new JSONArray(), card("석션덴쳐 교과서 3장 그림 넣기", "3장 그림을 넣어요", "그림 넣어 줘"), false, at(11, 29, 9, 0));
        check(!Proactive.putAway(put, card("석션덴쳐 교과서 5장 표 정리", "5장 표를 다듬어요", "표 다듬어 줘"), NOW, SEOUL), "put away, another step of the work still comes");
    }

    /** A time of a habit, of another day, after an event or of what was being done ends no card (they were dropped at 07:30). */
    static void timesNotToday() {
        long morning = at(11, 30, 7, 30);
        check(!Proactive.stale(card("임플란트 교과서 이어 쓰기", "어제 새벽 2시까지 쓰던 4장을 이어서 써요", "4장 이어 써 줘"), morning, SEOUL), "어제 새벽 2시");
        check(!Proactive.stale(card("4장 이어 쓰기", "새벽 2시까지 쓰던 4장을 마저 써요", "4장 마저 써 줘"), morning, SEOUL), "새벽 2시까지 쓰던: what was being done");
        check(!Proactive.stale(card("아침 7시 기상 루틴 만들기", "매일 아침 7시에 일어나는 루틴을 짜요", "기상 루틴 짜 줘"), morning, SEOUL), "매일 아침 7시: a habit");
        check(!Proactive.stale(card("회의 할 일 챙기기", "어제 오후 3시 회의에서 나온 할 일을 챙겨요", "할 일 챙겨 줘"), at(11, 30, 15, 30), SEOUL), "어제 오후 3시 회의");
        check(!Proactive.stale(card("회의 할 일 챙기기", "오늘 오전 10시 회의에서 나온 할 일을 챙겨요", "할 일 챙겨 줘"), at(11, 30, 11, 0), SEOUL), "after today's 회의: a follow-up");
        check(Proactive.stale(card("치과 예약", "오늘 오후 3시 치과 예약 시간에 맞춰 나가요", "치과 길 찾아 줘"), at(11, 30, 15, 30), SEOUL), "today's own time still ends its card");
    }

    /** A bare 토요일 said the day or two after it in the past or for a follow-up is the one gone, never five days ahead. */
    static void weekdaysGone() {
        long sunday29 = at(11, 29, 20, 0), monday16 = at(11, 16, 20, 0);
        same("토요일(11/28) 통치모임 정산 좀 해 줘", Proactive.resolved("토요일 통치모임 정산 좀 해 줘", sunday29, NOW, SEOUL), "정산 the day after");
        same("토요일(11/14) 통치모임 재밌었어", Proactive.resolved("토요일 통치모임 재밌었어", monday16, NOW, SEOUL), "the past two days after");
        same("주말(11/14~15) 모임 사진 보내 줘", Proactive.resolved("주말 모임 사진 보내 줘", monday16, NOW, SEOUL), "a weekend's 사진 the Monday after");
        same("토요일(11/14) 모임 장소 예약했어", Proactive.resolved("토요일 모임 장소 예약했어", at(11, 12, 20, 0), NOW, SEOUL), "the past of getting ready: the coming one");
        same("토요일 모임 재밌었어", Proactive.resolved("토요일 모임 재밌었어", at(11, 18, 20, 0), NOW, SEOUL), "four days on it cannot be told: left as said");
        same("오늘(11/29) 모임에 늦지 않게 토요일(12/5) 회의 자료도", Proactive.resolved("오늘 모임에 늦지 않게 토요일 회의 자료도", at(11, 29, 9, 0), NOW, SEOUL), "오늘 is no habit (늘)");
        String brief = Proactive.briefInput(NOW, SEOUL, "", "", "[어제] 나: " + Proactive.resolved("토요일 통치모임 정산 좀 해 줘", sunday29, NOW, SEOUL), List.of(), List.of(), new JSONArray(), "");
        check(brief.contains("토요일(11/28(2일 전)) 통치모임 정산") && !brief.contains("일 뒤"), "the material: the 모임 two days gone, not ahead:\n" + brief);
        same(LocalDate.of(2026, 11, 14), Proactive.soon("토요일 진주 통치모임 재밌었어", LocalDate.of(2026, 11, 16)), "soon: the Saturday gone");
        same(LocalDate.of(2026, 11, 14), Proactive.soon("지난 토요일 모임 사진 보내 줘", LocalDate.of(2026, 11, 16)), "soon: 지난 토요일 is that day");
        same(null, Proactive.soon("매주 토요일 독서 모임에 나가", LocalDate.of(2026, 11, 1)), "soon: a habit is no plan");
        same(LocalDate.of(2026, 11, 22), Proactive.soon("다음 주 토요일 모임", LocalDate.of(2026, 11, 12)), "soon: 다음 주 토요일 as before");
        Card settle = card("진주 통치모임 회비 정산", "회비를 나눠요", "정산해 줘");
        check(Proactive.stale(settle, at(11, 20, 9, 0), SEOUL, List.of(new Said("토요일 진주 통치모임 재밌었어", monday16, true))), "six days after the 모임 its 정산 is over");
        check(!Proactive.stale(card("독서 모임 책 고르기", "이번 독서 모임 책을 골라요", "책 골라 줘"), NOW, SEOUL, List.of(new Said("매주 토요일 독서 모임에 나가", at(11, 1, 10, 0), false))), "a weekly 모임 is never over");
    }

    /** A memory's 다음 주 토요일 counts from when it was said: an update that kept it (회비 added) moves nothing; one that says a new one does. */
    static void memoriesCountFromWhenSaid() {
        JSONArray list = new JSONArray(); long said = at(11, 12, 20, 0), updated = at(11, 27, 10, 0);
        JSONObject note = Memory.add(list, Memory.ABOUT, "다음 주 토요일 진주 통치모임", null, said);
        check(Memory.edit(list, note.optString("id"), "다음 주 토요일 진주 통치모임, 회비 3만 원", updated), "edited");
        same(said, Memory.toldAt(note), "the update kept 다음 주 토요일: said on the 12th");
        String line = Proactive.remembered(note.optString("text"), Memory.toldAt(note), NOW, SEOUL);
        check(line.contains("다음 주 토요일(11/21)") && !line.contains("12/5"), "the material: " + line);
        check(Proactive.stale(card("진주 통치모임 회비 정산", "회비를 나눠요", "정산해 줘"), NOW, SEOUL, List.of(new Said(note.optString("text"), Memory.toldAt(note), false))), "a card about it is over");
        check(Memory.edit(list, note.optString("id"), "진주 통치모임이 다음 주 금요일로 바뀌었어", updated), "edited again");
        same(updated, Memory.toldAt(note), "a new 다음 주 금요일: said then");
        Memory.add(list, Memory.ABOUT, "진주 통치모임이 다음 주 금요일로 바뀌었어", null, at(11, 28, 9, 0));
        same(updated, Memory.toldAt(note), "the same said again keeps when");
        try {
            JSONObject older = new JSONObject().put("text", "다음 주 토요일 모임").put("createdAt", said).put("updatedAt", updated);
            same(said, Memory.toldAt(older), "a note changed before toldAt was kept: when it was written");
        } catch (org.json.JSONException impossible) { throw new AssertionError(impossible); }
    }

    /**
     * A date's year comes from when it was said, and a date in the note or a card is never read as months ahead: in late
     * November this spring's 3월 14일 결혼식 was read as next March (104일 뒤), and a year-old line's 1월 5일 as this January.
     */
    static void yearsFromWhenSaid() {
        same("3월 14일(261일 전) 결혼식 다녀옴, 5/2(212일 전) 세미나 발표", Proactive.dated("3월 14일 결혼식 다녀옴, 5/2 세미나 발표", NOW, SEOUL), "this spring's");
        check(Proactive.stale(card("3월 14일 결혼식 준비", "", ""), NOW, SEOUL), "this March is over");
        check(Proactive.stale(card("5/2 세미나 자료 검토", "", ""), NOW, SEOUL), "this May is over");
        same("[345일 전] 나: 1월 5일(329일 전) 신년회 장소 정했어", Proactive.dated("[345일 전] 나: 1월 5일 신년회 장소 정했어", NOW, SEOUL), "a line said a year ago");
        same("내년 3월 14일(104일 뒤) 학회 발표", Proactive.dated("내년 3월 14일 학회 발표", NOW, SEOUL), "내년 says which year");
        same("2025-12-05(360일 전) 송년회, 2026년 12월 5일(5일 뒤) 송년회", Proactive.dated("2025-12-05 송년회, 2026년 12월 5일 송년회", NOW, SEOUL), "a year written with it");
        String wedding = Proactive.remembered("12월 5일 사촌 결혼식", at(8, 20, 9, 0), NOW, SEOUL);
        same("[102일 전] 12월 5일 사촌 결혼식", wedding, "a memory with a date: led by when it was said");
        same("[102일 전] 12월 5일(5일 뒤) 사촌 결혼식", Proactive.dated(wedding, NOW, SEOUL), "…so its date is read from then");
        check(!Proactive.stale(card("사촌 결혼식 준비", "축의금과 옷을 챙겨요", "결혼식 준비물 알려 줘"), NOW, SEOUL, List.of(new Said("12월 5일 사촌 결혼식", at(8, 20, 9, 0), false))), "the wedding ahead is kept");
        check(Proactive.stale(card("신년회 장소 예약", "신년회 장소를 잡아요", "신년회 장소 찾아 줘"), NOW, SEOUL, List.of(new Said("1월 5일 신년회", on(2025, 12, 20), false))), "said last December about January: gone");
        check(!Proactive.stale(card("신년회 준비", "1월 5일 신년회 장소를 정해요", "신년회 장소 찾아 줘"), on(2026, 12, 20), SEOUL), "1월 5일 in late December is ahead");
        check(Proactive.stale(card("송년회 준비", "12월 30일 송년회 장소를 정해요", "송년회 장소 찾아 줘"), on(2027, 1, 5), SEOUL), "12월 30일 in early January is gone");
    }

    /** A card that names the 모임 by one word (통치모임) or by its place and kind (진주 모임) is about it too. */
    static void meetingByOneWord() {
        List<Said> note = List.of(new Said(NOTE, 0, false));
        check(Proactive.stale(card("통치모임 정산 어떻게 할까요?", "지난 모임 비용 정산을 아직 안 하셨다면 같이 정리해요", "통치모임 정산 도와줘"), NOW, SEOUL, note), "통치모임 alone");
        check(Proactive.stale(card("진주 모임 정산", "진주 모임 비용을 정리해요", "정산 도와줘"), NOW, SEOUL, note), "진주 모임");
        check(Proactive.stale(card("통치 모임 후기", "후기를 남겨요", "후기 써 줘"), NOW, SEOUL, note), "통치 모임");
        check(!Proactive.stale(card("독서 모임 책 고르기", "다음 책을 골라요", "책 추천해 줘"), NOW, SEOUL, note), "another kind of 모임");
    }

    /** A date beside a later plan (예약한 날), a weekly 모임 and the next one do not end the plan. */
    static void otherDatesKeepAPlan() {
        check(!Proactive.stale(card("제주 여행 준비물 체크", "다음 달 제주 여행 짐을 미리 챙겨요", "짐 목록 만들어 줘"), NOW, SEOUL,
            List.of(new Said("11월 20일에 12월 제주 여행 항공권 예약함", at(11, 20, 9, 0), false))), "booked on the 20th for December");
        check(!Proactive.stale(card("테니스 동호회 모임 준비", "라켓과 물을 챙겨요", "준비물 알려 줘"), at(11, 28, 9, 0), SEOUL,
            List.of(new Said("매주 토요일 테니스 동호회 모임에 나간다", at(10, 1, 9, 0), false))), "every Saturday");
        check(!Proactive.stale(card("진주 테니스 모임 준비", "라켓을 챙겨요", "준비물 알려 줘"), at(11, 28, 9, 0), SEOUL,
            List.of(new Said("토요일마다 진주 테니스 모임에 나간다", at(10, 1, 9, 0), false))), "토요일마다");
        check(!Proactive.stale(card("진주 통치모임 준비", "모임 장소를 정해요", "장소 찾아 줘"), NOW, SEOUL,
            List.of(new Said(NOTE, 0, false), new Said("진주 통치모임은 매달 둘째 주 토요일 정기 모임", at(10, 1, 9, 0), false))), "정기 모임");
        check(Proactive.stale(card("진주 통치모임 준비", "모임 장소를 정해요", "장소 찾아 줘"), NOW, SEOUL,
            List.of(new Said(NOTE, 0, false), new Said("매일 아침 진주 통치모임 일정을 알려 드릴게요", at(11, 2, 9, 0), false))), "an answer's 매일 keeps nothing on");
        check(!Proactive.stale(card("진주 통치모임 12월 장소 정하기", "다음 모임 장소를 골라요", "장소 찾아 줘"), NOW, SEOUL,
            List.of(new Said(NOTE + "\n- 12월 통치모임 장소 미정", 0, false))), "the next 모임 in December");
    }

    /** A range across months (11/28~12/2) ends on 12/2: the trip is under way on the 30th. */
    static void rangesAcrossMonths() {
        String trip = "- 제주 여행(11/28~12/2) 렌터카·숙소 확인";
        same("- 제주 여행(11/28~12/2(2일 뒤)) 렌터카·숙소 확인", Proactive.dated(trip, NOW, SEOUL), "dated by its end");
        Card car = card("제주 여행 렌터카 반납 준비", "렌터카 반납 시간과 장소를 확인해요", "렌터카 반납 장소 알려 줘");
        check(!Proactive.stale(car, NOW, SEOUL, List.of(new Said(trip, 0, false))), "during the trip");
        check(Proactive.stale(car, at(12, 6, 9, 0), SEOUL, List.of(new Said(trip, 0, false))), "…not after it");
        check(!Proactive.stale(card("제주 여행 일정 확인", "11월 28일~12월 2일 제주 여행", "일정 정리해 줘"), NOW, SEOUL), "its own range");
        check(!Proactive.stale(card("여행 일정 확인", "12/28~1/3 여행", "일정 정리해 줘"), on(2027, 1, 2), SEOUL), "over the new year");
    }

    /** The user saying it is over (끝났어, 그만 물어봐) is not them bringing it up again. */
    static void sayingItIsOver() {
        Card settle = card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘");
        long evening = at(11, 29, 20, 0);
        check(Proactive.stale(settle, NOW, SEOUL, List.of(new Said(NOTE, 0, false), new Said("진주 통치모임은 이미 끝났어, 그만 물어봐", evening, true))), "끝났어");
        check(!Proactive.stale(settle, NOW, SEOUL, List.of(new Said(NOTE, 0, false), new Said("진주 통치모임 정산은 아직 안 끝났어", evening, true))), "아직 안 끝났어");
    }

    /** The note keeps none of the marks, an old mark is replaced, and the marks are counted in the material's limit (it came to 20,622 of 14,000). */
    static void marksNotKept() {
        same("## 진행 중인 일\n- 회사 송년회 12/5 장소 예약\n- 진주 모임 다음 주", Proactive.profile("## 진행 중인 일\n- 회사 송년회 12/5(5일 뒤) 장소 예약\n- [16일 전] 진주 모임 다음 주"), "the note without marks");
        same("12/5(2일 전) 송년회", Proactive.dated("12/5(5일 뒤) 송년회", at(12, 7, 9, 0), SEOUL), "a mark replaced");
        same("진주 통치모임(11/14~15) 정산", Proactive.profile("진주 통치모임(11/14~15(16일 전)(15일 전)) 정산"), "marks piled up go together");
        check(Proactive.PROFILE.contains("never as 내일, 다음 주") && Proactive.PROFILE.contains("(5일 뒤)"), "the note's prompt asks for dates, without marks");
        StringBuilder chat = new StringBuilder();
        for (int i = 0; i < 400; i++) chat.append("[3일 전] 답: SOXL 11/27 종가, 12/3 실적, 12/10 FOMC\n");
        String brief = Proactive.briefInput(NOW, SEOUL, NOTE, "", chat.toString(), List.of(), List.of(), new JSONArray(), "");
        check(brief.length() <= Proactive.MATERIAL_LIMIT, "brief " + brief.length());
        check(brief.contains("12/10(10일 뒤) FOMC") && brief.contains("진주 통치모임(11/14~15(15일 전))"), "brief dated:\n" + brief.substring(0, 400));
        String profile = Proactive.profileInput(NOW, SEOUL, NOTE, false, "", List.of(), chat.toString(), List.of(), List.of());
        check(profile.length() <= Proactive.MATERIAL_LIMIT, "profile " + profile.length());
    }

    /**
     * A memory's dates are read from when they came into it: an update that brought 12월 5일 into "회사 송년회 준비 담당은 나"
     * written in May read the party as last December's (360일 전) and dropped its card; one that kept 다음 주 토요일 stays.
     */
    static void memoryDatesFromWhenTheyCame() {
        long may = at(5, 1, 9, 0), added = at(11, 25, 9, 0), twelfth = at(11, 12, 20, 0);
        JSONArray list = new JSONArray();
        JSONObject party = Memory.add(list, Memory.ABOUT, "회사 송년회 준비 담당은 나", null, may);
        check(Memory.edit(list, party.optString("id"), "회사 송년회 12월 5일, 준비 담당은 나", added), "edited");
        same(added, Memory.toldAt(party), "the date came in on the 25th");
        String line = Proactive.dated(Proactive.remembered(party.optString("text"), Memory.toldAt(party), NOW, SEOUL), NOW, SEOUL);
        check(line.contains("12월 5일(5일 뒤)"), "the material: " + line);
        Card book = card("송년회 장소 예약", "회사 송년회 장소를 미리 잡아요", "송년회 장소 찾아 줘");
        check(!Proactive.stale(book, NOW, SEOUL, List.of(new Said(party.optString("text"), Memory.toldAt(party), false))), "the party five days on is kept");
        // Changed the same date again in other words: when stays.
        check(Memory.edit(list, party.optString("id"), "회사 송년회 12/5, 준비 담당은 나와 민수", at(11, 28, 9, 0)), "edited again");
        same(added, Memory.toldAt(party), "12/5 is the 12월 5일 already there");
        // A date added beside a 다음 주 토요일 kept: the 다음 주 토요일 still counts from the 12th.
        JSONArray other = new JSONArray();
        JSONObject meeting = Memory.add(other, Memory.ABOUT, "다음 주 토요일 진주 통치모임", null, twelfth);
        check(Memory.edit(other, meeting.optString("id"), "다음 주 토요일 진주 통치모임, 12/13 송년회도", added), "edited");
        same(twelfth, Memory.toldAt(meeting), "다음 주 토요일 kept: said on the 12th");
        // Kept before toldAt was: a date from its last change (where it may have come in), 다음 주 … from when it was written.
        same(added, Memory.toldAt(Jsons.obj("text", "회사 송년회 12월 5일, 준비 담당은 나", "createdAt", may, "updatedAt", added)), "an older note with a date");
        same(may, Memory.toldAt(Jsons.obj("text", "다음 주 토요일 진주 통치모임, 회비 3만 원", "createdAt", may, "updatedAt", added)), "an older note with 다음 주");
    }

    /**
     * A plan saved months ahead is still ahead: "12월 5일 사촌 결혼식" saved in May read as the year nearest May, last December
     * (360일 전), and the wedding five days on was dropped. What happened (재밌었어, 사진 정리) is read as before, the year nearest.
     */
    static void plansSavedMonthsAhead() {
        long may = at(5, 20, 9, 0);
        same("[194일 전] 12월 5일(5일 뒤) 사촌 결혼식", Proactive.dated(Proactive.remembered("12월 5일 사촌 결혼식", may, NOW, SEOUL), NOW, SEOUL), "saved in May");
        check(!Proactive.stale(card("사촌 결혼식 준비", "축의금과 옷을 챙겨요", "결혼식 준비물 알려 줘"), NOW, SEOUL, List.of(new Said("12월 5일 사촌 결혼식", may, false))), "the wedding five days on is kept");
        same("[어제] 나: 3월 14일(104일 뒤) 학회 발표 준비해야 해", Proactive.dated("[어제] 나: 3월 14일 학회 발표 준비해야 해", NOW, SEOUL), "a plan said yesterday");
        // What happened is read as before, the year nearest the day said: not pushed a year ahead with the plans.
        same("[어제] 나: 7월 3일(150일 전) 워크숍 재밌었어", Proactive.dated("[어제] 나: 7월 3일 워크숍 재밌었어", NOW, SEOUL), "the past said yesterday");
        same("[어제] 나: 7월 3일(150일 전) 워크숍 사진 정리해 줘", Proactive.dated("[어제] 나: 7월 3일 워크숍 사진 정리해 줘", NOW, SEOUL), "a follow-up said yesterday");
        same("[어제] 나: 3월 14일(104일 뒤) 학회 발표가 잡혔어", Proactive.dated("[어제] 나: 3월 14일 학회 발표가 잡혔어", NOW, SEOUL), "the past of getting a day ahead");
        same("[10일 전] 나: 12/5(5일 뒤) 결혼식 청첩장 받았어", Proactive.dated("[10일 전] 나: 12/5 결혼식 청첩장 받았어", NOW, SEOUL), "the past of what is ahead");
    }

    /**
     * One date is read alike in the chat, the card and the note: the chat said yesterday's "학회 발표가 3월 14일" was 104일 뒤,
     * but the card made from it and the note read it as this March's (261일 전) and went. The note keeps the year the material
     * gave it (2027/3/14), so it holds once the chat line is gone; and today's list shown again later keeps the card.
     */
    static void oneDateReadAlike() {
        long yesterday = at(11, 29, 20, 0);
        String said = "내 학회 발표가 3월 14일이야, 준비 계획 세워 줘";
        List<Said> chat = List.of(new Said(NOTE, 0, false), new Said(said, yesterday, true));
        Card talk = card("3월 14일 학회 발표 준비", "발표 슬라이드 뼈대를 잡아요", "발표 준비 계획 세워 줘");
        check(!Proactive.stale(talk, NOW, SEOUL, chat), "the card's 3월 14일 is the chat's");
        check(!Proactive.stale(card("4월 3일 일본 여행 항공권 예약", "항공권 값을 알아봐요", "항공권 찾아 줘"), NOW, SEOUL, List.of(new Said("4월 3일에 일본 여행 가", yesterday, true))), "4월 3일 is the chat's");
        check(Proactive.stale(card("3월 14일 결혼식 준비", "", ""), NOW, SEOUL, List.of(new Said(NOTE, 0, false))), "nothing dates it: this March, as before");
        String brief = Proactive.briefInput(NOW, SEOUL, "## 진행 중인 일\n- 학회 발표(3/14) 준비", "", "[어제] 나: " + said, List.of(), List.of(), new JSONArray(), "");
        check(brief.contains("학회 발표(3/14(104일 뒤)) 준비") && brief.contains("3월 14일(104일 뒤)이야"), "the morning's material, alike:\n" + brief);
        String input = Proactive.profileInput(NOW, SEOUL, "", false, "", List.of(), "[어제] 나: " + said, List.of(), List.of());
        check(input.contains("3월 14일(104일 뒤)"), "the note's material:\n" + input);
        String kept = Proactive.profile("## 진행 중인 일\n- 학회 발표(3/14) 준비\n- 진주 통치모임(11/14~15) 정산", input, NOW, SEOUL);
        same("## 진행 중인 일\n- 학회 발표(2027/3/14) 준비\n- 진주 통치모임(11/14~15) 정산", kept, "the note keeps the year the material gave it, and only that");
        check(Proactive.dated(kept, NOW, SEOUL).contains("2027/3/14(104일 뒤)"), Proactive.dated(kept, NOW, SEOUL));
        check(!Proactive.stale(card("학회 발표 슬라이드", "발표 슬라이드를 다듬어요", "슬라이드 봐 줘"), NOW, SEOUL, List.of(new Said(kept, 0, false))), "the note alone, the chat gone");
        String again = Proactive.profileInput(NOW, SEOUL, kept, false, "", List.of(), "", List.of(), List.of());
        same("- 학회 발표(2027/3/14) 슬라이드", Proactive.profile("- 학회 발표(3/14) 슬라이드", again, NOW, SEOUL), "the model left the year out: the note before it had it");
        same("- 학회 발표(2027년 3월 14일) 준비", Proactive.profile("- 학회 발표(3월 14일) 준비", input, NOW, SEOUL), "written as the note writes it");
        same("- 학회 발표(3/14) 준비", Proactive.profile("- 학회 발표(3/14) 준비", Proactive.profileInput(NOW, SEOUL, "", false, "", List.of(), "", List.of(), List.of()), NOW, SEOUL), "nothing dated it: as written");
        // Today's list shown again later that day: only a time today gone takes a card off, not its own dates read anew.
        check(!Proactive.passed(talk, NOW, SEOUL), "the talk card shown again");
        Card ready = card("진주 모임 준비", "오늘 오후 3시 모임 전에 장소를 다시 확인해요", "모임 장소 확인해 줘");
        check(!Proactive.passed(ready, at(11, 30, 14, 0), SEOUL) && Proactive.passed(ready, at(11, 30, 16, 0), SEOUL), "today's 3 pm");
        check(!Proactive.passed(card("회의 내용 정리", "오후 3시 회의 내용을 정리해요", "회의록 정리해 줘"), at(11, 30, 16, 0), SEOUL), "a follow-up of it");
    }

    /**
     * Another 모임 in the same place is another 모임: the note's 진주 통치모임 two weeks gone took the 진주 동창 모임 and the 진주
     * 독서 모임 cards with it (진주 and 모임 were its two words), and the user's 동창 모임 yesterday kept the 통치모임 on.
     */
    static void anotherMeetingInTheSamePlace() {
        List<Said> note = List.of(new Said(NOTE, 0, false));
        List<Said> asked = List.of(new Said(NOTE, 0, false), new Said("진주 동창 모임 장소 좀 찾아 줘", at(11, 27, 20, 0), true));
        check(!Proactive.stale(card("진주 동창 모임 장소 고르기", "지난번에 찾던 동창 모임 장소를 골라요", "동창 모임 장소 골라 줘"), NOW, SEOUL, asked), "진주 동창 모임");
        check(!Proactive.stale(card("진주 독서 모임 책 고르기", "다음 책을 골라요", "책 추천해 줘"), NOW, SEOUL, note), "진주 독서 모임");
        check(!Proactive.stale(card("진주 동창모임 회비", "동창모임 회비를 걷어요", "회비 걷어 줘"), NOW, SEOUL, note), "진주 동창모임");
        Card settle = card("진주 통치모임 정산", "모임 비용 정산을 어떻게 할지 정해 볼까요?", "통치모임 정산 도와줘");
        check(Proactive.stale(settle, NOW, SEOUL, List.of(new Said(NOTE, 0, false), new Said("진주 동창 모임 장소 좀 찾아 줘", at(11, 29, 20, 0), true))), "the user's 동창 모임 yesterday is not the 통치모임");
        check(Proactive.stale(card("지난 진주 모임 정산", "지난 모임 회비를 나눠요", "정산 도와줘"), NOW, SEOUL, note), "지난 모임 is the 통치모임");
        check(Proactive.stale(card("통치 모임 사진 정리", "진주 모임 사진을 모아요", "사진 정리해 줘"), NOW, SEOUL, note), "통치 모임");
        check(Proactive.stale(card("진주 모임 회비 정산", "지난번 모임 회비를 나눠요", "정산 도와줘"), NOW, SEOUL, note), "지난번 모임 is the 통치모임");
        check(!Proactive.stale(card("진주 이웃 모임 장소", "이웃 모임 장소를 정해요", "장소 찾아 줘"), NOW, SEOUL, note), "진주 이웃 모임 is another");
    }

    /** No distance stays in the note, after a date or not (회사 송년회(5일 뒤) stood frozen every morning); a bracket of the user's own does. */
    static void strayMarksNotKept() {
        same("- 회사 송년회 장소 예약\n- 진주 통치모임 정산", Proactive.profile("- 회사 송년회(5일 뒤) 장소 예약\n- 진주 통치모임(15일 전) 정산"), "stray distances");
        same("점심(오늘) 메뉴, 다음 주 토요일(11/21) 모임", Proactive.profile("점심(오늘) 메뉴, 다음 주 토요일(11/21(9일 전)) 모임"), "the user's own, and the day 다음 주 meant");
    }
}
