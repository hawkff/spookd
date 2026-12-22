/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.morphe.extension.shared.Utils;

/** Loads small profile pictures for the deleted messages list off the main thread, cached in memory. */
public final class AvatarLoader implements AutoCloseable {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int TARGET_PX = 160;
    // Shared by every screen, so reopening the list shows known pictures at once.
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(128);

    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    // Main thread: the link each view wants now, and the views waiting for a link in flight.
    private final Map<ImageView, String> wanted = new WeakHashMap<>();
    private final Map<String, List<ImageView>> pending = new HashMap<>();
    // Links that failed are not fetched again until an explicit refresh clears them.
    private final Set<String> failed = new HashSet<>();
    private volatile boolean closed;

    /** Main thread: shows the picture at url, or clears the view when url is null or the fetch fails. */
    void load(String url, ImageView view) {
        wanted.put(view, url);
        view.setImageDrawable(null);
        if (closed || url == null) return;
        Bitmap cached = CACHE.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        if (failed.contains(url)) return;
        List<ImageView> waiting = pending.get(url);
        if (waiting != null) {
            waiting.add(view);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(view);
        pending.put(url, waiting);
        workers.execute(() -> {
            Bitmap bitmap = closed ? null : fetch(url);
            if (bitmap != null) CACHE.put(url, bitmap);
            Utils.runOnMainThread(() -> {
                List<ImageView> views = pending.remove(url);
                if (bitmap == null) failed.add(url);
                if (closed || bitmap == null || views == null) return;
                for (ImageView target : views) {
                    if (url.equals(wanted.get(target))) target.setImageBitmap(bitmap);
                }
            });
        });
    }

    /** The bytes at {@code url}, or null when the server refuses them or they are more than {@code maxBytes}. */
    public static byte[] download(String url, int maxBytes) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK
                    || connection.getContentLengthLong() > maxBytes) return null;
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = input.read(buffer)) != -1) {
                    if (output.size() > maxBytes - length) return null;
                    output.write(buffer, 0, length);
                }
                return output.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static Bitmap fetch(String url) {
        try {
            byte[] data = download(url, MAX_BYTES);
            if (data == null) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (options.outWidth <= 0 || options.outHeight <= 0) return null;
            options.inSampleSize = 1;
            while (Math.min(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= TARGET_PX) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Main thread: lets the links that failed be fetched again. */
    void clearFailures() {
        failed.clear();
    }

    /** Main thread, when the screen is destroyed. */
    @Override
    public void close() {
        closed = true;
        workers.shutdownNow();
        pending.clear();
        wanted.clear();
    }
}
