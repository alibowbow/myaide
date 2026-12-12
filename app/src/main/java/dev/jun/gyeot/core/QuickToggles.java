package dev.jun.gyeot.core;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * The phone's quick settings 퍼레 can switch itself (준: "휴대폰 절전모드로 전환 같은거 수행을 못해", "다크모드 절전모드 이런 것
 * 가능하게"; until then 퍼레 only opened the settings screen and the user switched it): each one by the words its tile shows on
 * Samsung's and stock Android's quick panel, the words that ask for its other side ("라이트 모드로 바꿔 줘" is dark mode off),
 * and whether a tile's words say it is on. PhoneService (QuickSwitch) finds the tile and taps it; Done is how it went, said
 * in the voice assistant's words or 퍼레's. Pure Java.
 */
public final class QuickToggles {
    private QuickToggles() {}
    /** labels: the tile's names (Samsung's, stock Android's, Korean and English); opposite: names of its other side (라이트 모드). */
    public record Toggle(String id, String name, List<String> labels, List<String> opposite) {
        public Toggle(String id, String name, List<String> labels) { this(id, name, labels, List.of()); }
    }
    public static final List<Toggle> ALL = List.of(
        // Samsung: 다크 모드 (One UI 1: 야간 모드); stock Android: 어두운 테마 / Dark theme.
        new Toggle("dark", "다크 모드", List.of("다크 모드", "Dark mode", "Dark theme", "어두운 테마", "어두운 모드", "다크 테마", "야간 모드", "Night mode"),
            List.of("라이트 모드", "Light mode", "Light theme", "라이트 테마", "밝은 테마", "밝은 모드")),
        new Toggle("battery_saver", "절전 모드", List.of("절전 모드", "절전", "Power saving", "Battery saver")),
        new Toggle("wifi", "와이파이", List.of("Wi-Fi", "와이파이", "WiFi")),
        new Toggle("bluetooth", "블루투스", List.of("블루투스", "Bluetooth")),
        new Toggle("airplane", "비행기 탑승 모드", List.of("비행기 탑승 모드", "비행기 모드", "Airplane mode", "Flight mode")),
        new Toggle("dnd", "방해 금지", List.of("방해 금지", "Do not disturb")),
        new Toggle("rotate", "자동 회전", List.of("자동 회전", "Auto rotate", "세로", "Portrait")),
        new Toggle("location", "위치", List.of("위치", "Location")),
        new Toggle("eye_comfort", "편안하게 화면 보기", List.of("편안하게 화면 보기", "블루라이트 필터", "Eye comfort shield", "Night Light", "야간 조명")),
        new Toggle("hotspot", "모바일 핫스팟", List.of("모바일 핫스팟", "핫스팟", "Mobile Hotspot", "Hotspot")),
        new Toggle("nfc", "NFC", List.of("NFC")),
        new Toggle("data", "모바일 데이터", List.of("모바일 데이터", "Mobile data")));
    /** The ids, for the tool's enum. */
    public static List<String> ids() { return ALL.stream().map(Toggle::id).toList(); }
    /** The toggle with this id, or null. */
    public static Toggle of(String id) { for (Toggle t : ALL) if (t.id().equals(id)) return t; return null; }

