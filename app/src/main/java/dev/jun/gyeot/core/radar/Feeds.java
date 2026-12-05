package dev.jun.gyeot.core.radar;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Reading the free sources Meta Radar starts with, as data adapters (one market today: US stocks; another market is
 * another adapter with the same records). Nasdaq's public JSON: the whole US market's last session in one screener call,
 * each security's daily history, a live quote (Nasdaq says per quote whether it is real time) and the market's session
 * times; Yahoo's chart as a second source of daily bars; the SEC's ticker list and each company's filings. Only parsing
 * lives here (the app fetches); nothing a source did not say is filled in, and each read says where it came from and
 * whether it is delayed. Plain Java (tools/MetaRadarRegression, with real responses saved under tools/fixtures/radar).
 */
public final class Feeds {
    private Feeds() {}

    public static final ZoneId ET = ZoneId.of("America/New_York");
    public static final String UA_BROWSER = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";

    // ---- URLs ----
    public static String nasdaqScreener(String exchange) {
        return "https://api.nasdaq.com/api/screener/stocks?tableonly=true&limit=10000&download=true" + (exchange == null || exchange.isEmpty() ? "" : "&exchange=" + exchange);
    }
    public static String nasdaqHistory(String symbol, boolean etf, LocalDate from, LocalDate to) {
        return "https://api.nasdaq.com/api/quote/" + enc(symbol) + "/historical?assetclass=" + (etf ? "etf" : "stocks") + "&fromdate=" + from + "&todate=" + to + "&limit=9999";
    }
    public static String nasdaqInfo(String symbol, boolean etf) {
        return "https://api.nasdaq.com/api/quote/" + enc(symbol) + "/info?assetclass=" + (etf ? "etf" : "stocks");
    }
    /**
     * Nasdaq's watchlist quote: up to WATCH_MAX symbols in one request, each with its last trade's time and the day's shares so
     * far. The screener is the last finished session all day (2026-12-04: at 13:03 ET it still had 12/3's NVDA $150.47 and
     * 265,504,114 shares, the daily history's; the watchlist had $138.27 at 1:03 PM ET), so a session is read from these.
     */
    public static final int WATCH_MAX = 20;
    public static String nasdaqWatchlist(List<String> symbols, java.util.Set<String> etfs) {
        StringBuilder b = new StringBuilder("https://api.nasdaq.com/api/quote/watchlist?");
        int n = 0;
        for (String s : symbols) {
            if (n == WATCH_MAX) break;
            String e = enc(s);
            if (e.isEmpty()) continue;
            if (n++ > 0) b.append('&');
            b.append("symbol=").append(e.toLowerCase(Locale.ROOT)).append("%7c").append(etfs.contains(s) ? "etf" : "stocks");
        }
        return b.toString();
    }
    public static String nasdaqShortInterest(String symbol) {
        return "https://api.nasdaq.com/api/quote/" + enc(symbol) + "/short-interest?assetClass=stocks";
    }
    public static final String NASDAQ_MARKET = "https://api.nasdaq.com/api/market-info";
    public static String yahooChart(String symbol, String range) {
        return "https://query1.finance.yahoo.com/v8/finance/chart/" + enc(symbol) + "?range=" + range + "&interval=1d&includePrePost=false";
    }
    public static final String SEC_TICKERS = "https://www.sec.gov/files/company_tickers.json";
    /**
     * SEC asks automated clients to name themselves with a contact. The contact is the user's own setting (never taken from
     * their account); without one the request names only the app, SEC may refuse it, and the feed status says so.
     */
    public static String secAgent(String contact) {
        String c = contact == null ? "" : contact.replaceAll("[\\r\\n\\t]", " ").trim();
        if (c.length() > 120) c = c.substring(0, 120);
        return c.isEmpty() ? "Deulperae-MetaRadar/1.0 (personal research)" : "Deulperae-MetaRadar/1.0 " + c;
    }
    public static String secSubmissions(long cik) { return String.format(Locale.ROOT, "https://data.sec.gov/submissions/CIK%010d.json", cik); }
    public static String secFiling(long cik, String accession, String document) {
        return "https://www.sec.gov/Archives/edgar/data/" + cik + "/" + accession.replace("-", "") + "/" + document;
    }
    static String enc(String s) { return s.trim().toUpperCase(Locale.ROOT).replace("/", ".").replaceAll("[^A-Z0-9.^-]", ""); }

    // ---- numbers as Nasdaq writes them ("$3.01", "92,812,550", "2.302%", "N/A", "") ----
    public static double number(String text) {
        if (text == null) return Double.NaN;
        String t = text.trim().replace("$", "").replace(",", "").replace("%", "").replace("+", "");
        if (t.isEmpty() || t.equalsIgnoreCase("N/A") || t.equals("--") || t.equalsIgnoreCase("NA")) return Double.NaN;
        try { return Double.parseDouble(t); } catch (NumberFormatException e) { return Double.NaN; }
    }

