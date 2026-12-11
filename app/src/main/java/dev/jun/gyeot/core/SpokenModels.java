package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A model named by voice (준: "음성조작모드에서 내가 세부 모델명을 지시해서 그걸로 모델도 바꿀 수 있게해줘", "Opus5.5 high로 바꿔줘"):
 * the words as speech recognizers write them ("지피티 오점오", "GPT 5.5", "gpt-5.5", "오퍼스로", "제미나이 3 플래시", "니모트론 울트라",
 * "생각 깊이 높음으로") read against the models the user's connections offer (ModelPopover's list). Decided on the phone before
 * any model, so it works while the chosen one is broken. A name that fits two models, or none, changes nothing and says which
 * close ones there are. Plain Java (tools/VoiceControlRegression).
 */
public final class SpokenModels {
    private SpokenModels() {}

    /** One model a connection offers: its AI, its id, its name as the menu shows it, and its thinking levels {value, label}. */
    public record Offer(String engine, String id, String label, List<String[]> efforts) {
        public Offer { efforts = efforts == null ? List.of() : efforts; }
    }
    public enum Kind { NOT_ASKED, CHANGED, EFFORT, AMBIGUOUS, UNKNOWN }
    /**
     * What came of the words: not a model change; a model (and maybe its level) to use; only the level of the model in use; two
     * or more fit (close: them); none fits (close: the nearest). say: the bubble's line.
     */
    public record Result(Kind kind, Offer offer, String effort, List<Offer> close, String say) {}

