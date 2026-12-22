/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.patches.comment;

import static app.morphe.extension.instagram.utils.IgStr.str;

import java.util.List;
import android.content.Context;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.ObjectBrowser;
import app.morphe.extension.crimera.legacydownloader.MediaType;

import app.morphe.extension.instagram.entity.CommentData;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.patches.download.DownloadUtils;
import app.morphe.extension.instagram.patches.comment.copyMediaButton.CopyMediaButton;
import app.morphe.extension.instagram.patches.comment.copyTextButton.CopyTextButton;
import app.morphe.extension.instagram.patches.comment.copyTextButton.CopyUsernameButton;
import app.morphe.extension.instagram.patches.comment.debugButton.DebugButton;
import app.morphe.extension.instagram.patches.comment.saveMediaButton.SaveMediaButton;

// Thanks to MyInsta.
@SuppressWarnings("unused")
public class HandleCommentButton {

    public static String getLabel(Context context, int resourceId) {
        // Instagram's downloaded translations can reuse IDs assigned to added spookd strings.
        if (resourceId == CopyUsernameButton.getLabelResourceId()) return str("spookd_copy_username");
        if (resourceId == CopyMediaButton.getLabelResourceId()) return str("spookd_copy_media");
        return context.getString(resourceId);
    }

    public static void addButtons(List list, Object commentObject) {
        try {
            CommentData commentData = new CommentData(commentObject);

            if (Pref.spookdDebug()) {
                list.add(DebugButton.A00);
            }
            if (Pref.commentCopyButton() && commentData.hasText()) {
                list.add(CopyTextButton.A00);
            }
            boolean saveMedia = Pref.commentSaveMediaButton();
            boolean copyMedia = Pref.commentCopyMediaButton();
            // Reading the media is skipped while both media actions are off.
            if ((saveMedia || copyMedia) && commentData.hasMedia()) {
                if (saveMedia) list.add(SaveMediaButton.A00);
                if (copyMedia) list.add(CopyMediaButton.A00);
            }
            if (Pref.commentCopyButton()) {
                String username = username(commentData);
                if (username != null && !username.isEmpty()) {
                    list.add(CopyUsernameButton.A00);
                }
            }
        } catch (Exception e) {
            PikoUtils.logger(e);
        }
    }

    private static String username(CommentData commentData) throws Exception {
        UserData userData = commentData.getCommentUserData();
        return userData != null ? userData.getUsername() : null;
    }

    // return true = Spookd button clicked no need to check Instagram's buttons.
    // return false = Spookd button not clicked, check Instagram's buttons.
    public static boolean checkOnCommentButtonClick(Object button, List list) {
        try {
            if (list.isEmpty()) return false;
            Object commentObject = list.get(0);

            if (button.equals(CopyTextButton.A00)) {
                CommentData commentData = new CommentData(commentObject);
                if (commentData.hasText()) {
                    String commentText = (String) commentData.getText();
                    InstaUtils.setClipboard(commentText);
                    PikoUtils.toast(str("spookd_comment_copied_success"));
                } else {
                    PikoUtils.toast(str("spookd_comment_copied_failed"));
                }
                return true;

            } else if (button.equals(CopyUsernameButton.A00)) {
                String username = username(new CommentData(commentObject));
                if (username != null && !username.isEmpty()) {
                    InstaUtils.setClipboard(username);
                    PikoUtils.toast(str("spookd_copied"));
                } else {
                    PikoUtils.toast(str("spookd_comment_copy_username_failed"));
                }
                return true;

            } else if (button.equals(DebugButton.A00)) {
                ObjectBrowser.browseObject(Utils.getActivity(), new CommentData(commentObject));
                return true;

            } else if (button.equals(CopyMediaButton.A00)) {
                CopyMediaImage.copy(Utils.getContext(), new CommentData(commentObject));
                return true;

            } else if (button.equals(SaveMediaButton.A00)) {
                CommentData commentData = new CommentData(commentObject);
                Context context = Utils.getContext();
                if (commentData.hasGifMedia()) {
                    DownloadUtils.downloadMediaUrl(context, commentData.getGifUrl(), Constants.DEFAULT_GIF_FOLDER,
                            commentData.getGifDownloadName());
                } else if (commentData.hasImageMedia()) {
                    MediaData imageData = commentData.getImageMedia();
                    String userName = commentData.getCommentUserData() != null ? username(commentData)
                            : "comment_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
                    DownloadUtils.downloadCommentMedia(context, imageData, DownloadUtils.getSubfolderName(userName),
                            userName + "_" + imageData.getDownloadFilename(MediaType.ANY));
                }
                return true;
            }

        } catch (Exception e) {
            PikoUtils.logger(e);
            PikoUtils.toast(str("spookd_comment_action_failed"));
            // If exception happens, we need not check Instagram's button.
            return true;
        }
        return false;
    }

}
