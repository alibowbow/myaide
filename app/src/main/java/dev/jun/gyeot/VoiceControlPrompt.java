package dev.jun.gyeot;

import dev.jun.gyeot.core.VoiceControl;
import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 음성조작 모드's rules for its model: core/VoiceControl.rules with this mode's tools written from the phone tools 퍼레 already has
 * (BuddyTools' declarations, the very acts BuddyActs runs), one line each: "- open_app(app*: 앱 이름 …): 휴대폰에 깔린 앱을 연다".
 * Plain Java: tools/voice_control_eval.py sends the same text.
 */
final class VoiceControlPrompt {
    private VoiceControlPrompt() {}
    private static volatile String rules;

    /**
     * The rules, made once: the tools in compact lines (toolLines(true)). No cap on their size (준, 2026-12-08: "상한을 없애고
     * 최적화는 빡세게 해"): the lines used to be cut to 42 and 18 characters to fit Groq's free minute, which cut what a tool does
     * ("hifi(do*: … 하나 고르기.", "self_open(screen*: 화면 이름.)" lost every op's meaning and every screen's id). Now nothing is
     * cut: what every line repeated is said once in the rules (a value not heard is left out, a tool is called at once).
     */
    static String rules() {
        String r = rules;
        if (r == null) rules = r = VoiceControl.rules(toolLines(true));
        return r;
    }
    /** The rules with the tools' full lines, as before (for the checks' comparison). */
    static String fullRules() { return VoiceControl.rules(toolLines(false)); }
    static String toolLines() { return toolLines(false); }
    /**
     * This mode's tools (VoiceControl.TOOLS) as lines, in BuddyTools' order; compact: every description and value whole, less
     * what the rules say once for all (compact()).
     */
    /**
     * 음성조작's own words for its tools (toolLines(true)), short and whole: {tool, what it does, value, its words, …}. What the
     * judge needs to pick and fill a call, nothing of what 퍼레 needs to speak a result ("결과의 did를 그대로 말한다"). The values'
     * names, types, choices and * come from BuddyTools as ever, so nothing here can drift from what BuddyActs runs: a value
     * named here that the tool lacks fails tools/VoiceControlRegression; a tool or value not here is BuddyTools' own words
     * (compact()). The rules were 5,368 characters with each line cut at 42 and 18 (meaning lost), 7,753 with the full lines.
     */
    static final String[][] TERSE = {
        {"open_app", "깔린 앱을 연다(앱의 알림·권한 화면은 app_settings)", "app", "앱 이름"},
        {"navigate", "길안내를 시작한다(네이버 지도). 자주 가는 곳은 부르는 말 그대로", "destination", "부르는 말(집·회사)·장소·주소", "mode", "걸어서=walk, 버스·지하철=public"},
        {"navigate_end", "지금 길안내를 끝낸다(길안내 중의 '종료해 줘'·'꺼 줘'도)"},
        {"play", "노래·영상·가수를 찾아 튼다(앱을 안 말하면 유튜브 뮤직, '유튜브에서'면 유튜브)", "app", "말한 앱만", "query", "찾을 것"},
        {"media", "지금 나오는 것을 다시 틀기·멈춤·다음 곡·이전 곡", "command", ""},
        {"hifi", "유튜브 뮤직: 유튜브 뮤직이라고 했거나 다른 도구로 못 하는 일(대기열·자리·멈춤 예약·셔플·반복·좋아요). now=지금·다음 곡, liked=좋아요 음악, "
            + "supermix=내 슈퍼믹스, artist=q 가수 노래, song=q 곡, restart=처음부터, seek=n초 자리, forward·back=n초 앞·뒤(기본 10), pick=대기열 n번째(1=다음)나 q 제목, "
            + "until_end=이 곡까지, more=n곡 더 듣고 멈춤, sleep=n분 뒤 멈춤, cancel=멈춤 예약 취소, shuffle·repeat·like·dislike=그 버튼", "do", "하나(뜻은 끝에)", "q", "가수·곡", "n", "초·곡 수·분·번호"},
        {"alarm", "알람을 맞춘다(깨워 줘도)", "hour", "0~23(오후 3시=15)", "minute", ""},
        {"timer", "타이머", "seconds", "초"},
        {"torch", "손전등", "on", ""},
        {"rotation", "화면 방향: 가로·세로 고정, 자동 회전, 반대로", "mode", ""},
        {"video_fullscreen", "앞 영상을 전체 화면으로(true: 전체 화면·꽉 차게·크게) 하거나 나온다(false). 화면 방향 아님", "on", ""},
        {"phone_key", "폰 버튼: 홈 화면·뒤로·최근 앱·알림창·화면 캡처(홈은 길안내 아님)", "key", ""},
        {"volume", "미디어 소리", "level", "0~100", "direction", ""},
        {"brightness", "화면 밝기", "level", "0~100", "direction", ""},
        {"show_alarms", "알람 목록"},
        {"phone_setting", "빠른 설정을 켜고 끈다", "setting", "eye_comfort=블루라이트, dnd=방해 금지", "on", ""},
        {"settings", "설정 화면을 연다(켜고 끄기만이면 phone_setting)", "panel", "battery=절전, timeout=화면 꺼짐 시간, night=블루라이트, apps=앱 목록, data=데이터 사용, cast=화면 공유"},
        {"search", "인터넷 검색", "query", ""},
        {"share", "앱으로 글을 보낸다(받는 사람은 사용자가 고름)", "app", "", "text", ""},
        {"message", "문자를 써 둔다(보내기는 사용자). 이름만 들어도 연락처에서 찾는다", "number", "", "text", "", "who", "받는 사람"},
        {"call", "전화 앱에 번호를 눌러 둔다", "number", "", "who", "받는 사람"},
        {"camera", "카메라", "mode", ""},
        {"calendar_add", "새 일정을 채워 둔다(저장은 사용자). 말한 날짜·시각은 꼭 넣는다", "date", "오늘·내일·모레·YYYY-MM-DD", "hour", "0~23", "minute", "", "minutes", "길이(분)", "place", "", "title", "일정 이름"},
        {"open_url", "웹 페이지", "url", ""},
        {"map_search", "지도에서 장소 찾기(근처 카페 …)", "query", ""},
        {"show_timers", "타이머 화면"},
        {"calendar_view", "그날 일정 보기", "date", "오늘·내일·YYYY-MM-DD"},
        {"memo", "메모 앱에 새 메모를 써 둔다", "app", "", "text", "", "title", ""},
        {"recorder", "녹음 앱"},
        {"app_settings", "한 앱의 정보 화면(알림·권한·저장공간)", "app", ""},
        {"downloads", "다운로드 목록"},
        {"gallery", "갤러리"},
        {"contacts", "연락처(이름을 말하면 그 사람)", "who", ""},
        {"email", "새 메일을 써 둔다(보내기는 사용자)", "subject", "", "to", "메일 주소", "text", "", "who", "받는 사람"},
        {"translate", "번역 앱에서 번역", "text", "", "to", "en·ja·zh-CN·ko …"},
        {"close_app", "앱의 소리를 멈추고 홈으로(app 없으면 앞 앱; 소리만 멈추는 건 media pause)", "app", ""},
        {"home_page", "들퍼레 홈 화면의 그 페이지로", "page", "홈·오늘·LP·오른쪽·왼쪽 …"},
        {"self_open", "들퍼레 앱 화면을 연다(메타 레이더, 휴대폰 보안, 나의학교, 연구실, 작업창, AI 브라우저, 페이지, 마이튜브, 꾸미기, 설정 …)",
            "screen", "화면 이름이나 radar, security, board, lab, work, browser, pages, project, mytube, phone, decor, schedules, settings"},
        {"lp_deck", "LP 페이지의 카세트(tape)·턴테이블(lp) 전환", "deck", ""},
        {"browser_tab", "AI 브라우저의 그 탭으로", "tab", "탭 이름"},
        {"browser_panel", "AI 브라우저의 AI 대화창 열기·닫기", "open", ""},
        {"phone_job", "앱 화면을 보며 여러 단계로 하는 일(배민 지난 메뉴 담기, 쿠팡 장바구니). 한 번에 되는 일은 그 도구로. 결제·송금·은행은 안 함", "app", "", "request", "들은 말 그대로"},
        {"macro", "매크로: run(기본)=이름으로 다시 하기, record→stop=녹화, list, delete, save=방금 폰 작업 저장", "command", "", "name", ""},
    };
    /** TERSE as tool → (""→ what it does, value → its words). */
    static java.util.Map<String, java.util.Map<String, String>> terse() {
        java.util.Map<String, java.util.Map<String, String>> out = new java.util.LinkedHashMap<>();
        for (String[] row : TERSE) {
            java.util.Map<String, String> words = new java.util.LinkedHashMap<>();
            words.put("", row[1]);
            for (int i = 2; i + 1 < row.length; i += 2) words.put(row[i], row[i + 1]);
            out.put(row[0], words);
        }
        return out;
    }
    static String toolLines(boolean shortLines) {
        java.util.Map<String, java.util.Map<String, String>> terse = shortLines ? terse() : java.util.Map.of();
        StringBuilder out = new StringBuilder();
        JSONArray all = BuddyTools.TOOLS;
        for (int i = 0; i < all.length(); i++) {
            JSONObject f = all.optJSONObject(i).optJSONObject("function");
            String name = f.optString("name");
            if (!VoiceControl.TOOLS.contains(name)) continue;
            java.util.Map<String, String> own = terse.getOrDefault(name, java.util.Map.of());
            JSONObject params = f.optJSONObject("parameters"), props = params == null ? null : params.optJSONObject("properties");
            JSONArray required = params == null ? null : params.optJSONArray("required");
            StringBuilder args = new StringBuilder();
            if (props != null) for (Iterator<String> keys = props.keys(); keys.hasNext();) {
                String key = keys.next(); JSONObject p = props.optJSONObject(key);
                boolean need = false; for (int j = 0; required != null && j < required.length(); j++) if (key.equals(required.optString(j))) need = true;
                if (args.length() > 0) args.append("; ");
                // key*: its choices or its type (not for a string), then its words; a value with none of them is its name alone.
                StringBuilder about = new StringBuilder();
                JSONArray choices = p.optJSONArray("enum");
                if (choices != null && choices.length() <= 24) {
                    for (int j = 0; j < choices.length(); j++) { if (j > 0) about.append('|'); about.append(choices.optString(j)); }
                } else if (!"string".equals(p.optString("type"))) about.append(p.optString("type"));
                String words = !shortLines ? p.optString("description") : own.containsKey(key) ? own.get(key) : compact(p.optString("description"));
                if (!words.isBlank()) about.append(about.length() > 0 ? " " : "").append(words.strip());
                args.append(key).append(need ? "*" : "");
                if (about.length() > 0) args.append(": ").append(about);
            }
            String what = !shortLines ? f.optString("description") : own.containsKey("") ? own.get("") : compact(f.optString("description"));
            out.append("- ").append(name).append('(').append(args.toString().strip()).append("): ").append(what).append('\n');
        }
        return out.append(shortLines ? "(*는 꼭 넣는 값. 다른 값은 들은 말에 있을 때만 넣는다. 도구는 묻지 말고 바로 부른다.)" : "(* 표시는 꼭 넣는 값)").toString();
    }
    /** What every line said again, said once in toolLines' last line: a value not heard is left out, a tool is called at once. */
    private static final java.util.regex.Pattern SAID_ONCE = java.util.regex.Pattern.compile(
        "\\s*[,;]?\\s*(?:말하지 않았으면|말 안 했으면) (?:묻지 말고 )?빼기(?:\\([^)]*\\))?|\\s*,\\s*말했으면(?=$|[;)\\s])|^말했으면$"
        + "|\\s*[,:]?\\s*(?:무엇을 틀지 )?묻지 말고 바로(?: 부르고)?[.,]?(?=$|\\s|\\))");
    /** A description without what the rules say once (the meaning, the choices and the examples whole). */
    static String compact(String text) {
        String t = SAID_ONCE.matcher(text == null ? "" : text.strip()).replaceAll("").strip();
        t = t.replaceAll("\\(\\s*\\)", "").replaceAll("\\s{2,}", " ").replaceAll("\\s+([.,;:)])", "$1").replaceAll("[,:]\\s*$", "").strip();
        return t;
    }
}
