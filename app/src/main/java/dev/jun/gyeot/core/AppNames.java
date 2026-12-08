package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An app's name as a speech recognizer wrote it, matched to the apps installed by how it sounds (준's phone, 음성조작 모드:
 * "룰리앱 들어가줘" for 루리웹 took 15 s of a model's thinking and ended "'룰리' 앱은 이 휴대폰에서 못 찾았어요"; said again as
 * "루리웹" it opened). Hangul syllables are split into their sounds and compared by edit distance, sounds a recognizer swaps
 * (ㅐ/ㅔ, ㄱ/ㅋ, ㄴ/ㄹ, a doubled ㄹ) costing half; a trailing 앱·어플·웹 may be a word said after the name or its own end. Only
 * one label clearly nearer than every other is a match: two alike (카카오톡, 카카오맵 for "카카오") are none, the model's to
 * settle. Plain Java (tools/VoiceControlRegression).
 */
public final class AppNames {
    private AppNames() {}

    private static final String CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    private static final String JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    private static final String[] JONG = {"", "ㄱ", "ㄲ", "ㄱㅅ", "ㄴ", "ㄴㅈ", "ㄴㅎ", "ㄷ", "ㄹ", "ㄹㄱ", "ㄹㅁ", "ㄹㅂ", "ㄹㅅ", "ㄹㅌ", "ㄹㅍ", "ㄹㅎ", "ㅁ", "ㅂ", "ㅂㅅ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"};
    /** Sounds heard as one another: half the cost of any other swap. */
    private static final String[] NEAR = {"ㅐㅔㅙㅚㅞㅒㅖ", "ㅓㅗ", "ㅜㅡ", "ㅕㅛ", "ㅟㅣㅢ", "ㅘㅏ", "ㅝㅓ", "ㄱㅋㄲ", "ㄷㅌㄸ", "ㅂㅍㅃ", "ㅈㅊㅉ", "ㅅㅆ", "ㄴㄹ", "ㅁㅂ"};
    /** Whole names this near are one; a name said short (a label's beginning) must be nearer still; and clearer than the next by this. */
    public static final double WHOLE = 0.18, PREFIX = 0.12, CLEAR = 0.08;

