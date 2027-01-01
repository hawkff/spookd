/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.settings.preference;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.preference.PreferenceScreen;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.view.View;
import java.text.NumberFormat;
import java.util.TreeMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import app.morphe.extension.instagram.patches.devFlags.RecommendedFlags;

import app.morphe.extension.crimera.legacydownloader.StorageUtils;
import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.BrowserLists;
import app.morphe.extension.instagram.patches.Links;
import app.morphe.extension.instagram.patches.analyzer.AutoRefresh;
import app.morphe.extension.instagram.patches.analyzer.ProfileAnalyzer;
import app.morphe.extension.instagram.patches.customise.appicon.AppIcons;
import app.morphe.extension.instagram.patches.customise.font.FontStorage;
import app.morphe.extension.instagram.patches.download.gallery.DownloadHistory;
import app.morphe.extension.instagram.patches.download.gallery.Gallery;
import app.morphe.extension.instagram.patches.download.gallery.GalleryBackup;
import app.morphe.extension.instagram.patches.focusLock.FocusLock;
import app.morphe.extension.instagram.patches.focusLock.FocusLockTargets;
import app.morphe.extension.instagram.patches.focusLock.ReelsScrollLock;
import app.morphe.extension.instagram.patches.focusLock.ReelsScrollLockDialogs;
import app.morphe.extension.instagram.patches.story.StoryAutoSave;
import app.morphe.extension.instagram.patches.story.StoryGhostList;
import app.morphe.extension.instagram.patches.dm.DmGhostChats;
import app.morphe.extension.instagram.patches.dm.HiddenChatsAdd;
import app.morphe.extension.instagram.patches.dm.presence.ActivityAlerts;
import app.morphe.extension.instagram.patches.instants.InstantsMenu;
import app.morphe.extension.instagram.patches.location.FakeLocationScreen;
import app.morphe.extension.instagram.patches.location.FakePlaces;
import app.morphe.extension.instagram.patches.navigation.GlassStyle;
import app.morphe.extension.instagram.patches.navigation.NavigationBarPatch;
import app.morphe.extension.instagram.patches.navigation.TabShortcuts;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.RestartPolicy;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.SettingsRestart;
import app.morphe.extension.instagram.settings.StorageScreen;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.StringSetting;
import app.morphe.extension.instagram.settings.preference.widgets.*;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.theme.MaterialYouTheme;
import app.morphe.extension.instagram.settings.preference.screens.RecommendedFlagsScreen;

public class ScreenBuilder {
    private final Context context;
    private final PreferenceScreen screen;
    private final PreferenceHelper helper;

    public ScreenBuilder(Context context, PreferenceScreen screen, PreferenceHelper helper) {
        this.context = context;
        this.screen = screen;
        this.helper = helper;
    }

    public void buildFragment(String fragmentName) {
        if (Constants.SPOOKD_FRAGMENT_SETTINGS.equals(fragmentName)) {
            buildSettingsPage();
        } else if (Constants.SPOOKD_FRAGMENT_ADS.equals(fragmentName)) {
            buildAdsSection();
        } else if (Constants.SPOOKD_FRAGMENT_GHOST.equals(fragmentName)) {
            ghostSection();
        } else if (Constants.SPOOKD_FRAGMENT_STORY.equals(fragmentName)) {
            storySection();
        } else if (Constants.SPOOKD_FRAGMENT_LINKS.equals(fragmentName)) {
            postsAndLinksSection();
        } else if (Constants.SPOOKD_FRAGMENT_PROFILE.equals(fragmentName)) {
            profileSection();
        } else if (Constants.SPOOKD_FRAGMENT_PLAYBACK.equals(fragmentName)) {
            playbackSection();
        } else if (Constants.SPOOKD_FRAGMENT_PATCHES.equals(fragmentName)) {
            patchesSection(SettingsStatus.patchStatus());
        } else if (Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE.equals(fragmentName)) {
            distractionFreeSection(false);
        } else if (Constants.SPOOKD_FRAGMENT_EXPLORE.equals(fragmentName)) {
            exploreSection();
        } else if (Constants.SPOOKD_FRAGMENT_LIMITS.equals(fragmentName)) {
            limitsSection();
        } else if (Constants.SPOOKD_FRAGMENT_MISC.equals(fragmentName)) {
            buildMiscSection();
        } else if (Constants.SPOOKD_FRAGMENT_DOWNLOAD_MEDIA.equals(fragmentName)) {
            buildDownloadSection();
        } else if (Constants.SPOOKD_FRAGMENT_NAV_BTNS.equals(fragmentName)) {
            buildNavigationSection();
        } else if (Constants.SPOOKD_FRAGMENT_DEV_OPTIONS.equals(fragmentName)) {
            buildDeveloperSection();
        } else if (Constants.SPOOKD_FRAGMENT_ABOUT.equals(fragmentName)) {
            aboutSection(SettingsStatus.patchStatus());
        } else if (Constants.SPOOKD_FRAGMENT_ACTION_BAR.equals(fragmentName)) {
            buildActionBarSection();
        } else if (Constants.SPOOKD_FRAGMENT_DM.equals(fragmentName)) {
            dmSection();
        } else if (Constants.SPOOKD_FRAGMENT_FILTER_CONTENT.equals(fragmentName)) {
            filterContentSection();
        } else if (RecommendedFlagsScreen.isFlagsScreen(fragmentName)) {
            RecommendedFlagsScreen.build(context, screen, fragmentName, false, RecommendedFlags.getSnapshot(false));
        } else if (Constants.SPOOKD_FRAGMENT_FOCUS_LOCK.equals(fragmentName)) {
            buildFocusLockSection();
        } else if (Constants.SPOOKD_FRAGMENT_INSTANTS.equals(fragmentName)) {
            buildInstantsSection();
        } else if (Constants.SPOOKD_FRAGMENT_FONT.equals(fragmentName)) {
            buildFontSection();
        } else if (Constants.SPOOKD_FRAGMENT_GLASS_STYLE.equals(fragmentName)) {
            buildGlassStyleSection();
        } else if (Constants.SPOOKD_FRAGMENT_ACTION_BUTTON.equals(fragmentName)) {
            buildActionButtonSection();
        }
    }

    public void buildFragmentForSearch(String fragmentName, RecommendedFlags.Snapshot snapshot) {
        if (Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE.equals(fragmentName)) {
            // Index the shared switches once, on Explore and Reels limits.
            distractionFreeSection(true);
        } else if (RecommendedFlagsScreen.isFlagsScreen(fragmentName)) {
            RecommendedFlagsScreen.build(context, screen, fragmentName, true, snapshot);
        } else {
            buildFragment(fragmentName);
        }
    }

    private String pendingSectionTitle;
    private PreferenceCategory currentSection;

    /** Starts a headed section for the rows added next. The header is added with the first row, so a section without rows shows nothing. */
    private void section(String title) {
        pendingSectionTitle = title;
        currentSection = null;
    }

    private void addPreference(Preference pref) {
        if (pendingSectionTitle != null) {
            currentSection = addCategory(pendingSectionTitle);
            pendingSectionTitle = null;
        }
        addPreference(currentSection, pref);
    }

    private void addPreference(PreferenceCategory category, Preference pref) {
        if (category != null) {
            category.addPreference(pref);
        } else {
            screen.addPreference(pref);
        }
    }

    private PreferenceCategory addCategory(String title) {
        CategoryPref preferenceCategory = new CategoryPref(context);
        preferenceCategory.setFirstCategory(screen.getPreferenceCount() == 0);
        preferenceCategory.setTitle(title);
        screen.addPreference(preferenceCategory);
        return preferenceCategory;
    }

    /** Adds a switch titled {@code titleKey} and described by its {@code _desc} string. */
    private void addSwitch(String titleKey, BooleanSetting setting) {
        addPreference(helper.switchPreference(str(titleKey), str(titleKey + "_desc"), setting));
    }

    private void addSwitch(boolean shown, String titleKey, BooleanSetting setting) {
        if (shown) addSwitch(titleKey, setting);
    }

    private void addTitleOnlySwitch(boolean shown, String titleKey, BooleanSetting setting) {
        if (shown) addPreference(helper.switchPreference(str(titleKey), "", setting));
    }

    /** As {@link #addSwitch}, for a row that is available only while {@code condition} holds. */
    private void addDependentSwitch(String titleKey, BooleanSetting setting, String parentTitle,
                                    BooleanSupplier condition) {
        addPreference(helper.availableWhen(
                helper.switchPreference(str(titleKey), str(titleKey + "_desc"), setting), parentTitle, condition));
    }

    private void addDependentSwitch(boolean shown, String titleKey, BooleanSetting setting, String parentTitle,
                                    BooleanSupplier condition) {
        if (shown) addDependentSwitch(titleKey, setting, parentTitle, condition);
    }

    /** The stored value, so a row follows its parent switch also while features are off. */
    private static BooleanSupplier isOn(BooleanSetting setting) {
        return () -> SharedPref.getBooleanPref(setting);
    }

    private void addList(String titleKey, StringSetting setting) {
        addPreference(helper.listPreference(str(titleKey), str(titleKey + "_desc"), setting));
    }

    private void addTitleOnlyMultiSelect(String titleKey, StringSetting setting) {
        addPreference(helper.multiSelectListPref(str(titleKey), "", setting));
    }

    /** A button whose title string is also its key, which {@link ButtonPref} acts on. */
    private void addTitleOnlyButton(String key) {
        addPreference(helper.buttonPreference(str(key), "", key));
    }

    private ButtonPref describedButton(String key) {
        return helper.buttonPreference(str(key), str(key + "_desc"), key);
    }

    private Preference clickRow(String key, Consumer<Context> onClick) {
        Preference row = describedButton(key);
        row.setOnPreferenceClickListener(preference -> {
            onClick.accept(preference.getContext());
            return true;
        });
        return row;
    }

    public void buildAdsSection() {
        if (!(SettingsStatus.adsSection())) return;

        addTitleOnlySwitch(SettingsStatus.disableAds, "spookd_disable_ads", Settings.DISABLE_ADS);
        addSwitch(SettingsStatus.hideSuggestedContent, "spookd_hide_suggested_content",
                Settings.HIDE_SUGGESTED_CONTENT);
        addSwitch(SettingsStatus.hideMetaAi, "spookd_hide_meta_ai", Settings.HIDE_META_AI);
    }

