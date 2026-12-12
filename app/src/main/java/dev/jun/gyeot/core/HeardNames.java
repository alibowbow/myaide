package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The singers and songs 준 has listened to (his music apps' own media notifications and sessions, kept on the phone only), and
 * a play's words put right by them when a recognizer misheard a name (2026-12-06 23:29, 음성조작 with ElevenLabs Scribe: "한로로
 * 노래 틀어줘" came as "한으로 노래 틀어줘", YouTube Music was asked for ‘한으로 노래’). A word of the request is replaced only by
 * a name heard before that sounds like it (AppNames' sounds: 한으로 / 한로로, 한노로 / 한로로, 잊춘 / 입춘), with as many
 * syllables, starting with the same sound, and clearly nearer than any other name; a word that is itself a name heard, or a
 * word of the asking (노래, 곡, 틀어 …), stays. Plain Java (tools/PlayMediaRegression).
 */
public final class HeardNames {
    private HeardNames() {}

    /** How many names are kept: the ones seen longest ago go first. */
    public static final int MAX = 400;
    /** How far a misheard word may sound from the name (AppNames.far, 0 the same … 1 nothing alike), and how much clearer than the next. */
    public static final double NEAR = 0.30, CLEAR = 0.08;

    /** A name heard: as the app wrote it, how many times, and when last (ms). */
    public record Name(String name, int seen, long at) {}

    /** The names kept, with this one counted (seen now); names the app writes around (· feat., "- Topic", (Official …)) are cut to the name. */
    public static List<Name> add(List<Name> names, String written, long now) {
        List<Name> out = new ArrayList<>(names == null ? List.of() : names);
        for (String n : split(written)) {
            String key = AppNames.key(n);
            boolean found = false;
            for (int i = 0; i < out.size(); i++) {
                Name was = out.get(i);
                if (!AppNames.key(was.name()).equals(key)) continue;
                out.set(i, new Name(was.name(), was.seen() + 1, Math.max(was.at(), now)));
                found = true;
                break;
            }
            if (!found) out.add(new Name(n, 1, now));
        }
        if (out.size() > MAX) {
            out.sort((a, b) -> Long.compare(b.at(), a.at()));
            out = new ArrayList<>(out.subList(0, MAX));
        }
        return out;
    }

    private static final Pattern AROUND = Pattern.compile("(?i)\\s*(\\([^)]*\\)|\\[[^]]*]|【[^】]*】|\\s-\\s*topic$|\\bofficial\\b.*$|\\bfeat\\.?.*$|\\bft\\.?\\s.*$|\\bvevo$)");
    /**
     * The names in what an app wrote: "A, B & C" as three, "한로로 · 입춘" as two; the parts around a name cut ("잔나비 (JANNABI)" →
     * 잔나비, "입춘 (Official Audio)" → 입춘). Names of one letter, or longer than a sentence, are none.
     */
    public static List<String> split(String written) {
        List<String> out = new ArrayList<>();
        if (written == null) return out;
        String bare = AROUND.matcher(written).replaceAll("");
        for (String part : bare.split("\\s*(,|&|\\s[x×]\\s|\\s-\\s|·|•|/|\\|)\\s*")) {
            String n = AROUND.matcher(part).replaceAll("").strip();
            if (n.codePointCount(0, n.length()) < 2 || n.length() > 40 || !n.matches(".*[\\p{L}].*")) continue;
            if (!out.contains(n)) out.add(n);
        }
        return out;
    }

    /** The words that ask, and words too common to be anyone's name: never replaced, never a name. */
    private static final Set<String> ASKING = Set.of("노래", "노래들", "곡", "곡들", "음악", "전체", "모음", "아무거나", "플레이리스트", "인기곡", "히트곡",
        "대표곡", "신곡", "최신곡", "좀", "그", "이", "저", "틀어", "틀어줘", "재생", "재생해", "들려", "들려줘", "가수", "앨범", "라이브", "뮤비", "영상", "버전");
    /** What may follow a name in the same word (한로로의, 한로로꺼, 한로로노래). */
    private static final Pattern OWN = Pattern.compile("(의|꺼|거|노래|노래들|곡|곡들|님)+$");

    /** The words put right, and each change (heard → name). */
    public record Fix(String words, List<String[]> changes) {
        public boolean changed() { return !changes.isEmpty(); }
        /** The changes as a line for 폰 조작 기록: "‘한으로’ → ‘한로로’". */
        public String line() {
            StringBuilder b = new StringBuilder();
            for (String[] c : changes) b.append(b.length() == 0 ? "" : ", ").append("‘").append(c[0]).append("’ → ‘").append(c[1]).append("’");
            return b.toString();
        }
    }

    /**
     * The play's words with each misheard name replaced by the name heard before that it sounds like: one to three words read as
     * one name (볼빨간 사춘기), the longest first; Hangul only (the recognizers' mishearings), the same syllable count, the same
     * first sound, at most NEAR apart and CLEAR nearer than the next name. Words that are a name heard stay as they are.
     */
    public static Fix fix(String words, Collection<String> names) {
        String w = words == null ? "" : words.strip();
        if (w.isEmpty() || names == null || names.isEmpty()) return new Fix(w, List.of());
        Map<String, String> known = new LinkedHashMap<>();
        for (String n : names) for (String one : split(n)) {
            String k = AppNames.key(one);
            if (!k.isEmpty() && !ASKING.contains(k)) known.putIfAbsent(k, one);
        }
        if (known.isEmpty()) return new Fix(w, List.of());
        String[] tokens = w.split("\\s+");
        List<String> out = new ArrayList<>();
        List<String[]> changes = new ArrayList<>();
        int i = 0;
        while (i < tokens.length) {
            int took = 0;
            for (int len = Math.min(3, tokens.length - i); len >= 1 && took == 0; len--) {
                // A run of words is one name only when it does not end or begin with a word of the asking ("한으로 노래" is
                // "한으로" and "노래": the shorter run, so the words keep their spaces).
                if (len > 1 && (asking(tokens[i]) || asking(tokens[i + len - 1]))) continue;
                StringBuilder run = new StringBuilder();
                for (int j = i; j < i + len; j++) run.append(tokens[j]);
                String said = AppNames.key(run.toString());
                String own = "";
                java.util.regex.Matcher m = OWN.matcher(said);
                if (m.find() && m.start() > 0 && !known.containsKey(said)) { own = said.substring(m.start()); said = said.substring(0, m.start()); }
                if (said.isEmpty() || ASKING.contains(said)) continue;
                if (known.containsKey(said)) {
                    // A name as heard: it stays as said.
                    for (int j = i; j < i + len; j++) out.add(tokens[j]);
                    took = len;
                    continue;
                }
                String name = nearest(said, known);
                if (name == null) continue;
                out.add(name + own);
                changes.add(new String[] {said, name});
                took = len;
            }
            if (took == 0) { out.add(tokens[i]); took = 1; }
            i += took;
        }
        return new Fix(String.join(" ", out), List.copyOf(changes));
    }

    private static boolean asking(String token) { String k = AppNames.key(token); return ASKING.contains(k) || OWN.matcher(k).replaceAll("").isEmpty(); }
    /** The one name heard that the word sounds like, under the rules above; null for none (or two as near). */
    static String nearest(String said, Map<String, String> known) {
        if (!said.matches("[가-힣]+")) return null;
        int syllables = said.length();
        String sounds = AppNames.jamo(said);
        if (syllables < 2 || sounds.length() < 4) return null;
        String best = null; double bestFar = 9, second = 9;
        Set<String> seen = new LinkedHashSet<>();
        for (Map.Entry<String, String> e : known.entrySet()) {
            String k = e.getKey();
            if (!k.matches("[가-힣]+") || k.length() != syllables || !seen.add(k)) continue;
            String theirs = AppNames.jamo(k);
            if (theirs.isEmpty() || theirs.charAt(0) != sounds.charAt(0)) continue;
            double f = AppNames.far(said, k);
            if (f < bestFar) { second = bestFar; bestFar = f; best = e.getValue(); }
            else if (f < second) second = f;
        }
        if (best == null || bestFar > NEAR || second - bestFar < CLEAR) return null;
        return best;
    }

    /**
     * Whether the words were right after all: every word the fix would change is in what a search for the words as heard found
     * (titles, channels). "하늘로 노래" stays when songs called 하늘로 come back; "한으로 노래" becomes 한로로's when nothing
     * called 한으로 does.
     */
    public static boolean stands(Fix fix, Collection<String> found) {
        if (fix == null || !fix.changed()) return true;
        if (found == null || found.isEmpty()) return false;
        List<String> keys = new ArrayList<>();
        for (String f : found) keys.add(AppNames.key(f));
        for (String[] c : fix.changes()) {
            boolean seen = false;
            for (String k : keys) if (k.contains(c[0])) { seen = true; break; }
            if (!seen) return false;
        }
        return true;
    }

    /** The names as kept in the file: [{"n":…, "c":…, "t":…}]. */
    public static String save(List<Name> names) {
        JSONArray a = new JSONArray();
        for (Name n : names == null ? List.<Name>of() : names) {
            JSONObject o = new JSONObject();
            try { o.put("n", n.name()); o.put("c", n.seen()); o.put("t", n.at()); } catch (org.json.JSONException never) { continue; }
            a.put(o);
        }
        return a.toString();
    }
    /** The names a file held; a broken file is no names. */
    public static List<Name> load(String json) {
        List<Name> out = new ArrayList<>();
        if (json == null || json.isBlank()) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length() && out.size() < MAX; i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String n = o.optString("n", "").strip();
                if (n.isEmpty()) continue;
                out.add(new Name(n, Math.max(1, o.optInt("c", 1)), o.optLong("t", 0)));
            }
        } catch (Exception broken) { return new ArrayList<>(); }
        return out;
    }
    /** The names alone, the most heard first. */
    public static List<String> names(List<Name> kept) {
        List<Name> sorted = new ArrayList<>(kept == null ? List.of() : kept);
        sorted.sort((a, b) -> a.seen() != b.seen() ? Integer.compare(b.seen(), a.seen()) : Long.compare(b.at(), a.at()));
        List<String> out = new ArrayList<>();
        for (Name n : sorted) out.add(n.name());
        return out;
    }
}
