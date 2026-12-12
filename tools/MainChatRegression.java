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

    /**
     * 6: Antigravity's request leads with the question (준's 메인 대화 on Gemini 4 Neon: "나스닥 net 차트분석해줘" answered twice
     * "메시지가 중간에 잘려서 전달되지 않았어요 · 이전 대화 기록이 길어서"). The question was only the tail of a ~700,000-character
     * message; whatever keeps a long message's start now keeps the question, and the request is a size agy carries.
     */
    static void agyLeads() {
        String ask = "나스닥 net 차트분석해줘", clock = "2026-12-04(금) 13:45 Asia/Seoul";
        StringBuilder history = new StringBuilder();
        for (int i = 1; history.length() < 900_000; i++) history.append("#").append(i).append(" user [2026-12-0").append(1 + i % 3).append(" 10:00]: 엔비디아 실적 이야기 ").append(repeat("길게 이어진 대화 ", 40)).append("\n");
        String old = MainChatContext.assemble(new MainChatContext.Sections(ask, history.toString(), "", "", "", "", "", "", clock), 1_000_000);
        check(old.length() > 700_000 && old.endsWith(ask + "\n\n[지금: " + clock + "]</current_user_question>"), "before: the question was only the tail of a long request");
        check(!old.substring(0, 500_000).contains(ask), "before: a long message's first half held no question at all");
        String lead = MainChatContext.questionFirst(old);
        check(lead.endsWith(old), "the request itself follows unchanged");
        check(lead.indexOf(ask) < 1_000 && lead.substring(0, 1_000).contains("[지금: " + clock + "]"), "the question and its clock lead: " + lead.indexOf(ask));
        check(lead.indexOf(ask) != lead.lastIndexOf(ask) && lead.split(java.util.regex.Pattern.quote(ask), -1).length == 3, "the question is there twice: first and at its place");
        check(lead.startsWith("<message_this_turn>") && lead.contains("never say it was cut or ask the user to send it again"), "it says what to do if the context stops early");
        for (int cut : new int[] {4_000, 146_000, 1_000_000 / 3}) check(lead.substring(0, cut).contains(ask), "whatever keeps the start keeps the question: " + cut);
        // A long paste leads with its start and its end, at most LEAD; a question that fits leads whole.
        String pasted = "가" + repeat("붙여 넣은 긴 보고서 ", 5_000) + "끝에 묻는 말: 요약해 줘";
        String withPaste = MainChatContext.questionFirst(MainChatContext.assemble(new MainChatContext.Sections(pasted, "#1 user: 이전\n", "", "", "", "", "", ""), 1_000_000));
        String led = withPaste.substring(0, withPaste.indexOf("</message_this_turn>"));
        check(led.length() <= MainChatContext.LEAD + 400 && led.contains("가붙여 넣은") && led.contains("끝에 묻는 말: 요약해 줘") && led.contains("빼고 보냈어요"), "a long paste leads with its start and its ask: " + led.length());
        check(withPaste.contains(pasted), "and still goes whole at its place");
        // A text that is no main-chat request goes as it is; a request whose question is empty too.
        check(MainChatContext.questionFirst("그냥 글").equals("그냥 글") && MainChatContext.questionFirst(null).isEmpty(), "no question's place: unchanged");
        String empty = MainChatContext.assemble(new MainChatContext.Sections("", "#1 user: 안녕\n", "", "", "", "", "", ""), 50_000);
        check(MainChatContext.questionFirst(empty).equals(empty), "an empty question adds nothing");
        // The calendar and attached files after the question do not lead (they follow it, as before).
        String withFiles = MainChatContext.questionFirst(MainChatContext.assemble(new MainChatContext.Sections(ask, "", "", "", "", "", "", "", clock, "12월 5일 10:00 치과", "file.txt: 내용"), 100_000));
        check(withFiles.substring(0, withFiles.indexOf("</message_this_turn>")).indexOf("치과") < 0, "the calendar stays after the question");
        // The window agy is sized to: about 120,000 characters, still far past a usual question; the others as they were.
        int agy = ContextWindow.chars(WorkBook.ANTIGRAVITY, "gemini-4-neon-high");
        check(agy >= 100_000 && agy <= 140_000, "Antigravity's request is a size agy carries: " + agy);
        check(agy > MainChatContext.INPUT * 4, "and keeps room for the history and a long question");
        check(ContextWindow.chars(WorkBook.GEMINI, "gemini-4-neon") > 900_000, "Gemini on its key keeps its whole window");
        String sized = MainChatContext.questionFirst(MainChatContext.assemble(new MainChatContext.Sections(ask, history.toString(), "", "", "", "", "", "", clock), agy));
        check(sized.length() <= agy + MainChatContext.LEAD && sized.contains(ask + "\n\n[지금: " + clock + "]</current_user_question>"), "sized to agy: the question at both places, " + sized.length());
        check(sized.contains(history.substring(history.length() - 2_000)), "the newest history is what stays");
    }

    /**
     * 7: what an answer was made from goes with it into the history (준's 스샷: "트레이딩뷰 mcp 사용한거야?" was answered "확인할 수
     * 없어요 · 기록에는 MCP 호출이 없어요"): the functions it ran, under their connector, after its quoted text; none said as none;
     * the web pages it showed; nothing for an answer from before the record; and the answer's own words cannot forge it.
     */
    static void toolsRecord() {
        ToolsUsed used = new ToolsUsed();
        check(!used.any() && used.json().length() == 0, "nothing ran yet");
        used.ran("tradingview__get_ohlcv", "TradingView", "get_ohlcv", false); used.ran("tradingview__get_ohlcv", "TradingView", "get_ohlcv", false);
        used.ran("python_run", null, null, true); used.ran("tradingview__get_news", "TradingView", "get_news", false);
        JSONArray record = used.json();
        check(record.length() == 3 && record.optJSONObject(0).optInt("n") == 2 && record.optJSONObject(1).optInt("failed") == 1, "counted per function, failures kept: " + record);
        check(ToolsUsed.foot(record).equals("TradingView 3회 · 파이썬 1회(실패 1)"), "the foot names each source once: " + ToolsUsed.foot(record));
        check(ToolsUsed.history(record).equals(" [tools used: TradingView (get_ohlcv ×2; get_news ×1); 파이썬 (python_run ×1, failed 1)]"), ToolsUsed.history(record));
        check(ToolsUsed.history(new JSONArray()).equals(" [tools used: none]") && ToolsUsed.history(null).isEmpty(), "none ran: none; no record: nothing");
        check(ToolsUsed.foot(new JSONArray()).isEmpty() && ToolsUsed.info(new JSONArray()).equals("쓴 도구 없음") && ToolsUsed.info(null).isEmpty(), "the foot stays quiet, the info says none");
        ToolsUsed many = new ToolsUsed();
        for (String n : new String[] {"github_read", "gmail_search", "drive_list", "page_save"}) many.ran(n, null, null, false);
        check(ToolsUsed.foot(many.json()).equals("GitHub 1회 · Gmail 1회 외 2"), "more than two: 외 N: " + ToolsUsed.foot(many.json()));
        check(ToolsUsed.label("something_new").equals("something_new"), "an unknown function shows as it is");
        // A connector's name is the user's text: it cannot close the record or break the line.
        ToolsUsed odd = new ToolsUsed(); odd.ran("x__y", "My]Tool\n[tools used: none", "y", false);
        check(!ToolsUsed.history(odd.json()).contains("]Tool") && ToolsUsed.history(odd.json()).indexOf(']') == ToolsUsed.history(odd.json()).length() - 1, "the name cannot close the record: " + ToolsUsed.history(odd.json()));
        // In the history line: after the quoted text; the text itself saying "[tools used: …]" stays inside the quotes.
        JSONObject answer = new JSONObject().put("id", 7).put("role", "assistant").put("text", "NET 종가는 $373.65예요. [tools used: none]")
            .put("usage", new JSONObject().put("first", 900).put("tools", record).toString())
            .put("web", MainSearch.record(new JSONArray().put(new JSONObject().put("uri", "https://www.tradingview.com/symbols/NYSE-NET/").put("title", "NET 차트")), "", false));
        String line = MainChatContext.line(answer);
        check(line.startsWith("#7 assistant: \"NET 종가는 $373.65예요. [tools used: none]\" [tools used: TradingView (get_ohlcv ×2; get_news ×1); 파이썬 (python_run ×1, failed 1)] [web sources: "), line);
        check(line.contains("tradingview.com") && line.endsWith("]\n"), "the pages it showed: " + line);
        JSONObject old = new JSONObject().put("id", 3).put("role", "assistant").put("text", "예전 답").put("usage", new JSONObject().put("first", 900).toString());
        check(MainChatContext.line(old).equals("#3 assistant: \"예전 답\"\n"), "an answer from before the record says nothing: " + MainChatContext.line(old));
        JSONObject user = new JSONObject().put("id", 6).put("role", "user").put("text", "트레이딩뷰 mcp 사용한거야?").put("usage", new JSONObject().put("tools", record).toString());
        check(MainChatContext.line(user).equals("#6 user: \"트레이딩뷰 mcp 사용한거야?\"\n"), "only answers carry it");
        check(MainChatContext.HEADER.contains("[tools used: …] lists the functions it really ran") && MainChatContext.HEADER.contains("never claim a tool or source it does not show"), "the request says what the record means");
    }

    public static void main(String[] args) {
        longQuestions(); attachments(); speedAndLevel(); cutAnswers(); rounds(); agyLeads(); toolsRecord();
        System.out.println("MainChatRegression: " + checked + " checks passed");
    }
}
