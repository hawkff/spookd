/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/


package app.morphe.extension.crimera.legacydownloader;

import android.net.Uri;

import java.io.File;
import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

import app.morphe.extension.shared.Utils;

/** One file to download; the optional fields are set after construction. */
public class DownloadRequest {
    /** Inclusive byte range of the representation's index and duration of its whole static presentation. */
    public static final class DashIndex {
        public final long indexStart;
        public final long indexEnd;
        public final long durationUs;
        public final boolean audioRepresentation;

        public DashIndex(long indexStart, long indexEnd, long durationUs) {
            this(indexStart, indexEnd, durationUs, false);
        }

        public DashIndex(long indexStart, long indexEnd, long durationUs, boolean audioRepresentation) {
            this.indexStart = indexStart;
            this.indexEnd = indexEnd;
            this.durationUs = durationUs;
            this.audioRepresentation = audioRepresentation;
        }
    }

    public Supplier<Map<String, DashIndex>> readDashIndexes;
    private Map<String, DashIndex> dashIndexes = Collections.emptyMap();

    public synchronized DashIndex dashIndex(String url) {
        if (readDashIndexes != null) {
            dashIndexes = readDashIndexes.get();
            readDashIndexes = null;
        }
        return dashIndexes.get(url);
    }

    /** One rendition, including the audio it needs; a null audio URL means a complete file. */
    public static final class Source {
        public final String url;
        public final String audioUrl;
        public final boolean cacheOnly;

        public Source(String url, String audioUrl) {
            this(url, audioUrl, false);
        }

