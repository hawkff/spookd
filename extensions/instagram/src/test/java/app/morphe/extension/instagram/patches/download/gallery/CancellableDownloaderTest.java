package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.Notification;
import android.database.sqlite.SQLiteDatabase;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class CancellableDownloaderTest {
    private static final GalleryItem POST = new GalleryItem(GalleryTab.POSTS, GalleryItem.PHOTO,
            "alice", "11", "22", "https://www.instagram.com/p/abc/", "33", 5000L);

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final Application app = RuntimeEnvironment.getApplication();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private GalleryDb helper;
    private DownloadHistory history;
    private ServerSocket server;

    @Before
    public void setUp() throws Exception {
        helper = new GalleryDb(app);
        SQLiteDatabase db = helper.getWritableDatabase();
        history = new DownloadHistory(db, tmp.newFolder("piko_gallery"), System::currentTimeMillis, () -> 500);
        DownloadHistory.instance = history;
        server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
    }

    @After
    public void tearDown() throws Exception {
        worker.shutdownNow();
        server.close();
        DownloadHistory.instance = null;
        history.clear();
        helper.close();
    }

    @Test(timeout = 20_000)
    public void cancellingAStalledReadDisconnectsItAndEndsCancelled() throws Exception {
        // No length and no keep-alive: the body ends only when the connection closes.
        serve("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\nhello", true);
        CancellableDownloader downloader = new CancellableDownloader(app);
        DownloadHistory.Row row = DownloadHistory.track(new DownloadRequest(url(), null, "a.jpg"), POST);
        Future<Throwable> result = worker.submit(() -> {
            row.started();
            try {
                downloader.download(url(), new ByteArrayOutputStream(), new Notification.Builder(app, "test"), 1);
                return null;
            } catch (Throwable t) {
                row.ended(false, null, t);
                return t;
            }
        });
        long id = awaitCancellable();
        // Let the read block on the stalled body.
        Thread.sleep(300);

        DownloadHistory.cancel(id);

        // The read timeout is 30 seconds, so ending sooner means the transfer was disconnected.
        Throwable thrown = result.get(5, TimeUnit.SECONDS);
        assertTrue(String.valueOf(thrown), thrown instanceof CancellableDownloader.Cancelled);
    }

    @Test(timeout = 20_000)
    public void aCancelAfterTheLastNetworkWriteStillStopsTheSave() throws Exception {
        serve("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\nhello", false);
        File part = tmp.newFile("download.part");
        AtomicBoolean published = new AtomicBoolean();
        DownloadRequest request = new DownloadRequest(url(), null, "a.jpg");
        request.quiet = true;
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override
            public File partFile() {
                return part;
            }

            @Override
            public boolean exists() {
                return false;
            }

            @Override
            public boolean publish(File file) {
                published.set(true);
                return true;
            }
        };
        DownloadHistory.track(request, POST);
        CancellableDownloader downloader = new CancellableDownloader(app) {
            @Override
            protected void download(String url, OutputStream output, Notification.Builder builder, int notificationId)
                    throws IOException {
                super.download(url, output, builder, notificationId);
                DownloadHistory.cancel(DownloadHistory.Row.current().id());
            }
        };

        downloader.enqueue(request);

        DownloadHistory.Entry entry = awaitEnd();
        assertEquals(DownloadHistory.CANCELLED, entry.status);
        assertFalse(published.get());
        assertFalse(part.exists());
        assertTrue(DownloadHistory.canRetry(entry.id, System.currentTimeMillis()));
    }

    /** Answers one request with {@code response}, then holds the connection open when {@code stall}. */
    private void serve(String response, boolean stall) {
        Thread thread = new Thread(() -> {
            try (Socket socket = server.accept()) {
                OutputStream out = socket.getOutputStream();
                out.write(response.getBytes(StandardCharsets.US_ASCII));
                out.flush();
                if (stall) Thread.sleep(15_000);
            } catch (Exception ignored) {
                // The test closed the server or the client disconnected.
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    private String url() {
        return "http://127.0.0.1:" + server.getLocalPort() + "/a.jpg";
    }

    private long awaitCancellable() throws InterruptedException {
        while (true) {
            List<DownloadHistory.Entry> entries = history.list();
            if (!entries.isEmpty() && DownloadHistory.canCancel(entries.get(0).id)) return entries.get(0).id;
            Thread.sleep(20);
        }
    }

    private DownloadHistory.Entry awaitEnd() throws InterruptedException {
        while (true) {
            List<DownloadHistory.Entry> entries = history.list();
            if (!entries.isEmpty() && !DownloadHistory.DOWNLOADING.equals(entries.get(0).status)) return entries.get(0);
            Thread.sleep(20);
        }
    }
}
