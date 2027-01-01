/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/

package app.morphe.extension.instagram.settings;

import android.os.Build;

import app.morphe.extension.instagram.patches.BrowserUpdates;
import app.morphe.extension.instagram.patches.comment.CopyMediaImage;
import app.morphe.extension.instagram.patches.navigation.NavigationBarPatch;
import app.morphe.extension.instagram.patches.uploads.UploadMetadata;
import java.util.TreeMap;

import app.morphe.extension.instagram.patches.location.FakePlaces;
import static app.morphe.extension.instagram.utils.IgStr.str;

public class SettingsStatus {
    public static TreeMap<String, Boolean> FLAGS = new TreeMap<>();

    public static boolean theme = false;
    public static boolean addSettings = false;
    public static boolean homeLongPressSettings = false;
    public static boolean limitTracking = false;
    public static boolean stripUploadMetadata = false;

    //Ads section.
    public static boolean disableAds = false;

    public static boolean hideSuggestedContent = false;
    public static boolean hideMetaAi = false;
    public static boolean adsSection() {
        return (disableAds || hideSuggestedContent || hideMetaAi);
    }

    //Filter content
    public static boolean storyFilters = false;
    public static boolean filterContentSection(){return storyFilters; }

    //Ghost section.
    public static boolean viewStoriesAnonymously = false;
    public static boolean markStorySeenOnInteraction = false;
    public static boolean markEarlierStoriesSeen = false;
    public static boolean advanceStory = false;
    public static boolean pauseReelsWatchHistory = false;
    public static boolean viewLiveAnonymously = false;
    public static boolean disableScreenshotDetection = false;
    public static boolean disableTypingStatus = false;
    public static boolean viewDmAnonymously = false;
    public static boolean markAsReadAfterReply = false;
    public static boolean dmGhostChats = false;
    public static boolean keepSeenLocally = false;
    public static boolean saveDeletedMessages = false;
    public static boolean dmMediaVault = false;
    public static boolean fakeLocation = false;
    public static boolean ghostSection() {
        return (viewStoriesAnonymously || pauseReelsWatchHistory || viewLiveAnonymously || disableScreenshotDetection || disableTypingStatus || viewDmAnonymously || markAsReadAfterReply || keepSeenLocally || fakeLocation);
    }

    //DM section
    public static boolean disableDisappearingMessagesGesture = false;
    public static boolean unlimitedReplaysOnEphemeralMedia = false;
    public static boolean markVisualMessagesSeen = false;
    public static boolean markChatAsRead = false;
    public static boolean inboxLock = false;
    public static boolean hiddenChats = false;
    public static boolean hiddenChatsShare = false;
    public static boolean pinRecipients = false;
    public static boolean chatPreview = false;
    public static boolean notesPauseOtherAudio = false;
    public static boolean sendKeyboardGifs = false;
    public static boolean sendAudioAsVoice = false;
    public static boolean stopVisualMessageAutoAdvance = false;
    public static boolean exactLastActive = false;
    public static boolean activityAlerts = false;
    public static boolean dmSection(){ return markChatAsRead || unlimitedReplaysOnEphemeralMedia || saveDeletedMessages || dmMediaVault || inboxLock || hiddenChats || pinRecipients || chatPreview || notesPauseOtherAudio || disableDisappearingMessagesGesture || sendKeyboardGifs || sendAudioAsVoice || stopVisualMessageAutoAdvance || exactLastActive || activityAlerts ;}

    //Story section
    public static boolean customiseStoryTimestamp = false;
    public static boolean viewStoryMentions = false;
    public static boolean disableStoryFlipping = false;
    public static boolean disableStorySwipeUpReply = false;
    public static boolean loopStory = false;
    public static boolean customiseStoryRingSize = false;
    public static boolean storyAutoSave = false;
    public static boolean storyPlayback = false;
    public static boolean storyMute = false;
    public static boolean searchStoryViewers = false;
    public static boolean copyStoryLink = false;
    public static boolean storyStickerVideos = false;
    public static boolean hideStoryMidcards = false;
    public static boolean storyPollVoteCounts = false;
    public static boolean storySection() {
        return (storyFilters || customiseStoryTimestamp || viewStoryMentions || disableStoryFlipping || disableStorySwipeUpReply || loopStory || customiseStoryRingSize || storyAutoSave || storyPlayback || storyMute || searchStoryViewers || copyStoryLink || storyStickerVideos || hideStoryMidcards || storyPollVoteCounts);
    }

