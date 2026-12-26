package app.morphe.extension.instagram.patches;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Network;
import android.preference.Preference;
import android.text.format.DateUtils;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.NumberFormat;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

public enum BrowserLists {
    LIGHT("HaGeZi Multi Light", "light"),
    NORMAL("HaGeZi Multi Normal", "multi"),
    PRO("HaGeZi Multi Pro", "pro"),
    PRO_PLUS("HaGeZi Multi Pro++", "pro.plus"),
    ULTIMATE("HaGeZi Multi Ultimate", "ultimate"),
    THREATS("HaGeZi Threat Intelligence Mini", "tif.mini"),
    OISD_SMALL("OISD Small", "oisd-small"),
    OISD_BIG("OISD Big", "oisd-big");

    private static final AtomicBoolean updating = new AtomicBoolean();
    private static WeakReference<Preference> displayed = new WeakReference<>(null);
    private final String label;
    private final String id;

    BrowserLists(String label, String id) {
        this.label = label;
        this.id = id;
    }

    File file(Context context) {
        return new File(context.getFilesDir(), "spookd-browser-" + id + ".txt");
    }

    static EnumSet<BrowserLists> selected(String saved) {
        EnumSet<BrowserLists> lists = EnumSet.noneOf(BrowserLists.class);
        for (String id : saved.split(",")) {
            for (BrowserLists list : values()) if (list.id.equals(id)) lists.add(list);
        }
        if (lists.isEmpty()) lists.add(LIGHT);
        return lists;
    }

