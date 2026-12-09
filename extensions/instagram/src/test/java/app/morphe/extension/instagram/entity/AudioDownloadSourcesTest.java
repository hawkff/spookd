package app.morphe.extension.instagram.entity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class AudioDownloadSourcesTest {
    private static final String ORIGINAL = "https://example.com/original.m4a";
    private static final String HIGHER = "https://example.com/audio_128k.mp4";
    private static final String MANIFEST = "<MPD type=\"static\" mediaPresentationDuration=\"PT10S\">"
            + "<Period duration=\"PT10S\"><AdaptationSet mimeType=\"audio/mp4\" contentType=\"audio\">"
            + "<Representation bandwidth=\"128000\"><BaseURL>" + HIGHER + "</BaseURL>"
            + "<SegmentBase indexRange=\"700-799\"><Initialization range=\"0-699\"/></SegmentBase>"
            + "</Representation></AdaptationSet></Period></MPD>";

    private static AudioMediaInterface sound() {
        return new AudioMediaInterface() {
            @Override public String getAudioUrl() { return ORIGINAL; }
            @Override public String getDownloadName() { return "sound"; }
            @Override public String getAudioDashManifest() { return MANIFEST; }
            @Override public Integer getDurationMs() { return 10_000; }
        };
    }

    @Test
    public void anUncachedOriginalStaysTheLastTryBehindAHigherBitrateRendition() {
        DownloadRequest request = new DownloadRequest(ORIGINAL, "Audio", "sound.m4a");
        request.localSource = url -> null; // nothing is cached
        sound().prepareDownload(request);
        assertNotNull(request.prepareQualitySources);
        request.prepareQualitySources.run();

        assertEquals(Collections.singletonList(new DownloadRequest.Source(HIGHER, null)), request.qualitySources);
        assertEquals(ORIGINAL, request.fallbackUrl);
    }
}
