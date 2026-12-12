package dev.jun.gyeot;

import android.app.Application;
import android.content.ClipboardManager;
import dev.jun.gyeot.core.MyTube;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** 마이튜브 playing: its YouTube address to copy or share (준: "마이튜브 재생시 그 유튜브 주소를 복사할 수가 없어", "공유아이콘 추가하고 유튜브주소 복사할 수 있게 해줘"). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=Application.class)
public class MyTubeShareTests {
    @Test public void theVideoPlayingHasItsAddressToCopy() {
        MyTube.Video video = new MyTube.Video("dQw4w9WgXcQ", "제목", "채널", "", "3:33", "", "");
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", MyTubeActivity.link(video));
        assertNull("nothing playing: no address", MyTubeActivity.link(null));
        Application app = RuntimeEnvironment.getApplication();
        MyTubeActivity.copyLink(app, MyTubeActivity.link(video));
        ClipboardManager clip = app.getSystemService(ClipboardManager.class);
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", String.valueOf(clip.getPrimaryClip().getItemAt(0).getText()));
    }
}
