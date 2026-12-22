/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.patches.devFlags;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.LongToIntFunction;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.instagram.entity.DeveloperOptions;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.entity.DeveloperOptionsItem;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.SettingsBackup;
import app.morphe.extension.instagram.settings.RestartPolicy;
import app.morphe.extension.instagram.settings.SettingsRestart;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

public class HookFlags {
    private static Map<String, Boolean> BOOL_FLAGS = new HashMap<>();
    private static Map<String, Long> LONG_FLAGS = new HashMap<>();
    private static volatile Map<String, Object> extendedFlags = java.util.Collections.emptyMap();
    private static DeveloperOptions developerOptions = new DeveloperOptions();
    // Overrides indexed by numeric id; null until load() publishes them, so earlier checks still read the maps.
    private static volatile FlagOverrides<Boolean> boolOverrides = null;
    private static volatile FlagOverrides<Long> longOverrides = null;
    // 16384 slots (128 KB) for about 6,000 configs in this app version, so hot configs rarely share a slot.
    private static final FlagOverrides.UniversalIdCache universalIdCache = new FlagOverrides.UniversalIdCache(14);
    private static final LongToIntFunction universalIdLookup = DeveloperOptionsItem::getUniversalIdValue;

    private static final String PROFILE_SUGGESTIONS = "33903::2"; // ig_account_discovery_launcher::self_profile_chaining_enabled
    private static final String SEARCH_SUGGESTIONS = "130063::0"; // ig_su_in_search_null_state_fbid::is_enabled
    private static final String LEGACY_SEARCH_SUGGESTIONS = "63806::0"; // ig_su_in_search_null_state::is_enabled
    private static final String STORY_NETEGO_SUGGESTIONS = "110765::0"; // ig_su_stories_netego_migration::is_enabled
    private static final String STORY_MIDCARD_SUGGESTIONS = "119286::4"; // ig_android_stories_midcard_platform::enable_su_midcard
    private static final String REMOVE_INBOX_SUGGESTIONS = "80010::0"; // ig4a_direct_remove_suggestions::should_remove_suggestions
    private static final String INBOX_SUGGESTIONS_DELAY = "75196::8"; // igd_inbox_fetch_optimizations::null_state_suggestions_queries_delay_ms
    private static volatile boolean hideSuggestedAccounts;

    private static final Set<String> CAPTION_COMMENT_SHEET_FLAGS = Set.of(
            "103882::0", // ig_android_feed_caption_post_tap::show_caption_sheet
            "99585::1"); // ig4a_reels_caption_learn_more::is_enabled_for_organic

    // Older catalogs also grouped the search layout and styling flags with the visibility flag.
    private static final Set<String> SUGGESTED_ACCOUNT_KEYS = Set.of(
            PROFILE_SUGGESTIONS, LEGACY_SEARCH_SUGGESTIONS, SEARCH_SUGGESTIONS, INBOX_SUGGESTIONS_DELAY,
            REMOVE_INBOX_SUGGESTIONS, STORY_NETEGO_SUGGESTIONS, STORY_MIDCARD_SUGGESTIONS,
            "130063::4", // ig_su_in_search_null_state_fbid::should_read_params_from_fbid_mc
            "130063::3", // ig_su_in_search_null_state_fbid::is_blue_follow_button_enabled
            "130063::2", // ig_su_in_search_null_state_fbid::new_see_all_label_enabled
            // 130063::0 = ig_su_in_search_null_state_fbid::is_enabled
            // 130063::4 = ig_su_in_search_null_state_fbid::should_read_params_from_fbid_mc
            // 130063::3 = ig_su_in_search_null_state_fbid::is_blue_follow_button_enabled
            // 130063::2 = ig_su_in_search_null_state_fbid::new_see_all_label_enabled
            "130063::0,130063::4,130063::3,130063::2");

    public enum ActionBarButton {
        BLENDS("show_chat_blends", "76757::0"), // ig_android_blends_fbid::enable_thread_header_entrypoint
        MUSE("show_profile_muse", "140592::0"), // ig_profile_hatch_nav_bar_upsell::is_hatch_icon_in_self_nav_bar_enabled
        THREADS("show_profile_threads", "58467::20"); // ig_spain_growth::is_ig_to_p92_app_switcher_enabled_android

        private final String settingKey;
        private final String catalogKey;

