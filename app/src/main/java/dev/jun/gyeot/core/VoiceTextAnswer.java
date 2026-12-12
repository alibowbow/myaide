package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** 음성조작의 무음 질의응답. 전환은 완결된 명령만, HTML은 앱이 만든 태그만 허용한다. */
public final class VoiceTextAnswer {
    private VoiceTextAnswer() {}
    public enum Command { OPEN, CONTROL, VOICE, STOP, CANCEL, MODEL, QUESTION }

    private static final String CHANGE = "(?:바꿔|바꾸어|전환(?:해|시켜)?|변경(?:해)?|돌아가|돌아와|켜|열어|시작(?:해)?|해)(?:줘요?|주세요|줄래요?|줄래|주세요|달라고|라|요)?";
    private static final String PREFIX = "^(?:(?:들)?퍼레야?)?(?:이제부터|지금부터|앞으로는|앞으로|이제|다시|지금|그럼)?";
    private static final Pattern OPEN = Pattern.compile(PREFIX + "(?:(?:텍스트|글자|글)(?:로)?(?:답변|대답|응답)?모드(?:로|를)?(?:" + CHANGE + ")?|(?:텍스트|글자|글)로(?:만)?(?:답변해|대답해|답해|응답해)(?:줘요?|주세요|줄래요?|요)?)$");
    private static final Pattern CONTROL = Pattern.compile(PREFIX + "(?:(?:음성|폰)조작(?:모드)?(?:로|으로|를)?(?:" + CHANGE + ")?|텍스트(?:답변|대답|응답)?모드(?:를)?(?:끄기|꺼|꺼줘요?|꺼주세요|해제해줘요?|해제|나가기))$");
    private static final Pattern VOICE = Pattern.compile(PREFIX + "(?:음성대화|음성답변|음성비서)(?:모드)?(?:로|를)?(?:" + CHANGE + ")?$");
    private static final Pattern CANCEL = Pattern.compile("^(?:지금|이번)?(?:답변|대답|응답|생성|답변생성)(?:을|를)?(?:중지|취소|멈춰|그만)(?:해)?(?:줘요?|주세요|요)?$");
    private static final Pattern STOP = Pattern.compile("^(?:그만|그만해|끝내|종료|음성조작종료|음성조작꺼|마이크꺼|텍스트답변종료|대화종료|답변창닫아)(?:해)?(?:줘요?|주세요|요)?$");
    private static final Pattern MODEL = Pattern.compile("^(?:(?:텍스트)?답변|에이아이|ai|llm)?모델(?:선택|변경)?(?:메뉴|목록|설정|창)?(?:을|를)?(?:열어|띄워|보여|바꿔|선택해|변경해)(?:줘요?|주세요|줄래요?|요)?$");

