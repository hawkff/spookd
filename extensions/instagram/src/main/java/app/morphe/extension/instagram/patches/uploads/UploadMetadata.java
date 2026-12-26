package app.morphe.extension.instagram.patches.uploads;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

public final class UploadMetadata {
    private static final String DIRECTORY = "spookd-upload-copies";
    private static final long FREE_RESERVE = 64L << 20;
    private static final long RETRY_WINDOW = TimeUnit.DAYS.toMillis(1);

    private UploadMetadata() {}

    /** Only the selected upload calls reach this method. A null path stops the native uploader. */
    public static String prepare(String path) {
        try {
            if (path == null || !Pref.on(Settings.STRIP_UPLOAD_METADATA)) return path;
            if (Looper.myLooper() != Looper.getMainLooper()) {
                return stage(new File(path), Utils.getContext().getCacheDir()).getAbsolutePath();
            }
        } catch (Exception ignored) {
            // Never log a private path or retry with the unmodified file.
        }
        Utils.showToastLong(str("spookd_upload_clean_failed"));
        return null;
    }

    static File stage(File source, File cache) throws IOException, NoSuchAlgorithmException {
        long size = source.length();
        long modified = source.lastModified();
        if (cache == null || !source.isFile() || size == 0) throw new IOException("Missing media");
        File directory = new File(cache, DIRECTORY);
        if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("No upload cache");
        if (size > directory.getUsableSpace() - FREE_RESERVE) throw new IOException("Low storage");
        File temp = File.createTempFile("upload-", ".part", directory);
        try {
            String extension = UploadImage.clean(source, temp);
            if (extension == null) extension = UploadVideo.clean(source, temp);
            if (temp.length() == 0 || size != source.length() || modified != source.lastModified()) {
                throw new IOException("Media changed during preparation");
            }
            // Instagram uses the path in its retry identity. Only identical cleaned bytes may share it.
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (FileInputStream input = new FileInputStream(temp)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = input.read(buffer)) != -1;) digest.update(buffer, 0, n);
            }
            String name = Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest());
            File ready = new File(directory, name + "." + extension);
            if (ready.getCanonicalFile().equals(source.getCanonicalFile())) throw new IOException("Already staged");
            synchronized (UploadMetadata.class) {
                Files.move(temp.toPath(), ready.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            return ready;
        } finally {
            temp.delete();
        }
    }

    public static void cleanupOnStartup() {
        Context context = Utils.getContext();
        if (context != null && !SafeStartup.featuresOff()) {
            Utils.runOnBackgroundThread(() -> cleanup(context.getCacheDir()));
        }
    }

    static void cleanup(File cache) {
        if (cache == null) return;
        File[] copies = new File(cache, DIRECTORY).listFiles();
        if (copies == null) return;
        long cutoff = System.currentTimeMillis() - RETRY_WINDOW;
        for (File copy : copies) {
            synchronized (UploadMetadata.class) {
                if (copy.isFile() && copy.lastModified() < cutoff) copy.delete();
            }
        }
    }
}
