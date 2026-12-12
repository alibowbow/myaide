package dev.jun.gyeot;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import dev.jun.gyeot.core.Engine3dShot;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONTokener;

/**
 * engine3d 촬영 전용 WebView. 화면 녹화나 사용자의 브라우저와는 별개다.
 * GitHub 연결에서 고정 커밋의 허용된 모듈만 미리 읽은 묶음을 받는다.
 * 페이지가 직접 인터넷에 접속하거나 파일·콘텐츠 URI를 열지 못하게 한다.
 * 모델이 보낸 HTML, 자바스크립트, 주소를 실행하는 기능은 제공하지 않는다.
 *
 * 각 작품이 내놓은 window.READY, window.renderAt(t)를 그대로 쓴다.
 * WebGL 캔버스와 표시선 또는 자막 캔버스를 같은 시각에 합성하고 무손실 PNG로 읽어 온다.
 * 프레임을 기다리는 일과 PNG 해제는 작업 스레드, WebView API만 메인 스레드다.
 */
final class Engine3dPage implements Engine3dEncoder.Frames, AutoCloseable {
    private final int width, height;
    private static final long READY_MS = 10 * 60_000L, FRAME_MS = 90_000L;
    private static final int CHUNK = 192 * 1024, MAX_BASE64 = 16 * 1024 * 1024;
    private static final Semaphore SLOT = new Semaphore(1, true);
    private static final String CSP = "default-src 'none'; script-src 'self' 'unsafe-inline'; "
            + "style-src 'unsafe-inline'; img-src data:; connect-src 'none'; worker-src 'none'; "
            + "object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'";

    private final Context app;
    private final Engine3dShot.Shot shot;
    private final Runnable guard;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicReference<String> failure = new AtomicReference<>();
    private final CompletableFuture<Boolean> loaded = new CompletableFuture<>();
    private final Map<String, byte[]> modules;
    private final String host = "engine3d-" + UUID.randomUUID().toString() + ".invalid";
    private final String pageUrl;
    private WebView page; // 메인 스레드에서만 접근

    private Engine3dPage(Context context, Engine3dShot.Shot shot, Map<String, byte[]> bundle, Runnable guard) throws IOException {
        this.app = context.getApplicationContext();
        this.shot = shot;
        this.width = shot.width;
        this.height = shot.height;
        this.guard = guard;
        if (bundle == null || !bundle.containsKey(shot.page()) || bundle.size() > 96)
            throw new IOException("3D 촬영에 필요한 장면 파일을 찾지 못했어요.");
        Map<String, byte[]> checked = new HashMap<>();
        long total = 0;
        for (Map.Entry<String, byte[]> e : bundle.entrySet()) {
            String path = e.getKey(); byte[] data = e.getValue();
            if (!allowedPath(path, shot.summer()) || data == null || data.length == 0 || data.length > 4 * 1024 * 1024)
                throw new IOException("3D 장면 묶음에 허용하지 않은 파일이 있어요.");
            total += data.length;
            if (total > 16L * 1024 * 1024) throw new IOException("3D 장면 모듈 묶음이 너무 커요.");
            checked.put(path, data.clone());
        }
        modules = Collections.unmodifiableMap(checked);
        pageUrl = new Uri.Builder().scheme("https").authority(host).encodedPath("/" + shot.page())
                .appendQueryParameter("dur", Double.toString(shot.seconds))
                .appendQueryParameter("p", shot.cues().toString())
                .appendQueryParameter("w", Integer.toString(width))
                .appendQueryParameter("h", Integer.toString(height)).build().toString();
    }

    /** 기존 역추진 장면의 허용 목록을 다른 작품으로 넓히지 않는다. */
    static boolean allowedPath(String path) { return allowedPath(path, false); }