    public void buildFontSection() {
        if (!(SettingsStatus.fontSection())) return;

        if (SettingsStatus.customFont) {
            // Written here rather than left to the preference framework, which persists only after
            // this listener has run - FontStorage.useSystemFont() has to read the new value straight
            // away, from load() on the next start up.
            SwitchPref useSystemFont = new SwitchPref(context);
            useSystemFont.setTitle(str("spookd_use_system_font"));
            useSystemFont.setSummary(str("spookd_use_system_font_desc"));
            useSystemFont.setKey(Settings.USE_SYSTEM_FONT.key);
            useSystemFont.setPersistent(false);
            useSystemFont.setChecked(FontStorage.useSystemFont());
            useSystemFont.setOnPreferenceChangeListener((preference, newValue) -> {
                FontStorage.setUseSystemFont(Boolean.TRUE.equals(newValue));
                return true;
            });
            addPreference(useSystemFont);

            addPreference(describedButton("spookd_pref_add_font"));
            addPreference(describedButton("spookd_pref_delete_font"));
        }
        if (SettingsStatus.customEmojiFont) {
            addPreference(helper.buttonPreference(
                    str("spookd_pref_add_emoji"),
                    str("spookd_pref_add_font_desc"),
                    "spookd_pref_add_emoji"
            ));
            addTitleOnlyButton("spookd_pref_delete_emoji");
        }
    }

    public void buildDeveloperSection() {
        if (!(SettingsStatus.developerOptionsSection())) return;

        if (SettingsStatus.recommendedFlags) {
            addPreference(
                    helper.buttonPreference(
                            str("spookd_category_rec_flags"),
                            str("spookd_category_rec_flags_desc"),
                            Constants.SPOOKD_FRAGMENT_REC_FLAGS
                    )
            );
        }

        if (SettingsStatus.enableDeveloperOptions) {
            addSwitch("spookd_enable_dev_options", Settings.DEVELOPER_OPTIONS);
            addDependentSwitch("spookd_directly_open_metaconfig", Settings.DIRECTLY_OPEN_METACONFIG,
                    str("spookd_enable_dev_options"), isOn(Settings.DEVELOPER_OPTIONS));
            addTitleOnlyButton("spookd_export_dev_overrides");
            addTitleOnlyButton("spookd_import_dev_overrides");
            addTitleOnlyButton("spookd_import_id_mapping");
            addTitleOnlyButton("spookd_download_id_mapping");

            if(Pref.spookdDebug()) {
                addTitleOnlyButton("spookd_export_experiment_list");
                addTitleOnlyButton("spookd_export_experiment_mappings");
            }
        }
    }

    public void dmSection() {
        if (!(SettingsStatus.dmSection())) return;

        section(str("spookd_section_chats"));
        addSwitch(SettingsStatus.markChatAsRead, "spookd_enable_mark_chat_as_read", Settings.ENABLE_MARK_CHAT_AS_READ);
        addSwitch(SettingsStatus.pinRecipients, "spookd_pin_recipients", Settings.PIN_RECIPIENTS);
        addSwitch(SettingsStatus.notesPauseOtherAudio, "spookd_notes_pause_other_audio", Settings.NOTES_PAUSE_OTHER_AUDIO);

        if (SettingsStatus.chatPreview) {
            String preview = str("spookd_chat_preview");
            addSwitch("spookd_chat_preview", Settings.CHAT_PREVIEW);
            ListPref size = choicePreference(str("spookd_chat_preview_size"), str("spookd_chat_preview_size_desc"),
                    Settings.CHAT_PREVIEW_SIZE,
                    new CharSequence[]{str("spookd_chat_preview_small"), str("spookd_chat_preview_medium"),
                            str("spookd_chat_preview_large")}, new CharSequence[]{"small", "medium", "large"});
            addPreference(helper.availableWhen(size, preview, isOn(Settings.CHAT_PREVIEW)));
            addDependentSwitch("spookd_chat_preview_scroll", Settings.CHAT_PREVIEW_SCROLL, preview, isOn(Settings.CHAT_PREVIEW));
        }
        addSwitch(SettingsStatus.exactLastActive, "spookd_exact_last_active", Settings.EXACT_LAST_ACTIVE);
        addSwitch(SettingsStatus.sendKeyboardGifs, "spookd_send_keyboard_gifs", Settings.SEND_KEYBOARD_GIFS);
        addSwitch(SettingsStatus.sendAudioAsVoice, "spookd_send_audio_as_voice", Settings.SEND_AUDIO_AS_VOICE);
        addSwitch(SettingsStatus.disableDisappearingMessagesGesture, "spookd_disable_disappearing_messages_gesture",
                Settings.DISABLE_DISAPPEARING_MESSAGES_GESTURE);

        section(str("spookd_section_deleted_messages"));
        if (SettingsStatus.saveDeletedMessages) {
            addSwitch("spookd_save_deleted_messages", Settings.SAVE_DELETED_MESSAGES);
            addPreference(
                    helper.buttonPreference(
                            str("spookd_view_deleted_messages"),
                            "",
                            "view_deleted_messages"
                    )
            );
        }

        if (SettingsStatus.dmMediaVault) {
            addDependentSwitch("spookd_dm_media_vault", Settings.DM_MEDIA_VAULT, str("spookd_save_deleted_messages"),
                    isOn(Settings.SAVE_DELETED_MESSAGES));
            addPreference(
                    helper.availableWhen(
                            helper.switchPreference(
                                    str("spookd_dm_media_vault_view_once"),
                                    str("spookd_dm_media_vault_view_once_desc"),
                                    Settings.DM_MEDIA_VAULT_VIEW_ONCE
                            ),
                            // Names the row above; that row itself names Save deleted messages while it is off.
                            str("spookd_dm_media_vault"),
                            () -> SharedPref.getBooleanPref(Settings.SAVE_DELETED_MESSAGES)
                                    && SharedPref.getBooleanPref(Settings.DM_MEDIA_VAULT)
                    )
            );
        }

        section(str("spookd_section_disappearing_media"));
        if (SettingsStatus.unlimitedReplaysOnEphemeralMedia) {
            addSwitch("spookd_unlimited_replays", Settings.UNLIMITED_REPLAYS);
            addSwitch("spookd_ephemeral_caption", Settings.EPHEMERAL_MEDIA_CAPTION);
        }

        addDependentSwitch(SettingsStatus.markVisualMessagesSeen, "spookd_mark_visual_messages_seen_manually",
                Settings.MARK_VISUAL_MESSAGES_SEEN_MANUALLY, str("spookd_unlimited_replays"),
                isOn(Settings.UNLIMITED_REPLAYS));
        addSwitch(SettingsStatus.stopVisualMessageAutoAdvance, "spookd_stop_visual_message_auto_advance",
                Settings.STOP_VISUAL_MESSAGE_AUTO_ADVANCE);

        section(str("spookd_section_locked_chats"));
        if (SettingsStatus.inboxLock) {
            addSwitch("spookd_inbox_lock", Settings.INBOX_LOCK);
            addDependentSwitch("spookd_inbox_lock_notifications", Settings.INBOX_LOCK_NOTIFICATIONS,
                    str("spookd_inbox_lock"), isOn(Settings.INBOX_LOCK));
        }

        if (SettingsStatus.hiddenChats) {
            String hiddenChats = str("spookd_hidden_chats");
            addPreference(
                    helper.switchPreference(
                            hiddenChats,
                            str("spookd_hidden_chats_desc"),
                            Settings.HIDDEN_CHATS
                    )
            );
            addPreference(
                    helper.availableWhen(
                            helper.listPreference(
                                    str("spookd_hidden_chats_taps"),
                                    str("spookd_hidden_chats_taps_desc"),
                                    Settings.HIDDEN_CHATS_TAPS
                            ),
                            hiddenChats,
                            isOn(Settings.HIDDEN_CHATS)
                    )
            );
            addDependentSwitch("spookd_hidden_chats_mute", Settings.HIDDEN_CHATS_MUTE, hiddenChats,
                    isOn(Settings.HIDDEN_CHATS));
            ListPref hideAgain = choicePreference(str("spookd_hidden_chats_hide_again"),
                    str("spookd_hidden_chats_hide_again_desc"), Settings.HIDDEN_CHATS_HIDE_AGAIN,
                    new CharSequence[]{str("spookd_hidden_chats_hide_again_background"),
                            str("spookd_hidden_chats_hide_again_inbox"), str("spookd_hidden_chats_hide_again_manual")},
                    new CharSequence[]{"background", "inbox", "manual"});
            addPreference(helper.availableWhen(hideAgain, hiddenChats, isOn(Settings.HIDDEN_CHATS)));
            // The chat of someone added by @username is found through the share patch's chat store lookup.
            if (SettingsStatus.addByLink && SettingsStatus.hiddenChatsShare) {
                addPreference(helper.availableWhen(clickRow("spookd_hidden_chats_add", HiddenChatsAdd::show),
                        hiddenChats, isOn(Settings.HIDDEN_CHATS)));
            }
        }

        section(str("spookd_activity_alerts"));
        if (SettingsStatus.activityAlerts) {
            addSwitch("spookd_activity_alert_online", Settings.ACTIVITY_ALERT_ONLINE);
            addSwitch("spookd_activity_alert_offline", Settings.ACTIVITY_ALERT_OFFLINE);
            addSwitch("spookd_activity_alert_typing", Settings.ACTIVITY_ALERT_TYPING);
            addSwitch("spookd_activity_alert_read", Settings.ACTIVITY_ALERT_READ);
            addPreference(clickRow("spookd_activity_alert_users", ActivityAlerts::showList));

            addPreference(choicePreference(str("spookd_presence_refresh"), str("spookd_presence_refresh_desc"),
                    Settings.PRESENCE_REFRESH_MINUTES,
                    new CharSequence[]{str("spookd_array_default"),
                            str("spookd_presence_refresh_every", 1), str("spookd_presence_refresh_every", 5),
                            str("spookd_presence_refresh_every", 15)},
                    new CharSequence[]{"default", "1", "5", "15"}));
        }
    }

    /** A ghost switch that shows as on and locked while Turn on all ghost modes covers it. */
    private void addGhostSwitch(String title, String summary, BooleanSetting setting) {
        addPreference(helper.forcedSwitchPreference(title, summary, setting, Pref::getTurnOnAllGhostModes, () -> true));
    }