    /** Korean readings and spellings → the tokens model names use (longest first, so 하이쿠 is not 하이). */
    private static final String[][] READINGS = {
        {"챗지피티", " gpt "}, {"쳇지피티", " gpt "}, {"지피티", " gpt "}, {"쥐피티", " gpt "}, {"지피트", " gpt "}, {"chatgpt", " gpt "},
        {"오픈에이아이", " openai "}, {"에이피아이", " api "}, {"에이피 아이", " api "}, {"클로드", " claude "}, {"클라우드", " claude "}, {"클로우드", " claude "},
        {"오퍼스", " opus "}, {"오푸스", " opus "}, {"오프스", " opus "}, {"소네트", " sonnet "}, {"소넷", " sonnet "}, {"하이쿠", " haiku "},
        {"재민이 디시전", " gemini decision "}, {"제민이 디시전", " gemini decision "}, {"재미니 디시전", " gemini decision "},
        {"오픈라우터", " openrouter "}, {"오픈 라우터", " openrouter "}, {"오픈루터", " openrouter "},
        {"리퀴드", " liquid "}, {"리퀴트", " liquid "}, {"리끼드", " liquid "}, {"리쿼드", " liquid "},
        {"디시전", " decision "}, {"디시젼", " decision "}, {"아스트라", " astra "},
        {"제미나이", " gemini "}, {"재미나이", " gemini "}, {"잼미나이", " gemini "}, {"제미니", " gemini "}, {"제미나", " gemini "},
        {"플래시", " flash "}, {"플레시", " flash "}, {"라이트", " lite "}, {"프로", " pro "},
        {"그로크", " grok "}, {"그록", " grok "}, {"그락", " grok "}, {"니모트론", " nemotron "}, {"네모트론", " nemotron "}, {"니모트롬", " nemotron "},
        {"나모트론", " nemotron "}, {"엔비디아", " nvidia "}, {"울트라", " ultra "}, {"슈퍼", " super "}, {"나노", " nano "},
        {"큐웬", " qwen "}, {"큐원", " qwen "}, {"쿠엔", " qwen "}, {"큐엔", " qwen "}, {"퀜", " qwen "}, {"라마", " llama "}, {"딥시크", " deepseek "},
        {"딥식", " deepseek "}, {"키미", " kimi "}, {"미니", " mini "}, {"오에스에스", " oss "}, {"코덱스", " codex "}, {"안티그래비티", " antigravity "},
        {"안티 그래비티", " antigravity "}, {"미스트랄", " mistral "}, {"터보", " turbo "}, {"그로그", " groq "},
        // thinking levels
        {"엑스트라하이", " xhigh "}, {"엑스트라 하이", " xhigh "}, {"extra high", " xhigh "}, {"엑스하이", " xhigh "}, {"x-high", " xhigh "}, {"x high", " xhigh "},
        {"아주 높음", " xhigh "}, {"매우 높음", " xhigh "}, {"아주높음", " xhigh "}, {"매우높음", " xhigh "}, {"최고", " xhigh "},
        {"하이", " high "}, {"높음", " high "}, {"높게", " high "}, {"높은", " high "}, {"깊게", " high "},
        {"미디엄", " medium "}, {"미디움", " medium "}, {"중간", " medium "}, {"보통", " medium "},
        {"로우", " low "}, {"낮음", " low "}, {"낮게", " low "}, {"낮은", " low "}, {"얕게", " low "},
        {"맥스", " max "}, {"최대", " max "}, {"미니멀", " minimal "}, {"최소", " minimal "},
    };
    /** Names that make words a model's (a qualifier alone, "플래시 켜 줘", is the torch). */
    private static final Set<String> FAMILIES = Set.of("gpt", "openai", "api", "claude", "opus", "sonnet", "haiku", "gemini", "decision", "grok", "nemotron", "nvidia",
        "qwen", "llama", "deepseek", "kimi", "codex", "oss", "antigravity", "mistral", "groq", "gemma", "glm", "o3", "o4");
    public static final Set<String> EFFORTS = Set.of("minimal", "low", "medium", "high", "xhigh", "max");
    /** Each AI's own words, so "클로드로" or "안티그래비티 제미나이 3" picks among that AI's models. */
    private static Set<String> engineWords(String engine) {
        return switch (engine == null ? "" : engine) {
            case WorkBook.CHATGPT -> Set.of("gpt", "chatgpt", "openai");
            // OpenAI API: GPT on the key; "API" said picks it over ChatGPT's plan for a model both have.
            case WorkBook.OPENAI -> Set.of("gpt", "openai", "api");
            case WorkBook.CLAUDE -> Set.of("claude", "anthropic");
            case WorkBook.GEMINI -> Set.of("gemini", "google");
            case WorkBook.GROK -> Set.of("grok", "xai");
            case WorkBook.NIM -> Set.of("nvidia", "nim");
            case WorkBook.ANTIGRAVITY -> Set.of("antigravity");
            case WorkBook.GROQ -> Set.of("groq");
            default -> Set.of();
        };
    }
    /** The AI a family belongs to, for a name two AIs offer (Gemini 3 Flash on Gemini and on Antigravity: Gemini's). */
    private static String home(Set<String> spoken) {
        if (spoken.contains("antigravity")) return WorkBook.ANTIGRAVITY;
        if (spoken.contains("groq")) return WorkBook.GROQ;
        if (spoken.contains("api")) return WorkBook.OPENAI;
        if (spoken.contains("gpt") && !spoken.contains("oss")) return WorkBook.CHATGPT;
        if (spoken.contains("claude") || spoken.contains("opus") || spoken.contains("sonnet") || spoken.contains("haiku")) return WorkBook.CLAUDE;
        if (spoken.contains("gemini")) return WorkBook.GEMINI;
        if (spoken.contains("grok")) return WorkBook.GROK;
        if (spoken.contains("nemotron") || spoken.contains("nvidia")) return WorkBook.NIM;
        if (spoken.contains("qwen") || spoken.contains("llama") || spoken.contains("kimi") || spoken.contains("oss")) return WorkBook.GROQ;
        return "";
    }

