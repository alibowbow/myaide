package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 설정's search: one entry per page, the settings people look for by name, and guides to what
 * lives outside 설정. find ranks a title that starts with what was typed over a title that contains it, then the path,
 * then another word for it; inside a rank the list's order (pages, settings, guides). Case, spaces, 「·」 and quotes do not
 * count. Titles are the home's row names and the page titles; paths name the home's sections. A setting's title is the
 * row's own name on its page and its path ends in that row's section, which is where a tap scrolls to (tests/ui/
 * SettingsTourTests reads every page and holds the index to it).
 */
public final class SettingsIndex {
    private SettingsIndex() {}

    public enum Kind { PAGE, SETTING, GUIDE }
    /**
     * One thing to find: the page it opens, its name, where it is, and other words people use for it. A guide is a setting
     * kept on another screen: its page is 화면별 설정 (the list of those) and open names the screen or sheet a tap opens
     * (MainActivity.openOutside), "" for the others.
     */
    public record Entry(Kind kind, String page, String title, String path, List<String> keywords, String open) {}
    /** A found entry and the word that matched when only one of its keywords did ("" otherwise). */
    public record Result(Entry entry, String matched) {
        /** The row's second line: the path, or 「{word} · {path}」 when only a keyword matched; a guide says where it is. */
        public String subtitle() { return matched.isEmpty() || entry.kind() == Kind.GUIDE ? entry.path() : matched + " · " + entry.path(); }
    }
    /** The most results a search shows. */
    public static final int LIMIT = 12;
    /** The page that lists the settings kept on other screens: every guide's page. */
    public static final String SCREENS = "screens";

