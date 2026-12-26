/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.utils;

import android.net.Uri;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Helpers for the CDN urls spookd stores and re-opens later. */
public final class MediaUrls {

    private MediaUrls() {
    }

    public static boolean isVideo(String url) {
        if (url == null) return false;
        String path = Uri.parse(url).getPath();
        if (path == null) return false;
        path = path.toLowerCase(Locale.ROOT);
        return path.endsWith(".mp4") || path.endsWith(".mov");
    }

    /**
     * The link for a small avatar: the ordinary picture, else the HD one; null when neither is a
     * web link that has not expired, so the caller fetches a fresh one.
     */
    public static String avatar(String ordinary, String hd) {
        if (isUsableLink(ordinary)) return ordinary;
        return isUsableLink(hd) ? hd : null;
    }

    private static boolean isUsableLink(String url) {
        return url != null && url.startsWith("http") && !isExpired(url);
    }

    /** Removes the CDN's forced-download flag without rewriting signed query values. */
    public static String forViewing(String url) {
        return without(url, "dl=1"::equals);
    }

    /**
     * Removes the unsigned "se" parameter from app links, so the CDN serves the whole stored image.
     * With "se", a plain JPEG loses its last progressive scan and an Ultra HDR one loses its gain map.
     */
    public static String wholeFile(String url) {
        return without(url, parameter -> parameter.startsWith("se="));
    }

    public static boolean isCdn(String host) {
        host = host.toLowerCase(Locale.ROOT);
        // Instagram serves media from either domain, depending on region.
        return host.equals("cdninstagram.com") || host.endsWith(".cdninstagram.com") || host.endsWith(".fbcdn.net");
    }

    private static String without(String url, Predicate<String> parameter) {
        if (url == null) return null;
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (!("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                || host == null) return url;
        if (!isCdn(host)) return url;
        String query = uri.getEncodedQuery();
        if (query == null) return url;
        List<String> parameters = new ArrayList<>();
        boolean removed = false;
        for (String value : query.split("&", -1)) {
            if (parameter.test(value)) removed = true;
            else parameters.add(value);
        }
        if (!removed) return url;
        return uri.buildUpon()
                .encodedQuery(parameters.isEmpty() ? null : String.join("&", parameters))
                .build().toString();
    }

    /**
     * When a CDN url dies, as epoch millis, or 0 when it carries no expiry and so never does.
     * fbcdn links hold it in their own "oe" parameter as a hex epoch; permalinks have none.
     */
    public static long expiresAt(String url) {
        if (url == null) return 0L;
        try {
            // The query ends at the fragment.
            int fragment = url.indexOf('#');
            if (fragment >= 0) url = url.substring(0, fragment);
            int query = url.indexOf('?');
            if (query < 0) return 0L;
            for (int i = url.indexOf("oe=", query); i >= 0; i = url.indexOf("oe=", i + 1)) {
                // Must start a parameter: right after the query's "?" or after an "&", not inside another name or value.
                if (i != query + 1 && url.charAt(i - 1) != '&') continue;
                int end = i + 3;
                while (end < url.length() && Character.digit(url.charAt(end), 16) >= 0) end++;
                if (end == i + 3) return 0L;
                return Long.parseLong(url.substring(i + 3, end), 16) * 1000L;
            }
            return 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    /** True once {@link #expiresAt} has passed. Urls without an expiry never report expired. */
    public static boolean isExpired(String url) {
        long expiry = expiresAt(url);
        return expiry > 0 && expiry <= System.currentTimeMillis();
    }
}
