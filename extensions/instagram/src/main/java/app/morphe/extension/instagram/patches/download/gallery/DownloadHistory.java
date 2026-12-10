package app.morphe.extension.instagram.patches.download.gallery;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.constants.ExtensionStrings;
import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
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

    // Requests whose rows show Cancel while they download, by row; automatic saves are never listed.
    private static final Map<Long, DownloadRequest> transferring = new ConcurrentHashMap<>();

    // Media identities of requests from their duplicate check through their end, so a second tap is skipped.
    private static final Set<String> inFlight = ConcurrentHashMap.newKeySet();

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

    /**
     * Version 5: the media each row saved, its chosen variant, the saved file's size and modification time and the
     * gallery item file it published, so the same media is found whatever its file name, and only while its file
     * still holds it. Columns an earlier test build already added are kept.
     */
    static void addIdentity(SQLiteDatabase db) {
        List<String> columns = new ArrayList<>();
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + TABLE + ")", null)) {
            while (c.moveToNext()) columns.add(c.getString(1));
        }
        String[][] added = {{"media_id", "TEXT"}, {"variant", "TEXT"}, {"size_bytes", "INTEGER"},
                {"modified_at", "INTEGER"}, {"gallery_file", "TEXT"}};
        for (String[] column : added) {
            if (!columns.contains(column[0])) {
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + column[0] + " " + column[1]);
            }
        }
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

    /** {@link #start(String, String, String)} of media {@code mediaId} as the {@code variant} the user chose; null when unknown or automatic. */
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
        saved(id, fileName, galleryId, null, document, null);
    }

    /**
     * {@link #saved(long, String, Long, String)} with the gallery item file it published, and the saved folder
     * file's {@code state}; each null when unknown. Older rows whose folder file this one replaced no longer hold
     * their media.
     */
    synchronized void saved(long id, String fileName, Long galleryId, String galleryFile, String document, Copy state) {
        // A gallery item needs no such step: a row counts only while the item still has the file it published.
        if (document != null) replaced(id, "document = ?", document);
        ContentValues values = new ContentValues();
        values.put("status", SAVED);
        values.put("file_name", fileName);
        values.put("gallery_id", galleryId);
        values.put("gallery_file", galleryFile);
        values.put("document", document);
        values.put("size_bytes", state == null ? null : state.size);
        values.put("modified_at", state == null ? null : state.modifiedAt);
        values.putNull("error");
        update(id, values);
    }

    /** Rows other than {@code id} saved where {@code where} matches {@code value} no longer hold their media. */
    private void replaced(long id, String where, String value) {
        ContentValues values = new ContentValues();
        values.putNull("media_id");
        db.update(TABLE, values, "id != ? AND " + where, new String[]{String.valueOf(id), value});
    }

    /** A download without a row saved over {@code document}: the rows saved there no longer hold their media. */
    synchronized void overwritten(String document) {
        replaced(-1, "document = ?", document);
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

    /** A saved copy of some media: a download folder file as it was saved, or a gallery item's file. */
    static final class Copy {
        /** The download folder file; null for a gallery item. */
        final String document;
        /** The size and modification time saved, each null when unknown. */
        final Long size;
        final Long modifiedAt;
        /** The gallery item's file, null for a download folder file. */
        final File galleryFile;

        Copy(String document, Long size, Long modifiedAt, File galleryFile) {
            this.document = document;
            this.size = size;
            this.modifiedAt = modifiedAt;
            this.galleryFile = galleryFile;
        }

        /**
         * Whether {@code now}, this folder file read again, has the size and modification time it was saved with;
         * false when either is unknown on either side, so a file that cannot be proven unchanged is downloaded again.
         */
        boolean unchanged(Copy now) {
            return now != null && size != null && modifiedAt != null
                    && size.equals(now.size) && modifiedAt.equals(now.modifiedAt);
        }
    }

    /**
     * The saved copies of media {@code mediaId} as {@code kind} and {@code variant}, newest first. A gallery item
     * counts only while it still holds the very file the row published.
     */
    synchronized List<Copy> savedCopies(String mediaId, String kind, String variant) {
        List<Copy> copies = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT h.document, h.size_bytes, h.modified_at, g.file FROM " + TABLE + " h"
                + " LEFT JOIN gallery_items g ON g.id = h.gallery_id AND g.file = h.gallery_file"
                + " WHERE h.media_id = ? AND h.kind = ? AND COALESCE(h.variant, '') = ? AND h.status = ?"
                + " AND (g.file IS NOT NULL OR (h.gallery_id IS NULL AND h.document IS NOT NULL))"
                + " ORDER BY h.id DESC", new String[]{mediaId, kind, variant == null ? "" : variant, SAVED})) {
            while (c.moveToNext()) {
                copies.add(c.isNull(3) ? new Copy(c.getString(0), c.isNull(1) ? null : c.getLong(1),
                        c.isNull(2) ? null : c.getLong(2), null)
                        : new Copy(null, null, null, new File(galleryDir, c.getString(3))));
            }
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

    /** Where media was saved before: a download folder file, or the private gallery when {@link #document} is null. */
    public static final class Saved {
        public final Uri document;
        public final String mimeType;

        Saved(Uri document, String mimeType) {
            this.document = document;
            this.mimeType = mimeType;
        }
    }

    /**
     * Background thread: the newest surviving copy of the media {@code request} saves, matched by media id, kind
     * and chosen variant; null when there is none, the request has no history row or media id, or the lookup
     * fails. A copy whose file is gone, or changed size or modification time since, does not count. Never throws.
     */
    public static Saved savedBefore(DownloadRequest request) {
        try {
            if (!(request.tracker instanceof Row)) return null;
            Row row = (Row) request.tracker;
            GalleryItem item = row.item;
            if (item.mediaId == null || item.mediaId.isEmpty() || item.kind == null) return null;
            String mimeType = GalleryActions.mimeType(request.fileName == null ? "" : request.fileName, item.kind);
            for (Copy copy : get().savedCopies(item.mediaId, item.kind, row.variant)) {
                if (copy.galleryFile != null) {
                    if (copy.galleryFile.isFile()) return new Saved(null, null);
                    continue;
                }
                Uri document = Uri.parse(copy.document);
                if (copy.unchanged(documentState(document))) return new Saved(document, mimeType);
            }
            return null;
        } catch (Exception e) {
            Logger.printException(() -> "Download history: cannot look up an earlier download", e);
            return null;
        }
    }

    /** The download folder file's size and modification time; null when it is gone, unreadable or the grant was revoked. */
    private static Copy documentState(Uri document) {
        try (Cursor c = PikoUtils.getContext().getContentResolver().query(document, new String[]{
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return null;
            int size = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
            int modified = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            // Providers that do not track the time report 0; such a file cannot be proven unchanged.
            long modifiedAt = modified < 0 || c.isNull(modified) ? 0 : c.getLong(modified);
            return new Copy(document.toString(), size < 0 || c.isNull(size) ? null : c.getLong(size),
                    modifiedAt > 0 ? modifiedAt : null, null);
        } catch (Exception gone) {
            return null;
        }
    }

    /** For a download without a row, as a gallery export is: a folder file it saves over no longer holds the media rows recorded there. */
    public static DownloadRequest.Tracker untracked() {
        return new DownloadRequest.Tracker() {
            @Override
            public void started() {
            }

            @Override
            public void ended(boolean saved, Uri document, Throwable error) {
                if (!saved || document == null) return;
                try {
                    get().overwritten(document.toString());
                } catch (Exception e) {
                    Logger.printException(() -> "Download history: cannot record an overwrite", e);
                }
            }

            @Override
            public void alreadyDownloading() {
            }
        };
    }

    /**
     * Claims the media {@code request} saves until it ends, for "Skip if already downloaded" and history retries;
     * false when another request of the same media, kind and variant holds it. Media without a row or id is never held.
     */
    public static boolean claim(DownloadRequest request) {
        if (!(request.tracker instanceof Row)) return true;
        Row row = (Row) request.tracker;
        if (row.identity == null) return true;
        if (!inFlight.add(row.identity)) return false;
        row.claimed = true;
        return true;
    }

    /** Releases {@link #claim} of a request that will not be downloaded. */
    public static void release(DownloadRequest request) {
        if (request.tracker instanceof Row) ((Row) request.tracker).release();
    }

    /** Records {@code request} from its start through its end; {@code item} supplies owner and kind. */
    public static Row track(DownloadRequest request, GalleryItem item) {
        return track(request, item, null);
    }

    /** {@link #track(DownloadRequest, GalleryItem)} of the {@code variant} the user chose; null or blank for the automatic one. */
    public static Row track(DownloadRequest request, GalleryItem item, String variant) {
        Row row = new Row(request, item, variant == null || variant.trim().isEmpty() ? null : variant);
        request.tracker = row;
        return row;
    }

    /** Whether row {@code id} is downloading and a cancel would still stop it before it saves. */
    static boolean canCancel(long id) {
        DownloadRequest request = transferring.get(id);
        return request != null && request.canCancel();
    }

    /** Any thread: stops row {@code id}'s download before it saves; nothing happens once it is saving or not running. */
    static void cancel(long id) {
        DownloadRequest request = transferring.get(id);
        if (request != null) request.cancel();
    }

    /** Whether this process still holds the failed request of row {@code id} and its link is still valid at {@code now}. */
    static boolean canRetry(long id, long now) {
        DownloadRequest request = retryable.get(id);
        return request != null && alive(request, now);
    }

    /** When row {@code id}'s retry link expires, in epoch ms; 0 when it has none or cannot be retried. */
    static long retryExpiresAt(long id) {
        DownloadRequest request = retryable.get(id);
        return request == null ? 0 : MediaUrls.expiresAt(request.url);
    }

    /**
     * Main thread: runs the failed request of row {@code id} through the download writer again;
     * false, dropping it, when its link expired by {@code now}. Nothing runs when it is already running or gone,
     * or while another request saves the same media: the row then stays retryable.
     */
    static boolean retry(Context context, long id, long now) {
        DownloadRequest request = retryable.remove(id);
        if (request == null) return true;
        if (!alive(request, now)) return false;
        // Held until the retry ends, so a tap on the same media meanwhile is skipped instead of saved twice.
        if (!claim(request)) {
            retryable.put(id, request);
            Utils.showToastShort(ExtensionStrings.DOWNLOAD_MEDIA_IN_PROGRESS);
            return true;
        }
        // Explicit quiet retries need folder recovery too; automatic saves must never open the picker.
        if (request.privateTarget == null && !StorageUtils.checkStoragePermissions()) {
            retryable.put(id, request);
            if (request.quiet) StorageUtils.allowStorageAccess();
        }
        new MediaDownloader(context).enqueue(request);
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
        // Media id, kind and variant; null without a media id.
        private final String identity;
        private volatile long id = -1;
        private volatile long galleryId = -1;
        private volatile String galleryFile;
        private volatile boolean claimed;

        private Row(DownloadRequest request, GalleryItem item, String variant) {
            this.request = request;
            this.item = item;
            this.variant = variant;
            identity = item.mediaId == null || item.mediaId.isEmpty() || item.kind == null ? null
                    : item.mediaId + "\n" + item.kind + "\n" + (variant == null ? "" : variant);
        }

        private void release() {
            if (!claimed) return;
            claimed = false;
            inFlight.remove(identity);
        }

        @Override
        public void started() {
            try {
                galleryId = -1;
                galleryFile = null;
                if (id < 0) {
                    id = get().start(item.kind, item.ownerUsername, request.fileName, item.mediaId, variant);
                } else {
                    retryable.remove(id);
                    get().restart(id);
                }
                // Automatic saves run without a notification and offer no Cancel.
                if (!request.quiet) {
                    transferring.put(id, request);
                    changed();
                }
            } catch (Exception e) {
                Logger.printException(() -> "Download history: cannot record a start", e);
            }
        }

        /** The private gallery saved the download as item {@code galleryId} with item file {@code file}. */
        public void savedToGallery(String file, long galleryId) {
            this.galleryFile = file;
            this.galleryId = galleryId;
        }

        @Override
        public void ended(boolean saved, Uri document, Throwable error) {
            transferring.remove(id);
            try {
                // Ended before it started: it failed or was skipped while claiming its file.
                if (id < 0) id = get().start(item.kind, item.ownerUsername, request.fileName, item.mediaId, variant);
                if (saved) {
                    get().saved(id, request.fileName, galleryId < 0 ? null : galleryId, galleryFile,
                            document == null ? null : document.toString(),
                            document == null ? null : documentState(document));
                } else if (error instanceof DownloadRequest.Cancelled) {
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
            } finally {
                // After the record, so a claim that follows finds this download saved.
                release();
            }
        }

        /** The request that owns the file keeps the row; a rejected retry stays retryable. */
        @Override
        public void alreadyDownloading() {
            release();
            if (id < 0) return;
            retryable.put(id, request);
            changed();
        }
    }
}
