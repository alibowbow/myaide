package dev.jun.gyeot;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import dev.jun.gyeot.core.SilentShot;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * 무음카메라's camera (SilentCameraActivity): a preview on a TextureView and a full-size photo with Camera2, saved into the camera
 * roll (DCIM/Camera). No shutter sound is played: Camera2 makes none of its own. The camera is open only while a preview is
 * attached (the screen detaches it whenever it goes away). Every callback comes on the main thread.
 */
final class SilentCamera {
    /** What the screen hears back. */
    interface Listener {
        /** The preview's frames have this shape (the camera's, wide) and the box should be tall when swapped: lay it out. */
        void shape(int width, int height, boolean swapped);
        /** The camera runs. */
        void ready(boolean front, boolean canFlip, float zoom);
        /** A photo was taken (now: the flash on screen). */
        void taken();
        /** The photo is in the gallery. */
        void saved(Uri photo);
        /** Something did not work: the words for the screen. */
        void failed(String reason);
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("gyeot-silent-camera");
    private final Handler worker;
    private final Executor onWorker;
    private volatile TextureView view;
    private volatile CameraDevice device;
    private volatile CameraCaptureSession session;
    private volatile ImageReader reader;
    private volatile Surface previewSurface;
    private volatile boolean stopped, front, shooting;
    private volatile int sensor = 90;
    private volatile float zoom = 1f, zoomMin = 1f, zoomMax = 1f;
    private volatile int held = 0;
    private Size size;
    private int secondCount;
    private String lastSecond = "";

    SilentCamera(Context context, Listener listener) {
        this.context = context.getApplicationContext(); this.listener = listener;
        thread.start(); worker = new Handler(thread.getLooper()); onWorker = worker::post;
    }

    boolean front() { return front; }
    float zoom() { return zoom; }
    /** How the phone is held now (OrientationEventListener's angle; -1 lying flat): the photo is turned to match. */
    void held(int angle) { if (angle >= 0) held = angle; }

