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
 * What the app is doing now, as one list the jobs report to (준: "업데이트 중에 작업이 중단되지 않도록 해줘"). Installing a new
 * version ends the app's process, and everything in it with it. The updater reads this list to wait until it is empty
 * (UpdateHold), and a small copy of it is kept on disk (marks) so that the next process knows what the last one was cut in
 * the middle of: a job with durable state of its own goes on by itself after the update, once; any other is told, with
 * what was cut and where, never repeated by itself (afterCut). Pure: the app's RunningWork fills it, writes the marks off the
 * main thread and acts on the plan.
 */
public final class InFlight {
    private InFlight() {}

    /**
     * A kind of work: its name as the user knows it, whether it can go on after a cut by itself (its own saved state carries
     * it), whether it acts on the phone or a website (sends, posts, calls: never repeated without 준 asking again), whether
     * '다시 하기' can start it again from what was asked, and where a tap on its notice opens: a screen ("lab", "board",
     * "screen" …) or a settings page ("settings:control"), the one where the job is started again.
     */
    public enum Kind {
        WORK("작업창 작업", true, false, false, "work"),
        LAB("연구실 연구", true, false, false, "lab"),
        AGENT("에이전트 찾기", true, false, false, "home"),
        TASK("조사·분석 작업", false, false, false, "records"),
        ANSWER("메인 대화 답", false, false, false, "chat"),
        PHONE("퍼레의 폰 조작", false, true, true, "home"),
        WEB("퍼레의 브라우저 작업", false, true, true, "browser"),
        VOICE_PHONE("음성 비서의 폰 조작", false, true, false, "main"),
        BROWSER("브라우저 작업", false, true, false, "browser"),
        VIDEO("영상 만들기", false, false, false, "gallery"),
        MYTUBE("마이튜브 요약·그림", false, false, false, "mytube"),
        MP3("MP3 만들기", false, false, false, "mytube"),
        BOARD("판서 수업", false, false, false, "board"),
        PROJECT("프로젝트 만들기", false, false, false, "project"),
        LINUX("앱 안 리눅스 설치", false, false, false, "settings:antigravity"),
        BACKUP("드라이브 백업·복원", false, false, false, "settings:backup"),
        RECORDING("녹음", false, false, false, "records"),
        SCREEN("화면 녹화", false, false, false, "screen"),
        VOICE("음성 대화", false, false, false, "main"),
        VOICE_CONTROL("음성조작 모드", false, false, false, "settings:control"),
        BUDDY_VOICE("퍼레와 음성 대화", false, false, false, "home"),
        SCHOOL("나의학교 선생님 세팅", false, false, false, "school");

        public final String label, place; final boolean resumes; public final boolean acts, again;
        Kind(String label, boolean resumes, boolean acts, boolean again, String place) {
            this.label = label; this.resumes = resumes; this.acts = acts; this.again = again; this.place = place;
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
        /** It goes on by itself after a cut: its kind can, it said it can, and it never acts on the phone or a site. */
        public boolean resumes() { return kind.resumes && resumable && !kind.acts; }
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

    /** What a sync changed: nothing, only a step (written now and then), or the jobs themselves (written at once). */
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
     * What to do with the jobs the last process was cut in: updated when the version changed since (an install, not a crash);
     * after an update, resume the ones that go on by themselves and whose own state says they can; tell the rest. A run
     * handled already (a second broadcast, a second start: by its key, id and start) is neither: nothing runs twice. A
     * resumable job whose state says it ended after the last write is left alone (there is nothing to say); one that cannot
     * go on is told. After a crash (the same version) nothing goes on by itself but a 작업창 room (its own recovery is
     * read-only and counts its resumes): a run resumed after an update that then crashed the app would otherwise start again
     * at every start; it is told, with the way to go on by hand.
     */
    public record Plan(boolean updated, List<Job> resume, List<Job> report) {
        public boolean empty() { return resume.isEmpty() && report.isEmpty(); }
    }
    public static Plan afterCut(Marks marks, long versionNow, Set<String> handled, Function<Job, Fate> fate) {
        boolean updated = marks.version() != 0 && marks.version() != versionNow;
        List<Job> resume = new ArrayList<>(), report = new ArrayList<>(); Set<String> seen = new LinkedHashSet<>();
        for (Job j : marks.jobs()) {
            if (!seen.add(j.key()) || handled.contains(j.key())) continue;
            if (!j.resumes()) { report.add(j); continue; }
            Fate f = fate == null ? Fate.GOES_ON : fate.apply(j);
            if (f == Fate.ENDED) continue;
            if (f == Fate.GOES_ON && (updated || j.kind() == Kind.WORK)) resume.add(j); else report.add(j);
        }
        return new Plan(updated, resume, report);
    }
    /** The runs just handled (their keys) with those before, newest last, at most keep of them. */
    public static List<String> handled(Collection<String> before, Plan plan, int keep) {
        List<String> out = new ArrayList<>(before);
        for (Job j : plan.resume()) { out.remove(j.key()); out.add(j.key()); }
        for (Job j : plan.report()) { out.remove(j.key()); out.add(j.key()); }
        return out.size() <= keep ? out : new ArrayList<>(out.subList(out.size() - keep, out.size()));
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
            if (kind == Kind.PHONE && !who.isEmpty() && !who.startsWith("‘")) act.put("app", who);
            if (kind == Kind.WEB && !who.isEmpty()) act.put("url", who);
        } catch (Exception ignored) { /* a plain string always goes in */ }
        return act;
    }

