/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.patches.download;

import android.net.Uri;
import android.system.ErrnoException;
import android.system.Os;
import android.system.StructStat;

import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest.DashIndex;
import app.morphe.extension.instagram.utils.MediaUrls;

public final class InstagramVideoCache {
    private static final class Entry {
        final String key;
        final WeakReference<Object> manager;
        /** Null once the key has named two files, because it cannot tell them apart. */
        final String fileId;

        Entry(String key, Object manager, String fileId) {
            this.key = key;
            this.manager = new WeakReference<>(manager);
            this.fileId = fileId;
        }
    }

    // A URL alone cannot reproduce the key: the player also supplies the track and video identifiers.
    // One file can have several keys, as a song in two posts does, and be complete under only one of them.
    private static final Map<String, Entry> entries = new LinkedHashMap<String, Entry>(512, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, InstagramVideoCache.Entry> eldest) {
            return size() > 512;
        }
    };

    public static synchronized void remember(Object manager, Uri uri, String key) {
        if (manager != null && uri != null && key != null) {
            String fileId = fileId(uri);
            if (fileId == null) return;
            Entry entry = entries.get(key);
            if (entry != null) {
                if (entry.fileId == null) return;
                if (!fileId.equals(entry.fileId)) fileId = null;
                else if (entry.manager.get() == manager) return;
            }
            entries.put(key, new Entry(key, manager, fileId));
        }
    }

    /**
     * Instagram re-signs CDN URLs, but their encoded paths stay stable. Decoding would turn %2F into a path separator.
     * Other URLs can identify the file in the query, as DM media_fallback links do with entity_id.
     */
    private static String fileId(Uri uri) {
        // The player builds its cache key from the remote URI when opening its loopback proxy.
        if ("127.0.0.1".equals(uri.getHost())) {
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                    || uri.getUserInfo() != null) return null;
            if (uri.getQueryParameters("remote-uri").size() != 1) return null;
            String remote = uri.getQueryParameter("remote-uri");
            if (remote == null || remote.isEmpty()) return null;
            uri = Uri.parse(remote);
            if ("127.0.0.1".equals(uri.getHost())) return null;
        }

        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null
                || host.isEmpty() || uri.getUserInfo() != null) return null;
        String path = uri.getEncodedPath();
        // Extensionless CDN endpoints can select different media by query.
        if (MediaUrls.isCdn(host) && path != null
                && (path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".m4a"))) {
            return path;
        }
        return uri.toString();
    }

    public static synchronized void clear() {
        entries.clear();
    }

    private static synchronized boolean isCurrent(Entry entry) {
        return entries.get(entry.key) == entry;
    }

    static InputStream open(String url) {
        return openTrack(url, null);
    }

    static InputStream openTrack(String url, DashIndex index) {
        if (url == null) return null;
        String fileId = fileId(Uri.parse(url));
        if (fileId == null) return null;
        // Copy only matches. The player can update the index while we inspect files on disk.
        List<Entry> matches = new ArrayList<>();
        synchronized (InstagramVideoCache.class) {
            for (Entry entry : entries.values()) {
                if (fileId.equals(entry.fileId)) matches.add(entry);
            }
        }
        for (Entry entry : matches) {
            InputStream copy = openCompleteCopy(entry, index);
            if (copy != null) return copy;
        }
        return null;
    }

    private static InputStream openCompleteCopy(Entry entry, DashIndex index) {
        String key = entry.key;
        Object manager = entry.manager.get();
        if (manager == null) return null;
        try {
            Object cache = manager.getClass().getField("videoCacheField").get(manager);
            if (cache == null) return null;
            Class<?> type = cache.getClass();
            long total = (Long) type.getMethod("videoContentLengthMethod", String.class).invoke(cache, key);
            if (total <= 0 && index == null) return null;

            NavigableSet<?> spans = (NavigableSet<?>) type.getMethod("videoSpansMethod", String.class)
                    .invoke(cache, key);
            List<Part> parts = new ArrayList<>();
            long covered = 0;
            for (Object span : spans) {
                Class<?> spanType = span.getClass();
                long position = spanType.getField("videoSpanPosition").getLong(span);
                long length = spanType.getField("videoSpanLength").getLong(span);
                File file = (File) spanType.getField("videoSpanFile").get(span);
                if (position != covered || length <= 0 || length > Long.MAX_VALUE - covered || file == null
                        || (total > 0 && length > total - covered)) break;
                StructStat stat = Os.stat(file.getPath());
                if (stat.st_size != length) break;
                parts.add(new Part(file, stat));
                covered += length;
            }
            if (total <= 0) {
                try (InputStream prefix = new SpanStream(entry, parts, covered)) {
                    total = DashSegmentIndex.mediaEnd(prefix, covered, index.indexStart, index.indexEnd,
                            index.durationUs, index.audioRepresentation && parts.size() == spans.size());
                }
                if (total <= 0 || total > covered) return null;
            } else if (covered != total || parts.size() != spans.size()) {
                return null;
            }
            if (!isCurrent(entry)) return null;
            return new SpanStream(entry, parts, total);
        } catch (ReflectiveOperationException | ErrnoException | IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static final class Part {
        final File file;
        final StructStat stat;

        Part(File file, StructStat stat) {
            this.file = file;
            this.stat = stat;
        }
    }

    private static final class SpanStream extends InputStream {
        private final Entry entry;
        private final List<Part> parts;
        private int next;
        private FileInputStream current;
        private long remaining;
        private long bytesLeft;
        private boolean closed;

        SpanStream(Entry entry, List<Part> parts, long limit) {
            this.bytesLeft = limit;
            this.entry = entry;
            this.parts = parts;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (closed) throw new IOException("Stream is closed");
            if (length == 0) return 0;
            if (bytesLeft == 0) return -1;
            if (remaining == 0) {
                if (current != null) {
                    current.close();
                    current = null;
                }
                if (!isCurrent(entry)) throw new IOException("Video cache key changed");
                if (next == parts.size()) return -1;
                Part part = parts.get(next++);
                current = new FileInputStream(part.file);
                try {
                    StructStat stat = Os.fstat(current.getFD());
                    if (stat.st_dev != part.stat.st_dev || stat.st_ino != part.stat.st_ino
                            || stat.st_size != part.stat.st_size || stat.st_mtime != part.stat.st_mtime) {
                        throw new IOException("Cache span changed");
                    }
                    remaining = Math.min(bytesLeft, stat.st_size);
                } catch (ErrnoException e) {
                    throw new IOException("Cannot inspect cache span", e);
                }
            }
            int count = current.read(buffer, offset, (int) Math.min(remaining, length));
            if (count < 0) throw new EOFException("Incomplete cache span");
            remaining -= count;
            bytesLeft -= count;
            return count;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public void close() throws IOException {
            closed = true;
            if (current != null) current.close();
        }
    }
}
