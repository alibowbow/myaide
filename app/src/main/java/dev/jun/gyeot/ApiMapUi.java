package dev.jun.gyeot;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import dev.jun.gyeot.core.ApiMap;
import dev.jun.gyeot.core.DecisionChoice;
import dev.jun.gyeot.core.DecisionModels;
import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.OpenAiVoice;
import dev.jun.gyeot.core.VoiceControl;
import dev.jun.gyeot.core.VoiceModels;
import dev.jun.gyeot.core.WorkBook;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 설정 → AI 활용 → API 맵 (준, 2026-12-10: "Api 맵을 만들어줘 / 현재 이 앱에서 api들이 다 어떻게 설정되고 쓰이고 있는지를 한 눈에
 * 볼 수 있고 수정할 수 있는 api맵을 추가해줘"): every API the app reaches and every place that sends to one, on one page, as
 * they are saved now (core/ApiMap). [API별 | 기능별] at the end of the summary line: by API, each connection with how it is
 * connected and paid and the places that go to it (now, or when another cannot); by use, each place with what it goes to
 * now and who takes over. A place waiting on an API that is not connected says 연결 필요 in red, one on a paid key 유료.
 * Changing is where the choice is made, a tap away: a use opens its own model menu (the screens' AIs, 퍼레 두뇌, 음성조작, the
 * voice's model) or a small menu of its choices (받아쓰기, 통역, 말하는 목소리), else the settings page that holds it; an API
 * opens a small menu of its places and its connection's page. Nothing here is kept: the page reads the settings each time.
 */
final class ApiMapUi {
    static final String PAGE = "apimap";
    private static final String[] VIEWS = {"API별", "기능별"};
    /** The view chosen in this process (the page is drawn again after a change). */
    private static int view;

    private final Activity activity; private final Ui ui; private final AppStore store;
    /** Opens a settings page, scrolled to a row of it ("" none). */
    private final BiConsumer<String, String> open;
    private final Runnable redraw;
    ApiMapUi(Activity activity, Ui ui, AppStore store, BiConsumer<String, String> open, Runnable redraw) {
        this.activity = activity; this.ui = ui; this.store = store; this.open = open; this.redraw = redraw;
    }

    LinearLayout page() {
        LinearLayout page = ui.column();
        List<ApiMap.Api> apis = apis(); List<ApiMap.Use> uses = uses();
        // The counts with their colours (the same dots as the rows), and the switcher at the line's end (CLAUDE.md: a few
        // choices at the end of a line that is there anyway).
        LinearLayout head = ui.row(); head.setGravity(android.view.Gravity.CENTER_VERTICAL); head.setPadding(ui.dp(16), ui.dp(10), ui.dp(12), ui.dp(2));
        int[] n = ApiMap.counts(apis, uses);
        android.text.SpannableStringBuilder sum = new android.text.SpannableStringBuilder();
        dot(sum, Ui.GREEN); sum.append("연결 ").append(String.valueOf(n[0])).append("곳");
        if (n[3] > 0) { sum.append("   "); dot(sum, Ui.RED); sum.append("연결 필요 ").append(String.valueOf(n[3])).append("곳"); }
        if (n[2] > 0) { sum.append("   "); dot(sum, Ui.ORANGE); sum.append("유료 ").append(String.valueOf(n[2])).append("곳"); }
        TextView summary = ui.text("", 13.5f, 600, Ui.TEXT); summary.setText(sum);
        head.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(ui.switcher(VIEWS, view, i -> { view = i; redraw.run(); }));
        page.addView(head);
        if (view == 0) byApi(page, apis, uses); else byUse(page, apis, uses);
        page.addView(ui.footer((view == 0 ? "줄의 숫자는 지금 그 API로 가는 기능 수, ‘대신’은 고른 것이 안 될 때 넘겨받는 곳이에요. "
            : "점: 초록은 연결된 곳으로, 주황은 돈이 드는 키로, 빨강은 연결이 없어서 기다리는 곳이에요. ")
            + "줄을 누르면 그 자리에서 바꾸거나 바꾸는 곳이 열려요. 키·로그인은 이 기기 안에만 암호화해 보관하고 여기에는 보여 주지 않아요."));
        return page;
    }
    /** A coloured dot and a space, at the end of b. */
    private static void dot(android.text.SpannableStringBuilder b, int color) {
        int at = b.length(); b.append("● ");
        b.setSpan(new android.text.style.ForegroundColorSpan(color), at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ── API별 ──

    /** Whether the APIs neither connected nor used show one by one (folded into one row at first). */
    private static boolean offOpen;

    /**
     * By where each API stands (준: "APi맵이 가독성이 많이 떨어져": every API in its kind, each with two or three gray lines): 쓰는
     * 중, 연결이 필요해요, 연결됐지만 쓰는 곳 없음, 연결 안 됨 (one row until opened), 키 없이 읽는 데이터; a row is its name, one
     * line (how and where) and how many go to it.
     */
    private void byApi(LinearLayout page, List<ApiMap.Api> apis, List<ApiMap.Use> uses) {
        for (Map.Entry<ApiMap.State, List<ApiMap.Api>> section : ApiMap.byState(apis, uses).entrySet()) {
            ApiMap.State st = section.getKey(); List<ApiMap.Api> list = section.getValue();
            page.addView(ui.sectionHeader(st.title + " · " + list.size()));
            LinearLayout group = ui.group();
            if (st == ApiMap.State.OFF && !offOpen) {
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < list.size() && i < 4; i++) names.append(i == 0 ? "" : ", ").append(list.get(i).name());
                if (list.size() > 4) names.append(" 외 ").append(list.size() - 4);
                ui.addRow(group, lines(ui.listRow(0, 0, "연결 안 된 API " + list.size() + "개 보기", names.toString(), ui.chevron(), () -> { offOpen = true; redraw.run(); })), false);
                page.addView(group);
                continue;
            }
            for (int i = 0; i < list.size(); i++) {
                ApiMap.Api a = list.get(i);
                List<ApiMap.Use> its = ApiMap.usesOf(a.id(), uses);
                View trailing = st == ApiMap.State.WAITING ? ui.badge("연결 필요", Ui.RED) : trail(ApiMap.count(a, uses));
                LinearLayout[] row = {null};
                row[0] = lines(ui.listRow(0, 0, a.name(), ApiMap.apiShort(a, uses), trailing, () -> apiMenu(row[0], a, its)));
                ui.addRow(group, row[0], i < list.size() - 1);
            }
            page.addView(group);
        }
    }
    /** A row's end: how many go to it, quiet, and the chevron. */
    private View trail(String count) {
        if (count.isEmpty()) return ui.chevron();
        LinearLayout end = ui.row(); end.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView n = ui.text(count, 13, 600, Ui.MUTED); n.setPadding(0, 0, ui.dp(4), 0);
        end.addView(n); end.addView(ui.chevron());
        return end;
    }
    /** An API's small menu: its places (each changed where it is chosen), then its connection's page. */
    private void apiMenu(View anchor, ApiMap.Api a, List<ApiMap.Use> its) {
        Ui.Menu menu = ui.menu(a.name(), a.connected() ? (a.role().isBlank() ? a.how() : a.role()) : "연결 안 됨");
        if (!its.isEmpty()) menu.section("쓰는 곳");
        for (ApiMap.Use u : its) menu.item(u.name() + (a.id().equals(u.first()) ? "" : " · 대신"), () -> edit(u, anchor));
        if (!a.page().isEmpty()) menu.line().item(R.drawable.ic_key, a.connected() ? "연결 설정 열기" : "연결하기", () -> open.accept(a.page(), ""));
        else if (its.isEmpty()) menu.item("키 없이 읽어요 · 보내는 건 찾는 말뿐", () -> {});
        menu.show(anchor);
    }

    // ── 기능별 ──

    /** By area: each place, a dot (green there, orange a paid key, red waiting) and what it goes to now, one line. */
    private void byUse(LinearLayout page, List<ApiMap.Api> apis, List<ApiMap.Use> uses) {
        for (Map.Entry<String, List<ApiMap.Use>> area : ApiMap.byArea(uses).entrySet()) {
            page.addView(ui.sectionHeader(area.getKey()));
            LinearLayout group = ui.group();
            List<ApiMap.Use> list = area.getValue();
            for (int i = 0; i < list.size(); i++) {
                ApiMap.Use u = list.get(i);
                ApiMap.Health h = ApiMap.health(u, apis);
                View trailing = h == ApiMap.Health.WAITING ? ui.badge("연결 필요", Ui.RED) : ui.chevron();
                LinearLayout[] row = {null};
                row[0] = lines(ui.listRow(0, 0, u.name(), ApiMap.useLine(u), trailing, () -> edit(u, row[0])));
                if (row[0] instanceof Ui.ListRow r && r.parts.subtitle() != null) {
                    android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder();
                    dot(line, switch (h) { case WAITING -> Ui.RED; case PAID -> Ui.ORANGE; case OK -> Ui.GREEN; case NONE -> Ui.GRAY; });
                    line.append(ApiMap.useLine(u));
                    r.parts.subtitle().setText(line);
                }
                row[0].setContentDescription(u.name() + ", " + ApiMap.useDetail(u) + (h == ApiMap.Health.WAITING ? ", 연결 필요" : h == ApiMap.Health.PAID ? ", 유료" : ""));
                ui.addRow(group, row[0], i < list.size() - 1);
            }
            page.addView(group);
        }
    }

    /** A row whose line may wrap (never cut with …): two lines at most in practice, the line being one short sentence. */
    private static LinearLayout lines(LinearLayout row) {
        if (row instanceof Ui.ListRow r && r.parts.subtitle() != null) { r.parts.subtitle().setSingleLine(false); r.parts.subtitle().setMaxLines(4); r.parts.subtitle().setEllipsize(null); }
        return row;
    }

    // ── What is saved now ──

    /** The APIs, in the order the page shows them. */
    List<ApiMap.Api> apis() {
        List<ApiMap.Api> out = new ArrayList<>();
        JSONObject gpt = store.openai.describe();
        boolean plan = "chatgpt".equals(gpt.optString("mode"));
        out.add(api(WorkBook.CHATGPT, "ChatGPT", store.openai.connected(), plan ? (gpt.optBoolean("plan") ? "구독 로그인" : "구독 로그인 · 플랜 허용 필요") : "로그인 안 됨", ApiMap.Cost.PLAN, "chatgpt"));
        out.add(api(WorkBook.OPENAI, "OpenAI API", store.openaiApi.connected(), store.openaiApi.connected() ? "API 키 · 따로 과금" : "", ApiMap.Cost.PAID, MainActivity.OPENAI_API_PAGE));
        out.add(api(WorkBook.CLAUDE, "Claude", store.claude.connected(), store.claude.connected() ? "API 키" : "", ApiMap.Cost.PAID, "claude"));
        out.add(api(WorkBook.GEMINI, "Gemini", store.secrets.hasKey() || store.gemini.connected(), store.secrets.hasKey() || store.gemini.connected() ? "API 키" : "", ApiMap.Cost.TIER, "key"));
        out.add(api(WorkBook.GROK, "Grok", store.grok.connected(), store.grok.connected() ? "구독 로그인" : "", ApiMap.Cost.PLAN, "grok"));
        out.add(api(WorkBook.NIM, "NVIDIA NIM", store.nim.connected(), store.nim.connected() ? "API 키" : "", ApiMap.Cost.FREE, "nim"));
        out.add(api(WorkBook.GROQ, "Groq", store.groq.connected(), store.groq.connected() ? "API 키 · 무료 한도" : "", ApiMap.Cost.FREE, "groq"));
        out.add(api(WorkBook.ANTIGRAVITY, "Antigravity (Gemini)", store.antigravity.connected(), store.antigravity.connected() ? "구독 로그인" : "", ApiMap.Cost.PLAN, "antigravity"));
        out.add(api("openrouter", "OpenRouter", ApiMap.VOICE, store.openrouter.connected(), store.openrouter.connected() ? "API 키 · 디시전만" : "", ApiMap.Cost.PAID, "openrouter", "디시전 모델"));
        out.add(api("liquid", "Liquid AI", ApiMap.VOICE, store.liquid.connected(), store.liquid.connected() ? "API 키" : "", ApiMap.Cost.PAID, "liquid", "디시전 모델"));
        out.add(api("elevenlabs", "ElevenLabs", ApiMap.VOICE, store.elevenlabs.connected(), store.elevenlabs.connected() ? "API 키" : "", ApiMap.Cost.PAID, "elevenlabs", "받아쓰기 (Scribe)"));
        out.add(api("typecast", "타입캐스트", ApiMap.VOICE, store.typecast.connected(), store.typecast.connected() ? "API 키" : "", ApiMap.Cost.PAID, "typecast", "퍼레의 목소리"));
        out.add(new ApiMap.Api(ApiMap.DEVICE, "휴대폰", ApiMap.VOICE, true, "기기 안 · 인식기와 목소리", ApiMap.Cost.DEVICE, "", "모델 없이 폰에서"));
        out.add(api("github", "GitHub", ApiMap.SERVICE, store.githubConnected(), store.githubConnected() ? "로그인됨" : "", ApiMap.Cost.NONE, "github", "작업창·메인 대화가 저장소를 읽고 고침"));
        out.add(api("drive", "Google Drive", ApiMap.SERVICE, store.drive.connected(), store.drive.connected() ? "로그인됨" : "", ApiMap.Cost.NONE, "drive", "앱 백업 · 파일 읽기"));
        out.add(api("gmail", "Gmail", ApiMap.SERVICE, store.gmail.connected(), store.gmail.connected() ? "로그인됨" : "", ApiMap.Cost.NONE, "gmail", "메일 읽기 · 보낼 때는 묻기"));
        out.add(api("calendar", "휴대폰 캘린더", ApiMap.SERVICE, PhoneCalendar.on(store), PhoneCalendar.on(store) ? "켜짐" : "꺼짐", ApiMap.Cost.NONE, "calendar", "일정 읽기·쓰기"));
        out.add(api("naver", "네이버 길안내", ApiMap.SERVICE, NaverPlacesClient.connected(store), NaverPlacesClient.connected(store) ? "API 키" : "", ApiMap.Cost.NONE, "connectors", "길안내 목적지 찾기"));
        out.add(api("archive", "마이아카이브", ApiMap.SERVICE, store.archiveConnected(), store.archiveConnected() ? "연결됨" : "", ApiMap.Cost.NONE, "connectors", "글 보관·찾기"));
        JSONArray servers = store.connectors();
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i); if (server == null) continue;
            String name = server.optString("name").isBlank() ? server.optString("host", "MCP") : server.optString("name");
            out.add(api("mcp:" + i, name, ApiMap.SERVICE, true, "MCP 커넥터", ApiMap.Cost.NONE, "connectors", "대화가 도구로 씀 · 바꾸는 도구는 처음 한 번 묻기"));
        }
        out.add(new ApiMap.Api("nasdaq", "Nasdaq · SEC", ApiMap.OPEN, true, "키 없음", ApiMap.Cost.NONE, "", "메타 레이더의 시세·공시"));
        out.add(new ApiMap.Api("youtube", "YouTube 검색", ApiMap.OPEN, true, "로그인 없이", ApiMap.Cost.NONE, "", "마이튜브·LP 찾기 · 노래 틀기"));
        out.add(new ApiMap.Api("duckduckgo", "DuckDuckGo", ApiMap.OPEN, true, "키 없음", ApiMap.Cost.NONE, "", "음성조작이 사이트 주소 찾기"));
        return out;
    }
    private static ApiMap.Api api(String id, String name, boolean connected, String how, ApiMap.Cost cost, String page) {
        return new ApiMap.Api(id, name, ApiMap.AI, connected, how, cost, page, "");
    }
    private static ApiMap.Api api(String id, String name, String kind, boolean connected, String how, ApiMap.Cost cost, String page, String role) {
        return new ApiMap.Api(id, name, kind, connected, how, cost, page, role);
    }

    /** Every place that sends a request, in the page's order. */
    List<ApiMap.Use> uses() {
        List<ApiMap.Use> out = new ArrayList<>();
        // ── 대화 · 작업 ──
        out.add(scoped("main", "메인 대화", "mainChatModels", "연결된 다음 큰 모델로 한 번"));
        out.add(buddy());
        out.add(scoped("work", "새 작업창", ScopedModels.DRAFT, "팀 설정의 자동 전환 (한도일 때)"));
        out.add(scoped("browser", "AI 브라우저의 AI", BrowserModels.KEY, "NIM → GPT → Grok → Antigravity (한도일 때, 무료·구독만)"));
        out.add(scoped("kakao", "톡 작업대 AI", "kakaoDeskModels", ""));
        out.add(scoped("keyboard", "자판 AI 교정", "keyboardFixModels", ""));
        out.add(scoped("mytube", "마이튜브 AI", "mytubeModels", ""));
        out.add(scoped("videoChat", "영상 대화 AI", "videoChatModels", ""));
        out.add(scoped("board", "판서 AI", "boardModels", ""));
        out.add(scoped("projects", "프로젝트 AI", "projectModels", ""));
        out.add(scoped("trading", "트레이딩 차트 분석", "tradingModels", ""));
        out.add(scoped("explorer", "파일 탐색기 AI", "fileExplorerModels", ""));
        out.add(scoped("school", "선생님 세팅 AI", "schoolSetupModels", ""));
        out.add(scoped("recording", "녹음 요약 AI", ScopedModels.RECORDING, ""));
        // ── 음성 ──
        out.add(voice());
        out.add(control());
        out.add(interpreter());
        out.add(buddyVoice());
        boolean sulafat = AskClips.on(store);
        out.add(use("controlVoice", ApiMap.SPEECH, "음성조작이 하는 말", sulafat ? "Gemini 4 Live · Sulafat (저장한 녹음 먼저)" : "휴대폰 음성", sulafat ? "휴대폰 음성" : "",
            sulafat ? List.of(WorkBook.GEMINI, ApiMap.DEVICE) : List.of(ApiMap.DEVICE), ""));
        // ── 받아쓰기 ──
        out.add(controlEars());
        out.add(ear("ear", "퍼레 귀", BuddyTalk.ear(store)));
        out.add(ear("dictation", "받아쓰기 모드", store.dictationEngine()));
        boolean gemini = store.secrets.hasWorkKey();
        out.add(use("mic", ApiMap.EARS, "입력창 마이크", gemini ? GeminiProtocol.transcribeLabel() : "휴대폰 음성 인식", gemini ? "휴대폰 음성 인식" : "",
            gemini ? List.of(WorkBook.GEMINI) : List.of(ApiMap.DEVICE), ""));
        out.add(use("recordingStt", ApiMap.EARS, "녹음 파일 받아쓰기", "Gemini Transcribe 1", "3.5 Transcribe → Flash-Lite", List.of(WorkBook.GEMINI), ""));
        // ── 디시전 ──
        DecisionChoice.Resolved phone = Decisions.resolveQuiet(store);
        String phoneLine = DecisionChoice.shown(Decisions.chosen(store), phone) + (phone.openrouter() ? " · " + store.openrouterModels.pickName() : "");
        out.add(use("phoneDecision", ApiMap.DECIDE, "폰 조작·퍼레 반응 디시전", phoneLine, "대화 AI가 이어서", List.of(judgeApi(phone)), phone.why()));
        DecisionIntelligence.Standing web = store.intelligence.standing("browser_action");
        out.add(use("browserDecision", ApiMap.DECIDE, "AI 브라우저 디시전", store.browserDecisions() ? "작업별 자동 · " + store.intelligence.standingLine(web) : "꺼짐 · 브라우저 AI가 모든 단계를 판단", "", List.of(), ""));
        // ── 뒤에서 하는 일 ──
        out.add(use("chores", ApiMap.BACKGROUND, "잡일 (요약·분류·대사)", "Groq · GPT OSS 120B", "Gemma 4 → Gemini Flash-Lite", List.of(WorkBook.GROQ, WorkBook.GEMINI), ""));
        out.add(use("effort", ApiMap.BACKGROUND, "생각 깊이 자동 판정", "Groq · GPT OSS 20B", "NVIDIA", List.of(WorkBook.GROQ, WorkBook.NIM), ""));
        out.add(use("radar", ApiMap.BACKGROUND, "메타 레이더 조사", "역할마다 무료·구독 AI 먼저 (소셜은 Grok의 X 검색)", "다음 무료·구독 AI(유료 키는 고른 것만)",
            List.of(WorkBook.GROK, "nasdaq", WorkBook.CHATGPT, WorkBook.NIM), ""));
        out.add(use("agent", ApiMap.BACKGROUND, "홈 에이전트 (증시 뉴스)", "Grok · 웹·X 검색", "", List.of(WorkBook.GROK), ""));
        return out;
    }
    private static ApiMap.Use use(String id, String area, String name, String now, String then, List<String> apis, String note) {
        return new ApiMap.Use(id, area, name, now, then, apis, note);
    }

    /** A screen's own AI as it answers now (ScopedModels.answering): its pick, or the main chat's AI when it has none connected. */
    private ApiMap.Use scoped(String id, String name, String setting, String then) {
        ScopedModels s = ScopedModels.peek(store, setting);
        ScopedModels.Answer a;
        try { a = s.answering(); } catch (RuntimeException unreadable) { a = null; }
        if (a == null) return use(id, ApiMap.TALK, name, "연결된 AI 없음", then, List.of(), "");
        String own = "";
        try { own = s.engine(); } catch (RuntimeException unreadable) { /* as not chosen */ }
        String note = !a.fallback() ? "" : own.isBlank() ? "메인 대화 따라감" : "고른 " + WorkBook.author(own) + " 연결 안 됨";
        List<String> apis = new ArrayList<>(); apis.add(a.engine());
        for (String e : thenApis(id)) if (!apis.contains(e)) apis.add(e);
        return use(id, ApiMap.TALK, name, modelWords(a.engine(), a.model(), a.source()), then, apis, note);
    }
    /** The APIs that take over for a screen when its own cannot (BrainRoutes: the browser's order). */
    private static List<String> thenApis(String id) {
        return "browser".equals(id) ? List.of(WorkBook.NIM, WorkBook.CHATGPT, WorkBook.GROK, WorkBook.ANTIGRAVITY) : List.of();
    }
    /** "Claude · Opus 5.5 · 높음": the AI, its model and its thinking level when it has levels. */
    private String modelWords(String engine, String model, ScopedModels source) {
        TeamRoster roster = new TeamRoster(store, source);
        String words = WorkBook.author(engine) + (model.isBlank() ? "" : " · " + roster.label(engine, model));
        try {
            if (source.autoEffort()) return words + " · 생각 깊이 자동";
            dev.jun.gyeot.core.Reasoning.Profile p = new TeamRoster(store).profile(engine, model);
            if (!p.efforts.isEmpty()) { String e = source.effort(engine, model); words += " · " + MyTubeChat.effortWord(engine, e.isEmpty() ? p.defaultEffort : e); }
        } catch (RuntimeException unreadable) { /* the model alone */ }
        return words;
    }
    private ApiMap.Use buddy() {
        List<String> apis = new ArrayList<>();
        if (BuddyTalk.CUSTOM.equals(BuddyTalk.brain(activity))) for (ScopedModels.Answer a : BuddyTalk.answerers(store)) if (!apis.contains(a.engine())) apis.add(a.engine());
        if (BuddyTalk.NIM.equals(BuddyTalk.brain(activity))) apis.add(WorkBook.NIM);
        if (!apis.contains(WorkBook.GROQ)) apis.add(WorkBook.GROQ);
        return use("buddy", ApiMap.TALK, "퍼레 두뇌", BrainPicker.label(activity), "", apis, "");
    }
    private ApiMap.Use voice() {
        VoiceModels.Pick p = VoiceModelMenu.current(store);
        String api = switch (p.group()) { case GEMINI -> WorkBook.GEMINI; case GPT_KEY -> WorkBook.OPENAI; case GPT_SIGNIN -> WorkBook.CHATGPT; case GROK -> WorkBook.GROK; };
        return use("voice", ApiMap.SPEECH, "음성 대화 모델", p.shown(), "", List.of(api), "");
    }
    private ApiMap.Use control() {
        DecisionModels.Judge judge = VoiceControlService.judgeNow(store);
        ScopedModels scope = ScopedModels.voiceControlIfSet(store);
        String[] ai = scope == null ? new String[]{"", ""} : VoiceControlService.ai(store, scope);
        String aiWords = ai[0].isEmpty() ? (scope == null ? "처음 켤 때 정해요" : "연결된 AI 없음") : modelWords(ai[0], ai[1], scope) + (VoiceControlService.aiAuto(store) ? " (자동)" : "");
        List<String> apis = new ArrayList<>();
        String now;
        if (judge == null || DecisionModels.NONE.equals(judge.key())) now = aiWords;
        else {
            now = VoiceControlService.judgeName(store, judge);
            String j = judgeApi(judge.engine()); if (!j.isEmpty()) apis.add(j);
        }
        if (!ai[0].isEmpty() && !apis.contains(ai[0])) apis.add(ai[0]);
        String then = judge == null || DecisionModels.NONE.equals(judge.key()) ? "" : "확신 없으면 " + aiWords;
        return use("control", ApiMap.SPEECH, "음성조작 판단", now, then, apis, "");
    }
    private ApiMap.Use interpreter() {
        boolean gpt = OpenAiVoice.ENGINE_GPT.equals(store.interpreterEngine());
        String gemini = AppStore.modelLabel(GeminiProtocol.translateModel());
        return gpt ? use("interpreter", ApiMap.SPEECH, "통역 모델", "GPT Realtime Translate", gemini + " (태국어·아랍어, 거절되면)", List.of(WorkBook.OPENAI, WorkBook.GEMINI), "")
            : use("interpreter", ApiMap.SPEECH, "통역 모델", gemini, GeminiProtocol.TRANSLATE.equals(GeminiProtocol.translateModel()) ? "3.5 Live Translate" : "", List.of(WorkBook.GEMINI), "");
    }
    private ApiMap.Use buddyVoice() {
        boolean typecast = store.typecast.connected() && !store.typecast.voice().optString("id").isBlank();
        return typecast ? use("buddyVoice", ApiMap.SPEECH, "퍼레 목소리", "타입캐스트 · " + store.typecast.voice().optString("name", "고른 목소리"), "휴대폰 음성", List.of("typecast", ApiMap.DEVICE), "")
            : use("buddyVoice", ApiMap.SPEECH, "퍼레 목소리", "휴대폰 음성", "", List.of(ApiMap.DEVICE), store.typecast.connected() ? "타입캐스트 목소리를 고르면 타입캐스트로" : "타입캐스트를 연결하면 타입캐스트로");
    }
    /** A recognizer chosen for a place (VoiceControl.STTS id), with the API it goes to. */
    /**
     * 음성조작 받아쓰기: Gemini Transcribe Live 1, the rest its backups in their order (준: "기본을 제미나이로 하고 나머지는
     * 백업요원으로 하자"); the one that hears now first (a backup when Gemini cannot), the others as taking over.
     */
    private ApiMap.Use controlEars() {
        List<String> order = VoiceControl.order(store.settings.getString(VoiceControlService.STT, ""), store.settings.getString(VoiceControlService.STT_FIRST, ""));
        String now = VoiceControl.next(order, this::sttUsable, java.util.Set.of());
        if (now.isEmpty()) now = order.get(0);
        List<String> rest = new java.util.ArrayList<>(order); rest.remove(now);
        List<String> apis = new java.util.ArrayList<>(List.of(sttApi(now)));
        for (String id : rest) { String a = sttApi(id); if (!apis.contains(a)) apis.add(a); }
        List<String> backs = new java.util.ArrayList<>(rest); backs.remove(VoiceControl.STT_GEMINI);
        String note = (!now.equals(order.get(0)) && VoiceControl.STT_GEMINI.equals(order.get(0)) ? "Gemini 키 없음 · " : "") + "백업 " + VoiceControl.backupLine(backs);
        return use("sttControl", ApiMap.EARS, "음성조작 받아쓰기", VoiceControl.liveName(now), "", apis, note);
    }
    private boolean sttUsable(String id) {
        return switch (id) {
            case VoiceControl.STT_GEMINI -> store.secrets.hasWorkKey();
            case VoiceControl.STT_WHISPER -> store.groq.connected();
            case VoiceControl.STT_SCRIBE -> store.elevenlabs.connected();
            case VoiceControl.STT_GPT -> OpenAiVoices.usable(store);
            case VoiceControl.STT_PHONE -> SpeechInput.available(activity);
            default -> false;
        };
    }
    private ApiMap.Use ear(String id, String name, String chosen) {
        return use(id, ApiMap.EARS, name, VoiceControl.sttLabel(chosen), "", List.of(sttApi(chosen)), "");
    }
    private static String sttApi(String stt) {
        return switch (stt == null ? "" : stt) {
            case VoiceControl.STT_WHISPER -> WorkBook.GROQ; case VoiceControl.STT_SCRIBE -> "elevenlabs"; case VoiceControl.STT_GPT -> WorkBook.OPENAI;
            case VoiceControl.STT_PHONE -> ApiMap.DEVICE; default -> WorkBook.GEMINI;
        };
    }
    /** The API a decision model goes to (DecisionModels' engines); "" for the task router (several) or none. */
    private static String judgeApi(String engine) {
        return switch (engine == null ? "" : engine) {
            case WorkBook.GEMINI -> WorkBook.GEMINI; case WorkBook.OPENAI -> WorkBook.OPENAI; case DecisionModels.LIQUID -> "liquid"; case DecisionModels.OPENROUTER -> "openrouter"; default -> "";
        };
    }
    private static String judgeApi(DecisionChoice.Resolved r) {
        if (!r.on()) return ApiMap.DEVICE;
        if (r.openrouter()) return "openrouter";
        return switch (r.id()) { case DecisionChoice.GEMINI -> WorkBook.GEMINI; case DecisionChoice.GPT -> WorkBook.OPENAI; case DecisionChoice.LIQUID -> "liquid"; default -> ApiMap.DEVICE; };
    }

    // ── Changing ──

    /** Changes a place where its choice is made. */
    void edit(ApiMap.Use u, View anchor) {
        switch (u.id()) {
            case "main" -> popover(anchor, () -> ScopedModels.main(store));
            case "work" -> popover(anchor, () -> new ScopedModels(store, ""));
            case "browser" -> popover(anchor, () -> ScopedModels.browser(store));
            case "kakao" -> popover(anchor, () -> ScopedModels.kakao(store));
            case "keyboard" -> popover(anchor, () -> ScopedModels.keyboard(store));
            case "mytube" -> popover(anchor, () -> ScopedModels.mytube(store));
            case "videoChat" -> popover(anchor, () -> ScopedModels.videoChat(store));
            case "board" -> popover(anchor, () -> ScopedModels.board(store));
            case "projects" -> popover(anchor, () -> ScopedModels.projects(store));
            case "trading" -> popover(anchor, () -> ScopedModels.trading(store));
            case "explorer" -> popover(anchor, () -> ScopedModels.explorer(store));
            case "school" -> popover(anchor, () -> ScopedModels.schoolSetup(store));
            case "recording" -> popover(anchor, () -> ScopedModels.recording(store));
            case "buddy" -> BrainPicker.popover(activity, ui, anchor, redraw);
            case "voice" -> {
                Ui.Menu menu = ui.menu("음성 대화 모델", "통역·받아쓰기는 따로 골라요");
                VoiceModelMenu.groups(ui, activity, store, menu, redraw);
                menu.show(anchor);
            }
            case "control" -> {
                ScopedModels scope;
                try { scope = ScopedModels.voiceControl(store); } catch (RuntimeException e) { store.error(e.getMessage()); return; }
                VoiceControlUi.popover(activity, ui, store, scope, () -> open.accept("voice", "음성조작 모드"), redraw).show(anchor);
            }
            case "sttControl" -> controlEarsMenu(anchor);
            case "ear" -> {
                Ui.Menu menu = ui.menu("퍼레 귀", "퍼레 음성 대화의 받아쓰기");
                for (ModelPopover.Pick p : BrainPicker.ears(activity, ui, store, redraw)) menu.choice(p.label() + (p.detail().isBlank() ? "" : " · " + p.detail()), p.on(), p.action());
                menu.show(anchor);
            }
            case "dictation" -> sttMenu(anchor, "받아쓰기 모드", List.of(VoiceControl.STT_GEMINI, VoiceControl.STT_SCRIBE, VoiceControl.STT_WHISPER, VoiceControl.STT_GPT), store.dictationEngine(),
                id -> store.settings.edit().putString(AppStore.DICTATION_ENGINE, id).apply());
            case "interpreter" -> {
                boolean gpt = OpenAiVoice.ENGINE_GPT.equals(store.interpreterEngine());
                ui.menu("통역 모델", "다음 통역부터")
                    .choice("Gemini 4 Live Translate", !gpt, () -> { store.settings.edit().putString(AppStore.INTERPRETER_ENGINE, OpenAiVoice.ENGINE_GEMINI).apply(); store.changed(); redraw.run(); })
                    .choice("GPT Realtime Translate · OpenAI API 키", gpt, () -> {
                        store.settings.edit().putString(AppStore.INTERPRETER_ENGINE, OpenAiVoice.ENGINE_GPT).apply(); store.changed();
                        if (!OpenAiVoices.usable(store)) OpenAiApiUi.keySheet(activity, ui, store);
                        redraw.run();
                    }).show(anchor);
            }
            case "controlVoice" -> {
                boolean sulafat = AskClips.on(store);
                ui.menu("음성조작이 하는 말", "묻는 말·브리핑·못 한 까닭")
                    .choice("Gemini · Sulafat", sulafat, () -> { store.settings.edit().putString(AskClips.CHOICE, AskClips.SULAFAT).apply(); AskClips.prepare(activity, store); redraw.run(); })
                    .choice("휴대폰 음성", !sulafat, () -> { store.settings.edit().putString(AskClips.CHOICE, AskClips.PHONE).apply(); redraw.run(); })
                    .show(anchor);
            }
            case "buddyVoice" -> open.accept("typecast", "");
            case "mic", "recordingStt" -> open.accept("key", "");
            case "phoneDecision", "browserDecision" -> open.accept(DecisionCenterUi.PAGE, "");
            case "chores", "effort" -> open.accept("groq", "");
            case "agent" -> open.accept("grok", "");
            case "radar" -> { try { activity.startActivity(new Intent(activity, MetaRadarActivity.class)); } catch (RuntimeException unavailable) { Toast.makeText(activity, "메타 레이더를 열지 못했어요", Toast.LENGTH_SHORT).show(); } }
            default -> { }
        }
    }
    /** A recognizer picked from a small menu: what each needs said beside it, a key sheet when the one picked has none yet. */
    private void sttMenu(View anchor, String title, List<String> ids, String chosen, java.util.function.Consumer<String> save) {
        Ui.Menu menu = ui.menu(title, "다음에 들을 때부터 써요");
        for (String id : ids) {
            String need = switch (id) {
                case VoiceControl.STT_WHISPER -> store.groq.connected() ? "무료" : "Groq 필요";
                case VoiceControl.STT_SCRIBE -> store.elevenlabs.connected() ? "내 키" : "키 넣기";
                case VoiceControl.STT_GPT -> OpenAiVoices.usable(store) ? "OpenAI API 키" : "키 넣기";
                case VoiceControl.STT_PHONE -> "기기 안";
                default -> store.secrets.hasWorkKey() ? "기본" : "Gemini 키 필요";
            };
            menu.choice(VoiceControl.sttLabel(id) + " · " + need, id.equals(chosen), () -> {
                save.accept(id); store.changed();
                if (VoiceControl.STT_SCRIBE.equals(id) && !store.elevenlabs.connected()) ElevenLabsUi.keySheet(activity, ui, store);
                else if (VoiceControl.STT_GPT.equals(id) && !OpenAiVoices.usable(store)) OpenAiApiUi.keySheet(activity, ui, store);
                redraw.run();
            });
        }
        menu.show(anchor);
    }
    /**
     * 음성조작 받아쓰기's menu: Gemini (기본, checked), then the backups in their order, each as it is said or after the
     * utterance; a backup tapped hears first when Gemini cannot (one with no key yet: its key sheet).
     */
    private void controlEarsMenu(View anchor) {
        String first = store.settings.getString(VoiceControlService.STT_FIRST, "");
        Ui.Menu menu = ui.menu("음성조작 받아쓰기", "기본은 Gemini · 안 되면 백업이 대신 들어요");
        menu.choice(VoiceControl.liveName(VoiceControl.STT_GEMINI) + " · " + (store.secrets.hasWorkKey() ? "기본" : "Gemini 키 필요"), true, () -> {
            if (!store.secrets.hasWorkKey()) open.accept("key", "");
        });
        int n = 1;
        for (String id : VoiceControl.backups(first)) {
            String need = switch (id) {
                case VoiceControl.STT_WHISPER -> store.groq.connected() ? "무료" : "Groq 필요";
                case VoiceControl.STT_SCRIBE -> store.elevenlabs.connected() ? "내 키" : "키 넣기";
                case VoiceControl.STT_GPT -> OpenAiVoices.usable(store) ? "API 키" : "키 넣기";
                default -> "기기 안";
            };
            if (n == 1) menu.section("백업 · 안 되면 위에서부터");
            menu.choice(n++ + " · " + VoiceControl.liveName(id) + " · " + need, false, () -> {
                store.settings.edit().putString(VoiceControlService.STT_FIRST, id).apply(); store.changed();
                if (VoiceControl.STT_SCRIBE.equals(id) && !store.elevenlabs.connected()) ElevenLabsUi.keySheet(activity, ui, store);
                else if (VoiceControl.STT_GPT.equals(id) && !OpenAiVoices.usable(store)) OpenAiApiUi.keySheet(activity, ui, store);
                redraw.run();
            });
        }
        menu.show(anchor);
    }
    /** The app's one model menu (ModelPopover) on a screen's own choice, made here when it was never set. */
    void popover(View anchor, Supplier<ScopedModels> make) {
        ScopedModels scope;
        try { scope = make.get(); } catch (RuntimeException e) { store.error(e.getMessage()); return; }
        TeamRoster roster = new TeamRoster(store, scope);
        new ModelPopover(activity, ui, store, scope, new ModelPopover.Catalog() {
            @Override public JSONArray models(String e) { return roster.catalog(e); }
            @Override public String label(String e, String m) { return roster.label(e, m); }
            @Override public dev.jun.gyeot.core.Reasoning.Profile profile(String e, String m) { return new TeamRoster(store).profile(e, m); }
            @Override public String effortLabel(String e, String effort) { return MyTubeChat.effortWord(e, effort); }
            @Override public String effortHint(String effort, String fallback) { return MainActivity.effortHint(effort, fallback); }
            @Override public String team() { return ""; }
        }, e -> {
            try { scope.chooseEngine(e); } catch (RuntimeException failed) { store.error(failed.getMessage()); return; }
            if (!store.ready(e)) Toast.makeText(activity, WorkBook.author(e) + "은(는) 설정 → AI 연결에서 먼저 연결해 주세요", Toast.LENGTH_LONG).show();
            redraw.run();
        }, () -> { String e = scope.engine(); open.accept(e.isBlank() ? "" : MainActivity.settingsPage(e), ""); }, null, redraw).show(anchor);
    }
}