        ActionBarButton(String settingKey, String catalogKey) {
            this.settingKey = settingKey;
            this.catalogKey = catalogKey;
        }

        private Boolean savedChoice(SharedPreferences settings) {
            return settings.contains(settingKey) ? settings.getBoolean(settingKey, false) : null;
        }

        public Boolean override() {
            Context context = Utils.getContext();
            if (context == null) return null;
            Boolean choice = savedChoice(context.getSharedPreferences(Constants.SPOOKD_SETTINGS, Context.MODE_PRIVATE));
            if (choice != null) return choice;
            String state = context.getSharedPreferences(Constants.REC_FLAGS, Context.MODE_PRIVATE).getString(catalogKey, null);
            if ("enable".equals(state)) return true;
            if ("disable".equals(state)) return false;
            return null;
        }

        public void setShown(boolean shown) {
            Boolean previous = override();
            Utils.getContext().getSharedPreferences(Constants.SPOOKD_SETTINGS, Context.MODE_PRIVATE)
                    .edit().putBoolean(settingKey, shown).apply();
            SettingsRestart.markChanged(settingKey, RestartPolicy.REQUIRED, previous, shown);
        }
    }

    private static void simpleOverflowMenuFlags() {
        BOOL_FLAGS.put("104772", false); //ig_ini
        BOOL_FLAGS.put("100002", true); //ig_igds_android_prism_overflow_sheet
    }

    private static void adsFlags() {
//        BOOL_FLAGS.put("58206::0", false); // ig_android_search_grid_ads::is_acp_enabled
//        BOOL_FLAGS.put("72396::0", false); // ig_android_signal_loss_app_ad_invalidation::is_mae_exclusion_feed_enabled
//        BOOL_FLAGS.put("78046::0", false); // ig_android_signal_loss_app_ad_invalidation_v2::is_mae_exclusion_feed_enabled
//        BOOL_FLAGS.put("78046::9", false); // ig_android_signal_loss_app_ad_invalidation_v2::enable_no_invalidation_reason_for_mae_exclusion
//        BOOL_FLAGS.put("79181::0", false); //ig_reels_ads_1x2_explore_halc_android::is_enabled
        BOOL_FLAGS.put("110800::0", false); //ig_android_controller_migration::use_v2_controller Removed in version 435.0.0.0.2
        BOOL_FLAGS.put("114983", false); //ig_stories_restyle_midcard
        BOOL_FLAGS.put("95150", false); //ig_stories_music_midcard
        BOOL_FLAGS.put("84366::12", false); //ig_stories_ayt_midcard::enable_add_yours Removed in version 456.0.0.53.78
        BOOL_FLAGS.put("120110", false); //ig_android_scroll_break
        BOOL_FLAGS.put("105778", false); //ig_android_restyle_post_cap_promo_dialog
    }

    // Thanks to @brosssh
    private static void suggestedContentFlags() {
        BOOL_FLAGS.put("82771::0", false); //igx_foundation_litho_stories_tray::is_litho_stories_tray_enabled
//        BOOL_FLAGS.put("109730", false); //ig_android_ai_discovery_menu
//        BOOL_FLAGS.put("80654", false); //ig_meta_ai_cdd_reels_viewer
    }

    private static void profileActionBarFlags() {
        Set<String> pref = Pref.userProfileActionBarButtons();
        if (!pref.equals(Set.of(Constants.AB_CREATE))) {
            BOOL_FLAGS.put("81826::0", true); //igx_action_bar_service_replacement::is_profile_replaced
            BOOL_FLAGS.put("89230::0", true); // ig_android_profile_overflow_menu_redesign_launcher::enabled
        }
    }

    private static void mainFeedActionBarFlags() {
        Set<String> pref = Pref.mainFeedActionBarButtons();
        if (!pref.equals(Set.of(Constants.AB_CREATE, Constants.AB_NOTIFICATIONS))) {
            BOOL_FLAGS.put("81826::1", true); //igx_action_bar_service_replacement::is_main_feed_replaced
            BOOL_FLAGS.put("81826::4", true); //igx_action_bar_service_replacement::is_main_feed_large_screen_replaced
        }
    }

