package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class InstantFileRetentionTest {
    private static final byte[] PHOTO = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");
    private static final GalleryItem ITEM = new GalleryItem(GalleryTab.INSTANTS, GalleryItem.PHOTO,
            "alice", "11", "101", null, "33", 5000L);

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void savedBytesSurviveTheSourceBecomingUnavailable() throws Exception {
        try (GalleryDb helper = new GalleryDb(RuntimeEnvironment.getApplication());
             ServerSocket source = new ServerSocket(0)) {
            GalleryStore store = store(helper);
            Thread response = respond(source, PHOTO.length);
            assertTrue(download(store, source.getLocalPort(), null));
            response.join(5000);
            source.close(); // The online source is gone; reading the gallery needs no URL.
            GalleryStore.Entry entry = store.list(GalleryTab.INSTANTS).get(0);
            assertArrayEquals(PHOTO, Files.readAllBytes(entry.file.toPath()));
            assertEquals("33", entry.item.accountId);
            assertEquals("alice", entry.item.ownerUsername);
            assertTrue(store.hasCapture("33", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
        }
    }

    @Test
    public void aCompleteResponseWithoutContentLengthIsRetained() throws Exception {
        try (GalleryDb helper = new GalleryDb(RuntimeEnvironment.getApplication());
             ServerSocket source = new ServerSocket(0)) {
            GalleryStore store = store(helper);
            Thread response = respond(source, -1);
            assertTrue(download(store, source.getLocalPort(), null));
            response.join(5000);
            assertArrayEquals(PHOTO, Files.readAllBytes(store.list(GalleryTab.INSTANTS).get(0).file.toPath()));
        }
    }

    @Test
    public void aTruncatedResponsePublishesNeitherFileNorSuccessRowAndCanRetry() throws Exception {
        try (GalleryDb helper = new GalleryDb(RuntimeEnvironment.getApplication());
             ServerSocket source = new ServerSocket(0)) {
            GalleryStore store = store(helper);
            AtomicReference<Throwable> error = new AtomicReference<>();
            Thread response = respond(source, PHOTO.length + 10);
            assertFalse(download(store, source.getLocalPort(), error));
            response.join(5000);
            assertNotNull(error.get());
            assertEquals(0, store.totals()[0]);
            assertFalse(store.hasCapture("33", "101", GalleryTab.INSTANTS, GalleryItem.PHOTO));
            Thread retry = respond(source, PHOTO.length);
            assertTrue(download(store, source.getLocalPort(), null));
            retry.join(5000);
            assertEquals(1, store.totals()[0]);
        }
    }

    private GalleryStore store(GalleryDb helper) throws Exception {
        return new GalleryStore(helper.getWritableDatabase(), tmp.newFolder(), tmp.newFolder(), System::currentTimeMillis);
    }

    private static boolean download(GalleryStore store, int port, AtomicReference<Throwable> failure) throws Exception {
        long epoch = GalleryStore.captureEpoch();
        DownloadRequest request = new DownloadRequest("http://127.0.0.1:" + port + "/instant.png", "Instants", "33_101.png");
        request.quiet = true;
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override public File partFile() { return store.partFile(); }
            @Override public boolean exists() { return false; }
            @Override public boolean publish(File part) throws java.io.IOException {
                return store.publishCapture(part, ITEM, request.subFolder, request.fileName,
                        GalleryStore.Conflict.SKIP, epoch) > 0;
            }
        };
        CountDownLatch ended = new CountDownLatch(1);
        AtomicBoolean saved = new AtomicBoolean();
        request.tracker = new DownloadRequest.Tracker() {
            @Override public void started() {}
            @Override public void ended(boolean success, Uri document, Throwable error) {
                saved.set(success);
                if (failure != null) failure.set(error);
                ended.countDown();
            }
            @Override public void alreadyDownloading() { ended.countDown(); }
        };
        new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);
        assertTrue("Download ended", ended.await(10, TimeUnit.SECONDS));
        return saved.get();
    }

    private static Thread respond(ServerSocket server, int declaredLength) {
        Thread response = new Thread(() -> {
            try (Socket socket = server.accept()) {
                socket.setSoTimeout(5000);
                BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                for (String line; (line = input.readLine()) != null && !line.isEmpty(); ) {}
                OutputStream output = socket.getOutputStream();
                String length = declaredLength < 0 ? "" : "Content-Length: " + declaredLength + "\r\n";
                output.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\n" + length
                        + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                output.write(PHOTO);
                output.flush();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        response.setDaemon(true);
        response.start();
        return response;
    }
}
