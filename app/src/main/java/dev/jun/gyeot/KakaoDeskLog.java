package dev.jun.gyeot;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Local rolling history. Only fixed event labels, numeric measurements, KakaoTalk's own view id names (its screen
 * structure, never a message, name or address) and the package of a phone's own window over it (KakaoFront.named: any
 * other app only as "다른 앱") cross the storage boundary.
 */
final class KakaoDeskLog {
    enum Action {
        DESK("톡 작업대"), HISTORY("최근 20개 가져오기"), TEXT("선택 모델로 대화 분석"), PHOTO("사진 미리보기"),
        VISION("선택 모델로 사진 분석"), LINKS("링크 가져오기"), CHROME("Chrome 열기"), APP("연결 앱 열기"),
        CARD_OPEN("원본 링크 카드 열기"), CARD_COPY("카드 실제 주소 가져오기"), BROWSER("카톡 브라우저 메뉴"), PHONE("폰유즈"), PHONE_GOAL("카톡 연속 조작"), AGENDA("약속을 캘린더에"), QUESTIONS("질문 모아 답장 초안"), CARD_PICK("카드 직접 선택"), UP("위로 스크롤"), DOWN("아래로 스크롤"), BACK("뒤로"),
        COPY_TEXT("최근 문장 복사"), RECENT_LINKS("최근 링크 모아 열기"), RECENT_PHOTOS("최근 사진 골라 분석"), SCREEN("보이는 사진·화면 분석"),
        CALENDAR("카톡 달력 열기"), DATE_SEARCH("기간 본문 검색"), FILE_SEARCH("대화 TXT 검색"), SEARCH("본문 검색"), WEB("선택한 표현 웹 검색"), COPY_LINK("주소 복사"), MACRO_SAVE("매크로 저장"),
        PHONE_GPT("폰유즈 GPT 디시전"), PHONE_GEMINI("폰유즈 Gemini 디시전"), PHONE_MODEL("폰유즈 선택 모델"),
        STEP("매크로 단계"), MACROS("매크로 목록"), MACRO("매크로 실행"), NOTICES("최근 알림"), ROOM("알림 대화"), OPEN_ROOM("알림 방 열기"),
        DRAFT("답장 초안"), COPY_DRAFT("초안 복사"), REPLY("답장 요청"), MARK("문제 표시");
        final String label;
        Action(String label) { this.label = label; }
    }
    enum State {
        START("시작"), OPEN("열림"), REQUEST("열기 요청"), JUMPED("날짜 위치 확인"), SENT("요청 전달"), DONE("완료"), EMPTY("찾은 항목 없음"),
        PARTIAL("일부만 확인"), NO_ROOM("채팅방 확인 불가"), MOVED("채팅 화면 바뀜"), DISABLED("화면 보기 꺼짐"),
        OFF("알림 접근 꺼짐"), MISSING("실행할 앱 없음"), NO_KEY("AI 연결 필요"), NO_ANSWER("AI 응답 없음"),
        UNSUPPORTED("지원하지 않는 OS"), NOT_VISIBLE("사진 위치 확인 불가"), BLOCKED("캡처 안 됨"), PHONE_OFF("폰 조작 꺼짐"), BUSY("다른 작업 실행 중"),
        NETWORK("AI 요청 실패"), PREVIEW("사진 영역 확인 실패"), FAILED("실행 실패"), CANCEL("중단"), FLAG("직전 동작 확인"), CONTINUE("디시전에서 이어받음"), SCREEN_LOOK("사진 질문이라 화면으로 분석"),
        KEPT("다른 창이 떠도 그대로"), AWAY("카톡이 앞이 아니라 숨김");
        final String label;
        State(String label) { this.label = label; }
    }