    //Links section.
    public static boolean openLinksExternally = false;
    public static boolean browserFilter = false;
    public static boolean sanitizeShareLinks = false;
    public static boolean customSharingDomain = false;
    public static boolean detectLinksInText = false;
    public static boolean holdSendCopyLink = false;
    public static boolean linksSection() {
        return (openLinksExternally || browserFilter || sanitizeShareLinks || customSharingDomain || detectLinksInText || holdSendCopyLink);
    }

    //Distraction-Free section.
    public static boolean disableStories = false;
    public static boolean disableHighlights = false;
    public static boolean disableExplore = false;
    public static boolean disableComments = false;
    public static boolean hideStoriesTray = false;
    public static boolean hideHiddenRequests = false;
    public static boolean hideNotesTray = false;
    public static boolean limitFollowingFeed = false;
    public static boolean hideFeedPosts = false;
    public static boolean disableFeedAutoRefresh = false;
    public static boolean hideGroupCreationOnSharesheet = false;
    public static boolean disableReelsScrolling = false;
    public static boolean disableSwipeToCreate = false;
    public static boolean focusLock = false;
    public static boolean disableVideoAutoplay = false;
    public static boolean disableDoubleTapLike = false;
    public static boolean hideFollowButton = false;
    public static boolean disableDiscoverPeople = false;
    public static boolean hideLikes = false;
    public static boolean hideShareButton = false;
    public static boolean hideSaveButtons = false;
    public static boolean hideReshareButton = false;
    public static boolean hideCommentEmojiBar = false;
    public static boolean hideCommentGiftsButton = false;
    public static boolean hideReelsVisualSearch = false;
    public static boolean hideReelsSocialContext = false;
    public static boolean hideProfileNotesBubble = false;
    public static boolean hideThreadsButton = false;
    public static boolean hideFriendsMap = false;
    public static boolean hideRecentSearches = false;
    public static boolean squareExploreGrid = false;
    public static boolean exploreTab = false;
    public static boolean exploreFeed = false;
    public static boolean hideSearchSuggestions = false;

    public static boolean exploreSection() {
        return exploreTab || exploreFeed || hideSearchSuggestions || disableExplore || hideRecentSearches
                || restoreAccountSearch || squareExploreGrid;
    }

    public static boolean hideReelsCommentBar = false;
    public static boolean hideChatBlendButton = false;
    public static boolean hideInboxInstants = false;
    public static boolean hideReelsTabHeader = false;
    public static boolean restoreAccountSearch = false;
    public static boolean hideMuse = false;
    public static boolean hideMetaPromotions = false;
    public static boolean hideAudioUnavailableToast = false;
    public static boolean hideCounts = false;
    public static boolean distractionFreeSection() {
        return (hideFollowButton || disableDoubleTapLike || hideHiddenRequests || hideNotesTray || disableHighlights || disableStories || disableExplore || disableComments || hideStoriesTray || limitFollowingFeed || hideFeedPosts || disableFeedAutoRefresh || disableVideoAutoplay || disableDiscoverPeople || recommendedFlags || hideGroupCreationOnSharesheet || hideReshareButton || hideSaveButtons || hideLikes || hideShareButton || disableReelsScrolling || disableSwipeToCreate || focusLock
                || hideCommentEmojiBar || hideCommentGiftsButton || hideReelsVisualSearch || hideReelsSocialContext || hideProfileNotesBubble || hideThreadsButton || hideFriendsMap
                || hideRecentSearches || squareExploreGrid || hideReelsCommentBar || hideChatBlendButton || hideInboxInstants || hideReelsTabHeader
                || restoreAccountSearch || hideMuse || hideCounts || hideMetaPromotions || hideAudioUnavailableToast);
    }

