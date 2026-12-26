package app.morphe.extension.instagram.patches;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.net.IDN;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

public final class BrowserFilter {
    private static final Pref.Cached<Boolean> enabled =
            new Pref.Cached<>(() -> Pref.on(Settings.BROWSER_FILTER), Settings.BROWSER_FILTER.key);
    private static final Pref.Cached<String> selection =
            new Pref.Cached<>(() -> Pref.value(Settings.BROWSER_LISTS), Settings.BROWSER_LISTS.key);

    private static volatile BrowserFilter active;
    private final String selected;
    private volatile List<BrowserDomains> lists = new ArrayList<>();
    private int count;
    private long lastUpdated;

    private BrowserFilter(Context context, String selected) throws IOException {
        this.selected = selected;
        boolean needLight = false;
        for (BrowserLists list : BrowserLists.selected(selected)) {
            File file = list.file(context);
            if (list == BrowserLists.LIGHT && !file.exists()) {
                needLight = true;
                continue;
            }
            try {
                lists.add(BrowserDomains.open(file));
                lastUpdated = Math.max(lastUpdated, file.lastModified());
            } catch (IOException missing) {
                // A restored selection may refer to a list this phone hasn't downloaded.
                if (list == BrowserLists.LIGHT) needLight = true;
            }
        }
        if (needLight || lists.isEmpty()) {
            // Android's AssetInputStream reports the remaining asset length, including for compressed assets.
            try (DataInputStream input = new DataInputStream(context.getAssets().open("spookd/browser/light.txt"))) {
                int length = input.available();
                if (length <= 0 || length > BrowserDomains.MAX_BYTES) throw new IOException("Invalid asset length");
                byte[] bytes = new byte[length];
                input.readFully(bytes);
                if (input.read() != -1) throw new IOException("Incomplete blocklist");
                lists.add(new BrowserDomains(ByteBuffer.wrap(bytes)));
            }
        }
    }

    static synchronized void invalidate() {
        active = null;
    }

    static BrowserFilter current() throws IOException {
        String selected = selection.get();
        BrowserFilter filter = active;
        return filter != null && filter.selected.equals(selected) ? filter : load(Utils.getContext(), selected);
    }

    // Serve the original lists immediately while the worker builds a single index.
    private static synchronized BrowserFilter load(Context context, String selected) throws IOException {
        if (active == null || !active.selected.equals(selected)) {
            BrowserFilter next = new BrowserFilter(context, selected);
            active = next;
            if (next.lists.size() > 1) {
                Utils.runOnBackgroundThread(() -> {
                    try {
                        if (next == active) next.uniqueCount();
                    } catch (IOException | RuntimeException ignored) {
                        // The original lists still work if there is no space for an index.
                    }
                });
            }
        }
        return active;
    }

    synchronized int uniqueCount() throws IOException {
        if (count == 0) {
            BrowserDomains merged = BrowserDomains.merge(lists, Utils.getContext().getCacheDir());
            lists = Collections.singletonList(merged);
            count = merged.count();
        }
        return count;
    }

    long lastUpdated() {
        return lastUpdated;
    }

    boolean isCurrent() {
        return this == active && selected.equals(selection.get());
    }

    public static WebResourceResponse intercept(WebResourceRequest request) {
        try {
            if (request == null || request.isForMainFrame() || !SettingsStatus.browserFilter
                    || SafeStartup.featuresOff() || !enabled.get()) return null;
            String host = host(request.getUrl());
            if (host == null) return null;
            for (BrowserDomains domains : current().lists) {
                if (domains.matches(host)) {
                    return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content",
                            Collections.singletonMap("Cache-Control", "no-store"), new ByteArrayInputStream(new byte[0]));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Let Instagram handle unreadable requests. Never log browsing history.
        }
        return null;
    }

    static String host(Uri uri) {
        if (uri == null || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            return null;
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) return null;
        for (int i = 0; i < host.length(); i++) {
            if (host.charAt(i) > 127) {
                host = IDN.toASCII(host);
                break;
            }
        }
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        host = host.toLowerCase(Locale.ROOT);
        return BrowserDomains.validHost(host) ? host : null;
    }
}
