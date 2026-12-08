package dev.jun.gyeot;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.ScreenView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import dev.jun.gyeot.KakaoDeskLog.State;

/**
 * A one-shot picture the user asked for on the desk: a photo bubble of the open room, or the Kakao screen as it is (a photo
 * opened large in Kakao's viewer, a chat with pictures; 준: "카톡 대화방에 올라온 이미지는 분석이 안돼", "휴대폰 화면보기로 해도되고").
 * KakaoTalk's own window first (the desk is not in it). When Android will not give that window (Samsung returns an internal
 * error or a wrong window for some), the whole display as 화면 보기 takes it, with the desk made see-through for that frame,
 * then only KakaoTalk's part is kept. Nothing is captured unless the user tapped; nothing is kept on the phone.
 */
final class KakaoDeskPhoto {
    private KakaoDeskPhoto() {}
    /** The longer side a picture is sent at, as 퍼레's photos (enough to read a menu or a screenshot's words). */
    static final int SIDE = dev.jun.gyeot.core.BuddyPicture.SIDE;
    /** How long the desk stays see-through before the display is taken (one frame is drawn without it). */
    static final int VEIL_MS = 140;

    static boolean attachment(String type, String id, CharSequence description) {
        if (!(type.endsWith("ImageView") || type.endsWith("PhotoView"))) return false;
        String name = id == null ? "" : id.substring(id.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.matches(".*(?:profile|avatar|sender|thumbnail_profile|emoji|emoticon|sticker|icon|button|video|link|ogimage|scrap).*")) return false;
        String label = description == null ? "" : description.toString().strip();
        return name.matches("(?:(?:chat|message|bubble|item)_)?(?:photo|image)(?:_view|_thumbnail|_thumb|_content)?")
            || label.matches("(?i)(?:사진|이미지|photo|image)(?:\\s*[0-9]+(?:/[0-9]+)?)?");
    }

    /** The one photo of the page that is this message; null when none or several (two photos with the same name and row). */
    static KakaoChatScreen.Photo find(KakaoChatScreen.Page p, Message target) {
        KakaoChatScreen.Photo found = null;
        for (var photo : p.photos()) if (photo.message().equals(target)) {
            if (found != null) return null;
            found = photo;
        }
        return found;
    }
    /**
     * The nth (from the top) of the photos equal to this message, when the page shows exactly as many as were read: several
     * photos sent at once share Kakao's name and row, and are told apart by their order (each is still checked by sight).
     */
    static KakaoChatScreen.Photo find(KakaoChatScreen.Page p, Message target, int nth, int count) {
        if (count <= 1) return find(p, target);
        List<KakaoChatScreen.Photo> same = new ArrayList<>();
        for (var photo : p.photos()) if (photo.message().equals(target)) same.add(photo);
        if (same.size() != count || nth < 0 || nth >= count) return null;
        same.sort(Comparator.comparingInt((KakaoChatScreen.Photo ph) -> ph.screen().top).thenComparingInt(ph -> ph.screen().left));
        return same.get(nth);
    }
    private static boolean samePhotoPage(KakaoChatScreen.Page origin, KakaoChatScreen.Page page) {
        if (origin == null || page == null) return false;
        return origin.sameRoom(page) || (origin.room().isEmpty() && page.room().isEmpty() && origin.window() == page.window()
            && origin.list().equals(page.list()) && origin.messages().equals(page.messages()) && origin.photos().equals(page.photos()));
    }

    /** The picture, or null with what to tell the user, its state, and how it was taken ("" for KakaoTalk's window). */
    interface Preview { void accept(Bitmap image, String detail, State state); }
    /** Hides (true) and shows again (false) the desk's own windows, so a display picture never has the desk in it. */
    interface Veil { void set(boolean hidden); }
    /** Takes window (or the whole display when window < 0) and hands a software bitmap on the main thread, or a failure code. */
    interface Camera { void take(PhoneService service, int window, Consumer<Bitmap> shot, IntConsumer failed); }
    static Camera camera = KakaoDeskPhoto::shoot;
    /** Code for "Android threw instead of answering" (no capture capability, a window that went away). */
    static final int THREW = -1;