    private static void playbackSpeedFlags() {
        if (Pref.playbackSpeedControls()) {
            BOOL_FLAGS.put("103957::2", true); //ig_feed_video_2x_speed::enable_master_gating
            BOOL_FLAGS.put("103957::1", true); //ig_feed_video_2x_speed::enable_for_organic
            BOOL_FLAGS.put("103957::3", true); //ig_feed_video_2x_speed::enable_for_video
            BOOL_FLAGS.put("103957::4", true); //ig_feed_video_2x_speed::enable_for_carousel
            BOOL_FLAGS.put("103957::6", true); //ig_feed_video_2x_speed::use_static_edge_activation_threshold
            BOOL_FLAGS.put("103957::8", true); //ig_feed_video_2x_speed::android_fix_long_press_overlay
            BOOL_FLAGS.put("109947::0", true); //ig_android_reels_overflow_menu_playback_speed::is_enabled
            // Hold to pause Reels turns the long-press menu off instead.
            if (!Pref.reelsHoldToPause()) {
                BOOL_FLAGS.put("121815::0", true); //ig_reels_long_press_overflow_menu::is_enabled
                BOOL_FLAGS.put("121815::12", true); //ig_reels_long_press_overflow_menu::context_playback_menu_enabled
            }
        }
    }

    private static void floatingTabBarFlags() {
        if (Pref.floatingTabBar()) {
            BOOL_FLAGS.put("126024::12", true); //ig_android_modern_ui_edge_to_edge::is_floating_tab_bar_enabled
            BOOL_FLAGS.put("126024::2", true); //ig_android_modern_ui_edge_to_edge::is_bottom_enabled_for_main_activity
            BOOL_FLAGS.put("126411::0", true); //ig_android_modernization::enable_active_pills_on_tab_bar
        }
    }

