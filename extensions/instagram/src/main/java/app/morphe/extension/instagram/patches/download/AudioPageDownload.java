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

import java.util.Locale;

import app.morphe.extension.crimera.legacydownloader.MediaDownloader;
import app.morphe.extension.instagram.patches.download.gallery.Gallery;
import app.morphe.extension.instagram.patches.download.gallery.GalleryItem;
import app.morphe.extension.instagram.patches.download.gallery.GalleryTab;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.ui.InstagramUi;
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
    private static final String AUDIO_PAGE_LINK = "https://www.instagram.com/reels/audio/";

    private AudioPageDownload() {
    }

    /** Main thread, after the native action bar bind; sound is null when no original is displayed. */
    public static void onActionBarBound(LinearLayout actionBar, Object sound) {
        if (actionBar == null || !SettingsStatus.audioPageDownloadButton) return;
        try {
            View.OnClickListener onClick = sound != null && isEnabled() ? v -> {
                // The switch may have been turned off while this page stayed open.
                if (!isEnabled()) {
                    v.setVisibility(View.GONE);
                    return;
                }
                download(v.getContext(), sound);
            } : null;
            if (reconcile(actionBar, onClick) != null || onClick == null) return;
            ImageView button = new ImageView(actionBar.getContext());
            button.setTag(BUTTON_TAG);
            InstagramUi.setThemedIcon(button, InstagramUi.DRAWABLE_DOWNLOAD_ICON);
            button.setScaleType(ImageView.ScaleType.CENTER);
            button.setContentDescription(str("spookd_download_audio"));
            button.setOnClickListener(onClick);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Dim.dp48, Dim.dp48);
            params.gravity = android.view.Gravity.CENTER_VERTICAL;
            actionBar.addView(button, Math.max(0, actionBar.getChildCount() - 1), params);
        } catch (Exception e) {
            Logger.printException(() -> "AudioPageDownload: button failed", e);
        }
    }

    private static boolean isEnabled() {
        return Pref.on(Settings.ENABLE_DOWNLOAD) && Pref.on(Settings.AUDIO_PAGE_DOWNLOAD_BUTTON);
    }

    /** Updates both visibility and the click target when a bar is reused. */
    static View reconcile(ViewGroup actionBar, View.OnClickListener onClick) {
        View existing = actionBar.findViewWithTag(BUTTON_TAG);
        if (existing != null) {
            existing.setOnClickListener(onClick);
            existing.setVisibility(onClick != null ? View.VISIBLE : View.GONE);
        }
        return existing;
    }

    /** Main thread, on tap: downloads the page's original audio, or says it can't. */
    private static void download(Context context, Object sound) {
        try {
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
            new MediaDownloader(context).enqueue(DownloadUtils.createDownloadRequest(url, folder,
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
}
