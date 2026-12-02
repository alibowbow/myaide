package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 업데이트 중 작업 (core/InFlight, core/UpdateHold; 준: "업데이트 중에 작업이 중단되지 않도록 해줘"). Installing a new version ends
 * the app's process: the app's own updater opened Android's installer while 연구실, 퍼레's phone jobs, a main-chat reply or a
 * recording ran (only some kinds were looked at, by name, with no ids and nothing kept), and the next process knew nothing
 * of what was cut (연구실's 자율 연구 stayed "running" and a new start reset its budget; 퍼레's jobs were silently gone).
 * Here: one thread-safe list the jobs report to; the hold, its time-out and '지금 설치'; marks that survive the process; the
 * plan after a cut that resumes only what carries its own state, never what sends or posts, each job once; and what 준 is
 * told. Run by tools/build.py; it does not compile on the code before it.
 */
final class UpdateSafeRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    private static final long NOW = 1_796_000_000_000L;
    private static InFlight.Job job(String id, InFlight.Kind kind, boolean resumable) { return new InFlight.Job(id, kind, "", "", resumable, NOW, id); }

    public static void main(String[] args) throws Exception {
        registry();
        threads();
        hold();
        lines();
        marks();
        plan();
        once();
        told();
        review();
        System.out.println("Update-safe regression checks passed: " + checked);
    }

    /** begin/step/end, and sync as the app reads what runs: one entry per job, its start kept, a step apart from a change. */
    static void registry() {
        InFlight.Registry r = new InFlight.Registry();
        check(r.begin(InFlight.Kind.LAB, "lab:p1", "자율 연구", true, NOW), "a new job is new");
        check(!r.begin(InFlight.Kind.LAB, "lab:p1", "자율 연구", true, NOW + 5), "the same job again is not");
        check(r.step("lab:p1", "문헌 조사 중"), "a new step");
        check(!r.step("lab:p1", "문헌 조사 중"), "the same step");
        same(1, r.count(), "one job");
        check(r.end("lab:p1"), "it ends"); check(!r.end("lab:p1"), "ended once");
        same(0, r.count(), "none left");

        InFlight.Registry s = new InFlight.Registry();
        same(InFlight.Change.SET, s.sync(List.of(new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, NOW, ""))), "a recording starts");
        same(InFlight.Change.NONE, s.sync(List.of(new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, NOW + 9_000, ""))), "seen again: nothing changed");
        same(NOW, s.list().get(0).started(), "it keeps when it started");
        same(InFlight.Change.STEP, s.sync(List.of(new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "2분", false, NOW, ""))), "only its step moved");
        same(InFlight.Change.SET, s.sync(List.of()), "it ended");
        s.sync(List.of(job("a", InFlight.Kind.PHONE, false), job("b", InFlight.Kind.PHONE, false), job("c", InFlight.Kind.LAB, true)));
        same(List.of("퍼레의 폰 조작", "연구실 연구"), s.names(), "kinds by name, each once");
        same(3, s.count(), "three jobs");
    }

    /** Jobs on many threads begin and end at once: none lost, none left. */
    static void threads() throws Exception {
        InFlight.Registry r = new InFlight.Registry();
        ExecutorService pool = Executors.newFixedThreadPool(8); CountDownLatch go = new CountDownLatch(1);
        List<java.util.concurrent.Future<?>> all = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            int lane = t;
            all.add(pool.submit(() -> {
                go.await();
                for (int i = 0; i < 500; i++) { String id = lane + ":" + i; r.begin(InFlight.Kind.TASK, id, "", false, NOW); r.step(id, "x" + i); if (i % 2 == 0) r.end(id); }
                return null;
            }));
        }
        go.countDown(); for (var f : all) f.get(30, TimeUnit.SECONDS); pool.shutdown();
        same(8 * 250, r.count(), "every odd job is still there, every even one ended");
    }

    /** The installer waits while work runs, goes when it ends, after LIMIT_MS, or when 준 asks. */
    static void hold() {
        same(UpdateHold.Move.WAIT, UpdateHold.decide(2, NOW, NOW + 60_000, false), "two jobs: it waits");
        same(UpdateHold.Move.WAIT, UpdateHold.decide(1, 0, NOW, false), "the wait begins");
        same(UpdateHold.Move.INSTALL, UpdateHold.decide(0, NOW, NOW + 1, false), "the last job ended: the installer");
        same(UpdateHold.Move.INSTALL, UpdateHold.decide(3, NOW, NOW + 5, true), "지금 설치");
        same(UpdateHold.Move.WAIT, UpdateHold.decide(1, NOW, NOW + UpdateHold.LIMIT_MS - 1, false), "just under two hours");
        same(UpdateHold.Move.INSTALL, UpdateHold.decide(1, NOW, NOW + UpdateHold.LIMIT_MS, false), "two hours: it goes anyway");
        same(2 * 60 * 60_000L, UpdateHold.LIMIT_MS, "the time-out is two hours");
    }

    /** The short line where the update is offered, and the one question before 지금 설치. */
    static void lines() {
        same("작업 2개가 끝나면 업데이트할게요", UpdateHold.line(2, List.of("연구실 연구", "녹음")), "two jobs");
        same("‘연구실 연구’가 끝나면 업데이트할게요", UpdateHold.line(1, List.of("연구실 연구")), "one job by its name");
        same("‘녹음’이 끝나면 업데이트할게요", UpdateHold.line(1, List.of("녹음")), "이 after a final consonant");
        same("작업 2개가 끝나면 업데이트할게요", UpdateHold.line(2, List.of("퍼레의 폰 조작")), "two jobs of one kind are counted");
        same("", UpdateHold.line(0, List.of()), "nothing runs: no line");
        String ask = UpdateHold.cuts(List.of("연구실 연구", "녹음"));
        check(ask.contains("연구실 연구, 녹음이 멈춰요"), "it names what stops: " + ask);
        check(ask.contains("이어서") && ask.contains("알려"), "and what comes of it: " + ask);
    }

    /** The marks round-trip; an unreadable or missing file is no marks. */
    static void marks() {
        List<InFlight.Job> jobs = List.of(new InFlight.Job("buddy:j1", InFlight.Kind.PHONE, "카톡 보내기", "3단계 · 입력", false, NOW, "{\"request\":\"엄마한테 카톡\"}"),
            new InFlight.Job("lab:p1:자율 연구", InFlight.Kind.LAB, "자율 연구", "문헌 조사", true, NOW, "p1"));
        InFlight.Marks m = InFlight.read(InFlight.marks(jobs, 706, NOW));
        same(706L, m.version(), "the version"); same(jobs, m.jobs(), "the jobs as written");
        same(InFlight.Marks.NONE, InFlight.read("{not json"), "unreadable");
        same(InFlight.Marks.NONE, InFlight.read(""), "missing");
        same(1, InFlight.read("{\"v\":1,\"jobs\":[{\"id\":\"x\",\"kind\":\"GONE\"},{\"id\":\"y\",\"kind\":\"TASK\"}]}").jobs().size(), "a kind this version does not know is skipped");
    }

    /** After a cut: what carries its own state goes on, what acts on the phone or a site never does, the rest is told. */
    static void plan() {
        InFlight.Job lab = job("lab:p1:자율 연구", InFlight.Kind.LAB, true), oneShot = job("lab:p2:토론", InFlight.Kind.LAB, false),
            agent = job("agent:news", InFlight.Kind.AGENT, true), phone = job("buddy:j1", InFlight.Kind.PHONE, true),
            web = job("buddy:j2", InFlight.Kind.WEB, true), answer = job("answer:7", InFlight.Kind.ANSWER, false),
            done = job("agent:old", InFlight.Kind.AGENT, true), room = job("work:r1", InFlight.Kind.WORK, true), stuck = job("work:r2", InFlight.Kind.WORK, true);
        InFlight.Marks marks = new InFlight.Marks(705, NOW, List.of(lab, oneShot, agent, phone, web, answer, done, room, stuck));
        InFlight.Plan p = InFlight.afterCut(marks, 706, Set.of(), j -> j == done ? InFlight.Fate.ENDED : j == stuck ? InFlight.Fate.STUCK : InFlight.Fate.GOES_ON);
        check(p.updated(), "the version changed: an update");
        same(List.of(lab, agent, room), p.resume(), "자율 연구, the agent and the room go on");
        same(List.of(oneShot, phone, web, answer, stuck), p.report(), "a one-shot, 퍼레's phone and web jobs (even marked resumable), a reply and a stuck room are told");
        check(!p.resume().contains(done) && !p.report().contains(done), "a job that finished after the last write: nothing");
        check(!phone.resumes() && !web.resumes(), "what sends or posts never goes on by itself");
        check(!InFlight.afterCut(new InFlight.Marks(706, NOW, List.of(lab)), 706, Set.of(), j -> InFlight.Fate.GOES_ON).updated(), "same version: a crash, not an update");
        check(!InFlight.afterCut(new InFlight.Marks(0, NOW, List.of(lab)), 706, Set.of(), j -> InFlight.Fate.GOES_ON).updated(), "no version known: not said to be an update");
        check(InFlight.afterCut(InFlight.Marks.NONE, 706, Set.of(), null).empty(), "no marks: nothing");
    }

    /** Idempotent: a job handled once (the broadcast and the start, two broadcasts) is not resumed or told again. */
    static void once() {
        InFlight.Job lab = job("lab:p1:자율 연구", InFlight.Kind.LAB, true), phone = job("buddy:j1", InFlight.Kind.PHONE, false);
        InFlight.Marks marks = new InFlight.Marks(705, NOW, List.of(lab, phone, lab));
        InFlight.Plan first = InFlight.afterCut(marks, 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        same(1, first.resume().size(), "a job written twice is resumed once");
        List<String> handled = InFlight.handled(List.of(), first, 64);
        same(List.of(lab.key(), phone.key()), handled, "both handled, as these runs");
        check(InFlight.afterCut(marks, 706, Set.copyOf(handled), j -> InFlight.Fate.GOES_ON).empty(), "the second time: nothing");
        List<String> many = new ArrayList<>(); for (int i = 0; i < 70; i++) many.add("id" + i);
        List<String> kept = InFlight.handled(many, first, 64);
        same(64, kept.size(), "the handled ids are bounded"); same(phone.key(), kept.get(63), "the newest kept last");
    }

    /** What the notice says: resumed after the update; cut, where, and what to do (never that it was done). */
    static void told() {
        InFlight.Job lab = new InFlight.Job("lab:p1:자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, NOW, "p1");
        same("업데이트 뒤 이어서 하고 있어요 · 연구실 연구", InFlight.title(lab, true, true), "a resumed job says it resumes after the update");
        check(InFlight.text(lab, true, true).contains("한도 그대로"), "its budget kept");
        InFlight.Job phone = new InFlight.Job("buddy:j1", InFlight.Kind.PHONE, "카톡 보내기", "3단계 · 받는 사람 고름", false, NOW, "{}");
        same("퍼레의 폰 조작이 업데이트로 멈췄어요", InFlight.title(phone, false, true), "what stopped and why");
        String t = InFlight.text(phone, false, true);
        check(t.contains("‘3단계 · 받는 사람 고름’에서 끊겼어요") && t.contains("카톡 보내기"), "what it was and where: " + t);
        check(t.contains("저절로 다시 하지 않았어요") && t.contains("다시 하기"), "not repeated by itself, '다시 하기' asks again: " + t);
        check(InFlight.Kind.PHONE.again && InFlight.Kind.WEB.again && !InFlight.Kind.VOICE_PHONE.again && !InFlight.Kind.ANSWER.again, "'다시 하기' only where the request is kept");
        same("녹음이 앱이 닫혀서 멈췄어요", InFlight.title(new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, NOW, ""), false, false), "a crash says the app closed");
        check(InFlight.text(new InFlight.Job("answer:7", InFlight.Kind.ANSWER, "", "", false, NOW, "7"), false, true).contains("이어서 답하기"), "a cut reply: 이어서 답하기");
        check(InFlight.title(new InFlight.Job("work:r", InFlight.Kind.WORK, "", "", true, NOW, "r"), true, true).contains("열면 이어서"), "a room goes on when the app opens");
    }

    /**
     * The review (checked against the first version of this change): runs were handled by kind ("recording", "lab:p1:자율
     * 연구" come back with every run), so the next update's cut of the same kind was neither told nor resumed; after a crash a
     * resumed run went on again at every start; 퍼레's web job asked again lost its site; a notice opened MainActivity where
     * the job is started elsewhere; a released update was opened later over work started since.
     */
    static void review() {
        // Two updates a week apart cut a recording and 자율 연구 on the same project each time: the second is told and resumed too.
        InFlight.Job rec1 = new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, NOW, ""),
            lab1 = new InFlight.Job("lab:p1:자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, NOW, "p1");
        InFlight.Plan first = InFlight.afterCut(new InFlight.Marks(705, NOW, List.of(rec1, lab1)), 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        List<String> done = InFlight.handled(List.of(), first, 64);
        long week = NOW + 7 * 86_400_000L;
        InFlight.Job rec2 = new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, week, ""),
            lab2 = new InFlight.Job("lab:p1:자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, week, "p1");
        InFlight.Plan second = InFlight.afterCut(new InFlight.Marks(706, week, List.of(rec2, lab2)), 707, Set.copyOf(done), j -> InFlight.Fate.GOES_ON);
        same(List.of(lab2), second.resume(), "the next update's 자율 연구 goes on again (a new run)");
        same(List.of(rec2), second.report(), "the next update's recording is told again (a new run)");
        check(InFlight.afterCut(new InFlight.Marks(706, week, List.of(rec2, lab2)), 707, Set.copyOf(InFlight.handled(done, second, 64)), j -> InFlight.Fate.GOES_ON).empty(), "and that run once");

        // A crash (the same version): a resumed run that brought the app down is not started again at every start.
        InFlight.Job agent = new InFlight.Job("agent:news", InFlight.Kind.AGENT, "", "", true, NOW, "news"),
            room = new InFlight.Job("work:r1", InFlight.Kind.WORK, "", "", true, NOW, "r1");
        InFlight.Plan crash = InFlight.afterCut(new InFlight.Marks(706, NOW, List.of(lab1, agent, room)), 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        same(List.of(room), crash.resume(), "after a crash only the room's own read-only recovery goes on (it counts its resumes)");
        same(List.of(lab1, agent), crash.report(), "자율 연구 and the agent are told after a crash, not started again");
        check(InFlight.text(lab1, false, false).contains("이어서 연구"), "the research is told with the way to go on: " + InFlight.text(lab1, false, false));
        check(InFlight.afterCut(new InFlight.Marks(706, NOW, List.of(lab1)), 706, Set.of(), j -> InFlight.Fate.ENDED).empty(), "one that finished is still left alone");

        // '다시 하기' asks the same thing through the same doors: the browser job keeps its site, the phone job its app.
        org.json.JSONObject web = InFlight.again(InFlight.Kind.WEB, "{\"request\":\"이 페이지에서 제목 바꿔 줘\",\"who\":\"studio.youtube.com\"}");
        same("web_job", web.optString("tool"), "a browser job"); same("studio.youtube.com", web.optString("url"), "on its site");
        org.json.JSONObject phone = InFlight.again(InFlight.Kind.PHONE, "{\"request\":\"엄마한테 카톡\",\"who\":\"카카오톡\"}");
        same("phone_job", phone.optString("tool"), "a phone job"); same("카카오톡", phone.optString("app"), "in its app");
        check(InFlight.again(InFlight.Kind.ANSWER, "{\"request\":\"x\"}") == null && InFlight.again(InFlight.Kind.PHONE, "{}") == null && InFlight.again(InFlight.Kind.WEB, "{bad") == null, "nothing to ask again: none");

        // A tap on a cut notice opens where that job is started again.
        same("settings:control", InFlight.Kind.VOICE_CONTROL.place, "음성조작 → its settings page");
        same("settings:backup", InFlight.Kind.BACKUP.place, "백업 → the backup page");
        same("settings:antigravity", InFlight.Kind.LINUX.place, "리눅스 → the page that installs it");
        same("board", InFlight.Kind.BOARD.place, "판서 → the board");
        same("project", InFlight.Kind.PROJECT.place, "프로젝트 → the project");
        same("screen", InFlight.Kind.SCREEN.place, "화면 녹화 → the recorder");
        same("gallery", InFlight.Kind.VIDEO.place, "영상 → the gallery with its card");
        check(InFlight.Kind.valueOf("BUDDY_VOICE") != null && InFlight.Kind.valueOf("SCHOOL") != null, "퍼레's voice and 나의학교 setup are on the list too");

        // An update let go while the app was away: opened when 준 is back only over the work it was let go with.
        InFlight.Registry r = new InFlight.Registry();
        r.sync(List.of(rec1)); java.util.Set<String> over = r.keys();
        check(UpdateHold.stillGoes(java.util.Set.of(), List.of()), "the work ended and nothing started since: it opens");
        check(!UpdateHold.stillGoes(java.util.Set.of(), List.of("lab:p1:자율 연구@" + week)), "work started since the work ended: held again");
        check(UpdateHold.stillGoes(over, r.keys()), "after the time-out: the same recording still running does not hold it again");
        r.sync(List.of()); r.sync(List.of(rec2));
        check(!UpdateHold.stillGoes(over, r.keys()), "the recording ended and a new one began (the same kind, a new run): held again");
        // What the notice says matches why.
        check(UpdateHold.away(UpdateHold.Why.ENDED).contains("끝났어요"), "the work ended");
        check(UpdateHold.away(UpdateHold.Why.TIMEOUT).contains("2시간") && !UpdateHold.away(UpdateHold.Why.TIMEOUT).contains("끝났어요"), "the time-out does not say the work ended");
        check(UpdateHold.away(UpdateHold.Why.NONE) == null && UpdateHold.back(UpdateHold.Why.NONE) == null, "never held: no notice posted, nothing said of work");
    }
}
