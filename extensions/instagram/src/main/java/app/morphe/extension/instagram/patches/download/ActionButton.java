/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.View;

import com.instagram.common.session.UserSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.legacydownloader.MediaType;
import app.morphe.extension.instagram.entity.AudioMediaInterface;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.MediaInterface;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.patches.Links;
import app.morphe.extension.instagram.patches.PlaybackSpeed;
import app.morphe.extension.instagram.patches.actionbutton.ActionGhostIcon;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenu;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Action;
import app.morphe.extension.instagram.patches.dm.vault.PlainMedia;
import app.morphe.extension.instagram.patches.dm.vault.VaultViewer;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.ExactTime;
import app.morphe.extension.instagram.utils.MediaUrls;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/**
 * The action button: one button in the download button's place that opens a menu of every spookd action for the
 * media on screen. Which actions show, and in which sections, comes from {@link ActionMenuConfig}.
 */
public final class ActionButton {
    enum Surface { FEED, REELS }

    private static final String SLIDERS_ICON = "instagram_sliders_pano_outline_24";
    private static final String SLIDERS_ICON_FALLBACK = "instagram_sliders_outline_24";
    private static final String GHOST_ICON = "spookd_action_ghost";

    private ActionButton() {}

    /** The button's icon for slots that take a drawable; the caller tints it. */
    public static Drawable icon(Context context) {
        int sliders = Pref.ghostActionButtonIcon() ? 0 : slidersIcon(context);
        if (sliders != 0) return context.getDrawable(sliders).mutate();
        return new ActionGhostIcon(Math.round(24 * context.getResources().getDisplayMetrics().density));
    }

    /** The button's icon for slots that only take a resource: Sliders, or the Ghost's vector copy. */
    public static int iconResource(Context context) {
        int sliders = Pref.ghostActionButtonIcon() ? 0 : slidersIcon(context);
        if (sliders != 0) return sliders;
        if (ghostIcon < 0) ghostIcon = ResourceUtils.getIdentifier(context, ResourceType.DRAWABLE, GHOST_ICON);
        return ghostIcon;
    }

    // Resolved once; feed rows ask on every bind.
    private static int slidersIcon = -1;
    private static int ghostIcon = -1;

    private static int slidersIcon(Context context) {
        if (slidersIcon < 0) {
            int id = ResourceUtils.getIdentifier(context, ResourceType.DRAWABLE, SLIDERS_ICON);
            slidersIcon = id != 0 ? id : ResourceUtils.getIdentifier(context, ResourceType.DRAWABLE, SLIDERS_ICON_FALLBACK);
        }
        return slidersIcon;
    }

    public static String description() {
        return str("spookd_action_button");
    }

