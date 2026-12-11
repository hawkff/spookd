/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class ViewingCopyTest {
    private static final byte[] MEDIA = {1, 2, 3, 4};

    @Rule
    public final TemporaryFolder cache = new TemporaryFolder();

    /** Publishes a finished part, then deletes the part path as the downloader does right after. */
    private static boolean download(DownloadRequest.PrivateTarget target) throws Exception {
        File part = target.partFile();
        Files.write(part.toPath(), MEDIA);
        try {
            return target.publish(part);
        } finally {
            part.delete();
        }
    }

    @Test
    public void thePublishedCopySurvivesTheDownloadersCleanup() throws Exception {
        DownloadUtils.ViewingCopy copy = new DownloadUtils.ViewingCopy(cache.getRoot(), () -> {});
        assertTrue(download(copy.target()));

        File opened = copy.call();
        assertArrayEquals(MEDIA, Files.readAllBytes(opened.toPath()));
        // Claimed, so discarding afterwards leaves it to the viewer.
        copy.discard();
        assertTrue(opened.exists());
    }

    @Test
    public void aCopyArrivingAfterItWasDiscardedIsDeleted() throws Exception {
        AtomicInteger cancels = new AtomicInteger();
        DownloadUtils.ViewingCopy copy = new DownloadUtils.ViewingCopy(cache.getRoot(), cancels::incrementAndGet);
        copy.discard();

        assertFalse(download(copy.target()));
        assertEquals(0, cache.getRoot().listFiles().length);
        assertNull(copy.call());
        assertEquals(1, cancels.get());
    }

    @Test
    public void discardingAnUnclaimedCopyDeletesIt() throws Exception {
        DownloadUtils.ViewingCopy copy = new DownloadUtils.ViewingCopy(cache.getRoot(), () -> {});
        assertTrue(download(copy.target()));
        copy.discard();

        assertEquals(0, cache.getRoot().listFiles().length);
        assertNull(copy.call());
    }
}
