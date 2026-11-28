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

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.shared.Logger;

/**
 * A downloader whose history rows can be cancelled from the history screen or the progress notification.
 * A cancelled transfer fails at its next write, so the downloader deletes its partial file.
 */
public class CancellableDownloader extends MediaDownloader {
    private static final String ACTION_CANCEL = "app.morphe.extension.instagram.CANCEL_DOWNLOAD";
    private static final String EXTRA_ROW = "row";
    private static boolean receiverRegistered;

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
    protected void download(String url, OutputStream output, Notification.Builder builder, int notificationId)
            throws IOException {
        DownloadHistory.Row row = DownloadHistory.Row.current();
        if (row == null || !DownloadHistory.cancellable(row)) {
            super.download(url, output, builder, notificationId);
            return;
        }
        // Fallback sources after a cancel fail here without connecting.
        row.checkCancelled();
        showCancelAction(row, builder, notificationId);
        // shortcut: a read stalled on the network sees the cancel only at its read timeout, disconnect instead once the downloader exposes its connection.
        try {
            super.download(url, new FilterOutputStream(output) {
                @Override
                public void write(int b) throws IOException {
                    row.checkCancelled();
                    out.write(b);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    row.checkCancelled();
                    out.write(b, off, len);
                }
            }, builder, notificationId);
        } finally {
            // The finished notification is built from this builder.
            builder.setActions();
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