    private static void hideMetaAiFlags() {
        if (Pref.hideMetaAi()) {
            BOOL_FLAGS.put("59918::2", false); //Show Meta AI entry points and prompts
            BOOL_FLAGS.put("59918::39", false);
            BOOL_FLAGS.put("59918::46", false);
            BOOL_FLAGS.put("59918::59", false);
            BOOL_FLAGS.put("59918::61", false);
            BOOL_FLAGS.put("62449::45", false);
            BOOL_FLAGS.put("62485::0", false);
            BOOL_FLAGS.put("62485::4", false);
            BOOL_FLAGS.put("62485::5", false);
            BOOL_FLAGS.put("62485::6", false); //igd_android_gen_ai_search_xstack::enable_search_bar_ui_improvements (DM search hint and Meta AI ring)
            BOOL_FLAGS.put("62485::11", false);
            BOOL_FLAGS.put("70108::0", false);
            BOOL_FLAGS.put("71155::6", false);
            BOOL_FLAGS.put("71628::0", false);
            BOOL_FLAGS.put("72519::10", false);
            BOOL_FLAGS.put("72519::11", false);
            BOOL_FLAGS.put("72519::18", false);
            BOOL_FLAGS.put("73643::0", false);
            BOOL_FLAGS.put("73643::1", false);
            BOOL_FLAGS.put("74933::17", false);
            BOOL_FLAGS.put("74933::36", false);
            BOOL_FLAGS.put("75278::0", false);
            BOOL_FLAGS.put("75278::9", false);
            BOOL_FLAGS.put("76479::0", false);
            BOOL_FLAGS.put("77059::11", false);
            BOOL_FLAGS.put("77059::14", false);
            BOOL_FLAGS.put("78149::0", false);
            BOOL_FLAGS.put("78149::1", false);
            BOOL_FLAGS.put("78149::2", false);
            BOOL_FLAGS.put("78970::1", false);
            BOOL_FLAGS.put("78970::37", false);
            BOOL_FLAGS.put("78970::38", false);
            BOOL_FLAGS.put("80654::1", false);
            BOOL_FLAGS.put("80654::37", false);
            BOOL_FLAGS.put("91489::6", false);
            BOOL_FLAGS.put("93548::1", false);
            BOOL_FLAGS.put("93786::0", false);
            BOOL_FLAGS.put("94598::84", false);
            BOOL_FLAGS.put("96235::1", false);
            BOOL_FLAGS.put("96543::0", false);
            BOOL_FLAGS.put("105426::21", false);
            BOOL_FLAGS.put("105426::27", false);
            BOOL_FLAGS.put("105426::41", false);
            BOOL_FLAGS.put("108911::19", false);
            BOOL_FLAGS.put("109730::0", false);
            BOOL_FLAGS.put("110316::0", false);
            BOOL_FLAGS.put("110316::1", false);
            BOOL_FLAGS.put("110316::11", false);
            BOOL_FLAGS.put("119736::6", false);
            BOOL_FLAGS.put("121836::0", false);
            BOOL_FLAGS.put("122162::3", false);
            BOOL_FLAGS.put("128853::13", false);
            BOOL_FLAGS.put("145349::1", false);
            BOOL_FLAGS.put("145349::3", false);
            BOOL_FLAGS.put("75278::4", true); //Hide additional Meta AI prompts and entry points
            BOOL_FLAGS.put("75278::5", true);
            BOOL_FLAGS.put("92518::1", true);
            BOOL_FLAGS.put("92518::2", true);
            BOOL_FLAGS.put("92518::6", true);
            BOOL_FLAGS.put("94598::56", true);
            BOOL_FLAGS.put("94598::117", true);
            BOOL_FLAGS.put("122162::1", true);
            BOOL_FLAGS.put("109730::0", false); //Add Meta AI in reels overflow menu
            BOOL_FLAGS.put("109730::5", false);
            BOOL_FLAGS.put("109730::6", false);
            BOOL_FLAGS.put("109730::7", false);
            BOOL_FLAGS.put("109730::9", false);
            BOOL_FLAGS.put("109730::14", false);
            BOOL_FLAGS.put("109730::15", false);
            BOOL_FLAGS.put("109730::17", false);
            BOOL_FLAGS.put("109730::20", false);
            BOOL_FLAGS.put("109730::21", false);
            BOOL_FLAGS.put("109730::22", false);
            BOOL_FLAGS.put("109730::23", false);
            BOOL_FLAGS.put("109730::25", false);
            BOOL_FLAGS.put("109730::26", false);
            BOOL_FLAGS.put("109730::27", false);
            BOOL_FLAGS.put("109730::29", false);
            BOOL_FLAGS.put("109730::30", false);
            BOOL_FLAGS.put("109730::31", false);
            BOOL_FLAGS.put("109730::32", false);
            BOOL_FLAGS.put("109730::34", false);
            BOOL_FLAGS.put("109730::35", false);
            BOOL_FLAGS.put("80654::0", false); //Add Meta AI reels description pills
            BOOL_FLAGS.put("80654::1", false);
            BOOL_FLAGS.put("80654::22", false);
            BOOL_FLAGS.put("80654::23", false);
            BOOL_FLAGS.put("80654::24", false);
            BOOL_FLAGS.put("80654::25", false);
            BOOL_FLAGS.put("80654::26", false);
            BOOL_FLAGS.put("80654::30", false);
            BOOL_FLAGS.put("80654::31", false);
            BOOL_FLAGS.put("80654::32", false);
            BOOL_FLAGS.put("80654::33", false);
            BOOL_FLAGS.put("80654::34", false);
            BOOL_FLAGS.put("80654::36", false);
            BOOL_FLAGS.put("80654::37", false);
            BOOL_FLAGS.put("80654::39", false);
            BOOL_FLAGS.put("111509::3", false); //Meta AI suggestions in search
        }
    }

    private static void hideProfileNotesBubbleFlags() {
        if (Pref.hideProfileNotesBubble()) {
            BOOL_FLAGS.put("135922::0", true); //ig4a_profile_unship_direct_notes::is_creation_disabled
            BOOL_FLAGS.put("135922::1", true); //ig4a_profile_unship_direct_notes::is_consumption_disabled
        }
    }

    private static void hideThreadsButtonFlags() {
        if (Pref.hideThreadsButton()) {
            BOOL_FLAGS.put("139714::0", true); //ig_profile_header_bar_cleanup::force_hide_threads_icon
        }
    }

    private static void hideFriendsMapFlags() {
        if (Pref.hideFriendsMap()) {
            BOOL_FLAGS.put("65057::0", false); //ig_android_nsx_nearby_spaces::enabled
        }
    }

    private static void hideStoryMidcardsFlags() {
        if (Pref.hideStoryMidcards()) {
            BOOL_FLAGS.put("84366::0", false); //ig_stories_ayt_midcard::is_enabled
            BOOL_FLAGS.put("95150::1", false); //ig_stories_music_midcard::is_enabled
            BOOL_FLAGS.put("118515::1", false); //ig4a_add_yours_unified_midcard::is_enabled
            BOOL_FLAGS.put("119286::0", false); //ig_android_stories_midcard_platform::is_enabled
            BOOL_FLAGS.put("119286::4", false); //ig_android_stories_midcard_platform::enable_su_midcard
            BOOL_FLAGS.put("126388::0", false); //ig4a_trending_midcard_android::is_enabled
        }
    }

