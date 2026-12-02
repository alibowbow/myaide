package dev.jun.gyeot.core;

/**
 * 마이튜브 대화의 페이지 (준: 스샷, "페이지에 저장해줘" → AI가 "페이지 저장 기능을 직접 실행할 수 없습니다", 메모장에 붙여넣는 법): the
 * typed words that ask 페이지 for something are done by the app itself (VideoChat.pageAsk: keep the last answer as it is, or make
 * a new HTML page), an answer that is a whole HTML page is kept as one (wholeHtml, aroundHtml), and the chat AI is told the app
 * saves pages so it never says it cannot. Run by tools/build.py.
 */
final class VideoPageRegression {
    private static int checked;
    private static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); checked++; }
    private static void same(Object want, Object got, String why) { check(java.util.Objects.equals(want, got), why + ": want <" + want + "> got <" + got + ">"); }

    public static void main(String[] args) {
        asks();
        html();
        prompt();
        System.out.println("Video page regression checks passed: " + checked);
    }

    private static void asks() {
        VideoChat.PageAsk KEEP = VideoChat.PageAsk.KEEP, MAKE = VideoChat.PageAsk.MAKE, NONE = VideoChat.PageAsk.NONE;
        Object[][] cases = {
            // 준's own words, after an answer that held the HTML as code.
            {"페이지에 저장해줘", true, KEEP}, {"페이지에 저장해 줘", true, KEEP}, {"이거 페이지에 넣어 줘", true, KEEP}, {"페이지에 보관해줘", true, KEEP},
            {"방금 답 페이지에 저장", true, KEEP},
            // Nothing to keep yet: a page of the video is made.
            {"페이지에 저장해줘", false, MAKE},
            // A page asked to be made.
            {"HTML로 만들어 줘", true, MAKE}, {"html 페이지로 만들어줘", true, MAKE}, {"웹페이지로 만들어 줘", true, MAKE}, {"페이지로 정리해서 저장해 줘", true, MAKE},
            {"HTML로 더 상세하게", true, MAKE}, {"요약해서 페이지에 저장해 줘", true, MAKE}, {"새 버전으로 페이지에 저장해 줘", true, MAKE},
            // Not 페이지 asked for.
            {"페이지에 저장하지 마", true, NONE}, {"페이지로 만들지 마", true, NONE}, {"3페이지 내용이 뭐야?", true, NONE}, {"웹 페이지 주소 알려줘", true, NONE},
            {"HTML 코드 만드는 법 설명해 줘", true, NONE}, {"이 영상 핵심이 뭐야?", true, NONE}, {"저장해줘", true, NONE}, {"", true, NONE},
        };
        for (Object[] c : cases) same(c[2], VideoChat.pageAsk((String) c[0], (Boolean) c[1]), "pageAsk(" + c[0] + ", " + c[1] + ")");
    }

    private static void html() {
        String doc = "<!doctype html>\n<html><head><title>앤트로픽 네 가지 변화</title></head><body><h1>변화</h1></body></html>";
        String answer = "상세 버전이에요.\n\n```html\n" + doc + "\n```\n\n인용할 때는 원문을 확인하세요.";
        same(doc, VideoChat.wholeHtml(answer), "a whole HTML page in a fenced answer");
        same("상세 버전이에요.\n\n인용할 때는 원문을 확인하세요.", VideoChat.aroundHtml(answer, doc), "the words around it, its fence gone");
        same("", VideoChat.wholeHtml("```html\n<div>조각</div>\n```"), "a fragment is not a page");
        same("", VideoChat.wholeHtml("<!doctype html><html><body>끊긴"), "a cut-off page is not kept as one");
        same("", VideoChat.wholeHtml("핵심은 세 가지예요."), "words alone");
        same(doc, VideoChat.html("```html\n" + doc + "\n```"), "html() still finds it");
    }

    private static void prompt() {
        check(VideoChat.CHAT.contains("saves it to 페이지 by itself"), "the chat AI knows the app saves pages");
        check(VideoChat.CHAT.contains("Never say you cannot save"), "and never says it cannot");
        check(VideoChat.CHAT.contains("text editor"), "nor sends the user to a text editor");
    }
}
