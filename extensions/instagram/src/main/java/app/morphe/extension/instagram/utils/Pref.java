/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.utils;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.view.View;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.ButtonLocationSetting;
import app.morphe.extension.instagram.settings.StringSetting;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsBackup;
import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.patches.focusLock.FocusLock;
import app.morphe.extension.instagram.patches.navigation.GlassStyle;
import app.morphe.extension.instagram.patches.download.ReelDownload;
import app.morphe.extension.instagram.patches.dm.DmGhostChats;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.MarkChatAsReadScope;

@SuppressWarnings("unused")
public class Pref {
    // Instagram picks the variant closest to the target plus 5%, so a target this large always
    // selects the widest; half of MAX_VALUE keeps that 5% from overflowing.
    private static final int WIDEST_VARIANT_TARGET = Integer.MAX_VALUE / 2;
    // Instagram's full-screen views cap the width they request an image variant for at this.
    private static final int FULL_SCREEN_WIDTH_CAP = 1080;
    // Instagram sizes image variants by the User-Agent's shorter screen side. At 2560 posts get
    // their originals and grid tiles 750 px variants; from 2880 grid tiles get 1080 px.
    private static final int USER_AGENT_SCREEN_SIZE = 2560;

    private static String removeLineBreaks(String value) {
        return value.replace("\r", "").replace("\n", "");
    }

    public static boolean clearAllPreferences() {
        // Resetting settings would silently drop an active Focus Lock.
        if (FocusLock.isActive()) return false;
        try {
            SettingsBackup.reset(Utils.getContext());
        } catch (Exception e) {
            Logger.printException(() -> "Could not reset spookd settings", e);
            return false;
        }
        return SafeStartup.resetStoredState();
    }
    
    public static boolean spookdDebug() {
        return on(Settings.SPOOKD_DEBUG);
    }

    public static boolean firstTimeSpookd() {
        return SharedPref.getBooleanPref(Settings.FIRST_TIME_SPOOKD);
    }
    public static boolean setFirstTimeSpookd(boolean bool) {
        return SharedPref.setBooleanPref(Settings.FIRST_TIME_SPOOKD.key,bool);
    }

    public static boolean disableAds() {
        return on(Settings.DISABLE_ADS);
    }

    public static boolean hideSuggestedContent() {
        return on(Settings.HIDE_SUGGESTED_CONTENT);
    }

    public static boolean hideMetaAi() {
        return on(Settings.HIDE_META_AI);
    }

    public static boolean saveDeletedMessages() {
        return on(Settings.SAVE_DELETED_MESSAGES);
    }

    public static boolean dmMediaVault() {
        return on(Settings.DM_MEDIA_VAULT) && SettingsStatus.dmMediaVault && saveDeletedMessages();
    }

    public static boolean openLinksExternally() {
        return on(Settings.OPEN_LINKS_EXTERNALLY);
    }

    public static boolean sanitizeShareLinks() {
        return on(Settings.SANITIZE_SHARE_LINKS);
    }

    public static String customSharingDomain() {
        return removeLineBreaks(value(Settings.CUSTOM_SHARING_DOMAIN));
    }

    public static boolean detectLinksInText() {
        return SettingsStatus.detectLinksInText && on(Settings.DETECT_LINKS_IN_TEXT);
    }

    public static boolean getTurnOnAllGhostModes() {
        return on(Settings.TURN_ON_ALL_GHOST_MODES);
    }

    public static boolean setTurnOnAllGhostModes(boolean bool) {
        return SharedPref.setBooleanPref(Settings.TURN_ON_ALL_GHOST_MODES.key,bool);
    }

    public static boolean isMoreOptionsOnProfilePatched(){
        return SettingsStatus.moreOptionsOnProfile && !SafeStartup.featuresOff();
    }

    public static boolean viewStoriesAnonymously() {
        return SettingsStatus.viewStoriesAnonymously
                && (on(Settings.VIEW_STORIES_ANONYMOUSLY) || getTurnOnAllGhostModes());
    }

    public static boolean viewLiveAnonymously() {
        return SettingsStatus.viewLiveAnonymously
                && (on(Settings.VIEW_LIVE_ANONYMOUSLY) || getTurnOnAllGhostModes());
    }

    public static boolean pauseReelsWatchHistory() {
        return on(Settings.PAUSE_REELS_WATCH_HISTORY) || getTurnOnAllGhostModes();
    }

    public static boolean disableScreenshotDetection() {
        return on(Settings.DISABLE_SCREENSHOT_DETECTION) || Pref.getTurnOnAllGhostModes();
    }

    public static boolean disableTypingStatus() {
        return on(Settings.DISABLE_TYPING_STATUS) || Pref.getTurnOnAllGhostModes();
    }

    public static boolean enableMarkChatAsReadOption() {
        return on(Settings.ENABLE_MARK_CHAT_AS_READ) && SettingsStatus.markChatAsRead;
    }

    private static final Cached<Set<String>> MARK_SEEN_ON = new Cached<>(
            Pref::loadMarkSeenOn, Settings.MARK_SEEN_ON.key, Settings.MARK_AS_READ_AFTER_REPLY.key);

    /** The chat actions that send a chat's held read receipt: "reply", "reaction", "send", "typing" (dm_mark_seen_on). */
    public static Set<String> markSeenOn() {
        Set<String> actions = MARK_SEEN_ON.get();
        return SettingsStatus.markAsReadAfterReply && !SafeStartup.featuresOff() ? actions : Collections.emptySet();
    }

    private static Set<String> loadMarkSeenOn() {
        Set<String> actions = SharedPref.getSetPref(Settings.MARK_SEEN_ON);
        Context context = Utils.getContext();
        var preferences = context == null ? null
                : context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
        if (preferences == null || preferences.contains(Settings.MARK_SEEN_ON.key)) return actions;
        actions = migratedMarkSeenOn(SharedPref.getBooleanPref(Settings.MARK_AS_READ_AFTER_REPLY));
        if (!actions.isEmpty()) SharedPref.setSetPref(Settings.MARK_SEEN_ON.key, actions);
        return actions;
    }

    /** The old switch fired on every message sent in the chat, so it becomes Reply and Send a message. */
    static Set<String> migratedMarkSeenOn(boolean markAsReadAfterReply) {
        return markAsReadAfterReply ? new HashSet<>(Arrays.asList("reply", "send")) : new HashSet<>();
    }

    public static boolean keepSeenLocally() {
        return on(Settings.KEEP_SEEN_LOCALLY) && SettingsStatus.keepSeenLocally;
    }

    // Return false = call the message seen api.
    // Return true = blocks the message seen api.
    public static boolean viewDmAnonymously() {
        return shouldBlockDmSeen(
                on(Settings.VIEW_DM_ANONYMOUSLY),
                Pref.getTurnOnAllGhostModes(),
                enableMarkChatAsReadOption() || !markSeenOn().isEmpty()
        );
    }

    /** The seen request of one chat of an account: true blocks it, as {@link #viewDmAnonymously()} limited to the chats the mode covers. */
    public static boolean viewDmAnonymously(String account, String threadId) {
        return viewDmAnonymously() && DmGhostChats.appliesTo(dmGhostMode(), account, threadId);
    }

    /** "everyone", "except_listed" or "only_listed": the chats View DMs anonymously covers. */
    public static String dmGhostMode() {
        return SettingsStatus.dmGhostChats ? value(Settings.DM_GHOST_MODE) : Settings.DM_GHOST_MODE.defaultValue;
    }

    static boolean shouldBlockDmSeen(
            boolean viewDmAnonymously,
            boolean allGhostModes,
            boolean explicitReadEnabled
    ) {
        if (explicitReadEnabled && MarkChatAsReadScope.isActive()) {
            return false;
        }
        return viewDmAnonymously || allGhostModes;
    }