    private static void shoot(PhoneService service, int window, Consumer<Bitmap> shot, IntConsumer failed) {
        var callback = new AccessibilityService.TakeScreenshotCallback() {
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                try (var buffer = result.getHardwareBuffer()) {
                    Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (hardware == null) { failed.accept(1); return; }
                    try { shot.accept(hardware.copy(Bitmap.Config.ARGB_8888, false)); } finally { hardware.recycle(); }
                } catch (RuntimeException unread) { failed.accept(1); }
            }
            @Override public void onFailure(int code) { failed.accept(code); }
        };
        try {
            if (window >= 0) service.takeScreenshotOfWindow(window, service.getMainExecutor(), callback);
            else service.takeScreenshot(Display.DEFAULT_DISPLAY, service.getMainExecutor(), callback);
        } catch (RuntimeException refused) { failed.accept(THREW); }
    }

    /**
     * KakaoTalk's window, then (any failure but a secure window: the app asked for it) the display with the desk hidden. done
     * gets the whole picture and whether it is the display's (so the caller crops with screen, not window, bounds).
     */
    private interface Shot { void accept(Bitmap image, boolean display, String how); }
    private static void take(PhoneService service, int window, Veil veil, BooleanSupplier active, Shot done, Preview failed) {
        if (window < 0) { display(service, veil, active, done, failed, "카톡 창 번호 없음 → 휴대폰 화면 캡처"); return; }
        camera.take(service, window, image -> {
            if (!active.getAsBoolean()) { image.recycle(); return; }
            done.accept(image, false, "");
        }, code -> {
            if (!active.getAsBoolean()) return;
            if (code == 6) { failed.accept(null, ScreenView.failure(code), State.BLOCKED); return; }
            display(service, veil, active, done, failed, "카톡 창 캡처 " + (code == THREW ? "거절" : "오류 " + code) + " → 휴대폰 화면 캡처");
        });
    }
    /** The display as 화면 보기 takes it, the desk see-through for that frame and shown again whatever happens. */
    private static void display(PhoneService service, Veil veil, BooleanSupplier active, Shot done, Preview failed, String how) {
        veil.set(true);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!active.getAsBoolean()) { veil.set(false); return; }
            camera.take(service, -1, image -> {
                veil.set(false);
                if (!active.getAsBoolean()) { image.recycle(); return; }
                done.accept(image, true, how);
            }, second -> {
                veil.set(false);
                if (active.getAsBoolean()) failed.accept(null, ScreenView.failure(second) + " · " + how, State.BLOCKED);
            });
        }, VEIL_MS);
    }

    static void preview(PhoneService service, KakaoChatScreen.Page origin, Message target, int nth, int count, BooleanSupplier active,
                        Veil veil, Preview done) {
        if (Build.VERSION.SDK_INT < 34) { done.accept(null, "사진 영역 미리보기는 Android 14 이상에서 사용할 수 있어요.", State.UNSUPPORTED); return; }
        if (!active.getAsBoolean()) return;
        var page = KakaoChatScreen.page(service);
        if (!samePhotoPage(origin, page) || SecurityWatch.paused(service)) { done.accept(null, "원래 채팅방과 화면 보기 상태를 확인해 주세요.", State.MOVED); return; }
        var selected = find(page, target, nth, count);
        if (target.row() < 0 && target.photoId().startsWith("visible:")) {
            var initial = find(origin, target, nth, count);
            if (initial == null || selected == null || !page.messages().equals(origin.messages()) || !initial.screen().equals(selected.screen())) {
                done.accept(null, "이 사진을 채팅방 화면에 보이게 한 뒤 다시 선택해 주세요.", State.NOT_VISIBLE); return;
            }
        }
        if (selected != null) { capture(service, page, selected, nth, count, active, veil, done); return; }
        if (!page.position(target.row())) { done.accept(null, "이 사진을 채팅방 화면에 보이게 한 뒤 다시 선택해 주세요.", State.NOT_VISIBLE); return; }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!active.getAsBoolean()) return;
            var shown = KakaoChatScreen.page(service);
            var photo = origin.sameRoom(shown) ? find(shown, target, nth, count) : null;
            if (photo == null) { done.accept(null, "선택한 사진의 위치를 확인하지 못했어요.", State.NOT_VISIBLE); return; }
            capture(service, shown, photo, nth, count, active, veil, done);
        }, 400);
    }

    static Bitmap crop(Bitmap source, Rect r) {
        if (r.width() < 12 || r.height() < 12 || !new Rect(0, 0, source.getWidth(), source.getHeight()).contains(r)) return null;
        Bitmap part = Bitmap.createBitmap(source, r.left, r.top, r.width(), r.height());
        try { return part.copy(Bitmap.Config.ARGB_8888, false); }
        finally { if (part != source) part.recycle(); }
    }
    /** Scaled so its longer side is at most SIDE; never scaled up. The source is kept. */
    static Bitmap fit(Bitmap source) {
        int w = source.getWidth(), h = source.getHeight(), side = Math.max(w, h);
        if (side <= SIDE) return source;
        return Bitmap.createScaledBitmap(source, Math.max(1, Math.round(w * (float) SIDE / side)), Math.max(1, Math.round(h * (float) SIDE / side)), true);
    }

    private static void capture(PhoneService service, KakaoChatScreen.Page page, KakaoChatScreen.Photo photo, int nth, int count,
                                BooleanSupplier active, Veil veil, Preview done) {
        take(service, page.window(), veil, active, (image, display, how) -> {
            try {
                var now = KakaoChatScreen.page(service);
                var match = samePhotoPage(page, now) ? find(now, photo.message(), nth, count) : null;
                if (SecurityWatch.paused(service) || match == null || !photo.screen().equals(match.screen())) {
                    done.accept(null, "사진 위치가 바뀌었어요. 다시 선택해 주세요.", State.MOVED); return;
                }
                Bitmap part = crop(image, display ? photo.screen() : photo.bounds());
                if (part == null) { done.accept(null, "사진이 온전히 보이도록 화면을 옮긴 뒤 다시 선택해 주세요.", State.NOT_VISIBLE); return; }
                Bitmap sent = fit(part); if (sent != part) part.recycle();
                done.accept(sent, how, State.DONE);
            } catch (RuntimeException gone) { done.accept(null, "사진 영역을 읽지 못했어요.", State.PREVIEW); }
            finally { image.recycle(); }
        }, done);
    }

    /**
     * The Kakao screen as the user sees it, the desk left out: a photo opened in Kakao's viewer, or a chat with its pictures.
     * Not sent when a password field or a sign-in code is on it (as 화면 보기 for the 디시전 judges).
     */
    static void screen(PhoneService service, Supplier<AccessibilityNodeInfo> front, BooleanSupplier active, Veil veil, Preview done) {
        if (Build.VERSION.SDK_INT < 34) { done.accept(null, "화면 분석은 Android 14 이상에서 사용할 수 있어요.", State.UNSUPPORTED); return; }
        if (!active.getAsBoolean()) return;
        AccessibilityNodeInfo root;
        try { root = front.get(); } catch (RuntimeException gone) { root = null; }
        if (root == null || !KakaoDeskCore.PKG.contentEquals(String.valueOf(root.getPackageName()))) {
            done.accept(null, "카톡 화면을 앞에 띄운 뒤 다시 눌러 주세요.", State.MOVED); return;
        }
        if (SecurityWatch.paused(service)) { done.accept(null, "보안 멈춤 중이라 화면을 보내지 않았어요.", State.MOVED); return; }
        if (secret(root)) { done.accept(null, "비밀번호나 인증번호가 보이는 화면이라 보내지 않았어요. 그 부분이 안 보이게 옮긴 뒤 다시 눌러 주세요.", State.BLOCKED); return; }
        Rect window = new Rect(); root.getBoundsInScreen(window);
        take(service, root.getWindowId(), veil, active, (image, display, how) -> {
            try {
                Bitmap part = display ? crop(image, clip(window, image)) : image.copy(Bitmap.Config.ARGB_8888, false);
                if (part == null) { done.accept(null, "카톡 화면을 읽지 못했어요.", State.PREVIEW); return; }
                Bitmap sent = fit(part); if (sent != part) part.recycle();
                done.accept(sent, how, State.DONE);
            } catch (RuntimeException gone) { done.accept(null, "카톡 화면을 읽지 못했어요.", State.PREVIEW); }
            finally { image.recycle(); }
        }, done);
    }
    private static Rect clip(Rect window, Bitmap image) {
        Rect r = new Rect(window);
        if (r.isEmpty() || !r.intersect(0, 0, image.getWidth(), image.getHeight())) r.set(0, 0, image.getWidth(), image.getHeight());
        return r;
    }
    /** A password field, or a sign-in code in words, anywhere on the screen. */
    static boolean secret(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>(); queue.add(root);
        for (int seen = 0; !queue.isEmpty() && seen < 900; seen++) {
            AccessibilityNodeInfo n = queue.removeFirst();
            if (n.isVisibleToUser()) {
                if (n.isPassword()) return true;
                String words = (n.getText() == null ? "" : n.getText()) + " " + (n.getContentDescription() == null ? "" : n.getContentDescription());
                if (words.toLowerCase(Locale.ROOT).matches("(?s).*(one.time.code|verification code|인증번호|인증 코드|복구 코드|recovery code).*")
                    || dev.jun.gyeot.core.SecretCodes.codeText(words)) return true;
            }
            for (int i = 0; i < n.getChildCount(); i++) { var child = n.getChild(i); if (child != null) queue.addLast(child); }
        }
        return false;
    }
}