    /**
     * A change asked for: a change verb, or a model said "…로" (with 해·하자·가자 after it, or alone). Not any "해 줘", "사용"
     * or "가자": "드라마 재생해 줘", "클라우드 사용량 보여 줘", "드라마 보러 가자" ask the phone, not for a model.
     */
    private static final Pattern CHANGE = Pattern.compile("바꿔|바꾸|바꿀|변경|전환|교체|써\\s*(?:줘|봐|요)|써$|쓰자|쓸게|사용\\s*(?:해|하자|할게|하기)|골라"
        + "|로\\s*(?:해|하자|가자|갈게|부탁)|로\\s*$|로요\\s*$");
    /** A thinking level is also set with "낮게 해 줘", "깊게 해". */
    private static final Pattern LEVEL_CHANGE = Pattern.compile("게\\s*해");
    private static final Pattern THINKING = Pattern.compile("생각\\s*깊이|생각|추론|출원|리즈닝|reasoning|effort|사고");
    private static final Pattern MODEL_WORD = Pattern.compile("모델|model|버전", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMERALS = Pattern.compile("^[영공일이삼사오육륙칠팔구점]+$");

    /**
     * What may follow a reading in the same word: nothing Korean, a particle, a model word, another reading ("클로드오퍼스로").
     * A reading inside a longer word is not one: 드라마 is no "llama", 파노라마 no "llama", 프로필 no "pro", 하이패스 no "high".
     */
    private static final String AFTER;
    private static final Pattern[] READING_AT;
    static {
        StringBuilder keys = new StringBuilder();
        for (String[] r : READINGS) { if (keys.length() > 0) keys.append('|'); keys.append(Pattern.quote(r[0])); }
        AFTER = "(?=$|[^가-힣]|(?:으로|로|요|를|을|는|은|이|가|랑|와|과|도|만|에서|에|한테|께|모델|버전|써|사용|쓰|해|하고|씩|" + keys + "))";
        READING_AT = new Pattern[READINGS.length];
        for (int i = 0; i < READINGS.length; i++) READING_AT[i] = Pattern.compile("(?<![가-힣])" + Pattern.quote(READINGS[i][0]) + AFTER);
    }

    /** The tokens of spoken words or of a model's name ("Claude Opus 4.7" → claude, opus, 4.7). */
    static List<String> tokens(String words) {
        String w = " " + (words == null ? "" : words.toLowerCase(Locale.ROOT)) + " ";
        for (int i = 0; i < READINGS.length; i++) w = READING_AT[i].matcher(w).replaceAll(Matcher.quoteReplacement(READINGS[i][1]));
        // "opus5.5", "gpt-5.5", "4-7" (an id's version), "5.5로": letters, digits and Korean apart
        w = w.replaceAll("(?<!\\d)(\\d{1,2})-(\\d{1,2})(?!\\d)", "$1.$2").replaceAll("[-_/:·,()\\[\\]]", " ");
        w = w.replaceAll("(?<=[a-z])(?=\\d)|(?<=\\d)(?=[a-z가-힣])|(?<=[a-z.])(?=[가-힣])|(?<=[가-힣])(?=[a-z\\d])", " ");
        List<String> out = new ArrayList<>();
        for (String t : w.strip().split("\\s+")) {
            if (t.isEmpty() || t.matches("(?:으로요|으로|로요|로|요)")) continue;
            String k = t.replaceAll("(?:으로요|으로|로요|로|이요|요)$", "");
            if (!k.isEmpty() && NUMERALS.matcher(k).matches()) {
                StringBuilder n = new StringBuilder();
                for (char c : k.toCharArray()) n.append(c == '점' ? '.' : (char) ('0' + digit(c)));
                t = n.toString();
            }
            out.add(t);
        }
        // "5 점 5", "5 . 5" → 5.5
        List<String> joined = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            if (i + 2 < out.size() && out.get(i).matches("\\d+") && (out.get(i + 1).equals("점") || out.get(i + 1).equals(".")) && out.get(i + 2).matches("\\d+")) {
                joined.add(out.get(i) + "." + out.get(i + 2)); i += 2;
            } else joined.add(out.get(i));
        }
        return joined;
    }
    private static int digit(char c) {
        return switch (c) { case '영', '공' -> 0; case '일' -> 1; case '이' -> 2; case '삼' -> 3; case '사' -> 4; case '오' -> 5; case '육', '륙' -> 6; case '칠' -> 7; case '팔' -> 8; default -> 9; };
    }
    private static boolean version(String t) { return t.matches("\\d+(?:\\.\\d+)*"); }
    /** The tokens that name a model: Latin words and versions (Korean left over is the sentence around it). */
    private static Set<String> named(List<String> tokens) {
        Set<String> out = new LinkedHashSet<>();
        for (String t : tokens) {
            String k = t.replaceAll("[.]+$", "");
            if (k.matches("[a-z0-9.]+") && !EFFORTS.contains(k) && !k.equals("model") && !k.isEmpty()) out.add(k);
        }
        return out;
    }
    private static String effortOf(List<String> tokens) {
        String found = "";
        for (String t : tokens) if (EFFORTS.contains(t)) found = t;
        return found;
    }
    private static Set<String> offerTokens(Offer o) {
        Set<String> s = new LinkedHashSet<>(named(tokens(o.label())));
        s.addAll(named(tokens(o.id())));
        s.addAll(engineWords(o.engine()));
        return s;
    }
    /** The version an offer has (the first version token, compared part by part), for the newest of several. */
    private static List<Integer> versionOf(Offer o) {
        for (String t : tokens(o.label())) if (version(t)) { List<Integer> v = new ArrayList<>(); for (String p : t.split("\\.")) v.add(Integer.parseInt(p.length() > 6 ? p.substring(0, 6) : p)); return v; }
        return List.of();
    }
    private static int compare(List<Integer> a, List<Integer> b) {
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) { int x = i < a.size() ? a.get(i) : 0, y = i < b.size() ? b.get(i) : 0; if (x != y) return Integer.compare(x, y); }
        return 0;
    }

    /** Whether the words ask to change the mode's model or its thinking level (else they go on as usual). */
    public static boolean asked(String words) {
        if (words == null || words.isBlank()) return false;
        List<String> t = tokens(words);
        Set<String> n = named(t);
        boolean family = false; for (String s : n) if (FAMILIES.contains(s)) family = true;
        boolean change = CHANGE.matcher(words).find();
        if (family && change) return true;
        if (MODEL_WORD.matcher(words).find() && change && !n.isEmpty()) return true;
        return THINKING.matcher(words).find() && !effortOf(t).isEmpty() && (change || LEVEL_CHANGE.matcher(words).find());
    }

    /**
     * The model the words name among offers (current: the one in use, for a level alone). NOT_ASKED when the words are not a
     * model change; CHANGED with the model (and the level when one was said and the model has it); EFFORT for a level alone;
     * AMBIGUOUS or UNKNOWN with the close ones, changing nothing.
     */
    public static Result match(String words, List<Offer> offers, Offer current) {
        if (!asked(words)) return new Result(Kind.NOT_ASKED, null, "", List.of(), "");
        List<String> t = tokens(words);
        Set<String> spoken = named(t);
        // A model's own name the recognizer wrote in Hangul ("지피티 6.1테라로": 테라 is Terra): its label's word, by how it sounds.
        // Without it only "gpt 6.1" was heard, both GPT-6.1 Terra and GPT-6.1 Sol fit, and every try asked "… 중 어느 거요?".
        spoken.addAll(heard(t, offers));
        String effort = effortOf(t);
        boolean family = false; for (String s : spoken) if (FAMILIES.contains(s) || engineWords(WorkBook.GROQ).contains(s)) family = true;
        if (!family && spoken.stream().noneMatch(SpokenModels::version) && !effort.isEmpty()) {
            if (current == null) return new Result(Kind.UNKNOWN, null, "", List.of(), "지금 쓰는 모델이 없어서 생각 깊이를 못 바꿨어요");
            String level = level(current, effort);
            if (level.isEmpty()) return new Result(Kind.UNKNOWN, current, "", List.of(), current.label() + "에는 그 생각 깊이가 없어요");
            return new Result(Kind.EFFORT, current, level, List.of(), "생각 깊이를 " + label(current, level) + VoiceControl.ro(label(current, level)) + " 바꿨어요");
        }
        boolean saidVersion = spoken.stream().anyMatch(SpokenModels::version);
        record Fit(Offer offer, int extra) {}
        List<Fit> fits = new ArrayList<>();
        for (Offer o : offers) {
            Set<String> have = offerTokens(o);
            if (!have.containsAll(spoken)) continue;
            int extra = 0;
            for (String k : named(tokens(o.label()))) if (!spoken.contains(k) && !(version(k) && !saidVersion) && !engineWords(o.engine()).contains(k) && !FAMILIES.contains(k)) extra++;
            fits.add(new Fit(o, extra));
        }
        String said = String.join(" ", spoken);
        if (fits.isEmpty()) {
            List<Offer> close = nearest(spoken, offers);
            // The close ones first: the bubble shows two lines at most.
            return new Result(Kind.UNKNOWN, null, "", close, close.isEmpty() ? "‘" + said + "’ 모델은 연결된 AI에 없어요" : names(close) + "? ‘" + said + "’" + VoiceControl.eunNeun(said) + " 없어요");
        }
        int least = fits.stream().mapToInt(Fit::extra).min().orElse(0);
        List<Offer> best = new ArrayList<>(); for (Fit f : fits) if (f.extra() == least) best.add(f.offer());
        // The same name on two AIs: the family's own AI (or the one named).
        if (best.size() > 1) {
            String h = home(spoken);
            List<Offer> own = best.stream().filter(o -> o.engine().equals(h)).toList();
            if (!own.isEmpty()) best = new ArrayList<>(own);
        }
        // No version said ("오퍼스로"): the newest.
        if (best.size() > 1 && !saidVersion) {
            List<Integer> top = best.stream().map(SpokenModels::versionOf).max(SpokenModels::compare).orElse(List.of());
            List<Offer> newest = best.stream().filter(o -> compare(versionOf(o), top) == 0).toList();
            if (!newest.isEmpty()) best = new ArrayList<>(newest);
        }
        // The same model listed twice (an id and its alias): one.
        if (best.size() > 1 && best.stream().map(o -> o.engine() + "|" + o.label()).distinct().count() == 1) best = new ArrayList<>(best.subList(0, 1));
        if (best.size() > 1) {
            List<Offer> close = best.size() > 4 ? best.subList(0, 4) : best;
            return new Result(Kind.AMBIGUOUS, null, "", close, names(close) + " 중 어느 거요?");
        }
        Offer o = best.get(0);
        return changed(o, effort);
    }
    /** The model chosen, with the level said when it has it. */
    private static Result changed(Offer o, String effort) {
        if (effort.isEmpty()) return new Result(Kind.CHANGED, o, "", List.of(), name(o) + VoiceControl.ro(name(o)) + " 바꿨어요");
        String level = level(o, effort);
        if (level.isEmpty()) return new Result(Kind.CHANGED, o, "", List.of(), name(o) + VoiceControl.ro(name(o)) + " 바꿨어요 · 그 생각 깊이는 없어요");
        String both = name(o) + " · " + label(o, level);
        return new Result(Kind.CHANGED, o, level, List.of(), both + VoiceControl.ro(both) + " 바꿨어요");
    }
    // ── names said in Hangul, by how they sound ─────────────────────────────────────

    private static final String[] FIRST = {"g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"};
    private static final String[] MIDDLE = {"a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"};
    private static final String[] LAST = {"", "g", "kk", "gs", "n", "nj", "nh", "d", "l", "lg", "lm", "lb", "ls", "lt", "lp", "lh", "m", "b", "bs", "s", "ss", "ng", "j", "ch", "k", "t", "p", "h"};
    /** Hangul in Latin letters (Revised Romanization, syllable by syllable); other letters as they are. */
    static String romanize(String hangul) {
        StringBuilder out = new StringBuilder();
        for (char c : hangul.toCharArray()) {
            if (c < 0xAC00 || c > 0xD7A3) { out.append(c); continue; }
            int i = c - 0xAC00;
            out.append(FIRST[i / 588]).append(MIDDLE[(i % 588) / 28]).append(LAST[i % 28]);
        }
        return out.toString();
    }
    /**
     * A spelling reduced to how it sounds to a Korean ear: voiced and voiceless alike (g k, d t, b p f, j ch z), r and l alike, c q
     * as k, v as b, sh as s, ㅡ's inserted eu gone (아스트라 → astra), eo as o, ae as e, doubled letters once (terra → tera).
     */
    static String sound(String word) {
        String w = word.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        w = w.replace("ph", "p").replace("th", "t").replace("sh", "s").replace("ch", "j").replace("eu", "").replace("eo", "o").replace("ae", "e").replace("ui", "i");
        StringBuilder out = new StringBuilder();
        for (char c : w.toCharArray()) {
            char k = switch (c) { case 'g', 'c', 'q' -> 'k'; case 'd' -> 't'; case 'b', 'f' -> 'p'; case 'v' -> 'p'; case 'z' -> 'j'; case 'l' -> 'r'; case 'x' -> 'k'; default -> c; };
            if (out.length() == 0 || out.charAt(out.length() - 1) != k) out.append(k);
        }
        return out.toString();
    }
    /** Whether a word said in Hangul sounds like a label's Latin word (one letter off for longer words). */
    static boolean soundsLike(String hangul, String latin) {
        String a = sound(romanize(hangul)), b = sound(latin);
        if (a.length() < 2 || b.length() < 2) return false;
        if (a.equals(b)) return true;
        // a vowel Korean puts after a last consonant (플래시 for flash, 소네트 for sonnet): one letter more
        String bare = a.length() >= 4 && a.matches(".*[^aeiou][iu]$") ? a.substring(0, a.length() - 1) : a;
        return Math.min(a.length(), b.length()) >= 4 && (distance(a, b) <= 1 || distance(bare, b) <= 1);
    }
    static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0]; row[0] = i;
            for (int j = 1; j <= b.length(); j++) { int up = row[j]; row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1), diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); diagonal = up; }
        }
        return row[b.length()];
    }
    private static final String PARTICLE = "(?:으로요|으로|로요|로|이요|요|를|을|는|은|이|가|랑|이랑|하고|모델|버전|거|꺼|것)+$";
    /** The models' own name words (Terra, Sol, Astra …: Latin, no digits, not the AI's or a family's word) the Hangul tokens sound like. */
    private static Set<String> heard(List<String> tokens, List<Offer> offers) {
        Set<String> out = new LinkedHashSet<>();
        for (String t : tokens) {
            if (!t.matches("[가-힣]{1,8}")) continue;
            // "테라로", "솔로요", "루나 모델": the word and the word without what follows a name
            Set<String> forms = new LinkedHashSet<>(List.of(t, t.replaceAll(PARTICLE, "")));
            for (String f : forms) for (Offer o : offers) for (String w : nameWords(o)) if (soundsLike(f, w)) out.add(w);
        }
        return out;
    }
    private static Set<String> nameWords(Offer o) {
        Set<String> out = new LinkedHashSet<>();
        for (String k : named(tokens(o.label()))) if (k.matches("[a-z]{2,}") && !FAMILIES.contains(k) && !engineWords(o.engine()).contains(k) && !EFFORTS.contains(k)) out.add(k);
        return out;
    }
    /**
     * The answer to "… 중 어느 거요?" (close: the models it named), said within a little while with or without 바꿔: one of them by
     * a word of its own name ("테라", "솔로", "Sol"), or by its place ("첫 번째", "두 번째", "앞에 거", "뒤에 거"). NOT_ASKED otherwise.
     */
    public static Result pick(String words, List<Offer> close) {
        if (words == null || close == null || close.size() < 2) return new Result(Kind.NOT_ASKED, null, "", List.of(), "");
        String w = words.replaceAll("\\s+", "");
        int place = w.matches(".*(?:첫\\s*번째|첫번째|1번|일번|앞에|앞의|앞엣|처음).*") ? 0 : w.matches(".*(?:두\\s*번째|두번째|2번|뒤에|뒤의|뒤엣|마지막|나중).*") ? close.size() - 1
            : w.matches(".*(?:세\\s*번째|세번째|3번).*") && close.size() >= 3 ? 2 : -1;
        List<String> t = tokens(words);
        Set<String> said = named(t); said.addAll(heard(t, close));
        List<Offer> hit = new ArrayList<>();
        for (Offer o : close) {
            Set<String> own = new LinkedHashSet<>(nameWords(o));
            for (Offer other : close) if (other != o) own.removeAll(nameWords(other));
            for (String k : own) if (said.contains(k)) { hit.add(o); break; }
        }
        Offer o = hit.size() == 1 ? hit.get(0) : hit.isEmpty() && place >= 0 ? close.get(place) : null;
        if (o == null) return new Result(Kind.NOT_ASKED, null, "", List.of(), "");
        return changed(o, effortOf(t));
    }

    /** The model as the bubble names it: its menu name, with its AI's name when the name does not say it. */
    static String name(Offer o) { return o.label(); }
    private static String names(List<Offer> offers) {
        List<String> n = new ArrayList<>(); for (Offer o : offers) n.add(o.label() + (offers.stream().filter(x -> x.label().equals(o.label())).count() > 1 ? "(" + WorkBook.author(o.engine()) + ")" : ""));
        return String.join(", ", new LinkedHashSet<>(n));
    }
    /** The model's own value for a spoken level (xhigh and max stand in for each other), "" when it has none like it. */
    static String level(Offer o, String effort) {
        List<String> values = new ArrayList<>(); for (String[] e : o.efforts()) values.add(e[0]);
        if (values.contains(effort)) return effort;
        if ("xhigh".equals(effort) && values.contains("max")) return "max";
        if ("max".equals(effort) && values.contains("xhigh")) return "xhigh";
        if ("minimal".equals(effort) && values.contains("low")) return "low";
        return "";
    }
    static String label(Offer o, String value) {
        for (String[] e : o.efforts()) if (e[0].equals(value)) return e.length > 1 && !e[1].isBlank() ? e[1] : value;
        return value;
    }
    /** The offers sharing the most of the spoken name (at most three), for "비슷한 것". */
    private static List<Offer> nearest(Set<String> spoken, List<Offer> offers) {
        record Near(Offer o, int shared) {}
        List<Near> all = new ArrayList<>();
        for (Offer o : offers) { Set<String> have = offerTokens(o); int s = 0; for (String k : spoken) if (have.contains(k)) s++; if (s > 0) all.add(new Near(o, s)); }
        all.sort(Comparator.comparingInt(Near::shared).reversed());
        List<Offer> out = new ArrayList<>(); for (Near n : all) { if (out.size() == 3) break; out.add(n.o()); }
        return out;
    }
    /** For the eval and the regression: the tokens as read. */
    public static String read(String words) { Matcher m = Pattern.compile("\\s+").matcher(String.join(" ", tokens(words))); return m.replaceAll(" "); }
}
