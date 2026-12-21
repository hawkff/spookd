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
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;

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
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.patches.focusLock.FocusLock;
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
        SettingsStatus.enableDeveloperOptions = installed;
    }

    private PreferenceScreen open(String key) {
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        new ScreenBuilder(host, screen, new PreferenceHelper(host)).buildFragment(key);
        return screen;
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

        Pref.setFocusLockUntil("0");
        reset.getOnPreferenceClickListener().onPreferenceClick(reset);
        AlertDialog confirmation = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(confirmation.isShowing());
        confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(confirmation.isShowing());
        assertTrue(Pref.focusLockSelected(Settings.DISABLE_EXPLORE.key));
    }
}