    public static boolean changeLikeAnimation = false;
    public static boolean changeAppIcon = false;
    public static boolean followBackIndicator = false;
    public static boolean followListNonFollowerBadge = false;
    public static boolean exactProfileCounts = false;
    public static boolean profileAnalyzer = false;
    public static boolean squareProfileGrid = false;
    public static boolean profileSavedTab = false;
    public static boolean hideProfileGridReels = false;
    public static boolean profileReelsSort = false;
    public static boolean profileJustWatched = false;
    public static boolean reorderHighlights = false;
    public static boolean confirmFollow = false;
    public static boolean confirmFeedLike = false;
    public static boolean confirmReelLike = false;
    public static boolean confirmReelRepost = false;
    public static boolean confirmComment = false;
    public static boolean confirmCommentSheet = false;
    public static boolean confirmUnfollow = false;
    public static boolean confirmFeedRepost = false;
    public static boolean confirmStoryLike = false;
    public static boolean confirmStoryReaction = false;
    public static boolean confirmCall = false;
    public static boolean confirmFollowRequest = false;
    public static boolean confirmRefresh = false;
    public static boolean confirmCommentLike = false;
    public static boolean confirmDisappearingMessages = false;
    public static boolean confirmDmReactions = false;
    public static boolean confirmVoiceMessages = false;
    public static boolean confirmGroupChats = false;
    public static boolean confirmChatMessages = false;
    public static boolean confirmDmActionsSection() {
        return confirmDisappearingMessages || confirmDmReactions || confirmVoiceMessages || confirmGroupChats
                || confirmChatMessages;
    }
    public static boolean confirmDoubleTapLike = false;
    public static boolean refreshControls = false;
    public static boolean confirmationsSection() {
        return confirmFollow || confirmFeedLike || confirmReelLike || confirmReelRepost || confirmComment || confirmCommentSheet
                || confirmUnfollow || confirmFeedRepost || confirmStoryLike || confirmStoryReaction || confirmCall || confirmFollowRequest
                || confirmRefresh || confirmCommentLike || confirmDmActionsSection() || confirmDoubleTapLike;
    }
    public static boolean resumeReelsAfterScrolling = false;
    public static boolean openReelsOnFollowing = false;
    public static boolean playbackSpeedControls = false;
    public static boolean defaultPlaybackSpeed = false;
    public static boolean longVideoControls = false;
    public static boolean reelsPlayerOptions = false;
    public static boolean reelsAutoScroll = false;
    public static boolean reelsHoldToPause = false;
    public static boolean pipForVideos = false;
    public static boolean keepOtherAudio = false;
    public static boolean feedLongPressPreview = false;
    public static boolean addByLink = false;
    public static boolean improveImageViewing = false;
    public static boolean copyCommentButton = false;
    public static boolean copyTextOnLongPress = false;
    public static boolean copyMediaCommentButton = false;
    public static boolean saveMediaCommentButton = false;
    public static boolean removeEmptyBottomSpace = false;
    public static boolean moreOptionsOnPost = false;
    public static boolean moreOptionsOnProfile = false;
    public static boolean disableAppHaptics = false;
    public static boolean profileSection() {
        return followBackIndicator || followListNonFollowerBadge || profileAnalyzer || exactProfileCounts || squareProfileGrid
                || profileSavedTab || hideProfileGridReels || profileReelsSort || profileJustWatched || reorderHighlights;
    }
    // Instagram's PiP view needs Android 15; its row is hidden below it.
    public static boolean playbackSection() {
        return resumeReelsAfterScrolling || openReelsOnFollowing || playbackSpeedControls || defaultPlaybackSpeed || longVideoControls || reelsPlayerOptions || reelsAutoScroll
                || reelsHoldToPause || (pipForVideos && Build.VERSION.SDK_INT >= 35) || keepOtherAudio;
    }
    public static boolean postsAndLinksSection() {
        return linksSection() || moreOptionsOnPost || improveImageViewing || feedLongPressPreview || copyCommentButton
                || copyMediaCommentButton || saveMediaCommentButton || copyTextOnLongPress || confirmationsSection() || refreshControls;
    }

    //Font section.
    public static boolean customFont = false;
    public static boolean customEmojiFont = false;
    public static boolean fontSection(){ return customFont || customEmojiFont; }

