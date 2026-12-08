package dev.jun.gyeot.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A chart's words as a recognizer mishears them (준, 2026-12-06 05:37 with TradingView in front: "일봉으로 바꿔줘" was written
 * "일본어로 바꿔줘", 디시전 took it for a request to the main chat and the phone job went looking for Japanese; 준: "일봉으로
 * 바꿔줘를 일본으로 바꿔줘;;;"). Gemini Transcribe Live takes a language and nothing else (no phrase hints: an unknown field
 * closes the connection), so the phone reads the words again: with a chart or trading app in front, an order whose
 * candle word came out as a country or a book (일본·일본어, 주본, 월본, 5분본 …) means the candle (일봉, 주봉, 월봉, 5분봉), and the
 * phone job is told the interval as the chart writes it (1D, 1W, 1M, 5m …). Anywhere else, or when the words name a market,
 * a language or a translation, nothing changes.
 */
public final class ChartWords {
    private ChartWords() {}

    /** Apps that draw candle charts, by package (TradingView, investing apps, brokers here and abroad, exchanges). */
    private static final Pattern PACKAGES = Pattern.compile(
        "^(?:com\\.tradingview\\.|com\\.fusionmedia\\.investing|org\\.dayup\\.stocks|com\\.webull\\.|com\\.robinhood\\.|com\\.yahoo\\.mobile\\.client\\.android\\.finance"
        + "|com\\.kiwoom\\.|com\\.miraeasset\\.|com\\.samsungpop\\.|com\\.truefriend\\.|com\\.koreainvestment\\.|com\\.kbsec\\.|com\\.shinhaninvest\\.|com\\.nhqv\\.|com\\.namuh\\."
        + "|com\\.hanaw\\.|com\\.daishin\\.|com\\.dunamu\\.|com\\.btckorea\\.|com\\.bithumb\\.|com\\.binance\\.|com\\.coinone\\.|kr\\.co\\.coinone\\.)");
    /** Or by the name the phone shows for it. */
    private static final Pattern LABELS = Pattern.compile(
        "(?i)tradingview|트레이딩\\s*뷰|트뷰|증권|영웅문|주식|차트|stock|invest|webull|robinhood|m-?stock|mpop|업비트|upbit|빗썸|bithumb|바이낸스|binance|코인원|coinone|키움|나무증권|토스증권");

    /** Whether the app in front draws candle charts (its package, or its label). */
    public static boolean app(String pkg, String label) {
        return pkg != null && PACKAGES.matcher(pkg).find() || label != null && LABELS.matcher(label).find();
    }

    /** An order: what one says to a chart (바꿔 줘, 보여 줘, 띄워 줘, …로 해 줘, 설정, 전환). */
    private static final Pattern ORDER = Pattern.compile("바꿔|바꾸|변경|전환|보여|띄워|설정|맞춰|돌려|해\\s*줘|해줘|해\\s*봐|해\\s*주|볼래|봐\\s*줘|켜\\s*(?:줘|줄|주|봐)|켜줘|로\\s*가|으로\\s*가");
    /** Words that really are about Japan, a language or a market: then 일본 is 일본. */
    private static final Pattern REALLY = Pattern.compile("언어|번역|자막|일본\\s*말|말로|글로|통역|어로\\s*(?:말|대답|답해|얘기|이야기|읽|써|불러)|시장|증시|지수|닛케이|니케이|도쿄|토픽스|엔화|엔\\s*(?:환율|달러)|일본\\s*(?:주식|종목|뉴스|기업|경제|여행|돈)");

    private static final String NUM = "(\\d{1,3}|[일이삼사오육칠팔구십]{1,3})";
    /** "일본어로", "일본으로", "일 본으로" before an order: 일봉. */
    private static final Pattern DAY = Pattern.compile("(?<![가-힣])일\\s?(?:본|봄|뽕)\\s?어?\\s*(으로|로)");
    private static final Pattern DAY_BARE = Pattern.compile("(?<![가-힣])일\\s?(?:본|봄|뽕)어?(?=\\s*(?:차트|캔들|봉|그래프))");
    private static final Pattern WEEK = Pattern.compile("(?<![가-힣])주\\s?(?:본|봄|뽕)(?=\\s*(?:으로|로|차트|캔들|$|[.!?\\s]))");
    private static final Pattern MONTH = Pattern.compile("(?<![가-힣])(?:월\\s?(?:본|봄|뽕)|원\\s?봉)(?=\\s*(?:으로|로|차트|캔들|$|[.!?\\s]))");
    private static final Pattern MINUTE = Pattern.compile("(?<![가-힣\\d])" + NUM + "\\s?분\\s?(?:본|봄|뽕)(?=\\s*(?:으로|로|차트|캔들|$|[.!?\\s]))");
    private static final Pattern HOUR = Pattern.compile("(?<![가-힣\\d])" + NUM + "\\s?시간\\s?(?:본|봄|뽕)(?=\\s*(?:으로|로|차트|캔들|$|[.!?\\s]))");

    /**
     * The words as the chart's (chart: a chart app is in front): a misheard candle word in an order made the candle, the rest
     * as said; the same words when nothing is to change.
     */
    public static String fixed(String words, boolean chart) {
        if (words == null || !chart || !ORDER.matcher(words).find() || REALLY.matcher(words).find()) return words;
        String w = DAY.matcher(words).replaceAll("일봉으로");
        w = DAY_BARE.matcher(w).replaceAll("일봉");
        w = WEEK.matcher(w).replaceAll("주봉");
        w = MONTH.matcher(w).replaceAll("월봉");
        w = MINUTE.matcher(w).replaceAll("$1분봉");
        w = HOUR.matcher(w).replaceAll("$1시간봉");
        return w;
    }

