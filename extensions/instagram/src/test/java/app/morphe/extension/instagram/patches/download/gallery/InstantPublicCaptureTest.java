package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.content.ContentResolver;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Bundle;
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
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.crimera.legacydownloader.StorageUtils;
import app.morphe.extension.instagram.patches.instants.InstantsDownloadHook;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        InstantPublicCaptureTest.LegacyDocumentsQueryShadow.class, InstantPublicCaptureTest.CurrentContextShadow.class})
public final class InstantPublicCaptureTest {
    private static final String AUTHORITY = "instants.capture.test";
    private static final int TIMEOUT_SECONDS = 30;
    private static final byte[] BYTES = "complete capture bytes".getBytes(StandardCharsets.UTF_8);
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private GalleryDb helper;
    private GalleryStore store;
    private DownloadHistory testHistory;
    private DownloadHistory previousHistory;
    private PublicDocuments provider;
    private Context app;
    private Field contextField;
    private Object oldContext;
    private final List<CountDownLatch> releases = new ArrayList<>();
    private final List<Result> results = new ArrayList<>();
    private final List<Thread> workers = new ArrayList<>();

    @Before
    public void setup() throws Exception {
        app = RuntimeEnvironment.getApplication();
        contextField = Class.forName("app.morphe.extension.shared.Utils").getDeclaredField("context");
        contextField.setAccessible(true);
        oldContext = contextField.get(null);
        contextField.set(null, app);
        assertSame("Fixture context resolver", app, PikoUtils.getContext());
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
        assertTrue("Persisted write grant", StorageUtils.checkStoragePermissions());
        helper = new GalleryDb(app);
        store = new GalleryStore(helper.getWritableDatabase(), tmp.newFolder("gallery"), tmp.newFolder("thumbs"), System::currentTimeMillis);
    }

    @After
    public void cleanup() throws Exception {
        for (CountDownLatch release : releases) release.countDown();
        if (provider != null && provider.releaseOpen != null) provider.releaseOpen.countDown();
        try {
            for (Result result : results) {
                boolean stopped = result.done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                assertTrue("Capture stopped: " + result.failures, stopped);
            }
            for (Thread worker : workers) {
                worker.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
                assertFalse("Clear stopped", worker.isAlive());
            }
        } finally {
            if (testHistory != null) {
                testHistory.clear();
                DownloadHistory.instance = previousHistory;
            }
            if (helper != null) helper.close();
            if (contextField != null) contextField.set(null, oldContext);
        }
    }

    @Test
    public void clearCancelsBothFetchingAndQueuedPublicCapturesBeforeAnyDocumentIsCreated() throws Exception {
        CountDownLatch fetching = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        releases.add(release);
        Result result = new Result(2);
        DownloadRequest first = request("first.jpg", result);
        first.localFile = () -> {
            fetching.countDown();
            if (!release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) throw new IOException("Timed out");
            return new ByteArrayInputStream(BYTES);
        };
        MediaDownloader downloader = new MediaDownloader(app);
        downloader.enqueue(first);
        downloader.enqueue(request("queued.jpg", result));
        boolean fetchingStarted = fetching.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertTrue(result.failures.toString(), fetchingStarted);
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
        assertEquals(result.failures.toString(), 1, provider.created);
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
        assertEquals(result.failures.toString(), 1, result.saved.get());
        assertEquals(1, result.started.get());
        assertEquals(1, result.ended.get());
        assertEquals(0, result.errors.get());
        assertArrayEquals(BYTES, Files.readAllBytes(new File(provider.directory, "saved.jpg").toPath()));
    }

    @Test
    public void aCompletedPublicCaptureIsSkippedBeforeOpeningItsExpiredSource() throws Exception {
        MediaDownloader downloader = new MediaDownloader(app);
        Result first = new Result(1);
        downloader.enqueue(request("saved.jpg", first));
        first.await();
        assertEquals(first.failures.toString(), 1, first.saved.get());
        Result repeated = new Result(1);
        DownloadRequest second = request("saved.jpg", repeated);
        AtomicInteger sourceCalls = new AtomicInteger();
        second.localFile = () -> {
            sourceCalls.incrementAndGet();
            throw new IOException("Expired source must not be opened");
        };
        downloader.enqueue(second);
        repeated.await();
        assertEquals(0, sourceCalls.get());
        assertEquals(0, repeated.errors.get());
        assertEquals(0, repeated.saved.get());
        assertEquals(0, repeated.started.get());
        assertEquals(1, repeated.ended.get());
        assertEquals(1, provider.created);
        assertArrayEquals(BYTES, Files.readAllBytes(new File(provider.directory, "saved.jpg").toPath()));
    }

