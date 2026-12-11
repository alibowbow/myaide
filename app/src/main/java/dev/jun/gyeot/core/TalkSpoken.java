package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The voice talk's own settings changed by saying so in the talk (준: "음성대화에서 바로바로 설정가능한것 음성모델, 그 음성의
 * 목소리, 디시전 모델", "내가 음성지시를 내려도 모댈 변경을 해줘야하고"): its voice model (a Gemini Live model, GPT 음성, Grok
 * 음성) and its thinking level, the voice it speaks with, and 폰 조작 디시전 (DecisionChoice). Read on the phone from the heard
 * words before the talk's model answers, so it works on every engine and never waits on the model to agree. Words about
 * something else ("디시전이 뭐야?", "목소리 좋다", "드라마 재생해 줘") are NONE: the talk answers them as ever. Plain Java
 * (tools/TalkSpokenRegression).
 */
public final class TalkSpoken {
    private TalkSpoken() {}

    public enum Slot { NONE, MODEL, DEPTH, VOICE, DECISION }
    /** A voice to choose: its id ("" is the model's own) and its name as the menu shows it ("Kore · 단단한 여성", "한울 · 한국어 · 최신"). */
    public record Voice(String id, String label) {}
    /**
     * What the words asked. NONE: nothing of the talk's own. MODEL: offer (and effort, a level said with it); DEPTH: effort alone,
     * for the model in use; VOICE: voice; DECISION: decision (DecisionChoice's id). changed is false when nothing is to change
     * (two fit, none fits, nothing named): say tells why, as one short line, and close names the near ones.
     */
    public record Ask(Slot slot, SpokenModels.Offer offer, String effort, Voice voice, String decision, boolean changed, String say, List<String> close) {
        static Ask none() { return new Ask(Slot.NONE, null, "", null, "", false, "", List.of()); }
        public boolean asked() { return slot != Slot.NONE; }
    }

