package dev.jun.gyeot.core;

import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Files attached to a main-chat message: photos, PDFs, text files, video and audio, as 작업창 takes them
 * (WorkFiles.add: {id, name, mime, kind, size, text?, durationMs?}). A photo or a PDF goes to the engine as the provider's own
 * file part with that message (the protocols' 작업창 converters); a text file goes inside the message as text, so every
 * engine can read it, in the request's attached_files section after the question. Video and audio are watched or heard by
 * Gemini once, as 작업창 does (MainChatEngine.media), and what it found goes in as text the same way, so every engine answers
 * about them; one Gemini could not read is named with why. Later turns see a marker naming what was attached, not the files
 * again. As many files as the user picks go along: no count of its own, and a long text is shortened in the request with
 * a note (texts), never refused.
 */
public final class MainAttachments {
    /** Photos and PDFs of one message together at most (bytes as stored; a request carries them in base64). */
    public static final long BYTES = WorkBook.FILE_BYTES;
    /** The text files' text one request carries together; more is shortened there with a note (texts), the files kept whole. */
    public static final int TEXT = WorkBook.FILE_TEXT;
    /** What the main chat sends: photos, PDFs, text, and video and audio as what Gemini saw and heard in them. */
    public static final Set<String> KINDS = Set.of(WorkBook.IMAGE, WorkBook.PDF, WorkBook.TEXT, WorkBook.VIDEO, WorkBook.AUDIO);
    /** The words a message with files and no words of its own asks with. */
    public static final String ASK = "첨부한 파일을 봐 주세요.";
    private MainAttachments() {}

    /** Why a picked file cannot be added to the ones already picked, or "" when it can: a kind the chat has no way to send, or photos and PDFs past BYTES. */
    public static String refusal(JSONArray picked, JSONObject file) {
        if (file == null || !KINDS.contains(file.optString("kind")))
            return "메인 대화에는 사진·PDF·글·영상·음성 파일을 첨부할 수 있어요.";
        if (!binary(file)) return "";
        long bytes = Math.max(0, file.optLong("size"));
        for (int i = 0; picked != null && i < picked.length(); i++) {
            JSONObject other = picked.optJSONObject(i); if (other != null && binary(other)) bytes += Math.max(0, other.optLong("size"));
        }
        if (bytes > BYTES) return "사진·PDF는 한 번에 " + (BYTES / (1024 * 1024)) + "MB까지 보낼 수 있어요.";
        return "";
    }
    /** A video or an audio file: Gemini watches or hears it, and its notes go along as text. */
    public static boolean media(JSONObject file) { return file != null && (WorkBook.VIDEO.equals(file.optString("kind")) || WorkBook.AUDIO.equals(file.optString("kind"))); }
    /** A video or audio file Gemini already watched or heard for its message (its notes, or why it could not, are kept). */
    public static boolean described(JSONObject file) { return media(file) && (!file.optString("text").isBlank() || !file.optString("error").isBlank()); }
    /**
     * Why these files cannot go to engine, or "" when they can: NIM's chat API takes JPEG, PNG and WebP photos and never a
     * PDF; the other four take both. Checked before the message is kept, and again before a request is sent (MainRequest).
     */
    public static String refusedBy(String engine, JSONArray files) {
        if (WorkBook.ANTIGRAVITY.equals(WorkBook.engine(engine)) || WorkBook.GROQ.equals(WorkBook.engine(engine))) {
            for (int i = 0; files != null && i < files.length(); i++) if (binary(files.optJSONObject(i))) return "메인 대화의 " + WorkBook.author(WorkBook.engine(engine)) + " 연결에는 사진·PDF를 보낼 수 없어요. 글만 보내거나 다른 엔진을 골라 주세요.";
            return "";
        }
        if (!WorkBook.NIM.equals(WorkBook.engine(engine))) return "";
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i); if (!binary(file)) continue;
            if (WorkBook.PDF.equals(file.optString("kind"))) return "메인 대화의 " + WorkBook.author(WorkBook.NIM) + " 연결에는 PDF를 보낼 수 없어요. 사진·글 파일만 보내거나 다른 엔진을 골라 주세요.";
            if (!Set.of("image/jpeg", "image/png", "image/webp").contains(file.optString("mime"))) return "메인 대화의 " + WorkBook.author(WorkBook.NIM) + " 연결에는 JPEG·PNG·WebP 사진만 보낼 수 있어요.";
        }
        return "";
    }
    /** A photo or a PDF: sent as a file part, kept as a file. */
    public static boolean binary(JSONObject file) { return file != null && (WorkBook.IMAGE.equals(file.optString("kind")) || WorkBook.PDF.equals(file.optString("kind"))); }
    /** The stored list: only what the main chat sends, with safe ids and names, never any bytes. */
    public static JSONArray clean(JSONArray files) {
        JSONArray kept = arr();
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i); if (file == null || !KINDS.contains(file.optString("kind"))) continue;
            String name = WorkBook.fileName(file.optString("name")), id = file.optString("id");
            if (name == null || !WorkBook.safeId(id)) continue;
            JSONObject copy = obj("id", id, "name", name, "mime", file.optString("mime"), "kind", file.optString("kind"), "size", Math.max(0, file.optLong("size")));
            if (WorkBook.TEXT.equals(file.optString("kind"))) put(copy, "text", file.optString("text"));
            // A video's or a recording's length (Gemini watches a long one at low resolution), and what Gemini made of it once it has.
            if (media(file)) {
                if (file.optLong("durationMs") > 0) put(copy, "durationMs", file.optLong("durationMs"));
                for (String key : new String[]{"text", "error"}) if (!file.optString(key).isBlank()) put(copy, key, file.optString(key));
                if (file.optBoolean("gone")) put(copy, "gone", true);
            }
            kept.put(copy);
        }
        return kept;
    }
    /** The files of a stored message (its files column), [] for none or a value that is not a list. */
    public static JSONArray of(JSONObject message) {
        Object value = message == null ? null : message.opt("files");
        if (value instanceof JSONArray list) return list;
        String text = value == null ? "" : String.valueOf(value);
        if (text.isBlank()) return arr();
        try { return new JSONArray(text); } catch (Exception notList) { return arr(); }
    }
    /** "[첨부: 보고서.pdf, 사진.jpg]" for a message's line in the history; "" without files. */
    public static String marker(JSONArray files) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i); if (file == null) continue;
            names.append(names.length() == 0 ? "" : ", ").append(file.optString("name"));
        }
        return names.length() == 0 ? "" : "[첨부: " + names + "]";
    }
    /** The question as the request carries it: the words, then the marker naming every attached file. Without files, the words as they are. */
    public static String question(String words, JSONArray files) {
        String marker = marker(files), text = words == null ? "" : words;
        return marker.isEmpty() ? text : (text.strip() + "\n\n" + marker).strip();
    }
    /**
     * What this request's attached_files section (MainChatContext) holds: first what Gemini saw or heard in each video and
     * recording (or why it could not, or that it has not yet), then each text file's text under its name, at most TEXT
     * characters together; a longer text is shortened with a note, the media lines kept. "" when none of the files is text,
     * video or audio.
     */
    public static String texts(JSONArray files) {
        StringBuilder text = new StringBuilder(), media = new StringBuilder();
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i); if (file == null) continue;
            if (WorkBook.TEXT.equals(file.optString("kind")))
                text.append(text.length() == 0 ? "" : "\n\n").append("[파일: ").append(file.optString("name")).append("]\n").append(file.optString("text").strip());
            else if (media(file)) {
                boolean video = WorkBook.VIDEO.equals(file.optString("kind")); String what = video ? "영상" : "음성", seen = file.optString("text").strip();
                media.append(media.length() == 0 ? "" : "\n\n").append("[").append(what).append(": ").append(file.optString("name"));
                if (!seen.isEmpty()) media.append(" · Gemini가 ").append(video ? "보고" : "듣고").append(" 정리한 내용]\n").append(seen);
                else media.append(" — ").append(file.optString("error").isBlank() ? "내용을 아직 보지 못했어요" : "내용을 보지 못했어요: " + file.optString("error").strip()).append("]");
            }
        }
        String seen = media.length() > TEXT ? MainChatContext.clip(media.toString(), TEXT) + "\n…(영상·음성 내용이 길어 뒷부분은 줄였어요)" : media.toString();
        int room = Math.max(TEXT / 4, TEXT - seen.length());
        String read = text.length() > room ? MainChatContext.clip(text.toString(), room) + "\n…(첨부한 글이 길어 뒷부분은 줄였어요)" : text.toString();
        return seen.isEmpty() ? read : read.isEmpty() ? seen : seen + "\n\n" + read;
    }
    /** The one user turn a request with file parts sends (MainRequest.parts), in 작업창's turn form, for the protocols' converters. */
    public static JSONArray turn(String input, JSONArray parts) { return arr(obj("role", "user", "content", input, "files", parts)); }
    /** The line under a message with files: "📄 보고서.pdf · 🖼 사진.jpg". */
    public static String label(JSONArray files) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i); if (file == null) continue;
            String icon = switch (file.optString("kind")) { case WorkBook.IMAGE -> "🖼"; case WorkBook.PDF -> "📄"; case WorkBook.VIDEO -> "🎬"; case WorkBook.AUDIO -> "🎙"; default -> "📝"; };
            line.append(line.length() == 0 ? "" : " · ").append(icon).append(' ').append(file.optString("name"));
        }
        return line.toString();
    }
}