    public void ghostSection() {
        if (!(SettingsStatus.ghostSection())) return;

        addSwitch("spookd_turn_on_all_ghost_modes", Settings.TURN_ON_ALL_GHOST_MODES);

        String storiesAnonymously = str("spookd_view_stories_anonymously");
        BooleanSupplier storyGhostOn = () -> SharedPref.getBooleanPref(Settings.VIEW_STORIES_ANONYMOUSLY)
                || SharedPref.getBooleanPref(Settings.TURN_ON_ALL_GHOST_MODES);
        section(str("spookd_section_stories"));
        if (SettingsStatus.viewStoriesAnonymously) {
            addGhostSwitch(storiesAnonymously, "", Settings.VIEW_STORIES_ANONYMOUSLY);
            addPreference(
                    helper.availableWhen(
                            helper.listPreference(
                                    str("spookd_story_ghost_mode"),
                                    "%s",
                                    Settings.STORY_GHOST_MODE
                            ),
                            storiesAnonymously,
                            storyGhostOn
                    )
            );
            addPreference(clickRow("spookd_story_ghost_users", StoryGhostList::showList));
        }
        addDependentSwitch(SettingsStatus.markStorySeenOnInteraction, "spookd_mark_story_seen_on_interaction",
                Settings.MARK_STORY_SEEN_ON_INTERACTION, storiesAnonymously, storyGhostOn);
        addDependentSwitch(SettingsStatus.markEarlierStoriesSeen, "spookd_mark_earlier_stories_seen",
                Settings.MARK_EARLIER_STORIES_SEEN, storiesAnonymously, storyGhostOn);

        section(str("spookd_section_next_story"));
        if (SettingsStatus.advanceStory) {
            addDependentSwitch("spookd_advance_story_on_mark_seen", Settings.ADVANCE_STORY_ON_MARK_SEEN,
                    storiesAnonymously, storyGhostOn);
            if (SettingsStatus.markStorySeenOnInteraction) {
                addSwitch("spookd_advance_story_on_like", Settings.ADVANCE_STORY_ON_LIKE);
                addSwitch("spookd_advance_story_on_reply", Settings.ADVANCE_STORY_ON_REPLY);
            }
        }

        String dmAnonymously = str("spookd_view_dm_anonymously");
        BooleanSupplier dmGhostOn = () -> SharedPref.getBooleanPref(Settings.VIEW_DM_ANONYMOUSLY)
                || SharedPref.getBooleanPref(Settings.TURN_ON_ALL_GHOST_MODES);
        section(str("spookd_section_messages"));
        if (SettingsStatus.viewDmAnonymously) {
            addGhostSwitch(dmAnonymously, str("spookd_view_dm_anonymously_desc"), Settings.VIEW_DM_ANONYMOUSLY);
        }
        if (SettingsStatus.dmGhostChats) {
            addPreference(
                    helper.availableWhen(
                            helper.listPreference(
                                    str("spookd_dm_ghost_mode"),
                                    "%s",
                                    Settings.DM_GHOST_MODE
                            ),
                            dmAnonymously,
                            dmGhostOn
                    )
            );
            addPreference(helper.availableWhen(clickRow("spookd_dm_ghost_chats", DmGhostChats::showList),
                    dmAnonymously, dmGhostOn));
        }
        if (SettingsStatus.markAsReadAfterReply) {
            // Migrates the old switch before the row reads the saved selection.
            Pref.markSeenOn();
            MultiSelectListPref markSeenOn = helper.multiSelectListPref(
                    str("spookd_mark_seen_on"),
                    str("spookd_mark_seen_on_desc"),
                    Settings.MARK_SEEN_ON
            );
            markSeenOn.setEntries(new CharSequence[]{
                    str("spookd_mark_seen_on_reply"),
                    str("spookd_mark_seen_on_reaction"),
                    str("spookd_mark_seen_on_send"),
                    str("spookd_mark_seen_on_typing")
            });
            markSeenOn.setEntryValues(new CharSequence[]{"reply", "reaction", "send", "typing"});
            addPreference(helper.availableWhen(markSeenOn, dmAnonymously, dmGhostOn));
        }
        addDependentSwitch(SettingsStatus.keepSeenLocally, "spookd_keep_seen_locally", Settings.KEEP_SEEN_LOCALLY,
                dmAnonymously, dmGhostOn);
        if (SettingsStatus.disableTypingStatus) {
            addGhostSwitch(str("spookd_disable_typing_status"), "", Settings.DISABLE_TYPING_STATUS);
        }
        if (SettingsStatus.disableScreenshotDetection) {
            addGhostSwitch(str("spookd_disable_screenshot_detection"), "", Settings.DISABLE_SCREENSHOT_DETECTION);
        }

        section(str("spookd_section_other"));
        if (SettingsStatus.pauseReelsWatchHistory) {
            addGhostSwitch(str("spookd_pause_reels_watch_history"), "", Settings.PAUSE_REELS_WATCH_HISTORY);
        }
        if (SettingsStatus.viewLiveAnonymously) {
            addGhostSwitch(str("spookd_view_live_anonymously"), "", Settings.VIEW_LIVE_ANONYMOUSLY);
        }
        if (SettingsStatus.fakeLocation) {
            addSwitch("spookd_fake_location", Settings.FAKE_LOCATION);
            Preference places = helper.buttonPreference(
                    str("spookd_fake_location_places"),
                    FakeLocationScreen.summary(),
                    "spookd_fake_location_places"
            );
            places.setOnPreferenceClickListener(preference -> {
                FakeLocationScreen.showPlaces(preference.getContext(),
                        () -> preference.setSummary(FakeLocationScreen.summary()));
                return true;
            });
            addPreference(places);
            FakePlaces.whenLoaded(() -> places.setSummary(FakeLocationScreen.summary()));
        }

    }

    public void linksSection() {
        if (!(SettingsStatus.linksSection())) return;

        addSwitch(SettingsStatus.openLinksExternally, "spookd_open_links_externally", Settings.OPEN_LINKS_EXTERNALLY);
        if (SettingsStatus.browserFilter) {
            addSwitch("spookd_browser_filter", Settings.BROWSER_FILTER);
            addPreference(clickRow("spookd_browser_lists", BrowserLists::show));
            addDependentSwitch("spookd_browser_auto_update", Settings.BROWSER_AUTO_UPDATE,
                    str("spookd_browser_filter"), isOn(Settings.BROWSER_FILTER));
            addDependentSwitch("spookd_browser_wifi_only", Settings.BROWSER_WIFI_ONLY,
                    str("spookd_browser_auto_update"), () -> SharedPref.getBooleanPref(Settings.BROWSER_FILTER)
                            && SharedPref.getBooleanPref(Settings.BROWSER_AUTO_UPDATE));
        }
        addTitleOnlySwitch(SettingsStatus.sanitizeShareLinks, "spookd_sanitize_share_links",
                Settings.SANITIZE_SHARE_LINKS);
        if (SettingsStatus.customSharingDomain) {
            addPreference(
                    helper.editTextPreference(
                            str("spookd_custom_sharing_domain"),
                            Links.customSharingDomainSummary(Pref.customSharingDomain()),
                            Settings.CUSTOM_SHARING_DOMAIN
                    )
            );
        }
        addSwitch(SettingsStatus.detectLinksInText, "spookd_detect_links_in_text", Settings.DETECT_LINKS_IN_TEXT);
        addSwitch(SettingsStatus.holdSendCopyLink, "spookd_hold_send_copy_link", Settings.HOLD_SEND_COPY_LINK);
    }

    private void addReelsScrolling(Preference lock) {
        SwitchPref scrolling = helper.switchPreference(str("spookd_disable_reels_scrolling"),
                str("spookd_disable_reels_scrolling_desc"), Settings.DISABLE_REELS_SCROLLING);
        ReelsScrollLockDialogs.bind(scrolling, lock, () -> helper.updateDependencies(screen));
        addPreference(scrolling);
    }

    private void limitsSection() {
        if (!SettingsStatus.disableReelsScrolling) return;

        Preference lock = helper.buttonPreference(str("spookd_reels_lock"), "", "spookd_reels_lock");
        addReelsScrolling(lock);
        addPreference(helper.forcedSwitchPreference(str("spookd_strict_reels_limit"),
                str("spookd_strict_reels_limit_desc"), Settings.STRICT_REELS_LIMIT,
                ReelsScrollLock::isActive, () -> SharedPref.getBooleanPref(Settings.DISABLE_REELS_SCROLLING)
                        || FocusLock.isForced(Settings.DISABLE_REELS_SCROLLING)));
        addPreference(lock);
        if (SettingsStatus.hideNavigationButtons) {
            Preference tabs = helper.navigationBarPreference(str("spookd_limits_hide_tab"),
                    str("spookd_limits_hide_tab_desc"));
            tabs.setKey("spookd_limits_hide_tab");
            addPreference(tabs);
        }
    }

    private void exploreSection() {
        section(str("spookd_explore_tab"));
        if (SettingsStatus.exploreTab) {
            addPreference(choicePreference(str("spookd_explore_tab_tap_action"), "%s", Settings.EXPLORE_TAB_TAP_ACTION,
                    new CharSequence[]{str("spookd_array_default"), str("spookd_explore_scroll_top"),
                            str("spookd_explore_open_search"), str("spookd_explore_scroll_then_search")},
                    new CharSequence[]{"default", "scroll_top", "search", "scroll_then_search"}));
            addSwitch("spookd_explore_tab_search_from_other_tabs", Settings.EXPLORE_TAB_SEARCH_FROM_OTHER_TABS);
            addDependentSwitch("spookd_explore_tap_search_keyboard", Settings.EXPLORE_TAP_SEARCH_KEYBOARD,
                    str("spookd_explore_open_search"), () -> {
                        String action = SharedPref.getStringPref(Settings.EXPLORE_TAB_TAP_ACTION);
                        return "search".equals(action) || "scroll_then_search".equals(action)
                                || SharedPref.getBooleanPref(Settings.EXPLORE_TAB_SEARCH_FROM_OTHER_TABS);
                    });
            addSwitch("spookd_explore_confirm_refresh", Settings.EXPLORE_CONFIRM_REFRESH);
        }

        section(str("spookd_explore_grid"));
        addTitleOnlyLockableSwitch(SettingsStatus.disableExplore, "spookd_disable_explore", Settings.DISABLE_EXPLORE);
        if (SettingsStatus.exploreFeed) {
            addPreference(choicePreference(str("spookd_explore_feed_mode"), str("spookd_explore_feed_mode_desc"),
                    Settings.EXPLORE_FEED_MODE,
                    new CharSequence[]{str("spookd_explore_feed_for_you"), str("spookd_explore_feed_non_personalized"),
                            str("spookd_explore_feed_remember")},
                    new CharSequence[]{"default", "non_personalized", "remember"}));
            addSwitch("spookd_explore_disable_autoplay", Settings.EXPLORE_DISABLE_AUTOPLAY);
            addDependentSwitch("spookd_explore_carousel_badge", Settings.EXPLORE_CAROUSEL_BADGE,
                    str("spookd_explore_disable_autoplay"), isOn(Settings.EXPLORE_DISABLE_AUTOPLAY));
        }
        addSwitch(SettingsStatus.squareExploreGrid, "spookd_square_explore_grid", Settings.SQUARE_EXPLORE_GRID);

        section(str("spookd_explore_search"));
        searchOptions();
        addSwitch(SettingsStatus.hideSearchSuggestions, "spookd_hide_search_suggestions",
                Settings.HIDE_SEARCH_SUGGESTIONS);
    }

    private void searchOptions() {
        addSwitch(SettingsStatus.hideRecentSearches, "spookd_hide_recent_searches", Settings.HIDE_RECENT_SEARCHES);
        addSwitch(SettingsStatus.restoreAccountSearch, "spookd_restore_account_search",
                Settings.RESTORE_ACCOUNT_SEARCH);
    }

