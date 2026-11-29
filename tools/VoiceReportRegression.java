package dev.jun.gyeot.core;

/**
 * Phone reports on the voice assistant say the result as soon as it is known (the drive: 네이버 지도 in front, YouTube
 * music playing, GPT-Live's voice). Every report there was held for the whole of GPT-Live's real-time speech (4 to 10 s of
 * silence), a state report ("한로로 노래를 재생 중이에요.") was taken for a step still to come and nudged into a second and
 * a third long report, and new words dropped a held report unheard. Now: a state is a result (settled); what becomes of the
 * hands' answer before GPT-Live says it is decided at once (NativePhoneReport.next); a progress line is never said, only the
 * checked result, in one sentence while driving (PhoneTools.spoken); a new hand-off closes the one it replaces with a word
 * (LiveDelegations.supersede), and a check the hands stepped past never leaves the report stuck (checkEnded). The
 * fixtures are the log's own lines. Run by tools/build.py.
 */
final class VoiceReportRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    public static void main(String[] args) {
        settledStates();
        decisions();
        phases();
        shortWhileDriving();
        delegations();
        rules();
        System.out.println("Voice report regression checks passed: " + checked);
    }

    /** A state the job left is a result; a step still under way, or one announced, is not. */
    static void settledStates() {
        for (String state : new String[]{"한로로 노래를 재생 중이에요.", "네, 길안내 중이에요.", "유튜브에서 입춘을 재생하는 중이에요.", "지금 통화 중이에요.", "재생했어요. 즐겁게 들으세요!",
                "녹음 중입니다.", "YouTube에서 한로로 ‘입춘’ 재생 중이에요."})
            check(PhoneTools.settled(state), "a state report is a result: " + state);
        for (String step : new String[]{"검색 중이에요.", "첫 번째 곡을 틀게요.", "틀어 드릴게요.", "페이지를 불러오는 중입니다.", "유튜브를 여는 중이에요.", "지금 확인하는 중이에요.", "카톡 열게요"})
            check(!PhoneTools.settled(step), "a step under way or to come is no result: " + step);
        check(PhoneTools.settled("재생 중이에요. 다른 곡을 틀까요?"), "a question settles it");
    }

    /** What becomes of the hands' answer before GPT-Live says it: nothing of it is ever held as sound. */
    static void decisions() {
        NativePhoneReport.Phase idle = NativePhoneReport.Phase.IDLE, acting = NativePhoneReport.Phase.ACTING, checking = NativePhoneReport.Phase.CHECKING;
        same(NativePhoneReport.Next.SAY, NativePhoneReport.next(idle, 0, "지금은 두 시예요.", true), "no phone step before it: said as it is");
        same(NativePhoneReport.Next.SAY, NativePhoneReport.next(idle, 0, "검색할게요.", true), "a progress line with no phone step is no phone report");
        // 01:39:40: "유튜브에서 한로로를 찾아볼게요…" was held 7.7 s, played, nudged; then 7.5 s more. Now never said.
        same(NativePhoneReport.Next.NUDGE, NativePhoneReport.next(acting, 0, "유튜브에서 한로로 노래를 검색할게요.", true), "a progress line after phone steps is not said: the hands go on");
        same(NativePhoneReport.Next.NUDGE, NativePhoneReport.next(acting, 0, "", true), "nor is silence");
        same(NativePhoneReport.Next.SAY, NativePhoneReport.next(acting, 0, "유튜브에서 한로로 노래를 검색할게요.", false), "with no nudge left the line is said, once");
        same(NativePhoneReport.Next.CHECK, NativePhoneReport.next(acting, 0, "", false), "silence with no nudge left is checked, never dropped");
        same(NativePhoneReport.Next.CHECK, NativePhoneReport.next(acting, 0, "한로로 노래를 재생 중이에요.", true), "a state report is checked, not nudged on (01:40:09 was the third report)");
        same(NativePhoneReport.Next.CHECK, NativePhoneReport.next(acting, 0, "유튜브에서 한로로의 ‘입춘’을 틀었어요.", true), "a result is checked");
        same(NativePhoneReport.Next.WAIT, NativePhoneReport.next(acting, 1, "틀었어요.", true), "a step still out: its result brings the next answer");
        same(NativePhoneReport.Next.AFTER_CHECK, NativePhoneReport.next(checking, 0, "틀었어요.", true), "while a check runs: after it");
        same(NativePhoneReport.Next.SAY, NativePhoneReport.next(null, 0, "네", true), "no report at all");
    }

    /** The phases: a check the hands stepped past leaves the job working, never stuck checking. */
    static void phases() {
        NativePhoneReport r = new NativePhoneReport();
        r.acting(); check(r.holding(), "held after a step");
        long v = r.beginCheck();
        check(v >= 0 && r.current(v), "checking");
        same(-1L, r.beginCheck(), "one check at a time");
        r.acting();
        check(!r.current(v), "a step while it ran makes it stale");
        same(NativePhoneReport.Phase.CHECKING, r.phase(), "and no second check starts while the stale one runs");
        r.checkEnded(v);
        same(NativePhoneReport.Phase.ACTING, r.phase(), "once the stale check ends, the job is working again (it stayed CHECKING for ever before)");
        long again = r.beginCheck();
        check(again >= 0 && r.current(again), "and its next report is checked");
        r.checkEnded(again);
        same(NativePhoneReport.Phase.CHECKING, r.phase(), "a current check is not ended by checkEnded: finishing it does that");
        r.reset(); r.checkEnded(again);
        same(NativePhoneReport.Phase.IDLE, r.phase(), "after a reset nothing is held");
    }

    /** While driving: one sentence, with the question it ends on; what could not be done stays whole. */
    static void shortWhileDriving() {
        String report = "네. 유튜브에서 한로로의 ‘입춘’을 틀었어요. 지금 재생 중이고, 다음 곡도 이어서 나와요. 더 필요한 거 있으세요?";
        same(report, PhoneTools.spoken(report, false), "not driving: as it is");
        same("유튜브에서 한로로의 ‘입춘’을 틀었어요. 더 필요한 거 있으세요?", PhoneTools.spoken(report, true), "driving: the first sentence that says something, and the question");
        same("1.5초 뒤에 v2.0 영상을 틀었어요.", PhoneTools.spoken("1.5초 뒤에 v2.0 영상을 틀었어요. 화면에 제목이 보여요.", true), "decimal points are no sentence ends");
        String failed = "검색 결과를 찾지 못했어요. YouTube 검색창이 열리지 않아서 직접 검색해 주세요.";
        same(failed, PhoneTools.spoken(failed, true), "what could not be done, and what the user can do, stays whole");
        same("어떤 곡을 틀까요?", PhoneTools.spoken("어떤 곡을 틀까요?", true), "a question as it is");
        same("카톡을 보냈어요.", PhoneTools.spoken("카톡을 보냈어요.", true), "one sentence as it is");
        same("", PhoneTools.spoken(null, true), "nothing");
    }

    /** One request, one spoken result: an answer stays with its hand-off, and a new request closes what is still open. */
    static void delegations() {
        LiveDelegations d = new LiveDelegations();
        LiveDelegations.Open job = d.add("d1", "유튜브 들어가서 한로로 노래 틀어줘", "유튜브 들어가서 한로로 노래 틀어줘", false, "");
        d.called("c1");
        same(job, d.answering("유튜브에서 한로로를 검색할게요."), "the hands' progress line is the job's");
        check(d.isOpen(job), "and leaves it open: the hands go on");
        same(job, d.answering("입춘을 틀었어요."), "their next answer is the same job's");
        check(d.release(job), "released once the app said what to say");
        check(!d.release(job), "once");
        same(null, d.of("c1"), "its calls are done with it");
        // A lyric handed off while the hands work on a job: the mark is the lyric's, never the job's.
        job = d.add("d2", "한로로 입춘 틀어줘", "한로로 입춘 틀어줘", false, "");
        LiveDelegations.Open lyric = d.add("d3", "약을 빼니까", "약을 빼니까", true, "YouTube");
        same(lyric, d.answering(VoiceAddress.MARK), "the mark goes to the newest hand-off being checked");
        same(job, d.answering("입춘을 틀었어요."), "any other answer to the oldest");
        // A new request for the hands closes everything still open, oldest first.
        java.util.List<LiveDelegations.Open> closed = d.supersede();
        same(java.util.List.of(job, lyric), closed, "both closed for the new request");
        check(d.isEmpty() && !d.isOpen(job), "nothing left open");
        LiveDelegations.Open next = d.add("d4", "그만", "그만", false, "");
        same(next, d.answering("멈췄어요."), "the hands' next answer is the new request's");
    }

    /** What the voice and its hands are told. */
    static void rules() {
        // GPT-Live says the app's result as it is, never squeezed to one sentence: a schedule, a summary or messages read out
        // keep their items (the one sentence is the phone report's while driving: HANDS and PhoneTools.spoken).
        check(RealtimeVoice.LIVE_HANDS.contains("as it is") && !RealtimeVoice.LIVE_HANDS.contains("one short sentence"), "GPT-Live says the app's result as it is, whole");
        check(RealtimeVoice.LIVE_HANDS.contains("add no offers"), "with nothing of its own added");
        check(RealtimeVoice.HANDS.contains("one short sentence of the result"), "the hands answer after phone steps with one sentence");
        check(RealtimeVoice.LIVE_SUPERSEDED.contains("앞의 건 멈췄어요"), "a replaced request is said so in a word");
        check(PhoneTools.NOT_RUN_AGAIN.contains(PhoneTools.NOT_RUN_SAID), "the short refused line is one sentence the app can also say itself");
        check(PhoneTools.NUDGE.contains("한 문장"), "a nudged job ends in one sentence");
    }
}