    // ---- the whole market's last session ----
    public record Listing(String symbol, String name, double last, double changePct, long volume, double marketCap, String sector,
                          String industry, String country, String ipoYear, boolean etf) {
        public String capBucket() { return Feeds.capBucket(marketCap); }
    }
    public static String capBucket(double cap) {
        if (!Bars.good(cap) || cap <= 0) return "unknown";
        if (cap < 300e6) return "micro";
        if (cap < 2e9) return "small";
        if (cap < 10e9) return "mid";
        if (cap < 200e9) return "large";
        return "mega";
    }
    public static final List<String> CAP_BUCKETS = List.of("micro", "small", "mid", "large", "mega");
    public static final List<String> CAP_LABELS = List.of("Micro", "Small", "Mid", "Large", "Mega");

    /** Nasdaq's stock screener (all NASDAQ, NYSE and NYSE American listings): the last finished session, delayed. */
    public static List<Listing> screener(JSONObject json) {
        List<Listing> out = new ArrayList<>();
        JSONObject data = json == null ? null : json.optJSONObject("data");
        JSONArray rows = data == null ? null : data.optJSONArray("rows");
        if (rows == null && data != null && data.optJSONObject("table") != null) rows = data.optJSONObject("table").optJSONArray("rows");
        if (rows == null) return out;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            String sym = r.optString("symbol").trim();
            if (sym.isEmpty()) continue;
            double vol = number(r.optString("volume"));
            out.add(new Listing(sym.replace('/', '.'), r.optString("name").trim(), number(r.optString("lastsale")), number(r.optString("pctchange")) / 100,
                    Bars.good(vol) ? (long) vol : -1, number(r.optString("marketCap")), r.optString("sector").trim(), r.optString("industry").trim(),
                    r.optString("country").trim(), r.optString("ipoyear").trim(), false));
        }
        return out;
    }

    /** A security's daily history from Nasdaq (newest first there; oldest first here). Dates are US Eastern. */
    public static Bars history(String symbol, JSONObject json, long collectedAt) {
        List<Bars.Bar> bars = new ArrayList<>();
        JSONObject data = json == null ? null : json.optJSONObject("data");
        JSONObject table = data == null ? null : data.optJSONObject("tradesTable");
        JSONArray rows = table == null ? null : table.optJSONArray("rows");
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            LocalDate d = usDate(r.optString("date"));
            double close = number(r.optString("close")), vol = number(r.optString("volume"));
            if (d == null || !Bars.good(close)) continue;
            bars.add(new Bars.Bar((int) d.toEpochDay(), number(r.optString("open")), number(r.optString("high")), number(r.optString("low")), close,
                    Bars.good(vol) ? (long) vol : 0));
        }
        return Bars.of(symbol, bars, "nasdaq", collectedAt, true);
    }
    static LocalDate usDate(String text) {
        try { return LocalDate.parse(text.trim(), DateTimeFormatter.ofPattern("MM/dd/yyyy")); } catch (Exception e) { return null; }
    }

    /** A live quote: the last sale now, and whether Nasdaq calls it real time (else it is delayed and says so). */
    public record Quote(String symbol, double last, double changePct, long volume, boolean realTime, long tradeTime, String marketStatus) {}
    public static Quote quote(String symbol, JSONObject json) {
        JSONObject data = json == null ? null : json.optJSONObject("data");
        JSONObject p = data == null ? null : data.optJSONObject("primaryData");
        if (p == null) return null;
        double vol = number(p.optString("volume"));
        return new Quote(symbol, number(p.optString("lastSalePrice")), number(p.optString("percentageChange")) / 100, Bars.good(vol) ? (long) vol : -1,
                p.optBoolean("isRealTime"), etTime(p.optString("lastTradeTimestamp")), data.optString("marketStatus"));
    }
    /**
     * The watchlist's rows as quotes: last sale, the day's shares so far and the last trade's time (to the second when Nasdaq
     * gives it, else the minute). Nasdaq does not say per row whether it is real time: realTime false.
     */
    public static List<Quote> watchlist(JSONObject json) {
        List<Quote> out = new ArrayList<>();
        JSONArray a = json == null ? null : json.optJSONArray("data");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject r = a.optJSONObject(i);
            if (r == null) continue;
            String sym = r.optString("symbol").trim().toUpperCase(Locale.ROOT);
            if (sym.isEmpty()) continue;
            double vol = number(r.optString("volume"));
            long at = isoTime(r.optString("lastTradeTimestampDateTime"));
            if (at <= 0) at = etTime(r.optString("lastTradeTimestamp"));
            // after the evening (2026-12-04 20:17 ET: "2026-12-04T00:00:00", "Dec 4, 2026"): the day only, at its ET midnight
            if (at <= 0) at = etDayOnly(r.optString("lastTradeTimestampDateTime"), r.optString("lastTradeTimestamp"));
            out.add(new Quote(sym, number(r.optString("lastSalePrice")), number(r.optString("percentageChange")) / 100, Bars.good(vol) && vol >= 0 ? (long) vol : -1,
                    false, at, r.optString("marketStatus")));
        }
        return out;
    }
    /** "2026-12-04T13:03:17.523014-05:00" → epoch ms (0 when unreadable). */
    public static long isoTime(String text) {
        if (text == null || text.isBlank()) return 0;
        try { return java.time.OffsetDateTime.parse(text.trim()).toInstant().toEpochMilli(); } catch (Exception e) { return 0; }
    }
    /**
     * A trade stamp that has the day and no time ("2026-12-04T00:00:00" with no offset, or "Dec 4, 2026"), as Nasdaq's watchlist
     * gives once the evening session is over: that day's ET midnight (Closing.isClose reads it as the session's close). 0 otherwise.
     */
    public static long etDayOnly(String iso, String text) {
        String a = iso == null ? "" : iso.trim();
        if (a.matches("\\d{4}-\\d{2}-\\d{2}T00:00:00(\\.0+)?")) {
            try { return java.time.LocalDate.parse(a.substring(0, 10)).atStartOfDay(ET).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        }
        String t = text == null ? "" : text.replace(" ET", "").trim();
        try { return java.time.LocalDate.parse(t, DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)).atStartOfDay(ET).toInstant().toEpochMilli(); }
        catch (Exception ignored) { return 0; }
    }
    /** "Dec 3, 2026 10:09 AM ET" → epoch ms (0 when unreadable). */
    public static long etTime(String text) {
        if (text == null) return 0;
        String t = text.replace(" ET", "").replace("DT", "").trim();
        for (String pattern : List.of("MMM d, yyyy h:mm a", "MMM d, yyyy hh:mm a")) {
            try { return LocalDateTime.parse(t, DateTimeFormatter.ofPattern(pattern, Locale.US)).atZone(ET).toInstant().toEpochMilli(); }
            catch (Exception ignored) { }
        }
        return 0;
    }

    /** The session as Nasdaq states it today: trading day or not, the session's times, previous and next trading days. */
    public record Session(LocalDate day, boolean businessDay, boolean tradingHours, String status, long preOpen, long open, long close,
                          long afterClose, LocalDate previous, LocalDate next) {}
    public static Session session(JSONObject json) {
        JSONObject d = json == null ? null : json.optJSONObject("data");
        if (d == null) return null;
        LocalDate day = isoDay(d.optString("trade_Date")), prev = isoDay(d.optString("prevTrdDTRaw"));
        LocalDate next = null;
        try { next = LocalDate.parse(d.optString("nextTradeDate").trim(), DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)); } catch (Exception ignored) { }
        return new Session(day, d.optBoolean("isBusinessDay"), d.optBoolean("isTradingHours"), d.optString("mrktStatus"),
                isoEt(d.optString("pmOpenRaw")), isoEt(d.optString("openRaw")), isoEt(d.optString("closeRaw")), isoEt(d.optString("ahCloseRaw")), prev, next);
    }
    static LocalDate isoDay(String text) {
        try { return LocalDate.parse(text.substring(0, 10)); } catch (Exception e) { return null; }
    }
    static long isoEt(String text) {
        try { return LocalDateTime.parse(text).atZone(ET).toInstant().toEpochMilli(); } catch (Exception e) { return 0; }
    }

    /** Short interest as of its settlement dates (newest first): shares short, average daily volume, days to cover. */
    public record ShortInterest(LocalDate settled, double shares, double avgVolume, double daysToCover) {}
    public static List<ShortInterest> shortInterest(JSONObject json) {
        List<ShortInterest> out = new ArrayList<>();
        JSONObject d = json == null ? null : json.optJSONObject("data");
        JSONObject t = d == null ? null : d.optJSONObject("shortInterestTable");
        JSONArray rows = t == null ? null : t.optJSONArray("rows");
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            out.add(new ShortInterest(usDate(r.optString("settlementDate")), number(r.optString("interest")), number(r.optString("avgDailyShareVolume")),
                    r.optDouble("daysToCover", Double.NaN)));
        }
        return out;
    }

    /** Yahoo's chart (the second source of daily bars). Its days are the exchange's, read in the exchange's own time zone. */
    public static Bars yahoo(String symbol, JSONObject json, long collectedAt) {
        List<Bars.Bar> bars = new ArrayList<>();
        JSONObject chart = json == null ? null : json.optJSONObject("chart");
        JSONArray result = chart == null ? null : chart.optJSONArray("result");
        JSONObject r = result == null ? null : result.optJSONObject(0);
        if (r == null) return Bars.of(symbol, bars, "yahoo", collectedAt, true);
        JSONArray ts = r.optJSONArray("timestamp");
        JSONObject meta = r.optJSONObject("meta");
        String zone = meta == null ? "America/New_York" : meta.optString("exchangeTimezoneName", "America/New_York");
        ZoneId z;
        try { z = ZoneId.of(zone); } catch (Exception e) { z = ET; }
        JSONObject ind = r.optJSONObject("indicators");
        JSONArray quotes = ind == null ? null : ind.optJSONArray("quote");
        JSONObject q = quotes == null ? null : quotes.optJSONObject(0);
        if (ts == null || q == null) return Bars.of(symbol, bars, "yahoo", collectedAt, true);
        JSONArray o = q.optJSONArray("open"), h = q.optJSONArray("high"), l = q.optJSONArray("low"), c = q.optJSONArray("close"), v = q.optJSONArray("volume");
        for (int i = 0; i < ts.length(); i++) {
            double close = at(c, i);
            if (!Bars.good(close)) continue;
            int day = (int) java.time.Instant.ofEpochSecond(ts.optLong(i)).atZone(z).toLocalDate().toEpochDay();
            double vol = at(v, i);
            bars.add(new Bars.Bar(day, at(o, i), at(h, i), at(l, i), close, Bars.good(vol) ? (long) vol : 0));
        }
        return Bars.of(symbol, bars, "yahoo", collectedAt, true);
    }
    static double at(JSONArray a, int i) {
        if (a == null || i >= a.length() || a.isNull(i)) return Double.NaN;
        return a.optDouble(i, Double.NaN);
    }

    // ---- SEC EDGAR ----
    public record Company(long cik, String ticker, String title) {}
    public static List<Company> secTickers(JSONObject json) {
        List<Company> out = new ArrayList<>();
        if (json == null) return out;
        for (String k : Bars.keys(json)) {
            JSONObject r = json.optJSONObject(k);
            if (r == null) continue;
            out.add(new Company(r.optLong("cik_str"), r.optString("ticker").toUpperCase(Locale.ROOT), r.optString("title")));
        }
        return out;
    }
    public record Filing(String form, LocalDate filed, String accession, String document, String description, String items) {
        /** Forms that put new shares on the market (offerings, shelf registrations, prospectuses): dilution risk. */
        public boolean dilution() { return DILUTION.contains(form.replace("/A", "")) || form.startsWith("424B"); }
        public boolean insider() { return form.equals("4") || form.equals("4/A"); }
        /** A current report (8-K for US issuers, 6-K for foreign private issuers). */
        public boolean current() { return form.startsWith("8-K") || form.startsWith("6-K"); }
    }
    static final List<String> DILUTION = List.of("S-1", "S-3", "S-3ASR", "F-1", "F-3", "F-3ASR", "424B1", "424B2", "424B3", "424B4", "424B5", "424B7");
    public static List<Filing> secFilings(JSONObject json) {
        List<Filing> out = new ArrayList<>();
        JSONObject f = json == null ? null : json.optJSONObject("filings");
        JSONObject r = f == null ? null : f.optJSONObject("recent");
        if (r == null) return out;
        JSONArray form = r.optJSONArray("form"), date = r.optJSONArray("filingDate"), acc = r.optJSONArray("accessionNumber"),
                doc = r.optJSONArray("primaryDocument"), desc = r.optJSONArray("primaryDocDescription"), items = r.optJSONArray("items");
        if (form == null || date == null) return out;
        for (int i = 0; i < form.length(); i++) {
            LocalDate d;
            try { d = LocalDate.parse(date.optString(i)); } catch (Exception e) { continue; }
            out.add(new Filing(form.optString(i), d, acc == null ? "" : acc.optString(i), doc == null ? "" : doc.optString(i),
                    desc == null ? "" : desc.optString(i), items == null ? "" : items.optString(i)));
        }
        return out;
    }
    /** 0..1 dilution risk from the filings of the last `days` days before asOf: a shelf counts some, a priced offering more. */
    public static double dilutionRisk(List<Filing> filings, LocalDate asOf, int days) {
        double risk = 0;
        for (Filing f : filings) {
            if (f.filed().isAfter(asOf) || f.filed().isBefore(asOf.minusDays(days))) continue;
            if (!f.dilution()) continue;
            risk += f.form().startsWith("424B") ? 0.5 : f.form().startsWith("S-1") || f.form().startsWith("F-1") ? 0.5 : 0.3;
        }
        return Math.min(1, risk);
    }
}
