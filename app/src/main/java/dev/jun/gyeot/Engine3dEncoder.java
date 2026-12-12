package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;
import dev.jun.gyeot.core.Engine3dShot;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.function.IntConsumer;

/**
 * engine3d의 고정 시각 프레임을 휴대폰에서 무음 H.264 컷으로 만든다.
 * 화면 녹화가 아니다. 프레임을 그리는 속도와 관계없이 출력 시계는 30fps다.
 * 한 번에 비트맵 한 장만 소유하고, 결과는 검증한 뒤 호출자가 SharedMediaOutput으로 저장한다.
 * WebView와 코덱을 분리해 인코딩 중 UI 스레드가 기다리지 않도록 한다.
 */
final class Engine3dEncoder implements AutoCloseable {
    private static final int FPS = Engine3dShot.FPS;
    private final int width, height;
    private static final int RECORDABLE_ANDROID = 0x3142;
    private static int bitrate(Engine3dShot.Shot shot) {
        return shot.width == 720 ? 10_000_000 : 20_000_000;
    }
    private static final long EOS_TIMEOUT_MS = 30_000L;
    private static final String AVC = MediaFormat.MIMETYPE_VIDEO_AVC;

    /** 반환한 비트맵의 소유권은 인코더로 넘어간다. 다음 프레임에 재사용하지 않는다. */
    interface Frames { Bitmap draw(double seconds) throws Exception; }

    private MediaCodec codec;
    private MediaMuxer muxer;
    private Surface input;
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext egl = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;
    private boolean codecStarted, muxerStarted, eglStarted;
    private int program, texture, track = -1, samples;
    private long firstPts = Long.MIN_VALUE, lastPts = -1;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final FloatBuffer vertices = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();

    private Engine3dEncoder(Engine3dShot.Shot shot) {
        width = shot.width;
        height = shot.height;
    }

