package dev.jun.gyeot;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import dev.jun.gyeot.core.MainRequest;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** A foreground read session. The user's finger moves the transcript; this class only observes it. */
final class KakaoScrollRead {
    static final class Transcript {
        private final ArrayList<List<Message>> sections=new ArrayList<>();
        private static final int MESSAGE_LIMIT=500, CHAR_LIMIT=90000;
        boolean full;
        int size() { return sections.stream().mapToInt(List::size).sum(); }
        // Keep repeated short replies in order. Only an overlapping run (or actual row indices) joins two pages.
        private static List<Message> join(List<Message> a,List<Message> b) {
            if (Collections.indexOfSubList(a,b)>=0) return a;
            if (Collections.indexOfSubList(b,a)>=0) return b;
            for (int n=Math.min(a.size(),b.size());n>0;n--) {
                if (a.subList(a.size()-n,a.size()).equals(b.subList(0,n))) {
                    var all=new ArrayList<>(a); all.addAll(b.subList(n,b.size())); return all;
                }
                if (b.subList(b.size()-n,b.size()).equals(a.subList(0,n))) {
                    var all=new ArrayList<>(b); all.addAll(a.subList(n,a.size())); return all;
                }
            }
            int aEnd=a.get(a.size()-1).row(), bEnd=b.get(b.size()-1).row();
            if (aEnd>=0 && aEnd+1==b.get(0).row()) { var all=new ArrayList<>(a); all.addAll(b); return all; }
            if (bEnd>=0 && bEnd+1==a.get(0).row()) { var all=new ArrayList<>(b); all.addAll(a); return all; }
            return null;
        }
        void add(List<Message> incoming,int direction) {
            if (incoming.isEmpty() || full) return;
            List<Message> page=List.copyOf(incoming);
            var next=new ArrayList<>(sections);
            int position=direction<0?0:next.size();
            int first=page.get(0).row();
            if (first>=0) {
                position=0;
                while (position<next.size() && next.get(position).get(0).row()<first) position++;
            }
            boolean merged=false;
            for (int i=0;i<next.size();) {
                var joined=join(next.get(i),page);
                if (joined==null) { i++; continue; }
                page=joined; next.remove(i); position=merged?Math.min(position,i):i; merged=true; i=0;
            }
            next.add(Math.min(position,next.size()),page);
            int count=0, chars=0;
            for (var section:next) for (var m:section) { count++; chars+=m.text().length(); }
            if (count>MESSAGE_LIMIT || chars>CHAR_LIMIT) { full=true; return; }
            sections.clear(); sections.addAll(next);
        }
        List<String> lines() {
            var lines=new ArrayList<String>();
            for (var section:sections) {
                if (!lines.isEmpty()) lines.add("[화면을 건너뛴 구간]");
                for (var m:section) lines.add(m.attributed());
            }
            return List.copyOf(lines);
        }
    }
    final KakaoChatScreen.Page origin;
    final Transcript transcript=new Transcript();
    private final PhoneService service;
    private final BooleanSupplier allowed;
    private final KakaoDeskPhoto.Veil veil;
    private final Consumer<String> status;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final List<MainRequest.Attachment> photos=new ArrayList<>();
    private final List<String> captions=new ArrayList<>();
    private final List<byte[]> digests=new ArrayList<>();
    private final Runnable read=this::sample;
    private List<Message> previous=List.of(), captured=List.of();
    private List<KakaoChatScreen.Photo> capturedPositions=List.of();
    private int direction;
    private boolean stopped, paused, capturing;
    private Runnable finishing;
    KakaoScrollRead(PhoneService service,KakaoChatScreen.Page origin,BooleanSupplier allowed,KakaoDeskPhoto.Veil veil,Consumer<String> status) {
        this.service=service; this.origin=origin; this.allowed=allowed; this.veil=veil; this.status=status;
    }
    void start() { service.watchChatScroll(true); sample(); }
    List<String> lines() { var lines=new ArrayList<>(transcript.lines()); lines.addAll(captions); return List.copyOf(lines); }
    List<MainRequest.Attachment> photos() { return List.copyOf(photos); }
    void scroll(int window,int delta) {
        if (stopped || paused || finishing!=null || window!=origin.window()) return;
        if (delta!=0) direction=Integer.signum(delta);
        if (!main.hasCallbacks(soon)) main.postDelayed(soon,90);
    }
    private final Runnable soon=this::sample;
    private void sample() {
        if (stopped || paused || finishing!=null) return;
        main.removeCallbacks(read); main.removeCallbacks(soon);
        if (!allowed.getAsBoolean()) { pause("읽기를 중단했어요."); return; }
        var root=KakaoChatScreen.conversationRoot(service);
        var page=KakaoChatScreen.read(root);
        if (!origin.sameRoom(page)) { pause("방이 바뀌어 여기까지 읽었어요."); return; }
        if (KakaoDeskPhoto.secret(root,KakaoChatScreen.bounds(page.list()))) { pause("대화 영역에 인증 정보가 보여 읽기를 멈췄어요."); return; }
        boolean stable=previous.equals(page.messages());
        if (!stable) { previous=page.messages(); transcript.add(previous,direction); update(""); }
        if (transcript.full) { pause("한 번에 읽을 수 있는 분량을 채웠어요."); return; }
        if (stable) capture(page);
        main.postDelayed(read,stable?1100:350);
    }
    private void capture(KakaoChatScreen.Page page) {
        if (capturing || photos.size()>=6 || page.photos().isEmpty()
                || captured.equals(page.messages()) && capturedPositions.equals(page.photos())) return;
        Rect listBounds=KakaoChatScreen.bounds(page.list());
        if (page.photos().stream().noneMatch(p->listBounds.contains(p.screen()))) return;
        captured=page.messages(); capturedPositions=page.photos(); capturing=true;
        KakaoDeskPhoto.frame(service,()->KakaoChatScreen.conversationRoot(service),()->!stopped && !paused && allowed.getAsBoolean(),veil,true,
            (pixels,now,why,state)->{
                try {
                    if (pixels==null || !KakaoDeskPhoto.sameContent(page,now) || stopped || paused) return;
                    Rect area=KakaoChatScreen.bounds(now.list()); if (area.isEmpty()) return;
                    for (var photo:now.photos()) {
                        if (photos.size()>=6) break;
                        Rect box=photo.screen();
                        if (!area.contains(box) || box.isEmpty()) continue;
                        float sx=(float)pixels.getWidth()/area.width(), sy=(float)pixels.getHeight()/area.height();
                        int x=Math.round((box.left-area.left)*sx), y=Math.round((box.top-area.top)*sy);
                        int w=Math.round((box.right-area.left)*sx)-x, h=Math.round((box.bottom-area.top)*sy)-y;
                        if (w<=0 || h<=0) continue;
                        var part=Bitmap.createBitmap(pixels,x,y,w,h);
                        var small=KakaoDeskPhoto.fit(part,1400);
                        var bytes=new ByteArrayOutputStream(); boolean encoded=small.compress(Bitmap.CompressFormat.JPEG,89,bytes);
                        if (small!=part) small.recycle(); if (part!=pixels) part.recycle(); if (!encoded) continue;
                        byte[] jpg=bytes.toByteArray();
                        byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(jpg);
                        if (digests.stream().anyMatch(d->Arrays.equals(d,hash))) continue;
                        digests.add(hash);
                        String name="스크롤 사진 "+(photos.size()+1)+".jpg";
                        int at=now.messages().indexOf(photo.message());
                        String nearby=at<0?"":now.messages().subList(Math.max(0,at-2),Math.min(now.messages().size(),at+4))
                            .stream().map(Message::attributed).collect(java.util.stream.Collectors.joining(" / "));
                        captions.add(name+" 부근 대화 · "+nearby);
                        photos.add(new MainRequest.Attachment(name,"image/jpeg",java.util.Base64.getEncoder().encodeToString(jpg)));
                    }
                    update("");
                } catch (Exception unusable) { /* The transcript is still available. */ }
                finally {
                    if (pixels!=null) pixels.recycle();
                    capturing=false; if (finishing!=null) finishNow();
                }
            });
    }
    private void update(String suffix) {
        status.accept("메시지 "+transcript.size()+"개 · 사진 "+photos.size()+"장"+(suffix.isBlank()?"":"\n"+suffix));
    }
    private void pause(String reason) {
        paused=true; service.watchChatScroll(false); main.removeCallbacks(read); main.removeCallbacks(soon); update(reason);
    }
    void finish(Runnable next) {
        if (stopped || finishing!=null) return;
        sample();
        if (!paused && !capturing && !previous.isEmpty()) {
            var page=KakaoChatScreen.page(service);
            if (origin.sameRoom(page)) capture(page);
        }
        finishing=next;
        if (capturing && !paused) { update("마지막 사진을 확인하고 있어요."); main.postDelayed(timeout,2200); }
        else finishNow();
    }
    private final Runnable timeout=this::finishNow;
    private void finishNow() { Runnable next=finishing; stop(); if (next!=null) next.run(); }
    void stop() {
        stopped=true; finishing=null; service.watchChatScroll(false);
        main.removeCallbacks(read); main.removeCallbacks(soon); main.removeCallbacks(timeout);
    }
}
