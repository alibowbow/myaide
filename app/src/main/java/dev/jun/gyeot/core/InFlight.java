package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What the app is doing now, as one list the jobs report to (준: "업데이트하면서도 작업은 돌아가게해줘", "멈추는것 말고",
 * "다른 앱들은 업데이트한다고 작업이 멈추지 않아"). Installing a new version always ends the app's process, and everything in
 * it with it: the update does not wait for work (other apps do not), and the gap is only the install. A small copy of this
 * list is kept on disk (marks), written at every step and once a minute while anything runs, so that the new version knows
 * what was cut and where: right after
 * the update each job goes on by itself from where it was (afterCut, After), once; what Android lets no app start from the
 * background (a microphone, a screen capture) gets one notice whose tap turns it back on. Pure: the app's RunningWork fills
 * it, writes the marks off the main thread and acts on the plan.
 */
public final class InFlight {
    private InFlight() {}

    /**
     * How a kind of work goes on after an update. GOES_ON: its own saved state carries it, when it says it can (자율 연구, the
     * home agent). CONTINUE: from where it was cut (a 작업창 room's checkpoint, a reply's text so far, a phone or browser job's
     * request and steps). RESTART: started again once, from what was asked (it is safe to: same output, skipped parts).
     * REARM: Android lets no app start a microphone or a screen capture from the background; a notice with '다시 켜기'.
     * TELL: it lived only in a screen that is gone (an open sheet, a panel); told, its tap opens where it is done again.
     */
    public enum After { GOES_ON, CONTINUE, RESTART, REARM, TELL }

    /**
     * A kind of work: its name as the user knows it, how it goes on after an update (After), whether it acts on the phone or a
     * website (sends, posts, calls: a continued run asks 준 once before such a step, it may have happened already), whether
     * '다시 하기' can start it again from what was asked (after a crash, when nothing goes on by itself), and where a tap on its
     * notice opens: a screen ("lab", "board", "screen" …) or a settings page ("settings:control").
     */
    public enum Kind {
        WORK("작업창 작업", After.CONTINUE, false, false, "work"),
        LAB("연구실 연구", After.GOES_ON, false, false, "lab"),
        AGENT("에이전트 찾기", After.GOES_ON, false, false, "home"),
        TASK("조사·분석 작업", After.RESTART, false, false, "records"),
        ANSWER("메인 대화 답", After.CONTINUE, false, false, "chat"),
        PHONE("퍼레의 폰 조작", After.CONTINUE, true, true, "home"),
        WEB("퍼레의 브라우저 작업", After.CONTINUE, true, true, "browser"),
        VOICE_PHONE("음성 비서의 폰 조작", After.CONTINUE, true, false, "main"),
        BROWSER("브라우저 작업", After.CONTINUE, true, false, "browser"),
        VIDEO("영상 만들기", After.RESTART, false, false, "gallery"),
        MYTUBE("마이튜브 요약·그림", After.TELL, false, false, "mytube"),
        MP3("MP3 만들기", After.RESTART, false, false, "mytube"),
        BOARD("판서 수업", After.TELL, false, false, "board"),
        PROJECT("프로젝트 만들기", After.RESTART, false, false, "project"),
        LINUX("앱 안 리눅스 설치", After.RESTART, false, false, "settings:antigravity"),
        BACKUP("드라이브 백업·복원", After.RESTART, false, false, "settings:backup"),
        RECORDING("녹음", After.REARM, false, false, "records"),
        SCREEN("화면 녹화", After.REARM, false, false, "screen"),
        VOICE("음성 대화", After.REARM, false, false, "main"),
        /** A screen's voice conversation (VoiceBar: the main chat, 작업창, the browser, 마이튜브, 판서): it belongs to that screen, which is gone. */
        VOICE_CHAT("화면 음성 대화", After.TELL, false, false, "chat"),
        VOICE_CONTROL("음성조작 모드", After.REARM, false, false, "settings:control"),
        BUDDY_VOICE("퍼레와 음성 대화", After.REARM, false, false, "home"),
        SCHOOL("나의학교 선생님 세팅", After.TELL, false, false, "school");

        public final String label, place; public final After after; public final boolean acts, again;
        Kind(String label, After after, boolean acts, boolean again, String place) {
            this.label = label; this.after = after; this.acts = acts; this.again = again; this.place = place;
        }
        static Kind of(String name) { try { return valueOf(name); } catch (RuntimeException unknown) { return null; } }
    }

