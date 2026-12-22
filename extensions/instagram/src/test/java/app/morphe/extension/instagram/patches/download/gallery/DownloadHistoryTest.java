package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.crimera.constants.ExtensionStrings;
import app.morphe.extension.crimera.legacydownloader.DownloadRequest;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadHistoryTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final GalleryItem POST = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO,
            "alice", "11", "22", "https://www.instagram.com/p/abc/", "33", 5000L);

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final long[] clock = {NOW};
    private final int[] limit = {500};
    private GalleryDb helper;
    private SQLiteDatabase db;
    private File dir;
    private GalleryStore gallery;
    private DownloadHistory history;

    @Before
    public void setUp() throws Exception {
        helper = new GalleryDb(RuntimeEnvironment.getApplication());
        db = helper.getWritableDatabase();
        dir = tmp.newFolder("piko_gallery");
        gallery = new GalleryStore(db, dir, tmp.newFolder("piko_gallery_thumbs"), () -> clock[0]);
        history = new DownloadHistory(db, dir, () -> clock[0], () -> limit[0]);
        DownloadHistory.instance = history;
    }

    @After
    public void tearDown() {
        DownloadHistory.instance = null;
        DownloadHistory.setListener(null);
        history.clear();
        helper.close();
    }

    @Test
    public void trackedRequestOffersRetryOnlyAfterAnErrorAndReusesItsRow() {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        assertSame(row, request.tracker);

        row.started();
        row.ended(false, null, new IOException("broken"));
        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.FAILED, entry.status);
        assertEquals("IOException: broken", entry.error);
        assertEquals("alice", entry.ownerUsername);
        assertEquals(GalleryItem.PHOTO, entry.kind);
        assertTrue(DownloadHistory.canRetry(entry.id, NOW));

        row.started();
        assertEquals(DownloadHistory.DOWNLOADING, only().status);
        assertFalse(DownloadHistory.canRetry(entry.id, NOW));

        row.ended(false, null, null);
        assertEquals(ExtensionStrings.DOWNLOAD_MEDIA_EXISTS, only().error);
        assertFalse(DownloadHistory.canRetry(entry.id, NOW));
    }

    @Test
    public void trackedRequestRecordsWhereItWasSaved() {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        row.started();
        request.fileName = "a (1).jpg";
        row.ended(true, Uri.parse("content://tree/document/a"), null);

        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.SAVED, entry.status);
        assertEquals("a (1).jpg", entry.fileName);
        assertEquals("content://tree/document/a", entry.document);
        assertFalse(entry.inGallery);
    }

    @Test
    public void trackedRequestSavedToTheGalleryPointsAtItsItem() throws Exception {
        long galleryId = gallery.publish(part(), POST, "alice", "a.jpg", GalleryStore.Conflict.RENAME);
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg"), POST);
        row.started();
        row.savedToGallery(galleryFile(galleryId), galleryId);
        row.ended(true, null, null);

        DownloadHistory.Entry entry = only();
        assertTrue(entry.inGallery);
        assertEquals(gallery.list(GalleryTab.POSTS).get(0).file, entry.galleryFile);
    }

    @Test
    public void theListenerHearsEveryChangeUntilRemoved() {
        int[] heard = {0};
        Runnable listener = () -> heard[0]++;
        DownloadHistory.setListener(listener);

        long id = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);
        history.failed(id, "IOException");
        history.restart(id);
        history.saved(id, "a.jpg", null, null, "content://a", null);
        history.clear();
        assertEquals(5, heard[0]);

        DownloadHistory.removeListener(() -> { });
        history.start(GalleryItem.PHOTO, "alice", "b.jpg", null, null);
        assertEquals(6, heard[0]);

        DownloadHistory.removeListener(listener);
        history.start(GalleryItem.PHOTO, "alice", "c.jpg", null, null);
        assertEquals(6, heard[0]);
    }

    @Test
    public void aFailedRowIsRetryableWhenTheScreenHearsOfIt() {
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg"), POST);
        row.started();
        List<Boolean> retryableWhenHeard = new ArrayList<>();
        DownloadHistory.setListener(() -> {
            DownloadHistory.Entry entry = history.list(null, null).get(0);
            if (DownloadHistory.FAILED.equals(entry.status)) retryableWhenHeard.add(DownloadHistory.canRetry(entry.id, NOW));
        });

        row.ended(false, null, new IOException("broken"));

        assertEquals(Collections.singletonList(true), retryableWhenHeard);
    }

    @Test
    public void aCancelledDownloadEndsCancelledAndRetryable() {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        row.started();
        long id = only().id;
        assertTrue(DownloadHistory.canCancel(id));

        DownloadHistory.cancel(id);
        assertFalse(DownloadHistory.canCancel(id));
        assertFalse(request.canCancel());
        row.ended(false, null, new DownloadRequest.Cancelled());

        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.CANCELLED, entry.status);
        assertNull(entry.error);
        assertTrue(DownloadHistory.canRetry(id, NOW));
        assertEquals(Collections.singletonList(id), ids(history.list(DownloadHistory.CANCELLED, null)));
        assertTrue(history.list(DownloadHistory.FAILED, null).isEmpty());
    }

    @Test(timeout = 30_000)
    public void aRetryOfACancelledDownloadCanBeCancelledAgainOnTheSameRow() throws Exception {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        boolean[] published = {false};
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override public File partFile() throws IOException { return tmp.newFile(); }
            @Override public boolean exists() { return false; }
            @Override public boolean publish(File part) {
                published[0] = true;
                return true;
            }
        };
        // Each run is cancelled from the history while it reads, as a tap on Cancel would.
        List<Boolean> cancellableWhileRunning = Collections.synchronizedList(new ArrayList<>());
        request.localFile = () -> {
            long running = history.list(null, null).get(0).id;
            cancellableWhileRunning.add(DownloadHistory.canCancel(running));
            DownloadHistory.cancel(running);
            return new java.io.ByteArrayInputStream("bytes".getBytes(StandardCharsets.UTF_8));
        };
        DownloadHistory.track(request, POST);

        new app.morphe.extension.crimera.legacydownloader.MediaDownloader(RuntimeEnvironment.getApplication())
                .enqueue(request);
        awaitEnded(1, cancellableWhileRunning);
        long id = only().id;
        assertEquals(DownloadHistory.CANCELLED, only().status);

        assertTrue(DownloadHistory.retry(RuntimeEnvironment.getApplication(), id, NOW));
        awaitEnded(2, cancellableWhileRunning);

        DownloadHistory.Entry entry = only();
        assertEquals(id, entry.id);
        assertEquals(DownloadHistory.CANCELLED, entry.status);
        assertEquals(Arrays.asList(true, true), cancellableWhileRunning);
        assertFalse(published[0]);
        assertTrue(DownloadHistory.canRetry(id, NOW));
    }

    @Test(timeout = 30_000)
    public void aRunningRetryHoldsItsMediaUntilItEnds() throws Exception {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override public File partFile() throws IOException { return tmp.newFile(); }
            @Override public boolean exists() { return false; }
            @Override public boolean publish(File part) { return true; }
        };
        java.util.concurrent.CountDownLatch reading = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch finish = new java.util.concurrent.CountDownLatch(1);
        List<Boolean> started = Collections.synchronizedList(new ArrayList<>());
        request.localFile = () -> {
            started.add(true);
            reading.countDown();
            finish.await(20, java.util.concurrent.TimeUnit.SECONDS);
            return new java.io.ByteArrayInputStream("bytes".getBytes(StandardCharsets.UTF_8));
        };
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        row.started();
        row.ended(false, null, new IOException("offline"));
        long id = only().id;

        assertTrue(DownloadHistory.retry(RuntimeEnvironment.getApplication(), id, NOW));
        assertTrue(reading.await(20, java.util.concurrent.TimeUnit.SECONDS));
        DownloadRequest tap = new DownloadRequest("https://cdn.example/a.jpg", null, "a (1).jpg");
        DownloadHistory.track(tap, POST);
        assertFalse("A tap during the retry is not saved again", DownloadHistory.claim(tap));
        finish.countDown();
        awaitEnded(1, started);

        assertEquals(DownloadHistory.SAVED, only().status);
        assertTrue(DownloadHistory.claim(tap));
        DownloadHistory.release(tap);
    }

    @Test
    public void aRetryWhileAnotherRequestSavesTheSameMediaWaitsAndStaysRetryable() throws Exception {
        Field context = Class.forName("app.morphe.extension.shared.Utils").getDeclaredField("context");
        context.setAccessible(true);
        Object oldContext = context.get(null);
        context.set(null, RuntimeEnvironment.getApplication());
        DownloadRequest running = new DownloadRequest("https://cdn.example/a.jpg", null, "a (1).jpg");
        DownloadHistory.track(running, POST);
        try {
            DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
            DownloadHistory.Row row = DownloadHistory.track(request, POST);
            row.started();
            row.ended(false, null, new IOException("offline"));
            long id = only().id;
            assertTrue(DownloadHistory.claim(running));

            assertTrue(DownloadHistory.retry(RuntimeEnvironment.getApplication(), id, NOW));

            assertEquals(DownloadHistory.FAILED, only().status);
            assertTrue(DownloadHistory.canRetry(id, NOW));
        } finally {
            DownloadHistory.release(running);
            context.set(null, oldContext);
        }
    }

    private void awaitEnded(int runs, List<Boolean> started) throws InterruptedException {
        while (started.size() < runs || DownloadHistory.DOWNLOADING.equals(history.list(null, null).get(0).status)) {
            Thread.sleep(20);
        }
    }

    @Test
    public void aSecondClaimOfTheSameMediaFailsUntilTheFirstEndsAndThenFindsItSaved() throws Exception {
        DownloadRequest first = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.Row row = DownloadHistory.track(first, POST);
        DownloadRequest second = new DownloadRequest("https://cdn.example/a.jpg", null, "a (1).jpg");
        DownloadHistory.track(second, POST);
        assertTrue(DownloadHistory.claim(first));
        assertFalse(DownloadHistory.claim(second));

        // Another chosen variant is other media; a request without a row or media id is never held.
        DownloadRequest chosen = new DownloadRequest("https://cdn.example/b.jpg", null, "b.jpg");
        DownloadHistory.track(chosen, POST, "1080");
        assertTrue(DownloadHistory.claim(chosen));
        DownloadHistory.release(chosen);
        assertTrue(DownloadHistory.claim(new DownloadRequest("https://cdn.example/c.jpg", null, "c.jpg")));

        row.started();
        long galleryId = gallery.publish(part(), POST, "alice", "a.jpg", GalleryStore.Conflict.RENAME);
        row.savedToGallery(galleryFile(galleryId), galleryId);
        row.ended(true, null, null);

        assertTrue(DownloadHistory.claim(second));
        assertTrue(DownloadHistory.savedBefore(second) != null);
        DownloadHistory.release(second);
    }

    @Test
    public void aClaimIsLetGoWhenAnotherRequestIsSavingTheSameFile() {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        assertTrue(DownloadHistory.claim(request));

        row.alreadyDownloading();

        DownloadRequest again = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.track(again, POST);
        assertTrue(DownloadHistory.claim(again));
        DownloadHistory.release(again);
    }

    @Test
    public void anAutomaticSaveOffersNoCancel() {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        request.quiet = true;
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        row.started();
        long id = only().id;

        DownloadHistory.cancel(id);

        assertFalse(DownloadHistory.canCancel(id));
        assertTrue(request.canCancel());
    }

    @Test
    public void savedCopiesAreFoundByMediaIdKindAndVariantNewestFirstWhateverTheirName() throws Exception {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.Row row = DownloadHistory.track(request, POST);
        row.started();
        request.fileName = "renamed.jpg";
        row.ended(true, Uri.parse("content://tree/document/a"), null);
        history.failed(history.start(GalleryItem.PHOTO, "alice", "b.jpg", "22", null), "IOException");
        long galleryId = gallery.publish(part(), POST, "alice", "g.jpg", GalleryStore.Conflict.RENAME);
        history.saved(history.start(GalleryItem.PHOTO, "alice", "g.jpg", "22", null), "g.jpg", galleryId,
                galleryFile(galleryId), null, null);
        history.saved(history.start(GalleryItem.PHOTO, "alice", "c.jpg", "22", null), "c.jpg", null, null,
                "content://tree/document/c", state(7));
        history.saved(history.start(GalleryItem.PHOTO, "alice", "d.jpg", "22", "1080"), "d.jpg", null, null,
                "content://tree/document/d", state(9));

        List<DownloadHistory.Copy> copies = history.savedCopies("22", GalleryItem.PHOTO, null);
        assertEquals(3, copies.size());
        assertEquals("content://tree/document/c", copies.get(0).document);
        assertEquals(Long.valueOf(7), copies.get(0).size);
        assertEquals(gallery.list(GalleryTab.POSTS).get(0).file, copies.get(1).galleryFile);
        assertEquals("content://tree/document/a", copies.get(2).document);
        assertEquals("content://tree/document/d",
                history.savedCopies("22", GalleryItem.PHOTO, "1080").get(0).document);
        assertTrue(history.savedCopies("22", GalleryItem.VIDEO, null).isEmpty());
        assertTrue(history.savedCopies("23", GalleryItem.PHOTO, null).isEmpty());

        gallery.delete(galleryId);
        assertEquals(2, history.savedCopies("22", GalleryItem.PHOTO, null).size());
    }

    @Test
    public void aCopyLaterOverwrittenByOtherMediaNoLongerCountsWhicheverRowStartedFirst() throws Exception {
        long older = history.start(GalleryItem.PHOTO, "alice", "same.jpg", "44", null);
        long newer = history.start(GalleryItem.PHOTO, "alice", "same.jpg", "22", null);
        long galleryId = gallery.publish(part(), POST, "alice", "g.jpg", GalleryStore.Conflict.RENAME);
        history.saved(history.start(GalleryItem.PHOTO, "alice", "g.jpg", "22", null), "g.jpg", galleryId,
                galleryFile(galleryId), null, null);

        // The row that started later saves first; the one that started earlier then overwrites its file.
        history.saved(newer, "same.jpg", null, null, "content://tree/document/same", state(5));
        history.saved(older, "same.jpg", null, null, "content://tree/document/same", state(6));
        // The gallery item is overwritten in place by other media.
        GalleryItem other = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", "11", "44", null, "33", null);
        assertEquals(galleryId, gallery.publish(part(), other, "alice", "g.jpg", GalleryStore.Conflict.OVERWRITE));

        assertTrue(history.savedCopies("22", GalleryItem.PHOTO, null).isEmpty());
        assertEquals("content://tree/document/same", history.savedCopies("44", GalleryItem.PHOTO, null).get(0).document);
    }

    @Test
    public void aGalleryItemOverwrittenByAnotherResolutionCountsOnlyAsTheResolutionItHolds() throws Exception {
        // 720 publishes, then 1080 overwrites the same item, but their records arrive in the reverse order.
        File low = part();
        String lowFile = GalleryStore.itemFile(low, "a.jpg");
        long galleryId = gallery.publish(low, POST, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE);
        assertEquals(lowFile, galleryFile(galleryId));
        File high = part();
        String highFile = GalleryStore.itemFile(high, "a.jpg");
        assertEquals(galleryId, gallery.publish(high, POST, "alice", "a.jpg", GalleryStore.Conflict.OVERWRITE));
        long highRow = history.start(GalleryItem.PHOTO, "alice", "a.jpg", "22", "1080");
        long lowRow = history.start(GalleryItem.PHOTO, "alice", "a.jpg", "22", "720");

        history.saved(highRow, "a.jpg", galleryId, highFile, null, null);
        history.saved(lowRow, "a.jpg", galleryId, lowFile, null, null);

        assertTrue(history.savedCopies("22", GalleryItem.PHOTO, "720").isEmpty());
        assertEquals(1, history.savedCopies("22", GalleryItem.PHOTO, "1080").size());
    }

    @Test
    public void aGalleryCopyCountsAsDownloadedOnlyWhileItsFileExists() throws Exception {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.track(request, POST);
        assertNull(DownloadHistory.savedBefore(request));

        long galleryId = gallery.publish(part(), POST, "alice", "g.jpg", GalleryStore.Conflict.RENAME);
        history.saved(history.start(GalleryItem.PHOTO, "alice", "g.jpg", "22", null), "g.jpg", galleryId,
                galleryFile(galleryId), null, null);
        DownloadHistory.Saved saved = DownloadHistory.savedBefore(request);
        assertTrue(saved != null);
        assertNull(saved.document);

        assertTrue(only().galleryFile.delete());
        assertNull(DownloadHistory.savedBefore(request));
    }

    @Test
    public void aFolderCopyThatCannotBeReadDoesNotCount() {
        DownloadRequest request = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.track(request, POST);
        history.saved(history.start(GalleryItem.PHOTO, "alice", "a.jpg", "22", null), "a.jpg", null, null,
                "content://gone.example/document/a", state(5));

        assertNull(DownloadHistory.savedBefore(request));
    }

    @Test
    public void aDuplicateRejectedWhileAnotherSavesTheFileAddsNoRow() {
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg"), POST);

        row.alreadyDownloading();

        assertTrue(history.list(null, null).isEmpty());
    }

    @Test
    public void aRetryRejectedWhileAnotherSavesTheFileStaysFailedAndRetryable() {
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg"), POST);
        row.started();
        row.ended(false, null, new IOException("broken"));

        row.alreadyDownloading();

        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.FAILED, entry.status);
        assertEquals("IOException: broken", entry.error);
        assertTrue(DownloadHistory.canRetry(entry.id, NOW));
    }

    @Test
    public void anExistingFileSkippedBeforeTheStartIsStillRecorded() {
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg"), POST);

        row.ended(false, null, null);

        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.FAILED, entry.status);
        assertEquals(ExtensionStrings.DOWNLOAD_MEDIA_EXISTS, entry.error);
        assertFalse(DownloadHistory.canRetry(entry.id, NOW));
    }

    @Test
    public void aFailureBeforeTheStartIsRecordedAndRetryable() {
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg"), POST);

        row.ended(false, null, new IOException("Download folder access is missing"));

        DownloadHistory.Entry entry = only();
        assertEquals("IOException: Download folder access is missing", entry.error);
        assertTrue(DownloadHistory.canRetry(entry.id, NOW));
    }

    @Test
    public void anExpiredLinkIsNotRetried() {
        String expired = "https://scontent.cdninstagram.com/a.jpg?oe=" + Long.toHexString(1_000_000_000L);
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest(expired, null, "a.jpg"), POST);
        row.started();
        row.ended(false, null, new IOException("gone"));

        assertFalse(DownloadHistory.canRetry(only().id, NOW));
    }

    @Test
    public void aLinkExpiringAfterTheRowWasShownIsNotEnqueued() {
        long expirySeconds = NOW / 1000 + 60;
        String url = "https://scontent.cdninstagram.com/a.jpg?oe=" + Long.toHexString(expirySeconds);
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest(url, null, "a.jpg"), POST);
        row.started();
        row.ended(false, null, new IOException("broken"));
        long id = only().id;
        assertTrue(DownloadHistory.canRetry(id, NOW));
        assertEquals(expirySeconds * 1000, DownloadHistory.retryExpiresAt(id));

        // A null context would throw if the request reached the download writer.
        assertFalse(DownloadHistory.retry(null, id, expirySeconds * 1000 + 1));
        assertFalse(DownloadHistory.canRetry(id, NOW));
        assertEquals(0, DownloadHistory.retryExpiresAt(id));
        assertEquals(DownloadHistory.FAILED, only().status);
    }

    @Test
    public void startAddsADownloadingRowWithOwnerKindAndTime() {
        long id = history.start(GalleryItem.VIDEO, "alice", "alice_1.mp4", null, null);

        DownloadHistory.Entry entry = only();
        assertEquals(id, entry.id);
        assertEquals(DownloadHistory.DOWNLOADING, entry.status);
        assertEquals(GalleryItem.VIDEO, entry.kind);
        assertEquals("alice", entry.ownerUsername);
        assertEquals("alice_1.mp4", entry.fileName);
        assertEquals(NOW, entry.startedAt);
        assertFalse(entry.inGallery);
        assertNull(entry.galleryFile);
        assertNull(entry.document);
        assertNull(entry.error);
    }

    @Test
    public void savedToTheGalleryOpensItsCurrentFileUntilTheItemIsDeleted() throws Exception {
        long galleryId = gallery.publish(part(), POST, "alice", "a.jpg", GalleryStore.Conflict.RENAME);
        long id = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);

        history.saved(id, "a.jpg", galleryId, null, null, null);

        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.SAVED, entry.status);
        assertTrue(entry.inGallery);
        assertEquals(gallery.list(GalleryTab.POSTS).get(0).file, entry.galleryFile);
        assertNull(entry.document);

        gallery.delete(galleryId);
        entry = only();
        assertTrue(entry.inGallery);
        assertNull(entry.galleryFile);
    }

    @Test
    public void savedToTheFolderKeepsTheDocumentAndTheNameItGot() {
        long id = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);

        history.saved(id, "a (1).jpg", null, null, "content://tree/document/a", null);

        DownloadHistory.Entry entry = only();
        assertEquals(DownloadHistory.SAVED, entry.status);
        assertEquals("a (1).jpg", entry.fileName);
        assertEquals("content://tree/document/a", entry.document);
        assertFalse(entry.inGallery);
        assertNull(entry.galleryFile);
    }

    @Test
    public void failedKeepsItsReasonAndRestartClearsIt() {
        long id = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);

        history.failed(id, "IOException: broken");
        assertEquals(DownloadHistory.FAILED, only().status);
        assertEquals("IOException: broken", only().error);

        history.restart(id);
        assertEquals(DownloadHistory.DOWNLOADING, only().status);
        assertNull(only().error);
    }

    @Test
    public void startKeepsOnlyTheNewestRowsNewestFirst() {
        limit[0] = 100;
        long first = 0;
        long last = 0;
        for (int i = 0; i < 105; i++) {
            last = history.start(GalleryItem.PHOTO, "alice", i + ".jpg", null, null);
            if (i == 0) first = last;
        }

        List<DownloadHistory.Entry> entries = history.list(null, null);
        assertEquals(100, entries.size());
        assertEquals(last, entries.get(0).id);
        assertEquals(first + 5, entries.get(entries.size() - 1).id);
    }

    @Test
    public void aLoweredSizeDropsTheOldestRowsAtOnceAndARaisedOneKeepsMore() {
        long last = 0;
        for (int i = 0; i < 10; i++) last = history.start(GalleryItem.PHOTO, "alice", i + ".jpg", null, null);
        int[] heard = {0};
        DownloadHistory.setListener(() -> heard[0]++);

        history.trim(4);

        List<DownloadHistory.Entry> entries = history.list(null, null);
        assertEquals(4, entries.size());
        assertEquals(last, entries.get(0).id);
        assertEquals(last - 3, entries.get(3).id);
        assertEquals(1, heard[0]);

        limit[0] = 6;
        for (int i = 0; i < 3; i++) history.start(GalleryItem.PHOTO, "alice", "more" + i + ".jpg", null, null);
        assertEquals(6, history.count());
    }

    @Test
    public void listFiltersByStatusAndKind() {
        long failedPhoto = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);
        history.failed(failedPhoto, "IOException");
        long savedVideo = history.start(GalleryItem.VIDEO, "alice", "b.mp4", null, null);
        history.saved(savedVideo, "b.mp4", null, null, "content://b", null);
        long savedAudio = history.start(GalleryItem.AUDIO, "alice", "c.m4a", null, null);
        history.saved(savedAudio, "c.m4a", null, null, "content://c", null);
        history.start(GalleryItem.VIDEO, "alice", "d.mp4", null, null);

        assertEquals(4, history.list(null, null).size());
        assertEquals(Collections.singletonList(failedPhoto), ids(history.list(DownloadHistory.FAILED, null)));
        assertEquals(Arrays.asList(savedAudio, savedVideo), ids(history.list(DownloadHistory.SAVED, null)));
        assertEquals(Collections.singletonList(savedVideo),
                ids(history.list(DownloadHistory.SAVED, GalleryItem.VIDEO)));
        assertEquals(2, history.list(null, GalleryItem.VIDEO).size());
        assertTrue(history.list(DownloadHistory.FAILED, GalleryItem.AUDIO).isEmpty());
    }

    private static List<Long> ids(List<DownloadHistory.Entry> entries) {
        List<Long> ids = new ArrayList<>();
        for (DownloadHistory.Entry entry : entries) ids.add(entry.id);
        return ids;
    }

    @Test
    public void theSizeIsKeptBetweenOneRowAndTheLargestChoice() {
        limit[0] = 0;
        long id = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);
        assertEquals(id, only().id);

        limit[0] = Integer.MAX_VALUE;
        for (int i = 0; i < DownloadHistory.MAX_LIMIT + 2; i++) {
            history.start(GalleryItem.PHOTO, "alice", i + ".jpg", null, null);
        }
        assertEquals(DownloadHistory.MAX_LIMIT, history.count());
    }

    @Test
    public void anotherProcessFindsDownloadingRowsFailedWithoutAReason() {
        long running = history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);
        long saved = history.start(GalleryItem.PHOTO, "alice", "b.jpg", null, null);
        history.saved(saved, "b.jpg", null, null, "content://b", null);

        history = new DownloadHistory(db, dir, () -> clock[0], () -> limit[0]);

        for (DownloadHistory.Entry entry : history.list(null, null)) {
            if (entry.id == running) {
                assertEquals(DownloadHistory.FAILED, entry.status);
                assertNull(entry.error);
            } else {
                assertEquals(DownloadHistory.SAVED, entry.status);
            }
        }
    }

    @Test
    public void clearDeletesEveryRowButNoGalleryItem() throws Exception {
        long galleryId = gallery.publish(part(), POST, "alice", "a.jpg", GalleryStore.Conflict.RENAME);
        history.saved(history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null), "a.jpg", galleryId, null, null,
                null);
        history.start(GalleryItem.PHOTO, "bob", "b.jpg", null, null);

        history.clear();

        assertTrue(history.list(null, null).isEmpty());
        assertEquals(1, gallery.list(GalleryTab.POSTS).size());
    }

    @Test
    public void reasonLeavesOutMessagesWithAUrlAndStaysShort() {
        assertEquals("FileNotFoundException",
                DownloadHistory.reason(new FileNotFoundException("https://scontent.cdninstagram.com/v/a.jpg?oe=1")));
        assertEquals("IOException: Download folder access is missing",
                DownloadHistory.reason(new IOException("Download folder access is missing")));
        assertEquals("IllegalStateException", DownloadHistory.reason(new IllegalStateException()));
        assertEquals(160, DownloadHistory.reason(new IOException(new String(new char[400]).replace('\0', 'x'))).length());
    }

    @Test
    public void upgradingAVersionOneGalleryAddsTheHistoryAndFavoritesAndKeepsItems() {
        helper.close();
        Application app = RuntimeEnvironment.getApplication();
        app.deleteDatabase(GalleryDb.DB_NAME);
        File path = app.getDatabasePath(GalleryDb.DB_NAME);
        path.getParentFile().mkdirs();
        SQLiteDatabase old = SQLiteDatabase.openOrCreateDatabase(path, null);
        old.execSQL("CREATE TABLE gallery_items (id INTEGER PRIMARY KEY AUTOINCREMENT, file TEXT NOT NULL UNIQUE,"
                + " tab TEXT NOT NULL, kind TEXT NOT NULL, file_name TEXT NOT NULL, sub_folder TEXT,"
                + " owner_username TEXT, owner_id TEXT, media_id TEXT, link TEXT, account_id TEXT,"
                + " saved_at INTEGER NOT NULL, taken_at INTEGER, size_bytes INTEGER NOT NULL, duration_ms INTEGER)");
        old.execSQL("INSERT INTO gallery_items (file, tab, kind, file_name, saved_at, size_bytes)"
                + " VALUES ('a.jpg', 'posts', 'photo', 'a.jpg', 1, 1)");
        old.setVersion(1);
        old.close();

        helper = new GalleryDb(app);
        db = helper.getWritableDatabase();

        assertEquals(1, DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM gallery_items", null));
        history = new DownloadHistory(db, dir, () -> clock[0], () -> limit[0]);
        history.start(GalleryItem.PHOTO, "alice", "a.jpg", null, null);
        assertEquals(1, DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM download_history", null));
        db.execSQL("INSERT INTO gallery_favorites (vault, item_id) VALUES (0, 1)");
        db.execSQL("DELETE FROM gallery_items");
        assertEquals(0, DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM gallery_favorites", null));
    }

    private String galleryFile(long galleryId) {
        return DatabaseUtils.stringForQuery(db, "SELECT file FROM gallery_items WHERE id = ?",
                new String[]{String.valueOf(galleryId)});
    }

    private static DownloadHistory.Copy state(long size) {
        return new DownloadHistory.Copy(null, size, null, null);
    }

    private DownloadHistory.Entry only() {
        List<DownloadHistory.Entry> entries = history.list(null, null);
        assertEquals(1, entries.size());
        return entries.get(0);
    }

    private File part() throws IOException {
        File part = gallery.partFile();
        Files.write(part.toPath(), "content".getBytes(StandardCharsets.UTF_8));
        return part;
    }
}
