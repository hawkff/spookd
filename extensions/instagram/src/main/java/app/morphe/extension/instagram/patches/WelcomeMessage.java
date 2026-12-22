/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;


import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.instagram.entity.InstagramDialogBox;
import app.morphe.extension.instagram.patches.navigation.TabShortcuts;
import app.morphe.extension.instagram.settings.preference.fragments.FragmentHook;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

@SuppressWarnings("unused")
public class WelcomeMessage {

    public static void openWelcomeMessage(Context context) {
        try {
            if (Pref.firstTimeSpookd()) {
                showWelcomeDialog(context);
            }
        } catch (Exception ex) {
            Logger.printException(() -> "openWelcomeMessage failure", ex);
        }
    }

    private static void showWelcomeDialog(Context context) {
        boolean homeLongPress = TabShortcuts.homeOpensSettings();
        InstagramDialogBox dialog = new InstagramDialogBox(context);

        CharSequence[] items = {str("spookd_goto_spookd_settings")};
        dialog.addDialogMenuItems(items, (d, which) -> {
            try {
                if (homeLongPress) {
                    Pref.setFirstTimeSpookd(false);
                    FragmentHook.startSettings();
                } else {
                    PikoUtils.openUrl("instagram://profile", true);
                }
            } catch (Exception e) {
                Logger.printException(() -> "Error at showWelcomeDialog", e);
                Utils.showToastShort(String.valueOf(e));
            }
        });

        dialog.setTitle(str("spookd_welcome_title"));
        dialog.setMessage(str(homeLongPress ? "spookd_welcome_message_home_long_press" : "spookd_welcome_message"));
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        dialog.getDialog().show();
    }
}
