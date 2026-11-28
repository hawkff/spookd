/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;

import app.morphe.extension.instagram.patches.download.gallery.CancellableDownloader;
import app.morphe.extension.instagram.patches.download.gallery.Gallery;
import app.morphe.extension.instagram.patches.download.gallery.GalleryItem;
import app.morphe.extension.instagram.patches.download.gallery.GalleryTab;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.constants.UI;
import app.morphe.extension.instagram.entity.OriginalSoundDataIntf;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.Dim;

/** A download button in the action bar of an original audio page; the gallery keeps the page's link. */
@SuppressWarnings("unused")
public final class AudioPageDownload {

    static final String BUTTON_TAG = "spookd_audio_page_download";
    private static final String ACTION_BAR_CLASS = "com.instagram.igds.components.actionbar.IgdsActionBar";
    private static final String ORIGINAL_SOUND_CLASS = "com.instagram.api.schemas.OriginalSoundDataIntf";
    private static final String AUDIO_PAGE_LINK = "https://www.instagram.com/reels/audio/";
    // The page handler reaches the audio through its page model and the model's audio asset.
    static final int MAX_DEPTH = 3;
    private static final int MAX_VISITED = 200;

    private AudioPageDownload() {
    }

    /** Main thread, at the start of the audio page's action bar bind; adds the button once that bind ran. */
    public static void onActionBarBound(Object handler) {
        if (handler == null || !SettingsStatus.audioPageDownloadButton) return;
        Utils.runOnMainThread(() -> {
            try {
                ViewGroup actionBar = actionBar(handler);
                if (actionBar == null) return;
                boolean enabled = isEnabled();
                if (reconcile(actionBar, enabled) != null || !enabled) return;
                ImageView button = new ImageView(actionBar.getContext());
                button.setTag(BUTTON_TAG);
                UI.setThemedIcon(button, UI.DRAWABLE_DOWNLOAD_ICON);
                button.setScaleType(ImageView.ScaleType.CENTER);
                button.setContentDescription(str("spookd_download_audio"));
                button.setOnClickListener(v -> {
                    // The switch may have been turned off while this page stayed open.
                    if (!isEnabled()) {
                        v.setVisibility(View.GONE);
                        return;
                    }
                    download(v.getContext(), handler);
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Dim.dp48, Dim.dp48);
                params.gravity = android.view.Gravity.CENTER_VERTICAL;
                // Before the last child, where the page puts its own extra action.
                actionBar.addView(button, Math.max(0, actionBar.getChildCount() - 1), params);
            } catch (Exception e) {
                Logger.printException(() -> "AudioPageDownload: button failed", e);
            }
        });
    }

    private static boolean isEnabled() {
        return Pref.on(Settings.ENABLE_DOWNLOAD) && Pref.on(Settings.AUDIO_PAGE_DOWNLOAD_BUTTON);
    }

    /** Shows or hides the button this action bar already has and returns it, or null when it has none. */
    static View reconcile(ViewGroup actionBar, boolean enabled) {
        View existing = actionBar.findViewWithTag(BUTTON_TAG);
        if (existing != null) existing.setVisibility(enabled ? View.VISIBLE : View.GONE);
        return existing;
    }

    private static ViewGroup actionBar(Object handler) throws Exception {
        for (Class<?> type = handler.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || !ACTION_BAR_CLASS.equals(field.getType().getName())) continue;
                field.setAccessible(true);
                Object value = field.get(handler);
                return value instanceof LinearLayout ? (ViewGroup) value : null;
            }
        }
        return null;
    }

    /** Main thread, on tap: downloads the page's original audio, or says it can't. */
    private static void download(Context context, Object handler) {
        try {
            Object sound = findOriginalSound(handler, Class.forName(ORIGINAL_SOUND_CLASS));
            if (sound == null) {
                Utils.showToastShort(str("spookd_audio_page_download_unavailable"));
                return;
            }
            if (!Utils.isNetworkConnected()) {
                Utils.showToastShort(str("spookd_no_internet"));
                return;
            }
            OriginalSoundDataIntf audio = new OriginalSoundDataIntf(sound);
            String url = audio.getAudioUrl();
            if (url == null || !url.startsWith("http")) {
                Utils.showToastShort(str("spookd_audio_page_download_unavailable"));
                return;
            }
            String artist = audio.getUserData().getUsername();
            String folder = Constants.DEFAULT_AUDIO_FOLDER;
            GalleryItem item = new GalleryItem(GalleryTab.of(null, null, folder), GalleryItem.AUDIO, artist,
                    null, null, audioPageLink(audio.getAudioId()), Gallery.accountId(), null);
            new CancellableDownloader(context).enqueue(DownloadUtils.createDownloadRequest(url, folder,
                    audioFileName(artist, audio.getAudioName(), url), item));
        } catch (Exception e) {
            Logger.printException(() -> "AudioPageDownload: download failed", e);
            Utils.showToastShort(str("spookd_download_failed_media"));
        }
    }

    /** "artist - title", or whichever of the two is known, with the extension the audio is served as. */
    static String audioFileName(String artist, String title, String url) {
        boolean noArtist = artist == null || artist.trim().isEmpty();
        boolean noTitle = title == null || title.trim().isEmpty();
        String name = noArtist ? title : noTitle ? artist : artist + " - " + title;
        return DownloadFileNameFormatter.fileName(name, audioExtension(url));
    }

    /** Instagram serves audio as MP4 audio; only a link to an .mp3 file keeps that extension. */
    static String audioExtension(String url) {
        String path = url == null ? "" : url.split("[?#]", 2)[0].toLowerCase(Locale.ROOT);
        return path.endsWith(".mp3") ? ".mp3" : ".m4a";
    }

    /** The audio page of {@code audioId}, or null without one. */
    static String audioPageLink(String audioId) {
        return audioId == null || audioId.isEmpty() ? null : AUDIO_PAGE_LINK + Uri.encode(audioId) + "/";
    }

    /** Whether a gallery item's link is an audio page this button saved it from. */
    public static boolean isAudioPageLink(String link) {
        return link != null && link.startsWith(AUDIO_PAGE_LINK);
    }

    /** The nearest object of soundType reachable from root through instance fields, or null; Views and platform types are not entered. */
    static Object findOriginalSound(Object root, Class<?> soundType) throws IllegalAccessException {
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object[]> queue = new ArrayDeque<>();
        queue.add(new Object[]{root, 0});
        visited.add(root);
        while (!queue.isEmpty() && visited.size() <= MAX_VISITED) {
            Object[] next = queue.poll();
            Object value = next[0];
            int depth = (Integer) next[1];
            if (soundType.isInstance(value)) return value;
            if (depth == MAX_DEPTH) continue;
            for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    field.setAccessible(true);
                    Object child = field.get(value);
                    if (child == null || !visited.add(child) || !enterable(child, soundType)) continue;
                    queue.add(new Object[]{child, depth + 1});
                }
            }
        }
        return null;
    }

    private static boolean enterable(Object value, Class<?> soundType) {
        if (soundType.isInstance(value)) return true;
        if (value instanceof View || value instanceof Context) return false;
        String name = value.getClass().getName();
        return !(name.startsWith("java.") || name.startsWith("android.") || name.startsWith("androidx.")
                || name.startsWith("kotlin.") || name.startsWith("com.instagram.common.session."));
    }
}
