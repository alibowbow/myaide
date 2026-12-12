package dev.jun.gyeot.core;

import static dev.jun.gyeot.core.VoiceTextAnswer.Command.*;

/** 마이크나 외부 모델 호출 없이 음성 전환과 화면 렌더링 규칙을 검증한다. */
public final class VoiceTextAnswerTests {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static void command(String words, VoiceTextAnswer.Command expected) {
        VoiceTextAnswer.Command actual = VoiceTextAnswer.command(words);
        check(actual == expected, words + " : " + actual + " != " + expected);
    }
    public static void main(String[] args) {
        command("텍스트 답변 모드로 바꿔줘", OPEN);
        command("텍스트 답변 모드로 바꿔 달라고", OPEN);
        command("퍼레야 이제 텍스트 답변 모드로 전환해 줘.", OPEN);
        command("텍스트로만 대답해 주세요", OPEN);
        command("글로 답해 줘", OPEN);
        command("텍스트 모드 켜 줘", OPEN);
        command("다시 음성조작 모드로 돌아가 줘", CONTROL);
        command("음성 조작으로 바꿔 줘", CONTROL);
        command("텍스트 답변 모드 꺼줘", CONTROL);
        command("음성 대화 모드로 바꿔줘", VOICE);
        command("답변 중지", CANCEL);
        command("이번 답변을 취소해 주세요", CANCEL);
        command("모델 선택 메뉴 열어줘", MODEL);
        command("텍스트 답변 모델 변경해 줘", MODEL);
        command("그만", STOP);
        command("마이크 꺼줘", STOP);
        command("답변창 닫아 줘", STOP);
        command(null, QUESTION);
        command("", QUESTION);
        command("텍스트 답변 모드가 뭐야?", QUESTION);
        command("텍스트 답변 모드로 바꾸지 마", QUESTION);
        command("텍스트 답변 모드로 바꿔줘라는 문장을 번역해 줘", QUESTION);
        command("음성 대화 모드와 텍스트 답변 모드 차이가 뭐야", QUESTION);
        command("전화 걸어줘", QUESTION);
        command("메시지 보내줘", QUESTION);
        command("브라우저에서 새 탭 열어줘", QUESTION);
        command("그만이라는 말의 뜻을 알려줘", QUESTION);
        command("모델 선택 방법을 설명해줘", QUESTION);

        String answer = "## 핵심 정리\n**첫 번째** 내용과 `예시`\n\n- 항목 하나\n- 항목 둘\n\n1. 순서 하나\n2. 순서 둘\n\n> 참고 자료\n\n| 구분 | 결과 |\n|:---|---:|\n| A | 10 |\n| B | 20 |\n\n```java\nif (a < b) return;\n```";
        String page = VoiceTextAnswer.html(answer, false);
        check(page.contains("<h2>핵심 정리</h2>"), "제목");
        check(page.contains("<strong>첫 번째</strong>"), "강조");
        check(page.contains("<code>예시</code>"), "인라인 코드");
        check(page.contains("<ul><li>항목 하나</li><li>항목 둘</li></ul>"), "목록");
        check(page.contains("<ol><li>순서 하나</li><li>순서 둘</li></ol>"), "순서 목록");
        check(page.contains("<blockquote>참고 자료</blockquote>"), "인용");
        check(page.contains("<table><thead><tr><th>구분</th><th>결과</th></tr></thead>"), "표 제목");
        check(page.contains("<td>B</td><td>20</td>"), "표 내용");
        check(page.contains("if (a &lt; b) return;"), "코드 특수문자 처리");
        check(page.contains("default-src 'none'"), "외부 리소스 차단");
        check(page.contains("color-scheme:light"), "밝은 테마");
        check(VoiceTextAnswer.html(answer, true).contains("color-scheme:dark"), "어두운 테마");

        String unsafe = "## <script>alert(1)</script>\n<img src=x onerror=alert(1)>\n**</strong><iframe src='https://example.org'>**\n| A | B |\n|---|---|\n| <svg onload=alert(1)> | & |\n```html\n</code></pre><script>bad()</script>";
        String escaped = VoiceTextAnswer.html(unsafe, false);
        check(!escaped.contains("<script"), "스크립트 실행 방지");
        check(!escaped.contains("<img"), "외부 이미지 실행 방지");
        check(!escaped.contains("<iframe"), "프레임 삽입 방지");
        check(!escaped.contains("<svg"), "표 안의 태그 삽입 방지");
        check(escaped.contains("&lt;script&gt;"), "원문을 일반 글로 표시");
        check(escaped.contains("&amp;"), "앰퍼샌드 처리");
        check(escaped.endsWith("</code></pre></body></html>"), "닫히지 않은 코드 블록 복구");
        check(VoiceTextAnswer.html(null, true).endsWith("</body></html>"), "빈 응답");
        check(VoiceTextAnswer.html("a".repeat(180000), false).length() < 170000, "과도한 출력 제한");
        check(VoiceTextAnswer.html("A | B\n---|---\n하나 | 둘", false).contains("<td>둘</td>"), "바깥 구분자 없는 표");
        check(!VoiceTextAnswer.html("가 | 나\n일반 문장", false).contains("<table>"), "표 오인식 방지");

        check(VoiceTextAnswer.input("  첫 질문  ", "", "").equals("첫 질문"), "최초 질문");
        String continued = VoiceTextAnswer.input("그럼 두 번째는?", "두 가지 알려줘", "하나와 둘");
        check(continued.contains("[직전 질문]\n두 가지 알려줘"), "직전 질문 유지");
        check(continued.contains("[직전 답변]\n하나와 둘"), "직전 답변 유지");
        check(continued.endsWith("[현재 질문]\n그럼 두 번째는?"), "현재 질문 분리");
        check(VoiceTextAnswer.input("새 질문", null, null).equals("새 질문"), "모델 변경 시 문맥 초기화");
        String bounded = VoiceTextAnswer.input("다음", "가".repeat(3000), "나".repeat(12000));
        check(bounded.length() < 8200 && bounded.endsWith("다음"), "후속 질문 문맥 길이 제한");
        System.out.println("VoiceTextAnswerTests OK");
    }
}