    /** Shows the preview on this view once it can. Main thread. */
    void attach(TextureView target) {
        if (stopped) return;
        view = target;
        target.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) { if (view == target) open(target); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) { if (view == target) transform(target); }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) { if (view == target) detach(); return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
        });
        if (target.isAvailable()) open(target);
    }
    /** Closes the camera; it can be attached again. Main thread. */
    void detach() {
        TextureView old = view; view = null;
        if (old != null) old.setSurfaceTextureListener(null);
        CameraCaptureSession s = session; CameraDevice d = device; ImageReader r = reader;
        session = null; device = null; reader = null; shooting = false;
        worker.post(() -> {
            try { if (s != null) s.close(); } catch (RuntimeException ignored) {}
            try { if (d != null) d.close(); } catch (RuntimeException ignored) {}
            try { if (r != null) r.close(); } catch (RuntimeException ignored) {}
        });
    }
    /** For good: the camera closes and its thread ends once the last photo is saved. */
    void stop() { stopped = true; detach(); thread.quitSafely(); }
    /** The back camera, or the front one. */
    void flip() {
        front = !front; zoom = 1f;
        TextureView target = view;
        detach();
        if (target != null) attach(target);
    }
    /** The view was laid out again (turned, folded): the preview turned to fit it. Main thread. */
    void relayout() { TextureView target = view; if (target != null) transform(target); }

    /** Pinched: the zoom times this, kept inside the camera's range. */
    void zoomBy(float factor) {
        float next = SilentShot.zoom(zoom * factor, zoomMin, zoomMax);
        if (Math.abs(next - zoom) < 0.005f) return;
        zoom = next;
        worker.post(this::repeat);
    }

    /** One photo, silently. Main thread. False when the camera is not running yet or still saving one. */
    boolean shoot() {
        CameraCaptureSession s = session; CameraDevice d = device; ImageReader r = reader; Surface preview = previewSurface;
        if (stopped || s == null || d == null || r == null || shooting) return false;
        shooting = true;
        int turn = SilentShot.orientation(sensor, front, held);
        worker.post(() -> {
            try {
                CaptureRequest.Builder still = d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                still.addTarget(r.getSurface());
                if (preview != null) still.addTarget(preview);
                still.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                still.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom);
                still.set(CaptureRequest.JPEG_ORIENTATION, turn);
                still.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
                s.capture(still.build(), new CameraCaptureSession.CaptureCallback() {
                    @Override public void onCaptureFailed(CameraCaptureSession on, CaptureRequest request, android.hardware.camera2.CaptureFailure failure) {
                        shooting = false; fail("사진을 찍지 못했어요. 다시 눌러 주세요.");
                    }
                }, worker);
                main.post(() -> { if (!stopped) listener.taken(); });
            } catch (CameraAccessException | RuntimeException e) { shooting = false; fail("사진을 찍지 못했어요."); }
        });
        return true;
    }

    private void open(TextureView target) {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { fail("카메라 권한이 필요해요."); return; }
        CameraManager manager = context.getSystemService(CameraManager.class);
        if (manager == null) { fail("이 휴대폰에서는 카메라를 쓸 수 없어요."); return; }
        try {
            String id = pick(manager, front), other = pick(manager, !front);
            if (id == null) { fail(front ? "앞 카메라를 찾지 못했어요." : "카메라를 찾지 못했어요."); return; }
            CameraCharacteristics about = manager.getCameraCharacteristics(id);
            Integer orient = about.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensor = orient == null ? 90 : orient;
            Range<Float> range = about.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            zoomMin = range == null ? 1f : range.getLower(); zoomMax = range == null ? 1f : range.getUpper();
            zoom = SilentShot.zoom(zoom, zoomMin, zoomMax);
            StreamConfigurationMap map = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            int[] chosen = map == null ? null : SilentShot.sizes(list(map.getOutputSizes(SurfaceTexture.class)), list(map.getOutputSizes(ImageFormat.JPEG)));
            if (chosen == null) { fail("이 카메라는 사진 크기를 알려 주지 않아요."); return; }
            size = new Size(chosen[0], chosen[1]);
            boolean swapped = SilentShot.swapped(target.getDisplay() == null ? 0 : target.getDisplay().getRotation(), sensor);
            listener.shape(size.getWidth(), size.getHeight(), swapped);
            SurfaceTexture texture = target.getSurfaceTexture();
            if (texture == null) return;
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            Surface surface = new Surface(texture);
            previewSurface = surface;
            ImageReader photos = ImageReader.newInstance(chosen[2], chosen[3], ImageFormat.JPEG, 2);
            photos.setOnImageAvailableListener(this::save, worker);
            reader = photos;
            transform(target);
            boolean canFlip = other != null && !other.equals(id);
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice camera) {
                    if (stopped || view != target) { camera.close(); return; }
                    device = camera;
                    try {
                        camera.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                            List.of(new OutputConfiguration(surface), new OutputConfiguration(photos.getSurface())), onWorker,
                            new CameraCaptureSession.StateCallback() {
                                @Override public void onConfigured(CameraCaptureSession configured) {
                                    if (device != camera) { configured.close(); return; }
                                    session = configured;
                                    if (repeat()) main.post(() -> { if (!stopped) listener.ready(front, canFlip, zoom); });
                                }
                                @Override public void onConfigureFailed(CameraCaptureSession configured) { fail("카메라 화면을 열지 못했어요."); }
                            }));
                    } catch (CameraAccessException | RuntimeException e) { fail("카메라 화면을 열지 못했어요."); }
                }
                @Override public void onDisconnected(CameraDevice camera) { camera.close(); if (device == camera) { device = null; fail("다른 앱이 카메라를 가져갔어요."); } }
                @Override public void onError(CameraDevice camera, int error) {
                    camera.close(); if (device == camera) device = null;
                    fail(error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE ? "다른 앱이 카메라를 쓰고 있어요." : error == ERROR_CAMERA_DISABLED ? "이 휴대폰에서 카메라가 막혀 있어요." : "카메라를 열지 못했어요 (" + error + ").");
                }
            }, worker);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) { fail("카메라를 열지 못했어요."); }
    }
    /** The preview, again with the zoom now (camera thread). */
    private boolean repeat() {
        CameraCaptureSession s = session; CameraDevice d = device; Surface surface = previewSurface;
        if (s == null || d == null || surface == null) return false;
        try {
            CaptureRequest.Builder request = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            request.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom);
            s.setRepeatingRequest(request.build(), null, worker);
            return true;
        } catch (CameraAccessException | RuntimeException e) { fail("카메라 화면을 시작하지 못했어요."); return false; }
    }
    private static int[][] list(Size[] sizes) {
        int[][] out = new int[sizes == null ? 0 : sizes.length][];
        for (int i = 0; i < out.length; i++) out[i] = new int[]{sizes[i].getWidth(), sizes[i].getHeight()};
        return out;
    }
    /** The back camera (or the front one when asked); any camera when the phone has only the other kind. */
    private static String pick(CameraManager manager, boolean front) throws CameraAccessException {
        String any = null; int wanted = front ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
        for (String id : manager.getCameraIdList()) {
            Integer facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == wanted) return id;
            if (any == null) any = id;
        }
        return front ? null : any;
    }

    /** The photo's bytes into the camera roll (camera thread). */
    private void save(ImageReader from) {
        byte[] jpeg;
        try (Image image = from.acquireNextImage()) {
            if (image == null) return;
            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            jpeg = new byte[buffer.remaining()];
            buffer.get(jpeg);
        } catch (RuntimeException gone) { shooting = false; return; }
        shooting = false;
        LocalDateTime now = LocalDateTime.now();
        String second = now.withNano(0).toString();
        secondCount = second.equals(lastSecond) ? secondCount + 1 : 1; lastSecond = second;
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, SilentShot.fileName(now, secondCount));
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, SilentShot.FOLDER);
        values.put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis());
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri photo = null;
        try {
            photo = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
            if (photo == null) { fail("사진을 저장하지 못했어요."); return; }
            try (OutputStream out = resolver.openOutputStream(photo)) {
                if (out == null) throw new java.io.IOException("no stream");
                out.write(jpeg);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(photo, done, null, null);
            Uri saved = photo;
            main.post(() -> listener.saved(saved));
        } catch (Exception e) {
            if (photo != null) try { resolver.delete(photo, null, null); } catch (RuntimeException ignored) {}
            fail("사진을 저장하지 못했어요 · " + e.getClass().getSimpleName());
        }
    }

    /**
     * Turns the preview upright when the screen is sideways (the camera already turns it for the phone's own way), filling the
     * view; the view itself has the preview's shape (shape()).
     */
    private void transform(TextureView target) {
        if (size == null || target.getDisplay() == null) return;
        int rotation = target.getDisplay().getRotation(), width = target.getWidth(), height = target.getHeight();
        if (width <= 0 || height <= 0) return;
        Matrix matrix = new Matrix();
        RectF viewRect = new RectF(0, 0, width, height), bufferRect = new RectF(0, 0, size.getHeight(), size.getWidth());
        float centerX = viewRect.centerX(), centerY = viewRect.centerY();
        if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY());
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL);
            float scale = Math.max((float) height / size.getHeight(), (float) width / size.getWidth());
            matrix.postScale(scale, scale, centerX, centerY);
            matrix.postRotate(90 * (rotation - 2), centerX, centerY);
        } else if (rotation == Surface.ROTATION_180) matrix.postRotate(180, centerX, centerY);
        target.setTransform(matrix);
    }
    private void fail(String reason) { main.post(() -> { if (!stopped) listener.failed(reason); }); }
}
