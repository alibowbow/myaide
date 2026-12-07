package dev.jun.gyeot;

import android.graphics.Rect;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.URLSpan;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoDeskCore;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class KakaoLinkTests {
    private static final String PATH="https://x.com/example/status/1234567890123456789";
    private static final String URL=PATH+"?a=sample09TT&src=20";
    private static AccessibilityNodeInfo node(String id,CharSequence text,AccessibilityNodeInfo... children) {
        var n=AccessibilityNodeInfo.obtain(); n.setPackageName("com.kakao.talk");
        n.setClassName("android.view.View"); n.setViewIdResourceName("com.kakao.talk:id/"+id);
        n.setText(text); n.setEnabled(true); n.setBoundsInScreen(new Rect(0,0,800,900)); n.setVisibleToUser(true);
        for (var child:children) ((ShadowAccessibilityNodeInfo)shadowOf(n)).addChild(child);
        return n;
    }
    private static AccessibilityNodeInfo room(AccessibilityNodeInfo... rows) {
        var field=node("message_edit",null); field.setEditable(true);
        var list=node("chat_list",null,rows); list.setClassName("androidx.recyclerview.widget.RecyclerView");
        var root=node("root",null,list,field); root.setPaneTitle("테스트 방"); return root;
    }
    private static SpannableString anchor(String label,String url) {
        var s=new SpannableString(label); s.setSpan(new URLSpan(url),0,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); return s;
    }
    @Test public void replyWithLongIdSurvivesSensitiveMessageFilterAndPhysicalWraps() {
        String body="인용문에 답장\n\n긴 메시지의 본문\n"+PATH+"?a=\nsample09TT&src=20";
        assertFalse(KakaoDeskCore.worth("",body));
        var quote=node("reply_content_variant",null); quote.setContentDescription(body);
        var result=KakaoLinkScreen.read(room(node("chat_row",null,quote)),null);
        assertEquals(List.of(URL), result.urls());
        assertEquals(List.of(URL),result.page().messages().get(0).links());
        assertEquals(List.of(URL),KakaoDeskLinks.links(URL.replace("status","sta\u200btus")));
        assertEquals(List.of(URL),KakaoDeskLinks.links(anchor(URL,"")));
        assertEquals(URL,KakaoDeskLinks.intent(URL,true).getDataString());
        assertEquals(URL,KakaoDeskLinks.intent(URL,false).getDataString());
        var split=node("chat_row",null,node("body","본문 "+PATH+"?a="),node("body_continued","sample09TT&src=20"));
        assertEquals(List.of(URL),KakaoLinkScreen.read(room(split),null).urls());
    }
    @Test public void cardShowsItsRealSpanDestinationOrTargetsOnlyTheOriginalCard() {
        var exposed=node("scrap_card",null,node("title","글 제목"),node("domain",anchor("x.com",URL)));
        var resolved=KakaoLinkScreen.read(room(exposed),null);
        assertEquals(List.of(URL),resolved.urls()); assertTrue(resolved.cards().isEmpty());
        var label=node("scrap_domain","x.com"); var card=node("scrap_card",null,node("title","X에서 예시 님"),label);
        card.setClickable(true); card.setLongClickable(true);
        var taps=new AtomicInteger(); ((ShadowAccessibilityNodeInfo)shadowOf(card)).setOnPerformActionListener((a,b)->{taps.incrementAndGet();return true;});
        var share=node("share_button","공유"); share.setClickable(true);
        var root=room(node("message_row",null,card,share)); var first=KakaoLinkScreen.read(root,null);
        assertTrue(first.urls().isEmpty()); assertEquals(1,first.cards().size());
        var old=first.cards().get(0); assertEquals("X에서 예시 님",old.title());
        var now=KakaoLinkScreen.match(old,KakaoLinkScreen.read(root,null).cards());
        assertNotNull(now); assertEquals(card,now.click()); assertEquals(card,now.hold());
        assertTrue(KakaoCardActions.perform(now.click(),AccessibilityNodeInfo.ACTION_CLICK)); assertEquals(1,taps.get());
        assertNull(KakaoLinkScreen.match(old,List.of(old,old)));
        root.setPaneTitle("다른 방"); assertNull(KakaoLinkScreen.match(old,KakaoLinkScreen.read(root,null).cards()));
    }
    @Test public void metadataCanIdentifyACardWithoutOpeningItAndPhotosCountTowardTwenty() {
        var card=node("link_preview",null,node("site","x.com")); card.getExtras().putString("link_url",URL);
        var photo=node("chat_photo",null); photo.setClassName("android.widget.ImageView"); photo.setContentDescription("사진");
        var s=KakaoLinkScreen.read(room(card,photo),null);
        assertEquals(List.of(URL),s.urls()); assertTrue(s.cards().isEmpty());
        assertEquals(2,s.page().messages().size());
    }
    @Test public void hiddenComposerWithThreeListsFindsOnlyTheNativeCardAndTheActualMessageText() {
        var card=node("scrap_card",null,node("scrap_title","X에서 예시 님")); card.setLongClickable(true);
        var quoted=node("reply_header",null,node("message_text","장식 문구"));
        var msg=node("message_text",null); msg.setContentDescription("지민에게 답장\n답장\n회의 장소 알려줘\n답장 부탁해");
        var list=node("chat_list",null,card,quoted,msg); list.setClassName("androidx.recyclerview.widget.RecyclerView");
        var friends=node("friend_list",null,node("friend_profile",URL)); friends.setClassName("android.widget.ListView");
        var side=node("drawer",null,node("scrap_card","다른 카드")); side.setClassName("androidx.recyclerview.widget.RecyclerView");
        var root=node("root",null,friends,list,side); root.setPaneTitle("테스트 방");
        var scan=new KakaoChatScreen.Scan(); var snapshot=KakaoLinkScreen.read(root,scan);
        assertEquals(0,scan.fields); assertEquals(3,scan.lists); assertEquals(1,scan.cards);
        assertTrue(scan.transcript && scan.roomNamed); assertTrue(snapshot.urls().isEmpty());
        assertEquals("",snapshot.cards().get(0).host()); assertEquals(card,snapshot.cards().get(0).hold());
        var page=KakaoChatScreen.read(root);
        assertNotNull(page); assertEquals(List.of("회의 장소 알려줘\n답장 부탁해"),page.messages().stream().map(m->m.text()).toList());
    }
    @Test public void ordinaryCopyRequiresContextMenuSiblingsAndResolvesSharedHtmlOrViewUri() {
        var copy=node("label","복사"); copy.setClickable(true);
        assertNull(KakaoCardActions.copyItem(room(copy),false));
        var menu=node("surface",null,copy,node("label","답장"),node("label","전달"));
        assertEquals(copy,KakaoCardActions.copyItem(node("window",null,menu),false));
        var rich=new android.content.ClipData.Item("x.com","<a href='"+URL.replace("&","&amp;")+"'>x.com</a>",null,
            android.net.Uri.parse("content://media/1"));
        assertEquals(List.of(URL),KakaoDeskLinks.clipLinks(rich));
        var view=new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(URL));
        assertEquals(List.of(URL),KakaoDeskLinks.clipLinks(new android.content.ClipData.Item(view)));
        var send=new android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_TEXT,"x.com");
        send.setClipData(new android.content.ClipData("링크",new String[]{"text/html"},rich));
        assertEquals(List.of(URL),ShareActivity.sharedLinks(send));
        assertEquals(URL,KakaoCardActions.destination(URL,""));
        assertEquals("",KakaoCardActions.destination("x.com",""));
    }
    @Test public void copyMenuExcludesChatTextAndKeepsOnlyOneActualDestination() {
        var command=node("menu_item","링크 복사"); command.setClickable(true);
        var fake=node("message_text","주소 복사"); fake.setClickable(true);
        var root=room(fake);
        assertNull(KakaoCardActions.copyItem(root,false));
        assertEquals(command,KakaoCardActions.copyItem(node("menu",null,command),true));
        assertEquals(URL,KakaoCardActions.destination(URL,"x.com"));
        for (String bad:List.of("x.com","https://x.com","https://x.com.example.org/status/10",URL+" https://example.org/a"))
            assertEquals("",KakaoCardActions.destination(bad,"x.com"));
        assertEquals(List.of(),KakaoDeskLinks.links(anchor("x.com","javascript:test")));
        assertEquals(List.of(),KakaoDeskLinks.links(PATH+"…"));
        var password=node("chat_message",URL); password.setPassword(true);
        var web=node("content",URL); web.setClassName("android.webkit.WebView");
        assertTrue(KakaoLinkScreen.read(room(web,password),null).urls().isEmpty());
    }
}
