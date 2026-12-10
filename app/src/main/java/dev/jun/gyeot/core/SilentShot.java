package dev.jun.gyeot.core;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 무음카메라's rules, with no Android in them (준, 2026-12-10: "녹화하기 녹음하기 바로가기 카메라모양 아이콘에 내 휴대폰 앱 카메라와
 * 무음카메라도 팝업아이콘으로 뜨게 추가해줘"): which preview and photo sizes to ask the camera for, how the photo is turned, where it
 * is saved and under which name. The screen (SilentCameraActivity) takes the photo with Camera2 and plays no shutter sound: Camera2
 * itself makes none (only the old camera API and the phone's own camera app play one), so the app simply plays none.
 */
public final class SilentShot {
    private SilentShot() {}

    /** The photo's shape: 4:3, as the phone's camera takes it by default. */
    public static final double ASPECT = 4.0 / 3.0;
    /** The largest preview every camera streams beside a full-size photo (Camera2's PREVIEW size: 1920×1080). */
    static final int PREVIEW_LONG = 1920, PREVIEW_SHORT = 1080;
    /** Where the photos go: the camera roll, beside the phone camera's own (the gallery's 카메라 album). */
    public static final String FOLDER = "DCIM/Camera";

    /**
     * The sizes to ask for, from what the camera offers (each {width, height}, the sensor's way: wide): {preview width, preview
     * height, photo width, photo height}. The photo is the largest 4:3 one (the largest of all when none is 4:3); the preview is
     * the largest one of the photo's shape within 1920×1080, else the closest shape within it, else the smallest offered.
     * Null when the camera offers no photo size or no preview size.
     */
    public static int[] sizes(int[][] previews, int[][] photos) {
        if (previews == null || photos == null || previews.length == 0 || photos.length == 0) return null;
        int[] photo = null;
        for (int[] s : photos) if (valid(s) && shape(s, ASPECT) && (photo == null || area(s) > area(photo))) photo = s;
        if (photo == null) for (int[] s : photos) if (valid(s) && (photo == null || area(s) > area(photo))) photo = s;
        if (photo == null) return null;
        double want = (double) Math.max(photo[0], photo[1]) / Math.min(photo[0], photo[1]);
        int[] preview = null, near = null, smallest = null;
        for (int[] s : previews) {
            if (!valid(s)) continue;
            if (smallest == null || area(s) < area(smallest)) smallest = s;
            int lo = Math.min(s[0], s[1]), hi = Math.max(s[0], s[1]);
            if (hi > PREVIEW_LONG || lo > PREVIEW_SHORT) continue;
            if (shape(s, want)) { if (preview == null || area(s) > area(preview)) preview = s; }
            else if (near == null || Math.abs(ratio(s) - want) < Math.abs(ratio(near) - want)
                || Math.abs(ratio(s) - want) == Math.abs(ratio(near) - want) && area(s) > area(near)) near = s;
        }
        int[] p = preview != null ? preview : near != null ? near : smallest;
        if (p == null) return null;
        return new int[]{p[0], p[1], photo[0], photo[1]};
    }
    private static boolean valid(int[] s) { return s != null && s.length >= 2 && s[0] > 0 && s[1] > 0; }
    private static long area(int[] s) { return (long) s[0] * s[1]; }
    private static double ratio(int[] s) { return (double) Math.max(s[0], s[1]) / Math.min(s[0], s[1]); }
    private static boolean shape(int[] s, double want) { return Math.abs(ratio(s) - want) < 0.01; }

    /**
     * How the camera turns the photo (Camera2's JPEG_ORIENTATION) for the way the phone is held: device is the angle
     * OrientationEventListener gives (0–359, or -1 when the phone lies flat: then as held upright), sensor the camera's
     * SENSOR_ORIENTATION. A front camera turns the other way.
     */
    public static int orientation(int sensor, boolean front, int device) {
        int held = device < 0 ? 0 : ((device + 45) / 90 * 90) % 360;
        if (front) held = -held;
        return ((sensor + held) % 360 + 360) % 360;
    }

    /**
     * Whether the preview is shown sideways to the camera's frames: the screen turned (display rotation 0–3, as Surface
     * gives it) against how the sensor sits. Then the box on screen is tall for a wide frame.
     */
    public static boolean swapped(int displayRotation, int sensor) {
        boolean upright = displayRotation == 0 || displayRotation == 2;
        boolean sideways = sensor == 90 || sensor == 270;
        return upright == sideways;
    }

    /** The zoom asked for, kept inside what the camera can do (Camera2's CONTROL_ZOOM_RATIO_RANGE; 1–1 when it says nothing). */
    public static float zoom(float asked, float min, float max) {
        if (!(min > 0) || !(max >= min)) { min = 1f; max = 1f; }
        if (Float.isNaN(asked)) return min;
        return Math.max(min, Math.min(max, asked));
    }
    /** The zoom as the screen says it: "1×", "2.5×", "0.6×". */
    public static String zoomLabel(float zoom) {
        float r = Math.round(zoom * 10f) / 10f;
        return (r == Math.rint(r) ? String.valueOf((int) r) : String.valueOf(r)) + "×";
    }

    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    /** The photo's file name: like the phone camera's (20261210_113045.jpg) with _silent, and _2, _3 … for more in one second. */
    public static String fileName(LocalDateTime at, int sameSecond) {
        return NAME.format(at) + "_silent" + (sameSecond > 1 ? "_" + sameSecond : "") + ".jpg";
    }
}