        public Source(String url, String audioUrl, boolean cacheOnly) {
            this.url = url;
            this.audioUrl = audioUrl;
            this.cacheOnly = cacheOnly;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Source)) return false;
            Source source = (Source) other;
            return Objects.equals(url, source.url) && Objects.equals(audioUrl, source.audioUrl);
        }

        @Override
        public int hashCode() {
            return Objects.hash(url, audioUrl);
        }

        boolean uses(String address) {
            return address.equals(url) || address.equals(audioUrl);
        }
    }

    @FunctionalInterface
    public interface LocalSource {
        InputStream open(String url) throws IOException;
    }

    /** Checks each source URL for a complete local copy before downloading it. */
    public LocalSource localSource;
    /** Same-content candidates in preferred quality order. Only eligible formats may use the network. */
    public final List<Source> qualitySources = new ArrayList<>();
    private final Map<Source, Integer> qualityRanks = new HashMap<>();
    public Runnable prepareQualitySources;

    public void addQualitySource(Source source, int rank) {
        qualitySources.add(source);
        // The same track pair can also occur as the original URL or a cache-only alias.
        qualityRanks.merge(source, rank, Math::min);
    }

    public List<Source> sourcesByNetworkCost() {
        return sourcesByNetworkCost(null, Collections.emptySet());
    }

    List<Source> sourcesByNetworkCost(Set<Source> remaining, Set<String> stagedTracks) {
        Map<Source, Source> candidates = new LinkedHashMap<>();
        for (Source source : qualitySources) {
            if (source.url == null || source.url.isEmpty()) continue;
            if (remaining != null && !remaining.contains(source)) continue;
            // A cache-only alias must not disable an explicitly permitted source.
            if (!source.cacheOnly || !candidates.containsKey(source)) candidates.put(source, source);
        }
        if (candidates.size() == 1 && !candidates.values().iterator().next().cacheOnly) {
            return new ArrayList<>(candidates.values());
        }
        Map<String, Integer> trackCosts = new HashMap<>();
        for (String url : stagedTracks) trackCosts.put(url, 0);
        Map<Source, Integer> costs = new HashMap<>();
        List<Source> eligible = new ArrayList<>();
        for (Source source : candidates.values()) {
            int cost = trackCosts.computeIfAbsent(source.url, this::networkCost);
            if (source.audioUrl != null) cost += trackCosts.computeIfAbsent(source.audioUrl, this::networkCost);
            if (source.cacheOnly && cost != 0) continue;
            eligible.add(source);
            costs.put(source, cost);
        }
        eligible.sort(Comparator.comparingInt((Source source) -> qualityRanks.getOrDefault(source, Integer.MAX_VALUE))
                .thenComparingInt(costs::get));
        return eligible;
    }

    private int networkCost(String url) {
        if (localSource != null) {
            try (InputStream stream = localSource.open(url)) {
                if (stream != null) return 0;
            } catch (IOException ignored) {
                // The local entry can be evicted while selecting a rendition.
            }
        }
        return 1;
    }

    public Function<Context, String> userAgent;
    /** Streams for a fully cached rendition, including separate audio when present. */
    public Source cachedSource;
    public InputStream cachedMedia;
    public InputStream cachedAudio;
    /** Leading fallback sources at the requested resolution. */
    public int sameResolutionFallbacks;

    public enum ConflictPolicy { RENAME, SKIP, OVERWRITE }

    public ConflictPolicy conflictPolicy = ConflictPolicy.RENAME;
    public String url;
    public String subFolder;
    public String fileName;
    /** Embedded into the MP4 on the way; null leaves the file as served. */
    public DownloadMetadata metadata;
    /** A separate audio file to merge into the video at {@link #url}, as DASH serves it; null for a complete file. */
    public String audioUrl;
    /** Re-encodes xHE-AAC audio at {@link #audioUrl} as AAC-LC, which every player decodes; false merges it as served. */
    public boolean audioToAacLc;
    /** A complete file to try after the primary and alternate sources fail; null omits this final fallback. */
    public String fallbackUrl;
    /** Alternate renditions in retry order, before the legacy complete-file fallback. */
    public final List<Source> fallbackSources = new ArrayList<>();
    /** Saves into app-private storage instead of the download folder; null keeps the folder. */
    public PrivateTarget privateTarget;
    /** Automatic public captures stage bytes first and publish only while their deletion token is valid. */
    public PublicationGuard publicationGuard;

    public interface PublicationGuard {
        void publish(Publication publication) throws Exception;
    }

    public interface Publication {
        void publish() throws Exception;
    }
    /** A local file to copy instead of fetching any source; opened and closed on the download thread. */
    public Callable<InputStream> localFile;
    /** Runs on the download thread when the request ends, with whether its file was saved; null for none. */
    public Consumer<Boolean> onFinished;
    /** Told when this request starts and ends; null for none. */
    public Tracker tracker;
    /** Saves without any toast or notification; the tracker still hears about it. */
    public boolean quiet;

    /** Follows one request; its calls run on the download thread and must not throw. */
    public interface Tracker {
        /** It starts saving, after it claimed its file in the download folder, if it saves there. */
        void started();

        /**
         * {@code document} is the download folder file it saved, null otherwise; {@code error} is why it
         * failed, null when it was saved or skipped because the name was taken. Comes without
         * {@link #started} when it failed or was skipped before claiming its file.
         */
        void ended(boolean saved, Uri document, Throwable error);

        /** Instead of the other calls: another request is saving the same file, so this one did nothing. */
        void alreadyDownloading();
    }

    /** An app-private destination; every call runs on the download thread. */
    public interface PrivateTarget {
        /** A new file for the download to write into. */
        File partFile() throws IOException;

        /** Whether an item with this request's name is already saved, for the skip policy. */
        boolean exists();

        /**
         * Makes the finished part a saved item; false when the skip policy found the name taken
         * meanwhile, checked atomically with saving. On throw or false the part is deleted.
         */
        boolean publish(File part) throws IOException;
    }
    /** Why a request ended after {@link #cancel}; its partial file was deleted and nothing was saved. */
    public static final class Cancelled extends IOException {
        public Cancelled() {
            super("Download cancelled");
        }
    }

    private static final int RUNNING = 0, CANCELLED = 1, SAVING = 2;
    // Each run starts RUNNING; a cancel and the download thread's move to saving race on one compare-and-set.
    private final AtomicInteger runState = new AtomicInteger();
    // The connection the running attempt reads from, so a cancel can disconnect a stalled read.
    private volatile HttpURLConnection connection;

    /**
     * Any thread: stops the running request before it saves anything; false when it is already saving its
     * finished file or was cancelled. A stalled read is disconnected on a background thread.
     */
    public boolean cancel() {
        if (!runState.compareAndSet(RUNNING, CANCELLED)) return false;
        HttpURLConnection current = connection;
        if (current != null) Utils.runOnBackgroundThread(current::disconnect);
        return true;
    }

    /** Whether {@link #cancel} would still stop it. */
    public boolean canCancel() {
        return runState.get() == RUNNING;
    }

    boolean cancelled() {
        return runState.get() == CANCELLED;
    }

    /** Download thread: a new run of this request, as a retry is, starts uncancelled. */
    void startRun() {
        runState.set(RUNNING);
    }

    public void throwIfCancelled() throws Cancelled {
        if (cancelled()) throw new Cancelled();
    }

    /**
     * Download thread: a cancel from now on disconnects {@code reading}; null when the read ended. Throws when it was
     * cancelled already, so a cancel either sees the connection or is seen here. Call again once it connected: a
     * disconnect before then may do nothing.
     */
    public void readingFrom(HttpURLConnection reading) throws Cancelled {
        connection = reading;
        if (reading != null) throwIfCancelled();
    }

    /** Download thread, right before the finished file is saved: from here on a cancel does nothing. */
    void commitSave() throws Cancelled {
        if (!runState.compareAndSet(RUNNING, SAVING)) throw new Cancelled();
    }

    /** Opens a complete local video for a sharper first-frame cover, or returns null to save the image. */
    public Callable<InputStream> firstFrameVideo;
    public long firstFrameMinPixels;

    public DownloadRequest(String url, String subFolder, String fileName) {
        this.url = url;
        this.subFolder = subFolder;
        this.fileName = fileName;
    }
}