    static final int LIMIT = 240;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");
    private final SharedPreferences prefs;
    private final String version;
    KakaoDeskLog(Context context) {
        prefs = context.getSharedPreferences("kakao_desk_history", Context.MODE_PRIVATE);
        String name;
        try { name = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (Exception unavailable) { name = "?"; }
        version = name;
    }
    boolean enabled() { return prefs.getBoolean("enabled", true); }
    void enabled(boolean value) { prefs.edit().putBoolean("enabled", value).apply(); }
    void clear() { prefs.edit().remove("lines").apply(); }
    String lines() { return prefs.getString("lines", ""); }
    String export() { return "들퍼레 톡 사용 기록 · " + version + " · Android API " + Build.VERSION.SDK_INT + "\n" + lines(); }
    long start(Action action) { add(action, State.START); return SystemClock.elapsedRealtime(); }
    void add(Action action, State state) { record(action, state, -1, -1, -1); }
    void record(Action action, State state, int count, int photos, long start) { record(action, state, count, photos, start, ""); }
    /** {@code why} is one of this app's fixed reasons ("검색 버튼 없음"), optionally with view id names. */
    void record(Action action, State state, int count, int photos, long start, String why) {
        synchronized (KakaoDeskLog.class) {
            if (!enabled()) return;
            String line = TIME.format(LocalDateTime.now()) + "  " + action.label + " · " + state.label;
            if (action == Action.DESK && state == State.OPEN) line += " · v" + version;
            if (count >= 0) line += " · " + count + (action == Action.STEP || action==Action.PHONE_MODEL || action==Action.PHONE_GPT || action==Action.PHONE_GEMINI ? "단계" : "개");
            if (photos >= 0) line += " (사진 " + photos + "개)";
            if (start >= 0) line += " · " + Math.max(0, SystemClock.elapsedRealtime() - start) + "ms";
            if (why != null && !why.isBlank()) line += " · " + why;
            append(line);
        }
    }
    void screen(KakaoChatScreen.Scan scan) {
        synchronized (KakaoDeskLog.class) {
            if (enabled()) append(TIME.format(LocalDateTime.now()) + "  카톡 화면 · 요소 " + scan.nodes + " · 목록 " + scan.lists
                + " · 입력칸 " + scan.fields + " · 문장 " + scan.texts + " · 사진 " + scan.photos
                + " · 카드 " + scan.cards + " · 주소 " + scan.addresses + " · "
                + (scan.transcript ? "대화 목록" : scan.ambiguous ? "목록 구분 불가" : scan.web ? "웹 화면" : "대화 목록 미확인")
                + (scan.transcript ? (scan.roomNamed ? " · 방 확인" : scan.roomGuessed ? " · 방 이름 추정" : " · 방 이름 없음")
                    + " · 이전/다음/위치 "+(scan.backward?1:0)+"/"+(scan.forward?1:0)+"/"+(scan.indexed?1:0) : "")
                + ids(" · 머리 id ", scan.roomNamed ? java.util.Set.of() : scan.headIds)
                + ids(" · 목록 id ", scan.transcript && scan.roomNamed ? java.util.Set.of() : scan.listIds)
                + ids(" · 누름 id ", scan.cards + scan.addresses > 0 ? java.util.Set.of() : scan.tapIds)
                + (scan.photosAdopted > 0 ? " · 대화 안 다른 목록의 사진 " + scan.photosAdopted : "")
                + (scan.photosAway > 0 ? " · 대화 밖 사진 " + scan.photosAway : "")
                + ids(" · 사진 id ", scan.photosAdopted + scan.photosAway > 0 ? scan.photoIds : java.util.Set.of()));
        }
    }
    private static String ids(String label, java.util.Set<String> names) {
        return names.isEmpty() ? "" : label + String.join(",", names);
    }
    private void append(String line) {
        String[] old = lines().split("\n");
        StringBuilder tail = new StringBuilder();
        for (int i = Math.max(0, old.length - LIMIT + 1); i < old.length; i++) {
            if (!old[i].isEmpty()) tail.append(old[i]).append('\n');
        }
        prefs.edit().putString("lines", tail.append(line).toString()).apply();
    }
}
