package dev.jun.gyeot;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.EditText;
import android.widget.TextView;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.KakaoLook;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityWindowInfo;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * 준: "톡폰유즈 메세지뜬게 휘발성으로 사라져", and then "이미지 분석은 여전히 안돼". His 톡 사용 기록 had "카톡 연속 조작 · 일부만 확인 ·
 * AI가 못 했다고 답함" and eight seconds later "톡 작업대 · 열림": the desk had gone (it hides whenever KakaoTalk is not the focused
 * app) and came back on its menu, the outcome lost. And the phone-use AI reads the screen's words, never its pictures.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = GyeotApp.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KakaoKeepTests {
    private final KakaoDeskPhoto.Camera real = KakaoDeskPhoto.camera;
    private final Supplier<String> front = PhoneService.fronts;
    @After public void back() { KakaoDeskPhoto.camera = real; PhoneService.fronts = front; }

    private static View find(View v, String text) {
        if (text.equals(v.getContentDescription()) || (v instanceof TextView t && text.contentEquals(t.getText()))) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View hit = find(g.getChildAt(i), text); if (hit != null) return hit; }
        return null;
    }
    private static View starting(View v, String start) {
        if (v instanceof TextView t && t.getText().toString().startsWith(start)) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { View hit = starting(g.getChildAt(i), start); if (hit != null) return hit; }
        return null;
    }
    private static EditText field(View v) {
        if (v instanceof EditText e) return e;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) { EditText hit = field(g.getChildAt(i)); if (hit != null) return hit; }
        return null;
    }
    private static void idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); }

    private static PhoneService kakao(AccessibilityNodeInfo root) {
        PhoneService service = Robolectric.buildService(PhoneService.class).create().get();
        ReflectionHelpers.setField(root, "mWindowId", 7);
        var w = AccessibilityWindowInfo.obtain();
        ShadowAccessibilityWindowInfo s = Shadow.extract(w);
        s.setType(AccessibilityWindowInfo.TYPE_APPLICATION); s.setRoot(root); s.setActive(true); s.setBoundsInScreen(new Rect(0, 0, 800, 1000));
        shadowOf(service).setWindows(List.of(w));
        shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        return service;
    }

    @Test public void aQuestionAboutAPictureIsLookedAtAndAJobIsNot() {
        for (String look : List.of("이 사진 분석해 줘", "사진 뭐야?", "마지막 이미지에 뭐라고 써 있어?", "캡처한 거 읽어 줘", "화면 분석해 줘",
                "두 번째 사진 눌러서 설명해 줘", "이 영수증 얼마야? 확인해 줘", "사진 속 글자 번역해 줘"))
            assertTrue(look, KakaoLook.asks(look));
        for (String job : List.of("사진 보내 줘", "이 사진 저장해 줘", "사진 확인하고 답장해 줘", "마지막 메시지에 좋아요 눌러 줘",
                "엄마한테 사진 전달해 줘", "사진에 하트 반응 남겨 줘", "‘좋아’라고 답장해 줘", "", "  "))
            assertFalse(job, KakaoLook.asks(job));
        assertTrue(KakaoLook.mentions("사진 열어서 분석하고 답장해 줘"));
        assertFalse("the screen is in every job: not a picture", KakaoLook.mentions("화면에서 마지막 메시지에 좋아요 눌러 줘"));
    }

    @Test public void aResultStaysWhenTheDeskGoesAndComesBack() {
        PhoneService service = kakao(KakaoPhotoTests.room());
        AppStore store = ((GyeotApp) service.getApplication()).store();
        boolean old = store.settings.getBoolean(KakaoDesk.KEY, false);
        KakaoDesk desk = new KakaoDesk(service, store);
        try {
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).commit();
            desk.refresh();
            View chip = ReflectionHelpers.getField(desk, "handle");
            assertEquals("카톡 작업대 열기", chip.getContentDescription());
            chip.performClick();
            String outcome = "사진을 볼 수 없어서 요약하지 못했어요.";
            // As the end of 톡 폰유즈 does: the outcome on the desk.
            ReflectionHelpers.callInstanceMethod(desk, "keep", ClassParameter.from(String.class, "톡 폰유즈 · 끝나지 않음"), ClassParameter.from(String.class, outcome));
            ReflectionHelpers.callInstanceMethod(desk, "showNote");
            View panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull(find(panel, outcome)); assertNotNull(find(panel, "결과 복사"));
            // KakaoTalk is not the focused app for a moment (a dialog, the keyboard's settings, a notification opened).
            shadowOf(service).setWindows(List.of()); PhoneService.fronts = () -> "com.android.systemui";
            desk.refresh();
            assertNull("the desk goes, as before", ReflectionHelpers.getField(desk, "panel"));
            shadowOf(service).setWindows(List.of(windowOf(KakaoPhotoTests.room()))); PhoneService.fronts = () -> KakaoDeskCore.PKG;
            desk.refresh();
            chip = ReflectionHelpers.getField(desk, "handle");
            assertEquals("its handle says a result waits", "카톡 작업대 열기 · 새 결과 있음", chip.getContentDescription());
            chip.performClick();
            panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull("and the desk opens on it, not on its menu", find(panel, outcome));
            find(panel, "← 작업대").performClick();
            assertNotNull("the menu keeps it a tap away", starting(panel, "최근 결과 · 톡 폰유즈 · 끝나지 않음"));
            // Closed on purpose: seen. The next desk opens on its menu, the result still there to open.
            find(panel, "닫기").performClick();
            chip = ReflectionHelpers.getField(desk, "handle");
            assertEquals("카톡 작업대 열기", chip.getContentDescription());
            chip.performClick();
            panel = ReflectionHelpers.getField(desk, "panel");
            assertNull(find(panel, outcome));
            starting(panel, "최근 결과").performClick();
            assertNotNull(find(panel, outcome));
            find(panel, "결과 지우기").performClick();
            assertNull(starting(panel, "최근 결과"));
            // A result that ends while the desk is away (the job's end found KakaoTalk not in front) waits for the next desk.
            shadowOf(service).setWindows(List.of()); PhoneService.fronts = () -> "com.android.systemui";
            desk.refresh();
            ReflectionHelpers.callInstanceMethod(desk, "keep", ClassParameter.from(String.class, "톡 폰유즈 · 완료"), ClassParameter.from(String.class, "답장을 보냈어요."));
            shadowOf(service).setWindows(List.of(windowOf(KakaoPhotoTests.room()))); PhoneService.fronts = () -> KakaoDeskCore.PKG;
            idle();
            chip = ReflectionHelpers.getField(desk, "handle");
            assertNotNull("the handle comes back by itself", chip);
            assertEquals("카톡 작업대 열기 · 새 결과 있음", chip.getContentDescription());
            chip.performClick();
            assertNotNull(find(ReflectionHelpers.getField(desk, "panel"), "답장을 보냈어요."));
        } finally {
            desk.close(); store.settings.edit().putBoolean(KakaoDesk.KEY, old).commit();
        }
    }
    @Test @Config(qualifiers="w800dp-h900dp")
    public void shortReadResultsFitTheirContentAndKeepRecoveryVisible() throws Exception {
        PhoneService service=kakao(KakaoPhotoTests.room());
        AppStore store=((GyeotApp)service.getApplication()).store();
        boolean old=store.settings.getBoolean(KakaoDesk.KEY,false);
        KakaoDesk desk=new KakaoDesk(service,store);
        try {
            store.settings.edit().putBoolean(KakaoDesk.KEY,true).commit();
            desk.refresh(); ((View)ReflectionHelpers.getField(desk,"handle")).performClick();
            View panel=ReflectionHelpers.getField(desk,"panel");
            int lease=ReflectionHelpers.getField(desk,"previewLease");
            var thumb=Bitmap.createBitmap(48,80,Bitmap.Config.ARGB_8888); thumb.eraseColor(Color.LTGRAY);
            ReflectionHelpers.callInstanceMethod(desk,"showVisualAnswer",
                ClassParameter.from(String.class,"사진 읽기"),ClassParameter.from(KakaoLook.Task.class,KakaoLook.Task.READ),
                ClassParameter.from(Runnable.class,()->{}),
                ClassParameter.from(KakaoChatScreen.Page.class,null),ClassParameter.from(int.class,lease),
                ClassParameter.from(KakaoVisualTask.Answer.class,new KakaoVisualTask.Answer(false,"질문이 보이는 부분을 선택해 주세요.")),
                ClassParameter.from(KakaoDeskLog.State.class,KakaoDeskLog.State.NOT_VISIBLE),ClassParameter.from(Bitmap.class,thumb));
            float density=service.getResources().getDisplayMetrics().density;
            int width=Math.round(328*density);
            panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(640*density),View.MeasureSpec.AT_MOST));
            int height=panel.getMeasuredHeight(); panel.layout(0,0,width,height);
            assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT,panel.getLayoutParams().height);
            assertTrue("short result height in dp: "+height/density,height>100*density && height<260*density);
            View retry=find(panel,"다시 읽기"), pick=find(panel,"영역 선택");
            assertTrue(pick.getLeft()>=retry.getRight()); assertSame(retry.getParent(),pick.getParent());
            assertTrue(find(panel,"실제 판독 이미지").getHeight()>0);
            assertSame(find(panel,"닫기").getParent(),find(panel,"← 돌아가기").getParent());
            var draw=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888); panel.draw(new android.graphics.Canvas(draw));
            try (var file=new java.io.FileOutputStream(new java.io.File(System.getProperty("ui.output"),"kakao-read-result.png"))) {
                draw.compress(Bitmap.CompressFormat.PNG,100,file);
            }
            draw.recycle();
        } finally { desk.close(); store.settings.edit().putBoolean(KakaoDesk.KEY,old).commit(); }
    }

    private static AccessibilityWindowInfo windowOf(AccessibilityNodeInfo root) {
        ReflectionHelpers.setField(root, "mWindowId", 7);
        var w = AccessibilityWindowInfo.obtain();
        ShadowAccessibilityWindowInfo s = Shadow.extract(w);
        s.setType(AccessibilityWindowInfo.TYPE_APPLICATION); s.setRoot(root); s.setActive(true); s.setBoundsInScreen(new Rect(0, 0, 800, 1000));
        return w;
    }

    @Test public void scrollKeepsOrderAcrossReversalsGapsAndRepeatedReplies() {
        var transcript=new KakaoScrollRead.Transcript();
        var a=new dev.jun.gyeot.core.KakaoChatPreview.Message(1,"첫 질문");
        var b=new dev.jun.gyeot.core.KakaoChatPreview.Message(2,"네");
        var c=new dev.jun.gyeot.core.KakaoChatPreview.Message(3,"네");
        var d=new dev.jun.gyeot.core.KakaoChatPreview.Message(4,"다음 질문");
        var e=new dev.jun.gyeot.core.KakaoChatPreview.Message(5,"마지막", "",List.of(),"민수");
        transcript.add(List.of(d,e),0); transcript.add(List.of(a,b),-1);
        assertTrue(transcript.lines().contains("[화면을 건너뛴 구간]"));
        transcript.add(List.of(b,c,d),1); transcript.add(List.of(a,b),-1);
        assertEquals(List.of("첫 질문","네","네","다음 질문","민수 · 마지막"),transcript.lines());
        var unindexed=new KakaoScrollRead.Transcript();
        var n=new dev.jun.gyeot.core.KakaoChatPreview.Message(-1,"네");
        unindexed.add(List.of(n,n,d),0); unindexed.add(List.of(a,n,n),-1);
        unindexed.add(List.of(n,n,d),1);
        assertEquals(List.of("첫 질문","네","네","다음 질문"),unindexed.lines());
    }
    @Test public void reviewEditsTheExactDraftAndOnlyTheButtonSendsOnce() {
        var list=KakaoPhotoTests.list("message_list",new Rect(0,80,800,780),
            KakaoPhotoTests.view("message_text","비가 올까?",new Rect(24,600,310,675)));
        var field=KakaoPhotoTests.node("message_input","android.widget.EditText",null,new Rect(60,805,580,880)); field.setEditable(true);
        var send=KakaoPhotoTests.view("btn_send_message",null,new Rect(620,805,750,880)); send.setClickable(true);
        var root=KakaoPhotoTests.view("root",null,new Rect(0,0,800,1000),
            KakaoPhotoTests.view("title","테스트 모임",new Rect(70,0,310,70)),list,field,send);
        var service=kakao(root); var store=((GyeotApp)service.getApplication()).store();
        var taps=new AtomicInteger(); var typed=new java.util.concurrent.atomic.AtomicReference<>("");
        shadowOf(field).setOnPerformActionListener((action,args)->{
            if (action!=AccessibilityNodeInfo.ACTION_SET_TEXT) return false;
            String body=args.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString();
            typed.set(body); field.setText(body); return true;
        });
        shadowOf(send).setOnPerformActionListener((action,args)->{
            if (action!=AccessibilityNodeInfo.ACTION_CLICK) return false;
            taps.incrementAndGet(); shadowOf(list).addChild(KakaoPhotoTests.view("custom_text",typed.get(),new Rect(440,680,770,755)));
            field.setText(""); return true;
        });
        boolean oldDesk=store.settings.getBoolean(KakaoDesk.KEY,false), oldControl=store.phoneControl(),oldScreen=store.screenView();
        PhoneService.gate.arm();
        var desk=new KakaoDesk(service,store);
        try {
            store.settings.edit().putBoolean(KakaoDesk.KEY,true).putBoolean("phoneControl",true).putBoolean("screenView",true).commit();
            desk.refresh(); ((View)ReflectionHelpers.getField(desk,"handle")).performClick();
            var page=KakaoChatScreen.page(service); assertNotNull(page);
            View panel=ReflectionHelpers.getField(desk,"panel"); int lease=ReflectionHelpers.getField(desk,"previewLease");
            ReflectionHelpers.callInstanceMethod(desk,"showVisualAnswer",
                ClassParameter.from(String.class,"분석하고 답장해 줘"),ClassParameter.from(KakaoLook.Task.class,KakaoLook.Task.REPLY),
                ClassParameter.from(Runnable.class,()->{}),
                ClassParameter.from(KakaoChatScreen.Page.class,page),ClassParameter.from(int.class,lease),
                ClassParameter.from(KakaoVisualTask.Answer.class,new KakaoVisualTask.Answer(true,"비 소식이 있어요.","우산 챙겨!")),
                ClassParameter.from(KakaoDeskLog.State.class,KakaoDeskLog.State.DONE),ClassParameter.from(Bitmap.class,null));
            assertEquals(0,taps.get()); assertNotNull(find(panel,"우산 챙겨!"));
            assertNotNull(find(panel,"답장 보내기")); assertNotNull(find(panel,"분석 내용 보기"));
            find(panel,"수정").performClick(); field(panel).setText("작은 우산 챙겨!");
            View button=find(panel,"답장 보내기"); button.performClick(); button.performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
            assertEquals("작은 우산 챙겨!",typed.get()); assertEquals(1,taps.get());
            assertNotNull(find(panel,"답장 보냄")); assertNull(find(panel,"답장 보내기"));
        } finally { desk.close(); PhoneService.gate.stop(); store.settings.edit().putBoolean(KakaoDesk.KEY,oldDesk)
            .putBoolean("phoneControl",oldControl).putBoolean("screenView",oldScreen).commit(); }
    }
    @Test public void finishedScrollIncludesPhotosAndTheirNeighboringText() {
        var service=kakao(KakaoPhotoTests.room()); var page=KakaoChatScreen.page(service);
        KakaoDeskPhoto.camera=(svc,win,shot,failed)-> {
            var bitmap=Bitmap.createBitmap(800,1000,Bitmap.Config.ARGB_8888);
            var canvas=new android.graphics.Canvas(bitmap); var paint=new android.graphics.Paint();
            paint.setColor(Color.BLUE); canvas.drawRect(KakaoPhotoTests.GRID_A,paint);
            paint.setColor(Color.GREEN); canvas.drawRect(KakaoPhotoTests.GRID_B,paint);
            shot.accept(bitmap);
        };
        var session=new KakaoScrollRead(service,page,()->true,h->{},text->{});
        var finished=new AtomicInteger();
        try {
            session.start(); session.finish(finished::incrementAndGet); idle();
            assertEquals(1,finished.get()); assertFalse(session.photos().isEmpty());
            assertTrue(session.photos().stream().allMatch(f->f.mime().equals("image/jpeg") && !f.data().isEmpty()));
            assertTrue(session.lines().stream().anyMatch(line->line.contains("부근 대화")));
        } finally { session.stop(); }
    }

    @Test public void scrollingAnotherRoomStopsBeforeAddingItsText() {
        var service=kakao(KakaoPhotoTests.room()); var page=KakaoChatScreen.page(service);
        var label=new java.util.concurrent.atomic.AtomicReference<>("");
        var session=new KakaoScrollRead(service,page,()->true,hidden->{},label::set);
        try {
            session.start(); int count=session.transcript.size(); assertTrue(count>0);
            var other=KakaoPhotoTests.view("root",null,new Rect(0,0,800,1000),
                KakaoPhotoTests.view("title","다른 방",new Rect(10,0,300,60)),
                KakaoPhotoTests.list("message_list",new Rect(0,80,800,780),
                    KakaoPhotoTests.view("message_text","섞이면 안 되는 말",new Rect(20,95,340,160))));
            shadowOf(service).setWindows(List.of(windowOf(other)));
            session.scroll(7,100); idle();
            assertTrue(label.get(),label.get().contains("방이 바뀌어"));
            assertEquals(count,session.transcript.size()); assertFalse(session.lines().contains("섞이면 안 되는 말"));
        } finally { session.stop(); }
    }

    @Test public void aPictureQuestionInPhoneUseIsAnsweredFromTheScreen() {
        PhoneService service = kakao(KakaoPhotoTests.room());
        AppStore store = ((GyeotApp) service.getApplication()).store();
        var keys = List.of(KakaoDesk.KEY, "screenView", "phoneControl");
        var old = keys.stream().map(k -> store.settings.getBoolean(k, false)).toList();
        var log = new KakaoDeskLog(service); boolean logged = log.enabled();
        KakaoDesk desk = new KakaoDesk(service, store);
        var shots = new AtomicInteger();
        KakaoDeskPhoto.camera = (s, window, shot, failed) -> {
            shots.incrementAndGet();
            var b = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888); b.eraseColor(Color.GREEN); shot.accept(b);
        };
        try {
            log.enabled(true); log.clear();
            // 화면 보기 on, 폰 조작 off: nothing is done on the phone, so phone control is not asked for.
            store.settings.edit().putBoolean(KakaoDesk.KEY, true).putBoolean("screenView", true).putBoolean("phoneControl", false).commit();
            desk.refresh();
            ((View) ReflectionHelpers.getField(desk, "handle")).performClick();
            View panel = ReflectionHelpers.getField(desk, "panel");
            find(panel, "폰유즈").performClick();
            field(panel).setText("이 사진 뭐야?");
            find(panel, "카톡에서 실행").performClick();
            idle();
            assertEquals("a picture of the KakaoTalk screen, once", 1, shots.get());
            panel = ReflectionHelpers.getField(desk, "panel");
            assertNotNull("his words go with it as the question", find(panel, "질문 · 이 사진 뭐야?"));
            String lines = log.lines();
            assertTrue(lines, lines.contains("폰유즈 · 사진 질문이라 화면으로 분석"));
            assertTrue(lines, lines.contains("보이는 사진·화면 분석 · 완료"));
            assertFalse("no phone job", lines.contains("카톡 연속 조작"));
            // A job, not a question: the phone-use path as before (here it asks for 폰 조작).
            find(panel, "← 돌아가기").performClick();
            field(panel).setText("사진 보내 줘");
            find(panel, "카톡에서 실행").performClick();
            idle();
            assertEquals(1, shots.get());
            assertFalse(log.lines().contains("카톡 연속 조작 · 시작"));
        } finally {
            desk.close(); log.clear(); log.enabled(logged);
            var edit = store.settings.edit();
            for (int i = 0; i < keys.size(); i++) edit.putBoolean(keys.get(i), old.get(i));
            edit.commit();
        }
    }
}
