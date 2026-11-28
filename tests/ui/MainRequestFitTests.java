package dev.jun.gyeot;

import dev.jun.gyeot.core.MainRequest;
import dev.jun.gyeot.core.WorkBook;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Every AI connection answers the main chat (준: "메인 대화의 Antigravity 연결에서는 쓸 수 없어요: 사용량 집계", "그딴 쓸데없는 제약은
 * 없애줘"): the main chat's own request (the usage report, search, page reading, a thinking summary) goes to each, with what
 * that one cannot carry left out, never refused for it. Only a photo or PDF the user attached that it cannot read is said.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=android.app.Application.class)
public class MainRequestFitTests {
    private static final String[] ENGINES = {WorkBook.CHATGPT, WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.GROK, WorkBook.NIM, WorkBook.ANTIGRAVITY, WorkBook.GROQ};

    @Test public void everyConnectionAnswersTheMainChat() {
        MainRequest asked = MainRequest.of("rules", "항모 해부 쇼츠 업로드 해줘").onUsage(u -> {}).thinkingSummary(t -> {}).tools(true, true);
        for (String engine : ENGINES) {
            MainRequest sent = asked.fitting(engine);
            assertTrue(engine + ": nothing it cannot carry is left in", sent.unsupported(engine).isEmpty());
            assertEquals(engine, asked.input(), sent.input());
            assertEquals(engine, asked.instructions(), sent.instructions());
        }
        // What a connection can carry stays: the usage report on Gemini, search too.
        MainRequest gemini = asked.fitting(WorkBook.GEMINI);
        assertTrue(gemini.countsUsage()); assertTrue(gemini.search());
        assertFalse("Antigravity: answered without the usage report", asked.fitting(WorkBook.ANTIGRAVITY).countsUsage());
    }

    @Test public void onlyAnAttachedFileItCannotReadIsSaid() {
        MainRequest photo = MainRequest.of("rules", "이 사진 봐 줘").files(List.of(new MainRequest.Attachment("a.png", "image/png", "aGk=")));
        assertSame(photo, photo.fitting(WorkBook.CLAUDE));
        try { photo.fitting(WorkBook.ANTIGRAVITY); fail("a photo it cannot read is said, not dropped"); }
        catch (IllegalArgumentException said) { assertTrue(said.getMessage(), said.getMessage().contains("다른")); }
    }
}
