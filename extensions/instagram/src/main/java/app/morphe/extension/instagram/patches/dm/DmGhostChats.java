/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;

import java.util.List;
import java.util.Map;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.story.StoryUserList;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import com.instagram.common.session.UserSession;
import com.instagram.model.direct.DirectThreadKey;

/**
 * The chats View DMs anonymously covers: all, all but the chosen ones, or only the chosen ones. Chats are chosen
 * from their long-press menu in the inbox and kept under the account id, so each account has its own list.
 */
@SuppressWarnings("unused")
public final class DmGhostChats {
    static final String MODE_EVERYONE = "everyone";
    static final String MODE_EXCEPT_LISTED = "except_listed";
    static final String MODE_ONLY_LISTED = "only_listed";
    /**
     * The buttons the entry borrows in the chat menu. The debug entry comes first because Pin recipients
     * borrows the other two, so both entries fit next to a native one; if a press were not caught, these only open a
     * debug note, details or a replay.
     */
    static final String[] MENU_BUTTONS = {"THREAD_LEVEL_DEBUG", "DETAILS", "REPLAY_VISUAL_MESSAGE"};
    private static final ChatMenuEntry menuEntry = new ChatMenuEntry();
    private static String menuTitle;

    private DmGhostChats() { }

    /** Start of Instagram's DM seen request, on its thread: true keeps the receipt back. */
    public static boolean blocksSeen(UserSession session, Object request, String threadId) {
        try {
            boolean blocked = Pref.viewDmAnonymously(HiddenChats.accountId(session), threadId);
            return KeepSeenLocally.blocksRequest(blocked, blocked && Pref.keepSeenLocally());
        } catch (Throwable t) {
            Logger.printException(() -> "DmGhostChats.blocksSeen failed", t);
            return KeepSeenLocally.blocksRequest(Pref.viewDmAnonymously(), false);
        }
    }

    /** Whether the mode keeps the seen receipt of a chat back; an unknown account or chat always stays anonymous. */
    public static boolean appliesTo(String mode, String account, String threadId) {
        if (threadId == null || account == null || account.isEmpty()
                || !(MODE_EXCEPT_LISTED.equals(mode) || MODE_ONLY_LISTED.equals(mode))) {
            return true;
        }
        return appliesTo(mode, threadId, StoryUserList.DM_GHOST.all(account));
    }

    static boolean appliesTo(String mode, String threadId, Map<String, String> listed) {
        if (threadId == null) return true;
        if (MODE_EXCEPT_LISTED.equals(mode)) return !listed.containsKey(threadId);
        if (MODE_ONLY_LISTED.equals(mode)) return listed.containsKey(threadId);
        return true;
    }

    /** Whether {@code button} is the one this added to the menu opened last, so other handlers leave its press alone. */
    public static boolean ownsMenuButton(String button) {
        return menuEntry.owns(button);
    }

    /** Called on the main thread when a chat's menu opens, with the title it shows; returns the buttons with the entry added. */
    @SuppressWarnings("rawtypes")
    public static List menuOpening(List buttons, Object menu, Object threadKey, String title) {
        menuEntry.reset();
        try {
            if (!SettingsStatus.dmGhostChats || !Pref.viewDmAnonymously() || buttons == null || buttons.isEmpty()
                    || menu == null || !(threadKey instanceof DirectThreadKey)) {
                return buttons;
            }
            String chat = ((DirectThreadKey) threadKey).A00;
            String account = HiddenChats.accountId(HiddenChats.sessionOf(menu));
            if (chat == null || account == null) return buttons;

            menuTitle = title;
            return menuEntry.addTo(buttons, !StoryUserList.DM_GHOST.all(account).containsKey(chat), MENU_BUTTONS);
        } catch (Throwable t) {
            Logger.printException(() -> "DmGhostChats.menuOpening failed", t);
        }
        return buttons;
    }

    /** Called on the main thread with the labels Instagram made for the menu's buttons; names the added one. */
    @SuppressWarnings("rawtypes")
    public static String[] menuLabels(List buttons, String[] labels) {
        return menuEntry.label(buttons, labels, "spookd_dm_ghost_choose", "spookd_dm_ghost_unchoose");
    }

    /** Called on the main thread when a chat menu button is pressed; true when it was the added one, so nothing else handles it. */
    public static boolean onMenuButton(Object session, Object button, Object threadKey) {
        try {
            if (!menuEntry.owns(button)) return false;
            String account = HiddenChats.accountId(session);
            if (account == null || !(threadKey instanceof DirectThreadKey)) return false;
            String chat = ((DirectThreadKey) threadKey).A00;
            if (chat == null) return false;
            menuEntry.reset();
            if (menuEntry.adds()) {
                StoryUserList.DM_GHOST.add(account, chat, menuTitle == null || menuTitle.isEmpty() ? chat : menuTitle);
            } else {
                StoryUserList.DM_GHOST.remove(account, chat);
            }
            PikoUtils.toast(str(menuEntry.adds() ? "spookd_dm_ghost_chosen" : "spookd_dm_ghost_unchosen"));
            return true;
        } catch (Throwable t) {
            Logger.printException(() -> "DmGhostChats.onMenuButton failed", t);
            return false;
        }
    }

    /** The list screen in the Ghost settings, for the account whose settings are shown: tap a chat to remove it. */
    public static void showList(Context context) {
        StoryUserList.DM_GHOST.showList(context, SharedPref.getStringPref(AccountSettings.OWNER_KEY, ""));
    }
}
