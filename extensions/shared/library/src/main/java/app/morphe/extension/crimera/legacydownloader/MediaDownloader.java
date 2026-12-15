/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/


package app.morphe.extension.crimera.legacydownloader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.database.ContentObserver;
import android.database.Cursor;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.io.FilterInputStream;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import app.morphe.extension.crimera.constants.ExtensionStrings;
import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.shared.Utils;

public class MediaDownloader {
    private static final String CHANNEL_ID = "media_download_channel";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final long FOLDER_LOAD_TIMEOUT_MS = 15_000;
    private static final int MAX_LISTED_COMPLETIONS = 5;
    private static final String ACTION_COMPLETION_DISMISSED = "app.morphe.extension.crimera.DOWNLOAD_COMPLETION_DISMISSED";
    private static final int COMPLETION_INTENT_FLAGS = PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE;
    private static final String ACTION_CANCEL = "app.morphe.extension.crimera.DOWNLOAD_CANCEL";
    private static final String EXTRA_CANCEL_TOKEN = "cancel_token";
    private static final AtomicInteger CANCEL_IDS = new AtomicInteger();
    private static final SecureRandom CANCEL_TOKENS = new SecureRandom();
    // Running requests a progress notification's Cancel reaches, by the unguessable token its intent carries.
    private static final Map<Long, DownloadRequest> CANCELLABLE = new ConcurrentHashMap<>();
    private static boolean cancelReceiverRegistered;
    private static MediaDownloader shared;
    // Separate downloader instances must reserve names before another request can choose them.
    private static final Object CREATE_DOCUMENT_LOCK = new Object();
    private static final Set<String> ACTIVE_DESTINATIONS = new HashSet<>();

    private final Context context;
    private final NotificationManager notificationManager;
    // One worker per downloader that ends once idle, so a one-off downloader leaves no thread behind.
    private final ExecutorService executor = idleEndingExecutor();
    private final AtomicInteger notificationIds = new AtomicInteger((int) System.currentTimeMillis());
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    // Main thread only: the completion notification, its tap intent, and the file names it lists, newest first, since the user last opened or dismissed it.
    private int completionNotificationId;
    private Intent completionViewIntent;
    private final Deque<String> completedFileNames = new ArrayDeque<>();
    // The running request's quiet flag; requests on one downloader run one at a time.
    private volatile boolean quiet;

    private static ExecutorService idleEndingExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public static synchronized MediaDownloader shared(Context context) {
        if (shared == null) shared = new MediaDownloader(context);
        return shared;
    }

