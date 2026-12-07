package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.patches.download.gallery.GalleryItem;
import app.morphe.extension.instagram.patches.download.gallery.GalleryStore;
import app.morphe.extension.instagram.patches.download.gallery.GalleryTab;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadUtilsInstantsTest {
    private static MediaData media(String url) {
        return new MediaData(null) {
            @Override public String getMediaLink() { return url; }
        };
    }

    private static GalleryItem item(String account, String kind) {
        return new GalleryItem(GalleryTab.INSTANTS, kind, "alice", "11", "101_11", null, account, 5000L);
    }

    @Test
    public void privateIsNeverReplacedWithPublicStorageWhenGalleryCannotOpen() throws Exception {
        // SDK 29 cannot open the private gallery; a caller must skip, never silently change this target.
        DownloadRequest request = DownloadUtils.instantRequest(media("https://example.com/photo.jpg"),
                item("33", GalleryItem.PHOTO), GalleryStore.captureEpoch(), false);
        assertNotNull(request.privateTarget);
        assertNull(request.publicationGuard);
        assertTrue(request.quiet);
        assertEquals(DownloadRequest.ConflictPolicy.SKIP, request.conflictPolicy);
    }

    @Test
    public void explicitPhoneRequestsHaveStableAccountScopedNamesForDurableSkip() throws Exception {
        MediaData photo = media("https://example.com/photo.jpg");
        DownloadRequest first = DownloadUtils.instantRequest(photo, item("33", GalleryItem.PHOTO), 0, true);
        DownloadRequest other = DownloadUtils.instantRequest(photo, item("44", GalleryItem.PHOTO), 0, true);
        DownloadRequest again = DownloadUtils.instantRequest(photo, item("33", GalleryItem.PHOTO), 0, true);
        assertNull(first.privateTarget);
        assertNotNull(first.publicationGuard);
        assertEquals("Instants", first.subFolder);
        assertEquals("Instant_33_101_11.jpg", first.fileName);
        assertNotEquals(first.fileName, other.fileName);
        assertEquals(first.fileName, again.fileName);
    }

    @Test
    public void videosRetainTheirOwnBytesNotTheirCover() throws Exception {
        DownloadRequest request = DownloadUtils.instantRequest(media("https://example.com/video.mp4"),
                item("33", GalleryItem.VIDEO), 0, false);
        assertEquals("https://example.com/video.mp4", request.url);
        assertTrue(request.fileName.endsWith(".mp4"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void missingAccountNeverBecomesACaptureForTheCurrentAccount() throws Exception {
        DownloadUtils.instantRequest(media("https://example.com/photo.jpg"), item(null, GalleryItem.PHOTO), 0, false);
    }
}
