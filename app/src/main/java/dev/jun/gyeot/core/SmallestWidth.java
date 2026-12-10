package dev.jun.gyeot.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 개발자 옵션의 '최소 너비' by voice (준: "개발자옵션을 켜놨는데 거기 화면 최소 너비 조절하는게 있거든 그걸 음성조작으로 키우고
 * 줄이게 할 수 있나?"): "최소 너비 키워 줘" · "줄여 줘" · "조금 키워 줘" · "50 줄여 줘" · "최소 너비 600으로 해 줘" · "원래대로 돌려
 * 줘". What the words ask (read), the width to set (target: never under Android's 320dp, never over twice the phone's own),
 * which row and button are the setting's (row, ok) and the line said after. The phone does it through developer options with
 * 들퍼레 폰 조작 (SmallestWidthSwitch): Android lets no app set the display's density itself. Pure Java.
 */
public final class SmallestWidth {
    private SmallestWidth() {}
    /** Android's own floor: developer options never set a smallest width under 320dp (AOSP DensityPreference). */
    public static final int MIN = 320;
    /** One step when no size is said; a little; a lot. */
    public static final int STEP = 40, LITTLE = 20, LOT = 80;

    /** What was asked: up or down by value dp, set to value dp, or back to the phone's own. */
    public record Ask(String how, int value) {
        public static final String UP = "up", DOWN = "down", SET = "set", RESET = "reset", OPEN = "open";
    }

    /** The setting named: 최소 너비 (also heard 최소 넓이 · 최소 폭 · 최소너비), Smallest width. */
    // Heard wrong too (2026-12-08 21:40–21:46, GPT 받아쓰기): "최소노비", "최소 높이" (no such setting), "최소한업이"; 2026-12-09
    // 02:35: "화면 최선업이 조금만 더 키워줄래?" (and 12-08's "화면 채선업이").
    private static final Pattern NAME = Pattern.compile("(?:최소|최저|가장작은)(?:화면)?(?:너비|넓이|넓비|너피|노비|너미|높이|폭)|최소한업|최소한의(?=창)|최선업|채선업|최소선업|smallestwidth|스몰리스트위드스?");
    /**
     * A width said in dp with the name heard another way (2026-12-10 06:16–06:18, Gemini Transcribe Live 1: "재생 너비 750으로
     * 해 줘.", "재생 너비 750", "재생 너비 750으로 변경." while Whisper heard "최소 너비"; and "휴대폰 화면 너비 700으로 바꿔 줘."
     * went to a phone job that would not open the developer options): 너비 at the start of the words, after only 재생 (최소
     * misheard), 화면 or the phone, with a width of MIN–1,600 dp. 표·창·열 너비 and widths a setting could not take are not it.
     */
    private static final Pattern WIDE = Pattern.compile("^(?:어|아|음|그|저|자)?(?:내)?(?:휴대폰|핸드폰|폰)?(?:의)?(?:화면|디스플레이|스크린)?(?:재생|채생|최생|최세|제생|체생|최시)?(?:화면)?(?:너비|넓이|노비|너피|폭)");
    private static final Pattern WIDE_TO = Pattern.compile("^(?:을|를|은|는|이|가)?([0-9]{3,4})(?:dp|디피)?(?:으로|로|에)?(.*)$");
    /** The most a width said without the setting's name is taken to mean it (a fold's own is under 1,000). */
    public static final int SAID_MOST = 1600;
    /** "최소 너비 창 열어 줘": the setting's box opened for the user, nothing typed ("개발자 모드 최소한의 창 열어줘", 21:50:28). */
    private static final Pattern OPEN = Pattern.compile("^(?:창|설정|화면|메뉴|칸)?(?:을|를|좀)?(?:열어|띄워|보여|들어가)");
    private static final Pattern UP = Pattern.compile("키워|키우|늘려|늘리|넓혀|넓히|올려|올리|크게|높여|높이|더해|증가");
    private static final Pattern DOWN = Pattern.compile("줄여|줄이|좁혀|좁히|내려|내리|작게|낮춰|낮추|빼|감소");
    private static final Pattern RESET = Pattern.compile("원래|기본|처음|초기|되돌려|돌려놔|원상");
    private static final Pattern ORDER = Pattern.compile("(?:줘|줘요|주세요|줄래|줄래요|해|해요|하자|해라|봐|볼래|보자|죠|자|라|돌려|맞춰|바꿔|설정|변경|키워|줄여|늘려|좁혀|넓혀|올려|내려)$");
    private static final Pattern ASKED = Pattern.compile("뭐야|뭔데|어디|어떻게|몇이야|몇이지|얼마야|되나|돼\\?|될까|[?？]$");
    /** A number said with 으로/로/dp: the width itself ("600으로", "육백 dp로"). */
    private static final Pattern TO = Pattern.compile("([0-9]{3,4})(?:dp|디피)?(?:으로|로|에)");
    /** A number said with 만큼/씩 or before the verb: a step ("50 키워", "20만큼 줄여"). */
    private static final Pattern BY = Pattern.compile("([0-9]{1,3})(?:dp|디피)?(?:만큼|씩)?(?:더)?(?:키워|키우|늘려|늘리|넓혀|올려|줄여|줄이|좁혀|내려|낮춰|크게|작게)");

    /** What the words ask of 최소 너비, or null when they are not about it (or only ask what it is). */
    public static Ask read(String words) {
        if (words == null || words.isBlank()) return null;
        // "…늘려 줄래?" asks for it to be done, not for an answer.
        String raw = words.strip().replaceAll("(줄래|줄래요|주실래요|줄\\s*수\\s*있어|볼래|볼래요)\\s*[?？]+$", "$1");
        String t = raw.toLowerCase(Locale.ROOT).replaceAll("[\\s,.!·…~。，！“”‘’]+", "");
        if (ASKED.matcher(raw.replaceAll("[.!。]+$", "")).find()) return null;
        if (!NAME.matcher(t).find()) return said(t);
        String after = t.substring(nameEnd(t));
        // "최소 너비 750": the width alone, no verb.
        Matcher alone = Pattern.compile("^([0-9]{3,4})(?:dp|디피)?$").matcher(digits(after));
        if (alone.find()) return new Ask(Ask.SET, Integer.parseInt(alone.group(1)));
        if (!ORDER.matcher(after.replaceAll("[?？]+$", "")).find() && !after.matches(".*(?:으로|로)$")) return null;
        String digits = digits(after);
        if (RESET.matcher(after).find() && !UP.matcher(after).find() && !DOWN.matcher(after).find()) return new Ask(Ask.RESET, 0);
        Matcher to = TO.matcher(digits);
        if (to.find()) return new Ask(Ask.SET, Integer.parseInt(to.group(1)));
        boolean up = UP.matcher(after).find(), down = DOWN.matcher(after).find();
        if (!up && !down && OPEN.matcher(after).find()) return new Ask(Ask.OPEN, 0);
        if (up == down) return null;
        int step = STEP;
        Matcher by = BY.matcher(digits);
        if (by.find()) step = Integer.parseInt(by.group(1));
        else if (after.matches(".*(?:조금|살짝|약간|쪼금|좀만).*")) step = LITTLE;
        else if (after.matches(".*(?:많이|확|크게많이|훨씬|팍).*")) step = LOT;
        return new Ask(up ? Ask.UP : Ask.DOWN, Math.max(1, step));
    }
    /** "재생 너비 750으로 해 줘", "휴대폰 화면 너비 700으로 바꿔 줘", "재생 너비 750": a width set, or null (WIDE). */
    private static Ask said(String t) {
        Matcher w = WIDE.matcher(t);
        if (!w.find()) return null;
        Matcher to = WIDE_TO.matcher(digits(t.substring(w.end())));
        if (!to.find()) return null;
        int value = Integer.parseInt(to.group(1));
        String rest = to.group(2).replaceAll("[?？]+$", "");
        if (value < MIN || value > SAID_MOST) return null;
        return rest.isEmpty() || ORDER.matcher(rest).find() && !UP.matcher(rest).find() && !DOWN.matcher(rest).find() ? new Ask(Ask.SET, value) : null;
    }
    private static int nameEnd(String t) { Matcher m = NAME.matcher(t); return m.find() ? m.end() : 0; }
    /** The words with Korean counted numbers written as digits ("육백으로" → "600으로", "오십 키워" → "50키워"). */
    static String digits(String text) {
        StringBuilder out = new StringBuilder();
        Matcher m = Pattern.compile("[일이삼사오육칠팔구십백천]+").matcher(text);
        int at = 0;
        while (m.find()) {
            out.append(text, at, m.start());
            long v = counted(m.group());
            out.append(v > 0 ? Long.toString(v) : m.group());
            at = m.end();
        }
        return out.append(text.substring(at)).toString();
    }
    /** 육백 → 600, 오십 → 50, 천이백 → 1200; a word that is no number (이 · 사 in other words) only when it counts alone. */
    private static long counted(String w) {
        if (w.length() < 2 && "십백천".indexOf(w.charAt(0)) < 0) return -1;
        String d = "영일이삼사오육칠팔구";
        long total = 0, part = 0;
        for (char c : w.toCharArray()) {
            int n = d.indexOf(c);
            if (n >= 0) { if (part != 0) return -1; part = n; continue; }
            long unit = c == '십' ? 10 : c == '백' ? 100 : c == '천' ? 1000 : 0;
            if (unit == 0) return -1;
            total += (part == 0 ? 1 : part) * unit; part = 0;
        }
        return total + part;
    }

    /**
     * The width to set: now ± the step, the width said, or the phone's own (stock); never under MIN, never over twice the
     * phone's own (a width so wide its words are unreadable), and a step that lands past an end stops there.
     */
    public static int target(Ask ask, int now, int stock) {
        int most = most(stock), want = switch (ask.how()) {
            case Ask.UP -> now + ask.value();
            case Ask.DOWN -> now - ask.value();
            case Ask.SET -> ask.value();
            case Ask.OPEN -> now;
            default -> stock;
        };
        return Math.max(MIN, Math.min(most, want));
    }
    /** The widest it goes: twice the phone's own, and never under 600 (a fold's own is often over 600 already). */
    public static int most(int stock) { return Math.max(600, stock * 2); }
    /** The phone's own smallest width: its shorter side in pixels at its own density (DisplayMetrics.DENSITY_DEVICE_STABLE). */
    public static int stock(int shortPx, int stableDpi) { return stableDpi <= 0 ? 0 : Math.round(shortPx * 160f / stableDpi); }
    /** The width a forced density gives (Settings.Secure display_density_forced), or 0 when none is forced. */
    public static int width(int shortPx, int dpi) { return dpi <= 0 ? 0 : Math.round(shortPx * 160f / dpi); }
    /** Whether the screen shows what was set: Android rounds the density, so a few dp either way. */
    public static boolean reached(int now, int target) { return Math.abs(now - target) <= 3; }

    /**
     * A bare "조금 더 줄여 줘" · "더 키워 줄래?" said right after 최소 너비 was changed (VoiceControlService keeps when), read as
     * 최소 너비's, a setting heard wrong in it too ("화면 채선업이 조금 줄여", "밑에서 너비 조금 더 키워줄래?": 2026-12-08 21:40–21:42
     * went to 소리 줄이기, 밝기 or a phone job). Null when it names something else (소리, 밝기, 글씨 …) or says more than one
     * other word.
     */
    public static Ask again(String words) {
        if (words == null || words.isBlank() || OTHER.matcher(words).find()) return null;
        int others = 0;
        for (String w : words.strip().replaceAll("[?？.!。,，~…]+", " ").split("\\s+")) {
            if (w.isBlank() || FILLER.matcher(w).matches() || UP.matcher(w).find() || DOWN.matcher(w).find()) continue;
            if (++others > 1) return null;
        }
        Ask ask = read("최소너비 " + words);
        return ask == null || Ask.SET.equals(ask.how()) && !TO.matcher(digits(words.replaceAll("\\s+", ""))).find() ? null : ask;
    }
    /** What a follow-up may name instead: then it is that thing's. */
    private static final Pattern OTHER = Pattern.compile("소리|볼륨|음량|밝기|밝게|어둡|글씨|글자|폰트|노래|음악|영상|속도|온도|에어컨|확대|축소|줌|베이스|저음|창문|불|라이트|진동");
    private static final Pattern FILLER = Pattern.compile("어|아|음|응|그|저|좀|조금|살짝|약간|쪼금|많이|훨씬|더|좀더|조금더|한번|다시|화면|휴대폰|폰|너비|넓이|폭|최소|그거|이거|거|것|[0-9]+(?:dp|디피)?(?:만큼|씩)?|줘|줘요|주세요|줄래|줄래요|봐|볼래|볼래요|해|해줘");

    /** The width a setting shows ("‎1,089 dp" on the row, "1089" in its box), -1 when it shows none. */
    public static int number(String text) {
        if (text == null) return -1;
        Matcher m = NUMBER.matcher(text);
        if (!m.find()) return -1;
        int v = Integer.parseInt(m.group(1).replace(",", ""));
        return v >= 200 && v <= 5000 ? v : -1;
    }
    private static final Pattern NUMBER = Pattern.compile("(?<![0-9,])([0-9],[0-9]{3}|[0-9]{3,4})(?![0-9])");

    /**
     * What the phone read of its width: from the app's (system) resources and from the display's own density, -1 when unread.
     * The first was steadily 1.6 times off on 준's fold (2026-12-08 21:39–21:47: 1717 for 1062, 1129 for 700, 1757 for 1089,
     * 1084 for 670), so it was told the setting failed each time, and "줄여 줘" from 700 set 1089.
     */
    public record Look(int system, int display) {}
    /**
     * Whether the screen is at target: the setting's own row says so, or the display's density, or the system reading; or a
     * reading moved just as the setting did (before: the setting's own number before; a reading off by a steady factor still
     * moves by the same ratio).
     */
    public static boolean seen(int target, int before, Look then, Look now, int row) {
        if (reached(row, target) || now != null && (reached(now.display(), target) || reached(now.system(), target))) return true;
        if (before <= 0 || then == null || now == null || reached(before, target)) return false;
        return scaled(target, before, then.system(), now.system()) || scaled(target, before, then.display(), now.display());
    }
    private static boolean scaled(int target, int before, int then, int now) {
        if (then <= 0 || now <= 0 || then == now) return false;
        double was = (double) now * before / then;
        return Math.abs(was - target) <= Math.max(3, target * 0.01);
    }

    /** The setting's row in developer options: its whole title, Korean or English. */
    public static boolean row(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        return t.equals("최소너비") || t.equals("smallestwidth");
    }
    /** The dialog's button that saves it. */
    public static boolean ok(String text) {
        String t = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        return t.equals("확인") || t.equals("ok") || t.equals("저장") || t.equals("완료") || t.equals("설정");
    }
    /** What is said: "최소 너비 411dp → 451dp로 바꿨어요"; at an end, why it stopped there. */
    /** Said when 확인 was pressed but no reading showed the width (it is not said to have failed). */
    public static String unseen(int before, int after) {
        return "최소 너비를 " + (before > 0 ? before + "dp에서 " : "") + after + "dp로 넣고 확인을 눌렀어요 · 화면이 바뀐 건 확인하지 못했어요";
    }
    public static String line(Ask ask, int before, int after, int stock) {
        if (Ask.OPEN.equals(ask.how())) return "최소 너비 창 열었어요" + (before > 0 ? " · 지금 " + before + "dp" : "");
        if (before == after) return "최소 너비는 이미 " + after + "dp예요" + (after == MIN && Ask.DOWN.equals(ask.how()) ? " · 안드로이드는 " + MIN + "dp보다 줄이지 않아요" : "");
        String end = after == MIN && (Ask.DOWN.equals(ask.how()) || ask.value() < MIN) ? " · " + MIN + "dp가 가장 작아요"
            : after == most(stock) && (Ask.UP.equals(ask.how()) || ask.value() > after) ? " · 더 넓히면 글씨가 너무 작아져 여기까지예요" : "";
        return "최소 너비 " + before + "dp → " + after + "dp로 바꿨어요" + end;
    }
}
