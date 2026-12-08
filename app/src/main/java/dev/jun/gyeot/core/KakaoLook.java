package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * 톡 폰유즈 told to look at a picture (준: "이미지 분석은 여전히 안돼", "휴대폰 화면보기로 해도되고"): the phone-use AI reads the
 * screen's words only, so "이 사진 분석해 줘" ended in "AI가 못 했다고 답함". Such a request is answered from a picture of the
 * KakaoTalk screen by an AI that sees, with his words as the question. A request that also sends, reacts, saves, shares or deletes
 * is still a phone job.
 */
public final class KakaoLook {
    private KakaoLook() {}
    private static final Pattern PICTURE = Pattern.compile("(?i)사진|이미지|그림|짤|스샷|스크린\\s*샷|캡[처쳐]|화면|표|차트|영수증|문서|photo|image|picture|screenshot");
    private static final Pattern LOOK = Pattern.compile("(?i)분석|봐\\s*줘|봐줘|봐\\s*봐|보고|읽어|읽기|설명|해석|번역|요약|알려|뭐|무슨|무엇|어떤|어때|누구|어디|몇|확인|맞아|맞는지|판독|글자|내용|정리|살펴|analy[sz]e|describe|what|read");
    private static final Pattern PHOTO = Pattern.compile("(?i)사진|이미지|그림|짤|스샷|스크린\\s*샷|캡[처쳐]|photo|image|picture|screenshot");
    private static final Pattern ACT = Pattern.compile("보내|전송|답장|회신|공감|좋아요|하트|반응|저장|다운|공유|전달|삭제|지워|지우|신고|초대|나가|올려|업로드|프로필|입력|써\\s*줘|적어|send|reply|share|save|delete");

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
