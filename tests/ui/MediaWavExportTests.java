package dev.jun.gyeot;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Android 저장소 제공자의 WAV MIME 별칭과 잘못된 형식을 구분한다. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=GyeotApp.class)
public class MediaWavExportTests {
    @Test public void androidWavAliasesAreAccepted() {
        String name = "DM_bgm_bed_space_flow_v3_a.wav";
        for (String mime : new String[]{"audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave", "AUDIO/X-WAV"}) {
            assertTrue(mime, SharedMediaOutput.matchesOutputMime(name, "audio/wav", mime));
        }
        assertTrue(SharedMediaOutput.matchesOutputMime("narration.WAV", "audio/wav", "audio/x-wav"));
    }
    @Test public void unknownAndUnrelatedTypesAreRejected() {
        for (String mime : new String[]{"application/octet-stream", "audio/mpeg", "audio/mp4", "video/mp4", "image/png", "text/plain", "audio/x-wav-extra", ""}) {
            assertFalse(mime, SharedMediaOutput.matchesOutputMime("narration.wav", "audio/wav", mime));
        }
        assertFalse(SharedMediaOutput.matchesOutputMime("narration.wav", "audio/wav", null));
        assertFalse(SharedMediaOutput.matchesOutputMime(null, "audio/wav", "audio/x-wav"));
        assertFalse(SharedMediaOutput.matchesOutputMime("narration.wav", null, "audio/wav"));
    }
    @Test public void aliasesOnlyApplyToRequestedWavFiles() {
        assertFalse(SharedMediaOutput.matchesOutputMime("movie.mp4", "audio/wav", "audio/x-wav"));
        assertFalse(SharedMediaOutput.matchesOutputMime("voice.wav.txt", "audio/wav", "audio/wave"));
        assertFalse(SharedMediaOutput.matchesOutputMime("voice.wav", "audio/mpeg", "audio/x-wav"));
        assertFalse(SharedMediaOutput.matchesOutputMime("voice.wav", "video/mp4", "audio/wav"));
    }
    @Test public void exactOriginalTypesStillWork() {
        assertTrue(SharedMediaOutput.matchesOutputMime("movie.mp4", "video/mp4", "video/mp4"));
        assertTrue(SharedMediaOutput.matchesOutputMime("cover.png", "image/png", "image/png"));
        assertTrue(SharedMediaOutput.matchesOutputMime("bed.mp3", "audio/mpeg", "audio/mpeg"));
        assertTrue(SharedMediaOutput.matchesOutputMime("backup.json", "application/json", "application/json"));
    }
}