    /**
     * One job: its id (stable for the job, so it is resumed or told once), kind, what it is ("‘증시 뉴스’", the request), the step
     * it is at, whether it may go on by itself after a cut (its own state says where), when it started, and what a resume or
     * '다시 하기' needs (a project id, a preset id, the request).
     */
    public record Job(String id, Kind kind, String what, String step, boolean resumable, long started, String ref) {
        public Job {
            id = id == null ? "" : id; what = clip(what, 120); step = clip(step, 80); ref = ref == null ? "" : ref;
        }
        /**
         * It goes on by itself after an update: a kind carried by its own state when it said it can (a one-shot 연구실 job
         * cannot), every kind that continues from where it was or starts again; never one only 준 can turn back on.
         */
        public boolean resumes() { return kind.after == After.GOES_ON ? resumable : kind.after == After.CONTINUE || kind.after == After.RESTART; }
        /** A continued run of it asks 준 once before a step that sends, posts, calls or submits: it may have happened already. */
        public boolean asksBeforeSend() { return kind.acts; }
        /**
         * This run of it: most ids name a kind ("recording", "lab:p1:자율 연구") and come back with every run, so what is handled
         * after a cut is the run (the id and when it started), never the kind: the next update's cut of the same kind is told too.
         */
        public String key() { return id + "@" + started; }
        JSONObject json() {
            return Jsons.obj("id", id, "kind", kind.name(), "what", what, "step", step, "resumable", resumable, "started", started, "ref", ref);
        }
        static Job from(JSONObject o) {
            Kind kind = o == null ? null : Kind.of(o.optString("kind"));
            if (kind == null || o.optString("id").isBlank()) return null;
            return new Job(o.optString("id"), kind, o.optString("what"), o.optString("step"), o.optBoolean("resumable"), o.optLong("started"), o.optString("ref"));
        }
    }

    /** What a sync changed: nothing, only a step, or the jobs themselves (either is written at once). */
    public enum Change { NONE, STEP, SET }

    /** The jobs running now, by id; thread-safe. */
    public static final class Registry {
        private final LinkedHashMap<String, Job> jobs = new LinkedHashMap<>();
        /** A job starts (or says again what it is): true when that is new to the list. */
        public synchronized boolean begin(Job job) {
            if (job == null || job.id().isEmpty()) return false;
            Job old = jobs.put(job.id(), job);
            return old == null || old.kind() != job.kind() || old.resumable() != job.resumable() || !old.ref().equals(job.ref());
        }
        public synchronized boolean begin(Kind kind, String id, String what, boolean resumable, long now) { return begin(new Job(id, kind, what, "", resumable, now, "")); }
        /** Where it is now; true when that changed. */
        public synchronized boolean step(String id, String step) {
            Job j = jobs.get(id); if (j == null) return false;
            Job moved = new Job(j.id(), j.kind(), j.what(), step, j.resumable(), j.started(), j.ref());
            if (moved.step().equals(j.step())) return false;
            jobs.put(id, moved); return true;
        }
        /** It ended (done, failed or stopped): true when it was on the list. */
        public synchronized boolean end(String id) { return jobs.remove(id) != null; }
        /**
         * The list made what the app says runs now: a job missing from now has ended, one new has begun, a known one keeps
         * when it started (the same job seen again).
         */
        public synchronized Change sync(Collection<Job> now) {
            boolean set = false, step = false;
            Map<String, Job> next = new LinkedHashMap<>();
            for (Job j : now) {
                if (j == null || j.id().isEmpty() || next.containsKey(j.id())) continue;
                Job old = jobs.get(j.id());
                Job kept = old == null ? j : new Job(j.id(), j.kind(), j.what(), j.step(), j.resumable(), old.started(), j.ref());
                if (old == null || old.kind() != j.kind() || old.resumable() != j.resumable() || !old.ref().equals(j.ref()) || !old.what().equals(kept.what())) set = true;
                else if (!old.step().equals(kept.step())) step = true;
                next.put(j.id(), kept);
            }
            if (!next.keySet().equals(jobs.keySet())) set = true;
            jobs.clear(); jobs.putAll(next);
            return set ? Change.SET : step ? Change.STEP : Change.NONE;
        }
        public synchronized List<Job> list() { return new ArrayList<>(jobs.values()); }
        public synchronized int count() { return jobs.size(); }
        /** The runs now, by key (a new run of a kind is a new key). */
        public synchronized Set<String> keys() { Set<String> out = new LinkedHashSet<>(); for (Job j : jobs.values()) out.add(j.key()); return out; }
        public synchronized boolean has(String id) { return jobs.containsKey(id); }
        /** The kinds running, each once, by the names the user knows ("연구실 연구", "녹음"). */
        public synchronized List<String> names() {
            Set<String> out = new LinkedHashSet<>(); for (Job j : jobs.values()) out.add(j.kind().label);
            return new ArrayList<>(out);
        }
    }

