/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.patches.feed;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.content.DialogInterface;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.Logger;

import app.morphe.extension.instagram.patches.download.DownloadUtils;
import app.morphe.extension.instagram.entity.InstagramDialogBox;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.utils.ExactTime;
import app.morphe.extension.instagram.settings.ActivityHook;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.utils.MediaUrls;
import app.morphe.extension.instagram.utils.Pref;

import com.instagram.common.session.UserSession;

public class MoreOptionsPatch {

    public static void postMoreOptions(Context context, UserSession userSession, Object mediaObject, int currentMediaIndex) {
        showOptions(context, userSession, mediaObject, currentMediaIndex, false, null);
    }

    public static void reelMoreOptions(Context context, Object mediaObject, int currentMediaIndex,
                                       DialogInterface.OnDismissListener onDismiss) {
        showOptions(context, null, mediaObject, currentMediaIndex, false, onDismiss);
    }

    public static void storyMoreOptions(Context context, UserSession userSession, Object mediaObject,
                                        DialogInterface.OnDismissListener onDismiss) {
        showOptions(context, userSession, mediaObject, 0, true, onDismiss);
    }

    private static MediaData addMediaOptions(List<String> options, MediaData post, int index) {
        try {
            MediaData current = post.getMediaAt(index);
            boolean video = current.isVideo();
            options.add("spookd_copy_media_link");
            options.add(video ? "spookd_open_video_externally" : "spookd_open_image_externally");
            return current;
        } catch (Exception | LinkageError e) {
            // The caption and author can still be copied when the current item is unavailable.
            Logger.printException(() -> "Could not read media for more options", e);
            return null;
        }
    }

    /** Copies the link of {@code media}, or opens it in the default app. */
    public static void handleMediaOption(Context context, MediaData media, boolean copyLink) {
        try {
            String link = media.getMediaLink();
            if (link != null && !link.isEmpty()) {
                if (copyLink) {
                    InstaUtils.setClipboard(MediaUrls.forViewing(link));
                    Utils.showToastShort(str("spookd_copied_media_link"));
                } else {
                    ActivityHook.openMediaExternally(context, link, media.isVideo());
                }
                return;
            }
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not handle media link", e);
        }
        Utils.showToastShort(str("spookd_media_link_unavailable"));
    }

    private static void showOptions(Context context, UserSession userSession, Object mediaObject,
                                    int currentMediaIndex, boolean story, DialogInterface.OnDismissListener onDismiss) {
        try {
            MediaData mediaData = new MediaData(mediaObject, userSession);
            InstagramDialogBox dialog = new InstagramDialogBox(context);

            List<String> options = new ArrayList<>();
            String postTime = postTime(mediaData);
            if (postTime != null) options.add("spookd_posted_at");
            if (!story) options.add("spookd_copy_post_description");
            options.add("spookd_copy_post_owner_username");
            options.add("spookd_copy_post_owner_fullname");
            MediaData currentMedia = addMediaOptions(options, mediaData, currentMediaIndex);
            if (!story && Pref.enableDownload()) options.add("spookd_download_options");
            CharSequence[] items = new CharSequence[options.size()];
            for (int i = 0; i < items.length; i++) {
                String option = options.get(i);
                items[i] = option.equals("spookd_posted_at") ? str(option, postTime) : str(option);
            }
            boolean[] downloadHandlesDismissal = {false};

            dialog.addDialogMenuItems(items, (d, which) -> {
                try {
                    String stringToCopy = null;
                    UserData owner;
                    switch (options.get(which)) {
                        case "spookd_posted_at":
                            stringToCopy = postTime;
                            break;
                        case "spookd_copy_post_description":
                            stringToCopy = mediaData.getDescriptionText();
                            break;
                        case "spookd_copy_post_owner_username":
                            owner = mediaData.getUserData();
                            stringToCopy = owner == null ? null : owner.getUsername();
                            break;
                        case "spookd_copy_post_owner_fullname":
                            owner = mediaData.getUserData();
                            stringToCopy = owner == null ? null : owner.getFullName();
                            break;
                        case "spookd_copy_media_link":
                            handleMediaOption(context, currentMedia, true);
                            return;
                        case "spookd_open_video_externally":
                        case "spookd_open_image_externally":
                            handleMediaOption(context, currentMedia, false);
                            return;
                        case "spookd_download_options":
                            DownloadUtils.showDownloadOptions(
                                    context, userSession, mediaObject, currentMediaIndex, onDismiss);
                            downloadHandlesDismissal[0] = true;
                            return;
                    }
                    if (stringToCopy != null && !stringToCopy.isEmpty()) {
                        InstaUtils.setClipboard(stringToCopy);
                        Utils.showToastShort(str("spookd_copied"));
                    } else if (story) {
                        Utils.showToastShort(str("spookd_comment_copied_failed"));
                    }
                } catch (Exception e) {
                    Logger.printException(() -> "Could not handle more options selection", e);
                    Utils.showToastShort(str("spookd_post_option_failed"));
                }
            });

            if (onDismiss != null) {
                // The download flow also calls onDismiss if its first dialog fails to open.
                dialog.setOnDismissListener(d -> {
                    if (!downloadHandlesDismissal[0]) onDismiss.onDismiss(d);
                });
            }
            dialog.setTitle(str(story ? "spookd_more_options" : "spookd_post_options"));
            dialog.setNegativeButton(str("spookd_close"), (d, which) -> d.dismiss());
            dialog.setCancelable(true);
            dialog.setCanceledOnTouchOutside(true);

            dialog.getDialog().show();
        } catch (Exception e) {
            Logger.printException(() -> "Could not show more options", e);
            if (onDismiss != null) onDismiss.onDismiss(null);
        }
    }

    /** The local date and time the post was taken, or null when the media has no time. */
    private static String postTime(MediaData mediaData) {
        try {
            Long seconds = mediaData.getTakenAtSeconds();
            return seconds == null || seconds <= 0 ? null : ExactTime.format(seconds * 1000L, ExactTime.FULL_DATE);
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not read the post time", e);
            return null;
        }
    }

}
