package dev.jun.gyeot;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.WorkBook;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import org.robolectric.shadows.ShadowAccessibilityWindowInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 준: "카톡 대화방에 올라온 이미지는 분석이 안돼", "카톡은 캡쳐가능하고", "휴대폰 화면보기로 해도되고". His 톡 사용 기록 had
 * "사진 2" on the screen and "(사진 0개)" in the twenty read, and no photo was ever previewed. Photos sent together sit in a
 * grid of their own inside a row; Kakao may put one in a list of its own; the desk's model may see no pictures; and when
 * Android will not give KakaoTalk's window, the display (as 화면 보기 takes it) is used with the desk hidden for that frame.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KakaoPhotoTests {
    private final KakaoDeskPhoto.Camera real = KakaoDeskPhoto.camera;
    @After public void camera() { KakaoDeskPhoto.camera = real; }

    static AccessibilityNodeInfo node(String id, String cls, CharSequence text, Rect at, AccessibilityNodeInfo... children) {
        var n = AccessibilityNodeInfo.obtain(); n.setPackageName("com.kakao.talk"); n.setClassName(cls);
        if (id != null) n.setViewIdResourceName("com.kakao.talk:id/" + id);
        n.setText(text); n.setEnabled(true); n.setVisibleToUser(true); n.setBoundsInScreen(at);
        for (var child : children) ((ShadowAccessibilityNodeInfo) shadowOf(n)).addChild(child);
        return n;
    }
    static AccessibilityNodeInfo view(String id, CharSequence text, Rect at, AccessibilityNodeInfo... children) {
        return node(id, "android.view.View", text, at, children);
    }
    static AccessibilityNodeInfo list(String id, Rect at, AccessibilityNodeInfo... rows) {
        var l = node(id, "androidx.recyclerview.widget.RecyclerView", null, at, rows);
        l.setCollectionInfo(AccessibilityNodeInfo.CollectionInfo.obtain(rows.length, 1, false));
        return l;
    }
    private static AccessibilityNodeInfo item(AccessibilityNodeInfo n, int row) {
        n.setCollectionItemInfo(AccessibilityNodeInfo.CollectionItemInfo.obtain(row, 1, 0, 1, false)); return n;
    }
    private static AccessibilityNodeInfo photo(Rect at) {
        var p = node("image", "android.widget.ImageView", null, at); p.setContentDescription("사진"); return p;
    }
    static final Rect GRID_A = new Rect(60, 520, 300, 700), GRID_B = new Rect(320, 520, 560, 700), OWN = new Rect(60, 300, 400, 380);

    /**
     * Rows 0..3 of a room. Row 3 holds two photos sent at once, in a grid of their own (its rows are 0 and 0). A third photo is
     * in a list Kakao keeps over the transcript; an album strip below the transcript holds a picture that is no message.
     */
    static AccessibilityNodeInfo room() {
        var header = view("custom_header_label", "주말 모임", new Rect(110, 35, 400, 85));
        var rows = new ArrayList<AccessibilityNodeInfo>();
        for (int i = 0; i < 3; i++) {
            int top = 140 + i * 120;
            rows.add(item(view("chat_row", null, new Rect(0, top, 800, top + 100), view("message_text", "메시지 " + i, new Rect(20, top, 780, top + 100))), i));
        }
        var grid = list("photo_grid", new Rect(40, 510, 600, 710), item(photo(GRID_A), 0), item(photo(GRID_B), 0));
        rows.add(item(view("chat_row", null, new Rect(0, 500, 800, 720), grid), 3));
        var transcript = list("chat_log", new Rect(0, 120, 800, 760), rows.toArray(new AccessibilityNodeInfo[0]));
        var own = list("photo_bundle", new Rect(40, 290, 420, 390), item(photo(OWN), 0));
        var strip = list("album_strip", new Rect(0, 900, 800, 1000), item(photo(new Rect(10, 910, 200, 990)), 0));
        var field = node("input_box", "android.widget.EditText", null, new Rect(0, 780, 800, 860)); field.setEditable(true);
        return view("pane", null, new Rect(0, 0, 800, 1000), header, transcript, own, strip, field);
    }

    @Test public void photosSentTogetherAndOneKeptApartAreTheRoomsAndAnAlbumIsNot() {
        var scan = new KakaoChatScreen.Scan();
        var page = KakaoChatScreen.read(room(), scan, false);
        assertNotNull(page);
        assertEquals("three photos of the room, not the album strip's", 3, page.photos().size());
        assertEquals(1, scan.photosAdopted); assertEquals(1, scan.photosAway);
        assertTrue(scan.photoIds.contains("image"));
        // The grid's own rows (0, 0) never name the photos: both are row 3 of the room, told apart by order on the screen.
        var grid = page.photos().stream().filter(p -> p.message().row() == 3).toList();
        assertEquals(2, grid.size()); assertEquals(grid.get(0).message(), grid.get(1).message());
        assertNull("the same name twice is not one photo", KakaoDeskPhoto.find(page, grid.get(0).message()));
        assertEquals(GRID_A, KakaoDeskPhoto.find(page, grid.get(0).message(), 0, 2).screen());
        assertEquals(GRID_B, KakaoDeskPhoto.find(page, grid.get(0).message(), 1, 2).screen());
        assertNull("another count on the screen is not guessed", KakaoDeskPhoto.find(page, grid.get(0).message(), 1, 3));
        var apart = page.photos().stream().filter(p -> p.message().row() < 0).findFirst().orElseThrow();
        assertEquals(OWN, apart.screen()); assertTrue(apart.message().photoId().startsWith("visible:"));
        // In reading order among the messages: 0, 1 (the one kept apart sits at 300), 2, then the two photos.
        var photoAt = new ArrayList<Integer>();
        for (int i = 0; i < page.messages().size(); i++) if (page.messages().get(i).photo()) photoAt.add(i);
        assertEquals(List.of(2, 4, 5), photoAt);
        var log = new KakaoDeskLog(org.robolectric.RuntimeEnvironment.getApplication());
        boolean old = log.enabled(); log.enabled(true);
        try { log.screen(scan); assertTrue(log.lines(), log.lines().contains("대화 밖 사진 1") && log.lines().contains("사진 id image")); }
        finally { log.enabled(old); }
    }

    @Test public void onlyAnAiThatSeesGetsThePhoto() {
        assertFalse(KakaoModels.sees(WorkBook.ANTIGRAVITY)); assertFalse(KakaoModels.sees(WorkBook.GROQ));
        assertTrue(KakaoModels.sees(WorkBook.CHATGPT)); assertTrue(KakaoModels.sees(WorkBook.GROK)); assertTrue(KakaoModels.sees(WorkBook.NIM));
    }

    private static PhoneService service(AccessibilityNodeInfo root) {
        PhoneService service = Robolectric.buildService(PhoneService.class).create().get();
        org.robolectric.util.ReflectionHelpers.setField(root, "mWindowId", 7);
        var w = AccessibilityWindowInfo.obtain();
        ShadowAccessibilityWindowInfo s = Shadow.extract(w);
        s.setType(AccessibilityWindowInfo.TYPE_APPLICATION); s.setRoot(root); s.setActive(true); s.setBoundsInScreen(new Rect(0, 0, 800, 1000));
        shadowOf(service).setWindows(List.of(w));
        return service;
    }
    /** The display: grey, each photo painted its own colour where it is. */
    private static Bitmap display() {
        var b = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888); b.eraseColor(Color.GRAY);
        var c = new android.graphics.Canvas(b); var paint = new android.graphics.Paint();
        paint.setColor(Color.RED); c.drawRect(GRID_A, paint); paint.setColor(Color.BLUE); c.drawRect(GRID_B, paint);
        return b;
    }

    @Test public void whenKakaosWindowIsNotGivenTheDisplayIsTakenWithTheDeskHidden() {
        var service = service(room());
        var origin = KakaoChatScreen.page(service);
        var target = origin.photos().stream().filter(p -> p.message().row() == 3).findFirst().orElseThrow().message();
        var asked = new ArrayList<Integer>(); var veil = new ArrayList<Boolean>();
        KakaoDeskPhoto.camera = (s, window, shot, failed) -> {
            asked.add(window);
            if (window >= 0) failed.accept(1); // Samsung's internal error for some windows
            else { assertEquals("the desk is hidden while the display is taken", List.of(true), veil); shot.accept(display()); }
        };
        var got = new AtomicReference<Bitmap>(); var how = new AtomicReference<String>(); var state = new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.preview(service, origin, target, 1, 2, () -> true, veil::add, (bitmap, detail, st) -> { got.set(bitmap); how.set(detail); state.set(st); });
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(KakaoDeskLog.State.DONE, state.get());
        assertEquals("KakaoTalk's window first, then the display", List.of(7, -1), asked);
        assertEquals("and the desk is back", List.of(true, false), veil);
        assertEquals(GRID_B.width(), got.get().getWidth()); assertEquals(GRID_B.height(), got.get().getHeight());
        assertEquals("the second photo, not the first", Color.BLUE, got.get().getPixel(10, 10));
        assertTrue(how.get(), how.get().contains("휴대폰 화면 캡처"));
        // KakaoTalk's own window, when given, is cropped by the photo's place in it and the desk is never touched.
        veil.clear(); asked.clear();
        KakaoDeskPhoto.camera = (s, window, shot, failed) -> { asked.add(window); shot.accept(display()); };
        KakaoDeskPhoto.preview(service, origin, target, 0, 2, () -> true, veil::add, (bitmap, detail, st) -> { got.set(bitmap); how.set(detail); state.set(st); });
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(KakaoDeskLog.State.DONE, state.get()); assertEquals(1, asked.size()); assertTrue(veil.isEmpty());
        assertEquals(Color.RED, got.get().getPixel(10, 10)); assertEquals("", how.get());
    }

    @Test public void theScreenAsItIsGoesUnlessASecretIsOnIt() {
        var root = room(); var service = service(root);
        var veil = new ArrayList<Boolean>(); var calls = new AtomicInteger();
        KakaoDeskPhoto.camera = (s, window, shot, failed) -> {
            calls.incrementAndGet();
            if (window >= 0) failed.accept(KakaoDeskPhoto.THREW);
            else { var big = Bitmap.createBitmap(2000, 2500, Bitmap.Config.ARGB_8888); big.eraseColor(Color.GREEN); shot.accept(big); }
        };
        var got = new AtomicReference<Bitmap>(); var state = new AtomicReference<KakaoDeskLog.State>(); var how = new AtomicReference<String>();
        KakaoDeskPhoto.screen(service, () -> root, () -> true, veil::add, (bitmap, detail, st) -> { got.set(bitmap); state.set(st); how.set(detail); });
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(KakaoDeskLog.State.DONE, state.get());
        assertEquals("only KakaoTalk's part of the display", 800, Math.round(got.get().getWidth() * 1f));
        assertTrue(Math.max(got.get().getWidth(), got.get().getHeight()) <= KakaoDeskPhoto.SIDE);
        assertEquals(List.of(true, false), veil); assertTrue(how.get().contains("거절"));
        // A sign-in code or a password field on the screen: nothing is taken.
        calls.set(0);
        var code = view("message_text", "인증번호 [482913]를 입력해 주세요", new Rect(20, 140, 780, 240));
        var secret = view("pane", null, new Rect(0, 0, 800, 1000), list("chat_log", new Rect(0, 120, 800, 760), item(view("chat_row", null, new Rect(0, 140, 800, 240), code), 0)));
        KakaoDeskPhoto.screen(service, () -> secret, () -> true, veil::add, (bitmap, detail, st) -> { got.set(bitmap); state.set(st); });
        assertEquals(KakaoDeskLog.State.BLOCKED, state.get()); assertNull(got.get()); assertEquals(0, calls.get());
        // Not KakaoTalk in front: nothing is taken.
        var other = AccessibilityNodeInfo.obtain(); other.setPackageName("com.android.chrome");
        KakaoDeskPhoto.screen(service, () -> other, () -> true, veil::add, (bitmap, detail, st) -> state.set(st));
        assertEquals(KakaoDeskLog.State.MOVED, state.get()); assertEquals(0, calls.get());
    }

    @Test public void foldCaptureSendsTheTranscriptPixelsAndItsQuestionInOneRequest() throws Exception {
        var area = new Rect(480, 120, 1050, 900);
        var picture = new Rect(500, 160, 900, 720);
        var root = view("pane", null, new Rect(0, 0, 1100, 1000),
            list("chat_room_list", new Rect(0, 100, 470, 900), view("message_text", "다른 방 미리보기", new Rect(0, 160, 400, 220))),
            list("chat_message_list", area, item(photo(picture), 1),
                item(view("message_text", "이거 어때보여?", new Rect(500, 740, 810, 800)), 2)));
        var service = service(root);
        KakaoDeskPhoto.camera = (svc, win, shot, failed) -> {
            Bitmap b = Bitmap.createBitmap(1100, 1000, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.RED);
            var canvas = new android.graphics.Canvas(b);
            var paint = new android.graphics.Paint(); paint.setColor(Color.WHITE); canvas.drawRect(area,paint);
            paint.setColor(Color.BLUE); canvas.drawRect(picture,paint); shot.accept(b);
        };
        var request = new AtomicReference<dev.jun.gyeot.core.MainRequest>();
        KakaoDeskPhoto.frame(service, ()->root, ()->true, hidden->{}, true, (bitmap,page,why,state)-> {
            assertEquals(why,KakaoDeskLog.State.DONE,state);
            assertEquals(area.width(), bitmap.getWidth()); assertEquals(area.height(), bitmap.getHeight());
            request.set(KakaoVisualTask.request(dev.jun.gyeot.core.KakaoLook.Task.REPLY,"마지막 질문에 답장해 줘",page,bitmap));
            bitmap.recycle();
        });
        assertNotNull(request.get());
        var input = new org.json.JSONObject(request.get().input());
        assertEquals("[사진]",input.getJSONArray("bubbles").getString(0));
        assertEquals("이거 어때보여?",input.getJSONArray("bubbles").getString(1));
        assertFalse(request.get().input().contains("다른 방 미리보기"));
        var files = request.get().files(); assertEquals(1,files.size()); assertEquals("image/jpeg",files.get(0).mime());
        byte[] jpeg = java.util.Base64.getDecoder().decode(files.get(0).data());
        var decoded = android.graphics.BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
        assertEquals(area.width(),decoded.getWidth());
        assertTrue(Color.blue(decoded.getPixel(100,100))>240);
        assertTrue(Color.red(decoded.getPixel(100,100))<15); decoded.recycle();
    }

    @Test public void movingToAnotherRoomDuringCaptureDiscardsTheFrame() {
        var first=room(); var service=service(first); var current=new AtomicReference<>(first);
        var other=room(); other.setPaneTitle("다른 방");
        org.robolectric.util.ReflectionHelpers.setField(other, "mWindowId", 7);
        KakaoDeskPhoto.camera=(svc,win,shot,failed)-> { current.set(other); shot.accept(display()); };
        var state=new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.frame(service,current::get,()->true,hidden->{},true,(bitmap,page,why,end)-> {
            assertNull(bitmap); assertNull(page); state.set(end);
        });
        assertEquals(KakaoDeskLog.State.MOVED,state.get());
    }

    private static final Rect LEFT = new Rect(0,0,476,1000), RIGHT = new Rect(480,0,1050,1000);
    private static AccessibilityNodeInfo busyDirectory() {
        var rows=new ArrayList<AccessibilityNodeInfo>();
        for (int i=0;i<12;i++) rows.add(view("message_text","다른 대화 "+i,new Rect(20,120+i*54,440,155+i*54)));
        return list("chat_list",new Rect(0,100,476,960),rows.toArray(new AccessibilityNodeInfo[0]));
    }
    private static AccessibilityNodeInfo[] openChat() {
        var input=node("input_box","android.widget.EditText",null,new Rect(530,920,1000,990)); input.setEditable(true);
        return new AccessibilityNodeInfo[]{list("recycler",new Rect(480,115,1050,905),
            photo(new Rect(512,130,790,720)),view("message_text","이거 어때?",new Rect(510,730,680,778))),input};
    }
    private static AccessibilityWindowInfo window(AccessibilityNodeInfo root,int id,boolean active) {
        org.robolectric.util.ReflectionHelpers.setField(root,"mWindowId",id);
        var win=AccessibilityWindowInfo.obtain(); ShadowAccessibilityWindowInfo w=Shadow.extract(win);
        w.setType(AccessibilityWindowInfo.TYPE_APPLICATION); w.setRoot(root); w.setActive(active); w.setFocused(active);
        w.setBoundsInScreen(KakaoChatScreen.bounds(root)); return win;
    }
    @Test public void composerSelectsConversationOverAHeavilyPopulatedNamedDirectory() {
        var chat=openChat();
        var root=view("pane",null,new Rect(0,0,1050,1000),
            view("title","채팅",new Rect(10,20,70,60)),busyDirectory(),chat[0],chat[1],
            view("title","모임",new Rect(520,20,670,60)));
        var page=KakaoChatScreen.read(root);
        assertNotNull(page); assertEquals("모임",page.room());
        assertEquals(480,KakaoChatScreen.bounds(page.list()).left);
        assertEquals(List.of("사진","이거 어때?"),page.messages().stream().map(Message::text).toList());
    }
    @Test public void linksUseTheOpenConversationInOneOrTwoWindowsAndRejectTheDirectoryAlone() {
        String actual="https://x.com/room/status/123?a=exact&src=20";
        var directory=list("chat_list",new Rect(0,100,476,960),
            view("message_text","https://wrong.example/preview",new Rect(8,120,450,180)),
            view("scrap_card","https://wrong.example/card",new Rect(8,210,450,350)));
        var left=view("directory",null,LEFT,directory);
        left.setPaneTitle("채팅");
        var address=view("scrap_card","X에서 받은 글",new Rect(515,260,920,440));
        address.getExtras().putString("link_url",actual);
        var right=view("pane",null,RIGHT,view("title","팀 대화",new Rect(512,25,720,75)),
            list("recycler",new Rect(480,110,1050,905),address),openChat()[1]);
        var one=view("root",null,new Rect(0,0,1050,1000),left,right,
            view("scrap_card","https://wrong.example/banner",new Rect(6,10,270,70)));
        assertEquals(List.of(actual),KakaoLinkScreen.read(one,null).urls());
        assertEquals(List.of(),KakaoLinkScreen.read(left,null).urls());
        assertTrue(KakaoLinkScreen.read(left,null).cards().isEmpty());
        var noLinks=view("pane",null,RIGHT,openChat());
        assertTrue(KakaoLinkScreen.read(view("root",null,new Rect(0,0,1050,1000),left,noLinks),null).urls().isEmpty());
        var noEditor=view("pane",null,RIGHT,view("title","팀 대화",new Rect(512,25,720,75)),
            list("recycler",new Rect(480,110,1050,905),view("scrap_card",actual,new Rect(515,260,920,440))));
        assertEquals(List.of(actual),KakaoLinkScreen.read(view("root",null,new Rect(0,0,1050,1000),left,noEditor),null).urls());
        var service=service(left);
        shadowOf(service).setWindows(List.of(window(left,31,true),window(right,32,false)));
        var links=KakaoLinkScreen.read(service,null);
        assertEquals(List.of(actual),links.urls());
        assertEquals(32,links.page().window());
        assertEquals("팀 대화",links.page().room());
    }

    @Test public void authenticationInTheDirectoryDoesNotBlockTheChatButCodesInTheCaptureDo() {
        var sensitive=view("message_text","인증번호 [482913]",new Rect(8,120,450,200));
        var help=view("message_text","비밀번호 변경 방법 알아?",new Rect(500,165,875,250));
        var root=view("root",null,new Rect(0,0,1050,1000),list("chat_list",LEFT,sensitive),
            list("recycler",new Rect(480,110,1050,905),help),openChat()[1]);
        var service=service(root);
        var state=new AtomicReference<KakaoDeskLog.State>();
        var detail=new AtomicReference<String>();
        var calls=new AtomicInteger();
        KakaoDeskPhoto.camera=(svc,id,shot,failed)->{
            calls.incrementAndGet();
            shot.accept(Bitmap.createBitmap(1050,1000,Bitmap.Config.ARGB_8888));
        };
        Runnable read=()->KakaoDeskPhoto.frame(service,()->root,()->true,h->{},true,(image,page,why,result)->{
            state.set(result); detail.set(why);
            if (image!=null) { assertEquals(570,image.getWidth()); image.recycle(); }
        });
        read.run();
        assertEquals(KakaoDeskLog.State.DONE,state.get()); assertEquals(1,calls.get());
        assertTrue("the whole screen still includes the code",KakaoDeskPhoto.secret(root));
        help.setText("복구 코드 AB12-CD34");
        read.run();
        assertEquals(KakaoDeskLog.State.BLOCKED,state.get()); assertEquals(1,calls.get());
        assertTrue(detail.get().contains("읽을 영역"));
        help.setText("회의 시간 정했어?");
        SecurityWatch.prefs(service).edit().putBoolean("paused",true).commit();
        read.run();
        assertEquals(KakaoDeskLog.State.BLOCKED,state.get()); assertEquals(1,calls.get());
        assertTrue(detail.get().contains("자동화 재개"));
    }

    @Test public void credentialsAppearingDuringCaptureDiscardTheBitmap() {
        var first=room();
        var service=service(first);
        var end=new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.camera=(svc,id,shot,failed)->{
            var field=node("otp_code","android.widget.EditText",null,new Rect(40,200,320,280));
            field.setEditable(true);
            ((ShadowAccessibilityNodeInfo)shadowOf(first)).addChild(field);
            shot.accept(Bitmap.createBitmap(800,1000,Bitmap.Config.ARGB_8888));
        };
        KakaoDeskPhoto.frame(service,()->first,()->true,h->{},true,(image,page,why,state)->{assertNull(image); end.set(state);});
        assertEquals(KakaoDeskLog.State.BLOCKED,end.get());
    }
    @Test public void unlistedConversationUsesThePaneAroundItsComposer() {
        var input=view("hint","메시지 입력",new Rect(550,930,1000,985));
        var chat=view("panel",null,RIGHT,view("drawing",null,new Rect(480,90,1050,920)),input);
        var root=view("root",null,new Rect(0,0,1050,1000),busyDirectory(),chat);
        var service=service(root);
        var frame=Bitmap.createBitmap(1050,1000,Bitmap.Config.ARGB_8888);
        var paint=new android.graphics.Paint(); paint.setColor(Color.GREEN); new android.graphics.Canvas(frame).drawRect(RIGHT,paint);
        KakaoDeskPhoto.camera=(svc,id,shot,failed)->shot.accept(frame);
        var end=new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.frame(service,()->root,()->true,h->{},true,(image,page,why,state)->{
            end.set(state); assertNull(page); assertEquals(RIGHT.width(),image.getWidth());
            assertEquals(Color.GREEN,image.getPixel(1,1)); image.recycle();
        });
        assertEquals(KakaoDeskLog.State.DONE,end.get());
    }
    @Test public void adjacentKakaoWindowsAndAnOffsetBufferDeliverTheRoomTheUserSees() {
        var left=view("directory",null,LEFT,busyDirectory());
        var right=view("room",null,RIGHT,openChat());
        var service=service(left);
        shadowOf(service).setWindows(List.of(window(left,31,true),window(right,32,false)));
        assertEquals(32,KakaoChatScreen.conversationRoot(service).getWindowId());
        assertEquals(32,KakaoChatScreen.page(service).window());
        var screen=Bitmap.createBitmap(1050,1000,Bitmap.Config.ARGB_8888); screen.eraseColor(Color.RED);
        var paint=new android.graphics.Paint(); paint.setColor(Color.BLUE); new android.graphics.Canvas(screen).drawRect(RIGHT,paint);
        KakaoDeskPhoto.camera=(svc,id,shot,failed)->{ assertEquals(32,id); shot.accept(screen); };
        var state=new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.frame(service,()->KakaoChatScreen.conversationRoot(service),()->true,h->{},true,(pixels,page,why,out)-> {
            state.set(out); assertEquals(Color.BLUE,pixels.getPixel(48,48)); assertEquals(570,pixels.getWidth()); pixels.recycle();
        });
        assertEquals(KakaoDeskLog.State.DONE,state.get());
    }
    @Test public void foldedLayoutWithSideGuttersAndCollapsedComposer() {
        var service=service(view("root",null,new Rect(0,0,1856,1974)));
        var device=service.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        shadowOf(device).setRealWidth(1856); shadowOf(device).setRealHeight(2160);
        var left=view("directory",null,new Rect(0,0,886,1974),busyDirectory());
        Rect pane=new Rect(888,0,1842,1974), timeline=new Rect(892,184,1836,1854);
        var right=view("room",null,pane,list("recycler",timeline,
            photo(new Rect(986,502,1485,1556)),view("message_text","제품 어때?",new Rect(986,1613,1173,1678))),
            view("hint","메시지 입력",new Rect(1000,1864,1680,1950)));
        shadowOf(service).setWindows(List.of(window(left,31,true),window(right,32,false)));
        Bitmap frame=Bitmap.createBitmap(1856,1974,Bitmap.Config.ARGB_8888);
        var paint=new android.graphics.Paint(); paint.setColor(Color.BLUE); new android.graphics.Canvas(frame).drawRect(timeline,paint);
        KakaoDeskPhoto.camera=(svc,id,shot,failed)->{ assertEquals(32,id); shot.accept(frame); };
        var result=new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.frame(service,()->KakaoChatScreen.conversationRoot(service),()->true,h->{},true,(image,page,why,state)->{
            result.set(state); assertEquals(timeline.width(),image.getWidth()); assertEquals(Color.BLUE,image.getPixel(1,1));
            assertEquals(Color.BLUE,image.getPixel(image.getWidth()-1,image.getHeight()-1)); image.recycle();
        });
        assertEquals(KakaoDeskLog.State.DONE,result.get());
    }
    @Test public void pickedAreaReadsThoseDisplayPixelsAndRejectsCrossAppSelections() {
        var left=view("directory",null,LEFT,busyDirectory()); var right=view("room",null,RIGHT,openChat());
        var service=service(left); var selected=new Rect(500,130,800,750);
        var lw=window(left,31,true); var rw=window(right,32,false);
        shadowOf(service).setWindows(List.of(lw,rw));
        var calls=new ArrayList<Integer>(); var curtain=new ArrayList<Boolean>();
        KakaoDeskPhoto.camera=(svc,id,shot,failed)-> {
            calls.add(id); var image=Bitmap.createBitmap(1050,1000,Bitmap.Config.ARGB_8888); image.eraseColor(Color.RED);
            if (id<0) { var paint=new android.graphics.Paint(); paint.setColor(Color.GREEN); new android.graphics.Canvas(image).drawRect(selected,paint); }
            shot.accept(image);
        };
        var state=new AtomicReference<KakaoDeskLog.State>();
        KakaoDeskPhoto.frame(service,()->KakaoChatScreen.windowForArea(service,selected),()->true,curtain::add,true,selected,(image,page,why,out)->{
            state.set(out); assertEquals(300,image.getWidth()); assertEquals(620,image.getHeight());
            assertNotNull(page); assertTrue(page.messages().isEmpty());
            assertEquals(Color.GREEN,image.getPixel(0,0)); assertEquals(Color.GREEN,image.getPixel(299,619)); image.recycle();
        });
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(List.of(32,-1),calls); assertEquals(List.of(true,false),curtain); assertEquals(KakaoDeskLog.State.DONE,state.get());
        var other=view("another",null,selected); other.setPackageName("another.app");
        shadowOf(service).setWindows(List.of(window(other,90,true),lw,rw));
        assertNull(KakaoChatScreen.windowForArea(service,selected));
        assertNull(KakaoChatScreen.windowForArea(service,new Rect(420,100,540,600)));
        shadowOf(service).setWindows(List.of(lw,rw)); calls.clear();
        KakaoDeskPhoto.camera=(svc,id,shot,failed)->{calls.add(id);failed.accept(6);};
        KakaoDeskPhoto.frame(service,()->right,()->true,curtain::add,true,selected,(im,page,why,out)->{ assertNull(im); state.set(out); });
        assertEquals(List.of(32),calls); assertEquals(KakaoDeskLog.State.BLOCKED,state.get());
    }
}
