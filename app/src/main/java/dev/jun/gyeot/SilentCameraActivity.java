package dev.jun.gyeot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Size;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.OrientationEventListener;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.jun.gyeot.core.SilentShot;

/**
 * 무음카메라 (준, 2026-12-10: "녹화하기 녹음하기 바로가기 카메라모양 아이콘에 내 휴대폰 앱 카메라와 무음카메라도 팝업아이콘으로
 * 뜨게 추가해줘"): the home screen's 녹화·녹음 satellite opens it. A plain camera that plays no shutter sound: the preview, the
 * shutter (or a volume key), the last photo (a tap opens it in the gallery) and the other camera. Two fingers zoom, a tap on the
 * zoom puts it back to 1×. Photos go into the camera roll (DCIM/Camera, the gallery's 카메라 album). The camera is open only while
 * this screen is in front.
 */
public final class SilentCameraActivity extends Activity implements SilentCamera.Listener {
    private static final int ASK_CAMERA = 41;
    private SilentCamera camera;
    private TextureView preview;
    private FitBox box;
    private View flash;
    private ImageView last, flip;
    private TextView status, zoomChip;
    private View shutter;
    private Uri lastPhoto;
    private OrientationEventListener turned;
    private boolean asked, resumed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Ui ui = new Ui(this);
        getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
        });

        // The preview, as large as it fits between the top line and the buttons, in the photo's shape; the flash over it.
        box = new FitBox(this);
        preview = new TextureView(this);
        box.addView(preview, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        flash = new View(this); flash.setBackgroundColor(Color.WHITE); flash.setAlpha(0f); flash.setClickable(false);
        box.addView(flash, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        FrameLayout.LayoutParams boxAt = new FrameLayout.LayoutParams(-1, -1);
        boxAt.topMargin = ui.dp(48); boxAt.bottomMargin = ui.dp(132);
        root.addView(box, boxAt);
        ScaleGestureDetector pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { if (camera != null) { camera.zoomBy(d.getScaleFactor()); showZoom(); } return true; }
        });
        box.setOnTouchListener((v, e) -> { pinch.onTouchEvent(e); return true; });

        // Top: ✕ and the name.
        FrameLayout top = new FrameLayout(this);
        ImageView close = new ImageView(this); close.setImageResource(R.drawable.ic_close); close.setScaleType(ImageView.ScaleType.CENTER);
        close.setContentDescription("닫기"); close.setOnClickListener(v -> finish()); close.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff), null, null));
        top.addView(close, new FrameLayout.LayoutParams(ui.dp(44), ui.dp(44), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView name = new TextView(this); name.setText("무음카메라"); name.setTextColor(0xffffffff); name.setTextSize(15); name.setTypeface(Ui.weight(650));
        top.addView(name, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        zoomChip = new TextView(this); zoomChip.setTextColor(0xffffffff); zoomChip.setTextSize(13); zoomChip.setTypeface(Ui.weight(650)); zoomChip.setGravity(Gravity.CENTER);
        GradientDrawable chip = new GradientDrawable(); chip.setColor(0x55000000); chip.setCornerRadius(ui.dp(14)); chip.setStroke(ui.dp(1), 0x55ffffff); zoomChip.setBackground(chip);
        zoomChip.setPadding(ui.dp(10), 0, ui.dp(10), 0); zoomChip.setMinWidth(ui.dp(44)); zoomChip.setOnClickListener(v -> { if (camera != null) { camera.zoomBy(1f / camera.zoom()); showZoom(); } });
        zoomChip.setContentDescription("확대 1배로");
        FrameLayout.LayoutParams zoomAt = new FrameLayout.LayoutParams(-2, ui.dp(30), Gravity.END | Gravity.CENTER_VERTICAL); zoomAt.rightMargin = ui.dp(8);
        top.addView(zoomChip, zoomAt);
        root.addView(top, new FrameLayout.LayoutParams(-1, ui.dp(48), Gravity.TOP));

        // Bottom: the words of the moment, then the last photo · the shutter · the other camera.
        LinearLayout bottom = new LinearLayout(this); bottom.setOrientation(LinearLayout.VERTICAL); bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        status = new TextView(this); status.setTextColor(0xccffffff); status.setTextSize(12.5f); status.setGravity(Gravity.CENTER); status.setMaxLines(2);
        status.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        status.setText("셔터 소리 없이 찍어요 · 볼륨 키로도 찍어요");
        bottom.addView(status, new LinearLayout.LayoutParams(-1, ui.dp(36)));
        FrameLayout row = new FrameLayout(this);
        last = new ImageView(this); last.setScaleType(ImageView.ScaleType.CENTER_CROP); last.setClipToOutline(true);
        GradientDrawable thumb = new GradientDrawable(); thumb.setColor(0xff26262b); thumb.setCornerRadius(ui.dp(10)); thumb.setStroke(ui.dp(1), 0x44ffffff); last.setBackground(thumb);
        last.setContentDescription("마지막 사진"); last.setEnabled(false); last.setOnClickListener(v -> openLast());
        FrameLayout.LayoutParams lastAt = new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), Gravity.START | Gravity.CENTER_VERTICAL); lastAt.leftMargin = ui.dp(28);
        row.addView(last, lastAt);
        shutter = new View(this);
        GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(0xffffffff); ring.setStroke(ui.dp(5), 0xff8e8e93);
        shutter.setBackground(ring); shutter.setContentDescription("찍기"); shutter.setOnClickListener(v -> shoot());
        row.addView(shutter, new FrameLayout.LayoutParams(ui.dp(68), ui.dp(68), Gravity.CENTER));
        flip = new ImageView(this); flip.setImageResource(R.drawable.ic_flip_camera); flip.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable round = new GradientDrawable(); round.setShape(GradientDrawable.OVAL); round.setColor(0x33ffffff); flip.setBackground(round);
        flip.setContentDescription("앞 카메라로"); flip.setOnClickListener(v -> { if (camera != null) { camera.flip(); flip.setEnabled(false); } });
        FrameLayout.LayoutParams flipAt = new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), Gravity.END | Gravity.CENTER_VERTICAL); flipAt.rightMargin = ui.dp(28);
        row.addView(flip, flipAt);
        bottom.addView(row, new LinearLayout.LayoutParams(-1, ui.dp(84)));
        root.addView(bottom, new FrameLayout.LayoutParams(-1, ui.dp(132), Gravity.BOTTOM));

        setContentView(root); root.requestApplyInsets();
        camera = new SilentCamera(this, this);
        turned = new OrientationEventListener(this) { @Override public void onOrientationChanged(int angle) { if (camera != null) camera.held(angle); } };
        zoomChip.setVisibility(View.GONE);
    }

    @Override protected void onResume() {
        super.onResume(); resumed = true;
        if (turned.canDetectOrientation()) turned.enable();
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camera.attach(preview);
        else if (!asked) { asked = true; requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_CAMERA); }
        else needPermission();
    }
    @Override protected void onPause() { resumed = false; turned.disable(); camera.detach(); super.onPause(); }
    @Override protected void onDestroy() { camera.stop(); super.onDestroy(); }
    @Override public void onConfigurationChanged(Configuration changed) {
        super.onConfigurationChanged(changed);
        // Turned or folded: the camera is opened again for the new screen (its preview's shape follows the screen's way).
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED && resumed) { camera.detach(); camera.attach(preview); }
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != ASK_CAMERA) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) camera.attach(preview); else needPermission();
    }
    /** The volume keys take a photo too (as the phone camera's do); held down, one photo. */
    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_CAMERA) { if (event.getRepeatCount() == 0) shoot(); return true; }
        return super.onKeyDown(key, event);
    }
    @Override public boolean onKeyUp(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_CAMERA) return true;
        return super.onKeyUp(key, event);
    }

    private void needPermission() {
        boolean again = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
        status.setText(again ? "카메라를 허용해야 찍을 수 있어요 · 여기를 눌러 허용" : "카메라가 허용되지 않았어요 · 여기를 눌러 앱 설정에서 허용");
        status.setTextColor(0xffffd479);
        status.setOnClickListener(v -> {
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_CAMERA);
            else try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))); } catch (RuntimeException none) { /* no settings screen */ }
        });
    }
    private void shoot() {
        if (camera == null || !camera.shoot()) return;
        shutter.animate().scaleX(.88f).scaleY(.88f).setDuration(70).withEndAction(() -> shutter.animate().scaleX(1f).scaleY(1f).setDuration(110)).start();
    }
    private void showZoom() {
        if (camera == null) return;
        zoomChip.setText(SilentShot.zoomLabel(camera.zoom()));
    }
    private void openLast() {
        if (lastPhoto == null) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(lastPhoto, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (RuntimeException none) { status.setText("사진을 열 앱이 없어요 · 갤러리의 카메라 앨범에 있어요"); }
    }

    // ── What the camera says ──────────────────────

    @Override public void shape(int width, int height, boolean swapped) { box.aspect(swapped ? (float) height / width : (float) width / height); }
    @Override public void ready(boolean front, boolean canFlip, float zoom) {
        flip.setEnabled(true); flip.setVisibility(canFlip ? View.VISIBLE : View.INVISIBLE);
        flip.setContentDescription(front ? "뒤 카메라로" : "앞 카메라로");
        zoomChip.setVisibility(View.VISIBLE); showZoom();
        status.setOnClickListener(null);
        if (lastPhoto == null) { status.setTextColor(0xccffffff); status.setText("셔터 소리 없이 찍어요 · 볼륨 키로도 찍어요"); }
    }
    @Override public void taken() {
        flash.animate().cancel(); flash.setAlpha(.7f);
        flash.animate().alpha(0f).setDuration(180).start();
    }
    @Override public void saved(Uri photo) {
        lastPhoto = photo; last.setEnabled(true);
        status.setTextColor(0xccffffff); status.setText("저장했어요 · 갤러리의 카메라 앨범");
        new Thread(() -> {
            Bitmap small = null;
            try { small = getContentResolver().loadThumbnail(photo, new Size(160, 160), null); } catch (Exception ignored) { /* no thumbnail: the box stays */ }
            Bitmap shown = small;
            if (shown != null) runOnUiThread(() -> { if (photo.equals(lastPhoto) && !isFinishing()) last.setImageBitmap(shown); });
        }, "silent-camera-thumb").start();
    }
    @Override public void failed(String reason) {
        flip.setEnabled(true);
        status.setTextColor(0xffffd479); status.setText(reason);
    }

    /** The preview's box: as large as fits in the space, in the photo's shape (width ÷ height), in the middle. */
    static final class FitBox extends FrameLayout {
        private float aspect;
        FitBox(android.content.Context c) { super(c); }
        void aspect(float value) { if (Math.abs(value - aspect) > 0.001f) { aspect = value; requestLayout(); } }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(w, h);
            int cw = w, ch = h;
            if (aspect > 0 && w > 0 && h > 0) { if ((float) w / h > aspect) cw = Math.round(h * aspect); else ch = Math.round(w / aspect); }
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
    }
}