    //Download section.
    public static boolean downloadMedia = false;
    public static boolean feedDownloadButton = false;
    public static boolean reelDownloadButton = false;
    public static boolean storyDownloadButton = false;
    public static boolean audioPageDownloadButton = false;
    public static boolean galleryPicker = false;
    public static boolean storyStickerGallery = false;
    public static boolean downloadVoiceMessage = false;
    public static boolean downloadWithExternalDownloader = false;
    public static boolean downloadSection(){return (SettingsStatus.downloadMedia || saveMediaCommentButton || downloadVoiceMessage || SettingsStatus.downloadWithExternalDownloader || instantsDownload);}

    //Instants Section
    public static boolean instantsDownload = false;
    public static boolean instantsSeen = false;
    public static boolean disableInstantsCreation = false;
    public static boolean confirmInstantVideo = false;
    public static boolean confirmInstantReaction = false;
    public static boolean instantsUpload = false;
    public static boolean instantsSection() {
        return instantsDownload || instantsSeen || disableInstantsCreation || confirmInstantVideo || confirmInstantReaction
                || instantsUpload;
    }

    //Navigation Section
    public static boolean hideNavigationButtons = false;

    public static boolean floatingTabBar = false;
    public static boolean swipeBetweenTabs = false;
    public static boolean tabShortcuts = false;

    // Developer section.
    public static boolean enableDeveloperOptions = false;
    public static boolean recommendedFlags = false;
    public static boolean developerOptionsSection() {
        return (enableDeveloperOptions || recommendedFlags);
    }

    /**
     * Called once, in InstagramAppShell.onCreate. Each applied patch sets its field above at the start of this
     * method, through its first register, so this body has to stay here rather than behind a call.
     */
    public static void load() {
        if (fakeLocation) FakePlaces.preload();
        if (copyMediaCommentButton) CopyMediaImage.cleanupOnStartup();
        if (stripUploadMetadata) UploadMetadata.cleanupOnStartup();
        if (browserFilter) BrowserUpdates.install();
        // Registering the callback here avoids an extra Instagram startup hook.
        if (hideNavigationButtons) NavigationBarPatch.registerStartupFeed();
    }

    /** Each patch's title and whether it was applied. Built on first use, because every title is a resource lookup. */
    public static TreeMap<String, Boolean> patchStatus() {
        if (FLAGS.isEmpty()) loadPatchStatus();
        return FLAGS;
    }

