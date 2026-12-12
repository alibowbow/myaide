package dev.jun.gyeot.core;

import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.obj;
import static dev.jun.gyeot.core.Engine3dShot.*;

/** Android나 실제 Colab 연결 없이 두 촬영 경로의 입력과 시간축을 검증한다. */
public final class Engine3dShotRegression {
    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static JSONObject summer(double offset, double seconds) {
        return obj("scene", SUMMER, "view", TIMELINE, "offset", offset, "seconds", seconds);
    }

    private static JSONObject aircraft() {
        return obj("scene", SCENE, "view", "hook", "seconds", 3);
    }

    private static void reject(JSONObject args) {
        try { Engine3dShot.check(args); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("잘못된 촬영 설정이 허용됐습니다: " + args);
    }

    private static void phoneTimeline() throws Exception {
        double[][] parts = {{0,10}, {10,12}, {22,11.4}, {33.4,8.6}, {42,8}};
        int next = 0;
        long totalMs = 0;
        for (double[] part : parts) {
            Shot shot = Engine3dShot.check(summer(part[0], part[1]));
            require(shot.summer() && !shot.colabNotebook && !shot.still(), "기본 경로는 휴대폰 동영상이어야 합니다.");
            require(shot.width == 1080 && shot.height == 1920, "기본 해상도 오류");
            require(shot.captions && shot.cues().getBoolean("captions") && !shot.cues().getBoolean("draft"), "본편 자막 및 화질 오류");
            require(shot.revision().equals(SUMMER_REVISION) && shot.page().equals(SUMMER_PAGE), "단편 소스 선택 오류");
            require(shot.firstFrame == next, "구간 경계에 중복되거나 누락된 프레임이 있습니다.");
            for (int i = 0; i < shot.frames; i++) {
                double local = shot.time(i);
                require(local >= 0 && local < shot.seconds, "구간 밖의 프레임 시각입니다.");
                require(Math.abs(shot.offset + local - next / 30.0) < 1e-8, "전체 시간축 오류: " + next);
                require(shot.presentationUs(i) == i * 1_000_000L / 30, "MP4 시각 오류: " + i);
                next++;
            }
            totalMs += shot.durationMs();
        }
        require(next == 1500 && totalMs == 50000L, "전체 50초, 1,500프레임이 아닙니다.");
        Shot preview = Engine3dShot.check(summer(42, 8).put("renderer", PHONE).put("resolution", "720p")
                .put("still_at", 5.3).put("captions", false));
        require(preview.still() && preview.frames == 1 && preview.durationMs() == 0, "정지 화면 프레임 오류");
        require(preview.width == 720 && preview.height == 1280 && preview.cues().getBoolean("draft"), "경량 촬영 규격 오류");
        require(!preview.colabNotebook && !preview.captions && !preview.cues().getBoolean("captions"), "미리보기 경로 또는 자막 오류");
        require(Math.abs(preview.cues().getDouble("offset") + preview.time(0) - 47.3) < 1e-8, "미소 장면 미리보기 시각 오류");
    }

    private static void colabTimeline() throws Exception {
        Shot book = Engine3dShot.check(summer(0, 50).put("renderer", COLAB));
        require(book.colabNotebook && book.summer() && book.frames == 1500 && book.durationMs() == 50000L, "Colab 전체 단편 설정 오류");
        require(book.time(0) == 0 && Math.abs(book.time(1499) - 1499 / 30.0) < 1e-8, "Colab 시간축 오류");
        Shot still = Engine3dShot.check(summer(0, 50).put("renderer", COLAB).put("still_at", 45.8));
        require(still.colabNotebook && still.still() && still.frames == 1 && still.time(0) == 45.8, "Colab 정지 화면 오류");
        Shot partial = Engine3dShot.check(summer(33.4, 8.6).put("renderer", COLAB).put("resolution", "720p"));
        require(partial.firstFrame == 1002 && partial.frames == 258 && partial.width == 720, "Colab 부분 촬영 오류");
        require(partial.revision().equals(book.revision()) && partial.page().equals(book.page()), "단편 버전 불일치");
    }

    private static void legacyScene() throws Exception {
        Shot phone = Engine3dShot.check(aircraft());
        require(!phone.summer() && !phone.colabNotebook && !phone.captions, "기존 역추진 기본 설정 오류");
        require(phone.page().equals(PAGE) && phone.revision().equals(REVISION), "기존 역추진 소스 변경");
        require(phone.frames == 90 && phone.width == WIDTH && phone.height == HEIGHT, "기존 역추진 출력 규격 변경");
        Shot moving = Engine3dShot.check(aircraft().put("view", "sleeve").put("move_start", 0.4).put("move_end", 2.5));
        require(moving.cues().getDouble("moveStart") == 0.4 && moving.cues().getDouble("moveEnd") == 2.5, "전개 시각 손실");
        require(!moving.cues().has("captions") && !moving.cues().has("draft"), "단편 옵션이 다른 작품에 섞였습니다.");
    }

    private static void invalidInputs() throws Exception {
        reject(summer(0, 50));
        reject(summer(0, 15.1).put("renderer", PHONE));
        reject(summer(0, 50.1).put("renderer", COLAB));
        reject(summer(0.1, 50).put("renderer", COLAB));
        reject(summer(49.1, 1));
        reject(summer(-1, 3));
        reject(summer(0, 0.5));
        reject(summer(0, 3).put("still_at", 3));
        reject(summer(0, 3).put("renderer", "auto"));
        reject(summer(0, 3).put("renderer", JSONObject.NULL));
        reject(summer(0, 3).put("resolution", "4k"));
        reject(summer(0, 3).put("captions", "true"));
        reject(summer(0, 3).put("view", "hook"));
        reject(summer(0, 3).put("move_start", 0).put("move_end", 2));
        reject(aircraft().put("view", TIMELINE));
        reject(aircraft().put("seconds", 1));
        reject(aircraft().put("seconds", 16).put("renderer", COLAB));
        reject(aircraft().put("captions", false));
        for (String field : new String[]{"url", "repo", "revision", "script", "html", "entry", "upload", "runtime", "token"}) {
            reject(summer(0, 3).put("renderer", COLAB).put(field, "unsupported"));
        }
    }

    public static void main(String[] args) throws Exception {
        phoneTimeline();
        colabTimeline();
        legacyScene();
        invalidInputs();
        System.out.println("3D 촬영 설정 및 50초 시간축 검사 통과. 실제 기기·브라우저 렌더링은 별도입니다.");
    }
}
