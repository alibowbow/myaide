package dev.jun.gyeot.core;

import java.util.regex.Pattern;

/**
 * 음성조작's 맡기기 (준's drive, 2026-12-04 22:12: "트레이딩뷰의 실스크 차트 분석해 줘" was Decision ignore 32%, then Nemotron Ultra
 * thought 19.8 s and ignored it too, and nothing at all was said; 준: "이런 경우 트레이딩뷰 mcp로 laes 데이터 받아서 분석하던지 Ai브라우저로
 * 트뷰를 열어서 분석하던지 한 뒤 요약해서 브리핑 해줘야하는데", "모든 폰유즈가 유기적으로 … 들퍼레앱 기능을 음성지시로만 다 실행할 수 있게",
 * "운전할때 요청을 해도 아예 반응이 없는 경우들이 많아"). A request to the phone that no one tool does (a chart or a stock analyzed,
 * quotes, news, weather, something looked up or summed up, the app's own work: 작업창, 연구실, the AI browser) is handed to the main
 * chat's AI, which has every connected service (a TradingView connector, web search, the browser, the app's jobs); it is said at
 * once that it was taken, and the answer comes back as a short spoken briefing (the whole answer stays in 메인 대화). Here, with no
 * phone: whether words may be handed over while music plays, the words said at once, the main chat's note, the answer made fit
 * for the ear, and the words that stop a briefing. Plain Java (tools/VoiceControlRegression).
 */
public final class VoiceBrief {
    private VoiceBrief() {}

    /** The act the judge picks for it ({"act":"ask","request":…}) and the tool it becomes. */
    public static final String TOOL = "ask";

    /**
     * Words that hand the app's AI a piece of work: they ask to analyze, look up, sum up or brief, they name what is looked up
     * (a chart, quotes, news, weather …), or a place of the app that does it. While something plays and the voice is not known
     * to be the owner's, only these are handed over: a song asks "알려 줘", "말해 줘", "어때" all the time.
     */
    private static final Pattern ASKS = Pattern.compile("분석|조사|검색|알아\\s*봐|찾아\\s*봐|요약|정리해|브리핑|설명해|비교해|뉴스|날씨|시세|주가|차트|환율|지수|실적|종목|코인|비트코인"
        + "|트레이딩\\s*뷰|트뷰|들퍼레|메인\\s*대화|작업창|연구실|브라우저|메타\\s*레이더|마이튜브|에이전트|(?i:tradingview|chatgpt|gpt|claude|gemini)");

    /**
     * Words that ask for something found out or told (분석, 브리핑, 뉴스, 어때, 얼마, 왜, a question mark …). Only these go to the main
     * chat; an order with none of them is the phone's or the AI 브라우저's (order).
     */
    private static final Pattern INFO = Pattern.compile("분석|조사|검색|알아\\s*봐|찾아\\s*봐|요약|정리|브리핑|설명|비교|뉴스|날씨|시세|주가|환율|지수|실적|어때|어떻|뭐야|뭔지|뭐가|무엇|얼마|몇|언제|어디|왜|알려|말해|읽어|[?？]|(?:까|까요|니|나요|냐)$");
    /**
     * Whether the words are an order asking for no answer ("AI 브라우저 틀어줘.", "와치리스트 들어가죠", "탭 하나 새로 띄워 줘"): never
     * handed to the main chat (준: "퍼레 대화창으로 넘어가는거 없애줘"), done on the phone or in the AI 브라우저 instead.
     */
    public static boolean order(String words) {
        if (words == null || words.isBlank()) return false;
        String w = words.strip().replaceAll("[.!。]+$", "").strip();
        // "…들어가 줄래?" asks for it to be done, not for an answer.
        if (w.matches("(?s).*(?:줄래|줄래요|줘|줘요|주세요|주실래요|줄\\s*수\\s*있어)\\s*[?？]+$")) w = w.replaceAll("[?？]+$", "").strip();
        return VoiceWords.ordered(w) && !INFO.matcher(w).find();
    }
    /** Whether the words name work for the AI (see ASKS). */
    public static boolean asks(String words) { return words != null && ASKS.matcher(words).find(); }

