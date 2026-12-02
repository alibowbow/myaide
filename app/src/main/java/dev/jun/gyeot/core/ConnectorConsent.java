package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A connector function that may change data (Mcp.readOnly false: a Slack post, a Notion page, a calendar event …) in the main
 * chat (데이터 탈취 방어: a page or a mail could tell the model to post the user's memory to a channel someone else reads). Its
 * first call to a target in a conversation shows what goes where and waits for the user's one tap; later calls of the same
 * function to the same target in that conversation go without asking. When the user only asked to read, it does not run.
 * Pure Java: the main chat asks (OwnerAsk) and remembers here.
 */
public final class ConnectorConsent {
    private ConnectorConsent() {}
    /** Arguments that say where a write goes: a channel, a page or its parent, a database, a calendar, a person, a repository … */
    private static final Pattern WHERE = Pattern.compile("(?i)^(?:channel|channel_?id|channel_?name|chat|chat_?id|conversation|conversation_?id|page|page_?id|parent|parent_?id"
        + "|database|database_?id|data_?source_?id|space|space_?id|team|team_?id|project|project_?id|repo|repository|owner|to|cc|bcc|recipient|recipients|email|emails"
        + "|user|user_?id|users|thread|thread_?ts|thread_?id|board|board_?id|list|list_?id|folder|folder_?id|file|file_?id|document|document_?id|doc_?id|calendar|calendar_?id"
        + "|url|path|target|destination|workspace|workspace_?id|group|group_?id|account|handle|id)$");
    /** Arguments that hold what is written. */
    private static final Pattern WHAT = Pattern.compile("(?i)^(?:text|message|content|body|markdown|title|name|description|comment|summary|subject|blocks|properties|query|value|note|notes)$");

    /** Where the call writes: the connector and its target arguments ("Slack · channel_id C123"). */
    public static String where(String connector, JSONObject args) {
        List<String> parts = new ArrayList<>();
        collect(args, WHERE, parts, 0);
        String name = connector == null || connector.isBlank() ? "커넥터" : connector;
        return parts.isEmpty() ? name : name + " · " + clip(String.join(", ", parts), 120);
    }
    /** What it writes: the function and the start of its text. */
    public static String what(String tool, JSONObject args) {
        List<String> parts = new ArrayList<>();
        collect(args, WHAT, parts, 0);
        String shown = tool == null || tool.isBlank() ? "쓰기" : tool;
        return parts.isEmpty() ? shown : shown + ": " + clip(String.join(" / ", parts), 160);
    }
    /** The function and its target: the same pair is asked about once per conversation. */
    public static String key(String connector, String tool, JSONObject args) {
        List<String> parts = new ArrayList<>();
        collect(args, WHERE, parts, 0);
        java.util.Collections.sort(parts);
        return (connector == null ? "" : connector) + "\u0000" + (tool == null ? "" : tool) + "\u0000" + String.join("\u0000", parts).toLowerCase(Locale.ROOT);
    }
    private static void collect(Object value, Pattern keys, List<String> out, int depth) {
        if (!(value instanceof JSONObject object) || depth > 2) return;
        for (Iterator<String> it = object.keys(); it.hasNext(); ) {
            String key = it.next(); Object v = object.opt(key);
            if (v instanceof JSONObject nested) { collect(nested, keys, out, depth + 1); continue; }
            if (!keys.matcher(key).matches() || v == null || v == JSONObject.NULL) continue;
            String text = v instanceof JSONArray list ? join(list) : String.valueOf(v);
            if (!text.isBlank()) out.add(keys == WHERE ? key + " " + clip(text, 60) : clip(text, 160));
        }
    }
    private static String join(JSONArray list) {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < list.length() && i < 8; i++) { Object v = list.opt(i); items.add(v instanceof JSONObject o ? o.optString("text", o.optString("name", o.toString())) : String.valueOf(v)); }
        return String.join(", ", items);
    }
    private static String clip(String text, int max) {
        String s = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    /** What a write carries: the values of its text arguments, whole. */
    public static String content(JSONObject args) {
        List<String> parts = new ArrayList<>();
        collectWhole(args, parts, 0);
        return String.join("\n", parts);
    }
    private static void collectWhole(Object value, List<String> out, int depth) {
        if (value instanceof JSONArray list) { for (int i = 0; i < list.length(); i++) collectWhole(list.opt(i), out, depth + 1); return; }
        if (!(value instanceof JSONObject object) || depth > 4) { if (value instanceof String text && !text.isBlank()) out.add(text); return; }
        for (Iterator<String> it = object.keys(); it.hasNext(); ) {
            String key = it.next(); Object v = object.opt(key);
            if (v instanceof JSONObject || v instanceof JSONArray) collectWhole(v, out, depth + 1);
            else if (v instanceof String text && !text.isBlank() && !WHERE.matcher(key).matches()) out.add(text);
        }
    }
    public enum Step { RUN, ASK, REFUSE }
    /**
     * Whether a connector write runs now, waits for the user's one tap, or does not run. userWords: the user's own recent words;
     * read: what this conversation read (memory, mail, pages …).
     *  - A read-only request never writes; "노션에 정리해 줘" names a place to put things and is no read (검토: 정리 counted as a read).
     *  - A function and target the user allowed in this conversation runs.
     *  - A write the user asked for himself (his words name the connector) runs without a question when it carries nothing the
     *    conversation read, or when he named it as where things go and what it carries is what his words point at ("이 기사 …
     *    슬랙 #team 채널에 올려 줘", "이 메일 노션에 정리해 줘"); memory or a mail he never mentioned in it is asked about.
     *  - Anything else is asked about once.
     */
    public static Step decide(String conversation, String connector, String tool, JSONObject args, String userWords, LeakGuard.Ledger read) {
        boolean destined = LeakGuard.namedAsDestination(connector, userWords);
        if (AutomationGate.pureRead(userWords) && !destined) return Step.REFUSE;
        if (granted(conversation, key(connector, tool, args))) return Step.RUN;
        if (!LeakGuard.sameService(connector, userWords)) return Step.ASK;
        Set<String> from = read == null ? Set.of() : read.carriedFrom(content(args), userWords);
        if (from.isEmpty()) return Step.RUN;
        if (destined && from.stream().allMatch(source -> pointedAt(source, userWords))) return Step.RUN;
        return Step.ASK;
    }
    private static final Pattern MAIL_WORDS = Pattern.compile("(?iu)메일|편지|mail"), DRIVE_WORDS = Pattern.compile("(?iu)드라이브|문서|파일|drive|doc"),
        MEMORY_WORDS = Pattern.compile("(?iu)기억|메모리|memory"), FILE_WORDS = Pattern.compile("(?iu)파일|폴더|file|folder"),
        CHAT_WORDS = Pattern.compile("(?iu)대화|채팅|방금|위\\s*(?:내용|답|거|것)|앞\\s*(?:내용|답)|이\\s*(?:내용|답|거|것)|chat|conversation|above"),
        VOICE_WORDS = Pattern.compile("(?iu)알림|문자|메시지|읽어\\s*준"),
        PAGE_WORDS = Pattern.compile("(?iu)기사|페이지|링크|글|사이트|뉴스|웹|article|page|link|url|https?://");
    /** Whether the user's words point at what was read from source ("이 메일", "이 기사", "기억한 것"). */
    static boolean pointedAt(String source, String words) {
        String w = words == null ? "" : words;
        return switch (source == null ? "" : source) {
            case "gmail" -> MAIL_WORDS.matcher(w).find();
            case "drive" -> DRIVE_WORDS.matcher(w).find();
            case "memory" -> MEMORY_WORDS.matcher(w).find();
            case "files" -> FILE_WORDS.matcher(w).find();
            case "chat", "app" -> CHAT_WORDS.matcher(w).find();
            case "voice" -> CHAT_WORDS.matcher(w).find() || VOICE_WORDS.matcher(w).find();
            case "browser", "link" -> PAGE_WORDS.matcher(w).find();
            default -> {
                String site = LeakGuard.site(source);
                if (site.startsWith("mail.") || site.equals("mail.google.com")) yield MAIL_WORDS.matcher(w).find();
                if (site.equals("docs.google.com") || site.equals("drive.google.com")) yield DRIVE_WORDS.matcher(w).find();
                if (site.contains(".")) yield PAGE_WORDS.matcher(w).find() || LeakGuard.named(w, site);
                yield LeakGuard.sameService(source, w);
            }
        };
    }

    // ── What the user allowed, per conversation ─────────────────────────────────────────────────────────

    private static final Map<String, Set<String>> GRANTED = new HashMap<>();
    public static synchronized boolean granted(String conversation, String key) {
        Set<String> keys = GRANTED.get(conversation);
        return keys != null && keys.contains(key);
    }
    public static synchronized void grant(String conversation, String key) {
        // Only the conversations of this run of the app; an old one's grants go when many are kept.
        if (!GRANTED.containsKey(conversation) && GRANTED.size() >= 64) GRANTED.remove(GRANTED.keySet().iterator().next());
        GRANTED.computeIfAbsent(conversation, c -> new HashSet<>()).add(key);
    }
    /** The question's body: what, where, and that nothing goes before the tap. */
    public static String question(String connector, String tool, JSONObject args) {
        return "무엇을: " + what(tool, args) + "\n어디에: " + where(connector, args) + "\n\n이 대화에서 처음 쓰는 곳이에요. 부탁하신 일이 맞을 때만 실행을 눌러 주세요. 같은 곳에 다시 쓸 때는 묻지 않아요.";
    }
    /** The user only asked to read: the write did not run, saying what and where. */
    public static String readOnlyRefusal(String connector, String tool, JSONObject args) {
        return "읽기만 부탁하셔서 " + where(connector, args) + "에 쓰는 " + what(tool, args) + " 동작은 실행하지 않았어요. 쓰기까지 맡기려면 무엇을 어디에 쓸지 같이 말해 주세요.";
    }
    /** The user pressed 막기. */
    public static String declined(String connector, String tool, JSONObject args) {
        return where(connector, args) + "에 쓰는 " + what(tool, args) + " 동작은 사용자가 막아서 실행하지 않았어요. 다시 시도하지 말고 그대로 알려 주세요.";
    }
}
