package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 대사 공장 (퍼레 두뇌 2.0 3단계, "AI가 새 대사와 조건을 한꺼번에 지어요. 검사를 통과한 것만 쌓여요"): a free model writes new
 * lines for 퍼레's own moments (playing alone, a tap, coming back, strolling, a play ended), each with the conditions it holds
 * in (the hour, the weather, a strong need, what the user is like), in 퍼레's voice; only those that keep its rules are kept:
 * known moments and tags, short, no money, chores, unasked cheering, questions about what 퍼레 cannot know, made-up events
 * ("어제 우리 같이 …"), "기억해 둘게", web addresses or names, and none it already has. The home screen adds them to talk.js'
 * pools (TALK.add, which holds them to the same rules again). Pure Java.
 */
public final class LineFactory {
    private LineFactory() {}
    public static final List<String> MOMENTS = List.of("solo", "tap", "back", "roam", "done");
    public static final Set<String> TAGS = Set.of("dawn", "morning", "lunch", "afternoon", "evening", "night", "weekday", "weekend", "mon", "fri",
        "spring", "summer", "autumn", "winter", "rain", "snow", "cold", "hot", "clear", "cloudy", "charging", "music", "fond", "bored",
        "need-bored", "need-sleepy", "need-curious", "need-fond", "need-playful",
        "you-cat", "you-dog", "you-coffee", "you-workout", "you-student", "you-worker", "you-gamer", "you-music", "you-cook");
    public static final int MOST = 30, KEEP = 300, AT_ONCE = 24;
    public static final String PROMPT = """
        너는 '퍼레'의 대사 작가야. 퍼레는 휴대폰 홈 화면에 사는 귀엽고 다정한 작은 로봇 친구야. 친근한 반말로, 짧게(30자 이내) 말해.
        사용자를 부를 때는 {t}라고 써(앱이 호칭으로 바꿔).
        순간(pool): solo=혼자 놀다가 하는 혼잣말, tap=사용자가 퍼레를 톡 건드렸을 때, back=사용자가 한참 만에 돌아왔을 때, roam=홈 화면을 산책하며, done=놀이를 마치고.
        조건(tags, 쉼표로, 없어도 됨): 시간(dawn morning lunch afternoon evening night), 요일(weekday weekend mon fri), 계절(spring summer autumn winter),
        날씨(rain snow cold hot clear cloudy), 휴대폰(charging music), 퍼레 마음(fond bored), 퍼레의 강한 욕구(need-bored need-sleepy need-curious need-fond need-playful),
        사용자 특징(you-cat you-dog you-coffee you-workout you-student you-worker you-gamer you-music you-cook).
        규칙: 돈·가격·주식·코인 이야기 금지. 청소·정리·삭제·업데이트 같은 집안일 잔소리 금지. 묻지 않은 응원('화이팅', '힘내')·'쉬어' 금지.
        사용자가 뭘 먹었는지·했는지·어디 갔었는지 묻지 마. 함께 한 적 없는 일을 지어내지 마('어제 우리 같이…'). '기억해 둘게' 금지. 이모지·주소 없이.
        이미 있는 대사와 비슷한 말은 쓰지 마. 조건에 딱 맞는, 그 상황에서만 나올 말이면 더 좋아.
        JSON만 답해: {"lines":[{"pool":"solo","tags":"need-bored,rain","text":"빗소리 세면서 노는 중"}]}""";

    /**
     * The request: how many to write, and lines 퍼레 has so new ones are not the same: 60 taken evenly from all of them (the
     * first 60 were only talk.js' opening lines and never one made before).
     */
    public static String input(List<String> have, int count) {
        StringBuilder out = new StringBuilder("새 대사 ").append(Math.max(1, Math.min(AT_ONCE, count))).append("개를 써 줘. 순간마다 고르게, 조건 있는 대사를 절반 넘게.\n이미 있는 대사(이것과 비슷한 말 금지):\n");
        int step = Math.max(1, (have.size() + 59) / 60);
        for (int i = 0, n = 0; i < have.size() && n < 60; i += step, n++) out.append("- ").append(have.get(i)).append('\n');
        return out.toString();
    }

