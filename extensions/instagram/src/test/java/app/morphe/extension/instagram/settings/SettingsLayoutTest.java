package app.morphe.extension.instagram.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.patches.devFlags.FlagsSharedPref;
import app.morphe.extension.instagram.patches.devFlags.RecommendedFlags;
import app.morphe.extension.instagram.patches.longvideo.LongVideo;
import app.morphe.extension.instagram.patches.navigation.RefreshControl;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.ScreenBuilder;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SwitchPref;
import app.morphe.extension.instagram.utils.IgStr;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class SettingsLayoutTest {
    private final Map<Field, Boolean> savedStatus = new HashMap<>();
    private TreeMap<String, Boolean> savedFlags;

    public static class Host extends PreferenceActivity {}
    private enum Tab { CLIPS, SEARCH, FEED }

    @Before
    public void turnOffAllPatches() throws IllegalAccessException {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (field.getType() == boolean.class && Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers)) {
                savedStatus.put(field, field.getBoolean(null));
                field.setBoolean(null, false);
            }
        }
        savedFlags = SettingsStatus.FLAGS;
        SettingsStatus.FLAGS = new TreeMap<>();
    }

    @After
    public void restorePatches() throws IllegalAccessException {
        for (Map.Entry<Field, Boolean> entry : savedStatus.entrySet()) {
            entry.getKey().setBoolean(null, entry.getValue());
        }
        SettingsStatus.FLAGS = savedFlags;
    }

    private static Host createHost() {
        Host host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        // Robolectric replaces the Application between tests. Drop the stores cached by the previous one.
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(FlagsSharedPref.class, "INSTANCE"), "sp", null);
        host.getPreferenceManager().setSharedPreferencesName(Constants.SPOOKD_SETTINGS);
        return host;
    }

    private static PreferenceScreen open(Host host, String fragmentName) {
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        new ScreenBuilder(host, screen, new PreferenceHelper(host)).buildFragment(fragmentName);
        return screen;
    }

    private static SettingsSearchIndex index(Host host) {
        return SettingsSearchIndex.create(open(host, Constants.SPOOKD_FRAGMENT_SETTINGS), name -> open(host, name));
    }

    private static void assertFoundOn(SettingsSearchIndex index, String title, String key, String fragmentName) {
        for (SettingsSearchIndex.Result result : index.search(title)) {
            if (key.equals(result.preferenceKey)) {
                assertEquals(key, fragmentName, result.fragmentName);
                return;
            }
        }
        throw new AssertionError("Search did not find " + key);
    }

    private static void assertNoEmptySections(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            if (preference instanceof PreferenceCategory) {
                assertTrue(preference.getTitle() + " is empty", ((PreferenceCategory) preference).getPreferenceCount() > 0);
            }
            if (preference instanceof PreferenceGroup) {
                assertNoEmptySections((PreferenceGroup) preference);
            }
        }
    }

    @Test
    public void trackingSwitchIsSearchableAndOnOnlyWhenPatched() {
        Host host = createHost();
        String key = Settings.LIMIT_TRACKING.key;
        String home = Constants.SPOOKD_FRAGMENT_SETTINGS;
        assertNull(open(host, home).findPreference(key));

        SettingsStatus.limitTracking = true;
        SwitchPref toggle = (SwitchPref) open(host, home).findPreference(key);
        assertTrue(toggle.isChecked());
        assertEquals(RestartPolicy.REQUIRED, SettingRegistry.restartPolicyFor(key));
        assertFoundOn(index(host), toggle.getTitle().toString(), key, home);
    }

    @Test
    public void browserAndUploadProtectionAreIndependentOfOtherPrivacyPatches() {
        Host host = createHost();
        String home = Constants.SPOOKD_FRAGMENT_SETTINGS;
        String links = Constants.SPOOKD_FRAGMENT_LINKS;
        assertNull(open(host, home).findPreference(Settings.STRIP_UPLOAD_METADATA.key));
        assertNull(open(host, links).findPreference(Settings.BROWSER_FILTER.key));
        assertNull(open(host, links).findPreference(Settings.BROWSER_AUTO_UPDATE.key));
        assertNull(open(host, links).findPreference(Settings.BROWSER_WIFI_ONLY.key));

        SettingsStatus.browserFilter = true;
        SettingsStatus.stripUploadMetadata = true;
        SettingsSearchIndex index = index(host);
        SwitchPref uploads = (SwitchPref) open(host, home).findPreference(Settings.STRIP_UPLOAD_METADATA.key);
        assertTrue(uploads.isChecked());
        assertFoundOn(index, uploads.getTitle().toString(), uploads.getKey(), home);
        PreferenceScreen browser = open(host, links);
        SwitchPref filter = (SwitchPref) browser.findPreference(Settings.BROWSER_FILTER.key);
        assertTrue(filter.isChecked());
        assertFoundOn(index, filter.getTitle().toString(), filter.getKey(), links);
        SwitchPref auto = (SwitchPref) browser.findPreference(Settings.BROWSER_AUTO_UPDATE.key);
        SwitchPref wifi = (SwitchPref) browser.findPreference(Settings.BROWSER_WIFI_ONLY.key);
        assertTrue(auto.isChecked());
        assertTrue(wifi.isChecked());
        assertFoundOn(index, auto.getTitle().toString(), auto.getKey(), links);
        assertFoundOn(index, wifi.getTitle().toString(), wifi.getKey(), links);
        Preference lists = browser.findPreference("spookd_browser_lists");
        assertFoundOn(index, lists.getTitle().toString(), lists.getKey(), links);
    }

    @Test
    public void exploreKeepsExistingChoicesAndSearchIndexesEachSwitchOnce() {
        Host host = createHost();
        String home = Constants.SPOOKD_FRAGMENT_SETTINGS;
        String explore = Constants.SPOOKD_FRAGMENT_EXPLORE;
        assertNull(open(host, home).findPreference(explore));

        SettingsStatus.squareExploreGrid = true;
        SharedPref.setBooleanPref(Settings.SQUARE_EXPLORE_GRID.key, true);
        String key = Settings.SQUARE_EXPLORE_GRID.key;
        assertNotNull(open(host, home).findPreference(explore));
        assertNull(open(host, explore).findPreference(Settings.EXPLORE_TAB_TAP_ACTION.key));
        for (String page : new String[]{explore, Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE}) {
            assertTrue(((SwitchPref) open(host, page).findPreference(key)).isChecked());
        }

        SettingsStatus.exploreTab = true;
        SettingsStatus.exploreFeed = true;
        SettingsStatus.hideSearchSuggestions = true;
        SettingsSearchIndex index = SettingsSearchIndex.create(open(host, home), name -> {
            PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
            new ScreenBuilder(host, screen, new PreferenceHelper(host))
                    .buildFragmentForSearch(name, RecommendedFlags.getSnapshot(false));
            return screen;
        });
        PreferenceScreen page = open(host, explore);
        String title = page.findPreference(key).getTitle().toString();
        assertEquals(1, index.search(title).stream().filter(r -> key.equals(r.preferenceKey)).count());
        for (String setting : new String[]{key, Settings.EXPLORE_TAB_TAP_ACTION.key, Settings.EXPLORE_FEED_MODE.key,
                Settings.EXPLORE_CONFIRM_REFRESH.key, Settings.HIDE_SEARCH_SUGGESTIONS.key}) {
            assertFoundOn(index, page.findPreference(setting).getTitle().toString(), setting, explore);
        }
        assertFalse(((SwitchPref) page.findPreference(Settings.EXPLORE_CAROUSEL_BADGE.key)).isSwitchInteractionEnabled());
        assertFalse(((SwitchPref) page.findPreference(Settings.EXPLORE_TAP_SEARCH_KEYBOARD.key)).isSwitchInteractionEnabled());
    }

    @Test
    public void reelsLimitsKeepExistingTapBehaviorUntilEnabled() {
        Host host = createHost();
        String limits = Constants.SPOOKD_FRAGMENT_LIMITS;
        assertNull(open(host, Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(limits));
        SettingsStatus.disableReelsScrolling = true;
        SharedPref.setBooleanPref(Settings.DISABLE_REELS_SCROLLING.key, true);
        assertTrue(Pref.disableReelsScrolling());
        assertFalse(Pref.strictReelsLimit());
        assertFalse(RefreshControl.blockReelsRetap(Tab.CLIPS));
        assertFalse(Pref.reelsAutoScrollOff());
        assertNotNull(open(host, Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE)
                .findPreference(Settings.DISABLE_REELS_SCROLLING.key));
        PreferenceHelper helper = new PreferenceHelper(host);
        PreferenceScreen page = host.getPreferenceManager().createPreferenceScreen(host);
        new ScreenBuilder(host, page, helper).buildFragment(limits);
        SwitchPref strict = (SwitchPref) page.findPreference(Settings.STRICT_REELS_LIMIT.key);
        assertTrue(strict.isSwitchInteractionEnabled());
        assertNotNull(page.findPreference("spookd_reels_lock"));
        assertNull(page.findPreference("spookd_limits_hide_tab"));
        SettingsStatus.hideNavigationButtons = true;
        assertNotNull(open(host, limits).findPreference("spookd_limits_hide_tab"));
        SharedPref.setBooleanPref(Settings.STRICT_REELS_LIMIT.key, true);
        assertTrue(Pref.strictReelsLimit());
        assertTrue(RefreshControl.blockReelsRetap(Tab.CLIPS));
        assertFalse(RefreshControl.blockReelsRetap(Tab.SEARCH));
        assertFalse(RefreshControl.blockReelsRetap(Tab.FEED));
        assertFalse(RefreshControl.blockReelsRetap("CLIPS"));
        assertFalse(RefreshControl.blockReelsRetap(null));
        assertTrue(Pref.reelsAutoScrollOff());
        SharedPref.setBooleanPref(Settings.DISABLE_REELS_SCROLLING.key, false);
        helper.updateDependencies(page);
        assertFalse(strict.isSwitchInteractionEnabled());
        assertFalse(Pref.strictReelsLimit());
        SettingsStatus.disableReelsScrolling = false;
        SharedPref.setBooleanPref(Settings.DISABLE_REELS_SCROLLING.key, true);
        assertFalse(Pref.reelsAutoScrollOff());
    }

    @Test
    public void chatPreviewAndMusicNotesDoNotRequireOtherMessagePatches() {
        Host host = createHost();
        String dm = Constants.SPOOKD_FRAGMENT_DM;
        SettingsStatus.chatPreview = true;
        assertNotNull(open(host, Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(dm));
        PreferenceScreen page = open(host, dm);
        assertFalse(((SwitchPref) page.findPreference(Settings.CHAT_PREVIEW.key)).isChecked());
        assertFalse(page.findPreference(Settings.CHAT_PREVIEW_SIZE.key).isEnabled());
        assertNull(page.findPreference(Settings.NOTES_PAUSE_OTHER_AUDIO.key));
        SettingsStatus.chatPreview = false;
        SettingsStatus.notesPauseOtherAudio = true;
        assertNotNull(open(host, Constants.SPOOKD_FRAGMENT_SETTINGS).findPreference(dm));
        page = open(host, dm);
        assertNull(page.findPreference(Settings.CHAT_PREVIEW.key));
        assertFalse(((SwitchPref) page.findPreference(Settings.NOTES_PAUSE_OTHER_AUDIO.key)).isChecked());
    }

    @Test
    public void longVideoControlsAreIndependentAndOffByDefault() {
        Host host = createHost();
        String key = Settings.LONG_VIDEO_CONTROLS.key;
        String playback = Constants.SPOOKD_FRAGMENT_PLAYBACK;
        assertNull(open(host, playback).findPreference(key));
        assertNull(open(host, playback).findPreference("spookd_long_video_menu"));
        SettingsStatus.longVideoControls = true;
        SwitchPref toggle = (SwitchPref) open(host, playback).findPreference(key);
        assertFalse(toggle.isChecked());
        assertFoundOn(index(host), toggle.getTitle().toString(), key, playback);
        Preference editor = open(host, playback).findPreference("spookd_long_video_menu");
        assertTrue(editor.isEnabled());
        assertFoundOn(index(host), editor.getTitle().toString(), editor.getKey(), playback);
        SharedPref.setBooleanPref(key, true);
        assertTrue(LongVideo.enabled());
        SettingsStatus.longVideoControls = false;
        assertFalse(LongVideo.enabled());
    }

    @Test
    public void movedRowsAreFoundOnTheirNewScreens() {
        SettingsStatus.reelsPlayerOptions = true;
        SettingsStatus.keepOtherAudio = true;
        SettingsStatus.exactProfileCounts = true;
        SettingsStatus.squareProfileGrid = true;
        SettingsStatus.moreOptionsOnPost = true;
        SettingsStatus.openLinksExternally = true;
        SettingsStatus.confirmFollow = true;
        SettingsStatus.refreshControls = true;
        SettingsStatus.storyFilters = true;
        Host host = createHost();
        SettingsSearchIndex index = index(host);

        Map<String, String> moves = new LinkedHashMap<>();
        moves.put(Settings.REELS_START_MUTED.key, Constants.SPOOKD_FRAGMENT_PLAYBACK);
        moves.put(Settings.KEEP_OTHER_AUDIO.key, Constants.SPOOKD_FRAGMENT_PLAYBACK);
        moves.put(Settings.EXACT_PROFILE_COUNTS.key, Constants.SPOOKD_FRAGMENT_PROFILE);
        moves.put(Settings.SQUARE_PROFILE_GRID.key, Constants.SPOOKD_FRAGMENT_PROFILE);
        moves.put(Settings.ENABLE_MORE_OPTIONS_ON_POST.key, Constants.SPOOKD_FRAGMENT_LINKS);
        moves.put(Settings.OPEN_LINKS_EXTERNALLY.key, Constants.SPOOKD_FRAGMENT_LINKS);
        moves.put(Settings.CONFIRM_FOLLOW.key, Constants.SPOOKD_FRAGMENT_LINKS);
        moves.put(Settings.DISABLE_HOME_TAB_REFRESH.key, Constants.SPOOKD_FRAGMENT_LINKS);
        moves.put(Settings.FILTER_STORY_BY_TYPE.key, Constants.SPOOKD_FRAGMENT_STORY);
        moves.put(Settings.ACTION_BAR_MAIN_FEED.key, Constants.SPOOKD_FRAGMENT_MISC);
        for (Map.Entry<String, String> move : moves.entrySet()) {
            PreferenceScreen screen = open(host, move.getValue());
            Preference row = screen.findPreference(move.getKey());
            assertNotNull(move.getKey(), row);
            assertNoEmptySections(screen);
            assertFoundOn(index, row.getTitle().toString(), move.getKey(), move.getValue());
        }
    }

    @Test
    public void patchesAreListedOnTheirOwnScreenAndFoundBySearch() {
        SettingsStatus.FLAGS.put("Applied patch", true);
        SettingsStatus.FLAGS.put("Missing patch", false);
        Host host = createHost();

        PreferenceScreen patches = open(host, Constants.SPOOKD_FRAGMENT_PATCHES);
        assertEquals(2, patches.getPreferenceCount());
        assertEquals("Applied patch", ((PreferenceGroup) patches.getPreference(0)).getPreference(0).getKey());
        assertEquals("Missing patch", ((PreferenceGroup) patches.getPreference(1)).getPreference(0).getKey());
        assertNotNull(open(host, Constants.SPOOKD_FRAGMENT_ABOUT).findPreference(Constants.SPOOKD_FRAGMENT_PATCHES));

        assertFoundOn(index(host), "Missing patch", "Missing patch", Constants.SPOOKD_FRAGMENT_PATCHES);
    }

    @Test
    public void glassStyleScreenAndEachOfItsControlsAreFoundBySearch() {
        SettingsStatus.floatingTabBar = true;
        Host host = createHost();
        Preference row = open(host, Constants.SPOOKD_FRAGMENT_NAV_BTNS).findPreference(Constants.SPOOKD_FRAGMENT_GLASS_STYLE);
        assertNotNull(row);
        SettingsSearchIndex index = index(host);

        boolean screenFound = false;
        for (SettingsSearchIndex.Result result : index.search(row.getTitle().toString())) {
            screenFound |= Constants.SPOOKD_FRAGMENT_GLASS_STYLE.equals(result.fragmentName);
        }
        assertTrue(screenFound);

        PreferenceScreen screen = open(host, Constants.SPOOKD_FRAGMENT_GLASS_STYLE);
        String[] keys = {Settings.FLOATING_TAB_BAR_GLASS_OPACITY.key, Settings.FLOATING_TAB_BAR_GLASS_BLUR.key,
                Settings.FLOATING_TAB_BAR_GLASS_RIM.key,
                Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT.key, "spookd_floating_tab_bar_glass_reset"};
        for (String key : keys) {
            Preference control = screen.findPreference(key);
            assertNotNull(key, control);
            assertFoundOn(index, control.getTitle().toString(), key, Constants.SPOOKD_FRAGMENT_GLASS_STYLE);
        }
    }

    @Test
    public void actionButtonScreenAndEachOfItsControlsAreFoundBySearch() {
        SettingsStatus.downloadMedia = true;
        SettingsStatus.feedDownloadButton = true;
        SettingsStatus.reelDownloadButton = true;
        SettingsStatus.storyDownloadButton = true;
        Host host = createHost();
        Preference row = open(host, Constants.SPOOKD_FRAGMENT_DOWNLOAD_MEDIA)
                .findPreference(Constants.SPOOKD_FRAGMENT_ACTION_BUTTON);
        assertNotNull(row);
        SettingsSearchIndex index = index(host);

        PreferenceScreen screen = open(host, Constants.SPOOKD_FRAGMENT_ACTION_BUTTON);
        String[] keys = {Settings.ACTION_BUTTON_FEED.key, Settings.ACTION_BUTTON_REELS.key,
                Settings.ACTION_BUTTON_STORIES.key, Settings.ACTION_BUTTON_DM.key,
                Settings.ACTION_BUTTON_ICON.key, "spookd_action_button_actions", Settings.ACTION_BUTTON_SHOW_DATE.key};
        for (String key : keys) {
            Preference control = screen.findPreference(key);
            assertNotNull(key, control);
            assertFoundOn(index, control.getTitle().toString(), key, Constants.SPOOKD_FRAGMENT_ACTION_BUTTON);
        }
    }

    @Test
    public void sectionsWithoutRowsAreNotShown() {
        Host host = createHost();
        SettingsStatus.confirmFollow = true;
        String[] screens = {Constants.SPOOKD_FRAGMENT_SETTINGS, Constants.SPOOKD_FRAGMENT_LINKS, Constants.SPOOKD_FRAGMENT_MISC,
                Constants.SPOOKD_FRAGMENT_STORY, Constants.SPOOKD_FRAGMENT_PROFILE, Constants.SPOOKD_FRAGMENT_PLAYBACK,
                Constants.SPOOKD_FRAGMENT_INSTANTS, Constants.SPOOKD_FRAGMENT_PATCHES};
        for (String name : screens) {
            assertNoEmptySections(open(host, name));
        }
        // Only the confirmation row is left, so its header is the only one.
        PreferenceScreen posts = open(host, Constants.SPOOKD_FRAGMENT_LINKS);
        assertEquals(1, posts.getPreferenceCount());
        assertEquals(1, ((PreferenceGroup) posts.getPreference(0)).getPreferenceCount());
    }

    @Test
    public void unavailableRowsSayWhichSettingTurnsThemOn() {
        Host host = createHost();
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        PreferenceHelper helper = new PreferenceHelper(host);
        boolean[] parentOn = {false};
        Preference toggle = helper.availableWhen(
                helper.switchPreference("Child", "", Settings.DASH_AUDIO_AAC_LC), "Parent", () -> parentOn[0]);
        Preference list = helper.availableWhen(
                helper.listPreference("Child list", "", Settings.REELS_AUTO_SCROLL), "Parent", () -> parentOn[0]);
        screen.addPreference(toggle);
        screen.addPreference(list);
        assertNotNull(InstagramPreferenceStyle.unavailableHint(toggle));
        assertNotNull(InstagramPreferenceStyle.unavailableHint(list));

        parentOn[0] = true;
        helper.updateDependencies(screen);
        assertNull(InstagramPreferenceStyle.unavailableHint(toggle));
        assertNull(InstagramPreferenceStyle.unavailableHint(list));
    }

    /** Resolves the given string resources by name, as the patched app does; other names stay unresolved. */
    private static final class StringsContext extends ContextWrapper {
        private final Resources resources;

        StringsContext(Context base, Map<String, String> strings) {
            super(base);
            Resources baseResources = base.getResources();
            List<String> names = new ArrayList<>(strings.keySet());
            resources = new Resources(baseResources.getAssets(), baseResources.getDisplayMetrics(),
                    baseResources.getConfiguration()) {
                private static final int FIRST_ID = 0x7f990000;

                @Override
                public int getIdentifier(String name, String defType, String defPackage) {
                    int index = names.indexOf(name);
                    return index < 0 ? 0 : FIRST_ID + index;
                }

                @Override
                public String getString(int id) {
                    int index = id - FIRST_ID;
                    return index >= 0 && index < names.size() ? strings.get(names.get(index)) : super.getString(id);
                }
            };
        }

        @Override
        public Resources getResources() {
            return resources;
        }
    }

    @Test
    public void metaConfigRowNamesDeveloperOptionsUntilTheyAreOn() {
        Host host = createHost();
        Map<String, String> strings = new HashMap<>();
        strings.put("spookd_turn_on_to_use", "Turn on %s to use this.");
        strings.put("spookd_enable_dev_options", "Enable developer options");
        ReflectionHelpers.setStaticField(IgStr.class, "baseContext", new StringsContext(host, strings));
        try {
            SettingsStatus.enableDeveloperOptions = true;
            PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
            PreferenceHelper helper = new PreferenceHelper(host);
            new ScreenBuilder(host, screen, helper).buildFragment(Constants.SPOOKD_FRAGMENT_DEV_OPTIONS);
            SwitchPref metaConfig = (SwitchPref) screen.findPreference(Settings.DIRECTLY_OPEN_METACONFIG.key);

            assertEquals("Turn on Enable developer options to use this.",
                    String.valueOf(InstagramPreferenceStyle.unavailableHint(metaConfig)));
            // The saved value is kept while the row only shows as off.
            assertTrue(metaConfig.isChecked());

            SharedPref.setBooleanPref(Settings.DEVELOPER_OPTIONS.key, true);
            helper.updateDependencies(screen);
            assertNull(InstagramPreferenceStyle.unavailableHint(metaConfig));
        } finally {
            ReflectionHelpers.setStaticField(IgStr.class, "baseContext", null);
            ((Map<?, ?>) ReflectionHelpers.getStaticField(IgStr.class, "idCache")).clear();
        }
    }
}