    // ── the marks on disk: what ran when this process might end ──

    /** The jobs that ran, written with the app's version and when. */
    public record Marks(long version, long at, List<Job> jobs) {
        public static final Marks NONE = new Marks(0, 0, List.of());
    }
    public static String marks(List<Job> jobs, long version, long at) {
        JSONArray list = new JSONArray(); for (Job j : jobs) list.put(j.json());
        return Jsons.obj("v", version, "at", at, "jobs", list).toString();
    }
    /** The marks as written; none for a missing, empty or unreadable file. */
    public static Marks read(String text) {
        if (text == null || text.isBlank()) return Marks.NONE;
        try {
            JSONObject o = new JSONObject(text); JSONArray list = o.optJSONArray("jobs");
            List<Job> jobs = new ArrayList<>();
            if (list != null) for (int i = 0; i < list.length(); i++) { Job j = Job.from(list.optJSONObject(i)); if (j != null) jobs.add(j); }
            return new Marks(o.optLong("v"), o.optLong("at"), jobs);
        } catch (Exception unreadable) { return Marks.NONE; }
    }

    // ── after a cut ──

    /** What a cut job's own saved state says: it can go on, it ended after all (finished after the last write), or it is stuck. */
    public enum Fate { GOES_ON, ENDED, STUCK }
    /**
     * What to do with the jobs the last process was cut in. updated: the version changed since (an install, not a crash).
     * After an update every job goes on by itself as its kind does (After): resume holds those that go on (from where they
     * were, or started again), rearm those only 준 can turn back on (one notice with '다시 켜기'), report those that lived in a
     * screen that is gone, or whose own state says they cannot go on (STUCK). One whose state says it ended after the last
     * write (ENDED) is left alone. A run handled already (a second broadcast, a second start: by its key, id and start) is in
     * none: nothing runs twice. After a crash (the same version) nothing goes on by itself but a 작업창 room (its own recovery
     * counts its resumes): a run continued after an update that then crashed the app would otherwise start again at every
     * start; the rest is told, with the way to go on by hand.
     */
    public record Plan(boolean updated, List<Job> resume, List<Job> rearm, List<Job> report) {
        public Plan(boolean updated, List<Job> resume, List<Job> report) { this(updated, resume, List.of(), report); }
        public boolean empty() { return resume.isEmpty() && rearm.isEmpty() && report.isEmpty(); }
    }
    public static Plan afterCut(Marks marks, long versionNow, Set<String> handled, Function<Job, Fate> fate) { return afterCut(marks, versionNow, 0, handled, fate); }
    /**
     * The marks are rewritten at least every HEARTBEAT_MS while anything runs, so marks an update cut were written moments
     * before its install. Marks much older than the install (installedAt, PackageInfo.lastUpdateTime; 0 unknown) were left by
     * a process killed long before (low memory, a force stop) that never started again until the update: what they name is
     * not continued by itself hours later (a phone job opening apps overnight), it is handled as after a crash: told.
     */
    public static Plan afterCut(Marks marks, long versionNow, long installedAt, Set<String> handled, Function<Job, Fate> fate) {
        boolean updated = marks.version() != 0 && marks.version() != versionNow && fresh(marks, installedAt);
        List<Job> resume = new ArrayList<>(), rearm = new ArrayList<>(), report = new ArrayList<>(); Set<String> seen = new LinkedHashSet<>();
        for (Job j : marks.jobs()) {
            if (!seen.add(j.key()) || handled.contains(j.key())) continue;
            if (!updated) {
                // A crash: only the room's own counted recovery; everything else is told.
                if (j.kind() == Kind.WORK) {
                    Fate f = fate == null ? Fate.GOES_ON : fate.apply(j);
                    if (f == Fate.ENDED) continue;
                    if (f == Fate.GOES_ON) { resume.add(j); continue; }
                }
                report.add(j); continue;
            }
            switch (j.kind().after) {
                case REARM -> rearm.add(j);
                case TELL -> report.add(j);
                default -> {
                    if (!j.resumes()) { report.add(j); continue; }
                    Fate f = fate == null ? Fate.GOES_ON : fate.apply(j);
                    if (f == Fate.ENDED) continue;
                    if (f == Fate.GOES_ON) resume.add(j); else report.add(j);
                }
            }
        }
        return new Plan(updated, resume, rearm, report);
    }
    /** How often the marks are written again while anything runs, and how much older than the install they may be to go on. */
    public static final long HEARTBEAT_MS = 60_000, FRESH_MS = 5 * 60_000;
    /** The marks were written shortly before the install (or the install time is not known). */
    public static boolean fresh(Marks marks, long installedAt) { return installedAt <= 0 || marks.at() <= 0 || installedAt - marks.at() <= FRESH_MS; }
    /** The runs just handled (their keys) with those before, newest last, at most keep of them. */
    public static List<String> handled(Collection<String> before, Plan plan, int keep) {
        List<String> out = new ArrayList<>(before);
        for (List<Job> part : List.of(plan.resume(), plan.rearm(), plan.report())) for (Job j : part) { out.remove(j.key()); out.add(j.key()); }
        return out.size() <= keep ? out : new ArrayList<>(out.subList(out.size() - keep, out.size()));
    }

