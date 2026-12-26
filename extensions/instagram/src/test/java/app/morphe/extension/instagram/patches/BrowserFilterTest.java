package app.morphe.extension.instagram.patches;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class BrowserFilterTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        reset();
        SettingsStatus.browserFilter = true;
    }

    @After
    public void reset() {
        SettingsStatus.browserFilter = false;
        ReflectionHelpers.setStaticField(AccountSettings.class, "liveFileReplaced", false);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        BrowserFilter.invalidate();
        Pref.invalidateCaches();
    }

    @Test
    public void bundledLightWorksOfflineAndNeverBlocksThePageItself() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        String path = "patches/src/main/resources/instagram/browser/light.txt.gz";
        while (root != null && !Files.exists(root.resolve(path))) root = root.getParent();
        if (root == null) throw new IOException("Missing Light blocklist");
        File apk = temp.newFile("browser.apk");
        try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(root.resolve(path)));
             ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(apk.toPath()))) {
            zip.putNextEntry(new ZipEntry("assets/spookd/browser/light.txt"));
            in.transferTo(zip);
        }
        AssetManager assets = context.getAssets();
        ReflectionHelpers.callInstanceMethod(assets, "addAssetPath",
                ReflectionHelpers.ClassParameter.from(String.class, apk.getAbsolutePath()));

        String url = "https://sub.GOOGLE-ANALYTICS.com.:443/pixel";
        assertNull(BrowserFilter.intercept(request(url, true)));
        assertNull(BrowserFilter.intercept(request("https://notgoogle-analytics.com/pixel", false)));
        assertNull(BrowserFilter.intercept(request("https://google-analytics.com.example.org", false)));
        assertNull(BrowserFilter.intercept(request("file://google-analytics.com/text", false)));
        assertNull(BrowserFilter.intercept(request("https://google-analytics.com@site.example/path", false)));
        WebResourceResponse blocked = BrowserFilter.intercept(request(url, false));
        assertEquals(204, blocked.getStatusCode());
        assertEquals(-1, blocked.getData().read());

        SharedPref.setBooleanPref(Settings.BROWSER_FILTER.key, false);
        Pref.invalidateCaches();
        assertNull(BrowserFilter.intercept(request(url, false)));
    }

    @Test
    public void optionalListsUseOnlySelectedSourcesAndMatchWholeLabels() throws IOException {
        assertEquals(Set.of(BrowserLists.LIGHT), BrowserLists.selected("../../other"));
        assertEquals(Set.of(BrowserLists.PRO_PLUS, BrowserLists.OISD_BIG),
                BrowserLists.selected("pro.plus,oisd-big"));
        File list = BrowserLists.OISD_SMALL.file(context);
        compile("# Entries: 3\r\nz.example\r\na.example\r\nmid.example", list);
        BrowserDomains domains = BrowserDomains.open(list);
        assertTrue(domains.matches("a.example"));
        assertTrue(domains.matches("sub.mid.example"));
        assertTrue(domains.matches("z.example"));
        assertFalse(domains.matches("zzz.example"));
        assertFalse(domains.matches("a.example.org"));
        // A missing second list must not replace the first or activate unselected Light.
        SharedPref.setStringPref(Settings.BROWSER_LISTS.key, "oisd-small,pro");
        Pref.invalidateCaches();
        assertEquals(204, BrowserFilter.intercept(request("https://a.example", false)).getStatusCode());
        assertNull(BrowserFilter.intercept(request("https://www.google-analytics.com", false)));
    }

    private File existingPro() throws IOException {
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "one");
        SharedPref.setStringPref(Settings.BROWSER_LISTS.key, "pro");
        File pro = BrowserLists.PRO.file(context);
        compile("# Entries: 1\nold.example\n", pro);
        return pro;
    }

    @Test
    public void wifiOnlyRequiresConfirmedWifiEvenForVpnConnections() {
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        ShadowNetworkCapabilities network = org.robolectric.Shadows.shadowOf(caps);
        assertFalse(BrowserUpdates.allowedNetwork(null, false));
        network.addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        assertFalse(BrowserUpdates.allowedNetwork(caps, true));
        network.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        assertTrue(BrowserUpdates.allowedNetwork(caps, true));
        network.addTransportType(NetworkCapabilities.TRANSPORT_VPN);
        assertTrue(BrowserUpdates.allowedNetwork(caps, true));
        network.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR);
        assertFalse(BrowserUpdates.allowedNetwork(caps, true));
        network.removeTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        assertFalse(BrowserUpdates.allowedNetwork(caps, true));
        assertTrue(BrowserUpdates.allowedNetwork(caps, false));
    }

    @Test
    public void leavingInstagramCancelsTheCurrentRunEvenAfterReentry() {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        org.robolectric.Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        org.robolectric.Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        Network active = manager.getActiveNetwork();
        org.robolectric.Shadows.shadowOf(manager).setNetworkCapabilities(active, caps);
        BrowserUpdates updates = new BrowserUpdates(context);
        assertFalse(updates.permitted(0, active));
        updates.onActivityStarted(null);
        try {
            assertTrue(updates.permitted(0, active));
            assertFalse(updates.permitted(0, null));
            Activity rotating = Robolectric.buildActivity(Activity.class).create().get();
            ReflectionHelpers.setField(rotating, "mChangingConfigurations", true);
            updates.onActivityStopped(rotating);
            assertTrue(updates.permitted(0, active));
            updates.onActivityStarted(null);
            assertTrue(updates.permitted(0, active));
            SharedPref.setBooleanPref(Settings.BROWSER_AUTO_UPDATE.key, false);
            assertFalse(updates.permitted(0, active));
            SharedPref.setBooleanPref(Settings.BROWSER_AUTO_UPDATE.key, true);
            updates.onActivityStopped(null);
            assertFalse(updates.permitted(0, active));
            updates.onActivityStarted(null);
            assertFalse(updates.permitted(0, active));
            assertTrue(updates.permitted(1, active));
            SharedPref.setBooleanPref(Settings.BROWSER_FILTER.key, false);
            assertFalse(updates.permitted(1, active));
        } finally {
            updates.onActivityStopped(null);
        }
    }

    @Test
    public void automaticRefreshOnlyDownloadsDueSelectionsAndCombinesOverlaps() throws Exception {
        File pro = existingPro();
        SharedPref.setStringPref(Settings.BROWSER_LISTS.key, "pro,oisd-small");
        Pref.invalidateCaches();
        long now = pro.lastModified();
        assertFalse(BrowserUpdates.due(now, now + BrowserUpdates.DAY - 1));
        assertTrue(BrowserUpdates.due(now, now + BrowserUpdates.DAY));
        assertTrue(BrowserUpdates.due(now, now - 1));
        assertTrue(BrowserUpdates.due(0, now));

        BrowserLists.AutomaticDownloader fail = (list, output, current) -> { throw new AssertionError("Unexpected download"); };
        BrowserLists.refreshDue(context, now, () -> false, fail);
        assertFalse(BrowserLists.OISD_SMALL.file(context).exists());
        BrowserLists.refreshDue(context, now, () -> true, (list, output, current) -> {
            assertEquals(BrowserLists.OISD_SMALL, list);
            compile("# Entries: 2\nold.example\nother.example\n", output);
        });
        assertEquals("pro,oisd-small", SharedPref.getStringPref(Settings.BROWSER_LISTS));
        BrowserFilter combined = BrowserFilter.current();
        assertEquals(2, combined.uniqueCount());
        assertTrue(combined.lastUpdated() >= now);
        assertEquals(204, BrowserFilter.intercept(request("https://sub.other.example", false)).getStatusCode());
        BrowserLists.refreshDue(context, System.currentTimeMillis(), () -> true, fail);
    }

    @Test
    public void manualSelectionRunsAfterAnAutomaticRefresh() throws Exception {
        File pro = existingPro();
        CountDownLatch downloading = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        FutureTask<Void> automatic = new FutureTask<>(() -> {
            BrowserLists.refreshDue(context, pro.lastModified() + BrowserUpdates.DAY, () -> true,
                    (list, output, current) -> {
                        downloading.countDown();
                        try {
                            assertTrue(resume.await(10, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            throw new IOException(e);
                        }
                        compile("# Entries: 1\nnew.example\n", output);
                    });
            return null;
        });
        BrowserLists.updates.execute(automatic);
        FutureTask<Void> manual = new FutureTask<>(() -> {
            BrowserLists.update(context, EnumSet.of(BrowserLists.LIGHT), "one", false,
                    (list, output) -> { throw new AssertionError("Unexpected download"); });
            return null;
        });
        try {
            assertTrue(downloading.await(10, TimeUnit.SECONDS));
            BrowserLists.updates.execute(manual);
        } finally {
            resume.countDown();
        }
        automatic.get(10, TimeUnit.SECONDS);
        manual.get(10, TimeUnit.SECONDS);
        assertEquals("light", SharedPref.getStringPref(Settings.BROWSER_LISTS));
        assertTrue(BrowserDomains.open(pro).matches("new.example"));
    }

    @Test
    public void aCancelledRefreshNeverPublishesOrReplacesTheSelection() throws Exception {
        File pro = existingPro();
        long oldTime = pro.lastModified();
        boolean[] foreground = {true};
        BrowserLists.refreshDue(context, oldTime + BrowserUpdates.DAY, () -> foreground[0], (list, output, current) -> {
            compile("# Entries: 1\nnew.example\n", output);
            foreground[0] = false;
        });
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertEquals(oldTime, pro.lastModified());
        BrowserLists.refreshDue(context, oldTime + BrowserUpdates.DAY, () -> true, (list, output, current) -> {
            compile("# Entries: 1\nnew.example\n", output);
            SharedPref.setStringPref(Settings.BROWSER_LISTS.key, "light");
            assertFalse(current.getAsBoolean());
        });
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertEquals("light", SharedPref.getStringPref(Settings.BROWSER_LISTS));
    }

    @Test
    public void laterDownloadFailureDiscardsTheWholeBatch() throws IOException {
        File pro = existingPro();
        assertThrows(IOException.class, () -> BrowserLists.update(context, BrowserLists.selected("pro,oisd-big"),
                "one", true, (list, output) -> {
                    assertFalse(Thread.holdsLock(AccountSettings.class));
                    assertTrue(BrowserDomains.open(pro).matches("old.example"));
                    if (list == BrowserLists.OISD_BIG) throw new IOException("Download interrupted");
                    compile("# Entries: 1\nnew.example\n", output);
                }));
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertFalse(BrowserLists.OISD_BIG.file(context).exists());
        assertEquals("pro", SharedPref.getStringPref(Settings.BROWSER_LISTS));
        assertEquals(0, context.getFilesDir().list((dir, name) -> name.endsWith(".part")).length);
    }

    @Test
    public void accountSwitchDuringDownloadLeavesRulesAndIncomingSelectionAlone() throws IOException {
        File pro = existingPro();
        assertThrows(IOException.class, () -> BrowserLists.update(context, EnumSet.of(BrowserLists.PRO),
                "one", true, (list, output) -> {
                    compile("# Entries: 1\nnew.example\n", output);
                    SharedPref.setStringPref(AccountSettings.OWNER_KEY, "two");
                    SharedPref.setStringPref(Settings.BROWSER_LISTS.key, "multi");
                }));
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertEquals("multi", SharedPref.getStringPref(Settings.BROWSER_LISTS));
    }

    @Test
    public void sameOwnerRestoreDuringDownloadPreventsPublication() throws IOException {
        File pro = existingPro();
        assertThrows(IOException.class, () -> BrowserLists.update(context, EnumSet.of(BrowserLists.PRO),
                "one", true, (list, output) -> {
                    compile("# Entries: 1\nnew.example\n", output);
                    assertTrue(AccountSettings.restoreLiveSettings(committed -> {
                        SharedPref.setStringPref(Settings.BROWSER_LISTS.key, "light");
                        committed.run();
                    }));
                }));
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertEquals("light", SharedPref.getStringPref(Settings.BROWSER_LISTS));
    }

    @Test
    public void publicationFailureRollsBackEarlierReplacements() throws IOException {
        File pro = existingPro();
        assertTrue(pro.setLastModified(100000));
        long before = pro.lastModified();
        assertTrue(BrowserLists.OISD_BIG.file(context).mkdir());
        assertThrows(IOException.class, () -> BrowserLists.update(context, BrowserLists.selected("pro,oisd-big"),
                "one", true, (list, output) -> compile("# Entries: 1\nnew.example\n", output)));
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertEquals("pro", SharedPref.getStringPref(Settings.BROWSER_LISTS));
        assertEquals(before, pro.lastModified());
    }

    @Test
    public void exceptionAfterSelectionWriteRestoresBothRulesAndSelection() throws IOException {
        File pro = existingPro();
        SharedPreferences live = context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
        SharedPreferences.OnSharedPreferenceChangeListener fail = (prefs, key) -> {
            if (Settings.BROWSER_LISTS.key.equals(key) && "pro,oisd-big".equals(prefs.getString(key, null))) {
                throw new IllegalStateException("Selection write failed");
            }
        };
        live.registerOnSharedPreferenceChangeListener(fail);
        try {
            assertThrows(IllegalStateException.class, () -> BrowserLists.update(context,
                    BrowserLists.selected("pro,oisd-big"), "one", true,
                    (list, output) -> compile("# Entries: 1\nnew.example\n", output)));
        } finally {
            live.unregisterOnSharedPreferenceChangeListener(fail);
        }
        assertTrue(BrowserDomains.open(pro).matches("old.example"));
        assertFalse(BrowserLists.OISD_BIG.file(context).exists());
        assertEquals("pro", SharedPref.getStringPref(Settings.BROWSER_LISTS));
    }

    @Test
    public void successfulRefreshReloadsActiveRulesAndApplyReusesLocalLists() throws IOException {
        existingPro();
        assertEquals(204, BrowserFilter.intercept(request("https://old.example", false)).getStatusCode());
        BrowserLists.update(context, EnumSet.of(BrowserLists.PRO), "one", true,
                (list, output) -> compile("# Entries: 1\nnew.example\n", output));
        assertNull(BrowserFilter.intercept(request("https://old.example", false)));
        assertEquals(204, BrowserFilter.intercept(request("https://new.example", false)).getStatusCode());
        BrowserLists.update(context, BrowserLists.selected("light,pro"), "one", false,
                (list, output) -> { throw new AssertionError("Unexpected download"); });
        assertEquals("light,pro", SharedPref.getStringPref(Settings.BROWSER_LISTS));
        assertEquals(0, context.getFilesDir().list((dir, name) -> name.endsWith(".old")).length);
    }

    @Test
    public void invalidDownloadsDoNotReplaceWorkingRules() throws IOException {
        File output = temp.newFile();
        compile("# Number of entries: 1\nads.example\n", output);
        for (String invalid : new String[]{"", "example.org", "# Entries: 2\npartial.example",
                "# Entries: 1\ncom", "# Entries: 1\nwrong..example", "# Entries: 1\nhttps://site.example/",
                "# Entries: 1\n" + "a".repeat(3000)}) {
            assertThrows(IOException.class, () -> compile(invalid, output));
            assertTrue(BrowserDomains.open(output).matches("ads.example"));
        }
    }

    private static void compile(String body, File output) throws IOException {
        BrowserDomains.compile(new ByteArrayInputStream(body.getBytes(US_ASCII)), output);
    }

    private static WebResourceRequest request(String url, boolean mainFrame) {
        return new WebResourceRequest() {
            @Override public Uri getUrl() { return Uri.parse(url); }
            @Override public boolean isForMainFrame() { return mainFrame; }
            @Override public boolean isRedirect() { return false; }
            @Override public boolean hasGesture() { return false; }
            @Override public String getMethod() { return "GET"; }
            @Override public Map<String, String> getRequestHeaders() { return Map.of(); }
        };
    }
}
