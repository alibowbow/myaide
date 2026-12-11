package dev.jun.gyeot;

import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import dev.jun.gyeot.core.KakaoChatPreview.Message;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class KakaoDateTests {
    @Test public void periodRespectsLeapDaysAndExportTimestamps() {
        assertEquals(LocalDate.of(2024,12,31), KakaoPeriod.parse("2024").last());
        assertEquals(LocalDate.of(2024,2,29), KakaoPeriod.parse("2024-02").last());
        assertThrows(IllegalArgumentException.class, () -> KakaoPeriod.parse("2023-02-29"));
        assertEquals(LocalDate.of(2024,5,17), KakaoPeriod.date("2024년 5월 17일 오후 2:03, 철수 : 회비"));
        assertEquals(LocalDate.of(2024,5,17), KakaoPeriod.date("--------- 2024년 5월 17일 금요일 ---------"));
        assertEquals(LocalDate.of(2024,5,17), KakaoPeriod.date("2024. 5. 17. 오후 2:03, 철수 : 회비"));
        assertNull(KakaoPeriod.date("2024년 5월 17일 여행 가자"));
        assertTrue(KakaoCalendar.control(true, "com.kakao.talk:id/search_calendar", ""));
        assertFalse(KakaoCalendar.control(true, null, "달력 사진"));
    }
    @Test public void byteIndexSeeksOnlyTheRequestedYearAndMonthAcrossCrLfAndUtf16() throws Exception {
        String text="대화 내보내기\r\n2023년 12월 31일 일요일\r\n제외 회비\r\n2024년 2월 29일 목요일\r\n회비 회비😀\r\n2024년 5월 1일 수요일\r\n다른 회비\r\n2025년 1월 1일 수요일\r\n제외";
        for (var charset : List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16)) {
            byte[] data=text.getBytes(charset); var index=new KakaoExportIndex();
            try(var reader=new KakaoExportIndex.Reader(new ByteArrayInputStream(data),null,0)) {
                index.encoding=reader.encoding; int row=0;
                while(true) { long start=reader.offset; String line=reader.next(); if(line==null) break; index.row(row++,start,line); }
                index.finish(row,reader.offset);
            }
            assertEquals(1,index.range(KakaoPeriod.parse("2024")).size());
            assertEquals(4,index.range(KakaoPeriod.parse("2024")).get(0).end().row()-index.range(KakaoPeriod.parse("2024")).get(0).first().row());
            var span=index.range(KakaoPeriod.parse("2024-02")).get(0);
            assertEquals(3,span.first().row()); assertEquals(5,span.end().row());
            try(var reader=new KakaoExportIndex.Reader(new ByteArrayInputStream(data),index.encoding,span.first().offset())) {
                assertEquals("2024년 2월 29일 목요일",reader.next()); assertEquals("회비 회비😀",reader.next());
                assertEquals(span.end().offset(),reader.offset);
            }
            assertTrue(index.range(KakaoPeriod.parse("2022")).isEmpty());
        }
    }
    @Test public void twoThousandRowsAreSkippedByDateAndOnlyThatDayIsSearched() {
        int count=2048;
        var row=new AtomicInteger(40); var probes=new AtomicInteger();
        var list=AccessibilityNodeInfo.obtain(); list.setCollectionInfo(AccessibilityNodeInfo.CollectionInfo.obtain(count,1,false));
        list.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION);
        list.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        ((ShadowAccessibilityNodeInfo)shadowOf(list)).setOnPerformActionListener((act,args)->{
            if(act!=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.getId()) return false;
            row.set(Math.min(count-6,args.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT))); probes.incrementAndGet(); return true;
        });
        LocalDate start=LocalDate.of(2018,1,1), day=start.plusDays(1600);
        Supplier<KakaoChatScreen.Page> visible=()->new KakaoChatScreen.Page(3,"모임",list,
            IntStream.range(row.get(),row.get()+6).mapToObj(i->new Message(i,"같은 단어 단어 "+i)).toList(),List.of(),List.of(),
            IntStream.range(row.get(),row.get()+6).mapToObj(start::plusDays).toList());
        var found=new ArrayList<KakaoTextSearch.Hit>(); var status=new ArrayList<KakaoChatScreen.Result>();
        var bodyReads=new AtomicInteger();
        new KakaoDateSearch(visible,()->{bodyReads.incrementAndGet(); return visible.get();},()->true,()->false,KakaoPeriod.parse(day.toString()),"단어",new KakaoDateSearch.Listener(){
            public void progress(int read,int matches) {}
            public void done(KakaoChatScreen.Result result,List<KakaoTextSearch.Hit> matches) {found.addAll(matches); status.add(result);}
        }).start(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertEquals(1,status.size()); assertEquals(KakaoDeskLog.State.DONE,status.get(0).state());
        assertEquals(1,bodyReads.get()); assertEquals(2,found.size()); assertEquals(1600,found.get(0).message().row()); assertTrue(probes.get()<20);
        assertTrue(status.get(0).source().contains("메시지 1개")); assertEquals(40,row.get());
        status.clear(); bodyReads.set(0);
        new KakaoDateSearch(visible,()->{bodyReads.incrementAndGet(); return visible.get();},()->true,()->false,
            KakaoPeriod.parse(day.toString()),"",new KakaoDateSearch.Listener() {
                public void progress(int read,int matches) {}
                public void done(KakaoChatScreen.Result result,List<KakaoTextSearch.Hit> ignored) { status.add(result); }
            }).start(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertEquals(1600,row.get()); assertEquals(0,bodyReads.get()); assertEquals(KakaoDeskLog.State.JUMPED,status.get(0).state());
    }
}
