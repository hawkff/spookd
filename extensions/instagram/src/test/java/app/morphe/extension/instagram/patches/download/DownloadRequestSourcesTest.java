package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.List;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaType;
import app.morphe.extension.instagram.constants.PostType;
import app.morphe.extension.instagram.entity.DashVideoData;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.VideoData;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadRequestSourcesTest {
    private static final String RANKED = "https://example.com/1080.mp4";

    @Before
    public void context() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    private static VideoData video(String url, int width, int height) {
        return new VideoData(null) {
            @Override public Integer getWidth() { return width; }
            @Override public Integer getHeight() { return height; }
            @Override public String getUrl() { return url; }
            @Override public String getVariantTag() { return height + "p"; }
        };
    }

    /** A video post whose ranked rendition is readable; {@code progressive} null makes its progressive link unreadable. */
    private static MediaData post(String progressive) {
        return new MediaData(null) {
            @Override public boolean isVideo() { return true; }
            @Override public PostType getPostType() { return PostType.REEL; }
            @Override public List<VideoData> getVideoVariants() {
                return Collections.singletonList(video(RANKED, 1080, 1920));
            }
            @Override public List<DashVideoData> getDashVideos() { return Collections.emptyList(); }
            @Override public String getMediaLink() throws Exception {
                if (progressive == null) throw new IllegalStateException("Unreadable progressive candidate");
                return progressive;
            }
        };
    }

    private static DownloadRequest automatic(MediaData media) throws Exception {
        return DownloadUtils.buildMediaRequest(media, media, 0, 0, MediaType.ANY, null, "fallback.mp4", null,
                0L, PostType.REEL, false, DownloadRequest.ConflictPolicy.RENAME, null);
    }

    @Test
    public void anUnreadableProgressiveLinkKeepsTheRankedRendition() throws Exception {
        DownloadRequest request = automatic(post(null));
        assertEquals(RANKED, request.url);
        assertNull(request.fallbackUrl);
        assertNotNull(request.prepareQualitySources);
    }

    @Test
    public void aReadableProgressiveLinkIsTheLastTry() throws Exception {
        DownloadRequest request = automatic(post("https://example.com/720.mp4"));
        assertEquals(RANKED, request.url);
        assertEquals("https://example.com/720.mp4", request.fallbackUrl);
    }

    @Test
    public void aLargerCoverDropsTheSmallerCoversSameResolutionStatus() {
        DownloadRequest request = new DownloadRequest("https://example.com/cover_640.jpg", null, "cover.jpg");
        request.fallbackSources.add(new DownloadRequest.Source("https://example.com/cover_640_b.jpg", null));
        request.sameResolutionFallbacks = 1;

        DownloadUtils.promoteCover(request, "https://example.com/picture_1440.jpg");

        assertEquals("https://example.com/picture_1440.jpg", request.url);
        assertEquals("https://example.com/cover_640.jpg", request.fallbackSources.get(0).url);
        assertEquals(0, request.sameResolutionFallbacks);
    }
}
