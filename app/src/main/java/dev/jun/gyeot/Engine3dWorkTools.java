package dev.jun.gyeot;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;
import dev.jun.gyeot.core.Engine3dShot;
import dev.jun.gyeot.core.GitHubFunctions;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 작업창의 전용 3D 촬영 도구. 모델은 장면 이름과 촬영 시각만 정한다.
 * 고정 커밋의 소스 읽기 → 격리된 장면 준비 → 시간별 프레임 → 인코딩 → 검증된 저장 순서다.
 * 이전 촬영의 소스 묶음은 같은 작업 실행 안에서만 재사용한다. 계정 간 파일 캐시를 공유하지 않는다.
 */
final class Engine3dWorkTools extends WorkTools {
    private static final String ADDONS = "story/core/lib/three-0.170.0-addons/";
    private static final String ENGINE = "story/engine3d/";
    private static final String VISUAL = "story/shorts/viz/";
    private static final long MAX_BUNDLE_BYTES = 16L * 1024 * 1024;

    /** 고정된 장면의 의존 파일만 읽는다. 모델 인수로 파일을 추가하거나 경로를 바꿀 수 없다. */
    private static final List<String> COMMON_SOURCES = List.of(
        ENGINE + "engine.js",
        ENGINE + "shots.js",
        ENGINE + "shape.js",
        ENGINE + "world.js",
        ENGINE + "ocean.js",
        VISUAL + "studio3d.js",
        VISUAL + "model3d.js",
        "story/core/lib/three-0.170.0.module.min.js",
        ADDONS + "utils/BufferGeometryUtils.js",
        ADDONS + "loaders/GLTFLoader.js",
        ADDONS + "loaders/RGBELoader.js",
        ADDONS + "math/SimplexNoise.js",
        ADDONS + "postprocessing/Pass.js",
        ADDONS + "postprocessing/EffectComposer.js",
        ADDONS + "postprocessing/MaskPass.js",
        ADDONS + "postprocessing/RenderPass.js",
        ADDONS + "postprocessing/ShaderPass.js",
        ADDONS + "postprocessing/UnrealBloomPass.js",
        ADDONS + "postprocessing/OutputPass.js",
        ADDONS + "postprocessing/GTAOPass.js",
        ADDONS + "postprocessing/BokehPass.js",
        ADDONS + "shaders/BokehShader.js",
        ADDONS + "shaders/CopyShader.js",
        ADDONS + "shaders/GTAOShader.js",
        ADDONS + "shaders/LuminosityHighPassShader.js",
        ADDONS + "shaders/OutputShader.js",
        ADDONS + "shaders/PoissonDenoiseShader.js"
    );

    private static List<String> withCommon(String... files) {
        List<String> paths = new ArrayList<>();
        Collections.addAll(paths, files);
        paths.addAll(COMMON_SOURCES);
        return Collections.unmodifiableList(paths);
    }

    static final List<String> SOURCES = withCommon(
        Engine3dShot.PAGE,
        Engine3dShot.VIZ + "turbofan.js",
        Engine3dShot.VIZ + "reverser.js",
        Engine3dShot.VIZ + "airflow.js"
    );
    static final List<String> SUMMER_SOURCES = withCommon(
        Engine3dShot.SUMMER_PAGE,
        Engine3dShot.SUMMER_DIR + "episode.js",
        Engine3dShot.SUMMER_DIR + "character.js",
        Engine3dShot.SUMMER_DIR + "facial.js",
        Engine3dShot.SUMMER_DIR + "street.js"
    );

    // PC용 Node.js 렌더러 대신 앱 안의 고정 진입점으로 작품 모듈을 연다.
    // 사용자 입력이나 외부 URL, GitHub 인증 정보는 이 문서에 넣지 않는다.
    private static final String SUMMER_ENTRY = """
        <!doctype html><html lang="ko"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <link rel="icon" href="data:,">
        <style>html,body{margin:0;overflow:hidden;background:#162022}canvas{position:absolute;inset:0;display:block}</style>
        <script type="importmap">
        {"imports":{"three":"/story/core/lib/three-0.170.0.module.min.js","three/addons/":"/story/core/lib/three-0.170.0-addons/"}}
        </script></head><body>
        <script type="module" src="./episode.js"></script>
        </body></html>
        """;

    private final Context app;
    private final GitHubRunner github;
    private final Runnable guard;
    private final Consumer<String> stage;
    private final Consumer<JSONObject> saved;
    private Map<String, byte[]> bundle;

    private Engine3dWorkTools(Context context, GitHubRunner github, Runnable guard,
            Consumer<String> stage, Consumer<JSONObject> saved) {
        this.app = context.getApplicationContext();
        this.github = github;
        this.guard = guard;
        this.stage = stage;
        this.saved = saved;
    }

    /** 일반 작업 중이고 선택한 저장소와 GitHub 읽기 연결이 모두 맞아야 한다. */
    static Engine3dWorkTools offered(Context context, GitHubRunner github, boolean allowed,
            Runnable guard, Consumer<String> stage, Consumer<JSONObject> saved) {
        if (!allowed || github == null || !github.offersEngine3d()) return null;
        return new Engine3dWorkTools(context, github, guard, stage, saved);
    }

