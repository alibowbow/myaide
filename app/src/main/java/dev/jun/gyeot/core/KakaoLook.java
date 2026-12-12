package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/** Routes requests for the currently visible Kakao conversation. */
public final class KakaoLook {
    private KakaoLook() {}
    private static final Pattern PICTURE = Pattern.compile("(?i)사진|이미지|그림|짤|스샷|스크린\\s*샷|캡[처쳐]|화면|표|차트|영수증|문서|photo|image|picture|screenshot");
    private static final Pattern LOOK = Pattern.compile("(?i)분석|봐\\s*줘|봐줘|봐\\s*봐|보고|읽어|읽기|설명|해석|번역|요약|알려|뭐|무슨|무엇|어떤|어때|누구|어디|몇|확인|맞아|맞는지|판독|글자|내용|정리|살펴|analy[sz]e|describe|what|read");
    private static final Pattern PHOTO = Pattern.compile("(?i)사진|이미지|그림|짤|스샷|스크린\\s*샷|캡[처쳐]|photo|image|picture|screenshot");
    private static final Pattern ACT = Pattern.compile("보내|전송|답장|회신|공감|좋아요|하트|반응|저장|다운|공유|전달|삭제|지워|지우|신고|초대|나가|올려|업로드|프로필|입력|써\\s*줘|적어|send|reply|share|save|delete");

    public enum Task { READ, DRAFT, REPLY, CONTROL }
    private static final Pattern DRAFT = Pattern.compile("(?i)초안|답장\\s*(?:추천|예시|문구|작성해|써\\s*줘)|뭐라고\\s*(?:답|보내)|어떻게\\s*(?:답|대답)|(?:보내|전송하)지\\s*(?:마|말)|\\bdraft\\b");
    private static final Pattern REPLY = Pattern.compile("(?i)답장|회신|대답|답변|답글|답\\s*해|\\brepl(?:y|ies)\\b|\\brespond\\b");
    private static final Pattern ANSWER_HERE = Pattern.compile("(?:대답|답변|답글|답)(?:을|를)?\\s*(?:해\\s*줘|해\\s*주|남겨\\s*줘|달아\\s*줘)");
    private static final Pattern SEND = Pattern.compile("(?i)보내|전송|\\bsend\\b");
    private static final Pattern QUOTED_BODY = Pattern.compile("[”’\"']\\s*(?:이?라고|하고|라는\\s*(?:내용|문구)으로)");
    private static final Pattern CONTEXT = Pattern.compile("(?i)이거|어때|어떻게\\s*보|얼마|모델명|마지막\\s*(?:질문|메시지|대화)|가격|사양|요약|설명|분석|번역|뭐야|뭐래|[?？]\\s*$");

    /** Read and compose from the visible conversation. Explicit message bodies and ordinary controls use the phone executor. */
    public static Task task(String goal, String literal) {
        if (goal == null || goal.isBlank() || literal != null && !literal.isBlank()) return Task.CONTROL;
        String g = goal.strip();
        boolean draft = DRAFT.matcher(g).find();
        if (draft && (!SEND.matcher(g).find() || !AutomationGate.phoneMessageRequested(g)
                || g.matches("(?is).*(?:초안\\s*만|뭐라고|어떻게|보내지|전송하지|draft only).*"))) return Task.DRAFT;
        if (QUOTED_BODY.matcher(g).find()) return Task.CONTROL;
        if ((REPLY.matcher(g).find() && AutomationGate.phoneMessageRequested(g)) || ANSWER_HERE.matcher(g).find())
            return Task.REPLY;
        if (asks(g) || (!ACT.matcher(g).find() && !AutomationGate.asksForAction(g) && CONTEXT.matcher(g).find())) return Task.READ;
        return Task.CONTROL;
    }

    public static boolean replyPrompt(String result) {
        if (result==null || !result.matches("(?is).*(?:답장|보내|전송|회신|send|reply).*")) return false;
        return result.matches("(?is).*(?:말씀해|말해\\s*주|보낼까요|답장할까요|보내도\\s*될까|shall i send|confirm).*");
    }

    /** True when the request asks what a picture or the screen shows, and asks for nothing to be done in the chat. */
    public static boolean asks(String goal) {
        if (goal == null) return false;
        String g = goal.strip();
        if (g.isEmpty()) return false;
        return PICTURE.matcher(g).find() && LOOK.matcher(g).find() && !ACT.matcher(g).find();
    }

    /** True when the request names a picture at all: a phone job about one that failed may still be answered by looking. */
    public static boolean mentions(String goal) {
        return goal != null && PHOTO.matcher(goal).find();
    }
}
