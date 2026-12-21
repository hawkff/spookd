/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.theme;

import static android.content.res.Configuration.UI_MODE_NIGHT_NO;
import static android.content.res.Configuration.UI_MODE_NIGHT_YES;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.ScreenBuilder;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class AppearanceSettingsTest {
    public static class Host extends PreferenceActivity {}

    private PreferenceActivity host;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        host.getPreferenceManager().setSharedPreferencesName(Constants.SPOOKD_SETTINGS);
        clearAppearancePatches();
    }

    @After
    public void clearAppearancePatches() {
        SettingsStatus.changeAppIcon = false;
        SettingsStatus.changeLikeAnimation = false;
        SettingsStatus.customFont = false;
        SettingsStatus.customEmojiFont = false;
    }

    private PreferenceScreen open(String fragment) {
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        new ScreenBuilder(host, screen, new PreferenceHelper(host)).buildFragment(fragment);
        return screen;
    }

    private ComponentName registerInitialLauncher() {
        ComponentName launcher = new ComponentName(host, "app.morphe.extension.instagram.launcher.original");
        shadowOf(host.getPackageManager()).addActivityIfNotPresent(launcher);
        return launcher;
    }

    // The Appearance category always shows: its action bar rows do not depend on a patch.
    @Test
    public void showsOnlyInstalledAppearanceOptions() {
        registerInitialLauncher();
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));

        SettingsStatus.changeAppIcon = true;
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));
        PreferenceScreen appearance = open(Constants.SPOOKD_FRAGMENT_MISC);
        assertNotNull(appearance.findPreference("spookd_app_icon"));
        assertNull(appearance.findPreference(Settings.CHANGE_LIKE_ANIMATION.key));
        assertNull(appearance.findPreference(Constants.SPOOKD_FRAGMENT_FONT));

        SettingsStatus.changeAppIcon = false;
        SettingsStatus.changeLikeAnimation = true;
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));
        appearance = open(Constants.SPOOKD_FRAGMENT_MISC);
        assertNull(appearance.findPreference("spookd_app_icon"));
        assertNotNull(appearance.findPreference(Settings.CHANGE_LIKE_ANIMATION.key));
        assertNull(appearance.findPreference(Constants.SPOOKD_FRAGMENT_FONT));
    }

    @Test
    public void hidesUnavailableIconPicker() {
        SettingsStatus.changeAppIcon = true;
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));
        assertNull(open(Constants.SPOOKD_FRAGMENT_MISC).findPreference("spookd_app_icon"));

        SettingsStatus.changeLikeAnimation = true;
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));
        PreferenceScreen appearance = open(Constants.SPOOKD_FRAGMENT_MISC);
        assertNull(appearance.findPreference("spookd_app_icon"));
        assertNotNull(appearance.findPreference(Settings.CHANGE_LIKE_ANIMATION.key));
    }

    @Test
    public void showsPickerWithDisabledInitialLauncher() {
        SettingsStatus.changeAppIcon = true;
        host.getPackageManager().setComponentEnabledSetting(registerInitialLauncher(),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_MISC).findPreference("spookd_app_icon"));
    }

    @Test
    public void fontChoicesMatchInstalledPatches() {
        checkFontChoices(true, false);
        checkFontChoices(false, true);
        checkFontChoices(true, true);
    }

    // spookd groups the rows of a screen under section headers.
    private static int countKey(PreferenceGroup group, String key) {
        int count = 0;
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            if (key.equals(preference.getKey())) count++;
            if (preference instanceof PreferenceGroup) count += countKey((PreferenceGroup) preference, key);
        }
        return count;
    }

    private void checkFontChoices(boolean font, boolean emoji) {
        SettingsStatus.customFont = font;
        SettingsStatus.customEmojiFont = emoji;
        assertNotNull(open(Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(Constants.SPOOKD_FRAGMENT_MISC));
        PreferenceScreen appearance = open(Constants.SPOOKD_FRAGMENT_MISC);
        assertEquals(1, countKey(appearance, Constants.SPOOKD_FRAGMENT_FONT));

        PreferenceScreen fonts = open(Constants.SPOOKD_FRAGMENT_FONT);
        assertEquals(font, fonts.findPreference(Settings.USE_SYSTEM_FONT.key) != null);
        assertEquals(font, fonts.findPreference("spookd_pref_add_font") != null);
        assertEquals(font, fonts.findPreference("spookd_pref_delete_font") != null);
        assertEquals(emoji, fonts.findPreference("spookd_pref_add_emoji") != null);
        assertEquals(emoji, fonts.findPreference("spookd_pref_delete_emoji") != null);
    }

    @Test
    public void instagramModeTakesPrecedence() {
        assertFalse(MaterialYouState.resolveInstagramDark(true, 1, false, UI_MODE_NIGHT_YES));
        assertTrue(MaterialYouState.resolveInstagramDark(false, 2, false, UI_MODE_NIGHT_NO));
        assertFalse(MaterialYouState.resolveInstagramDark(true, -1, true, UI_MODE_NIGHT_NO));
        assertTrue(MaterialYouState.resolveInstagramDark(false, -1, true, UI_MODE_NIGHT_YES));

        Boolean observed = MaterialYouState.updateObservedInstagramDark(null, false, true);
        assertEquals(Boolean.TRUE, MaterialYouState.updateObservedInstagramDark(observed, true, false));
    }

    @Test
    public void systemSplashKeepsTheSameStyleAcrossNightChanges() {
        for (boolean dark : new boolean[] {false, true}) {
            assertEquals("System", MaterialYouTheme.splashModeKey(ThemeMode.BASE, true, dark, false));
            assertEquals("SystemAmoled", MaterialYouTheme.splashModeKey(ThemeMode.AMOLED, true, dark, false));
            assertEquals("SystemMaterialYou",
                    MaterialYouTheme.splashModeKey(ThemeMode.MATERIAL_YOU, true, dark, false));
            assertEquals("SystemMaterialYouWhite",
                    MaterialYouTheme.splashModeKey(ThemeMode.MATERIAL_YOU, true, dark, true));
            assertEquals("SystemMaterialYouAmoled",
                    MaterialYouTheme.splashModeKey(ThemeMode.AMOLED_MATERIAL_YOU, true, dark, false));
            assertEquals("SystemMaterialYouWhiteAmoled",
                    MaterialYouTheme.splashModeKey(ThemeMode.AMOLED_MATERIAL_YOU, true, dark, true));
        }
    }

    @Test
    public void fixedSplashUsesInstagramColorsAndSuspendsAmoledInLightMode() {
        assertEquals("Light", MaterialYouTheme.splashModeKey(ThemeMode.AMOLED, false, false, false));
        assertEquals("Dark", MaterialYouTheme.splashModeKey(ThemeMode.BASE, false, true, false));
        assertEquals("MaterialYouLight",
                MaterialYouTheme.splashModeKey(ThemeMode.AMOLED_MATERIAL_YOU, false, false, false));
        assertEquals("Light", MaterialYouTheme.splashModeKey(ThemeMode.MATERIAL_YOU, false, false, true));
        assertEquals("MaterialYouDark", MaterialYouTheme.splashModeKey(ThemeMode.MATERIAL_YOU, false, true, true));
        assertEquals("Amoled", MaterialYouTheme.splashModeKey(ThemeMode.AMOLED_MATERIAL_YOU, false, true, true));
    }

    @Test
    public void lightModeSuspendsOnlyAmoled() {
        ThemeMode saved = MaterialYouState.resolveMode(true, true);
        assertEquals(ThemeMode.MATERIAL_YOU, MaterialYouState.modeForEffectiveTheme(saved, false));
        assertEquals(ThemeMode.AMOLED_MATERIAL_YOU, MaterialYouState.modeForEffectiveTheme(saved, true));
        assertEquals(ThemeMode.AMOLED,
                MaterialYouState.availableRequestedModeOrFallback(saved, true, true, true, false));
    }
}
