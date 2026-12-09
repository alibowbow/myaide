package dev.jun.gyeot;

import dev.jun.gyeot.core.DecisionPhone;
import dev.jun.gyeot.core.KakaoDeskCore;
import dev.jun.gyeot.core.MainRequest;
import dev.jun.gyeot.core.PhoneAgent;
import dev.jun.gyeot.core.TeamPlan;
import dev.jun.gyeot.core.WorkBook;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static dev.jun.gyeot.core.Jsons.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class KakaoPhoneTests {
    private static final String CHAT=KakaoDeskCore.PKG, WORDS="세 시에 만나요";
    private static JSONObject field(String id,String text,String flags) {
        return obj("id",id,"role",flags.contains("edit")?"input":"view","text",text,"flags",flags);
    }
    private static JSONObject screen(int turn,JSONObject... controls) {
        return obj("ok",true,"app",CHAT,"snapshot_id","s"+turn,"elements",new org.json.JSONArray(List.of(controls)));
    }
    private static JSONObject choose(String option,double confidence) {
        return obj("answers",obj("next",obj("choice",option,"confidence",confidence)));
    }
    @Test public void uncertainDecisionHandsOffAtTheCurrentBubbleThenAiQuotesAndSendsOnce() throws Exception {
        String goal="마지막 메시지에 좋아요 누르고 ‘"+WORDS+"’라고 인용 답장해 줘";
        assertEquals(WORDS,KakaoDeskTools.typing(goal,""));
        var observations=List.of(screen(0,field("e1","언제 만날까요","long")),
            screen(1,field("e2","좋아요","click")),screen(2,field("e1","언제 만날까요 · 좋아요 1","long")),
            screen(3,field("e3","답장","click")),screen(4,field("e4","답장 입력","edit")),
            screen(5,field("e4",WORDS,"edit"),field("e5","전송","click")),screen(6,field("e6",WORDS,"long")));
        List<String> actions=new ArrayList<>(); var reads=new AtomicInteger();
        PhoneAgent.Tools phone=(tool,args)-> {
            if (tool.equals("phone_screen")) { reads.incrementAndGet(); return observations.get(actions.size()); }
            String action=args.getString("action");
            if (args.has("snapshot_id")) assertEquals("s"+actions.size(),args.getString("snapshot_id"));
            if (action.equals("set_text")) assertEquals(WORDS,args.getString("text"));
            actions.add(action); return obj("ok",true);
        };
        var decisions=new AtomicInteger(); var takeover=new AtomicInteger(); var normal=new AtomicInteger();
        DecisionPhone.Client judge=body-> {
            var choices=body.getJSONObject("questions").getJSONObject("next").getJSONObject("criteria");
            assertFalse(choices.has("notifications"));
            String choice=List.of("long_e1","tap_e2","stuck").get(decisions.getAndIncrement());
            assertTrue(choices.has(choice)); return choose(choice,choice.equals("stuck")?0.2:0.95);
        };
        var ai=KakaoDeskTools.planner("test-model",req-> {
            int i=normal.getAndIncrement(); String view="s"+actions.size();
            if (i==0) {
                assertTrue(req.input().contains("좋아요 1"));
                assertTrue(req.input().contains("long_press"));
                assertTrue(req.input().contains("tap"));
            }
            JSONObject args=switch(i) {
                case 0->obj("action","long_press","element","e1","snapshot_id",view);
                case 1->obj("action","tap","element","e3","snapshot_id",view);
                case 2->obj("action","set_text","element","e4","text",WORDS,"snapshot_id",view);
                case 3->obj("action","send");
                default->null;
            };
            return args==null?obj("tool","finish","args",obj(),"message",WORDS+" 인용 답장을 보냈어요.").toString():
                obj("tool","phone_action","args",args,"message","").toString();
        });
        try (var brain=KakaoDeskTools.decision(judge,goal,WORDS,ai,()->{},takeover::incrementAndGet)) {
            String result=KakaoDeskTools.runChat(goal,WORDS,brain,phone,()->{});
            assertTrue(result.contains(WORDS));
        }
        assertEquals(List.of("long_press","tap","long_press","tap","set_text","send"),actions);
        assertEquals(7,reads.get()); assertEquals(1,takeover.get()); assertEquals(3,decisions.get()); assertEquals(5,normal.get());
    }
    @Test public void decisionCanOpenAStickerTrayAndSelectTheRequestedSticker() throws Exception {
        var views=List.of(screen(0,field("e1","이모티콘","click")),screen(1,field("e2","웃는 토끼","click")),screen(2,field("e3","웃는 토끼","long")));
        var count=new AtomicInteger(); var asks=new AtomicInteger();
        try (var brain=KakaoDeskTools.decision(body->choose(List.of("tap_e1","tap_e2","done").get(asks.getAndIncrement()),1),
                "웃는 토끼 이모티콘을 보내 줘","",null,()->{},()->fail("선택하지 않은 모델"))) {
            KakaoDeskTools.runChat("웃는 토끼 이모티콘을 보내 줘","",brain,(tool,args)-> {
                if (tool.equals("phone_screen")) return views.get(count.get());
                assertEquals("e"+(count.incrementAndGet()),args.getString("element")); return obj("ok",true);
            },()->{});
        }
        assertEquals(2,count.get()); assertEquals(3,asks.get());
    }
    @Test public void stopsWhenAnotherAppAppearsAndRejectsForeignCommandsBeforeDispatch() {
        var calls=new AtomicInteger();
        var brain=KakaoDeskTools.planner("test",req-> { calls.incrementAndGet();
            return obj("tool","phone_action","args",obj("action","tap","element","e1","snapshot_id","s0"),"message","").toString();
        });
        assertThrows(IllegalStateException.class,()->KakaoDeskTools.runChat("카톡 채팅 열어 줘","",brain,(tool,args)->
            tool.equals("phone_screen")?screen(0,field("e1","채팅","click")):
                obj("ok",true,"screen_after",obj("app","com.android.chrome")),()->{}));
        assertEquals(1,calls.get());
        assertThrows(IllegalStateException.class,()->KakaoDeskTools.requireChatMove("phone_action",obj("action","notifications")));
    }
    @Test public void typedButUnsentDraftCannotBeReportedAsACompletedReply() {
        var asks=new AtomicInteger(); var actions=new ArrayList<String>();
        var brain=KakaoDeskTools.planner("test",request-> {
            if (asks.getAndIncrement()==0) return obj("tool","phone_action","args",obj("action","set_text","element","e4","text",WORDS,"snapshot_id","s0"),"message","").toString();
            return obj("tool","finish","args",obj(),"message",WORDS+" 보냈어요.").toString();
        });
        assertThrows(PhoneAgent.CompletionPending.class,()->KakaoDeskTools.runChat("인용 답장을 보내 줘",WORDS,brain,(tool,args)-> {
            if (tool.equals("phone_screen")) return screen(actions.size(),field("e4",WORDS,"edit"),field("e3","인용 답장","click"));
            actions.add(args.getString("action")); return obj("ok",true);
        },()->{}));
        assertEquals(List.of("set_text"),actions);
    }
    @Test public void catalogMatchesEveryProviderAndTheSelectedRouteReceivesActualPhotoBytes() throws Exception {
        AppStore store=((GyeotApp)org.robolectric.RuntimeEnvironment.getApplication()).store();
        var scope=ScopedModels.kakao(store);
        var main=ScopedModels.main(store).snapshot().toString();
        var choices=KakaoModels.catalog(store);
        var roster=new TeamRoster(store,scope);
        for (String engine:TeamPlan.ENGINES) {
            var models=roster.catalog(engine);
            for (int i=0;i<models.length();i++) {
                String id=models.getJSONObject(i).optString("id"); if (id.isBlank()) continue;
                assertTrue(engine+"/"+id,choices.stream().anyMatch(c->c.engine().equals(engine) && c.id().equals(id) && c.matches(id)));
            }
        }
        var picked=choices.stream().filter(c->c.engine().equals(WorkBook.GEMINI)).findFirst().orElseThrow();
        scope.chooseProfile(picked.engine(),picked.id(),scope.effort(picked.engine(),picked.id()));
        var route=KakaoModels.selected(store);
        assertEquals(main,ScopedModels.main(store).snapshot().toString());
        assertEquals(picked.id(),route.model()); assertEquals(WorkBook.GEMINI,route.engine());
        var photo=MainRequest.of("사진 분석","선택한 사진").files(List.of(new MainRequest.Attachment("사진.jpg","image/jpeg","AQID")));
        var requests=new AtomicInteger();
        KakaoModels.Transport transport=(selection,request,guard,abort)-> {
            requests.incrementAndGet();
            assertEquals(picked.engine(),selection.getString("engine"));
            assertEquals(picked.id(),selection.getJSONObject("models").getString(picked.engine()));
            assertEquals("AQID",request.files().get(0).data()); return "분석 완료";
        };
        assertEquals("분석 완료",KakaoModels.send(route,photo,()->{},new AtomicReference<>(),transport));
        assertThrows(IllegalArgumentException.class,()->KakaoModels.send(new KakaoModels.Route(WorkBook.GROQ,"text","Groq",obj()),
            photo,()->{},new AtomicReference<>(),transport));
        assertEquals(1,requests.get());
    }
    @Test public void datedAppointmentOpensCalendarEditorWithOnlyExplicitFields() throws Exception {
        var agenda=KakaoRecipes.events(arr(obj("title","모임","date","2026-12-12","time","15:00","place","진주"),
            obj("title","불명","date","내일"),obj("title","휴가","date","2026-12-13")).toString());
        assertEquals(2,agenda.size());
        var seoul=java.time.ZoneId.of("Asia/Seoul"); var edit=agenda.get(0).edit(seoul);
        assertEquals(android.content.Intent.ACTION_INSERT,edit.getAction());
        assertEquals(android.provider.CalendarContract.Events.CONTENT_URI,edit.getData());
        assertEquals("진주",edit.getStringExtra(android.provider.CalendarContract.Events.EVENT_LOCATION));
        assertFalse(edit.hasExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME));
        assertTrue(agenda.get(1).edit(seoul).getBooleanExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY,false));
    }
    @Test public void userMacrosSaveInstructionsAndSurviveAnEditOrRename() {
        var context=org.robolectric.RuntimeEnvironment.getApplication();
        KakaoRecipes.save(context,null,"오후 일정","모임방 마지막 질문에 인용 답장해 줘");
        var old=KakaoRecipes.list(context).get(0);
        assertThrows(IllegalArgumentException.class,()->KakaoRecipes.save(context,null,old.name(),"다른 작업"));
        KakaoRecipes.save(context,old,"일정 알림",old.goal());
        var saved=KakaoRecipes.list(context); assertEquals(1,saved.size()); assertEquals("일정 알림",saved.get(0).name());
        assertEquals(old.goal(),saved.get(0).goal()); KakaoRecipes.delete(context,saved.get(0));
        assertTrue(KakaoRecipes.list(context).isEmpty());
    }

    @Test public void implicitPhotoQuestionsDraftsAndSendsTakeDifferentPaths() throws Exception {
        var read=dev.jun.gyeot.core.KakaoLook.Task.READ;
        var draft=dev.jun.gyeot.core.KakaoLook.Task.DRAFT;
        var reply=dev.jun.gyeot.core.KakaoLook.Task.REPLY;
        var control=dev.jun.gyeot.core.KakaoLook.Task.CONTROL;
        assertEquals(read, dev.jun.gyeot.core.KakaoLook.task("이거 어때보여?", ""));
        assertEquals(draft, dev.jun.gyeot.core.KakaoLook.task("마지막 질문에 뭐라고 답장하면 좋을까?", ""));
        assertEquals(draft, dev.jun.gyeot.core.KakaoLook.task("사진 보고 답장 초안만. 보내지 마", ""));
        assertEquals(reply, dev.jun.gyeot.core.KakaoLook.task("‘이거 어때보여?’에 답장해 줘",""));
        assertEquals(control, dev.jun.gyeot.core.KakaoLook.task("‘좋아’라고 답장해 줘", ""));
        assertEquals(control, dev.jun.gyeot.core.KakaoLook.task("마지막 질문에 답장해 줘","정해 둔 문구"));
        assertEquals(control, dev.jun.gyeot.core.KakaoLook.task("이 사진 저장해 줘",""));
        assertFalse(KakaoVisualTask.answer("{\"status\":\"unclear\",\"text\":\"사진이 가려졌어요.\"}").ready());
        assertThrows(org.json.JSONException.class,()->KakaoVisualTask.answer("{\"text\":\"전송해요\"}"));
        assertFalse(KakaoModels.readsImages(WorkBook.CHATGPT,"text-test",
            arr(obj("id","text-test","input_modalities",arr("text")))));
    }
}
