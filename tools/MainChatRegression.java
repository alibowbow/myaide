package dev.jun.gyeot.core;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 메인 대화와 AI 연결의 쓸데없는 제약 (준: "제약덩어리 앱", "그딴 쓸데없는 제약은 없애줘"): what was refused before is now done,
 * leaving out only what cannot be done and saying so in a short note. A long question goes whole where the window holds
 * it and is shortened with a note where it does not (never refused at 12,000); as many files as picked, video and audio
 * among them, the text files' total never refused; a Fast speed or a level the connection refuses, or a Fast choice from
 * another account, goes at standard speed or the model's default instead of failing; an answer cut at its output limit is
 * kept (ChatGPT, Grok, NIM, Gemini) while a safety stop is not; Claude's refused effort or thinking is a part it drops; a
 * function run that goes nowhere is caught by its loop, not by a count. Run by tools/build.py.
 */
final class MainChatRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static String repeat(String piece, int times) { return piece.repeat(Math.max(0, times)); }

    /** 1: a long paste is never refused or cut at 12,000; a question longer than the window keeps its start and its end. */
    static void longQuestions() {
        String pasted = "가" + repeat("긴 글을 붙여 넣었어요. ", 3_000) + "끝에 묻는 말: 요약해 줘";
        check(pasted.length() > MainChatContext.INPUT * 3, "the test paste is far past the old 12,000 cap");
        String request = MainChatContext.assemble(new MainChatContext.Sections(pasted, "", "", "", "", "", "", ""), 1_000_000);
        check(request.contains(pasted), "a window that holds the paste carries it whole (it was cut at 12,000 before)");
        String fitted = MainChatContext.question(pasted, 8_000);
        check(fitted.length() <= 8_000, "a small window gets no more than it holds: " + fitted.length());
        check(fitted.startsWith("가긴 글을") && fitted.endsWith("끝에 묻는 말: 요약해 줘"), "its start and the ask at its end both go");
        check(fitted.contains("빼고 보냈어요") && fitted.contains(String.format(java.util.Locale.ROOT, "%,d", pasted.length())), "the note says what was left out and how long it was");
        check(MainChatContext.question("짧은 질문", 8_000).equals("짧은 질문"), "a question that fits goes as it is");
        String small = MainChatContext.assemble(new MainChatContext.Sections(pasted, "#1 user: 이전 대화\n", "", "", "", "", "", "", "2026-11-28(토) 10:00 Asia/Seoul"), 9_000);
        check(small.length() <= 9_000 + 200, "the whole request fits a small window: " + small.length());
        check(small.contains("끝에 묻는 말: 요약해 줘") && small.contains("[지금: 2026-11-28"), "the ask and the clock survive in a small window");
        check(ContextWindow.shrink(WorkBook.GROQ, "openai/gpt-oss-120b", 30_000, "too long") >= MainChatContext.INPUT, "a shrunk window still keeps room for a usual question");
    }

    private static JSONObject file(String id, String kind, String mime, long size, String text) {
        JSONObject f = Jsons.obj("id", id, "name", id + "." + kind, "mime", mime, "kind", kind, "size", size);
        if (text != null) Jsons.put(f, "text", text);
        return f;
    }
    /** 8: no count of files, the text files' total never refused, video and audio taken for Gemini to watch and hear. */
    static void attachments() {
        JSONArray picked = new JSONArray();
        for (int i = 0; i < 9; i++) {
            JSONObject photo = file("p" + i, WorkBook.IMAGE, "image/jpeg", 100_000, null);
            check(MainAttachments.refusal(picked, photo).isEmpty(), "the " + (i + 1) + "th photo is taken (5 at most before)");
            picked.put(photo);
        }
        JSONObject book = file("t1", WorkBook.TEXT, "text/plain", 90_000, repeat("가", 90_000));
        check(MainAttachments.refusal(picked, book).isEmpty(), "a text file past 60,000 characters together is taken (refused before)");
        picked.put(book);
        JSONObject movie = file("v1", WorkBook.VIDEO, "video/mp4", 40_000_000, null); Jsons.put(movie, "durationMs", 90_000L);
        JSONObject voice = file("a1", WorkBook.AUDIO, "audio/mp4", 2_000_000, null);
        check(MainAttachments.refusal(picked, movie).isEmpty() && MainAttachments.refusal(picked, voice).isEmpty(), "video and audio are taken (영상·음성은 작업창에 보내 주세요 before)");
        check(!MainAttachments.refusal(picked, file("z", "zip", "application/zip", 10, null)).isEmpty(), "a kind the chat has no way to send is still said");
        check(!MainAttachments.refusal(new JSONArray(), file("big", WorkBook.IMAGE, "image/png", MainAttachments.BYTES + 1, null)).isEmpty(), "photos past what a request carries are still said");
        picked.put(movie); picked.put(voice);
        JSONArray kept = MainAttachments.clean(picked);
        check(kept.length() == 12, "every picked file is kept (5 before): " + kept.length());
        check(kept.optJSONObject(10).optLong("durationMs") == 90_000L, "a video keeps its length for Gemini's resolution");
        String texts = MainAttachments.texts(kept);
        check(texts.contains("[영상: v1.video — 내용을 아직 보지 못했어요]") && texts.contains("[음성: a1.audio"), "video and audio are named in the request: " + texts.substring(Math.max(0, texts.length() - 120)));
        check(texts.contains("첨부한 글이 길어 뒷부분은 줄였어요"), "a long text is shortened in the request with a note, not refused");
        Jsons.put(movie, "text", "고양이가 상자에 들어가는 영상");
        String seen = MainAttachments.texts(MainAttachments.clean(new JSONArray().put(movie)));
        check(seen.contains("Gemini가 보고 정리한 내용]\n고양이가 상자에 들어가는 영상"), "what Gemini saw goes in as text, for every engine: " + seen);
        check(MainAttachments.described(movie) && !MainAttachments.described(voice), "a video watched once is not watched again");
        check(MainAttachments.refusedBy(WorkBook.ANTIGRAVITY, new JSONArray().put(movie)).isEmpty(), "a video is text by the time it is sent: every engine takes it");
        check(!MainAttachments.refusedBy(WorkBook.ANTIGRAVITY, new JSONArray().put(file("p", WorkBook.IMAGE, "image/png", 10, null))).isEmpty(), "a photo an engine truly cannot read is still said");
        check(MainAttachments.label(new JSONArray().put(movie).put(voice)).equals("🎬 v1.video · 🎙 a1.audio"), "video and audio have their own marks under the message");
    }

    /** 5: Fast and the level are optional; neither fails an answer. */
    static void speedAndLevel() {
        JSONArray catalog = new JSONArray().put(Jsons.obj("id", "gpt-6.2-astra")).put(Jsons.obj("id", "gpt-7-new", "service_tiers", new JSONArray().put("default")));
        check(GptSpeed.usable("key", "gpt-6.2-astra", catalog, "fast").equals("fast"), "Fast where it is known to be taken stays Fast");
        check(GptSpeed.usable("key", "gpt-7-new", catalog, "fast").equals("standard"), "Fast where it is not confirmed goes at standard speed");
        check(GptSpeed.usable("plan", "gpt-6.2-astra", catalog, "fast").equals("standard"), "Fast on a sign-in goes at standard speed");
        JSONObject payload = new JSONObject();
        GptSpeed.apply(payload, "key", "gpt-7-new", catalog, "fast");
        check(!payload.has("service_tier"), "an unconfirmed Fast is never sent, and no longer refuses the request (it threw before)");
        GptSpeed.apply(payload, "key", "gpt-6.2-astra", catalog, "fast");
        check("fast".equals(payload.optString("service_tier")), "a confirmed Fast is sent");
        JSONObject fast = Jsons.obj("engine", WorkBook.CHATGPT, "speed", "fast", "speedConsentEpoch", "a");
        check(GptSpeed.consented(fast, "a") && !GptSpeed.consented(fast, "b"), "Fast chosen under another account is not this account's consent");
        check(GptSpeed.consented(Jsons.obj("engine", WorkBook.CHATGPT, "speed", "standard"), "b") && GptSpeed.consented(Jsons.obj("engine", WorkBook.CLAUDE), "b"), "a turn that does not ask for Fast always goes");
        check(GptSpeed.rejected(400, Jsons.obj("error", Jsons.obj("param", "service_tier", "message", "bad"))), "a Fast refusal is recognised, to resend at standard speed");
        check(Reasoning.rejected(400, Jsons.obj("error", Jsons.obj("param", "reasoning.effort", "message", "Unsupported value"))), "a level refusal is recognised, to resend at the model's default");
        check(!Reasoning.DEFAULT.isBlank() && !GptSpeed.STANDARD.isBlank(), "both say what the answer did instead");
        check(ClaudeProtocol.refusedPart(400, "output_config.effort: 'max' is not supported for this model").equals("effort"), "Claude's refused effort is a part it drops (no case before)");
        check(ClaudeProtocol.refusedPart(400, "adaptive thinking is not supported on this model").equals("thinking"), "Claude's refused thinking is a part it drops");
        check(ClaudeProtocol.refusedPart(400, "web_search tool is not enabled").equals("tool") && ClaudeProtocol.refusedPart(400, "invalid base64 image").equals("file"), "the parts it dropped before still are");
        check(ClaudeProtocol.refusedPart(429, "effort").isEmpty(), "only a 400 is about a part");
    }

    /** 7: an answer cut at its output limit is the answer so far; a stop for safety is not an answer. */
    static void cutAnswers() {
        OpenAiProtocol.Stream gpt = new OpenAiProtocol.Stream();
        gpt.event(Jsons.obj("type", "response.output_text.delta", "delta", "긴 답의 앞부분", "output_index", 0, "content_index", 0));
        gpt.event(Jsons.obj("type", "response.incomplete", "response", Jsons.obj("incomplete_details", Jsons.obj("reason", "max_output_tokens"), "output", new JSONArray(), "usage", Jsons.obj("input_tokens", 10, "output_tokens", 20, "total_tokens", 30))));
        check(gpt.failure() == null && gpt.completed() && gpt.cut(), "ChatGPT's answer cut at its length ends, kept (a failure before): " + gpt.failure());
        check(gpt.text().equals("긴 답의 앞부분") && Long.valueOf(30L).equals(gpt.usage().total()), "its text and usage are kept");
        OpenAiProtocol.Stream filtered = new OpenAiProtocol.Stream();
        filtered.event(Jsons.obj("type", "response.incomplete", "response", Jsons.obj("incomplete_details", Jsons.obj("reason", "content_filter"))));
        check(filtered.failure() != null && !filtered.cut(), "a content filter stop stays a failure");
        NimProtocol.Stream nim = new NimProtocol.Stream();
        nim.line("data: " + Jsons.obj("choices", new JSONArray().put(Jsons.obj("index", 0, "delta", Jsons.obj("content", "NIM의 긴 답"), "finish_reason", "length")))); nim.line("");
        nim.line("data: [DONE]"); nim.line("");
        nim.verify();
        check(nim.cut() && nim.text().equals("NIM의 긴 답") && nim.calls().length() == 0, "NIM's answer at its length is kept, no call of it runs (refused before)");
        GeminiWork.Stream gemini = new GeminiWork.Stream();
        gemini.chunk(Jsons.obj("candidates", new JSONArray().put(Jsons.obj("content", Jsons.obj("parts", new JSONArray().put(Jsons.obj("text", "Gemini의 긴 답"))), "finishReason", "MAX_TOKENS"))));
        check(gemini.cut() && gemini.finished() && gemini.text().equals("Gemini의 긴 답"), "Gemini's answer at its length is kept (완전한 텍스트 답변을 확인하지 못했어요 before)");
        GeminiWork.Stream safety = new GeminiWork.Stream();
        safety.chunk(Jsons.obj("candidates", new JSONArray().put(Jsons.obj("content", Jsons.obj("parts", new JSONArray().put(Jsons.obj("text", "도중"))), "finishReason", "SAFETY"))));
        check(!safety.cut() && !safety.note().isBlank(), "a safety stop is not a cut answer");
        check(OpenAiProtocol.CUT.contains("이어서 써 줘"), "the note says how to go on");
        check(Usage.joinNotes("", Reasoning.DEFAULT, null, Reasoning.DEFAULT, OpenAiProtocol.CUT).equals(Reasoning.DEFAULT + " " + OpenAiProtocol.CUT), "notes join once each, blanks left out");
        check(Usage.note(Jsons.obj("first", 900, "note", OpenAiProtocol.CUT).toString()).equals(OpenAiProtocol.CUT) && Usage.note("").isEmpty() && Usage.note("{broken").isEmpty(), "the note under a kept answer is read back");
    }

    /** 12: function rounds have no fixed count; a loop that goes nowhere is what makes the model answer. */
    static void rounds() {
        WorkBudget budget = new WorkBudget();
        for (int i = 0; i < 40; i++) { budget.result("page_read", "{\"part\":" + i + "}", "{\"ok\":true,\"part\":" + i + "}", false); check(!budget.stuck(), "progress goes on past 12 rounds: " + i); }
        for (int i = 0; i < 17; i++) budget.result("page_read", "{\"part\":1}", "{\"ok\":true}", false);
        check(budget.stuck(), "the same call and result over and over is stuck");
        WorkBudget failing = new WorkBudget();
        for (int i = 0; i < 8; i++) failing.result("drive_get", "{\"n\":" + i + "}", "{\"ok\":false}", true);
        check(failing.stuck(), "a run of failing calls is stuck");
    }

    public static void main(String[] args) {
        longQuestions(); attachments(); speedAndLevel(); cutAnswers(); rounds();
        System.out.println("MainChatRegression: " + checked + " checks passed");
    }
}
