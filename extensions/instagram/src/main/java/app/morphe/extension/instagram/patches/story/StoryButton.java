/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/


package app.morphe.extension.instagram.patches.story;

import static app.morphe.extension.instagram.utils.IgStr.str;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.instagram.patches.download.DownloadUtils;
import app.morphe.extension.instagram.patches.StoryPlayback;
import app.morphe.extension.instagram.patches.feed.MoreOptionsPatch;
import app.morphe.extension.crimera.ObjectBrowser;

import com.instagram.common.session.UserSession;
import instagram.features.stories.fragment.ReelViewerFragment;

public class StoryButton {
    private static boolean VIEW_STORY_MENTIONS;
    private static boolean ENABLE_DOWNLOAD;
    private static boolean DEBUG;
    private static WeakReference<Object> menu = new WeakReference<>(null);
    private static String mentionsLabel;

    static{
        VIEW_STORY_MENTIONS = Pref.viewStoryMentions() && SettingsStatus.viewStoryMentions;
        ENABLE_DOWNLOAD = Pref.enableDownload() && SettingsStatus.downloadMedia;
        DEBUG = Pref.spookdDebug();
    }

    /** Start of building a story menu, on the main thread. */
    public static void captureMenu(Object storyMenu) {
        menu = new WeakReference<>(storyMenu);
    }

    public static ArrayList addButtons(ArrayList buttonList){
        if(DEBUG){
            buttonList.add(str("spookd_debug"));
        }
        if(VIEW_STORY_MENTIONS){
            mentionsLabel = mentionsLabel(menu.get());
            buttonList.add(mentionsLabel);
        }
        menu = new WeakReference<>(null);
        if(ENABLE_DOWNLOAD){
            buttonList.add(str("spookd_download_options"));
        }
        if(Pref.downloadWithExternalDownloader()){
            buttonList.add(str("spookd_download_with_external_downloader"));
        }
        if(StoryLink.showMenuItem()){
            buttonList.add(str("spookd_copy_story_link"));
        }
        if(StoryGhostList.showMenuItem()){
            buttonList.add(str("spookd_story_ghost_add"));
        }
        if(StoryAutoSave.showMenuItem()){
            buttonList.add(str("spookd_story_auto_save_toggle"));
        }
        if(StoryPlayback.showMenuItem()){
            buttonList.add(str("spookd_speed_and_seek"));
        }
        if (Pref.moreOptionsOnPost()) {
            buttonList.add(str("spookd_more_options"));
        }

        return buttonList;
    }

    private static boolean isMentions(String label) {
        return label.equals(mentionsLabel) || label.equals(str("spookd_view_story_mentions"));
    }

    public static int storyButtonIcon(String label) {
        String icon;
        if (isMentions(label)) {
            icon = InstagramUi.DRAWABLE_STORY_MENTION_ICON;
        } else if (label.equals(str("spookd_download_options"))) {
            icon = InstagramUi.DRAWABLE_DOWNLOAD_ICON;
        } else if (label.equals(str("spookd_more_options"))) {
            icon = InstagramUi.DRAWABLE_MORE_OPTIONS_ICON;
        } else {
            return 0;
        }
        return ResourceUtils.getIdentifier(ResourceType.DRAWABLE, icon);
    }

    public static boolean storyDialogAction(CharSequence buttonText, Activity activity, UserSession session,
                                            Object mediaObject, Object reel,
                                            DialogInterface.OnDismissListener onDismiss, Object fragment, String moduleName) {
        boolean mentions = isMentions(buttonText.toString());
        boolean download = buttonText.equals(str("spookd_download_options")) || buttonText.equals(str("spookd_category_download_media"));
        boolean moreOptions = buttonText.equals(str("spookd_more_options")) && Pref.moreOptionsOnPost();
        if (!mentions && !download && !moreOptions) {
            if (buttonText.toString().equals(str("spookd_copy_story_link"))) {
                StoryLink.copy(session, mediaObject, reel, onDismiss);
                return true;
            } else if (buttonText.equals(str("spookd_story_ghost_add"))) {
                StoryGhostList.addStoryOwner(session, mediaObject, onDismiss);
                return true;
            } else if (buttonText.equals(str("spookd_story_auto_save_toggle"))) {
                StoryAutoSave.toggleStoryOwner(session, mediaObject, onDismiss);
                return true;
            }
            return false;
        }

        DialogInterface.OnDismissListener close = pauseForDialog(fragment, onDismiss);
        if (mentions) {
            ViewStoryMentionsPatch.viewMentions(activity, session, mediaObject, moduleName, close);
        } else if (moreOptions) {
            MoreOptionsPatch.storyMoreOptions(activity, session, mediaObject, close);
        } else {
            DownloadUtils.showStoryDownloadOptions(activity, session, mediaObject, reel, close);
        }
        return true;
    }