    /** 작품마다 고정된 진입점과 모듈만 사용한다. 단편의 진입점은 앱 내부에서 만든다. */
    static boolean allowedPath(String path, boolean summer) {
        if (path == null || path.length() > 256 || path.contains("..") || path.contains("//")
                || !path.matches("[A-Za-z0-9_./-]+")) return false;
        if (summer) {
            if (path.equals(Engine3dShot.SUMMER_PAGE)) return true;
            if (path.startsWith(Engine3dShot.SUMMER_DIR)) {
                String file = path.substring(Engine3dShot.SUMMER_DIR.length());
                return file.equals("episode.js") || file.equals("character.js")
                        || file.equals("facial.js") || file.equals("street.js");
            }
        } else {
            if (path.equals(Engine3dShot.PAGE)) return true;
            if (path.equals(Engine3dShot.VIZ + "turbofan.js") || path.equals(Engine3dShot.VIZ + "airflow.js")
                    || path.equals(Engine3dShot.VIZ + "reverser.js")) return true;
        }
        if (path.equals("story/shorts/viz/studio3d.js") || path.equals("story/shorts/viz/model3d.js")
                || path.equals("story/core/lib/three-0.170.0.module.min.js")) return true;
        return path.matches("story/engine3d/[A-Za-z0-9_-]+\\.js")
                || path.matches("story/core/lib/three-0\\.170\\.0-addons/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_.-]+\\.js");
    }