    /** A name as compared: lower case, no spaces or marks. */
    public static String key(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}·]", ""); }
    /** Hangul syllables as their sounds (the silent first ㅇ left out), other letters as they are. */
    public static String jamo(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : key(s).toCharArray()) {
            if (c < '가' || c > '힣') { b.append(c); continue; }
            int i = c - '가', cho = i / 588, jung = i % 588 / 28, jong = i % 28;
            if (CHO.charAt(cho) != 'ㅇ') b.append(CHO.charAt(cho));
            b.append(JUNG.charAt(jung)).append(JONG[jong]);
        }
        return b.toString();
    }
    private static double swap(char a, char b) {
        if (a == b) return 0;
        for (String n : NEAR) if (n.indexOf(a) >= 0 && n.indexOf(b) >= 0) return 0.5;
        return 1;
    }
    /** A sound left out or put in; one beside its own double (룰리 / 루리) costs half. */
    private static double gap(String s, int i) { char c = s.charAt(i); return i > 0 && s.charAt(i - 1) == c || i + 1 < s.length() && s.charAt(i + 1) == c ? 0.5 : 1; }
    /** The edit distance between two names' sounds. */
    public static double distance(String x, String y) {
        String a = jamo(x), b = jamo(y);
        double[][] d = new double[a.length() + 1][b.length() + 1];
        for (int i = 1; i <= a.length(); i++) d[i][0] = d[i - 1][0] + gap(a, i - 1);
        for (int j = 1; j <= b.length(); j++) d[0][j] = d[0][j - 1] + gap(b, j - 1);
        for (int i = 1; i <= a.length(); i++) for (int j = 1; j <= b.length(); j++)
            d[i][j] = Math.min(d[i - 1][j - 1] + swap(a.charAt(i - 1), b.charAt(j - 1)), Math.min(d[i - 1][j] + gap(a, i - 1), d[i][j - 1] + gap(b, j - 1)));
        return d[a.length()][b.length()];
    }
    /** How far apart two names sound: 0 the same … 1 nothing alike. */
    public static double far(String x, String y) { int n = Math.max(jamo(x).length(), jamo(y).length()); return n == 0 ? 1 : distance(x, y) / n; }

    /** The name as said and without a trailing 앱·어플·웹 (a word after the name, or the name's own end: 루리웹). */
    private static List<String> forms(String spoken) {
        String want = key(spoken);
        List<String> forms = new ArrayList<>(List.of(want));
        String bare = want.replaceAll("(앱|어플|웹)$", ""); if (!bare.equals(want)) forms.add(bare);
        return forms;
    }
    /**
     * The one label that sounds like the spoken name, clearly nearer than any other; null for none, or for two as near. Whole
     * names first, then a label's beginning (a name said short); a name of one syllable or under four sounds is never guessed.
     */
    public static String closest(String spoken, Collection<String> labels) {
        List<String> forms = forms(spoken);
        forms.removeIf(f -> f.codePointCount(0, f.length()) < 2 || jamo(f).length() < 4);
        if (forms.isEmpty() || labels == null) return null;
        for (int tier = 0; tier < 2; tier++) {
            String best = null; double bestFar = 9, second = 9;
            for (String label : labels) {
                String l = key(label); if (l.length() < 2) continue;
                double f = 9;
                for (String w : forms) {
                    if (tier == 0) f = Math.min(f, far(w, l));
                    else if (l.length() > w.length() && jamo(w).length() >= 5) f = Math.min(f, far(w, l.substring(0, w.length())));
                }
                if (f < bestFar) { second = bestFar; bestFar = f; best = label; } else if (f < second) second = f;
            }
            if (best != null && bestFar <= (tier == 0 ? WHOLE : PREFIX)) return second - bestFar >= CLEAR ? best : null;
        }
        return null;
    }
    /** How far a name said with "앱" may sound from its app, and how clearly it must beat the next (heardApp). */
    public static final double SAID_APP = 0.3, SAID_CLEAR = 0.12;
    /**
     * The one app a name said as an app ("베사르 민족 앱 들어줘" for 배달의민족: 2026-12-08 19:32, the model took 16.7 s and found no
     * such app) sounds like, a little looser than closest: within SAID_APP of its whole label and SAID_CLEAR closer than any
     * other. Only for a name the owner called an app; null otherwise.
     */
    public static String heardApp(String spoken, Collection<String> labels) {
        List<String> forms = forms(spoken);
        forms.removeIf(f -> !f.matches("[가-힣]{3,10}"));
        if (forms.isEmpty() || labels == null) return null;
        String best = null; double bestFar = 9, second = 9;
        for (String label : labels) {
            String l = key(label); if (!l.matches("[가-힣]{2,12}")) continue;
            double f = 9;
            for (String w : forms) f = Math.min(f, far(w, l));
            if (f < bestFar) { second = bestFar; bestFar = f; best = label; } else if (f < second) second = f;
        }
        return best != null && bestFar <= SAID_APP && second - bestFar >= SAID_CLEAR ? best : null;
    }
    /**
     * The one installed app a spoken name means with no model asked: a label that is the name (or its known alias: 유튜브 for
     * YouTube); else the only label beginning with a name of three syllables or more that is most of it (네이버 지 … is not);
     * else the one that sounds like it (closest). exactOnly (a song plays: its words may be the name): the first only. Null
     * when no app or more than one fits: the model decides then, as before.
     */
    public static String one(String spoken, Collection<String> labels, Map<String, String> aliases, boolean exactOnly) {
        if (labels == null) return null;
        List<String> forms = forms(spoken);
        for (String want : forms) {
            if (want.isEmpty()) continue;
            String alias = aliases == null ? "" : aliases.getOrDefault(want, "");
            for (String label : labels) { String l = key(label); if (l.equals(want) || !alias.isEmpty() && l.equals(alias)) return label; }
        }
        if (exactOnly) return null;
        for (String want : forms) {
            if (want.codePointCount(0, want.length()) < 3) continue;
            String only = null; int found = 0;
            for (String label : labels) { String l = key(label); if (l.startsWith(want) && want.length() * 10 >= l.length() * 6) { found++; only = label; } }
            if (found == 1) return only;
            if (found > 1) return null;
        }
        return closest(spoken, labels);
    }
}