    public static Command command(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 160) return Command.QUESTION;
        String s = raw.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+", "").replaceAll("[.!?,。！？~…]+$", "");
        if (OPEN.matcher(s).matches()) return Command.OPEN;
        if (CONTROL.matcher(s).matches()) return Command.CONTROL;
        if (VOICE.matcher(s).matches()) return Command.VOICE;
        if (CANCEL.matcher(s).matches()) return Command.CANCEL;
        if (STOP.matcher(s).matches()) return Command.STOP;
        if (MODEL.matcher(s).matches()) return Command.MODEL;
        return Command.QUESTION;
    }

    public static final String INSTRUCTIONS =
        "사용자가 음성으로 질문하고 휴대폰의 큰 팝업에서 글로 읽습니다. 요청한 언어가 없으면 자연스러운 한국어로 답하세요. " +
        "결론부터 쓰고, 필요할 때만 짧은 제목(##), 핵심 강조(**강조**), 목록, 인용, 마크다운 비교표, 코드 블록을 쓰세요. " +
        "한 화면에서 읽기 편하게 문단을 짧게 하고 비교표는 가능하면 2~3열로 구성하세요. 단순한 질문은 짧게 답하세요. " +
        "앱이 마크다운을 HTML로 변환하므로 HTML 문서, 스타일, 스크립트, 이미지 태그를 출력하지 마세요. " +
        "휴대폰 조작, 메시지 전송, 웹 검색, 일정 등록 등의 도구는 없으며 실행했다고 말하지 마세요. " +
        "실시간 정보는 확인할 수 없으면 그 점을 분명히 밝히세요. 이전 문답은 후속 질문을 해석하는 참고 자료입니다.";

    public static String input(String words, String previousQuestion, String previousAnswer) {
        String q = words == null ? "" : words.strip();
        if (previousQuestion == null || previousQuestion.isBlank() || previousAnswer == null || previousAnswer.isBlank()) return q;
        return "[직전 질문]\n" + limit(previousQuestion, 1500) + "\n[직전 답변]\n" + limit(previousAnswer, 6500) + "\n\n[현재 질문]\n" + q;
    }
    private static String limit(String s, int n) {
        if (s.length() <= n) return s;
        if (n > 0 && Character.isHighSurrogate(s.charAt(n - 1))) n--;
        return s.substring(0, n) + "…";
    }

    private static final String CSS = """
        *{box-sizing:border-box}html,body{margin:0;padding:0;background:transparent}
        body{font-family:system-ui,sans-serif;color:var(--text);font-size:16px;line-height:1.72;word-break:keep-all;overflow-wrap:anywhere;padding:5px 5px 28px}
        h2,h3{font-weight:750;letter-spacing:-.025em;line-height:1.4;margin:22px 0 9px}h2{font-size:20px}h3{font-size:17px}
        h2:first-child,h3:first-child{margin-top:5px}p{margin:0 0 12px}strong{font-weight:750;color:var(--accent)}
        ul,ol{margin:6px 0 15px;padding-left:23px}li{padding-left:3px;margin:5px 0}li::marker{color:var(--accent);font-weight:700}
        blockquote{margin:12px 0;padding:12px 14px;background:var(--fill);border-radius:4px 14px 14px 4px;border-left:4px solid var(--accent)}
        .grid{max-width:100%;overflow-x:auto;margin:14px 0 18px;border:1px solid var(--line);border-radius:13px}
        table{width:100%;border-collapse:collapse;font-size:14px;text-align:left;line-height:1.52}th,td{padding:11px 12px;vertical-align:top;min-width:76px}
        th{color:var(--accent);background:var(--fill);font-weight:700}tr+tr td,tbody tr:first-child td{border-top:1px solid var(--line)}
        th+th,td+td{border-left:1px solid var(--line)}td:first-child{font-weight:600}tbody tr:nth-child(even){background:var(--soft)}
        code,pre{font-family:monospace;font-size:14px;word-break:normal}code{background:var(--fill);border-radius:5px;padding:2px 4px}
        pre{padding:13px;border:1px solid var(--line);background:var(--fill);border-radius:12px;overflow-x:auto;white-space:pre;line-height:1.6}
        pre code{padding:0;background:none}hr{border:0;border-top:1px solid var(--line);margin:20px 0}
        """;
    private static final Pattern SEPARATOR = Pattern.compile(":?-{3,}:?");
    private static final Pattern ORDERED = Pattern.compile("^[0-9]{1,4}[.)]\\s+.*");

    /** CSS와 태그는 고정되어 있고, 모델이 쓴 모든 내용은 텍스트 노드로만 들어간다. */
    public static String html(String answer, boolean dark) {
        String palette = dark
            ? "--text:#f2eee8;--accent:#ffb59a;--fill:#363330;--line:#514d49;--soft:#ffffff06;color-scheme:dark"
            : "--text:#252421;--accent:#a44325;--fill:#f6eee9;--line:#ded8d3;--soft:#32200f05;color-scheme:light";
        StringBuilder out = new StringBuilder(4096);
        out.append("<!doctype html><html lang=\"ko\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            .append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'\">")
            .append("<style>:root{").append(palette).append('}').append(CSS).append("</style></head><body>");
        String value = answer == null ? "" : limit(answer, 160000);
        String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String list = "";
        boolean code = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (code) {
                if (line.startsWith("```")) { out.append("</code></pre>"); code = false; }
                else out.append(escape(lines[i])).append('\n');
                continue;
            }
            boolean bullet = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ");
            boolean number = ORDERED.matcher(line).matches();
            String kind = bullet ? "ul" : number ? "ol" : "";
            if (!list.equals(kind)) {
                if (!list.isEmpty()) out.append("</").append(list).append('>');
                if (!kind.isEmpty()) out.append('<').append(kind).append('>');
                list = kind;
            }
            if (line.isBlank()) continue;
            if (!kind.isEmpty()) {
                String item = bullet ? line.substring(2) : line.replaceFirst("^[0-9]{1,4}[.)]\\s+", "");
                out.append("<li>").append(inline(item)).append("</li>"); continue;
            }
            if (line.startsWith("```")) { out.append("<pre><code>"); code = true; continue; }
            if (line.contains("|") && i + 1 < lines.length && separator(lines[i + 1])) {
                String[] header = cells(line);
                if (header.length >= 2 && header.length <= 16 && header.length == cells(lines[i + 1]).length) {
                    out.append("<div class=\"grid\"><table><thead>"); row(out, header, true);
                    out.append("</thead><tbody>"); i++;
                    while (i + 1 < lines.length && lines[i + 1].contains("|")) {
                        String[] next = cells(lines[i + 1]); if (next.length != header.length) break;
                        row(out, next, false); i++;
                    }
                    out.append("</tbody></table></div>"); continue;
                }
            }
            if (line.equals("---") || line.equals("***")) { out.append("<hr>"); continue; }
            if (line.startsWith("### ") || line.startsWith("#### ")) {
                out.append("<h3>").append(inline(line.substring(line.indexOf(' ') + 1))).append("</h3>");
            } else if (line.startsWith("## ") || line.startsWith("# ")) {
                out.append("<h2>").append(inline(line.substring(line.indexOf(' ') + 1))).append("</h2>");
            } else if (line.startsWith("> ")) {
                out.append("<blockquote>").append(inline(line.substring(2))).append("</blockquote>");
            } else out.append("<p>").append(inline(line)).append("</p>");
        }
        if (!list.isEmpty()) out.append("</").append(list).append('>');
        if (code) out.append("</code></pre>");
        return out.append("</body></html>").toString();
    }
    private static String[] cells(String source) {
        String line = source.strip();
        if (line.startsWith("|")) line = line.substring(1);
        if (line.endsWith("|")) line = line.substring(0, line.length() - 1);
        return line.split("\\|", -1);
    }
    private static boolean separator(String line) {
        if (!line.contains("|")) return false;
        String[] parts = cells(line);
        if (parts.length < 2 || parts.length > 16) return false;
        for (String part : parts) if (!SEPARATOR.matcher(part.strip()).matches()) return false;
        return true;
    }
    private static void row(StringBuilder out, String[] values, boolean heading) {
        String tag = heading ? "th" : "td";
        out.append("<tr>");
        for (String cell : values) out.append('<').append(tag).append('>').append(inline(cell.strip())).append("</").append(tag).append('>');
        out.append("</tr>");
    }
    private static String inline(String s) {
        StringBuilder out = new StringBuilder(s.length() + 16);
        int start = 0, i = 0;
        while (i < s.length()) {
            String mark = s.startsWith("**", i) ? "**" : s.charAt(i) == '`' ? "`" : "";
            if (mark.isEmpty()) { i++; continue; }
            int end = s.indexOf(mark, i + mark.length());
            if (end < 0) { i += mark.length(); continue; }
            String tag = mark.length() == 1 ? "code" : "strong";
            out.append(escape(s.substring(start, i))).append('<').append(tag).append('>')
                .append(escape(s.substring(i + mark.length(), end))).append("</").append(tag).append('>');
            start = i = end + mark.length();
        }
        return out.append(escape(s.substring(start))).toString();
    }
    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