    public static final List<Entry> ENTRIES = List.of(
        page("key", "Gemini", "AI 연결", "제미나이, 제미니, 구글, Google, API 키, AI Studio, 연결 확인, 모델별 한도, 요금, 사용 제한, 작업창용 키, 메인 대화용 키, 두 번째 키"),
        page("chatgpt", "ChatGPT", "AI 연결", "챗GPT, 챗지피티, GPT, OpenAI, 오픈AI, 로그인, 구독, 플랜, OAuth, Codex, 코덱스, 이미지용 Codex, 그림, 이미지, 모델, 생각 깊이, 추론 레벨, 속도, Fast, 모델 목록 진단"),
        // OpenAI API (OpenAiApiUi): GPT on an API key, its own AI apart from the ChatGPT sign-in, as Gemini's key is from Antigravity.
        page("openaiApi", "OpenAI API", "AI 연결", "OpenAI API 키, 오픈AI API, 오픈AI 키, GPT API, 지피티 API, API 키, 구독과 따로, GPT 디시전, 디시전, Decisions, 크레딧, 요금, 결제, 사용 한도, 코드 실행, 구독에 없는 모델"),
        page("claude", "Claude", "AI 연결", "클로드, Anthropic, 앤트로픽, API 키, 모델, 생각 깊이"),
        page("grok", "Grok", "AI 연결", "그록, xAI, 구독, 로그인, 영상, 동영상"),
        page("nim", "NVIDIA NIM", "AI 연결", "엔비디아, Nemotron, 네모트론, 무료 체험, API 키"),
        page("groq", "Groq", "AI 연결", "그록 무료, GPT OSS, Qwen, Whisper, 위스퍼, 받아쓰기, 무료 한도, 잡일, 빠른 두뇌, 남는 한도, API 키"),
        page("antigravity", "Antigravity (Gemini)", "AI 연결", "안티그래비티, agy, 구글 구독, Gemini 구독, 리눅스, Linux, CLI, 설치"),
        page("typecast", "타입캐스트", "AI 연결", "Typecast, 퍼레 목소리, 음성 합성, TTS, 캐릭터 목소리, API 키"),
        // ElevenLabs (core/Scribe): 음성조작 모드's Scribe speech to text, its key here.
        page("elevenlabs", "ElevenLabs", "AI 연결", "일레븐랩스, 일레븐 랩스, 스크라이브, Scribe, 받아쓰기, 음성 인식, Speech to Text, STT, API 키, 크레딧"),
        // OpenRouter (OpenRouterUi): one key for many companies' models; its key, the dollars used and what is left.
        page("openrouter", "OpenRouter", "AI 연결", "오픈라우터, 오픈 라우터, 오픈루터, OpenRouter, Open Router, API 키, 키, 크레딧, 잔액, 한도, 남은 한도, 무료 모델, free, 여러 모델"),
        page("decisions", "디시전", "AI 활용", "디시전 모델, 판단 모델, Decision, Decisions, Decision Center, 디시전 센터, OpenRouter 디시전, 오픈라우터 디시전, 고르는 방식, 무료 우선, 무료만, 성능 우선, 속도 우선, 직접 고름, 검증 완료, 디시전 테스트, 벤치마크, AIMultiple, 브라우저 벤치, 성공률, 기대 성공률, 응답 시간, 비용, 자동 유료 호출, 작업별 순위, 최근 판단, 이 폰 결과, 브라우저 디시전, AI 브라우저 디시전, Drex, Jev, Clef, Mercury, Microsoft 디시전, Bison, HeyGen, d1.2-ultra"),
        setting("decisions", "고르는 방식", "AI 활용 › 디시전 › OpenRouter 디시전"),
        page("apimap", "API 맵", "AI 활용", "API 지도, api map, API map, 연결 한눈에, 어느 API, 어떤 모델을 쓰는지, 기능별 모델, 쓰는 곳, 유료 키, 무료, 구독, 모델 한눈에, 연결 필요, 받아쓰기 모델, 통역 모델, 디시전 모델, 커넥터"),
        setting("decisions", "모델 목록", "AI 활용 › 디시전 › OpenRouter 목록"),
        setting("decisions", "브라우저 디시전", "AI 활용 › 디시전 › 쓰는 곳"),
        setting("decisions", "자동 유료 호출", "AI 활용 › 디시전 › OpenRouter 디시전"),
        setting("openrouter", "자동 업데이트", "AI 연결 › OpenRouter › 모델 목록"),
        setting("openrouter", "새 무료 디시전 모델 자동 평가", "AI 연결 › OpenRouter › 모델 목록"),
        page("liquid", "Liquid AI", "AI 연결", "리퀴드, 리퀴드 AI, Liquid, Liquid 디시전, 리퀴드 디시전, d1.3-ultra, 디시전, 디시전 모델, Decisions, API 키"),
        page("ai", "AI 역할", "AI 활용", "두뇌, 외부 두뇌, Gemini Flash, 생각, 코드 실행, 파일 만들기, 그림 그리기, 이미지, 자동 분류, 웹 검색, 출처, 작업 기능, 분석"),
        page("connectors", "커넥터", "AI 활용", "연결, 서비스, MCP, 마이아카이브, 서재, 네이버 길안내, 지도, Runpod, 런팟, TradingView, 트레이딩뷰, 커넥터 추가, 토큰"),
        page("github", "GitHub", "AI 활용 › 커넥터", "깃허브, 깃헙, 저장소, 레포, repo, 기본 저장소, 토큰, PR, 병합, 머지"),
        page("drive", "Google Drive", "AI 활용 › 커넥터", "구글 드라이브, 드라이브, Drive, 파일, 문서, 시트, Google Cloud, 등록, SHA-1"),
        page("gmail", "Gmail", "AI 활용 › 커넥터", "지메일, 메일, 이메일, 편지, 보내기, 초안, Gmail API"),
        page("calendar", "휴대폰 캘린더", "AI 활용 › 커넥터", "캘린더, 구글 캘린더, 일정, 약속, 스케줄, 달력, 권한"),
        page("usage", "사용량 · 남은 한도", "AI 활용", "사용량, 토큰, 캐시, 한도, 요금, 비용, 예상 비용, 요금표, 원화, 달러, 두뇌 배분, 막히면 다음 모델, 대체 모델, 기기 안, 초기화, 5시간, 주간"),
        // 음성 대화 · 조작 (준: "설정메뉴도 음성조작과 음성대화가 한군데서 일괄적으로 정리할 수 있게"): the talk, 폰 조작 디시전 and
        // 음성조작 모드 on one page; 통역 · 받아쓰기 apart ("통역과 받아쓰기 등은 따로"). The old names find them still.
        page("voice", "음성 대화 · 조작", "음성 비서", "목소리와 대화, 음성조작 모드, 음성, 목소리, 보이스, 말투, 음성 모델, 음성 엔진, GPT 음성 연결, GPT 실시간 모델, GPT Realtime, GPT-Live, Grok 음성, Grok Voice, 음성 API, 음성 구독, 라이브, Live, Extended Thinking, 생각 깊이, 검색, 검색 담당, 자막, 정밀 자막, 에코, 인사, 자동 종료, 작게 말해도, 목소리 크기, 볼륨, 음량, 소리 크기, 작게 들림, GPT 음성, GPT 실시간, gpt-realtime, 리얼타임, mini, 미니, GPT-Live, OpenAI API 키, "
            + "폰 조작 디시전, 디시전, Gemini 디시전, GPT 디시전, Gemini 디시전으로 빠르게 조작, 빠르게 조작, 폰유즈, "
            + "음성 조작, 음성 명령, 말로 조작, 운전, 가장자리 버튼, 엣지, 말풍선, 모델, 받아쓰기, 음성 인식, Transcribe, Whisper, Scribe, 스크라이브, ElevenLabs, 일레븐랩스, 잡음, 내 목소리, 목소리 등록, 화자, 화자 인식, 목소리 인식, 목소리 모델, 다른 사람 목소리, 옆 사람, GPT Transcribe, gpt-transcribe, GPT 받아쓰기, 받아쓰기 백업, 백업 받아쓰기, 실시간 받아쓰기, Realtime Whisper, Scribe Realtime, 질문 목소리, 말하는 목소리, Sulafat, Gemini 4 Live, 휴대폰 음성, 음성 합성, 전화, 카톡"),
        page("interpret", "통역 · 받아쓰기", "음성 비서", "통역, 번역, 언어, 통역 언어, 통역 엔진, GPT 통역, Realtime Translate, 리얼타임 번역, Live Translate, 라이브 번역, 받아쓰기, 받아쓰기 모델, 녹음 받아쓰기, 회의 받아쓰기, 음성 인식, Transcribe, Whisper, 위스퍼, Scribe, 스크라이브, GPT Transcribe"),
        // 다른 앱 쓰는 동안 (the small floating button) is a section of this page now: its words find the page.
        page("quick", "바로 부르기", "음성 비서", "빅스비, Bixby, 가장자리 버튼, 엣지, 홈 버튼, 디지털 어시스턴트, 기본 앱, 알림창 타일, 바로 대화, 앱 열면 바로 대화, 아이콘, 작업 표시줄, 태스크바, 하단 바, 화면 나누기, 분할 화면, 멀티태스킹, "
            + "작은 음성 버튼, 작은 버튼, 떠 있는 버튼, 플로팅, 백그라운드, 다른 앱 위에 표시, 배터리"),
        page("wake", "차에서 호출어", "음성 비서 › 바로 부르기", "호출어, 차, 자동차, 블루투스, 들퍼레, 퍼레, 녹음, 반응 정도, 민감도"),
        // 화면 보기 (one switch) is a section of this page now.
        page("phone", "폰 조작", "휴대폰", "접근성, 권한, 휴대폰, 앱 실행, 디시전, 멈춤 버튼, 폰 조작 기록, 폰 기록, 로그, 안전, 캡처, 스크린샷, 화면 공유, 화면 봐 줘"),
        page("routines", "한마디 루틴", "휴대폰", "루틴, 한마디, 단축어, 명령어, 묶음, 자주 시키는 일, 매크로, 자동 반복, 그대로 다시, 그물, 배운 길, 폰이 다닌 길, 폰 조작 길"),
        page("keyboard", "들퍼레 자판", "휴대폰", "자판, 키보드, 입력기, 두벌식, 한글 자판, 오타, 폴드, 펼친 화면, 양손, 엄지, 나눔 자판, 키 크기, 키 높이, 자판 높이, 가장자리 여백, 좌우 여백, 왼쪽 여백, 오른쪽 여백, 키 사이 경계, 경계 무시, 데드존, 가운데 간격, 중앙 간격, 나눔 간격, 터치 기록, 자판 기록, 자판 로그, 진동, 손버릇, 삼성 키보드, AI 교정, 문장 교정, 맞춤법, 프롬프트 다듬기, 교정 모델"),
        page("persona", "나에 대해", "나에게 맞추기", "호칭, 이름, 답변 스타일, 존댓말, 반말, 자기소개"),
        page("memory", "기억", "나에게 맞추기", "장기 기억, 자동 기억, 기억 정리, 잊어 줘, 기억해 줘"),
        page("memories", "기억한 것", "나에게 맞추기 › 기억", "기억 목록, 폰 사용법, 직접 추가, 지우기"),
        page("briefing", "먼저 챙기기", "나에게 맞추기", "아침 제안, 오늘의 제안, 제안 시각, 하루 돌아보기, 저녁, 돌아보기, 브리핑, 나에 대한 이해, 먼저 말 걸기"),
        // The settings kept on the screen they belong to, as one list (MainActivity.pageScreens); the guides below are its rows by name.
        page(SCREENS, "화면별 설정", "앱", "다른 화면, 흩어진 설정, 화면 꾸미기, 퍼레, 메인 대화, 작업창, 예약 작업, 화면 녹화, 녹음, 브라우저, 마이튜브, 휴대폰 보안, 내비게이션, 알림 비서, 메타 레이더"),
        page("backup", "백업 · 복원", "앱", "백업, 복원, 구글 드라이브, 드라이브, Drive, 내보내기, 가져오기, 기억 백업, 다른 AI, JSON, 새 폰, 폰 바꿀 때, 옮기기, 저장 위치"),
        page("update", "업데이트", "앱", "새 버전, 설치, 버전, 릴리스, 릴리스 페이지, 삼성, 보안 위험 자동 차단, 설치가 안 될 때, 업데이트 확인용 토큰"),
        page("about", "정보", "앱", "버전, 오류, 진단 보고서, 미디어 연결 점검, 퍼레 자동 점검, 문제 해결, 개인용 시제품"),

        setting("voice", "음성 모델", "음성 대화 · 조작 › 음성 대화"),
        setting("voice", "검색 담당", "음성 대화 · 조작 › 검색"),
        setting("voice", "정밀 자막 함께 사용", "음성 대화 · 조작 › 듣기"),
        setting("voice", "말이 없으면 자동 종료", "음성 대화 · 조작 › 듣기"),
        setting("voice", "켤 때 인사하기", "음성 대화 · 조작 › 말하기와 알림"),
        setting("voice", "음성으로 작업창에 일 시키기", "음성 대화 · 조작 › 말하기와 알림"),
        setting("interpret", "통역 언어", "통역 · 받아쓰기 › 통역 언어"),
        // OpenAI's voice models on the API key (core/OpenAiVoice): the interpreter's engine, and on GPT 음성 its connection and model.
        setting("interpret", "통역 엔진", "통역 · 받아쓰기 › 통역 엔진"),
        setting("interpret", "받아쓰기 모델", "통역 · 받아쓰기 › 받아쓰기 모델"),
        setting("voice", "목소리 크기", "음성 대화 · 조작 › 말하기와 알림"),
        setting("voice", "말투", "음성 대화 · 조작 › 목소리"),
        setting("voice", "폰 조작 디시전", "음성 대화 · 조작 › 폰 조작"),
        setting("quick", "화면 가장자리 버튼", "바로 부르기 › 누르는 곳"),
        setting("quick", "작업 표시줄", "바로 부르기 › 누르는 곳"),
        setting("quick", "홈 버튼 길게 누르기", "바로 부르기 › 누르는 곳"),
        setting("quick", "알림창 타일 추가", "바로 부르기 › 누르는 곳"),
        setting("quick", "앱을 열면 바로 음성 대화", "바로 부르기 › 앱을 열 때"),
        setting("quick", "작은 음성 버튼 표시", "바로 부르기 › 다른 앱 쓰는 동안"),
        // 내 목소리만 듣기 (준: "내목소리 인식하는 모델 어디갔어", "그걸 찾을 수가 없네"): under 음성조작 모드, found by name.
        setting("voice", "내 목소리만 듣기", "음성 대화 · 조작 › 내 목소리만 듣기"),
        setting("voice", "내 목소리 등록", "음성 대화 · 조작 › 내 목소리만 듣기"),
        // 내 목소리면 바로 걸고 보내기 (core/OwnerReach): shown while 내 목소리만 듣기 is on.
        setting("voice", "내 목소리일 때 전화·카톡", "음성 대화 · 조작 › 내 목소리만 듣기"),
        setting("voice", "할 일 고르는 AI", "음성 대화 · 조작 › 모델·받아쓰기·목소리"),
        // 받아쓰기는 Gemini, 나머지는 백업 (준: "기본을 제미나이로 하고 나머지는 백업요원으로 하자"): the row picks the first backup.
        setting("voice", "받아쓰기", "음성 대화 · 조작 › 모델·받아쓰기·목소리"),
        setting("voice", "받아쓰기 백업", "음성 대화 · 조작 › 모델·받아쓰기·목소리"),
        setting("voice", "말하는 목소리", "음성 대화 · 조작 › 모델·받아쓰기·목소리"),
        setting("ai", "두뇌", "AI 역할 › 음성 비서의 두뇌"),
        setting("ai", "작업창에서 코드 실행", "AI 역할 › 작업 기능"),
        setting("ai", "작업창에서 그림 그리기", "AI 역할 › 작업 기능"),
        setting("ai", "작업창 대화 자동 분류", "AI 역할 › 작업 기능"),
        setting("ai", "웹 검색 사용", "AI 역할 › 작업 기능"),
        setting("github", "기본 저장소", "커넥터 › GitHub"),
        setting("github", "저장소 바꾸기 허용", "커넥터 › GitHub"),
        setting("drive", "Drive 파일 수정·정리 허용", "커넥터 › Google Drive"),
        setting("calendar", "대화에서 캘린더 쓰기", "커넥터 › 휴대폰 캘린더"),
        setting("chatgpt", "이미지용 Codex", "ChatGPT › 그림과 사용 한도"),
        setting("chatgpt", "생각 깊이", "ChatGPT › 음성 비서가 쓸 모델"),
        setting("openaiApi", "GPT 디시전", "OpenAI API › 이 키로 하는 것"),
        setting("openaiApi", "OpenAI 결제·크레딧", "OpenAI API › 요금"),
        setting("key", "작업창·메인 대화에 쓰기", "Gemini › API 키"),
        setting("key", "모델별 한도 보기", "Gemini › 한도 · 점검"),
        setting("phone", "2단계 · 음성 비서의 폰 조작 허용", "폰 조작 › 켜는 방법"),
        setting("phone", "화면 보기 허용", "폰 조작 › 화면 보기"),
        setting("phone", "최근 폰 조작 기록", "폰 조작 › 기록"),
        // 그물 (MacrosUi.netRow): the ways phone use has learned, on the routines page under 매크로.
        setting("routines", "그물", "한마디 루틴 › 매크로"),
        setting("memory", "장기 기억 사용", "기억 › 기억 쓰기"),
        setting("memory", "대화에서 자동으로 기억하기", "기억 › 기억 쓰기"),
        setting("memory", "기억 정리 (AI)", "기억 › 기억한 것"),
        setting("briefing", "나를 이해하고 먼저 챙기기", "먼저 챙기기 › 아침 제안"),
        setting("briefing", "오늘의 제안 시각", "먼저 챙기기 › 아침 제안"),
        setting("briefing", "저녁마다 하루 돌아보기", "먼저 챙기기 › 하루 돌아보기"),
        // The backup rows are on 백업 · 복원 only (they were on 기억 and on Google Drive too).
        setting("backup", "지금 백업하기", "백업 · 복원 › Google Drive 백업"),
        setting("backup", "백업 가져오기", "백업 · 복원 › Google Drive 백업"),
        setting("backup", "기억 내보내기", "백업 · 복원 › 기억만 파일로"),
        setting("backup", "기억 파일 가져오기", "백업 · 복원 › 기억만 파일로"),
        setting("backup", "다른 AI에서 기억 가져오기", "백업 · 복원 › 기억만 파일로"),
        setting("update", "업데이트 확인용 GitHub 토큰", "업데이트 › 고급"),
        setting("about", "오류 진단 보고서", "정보 › 문제 해결"),
        setting("about", "미디어 연결 점검", "정보 › 문제 해결"),
        setting("about", "퍼레 자동 점검", "정보 › 문제 해결"),

        // Settings kept on another screen: a tap opens that screen, or the sheet itself (MainActivity.openOutside).
        guide("decor", "퍼레 두뇌", "화면 꾸미기 › 퍼레 두뇌", "퍼레 모델, 퍼레 AI, 빠른 두뇌, 실패하면, 백업 두뇌"),
        guide("decor", "퍼레 공략집", "화면 꾸미기 › 퍼레 공략집", "퍼레 도감, 퍼레 의상, 퍼레 옷, 퍼레 모자, 퍼레 소품, 퍼레 장난감, 퍼레 놀이, 퍼레 표정, 퍼레 패턴, 공략, 퍼레 반응"),
        guide("decor", "퍼레 받아쓰기", "화면 꾸미기 › 퍼레 두뇌 › 받아쓰기", "퍼레 음성 인식, 퍼레 트랜스크라이브, 퍼레 위스퍼, 퍼레 스크라이브, 퍼레 GPT Transcribe, 음성 대화 받아쓰기"),
        guide("decor", "퍼레가 내 목소리 알아보기", "홈 화면의 ‘화면 꾸미기’ › 퍼레 › ‘내 목소리’에서 등록해요", "내 목소리, 목소리 등록, 퍼레, 음성 대화"),
        guide("decor", "퍼레의 기억 · 하루 기록", "화면 꾸미기 › 퍼레", "퍼레 기억, 하루 기록 쓰기, 일기, 부르는 호칭"),
        guide("decor", "홈 화면 페이지", "화면 꾸미기 › 홈 화면", "퍼레 홈, 배경화면, 왼쪽 페이지, 오른쪽 페이지, 내 페이지, 런처"),
        guide("chat", "메인 대화 설정", "메인 대화의 ⋯ 메뉴에 있어요", "대화 설정, 답변 자동 읽기, 이미지 만들기, 보내는 대화 분량, 프로필, 자동 요약, 고정 기억, 대화 기록 삭제"),
        guide("work", "에이전트 팀", "작업창 입력칸의 ＋에서 골라요", "팀, 에이전트, 병렬"),
        guide("work", "작업창 모델·생각 깊이", "작업창 입력칸의 모델 이름에서 골라요", ""),
        guide("schedules", "예약 작업 · 조건 알림", "작업창 › 예약 작업", "예약, 스케줄, 매일, 반복 작업, 조건, 알림 받기, 정해진 시각"),
        guide("record", "화면 녹화", "음성 비서 화면의 ‘녹음’ › 화면 녹화", "녹화 화질, 녹화 소리, 마이크, 미디어 소리, 녹화 타일"),
        guide("recording", "녹음 요약 모델", "음성 비서 화면의 ‘녹음’에서 골라요", ""),
        guide("keep", "기록 자동 정리", "음성 비서 화면의 ‘기록’ › 자동 정리", "기록 보관, 기록 지우기, 30일, 90일, 1년"),
        guide("browser", "브라우저 모델", "AI 브라우저 입력창 아래 모델 줄에서 골라요", ""),
        guide("browser", "브라우저 권한 · 기억 · 비밀번호", "AI 브라우저의 ⋯ 메뉴에 있어요", "읽기만, 권한 모드, 저장한 비밀번호, 데스크톱 사이트, 시크릿 탭"),
        guide("mytube", "마이튜브 재생", "마이튜브 맨 아래 ‘재생’", "화면 꺼져도 계속 재생, 백그라운드 재생, 유튜브 로그인, 프리미엄, 오디오 도구, yt-dlp, MP3"),
        guide("security", "휴대폰 보안 경고", "내 휴대폰 › 휴대폰 보안", "변경 알림, 문자 사기 경고, 스미싱, Wi-Fi 경고, 좀비폰, 해킹"),
        guide("navigation", "내비게이션", "내 휴대폰 › 내비게이션", "자주 가는 곳, 집, 회사, 경유지, 안내 시작 버튼 대신 누르기, 길안내"),
        guide("notices", "알림 비서", "내 휴대폰 › 알림 비서", "알림 모아 보기, 알림 요약, 알림 접근"),
        guide("radar", "메타 레이더 설정", "메타 레이더의 ‘설정’ 탭", "레이더 알림, 조용한 시간, 저절로 새로 고침, 자동 조사, AI 데스크, 관심 테마"));