    private static void loadPatchStatus() {
        FLAGS.put(str("spookd_patch_theme"), SettingsStatus.theme);
        FLAGS.put(str("spookd_patch_settings"), SettingsStatus.addSettings);
        FLAGS.put(str("spookd_patch_home_long_press_settings"), SettingsStatus.homeLongPressSettings);
        FLAGS.put(str("spookd_disable_reels_scrolling"), SettingsStatus.disableReelsScrolling);
        FLAGS.put(str("spookd_limit_tracking"), SettingsStatus.limitTracking);
        FLAGS.put(str("spookd_strip_upload_metadata"), SettingsStatus.stripUploadMetadata);
        FLAGS.put(str("spookd_browser_filter"), SettingsStatus.browserFilter);
        FLAGS.put(str("spookd_disable_ads"),SettingsStatus.disableAds);
        FLAGS.put(str("spookd_hide_suggested_content"),SettingsStatus.hideSuggestedContent);
        FLAGS.put(str("spookd_hide_meta_ai"), SettingsStatus.hideMetaAi);

        FLAGS.put(str("spookd_category_hide_navigation_buttons"),SettingsStatus.hideNavigationButtons);
        FLAGS.put(str("spookd_floating_tab_bar"), SettingsStatus.floatingTabBar);
        FLAGS.put(str("spookd_swipe_between_tabs"), SettingsStatus.swipeBetweenTabs);
        FLAGS.put(str("spookd_tab_shortcuts"), SettingsStatus.tabShortcuts);

        FLAGS.put(str("spookd_category_downloads"),SettingsStatus.downloadMedia);
        FLAGS.put(str("spookd_download_voice_media"),SettingsStatus.downloadVoiceMessage);
        FLAGS.put(str("spookd_download_with_external_downloader"),SettingsStatus.downloadWithExternalDownloader);
        FLAGS.put(str("spookd_gallery_picker"), SettingsStatus.galleryPicker);
        FLAGS.put(str("spookd_story_sticker_gallery"), SettingsStatus.storyStickerGallery);
        FLAGS.put(str("spookd_more_profile_options"),SettingsStatus.moreOptionsOnProfile);
        FLAGS.put(str("spookd_enable_more_options_on_post"),SettingsStatus.moreOptionsOnPost);
        FLAGS.put(str("spookd_disable_video_autoplay"),SettingsStatus.disableVideoAutoplay);
        FLAGS.put(str("spookd_remove_empty_bottom_space"),SettingsStatus.removeEmptyBottomSpace);
        FLAGS.put(str("spookd_save_media_comment"),SettingsStatus.saveMediaCommentButton);
        FLAGS.put(str("spookd_copy_media_comment"), SettingsStatus.copyMediaCommentButton);
        FLAGS.put(str("spookd_copy_comment"),SettingsStatus.copyCommentButton);
        FLAGS.put(str("spookd_copy_text_on_long_press"), SettingsStatus.copyTextOnLongPress);
        FLAGS.put(str("spookd_hide_reshare_button"),SettingsStatus.hideReshareButton);
        FLAGS.put(str("spookd_hide_save_buttons"), SettingsStatus.hideSaveButtons);
        FLAGS.put(str("spookd_hide_likes"), SettingsStatus.hideLikes);
        FLAGS.put(str("spookd_hide_counts"), SettingsStatus.hideCounts);
        FLAGS.put(str("spookd_hide_share_button"), SettingsStatus.hideShareButton);
        FLAGS.put(str("spookd_improve_image_viewing"),SettingsStatus.improveImageViewing);
        FLAGS.put(str("spookd_resume_reels_after_scrolling"), SettingsStatus.resumeReelsAfterScrolling);
        FLAGS.put(str("spookd_open_reels_on_following"), SettingsStatus.openReelsOnFollowing);
        FLAGS.put(str("spookd_playback_speed_controls"), SettingsStatus.playbackSpeedControls);
        FLAGS.put(str("spookd_default_playback_speed"), SettingsStatus.defaultPlaybackSpeed);
        FLAGS.put(str("spookd_long_video_controls"), SettingsStatus.longVideoControls);
        FLAGS.put(str("spookd_reels_player_options"), SettingsStatus.reelsPlayerOptions);
        FLAGS.put(str("spookd_reels_auto_scroll"), SettingsStatus.reelsAutoScroll);
        FLAGS.put(str("spookd_reels_hold_to_pause"), SettingsStatus.reelsHoldToPause);
        FLAGS.put(str("spookd_pip_for_videos"), SettingsStatus.pipForVideos);
        FLAGS.put(str("spookd_keep_other_audio"), SettingsStatus.keepOtherAudio);
        FLAGS.put(str("spookd_feed_long_press_preview"), SettingsStatus.feedLongPressPreview);
        FLAGS.put(str("spookd_add_by_link"), SettingsStatus.addByLink);
        FLAGS.put(str("spookd_hide_reels_comment_bar"), SettingsStatus.hideReelsCommentBar);
        FLAGS.put(str("spookd_unlimited_replays"),SettingsStatus.unlimitedReplaysOnEphemeralMedia);
        FLAGS.put(str("spookd_disable_disappearing_messages_gesture"), SettingsStatus.disableDisappearingMessagesGesture);
        FLAGS.put(str("spookd_send_keyboard_gifs"), SettingsStatus.sendKeyboardGifs);
        FLAGS.put(str("spookd_send_audio_as_voice"), SettingsStatus.sendAudioAsVoice);
        FLAGS.put(str("spookd_stop_visual_message_auto_advance"), SettingsStatus.stopVisualMessageAutoAdvance);
        FLAGS.put(str("spookd_mark_visual_messages_seen_manually"), SettingsStatus.markVisualMessagesSeen);
        FLAGS.put(str("spookd_exact_last_active"), SettingsStatus.exactLastActive);
        FLAGS.put(str("spookd_activity_alerts"), SettingsStatus.activityAlerts);

        FLAGS.put(str("spookd_customise_story_timestamp"),SettingsStatus.customiseStoryTimestamp);
        FLAGS.put(str("spookd_disable_story_flipping"),SettingsStatus.disableStoryFlipping);
        FLAGS.put(str("spookd_disable_story_swipe_up_reply"), SettingsStatus.disableStorySwipeUpReply);
        FLAGS.put(str("spookd_loop_story"),SettingsStatus.loopStory);
        FLAGS.put(str("spookd_view_story_mentions"),SettingsStatus.viewStoryMentions);
        FLAGS.put(str("spookd_story_auto_save"), SettingsStatus.storyAutoSave);
        FLAGS.put(str("spookd_story_playback_options"), SettingsStatus.storyPlayback);
        FLAGS.put(str("spookd_mute_stories"), SettingsStatus.storyMute);
        FLAGS.put(str("spookd_search_story_viewers"), SettingsStatus.searchStoryViewers);
        FLAGS.put(str("spookd_copy_story_link"), SettingsStatus.copyStoryLink);
        FLAGS.put(str("spookd_story_sticker_videos"), SettingsStatus.storyStickerVideos);
        FLAGS.put(str("spookd_hide_story_midcards"), SettingsStatus.hideStoryMidcards);
        FLAGS.put(str("spookd_story_poll_vote_counts"), SettingsStatus.storyPollVoteCounts);
        FLAGS.put(str("spookd_follow_back_indicator"),SettingsStatus.followBackIndicator);
        FLAGS.put(str("spookd_exact_profile_counts"), SettingsStatus.exactProfileCounts);
        FLAGS.put(str("spookd_profile_analyzer"), SettingsStatus.profileAnalyzer);
        FLAGS.put(str("spookd_square_profile_grid"), SettingsStatus.squareProfileGrid);
        FLAGS.put(str("spookd_profile_saved_tab"), SettingsStatus.profileSavedTab);
        FLAGS.put(str("spookd_hide_profile_grid_reels"), SettingsStatus.hideProfileGridReels);
        FLAGS.put(str("spookd_profile_reels_sort"), SettingsStatus.profileReelsSort);
        FLAGS.put(str("spookd_profile_just_watched"), SettingsStatus.profileJustWatched);
        FLAGS.put(str("spookd_reorder_highlights"), SettingsStatus.reorderHighlights);
        FLAGS.put(str("spookd_confirm_follow"), SettingsStatus.confirmFollow);
        FLAGS.put(str("spookd_patch_confirm_feed_like"), SettingsStatus.confirmFeedLike);
        FLAGS.put(str("spookd_patch_confirm_reel_like"), SettingsStatus.confirmReelLike);
        FLAGS.put(str("spookd_patch_confirm_reel_repost"), SettingsStatus.confirmReelRepost);
        FLAGS.put(str("spookd_patch_confirm_comment_box"), SettingsStatus.confirmComment);
        FLAGS.put(str("spookd_patch_confirm_comment_sheet"), SettingsStatus.confirmCommentSheet);
        FLAGS.put(str("spookd_confirm_unfollow"), SettingsStatus.confirmUnfollow);
        FLAGS.put(str("spookd_patch_confirm_feed_repost"), SettingsStatus.confirmFeedRepost);
        FLAGS.put(str("spookd_patch_confirm_story_like"), SettingsStatus.confirmStoryLike);
        FLAGS.put(str("spookd_patch_confirm_story_reaction"), SettingsStatus.confirmStoryReaction);
        FLAGS.put(str("spookd_confirm_call"), SettingsStatus.confirmCall);
        FLAGS.put(str("spookd_confirm_follow_request"), SettingsStatus.confirmFollowRequest);
        FLAGS.put(str("spookd_confirm_refresh"), SettingsStatus.confirmRefresh);
        FLAGS.put(str("spookd_confirm_comment_like"), SettingsStatus.confirmCommentLike);
        FLAGS.put(str("spookd_confirm_double_tap_like"), SettingsStatus.confirmDoubleTapLike);
        FLAGS.put(str("spookd_patch_confirm_disappearing"), SettingsStatus.confirmDisappearingMessages);
        FLAGS.put(str("spookd_patch_confirm_dm_reactions"), SettingsStatus.confirmDmReactions);
        FLAGS.put(str("spookd_patch_confirm_voice_messages"), SettingsStatus.confirmVoiceMessages);
        FLAGS.put(str("spookd_patch_confirm_group_chats"), SettingsStatus.confirmGroupChats);
        FLAGS.put(str("spookd_patch_confirm_chat_messages"), SettingsStatus.confirmChatMessages);
        FLAGS.put(str("spookd_patch_refresh_controls"), SettingsStatus.refreshControls);
        FLAGS.put(str("spookd_disable_discover_people"),SettingsStatus.disableDiscoverPeople);
        FLAGS.put(str("spookd_customise_story_ring_size"),SettingsStatus.customiseStoryRingSize);

        FLAGS.put(str("spookd_app_icon"), SettingsStatus.changeAppIcon);
        FLAGS.put(str("spookd_change_like_animation"),SettingsStatus.changeLikeAnimation);
        FLAGS.put(str("spookd_inbox_lock"),SettingsStatus.inboxLock);
        FLAGS.put(str("spookd_hidden_chats"),SettingsStatus.hiddenChats);
        FLAGS.put(str("spookd_pin_recipients"), SettingsStatus.pinRecipients);

        FLAGS.put(str("spookd_disable_double_tap_to_like"),SettingsStatus.disableDoubleTapLike);
        FLAGS.put(str("spookd_hide_group_creation_button_on_sharesheet"),SettingsStatus.hideGroupCreationOnSharesheet);
        FLAGS.put(str("spookd_hide_follow_button"), SettingsStatus.hideFollowButton);
        FLAGS.put(str("spookd_limit_following_feed"),SettingsStatus.limitFollowingFeed);
        FLAGS.put(str("spookd_hide_feed_posts"),SettingsStatus.hideFeedPosts);
        FLAGS.put(str("spookd_disable_feed_auto_refresh"), SettingsStatus.disableFeedAutoRefresh);
        FLAGS.put(str("spookd_hide_notes_tray"),SettingsStatus.hideNotesTray);
        FLAGS.put(str("spookd_hide_stories_tray"),SettingsStatus.hideStoriesTray);
        FLAGS.put(str("spookd_hide_hidden_requests"),SettingsStatus.hideHiddenRequests);
        FLAGS.put(str("spookd_disable_comments"),SettingsStatus.disableComments);
        FLAGS.put(str("spookd_disable_explore"),SettingsStatus.disableExplore);
        FLAGS.put(str("spookd_disable_highlights"),SettingsStatus.disableHighlights);
        FLAGS.put(str("spookd_disable_stories"),SettingsStatus.disableStories);
        FLAGS.put(str("spookd_disable_swipe_to_create"), SettingsStatus.disableSwipeToCreate);
        FLAGS.put(str("spookd_focus_lock"), SettingsStatus.focusLock);
        FLAGS.put(str("spookd_hide_comment_emoji_bar"), SettingsStatus.hideCommentEmojiBar);
        FLAGS.put(str("spookd_hide_comment_gifts_button"), SettingsStatus.hideCommentGiftsButton);
        FLAGS.put(str("spookd_hide_reels_visual_search"), SettingsStatus.hideReelsVisualSearch);
        FLAGS.put(str("spookd_hide_profile_notes_bubble"), SettingsStatus.hideProfileNotesBubble);
        FLAGS.put(str("spookd_hide_threads_button"), SettingsStatus.hideThreadsButton);
        FLAGS.put(str("spookd_hide_friends_map"), SettingsStatus.hideFriendsMap);
        FLAGS.put(str("spookd_hide_recent_searches"), SettingsStatus.hideRecentSearches);
        FLAGS.put(str("spookd_restore_account_search"), SettingsStatus.restoreAccountSearch);
        FLAGS.put(str("spookd_hide_muse"), SettingsStatus.hideMuse);
        FLAGS.put(str("spookd_hide_meta_promotions"), SettingsStatus.hideMetaPromotions);
        FLAGS.put(str("spookd_hide_audio_unavailable_toast"), SettingsStatus.hideAudioUnavailableToast);
        FLAGS.put(str("spookd_square_explore_grid"), SettingsStatus.squareExploreGrid);
        FLAGS.put(str("spookd_explore_tab"), SettingsStatus.exploreTab);
        FLAGS.put(str("spookd_explore_feed_mode"), SettingsStatus.exploreFeed);
        FLAGS.put(str("spookd_hide_search_suggestions"), SettingsStatus.hideSearchSuggestions);
        FLAGS.put(str("spookd_hide_reels_social_context"), SettingsStatus.hideReelsSocialContext);
        FLAGS.put(str("spookd_chat_preview"), SettingsStatus.chatPreview);
        FLAGS.put(str("spookd_notes_pause_other_audio"), SettingsStatus.notesPauseOtherAudio);
        FLAGS.put(str("spookd_hide_reels_comment_bar"), SettingsStatus.hideReelsCommentBar);
        FLAGS.put(str("spookd_hide_chat_blend_button"), SettingsStatus.hideChatBlendButton);
        FLAGS.put(str("spookd_hide_inbox_instants"), SettingsStatus.hideInboxInstants);
        FLAGS.put(str("spookd_hide_reels_tab_header"), SettingsStatus.hideReelsTabHeader);
        FLAGS.put(str("spookd_disable_app_haptics"), SettingsStatus.disableAppHaptics);

        FLAGS.put(str("spookd_view_dm_anonymously"),SettingsStatus.viewDmAnonymously);
        FLAGS.put(str("spookd_mark_seen_on"), SettingsStatus.markAsReadAfterReply);
        FLAGS.put(str("spookd_dm_ghost_mode"), SettingsStatus.dmGhostChats);
        FLAGS.put(str("spookd_keep_seen_locally"), SettingsStatus.keepSeenLocally);
        FLAGS.put(str("spookd_save_deleted_messages"),SettingsStatus.saveDeletedMessages);
        FLAGS.put(str("spookd_dm_media_vault"),SettingsStatus.dmMediaVault);
        FLAGS.put(str("spookd_disable_screenshot_detection"),SettingsStatus.disableScreenshotDetection);
        FLAGS.put(str("spookd_disable_typing_status"),SettingsStatus.disableTypingStatus);
        FLAGS.put(str("spookd_view_live_anonymously"),SettingsStatus.viewLiveAnonymously);
        FLAGS.put(str("spookd_view_stories_anonymously"),SettingsStatus.viewStoriesAnonymously);
        FLAGS.put(str("spookd_fake_location"), SettingsStatus.fakeLocation);
        FLAGS.put(str("spookd_pause_reels_watch_history"), SettingsStatus.pauseReelsWatchHistory);
        FLAGS.put(str("spookd_instants_title"),SettingsStatus.instantsDownload);
        FLAGS.put(str("spookd_patch_instants_seen"), SettingsStatus.instantsSeen);
        FLAGS.put(str("spookd_disable_instants_creation"), SettingsStatus.disableInstantsCreation);
        FLAGS.put(str("spookd_confirm_instant_video"), SettingsStatus.confirmInstantVideo);
        FLAGS.put(str("spookd_confirm_instant_reaction"), SettingsStatus.confirmInstantReaction);
        FLAGS.put(str("spookd_send_media_as_instants"), SettingsStatus.instantsUpload);

        FLAGS.put(str("spookd_sanitize_share_links"),SettingsStatus.sanitizeShareLinks);
        FLAGS.put(str("spookd_custom_sharing_domain"),SettingsStatus.customSharingDomain);
        FLAGS.put(str("spookd_open_links_externally"),SettingsStatus.openLinksExternally);
        FLAGS.put(str("spookd_detect_links_in_text"), SettingsStatus.detectLinksInText);
        FLAGS.put(str("spookd_hold_send_copy_link"), SettingsStatus.holdSendCopyLink);
        FLAGS.put(str("spookd_enable_dev_options"),SettingsStatus.enableDeveloperOptions);

        FLAGS.put(str("spookd_enable_mark_chat_as_read"),SettingsStatus.markChatAsRead);
        FLAGS.put(str("spookd_category_filter_content"),SettingsStatus.storyFilters);
        FLAGS.put(str("spookd_category_rec_flags"),SettingsStatus.recommendedFlags);
        FLAGS.put(str("spookd_custom_font"),SettingsStatus.customFont);
        FLAGS.put(str("spookd_emoji_font"),SettingsStatus.customEmojiFont);
    }
}