    private static void feedLongPressPreviewFlags() {
        if (Pref.feedLongPressPreview()) {
            BOOL_FLAGS.put("77922::83", true); //ig4a_feed_long_press_gesture_handle::enable_organic_photo_long_press_preview
            BOOL_FLAGS.put("77922::85", true); //ig4a_feed_long_press_gesture_handle::enable_organic_carousel_image_long_press_preview
            BOOL_FLAGS.put("77922::87", true); //ig4a_feed_long_press_gesture_handle::enable_organic_long_press_preview_context_menu
        }
    }

    private static void squareExploreGridFlags() {
        if (Pref.squareExploreGrid()) {
            BOOL_FLAGS.put("101152::0", false); //ig_home_ai_pod_android::enable_tune_your_explore_android (3:4 Explore grid)
        }
    }

    private static void hideChatBlendButtonFlags() {
        if (Pref.hideChatBlendButton()) {
            BOOL_FLAGS.put("76757::0", false); //ig_android_blends_fbid::enable_thread_header_entrypoint (Blend master switch)
        }
    }

    private static void restoreAccountSearchFlags() {
        if (Pref.restoreAccountSearch()) {
            BOOL_FLAGS.put("111209::0", false); //ig_typeahead_skw_i18n_expansion_h1_2026::android_put_bootstrap_user_below_keywords
            BOOL_FLAGS.put("128663::0", false); //ig_android_search_typeahead_recents_to_skw::convert_recent_to_skw
        }
    }

    private static void keepHomeFeedOnPostLinksFlags() {
        BOOL_FLAGS.put("106448::28", false); //ig_android_feed_delivery_2026::enable_feed_post_deeplink_feed_refresh
        BOOL_FLAGS.put("106448::29", false); //ig_android_feed_delivery_2026::enable_reel_post_deeplink_feed_refresh
    }

    private static void hideMuseFlags() {
        if (Pref.hideMuse()) {
            BOOL_FLAGS.put("140048::8", false); //ig_android_shop_with_muse::enable_send_message_to_muse_in_igd
            BOOL_FLAGS.put("140048::10", false); //ig_android_shop_with_muse::enable_muse_recipient_grid (Muse in the share sheet)
            BOOL_FLAGS.put("140048::20", false); //ig_android_shop_with_muse::enable_dynamic_prompts_for_share_sheet
            BOOL_FLAGS.put("140730::0", false); //ig_android_profile_muse_banner::creation_enabled
        }
    }

    private static void hideMetaPromotionsFlags() {
        if (Pref.hideMetaPromotions()) {
            BOOL_FLAGS.put("55361::0", true); //ig_xpost_upsell_holdout::disable_all_upsells (Share to Facebook prompts)
            BOOL_FLAGS.put("55361::2", true); //ig_xpost_upsell_holdout::disable_non_creational_upsells
            BOOL_FLAGS.put("74824::18", false); //nme_ig_dev_igfbidv2::nme_ig_self_profile_not_verified_badge_android_ks (Meta Verified prompt on your own profile)
            BOOL_FLAGS.put("64797::2", false); //nme_cross_support_dev::enable_slideout_menu_entrypoint (Meta Verified row in your profile menu)
        }
    }

    private static void reelsHoldToPauseFlags() {
        if (Pref.reelsHoldToPause()) {
            BOOL_FLAGS.put("118405::3", false); //ig_android_reels_video_controls::long_press_overflow_enabled (Reels long-press menu)
            BOOL_FLAGS.put("121815::0", false); //ig_reels_long_press_overflow_menu::is_enabled
            BOOL_FLAGS.put("121815::12", false); //ig_reels_long_press_overflow_menu::context_playback_menu_enabled
        }
    }

    private static void reelsAutoScrollFlags() {
        // Off is applied at Instagram's final availability check instead, which a server text setting can also turn on.
        if ("on".equals(Pref.reelsAutoScroll())) {
            BOOL_FLAGS.put("83371::0", true); //ig_reels_android_hands_free_mode::enabled (Reels menu Auto scroll switch and the auto-scroller)
        }
    }

