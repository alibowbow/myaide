package dev.jun.gyeot;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.ScreenView;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import dev.jun.gyeot.KakaoDeskLog.State;

/** A one-shot preview of a user-selected photo bubble, captured from the Kakao window only. */
final class KakaoDeskPhoto {
    private KakaoDeskPhoto() {}
    static boolean attachment(String type, String id, CharSequence description) {
        if (!(type.endsWith("ImageView") || type.endsWith("PhotoView"))) return false;
        String name = id == null ? "" : id.substring(id.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.matches(".*(?:profile|avatar|sender|thumbnail_profile|emoji|emoticon|sticker|icon|button|video|link|ogimage|scrap).*")) return false;
        String label = description == null ? "" : description.toString().strip();
        return name.matches("(?:(?:chat|message|bubble|item)_)?(?:photo|image)(?:_view|_thumbnail|_thumb|_content)?")
            || label.matches("(?i)(?:사진|이미지|photo|image)(?:\\s*[0-9]+(?:/[0-9]+)?)?");
    }

    static KakaoChatScreen.Photo find(KakaoChatScreen.Page p, Message target) {
        KakaoChatScreen.Photo found = null;
        for (var photo : p.photos()) if (photo.message().equals(target)) {
            if (found != null) return null;
            found = photo;
        }
        return found;
    }
    private static boolean samePhotoPage(KakaoChatScreen.Page origin, KakaoChatScreen.Page page) {
        if (origin == null || page == null) return false;
        return origin.sameRoom(page) || (origin.room().isEmpty() && page.room().isEmpty() && origin.window() == page.window()
            && origin.list().equals(page.list()) && origin.messages().equals(page.messages()) && origin.photos().equals(page.photos()));
    }
    interface Preview { void accept(Bitmap image, String detail, State state); }
    static void preview(PhoneService service, KakaoChatScreen.Page origin, Message target, BooleanSupplier active,
                        Preview done) {
        if (Build.VERSION.SDK_INT < 34) { done.accept(null, "사진 영역 미리보기는 Android 14 이상에서 사용할 수 있어요.", State.UNSUPPORTED); return; }
        if (!active.getAsBoolean()) return;
        var page = KakaoChatScreen.page(service);
        if (!samePhotoPage(origin, page) || SecurityWatch.paused(service)) { done.accept(null, "원래 채팅방과 화면 보기 상태를 확인해 주세요.", State.MOVED); return; }
        var selected = find(page, target);
        if (target.row() < 0 && target.photoId().startsWith("visible:")) {
            var initial = find(origin, target);
            if (initial == null || selected == null || !page.messages().equals(origin.messages()) || !initial.bounds().equals(selected.bounds())) {
                done.accept(null, "이 사진을 채팅방 화면에 보이게 한 뒤 다시 선택해 주세요.", State.NOT_VISIBLE); return;
            }
        }
        if (selected != null) { capture(service, page, selected, active, done); return; }
        if (!page.position(target.row())) { done.accept(null, "이 사진을 채팅방 화면에 보이게 한 뒤 다시 선택해 주세요.", State.NOT_VISIBLE); return; }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (!active.getAsBoolean()) return;
            var shown = KakaoChatScreen.page(service);
            var photo = origin.sameRoom(shown) ? find(shown, target) : null;
            if (photo == null) { done.accept(null, "선택한 사진의 위치를 확인하지 못했어요.", State.NOT_VISIBLE); return; }
            capture(service, shown, photo, active, done);
        }, 400);
    }

    static Bitmap crop(Bitmap source, Rect r) {
        if (r.width() < 12 || r.height() < 12 || !new Rect(0, 0, source.getWidth(), source.getHeight()).contains(r)) return null;
        Bitmap part = Bitmap.createBitmap(source, r.left, r.top, r.width(), r.height());
        try { return part.copy(Bitmap.Config.ARGB_8888, false); }
        finally { if (part != source) part.recycle(); }
    }

    private static void capture(PhoneService service, KakaoChatScreen.Page page, KakaoChatScreen.Photo photo,
                                BooleanSupplier active, Preview done) {
        try {
            service.takeScreenshotOfWindow(page.window(), service.getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult shot) {
                    try (var buffer = shot.getHardwareBuffer()) {
                        if (!active.getAsBoolean()) return;
                        var now = KakaoChatScreen.page(service);
                        var match = samePhotoPage(page, now) ? find(now, photo.message()) : null;
                        if (SecurityWatch.paused(service) || match == null || !photo.bounds().equals(match.bounds())) {
                            done.accept(null, "사진 위치가 바뀌었어요. 다시 선택해 주세요.", State.MOVED); return;
                        }
                        Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, shot.getColorSpace());
                        if (hardware == null) { done.accept(null, "사진을 읽을 수 없어요.", State.PREVIEW); return; }
                        Rect r = photo.bounds();
                        try {
                            Bitmap part = crop(hardware, r);
                            if (part == null) done.accept(null, "사진이 온전히 보이도록 화면을 옮긴 뒤 다시 선택해 주세요.", State.NOT_VISIBLE);
                            else done.accept(part, "", State.DONE);
                        } finally { hardware.recycle(); }
                    } catch (RuntimeException gone) { if (active.getAsBoolean()) done.accept(null, "사진 영역을 읽지 못했어요.", State.PREVIEW); }
                }
                @Override public void onFailure(int code) { if (active.getAsBoolean()) done.accept(null, ScreenView.failure(code), State.BLOCKED); }
            });
        } catch (RuntimeException blocked) { done.accept(null, "카톡이 이 창의 사진 미리보기를 허용하지 않아요.", State.BLOCKED); }
    }
}
