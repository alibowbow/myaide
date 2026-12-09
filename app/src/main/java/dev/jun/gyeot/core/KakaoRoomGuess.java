package dev.jun.gyeot.core;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The room's title when KakaoTalk gives its header no id this app knows (준의 톡 사용 기록, 0.4.789~0.4.803: every
 * read said "방 이름 없음", so '최근 20개' stopped at the visible bubbles and '기간 본문 검색' never started).
 * The title is the first text with a letter above the transcript and over it, not a number (the unread badge beside
 * the back arrow, the member count) or a toolbar word. Only an identity for one read; it never addresses a message.
 */
public final class KakaoRoomGuess {
    private KakaoRoomGuess() {}
    /** A text outside any list, with its bounds on screen. */
    public record Text(String text, int left, int top, int right, int bottom) {}
    private static final Set<String> TOOLBAR = Set.of("뒤로", "뒤로가기", "검색", "메뉴", "더보기", "채팅", "친구", "오픈채팅", "쇼핑",
        "더보기메뉴", "설정", "알림", "통화", "전화", "보이스톡", "페이스톡", "공지", "닫기", "back", "search", "menu", "more",
        "채팅목록", "채팅방목록", "대화목록", "전체대화", "전체채팅", "카카오톡", "kakaotalk", "chats", "chatlist");

    /** The first title-like text in the band above the transcript; "" when there is none. */
    public static String pick(List<Text> texts, int listLeft, int listTop, int listRight) {
        return texts.stream()
            .filter(t -> t.bottom() <= listTop + 8 && t.right() > listLeft && t.left() < listRight && t.bottom() > t.top())
            .filter(t -> title(t.text()))
            .sorted(Comparator.comparingInt((Text t) -> t.top() / 12).thenComparingInt(Text::left))
            .map(t -> KakaoDeskCore.clean(t.text(), 64))
            .findFirst().orElse("");
    }
    public static boolean title(String raw) {
        if (raw == null) return false;
        String s = raw.strip();
        if (s.isEmpty() || s.length() > 80 || !s.codePoints().anyMatch(Character::isLetter)) return false;
        String word = s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if (TOOLBAR.contains(word)) return false;
        // "4명", "+99", "999+": counts beside the title, not the title.
        return !word.matches("[+]?[0-9,]+[+]?(?:명|개|건)?");
    }
    /** A view id's short name for the use log: KakaoTalk's own structure, never text the user or a friend wrote. */
    public static String idName(String id) {
        if (id == null) return "";
        String name = id.substring(id.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        return name.matches("[a-z0-9_]{1,40}") ? name : "";
    }
}