    private void distractionFreeSection(boolean indexing) {
        if (!(SettingsStatus.distractionFreeSection())) return;

        if (SettingsStatus.focusLock) {
            addPreference(
                    helper.buttonPreference(
                            str("spookd_focus_lock"),
                            FocusLock.statusSummary(),
                            Constants.SPOOKD_FRAGMENT_FOCUS_LOCK
                    )
            );
        }

        section(str("spookd_section_feed"));
        addSwitch(SettingsStatus.hideFeedPosts, "spookd_hide_feed_posts", Settings.HIDE_FEED_POSTS);
        addTitleOnlySwitch(SettingsStatus.disableFeedAutoRefresh, "spookd_disable_feed_auto_refresh",
                Settings.DISABLE_FEED_AUTO_REFRESH);
        addLockableSwitch(SettingsStatus.limitFollowingFeed, "spookd_limit_following_feed",
                Settings.LIMIT_FOLLOWING_FEED);
        if (SettingsStatus.disableDiscoverPeople || SettingsStatus.recommendedFlags) {
            BooleanSetting setting = Settings.hideSuggestedAccounts();
            SwitchPref hideSuggested = new SwitchPref(context);
            hideSuggested.setKey(setting.key);
            hideSuggested.setTitle(str("spookd_disable_discover_people"));
            // A framework default would be saved on first display and outlive this patch configuration.
            hideSuggested.setChecked(setting.defaultValue);
            addPreference(hideSuggested);
        }
        addTitleOnlySwitch(SettingsStatus.disableVideoAutoplay, "spookd_disable_video_autoplay",
                Settings.DISABLE_VIDEO_AUTOPLAY);
        addLockableSwitch(SettingsStatus.disableSwipeToCreate, "spookd_disable_swipe_to_create",
                Settings.DISABLE_SWIPE_TO_CREATE);

        section(str("spookd_section_stories"));
        addLockableSwitch(SettingsStatus.hideStoriesTray, "spookd_hide_stories_tray", Settings.HIDE_STORIES_TRAY);
        addTitleOnlyLockableSwitch(SettingsStatus.disableStories, "spookd_disable_stories", Settings.DISABLE_STORIES);
        addTitleOnlyLockableSwitch(SettingsStatus.disableHighlights, "spookd_disable_highlights",
                Settings.DISABLE_HIGHLIGHTS);

        section(str("spookd_section_reels"));
        if (SettingsStatus.disableReelsScrolling && !indexing) addReelsScrolling(null);
        if (SettingsStatus.hideFollowButton) {
            addFollowButtonPreference();
        }
        addSwitch(SettingsStatus.hideReelsCommentBar, "spookd_hide_reels_comment_bar", Settings.HIDE_REELS_COMMENT_BAR);
        addSwitch(SettingsStatus.hideReelsSocialContext, "spookd_hide_reels_social_context",
                Settings.HIDE_REELS_SOCIAL_CONTEXT);
        addSwitch(SettingsStatus.hideReelsTabHeader, "spookd_hide_reels_tab_header", Settings.HIDE_REELS_TAB_HEADER);
        addSwitch(SettingsStatus.hideReelsVisualSearch, "spookd_hide_reels_visual_search",
                Settings.HIDE_REELS_VISUAL_SEARCH);
        addSwitch(SettingsStatus.hideAudioUnavailableToast, "spookd_hide_audio_unavailable_toast",
                Settings.HIDE_AUDIO_UNAVAILABLE_TOAST);

        section(str("spookd_section_buttons_counts"));
        if (SettingsStatus.hideLikes) {
            addTitleOnlyMultiSelect("spookd_hide_likes", Settings.HIDE_LIKE_BUTTON_SURFACES);
        }
        if (SettingsStatus.hideCounts) {
            MultiSelectListPref hideCounts = helper.multiSelectListPref(
                    str("spookd_hide_counts"),
                    str("spookd_hide_counts_desc"),
                    Settings.HIDE_COUNTS
            );
            hideCounts.setEntries(new CharSequence[]{
                    str("spookd_hide_counts_likes"),
                    str("spookd_hide_counts_comments"),
                    str("spookd_hide_counts_reposts"),
                    str("spookd_hide_counts_shares"),
                    str("spookd_hide_counts_saves")
            });
            hideCounts.setEntryValues(new CharSequence[]{"likes", "comments", "reposts", "shares", "saves"});
            addPreference(hideCounts);
        }
        if (SettingsStatus.hideShareButton) {
            addTitleOnlyMultiSelect("spookd_hide_share_button", Settings.HIDE_SHARE_BUTTON_SURFACES);
        }
        if (SettingsStatus.hideSaveButtons) {
            addTitleOnlyMultiSelect("spookd_hide_save_buttons", Settings.HIDE_SAVE_BUTTON_SURFACES);
        }
        if (SettingsStatus.hideReshareButton) {
            addTitleOnlyMultiSelect("spookd_hide_reshare_button", Settings.HIDE_RESHARE_BUTTON_SURFACES);
        }

        section(str("spookd_section_double_tap"));
        addTitleOnlyLockableSwitch(SettingsStatus.disableDoubleTapLike, "spookd_disable_double_tap_like_post",
                Settings.DISABLE_DOUBLE_TAP_LIKE_POST);
        addTitleOnlyLockableSwitch(SettingsStatus.disableDoubleTapLike, "spookd_disable_double_tap_like_reel",
                Settings.DISABLE_DOUBLE_TAP_LIKE_REEL);
        addTitleOnlyLockableSwitch(SettingsStatus.disableDoubleTapLike, "spookd_disable_double_tap_like_comment",
                Settings.DISABLE_DOUBLE_TAP_LIKE_COMMENT);
        addTitleOnlyLockableSwitch(SettingsStatus.disableDoubleTapLike, "spookd_disable_double_tap_like_message",
                Settings.DISABLE_DOUBLE_TAP_LIKE_MESSAGE);

        section(str("spookd_section_comments"));
        addTitleOnlyLockableSwitch(SettingsStatus.disableComments, "spookd_disable_comments",
                Settings.DISABLE_COMMENTS);
        addSwitch(SettingsStatus.hideCommentEmojiBar, "spookd_hide_comment_emoji_bar", Settings.HIDE_COMMENT_EMOJI_BAR);
        addSwitch(SettingsStatus.hideCommentGiftsButton, "spookd_hide_comment_gifts_button",
                Settings.HIDE_COMMENT_GIFTS_BUTTON);

        if (!indexing) {
            section(str("spookd_section_search_explore"));
            addTitleOnlyLockableSwitch(SettingsStatus.disableExplore, "spookd_disable_explore", Settings.DISABLE_EXPLORE);
            searchOptions();
            addSwitch(SettingsStatus.squareExploreGrid, "spookd_square_explore_grid", Settings.SQUARE_EXPLORE_GRID);
        }

        section(str("spookd_section_messages"));
        addLockableSwitch(SettingsStatus.hideNotesTray, "spookd_hide_notes_tray", Settings.HIDE_NOTES_TRAY);
        addSwitch(SettingsStatus.hideInboxInstants, "spookd_hide_inbox_instants", Settings.HIDE_INBOX_INSTANTS);
        addLockableSwitch(SettingsStatus.hideHiddenRequests, "spookd_hide_hidden_requests",
                Settings.HIDE_HIDDEN_REQUESTS);
        addSwitch(SettingsStatus.hideChatBlendButton, "spookd_hide_chat_blend_button", Settings.HIDE_CHAT_BLEND_BUTTON);
        addSwitch(SettingsStatus.hideFriendsMap, "spookd_hide_friends_map", Settings.HIDE_FRIENDS_MAP);
        addTitleOnlyLockableSwitch(SettingsStatus.hideGroupCreationOnSharesheet,
                "spookd_hide_group_creation_button_on_sharesheet", Settings.HIDE_GROUP_CREATION_BUTTON_ON_SHARESHEET);

        section(str("spookd_section_profile_meta"));
        addSwitch(SettingsStatus.hideMetaPromotions, "spookd_hide_meta_promotions", Settings.HIDE_META_PROMOTIONS);
        addSwitch(SettingsStatus.hideThreadsButton, "spookd_hide_threads_button", Settings.HIDE_THREADS_BUTTON);
        addSwitch(SettingsStatus.hideProfileNotesBubble, "spookd_hide_profile_notes_bubble",
                Settings.HIDE_PROFILE_NOTES_BUBBLE);
        addSwitch(SettingsStatus.hideMuse, "spookd_hide_muse", Settings.HIDE_MUSE);
    }

    /** Feed posts, Reels and stories; Focus Lock can hold the Reels part. */
    private void addFollowButtonPreference() {
        MultiSelectListPref picker = helper.multiSelectListPref(
                str("spookd_hide_follow_button"), "", Settings.HIDE_FOLLOW_BUTTON_SURFACES);
        if (FocusLock.isForced(Settings.HIDE_REELS_FOLLOW_BUTTON)) {
            // Saving the forced value would keep the Reels follow button hidden after the lock expires.
            picker.setEntries(new CharSequence[]{
                    str("spookd_download_buttons_feed"),
                    str("spookd_download_buttons_stories")
            });
            picker.setEntryValues(new CharSequence[]{"posts", "stories"});
            picker.setSummary(str("spookd_navigation_tab_reels") + " · " + str("spookd_focus_lock_enforced"));
        }
        addPreference(picker);
    }

    private void addLockableSwitch(boolean shown, String titleKey, BooleanSetting setting) {
        if (shown) addLockableSwitch(str(titleKey), str(titleKey + "_desc"), setting);
    }

    private void addTitleOnlyLockableSwitch(boolean shown, String titleKey, BooleanSetting setting) {
        if (shown) addLockableSwitch(str(titleKey), "", setting);
    }

    /** Adds a Distraction free switch, shown forced on while Focus Lock holds it. */
    private void addLockableSwitch(String title, String summary, BooleanSetting setting) {
        addPreference(
                helper.forcedSwitchPreference(
                        title,
                        summary,
                        setting,
                        FocusLock.isForced(setting),
                        str("spookd_focus_lock_enforced")
                )
        );
    }

    /**
     * The Focus Lock screen: what to hold, for how long, and the lock itself.
     *
     * The picker lists the same settings as the Distraction free screen, by the same names, so
     * it is obvious what each entry will do. Everything except the action row is disabled while
     * the lock is on, since changing it then would defeat the point.
     */
    public void buildFocusLockSection() {
        if (!SettingsStatus.focusLock) return;

        boolean locked = FocusLock.isActive();

        addPreference(
                helper.buttonPreference(
                        FocusLock.buttonTitle(),
                        FocusLock.statusSummary(),
                        "spookd_focus_lock_action"
                )
        );

        FocusLockDurationPreference duration = new FocusLockDurationPreference(context);
        duration.setTitle(str("spookd_focus_lock_duration"));
        duration.setEnabled(!locked);
        addPreference(duration);

        PreferenceCategory targets = addCategory(str("spookd_focus_lock_targets"));
        for (FocusLockTargets.Target target : FocusLockTargets.available()) {
            SwitchPref pref = helper.switchPreference(
                    str(target.titleKey),
                    target.summaryKey == null ? "" : str(target.summaryKey),
                    Pref.focusLockSelection(target.key)
            );
            if (locked) pref.setSwitchInteractionEnabled(false);
            addPreference(targets, pref);
        }
    }

