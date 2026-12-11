package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 업데이트 뒤 이어서 (core/InFlight; 준: "업데이트하면서도 작업은 돌아가게해줘", "멈추는것 말고", "다른 앱들은 업데이트한다고
 * 작업이 멈추지 않아"). The first version of this made the app's own updater wait for running work (core/UpdateHold: up to two
 * hours, '지금 설치' asked once) and after an update went on with only 자율 연구, the home agent and a 작업창 room (when the app
 * was opened, read-only); everything else was told and had to be started again by hand. Here: no hold exists any more; one
 * thread-safe list the jobs report to and marks that survive the process; after an update every kind goes on by itself as
 * it can (from where it was, or started again once), what Android lets no app start from the background is offered back
 * with '다시 켜기', a continued phone or browser job asks before a send, each run once; after a crash nothing but a room's
 * counted recovery goes on. Run by tools/build.py; it does not compile on the code before it.
 */
final class UpdateSafeRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    private static final long NOW = 1_796_000_000_000L;
    private static InFlight.Job job(String id, InFlight.Kind kind, boolean resumable) { return new InFlight.Job(id, kind, "", "", resumable, NOW, id); }

    public static void main(String[] args) throws Exception {
        noHold();
        registry();
        threads();
        marks();
        plan();
        crash();
        once();
        asks();
        notes();
        pieces();
        mediaCheckpoint();
        told();
        review();
        second();
        System.out.println("Update-continue regression checks passed: " + checked);
    }

    /** The update never waits for work: the hold, its time-out and '지금 설치' are gone. */
    static void noHold() {
        boolean there;
        try { Class.forName("dev.jun.gyeot.core.UpdateHold"); there = true; } catch (ClassNotFoundException gone) { there = false; }
        check(!there, "no hold decision exists any more (core/UpdateHold): the installer opens at once, work goes on after it");
        for (InFlight.Kind k : InFlight.Kind.values()) check(k.after != null, k + " says how it goes on after an update");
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

    /** After an update every kind goes on as it can: from where it was, started again, offered back, or told. */
    static void plan() {
        java.util.Map<InFlight.Kind, InFlight.Job> one = new java.util.EnumMap<>(InFlight.Kind.class);
        List<InFlight.Job> all = new ArrayList<>();
        for (InFlight.Kind k : InFlight.Kind.values()) { InFlight.Job j = job(k.name().toLowerCase() + ":1", k, true); one.put(k, j); all.add(j); }
        InFlight.Plan p = InFlight.afterCut(new InFlight.Marks(705, NOW, all), 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        check(p.updated(), "the version changed: an update");
        for (InFlight.Kind k : List.of(InFlight.Kind.WORK, InFlight.Kind.ANSWER, InFlight.Kind.PHONE, InFlight.Kind.WEB, InFlight.Kind.VOICE_PHONE, InFlight.Kind.BROWSER))
            check(p.resume().contains(one.get(k)) && k.after == InFlight.After.CONTINUE, k.label + " goes on from where it was, by itself");
        for (InFlight.Kind k : List.of(InFlight.Kind.TASK, InFlight.Kind.VIDEO, InFlight.Kind.MP3, InFlight.Kind.PROJECT, InFlight.Kind.LINUX, InFlight.Kind.BACKUP))
            check(p.resume().contains(one.get(k)) && k.after == InFlight.After.RESTART, k.label + " starts again once, by itself");
        for (InFlight.Kind k : List.of(InFlight.Kind.LAB, InFlight.Kind.AGENT)) check(p.resume().contains(one.get(k)), k.label + " goes on as before");
        for (InFlight.Kind k : List.of(InFlight.Kind.VOICE, InFlight.Kind.VOICE_CONTROL, InFlight.Kind.BUDDY_VOICE, InFlight.Kind.RECORDING, InFlight.Kind.SCREEN))
            check(p.rearm().contains(one.get(k)) && !p.resume().contains(one.get(k)), k.label + ": Android lets no app start it from the background: '다시 켜기'");
        for (InFlight.Kind k : List.of(InFlight.Kind.MYTUBE, InFlight.Kind.BOARD, InFlight.Kind.SCHOOL))
            check(p.report().contains(one.get(k)), k.label + " lived in a screen that is gone: told");
        same(all.size(), p.resume().size() + p.rearm().size() + p.report().size(), "every job is in exactly one part");
        // A job's own state still decides: finished after the last write, nothing; stuck (a video sent but not known to have arrived), told.
        InFlight.Job video = one.get(InFlight.Kind.VIDEO), answer = one.get(InFlight.Kind.ANSWER);
        InFlight.Plan q = InFlight.afterCut(new InFlight.Marks(705, NOW, List.of(video, answer)), 706, Set.of(), j -> j == video ? InFlight.Fate.STUCK : InFlight.Fate.ENDED);
        same(List.of(video), q.report(), "a video sent but not known to have arrived is told (never sent twice)");
        check(q.resume().isEmpty(), "a reply answered after the last write is left alone");
        // A one-shot 연구실 job (not resumable) cannot go on: told.
        InFlight.Job oneShot = job("lab:p2:토론", InFlight.Kind.LAB, false);
        same(List.of(oneShot), InFlight.afterCut(new InFlight.Marks(705, NOW, List.of(oneShot)), 706, Set.of(), j -> InFlight.Fate.GOES_ON).report(), "a one-shot 연구실 job is told");
        check(!InFlight.afterCut(new InFlight.Marks(0, NOW, all), 706, Set.of(), j -> InFlight.Fate.GOES_ON).updated(), "no version known: not said to be an update");
        check(InFlight.afterCut(InFlight.Marks.NONE, 706, Set.of(), null).empty(), "no marks: nothing");
    }

    /** A crash (the same version): nothing goes on by itself but a room's own counted recovery; no loops. */
    static void crash() {
        List<InFlight.Job> all = new ArrayList<>();
        for (InFlight.Kind k : InFlight.Kind.values()) all.add(job(k.name() + ":c", k, true));
        InFlight.Plan p = InFlight.afterCut(new InFlight.Marks(706, NOW, all), 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        check(!p.updated(), "the same version: a crash");
        same(1, p.resume().size(), "only one goes on"); same(InFlight.Kind.WORK, p.resume().get(0).kind(), "the room (read-only, counted)");
        check(p.rearm().isEmpty(), "nothing offered back after a crash");
        same(all.size() - 1, p.report().size(), "the rest is told");
    }

    /** Idempotent: a run handled once (the broadcast and the start, two broadcasts) goes on or is told only once. */
    static void once() {
        InFlight.Job lab = job("lab:p1:자율 연구", InFlight.Kind.LAB, true), phone = job("buddy:j1", InFlight.Kind.PHONE, false), rec = job("recording", InFlight.Kind.RECORDING, false);
        InFlight.Marks marks = new InFlight.Marks(705, NOW, List.of(lab, phone, lab, rec));
        InFlight.Plan first = InFlight.afterCut(marks, 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        same(2, first.resume().size(), "a job written twice goes on once");
        List<String> handled = InFlight.handled(List.of(), first, 64);
        same(List.of(lab.key(), phone.key(), rec.key()), handled, "all handled, as these runs");
        check(InFlight.afterCut(marks, 706, Set.copyOf(handled), j -> InFlight.Fate.GOES_ON).empty(), "the second time: nothing");
        List<String> many = new ArrayList<>(); for (int i = 0; i < 70; i++) many.add("id" + i);
        List<String> kept = InFlight.handled(many, first, 64);
        same(64, kept.size(), "the handled ids are bounded"); same(rec.key(), kept.get(63), "the newest kept last");
    }

    /** A continued phone or browser job asks 준 once before a step that may have happened (a send, a post, a call, a submit). */
    static void asks() {
        for (InFlight.Kind k : InFlight.Kind.values()) same(k == InFlight.Kind.PHONE || k == InFlight.Kind.WEB || k == InFlight.Kind.VOICE_PHONE || k == InFlight.Kind.BROWSER, job("x", k, true).asksBeforeSend(), k.label + " asks before a send");
        for (String kind : List.of("SEND", "POST", "SUBMIT", "CALL", "CONFIRM")) check(InFlight.asksFirst(kind), kind + " asks first");
        check(!InFlight.asksFirst("OTHER") && !InFlight.asksFirst(""), "opening, tapping through, typing and reading just go on");
        same("보내기", InFlight.stepWord("SEND"), "the step in a word"); same("전화 걸기", InFlight.stepWord("CALL"), "a call");
        for (AutomationGate.Kind k : AutomationGate.Kind.values()) check(InFlight.asksFirst(k.name()) == (k != AutomationGate.Kind.OTHER), "every gate kind but OTHER asks: " + k);
    }

    /** What a continued job is told: where it was cut, its steps, read first, nothing repeated; a reply goes on in the same text. */
    static void notes() {
        InFlight.Job phone = new InFlight.Job("buddy:j1", InFlight.Kind.PHONE, "카톡 보내기", "3단계 · 받는 사람 고름", false, NOW, "{}");
        String n = InFlight.carry(phone, "");
        check(n.contains(InFlight.GOES_ON_LINE) && n.contains("‘3단계 · 받는 사람 고름’"), "where it was cut: " + n);
        check(n.contains("화면을 보고") && n.contains("되풀이하지 말고"), "the screen first, nothing repeated: " + n);
        check(n.contains("이미 됐을 수 있으니"), "the last send may have happened: " + n);
        String w = InFlight.carry(new InFlight.Job("browser:1", InFlight.Kind.BROWSER, "", "12단계 · studio.youtube.com", false, NOW, "{}"), "브라우저 작업 진행 중 · 12단계\n  23:31 · 12 · studio.youtube.com · 「다음」 누름 → ✓");
        check(w.contains("페이지를 다시 읽고") && w.contains("「다음」 누름"), "a browser job: the page read again, its journal: " + w);
        String a = InFlight.answerNote("서울의 인구는 약 940만 명이고", "웹 검색 중");
        check(a.contains("서울의 인구는 약 940만 명이고") && a.contains("되풀이하지 마세요"), "the text so far, not repeated: " + a);
        check(a.contains("‘웹 검색 중’") && a.contains("다시 하지 말고"), "the tool it was cut in is not repeated: " + a);
        check(!InFlight.answerNote("", "").contains("이미 쓴 부분"), "nothing written yet: no 'so far'");
        StringBuilder big = new StringBuilder(); for (int i = 0; i < 20_000; i++) big.append('가');
        check(InFlight.answerNote(big.toString() + "끝", "").contains("끝"), "a long answer keeps its end (where it goes on)");
    }

    /** The parts that carry a job across: a room's checkpoint goes on (not read-only), cut tasks wait their turn again, once. */
    static void pieces() throws Exception {
        org.json.JSONObject room = new org.json.JSONObject().put("id", "r1").put("state", WorkBook.RUNNING).put("messages", new org.json.JSONArray());
        WorkCheckpoint.begin(room, "chatgpt", "m", "high", false, NOW - 60_000);
        WorkCheckpoint.receipt(room, WorkCheckpoint.get(room).optString("run"), "github_write", "a.txt", "ok", NOW - 30_000);
        WorkBook.recover(new org.json.JSONArray().put(room), NOW);
        same(WorkCheckpoint.PAUSED, room.optString("state"), "a run the new process found running is cut");
        WorkCheckpoint.goOn(room, NOW);
        same(WorkBook.RUNNING, room.optString("state"), "it goes on");
        check(!WorkCheckpoint.get(room).optBoolean("readOnly"), "after an update it goes on with the rest of the task, not read-only");
        same(1, WorkCheckpoint.get(room).optInt("resumes"), "counted like any recovery (at most three)");
        String context = WorkCheckpoint.context(room);
        check(context.contains("continues the same request after an app update") && context.contains("never repeat them") && context.contains("a.txt"), "its receipts are never done again: " + context);
        check(context.contains(InFlight.GOES_ON_LINE), "the answer says it goes on after the update");
        WorkBook.recover(new org.json.JSONArray().put(room), NOW + 1);
        WorkCheckpoint.resume(room, NOW + 2);
        check(WorkCheckpoint.context(room).contains("read-only"), "cut again and opened after a crash: read-only as before");

        TaskBook tasks = new TaskBook();
        org.json.JSONObject a = tasks.enqueue("반도체 수요 조사", TaskBook.GEMINI), b = tasks.enqueue("환율 분석", TaskBook.GEMINI);
        same(List.of(a.optString("id"), b.optString("id")), tasks.pendingIds(), "the tasks an update would cut, in order");
        tasks.restore(tasks.serialize());
        same(0, tasks.pendingCount(), "the new process marks them cut");
        same(2, tasks.requeue(List.of(a.optString("id"), b.optString("id"))), "after the update both wait their turn again");
        same("queued", tasks.get(a.optString("id")).optString("state"), "queued");
        same(0, tasks.requeue(List.of(a.optString("id"))), "once: one waiting already is not put back again");
        tasks.cancel(b.optString("id"));
        same(0, tasks.requeue(List.of(b.optString("id"))), "one cancelled meanwhile is left as it is");
    }

    /** 저장한 제작 파일은 같은 실행의 업데이트 복구에서만 이어 쓰며 유료 생성은 반복하지 않는다. */
    static void mediaCheckpoint() throws Exception {
        org.json.JSONObject room = new org.json.JSONObject().put("id", "media-room").put("state", WorkBook.RUNNING)
                .put("messages", new org.json.JSONArray());
        WorkCheckpoint.begin(room, WorkBook.CHATGPT, "m", "high", false, NOW - 60_000);
        String run = WorkCheckpoint.get(room).optString("run");
        String root = "content://media.test/document/";
        org.json.JSONObject voice = new org.json.JSONObject().put("name", "voice.wav").put("uri", root + "voice")
                .put("size", 96044L).put("durationMs", 2000L).put("text", "원고는 보관하지 않음")
                .put("generationPrompt", "생성 지시문도 보관하지 않음").put("arguments", new org.json.JSONObject().put("extra", true));
        check(WorkCheckpoint.recordMedia(room, run, voice, NOW - 50_000), "저장한 WAV 기록");
        check(!WorkCheckpoint.recordMedia(room, run, voice, NOW - 49_000), "같은 URI는 한 번만 기록");
        check(WorkCheckpoint.recordMedia(room, run, new org.json.JSONObject().put("name", "scene.mp4")
                .put("uri", root + "scene").put("size", 5000000L).put("durationMs", 55000L), NOW - 48_000), "영상 기록");
        same(2, WorkCheckpoint.mediaFiles(room, run).length(), "음성과 영상 두 파일");
        org.json.JSONObject clean = WorkCheckpoint.mediaFiles(room, run).getJSONObject(0);
        same(2000L, clean.optLong("durationMs"), "내레이션 길이 유지");
        same(4, clean.length(), "파일명·URI·크기·길이만 기록");
        check(!clean.has("text") && !clean.has("generationPrompt") && !clean.has("arguments"), "원고와 도구 인수 제외");
        clean.put("name", "changed.wav");
        same("voice.wav", WorkCheckpoint.mediaFiles(room, run).getJSONObject(0).optString("name"), "반환값 변경은 원본에 영향 없음");

        for (String address : List.of("https://example.test/a.wav", "file:///tmp/a.wav", "content:///empty",
                root + "a?query=1", root + "a#part", "content://user@media.test/document/a", "content://media.test/%zz")) {
            check(!WorkCheckpoint.recordMedia(room, run, new org.json.JSONObject(voice.toString()).put("uri", address), NOW - 47_000),
                    "잘못된 파일 주소 제외");
        }
        for (String name : List.of("", "install.apk", "run.sh", "voice.wav.exe", "../voice.wav")) {
            check(!WorkCheckpoint.recordMedia(room, run, new org.json.JSONObject(voice.toString()).put("name", name)
                    .put("uri", root + "invalid"), NOW - 46_000), "미디어가 아닌 파일 또는 안전하지 않은 이름 제외");
        }
        check(!WorkCheckpoint.recordMedia(room, run, new org.json.JSONObject(voice.toString()).put("uri", root + "empty")
                .put("size", 0), NOW - 45_000), "0바이트 파일 제외");
        check(!WorkCheckpoint.recordMedia(room, run, new org.json.JSONObject(voice.toString()).put("uri", root + "failed")
                .put("error", "저장 실패"), NOW - 44_000), "저장 실패 파일 제외");
        check(!WorkCheckpoint.recordMedia(room, run, null, NOW - 43_000), "없는 파일 제외");
        same(0, WorkCheckpoint.mediaFiles(room, "other-run").length(), "다른 실행에서는 파일을 볼 수 없음");
        boolean wrongRun = false;
        try { WorkCheckpoint.recordMedia(room, "other-run", voice, NOW - 42_000); }
        catch (IllegalStateException denied) { wrongRun = true; }
        check(wrongRun, "뒤늦게 끝난 다른 실행의 파일 기록 거절");

        // 조사 도구 기록이 64건을 넘어도 제작 파일은 따로 보존된다.
        for (int i = 0; i < 80; i++) WorkCheckpoint.receipt(room, run, "github_read", "file-" + i, "ok", NOW - 40_000 + i);
        same(2, WorkCheckpoint.mediaFiles(room, run).length(), "일반 실행 기록과 미디어 기록은 독립적");
        org.json.JSONArray disk = new org.json.JSONArray(new org.json.JSONArray().put(room).toString());
        WorkBook.recover(disk, NOW);
        room = disk.getJSONObject(0);
        same(WorkCheckpoint.PAUSED, room.optString("state"), "프로세스 재시작 뒤 중단 상태");
        same(0, WorkCheckpoint.mediaFiles(room, run).length(), "중단 상태에서는 아직 연결하지 않음");
        WorkCheckpoint.goOn(room, NOW + 1);
        same(run, WorkCheckpoint.get(room).optString("run"), "업데이트 뒤에도 같은 실행 유지");
        org.json.JSONArray restored = WorkCheckpoint.mediaFiles(room, run);
        same(2, restored.length(), "직렬화와 업데이트 뒤 두 파일 복구");
        same(root + "voice", restored.getJSONObject(0).optString("uri"), "음성 주소 유지");
        same(5000000L, restored.getJSONObject(1).optLong("size"), "영상 크기 유지");
        same(55000L, restored.getJSONObject(1).optLong("durationMs"), "영상 길이 유지");
        check(!WorkCheckpoint.makesMedia(room), "업데이트 복구에서 유료 미디어 재생성 금지");
        check(!WorkCheckpoint.context(room).contains(root), "체크포인트 설명에 실제 파일 주소를 넣지 않음");
        check(WorkCheckpoint.recordMedia(room, run, new org.json.JSONObject().put("name", "finished.mp4")
                .put("uri", root + "finished").put("size", 7000000L), NOW + 2), "남은 로컬 편집 결과 기록 가능");

        WorkBook.recover(new org.json.JSONArray().put(room), NOW + 3);
        WorkCheckpoint.resume(room, NOW + 4);
        same(3, WorkCheckpoint.mediaFiles(room, run).length(), "읽기 전용 복구도 기존 파일 목록은 유지");
        boolean readOnly = false;
        try { WorkCheckpoint.recordMedia(room, run, voice, NOW + 5); }
        catch (IllegalStateException denied) { readOnly = true; }
        check(readOnly && !WorkCheckpoint.makesMedia(room), "읽기 전용 복구는 새 파일 기록과 생성 금지");
        WorkCheckpoint.get(room).put("cancelled", true);
        same(0, WorkCheckpoint.mediaFiles(room, run).length(), "취소한 실행의 파일은 자동 연결하지 않음");
        WorkCheckpoint.clear(room);
        same(0, WorkCheckpoint.mediaFiles(room, run).length(), "체크포인트 정리 뒤 이전 실행은 복구하지 않음");

        WorkCheckpoint.begin(room, WorkBook.CHATGPT, "m", "high", false, NOW + 6);
        String next = WorkCheckpoint.get(room).optString("run");
        check(!run.equals(next), "새 실행은 별도 식별자 사용");
        same(0, WorkCheckpoint.mediaFiles(room, next).length(), "새 실행으로 이전 미디어가 넘어가지 않음");
        for (int i = 0; i < 70; i++) {
            check(WorkCheckpoint.recordMedia(room, next, new org.json.JSONObject().put("name", "scene-" + i + ".png")
                    .put("uri", root + i).put("size", 1024L + i), NOW + 10 + i), "장면 기록 " + i);
        }
        org.json.JSONArray bounded = WorkCheckpoint.mediaFiles(room, next);
        same(64, bounded.length(), "실행별 제작 파일은 최근 64개까지만 보관");
        same("scene-6.png", bounded.getJSONObject(0).optString("name"), "가장 오래된 파일부터 기록에서 제외");
        same("scene-69.png", bounded.getJSONObject(63).optString("name"), "최신 파일 유지");
    }

    /** What the notices say. */
    static void told() {
        same("업데이트 뒤 이어서 하는 중 · 작업창 작업, 메인 대화 답", InFlight.going(List.of(job("work:r", InFlight.Kind.WORK, true), job("answer:7", InFlight.Kind.ANSWER, false), job("work:r2", InFlight.Kind.WORK, true))), "the one ongoing notice");
        InFlight.Job voice = job("voice-control", InFlight.Kind.VOICE_CONTROL, false), screen = job("screen", InFlight.Kind.SCREEN, false), rec = job("recording", InFlight.Kind.RECORDING, false);
        same("음성조작 모드가 업데이트로 꺼졌어요", InFlight.title(voice, false, true), "a voice mode went off");
        check(InFlight.text(voice, false, true).contains("마이크") && InFlight.text(voice, false, true).contains("‘다시 켜기’"), "why, and the one tap: " + InFlight.text(voice, false, true));
        check(InFlight.text(screen, false, true).contains("허락"), "screen recording: Android asks every time");
        check(InFlight.text(rec, false, true).contains("새로 녹음"), "a recording starts anew");
        same("녹음이 앱이 닫혀서 멈췄어요", InFlight.title(rec, false, false), "a crash says the app closed");
        check(InFlight.text(job("answer:7", InFlight.Kind.ANSWER, false), false, true).contains("이어서 답하기"), "a reply that could not go on: 이어서 답하기");
        check(InFlight.text(job("board", InFlight.Kind.BOARD, false), false, true).contains("이어 갈 곳이 없어요"), "a lesson: why it cannot go on");
        check(InFlight.title(job("work:r", InFlight.Kind.WORK, true), true, false).contains("열면 이어서"), "after a crash a room goes on when the app opens");
        same("업데이트 뒤 이어서 해요 · 연구실 연구", InFlight.title(job("lab:p", InFlight.Kind.LAB, true), true, true), "a job that went on says so");
    }

    /** Kept from the first review: runs (not kinds) are handled once; '다시 하기' keeps the site or app; notices open where the job lives. */
    static void review() {
        InFlight.Job rec1 = new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, NOW, ""),
            lab1 = new InFlight.Job("lab:p1:자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, NOW, "p1");
        InFlight.Plan first = InFlight.afterCut(new InFlight.Marks(705, NOW, List.of(rec1, lab1)), 706, Set.of(), j -> InFlight.Fate.GOES_ON);
        List<String> done = InFlight.handled(List.of(), first, 64);
        long week = NOW + 7 * 86_400_000L;
        InFlight.Job rec2 = new InFlight.Job("recording", InFlight.Kind.RECORDING, "", "", false, week, ""),
            lab2 = new InFlight.Job("lab:p1:자율 연구", InFlight.Kind.LAB, "자율 연구", "", true, week, "p1");
        InFlight.Plan second = InFlight.afterCut(new InFlight.Marks(706, week, List.of(rec2, lab2)), 707, Set.copyOf(done), j -> InFlight.Fate.GOES_ON);
        same(List.of(lab2), second.resume(), "the next update's 자율 연구 goes on again (a new run)");
        same(List.of(rec2), second.rearm(), "the next update's recording is offered back again (a new run)");

        org.json.JSONObject web = InFlight.again(InFlight.Kind.WEB, "{\"request\":\"이 페이지에서 제목 바꿔 줘\",\"who\":\"studio.youtube.com\"}");
        same("web_job", web.optString("tool"), "a browser job"); same("studio.youtube.com", web.optString("url"), "on its site");
        org.json.JSONObject phone = InFlight.again(InFlight.Kind.PHONE, "{\"request\":\"엄마한테 카톡\",\"who\":\"카카오톡\"}");
        same("phone_job", phone.optString("tool"), "a phone job"); same("카카오톡", phone.optString("app"), "in its app");
        check(!InFlight.again(InFlight.Kind.PHONE, "{\"request\":\"알람 맞춰 줘\",\"who\":\"폰 작업\"}").has("app"), "a phone job with no app named asks again with none (\"폰 작업\" is its line's name)");
        check(!InFlight.again(InFlight.Kind.WEB, "{\"request\":\"검색해 줘\",\"who\":\"브라우저\"}").has("url"), "a browser job with no site asks again with none");
        check(InFlight.again(InFlight.Kind.ANSWER, "{\"request\":\"x\"}") == null && InFlight.again(InFlight.Kind.PHONE, "{}") == null && InFlight.again(InFlight.Kind.WEB, "{bad") == null, "nothing to ask again: none");

        same("settings:control", InFlight.Kind.VOICE_CONTROL.place, "음성조작 → its settings page");
        same("settings:backup", InFlight.Kind.BACKUP.place, "백업 → the backup page");
        same("settings:antigravity", InFlight.Kind.LINUX.place, "리눅스 → the page that installs it");
        same("board", InFlight.Kind.BOARD.place, "판서 → the board");
        same("project", InFlight.Kind.PROJECT.place, "프로젝트 → the project");
        same("screen", InFlight.Kind.SCREEN.place, "화면 녹화 → the recorder");
        same("gallery", InFlight.Kind.VIDEO.place, "영상 → the gallery with its card");
    }

    /**
     * The second review: marks left long before the install are not continued (a process killed overnight); the reasons a
     * job could not go on after an update; a screen's voice conversation is its own kind; a video that waited its turn is sent
     * once; a room going on makes no picture, video or speech.
     */
    static void second() throws Exception {
        InFlight.Job phone = new InFlight.Job("buddy:j9", InFlight.Kind.PHONE, "", "", false, NOW, "{}"), room = job("work:r9", InFlight.Kind.WORK, true);
        InFlight.Marks marks = new InFlight.Marks(705, NOW, List.of(phone, room));
        check(InFlight.HEARTBEAT_MS < InFlight.FRESH_MS, "the marks are written again well inside the time they stay fresh");
        check(InFlight.afterCut(marks, 706, NOW + 90_000, Set.of(), j -> InFlight.Fate.GOES_ON).updated(), "written a moment before the install: an update, it goes on");
        InFlight.Plan old = InFlight.afterCut(marks, 706, NOW + 6 * 3_600_000L, Set.of(), j -> InFlight.Fate.GOES_ON);
        check(!old.updated(), "marks hours older than the install (the process died long before): not an update");
        same(List.of(room), old.resume(), "as after a crash: only the room's counted read-only recovery");
        same(List.of(phone), old.report(), "the phone job is told, not run by itself hours later");
        check(InFlight.afterCut(marks, 706, 0, Set.of(), j -> InFlight.Fate.GOES_ON).updated(), "the install time unknown: the version decides");

        InFlight.Job voicePhone = job("voice-phone", InFlight.Kind.VOICE_PHONE, false), browser = job("browser:e:1", InFlight.Kind.BROWSER, false);
        for (InFlight.Job j : List.of(voicePhone, browser)) {
            String t = InFlight.text(j, false, true);
            check(!t.contains("저절로 다시 하지 않았어요") && t.contains("이어서 하지 못했어요"), j.kind().label + ": after an update it was tried and could not go on: " + t);
            check(InFlight.text(j, false, false).contains("저절로 다시 하지 않았어요"), "after a crash it was not tried");
        }
        String why = InFlight.text(phone, false, true, "은행·카드·증권·결제 앱은 내가 조작하지 않아. 그건 직접 해 줘.");
        check(why.startsWith("은행·카드") && why.contains("이어서 하지 못했어요"), "the reason it could not go on is said first: " + why);
        check(InFlight.text(room, false, true, "그 방의 AI 연결이 바뀌었거나 꺼져 있어요").contains("AI 연결이 바뀌었"), "a room that could not go on says why");

        same(InFlight.After.TELL, InFlight.Kind.VOICE_CHAT.after, "a screen's voice conversation lived on that screen: told, its tap opens it");
        check(InFlight.Kind.VOICE_CHAT != InFlight.Kind.VOICE && InFlight.Kind.VOICE.after == InFlight.After.REARM, "the voice assistant is another mode, still '다시 켜기'");
        check(InFlight.text(job("voice-chat", InFlight.Kind.VOICE_CHAT, false), false, true).contains("마이크"), "why it does not come back by itself");

        org.json.JSONArray videos = new org.json.JSONArray();
        org.json.JSONObject waiting = new org.json.JSONObject().put("id", "v1").put("state", "queued").put("prompt", "p"),
            sending = new org.json.JSONObject().put("id", "v2").put("state", "submitting"), sent = new org.json.JSONObject().put("id", "v3").put("state", "running").put("requestId", "r3");
        videos.put(waiting).put(sending).put(sent);
        VideoJobs.recover(videos);
        check(VideoJobs.cutBeforeSending(waiting), "a video that waited its turn was never sent");
        check(!VideoJobs.cutBeforeSending(sending) && "unknown".equals(sending.optString("state")), "one being sent is unknown: never sent twice");
        check(!VideoJobs.cutBeforeSending(sent) && VideoJobs.resumable(sent), "one accepted fetches its result");
        check(VideoJobs.requeue(waiting) && VideoJobs.unsent(waiting) && waiting.optString("error").isEmpty(), "it waits its turn again, its first and only POST");
        check(!VideoJobs.requeue(waiting), "once");

        org.json.JSONObject r = new org.json.JSONObject().put("id", "r1").put("state", WorkBook.RUNNING).put("messages", new org.json.JSONArray());
        check(WorkCheckpoint.makesMedia(r), "no checkpoint: a fresh run may draw");
        WorkCheckpoint.begin(r, "chatgpt", "m", "high", false, NOW - 60_000);
        check(WorkCheckpoint.makesMedia(r), "a fresh run may draw");
        WorkBook.recover(new org.json.JSONArray().put(r), NOW);
        WorkCheckpoint.goOn(r, NOW);
        check(!WorkCheckpoint.makesMedia(r), "going on after an update: no picture, video or speech made again");
        WorkBook.recover(new org.json.JSONArray().put(r), NOW + 1);
        WorkCheckpoint.resume(r, NOW + 2);
        check(!WorkCheckpoint.makesMedia(r), "a read-only recovery: none either");
    }
}