    public static boolean openReelsOnFollowing() {
        return SettingsStatus.openReelsOnFollowing && on(Settings.OPEN_REELS_ON_FOLLOWING);
    }

    public static boolean resumeReelsAfterScrolling() {
        return on(Settings.RESUME_REELS_AFTER_SCROLLING);
    }

    public static boolean reelsHoldToPause() {
        return on(Settings.REELS_HOLD_TO_PAUSE) && SettingsStatus.reelsHoldToPause;
    }

    public static boolean playbackSpeedControls() {
        return on(Settings.PLAYBACK_SPEED_CONTROLS);
    }

    /** "default", "on" or "off". */
    public static String reelsAutoScroll() {
        return SettingsStatus.reelsAutoScroll ? value(Settings.REELS_AUTO_SCROLL) : "default";
    }

    private static final Cached<Boolean> REELS_AUTO_SCROLL_OFF =
            new Cached<>(() -> "off".equals(reelsAutoScroll()), Settings.REELS_AUTO_SCROLL.key);

    /** Called when Instagram decides whether Reels auto-scroll is available; true makes it unavailable. */
    public static boolean reelsAutoScrollOff() {
        return SettingsStatus.reelsAutoScroll && REELS_AUTO_SCROLL_OFF.get();
    }

    public static boolean disableVideoAutoplay() {
        return on(Settings.DISABLE_VIDEO_AUTOPLAY);
    }

    public static boolean pipForVideos() {
        return SettingsStatus.pipForVideos && on(Settings.PIP_FOR_VIDEOS);
    }

    public static boolean keepOtherAudio() {
        return SettingsStatus.keepOtherAudio && on(Settings.KEEP_OTHER_AUDIO);
    }

    public static boolean showNewLabels() {
        return on(Settings.SHOW_NEW_LABELS);
    }

    public static boolean disableStories() {
        return lockable(Settings.DISABLE_STORIES);
    }

    public static boolean disableHighlights() {
        return on(Settings.DISABLE_HIGHLIGHTS);
    }

    public static boolean disableExplore() {
        return SettingsStatus.disableExplore && lockable(Settings.DISABLE_EXPLORE);
    }

    public static boolean disableExplorePath(String path) {
        return "discover/topical_explore/".equals(path) && disableExplore();
    }

    public static boolean disableComments() {
        return on(Settings.DISABLE_COMMENTS);
    }

    public static boolean hideCommentButtons() {
        return SettingsStatus.disableComments && lockable(Settings.DISABLE_COMMENTS);
    }

    public static boolean limitFollowingFeed() {
        return on(Settings.LIMIT_FOLLOWING_FEED);
    }

    public static boolean hideFeedPosts() {
        return on(Settings.HIDE_FEED_POSTS) && SettingsStatus.hideFeedPosts;
    }

    public static boolean disableFeedAutoRefresh() {
        return SettingsStatus.disableFeedAutoRefresh && on(Settings.DISABLE_FEED_AUTO_REFRESH);
    }

    public static boolean hideStoriesTray() {
        return lockable(Settings.HIDE_STORIES_TRAY) && SettingsStatus.hideStoriesTray;
    }

    public static boolean hideHiddenRequests() {
        return lockable(Settings.HIDE_HIDDEN_REQUESTS) && SettingsStatus.hideHiddenRequests;
    }

    public static boolean hideNotesTray() {
        return lockable(Settings.HIDE_NOTES_TRAY) && SettingsStatus.hideNotesTray;
    }

    /** The comment sheet's own "hide emoji bar" argument, also set when the switch is on. */
    public static boolean hideCommentEmojiBar(boolean hidden) {
        return hidden || (on(Settings.HIDE_COMMENT_EMOJI_BAR) && SettingsStatus.hideCommentEmojiBar);
    }

    // Read before every draw of an open comment box, so it is cached.
    private static final Cached<Boolean> HIDE_COMMENT_GIFTS_BUTTON =
            new Cached<>(() -> on(Settings.HIDE_COMMENT_GIFTS_BUTTON), Settings.HIDE_COMMENT_GIFTS_BUTTON.key);

    public static boolean hideCommentGiftsButton() {
        return SettingsStatus.hideCommentGiftsButton && HIDE_COMMENT_GIFTS_BUTTON.get();
    }

    public static boolean hideReelsVisualSearch() {
        return on(Settings.HIDE_REELS_VISUAL_SEARCH) && SettingsStatus.hideReelsVisualSearch;
    }

    public static boolean hideProfileNotesBubble() {
        return on(Settings.HIDE_PROFILE_NOTES_BUBBLE) && SettingsStatus.hideProfileNotesBubble;
    }

    public static boolean hideThreadsButton() {
        return on(Settings.HIDE_THREADS_BUTTON) && SettingsStatus.hideThreadsButton;
    }

    public static boolean hideFriendsMap() {
        return on(Settings.HIDE_FRIENDS_MAP) && SettingsStatus.hideFriendsMap;
    }

    public static boolean hideStoryMidcards() {
        return on(Settings.HIDE_STORY_MIDCARDS) && SettingsStatus.hideStoryMidcards;
    }

    public static boolean storyPollVoteCounts() {
        return SettingsStatus.storyPollVoteCounts && on(Settings.STORY_POLL_VOTE_COUNTS);
    }

    public static boolean feedLongPressPreview() {
        return on(Settings.FEED_LONG_PRESS_PREVIEW) && SettingsStatus.feedLongPressPreview;
    }

    private static final Cached<Boolean> HIDE_RECENT_SEARCHES =
            new Cached<>(() -> on(Settings.HIDE_RECENT_SEARCHES), Settings.HIDE_RECENT_SEARCHES.key);

    public static boolean hideRecentSearches() {
        return SettingsStatus.hideRecentSearches && HIDE_RECENT_SEARCHES.get();
    }

    public static boolean restoreAccountSearch() {
        return on(Settings.RESTORE_ACCOUNT_SEARCH) && SettingsStatus.restoreAccountSearch;
    }

    public static boolean hideMuse() {
        return on(Settings.HIDE_MUSE) && SettingsStatus.hideMuse;
    }

    public static boolean hideMetaPromotions() {
        return on(Settings.HIDE_META_PROMOTIONS) && SettingsStatus.hideMetaPromotions;
    }

    public static boolean hideAudioUnavailableToast() {
        return on(Settings.HIDE_AUDIO_UNAVAILABLE_TOAST) && SettingsStatus.hideAudioUnavailableToast;
    }

    public static boolean squareExploreGrid() {
        return on(Settings.SQUARE_EXPLORE_GRID) && SettingsStatus.squareExploreGrid;
    }

    private static final Cached<Boolean> HIDE_REELS_COMMENT_BAR =
            new Cached<>(() -> on(Settings.HIDE_REELS_COMMENT_BAR), Settings.HIDE_REELS_COMMENT_BAR.key);

    public static boolean hideReelsCommentBar() {
        return SettingsStatus.hideReelsCommentBar && HIDE_REELS_COMMENT_BAR.get();
    }

    public static boolean hideChatBlendButton() {
        return on(Settings.HIDE_CHAT_BLEND_BUTTON) && SettingsStatus.hideChatBlendButton;
    }

    private static final Cached<Boolean> HIDE_INBOX_INSTANTS =
            new Cached<>(() -> on(Settings.HIDE_INBOX_INSTANTS), Settings.HIDE_INBOX_INSTANTS.key);

    public static boolean hideInboxInstants() {
        return SettingsStatus.hideInboxInstants && HIDE_INBOX_INSTANTS.get();
    }

    public static boolean instantsDontMarkSeen() {
        return instantsDontMarkSeen(SettingsStatus.instantsSeen, on(Settings.INSTANTS_DONT_MARK_SEEN), getTurnOnAllGhostModes());
    }

