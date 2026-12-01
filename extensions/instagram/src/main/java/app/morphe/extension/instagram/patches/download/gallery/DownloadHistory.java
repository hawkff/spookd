package app.morphe.extension.instagram.patches.download.gallery;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.constants.ExtensionStrings;
import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.StorageUtils;
import app.morphe.extension.instagram.utils.MediaUrls;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * The newest downloads, as many as the history size setting keeps, with their status, one row each in
 * {@code piko_gallery.db}, for every account as the gallery shows them. Store calls do disk I/O on the
 * caller's background thread.
 */
public final class DownloadHistory {
    /** The largest history size the setting offers. */
    static final int MAX_LIMIT = 2000;
    static final String DOWNLOADING = "downloading";
    static final String SAVED = "saved";
    static final String FAILED = "failed";
    static final String CANCELLED = "cancelled";
    private static final String TABLE = "download_history";

    // Failed requests of this process by row, so a retry runs the same request through the download writer again.
    private static final Map<Long, DownloadRequest> retryable = Collections.synchronizedMap(
            new LinkedHashMap<Long, DownloadRequest>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, DownloadRequest> eldest) {
                    return size() > MAX_LIMIT;
                }
            });

    // Rows whose transfer runs on a cancellable downloader now, by id.
    private static final Map<Long, Row> transferring = new ConcurrentHashMap<>();
    // The row each download thread is saving.
    private static final ThreadLocal<Row> current = new ThreadLocal<>();

    // Package-private so tests can stand in a store.
    static volatile DownloadHistory instance;
    // The open history screen, told on the writing thread after every change; null while none is in the foreground.
    private static volatile Runnable listener;

    private final SQLiteDatabase db;
    private final File galleryDir;
    private final LongSupplier clock;
    private final IntSupplier limit;

    /** One download, as the history screen shows it. */
    static final class Entry {
        final long id;
        /** {@link GalleryItem#PHOTO}, {@link GalleryItem#VIDEO} or {@link GalleryItem#AUDIO}. */
        final String kind;
        final String ownerUsername;
        final String fileName;
        final long startedAt;
        final String status;
        /** Whether it was saved into the private gallery, even when the item was deleted since. */
        final boolean inGallery;
        /** The gallery item's file; null when it was not saved there or is gone. */
        final File galleryFile;
        /** The saved download folder file's URI; null when it was not saved there. */
        final String document;
        /** Why it failed; null while it downloads, once saved, or when the app closed mid-download. */
        final String error;

        private Entry(Cursor c, File galleryDir) {
            id = c.getLong(0);
            kind = c.getString(1);
            ownerUsername = c.getString(2);
            fileName = c.getString(3);
            startedAt = c.getLong(4);
            status = c.getString(5);
            inGallery = !c.isNull(6);
            galleryFile = c.isNull(7) ? null : new File(galleryDir, c.getString(7));
            document = c.getString(8);
            error = c.getString(9);
        }
    }

    /** {@code limit} is the number of rows to keep, read at each start. */
    DownloadHistory(SQLiteDatabase db, File galleryDir, LongSupplier clock, IntSupplier limit) {
        this.db = db;
        this.galleryDir = galleryDir;
        this.clock = clock;
        this.limit = limit;
        // The first open in a process: rows still downloading belong to a process that ended mid-download.
        ContentValues values = new ContentValues();
        values.put("status", FAILED);
        db.update(TABLE, values, "status = ?", new String[]{DOWNLOADING});
    }

    static void createTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "kind TEXT,"
                + "owner_username TEXT,"
                + "file_name TEXT,"
                + "started_at INTEGER NOT NULL,"
                + "status TEXT NOT NULL,"
                + "gallery_id INTEGER,"
                + "document TEXT,"
                + "error TEXT"
                + ")");
    }

    /** Version 4: each row's media id and chosen variant, so the same media is found whatever its file name. */
    static void addIdentity(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN media_id TEXT");
        db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN variant TEXT");
    }

    /** The process-wide store; opens the database. Throws when the app context is not set yet. */
    static DownloadHistory get() {
        DownloadHistory store = instance;
        if (store == null) {
            synchronized (DownloadHistory.class) {
                if (instance == null) {
                    Context context = PikoUtils.getContext();
                    // The directory GalleryStore keeps its item files in.
                    instance = new DownloadHistory(GalleryDb.getInstance(context).getWritableDatabase(),
                            new File(context.getNoBackupFilesDir(), "piko_gallery"), System::currentTimeMillis,
                            Pref::downloadHistoryLimit);
                }
                store = instance;
            }
        }
        return store;
    }

    /** Adds a downloading row and drops rows beyond the newest the history size keeps; returns its id. */
    synchronized long start(String kind, String ownerUsername, String fileName) {
        return start(kind, ownerUsername, fileName, null, null);
    }

    /**
     * {@link #start(String, String, String)} of media {@code mediaId}, null when unknown, as the {@code variant}
     * the user chose, null for the automatic one.
     */
    synchronized long start(String kind, String ownerUsername, String fileName, String mediaId, String variant) {
        ContentValues values = new ContentValues();
        values.put("media_id", mediaId);
        values.put("variant", variant);
        values.put("kind", kind);
        values.put("owner_username", ownerUsername);
        values.put("file_name", fileName);
        values.put("started_at", clock.getAsLong());
        values.put("status", DOWNLOADING);
        long id = db.insertOrThrow(TABLE, null, values);
        keepNewest(limit.getAsInt());
        changed();
        return id;
    }

    /** Drops all but the newest {@code count} rows, kept between 1 and {@link #MAX_LIMIT}. */
    synchronized void trim(int count) {
        keepNewest(count);
        changed();
    }

    private void keepNewest(int count) {
        int kept = Math.max(1, Math.min(count, MAX_LIMIT));
        db.delete(TABLE, "id NOT IN (SELECT id FROM " + TABLE + " ORDER BY id DESC LIMIT " + kept + ")", null);
    }

    /** From the history size setting: drops the rows beyond a lowered size at once. Background thread, never throws. */
    public static void applyLimit(int count) {
        try {
            get().trim(count);
        } catch (Exception e) {
            Logger.printException(() -> "Download history: cannot apply the size", e);
        }
    }

    /** Marks a retried row downloading again. */
    synchronized void restart(long id) {
        ContentValues values = new ContentValues();
        values.put("status", DOWNLOADING);
        values.putNull("error");
        update(id, values);
    }

    /** {@code galleryId} or {@code document} is where it was saved; {@code fileName} is the name it got. */
    synchronized void saved(long id, String fileName, Long galleryId, String document) {
        ContentValues values = new ContentValues();
        values.put("status", SAVED);
        values.put("file_name", fileName);
        values.put("gallery_id", galleryId);
        values.put("document", document);
        values.putNull("error");
        update(id, values);
    }

    synchronized void cancelled(long id) {
        ContentValues values = new ContentValues();
        values.put("status", CANCELLED);
        values.putNull("error");
        update(id, values);
    }

    synchronized void failed(long id, String error) {
        ContentValues values = new ContentValues();
        values.put("status", FAILED);
        values.put("error", error);
        update(id, values);
    }

    /** Newest first. */
    synchronized List<Entry> list() {
        return list(null, null);
    }

    /** Newest first, only rows with {@code status} and {@code kind}; null matches any. */
    synchronized List<Entry> list(String status, String kind) {
        String where = "";
        List<String> args = new ArrayList<>();
        if (status != null) {
            where += " AND h.status = ?";
            args.add(status);
        }
        if (kind != null) {
            where += " AND h.kind = ?";
            args.add(kind);
        }
        List<Entry> out = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT h.id, h.kind, h.owner_username, h.file_name, h.started_at,"
                + " h.status, h.gallery_id, g.file, h.document, h.error FROM " + TABLE + " h"
                + " LEFT JOIN gallery_items g ON g.id = h.gallery_id WHERE 1" + where + " ORDER BY h.id DESC",
                args.toArray(new String[0]))) {
            while (c.moveToNext()) out.add(new Entry(c, galleryDir));
        }
        return out;
    }

    synchronized int count() {
        return (int) DatabaseUtils.queryNumEntries(db, TABLE);
    }

    /**
     * The saved copies of media {@code mediaId} as {@code kind} and {@code variant}, newest first: a download folder
     * URI, or null for an item still in the private gallery with that media. A copy a later saved download
     * overwrote, in the same file or gallery item, is left out.
     */
    synchronized List<String> savedCopies(String mediaId, String kind, String variant) {
        List<String> copies = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT h.document, g.id FROM " + TABLE + " h"
                + " LEFT JOIN gallery_items g ON g.id = h.gallery_id AND g.media_id = h.media_id AND g.kind = h.kind"
                + " WHERE h.media_id = ? AND h.kind = ? AND COALESCE(h.variant, '') = ? AND h.status = ?"
                + " AND (g.id IS NOT NULL OR h.document IS NOT NULL)"
                + " AND NOT EXISTS (SELECT 1 FROM " + TABLE + " n WHERE n.id > h.id AND n.status = ?"
                + " AND (n.document = h.document OR n.gallery_id = h.gallery_id))"
                + " ORDER BY h.id DESC",
                new String[]{mediaId, kind, variant == null ? "" : variant, SAVED, SAVED})) {
            while (c.moveToNext()) copies.add(c.isNull(1) ? c.getString(0) : null);
        }
        return copies;
    }

    /** Deletes every row; saved files stay where they are. */
    synchronized void clear() {
        db.delete(TABLE, null, null);
        retryable.clear();
        changed();
    }

    private void update(long id, ContentValues values) {
        db.update(TABLE, values, "id = ?", new String[]{String.valueOf(id)});
        changed();
    }

    /** Sets the one listener told after every change, or removes it with null. */
    static void setListener(Runnable changed) {
        listener = changed;
    }

    /** Removes {@code changed} only if it is still the listener, so a newer screen keeps its own. */
    static void removeListener(Runnable changed) {
        if (listener == changed) listener = null;
    }

    private static void changed() {
        Runnable current = listener;
        if (current != null) current.run();
    }

    /** A short reason to show; a message holding a URL, as a failed HTTP fetch has, is left out. */
    static String reason(Throwable error) {
        String reason = error.getClass().getSimpleName();
        String message = error.getMessage();
        if (message != null && !message.trim().isEmpty() && !message.contains("://")) {
            reason += ": " + message.trim();
        }
        return reason.length() > 160 ? reason.substring(0, 160) : reason;
    }

    /** Where media was saved before: its download folder file, or the private gallery when {@link #document} is null. */
    public static final class Saved {
        public final Uri document;
        public final String mimeType;

        private Saved(Uri document, String mimeType) {
            this.document = document;
            this.mimeType = mimeType;
        }
    }

    /**
     * Background thread: where the media {@code request} saves was saved before, matched by media id, kind and
     * chosen variant through the history's saved rows, newest surviving copy first; null when it was not, it has
     * no history row or media id, or the lookup fails. Never throws.
     */
    public static Saved savedBefore(DownloadRequest request) {
        try {
            if (!(request.tracker instanceof Row)) return null;
            Row row = (Row) request.tracker;
            GalleryItem item = row.item;
            if (item.mediaId == null || item.mediaId.isEmpty() || item.kind == null) return null;
            for (String document : get().savedCopies(item.mediaId, item.kind, row.variant)) {
                if (document == null) return new Saved(null, null);
                Uri uri = Uri.parse(document);
                if (exists(uri)) {
                    return new Saved(uri, GalleryActions.mimeType(request.fileName == null ? "" : request.fileName,
                            item.kind));
                }
            }
            return null;
        } catch (Exception e) {
            Logger.printException(() -> "Download history: cannot look up an earlier download", e);
            return null;
        }
    }

    // Deleted, or the folder grant was revoked: download it again.
    private static boolean exists(Uri document) {
        try (Cursor c = PikoUtils.getContext().getContentResolver().query(document, null, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (Exception gone) {
            return false;
        }
    }

    /** Records {@code request} from its start through its end; {@code item} supplies owner and kind. */
    public static Row track(DownloadRequest request, GalleryItem item) {
        return track(request, item, null);
    }

    /** {@link #track(DownloadRequest, GalleryItem)} of the {@code variant} the user chose; null for the automatic one. */
    public static Row track(DownloadRequest request, GalleryItem item, String variant) {
        Row row = new Row(request, item, variant == null || variant.trim().isEmpty() ? null : variant);
        request.tracker = row;
        return row;
    }

    /** Whether this process still holds the failed request of row {@code id} and its link is still valid at {@code now}. */
    static boolean canRetry(long id, long now) {
        DownloadRequest request = retryable.get(id);
        return request != null && alive(request, now);
    }

    /** Download thread: {@code row}'s transfer can be cancelled from now on; false when it has no row id. */
    static boolean cancellable(Row row, Runnable abort) {
        if (row.id < 0) return false;
        row.abort = abort;
        if (transferring.putIfAbsent(row.id, row) == null) changed();
        return true;
    }

    /** Whether row {@code id} is transferring and was not cancelled yet. */
    static boolean canCancel(long id) {
        Row row = transferring.get(id);
        return row != null && !row.cancelRequested;
    }

    /** Any thread: disconnects row {@code id}'s transfer and stops its request; nothing happens when it is not transferring. */
    static void cancel(long id) {
        Row row = transferring.get(id);
        if (row == null) return;
        row.cancelRequested = true;
        Runnable abort = row.abort;
        // Disconnecting can touch the network, so it never runs on the caller's main thread.
        if (abort != null) Utils.runOnBackgroundThread(abort);
    }

    /** When row {@code id}'s retry link expires, in epoch ms; 0 when it has none or cannot be retried. */
    static long retryExpiresAt(long id) {
        DownloadRequest request = retryable.get(id);
        return request == null ? 0 : MediaUrls.expiresAt(request.url);
    }

    /**
     * Main thread: runs the failed request of row {@code id} through the download writer again;
     * false, dropping it, when its link expired by {@code now}. Nothing runs when it is already running or gone.
     */
    static boolean retry(Context context, long id, long now) {
        DownloadRequest request = retryable.remove(id);
        if (request == null) return true;
        if (!alive(request, now)) return false;
        // Without the folder grant the writer opens the folder picker instead, so the row stays retryable.
        if (request.privateTarget == null && !StorageUtils.checkStoragePermissions()) retryable.put(id, request);
        new CancellableDownloader(context).enqueue(request);
        return true;
    }

    private static boolean alive(DownloadRequest request, long now) {
        long expiresAt = MediaUrls.expiresAt(request.url);
        return expiresAt == 0 || expiresAt > now;
    }

    /** One request's row: one insert when it starts, one update when it ends. Runs on the download thread, never throws. */
    public static final class Row implements DownloadRequest.Tracker {
        private final DownloadRequest request;
        private final GalleryItem item;
        // The variant the user chose, part of the media's identity; null for the automatic one.
        private final String variant;
        private volatile long id = -1;
        private volatile long galleryId = -1;
        private volatile boolean cancelRequested;
        // Disconnects this row's running transfer; set by the downloader running it.
        private volatile Runnable abort;

        private Row(DownloadRequest request, GalleryItem item, String variant) {
            this.request = request;
            this.item = item;
            this.variant = variant;
        }

        /** The row the calling download thread is saving; null when none. */
        static Row current() {
            return current.get();
        }

        long id() {
            return id;
        }

        boolean quiet() {
            return request.quiet;
        }

        boolean cancelRequested() {
            return cancelRequested;
        }

        @Override
        public void started() {
            current.set(this);
            cancelRequested = false;
            try {
                galleryId = -1;
                if (id < 0) {
                    id = get().start(item.kind, item.ownerUsername, request.fileName, item.mediaId, variant);
                } else {
                    retryable.remove(id);
                    get().restart(id);
                }
            } catch (Exception e) {
                Logger.printException(() -> "Download history: cannot record a start", e);
            }
        }

        /** The private gallery saved the download as item {@code galleryId}. */
        public void savedToGallery(long galleryId) {
            this.galleryId = galleryId;
        }

        @Override
        public void ended(boolean saved, Uri document, Throwable error) {
            current.remove();
            transferring.remove(id);
            try {
                // Ended before it started: it failed or was skipped while claiming its file.
                if (id < 0) id = get().start(item.kind, item.ownerUsername, request.fileName, item.mediaId, variant);
                if (saved) {
                    get().saved(id, request.fileName, galleryId < 0 ? null : galleryId,
                            document == null ? null : document.toString());
                } else if (error instanceof CancellableDownloader.Cancelled) {
                    retryable.put(id, request);
                    get().cancelled(id);
                } else {
                    // Retry is published before the change reaches an open screen.
                    if (error != null) retryable.put(id, request);
                    // No error means the conflict policy skipped it: retrying would skip it again.
                    get().failed(id, error == null ? ExtensionStrings.DOWNLOAD_MEDIA_EXISTS : reason(error));
                }
            } catch (Exception e) {
                Logger.printException(() -> "Download history: cannot record an end", e);
            }
        }

        /** The request that owns the file keeps the row; a rejected retry stays retryable. */
        @Override
        public void alreadyDownloading() {
            if (id < 0) return;
            retryable.put(id, request);
            changed();
        }
    }
}
