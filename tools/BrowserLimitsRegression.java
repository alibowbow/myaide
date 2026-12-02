package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * AI 브라우저's limits (준: "쓸데 없는 제한이 너무 많아"): what was lifted stays lifted, and what took the place of the old
 * 150-step stop still catches a job that only looks busy. A job scrolling a feed forever on one address (a new screen every
 * step, which the circle guards cannot see) stops at the checkpoint and says why; a job that reaches new pages or gathers
 * something goes on with a line about it. Also the tab's task memory letting its oldest turns go instead of refusing, any
 * address the user wrote opened as written, the bookmark cap that says what it lets go, and the Work and voice sizes.
 * Run by tools/build.py.
 */
final class BrowserLimitsRegression {
    private static int checked;
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
        checked++;
    }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }
    static final long AT = 1_790_000_000_000L;

    /** 준: "Ai브라우저 주소창 자동완성이 안돼": pages seen fill in the typed start and are listed, the often seen first. */
    static void history() {
        long now = 1_800_000_000_000L, day = 86_400_000L;
        BrowserHistory h = new BrowserHistory();
        h.visit("https://claude.ai/code", "Claude Code", now - day);
        h.visit("https://claude.ai/code", "Claude Code", now - day / 2);
        h.visit("https://claude.ai/code/session_01abc", "올인원 자비스 앱 기능 제안", now - 3600_000);
        h.visit("https://www.coupang.com/", "쿠팡", now - 2 * day);
        h.visit("https://classroom.google.com/u/0/h", "Google 클래스룸", now - 30 * day);
        check("claude.ai".equals(h.inline("cla", now)), "within the site name: the site only, the often seen one: " + h.inline("cla", now));
        check("claude.ai/code".equals(h.inline("claude.ai/c", now)), "past the site: up to the next part: " + h.inline("claude.ai/c", now));
        check("coupang.com".equals(h.inline("www.cou", now)) && "coupang.com".equals(h.inline("https://cou", now)), "www. and the scheme are not needed");
        check(h.inline("cla ude", now).isEmpty() && h.inline("naver", now).isEmpty(), "a search, or nothing seen: nothing filled in");
        List<BrowserHistory.Page> m = h.matches("cla", 5, now);
        check(m.size() == 3 && m.get(0).url().startsWith("https://claude.ai/code"), "addresses starting with it first, the often seen first: " + m);
        check(h.matches("자비스", 5, now).size() == 1, "found by its title");
        check(h.matches("구글 클래스", 5, now).isEmpty() && h.matches("google 클래스룸", 5, now).size() == 1, "every word somewhere");
        BrowserHistory back = BrowserHistory.of(h.json());
        check(back.size() == h.size() && "claude.ai".equals(back.inline("cla", now)), "kept and read back");
        h.visit("intent://scan#Intent;end", "x", now); h.visit("about:blank", "", now);
        check(h.size() == 4, "only web pages are kept");
        System.out.println("Browser history (address bar autocomplete): ok");
    }

    public static void main(String[] args) throws Exception {
        history();
        endlessScroll();
        newPages();
        gathering();
        circlesStay();
        taskMemory();
        navigation();
        bookmarks();
        kit();
        prompts();
        folders();
        work();
        voice();
        phoneSteps();
        phoneSizes();
        handedOff();
        System.out.println("Browser limits regression checks passed: " + checked);
    }

    // ── 폰 조작 (PhoneAgent, PhoneProgress): no 32-step or 6-minute stop; a job going round in place stops and says where ──

    private static JSONObject phoneScreen(String id, String... texts) {
        JSONArray elements = new JSONArray();
        for (int i = 0; i < texts.length; i++) elements.put(new JSONObject().put("id", "e" + i).put("role", "button").put("flags", "click").put("text", texts[i]));
        return new JSONObject().put("ok", true).put("snapshot_id", id).put("app", "com.example.notes").put("app_label", "메모장").put("elements", elements);
    }
    /** A phone model that calls one phone_action per turn (made by step from the turn number) until finish, then reports. */
    private static PhoneAgent.Model phoneModel(int finish, java.util.function.IntFunction<JSONObject> step) {
        int[] turn = {0};
        return input -> {
            int n = turn[0]++;
            if (n >= finish) return new PhoneAgent.Reply(new JSONArray(), "다 했어요.");
            return new PhoneAgent.Reply(new JSONArray().put(new JSONObject().put("type", "function_call").put("call_id", "c" + n).put("name", "phone_action")
                .put("arguments", step.apply(n).toString())), "");
        };
    }
    private static String run(PhoneAgent.Model model, PhoneAgent.Tools tools, String request, JSONArray seen) throws Exception {
        PhoneAgent.Model watched = input -> { if (seen != null) { seen.clear(); for (int i = 0; i < input.length(); i++) seen.put(input.get(i)); } return model.respond(input); };
        return new PhoneAgent().run(request, watched, tools, () -> {}, false);
    }

    private static void phoneSteps() throws Exception {
        // 300 steps, each opening a screen not seen before (a long list read item by item): far past the old 32, never stopped.
        int[] screens = {0};
        PhoneAgent.Tools fresh = (name, args) -> new JSONObject().put("ok", true).put("screen_after", phoneScreen("s" + ++screens[0], "항목 " + screens[0], "다음"));
        same("다 했어요.", run(phoneModel(300, n -> new JSONObject().put("action", "tap").put("element", "e1")), fresh, "메모 300개를 하나씩 열어 제목을 적어 줘", null), "300 steps on new screens run to the end");
        same(300, screens[0], "every step ran");

        // A feed scrolled forever: a new screen every step, but scrolls reach no new place. It stops at the checkpoint and says why.
        int[] scrolled = {0};
        PhoneAgent.Tools feed = (name, args) -> new JSONObject().put("ok", true).put("screen_after", phoneScreen("f" + ++scrolled[0], "글 " + scrolled[0]));
        try { run(phoneModel(10_000, n -> new JSONObject().put("action", "scroll_down")), feed, "피드 끝까지 봐 줘", null); check(false, "an endless scroll stops"); }
        catch (IllegalStateException stopped) {
            same(PhoneProgress.CHECKPOINT, scrolled[0], "at the first checkpoint, not before and not never");
            check(stopped.getMessage().contains("메모장") && stopped.getMessage().contains(PhoneProgress.CHECKPOINT + "단계 동안 새 화면으로 가지 않았고"), "says where and why: " + stopped.getMessage());
        }

        // The same tap on a screen that never changes: told once to change course, then stopped with where and why.
        JSONObject still = phoneScreen("x", "다음");
        PhoneAgent.Tools stuck = (name, args) -> new JSONObject().put("ok", true).put("screen_after", still);
        JSONArray seen = new JSONArray();
        try { run(phoneModel(1000, n -> new JSONObject().put("action", "tap").put("element", "e" + (n % 2))), stuck, "다음 눌러서 끝까지 가 줘", seen); check(false, "a circle stops"); }
        catch (IllegalStateException stopped) {
            check(stopped.getMessage().contains("메모장") && stopped.getMessage().contains("화면이"), "the stop says where and that nothing changed: " + stopped.getMessage());
            check(seen.toString().contains("Progress check by the app"), "the model was told to change course first");
            check(seen.length() < 80, "and it stopped soon after: " + seen.length() + " input items");
        }
        // Failure after failure (the gate refusing a payment button again and again) stops too, saying so.
        PhoneAgent.Tools refusing = (name, args) -> new JSONObject().put("ok", false).put("action_executed", false).put("execution_status", "not_dispatched").put("error", "결제 버튼");
        try { run(phoneModel(1000, n -> new JSONObject().put("action", "tap").put("element", "e" + n)), refusing, "주문해 줘", null); check(false, "failures stop"); }
        catch (IllegalStateException stopped) { check(stopped.getMessage().contains("연달아 실행되지 않았어요"), "says the steps did not run: " + stopped.getMessage()); }

        // Reads only look: a few in a row are a nudge, never a stop.
        PhoneProgress reads = new PhoneProgress();
        boolean stoppedByReads = false;
        for (int n = 0; n < 40; n++) stoppedByReads |= reads.read(still) == PhoneProgress.Verdict.STOP;
        check(!stoppedByReads, "reads are never stopped by the circle guards");

        // A long job's older screens shrink instead of the job stopping for its size.
        JSONArray input = new JSONArray().put(new JSONObject().put("role", "user").put("content", "x"));
        for (int n = 0; n < 40; n++) {
            input.put(new JSONObject().put("type", "function_call").put("call_id", "c" + n).put("name", "phone_action").put("arguments", "{}"));
            input.put(new JSONObject().put("type", "function_call_output").put("call_id", "c" + n).put("output", new JSONObject().put("ok", true).put("screen_after", phoneScreen("s" + n, "가".repeat(20_000))).toString()));
        }
        check(PhoneVisualEvidence.textSize(input) > PhoneAgent.MAX_CONTEXT, "the test input is over budget");
        PhoneAgent.compact(input, PhoneAgent.MAX_CONTEXT);
        check(PhoneVisualEvidence.textSize(input) <= PhoneAgent.MAX_CONTEXT, "compacted within budget: " + PhoneVisualEvidence.textSize(input));
        same(81, input.length(), "every call keeps its output");
        check(input.getJSONObject(80).getString("output").contains("가".repeat(20_000)), "the newest screen is kept whole");
        check(input.getJSONObject(2).getString("output").contains("trimmed"), "an old one is shrunk");
    }

    private static void phoneSizes() throws Exception {
        // A long request is cut, never refused (was "폰 조작 요청을 4,000자 이내로…").
        String asked = "다".repeat(6000);
        JSONArray seen = new JSONArray();
        same("다 했어요.", run(phoneModel(0, n -> new JSONObject()), (name, args) -> new JSONObject().put("ok", true), asked, seen), "a 6,000-character phone request runs");
        check(seen.toString().contains(asked), "and the model gets all of it");
        run(phoneModel(0, n -> new JSONObject()), (name, args) -> new JSONObject().put("ok", true), "다".repeat(PhoneAgent.MAX_REQUEST + 50), seen);
        check(!seen.toString().contains("다".repeat(PhoneAgent.MAX_REQUEST + 1)), "past MAX_REQUEST it is cut");
        same(PhoneAgent.MAX_REQUEST, PhoneAgent.clip("가".repeat(PhoneAgent.MAX_REQUEST + 9)).length(), "clip cuts to MAX_REQUEST");
        // The completion check reads a long goal and report in part, never failing a job after the work was done.
        try { AutomationGate.phoneCompletion("가".repeat(5000), "못 했어요. " + "나".repeat(5000), new JSONObject().put("ok", true), 1); checked++; }
        catch (IllegalStateException tooLong) { check(false, "a 5,000-character goal or report no longer fails the job: " + tooLong.getMessage()); }
        try { AutomationGate.phoneCompletion("메모 앱에서 " + "가".repeat(5000), "메모를 저장했어요." + "나".repeat(5000), new JSONObject().put("ok", true), 1); check(false, "pending"); }
        catch (PhoneAgent.CompletionPending pending) { checked++; }
        catch (IllegalStateException tooLong) { check(false, "a long report is checked on the screen, not refused: " + tooLong.getMessage()); }
        // The voice assistant's spoken phone instruction is taken whole.
        VoiceBrowserRequest words = new VoiceBrowserRequest();
        words.finalized(3, "카".repeat(5000));
        same(5000, words.phoneInstruction(3).length(), "a 5,000-character spoken phone instruction");
        // A finish report longer than 4,000 characters is a report, not a broken plan.
        same("가".repeat(5000), PhonePlans.reply(new JSONObject().put("tool", "finish").put("args", new JSONObject()).put("message", "가".repeat(5000)).toString(), null).text, "a long finish report");
    }

    // ── Handed-off work: queues wait instead of refusing; a picture word does not refuse a text task ──
    private static void handedOff() throws Exception {
        JSONObject room = new JSONObject().put("id", "w1");
        for (int i = 0; i < 40; i++) WorkQueue.add(room, "지시 " + i, new JSONArray(), WorkBook.CHATGPT, AT + i);
        same(40, WorkQueue.size(room), "40 instructions wait their turn (was 8)");
        TaskBook tasks = new TaskBook();
        for (int i = 0; i < 30; i++) tasks.enqueue("조사 " + i);
        same(30, tasks.pendingCount(), "30 tasks wait (was 12)");
        JSONObject longTask = tasks.enqueue("라".repeat(20_000));
        same(20_000, longTask.getString("request").length(), "a 20,000-character task is taken (was refused past 12,000)");
        same(TaskBook.REQUEST, tasks.enqueue("마".repeat(TaskBook.REQUEST + 10)).getString("request").length(), "past REQUEST it is cut, not refused");
        check(WorkRoomPool.CEILING >= 100 && GenerationPool.CEILING >= 100, "work rooms and pictures wait far past twelve");
        check(new WorkRoomPool().hasRoom() && new GenerationPool().hasRoom(), "with room");
        // "이 사진 속 표 내용 고쳐서 넣어 줘" with a photo is a text task about the photo, not a picture edit.
        JSONArray photo = new JSONArray().put(new JSONObject().put("id", "a1").put("kind", WorkBook.IMAGE).put("name", "표.jpg"));
        same(null, Drawing.chatArguments("이 사진 속 표 내용 고쳐서 넣어 줘", new JSONArray(), photo, true), "a table in a photo edited as text");
        same(null, Drawing.chatArguments("사진에 있는 글 오타 고쳐서 정리해 줘", new JSONArray(), photo, true), "a photo's text corrected");
        JSONObject brighter = Drawing.chatArguments("이 사진 배경 밝게 바꿔 줘", new JSONArray(), photo, true);
        check(brighter != null && brighter.optBoolean("edit"), "the photo's look changed is still a picture edit: " + brighter);
        check(Drawing.chatArguments("고양이 그림 그려 줘", new JSONArray(), new JSONArray(), true) != null, "a drawing is still a drawing");
    }

    /** One scroll on a feed whose screen changes every time (a new page key) while the address stays the same. */
    private static BrowserJournal.Verdict scroll(BrowserJournal journal, String url, int n) {
        journal.page(url, "피드");
        return journal.step("아래로 스크롤", "바뀜", false, "scroll:down", "screen-" + n, true, AT + n * 1000L);
    }

    private static void endlessScroll() {
        BrowserJournal.clear();
        BrowserJournal journal = BrowserJournal.open("scroll", "gpt", "피드를 끝까지 봐 줘", AT);
        journal.page("https://feed.example.com/home", "피드"); // the page the job starts on, before its first step
        BrowserJournal.Verdict verdict = BrowserJournal.Verdict.GO; int n = 0;
        while (verdict != BrowserJournal.Verdict.STOP && n < 1000) verdict = scroll(journal, "https://feed.example.com/home#item-" + n, ++n);
        same(BrowserJournal.Verdict.STOP, verdict, "an endless scroll on one address stops");
        same(BrowserJournal.CHECKPOINT, n, "at the first checkpoint, not before (no circle guard fired) and not never");
        check(journal.why().contains(BrowserJournal.CHECKPOINT + "단계 동안 새 페이지로 가지 않았고"), "says it reached no new page: " + journal.why());
        check(journal.why().contains("새로 모은 것"), "and gathered nothing: " + journal.why());
        check(journal.why().contains(BrowserJournal.CHECKPOINT + "단계 전"), "and how long since anything new: " + journal.why());
        same("feed.example.com", journal.site(), "where it stopped");

        // Reaching one new page early buys one window, never forever: the next checkpoint stops it.
        BrowserJournal later = BrowserJournal.open("scroll-2", "gpt", "피드", AT);
        later.page("https://feed.example.com/", "피드");
        verdict = BrowserJournal.Verdict.GO; n = 0;
        while (verdict != BrowserJournal.Verdict.STOP && n < 1000) verdict = scroll(later, n < 3 ? "https://feed.example.com/" : "https://feed.example.com/latest", ++n);
        same(2 * BrowserJournal.CHECKPOINT, n, "a page reached in the first window passes one checkpoint, then the scroll stops at the next");
        check(later.lines(1000).stream().anyMatch(l -> l.contains(BrowserJournal.CHECKPOINT + "단계마다 확인: 새 페이지 1곳 · 모은 자료 0개")), "the passed checkpoint is a line in the journal");
        same(2 * BrowserJournal.CHECKPOINT - 4, Integer.parseInt(later.why().replaceAll(".*새것이 생긴 건 (\\d+)단계 전.*", "$1")), "steps since the last new page (step 4)");
    }

    private static void newPages() {
        BrowserJournal journal = BrowserJournal.open("pages", "claude", "기사 500개를 차례로 읽어 정리해 줘", AT);
        journal.page("https://news.example.com/", "뉴스");
        BrowserJournal.Verdict verdict = BrowserJournal.Verdict.GO; List<String> notes = new ArrayList<>();
        for (int n = 1; n <= 4 * BrowserJournal.CHECKPOINT && verdict != BrowserJournal.Verdict.STOP; n++) {
            journal.page("https://news.example.com/article/" + (n / 10), "기사");
            verdict = journal.step("다음 기사", "바뀜", false, "click:next", "screen-" + n, true, AT + n * 1000L);
            String note = journal.takeNote(); if (!note.isEmpty()) notes.add(note);
        }
        check(verdict != BrowserJournal.Verdict.STOP, "a job reaching a new page every ten steps never stops at a checkpoint");
        same(600, journal.count(), "it ran past every checkpoint: no step cap any more");
        same(4, notes.size(), "one line at each checkpoint passed");
        same(BrowserJournal.CHECKPOINT + "단계마다 확인: 새 페이지 15곳 · 모은 자료 0개", notes.get(1), "the checkpoint line counts the new pages since the last one");
        same("", journal.takeNote(), "the line is given once");
    }

    private static void gathering() {
        // Same address and the same feed, but the job types into a field once in each window: that is work, it goes on.
        BrowserJournal journal = BrowserJournal.open("typing", "gemini", "댓글 200개에 답글", AT);
        journal.page("https://feed.example.com/", "피드");
        BrowserJournal.Verdict verdict = BrowserJournal.Verdict.GO;
        for (int n = 1; n <= 3 * BrowserJournal.CHECKPOINT && verdict != BrowserJournal.Verdict.STOP; n++) {
            if (n % 100 == 0) journal.gathered();
            verdict = scroll(journal, "https://feed.example.com/", n);
        }
        check(verdict != BrowserJournal.Verdict.STOP, "something gathered in each window keeps it going: " + journal.why());
        check(journal.lines(1000).stream().anyMatch(l -> l.contains("모은 자료 1개")), "and the line says what was gathered");
        // One thing gathered then nothing: the window after the next stops it.
        BrowserJournal once = BrowserJournal.open("once", "gemini", "x", AT);
        once.page("https://feed.example.com/", "피드");
        verdict = BrowserJournal.Verdict.GO; int n = 0;
        while (verdict != BrowserJournal.Verdict.STOP && n < 1000) { if (n == 10) once.gathered(); verdict = scroll(once, "https://feed.example.com/", ++n); }
        same(2 * BrowserJournal.CHECKPOINT, n, "gathered once: one more window, then it stops");
    }

    private static void circlesStay() {
        // The circle guards are as they were: the same step on an unchanged page warns, then stops within WARNING_SPAN.
        BrowserJournal journal = BrowserJournal.open("circle", "gpt", "x", AT);
        journal.page("https://site.example.com/", "s");
        List<BrowserJournal.Verdict> verdicts = new ArrayList<>();
        for (int n = 1; n <= 8; n++) verdicts.add(journal.step("「다음」 누름", "그대로", false, "click:e1", "same", true, AT + n));
        same(BrowserJournal.Verdict.WARN, verdicts.get(BrowserJournal.REPEATS), "the fourth same step warns");
        same(BrowserJournal.Verdict.STOP, verdicts.get(2 * BrowserJournal.REPEATS), "the next circle stops");
        // Reads only look: never stopped, however many.
        BrowserJournal reads = BrowserJournal.open("reads", "gpt", "x", AT);
        boolean stopped = false;
        for (int n = 1; n <= 40; n++) stopped |= reads.step("페이지 읽기", "✓", false, "read", "same", false, true, AT + n) == BrowserJournal.Verdict.STOP;
        check(!stopped, "reads are never stopped by the circle guards");
        // Jobs and steps kept: far more than the six jobs and eighty steps of before.
        BrowserJournal.clear();
        for (int i = 0; i < 60; i++) BrowserJournal.open("job" + i, "gpt", "x", AT).end("완료", AT + 1);
        BrowserJournal big = BrowserJournal.open("big", "gpt", "가".repeat(2000), AT);
        for (int n = 1; n <= 1200; n++) { big.page("https://site.example.com/p" + n, "p"); big.step("다음", "바뀜", false, "c" + n, "k" + n, true, AT + n); }
        same(1000, big.lines(5000).size(), "1000 steps kept");
        check(big.report(1, AT).contains("가".repeat(900)), "the request is kept up to 1000 characters");
        check(BrowserJournal.live(AT + 23 * 3_600_000L).contains("브라우저 작업"), "a job is shown for a day after");
    }

    private static void taskMemory() {
        BrowserTaskContext context = new BrowserTaskContext();
        String big = "가".repeat(90_000);
        check(context.canAccept(big), "a 90,000-character request is taken");
        check(!context.canAccept("가".repeat(BrowserPrompts.REQUEST_LIMIT + 1)), "past REQUEST_LIMIT it is not");
        int dropped = 0;
        for (int i = 0; i < 8; i++) {
            check(context.canAccept(i + big), "turn " + i + " is never refused for a full memory");
            dropped += context.accept(i + big);
            context.finish("결과 " + i, "done");
        }
        check(dropped > 0, "the oldest turns were let go");
        String snapshot = context.snapshot();
        JSONObject saved = new JSONObject(snapshot);
        JSONArray requests = saved.getJSONArray("requests"), outcomes = saved.getJSONArray("outcomes");
        int size = 0; for (int i = 0; i < requests.length(); i++) size += requests.getString(i).length();
        check(size <= BrowserTaskContext.USER_BUDGET, "the memory stays within its budget: " + size);
        same(7 + big, context.lastRequest(), "the newest request stays");
        same(8 - dropped, requests.length(), "dropped turns are gone");
        for (int i = 0; i < outcomes.length(); i++) {
            JSONObject row = outcomes.getJSONObject(i);
            same("결과 " + (dropped + row.getInt("request_index")), row.getString("result"), "each result still points at its own request");
        }
        BrowserTaskContext back = new BrowserTaskContext();
        check(back.restore(snapshot), "the trimmed memory reads back");
        check(back.canAccept("다음"), "and takes the next request");
        // A memory saved larger than the budget (an older build, a bigger budget) is read back, its oldest turns let go.
        JSONArray huge = new JSONArray(); for (int i = 0; i < 6; i++) huge.put(i + big);
        BrowserTaskContext old = new BrowserTaskContext();
        check(old.restore(new JSONObject().put("version", 1).put("requests", huge).put("outcomes", new JSONArray()).put("result", "").put("state", "done").toString()), "an oversized memory is not unreadable");
        check(old.canAccept("이어서"), "and does not refuse the next request");
        same(5 + big, old.lastRequest(), "its newest request kept");
    }

    private static void navigation() {
        String[] asked = {
            "https://www.youtube.com/watch?v=abc123&t=42s 열어줘",
            "https://docs.example.com/guide#install 로 이동해 줘",
            "http://192.168.0.10:8080/admin 열어",
            "https://login.example.com/ 접속해",
            "https://accounts.google.com/ServiceLogin?continue=x 열어줘",
            "open https://sso.example.org/auth?next=%2Fhome please",
        };
        String[] url = {
            "https://www.youtube.com/watch?v=abc123&t=42s",
            "https://docs.example.com/guide#install",
            "http://192.168.0.10:8080/admin",
            "https://login.example.com/",
            "https://accounts.google.com/ServiceLogin?continue=x",
            "https://sso.example.org/auth?next=%2Fhome",
        };
        for (int i = 0; i < asked.length; i++) {
            JSONObject open = BrowserTools.explicitNavigation(asked[i]);
            check(open != null && "open".equals(open.optString("action")), "opened as asked: " + asked[i] + " → " + open);
            same(url[i], open.optString("url"), "the address exactly as written");
        }
        JSONObject userinfo = BrowserTools.explicitNavigation("https://user:pw@example.com/ 열어줘");
        check(userinfo != null && !userinfo.has("action") && userinfo.optString("error").contains("비밀번호"), "an address carrying a password is not opened, and says why");
        same(null, BrowserTools.explicitNavigation("유튜브에서 고양이 영상 찾아 줘"), "a task, not an address: the planner");
        same("back", BrowserTools.explicitNavigation("뒤로 가 줘").optString("action"), "back is still back");
    }

    private static void bookmarks() {
        String saved = "[]";
        for (int i = 0; i < BrowserKit.MAX_BOOKMARKS; i++) {
            BrowserKit.Added added = BrowserKit.add(saved, List.of(new BrowserKit.Bookmark("https://site" + i + ".example.com/", "사이트 " + i, "", AT + i)));
            same("", added.note(), "under the cap nothing goes");
            saved = added.saved();
        }
        BrowserKit.Added more = BrowserKit.add(saved, List.of(new BrowserKit.Bookmark("https://new.example.com/", "새 사이트", "", AT + 1000)));
        same(BrowserKit.MAX_BOOKMARKS, BrowserKit.bookmarks(more.saved()).size(), "the 101st keeps the count at the cap");
        same(1, more.dropped().size(), "one goes");
        same("https://site0.example.com/", more.dropped().get(0).url(), "the oldest goes");
        same("북마크는 100개까지라 가장 오래된 ‘사이트 0’를 뺐어요", more.note(), "and the user is told which, never silently");
        check(BrowserKit.bookmarked(more.saved(), "https://new.example.com/"), "the new one is kept");
        List<BrowserKit.Bookmark> file = new ArrayList<>();
        for (int i = 0; i < 150; i++) file.add(new BrowserKit.Bookmark("https://import" + i + ".example.com/", "가져온 " + i, "폴더", AT - 100_000 + i));
        BrowserKit.Added imported = BrowserKit.add(more.saved(), file);
        same(BrowserKit.MAX_BOOKMARKS, BrowserKit.bookmarks(imported.saved()).size(), "an import stays within the cap");
        same(150, imported.dropped().size(), "the 150 oldest (all older than those kept) are left out");
        same(0, imported.added(), "none of the file's older pages stayed");
        same("북마크는 100개까지라 가장 오래된 150개를 뺐어요", imported.note(), "the import says how many were left out");
        List<BrowserKit.Bookmark> parsed = new ArrayList<>();
        StringBuilder html = new StringBuilder("<DL>");
        for (int i = 0; i < 300; i++) html.append("<DT><A HREF=\"https://p").append(i).append(".example.com/\" ADD_DATE=\"").append(1_700_000_000 + i).append("\">P").append(i).append("</A>");
        parsed.addAll(BrowserKit.parseExport(html.append("</DL>").toString(), AT));
        same(300, parsed.size(), "the whole export file is read, so an import knows what it leaves out");
    }

    private static void kit() {
        List<BrowserKit.Bookmark> tabs = new ArrayList<>();
        for (int i = 0; i < 40; i++) tabs.add(new BrowserKit.Bookmark("https://tab" + i + ".example.com/", "탭 " + i, "", AT));
        String projects = BrowserKit.saveProject("", "여행 준비", tabs, AT);
        same(40, BrowserKit.projects(projects).get(0).pages().size(), "a project keeps every tab (was 6)");
        for (int i = 0; i < 40; i++) projects = BrowserKit.saveProject(projects, "프로젝트 " + i, tabs.subList(0, 1), AT + i);
        same(41, BrowserKit.projects(projects).size(), "far more than 30 projects");
        String skills = "";
        for (int i = 0; i < 120; i++) skills = BrowserKit.saveSkill(skills, "", "스킬 " + i, "할 일 " + i, "", AT + i);
        same(120, BrowserKit.skills(skills).size(), "far more than 50 skills");
        String longSkill = BrowserKit.saveSkill("", "", "이".repeat(BrowserKit.SKILL_NAME), "할".repeat(BrowserKit.SKILL_PROMPT), "https://example.com/" + "a".repeat(5000), AT);
        same(BrowserKit.SKILL_PROMPT, BrowserKit.skills(longSkill).get(0).prompt().length(), "a 20,000-character skill is kept whole");
        same(BrowserKit.SKILL_NAME, BrowserKit.skills(longSkill).get(0).name().length(), "a 200-character name too");
    }

    private static void prompts() {
        String stored = "";
        for (int i = 0; i < 40; i++) stored = BrowserPrompts.remember(stored, "요청 " + i);
        same(BrowserPrompts.RECENT_LIMIT, BrowserPrompts.recents(stored).size(), "30 recent requests remembered");
        String long4000 = "이".repeat(4000);
        check(BrowserPrompts.recents(BrowserPrompts.remember(stored, long4000)).get(0).text().equals(long4000), "a 4000-character request is remembered");
        same(BrowserPrompts.QUOTE_LIMIT, BrowserPrompts.quote("가".repeat(50_000)).length(), "a selection quoted up to 20,000 characters");
        check(BrowserPrompts.selectionRead(BrowserPrompts.translate("가".repeat(15_000))), "a long selection is still the app's own read");
    }

    private static void folders() {
        same("자료.7z", FolderTools.name("자료.7z", "x.7z", ""), "any kind of file is kept (7z)");
        same("책.epub", FolderTools.name("책.epub", "x.epub", "zip"), "a zip-based format under its own name");
        same("notes", FolderTools.name("", "notes", ""), "a file without an extension too");
        same(null, FolderTools.name("앱.apk", "x.apk", "zip"), "never an installer");
        same(null, FolderTools.name("setup.exe", "setup.exe", ""), "never an executable");
        same(null, FolderTools.name("tool.dmg", "tool.dmg", ""), "never another system's installer");
        same(null, FolderTools.name("보고서.pdf", "x.html", ""), "a page is still not kept as a PDF");
        String longName = FolderTools.name("가".repeat(200) + ".pdf", "x.pdf", "pdf");
        check(longName != null && longName.endsWith(".pdf") && longName.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= FolderTools.NAME, "a long Korean name fits 255 bytes: " + (longName == null ? 0 : longName.length()));
        StringBuilder deep = new StringBuilder(); for (int i = 0; i < 20; i++) deep.append(i == 0 ? "" : "/").append("f").append(i);
        same(deep.toString(), FolderTools.folder(deep.toString()), "20 folders deep");
        same(null, FolderTools.folder(deep + "/f20"), "21 is not");
    }

    private static void work() throws Exception {
        // No cap on how many subtasks one call runs or how many files one subtask receives (it was 10 and 50, and files past
        // the 50th were silently not kept): 40 subtasks of 50,000 characters, 500 files each, are all taken.
        JSONArray tasks = new JSONArray();
        for (int i = 0; i < 40; i++) tasks.put(new JSONObject().put("request", "다".repeat(BrowserWorkJobs.REQUEST)).put("url", "https://example.com/").put("expected_downloads", 500));
        JSONArray taken = BrowserWorkJobs.requests(new JSONObject().put("tasks", tasks));
        same(40, taken.length(), "forty tasks in one call");
        same(500, taken.getJSONObject(39).getInt("expected_downloads"), "five hundred files for one task");
        try { BrowserWorkJobs.requests(new JSONObject().put("tasks", new JSONArray().put(new JSONObject().put("request", "x").put("url", "https://example.com/").put("expected_downloads", -1)))); check(false, "negative"); }
        catch (IllegalArgumentException wrong) { check(wrong.getMessage().contains("0 이상"), "a negative count is still a mistake: " + wrong.getMessage()); }
        try { BrowserWorkJobs.requests(new JSONObject().put("tasks", new JSONArray())); check(false, "none"); }
        catch (IllegalArgumentException none) { check(none.getMessage().contains("하나 이상"), "no task at all is still a mistake"); }
        String declared = BrowserWorkJobs.declarations().toString();
        check(!declared.contains("maxItems") && !declared.contains("\"maximum\""), "the tool tells the model no count cap: " + declared);
        check(!declared.contains("1-10"), "nor a 1-10 range");
        for (java.lang.reflect.Field field : BrowserWorkJobs.class.getFields())
            check(!field.getName().equals("BATCH") && !field.getName().equals("DOWNLOADS"), "no BATCH or DOWNLOADS cap left: " + field.getName());
        BrowserWorkJobs receipts = new BrowserWorkJobs("room", "run");
        JSONObject last = null;
        for (int i = 0; i < 1500; i++) last = receipts.add(new JSONObject().put("request", "r").put("url", "https://example.com/").put("expected_downloads", 0));
        same("queued", receipts.status(last.getString("job_id")).optString("state"), "1,500 queued receipts are kept (was 200)");
        // The device pool lets a large batch wait its turn instead of refusing it (it took 100 waiting).
        WorkRoomPool pool = new WorkRoomPool(1, Integer.MAX_VALUE);
        java.util.concurrent.CountDownLatch hold = new java.util.concurrent.CountDownLatch(1);
        check(pool.execute("first", () -> { try { hold.await(); } catch (InterruptedException ignored) { } }), "the first runs");
        boolean all = true;
        for (int i = 0; i < 300; i++) all &= pool.execute("t" + i, () -> {});
        hold.countDown();
        check(all, "300 more wait their turn");
        // A stopped turn gives its place up at once (준: "실수로 정지버튼을 눌렀는데 그 후로 진행이 안돼"): with the only worker still
        // winding a stopped turn down, the next one runs anyway; the extra worker goes when the stopped one ends.
        WorkRoomPool rooms = new WorkRoomPool(1, 10);
        java.util.concurrent.CountDownLatch stuck = new java.util.concurrent.CountDownLatch(1), began = new java.util.concurrent.CountDownLatch(1), next = new java.util.concurrent.CountDownLatch(1);
        Object stopped = new Object();
        check(rooms.execute(stopped, () -> { began.countDown(); try { stuck.await(); } catch (InterruptedException ignored) { } }), "a turn runs");
        try { check(began.await(5, java.util.concurrent.TimeUnit.SECONDS), "it began"); } catch (InterruptedException e) { throw new AssertionError(e); }
        check(rooms.execute("after", next::countDown), "the next one waits");
        try { check(!next.await(300, java.util.concurrent.TimeUnit.MILLISECONDS), "behind the running one"); } catch (InterruptedException e) { throw new AssertionError(e); }
        check(rooms.release(stopped), "the stopped one gives its place up");
        try { check(next.await(5, java.util.concurrent.TimeUnit.SECONDS), "the next one runs while the stopped one winds down"); } catch (InterruptedException e) { throw new AssertionError(e); }
        check(!rooms.release(stopped), "once");
        stuck.countDown();
        for (int i = 0; i < 50 && rooms.workers() > 1; i++) try { Thread.sleep(20); } catch (InterruptedException ignored) { }
        same(1, rooms.workers(), "the extra worker goes when the stopped turn ends");
        // Drive: Drive's own 5,120GB for one file (was 300MB), and no count of changed files per run (was 200).
        same(5120L << 30, GoogleDrive.MEDIA_LIMIT, "a file to Drive up to Drive's own limit");
        for (java.lang.reflect.Field field : GoogleDrive.class.getFields()) check(!field.getName().equals("CHANGE_LIMIT"), "no CHANGE_LIMIT left");
        BrowserArtifactPolicy.Info pdf = BrowserArtifactPolicy.classify("https://example.com/a.pdf", Map.of("Content-Type", "application/pdf"));
        BrowserArtifactPolicy.Info picture = BrowserArtifactPolicy.classify("https://example.com/a.png", Map.of("Content-Type", "image/png"));
        same(4L << 30, pdf.limit(), "a PDF up to 4GB");
        same(4L << 30, picture.limit(), "a picture up to 4GB");
        try { BrowserArtifactPolicy.classify("https://example.com/a.apk", Map.of("Content-Type", "application/vnd.android.package-archive")); check(false, "apk"); }
        catch (java.io.IOException refused) { check(refused.getMessage().contains("실행 파일"), "an installer is still refused"); }
        same(200, MainBrowser.ROUNDS, "200 rounds a browsing reply");
        same(4L << 30, MusicDownload.LIMIT, "an audio file up to 4GB");
    }

    private static void voice() {
        BrowserJobs jobs = new BrowserJobs();
        JSONObject accepted = jobs.submit("call", "나".repeat(BrowserPrompts.REQUEST_LIMIT), (request, done) -> {}, value -> {});
        check(accepted.optBoolean("accepted"), "a 100,000-character browser job is taken: " + accepted);
        for (int i = 0; i < 63; i++) check(jobs.submit("c" + i, "r" + i, (request, done) -> {}, value -> {}).optBoolean("accepted"), "64 running jobs at once");
        check(jobs.submit("c64", "r", (request, done) -> {}, value -> {}).optBoolean("busy"), "the 65th waits for one to finish");
        VoiceBrowserRequest words = new VoiceBrowserRequest();
        words.finalized(7, "라".repeat(VoiceBrowserRequest.TASK_LIMIT));
        JSONObject envelope = new JSONObject(words.instruction(7, "마".repeat(9000), "tab"));
        same(VoiceBrowserRequest.TASK_LIMIT, envelope.getString("original_user_instruction").length(), "a 50,000-character spoken task");
        same(VoiceBrowserRequest.INTERPRETATION_LIMIT, envelope.getString("model_interpretation").length(), "with 8000 characters of the voice model's reading");
        check(envelope.toString().length() <= BrowserPrompts.REQUEST_LIMIT, "and the whole fits one browser request");
    }
}