    @Test
    public void missingFolderFailsExactlyOnceOnTheDownloadExecutorWithoutQuietUi() throws Exception {
        Uri tree = StorageUtils.getDownloadTreeUri();
        assertNotNull(tree);
        int flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        app.getContentResolver().releasePersistableUriPermission(tree, flags);
        Field launcher = StorageUtils.class.getDeclaredField("storageAccessLauncher");
        launcher.setAccessible(true);
        StorageUtils.StorageAccessLauncher previous = (StorageUtils.StorageAccessLauncher) launcher.get(null);
        AtomicInteger pickerRequests = new AtomicInteger();
        StorageUtils.setStorageAccessLauncher(context -> pickerRequests.incrementAndGet());
        try {
            assertFalse(StorageUtils.checkStoragePermissions());
            Thread caller = Thread.currentThread();
            Result result = new Result(1);
            new MediaDownloader(app).enqueue(request("no-grant.jpg", result));
            result.await();
            assertEquals(1, result.ended.get());
            assertEquals(1, result.errors.get());
            assertEquals(0, result.started.get());
            assertEquals(0, result.saved.get());
            assertTrue(result.failures.get(0) instanceof IOException);
            assertEquals(1, result.endedThreads.size());
            assertNotSame(caller, result.endedThreads.get(0));
            assertEquals(0, pickerRequests.get());
            assertEquals(0, provider.created);
        } finally {
            StorageUtils.setStorageAccessLauncher(previous);
            app.getContentResolver().takePersistableUriPermission(tree, flags);
        }
    }

    @Test
    public void anExplicitQuietHistoryRetryRequestsFolderAccessAndRemainsRetryable() throws Exception {
        previousHistory = DownloadHistory.instance;
        testHistory = new DownloadHistory(helper.getWritableDatabase(), store.partFile().getParentFile(),
                System::currentTimeMillis, () -> 100);
        DownloadHistory.instance = testHistory;
        DownloadRequest request = new DownloadRequest("https://example.com/retry.jpg", null, "retry.jpg");
        request.quiet = true;
        request.localFile = () -> new ByteArrayInputStream(BYTES);
        long epoch = GalleryStore.captureEpoch();
        DownloadRequest.PublicationGuard guard = publication -> store.publishCapture(epoch, publication);
        request.publicationGuard = guard;
        DownloadHistory.Row history = DownloadHistory.track(request, new GalleryItem(GalleryTab.INSTANTS,
                GalleryItem.PHOTO, "alice", "11", "101", null, "33", null));
        history.ended(false, null, new IOException("offline"));
        long id = testHistory.list().get(0).id;
        Result result = new Result(1);
        request.tracker = new DownloadRequest.Tracker() {
            @Override public void started() { history.started(); result.started(); }
            @Override public void ended(boolean saved, Uri document, Throwable error) {
                try { history.ended(saved, document, error); }
                finally { result.ended(saved, document, error); }
            }
            @Override public void alreadyDownloading() { history.alreadyDownloading(); result.alreadyDownloading(); }
        };
        Uri tree = StorageUtils.getDownloadTreeUri();
        assertNotNull(tree);
        int flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        Field launcher = StorageUtils.class.getDeclaredField("storageAccessLauncher");
        launcher.setAccessible(true);
        StorageUtils.StorageAccessLauncher previous = (StorageUtils.StorageAccessLauncher) launcher.get(null);
        AtomicInteger pickerRequests = new AtomicInteger();
        StorageUtils.setStorageAccessLauncher(context -> pickerRequests.incrementAndGet());
        app.getContentResolver().releasePersistableUriPermission(tree, flags);
        try {
            assertFalse(StorageUtils.checkStoragePermissions());
            assertTrue(DownloadHistory.retry(app, id, System.currentTimeMillis()));
            result.await();
            assertEquals(1, pickerRequests.get());
            assertEquals(1, result.ended.get());
            assertEquals(1, result.errors.get());
            assertEquals(0, provider.created);
            assertTrue(DownloadHistory.canRetry(id, System.currentTimeMillis()));
            assertTrue(request.quiet);
            assertSame(guard, request.publicationGuard);
        } finally {
            StorageUtils.setStorageAccessLauncher(previous);
            app.getContentResolver().takePersistableUriPermission(tree, flags);
        }
    }

