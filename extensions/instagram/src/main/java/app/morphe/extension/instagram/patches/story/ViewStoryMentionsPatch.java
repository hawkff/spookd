/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/

package app.morphe.extension.instagram.patches.story;

import static app.morphe.extension.instagram.utils.IgStr.str;

import java.util.HashSet;
import java.util.ArrayList;
import android.app.Activity;
import android.content.DialogInterface;
import android.view.View;

import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.entity.MediaData;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.crimera.PikoUtils;

import com.instagram.igds.components.peoplecell.IgdsPeopleCell;
import com.instagram.common.session.UserSession;
import com.instagram.common.typedurl.ImageUrl;
import app.morphe.extension.instagram.utils.InstaUtils;

public class ViewStoryMentionsPatch {

    public static void viewMentions(Activity activity, UserSession session, Object mediaObject, String moduleName,
                                    DialogInterface.OnDismissListener onDismiss){
        try {
            HashSet<UserData> mentionSet = new MediaData(mediaObject).getMentionSet();

            ArrayList<IgdsPeopleCell> peopleCells = new ArrayList<>();
            if(mentionSet!=null) {
                mentionSet.forEach(userData -> {
                    try {
                        String fullName = userData.getFullName();
                        String username = userData.getUsername();
                        String userId = userData.getUserId();
                        boolean isVerified = Boolean.TRUE.equals(userData.isVerified());

                        IgdsPeopleCell cell = new IgdsPeopleCell(activity);
                        View.OnClickListener openProfile = v ->
                                openProfile(activity, session, userId, "reel_viewer_go_to_profile", moduleName);

                        setPrimaryText(cell, fullName, isVerified);
                        setSupportingText(cell, username);
                        try {
                            ImageUrl avatar = userData.getLowResProfilePicture();
                            if (avatar != null) setProfileImage(cell, avatar, openProfile);
                        } catch (Exception ignored) {
                            // A missing avatar should not hide the mention or its profile link.
                        }
                        cell.setOnClickListener(openProfile);
                        if (username != null && !username.isEmpty()) {
                            View.OnLongClickListener copy = v -> copyUsername(username);
                            cell.setOnLongClickListener(copy);
                            // The avatar has its own tap listener, so it takes its own touches.
                            Object avatar = cell.getImageView();
                            if (avatar instanceof View) ((View) avatar).setOnLongClickListener(copy);
                        }

                        peopleCells.add(cell);
                    } catch (Exception ex){
                            Logger.printException(() -> "Failed story mention user extraction", ex);
                            PikoUtils.logger(ex);
                    }
                });
            }
            PeopleCellDialogBox.showPeopleDialog(activity, peopleCells, onDismiss);

        } catch (Exception ex){
            Logger.printException(() -> "Failed viewMentions", ex);
            PikoUtils.logger(ex);
            if (onDismiss != null) onDismiss.onDismiss(null);
        }
    }

    /** Holding a row of the mentions dialog, on the main thread. */
    private static boolean copyUsername(String username) {
        try {
            InstaUtils.setClipboard("@" + username);
            Utils.showToastShort(str("spookd_username_copied", username));
            return true;
        } catch (Exception ex) {
            Logger.printException(() -> "Failed to copy a mentioned username", ex);
            return false;
        }
    }

    // The patch injects calls to the native methods resolved from the target apk.
    private static void openProfile(Activity activity, UserSession session, String userId,
                                    String entryPoint, String moduleName) {}

    private static void setPrimaryText(IgdsPeopleCell cell, CharSequence text, boolean verified) {}

    private static void setSupportingText(IgdsPeopleCell cell, CharSequence text) {}

    private static void setProfileImage(IgdsPeopleCell cell, ImageUrl image, View.OnClickListener listener) {}
}