    // ── what a continued run is told ──

    /** The line a continued job says once, in its own place (its job line, its reply, its note, its room). */
    public static final String GOES_ON_LINE = "업데이트 뒤 이어서 해요";
    /**
     * Put before a phone or browser job's request when it goes on after an update: where it was cut, its last steps (what the
     * browser's journal or the phone job's line had), that the screen or page is read first and nothing done already is
     * repeated, and that a step that may have happened (a send, a post, a submit) waits for 준's word.
     */
    public static String carry(Job j, String journal) {
        StringBuilder b = new StringBuilder("[" + GOES_ON_LINE + "] 이 작업은 앱 업데이트로 중간에 끊겼다가 이어서 하는 거예요.");
        if (!j.step().isBlank()) b.append(" 끊긴 곳: ‘").append(j.step()).append("’.");
        if (journal != null && !journal.isBlank()) b.append("\n끊기기 전 기록:\n").append(journal.strip().length() > 2_000 ? journal.strip().substring(0, 2_000) + "…" : journal.strip());
        b.append("\n먼저 지금 ").append(j.kind() == Kind.WEB || j.kind() == Kind.BROWSER ? "페이지를 다시 읽고" : "화면을 보고")
            .append(" 어디까지 됐는지 확인한 뒤, 이미 된 단계는 되풀이하지 말고 남은 단계부터 하세요.")
            .append(" 끊기기 직전 동작(보내기·올리기·제출·전화)은 이미 됐을 수 있으니 결과를 확인하기 전에는 다시 누르지 마세요.");
        return b.toString();
    }
    /**
     * The steps a phone job going on after an update asks 준 about once before doing (AutomationGate's kinds by name): a send,
     * a post, a submit, a call or a confirm may have happened before the update. Opening, tapping through, typing and
     * reading just go on.
     */
    public static boolean asksFirst(String gateKind) { return java.util.Set.of("SEND", "POST", "SUBMIT", "CALL", "CONFIRM").contains(gateKind); }
    /** That step in a word, for the question. */
    public static String stepWord(String gateKind) {
        return switch (gateKind == null ? "" : gateKind) { case "SEND" -> "보내기"; case "POST" -> "올리기"; case "SUBMIT" -> "제출"; case "CALL" -> "전화 걸기"; case "CONFIRM" -> "확정"; default -> "누르기"; };
    }
    /**
     * Sent with a reply that goes on after an update, into the same message: the text so far (shown already, kept before the
     * rest), and the tool that was running when it was cut (it may have done what it does: not repeated, the answer says so).
     */
    public static String answerNote(String partial, String tool) {
        String so = partial == null ? "" : partial.strip();
        StringBuilder b = new StringBuilder("\n\n[앱 안내: 이 질문의 답을 쓰는 중에 앱이 업데이트돼 끊겼어요. 같은 답을 이어서 써 주세요.");
        if (!so.isEmpty()) b.append(" 이미 쓴 부분은 아래와 같고 화면에 그대로 남아 있어요. 그 뒤부터 이어서 쓰고, 앞부분을 되풀이하지 마세요.\n<이미_쓴_부분>\n")
            .append(so.length() > 12_000 ? so.substring(so.length() - 12_000) : so).append("\n</이미_쓴_부분>");
        if (tool != null && !tool.isBlank()) b.append("\n끊길 때 ‘").append(clip(tool, 120)).append("’ 중이었어요. 무언가를 바꾸는 도구였다면 이미 됐을 수 있으니 다시 하지 말고, 결과를 읽기만 하는 도구로 확인한 뒤 그 뒤부터 이어 가며 그렇다고 한 줄 말해 주세요.");
        return b.append("]").toString();
    }