    @Test
    public void clearWaitsForPublicationAlreadyHoldingTheCaptureLock() throws Exception {
        provider.opening = new CountDownLatch(1);
        provider.releaseOpen = new CountDownLatch(1);
        Result result = new Result(1);
        new MediaDownloader(app).enqueue(request("ordered.jpg", result));
        boolean publicationStarted = provider.opening.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertTrue(result.failures.toString(), publicationStarted);
        CountDownLatch clearing = new CountDownLatch(1);
        CountDownLatch cleared = new CountDownLatch(1);
        Thread clear = new Thread(() -> {
            clearing.countDown();
            store.deleteCaptures(GalleryTab.INSTANTS);
            cleared.countDown();
        });
        clear.setDaemon(true);
        workers.add(clear);
        clear.start();
        assertTrue(clearing.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        try {
            assertFalse(cleared.await(100, TimeUnit.MILLISECONDS));
        } finally {
            provider.releaseOpen.countDown();
        }
        result.await();
        assertTrue(cleared.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        clear.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
        assertEquals(1, result.saved.get()); // Publication precedes clear, not a late resurrected capture.
        assertArrayEquals(BYTES, Files.readAllBytes(new File(provider.directory, "ordered.jpg").toPath()));
    }

    @Test
    public void folderListingFailureEndsEveryBatchRequestSoCaptureSlotsAreReleased() throws Exception {
        provider.failQuery = true;
        String key = "33:folder-listing-failure";
        assertTrue(claim(key));
        Result result = new Result(2);
        DownloadRequest first = request("first.jpg", result);
        first.tracker = (DownloadRequest.Tracker) hook("releaseOnEnd", DownloadRequest.Tracker.class, String.class)
                .invoke(null, result, key);
        AtomicInteger unsaved = new AtomicInteger();
        first.onFinished = saved -> { if (!saved) unsaved.incrementAndGet(); };
        new MediaDownloader(app).enqueueBatch(java.util.Arrays.asList(first, request("second.jpg", result)));
        result.await();
        assertEquals(2, result.ended.get());
        assertEquals(2, result.errors.get());
        assertEquals(0, result.started.get());
        assertEquals(0, result.saved.get());
        assertEquals(1, unsaved.get());
        assertEquals(0, provider.created);
        assertTrue("A failed capture can be tried again", claim(key));
        hook("release", String.class).invoke(null, key);
    }

    private static Method hook(String name, Class<?>... parameters) throws Exception {
        Method method = InstantsDownloadHook.class.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static boolean claim(String key) throws Exception {
        return (Boolean) hook("claim", String.class).invoke(null, key);
    }

    private DownloadRequest request(String name, Result result) {
        long epoch = GalleryStore.captureEpoch();
        DownloadRequest request = new DownloadRequest(null, null, name);
        request.quiet = true;
        request.conflictPolicy = DownloadRequest.ConflictPolicy.SKIP;
        request.localFile = () -> new ByteArrayInputStream(BYTES);
        request.publicationGuard = publication -> store.publishCapture(epoch, publication);
        request.tracker = result;
        return request;
    }

    private final class Result implements DownloadRequest.Tracker {
        final CountDownLatch done;
        final AtomicInteger started = new AtomicInteger(), ended = new AtomicInteger();
        final AtomicInteger saved = new AtomicInteger(), errors = new AtomicInteger();
        final List<Boolean> callbackLocks = new ArrayList<>();
        final List<Thread> endedThreads = new ArrayList<>();
        final List<Throwable> failures = java.util.Collections.synchronizedList(new ArrayList<>());
        Result(int count) {
            done = new CountDownLatch(count);
            results.add(this);
        }
        @Override public void started() {
            callbackLocks.add(Thread.holdsLock(store));
            started.incrementAndGet();
        }
        @Override public void ended(boolean success, Uri document, Throwable error) {
            endedThreads.add(Thread.currentThread());
            callbackLocks.add(Thread.holdsLock(store));
            ended.incrementAndGet();
            if (success) saved.incrementAndGet();
            if (error != null) {
                failures.add(error);
                errors.incrementAndGet();
            }
            done.countDown();
        }
        @Override public void alreadyDownloading() { done.countDown(); }
        void await() throws Exception {
            boolean finished = done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertTrue("Capture finished: " + failures, finished);
            assertFalse(callbackLocks.contains(true));
        }
    }

    @Implements(value = PikoUtils.class, isInAndroidSdk = false)
    public static final class CurrentContextShadow {
        // Each test grants access on its current application, not an earlier cached application.
        @Implementation
        protected static Context getContext() {
            return RuntimeEnvironment.getApplication();
        }
    }

    @Implements(DocumentsProvider.class)
    public static final class LegacyDocumentsQueryShadow extends org.robolectric.shadows.ShadowContentProvider {
        @RealObject private DocumentsProvider provider;

        // Robolectric dispatches the legacy overload directly instead of ContentResolver's Bundle adapter.
        @Implementation
        protected Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sort) {
            Bundle args = new Bundle();
            args.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection);
            args.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs);
            args.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort);
            return provider.query(uri, projection, args, null);
        }
    }

    public static final class PublicDocuments extends DocumentsProvider {
        File directory;
        volatile boolean failOpen, failQuery;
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
        @Override public Cursor queryChildDocuments(String parent, String[] projection, String sort)
                throws FileNotFoundException {
            if (failQuery) throw new FileNotFoundException("Folder listing failed");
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
                    if (!releaseOpen.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) throw new IOException("Timed out");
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
