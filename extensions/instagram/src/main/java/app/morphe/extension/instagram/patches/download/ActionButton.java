/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.instagram.common.session.UserSession;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.legacydownloader.MediaType;
import app.morphe.extension.instagram.constants.PostType;
import app.morphe.extension.instagram.entity.AudioMediaInterface;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.patches.HomeLongPress;
import app.morphe.extension.instagram.patches.Links;
import app.morphe.extension.instagram.patches.PlaybackSpeed;
import app.morphe.extension.instagram.patches.StoryPlayback;
import app.morphe.extension.instagram.patches.actionbutton.ActionGhostIcon;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenu;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Action;
import app.morphe.extension.instagram.patches.dm.vault.PlainMedia;
import app.morphe.extension.instagram.patches.dm.vault.VaultViewer;
import app.morphe.extension.instagram.patches.longvideo.LongVideo;
import app.morphe.extension.instagram.patches.story.StoryAutoSave;
import app.morphe.extension.instagram.patches.story.StoryButton;
import app.morphe.extension.instagram.patches.story.StoryGhostList;
import app.morphe.extension.instagram.patches.story.StoryLink;
import app.morphe.extension.instagram.patches.story.ViewStoryMentionsPatch;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.ExactTime;
import app.morphe.extension.instagram.utils.MediaUrls;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.instagram.utils.InstaUtils;

/**
 * The action button: one button in the download button's place that opens a menu of every spookd action for the
 * media on screen. Which actions show, and in which sections, comes from {@link ActionMenuConfig}.
 */
public final class ActionButton {
    enum Surface { FEED, REELS, STORY, DM, LONG_VIDEO }

    private static final Executor EXPAND_LOADER = Executors.newCachedThreadPool();

    // The module the story viewer's own menu opens mention profiles from.
    private static final String STORY_MODULE = "reel_viewer";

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
        final UserSession session;
        final Object mediaObject;
        final Object reel;
        final LongVideo longVideo;
        final MediaData post;
        final int position;
        // Resumes what the menu paused; runs once, when the menu or the dialog an action opened is gone.
        private Runnable onClose;
        MediaData item;
        DownloadMediaGroup group;
        int groupSize = 1;
        String username;
        String caption;
        Long takenAtSeconds;
        boolean video;
        boolean ownStory;
        boolean mentions;
        AudioMediaInterface audio;
        boolean videoAudio;
        // Whether Choose quality has any resolution to offer.
        boolean qualities;
        String audioId;

        Target(Surface surface, Activity activity, UserSession session, Object mediaObject, int position,
               Object reel, LongVideo longVideo, Runnable onClose) {
            this.surface = surface;
            this.activity = activity;
            this.session = session;
            this.mediaObject = mediaObject;
            this.reel = reel;
            this.longVideo = longVideo;
            this.onClose = onClose;
            this.post = new MediaData(mediaObject, session);
            this.position = Math.max(0, position);
            item = read("current item", null, () -> post.getMediaAt(this.position));
            video = item != null && read("item type", false, item::isVideo);
            group = read("carousel", null, () -> surface == Surface.STORY
                    ? DownloadMediaGroup.stories(post, reel, session)
                    : surface == Surface.DM ? DownloadMediaGroup.carousel(post).from(PostType.DM)
                    : DownloadMediaGroup.carousel(post));
            if (group != null) groupSize = read("carousel size", 1, group::size);
            UserData owner = read("owner", null, post::getUserData);
            if (owner != null) {
                username = read("owner name", null, owner::getUsername);
                ownStory = surface == Surface.STORY && session != null && read("owner id", false,
                        () -> session.getUserId() != null && session.getUserId().equals(owner.getUserId()));
            }
            caption = read("caption", null, post::getDescriptionText);
            takenAtSeconds = read("time", null, post::getTakenAtSeconds);
            if (item != null) {
                qualities = !DownloadUtils.menuResolutions(item, MediaType.IMAGE).isEmpty()
                        || (video && !DownloadUtils.menuResolutions(item, MediaType.VIDEO).isEmpty());
            }
            MediaData audioOwner = DownloadUtils.audioOwner(post, item);
            if (audioOwner != null) audio = read("audio", null, audioOwner::getAudioMedia);
            if (audio != null) audioId = read("audio id", null, audio::getAudioId);
            // A Reel or video without readable audio info still has its own audio track.
            videoAudio = audio == null && DownloadUtils.dashAudioUrl(item) != null;
            if (surface == Surface.STORY) {
                Set<UserData> people = read("story mentions", null, () -> new MediaData(mediaObject).getMentionSet());
                mentions = people != null && !people.isEmpty();
            }
        }