    @Override JSONArray declarations() { return new JSONArray().put(Engine3dShot.declaration()); }
    @Override String instructions() { return Engine3dShot.instructions(); }
    @Override String setup() {
        return "engine3d phone-first " + Engine3dShot.REVISION + ";summer " + Engine3dShot.SUMMER_REVISION + ";";
    }

    private void check() {
        guard.run();
        if (Thread.currentThread().isInterrupted() || !github.offersEngine3d())
            throw new CancellationException("3D 촬영이 중지됐거나 저장소 연결이 바뀌었어요.");
    }

    /** 한 컷마다 같은 모듈을 다시 내려받지 않는다. 준비가 끝난 묶음만 보관한다. */
    private Map<String, byte[]> sources(Engine3dShot.Shot shot) throws Exception {
        check();
        // 같은 작품의 여러 컷에서만 재사용하고, 작품 변경 시 이전 묶음을 해제한다.
        if (bundle != null && bundle.containsKey(shot.page())) return bundle;
        bundle = null;
        boolean summer = shot.summer();
        List<String> paths = summer ? SUMMER_SOURCES : SOURCES;
        Map<String, byte[]> loaded = new LinkedHashMap<>();
        long total = 0;
        for (String path : paths) {
            check();
            if (!Engine3dPage.allowedPath(path, summer) || loaded.containsKey(path))
                throw new IOException("3D 장면의 모듈 목록이 올바르지 않아요.");
            stage.accept((summer ? "〈나도 방금 왔어〉" : "3D 장면") + " 준비 중 · " + (loaded.size() + 1) + "/" + paths.size());
            byte[] bytes;
            try {
                bytes = summer && Engine3dShot.SUMMER_PAGE.equals(path)
                        ? SUMMER_ENTRY.getBytes(StandardCharsets.UTF_8)
                        : github.engine3dSource(path, summer);
            }
            catch (CancellationException stopped) { throw stopped; }
            catch (Exception failed) {
                check();
                throw new IOException("engine 저장소에서 3D 모듈을 읽지 못했어요: " + path, failed);
            }
            check();
            if (bytes == null || bytes.length == 0 || bytes.length > 4 * 1024 * 1024)
                throw new IOException("3D 모듈의 파일 크기를 확인하지 못했어요: " + path);
            total += bytes.length;
            if (total > MAX_BUNDLE_BYTES) throw new IOException("3D 장면의 모듈 용량이 제한을 넘었어요.");
            loaded.put(path, bytes);
        }
        if (loaded.size() != paths.size() || !loaded.containsKey(shot.page()))
            throw new IOException("3D 촬영에 필요한 파일이 부족해요.");
        check();
        bundle = Collections.unmodifiableMap(loaded);
        return bundle;
    }

