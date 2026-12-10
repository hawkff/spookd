package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;

/** Cancel stops a download before it saves anything, and does nothing once its file is being saved. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadCancelTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private final AtomicBoolean published = new AtomicBoolean();
    private final CountDownLatch ended = new CountDownLatch(1);
    private volatile boolean saved;
    private volatile Throwable error;
    private File part;

    @Test(timeout = 30_000)
    public void cancellingAStalledReadDisconnectsItAndSavesNothing() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CountDownLatch bodyStarted = new CountDownLatch(1);
            Thread responses = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    readRequest(socket);
                    OutputStream output = socket.getOutputStream();
                    // Without a length the body ends only when the connection closes, so the next read blocks.
                    output.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\nhello"
                            .getBytes(StandardCharsets.US_ASCII));
                    output.flush();
                    bodyStarted.countDown();
                    Thread.sleep(20_000);
                } catch (Exception ignored) {
                    // The client disconnected or the test closed the server.
                }
            });
            responses.setDaemon(true);
            responses.start();
            DownloadRequest request = request("http://127.0.0.1:" + server.getLocalPort() + "/a.jpg");
            new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);
            assertTrue(bodyStarted.await(10, TimeUnit.SECONDS));
            Thread.sleep(300);

            assertTrue(request.cancel());

            // The read timeout is 30 seconds, so ending sooner means the read was disconnected.
            assertTrue("Download ended", ended.await(5, TimeUnit.SECONDS));
            assertCancelledWithoutAFile();
        }
    }

    @Test(timeout = 30_000)
    public void cancellingAStalledCoverFetchDisconnectsItAndFetchesNothingElse() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CountDownLatch bodyStarted = new CountDownLatch(1);
            List<String> paths = Collections.synchronizedList(new ArrayList<>());
            Thread responses = new Thread(() -> {
                try {
                    while (true) {
                        Socket socket = server.accept();
                        socket.setSoTimeout(5000);
                        BufferedReader input = new BufferedReader(
                                new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                        paths.add(input.readLine().split(" ")[1]);
                        for (String line; (line = input.readLine()) != null && !line.isEmpty(); ) {}
                        // The cover's body has no length and stalls; it ends only when the connection closes.
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\nhello"
                                .getBytes(StandardCharsets.US_ASCII));
                        socket.getOutputStream().flush();
                        bodyStarted.countDown();
                    }
                } catch (Exception ignored) {
                    // The test closed the server.
                }
            });
            responses.setDaemon(true);
            responses.start();
            String base = "http://127.0.0.1:" + server.getLocalPort();
            DownloadRequest request = request(base + "/cover.jpg");
            request.firstFrameVideo = () -> DownloadUtils.openVideo(request, base + "/video.mp4");
            new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);
            assertTrue(bodyStarted.await(10, TimeUnit.SECONDS));
            Thread.sleep(300);

            assertTrue(request.cancel());

            // The read timeout is 30 seconds, so ending sooner means the cover fetch was disconnected.
            assertTrue("Download ended", ended.await(5, TimeUnit.SECONDS));
            assertCancelledWithoutAFile();
            assertEquals(Collections.singletonList("/video.mp4"), paths);
        }
    }

    @Test(timeout = 30_000)
    public void cancellingAStalledCoverPictureLookupDisconnectsIt() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CountDownLatch headersSent = new CountDownLatch(1);
            Thread responses = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    readRequest(socket);
                    // Without a length the page ends only when the connection closes, so reading it blocks.
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n"
                            .getBytes(StandardCharsets.US_ASCII));
                    socket.getOutputStream().flush();
                    headersSent.countDown();
                    Thread.sleep(20_000);
                } catch (Exception ignored) {
                    // The client disconnected or the test closed the server.
                }
            });
            responses.setDaemon(true);
            responses.start();
            DownloadRequest request = request(null);
            java.util.concurrent.FutureTask<String> lookup = new java.util.concurrent.FutureTask<>(() ->
                    MediaPicture.embeddedPicture(request, "http://127.0.0.1:" + server.getLocalPort() + "/p/abc/embed/"));
            Thread looking = new Thread(lookup);
            looking.setDaemon(true);
            looking.start();
            assertTrue(headersSent.await(10, TimeUnit.SECONDS));
            Thread.sleep(500);
            assertFalse("The lookup waits for the page", lookup.isDone());

            assertTrue(request.cancel());

            // Its read timeout is 10 seconds, so ending sooner means it was disconnected.
            assertNull(lookup.get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    public void aCancelledCoverPictureLookupThrowsWithoutLookingFurther() {
        DownloadRequest request = new DownloadRequest(null, null, "a.jpg");
        assertTrue(request.cancel());
        try {
            MediaPicture.largerThan(request, "abc", 0);
            throw new AssertionError("Expected the lookup to stop");
        } catch (DownloadRequest.Cancelled expected) {
            // Thrown before any request is sent: each connection is registered before it opens.
        }
    }

    @Test(timeout = 30_000)
    public void aCancelBeforeTheConnectionOpensStopsItBeforeAnyRequestIsSent() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            AtomicBoolean requested = new AtomicBoolean();
            Thread responses = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(3000);
                    requested.set(new BufferedReader(new InputStreamReader(socket.getInputStream(),
                            StandardCharsets.US_ASCII)).readLine() != null);
                } catch (SocketTimeoutException | java.net.SocketException ignored) {
                    // Nothing was sent.
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            responses.setDaemon(true);
            responses.start();
            DownloadRequest request = request("http://127.0.0.1:" + server.getLocalPort() + "/a.jpg");
            // Runs after the connection was made and before it opens.
            request.userAgent = context -> {
                request.cancel();
                return null;
            };

            new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);

            assertTrue("Download ended", ended.await(10, TimeUnit.SECONDS));
            assertCancelledWithoutAFile();
            responses.join(5000);
            assertFalse(requested.get());
        }
    }

    @Test(timeout = 30_000)
    public void aCancelAfterTheLastByteStillStopsTheSave() throws Exception {
        DownloadRequest request = request(null);
        request.localFile = () -> new FilterInputStream(new ByteArrayInputStream("hello".getBytes(StandardCharsets.US_ASCII))) {
            @Override
            public int read(byte[] buffer, int offset, int length) throws java.io.IOException {
                int read = super.read(buffer, offset, length);
                if (read == -1) request.cancel();
                return read;
            }
        };

        new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);

        assertTrue("Download ended", ended.await(10, TimeUnit.SECONDS));
        assertCancelledWithoutAFile();
    }

    @Test(timeout = 30_000)
    public void aCancelWhileTheFileIsSavedDoesNothing() throws Exception {
        boolean[] cancelledWhileSaving = {true};
        DownloadRequest request = request(null);
        request.localFile = () -> new ByteArrayInputStream("hello".getBytes(StandardCharsets.US_ASCII));
        DownloadRequest.PrivateTarget target = request.privateTarget;
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override public File partFile() throws java.io.IOException { return target.partFile(); }
            @Override public boolean exists() { return false; }
            @Override public boolean publish(File file) throws java.io.IOException {
                cancelledWhileSaving[0] = request.cancel();
                return target.publish(file);
            }
        };

        new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);

        assertTrue("Download ended", ended.await(10, TimeUnit.SECONDS));
        assertFalse(cancelledWhileSaving[0]);
        assertTrue(saved);
        assertNull(error);
        assertTrue(published.get());
    }

    private DownloadRequest request(String url) throws Exception {
        part = new File(tmp.getRoot(), "download.part");
        File destination = tmp.newFile("saved.jpg");
        DownloadRequest request = new DownloadRequest(url, null, "a.jpg");
        request.quiet = true;
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override public File partFile() { return part; }
            @Override public boolean exists() { return false; }
            @Override public boolean publish(File file) throws java.io.IOException {
                Files.copy(file.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                published.set(true);
                return true;
            }
        };
        request.tracker = new DownloadRequest.Tracker() {
            @Override public void started() {}
            @Override public void ended(boolean success, Uri document, Throwable failure) {
                saved = success;
                error = failure;
                ended.countDown();
            }
            @Override public void alreadyDownloading() { ended.countDown(); }
        };
        return request;
    }

    private void assertCancelledWithoutAFile() {
        assertFalse(saved);
        assertTrue(String.valueOf(error), error instanceof DownloadRequest.Cancelled);
        assertFalse(published.get());
        assertFalse(part.exists());
    }

    private static void readRequest(Socket socket) throws Exception {
        socket.setSoTimeout(5000);
        BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
        for (String line; (line = input.readLine()) != null && !line.isEmpty(); ) {}
    }
}
