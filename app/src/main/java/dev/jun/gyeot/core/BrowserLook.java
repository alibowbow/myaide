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
    /** The AIs whose requests carry a picture (Claude, GPT, Grok, Gemini, and NVIDIA's vision models); Antigravity's reads words only. */
    public static boolean sees(String brain) { return java.util.Set.of("claude", "gpt", "grok", "gemini", "nim").contains(brain); }
    /**
     * Takes the picture out of a look's result (the engine's picture_data, picture_mime, picture_width, picture_height): the
     * planner's next request carries it as an image, and the result keeps only its size and what it is for. null when the
     * look brought no picture (the result says why in look_failed).
     */
    public static JSONObject take(JSONObject observation) {
        if (observation == null) return null;
        String data = observation.optString("picture_data"), mime = observation.optString("picture_mime", "image/jpeg");
        int width = observation.optInt("picture_width"), height = observation.optInt("picture_height");
        for (String key : new String[]{"picture_data", "picture_mime", "picture_width", "picture_height"}) observation.remove(key);
        if (data.isEmpty() || width <= 0 || height <= 0) return null;
        put(observation, "picture", obj("width", width, "height", height, "note",
            "The picture of this tab as drawn now goes with your next step: read the drawn parts (a chart's candles, its indicator lines and their levels, colors, shapes) from it. "
                + "To press a point on a drawing element (drawing:true), click it by ref with x and y in this picture's pixels (0,0 is its top left)."));
        return obj("id", "look", "name", "page.jpg", "mime", mime, "kind", WorkBook.IMAGE, "size", (long) data.length() * 3 / 4, "data", data);
    }
    // What a sentence is about when it says it could not see: the page's drawing.
    private static final Pattern DRAWN = Pattern.compile("(?i)캔들|봉|차트|그래프|지표|이동평균|추세|선|라인|모양|흐름|패턴|화면|그림|이미지|시각|색|candle|chart|graph|indicator|line|shape|visual|image|picture|screen|pattern");
    private static final Pattern CANNOT = Pattern.compile("(?i)보지\\s*못|볼\\s*수\\s*(?:가\\s*)?없|(?:확인|파악|판단)(?:하지|할\\s*수)\\s*(?:못|없|는\\s*없)|알\\s*수\\s*없|can(?:not|'t)\\s+(?:see|view)|unable\\s+to\\s+(?:see|view)|not\\s+able\\s+to\\s+see|no\\s+visual");
    private static final Pattern ONLY_WORDS = Pattern.compile("(?i)(?:텍스트|글자|문자|수치|숫자)[^.。!?\\n]{0,15}만\\s*(?:읽|볼|보|확인|알)|only\\s+(?:read|see)\\s+the\\s+(?:page'?s?\\s+)?(?:text|numbers|words)");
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
    private static final Pattern HANDS_BACK = Pattern.compile("(?i)(?:정해|골라|선택해|지정해|결정해)\\s*주(?:시|세)|알려\\s*주(?:시면|세요|십시오)|말씀해\\s*주(?:시면|세요)|원하시는\\s*(?:지표|설정|것|방식)|(?:어떤|어느)\\s*[^.。?？\\n]{0,40}(?:할지|추가할지|원하시|좋을지)|(?:하라고|진행하라고)\\s*하시면|진행할지|(?<![A-Za-z])(?:which\\s+(?:one|indicator|setting|option)s?\\s+(?:do|would)\\s+you|let\\s+me\\s+know\\s+(?:which|what|if)|please\\s+(?:choose|pick|tell\\s+me\\s+which))");
    /** The answer asks the user to choose what to do next ("어떤 지표를 추가할지 정해 주시거나", "진행할지 알려주세요"). */
    public static boolean handsBack(String answer) { return answer != null && HANDS_BACK.matcher(answer).find(); }
    /**
     * Why a task's done answer goes back to its planner instead of ending the task, or "" when it ends it: it says it could not
     * see what the page draws though this AI could look and it did not (LOOK_FIRST), or it hands back choices the user's own
     * words left to it (DECIDE). Each once per instruction (blindSent, choiceSent): a second such answer ends the task.
     */
    public static String sendBack(String answer, String userWords, String brain, boolean looked, boolean blindSent, boolean choiceSent) {
        if (!blindSent && !looked && sees(brain) && blind(answer)) return LOOK_FIRST;
        if (!choiceSent && leftToAgent(userWords) && handsBack(answer)) return DECIDE;
        return "";
    }
    /** Told when an answer says it could not see the page while it could look. */
    public static final String LOOK_FIRST = "Not done yet: your answer says you could not see what the page draws, but you can. Use look: it gives you a picture of the tab "
        + "(a chart's candles, its indicator lines and levels, colors, shapes). Read them from that picture and answer from it. Never say you cannot see the page.";
    /** Told when an answer hands back choices the user left to the AI. */
    public static final String DECIDE = "Not done yet: the user left these choices to you. Decide them yourself (common, sensible settings: on a price chart, for example, "
        + "moving averages such as 20 and 60, Bollinger Bands, RSI or MACD and a timeframe that fits), carry them out on the page, look at the result, "
        + "then answer with what you set, why, and what you found. Do not ask the user to choose. Only when a step truly cannot be done, finish blocked "
        + "and say what you tried, on which site and control, and what stopped it.";
}