    /** 작업 스레드에서 호출한다. 실패하거나 취소하면 임시 결과를 남기지 않는다. */
    static File render(Context context, Engine3dShot.Shot shot, Frames source, Runnable guard, IntConsumer progress) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("3D 촬영은 작업 스레드에서 실행해야 해요.");
        guard.run();
        File dir = new File(context.getCacheDir(), "engine3d-render");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("3D 촬영 임시 폴더를 만들지 못했어요.");
        long needed = shot.still() ? 32L << 20 : (64L << 20) + (long) shot.frames * bitrate(shot) / FPS / 4;
        if (dir.getUsableSpace() < needed) throw new IOException("3D 촬영에 필요한 휴대폰 저장 공간이 부족해요.");
        File output = File.createTempFile("shot-", shot.still() ? ".png" : ".mp4", dir);
        boolean complete = false;
        long until = SystemClock.elapsedRealtime() + VideoEditor.TIMEOUT_MS;
        try {
            progress.accept(0);
            if (shot.still()) {
                Bitmap b = source.draw(shot.time(0));
                try {
                    guard.run(); checkBitmap(b, shot);
                    try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(output))) {
                        if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("3D 미리보기 그림을 저장하지 못했어요.");
                    }
                } finally { if (b != null && !b.isRecycled()) b.recycle(); }
            } else {
                try (Engine3dEncoder encoder = new Engine3dEncoder(shot)) {
                    encoder.open(output, bitrate(shot));
                    int shown = 0;
                    for (int i = 0; i < shot.frames; i++) {
                        guard.run();
                        if (SystemClock.elapsedRealtime() > until) throw new IOException("3D 촬영 제한 시간을 넘었어요.");
                        encoder.drain(false, guard);
                        Bitmap b = source.draw(shot.time(i));
                        try {
                            guard.run(); checkBitmap(b, shot);
                            encoder.submit(b, shot.presentationUs(i));
                        } finally { if (b != null && !b.isRecycled()) b.recycle(); }
                        encoder.drain(false, guard);
                        int percent = (i + 1) * 99 / shot.frames;
                        if (percent != shown) { shown = percent; progress.accept(percent); }
                    }
                    guard.run();
                    encoder.codec.signalEndOfInputStream();
                    encoder.drain(true, guard);
                    if (!encoder.muxerStarted || encoder.samples != shot.frames)
                        throw new IOException("3D 출력 프레임 수가 맞지 않아요: " + encoder.samples + "/" + shot.frames);
                    encoder.muxer.stop(); encoder.muxerStarted = false;
                }
                guard.run();
                verify(output, shot, guard);
            }
            guard.run();
            if (!output.isFile() || output.length() <= 0) throw new IOException("3D 촬영 결과가 비어 있어요.");
            progress.accept(100);
            complete = true;
            return output;
        } finally {
            if (!complete && !output.delete()) output.deleteOnExit();
        }
    }

    private static void checkBitmap(Bitmap bitmap, Engine3dShot.Shot shot) throws IOException {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() != shot.width || bitmap.getHeight() != shot.height)
            throw new IOException("3D 프레임의 크기가 요청한 " + shot.width + "×" + shot.height + "과 일치하지 않아요.");
        if (bitmap.getConfig() != Bitmap.Config.ARGB_8888) throw new IOException("3D 프레임의 색상 형식을 확인해 주세요.");
    }

    private void open(File output, int bitrate) throws IOException {
        MediaFormat format = MediaFormat.createVideoFormat(AVC, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
        format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
        format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
        codec = MediaCodec.createEncoderByType(AVC);
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        input = codec.createInputSurface();
        codec.start(); codecStarted = true;
        muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        openGL();
    }

    /** 다른 렌더러의 EGL 상태를 덮어쓰지 않는다. 코덱 자체가 받을 Surface에 직접 그린다. */
    private void openGL() throws IOException {
        if (!EGL14.EGL_NO_CONTEXT.equals(EGL14.eglGetCurrentContext())) throw new IOException("다른 그래픽 작업이 이 스레드를 사용 중이에요.");
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (EGL14.EGL_NO_DISPLAY.equals(display)) throw new IOException("그래픽 화면을 만들지 못했어요.");
        int[] version = new int[2];
        require(EGL14.eglInitialize(display, version, 0, version, 1), "그래픽 초기화");
        eglStarted = true;
        int[] attributes = {
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            RECORDABLE_ANDROID, 1, EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1]; int[] count = new int[1];
        require(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0, "영상 그래픽 형식 선택");
        egl = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        require(egl != null && !EGL14.EGL_NO_CONTEXT.equals(egl), "그래픽 작업 공간 생성");
        surface = EGL14.eglCreateWindowSurface(display, configs[0], input, new int[]{EGL14.EGL_NONE}, 0);
        require(surface != null && !EGL14.EGL_NO_SURFACE.equals(surface), "영상 입력 화면 생성");
        require(EGL14.eglMakeCurrent(display, surface, surface, egl), "영상 입력 화면 연결");
        String vs = "attribute vec4 p; varying vec2 uv; void main(){gl_Position=vec4(p.xy,0.0,1.0);uv=p.zw;}";
        String fs = "precision highp float; varying vec2 uv; uniform sampler2D img; void main(){gl_FragColor=texture2D(img,uv);}";
        int vertex = shader(GLES20.GL_VERTEX_SHADER, vs), fragment = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vertex); GLES20.glAttachShader(program, fragment);
        GLES20.glBindAttribLocation(program, 0, "p"); GLES20.glLinkProgram(program);
        GLES20.glDeleteShader(vertex); GLES20.glDeleteShader(fragment);
        int[] ok = new int[1]; GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IOException("3D 영상 출력 프로그램을 연결하지 못했어요.");
        GLES20.glUseProgram(program);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "img"), 0);
        int[] names = new int[1]; GLES20.glGenTextures(1, names, 0); texture = names[0];
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        // Android Bitmap의 첫 행은 위쪽이다. 영상에 뒤집혀 들어가지 않도록 UV만 뒤집는다.
        vertices.put(new float[]{-1,-1,0,1, 1,-1,1,1, -1,1,0,0, 1,1,1,0}); vertices.position(0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 4, GLES20.GL_FLOAT, false, 0, vertices);
        GLES20.glViewport(0, 0, width, height);
        checkGL();
    }

    private static int shader(int type, String code) throws IOException {
        int value = GLES20.glCreateShader(type);
        GLES20.glShaderSource(value, code); GLES20.glCompileShader(value);
        int[] status = new int[1]; GLES20.glGetShaderiv(value, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) { GLES20.glDeleteShader(value); throw new IOException("영상 출력 셰이더를 컴파일하지 못했어요."); }
        return value;
    }

    private void submit(Bitmap bitmap, long ptsUs) throws IOException {
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        checkGL();
        require(EGLExt.eglPresentationTimeANDROID(display, surface, ptsUs * 1000L), "프레임 시각 지정");
        require(EGL14.eglSwapBuffers(display, surface), "프레임 전달");
    }

    private static void require(boolean yes, String operation) throws IOException {
        if (!yes) throw new IOException(operation + " 실패 · EGL " + Integer.toHexString(EGL14.eglGetError()));
    }
    private static void checkGL() throws IOException {
        int error = GLES20.glGetError();
        if (error != GLES20.GL_NO_ERROR) throw new IOException("3D 출력 중 그래픽 오류가 발생했어요 · GL " + Integer.toHexString(error));
    }

    /** 코덱이 가득 차기 전에 출력 버퍼를 비운다. 마지막에는 EOS를 확인할 때까지 기다린다. */
    private void drain(boolean ending, Runnable guard) throws IOException {
        long deadline = SystemClock.elapsedRealtime() + EOS_TIMEOUT_MS;
        while (true) {
            guard.run();
            if (ending && SystemClock.elapsedRealtime() > deadline) throw new IOException("3D 영상 인코더가 종료되지 않았어요.");
            int index = codec.dequeueOutputBuffer(info, ending ? 10_000L : 0L);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!ending) return;
                continue;
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxerStarted) throw new IOException("촬영 중 영상 형식이 바뀌었어요.");
                track = muxer.addTrack(codec.getOutputFormat()); muxer.start(); muxerStarted = true;
                continue;
            }
            if (index < 0) continue;
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            try {
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (!muxerStarted) throw new IOException("영상 형식을 받기 전에 프레임이 도착했어요.");
                    ByteBuffer buffer = codec.getOutputBuffer(index);
                    if (buffer == null) throw new IOException("영상 프레임을 읽지 못했어요.");
                    if (firstPts == Long.MIN_VALUE) firstPts = info.presentationTimeUs;
                    long pts = info.presentationTimeUs - firstPts;
                    long expected = samples * 1_000_000L / FPS;
                    if (pts <= lastPts || Math.abs(pts - expected) > 1000L) throw new IOException("프레임 시각이 어긋나 촬영을 멈췄어요.");
                    info.presentationTimeUs = pts;
                    buffer.position(info.offset); buffer.limit(info.offset + info.size);
                    muxer.writeSampleData(track, buffer, info);
                    lastPts = pts; samples++;
                }
            } finally { codec.releaseOutputBuffer(index, false); }
            if (eos) {
                if (!ending) throw new IOException("인코더가 촬영 도중 종료됐어요.");
                return;
            }
        }
    }

    /** 기록된 MP4를 다시 열어 해상도와 모든 프레임의 시각을 확인한다. 화질 검수와는 구분한다. */
    private static void verify(File output, Engine3dShot.Shot shot, Runnable guard) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(output.getAbsolutePath());
            if (extractor.getTrackCount() != 1) throw new IOException("3D 영상 트랙 구성이 맞지 않아요.");
            MediaFormat format = extractor.getTrackFormat(0);
            if (!AVC.equals(format.getString(MediaFormat.KEY_MIME)) || format.getInteger(MediaFormat.KEY_WIDTH) != shot.width
                    || format.getInteger(MediaFormat.KEY_HEIGHT) != shot.height) throw new IOException("3D 영상의 해상도 또는 코덱이 맞지 않아요.");
            extractor.selectTrack(0);
            int frame = 0;
            while (extractor.getSampleTime() >= 0) {
                guard.run();
                if (frame >= shot.frames || Math.abs(extractor.getSampleTime() - shot.presentationUs(frame)) > 1000L)
                    throw new IOException("완성된 컷의 영상 시각이 원래 촬영 계획과 달라요.");
                if (frame == 0 && (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) == 0)
                    throw new IOException("첫 프레임을 독립적으로 재생할 수 없어요.");
                frame++;
                if (!extractor.advance()) break;
            }
            if (frame != shot.frames) throw new IOException("저장한 컷의 프레임 수가 부족해요: " + frame + "/" + shot.frames);
        } finally { extractor.release(); }
    }

    @Override public void close() {
        if (eglStarted) {
            if (egl != null && egl.equals(EGL14.eglGetCurrentContext())) {
                if (texture != 0) GLES20.glDeleteTextures(1, new int[]{texture}, 0);
                if (program != 0) GLES20.glDeleteProgram(program);
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            }
            if (surface != null && !EGL14.EGL_NO_SURFACE.equals(surface)) EGL14.eglDestroySurface(display, surface);
            if (egl != null && !EGL14.EGL_NO_CONTEXT.equals(egl)) EGL14.eglDestroyContext(display, egl);
            EGL14.eglTerminate(display);
        }
        if (input != null) try { input.release(); } catch (RuntimeException ignored) {}
        if (codec != null) {
            if (codecStarted) try { codec.stop(); } catch (RuntimeException ignored) {}
            try { codec.release(); } catch (RuntimeException ignored) {}
        }
        if (muxer != null) {
            if (muxerStarted) try { muxer.stop(); } catch (RuntimeException ignored) {}
            try { muxer.release(); } catch (RuntimeException ignored) {}
        }
    }
}
