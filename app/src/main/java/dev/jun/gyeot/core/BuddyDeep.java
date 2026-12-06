package dev.jun.gyeot.core;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 퍼레's two brains in a voice turn (준, 2026-12-06: "말하자 말자 대답하는 … 인텔리전스보이스", "반사두뇌 아이디어 괜춘", "안티그래비티
 * 없애고 내가 선택한 모델로 바로 적용"). The reflex brain (Groq · NVIDIA, under a second) answers every turn with its tools; the
 * brain the user chose for 퍼레 answers only what needs thinking (why, how, explain, recommend, compare …), the reflex saying a
 * first short reaction meanwhile so the wait is not silent. Pure Java.
 */
public final class BuddyDeep {
    private BuddyDeep() {}

    /**
     * Tool groups (BuddyTools.groups) whose words ask for a thing done on the phone: the reflex brain's, with its tools ("근처 맛집
     * 추천해 줘" is a search of places, "알람 어떻게 맞춰" an alarm). Not plan, jobs or 퍼레's own: their words ("생일", "분석") are
     * as often in a question to think about, and the chosen brain can still write a thing to do (할일).
     */
    static final Set<String> ACTS = Set.of("apps", "media", "time", "places", "talk", "device");
    /** Words that ask for thought: a reason, a way, an explanation, advice, a comparison, a meaning, who or what something is. */
    private static final Pattern THINK = Pattern.compile("왜|어째서|어떻게|설명|가르쳐|추천|비교|차이|의미|뜻이|무슨\\s*뜻|원리|역사|요약|정리해|"
        + "생각해|의견|조언|방법|이유|장단점|어떤\\s*게|뭐가\\s*(?:더\\s*)?(?:좋|나)|분석|누구야|누군지|누구였|뭐야\\s*[?？]|뭔데");
    /** Shorter than this (letters, no spaces) is a quick exchange however it is worded ("왜?", "어때?"). */
    static final int SHORTEST = 6;

    /**
     * Whether the chosen brain answers these words (groups: BuddyTools.groups of the words alone): they ask for thought and no
     * thing to do. Chat, a reaction, a short line, and anything with a tool to use stay the reflex brain's.
     */
    public static boolean wants(String said, Set<String> groups) {
        if (said == null) return false;
        String compact = said.replaceAll("\\s+", "");
        if (compact.codePointCount(0, compact.length()) < SHORTEST) return false;
        if (groups != null) for (String g : groups) if (ACTS.contains(g)) return false;
        return THINK.matcher(said).find();
    }

    /**
     * What the reflex brain is told for its first reaction while the chosen brain thinks: one short sentence, no answer in it
     * (the chosen brain's comes right after and would be contradicted), nothing to do.
     */
    public static final String LEAD = "\n\n[이번 차례] 이 말은 생각이 필요한 질문이라 깊은 답은 곧 네가 이어서 말한다. 지금은 첫 반응 한 문장만 해: "
        + "15자 안팎, 질문을 짧게 받아 주거나 감탄·공감만. 답의 내용·사실·숫자·결론·추측은 하나도 말하지 마. 할일 줄 없이, 같은 말 되풀이 없이.";
    /** What the chosen brain is told when the reflex brain's first reaction went before it. */
    public static final String AFTER_LEAD = "\n\n[이번 차례] 방금 짧은 첫 반응이 먼저 나갔다. 인사·맞장구·되묻기 없이 바로 답의 본론부터 말해.";
    /** How long the first reaction may take (ms); later, or after the chosen brain's first sentence, it is not said. */
    public static final long LEAD_MS = 2_500;
}
