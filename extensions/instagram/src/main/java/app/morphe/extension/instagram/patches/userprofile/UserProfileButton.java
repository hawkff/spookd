/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.userprofile;

import android.view.ViewGroup;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ui.Dim;
import app.morphe.extension.instagram.entity.ProfileInfo;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.patches.navigation.NavigationBarPatch;
import app.morphe.extension.instagram.patches.navigation.TabShortcuts;
import app.morphe.extension.instagram.settings.SettingsEntryPoints;

public class UserProfileButton {
    private static final Set<String> userProfileABPref = Pref.userProfileActionBarButtons();
    private static final boolean isSettingsInActionBar =
            userProfileABPref.contains(Constants.AB_SETTINGS_ICON)
                    || Pref.mainFeedActionBarButtons().contains(Constants.AB_SETTINGS_ICON)
                    || Pref.chatActionBarButtons().contains(Constants.AB_SETTINGS_ICON)
                    || Pref.inboxActionBarButtons().contains(Constants.AB_SETTINGS_ICON);

    // Read on every profile build: the tab layout can change without a process restart.
    private static boolean isHomeTabVisible() {
        try {
            return !SettingsStatus.hideNavigationButtons
                    || NavigationBarPatch.loadConfig().visible().contains(NavigationBarPatch.Tab.HOME);
        } catch (Throwable e) {
            SafeHook.logFailure("Failed to read navigation tabs: ", e);
            // Keep the profile button when the layout cannot be read.
            return false;
        }
    }

    public static void addButtons(ViewGroup viewGroup, Object object) {
        try {
            ProfileInfo profileInfo = new ProfileInfo(object);
            Boolean isSelfProfile = profileInfo.isSelfProfile();

            boolean showSettings = !isSettingsInActionBar && isSelfProfile
                    && !(TabShortcuts.homeOpensSettings() && isHomeTabVisible());
            boolean showProfileOptions = !userProfileABPref.contains(Constants.AB_PROFILE_INFO_ICON)
                    && Pref.isMoreOptionsOnProfilePatched();

            if (showSettings){
                SettingsEntryPoints.addSettingsButton(viewGroup, showProfileOptions ? 0 : Dim.dp8);
            }
            if(showProfileOptions){
                ProfileMoreOption.addProfileMoreOptionsButton(viewGroup, profileInfo);
            }
        } catch (Exception e) {
            Logger.printException(() -> "Failed to add spookd button: ", e);
        }

    }
}

