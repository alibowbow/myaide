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