    /** Appearance: theme, the action bars and other interface changes. Always shown, since the action bar rows always are. */
    public void buildMiscSection() {
        section(str("spookd_section_theme"));
        if (MaterialYouTheme.isAmoledAvailable()) {
            addPreference(
                    helper.availableWhen(
                            helper.switchPreference(
                                    str("spookd_amoled_title"),
                                    str("spookd_amoled_desc"),
                                    Settings.AMOLED_THEME
                            ),
                            str("spookd_instagram_dark_mode"),
                            () -> MaterialYouTheme.canEnableAmoled(context)
                    )
            );
        }
        if (MaterialYouTheme.isMaterialYouAvailable()) {
            addPreference(
                    helper.switchPreference(
                            str("spookd_material_you_title"),
                            str("spookd_material_you_desc"),
                            Settings.MATERIAL_YOU_THEME
                    )
            );
            addPreference(
                    helper.availableWhen(
                            new SeedColorPreference(context, str("spookd_material_you_seed_title")),
                            str("spookd_material_you_title"),
                            MaterialYouTheme::isMaterialYouEnabled
                    )
            );
        }
        if (SettingsStatus.changeAppIcon && AppIcons.isSupported(context)) {
            addPreference(new AppIconPreference(context));
        }
        if (SettingsStatus.fontSection()) {
            addPreference(
                    helper.buttonPreference(
                            str("spookd_category_font"),
                            "",
                            Constants.SPOOKD_FRAGMENT_FONT
                    )
            );
        }
        if (SettingsStatus.changeLikeAnimation) {
            addList("spookd_change_like_animation", Settings.CHANGE_LIKE_ANIMATION);
        }

        section(str("spookd_category_action_bar"));
        buildActionBarSection();

        section(str("spookd_section_layout_haptics"));
        addTitleOnlySwitch(SettingsStatus.removeEmptyBottomSpace, "spookd_remove_empty_bottom_space",
                Settings.REMOVE_EMPTY_BOTTOM_SPACE);
        addSwitch(SettingsStatus.disableAppHaptics, "spookd_disable_app_haptics", Settings.DISABLE_APP_HAPTICS);
    }

    public void profileSection() {
        if (!SettingsStatus.profileSection()) return;

        section(str("spookd_section_followers"));
        addSwitch(SettingsStatus.followBackIndicator, "spookd_follow_back_indicator", Settings.FOLLOW_BACK_INDICATOR);
        if (SettingsStatus.followBackIndicator || SettingsStatus.followListNonFollowerBadge) {
            addPreference(
                    helper.availableWhen(
                            helper.switchPreference(
                                    str("spookd_fbi_color_indicator"),
                                    "",
                                    Settings.FOLLOW_BACK_COLOR_INDICATOR
                            ),
                            str(SettingsStatus.followBackIndicator
                                    ? "spookd_follow_back_indicator" : "spookd_follow_list_non_follower_badge"),
                            () -> (SettingsStatus.followBackIndicator
                                    && SharedPref.getBooleanPref(Settings.FOLLOW_BACK_INDICATOR))
                                    || (SettingsStatus.followListNonFollowerBadge
                                    && SharedPref.getBooleanPref(Settings.FOLLOW_LIST_NON_FOLLOWER_BADGE))
                    )
            );
        }
        addSwitch(SettingsStatus.followListNonFollowerBadge, "spookd_follow_list_non_follower_badge",
                Settings.FOLLOW_LIST_NON_FOLLOWER_BADGE);
        addSwitch(SettingsStatus.exactProfileCounts, "spookd_exact_profile_counts", Settings.EXACT_PROFILE_COUNTS);

        section(str("spookd_profile_analyzer"));
        if (SettingsStatus.profileAnalyzer) {
            addPreference(helper.buttonPreference(str("spookd_profile_analyzer"),
                    ProfileAnalyzer.rowSummary(context), "profile_analyzer"));
            addSwitch("spookd_track_visited_profiles", Settings.TRACK_VISITED_PROFILES);
            addPreference(AutoRefresh.preference(context));
        }

        section(str("spookd_section_profile_layout"));
        addSwitch(SettingsStatus.profileSavedTab, "spookd_profile_saved_tab", Settings.PROFILE_SAVED_TAB);
        addSwitch(SettingsStatus.squareProfileGrid, "spookd_square_profile_grid", Settings.SQUARE_PROFILE_GRID);
        addSwitch(SettingsStatus.hideProfileGridReels, "spookd_hide_profile_grid_reels",
                Settings.HIDE_PROFILE_GRID_REELS);
        if (SettingsStatus.profileReelsSort) {
            addPreference(choicePreference(str("spookd_profile_reels_sort"), str("spookd_profile_reels_sort_desc"),
                    Settings.PROFILE_REELS_SORT,
                    new CharSequence[]{str("spookd_array_default"),
                            str("spookd_profile_reels_sort_keep"), str("spookd_profile_reels_sort_remove")},
                    new CharSequence[]{"default", "keep", "remove"}));
        }
        addSwitch(SettingsStatus.profileJustWatched, "spookd_profile_just_watched", Settings.PROFILE_JUST_WATCHED);
        addSwitch(SettingsStatus.reorderHighlights, "spookd_reorder_highlights", Settings.REORDER_HIGHLIGHTS);
    }

    public void playbackSection() {
        if (!SettingsStatus.playbackSection()) return;

        section(str("spookd_section_reels"));
        addTitleOnlySwitch(SettingsStatus.openReelsOnFollowing, "spookd_open_reels_on_following",
                Settings.OPEN_REELS_ON_FOLLOWING);
        if (SettingsStatus.reelsPlayerOptions) {
            addSwitch("spookd_reels_start_muted", Settings.REELS_START_MUTED);
            addSwitch("spookd_reels_tap_to_pause", Settings.REELS_TAP_TO_PAUSE);
        }
        addSwitch(SettingsStatus.reelsHoldToPause, "spookd_reels_hold_to_pause", Settings.REELS_HOLD_TO_PAUSE);
        addSwitch(SettingsStatus.reelsPlayerOptions, "spookd_reels_stop_looping", Settings.REELS_STOP_LOOPING);
        if (SettingsStatus.reelsAutoScroll) {
            addList("spookd_reels_auto_scroll", Settings.REELS_AUTO_SCROLL);
        }
        addSwitch(SettingsStatus.resumeReelsAfterScrolling, "spookd_resume_reels_after_scrolling",
                Settings.RESUME_REELS_AFTER_SCROLLING);

        section(str("spookd_section_videos"));
        if (SettingsStatus.longVideoControls) {
            addSwitch("spookd_long_video_controls", Settings.LONG_VIDEO_CONTROLS);
            ActionMenuEditorPreference actions = new ActionMenuEditorPreference(context);
            actions.setKey("spookd_long_video_menu");
            actions.setTitle(str("spookd_long_video_menu"));
            actions.setSummary(str("spookd_long_video_menu_desc"));
            addPreference(actions);
        }
        addSwitch(SettingsStatus.playbackSpeedControls, "spookd_playback_speed_controls",
                Settings.PLAYBACK_SPEED_CONTROLS);
        if (SettingsStatus.defaultPlaybackSpeed) {
            addList("spookd_default_playback_speed", Settings.DEFAULT_PLAYBACK_SPEED);
        }
        addSwitch(SettingsStatus.reelsPlayerOptions, "spookd_expanded_feed_videos_muted",
                Settings.EXPANDED_FEED_VIDEOS_MUTED);
        addSwitch(SettingsStatus.keepOtherAudio, "spookd_keep_other_audio", Settings.KEEP_OTHER_AUDIO);
        // Instagram's PiP view needs Android 15; the switch does nothing below it.
        addSwitch(SettingsStatus.pipForVideos && Build.VERSION.SDK_INT >= 35, "spookd_pip_for_videos",
                Settings.PIP_FOR_VIDEOS);
    }

    /** Posts and links: post tools, links, confirmations and feed refresh. */
    public void postsAndLinksSection() {
        if (!SettingsStatus.postsAndLinksSection()) return;

        section(str("spookd_gallery_tab_posts"));
        addSwitch(SettingsStatus.moreOptionsOnPost, "spookd_enable_more_options_on_post",
                Settings.ENABLE_MORE_OPTIONS_ON_POST);
        addSwitch(SettingsStatus.copyCommentButton, "spookd_copy_comment", Settings.COMMENT_COPY_BUTTON);
        addSwitch(SettingsStatus.copyMediaCommentButton, "spookd_copy_media_comment",
                Settings.COMMENT_COPY_MEDIA_BUTTON);
        addSwitch(SettingsStatus.saveMediaCommentButton, "spookd_save_media_comment",
                Settings.COMMENT_SAVE_MEDIA_BUTTON);
        addSwitch(SettingsStatus.copyTextOnLongPress, "spookd_copy_text_on_long_press",
                Settings.COPY_TEXT_ON_LONG_PRESS);
        addSwitch(SettingsStatus.feedLongPressPreview, "spookd_feed_long_press_preview",
                Settings.FEED_LONG_PRESS_PREVIEW);
        addSwitch(SettingsStatus.improveImageViewing, "spookd_improve_image_viewing", Settings.IMPROVE_IMAGE_VIEWING);

        section(str("spookd_category_links"));
        linksSection();

        section(str("spookd_section_confirm_likes"));
        addSwitch(SettingsStatus.confirmFeedLike || SettingsStatus.confirmReelLike, "spookd_confirm_like",
                Settings.CONFIRM_LIKE);
        if (SettingsStatus.confirmDoubleTapLike) {
            MultiSelectListPref doubleTap = helper.multiSelectListPref(
                    str("spookd_confirm_double_tap_like"), str("spookd_confirm_double_tap_like_desc"), Settings.CONFIRM_DOUBLE_TAP_LIKE);
            doubleTap.setEntries(new CharSequence[]{
                    str("spookd_gallery_tab_posts"), str("spookd_navigation_tab_reels")});
            doubleTap.setEntryValues(new CharSequence[]{"posts", "reels"});
            addPreference(doubleTap);
        }
        addSwitch(SettingsStatus.confirmStoryLike || SettingsStatus.confirmStoryReaction, "spookd_confirm_story_like",
                Settings.CONFIRM_STORY_LIKE);
        addSwitch(SettingsStatus.confirmCommentLike, "spookd_confirm_comment_like", Settings.CONFIRM_COMMENT_LIKE);
        addSwitch(SettingsStatus.confirmComment || SettingsStatus.confirmCommentSheet, "spookd_confirm_comment",
                Settings.CONFIRM_COMMENT);
        addSwitch(SettingsStatus.confirmReelRepost || SettingsStatus.confirmFeedRepost, "spookd_confirm_repost",
                Settings.CONFIRM_REPOST);

        section(str("spookd_section_confirm_other"));
        addSwitch(SettingsStatus.confirmFollow, "spookd_confirm_follow", Settings.CONFIRM_FOLLOW);
        addSwitch(SettingsStatus.confirmUnfollow, "spookd_confirm_unfollow", Settings.CONFIRM_UNFOLLOW);
        addSwitch(SettingsStatus.confirmFollowRequest, "spookd_confirm_follow_request",
                Settings.CONFIRM_FOLLOW_REQUEST);
        if (SettingsStatus.confirmDmActionsSection()) {
            // Migrates the old switch before the row reads the saved selection.
            Pref.confirmDmActionsOn();
            MultiSelectListPref dmActions = helper.multiSelectListPref(
                    str("spookd_confirm_dm_actions"), str("spookd_confirm_dm_actions_desc"), Settings.CONFIRM_DM_ACTIONS_ON);
            List<CharSequence> entries = new ArrayList<>();
            List<CharSequence> values = new ArrayList<>();
            if (SettingsStatus.confirmDisappearingMessages) {
                entries.add(str("spookd_confirm_dm_actions_vanish"));
                values.add("vanish");
            }
            if (SettingsStatus.confirmDmReactions) {
                entries.add(str("spookd_confirm_dm_actions_reaction"));
                values.add("reaction");
            }
            if (SettingsStatus.confirmVoiceMessages) {
                entries.add(str("spookd_confirm_dm_actions_voice"));
                values.add("voice");
            }
            if (SettingsStatus.confirmGroupChats) {
                entries.add(str("spookd_confirm_dm_actions_group"));
                values.add("group");
            }
            if (SettingsStatus.confirmChatMessages) {
                entries.add(str("spookd_confirm_dm_actions_message"));
                values.add("message");
            }
            dmActions.setEntries(entries.toArray(new CharSequence[0]));
            dmActions.setEntryValues(values.toArray(new CharSequence[0]));
            addPreference(dmActions);
        }
        addSwitch(SettingsStatus.confirmCall, "spookd_confirm_call", Settings.CONFIRM_CALL);
        addSwitch(SettingsStatus.confirmRefresh, "spookd_confirm_refresh", Settings.CONFIRM_REFRESH);

        section(str("spookd_category_refresh"));
        if (SettingsStatus.refreshControls) {
            addSwitch("spookd_disable_home_tab_refresh", Settings.DISABLE_HOME_TAB_REFRESH);
            addSwitch("spookd_disable_home_background_refresh", Settings.DISABLE_HOME_BACKGROUND_REFRESH);
            addSwitch("spookd_disable_reels_tab_refresh", Settings.DISABLE_REELS_TAB_REFRESH);
        }
    }