    @Override synchronized JSONObject run(String name, Object arguments) {
        if (!Engine3dShot.TOOL.equals(name)) return GitHubFunctions.failure("허용하지 않은 촬영 도구예요.");
        if (Looper.myLooper() == Looper.getMainLooper()) return GitHubFunctions.failure("3D 촬영은 작업 스레드에서만 실행할 수 있어요.");
        check();
        Engine3dShot.Shot shot;
        try {
            JSONObject args = arguments instanceof JSONObject object ? object : new JSONObject(String.valueOf(arguments));
            shot = Engine3dShot.check(args);
        } catch (IllegalArgumentException bad) {
            return GitHubFunctions.failure(bad.getMessage() == null ? "3D 촬영 설정을 확인해 주세요." : bad.getMessage());
        } catch (Exception invalid) { return GitHubFunctions.failure("3D 촬영 인수를 읽지 못했어요."); }
        try {
            if (shot.colabNotebook) {
                check();
                if (!ManagedSharedStorage.isTree(SharedOutputFolder.selectedTree(app)))
                    throw new IOException("Colab 노트북은 들퍼레 내장 공유 폴더를 선택한 뒤 준비해 주세요.");
                stage.accept("Colab 보조 작업 · 고정된 3D 작품 소스 확인 중");
                Map<String, byte[]> modules = sources(shot);
                check();
                stage.accept("Colab 보조 작업 · 휴대폰에 노트북 저장 및 검증 중");
                JSONObject prepared = Engine3dColab.prepare(app, shot, modules, this::check);
                check();
                stage.accept("Colab 노트북 준비 완료 · 업로드 및 런타임 연결 전");
                return prepared;
            }
            // 휴대폰 촬영 실패 시에도 외부 전송이나 유료 런타임 실행을 자동으로 시작하지 않는다.
            return render(shot);
        }
        catch (CancellationException stopped) { throw stopped; }
        catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new CancellationException("3D 촬영을 멈췄어요.");
        } catch (Exception failed) {
            check();
            String reason = failed instanceof IOException || failed instanceof IllegalStateException
                    ? failed.getMessage() : (shot.colabNotebook
                            ? "작품 소스와 들퍼레 폴더의 저장 권한을 확인해 주세요."
                            : "휴대폰 그래픽 장치와 영상 인코더의 호환성을 확인해 주세요.");
            if (reason == null || reason.isBlank()) reason = "장면 준비 또는 파일 저장에 실패했어요.";
            if (reason.length() > 400) reason = reason.substring(0, 400);
            return GitHubFunctions.failure((shot.colabNotebook
                    ? "Colab 노트북을 준비하지 못했어요. " : "휴대폰 3D 촬영을 완료하지 못했어요. ") + reason);
        }
    }

    private JSONObject render(Engine3dShot.Shot shot) throws Exception {
        check();
        if (shot.colabNotebook || shot.seconds > Engine3dShot.MAX_SECONDS)
            throw new IllegalArgumentException("휴대폰 촬영은 한 번에 15초 이내의 구간만 지원해요.");
        // 긴 촬영 뒤 저장 위치가 없다는 것을 알게 되지 않도록 먼저 확인한다.
        Uri tree = SharedOutputFolder.selectedTree(app);
        Map<String, byte[]> modules = sources(shot);
        check();
        String resolution = shot.width == 720 ? "720p" : "1080p";
        String subject = shot.summer() ? "〈나도 방금 왔어〉" : "역추진";
        stage.accept("휴대폰 3D · " + subject + " · " + resolution + " 조명과 재질 준비 중");
        File output = null;
        try {
            try (Engine3dPage page = Engine3dPage.open(app, shot, modules, this::check)) {
                check();
                output = Engine3dEncoder.render(app, shot, page, this::check, percent -> {
                    check();
                    stage.accept(shot.still() ? "휴대폰 3D 미리보기 · " + resolution
                            : "휴대폰 3D · " + subject + " · " + resolution + " · " + Math.min(99, percent) + "%");
                });
            }
            check();
            if (output == null || !output.isFile() || output.length() <= 0)
                throw new IOException("3D 촬영 결과가 없어요.");
            if (!tree.equals(SharedOutputFolder.selectedTree(app)))
                throw new IOException("촬영 중 저장 위치가 바뀌어 다른 폴더에 저장하지 않았어요.");
            stage.accept(shot.still() ? "3D 미리보기 저장과 확인 중" : "3D 영상 저장과 확인 중");
            String unique = UUID.randomUUID().toString();
            String fileName = "engine3d-" + (shot.summer() ? "summer-romance-01" : shot.view)
                    + "-" + resolution + "-" + shot.firstFrame + "-" + unique.substring(0, 12)
                    + (shot.still() ? ".png" : ".mp4");
            String mime = shot.still() ? "image/png" : "video/mp4";
            long size = output.length();
            Uri uri;
            try (FileInputStream input = new FileInputStream(output)) {
                uri = SharedMediaOutput.save(app, "tool-engine3d-" + unique,
                        shot.still() ? "이미지" : "영상", fileName, mime, input, this::check);
            }
            if (uri == null) throw new IOException("저장한 3D 파일의 문서 주소가 없어요.");
            SharedOutputFolder.requireContentAccess(app, uri);
            String address = uri.toString();
            JSONObject file = obj("name", fileName, "uri", address, "size", size);
            if (!shot.still()) put(file, "durationMs", shot.durationMs());
            // 같은 실행의 edit_video가 즉시 쓸 수 있게 하고, 기존 작업의 파일 목록에 연결한다.
            saved.accept(file);
            check();
            JSONObject result = obj("ok", true, "id", address, "uri", address, "name", fileName,
                    "kind", shot.still() ? "image" : "video", "mime", mime, "size", size,
                    "scene", shot.scene, "view", shot.view, "source_revision", shot.revision(),
                    "renderer", "phone", "resolution", resolution,
                    "width", shot.width, "height", shot.height,
                    "frames", shot.frames, "first_frame", shot.firstFrame, "audio", false, "offset", shot.offset);
            if (shot.summer()) put(result, "dialogue_captions", shot.captions);
            if (shot.still()) {
                put(result, "still_at", shot.stillAt);
                put(result, "note", "장면 확인용 정지 화면이에요. 본편 영상 렌더링이나 화질 검수를 마친 것은 아니에요.");
            } else {
                put(result, "fps", Engine3dShot.FPS);
                put(result, "seconds", shot.frames / (double) Engine3dShot.FPS);
                put(result, "durationMs", shot.durationMs());
                put(result, "note", "휴대폰에서 프레임 수와 시각을 확인한 무음 3D 컷이에요. edit_video의 scenes[].source에 id를 그대로 사용하세요. "
                        + (shot.captions ? "한국어 대사 자막을 이미 합성했으니 중복으로 넣지 마세요. " : "")
                        + "음성·배경음악과 화면·청취 검수는 별도예요.");
            }
            return result;
        } finally {
            if (output != null && output.exists() && !output.delete()) output.deleteOnExit();
        }
    }
}
