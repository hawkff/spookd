/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.userprofile;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.entity.ProfileInfo;
import app.morphe.extension.crimera.ObjectBrowser;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.entity.InstagramDialogBox;
import app.morphe.extension.instagram.entity.InstagramButton;
import app.morphe.extension.instagram.entity.InstagramButtonStyleEnum;
import app.morphe.extension.shared.ui.Dim;

import com.instagram.igds.components.button.IgdsButton;

public class ProfileMoreOption {
    private static final boolean DEBUG = Pref.spookdDebug();

    public static void moreOptionsDailogueBox(Context context, UserData userData, Callable<String> refreshUrl) {
        try {
            InstagramDialogBox dialog = new InstagramDialogBox(context);

            List<String> options = new ArrayList<>(List.of(
                    "spookd_view_profile_picture",
                    "spookd_copy_username",
                    "spookd_copy_full_name",
                    "spookd_copy_user_id",
                    "spookd_copy_bio",
                    "spookd_copy_links_from_bio"));
            if (DEBUG) options.add("spookd_debug");
            CharSequence[] items = new CharSequence[options.size()];
            for (int i = 0; i < items.length; i++) items[i] = str(options.get(i));

            dialog.addDialogMenuItems(items, (d, which) -> {
                try {
                    String text = null;
                    switch (options.get(which)) {
                        case "spookd_view_profile_picture":
                            ProfilePictureViewer.show(context, userData, refreshUrl);
                            break;
                        case "spookd_copy_username":
                            text = userData.getUsername();
                            break;
                        case "spookd_copy_full_name":
                            text = userData.getFullName();
                            break;
                        case "spookd_copy_user_id":
                            text = userData.getUserId();
                            break;
                        case "spookd_copy_bio":
                            text = userData.getBio();
                            break;
                        case "spookd_copy_links_from_bio":
                            // Links live in the bio as plain text; the profile object
                            // carries no separate list of them.
                            text = linksFrom(userData.getBio());
                            if (text == null) Utils.showToastShort(str("spookd_no_links_in_bio"));
                            break;
                        case "spookd_debug":
                            // Using userData as it will be easier to debug known functions.
                            ObjectBrowser.browseObject(context, userData);
                            break;
                    }

                    if (text != null && !text.isEmpty()) {
                        InstaUtils.setClipboard(text);
                        Utils.showToastShort(str("spookd_copied"));
                    }
                } catch (Exception e) {
                    Logger.printException(() -> "Error at moreOptionsDailogueBox onclick", e);
                    Utils.showToastShort(String.valueOf(e));
                }
            });
            dialog.setTitle(str("spookd_more_profile_options"));
            dialog.setNegativeButton(str("spookd_close"), (d, which) -> d.dismiss());
            dialog.setCancelable(true);
            dialog.setCanceledOnTouchOutside(true);

            dialog.getDialog().show();
        } catch (Exception e) {
            Logger.printException(() -> "Error at moreOptionsDailogueBox", e);
            Utils.showToastShort(String.valueOf(e));
        }
    }

    /**
     * Every link written in a bio, one per line. Instagram stores the bio as plain
     * text, so a URL there is only ever a URL by how it reads — matched loosely on
     * purpose, since most bios write "example.com" without a scheme.
     */
    private static String linksFrom(String bio) {
        if (bio == null || bio.isEmpty()) return null;
        Matcher matcher = BIO_LINK.matcher(bio);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String link = matcher.group();
            if (out.indexOf(link) >= 0) continue; // the same link twice reads as noise
            if (out.length() > 0) out.append('\n');
            out.append(link);
        }
        return out.length() == 0 ? null : out.toString();
    }

    private static final Pattern BIO_LINK = Pattern.compile(
            "(?:https?://)?(?:[\\w-]+\\.)+[a-z]{2,}(?:/[^\\s]*)?",
            Pattern.CASE_INSENSITIVE);

    public static void addProfileMoreOptionsButton(ViewGroup viewGroup, ProfileInfo profileInfo) {
        try {
            UserData userData = profileInfo.getUserData();

            Context context = viewGroup.getContext();
            InstagramButton button = new InstagramButton(context);
            button.setText(str("spookd_more_profile_options"));
            button.setStyle(InstagramButtonStyleEnum.SECONDARY);
            button.setOnClickListener(() ->
                    moreOptionsDailogueBox(context, userData, () -> userData.refreshProfilePictureUrl(profileInfo.getUserSession()))
            );

            int marginPx = Dim.dp12;
            button.setMargins(marginPx, Dim.dp6, marginPx, Dim.dp8);

            IgdsButton igdsButton = button.getIgdsButton();
            viewGroup.addView(igdsButton);
            igdsButton.bringToFront();
            viewGroup.requestLayout();
            viewGroup.invalidate();
        } catch (Exception e) {
            Logger.printException(() -> "Failed to add profile more button: ", e);
        }
    }
}