    /**
     * '다시 하기' on a cut job of 퍼레's: the same request as 퍼레's tool call, to go through the same doors and checks again
     * (BuddyHands). The phone job keeps the app it was in, the browser job the site it was on (its host: the page is opened
     * again from there). Null when there is nothing to ask again.
     */
    public static JSONObject again(Kind kind, String ref) {
        if (kind == null || !kind.again) return null;
        JSONObject r; try { r = new JSONObject(ref == null || ref.isBlank() ? "{}" : ref); } catch (Exception bad) { return null; }
        String request = r.optString("request").strip(), who = r.optString("who").strip();
        if (request.isEmpty()) return null;
        JSONObject act = Jsons.obj("tool", kind == Kind.WEB ? "web_job" : "phone_job", "request", request);
        try {
            // BuddyJobs' own name for a job with no app or site ("폰 작업", "브라우저") is not one.
            if (kind == Kind.PHONE && !who.isEmpty() && !who.startsWith("‘") && !"폰 작업".equals(who)) act.put("app", who);
            if (kind == Kind.WEB && !who.isEmpty() && !"브라우저".equals(who)) act.put("url", who);
        } catch (Exception ignored) { /* a plain string always goes in */ }
        return act;
    }

    // ── what the notice says ──

    private static String why(boolean updated) { return updated ? "업데이트로" : "앱이 닫혀서"; }
    /** The one ongoing notice while jobs go on after an update: "업데이트 뒤 이어서 하는 중 · 작업창 작업, 메인 대화 답". */
    public static String going(List<Job> jobs) {
        Set<String> names = new LinkedHashSet<>(); for (Job j : jobs) names.add(j.kind().label);
        return "업데이트 뒤 이어서 하는 중" + (names.isEmpty() ? "" : " · " + String.join(", ", names));
    }
    /** A notice's title: a job that went on says so; a cut one says what stopped and why; one to turn back on, that it went off. */
    public static String title(Job j, boolean resumed, boolean updated) {
        if (resumed && !updated && j.kind() == Kind.WORK) return LabBook.ida(j.kind().label) + " 앱이 닫혀서 멈췄어요 · 열면 이어서 해요";
        if (resumed) return GOES_ON_LINE + " · " + j.kind().label;
        if (updated && j.kind().after == After.REARM) return LabBook.ida(j.kind().label) + " 업데이트로 꺼졌어요";
        return LabBook.ida(j.kind().label) + " " + why(updated) + " 멈췄어요";
    }
    /** Its text: what it was, where it was cut, and what to do now. */
    public static String text(Job j, boolean resumed, boolean updated) { return text(j, resumed, updated, ""); }
    /** As above, with why it could not go on after an update when that is known ("" none): said before what to do now. */
    public static String text(Job j, boolean resumed, boolean updated, String why) {
        String what = j.what().isBlank() ? "" : j.what();
        String at = j.step().isBlank() ? "" : "‘" + j.step() + "’에서 끊겼어요";
        String head = what.isEmpty() ? at : at.isEmpty() ? what : what + " · " + at;
        String tail;
        if (resumed) tail = switch (j.kind()) {
            case WORK -> updated ? "확인한 곳부터 이어서 하고, 이미 한 변경·코드·그림·팀 작업은 되풀이하지 않아요."
                : "앱을 열면 확인한 곳부터 읽기 전용으로 이어서 해요. 변경·코드·그림·팀 작업은 되풀이하지 않아요.";
            case LAB -> "남은 한도 그대로 이어서 연구해요.";
            case AGENT -> "같은 찾기를 처음부터 다시 하고 있어요.";
            default -> "이어서 하고 있어요.";
        };
        else if (updated && j.kind().after == After.REARM) tail = switch (j.kind()) {
            case SCREEN -> "Android는 화면 녹화를 시작할 때마다 직접 허락을 받아야 해서 저절로 다시 켜지 못했어요. ‘다시 켜기’를 누르면 허락 창이 떠요.";
            case RECORDING -> "Android는 앱이 뒤에서 마이크를 켜지 못하게 해서 저절로 다시 켜지 못했어요. ‘다시 켜기’를 누르면 바로 새로 녹음해요. 끊긴 녹음 파일은 열리지 않을 수 있어요.";
            default -> "Android는 앱이 뒤에서 마이크를 켜지 못하게 해서 저절로 다시 켜지 못했어요. ‘다시 켜기’를 누르면 바로 켜요.";
        };
        else tail = switch (j.kind()) {
            case ANSWER -> "눌러서 ‘이어서 답하기’로 이어 받을 수 있어요.";
            case PHONE, WEB -> updated ? "이어서 하지 못했어요. ‘다시 하기’를 누르면 처음부터 다시 해요." : "저절로 다시 하지 않았어요. ‘다시 하기’를 누르면 처음부터 다시 해요.";
            case VOICE_PHONE, BROWSER -> updated ? "이어서 하지 못했어요. 다시 시켜 주세요." : "보내기·누르기를 되풀이하지 않게 저절로 다시 하지 않았어요. 다시 시켜 주세요.";
            case WORK -> updated ? "저절로 이어 가지 못했어요. 눌러서 그 방에서 다시 시켜 주세요." : "눌러서 다시 해 주세요.";
            case VIDEO -> !updated ? "눌러서 다시 해 주세요." : "보냈는지 알 수 없어 두 개가 되지 않게 다시 보내지 않았어요. 갤러리에서 확인해 주세요.";
            case VOICE_CHAT -> "Android는 앱이 뒤에서 마이크를 켜지 못하게 해서 저절로 다시 켜지 못했어요. 눌러서 그 화면의 음성 버튼을 눌러 주세요.";
            case RECORDING -> "끊긴 녹음 파일은 열리지 않을 수 있어요. 다시 녹음하려면 눌러 주세요.";
            case SCREEN -> "끊긴 녹화 파일은 열리지 않을 수 있어요.";
            case BACKUP -> "백업·복원이 끝나지 않았어요. 눌러서 다시 해 주세요.";
            case VOICE, VOICE_CONTROL, BUDDY_VOICE -> "다시 켜려면 눌러 주세요.";
            case AGENT -> "눌러서 다시 찾아 주세요.";
            case LAB -> j.resumable() ? "눌러서 ‘이어서 연구’를 누르면 남은 한도 그대로 이어서 해요." : "눌러서 연구실에서 다시 시작해 주세요.";
            case TASK -> "기록에서 다시 요청할 수 있어요.";
            case MYTUBE -> "열어 둔 영상 대화 안에서만 돌던 일이라 이어 갈 곳이 없어요. 눌러서 같은 걸 다시 물어 주세요.";
            case BOARD -> "판서 수업은 그 판 화면에서 준비한 내용으로 쓰는 일이라 이어 갈 곳이 없어요. 눌러서 그 판에서 다시 시작해 주세요.";
            case SCHOOL -> "세팅은 열어 둔 창에만 채워지고 저장 전이라 이어 갈 곳이 없어요. 눌러서 ‘AI로 세팅’을 다시 눌러 주세요.";
            default -> "눌러서 다시 해 주세요.";
        };
        String said = why == null || why.isBlank() ? "" : clip(why, 160);
        if (!said.isEmpty()) tail = said + (said.endsWith(".") || said.endsWith("요") ? " " : ". ") + tail;
        return head.isEmpty() ? tail : head + "\n" + tail;
    }

    private static String clip(String value, int max) {
        String s = value == null ? "" : value.strip().replaceAll("\\s+", " ");
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
