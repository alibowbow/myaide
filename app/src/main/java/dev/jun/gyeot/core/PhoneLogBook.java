package dev.jun.gyeot.core;

import java.util.*;
/** Memory-only diagnostic log. A clear affects its observed prefix, not later diagnostic events. */
public final class PhoneLogBook {
    public static final long UNDO_MS = 300_000;
    /** Every voice tool call and reply is logged now (VoiceToolLog), so a call takes more lines than it did. */
    private static final int LIMIT = 200;
    private record Entry(long sequence, String text) {}
    public static final class Snapshot {
        public final String id = UUID.randomUUID().toString();
        public final long generation, through;
        public final int count;
        private Snapshot(long generation,long through,int count) { this.generation=generation;this.through=through;this.count=count; }
    }
    public static final class Receipt {
        public final String operation, snapshot;
        public final long through, generation;
        public final int cleared;
        private boolean restored;
        private Receipt(String operation,Snapshot snapshot,long generation,int cleared) {
            this.operation=operation;this.snapshot=snapshot.id;this.through=snapshot.through;this.generation=generation;this.cleared=cleared;
        }
    }
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final LinkedHashMap<String,Receipt> receipts = new LinkedHashMap<>();
    private long sequence,generation;
    private Receipt undo;
    private ArrayList<Entry> removed = new ArrayList<>();
    private long undoUntil;
    public synchronized void add(String text) { entries.add(new Entry(++sequence,text)); trim(); }
    private void trim() { while(entries.size()>LIMIT) entries.remove(0); }
    /**
     * The log as read: one line a step, and an empty line where GAP_S seconds or more went by between two steps (준: "폰조작 로그
     * 시간간격 두고 일어난 기록이면 줄 띄우기 좀 해줘 구분가게"), so each command's lines stand together.
     */
    public synchronized String text() { return text(entries); }
    /**
     * The latest burst only (준: "폰조작 로그 전체복사하기랑 최근 로그 복사하기를 따로 만들어줘"): the lines since the last pause
     * of RECENT_GAP_S or more, laid out as text() lays them out.
     */
    public synchronized String recentText() {
        int from = entries.size() - 1;
        int after = from >= 0 ? seconds(entries.get(from).text) : -1;
        while (from > 0) {
            int at = seconds(entries.get(from - 1).text);
            if (at >= 0 && after >= 0 && gap(at, after) >= RECENT_GAP_S) break;
            from--;
            if (at >= 0) after = at;
        }
        return text(entries.subList(Math.max(0, from), entries.size()));
    }
    /** The pause (seconds) that starts a new burst for recentText. */
    public static final int RECENT_GAP_S = 120;
    /** The lines in the latest burst (recentText), for its chip. */
    public synchronized int recentCount() { String t = recentText(); return t.isEmpty() ? 0 : (int) t.lines().filter(l -> !l.isBlank()).count(); }
    private static String text(List<Entry> lines) {
        StringBuilder out = new StringBuilder();
        int before = -1;
        for (Entry e : lines) {
            int at = seconds(e.text);
            if (out.length() > 0) out.append(before >= 0 && at >= 0 && apart(before, at) ? "\n\n" : "\n");
            out.append(e.text);
            if (at >= 0) before = at;
        }
        return out.toString();
    }
    /** Seconds between two lines for an empty line between them. */
    public static final int GAP_S = 6;
    /** Whether two times of day (seconds) are GAP_S or more apart, over midnight too. */
    static boolean apart(int before, int at) {
        int gap = gap(before, at);
        return gap >= GAP_S && gap < 12 * 3600;
    }
    /** Seconds from one time of day to a later one, over midnight too. */
    static int gap(int before, int at) { int gap = at - before; return gap < 0 ? gap + 24 * 3600 : gap; }
    /** A line's time of day in seconds ("21:39:45 …", an old "21:42 …" too), -1 when it starts with none. */
    static int seconds(String line) {
        java.util.regex.Matcher m = TIME.matcher(line == null ? "" : line);
        if (!m.lookingAt()) return -1;
        return Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + (m.group(3) == null ? 0 : Integer.parseInt(m.group(3)));
    }
    private static final java.util.regex.Pattern TIME = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?=\\s)");
    /** The number of lines kept (empty lines between steps not counted). */
    public synchronized int count() { return entries.size(); }
    public synchronized Snapshot snapshot() { return new Snapshot(generation,sequence,entries.size()); }
    public synchronized Receipt receipt(String operation) { return receipts.get(operation); }
    public synchronized Receipt clear(String operation,Snapshot snapshot,long now) {
        if(operation==null||operation.isBlank()||snapshot==null) throw new IllegalArgumentException("기록 정리 대상을 확인하지 못했어요.");
        Receipt prior=receipts.get(operation); if(prior!=null) return prior;
        if(snapshot.generation!=generation) throw new IllegalStateException("기록 상태가 바뀌어 이전 정리 요청을 취소했어요.");
        ArrayList<Entry> taken=new ArrayList<>();
        entries.removeIf(e->{if(e.sequence<=snapshot.through){taken.add(e);return true;}return false;});
        Receipt receipt=new Receipt(operation,snapshot,++generation,taken.size());
        receipts.put(operation,receipt);while(receipts.size()>32)receipts.remove(receipts.keySet().iterator().next());
        undo=receipt;removed=taken;undoUntil=now+UNDO_MS;
        return receipt;
    }
    public synchronized boolean verified(Receipt receipt) {
        return receipt!=null && !receipt.restored && receipts.get(receipt.operation)==receipt && entries.stream().noneMatch(e->e.sequence<=receipt.through);
    }
    public synchronized long undoRemaining(Receipt receipt,long now) { expire(now);return undo==receipt&&!removed.isEmpty()?Math.max(0,undoUntil-now):0; }
    public synchronized boolean canUndo(long now) { expire(now);return undo!=null&&!removed.isEmpty(); }
    public synchronized int undo(long now) {
        expire(now);if(undo==null)return 0;
        int count=removed.size();entries.addAll(removed);entries.sort(Comparator.comparingLong(Entry::sequence));trim();
        generation++;undo.restored=true;removed.clear();undo=null;return count;
    }
    private void expire(long now) { if(undo!=null&&now>=undoUntil){removed.clear();undo=null;} }
}
