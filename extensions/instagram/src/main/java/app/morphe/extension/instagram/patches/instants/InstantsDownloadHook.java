/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.instants;

import android.net.Uri;

import java.util.HashSet;
import java.util.Set;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.crimera.legacydownloader.StorageUtils;
import app.morphe.extension.instagram.db.SpookdInstantsDb;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.patches.download.DownloadUtils;
import app.morphe.extension.instagram.patches.download.gallery.Gallery;
import app.morphe.extension.instagram.patches.download.gallery.GalleryItem;
import app.morphe.extension.instagram.patches.download.gallery.GalleryStore;
import app.morphe.extension.instagram.patches.download.gallery.GalleryTab;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

import com.instagram.common.session.UserSession;

/** Retains displayed Instants through the shared downloader; never opens media or sends a receipt. */
@SuppressWarnings("unused")
public final class InstantsDownloadHook {
    private static final int MAX_PENDING = 32;
    private static final Set<String> pending = new HashSet<>();
    private static MediaDownloader downloader;

    private InstantsDownloadHook() {}

    /** Background thread: clears legacy links and retained private Instants, cancelling pending captures. */
    public static boolean clearVault(SpookdInstantsDb db) {
        boolean files = GalleryStore.get().deleteCaptures(GalleryTab.INSTANTS);
        return db.clearAll() && files;
    }

    static boolean canCapture(String id) {
        // Instagram gives tutorial samples a new ID each time, so deduplication misses them.
        return id != null && !id.isEmpty() && !id.startsWith("instantssample-");
    }

    static synchronized boolean claim(String key) {
        return key != null && pending.size() < MAX_PENDING && pending.add(key);
    }

    static synchronized void release(String key) {
        pending.remove(key);
    }

    /** A displayed item, not an item built for preloading. Reads all native data before any async work. */
    public static void onInstantDisplayed(Object media, Object author, UserSession session) {
        String key = null;
        try {
            if (!Pref.on(Settings.INSTANTS_DOWNLOAD) || media == null || session == null) return;
            long epoch = GalleryStore.captureEpoch();
            boolean phone = Pref.saveDownloadsToPhoneStorage();
            if (!phone && !Gallery.enabled()) return;
            String account = session.getUserId();
            if (!savingEnabledForAccount(account)) return;
            MediaData data = new MediaData(media, session);
            String id = data.getMediaPkId();
            if (!canCapture(id)) return;
            key = account + ":" + id;
            if (!claim(key)) return;
            UserData sender = null;
            try {
                sender = data.getUserData();
            } catch (Exception | LinkageError ignored) {
            }
            String[] senderDetails = senderMetadata(sender, author == null ? null : new UserData(author));
            String ownerId = senderDetails[0];
            String username = senderDetails[1];
            Long takenAt = null;
            try {
                Long seconds = data.getTakenAtSeconds();
                if (seconds != null && seconds > 0) takenAt = Math.multiplyExact(seconds, 1000L);
            } catch (Exception | LinkageError ignored) {
            }
            GalleryItem item = new GalleryItem(GalleryTab.INSTANTS,
                    data.isVideo() ? GalleryItem.VIDEO : GalleryItem.PHOTO,
                    username, ownerId, id, null, account, takenAt);
            DownloadRequest request = DownloadUtils.instantRequest(data, item, epoch, phone);
            String capturedKey = key;
            request.tracker = releaseOnEnd(request.tracker, capturedKey);
            Utils.runOnBackgroundThread(() -> {
                try {
                    if (epoch != GalleryStore.captureEpoch()
                            || !savingEnabledForAccount(account) || !Utils.isNetworkConnected()
                            || (phone ? !StorageUtils.checkStoragePermissions() : !Gallery.enabled())
                            || (!phone && GalleryStore.get().hasCapture(account, id, GalleryTab.INSTANTS, item.kind))) {
                        release(capturedKey);
                        return;
                    }
                    downloader().enqueue(request);
                } catch (Exception | LinkageError e) {
                    release(capturedKey);
                    Logger.printException(() -> "Could not retain an Instant", e);
                }
            });
        } catch (Exception | LinkageError e) {
            if (key != null) release(key);
            Logger.printException(() -> "Could not capture a displayed Instant", e);
        }
    }

    /** Opt-out or an account switch cancels pending handoffs, not already authorized downloads. */
    static boolean savingEnabledForAccount(String account) {
        // AccountSettings swaps the live owner and preferences under this same monitor.
        synchronized (AccountSettings.class) {
            return account != null && !account.isEmpty() && account.equals(Gallery.accountId())
                    && Pref.on(Settings.INSTANTS_DOWNLOAD);
        }
    }

    /** Optional sender details must never discard otherwise valid media or mix two users' identities. */
    static String[] senderMetadata(UserData sender, UserData author) {
        String[] preferred = readSender(sender);
        String[] fallback = readSender(author);
        if (preferred[0] == null) {
            return fallback[0] != null || preferred[1] == null ? fallback : preferred;
        }
        if (preferred[1] == null && preferred[0].equals(fallback[0])) preferred[1] = fallback[1];
        return preferred;
    }

    private static String[] readSender(UserData user) {
        String id = null, name = null;
        if (user != null) {
            try {
                id = user.getUserId();
            } catch (Exception | LinkageError ignored) {
            }
            try {
                name = user.getUsername();
            } catch (Exception | LinkageError ignored) {
            }
        }
        return new String[]{id == null || id.isEmpty() ? null : id, name == null || name.isEmpty() ? null : name};
    }

    static DownloadRequest.Tracker releaseOnEnd(DownloadRequest.Tracker history, String key) {
        return new DownloadRequest.Tracker() {
            @Override
            public void started() {
                if (history != null) history.started();
            }

            @Override
            public void ended(boolean saved, Uri document, Throwable error) {
                try {
                    if (history != null) history.ended(saved, document, error);
                } finally {
                    release(key);
                }
            }

            @Override
            public void alreadyDownloading() {
                try {
                    if (history != null) history.alreadyDownloading();
                } finally {
                    release(key);
                }
            }
        };
    }

    private static synchronized MediaDownloader downloader() {
        if (downloader == null) downloader = new MediaDownloader(Utils.getContext());
        return downloader;
    }
}
