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
        } catch (SecurityException denied) { failed.accept(AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS); }
        catch (RuntimeException refused) { failed.accept(THREW); }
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
            if (denied(code)) { failed.accept(null, ScreenView.failure(code), State.BLOCKED); return; }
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
        return fit(source, SIDE);
    }
    static Bitmap fit(Bitmap source, int limit) {
        int w = source.getWidth(), h = source.getHeight(), side = Math.max(w, h);
        if (side <= limit) return source;
        return Bitmap.createScaledBitmap(source, Math.max(1, Math.round(w * (float) limit / side)), Math.max(1, Math.round(h * (float) limit / side)), true);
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
        frame(service, front, active, veil, false, (image, page, detail, state) -> done.accept(image, detail, state));
    }

    interface Frame { void accept(Bitmap image, KakaoChatScreen.Page page, String detail, State state); }

    private static final String PAUSED = "들퍼레 자동화가 일시 중지돼 있어요. 휴대폰 보안에서 ‘들퍼레 자동화 재개’를 눌러 주세요.";
    private static final String PROTECTED = "읽을 영역에 비밀번호 입력칸이나 인증 정보가 보여서 중단했어요.";

    private record Region(KakaoChatScreen.Page page, AccessibilityNodeInfo node) {}
    private static Region region(AccessibilityNodeInfo root,boolean conversation,Rect selection) {
        if (!conversation) return new Region(null,root);
        var scan=new KakaoChatScreen.Scan();
        var page=KakaoChatScreen.read(root,scan,false);
        var pane=page==null?scan.editorPane:page.list();
        if (page==null && (scan.ambiguous || scan.lists>0 && root.equals(pane))) pane=null;
        return new Region(page,selection!=null?root:pane);
    }

    /** Capture once. Resolve the transcript and its words against that same frame, before downsampling. */
    static void frame(PhoneService service, Supplier<AccessibilityNodeInfo> front, BooleanSupplier active, Veil veil,
                      boolean conversation, Frame done) {
        frame(service,front,active,veil,conversation,null,done);
    }

    static void frame(PhoneService service, Supplier<AccessibilityNodeInfo> front, BooleanSupplier active, Veil veil,
                      boolean conversation, Rect selection, Frame done) {
        if (Build.VERSION.SDK_INT < 34) { done.accept(null, null, "화면 분석은 Android 14 이상에서 사용할 수 있어요.", State.UNSUPPORTED); return; }
        if (!active.getAsBoolean()) return;
        var root = front.get();
        if (!kakao(root)) { done.accept(null, null, "카톡 화면을 앞에 띄운 뒤 다시 눌러 주세요.", State.MOVED); return; }
        if (SecurityWatch.paused(service)) { done.accept(null, null, PAUSED, State.BLOCKED); return; }
        int window = root.getWindowId();
        var initial=region(root,conversation,selection);
        var page=initial.page();
        var region=initial.node();
        if (region==null) { done.accept(null,null,"열린 대화 영역을 확인할 수 없어요. 대화방을 열거나 ‘영역 선택’을 눌러 주세요.",State.NOT_VISIBLE); return; }
        Rect screenBounds = bounds(region);
        Rect local = new Rect();
        region.getBoundsInWindow(local);
        if (local.isEmpty()) {
            Rect windowBounds = bounds(root);
            local.set(screenBounds); local.offset(-windowBounds.left, -windowBounds.top);
        }
        Rect windowBounds=bounds(root);
        if (selection!=null) {
            if (!windowBounds.contains(selection)) { done.accept(null,null,"카톡 창 안에서 영역을 선택해 주세요.",State.NOT_VISIBLE); return; }
            // Local offset comes from the root; both corners of the drag are in display coordinates.
            local.offset(selection.left-windowBounds.left,selection.top-windowBounds.top);
            local.right=local.left+selection.width(); local.bottom=local.top+selection.height();
            screenBounds.set(selection);
        }
        Rect protectedArea=conversation?screenBounds:null;
        if (secret(root,protectedArea)) { done.accept(null,null,PROTECTED,State.BLOCKED); return; }
        Shot received=(image, display, how) -> {
            try {
                var current = front.get();
                if (!kakao(current) || current.getWindowId() != window) {
                    done.accept(null, null, "캡처 중 카톡 화면이 바뀌었어요.", State.MOVED); return;
                }
                if (SecurityWatch.paused(service)) { done.accept(null,null,PAUSED,State.BLOCKED); return; }
                if (secret(current,protectedArea)) { done.accept(null,null,PROTECTED,State.BLOCKED); return; }
                var latest=region(current,conversation,selection);
                var now=latest.page();
                if (latest.node()==null || !windowBounds.equals(bounds(current)) || (selection==null && !screenBounds.equals(bounds(latest.node())))
                        || !sameContent(page, now)) {
                    done.accept(null, null, "대화가 움직였어요. 사진과 질문이 보일 때 다시 실행해 주세요.", State.MOVED); return;
                }
                Rect target = captureBounds(service,image,display,windowBounds,screenBounds,local);

                if ((selection!=null && !new Rect(0,0,image.getWidth(),image.getHeight()).contains(target))
                        || !target.intersect(0, 0, image.getWidth(), image.getHeight())) {
                    done.accept(null, null, "카톡 영역을 찾지 못했어요.", State.NOT_VISIBLE); return;
                }
                Bitmap part = crop(image, target);
                if (part == null) { done.accept(null, null, "카톡 영역을 읽지 못했어요.", State.NOT_VISIBLE); return; }
                Bitmap sent = fit(part, conversation ? 2400 : SIDE);
                if (sent != part) part.recycle();
                // A manual rectangle can point to a different pane in this same activity. Do not attach
                // unrelated bubbles, or authorize a send to a room that the user did not select.
                if (selection!=null && now!=null) {
                    Rect transcript=bounds(now.list());
                    if (!transcript.contains(selection)) now=null;
                    else if (!selection.equals(transcript)) {
                        // Keep the room for a reply but send only the selected pixels to the model.
                        now=new KakaoChatScreen.Page(now.window(),now.room(),now.list(),List.of(),List.of(),List.of());
                    }
                }
                done.accept(sent, now, how, State.DONE);
            } catch (RuntimeException gone) { done.accept(null, null, "카톡 화면을 읽지 못했어요.", State.PREVIEW); }
            finally { image.recycle(); }
        };
        Preview failed=(image,why,state)->done.accept(null,null,why,state);
        if (selection==null) take(service,window,veil,active,received,failed);
        else {
            // A hand-picked area must match the display, including on devices with an offset
            // window buffer. Respect a secure-window refusal before using the display camera.
            Runnable selectedShot=()-> {
                if (active.getAsBoolean()) display(service,veil,active,received,failed,"직접 선택한 대화 영역");
            };
            camera.take(service,window,probe->{ probe.recycle(); new Handler(Looper.getMainLooper()).postDelayed(selectedShot,450); },
                code->{ if (denied(code)) failed.accept(null,ScreenView.failure(code),State.BLOCKED); else selectedShot.run(); });
        }
    }
    private static boolean denied(int code) {
        return code==AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW || code==AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS;
    }
    static Rect captureBounds(PhoneService service,Bitmap image,boolean display,Rect window,Rect screen,Rect local) {
        if (display) return new Rect(screen);
        if (image.getWidth()==window.width() && image.getHeight()==window.height()) {
            Rect r=new Rect(screen); r.offset(-window.left,-window.top); return r;
        }
        // Some composed window buffers use the display origin even for an offset activity.
        var size=service.screen();
        if ((image.getWidth()==size.x && (image.getHeight()==size.y ||
                window.left>0 && window.top==0 && image.getHeight()>=window.bottom)) ||
                (window.left>0 && window.right==image.getWidth() && window.bottom<=image.getHeight())) return new Rect(screen);
        return new Rect(local);
    }
    static boolean sameContent(KakaoChatScreen.Page first, KakaoChatScreen.Page now) {
        return first == null ? now == null : first.sameRoom(now) && first.messages().equals(now.messages()) && first.photos().equals(now.photos());
    }
    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect rect = new Rect(); node.getBoundsInScreen(rect); return rect;
    }
    private static boolean kakao(AccessibilityNodeInfo node) {
        return node != null && KakaoDeskCore.PKG.contentEquals(String.valueOf(node.getPackageName()));
    }
    /** A password field, or a sign-in code in words, anywhere on the screen. */
    static boolean secret(AccessibilityNodeInfo root) {
        return secret(root,null);
    }
    /** Inspect the pixels that will leave the device. Nodes with unknown bounds remain in scope. */
    static boolean secret(AccessibilityNodeInfo root, Rect area) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>(); queue.add(root);
        for (int seen = 0; !queue.isEmpty() && seen < 900; seen++) {
            AccessibilityNodeInfo n = queue.removeFirst();
            Rect box=bounds(n);
            if (n.isVisibleToUser() && (area==null || box.isEmpty() || Rect.intersects(area,box))) {
                if (n.isPassword() || n.isEditable() && KakaoLinkScreen.id(n).matches(".*(?:password|passcode|otp|verification_code|recovery_code).*")) return true;
                boolean message=area!=null && !n.isEditable() && dev.jun.gyeot.core.KakaoChatPreview.messageId(n.getViewIdResourceName());
                if (credential(n.getText(),message) || credential(n.getContentDescription(),message)
                        || n.isEditable() && credential(n.getHintText(),false)) return true;
                if (n.getText()!=null && n.getContentDescription()!=null &&
                        !dev.jun.gyeot.core.SecretCodes.codes(n.getText()+" "+n.getContentDescription()).isEmpty()) return true;
            }
            for (int i = 0; i < n.getChildCount(); i++) { var child = n.getChild(i); if (child != null) queue.addLast(child); }
        }
        return false;
    }

    private static final java.util.regex.Pattern HELP = java.util.regex.Pattern.compile(
        "(?i)(?:혹시\\s*)?(?:비밀번호|비밀 번호|인증\\s*(?:번호|코드)|복구\\s*코드|OTP)(?:가|는|를|을|이|의)?\\s*"
        + "(?:(?:변경|재설정|설정|바꾸는|찾는|확인하는|받는)\\s*(?:하는\\s*)?(?:방법|법)(?:을|이)?\\s*(?:알려\\s*줘|알아|뭐야|궁금해)?|"
        + "뭐야|뭔가요|어디서\\s*(?:봐|확인해)|안\\s*와요?|오지\\s*않아)\\s*[?.!？]*");

    private static boolean credential(CharSequence value, boolean message) {
        if (value==null || !dev.jun.gyeot.core.SecretCodes.codeText(value.toString())) return false;
        return !message || !HELP.matcher(value.toString().strip()).matches();
    }
}
