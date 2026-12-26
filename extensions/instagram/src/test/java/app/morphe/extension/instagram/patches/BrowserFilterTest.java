package app.morphe.extension.instagram.patches;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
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