    private boolean available(Context context) {
        if (this == LIGHT) return true;
        try {
            BrowserDomains.open(file(context));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Bind only a visible row, not the copies made for the search index. */
    public static void onRowDisplayed(Preference row) {
        if (row == null) return;
        row.setSummary(str("spookd_browser_lists_desc"));
        displayed = new WeakReference<>(row);
        refreshSummary();
    }

    private static void refreshSummary() {
        WeakReference<Preference> target = displayed;
        if (target.get() == null) return;
        Utils.runOnBackgroundThread(() -> {
            try {
                BrowserFilter filter = BrowserFilter.current();
                String count = NumberFormat.getIntegerInstance().format(filter.uniqueCount());
                long time = filter.lastUpdated();
                String updated = time == 0 ? str("spookd_browser_bundled")
                        : str("spookd_browser_last_update", DateUtils.formatDateTime(Utils.getContext(), time,
                                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH));
                String summary = str("spookd_browser_domain_count", count) + "\n" + updated + "\n"
                        + str("spookd_browser_lists_desc");
                Utils.runOnMainThread(() -> {
                    Preference row = target.get();
                    if (row != null && target == displayed && filter.isCurrent()) row.setSummary(summary);
                });
            } catch (IOException | RuntimeException ignored) {
                // Leave the instructions in place if the index is unavailable.
            }
        });
    }

    public static void show(Context context) {
        BrowserLists[] all = values();
        String[] names = new String[all.length];
        boolean[] checked = new boolean[all.length];
        String owner = SharedPref.getStringPref(AccountSettings.OWNER_KEY, "");
        EnumSet<BrowserLists> lists = selected(SharedPref.getStringPref(Settings.BROWSER_LISTS));
        for (int i = 0; i < all.length; i++) {
            names[i] = all[i].label;
            checked[i] = lists.contains(all[i]);
        }

        new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(context))
                .setTitle(str("spookd_browser_lists"))
                .setMultiChoiceItems(names, checked, (dialog, index, enabled) -> {
                    if (enabled) lists.add(all[index]);
                    else lists.remove(all[index]);
                })
                .setPositiveButton(str("spookd_apply"), (dialog, which) -> apply(lists, owner, false))
                .setNeutralButton(str("spookd_browser_update"), (dialog, which) -> apply(lists, owner, true))
                .setNegativeButton(str("spookd_cancel"), null)
                .show();
    }

    private static void apply(EnumSet<BrowserLists> lists, String owner, boolean refresh) {
        if (lists.isEmpty()) {
            Utils.showToastShort(str("spookd_browser_lists_empty"));
            return;
        }
        if (!updating.compareAndSet(false, true)) {
            Utils.showToastShort(str("spookd_browser_updating"));
            return;
        }
        Context context = Utils.getContext();
        Utils.runOnBackgroundThread(() -> {
            try {
                update(context, lists, owner, refresh, (list, output) -> list.download(output, null, null));
                Utils.showToastShort(str("spookd_browser_lists_applied"));
            } catch (IOException | RuntimeException e) {
                Utils.showToastShort(str("spookd_browser_lists_failed"));
            } finally {
                updating.set(false);
            }
        });
    }

    interface Downloader {
        void download(BrowserLists list, File output) throws IOException;
    }

    interface AutomaticDownloader {
        void download(BrowserLists list, File output, BooleanSupplier current) throws IOException;
    }

    static void refreshDue(Context context, long now, BooleanSupplier permitted, AutomaticDownloader downloader)
            throws IOException {
        if (!updating.compareAndSet(false, true)) return;
        try {
            SharedPreferences live = context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
            String owner;
            String saved;
            synchronized (AccountSettings.class) {
                owner = live.getString(AccountSettings.OWNER_KEY, "");
                if (!AccountSettings.isLiveOwner(live, owner)) return;
                saved = SharedPref.getStringPref(Settings.BROWSER_LISTS);
            }
            EnumSet<BrowserLists> due = selected(saved);
            due.removeIf(list -> !BrowserUpdates.due(list.file(context).lastModified(), now));
            if (due.isEmpty()) return;
            BooleanSupplier current = () -> permitted.getAsBoolean() && AccountSettings.isLiveOwner(live, owner)
                    && saved.equals(SharedPref.getStringPref(Settings.BROWSER_LISTS));
            try {
                update(context, due, owner, true, (list, file) -> downloader.download(list, file, current), current);
            } catch (IOException failure) {
                // Leaving the app, changing networks or switching accounts isn't a failed download.
                if (current.getAsBoolean()) throw failure;
            }
        } finally {
            updating.set(false);
        }
    }

    static void update(Context context, EnumSet<BrowserLists> lists, String owner, boolean refresh,
                       Downloader downloader) throws IOException {
        update(context, lists, owner, refresh, downloader, null);
    }

    private static void update(Context context, EnumSet<BrowserLists> lists, String owner, boolean refresh,
                               Downloader downloader, BooleanSupplier automatic) throws IOException {
        Map<File, File> staged = new LinkedHashMap<>();
        Map<File, File> backups = new LinkedHashMap<>();
        try {
            StringBuilder ids = new StringBuilder();
            for (BrowserLists list : lists) {
                if (refresh || !list.available(context)) {
                    if (automatic != null && !automatic.getAsBoolean()) return;
                    if (automatic == null && staged.isEmpty()) Utils.showToastShort(str("spookd_browser_updating"));
                    File temp = File.createTempFile("spookd-browser-", ".part", context.getFilesDir());
                    staged.put(list.file(context), temp);
                    downloader.download(list, temp);
                    BrowserDomains.open(temp);
                }
                if (ids.length() > 0) ids.append(',');
                ids.append(list.id);
            }
            // Android can deny hard links even inside the app's files directory. Copy before taking locks.
            for (File target : staged.keySet()) {
                if (!target.isFile()) continue;
                File backup = File.createTempFile("spookd-browser-", ".old", context.getFilesDir());
                backups.put(target, backup);
                Files.copy(target.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
                // The modification time is the last successful download, not the rollback time.
                if (!backup.setLastModified(target.lastModified())) throw new IOException("Could not back up list date");
            }
            SharedPreferences live = context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
            // A filter load must not map a mix of old and new lists during publication or rollback.
            synchronized (BrowserFilter.class) {
                synchronized (AccountSettings.class) {
                    if (!AccountSettings.isLiveOwner(live, owner)) throw new IOException("Settings changed");
                    if (automatic != null && !automatic.getAsBoolean()) return;
                    try {
                        // Only manual changes may write the selection. A daily refresh may cover a subset.
                        publish(staged, backups, live, automatic == null ? ids.toString() : null);
                    } finally {
                        BrowserFilter.invalidate();
                        if (automatic == null) Pref.invalidateCaches();
                    }
                }
            }
            Utils.runOnMainThread(BrowserLists::refreshSummary);
        } finally {
            for (File temp : staged.values()) temp.delete();
            for (File backup : backups.values()) backup.delete();
        }
    }

    private static void publish(Map<File, File> staged, Map<File, File> backups,
                                SharedPreferences live, String ids) throws IOException {
        String key = Settings.BROWSER_LISTS.key;
        String previous = live.getString(key, null);
        int replaced = 0;
        try {
            for (Map.Entry<File, File> entry : staged.entrySet()) {
                replace(entry.getValue(), entry.getKey());
                replaced++;
            }
            if (ids == null) return;
            boolean saved = false;
            try {
                saved = live.edit().putString(key, ids).commit();
                if (!saved) throw new IOException("Could not save list selection");
            } finally {
                // A failed commit can still change the in-memory selection.
                if (!saved) live.edit().putString(key, previous).commit();
            }
        } catch (IOException | RuntimeException failure) {
            for (File target : staged.keySet()) {
                if (replaced-- == 0) break;
                try {
                    File backup = backups.remove(target);
                    if (backup == null) Files.deleteIfExists(target.toPath());
                    else replace(backup, target);
                } catch (IOException | RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
    }

    private static void replace(File source, File target) throws IOException {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    void download(File output, Network network, BooleanSupplier permitted) throws IOException {
        String path = id.startsWith("oisd-")
                ? "sjhgvr/oisd/main/domainswild2_" + id.substring(5) + ".txt"
                : "hagezi/dns-blocklists/main/wildcard/" + id + "-onlydomains.txt";
        URL url = new URL("https://raw.githubusercontent.com/" + path);
        if (permitted != null && !permitted.getAsBoolean()) throw new IOException("Automatic download paused");
        // Pin automatic traffic to the validated default network, even if the default changes before connect.
        HttpURLConnection connection = (HttpURLConnection) (network == null
                ? url.openConnection() : network.openConnection(url));
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setUseCaches(false);
        connection.setRequestProperty("User-Agent", "spookd");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("List unavailable");
            try (InputStream input = connection.getInputStream()) {
                BrowserDomains.compile(permitted == null ? input : new FilterInputStream(input) {
                    private long nextCheck;

                    @Override public int read(byte[] bytes, int off, int len) throws IOException {
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now >= nextCheck) {
                            if (!permitted.getAsBoolean()) throw new IOException("Automatic download paused");
                            nextCheck = now + 1000;
                        }
                        return super.read(bytes, off, len);
                    }
                }, output);
            }
        } finally {
            connection.disconnect();
        }
    }
}
