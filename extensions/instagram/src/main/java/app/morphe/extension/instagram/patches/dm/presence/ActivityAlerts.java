/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm.presence;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.confirm.CapturedAccountAction;
import app.morphe.extension.instagram.patches.dm.ChatMenuEntry;
import app.morphe.extension.instagram.patches.dm.HiddenChatsPref;
import app.morphe.extension.instagram.patches.dm.InboxLock;
import app.morphe.extension.instagram.patches.story.StoryUserList;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.ActivityHook;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import com.instagram.common.session.UserSession;
import com.instagram.model.direct.DirectThreadKey;

/**
 * Local notifications, while Instagram runs, when people chosen from their chat's menu in the inbox come online, go
 * offline, type to you or read your message. Only what Instagram already receives is read; nothing is sent. Each
 * account has its own list, keyed by {@link #entry}.
 */
@SuppressWarnings("unused")
public final class ActivityAlerts {
    static final String CHANNEL_ID = "spookd_activity";
    // A presence toggle this soon after the last one is ignored; typing and reads notify once per person per chat.
    static final long QUIET_MS = 2 * 60 * 1000L;
    // A receipt read longer ago than this arrived late, synced after the app was away.
    static final long STALE_READ_MS = 5 * 60 * 1000L;
    // Pressing these in the chat menu does nothing in Instagram, and no other entry borrows them.
    static final String[] MENU_BUTTONS = {"LAUNCH_INTEROP_UPGRADE_FLOW", "MUTE_NOTIFICATIONS"};
    static final Tracker TRACKER = new Tracker();
    private static final ChatMenuEntry menuEntry = new ChatMenuEntry();
    // The list entry and title of the chat whose menu opened last.
    private static String menuPerson;
    private static String menuTitle;

    private ActivityAlerts() { }

    /** What is known about each listed person in this process; called from Instagram's realtime and presence threads. */
    static final class Tracker {
        private final Map<String, Boolean> active = new HashMap<>();
        private final Map<String, Long> changedAt = new HashMap<>();
        private final Map<String, Long> notifiedAt = new HashMap<>();
        private final Set<String> typing = new HashSet<>();
        private final Map<String, Long> lastRead = new HashMap<>();

        /**
         * Whether the person's presence changed in a way worth a notification. {@code nowActive} is null when Instagram
         * has no presence for them, which only ends a known active state. The first state known is not a change.
         */
        synchronized boolean changed(String person, Boolean nowActive, long now) {
            Boolean before = active.get(person);
            if (nowActive == null) {
                if (!Boolean.TRUE.equals(before)) return false;
                nowActive = false;
            }
            active.put(person, nowActive);
            if (before == null || before.equals(nowActive)) return false;
            Long last = changedAt.put(person, now);
            return last == null || now - last >= QUIET_MS;
        }

        /** Reset the session baseline, but keep unexpired cooldowns across account switches. */
        synchronized void forget(String prefix, long now) {
            active.keySet().removeIf(person -> person.startsWith(prefix));
            changedAt.entrySet().removeIf(entry -> now - entry.getValue() >= QUIET_MS);
            notifiedAt.entrySet().removeIf(entry -> now - entry.getValue() >= QUIET_MS);
            typing.removeIf(key -> key.startsWith(prefix));
            lastRead.keySet().removeIf(key -> key.startsWith(prefix));
        }

        // The store refreshes the same indicator until a stop or its ten-second timer clears it.
        synchronized boolean startedTyping(String key, boolean active) {
            if (active) return typing.add(key);
            typing.remove(key);
            return false;
        }

        synchronized boolean newRead(String key, long readAt, boolean ownMessage) {
            if (!ownMessage) return false;
            Long previous = lastRead.get(key);
            if (previous != null && readAt <= previous) return false;
            lastRead.put(key, readAt);
            return true;
        }

        /** Whether a typing or read notification for {@code key} is due: at most one per {@link #QUIET_MS}. */
        synchronized boolean due(String key, long now) {
            Long last = notifiedAt.get(key);
            if (last != null && now - last < QUIET_MS) return false;
            notifiedAt.put(key, now);
            return true;
        }
    }