    /**
     * The view a Litho click event carries, found by type since the event class is obfuscated; null when it
     * carries none.
     */
    static View clickedView(Object event) {
        if (event instanceof View) return (View) event;
        if (event == null) return null;
        try {
            for (Class<?> type = event.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (!View.class.isAssignableFrom(field.getType())) continue;
                    field.setAccessible(true);
                    Object view = field.get(event);
                    if (view != null) return (View) view;
                }
            }
        } catch (Exception e) {
            Logger.printException(() -> "Could not read the tapped view", e);
        }
        return null;
    }

    /** What the menu acts on, read once when it opens. Values that cannot be read stay null. */
    static final class Target {
        final Surface surface;
        final Activity activity;
        final Object mediaObject;
        final MediaData post;
        final int position;
        MediaData item;
        DownloadMediaGroup group;
        int groupSize = 1;
        String username;
        String caption;
        Long takenAtSeconds;
        boolean video;
        AudioMediaInterface audio;
        String audioId;

        Target(Surface surface, Activity activity, UserSession session, Object mediaObject, int position) {
            this.surface = surface;
            this.activity = activity;
            this.mediaObject = mediaObject;
            this.post = new MediaData(mediaObject, session);
            this.position = Math.max(0, position);
            try {
                item = post.getMediaAt(this.position);
                video = item.isVideo();
            } catch (Exception | LinkageError e) {
                Logger.printException(() -> "Action button: no current item", e);
            }
            try {
                group = DownloadMediaGroup.carousel(post);
                groupSize = group.size();
            } catch (Exception | LinkageError e) {
                Logger.printException(() -> "Action button: no carousel", e);
            }
            try {
                UserData owner = post.getUserData();
                username = owner == null ? null : owner.getUsername();
            } catch (Exception | LinkageError e) {
                Logger.printException(() -> "Action button: no owner", e);
            }
            try {
                caption = post.getDescriptionText();
                takenAtSeconds = post.getTakenAtSeconds();
            } catch (Exception | LinkageError e) {
                Logger.printException(() -> "Action button: no caption or time", e);
            }
            try {
                audio = item != null && item.hasAudio() ? item.getAudioMedia() : post.getAudioMedia();
                audioId = audio == null ? null : audio.getAudioId();
            } catch (Exception | LinkageError e) {
                Logger.printException(() -> "Action button: no audio", e);
            }
        }
    }

    /** Main thread: opens the menu for a feed post or a Reel. {@code anchor} may be null; the menu then centers. */
    static void show(Surface surface, Context context, View anchor, UserSession session, Object media, int position) {
        try {
            Activity activity = activity(anchor != null ? anchor.getContext() : context);
            if (activity == null) activity = activity(context);
            if (activity == null || media == null) throw new IllegalStateException("Action button has no screen or media");
            Target target = new Target(surface, activity, session, media, position);
            List<ActionMenuConfig.Shown> sections = ActionMenuConfig.parse(Pref.actionButtonActions())
                    .shown(action -> applies(action, target));
            ActionMenu.show(anchor, activity.getWindow().getDecorView(), header(target), sections,
                    target.groupSize > 1 ? String.valueOf(target.groupSize) : null,
                    action -> run(action, target), () -> {});
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not open the action menu", e);
            Utils.showToastShort(str("spookd_action_menu_failed"));
        }
    }

    private static String header(Target target) {
        Long seconds = target.takenAtSeconds;
        if (!Pref.actionButtonShowDate() || seconds == null || seconds <= 0) return null;
        return ExactTime.format(seconds * 1000L, ExactTime.FULL_DATE);
    }

    static boolean applies(Action action, Target target) {
        boolean download = Pref.enableDownload();
        switch (action) {
            case OPEN_PROFILE:
            case COPY_USERNAME:
                return target.username != null && !target.username.isEmpty();
            case SPEED_AND_SEEK:
                return target.surface == Surface.REELS && target.video
                        && SettingsStatus.defaultPlaybackSpeed && !SafeStartup.featuresOff();
            case EXTERNAL_DOWNLOADER:
                return Pref.downloadWithExternalDownloader();
            case DOWNLOAD_AUDIO:
                return download && target.audio != null;
            case OPEN_AUDIO_PAGE:
            case COPY_AUDIO_LINK:
                return target.audioId != null && !target.audioId.isEmpty();
            case EXPAND:
            case COPY_MEDIA_LINK:
                return target.item != null;
            case COPY_LINK:
                return true;
            case COPY_CAPTION:
                return target.caption != null && !target.caption.trim().isEmpty();
            case DOWNLOAD:
            case CHOOSE_QUALITY:
            case SHARE:
                return download && target.item != null;
            case DOWNLOAD_AS_IMAGE:
                return download && target.video;
            case DOWNLOAD_ALL:
            case SELECT_MEDIA:
                return download && target.group != null && target.groupSize > 1;
            case COPY_ALL_LINKS:
                return target.group != null && target.groupSize > 1;
            default:
                // Story actions belong to the story surface.
                return false;
        }
    }

    static void run(Action action, Target target) {
        try {
            Activity activity = target.activity;
            int filenameIndex = target.group == null ? target.position : target.group.currentFilenameIndex(target.position);
            switch (action) {
                case OPEN_PROFILE:
                    PikoUtils.openUrl("instagram://user?username=" + Uri.encode(target.username), true);
                    break;
                case COPY_USERNAME:
                    copy(target.username, "spookd_copied");
                    break;
                case SPEED_AND_SEEK:
                    PlaybackSpeed.openPanel(activity, target.mediaObject);
                    break;
                case EXTERNAL_DOWNLOADER:
                    DownloadUtils.externalDownloader(target.mediaObject, target.position);
                    break;
                case DOWNLOAD_AUDIO:
                    DownloadUtils.downloadMedia(activity, target.post, target.position, target.position, MediaType.AUDIO, null);
                    break;
                case OPEN_AUDIO_PAGE:
                    PikoUtils.openUrl(AudioPageDownload.audioPageLink(target.audioId), true);
                    break;
                case COPY_AUDIO_LINK:
                    copy(Links.sanitizeSharedUrl(AudioPageDownload.audioPageLink(target.audioId)), "spookd_copied");
                    break;
                case EXPAND:
                    expand(activity, target.item);
                    break;
                case COPY_LINK:
                    copy(Links.processSharedUrl(Links.generatePostLink(target.post, target.position)), "spookd_copied");
                    break;
                case COPY_CAPTION:
                    copy(target.caption, "spookd_copied");
                    break;
                case COPY_MEDIA_LINK:
                    copy(MediaUrls.forViewing(target.item.getMediaLink()), "spookd_copied_media_link");
                    break;
                case DOWNLOAD:
                    DownloadUtils.downloadMedia(activity, target.post, target.position, filenameIndex, MediaType.ANY, null);
                    break;
                case DOWNLOAD_AS_IMAGE:
                    DownloadUtils.downloadMedia(activity, target.post, target.position, filenameIndex, MediaType.IMAGE, null);
                    break;
                case CHOOSE_QUALITY:
                    DownloadUtils.downloadDialogBox(activity, target.post, target.position, target.group, null);
                    break;
                case SHARE:
                    DownloadUtils.shareMedia(activity, target.post, target.position, target.group, null);
                    break;
                case DOWNLOAD_ALL:
                    DownloadUtils.downloadAllMedia(activity, target.group);
                    break;
                case COPY_ALL_LINKS:
                    copyAllLinks(target.group, target.groupSize);
                    break;
                case SELECT_MEDIA:
                    DownloadSelectionSheet.show(activity, target.group, null);
                    break;
                default:
                    throw new IllegalStateException("Action " + action + " has no target here");
            }
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Action " + action + " failed", e);
            Utils.showToastShort(str("spookd_action_failed", str(action.labelKey())));
        }
    }

    private static void copy(String text, String toastKey) {
        if (text == null || text.isEmpty()) throw new IllegalStateException("Nothing to copy");
        Utils.setClipboard(text);
        Utils.showToastShort(str(toastKey));
    }

    private static void copyAllLinks(DownloadMediaGroup group, int size) throws Exception {
        List<String> urls = new ArrayList<>(size);
        for (int index = 0; index < size; index++) urls.add(group.itemAt(index).getMediaLink());
        String links = DownloadSelectionSheet.linkLines(urls);
        if (links.isEmpty()) throw new IllegalStateException("Missing media links");
        Utils.setClipboard(links);
        Utils.showToastShort(str("spookd_copied_media_links", links.split("\n").length));
    }

    /** Shows the item full screen: photos at their largest size with pinch zoom, videos playing. */
    private static void expand(Activity activity, MediaData item) throws Exception {
        boolean video = item.isVideo();
        String url;
        if (video) {
            url = item.getMediaLink();
        } else {
            MediaInterface best = item.getBestImage();
            url = best != null ? best.getUrl() : item.getImageLink();
        }
        if (url == null || !url.startsWith("http")) throw new IllegalStateException("Missing media URL");
        File cache = activity.getCacheDir();
        VaultViewer.showFor(activity, () -> new VaultViewer.Opened(fetch(url, cache), video ? "video" : "photo"));
    }

    /** Runs on the viewer's loader thread. The copy is unlinked once open, so nothing stays in the cache. */
    private static PlainMedia fetch(String url, File cacheDir) throws IOException {
        File file = File.createTempFile("spookd-expand-", ".tmp", cacheDir);
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(30_000);
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[64 * 1024];
                for (int count; (count = in.read(buffer)) != -1; ) out.write(buffer, 0, count);
            } finally {
                connection.disconnect();
            }
            return new PlainMedia(file);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        return null;
    }
}
