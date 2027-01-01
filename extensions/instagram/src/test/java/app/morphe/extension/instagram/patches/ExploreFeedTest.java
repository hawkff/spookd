package app.morphe.extension.instagram.patches;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class ExploreFeedTest {
    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.exploreFeed = true;
        Pref.invalidateCaches();
    }

    @After
    public void reset() {
        SettingsStatus.exploreFeed = SettingsStatus.disableExplore = false;
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", null);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        Pref.invalidateCaches();
    }

    @Test
    public void onlyRememberSavesSelectionsAndTheNativeFlagMeansForYou() {
        assertFalse(ExploreFeed.holdFeed());
        assertFalse(ExploreFeed.startNonPersonalized());
        SharedPref.setStringPref(Settings.EXPLORE_FEED_MODE.key, "non_personalized");
        assertTrue(ExploreFeed.holdFeed());
        assertTrue(ExploreFeed.startNonPersonalized());
        ExploreFeed.onSelection(false);

        SharedPref.setStringPref(Settings.EXPLORE_FEED_MODE.key, "remember");
        assertTrue(ExploreFeed.holdFeed());
        assertFalse(ExploreFeed.startNonPersonalized());
        ExploreFeed.onSelection(false);
        assertTrue(ExploreFeed.startNonPersonalized());
        ExploreFeed.onSelection(true);
        assertFalse(ExploreFeed.startNonPersonalized());
        SharedPref.setStringPref(Settings.EXPLORE_FEED_MODE.key, "unknown");
        assertFalse(ExploreFeed.holdFeed());
        assertFalse(ExploreFeed.startNonPersonalized());
    }

    @Test
    public void blockedExploreDoesNotRestoreOrRemember() {
        SharedPref.setStringPref(Settings.EXPLORE_FEED_MODE.key, "remember");
        SettingsStatus.disableExplore = true;
        SharedPref.setBooleanPref(Settings.DISABLE_EXPLORE.key, true);
        assertFalse(ExploreFeed.holdFeed());
        ExploreFeed.onSelection(false);
        SettingsStatus.disableExplore = false;
        assertTrue(ExploreFeed.holdFeed());
        assertFalse(ExploreFeed.startNonPersonalized());
    }

    @Test
    public void badgeFollowsOnlyTheExploreAutoplaySwitch() {
        SharedPref.setBooleanPref(Settings.DISABLE_VIDEO_AUTOPLAY.key, true);
        assertFalse(ExploreFeed.disableAutoplay());
        assertEquals(0, ExploreFeed.carouselBadge());
        SharedPref.setBooleanPref(Settings.DISABLE_VIDEO_AUTOPLAY.key, false);
        SharedPref.setBooleanPref(Settings.EXPLORE_DISABLE_AUTOPLAY.key, true);
        Pref.invalidateCaches();
        assertTrue(ExploreFeed.disableAutoplay());
        assertEquals(1, ExploreFeed.carouselBadge());
        SharedPref.setBooleanPref(Settings.EXPLORE_CAROUSEL_BADGE.key, false);
        Pref.invalidateCaches();
        assertEquals(-1, ExploreFeed.carouselBadge());
    }

    @Test
    public void missingPatchAndSafeStartupLeaveNativeBehaviorAlone() {
        SharedPref.setStringPref(Settings.EXPLORE_FEED_MODE.key, "remember");
        SharedPref.setBooleanPref(Settings.EXPLORE_DISABLE_AUTOPLAY.key, true);
        SettingsStatus.exploreFeed = false;
        ExploreFeed.onSelection(false);
        assertFalse(ExploreFeed.holdFeed());
        assertEquals(0, ExploreFeed.carouselBadge());
        SettingsStatus.exploreFeed = true;
        assertFalse(ExploreFeed.startNonPersonalized());
        ExploreFeed.onSelection(false);
        assertTrue(ExploreFeed.startNonPersonalized());
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", true);
        Pref.invalidateCaches();
        assertFalse(ExploreFeed.startNonPersonalized());
        assertFalse(ExploreFeed.holdFeed());
        assertEquals(0, ExploreFeed.carouselBadge());
    }
}