    // ── what the notice says ──

    private static String why(boolean updated) { return updated ? "업데이트로" : "앱이 닫혀서"; }
    /** A notice's title: a resumed job says it goes on after the update; a cut one says what stopped and why. */
    public static String title(Job j, boolean resumed, boolean updated) {
        if (resumed && j.kind() == Kind.WORK) return LabBook.ida(j.kind().label) + " " + why(updated) + " 멈췄어요 · 열면 이어서 해요";
        if (resumed) return (updated ? "업데이트 뒤 " : "앱이 다시 열려 ") + "이어서 하고 있어요 · " + j.kind().label;
        return LabBook.ida(j.kind().label) + " " + why(updated) + " 멈췄어요";
    }
    /** Its text: what it was, where it was cut, and what to do now. */
    public static String text(Job j, boolean resumed, boolean updated) {
        String what = j.what().isBlank() ? "" : j.what();
        String at = j.step().isBlank() ? "" : "‘" + j.step() + "’에서 끊겼어요";
        String head = what.isEmpty() ? at : at.isEmpty() ? what : what + " · " + at;
        String tail;
        if (resumed) tail = switch (j.kind()) {
            case WORK -> "확인한 곳부터 이어서 하고, 이미 한 변경은 되풀이하지 않아요.";
            case LAB -> "남은 한도 그대로 이어서 연구해요.";
            case AGENT -> "같은 찾기를 처음부터 다시 하고 있어요.";
            default -> "이어서 하고 있어요.";
        };
        else tail = switch (j.kind()) {
            case ANSWER -> "눌러서 ‘이어서 답하기’로 이어 받을 수 있어요.";
            case PHONE, WEB -> "저절로 다시 하지 않았어요. ‘다시 하기’를 누르면 처음부터 다시 해요.";
            case VOICE_PHONE, BROWSER -> "보내기·누르기를 되풀이하지 않게 저절로 다시 하지 않았어요. 다시 시켜 주세요.";
            case RECORDING -> "끊긴 녹음 파일은 열리지 않을 수 있어요. 다시 녹음하려면 눌러 주세요.";
            case SCREEN -> "끊긴 녹화 파일은 열리지 않을 수 있어요.";
            case BACKUP -> "백업·복원이 끝나지 않았어요. 눌러서 다시 해 주세요.";
            case VOICE, VOICE_CONTROL, BUDDY_VOICE -> "다시 켜려면 눌러 주세요.";
            case AGENT -> "눌러서 다시 찾아 주세요.";
            case LAB -> j.resumable() ? "눌러서 ‘이어서 연구’를 누르면 남은 한도 그대로 이어서 해요." : "눌러서 연구실에서 다시 시작해 주세요.";
            case TASK -> "기록에서 다시 요청할 수 있어요.";
            default -> "눌러서 다시 해 주세요.";
        };
        return head.isEmpty() ? tail : head + "\n" + tail;
    }

    private static String clip(String value, int max) {
        String s = value == null ? "" : value.strip().replaceAll("\\s+", " ");
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
