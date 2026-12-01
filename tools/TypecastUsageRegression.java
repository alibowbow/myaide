package dev.jun.gyeot.core;

import java.time.LocalDate;

/**
 * 타입캐스트's month as Typecast counts it (core/TypecastUsage; 준, with its dashboard "월 정기 크레딧: 4,179 크레딧 사용 / 15,000
 * 크레딧 기본 제공": "타입캐스트는 26일 기준으로 카운팅해야지"). The app showed only what it had counted on this phone since the 26th;
 * now Typecast's own number (GET /v1/users/me/subscription) is shown and checked, with what the app sent after asking added,
 * from one 26th to the next; the phone's own count only until Typecast answers in this month, and the row says whose number
 * it is and since when. Run by tools/build.py.
 */
final class TypecastUsageRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    /** Typecast's answer as its API reference shows it (typecast.ai/docs/api-reference/subscription/get-subscription), with 준's numbers. */
    static final String DASHBOARD = "{\"plan\":\"free\",\"limits\":{\"concurrency_limit\":2,\"custom_voice_slot\":0},"
        + "\"credits\":{\"plan_credits\":15000,\"used_credits\":4179},\"professional_clone_generations\":{\"plan_generations\":0,\"used_generations\":0}}";
    static final LocalDate NOV30 = LocalDate.of(2026, 11, 30);
    static final long NOW = 1_796_000_000_000L;

    public static void main(String[] args) {
        typecastsNumber();
        sentAfterAsking();
        sentJustBefore();
        fromThe26th();
        ownCountUntilItAnswers();
        theRow();
        since();
        asking();
        costs();
        answers();
        System.out.println("Typecast usage regression checks passed: " + checked);
    }

    /** The dashboard's number, not the phone's: the phone had counted 321 since it began counting. */
    static void typecastsNumber() {
        TypecastUsage.Reading r = TypecastUsage.parse(DASHBOARD, NOW, NOV30, 321);
        same(4179, r.used(), "used_credits"); same(15000, r.plan(), "plan_credits"); same("free", r.tier(), "the plan");
        same("2026-11-26", r.cycle(), "the month it belongs to begins on the 26th");
        TypecastUsage.Shown s = TypecastUsage.shown(r, 321, NOV30);
        same(4179, s.used(), "Typecast's number, not the 321 the phone counted");
        same(15000, s.limit(), "of the plan's credits");
        check(s.typecasts(), "Typecast's own number");
        same("4,179 / 15,000 크레딧", TypecastUsage.amount(s), "the row's amount, as the dashboard says it");
        check(s.fits(15000 - 4179), "what is left still fits");
        check(!s.fits(15000 - 4179 + 1), "one more than is left does not: checked against Typecast's number (BuddyVoice before each sentence)");
        // A bigger plan: its own credits, not the free 15,000.
        TypecastUsage.Shown lite = TypecastUsage.shown(TypecastUsage.parse("{\"plan\":\"lite\",\"credits\":{\"plan_credits\":200000,\"used_credits\":157300}}", NOW, NOV30, 0), 0, NOV30);
        same(200000, lite.limit(), "the plan's credits"); check(lite.fits(40000), "a paid plan's credits");
        // Kept and read back as it was.
        same(r, TypecastUsage.Reading.of(r.json().toString()), "kept on the phone and read back");
        check(TypecastUsage.Reading.of("") == null && TypecastUsage.Reading.of("{oops") == null && TypecastUsage.Reading.of("{\"used\":3}") == null, "nothing kept: no reading");
    }

    /** What the app sent after asking is added until Typecast is asked again. */
    static void sentAfterAsking() {
        TypecastUsage.Reading r = TypecastUsage.parse(DASHBOARD, NOW, NOV30, 321);
        TypecastUsage.Shown s = TypecastUsage.shown(r, 321 + 120, NOV30);
        same(4299, s.used(), "Typecast's number plus the 120 sent after it");
        same(120, s.sent(), "what was added");
        check(TypecastUsage.detail(s, NOV30, NOW + 3 * 60_000, false, "", 0, LocalDate.of(2026, 11, 26)).contains("타입캐스트에서 3분 전 확인 + 이 폰 120"), "the row says what was added since when");
        // Asked again: its new number, nothing added twice.
        TypecastUsage.Reading again = TypecastUsage.parse(DASHBOARD.replace("4179", "4299"), NOW + 200_000, NOV30, 441);
        same(4299, TypecastUsage.shown(again, 441, NOV30).used(), "the new number alone");
        // A lower number (Typecast filled it again earlier than the app thought): Typecast's, as it says.
        TypecastUsage.Reading reset = TypecastUsage.parse(DASHBOARD.replace("4179", "35"), NOW + 400_000, NOV30, 441);
        same(35, TypecastUsage.shown(reset, 441, NOV30).used(), "always the latest answer");
    }

    /**
     * A sentence sent just before asking (the page opened right after 퍼레 spoke) may not be in Typecast's answer yet (its
     * dashboard takes 1–2 minutes): it stays added until the ask after it has settled, so it is never lost.
     */
    static void sentJustBefore() {
        java.util.List<long[]> sends = java.util.List.of(new long[]{NOW - 10 * 60_000, 500}, new long[]{NOW - 30_000, 40}, new long[]{NOW - 5_000, 25});
        same(65, TypecastUsage.unsettled(sends, NOW), "the two sentences of the last minutes, not the one ten minutes ago");
        same(0, TypecastUsage.unsettled(sends, NOW + TypecastUsage.SETTLE_MS), "settled once Typecast has had time to count them");
        same(0, TypecastUsage.unsettled(java.util.List.of(), NOW), "nothing sent");
        // The phone counted 386 (321 before, 65 just now); Typecast answered 4,179 without the last 65.
        TypecastUsage.Reading r = TypecastUsage.parse(DASHBOARD, NOW, NOV30, 386 - TypecastUsage.unsettled(sends, NOW));
        TypecastUsage.Shown s = TypecastUsage.shown(r, 386, NOV30);
        same(4179 + 65, s.used(), "the 65 Typecast may not have counted yet stay added");
        // The ask after it has settled: Typecast's number has them, nothing is added twice.
        TypecastUsage.Reading settled = TypecastUsage.parse(DASHBOARD.replace("4179", "4244"), NOW + TypecastUsage.SETTLE_MS, NOV30, 386 - TypecastUsage.unsettled(sends, NOW + TypecastUsage.SETTLE_MS));
        same(4244, TypecastUsage.shown(settled, 386, NOV30).used(), "Typecast's number alone once settled");
    }

    /** The month runs from the 26th: an answer from before it is not this month's number, but its plan still is. */
    static void fromThe26th() {
        LocalDate nov25 = LocalDate.of(2026, 11, 25), nov26 = LocalDate.of(2026, 11, 26), dec25 = LocalDate.of(2026, 12, 25), dec26 = LocalDate.of(2026, 12, 26);
        TypecastUsage.Reading before = TypecastUsage.parse(DASHBOARD.replace("4179", "14800"), NOW, nov25, 900);
        same("2026-10-26", before.cycle(), "the 25th belongs to the month that began on October 26th");
        TypecastUsage.Shown filled = TypecastUsage.shown(before, 0, nov26);
        check(!filled.typecasts(), "on the 26th the old answer is last month's");
        same(0, filled.used(), "filled again: nothing counted yet");
        check(filled.fits(500), "and 퍼레 speaks in its voice again, not stopped for a month by last month's 14,800");
        TypecastUsage.Reading r = TypecastUsage.parse(DASHBOARD, NOW, nov26, 0);
        check(TypecastUsage.shown(r, 0, dec25).typecasts(), "an answer of November 26th holds until December 25th");
        check(!TypecastUsage.shown(r, 0, dec26).typecasts(), "and not on December 26th");
        same(200000, TypecastUsage.shown(TypecastUsage.parse("{\"plan\":\"lite\",\"credits\":{\"plan_credits\":200000,\"used_credits\":9}}", NOW, nov25, 0), 0, nov26).limit(), "a plan is a plan in the next month too");
    }

    /** No answer in this month (no network, a refused key): the phone's own count, said to be the phone's. */
    static void ownCountUntilItAnswers() {
        TypecastUsage.Shown s = TypecastUsage.shown(null, 1234, NOV30);
        check(!s.typecasts(), "the phone's own count");
        same(1234, s.used(), "what it counted"); same(TypecastUsage.FREE, s.limit(), "the free plan's 15,000 until Typecast says");
        String line = TypecastUsage.detail(s, NOV30, NOW, false, "키를 받지 않았어요(HTTP 401)", NOW - 120_000, LocalDate.of(2026, 11, 26));
        check(line.contains("이 폰에서 센 값(11월 26일부터)"), "whose number and since when: " + line);
        check(line.contains("타입캐스트 확인 못 함: 키를 받지 않았어요(HTTP 401) 2분 전"), "why Typecast's is not shown, and when it was asked: " + line);
        check(TypecastUsage.detail(s, NOV30, NOW, true, "", 0, LocalDate.of(2026, 11, 26)).contains("타입캐스트에 묻는 중"), "while it is being asked");
    }

    /** The row: "4,179 / 15,000 크레딧", and "12월 26일 갱신(26일 뒤) · 타입캐스트에서 방금 확인". */
    static void theRow() {
        TypecastUsage.Shown s = TypecastUsage.shown(TypecastUsage.parse(DASHBOARD, NOW, NOV30, 0), 0, NOV30);
        same("12월 26일 갱신(26일 뒤) · 타입캐스트에서 방금 확인", TypecastUsage.detail(s, NOV30, NOW + 20_000, false, "", 0, LocalDate.of(2026, 11, 26)), "renews on the 26th, Typecast's, just asked");
        String later = TypecastUsage.detail(s, NOV30, NOW + 10 * 60_000, false, "요청이 많다고 해요(HTTP 429)", NOW + 9 * 60_000, LocalDate.of(2026, 11, 26));
        check(later.contains("타입캐스트에서 10분 전 확인") && later.contains("다시 묻지 못함: 요청이 많다고 해요(HTTP 429)"), "an older answer says why it is not newer: " + later);
        TypecastUsage.Shown full = TypecastUsage.shown(TypecastUsage.parse(DASHBOARD.replace("4179", "15000"), NOW, NOV30, 0), 0, NOV30);
        check(full.full() && TypecastUsage.detail(full, NOV30, NOW, false, "", 0, LocalDate.of(2026, 11, 26)).startsWith("다 썼어요 · 12월 26일 갱신"), "all used");
        check(TypecastUsage.detail(s, LocalDate.of(2026, 12, 25), NOW, false, "", 0, LocalDate.of(2026, 11, 26)).startsWith("12월 26일 갱신(내일)"), "the day before");
        same("방금", TypecastUsage.ago(NOW, NOW + 59_000), "under a minute");
        same("2시간 전", TypecastUsage.ago(NOW, NOW + 2 * 3_600_000 + 5), "hours");
    }

    /**
     * Since when the phone's own count runs (검토: the row said "이 폰에서 센 값(11월 26일부터)" on 준's phone, whose count began
     * with the update on November 29th: the calendar-month count was dropped on the 26th).
     */
    static void since() {
        LocalDate nov26 = LocalDate.of(2026, 11, 26), nov29 = LocalDate.of(2026, 11, 29), dec10 = LocalDate.of(2026, 12, 10), dec26 = LocalDate.of(2026, 12, 26), dec28 = LocalDate.of(2026, 12, 28);
        same(null, TypecastUsage.since("2026-11-26", "", "2026-11-30", NOV30), "준's phone: begun by an earlier version, not known");
        same(nov29, TypecastUsage.since("2026-11-26", "2026-11-29", "2026-11-29", NOV30), "kept with the day it began");
        same(nov26, TypecastUsage.since("2026-11-26", "2026-11-26", "2026-10-02", NOV30), "a phone counting since before the 26th: from the 26th");
        same(nov26, TypecastUsage.since("", "", "2026-10-02", NOV30), "nothing sent yet this month, counting all along: 0 since the 26th");
        same(NOV30, TypecastUsage.since("", "", "2026-11-30", NOV30), "a new phone: since today");
        same(NOV30, TypecastUsage.since("2026-10-26", "2026-10-26", "2026-11-30", NOV30), "last month's count kept, counting begun today");
        same(dec26, TypecastUsage.since("2026-11-26", "", "2026-11-30", dec28), "the next month begins with the 26th: counted all of it");
        same(dec10.withDayOfMonth(1), TypecastUsage.since("2026-12", "", "2026-12-05", dec10), "a count kept by the calendar month runs from its 1st");
        same(NOV30, TypecastUsage.since("", "", "", NOV30), "no mark: since today");
        same(nov26, TypecastUsage.since("2026-11-26", "2026-11-02", "", NOV30), "never before the 26th");
        TypecastUsage.Shown own = TypecastUsage.shown(null, 321, NOV30);
        String unknown = TypecastUsage.detail(own, NOV30, NOW, false, "연결하지 못했어요", NOW, null);
        check(!unknown.contains("26일부터") && unknown.contains("이 폰에서 센 값(빠진 날이 있을 수 있음)"), "not said to run from the 26th: " + unknown);
        check(TypecastUsage.detail(own, NOV30, NOW, false, "", 0, nov29).contains("이 폰에서 센 값(11월 29일부터)"), "since the day it began");
        // 설정's list says whose number it is.
        same("321 / 15,000 크레딧 · 이 폰에서 센 값", TypecastUsage.brief(own, NOW), "the phone's count, said so");
        TypecastUsage.Reading r = TypecastUsage.parse(DASHBOARD, NOW, NOV30, 321);
        same("4,179 / 15,000 크레딧 · 타입캐스트 3분 전", TypecastUsage.brief(TypecastUsage.shown(r, 321, NOV30), NOW + 3 * 60_000), "Typecast's, and how old");
        same("4,299 / 15,000 크레딧 · 타입캐스트 방금 + 이 폰 120", TypecastUsage.brief(TypecastUsage.shown(r, 441, NOV30), NOW), "and what the phone added");
    }

    /** Typecast is asked at most once a minute; after speaking, once its dashboard has counted the last sentence. */
    static void asking() {
        check(TypecastUsage.due(0, NOW, false), "never asked: now");
        check(!TypecastUsage.due(NOW, NOW + 59_000, false), "not twice in a minute");
        check(TypecastUsage.due(NOW, NOW + 60_000, false), "a minute later");
        check(TypecastUsage.due(NOW, NOW + 1, true), "준 asked");
        long T = NOW, settle = TypecastUsage.SETTLE_MS, minute = TypecastUsage.EVERY_MS;
        same(T + settle, TypecastUsage.settleAt(T, 0, 0, 0), "after the last sentence, once Typecast has counted it (1–2 minutes)");
        same(T + settle, TypecastUsage.settleAt(T, T - 10_000, T - 10_000, 0), "a minute after the last ask is sooner");
        same(T + 200_000 + minute, TypecastUsage.settleAt(T, 0, T + 200_000, 0), "never within a minute of the last ask");
        same(-1L, TypecastUsage.settleAt(0, 0, 0, 0), "nothing sent: nothing to settle");
        // 검토: 사용량 opened 90.5 s after the last sentence; the ask planned for T + 150 s came 59.5 s after it. It is planned
        // again for when it may ask, not dropped: the sentences Typecast had not counted then would stay added twice.
        same(T + 150_500, TypecastUsage.settleAt(T, T + 90_500, T + 90_500, 0), "the ask after speaking stays planned after an early ask");
        same(-1L, TypecastUsage.settleAt(T, T + settle, T + settle, 0), "settled once Typecast answered SETTLE_MS after the last sentence");
        same(-1L, TypecastUsage.settleAt(T, T + 400_000, T + 400_000, 0), "and later");
        // An ask that failed (no network, 429) is tried again, a while longer each time, up to 32 minutes apart.
        same(T + settle + minute, TypecastUsage.settleAt(T, 0, T + settle, 1), "a minute after one failure");
        same(T + settle + 2 * minute, TypecastUsage.settleAt(T, 0, T + settle, 2), "two after two");
        same(T + settle + 32 * minute, TypecastUsage.settleAt(T, 0, T + settle, 30), "never more than 32 minutes apart");
        same(T + settle + minute, TypecastUsage.settleAt(T, T - 600_000, T + settle, 1), "an answer from before the last sentence does not settle it");
        check(TypecastUsage.SETTLE_MS >= 120_000, "past the dashboard's 1–2 minutes");
    }

    /** One credit a character of the text sent (typecast.ai/pricing/api): spaces and marks are characters, an emoji is never sent. */
    static void costs() {
        same(13, TypecastUsage.credits("안녕! 오늘 날씨 좋다."), "letters, spaces and marks");
        same(0, TypecastUsage.credits(""), "nothing"); same(0, TypecastUsage.credits(null), "nothing");
        same(1, TypecastUsage.credits("😀"), "a character, not two halves");
    }

    /** What is not an answer is said, not shown as a number (and never the key). */
    static void answers() {
        for (String bad : new String[]{"", "<html>", "{\"plan\":\"free\"}", "{\"credits\":{\"plan_credits\":15000}}", "{\"credits\":{\"used_credits\":\"many\"}}", "{\"credits\":{\"used_credits\":-1,\"plan_credits\":15000}}"}) {
            try { TypecastUsage.parse(bad, NOW, NOV30, 0); throw new AssertionError("not an answer: " + bad); }
            catch (IllegalArgumentException said) { check(!said.getMessage().isBlank(), "says why"); }
        }
        same("키를 받지 않았어요(HTTP 401)", TypecastUsage.refused(401), "a refused key");
        same("요청이 많다고 해요(HTTP 429)", TypecastUsage.refused(429), "too many");
        same("타입캐스트 서버 오류(HTTP 503)", TypecastUsage.refused(503), "its server");
    }
}