    static boolean instantsDontMarkSeen(boolean applied, boolean dontMarkSeen, boolean allGhostModes) {
        return applied && (dontMarkSeen || allGhostModes);
    }

    public static boolean disableInstantsCreation() {
        return SettingsStatus.disableInstantsCreation && on(Settings.DISABLE_INSTANTS_CREATION);
    }

    public static boolean confirmInstantVideo() {
        return SettingsStatus.confirmInstantVideo && on(Settings.CONFIRM_INSTANT_VIDEO);
    }

    public static boolean confirmInstantReaction() {
        return SettingsStatus.confirmInstantReaction && on(Settings.CONFIRM_INSTANT_REACTION);
    }

    public static boolean sendMediaAsInstants() {
        return SettingsStatus.instantsUpload && on(Settings.SEND_MEDIA_AS_INSTANTS);
    }

    private static final Cached<Boolean> FAKE_LOCATION =
            new Cached<>(() -> on(Settings.FAKE_LOCATION), Settings.FAKE_LOCATION.key);

    /** Read for every location Instagram builds or requests, on any thread. */
    public static boolean fakeLocation() {
        return SettingsStatus.fakeLocation && FAKE_LOCATION.get();
    }

    private static final Cached<Boolean> HIDE_REELS_TAB_HEADER =
            new Cached<>(() -> on(Settings.HIDE_REELS_TAB_HEADER), Settings.HIDE_REELS_TAB_HEADER.key);

    public static boolean hideReelsTabHeader() {
        return SettingsStatus.hideReelsTabHeader && HIDE_REELS_TAB_HEADER.get();
    }

    private static final Cached<Boolean> DISABLE_APP_HAPTICS =
            new Cached<>(() -> on(Settings.DISABLE_APP_HAPTICS), Settings.DISABLE_APP_HAPTICS.key);

    public static boolean disableAppHaptics() {
        return SettingsStatus.disableAppHaptics && DISABLE_APP_HAPTICS.get();
    }

    private static final Cached<Boolean> TRACK_VISITED_PROFILES =
            new Cached<>(() -> on(Settings.TRACK_VISITED_PROFILES), Settings.TRACK_VISITED_PROFILES.key);

    /** Read on every profile header bind. */
    public static boolean trackVisitedProfiles() {
        return SettingsStatus.profileAnalyzer && TRACK_VISITED_PROFILES.get();
    }

