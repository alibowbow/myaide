package dev.jun.gyeot;

import dev.jun.gyeot.core.SchoolBook;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 나의학교's teachers set up from a request (준: "나의학교에 세상의 모든 궁금증을 물어보고 알려주는 친절한 선생님 세팅해줘" only searched for a
 * project in 메인 대화; "나의학교에서 선생님 세팅을 요청에 따라 자동 세팅할 수 있게 해줘", "AI채우기 마음에 안 들면 다시 채우기도 안되고 그걸
 * 채우는 모델도 한정적이야", "대화방식이 획일적이야").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class SchoolSetupTests {
    @Test public void theMainChatMakesATeacherFromTheRequest() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        assertTrue(SchoolWorkTools.wanted("나의학교에 세상의 모든 궁금증을 물어보고 알려주는 친절한 선생님 세팅해줘"));
        assertFalse(SchoolWorkTools.wanted("오늘 날씨 어때"));
        SchoolWorkTools tools = new SchoolWorkTools(app);
        JSONArray names = new JSONArray(); for (int i = 0; i < tools.declarations().length(); i++) names.put(tools.declarations().getJSONObject(i).optString("name"));
        assertTrue(names.toString(), names.toString().contains(SchoolWorkTools.MAKE));
        JSONObject made = tools.run(SchoolWorkTools.MAKE, new JSONObject().put("name", "한궁금").put("subject", "세상의 모든 궁금증").put("level", "누구나")
            .put("style", "호기심 많은 탐험가처럼 신나게 설명해요. 비유를 즐겨 쓰고 '자, 그럼!'이 입버릇이에요.").put("method", "ask"));
        assertTrue(made.toString(), made.optBoolean("ok"));
        SchoolBook.Teacher t = SchoolActivity.book(app).teacher(made.getString("id"));
        assertNotNull(t); assertEquals("한궁금", t.name()); assertEquals("ask", t.method());
        // Changed by id, only what changes.
        JSONObject changed = tools.run(SchoolWorkTools.EDIT, new JSONObject().put("id", t.id()).put("level", "초등학생"));
        assertTrue(changed.toString(), changed.optBoolean("ok"));
        assertEquals("초등학생", SchoolActivity.book(app).teacher(t.id()).level());
        assertEquals("세상의 모든 궁금증", SchoolActivity.book(app).teacher(t.id()).subject());
        assertFalse(tools.run(SchoolWorkTools.EDIT, new JSONObject().put("id", "없음")).optBoolean("ok"));
    }

    /** A teacher reaches for tools (준: "툴을 자유자재로 다루는 선생님이 필요"): 마이튜브 at least, visuals by the chat's own blocks. */
    @Test public void aTeacherHasToolsAndVisuals() throws Exception {
        GyeotApp app = (GyeotApp) RuntimeEnvironment.getApplication();
        WorkTools tools = TeacherTools.build(app, app.store(), "t1", () -> false);
        assertTrue(tools.declarations().toString(), tools.declarations().toString().contains(TeacherTools.PLAY));
        assertTrue(TeacherTools.GUIDE.contains("mermaid") && TeacherTools.GUIDE.contains("mytube_play") && TeacherTools.GUIDE.contains("python_run"));
        JSONObject played = tools.run(TeacherTools.PLAY, new JSONObject().put("query", "피타고라스 정리 증명 애니메이션"));
        assertTrue(played.toString(), played.optBoolean("ok"));
        assertEquals("피타고라스 정리 증명 애니메이션", MyTubeActivity.searchAndPlay);
        MyTubeActivity.searchAndPlay = null;
        assertFalse(tools.run(TeacherTools.PLAY, new JSONObject().put("query", " ")).optBoolean("ok"));
    }

    /**
     * 웹 검색 (준: "검색을해봐" → "지금 이 채팅에서는 웹을 실시간으로 검색할 수 없어요"): the teacher's request carries the provider's search
     * where the connection has it, made when the student asks; the pages come under the answer; a connection without search
     * says so when asked, and Antigravity is never told it has none.
     */
    @Test public void aTeacherSearchesTheWeb() throws Exception {
        String ask = "검색을해봐";
        dev.jun.gyeot.core.MainRequest gpt = SchoolActivity.request("너는 선생님이야.", "학생: " + ask, dev.jun.gyeot.core.WorkBook.CHATGPT, ask);
        assertTrue("ChatGPT searches", gpt.search());
        assertTrue("and is made to when asked", gpt.always());
        assertTrue(gpt.instructions(), gpt.instructions().contains("웹 검색으로 찾아보고") && gpt.instructions().contains("'검색할 수 없다'고 하지 마"));
        assertTrue("the search stays when the request is fitted to the connection", gpt.fitting(dev.jun.gyeot.core.WorkBook.CHATGPT).search());
        dev.jun.gyeot.core.MainRequest plain = SchoolActivity.request("s", "t", dev.jun.gyeot.core.WorkBook.CHATGPT, "피타고라스 정리 알려줘");
        assertTrue("search offered on every question", plain.search());
        assertFalse("but made only when asked", plain.always());
        for (String engine : new String[]{dev.jun.gyeot.core.WorkBook.CLAUDE, dev.jun.gyeot.core.WorkBook.GEMINI}) {
            dev.jun.gyeot.core.MainRequest r = SchoolActivity.request("s", "t", engine, ask);
            assertTrue(engine, r.search() && r.fetch() && !r.always());
        }
        assertTrue(SchoolActivity.request("s", "t", dev.jun.gyeot.core.WorkBook.GROK, ask).search());
        dev.jun.gyeot.core.MainRequest nim = SchoolActivity.request("s", "t", dev.jun.gyeot.core.WorkBook.NIM, ask);
        assertFalse(nim.search());
        assertTrue(nim.instructions(), nim.instructions().contains("검색하지 못한다고") && nim.instructions().contains("모델 줄"));
        dev.jun.gyeot.core.MainRequest agy = SchoolActivity.request("s", "t", dev.jun.gyeot.core.WorkBook.ANTIGRAVITY, ask);
        assertFalse(agy.instructions(), agy.instructions().contains("웹 검색:"));

        // The pages under the answer, cited first, each once, none the answer already links; brackets in titles stay text.
        JSONArray pages = new JSONArray()
            .put(new JSONObject().put("uri", "https://example.org/lean(proof)").put("title", "[Lean] 증명"))
            .put(new JSONObject().put("uri", "https://www.anthropic.com/news/proof").put("title", "Anthropic 소식").put("cited", true))
            .put(new JSONObject().put("uri", "https://www.anthropic.com/news/proof").put("title", "Anthropic 소식"))
            .put(new JSONObject().put("uri", "https://already.example/x").put("title", "이미 있음"));
        String shown = SchoolActivity.shown(new MainAdapters.Reply("찾아봤어요. [원문](https://already.example/x)", pages, ""), gpt, true);
        assertTrue(shown, shown.startsWith("찾아봤어요.") && shown.contains("\n\n출처\n- ["));
        assertTrue(shown, shown.indexOf("anthropic.com/news/proof") < shown.indexOf("example.org"));
        assertEquals(shown, shown.indexOf("anthropic.com/news/proof"), shown.lastIndexOf("anthropic.com/news/proof"));
        assertTrue(shown, shown.contains("(https://example.org/lean%28proof%29)") && !shown.contains("[[") && !shown.contains("[Lean]"));
        assertEquals(shown, shown.indexOf("already.example/x"), shown.lastIndexOf("already.example/x"));
        assertEquals("no pages: the answer as it was", "답", SchoolActivity.shown(new MainAdapters.Reply("답", new JSONArray(), ""), gpt, true));
        // A search asked for that did not happen says so; one not asked for does not.
        MainAdapters.Reply refused = new MainAdapters.Reply("검색 없이 답", new JSONArray(), "").withoutSearch();
        assertTrue(SchoolActivity.shown(refused, gpt, true).endsWith(SchoolBook.UNSEARCHED));
        assertFalse(SchoolActivity.shown(refused, plain, false).contains(SchoolBook.UNSEARCHED));

        for (String yes : new String[]{"검색을해봐", "검색해 줘", "인터넷에서 찾아봐", "찾아 줄래?", "최신 뉴스 알려줘", "출처가 어디야", "그거 사실이야?", "구글링 해봐", "search it"})
            assertTrue(yes, SchoolBook.searchAsked(yes));
        for (String no : new String[]{"피타고라스 정리 알려줘", "정보처리기사 공부법", "뉴스 영어 표현 알려줘", "구글 시트 사용법", "찾기 문제 풀어 볼래", "", null})
            assertFalse(no, SchoolBook.searchAsked(no));
    }

    @Test public void theFillTakesTheRequestAndAWayOfTalking() {
        String asked = SchoolBook.fillInput("세상의 모든 궁금증을 친절하게 알려 주는 선생님", "", "", "", "", true);
        assertTrue(asked, asked.contains("세상의 모든 궁금증") && asked.contains("다른 안"));
        String[] got = SchoolBook.parseFill("{\"name\":\"한궁금\",\"subject\":\"궁금증\",\"level\":\"누구나\",\"style\":\"신나게\",\"method\":\"ask\"}");
        assertEquals("ask", got[4]);
        assertEquals("an unknown way: none", "", SchoolBook.parseFill("{\"name\":\"a\",\"method\":\"zzz\"}")[4]);
        // Ways of talking beyond the lesson, each in the fill's list.
        assertTrue(SchoolBook.METHODS.size() >= 8);
        for (SchoolBook.Method m : SchoolBook.METHODS) if (!m.id().isEmpty()) assertTrue(m.id(), SchoolBook.FILL.contains(m.id() + ": "));
        // No question at the end of every answer unless the way of talking asks for one.
        SchoolBook.Teacher plain = new SchoolBook.Teacher("x", "김선생", "수학", "다정해요", "중2", "app", 0, "");
        String tutor = SchoolBook.tutor(plain);
        assertTrue(tutor, tutor.contains("매 답을 질문이나 퀴즈로 끝내지 마"));
        assertFalse(tutor, tutor.contains("설명이 끝나면 이해했는지 확인하는 짧은 질문이나 연습 문제를 하나 내"));
    }

    /**
     * 판서 from a lesson (준: "대화가 무제한으로 길어지면 가장 최신대화 판서가 아니라 그 대화 전체를 판서로 올려버리는 오류도"): the latest
     * real question and the teacher's answer to it, a thanks after it passed over; never the whole lesson.
     */
    @Test public void theBoardStartsFromTheLatestQuestionOnly() {
        SchoolBook.Teacher t = new SchoolBook.Teacher("x", "김선생", "중학 수학", "", "중2", "app", 0, "");
        java.util.List<SchoolBook.Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < 300; i++) { lines.add(new SchoolBook.Line("user", "옛 질문 " + i + "번은 뭐예요?", i, "")); lines.add(new SchoolBook.Line("teacher", "옛 설명 " + i, i, "")); }
        lines.add(new SchoolBook.Line("user", "일차방정식은 어떻게 풀어요?", 1000, ""));
        lines.add(new SchoolBook.Line("teacher", "양변에 같은 수를 더하거나 빼서 x만 남겨요.", 1001, ""));
        lines.add(new SchoolBook.Line("user", "고마워요!", 1002, ""));
        lines.add(new SchoolBook.Line("teacher", "천만에요 😊", 1003, ""));
        String ask = SchoolBook.boardAsk(t, lines);
        assertTrue(ask, ask.startsWith("[중학 수학] 일차방정식은 어떻게 풀어요?"));
        assertTrue(ask, ask.contains("양변에 같은 수를"));
        assertFalse("nothing older", ask.contains("옛 질문"));
        assertTrue("short whatever the lesson", ask.length() < 1200);
    }
}
