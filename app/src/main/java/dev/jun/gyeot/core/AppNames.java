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
    // ── a name said in Hangul for a label in Latin letters, word by word ───────────────────────────
    // 준, 2026-12-11: "클로드 듀엣 앱 열어 줘" opened Claude and turned its voice chat on. Claude Duet (Anthropic's second app)
    // is "Claude Duet" on the phone: no label is "클로드듀엣", none begins with it, none sounds like it as a whole (Hangul against
    // Latin), so the model chose, and 클로드 was all it heard. Now each word said is matched to a word of the label: by the
    // alias (클로드 → claude), or by how a Korean loanword sounds (듀엣 → duet, 뮤직 → music).

    /** Hangul as a Korean loanword spells English: a last ㅅ is t (엣 et), ㄱ ㄷ ㅂ k t p. */
    private static final String[] L_FIRST = {"g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"};
    private static final String[] L_MIDDLE = {"a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"};
    private static final String[] L_LAST = {"", "k", "k", "k", "n", "n", "n", "t", "l", "l", "m", "l", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t"};
    /** How a Hangul word said for a Latin one sounds (SpokenModels.sound of its loanword spelling; a y after a consonant gone: 듀 du). */
    static String loan(String hangul) {
        StringBuilder b = new StringBuilder();
        for (char c : key(hangul).toCharArray()) {
            if (c < '가' || c > '힣') { b.append(c); continue; }
            int i = c - '가';
            b.append(L_FIRST[i / 588]).append(L_MIDDLE[i % 588 / 28]).append(L_LAST[i % 28]);
        }
        return SpokenModels.sound(b.toString().replaceAll("([^aeiouy])y", "$1"));
    }
    /** The words a name is said or shown in: lower case, split on spaces and marks, a word 앱·어플 (or a word's own end 앱) left out. */
    public static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String w : s.toLowerCase(Locale.ROOT).split("[\\s\\p{Punct}·]+")) {
            if (w.isEmpty() || w.matches("앱|어플|어플리케이션|애플리케이션|app")) continue;
            String bare = w.replaceAll("(앱|어플)$", "");
            out.add(bare.length() >= 2 ? bare : w);
        }
        return out;
    }
    /** Whether a word said is a word of a label: the same, its alias, or (Hangul for Latin) the loanword's sound. */
    static boolean sameWord(String said, String shown, Map<String, String> aliases) {
        if (said.isEmpty() || shown.isEmpty()) return false;
        if (said.equals(shown)) return true;
        String alias = aliases == null ? null : aliases.get(said);
        if (alias != null && key(alias).equals(shown)) return true;
        if (!said.matches("[가-힣]{2,}") || !shown.matches("[a-z]{2,}")) return false;
        String a = loan(said), b = SpokenModels.sound(shown);
        if (a.length() < 2 || b.length() < 2) return false;
        return a.equals(b) || Math.min(a.length(), b.length()) >= 4 && SpokenModels.distance(a, b) <= 1;
    }
    /**
     * How the words said meet a label's: matched (words said that are the label's, in any order: 클로드 듀엣 → Claude Duet), all
     * (every word said is the label's), whole (every word of the label was said), last (the last word said is the label's: people
     * say the maker first, the app's own word last). A word said as one ("클로드듀엣") is split where both halves are the label's, or a maker's known name and then the label's word.
     */
    record Meet(int matched, boolean all, boolean whole, boolean last, boolean onlyAliasesLeft) {}
    static Meet meet(List<String> said, String label, Map<String, String> aliases) {
        List<String> shown = words(label);
        List<String> tokens = new ArrayList<>();
        for (String t : said) {
            boolean one = false; for (String w : shown) if (sameWord(t, w, aliases)) { one = true; break; }
            if (one || !t.matches("[가-힣]{4,}")) { tokens.add(t); continue; }
            String[] split = null;
            for (int at = 2; at <= t.length() - 2 && split == null; at++) {
                String x = t.substring(0, at), y = t.substring(at); boolean hx = false, hy = false;
                for (String w : shown) { hx |= sameWord(x, w, aliases); hy |= sameWord(y, w, aliases); }
                // A maker's known name before the app's own word ("클로드듀엣" for an app shown as Duet) splits too.
                boolean maker = aliases != null && aliases.containsKey(x);
                if (hx && hy || maker && hy) split = new String[]{x, y};
            }
            if (split != null) tokens.addAll(List.of(split)); else tokens.add(t);
        }
        if (tokens.isEmpty() || shown.isEmpty()) return new Meet(0, false, false, false, false);
        boolean[] hit = new boolean[shown.size()];
        int matched = 0; boolean last = false, leftAliases = true;
        for (int i = 0; i < tokens.size(); i++) {
            boolean found = false;
            for (int j = 0; j < shown.size(); j++) if (sameWord(tokens.get(i), shown.get(j), aliases)) { hit[j] = true; found = true; }
            if (found) matched++;
            else if (aliases == null || !aliases.containsKey(tokens.get(i))) leftAliases = false;
            if (i == tokens.size() - 1) last = found;
        }
        boolean whole = true; for (boolean h : hit) whole &= h;
        return new Meet(matched, matched == tokens.size(), whole, last, leftAliases);
    }
    /**
     * The one label (with Latin letters: Hangul labels go by sound as before) the words said name, word by word: the label every
     * word said is and that every word of was said (클로드 듀엣 → Claude Duet; with both Claude and Claude Duet, 클로드 alone is
     * Claude by its alias before this); else, not exactOnly, the label that has the last word said and the most words said,
     * the fewest of its own unsaid (클로드 듀엣 → Duet were it called so; never Claude, which lacks 듀엣). exactOnly (a song plays)
     * takes the first, or a label whose every word was said with only a maker's known name (an alias) more. Null for none or two.
     */
    public static String byWords(String spoken, Collection<String> labels, Map<String, String> aliases, boolean exactOnly) {
        List<String> said = words(spoken);
        if (said.isEmpty() || labels == null || said.stream().noneMatch(w -> w.matches(".*[가-힣].*"))) return null;
        String full = null; int fulls = 0;
        String best = null; int bestMatched = 0, bestLeft = 99; boolean tie = false;
        for (String label : labels) {
            if (label == null || !label.matches(".*[A-Za-z]{2,}.*")) continue;
            Meet m = meet(said, label, aliases);
            if (m.matched() == 0) continue;
            if (m.all() && m.whole()) { if (!label.equals(full)) { full = label; fulls++; } continue; }
            if (!m.last() || !m.whole() && exactOnly) continue;
            if (exactOnly && !m.onlyAliasesLeft()) continue;
            int left = words(label).size() - Math.min(words(label).size(), m.matched());
            if (m.matched() > bestMatched || m.matched() == bestMatched && left < bestLeft) { best = label; bestMatched = m.matched(); bestLeft = left; tie = false; }
            else if (m.matched() == bestMatched && left == bestLeft && !label.equals(best)) tie = true;
        }
        if (fulls == 1) return full;
        if (fulls > 1) return null;
        return best == null || tie ? null : best;
    }
    /** Whether every word said is a word of what is shown (a label and its package's words: BuddyActs.sameLabel). */
    public static boolean namedBy(String spoken, String shown, Map<String, String> aliases) {
        List<String> said = words(spoken);
        return !said.isEmpty() && shown != null && meet(said, shown, aliases).all();
    }
    /** Whether the words said are the label word for word ("클로드 듀엣" and Claude Duet): every word said is the label's and back. */
    public static boolean sameName(String spoken, String label, Map<String, String> aliases) {
        List<String> said = words(spoken);
        if (said.isEmpty() || label == null) return false;
        Meet m = meet(said, label, aliases);
        return m.all() && m.whole();
    }
    /**
     * The app the owner's own words name when an act chose another (the model's open_app "Claude" for "클로드 듀엣 열어 줘"): the
     * label byWords finds in the name said, when the chosen label lacks the last word said; null to keep the act's.
     */
    public static String insteadOf(String chosen, String saidName, Collection<String> labels, Map<String, String> aliases) {
        if (chosen == null || saidName == null || saidName.isBlank()) return null;
        String named = byWords(saidName, labels, aliases, false);
        if (named == null || named.equals(chosen)) return null;
        return meet(words(saidName), chosen, aliases).last() ? null : named;
    }

    /**
     * The one installed app a spoken name means with no model asked: a label that is the name (or its known alias: 유튜브 for
     * YouTube); else a label in Latin letters the words name word by word (byWords: 클로드 듀엣 → Claude Duet); else the only
     * label beginning with a name of three syllables or more that is most of it (네이버 지 … is not); else the one that sounds
     * like it (closest). exactOnly (a song plays: its words may be the name): the first two only. Null when no app or more than
     * one fits: the model decides then, as before.
     */
    public static String one(String spoken, Collection<String> labels, Map<String, String> aliases, boolean exactOnly) {
        if (labels == null) return null;
        List<String> forms = forms(spoken);
        for (String want : forms) {
            if (want.isEmpty()) continue;
            String alias = aliases == null ? "" : aliases.getOrDefault(want, "");
            for (String label : labels) { String l = key(label); if (l.equals(want) || !alias.isEmpty() && l.equals(alias)) return label; }
        }
        String byWords = byWords(spoken, labels, aliases, exactOnly);
        if (byWords != null) return byWords;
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