    private static Entry page(String page, String title, String path, String keywords) { return new Entry(Kind.PAGE, page, title, path, words(keywords), ""); }
    private static Entry setting(String page, String title, String path) { return new Entry(Kind.SETTING, page, title, path, List.of(), ""); }
    private static Entry guide(String open, String title, String where, String keywords) { return new Entry(Kind.GUIDE, SCREENS, title, where, words(keywords), open); }
    private static List<String> words(String list) { return list.isBlank() ? List.of() : List.of(list.split(", ")); }

    /** What is compared: lower case (Locale.ROOT) without spaces, 「·」 or quotes, so 「사용량 · 남은 한도」 and 「사용량남은한도」 meet. */
    public static String normalize(String text) {
        if (text == null) return "";
        StringBuilder kept = new StringBuilder();
        for (char c : text.strip().toLowerCase(Locale.ROOT).toCharArray()) if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && "·‘’“”".indexOf(c) < 0) kept.append(c);
        return kept.toString();
    }

    /** At most LIMIT entries for what was typed, best first; nothing for a blank query. */
    public static List<Result> find(String query) {
        String wanted = normalize(query);
        if (wanted.isEmpty()) return List.of();
        // Title start, title, path, keyword.
        List<List<Result>> ranks = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Entry entry : ENTRIES) {
            String title = normalize(entry.title());
            if (title.startsWith(wanted)) ranks.get(0).add(new Result(entry, ""));
            else if (title.contains(wanted)) ranks.get(1).add(new Result(entry, ""));
            else if (normalize(entry.path()).contains(wanted)) ranks.get(2).add(new Result(entry, ""));
            else for (String keyword : entry.keywords()) if (normalize(keyword).contains(wanted)) { ranks.get(3).add(new Result(entry, keyword)); break; }
        }
        List<Result> found = new ArrayList<>();
        for (List<Result> rank : ranks) for (Result result : rank) if (found.size() < LIMIT) found.add(result);
        return found;
    }
}