    static Engine3dPage open(Context context, Engine3dShot.Shot shot, Map<String, byte[]> bundle, Runnable guard) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("3D 촬영 준비는 작업 스레드에서 실행해야 해요.");
        guard.run();
        if (!SLOT.tryAcquire()) throw new IOException("다른 3D 컷을 촬영하고 있어요. 한 번에 한 컷씩 촬영해요.");
        Engine3dPage result = null;
        boolean ready = false;
        try {
            result = new Engine3dPage(context, shot, bundle, guard);
            result.start();
            ready = true;
            return result;
        } finally {
            if (!ready) {
                if (result == null) SLOT.release();
                else result.close();
            }
        }
    }

    private void check() throws IOException {
        guard.run();
        if (closed.get() || Thread.currentThread().isInterrupted()) throw new CancellationException("3D 촬영을 멈췄어요.");
        String reason = failure.get();
        if (reason != null) throw new IOException(reason);
    }

    private void fail(String why) {
        failure.compareAndSet(null, why);
        loaded.completeExceptionally(new IOException(why));
    }

    private void start() throws Exception {
        long deadline = SystemClock.elapsedRealtime() + READY_MS;
        if (!main.post(() -> {
            if (closed.get()) return;
            try { createPage(); }
            catch (RuntimeException bad) { fail("이 휴대폰에서 3D 촬영 화면을 열지 못했어요."); }
        })) throw new IOException("3D 촬영 화면을 시작하지 못했어요.");
        await(loaded, deadline);
        while (true) {
            check();
            Object ready = evaluate("window.READY === true && typeof window.renderAt === 'function'", deadline);
            if (Boolean.TRUE.equals(ready)) break;
            try { Thread.sleep(100); }
            catch (InterruptedException stop) { Thread.currentThread().interrupt(); throw new CancellationException("3D 촬영을 멈췄어요."); }
        }
        Object installed = evaluate(INSTALL_CAPTURE + "(" + width + "," + height + "," + shot.summer() + ")", deadline);
        if (!"ready".equals(installed)) throw new IOException("3D 장면의 WebGL 2 화면과 합성 레이어 또는 요청 해상도를 확인하지 못했어요.");
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void createPage() {
        WebView v = new WebView(app);
        page = v;
        WebSettings settings = v.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setDomStorageEnabled(false);
        settings.setGeolocationEnabled(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptEnabled(true);
        // addJavascriptInterface를 등록하지 않는다. GitHub 토큰·기기 기능은 페이지에 전달되지 않는다.
        v.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage message) {
                if (message != null && message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    String text = message.message() == null ? "" : message.message().toLowerCase(Locale.ROOT);
                    if (text.contains("webgl") || text.contains("shader") || text.contains("context lost"))
                        fail("3D 그래픽 장치 또는 셰이더에 오류가 있어 촬영을 멈췄어요.");
                    else if (!text.contains("favicon")) fail("3D 장면을 불러오거나 실행하는 중 오류가 발생했어요.");
                }
                return true;
            }
        });
        v.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (closed.get() || request == null || !"GET".equals(request.getMethod())) return denied();
                Uri uri = request.getUrl();
                if (uri == null || !"https".equals(uri.getScheme()) || !host.equals(uri.getEncodedAuthority())
                        || uri.getFragment() != null) return denied();
                String path = uri.getEncodedPath();
                if ("/favicon.ico".equals(path)) return new WebResourceResponse("image/x-icon", null, 204, "No Content", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                if (path == null || !path.startsWith("/")) return denied();
                path = path.substring(1);
                boolean document = shot.page().equals(path);
                if (document ? !request.isForMainFrame() || !pageUrl.equals(uri.toString())
                        : request.isForMainFrame() || uri.getQuery() != null) return denied();
                byte[] bytes = modules.get(path);
                if (bytes == null || !allowedPath(path, shot.summer())) {
                    fail("촬영에 필요한 3D 모듈이 없거나 허용 목록과 달라요.");
                    return denied();
                }
                Map<String, String> headers = new HashMap<>();
                headers.put("Cache-Control", "no-store");
                headers.put("X-Content-Type-Options", "nosniff");
                headers.put("Referrer-Policy", "no-referrer");
                if (document) headers.put("Content-Security-Policy", CSP);
                return new WebResourceResponse(document ? "text/html" : "text/javascript", "UTF-8", 200, "OK", headers, new ByteArrayInputStream(bytes));
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (pageUrl.equals(url) && !closed.get()) loaded.complete(true);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) fail("3D 장면의 촬영 페이지를 열지 못했어요.");
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                fail("3D 렌더 프로세스가 종료됐어요. 메모리나 그래픽 장치 상태를 확인해 주세요.");
                if (page == view) page = null;
                try { view.destroy(); } catch (RuntimeException ignored) {}
                return true;
            }
        });
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, width, height);
        v.loadUrl(pageUrl);
    }

    private static WebResourceResponse denied() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    /** 앱에 고정된 촬영 코드다. 장면 설정은 검사를 거친 숫자와 정해진 카메라 이름뿐이다. */
    private static final String INSTALL_CAPTURE = """
        ((width, height, summer) => {
          const layers = document.querySelectorAll('body > canvas');
          const scene = summer ? layers[0] : document.querySelector('canvas:not(#leaders)');
          const labels = summer ? layers[layers.length - 1] : document.getElementById('leaders');
          if (!scene || !labels || scene === labels || scene.width !== width || scene.height !== height ||
              labels.width !== width || labels.height !== height || !labels.getContext('2d')) return 'size';
          const gl = scene.getContext('webgl2');
          if (!gl || gl.isContextLost() || !gl.getContextAttributes()?.preserveDrawingBuffer) return 'webgl';
          let lost = false, png = '';
          scene.addEventListener('webglcontextlost', () => { lost = true; });
          const output = document.createElement('canvas');
          output.width = scene.width; output.height = scene.height;
          const ctx = output.getContext('2d', {alpha:false});
          if (!ctx) return 'canvas';
          const sample = document.createElement('canvas');
          sample.width = 18; sample.height = 32;
          const probe = sample.getContext('2d', {willReadFrequently:true});
          if (!probe) return 'probe';
          window.__engineShot = {
            draw(t) {
              png = '';
              if (lost || gl.isContextLost()) return -1;
              try {
                window.renderAt(t);
                if (lost || gl.isContextLost() || gl.getError() !== gl.NO_ERROR) return -1;
                ctx.drawImage(scene, 0, 0);
                probe.drawImage(scene, 0, 0, sample.width, sample.height);
                const pixels = probe.getImageData(0,0,sample.width,sample.height).data;
                let lo = 765, hi = 0;
                for (let i = 0; i < pixels.length; i += 4) {
                  const value = pixels[i] + pixels[i+1] + pixels[i+2];
                  lo = Math.min(lo, value); hi = Math.max(hi, value);
                }
                if (hi - lo < 8) return -2;
                ctx.drawImage(labels, 0, 0);
                const value = output.toDataURL('image/png');
                if (!value.startsWith('data:image/png;base64,')) return -3;
                png = value.substring(22);
                return png.length;
              } catch (_) { return -4; }
            },
            part(a,b) { return png.substring(a,b); },
            release() { png = ''; return true; }
          };
          return 'ready';
        })
        """;

    @Override public Bitmap draw(double seconds) throws Exception {
        check();
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("메인 스레드에서 촬영을 기다릴 수 없어요.");
        if (!Double.isFinite(seconds) || seconds < 0 || seconds >= shot.seconds) throw new IOException("촬영 시각이 컷 범위를 벗어났어요.");
        long deadline = SystemClock.elapsedRealtime() + FRAME_MS;
        Object result = evaluate("window.__engineShot.draw(" + Double.toString(seconds) + ")", deadline);
        if (!(result instanceof Number n)) throw new IOException("3D 렌더러가 프레임을 반환하지 않았어요.");
        int length = n.intValue();
        if (length == -1) throw new IOException("3D 촬영 중 WebGL 그래픽 연결을 잃었어요.");
        if (length == -2) throw new IOException("3D 장면이 비어 있어 촬영을 멈췄어요.");
        if (length <= 0 || length > MAX_BASE64 || length % 4 != 0) throw new IOException("3D 프레임의 그림 데이터를 확인하지 못했어요.");
        // 한 번에 긴 문자열을 전달해 휴대폰의 메시지 한도를 넘지 않게 나눈다.
        ByteArrayOutputStream data = new ByteArrayOutputStream(length / 4 * 3);
        try {
            for (int a = 0; a < length; a += CHUNK) {
                check(); int b = Math.min(length, a + CHUNK);
                Object value = evaluate("window.__engineShot.part(" + a + "," + b + ")", deadline);
                if (!(value instanceof String part) || part.length() != b - a) throw new IOException("3D 프레임을 읽는 도중 데이터가 끊겼어요.");
                byte[] bytes;
                try { bytes = Base64.decode(part, Base64.NO_WRAP); }
                catch (IllegalArgumentException bad) { throw new IOException("3D 프레임의 그림 데이터가 손상됐어요."); }
                data.write(bytes, 0, bytes.length);
            }
        } finally {
            if (!closed.get() && failure.get() == null && !Thread.currentThread().isInterrupted())
                evaluate("window.__engineShot.release()", deadline);
        }
        check();
        byte[] raw = data.toByteArray();
        BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
        if (bounds.outWidth != width || bounds.outHeight != height || !"image/png".equals(bounds.outMimeType))
            throw new IOException("3D 프레임 해상도 또는 형식이 맞지 않아요.");
        BitmapFactory.Options options = new BitmapFactory.Options(); options.inScaled = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
        if (bitmap == null) throw new IOException("3D 프레임을 그림으로 변환하지 못했어요.");
        return bitmap;
    }

    private Object evaluate(String code, long deadline) throws Exception {
        check();
        CompletableFuture<String> response = new CompletableFuture<>();
        if (!main.post(() -> {
            if (closed.get() || page == null) { response.completeExceptionally(new IOException("3D 촬영 화면이 닫혔어요.")); return; }
            try { page.evaluateJavascript(code, response::complete); }
            catch (RuntimeException failed) { response.completeExceptionally(new IOException("3D 촬영 화면과 통신하지 못했어요.")); }
        })) throw new IOException("3D 촬영 요청을 전달하지 못했어요.");
        String json = await(response, deadline);
        if (json == null || json.length() > CHUNK * 2 + 128) throw new IOException("3D 화면이 잘못된 응답을 보냈어요.");
        try { return new JSONTokener(json).nextValue(); }
        catch (org.json.JSONException bad) { throw new IOException("3D 화면의 응답을 해석하지 못했어요."); }
    }

    private <T> T await(CompletableFuture<T> task, long deadline) throws Exception {
        while (true) {
            check();
            long remaining = deadline - SystemClock.elapsedRealtime();
            if (remaining <= 0) throw new IOException("3D 촬영 화면의 응답 제한 시간을 넘었어요.");
            try { return task.get(Math.min(250, remaining), TimeUnit.MILLISECONDS); }
            catch (TimeoutException wait) { /* 취소와 렌더 프로세스 종료를 주기적으로 확인한다. */ }
            catch (InterruptedException stop) { Thread.currentThread().interrupt(); throw new CancellationException("3D 촬영을 멈췄어요."); }
            catch (ExecutionException failed) {
                if (failed.getCause() instanceof Exception cause) throw cause;
                throw new IOException("3D 촬영 중 오류가 발생했어요.");
            }
        }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        loaded.cancel(false);
        Runnable dispose = () -> {
            try {
                WebView v = page; page = null;
                if (v != null) {
                    try { v.stopLoading(); } catch (RuntimeException ignored) {}
                    try { v.setWebChromeClient(null); v.setWebViewClient(new WebViewClient()); } catch (RuntimeException ignored) {}
                    try { v.destroy(); } catch (RuntimeException ignored) {}
                }
            } finally { SLOT.release(); }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) dispose.run();
        else if (!main.post(dispose)) SLOT.release();
    }
}