    /** A quick setting asked for: which, and on (true) or off (false). */
    public record Wish(Toggle toggle, boolean on) {}
    /**
     * What these words ask for ("다크모드", "휴대폰 다크 모드", "라이트 모드"), said with a verb that turns it on (verbOn: 켜, 바꿔,
     * 해) or off (꺼, 해제): the other side's name turns it the other way ("라이트 모드로 바꿔" = dark mode off). Null for words
     * that are not exactly one of them ("라이트 켜" is a light, "화면 어둡게" the brightness).
     */
    public static Wish wish(String words, boolean verbOn) {
        String w = plain(words).replaceFirst("^(?:휴대폰|핸드폰|스마트폰|폰|화면)(?:을|를|의|좀)?", "");
        for (Toggle t : ALL) {
            for (String label : t.labels()) if (w.equals(plain(label))) return new Wish(t, verbOn);
            for (String label : t.opposite()) if (w.equals(plain(label))) return new Wish(t, !verbOn);
        }
        return null;
    }
    /** A verb that switches something ("켜 줘", "바꿔", "모드로", "해제"), anywhere in the words, for asks(). */
    private static final Pattern SWITCH_WORDS = Pattern.compile("켜|꺼|끄|켤|끌|바꿔|바꾸|바꿀|전환|해제|변경|모드로|테마로|turn\\s*(?:on|off)|switch", Pattern.CASE_INSENSITIVE);
    /**
     * Right after the name (spaces gone, a particle or 좀 between): 해 줘, 설정해, 적용해, on, off ("다크모드 해줘", "다크 모드 on").
     * The review: these got the setting's whereabouts in 메인 대화 and nothing switched. Never "해로워", "설정 어디 있어".
     */
    private static final Pattern AFTER_NAME = Pattern.compile("^(?:을|를|좀|으로|로)*(?:해(?:줘|줄래|주세요|줘요|주라|둬|봐|$|[.!?])|설정해|적용|켜기|끄기|on(?![a-z])|off(?![a-z]))");
    /**
     * Whether these words ask to switch a quick setting somewhere in them ("휴대폰 다크모드로 바꿔 줄래?", "라이트 모드로 해 줘",
     * "다크 모드 적용해 줘"): one's name and a switching verb. The main chat offers quick_setting then (QuickWorkTools); "다크
     * 모드가 뭐야?" is not.
     */
    public static boolean asks(String words) {
        if (words == null || words.isBlank()) return false;
        boolean verb = SWITCH_WORDS.matcher(words).find();
        String w = plain(words);
        for (Toggle t : ALL) {
            for (List<String> names : List.of(t.labels(), t.opposite())) for (String label : names) {
                String l = plain(label);
                for (int at = w.indexOf(l); at >= 0; at = w.indexOf(l, at + 1))
                    if (verb || AFTER_NAME.matcher(w.substring(at + l.length())).find()) return true;
            }
        }
        return false;
    }
    /**
     * The voice's phone_task that is plainly a quick setting ("다크 모드로 바꿔 줘"), switched in one go (quick_setting) once per
     * input or hand-off (the review: after a switch that did not take, the voice's phone_task to finish it by taps was pulled
     * back into the switch each time, 10–25 s each, and the phone agent, which reads the real screen, never got a turn; the
     * play interception beside it had this guard already). A phone_task while the switch for those words still runs joins it
     * (QuickSwitch.run). The voice's own quick_setting counts as the switch for its input (began, ended). Main thread.
     */
    public static final class Tasks {
        private Object input;
        private int running;
        /**
         * The quick_setting arguments for a phone_task on these words (the user's, or the voice's request when none were
         * heard), or null: not a quick setting, or the switch for this input already ran and ended (the phone agent's turn).
         * A switch taken here has begun.
         */
        public synchronized JSONObject take(Object input, String said, String request, ZonedDateTime now) {
            if (input == null) return null;
            LocalAnswers.Answer a = LocalAnswers.of(said == null || said.isBlank() ? request : said, now, null);
            if (a == null || !"phone_setting".equals(a.rule()) || a.act() == null) return null;
            if (input.equals(this.input) && running == 0) return null;
            began(input);
            return Jsons.obj("setting", a.act().optString("setting"), "on", a.act().optBoolean("on"));
        }
        /** A switch for this input began (a quick_setting call, or a phone_task taken above). */
        public synchronized void began(Object input) {
            if (input == null) return;
            if (!input.equals(this.input)) { this.input = input; running = 0; }
            running++;
        }
        /** ...and answered. */
        public synchronized void ended(Object input) { if (input != null && input.equals(this.input) && running > 0) running--; }
    }
    /** The toggle these words are exactly the name of ("다크모드", "절전 모드", "블루투스", or its other side "라이트 모드"), or null. */
    public static Toggle find(String words) { Wish w = wish(words, true); return w == null ? null : w.toggle(); }
    private static String plain(String text) { return text == null ? "" : text.replaceAll("[\\s\\u00a0]+", "").toLowerCase(Locale.ROOT); }

