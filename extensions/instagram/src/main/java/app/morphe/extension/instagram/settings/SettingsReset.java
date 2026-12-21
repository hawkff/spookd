/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.instagram.patches.customise.font.FontStorage;
import app.morphe.extension.instagram.patches.dm.InboxLock;
import app.morphe.extension.instagram.patches.focusLock.FocusLock;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

public final class SettingsReset {
    private SettingsReset() {}

    public static void showConfirmationDialog(Context context) {
        if (FocusLock.isActive()) {
            PikoUtils.toast(str("spookd_focus_lock_blocked_action"));
            return;
        }
        // A reset would also turn Inbox lock off, so it has to be confirmed first while the lock is up.
        if (InboxLock.mustConfirmToDisable() && context instanceof Activity) {
            InboxLock.confirmIfLocked((Activity) context, () -> showConfirmationDialog(context), null);
            return;
        }
        new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(context))
                .setTitle(str("spookd_reset_pref_confirm"))
                .setNegativeButton(str("spookd_cancel"), null)
                .setPositiveButton(
                        str("spookd_ok"),
                        (dialogInterface, which) -> SafeStartup.runSave(SettingsReset::resetSettings)
                )
                .show();
    }

    /** Background thread: clears the settings, flag choices and Disable all, then restarts. */
    private static void resetSettings() {
        // The font file lives outside the preferences, so a reset removes it separately.
        FontStorage.delete();
        if (Pref.clearAllPreferences()) {
            PikoUtils.toast(str("spookd_reset_pref_success"));
            InstaUtils.restartApp(Utils.getContext());
        } else {
            PikoUtils.toast(str("spookd_reset_pref_failed"));
        }
    }
}