        private static <T> T read(String what, T fallback, Callable<T> source) {
            try {
                return source.call();
            } catch (Exception | LinkageError e) {
                Logger.printException(() -> "Action button: no " + what, e);
                return fallback;
            }
        }

        void close() {
            Runnable resume = onClose;
            onClose = null;
            if (resume != null) resume.run();
        }

        DialogInterface.OnDismissListener closer() {
            return dialog -> close();
        }

        PostType hint() {
            return surface == Surface.STORY ? PostType.STORY : surface == Surface.DM ? PostType.DM : null;
        }
    }

    /** Main thread: opens the menu for a feed post or a Reel. {@code anchor} may be null; the menu then sits low. */
    static void show(Surface surface, Context context, View anchor, UserSession session, Object media, int position) {
        show(surface, context, anchor, session, media, position, null, null);
    }

    public static void showLongVideo(Activity activity, UserSession session, Object media, LongVideo video) {
        show(Surface.LONG_VIDEO, activity, null, session, media, 0, null, video);
    }

    /** Main thread: opens the menu for the story on screen, which stays paused until the menu is done. */
    static void showStory(View anchor, UserSession session, Object media, Object reel) {
        show(Surface.STORY, anchor.getContext(), anchor, session, media, 0, reel, null);
    }

    /** Returns whether the menu is up; when it is not, what it paused is resumed. */
    private static boolean show(Surface surface, Context context, View anchor, UserSession session, Object media,
                                int position, Object reel, LongVideo longVideo) {
        Runnable resume = longVideo != null ? longVideo.pauseForMenu()
                : surface == Surface.STORY ? StoryButton.pauseCurrentViewer()
                : surface == Surface.REELS ? pauseReel(anchor) : () -> {};
        try {
            // Above the anchor last: only the story toolbar has no activity behind its own context.
            Activity activity = anchor == null ? null : HomeLongPress.findActivity(anchor.getContext());
            if (activity == null) activity = HomeLongPress.findActivity(context);
            if (activity == null && anchor != null) activity = activityAbove(anchor);
            if (activity == null || media == null) throw new IllegalStateException("Action button has no screen or media");
            Target target = new Target(surface, activity, session, media, position, reel, longVideo, resume);
            List<ActionMenuConfig.Shown> sections = ActionMenuConfig.parse(Pref.actionButtonActions())
                    .shown(action -> applies(action, target));
            String header = header(target);
            // Nothing to show or pick: no menu, so a DM Save goes ahead as Instagram's.
            if (sections.isEmpty() && (header == null || longVideo != null)) {
                if (longVideo != null) Utils.showToastShort(str("spookd_long_video_empty_menu"));
                resume.run();
                return false;
            }
            ActionMenu.show(activity, anchor, header, sections,
                    target.groupSize > 1 ? String.valueOf(target.groupSize) : null,
                    action -> run(action, target), target::close);
            return true;
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not open the action menu", e);
            Utils.showToastShort(str("spookd_action_menu_failed"));
            resume.run();
            return false;
        }
    }

    private static Runnable pauseReel(View anchor) {
        DialogInterface.OnDismissListener resume = DownloadUtils.pauseForDownload(anchor);
        return resume == null ? () -> {} : () -> resume.onDismiss(null);
    }

    private static final Object DIRECT_BUTTON_TAG = new Object();
    private static boolean directHeaderLogged;

    /**
     * Main thread: opens the menu for the DM photo or video {@code source} holds, the nearest `Media` within three
     * fields. Returns false when it holds none or the menu could not open, so Save can go ahead.
     */
    static boolean showDirect(Context context, View anchor, Object source) {
        // The patch replaces this with the binary name of Instagram's media model.
        String mediaClass = "mediaClass";
        Object media = null;
        for (int depth = 0; media == null && depth <= 3; depth++) media = findMedia(source, depth, mediaClass);
        if (media == null) return false;
        return show(Surface.DM, context, anchor, null, media, 0, null, null);
    }

    static Object findMedia(Object source, int depth, String mediaClass) {
        if (source == null || depth < 0) return null;
        if (mediaClass.equals(source.getClass().getName())) return source;
        if (depth == 0) return null;
        try {
            for (Class<?> type = source.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    Class<?> fieldType = field.getType();
                    if (fieldType.isPrimitive() || fieldType.isArray() || Modifier.isStatic(field.getModifiers())) continue;
                    String name = fieldType.getName();
                    if (!mediaClass.equals(name) && (name.startsWith("java.") || name.startsWith("android.")
                            || name.startsWith("kotlin.") || name.equals(UserSession.class.getName()))) continue;
                    field.setAccessible(true);
                    Object found = findMedia(field.get(source), depth - 1, mediaClass);
                    if (found != null) return found;
                }
            }
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not look for the DM media", e);
        }
        return null;
    }

    /**
     * Called when the DM photo and video viewer resumes, on the main thread: adds the action button at the end of
     * the viewer's header row once, and shows or hides it as the setting says.
     */
    public static void onDirectViewerResumed(Object fragment) {
        try {
            // The patch-built body returns Instagram's field as is; only a ViewGroup is used.
            Object header = directViewerHeader(fragment);
            if (!(header instanceof ViewGroup)) return;
            ViewGroup row = (ViewGroup) header;
            View existing = row.findViewWithTag(DIRECT_BUTTON_TAG);
            boolean on = Pref.dmActionButton();
            if (existing != null) {
                existing.setVisibility(on ? View.VISIBLE : View.GONE);
                return;
            }
            if (!on) return;
            if (!(row instanceof LinearLayout) || ((LinearLayout) row).getOrientation() != LinearLayout.HORIZONTAL) {
                if (!directHeaderLogged) {
                    directHeaderLogged = true;
                    Logger.printInfo(() -> "Action button: DM viewer header is " + row.getClass().getName()
                            + ", not a horizontal row; Instagram's Save opens the menu instead");
                }
                return;
            }
            Context context = row.getContext();
            ImageView button = new ImageView(context);
            button.setTag(DIRECT_BUTTON_TAG);
            Drawable icon = icon(context);
            // The viewer draws its header over the media in white.
            icon.setTint(Color.WHITE);
            button.setImageDrawable(icon);
            button.setScaleType(ImageView.ScaleType.CENTER);
            button.setContentDescription(description());
            button.setOnClickListener(v -> {
                if (!showDirect(v.getContext(), v, directViewerMedia(fragment))) {
                    Utils.showToastShort(str("spookd_action_menu_failed"));
                }
            });
            int size = Math.round(48 * context.getResources().getDisplayMetrics().density);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            params.gravity = Gravity.CENTER_VERTICAL;
            row.addView(button, params);
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not add the DM action button", e);
        }
    }

    // The patch replaces the bodies below with reads of the DM viewer's controller.

    /** The DM viewer's header row, or null. Declared Object so the patch-built body always verifies. */
    static Object directViewerHeader(Object fragment) {
        return null;
    }

    /** The `Media` the DM viewer shows, or null. */
    static Object directViewerMedia(Object fragment) {
        return null;
    }

    private static String header(Target target) {
        Long seconds = target.takenAtSeconds;
        if (!Pref.actionButtonShowDate() || seconds == null || seconds <= 0) return null;
        return ExactTime.format(seconds * 1000L, ExactTime.FULL_DATE);
    }

    static boolean applies(Action action, Target target) {
        boolean download = Pref.enableDownload();
        boolean story = target.surface == Surface.STORY;
        boolean direct = target.surface == Surface.DM;
        switch (action) {
            case OPEN_PROFILE:
            case COPY_USERNAME:
                return target.username != null && !target.username.isEmpty();
            case STORY_MENTIONS:
                return story && target.mentions && SettingsStatus.viewStoryMentions;
            case STORY_GHOST_LIST:
                return story && !target.ownStory && StoryGhostList.showMenuItem();
            case STORY_AUTO_SAVE_LIST:
                return story && !target.ownStory && StoryAutoSave.showMenuItem();
            case SPEED_AND_SEEK:
                if (SafeStartup.featuresOff()) return false;
                if (target.longVideo != null) return true;
                if (!target.video) return false;
                return story ? SettingsStatus.storyPlayback
                        : target.surface == Surface.REELS && SettingsStatus.defaultPlaybackSpeed;
            case EXTERNAL_DOWNLOADER:
                return !direct && Pref.downloadWithExternalDownloader();
            case DOWNLOAD_AUDIO:
                return download && (target.audio != null || target.videoAudio);
            case OPEN_AUDIO_PAGE:
            case COPY_AUDIO_LINK:
                return target.audioId != null && !target.audioId.isEmpty();
            case EXPAND:
                return target.longVideo == null && target.item != null;
            case COPY_MEDIA_LINK:
                return target.item != null;
            case COPY_LINK:
                // A DM photo or video has no public link.
                return !direct;
            case COPY_CAPTION:
                return target.caption != null && !target.caption.trim().isEmpty();
            case CHOOSE_QUALITY:
                return download && target.item != null && target.qualities;
            case DOWNLOAD:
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
                return false;
        }
    }

    static void run(Action action, Target target) {
        // Actions that open a dialog keep the story paused until it closes.
        boolean handedOff = false;
        try {
            Activity activity = target.activity;
            if (target.longVideo != null && !target.longVideo.matches(activity, target.session)) return;
            int filenameIndex = target.group == null ? target.position : target.group.currentFilenameIndex(target.position);
            switch (action) {
                case OPEN_PROFILE:
                    PikoUtils.openUrl("instagram://user?username=" + Uri.encode(target.username), true);
                    break;
                case COPY_USERNAME:
                    copy(target.username, "spookd_copied");
                    break;
                case STORY_MENTIONS:
                    ViewStoryMentionsPatch.viewMentions(activity, target.session, target.mediaObject, STORY_MODULE,
                            target.closer());
                    handedOff = true;
                    break;
                case STORY_GHOST_LIST:
                    StoryGhostList.toggleStoryOwner(target.session, target.mediaObject);
                    break;
                case STORY_AUTO_SAVE_LIST:
                    StoryAutoSave.toggleStoryOwner(target.session, target.mediaObject, null);
                    break;
                case SPEED_AND_SEEK:
                    if (target.surface == Surface.STORY) {
                        StoryPlayback.openPanel(str("spookd_speed_and_seek"), activity, StoryButton.currentViewer(),
                                target.mediaObject, target.closer());
                        handedOff = true;
                    } else if (target.longVideo != null) {
                        target.close();
                        target.longVideo.showControls(activity);
                    } else {
                        PlaybackSpeed.openPanel(activity, target.mediaObject);
                    }
                    break;
                case EXTERNAL_DOWNLOADER:
                    DownloadUtils.externalDownloader(target.mediaObject, target.position);
                    break;
                case DOWNLOAD_AUDIO:
                    DownloadUtils.downloadMedia(activity, target.post, target.position, target.position, MediaType.AUDIO,
                            target.hint());
                    break;
                case OPEN_AUDIO_PAGE:
                    PikoUtils.openUrl(AudioPageDownload.audioPageLink(target.audioId), true);
                    break;
                case COPY_AUDIO_LINK:
                    copy(Links.sanitizeSharedUrl(AudioPageDownload.audioPageLink(target.audioId)), "spookd_copied");
                    break;
                case EXPAND:
                    expand(activity, target, target::close);
                    handedOff = true;
                    break;
                case COPY_LINK:
                    if (target.surface == Surface.STORY) {
                        StoryLink.copy(target.session, target.mediaObject, target.reel, null);
                    } else {
                        copy(Links.processSharedUrl(Links.generatePostLink(target.post, target.position)), "spookd_copied");
                    }
                    break;
                case COPY_CAPTION:
                    copy(target.caption, "spookd_copied");
                    break;
                case COPY_MEDIA_LINK:
                    copy(MediaUrls.forViewing(target.item.getMediaLink()), "spookd_copied_media_link");
                    break;
                case DOWNLOAD:
                    DownloadUtils.downloadMedia(activity, target.post, target.position, filenameIndex, MediaType.ANY,
                            target.hint());
                    break;
                case DOWNLOAD_AS_IMAGE:
                    DownloadUtils.downloadMedia(activity, target.post, target.position, filenameIndex, MediaType.IMAGE,
                            target.hint());
                    break;
                case CHOOSE_QUALITY:
                    DownloadUtils.downloadDialogBox(activity, target.post, target.position, target.group, target.closer());
                    handedOff = true;
                    break;
                case SHARE:
                    DownloadUtils.shareMedia(activity, target.post, target.position, target.group, target.hint());
                    break;
                case DOWNLOAD_ALL:
                    DownloadUtils.downloadAllMedia(activity, target.group);
                    break;
                case COPY_ALL_LINKS:
                    copyAllLinks(target.group, target.groupSize);
                    break;
                case SELECT_MEDIA:
                    DownloadSelectionSheet.show(activity, target.group, target.closer());
                    handedOff = true;
                    break;
            }
        } catch (Exception | LinkageError e) {
            handedOff = false;
            Logger.printException(() -> "Action " + action + " failed", e);
            Utils.showToastShort(str("spookd_action_failed", str(action.labelKey())));
        } finally {
            if (!handedOff) target.close();
        }
    }

    private static void copy(String text, String toastKey) {
        if (text == null || text.isEmpty()) throw new IllegalStateException("Nothing to copy");
        InstaUtils.setClipboard(text);
        Utils.showToastShort(str(toastKey));
    }

    private static void copyAllLinks(DownloadMediaGroup group, int size) throws Exception {
        List<String> urls = new ArrayList<>(size);
        for (int index = 0; index < size; index++) urls.add(group.itemAt(index).getMediaLink());
        String links = DownloadSelectionSheet.linkLines(urls);
        if (links.isEmpty()) throw new IllegalStateException("Missing media links");
        InstaUtils.setClipboard(links);
        Utils.showToastShort(str("spookd_copied_media_links", links.split("\n").length));
    }

    /** Shows the item full screen: photos at their largest size with pinch zoom, videos playing. */
    private static void expand(Activity activity, Target target, Runnable onClosed) throws Exception {
        boolean video = target.item.isVideo();
        boolean reel = target.surface == Surface.REELS;
        boolean resume = video && (reel ? SettingsStatus.reelDownloadButton
                : target.surface == Surface.FEED && SettingsStatus.feedDownloadButton)
                && SettingsStatus.defaultPlaybackSpeed && Pref.on(Settings.RESUME_EXPANDED_VIDEOS);
        DownloadUtils.ViewingCopy copy = DownloadUtils.viewingCopy(activity, target.post, target.position,
                target.group, target.hint());
        PlaybackSpeed.ExpandedVideo source = resume ? PlaybackSpeed.expandVideo(reel, target.item.getObject()) : null;
        // A viewer closed before the copy arrived leaves nothing behind.
        // Posts, Reels, stories and DM messages are not stored media, so screenshots stay allowed.
        // Its own threads: waiting for the copy must not hold up the gallery's and vault's viewer loads.
        int startMs = !resume ? -1 : source == null ? 0 : source.startMs;
        VaultViewer.showFor(activity, () -> viewerMedia(copy.call(), video), false, EXPAND_LOADER, startMs, position -> {
            try {
                if (source != null && !activity.isFinishing() && !activity.isDestroyed()
                        && !activity.isChangingConfigurations()
                        && activity.getWindow().getDecorView().getWindowVisibility() == View.VISIBLE) {
                    source.finish(position);
                }
                copy.discard();
            } finally {
                onClosed.run();
            }
        });
    }

    /** Runs on the viewer's loader thread. The copy is unlinked once open, so nothing stays in the cache. */
    private static VaultViewer.Opened viewerMedia(File file, boolean video) throws IOException {
        if (file == null) return null;
        try {
            return new VaultViewer.Opened(new PlainMedia(file), video ? "video" : "photo");
        } finally {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    /** The activity behind {@code view} or its nearest ancestor that has one, or null. */
    static Activity activityAbove(View view) {
        for (View current = view; current != null; ) {
            Activity activity = HomeLongPress.findActivity(current.getContext());
            if (activity != null) return activity;
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return null;
    }
}
