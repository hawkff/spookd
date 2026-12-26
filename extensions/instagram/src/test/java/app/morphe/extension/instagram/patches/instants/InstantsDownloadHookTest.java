package app.morphe.extension.instagram.patches.instants;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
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
import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.patches.download.gallery.GalleryItem;
import app.morphe.extension.instagram.patches.download.gallery.GalleryTab;
import com.instagram.common.session.UserSession;
import app.morphe.extension.instagram.db.SpookdInstantsDb;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.entity.UserData;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class InstantsDownloadHookTest {
    @Test
    public void skipsTutorialSamplesBeforeClaimingADownload() {
        assertFalse(InstantsDownloadHook.canCapture(null));
        assertFalse(InstantsDownloadHook.canCapture(""));
        assertFalse(InstantsDownloadHook.canCapture("instantssample-ec7ec78d-5852-4a94-aba8-a696f7a1bed3"));
        assertTrue(InstantsDownloadHook.canCapture("123456789"));
    }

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
    public void offModeDoesNotEvenReadTheViewerSessionOrMedia() throws Exception {
        java.lang.reflect.Field context = field(Class.forName("app.morphe.extension.shared.Utils"), "context");
        java.lang.reflect.Field off = field(SafeStartup.class, "featuresOff");
        Object oldContext = context.get(null), oldOff = off.get(null);
        context.set(null, RuntimeEnvironment.getApplication());
        off.set(null, false);
        boolean saved = SharedPref.getBooleanPref(Settings.INSTANTS_DOWNLOAD);
        int[] reads = {0};
        try {
            SharedPref.setBooleanPref(Settings.INSTANTS_DOWNLOAD.key, false);
            InstantsDownloadHook.onInstantDisplayed(new Object(), new Object(), new UserSession("33") {
                @Override public String getUserId() { reads[0]++; return super.getUserId(); }
            });
            assertEquals(0, reads[0]);
        } finally {
            SharedPref.setBooleanPref(Settings.INSTANTS_DOWNLOAD.key, saved);
            context.set(null, oldContext);
            off.set(null, oldOff);
        }
    }

    @Test
    public void aQueuedAccountCannotBorrowAnotherAccountsOptInAfterOptingOut() throws Exception {
        java.lang.reflect.Field context = field(Class.forName("app.morphe.extension.shared.Utils"), "context");
        java.lang.reflect.Field off = field(SafeStartup.class, "featuresOff");
        Object oldContext = context.get(null), oldOff = off.get(null);
        context.set(null, RuntimeEnvironment.getApplication());
        off.set(null, false);
        String oldOwner = SharedPref.getStringPref(AccountSettings.OWNER_KEY, "");
        boolean oldEnabled = SharedPref.getBooleanPref(Settings.INSTANTS_DOWNLOAD);
        try {
            synchronized (AccountSettings.class) {
                SharedPref.setStringPref(AccountSettings.OWNER_KEY, "33");
                SharedPref.setBooleanPref(Settings.INSTANTS_DOWNLOAD.key, true);
            }
            GalleryItem captured = new GalleryItem(GalleryTab.INSTANTS, GalleryItem.PHOTO,
                    "alice", "11", "101", null, "33", null);
            java.util.function.BooleanSupplier pendingHandoff =
                    () -> InstantsDownloadHook.savingEnabledForAccount(captured.accountId);
            assertTrue(pendingHandoff.getAsBoolean());
            SharedPref.setBooleanPref(Settings.INSTANTS_DOWNLOAD.key, false);
            assertFalse(pendingHandoff.getAsBoolean());
            synchronized (AccountSettings.class) {
                SharedPref.setStringPref(AccountSettings.OWNER_KEY, "44");
                SharedPref.setBooleanPref(Settings.INSTANTS_DOWNLOAD.key, true);
            }
            assertFalse(pendingHandoff.getAsBoolean());
            assertTrue(InstantsDownloadHook.savingEnabledForAccount("44"));
            assertFalse(InstantsDownloadHook.savingEnabledForAccount(null));
            assertEquals("33", captured.accountId);
        } finally {
            synchronized (AccountSettings.class) {
                SharedPref.setStringPref(AccountSettings.OWNER_KEY, oldOwner);
                SharedPref.setBooleanPref(Settings.INSTANTS_DOWNLOAD.key, oldEnabled);
            }
            context.set(null, oldContext);
            off.set(null, oldOff);
        }
    }

    private static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
        java.lang.reflect.Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test
    public void missingOrThrowingSenderIdsUseTheCachedAuthor() {
        UserData broken = new UserData(null) {
            @Override public String getUserId() throws Exception { throw new IOException("No user id"); }
            @Override public String getUsername() throws Exception { throw new IOException("No username"); }
        };
        assertArrayEquals(new String[]{"11", "alice"}, InstantsDownloadHook.senderMetadata(broken, user("11", "alice")));
        assertArrayEquals(new String[]{"11", "alice"}, InstantsDownloadHook.senderMetadata(user("", "incomplete"), user("11", "alice")));
        assertArrayEquals(new String[]{null, null}, InstantsDownloadHook.senderMetadata(broken, broken));
    }

    @Test
    public void anUnreadableUsernameCanUseOnlyTheSameAuthorsName() {
        UserData brokenName = new UserData(null) {
            @Override public String getUserId() { return "11"; }
            @Override public String getUsername() throws Exception { throw new IOException("No username"); }
        };
        assertArrayEquals(new String[]{"11", "alice"}, InstantsDownloadHook.senderMetadata(brokenName, user("11", "alice")));
        assertArrayEquals(new String[]{"11", null}, InstantsDownloadHook.senderMetadata(brokenName, user("22", "bob")));
        assertArrayEquals(new String[]{"11", null}, InstantsDownloadHook.senderMetadata(brokenName, null));
    }

    private static UserData user(String id, String name) {
        return new UserData(null) {
            @Override public String getUserId() { return id; }
            @Override public String getUsername() { return name; }
        };
    }

    @Test
    public void legacyLinksRemainReadableWithoutAnyBackfill() {
        SpookdInstantsDb db = SpookdInstantsDb.getInstance(RuntimeEnvironment.getApplication());
        db.clearAll();
        db.insertOrIgnore("101", "alice", "11", "https://example.com/expired.jpg", null, false, 5000L, "abc");
        assertEquals("101", db.getAll().get(0)[0]);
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
