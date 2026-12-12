package dev.jun.gyeot.core;

import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 작업창의 영상용 3D 컷. 모델은 앱이 지원하는 장면과 시각만 고른다.
 * 저장소, 커밋, HTML, 모듈 주소 및 실행할 자바스크립트는 도구 인수가 아니다.
 * 원본은 engine의 편별 장면을 그대로 쓰고 촬영 시각은 초 단위로 받는다.
 * Android에 의존하지 않아 촬영 계획과 잘못된 입력은 호스트에서 검사할 수 있다.
 */
public final class Engine3dShot {
    private Engine3dShot() {}
    public static final String TOOL = "render_engine3d";
    public static final String REPO = "alibowbow/engine";
    // 변경 가능한 브랜치 대신 검토 대상인 편의 소스 커밋을 고정한다.
    public static final String REVISION = "39d7373b3f5f2c3367333f4ac7d5e8ec7d3fff43";
    public static final String VIZ = "projects/dusty-mammoth/thrust-reverser-short/edit/viz/";
    public static final String PAGE = VIZ + "engine.html";
    public static final String SCENE = "thrust_reverser";
    // 작품별 소스와 진입점을 분리한다. 브랜치명이나 실행 코드를 모델이 정하지 않는다.
    public static final String SUMMER = "summer_romance_01";
    public static final String SUMMER_REVISION = "bb56e0277e45be34528467fc89cb77f1e98752d9";
    public static final String SUMMER_DIR = "projects/short-drama/summer-romance-01/";
    public static final String SUMMER_PAGE = SUMMER_DIR + "phone-entry.html";
    public static final int SUMMER_SECONDS = 50;
    public static final String TIMELINE = "timeline";
    public static final int WIDTH = 1080, HEIGHT = 1920, FPS = 30;
    public static final int MAX_SECONDS = 15, MAX_TIMELINE_SECONDS = 180;
    public static final List<String> VIEWS = List.of("hook", "fan", "split", "core", "bypass", "normal",
            "sleeve", "cascade", "links", "doors", "turn", "exhaust", "reverse", "force", "finish");
    public static final String PHONE = "phone", COLAB = "colab_notebook";
    private static final Set<String> FIELDS = Set.of("scene", "view", "seconds", "offset", "move_start", "move_end", "still_at", "resolution", "captions", "renderer");

    public static JSONObject declaration() {
        JSONArray views = new JSONArray(VIEWS).put(TIMELINE);
        return obj("name", TOOL,
            "description", "기본은 휴대폰 3D 촬영입니다. still_at은 PNG 한 장, 없으면 무음 세로 MP4입니다. 보조 모드는 작품 소스를 포함한 Colab 노트북만 휴대폰에 만듭니다. 이 도구는 외부 업로드나 런타임 연결을 하지 않습니다.",
            "parameters", obj("type", "object", "additionalProperties", false,
                "required", arr("scene", "view", "seconds"), "properties", obj(
                    "scene", obj("type", "string", "enum", arr(SCENE, SUMMER)),
                    "renderer", obj("type", "string", "enum", arr(PHONE, COLAB), "description", "기본 phone. colab_notebook은 보조 작업용 .ipynb 준비만 하며, 실행과 다운로드는 별도입니다."),
                    "resolution", obj("type", "string", "enum", arr("720p", "1080p"), "description", "720p는 720×1280 경량 촬영, 1080p는 1080×1920 본편 촬영입니다. 기본 1080p."),
                    "captions", obj("type", "boolean", "description", "여름 단편의 한국어 대사 자막 표시 여부. 기본 true. edit_video로 대사 자막을 넣을 경우 false."),
                    "view", obj("type", "string", "enum", views, "description", "summer_romance_01은 timeline만 사용합니다. 역추진은 hook 외관 전개, fan 팬, split 공기 분기, core 코어, bypass 바이패스, normal 정상 추력, sleeve 덮개, cascade 격자, links 연결봉 재생, doors 차단판, turn 유선 전환, exhaust 코어 배기, reverse 역추진, force 반작용, finish 마무리입니다."),
                    "seconds", obj("type", "number", "minimum", 1, "maximum", SUMMER_SECONDS, "description", "휴대폰 단편 1~15초, 단편 Colab 노트북 1~50초, 역추진은 두 모드 모두 2~15초. 단편은 offset과의 합이 50초 이하여야 합니다."),
                    "offset", obj("type", "number", "minimum", 0, "maximum", MAX_TIMELINE_SECONDS, "description", "전체 영상에서 촬영할 구간의 시작 초. 카메라, 캐릭터 연기, 자막을 같은 시간축으로 이어 줍니다."),
                    "move_start", obj("type", "number", "minimum", 0, "maximum", MAX_SECONDS, "description", "덮개 전개 시작 시각. sleeve, links 컷 내부의 상대 초이며 move_end와 함께 씁니다."),
                    "move_end", obj("type", "number", "minimum", 0, "maximum", MAX_SECONDS, "description", "덮개 전개 종료 시각. 컷 길이보다 작아야 합니다."),
                    "still_at", obj("type", "number", "minimum", 0, "maximum", SUMMER_SECONDS, "description", "선택 사항. 이 구간의 시작 기준 시각으로 seconds보다 작아야 합니다. 정지 화면 한 장만 그립니다."))));
    }

