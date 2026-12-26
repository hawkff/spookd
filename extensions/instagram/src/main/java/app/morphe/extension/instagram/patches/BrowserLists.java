package app.morphe.extension.instagram.patches;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.AlertDialog;
import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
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
            boolean downloading = false;
            try {
                StringBuilder ids = new StringBuilder();
                for (BrowserLists list : lists) {
                    if (refresh || !list.available(context)) {
                        if (!downloading) Utils.showToastShort(str("spookd_browser_updating"));
                        downloading = true;
                        list.download(context);
                    }
                    if (ids.length() > 0) ids.append(',');
                    ids.append(list.id);
                }
                synchronized (AccountSettings.class) {
                    if (!owner.equals(SharedPref.getStringPref(AccountSettings.OWNER_KEY, ""))
                            || !SharedPref.setStringPref(Settings.BROWSER_LISTS.key, ids.toString())) {
                        throw new IOException("Could not save list selection");
                    }
                }
                Pref.invalidateCaches();
                Utils.showToastShort(str("spookd_browser_lists_applied"));
            } catch (IOException | RuntimeException e) {
                Utils.showToastShort(str("spookd_browser_lists_failed"));
            } finally {
                // Earlier downloads may have replaced active mappings before a later one failed.
                BrowserFilter.invalidate();
                updating.set(false);
            }
        });
    }

    private void download(Context context) throws IOException {
        String path = id.startsWith("oisd-")
                ? "sjhgvr/oisd/main/domainswild2_" + id.substring(5) + ".txt"
                : "hagezi/dns-blocklists/main/wildcard/" + id + "-onlydomains.txt";
        URL url = new URL("https://raw.githubusercontent.com/" + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setUseCaches(false);
        connection.setRequestProperty("User-Agent", "spookd");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("List unavailable");
            File temp = File.createTempFile("spookd-browser-", ".part", context.getFilesDir());
            try {
                try (InputStream input = connection.getInputStream()) {
                    BrowserDomains.compile(input, temp);
                }
                // Never truncate an active mapping or publish a partial download.
                Files.move(temp.toPath(), file(context).toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                temp.delete();
            }
        } finally {
            connection.disconnect();
        }
    }
}
