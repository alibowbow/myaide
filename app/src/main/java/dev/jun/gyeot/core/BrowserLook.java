package dev.jun.gyeot.core;

import java.util.regex.Pattern;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * look: the AI 브라우저 sees the page as a picture (준: "트레이딩뷰 조작실패"). On TradingView it read only the page's words
 * and answered "화면 텍스트의 수치만 읽을 수 있어서 캔들 모양이나 지표의 시각적 흐름은 직접 보지 못했습니다": a chart's
 * candles and indicator lines are drawn on a canvas, which no text holds. The engine reads the page and takes the tab's
 * picture; the picture goes with the planner's next request only (never into its history, step after step), and a click
 * with x and y in that picture's pixels presses a point on a drawing (a chart tool's two ends: BrowserEngine gives the click
 * the picture's size, content.js turns the point into the page's pixels). Also the two answers a task
 * does not end on: that it could not see the page when it could look, and the user's choices handed back to them when they
 * left those choices to it (준: "너 스스로 자유롭게 설정해서 분석", answered "어떤 지표를 추가할지 정해 주시거나…").
 */
public final class BrowserLook {
    private BrowserLook() {}
    public static final String ACTION = "look";
    /** The picture's longest side and its pixels at most: what Claude, GPT and Gemini take without shrinking it again. */
    public static final int LONG_SIDE = 1568;
    public static final long PIXELS = 1_150_000L;
    /** The size the tab's picture is sent at: as taken, or smaller (never larger) to fit LONG_SIDE and PIXELS, its shape kept. */
    public static int[] size(int width, int height) {
        if (width <= 0 || height <= 0) return new int[]{0, 0};
        double scale = Math.min(1.0, Math.min((double) LONG_SIDE / Math.max(width, height), Math.sqrt((double) PIXELS / ((double) width * height))));
        return new int[]{Math.max(1, (int) Math.round(width * scale)), Math.max(1, (int) Math.round(height * scale))};
    }
    /** How far (in the page's CSS pixels) a painted-over box reaches past the part it covers, and how far the picture's shape may be from the screen's. */
    static final double PAD = 6, SHAPE = 0.03;
    /**
     * Where a look's picture is painted over before it leaves the phone, in the picture's pixels (left, top, right, bottom): the
     * parts the read keeps from the AI (content.js masks: the login, code and captcha boxes, the password, code, card and account
     * fields, payment and sign-in windows), each a little wider. The picture showed them as drawn (a card number or a text
     * message's code typed into the page) though the words left them out. Empty when there is nothing to cover; null when they
     * cannot be placed for sure (no masks from the read, or a picture not of the screen's shape), and then no picture goes.
     */
    public static int[][] cover(JSONObject masks, int pictureWidth, int pictureHeight) {
        if (masks == null || pictureWidth <= 0 || pictureHeight <= 0) return null;
        org.json.JSONArray boxes = masks.optJSONArray("boxes");
        if (boxes == null) return null;
        if (boxes.length() == 0) return new int[0][];
        double width = masks.optDouble("width", 0), height = masks.optDouble("height", 0);
        if (!(width > 0) || !(height > 0)) return null;
        double sx = pictureWidth / width, sy = pictureHeight / height;
        if (Math.abs(sx - sy) > SHAPE * Math.max(sx, sy)) return null;
        int[][] painted = new int[boxes.length()][];
        for (int i = 0; i < boxes.length(); i++) {
            JSONObject box = boxes.optJSONObject(i);
            if (box == null) return null;
            double x = box.optDouble("x", Double.NaN), y = box.optDouble("y", Double.NaN), w = box.optDouble("w", Double.NaN), h = box.optDouble("h", Double.NaN);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !(w >= 0) || !(h >= 0)) return null;
            painted[i] = new int[]{
                clamp((int) Math.floor((x - PAD) * sx), pictureWidth), clamp((int) Math.floor((y - PAD) * sy), pictureHeight),
                clamp((int) Math.ceil((x + w + PAD) * sx), pictureWidth), clamp((int) Math.ceil((y + h + PAD) * sy), pictureHeight)};
        }
        return painted;
    }
    private static int clamp(int value, int most) { return Math.max(0, Math.min(most, value)); }
    /** The AIs whose requests carry a picture (Claude, GPT, Grok, Gemini, and NVIDIA's vision models); Antigravity's reads words only. */
    public static boolean sees(String brain) { return java.util.Set.of("claude", "gpt", "grok", "gemini", "nim", "openai").contains(brain); }
    /**
     * What the planner's next request carries of the last look: its picture, for an AI that takes one; null for one that reads
     * words only, which is told so (WORDS_ONLY) and never that a picture is attached (after a usage limit the step went on to
     * Antigravity, told to read the candles from an image it never got).
     */
    public static org.json.JSONArray files(JSONObject picture, String brain) { return picture == null || !sees(brain) ? null : new org.json.JSONArray().put(picture); }
    /** Said with a request that carries the picture. */
    public static final String ATTACHED = "The image attached to this message is the tab as drawn at your last look (its observation's picture gives its size). "
        + "Read what is drawn there (a chart's candles, indicator lines and levels) from it; a click's x and y are its pixels.";
    /** Said when the AI that decides the step reads words only: no picture goes to it. */
    public static final String WORDS_ONLY = "No picture is attached: this AI connection reads words only, so the picture from your look could not be given to it. "
        + "Go on from the page's words and elements; never describe a drawn part (a chart's candles, its lines) as if you had seen it, and say in your answer that it could not be looked at.";
    /** Said once at the end of a task whose look's picture could not go to its AI, after that AI's name ("Antigravity"). */
    public static final String WORDS_ONLY_SAID = "는 화면 그림을 받지 못해서, 그려진 부분(차트의 캔들·선 같은 것)은 보지 못하고 페이지 글로만 확인했어요.";
    /**
     * The answer of a task whose look's picture was withheld from its AI (one that reads words only: Antigravity, Groq), with
     * that said once at its end, unless the answer says it could not see the drawing already (blind). The planner is told so
     * too (WORDS_ONLY), but its answer may leave it out.
     */
    public static String wordsOnly(String answer, String ai) {
        String said = answer == null ? "" : answer.strip();
        if (ai == null || ai.isBlank() || blind(said)) return said;
        return (said.isEmpty() ? "" : said + "\n\n") + ai + WORDS_ONLY_SAID;
    }
    /**
     * Whose look's picture a task could not give to its AI: set when a picture is held back from one that reads words only
     * (Antigravity, Groq), cleared when a later look's picture reaches one that sees. The answer says so once (wordsOnly), and
     * only then: after a usage limit moved the task from Antigravity to GPT, GPT looked and answered from the candles, and the
     * answer still ended with "Antigravity는 화면 그림을 받지 못해서 … 보지 못하고 페이지 글로만 확인했어요".
     */
    public static final class Withheld {
        private String from = "";
        /** A look's picture was held back from brain. */
        public void heldBack(String brain) { from = brain == null ? "" : brain; }
        /** A look's picture reached an AI that sees it. */
        public void delivered() { from = ""; }
        /** The AI the last look's picture was held back from, none having reached a seeing one since; "" for none. */
        public String from() { return from; }
        /** The task's answer, with the words-only line once when the last look's picture reached no AI (name: the AI's name). */
        public String answer(String answer, java.util.function.UnaryOperator<String> name) { return from.isEmpty() ? (answer == null ? "" : answer) : wordsOnly(answer, name.apply(from)); }
    }
    /**
     * Takes the picture out of a look's result (the engine's picture_data, picture_mime, picture_width, picture_height): the
     * planner's next request carries it as an image, and the result keeps only its size and what it is for. null when the
     * look brought no picture (the result says why in look_failed).
     */
    public static JSONObject take(JSONObject observation) {
        if (observation == null) return null;
        String data = observation.optString("picture_data"), mime = observation.optString("picture_mime", "image/jpeg");
        int width = observation.optInt("picture_width"), height = observation.optInt("picture_height"), covered = observation.optInt("picture_covered");
        for (String key : new String[]{"picture_data", "picture_mime", "picture_width", "picture_height", "picture_covered"}) observation.remove(key);
        if (data.isEmpty() || width <= 0 || height <= 0) return null;
        put(observation, "picture", obj("width", width, "height", height, "note",
            "The picture of this tab as drawn now goes with your next step: read the drawn parts (a chart's candles, its indicator lines and their levels, colors, shapes) from it. "
                + "To press a point on a drawing element (drawing:true), click it by ref with x and y in this picture's pixels (0,0 is its top left)."
                + (covered > 0 ? " Grey boxes cover " + covered + " part" + (covered == 1 ? "" : "s") + " hidden from you (sign-in, code, card or payment fields and windows): never guess what is under them." : "")));
        return obj("id", "look", "name", "page.jpg", "mime", mime, "kind", WorkBook.IMAGE, "size", (long) data.length() * 3 / 4, "data", data);
    }
    // What a sentence is about when it says it could not see: the page's drawing. Words of a drawing only: not 화면, 선 (선택),
    // 색 (검색), 시각 (a time), line (online, timeline) or screen, which honest answers about a login or a search use.
    private static final Pattern DRAWN = Pattern.compile("(?i)캔들|봉\\s*(?:모양|차트)|차트|그래프|지표|이동\\s*평균|추세|시각적|그림|모양|흐름|패턴|색상|색깔|(?<![A-Za-z])(?:candle|chart|graph|indicator|moving\\s+average|trend|visual|picture|drawing|drawn|shape|pattern)");
    private static final Pattern CANNOT = Pattern.compile("(?i)보지\\s*못|볼\\s*수\\s*(?:가\\s*)?없|(?:확인|파악|판단)(?:하지|할\\s*수)\\s*(?:못|없|는\\s*없)|알\\s*수\\s*없|can(?:not|'t)\\s+(?:see|view)|unable\\s+to\\s+(?:see|view)|not\\s+able\\s+to\\s+see|no\\s+visual");
    private static final Pattern ONLY_WORDS = Pattern.compile("(?i)(?:텍스트|글자|문자|수치|숫자)[^.。!?\\n]{0,15}만\\s*(?:읽|볼|보|확인|알)|only\\s+(?:read|see)\\s+the\\s+(?:page'?s?\\s+)?(?:text|numbers|words)");
    /** The page the task is on draws much of what it shows (drawn: a chart's canvas, a map) or has a drawing element on it. */
    public static boolean drawnPage(JSONObject observation) {
        if (observation == null) return false;
        if (observation.has("drawn")) return true;
        org.json.JSONArray elements = observation.optJSONArray("elements");
        for (int i = 0; elements != null && i < elements.length(); i++) if (elements.optJSONObject(i) != null && elements.optJSONObject(i).optBoolean("drawing")) return true;
        return false;
    }
    /** The answer says it could not see what the page draws (a chart's candles, its lines): the task looks first instead. */
    public static boolean blind(String answer) {
        if (answer == null) return false;
        for (String sentence : answer.split("[.。!?！？\\n]")) {
            if (ONLY_WORDS.matcher(sentence).find()) return true;
            if (DRAWN.matcher(sentence).find() && CANNOT.matcher(sentence).find()) return true;
        }
        return false;
    }
    private static final Pattern LEFT = Pattern.compile("(?i)자유롭게|자유로이|알아서|마음대로|맘대로|임의로|스스로|좋을\\s*대로|원하는\\s*대로|(?:네|니|너)가\\s*(?:골라|고르|정해|정하|판단|선택)|(?<![A-Za-z])(?:you\\s+decide|your\\s+(?:own\\s+)?choice|up\\s+to\\s+you|as\\s+you\\s+see\\s+fit|freely)(?![A-Za-z])");
    /** The user left the choices to the AI ("너 스스로 자유롭게 설정해서", "알아서", "네가 골라"). */
    public static boolean leftToAgent(String userWords) { return userWords != null && LEFT.matcher(userWords).find(); }
    // A question of what to choose, not a courtesy at the end of a finished answer ("더 궁금한 점이 있으면 알려 주세요", "다른 곡을
    // 원하시면 말씀해 주세요", "Let me know if you need anything else": each reopened a finished task when it said 알아서).
    private static final Pattern HANDS_BACK = Pattern.compile("(?i)(?:정해|골라|선택해|지정해|결정해)\\s*주(?:시|세)|원하시는\\s*(?:지표|설정|방식|기간|종류)\\s*(?:을|를)?\\s*(?:알려|말씀|정해|골라)|(?:어떤|어느|무슨)\\s*[^.。?？\\n]{0,40}(?:할지|원하시는지|좋을지|[가-힣]까요\\s*[?？])|(?:하라고|진행하라고)\\s*하시면|(?:진행|추가|변경|설정)할지|(?<![A-Za-z])(?:which\\s+(?:one|indicator|setting|option|timeframe)s?\\s+(?:do|would|should)\\s+(?:you|I)|let\\s+me\\s+know\\s+which|please\\s+(?:choose|pick|tell\\s+me\\s+which))");
    /** The answer asks the user to choose what to do next ("어떤 지표를 추가할지 정해 주시거나", "진행할지 알려주세요"). */
    public static boolean handsBack(String answer) { return answer != null && HANDS_BACK.matcher(answer).find(); }
    /**
     * Why a task's done answer goes back to its planner instead of ending the task, or "" when it ends it: on a page that draws
     * (drawn: drawnPage), it says it could not see what the page draws though this AI could look and it did not (LOOK_FIRST), or
     * it hands back choices the user's own words left to it (DECIDE). Each once per instruction (blindSent, choiceSent): a
     * second such answer ends the task. An honest blocked answer on a page of words ("로그인 화면이 나와 주문 내역을 확인할 수
     * 없어요") ends it as it is.
     */
    public static String sendBack(String answer, String userWords, String brain, boolean looked, boolean drawn, boolean blindSent, boolean choiceSent) {
        if (!blindSent && !looked && drawn && sees(brain) && blind(answer)) return LOOK_FIRST;
        if (!choiceSent && leftToAgent(userWords) && handsBack(answer)) return DECIDE;
        return "";
    }
    /** Told when an answer says it could not see the page while it could look. */
    public static final String LOOK_FIRST = "Not done yet: your answer says you could not see what the page draws, but you can. Use look: it gives you a picture of the tab "
        + "(a chart's candles, its indicator lines and levels, colors, shapes). Read them from that picture and answer from it; never say you cannot see the page's drawing without looking. "
        + "If something else truly blocks the task (a sign-in, a control that does not work), finish blocked and say what you tried, where, and what stopped it.";
    /** Told when an answer hands back choices the user left to the AI. */
    public static final String DECIDE = "Not done yet: the user left these choices to you. Decide them yourself (common, sensible settings: on a price chart, for example, "
        + "moving averages such as 20 and 60, Bollinger Bands, RSI or MACD and a timeframe that fits), carry them out on the page, look at the result, "
        + "then answer with what you set, why, and what you found. Do not ask the user to choose. Only when a step truly cannot be done, finish blocked "
        + "and say what you tried, on which site and control, and what stopped it.";
}