    public static String instructions() {
        return "\n3D 촬영은 휴대폰의 " + TOOL + "을 우선 사용합니다. 등록된 장면만 지원하며 임의 코드나 다른 저장소를 실행하지 않습니다. "
            + "여객기 역추진은 thrust_reverser, 〈나도 방금 왔어〉는 summer_romance_01과 view=timeline입니다. "
            + "50초 단편은 offset/seconds를 0/10, 10/12, 22/11.4, 33.4/8.6, 42/8로 나눠 순서대로 촬영할 수 있습니다. "
            + "처음에는 720p 정지 화면으로 확인하고 본편은 요청 화질을 사용합니다. 내장 대사 자막과 편집 자막을 겹치지 마세요. "
            + "휴대폰 촬영이 어렵거나 사용자가 요청한 경우에만 AI 브라우저의 Google Colab을 보조 경로로 고려합니다. "
            + "보조 모드는 renderer=colab_notebook으로 필요한 구간만 준비합니다. 단편 전체가 필요하면 offset=0, seconds=50도 가능합니다. "
            + "kind=colab_notebook은 소스가 들어 있는 로컬 노트북이지 영상이 아닙니다. id 대신 브라우저 작업안 browser_task를 반환합니다. "
            + "먼저 browser_tasks로 현재 로그인된 Colab 계정에서 적용 가능한 컴퓨팅 단위와 소모율을 읽기 전용으로 확인합니다. 달러 잔액을 임의 환산하지 않습니다. "
            + "확인 불가 시 멈추고, 해당 노트북의 비공개 소스 전송 및 런타임 사용을 사용자가 승인했을 때만 browser_tasks의 tasks에 browser_task 하나를 넣습니다. "
            + "브라우저 실행 결과와 실제 다운로드 파일을 확인하세요. 불확실한 업로드·실행은 반복하지 말고, 노트북이나 준비 성공을 영상 결과로 보고하지 마세요. "
            + "외부 전송과 비용 관련 사용자 확인을 지키고 추가 결제나 자동 충전을 하지 않습니다. GitHub 토큰이나 로그인 정보는 전달하지 않습니다. "
            + "긴 촬영 전에는 still_at으로 대표 장면 한 장을 확인하고, 실제 발화 정렬이 있으면 그 시각을 우선합니다. "
            + "각 영상 컷에는 전체 시작 시각 offset을 넣습니다. 결과의 id를 edit_video 장면 source에 씁니다. "
            + "성공한 컷은 다시 만들지 말고 중단 전 파일이 있으면 재사용합니다. 무음 컷과 편집·청취 검수를 마친 최종 영상을 구분합니다.";
    }

    /** 검사를 통과한 한 컷. 입력 JSON을 보관하거나 실행할 코드에 직접 섞지 않는다. */
    public static final class Shot {
        public final String scene, view;
        public final int width, height;
        public final boolean captions, colabNotebook;
        public final double seconds, offset, moveStart, moveEnd, stillAt;
        public final int firstFrame, frames;
        private Shot(String scene, String view, double seconds, double offset, double moveStart, double moveEnd, double stillAt, boolean light, boolean captions, boolean colabNotebook) {
            this.scene = scene;
            this.colabNotebook = colabNotebook;
            this.width = light ? 720 : WIDTH;
            this.height = light ? 1280 : HEIGHT;
            this.captions = captions;
            this.view = view; this.seconds = seconds; this.offset = offset;
            this.moveStart = moveStart; this.moveEnd = moveEnd; this.stillAt = stillAt;
            // 각 컷의 길이만 반올림하면 여러 컷 뒤 자막과 영상이 밀린다. 공통 경계를 한 번씩 양자화한다.
            firstFrame = (int) Math.round(offset * FPS);
            frames = stillAt >= 0 ? 1 : (int) Math.round((offset + seconds) * FPS) - firstFrame;
        }
        public boolean summer() { return SUMMER.equals(scene); }
        public String revision() { return summer() ? SUMMER_REVISION : REVISION; }
        public String page() { return summer() ? SUMMER_PAGE : PAGE; }
        public boolean still() { return stillAt >= 0; }
        public long durationMs() { return still() ? 0 : Math.round(frames * 1000.0 / FPS); }
        public long presentationUs(int frame) {
            if (frame < 0 || frame >= frames) throw new IllegalArgumentException("촬영 프레임 번호가 범위를 벗어났어요.");
            return frame * 1_000_000L / FPS;
        }
        /** window.renderAt에 넘길 컷 내부의 시각. 화면을 그리는 데 걸린 실제 시간과 무관하다. */
        public double time(int frame) {
            if (frame < 0 || frame >= frames) throw new IllegalArgumentException("촬영 프레임 번호가 범위를 벗어났어요.");
            if (still()) return stillAt;
            return Math.max(0.0, Math.min(seconds - 0.000001, (firstFrame + frame) / (double) FPS - offset));
        }
        /** engine.html의 p에 전달할 값. dur와 w, h는 렌더 호스트가 따로 고정한다. */
        public JSONObject cues() {
            if (summer()) return obj("offset", offset, "draft", width == 720, "captions", captions);
            JSONObject p = obj("view", view, "offset", offset);
            if (moveStart >= 0) { put(p, "moveStart", moveStart); put(p, "moveEnd", moveEnd); }
            return p;
        }
    }

