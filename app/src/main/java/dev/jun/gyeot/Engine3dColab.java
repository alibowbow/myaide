package dev.jun.gyeot;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import dev.jun.gyeot.core.Engine3dShot;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * 휴대폰 촬영을 대신할 수 있는 Google Colab 노트북을 만든다.
 * 이 클래스는 파일 준비만 수행한다. 브라우저 전송, 런타임 연결, 크레딧 사용은 하지 않는다.
 * 앱이 이미 검증한 작품별 고정 모듈만 담고 GitHub 인증 정보와 기기 파일은 담지 않는다.
 */
final class Engine3dColab {
    private Engine3dColab() {}
    static final String URL = "https://colab.research.google.com/";
    private static final String DIRECTORY = "Colab";
    private static final int MAX_SOURCE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_NOTEBOOK_BYTES = 24 * 1024 * 1024;

    private static String hash(byte[] data) throws Exception {
        return FileExplorerRepository.hex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static byte[] pack(Engine3dShot.Shot shot, Map<String, byte[]> modules, Runnable guard) throws Exception {
        List<String> expected = shot.summer() ? Engine3dWorkTools.SUMMER_SOURCES : Engine3dWorkTools.SOURCES;
        if (modules == null || modules.size() != expected.size() || !modules.containsKey(shot.page()))
            throw new IOException("Colab에 준비할 장면 파일이 부족해요.");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        long total = 0;
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String path : expected) {
                guard.run();
                byte[] source = modules.get(path);
                if (!Engine3dPage.allowedPath(path, shot.summer()) || source == null || source.length == 0
                        || source.length > 4 * 1024 * 1024 || (total += source.length) > MAX_SOURCE_BYTES)
                    throw new IOException("Colab 장면 묶음의 파일 목록이나 크기가 올바르지 않아요.");
                ZipEntry entry = new ZipEntry(path);
                entry.setTime(0L);
                zip.putNextEntry(entry);
                zip.write(source);
                zip.closeEntry();
            }
        }
        guard.run();
        return bytes.toByteArray();
    }

    private static JSONObject cell(String kind, String text) {
        JSONArray source = new JSONArray();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) source.put(lines[i] + (i + 1 < lines.length ? "\n" : ""));
        JSONObject result = obj("cell_type", kind, "metadata", obj(), "source", source);
        if ("code".equals(kind)) {
            put(result, "execution_count", JSONObject.NULL);
            put(result, "outputs", new JSONArray());
        }
        return result;
    }

    /** 소스 묶음은 노트북에 내장한다. 비공개 저장소 복제나 토큰 입력이 필요하지 않다. */
    static byte[] notebook(Engine3dShot.Shot shot, Map<String, byte[]> modules, Runnable guard) throws Exception {
        byte[] archive = pack(shot, modules, guard);
        JSONObject config = obj("scene", shot.scene, "entry", shot.page(), "revision", shot.revision(),
                "width", shot.width, "height", shot.height, "fps", Engine3dShot.FPS,
                "frames", shot.frames, "first", shot.firstFrame, "offset", shot.offset,
                "duration", shot.seconds, "still", shot.stillAt, "summer", shot.summer(),
                "parameters", shot.cues(), "sha256", hash(archive));
        String config64 = Base64.getEncoder().encodeToString(config.toString().getBytes(StandardCharsets.UTF_8));
        String data64 = Base64.getMimeEncoder(120, new byte[]{10}).encodeToString(archive);
        String title = shot.summer() ? "〈나도 방금 왔어〉" : "여객기 역추진";
        JSONArray cells = new JSONArray();
        cells.put(cell("markdown", "# 들퍼레 3D · " + title + "\n\n"
                + "**휴대폰 우선 / Google Colab 보조 렌더링**\n\n"
                + "- 규격: " + shot.width + "×" + shot.height + " · " + Engine3dShot.FPS + "fps\n"
                + "- 촬영 시작: " + shot.offset + "초 · " + (shot.still() ? "정지 화면 1장" : shot.frames + "프레임") + "\n"
                + "- 작품 소스: `" + shot.revision() + "`\n\n"
                + "이 노트북에는 작품과 필요한 엔진 소스가 들어 있습니다. 공개 공유하지 마세요. GitHub 토큰이나 드라이브 연결은 필요하지 않습니다.\n\n"
                + "런타임에 연결하기 전에 Google Colab에서 실제 적용 가능한 컴퓨팅 단위와 소모율을 확인하세요. 달러 표시 혜택과 컴퓨팅 단위는 동일하다고 가정하지 않습니다. 자동 결제와 추가 구매는 하지 않습니다.\n\n"
                + "먼저 환경 준비와 화면 진단을 실행하고, 장면을 확인한 뒤 마지막 셀을 실행하세요. GPU 런타임이어도 Chromium의 WebGL 가속이 보장되지는 않습니다. 작업이 끝나면 런타임을 연결 해제하세요."));
        cells.put(cell("code", ENVIRONMENT));
        cells.put(cell("markdown", "## 1. 작품 준비\n앱에서 선택한 고정 버전의 모듈만 메모리에서 제공합니다. 다른 저장소나 드라이브 파일을 읽지 않습니다."));
        cells.put(cell("code", "CONFIG64 = '" + config64 + "'\nBUNDLE64 = '''\n" + data64 + "\n'''\n" + PREPARE));
        cells.put(cell("code", RENDERER));
        cells.put(cell("markdown", "## 2. 대표 프레임과 그래픽 장치 확인\n이 단계는 전체 영상을 렌더링하지 않습니다. 소프트웨어 렌더러라면 GPU 사용량과 예상 시간을 다시 확인하세요."));
        cells.put(cell("code", PREVIEW));
        cells.put(cell("markdown", "## 3. 선택한 구간 출력\n현재 런타임의 사용량과 대표 화면을 확인한 뒤 실행하세요. 출력한 무음 영상에는 음성·음악이 포함되지 않습니다. 중단된 작업을 자동으로 반복하지 않습니다."));
        cells.put(cell("code", EXPORT));
        JSONObject book = obj("nbformat", 4, "nbformat_minor", 0,
                "metadata", obj("kernelspec", obj("name", "python3", "display_name", "Python 3"),
                        "language_info", obj("name", "python"), "colab", obj("name", "들퍼레 3D · " + title)),
                "cells", cells);
        guard.run();
        byte[] content = book.toString().getBytes(StandardCharsets.UTF_8);
        if (content.length > MAX_NOTEBOOK_BYTES) throw new IOException("Colab 노트북의 크기 제한을 넘었어요.");
        return content;
    }

    /** 새 파일만 만들고 다시 읽어 SHA-256을 대조한다. 업로드 권한을 등록하거나 브라우저 확인을 우회하지 않는다. */
    static JSONObject prepare(Context context, Engine3dShot.Shot shot, Map<String, byte[]> modules, Runnable guard) throws Exception {
        guard.run();
        Uri tree = SharedOutputFolder.selectedTree(context);
        if (!ManagedSharedStorage.isTree(tree)) throw new IOException("Colab 노트북은 들퍼레 내장 공유 폴더를 선택한 뒤 준비해 주세요.");
        byte[] content = notebook(shot, modules, guard);
        String sha = hash(content);
        String name = "engine3d-" + (shot.summer() ? "summer-romance-01" : "reverser") + "-"
                + shot.width + "p-" + shot.firstFrame + "-" + UUID.randomUUID().toString().substring(0, 12) + ".ipynb";
        String relative = DIRECTORY + "/" + name;
        String dir = ManagedSharedStorage.ROOT_NAME + "/" + DIRECTORY;
        String path = ManagedSharedStorage.ROOT_NAME + "/" + relative;
        guard.run();
        try (ManagedSharedStorage.Access access = ManagedSharedStorage.access(context);
             ManagedSharedStorage.Node folder = access.directory(dir, true)) {
            folder.check();
            if (!tree.equals(SharedOutputFolder.selectedTree(context))) throw new IOException("노트북을 준비하는 동안 저장 위치가 바뀌었어요.");
            try (ManagedSharedStorage.Created output = access.create(path)) {
                try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(
                        ParcelFileDescriptor.dup(output.fd.getFileDescriptor()))) {
                    for (int i = 0; i < content.length; i += 65536) {
                        guard.run(); output.check();
                        out.write(content, i, Math.min(65536, content.length - i));
                    }
                    out.flush();
                }
                output.sync();
                try (ManagedSharedStorage.Node file = access.node(path, false)) {
                    file.requireFile();
                    if (file.stat().st_size != content.length) throw new IOException("저장한 Colab 노트북의 크기가 달라요.");
                    MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    try (FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(
                            ParcelFileDescriptor.dup(file.last().getFileDescriptor()))) {
                        byte[] buffer = new byte[65536];
                        for (int n; (n = in.read(buffer)) >= 0;) {
                            guard.run();
                            if (n > 0) digest.update(buffer, 0, n);
                        }
                    }
                    file.check(); output.check();
                    if (!sha.equals(FileExplorerRepository.hex(digest.digest()))) throw new IOException("저장한 Colab 노트북의 내용 검증에 실패했어요.");
                }
            }
        }
        guard.run();
        Uri uri = ManagedSharedStorage.document(relative);
        ManagedSharedStorage.guardUri(context, uri);
        String request = "Google Colab의 현재 로그인 계정에서 적용되는 컴퓨팅 단위와 소모율을 확인하세요. 달러 혜택을 임의 환산하지 마세요. "
                + "사용자가 이 파일의 외부 업로드와 해당 런타임 사용을 승인한 경우에만 들퍼레/" + relative
                + " 파일 하나를 첨부하여 노트북을 여세요. 기존 노트북을 덮어쓰거나 공유하지 마세요. "
                + "추가 결제·자동 충전·계정 변경·드라이브 연결·토큰 입력은 하지 마세요. 혜택 적용이나 잔액이 불확실하면 중지하세요. "
                + "환경 준비와 대표 프레임을 먼저 확인하고 실제 WebGL 장치가 소프트웨어인지 보고하세요. "
                + "사용자가 승인한 범위에서만 출력 셀을 실행해 파일 하나를 다운로드하세요. 실행 여부가 불분명하면 반복하지 마세요. "
                + "해당 작업으로 새로 연결한 런타임만 다운로드 확인 후 연결 해제하세요. 다른 작업의 런타임은 건드리지 마세요.";
        return obj("ok", true, "kind", "colab_notebook", "renderer", "colab", "status", "prepared",
                "name", name, "relative_path", relative, "uri", uri.toString(), "size", content.length,
                "sha256", sha, "scene", shot.scene, "source_revision", shot.revision(),
                "frames", shot.frames, "width", shot.width, "height", shot.height,
                "uploaded", false, "runtime_started", false, "rendered", false,
                "browser_task", obj("url", URL, "request", request, "expected_downloads", 1, "skip_optional_transfer", false),
                "note", "휴대폰에 Colab용 노트북만 준비했어요. 아직 업로드·런타임 연결·렌더링을 하지 않았어요. 사용자 승인과 브라우저 안전 확인 후 진행하세요. 노트북 자체는 완성 영상이 아니에요.");
    }

    private static final String ENVIRONMENT = """
        import sys, subprocess, shutil
        subprocess.run([sys.executable, '-m', 'pip', 'install', '-q', 'playwright==1.56.0'], check=True)
        subprocess.run([sys.executable, '-m', 'playwright', 'install', 'chromium'], check=True)
        subprocess.run(['apt-get', 'update', '-qq'], check=True)
        subprocess.run(['apt-get', 'install', '-y', '-qq', 'ffmpeg', 'fonts-noto-cjk'], check=True)
        if not shutil.which('ffmpeg') or not shutil.which('ffprobe'):
            raise RuntimeError('영상 출력 도구를 준비하지 못했습니다.')
        print('렌더링 환경 준비 완료. GPU 런타임과 실제 WebGL 장치는 별도로 확인합니다.')
        """;

    private static final String PREPARE = """
        import base64, io, hashlib, zipfile, json, asyncio, tempfile, pathlib
        from urllib.parse import urlsplit, urlencode
        from playwright.async_api import async_playwright
        from IPython.display import display, Image
        cfg = json.loads(base64.b64decode(CONFIG64))
        blob = base64.b64decode(BUNDLE64)
        if hashlib.sha256(blob).hexdigest() != cfg['sha256']:
            raise ValueError('작품 묶음이 손상됐습니다.')
        with zipfile.ZipFile(io.BytesIO(blob)) as z:
            listing = z.infolist()
            if len(listing) > 96 or sum(x.file_size for x in listing) > 16*1024*1024:
                raise ValueError('작품 모듈 크기 초과')
            if len(set(z.namelist())) != len(listing):
                raise ValueError('중복된 작품 모듈')
            sources = {}
            for item in listing:
                path = item.filename
                if path.startswith('/') or '..' in path or chr(92) in path or item.file_size > 4*1024*1024:
                    raise ValueError('안전하지 않은 모듈 경로')
                sources['/' + path] = z.read(item)
        del blob, BUNDLE64
        if '/' + cfg['entry'] not in sources:
            raise ValueError('작품 진입점 누락')
        W, H, FPS, N = cfg['width'], cfg['height'], cfg['fps'], cfg['frames']
        if (W,H) not in [(720,1280),(1080,1920)] or FPS != 30 or not 1 <= N <= 1500:
            raise ValueError('지원하지 않는 촬영 규격')
        params = urlencode({'w':W, 'h':H, 'dur':cfg['duration'], 'p':json.dumps(cfg['parameters'], separators=(',',':'))})
        entry = 'https://engine3d.invalid/' + cfg['entry'] + '?' + params
        print('작품:', cfg['scene'], '해상도:', W, H, '프레임:', N, '소스:', cfg['revision'][:12])
        """;

    private static final String RENDERER = """
        import contextlib, time
        async def serve(route):
            req = route.request
            url = urlsplit(req.url)
            if req.method != 'GET' or url.scheme != 'https' or url.netloc != 'engine3d.invalid':
                return await route.abort()
            if url.path == '/favicon.ico':
                return await route.fulfill(status=204,body='')
            if url.path not in sources:
                return await route.abort()
            doc = url.path == '/' + cfg['entry']
            if (doc and req.url != entry) or (not doc and url.query):
                return await route.abort()
            headers = {'Cache-Control':'no-store', 'X-Content-Type-Options':'nosniff', 'Referrer-Policy':'no-referrer'}
            if doc:
                headers['Content-Security-Policy'] = "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; connect-src 'none'; worker-src 'none'; object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'"
            await route.fulfill(status=200, body=sources[url.path], headers=headers,
                content_type='text/html; charset=utf-8' if doc else 'text/javascript; charset=utf-8')

        @contextlib.asynccontextmanager
        async def open_scene():
            async with async_playwright() as pw:
                browser = await pw.chromium.launch(headless=True, args=['--enable-webgl','--enable-gpu','--ignore-gpu-blocklist'])
                try:
                    ctx = await browser.new_context(viewport={'width':W,'height':H}, device_scale_factor=1, service_workers='block')
                    await ctx.route('**/*', serve)
                    page = await ctx.new_page()
                    errors = []
                    page.on('pageerror', lambda e: errors.append(str(e)[:250]))
                    page.on('console', lambda m: errors.append(m.text[:250]) if m.type == 'error' else None)
                    await page.goto(entry, wait_until='load', timeout=120000)
                    try:
                        await page.wait_for_function("window.READY === true && typeof window.renderAt === 'function'", timeout=180000)
                    except Exception as exc:
                        raise RuntimeError('장면을 준비하지 못했습니다: ' + str(errors[:3])) from exc
                    if errors:
                        raise RuntimeError('장면 초기화 오류: ' + str(errors[:3]))
                    device = await page.evaluate('''([w,h,summer]) => {
                        const layers = document.querySelectorAll('body > canvas');
                        const scene = summer ? layers[0] : document.querySelector('canvas:not(#leaders)');
                        const labels = summer ? layers[layers.length-1] : document.getElementById('leaders');
                        if (!scene || !labels || scene === labels || scene.width !== w || scene.height !== h || labels.width !== w || labels.height !== h) throw Error('합성 레이어 크기 오류');
                        const gl = scene.getContext('webgl2');
                        if (!gl || gl.isContextLost() || !gl.getContextAttributes().preserveDrawingBuffer || !labels.getContext('2d')) throw Error('WebGL 2 또는 자막 레이어를 확인할 수 없음');
                        const ext = gl.getExtension('WEBGL_debug_renderer_info');
                        const output = document.createElement('canvas'); output.width=w; output.height=h;
                        const c = output.getContext('2d',{alpha:false});
                        const probe = document.createElement('canvas'); probe.width=18; probe.height=32;
                        const p = probe.getContext('2d',{willReadFrequently:true});
                        window.captureFrame = t => {
                            window.renderAt(t);
                            if (gl.isContextLost() || gl.getError() !== gl.NO_ERROR) throw Error('WebGL 프레임 오류');
                            p.drawImage(scene,0,0,18,32);
                            const pixels=p.getImageData(0,0,18,32).data;
                            let lo=765, hi=0;
                            for(let i=0;i<pixels.length;i+=4){const v=pixels[i]+pixels[i+1]+pixels[i+2];lo=Math.min(lo,v);hi=Math.max(hi,v);}
                            if(hi-lo<8) throw Error('장면이 비어 있습니다.');
                            c.drawImage(scene,0,0); c.drawImage(labels,0,0);
                            return output.toDataURL('image/png').split(',')[1];
                        };
                        return ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : gl.getParameter(gl.RENDERER);
                    }''', [W,H,cfg['summer']])
                    yield page, device, errors
                finally:
                    await browser.close()

        def frame_time(i):
            if cfg['still'] >= 0:
                return cfg['still']
            return max(0, min(cfg['duration'] - 0.000001, (cfg['first'] + i)/FPS - cfg['offset']))

        async def capture(page, t, errors):
            data = await asyncio.wait_for(page.evaluate('t => window.captureFrame(t)',t),timeout=90)
            if errors:
                raise RuntimeError('렌더링 오류: ' + str(errors[:3]))
            if not data or len(data) > 16*1024*1024:
                raise RuntimeError('프레임 데이터 크기 오류')
            raw = base64.b64decode(data,validate=True)
            if raw[:8] != bytes([137,80,78,71,13,10,26,10]) or int.from_bytes(raw[16:20],'big') != W or int.from_bytes(raw[20:24],'big') != H:
                raise RuntimeError('PNG 형식 또는 크기 오류')
            return raw
        """;

    private static final String PREVIEW = """
        preview_ok = False
        async with open_scene() as (page,device,errors):
            print('WebGL 렌더러:',device)
            software = any(s in device.lower() for s in ('swiftshader','llvmpipe','software','softpipe'))
            if software:
                print('주의: 소프트웨어 WebGL입니다. GPU 런타임을 사용 중이라면 실제 가속 여부를 확인하세요.')
            sample_time = cfg['still'] if cfg['still'] >= 0 else min(1.5, cfg['duration'] / 2)
            started = time.monotonic()
            sample = await capture(page, sample_time, errors)
            print('대표 프레임 소요 시간:',round(time.monotonic()-started,2),'초')
            display(Image(data=sample,width=270))
            preview_device = device
            preview_ok = True
        """;

    private static final String EXPORT = """
        from google.colab import files
        if not globals().get('preview_ok',False):
            raise RuntimeError('대표 프레임과 장치 확인을 먼저 실행하세요.')
        if cfg['still'] < 0:
            print('출력 예정:',N,'프레임 /',N/FPS,'초. 현재 런타임의 사용 가능 단위와 소모율을 확인하세요.')
            if input('사용량과 장면을 확인하고 렌더링하려면 실행 을 입력하세요: ').strip() != '실행':
                raise RuntimeError('전체 렌더링을 시작하지 않았습니다.')
        work = pathlib.Path(tempfile.mkdtemp(prefix='gyeot-3d-'))
        stem = 'engine3d-' + cfg['scene'] + '-' + str(W) + 'p-' + str(cfg['first'])
        if cfg['still'] >= 0:
            output = work / (stem + '.png')
            output.write_bytes(sample)
        else:
            output = work / (stem + '.mp4')
            async with open_scene() as (page,device,errors):
                if device != preview_device:
                    raise RuntimeError('진단 후 WebGL 장치가 바뀌었습니다. 다시 확인하세요.')
                process = await asyncio.create_subprocess_exec('ffmpeg','-nostdin','-v','error','-f','image2pipe','-framerate',str(FPS),
                    '-vcodec','png','-i','pipe:0','-an','-c:v','libx264','-preset','fast','-crf','17','-pix_fmt','yuv420p',
                    '-movflags','+faststart','-frames:v',str(N),str(output),stdin=asyncio.subprocess.PIPE)
                try:
                    start = time.monotonic()
                    for i in range(N):
                        raw = await capture(page,frame_time(i),errors)
                        process.stdin.write(raw)
                        await asyncio.wait_for(process.stdin.drain(),timeout=90)
                        if (i+1)%30 == 0 or i+1 == N:
                            print(f'{i+1}/{N} 프레임 · {(i+1)*100/N:.1f}% · 경과 {time.monotonic()-start:.1f}초',flush=True)
                    process.stdin.close()
                    if await asyncio.wait_for(process.wait(),timeout=120) != 0:
                        raise RuntimeError('영상 인코딩 실패')
                finally:
                    if process.returncode is None:
                        process.kill()
                        await process.wait()
            check = json.loads(subprocess.check_output(['ffprobe','-v','error','-count_frames','-show_streams','-of','json',str(output)]))
            streams = check['streams']
            if len(streams) != 1:
                raise RuntimeError('예상하지 않은 영상 트랙')
            v = streams[0]
            if v['codec_name'] != 'h264' or v['width'] != W or v['height'] != H or int(v['nb_read_frames']) != N or v['avg_frame_rate'] != '30/1' or abs(float(v['duration'])-N/FPS) >= 1/FPS:
                raise RuntimeError('출력 영상 규격 검증 실패')
        if not output.is_file() or output.stat().st_size == 0:
            raise RuntimeError('출력 파일이 없습니다.')
        digest = hashlib.sha256()
        with output.open('rb') as f:
            for block in iter(lambda:f.read(1024*1024),b''):
                digest.update(block)
        print('출력 검증 완료:',output.name,output.stat().st_size,'바이트')
        print('SHA-256:',digest.hexdigest())
        print('휴대폰에 파일이 실제로 저장되었는지 확인한 후 런타임을 연결 해제하세요.')
        files.download(str(output))
        """;
}
