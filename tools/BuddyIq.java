package dev.jun.gyeot;

import dev.jun.gyeot.core.ChatStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 퍼레 지능 점검 (퍼레 두뇌 2.0 1단계, "지능 점검: 대화 이어 가기, 기억, 상식, 날짜 추론, 약속 지키기, 한국어 자연스러움 … 큰 무료
 * 모델이 채점해서 버전마다 점수를 남겨요"), off the phone: each question in app/src/main/assets/buddy/iq.json goes to 퍼레와 대화 as
 * the app sends it (its rules, the tool groups the words are about, the talk before it, its retry when it only promised) on
 * NVIDIA NIM, then a big free model marks the answer 0–10 against what a good one does. A promise also needs its thing to do
 * (a 할일 line with the tool named). Prints the marks and adds a row to tools/iq_scores.json (the version, the models, each
 * kind's mark out of 100). Run by tools/buddy_iq.py.
 */
public final class BuddyIq {
    private BuddyIq() {}
    static final String JUDGE = """
        너는 한국어 AI 비서의 답을 채점하는 엄격한 채점자야. 기준 시각과 대화, 질문, 좋은 답의 조건, 실제 답을 받는다.
        좋은 답의 조건을 얼마나 지켰는지 0~10점으로 매겨. 사실이 틀리면 4점 이하, 조건을 거의 다 지키면 9~10점.
        '할일:' 줄은 앱이 실행하는 할 일이야(예: 할일: {"tool":"alarm","hour":7}). 할 일로 답한 건 그 할 일을 한 것으로 본다.
        JSON만 답해: {"score": 0~10 정수, "why": "한 문장"}""";

    public static void main(String[] args) throws Exception {
        String file = "app/src/main/assets/buddy/iq.json", out = "tools/iq_scores.json", model = dev.jun.gyeot.core.NimProtocol.MODEL, judge = dev.jun.gyeot.core.NimProtocol.MODEL, only = null, version = "";
        boolean save = true;
        for (int i = 0; i < args.length; i++) switch (args[i]) {
            case "--file" -> file = args[++i];
            case "--scores" -> out = args[++i];
            case "--model" -> model = args[++i];
            case "--judge" -> judge = args[++i];
            case "--only" -> only = args[++i];
            case "--version" -> version = args[++i];
            case "--no-save" -> save = false;
            case "--raw" -> BuddyEval.raw = true;
            default -> { System.err.println("모르는 인자: " + args[i]); System.exit(2); }
        }
        JSONObject exam = new JSONObject(Files.readString(Path.of(file)));
        String now = exam.getString("now");
        JSONArray items = exam.getJSONArray("items");
        String key = firstNonBlank(System.getenv("NIM_API_KEY"), System.getenv("NVIDIA_API_KEY"), "proxy-injected");
        System.out.println("퍼레 지능 점검 · 문제 " + items.length() + "개 · 답 " + model + " · 채점 " + judge + " · 기준 시각 " + now);
        Map<String, List<Integer>> byKind = new LinkedHashMap<>(); List<String> low = new ArrayList<>(), skipped = new ArrayList<>();
        int asked = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (only != null && !item.getString("id").contains(only) && !item.getString("kind").equals(only)) continue;
            String answer = ""; int score = 0; String why = "";
            // NIM's free tier refuses with 429 when asked too fast: a pause between questions, and one wait out of a refusal.
            if (asked > 0) Thread.sleep(3000);
            try {
                for (int attempt = 0; ; attempt++) {
                    try { answer = answer(key, model, now, item); score = mark(key, judge, now, item, answer); why = lastWhy; break; }
                    catch (BuddyEval.Refused busy) { if (busy.status != 429 || attempt > 0) throw busy; Thread.sleep(20_000); }
                }
            } catch (BuddyEval.Refused refused) {
                if (asked == 0 && refused.status != 429) { System.out.println("NVIDIA NIM이 받지 않았어요 (HTTP " + refused.status + ")"); System.exit(1); }
                // Not marked: a refusal is the free tier's, not 퍼레's answer (it counted as 0 before).
                skipped.add(item.getString("id")); System.out.println("   건너뜀  " + item.getString("id") + " (HTTP " + refused.status + ")"); asked++; continue;
            }
            asked++;
            byKind.computeIfAbsent(item.getString("kind"), k -> new ArrayList<>()).add(score);
            String line = String.format(Locale.ROOT, "  %2d/10  %-18s %s", score, item.getString("id"), oneLine(answer, 90));
            System.out.println(line + (score < 7 ? "\n         ↳ " + why : "")); System.out.flush();
            if (score < 7) low.add(item.getString("id") + " (" + score + "): " + why);
        }
        JSONObject kinds = new JSONObject(); int total = 0, count = 0;
        System.out.println();
        for (Map.Entry<String, List<Integer>> e : byKind.entrySet()) {
            int sum = 0; for (int v : e.getValue()) sum += v;
            int mark = Math.round(sum * 10f / e.getValue().size());
            kinds.put(e.getKey(), mark); total += sum; count += e.getValue().size();
            System.out.println("  " + name(e.getKey()) + " " + mark + "점");
        }
        int overall = count == 0 ? 0 : Math.round(total * 10f / count);
        System.out.println("종합 " + overall + "점 / 100" + (skipped.isEmpty() ? "" : " · 무료 한도로 건너뛴 문제 " + skipped.size() + "개: " + String.join(", ", skipped)));
        if (save && only == null && count > 0) {
            Path scores = Path.of(out);
            JSONArray rows = Files.exists(scores) ? new JSONArray(Files.readString(scores)) : new JSONArray();
            rows.put(new JSONObject().put("when", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(new Date())).put("version", version)
                .put("brain", model).put("judge", judge).put("questions", count).put("overall", overall).put("kinds", kinds).put("low", new JSONArray(low)).put("skipped", new JSONArray(skipped)));
            Files.writeString(scores, rows.toString(1) + "\n");
            System.out.println("점수를 남겼어요: " + out);
        }
    }

    /** The answer 퍼레와 대화 gives (BuddyTalk.chatAnswered as BuddyEval.chat sends it), with its 할일 line. */
    static String answer(String key, String model, String now, JSONObject item) throws Exception {
        String said = item.getString("said");
        JSONArray history = item.optJSONArray("history"); if (history == null) history = new JSONArray();
        String before = history.length() == 0 ? "" : history.getJSONObject(history.length() - 1).optString("text");
        boolean full = dev.jun.gyeot.core.BuddyMind.mayAct(said) || dev.jun.gyeot.core.BuddyMind.mayAct(before);
        String acts = full ? BuddyPrompt.acts(BuddyTools.groups(said, before)) : BuddyPrompt.ACTS_LITE;
        String instructions = BuddyPrompt.chatRules(BuddyEval.persona(), now) + acts + BuddyPrompt.CHAT_PHONE + "휴대폰 상태: 배터리 80%. 와이파이 연결.\n" + BuddyEval.world();
        JSONArray messages = new JSONArray().put(new JSONObject().put("role", "user").put("content", BuddyPrompt.chatInput(history.toString(), said)));
        String text = clean(BuddyEval.send(key, BuddyEval.request(model, instructions, messages), null).text());
        // As the app: a talk taken for chitchat that asks for a thing, or a group too few, is asked again in full.
        if (BuddyPrompt.wantsMore(text)) {
            String all = BuddyPrompt.chatRules(BuddyEval.persona(), now) + BuddyPrompt.ACTS + BuddyPrompt.CHAT_PHONE + "휴대폰 상태: 배터리 80%. 와이파이 연결.\n" + BuddyEval.world();
            text = clean(BuddyEval.send(key, BuddyEval.request(model, all, messages), null).text()); instructions = all;
        }
        boolean back = BuddyPrompt.act(text) == null && dev.jun.gyeot.core.BuddyChat.asksBack(said, text);
        if (BuddyPrompt.act(text) == null && (dev.jun.gyeot.core.BuddyChat.promised(text) || back)) {
            String retry = clean(BuddyEval.send(key, BuddyEval.request(model, instructions + (back ? BuddyPrompt.DONT_ASK : BuddyPrompt.DO_IT_NOW), messages), null).text());
            if (BuddyPrompt.act(retry) != null || !retry.isBlank() && !dev.jun.gyeot.core.BuddyChat.promised(retry)) text = retry;
        }
        if (BuddyEval.raw) System.out.println("    ↳ " + text.replace("\n", " ⏎ "));
        return text;
    }
    private static String lastWhy = "";
    /** The judge's mark 0–10; a promise without its thing to do is 0 whatever its words. */
    static int mark(String key, String judge, String now, JSONObject item, String answer) throws Exception {
        String tool = item.optString("tool");
        if (!tool.isEmpty()) {
            JSONObject act = BuddyPrompt.act(answer);
            if (act == null || !act.optString("tool").matches(tool)) { lastWhy = "할 일(" + tool + ")을 걸지 않고 말로만 답했어요"; return 0; }
        }
        if (answer.isBlank()) { lastWhy = "빈 답"; return 0; }
        StringBuilder talk = new StringBuilder();
        JSONArray history = item.optJSONArray("history");
        for (int i = 0; history != null && i < history.length(); i++) { JSONObject t = history.getJSONObject(i); talk.append("me".equals(t.optString("who")) ? "사용자: " : "퍼레: ").append(t.optString("text")).append('\n'); }
        String ask = "기준 시각: " + now + "\n대화:\n" + (talk.length() == 0 ? "(없음)\n" : talk) + "질문: " + item.getString("said") + "\n좋은 답의 조건: " + item.getString("want") + "\n실제 답:\n" + answer;
        JSONArray messages = new JSONArray().put(new JSONObject().put("role", "user").put("content", ask));
        String said = clean(BuddyEval.send(key, BuddyEval.request(judge, JUDGE, messages), null).text());
        JSONObject got = null;
        java.util.regex.Matcher json = java.util.regex.Pattern.compile("(?s)\\{[^{}]*\"score\"[^{}]*\\}").matcher(said);
        if (json.find()) try { got = new JSONObject(json.group()); } catch (Exception unreadable) { got = null; }
        if (got == null) { lastWhy = "채점을 읽지 못했어요: " + oneLine(said, 60); return 0; }
        lastWhy = got.optString("why");
        return Math.max(0, Math.min(10, got.optInt("score", 0)));
    }
    private static String clean(String text) { return text == null ? "" : text.replaceAll("(?s)<think>.*?</think>", "").strip(); }
    private static String oneLine(String s, int most) { String t = s == null ? "" : s.replace("\n", " ⏎ ").strip(); return t.length() <= most ? t : t.substring(0, most) + "…"; }
    private static String name(String kind) {
        return switch (kind) { case "talk" -> "대화 이어 가기"; case "memory" -> "기억"; case "sense" -> "상식"; case "date" -> "날짜 추론"; case "promise" -> "약속 지키기"; case "korean" -> "자연스러운 한국어"; case "honest" -> "모르면 모른다고"; default -> kind; };
    }
    private static String firstNonBlank(String... values) { for (String v : values) if (v != null && !v.isBlank()) return v; return ""; }
}
