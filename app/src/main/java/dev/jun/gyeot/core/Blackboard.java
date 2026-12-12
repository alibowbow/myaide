package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 상황판 (퍼레 두뇌 2.0 3단계, "모든 두뇌가 같이 보는 곳"): what has just happened, each kept as long as it matters (a thing done
 * for the user an hour or so, an app opened a quarter of an hour), what "그거" may point to (the last thing done or app opened),
 * what 퍼레 asked and has not heard back, what the talk is about, and how 퍼레 itself is (its needs and mood, from the home
 * screen's life, and its last words). The working brain (퍼레와 대화, the voice talk) reads it as a few lines (words); the home
 * screen's life reads it as data (forBoard) and writes 퍼레's needs back. Until then each part lived in its own place and none
 * saw the rest: the brain did not know 퍼레 had just asked a question, the home screen did not know what the user had just
 * done. Pure Java; the caller keeps its JSON (save).
 */
public final class Blackboard {
    /** Something that happened: its words, its kind (act, app, notice, talk), when, and how much it matters (1–3). */
    public record Event(String what, String kind, long at, int weight) {}
    public static final int KEEP = 40;
    private static final long MINUTE = 60_000L;
    private final JSONObject state;
    private Blackboard(JSONObject state) { this.state = state; }

    public static Blackboard read(String json) {
        JSONObject o;
        try { o = new JSONObject(json == null || json.isBlank() ? "{}" : json); } catch (Exception unreadable) { o = new JSONObject(); }
        return new Blackboard(o);
    }
    public String save() { return state.toString(); }

    // ── what happened ───────────────────────────────────────────────

    /**
     * How much an event still matters now: its weight, halved every 15 minutes × weight² (an app opened, 15 minutes; a thing
     * done for the user, an hour; something big, two and a quarter hours).
     */
    public static double salience(Event e, long now) {
        double half = 15.0 * MINUTE * e.weight() * e.weight();
        return e.weight() * Math.pow(0.5, Math.max(0, now - e.at()) / half);
    }
    /** Keeps an event (the same words within two minutes once), the newest KEEP. */
    public void event(String what, String kind, int weight, long now) {
        String w = clip(what, 80); if (w.isEmpty()) return;
        JSONArray all = state.optJSONArray("events"); if (all == null) { all = new JSONArray(); Jsons.put(state, "events", all); }
        for (int i = all.length() - 1; i >= 0; i--) { JSONObject e = all.optJSONObject(i); if (e != null && w.equals(e.optString("what")) && now - e.optLong("at") < 2 * MINUTE) return; }
        all.put(Jsons.obj("what", w, "kind", kind == null ? "" : kind, "at", now, "weight", Math.max(1, Math.min(3, weight))));
        while (all.length() > KEEP) all.remove(0);
    }
    /** The events that still matter (salience over 0.2), the most first, at most most. */
    public List<Event> recent(long now, int most) {
        List<Event> out = new ArrayList<>();
        JSONArray all = state.optJSONArray("events");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i); if (e == null) continue;
            Event ev = new Event(e.optString("what"), e.optString("kind"), e.optLong("at"), e.optInt("weight", 1));
            if (ev.at() <= now && salience(ev, now) > 0.2) out.add(ev);
        }
        out.sort(Comparator.comparingDouble((Event e) -> -salience(e, now)));
        return out.size() > most ? out.subList(0, most) : out;
    }

    // ── the talk ────────────────────────────────────────────────────

    private JSONObject part(String name) { JSONObject p = state.optJSONObject(name); if (p == null) { p = new JSONObject(); Jsons.put(state, name, p); } return p; }
    /** What "그거" may point to now: the last thing done or app opened ("알람 오전 7:00", "카카오톡"). */
    public void refers(String what, long now) { String w = clip(what, 60); if (!w.isEmpty()) { Jsons.put(part("talk"), "refers", w); Jsons.put(part("talk"), "refersAt", now); } }
    private static final Pattern ASKS = Pattern.compile("[?？]\\s*[~!]*\\s*\\S{0,3}$");
    /** The user said these words: the talk's topic, and 퍼레's question (if any) answered. */
    public void heard(String words, long now) {
        String w = clip(words, 60); if (w.isEmpty()) return;
        JSONObject talk = part("talk"); Jsons.put(talk, "topic", w); Jsons.put(talk, "topicAt", now); talk.remove("open"); talk.remove("openAt");
    }
    /**
     * 퍼레 said this (its last few lines kept); a question waits for its answer (open) until the user speaks: the whole line is
     * read for it (a question comes last, past where a long answer is cut), and its last sentence kept.
     */
    public void said(String line, long now) {
        String full = line == null ? "" : line.replaceAll("\\s+", " ").strip(); if (full.isEmpty()) return;
        JSONObject buddy = part("buddy"); JSONArray lines = buddy.optJSONArray("said"); if (lines == null) { lines = new JSONArray(); Jsons.put(buddy, "said", lines); }
        lines.put(clip(full, 80)); while (lines.length() > 5) lines.remove(0);
        if (ASKS.matcher(full).find()) {
            String question = full.replaceAll("^.*[.!。…~]\\s+(?=\\S)", "");
            Jsons.put(part("talk"), "open", clip(question, 80)); Jsons.put(part("talk"), "openAt", now);
        }
    }
    /** 퍼레's needs (0–1: bored, sleepy, curious, fond, playful) and mood, from the home screen's life (board.js). */
    public void buddy(JSONObject needs, String mood, long now) {
        JSONObject buddy = part("buddy"), kept = new JSONObject();
        for (String k : NEEDS) if (needs != null && needs.has(k)) Jsons.put(kept, k, Math.max(0, Math.min(1, needs.optDouble(k))));
        Jsons.put(buddy, "needs", kept); Jsons.put(buddy, "mood", clip(mood, 20)); Jsons.put(buddy, "needsAt", now);
    }
    /**
     * What 퍼레 looks like on the home screen now (board.js boardLooks, when it changes): what it wears or holds, the toys out,
     * the play it is in, each as its key and its name. The brains read it as fact (looksLine): 준, 2026-12-11, "모자를
     * 안썼는데.썼다그러네" — asked "지금 뭐 하고 있어?", the brain said "마녀 모자 쓰고 트리 구경하고 있었어" from a morning talk
     * ("요즘은 마녀 모자를 쓰고 트리 구경하는 게 제일 좋아"), nothing on its head; it had no way to know.
     */
    public void looks(List<String> wearKeys, List<String> wearNames, List<String> toyNames, String play, long now) {
        JSONObject l = new JSONObject();
        Jsons.put(l, "wear", new JSONArray(wearKeys == null ? List.of() : wearKeys));
        Jsons.put(l, "wearNames", new JSONArray(wearNames == null ? List.of() : wearNames));
        Jsons.put(l, "toys", new JSONArray(toyNames == null ? List.of() : toyNames));
        Jsons.put(l, "play", clip(play, 20)); Jsons.put(l, "at", now);
        Jsons.put(part("buddy"), "looks", l);
    }
    /** How long what the home screen said of 퍼레's looks is taken as now: its clothes asked for stay two hours. */
    public static final long LOOKS_MS = 3 * 60 * MINUTE;
    /** The keys of what 퍼레 wears now; null when the home screen has not said lately (not known). */
    public List<String> worn(long now) {
        JSONObject l = looksNow(now); if (l == null) return null;
        List<String> out = new ArrayList<>(); JSONArray w = l.optJSONArray("wear");
        for (int i = 0; w != null && i < w.length(); i++) out.add(w.optString(i));
        return out;
    }
    private JSONObject looksNow(long now) {
        JSONObject buddy = state.optJSONObject("buddy"), l = buddy == null ? null : buddy.optJSONObject("looks");
        return l == null || now - l.optLong("at") > LOOKS_MS || l.optLong("at") > now + MINUTE ? null : l;
    }
    /**
     * For the brains, apart from 상황판's other lines (those are said only when asked; this is what the user sees): what 퍼레
     * wears, the toys out, its play, as fact; "" when the home screen has not said lately.
     */
    public String looksLine(long now) {
        JSONObject l = looksNow(now); if (l == null) return "";
        List<String> wear = strings(l.optJSONArray("wearNames")), toys = strings(l.optJSONArray("toys"));
        String play = l.optString("play");
        return "퍼레(너)의 지금 모습(홈 화면에 보이는 그대로, 이게 사실): 입거나 든 것 " + (wear.isEmpty() ? "없음(기본 모습)" : String.join(", ", wear))
            + (toys.isEmpty() ? "" : " · 꺼내 둔 장난감 " + String.join(", ", toys)) + (play.isEmpty() ? "" : " · 하는 놀이 " + play)
            + ". 여기 없는 걸 지금 입었다·들었다·하고 있다고 말하지 마(전에 좋아한다고 한 것도 지금 한다는 뜻이 아니야; '방금 앱이 퍼레(너)에게 한 일'이 따로 적혀 있으면 그것도 사실).\n";
    }
    private static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) { String s = a.optString(i).strip(); if (!s.isEmpty() && !out.contains(s)) out.add(s); }
        return out;
    }
    public static final List<String> NEEDS = List.of("bored", "sleepy", "curious", "fond", "playful");
    private static final java.util.Map<String, String> NEED_WORDS = java.util.Map.of("bored", "심심함", "sleepy", "졸림", "curious", "궁금함", "fond", "사용자가 보고 싶음", "playful", "놀고 싶음");

    // ── read ────────────────────────────────────────────────────────

    /** For the brains: a few lines, only what is there and still matters ("" when nothing). */
    public String words(long now) {
        StringBuilder out = new StringBuilder();
        List<Event> recent = recent(now, 6);
        if (!recent.isEmpty()) {
            out.append("- 최근 일: ");
            for (int i = 0; i < recent.size(); i++) out.append(i == 0 ? "" : " · ").append(recent.get(i).what()).append(" (").append(ago(now - recent.get(i).at())).append(")");
            out.append('\n');
        }
        JSONObject talk = state.optJSONObject("talk");
        if (talk != null) {
            if (!talk.optString("refers").isEmpty() && now - talk.optLong("refersAt") < 30 * MINUTE) out.append("- '그거·아까 그거'가 가리킬 만한 것: ").append(talk.optString("refers")).append('\n');
            if (!talk.optString("open").isEmpty() && now - talk.optLong("openAt") < 20 * MINUTE) out.append("- 퍼레가 묻고 아직 답을 못 들은 것: ").append(talk.optString("open")).append('\n');
        }
        JSONObject buddy = state.optJSONObject("buddy");
        if (buddy != null && now - buddy.optLong("needsAt") < 30 * MINUTE) {
            JSONObject needs = buddy.optJSONObject("needs"); List<String> high = new ArrayList<>();
            for (String k : NEEDS) if (needs != null && needs.optDouble(k, 0) >= 0.7) high.add(NEED_WORDS.get(k));
            if (!high.isEmpty() || !buddy.optString("mood").isEmpty())
                out.append("- 퍼레(너)의 지금: ").append(high.isEmpty() ? "" : String.join(", ", high) + " 큼").append(!high.isEmpty() && !buddy.optString("mood").isEmpty() ? " · " : "").append(buddy.optString("mood").isEmpty() ? "" : "기분 " + buddy.optString("mood")).append('\n');
        }
        return out.length() == 0 ? "" : "상황판(지금까지의 흐름, 참고만 하고 먼저 늘어놓지 마):\n" + out;
    }
    /** For the home screen's life (board.js): what happened lately, the open question, the talk's topic. */
    public JSONObject forBoard(long now) {
        JSONArray events = new JSONArray(); for (Event e : recent(now, 6)) events.put(Jsons.obj("what", e.what(), "kind", e.kind(), "ago", (now - e.at()) / MINUTE));
        JSONObject talk = state.optJSONObject("talk"); if (talk == null) talk = new JSONObject();
        return Jsons.obj("events", events, "open", now - talk.optLong("openAt") < 20 * MINUTE ? talk.optString("open") : "", "topic", now - talk.optLong("topicAt") < 30 * MINUTE ? talk.optString("topic") : "");
    }

    /** What the user's memories say about them, as tags for 퍼레's own lines (talk.js "you-cat"): never the words themselves. */
    public static List<String> you(List<String> memories) {
        List<String> out = new ArrayList<>(); String all = String.join("\n", memories == null ? List.of() : memories).toLowerCase(Locale.ROOT);
        String[][] by = {{"cat", "고양이|냥이|집사(?!람)"}, {"dog", "강아지|반려견|댕댕"}, {"coffee", "커피|아메리카노|라떼"}, {"workout", "운동|헬스|러닝|달리기|필라테스|요가"},
            {"student", "학생|학교|시험|수업|과제"}, {"worker", "회사|출근|퇴근|직장|업무"}, {"gamer", "게임"}, {"music", "음악|노래|플레이리스트|콘서트"}, {"cook", "요리|레시피|베이킹"}};
        for (String[] b : by) if (Pattern.compile(b[1]).matcher(all).find()) out.add(b[0]);
        return out;
    }
    private static String ago(long ms) { long min = ms / MINUTE; return min < 1 ? "방금" : min < 60 ? min + "분 전" : (min / 60) + "시간 전"; }
    private static String clip(String s, int most) { String t = s == null ? "" : s.replaceAll("\\s+", " ").strip(); return t.length() <= most ? t : t.substring(0, most) + "…"; }
}