    private static void swipeBetweenTabsFlags() {
        String mode = Pref.swipeBetweenTabs();
        if ("on".equals(mode) || "off".equals(mode)) {
            BOOL_FLAGS.put("79665::16", "on".equals(mode)); //ig_navigation_refresh::android_enable_view_pager (swipeable main tabs)
        }
    }

    static boolean ownsCatalogEntry(String code) {
        if (SUGGESTED_ACCOUNT_KEYS.contains(code)) return true;
        for (ActionBarButton button : ActionBarButton.values()) {
            if (button.catalogKey.equals(code)) return true;
        }
        return false;
    }

    static void applyFeatureFlags(SharedPreferences settings, Map<String, Boolean> previous,
                                  Map<String, Boolean> overrides, boolean hideSuggestedAccounts) {
        if (Pref.hasCustomActionBarButtons(Pref.inboxActionBarButtons())) {
            // The legacy inbox skips the IgdsActionBar that hosts the extra buttons.
            overrides.put("77074::0", true); // igd_android_inbox_action_bar_rewrite::is_enabled
        }

        if (Pref.openReelsOnFollowing()) {
            // Without sticky mode the dropdown drops For You. Inline switching keeps both feeds in the tab.
            overrides.put("100761::3", true); // enable_reels_sticky_following_subtab
            overrides.put("100761::11", true); // enable_reels_sticky_following_subtab_inline_switch
        }

        previous.keySet().removeAll(SUGGESTED_ACCOUNT_KEYS);
        if (hideSuggestedAccounts) {
            overrides.put(PROFILE_SUGGESTIONS, false);
            overrides.put(SEARCH_SUGGESTIONS, false);
            overrides.put(LEGACY_SEARCH_SUGGESTIONS, false);
            overrides.put(STORY_NETEGO_SUGGESTIONS, false);
            overrides.put(STORY_MIDCARD_SUGGESTIONS, false);
            overrides.put(REMOVE_INBOX_SUGGESTIONS, true);
        } else {
            // A reload reuses the boolean map populated by the other patches.
            overrides.keySet().removeAll(SUGGESTED_ACCOUNT_KEYS);
        }
        for (ActionBarButton button : ActionBarButton.values()) {
            Boolean old = previous.remove(button.catalogKey);
            Boolean choice = button.savedChoice(settings);
            Boolean effective = choice != null ? choice : old;
            if (effective != null) overrides.put(button.catalogKey, effective);
        }
    }

    public static boolean hideInboxSuggestions(String category) {
        // The same response also carries pending follow requests.
        return hideSuggestedAccounts && ("message_suggestions".equals(category)
                || "people_who_follow_you".equals(category)
                || "suggested_accounts_to_follow".equals(category));
    }

    static Map<String, Long> loadLongFlags() {
        Map<String, Long> flags = SettingsStatus.recommendedFlags ? FlagsSharedPref.getAllLong() : new HashMap<>();
        // Ignore the removed inbox delay left in older backups.
        flags.remove(INBOX_SUGGESTIONS_DELAY);
        return flags;
    }

    private static Map<String, Object> loadExtendedFlags(Context context) {
        return FlagsSharedPref.extendedOverrides(
                context.getSharedPreferences(Constants.REC_FLAGS, Context.MODE_PRIVATE).getAll());
    }

    static Set<String> savedCatalogIds() {
        Set<String> ids = new HashSet<>(FlagsSharedPref.getAll().keySet());
        // These overrides are handled independently of the downloaded catalog.
        ids.removeIf(HookFlags::ownsCatalogEntry);
        ids.removeAll(CAPTION_COMMENT_SHEET_FLAGS);
        ids.addAll(loadLongFlags().keySet());
        ids.addAll(loadExtendedFlags(Utils.getContext()).keySet());
        return ids;
    }

