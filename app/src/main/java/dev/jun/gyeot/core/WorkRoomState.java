package dev.jun.gyeot.core;

import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Room-local display state, fenced by the exact run owner rather than a reusable room ID. */
public final class WorkRoomState {
    public static final class Snapshot {
        public final boolean present;
        public final String text, stage, author, model;
        /** 모델 API가 공개한 추론 요약만 담는다. 답변 본문이나 도구 입력으로 사용하지 않는다. */
        public final String summary;
        private Snapshot(boolean present, String text, String stage, String author, String model) {
            this(present, text, stage, author, model, "");
        }
        private Snapshot(boolean present, String text, String stage, String author, String model, String summary) {
            this.present = present; this.text = text; this.stage = stage; this.author = author; this.model = model;
            this.summary = summary;
        }
    }
    private static final Snapshot EMPTY = new Snapshot(false, "", "", "", "");
    private static final class Entry {
        final Object token;
        Snapshot state;
        Entry(Object token, Snapshot state) { this.token = token; this.state = state; }
    }
    private final Map<String, Entry> rooms = new HashMap<>();
    private static String value(String text) { return text == null ? "" : text; }

    public synchronized void begin(String id, Object token, String author, String model) {
        if (token == null) throw new NullPointerException("run owner");
        rooms.put(id, new Entry(token, new Snapshot(true, "", "차례를 기다리는 중", value(author), value(model))));
    }
    public synchronized boolean update(String id, Object token, String text, String stage, String author, String model) {
        Entry entry = rooms.get(id);
        if (entry == null || entry.token != token) return false;
        Snapshot old = entry.state;
        boolean switched = (author != null && !author.equals(old.author)) || (model != null && !model.equals(old.model));
        entry.state = new Snapshot(true, text == null ? old.text : text, stage == null ? old.stage : stage,
                author == null ? old.author : author, model == null ? old.model : model, switched ? "" : old.summary);
        return true;
    }
    /** 누적 공개 요약의 스냅샷. 취소되거나 교체된 실행의 늦은 이벤트는 무시한다. */
    public synchronized boolean updateSummary(String id, Object token, String summary) {
        Entry entry = rooms.get(id);
        if (entry == null || entry.token != token) return false;
        Snapshot old = entry.state;
        String next = value(summary);
        if (next.equals(old.summary)) return false;
        entry.state = new Snapshot(true, old.text, old.stage, old.author, old.model, next);
        return true;
    }
    public synchronized Snapshot get(String id) { Entry entry = rooms.get(id); return entry == null ? EMPTY : entry.state; }
    public synchronized boolean remove(String id, Object token) {
        Entry entry = rooms.get(id);
        if (entry == null || entry.token != token) return false;
        rooms.remove(id); return true;
    }
    public synchronized boolean isEmpty() { return rooms.isEmpty(); }
    /** The rooms whose runs go on now (RunningWork). */
    public synchronized java.util.List<String> ids() { return new java.util.ArrayList<>(rooms.keySet()); }

    /** Display/persist a local terminal snapshot; never assert that remote effects were cancelled. */
    public static JSONArray locallyStoppedTeam(JSONArray source) {
        JSONArray result = source == null ? new JSONArray() : Jsons.copy(source);
        for (int i = 0; i < result.length(); i++) {
            JSONObject row = result.optJSONObject(i);
            if (row == null) continue;
            String state = row.optString("state");
            if ("running".equals(state) || "queued".equals(state)) {
                Jsons.put(row, "state", "cancelled");
                Jsons.put(row, "localStop", true);
                Jsons.put(row, "error", "기기에서 중지했어요. 이미 보낸 요청과 원격 변경의 종료 여부는 확인되지 않았어요.");
            }
        }
        return result;
    }
}
