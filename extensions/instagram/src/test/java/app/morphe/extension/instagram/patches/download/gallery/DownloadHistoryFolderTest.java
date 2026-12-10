package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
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
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.crimera.legacydownloader.StorageUtils;
import app.morphe.extension.instagram.patches.download.DownloadUtils;

/** "Already downloaded" records of download folder files match the bytes actually there. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        InstantPublicCaptureTest.LegacyDocumentsQueryShadow.class, InstantPublicCaptureTest.CurrentContextShadow.class})
public final class DownloadHistoryFolderTest {
    private static final String AUTHORITY = "history.folder.test";
    private static final byte[] FIRST = "first media".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] OTHER = "other media".getBytes(StandardCharsets.US_ASCII);

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private Context app;
    private Field contextField;
    private Object oldContext;
    private Documents provider;
    private GalleryDb helper;
    private DownloadHistory history;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        contextField = Class.forName("app.morphe.extension.shared.Utils").getDeclaredField("context");
        contextField.setAccessible(true);
        oldContext = contextField.get(null);
        contextField.set(null, app);
        provider = new Documents();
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
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        app.grantUriPermission(app.getPackageName(), tree, flags | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        app.getContentResolver().takePersistableUriPermission(tree, flags);
        StorageUtils.saveCustomTreeUri(tree);
        assertTrue("Persisted write grant", StorageUtils.checkStoragePermissions());
        helper = new GalleryDb(app);
        history = new DownloadHistory(helper.getWritableDatabase(), tmp.newFolder("gallery"),
                System::currentTimeMillis, () -> 100);
        DownloadHistory.instance = history;
    }

    @After
    public void tearDown() throws Exception {
        DownloadHistory.instance = null;
        history.clear();
        helper.close();
        contextField.set(null, oldContext);
    }

    @Test(timeout = 60_000)
    public void anOverwriteWaitsUntilTheFileWrittenBeforeItIsRecorded() throws Exception {
        DownloadRequest first = folderRequest(FIRST);
        DownloadHistory.Row firstRow = DownloadHistory.track(first, item("22"));
        CountDownLatch firstEnding = new CountDownLatch(1);
        CountDownLatch recordFirst = new CountDownLatch(1);
        CountDownLatch firstDone = new CountDownLatch(1);
        // The first download pauses after writing its file, before its record.
        first.tracker = new DownloadRequest.Tracker() {
            @Override public void started() { firstRow.started(); }
            @Override public void ended(boolean saved, Uri document, Throwable error) {
                firstEnding.countDown();
                try {
                    recordFirst.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
                firstRow.ended(saved, document, error);
                firstDone.countDown();
            }
            @Override public void alreadyDownloading() { firstRow.alreadyDownloading(); firstDone.countDown(); }
        };
        new MediaDownloader(app).enqueue(first);
        assertTrue(firstEnding.await(30, TimeUnit.SECONDS));

        // Another downloader overwrites the same file with other media meanwhile.
        DownloadRequest other = folderRequest(OTHER);
        DownloadHistory.track(other, item("44"));
        AtomicBoolean rejected = new AtomicBoolean();
        run(other, rejected);
        recordFirst.countDown();
        assertTrue(firstDone.await(30, TimeUnit.SECONDS));

        assertTrue("The overwrite waits for the record", rejected.get());
        assertArrayEquals(FIRST, Files.readAllBytes(file().toPath()));
        assertNotNull(savedBefore("22"));
        assertNull(savedBefore("44"));

        DownloadRequest again = folderRequest(OTHER);
        DownloadHistory.track(again, item("44"));
        run(again, null);
        assertArrayEquals(OTHER, Files.readAllBytes(file().toPath()));
        assertNull(savedBefore("22"));
        assertNotNull(savedBefore("44"));
    }

    @Test(timeout = 60_000)
    public void aSameLengthExportOverTheFileEndsItsRecord() throws Exception {
        DownloadRequest first = folderRequest(FIRST);
        DownloadHistory.track(first, item("22"));
        run(first, null);
        assertNotNull(savedBefore("22"));
        long modified = file().lastModified();

        DownloadRequest export = DownloadUtils.createDownloadRequest(null, null, "same.jpg", null);
        export.conflictPolicy = DownloadRequest.ConflictPolicy.OVERWRITE;
        export.quiet = true;
        export.localFile = () -> new ByteArrayInputStream(OTHER);
        run(export, null);
        // Only the export's own record tells: same length, and the time is set back.
        assertTrue(file().setLastModified(modified));

        assertArrayEquals(OTHER, Files.readAllBytes(file().toPath()));
        assertNull(savedBefore("22"));
    }

    @Test(timeout = 60_000)
    public void aSameLengthChangeByAnotherAppEndsItsRecord() throws Exception {
        DownloadRequest first = folderRequest(FIRST);
        DownloadHistory.track(first, item("22"));
        run(first, null);
        long modified = file().lastModified();
        assertNotNull(savedBefore("22"));

        Files.write(file().toPath(), OTHER);
        assertTrue(file().setLastModified(modified + 10_000));

        assertNull(savedBefore("22"));
    }

    @Test(timeout = 60_000)
    public void aFolderWithoutModificationTimesNeverSkips() throws Exception {
        provider.modifiedTimes = false;
        DownloadRequest first = folderRequest(FIRST);
        DownloadHistory.track(first, item("22"));
        run(first, null);

        // Same size proves nothing, so it is downloaded again.
        assertNull(savedBefore("22"));
    }

    @Test(timeout = 60_000)
    public void aFolderReportingModificationTimeZeroNeverSkips() throws Exception {
        provider.zeroModifiedTimes = true;
        DownloadRequest first = folderRequest(FIRST);
        DownloadHistory.track(first, item("22"));
        run(first, null);

        // Zero means the provider does not track the time, so a same-size overwrite could not be told apart.
        assertNull(savedBefore("22"));
    }

    @Test(timeout = 60_000)
    public void aThrowingCompletionCallbackStillRecordsAndFreesTheFile() throws Exception {
        DownloadRequest first = folderRequest(FIRST);
        DownloadHistory.track(first, item("22"));
        first.onFinished = saved -> {
            throw new IllegalStateException("caller bug");
        };
        run(first, null);
        assertNotNull(savedBefore("22"));

        DownloadRequest other = folderRequest(OTHER);
        DownloadHistory.track(other, item("44"));
        AtomicBoolean rejected = new AtomicBoolean();
        run(other, rejected);

        assertTrue(!rejected.get());
        assertArrayEquals(OTHER, Files.readAllBytes(file().toPath()));
        assertNotNull(savedBefore("44"));
    }

    private File file() {
        return new File(provider.directory, "same.jpg");
    }

    private static GalleryItem item(String mediaId) {
        return new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO, "alice", "11", mediaId, null, "33", null);
    }

    private static DownloadRequest folderRequest(byte[] bytes) {
        DownloadRequest request = new DownloadRequest(null, null, "same.jpg");
        request.conflictPolicy = DownloadRequest.ConflictPolicy.OVERWRITE;
        request.quiet = true;
        request.localFile = () -> new ByteArrayInputStream(bytes);
        return request;
    }

    private static DownloadHistory.Saved savedBefore(String mediaId) {
        DownloadRequest probe = new DownloadRequest("https://cdn.example/a.jpg", null, "a.jpg");
        DownloadHistory.track(probe, item(mediaId));
        return DownloadHistory.savedBefore(probe);
    }

    /** Runs {@code request} on its own downloader until it ends; {@code rejected} hears that another one held its file. */
    private void run(DownloadRequest request, AtomicBoolean rejected) throws InterruptedException {
        DownloadRequest.Tracker tracker = request.tracker;
        CountDownLatch done = new CountDownLatch(1);
        request.tracker = new DownloadRequest.Tracker() {
            @Override public void started() { tracker.started(); }
            @Override public void ended(boolean saved, Uri document, Throwable error) {
                tracker.ended(saved, document, error);
                done.countDown();
            }
            @Override public void alreadyDownloading() {
                tracker.alreadyDownloading();
                if (rejected != null) rejected.set(true);
                done.countDown();
            }
        };
        new MediaDownloader(app).enqueue(request);
        assertTrue("Download ended", done.await(30, TimeUnit.SECONDS));
    }

    public static final class Documents extends DocumentsProvider {
        File directory;
        volatile boolean modifiedTimes = true;
        volatile boolean zeroModifiedTimes;

        @Override public boolean onCreate() { return true; }

        @Override public Cursor queryRoots(String[] projection) { return new MatrixCursor(new String[]{"root_id"}); }

        private MatrixCursor rows() {
            return new MatrixCursor(new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED});
        }

        private void add(MatrixCursor cursor, String id) {
            File file = new File(directory, id);
            boolean root = "root".equals(id);
            cursor.addRow(new Object[]{id, id, root ? DocumentsContract.Document.MIME_TYPE_DIR : "image/jpeg",
                    root ? null : file.length(),
                    root || !modifiedTimes ? null : zeroModifiedTimes ? 0L : file.lastModified()});
        }

        @Override public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
            if (!"root".equals(id) && !new File(directory, id).isFile()) throw new FileNotFoundException(id);
            MatrixCursor cursor = rows();
            add(cursor, id);
            return cursor;
        }

        @Override public Cursor queryChildDocuments(String parent, String[] projection, String sort) {
            MatrixCursor cursor = rows();
            for (File file : directory.listFiles()) add(cursor, file.getName());
            return cursor;
        }

        @Override public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
            try {
                Files.write(new File(directory, name).toPath(), new byte[0]);
                return name;
            } catch (IOException e) {
                throw new FileNotFoundException(e.toString());
            }
        }

        @Override public boolean isChildDocument(String parent, String child) {
            return "root".equals(parent) && new File(directory, child).isFile();
        }

        @Override public void deleteDocument(String id) { new File(directory, id).delete(); }

        @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal cancellation)
                throws FileNotFoundException {
            return ParcelFileDescriptor.open(new File(directory, id), ParcelFileDescriptor.parseMode(mode));
        }
    }
}