    // Counts the people mentioned in the story's loaded data; the badge is skipped when there are none.
    private static String mentionsLabel(Object storyMenu) {
        try {
            Object media = storyMenu == null ? null : menuMediaNative(storyMenu);
            HashSet<UserData> mentions = media == null ? null : new MediaData(media).getMentionSet();
            if (mentions != null && !mentions.isEmpty()) {
                List<String> userIds = new ArrayList<>();
                for (UserData mention : mentions) userIds.add(mention.getUserId());
                int people = StoryMentionCount.people(userIds);
                if (people > 0) return str("spookd_view_story_mentions_count", people);
            }
        } catch (Throwable throwable) {
            Logger.printException(() -> "Failed to count story mentions", throwable);
        }
        return str("spookd_view_story_mentions");
    }

    // The patch replaces this body with a read of the menu's story media.
    public static Object menuMediaNative(Object storyMenu) {
        return null;
    }

    // The story viewer on screen, kept from its resume until its pause.
    private static WeakReference<ReelViewerFragment> resumedViewer = new WeakReference<>(null);

    /** Called when a story viewer resumes, on the main thread. */
    public static void onViewerResumed(Object viewer) {
        if (viewer instanceof ReelViewerFragment) resumedViewer = new WeakReference<>((ReelViewerFragment) viewer);
    }

    /** Called when a story viewer pauses, on the main thread. */
    public static void onViewerPaused(Object viewer) {
        if (resumedViewer.get() == viewer) resumedViewer = new WeakReference<>(null);
    }

    /** The story viewer on screen, or null. */
    public static Object currentViewer() {
        return resumedViewer.get();
    }

    /**
     * Pauses the story on screen while a spookd menu is open, as the story menu does, and returns what resumes
     * it. Main thread; never throws.
     */
    public static Runnable pauseCurrentViewer() {
        return pause(resumedViewer.get(), viewer -> pauseViewer(viewer, "context_switch"),
                viewer -> resumeViewer(viewer, "resume", false));
    }

    /**
     * Pauses {@code viewer} and returns its resume, which runs once. A failed pause clears the viewer's dialog flag
     * and returns a resume that does nothing; a failed resume still clears it. Native failures are only logged.
     */
    static Runnable pause(ReelViewerFragment viewer, Consumer<ReelViewerFragment> pause,
                          Consumer<ReelViewerFragment> resume) {
        if (viewer == null) return () -> {};
        try {
            viewer.spookdStoryDialogOpen = true;
            pause.accept(viewer);
        } catch (Throwable t) {
            viewer.spookdStoryDialogOpen = false;
            Logger.printException(() -> "Could not pause the story", t);
            return () -> {};
        }
        boolean[] resumed = {false};
        return () -> {
            if (resumed[0]) return;
            resumed[0] = true;
            viewer.spookdStoryDialogOpen = false;
            try {
                resume.accept(viewer);
            } catch (Throwable t) {
                Logger.printException(() -> "Could not resume the story", t);
            }
        };
    }

    /** Pauses the story viewer for a dialog. The returned listener resumes it, or runs {@code onDismiss} instead. */
    public static DialogInterface.OnDismissListener pauseForDialog(
            Object fragment, DialogInterface.OnDismissListener onDismiss) {
        if (!(fragment instanceof ReelViewerFragment)) return onDismiss;
        Runnable resume = pause((ReelViewerFragment) fragment, viewer -> pauseViewer(viewer, "context_switch"),
                viewer -> {
                    if (onDismiss == null) resumeViewer(viewer, "resume", false);
                });
        return dialog -> {
            resume.run();
            if (onDismiss != null) onDismiss.onDismiss(dialog);
        };
    }

    // The patch supplies the viewer's native playback methods.
    private static void pauseViewer(ReelViewerFragment viewer, String reason) {}
    private static void resumeViewer(ReelViewerFragment viewer, String reason, boolean force) {}

    public static boolean storyButtonAction(CharSequence buttonText, Context ctx, Object mediaObject){
        try {
            if (buttonText.equals(str("spookd_debug"))) {
                ObjectBrowser.browseObject(ctx, new MediaData(mediaObject));
                return true;
            } else if (buttonText.equals(str("spookd_download_with_external_downloader"))) {
                DownloadUtils.externalDownloader(mediaObject,0);

                return true;
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Failed storyButtonAction", ex);
        }
        return false;
    }
}