    public void buildInstantsSection() {
        section(str("spookd_section_viewing"));
        if (SettingsStatus.instantsSeen) {
            addSwitch("spookd_instants_dont_mark_seen", Settings.INSTANTS_DONT_MARK_SEEN);
            addPreference(clickRow("spookd_instants_always_seen_users",
                    host -> InstantsMenu.showUserList(host, true)));
            addPreference(clickRow("spookd_instants_never_seen_users",
                    host -> InstantsMenu.showUserList(host, false)));
        }
        if (SettingsStatus.instantsDownload) {
            addSwitch("spookd_instants_download", Settings.INSTANTS_DOWNLOAD);
            addTitleOnlyButton("spookd_view_saved_instants");
        }

        section(str("spookd_section_sending"));
        addSwitch(SettingsStatus.instantsUpload, "spookd_send_media_as_instants", Settings.SEND_MEDIA_AS_INSTANTS);
        addSwitch(SettingsStatus.disableInstantsCreation, "spookd_disable_instants_creation",
                Settings.DISABLE_INSTANTS_CREATION);
        addSwitch(SettingsStatus.confirmInstantVideo, "spookd_confirm_instant_video", Settings.CONFIRM_INSTANT_VIDEO);
        addSwitch(SettingsStatus.confirmInstantReaction, "spookd_confirm_instant_reaction",
                Settings.CONFIRM_INSTANT_REACTION);
    }

    public void buildDownloadSection() {
        if (!SettingsStatus.downloadSection()) return;

        section(str("spookd_section_download_buttons"));
        addPreference(
                helper.switchPreference(
                        str("spookd_enable_download"),
                        "",
                        Settings.ENABLE_DOWNLOAD
                )
        );

        if (SettingsStatus.feedDownloadButton || SettingsStatus.reelDownloadButton
                || SettingsStatus.storyDownloadButton) {
            addPreference(
                    helper.availableWhen(
                            new DownloadButtonPreference(context),
                            str("spookd_enable_download"),
                            isOn(Settings.ENABLE_DOWNLOAD)
                    )
            );
        }
        if (SettingsStatus.downloadMedia) {
            addPreference(
                    helper.availableWhen(
                            helper.buttonPreference(
                                    str("spookd_action_button"),
                                    str("spookd_action_button_desc"),
                                    Constants.SPOOKD_FRAGMENT_ACTION_BUTTON
                            ),
                            str("spookd_enable_download"),
                            isOn(Settings.ENABLE_DOWNLOAD)
                    )
            );
        }
        addSwitch("spookd_enable_direct_download", Settings.ENABLE_DIRECT_DOWNLOAD);
        addDependentSwitch(SettingsStatus.audioPageDownloadButton, "spookd_audio_page_download_button",
                Settings.AUDIO_PAGE_DOWNLOAD_BUTTON, str("spookd_enable_download"),
                isOn(Settings.ENABLE_DOWNLOAD));

        section(str("spookd_section_saving"));
        String phoneStorageReason = Build.VERSION.SDK_INT < 30
                ? str("spookd_save_downloads_to_phone_storage_old_android")
                : Gallery.canOpen(context) ? null : str("spookd_save_downloads_to_phone_storage_no_lock");
        addPreference(
                helper.forcedSwitchPreference(
                        str("spookd_save_downloads_to_phone_storage"),
                        str("spookd_save_downloads_to_phone_storage_desc"),
                        Settings.SAVE_DOWNLOADS_TO_PHONE_STORAGE,
                        phoneStorageReason != null,
                        phoneStorageReason
                )
        );

        addPreference(
                helper.buttonPreference(
                        str("spookd_download_set_path"),
                        StorageUtils.getCustomPathForDisplay(),
                        "spookd_download_set_path"
                )
        );

        addSwitch("spookd_download_username_folder", Settings.DOWNLOAD_USERNAME_FOLDER);

        addPreference(
                helper.downloadFileNameTemplatePreference(
                        str("spookd_download_file_name_template"),
                        Pref.downloadFileNameTemplate(),
                        Settings.DOWNLOAD_FILE_NAME_TEMPLATE
                )
        );

        addPreference(
                helper.listPreference(
                        str("spookd_download_conflict_policy"),
                        str("spookd_download_conflict_policy_media_desc"),
                        Settings.DOWNLOAD_CONFLICT_POLICY
                )
        );

        section(str("spookd_section_format"));
        addSwitch("spookd_prefer_dash_format", Settings.PREFER_DASH_FORMAT);
        addDependentSwitch("spookd_dash_audio_aac_lc", Settings.DASH_AUDIO_AAC_LC, str("spookd_prefer_dash_format"),
                isOn(Settings.PREFER_DASH_FORMAT));
        addSwitch("spookd_embed_download_metadata", Settings.EMBED_DOWNLOAD_METADATA);

        if(SettingsStatus.downloadWithExternalDownloader) {
            addPreference(
                    helper.switchPreference(
                            str("spookd_download_with_external_downloader"),
                            "",
                            Settings.DOWNLOAD_WITH_EXTERNAL_DOWNLOADER
                    )
            );

            addPreference(
                    helper.availableWhen(
                            helper.editTextPreference(
                                    str("spookd_external_downloader_package_name"),
                                    Pref.externalDownloaderPackageName(),
                                    Settings.EXTERNAL_DOWNLOADER_PACKAGE_NAME
                            ),
                            str("spookd_download_with_external_downloader"),
                            isOn(Settings.DOWNLOAD_WITH_EXTERNAL_DOWNLOADER)
                    )
            );
        }

        section(str("spookd_private_gallery"));
        addPreference(describedButton("spookd_private_gallery"));

        addPreference(clickRow("spookd_gallery_backup", host -> {
            if (host instanceof Activity) GalleryBackup.chooseLocked((Activity) host);
        }));

        addSwitch(SettingsStatus.galleryPicker, "spookd_gallery_picker", Settings.GALLERY_PICKER);
        addSwitch(SettingsStatus.storyStickerGallery, "spookd_story_sticker_gallery", Settings.STORY_STICKER_GALLERY);
        addSwitch(SettingsStatus.homeLongPressSettings, "spookd_home_long_press_gallery",
                Settings.HOME_LONG_PRESS_GALLERY);

        section(str("spookd_section_history_cleanup"));
        addPreference(describedButton("spookd_download_history"));

        CharSequence[] limits = {"100", "250", "500", "1000", "2000"};
        ListPref historyLimit = choicePreference(str("spookd_download_history_limit"),
                str("spookd_download_history_limit_desc"), Settings.DOWNLOAD_HISTORY_LIMIT, limits, limits);
        historyLimit.setOnPreferenceChangeListener((preference, newValue) -> {
            if (!helper.setValue(preference, newValue)) return false;
            // The new value, not the getter, which reads the default while features are off.
            int limit = Integer.parseInt((String) newValue);
            Utils.runOnBackgroundThread(() -> DownloadHistory.applyLimit(limit));
            return true;
        });
        addPreference(historyLimit);

        addPreference(galleryLimitPreference("spookd_gallery_max_age_days", "spookd_gallery_max_age_days_desc",
                Settings.GALLERY_MAX_AGE_DAYS,
                Pref::galleryMaxAgeDays));
        addPreference(galleryLimitPreference("spookd_gallery_max_size_gb", "spookd_gallery_max_size_gb_desc",
                Settings.GALLERY_MAX_SIZE_GB,
                () -> Pref.galleryMaxBytes() / 1_000_000_000L));
    }

