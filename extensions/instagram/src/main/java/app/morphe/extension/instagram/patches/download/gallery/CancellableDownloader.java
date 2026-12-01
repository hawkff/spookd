package app.morphe.extension.instagram.patches.download.gallery;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Icon;
import android.os.Build;

import java.io.IOException;
import java.io.OutputStream;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.shared.Logger;

/**
 * A downloader whose history rows can be cancelled from the history screen or the progress notification.
 * A cancel disconnects the running transfer and stops the request before it converts or saves its file,
 * so the downloader deletes the partial file and the row reads Cancelled.
 */
public class CancellableDownloader extends MediaDownloader {
    private static final String ACTION_CANCEL = "app.morphe.extension.instagram.CANCEL_DOWNLOAD";
    private static final String EXTRA_ROW = "row";
    private static boolean receiverRegistered;

    private final Object transferLock = new Object();
    // The row whose network transfer runs now, so an abort never reaches the next request's connection.
    private DownloadHistory.Row transferRow;

    /** Why a cancelled request ended. */
    static final class Cancelled extends IOException {
        Cancelled() {
            super(str("spookd_download_history_cancelled"));
        }
    }

    public CancellableDownloader(Context context) {
        super(context);
    }

    @Override
    protected IOException cancelled() {
        DownloadHistory.Row row = DownloadHistory.Row.current();
        return row != null && row.cancelRequested() ? new Cancelled() : null;
    }

    @Override
    protected void download(String url, OutputStream output, Notification.Builder builder, int notificationId)
            throws IOException {
        DownloadHistory.Row row = DownloadHistory.Row.current();
        if (row == null || !DownloadHistory.cancellable(row, () -> abort(row))) {
            super.download(url, output, builder, notificationId);
            return;
        }
        showCancelAction(row, builder, notificationId);
        synchronized (transferLock) {
            transferRow = row;
        }
        try {
            super.download(url, output, builder, notificationId);
        } finally {
            synchronized (transferLock) {
                transferRow = null;
            }
            // The finished notification is built from this builder.
            builder.setActions();
        }
    }

    private void abort(DownloadHistory.Row row) {
        synchronized (transferLock) {
            if (transferRow == row) abortTransfer();
        }
    }

    private static void showCancelAction(DownloadHistory.Row row, Notification.Builder builder, int notificationId) {
        try {
            Context context = PikoUtils.getContext();
            registerReceiver(context);
            Intent intent = new Intent(ACTION_CANCEL).setPackage(context.getPackageName()).putExtra(EXTRA_ROW, row.id());
            PendingIntent cancel = PendingIntent.getBroadcast(context, (int) row.id(), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.setActions(new Notification.Action.Builder((Icon) null, str("spookd_cancel"), cancel).build());
            if (!row.quiet()) context.getSystemService(NotificationManager.class).notify(notificationId, builder.build());
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not add the download cancel action", e);
        }
    }

    private static synchronized void registerReceiver(Context context) {
        if (receiverRegistered) return;
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                try {
                    DownloadHistory.cancel(intent.getLongExtra(EXTRA_ROW, -1));
                } catch (Exception e) {
                    Logger.printException(() -> "Could not cancel the download", e);
                }
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_CANCEL);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
        receiverRegistered = true;
    }
}
