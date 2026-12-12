package dev.jun.gyeot.core;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The avatar's own talk (준, 2026-12-11: "대화가 안돼 음성조작처럼 ai모델 연결시키라했디 음성조작패널 연결시키란게 아니자나"): 준
 * speaks or types on the avatar's stage, the model 음성조작 uses answers as the avatar, in one JSON line that says what it says, the
 * face it makes (LiveMotion.EXPRESSIONS) and a gesture (LiveMotion.GESTURES); the stage says it in 음성조작's voice with the mouth
 * moving. Plain: the instructions, the input with the last turns, and reading the answer (any model's way of writing it).
 */
public final class LiveAvatarChat {
    private LiveAvatarChat() {}
    /** Turns kept for the model to see (each 준's line and the avatar's answer). */
    public static final int KEEP = 8;

    public record Turn(boolean mine, String text) {}
    public record Answer(String say, String face, String move) {}

    public static String instructions(String name) {
        String n = name == null || name.isBlank() ? "아바타" : name.strip();
        return "너는 준의 휴대폰 화면 속에 사는 2D 라이브 아바타 '" + n + "'야. 준과 친구처럼 반말로 다정하고 밝게 이야기해.\n"
            + "답은 소리 내 읽혀: 한두 문장, 짧고 자연스러운 말투로. 마크다운·목록·이모지·링크는 쓰지 마.\n"
            + "모르는 건 모른다고 말하고, 지어내지 마. 휴대폰을 조작하거나 무언가를 보내고 사는 일은 여기서 하지 않아.\n"
            + "반드시 JSON 한 줄로만 답해: {\"say\":\"할 말\",\"face\":\"표정\",\"move\":\"동작\"}\n"
            + "face는 다음 중 하나: " + String.join(", ", LiveMotion.EXPRESSIONS.keySet()) + "\n"
            + "move는 다음 중 하나이거나 빈 문자열: " + String.join(", ", LiveMotion.GESTURES.keySet()) + "\n"
            + "말의 기분에 맞는 표정과 동작을 골라.";
    }

    /** The input: the last turns, then what 준 just said. */
    public static String input(List<Turn> turns, String words) {
        StringBuilder b = new StringBuilder();
        List<Turn> last = turns == null ? List.of() : turns.subList(Math.max(0, turns.size() - KEEP), turns.size());
        if (!last.isEmpty()) {
            b.append("지금까지 대화:\n");
            for (Turn t : last) b.append(t.mine() ? "준: " : "너: ").append(oneLine(t.text())).append('\n');
            b.append('\n');
        }
        b.append("준: ").append(oneLine(words)).append("\n\n위 말에 답해. JSON 한 줄만.");
        return b.toString();
    }

    /** The answer however it came: the JSON (in a code block or with words around it), or the plain words as what it says. */
    public static Answer read(String raw) {
        String text = raw == null ? "" : raw.strip();
        int open = text.indexOf('{'), close = text.lastIndexOf('}');
        if (open >= 0 && close > open) {
            try {
                JSONObject j = new JSONObject(text.substring(open, close + 1));
                String say = clean(j.optString("say", j.optString("text", "")));
                if (!say.isEmpty()) return new Answer(say, known(j.optString("face"), LiveMotion.EXPRESSIONS.keySet(), ""), known(j.optString("move"), LiveMotion.GESTURES.keySet(), ""));
            } catch (Exception notJson) { /* read as words */ }
        }
        String say = clean(text.replaceAll("(?s)```[a-z]*", "").replace("```", ""));
        return new Answer(say, "", "");
    }

    private static String known(String v, java.util.Set<String> keys, String none) {
        String k = v == null ? "" : v.strip().toLowerCase(java.util.Locale.ROOT);
        return keys.contains(k) ? k : none;
    }
    static String clean(String s) {
        String t = s == null ? "" : s.replaceAll("[*_#`>]+", "").replaceAll("\\s+", " ").strip();
        return t.length() > 400 ? t.substring(0, 400).strip() + "…" : t;
    }
    private static String oneLine(String s) { String t = s == null ? "" : s.replaceAll("\\s+", " ").strip(); return t.length() > 300 ? t.substring(0, 300) + "…" : t; }

    /** Keeps the last turns only. */
    public static List<Turn> add(List<Turn> turns, Turn t) {
        List<Turn> out = new ArrayList<>(turns == null ? List.of() : turns); out.add(t);
        while (out.size() > KEEP * 2) out.remove(0);
        return out;
    }
}
