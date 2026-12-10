/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.download.gallery.DownloadHistory;
import app.morphe.extension.instagram.settings.ActivityHook;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** The "Skip if already downloaded" conflict policy: media saved before is found by media id and kind, not by name. */
final class DownloadDuplicates {
    static final String SKIP_DOWNLOADED = "skip_downloaded";

    private DownloadDuplicates() {
    }

    /**
     * What a taken file name does under {@code setting}. Under {@link #SKIP_DOWNLOADED} media with a known id was
     * already checked by id, so a taken name gets a new one; media without one is skipped by name.
     */
    static DownloadRequest.ConflictPolicy namePolicy(String setting, String mediaId) {
        if (SKIP_DOWNLOADED.equals(setting)) {
            return mediaId == null || mediaId.isEmpty()
                    ? DownloadRequest.ConflictPolicy.SKIP : DownloadRequest.ConflictPolicy.RENAME;
        }
        if ("skip".equals(setting)) return DownloadRequest.ConflictPolicy.SKIP;
        if ("overwrite".equals(setting)) return DownloadRequest.ConflictPolicy.OVERWRITE;
        return DownloadRequest.ConflictPolicy.RENAME;
    }

    /**
     * Main thread: hands {@code requests} to {@code enqueue}. Under {@link #SKIP_DOWNLOADED} a background thread
     * first drops the ones saved before or downloading now, then the rest are enqueued on the main thread; a skip
     * of a saved one shows a message with Open, of a downloading one a toast.
     */
    static void enqueue(List<DownloadRequest> requests, Consumer<List<DownloadRequest>> enqueue) {
        if (!SKIP_DOWNLOADED.equals(SharedPref.getStringPref(Settings.DOWNLOAD_CONFLICT_POLICY))) {
            enqueue.accept(requests);
            return;
        }
        Utils.runOnBackgroundThread(() -> {
            List<DownloadRequest> fresh = new ArrayList<>();
            DownloadHistory.Saved firstSkipped = null;
            boolean downloading = false;
            for (DownloadRequest request : requests) {
                // Claimed first: a download that ends meanwhile has recorded its file before it lets go.
                if (!DownloadHistory.claim(request)) {
                    downloading = true;
                    continue;
                }
                DownloadHistory.Saved saved = DownloadHistory.savedBefore(request);
                if (saved == null) {
                    fresh.add(request);
                } else {
                    DownloadHistory.release(request);
                    if (firstSkipped == null) firstSkipped = saved;
                }
            }
            DownloadHistory.Saved skipped = firstSkipped;
            boolean inProgress = downloading;
            Utils.runOnMainThread(() -> {
                try {
                    if (!fresh.isEmpty()) enqueue.accept(fresh);
                } catch (RuntimeException e) {
                    // Never queued, so never ended: let a later tap try again.
                    for (DownloadRequest request : fresh) DownloadHistory.release(request);
                    Logger.printException(() -> "Could not queue the downloads", e);
                    Utils.showToastShort(str("spookd_download_failed_media"));
                }
                if (skipped != null) showSkipped(skipped);
                else if (inProgress) Utils.showToastShort(str("spookd_download_media_in_progress"));
            });
        });
    }

    /** Main thread: a short message with Open over the current screen, or a plain toast when no screen shows. */
    private static void showSkipped(DownloadHistory.Saved saved) {
        String message = str("spookd_download_already_downloaded");
        Activity activity = Utils.getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            Utils.showToastShort(message);
            return;
        }
        try {
            float density = activity.getResources().getDisplayMetrics().density;
            LinearLayout bar = new LinearLayout(activity);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding((int) (16 * density), 0, (int) (4 * density), 0);
            GradientDrawable background = new GradientDrawable();
            background.setColor(0xE6212121);
            background.setCornerRadius(8 * density);
            bar.setBackground(background);
            TextView text = new TextView(activity);
            text.setText(message);
            text.setTextColor(Color.WHITE);
            text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            TextView open = new TextView(activity);
            open.setText(str("spookd_download_open"));
            open.setTextColor(Color.WHITE);
            open.setTypeface(Typeface.DEFAULT_BOLD);
            open.setGravity(Gravity.CENTER);
            open.setMinHeight((int) (48 * density));
            open.setPadding((int) (16 * density), 0, (int) (12 * density), 0);
            bar.addView(text);
            bar.addView(open);
            PopupWindow popup = new PopupWindow(bar, ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            open.setOnClickListener(v -> {
                popup.dismiss();
                try {
                    if (saved.document != null) {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW)
                                .setDataAndType(saved.document, saved.mimeType)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } else {
                        // The gallery screen asks for its lock; a viewer opened here would not.
                        ActivityHook.startPrivateGalleryActivity(activity);
                    }
                } catch (Exception e) {
                    Logger.printException(() -> "Could not open the earlier download", e);
                    Utils.showToastShort(str("spookd_gallery_action_failed"));
                }
            });
            popup.showAtLocation(activity.getWindow().getDecorView(), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                    0, (int) (96 * density));
            Utils.runOnMainThreadDelayed(() -> {
                if (popup.isShowing()) popup.dismiss();
            }, 3500);
        } catch (Exception e) {
            Logger.printException(() -> "Could not show the already downloaded message", e);
            Utils.showToastShort(message);
        }
    }
}