    // ── a tile's words: its name, its state, and the words around them (One UI reads "다크 모드, 꺼짐, 스위치"; stock "Dark theme, Off") ──
    /** The parts of a tile's words (text, description, state), split where they are listed. */
    private static final Pattern PARTS = Pattern.compile("[,，、·|\\n]+");
    /** Words that only say a state or a role, before or after the name ("꺼짐, 다크 모드", "다크 모드 사용 안 함", "Off"). */
    private static final Pattern STATE_EDGE = Pattern.compile("^(?:(?:켜짐|꺼짐|사용\\s*중|사용\\s*안\\s*함|선택됨|선택\\s*안\\s*됨|스위치|버튼)\\s*)+|(?:\\s*(?:켜짐|꺼짐|사용\\s*중|사용\\s*안\\s*함|선택됨|선택\\s*안\\s*됨|스위치|버튼))+$");
    private static final Pattern STATE_PART = Pattern.compile("(?i)on|off|switch|button|toggle|켜기|끄기|켬|끔|사용|사용안함|사용 안 함|사용 중|켜짐|꺼짐");
    /** A tile's words without its state and role words, spaces or case: "꺼짐, 다크 모드" → "다크모드", "Dark theme, On at sunset" → "darktheme,onatsunset". */
    public static String bare(String words) {
        if (words == null || words.isBlank()) return "";
        List<String> kept = new ArrayList<>();
        for (String part : PARTS.split(words)) {
            String p = STATE_EDGE.matcher(part.strip()).replaceAll("").strip();
            if (p.isEmpty() || STATE_PART.matcher(p).matches()) continue;
            kept.add(plain(p));
        }
        return String.join(",", kept);
    }
    /**
     * Whether a tile's words (its text or its description: "다크 모드, 꺼짐", "꺼짐, 다크 모드", "Dark theme, On at sunset") name
     * this toggle: without the state words they are one of its labels, or begin with one and say little more.
     */
    public static boolean names(Toggle t, String words) { return how(t, words) >= 0; }
    /** How these words name the toggle: 0 exactly one of its labels (then the rest after a comma), 1 a label with a few words more, -1 not. */
    public static int how(Toggle t, String words) {
        String w = bare(words); if (w.isEmpty()) return -1;
        String first = w.contains(",") ? w.substring(0, w.indexOf(',')) : w;
        int best = -1;
        for (String label : t.labels()) {
            String l = plain(label);
            if (first.equals(l)) return 0;
            if (first.startsWith(l) && first.length() <= l.length() + 12 && !SENTENCE.matcher(first.substring(l.length())).find()) best = 1;
        }
        return best;
    }
    /**
     * What follows a name in a sentence, never in a tile's words: a particle right after it, or a sentence's ending
     * ("모바일 핫스팟이 켜져 있습니다", "Wi-Fi가 꺼져 있어요", "블루투스를 켜시겠습니까?"). The review: a notification line that began
     * with a tile's name was tapped as the tile (the hotspot stayed on, said as pressed).
     */
    private static final Pattern SENTENCE = Pattern.compile("^(?:이|가|을|를|은|는|의|에|와|과|도)|(?:다|요|까|니다)[.!?]*$|[.!?]");
    /**
     * What a tile's words say of it: true on, false off, null when they do not say. A part that is a state word ("꺼짐",
     * "Off"), or the first part ending in one ("다크 모드 꺼짐"); never a schedule after the name ("Dark theme, On at sunset",
     * "다크 모드, 일몰 시 켜짐": the old ",on" test read those as on).
     */
    public static Boolean state(String words) {
        if (words == null) return null;
        String[] parts = PARTS.split(words);
        for (int i = 0; i < parts.length; i++) {
            String p = plain(parts[i]);
            Boolean s = p.equals("꺼짐") || p.equals("off") || p.equals("사용안함") ? Boolean.FALSE : p.equals("켜짐") || p.equals("on") || p.equals("사용중") ? Boolean.TRUE : null;
            if (s == null && i == 0) s = p.endsWith("꺼짐") || p.endsWith("사용안함") ? Boolean.FALSE : p.endsWith("켜짐") || p.endsWith("사용중") ? Boolean.TRUE : null;
            if (s != null) return s;
        }
        return null;
    }
    /** The phone's light or dark from Configuration.uiMode (UI_MODE_NIGHT_MASK 0x30: YES 0x20, NO 0x10): true dark, null undefined. */
    public static Boolean night(int uiMode) {
        int n = uiMode & 0x30;
        return n == 0x20 ? Boolean.TRUE : n == 0x10 ? Boolean.FALSE : null;
    }

    // ── 디스플레이 settings, when the tile is not in the panel: Samsung's two pictures 라이트 | 다크 at the top, stock Android's switch row ──
    /** The choice that makes the phone dark (on) or light, by its whole words; the dark switch row comes after (it flips either way). */
    public static final List<String> DARK_CHOICE = List.of("다크", "Dark", "다크 모드", "Dark mode", "어두운 모드"),
        LIGHT_CHOICE = List.of("라이트", "Light", "라이트 모드", "Light mode", "밝은 모드"),
        DARK_SWITCH = List.of("어두운 테마", "Dark theme", "어두운 테마 사용", "Use Dark theme", "다크 모드", "Dark mode");
    /**
     * How these words are the display settings' choice for on: 0 the very choice (다크 for on, 라이트 for off), 1 the dark switch
     * row (flips either way), -1 not (and never "다크 모드 설정", which opens another page).
     */
    public static int choice(String words, boolean on) {
        String w = bare(words); if (w.isEmpty()) return -1;
        String first = w.contains(",") ? w.substring(0, w.indexOf(',')) : w;
        for (String c : on ? DARK_CHOICE : LIGHT_CHOICE) if (first.equals(plain(c))) return 0;
        for (String c : DARK_SWITCH) if (first.equals(plain(c))) return 1;
        return -1;
    }

