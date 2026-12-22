/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.AlertDialog;
import android.content.Context;

import java.util.Locale;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.CopiedLink;
import app.morphe.extension.instagram.patches.story.StoryUserList;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** Hides the one-to-one chat with someone given by @username, for the account whose settings are shown. */
public final class HiddenChatsAdd {
    private HiddenChatsAdd() { }

    /** Main thread, from the Hidden chats settings: asks for an @username and hides that person's chat once it is seen. */
    public static void show(Context context) {
        try {
            StoryUserList.personDialog(context, "spookd_hidden_chats_add", "spookd_hidden_chats_add_hint", null,
                    text -> add(context, text)).show();
        } catch (Throwable t) {
            Logger.printException(() -> "HiddenChatsAdd.show failed", t);
        }
    }

    /** True when the entry was handled and the dialog can close; a toast or a question says what happened. */
    private static boolean add(Context context, CharSequence text) {
        String username = username(text);
        if (username == null) {
            Utils.showToastShort(str("spookd_hidden_chats_add_invalid"));
            return false;
        }
        String account = SharedPref.getStringPref(AccountSettings.OWNER_KEY, "");
        String person = StoryUserList.cachedUserId(username);
        if (person == null || account.isEmpty()) {
            Utils.showToastShort(str("spookd_add_by_link_not_loaded"));
            return false;
        }
        if (person.equals(account)) {
            Utils.showToastShort(str("spookd_hidden_chats_add_invalid"));
            return false;
        }
        boolean added = HiddenChatsPref.addPerson(account, person);
        if (!added && HiddenChatsPref.isPendingPerson(HiddenChatsPref.hiddenUsers(account), person)) {
            offerRemoval(context, account, person, username);
            return true;
        }
        if (added) {
            HiddenChats.hidePendingInLastInbox(account);
            HiddenChats.refresh(account);
        }
        Utils.showToastShort(str(added ? "spookd_hidden_chats_add_added" : "spookd_hidden_chats_add_already", username));
        return true;
    }

    /** Asks whether to stop hiding the chat of someone added by @username whose chat has not shown up yet. */
    private static void offerRemoval(Context context, String account, String person, String username) {
        new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(context))
                .setMessage(str("spookd_hidden_chats_add_pending", username))
                .setNegativeButton(str("spookd_cancel"), null)
                .setPositiveButton(str("spookd_hidden_chats_add_stop"), (shown, which) -> {
                    try {
                        HiddenChatsPref.removePerson(account, person);
                        Utils.showToastShort(str("spookd_hidden_chats_add_removed", username));
                    } catch (Throwable t) {
                        Logger.printException(() -> "HiddenChatsAdd.offerRemoval failed", t);
                    }
                })
                .show();
    }

    /** The lowercased username of an @username or a bare username; null for anything else. */
    static String username(CharSequence text) {
        if (text == null) return null;
        String value = text.toString().trim();
        if (!value.startsWith("@")) value = "@" + value;
        // A valid @username is the only entry starting with @ that becomes a link.
        return CopiedLink.toUrl(value) == null ? null : value.substring(1).toLowerCase(Locale.ROOT);
    }
}
