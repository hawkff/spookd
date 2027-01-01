package app.morphe.extension.instagram.patches.distractionFree;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public final class ReelsSocialContextTest {
    private enum Type { LIKED_BY, FOLLOWED_BY, COMMENTED_BY, FOLLOWER_COUNT, PARTNERED_WITH, REPOSTED_BY }

    @After
    public void reset() {
        SettingsStatus.hideReelsSocialContext = false;
        SharedPref.setBooleanPref(Settings.HIDE_REELS_SOCIAL_CONTEXT.key, false);
    }

    @Test
    public void onlyLikedByAndFollowedByAreHiddenWithThePatchAndSwitchOn() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.hideReelsSocialContext = true;
        assertFalse(ReelsSocialContext.hide(Type.LIKED_BY));

        SharedPref.setBooleanPref(Settings.HIDE_REELS_SOCIAL_CONTEXT.key, true);
        assertTrue(ReelsSocialContext.hide(Type.LIKED_BY));
        assertTrue(ReelsSocialContext.hide(Type.FOLLOWED_BY));
        assertFalse(ReelsSocialContext.hide(Type.COMMENTED_BY));
        assertFalse(ReelsSocialContext.hide(Type.FOLLOWER_COUNT));
        assertFalse(ReelsSocialContext.hide(Type.PARTNERED_WITH));
        assertFalse(ReelsSocialContext.hide(Type.REPOSTED_BY));
        assertFalse(ReelsSocialContext.hide(null));

        SettingsStatus.hideReelsSocialContext = false;
        assertFalse(ReelsSocialContext.hide(Type.FOLLOWED_BY));
    }
}
