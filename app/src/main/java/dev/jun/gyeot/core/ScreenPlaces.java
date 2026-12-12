package dev.jun.gyeot.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A place of this app's screen in front named by the owner's words: "추천 보여줘", "추천 탭 보여 줘", "히트맵으로 가 줘", "메타
 * 레이더에서 환승 열어 줘" over 메타 레이더 (2026-12-08 18:33: "추천 보여줘" and "추천 탭 보여줘" over it went to a phone job,
 * which never presses this app's own screens, and was said back as an instruction to a model). The screen does it itself
 * (FrontAgent.places); words that are not an order to show or open a place it has are not its. Plain Java
 * (tools/VoiceControlRegression).
 */
public final class ScreenPlaces {
    private ScreenPlaces() {}

    /** An order to show, open or go to something: 보여·열어·켜·띄워·가·들어가·눌러·바꿔 with 줘, 주세요, 줄래, 봐 … at its end. */
    // A place whose name ends in 점검·검사·확인 ("보안 설정 점검해 줘", 2026-12-09 02:37 over 휴대폰 보안) is ordered by its 해: the
    // name stays whole before it.
    private static final Pattern ORDER = Pattern.compile("\\s*(?:(?:으로|로)\\s*)?(?:좀\\s*)?(?:보여|열어|켜|띄워|가|들어가|눌러|바꿔|넘어가|이동해|옮겨|(?<=점검|검사|확인)\\s*(?:해|하자|해봐|해볼래))\\s*(?:줘|주세요|줄래|주라|봐|볼래|요|죠)?\\s*[.!?~]*$");
    /** Words around a place's name that are not its name: the screen's own name, 탭·화면·페이지·메뉴, 에서, 좀. */
    private static final Pattern AROUND = Pattern.compile("(?:\\s*(?:탭|화면|페이지|메뉴|창)\\s*)+$");

    /**
     * The place of names the words order shown ("" none): the words less their order at the end, less 탭·화면 …, less the
     * screen's own name with 에서 at the start, are one name exactly (spaces and case aside).
     */
    public static String named(String words, String screen, List<String> names) {
        if (words == null || names == null || names.isEmpty()) return "";
        String w = words.strip();
        java.util.regex.Matcher order = ORDER.matcher(w);
        if (!order.find() || order.start() == 0) return "";
        String rest = w.substring(0, order.start()).strip();
        rest = AROUND.matcher(rest).replaceAll("").strip();
        if (screen != null && !screen.isBlank()) {
            String s = squash(screen), r = squash(rest);
            for (String lead : new String[]{s + "에서", s + "의", s}) if (r.startsWith(lead) && r.length() > lead.length()) { rest = cut(rest, lead.length()); break; }
            rest = AROUND.matcher(rest.strip()).replaceAll("").strip();
        }
        rest = rest.replaceFirst("^(?:좀|그|저|이)\\s+", "");
        String r = squash(rest);
        if (r.isEmpty()) return "";
        for (String name : names) if (squash(name).equals(r)) return name;
        return "";
    }
    /** The words with the first n letters of their squashed form taken off (spaces kept where they were after it). */
    private static String cut(String words, int n) {
        int seen = 0, i = 0;
        while (i < words.length() && seen < n) { if (!Character.isWhitespace(words.charAt(i))) seen++; i++; }
        return words.substring(i);
    }
    static String squash(String s) { return s == null ? "" : s.replaceAll("[\\s·.,!?~]", "").toLowerCase(Locale.ROOT); }
}