    /** Which download buttons the action button replaces, its icon and its menu. */
    public void buildActionButtonSection() {
        if (!SettingsStatus.downloadMedia) return;

        CharSequence[] kinds = {str("spookd_action_button_kind_download"), str("spookd_action_button_kind_action")};
        CharSequence[] kindValues = {"download", Pref.ACTION_BUTTON};
        if (SettingsStatus.feedDownloadButton) {
            addPreference(choicePreference(str("spookd_action_button_feed"), "%s", Settings.ACTION_BUTTON_FEED, kinds,
                    kindValues));
        }
        if (SettingsStatus.reelDownloadButton) {
            addPreference(choicePreference(str("spookd_action_button_reels"), "%s", Settings.ACTION_BUTTON_REELS, kinds,
                    kindValues));
        }
        if (SettingsStatus.storyDownloadButton) {
            addPreference(choicePreference(str("spookd_action_button_stories"), "%s", Settings.ACTION_BUTTON_STORIES,
                    kinds, kindValues));
        }
        addPreference(choicePreference(str("spookd_action_button_dm"), "%s", Settings.ACTION_BUTTON_DM, kinds,
                kindValues));

        ListPref icon = new ListPref(context) {
            @Override
            protected void onSetInitialValue(boolean restoreValue, Object defaultValue) {
                super.onSetInitialValue(restoreValue, defaultValue);
                setEntries(new CharSequence[]{
                        str("spookd_action_button_icon_sliders"), str("spookd_action_button_icon_ghost")});
                setEntryValues(new CharSequence[]{"sliders", "ghost"});
            }

            @Override
            protected void onBindView(View view) {
                super.onBindView(view);
                InstagramPreferenceStyle.bindIcon(view, "ghost".equals(getValue())
                        ? "spookd_action_ghost" : "instagram_sliders_pano_outline_24");
            }
        };
        icon.setTitle(str("spookd_action_button_icon"));
        icon.setDialogTitle(icon.getTitle());
        // Instagram keeps each feed row's built button; Reels and stories redraw it on their next render.
        icon.setSummary(str("spookd_action_button_icon_summary"));
        icon.setKey(Settings.ACTION_BUTTON_ICON.key);
        icon.setDefaultValue(Settings.ACTION_BUTTON_ICON.defaultValue);
        addPreference(icon);

        ActionMenuEditorPreference actions = new ActionMenuEditorPreference(context);
        actions.setTitle(str("spookd_action_button_actions"));
        actions.setSummary(str("spookd_action_button_actions_desc"));
        addPreference(actions);

        addSwitch("spookd_action_button_show_date", Settings.ACTION_BUTTON_SHOW_DATE);
        addSwitch(SettingsStatus.defaultPlaybackSpeed && (SettingsStatus.feedDownloadButton || SettingsStatus.reelDownloadButton),
                "spookd_resume_expanded_videos", Settings.RESUME_EXPANDED_VIDEOS);
    }

    /** A list with the choices given here rather than looked up by key in {@link ListPref}. */
    private ListPref choicePreference(String title, String summary, StringSetting setting, CharSequence[] entries,
                                      CharSequence[] values) {
        return helper.dialogPreference(new ListPref(context) {
            @Override
            protected void onSetInitialValue(boolean restoreValue, Object defaultValue) {
                super.onSetInitialValue(restoreValue, defaultValue);
                setEntries(entries);
                setEntryValues(values);
            }
        }, title, summary, setting);
    }

    /** A cleanup limit whose summary shows the limit in force and that 0 turns it off, also after edits. */
    private Preference galleryLimitPreference(String titleKey, String summaryKey, StringSetting setting,
                                              LongSupplier limit) {
        Preference preference = helper.editTextNumPreference(str(titleKey),
                String.format(str(summaryKey), limit.getAsLong()), setting);
        preference.setOnPreferenceChangeListener((changed, value) -> {
            helper.setValue(changed, value);
            changed.setSummary(String.format(str(summaryKey), limit.getAsLong()));
            return true;
        });
        return preference;
    }

    public void buildActionBarSection() {
        addTitleOnlyMultiSelect("spookd_action_bar_main_feed", Settings.ACTION_BAR_MAIN_FEED);
        addTitleOnlyMultiSelect("spookd_action_bar_user_profile", Settings.ACTION_BAR_USER_PROFILE);
        addTitleOnlyMultiSelect("spookd_action_bar_inbox", Settings.ACTION_BAR_INBOX);

        addPreference(
                helper.multiSelectListPref(
                        str("spookd_action_bar_chat"),
                        str("spookd_action_bar_chat_desc"),
                        Settings.ACTION_BAR_CHAT
                )
        );
    }

    public void filterContentSection() {
        if(!SettingsStatus.filterContentSection()) return;

        section(str("spookd_filter_story"));
        addTitleOnlyMultiSelect("spookd_filter_story_types_to_hide", Settings.FILTER_STORY_BY_TYPE);
        addTitleOnlyMultiSelect("spookd_filter_story_user_types_to_hide", Settings.FILTER_STORY_BY_USER_TYPE);

        addPreference(new StoryItemCountPreference(context, Settings.FILTER_STORY_MIN_STORY_ITEMS,
                str("spookd_filter_story_minimum_item_count"), str("spookd_filter_story_minimum_item_count_desc")));
        addPreference(new StoryItemCountPreference(context, Settings.FILTER_STORY_MAX_STORY_ITEMS,
                str("spookd_filter_story_maximum_item_count"), str("spookd_filter_story_maximum_item_count_desc")));
    }

    public void buildNavigationSection() {
        section(str("spookd_section_tabs"));
        if (SettingsStatus.hideNavigationButtons) {
            addPreference(
                    helper.navigationBarPreference(
                            str("spookd_navigation_tabs_title"),
                            str("spookd_navigation_tabs_summary")
                    )
            );

            addPreference(
                    helper.navigationStartupPreference(
                            str("spookd_navigation_startup_tab"),
                            str("spookd_navigation_startup_tab_summary")
                    )
            );
        }
        if (SettingsStatus.swipeBetweenTabs) {
            addList("spookd_swipe_between_tabs", Settings.SWIPE_BETWEEN_TABS);
        }

        section(str("spookd_floating_tab_bar"));
        if (SettingsStatus.floatingTabBar) {
            String floatingTabBar = str("spookd_floating_tab_bar");
            addPreference(helper.switchPreference(
                    floatingTabBar,
                    str("spookd_floating_tab_bar_desc"),
                    Settings.FLOATING_TAB_BAR
            ));
            addDependentSwitch("spookd_floating_tab_bar_hide_on_scroll", Settings.FLOATING_TAB_BAR_HIDE_ON_SCROLL,
                    floatingTabBar, isOn(Settings.FLOATING_TAB_BAR));
            addDependentSwitch("spookd_floating_tab_bar_glass", Settings.FLOATING_TAB_BAR_GLASS, floatingTabBar,
                    isOn(Settings.FLOATING_TAB_BAR));
            addPreference(
                    helper.availableWhen(
                            helper.buttonPreference(
                                    str("spookd_floating_tab_bar_glass_style"),
                                    str("spookd_floating_tab_bar_glass_style_desc"),
                                    Constants.SPOOKD_FRAGMENT_GLASS_STYLE
                            ),
                            str("spookd_floating_tab_bar_glass"),
                            () -> SharedPref.getBooleanPref(Settings.FLOATING_TAB_BAR)
                                    && SharedPref.getBooleanPref(Settings.FLOATING_TAB_BAR_GLASS)
                    )
            );
        }

        section(str("spookd_section_hold_shortcuts"));
        for (NavigationBarPatch.Tab tab : NavigationBarPatch.Tab.values()) {
            boolean home = tab == NavigationBarPatch.Tab.HOME;
            if (!(home ? SettingsStatus.homeLongPressSettings : SettingsStatus.tabShortcuts)) continue;
            // Saved exists only as the navigation bar's own shortcut.
            if (tab == NavigationBarPatch.Tab.SAVED && !SettingsStatus.hideNavigationButtons) continue;
            addPreference(choicePreference(str("spookd_tab_shortcut_title", str(tab.labelName())),
                    home ? str("spookd_tab_shortcut_home_summary") : "%s", TabShortcuts.setting(tab),
                    TabShortcuts.choices(true), TabShortcuts.choices(false)));
        }
    }

    /** The glass tab bar's look, under a preview that follows the controls while they move. */
    public void buildGlassStyleSection() {
        if (!SettingsStatus.floatingTabBar) return;

        GlassStylePreviewPreference preview = new GlassStylePreviewPreference(context, () -> new GlassStyle(
                glassSliderValue(Settings.FLOATING_TAB_BAR_GLASS_OPACITY),
                glassSliderValue(Settings.FLOATING_TAB_BAR_GLASS_BLUR),
                glassSliderValue(Settings.FLOATING_TAB_BAR_GLASS_RIM),
                SharedPref.getBooleanPref(Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT)
        ));
        addPreference(preview);

        IntFunction<CharSequence> percent = value -> NumberFormat.getPercentInstance().format(value / 100.0);
        SliderPreference opacity = new SliderPreference(context, Settings.FLOATING_TAB_BAR_GLASS_OPACITY,
                GlassStyle.MAX_PERCENT, percent, preview::refresh);
        opacity.setTitle(str("spookd_floating_tab_bar_glass_opacity"));
        addPreference(opacity);

        SliderPreference blur = new SliderPreference(context, Settings.FLOATING_TAB_BAR_GLASS_BLUR,
                GlassStyle.MAX_BLUR_DP,
                value -> value == 0 ? str("spookd_floating_tab_bar_glass_blur_off")
                        : str("spookd_floating_tab_bar_glass_blur_value", value),
                preview::refresh);
        blur.setTitle(str("spookd_floating_tab_bar_glass_blur"));
        blur.setSummary(str("spookd_floating_tab_bar_glass_blur_desc"));
        // RenderEffect blur needs Android 12.
        blur.setEnabled(Build.VERSION.SDK_INT >= 31);
        addPreference(blur);

        SliderPreference rim = new SliderPreference(context, Settings.FLOATING_TAB_BAR_GLASS_RIM,
                GlassStyle.MAX_PERCENT, percent, preview::refresh);
        rim.setTitle(str("spookd_floating_tab_bar_glass_rim"));
        rim.setSummary(str("spookd_floating_tab_bar_glass_rim_desc"));
        addPreference(rim);

        Preference.OnPreferenceChangeListener saveAndPreview = (preference, value) -> {
            if (!helper.setValue(preference, value)) return false;
            preview.refresh();
            return true;
        };
        SwitchPref hideHighlight = helper.switchPreference(
                str("spookd_floating_tab_bar_glass_hide_highlight"),
                str("spookd_floating_tab_bar_glass_hide_highlight_desc"),
                Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT);
        hideHighlight.setOnPreferenceChangeListener(saveAndPreview);
        addPreference(hideHighlight);

        Preference reset = helper.buttonPreference(str("spookd_floating_tab_bar_glass_reset"), "",
                "spookd_floating_tab_bar_glass_reset");
        reset.setOnPreferenceClickListener(row -> {
            opacity.reset();
            blur.reset();
            rim.reset();
            SharedPref.setBooleanPref(hideHighlight.getKey(), Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT.defaultValue);
            hideHighlight.setChecked(Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT.defaultValue);
            preview.refresh();
            return true;
        });
        addPreference(reset);
    }

    private int glassSliderValue(StringSetting setting) {
        return ((SliderPreference) screen.findPreference(setting.key)).value();
    }