    /**
     * Start of Instagram's presence store notifying its listeners, on the thread that updated it and under the store's
     * lock: the presence states of everyone Instagram knows, by user id. Every update passes the store's own map, an
     * empty one included; the session ending passes a different, empty map.
     */
    @SuppressWarnings("rawtypes")
    public static void onPresence(Object session, Map presences, Map storeMap) {
        try {
            if (presences == null || !(session instanceof UserSession)) return;
            String account = nonEmpty(((UserSession) session).getUserId());
            if (account == null) return;
            if (presences != storeMap) {
                TRACKER.forget(CHANNEL_ID + ":" + account + ":", SystemClock.elapsedRealtime());
                return;
            }
            boolean online = Pref.activityAlert(Settings.ACTIVITY_ALERT_ONLINE);
            boolean offline = Pref.activityAlert(Settings.ACTIVITY_ALERT_OFFLINE);
            if (!online && !offline) return;
            long now = SystemClock.elapsedRealtime();
            for (String person : StoryUserList.ACTIVITY_ALERTS.all(account).keySet()) {
                String user = userOf(person);
                if (user == null || user.equals(account)) continue;
                Object presence = presences.get(user);
                Boolean active = presence == null ? null : presenceActive(presence);
                if (!TRACKER.changed(tag(account, user), active, now)) continue;
                boolean cameOnline = Boolean.TRUE.equals(active);
                if (cameOnline ? online : offline) {
                    post(account, person, chatOf(person),
                            cameOnline ? Settings.ACTIVITY_ALERT_ONLINE : Settings.ACTIVITY_ALERT_OFFLINE, null, 0);
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.onPresence failed", t);
        }
    }

    // 458 uses this set in both the chat and inbox indicator lists (0ACD.A00).
    static boolean typingIndicator(int activity) {
        return activity == -100 || activity == 1 || activity == 2 || activity == 5 || activity == 6 || activity == 7;
    }

    /** Start of Instagram's typing indicator update, on its realtime or timer thread. */
    public static void onTyping(UserSession session, Object thread, Object sender, int activity) {
        try {
            if (session == null || thread == null || sender == null) return;
            String account = session.getUserId();
            String user = pairId(sender);
            String chat = pairId(thread);
            if (account == null || user == null || chat == null || user.equals(account)) return;
            String key = tag(account, user, chat);
            if (!typingIndicator(activity)) {
                TRACKER.startedTyping(key, false);
                return;
            }
            if (!Pref.activityAlert(Settings.ACTIVITY_ALERT_TYPING) || !account.equals(currentAccount())) return;
            String person = listedPerson(StoryUserList.ACTIVITY_ALERTS.all(account), user, chat);
            if (person != null && TRACKER.startedTyping(key, true)) {
                post(account, person, chat, Settings.ACTIVITY_ALERT_TYPING, null, 0);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.onTyping failed", t);
        }
    }

    /** The receipt applicator supplies the receiving account, unlike the receipt itself. */
    public static void onReadReceipt(String account, String reader, String readAtMs, String chat, String message) {
        try {
            if (!Pref.activityAlert(Settings.ACTIVITY_ALERT_READ) || !recent(readAtMs, System.currentTimeMillis())
                    || account == null || !account.equals(currentAccount()) || account.equals(reader)) return;
            String person = listedPerson(StoryUserList.ACTIVITY_ALERTS.all(account), reader, chat);
            if (person != null) {
                post(account, person, chat, Settings.ACTIVITY_ALERT_READ, message, Long.parseLong(readAtMs));
            }
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.onReadReceipt failed", t);
        }
    }

    /** Instagram's wait before its next active status refresh, on the main or its presence thread; the chosen one instead. */
    public static long presenceRefreshMs(long instagramMs) {
        try {
            return refreshMs(Pref.presenceRefreshMinutes(), instagramMs);
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.presenceRefreshMs failed", t);
            return instagramMs;
        }
    }

    // Only the offered choices count; anything else, such as an imported value, keeps Instagram's wait.
    static long refreshMs(String minutes, long instagramMs) {
        if ("1".equals(minutes) || "5".equals(minutes) || "15".equals(minutes)) {
            return Long.parseLong(minutes) * 60 * 1000L;
        }
        return instagramMs;
    }

    static boolean recent(String readAtMs, long now) {
        if (readAtMs == null) return false;
        try {
            long readAt = Long.parseLong(readAtMs);
            return readAt >= now - STALE_READ_MS && readAt <= now + 5_000L;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // The patch replaces this body with a read of whether Instagram's presence state says the person is active.
    public static boolean presenceActive(Object presence) {
        return false;
    }

    // The patch replaces this body with a read of the user or chat id that Instagram's id pair holds.
    public static String pairId(Object pair) {
        return null;
    }

    // Replaced at patch time with reads from the receiving account's Direct store.
    private static Object cachedThread(UserSession session, String chat) { return null; }
    private static int lockState(Object thread) { return -1; }
    private static boolean muted(Object thread) { return false; }
    private static boolean group(Object thread) { return false; }
    private static String groupTitle(Object thread) { return null; }
    private static String messageSender(UserSession session, Object thread, String message) { return null; }

    // People are still chosen in their one-to-one chat. Only a verified group can use a different thread.
    static String listedPerson(Map<String, String> people, String user, String chat) {
        if (nonEmpty(user) == null || nonEmpty(chat) == null) return null;
        String exact = entry(user, chat);
        if (people.containsKey(exact)) return exact;
        for (String person : people.keySet()) {
            if (user.equals(userOf(person)) && !chatOf(person).isEmpty()) return person;
        }
        return null;
    }

    static boolean canNotify(int lockState, boolean muted) {
        return lockState == 0 && !muted;
    }

    private static void post(String account, String person, String chat, BooleanSetting kind, String message, long readAt) {
        String direct = chatOf(person);
        String user = userOf(person);
        if (direct.isEmpty()) return;
        // A cache miss can take the store monitor. Never do this on the UI or under the presence lock.
        Utils.runOnBackgroundThread(() -> {
            try {
                UserSession session = (UserSession) CapturedAccountAction.currentSession();
                if (session == null || !sameOwner(account, session.getUserId(), currentAccount())
                        || hidden(account, user, chat, direct)) return;
                Object oneToOne = cachedThread(session, direct);
                if (oneToOne == null || !canNotify(lockState(oneToOne), muted(oneToOne)) || group(oneToOne)) return;
                boolean inGroup = !direct.equals(chat);
                Object thread = inGroup ? cachedThread(session, chat) : oneToOne;
                if (inGroup && (thread == null || !canNotify(lockState(thread), muted(thread)) || !group(thread))) return;
                if (kind == Settings.ACTIVITY_ALERT_READ) {
                    String sender = nonEmpty(message) == null ? null : messageSender(session, thread, message);
                    if (!TRACKER.newRead(tag(account, user, chat), readAt, readOfOwnMessage(account, inGroup, sender))) return;
                }
                String title = inGroup ? nonEmpty(groupTitle(thread)) : null;
                String text;
                if (kind == Settings.ACTIVITY_ALERT_ONLINE) text = str("spookd_activity_came_online");
                else if (kind == Settings.ACTIVITY_ALERT_OFFLINE) text = str("spookd_activity_went_offline");
                else if (inGroup) text = str(kind == Settings.ACTIVITY_ALERT_TYPING
                        ? "spookd_activity_group_typing" : "spookd_activity_group_read",
                        title == null ? str("spookd_activity_group") : title);
                else text = str(kind == Settings.ACTIVITY_ALERT_TYPING ? "spookd_activity_typing" : "spookd_activity_read");
                Utils.runOnMainThread(() -> show(session, account, person, chat, text, kind));
            } catch (Throwable t) {
                Logger.printException(() -> "ActivityAlerts thread lookup failed", t);
            }
        });
    }

    // A group receipt can refer to somebody else's message. Require an exact cached sender there.
    static boolean readOfOwnMessage(String account, boolean inGroup, String sender) {
        return sender == null ? !inGroup : account.equals(sender);
    }

    private static void show(UserSession session, String account, String person, String chat, String text, BooleanSetting kind) {
        try {
            String user = userOf(person);
            if (session != CapturedAccountAction.currentSession() || !account.equals(currentAccount())
                    || !Pref.activityAlert(kind) || hidden(account, user, chat, chatOf(person))) return;
            String name = StoryUserList.ACTIVITY_ALERTS.all(account).get(person);
            if (name == null) return;
            String tag = tag(account, user, chat);
            if ((kind == Settings.ACTIVITY_ALERT_TYPING || kind == Settings.ACTIVITY_ALERT_READ)
                    && !TRACKER.due(tag + ":" + kind.key, SystemClock.elapsedRealtime())) return;
            Context context = Utils.getContext();
            NotificationManager manager = context == null ? null
                    : (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, str("spookd_activity_channel"),
                    NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription(str("spookd_activity_channel_desc"));
            manager.createNotificationChannel(channel);

            Intent open = tapIntent(context, account, person, chat);
            PendingIntent tap = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE);
            int icon = context.getApplicationInfo().icon;
            Notification notification = new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(icon != 0 ? icon : android.R.drawable.ic_dialog_info)
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setContentTitle(name == null || name.isEmpty() ? user : name)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(tap)
                    .build();
            manager.notify(tag, 0, InboxLock.hideNotification(notification));
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts notification failed", t);
        }
    }

    // Extras alone do not distinguish PendingIntents. Include the owner and destination in the private intent's data.
    static Intent tapIntent(Context context, String account, String person, String chat) {
        Uri target = new Uri.Builder().scheme("spookd-activity").authority("chat")
                .appendPath(account).appendPath(person).appendPath(chat).build();
        return ActivityHook.createActivityAlertIntent(context).setData(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static Intent chatIntent(Context context, Uri target, UserSession session) {
        if (!InboxLock.allowsChatAccess() || session == null || target == null || !"spookd-activity".equals(target.getScheme())
                || !"chat".equals(target.getAuthority())) return null;
        List<String> parts = target.getPathSegments();
        if (parts.size() != 3) return null;
        String account = parts.get(0);
        String person = parts.get(1);
        String chat = parts.get(2);
        if (!sameOwner(account, session.getUserId(), currentAccount()) || userOf(person) == null
                || !StoryUserList.ACTIVITY_ALERTS.all(account).containsKey(person)
                || hidden(account, userOf(person), chat, chatOf(person))) return null;
        Uri link = Uri.parse("instagram://direct-thread").buildUpon().appendQueryParameter("thread_id", chat).build();
        return new Intent(Intent.ACTION_VIEW, link).setPackage(context.getPackageName());
    }

    /** Called by the private modal after Inbox lock has been satisfied, including on a cold start. */
    public static void openChat(Activity activity, Intent intent) {
        try {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            Intent open = chatIntent(activity, intent.getData(), (UserSession) CapturedAccountAction.currentSession());
            if (open != null) activity.startActivity(open);
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts could not open chat", t);
        } finally {
            activity.finish();
        }
    }

    static boolean sameOwner(String account, String live, String settings) {
        return nonEmpty(account) != null && account.equals(live) && account.equals(settings);
    }

    /** Called on the main thread when a chat's menu opens, with the title it shows; adds the entry for one-to-one chats. */
    @SuppressWarnings("rawtypes")
    public static List menuOpening(List buttons, Object threadKey, String title) {
        menuEntry.reset();
        try {
            if (!anyAlertOn() || buttons == null || buttons.isEmpty() || !(threadKey instanceof DirectThreadKey)) {
                return buttons;
            }
            DirectThreadKey key = (DirectThreadKey) threadKey;
            String account = currentAccount();
            String user = otherUser(key.A02, account);
            if (account == null || user == null || key.A00 == null) return buttons;

            menuPerson = entry(user, key.A00);
            menuTitle = title == null || title.isEmpty() ? user : title;
            boolean adds = !StoryUserList.ACTIVITY_ALERTS.all(account).containsKey(menuPerson);
            return menuEntry.addTo(buttons, adds, MENU_BUTTONS);
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.menuOpening failed", t);
        }
        return buttons;
    }

    /** Called on the main thread with the labels Instagram made for the menu's buttons; names the added one. */
    @SuppressWarnings("rawtypes")
    public static String[] menuLabels(List buttons, String[] labels) {
        return menuEntry.label(buttons, labels, "spookd_activity_alert_add", "spookd_activity_alert_remove");
    }

    /** Called on the main thread when a chat menu button is pressed; true when it was the added one, so nothing else handles it. */
    public static boolean onMenuButton(Object session, Object button) {
        try {
            if (!menuEntry.owns(button)) return false;
            String account = session instanceof UserSession ? nonEmpty(((UserSession) session).getUserId()) : null;
            if (account == null || menuPerson == null) return false;
            menuEntry.reset();
            if (menuEntry.adds()) {
                StoryUserList.ACTIVITY_ALERTS.add(account, menuPerson, menuTitle);
            } else {
                StoryUserList.ACTIVITY_ALERTS.remove(account, menuPerson);
            }
            PikoUtils.toast(str(menuEntry.adds() ? "spookd_activity_alert_added" : "spookd_activity_alert_removed"));
            return true;
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.onMenuButton failed", t);
            return false;
        }
    }

    /** The list screen in the DM settings, for the account whose settings are shown: tap a person to remove them. */
    public static void showList(Context context) {
        StoryUserList.ACTIVITY_ALERTS.showList(context, SharedPref.getStringPref(AccountSettings.OWNER_KEY, ""));
    }

    /** Called when Instagram sets its current session, on that thread; removes the other accounts' notifications. */
    public static void onCurrentSession(UserSession session) {
        try {
            String account = session == null ? null : nonEmpty(session.getUserId());
            if (account == null) return;
            Utils.runOnMainThread(() -> {
                Context context = Utils.getContext();
                NotificationManager manager = context == null ? null
                        : (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (manager == null) return;
                for (StatusBarNotification shown : manager.getActiveNotifications()) {
                    String tag = shown.getTag();
                    if (isOtherAccountsTag(tag, account)) manager.cancel(tag, shown.getId());
                }
            });
        } catch (Throwable t) {
            Logger.printException(() -> "ActivityAlerts.onCurrentSession failed", t);
        }
    }

    private static boolean hidden(String account, String user, String chat, String direct) {
        return Pref.hiddenChats() && hidden(user, chat, direct, HiddenChatsPref.ids(account), HiddenChatsPref.hiddenUsers(account));
    }

    static boolean hidden(String user, String chat, String direct, Set<String> hiddenChats, Map<String, String> hiddenUsers) {
        return hiddenChats.contains(chat) || hiddenChats.contains(direct) || hiddenUsers.containsValue(user);
    }

    static String tag(String account, String user, String chat) {
        return tag(account, user) + ":" + chat;
    }

    static String tag(String account, String user) {
        return CHANNEL_ID + ":" + account + ":" + user;
    }

    static boolean isOtherAccountsTag(String tag, String account) {
        return tag != null && tag.startsWith(CHANNEL_ID + ":") && !tag.startsWith(CHANNEL_ID + ":" + account + ":");
    }

    private static String currentAccount() {
        return nonEmpty(SharedPref.getStringPref(AccountSettings.OWNER_KEY, ""));
    }

    private static boolean anyAlertOn() {
        return Pref.activityAlert(Settings.ACTIVITY_ALERT_ONLINE) || Pref.activityAlert(Settings.ACTIVITY_ALERT_OFFLINE)
                || Pref.activityAlert(Settings.ACTIVITY_ALERT_TYPING) || Pref.activityAlert(Settings.ACTIVITY_ALERT_READ);
    }

    static String entry(String user, String chat) {
        return user + ":" + chat;
    }

    static String userOf(String entry) {
        int split = entry.indexOf(':');
        return split > 0 ? entry.substring(0, split) : null;
    }

    static String chatOf(String entry) {
        return entry.substring(entry.indexOf(':') + 1);
    }

    /** The one person in a chat besides the account, or null for a group or an unknown account. */
    static String otherUser(List<?> people, String account) {
        if (people == null || account == null) return null;
        String other = null;
        for (Object person : people) {
            if (person == null || account.equals(String.valueOf(person))) continue;
            if (other != null) return null;
            other = String.valueOf(person);
        }
        return other;
    }

    private static String nonEmpty(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