    /**
     * Whether a hand-over is dropped quietly: something plays, the voice was not checked to be the owner's, and the words name no
     * work for the AI (a lyric "말해 줘 너의 마음을" is no question for the main chat). Otherwise it goes: in a quiet car, or said by
     * the voice enrolled in 내 목소리만 듣기, a question for the AI is 준's.
     */
    public static boolean dropped(String words, boolean playing, boolean ownerSure) {
        return playing && !ownerSure && !asks(words);
    }

    /**
     * Whether the words ask again what a hand-over still being answered asks (2026-12-05 12:44: four hand-overs of "와치리스트 켜
     * 줘" said four ways within 35 s): most of their letter pairs are the same, spaces and marks aside. Not handed over again.
     */
    public static boolean again(String pending, String words) {
        java.util.List<String> a = pairs(pending), b = pairs(words);
        if (a.isEmpty() || b.isEmpty()) return false;
        java.util.List<String> left = new java.util.ArrayList<>(b); int same = 0;
        for (String p : a) if (left.remove(p)) same++;
        return 2.0 * same / (a.size() + b.size()) >= 0.6;
    }
    private static java.util.List<String> pairs(String words) {
        String t = VoiceControl.flat(words).replaceAll("(?:해|해줘|줘|줘요|주세요|봐)$", "");
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < t.length(); i++) out.add(t.substring(i, i + 2));
        return out;
    }
    /** Said when the words ask what is already being looked up. */
    public static final String ALREADY = "앞의 부탁을 알아보는 중이에요 · 끝나면 말씀드릴게요";

    /** Said at once when no line of the judge's fits (it never claims the work done). */
    public static final String TAKEN = "알아볼게요";
    /** Added to what is said at once: the answer will be said when it comes. */
    public static final String LATER = "끝나면 말씀드릴게요";
    private static final Pattern DONE = Pattern.compile("(?:했|었|았|였|봤|켰|냈|줬|넣었)어요[.!]?$|(?:습니다|했다|끝)[.!]?$");

    /**
     * What is said at once (bubble and voice): the judge's line when it says what will be done ("LAES 차트 볼게요"), never a line
     * that says it is done already, then that the answer comes later.
     */
    public static String ack(String said) {
        String s = said == null ? "" : said.strip().replaceAll("[.!。]+$", "");
        if (s.isEmpty() || s.length() > 40 || DONE.matcher(s).find()) s = TAKEN;
        return s + " · " + LATER;
    }

    /**
     * The main chat's note for a spoken hand-over (with its instructions only: the question stays the owner's words as heard).
     * judged: the judge's reading of them, names fixed by sound ("" none), a hint and never the user's words.
     */
    public static String note(String judged, String heard) {
        String reading = judged == null ? "" : judged.strip();
        boolean same = reading.isEmpty() || VoiceControl.flat(reading).equals(VoiceControl.flat(heard));
        return " This message was spoken to the phone's voice control (음성조작) while the user drives; your answer is read aloud to them and they cannot look at the screen."
            + " Do the request now with what this conversation offers: a connector such as TradingView for charts, quotes and indicators, web search for news and facts,"
            + " the browser (browser_tasks) to open a site and read it when no connector gives the data, and the app's own jobs when they are offered (work_job for a long task, research_job, schedule_job, when_event)."
            + " Do not ask anything back and do not tell the user to tap or open anything."
            + " The browser's tab is not the phone's screen: when the words only ask to press, open or show something in an app on the phone (a tab, a button, a list), do not do it in the browser"
            + " and do not talk about the phone's screen; give only what the user would see there if a connector has it (the watchlist's names, a chart's numbers)."
            + " Speech recognition may have misheard names: read them by how they sound (실스크 → SEALSQ, ticker LAES; 엔비디아 → NVDA; 트뷰 → TradingView)"
            + (same ? "" : "; the voice control read the words as \"" + reading.replace('"', '\'') + "\" (its reading, not the user's words)") + "."
            + " Write only a short spoken briefing in Korean for the ear, every word of it heard while driving: 2 or 3 short plain sentences, the conclusion first, then the one or two numbers that matter (rounded);"
            + " no greeting, no restating the question, no offer of more help, no markdown, headings, lists, tables, links, source names in brackets or emoji. If you could not get the data, say so in one sentence.";
    }

    /**
     * The briefing read aloud at most this long (characters), cut at a sentence's end with nothing added (준: "너무 말이 많아",
     * "귀가 아퍼": 700 and "나머지는 메인 대화에 있어요" after it); the whole answer is in 메인 대화.
     */
    public static final int SPOKEN = 300;
    /** The bubble's line of a briefing at most this long. */
    public static final int SHOWN = 90;
    /** How long the briefing's line stays in the bubble (it is read aloud meanwhile). */
    public static final long SHOWN_MS = 12_000;
    /** The answer as it is said: Markdown, links and tables made speech (SpeechText), whole sentences up to SPOKEN, nothing added. */
    public static String spoken(String answer) {
        String s = SpeechText.speakable(answer).replaceAll("\\s*\\n+\\s*", " ").replaceAll("\\s{2,}", " ").strip();
        if (s.length() <= SPOKEN) return s;
        int cut = -1;
        for (int i = Math.min(s.length(), SPOKEN) - 1; i > SPOKEN / 3; i--) {
            char c = s.charAt(i);
            if ((c == '.' || c == '?' || c == '!' || c == '。') && (i + 1 >= s.length() || Character.isWhitespace(s.charAt(i + 1)))) { cut = i + 1; break; }
        }
        return cut > 0 ? s.substring(0, cut) : s.substring(0, SPOKEN).strip() + "…";
    }
    /** The bubble's line: the briefing's start. */
    public static String shown(String spoken) {
        String s = spoken == null ? "" : spoken.strip();
        return s.length() <= SHOWN ? s : s.substring(0, SHOWN).strip() + "…";
    }

    /** Said when the main chat could not answer: why, short. */
    public static String failed(String why) {
        String w = why == null ? "" : why.strip().replaceAll("\\s+", " ");
        if (w.length() > 60) w = w.substring(0, 60).strip() + "…";
        return "알아보지 못했어요" + (w.isEmpty() ? "" : " · " + w);
    }
    /** Said once when the answer takes long (STILL_MS), so a silent wait is not taken for nothing heard. */
    public static final String STILL = "아직 알아보는 중이에요 · 끝나면 말씀드릴게요";
    public static final long STILL_MS = 45_000;

    private static final Pattern HUSH = Pattern.compile("(?:이제|아|자)?(?:그만|그만해|그만해요|그만해줘|그만읽어|됐어|됐어요|멈춰|멈춰줘|조용히|조용히해|조용|스톱|stop|그만말해|이제됐어)$");
    /**
     * Whether words heard while a briefing is read stop it: a bare 그만 · 됐어 · 멈춰 · 조용히 (the briefing's own voice comes back
     * through the microphone as whole sentences, never one word), or one glued after a piece of that voice (the recognizer
     * hears both) when the whole is not itself a piece of it ("…상승세가 멈춰" read aloud is in what it says).
     */
    public static boolean stops(String heard, String saying) {
        String h = VoiceControl.flat(heard);
        if (h.isEmpty()) return false;
        java.util.regex.Matcher m = HUSH.matcher(h);
        if (!m.find()) return false;
        String before = h.substring(0, m.start());
        if (before.isEmpty()) return true;
        String said = saying == null ? "" : VoiceControl.flat(saying);
        return before.length() >= 4 && said.contains(before) && !said.contains(h);
    }
}