    private static final Pattern MONEY = Pattern.compile("코인|주식|시세|월급|용돈|투자|가격|(?:^|\\s)돈(?:\\s|이|을|은|$)");
    private static final Pattern CHORES = Pattern.compile("청소|삭제|백업|용량|저장\\s*공간|업데이트|파일|정리해");
    private static final Pattern NAG = Pattern.compile("힘\\s*내|화이팅|파이팅|쉬어|푹\\s*쉬|무리\\s*하지");
    private static final Pattern UNKNOWABLE = Pattern.compile("(?:뭐\\s*먹었|뭐\\s*했어|어디\\s*갔었|뭐\\s*찾았|오늘\\s*어땠)");
    private static final Pattern MADE_UP = Pattern.compile("(?:어제|아까|지난번|저번)\\s*(?:에)?\\s*(?:우리|같이|너랑|\\{t\\}랑|네가|\\{t\\}가)|함께\\s*했던|같이\\s*했던");
    private static final Pattern FAKE_MEMORY = Pattern.compile("기억해\\s*둘게|기억할게|기억해\\s*놓을게|잊지\\s*않을게");
    private static final Pattern NOT_PLAIN = Pattern.compile("https?://|www\\.|[A-Za-z]{4,}|\\{(?!t\\})|[\\p{So}\\p{Cs}]");
    /** Why a written line may not be kept ("" when it may), its text and tags as written. */
    public static String refused(String pool, String tags, String text, Set<String> have) {
        String t = text == null ? "" : text.strip();
        if (!MOMENTS.contains(pool)) return "모르는 순간";
        for (String tag : split(tags)) if (!TAGS.contains(tag)) return "모르는 조건: " + tag;
        int length = t.codePointCount(0, t.length());
        if (length < 3 || length > MOST) return "길이";
        if (NOT_PLAIN.matcher(t).find()) return "주소·영어·기호";
        if (MONEY.matcher(t).find()) return "돈";
        if (CHORES.matcher(t).find()) return "집안일";
        if (NAG.matcher(t).find()) return "응원·쉬어";
        if (UNKNOWABLE.matcher(t).find()) return "알 수 없는 걸 물음";
        if (MADE_UP.matcher(t).find()) return "지어낸 일";
        if (FAKE_MEMORY.matcher(t).find()) return "기억 약속";
        if (pool.equals("back") && t.matches("(?s).*[?？]\\s*[~!]*$")) return "돌아올 때 질문";
        String plain = t.replaceAll("[\\s.,!?~…]", "");
        for (String h : have) if (h.replaceAll("[\\s.,!?~…]", "").equals(plain)) return "이미 있음";
        return "";
    }
    /**
     * The lines kept from a model's answer, each "pool|tags|text" (tags may be empty), none twice and none already in have
     * (each line's text, tags left out).
     */
    public static List<String> kept(String answer, Set<String> have) {
        List<String> out = new ArrayList<>(); Set<String> seen = new LinkedHashSet<>(have == null ? Set.of() : have);
        JSONArray lines;
        try { String a = answer == null ? "" : answer; int at = a.indexOf('{'), end = a.lastIndexOf('}'); lines = new JSONObject(at >= 0 && end > at ? a.substring(at, end + 1) : "{}").optJSONArray("lines"); }
        catch (Exception unreadable) { return out; }
        for (int i = 0; lines != null && i < lines.length() && out.size() < AT_ONCE; i++) {
            JSONObject l = lines.optJSONObject(i); if (l == null) continue;
            String pool = l.optString("pool").strip(), tags = String.join(",", split(l.optString("tags"))), text = l.optString("text").strip();
            if (!refused(pool, tags, text, seen).isEmpty()) continue;
            seen.add(text); out.add(pool + "|" + tags + "|" + text);
        }
        return out;
    }
    /** The kept lines with new ones added, the newest KEEP. */
    public static JSONArray merged(JSONArray old, List<String> fresh) {
        JSONArray out = new JSONArray(); List<String> all = new ArrayList<>();
        for (int i = 0; old != null && i < old.length(); i++) { String s = old.optString(i); if (!s.isBlank() && !all.contains(s)) all.add(s); }
        for (String s : fresh) if (!all.contains(s)) all.add(s);
        for (String s : all.subList(Math.max(0, all.size() - KEEP), all.size())) out.put(s);
        return out;
    }
    private static List<String> split(String tags) {
        List<String> out = new ArrayList<>();
        for (String t : (tags == null ? "" : tags).split("[,\\s]+")) { String x = t.strip().toLowerCase(java.util.Locale.ROOT); if (!x.isEmpty() && !out.contains(x)) out.add(x); }
        return out;
    }
}