    private static final Pattern CANDLE = Pattern.compile("(?:" + NUM + "\\s?(분|시간)\\s?봉)|(?<![가-힣])(일|주|월|년|연)\\s?봉");

    /**
     * What the candle word asks of the chart, for the phone job ("" when no candle word): "차트의 봉(캔들) 간격을 1일(1D)로 바꾸기 ·
     * 차트 위 간격 버튼(1D · D · 1일 같은 글자)을 눌러 고르기". The words of an order only.
     */
    public static String note(String words) {
        if (words == null || !ORDER.matcher(words).find()) return "";
        Matcher m = CANDLE.matcher(words);
        if (!m.find()) return "";
        String said, code;
        if (m.group(2) != null) {
            int n = number(m.group(1));
            if (n <= 0) return "";
            boolean minute = m.group(2).equals("분");
            said = n + (minute ? "분" : "시간"); code = minute ? n + "m" : n + "h";
        } else switch (m.group(3)) {
            case "일" -> { said = "1일"; code = "1D"; }
            case "주" -> { said = "1주"; code = "1W"; }
            case "월" -> { said = "1개월"; code = "1M"; }
            default -> { said = "1년"; code = "12M"; }
        }
        String shown = code.equals("1D") ? "1D · D · 1일" : code.equals("1W") ? "1W · W · 1주" : code.equals("1M") ? "1M · M · 1개월" : code + " · " + said;
        return "차트의 봉(캔들) 간격을 " + said + "(" + code + ")로 바꾸기 · 차트 위 간격 버튼(" + shown + " 같은 글자)을 눌러 고르기";
    }

    /** Names said for what a chart shows, and its symbol as the chart's search takes it. */
    private static final String[][] SYMBOLS = {
        {"이더리움|이더", "ETHUSD", "이더리움"}, {"비트코인|비트", "BTCUSD", "비트코인"}, {"리플", "XRPUSD", "리플"}, {"솔라나", "SOLUSD", "솔라나"},
        {"도지\\s*코인|도지", "DOGEUSD", "도지코인"}, {"에이다|카르다노", "ADAUSD", "에이다"}, {"테슬라", "TSLA", "테슬라"}, {"엔비디아", "NVDA", "엔비디아"},
        {"애플", "AAPL", "애플"}, {"마이크로소프트|마소", "MSFT", "마이크로소프트"}, {"아마존", "AMZN", "아마존"}, {"구글|알파벳", "GOOGL", "알파벳"},
        {"메타", "META", "메타"}, {"팔란티어", "PLTR", "팔란티어"}, {"삼성\\s*전자", "005930", "삼성전자"}, {"나스닥\\s*100|나스닥", "NDX", "나스닥 100"},
        {"에스\\s*앤\\s*피\\s*500|s\\s*&\\s*p\\s*500|에센피|S&P", "SPX", "S&P 500"}, {"금\\s*시세|금값|골드", "XAUUSD", "금"}};
    private static final Pattern CHART_WORD = Pattern.compile("차트|캔들|그래프|시세|봉");
    /**
     * What a chart's order asks to show (2026-12-08 19:00, TradingView in front: "트레이딩 뷰 이더리움 차트 띄워줘" and "이더리움 차트
     * 띄워줘" each became a phone job whose model looked about for half a minute and was stopped): "차트의 종목을 이더리움(ETHUSD)으로
     * 바꾸기 · 위쪽 종목 이름(심볼 검색)을 눌러 ETHUSD를 쓰고 맞는 첫 결과를 누르기"; "" when no known name or no chart word.
     */
    public static String symbolNote(String words) {
        if (words == null || !ORDER.matcher(words).find() || !CHART_WORD.matcher(words).find()) return "";
        for (String[] s : SYMBOLS) {
            if (Pattern.compile("(?i)(?<![가-힣A-Za-z])(?:" + s[0] + ")(?![가-힣])").matcher(words).find())
                return "차트의 종목을 " + s[2] + "(" + s[1] + ")" + (endsInBatchim(s[2]) ? "으로" : "로") + " 바꾸기 · 위쪽 종목 이름(심볼 검색)을 눌러 " + s[1] + "를 쓰고 맞는 첫 결과를 누르기";
        }
        return "";
    }
    private static boolean endsInBatchim(String word) {
        char c = word.isEmpty() ? 'a' : word.charAt(word.length() - 1);
        return c >= 0xAC00 && c <= 0xD7A3 && (c - 0xAC00) % 28 != 0 && (c - 0xAC00) % 28 != 8;
    }

    /** A number said in digits or in Sino-Korean ("오" 5, "십오" 15, "삼십" 30, "육십" 60); 0 when it is not one. */
    static int number(String s) {
        if (s == null || s.isEmpty()) return 0;
        if (s.chars().allMatch(Character::isDigit)) { try { return Integer.parseInt(s); } catch (NumberFormatException big) { return 0; } }
        String digits = "영일이삼사오육칠팔구";
        int ten = s.indexOf('십');
        if (ten < 0) return s.length() == 1 ? Math.max(0, digits.indexOf(s.charAt(0))) : 0;
        int tens = ten == 0 ? 1 : ten == 1 ? digits.indexOf(s.charAt(0)) : -1;
        int ones = ten == s.length() - 1 ? 0 : ten == s.length() - 2 ? digits.indexOf(s.charAt(ten + 1)) : -1;
        return tens < 1 || ones < 0 ? 0 : tens * 10 + ones;
    }

    /** For the phone log: what was read again ("‘일본어로’ → ‘일봉으로’"), "" when nothing changed. */
    public static String changed(String before, String after) {
        if (before == null || after == null || before.equals(after)) return "";
        return "‘" + before.strip() + "’ → ‘" + after.strip() + "’";
    }
}
