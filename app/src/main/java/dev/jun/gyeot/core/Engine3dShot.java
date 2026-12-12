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
    public static final int WIDTH = 1080, HEIGHT = 1920, FPS = 30;
    public static final int MAX_SECONDS = 15, MAX_TIMELINE_SECONDS = 180;
    public static final List<String> VIEWS = List.of("hook", "fan", "split", "core", "bypass", "normal",
            "sleeve", "cascade", "links", "doors", "turn", "exhaust", "reverse", "force", "finish");
    private static final Set<String> FIELDS = Set.of("scene", "view", "seconds", "offset", "move_start", "move_end", "still_at");

    public static JSONObject declaration() {
        return obj("name", TOOL,
            "description", "들퍼레에서 지정된 engine3d 장면 한 컷을 그립니다. 현재는 여객기 역추진 고정 격자 방식만 지원합니다. still_at이 있으면 확인용 정지 화면 한 장, 없으면 무음 세로 영상입니다. 완성된 음성·음악·자막은 edit_video에서 합칩니다.",
            "parameters", obj("type", "object", "additionalProperties", false,
                "required", arr("scene", "view", "seconds"), "properties", obj(
                    "scene", obj("type", "string", "enum", arr(SCENE)),
                    "view", obj("type", "string", "enum", new JSONArray(VIEWS), "description", "hook 외관 전개, fan 팬, split 공기 분기, core 코어, bypass 바이패스, normal 정상 추력, sleeve 덮개, cascade 격자, links 연결봉 재생, doors 차단판, turn 유선 전환, exhaust 코어 배기, reverse 역추진, force 반작용, finish 마무리"),
                    "seconds", obj("type", "number", "minimum", 2, "maximum", MAX_SECONDS, "description", "해당 컷의 전체 길이(초). 내레이션이 정렬된 경우 실제 컷 경계를 사용합니다."),
                    "offset", obj("type", "number", "minimum", 0, "maximum", MAX_TIMELINE_SECONDS, "description", "전체 영상에서 이 컷이 시작하는 초. 팬 회전과 유선의 시계를 이어 줍니다."),
                    "move_start", obj("type", "number", "minimum", 0, "maximum", MAX_SECONDS, "description", "덮개 전개 시작 시각. sleeve, links 컷 내부의 상대 초이며 move_end와 함께 씁니다."),
                    "move_end", obj("type", "number", "minimum", 0, "maximum", MAX_SECONDS, "description", "덮개 전개 종료 시각. 컷 길이보다 작아야 합니다."),
                    "still_at", obj("type", "number", "minimum", 0, "maximum", MAX_SECONDS, "description", "선택 사항. 이 컷의 해당 시각에 정지 화면 한 장만 그립니다. 영상에는 넣지 않습니다."))));
    }

    public static String instructions() {
        return "\n전용 3D 촬영 도구 " + TOOL + ": 여객기 역추진 장면만 지원하며 임의 코드나 다른 저장소를 실행하지 않습니다. "
            + "긴 촬영 전에는 still_at으로 대표 장면 한 장을 확인하고, 실제 발화 정렬이 있으면 그 시각을 우선합니다. "
            + "각 영상 컷에는 전체 시작 시각 offset을 넣습니다. 결과의 id를 edit_video 장면 source에 씁니다. "
            + "성공한 컷은 다시 만들지 말고 중단 전 파일이 있으면 재사용합니다. 무음 컷과 편집·청취 검수를 마친 최종 영상을 구분합니다.";
    }

    /** 검사를 통과한 한 컷. 입력 JSON을 보관하거나 실행할 코드에 직접 섞지 않는다. */
    public static final class Shot {
        public final String view;
        public final double seconds, offset, moveStart, moveEnd, stillAt;
        public final int firstFrame, frames;
        private Shot(String view, double seconds, double offset, double moveStart, double moveEnd, double stillAt) {
            this.view = view; this.seconds = seconds; this.offset = offset;
            this.moveStart = moveStart; this.moveEnd = moveEnd; this.stillAt = stillAt;
            // 각 컷의 길이만 반올림하면 여러 컷 뒤 자막과 영상이 밀린다. 공통 경계를 한 번씩 양자화한다.
            firstFrame = (int) Math.round(offset * FPS);
            frames = stillAt >= 0 ? 1 : (int) Math.round((offset + seconds) * FPS) - firstFrame;
        }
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
        if (!SCENE.equals(args.opt("scene"))) throw new IllegalArgumentException("지원하는 3D 장면이 아니에요.");
        if (!(args.opt("view") instanceof String view) || !VIEWS.contains(view)) throw new IllegalArgumentException("촬영할 카메라를 확인해 주세요.");
        double duration = number(args, "seconds", 2, MAX_SECONDS);
        double offset = args.has("offset") ? number(args, "offset", 0, MAX_TIMELINE_SECONDS) : 0;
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
        return new Shot(view, duration, offset, begin, end, still);
    }
}
