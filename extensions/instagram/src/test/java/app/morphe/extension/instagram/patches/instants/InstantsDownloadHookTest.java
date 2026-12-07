package app.morphe.extension.instagram.patches.instants;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.instagram.db.SpookdInstantsDb;
import app.morphe.extension.instagram.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class InstantsDownloadHookTest {
    @Test
    public void failedAndSkippedRequestsReleaseTheirAccountScopedClaimForRetry() {
        String key = "33:101";
        assertTrue(InstantsDownloadHook.claim(key));
        assertFalse(InstantsDownloadHook.claim(key));
        assertTrue(InstantsDownloadHook.claim("44:101"));
        DownloadRequest.Tracker tracker = InstantsDownloadHook.releaseOnEnd(null, key);
        tracker.ended(false, null, new IOException("offline"));
        assertTrue(InstantsDownloadHook.claim(key));
        tracker.ended(false, null, null);
        assertTrue(InstantsDownloadHook.claim(key));
        tracker.alreadyDownloading();
        InstantsDownloadHook.release("44:101");
    }

    @Test
    public void pendingWorkIsBoundedAndFreedSlotsCanRetry() {
        for (int i = 0; i < 32; i++) assertTrue(InstantsDownloadHook.claim("bound:" + i));
        try {
            assertFalse(InstantsDownloadHook.claim("overflow"));
            InstantsDownloadHook.release("bound:0");
            assertTrue(InstantsDownloadHook.claim("overflow"));
        } finally {
            for (int i = 0; i < 32; i++) InstantsDownloadHook.release("bound:" + i);
            InstantsDownloadHook.release("overflow");
        }
    }

    @Test
    public void savingIsOptInAndCaptureHasNoSeenOrViewerCalls() throws Exception {
        assertFalse(Settings.INSTANTS_DOWNLOAD.defaultValue);
        String source = source("extensions/instagram/src/main/java/app/morphe/extension/instagram/patches/instants/InstantsDownloadHook.java");
        assertFalse(source.contains("InstantsSeen"));
        assertFalse(source.contains("markSeen"));
        assertFalse(source.contains("VaultViewer"));
        assertFalse(source.contains("noteInstantMedia"));
        String patch = source("patches/src/main/kotlin/app/spookd/patches/instagram/misc/instants/InstantsDownloadPatch.kt");
        assertFalse(patch.contains("instantItemConstructor()"));
        assertTrue(patch.contains("onInstantDisplayed"));
    }

    @Test
    public void legacyLinksRemainReadableWithoutAnyBackfill() {
        SpookdInstantsDb db = SpookdInstantsDb.getInstance(RuntimeEnvironment.getApplication());
        db.clearAll();
        db.insertOrIgnore("101", "alice", "11", "https://example.com/expired.jpg", null, false, 5000L, "abc");
        assertTrue(db.has("101"));
        assertEquals("https://example.com/expired.jpg", db.getAll().get(0)[2]);
        db.clearAll();
    }

    private static String source(String relative) throws IOException {
        java.nio.file.Path root = Paths.get("").toAbsolutePath();
        while (root != null && !Files.exists(root.resolve(relative))) root = root.getParent();
        if (root == null) throw new IOException("Source not found: " + relative);
        return new String(Files.readAllBytes(root.resolve(relative)), java.nio.charset.StandardCharsets.UTF_8);
    }
}
