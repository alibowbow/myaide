package dev.jun.gyeot;

import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One explicit button press authorizes one exact message in the reviewed conversation. */
final class KakaoReplySender {
    record Result(boolean sent, boolean attempted, String detail) {}
    private final PhoneService service;
    private final AppStore store;
    private final KakaoChatScreen.Page room;
    private final String body;
    private final BooleanSupplier active;
    private final Consumer<Result> done;
    private final Handler main=new Handler(Looper.getMainLooper());
    private KakaoDeskTools.Lease lease;
    private boolean opened, typed, attempted;
    private int polls;
    private long before;

    KakaoReplySender(PhoneService service,AppStore store,KakaoChatScreen.Page room,String body,
                     BooleanSupplier active,Consumer<Result> done) {
        this.service=service; this.store=store; this.room=room; this.body=body; this.active=active; this.done=done;
    }

    void start() {
        try {
            if (body.isBlank() || room==null || !active.getAsBoolean() || !store.screenView())
                throw new IllegalStateException("보낼 문구와 채팅방을 확인해 주세요.");
            lease=KakaoDeskTools.beginBound(store);
            step();
        } catch (RuntimeException refused) { finish(false,refused.getMessage()); }
    }
    private void step() {
        try {
            lease.task().check();
            if (!active.getAsBoolean() || !store.phoneControl() || !store.screenView() || SecurityWatch.paused(service))
                throw new IllegalStateException("답장 전송을 중단했어요.");
            var root=KakaoChatScreen.conversationRoot(service);
            var scan=new KakaoChatScreen.Scan();
            var page=KakaoChatScreen.read(root,scan,false);
            if (!room.sameRoom(page)) throw new IllegalStateException("답장을 작성한 채팅방을 다시 열어 주세요.");
            service.guardChatWindow(root);
            var field=scan.composer;
            if (attempted) {
                if (count(page)>before && field!=null && writable(field) && fieldText(field).isBlank()) {
                    finish(true,"이 방에 새 답장 말풍선이 생겼어요."); return;
                }
            } else {
                if (field==null || !field.isVisibleToUser() || !field.isEnabled())
                    throw new IllegalStateException("이 방의 메시지 입력칸을 찾지 못했어요.");
                Rect at=KakaoChatScreen.bounds(field), pane=KakaoChatScreen.bounds(page.list());
                if (at.centerX()<pane.left || at.centerX()>=pane.right || !visible(root,at))
                    throw new IllegalStateException("채팅방의 입력칸이 보이게 해 주세요.");
                if (!writable(field)) {
                    if (!opened) { opened=true; field.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
                } else if (body.equals(fieldText(field))) {
                    var button=PhoneService.chatSendButton(root,field,pane);
                    if (button!=null && visible(root,KakaoChatScreen.bounds(button))) {
                        before=count(page); attempted=true; polls=0;
                        button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    }
                } else if (!typed) {
                    if (!fieldText(field).isBlank())
                        throw new IllegalStateException("카톡 입력칸에 작성 중인 문구가 있어요. 보관하거나 지운 뒤 다시 눌러 주세요.");
                    Bundle args=new Bundle();
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,body);
                    if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))
                        throw new IllegalStateException("입력칸에 문구를 넣지 못했어요.");
                    typed=true;
                }
            }
            if (++polls>=14) { finish(false,attempted?"전송 버튼을 눌렀지만 새 말풍선을 확인하지 못했어요. 카톡에서 확인해 주세요.":"입력칸과 전송 버튼을 확인하지 못했어요. 카톡 화면을 확인해 주세요."); return; }
            main.postDelayed(this::step,220);
        } catch (RuntimeException stopped) { finish(false,stopped.getMessage()); }
    }
    private static boolean writable(AccessibilityNodeInfo field) {
        return field.isEditable() || field.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
    }
    private static String fieldText(AccessibilityNodeInfo field) {
        return field.isShowingHintText() || field.getText()==null ? "" : field.getText().toString();
    }
    private boolean visible(AccessibilityNodeInfo root, Rect box) {
        int x=box.centerX(), y=box.centerY();
        var window=KakaoChatScreen.windowForArea(service,new Rect(x,y,x+1,y+1));
        return window!=null && window.getWindowId()==root.getWindowId();
    }
    private long count(KakaoChatScreen.Page page) {
        long parsed=page.messages().stream().filter(m->!m.photo() && body.equals(m.text())).count();
        // Custom-drawn bubbles sometimes expose their words without a recognized message resource ID.
        var queue=new java.util.ArrayDeque<AccessibilityNodeInfo>(); queue.add(page.list()); long exact=0;
        for (int seen=0;!queue.isEmpty() && seen<600;seen++) {
            var n=queue.removeFirst();
            if (!n.isVisibleToUser() || n.isEditable() || n.isPassword() ||
                    dev.jun.gyeot.core.KakaoChatPreview.replyDecoration(n.getViewIdResourceName())) continue;
            if (n.getText()!=null && body.contentEquals(n.getText()) || n.getContentDescription()!=null && body.contentEquals(n.getContentDescription())) {
                exact++; continue;
            }
            for (int i=0;i<n.getChildCount();i++) { var child=n.getChild(i); if (child!=null) queue.addLast(child); }
        }
        return Math.max(parsed,exact);
    }
    private void finish(boolean sent,String detail) {
        if (lease!=null) { KakaoDeskTools.end(lease); lease=null; }
        done.accept(new Result(sent,attempted,detail==null?"전송 상태를 확인할 수 없어요.":detail));
    }
}