    /** Days between automatic Profile analyzer scans, or 0 when they are off. */
    public static int profileAnalyzerAutoRefreshDays() {
        if (!SettingsStatus.profileAnalyzer) return 0;
        try {
            return Math.max(0, Integer.parseInt(value(Settings.PROFILE_ANALYZER_AUTO_REFRESH_DAYS)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static final Cached<Boolean> EXACT_LAST_ACTIVE =
            new Cached<>(() -> on(Settings.EXACT_LAST_ACTIVE), Settings.EXACT_LAST_ACTIVE.key);

    public static boolean exactLastActive() {
        return SettingsStatus.exactLastActive && EXACT_LAST_ACTIVE.get();
    }

    private static final Cached<Boolean> SEARCH_STORY_VIEWERS =
            new Cached<>(() -> on(Settings.SEARCH_STORY_VIEWERS), Settings.SEARCH_STORY_VIEWERS.key);

    /** Read on every rebuild of a story's viewer list. */
    public static boolean searchStoryViewers() {
        return SettingsStatus.searchStoryViewers && SEARCH_STORY_VIEWERS.get();
    }

    /** Read each time a story menu is built. */
    public static boolean copyStoryLink() {
        return SettingsStatus.copyStoryLink && on(Settings.COPY_STORY_LINK);
    }

    /** Read each time the story photo sticker's grid refreshes. */
    public static boolean storyStickerVideos() {
        return SettingsStatus.storyStickerVideos && on(Settings.STORY_STICKER_VIDEOS);
    }

    /** One kind of activity notification: {@link Settings#ACTIVITY_ALERT_ONLINE} and the like. */
    public static boolean activityAlert(BooleanSetting kind) {
        return SettingsStatus.activityAlerts && on(kind);
    }

    /** "default", or the minutes between active status refreshes. */
    public static String presenceRefreshMinutes() {
        return SettingsStatus.activityAlerts
                ? value(Settings.PRESENCE_REFRESH_MINUTES) : Settings.PRESENCE_REFRESH_MINUTES.defaultValue;
    }

    private static final Cached<Boolean> HOLD_SEND_COPY_LINK =
            new Cached<>(() -> on(Settings.HOLD_SEND_COPY_LINK), Settings.HOLD_SEND_COPY_LINK.key);

    public static boolean holdSendCopyLink() {
        return SettingsStatus.holdSendCopyLink && HOLD_SEND_COPY_LINK.get();
    }

    private static final Cached<Boolean> STOP_VISUAL_MESSAGE_AUTO_ADVANCE = new Cached<>(
            () -> Boolean.TRUE.equals(on(Settings.STOP_VISUAL_MESSAGE_AUTO_ADVANCE)),
            Settings.STOP_VISUAL_MESSAGE_AUTO_ADVANCE.key);

    /** Called on the main thread when the DM visual message viewer would move on by itself. */
    public static boolean stopVisualMessageAutoAdvance() {
        return SettingsStatus.stopVisualMessageAutoAdvance && STOP_VISUAL_MESSAGE_AUTO_ADVANCE.get();
    }

    private static final Cached<Boolean> MARK_VISUAL_MESSAGES_SEEN_MANUALLY = new Cached<>(
            () -> on(Settings.MARK_VISUAL_MESSAGES_SEEN_MANUALLY), Settings.MARK_VISUAL_MESSAGES_SEEN_MANUALLY.key);

    /** Called on the main thread each time the DM visual message viewer shows an item. */
    public static boolean markVisualMessagesSeenManually() {
        return SettingsStatus.markVisualMessagesSeen && MARK_VISUAL_MESSAGES_SEEN_MANUALLY.get();
    }

    public static boolean disableReelsScrolling() {
        return lockable(Settings.DISABLE_REELS_SCROLLING) && SettingsStatus.disableReelsScrolling;
    }

    public static boolean disableSwipeToCreate() {
        return lockable(Settings.DISABLE_SWIPE_TO_CREATE) && SettingsStatus.disableSwipeToCreate;
    }

    /**
     * A switch that Focus Lock can hold on: the stored value, or true while the lock forces it.
     *
     * Read per call rather than cached, so a lock that expires releases the setting without
     * needing a restart.
     */
    private static boolean lockable(BooleanSetting setting) {
        return on(setting) || FocusLock.isForced(setting);
    }

    /**
     * A feature switch, for every runtime read: false while Disable all or safe startup mode is
     * on, without touching the stored value. Only the settings screen, migrations, and Inbox lock,
     * hidden chats and Focus Lock read the stored value directly.
     */
    public static boolean on(BooleanSetting setting) {
        return !SafeStartup.featuresOff() && SharedPref.getBooleanPref(setting);
    }

    /** {@link #on} for text settings: the declared default while features are off. */
    public static String value(StringSetting setting) {
        return SafeStartup.featuresOff() ? setting.defaultValue : SharedPref.getStringPref(setting);
    }

    /** Whether the target behind {@code key} is one of the things Focus Lock holds on. */
    public static boolean focusLockSelected(String key) {
        return SharedPref.getBooleanPref(focusLockSelection(key));
    }

    private static final ConcurrentHashMap<String, BooleanSetting> FOCUS_LOCK_SELECTIONS = new ConcurrentHashMap<>();

    public static BooleanSetting focusLockSelection(String key) {
        BooleanSetting setting = FOCUS_LOCK_SELECTIONS.get(key);
        if (setting != null) return setting;
        return FOCUS_LOCK_SELECTIONS.computeIfAbsent(key,
                k -> new BooleanSetting(FocusLock.SELECTION_PREFIX + k, false, NOT_REQUIRED));
    }

    public static String focusLockDurationMinutes() {
        return SharedPref.getStringPref(Settings.FOCUS_LOCK_DURATION_MINUTES);
    }

    public static boolean setFocusLockDurationMinutes(String value) {
        return SharedPref.setStringPref(Settings.FOCUS_LOCK_DURATION_MINUTES.key, value);
    }

    /** Keys of the first released Focus Lock, read so a lock it wrote still counts. */
    private static final BooleanSetting LEGACY_FOCUS_LOCK_BLOCK_REELS =
            new BooleanSetting("focus_lock_block_reels", false, NOT_REQUIRED);
    private static final BooleanSetting LEGACY_FOCUS_LOCK_BLOCK_EXPLORE =
            new BooleanSetting("focus_lock_block_explore", false, NOT_REQUIRED);

    public static boolean legacyFocusLockBlockReels() {
        return SharedPref.getBooleanPref(LEGACY_FOCUS_LOCK_BLOCK_REELS);
    }

    public static boolean legacyFocusLockBlockExplore() {
        return SharedPref.getBooleanPref(LEGACY_FOCUS_LOCK_BLOCK_EXPLORE);
    }

    public static String focusLockFormat() {
        return SharedPref.getStringPref(Settings.FOCUS_LOCK_FORMAT);
    }

    public static boolean setFocusLockFormat(String value) {
        return SharedPref.setStringPref(Settings.FOCUS_LOCK_FORMAT.key, value);
    }

    public static String focusLockUntil() {
        return SharedPref.getStringPref(Settings.FOCUS_LOCK_UNTIL);
    }

    public static boolean setFocusLockUntil(String value) {
        return SharedPref.setStringPref(Settings.FOCUS_LOCK_UNTIL.key, value);
    }

    public static String focusLockUnlockRequestedAt() {
        return SharedPref.getStringPref(Settings.FOCUS_LOCK_UNLOCK_REQUESTED_AT);
    }

    public static boolean setFocusLockUnlockRequestedAt(String value) {
        return SharedPref.setStringPref(Settings.FOCUS_LOCK_UNLOCK_REQUESTED_AT.key, value);
    }

    public static boolean ephemeralMediaCaption() {
        return on(Settings.EPHEMERAL_MEDIA_CAPTION);
    }

    public static boolean disableDisappearingMessagesGesture() {
        return on(Settings.DISABLE_DISAPPEARING_MESSAGES_GESTURE) && SettingsStatus.disableDisappearingMessagesGesture;
    }

    public static boolean sendKeyboardGifs() {
        return on(Settings.SEND_KEYBOARD_GIFS) && SettingsStatus.sendKeyboardGifs;
    }

    public static boolean sendAudioAsVoice() {
        return on(Settings.SEND_AUDIO_AS_VOICE) && SettingsStatus.sendAudioAsVoice;
    }

    public static boolean makeEphemeralMediaPermanent() {
        return on(Settings.UNLIMITED_REPLAYS) && SettingsStatus.unlimitedReplaysOnEphemeralMedia;
    }

    /** Read on every feed, Reels and story bind, so each selection is cached until it changes. */
    private static Cached<Set<String>> buttonLocations(ButtonLocationSetting setting) {
        String[] legacy = setting.legacyKeys();
        String[] keys = Arrays.copyOf(legacy, legacy.length + 1);
        keys[legacy.length] = setting.key;
        return new Cached<>(setting::selectedLocations, keys);
    }

    private static boolean hidesButton(boolean patched, Cached<Set<String>> locations, String location) {
        return patched && !SafeStartup.featuresOff() && locations.get().contains(location);
    }

    private static final Cached<Set<String>> HIDE_LIKE_LOCATIONS = buttonLocations(Settings.HIDE_LIKE_BUTTON_SURFACES);
    private static final Cached<Set<String>> HIDE_SHARE_LOCATIONS = buttonLocations(Settings.HIDE_SHARE_BUTTON_SURFACES);
    private static final Cached<Set<String>> HIDE_SAVE_LOCATIONS = buttonLocations(Settings.HIDE_SAVE_BUTTON_SURFACES);
    private static final Cached<Set<String>> HIDE_RESHARE_LOCATIONS = buttonLocations(Settings.HIDE_RESHARE_BUTTON_SURFACES);

    public static boolean hideFeedLikes() {
        return hidesButton(SettingsStatus.hideLikes, HIDE_LIKE_LOCATIONS, "posts");
    }

    public static boolean hideReelLikes() {
        return hidesButton(SettingsStatus.hideLikes, HIDE_LIKE_LOCATIONS, "reels");
    }

    private static boolean hideStoryLikes() {
        return hidesButton(SettingsStatus.hideLikes, HIDE_LIKE_LOCATIONS, "stories");
    }

    public static boolean showStoryLikeButton(boolean visible) {
        return visible && !hideStoryLikes();
    }

    public static void hideStoryLikeContainer(View container) {
        if (hideStoryLikes()) container.setVisibility(View.GONE);
    }

    public static void hideFeedLikeView(View view) {
        if (hideFeedLikes()) view.setVisibility(View.GONE);
    }

    public static boolean hideFeedShareButton() {
        return hidesButton(SettingsStatus.hideShareButton, HIDE_SHARE_LOCATIONS, "posts");
    }

    public static boolean hideReelShareButton() {
        return hidesButton(SettingsStatus.hideShareButton, HIDE_SHARE_LOCATIONS, "reels");
    }

    public static boolean hideStoryShareButton() {
        return hidesButton(SettingsStatus.hideShareButton, HIDE_SHARE_LOCATIONS, "stories");
    }

    private static final Cached<Set<String>> HIDE_COUNTS =
            new Cached<>(() -> SharedPref.getSetPref(Settings.HIDE_COUNTS), Settings.HIDE_COUNTS.key);

    /** The counts hidden next to feed and Reels buttons (hide_counts); read on every feed and Reels bind. */
    public static Set<String> hideCounts() {
        return SettingsStatus.hideCounts && !SafeStartup.featuresOff() ? HIDE_COUNTS.get() : Collections.emptySet();
    }

    public static boolean hideSaveButtons() {
        return hidesButton(SettingsStatus.hideSaveButtons, HIDE_SAVE_LOCATIONS, "posts");
    }

    public static boolean hideSaveButtonReels() {
        return hidesButton(SettingsStatus.hideSaveButtons, HIDE_SAVE_LOCATIONS, "reels");
    }

    public static boolean showSaveButton(boolean original) {
        return original && !hideSaveButtons();
    }

    // Reels need the native save state to build the download component even when save is hidden.
    public static boolean showReelSaveButton(boolean original) {
        return original && (!hideSaveButtonReels() || ReelDownload.isEnabled());
    }

    public static boolean showReelSaveIcon(boolean original) {
        return original && !hideSaveButtonReels();
    }

    public static boolean hideFeedReshareButton() {
        return hidesButton(SettingsStatus.hideReshareButton, HIDE_RESHARE_LOCATIONS, "posts");
    }

    public static boolean hideReelReshareButton() {
        return hidesButton(SettingsStatus.hideReshareButton, HIDE_RESHARE_LOCATIONS, "reels");
    }

    public static boolean hideReshareOnAllSurfaces() {
        return hideFeedReshareButton() && hideReelReshareButton();
    }

    public static boolean hideGroupCreationOnSharesheet() {
        return lockable(Settings.HIDE_GROUP_CREATION_BUTTON_ON_SHARESHEET);
    }

    private static final Cached<Set<String>> HIDE_FOLLOW_LOCATIONS = buttonLocations(Settings.HIDE_FOLLOW_BUTTON_SURFACES);

    /** Read on every feed, Reels and story bind. Focus Lock can hide the Reels button without a stored choice. */
    private static boolean isFollowButtonHidden(String location) {
        if (!SettingsStatus.hideFollowButton) return false;
        if ("reels".equals(location) && FocusLock.isForced(Settings.HIDE_REELS_FOLLOW_BUTTON)) return true;
        return hidesButton(true, HIDE_FOLLOW_LOCATIONS, location);
    }

    public static boolean showFeedFollowButton(boolean original) {
        return original && !isFollowButtonHidden("posts");
    }

    public static boolean showReelsFollowButton(boolean original) {
        return original && !isFollowButtonHidden("reels");
    }

    public static int storyFollowButtonState(int original) {
        return isFollowButtonHidden("stories") ? 0 : original;
    }

    public static boolean enableDevOptions() {
        return on(Settings.DEVELOPER_OPTIONS);
    }

    // Only while the gallery's settings row is shown, so the entry never leads to a screen that cannot be reached.
    public static boolean homeLongPressGallery() {
        return SettingsStatus.homeLongPressSettings && SettingsStatus.downloadSection()
                && on(Settings.HOME_LONG_PRESS_GALLERY);
    }
    // Same condition as the Home entry: the gallery's settings row must be shown.
    public static boolean galleryPicker() {
        return SettingsStatus.galleryPicker && SettingsStatus.downloadSection() && on(Settings.GALLERY_PICKER);
    }
    // Same condition as the chat picker's entry.
    public static boolean storyStickerGallery() {
        return SettingsStatus.storyStickerGallery && SettingsStatus.downloadSection()
                && on(Settings.STORY_STICKER_GALLERY);
    }
    public static boolean directlyOpenMetaConfig() {
        return on(Settings.DIRECTLY_OPEN_METACONFIG);
    }
    public static boolean disableDiscoverPeople() {
        return !SafeStartup.featuresOff() && SharedPref.getBooleanPref(Settings.hideSuggestedAccounts());
    }

    public static boolean followBackIndicator() {
        return on(Settings.FOLLOW_BACK_INDICATOR);
    }
    public static boolean followBackColorIndicator() {
        return on(Settings.FOLLOW_BACK_COLOR_INDICATOR);
    }

    public static boolean followListNonFollowerBadge() {
        return on(Settings.FOLLOW_LIST_NON_FOLLOWER_BADGE);
    }

    public static boolean exactProfileCounts() {
        return on(Settings.EXACT_PROFILE_COUNTS) && SettingsStatus.exactProfileCounts;
    }

    public static boolean squareProfileGrid() {
        return on(Settings.SQUARE_PROFILE_GRID) && SettingsStatus.squareProfileGrid;
    }

    public static boolean profileSavedTab() {
        return on(Settings.PROFILE_SAVED_TAB) && SettingsStatus.profileSavedTab;
    }

    private static final Cached<Boolean> HIDE_PROFILE_GRID_REELS =
            new Cached<>(() -> on(Settings.HIDE_PROFILE_GRID_REELS), Settings.HIDE_PROFILE_GRID_REELS.key);

    /** Read for every post each time Instagram filters a profile grid. */
    public static boolean hideProfileGridReels() {
        return SettingsStatus.hideProfileGridReels && HIDE_PROFILE_GRID_REELS.get();
    }

    /** "default", "keep" or "remove". */
    public static String profileReelsSort() {
        return SettingsStatus.profileReelsSort ? value(Settings.PROFILE_REELS_SORT) : "default";
    }

    public static boolean reorderHighlights() {
        return SettingsStatus.reorderHighlights && on(Settings.REORDER_HIGHLIGHTS);
    }

    public static boolean confirmLike() {
        return on(Settings.CONFIRM_LIKE);
    }

    public static boolean confirmFollow() {
        return on(Settings.CONFIRM_FOLLOW);
    }

    public static boolean confirmRepost() {
        return on(Settings.CONFIRM_REPOST);
    }

    public static boolean confirmComment() {
        return on(Settings.CONFIRM_COMMENT);
    }

    public static boolean confirmUnfollow() {
        return on(Settings.CONFIRM_UNFOLLOW);
    }

    public static boolean confirmStoryLike() {
        return on(Settings.CONFIRM_STORY_LIKE);
    }

    public static boolean confirmCall() {
        return on(Settings.CONFIRM_CALL);
    }

    public static boolean confirmFollowRequest() {
        return on(Settings.CONFIRM_FOLLOW_REQUEST);
    }

    public static boolean confirmRefresh() {
        return on(Settings.CONFIRM_REFRESH);
    }

    public static boolean confirmCommentLike() {
        return on(Settings.CONFIRM_COMMENT_LIKE);
    }

    /** The surfaces whose double tap like asks first: "posts", "reels" (confirm_double_tap_like). */
    public static Set<String> confirmDoubleTapLike() {
        return SettingsStatus.confirmDoubleTapLike && !SafeStartup.featuresOff()
                ? SharedPref.getSetPref(Settings.CONFIRM_DOUBLE_TAP_LIKE) : Collections.emptySet();
    }

    private static final Cached<Set<String>> CONFIRM_DM_ACTIONS_ON = new Cached<>(
            Pref::loadConfirmDmActionsOn, Settings.CONFIRM_DM_ACTIONS_ON.key, Settings.CONFIRM_DM_ACTIONS.key);

    /** The chat actions asked before: "vanish", "reaction", "voice", "group", "message" (confirm_dm_actions_on). */
    public static Set<String> confirmDmActionsOn() {
        Set<String> actions = CONFIRM_DM_ACTIONS_ON.get();
        return SafeStartup.featuresOff() ? Collections.emptySet() : actions;
    }

    private static Set<String> loadConfirmDmActionsOn() {
        Set<String> actions = SharedPref.getSetPref(Settings.CONFIRM_DM_ACTIONS_ON);
        Context context = Utils.getContext();
        var preferences = context == null ? null
                : context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
        if (preferences == null || preferences.contains(Settings.CONFIRM_DM_ACTIONS_ON.key)) return actions;
        actions = migratedConfirmDmActionsOn(SharedPref.getBooleanPref(Settings.CONFIRM_DM_ACTIONS));
        if (!actions.isEmpty()) SharedPref.setSetPref(Settings.CONFIRM_DM_ACTIONS_ON.key, actions);
        return actions;
    }

    /** The old switch only asked before the vanish mode swipe. */
    static Set<String> migratedConfirmDmActionsOn(boolean confirmDmActions) {
        return confirmDmActions ? new HashSet<>(Collections.singletonList("vanish")) : new HashSet<>();
    }

    public static boolean disableHomeTabRefresh() {
        return on(Settings.DISABLE_HOME_TAB_REFRESH);
    }

    public static boolean disableHomeBackgroundRefresh() {
        return on(Settings.DISABLE_HOME_BACKGROUND_REFRESH);
    }

    public static boolean disableReelsTabRefresh() {
        return on(Settings.DISABLE_REELS_TAB_REFRESH);
    }

    public static boolean disableStoryFlipping() {
        return on(Settings.DISABLE_STORY_FLIPPING);
    }

    public static boolean disableStorySwipeUpReply() {
        return on(Settings.DISABLE_STORY_SWIPE_UP_REPLY);
    }

    public static boolean loopStory() {
        return on(Settings.LOOP_STORY);
    }

    public static boolean viewStoryMentions() {
        return on(Settings.VIEW_STORY_MENTIONS);
    }

    public static String customiseStoryTimestamp() {
        return value(Settings.CUSTOMISE_STORY_TIMESTAMP);
    }

    // Takes the width Instagram picks an image variant for. Requests at least as wide as a
    // full-screen view get the widest variant; narrower ones, such as grid tiles, stay unchanged.
    public static int imageVariantTargetWidth(int original) {
        if (!on(Settings.IMPROVE_IMAGE_VIEWING)) return original;
        Activity activity = Utils.getActivity();
        Resources resources = activity != null ? activity.getResources() : Resources.getSystem();
        int fullScreenWidth = Math.min(resources.getDisplayMetrics().widthPixels, FULL_SCREEN_WIDTH_CAP);
        return original >= fullScreenWidth ? WIDEST_VARIANT_TARGET : original;
    }

    public static Integer userAgentScreenSize(Integer original) {
        return on(Settings.IMPROVE_IMAGE_VIEWING) ? USER_AGENT_SCREEN_SIZE : original;
    }

    public static boolean enableDownload() {
        return on(Settings.ENABLE_DOWNLOAD) && SettingsStatus.downloadMedia;
    }

    public static final String ACTION_BUTTON = "action";

    private static final Pref.Cached<Boolean> FEED_ACTION_BUTTON = new Pref.Cached<>(
            () -> SettingsStatus.feedDownloadButton && ACTION_BUTTON.equals(value(Settings.ACTION_BUTTON_FEED)),
            Settings.ACTION_BUTTON_FEED.key);
    private static final Pref.Cached<Boolean> REELS_ACTION_BUTTON = new Pref.Cached<>(
            () -> SettingsStatus.reelDownloadButton && ACTION_BUTTON.equals(value(Settings.ACTION_BUTTON_REELS)),
            Settings.ACTION_BUTTON_REELS.key);

    private static final Pref.Cached<Boolean> STORIES_ACTION_BUTTON = new Pref.Cached<>(
            () -> SettingsStatus.storyDownloadButton && ACTION_BUTTON.equals(value(Settings.ACTION_BUTTON_STORIES)),
            Settings.ACTION_BUTTON_STORIES.key);

    /** Whether the story download button is the action button; read on every story bind. */
    public static boolean storiesActionButton() {
        return STORIES_ACTION_BUTTON.get();
    }

    /** Whether DM photos and videos get the action button, and Instagram's own save opens its menu. */
    public static boolean dmActionButton() {
        // With downloads off the menu has nothing to save with, so Instagram's own Save stays.
        return enableDownload() && ACTION_BUTTON.equals(value(Settings.ACTION_BUTTON_DM));
    }

    /** Whether the feed's download button is the action button; read on every feed bind. */
    public static boolean feedActionButton() {
        return FEED_ACTION_BUTTON.get();
    }

    /** Whether the Reels download button is the action button; read on every Reels render. */
    public static boolean reelsActionButton() {
        return REELS_ACTION_BUTTON.get();
    }

    public static boolean ghostActionButtonIcon() {
        return "ghost".equals(value(Settings.ACTION_BUTTON_ICON));
    }

    public static String actionButtonActions() {
        return value(Settings.ACTION_BUTTON_ACTIONS);
    }

    public static boolean actionButtonShowDate() {
        return on(Settings.ACTION_BUTTON_SHOW_DATE);
    }

    public static boolean enableDirectDownload() {
        return on(Settings.ENABLE_DIRECT_DOWNLOAD);
    }

    public static boolean downloadUsernameFolder() {
        return on(Settings.DOWNLOAD_USERNAME_FOLDER);
    }

    public static boolean embedDownloadMetadata() {
        return on(Settings.EMBED_DOWNLOAD_METADATA);
    }

    public static boolean preferDashFormat() {
        return on(Settings.PREFER_DASH_FORMAT);
    }

    public static boolean dashAudioAacLc() {
        return on(Settings.DASH_AUDIO_AAC_LC);
    }

    public static String downloadFileNameTemplate() {
        return removeLineBreaks(SharedPref.getStringPref(Settings.DOWNLOAD_FILE_NAME_TEMPLATE));
    }

    /** Rows the download history keeps; the default when not a number. */
    public static int downloadHistoryLimit() {
        try {
            return Integer.parseInt(value(Settings.DOWNLOAD_HISTORY_LIMIT).trim());
        } catch (RuntimeException e) {
            return Integer.parseInt(Settings.DOWNLOAD_HISTORY_LIMIT.defaultValue);
        }
    }

    public static boolean saveDownloadsToPhoneStorage() {
        return SharedPref.getBooleanPref(Settings.SAVE_DOWNLOADS_TO_PHONE_STORAGE);
    }

    /** 0 when off or not a number. */
    public static int galleryMaxAgeDays() {
        try {
            return Math.max(0, Integer.parseInt(SharedPref.getStringPref(Settings.GALLERY_MAX_AGE_DAYS).trim()));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** In bytes, 0 when off or not a number. */
    public static long galleryMaxBytes() {
        try {
            long gb = Long.parseLong(SharedPref.getStringPref(Settings.GALLERY_MAX_SIZE_GB).trim());
            return Math.max(0, Math.min(gb, 1_000_000L)) * 1_000_000_000L;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public static boolean hideNavigationFeed() {
        return SharedPref.getBooleanPref(Settings.HIDE_NAVIGATION_FEED);
    }

    public static boolean getHideHomeCreateButton() {
        return !mainFeedActionBarButtons().contains(Constants.AB_CREATE);
    }

    public static boolean getHideHomeNotificationsButton() {
        return !mainFeedActionBarButtons().contains(Constants.AB_NOTIFICATIONS);
    }

    public static boolean hideNavigationReels() {
        return SharedPref.getBooleanPref(Settings.HIDE_NAVIGATION_REELS);
    }

    public static boolean hideNavigationDirect() {
        return SharedPref.getBooleanPref(Settings.HIDE_NAVIGATION_DIRECT);
    }

    public static boolean hideNavigationSearch() {
        return SharedPref.getBooleanPref(Settings.HIDE_NAVIGATION_SEARCH);
    }

    public static boolean hideNavigationCreate() {
        return SharedPref.getBooleanPref(Settings.HIDE_NAVIGATION_CREATE);
    }

    public static boolean hasLegacyNavigationSettings() {
        return SharedPref.hasKey(Settings.HIDE_NAVIGATION_FEED.key)
                || SharedPref.hasKey(Settings.HIDE_NAVIGATION_REELS.key)
                || SharedPref.hasKey(Settings.HIDE_NAVIGATION_DIRECT.key)
                || SharedPref.hasKey(Settings.HIDE_NAVIGATION_SEARCH.key)
                || SharedPref.hasKey(Settings.HIDE_NAVIGATION_CREATE.key);
    }

    public static String navigationTabs() {
        return SharedPref.getStringPref(Settings.NAVIGATION_TABS);
    }

    public static boolean setNavigationTabs(String value) {
        return SharedPref.setStringPref(Settings.NAVIGATION_TABS.key, value);
    }

    public static boolean floatingTabBar() {
        return on(Settings.FLOATING_TAB_BAR);
    }

    public static String swipeBetweenTabs() {
        return SettingsStatus.swipeBetweenTabs ? value(Settings.SWIPE_BETWEEN_TABS) : "default";
    }

    public static boolean floatingTabBarHideOnScroll() {
        return floatingTabBar() && on(Settings.FLOATING_TAB_BAR_HIDE_ON_SCROLL);
    }

    public static boolean floatingTabBarGlass() {
        return floatingTabBar() && on(Settings.FLOATING_TAB_BAR_GLASS);
    }

    public static int floatingTabBarGlassOpacity() {
        return wholeNumber(value(Settings.FLOATING_TAB_BAR_GLASS_OPACITY), GlassStyle.MAX_PERCENT,
                Settings.FLOATING_TAB_BAR_GLASS_OPACITY);
    }

    public static int floatingTabBarGlassBlur() {
        return wholeNumber(value(Settings.FLOATING_TAB_BAR_GLASS_BLUR), GlassStyle.MAX_BLUR_DP,
                Settings.FLOATING_TAB_BAR_GLASS_BLUR);
    }

    public static int floatingTabBarGlassRim() {
        return wholeNumber(value(Settings.FLOATING_TAB_BAR_GLASS_RIM), GlassStyle.MAX_PERCENT,
                Settings.FLOATING_TAB_BAR_GLASS_RIM);
    }

    public static boolean floatingTabBarGlassHideHighlight() {
        return on(Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT);
    }

    /** {@code value} as a whole number from 0 to {@code max}, or the setting's default when it is anything else. */
    public static int wholeNumber(String value, int max, StringSetting setting) {
        try {
            int number = Integer.parseInt(value.trim());
            if (number >= 0 && number <= max) return number;
        } catch (RuntimeException ignored) {
            // Not a number; the default is used.
        }
        return Integer.parseInt(setting.defaultValue);
    }

    public static boolean removeEmptyBottomSpace() {
        return on(Settings.REMOVE_EMPTY_BOTTOM_SPACE);
    }

    public static boolean commentCopyButton() {
        return on(Settings.COMMENT_COPY_BUTTON) && SettingsStatus.copyCommentButton;
    }

    private static final Cached<Boolean> COPY_TEXT_ON_LONG_PRESS =
            new Cached<>(() -> on(Settings.COPY_TEXT_ON_LONG_PRESS), Settings.COPY_TEXT_ON_LONG_PRESS.key);

    /** Read on every touch down on Instagram's text layout views. */
    public static boolean copyTextOnLongPress() {
        return SettingsStatus.copyTextOnLongPress && COPY_TEXT_ON_LONG_PRESS.get();
    }

    public static boolean commentSaveMediaButton() {
        return on(Settings.COMMENT_SAVE_MEDIA_BUTTON) && SettingsStatus.saveMediaCommentButton;
    }

    public static boolean commentCopyMediaButton() {
        return SettingsStatus.copyMediaCommentButton && on(Settings.COMMENT_COPY_MEDIA_BUTTON);
    }

    public static String changeLikeAnimation() {
        return value(Settings.CHANGE_LIKE_ANIMATION);
    }

    private static final Cached<Float> STORY_RING_SIZE =
            new Cached<>(Pref::loadStoryRingSize, Settings.CUSTOMISE_STORY_RING_SIZE.key);

    public static float customiseStoryRingSize() {
        return STORY_RING_SIZE.get();
    }

    private static float loadStoryRingSize() {
        float size = parseStoryRingSize(value(Settings.CUSTOMISE_STORY_RING_SIZE));
        return size >= 1 ? size : Float.parseFloat(Settings.CUSTOMISE_STORY_RING_SIZE.defaultValue);
    }

    public static float parseStoryRingSize(String value) {
        if (value == null) return 0;
        try {
            float size = Float.parseFloat(value);
            return Float.isFinite(size) && size >= 1 ? size : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    public static boolean disableDoubleTapPost() {
        return lockable(Settings.DISABLE_DOUBLE_TAP_LIKE_POST);
    }
    public static boolean disableDoubleTapReel() {
        return lockable(Settings.DISABLE_DOUBLE_TAP_LIKE_REEL);
    }
    public static boolean disableDoubleTapComment() {
        return lockable(Settings.DISABLE_DOUBLE_TAP_LIKE_COMMENT);
    }
    public static boolean disableDoubleTapMessage() {
        return lockable(Settings.DISABLE_DOUBLE_TAP_LIKE_MESSAGE);
    }
    public static boolean moreOptionsOnPost() {
        return on(Settings.ENABLE_MORE_OPTIONS_ON_POST) && SettingsStatus.moreOptionsOnPost;
    }
    public static boolean downloadWithExternalDownloader() {
        return on(Settings.DOWNLOAD_WITH_EXTERNAL_DOWNLOADER) && SettingsStatus.downloadWithExternalDownloader;
    }

    public static String externalDownloaderPackageName() {
        return removeLineBreaks(SharedPref.getStringPref(Settings.EXTERNAL_DOWNLOADER_PACKAGE_NAME));
    }

    private static final String ACTION_BAR_MIGRATED_SUFFIX = "_visibility_migrated";
    private static final Set<String> STOCK_MAIN_FEED_BUTTONS =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(Constants.AB_CREATE, Constants.AB_NOTIFICATIONS)));
    private static final Set<String> STOCK_USER_PROFILE_BUTTONS = Collections.singleton(Constants.AB_CREATE);
    private static final Set<String> STOCK_CHAT_ACTIONS =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(Constants.AB_AUDIO_CALL_ICON, Constants.AB_VIDEO_CALL_ICON)));
    private static final Cached<Set<String>> MAIN_FEED_ACTION_BAR_BUTTONS = new Cached<>(
            () -> loadAndMigrateActionBarButtons(Settings.ACTION_BAR_MAIN_FEED, true),
            Settings.ACTION_BAR_MAIN_FEED.key, Settings.ACTION_BAR_MAIN_FEED.key + ACTION_BAR_MIGRATED_SUFFIX);
    private static final Cached<Set<String>> USER_PROFILE_ACTION_BAR_BUTTONS = new Cached<>(
            () -> loadAndMigrateActionBarButtons(Settings.ACTION_BAR_USER_PROFILE, false),
            Settings.ACTION_BAR_USER_PROFILE.key, Settings.ACTION_BAR_USER_PROFILE.key + ACTION_BAR_MIGRATED_SUFFIX);

    // Loaded even while features are off, so the one-time migration still runs before the editor reads the key.
    public static Set<String> mainFeedActionBarButtons() {
        Set<String> buttons = MAIN_FEED_ACTION_BAR_BUTTONS.get();
        return SafeStartup.featuresOff() ? STOCK_MAIN_FEED_BUTTONS : availableActionBarButtons(buttons);
    }

    public static Set<String> inboxActionBarButtons() {
        return SafeStartup.featuresOff() ? new HashSet<>()
                : availableActionBarButtons(SharedPref.getSetPref(Settings.ACTION_BAR_INBOX));
    }

    public static boolean hasCustomActionBarButtons(Set<String> buttons) {
        return buttons.contains(Constants.AB_SETTINGS_ICON)
                || buttons.contains(Constants.AB_SAVED_ICON)
                || (buttons.contains(Constants.AB_GHOST_MODE_ICON) && SettingsStatus.ghostSection());
    }

    private static Set<String> availableActionBarButtons(Set<String> buttons) {
        if (SettingsStatus.hideNavigationButtons || !buttons.contains(Constants.AB_SAVED_ICON)) {
            return buttons;
        }

        // Keep the stored choice without forcing a different header when the navigation patch is absent.
        Set<String> available = new HashSet<>(buttons);
        available.remove(Constants.AB_SAVED_ICON);
        return available;
    }

    public static Set<String> userProfileActionBarButtons() {
        Set<String> buttons = USER_PROFILE_ACTION_BAR_BUTTONS.get();
        return SafeStartup.featuresOff() ? STOCK_USER_PROFILE_BUTTONS : buttons;
    }

    private static Set<String> loadAndMigrateActionBarButtons(StringSetting setting, boolean home) {
        Set<String> buttons = SharedPref.getSetPref(setting);
        Context context = Utils.getContext();
        var preferences = context == null ? null
                : context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
        String migratedKey = setting.key + ACTION_BAR_MIGRATED_SUFFIX;
        if (preferences != null && preferences.getBoolean(migratedKey, false)) return buttons;

        String createKey = Settings.HIDE_HOME_CREATE_BUTTON.key;
        String notificationsKey = Settings.HIDE_HOME_NOTIFICATIONS_BUTTON.key;
        buttons = new HashSet<>(buttons);
        boolean hideCreate = buttons.remove("HIDE_CREATE");
        if (home && preferences != null) hideCreate |= preferences.getBoolean(createKey, false);
        if (!hideCreate) buttons.add(Constants.AB_CREATE);
        if (home) {
            boolean hideNotifications = buttons.remove("HIDE_NOTIFICATIONS");
            if (preferences != null) hideNotifications |= preferences.getBoolean(notificationsKey, false);
            if (!hideNotifications) buttons.add(Constants.AB_NOTIFICATIONS);
        }
        if (preferences != null) {
            var editor = preferences.edit().putStringSet(setting.key, buttons).putBoolean(migratedKey, true);
            if (home) editor.remove(createKey).remove(notificationsKey);
            editor.apply();
        }
        return buttons;
    }

    public static Set<String> chatActionBarButtons() {
        return SafeStartup.featuresOff() ? new HashSet<>() : SharedPref.getSetPref(Settings.ACTION_BAR_CHAT);
    }

    private static final String CHAT_CALL_ICONS_INITIALIZED_KEY = "action_bar_chat_call_icons_initialized";
    private static final Cached<Set<String>> CHAT_ACTIONS_WITH_CALL_DEFAULTS = new Cached<>(
            Pref::loadChatActionsWithCallDefaults,
            Settings.ACTION_BAR_CHAT.key, CHAT_CALL_ICONS_INITIALIZED_KEY);

    public static Set<String> chatActionsWithCallDefaults() {
        Set<String> actions = CHAT_ACTIONS_WITH_CALL_DEFAULTS.get();
        return SafeStartup.featuresOff() ? STOCK_CHAT_ACTIONS : actions;
    }

    private static synchronized Set<String> loadChatActionsWithCallDefaults() {
        Set<String> actions = SharedPref.getSetPref(Settings.ACTION_BAR_CHAT);
        Context context = Utils.getContext();
        var preferences = context == null ? null
                : context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
        String initializedKey = CHAT_CALL_ICONS_INITIALIZED_KEY;
        if (preferences != null && preferences.getBoolean(initializedKey, false)) return actions;

        // Without this marker, an empty call selection could mean either first use or both icons hidden.
        actions = new HashSet<>(actions);
        actions.add(Constants.AB_AUDIO_CALL_ICON);
        actions.add(Constants.AB_VIDEO_CALL_ICON);
        if (preferences != null) {
            preferences.edit().putStringSet(Settings.ACTION_BAR_CHAT.key, actions)
                    .putBoolean(initializedKey, true).apply();
        }
        return actions;
    }

    public static boolean showChatAudioCallButton(boolean available) {
        return available && chatActionsWithCallDefaults().contains(Constants.AB_AUDIO_CALL_ICON);
    }

    public static boolean showChatVideoCallButton(boolean available) {
        return available && chatActionsWithCallDefaults().contains(Constants.AB_VIDEO_CALL_ICON);
    }

    public static Set<String> filterStoryByType() {
        return SafeStartup.featuresOff() ? new HashSet<>() : SharedPref.getSetPref(Settings.FILTER_STORY_BY_TYPE);
    }

    public static Set<String> filterStoryByUserType() {
        return SafeStartup.featuresOff() ? new HashSet<>() : SharedPref.getSetPref(Settings.FILTER_STORY_BY_USER_TYPE);
    }

    public static int parseStoryItemCount(String value, int fallback) {
        try {
            int count = Integer.parseInt(value);
            return count > 0 ? count : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static int storyItemCount(StringSetting setting) {
        return parseStoryItemCount(SharedPref.getStringPref(setting), Integer.parseInt(setting.defaultValue));
    }

    public static boolean inboxLock() {
        return SharedPref.getBooleanPref(Settings.INBOX_LOCK);
    }

    public static boolean inboxLockNotifications() {
        return SharedPref.getBooleanPref(Settings.INBOX_LOCK_NOTIFICATIONS);
    }

    public static boolean openSettingsOnLaunch() {
        return on(Settings.OPEN_SETTINGS_ON_LAUNCH);
    }

    /** 0 when off or not a number; auto clear itself does not run while features are off. */
    public static long autoClearCacheMb() {
        try {
            return Math.max(0, Long.parseLong(SharedPref.getStringPref(Settings.AUTO_CLEAR_CACHE_MB).trim()));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static final Cached<Boolean> PIN_RECIPIENTS =
            new Cached<>(() -> on(Settings.PIN_RECIPIENTS), Settings.PIN_RECIPIENTS.key);

    public static boolean pinRecipients() {
        return SettingsStatus.pinRecipients && PIN_RECIPIENTS.get();
    }

    private static final Cached<Boolean> HIDDEN_CHATS =
            new Cached<>(() -> SharedPref.getBooleanPref(Settings.HIDDEN_CHATS), Settings.HIDDEN_CHATS.key);

    public static boolean hiddenChats() {
        return HIDDEN_CHATS.get();
    }

    public static boolean hiddenChatsMute() {
        return SharedPref.getBooleanPref(Settings.HIDDEN_CHATS_MUTE);
    }

    /** "background", "inbox" or "manual": when opened hidden chats are hidden again (hidden_chats_hide_again). */
    public static String hiddenChatsHideAgain() {
        return value(Settings.HIDDEN_CHATS_HIDE_AGAIN);
    }

    public static int hiddenChatsTaps() {
        try {
            return Integer.parseInt(SharedPref.getStringPref(Settings.HIDDEN_CHATS_TAPS));
        } catch (NumberFormatException e) {
            return 3;
        }
    }

    /** Drops every cached setting; for writes off the main thread, whose change callbacks arrive later. */
    public static void invalidateCaches() {
        Cached.invalidateAll();
        FOCUS_LOCK_SELECTIONS.clear();
    }

    /**
     * A value computed from piko_settings and kept until one of {@code keys} changes, so hooks that
     * run on every render skip the reads. Until the change listener is registered it reads each time.
     */
    public static final class Cached<T> {
        private static final List<Cached<?>> ALL = new CopyOnWriteArrayList<>();
        private final Supplier<T> loader;
        private final Predicate<SharedPreferences.OnSharedPreferenceChangeListener> registrar;
        private final String[] keys;
        // SharedPreferences holds listeners weakly, so the cache keeps its own alive.
        private final SharedPreferences.OnSharedPreferenceChangeListener listener =
                (preferences, key) -> onChanged(key);
        private volatile T value;
        private boolean listening;

        public Cached(Supplier<T> loader, String... keys) {
            this(loader, Cached::listenToSettings, keys);
        }

        Cached(Supplier<T> loader,
               Predicate<SharedPreferences.OnSharedPreferenceChangeListener> registrar,
               String... keys) {
            this.loader = loader;
            this.registrar = registrar;
            this.keys = keys;
            ALL.add(this);
        }

        static void invalidateAll() {
            for (Cached<?> cached : ALL) {
                cached.onChanged(null);
            }
        }

        public T get() {
            T current = value;
            if (current != null) return current;
            synchronized (this) {
                if (value != null) return value;
                // Listening before the read, so a change made during it still clears the result.
                if (!listening) listening = register();
                T loaded = loader.get();
                if (listening) value = loaded;
                return loaded;
            }
        }

        synchronized void onChanged(String key) {
            // A null key means the whole file was cleared.
            if (key == null) {
                value = null;
                return;
            }
            for (String watched : keys) {
                if (watched.equals(key)) {
                    value = null;
                    return;
                }
            }
        }

        private boolean register() {
            try {
                return registrar.test(listener);
            } catch (RuntimeException e) {
                Logger.printException(() -> "Failed to listen for settings changes", e);
                return false;
            }
        }

        private static boolean listenToSettings(SharedPreferences.OnSharedPreferenceChangeListener listener) {
            return SharedPref.registerOnSharedPreferenceChangeListener(listener);
        }
    }
}
