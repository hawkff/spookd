package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowContentResolver;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.crimera.legacydownloader.StorageUtils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class InstantPublicCaptureTest {
    private static final String AUTHORITY = "instants.capture.test";
    private static final byte[] BYTES = "complete capture bytes".getBytes(StandardCharsets.UTF_8);
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private GalleryDb helper;
    private GalleryStore store;
    private PublicDocuments provider;
    private Context app;
    private Field contextField;
    private Object oldContext;

    @Before
    public void setup() throws Exception {
        app = RuntimeEnvironment.getApplication();
        contextField = Class.forName("app.morphe.extension.shared.Utils").getDeclaredField("context");
        contextField.setAccessible(true);
        oldContext = contextField.get(null);
        contextField.set(null, app);
        provider = new PublicDocuments();
        provider.directory = tmp.newFolder("public");
        ProviderInfo info = new ProviderInfo();
        info.authority = AUTHORITY;
        info.exported = true;
        info.grantUriPermissions = true;
        info.readPermission = "android.permission.MANAGE_DOCUMENTS";
        info.writePermission = "android.permission.MANAGE_DOCUMENTS";
        provider.attachInfo(app, info);
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider);
        Uri tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root");
        app.grantUriPermission(app.getPackageName(), tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION | android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        app.getContentResolver().takePersistableUriPermission(tree,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        StorageUtils.saveCustomTreeUri(tree);
        helper = new GalleryDb(app);
        store = new GalleryStore(helper.getWritableDatabase(), tmp.newFolder("gallery"), tmp.newFolder("thumbs"), System::currentTimeMillis);
    }

    @After
    public void cleanup() throws Exception {
        if (helper != null) helper.close();
        if (contextField != null) contextField.set(null, oldContext);
    }

    @Test
    public void clearCancelsBothFetchingAndQueuedPublicCapturesBeforeAnyDocumentIsCreated() throws Exception {
        CountDownLatch fetching = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Result result = new Result(2);
        DownloadRequest first = request("first.jpg", result);
        first.localSource = () -> {
            fetching.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("Timed out");
            return new ByteArrayInputStream(BYTES);
        };
        MediaDownloader downloader = new MediaDownloader(app);
        downloader.enqueue(first);
        assertTrue(fetching.await(5, TimeUnit.SECONDS));
        downloader.enqueue(request("queued.jpg", result));
        try {
            assertTrue(store.deleteCaptures(GalleryTab.INSTANTS));
        } finally {
            release.countDown();
        }
        result.await();
        assertEquals(0, result.saved.get());
        assertEquals(2, result.errors.get());
        assertEquals(0, provider.created);
        assertEquals(0, provider.directory.list().length);
    }

    @Test
    public void publicCopyFailureDeletesItsPartialDocumentAndReportsNoSuccess() throws Exception {
        provider.failOpen = true;
        Result result = new Result(1);
        new MediaDownloader(app).enqueue(request("failed.jpg", result));
        result.await();
        assertEquals(1, provider.created);
        assertEquals(1, provider.deleted);
        assertEquals(0, provider.directory.list().length);
        assertEquals(0, result.saved.get());
        assertEquals(1, result.errors.get());
        assertEquals(1, result.started.get());
        assertEquals(1, result.ended.get());
    }

    @Test
    public void successfulPublicationCopiesCompleteBytesAndForwardsTrackersOutsideTheStoreLock() throws Exception {
        Result result = new Result(1);
        new MediaDownloader(app).enqueue(request("saved.jpg", result));
        result.await();
        assertEquals(1, result.saved.get());
        assertEquals(1, result.started.get());
        assertEquals(1, result.ended.get());
        assertEquals(0, result.errors.get());
        assertArrayEquals(BYTES, Files.readAllBytes(new File(provider.directory, "saved.jpg").toPath()));
    }

    @Test
    public void clearWaitsForPublicationAlreadyHoldingTheCaptureLock() throws Exception {
        provider.opening = new CountDownLatch(1);
        provider.releaseOpen = new CountDownLatch(1);
        Result result = new Result(1);
        new MediaDownloader(app).enqueue(request("ordered.jpg", result));
        assertTrue(provider.opening.await(5, TimeUnit.SECONDS));
        CountDownLatch clearing = new CountDownLatch(1);
        CountDownLatch cleared = new CountDownLatch(1);
        Thread clear = new Thread(() -> {
            clearing.countDown();
            store.deleteCaptures(GalleryTab.INSTANTS);
            cleared.countDown();
        });
        clear.start();
        assertTrue(clearing.await(5, TimeUnit.SECONDS));
        try {
            assertFalse(cleared.await(100, TimeUnit.MILLISECONDS));
        } finally {
            provider.releaseOpen.countDown();
        }
        result.await();
        assertTrue(cleared.await(5, TimeUnit.SECONDS));
        clear.join(5000);
        assertEquals(1, result.saved.get()); // Publication precedes clear, not a late resurrected capture.
        assertArrayEquals(BYTES, Files.readAllBytes(new File(provider.directory, "ordered.jpg").toPath()));
    }

    private DownloadRequest request(String name, Result result) {
        long epoch = GalleryStore.captureEpoch();
        DownloadRequest request = new DownloadRequest(null, null, name);
        request.quiet = true;
        request.conflictPolicy = DownloadRequest.ConflictPolicy.SKIP;
        request.localSource = () -> new ByteArrayInputStream(BYTES);
        request.publicationGuard = publication -> store.publishCapture(epoch, publication);
        request.tracker = result;
        return request;
    }

    private final class Result implements DownloadRequest.Tracker {
        final CountDownLatch done;
        final AtomicInteger started = new AtomicInteger(), ended = new AtomicInteger();
        final AtomicInteger saved = new AtomicInteger(), errors = new AtomicInteger();
        final List<Boolean> callbackLocks = new ArrayList<>();
        Result(int count) { done = new CountDownLatch(count); }
        @Override public void started() {
            callbackLocks.add(Thread.holdsLock(store));
            started.incrementAndGet();
        }
        @Override public void ended(boolean success, Uri document, Throwable error) {
            callbackLocks.add(Thread.holdsLock(store));
            ended.incrementAndGet();
            if (success) saved.incrementAndGet();
            if (error != null) errors.incrementAndGet();
            done.countDown();
        }
        @Override public void alreadyDownloading() { done.countDown(); }
        void await() throws Exception {
            assertTrue("Capture finished", done.await(10, TimeUnit.SECONDS));
            assertFalse(callbackLocks.contains(true));
        }
    }

    public static final class PublicDocuments extends DocumentsProvider {
        File directory;
        volatile boolean failOpen;
        volatile int created, deleted;
        CountDownLatch opening, releaseOpen;
        @Override public boolean onCreate() { return true; }
        @Override public Cursor queryRoots(String[] projection) { return new MatrixCursor(new String[]{"root_id"}); }
        private MatrixCursor rows() {
            return new MatrixCursor(new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE});
        }
        @Override public Cursor queryDocument(String id, String[] projection) {
            MatrixCursor cursor = rows();
            cursor.addRow(new Object[]{id, id, "root".equals(id) ? DocumentsContract.Document.MIME_TYPE_DIR : "image/jpeg"});
            return cursor;
        }
        @Override public Cursor queryChildDocuments(String parent, String[] projection, String sort) {
            MatrixCursor cursor = rows();
            for (File file : directory.listFiles()) cursor.addRow(new Object[]{file.getName(), file.getName(), "image/jpeg"});
            return cursor;
        }
        @Override public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
            try {
                Files.write(new File(directory, name).toPath(), new byte[0]);
                created++;
                return name;
            } catch (IOException e) { throw new FileNotFoundException(e.toString()); }
        }
        @Override public boolean isChildDocument(String parent, String child) {
            return "root".equals(parent) && new File(directory, child).isFile();
        }
        @Override public void deleteDocument(String id) { new File(directory, id).delete(); deleted++; }
        @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal cancellation) throws FileNotFoundException {
            try {
                if (opening != null) {
                    opening.countDown();
                    if (!releaseOpen.await(5, TimeUnit.SECONDS)) throw new IOException("Timed out");
                }
                File file = new File(directory, id);
                if (failOpen) {
                    Files.write(file.toPath(), "partial".getBytes(StandardCharsets.UTF_8));
                    throw new IOException("Provider copy failed");
                }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_TRUNCATE);
            } catch (Exception e) { throw new FileNotFoundException(e.toString()); }
        }
    }
}
