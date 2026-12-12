import dev.jun.gyeot.core.SilentShot;
import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * 무음카메라's rules (core/SilentShot): the sizes asked of the camera, how the photo is turned, how the preview's box is shaped,
 * the zoom, the file name. Run: javac -d out -sourcepath app/src/main/java tools/SilentShotRegression.java && java -ea -cp out SilentShotRegression
 */
public final class SilentShotRegression {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }
    private static void same(Object want, Object got, String what) { check(java.util.Objects.equals(want, got), what + ": want " + want + ", got " + got); }

    public static void main(String[] args) {
        // A Galaxy's back camera: previews up to 4K and many shapes, photos 4:3, 16:9, 1:1 and smaller.
        int[][] previews = {{3840, 2160}, {1920, 1440}, {1920, 1080}, {1440, 1080}, {1280, 960}, {1280, 720}, {1088, 1088}, {640, 480}, {320, 240}};
        int[][] photos = {{4000, 3000}, {4000, 2252}, {2992, 2992}, {3264, 2448}, {1920, 1080}, {640, 480}};
        same("[1440, 1080, 4000, 3000]", Arrays.toString(SilentShot.sizes(previews, photos)), "the largest 4:3 photo and the largest 4:3 preview within 1920×1080");
        // No 4:3 photo: the largest of all, and a preview of its shape.
        same("[1920, 1080, 4000, 2252]", Arrays.toString(SilentShot.sizes(previews, new int[][]{{4000, 2252}, {1920, 1080}})), "16:9 photo, 16:9 preview");
        // No preview of the photo's shape within the limit: the closest shape (then the larger one).
        same("[1280, 720, 4000, 3000]", Arrays.toString(SilentShot.sizes(new int[][]{{3840, 2160}, {1280, 720}, {1088, 1088}}, photos)), "closest shape within 1920×1080");
        // Only previews larger than the limit: the smallest offered.
        same("[2560, 1920, 4000, 3000]", Arrays.toString(SilentShot.sizes(new int[][]{{3840, 2880}, {2560, 1920}}, photos)), "the smallest when none fits");
        // A front camera, sizes given tall (some report them so): still read by shape.
        same("[960, 1280, 3000, 4000]", Arrays.toString(SilentShot.sizes(new int[][]{{960, 1280}, {720, 1280}}, new int[][]{{3000, 4000}, {2252, 4000}})), "tall sizes");
        check(SilentShot.sizes(new int[0][], photos) == null, "no preview size");
        check(SilentShot.sizes(previews, new int[0][]) == null, "no photo size");
        check(SilentShot.sizes(previews, new int[][]{{0, 0}, null}) == null, "nonsense photo sizes");
        check(SilentShot.sizes(null, photos) == null && SilentShot.sizes(previews, null) == null, "nothing offered");

        // The photo's turn (JPEG_ORIENTATION): Camera2's own formula.
        same(90, SilentShot.orientation(90, false, 0), "back camera, phone upright");
        same(180, SilentShot.orientation(90, false, 90), "back camera, turned right");
        same(0, SilentShot.orientation(90, false, 270), "back camera, turned left");
        same(270, SilentShot.orientation(90, false, 180), "back camera, upside down");
        same(270, SilentShot.orientation(270, true, 0), "front camera, upright");
        same(180, SilentShot.orientation(270, true, 90), "front camera, turned right: the other way");
        same(0, SilentShot.orientation(270, true, 270), "front camera, turned left");
        same(90, SilentShot.orientation(90, false, -1), "lying flat: as upright");
        same(90, SilentShot.orientation(90, false, 44), "44° is still upright");
        same(180, SilentShot.orientation(90, false, 46), "46° is turned");
        same(90, SilentShot.orientation(90, false, 359), "359° is upright");

        // The preview's box: tall for a sideways sensor on an upright screen, and back again when the screen is turned.
        check(SilentShot.swapped(0, 90) && SilentShot.swapped(2, 270), "upright screen, sideways sensor: tall box");
        check(!SilentShot.swapped(1, 90) && !SilentShot.swapped(3, 270), "turned screen, sideways sensor: wide box");
        check(!SilentShot.swapped(0, 0) && SilentShot.swapped(1, 0), "a tablet's sensor sits the screen's way");

        // The zoom: kept inside what the camera can do.
        same(1f, SilentShot.zoom(0.2f, 1f, 8f), "not below the camera's least");
        same(0.6f, SilentShot.zoom(0.5f, 0.6f, 10f), "an ultra-wide's 0.6×");
        same(8f, SilentShot.zoom(20f, 1f, 8f), "not past the most");
        same(2.5f, SilentShot.zoom(2.5f, 1f, 8f), "in between, as asked");
        same(1f, SilentShot.zoom(3f, 0f, 0f), "a camera that says nothing: 1×");
        same(1f, SilentShot.zoom(Float.NaN, 1f, 8f), "nonsense: the least");
        same("1×", SilentShot.zoomLabel(1f), "1×");
        same("2.5×", SilentShot.zoomLabel(2.46f), "2.5×");
        same("0.6×", SilentShot.zoomLabel(0.6f), "0.6×");
        same("10×", SilentShot.zoomLabel(9.97f), "10×");

        // The file: like the phone camera's, marked silent; more in one second get _2, _3.
        LocalDateTime at = LocalDateTime.of(2026, 12, 10, 11, 30, 45);
        same("20261210_113045_silent.jpg", SilentShot.fileName(at, 1), "file name");
        same("20261210_113045_silent_2.jpg", SilentShot.fileName(at, 2), "second photo in the same second");
        same("DCIM/Camera", SilentShot.FOLDER, "the camera roll");
        System.out.println("SilentShotRegression: " + passed + " passed");
    }
}
