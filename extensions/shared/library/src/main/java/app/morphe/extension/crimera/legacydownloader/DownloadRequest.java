/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/


package app.morphe.extension.crimera.legacydownloader;

import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** One file to download; the optional fields are set after construction. */
public class DownloadRequest {
    /** One rendition, including the audio it needs; a null audio URL means a complete file. */
    public static final class Source {
        public final String url;
        public final String audioUrl;

        public Source(String url, String audioUrl) {
            this.url = url;
            this.audioUrl = audioUrl;
        }
    }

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
    /** A local file to copy instead of fetching {@link #url}; opened and closed on the download thread. */
    public Callable<InputStream> localSource;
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

    public DownloadRequest(String url, String subFolder, String fileName) {
        this.url = url;
        this.subFolder = subFolder;
        this.fileName = fileName;
    }
}
