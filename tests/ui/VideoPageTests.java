package dev.jun.gyeot;

import android.content.Context;
import org.robolectric.RuntimeEnvironment;
import dev.jun.gyeot.core.MyTube;
import dev.jun.gyeot.core.PageBook;
import dev.jun.gyeot.core.VideoChat;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * 마이튜브 대화 → "페이지에 저장해줘" (준의 스샷: AI가 "페이지 저장 기능을 직접 실행할 수 없습니다"라며 메모장에 붙여넣는 법을 알려 줬다).
 * The app keeps the last answer itself (VideoAskPanel.keepAnswer): an HTML document in it as that HTML page in 페이지 › 마이튜브,
 * a plain answer as Markdown, an answer already kept is said to be there and not kept twice.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
public class VideoPageTests {
    static final MyTube.Video VIDEO = new MyTube.Video("abcdefghijk", "앤트로픽을 둘러싼 네 가지 변화", "채널", "", "", "", "");

    @Test public void keepsTheHtmlInTheLastAnswerAsAPage() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        String doc = "<!doctype html>\n<html><head><title>네 가지 변화 · 상세</title></head><body><h1>변화</h1></body></html>";
        VideoChat.Turn answer = VideoChat.Turn.model("상세 버전이에요.\n\n```html\n" + doc + "\n```\n\n인용할 때는 원문을 확인하세요.", "Claude", false);
        String said = VideoAskPanel.keepAnswer(app, VIDEO, answer);
        String id = VideoChat.pageId(said);
        assertFalse("the answer carries the page: " + said, id.isEmpty());
        PageBook.Page page = PageStore.book(app).page(id);
        assertNotNull(page);
        assertEquals(PageBook.HTML, page.format());
        assertEquals("마이튜브", page.category());
        assertEquals("네 가지 변화 · 상세", page.title());
        assertTrue(said, said.contains("페이지로 저장했어요"));
        assertFalse("never the old refusal", said.contains("할 수 없"));

        // Asked again on the answer that says it was kept: it is there, not a second page.
        int pages = PageStore.book(app).pages().size();
        String again = VideoAskPanel.keepAnswer(app, VIDEO, VideoChat.Turn.model(said, "", false));
        assertTrue(again, again.contains("이미"));
        assertEquals(pages, PageStore.book(app).pages().size());
    }

    @Test public void keepsAPlainAnswerAsMarkdown() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        String said = VideoAskPanel.keepAnswer(app, VIDEO, VideoChat.Turn.model("## 핵심\n\n- 03:12 첫 번째 변화\n- 07:40 두 번째 변화", "Claude", false));
        PageBook.Page page = PageStore.book(app).page(VideoChat.pageId(said));
        assertNotNull(said, page);
        assertEquals(PageBook.MARKDOWN, page.format());
        assertEquals("마이튜브", page.category());
    }
}