    public void aboutSection(TreeMap<String, Boolean> flags) {
        addPreference(infoRow(str("spookd_app_version_title"), Utils.getAppVersionName(),
                Constants.SPOOKD_APP_VERSION_PREFERENCE));
        addPreference(infoRow(str("spookd_patch_version_title"), Utils.getPatchesReleaseVersion(),
                Constants.SPOOKD_PATCH_VERSION_PREFERENCE));

        int applied = 0;
        for (boolean patchApplied : flags.values()) {
            if (patchApplied) applied++;
        }
        addPreference(helper.buttonPreference(
                str("spookd_patches_title"),
                str("spookd_patches_summary", applied, flags.size()),
                Constants.SPOOKD_FRAGMENT_PATCHES
        ));

        addTitleOnlyButton("spookd_export_pref");
        addTitleOnlyButton("spookd_import_pref");
        addTitleOnlyButton("spookd_reset_pref");

        addPreference(clickRow("spookd_storage", StorageScreen::show));

        String[] megabytes = {"100", "250", "500", "1000"};
        CharSequence[] cacheEntries = new CharSequence[megabytes.length + 1];
        CharSequence[] cacheValues = new CharSequence[megabytes.length + 1];
        cacheEntries[0] = str("spookd_auto_clear_cache_off");
        cacheValues[0] = "0";
        for (int i = 0; i < megabytes.length; i++) {
            cacheEntries[i + 1] = String.format(str("spookd_auto_clear_cache_over"), Integer.parseInt(megabytes[i]));
            cacheValues[i + 1] = megabytes[i];
        }
        addPreference(choicePreference(str("spookd_auto_clear_cache"), "%s", Settings.AUTO_CLEAR_CACHE_MB,
                cacheEntries, cacheValues));

        // Device-wide, so it is kept outside the per-account settings the framework would write.
        SwitchPref disableAll = new SwitchPref(context);
        disableAll.setTitle(str("spookd_disable_all_features"));
        disableAll.setSummary(str("spookd_disable_all_features_desc"));
        disableAll.setKey(SafeStartup.DISABLE_ALL_KEY);
        disableAll.setPersistent(false);
        disableAll.setChecked(SafeStartup.disableAllStored());
        disableAll.setOnPreferenceChangeListener((preference, newValue) -> {
            boolean enabled = Boolean.TRUE.equals(newValue);
            boolean previous = disableAll.isChecked();
            SafeStartup.runSave(() -> {
                boolean saved = SafeStartup.setDisableAll(enabled);
                if (saved) SettingsRestart.markChanged(SafeStartup.DISABLE_ALL_KEY, RestartPolicy.REQUIRED, previous, enabled);
                Utils.runOnMainThread(() -> {
                    if (saved) disableAll.setChecked(enabled);
                    else Utils.showToastShort(str("spookd_setting_save_failed"));
                });
            });
            // Rejected for now; the switch flips once the value is on disk.
            return false;
        });
        addPreference(disableAll);

        addSwitch("spookd_open_settings_on_launch", Settings.OPEN_SETTINGS_ON_LAUNCH);
        addSwitch("spookd_settings_lock", Settings.SETTINGS_LOCK);
        addSwitch("spookd_show_new_labels", Settings.SHOW_NEW_LABELS);
        addSwitch("spookd_debug", Settings.SPOOKD_DEBUG);

        addPreference(newIssueRow(true, "spookd_report_bug"));
        addPreference(newIssueRow(false, "spookd_request_feature"));
    }

    /** A title and value row that does nothing when tapped. */
    private Preference infoRow(String title, String value, String key) {
        Preference row = helper.buttonPreference(title, value, key);
        row.setSelectable(false);
        return row;
    }

    /** The Patches screen: every patch by name, under Applied or Not applied. */
    public void patchesSection(TreeMap<String, Boolean> flags) {
        for (boolean applied : new boolean[]{true, false}) {
            section(str(applied ? "spookd_patches_applied" : "spookd_patches_not_applied"));
            for (Map.Entry<String, Boolean> entry : flags.entrySet()) {
                if (entry.getValue() == applied) {
                    addPreference(helper.buttonPreference(entry.getKey(), "", entry.getKey()));
                }
            }
        }
    }

    public void storySection() {
        if (!SettingsStatus.storySection()) return;

        section(str("spookd_category_playback"));
        addSwitch(SettingsStatus.storyMute, "spookd_mute_stories", Settings.MUTE_STORIES);
        addSwitch(SettingsStatus.loopStory, "spookd_loop_story", Settings.LOOP_STORY);
        addSwitch(SettingsStatus.disableStoryFlipping, "spookd_disable_story_flipping",
                Settings.DISABLE_STORY_FLIPPING);
        addTitleOnlySwitch(SettingsStatus.disableStorySwipeUpReply, "spookd_disable_story_swipe_up_reply",
                Settings.DISABLE_STORY_SWIPE_UP_REPLY);

        section(str("spookd_section_tools"));
        if (SettingsStatus.storyAutoSave) {
            addPreference(
                    helper.listPreference(
                            str("spookd_story_auto_save"),
                            "%s",
                            Settings.STORY_AUTO_SAVE
                    )
            );
            addPreference(clickRow("spookd_story_auto_save_users", StoryAutoSave::showList));
        }
        addSwitch(SettingsStatus.searchStoryViewers, "spookd_search_story_viewers", Settings.SEARCH_STORY_VIEWERS);
        addSwitch(SettingsStatus.storyPollVoteCounts, "spookd_story_poll_vote_counts", Settings.STORY_POLL_VOTE_COUNTS);
        addTitleOnlySwitch(SettingsStatus.viewStoryMentions, "spookd_view_story_mentions",
                Settings.VIEW_STORY_MENTIONS);
        addSwitch(SettingsStatus.copyStoryLink, "spookd_copy_story_link", Settings.COPY_STORY_LINK);
        addSwitch(SettingsStatus.storyStickerVideos, "spookd_story_sticker_videos", Settings.STORY_STICKER_VIDEOS);

        section(str("spookd_category_appearance"));
        if (SettingsStatus.customiseStoryTimestamp) {
            addList("spookd_customise_story_timestamp", Settings.CUSTOMISE_STORY_TIMESTAMP);
        }
        if (SettingsStatus.customiseStoryRingSize) {
            addPreference(
                    new StoryRingSizePreference(context,
                            str("spookd_customise_story_ring_size"),
                            str("spookd_customise_story_ring_size_desc")
                    )
            );
        }
        addSwitch(SettingsStatus.hideStoryMidcards, "spookd_hide_story_midcards", Settings.HIDE_STORY_MIDCARDS);

        filterContentSection();
    }

    public void buildSettingsPage() {
        section(str("spookd_home_privacy"));
        addSwitch(SettingsStatus.limitTracking, "spookd_limit_tracking", Settings.LIMIT_TRACKING);
        addSwitch(SettingsStatus.stripUploadMetadata, "spookd_strip_upload_metadata", Settings.STRIP_UPLOAD_METADATA);
        addCategoryRow(SettingsStatus.ghostSection(), "spookd_category_ghost", Constants.SPOOKD_FRAGMENT_GHOST);
        addCategoryRow(SettingsStatus.dmSection(), "spookd_category_dm", Constants.SPOOKD_FRAGMENT_DM);
        addCategoryRow(SettingsStatus.instantsSection(), "spookd_instants_title", Constants.SPOOKD_FRAGMENT_INSTANTS);

        section(str("spookd_home_feed"));
        addCategoryRow(SettingsStatus.adsSection(), "spookd_category_ads", Constants.SPOOKD_FRAGMENT_ADS);
        addCategoryRow(SettingsStatus.distractionFreeSection(), "spookd_category_distraction_free",
                Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE);
        addCategoryRow(SettingsStatus.exploreSection(), "spookd_category_explore", Constants.SPOOKD_FRAGMENT_EXPLORE);
        addCategoryRow(SettingsStatus.disableReelsScrolling, "spookd_category_limits", Constants.SPOOKD_FRAGMENT_LIMITS);
        addCategoryRow(SettingsStatus.storySection(), "spookd_category_story", Constants.SPOOKD_FRAGMENT_STORY);
        addCategoryRow(SettingsStatus.postsAndLinksSection(), "spookd_category_posts_links", Constants.SPOOKD_FRAGMENT_LINKS);
        addCategoryRow(SettingsStatus.profileSection(), "spookd_category_profile", Constants.SPOOKD_FRAGMENT_PROFILE);

        section(str("spookd_home_media"));
        addCategoryRow(SettingsStatus.downloadSection(), "spookd_category_downloads", Constants.SPOOKD_FRAGMENT_DOWNLOAD_MEDIA);
        addCategoryRow(SettingsStatus.playbackSection(), "spookd_category_playback", Constants.SPOOKD_FRAGMENT_PLAYBACK);

        section(str("spookd_home_interface"));
        // Always shown: the action bar rows are on it.
        addCategoryRow(true, "spookd_category_appearance", Constants.SPOOKD_FRAGMENT_MISC);
        addCategoryRow(SettingsStatus.hideNavigationButtons || SettingsStatus.floatingTabBar
                        || SettingsStatus.swipeBetweenTabs || SettingsStatus.homeLongPressSettings,
                "spookd_category_navigation_tabs", Constants.SPOOKD_FRAGMENT_NAV_BTNS);

        section(str("spookd_home_advanced"));
        addCategoryRow(SettingsStatus.developerOptionsSection(), "spookd_category_dev_options",
                Constants.SPOOKD_FRAGMENT_DEV_OPTIONS);
        addCategoryRow(true, "spookd_category_about", Constants.SPOOKD_FRAGMENT_ABOUT);
    }

    private void addCategoryRow(boolean shown, String titleKey, String fragmentName) {
        if (shown) addPreference(helper.categoryPreference(str(titleKey), "", fragmentName));
    }

    /** A row that opens the project's new-issue form in the browser; the link sends the details to GitHub, but no issue is created until the user submits it. */
    private Preference newIssueRow(boolean bug, String key) {
        Preference row = describedButton(key);
        row.setOnPreferenceClickListener(preference -> {
            Uri uri = newIssueUri(bug, Build.MANUFACTURER + " " + Build.MODEL,
                    Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")",
                    Utils.getAppVersionName(), Utils.getPatchesReleaseVersion());
            try {
                preference.getContext().startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (ActivityNotFoundException e) {
                Utils.showToastShort(str("spookd_no_browser"));
            }
            return true;
        });
        return row;
    }

    /** The new-issue form of the project's bug or feature template, prefilled with the device and versions. */
    static Uri newIssueUri(boolean bug, String device, String android, String instagram, String patches) {
        String about = "Device: " + device + "\nAndroid: " + android
                + "\nInstagram: " + instagram + "\nPatches: " + patches;
        Uri.Builder uri = Uri.parse("https://github.com/hawkff/spookd/issues/new").buildUpon();
        // Blank issues are off in the project, so the text goes into the template's fields by their ids.
        if (bug) {
            return uri.appendQueryParameter("template", "bug_instagram.yml")
                    .appendQueryParameter("problem", "Expected:\nActual:\nSteps:\n\n" + about)
                    .appendQueryParameter("app-version", instagram)
                    .appendQueryParameter("patches-version", patches)
                    .build();
        }
        return uri.appendQueryParameter("template", "feature_instagram.yml")
                .appendQueryParameter("feature", "\n\n" + about)
                .build();
    }
}