    public MediaDownloader(Context context) {
        Context resolvedContext = context != null ? context : Utils.getContext();
        if (resolvedContext == null) {
            throw new IllegalStateException("Download context is unavailable");
        }

        Context applicationContext = resolvedContext.getApplicationContext();
        this.context = applicationContext != null ? applicationContext : resolvedContext;
        this.notificationManager = this.context.getSystemService(NotificationManager.class);
        if (notificationManager == null) {
            throw new IllegalStateException("Notification service is unavailable");
        }
        createNotificationChannel();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW);
            notificationManager.createNotificationChannel(channel);
        }
    }

    public void enqueue(DownloadRequest request) {
        enqueueBatch(Collections.singletonList(request));
    }

    /** Saves the requests in order, after every batch enqueued before it. Same names in a batch are numbered apart, around existing folders, before the conflict policy applies, so a rerun meets the same names. */
    public void enqueueBatch(List<DownloadRequest> requests) {
        enqueueBatch(requests, request -> true);
    }

    public void enqueueBatch(List<DownloadRequest> requests, Predicate<DownloadRequest> prepare) {
        List<DownloadRequest> batch = new ArrayList<>(requests);
        if (batch.isEmpty()) return;
        if (batch.stream().anyMatch(request -> request.privateTarget == null)
                && !StorageUtils.checkStoragePermissions()) {
            // Automatic requests must never open a folder picker, even if a grant was revoked while queued.
            if (batch.stream().anyMatch(request -> !request.quiet)) StorageUtils.allowStorageAccess();
            executor.execute(() -> failBatch(batch, new IOException("Download folder access is missing")));
            return;
        }
        executor.execute(() -> {
            Map<String, Set<String>> claimedBySubFolder = new HashMap<>();
            try {
                for (DownloadRequest request : batch) {
                    if (request.privateTarget != null
                            || request.conflictPolicy == DownloadRequest.ConflictPolicy.RENAME) continue;
                    Set<String> claimed = claimedBySubFolder.get(request.subFolder);
                    if (claimed == null) {
                        claimed = directoryNames(request);
                        claimedBySubFolder.put(request.subFolder, claimed);
                    }
                    request.fileName = DownloadFileNames.findAvailable(request.fileName, claimed);
                    claimed.add(request.fileName);
                }
            } catch (Exception | LinkageError e) {
                PikoUtils.logger(e);
                quiet = batch.stream().allMatch(request -> request.quiet);
                showToast(ExtensionStrings.DOWNLOAD_ERROR + e.getMessage());
                failBatch(batch, e);
                return;
            }
            for (DownloadRequest request : batch) {
                runDownloadTask(request, prepare);
            }
        });
    }

    private static void failBatch(List<DownloadRequest> batch, Throwable failure) {
        for (DownloadRequest request : batch) {
            closeCached(request.cachedMedia);
            closeCached(request.cachedAudio);
            if (request.onFinished != null) callback(() -> request.onFinished.accept(false));
            if (request.tracker != null) callback(() -> request.tracker.ended(false, null, failure));
        }
    }

    private Set<String> directoryNames(DownloadRequest request) throws Exception {
        return readChildren(getTargetDirectoryUri(request), (cursor, loading) -> {
            if (loading) return null;
            Set<String> names = new HashSet<>();
            while (cursor.moveToNext()) {
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2))) names.add(cursor.getString(0));
            }
            return names;
        });
    }

    private void runDownloadTask(DownloadRequest request, Predicate<DownloadRequest> prepare) {
        quiet = request.quiet;
        request.startRun();
        int notificationId = notificationIds.incrementAndGet();
        long cancelToken = 0;
        FolderResult result = new FolderResult();
        File staged = null;
        Throwable failure = null;
        try {
            Notification.Builder builder;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder = new Notification.Builder(context, CHANNEL_ID);
            } else {
                builder = new Notification.Builder(context);
            }
            builder.setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle(ExtensionStrings.DOWNLOAD_ONGOING + request.fileName)
                    .setOngoing(true) // Keeps notification un-swipable during download execution.
                    .setProgress(100, 0, false);
            if (!request.quiet) cancelToken = addCancelAction(builder, request);
            if (request.privateTarget != null) {
                if (request.tracker != null) request.tracker.started();
                result.saved = savePrivately(request, prepare, result, builder, notificationId);
                return;
            }

            if (request.publicationGuard == null) {
                saveToFolder(request, prepare, builder, notificationId, result);
            } else {
                request.publicationGuard.publish(() -> {}); // Reject already-cancelled queued work before fetching.
                if (alreadySavedInFolder(request) || !prepareSources(request, prepare, result)) return;
                staged = File.createTempFile("piko-capture-", ".tmp", context.getCacheDir());
                downloadSources(request, Uri.fromFile(staged), builder, notificationId);
                if (staged.length() == 0) throw new IOException("Empty media capture");
                request.commitSave();
                File complete = staged;
                DownloadRequest copy = new DownloadRequest(null, request.subFolder, request.fileName);
                copy.conflictPolicy = request.conflictPolicy;
                copy.quiet = true;
                copy.localFile = () -> new FileInputStream(complete);
                // The public writer is synchronous; no tracker or UI callback runs under the capture lock.
                request.publicationGuard.publish(() -> saveToFolder(copy, unused -> true, builder, notificationId, result));
                request.fileName = copy.fileName;
            }
        } catch (Exception | LinkageError e) {
            boolean cancelled = request.cancelled();
            failure = cancelled ? new DownloadRequest.Cancelled() : e;
            PikoUtils.logger(e);
            try {
                if (!cancelled) showToast(ExtensionStrings.DOWNLOAD_ERROR + e.getMessage());
                notificationManager.cancel(notificationId);
            } catch (Exception notificationException) {
                PikoUtils.logger(notificationException);
            }
        } finally {
            try {
                if (cancelToken != 0) CANCELLABLE.remove(cancelToken);
                closeCached(request.cachedMedia);
                closeCached(request.cachedAudio);
                if (result.cover != null) result.cover.delete();
                if (staged != null) staged.delete();
                DownloadRequest.Tracker tracker = request.tracker;
                if (request.publicationGuard != null && result.started && tracker != null) callback(tracker::started);
                if (request.onFinished != null) callback(() -> request.onFinished.accept(result.saved));
                Throwable error = failure;
                if (tracker != null && result.alreadyDownloading) {
                    callback(tracker::alreadyDownloading);
                } else if (tracker != null) {
                    callback(() -> tracker.ended(result.saved, result.saved ? result.document : null, error));
                }
            } finally {
                // Released after the tracker, so no other request overwrites the file before its record is written.
                if (result.activeDestination != null) {
                    synchronized (CREATE_DOCUMENT_LOCK) {
                        ACTIVE_DESTINATIONS.remove(result.activeDestination);
                    }
                }
            }
        }
    }

    /** Runs a caller's callback; one that throws must not stop the others, the reservation release or the next request. */
    private static void callback(Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException | LinkageError e) {
            PikoUtils.logger(e);
        }
    }

    /** The progress notification's Cancel for {@code request}; returns the token its intent carries, 0 when it has none. */
    private long addCancelAction(Notification.Builder builder, DownloadRequest request) {
        try {
            registerCancelReceiver(context);
            long token = 0;
            while (token == 0 || CANCELLABLE.putIfAbsent(token, request) != null) token = CANCEL_TOKENS.nextLong();
            Intent intent = new Intent(ACTION_CANCEL).setPackage(context.getPackageName())
                    .putExtra(EXTRA_CANCEL_TOKEN, token);
            PendingIntent cancel = PendingIntent.getBroadcast(context, CANCEL_IDS.incrementAndGet(), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder((Icon) null, ExtensionStrings.DOWNLOAD_CANCEL, cancel).build());
            return token;
        } catch (Exception | LinkageError e) {
            PikoUtils.logger(e);
            return 0;
        }
    }

    /** Main thread: cancels the request whose notification carries {@code token}; any other token does nothing. */
    static void cancelFromNotification(long token) {
        DownloadRequest request = token == 0 ? null : CANCELLABLE.get(token);
        if (request != null) request.cancel();
    }

    private static synchronized void registerCancelReceiver(Context context) {
        if (cancelReceiverRegistered) return;
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                cancelFromNotification(intent.getLongExtra(EXTRA_CANCEL_TOKEN, 0));
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_CANCEL);
        // Before Android 13 a receiver cannot be registered as not exported: only senders holding the app's own
        // signature permission may reach it, and the token keeps any other sender from cancelling.
        String permission = context.getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION";
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            context.registerReceiver(receiver, filter, permission, null);
        } else {
            context.registerReceiver(receiver, filter);
        }
        cancelReceiverRegistered = true;
    }

    private static final class FolderResult {
        Uri document;
        boolean saved;
        boolean started;
        boolean alreadyDownloading;
        // The first-frame cover encoded for this request, deleted when it ends.
        File cover;
        // The destination this request reserved; kept until its tracker recorded what it wrote there.
        String activeDestination;
    }

    /** Readies the request's local and ranked sources; false when it should not be saved. */
    private boolean prepareSources(DownloadRequest request, Predicate<DownloadRequest> prepare, FolderResult result)
            throws IOException {
        File cover = encodeFirstFrame(request);
        if (cover == null) return prepare.test(request);
        result.cover = cover;
        request.cachedMedia = new FileInputStream(cover);
        return true;
    }

    /** The public writer, also used to copy an automatic capture's fully staged bytes. */
    private void saveToFolder(DownloadRequest request, Predicate<DownloadRequest> prepare,
                              Notification.Builder builder, int notificationId, FolderResult result) throws Exception {
        boolean replacing = false;
        File replacement = null;
        try {
            if (alreadySavedInFolder(request)) {
                if (!request.quiet) showToast(ExtensionStrings.DOWNLOAD_MEDIA_EXISTS);
                return;
            }
            if (!prepareSources(request, prepare, result)) return;
            synchronized (CREATE_DOCUMENT_LOCK) {
                Uri targetDirectoryUri = getTargetDirectoryUri(request);
                String requestedDestination = targetDirectoryUri.buildUpon().appendPath(request.fileName).build().toString();
                if (request.conflictPolicy != DownloadRequest.ConflictPolicy.RENAME
                        && ACTIVE_DESTINATIONS.contains(requestedDestination)) {
                    if (!request.quiet) showToast(ExtensionStrings.DOWNLOAD_MEDIA_IN_PROGRESS);
                    result.alreadyDownloading = true;
                    return;
                }
                // Only rename can let the provider resolve conflicts missing from a partial listing.
                boolean rename = request.conflictPolicy == DownloadRequest.ConflictPolicy.RENAME;
                FolderListing listing = getChildDocuments(targetDirectoryUri, request.fileName, rename);
                Uri existing = listing.existing;
                if (existing != null && request.conflictPolicy == DownloadRequest.ConflictPolicy.SKIP) {
                    if (!request.quiet) showToast(ExtensionStrings.DOWNLOAD_MEDIA_EXISTS);
                    return;
                }
                replacing = existing != null && request.conflictPolicy == DownloadRequest.ConflictPolicy.OVERWRITE;
                if (replacing) {
                    result.document = existing;
                } else {
                    // The listing may not show documents another downloader has already claimed.
                    if (rename && !ACTIVE_DESTINATIONS.isEmpty()) {
                        String prefix = targetDirectoryUri + "/";
                        for (String active : ACTIVE_DESTINATIONS) {
                            if (active.startsWith(prefix)) listing.names.add(Uri.decode(active.substring(prefix.length())));
                        }
                    }
                    request.fileName = DownloadFileNames.findAvailable(request.fileName, listing.names);
                    result.document = DocumentsContract.createDocument(
                            context.getContentResolver(), targetDirectoryUri,
                            getMimeType(request.fileName), request.fileName
                    );
                    if (result.document == null) throw new IOException("Could not create download file");
                    if (listing.partial) request.fileName = createdFileName(result.document, request.fileName);
                }
                String destination = targetDirectoryUri.buildUpon().appendPath(request.fileName).build().toString();
                if (!ACTIVE_DESTINATIONS.add(destination)) throw new IOException("Download name already in use");
                result.activeDestination = destination;
            }
            result.started = true;
            if (request.tracker != null) request.tracker.started();

            String downloadStartString = ExtensionStrings.DOWNLOAD_ONGOING + request.fileName;
            builder.setContentTitle(downloadStartString);
            if (!request.quiet) notificationManager.notify(notificationId, builder.build());
            if (!request.quiet) showToast(downloadStartString);
            if (replacing) {
                // Finish all network and conversion work before touching the saved file.
                replacement = File.createTempFile("piko-replacement-", ".tmp", context.getCacheDir());
                downloadSources(request, Uri.fromFile(replacement), builder, notificationId);
                request.commitSave();
                replaceDocument(replacement, result.document);
            } else {
                downloadSources(request, result.document, builder, notificationId);
                request.commitSave();
            }
            result.saved = true;
            if (request.quiet) return;

            // Built here and not in the posted task, it queries the provider for the mime type.
            postCompletion(builder, notificationId, request.fileName, buildViewFileIntent(result.document, request.fileName));
        } catch (Exception | LinkageError e) {
            if (!result.saved && !replacing && result.document != null) {
                try {
                    DocumentsContract.deleteDocument(context.getContentResolver(), result.document);
                } catch (Exception ignored) {}
            }
            throw e;
        } finally {
            if (replacement != null) replacement.delete();
        }
    }

    /** Downloads into the request's private target and returns whether it was saved; a part that is not published is deleted. */
    private boolean savePrivately(DownloadRequest request, Predicate<DownloadRequest> prepare, FolderResult result,
                                  Notification.Builder builder, int notificationId) throws Exception {
        DownloadRequest.PrivateTarget target = request.privateTarget;
        if (request.conflictPolicy == DownloadRequest.ConflictPolicy.SKIP && target.exists()) {
            showToast(ExtensionStrings.DOWNLOAD_MEDIA_EXISTS);
            return false;
        }
        if (!prepareSources(request, prepare, result)) return false;
        String downloadStartString = ExtensionStrings.DOWNLOAD_ONGOING + request.fileName;
        builder.setContentTitle(downloadStartString);
        if (!request.quiet) notificationManager.notify(notificationId, builder.build());
        showToast(downloadStartString);
        File part = target.partFile();
        boolean published;
        try {
            downloadSources(request, Uri.fromFile(part), builder, notificationId);
            request.commitSave();
            published = target.publish(part);
        } finally {
            // Published parts were already renamed away.
            part.delete();
        }
        if (!published) {
            notificationManager.cancel(notificationId);
            showToast(ExtensionStrings.DOWNLOAD_MEDIA_EXISTS);
            return false;
        }
        // No tap action: a private file cannot be handed to another app's viewer.
        if (!request.quiet) postCompletion(builder, notificationId, request.fileName, null);
        return true;
    }

    private void postCompletion(Notification.Builder builder, int progressNotificationId, String fileName,
                                Intent viewFileIntent) {
        notificationManager.cancel(progressNotificationId);
        int notificationId = notificationIds.incrementAndGet();
        String downloadCompletedString = ExtensionStrings.DOWNLOAD_COMPLETED + fileName;
        mainHandler.post(() -> {
            builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setActions()
                    .setContentTitle(downloadCompletedString)
                    .setOngoing(false) // This unlocks the swipe lock completely
                    .setProgress(0, 0, false); // Wipes the progress track bar layout away entirely
            try {
                showCompletion(builder, notificationId, fileName, viewFileIntent);
            } catch (Exception e) {
                PikoUtils.logger(e);
            }

            try {
                PikoUtils.toast(downloadCompletedString);
            } catch (Exception ignored) {}
        });
    }

    /**
     * Replaces the previous completion with {@code fileName}'s under the new {@code notificationId}, listing the
     * completions since the user last opened or dismissed it. Android drops updates over its rate limit and new
     * notifications past 50 per app. Main thread only.
     */
    private void showCompletion(Notification.Builder builder, int notificationId, String fileName, Intent viewIntent) {
        if (completionNotificationId != 0) {
            // Tapping sends the one-shot view intent and swiping the delete intent. Android forgets a one-shot intent
            // once sent or once its notification is gone. A delete receiver misses taps, and getActiveNotifications()
            // misses a just-posted notification.
            boolean dismissed = PendingIntent.getBroadcast(context, completionNotificationId,
                    completionDismissedIntent(), COMPLETION_INTENT_FLAGS | PendingIntent.FLAG_NO_CREATE) == null;
            boolean opened = completionViewIntent != null && PendingIntent.getActivity(context,
                    completionNotificationId, completionViewIntent,
                    COMPLETION_INTENT_FLAGS | PendingIntent.FLAG_NO_CREATE) == null;
            if (dismissed || opened) completedFileNames.clear();
            notificationManager.cancel(completionNotificationId);
        }

        completedFileNames.addFirst(fileName);
        if (completedFileNames.size() > MAX_LISTED_COMPLETIONS) completedFileNames.removeLast();
        Notification.InboxStyle style = new Notification.InboxStyle();
        for (String name : completedFileNames) style.addLine(name);
        builder.setContentText(String.join(", ", completedFileNames))
                .setStyle(style)
                .setAutoCancel(true)
                .setContentIntent(viewIntent == null ? null
                        : PendingIntent.getActivity(context, notificationId, viewIntent, COMPLETION_INTENT_FLAGS))
                .setDeleteIntent(PendingIntent.getBroadcast(context, notificationId, completionDismissedIntent(),
                        COMPLETION_INTENT_FLAGS));
        notificationManager.notify(notificationId, builder.build());
        completionNotificationId = notificationId;
        completionViewIntent = viewIntent;
    }

    /** Nothing receives it: sending it only marks the swiped notification's one-shot delete intent as used. */
    private Intent completionDismissedIntent() {
        return new Intent(ACTION_COMPLETION_DISMISSED).setPackage(context.getPackageName());
    }

    private void replaceDocument(File replacement, Uri destination) throws IOException {
        File backup = File.createTempFile("piko-backup-", ".tmp", context.getCacheDir());
        boolean keepBackup = false;
        try {
            try (InputStream input = context.getContentResolver().openInputStream(destination);
                 OutputStream output = new BufferedOutputStream(new FileOutputStream(backup))) {
                if (input == null) throw new IOException("Could not read existing download");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            try {
                copyRawFile(replacement, destination);
            } catch (IOException | RuntimeException failure) {
                // SAF has no atomic replace; restore the original if writing the replacement fails.
                try {
                    copyRawFile(backup, destination);
                } catch (IOException | RuntimeException restoreFailure) {
                    keepBackup = true;
                    failure.addSuppressed(new IOException("Original download backup retained at " + backup, restoreFailure));
                }
                throw failure;
            }
        } finally {
            if (!keepBackup) backup.delete();
        }
    }

    private static void closeCached(InputStream stream) {
        if (stream == null) return;
        try {
            stream.close();
        } catch (IOException e) {
            PikoUtils.logger(e);
        }
    }

    private void downloadSources(DownloadRequest request, Uri outputUri,
                                 Notification.Builder builder, int notificationId) throws Exception {
        if (request.localFile != null) {
            try (InputStream input = request.localFile.call()) {
                copyDownload(input, truncate -> context.getContentResolver().openOutputStream(outputUri),
                        false, false, -1, builder, notificationId);
            }
            return;
        }
        boolean ranked = !request.qualitySources.isEmpty();
        List<DownloadRequest.Source> sources = ranked
                ? withFinalFallback(request, request.sourcesByNetworkCost(), null) : legacySources(request);
        if (sources.isEmpty()) throw new IOException("No available download source");
        Map<String, File> staged = new HashMap<>();
        try {
            for (int i = 0; i < sources.size(); i++) {
                DownloadRequest.Source source = sources.get(i);
                List<DownloadRequest.Source> remaining = sources.subList(i + 1, sources.size());
                try {
                    downloadSource(source, request, outputUri, builder, notificationId, i > 0, staged,
                            ranked ? remaining : Collections.emptyList());
                    return;
                } catch (Exception | LinkageError e) {
                    if (ranked && e instanceof UnavailableSource) {
                        String failedUrl = ((UnavailableSource) e).url;
                        remaining.removeIf(candidate -> candidate.uses(failedUrl));
                    }
                    if (failedStorage(e) || remaining.isEmpty() || request.cancelled()) throw e;
                    staged.entrySet().removeIf(entry -> {
                        if (remaining.stream().anyMatch(candidate -> candidate.uses(entry.getKey()))) return false;
                        deleteCacheFile(entry.getValue());
                        return true;
                    });
                    if (!staged.isEmpty()) {
                        List<DownloadRequest.Source> next = withFinalFallback(request,
                                request.sourcesByNetworkCost(new HashSet<>(remaining), staged.keySet()), remaining);
                        if (next.isEmpty()) throw e;
                        remaining.clear();
                        remaining.addAll(next);
                    }
                    PikoUtils.logger(e);
                }
            }
        } finally {
            for (File file : staged.values()) deleteCacheFile(file);
        }
    }

    /**
     * Ranked renditions, then {@link DownloadRequest#fallbackUrl} as the last try, so an automatic download still
     * saves the complete progressive file when every ranked rendition fails. Null {@code allowed} allows it.
     */
    private static List<DownloadRequest.Source> withFinalFallback(DownloadRequest request,
                                                                  List<DownloadRequest.Source> ranked,
                                                                  List<DownloadRequest.Source> allowed) {
        if (request.fallbackUrl == null || request.fallbackUrl.trim().isEmpty()) return ranked;
        DownloadRequest.Source fallback = new DownloadRequest.Source(request.fallbackUrl, null);
        if ((allowed == null || allowed.contains(fallback)) && !ranked.contains(fallback)) ranked.add(fallback);
        return ranked;
    }

    private static List<DownloadRequest.Source> legacySources(DownloadRequest request) {
        List<DownloadRequest.Source> sources = new ArrayList<>();
        DownloadRequest.Source primary = new DownloadRequest.Source(request.url, request.audioUrl);
        DownloadRequest.Source cached = request.cachedSource;
        boolean cachedAlternative = cached != null && !cached.equals(primary);
        if (cachedAlternative) sources.add(new DownloadRequest.Source(cached.url, cached.audioUrl, true));
        sources.add(primary);
        if (request.cachedMedia == null || cached != null) {
            sources.addAll(request.fallbackSources);
            if (request.fallbackUrl != null) sources.add(new DownloadRequest.Source(request.fallbackUrl, null));
        }
        return sources;
    }

    private static boolean failedStorage(Throwable failure) {
        for (Throwable error = failure; error != null; error = error.getCause()) {
            if (error instanceof OutputFailure || error instanceof SecurityException) return true;
            if (error instanceof ErrnoException) {
                int errno = ((ErrnoException) error).errno;
                if (errno == OsConstants.ENOSPC || errno == OsConstants.EROFS || errno == OsConstants.EIO
                        || errno == OsConstants.EACCES || errno == OsConstants.EFBIG) return true;
            }
        }
        return false;
    }

    private void downloadSource(DownloadRequest.Source source, DownloadRequest request, Uri outputUri,
                                Notification.Builder builder, int notificationId, boolean retry,
                                Map<String, File> staged, List<DownloadRequest.Source> remaining) throws Exception {
        boolean cacheOnly = source.cacheOnly;
        if (source.audioUrl == null && request.metadata == null) {
            // Plain downloads also support providers offering write-only streams, not seekable files.
            DownloadOutput destination = truncate -> truncate
                    ? context.getContentResolver().openOutputStream(outputUri, "wt")
                    : context.getContentResolver().openOutputStream(outputUri);
            File complete = staged.get(source.url);
            if (complete != null) {
                try (InputStream input = new FileInputStream(complete)) {
                    copyDownload(input, destination, retry, false, -1, builder, notificationId);
                }
            } else {
                download(request, source.url, retry ? null : request.cachedMedia, destination, retry,
                        cacheOnly, builder, notificationId);
            }
            return;
        }
        List<File> cacheFiles = new ArrayList<>();
        File media = null;
        try {
            media = downloadToCache(request, source.url, retry ? null : request.cachedMedia, cacheOnly,
                    cacheFiles, staged, remaining, builder, notificationId);
            List<File> inputs = new ArrayList<>();
            inputs.add(media);
            if (source.audioUrl != null) {
                File audio = downloadToCache(request, source.audioUrl, retry ? null : request.cachedAudio, cacheOnly,
                        cacheFiles, staged, remaining, builder, notificationId);
                request.throwIfCancelled();
                inputs.add(request.audioToAacLc ? toAacLc(audio, cacheFiles) : audio);
            }
            request.throwIfCancelled();
            Mp4Remuxer.write(inputs, openOutput(outputUri), request.metadata);
        } catch (Exception | LinkageError e) {
            if (request.cancelled() || failedStorage(e) || source.audioUrl != null || media == null
                    || !Mp4Remuxer.isReadableVideo(media)) throw e;
            // Keep a readable original without metadata when rewriting it failed.
            PikoUtils.logger(e);
            copyRawFile(media, outputUri);
        } finally {
            for (File file : cacheFiles) deleteCacheFile(file);
        }
    }

    private static void deleteCacheFile(File file) {
        if (file.exists() && !file.delete()) PikoUtils.logger(new IOException("Could not delete download cache file"));
    }

    @FunctionalInterface
    private interface DownloadOutput {
        OutputStream open(boolean truncate) throws IOException;
    }

    private static final class OutputFailure extends IOException {
        OutputFailure(IOException cause) {
            super(cause.getMessage(), cause);
        }
    }

    private static final class UnavailableSource extends IOException {
        final String url;

        UnavailableSource(String url, int status) {
            super("Download failed (HTTP " + status + ")");
            this.url = url;
        }
    }

    /** A cache eviction can restart from byte zero. A failed destination must not cause a network retry. */
    private boolean copyDownload(InputStream input, DownloadOutput destination, boolean truncate, boolean fromCache,
                                 int length, Notification.Builder builder, int notificationId) throws IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        long lastUpdateTime = 0;
        IOException inputFailure;
        try {
            OutputStream stream = destination.open(truncate);
            if (stream == null) throw new IOException("Could not open download file");
            try (OutputStream output = new BufferedOutputStream(stream)) {
                while (true) {
                    int count;
                    try {
                        count = input.read(buffer);
                    } catch (IOException e) {
                        inputFailure = e;
                        break;
                    }
                    if (count == -1) return true;
                    total += count;
                    output.write(buffer, 0, count);

                    if (length > 0) {
                        int percent = (int) Math.min(99, total * 100 / length);
                        long currentTime = System.currentTimeMillis();
                        if (currentTime - lastUpdateTime > 200) {
                            builder.setProgress(100, percent, false);
                            if (!quiet) notificationManager.notify(notificationId, builder.build());
                            lastUpdateTime = currentTime;
                        }
                    }
                }
            }
        } catch (IOException e) {
            throw new OutputFailure(e);
        }
        if (!fromCache) throw inputFailure;
        return false;
    }

    /**
     * The request's first-frame cover as a cache JPEG the caller deletes, or null to save {@code url} instead.
     * Throws only when the request was cancelled.
     */
    private File encodeFirstFrame(DownloadRequest request) throws DownloadRequest.Cancelled {
        if (request.firstFrameVideo == null) return null;
        File video = null;
        File picture = null;
        Bitmap frame = null;
        boolean encoded = false;
        try {
            try (InputStream cached = request.firstFrameVideo.call()) {
                if (cached == null) return null;
                video = File.createTempFile("piko-cover-", ".mp4", context.getCacheDir());
                Files.copy(cached, video.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            request.throwIfCancelled();
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(video.getAbsolutePath());
                frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST);
            } finally {
                retriever.release();
            }
            if (frame == null || (long) frame.getWidth() * frame.getHeight() <= request.firstFrameMinPixels) {
                return null;
            }
            request.throwIfCancelled();
            picture = File.createTempFile("piko-cover-", ".jpg", context.getCacheDir());
            try (OutputStream jpeg = new FileOutputStream(picture)) {
                encoded = frame.compress(Bitmap.CompressFormat.JPEG, 95, jpeg);
            }
            return encoded ? picture : null;
        } catch (Exception | LinkageError | OutOfMemoryError e) {
            // A disconnected cover fetch is a cancel, not a reason to fall back to the plain cover.
            request.throwIfCancelled();
            PikoUtils.logger(e);
            return null;
        } finally {
            if (frame != null) frame.recycle();
            if (video != null) video.delete();
            if (!encoded && picture != null) picture.delete();
        }
    }

    private void download(DownloadRequest request, String url, InputStream prepared, DownloadOutput output,
                          boolean truncate, boolean cacheOnly, Notification.Builder builder, int notificationId) throws IOException {
        InputStream cached = prepared;
        if (cached == null && request.localSource != null) {
            try {
                cached = request.localSource.open(url);
            } catch (IOException ignored) {
                // The item can disappear before its cache entry is opened.
            }
        }
        if (cached != null) {
            try {
                if (copyDownload(cached, output, truncate, true, -1, builder, notificationId)) return;
            } finally {
                // The request owns prepared streams and closes them after all file operations.
                if (prepared == null) closeCached(cached);
            }
            if (request.localSource == null) throw new IOException("Could not read local media");
            truncate = true;
        }
        if (cacheOnly) throw new IOException("Could not read local media");
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            request.readingFrom(conn);
            if (request.userAgent != null) {
                String userAgent = request.userAgent.apply(context);
                if (userAgent != null) conn.setRequestProperty("User-Agent", userAgent);
            }
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.connect();
            request.throwIfCancelled();
            if (!request.qualitySources.isEmpty()) {
                int status = conn.getResponseCode();
                if (status == 403 || status == 404 || status == 410) throw new UnavailableSource(url, status);
            }
            try (CountingInputStream input = new CountingInputStream(new BufferedInputStream(conn.getInputStream()))) {
                copyDownload(input, output, truncate, false, conn.getContentLength(), builder, notificationId);
                long expected = conn.getContentLengthLong();
                if (input.count == 0 || (expected >= 0 && input.count != expected)) {
                    throw new IOException("Incomplete media download");
                }
            }
        } finally {
            request.readingFrom(null);
            conn.disconnect();
        }
    }

    private File downloadToCache(DownloadRequest request, String url, InputStream prepared, boolean cacheOnly,
                                 List<File> cacheFiles, Map<String, File> staged, List<DownloadRequest.Source> remaining,
                                 Notification.Builder builder, int notificationId)
            throws IOException {
        File complete = staged.get(url);
        if (complete != null) return complete;
        File cacheFile;
        try {
            cacheFile = File.createTempFile("piko-download-", ".mp4", context.getCacheDir());
        } catch (IOException e) {
            throw new OutputFailure(e);
        }
        cacheFiles.add(cacheFile);
        download(request, url, prepared, truncate -> new FileOutputStream(cacheFile), false, cacheOnly, builder, notificationId);
        if (remaining.stream().anyMatch(source -> source.uses(url))) {
            staged.put(url, cacheFile);
            cacheFiles.remove(cacheFile);
        }
        return cacheFile;
    }

    /**
     * {@code audio} re-encoded as AAC-LC in a new cache file, or {@code audio} itself when it has
     * no xHE-AAC track or the conversion fails: the video then keeps its sound as served.
     */
    private File toAacLc(File audio, List<File> cacheFiles) {
        try {
            File converted = File.createTempFile("piko-download-", ".m4a", context.getCacheDir());
            cacheFiles.add(converted);
            return AacLcTranscoder.transcodeXheAac(audio, converted) ? converted : audio;
        } catch (Exception | LinkageError e) {
            PikoUtils.logger(e);
            return audio;
        }
    }

    /** Opens the download document for writing from its start, whatever an earlier attempt left in it. */
    private FileOutputStream openOutput(Uri outputUri) throws IOException {
        try {
            ParcelFileDescriptor descriptor = context.getContentResolver().openFileDescriptor(outputUri, "rwt");
            if (descriptor == null) throw new IOException("Could not open download file");
            return new ParcelFileDescriptor.AutoCloseOutputStream(descriptor);
        } catch (IOException e) {
            throw new OutputFailure(e);
        }
    }

    private void copyRawFile(File inputFile, Uri outputUri) throws IOException {
        try (InputStream input = new BufferedInputStream(new FileInputStream(inputFile))) {
            copyDownload(input, truncate -> openOutput(outputUri), true, false, -1, null, 0);
        }
    }

    // Opens the downloaded file in whichever app handles its mime type.
    private Intent buildViewFileIntent(Uri documentUri, String fileName) {
        try {
            String providerMimeType = context.getContentResolver().getType(documentUri);
            String mimeType = providerMimeType != null ? providerMimeType : getMimeType(fileName);
            return new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(documentUri, mimeType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        } catch (Exception e) {
            // A notification without a tap action is better than crashing the app.
            PikoUtils.logger(e);
            return null;
        }
    }

    protected void showToast(String msg) {
        if (quiet) return;
        mainHandler.post(() -> PikoUtils.toast(msg));
    }

    /** Counts the bytes read, to tell a cut-off transfer from a complete one. */
    private static final class CountingInputStream extends FilterInputStream {
        long count;

        CountingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) count++;
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) count += read;
            return read;
        }
    }

    /** A read-only SKIP preflight; publication still rechecks the destination under its reservation lock. */
    private boolean alreadySavedInFolder(DownloadRequest request) throws Exception {
        if (request.conflictPolicy != DownloadRequest.ConflictPolicy.SKIP) return false;
        synchronized (CREATE_DOCUMENT_LOCK) {
            Uri directory = getTargetDirectoryUri(request, false);
            return directory != null && findChild(directory, request.fileName, false) != null;
        }
    }

    private Uri getTargetDirectoryUri(DownloadRequest request) throws Exception {
        return getTargetDirectoryUri(request, true);
    }

    private Uri getTargetDirectoryUri(DownloadRequest request, boolean createDirectories) throws Exception {
        Uri treeUri = StorageUtils.getDownloadTreeUri();
        if (treeUri == null) {
            throw new IOException("Download folder access is missing");
        }

        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
        );

        if (request.subFolder == null || request.subFolder.isBlank()) {
            return parentUri;
        }

        for (String folderName : request.subFolder.split("/")) {
            if (!folderName.isBlank()) {
                parentUri = createDirectories ? getOrCreateDirectory(parentUri, folderName)
                        : findChild(parentUri, folderName, true);
                if (parentUri == null) return null;
            }
        }

        return parentUri;
    }

    private Uri getOrCreateDirectory(Uri parentUri, String folderName) throws Exception {
        Uri existingDirectoryUri = findChild(parentUri, folderName, true);
        if (existingDirectoryUri != null) {
            return existingDirectoryUri;
        }

        Uri directoryUri = DocumentsContract.createDocument(
                context.getContentResolver(),
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                folderName
        );
        if (directoryUri == null) {
            throw new IOException("Could not create folder " + folderName);
        }

        return directoryUri;
    }

    /** A null result while loading means that the missing rows could still change the decision. */
    private <T> T readChildren(Uri parentUri, BiFunction<Cursor, Boolean, T> read) throws IOException {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                parentUri, DocumentsContract.getDocumentId(parentUri)
        );
        String[] projection = {
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        long deadline = SystemClock.uptimeMillis() + FOLDER_LOAD_TIMEOUT_MS;
        Cursor cursor = null;
        try {
            while (true) {
                // Some providers stop loading when their last cursor closes.
                Cursor previous = cursor;
                cursor = context.getContentResolver().query(childrenUri, projection, null, null, null);
                if (previous != null) previous.close();
                if (cursor == null) throw new IOException("Could not read download folder");
                Bundle extras = cursor.getExtras();
                String error = extras == null ? null : extras.getString(DocumentsContract.EXTRA_ERROR);
                if (error != null) throw new IOException(error);
                boolean loading = extras != null && extras.getBoolean(DocumentsContract.EXTRA_LOADING);
                T result = read.apply(cursor, loading);
                if (!loading || result != null) return result;

                long remaining = deadline - SystemClock.uptimeMillis();
                if (remaining <= 0) throw new IOException("Download folder is still loading");
                waitForFolderChange(cursor, remaining);
            }
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static void waitForFolderChange(Cursor cursor, long remaining) throws IOException {
        CountDownLatch changed = new CountDownLatch(1);
        ContentObserver observer = new ContentObserver(null) {
            @Override
            public void onChange(boolean selfChange) {
                changed.countDown();
            }
        };
        cursor.registerContentObserver(observer);
        try {
            // Recheck even if the provider finished before the observer was registered.
            changed.await(Math.min(remaining, 1000), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            cursor.unregisterContentObserver(observer);
        }
    }

    private static final class FolderListing {
        final Set<String> names = new HashSet<>();
        Uri existing;
        final boolean partial;

        FolderListing(boolean partial) {
            this.partial = partial;
        }
    }

    private FolderListing getChildDocuments(Uri parentUri, String fileName, boolean rename) throws IOException {
        return readChildren(parentUri, (cursor, loading) -> {
            if (loading && !rename) return null;
            FolderListing listing = new FolderListing(loading);
            while (cursor.moveToNext()) {
                // Directories reserve names too, but must never be treated as downloaded media.
                String name = cursor.getString(0);
                listing.names.add(name);
                if (!rename && fileName.equals(name) && !DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2))) {
                    listing.existing = DocumentsContract.buildDocumentUriUsingTree(parentUri, cursor.getString(1));
                    break;
                }
            }
            return listing;
        });
    }

    private String createdFileName(Uri document, String requested) {
        String[] projection = {DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        try (Cursor cursor = context.getContentResolver().query(document, projection, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isBlank()) return name;
            }
        } catch (RuntimeException ignored) {
            // The provider may permit a new file before its metadata can be queried.
        }
        return requested;
    }

    private Uri findChild(Uri parentUri, String displayName, boolean directory) throws IOException {
        return readChildren(parentUri, (cursor, loading) -> {
            while (cursor.moveToNext()) {
                if (displayName.equals(cursor.getString(0))
                        && directory == DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2))) {
                    return DocumentsContract.buildDocumentUriUsingTree(parentUri, cursor.getString(1));
                }
            }
            return null;
        });
    }

    private String getMimeType(String fileName) {
        String mimeType = URLConnection.guessContentTypeFromName(fileName);
        return mimeType == null ? "application/octet-stream" : mimeType;
    }
}
