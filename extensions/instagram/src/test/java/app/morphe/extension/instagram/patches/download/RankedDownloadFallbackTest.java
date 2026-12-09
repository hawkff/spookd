package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;

/** A higher DASH rendition that fails must not lose the complete progressive file of an automatic download. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class RankedDownloadFallbackTest {
    private static final byte[] PROGRESSIVE = "720p progressive video".getBytes(StandardCharsets.US_ASCII);

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void aFailedHigherRenditionFallsBackToTheProgressiveFile() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            List<String> paths = Collections.synchronizedList(new ArrayList<>());
            Thread responses = serve(server, 2, paths);
            File saved = tmp.newFile("saved.mp4");
            assertTrue(download(server.getLocalPort(), "/progressive_720.mp4", saved));
            responses.join(10_000);
            assertEquals(List.of("/dash_1080.mp4", "/progressive_720.mp4"), paths);
            assertArrayEquals(PROGRESSIVE, Files.readAllBytes(saved.toPath()));
        }
    }

    @Test
    public void aChosenRenditionWithoutFallbackStillFails() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            List<String> paths = Collections.synchronizedList(new ArrayList<>());
            Thread responses = serve(server, 1, paths);
            assertFalse(download(server.getLocalPort(), null, tmp.newFile("unsaved.mp4")));
            responses.join(10_000);
            assertEquals(List.of("/dash_1080.mp4"), paths);
        }
    }

    private boolean download(int port, String fallbackPath, File destination) throws Exception {
        String base = "http://127.0.0.1:" + port;
        DownloadRequest request = new DownloadRequest(base + "/dash_1080.mp4", null, "video.mp4");
        request.quiet = true;
        request.qualitySources.add(new DownloadRequest.Source(base + "/dash_1080.mp4", null));
        if (fallbackPath != null) request.fallbackUrl = base + fallbackPath;
        request.privateTarget = new DownloadRequest.PrivateTarget() {
            @Override public File partFile() throws java.io.IOException { return tmp.newFile(); }
            @Override public boolean exists() { return false; }
            @Override public boolean publish(File part) throws java.io.IOException {
                Files.copy(part.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return true;
            }
        };
        CountDownLatch ended = new CountDownLatch(1);
        AtomicBoolean saved = new AtomicBoolean();
        request.tracker = new DownloadRequest.Tracker() {
            @Override public void started() {}
            @Override public void ended(boolean success, Uri document, Throwable error) {
                saved.set(success);
                ended.countDown();
            }
            @Override public void alreadyDownloading() { ended.countDown(); }
        };
        new MediaDownloader(RuntimeEnvironment.getApplication()).enqueue(request);
        assertTrue("Download ended", ended.await(15, TimeUnit.SECONDS));
        return saved.get();
    }

    /** Answers the DASH path with 404 and every other path with the progressive bytes. */
    private static Thread serve(ServerSocket server, int count, List<String> paths) {
        Thread thread = new Thread(() -> {
            for (int i = 0; i < count; i++) {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    BufferedReader input = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    String path = input.readLine().split(" ")[1];
                    paths.add(path);
                    for (String line; (line = input.readLine()) != null && !line.isEmpty(); ) {}
                    OutputStream output = socket.getOutputStream();
                    if (path.startsWith("/dash")) {
                        output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                .getBytes(StandardCharsets.US_ASCII));
                    } else {
                        output.write(("HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: "
                                + PROGRESSIVE.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        output.write(PROGRESSIVE);
                    }
                    output.flush();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }
        });
        thread.start();
        return thread;
    }
}
