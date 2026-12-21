/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.patches.feed;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.os.Build;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.Logger;

import app.morphe.extension.instagram.patches.download.DownloadUtils;
import app.morphe.extension.instagram.entity.InstagramDialogBox;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.utils.ExactTime;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.utils.Pref;

import com.instagram.common.session.UserSession;

public class MoreOptionsOnPostPatch {

    public static void postMoreOptions(Context context,  UserSession userSession, Object mediaObject, int currentMediaIndex) {
        try {
            MediaData mediaData = new MediaData(mediaObject, userSession);

            InstagramDialogBox dialog = new InstagramDialogBox(context);

            ArrayList<String> options = new ArrayList<>();

            String postTime = postTime(mediaData);
            String postTimeOption = postTime == null ? null : str("spookd_posted_at", postTime);
            if (postTimeOption != null) options.add(postTimeOption);
            options.add(str("spookd_copy_post_description"));
            options.add(str("spookd_copy_post_owner_username"));
            options.add(str("spookd_copy_post_owner_fullname"));
            if (Pref.enableDownload()) {
                options.add(str("spookd_download_options"));
            }
            CharSequence[] items = options.toArray(new CharSequence[0]);

            dialog.addDialogMenuItems(items, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    try {
                        // Doing like this because options are dynamic.
                        String selectedOption = options.get(which);
                        String stringToCopy = null;

                        if (selectedOption.equals(postTimeOption)) {
                            stringToCopy = postTime;

                        } else if (selectedOption.equals(str("spookd_copy_post_description"))) {
                            stringToCopy = mediaData.getDescriptionText();

                        } else if (selectedOption.equals(str("spookd_copy_post_owner_username"))) {
                            UserData userData = mediaData.getUserData();
                            stringToCopy = userData.getUsername();

                        } else if (selectedOption.equals(str("spookd_copy_post_owner_fullname"))) {
                            UserData userData = mediaData.getUserData();
                            stringToCopy = userData.getFullName();

                        } else if (Pref.enableDownload() && selectedOption.equals(str("spookd_download_options"))) {
                            DownloadUtils.showDownloadOptions(context, userSession, mediaObject, currentMediaIndex);

                        }
                        if (stringToCopy != null && stringToCopy.length() > 0) {
                            InstaUtils.setClipboard(stringToCopy);
                            Utils.showToastShort(str("spookd_copied"));
                        }
                    } catch (Exception e) {
                        Logger.printException(() -> "Error at postMoreOptions addDialogMenuItems", e);
                        Utils.showToastShort(str("spookd_post_option_failed"));
                    }
                }
            });

            dialog.setTitle(str("spookd_post_options"));
            dialog.setNegativeButton(str("spookd_close"), (d, which) -> d.dismiss());
            dialog.setCancelable(true);
            dialog.setCanceledOnTouchOutside(true);

            Dialog dlg = dialog.getDialog();
            dlg.show();


        } catch (Exception e) {
            Logger.printException(() -> "postMoreOptions failure", e);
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
