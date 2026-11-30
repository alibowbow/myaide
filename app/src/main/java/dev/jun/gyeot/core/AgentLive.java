package dev.jun.gyeot.core;

/**
 * One preset's run of 에이전트 바로가기 while it goes (AgentRunner keeps one per preset; 준, 2026-11-30: "에이전트 눌러도
 * 검색중이라고만 뜨고 뉴스는 안 떠"): what its AI does now, the searches it ran so far (web, pages it read, X) with the last
 * query it said, when it last heard from the AI, and the answer as it streams in. The job's line under the home screen's
 * search says doing() ("웹 2번 · X 3번 검색", "답을 쓰는 중"), the live sheet (AgentActivity) says now() and tally() over the
 * answer so far. Pure Java and thread-safe: the run's thread writes, the main thread reads.
 */
public final class AgentLive {
    public static final String WRITING = "답을 쓰는 중", THINKING = "생각하는 중";
    public final String preset, by; public final long started;
    private String stage = "";
    private OpenAiProtocol.Searches searches = OpenAiProtocol.Searches.NONE;
    private final StringBuilder text = new StringBuilder();
    private long heard;
    private int version;

    /** by: the AI it asks ("Grok", or the main chat's AI by its name). */
    public AgentLive(String preset, String by, long started) {
        this.preset = preset == null ? "" : preset; this.by = by == null || by.isBlank() ? "AI" : by.strip(); this.started = started;
    }
    /** What it does now (a stream's stage: 생각하는 중, 웹 검색 중, X 검색 중, 답을 쓰는 중); "" leaves it. */
    public synchronized void stage(String now) { if (now != null && !now.isBlank() && !now.equals(stage)) { stage = now.strip(); version++; } }
    /** Its searches so far, as the stream counts them (a new round, after a refusal before any work, counts again). */
    public synchronized void searches(OpenAiProtocol.Searches s) { if (s != null && !s.equals(searches)) { searches = s; version++; } }
    /** A piece of the answer as it streams in: it writes now. */
    public synchronized void text(String delta) {
        if (delta == null || delta.isEmpty()) return;
        text.append(delta); stage = WRITING; version++;
    }
    /** It heard from the AI at now (any event). */
    public synchronized void heard(long now) { heard = Math.max(heard, now); }
    public synchronized long heard() { return heard; }
    public synchronized String text() { return text.toString(); }
    public synchronized String stage() { return stage; }
    public synchronized OpenAiProtocol.Searches searches() { return searches; }
    /** Changes with every change worth drawing again. */
    public synchronized int version() { return version; }

    /**
     * The job line's words: 답을 쓰는 중 while it writes; the searches so far while it searches or thinks between them ("웹 2번 ·
     * X 3번 검색"); 생각하는 중 before any; "Grok에 묻는 중" until the AI said anything.
     */
    public synchronized String doing() {
        if (WRITING.equals(stage)) return WRITING;
        String counted = counted(searches);
        if (!counted.isEmpty()) return counted;
        if (searches.pages() > 0) return "웹 페이지 읽는 중";
        if (!stage.isEmpty()) return stage;
        return by + "에 묻는 중";
    }
    /** "웹 2번 · X 3번 검색", "X 3번 검색", "" for none. */
    static String counted(OpenAiProtocol.Searches s) {
        if (s.web() == 0 && s.x() == 0) return "";
        return (s.web() > 0 ? "웹 " + s.web() + "번" : "") + (s.web() > 0 && s.x() > 0 ? " · " : "") + (s.x() > 0 ? "X " + s.x() + "번" : "") + " 검색";
    }
    /** The sheet's line for now: what it does, with the query a search said ("X 검색 중 · ‘코스피 외국인’"). */
    public synchronized String now() {
        String doing = stage.isEmpty() ? by + "에 묻는 중" : stage;
        boolean searching = stage.endsWith("검색 중") || stage.equals("웹 페이지 읽는 중");
        return searching && !searches.query().isEmpty() ? doing + " · ‘" + searches.query() + "’" : doing;
    }
    /** The searches so far in words ("웹 검색 2번 · 페이지 1개 · X 검색 3번"), "" for none. */
    public synchronized String tally() {
        StringBuilder b = new StringBuilder();
        if (searches.web() > 0) b.append("웹 검색 ").append(searches.web()).append("번");
        if (searches.pages() > 0) b.append(b.length() > 0 ? " · " : "").append("페이지 ").append(searches.pages()).append("개");
        if (searches.x() > 0) b.append(b.length() > 0 ? " · " : "").append("X 검색 ").append(searches.x()).append("번");
        return b.toString();
    }
    /** "0:42", "12:05": how long it has run, as the line and the sheet show it. */
    public static String elapsed(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }
}
