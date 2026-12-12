package dev.jun.gyeot;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 퍼레's things to do on the phone as tools the brain calls (OpenAI function calling on Groq), not a line of text it writes
 * and 퍼레 reads back (준: 퍼레가 "{tool:openapp,app:YouTube}"를 그대로 외쳤다; "2번 진행"). Each tool is one BuddyActs act:
 * the call becomes {"tool": name, …its arguments}, and when the brain called a tool without words, 퍼레 says a short line
 * for it (say). The text form (BuddyTalk.ACTS, "할일: {…}") stays for brains without tools.
 */
final class BuddyTools {
    private BuddyTools() {}

    private static JSONObject fn(String name, String description, JSONObject properties, String... required) {
        try {
            JSONObject params = new JSONObject().put("type", "object").put("properties", properties == null ? new JSONObject() : properties);
            if (required.length > 0) params.put("required", new JSONArray(java.util.List.of(required)));
            return new JSONObject().put("type", "function").put("function", new JSONObject().put("name", name).put("description", description).put("parameters", params));
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
    private static JSONObject props(Object... nameTypeDescription) {
        JSONObject p = new JSONObject();
        try {
            for (int i = 0; i + 2 < nameTypeDescription.length; i += 3) {
                String name = (String) nameTypeDescription[i]; Object type = nameTypeDescription[i + 1]; String about = (String) nameTypeDescription[i + 2];
                JSONObject one = new JSONObject().put("description", about);
                if (type instanceof String[] choices) one.put("type", "string").put("enum", new JSONArray(java.util.List.of(choices)));
                else one.put("type", type);
                p.put(name, one);
            }
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
        return p;
    }

    /** The tools, as Groq takes them. */
    static final JSONArray TOOLS = new JSONArray()
        .put(fn("open_app", "휴대폰에 깔린 앱을 연다(그 앱의 알림·권한 설정 화면은 app_settings).", props("app", "string", "앱 이름 (예: 카카오톡, 네이버 지도, YouTube)"), "app"))
        .put(fn("navigate", "목적지까지 길안내를 시작한다(네이버 지도). 저장된 자주 가는 곳은 그 부르는 말 그대로 쓴다.",
            props("destination", "string", "목적지: 부르는 말(집, 회사), 장소 이름이나 주소", "mode", new String[]{"car", "public", "walk", "bicycle"}, "이동 수단(걸어서=walk, 버스·지하철=public, 자전거=bicycle, 차=car), 말하지 않았으면 빼기"), "destination"))
        .put(fn("navigate_end", "지금 하는 길안내(내비게이션)를 끝낸다. '내비게이션 종료해 줘', '길안내 꺼 줘', 길안내 중의 '종료해 줘'.", props()))
        // 준: "기본적으로 노래는 유튜브뮤직에서 틀고 / 앞에 유튜브라고 붙이면 유튜브에서 노래틀기": the default is in the first sentence
        // (음성조작's short line keeps only that), and app is only what was said (BuddyActs.play leaves a model's own 유튜브 out).
        .put(fn("play", "노래·영상을 찾아 튼다(앱을 말하지 않으면 유튜브 뮤직). '유튜브에서 …'라고 하면 유튜브, 멜론·스포티파이도 말하면 거기서.",
            props("query", "string", "찾을 노래·영상 (예: 아이유 신곡)", "app", "string", "말한 앱만(유튜브에서=유튜브), 아니면 빼기"), "query"))
        .put(fn("media", "지금 나오는 음악·영상을 조작한다: 다음 곡, 이전 곡, 멈춤, 다시 틀기. 무엇을 틀지 묻지 말고 바로.", props("command", new String[]{"play", "pause", "next", "previous"}, "play=다시 틀기, pause=멈춤, next=다음 곡, previous=이전 곡"), "command"))
        // 들퍼레 하이파이: YouTube Music driven and checked (core/HiFi's one declaration, the same for every AI of the app)
        .put(dev.jun.gyeot.core.HiFi.tool())
        .put(fn("alarm", "알람을 맞춘다(깨워 줘도).", props("hour", "integer", "시 (0~23, 오후 3시=15, 오전 6시=6, 밤 11시=23)", "minute", "integer", "분"), "hour"))
        .put(fn("timer", "타이머를 시작한다.", props("seconds", "integer", "몇 초"), "seconds"))
        .put(fn("torch", "손전등을 켜거나 끈다.", props("on", "boolean", "켜기 true, 끄기 false"), "on"))
        .put(fn("rotation", "화면 방향: 가로 고정, 세로 고정, 자동 회전, 반대로.", props("mode", new String[]{"landscape", "portrait", "auto", "toggle"}, "방향"), "mode"))
        .put(fn("video_fullscreen", "앞의 영상(유튜브 등)을 전체 화면으로 하거나 나온다(화면 방향 아님). '유튜브 전체 화면으로 해 줘', '영상 화면 전체 크기로 키워 줘'(on true), '전체 화면 꺼 줘'(on false).",
            props("on", "boolean", "전체 화면으로 true, 나오기 false")))
        .put(fn("phone_key", "휴대폰의 버튼을 누른다: 홈 화면으로(home), 뒤로(back), 최근 앱(recents), 알림창 내리기(notifications), 화면 캡처(screenshot: 휴대폰 자체 캡처, 갤러리에 저장). '홈 화면 가 줘', '뒤로 가기', '화면 캡처해 줘'처럼 말할 때(길안내 아님).",
            props("key", new String[]{"home", "back", "recents", "notifications", "screenshot"}, "누를 버튼"), "key"))
        .put(fn("volume", "미디어 소리 크기를 바꾼다.", props("direction", new String[]{"up", "down", "mute", "unmute"}, "올리기·내리기·음소거·음소거 풀기", "level", "integer", "0~100으로 정할 때")))
        .put(fn("brightness", "화면 밝기를 바꾼다(밝게 해 줘, 어둡게 해 줘: 묻지 말고 바로).", props("direction", new String[]{"up", "down"}, "밝게·어둡게", "level", "integer", "0~100으로 정할 때")))
        .put(fn("show_alarms", "맞춰 둔 알람 목록을 보여 준다.", null))
        .put(fn("phone_setting", "빠른 설정을 바로 켜거나 끈다(다크 모드, 절전 모드, 블루투스 …, 묻지 말고 바로).",
            props("setting", dev.jun.gyeot.core.QuickToggles.ids().toArray(new String[0]), "eye_comfort=블루라이트, dnd=방해 금지",
                "on", "boolean", "켜기 true, 끄기 false, 말 안 했으면 빼기"), "setting"))
        .put(fn("settings", "설정 화면을 연다(화면 꺼짐 시간, 알림, 앱 목록 …). 켜고 끄기만 하면 되는 건 phone_setting으로 바로 한다.", props("panel", dev.jun.gyeot.core.DeviceActions.PANEL_NAMES.toArray(new String[0]),
            "어느 설정: dnd=방해 금지, battery=절전 모드, timeout=화면 꺼짐 시간, night=블루라이트, notifications=알림, apps=앱 목록, rotate=자동 회전, data=데이터 사용, cast=화면 공유"), "panel"))
        .put(fn("search", "인터넷에서 검색한다.", props("query", "string", "검색어"), "query"))
        // 앱이 열어 둔 공식 길 (준: "4번")
        .put(fn("share", "카카오톡 같은 앱으로 글을 보낸다(받는 친구는 사용자가 고른다).", props("text", "string", "보낼 글", "app", "string", "앱 이름 (예: 카카오톡), 말하지 않았으면 빼기"), "text"))
        .put(fn("message", "문자 메시지를 써 둔다(보내기는 사용자가 누른다). 받는 사람 이름만 말해도 연락처에서 찾으니 번호를 묻지 마.", props("who", "string", "받는 사람 이름 (예: 엄마)", "number", "string", "전화번호를 말했으면", "text", "string", "보낼 글"), "text"))
        .put(fn("call", "전화 앱에 번호를 눌러 둔다(통화는 사용자가 누른다).", props("who", "string", "받는 사람 이름", "number", "string", "전화번호를 말했으면")))
        .put(fn("camera", "카메라를 연다.", props("mode", new String[]{"photo", "selfie", "video"}, "사진·셀카·동영상")))
        .put(fn("calendar_add", "캘린더에 새 일정을 채워 둔다(저장은 사용자가 누른다). 날짜·시각을 말했으면 date·hour·minute에 꼭 넣는다.",
            props("title", "string", "일정 이름 (예: 치과)", "date", "string", "날짜: 오늘·내일·모레 또는 YYYY-MM-DD", "hour", "integer", "시작 시각의 시, 24시간제 (오후 3시 → 15, 오전 10시 → 10)", "minute", "integer", "시작 시각의 분 (정각이면 0)", "minutes", "integer", "길이(분), 말했으면", "place", "string", "장소, 말했으면"), "title", "date"))
        .put(fn("open_url", "웹 페이지를 연다.", props("url", "string", "주소 (예: naver.com)"), "url"))
        .put(fn("map_search", "지도에서 장소를 찾는다(근처 카페, 맛집 …).", props("query", "string", "찾을 것"), "query"))
        // 더 많은 공식 길 (2026-11-26): the clock's timers, the calendar's day, a memo, a recorder, an app's info, files, photos, people, mail, a translator
        .put(fn("show_timers", "시계 앱의 타이머 화면을 보여 준다.", null))
        .put(fn("calendar_view", "캘린더 앱에서 그날 일정을 보여 준다(오늘 일정, 다음 주 금요일 일정 …).", props("date", "string", "오늘·내일·모레 또는 YYYY-MM-DD, 말하지 않았으면 빼기")))
        .put(fn("memo", "메모 앱(삼성 노트, Google Keep …)에 새 메모를 써 둔다(저장은 그 앱에서 사용자가).",
            props("text", "string", "메모할 글", "title", "string", "메모 제목, 말했으면", "app", "string", "앱 이름, 말하지 않았으면 빼기"), "text"))
        .put(fn("recorder", "음성 녹음 앱을 연다.", null))
        .put(fn("app_settings", "어떤 앱의 정보 화면(알림·권한·저장공간)을 연다. '카카오톡 알림 설정 열어 줘'처럼 한 앱의 설정일 때. 바꾸는 건 사용자가 한다.", props("app", "string", "앱 이름 (예: 카카오톡)"), "app"))
        .put(fn("downloads", "받은 파일(다운로드) 목록을 연다.", null))
        .put(fn("gallery", "사진·동영상 갤러리를 연다.", null))
        .put(fn("contacts", "연락처 앱을 연다. 사람 이름을 말하면 그 사람 연락처를 연다.", props("who", "string", "사람 이름, 말했으면")))
        .put(fn("calculator", "계산해서 답을 말해 준다(곱하기, 퍼센트, 나눠 내기 …). 식이 없으면 계산기 앱을 연다.", props("expression", "string", "계산식 (예: 35000*0.15, (12000+8000)/3, 3만5천*3)")))
        .put(fn("email", "메일 앱에 새 메일을 써 둔다(보내기는 사용자가 누른다).",
            props("to", "string", "받는 메일 주소, 말했으면", "who", "string", "받는 사람 이름, 말했으면", "subject", "string", "제목", "text", "string", "내용")))
        .put(fn("translate", "번역 앱(파파고·Google 번역)에서 글을 번역해 보여 준다. 짧은 말은 너가 바로 말해 줘도 돼.",
            props("text", "string", "번역할 글", "to", "string", "어느 말로 (en, ja, zh-CN, ko, es, fr, de, vi …), 말하지 않았으면 빼기"), "text"))
        // 준: "실시간 음악생성 lyria 연동 실패" (음악 만들어 달라는 말에 유튜브를 찾았다), "유튜브 꺼줘 실패" ('잠깐 멈출게'만), "우측 lp페이지 전환도 못알아들어"
        .put(fn("make_music", "음악을 그 자리에서 새로 만들어 튼다(Lyria 실시간 음악 생성): 묻지 말고 바로, 분위기를 말하지 않았으면 너가 골라. '음악 만들어 줘', '배경음악 만들어 줘', '잔잔한 피아노 만들어 틀어 줘'처럼 만들어 달라고 할 때. 있는 노래를 찾아 틀 때는 play.",
            props("mood", "string", "분위기·장르·악기를 영어로 짧게 (예: calm piano, warm / upbeat lo-fi hip hop / cozy jazz cafe)", "bpm", "integer", "빠르기 60~200, 말하지 않았으면 빼기"), "mood"))
        .put(fn("close_app", "앱을 끈다: 그 앱에서 나오는 소리를 멈추고 홈 화면으로 나간다. '유튜브 꺼 줘', '그 앱 닫아 줘', '이거 꺼 줘'처럼 앱을 끄라고 할 때(소리만 멈추라는 말은 media pause). 어느 앱인지 말하지 않았으면 묻지 말고 app 없이 불러: 지금 앞에 있는 앱을 끈다.",
            props("app", "string", "끌 앱 이름, 말했으면 (예: 유튜브). 말하지 않았으면 묻지 말고 빼기(지금 앞의 앱을 끈다)")))
        .put(fn("home_page", "들퍼레 홈 화면의 페이지로 넘긴다: 홈, 왼쪽 페이지(오늘 또는 Claude Code), 사용자가 넣은 페이지(LP 등)는 그 이름, 또는 오른쪽·왼쪽.",
            props("page", "string", "페이지 이름 (홈, 오늘, LP, 오른쪽, 왼쪽 …)"), "page"))
        .put(fn("self_open", "들퍼레 앱 안의 화면을 연다. 메타 레이더, 휴대폰 보안, 나의학교, 연구실, 작업창, AI 브라우저, 페이지, 마이튜브, 꾸미기, 설정 등.",
            props("screen", "string", "화면 이름. ID도 된다: radar, security, board, lab, work, browser, pages, project, mytube, phone, decor, schedules, settings"), "screen"))
        .put(fn("lp_deck", "카세트·턴테이블 전환. 들퍼레 LP 페이지에서 카세트(tape)와 턴테이블(lp) 모드를 바꾼다.",
            props("deck", new String[]{"tape", "lp"}, "tape=카세트, lp=턴테이블"), "deck"))
        .put(fn("browser_tab", "AI 브라우저 탭 전환. 열려 있는 탭 중 이름이 맞는 탭으로 바꾼다.",
            props("tab", "string", "탭 이름. 예: TradingView, 트레이딩뷰"), "tab"))
        .put(fn("browser_panel", "AI 대화창 열기·닫기. AI 브라우저의 AI 대화창(패널)을 열거나 닫는다.",
            props("open", "boolean", "열기 true, 닫기 false"), "open"))
        // 문 하나 (준): 무슨 일이든 퍼레가 직접 맡는다. 여러 단계·오래 걸리는 일은 앱의 엔진에 넘긴다 (BuddyHands).
        // Short: they go with every turn (Groq's free tier counts tokens a minute); JOBS_RULE in the rule says when to use which.
        .put(fn("phone_job", "앱 화면을 보며 여러 단계로 조작하는 일(배민에서 지난번 메뉴 다시 담기, 쿠팡 장바구니에 담기, 카톡 단톡방 공지 읽기). 한 번에 끝나는 일(앱 열기·알람·길 안내·노래)은 그 도구로. 결제·송금·은행 앱은 안 하고 결제 직전에 멈춤.",
            props("request", "string", "할 일, 사용자의 말대로", "app", "string", "앱 이름, 말했으면"), "request"))
        .put(fn("web_job", "AI 브라우저로 웹사이트에서 여러 단계로 하는 일(파일 받기·올리기, 신청서 채우기, 로그인한 페이지 읽기). 검색은 search, 주소 열기는 open_url.",
            props("request", "string", "할 일, 사용자의 말대로", "url", "string", "시작 주소, 알면"), "request"))
        .put(fn("work_job", "길게 할 일을 작업창에 맡긴다(보고서·글 쓰기, 조사·분석, 코딩). 짧은 질문은 도구 없이 답해.",
            props("request", "string", "맡길 일, 사용자의 말대로"), "request"))
        .put(fn("schedule_job", "정한 때마다 저절로 할 일을 예약한다(매일 아침 7시에 새 공고 찾기). 깨우는 알람은 alarm, 일정은 calendar_add.",
            props("request", "string", "그때마다 할 일", "repeat", new String[]{"once", "daily", "weekdays", "weekly", "monthly", "interval"}, "한 번·매일·평일·매주·매월·몇 시간(며칠)마다",
                "time", "string", "HH:MM, 24시간제", "date", "string", "once면 오늘·내일·YYYY-MM-DD", "day", "integer", "weekly면 요일 1=월~7=일",
                "every", "integer", "interval이면 N", "unit", new String[]{"hour", "day"}, "every의 단위", "url", "string", "웹사이트 일이면 시작 주소"), "request", "time"))
        .put(fn("research_job", "연구실에 새 연구를 맡긴다(연구원들이 스스로 조사·토론·실험해 결론까지): '…을 연구해 줘'.",
            props("question", "string", "연구할 질문, 사용자의 말대로"), "question"))
        // 매크로 (MacroActs): steps the user did by hand once, done again by name with no AI.
        .put(fn("macro", "매크로: 사용자가 손으로 한 화면 조작을 녹화(record, 다 하면 stop)해 두고 이름으로 그대로 다시 한다(run). 목록 list, 지우기 delete, 방금 한 폰 작업을 매크로로 저장 save.",
            props("command", new String[]{"run", "record", "stop", "list", "delete", "save"}, "기본 run", "name", "string", "매크로 이름, 말했으면")))
        // 앱 없이 퍼레가 직접 (답은 도구가 정한다: 지어내지 않게)
        .put(fn("stopwatch", "너(퍼레)의 스톱워치: 시작, 지금 몇 초째인지, 멈추기.", props("command", new String[]{"start", "check", "stop"}, "시작·지금 몇 초째·멈추기"), "command"))
        .put(fn("coin", "동전을 던져 앞면·뒷면을 정한다(결과는 도구가 정한다).", null))
        .put(fn("dice", "말로 주사위를 굴려 숫자를 정한다(결과는 도구가 정한다). 홈 화면에 주사위 장난감을 꺼내 달라면 buddy_toy, 넣어·치워는 buddy_toy 치우기.",
            props("count", "integer", "주사위 개수(1~5), 말하지 않았으면 빼기", "sides", "integer", "면 수, 말하지 않았으면 빼기")))
        .put(options())
        .put(fn("world_time", "다른 도시·나라의 지금 시각과 시차를 알려 준다.", props("place", "string", "도시나 나라 (예: 뉴욕, 파리)", "zone", "string", "IANA 시간대를 알면 (예: America/New_York)"), "place"))
        .put(fn("count_days", "그날까지 며칠 남았는지, 그날부터 며칠 지났는지, 며칠 뒤·전이 언제인지 센다.",
            props("date", "string", "YYYY-MM-DD, 오늘, 또는 크리스마스 같은 날 이름", "label", "string", "그날의 이름 (예: 여행, 시험), 말했으면", "add_days", "integer", "며칠 뒤(전이면 음수)가 언제냐고 물을 때 그 날 수"), "date"))
        // 하루 타임라인 (2단계): the past from the day's own lines (core/DayLog); the tool says the answer, so nothing is made up.
        // Light (it goes every turn): the days come from the user's own words (DayLog.period); "from"/"to" (YYYY-MM-DD) are read
        // when a brain adds them (BuddyPrompt.loose, the text form) but not asked for here.
        .put(fn("day_recall", "지난 일과 지난 대화(내가 뭐라고 했는지)를 하루 기록·대화 기록에서 찾아 답한다.",
            props("query", "string", "말한 대로"), "query"))
        // ── 사건 트리거 (stage 2, BuddyTriggers · core/Triggers): "…하면 …" by what happens, not by the clock ──
        // Short (it goes with every turn): who and text of a message, the reminder, the device are read from the user's own words.
        .put(fn("when_event", "어떤 일이 생기면 할 일을 걸어 둔다(…하면 알려 줘: 알림, 도착·출발, 차 타기, 충전, 가격). 걸어 둔 것 묻기·끄기·지우기도. 정한 시각은 schedule_job.",
            props("command", new String[]{"make", "list", "off", "on", "delete"}, "기본 make", "when", "string", "조건, 사용자의 말대로",
                "then", new String[]{"tell", "open_app", "navigate", "play", "message", "phone_job", "web_job", "work_job"}, "기본 tell",
                "what", "string", "앱·목적지·노래·할 일·받는 사람", "every", "boolean", "매번이면 true")))
        // ── end of 사건 트리거 ──
        // 퍼레 itself (준: "음성대화로 퍼레의 상호작용이 안돼"): its toys, its clothes, its plays on the home screen
        // Hundreds of names (준: "시킬 수 있는 목록 … 아직 부족"): the brain says it in its own words, the phone finds the name (BuddyBoard.find).
        .put(fn("buddy_toy", "너(퍼레)의 장난감을 홈 화면에 꺼내서 갖고 논다(꺼내 줘, 갖고 놀아 봐: 묻지 말고 바로). 넣어·집어넣어·치워·정리해는 꺼내기가 아니라 toy \"치우기\".", props("toy", "string", "장난감 이름. 이게 다 있어(없다고 하지 마): " + BuddyBoard.allToys()), "toy"))
        .put(outfit())
        .put(fn("buddy_move", "너(퍼레)가 홈 화면에서 놀이·동작을 한다(춤, 점프, 요가 …).", props("play", "string", "놀이 이름 (예: " + BuddyBoard.sample(BuddyBoard.PLAYS, 16) + ")"), "play"))
        .put(fn("buddy_wish", "너(퍼레)가 갖고 싶은데 아직 없는 것을 소원 목록에 적는다(사용자가 만들어 줄 수도 있어).", props("thing", "string", "갖고 싶은 것 (예: 트램펄린)"), "thing"))
        // 퍼레 itself, asked by the user: what to keep in mind or let go, what to call them, a quiet while
        .put(fn("remember", "사용자가 기억해 달라고 한 것을 너(퍼레)의 기억에 적어 둔다(예: 차는 지하 2층에 세웠어).",
            props("fact", "string", "기억할 것을 '사용자는 …' 한 문장으로, 45자 안쪽", "private", "boolean", "남이 알면 곤란한 이야기(고민·걱정)면 true"), "fact"))
        .put(fn("forget", "사용자가 잊어 달라고 하거나 '그건 틀렸어 지워'라고 한 너(퍼레)의 기억을 지운다. 방금 잊은 걸 되돌려 달라면 undo.",
            props("what", "string", "잊을 기억의 핵심 말 (예: 고양이, 이직 고민)", "undo", "boolean", "방금 잊은 걸 되돌릴 때 true")))
        .put(fn("call_me", "너(퍼레)가 사용자를 부르는 호칭을 바꾼다.", props("title", "string", "부를 호칭 (예: 주인공님, 형)"), "title"))
        .put(fn("quiet", "너(퍼레)가 홈 화면에서 먼저 말을 걸지 않고 조용히 있는다(부르면 대답은 해). 다시 말 걸어도 되면 0.", props("hours", "number", "몇 시간 (0~12), 말하지 않았으면 빼기")));
    /** pick: one of the choices said (an array the props helper does not make). */
    private static JSONObject options() {
        try {
            JSONObject list = new JSONObject().put("type", "array").put("description", "고를 것들 (예: 짜장면, 짬뽕)").put("items", new JSONObject().put("type", "string"));
            return fn("pick", "몇 가지 중에서 하나를 골라 준다(정해 줘, 골라 줘). 결과는 도구가 정한다.", new JSONObject().put("options", list), "options");
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
    /** buddy_outfit: one or more things to wear (an array the props helper does not make). */
    private static JSONObject outfit() {
        try {
            JSONObject items = new JSONObject().put("type", "array").put("description", "입을 것(여러 개 가능). 기본=다 벗고 원래 모습, 아무거나=퍼레가 골라 입기. 예: " + BuddyBoard.sample(BuddyBoard.CLOTHES, 16))
                .put("items", new JSONObject().put("type", "string"));
            return fn("buddy_outfit", "너(퍼레)의 옷·모자·소품을 갈아입는다.", new JSONObject().put("items", items), "items");
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    /**
     * 퍼레's own tools (준: "퍼레의 판단력"): its toys, clothes, plays and wishes, and what the user asks of it (remember, forget,
     * what to call them, a quiet while). Sent only when the words are about 퍼레 (self), so most turns weigh less; a coin, dice,
     * a pick, a sum, another city's time and the days to a day need no app but are answers, sent with the phone's.
     */
    static final java.util.Set<String> OWN = java.util.Set.of("buddy_toy", "buddy_outfit", "buddy_move", "buddy_wish", "remember", "forget", "call_me", "quiet");
    /** The tools sent every turn (all but 퍼레's own), and 퍼레's own (OWN). */
    static final JSONArray PHONE = only(false), SELF = only(true);
    private static JSONArray only(boolean own) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < TOOLS.length(); i++) {
            JSONObject t = TOOLS.optJSONObject(i);
            if (OWN.contains(t.optJSONObject("function").optString("name")) == own) out.put(t);
        }
        return out;
    }
    /**
     * The answer to a forced retry when there is nothing to do after all (a question, small talk): the brain may say so
     * rather than make up a tool (준: "내일 일정 뭐야" was forced into one). Never an act.
     */
    static final JSONObject NOTHING = fn("nothing", "부탁받은 할 일이 없을 때(질문·잡담) 부른다.", null);
    /** The tools for what was said: its groups' (groups), with MORE for anything else. */
    static JSONArray forTurn(String said) { return forTurn(said, ""); }

    // ── 도구 묶음: the tools a turn is about ─────────────────────────

    /**
     * 도구 묶음 (퍼레 두뇌 2.0 1단계, "도구 55개를 8묶음 정도로 나누고, 매번 1~2묶음만"): the tools in ten groups by what they are
     * for. A turn sends the groups its words (and the last exchange's) are about, read on the phone at once with no model (the
     * understanding step: a model call before every answer would cost a second's wait), the answers that need no app every
     * turn, and MORE: a missed word costs one more request with every tool, never a thing not done. Until then the voice talk
     * sent all 49 phone tools, about 15,000 characters, with every turn, "안녕" too.
     */
    static final java.util.List<String> GROUPS = java.util.List.of("answer", "apps", "media", "time", "places", "talk", "plan", "device", "jobs", "self");
    static final java.util.Map<String, String> GROUP = java.util.Map.ofEntries(
        java.util.Map.entry("calculator", "answer"), java.util.Map.entry("coin", "answer"), java.util.Map.entry("dice", "answer"), java.util.Map.entry("pick", "answer"),
        java.util.Map.entry("world_time", "answer"), java.util.Map.entry("count_days", "answer"), java.util.Map.entry("stopwatch", "answer"), java.util.Map.entry("day_recall", "answer"),
        java.util.Map.entry("open_app", "apps"), java.util.Map.entry("close_app", "apps"), java.util.Map.entry("app_settings", "apps"), java.util.Map.entry("home_page", "apps"),
        java.util.Map.entry("self_open", "apps"), java.util.Map.entry("browser_tab", "apps"), java.util.Map.entry("browser_panel", "apps"),
        java.util.Map.entry("camera", "apps"), java.util.Map.entry("gallery", "apps"), java.util.Map.entry("downloads", "apps"), java.util.Map.entry("recorder", "apps"),
        java.util.Map.entry("memo", "apps"), java.util.Map.entry("contacts", "apps"),
        java.util.Map.entry("play", "media"), java.util.Map.entry("media", "media"), java.util.Map.entry("hifi", "media"), java.util.Map.entry("make_music", "media"), java.util.Map.entry("lp_deck", "media"),
        java.util.Map.entry("alarm", "time"), java.util.Map.entry("timer", "time"), java.util.Map.entry("show_alarms", "time"), java.util.Map.entry("show_timers", "time"),
        java.util.Map.entry("navigate", "places"), java.util.Map.entry("map_search", "places"), java.util.Map.entry("navigate_end", "places"),
        java.util.Map.entry("call", "talk"), java.util.Map.entry("message", "talk"), java.util.Map.entry("share", "talk"), java.util.Map.entry("email", "talk"), java.util.Map.entry("translate", "talk"),
        java.util.Map.entry("calendar_add", "plan"), java.util.Map.entry("calendar_view", "plan"), java.util.Map.entry("when_event", "plan"), java.util.Map.entry("schedule_job", "plan"),
        java.util.Map.entry("torch", "device"), java.util.Map.entry("rotation", "device"), java.util.Map.entry("video_fullscreen", "device"), java.util.Map.entry("phone_key", "device"), java.util.Map.entry("volume", "device"), java.util.Map.entry("brightness", "device"),
        java.util.Map.entry("phone_setting", "device"), java.util.Map.entry("settings", "device"),
        java.util.Map.entry("search", "jobs"), java.util.Map.entry("open_url", "jobs"), java.util.Map.entry("phone_job", "jobs"), java.util.Map.entry("web_job", "jobs"),
        java.util.Map.entry("work_job", "jobs"), java.util.Map.entry("research_job", "jobs"), java.util.Map.entry("macro", "jobs"),
        java.util.Map.entry("buddy_toy", "self"), java.util.Map.entry("buddy_outfit", "self"), java.util.Map.entry("buddy_move", "self"), java.util.Map.entry("buddy_wish", "self"),
        java.util.Map.entry("remember", "self"), java.util.Map.entry("forget", "self"), java.util.Map.entry("call_me", "self"), java.util.Map.entry("quiet", "self"));
    /** Each group's words, generous on purpose (a word too many sends a few tools more; a word too few, one more request). */
    private static final java.util.Map<String, java.util.regex.Pattern> GROUP_WORDS = java.util.Map.of(
        "apps", java.util.regex.Pattern.compile("열어|열기|열 ?래|켜 ?줘|실행|앱|어플|꺼 ?줘|닫아|종료|나가|카메라|사진|셀카|찍어|동영상|갤러리|앨범|사진첩|다운로드|받은 ?파일|녹음|메모|적어|연락처|번호|권한|알림 ?설정|앱 ?정보|홈 ?화면|페이지|넘겨|넘어가|LP|위젯|화면"
            // 들퍼레 자기제어 (self_open·browser_tab·browser_panel): 이 낱말이 없으면 그 도구가 두뇌에 가지 않는다.
            + "|브라우저|탭|대화창|레이더|연구실|작업창|마이튜브|나의 ?학교|휴대폰 ?보안|꾸미기", java.util.regex.Pattern.CASE_INSENSITIVE),
        "media", java.util.regex.Pattern.compile("노래|음악|곡|틀어|틀자|재생|멈춰|그만|일시 ?정지|정지|다음|이전|볼륨|소리|유튜브|멜론|스포티파이|지니|벅스|영상|뮤비|플레이|들려|bgm|만들어|연주"
            + "|하이파이|LP|엘피|카세트|턴테이블|테이프|셔플|반복|대기열|처음부터|까지만|잠들|수면|좋아요|싫어요|되감|빨리 ?감|\\d+ ?초 ?(앞|뒤)|\\d+ ?분 ?(뒤|후)에? ?.{0,6}(꺼|끄|멈)", java.util.regex.Pattern.CASE_INSENSITIVE),
        "time", java.util.regex.Pattern.compile("알람|깨워|타이머|\\d+ ?(분|초|시간) ?(뒤|후|동안|만)|스톱워치|몇 ?시|\\d+ ?시|맞춰|재 ?줘|재 ?봐|분만|초만"),
        "places", java.util.regex.Pattern.compile("길|가는|가자|갈래|갈게|내비|네비|안내|지도|어디|근처|맛집|카페|식당|병원|약국|주유소|편의점|도착|출발|경유|들렀|집으로|집에|회사로|회사에|역으로|공항|운전|걸어서|지하철|버스|자전거|택시|몇 ?분 ?걸"),
        "talk", java.util.regex.Pattern.compile("전화|통화|문자|메시지|카톡|카카오톡|보내|공유|메일|이메일|답장|번역|영어로|일본어로|중국어로"),
        "plan", java.util.regex.Pattern.compile("일정|캘린더|달력|약속|스케줄|예약|[가-힣]면(\\s|$|,)|마다|매번|매일|매주|매달|내일|모레|다음 ?주|주말|기념일|생일|회의|미팅|리마인드|잊지 ?않게|알려 ?줘|알림"),
        "device", java.util.regex.Pattern.compile("손전등|플래시|캡처|캡쳐|스크린샷|스샷|가로|세로|회전|전체 ?화면|전체 ?크기|꽉 ?차게|풀 ?스크린|홈 ?화면|바탕 ?화면|홈으로|뒤로|이전 ?화면|최근 ?앱|알림 ?창|밝기|어둡|밝게|볼륨|소리|무음|진동|음소거|설정|와이파이|wifi|블루투스|다크|절전|비행기|방해 ?금지|핫스팟|nfc|데이터|위치|블루라이트|편안하게|켜|꺼|끄", java.util.regex.Pattern.CASE_INSENSITIVE),
        "jobs", java.util.regex.Pattern.compile("검색|찾아|알아봐|조사|연구|분석|보고서|정리하|정리해|문서|회의록|만들어|써 ?줘|작성|코드|코딩|프로그램|사이트|홈페이지|웹|주소|링크|url|업로드|올려|받아|pdf|파일|읽어|공지|단톡|배민|쿠팡|요기요|주문|담아|장바구니|매크로|녹화|스튜디오|자동으로|대신 ?해|해 ?놔|해 ?둬|여러 ?단계|인터넷", java.util.regex.Pattern.CASE_INSENSITIVE));
    /** The groups said and the last exchange (before) are about: always the answers; 퍼레's own when the words are about 퍼레. */
    static java.util.Set<String> groups(String said, String before) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>(); out.add("answer");
        String now = said == null ? "" : said, then = before == null ? "" : before;
        for (String g : GROUPS) {
            java.util.regex.Pattern words = GROUP_WORDS.get(g);
            if (words != null && (words.matcher(now).find() || words.matcher(then).find())) out.add(g);
        }
        if (self(now) || self(then)) out.add("self");
        return out;
    }
    /**
     * More of the tools than were sent (MORE): called when the thing asked is not among them. The talk asks again with every
     * tool (BuddyTalk.withBrain); it is never an act itself.
     */
    static final JSONObject MORE = fn("more", "여기 없는 할 일 도구가 필요할 때만 부른다(다른 도구 목록을 다 받아 다시 고른다). 잡담·질문엔 부르지 마.", null);
    /** The tools for what was said and the last exchange: its groups' (groups), with MORE unless every group goes. */
    static JSONArray forTurn(String said, String before) {
        java.util.Set<String> chosen = groups(said, before);
        if (chosen.containsAll(GROUPS)) return TOOLS;
        JSONArray out = new JSONArray();
        for (int i = 0; i < TOOLS.length(); i++) {
            JSONObject t = TOOLS.optJSONObject(i);
            if (chosen.contains(GROUP.getOrDefault(t.optJSONObject("function").optString("name"), "apps"))) out.put(t);
        }
        return out.put(MORE);
    }
    /** Whether the brain asked for more of the tools (MORE). */
    static boolean more(JSONArray calls) {
        for (int i = 0; calls != null && i < calls.length(); i++) { JSONObject c = calls.optJSONObject(i); if (c != null && "more".equals(c.optString("name").strip())) return true; }
        return false;
    }
    /** The tools for a retry that must call one: all of them, and NOTHING. */
    static JSONArray orNothing() {
        JSONArray out = new JSONArray();
        for (int i = 0; i < TOOLS.length(); i++) out.put(TOOLS.opt(i));
        return out.put(NOTHING);
    }
    /** Names of 퍼레's things that are also the phone's (손전등 켜 줘, 카메라, 노래 틀어 줘): they alone do not make the words about 퍼레. */
    private static final java.util.Set<String> SHARED = java.util.Set.of("손전등", "플래시", "카메라", "사진기", "지도", "노래", "비행기", "정리", "안녕", "바이바이", "마이크",
        "헤드폰", "헤드셋", "커피", "운동", "축구", "수영", "간식", "우산", "도시락", "독서", "볼링", "농구", "낚시", "도미노", "배드민턴", "화분", "망원경",
        "그림그리기", "물주기", "기타치기");
    /** What is asked of 퍼레 itself, without spaces: to wear, to take out or put away, to play, to remember, forget, call or be quiet. */
    private static final java.util.regex.Pattern ABOUT_SELF = java.util.regex.Pattern.compile("입어|입자|입을래|입혀|벗어|갈아입|옷|모자|안경|꺼내|치워|장난감|놀자|놀아|놀이|해봐|보여줘|춤|노래(?:해|불러)|소원"
        + "|퍼레(?:야)?(?:너|넌|네가)|기억해|기억해줘|기억해둬|잊어|잊지|지워|까먹어|틀렸|되돌려|(?:이)?라고(?:불러|부를|해줘)|부르지마|호칭|조용히|말걸지|말걸어|말시키지");
    /**
     * Words that play with one of the shared things, or ask whether 퍼레 has it ("볼링 하자", "볼링 치자", "농구 할래?", "볼링 있어?";
     * 준: "볼링이 있는데 없다고해": "볼링" alone is the sport, and without its tools the brain said 퍼레 had none). Not going out to
     * play it ("볼링 치러 가자": 치러).
     */
    private static final java.util.regex.Pattern PLAY_WITH = java.util.regex.Pattern.compile("^(?:(?:우리|나랑|같이|퍼레야?|너)*)?(?:%s)(?:공|핀|놀이|게임)?(?:을|를|은|는|이|도|좀|한판|한게임|한번|하나)*(?:하자|해|할래|할까|할래요|하고놀|치자|칠래|칠까|쳐|해봐|쳐봐|놀자|있어|있니|있지|있나|있는|있잖아|없어|없니|꺼내|보여|갖고|가지고)");
    /** Whether said is about 퍼레 itself: one of its things by name (two letters or more), or a thing asked of it. A wrong yes costs only a few tokens. */
    static boolean self(String said) {
        if (said == null) return false;
        String bare = said.replaceAll("[\\s\\p{Punct}·…~]+", "");
        if (bare.isEmpty()) return false;
        if (ABOUT_SELF.matcher(bare).find()) return true;
        for (java.util.Map<String, String> things : java.util.List.of(BuddyBoard.TOYS, BuddyBoard.CLOTHES, BuddyBoard.PLAYS))
            for (String name : things.keySet()) {
                String k = name.replace(" ", ""); if (k.length() < 2 || !bare.contains(k)) continue;
                if (!SHARED.contains(k)) return true;
                if (java.util.regex.Pattern.compile(String.format(PLAY_WITH.pattern(), java.util.regex.Pattern.quote(k))).matcher(bare).find()) return true;
            }
        return false;
    }

    /**
     * The jobs that take more than one step (준, "문 하나"): 퍼레 hands them to the app's engines itself, never sends the user to
     * another screen ("작업으로 맡기기를 눌러 주세요"); the same words go with the text form (BuddyPrompt.ACTS).
     */
    static final String JOBS_RULE = "여러 단계가 필요한 일도 너가 직접 도구로 맡아: 앱 화면에서 여러 단계로 하는 일(배민에서 지난번 메뉴 다시 담기, 카톡 단톡방 공지 읽기)은 phone_job, "
        + "웹사이트에서 하는 일(유튜브 스튜디오에 영상 올리기, 파일 받기, 신청서 채우기, 로그인한 페이지 읽기)은 web_job, 길게 쓰거나 조사·분석·코딩할 일(보고서 쓰기, 앱 코드 짜기)은 work_job, "
        + "정한 때마다 저절로 할 일(매일 아침 7시에 …)은 schedule_job, 연구해 달라는 일은 research_job, 녹화해 둔 매크로(출근 체크 해 줘)나 매크로 녹화는 macro. 한 번에 끝나는 일(앱 열기, 알람, 길 안내, 노래 틀기, 검색)은 원래 도구로 해. "
        + "이런 일도 못 한다고 하거나 사용자에게 직접 하라고 하지 말고 그 도구를 바로 불러. ";
    /**
     * The past asked about (하루 타임라인): never answered from what the brain thinks it remembers; day_recall finds it in the
     * day's own lines and says it (the same words go with the text form, BuddyPrompt.ACTS).
     */
    static final String RECALL_RULE = "사용자가 지난 일(지난주 그 집, 어제 한 일, 그저께 주문한 것, 저번에 간 곳, 지난번에 자기가 뭐라고 했는지)을 물으면 짐작해서 답하지 말고 꼭 day_recall을 불러: 하루 기록과 지난 대화에서 찾아 시각과 함께 말해 주니 너는 '찾아볼게!'처럼 짧게만 말해. "
        // 기억 2.0: a promise bound to a time or an event is kept by a tool, or not made.
        + "'내일 아침에 알려 줄게', '도착하면 말해 줄게' 같은 약속은 그걸 거는 도구(when_event·schedule_job·alarm)를 부를 때만 해. 날씨(비·눈 오면)처럼 걸 수 없는 건 약속하지 말고 못 한다고 말해. ";
    /** 사건 트리거 (stage 2): events, not times, go to when_event; the same words go with the text form (BuddyPrompt.ACTS). */
    static final String EVENTS_RULE = "어떤 일이 생기면 할 일(집에 도착하면 알려 줘, 차 타면 지도 켜 줘, 충전 다 되면, 배달 출발하면, 비트코인 1억 넘으면)은 when_event로 걸어 둬(매번이면 every). 걸어 둔 걸 묻거나 끄거나 지우는 것도 when_event. "
        + "그때 문자·카톡을 보내 달라면 then=message로 걸어(보내기는 사용자가 눌러). ";
    /** The rule for the brain with tools (in place of BuddyTalk.ACTS). */
    static final String RULE = rule(true);
    /** The rule for the brain with the tools sent: 퍼레's own named only when they are (else it might call one not there). */
    static String rule(boolean self) {
        return "- 사용자가 휴대폰에서 할 일을 부탁하면(앱 열기, 길 안내, 지도에서 찾기, 노래·영상 찾아 틀기, 음악 멈춤·다음 곡, 알람, 타이머, 타이머 화면, 스톱워치, 손전등, 화면 방향, 소리 크기, 밝기, 방해 금지·절전 같은 설정 화면, 앱 정보 화면, 검색, 카톡으로 보내기, 문자 쓰기, 메일 쓰기, 전화 걸 준비, 카메라, 갤러리, 연락처, 녹음, 메모, 다운로드, 일정 넣기·보기, 웹 페이지 열기, 번역) 도구를 불러서 너가 직접 해. "
        + "동전 던지기, 주사위, 골라 주기, 계산, 다른 나라 시각, 며칠 남았는지 세기는 답을 지어내지 말고 꼭 coin·dice·pick·calculator·world_time·count_days 도구를 불러. 답은 도구가 말해 주니 너는 '던져 볼게!'처럼 짧게만 말해. "
        + RECALL_RULE
        + JOBS_RULE + EVENTS_RULE
        + (self ? "너(퍼레) 자신에게 하는 부탁(장난감 꺼내기, 옷 갈아입기·벗기, 춤·점프 같은 놀이)도 buddy_toy·buddy_outfit·buddy_move 도구로 직접 해. 사용자가 '기억해 둬', '잊어 줘', '그건 틀렸어 지워'라고 하면 remember·forget을 불러(방금 잊은 걸 되돌려 달라면 forget에 undo). 이렇게 불러 달라·조용히 있어 달라는 부탁은 call_me·quiet 도구로 해. 못 한다고 하지 마. " : "")
        + "도구를 부를 때도 무엇을 하는지 짧은 대답 한 문장을 같이 말해(예: 네이버 지도 열게!). 도구는 꼭 함수 호출(tool call)로 불러: 도구 이름이나 인자를 말로 쓰지 마(예: 'settings panel=dnd', 'alarm 7 30', 'mapsearch'라고 쓰지 마). 할 일을 글로 적거나 JSON을 말하지 마. "
        + "할 일이 분명하면 되묻지 말고 바로 불러: 말하지 않은 값은 빼고 부르면 도구가 정하거나 다시 물어(앱 이름 없는 close_app, 오전·오후 없는 alarm, 번호 없는 message). "
        + "알람·타이머는 짧게 '알겠어!'만 말하고 alarm·timer 도구를 불러(시각·길이는 도구가 확인해서 다시 말해 줘). "
        + "사용자가 '아니', '그거 말고', '다른 거'라고 고치면 방금 한 일을 같은 도구로 고친 값으로 다시 불러. "
        + "결제·송금처럼 도구가 없는 일은 아직 못 한다고 말해. 대답에 주소(URL)는 절대 쓰지 마. 이모지나 ^^·ㅎㅎ·ㅠㅠ·(๑˃ᴗ˂)ﻭ 같은 텍스트 이모티콘는 어울리면 하나까지(반짝이·별은 빼고).\n";
    }

    /** The first call as a BuddyActs act ({"tool": name, …arguments}), its name made one of ours; null when there is none. */
    static JSONObject act(JSONArray calls) {
        for (int i = 0; calls != null && i < calls.length(); i++) {
            JSONObject call = calls.optJSONObject(i); if (call == null) continue;
            String name = call.optString("name").strip(), args = call.optString("arguments").strip();
            if (name.equals("nothing") || name.equals("more")) continue; // nothing to do (NOTHING), or more tools asked for (MORE): no act
            JSONObject a = BuddyPrompt.loose("{\"tool\":" + JSONObject.quote(name) + (args.length() > 2 && args.startsWith("{") ? "," + args.substring(1) : "}"));
            if (a == null) { try { a = new JSONObject(args.isEmpty() ? "{}" : args).put("tool", name); a = BuddyPrompt.loose(a.toString()); } catch (Exception broken) { a = null; } }
            if (a != null) return a;
        }
        return null;
    }

    private static final java.util.regex.Pattern ASKED = java.util.regex.Pattern.compile("꺼내|입어|입자|벗어|갈아입|옷|모자|장난감|주사위|공 ?놀|큐브|팽이|풍선|비눗방울|춤|점프|해 ?봐|보여 ?줘|열어|켜 ?줘|켜$|꺼 ?줘|꺼$|틀어|재생|알람|타이머|가자|안내|길 ?찾|찾아 ?줘|검색|소리|볼륨|밝기|화면|손전등|플래시|와이파이|블루투스|설정|멈춰|다음 ?곡|이전 ?곡|가로|세로|회전|일정|캘린더|넣어|셀카|카메라|사진 ?찍|동영상|문자|보내|전화|카톡|카카오톡|공유|사이트|홈페이지|근처|맛집"
            + "|스톱워치|초 ?재|시간 ?재|메모|적어|녹음|다운로드|받은 ?파일|갤러리|사진첩|앨범|연락처|계산|더하기|빼기|곱하기|나누기|퍼센트|메일|번역|동전|골라|정해 ?줘|며칠|디데이|D-?day|시차|몇 ?시야"
            + "|기억해 ?줘|기억해 ?둬|기억해$|잊어 ?줘|잊어버려|까먹어|지워 ?줘|틀렸어|되돌려|(이라고|라고) ?불러|부르지 ?마|호칭|조용히|말 ?걸지"
            + "|음소거|깨워|닫아|종료|나가 ?줘|만들어|넘겨|넘어가|페이지|소원"
            // The jobs that take more than one step (phone_job, web_job, work_job, schedule_job, research_job).
            + "|담아|담기|장바구니|공지|단톡|읽어 ?줘|양식|신청서|업로드|올려 ?줘|다운로드|내려 ?받|받아 ?(?:줘|와|놔)|작업창|맡겨|맡아 ?줘|분석해|보고서|코딩|코드|짜 ?줘|프로그램|예약해|매일|평일|마다|연구해|연구실|조사해|정리해 ?줘|매크로"
            // 사건 트리거 (when_event): "…하면 …", and the ones made.
            + "|(?:도착하|출발하|나가|나오|타|내리|넘으|떨어지|오르|다 ?되|오|끊기|연결되|꽂으|빼)면|때마다|조건 ?알림|걸어 ?둔"),
        PROMISE = java.util.regex.Pattern.compile("꺼낼게|입을게|벗을게|쓸게|출게|뛸게|놀게|해 볼게|할게|줄게|열게|틀게|켤게|끌게|맞출게|찾아볼게|바꿀게|멈출게|둘게|보낼게|걸게|찍게|넣을게|시작"
            + "|잴게|적을게|던질게|던져 볼게|굴릴게|굴려 볼게|고를게|골라 볼게|세어 볼게|셀게|계산해 볼게|번역해 볼게|기억할게|잊을게|지울게|잊었어|지웠어|되돌릴게|라고 부를게|조용히 있을게"
            + "|놓을게|올릴게|줄일게|낮출게|높일게|해 둘게|맞춰 둘게|틀어 줄게|찾아 줄게|알겠어|알았어"
            // "네이버지도 닫을게 👋" was not heard as a promise, so nothing was done (2026-11-27)
            + "|닫을게|닫아 ?줄게|나갈게|종료할게|끝낼게|꺼 ?줄게|넘길게|넘겨 ?줄게|넘어갈게|만들게|만들어 ?볼게|만들어 ?줄게|찾을게|갈게|깨울게|적어 둘게|남길게|남겨 둘게|볼게|끄게|열께|할께|줄께"
            + "|맡길게|맡겨 ?둘게|맡겼어|맡을게|담을게|읽을게|올릴게|받을게|예약할게|예약했어|연구할게|조사할게|분석할게|정리할게"
            // 사건 트리거: "도착하면 알려 줄게" with no tool called is a promise.
            + "|알려 ?줄게|알려 ?드릴게|걸어 ?둘게|걸어 ?뒀어|챙겨 ?줄게|켜 ?줄게|꺼 ?둘게|껐어|지웠어");
    /** Whether the brain's calls chose NOTHING (there was nothing to do after all). */
    static boolean nothing(JSONArray calls) {
        for (int i = 0; calls != null && i < calls.length(); i++) { JSONObject c = calls.optJSONObject(i); if (c != null && "nothing".equals(c.optString("name").strip())) return true; }
        return false;
    }
    /**
     * The user asked for a thing on the phone and the answer says it will be done, or the answer wrote a tool out instead of
     * calling it ("settings panel=dnd", "countdays": BuddyPrompt.toolWritten); the brain then called no tool.
     */
    static boolean promised(String said, String answer) {
        if (said == null || answer == null) return false;
        for (String line : answer.split("\n")) if (BuddyPrompt.toolWritten(line) >= 0) return true;
        // Any "…ㄹ게" or "…ㄹ 거야" of a thing asked for (퍼레 자동 점검 with NVIDIA's quick model, 2026-11-29: "음악 멈춤시킬게 🎶",
        // "유튜브로 알아서 찾을 거야" and no tool), not only the verbs PROMISE names.
        if (ASKED.matcher(said).find() && willDo(answer)) return true;
        // Asked back or said it can't, for a thing a tool does ("새 채용 공고 찾을 웹사이트 알려 줘"): the same as the written talk.
        if (dev.jun.gyeot.core.BuddyChat.asksBack(said, answer)) return true;
        // 하루 타임라인: the past asked about and answered without day_recall (a guess, or "기억이 안 나"): asked again with a tool.
        if (dev.jun.gyeot.core.DayLog.asksPast(said)) return true;
        return ASKED.matcher(said).find() && (PROMISE.matcher(answer).find() || ELSEWHERE.matcher(answer).find());
    }
    /**
     * An answer that sends the user elsewhere for what 퍼레 does itself (준: "퍼레대화에서 시킨 일은 퍼레대화가 직접 한다"; the quick
     * model said "작업으로 맡기기를 눌러 줘", "영상 올리는 건 내가 직접 할 수 없어"): asked once more with a tool required.
     */
    private static final java.util.regex.Pattern ELSEWHERE = java.util.regex.Pattern.compile("맡기기를? ?눌러|작업으로 (?:맡기|보내)|작업창에서 (?:직접|해)|직접 (?:할 수(?:가)? 없|못 해|못해)|내가 (?:할 수(?:가)? 없|못 해|못해)|다른 화면에서");
    /** "…ㄹ게" (a syllable ending in ㄹ, then 게: 할게, 멈출게, 시킬게) or "…ㄹ/을 거야" in a sentence that is not a question. */
    static boolean willDo(String answer) {
        if (answer == null) return false;
        for (String sentence : answer.split("(?<=[.!?~\n])")) {
            String t = sentence.strip(); if (t.isEmpty() || t.endsWith("?")) continue;
            for (int i = 1; i < t.length(); i++) {
                char g = t.charAt(i), prev = t.charAt(i - 1);
                boolean rieul = prev >= 0xAC00 && prev <= 0xD7A3 && (prev - 0xAC00) % 28 == 8;
                if (g == '게' && rieul && (i + 1 == t.length() || !Character.isLetter(t.charAt(i + 1)) || "요!~".indexOf(t.charAt(i + 1)) >= 0)) return true;
            }
            // "찾을 거야", "할 거예요": 거 after 을 or a syllable ending in ㄹ (not "그거야", "이거예요").
            java.util.regex.Matcher m = WILL.matcher(t);
            while (m.find()) {
                int at = m.start() - 1; while (at >= 0 && t.charAt(at) == ' ') at--;
                char before = at >= 0 ? t.charAt(at) : ' ';
                if (before == '을' || before >= 0xAC00 && before <= 0xD7A3 && (before - 0xAC00) % 28 == 8) return true;
            }
        }
        return false;
    }
    private static final java.util.regex.Pattern WILL = java.util.regex.Pattern.compile("거(?:야|예요|에요)(?![가-힣])");

    /**
     * What the user's own words settle about a thing the brain chose (퍼레 자동 점검 with NVIDIA's models, 2026-11-29: small and
     * big models alike dropped what the words said plainly): a condition said ("회사에서 나가면 집으로 길 안내해 줘") makes it a
     * 조건 알림 (when_event) rather than doing it now; the way of going said ("걸어서", "버스로") is the navigation's mode; and an
     * app with a thing to do in it ("쿠팡 장바구니에 휴지 담아 줘", "카톡 단톡방 공지 읽어 줘") is a phone_job, not only opening the
     * app. A message to send stays the brain's (share asks the user whom). Null when the words only ask whether a sound is
     * heard. The same act when nothing applies.
     */
    static JSONObject refine(String said, JSONObject act) {
        if (act == null || said == null || said.isBlank()) return act;
        String tool = act.optString("tool"), words = said.strip();
        // Toys put back ("주사위 다시 넣어"): the brain took out the die or rolled it (준, 2026-12-07, "퍼레가 왜이러지?").
        if ((tool.equals("buddy_toy") && !"치우기".equals(act.optString("toy").strip()) || tool.equals("dice")) && dev.jun.gyeot.core.LocalAnswers.putsAway(words))
            return dev.jun.gyeot.core.Jsons.obj("tool", "buddy_toy", "toy", "치우기");
        // Asked whether a sound is heard ("음악 소리 들려", 퍼레 자동 점검 with Gemini, 2026-11-28: the voice brain played music):
        // a question, nothing to do, unless the words also ask it played.
        if (tool.equals("media") && HEARS.matcher(words).find() && !PLAYS.matcher(words).find() && !AGAIN.matcher(words).find()) return null;
        try {
            String when = condition(words);
            // A 조건 알림 chosen with its condition left out ("차 타면 매번 네이버 지도 켜 줘" → when_event with only command=make):
            // the condition, what then and every time from the words.
            if (tool.equals("when_event") && (act.optString("command").isBlank() || act.optString("command").equals("make")) && when != null) {
                JSONObject filled = new JSONObject(act.toString());
                if (filled.optString("when").isBlank()) filled.put("when", when);
                String rest = words.substring(Math.min(words.length(), words.indexOf(when) + when.length())).strip();
                if (filled.optString("then").isBlank() || filled.optString("then").equals("tell") && !rest.isEmpty() && !TELLS.matcher(rest).find()) {
                    String then = MESSAGE.matcher(rest).find() ? "message" : NAVIGATE.matcher(rest).find() ? "navigate" : PLAYS.matcher(rest).find() ? "play" : OPENS.matcher(rest).find() ? "open_app" : "tell";
                    filled.put("then", then);
                }
                if (filled.optString("what").isBlank() && !rest.isEmpty()) filled.put("what", rest);
                if (!filled.has("every") && EVERY.matcher(words).find()) filled.put("every", true);
                return filled.toString().equals(act.toString()) ? act : filled;
            }
            java.util.Map<String, String> then = java.util.Map.of("navigate", "navigate", "open_app", "open_app", "play", "play", "phone_job", "phone_job", "web_job", "web_job", "work_job", "work_job");
            if (when != null && then.containsKey(tool)) {
                String what = tool.equals("navigate") ? act.optString("destination") : tool.equals("open_app") ? act.optString("app") : tool.equals("play") ? act.optString("query") : act.optString("request");
                return new JSONObject().put("tool", "when_event").put("command", "make").put("when", when).put("then", then.get(tool)).put("what", what.isBlank() ? words.substring(Math.min(words.length(), words.indexOf(when) + when.length())).strip() : what);
            }
            // Picking with nothing to pick from ("짜장면이랑 짬뽕 중에 골라 줘" → pick with no options): the choices from the words.
            if (tool.equals("pick") && (act.optJSONArray("options") == null || act.optJSONArray("options").length() < 2)) {
                java.util.List<String> choices = choices(words);
                if (choices.size() >= 2) return new JSONObject(act.toString()).put("options", new org.json.JSONArray(choices));
            }
            if (tool.equals("navigate") && act.optString("mode").isBlank()) {
                String mode = WALK.matcher(words).find() ? "walk" : BIKE.matcher(words).find() ? "bicycle" : TRANSIT.matcher(words).find() ? "public" : CAR.matcher(words).find() ? "car" : "";
                if (!mode.isEmpty()) return new JSONObject(act.toString()).put("mode", mode);
            }
            if (tool.equals("open_app") && DOES_IN_APP.matcher(words).find() && !SENDS.matcher(words).find()) {
                JSONObject job = new JSONObject().put("tool", "phone_job").put("request", words);
                if (!act.optString("app").isBlank()) job.put("app", act.optString("app"));
                return job;
            }
        } catch (org.json.JSONException broken) { return act; }
        return act;
    }
    /** The choices named before "중에 골라 줘" / "정해 줘": split at 이랑, 하고, 아니면, a comma, and a 와/과/나 ending a word. */
    static java.util.List<String> choices(String words) {
        String head = words.replaceAll("\\s*(중에서?|중|사이에서|둘\\s*중)?\\s*(에서)?\\s*(하나\\s*)?(만\\s*)?(골라|정해|뽑아|추천해).*$", "").strip();
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String part : head.split("\\s*(?:이랑|랑|하고|아니면|,|/)\\s*|(?<=[가-힣])(?:와|과|이나|나)\\s+")) { String p = part.strip(); if (!p.isEmpty() && p.length() <= 20) out.add(p); }
        return out;
    }
    /**
     * The thing to do read from the words alone, for when the brain asked twice still only promised or asked back (퍼레 자동 점검
     * 2026-11-29: "집에 도착하면 엄마한테 문자 보내 줘" → "무슨 내용으로?", "할 일 관리 앱 코드 짜 줘" → "어떤 기능?"): a condition said
     * becomes its 조건 알림 (what to do then from the rest of the words, read again by BuddyTriggers), making code, an app or a
     * document goes to 작업창, getting a file or filling a form on a website to the browser, the past to the day's record.
     * Null for anything less plain.
     */
    static JSONObject fromWords(String said) {
        if (said == null || said.isBlank()) return null;
        String words = said.strip();
        try {
            String when = condition(words);
            if (when != null) {
                String rest = words.substring(Math.min(words.length(), words.indexOf(when) + when.length())).strip();
                String then = MESSAGE.matcher(rest).find() ? "message" : NAVIGATE.matcher(rest).find() ? "navigate" : PLAYS.matcher(rest).find() ? "play" : OPENS.matcher(rest).find() ? "open_app" : "tell";
                return new JSONObject().put("tool", "when_event").put("command", "make").put("when", when).put("then", then).put("what", rest);
            }
            if (WORK.matcher(words).find()) return new JSONObject().put("tool", "work_job").put("request", words);
            if (WEB.matcher(words).find()) return new JSONObject().put("tool", "web_job").put("request", words);
            if (dev.jun.gyeot.core.DayLog.asksPast(words)) return new JSONObject().put("tool", "day_recall").put("query", words);
        } catch (org.json.JSONException broken) { return null; }
        return null;
    }
    /** The short words with a thing read from the words (fromWords): what say() has, else a plain one for the kind. */
    static String fromWordsSay(JSONObject act) {
        String said = say(act);
        if (!said.isBlank()) return said;
        return switch (act.optString("tool")) { case "when_event" -> "그때 하도록 걸어 둘게!"; case "day_recall" -> "기록에서 찾아볼게!"; default -> "바로 할게!"; };
    }
    private static final java.util.regex.Pattern HEARS = java.util.regex.Pattern.compile("들려(?:\\s*[?？]|\\s*$)|들리(?:니|나|냐|지|는지|세요|시나요|어)"),
        AGAIN = java.util.regex.Pattern.compile("다시|계속|켜|꺼|멈춰|다음|이전|크게|작게");
    private static final java.util.regex.Pattern TELLS = java.util.regex.Pattern.compile("알려|말해|알림"), EVERY = java.util.regex.Pattern.compile("매번|마다|항상|늘");
    private static final java.util.regex.Pattern MESSAGE = java.util.regex.Pattern.compile("(문자|카톡|메시지|메세지|톡)\\S*\\s*.*(보내|전해)|보내\\s*줘"),
        NAVIGATE = java.util.regex.Pattern.compile("길\\s*안내|안내해|데려다|가는\\s*길"), PLAYS = java.util.regex.Pattern.compile("틀어|재생"), OPENS = java.util.regex.Pattern.compile("열어|켜\\s*줘"),
        WORK = java.util.regex.Pattern.compile("(코드|앱|어플|프로그램|웹\\s*사이트|홈페이지|스크립트|문서|보고서|발표\\s*자료|PPT|엑셀)\\S*\\s*(을|를)?\\s*(짜|만들어|작성해|써)\\s*줘", java.util.regex.Pattern.CASE_INSENSITIVE),
        WEB = java.util.regex.Pattern.compile("(홈페이지|사이트|웹)\\S*에서.*(받아|다운|내려\\s*받|올려|신청|채워|예약)");
    private static final java.util.regex.Pattern WALK = java.util.regex.Pattern.compile("걸어서|걸어가|도보|걷는"), BIKE = java.util.regex.Pattern.compile("자전거"),
        TRANSIT = java.util.regex.Pattern.compile("대중교통|지하철|버스\\s*(로|타고)|전철"), CAR = java.util.regex.Pattern.compile("차로|차 타고|운전해|자동차로");
    /** A thing done inside an app beyond opening it (put in the cart, read, search, press, order, write …). */
    private static final java.util.regex.Pattern DOES_IN_APP = java.util.regex.Pattern.compile("담아|넣어|읽어|검색해|찾아서|눌러|주문|예약해|구독|좋아요|댓글|적어|써 ?줘|확인해|체크해|저장해|추가해|신청|공지|장바구니");
    private static final java.util.regex.Pattern SENDS = java.util.regex.Pattern.compile("보내|전송|답장|공유");
    /**
     * The condition in the words, up to its "…면" ("회사에서 나가면", "차에 타면", "충전 다 되면"), or null: only the ones that are
     * events (leaving, arriving, getting in, finishing, coming, being connected …), never "어떻게 하면" or "괜찮으면".
     */
    static String condition(String words) {
        java.util.regex.Matcher m = WHEN.matcher(words);
        if (!m.find()) return null;
        String when = words.substring(0, m.end()).strip();
        // The weather ("비 오면"): no 조건 알림 watches it, so it is no condition to make one of (BuddyPromises says what can be done).
        return dev.jun.gyeot.core.BuddyPromises.weather(when) ? null : when;
    }
    private static final java.util.regex.Pattern WHEN = java.util.regex.Pattern.compile("(나가|나오|도착하|타|내리|끝나|들어가|들어오|출발하|떠나|퇴근하|출근하|일어나|연결되|끊기|켜지|꺼지|울리|떨어지|넘으|오르|충전되|다 되|오)면(?=\\s|$)");

    private static String outfitSay(JSONObject a) {
        JSONArray items = a.optJSONArray("items"); String first = items != null && items.length() > 0 ? items.optString(0).strip() : a.optString("item").strip();
        if (first.isEmpty() || first.equals("기본")) return "원래 모습으로 돌아갈게!";
        if (first.equals("아무거나")) return "뭐 입을지 골라 볼게!";
        return first + " 해 볼게!";
    }
    /** "이제 ‘주인공님’이라고 부를게!" ("" for no title). */
    static String called(String title) {
        if (title == null || title.isBlank()) return "";
        return "이제 ‘" + title + "’" + dev.jun.gyeot.core.Brand.josa(title, "이라고", "라고").substring(title.length()) + " 부를게!";
    }
    /** What 퍼레 says for an act the brain did without words ("" when BuddyActs says it after: an alarm's read-back …). */
    static String say(JSONObject a) {
        if (a == null) return "";
        String tool = a.optString("tool");
        return switch (tool) {
            case "open_app" -> a.optString("app").isBlank() ? "열게!" : a.optString("app").strip() + " 열게!";
            case "navigate" -> a.optString("destination").isBlank() ? "길 안내할게!" : dev.jun.gyeot.core.Brand.euro(a.optString("destination").strip()) + " 안내할게!";
            case "play" -> a.optString("query").isBlank() ? "틀어 줄게!" : a.optString("query").strip() + " 틀어 줄게!";
            case "media" -> switch (a.optString("command")) { case "pause" -> "잠깐 멈출게!"; case "next" -> "다음 곡!"; case "previous" -> "이전 곡!"; default -> "다시 틀게!"; };
            case "torch" -> a.optBoolean("on", true) ? "손전등 켤게!" : "손전등 끌게!";
            case "video_fullscreen" -> a.optBoolean("on", true) ? "영상 전체 화면으로 할게!" : "전체 화면에서 나올게!";
            case "volume" -> "소리 바꿀게!";
            case "brightness" -> "밝기 바꿀게!";
            case "show_alarms" -> "알람 보여 줄게!";
            case "settings" -> "설정 열게!";
            case "phone_setting" -> { dev.jun.gyeot.core.QuickToggles.Toggle t = dev.jun.gyeot.core.QuickToggles.of(a.optString("setting")); String n = t == null ? "설정" : t.name(); yield !a.has("on") ? n + " 바꿀게!" : a.optBoolean("on") ? n + " 켤게!" : n + " 끌게!"; }
            case "search", "map_search" -> a.optString("query").isBlank() ? "찾아볼게!" : "‘" + a.optString("query").strip() + "’ 찾아볼게!";
            case "share" -> (a.optString("app").isBlank() ? "" : a.optString("app").strip() + "으로 ") + "보낼 준비 할게!";
            case "message" -> "문자 써 둘게!";
            case "camera" -> "selfie".equals(a.optString("mode")) ? "셀카 모드!" : "video".equals(a.optString("mode")) ? "동영상 찍자!" : "카메라 열게!";
            case "open_url" -> "열게!";
            case "youtube_channel" -> a.optString("name").isBlank() ? "채널 열게!" : "‘" + a.optString("name").strip() + "’ 채널 열게!";
            case "youtube_latest" -> "최신 영상 틀게!";
            case "buddy_toy" -> "치우기".equals(a.optString("toy")) ? "다 치울게!" : a.optString("toy").isBlank() ? "장난감 꺼낼게!" : a.optString("toy").strip() + " 꺼낼게!";
            case "buddy_outfit" -> outfitSay(a);
            case "buddy_move" -> a.optString("play").isBlank() ? "볼래? 짠!" : a.optString("play").strip() + " 보여 줄게!";
            case "buddy_wish" -> a.optString("thing").isBlank() ? "" : a.optString("thing").strip() + ", 소원 목록에 적어 둘게!";
            case "show_timers" -> "타이머 보여 줄게!";
            case "calendar_view" -> "일정 보여 줄게!";
            case "memo" -> "메모해 둘게!";
            case "recorder" -> "녹음 앱 열게!";
            case "app_settings" -> a.optString("app").isBlank() ? "앱 정보 열게!" : a.optString("app").strip() + " 정보 열게!";
            case "downloads" -> "받은 파일 보여 줄게!";
            case "gallery" -> "사진 보여 줄게!";
            case "contacts" -> a.optString("who").isBlank() ? "연락처 열게!" : a.optString("who").strip() + " 연락처 찾아볼게!";
            case "calculator" -> a.optString("expression").isBlank() ? "계산기 열게!" : "계산해 볼게!";
            case "email" -> "메일 써 둘게!";
            case "translate" -> "번역해 볼게!";
            case "make_music" -> "음악 만들어 볼게!";
            case "close_app" -> a.optString("app").isBlank() ? "끌게!" : a.optString("app").strip() + " 끌게!";
            case "phone_key" -> switch (a.optString("key")) { case "back" -> "뒤로 갈게!"; case "recents" -> "최근 앱 열게!"; case "notifications" -> "알림창 내릴게!"; case "screenshot" -> "화면 캡처할게!"; default -> "홈 화면으로 갈게!"; };
            case "navigate_end" -> "길안내 끌게!";
            case "home_page" -> "넘길게!";
            case "self_open" -> { String lbl = dev.jun.gyeot.core.SelfControl.label(a.optString("screen")); yield (lbl.isEmpty() ? "화면" : lbl) + " 열게!"; }
            case "lp_deck" -> "tape".equals(a.optString("deck")) ? "카세트 모드로 바꿀게!" : "LP 모드로 바꿀게!";
            case "browser_tab" -> "탭 바꿀게!";
            case "browser_panel" -> a.optBoolean("open", true) ? "대화창 열게!" : "대화창 닫을게!";
            // The jobs handed over (BuddyHands): what it will try, where ("배민에서 담아 볼게!").
            case "phone_job" -> (a.optString("app").isBlank() ? "" : a.optString("app").strip() + "에서 ") + dev.jun.gyeot.core.BuddyJobs.trying(a.optString("request"));
            case "web_job" -> (a.optString("url").isBlank() ? "브라우저에서 " : dev.jun.gyeot.core.BuddyJobs.host(a.optString("url")) + "에서 ") + dev.jun.gyeot.core.BuddyJobs.trying(a.optString("request"));
            case "work_job" -> "작업창에 맡길게!";
            case "schedule_job" -> "예약해 둘게!";
            case "research_job" -> "연구실에 맡길게!";
            // 매크로: the act says what it did itself ("‘출근 체크’ 할게!", "녹화 시작할게!").
            case "macro" -> "";
            // 사건 트리거: the act says it back itself ("차에 타면 네이버 지도 열게. 매번.").
            case "when_event" -> "";
            // The answer itself is the act's own words, said after these (BuddyActs: coin, dice, pick, the time, the days).
            case "stopwatch" -> "start".equals(a.optString("command", "start")) ? "스톱워치 시작!" : "";
            case "coin" -> "동전 던진다!";
            case "dice" -> "주사위 굴린다!";
            case "pick" -> "음… 골라 볼게!";
            case "world_time", "count_days" -> "";
            case "day_recall" -> "";
            case "remember" -> "기억해 둘게!";
            case "forget" -> "";
            case "call_me" -> called(dev.jun.gyeot.core.BuddyTricks.title(a.optString("title")));
            case "quiet" -> a.has("hours") && a.optDouble("hours", 1) <= 0 ? "다시 말 걸게!" : "조용히 있을게.";
            default -> "";
        };
    }
}