    public static void load() {
        if (SafeStartup.featuresOff()) {
            hideSuggestedAccounts = false;
            extendedFlags = java.util.Collections.emptyMap();
            // Empty overrides make every MobileConfig read return "no override" on the fast path.
            boolOverrides = new FlagOverrides<>(new HashMap<String, Boolean>());
            longOverrides = new FlagOverrides<>(new HashMap<String, Long>());
            return;
        }
        Context context = Utils.getContext();
        if (context != null) {
            try {
                SettingsBackup.finishPendingFlagRestore(context);
            } catch (Exception e) {
                Logger.printException(() -> "Could not finish restoring recommended flags", e);
            }
            Map<String, Boolean> choices = FlagsSharedPref.getAll();
            hideSuggestedAccounts = (SettingsStatus.disableDiscoverPeople || SettingsStatus.recommendedFlags)
                    && Pref.disableDiscoverPeople();
            applyFeatureFlags(context.getSharedPreferences(Constants.SPOOKD_SETTINGS, Context.MODE_PRIVATE),
                    choices, BOOL_FLAGS, hideSuggestedAccounts);
            LONG_FLAGS = loadLongFlags();
            extendedFlags = java.util.Collections.emptyMap();
            if (SettingsStatus.recommendedFlags) {
                Map<String, Object> extended = loadExtendedFlags(context);
                // Skip parsing the catalog at startup when nothing was chosen.
                if (!choices.isEmpty() || !LONG_FLAGS.isEmpty() || !extended.isEmpty()) {
                    // Filter expanded choices, leaving the saved group keys and other patches' overrides intact.
                    RecommendedFlags.Catalog catalog = RecommendedFlags.readCatalog(false);
                    catalog.filterOverrides(LONG_FLAGS, Set.of());
                    extended.keySet().retainAll(catalog.activeIds);
                    extendedFlags = extended;
                    // Caption taps also have legacy overrides outside the recommended catalog.
                    catalog.filterOverrides(choices, CAPTION_COMMENT_SHEET_FLAGS);
                    BOOL_FLAGS.putAll(choices);
                }
            }
        }
        boolOverrides = new FlagOverrides<>(BOOL_FLAGS);
        longOverrides = new FlagOverrides<>(LONG_FLAGS);
    }

    private static Object extendedOverride(long specifier) {
        Map<String, Object> overrides = extendedFlags;
        if (overrides.isEmpty()) return null;
        return overrides.get(new DeveloperOptionsItem(specifier).getConfigId());
    }

    public static Double handleDoubleFlags(long specifier) {
        Object value = extendedOverride(specifier);
        return value instanceof Double ? (Double) value : null;
    }

    public static String handleStringFlags(long specifier) {
        Object value = extendedOverride(specifier);
        return value instanceof String ? (String) value : null;
    }

    public static Boolean handleBoolFlags(long mobileConfigSpecifier) {
        FlagOverrides<Boolean> overrides = boolOverrides;
        if (overrides != null && overrides.isEmpty()
                && (!SettingsStatus.disableComments || SafeStartup.featuresOff())) return null;
        try {
            int id = universalIdCache.get(mobileConfigSpecifier, universalIdLookup);
            int param = FlagOverrides.paramId(mobileConfigSpecifier);
            // Feed and organic Reels caption sheets follow Focus Lock even when it expires mid-session.
            if (((id == 103882 && param == 0) || (id == 99585 && param == 1))
                    && Pref.hideCommentButtons() && !SafeStartup.featuresOff()) return false;

            if (overrides != null) return overrides.get(id, param);
            String universalId = String.valueOf(id);
            Boolean universalFlag = BOOL_FLAGS.get(universalId);
            return universalFlag != null ? universalFlag : BOOL_FLAGS.get(universalId + "::" + param);
        } catch (Exception e) {
            PikoUtils.logger(e);
        }
        return null;
    }

    // mobileConfig has no dedicated int type, hence the integer-valued flags (counts, limits) are stored and returned.
    // as long instead of boolean
    public static Long handleLongFlags(long mobileConfigSpecifier) {
        FlagOverrides<Long> overrides = longOverrides;
        if (overrides != null && overrides.isEmpty()) return null;
        try {
            int universalIdValue = universalIdCache.get(mobileConfigSpecifier, universalIdLookup);
            if (overrides != null) return overrides.get(universalIdValue, FlagOverrides.paramId(mobileConfigSpecifier));
            String universalId = String.valueOf(universalIdValue);
            Long universalFlag = LONG_FLAGS.getOrDefault(universalId, null);
            if(universalFlag!=null) return universalFlag;

            String configId = universalId + "::" + DeveloperOptionsItem.getParamId(mobileConfigSpecifier);
            return LONG_FLAGS.getOrDefault(configId, null);
        } catch (Exception e) {
            PikoUtils.logger(e);
        }
        return null;
    }

}