    // ── how it went, and the words for it ──
    /** Done right where it was asked (the quick panel), in 디스플레이 settings, nothing to do (already so), or not done. */
    public static final String PANEL = "panel", SETTINGS = "settings", ALREADY = "already", NONE = "none";
    /** The one tap forward: 접근성의 폰 조작 (accessibility) or 디스플레이 settings (display); "" none. */
    public static final String FIX_ACCESSIBILITY = "accessibility", FIX_DISPLAY = "display";
    /**
     * How a switch went. ok: the phone is now as asked, seen (the phone's own light or dark, or the tile's state); state: on
     * or off after (null when it could not be read); route: PANEL, SETTINGS, ALREADY or NONE; why: what blocked it ("" none);
     * seen: the words the panel or the screen showed (for the phone log); fix: the one tap forward ("" none).
     */
    public record Done(boolean ok, Boolean state, String route, String why, String seen, String fix) {
        public static Done failed(String why, String seen, String fix) { return new Done(false, null, NONE, why == null ? "" : why, seen == null ? "" : seen, fix == null ? "" : fix); }
    }
    /**
     * It is already so: "이미 다크 모드예요", "이미 블루투스가 켜져 있어요" (casual: 야, 있어). Before, the others read "이미 절전 모드
     * 켜짐예요" (the review).
     */
    private static String already(Toggle t, boolean on, boolean casual) {
        if ("dark".equals(t.id())) return "이미 " + (on ? "다크 모드" : "라이트 모드") + (casual ? "야." : "예요.");
        return "이미 " + Brand.josa(t.name(), "이", "가") + (on ? " 켜져 있어" : " 꺼져 있어") + (casual ? "." : "요.");
    }
    /**
     * What is said of it: casual is 퍼레's (반말), else the voice assistant's (요). Never "done" unless it was seen done: a tile
     * pressed whose state could not be read says so.
     */
    public static String said(Toggle t, Boolean wanted, Done d, boolean casual) {
        String name = t.name(), object = Brand.josa(name, "을", "를");
        if (d.ok()) {
            Boolean on = d.state() != null ? d.state() : wanted;
            if (ALREADY.equals(d.route()) && on != null) return already(t, on, casual);
            if (on == null) return casual ? "빠른 설정에서 ‘" + name + "’ 눌렀어." : "빠른 설정에서 ‘" + name + "’ 타일을 눌렀어요.";
            String verb = "dark".equals(t.id()) ? (on ? "다크 모드로 바꿨" : "라이트 모드로 바꿨") : object + (on ? " 켰" : " 껐");
            if (SETTINGS.equals(d.route())) return casual ? "빠른 설정 대신 디스플레이 설정에서 " + verb + "어." : "빠른 설정 대신 디스플레이 설정에서 " + verb + "어요.";
            return casual ? verb + "어." : verb + "어요.";
        }
        String reason = casual ? d.why().strip().replace("이에요", "이야").replace("예요", "야").replaceAll("([어아])요(?=[.!?\\s]|$)", "$1") : d.why().strip();
        String why = reason.isEmpty() ? "" : " " + reason + (reason.matches(".*[.!?]$") ? "" : ".");
        String head = casual ? name + " 못 바꿨어." : object + " 바꾸지 못했어요.";
        String way = switch (d.fix()) {
            case FIX_ACCESSIBILITY -> casual ? " 접근성에서 ‘" + Brand.NAME + " 폰 조작’을 켜 주면 바로 바꿔 줄게." : " 접근성에서 ‘" + Brand.NAME + " 폰 조작’을 켜 두면 바로 바꿔 드릴게요.";
            case FIX_DISPLAY -> " 디스플레이 설정에서 ‘" + (Boolean.FALSE.equals(wanted) ? "라이트" : "다크") + "’를 누르면 " + (casual ? "돼." : "돼요.");
            default -> "";
        };
        return head + why + way;
    }
}