    /** A change asked for: a change verb, or a name said "…로" with 해·하자 after it or alone at the end. */
    private static final Pattern CHANGE = Pattern.compile("바꿔|바꾸|바꿀|바꿉|변경|전환|교체|골라|써\\s*(?:줘|봐|요)|쓰자|써$|로\\s*(?:해|하자|가자|부탁|할게)|로\\s*$|로요\\s*$|로\\s*[.!]\\s*$");
    /** A question about it, not a change: "디시전 바꿀 수 있어?", "목소리 어떻게 바꿔?". */
    private static final Pattern QUESTION = Pattern.compile("어떻게|뭐야|뭔데|뭐지|무슨|왜|수\\s*있|있어\\s*\\?|되나|돼\\s*\\?|될까|나요\\s*\\?|어디|방법");
    private static final Pattern DECISION = Pattern.compile("디시전|디시젼|디시즌|decision", Pattern.CASE_INSENSITIVE);
    private static final Pattern DECISION_OFF = Pattern.compile("꺼|끄|끈다|끌래|off|안\\s*써|쓰지\\s*마|빼\\s*(?:줘|자)|없이", Pattern.CASE_INSENSITIVE);
    private static final Pattern DECISION_ON = Pattern.compile("켜|다시\\s*써|on\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern AUTO = Pattern.compile("자동|알아서|auto", Pattern.CASE_INSENSITIVE);
    private static final Pattern GPT = Pattern.compile("gpt|지피티|쥐피티|지피트|챗지피티|오픈\\s*에이아이|openai|open\\s*ai", Pattern.CASE_INSENSITIVE);
    private static final Pattern GEMINI = Pattern.compile("gemini|제미나이|재미나이|잼미나이|제미니|재미니|재민이|제민이|구글", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOICE_WORD = Pattern.compile("목소리|보이스|voice|음색", Pattern.CASE_INSENSITIVE);
    /** Words that name the talk's model: without one, a name no offer has is not the talk's ("클로드로 바꿔" may mean anything). */
    private static final Pattern MODEL_WORD = Pattern.compile("음성\\s*모델|대화\\s*모델|모델|엔진|라이브|live|음성|생각", Pattern.CASE_INSENSITIVE);
    private static final Pattern LIVE_HANGUL = Pattern.compile("라이브|라입");
    private static final Pattern MALE = Pattern.compile("남자|남성|남자애|아저씨|오빠|형"), FEMALE = Pattern.compile("여자|여성|언니|누나");
    private static final Pattern OTHER = Pattern.compile("다른|딴|새로운");
    private static final Pattern BASIC = Pattern.compile("기본|원래");
    /** The words a voice sentence has around the name (not a voice's name, whatever they sound like). */
    private static final Set<String> AROUND = Set.of("목소리", "보이스", "음색", "바꿔", "바꿔줘", "바꿔요", "줘", "좀", "다른", "딴", "로", "으로", "해", "해줘", "변경", "변경해", "변경해줘",
        "이걸로", "그걸로", "저걸로", "이거", "그거", "저거", "너", "네", "니", "지금", "말고", "하자", "할게", "써", "써줘", "쓰자", "남자", "여자", "남성", "여성", "기본", "원래");

    /**
     * The words read against the talk: models (the talk's offers: Gemini Live models, GPT 음성, Grok 음성), current (the one in
     * use), voices (the voices of the engine in use) and voiceNow (the voice in use).
     */
    public static Ask read(String words, List<SpokenModels.Offer> models, SpokenModels.Offer current, List<Voice> voices, String voiceNow) {
        if (words == null || words.isBlank()) return Ask.none();
        String w = words.strip();
        boolean change = CHANGE.matcher(w).find(), question = QUESTION.matcher(w).find();
        if (DECISION.matcher(w).find()) return decision(w, change, question);
        if (VOICE_WORD.matcher(w).find() && (change || OTHER.matcher(w).find() && w.matches(".*(?:해|줘|하자)\\s*[.!]?$")) && !question) return voice(w, voices == null ? List.of() : voices, voiceNow == null ? "" : voiceNow);
        if (question || models == null || models.isEmpty()) return Ask.none();
        return model(w, models, current);
    }

    // ── 폰 조작 디시전 ──────────────────────────────────────────────────────────────

    private static Ask decision(String w, boolean change, boolean question) {
        boolean off = DECISION_OFF.matcher(w).find(), on = DECISION_ON.matcher(w).find(), auto = AUTO.matcher(w).find();
        if (question || !(change || off || on || auto)) return Ask.none();
        // Which AI: after the word 디시전 first ("디시전은 GPT로"), then before it ("GPT 디시전으로").
        Matcher at = DECISION.matcher(w); at.find();
        String after = w.substring(at.end()), before = w.substring(0, at.start());
        String id = off ? DecisionChoice.OFF : auto ? DecisionChoice.AUTO : family(after);
        if (id.isEmpty()) id = family(before);
        if (id.isEmpty() && on) id = DecisionChoice.AUTO;
        if (id.isEmpty()) return new Ask(Slot.DECISION, null, "", null, "", false, "폰 조작 디시전은 자동 · Gemini 디시전 · GPT 디시전 · 끔 중에서 골라 주세요", List.of("자동", "Gemini 디시전", "GPT 디시전", "끔"));
        String name = DecisionChoice.label(id);
        String say = DecisionChoice.OFF.equals(id) ? "폰 조작 디시전을 껐어요" : "폰 조작 디시전을 " + name + VoiceControl.ro(name) + " 바꿨어요";
        return new Ask(Slot.DECISION, null, "", null, id, true, say, List.of());
    }
    private static String family(String w) {
        Matcher g = GPT.matcher(w), m = GEMINI.matcher(w);
        boolean gpt = g.find(), gemini = m.find();
        if (gpt && gemini) return g.start() < m.start() ? DecisionChoice.GPT : DecisionChoice.GEMINI;
        return gpt ? DecisionChoice.GPT : gemini ? DecisionChoice.GEMINI : "";
    }

    // ── the voice ──────────────────────────────────────────────────────────────────

    private static Ask voice(String w, List<Voice> voices, String now) {
        if (voices.isEmpty()) return Ask.none();
        String lower = w.toLowerCase(Locale.ROOT);
        List<Voice> hit = new ArrayList<>();
        // Its name as written ("Kore", "kore로"), or said in Hangul ("코레로", "아오에데"), or its Korean name (한울, 햇살).
        List<String> tokens = new ArrayList<>();
        for (String t : lower.split("[\\s,.!?·]+")) if (!t.isBlank()) tokens.add(t);
        for (Voice v : voices) {
            String name = name(v);
            if (name.isEmpty()) continue;
            boolean found = false;
            for (String t : tokens) {
                String bare = bare(t);
                if (AROUND.contains(t) || AROUND.contains(bare)) continue;
                if (name.equalsIgnoreCase(bare) || name.equalsIgnoreCase(t)) found = true;
                else if (bare.matches("[가-힣]{1,8}") && name.matches("[a-z]{2,}") && soundsClose(bare, name)) found = true;
                else if (bare.matches("[가-힣]{2,8}") && v.label().startsWith(bare + " ")) found = true;
            }
            if (found) hit.add(v);
        }
        if (hit.size() == 1) return chosen(hit.get(0));
        if (hit.size() > 1) {
            List<String> close = new ArrayList<>(); for (Voice v : hit) if (close.size() < 3) close.add(display(v));
            return new Ask(Slot.VOICE, null, "", null, "", false, String.join(", ", close) + " 중 어느 목소리요?", close);
        }
        // No name: 기본 (the model's own), a man's or a woman's voice, or another one.
        if (BASIC.matcher(w).find()) for (Voice v : voices) if (v.id().isEmpty()) return chosen(v);
        Pattern kind = MALE.matcher(w).find() ? Pattern.compile("남성") : FEMALE.matcher(w).find() ? Pattern.compile("여성") : null;
        if (kind != null || OTHER.matcher(w).find()) {
            int from = 0; for (int i = 0; i < voices.size(); i++) if (voices.get(i).id().equals(now)) from = i;
            for (int k = 1; k <= voices.size(); k++) {
                Voice v = voices.get((from + k) % voices.size());
                if (v.id().equals(now) || v.id().isEmpty()) continue;
                if (kind == null || kind.matcher(v.label()).find()) return chosen(v);
            }
        }
        return new Ask(Slot.VOICE, null, "", null, "", false, "그 목소리는 지금 음성에 없어요 · 예: " + examples(voices, now), List.of());
    }
    /**
     * A voice's name said in Hangul: as SpokenModels hears model names, or with its consonants alike and its vowels anywhere
     * (퍽 for Puck, 코어 for Kore: Korean writes English vowels many ways), for a short name too.
     */
    static boolean soundsClose(String hangul, String latin) {
        if (SpokenModels.soundsLike(hangul, latin)) return true;
        String a = skeleton(SpokenModels.sound(SpokenModels.romanize(hangul))), b = skeleton(SpokenModels.sound(latin));
        return a.length() >= 3 && a.equals(b) && a.chars().filter(c -> c != 'V').count() >= 2;
    }
    private static String skeleton(String sound) { return sound.replaceAll("[aeiouy]+", "V"); }
    /** A voice's own name, in lower case: its id, or its label's first word ("한울"). */
    private static String name(Voice v) {
        if (!v.id().isBlank() && v.id().matches("[A-Za-z]+")) return v.id().toLowerCase(Locale.ROOT);
        String first = v.label().split("[ ·]", 2)[0];
        return first.toLowerCase(Locale.ROOT);
    }
    private static String bare(String t) { return t.replaceAll("(?:으로요|으로|로요|로|이요|요|를|을|는|은|이|가|랑|이랑|목소리|보이스|버전)+$", ""); }
    private static String display(Voice v) { String l = v.label().split(" · ", 2)[0]; return l.isBlank() ? "기본" : l; }
    private static String examples(List<Voice> voices, String now) {
        List<String> some = new ArrayList<>(); for (Voice v : voices) if (!v.id().isEmpty() && !v.id().equals(now) && some.size() < 3) some.add(display(v));
        return String.join(", ", some);
    }
    private static Ask chosen(Voice v) {
        String name = display(v);
        return new Ask(Slot.VOICE, null, "", v, "", true, name + " 목소리" + VoiceControl.ro("목소리") + " 바꿀게요", List.of());
    }

    // ── the voice model ────────────────────────────────────────────────────────────

    private static Ask model(String w, List<SpokenModels.Offer> models, SpokenModels.Offer current) {
        // 라이브 is Live (SpokenModels reads model names, not this word); Live said alone is Gemini's.
        String read = LIVE_HANGUL.matcher(w).replaceAll(" live ");
        if (read.toLowerCase(Locale.ROOT).contains("live") && !GPT.matcher(read).find() && !GEMINI.matcher(read).find() && !read.toLowerCase(Locale.ROOT).contains("grok") && !read.contains("그록"))
            read = "gemini " + read;
        SpokenModels.Result r = SpokenModels.match(read, models, current);
        boolean named = MODEL_WORD.matcher(w).find();
        return switch (r.kind()) {
            case NOT_ASKED -> Ask.none();
            case CHANGED -> new Ask(Slot.MODEL, r.offer(), r.effort(), null, "", true, "음성 모델을 " + r.say(), List.of());
            case EFFORT -> new Ask(Slot.DEPTH, r.offer(), r.effort(), null, "", true, r.say(), List.of());
            default -> {
                if (!named) yield Ask.none();
                List<String> close = new ArrayList<>(); for (SpokenModels.Offer o : r.close()) close.add(o.label());
                yield new Ask(Slot.MODEL, null, "", null, "", false, r.say(), new ArrayList<>(new LinkedHashSet<>(close)));
            }
        };
    }
}
