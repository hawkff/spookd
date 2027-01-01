/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference;

import static app.morphe.extension.instagram.utils.IgStr.str;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.os.Looper;
import android.preference.MultiSelectListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Set;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.patches.focusLock.FocusLock;
import app.morphe.extension.instagram.patches.story.StoryButton;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsSearchIndex;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class SettingsScreenTest {
    public static class Host extends PreferenceActivity {}

    private Host host;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        host.getPreferenceManager().setSharedPreferencesName(Constants.SPOOKD_SETTINGS);
    }

    @After
    public void tearDown() {
        setOptionalPatches(false);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        // Robolectric replaces the store between tests. Register the lock listener on the new one.
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(FocusLock.class, "LOCKED_UNTIL"), "listening", false);
        Pref.invalidateCaches();
    }

    private static void setOptionalPatches(boolean installed) {
        SettingsStatus.disableAds = installed;
        SettingsStatus.storyFilters = installed;
        SettingsStatus.disableExplore = installed;
        SettingsStatus.disableTypingStatus = installed;
        SettingsStatus.hiddenChats = installed;
        SettingsStatus.followBackIndicator = installed;
        SettingsStatus.moreOptionsOnPost = installed;
        SettingsStatus.hideReelsCommentBar = installed;
        SettingsStatus.loopStory = installed;
        SettingsStatus.instantsDownload = installed;
        SettingsStatus.openLinksExternally = installed;
        SettingsStatus.downloadVoiceMessage = installed;
        SettingsStatus.customFont = installed;
        SettingsStatus.hideNavigationButtons = installed;
        SettingsStatus.hideFollowButton = installed;
        SettingsStatus.disableFeedAutoRefresh = installed;
        SettingsStatus.openReelsOnFollowing = installed;
        SettingsStatus.enableDeveloperOptions = installed;
    }

    private PreferenceScreen open(String key) {
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        new ScreenBuilder(host, screen, new PreferenceHelper(host)).buildFragment(key);
        return screen;
    }

    private MultiSelectListPreference openFollowButtonPicker() {
        PreferenceScreen screen = open(Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE);
        return (MultiSelectListPreference) screen.findPreference(Settings.HIDE_FOLLOW_BUTTON_SURFACES.key);
    }

    // spookd caches the location choices; its listener belongs to an earlier test's store.
    private static void write(Runnable change) {
        change.run();
        Pref.invalidateCaches();
    }

    @Test
    public void followButtonLocationsPreserveSeparateLegacyChoicesUntilSaved() {
        SettingsStatus.hideFollowButton = true;
        Pref.invalidateCaches();
        assertTrue(Pref.showFeedFollowButton(true));
        assertTrue(Pref.showReelsFollowButton(true));
        assertEquals(2, Pref.storyFollowButtonState(2));

        write(() -> SharedPref.setBooleanPref("hide_story_follow_button", true));
        assertEquals(0, Pref.storyFollowButtonState(2));
        assertTrue(Pref.showReelsFollowButton(true));

        write(() -> SharedPref.setBooleanPref("hide_reels_follow_button", true));
        assertFalse(Pref.showReelsFollowButton(true));
        assertTrue(Pref.showFeedFollowButton(true));

        MultiSelectListPreference picker = openFollowButtonPicker();
        assertEquals(Set.of("stories", "reels"), picker.getValues());

        write(() -> assertTrue(picker.getOnPreferenceChangeListener().onPreferenceChange(picker, Set.of())));
        assertTrue(openFollowButtonPicker().getValues().isEmpty());
        assertTrue(Pref.showReelsFollowButton(true));
        assertEquals(2, Pref.storyFollowButtonState(2));

        assertFalse(Pref.showReelsFollowButton(false));
        assertFalse(Pref.showFeedFollowButton(false));
        assertEquals(0, Pref.storyFollowButtonState(0));
    }

    @Test
    public void followButtonHasOnePickerAndOnlyHidesSelectedLocations() {
        SettingsStatus.hideFollowButton = true;
        Pref.invalidateCaches();
        MultiSelectListPreference picker = openFollowButtonPicker();
        assertEquals(str("spookd_hide_follow_button"), picker.getTitle());
        assertNull(open(Constants.SPOOKD_FRAGMENT_STORY).findPreference("hide_story_follow_button"));

        write(() -> assertTrue(picker.getOnPreferenceChangeListener()
                .onPreferenceChange(picker, Set.of("posts", "stories"))));
        assertFalse(Pref.showFeedFollowButton(true));
        assertTrue(Pref.showReelsFollowButton(true));
        assertEquals(0, Pref.storyFollowButtonState(1));

        SettingsStatus.hideFollowButton = false;
        assertNull(openFollowButtonPicker());
        assertTrue(Pref.showFeedFollowButton(true));
        assertEquals(1, Pref.storyFollowButtonState(1));
    }

    @Test
    public void feedAutoRefreshSwitchWorksOnlyWhenPatched() {
        String key = Settings.DISABLE_FEED_AUTO_REFRESH.key;
        String title = str("spookd_disable_feed_auto_refresh");
        SettingsStatus.disableFeedAutoRefresh = true;
        SwitchPreference toggle = (SwitchPreference) open(Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE).findPreference(key);
        assertNotNull(toggle);
        assertEquals(title, toggle.getTitle());
        assertFalse(toggle.isChecked());
        assertFalse(Pref.disableFeedAutoRefresh());
        assertTrue(SettingsSearchIndex.create(open(Constants.SPOOKD_FRAGMENT_SETTINGS), this::open)
                .search(title).stream().anyMatch(result -> key.equals(result.preferenceKey)));

        SharedPref.setBooleanPref(key, true);
        assertTrue(Pref.disableFeedAutoRefresh());
        SettingsStatus.disableFeedAutoRefresh = false;
        assertFalse(Pref.disableFeedAutoRefresh());
        assertNull(open(Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE).findPreference(key));
    }

    @Test
    public void storyMenuFollowsTheMoreOptionsSwitchWithoutDownloadOrMentionPatches() {
        String label = str("spookd_more_options");
        assertFalse(StoryButton.addButtons(new ArrayList<>()).contains(label));

        SettingsStatus.moreOptionsOnPost = true;
        PreferenceScreen posts = open(Constants.SPOOKD_FRAGMENT_LINKS);
        Preference toggle = posts.findPreference(Settings.ENABLE_MORE_OPTIONS_ON_POST.key);
        assertNotNull(toggle);
        assertTrue(StoryButton.addButtons(new ArrayList<>()).contains(label));

        // The row sits under a section header.
        int position = 0;
        while (posts.getRootAdapter().getItem(position) != toggle) position++;
        posts.onItemClick(null, null, position, 0);
        assertFalse(StoryButton.addButtons(new ArrayList<>()).contains(label));
        posts.onItemClick(null, null, position, 0);
        assertTrue(StoryButton.addButtons(new ArrayList<>()).contains(label));
    }

    @Test
    public void openReelsOnFollowingIsAPlaybackSettingThatRequiresItsPatch() {
        String key = Settings.OPEN_REELS_ON_FOLLOWING.key;
        SettingsStatus.openReelsOnFollowing = true;
        assertTrue(SettingsStatus.playbackSection());
        SwitchPreference toggle = (SwitchPreference) open(Constants.SPOOKD_FRAGMENT_PLAYBACK).findPreference(key);
        assertNotNull(toggle);
        assertEquals(str("spookd_open_reels_on_following"), toggle.getTitle());
        assertFalse(Pref.openReelsOnFollowing());

        SharedPref.setBooleanPref(key, true);
        assertTrue(Pref.openReelsOnFollowing());
        SettingsStatus.openReelsOnFollowing = false;
        assertFalse(Pref.openReelsOnFollowing());
        assertNull(open(Constants.SPOOKD_FRAGMENT_PLAYBACK).findPreference(key));
    }

    @Test
    public void fontSearchOpensTheChildScreenWithTheAppearanceIcon() {
        SettingsStatus.customFont = true;
        SettingsSearchIndex index = SettingsSearchIndex.create(open(Constants.SPOOKD_FRAGMENT_SETTINGS), this::open);
        SettingsSearchIndex.Result result = index.search(str("spookd_pref_add_font")).stream()
                .filter(item -> "spookd_pref_add_font".equals(item.preferenceKey))
                .findFirst().orElseThrow();
        assertEquals(Constants.SPOOKD_FRAGMENT_FONT, result.fragmentName);
        assertEquals(str("spookd_category_font"), result.parentTitle);
        assertEquals("instagram_palette_outline_24", result.categoryIconResourceName);
        assertNotNull(open(result.fragmentName).findPreference(result.preferenceKey));
    }

    @Test
    public void resetRequiresConfirmationAndIsBlockedWhileFocusLockIsActive() {
        SettingsStatus.disableExplore = true;
        SharedPref.setBooleanPref(FocusLock.SELECTION_PREFIX + Settings.DISABLE_EXPLORE.key, true);
        assertTrue(FocusLock.lock());
        Preference reset = open(Constants.SPOOKD_FRAGMENT_ABOUT).findPreference("spookd_reset_pref");
        reset.getOnPreferenceClickListener().onPreferenceClick(reset);
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        assertTrue(FocusLock.isActive());

        assertTrue(Pref.setFocusLockUntil("0"));
        assertFalse(FocusLock.isActive());
        reset.getOnPreferenceClickListener().onPreferenceClick(reset);
        AlertDialog confirmation = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(confirmation);
        assertTrue(confirmation.isShowing());
        confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(confirmation.isShowing());
        assertTrue(Pref.focusLockSelected(Settings.DISABLE_EXPLORE.key));
    }
}