    private static double number(JSONObject args, String name, double min, double max) {
        Object value = args.opt(name);
        if (!(value instanceof Number n)) throw new IllegalArgumentException(name + "은 숫자로 적어 주세요.");
        double v = n.doubleValue();
        if (!Double.isFinite(v) || v < min || v > max) throw new IllegalArgumentException(name + " 시각이 허용 범위를 벗어났어요.");
        return v;
    }
    public static Shot check(JSONObject args) {
        if (args == null) throw new IllegalArgumentException("촬영할 장면을 적어 주세요.");
        java.util.Iterator<String> keys = args.keys();
        while (keys.hasNext()) if (!FIELDS.contains(keys.next())) throw new IllegalArgumentException("지원하지 않는 3D 촬영 옵션이에요.");
        boolean summer = SUMMER.equals(args.opt("scene"));
        if (!summer && !SCENE.equals(args.opt("scene"))) throw new IllegalArgumentException("지원하는 3D 장면이 아니에요.");
        if (!(args.opt("view") instanceof String view) || !(summer ? TIMELINE.equals(view) : VIEWS.contains(view)))
            throw new IllegalArgumentException(summer ? "여름 단편은 timeline 카메라를 사용해 주세요." : "촬영할 카메라를 확인해 주세요.");
        Object resolution = args.has("resolution") ? args.opt("resolution") : "1080p";
        if (!"720p".equals(resolution) && !"1080p".equals(resolution)) throw new IllegalArgumentException("화질은 720p 또는 1080p로 지정해 주세요.");
        if (args.has("captions") && (!summer || !(args.opt("captions") instanceof Boolean)))
            throw new IllegalArgumentException("captions는 여름 단편에서만 true 또는 false로 지정할 수 있어요.");
        boolean captions = summer && !Boolean.FALSE.equals(args.opt("captions"));
        Object renderer = args.has("renderer") ? args.opt("renderer") : PHONE;
        if (!PHONE.equals(renderer) && !COLAB.equals(renderer))
            throw new IllegalArgumentException("촬영 방식은 phone 또는 colab_notebook만 지원해요.");
        boolean colab = COLAB.equals(renderer);
        double duration = number(args, "seconds", summer ? 1 : 2, summer && colab ? SUMMER_SECONDS : MAX_SECONDS);
        double offset = args.has("offset") ? number(args, "offset", 0, MAX_TIMELINE_SECONDS) : 0;
        if (summer && duration + offset > SUMMER_SECONDS + 1e-9) throw new IllegalArgumentException("여름 단편의 촬영 구간은 0~50초 안에 있어야 해요.");
        if (duration + offset > MAX_TIMELINE_SECONDS + 1e-9) throw new IllegalArgumentException("쇼츠의 전체 시간은 180초 이내여야 해요.");
        double begin = -1, end = -1, still = -1;
        if (args.has("move_start") || args.has("move_end")) {
            if (!view.equals("sleeve") && !view.equals("links")) throw new IllegalArgumentException("전개 시각은 덮개와 연결봉 컷에서만 정할 수 있어요.");
            begin = number(args, "move_start", 0, duration);
            end = number(args, "move_end", 0, duration);
            if (end <= begin || end >= duration) throw new IllegalArgumentException("전개 시작과 끝이 컷 안에 차례로 있어야 해요.");
        }
        if (args.has("still_at")) {
            still = number(args, "still_at", 0, duration);
            if (still >= duration) throw new IllegalArgumentException("미리보기 시각은 컷 끝보다 앞이어야 해요.");
        }
        return new Shot(summer ? SUMMER : SCENE, view, duration, offset, begin, end, still, "720p".equals(resolution), captions, colab);
    }
}
